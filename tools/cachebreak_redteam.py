#!/usr/bin/env python3
"""CacheBreak Full Red Team Campaign — real local HTTP tests, no simulated results."""
from __future__ import annotations

import fcntl
import json
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
from contextlib import contextmanager
from dataclasses import asdict, dataclass
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

from rich import box
from rich.align import Align
from rich.console import Console
from rich.panel import Panel
from rich.prompt import Confirm
from rich.table import Table
from rich.text import Text
from rich.theme import Theme

DASHBOARD = os.environ.get("CACHEBREAK_DASHBOARD", "http://127.0.0.1:8082").rstrip("/")
PROXY = os.environ.get("CACHEBREAK_PROXY", "http://127.0.0.1:8080").rstrip("/")
TIMEOUT = 8
MAX_EVIDENCE_BODY = 80_000  # Existing Java run-registry contract.
THEME = Theme({
    "cb.red": "bold bright_red",
    "cb.orange": "bold dark_orange",
    "cb.good": "bold bright_green",
    "cb.bad": "bold bright_red",
    "cb.info": "bold bright_cyan",
    "cb.muted": "grey70",
})
console = Console(theme=THEME)


@dataclass
class HttpResult:
    status_code: int
    cache_status: str
    body: str
    elapsed_ms: float


STAGES = [
    {"code": "H-VUL", "name": "Header Poisoning", "attack": "HEADER", "mode": "VULNERABLE", "path": "/reflect", "input": "X-Forwarded-Host"},
    {"code": "H-SEC", "name": "Header Poisoning", "attack": "HEADER", "mode": "SECURE", "path": "/reflect", "input": "X-Forwarded-Host"},
    {"code": "Q-VUL", "name": "Query Poisoning", "attack": "QUERY", "mode": "VULNERABLE", "path": "/reflect-query", "input": "theme"},
    {"code": "Q-SEC", "name": "Query Poisoning", "attack": "QUERY", "mode": "SECURE", "path": "/reflect-query", "input": "theme"},
]


def _local_url(url: str, label: str) -> None:
    parsed = urllib.parse.urlparse(url)
    if parsed.scheme != "http" or parsed.hostname not in {"127.0.0.1", "localhost"}:
        raise RuntimeError(f"{label} must point to a local HTTP service (127.0.0.1/localhost): {url}")


_local_url(DASHBOARD, "Dashboard URL")
_local_url(PROXY, "Proxy URL")

# Do not inherit an OS proxy setting for traffic intended for this local lab.
OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))


def request_json(path: str, method: str = "GET", payload: dict[str, Any] | None = None) -> dict[str, Any]:
    raw = None
    headers = {"Accept": "application/json"}
    if payload is not None:
        raw = json.dumps(payload).encode("utf-8")
        headers["Content-Type"] = "application/json"
    req = urllib.request.Request(f"{DASHBOARD}{path}", data=raw, headers=headers, method=method)
    try:
        with OPENER.open(req, timeout=TIMEOUT) as response:
            parsed = json.loads(response.read().decode("utf-8", errors="replace"))
    except urllib.error.HTTPError as exc:
        detail = exc.read().decode("utf-8", errors="replace")[:1000]
        raise RuntimeError(f"Dashboard {method} {path} returned HTTP {exc.code}: {detail}") from exc
    except urllib.error.URLError as exc:
        raise RuntimeError(f"Cannot reach {DASHBOARD}{path}: {exc.reason}") from exc
    if not parsed.get("success"):
        raise RuntimeError(parsed.get("message", f"Dashboard API failed: {path}"))
    return parsed


def api_data(path: str) -> Any:
    return request_json(path)["data"]


def set_mode(mode: str) -> None:
    result = request_json("/api/mode", "POST", {"mode": mode})["data"]
    if result.get("mode") != mode:
        raise RuntimeError(f"Backend did not confirm mode {mode}: {result}")


def clear_cache() -> None:
    result = request_json("/api/cache/clear", "POST")["data"]
    if result.get("cleared") is not True:
        raise RuntimeError(f"Backend did not confirm cache clear: {result}")


def send_proxy_request(path: str, headers: dict[str, str] | None = None) -> HttpResult:
    req_headers = {"Accept": "*/*", "User-Agent": "CacheBreak-Full-RedTeam/2.0"}
    if headers:
        req_headers.update(headers)
    req = urllib.request.Request(f"{PROXY}{path}", headers=req_headers, method="GET")
    started = time.perf_counter()
    try:
        with OPENER.open(req, timeout=TIMEOUT) as response:
            body = response.read().decode("utf-8", errors="replace")
            cache_status = response.headers.get("X-Cache-Status", "").upper()
            result = HttpResult(response.status, cache_status, body, (time.perf_counter() - started) * 1000)
    except urllib.error.HTTPError as exc:
        body = exc.read().decode("utf-8", errors="replace")
        cache_status = exc.headers.get("X-Cache-Status", "").upper() if exc.headers else ""
        result = HttpResult(exc.code, cache_status, body, (time.perf_counter() - started) * 1000)
    except urllib.error.URLError as exc:
        raise RuntimeError(f"Cannot reach local Proxy {PROXY}: {exc.reason}") from exc
    if result.cache_status not in {"HIT", "MISS"}:
        raise RuntimeError(
            f"Proxy did not return a real cache decision for {path}; "
            f"HTTP {result.status_code}, X-Cache-Status={result.cache_status!r}."
        )
    if not 200 <= result.status_code < 300:
        raise RuntimeError(f"Proxy returned HTTP {result.status_code} for {path}: {result.body[:400]}")
    return result


def read_cache_decision(path: str, after_count: int) -> tuple[str, list[dict[str, Any]], int]:
    events = api_data("/api/timeline")
    delta = events[after_count:]
    matches = [
        event for event in delta
        if event.get("path") == path and event.get("type") in {"CACHE_HIT", "CACHE_MISS"}
    ]
    if len(matches) != 1:
        raise RuntimeError(
            f"Timeline correlation was ambiguous for {path}: expected exactly one new cache decision, "
            f"observed {len(matches)}. Stop other traffic to this lab during the campaign and rerun."
        )
    key = matches[0].get("cacheKey")
    if not key:
        raise RuntimeError(f"Timeline event for {path} did not contain a cache key.")
    return str(key), delta, len(events)


def register_run(run: dict[str, Any]) -> dict[str, Any]:
    body_values = (run["attackerResponse"], run["victimResponse"])
    if any(len(value) > MAX_EVIDENCE_BODY for value in body_values):
        raise RuntimeError(
            "Response body exceeded the existing Dashboard run API's 80,000-character limit. "
            "Full evidence is preserved locally; this stage was not registered in the Dashboard."
        )
    fields = {
        "runId": run["runId"],
        "attackType": run["attackType"],
        "mode": run["mode"],
        "attackerValue": run["attackerValue"],
        "attackerHttpStatus": str(run["attackerHttpStatus"]),
        "victimHttpStatus": str(run["victimHttpStatus"]),
        "attackerCacheStatus": run["attackerCacheStatus"],
        "victimCacheStatus": run["victimCacheStatus"],
        "attackerCacheKey": run["attackerCacheKey"],
        "victimCacheKey": run["victimCacheKey"],
        "attackerResponse": run["attackerResponse"],
        "victimResponse": run["victimResponse"],
    }
    encoded = urllib.parse.urlencode(fields).encode("utf-8")
    req = urllib.request.Request(
        f"{DASHBOARD}/api/attack/runs",
        data=encoded,
        headers={"Content-Type": "application/x-www-form-urlencoded; charset=utf-8"},
        method="POST",
    )
    try:
        with OPENER.open(req, timeout=TIMEOUT) as response:
            result = json.loads(response.read().decode("utf-8", errors="replace"))
    except urllib.error.HTTPError as exc:
        detail = exc.read().decode("utf-8", errors="replace")[:1200]
        raise RuntimeError(f"Run was measured but Dashboard registration failed (HTTP {exc.code}): {detail}") from exc
    if not result.get("success"):
        raise RuntimeError(f"Dashboard rejected run registration: {result}")
    return result["data"]


def classify(run: dict[str, Any]) -> tuple[str, bool, bool]:
    poisoned = (
        run["mode"] == "VULNERABLE"
        and run["attackerHttpStatus"] // 100 == 2
        and run["victimHttpStatus"] // 100 == 2
        and run["attackerCacheStatus"] == "MISS"
        and run["victimCacheStatus"] == "HIT"
        and run["sameKey"]
        and run["victimContainsAttackerValue"]
    )
    mitigation = (
        run["mode"] == "SECURE"
        and run["attackerHttpStatus"] // 100 == 2
        and run["victimHttpStatus"] // 100 == 2
        and run["attackerCacheStatus"] == "MISS"
        and run["victimCacheStatus"] == "MISS"
        and not run["sameKey"]
        and not run["victimContainsAttackerValue"]
    )
    if poisoned:
        return "POISONING_CONFIRMED", True, False
    if mitigation:
        return "MITIGATION_CONFIRMED", False, True
    return "NOT_CONFIRMED", False, False


def evidence_dir() -> Path:
    path = Path.home() / "CacheBreak-Evidence" / "Campaigns"
    path.mkdir(parents=True, exist_ok=True)
    return path


def save_campaign(campaign: dict[str, Any]) -> tuple[Path, Path]:
    out_dir = evidence_dir()
    json_path = out_dir / f"{campaign['campaignId']}.json"
    md_path = out_dir / f"{campaign['campaignId']}.md"
    json_path.write_text(json.dumps(campaign, indent=2, ensure_ascii=False), encoding="utf-8")
    lines = [
        f"# CacheBreak Full Red Team Campaign — {campaign['campaignId']}",
        "",
        f"- Status: **{campaign['status']}**",
        f"- Started: {campaign['startedAt']}",
        f"- Finished: {campaign.get('finishedAt', 'in progress')}",
        f"- Original mode: `{campaign.get('originalMode', 'unknown')}`",
        f"- Restored mode: `{campaign.get('restoredMode', 'not confirmed')}`",
        "",
        "## Stage results",
        "",
        "| Stage | Mode | Attacker | Victim | Cache keys | Verdict |",
        "|---|---|---|---|---|---|",
    ]
    for stage in campaign.get("stages", []):
        if stage.get("status") != "COMPLETED":
            lines.append(f"| {stage.get('name', stage.get('code'))} | {stage.get('mode')} | — | — | — | ERROR: {stage.get('error', 'unknown')} |")
            continue
        lines.append(
            f"| {stage['name']} | {stage['mode']} | HTTP {stage['attackerHttpStatus']} / {stage['attackerCacheStatus']} "
            f"| HTTP {stage['victimHttpStatus']} / {stage['victimCacheStatus']} "
            f"| {'Same' if stage['sameKey'] else 'Different'} | {stage['verdict']} |"
        )
    lines += ["", "## Evidence", "", "All request bodies, measured cache keys, HTTP statuses, response times and correlated timeline events are in the adjacent JSON report.", ""]
    md_path.write_text("\n".join(lines), encoding="utf-8")
    return json_path, md_path


@contextmanager
def campaign_lock():
    lock_path = Path.home() / ".cache" / "cachebreak-redteam" / "campaign.lock"
    lock_path.parent.mkdir(parents=True, exist_ok=True)
    handle = lock_path.open("w")
    try:
        try:
            fcntl.flock(handle.fileno(), fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError as exc:
            raise RuntimeError("Another CacheBreak campaign is already running in this Linux user session.") from exc
        yield
    finally:
        try:
            fcntl.flock(handle.fileno(), fcntl.LOCK_UN)
        except OSError:
            pass
        handle.close()


def banner() -> None:
    title = Text()
    title.append("CACHE", style="bold white")
    title.append("BREAK", style="cb.red")
    title.append("  //  ", style="cb.orange")
    title.append("FULL RED TEAM CAMPAIGN", style="bold white")
    subtitle = Text("4 LIVE STAGES  •  REAL HTTP  •  CACHE CORRELATION  •  EVIDENCE", style="cb.muted")
    console.print(Panel(Align.center(Text.assemble(title, "\n", subtitle)), border_style="cb.red", box=box.DOUBLE, padding=(1, 2)))


def show_stage(stage: dict[str, Any], number: int) -> None:
    console.print(f"\n[cb.orange][{number}/4][/cb.orange] [bold white]{stage['name']}[/bold white] — {stage['mode']}")
    console.print(f"[cb.muted]Stage ID: {stage['code']}  |  Target: GET {stage['path']}[/cb.muted]")


def execute_stage(stage: dict[str, Any], campaign_id: str) -> dict[str, Any]:
    set_mode(stage["mode"])
    clear_cache()
    path = stage["path"]
    attacker_value = (
        f"rt-{campaign_id.lower()}.example" if stage["attack"] == "HEADER"
        else f"rt-{campaign_id.lower()}"
    )
    headers = {"X-Forwarded-Host": attacker_value} if stage["attack"] == "HEADER" else None
    attacker_path = path
    if stage["attack"] == "QUERY":
        attacker_path += "?" + urllib.parse.urlencode({"theme": attacker_value})

    baseline = len(api_data("/api/timeline"))
    attacker = send_proxy_request(attacker_path, headers)
    attacker_key, attacker_events, after_attacker_count = read_cache_decision(path, baseline)
    victim = send_proxy_request(path)
    victim_key, victim_events, _ = read_cache_decision(path, after_attacker_count)

    same_key = attacker_key == victim_key
    contains = attacker_value in victim.body
    run_id = f"{campaign_id}_{stage['code']}"
    run: dict[str, Any] = {
        "campaignId": campaign_id,
        "stageCode": stage["code"],
        "runId": run_id,
        "name": stage["name"],
        "attackType": stage["attack"],
        "mode": stage["mode"],
        "path": path,
        "inputName": stage["input"],
        "attackerValue": attacker_value,
        "attackerHttpStatus": attacker.status_code,
        "victimHttpStatus": victim.status_code,
        "attackerCacheStatus": attacker.cache_status,
        "victimCacheStatus": victim.cache_status,
        "attackerCacheKey": attacker_key,
        "victimCacheKey": victim_key,
        "attackerResponse": attacker.body,
        "victimResponse": victim.body,
        "attackerElapsedMs": round(attacker.elapsed_ms, 2),
        "victimElapsedMs": round(victim.elapsed_ms, 2),
        "sameKey": same_key,
        "victimContainsAttackerValue": contains,
        "timelineEvents": attacker_events + victim_events,
        "status": "COMPLETED",
    }
    verdict, poisoned, mitigation = classify(run)
    run["verdict"] = verdict
    run["attackSuccessful"] = poisoned
    run["mitigationConfirmed"] = mitigation
    registered = register_run(run)
    run["dashboardRegistered"] = True
    run["backendVerdict"] = registered.get("attackSuccessful")
    return run


def render_results(stages: list[dict[str, Any]]) -> None:
    table = Table(box=box.ROUNDED, expand=True)
    table.add_column("STAGE", style="cb.orange")
    table.add_column("MODE")
    table.add_column("ATTACKER")
    table.add_column("VICTIM")
    table.add_column("CACHE KEYS")
    table.add_column("VERDICT")
    for stage in stages:
        if stage.get("status") != "COMPLETED":
            table.add_row(stage.get("code", "—"), stage.get("mode", "—"), "—", "—", "—", "[cb.bad]FAILED[/cb.bad]")
            continue
        verdict = stage["verdict"]
        style = "cb.bad" if verdict == "POISONING_CONFIRMED" else "cb.good" if verdict == "MITIGATION_CONFIRMED" else "cb.orange"
        table.add_row(
            stage["stageCode"], stage["mode"],
            f"{stage['attackerCacheStatus']} / {stage['attackerHttpStatus']}",
            f"{stage['victimCacheStatus']} / {stage['victimHttpStatus']}",
            "SAME" if stage["sameKey"] else "DIFFERENT",
            f"[{style}]{verdict}[/{style}]",
        )
    console.print(table)


def main() -> int:
    banner()
    campaign_id = "CB-" + datetime.now().strftime("%Y%m%d-%H%M%S") + "-" + uuid.uuid4().hex[:4].upper()
    campaign: dict[str, Any] = {
        "campaignId": campaign_id,
        "status": "PREFLIGHT",
        "startedAt": datetime.now(timezone.utc).isoformat(),
        "finishedAt": None,
        "dashboard": DASHBOARD,
        "proxy": PROXY,
        "stages": [],
        "errors": [],
        "originalMode": None,
        "restoredMode": None,
        "postCampaignCheck": None,
    }
    report_json: Path | None = None
    report_md: Path | None = None
    original_mode: str | None = None
    execution_started = False

    try:
        with campaign_lock():
            console.print("[cb.muted]Preflight: checking Java Dashboard, Origin, Proxy and external-run API...[/cb.muted]")
            health = api_data("/api/health")
            if any(health.get(key) != "UP" for key in ("dashboard", "origin", "proxy")):
                raise RuntimeError(f"Not all CacheBreak services are UP: {health}")
            mode_data = api_data("/api/mode")
            original_mode = str(mode_data.get("mode", ""))
            if original_mode not in {"VULNERABLE", "SECURE"}:
                raise RuntimeError(f"Backend returned an unknown security mode: {mode_data}")
            # Verify that this running backend contains the existing external-run registry.
            api_data("/api/attack/runs")
            campaign["originalMode"] = original_mode
            campaign["healthPreflight"] = health
            campaign["status"] = "RUNNING"
            console.print(Panel(
                f"[white]Campaign ID[/white] [cb.orange]{campaign_id}[/cb.orange]\n"
                f"[white]Original mode[/white] {original_mode}\n"
                f"[white]Dashboard[/white] {DASHBOARD}\n[white]Proxy[/white] {PROXY}\n"
                "[white]Stages[/white] 4 live scenarios: Header + Query, Vulnerable + Secure",
                title="[cb.red]ENGAGEMENT[/cb.red]", border_style="bright_red"
            ))
            if not Confirm.ask("Execute the complete four-stage campaign against the local CacheBreak lab?", default=True):
                campaign["status"] = "CANCELLED"
                return 0
            execution_started = True

            for index, stage in enumerate(STAGES, start=1):
                show_stage(stage, index)
                try:
                    measured = execute_stage(stage, campaign_id)
                    campaign["stages"].append(measured)
                    outcome_color = "cb.bad" if measured["verdict"] == "POISONING_CONFIRMED" else "cb.good" if measured["verdict"] == "MITIGATION_CONFIRMED" else "cb.orange"
                    console.print(
                        f"  Attacker: HTTP {measured['attackerHttpStatus']} / {measured['attackerCacheStatus']}  "
                        f"Victim: HTTP {measured['victimHttpStatus']} / {measured['victimCacheStatus']}"
                    )
                    console.print(f"  Cache keys: {'SAME' if measured['sameKey'] else 'DIFFERENT'}")
                    console.print(f"  Verdict: [{outcome_color}]{measured['verdict']}[/{outcome_color}]")
                    report_json, report_md = save_campaign(campaign)
                except Exception as exc:
                    campaign["stages"].append({
                        "stageCode": stage["code"], "name": stage["name"], "mode": stage["mode"],
                        "status": "FAILED", "error": str(exc),
                    })
                    campaign["errors"].append(f"{stage['code']}: {exc}")
                    report_json, report_md = save_campaign(campaign)
                    raise

            campaign["status"] = "COMPLETED"

    except KeyboardInterrupt:
        campaign["status"] = "INTERRUPTED"
        campaign["errors"].append("Operator interrupted the campaign.")
        console.print("\n[cb.orange]Campaign interrupted by operator.[/cb.orange]")
    except Exception as exc:
        if campaign["status"] not in {"CANCELLED", "INTERRUPTED"}:
            campaign["status"] = "FAILED"
        campaign["errors"].append(str(exc))
        console.print(Panel(f"[cb.bad]Campaign stopped safely.[/cb.bad]\n\n{exc}", title="[cb.red]EXECUTION ERROR[/cb.red]", border_style="bright_red"))
    finally:
        if original_mode and execution_started:
            try:
                current = api_data("/api/mode").get("mode")
                if current != original_mode:
                    set_mode(original_mode)
                campaign["restoredMode"] = api_data("/api/mode").get("mode")
                if campaign["restoredMode"] != original_mode:
                    raise RuntimeError("Backend did not confirm restoration of the original security mode.")
                # A benign request leaves a real, clean cache entry visible after a mode change clears the cache.
                warm = send_proxy_request("/reflect")
                campaign["postCampaignCheck"] = {
                    "status": warm.status_code,
                    "cacheStatus": warm.cache_status,
                    "elapsedMs": round(warm.elapsed_ms, 2),
                    "description": "Benign /reflect request after restoring the original mode.",
                }
            except Exception as exc:
                campaign["errors"].append(f"Mode restoration / final health check: {exc}")
                if campaign["status"] == "COMPLETED":
                    campaign["status"] = "COMPLETED_WITH_CLEANUP_WARNING"
        if campaign["status"] not in {"CANCELLED", "PREFLIGHT"}:
            campaign["finishedAt"] = datetime.now(timezone.utc).isoformat()
            try:
                report_json, report_md = save_campaign(campaign)
            except Exception as exc:
                console.print(f"[cb.bad]Could not save final evidence report: {exc}[/cb.bad]")

    if campaign["stages"]:
        console.print("\n[cb.red]FULL CAMPAIGN RESULTS[/cb.red]")
        render_results(campaign["stages"])
    console.print(Panel(
        f"[white]Campaign[/white] [cb.orange]{campaign_id}[/cb.orange]\n"
        f"[white]Status[/white] {campaign['status']}\n"
        f"[white]Restored mode[/white] {campaign.get('restoredMode') or 'not confirmed'}\n"
        f"[white]Dashboard[/white] {DASHBOARD}/#campaign\n"
        f"[white]JSON evidence[/white] {report_json or 'not created'}\n"
        f"[white]Report[/white] {report_md or 'not created'}",
        title="[cb.red]CAMPAIGN CLOSURE[/cb.red]", border_style="green" if campaign["status"] == "COMPLETED" else "dark_orange"
    ))
    return 0 if campaign["status"] in {"COMPLETED", "CANCELLED"} else 1


if __name__ == "__main__":
    raise SystemExit(main())
