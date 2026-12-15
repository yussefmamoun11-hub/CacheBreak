package com.cachebreak.cache;

import com.cachebreak.model.HeaderBag;
import com.cachebreak.model.RequestData;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CacheKeyBuilderTest {

    private final CacheKeyBuilder builder = new CacheKeyBuilder();

    private CacheDecision decision(
            Set<String> headers,
            Set<String> queries
    ) {
        return new CacheDecision(
                true,
                Duration.ofSeconds(30),
                headers,
                queries,
                true
        );
    }

    private RequestData request(
            String method,
            String path,
            Map<String, List<String>> query,
            HeaderBag headers
    ) {
        return new RequestData(
                method, path, query, headers, ""
        );
    }

    @Test
    void sameRequestProducesSameKey() {
        RequestData request = request(
                "GET", "/home", Map.of(), new HeaderBag()
        );

        CacheDecision decision = decision(Set.of(), Set.of());

        assertEquals(
                builder.build(request, decision),
                builder.build(request, decision)
        );
    }

    @Test
    void differentMethodProducesDifferentKey() {
        CacheDecision decision = decision(Set.of(), Set.of());

        String getKey = builder.build(
                request("GET", "/home", Map.of(), new HeaderBag()),
                decision
        );

        String postKey = builder.build(
                request("POST", "/home", Map.of(), new HeaderBag()),
                decision
        );

        assertNotEquals(getKey, postKey);
    }

    @Test
    void differentPathProducesDifferentKey() {
        CacheDecision decision = decision(Set.of(), Set.of());

        String first = builder.build(
                request("GET", "/home", Map.of(), new HeaderBag()),
                decision
        );

        String second = builder.build(
                request("GET", "/reflect", Map.of(), new HeaderBag()),
                decision
        );

        assertNotEquals(first, second);
    }

    @Test
    void selectedHeaderValueChangesKey() {
        CacheDecision decision =
                decision(Set.of("X-Forwarded-Host"), Set.of());

        HeaderBag firstHeaders = new HeaderBag();
        firstHeaders.add("X-Forwarded-Host", "attacker.lab");

        HeaderBag secondHeaders = new HeaderBag();
        secondHeaders.add("X-Forwarded-Host", "victim.lab");

        String first = builder.build(
                request("GET", "/reflect", Map.of(), firstHeaders),
                decision
        );

        String second = builder.build(
                request("GET", "/reflect", Map.of(), secondHeaders),
                decision
        );

        assertNotEquals(first, second);
    }

    @Test
    void selectedQueryValueChangesKey() {
        CacheDecision decision = decision(
                Set.of(), Set.of("theme")
        );

        String dark = builder.build(
                request(
                        "GET", "/reflect-query",
                        Map.of("theme", List.of("dark")),
                        new HeaderBag()
                ),
                decision
        );

        String light = builder.build(
                request(
                        "GET", "/reflect-query",
                        Map.of("theme", List.of("light")),
                        new HeaderBag()
                ),
                decision
        );

        assertNotEquals(dark, light);
    }

    @Test
    void unselectedHeaderDoesNotChangeKey() {
        CacheDecision decision = decision(Set.of(), Set.of());

        HeaderBag firstHeaders = new HeaderBag();
        firstHeaders.add("X-Extra", "one");

        HeaderBag secondHeaders = new HeaderBag();
        secondHeaders.add("X-Extra", "two");

        String first = builder.build(
                request("GET", "/home", Map.of(), firstHeaders),
                decision
        );

        String second = builder.build(
                request("GET", "/home", Map.of(), secondHeaders),
                decision
        );

        assertEquals(first, second);
    }

    @Test
    void unselectedQueryDoesNotChangeKey() {
        CacheDecision decision = decision(Set.of(), Set.of());

        String first = builder.build(
                request(
                        "GET", "/home",
                        Map.of("unused", List.of("one")),
                        new HeaderBag()
                ),
                decision
        );

        String second = builder.build(
                request(
                        "GET", "/home",
                        Map.of("unused", List.of("two")),
                        new HeaderBag()
                ),
                decision
        );

        assertEquals(first, second);
    }

    @Test
    void repeatedQueryValuesArePreservedInOrder() {
        CacheDecision decision = decision(
                Set.of(), Set.of("tag")
        );

        String first = builder.build(
                request(
                        "GET", "/home",
                        Map.of("tag", List.of("red", "blue")),
                        new HeaderBag()
                ),
                decision
        );

        String second = builder.build(
                request(
                        "GET", "/home",
                        Map.of("tag", List.of("blue", "red")),
                        new HeaderBag()
                ),
                decision
        );

        assertNotEquals(first, second);
    }

    @Test
    void headerNameCaseDoesNotChangeKey() {
        CacheDecision decision = decision(
                Set.of("X-Token"), Set.of()
        );

        HeaderBag firstHeaders = new HeaderBag();
        firstHeaders.add("X-Token", "abc");

        HeaderBag secondHeaders = new HeaderBag();
        secondHeaders.add("x-token", "abc");

        String first = builder.build(
                request("GET", "/home", Map.of(), firstHeaders),
                decision
        );

        String second = builder.build(
                request("GET", "/home", Map.of(), secondHeaders),
                decision
        );

        assertEquals(first, second);
    }

    @Test
    void queryParameterNamesRemainCaseSensitive() {
        CacheDecision decision = decision(
                Set.of(), Set.of("theme")
        );

        String lower = builder.build(
                request(
                        "GET", "/home",
                        Map.of("theme", List.of("dark")),
                        new HeaderBag()
                ),
                decision
        );

        String upper = builder.build(
                request(
                        "GET", "/home",
                        Map.of("Theme", List.of("dark")),
                        new HeaderBag()
                ),
                decision
        );

        assertNotEquals(lower, upper);
    }

    @Test
    void missingQueryDiffersFromEmptyQuery() {
        CacheDecision decision = decision(
                Set.of(), Set.of("theme")
        );

        String missing = builder.build(
                request("GET", "/home", Map.of(), new HeaderBag()),
                decision
        );

        String empty = builder.build(
                request(
                        "GET", "/home",
                        Map.of("theme", List.of()),
                        new HeaderBag()
                ),
                decision
        );

        assertNotEquals(missing, empty);
    }

    @Test
    void missingHeaderDiffersFromEmptyHeader() {
        CacheDecision decision = decision(
                Set.of("X-Test"), Set.of()
        );

        String missing = builder.build(
                request("GET", "/home", Map.of(), new HeaderBag()),
                decision
        );

        HeaderBag emptyHeader = new HeaderBag();
        emptyHeader.add("X-Test", "");

        String presentEmpty = builder.build(
                request("GET", "/home", Map.of(), emptyHeader),
                decision
        );

        assertNotEquals(missing, presentEmpty);
    }

    @Test
    void collisionProneInputsProduceDifferentKeys() {
        CacheDecision decision = decision(
                Set.of(), Set.of("x", "y")
        );

        Map<String, List<String>> firstQuery = new LinkedHashMap<>();
        firstQuery.put("x", List.of("a|bc"));
        firstQuery.put("y", List.of("z"));

        Map<String, List<String>> secondQuery = new LinkedHashMap<>();
        secondQuery.put("x", List.of("a"));
        secondQuery.put("y", List.of("bc|z"));

        String first = builder.build(
                request("GET", "/home", firstQuery, new HeaderBag()),
                decision
        );

        String second = builder.build(
                request("GET", "/home", secondQuery, new HeaderBag()),
                decision
        );

        assertNotEquals(first, second);
    }

    @Test
    void queryMapInsertionOrderDoesNotChangeKey() {
        CacheDecision decision = decision(
                Set.of(), Set.of("x", "y")
        );

        Map<String, List<String>> firstQuery = new LinkedHashMap<>();
        firstQuery.put("x", List.of("one"));
        firstQuery.put("y", List.of("two"));

        Map<String, List<String>> secondQuery = new LinkedHashMap<>();
        secondQuery.put("y", List.of("two"));
        secondQuery.put("x", List.of("one"));

        String first = builder.build(
                request("GET", "/home", firstQuery, new HeaderBag()),
                decision
        );

        String second = builder.build(
                request("GET", "/home", secondQuery, new HeaderBag()),
                decision
        );

        assertEquals(first, second);
    }

    @Test
    void repeatedHeaderValuesArePreserved() {
        CacheDecision decision = decision(
                Set.of("X-Tag"), Set.of()
        );

        HeaderBag firstHeaders = new HeaderBag();
        firstHeaders.add("X-Tag", "one");
        firstHeaders.add("X-Tag", "two");

        HeaderBag secondHeaders = new HeaderBag();
        secondHeaders.add("X-Tag", "two");
        secondHeaders.add("X-Tag", "one");

        String first = builder.build(
                request("GET", "/home", Map.of(), firstHeaders),
                decision
        );

        String second = builder.build(
                request("GET", "/home", Map.of(), secondHeaders),
                decision
        );

        assertNotEquals(first, second);
    }
}