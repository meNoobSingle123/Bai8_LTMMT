package bt03_multicast;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import javax.swing.*;

public class ReceiverController {

    private final ReceiverFrame ui;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private MulticastSocket mcSocket;
    private InetAddress groupAddr;
    private NetworkInterface selectedNic;
    private Thread recvThread;
    private Thread nackThread;

    private volatile int currentFileId = 0;
    private volatile int totalBlocks = 0;
    private volatile int blockSize = 0;
    private volatile long fileSize = 0;
    private volatile String expectedSha = "";
    private volatile String fileName = "";
    private volatile InetAddress senderAddress = null;
    private BitSet receivedBlocks;
    private RandomAccessFile outRaf;
    private File outFile;
    private volatile boolean verified = false;
    private volatile long receiveStartNs = 0L;
    private volatile int highestSeqSeen = -1;
    private volatile boolean wrappedAround = false;

    private final AtomicLong receivedDataPackets = new AtomicLong(0);
    private final AtomicLong duplicatePackets = new AtomicLong(0);
    private final AtomicLong badIdPackets = new AtomicLong(0);

    private final Random random = new Random();
    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm:ss");

    public ReceiverController(ReceiverFrame ui) {
        this.ui = ui;
        bindEvents();
        refreshNics();
    }

    private void bindEvents() {
        ui.btnRefreshNic.addActionListener(e -> refreshNics());
        ui.btnChooseDir.addActionListener(e -> chooseDir());
        ui.btnJoin.addActionListener(e -> joinAndReceive());
        ui.btnLeave.addActionListener(e -> leaveAndStop());
        ui.btnSendNackNow.addActionListener(e -> sendNackOnce());
        ui.btnClearLog.addActionListener(e -> ui.txtLog.setText(""));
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

    private void chooseDir() {
        JFileChooser fc = new JFileChooser();
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (fc.showOpenDialog(ui) == JFileChooser.APPROVE_OPTION) {
            ui.txtSaveDir.setText(fc.getSelectedFile().getAbsolutePath());
        }
    }

    private void joinAndReceive() {
        if (running.get()) return;
        String groupIp = ui.txtGroupIp.getText().trim();
        String saveDir = ui.txtSaveDir.getText().trim();
        int mcPort;
        try {
            if (groupIp.isEmpty()) throw new IllegalArgumentException("Chưa nhập Group IP.");
            if (saveDir.isEmpty()) throw new IllegalArgumentException("Chưa chọn thư mục lưu tệp.");
            mcPort = Integer.parseInt(ui.txtMulticastPort.getText().trim());
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(ui, "Cấu hình không hợp lệ: " + ex.getMessage());
            return;
        }

        File saveDirFile = new File(saveDir);
        if (!saveDirFile.exists() && !saveDirFile.mkdirs()) {
            JOptionPane.showMessageDialog(ui, "Không thể tạo thư mục lưu tệp: " + saveDir);
            return;
        }

        try {
            groupAddr = InetAddress.getByName(groupIp);
            selectedNic = PacketCodec.resolveNic((String) ui.cboInterface.getSelectedItem());
            if (selectedNic == null) {
                List<String> nics = PacketCodec.listNetworkInterfaces();
                if (!nics.isEmpty()) {
                    selectedNic = PacketCodec.resolveNic(nics.get(0));
                }
            }
            if (selectedNic == null) {
                throw new SocketException("Không tìm thấy card mạng hỗ trợ multicast.");
            }
            mcSocket = new MulticastSocket(mcPort);
            mcSocket.setReuseAddress(true);
            mcSocket.setReceiveBufferSize(4 * 1024 * 1024);
            mcSocket.joinGroup(new InetSocketAddress(groupAddr, mcPort), selectedNic);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(ui, "Không thể tham gia nhóm multicast: " + ex.getMessage());
            return;
        }

        resetReceiveState();
        running.set(true);
        ui.btnJoin.setEnabled(false);
        ui.btnLeave.setEnabled(true);
        log("Đã tham gia nhóm " + groupIp + ":" + mcPort + " trên card " + selectedNic.getName()
                + " (chỉ nhận gói ID=" + PacketCodec.MAGIC_STRING + "), đang chờ gói META...");

        recvThread = new Thread(() -> receiveLoop(saveDir), "MC-Receiver");
        recvThread.start();

        nackThread = new Thread(this::autoNackLoop, "Auto-NACK");
        nackThread.start();
    }

    private void resetReceiveState() {
        closeRaf();
        currentFileId = 0;
        totalBlocks = 0;
        blockSize = 0;
        fileSize = 0;
        expectedSha = "";
        fileName = "";
        senderAddress = null;
        receivedBlocks = null;
        outFile = null;
        verified = false;
        receiveStartNs = 0L;
        highestSeqSeen = -1;
        wrappedAround = false;
        receivedDataPackets.set(0);
        duplicatePackets.set(0);
        badIdPackets.set(0);
        SwingUtilities.invokeLater(() -> {
            ui.lblFileName.setText("-");
            ui.lblFileSize.setText("-");
            ui.lblTotalBlocks.setText("-");
            ui.lblExpectedSha.setText("-");
            ui.lblActualSha.setText("-");
            ui.lblShaStatus.setText("-");
            ui.progressBar.setValue(0);
            ui.lblReceivedBlocks.setText("-");
            ui.lblMissingCount.setText("-");
            ui.txtMissingRanges.setText("");
        });
    }

    private void receiveLoop(String saveDir) {
        byte[] buf = new byte[PacketCodec.MAX_PACKET_SIZE];
        long lastUiMs = 0;

        while (running.get() && mcSocket != null && !mcSocket.isClosed()) {
            try {
                DatagramPacket pkt = new DatagramPacket(buf, buf.length);
                mcSocket.receive(pkt);
                byte type = PacketCodec.validateAndPeekType(pkt.getData(), pkt.getLength(), pkt.getSocketAddress());

                if (type == PacketCodec.TYPE_META) {
                    PacketCodec.MetaPacket meta = PacketCodec.decodeMeta(
                            pkt.getData(), pkt.getLength(), pkt.getSocketAddress());
                    if (currentFileId != meta.fileId) {
                        closeRaf();
                        currentFileId = meta.fileId;
                        totalBlocks = meta.totalBlocks;
                        blockSize = meta.blockSize;
                        fileSize = meta.fileSize;
                        expectedSha = meta.sha256;
                        fileName = meta.fileName;
                        senderAddress = pkt.getAddress();
                        receivedBlocks = new BitSet(totalBlocks);
                        verified = false;
                        receiveStartNs = System.nanoTime();
                        highestSeqSeen = -1;
                        wrappedAround = false;
                        receivedDataPackets.set(0);
                        duplicatePackets.set(0);

                        outFile = new File(saveDir, fileName);
                        outRaf = new RandomAccessFile(outFile, "rw");
                        outRaf.setLength(fileSize);

                        SwingUtilities.invokeLater(() -> {
                            ui.lblFileName.setText(fileName);
                            ui.lblFileSize.setText(PacketCodec.formatBytes(fileSize));
                            ui.lblTotalBlocks.setText(String.valueOf(totalBlocks));
                            ui.lblExpectedSha.setText(expectedSha);
                            ui.lblActualSha.setText("-");
                            ui.lblShaStatus.setText("Đang nhận...");
                        });
                        log("Nhận META tệp: " + fileName + " (" + totalBlocks + " khối) từ " + senderAddress.getHostAddress());
                    }
                } else if (type == PacketCodec.TYPE_DATA && outRaf != null && !verified) {
                    PacketCodec.DataPacket dp = PacketCodec.decodeData(
                            pkt.getData(), pkt.getLength(), pkt.getSocketAddress());
                    if (dp.fileId != currentFileId || dp.seq < 0 || dp.seq >= totalBlocks) continue;
                    receivedDataPackets.incrementAndGet();
                    if (dp.seq > highestSeqSeen) {
                        highestSeqSeen = dp.seq;
                    } else if (highestSeqSeen - dp.seq > totalBlocks / 2) {
                        // Carousel wrapped around to a new round
                        wrappedAround = true;
                    }
                    if (!receivedBlocks.get(dp.seq)) {
                        long offset = (long) dp.seq * blockSize;
                        outRaf.seek(offset);
                        outRaf.write(dp.data, 0, dp.dataLen);
                        receivedBlocks.set(dp.seq);
                    } else {
                        duplicatePackets.incrementAndGet();
                    }

                    long nowMs = System.currentTimeMillis();
                    int got = receivedBlocks.cardinality();
                    if (nowMs - lastUiMs >= 150 || got == totalBlocks) {
                        updateProgressUi(got);
                        lastUiMs = nowMs;
                    }

                    if (got == totalBlocks) {
                        verifyCompleteFile();
                    }
                }
            } catch (PacketCodec.InvalidMagicException ex) {
                badIdPackets.incrementAndGet();
                if (running.get()) {
                    log(ex.getMessage() + " (Tổng gói sai ID: " + badIdPackets.get() + ")");
                }
            } catch (IOException ex) {
                if (running.get()) {
                    log("Bỏ qua gói lỗi / sai định dạng: " + ex.getMessage());
                }
            }
        }
    }

    private void updateProgressUi(int got) {
        int total = totalBlocks;
        int missing = total - got;
        int pct = total > 0 ? (int) ((got * 100L) / total) : 0;
        String ranges = (missing > 0) ? PacketCodec.formatRanges(receivedBlocks, total, 400) : "";
        SwingUtilities.invokeLater(() -> {
            ui.progressBar.setValue(pct);
            ui.lblReceivedBlocks.setText(got + " / " + total);
            ui.lblMissingCount.setText(String.valueOf(missing));
            ui.txtMissingRanges.setText(ranges);
        });
    }

    private void verifyCompleteFile() {
        verified = true;
        double elapsedSec = (System.nanoTime() - receiveStartNs) / 1e9;
        closeRaf();
        log("Đã nhận đủ " + totalBlocks + " khối trong " + String.format("%.2f", elapsedSec)
                + " giây. Đang kiểm tra SHA-256...");
        new Thread(() -> {
            try {
                String actual = PacketCodec.computeSha256(outFile);
                boolean ok = actual.equalsIgnoreCase(expectedSha);
                SwingUtilities.invokeLater(() -> {
                    ui.lblActualSha.setText(actual);
                    ui.lblShaStatus.setText(ok ? "KHỚP SHA-256 (HỢP LỆ)" : "LỖI SHA-256 (HỎNG)");
                    ui.txtMissingRanges.setText("");
                });
                log(ok ? "THÀNH CÔNG: SHA-256 khớp hoàn toàn!" : "THẤT BẠI: SHA-256 không khớp!");
                writeReceiverCsv(elapsedSec, ok);
            } catch (Exception ex) {
                log("Lỗi kiểm tra SHA-256: " + ex.getMessage());
            }
        }, "SHA-Verify").start();
    }

    private void writeReceiverCsv(double elapsedSec, boolean shaOk) {
        File logsDir = new File("logs");
        if (!logsDir.exists()) logsDir.mkdirs();
        String tsFile = new SimpleDateFormat("yyyyMMdd_HHmmss").format(new Date());
        File csv = new File(logsDir, "receiver_gui_" + tsFile + ".csv");
        String host = "unknown";
        try { host = InetAddress.getLocalHost().getHostName(); } catch (Exception ignored) {}
        try (PrintWriter pw = new PrintWriter(new OutputStreamWriter(new FileOutputStream(csv), StandardCharsets.UTF_8))) {
            pw.println("timestamp,hostname,file_name,total_blocks,received_data_packets,duplicate_packets,bad_id_packets,elapsed_sec,sha256_ok");
            pw.printf(Locale.US, "%s,%s,%s,%d,%d,%d,%d,%.3f,%s%n",
                    new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date()),
                    host, fileName, totalBlocks, receivedDataPackets.get(),
                    duplicatePackets.get(), badIdPackets.get(), elapsedSec, shaOk);
            log("Đã xuất log CSV: " + csv.getPath());
        } catch (IOException ex) {
            log("Lỗi ghi CSV receiver: " + ex.getMessage());
        }
    }

    private void autoNackLoop() {
        while (running.get()) {
            try {
                Thread.sleep(1000);
                if (!ui.chkAutoNack.isSelected() || verified || receivedBlocks == null || senderAddress == null) {
                    continue;
                }
                int got = receivedBlocks.cardinality();
                if (got == 0 || got >= totalBlocks) continue;

                int maxDelay = 300;
                String delayText = ui.txtNackDelayMaxMs.getText().trim();
                if (!delayText.isEmpty()) {
                    try { maxDelay = Math.max(0, Integer.parseInt(delayText)); } catch (NumberFormatException ignored) {}
                }
                if (maxDelay > 0) {
                    Thread.sleep(random.nextInt(maxDelay + 1));
                }
                if (running.get() && !verified) {
                    sendNackOnce();
                }
            } catch (InterruptedException ignored) {
                break;
            }
        }
    }

    private void sendNackOnce() {
        if (verified || receivedBlocks == null || senderAddress == null) return;
        String nackPortText = ui.txtSenderNackPort.getText().trim();
        if (nackPortText.isEmpty()) return;
        int nackPort;
        try {
            nackPort = Integer.parseInt(nackPortText);
        } catch (NumberFormatException ex) {
            return;
        }
        // Only NACK blocks actually missed so far (up to highestSeqSeen), or full range after carousel wrap
        int nackLimit = wrappedAround ? totalBlocks : Math.min(totalBlocks, Math.max(0, highestSeqSeen + 1));
        if (nackLimit <= 0) return;
        String ranges = PacketCodec.formatRanges(receivedBlocks, nackLimit, 900);
        if (ranges.isEmpty()) return;

        try (DatagramSocket sock = new DatagramSocket()) {
            byte[] data = PacketCodec.encodeNack(currentFileId, ranges);
            DatagramPacket pkt = new DatagramPacket(data, data.length, senderAddress, nackPort);
            sock.send(pkt);
            log("Đã gửi NACK tới " + senderAddress.getHostAddress() + ":" + nackPort + " -> [" + ranges + "]");
        } catch (IOException ex) {
            log("Lỗi gửi NACK: " + ex.getMessage());
        }
    }

    private void leaveAndStop() {
        running.set(false);
        try {
            if (mcSocket != null && !mcSocket.isClosed() && groupAddr != null && selectedNic != null) {
                mcSocket.leaveGroup(new InetSocketAddress(groupAddr, mcSocket.getLocalPort()), selectedNic);
                mcSocket.close();
            }
        } catch (IOException ignored) {}
        closeRaf();
        SwingUtilities.invokeLater(() -> {
            ui.btnJoin.setEnabled(true);
            ui.btnLeave.setEnabled(false);
        });
        log("Đã rời nhóm multicast.");
    }

    private void closeRaf() {
        if (outRaf != null) {
            try { outRaf.close(); } catch (IOException ignored) {}
            outRaf = null;
        }
    }

    private void log(String msg) {
        String line = "[" + timeFmt.format(new Date()) + "] " + msg + "\n";
        SwingUtilities.invokeLater(() -> {
            ui.txtLog.append(line);
            ui.txtLog.setCaretPosition(ui.txtLog.getDocument().getLength());
        });
    }
}
