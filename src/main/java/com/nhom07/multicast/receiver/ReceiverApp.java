package com.nhom07.multicast.receiver;

import com.nhom07.multicast.core.NetworkUtils;
import com.nhom07.multicast.core.ProtocolConfig;

import java.io.File;
import java.net.NetworkInterface;
import java.util.Scanner;

/**
 * Interactive console entry point for Group 07 BT03 Multicast File Receiver (Machine B / C).
 * Run directly in NetBeans (Shift + F6) or via command line:
 *   java -Djava.net.preferIPv4Stack=true -cp target/classes com.nhom07.multicast.receiver.ReceiverApp
 */
public class ReceiverApp {

    private static final String DEFAULT_OUTPUT_DIR = "output";
    private static final String DEFAULT_LOG_FILE = "logs" + File.separator + "receiver_mayB.csv";

    public static void main(String[] args) {
        System.setProperty("java.net.preferIPv4Stack", "true");
        Scanner scanner = new Scanner(System.in);

        try {
            System.out.println("==========================================");
            System.out.println("  KHOI DONG RECEIVER - NHOM 07 (BT03)");
            System.out.println("  Multicast: " + ProtocolConfig.MULTICAST_GROUP_IP + ":" + ProtocolConfig.MULTICAST_PORT
                    + " | Unicast NACK: :" + ProtocolConfig.UNICAST_NACK_PORT);
            System.out.println("==========================================");
            System.out.println("Luu y: Chon card Wi-Fi/LAN co IPv4 that de nhan tep (hoac card ao khi test sai card mang).");

            NetworkInterface nif = NetworkUtils.selectNetworkInterface(scanner);

            System.out.print("Thu muc luu tep nhan duoc [mac dinh " + DEFAULT_OUTPUT_DIR + "]: ");
            String outDirInput = scanner.nextLine().trim();
            File outputDir = new File(outDirInput.isEmpty() ? DEFAULT_OUTPUT_DIR : outDirInput);

            System.out.print("Bat gui NACK unicast den IP_Sender:" + ProtocolConfig.UNICAST_NACK_PORT
                    + " (cho 50-300 ms)? (y/n) [mac dinh y]: ");
            String nackInput = scanner.nextLine().trim().toLowerCase();
            boolean nackEnabled = !nackInput.equals("n");

            System.out.print("Ten tep log CSV trong thu muc logs/ [mac dinh receiver_mayB.csv]: ");
            String logInput = scanner.nextLine().trim();
            File logFile;
            if (logInput.isEmpty()) {
                logFile = new File(DEFAULT_LOG_FILE);
            } else if (logInput.contains("/") || logInput.contains("\\")) {
                logFile = new File(logInput);
            } else {
                logFile = new File("logs", logInput);
            }

            MulticastReceiver receiver = new MulticastReceiver(nif, outputDir, nackEnabled, logFile);

            Runtime.getRuntime().addShutdownHook(new Thread(receiver::stop, "receiver-shutdown-hook"));

            Thread stopWatcher = new Thread(() -> {
                System.out.println(">>> Nhan Enter bat ky luc nao de roi nhom (leaveGroup) va dung Receiver <<<");
                if (scanner.hasNextLine()) {
                    scanner.nextLine();
                    System.out.println("[ReceiverApp] Dang yeu cau roi nhom va dung Receiver...");
                    receiver.stop();
                }
            }, "receiver-stop-watcher");
            stopWatcher.setDaemon(true);
            stopWatcher.start();

            receiver.start();
        } catch (Exception e) {
            System.err.println("[ReceiverApp] Loi: " + e.getMessage());
            e.printStackTrace();
        }
    }
}
