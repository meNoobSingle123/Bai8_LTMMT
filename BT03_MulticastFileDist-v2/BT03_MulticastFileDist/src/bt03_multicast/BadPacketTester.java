package bt03_multicast;

import java.net.DatagramPacket;
import java.net.InetAddress;
import java.net.MulticastSocket;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;

/**
 * Tool CLI bắn gói sai định dạng / sai định danh (ví dụ X071) vào nhóm multicast để kiểm thử Receiver lọc gói lỗi.
 */
public class BadPacketTester {

    public static void main(String[] args) throws Exception {
        Scanner sc = new Scanner(System.in, StandardCharsets.UTF_8.name());
        String groupIp;
        int port;
        String payload;
        int count;

        if (args.length >= 4) {
            groupIp = args[0];
            port = Integer.parseInt(args[1]);
            payload = args[2];
            count = Integer.parseInt(args[3]);
        } else {
            System.out.print("Nhập Group IP (vd 239.255.7.1): ");
            groupIp = sc.nextLine().trim();
            System.out.print("Nhập Port multicast (vd 5070): ");
            port = Integer.parseInt(sc.nextLine().trim());
            System.out.print("Nhập nội dung gói lỗi (vd X071): ");
            payload = sc.nextLine().trim();
            System.out.print("Nhập số lượng gói cần gửi: ");
            count = Integer.parseInt(sc.nextLine().trim());
        }

        InetAddress group = InetAddress.getByName(groupIp);
        byte[] data = payload.getBytes(StandardCharsets.UTF_8);

        try (MulticastSocket sock = new MulticastSocket()) {
            sock.setTimeToLive(1);
            for (int i = 1; i <= count; i++) {
                sock.send(new DatagramPacket(data, data.length, group, port));
                System.out.println("Đã gửi gói lỗi #" + i + " [" + payload + "] -> " + groupIp + ":" + port);
                Thread.sleep(100);
            }
        }
        System.out.println("Hoàn tất gửi " + count + " gói lỗi.");
    }
}
