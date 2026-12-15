# API Reference

All API routes are served by the Java Dashboard on `http://127.0.0.1:8082/api`.

| Method | Route | Purpose |
|---|---|---|
| GET | `/health` | Reports Dashboard, Origin, and Proxy health |
| GET | `/dashboard` | Current mode and cache request counters |
| GET | `/cache` | Current cache-entry snapshots |
| POST | `/cache/clear` | Clears current cache entries |
| GET | `/mode` | Reads the active security mode |
| POST | `/mode` | Changes the security mode and clears the cache according to the lab behavior |
| POST | `/attack/header` | Runs the backend Header Poisoning scenario |
| POST | `/attack/query` | Runs the backend Query Poisoning scenario |
| GET | `/attack/runs` | Retrieves retained external Red Team run records |
| POST | `/attack/runs` | Registers a measured external Red Team run summary |
| GET | `/timeline` | Retrieves ordered timeline events |

## Response envelope

The Dashboard API uses a JSON envelope with success/data/message information for the integrated endpoints. Error responses include an HTTP error status and an error envelope.

## External run registration

The independent Linux client registers each completed run with its run ID, attack type, mode, attacker/victim HTTP status, cache status, cache keys, and response evidence. The Java backend validates the supplied fields and derives the poisoning outcome from the submitted measurements.

**Trust boundary:** registration is client-originated telemetry. The backend validates and re-evaluates the supplied run summary, but this endpoint is not a cryptographically attested or independently captured proxy-request audit. Treat the JSON report on the operator machine as supporting evidence and keep the lab local.

The in-memory registry retains up to 25 run records. Restarting the Java backend clears this dashboard history; local campaign reports remain available on the operator host.
