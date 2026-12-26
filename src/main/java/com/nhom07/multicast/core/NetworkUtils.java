package com.nhom07.multicast.core;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Scanner;

/**
 * Shared network interface discovery, SHA-256 hashing, and test file utilities.
 */
public final class NetworkUtils {

    private NetworkUtils() {
    }

    /**
     * Returns all active, non-loopback network interfaces that support multicast.
     */
    public static List<NetworkInterface> listMulticastInterfaces() throws SocketException {
        List<NetworkInterface> result = new ArrayList<>();
        for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (ni.isUp() && ni.supportsMulticast() && !ni.isLoopback()) {
                result.add(ni);
            }
        }
        return result;
    }

    /**
     * Extracts the first IPv4 address bound to the given network interface, if any.
     */
    public static String getIPv4Address(NetworkInterface ni) {
        for (InetAddress addr : Collections.list(ni.getInetAddresses())) {
            if (addr instanceof Inet4Address) {
                return addr.getHostAddress();
            }
        }
        return "no-IPv4";
    }

    /**
     * Prompts the user on console to pick a multicast-capable NetworkInterface.
     */
    public static NetworkInterface selectNetworkInterface(Scanner scanner) throws SocketException {
        List<NetworkInterface> interfaces = listMulticastInterfaces();
        if (interfaces.isEmpty()) {
            throw new SocketException("No active multicast-capable network interface found.");
        }

        System.out.println("=== Danh sach card mang ho tro Multicast ===");
        for (int i = 0; i < interfaces.size(); i++) {
            NetworkInterface ni = interfaces.get(i);
            System.out.printf("  [%d] %s (%s) - IPv4: %s%n",
                    i, ni.getName(), ni.getDisplayName(), getIPv4Address(ni));
        }

        while (true) {
            System.out.print("Chon so thu tu card mang [0-" + (interfaces.size() - 1) + "] (Enter = 0): ");
            String line = scanner.nextLine().trim();
            if (line.isEmpty()) {
                return interfaces.get(0);
            }
            try {
                int idx = Integer.parseInt(line);
                if (idx >= 0 && idx < interfaces.size()) {
                    return interfaces.get(idx);
                }
            } catch (NumberFormatException ignored) {
                // Retry prompt
            }
            System.out.println("Lua chon khong hop le, vui long nhap lai.");
        }
    }

    /**
     * Computes the 32-byte SHA-256 digest of a file.
     */
    public static byte[] computeSha256(File file) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }

        byte[] buffer = new byte[64 * 1024];
        try (BufferedInputStream in = new BufferedInputStream(new FileInputStream(file))) {
            int read;
            while ((read = in.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
        }
        return digest.digest();
    }

    public static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b & 0xFF));
        }
        return sb.toString();
    }

    /**
     * Generates a deterministic pseudo-random binary file of the given size in MB for testing.
     */
    public static File generateSampleFile(File target, int sizeMB) throws IOException {
        long totalBytes = (long) sizeMB * 1024L * 1024L;
        Random random = new Random(202607L);
        byte[] buffer = new byte[64 * 1024];
        long written = 0;

        try (BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(target))) {
            while (written < totalBytes) {
                random.nextBytes(buffer);
                int toWrite = (int) Math.min(buffer.length, totalBytes - written);
                out.write(buffer, 0, toWrite);
                written += toWrite;
            }
        }
        return target;
    }
}
