package bt03_multicast;

import java.io.*;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

public class PacketCodec {

    public static final byte TYPE_META = 1;
    public static final byte TYPE_DATA = 2;
    public static final byte TYPE_NACK = 3;

    public static final int MAX_BLOCK_SIZE = 1024;
    public static final int MAX_PACKET_SIZE = 1400;

    public static class MetaPacket {
        public final int fileId;
        public final int totalBlocks;
        public final int blockSize;
        public final long fileSize;
        public final String sha256;
        public final String fileName;

        public MetaPacket(int fileId, int totalBlocks, int blockSize, long fileSize, String sha256, String fileName) {
            this.fileId = fileId;
            this.totalBlocks = totalBlocks;
            this.blockSize = blockSize;
            this.fileSize = fileSize;
            this.sha256 = sha256;
            this.fileName = fileName;
        }
    }

    public static class DataPacket {
        public final int fileId;
        public final int seq;
        public final int totalBlocks;
        public final int dataLen;
        public final byte[] data;

        public DataPacket(int fileId, int seq, int totalBlocks, int dataLen, byte[] data) {
            this.fileId = fileId;
            this.seq = seq;
            this.totalBlocks = totalBlocks;
            this.dataLen = dataLen;
            this.data = data;
        }
    }

    public static class NackPacket {
        public final int fileId;
        public final String ranges;

        public NackPacket(int fileId, String ranges) {
            this.fileId = fileId;
            this.ranges = ranges;
        }
    }

    public static byte[] encodeMeta(MetaPacket meta) throws IOException {
        byte[] shaBytes = meta.sha256.getBytes(StandardCharsets.UTF_8);
        byte[] nameBytes = meta.fileName.getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream dos = new DataOutputStream(baos);
        dos.writeByte(TYPE_META);
        dos.writeInt(meta.fileId);
        dos.writeInt(meta.totalBlocks);
        dos.writeInt(meta.blockSize);
        dos.writeLong(meta.fileSize);
        dos.writeShort(shaBytes.length);
        dos.write(shaBytes);
        dos.writeShort(nameBytes.length);
        dos.write(nameBytes);
        dos.flush();
        return baos.toByteArray();
    }

    public static MetaPacket decodeMeta(byte[] buf, int len) throws IOException {
        DataInputStream dis = new DataInputStream(new ByteArrayInputStream(buf, 0, len));
        byte type = dis.readByte();
        if (type != TYPE_META) throw new IOException("Not a META packet");
        int fileId = dis.readInt();
        int totalBlocks = dis.readInt();
        int blockSize = dis.readInt();
        long fileSize = dis.readLong();
        int shaLen = dis.readUnsignedShort();
        byte[] shaBytes = new byte[shaLen];
        dis.readFully(shaBytes);
        int nameLen = dis.readUnsignedShort();
        byte[] nameBytes = new byte[nameLen];
        dis.readFully(nameBytes);
        return new MetaPacket(
                fileId, totalBlocks, blockSize, fileSize,
                new String(shaBytes, StandardCharsets.UTF_8),
                new String(nameBytes, StandardCharsets.UTF_8)
        );
    }

    public static byte[] encodeData(int fileId, int seq, int totalBlocks, byte[] data, int dataLen) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream(15 + dataLen);
        DataOutputStream dos = new DataOutputStream(baos);
        dos.writeByte(TYPE_DATA);
        dos.writeInt(fileId);
        dos.writeInt(seq);
        dos.writeInt(totalBlocks);
        dos.writeShort(dataLen);
        dos.write(data, 0, dataLen);
        dos.flush();
        return baos.toByteArray();
    }

    public static DataPacket decodeData(byte[] buf, int len) throws IOException {
        DataInputStream dis = new DataInputStream(new ByteArrayInputStream(buf, 0, len));
        byte type = dis.readByte();
        if (type != TYPE_DATA) throw new IOException("Not a DATA packet");
        int fileId = dis.readInt();
        int seq = dis.readInt();
        int totalBlocks = dis.readInt();
        int dataLen = dis.readUnsignedShort();
        byte[] data = new byte[dataLen];
        dis.readFully(data);
        return new DataPacket(fileId, seq, totalBlocks, dataLen, data);
    }

    public static byte[] encodeNack(int fileId, String ranges) throws IOException {
        byte[] rBytes = ranges.getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream baos = new ByteArrayOutputStream(7 + rBytes.length);
        DataOutputStream dos = new DataOutputStream(baos);
        dos.writeByte(TYPE_NACK);
        dos.writeInt(fileId);
        dos.writeShort(rBytes.length);
        dos.write(rBytes);
        dos.flush();
        return baos.toByteArray();
    }

    public static NackPacket decodeNack(byte[] buf, int len) throws IOException {
        DataInputStream dis = new DataInputStream(new ByteArrayInputStream(buf, 0, len));
        byte type = dis.readByte();
        if (type != TYPE_NACK) throw new IOException("Not a NACK packet");
        int fileId = dis.readInt();
        int rLen = dis.readUnsignedShort();
        byte[] rBytes = new byte[rLen];
        dis.readFully(rBytes);
        return new NackPacket(fileId, new String(rBytes, StandardCharsets.UTF_8));
    }

    public static String computeSha256(File file) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream is = new BufferedInputStream(new FileInputStream(file))) {
            byte[] buf = new byte[8192];
            int r;
            while ((r = is.read(buf)) != -1) {
                md.update(buf, 0, r);
            }
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    public static String formatRanges(BitSet received, int totalBlocks, int maxChars) {
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < totalBlocks) {
            int start = received.nextClearBit(i);
            if (start >= totalBlocks) break;
            int end = received.nextSetBit(start);
            if (end == -1 || end > totalBlocks) end = totalBlocks;
            int last = end - 1;
            String token = (start == last) ? String.valueOf(start) : (start + "-" + last);
            if (sb.length() > 0) sb.append(",");
            if (maxChars > 0 && sb.length() + token.length() > maxChars) {
                break;
            }
            sb.append(token);
            i = end;
        }
        return sb.toString();
    }

    public static List<Integer> parseRanges(String ranges, int totalBlocks) {
        List<Integer> list = new ArrayList<>();
        if (ranges == null || ranges.trim().isEmpty()) return list;
        String[] parts = ranges.split(",");
        for (String p : parts) {
            String t = p.trim();
            if (t.isEmpty()) continue;
            try {
                if (t.contains("-")) {
                    String[] bounds = t.split("-");
                    int a = Integer.parseInt(bounds[0].trim());
                    int b = Integer.parseInt(bounds[1].trim());
                    if (a > b) { int tmp = a; a = b; b = tmp; }
                    a = Math.max(0, a);
                    b = Math.min(totalBlocks - 1, b);
                    for (int k = a; k <= b; k++) list.add(k);
                } else {
                    int idx = Integer.parseInt(t);
                    if (idx >= 0 && idx < totalBlocks) list.add(idx);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return list;
    }

    public static List<String> listNetworkInterfaces() throws SocketException {
        List<String> result = new ArrayList<>();
        Enumeration<NetworkInterface> nics = NetworkInterface.getNetworkInterfaces();
        while (nics.hasMoreElements()) {
            NetworkInterface nic = nics.nextElement();
            if (!nic.isUp()) continue;
            Enumeration<InetAddress> addrs = nic.getInetAddresses();
            while (addrs.hasMoreElements()) {
                InetAddress addr = addrs.nextElement();
                if (addr.getAddress().length == 4) {
                    result.add(nic.getName() + " | " + addr.getHostAddress() + " (" + nic.getDisplayName() + ")");
                }
            }
        }
        return result;
    }

    public static NetworkInterface resolveNic(String comboItem) throws SocketException {
        if (comboItem == null || comboItem.trim().isEmpty()) return null;
        String nicName = comboItem.split("\\|")[0].trim();
        return NetworkInterface.getByName(nicName);
    }

    public static String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024) return String.format("%.2f KB (%d B)", kb, bytes);
        double mb = kb / 1024.0;
        return String.format("%.2f MB (%d B)", mb, bytes);
    }
}
