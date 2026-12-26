package com.nhom07.multicast.benchmark;

import com.nhom07.multicast.core.ProtocolConfig;

/**
 * Starter entry point for Member 3 (Phi) - Invalid Magic ID Packet Tester.
 *
 * TODO (Phi - branch feat/benchmark-test-phi):
 * 1. Send 10-20 UDP packets starting with an invalid 4-byte ID (e.g., "X071") to 239.255.7.1:5070.
 * 2. Verify that Receiver/Sender drops them and logs [DROP_BAD_ID].
 */
public class BadPacketTester {

    public static void main(String[] args) {
        System.out.println("BadPacketTester starter for Group 07 (BT03) -> "
                + ProtocolConfig.MULTICAST_GROUP_IP + ":" + ProtocolConfig.MULTICAST_PORT);
        System.out.println("TODO: Send invalid-ID packets on branch feat/benchmark-test-phi.");
    }
}
