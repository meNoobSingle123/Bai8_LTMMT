package com.nhom07.multicast.sender;

import com.nhom07.multicast.core.NetworkUtils;
import com.nhom07.multicast.core.ProtocolConfig;

import java.io.File;
import java.net.NetworkInterface;
import java.util.Scanner;

/**
 * Interactive console entry point for Group 07 BT03 Multicast Sender.
 * Run directly in NetBeans (Shift + F6) or via command line.
 */
public class SenderApp {

    public static void main(String[] args) {
        System.setProperty("java.net.preferIPv4Stack", "true");
        Scanner scanner = new Scanner(System.in);

        try {
            NetworkInterface nif = NetworkUtils.selectNetworkInterface(scanner);

            System.out.print("Nhap duong dan tep can phat (Enter de tao tep mau test_20mb.bin): ");
            String filePath = scanner.nextLine().trim();
            File file;
            if (filePath.isEmpty()) {
                file = new File("test_20mb.bin");
                if (!file.exists() || file.length() < 20L * 1024 * 1024) {
                    System.out.println("Dang tao tep mau 20 MB: " + file.getAbsolutePath());
                    NetworkUtils.generateSampleFile(file, 20);
                }
            } else {
                file = new File(filePath);
            }

            int ratePps = readIntWithDefault(scanner,
                    "Nhap toc do gui (goi/giay) [mac dinh " + ProtocolConfig.DEFAULT_RATE_PPS + "]: ",
                    ProtocolConfig.DEFAULT_RATE_PPS);

            int ttl = readIntWithDefault(scanner,
                    "Nhap TTL (0 = cung may, 1 = cung LAN) [mac dinh " + ProtocolConfig.DEFAULT_TTL + "]: ",
                    ProtocolConfig.DEFAULT_TTL);

            System.out.print("Bat nhan NACK phat bu? (y/n) [mac dinh y]: ");
            String nackInput = scanner.nextLine().trim().toLowerCase();
            boolean nackEnabled = !nackInput.equals("n");

            int maxRounds = readIntWithDefault(scanner,
                    "So vong phat carousel (0 = lap vo han den khi nhan Enter) [mac dinh 0]: ",
                    0);

            MulticastSender sender = new MulticastSender(
                    file, nif, ProtocolConfig.MAX_CHUNK_SIZE, ratePps, ttl, nackEnabled, maxRounds);

            Thread stopThread = new Thread(() -> {
                System.out.println(">>> Nhan Enter bat ky luc nao de dung Sender <<<");
                scanner.nextLine();
                sender.stop();
            }, "sender-stop-watcher");
            stopThread.setDaemon(true);
            stopThread.start();

            sender.start();
        } catch (Exception e) {
            System.err.println("[SenderApp] Loi: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private static int readIntWithDefault(Scanner scanner, String prompt, int defaultVal) {
        System.out.print(prompt);
        String line = scanner.nextLine().trim();
        if (line.isEmpty()) {
            return defaultVal;
        }
        try {
            return Integer.parseInt(line);
        } catch (NumberFormatException e) {
            System.out.println("Gia tri khong hop le, dung mac dinh = " + defaultVal);
            return defaultVal;
        }
    }
}
