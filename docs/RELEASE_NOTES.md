# Release Notes â€” Full Red Team Campaign

## Validated local release candidate â€” 15 December 2026

The isolated release candidate was exercised against its local Windows-hosted CacheBreak services with the independent Ubuntu Red Team client.

### Recorded demonstration

- Campaign ID: `CB-20261215-225356-9E89`
- Campaign status: `COMPLETED`
- Registered stages: 4
- Header / VULNERABLE: `POISONING_CONFIRMED`
- Header / SECURE: `MITIGATION_CONFIRMED`
- Query / VULNERABLE: `POISONING_CONFIRMED`
- Query / SECURE: `MITIGATION_CONFIRMED`
- Campaign Center summary: 1 campaign group, 4 registered stages, 2 poisoning confirmations, 2 mitigation confirmations.

### Regression validation

The user-provided Maven run after the campaign UI and Linux tool installation reported 300 tests, 0 failures, 0 errors, and 0 skipped (`BUILD SUCCESS`). CI on the published commit should be used as the repository-side verification record.

### Known operational boundaries

- Dashboard external run history is held in memory and is cleared when the Java backend restarts.
- The Linux operator retains detailed JSON and Markdown reports locally under `~/CacheBreak-Evidence/Campaigns/`.
- Cache Inspector displays live cache entries, not an immutable historical cache snapshot per campaign.
- The external run registry validates submitted client measurements; it is not cryptographically attested proxy telemetry.
