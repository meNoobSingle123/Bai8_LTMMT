package bt03_multicast;

import java.io.*;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketAddress;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;

/**
 * Binary packet codec for Group 07 (BT03 - Multicast File Distribution).
 * Every packet begins with the mandatory 4-byte ASCII identifier "M071".
 */
public class PacketCodec {

    public static final String MAGIC_STRING = "M071";
    public static final byte[] MAGIC_BYTES = MAGIC_STRING.getBytes(StandardCharsets.US_ASCII);
    public static final int MAGIC_LENGTH = 4;

    public static final String DEFAULT_GROUP_IP = "239.255.7.1";
    public static final int DEFAULT_MC_PORT = 5070;
    public static final int DEFAULT_NACK_PORT = 5071;
    public static final int DEFAULT_TCP_PORT = 5072;
    public static final int DEFAULT_TTL = 1;

    public static final byte TYPE_META = 1;
    public static final byte TYPE_DATA = 2;
    public static final byte TYPE_NACK = 3;

    public static final int MAX_BLOCK_SIZE = 1024;
    public static final int MAX_PACKET_SIZE = 1472;

    public static class InvalidMagicException extends IOException {
        public InvalidMagicException(String message) {
            super(message);
        }
    }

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

    /**
     * Validates the mandatory 4-byte ASCII prefix ("M071") and returns the packet type byte.
     * Drops and logs any packet that fails validation.
     */
    public static byte validateAndPeekType(byte[] buf, int len, SocketAddress source) throws InvalidMagicException {
        if (len < MAGIC_LENGTH + 1) {
            String msg = String.format("[%s] [DROP_SHORT_PACKET] from=%s len=%d",
                    Instant.now(), source, len);
            System.err.println(msg);
            throw new InvalidMagicException(msg);
        }
        for (int i = 0; i < MAGIC_LENGTH; i++) {
            if (buf[i] != MAGIC_BYTES[i]) {
                String gotAscii = new String(buf, 0, MAGIC_LENGTH, StandardCharsets.US_ASCII)
                        .replaceAll("[^\\x20-\\x7E]", "?");
                String msg = String.format("[%s] [DROP_BAD_ID] from=%s expected=%s got='%s' (hex=%02x%02x%02x%02x)",
                        Instant.now(), source, MAGIC_STRING, gotAscii,
                        buf[0] & 0xFF, buf[1] & 0xFF, buf[2] & 0xFF, buf[3] & 0xFF);
                System.err.println(msg);
                throw new InvalidMagicException(msg);
            }
        }
        return buf[MAGIC_LENGTH];
    }

    public static byte[] encodeMeta(MetaPacket meta) throws IOException {
        byte[] shaBytes = meta.sha256.getBytes(StandardCharsets.UTF_8);
        byte[] nameBytes = meta.fileName.getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream baos = new ByteArrayOutputStream(30 + shaBytes.length + nameBytes.length);
        DataOutputStream dos = new DataOutputStream(baos);
        dos.write(MAGIC_BYTES);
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

    public static MetaPacket decodeMeta(byte[] buf, int len, SocketAddress source) throws IOException {
        byte type = validateAndPeekType(buf, len, source);
        if (type != TYPE_META) throw new IOException("Not a META packet (type=" + type + ")");
        DataInputStream dis = new DataInputStream(new ByteArrayInputStream(buf, MAGIC_LENGTH + 1, len - MAGIC_LENGTH - 1));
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
        ByteArrayOutputStream baos = new ByteArrayOutputStream(19 + dataLen);
        DataOutputStream dos = new DataOutputStream(baos);
        dos.write(MAGIC_BYTES);
        dos.writeByte(TYPE_DATA);
        dos.writeInt(fileId);
        dos.writeInt(seq);
        dos.writeInt(totalBlocks);
        dos.writeShort(dataLen);
        dos.write(data, 0, dataLen);
        dos.flush();
        return baos.toByteArray();
    }

    public static DataPacket decodeData(byte[] buf, int len, SocketAddress source) throws IOException {
        byte type = validateAndPeekType(buf, len, source);
        if (type != TYPE_DATA) throw new IOException("Not a DATA packet (type=" + type + ")");
        DataInputStream dis = new DataInputStream(new ByteArrayInputStream(buf, MAGIC_LENGTH + 1, len - MAGIC_LENGTH - 1));
        int fileId = dis.readInt();
        int seq = dis.readInt();
        int totalBlocks = dis.readInt();
        int dataLen = dis.readUnsignedShort();
        if (dataLen > MAX_BLOCK_SIZE) {
            throw new IOException("Invalid DATA length: " + dataLen);
        }
        byte[] data = new byte[dataLen];
        dis.readFully(data);
        return new DataPacket(fileId, seq, totalBlocks, dataLen, data);
    }

    public static byte[] encodeNack(int fileId, String ranges) throws IOException {
        byte[] rBytes = ranges.getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream baos = new ByteArrayOutputStream(11 + rBytes.length);
        DataOutputStream dos = new DataOutputStream(baos);
        dos.write(MAGIC_BYTES);
        dos.writeByte(TYPE_NACK);
        dos.writeInt(fileId);
        dos.writeShort(rBytes.length);
        dos.write(rBytes);
        dos.flush();
        return baos.toByteArray();
    }

    public static NackPacket decodeNack(byte[] buf, int len, SocketAddress source) throws IOException {
        byte type = validateAndPeekType(buf, len, source);
        if (type != TYPE_NACK) throw new IOException("Not a NACK packet (type=" + type + ")");
        DataInputStream dis = new DataInputStream(new ByteArrayInputStream(buf, MAGIC_LENGTH + 1, len - MAGIC_LENGTH - 1));
        int fileId = dis.readInt();
        int rLen = dis.readUnsignedShort();
        byte[] rBytes = new byte[rLen];
        dis.readFully(rBytes);
        return new NackPacket(fileId, new String(rBytes, StandardCharsets.UTF_8));
    }

    public static String computeSha256(File file) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream is = new BufferedInputStream(new FileInputStream(file))) {
            byte[] buf = new byte[64 * 1024];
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

    /**
     * Lists active, non-loopback IPv4 network interfaces that support multicast.
     * Works cleanly across macOS (en0, en1...) and Windows (Wi-Fi, Ethernet...).
     */
    public static List<String> listNetworkInterfaces() throws SocketException {
        List<String> result = new ArrayList<>();
        Enumeration<NetworkInterface> nics = NetworkInterface.getNetworkInterfaces();
        while (nics.hasMoreElements()) {
            NetworkInterface nic = nics.nextElement();
            if (!nic.isUp() || nic.isLoopback() || !nic.supportsMulticast()) continue;
            Enumeration<InetAddress> addrs = nic.getInetAddresses();
            while (addrs.hasMoreElements()) {
                InetAddress addr = addrs.nextElement();
                if (addr instanceof Inet4Address) {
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
