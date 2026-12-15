package com.cachebreak;

import com.cachebreak.cache.CacheEntry;
import com.cachebreak.cache.CacheKeyBuilder;
import com.cachebreak.cache.CachePolicy;
import com.cachebreak.cache.CacheService;
import com.cachebreak.cache.CacheStore;
import com.cachebreak.cache.OriginFetcher;
import com.cachebreak.cache.SecurityMode;
import com.cachebreak.logging.TimelineLogger;
import com.cachebreak.server.DashboardServer;
import com.cachebreak.server.OriginHttpFetcher;
import com.cachebreak.server.OriginServer;
import com.cachebreak.server.ProxyServer;

import java.io.IOException;
import java.time.Clock;
import java.util.concurrent.CountDownLatch;

/** Application composition root: one CacheService shared by Proxy and Dashboard. */
public class Main {

    public static void main(String[] args) throws IOException, InterruptedException {
        OriginServer originServer = new OriginServer();
        ProxyServer proxyServer = null;
        DashboardServer dashboardServer = null;

        try {
            System.out.println("Starting CacheBreak...");
            originServer.start();
            System.out.println("[OK] Origin Server: http://127.0.0.1:8081");

            TimelineLogger timelineLogger = new TimelineLogger();
            OriginFetcher originFetcher = new OriginHttpFetcher(originServer.getPort());
            CacheService cacheService = new CacheService(
                    new CacheStore<CacheEntry>(100),
                    new CachePolicy(),
                    new CacheKeyBuilder(),
                    originFetcher,
                    Clock.systemUTC(),
                    SecurityMode.VULNERABLE,
                    timelineLogger::add
            );

            proxyServer = new ProxyServer(
                    8080, originServer.getPort(), cacheService, timelineLogger::add
            );

            proxyServer.start();
            System.out.println("[OK] Cache Proxy: http://127.0.0.1:8080");

            dashboardServer = new DashboardServer(
                    8082, cacheService, timelineLogger, originServer, proxyServer
            );

            dashboardServer.start();
            System.out.println("[OK] Dashboard API/UI: http://127.0.0.1:8082");
            System.out.println();
            System.out.println("CacheBreak is running. Press Ctrl+C to stop.");

            ProxyServer finalProxyServer = proxyServer;
            DashboardServer finalDashboardServer = dashboardServer;
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                System.out.println("\nStopping CacheBreak...");
                finalDashboardServer.stop();
                finalProxyServer.stop();
                originServer.stop();
                System.out.println("CacheBreak stopped.");
            }, "cachebreak-shutdown"));

            new CountDownLatch(1).await();
        } catch (IOException | RuntimeException exception) {
            if (dashboardServer != null) dashboardServer.stop();
            if (proxyServer != null) proxyServer.stop();
            originServer.stop();
            System.err.println("Failed to start CacheBreak: " + exception.getMessage());
            throw exception;
        }
    }
}