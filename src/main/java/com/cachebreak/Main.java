package com.cachebreak;

import com.cachebreak.server.DashboardServer;
import com.cachebreak.server.OriginServer;
import com.cachebreak.server.ProxyServer;

import java.io.IOException;
import java.util.concurrent.CountDownLatch;

public class Main {

    public static void main(String[] args) throws IOException, InterruptedException {
        OriginServer originServer = new OriginServer();
        ProxyServer proxyServer = new ProxyServer();
        DashboardServer dashboardServer = new DashboardServer();

        try {
            System.out.println("Starting CacheBreak...");

            originServer.start();
            System.out.println("[OK] Origin Server: http://127.0.0.1:8081");

            proxyServer.start();
            System.out.println("[OK] Proxy Server: http://127.0.0.1:8080");

            dashboardServer.start();
            System.out.println("[OK] Dashboard: http://127.0.0.1:8082");

            System.out.println();
            System.out.println("CacheBreak is running.");
            System.out.println("Press Ctrl+C to stop.");

            Runtime.getRuntime().addShutdownHook(
                    new Thread(() -> {
                        System.out.println("\nStopping CacheBreak...");
                        dashboardServer.stop();
                        proxyServer.stop();
                        originServer.stop();
                        System.out.println("CacheBreak stopped.");
                    }, "cachebreak-shutdown")
            );

            new CountDownLatch(1).await();

        } catch (IOException | RuntimeException e) {
            dashboardServer.stop();
            proxyServer.stop();
            originServer.stop();

            System.err.println("Failed to start CacheBreak: " + e.getMessage());
            throw e;
        }
    }
}
