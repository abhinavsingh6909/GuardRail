#!/usr/bin/env python3
"""Real authenticated local HTTP scenarios. Owns and stops only its child Java processes."""
import argparse
from collections import Counter
from contextlib import contextmanager
from decimal import Decimal
import json
import os
from pathlib import Path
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
PRICE = Decimal("0.000018")


def call(path, method="GET", headers=None, body=None):
    headers = dict(headers or {})
    data = None
    if body is not None:
        headers["Content-Type"] = "application/json"
        data = json.dumps(body).encode()
    req = Request(f"http://127.0.0.1:{PORT}{path}", data=data, headers=headers, method=method)
    start = time.perf_counter()
    try:
        with urlopen(req, timeout=15) as res:
            status, payload = res.status, json.loads(res.read(), parse_float=Decimal)
    except HTTPError as res:
        status, payload = res.code, json.loads(res.read(), parse_float=Decimal)
    return status, payload, (time.perf_counter() - start) * 1000


def check(condition, message):
    if not condition:
        raise RuntimeError(message)


def onboard(label):
    status, body, _ = call("/api/v1/admin/organizations", "POST",
                           {"X-Admin-Key": ADMIN},
                           {"name": f"Day12{label}-{uuid.uuid4().hex[:8]}", "monthlyBudgetUsd": 100})
    check(status == 201, f"Onboarding failed, HTTP {status}; check admin key")
    return body["organizationId"], {"X-API-Key": body["apiKey"]}


def chat(headers):
    return call("/api/v1/chat", "POST", headers, {"prompt": "Hello"})


def usage(headers, expected_count):
    status, body, _ = call("/api/v1/usage", headers=headers)
    check(status == 200, f"Usage endpoint failed: HTTP {status}")
    check(body["successfulRequests"] == expected_count, "Unexpected settled provider count")
    check(Decimal(body["costUsd"]) == PRICE * expected_count, "Unexpected settled cost")
    check(Decimal(body["reservedUsd"]) == 0, "Pending budget reservations remain")
    return body


def assert_fallback(status, body, attempts, reason):
    check(status == 200, f"Expected HTTP 200, got {status}: {body.get('code')}")
    check(body["provider"] == "simulated-fallback", "Wrong winning provider")
    check(body["providerAttempts"] == attempts, "Wrong attempt count")
    check(body["primaryOutcome"] == reason, "Wrong primary outcome")
    check(body["cacheStatus"] == "BYPASS", "Routed request should bypass cache")
    check(Decimal(body["usage"]["costUsd"]) == PRICE, "Wrong provider charge")


@contextmanager
def instance(jar, log_dir, label, **overrides):
    with socket.socket() as sock:
        sock.settimeout(0.2)
        check(sock.connect_ex(("127.0.0.1", PORT)) != 0,
              f"Port {PORT} is occupied; stop your previous application first.")
    props = {
        "server.port": PORT,
        "guardrail.provider.mode": "UNAVAILABLE",
        "guardrail.provider.delay-ms": 0,
        "guardrail.resilience.enabled": "true",
        "guardrail.resilience.fallback-mode": "SUCCESS",
        "guardrail.resilience.fallback-delay-ms": 0,
        "guardrail.resilience.attempt-timeout-ms": 1000,
        "guardrail.resilience.failure-threshold": 2,
        "guardrail.resilience.cooldown-ms": 60000,
        "guardrail.resilience.workers": 4,
        "guardrail.ratelimit.requests-per-minute": 120,
        "guardrail.ratelimit.tokens-per-minute": 120000,
        "guardrail.ratelimit.auth-requests-per-minute": 600,
        "guardrail.pricing.input-usd-per-million": 1,
        "guardrail.pricing.output-usd-per-million": 2,
        "guardrail.cache.enabled": "true",
    }
    props.update(overrides)
    command = ["java", "-Xmx384m", "-jar", str(jar)] + [
        f"--{key}={value}" for key, value in props.items()]
    log = log_dir / f"{label}.log"
    with log.open("wb") as output:
        process = subprocess.Popen(command, stdout=output, stderr=subprocess.STDOUT)
        try:
            deadline = time.monotonic() + 45
            while time.monotonic() < deadline:
                check(process.poll() is None, f"Application exited; inspect {log}")
                try:
                    if call("/api/v1/status")[0] == 200:
                        break
                except (OSError, URLError):
                    pass
                time.sleep(0.3)
            else:
                raise RuntimeError(f"Application not ready; inspect {log}")
            yield
        finally:
            if process.poll() is None:
                process.terminate()
                try:
                    process.wait(timeout=15)
                except subprocess.TimeoutExpired:
                    process.kill()
                    process.wait(timeout=5)


def run(jar, logs):
    print("GUARDRAIL | PROVIDER RESILIENCE", flush=True)
    print("=" * 67, flush=True)
    print("Local simulated providers | no real API charges", flush=True)
    with instance(jar, logs, "failover", **{"guardrail.provider.delay-ms": 250}):
        org, headers = onboard("Failover")
        reasons, times = Counter(), []
        for i in range(5):
            status, body, ms = chat(headers)
            reason = "UNAVAILABLE" if i < 2 else "CIRCUIT_OPEN"
            assert_fallback(status, body, 2 if i < 2 else 1, reason)
            reasons[body["primaryOutcome"]] += 1
            times.append(ms)
        usage(headers, 5)
        print("\n[1] PRIMARY OUTAGE -> FALLBACK", flush=True)
        print(f"HTTP 200: 5/5 | Primary rejected: {reasons['UNAVAILABLE']} | Circuit skips: {reasons['CIRCUIT_OPEN']}")
        print(f"Median latency: attempted {statistics.median(times[:2]):.2f} ms | skipped {statistics.median(times[2:]):.2f} ms")
        print(f"Settled: 5 | Simulated cost: $0.000090 | Pending: 0")
        print(f"Organization: {org}", flush=True)

    with instance(jar, logs, "timeout", **{
        "guardrail.provider.mode": "SUCCESS", "guardrail.provider.delay-ms": 3000,
        "guardrail.resilience.attempt-timeout-ms": 250,
        "guardrail.resilience.failure-threshold": 1,
    }):
        org, headers = onboard("Timeout")
        status, body, ms = chat(headers)
        check(status == 504 and body.get("code") == "PROVIDER_TIMEOUT", "Expected timeout without retry")
        usage(headers, 0)
        status2, body2, _ = chat(headers)
        assert_fallback(status2, body2, 1, "CIRCUIT_OPEN")
        usage(headers, 1)
        print("\n[2] TIMEOUT -> NO AUTOMATIC RETRY", flush=True)
        print(f"First request: HTTP 504 ({ms:.2f} ms) | Settled: 0")
        print("Next request: HTTP 200 via fallback | Settled: 1 | Pending: 0")
        print(f"Organization: {org}", flush=True)

    with instance(jar, logs, "total-failure", **{
        "guardrail.resilience.fallback-mode": "UNAVAILABLE",
        "guardrail.resilience.failure-threshold": 1,
    }):
        org, headers = onboard("TotalFailure")
        for expected in ("PROVIDER_UNAVAILABLE", "PROVIDER_CIRCUIT_OPEN"):
            status, body, _ = chat(headers)
            check(status == 503 and body.get("code") == expected, f"Expected HTTP 503 {expected}")
            usage(headers, 0)
        print("\n[3] BOTH PROVIDERS UNAVAILABLE", flush=True)
        print("HTTP 503: 2/2 | Settled: 0 | Simulated cost: $0 | Pending: 0")
        print(f"Organization: {org}", flush=True)

    print("\n" + "=" * 67)
    print("PROVIDER RESILIENCE EXPERIMENT PASSED")
    print("Correctness experiment; latency is local simulated workload only.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, default=Path("target/guardrail-0.0.1-SNAPSHOT.jar"))
    args = parser.parse_args()
    check(bool(ADMIN), "Export GUARDRAIL_ADMIN_KEY before running")
    jar = args.jar.resolve()
    check(jar.is_file(), "Build with mvn clean verify first")
    logs = Path(tempfile.mkdtemp(prefix="guardrail-day12-"))
    try:
        run(jar, logs)
    except Exception:
        print(f"Experiment failed. Application logs: {logs}", flush=True)
        raise
