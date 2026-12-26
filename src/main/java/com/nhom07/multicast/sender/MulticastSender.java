package com.nhom07.multicast.sender;

import com.nhom07.multicast.core.NetworkUtils;
import com.nhom07.multicast.core.PacketCodec;
import com.nhom07.multicast.core.ProtocolConfig;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.MulticastSocket;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Group 07 BT03 Multicast File Sender:
 * - Splits file into chunks <= 1024 bytes and broadcasts FILE_INFO periodically.
 * - Transmits chunks in continuous carousel rounds paced at target packets/second.
 * - Listens on unicast UDP port 5071 for NACK range requests, coalesces missing chunk IDs,
 *   and retransmits requested chunks with priority on the multicast group.
 */
public class MulticastSender {

    private final File file;
    private final NetworkInterface networkInterface;
    private final int chunkSize;
    private final int ratePacketsPerSec;
    private final int ttl;
    private final boolean nackEnabled;
    private final int maxRounds; // 0 = infinite until stopped

    private final Queue<Integer> nackQueue = new ConcurrentLinkedQueue<>();
    private final Set<Integer> pendingNackSet = ConcurrentHashMap.newKeySet();
    private final AtomicLong nackPacketsReceived = new AtomicLong(0);
    private final AtomicLong retransmittedChunks = new AtomicLong(0);
    private final AtomicLong badPacketsDropped = new AtomicLong(0);

    private volatile boolean running = false;
    private volatile int activeFileId = 0;
    private volatile int activeTotalChunks = 0;

    public MulticastSender(File file, NetworkInterface networkInterface, int chunkSize,
                           int ratePacketsPerSec, int ttl, boolean nackEnabled, int maxRounds) {
        if (!file.exists() || !file.isFile()) {
            throw new IllegalArgumentException("File does not exist: " + file.getAbsolutePath());
        }
        if (chunkSize <= 0 || chunkSize > ProtocolConfig.MAX_CHUNK_SIZE) {
            throw new IllegalArgumentException("chunkSize must be in 1.." + ProtocolConfig.MAX_CHUNK_SIZE);
        }
        if (ratePacketsPerSec <= 0) {
            throw new IllegalArgumentException("ratePacketsPerSec must be > 0");
        }
        if (ttl < 0 || ttl > 255) {
            throw new IllegalArgumentException("TTL must be in 0..255");
        }
        this.file = file;
        this.networkInterface = Objects.requireNonNull(networkInterface, "networkInterface is required");
        this.chunkSize = chunkSize;
        this.ratePacketsPerSec = ratePacketsPerSec;
        this.ttl = ttl;
        this.nackEnabled = nackEnabled;
        this.maxRounds = Math.max(0, maxRounds);
    }

    public void stop() {
        this.running = false;
    }

    public void start() throws IOException {
        long fileSize = file.length();
        int totalChunks = (int) ((fileSize + chunkSize - 1) / chunkSize);
        if (totalChunks == 0) {
            throw new IllegalArgumentException("Cannot send an empty file.");
        }

        System.out.println("Dang tinh ma SHA-256 cho tep: " + file.getName() + " (" + fileSize + " bytes)...");
        byte[] sha256 = NetworkUtils.computeSha256(file);
        String shaHex = NetworkUtils.toHex(sha256);

        int fileId = Math.abs(Objects.hash(file.getName(), fileSize, shaHex)) & 0x7FFFFFFF;
        this.activeFileId = fileId;
        this.activeTotalChunks = totalChunks;
        this.running = true;

        PacketCodec.FileInfoPacket infoPacket = new PacketCodec.FileInfoPacket(
                fileId, fileSize, chunkSize, totalChunks, sha256, file.getName()
        );
        byte[] fileInfoBytes = PacketCodec.encodeFileInfo(infoPacket);

        InetAddress groupAddr = InetAddress.getByName(ProtocolConfig.MULTICAST_GROUP_IP);
        File logFile = prepareLogFile();

        System.out.println("==========================================");
        System.out.println("  NHOM 07 - MULTICAST FILE SENDER (BT03)");
        System.out.println("==========================================");
        System.out.println("  Group IP    : " + ProtocolConfig.MULTICAST_GROUP_IP + ":" + ProtocolConfig.MULTICAST_PORT);
        System.out.println("  NACK Port   : " + ProtocolConfig.UNICAST_NACK_PORT + (nackEnabled ? " (ENABLED)" : " (DISABLED)"));
        System.out.println("  Interface   : " + networkInterface.getName() + " (" + NetworkUtils.getIPv4Address(networkInterface) + ")");
        System.out.println("  TTL         : " + ttl);
        System.out.println("  Rate        : " + ratePacketsPerSec + " packets/sec");
        System.out.println("  File        : " + file.getName() + " (" + String.format("%.2f MB", fileSize / (1024.0 * 1024.0)) + ")");
        System.out.println("  File ID     : " + fileId);
        System.out.println("  Chunks      : " + totalChunks + " x " + chunkSize + " bytes");
        System.out.println("  SHA-256     : " + shaHex);
        System.out.println("  Log CSV     : " + logFile.getPath());
        System.out.println("==========================================");

        Thread nackThread = null;
        if (nackEnabled) {
            nackThread = new Thread(this::runNackListener, "nack-listener");
            nackThread.setDaemon(true);
            nackThread.start();
        }

        long intervalNanos = 1_000_000_000L / ratePacketsPerSec;
        long startTimeMs = System.currentTimeMillis();
        long lastFileInfoSentMs = 0L;
        long totalDataPacketsSent = 0L;
        int round = 0;

        byte[] readBuf = new byte[chunkSize];

        try (MulticastSocket multicastSocket = new MulticastSocket();
             RandomAccessFile raf = new RandomAccessFile(file, "r");
             BufferedWriter csv = new BufferedWriter(new FileWriter(logFile))) {

            multicastSocket.setNetworkInterface(networkInterface);
            multicastSocket.setTimeToLive(ttl);

            csv.write("timestamp_ms,round,sent_data_packets,nack_retransmits,nack_packets_recv,elapsed_ms,rate_pps\n");
            csv.flush();

            long nextSendNanos = System.nanoTime();

            while (running && (maxRounds == 0 || round < maxRounds)) {
                round++;
                long roundStartMs = System.currentTimeMillis();
                System.out.printf("[Sender] Bat dau vong #%d (tong %d khoi)...%n", round, totalChunks);

                for (int chunkIdx = 0; chunkIdx < totalChunks && running; chunkIdx++) {
                    // Periodically broadcast FILE_INFO so late-joining receivers can initialize
                    long nowMs = System.currentTimeMillis();
                    if (nowMs - lastFileInfoSentMs >= ProtocolConfig.FILE_INFO_INTERVAL_MS) {
                        DatagramPacket infoDp = new DatagramPacket(
                                fileInfoBytes, fileInfoBytes.length, groupAddr, ProtocolConfig.MULTICAST_PORT);
                        multicastSocket.send(infoDp);
                        lastFileInfoSentMs = nowMs;
                    }

                    // Drain a small batch of coalesced NACK repair requests before continuing carousel
                    if (nackEnabled) {
                        int repairedInBurst = 0;
                        while (running && repairedInBurst < 8) {
                            Integer missingIdx = nackQueue.poll();
                            if (missingIdx == null) {
                                break;
                            }
                            pendingNackSet.remove(missingIdx);
                            nextSendNanos = waitForPace(nextSendNanos, intervalNanos);
                            sendChunk(multicastSocket, raf, readBuf, groupAddr, fileId, missingIdx, totalChunks);
                            retransmittedChunks.incrementAndGet();
                            totalDataPacketsSent++;
                            repairedInBurst++;
                        }
                    }

                    // Send next carousel chunk
                    nextSendNanos = waitForPace(nextSendNanos, intervalNanos);
                    sendChunk(multicastSocket, raf, readBuf, groupAddr, fileId, chunkIdx, totalChunks);
                    totalDataPacketsSent++;

                    if ((chunkIdx + 1) % Math.max(1, totalChunks / 10) == 0 || chunkIdx == totalChunks - 1) {
                        double pct = ((chunkIdx + 1) * 100.0) / totalChunks;
                        System.out.printf("  Vong #%d: %5.1f%% (%d/%d) | NACK recv=%d | Phat bu=%d%n",
                                round, pct, chunkIdx + 1, totalChunks,
                                nackPacketsReceived.get(), retransmittedChunks.get());
                    }
                }

                long nowMs = System.currentTimeMillis();
                long elapsedMs = nowMs - startTimeMs;
                long roundElapsedMs = nowMs - roundStartMs;
                csv.write(String.format("%d,%d,%d,%d,%d,%d,%d%n",
                        nowMs, round, totalDataPacketsSent, retransmittedChunks.get(),
                        nackPacketsReceived.get(), elapsedMs, ratePacketsPerSec));
                csv.flush();

                System.out.printf("[Sender] Hoan thanh vong #%d trong %d ms (tong thoi gian: %d ms).%n",
                        round, roundElapsedMs, elapsedMs);
            }
        } finally {
            running = false;
            if (nackThread != null) {
                nackThread.interrupt();
            }
            System.out.printf("[Sender] Da dung. Tong goi DATA da gui=%d, Phat bu NACK=%d, Goi sai dinh danh=%d.%n",
                    totalDataPacketsSent, retransmittedChunks.get(), badPacketsDropped.get());
        }
    }

    private void sendChunk(MulticastSocket socket, RandomAccessFile raf, byte[] readBuf,
                           InetAddress groupAddr, int fileId, int chunkIndex, int totalChunks) throws IOException {
        long offset = (long) chunkIndex * chunkSize;
        raf.seek(offset);
        int bytesRead = raf.read(readBuf, 0, chunkSize);
        if (bytesRead <= 0) {
            return;
        }
        byte[] packetBytes = PacketCodec.encodeData(fileId, chunkIndex, totalChunks, readBuf, bytesRead);
        DatagramPacket dp = new DatagramPacket(packetBytes, packetBytes.length, groupAddr, ProtocolConfig.MULTICAST_PORT);
        socket.send(dp);
    }

    private long waitForPace(long nextSendNanos, long intervalNanos) {
        long now = System.nanoTime();
        long sleepNanos = nextSendNanos - now;
        if (sleepNanos > 1_000_000L) {
            try {
                Thread.sleep(sleepNanos / 1_000_000L, (int) (sleepNanos % 1_000_000L));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        } else {
            while (System.nanoTime() < nextSendNanos) {
                Thread.onSpinWait();
            }
        }
        long scheduled = nextSendNanos + intervalNanos;
        long current = System.nanoTime();
        // Avoid burst catch-up if thread was paused for a long time
        return Math.max(scheduled, current - intervalNanos);
    }

    private void runNackListener() {
        byte[] buf = new byte[ProtocolConfig.MAX_UDP_PACKET_SIZE];
        try (DatagramSocket nackSocket = new DatagramSocket(ProtocolConfig.UNICAST_NACK_PORT)) {
            nackSocket.setSoTimeout(500);
            System.out.println("[NACK-Listener] Dang lang nghe NACK unicast tai cong " + ProtocolConfig.UNICAST_NACK_PORT);

            while (running) {
                DatagramPacket dp = new DatagramPacket(buf, buf.length);
                try {
                    nackSocket.receive(dp);
                } catch (SocketTimeoutException timeout) {
                    continue;
                }

                try {
                    PacketCodec.NackPacket nack = PacketCodec.decodeNack(
                            dp.getData(), dp.getLength(), dp.getSocketAddress());

                    if (nack.fileId != activeFileId) {
                        continue;
                    }
                    nackPacketsReceived.incrementAndGet();

                    int queuedCount = 0;
                    for (PacketCodec.ChunkRange range : nack.ranges) {
                        int start = Math.max(0, range.startChunk);
                        int end = Math.min(activeTotalChunks - 1, range.endChunk);
                        for (int idx = start; idx <= end; idx++) {
                            if (pendingNackSet.add(idx)) {
                                nackQueue.offer(idx);
                                queuedCount++;
                            }
                        }
                    }
                    System.out.printf("[NACK-Listener] Nhan NACK tu %s: %d dai -> gop them %d khoi can phat bu.%n",
                            dp.getSocketAddress(), nack.ranges.size(), queuedCount);
                } catch (PacketCodec.InvalidPacketException ex) {
                    badPacketsDropped.incrementAndGet();
                }
            }
        } catch (SocketException e) {
            if (running) {
                System.err.println("[NACK-Listener] Loi mo cong " + ProtocolConfig.UNICAST_NACK_PORT + ": " + e.getMessage());
            }
        } catch (IOException e) {
            if (running) {
                System.err.println("[NACK-Listener] Loi IO: " + e.getMessage());
            }
        }
    }

    private File prepareLogFile() {
        File logsDir = new File("logs");
        if (!logsDir.exists()) {
            logsDir.mkdirs();
        }
        String ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        return new File(logsDir, "sender_run_" + ts + ".csv");
    }
}
