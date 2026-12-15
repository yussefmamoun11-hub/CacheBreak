# Testing and Verification

## Local regression command

```bash
mvn clean verify
```

The latest user-provided local run for the isolated Lab reported:

- Tests run: **300**
- Failures: **0**
- Errors: **0**
- Skipped: **0**
- Maven result: **BUILD SUCCESS**

This result was recorded on 15 December 2026 after the Campaign Center and Linux operator package were installed. It is a local test result; GitHub Actions must run against the published commit to provide independent CI status.

## Test areas in the existing suite

- Cache decisions, entries, snapshots, policies, store behavior, and statistics.
- Cache-key construction and vulnerable/secure key semantics.
- Cache service timeline behavior.
- Header/request/response models.
- Origin and Proxy server behavior.
- Dashboard API and cache integration.
- Custom data structures.

## CI

The GitHub Actions workflow runs `mvn -B -ntp clean verify` with Temurin JDK 21 for pushes and pull requests.

## Live demo validation

The recorded four-stage Linux campaign returned:

- Header / VULNERABLE: poisoning confirmed.
- Header / SECURE: mitigation confirmed.
- Query / VULNERABLE: poisoning confirmed.
- Query / SECURE: mitigation confirmed.

The recorded Campaign Center showed one campaign group, four registered stages, two poisoning confirmations, and two mitigation confirmations. This is a demonstrated local-run outcome, not a replacement for automated tests.
