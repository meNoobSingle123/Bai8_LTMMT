package bt03_multicast;

import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * Tool CLI đối chứng TCP tuần tự cho 1, 2, 3... máy nhận và lưu kết quả vào logs/tcp_benchmark.csv.
 * Chạy mẫu:
 *   java bt03_multicast.TcpBenchmark <file_path> <host1:port1> [host2:port2] [host3:port3]
 */
public class TcpBenchmark {

    public static void main(String[] args) throws Exception {
        System.setProperty("java.net.preferIPv4Stack", "true");
        Scanner sc = new Scanner(System.in, StandardCharsets.UTF_8.name());
        String filePath;
        String targetsRaw;

        if (args.length >= 2) {
            filePath = args[0];
            StringBuilder sb = new StringBuilder();
            for (int i = 1; i < args.length; i++) {
                if (sb.length() > 0) sb.append(",");
                sb.append(args[i]);
            }
            targetsRaw = sb.toString();
        } else {
            System.out.print("Nhập đường dẫn tệp (>= 20 MB): ");
            filePath = sc.nextLine().trim();
            System.out.print("Nhập danh sách IP:Port máy nhận (cách nhau dấu phẩy): ");
            targetsRaw = sc.nextLine().trim();
        }

        File file = new File(filePath);
        if (!file.isFile()) {
            System.err.println("Không tìm thấy tệp: " + file.getAbsolutePath());
            return;
        }

        String[] targets = targetsRaw.split(",");
        List<String> validTargets = new ArrayList<>();
        for (String t : targets) {
            String trimmed = t.trim();
            if (!trimmed.isEmpty()) validTargets.add(trimmed);
        }
        if (validTargets.isEmpty()) {
            System.err.println("Chưa có địa chỉ IP:Port hợp lệ.");
            return;
        }

        long startNs = System.nanoTime();
        byte[] buf = new byte[64 * 1024];
        int sentCount = 0;

        for (String target : validTargets) {
            String[] hp = target.split(":");
            if (hp.length != 2) {
                System.out.println("Bỏ qua địa chỉ sai định dạng: " + target);
                continue;
            }
            String host = hp[0].trim();
            int port = Integer.parseInt(hp[1].trim());
            System.out.println("Đang gửi TCP tới " + host + ":" + port + " ...");
            try (Socket sock = new Socket(host, port);
                 DataOutputStream dos = new DataOutputStream(new BufferedOutputStream(sock.getOutputStream()));
                 DataInputStream dis = new DataInputStream(sock.getInputStream());
                 InputStream is = new BufferedInputStream(new FileInputStream(file))) {
                dos.writeUTF(file.getName());
                dos.writeLong(file.length());
                int r;
                while ((r = is.read(buf)) != -1) {
                    dos.write(buf, 0, r);
                }
                dos.flush();
                dis.read(); // Wait for 1-byte application ACK from TcpReceiver
                sentCount++;
                System.out.println("Hoàn tất gửi & nhận ACK từ " + host + ":" + port);
            }
        }

        double elapsedSec = (System.nanoTime() - startNs) / 1e9;
        System.out.printf("Tổng thời gian gửi tuần tự tới %d máy: %.3f giây%n", sentCount, elapsedSec);

        File logDir = new File("logs");
        if (!logDir.exists()) logDir.mkdirs();
        File csv = new File(logDir, "tcp_benchmark.csv");
        boolean writeHeader = !csv.exists() || csv.length() == 0;
        String ts = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());

        try (PrintWriter pw = new PrintWriter(new OutputStreamWriter(new FileOutputStream(csv, true), StandardCharsets.UTF_8))) {
            if (writeHeader) {
                pw.println("timestamp,file_name,file_size_bytes,num_receivers,elapsed_seconds");
            }
            pw.printf(Locale.US, "%s,%s,%d,%d,%.3f%n", ts, file.getName(), file.length(), sentCount, elapsedSec);
        }
        System.out.println("Đã ghi kết quả vào: " + csv.getAbsolutePath());
    }
}
