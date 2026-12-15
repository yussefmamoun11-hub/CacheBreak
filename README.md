# CacheBreak


[![Java CI](https://github.com/yussefmamoun11-hub/CacheBreak/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/yussefmamoun11-hub/CacheBreak/actions/workflows/ci.yml)
[![Java](https://img.shields.io/badge/Java-21-ED8B00?logo=openjdk&logoColor=white)](https://openjdk.org/)
[![Maven](https://img.shields.io/badge/Build-Apache%20Maven-C71A36?logo=apachemaven&logoColor=white)](https://maven.apache.org/)
[![Platform](https://img.shields.io/badge/Platform-Windows%20%7C%20Ubuntu-0078D4?logo=windows&logoColor=white)](https://ubuntu.com/)


**A Java-based web cache security lab for analyzing cache-key behavior, demonstrating web cache poisoning, and validating defensive cache-key policies.**

CacheBreak provides a local, reproducible environment in which an operator can observe how request inputs influence cache identity, compare vulnerable and secure modes, and inspect the resulting HTTP and cache-decision evidence through a live dashboard.

> **Scope:** CacheBreak is an educational security-testing lab. Run it only against the local services started by this project or another environment you own and are explicitly authorized to test.


## Documentation

- [Architecture](docs/ARCHITECTURE.md) — runtime components and request flow.
- [API Reference](docs/API_REFERENCE.md) — Dashboard endpoints and response contracts.
- [Threat Model](docs/THREAT_MODEL.md) — assets, trust boundaries, and security assumptions.
- [Testing](docs/TESTING.md) — regression coverage and CI workflow.
- [Demo Runbook](docs/DEMO_RUNBOOK.md) — reproducible local demonstration steps.
- [Release Notes](docs/RELEASE_NOTES.md) — validated campaign snapshot and known operational boundaries.
- [Security Policy](SECURITY.md) — responsible use and security reporting.
- [Contributing](CONTRIBUTING.md) — development and contribution workflow.

## Capability overview

- **Cache engine:** cache lookup, insertion, TTL handling, LRU eviction, cache statistics, and security-mode-aware cache-key generation.
- **Local service topology:** an Origin Server, a Cache Proxy, and a Dashboard/API service sharing the same cache service instance.
- **Attack simulation:** HTTP-based Header Poisoning and Query Poisoning scenarios, each evaluated in `VULNERABLE` and `SECURE` modes.
- **Red Team campaign runner:** a Linux terminal operator tool that executes a four-stage campaign and correlates attacker/victim cache outcomes.
- **Operational dashboard:** Overview, Cache Inspector, Traffic Monitor, Attack Center, Security Timeline, System Health, and Campaign Center.
- **Evidence:** stage-level results plus JSON and Markdown campaign reports generated on the Linux operator host.
- **Regression suite:** Maven/JUnit tests for cache primitives, key building, server behavior, timeline events, and proxy/cache integration.

## Architecture

```mermaid
flowchart LR
    RT[Ubuntu Red Team TUI] -->|real HTTP| PX[Cache Proxy :8080]
    PX --> CS[Shared CacheService]
    CS -->|MISS / fetch| OR[Origin Server :8081]
    CS -->|HIT / MISS / INSERT| TL[Timeline Logger]
    OR --> PX
    DS[Dashboard + API :8082] --> CS
    DS --> TL
    RT -->|campaign run registration| DS
    DS --> UI[Browser Dashboard]
```

`Main` composes the services. The Proxy and Dashboard use the same `CacheService`; the dashboard reads live statistics, cache-entry snapshots, mode, health, attack-run records, and timeline events from the Java backend.

## Technology stack

| Area | Technology |
|---|---|
| Runtime | Java 21 |
| Build | Apache Maven |
| Tests | JUnit 5 |
| HTTP services | JDK `HttpServer` and `HttpClient` |
| Dashboard | HTML, CSS, JavaScript |
| Red Team operator | Python 3, Rich terminal UI |
| Linux environment | Ubuntu 24.04 / WSL2 |
| Version control | Git and GitHub |

## Quick start

### 1. Start CacheBreak on Windows

Requirements: JDK 21 and Maven 3.9+ available on `PATH`.

```powershell
mvn clean verify
mvn -q -DskipTests compile
java -cp target/classes com.cachebreak.Main
```

The services bind to localhost:

| Service | URL | Port |
|---|---|---:|
| Cache Proxy | `http://127.0.0.1:8080` | 8080 |
| Origin Server | `http://127.0.0.1:8081` | 8081 |
| Dashboard/API | `http://127.0.0.1:8082` | 8082 |

Open the dashboard at <http://127.0.0.1:8082/>.

### 2. Install and run the Linux Red Team tool

Keep the Windows CacheBreak process running. From Ubuntu/WSL, run:

```bash
cd /mnt/c/Users/<windows-user>/CacheBreak-full-attack-lab/tools
chmod +x install-linux.sh
./install-linux.sh /mnt/c/Users/<windows-user>/CacheBreak-full-attack-lab
source ~/.bashrc
cachebreak-attack
```

The launcher performs a preflight against the local Dashboard, Proxy, Origin, and external attack-run API. Confirm the campaign prompt to run the four stages. The Linux client uses real HTTP requests against the configured local CacheBreak services.

### 3. Campaign stages

| Stage | Attack | Mode | Expected observation |
|---|---|---|---|
| H-VUL | Header Poisoning | VULNERABLE | Attacker `MISS`, victim `HIT`, same cache key, attacker value observed in victim response |
| H-SEC | Header Poisoning | SECURE | Attacker and victim use different keys; poisoning is not reproduced |
| Q-VUL | Query Poisoning | VULNERABLE | Attacker `MISS`, victim `HIT`, same cache key, attacker value observed in victim response |
| Q-SEC | Query Poisoning | SECURE | Attacker and victim use different keys; poisoning is not reproduced |

These are expected lab observations, not hard-coded outcomes. Each run is evaluated from the received HTTP/cache statuses, cache keys, and response body.

## Evidence and reporting

The Linux operator writes one JSON evidence file and one Markdown report per campaign under:

```text
~/CacheBreak-Evidence/Campaigns/
```

The dashboard Campaign Center groups the registered run IDs into a campaign summary and presents stage-level outcomes. Detailed response evidence and local reports remain on the operator machine. The Java campaign/run registry is in-memory in this release; dashboard history is therefore reset when the backend process restarts. Preserve the generated JSON/Markdown reports as the durable campaign record.

## Verification

Run the full regression suite from the repository root:

```bash
mvn clean verify
```

The isolated release candidate was last verified locally with **300 tests, 0 failures, 0 errors, and 0 skipped** on 15 December 2026. The repository CI workflow also runs `mvn clean verify` on pushes and pull requests; its GitHub Actions result is authoritative for the pushed commit.

## Repository map

```text
src/main/java/com/cachebreak/
  attack/       Attack simulation orchestration
  cache/        Cache policy, entries, statistics, store, and key builder
  logging/      Timeline event logging
  model/        Request, response, header, and timeline models
  server/       Origin, Proxy, Dashboard, and request parsers
  structures/   Custom dynamic-array and doubly-linked-list structures
src/main/resources/static/
  index.html    Dashboard shell and views
  css/          Dashboard styling
  js/           Frontend API adapter and application shell
src/test/java/  JUnit unit and integration tests
 tools/         Red Team operator and platform launch/install scripts
 docs/          Architecture, API, testing, and demo documentation
 .github/       CI and contribution templates
```

## Project status

The local demonstration recorded one completed campaign with four registered stages: two vulnerable-mode poisoning outcomes and two secure-mode mitigation outcomes. The dashboard showed all four stage records and the campaign summary. This is a lab demonstration result, not a claim about the behavior of arbitrary production caches.

## Security and responsible use

- Keep the target bound to the local lab unless a separately authorized test environment is configured.
- Do not use the tooling against third-party systems without explicit written authorization.
- Do not commit credentials, tokens, private keys, `.env` files, generated evidence containing sensitive data, or machine-specific configuration.
- The `VULNERABLE` mode is intentionally insecure and exists only to reproduce and study the lab behavior.

See [SECURITY.md](SECURITY.md), [Architecture](docs/ARCHITECTURE.md), [API Reference](docs/API_REFERENCE.md), and [Demo Runbook](docs/DEMO_RUNBOOK.md).
