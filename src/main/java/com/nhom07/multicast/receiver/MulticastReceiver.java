package com.nhom07.multicast.receiver;

import com.nhom07.multicast.core.NetworkUtils;
import com.nhom07.multicast.core.PacketCodec;
import com.nhom07.multicast.core.ProtocolConfig;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.RandomAccessFile;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.MulticastSocket;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Group 07 BT03 Multicast File Receiver:
 * - Joins multicast group 239.255.7.1:5070 on the chosen NetworkInterface.
 * - Receives FILE_INFO and DATA packets validated with 4-byte magic "M071".
 * - Writes unique chunks to their exact byte offsets via RandomAccessFile (skips duplicates).
 * - Displays live progress (%), missing chunk count, and dropped bad-ID (non-M071) packets.
 * - Coalesces missing chunks into contiguous ranges (e.g. 120-135) and sends unicast NACK
 *   to senderIP:5071 after a random backoff delay (50-300 ms).
 * - Verifies SHA-256 upon receiving 100% of chunks and exports logs/receiver_mayB.csv.
 */
public class MulticastReceiver {

    public static final int NACK_MIN_DELAY_MS = 50;
    public static final int NACK_MAX_DELAY_MS = 300;
    private static final long NACK_CHECK_INTERVAL_MS = 800L;
    private static final long NACK_CHUNK_COOLDOWN_MS = 1800L;
    private static final long IDLE_FULL_SCAN_MS = 1000L;
    private static final int MAX_NACK_PACKETS_PER_CYCLE = 4;
    private static final int MAX_EARLY_BUFFER_CHUNKS = 2048;
    private static final int RECEIVE_BUFFER_BYTES = 4 * 1024 * 1024;
    private static final int SOCKET_TIMEOUT_MS = 500;

    private final NetworkInterface networkInterface;
    private final File outputDir;
    private final boolean nackEnabled;
    private final File logFile;

    private final Object stateLock = new Object();
    private final Object csvLock = new Object();

    private final AtomicLong duplicatePackets = new AtomicLong(0);
    private final AtomicLong badPacketsDropped = new AtomicLong(0);
    private final AtomicLong nackPacketsSent = new AtomicLong(0);
    private final AtomicLong nackRangesSent = new AtomicLong(0);

    private volatile boolean running = false;
    private volatile boolean completed = false;
    private volatile InetAddress senderAddress = null;
    private volatile long lastPacketTimeMs = 0L;
    private volatile PacketCodec.FileInfoPacket fileInfo = null;

    // Guarded by stateLock
    private BitSet receivedChunks;
    private long[] lastNackRequestedMs;
    private int receivedCount = 0;
    private int highestChunkSeen = -1;
    private int firstChunkSeen = -1;
    private boolean reachedEndOrWrapped = false;
    private long transferStartMs = 0L;
    private File outputFile = null;
    private RandomAccessFile randomAccessFile = null;
    private final Map<Integer, Map<Integer, byte[]>> earlyChunkBuffer = new HashMap<>();

    // Summary results accessible programmatically after start() finishes
    private volatile boolean sha256Matched = false;
    private volatile String expectedSha256Hex = "";
    private volatile String actualSha256Hex = "";

    public MulticastReceiver(NetworkInterface networkInterface, File outputDir,
                             boolean nackEnabled, File logFile) {
        this.networkInterface = Objects.requireNonNull(networkInterface, "networkInterface is required");
        this.outputDir = Objects.requireNonNull(outputDir, "outputDir is required");
        this.nackEnabled = nackEnabled;
        this.logFile = Objects.requireNonNull(logFile, "logFile is required");
    }

    public void stop() {
        this.running = false;
    }

    public boolean isCompleted() {
        return completed;
    }

    public boolean isSha256Matched() {
        return sha256Matched;
    }

    public File getOutputFile() {
        return outputFile;
    }

    public long getBadPacketsDropped() {
        return badPacketsDropped.get();
    }

    public long getDuplicatePackets() {
        return duplicatePackets.get();
    }

    public long getNackPacketsSent() {
        return nackPacketsSent.get();
    }

    public void start() throws IOException {
        ensureParentDir(logFile);
        if (!outputDir.exists() && !outputDir.mkdirs()) {
            throw new IOException("Khong the tao thu muc luu tep: " + outputDir.getAbsolutePath());
        }

        InetAddress groupAddr = InetAddress.getByName(ProtocolConfig.MULTICAST_GROUP_IP);
        InetSocketAddress groupSocketAddr = new InetSocketAddress(groupAddr, ProtocolConfig.MULTICAST_PORT);
        String localIp = NetworkUtils.getIPv4Address(networkInterface);

        System.out.println("==========================================");
        System.out.println("  NHOM 07 - MULTICAST FILE RECEIVER (BT03)");
        System.out.println("==========================================");
        System.out.println("  Group IP    : " + ProtocolConfig.MULTICAST_GROUP_IP + ":" + ProtocolConfig.MULTICAST_PORT);
        System.out.println("  NACK Unicast: " + (nackEnabled
                ? "ENABLED -> IP_Sender:" + ProtocolConfig.UNICAST_NACK_PORT + " (delay 50-300 ms)"
                : "DISABLED"));
        System.out.println("  Interface   : " + networkInterface.getName()
                + " (" + networkInterface.getDisplayName() + ") - IPv4: " + localIp);
        System.out.println("  Output Dir  : " + outputDir.getAbsolutePath());
        System.out.println("  Log CSV     : " + logFile.getPath());
        System.out.println("==========================================");

        long joinTimeMs = System.currentTimeMillis();
        this.running = true;
        this.completed = false;

        MulticastSocket multicastSocket = null;
        DatagramSocket unicastNackSocket = null;
        Thread nackThread = null;
        boolean joined = false;

        try (BufferedWriter csv = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(logFile), StandardCharsets.UTF_8))) {

            writeCsvHeader(csv);

            multicastSocket = new MulticastSocket(ProtocolConfig.MULTICAST_PORT);
            try {
                multicastSocket.setReceiveBufferSize(RECEIVE_BUFFER_BYTES);
            } catch (SocketException ignored) {
                // Keep OS default buffer size if raising it is restricted
            }
            multicastSocket.setSoTimeout(SOCKET_TIMEOUT_MS);

            try {
                multicastSocket.joinGroup(groupSocketAddr, networkInterface);
                joined = true;
            } catch (IOException joinEx) {
                String msg = "Loi joinGroup " + ProtocolConfig.MULTICAST_GROUP_IP + ":" + ProtocolConfig.MULTICAST_PORT
                        + " tren card " + networkInterface.getName() + " (" + localIp + "): " + joinEx.getMessage();
                System.err.println("[Receiver] " + msg);
                writeCsvRow(csv, joinTimeMs, "JOIN_ERROR", "", msg);
                throw joinEx;
            }

            System.out.printf("[Receiver] Da tham gia nhom %s:%d tren card %s (%s). Dang cho goi tin...%n",
                    ProtocolConfig.MULTICAST_GROUP_IP, ProtocolConfig.MULTICAST_PORT,
                    networkInterface.getName(), localIp);
            writeCsvRow(csv, joinTimeMs, "JOIN_GROUP", "",
                    "nic=" + networkInterface.getName() + ";ip=" + localIp + ";nack=" + nackEnabled);

            if (nackEnabled) {
                unicastNackSocket = createUnicastSocket(networkInterface);
                final DatagramSocket nackSock = unicastNackSocket;
                nackThread = new Thread(() -> runNackLoop(nackSock, csv, joinTimeMs), "receiver-nack-sender");
                nackThread.setDaemon(true);
                nackThread.start();
            }

            byte[] recvBuf = new byte[ProtocolConfig.MAX_UDP_PACKET_SIZE];
            long lastProgressPrintMs = joinTimeMs;
            long lastProgressCsvMs = joinTimeMs;
            long lastWaitingPrintMs = joinTimeMs;

            while (running && !completed) {
                DatagramPacket dp = new DatagramPacket(recvBuf, recvBuf.length);
                try {
                    multicastSocket.receive(dp);
                } catch (SocketTimeoutException timeout) {
                    long nowMs = System.currentTimeMillis();
                    if (fileInfo == null && nowMs - lastWaitingPrintMs >= 5000L) {
                        long waitSec = (nowMs - joinTimeMs) / 1000L;
                        System.out.printf("[Receiver] Dang cho FILE_INFO tren %s:%d (card %s / %s) - da cho %ds | Goi sai M071: %d%n",
                                ProtocolConfig.MULTICAST_GROUP_IP, ProtocolConfig.MULTICAST_PORT,
                                networkInterface.getName(), localIp, waitSec, badPacketsDropped.get());
                        lastWaitingPrintMs = nowMs;
                    } else if (fileInfo != null && nowMs - lastProgressPrintMs >= 1000L) {
                        printProgress();
                        lastProgressPrintMs = nowMs;
                    }
                    continue;
                }

                byte packetType;
                try {
                    packetType = PacketCodec.validateAndPeekType(
                            dp.getData(), dp.getLength(), dp.getSocketAddress());
                } catch (PacketCodec.InvalidPacketException ex) {
                    long badCount = badPacketsDropped.incrementAndGet();
                    if (badCount <= 50 || badCount % 50 == 0) {
                        writeCsvRow(csv, joinTimeMs, "DROP_BAD_ID", "",
                                "from=" + dp.getSocketAddress() + ";bad_count=" + badCount);
                    }
                    continue;
                }

                if (packetType == ProtocolConfig.TYPE_FILE_INFO) {
                    try {
                        PacketCodec.FileInfoPacket info = PacketCodec.decodeFileInfo(
                                dp.getData(), dp.getLength(), dp.getSocketAddress());
                        handleFileInfo(info, dp.getAddress(), csv, joinTimeMs);
                    } catch (PacketCodec.InvalidPacketException ex) {
                        badPacketsDropped.incrementAndGet();
                        System.err.println("[Receiver] Goi FILE_INFO loi: " + ex.getMessage());
                    }
                } else if (packetType == ProtocolConfig.TYPE_DATA) {
                    try {
                        PacketCodec.DataPacket data = PacketCodec.decodeData(
                                dp.getData(), dp.getLength(), dp.getSocketAddress());
                        handleDataPacket(data, dp.getAddress());
                    } catch (PacketCodec.InvalidPacketException ex) {
                        badPacketsDropped.incrementAndGet();
                        System.err.println("[Receiver] Goi DATA loi: " + ex.getMessage());
                    }
                } else {
                    badPacketsDropped.incrementAndGet();
                    System.err.printf("[Receiver] Bo qua loai goi khong hop le tren cong %d: type=%d tu %s%n",
                            ProtocolConfig.MULTICAST_PORT, packetType, dp.getSocketAddress());
                }

                long nowMs = System.currentTimeMillis();
                if (fileInfo != null && (nowMs - lastProgressPrintMs >= 500L || completed)) {
                    printProgress();
                    lastProgressPrintMs = nowMs;
                }
                if (fileInfo != null && (nowMs - lastProgressCsvMs >= 1000L) && !completed) {
                    writeCsvRow(csv, joinTimeMs, "PROGRESS", "", "");
                    lastProgressCsvMs = nowMs;
                }
            }

            // Close RandomAccessFile before computing SHA-256 so all bytes are flushed to disk
            closeRandomAccessFile();

            if (completed && fileInfo != null && outputFile != null) {
                verifyAndReportCompletion(csv, joinTimeMs);
            } else {
                System.out.println("[Receiver] Da dung nhan truoc khi hoan tat 100%.");
                if (fileInfo != null) {
                    printProgress();
                }
            }

            // Leave multicast group cleanly
            if (joined && multicastSocket != null && !multicastSocket.isClosed()) {
                try {
                    multicastSocket.leaveGroup(groupSocketAddr, networkInterface);
                    joined = false;
                    System.out.printf("[Receiver] Da roi nhom multicast %s:%d tren card %s (%s).%n",
                            ProtocolConfig.MULTICAST_GROUP_IP, ProtocolConfig.MULTICAST_PORT,
                            networkInterface.getName(), localIp);
                    writeCsvRow(csv, joinTimeMs, "LEAVE_GROUP",
                            completed ? String.valueOf(sha256Matched) : "",
                            "nic=" + networkInterface.getName() + ";completed=" + completed);
                } catch (IOException leaveEx) {
                    System.err.println("[Receiver] Loi khi leaveGroup: " + leaveEx.getMessage());
                }
            }
        } finally {
            running = false;
            if (nackThread != null) {
                nackThread.interrupt();
            }
            closeRandomAccessFile();
            if (joined && multicastSocket != null && !multicastSocket.isClosed()) {
                try {
                    multicastSocket.leaveGroup(groupSocketAddr, networkInterface);
                } catch (IOException ignored) {
                    // Best-effort cleanup
                }
            }
            if (multicastSocket != null && !multicastSocket.isClosed()) {
                multicastSocket.close();
            }
            if (unicastNackSocket != null && !unicastNackSocket.isClosed()) {
                unicastNackSocket.close();
            }
            System.out.println("[Receiver] Da xuat log CSV tai: " + logFile.getAbsolutePath());
        }
    }

    private void handleFileInfo(PacketCodec.FileInfoPacket info, InetAddress sourceAddr,
                                BufferedWriter csv, long joinTimeMs) throws IOException {
        this.senderAddress = sourceAddr;
        this.lastPacketTimeMs = System.currentTimeMillis();

        boolean newlyInitialized = false;
        int flushedEarlyCount = 0;

        synchronized (stateLock) {
            if (this.fileInfo != null) {
                return;
            }
            if (info.totalChunks <= 0 || info.chunkSize <= 0 || info.fileSize <= 0) {
                System.err.println("[Receiver] Bo qua FILE_INFO co tham so khong hop le.");
                return;
            }

            this.fileInfo = info;
            this.expectedSha256Hex = NetworkUtils.toHex(info.sha256);
            this.receivedChunks = new BitSet(info.totalChunks);
            this.lastNackRequestedMs = new long[info.totalChunks];
            if (this.transferStartMs == 0L) {
                this.transferStartMs = System.currentTimeMillis();
            }

            String safeFileName = new File(info.fileName).getName();
            if (safeFileName.isEmpty()) {
                safeFileName = "file_" + info.fileId + ".bin";
            }
            this.outputFile = new File(outputDir, "received_" + safeFileName);
            this.randomAccessFile = new RandomAccessFile(this.outputFile, "rw");
            this.randomAccessFile.setLength(info.fileSize);
            newlyInitialized = true;

            // Write any early DATA chunks received before the first FILE_INFO (e.g. late join at 50%)
            Map<Integer, byte[]> buffered = earlyChunkBuffer.remove(info.fileId);
            earlyChunkBuffer.clear();
            if (buffered != null && !buffered.isEmpty()) {
                List<Integer> indices = new ArrayList<>(buffered.keySet());
                Collections.sort(indices);
                for (int idx : indices) {
                    byte[] payload = buffered.get(idx);
                    if (writeChunkLocked(idx, payload)) {
                        flushedEarlyCount++;
                    }
                }
            }
        }

        if (newlyInitialized) {
            System.out.println("------------------------------------------");
            System.out.println("[Receiver] Nhan FILE_INFO tu Sender " + sourceAddr.getHostAddress());
            System.out.println("  File ID     : " + info.fileId);
            System.out.println("  Ten tep     : " + info.fileName);
            System.out.printf(Locale.US, "  Kich thuoc  : %d bytes (%.2f MB)%n",
                    info.fileSize, info.fileSize / (1024.0 * 1024.0));
            System.out.println("  Tong so khoi: " + info.totalChunks + " x " + info.chunkSize + " bytes");
            System.out.println("  SHA-256 goc : " + expectedSha256Hex);
            System.out.println("  Luu tai     : " + outputFile.getPath());
            if (flushedEarlyCount > 0) {
                System.out.println("  Khoi dem som: da ghi " + flushedEarlyCount + " khoi nhan truoc FILE_INFO");
            }
            System.out.println("------------------------------------------");

            writeCsvRow(csv, joinTimeMs, "FILE_INFO", "",
                    "sender_ip=" + sourceAddr.getHostAddress()
                            + ";file=" + info.fileName
                            + ";early_buffered=" + flushedEarlyCount);
        }
    }

    private void handleDataPacket(PacketCodec.DataPacket data, InetAddress sourceAddr) throws IOException {
        this.senderAddress = sourceAddr;
        this.lastPacketTimeMs = System.currentTimeMillis();

        synchronized (stateLock) {
            if (this.fileInfo == null) {
                if (this.transferStartMs == 0L) {
                    this.transferStartMs = System.currentTimeMillis();
                }
                Map<Integer, byte[]> sessionBuf = earlyChunkBuffer.computeIfAbsent(
                        data.fileId, k -> new HashMap<>());
                if (sessionBuf.size() < MAX_EARLY_BUFFER_CHUNKS && !sessionBuf.containsKey(data.chunkIndex)) {
                    sessionBuf.put(data.chunkIndex, data.payload);
                }
                return;
            }

            if (data.fileId != this.fileInfo.fileId) {
                return;
            }

            writeChunkLocked(data.chunkIndex, data.payload);
        }
    }

    private boolean writeChunkLocked(int chunkIndex, byte[] payload) throws IOException {
        PacketCodec.FileInfoPacket info = this.fileInfo;
        if (info == null || randomAccessFile == null) {
            return false;
        }
        if (chunkIndex < 0 || chunkIndex >= info.totalChunks) {
            badPacketsDropped.incrementAndGet();
            return false;
        }

        if (firstChunkSeen == -1) {
            firstChunkSeen = chunkIndex;
            if (chunkIndex > 0) {
                double joinPct = (chunkIndex * 100.0) / info.totalChunks;
                System.out.printf(Locale.US,
                        "[Receiver] Phat hien vao tre: khoi dau tien nhan duoc = #%d/%d (~%.1f%%)%n",
                        chunkIndex, info.totalChunks, joinPct);
            }
        }

        if (chunkIndex > highestChunkSeen) {
            highestChunkSeen = chunkIndex;
        }
        int endWindow = Math.min(16, Math.max(1, info.totalChunks / 10));
        if (highestChunkSeen >= info.totalChunks - endWindow) {
            reachedEndOrWrapped = true;
        }

        // Skip duplicate chunks
        if (receivedChunks.get(chunkIndex)) {
            duplicatePackets.incrementAndGet();
            return false;
        }

        long offset = (long) chunkIndex * info.chunkSize;
        if (offset + payload.length > info.fileSize) {
            badPacketsDropped.incrementAndGet();
            return false;
        }

        randomAccessFile.seek(offset);
        randomAccessFile.write(payload);
        receivedChunks.set(chunkIndex);
        receivedCount++;

        if (receivedCount >= info.totalChunks) {
            completed = true;
        }
        return true;
    }

    private void runNackLoop(DatagramSocket nackSocket, BufferedWriter csv, long joinTimeMs) {
        while (running && !completed) {
            try {
                Thread.sleep(NACK_CHECK_INTERVAL_MS);
            } catch (InterruptedException e) {
                if (!running || completed) {
                    return;
                }
            }

            if (!running || completed) {
                return;
            }

            PacketCodec.FileInfoPacket info = this.fileInfo;
            InetAddress targetSender = this.senderAddress;
            if (info == null || targetSender == null) {
                continue;
            }

            int maxRangesPerCycle = ProtocolConfig.MAX_NACK_RANGES_PER_PACKET * MAX_NACK_PACKETS_PER_CYCLE;

            // Quick pre-check before random backoff
            if (!hasEligibleMissingChunks(System.currentTimeMillis())) {
                continue;
            }

            // Mandatory random backoff delay 50-300 ms to avoid NACK implosion across multiple receivers
            int randomDelayMs = ThreadLocalRandom.current().nextInt(NACK_MIN_DELAY_MS, NACK_MAX_DELAY_MS + 1);
            try {
                Thread.sleep(randomDelayMs);
            } catch (InterruptedException e) {
                if (!running || completed) {
                    return;
                }
            }

            if (!running || completed) {
                return;
            }

            // Re-compute missing ranges after random wait (suppressing chunks that arrived during delay)
            long nowMs = System.currentTimeMillis();
            List<PacketCodec.ChunkRange> rangesToRequest = collectMissingRanges(nowMs, maxRangesPerCycle);
            if (rangesToRequest.isEmpty()) {
                continue;
            }

            int sentOffset = 0;
            while (sentOffset < rangesToRequest.size() && running && !completed) {
                int end = Math.min(sentOffset + ProtocolConfig.MAX_NACK_RANGES_PER_PACKET, rangesToRequest.size());
                List<PacketCodec.ChunkRange> batch = rangesToRequest.subList(sentOffset, end);

                byte[] nackBytes = PacketCodec.encodeNack(info.fileId, batch);
                DatagramPacket nackDp = new DatagramPacket(
                        nackBytes, nackBytes.length, targetSender, ProtocolConfig.UNICAST_NACK_PORT);

                try {
                    nackSocket.send(nackDp);
                    long pktTotal = nackPacketsSent.incrementAndGet();
                    nackRangesSent.addAndGet(batch.size());
                    markRequested(batch, nowMs);

                    int chunksInBatch = countChunks(batch);
                    String preview = formatRangesPreview(batch, 6);
                    System.out.printf("[NACK-Sender] #%d (cho %d ms) -> Unicast %s:%d | %d dai (%d khoi): %s%n",
                            pktTotal, randomDelayMs, targetSender.getHostAddress(),
                            ProtocolConfig.UNICAST_NACK_PORT, batch.size(), chunksInBatch, preview);

                    writeCsvRow(csv, joinTimeMs, "NACK_SENT", "",
                            "delay_ms=" + randomDelayMs + ";target=" + targetSender.getHostAddress()
                                    + ":" + ProtocolConfig.UNICAST_NACK_PORT
                                    + ";ranges=" + formatRangesPreview(batch, 5));
                } catch (IOException ex) {
                    if (running) {
                        System.err.println("[NACK-Sender] Loi gui NACK toi "
                                + targetSender.getHostAddress() + ":" + ProtocolConfig.UNICAST_NACK_PORT
                                + " - " + ex.getMessage());
                    }
                    break;
                }

                sentOffset = end;
                if (sentOffset < rangesToRequest.size()) {
                    try {
                        Thread.sleep(5L);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
            }
        }
    }

    private boolean hasEligibleMissingChunks(long nowMs) {
        synchronized (stateLock) {
            if (fileInfo == null || receivedCount >= fileInfo.totalChunks) {
                return false;
            }
            int scanLimit = computeScanLimitLocked(nowMs);
            if (scanLimit < 0) {
                return false;
            }
            long effectiveCooldown = (nowMs - lastPacketTimeMs >= IDLE_FULL_SCAN_MS) ? 500L : NACK_CHUNK_COOLDOWN_MS;
            for (int i = receivedChunks.nextClearBit(0); i <= scanLimit; i = receivedChunks.nextClearBit(i + 1)) {
                if (nowMs - lastNackRequestedMs[i] >= effectiveCooldown) {
                    return true;
                }
            }
            return false;
        }
    }

    private List<PacketCodec.ChunkRange> collectMissingRanges(long nowMs, int maxRanges) {
        synchronized (stateLock) {
            if (fileInfo == null || receivedCount >= fileInfo.totalChunks) {
                return Collections.emptyList();
            }
            int scanLimit = computeScanLimitLocked(nowMs);
            if (scanLimit < 0) {
                return Collections.emptyList();
            }
            long effectiveCooldown = (nowMs - lastPacketTimeMs >= IDLE_FULL_SCAN_MS) ? 500L : NACK_CHUNK_COOLDOWN_MS;
            return buildMissingRanges(receivedChunks, lastNackRequestedMs, scanLimit,
                    nowMs, effectiveCooldown, maxRanges);
        }
    }

    private int computeScanLimitLocked(long nowMs) {
        if (fileInfo == null) {
            return -1;
        }
        boolean senderIdle = lastPacketTimeMs > 0 && (nowMs - lastPacketTimeMs >= IDLE_FULL_SCAN_MS);
        if (reachedEndOrWrapped || senderIdle) {
            return fileInfo.totalChunks - 1;
        }
        return highestChunkSeen;
    }

    private void markRequested(List<PacketCodec.ChunkRange> ranges, long nowMs) {
        synchronized (stateLock) {
            if (lastNackRequestedMs == null) {
                return;
            }
            for (PacketCodec.ChunkRange r : ranges) {
                int end = Math.min(r.endChunk, lastNackRequestedMs.length - 1);
                for (int i = Math.max(0, r.startChunk); i <= end; i++) {
                    lastNackRequestedMs[i] = nowMs;
                }
            }
        }
    }

    /**
     * Coalesces contiguous missing chunk indices in [0, scanLimit] into ChunkRange items (e.g. 120-135).
     */
    public static List<PacketCodec.ChunkRange> buildMissingRanges(
            BitSet received, long[] lastRequestedMs, int scanLimit,
            long nowMs, long cooldownMs, int maxRanges) {
        List<PacketCodec.ChunkRange> ranges = new ArrayList<>();
        if (scanLimit < 0 || maxRanges <= 0) {
            return ranges;
        }

        int rangeStart = -1;
        int rangeEnd = -1;

        for (int i = received.nextClearBit(0); i <= scanLimit; i = received.nextClearBit(i + 1)) {
            boolean eligible = (lastRequestedMs == null) || (nowMs - lastRequestedMs[i] >= cooldownMs);
            if (!eligible) {
                if (rangeStart != -1) {
                    ranges.add(new PacketCodec.ChunkRange(rangeStart, rangeEnd));
                    rangeStart = -1;
                    rangeEnd = -1;
                    if (ranges.size() >= maxRanges) {
                        return ranges;
                    }
                }
                continue;
            }

            if (rangeStart == -1) {
                rangeStart = i;
                rangeEnd = i;
            } else if (i == rangeEnd + 1) {
                rangeEnd = i;
            } else {
                ranges.add(new PacketCodec.ChunkRange(rangeStart, rangeEnd));
                if (ranges.size() >= maxRanges) {
                    return ranges;
                }
                rangeStart = i;
                rangeEnd = i;
            }
        }

        if (rangeStart != -1 && ranges.size() < maxRanges) {
            ranges.add(new PacketCodec.ChunkRange(rangeStart, rangeEnd));
        }
        return ranges;
    }

    private void verifyAndReportCompletion(BufferedWriter csv, long joinTimeMs) throws IOException {
        long endMs = System.currentTimeMillis();
        long elapsedMs = Math.max(1L, endMs - transferStartMs);
        double elapsedSec = elapsedMs / 1000.0;
        double throughputMbps = (fileInfo.fileSize * 8.0) / (elapsedSec * 1_000_000.0);

        System.out.println("==========================================");
        System.out.println("[Receiver] DA NHAN DU 100% KHOI! Dang kiem tra SHA-256...");
        byte[] actualSha256 = NetworkUtils.computeSha256(outputFile);
        this.actualSha256Hex = NetworkUtils.toHex(actualSha256);
        this.sha256Matched = Arrays.equals(fileInfo.sha256, actualSha256);

        System.out.println("  Tep da luu      : " + outputFile.getAbsolutePath());
        System.out.printf(Locale.US, "  Kich thuoc      : %d bytes (%.2f MB)%n",
                outputFile.length(), outputFile.length() / (1024.0 * 1024.0));
        System.out.printf(Locale.US, "  Thoi gian nhan  : %d ms (%.2f s) | Toc do TB: %.2f Mbps%n",
                elapsedMs, elapsedSec, throughputMbps);
        System.out.println("  Tong khoi       : " + fileInfo.totalChunks + "/" + fileInfo.totalChunks + " (100.0%)");
        System.out.println("  Khoi trung bo qua: " + duplicatePackets.get());
        System.out.println("  Goi sai M071    : " + badPacketsDropped.get());
        System.out.println("  NACK da gui     : " + nackPacketsSent.get() + " goi (" + nackRangesSent.get() + " dai)");
        System.out.println("  SHA-256 mong doi: " + expectedSha256Hex);
        System.out.println("  SHA-256 thuc te : " + actualSha256Hex);
        System.out.println("  KET QUA SHA-256 : " + (sha256Matched ? "KHOP 100% (SHA-256 OK)" : "KHONG KHOP (LOI TOAN VEN!)"));
        System.out.println("==========================================");

        writeCsvRow(csv, joinTimeMs, "COMPLETE", String.valueOf(sha256Matched),
                String.format(Locale.US, "elapsed_s=%.2f;mbps=%.2f;sha256=%s",
                        elapsedSec, throughputMbps, actualSha256Hex));
    }

    private void printProgress() {
        int rec;
        int total;
        synchronized (stateLock) {
            if (fileInfo == null) {
                return;
            }
            rec = receivedCount;
            total = fileInfo.totalChunks;
        }
        int missing = Math.max(0, total - rec);
        double pct = (rec * 100.0) / total;
        System.out.printf(Locale.US,
                "[Receiver] Tien do: %5.1f%% | Da nhan: %d/%d | Con thieu: %d | Trung: %d | Sai M071: %d | NACK: %d%n",
                pct, rec, total, missing, duplicatePackets.get(), badPacketsDropped.get(), nackPacketsSent.get());
    }

    private void writeCsvHeader(BufferedWriter csv) throws IOException {
        synchronized (csvLock) {
            csv.write("timestamp_ms,elapsed_ms,event,file_id,received_chunks,missing_chunks,total_chunks,"
                    + "progress_pct,duplicate_packets,bad_id_packets,nack_packets_sent,nack_ranges_sent,"
                    + "sha256_match,note\n");
            csv.flush();
        }
    }

    private void writeCsvRow(BufferedWriter csv, long joinTimeMs, String event,
                             String sha256MatchStr, String note) {
        long nowMs = System.currentTimeMillis();
        int fId = 0;
        int rec = 0;
        int total = 0;
        long baseTime = joinTimeMs;
        synchronized (stateLock) {
            if (fileInfo != null) {
                fId = fileInfo.fileId;
                rec = receivedCount;
                total = fileInfo.totalChunks;
            }
            if (transferStartMs > 0L) {
                baseTime = transferStartMs;
            }
        }
        int missing = Math.max(0, total - rec);
        double pct = total > 0 ? (rec * 100.0) / total : 0.0;
        long elapsedMs = Math.max(0L, nowMs - baseTime);
        String cleanNote = note == null ? "" : note.replace(',', ';').replace('\n', ' ').replace('\r', ' ');

        synchronized (csvLock) {
            try {
                csv.write(String.format(Locale.US,
                        "%d,%d,%s,%d,%d,%d,%d,%.2f,%d,%d,%d,%d,%s,%s\n",
                        nowMs, elapsedMs, event, fId, rec, missing, total, pct,
                        duplicatePackets.get(), badPacketsDropped.get(),
                        nackPacketsSent.get(), nackRangesSent.get(),
                        sha256MatchStr, cleanNote));
                csv.flush();
            } catch (IOException ex) {
                System.err.println("[Receiver] Loi ghi CSV: " + ex.getMessage());
            }
        }
    }

    private DatagramSocket createUnicastSocket(NetworkInterface nif) throws SocketException {
        for (InetAddress addr : Collections.list(nif.getInetAddresses())) {
            if (addr instanceof Inet4Address) {
                try {
                    return new DatagramSocket(0, addr);
                } catch (SocketException ignored) {
                    // Fallback to wildcard socket
                }
            }
        }
        return new DatagramSocket();
    }

    private void closeRandomAccessFile() {
        synchronized (stateLock) {
            if (randomAccessFile != null) {
                try {
                    randomAccessFile.close();
                } catch (IOException ignored) {
                    // Ignore close errors
                }
                randomAccessFile = null;
            }
        }
    }

    private static void ensureParentDir(File file) {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
    }

    private static int countChunks(List<PacketCodec.ChunkRange> ranges) {
        int total = 0;
        for (PacketCodec.ChunkRange r : ranges) {
            total += (r.endChunk - r.startChunk + 1);
        }
        return total;
    }

    private static String formatRangesPreview(List<PacketCodec.ChunkRange> ranges, int limit) {
        StringBuilder sb = new StringBuilder();
        int show = Math.min(ranges.size(), limit);
        for (int i = 0; i < show; i++) {
            if (i > 0) {
                sb.append("; ");
            }
            sb.append(ranges.get(i).toString());
        }
        if (ranges.size() > limit) {
            sb.append("; ... (+").append(ranges.size() - limit).append(" dai)");
        }
        return sb.toString();
    }
}
