package com.nhom07.multicast.core;

import java.nio.charset.StandardCharsets;

/**
 * Mandatory protocol constants for Group 07 (BT03 - Multicast File Distribution).
 */
public final class ProtocolConfig {

    private ProtocolConfig() {
    }

    public static final int GROUP_NUMBER = 7;
    public static final String MULTICAST_GROUP_IP = "239.255.7.1";
    public static final int MULTICAST_PORT = 5070;
    public static final int UNICAST_NACK_PORT = 5071;

    public static final String MAGIC_STRING = "M071";
    public static final byte[] MAGIC_BYTES = MAGIC_STRING.getBytes(StandardCharsets.US_ASCII);
    public static final int MAGIC_LENGTH = 4;

    public static final int DEFAULT_TTL = 1;
    public static final int MAX_CHUNK_SIZE = 1024;
    public static final int MAX_UDP_PACKET_SIZE = 1472;

    public static final byte TYPE_FILE_INFO = 1;
    public static final byte TYPE_DATA = 2;
    public static final byte TYPE_NACK = 3;

    public static final int MAX_NACK_RANGES_PER_PACKET = 150;
    public static final long FILE_INFO_INTERVAL_MS = 1000L;
    public static final int DEFAULT_RATE_PPS = 1000;
}
