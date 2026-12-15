# Demo Runbook

## Before the demonstration

1. Use the isolated `CacheBreak-full-attack-lab` working copy.
2. Ensure JDK 21 and Maven are installed.
3. Start the Java application on the Windows host and keep its terminal open.
4. Confirm the Dashboard, Proxy, and Origin report healthy.
5. Start Ubuntu/WSL and verify it can reach `127.0.0.1:8082` using the configured WSL networking mode.

## Start the Windows services

```powershell
cd C:\Users\<windows-user>\CacheBreak-full-attack-lab
mvn -q -DskipTests compile
java -cp target/classes com.cachebreak.Main
```

## Run the Linux campaign

```bash
cd /mnt/c/Users/<windows-user>/CacheBreak-full-attack-lab/tools
./install-linux.sh /mnt/c/Users/<windows-user>/CacheBreak-full-attack-lab
source ~/.bashrc
cachebreak-attack
```

Confirm the campaign prompt. The operator should report four stage results with actual HTTP and cache outcomes.

## Expected four-stage comparison

| Stage | Mode | Expected cache observation | Interpretation |
|---|---|---|---|
| Header / H-VUL | VULNERABLE | Attacker MISS, victim HIT, same key | Poisoning reproduced |
| Header / H-SEC | SECURE | Attacker MISS, victim MISS, different keys | Mitigation demonstrated |
| Query / Q-VUL | VULNERABLE | Attacker MISS, victim HIT, same key | Poisoning reproduced |
| Query / Q-SEC | SECURE | Attacker MISS, victim MISS, different keys | Mitigation demonstrated |

The actual verdict is calculated from each run's measured responses. Do not present the expected values as results unless the live run returned them.

## Dashboard walkthrough

1. **Overview:** show request totals, cache hits/misses, active mode, and service health.
2. **Cache Inspector:** inspect currently retained cache entries and their keys/TTL/LRU metadata.
3. **Traffic Monitor:** show actual request and cache-decision events from the timeline.
4. **Attack Center:** show the individual scenario simulation and external run records.
5. **Security Timeline:** walk through request, cache, origin, mode, and attack events.
6. **Campaign Center:** show campaign grouping, four registered stages, vulnerable-mode outcomes, secure-mode mitigations, and run IDs.

## Evidence

The Linux client writes JSON and Markdown reports under `~/CacheBreak-Evidence/Campaigns/`. Keep those files with the demo deliverables; do not commit environment-specific evidence or sensitive response bodies to a public repository.

## Reset / cleanup

Stop the Windows Java process with `Ctrl+C`. The campaign restores the mode that was active before it began. Do not leave the lab in `VULNERABLE` mode for any non-lab service.
