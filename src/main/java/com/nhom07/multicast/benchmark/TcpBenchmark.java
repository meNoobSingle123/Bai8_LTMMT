package com.nhom07.multicast.benchmark;

import com.nhom07.multicast.core.NetworkUtils;
import com.nhom07.multicast.core.ProtocolConfig;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Doi chung TCP (Phi - BT03 Nhom 07): gui TUAN TU cung mot tep (>= 20 MB) toi 1, 2, 3 may nhan
 * va luu thoi gian vao logs/tcp_benchmark.csv.
 *
 * <pre>
 * May nhan (B, C, D):
 *   java -cp target/classes com.nhom07.multicast.benchmark.TcpBenchmark server [port=5072] [saveDir=received_tcp]
 * May gui (A):
 *   java -cp target/classes com.nhom07.multicast.benchmark.TcpBenchmark client &lt;file|auto&gt; &lt;ip:port&gt; [ip:port] [ip:port]
 * </pre>
 * "auto" = dung/tao tep mau test_20mb.bin (20 MB) giong SenderApp.
 * Thoi gian moi may tinh den khi may nhan xac nhan (ACK 1 byte) da nhan du du lieu.
 */
public class TcpBenchmark {

    public static final int DEFAULT_TCP_PORT = ProtocolConfig.MULTICAST_PORT + 2; // 5072
    private static final long MIN_SIZE = 20L * 1024 * 1024;
    private static final int BUF = 64 * 1024;
    private static final String CSV_HEADER =
            "timestamp,file_name,file_size_bytes,num_receivers,elapsed_seconds,throughput_mbps,per_host_seconds";

    public static void main(String[] args) throws Exception {
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            usage();
            return;
        }
        switch (args[0].toLowerCase()) {
            case "server":
                runServer(args);
                break;
            case "client":
                runClient(args);
                break;
            default:
                usage();
        }
    }

    private static void usage() {
        System.out.println("TcpBenchmark - Nhom 07 (BT03)");
        System.out.println("  server [port=" + DEFAULT_TCP_PORT + "] [saveDir=received_tcp]");
        System.out.println("  client <file|auto> <ip:port> [ip:port] [ip:port]");
    }

    // ------------------------------------------------------------------ server
    private static void runServer(String[] args) throws IOException {
        int port = args.length > 1 ? Integer.parseInt(args[1]) : DEFAULT_TCP_PORT;
        File dir = new File(args.length > 2 ? args[2] : "received_tcp");
        dir.mkdirs();
        try (ServerSocket server = new ServerSocket(port)) {
            System.out.println("TCP receiver dang nghe cong " + port + " -> " + dir.getAbsolutePath());
            while (true) {
                try (Socket s = server.accept()) {
                    System.out.println("Ket noi tu " + s.getRemoteSocketAddress());
                    DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream(), BUF));
                    String name = new File(in.readUTF()).getName();
                    long size = in.readLong();
                    long remain = size;
                    byte[] buf = new byte[BUF];
                    long t0 = System.nanoTime();
                    try (OutputStream out = new BufferedOutputStream(new FileOutputStream(new File(dir, name)), BUF)) {
                        while (remain > 0) {
                            int r = in.read(buf, 0, (int) Math.min(buf.length, remain));
                            if (r < 0) {
                                break;
                            }
                            out.write(buf, 0, r);
                            remain -= r;
                        }
                    }
                    boolean ok = remain == 0;
                    s.getOutputStream().write(ok ? 1 : 0);
                    s.getOutputStream().flush();
                    System.out.printf(Locale.US, "%s %s (%d/%d byte) trong %.3f s%n",
                            ok ? "OK" : "THIEU", name, size - remain, size, (System.nanoTime() - t0) / 1e9);
                } catch (IOException ex) {
                    System.out.println("Loi: " + ex.getMessage());
                }
            }
        }
    }

    // ------------------------------------------------------------------ client
    private static void runClient(String[] args) throws IOException {
        if (args.length < 3) {
            usage();
            return;
        }
        File file;
        if (args[1].equalsIgnoreCase("auto")) {
            file = new File("test_20mb.bin");
            if (!file.exists() || file.length() < MIN_SIZE) {
                System.out.println("Dang tao tep mau 20 MB: " + file.getAbsolutePath());
                NetworkUtils.generateSampleFile(file, 20);
            }
        } else {
            file = new File(args[1]);
        }
        if (!file.isFile()) {
            System.err.println("Khong tim thay tep: " + file.getAbsolutePath());
            return;
        }
        if (file.length() < MIN_SIZE) {
            System.err.printf(Locale.US, "CANH BAO: tep chi %.2f MB, de bai yeu cau >= 20 MB.%n",
                    file.length() / 1048576.0);
        }

        List<String> targets = new ArrayList<>();
        for (int i = 2; i < args.length; i++) {
            for (String t : args[i].split(",")) {
                if (!t.trim().isEmpty()) {
                    targets.add(t.trim());
                }
            }
        }

        byte[] buf = new byte[BUF];
        int okCount = 0;
        StringBuilder perHost = new StringBuilder();
        long startNs = System.nanoTime();

        for (String target : targets) {
            int idx = target.lastIndexOf(':');
            if (idx <= 0) {
                System.out.println("Bo qua dia chi sai dinh dang (can ip:port): " + target);
                continue;
            }
            String host = target.substring(0, idx);
            int port = Integer.parseInt(target.substring(idx + 1));
            System.out.println("Dang gui TCP toi " + host + ":" + port + " ...");
            long t0 = System.nanoTime();
            try (Socket sock = new Socket()) {
                sock.connect(new InetSocketAddress(host, port), 5000);
                sock.setTcpNoDelay(true);
                DataOutputStream dos = new DataOutputStream(new BufferedOutputStream(sock.getOutputStream(), BUF));
                DataInputStream dis = new DataInputStream(sock.getInputStream());
                try (InputStream is = new BufferedInputStream(new FileInputStream(file), BUF)) {
                    dos.writeUTF(file.getName());
                    dos.writeLong(file.length());
                    int r;
                    while ((r = is.read(buf)) != -1) {
                        dos.write(buf, 0, r);
                    }
                    dos.flush();
                }
                int ack = dis.read();
                if (ack != 1) {
                    System.out.println("May " + host + " khong xac nhan du du lieu (ack=" + ack + ")");
                    continue;
                }
                okCount++;
                double sec = (System.nanoTime() - t0) / 1e9;
                perHost.append(host).append('=').append(String.format(Locale.US, "%.3f", sec)).append("s ");
                System.out.printf(Locale.US, "Hoan tat %s:%d trong %.3f giay%n", host, port, sec);
            } catch (IOException ex) {
                System.out.println("Loi gui toi " + target + ": " + ex.getMessage());
            }
        }

        double elapsed = (System.nanoTime() - startNs) / 1e9;
        double totalMbit = file.length() * (double) okCount * 8 / 1e6;
        double mbps = elapsed > 0 ? totalMbit / elapsed : 0;
        System.out.printf(Locale.US, "Tong thoi gian gui tuan tu toi %d may: %.3f giay (%.1f Mbit/s tong)%n",
                okCount, elapsed, mbps);
        appendCsv(file, okCount, elapsed, mbps, perHost.toString().trim());
    }

    private static void appendCsv(File file, int receivers, double elapsed, double mbps, String perHost)
            throws IOException {
        File logDir = new File("logs");
        logDir.mkdirs();
        File csv = new File(logDir, "tcp_benchmark.csv");
        boolean header = !csv.exists() || csv.length() == 0;
        String ts = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());
        try (PrintWriter pw = new PrintWriter(
                new OutputStreamWriter(new FileOutputStream(csv, true), StandardCharsets.UTF_8))) {
            if (header) {
                pw.println(CSV_HEADER);
            }
            pw.printf(Locale.US, "%s,%s,%d,%d,%.3f,%.2f,\"%s\"%n",
                    ts, file.getName(), file.length(), receivers, elapsed, mbps, perHost);
        }
        System.out.println("Da ghi ket qua vao: " + csv.getAbsolutePath());
    }
}
