# CacheBreak — API & Integration Contracts
Version: 1.0
Status: APPROVED — Frozen shared contract
Approval date: 2026-12-09
Approvals: Yussef and Ganna
Change control: Any public API or behavioral change requires agreement from both developers and an update to this document before dependent implementation.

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
- clear() removes all elements and resets size to zero; it retains the current backing capacity.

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
- add(String, String) rejects null name/value and invalid empty names.
- set(String, String) replaces every case-insensitive match and then stores exactly one value.
- remove(String) returns true if at least one matching entry was removed; otherwise false.
- allValues() and entries() return immutable snapshots detached from internal storage.
- The implemented add(HeaderEntry) overload is part of the supported public API and applies the same validation as add(String, String).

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
- Query parameter keys and value lists are defensively copied; callers cannot mutate RequestData through returned collections.
- Null query keys or null value lists are rejected.
- path must be a non-empty absolute local path beginning with '/'.
- HeaderBag is copied at construction and across component boundaries.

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
- CacheResult must not expose mutable cached response state.

### OriginFetcher

Functional interface:

ResponseData fetch(RequestData request) throws IOException;

Rules:
- Called when a request must be forwarded to Origin: cacheable MISS or BYPASS.
- Origin failures propagate as IOException and must not create or replace cache entries.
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
- Only successful responses (HTTP 2xx) may be stored.
- TTL must be positive for cacheable responses.
- CachePolicy evaluates request attributes and mode; CacheService validates the actual Origin response status before insertion.
- Non-cacheable requests are forwarded to Origin and returned as BYPASS; BYPASS is never inserted.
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
- Key serialization must be unambiguous; delimiter-only concatenation is insufficient unless escaping or length-prefixing prevents collisions.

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
- BYPASS also invokes OriginFetcher but never reads from or writes to the cache.
- Cache HIT returns a defensive response copy.
- Only successful Origin responses with positive TTL are inserted.
- A failed Origin request is never cached.
- totalRequests increments once per request handled; cacheHits, cacheMisses and cacheBypasses are mutually exclusive outcome counters.
- cacheSize reflects the current number of non-expired entries.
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
- addFirst rejects null elements.
- remove(null) and remove(foreignNode) return false without changing the list.
- removeLast(), getFirst() and getLast() return null when the list is empty.
- moveToFront(null) and moveToFront(foreignNode) throw IllegalArgumentException; moving the current head is a no-op.
- A removed node is detached from the list.

## 13. CacheStats

Proposed fields:

- long totalRequests
- long cacheHits
- long cacheMisses
- long cacheBypasses
- int cacheSize

Counters must be thread-safe.
- totalRequests counts all requests handled by CacheService.
- cacheHits counts HIT outcomes; cacheMisses counts cacheable MISS outcomes; cacheBypasses counts BYPASS outcomes.
- cacheSize is the current count of non-expired stored entries.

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

Each component reports an explicit live status; health must reflect actual reachability, not a hardcoded healthy value.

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
- Invalid request bodies or fields return 400; unknown routes return 404; unexpected failures return 500 with a generic message.
- Dashboard values and attack evidence must come from live application state and actual execution.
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
- Temporary mock data is allowed only while an endpoint is genuinely unimplemented; it must be isolated and removed after live integration. The final dashboard must represent real backend state, operations, events, results and errors.

## 20. Dependency Decision

Gson is proposed for JSON serialization/deserialization for the Dashboard API.

Decision: DEFERRED. Do not add Gson or modify pom.xml until both developers explicitly approve the dependency and its version. Approval of this API contract does not authorize a new dependency.

## 21. Approval

This document is the approved shared contract for the MVP.

Approval record (2026-12-09):
- Yussef: structures and cache contract review approved.
- Ganna: models, HTTP and dashboard contract review approved.
- Both developers approved the shared public APIs and integration boundaries.

Frozen decisions:
- DynamicArray and DoublyLinkedList APIs and edge-case behavior are defined above.
- HeaderBag supports duplicate values, case-insensitive lookup, immutable snapshots, and the documented add(HeaderEntry) overload.
- Gson remains deferred and requires a separate dependency decision.

Change control:
- Any change to a public method signature, endpoint, response shape, cache/security rule, or ownership boundary requires agreement from both developers.
- Update this document first, increment the version, and only then implement dependent changes.
- Implementation details may evolve without approval only when they do not change this contract.

No implementation may rely on behavior outside this approved contract without documenting and approving the change first.
