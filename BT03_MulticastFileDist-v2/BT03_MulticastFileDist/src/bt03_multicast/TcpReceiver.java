package bt03_multicast;

import java.io.*;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;

/**
 * TCP Receiver Server dùng cho bài đối chứng TCP 1, 2, 3 máy của BT03.
 * Chạy trên các máy nhận Windows/macOS trước khi bấm "Chạy đối chứng TCP" trên SenderFrame hoặc TcpBenchmark.
 *
 * Chạy mẫu:
 *   java bt03_multicast.TcpReceiver 5072 received_tcp
 */
public class TcpReceiver {

    public static void main(String[] args) throws Exception {
        System.setProperty("java.net.preferIPv4Stack", "true");
        Scanner sc = new Scanner(System.in, StandardCharsets.UTF_8.name());

        int port;
        String saveDir;
        if (args.length >= 2) {
            port = Integer.parseInt(args[0]);
            saveDir = args[1];
        } else if (args.length == 1) {
            port = Integer.parseInt(args[0]);
            saveDir = "received_tcp";
        } else {
            System.out.print("Nhập cổng TCP lắng nghe [mặc định " + PacketCodec.DEFAULT_TCP_PORT + "]: ");
            String pStr = sc.nextLine().trim();
            port = pStr.isEmpty() ? PacketCodec.DEFAULT_TCP_PORT : Integer.parseInt(pStr);
            System.out.print("Thư mục lưu tệp [mặc định received_tcp]: ");
            String dStr = sc.nextLine().trim();
            saveDir = dStr.isEmpty() ? "received_tcp" : dStr;
        }

        File outDir = new File(saveDir);
        if (!outDir.exists()) outDir.mkdirs();

        try (ServerSocket server = new ServerSocket(port)) {
            System.out.println("[TcpReceiver] Đang lắng nghe TCP tại cổng " + port + ", lưu tại: " + outDir.getAbsolutePath());
            byte[] buf = new byte[64 * 1024];

            while (true) {
                try (Socket client = server.accept();
                     DataInputStream dis = new DataInputStream(new BufferedInputStream(client.getInputStream()));
                     DataOutputStream dos = new DataOutputStream(client.getOutputStream())) {

                    String fileName = dis.readUTF();
                    long fileSize = dis.readLong();
                    File outFile = new File(outDir, new File(fileName).getName());

                    long startNs = System.nanoTime();
                    long remaining = fileSize;
                    try (OutputStream fos = new BufferedOutputStream(new FileOutputStream(outFile))) {
                        while (remaining > 0) {
                            int r = dis.read(buf, 0, (int) Math.min(buf.length, remaining));
                            if (r == -1) throw new EOFException("Mất kết nối TCP khi còn " + remaining + " byte.");
                            fos.write(buf, 0, r);
                            remaining -= r;
                        }
                        fos.flush();
                    }

                    // Send 1-byte application ACK after file is completely flushed to disk
                    dos.writeByte(1);
                    dos.flush();

                    double sec = (System.nanoTime() - startNs) / 1e9;
                    String sha = PacketCodec.computeSha256(outFile);
                    System.out.printf("[TcpReceiver] Nhận xong %s (%d bytes) từ %s trong %.3f s | SHA-256=%s%n",
                            outFile.getName(), fileSize, client.getRemoteSocketAddress(), sec, sha);
                } catch (Exception ex) {
                    System.err.println("[TcpReceiver] Lỗi phiên nhận: " + ex.getMessage());
                }
            }
        }
    }
}
