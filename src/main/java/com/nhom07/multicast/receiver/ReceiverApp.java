package com.nhom07.multicast.receiver;

import com.nhom07.multicast.core.NetworkUtils;
import com.nhom07.multicast.core.PacketCodec;
import com.nhom07.multicast.core.ProtocolConfig;

/**
 * Starter entry point for Member 2 (Khiem) - Multicast File Receiver.
 *
 * TODO (Khiem - branch feat/receiver-khiem):
 * 1. Select NetworkInterface via NetworkUtils.selectNetworkInterface(scanner).
 * 2. Open MulticastSocket(ProtocolConfig.MULTICAST_PORT) and joinGroup(239.255.7.1:5070, nif).
 * 3. Decode incoming packets via PacketCodec.validateAndPeekType / decodeFileInfo / decodeData.
 * 4. Write each unique chunk to its exact offset using RandomAccessFile; track progress (%) and missing chunks.
 * 5. Send coalesced NACK ranges via unicast DatagramSocket to senderIP:ProtocolConfig.UNICAST_NACK_PORT
 *    after a random delay (50-300 ms).
 * 6. Verify SHA-256 via NetworkUtils.computeSha256 when all chunks arrive and save CSV log to logs/.
 */
public class ReceiverApp {

    public static void main(String[] args) {
        System.setProperty("java.net.preferIPv4Stack", "true");
        System.out.println("ReceiverApp starter for Group 07 (BT03) - Group "
                + ProtocolConfig.MULTICAST_GROUP_IP + ":" + ProtocolConfig.MULTICAST_PORT);
        System.out.println("TODO: Implement MulticastReceiver on branch feat/receiver-khiem.");
    }
}
