package com.nhom07.multicast.benchmark;

import com.nhom07.multicast.core.ProtocolConfig;

import java.net.DatagramPacket;
import java.net.InetAddress;
import java.net.MulticastSocket;
import java.net.NetworkInterface;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Tool kiem thu loc goi sai dinh danh (Phi - BT03 Nhom 07).
 * Ban cac goi UDP co 4 byte dau KHONG phai "M071" (vd "X071") vao 239.255.7.1:5070.
 * Receiver/Sender phai loai bo va ghi log [DROP_BAD_ID] (hoac [DROP_SHORT_PACKET] voi goi qua ngan),
 * khong crash va viec nhan tep van dung (SHA-256 OK).
 *
 * <pre>
 * java -cp target/classes com.nhom07.multicast.benchmark.BadPacketTester [group] [port] [count] [intervalMs] [localIp] [ids]
 *   mac dinh: 239.255.7.1 5070 20 100 (card mac dinh) X071
 *   ids: danh sach dinh danh sai, phan tach dau phay, vd X071,m071,M072,M170 ; them "SHORT" de ban goi 3 byte
 *   localIp: IP card mang LAN/Wi-Fi dung de gui multicast (may co nhieu card nhu VirtualBox/VPN)
 * </pre>
 */
public class BadPacketTester {

    public static void main(String[] args) throws Exception {
        System.setProperty("java.net.preferIPv4Stack", "true");
        String groupIp = args.length > 0 ? args[0] : ProtocolConfig.MULTICAST_GROUP_IP;
        int port = args.length > 1 ? Integer.parseInt(args[1]) : ProtocolConfig.MULTICAST_PORT;
        int count = args.length > 2 ? Integer.parseInt(args[2]) : 20;
        int intervalMs = args.length > 3 ? Integer.parseInt(args[3]) : 100;
        String localIp = args.length > 4 && !args[4].equals("-") ? args[4] : null;
        String[] ids = (args.length > 5 ? args[5] : "X071").split(",");

        InetAddress group = InetAddress.getByName(groupIp);
        System.out.println("BadPacketTester Nhom 07 -> " + groupIp + ":" + port
                + " | dinh danh dung la \"" + ProtocolConfig.MAGIC_STRING + "\", se ban: " + String.join(",", ids));

        try (MulticastSocket sock = new MulticastSocket()) {
            sock.setTimeToLive(ProtocolConfig.DEFAULT_TTL);
            if (localIp != null) {
                NetworkInterface ni = NetworkInterface.getByInetAddress(InetAddress.getByName(localIp));
                if (ni == null) {
                    throw new IllegalArgumentException("Khong tim thay card mang co IP " + localIp);
                }
                sock.setNetworkInterface(ni);
            }
            for (int i = 1; i <= count; i++) {
                String id = ids[(i - 1) % ids.length].trim();
                byte[] data = id.equalsIgnoreCase("SHORT") ? new byte[]{'M', '0', '7'} : buildFakePacket(id, i);
                sock.send(new DatagramPacket(data, data.length, group, port));
                System.out.println("Da gui goi loi #" + i + " [" + id + "] (" + data.length + " byte) -> "
                        + groupIp + ":" + port);
                if (intervalMs > 0) {
                    Thread.sleep(intervalMs);
                }
            }
        }
        System.out.println("Hoan tat " + count + " goi loi. Kiem tra log Receiver: phai thay "
                + "[DROP_BAD_ID], khong crash, tep van nhan dung.");
    }

    /** Goi gia co cau truc nhu DATA (type=2, fileId, chunkIndex, totalChunks, len, payload) nhung sai magic. */
    private static byte[] buildFakePacket(String id, int seq) {
        byte[] idBytes = id.getBytes(StandardCharsets.US_ASCII);
        byte[] magic = new byte[ProtocolConfig.MAGIC_LENGTH];
        System.arraycopy(idBytes, 0, magic, 0, Math.min(idBytes.length, magic.length));
        byte[] payload = new byte[64];
        ByteBuffer bb = ByteBuffer.allocate(4 + 1 + 4 + 4 + 4 + 2 + payload.length).order(ByteOrder.BIG_ENDIAN);
        bb.put(magic);
        bb.put(ProtocolConfig.TYPE_DATA);
        bb.putInt(1);
        bb.putInt(seq);
        bb.putInt(100);
        bb.putShort((short) payload.length);
        bb.put(payload);
        return bb.array();
    }
}
