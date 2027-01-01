package bt03_multicast;

import java.net.DatagramPacket;
import java.net.InetAddress;
import java.net.MulticastSocket;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Scanner;

/**
 * Tool CLI bắn gói sai định danh (không bắt đầu bằng M071, ví dụ X071) vào 239.255.7.1:5070
 * để kiểm thử Receiver/Sender loại bỏ và ghi log [DROP_BAD_ID].
 */
public class BadPacketTester {

    public static void main(String[] args) throws Exception {
        System.setProperty("java.net.preferIPv4Stack", "true");
        Scanner sc = new Scanner(System.in, StandardCharsets.UTF_8.name());
        String groupIp;
        int port;
        String payload;
        int count;
        NetworkInterface nic = null;

        List<String> nics = PacketCodec.listNetworkInterfaces();
        if (!nics.isEmpty()) {
            System.out.println("=== Chọn card mạng gửi gói lỗi ===");
            for (int i = 0; i < nics.size(); i++) {
                System.out.println("  [" + i + "] " + nics.get(i));
            }
            System.out.print("Chọn số thứ tự card mạng [Enter = 0]: ");
            String idxStr = sc.nextLine().trim();
            int idx = idxStr.isEmpty() ? 0 : Integer.parseInt(idxStr);
            if (idx >= 0 && idx < nics.size()) {
                nic = PacketCodec.resolveNic(nics.get(idx));
            }
        }

        if (args.length >= 4) {
            groupIp = args[0];
            port = Integer.parseInt(args[1]);
            payload = args[2];
            count = Integer.parseInt(args[3]);
        } else {
            System.out.print("Nhập Group IP [mặc định " + PacketCodec.DEFAULT_GROUP_IP + "]: ");
            String ipIn = sc.nextLine().trim();
            groupIp = ipIn.isEmpty() ? PacketCodec.DEFAULT_GROUP_IP : ipIn;

            System.out.print("Nhập Port multicast [mặc định " + PacketCodec.DEFAULT_MC_PORT + "]: ");
            String portIn = sc.nextLine().trim();
            port = portIn.isEmpty() ? PacketCodec.DEFAULT_MC_PORT : Integer.parseInt(portIn);

            System.out.print("Nhập nội dung gói lỗi [mặc định X071_BAD_PACKET]: ");
            String plIn = sc.nextLine().trim();
            payload = plIn.isEmpty() ? "X071_BAD_PACKET" : plIn;

            System.out.print("Nhập số lượng gói cần gửi [mặc định 10]: ");
            String cntIn = sc.nextLine().trim();
            count = cntIn.isEmpty() ? 10 : Integer.parseInt(cntIn);
        }

        InetAddress group = InetAddress.getByName(groupIp);
        byte[] data = payload.getBytes(StandardCharsets.UTF_8);

        try (MulticastSocket sock = new MulticastSocket()) {
            if (nic != null) sock.setNetworkInterface(nic);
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
