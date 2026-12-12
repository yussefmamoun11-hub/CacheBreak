package com.cachebreak.attack;

import com.cachebreak.cache.CacheService;
import com.cachebreak.logging.TimelineLogger;
import com.cachebreak.model.TimelineEvent;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

public class AttackSimulator {

    private final int proxyPort;
    private final CacheService cacheService;
    private final TimelineLogger timelineLogger;
    private final HttpClient client;

    public AttackSimulator(
            int proxyPort,
            CacheService cacheService,
            TimelineLogger timelineLogger
    ) {
        if (proxyPort < 1 || proxyPort > 65535) {
            throw new IllegalArgumentException("Invalid proxy port");
        }

        this.proxyPort = proxyPort;
        this.cacheService = Objects.requireNonNull(cacheService);
        this.timelineLogger = Objects.requireNonNull(timelineLogger);

        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public synchronized AttackResult runHeaderAttack(String attackerValue)
            throws IOException, InterruptedException {
        validateAttackerValue(attackerValue);
        return runAttack("HEADER", "/reflect", attackerValue);
    }

    public synchronized AttackResult runQueryAttack(String attackerValue)
            throws IOException, InterruptedException {
        validateAttackerValue(attackerValue);
        return runAttack("QUERY", "/reflect-query", attackerValue);
    }

    private AttackResult runAttack(
            String attackType,
            String path,
            String attackerValue
    ) throws IOException, InterruptedException {

        cacheService.clear();

        String mode = cacheService.getMode().name();
        log("ATTACK_STARTED",
                attackType + " attack started in " + mode + " mode",
                path, null);

        try {
            int attackEventStart = timelineLogger.size();

            HttpResponse<String> attackerResponse = sendRequest(
                    path,
                    attackerValue,
                    attackType
            );
            ensureSuccessfulProxyResponse(attackerResponse, "Attacker");

            String attackerStatus = cacheStatus(attackerResponse);
            String attackerKey = findCacheKey(path, attackEventStart, 0);

            HttpResponse<String> victimResponse = sendRequest(
                    path,
                    null,
                    attackType
            );
            ensureSuccessfulProxyResponse(victimResponse, "Victim");

            String victimStatus = cacheStatus(victimResponse);
            String victimKey = findCacheKey(path, attackEventStart, 1);

            log("VICTIM_REQUEST",
                    "Victim request sent after attacker request",
                    path, victimKey);

            boolean sameKey = attackerKey != null
                    && attackerKey.equals(victimKey);

            boolean victimContainsAttackerValue =
                    victimResponse.body().contains(attackerValue);

            boolean attackSuccessful =
                    "VULNERABLE".equals(mode)
                            && "MISS".equals(attackerStatus)
                            && "HIT".equals(victimStatus)
                            && sameKey
                            && victimContainsAttackerValue;

            List<String> evidence = new ArrayList<>();
            evidence.add("Mode: " + mode);
            evidence.add("Attacker cache status: " + attackerStatus);
            evidence.add("Victim cache status: " + victimStatus);
            evidence.add("Attacker and victim cache keys "
                    + (sameKey ? "match" : "do not match"));
            evidence.add("Victim response "
                    + (victimContainsAttackerValue
                    ? "contains attacker-controlled value"
                    : "does not contain attacker-controlled value"));

            log("ATTACK_COMPLETED",
                    attackType + " attack completed. Successful: "
                            + attackSuccessful,
                    path, victimKey);

            return new AttackResult(
                    attackType,
                    mode,
                    attackerResponse.statusCode(),
                    victimResponse.statusCode(),
                    attackerStatus,
                    victimStatus,
                    attackerKey,
                    victimKey,
                    attackerResponse.body(),
                    victimResponse.body(),
                    attackSuccessful,
                    List.copyOf(evidence)
            );

        } catch (IOException | InterruptedException | RuntimeException exception) {
            log("ERROR",
                    "Attack simulation failed: "
                            + exception.getClass().getSimpleName(),
                    path, null);
            throw exception;
        }
    }

    private HttpResponse<String> sendRequest(
            String path,
            String attackerValue,
            String attackType
    ) throws IOException, InterruptedException {

        String requestPath = path;

        if ("QUERY".equals(attackType) && attackerValue != null) {
            requestPath += "?theme="
                    + URLEncoder.encode(attackerValue, StandardCharsets.UTF_8);
        }

        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(
                        "http://127.0.0.1:" + proxyPort + requestPath
                ))
                .timeout(Duration.ofSeconds(5))
                .GET();

        if ("HEADER".equals(attackType) && attackerValue != null) {
            builder.header("X-Forwarded-Host", attackerValue);
        }

        return client.send(
                builder.build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
        );
    }

    private void ensureSuccessfulProxyResponse(
            HttpResponse<String> response,
            String requestRole
    ) throws IOException {
        int statusCode = response.statusCode();
        if (statusCode < 200 || statusCode >= 300) {
            throw new IOException(
                    requestRole + " request failed through Proxy with HTTP " + statusCode
            );
        }

        String status = cacheStatus(response);
        if (!"HIT".equals(status) && !"MISS".equals(status)) {
            throw new IOException(
                    requestRole + " request did not return a cache HIT or MISS status"
            );
        }
    }

    private String cacheStatus(HttpResponse<String> response) {
        return response.headers()
                .firstValue("X-Cache-Status")
                .orElse("UNKNOWN")
                .toUpperCase(Locale.ROOT);
    }

    /**
     * Returns the cache key for a specific request occurrence in this attack.
     * Both attacker and victim requests use the same path, so selecting only
     * the latest matching event would incorrectly report the victim key twice.
     */
    private String findCacheKey(String path, int startIndex, int occurrence) {
        List<TimelineEvent> events = timelineLogger.getEvents();
        int matchingOccurrence = 0;

        for (int index = Math.min(startIndex, events.size()); index < events.size(); index++) {
            TimelineEvent event = events.get(index);
            if (path.equals(event.path())
                    && ("CACHE_HIT".equals(event.type())
                    || "CACHE_MISS".equals(event.type()))) {
                if (matchingOccurrence == occurrence) {
                    return event.cacheKey();
                }
                matchingOccurrence++;
            }
        }

        return null;
    }

    private void validateAttackerValue(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(
                    "Attacker value cannot be empty"
            );
        }

        if (value.contains("\r") || value.contains("\n")) {
            throw new IllegalArgumentException(
                    "Attacker value contains invalid characters"
            );
        }

        if (value.length() > 200) {
            throw new IllegalArgumentException(
                    "Attacker value is too long"
            );
        }
    }

    private void log(
            String type,
            String description,
            String path,
            String cacheKey
    ) {
        timelineLogger.add(new TimelineEvent(
                Instant.now(),
                type,
                description,
                path,
                cacheKey
        ));
    }

    public record AttackResult(
            String attackType,
            String mode,
            int attackerHttpStatus,
            int victimHttpStatus,
            String attackerCacheStatus,
            String victimCacheStatus,
            String attackerCacheKey,
            String victimCacheKey,
            String attackerResponse,
            String victimResponse,
            boolean attackSuccessful,
            List<String> evidence
    ) {
        public AttackResult {
            evidence = List.copyOf(evidence);
        }
    }
}
