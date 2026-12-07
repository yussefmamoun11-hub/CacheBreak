# CacheBreak — API & Integration Contracts
Version: 0.1
Status: DRAFT — Requires approval from Yussef and Ganna

## 1. General Rules

- Java 21.
- Maven single-module project.
- Root package: com.cachebreak.
- No Spring Boot, database, Docker, Node.js backend, or external APIs.
- All HTTP communication is local.
- All shared interfaces must be agreed upon before dependent implementation.
- Do not change public method signatures without team approval.

## 2. Package Ownership

| Package | Owner | Responsibility |
|---|---|---|
| model | Ganna | Shared HTTP models |
| structures | Yussef | Custom data structures |
| cache | Yussef | Cache engine and policies |
| server | Ganna | Origin and Proxy servers |
| attack | Ganna | Local attack simulation |
| api | Ganna | Dashboard API |
| logging | Ganna | Timeline |
| resources/static | Ganna | GUI |

Main.java and documentation are shared responsibilities.

## 3. HeaderEntry

Package: com.cachebreak.model

Proposed declaration:

public record HeaderEntry(String name, String value) {}

Rules:
- name and value cannot be null.
- Header names are compared case-insensitively.
- Duplicate header names and values are supported.
- Original HTTP wire ordering is not guaranteed.

## 4. DynamicArray

Package: com.cachebreak.structures
Owner: Yussef

Required public API:

- void add(E element)
- E get(int index)
- void set(int index, E element)
- E remove(int index)
- int size()
- void clear()
- void resize(int newCapacity)
- Iterator<E> iterator()

Rules:
- Generic implementation.
- Automatic growth when adding beyond capacity.
- Reject invalid indexes.
- resize cannot reduce capacity below current size.
- Null elements are rejected.
- HeaderBag will use this implementation.

## 5. HeaderBag

Package: com.cachebreak.model
Owner: Ganna
Dependency: DynamicArray

Proposed public API:

- void add(String name, String value)
- void set(String name, String value)
- Optional<String> firstValue(String name)
- List<String> allValues(String name)
- boolean contains(String name)
- boolean remove(String name)
- int size()
- List<HeaderEntry> entries()
- HeaderBag copy()

Rules:
- Header lookup is case-insensitive.
- Multiple values for the same header are supported.
- set replaces all existing values for that name.
- entries returns a defensive snapshot.
- HeaderBag must not expose its internal DynamicArray.

## 6. RequestData

Package: com.cachebreak.model
Owner: Ganna

Fields:

- String method
- String path
- Map<String, List<String>> queryParameters
- HeaderBag headers
- String body

Rules:
- method is normalized to uppercase.
- path excludes the query string.
- query parameters preserve repeated values.
- query parameter names are compared case-sensitively.
- query collections are defensive copies.
- body uses UTF-8 text for the MVP.
- method, path, headers and body cannot be null.
- absent query parameters produce an empty collection.

## 7. ResponseData

Package: com.cachebreak.model
Owner: Ganna

Fields:

- int statusCode
- HeaderBag headers
- String body

Rules:
- statusCode must be between 100 and 599.
- headers and body cannot be null.
- copy mutable header data when crossing component boundaries.
- body uses UTF-8 text for the MVP.

## 8. Cache Types

Package: com.cachebreak.cache
Owner: Yussef

### SecurityMode

Values:
- VULNERABLE
- SECURE

### CacheStatus

Values:
- HIT
- MISS
- BYPASS

### CacheResult

Proposed fields:

- ResponseData response
- CacheStatus status
- String cacheKey

Rules:
- response cannot be null.
- cacheKey may be empty for BYPASS.
- response must be independent of mutable cached data.

### OriginFetcher

Functional interface:

ResponseData fetch(RequestData request) throws IOException;

Rules:
- Called only when a cacheable request misses.
- Origin failures must not create cache entries.
- No fake response should be stored after an Origin failure.

## 9. CachePolicy

Package: com.cachebreak.cache
Owner: Yussef

Proposed method:

CacheDecision evaluate(RequestData request, SecurityMode mode);

CacheDecision contains:

- boolean cacheable
- Duration ttl
- Set<String> varyHeaders
- Set<String> varyQueryParameters
- boolean sharedCacheAllowed

Rules:
- Only GET is cacheable in the MVP.
- Only successful responses may be stored.
- TTL must be positive for cacheable responses.
- Personalized /account responses are never shared.
- Only explicitly approved routes are cacheable.
- Policy must be deterministic.

Initial route policy:

| Route | Vulnerable | Secure |
|---|---|---|
| /home | Cache normally | Cache normally |
| /reflect | Ignore X-Forwarded-Host in key | Include X-Forwarded-Host |
| /reflect-query | Ignore theme in key | Include theme |
| /account | BYPASS | BYPASS |

Initial TTL for approved demo routes: 30 seconds.

## 10. CacheKeyBuilder

Package: com.cachebreak.cache
Owner: Yussef

Proposed method:

String build(RequestData request, CacheDecision decision);

Key inputs:
- HTTP method
- Path
- Selected query parameters
- Selected headers

Rules:
- Deterministic output.
- Header names normalized to lowercase.
- Query parameter names sorted for deterministic serialization.
- Repeated values preserved.
- Selected header values must affect the key.
- Different security-relevant inputs must not collide in Secure Mode.

## 11. CacheService

Package: com.cachebreak.cache
Owner: Yussef

Proposed public API:

CacheResult handle(RequestData request) throws IOException;

void clear();

void setMode(SecurityMode mode);

SecurityMode getMode();

CacheStats getStats();

List<CacheEntrySnapshot> getEntries();

Dependencies:
- CacheStore
- CachePolicy
- CacheKeyBuilder
- OriginFetcher
- Clock

Rules:
- ProxyServer depends only on CacheService.
- CacheService owns cache orchestration.
- Cache MISS invokes OriginFetcher.
- Cache HIT returns a defensive response copy.
- BYPASS does not create a cache entry.
- Mode switching clears the existing cache atomically.
- Cache counters remain cumulative when mode changes.

## 12. CacheStore and LRU

Package: com.cachebreak.cache
Owner: Yussef

Internal data structures:

- HashMap<String, DoublyLinkedList.Node<CacheEntry>>
- DoublyLinkedList<CacheEntry>

LRU:
- Head = Most Recently Used.
- Tail = Least Recently Used.
- HIT moves entry to head.
- Insert adds entry at head.
- Capacity overflow evicts tail.
- HashMap and list must remain synchronized.

DoublyLinkedList proposed API:

- Node<E> addFirst(E element)
- boolean remove(Node<E> node)
- E removeLast()
- void moveToFront(Node<E> node)
- E getFirst()
- E getLast()
- int size()
- boolean isEmpty()

All structural operations must preserve list invariants.

## 13. CacheStats

Proposed fields:

- long totalRequests
- long cacheHits
- long cacheMisses
- long cacheBypasses
- int cacheSize

Counters must be thread-safe.

## 14. Timeline Contract

Package: com.cachebreak.logging
Owner: Ganna

Proposed event fields:

- Instant timestamp
- String type
- String description
- String path
- String cacheKey

Optional path and cacheKey may be null when unavailable.

Supported event types:

- SERVER_STARTED
- REQUEST_RECEIVED
- CACHE_HIT
- CACHE_MISS
- ORIGIN_REQUEST
- ORIGIN_RESPONSE
- CACHE_INSERT
- CACHE_EXPIRED
- LRU_EVICTION
- ATTACK_STARTED
- ATTACK_COMPLETED
- VICTIM_REQUEST
- MODE_CHANGED
- ERROR

Timeline must record real events only.

## 15. Dashboard HTTP Contract

Base URL:

http://localhost:8082/api

All API responses use JSON.

Success envelope:

{
  "success": true,
  "data": {},
  "message": "Operation completed"
}

Error envelope:

{
  "success": false,
  "data": null,
  "message": "Operation failed"
}

Endpoints:

### GET /health

Returns:
- dashboard
- origin
- proxy

### GET /dashboard

Returns:
- mode
- totalRequests
- cacheHits
- cacheMisses
- cacheSize

### GET /cache

Returns entries containing:
- key
- path
- status
- remainingTtlSeconds
- lruPosition
- bodyPreview

### POST /cache/clear

Returns:
- cleared
- remainingEntries

### GET /mode

Returns current mode.

### POST /mode

Request:
{
  "mode": "SECURE"
}

Allowed values:
- VULNERABLE
- SECURE

Changing mode clears cache.

### POST /attack/header

Request:
{
  "attackerValue": "attacker.example"
}

Returns actual execution evidence:
- attackType
- mode
- attackerCacheStatus
- victimCacheStatus
- attackSuccessful
- attackerResponse
- victimResponse
- evidence

### POST /attack/query

Request:
{
  "attackerValue": "attacker-theme"
}

Returns actual execution evidence:
- attackType
- mode
- attackerCacheStatus
- victimCacheStatus
- attackSuccessful
- evidence

### GET /timeline

Returns events containing:
- timestamp
- type
- description
- path
- cacheKey

### POST /audit

Deferred until the two main attacks work.

Rules:
- Never return hardcoded metrics or attack results.
- Use appropriate HTTP status codes.
- Do not expose stack traces to the GUI.
- Frontend and API share the same Origin.
- No unnecessary CORS configuration.

## 16. Security Scenario Contracts

### Header Poisoning

Route: /reflect

Input:
X-Forwarded-Host

Vulnerable:
- Header affects Origin response.
- Header is excluded from cache key.
- Attacker and victim may share the same key.

Secure:
- Header is included in the cache key.
- Victim must not receive attacker's affected response.

### Query Poisoning

Route: /reflect-query

Input:
theme

Vulnerable:
- theme affects Origin response.
- theme is excluded from cache key.

Secure:
- theme is included in cache key.
- Victim must not receive attacker's affected response.

Every scenario starts with a cache clear.

All tests remain inside the local lab.

## 17. Thread Safety

Initial MVP strategy:

- CacheStore public operations are synchronized.
- CacheService protects mode changes and cache orchestration.
- Statistics use thread-safe updates.
- Timeline uses thread-safe event storage.
- Mode change and cache clearing are atomic from the service perspective.

The initial implementation prioritizes correctness and deterministic tests over throughput.

## 18. Exception and Null Strategy

- Reject null required arguments with Objects.requireNonNull.
- Reject invalid numeric ranges with IllegalArgumentException.
- Origin network failures propagate as IOException.
- Do not silently swallow exceptions.
- Optional query values return empty collections.
- Do not store failed Origin responses.
- Do not expose internal exceptions to the GUI.

## 19. Integration Rules

- Ganna may implement models, Origin Server and GUI skeleton independently.
- HeaderBag waits for DynamicArray public API.
- Proxy forwarding may be developed with a temporary local adapter.
- Proxy integration waits for CacheService.
- Attack end-to-end tests wait for Proxy and Cache.
- GUI may use mock data until Dashboard API is ready.
- No developer changes another developer's owned files without coordination.

## 20. Dependency Decision

Gson is proposed for JSON serialization/deserialization because the Dashboard API requires JSON.

Do not modify pom.xml until both developers approve the dependency.

## 21. Approval

This document is a proposed shared contract.

Before dependent implementation:
- Yussef reviews cache and structures contracts.
- Ganna reviews models, HTTP and dashboard contracts.
- Both approve the method signatures.
- Any agreed changes are committed to this document first.

No implementation should rely on an unapproved signature.
