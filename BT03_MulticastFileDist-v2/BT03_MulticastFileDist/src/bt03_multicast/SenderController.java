package bt03_multicast;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.*;

public class SenderController {

    private final SenderFrame ui;
    private File selectedFile;
    private String selectedSha256;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private MulticastSocket mcSocket;
    private DatagramSocket nackSocket;
    private Thread sendThread;
    private Thread nackThread;
    private final NavigableSet<Integer> nackQueue = new TreeSet<>();
    private final Object nackLock = new Object();

    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm:ss");

    public SenderController(SenderFrame ui) {
        this.ui = ui;
        bindEvents();
        refreshNics();
    }

    private void bindEvents() {
        ui.btnChooseFile.addActionListener(e -> chooseFile());
        ui.btnRefreshNic.addActionListener(e -> refreshNics());
        ui.btnStartMulticast.addActionListener(e -> startMulticast());
        ui.btnStopMulticast.addActionListener(e -> stopMulticast());
        ui.btnClearLog.addActionListener(e -> ui.txtLog.setText(""));
        ui.btnRunTcpTest.addActionListener(e -> runTcpBenchmark());
    }

    private void refreshNics() {
        try {
            ui.cboInterface.removeAllItems();
            List<String> nics = PacketCodec.listNetworkInterfaces();
            for (String s : nics) ui.cboInterface.addItem(s);
            log("Đã quét " + nics.size() + " card mạng IPv4 hỗ trợ Multicast.");
        } catch (Exception ex) {
            log("Lỗi quét card mạng: " + ex.getMessage());
        }
    }

    private void chooseFile() {
        JFileChooser fc = new JFileChooser();
        if (fc.showOpenDialog(ui) != JFileChooser.APPROVE_OPTION) return;
        File f = fc.getSelectedFile();
        if (f == null || !f.isFile()) return;
        selectedFile = f;
        ui.txtFilePath.setText(f.getAbsolutePath());
        ui.lblFileSize.setText(PacketCodec.formatBytes(f.length()));
        ui.lblSha256.setText("Đang tính...");
        ui.lblTotalBlocks.setText("-");

        if (f.length() < 20L * 1024L * 1024L) {
            log("Cảnh báo: tệp nhỏ hơn 20 MB (" + PacketCodec.formatBytes(f.length()) + ").");
        }

        new Thread(() -> {
            try {
                String sha = PacketCodec.computeSha256(f);
                selectedSha256 = sha;
                SwingUtilities.invokeLater(() -> {
                    ui.lblSha256.setText(sha);
                    String bsText = ui.txtBlockSize.getText().trim();
                    if (!bsText.isEmpty()) {
                        try {
                            int bs = Integer.parseInt(bsText);
                            if (bs > 0 && bs <= PacketCodec.MAX_BLOCK_SIZE) {
                                int total = (int) Math.ceil((double) f.length() / bs);
                                ui.lblTotalBlocks.setText(String.valueOf(total));
                            }
                        } catch (NumberFormatException ignored) {}
                    }
                    log("Đã chọn tệp: " + f.getName() + " | SHA-256: " + sha);
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    ui.lblSha256.setText("Lỗi");
                    log("Lỗi tính SHA-256: " + ex.getMessage());
                });
            }
        }).start();
    }

    private void startMulticast() {
        if (running.get()) return;
        if (selectedFile == null || !selectedFile.isFile()) {
            JOptionPane.showMessageDialog(ui, "Vui lòng chọn tệp cần phân phối.");
            return;
        }
        if (selectedSha256 == null || selectedSha256.isEmpty()) {
            JOptionPane.showMessageDialog(ui, "Đang tính SHA-256, vui lòng chờ vài giây.");
            return;
        }

        String groupIp = ui.txtGroupIp.getText().trim();
        int mcPort, blockSize, pps, rounds, ttl;
        int nackPort = 0;
        boolean enableNack = ui.chkEnableNack.isSelected();

        try {
            if (groupIp.isEmpty()) throw new IllegalArgumentException("Chưa nhập Group IP.");
            mcPort = Integer.parseInt(ui.txtMulticastPort.getText().trim());
            blockSize = Integer.parseInt(ui.txtBlockSize.getText().trim());
            pps = Integer.parseInt(ui.txtPacketsPerSec.getText().trim());
            rounds = Integer.parseInt(ui.txtRounds.getText().trim());
            ttl = Integer.parseInt(ui.txtTtl.getText().trim());
            if (blockSize <= 0 || blockSize > PacketCodec.MAX_BLOCK_SIZE) {
                throw new IllegalArgumentException("Kích thước khối phải từ 1 đến 1024 byte.");
            }
            if (pps <= 0) throw new IllegalArgumentException("Tốc độ (gói/s) phải > 0.");
            if (rounds <= 0) throw new IllegalArgumentException("Số vòng phát phải > 0.");
            if (ttl < 0 || ttl > 255) throw new IllegalArgumentException("TTL phải từ 0 đến 255.");
            if (enableNack) {
                nackPort = Integer.parseInt(ui.txtNackPort.getText().trim());
            }
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(ui, "Cấu hình không hợp lệ: " + ex.getMessage());
            return;
        }

        int finalNackPort = nackPort;
        int finalTtl = ttl;
        String nicItem = (String) ui.cboInterface.getSelectedItem();
        int fileId = (int) (selectedFile.getName().hashCode() ^ (selectedFile.length() & 0xFFFFFFFFL));
        long fileSize = selectedFile.length();
        int totalBlocks = (int) Math.ceil((double) fileSize / blockSize);
        ui.lblTotalBlocks.setText(String.valueOf(totalBlocks));

        running.set(true);
        ui.btnStartMulticast.setEnabled(false);
        ui.btnStopMulticast.setEnabled(true);
        synchronized (nackLock) { nackQueue.clear(); }

        sendThread = new Thread(() -> runSenderLoop(groupIp, mcPort, finalNackPort, enableNack, nicItem,
                fileId, fileSize, blockSize, totalBlocks, pps, rounds, finalTtl), "MC-Sender");
        sendThread.start();
    }

    private void runSenderLoop(String groupIp, int mcPort, int nackPort, boolean enableNack, String nicItem,
                               int fileId, long fileSize, int blockSize, int totalBlocks, int pps, int rounds, int ttl) {
        long startNs = System.nanoTime();
        long sentPackets = 0;
        long nackResent = 0;

        File csvFile = prepareCsvLog("sender_gui");

        try {
            InetAddress group = InetAddress.getByName(groupIp);
            mcSocket = new MulticastSocket();
            mcSocket.setTimeToLive(ttl);
            NetworkInterface nic = PacketCodec.resolveNic(nicItem);
            if (nic != null) {
                mcSocket.setNetworkInterface(nic);
            }

            if (enableNack) {
                nackSocket = new DatagramSocket(nackPort);
                startNackListener(fileId, totalBlocks);
                log("Đang lắng nghe NACK unicast (ID: " + PacketCodec.MAGIC_STRING + ") tại cổng UDP " + nackPort);
            }

            PacketCodec.MetaPacket meta = new PacketCodec.MetaPacket(
                    fileId, totalBlocks, blockSize, fileSize, selectedSha256, selectedFile.getName());
            byte[] metaBytes = PacketCodec.encodeMeta(meta);
            DatagramPacket metaPkt = new DatagramPacket(metaBytes, metaBytes.length, group, mcPort);

            for (int i = 0; i < 3 && running.get(); i++) {
                mcSocket.send(metaPkt);
                Thread.sleep(50);
            }

            long intervalNs = 1_000_000_000L / Math.max(1, pps);
            long nextSendNs = System.nanoTime();
            long lastUiMs = 0;
            long lastMetaMs = 0;

            byte[] blockBuf = new byte[blockSize];
            log("Bắt đầu phát Multicast [ID=" + PacketCodec.MAGIC_STRING + ", TTL=" + ttl + "] tới "
                    + groupIp + ":" + mcPort + " | " + totalBlocks + " khối | " + pps + " gói/s | " + rounds + " vòng.");

            try (RandomAccessFile raf = new RandomAccessFile(selectedFile, "r");
                 PrintWriter csv = new PrintWriter(new OutputStreamWriter(new FileOutputStream(csvFile), StandardCharsets.UTF_8))) {

                csv.println("timestamp,round,sent_packets,nack_resent,elapsed_sec,rate_pps,ttl");

                for (int r = 1; r <= rounds && running.get(); r++) {
                    final int roundNo = r;
                    SwingUtilities.invokeLater(() -> ui.lblCurrentRound.setText(roundNo + " / " + rounds));
                    log("--- Vòng phát " + r + "/" + rounds + " ---");

                    for (int seq = 0; seq < totalBlocks && running.get(); seq++) {
                        long nowMs = System.currentTimeMillis();
                        if (nowMs - lastMetaMs >= 1000) {
                            mcSocket.send(metaPkt);
                            lastMetaMs = nowMs;
                        }

                        int nackBurst = 0;
                        while (enableNack && running.get() && nackBurst < 16) {
                            Integer nackSeq;
                            synchronized (nackLock) {
                                nackSeq = nackQueue.pollFirst();
                            }
                            if (nackSeq == null) break;
                            int readLen = readBlock(raf, nackSeq, blockSize, fileSize, blockBuf);
                            if (readLen > 0) {
                                byte[] dpBytes = PacketCodec.encodeData(fileId, nackSeq, totalBlocks, blockBuf, readLen);
                                mcSocket.send(new DatagramPacket(dpBytes, dpBytes.length, group, mcPort));
                                sentPackets++;
                                nackResent++;
                                nackBurst++;
                                nextSendNs = pace(nextSendNs, intervalNs);
                            }
                        }

                        int readLen = readBlock(raf, seq, blockSize, fileSize, blockBuf);
                        if (readLen > 0) {
                            byte[] dpBytes = PacketCodec.encodeData(fileId, seq, totalBlocks, blockBuf, readLen);
                            mcSocket.send(new DatagramPacket(dpBytes, dpBytes.length, group, mcPort));
                            sentPackets++;
                            nextSendNs = pace(nextSendNs, intervalNs);
                        }

                        if (nowMs - lastUiMs >= 200) {
                            double elapsed = (System.nanoTime() - startNs) / 1e9;
                            long sp = sentPackets;
                            long nr = nackResent;
                            SwingUtilities.invokeLater(() -> {
                                ui.lblSentPackets.setText(String.valueOf(sp));
                                ui.lblNackResent.setText(String.valueOf(nr));
                                ui.lblElapsedTime.setText(String.format("%.2f", elapsed));
                            });
                            lastUiMs = nowMs;
                        }
                    }

                    double roundSec = (System.nanoTime() - startNs) / 1e9;
                    csv.printf(Locale.US, "%s,%d,%d,%d,%.3f,%d,%d%n",
                            new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date()),
                            r, sentPackets, nackResent, roundSec, pps, ttl);
                    csv.flush();
                }

                if (enableNack && running.get()) {
                    long graceEnd = System.currentTimeMillis() + 5000;
                    while (running.get() && System.currentTimeMillis() < graceEnd) {
                        Integer nackSeq;
                        synchronized (nackLock) {
                            nackSeq = nackQueue.pollFirst();
                        }
                        if (nackSeq == null) {
                            Thread.sleep(100);
                            continue;
                        }
                        graceEnd = System.currentTimeMillis() + 2000;
                        int readLen = readBlock(raf, nackSeq, blockSize, fileSize, blockBuf);
                        if (readLen > 0) {
                            byte[] dpBytes = PacketCodec.encodeData(fileId, nackSeq, totalBlocks, blockBuf, readLen);
                            mcSocket.send(new DatagramPacket(dpBytes, dpBytes.length, group, mcPort));
                            sentPackets++;
                            nackResent++;
                            nextSendNs = pace(nextSendNs, intervalNs);
                        }
                    }
                }
            }

            double totalSec = (System.nanoTime() - startNs) / 1e9;
            long spFinal = sentPackets;
            long nrFinal = nackResent;
            SwingUtilities.invokeLater(() -> {
                ui.lblSentPackets.setText(String.valueOf(spFinal));
                ui.lblNackResent.setText(String.valueOf(nrFinal));
                ui.lblElapsedTime.setText(String.format("%.2f", totalSec));
                ui.compareModel.addRow(new Object[]{
                        "-", "Multicast (TTL=" + ttl + ")", pps, String.format("%.2f", totalSec),
                        rounds + " vòng, bù NACK: " + nrFinal
                });
            });
            log("Hoàn tất phát Multicast trong " + String.format("%.2f", totalSec) + " giây. Log CSV: " + csvFile.getPath());
        } catch (Exception ex) {
            if (running.get()) log("Lỗi phát Multicast: " + ex.getMessage());
        } finally {
            stopMulticast();
        }
    }

    private void startNackListener(int expectedFileId, int totalBlocks) {
        nackThread = new Thread(() -> {
            byte[] buf = new byte[4096];
            while (running.get() && nackSocket != null && !nackSocket.isClosed()) {
                try {
                    DatagramPacket pkt = new DatagramPacket(buf, buf.length);
                    nackSocket.receive(pkt);
                    PacketCodec.NackPacket nack = PacketCodec.decodeNack(
                            pkt.getData(), pkt.getLength(), pkt.getSocketAddress());
                    if (nack.fileId != expectedFileId) continue;
                    List<Integer> missing = PacketCodec.parseRanges(nack.ranges, totalBlocks);
                    int added = 0;
                    synchronized (nackLock) {
                        for (int idx : missing) {
                            if (nackQueue.add(idx)) added++;
                        }
                    }
                    if (!missing.isEmpty()) {
                        log("Nhận NACK từ " + pkt.getAddress().getHostAddress() + " [" + nack.ranges
                                + "] (gộp thêm " + added + " khối)");
                    }
                } catch (PacketCodec.InvalidMagicException ex) {
                    if (running.get()) log(ex.getMessage());
                } catch (IOException ex) {
                    if (running.get()) log("Lỗi nhận NACK: " + ex.getMessage());
                }
            }
        }, "NACK-Listener");
        nackThread.start();
    }

    private int readBlock(RandomAccessFile raf, int seq, int blockSize, long fileSize, byte[] buf) throws IOException {
        long offset = (long) seq * blockSize;
        if (offset >= fileSize) return 0;
        raf.seek(offset);
        int toRead = (int) Math.min(blockSize, fileSize - offset);
        raf.readFully(buf, 0, toRead);
        return toRead;
    }

    private long pace(long nextSendNs, long intervalNs) throws InterruptedException {
        long now = System.nanoTime();
        long waitNs = nextSendNs - now;
        if (waitNs > 1_000_000L) {
            Thread.sleep(waitNs / 1_000_000L, (int) (waitNs % 1_000_000L));
        } else {
            while (System.nanoTime() < nextSendNs) {
                Thread.onSpinWait();
            }
        }
        long next = nextSendNs + intervalNs;
        long after = System.nanoTime();
        return Math.max(next, after - intervalNs);
    }

    private void stopMulticast() {
        running.set(false);
        if (mcSocket != null && !mcSocket.isClosed()) mcSocket.close();
        if (nackSocket != null && !nackSocket.isClosed()) nackSocket.close();
        SwingUtilities.invokeLater(() -> {
            ui.btnStartMulticast.setEnabled(true);
            ui.btnStopMulticast.setEnabled(false);
        });
    }

    private void runTcpBenchmark() {
        if (selectedFile == null || !selectedFile.isFile()) {
            JOptionPane.showMessageDialog(ui, "Vui lòng chọn tệp trước khi chạy đối chứng TCP.");
            return;
        }
        String targetsRaw = ui.txtTcpTargets.getText().trim();
        if (targetsRaw.isEmpty()) {
            JOptionPane.showMessageDialog(ui, "Nhập danh sách IP:Port các máy nhận (cách nhau dấu phẩy).");
            return;
        }
        String[] targets = targetsRaw.split(",");
        ui.btnRunTcpTest.setEnabled(false);

        new Thread(() -> {
            long startNs = System.nanoTime();
            int success = 0;
            byte[] buf = new byte[64 * 1024];
            try {
                for (String raw : targets) {
                    String t = raw.trim();
                    if (t.isEmpty()) continue;
                    String[] hp = t.split(":");
                    if (hp.length != 2) {
                        log("Bỏ qua địa chỉ TCP sai định dạng (cần IP:Port): " + t);
                        continue;
                    }
                    String host = hp[0].trim();
                    int port = Integer.parseInt(hp[1].trim());
                    log("TCP đang gửi tới " + host + ":" + port + "...");
                    try (Socket sock = new Socket(host, port);
                         DataOutputStream dos = new DataOutputStream(new BufferedOutputStream(sock.getOutputStream()));
                         DataInputStream dis = new DataInputStream(sock.getInputStream());
                         InputStream is = new BufferedInputStream(new FileInputStream(selectedFile))) {
                        dos.writeUTF(selectedFile.getName());
                        dos.writeLong(selectedFile.length());
                        int r;
                        while ((r = is.read(buf)) != -1) {
                            dos.write(buf, 0, r);
                        }
                        dos.flush();
                        // Wait for 1-byte application ACK from TcpReceiver so timing includes full disk flush
                        dis.read();
                        success++;
                        log("TCP gửi xong & nhận ACK từ " + host + ":" + port);
                    }
                }
                double sec = (System.nanoTime() - startNs) / 1e9;
                int finalSuccess = success;
                SwingUtilities.invokeLater(() -> ui.compareModel.addRow(new Object[]{
                        finalSuccess, "TCP tuần tự", "Max", String.format("%.2f", sec), "Gửi lần lượt (có ACK)"
                }));
                log("Hoàn tất đối chứng TCP tới " + success + " máy trong " + String.format("%.2f", sec) + " s.");
            } catch (Exception ex) {
                log("Lỗi TCP benchmark: " + ex.getMessage());
            } finally {
                SwingUtilities.invokeLater(() -> ui.btnRunTcpTest.setEnabled(true));
            }
        }, "TCP-Benchmark").start();
    }

    private File prepareCsvLog(String prefix) {
        File logsDir = new File("logs");
        if (!logsDir.exists()) logsDir.mkdirs();
        String ts = new SimpleDateFormat("yyyyMMdd_HHmmss").format(new Date());
        return new File(logsDir, prefix + "_" + ts + ".csv");
    }

    private void log(String msg) {
        String line = "[" + timeFmt.format(new Date()) + "] " + msg + "\n";
        SwingUtilities.invokeLater(() -> {
            ui.txtLog.append(line);
            ui.txtLog.setCaretPosition(ui.txtLog.getDocument().getLength());
        });
    }
}
