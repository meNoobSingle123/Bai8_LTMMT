package com.nhom07.multicast.benchmark;

import com.nhom07.multicast.core.ProtocolConfig;

/**
 * Starter entry point for Member 3 (Phi) - Sequential TCP File Distribution Benchmark.
 *
 * TODO (Phi - branch feat/benchmark-test-phi):
 * 1. Implement TCP Server/Client modes to send the same >= 20 MB test file sequentially to 1, 2, and 3 receivers.
 * 2. Measure total elapsed time (ms) for 1, 2, and 3 machines and save results to logs/tcp_benchmark.csv.
 */
public class TcpBenchmark {

    public static void main(String[] args) {
        System.out.println("TcpBenchmark starter for Group 07 (BT03), base port=" + ProtocolConfig.MULTICAST_PORT);
        System.out.println("TODO: Implement TCP 1-2-3 machine benchmark on branch feat/benchmark-test-phi.");
    }
}
