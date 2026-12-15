# Architecture

## Runtime composition

`com.cachebreak.Main` is the composition root. It starts the Origin service, constructs one shared `CacheService`, starts the Proxy with that cache service, and starts the Dashboard with references to the same cache service, timeline logger, Origin, and Proxy.

| Component | Responsibility | Local endpoint / contract |
|---|---|---|
| Origin Server | Produces the origin responses used by the cache lab | `127.0.0.1:8081` |
| Cache Proxy | Accepts client HTTP requests and delegates cache-enabled traffic to `CacheService` | `127.0.0.1:8080` |
| CacheService | Applies cache policy, key construction, lookup, expiry, insertion, and statistics | Shared Java object |
| TimelineLogger | Retains ordered runtime events and returns immutable snapshots | In-process event stream |
| Dashboard/API | Exposes health, dashboard statistics, cache snapshots, mode, attack runs, and timeline data | `127.0.0.1:8082/api/*` |
| Linux Red Team client | Executes real attacker/victim requests and registers measured run summaries | Operator-side Python CLI |

## Request path

```mermaid
sequenceDiagram
    participant Client
    participant Proxy
    participant Cache as CacheService
    participant Origin
    participant Timeline
    Client->>Proxy: HTTP request
    Proxy->>Timeline: REQUEST_RECEIVED
    Proxy->>Cache: handle(request)
    alt Cache HIT
        Cache->>Timeline: CACHE_HIT
        Cache-->>Proxy: cached response
    else Cache MISS
        Cache->>Timeline: CACHE_MISS
        Cache->>Origin: fetch origin response
        Origin-->>Cache: response
        Cache->>Timeline: CACHE_INSERT / origin events
        Cache-->>Proxy: origin response
    end
    Proxy-->>Client: HTTP response + X-Cache-Status
```

Health probes are handled separately by the Proxy and should not be counted as ordinary cache traffic.

## Security modes

- `VULNERABLE`: the lab policy deliberately omits the tested unkeyed request input from cache identity, allowing the attacker/victim sequence to demonstrate cache poisoning.
- `SECURE`: the tested input participates in cache identity, separating the attacker and victim cache keys in the demonstrated scenarios.

The mode is a controlled lab switch. It is not a production security recommendation by itself; real deployments must define cache-key policy for every request input that can affect a response.

## Campaign workflow

The Linux operator performs preflight, runs the Header and Query scenarios in both modes, captures attacker/victim responses and cache statuses, compares cache keys, and writes JSON/Markdown evidence. The Java API stores the submitted run summaries and the Campaign Center groups them using the campaign/run identifiers.

## Data lifecycle and boundaries

- Cache entries, counters, and timeline events are runtime state.
- Dashboard external attack-run history is currently held in memory and bounded to the most recent 25 records.
- The operator's JSON and Markdown evidence is stored locally under `~/CacheBreak-Evidence/Campaigns/` and is not automatically uploaded to GitHub.
- Cache Inspector shows current cache entries, not a historical cache snapshot for every completed campaign.
