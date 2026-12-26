package com.nhom07.multicast.core;

import java.net.SocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Binary encoder/decoder for Group 07 BT03 packets (Big-Endian, 4-byte magic "M071").
 */
public final class PacketCodec {

    private PacketCodec() {
    }

    public static class InvalidPacketException extends Exception {
        public InvalidPacketException(String message) {
            super(message);
        }
    }

    public static final class FileInfoPacket {
        public final int fileId;
        public final long fileSize;
        public final int chunkSize;
        public final int totalChunks;
        public final byte[] sha256;
        public final String fileName;

        public FileInfoPacket(int fileId, long fileSize, int chunkSize, int totalChunks,
                              byte[] sha256, String fileName) {
            this.fileId = fileId;
            this.fileSize = fileSize;
            this.chunkSize = chunkSize;
            this.totalChunks = totalChunks;
            this.sha256 = Arrays.copyOf(sha256, sha256.length);
            this.fileName = fileName;
        }
    }

    public static final class DataPacket {
        public final int fileId;
        public final int chunkIndex;
        public final int totalChunks;
        public final byte[] payload;

        public DataPacket(int fileId, int chunkIndex, int totalChunks, byte[] payload) {
            this.fileId = fileId;
            this.chunkIndex = chunkIndex;
            this.totalChunks = totalChunks;
            this.payload = payload;
        }
    }

    public static final class ChunkRange {
        public final int startChunk;
        public final int endChunk;

        public ChunkRange(int startChunk, int endChunk) {
            if (startChunk < 0 || endChunk < startChunk) {
                throw new IllegalArgumentException("Invalid chunk range: " + startChunk + "-" + endChunk);
            }
            this.startChunk = startChunk;
            this.endChunk = endChunk;
        }

        @Override
        public String toString() {
            return startChunk == endChunk ? String.valueOf(startChunk) : (startChunk + "-" + endChunk);
        }
    }

    public static final class NackPacket {
        public final int fileId;
        public final List<ChunkRange> ranges;

        public NackPacket(int fileId, List<ChunkRange> ranges) {
            this.fileId = fileId;
            this.ranges = ranges;
        }
    }

    /**
     * Validates the 4-byte magic header ("M071") and returns the packet type byte.
     * Logs and throws InvalidPacketException when the packet identifier does not match.
     */
    public static byte validateAndPeekType(byte[] data, int length, SocketAddress source)
            throws InvalidPacketException {
        if (length < ProtocolConfig.MAGIC_LENGTH + 1) {
            String msg = String.format("[%s] [DROP_SHORT_PACKET] from=%s len=%d",
                    Instant.now(), source, length);
            System.err.println(msg);
            throw new InvalidPacketException(msg);
        }
        for (int i = 0; i < ProtocolConfig.MAGIC_LENGTH; i++) {
            if (data[i] != ProtocolConfig.MAGIC_BYTES[i]) {
                String receivedId = new String(data, 0, ProtocolConfig.MAGIC_LENGTH, StandardCharsets.US_ASCII)
                        .replaceAll("[^\\x20-\\x7E]", "?");
                String msg = String.format("[%s] [DROP_BAD_ID] from=%s expected=%s got='%s' (hex=%02x%02x%02x%02x)",
                        Instant.now(), source, ProtocolConfig.MAGIC_STRING, receivedId,
                        data[0] & 0xFF, data[1] & 0xFF, data[2] & 0xFF, data[3] & 0xFF);
                System.err.println(msg);
                throw new InvalidPacketException(msg);
            }
        }
        return data[4];
    }

    public static byte[] encodeFileInfo(FileInfoPacket info) {
        if (info.sha256 == null || info.sha256.length != 32) {
            throw new IllegalArgumentException("SHA-256 must be exactly 32 bytes.");
        }
        byte[] nameBytes = info.fileName.getBytes(StandardCharsets.UTF_8);
        int totalLen = 4 + 1 + 4 + 8 + 2 + 4 + 32 + 2 + nameBytes.length;
        ByteBuffer bb = ByteBuffer.allocate(totalLen).order(ByteOrder.BIG_ENDIAN);
        bb.put(ProtocolConfig.MAGIC_BYTES);
        bb.put(ProtocolConfig.TYPE_FILE_INFO);
        bb.putInt(info.fileId);
        bb.putLong(info.fileSize);
        bb.putShort((short) info.chunkSize);
        bb.putInt(info.totalChunks);
        bb.put(info.sha256);
        bb.putShort((short) nameBytes.length);
        bb.put(nameBytes);
        return bb.array();
    }

    public static FileInfoPacket decodeFileInfo(byte[] data, int length, SocketAddress source)
            throws InvalidPacketException {
        byte type = validateAndPeekType(data, length, source);
        if (type != ProtocolConfig.TYPE_FILE_INFO) {
            throw new InvalidPacketException("Expected FILE_INFO (1), got type=" + type);
        }
        if (length < 57) {
            throw new InvalidPacketException("Truncated FILE_INFO packet, len=" + length);
        }
        ByteBuffer bb = ByteBuffer.wrap(data, 5, length - 5).order(ByteOrder.BIG_ENDIAN);
        int fileId = bb.getInt();
        long fileSize = bb.getLong();
        int chunkSize = Short.toUnsignedInt(bb.getShort());
        int totalChunks = bb.getInt();
        byte[] sha256 = new byte[32];
        bb.get(sha256);
        int nameLen = Short.toUnsignedInt(bb.getShort());
        if (bb.remaining() < nameLen) {
            throw new InvalidPacketException("Truncated fileName in FILE_INFO packet.");
        }
        byte[] nameBytes = new byte[nameLen];
        bb.get(nameBytes);
        String fileName = new String(nameBytes, StandardCharsets.UTF_8);
        return new FileInfoPacket(fileId, fileSize, chunkSize, totalChunks, sha256, fileName);
    }

    public static byte[] encodeData(int fileId, int chunkIndex, int totalChunks, byte[] payload, int payloadLen) {
        if (payloadLen < 0 || payloadLen > ProtocolConfig.MAX_CHUNK_SIZE) {
            throw new IllegalArgumentException("Invalid payload length: " + payloadLen);
        }
        int totalLen = 4 + 1 + 4 + 4 + 4 + 2 + payloadLen;
        ByteBuffer bb = ByteBuffer.allocate(totalLen).order(ByteOrder.BIG_ENDIAN);
        bb.put(ProtocolConfig.MAGIC_BYTES);
        bb.put(ProtocolConfig.TYPE_DATA);
        bb.putInt(fileId);
        bb.putInt(chunkIndex);
        bb.putInt(totalChunks);
        bb.putShort((short) payloadLen);
        bb.put(payload, 0, payloadLen);
        return bb.array();
    }

    public static DataPacket decodeData(byte[] data, int length, SocketAddress source)
            throws InvalidPacketException {
        byte type = validateAndPeekType(data, length, source);
        if (type != ProtocolConfig.TYPE_DATA) {
            throw new InvalidPacketException("Expected DATA (2), got type=" + type);
        }
        if (length < 19) {
            throw new InvalidPacketException("Truncated DATA packet, len=" + length);
        }
        ByteBuffer bb = ByteBuffer.wrap(data, 5, length - 5).order(ByteOrder.BIG_ENDIAN);
        int fileId = bb.getInt();
        int chunkIndex = bb.getInt();
        int totalChunks = bb.getInt();
        int dataLen = Short.toUnsignedInt(bb.getShort());
        if (dataLen > ProtocolConfig.MAX_CHUNK_SIZE || bb.remaining() < dataLen) {
            throw new InvalidPacketException("Invalid DATA payload length: " + dataLen);
        }
        byte[] payload = new byte[dataLen];
        bb.get(payload);
        return new DataPacket(fileId, chunkIndex, totalChunks, payload);
    }

    public static byte[] encodeNack(int fileId, List<ChunkRange> ranges) {
        int count = Math.min(ranges.size(), ProtocolConfig.MAX_NACK_RANGES_PER_PACKET);
        int totalLen = 4 + 1 + 4 + 2 + (count * 8);
        ByteBuffer bb = ByteBuffer.allocate(totalLen).order(ByteOrder.BIG_ENDIAN);
        bb.put(ProtocolConfig.MAGIC_BYTES);
        bb.put(ProtocolConfig.TYPE_NACK);
        bb.putInt(fileId);
        bb.putShort((short) count);
        for (int i = 0; i < count; i++) {
            ChunkRange r = ranges.get(i);
            bb.putInt(r.startChunk);
            bb.putInt(r.endChunk);
        }
        return bb.array();
    }

    public static NackPacket decodeNack(byte[] data, int length, SocketAddress source)
            throws InvalidPacketException {
        byte type = validateAndPeekType(data, length, source);
        if (type != ProtocolConfig.TYPE_NACK) {
            throw new InvalidPacketException("Expected NACK (3), got type=" + type);
        }
        if (length < 11) {
            throw new InvalidPacketException("Truncated NACK packet, len=" + length);
        }
        ByteBuffer bb = ByteBuffer.wrap(data, 5, length - 5).order(ByteOrder.BIG_ENDIAN);
        int fileId = bb.getInt();
        int rangeCount = Short.toUnsignedInt(bb.getShort());
        if (rangeCount > ProtocolConfig.MAX_NACK_RANGES_PER_PACKET || bb.remaining() < rangeCount * 8) {
            throw new InvalidPacketException("Invalid NACK rangeCount: " + rangeCount);
        }
        List<ChunkRange> ranges = new ArrayList<>(rangeCount);
        for (int i = 0; i < rangeCount; i++) {
            int start = bb.getInt();
            int end = bb.getInt();
            if (start < 0 || end < start) {
                throw new InvalidPacketException("Invalid NACK range: " + start + "-" + end);
            }
            ranges.add(new ChunkRange(start, end));
        }
        return new NackPacket(fileId, ranges);
    }
}
