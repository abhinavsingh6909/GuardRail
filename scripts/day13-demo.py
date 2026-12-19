#!/usr/bin/env python3
"""Authenticated local load experiment; starts and stops only its own Java children."""
import argparse
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from contextlib import contextmanager
from datetime import datetime, timezone
from decimal import Decimal
import hashlib
import json
import math
import os
from pathlib import Path
import platform
import socket
import statistics
import subprocess
import tempfile
import time
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen
import uuid

ADMIN = os.environ.get("GUARDRAIL_ADMIN_KEY", "")
PORT = 8080
REQUESTS = 120
WARMUP = 16
CONCURRENCY = 48
DELAY_MS = 100
PLATFORM_THREADS = 16
PRICE = Decimal("0.000018")
METRICS_URL = "/api/v1/admin/metrics"


def check(condition, message):
    if not condition:
        raise RuntimeError(message)


def call(path, method="GET", headers=None, body=None):
    headers = dict(headers or {})
    data = None
    if body is not None:
        data = json.dumps(body).encode()
        headers["Content-Type"] = "application/json"
    req = Request(f"http://127.0.0.1:{PORT}{path}", data=data, headers=headers, method=method)
    start = time.perf_counter()
    try:
        with urlopen(req, timeout=30) as res:
            status, payload, rid = res.status, json.loads(res.read(), parse_float=Decimal), res.headers.get("X-Request-Id")
    except HTTPError as res:
        with res:
            status, payload, rid = res.code, json.loads(res.read(), parse_float=Decimal), res.headers.get("X-Request-Id")
    elapsed = (time.perf_counter() - start) * 1000
    return status, payload, elapsed, rid


def onboard(label, budget=100):
    status, body, _, _ = call("/api/v1/admin/organizations", "POST",
                              {"X-Admin-Key": ADMIN},
                              {"name": f"Day13{label}-{uuid.uuid4().hex[:8]}", "monthlyBudgetUsd": budget})
    check(status == 201, f"Onboarding failed, HTTP {status}; check credentials")
    return body["organizationId"], {"X-API-Key": body["apiKey"]}


def chat(headers, prompt="Hello"):
    return call("/api/v1/chat", "POST", headers, {"prompt": prompt})


def usage(headers, count, cost):
    status, body, _, _ = call("/api/v1/usage", headers=headers)
    check(status == 200, f"Usage endpoint HTTP {status}")
    check(body["successfulRequests"] == count, "Ledger request count mismatch")
    check(Decimal(body["costUsd"]) == cost, "Ledger cost mismatch")
    check(Decimal(body["reservedUsd"]) == 0, "Pending budget reservations remain")
    return body


def metrics():
    status, body, _, _ = call(METRICS_URL, headers={"X-Admin-Key": ADMIN})
    check(status == 200, f"Administrator metrics endpoint HTTP {status}")
    return body


def wait_metrics(expected):
    # A client can receive the response before the servlet finally block completes.
    deadline = time.monotonic() + 10
    while time.monotonic() < deadline:
        snapshot = metrics()
        if snapshot["completed"] >= expected and snapshot["inFlight"] == 0:
            check(snapshot["completed"] == expected, "Unexpected external chat traffic")
            check(snapshot["started"] == expected, "Started/completed counts disagree")
            return snapshot
        time.sleep(0.05)
    raise RuntimeError("Metrics did not settle")


@contextmanager
def instance(jar, logs, label, virtual):
    with socket.socket() as sock:
        sock.settimeout(0.2)
        check(sock.connect_ex(("127.0.0.1", PORT)) != 0,
              f"Port {PORT} is occupied. Stop the old app first.")
    properties = {
        "server.port": PORT,
        "server.address": "127.0.0.1",
        "spring.threads.virtual.enabled": str(virtual).lower(),
        "spring.main.keep-alive": "true",
        "server.tomcat.threads.max": PLATFORM_THREADS,
        "server.tomcat.threads.min-spare": 8,
        "spring.datasource.hikari.maximum-pool-size": 10,
        "guardrail.provider.mode": "SUCCESS",
        "guardrail.provider.delay-ms": DELAY_MS,
        "guardrail.resilience.enabled": "false",
        "guardrail.cache.enabled": "false",
        "guardrail.ratelimit.requests-per-minute": 10000,
        "guardrail.ratelimit.tokens-per-minute": 120000,
        "guardrail.ratelimit.auth-requests-per-minute": 100000,
        "guardrail.pricing.input-usd-per-million": 1,
        "guardrail.pricing.output-usd-per-million": 2,
        "logging.level.io.github.abhinavsingh6909.guardrail.filter.ChatMetricsFilter": "DEBUG",
    }
    command = ["java", "-Xmx384m", "-jar", str(jar)] + [
        f"--{key}={value}" for key, value in properties.items()
    ]
    log = logs / f"{label}.log"
    with log.open("wb") as output:
        child = subprocess.Popen(command, stdout=output, stderr=subprocess.STDOUT)
        try:
            deadline = time.monotonic() + 60
            while time.monotonic() < deadline:
                check(child.poll() is None, f"Application exited; inspect {log}")
                try:
                    if call("/api/v1/status")[0] == 200:
                        break
                except (OSError, URLError):
                    pass
                time.sleep(0.3)
            else:
                raise RuntimeError(f"Application startup timed out; inspect {log}")
            yield log
        finally:
            if child.poll() is None:
                child.terminate()
                try:
                    child.wait(timeout=15)
                except subprocess.TimeoutExpired:
                    child.kill()
                    child.wait(timeout=5)


def successful(result):
    status, body, elapsed, rid = result
    check(status == 200, f"Chat failed: HTTP {status}, {body.get('code', 'unknown')}")
    check(body["provider"] == "simulated" and body["providerAttempts"] == 1, "Unexpected provider route")
    check(body["cacheStatus"] == "BYPASS", "Unexpected cache activation")
    check(Decimal(body["usage"]["costUsd"]) == PRICE, "Incorrect simulated per-request cost")
    check(rid is not None and str(uuid.UUID(rid)) == rid, "Missing or invalid request ID")
    return elapsed


def p95(values):
    ordered = sorted(values)
    return ordered[math.ceil(len(ordered) * 0.95) - 1]


def delta_map(before, after, field):
    return {key: after[field][key] - before[field][key] for key in before[field]}


def experiment(jar, logs, label, virtual):
    print(f"Running {label.lower()} thread experiment...", flush=True)
    with instance(jar, logs, label, virtual) as log:
        organization, headers = onboard(label)
        initial = metrics()
        check(initial["completed"] == 0, "Fresh process metrics should start at zero")
        for _ in range(WARMUP):
            successful(chat(headers))
        before = wait_metrics(WARMUP)

        with ThreadPoolExecutor(max_workers=CONCURRENCY) as pool:
            start = time.perf_counter()
            results = list(pool.map(lambda _: chat(headers), range(REQUESTS)))
            seconds = time.perf_counter() - start

        http = Counter(r[0] for r in results)
        check(http == Counter({200: REQUESTS}), f"Unexpected HTTP response distribution: {dict(http)}")
        latencies = [successful(r) for r in results]
        ids = [r[3] for r in results]
        check(len(set(ids)) == REQUESTS, "Duplicate server-generated request IDs")
        after = wait_metrics(WARMUP + REQUESTS)

        statuses = delta_map(before, after, "statusCounts")
        cache = delta_map(before, after, "successfulCacheCounts")
        routes = delta_map(before, after, "successfulRouteCounts")
        buckets = delta_map(before, after, "latencyBuckets")
        check(statuses["HTTP_200"] == REQUESTS and sum(statuses.values()) == REQUESTS, "HTTP metric mismatch")
        check(cache["BYPASS"] == REQUESTS and sum(cache.values()) == REQUESTS, "Cache metric mismatch")
        check(routes["PRIMARY"] == REQUESTS and sum(routes.values()) == REQUESTS, "Route metric mismatch")
        check(sum(buckets.values()) == REQUESTS, "Latency histogram mismatch")
        check(after["successfulProviderAttempts"] - before["successfulProviderAttempts"] == REQUESTS,
              "Provider-attempt metric mismatch")
        virtual_count = after["virtualThreadRequests"] - before["virtualThreadRequests"]
        platform_count = after["platformThreadRequests"] - before["platformThreadRequests"]
        check((virtual_count, platform_count) == ((REQUESTS, 0) if virtual else (0, REQUESTS)),
              "Actual request-thread type does not match the requested mode")
        count = WARMUP + REQUESTS
        usage(headers, count, PRICE * count)

        # Separate verification probes are excluded from the benchmark.
        marker = "PRIVATE_DAY13_" + uuid.uuid4().hex
        probe_org, probe_headers = onboard(label + "Probe", budget=0)
        denied, body, _, probe_id = chat(probe_headers, marker)
        check(denied == 429 and body["code"] == "BUDGET_EXCEEDED", "Expected budget rejection")
        usage(probe_headers, 0, Decimal(0))
        check(call(METRICS_URL, headers=headers)[0] == 403, "Tenant must not read global metrics")
        check(call(METRICS_URL)[0] == 401, "Anonymous metrics access must be denied")
        check(chat({}, marker)[0] == 401, "Anonymous chat should be denied")
        final = wait_metrics(count + 2)
        check(final["rejectionCounts"]["BUDGET_EXCEEDED"] - after["rejectionCounts"]["BUDGET_EXCEEDED"] == 1,
              "Budget rejection metric mismatch")
        check(final["statusCounts"]["HTTP_401"] - after["statusCounts"]["HTTP_401"] == 1,
              "Authentication rejection metric mismatch")
        serialized = json.dumps(final)
        secrets = (ADMIN, headers["X-API-Key"], probe_headers["X-API-Key"], marker, organization, probe_org)
        check(not any(secret in serialized for secret in secrets), "Sensitive data in metrics")

        result = {
            "mode": label,
            "organizationId": organization,
            "probeOrganizationId": probe_org,
            "successfulHttpRequests": REQUESTS,
            "httpStatuses": dict(http),
            "durationSeconds": round(seconds, 4),
            "throughputRps": round(REQUESTS / seconds, 2),
            "medianHttpMs": round(statistics.median(latencies), 2),
            "p95HttpMs": round(p95(latencies), 2),
            "maxHttpMs": round(max(latencies), 2),
            "meanServerMs": round((after["totalLatencyNanos"] - before["totalLatencyNanos"]) / REQUESTS / 1e6, 2),
            "peakInFlightSinceStartup": after["peakInFlight"],
            "virtualRequests": virtual_count,
            "platformRequests": platform_count,
            "settledIncludingWarmup": count,
            "simulatedCostUsdIncludingWarmup": str(PRICE * count),
            "pendingReservationsUsd": "0",
            "latencyHistogram": buckets,
            "statusMetricDelta": statuses,
            "rawHttpLatenciesMs": [round(ms, 3) for ms in latencies],
        }

    # Inspect only owned subprocess logs, after shutdown flushed them.
    log_text = log.read_text(errors="replace")
    check("Chat completed: requestId=" + ids[-1] in log_text, "Request ID missing from completion log")
    check("Chat completed: requestId=" + probe_id in log_text, "Rejected request ID missing from log")
    check(not any(secret in log_text for secret in secrets[:4]), "Sensitive input or credential in application log")
    return result


def environment(jar):
    def mac_value(name):
        if platform.system() != "Darwin":
            return None
        result = subprocess.run(["sysctl", "-n", name], capture_output=True, text=True)
        return result.stdout.strip() if result.returncode == 0 else None

    return {
        "timestampUtc": datetime.now(timezone.utc).isoformat(),
        "machine": platform.machine(),
        "os": platform.platform(),
        "cpuLogicalCount": os.cpu_count(),
        "macCpuModel": mac_value("machdep.cpu.brand_string"),
        "macMemoryBytes": mac_value("hw.memsize"),
        "javaVersion": subprocess.run(["java", "-version"], stdout=subprocess.PIPE,
                                      stderr=subprocess.STDOUT, text=True, check=True).stdout.strip(),
        "jarSha256": hashlib.sha256(jar.read_bytes()).hexdigest(),
        "clientConcurrency": CONCURRENCY,
        "measuredRequestsPerMode": REQUESTS,
        "warmupRequestsPerMode": WARMUP,
        "simulatedProviderDelayMs": DELAY_MS,
        "platformTomcatMaxThreads": PLATFORM_THREADS,
        "hikariMaxConnections": 10,
        "cacheEnabled": False,
        "resilienceEnabled": False,
        "modeOrder": ["Platform", "Virtual"],
        "notes": "One run per mode; local HTTP client and simulated provider; no paid API calls.",
    }


def run(jar, logs, report):
    settings = environment(jar)
    a = experiment(jar, logs, "Platform", False)
    b = experiment(jar, logs, "Virtual", True)
    output = {"configuration": settings, "results": [a, b], "checksPassed": True}
    report.parent.mkdir(parents=True, exist_ok=True)
    report.write_text(json.dumps(output, indent=2) + "\n")
    print("\nGUARDRAIL | CONCURRENCY & OBSERVABILITY")
    print("=" * 72)
    print(f"Local simulated provider: {DELAY_MS} ms delay | Cache and failover OFF")
    print(f"{REQUESTS} measured requests/mode | {CONCURRENCY} concurrent clients | {WARMUP} warm-up")
    print(f"Platform pool: {PLATFORM_THREADS} threads | Hikari pool: 10 | No paid API calls")
    print()
    print(f"{'Metric':<36}{'Platform':>16}{'Virtual':>16}")
    rows = [
        ("Successful HTTP requests", "successfulHttpRequests"),
        ("Throughput (req/s)", "throughputRps"),
        ("Median HTTP latency (ms)", "medianHttpMs"),
        ("P95 HTTP latency (ms)", "p95HttpMs"),
        ("Mean server latency (ms)", "meanServerMs"),
        ("Peak in-flight (since startup)", "peakInFlightSinceStartup"),
        ("Actual virtual-thread requests", "virtualRequests"),
        ("Settled calls (incl. warm-up)", "settledIncludingWarmup"),
        ("Simulated cost USD", "simulatedCostUsdIncludingWarmup"),
        ("Pending reservation USD", "pendingReservationsUsd"),
    ]
    for title, key in rows:
        print(f"{title:<36}{str(a[key]):>16}{str(b[key]):>16}")
    print()
    print("Metrics / ledger agreement: PASS | Administrator-only access: PASS")
    print("Request ID correlation: PASS | Sensitive-log check: PASS")
    print("=" * 72)
    print("OBSERVABILITY & PERFORMANCE EXPERIMENT PASSED")
    print("One local run per mode; not a production or universal speed claim.")
    print(f"Report: {report}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, default=Path("target/guardrail-0.0.1-SNAPSHOT.jar"))
    parser.add_argument("--report", type=Path, default=Path("target/day13-performance.json"))
    args = parser.parse_args()
    check(bool(ADMIN), "Export GUARDRAIL_ADMIN_KEY first")
    jar = args.jar.resolve()
    check(jar.is_file(), "Run mvn clean verify first")
    logs = Path(tempfile.mkdtemp(prefix="guardrail-day13-"))
    try:
        run(jar, logs, args.report)
    except Exception:
        print(f"Experiment failed. Application logs: {logs}", flush=True)
        raise
