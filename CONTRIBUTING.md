# Contributing

## Development workflow

1. Create a focused branch from the current integration baseline.
2. Keep changes scoped to one component or capability.
3. Preserve existing public contracts unless a versioned change is agreed.
4. Add or update JUnit tests for behavior changes.
5. Run `mvn clean verify` before opening a pull request.
6. Include a concise problem statement, implementation summary, test evidence, and any operational impact.

## Engineering expectations

- Prefer small, reviewable changes over broad rewrites.
- Keep the CacheService and cache-key behavior covered by regression tests.
- Do not commit `target/`, local IDE files, `.env`, credentials, private keys, or unsanitized evidence reports.
- Keep the campaign runner scoped to the local lab unless a separately authorized test target is configured.
- Document API contract changes in `docs/API_REFERENCE.md`.

## Commit style

Use clear imperative messages, for example:

- `feat(cache): add cache-entry inspection metadata`
- `fix(proxy): exclude health probes from cache counters`
- `test(cache): cover secure cache-key separation`
- `docs: describe full red-team campaign workflow`
