#!/usr/bin/env python3
"""Verify a running GuardRail application (Docker profile or local JAR)."""
from decimal import Decimal
import http.client
import json
import os
import time
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen
import uuid

BASE = "http://127.0.0.1:8080"
ADMIN = os.environ.get("GUARDRAIL_ADMIN_KEY", "")
LIMIT = 32 * 1024


def check(ok, message):
    if not ok:
        raise RuntimeError(message)


def call(path, method="GET", headers=None, body=None):
    headers = dict(headers or {})
    data = None
    if body is not None:
        headers["Content-Type"] = "application/json"
        data = body if isinstance(body, bytes) else json.dumps(body).encode()
    req = Request(BASE + path, data=data, headers=headers, method=method)
    try:
        with urlopen(req, timeout=15) as response:
            return response.status, json.loads(response.read(), parse_float=Decimal), response.headers
    except HTTPError as response:
        with response:
            data = response.read()
            return response.code, json.loads(data, parse_float=Decimal) if data else {}, response.headers
    except json.JSONDecodeError as exc:
        raise RuntimeError("Expected JSON response") from exc


def assert_code(result, status, code=None):
    actual, body, headers = result
    check(actual == status, f"Expected HTTP {status}, got {actual}")
    if code:
        check(body.get("code") == code, f"Expected error code {code}, got {body.get('code')}")
        check(body.get("requestId") == headers.get("X-Request-Id"), "Error request ID mismatch")
    return body


def ready():
    deadline = time.monotonic() + 90
    while time.monotonic() < deadline:
        try:
            if call("/api/v1/status")[0] == 200:
                return
        except (OSError, URLError, RuntimeError, json.JSONDecodeError):
            pass
        time.sleep(1)
    raise RuntimeError("GuardRail did not respond on port 8080; check application logs")


def chunked_chat(headers, body):
    # http.client sends actual Transfer-Encoding: chunked without Content-Length.
    conn = http.client.HTTPConnection("127.0.0.1", 8080, timeout=15)
    try:
        chunks = [body[i:i + 4096] for i in range(0, len(body), 4096)]
        conn.request("POST", "/api/v1/chat", body=iter(chunks), headers={
            **headers, "Content-Type": "application/json"
        }, encode_chunked=True)
        res = conn.getresponse()
        return res.status, json.loads(res.read(), parse_float=Decimal), res.headers
    finally:
        conn.close()


def main():
    check(bool(ADMIN), "Export GUARDRAIL_ADMIN_KEY without printing it")
    ready()
    admin = {"X-Admin-Key": ADMIN}
    name = "Day14Release-" + uuid.uuid4().hex[:8]
    organization = assert_code(call("/api/v1/admin/organizations", "POST", admin,
                                    {"name": name, "monthlyBudgetUsd": 100}), 201)
    org = organization["organizationId"]
    first_key_id = organization["apiKeyId"]
    tenant = {"X-API-Key": organization["apiKey"]}
    recovery = f"/api/v1/admin/organizations/{org}/recovery-key"
    marker = "PRIVATE_DAY14_" + uuid.uuid4().hex
    oversized = json.dumps({"prompt": marker + "x" * LIMIT}).encode()

    assert_code(call("/api/v1/chat", "POST", tenant, oversized), 413, "REQUEST_BODY_TOO_LARGE")
    assert_code(chunked_chat(tenant, oversized), 413, "REQUEST_BODY_TOO_LARGE")
    assert_code(call("/api/v1/chat", "POST", {**tenant, "Content-Encoding": "gzip"},
                     {"prompt": marker}), 415, "UNSUPPORTED_CONTENT_ENCODING")
    assert_code(call("/api/v1/chat", "POST", {}, oversized), 401, "UNAUTHORIZED")
    first = assert_code(call("/api/v1/chat", "POST", tenant, {"prompt": "Hello"}), 200)
    check(Decimal(first["usage"]["costUsd"]) == Decimal("0.000018"), "Unexpected first simulated cost")

    assert_code(call(recovery, "POST", tenant), 403, "FORBIDDEN")
    assert_code(call(recovery, "POST", admin), 409, "ACTIVE_KEYS_EXIST")
    # DELETE has a normal 204 response without JSON. Handle explicitly.
    req = Request(BASE + f"/api/v1/keys/{first_key_id}", headers=tenant, method="DELETE")
    with urlopen(req, timeout=15) as res:
        check(res.status == 204, "Expected successful last-key revocation")
    assert_code(call("/api/v1/organization", headers=tenant), 401, "UNAUTHORIZED")
    assert_code(call(recovery, "POST", {}), 401, "UNAUTHORIZED")

    recovered = assert_code(call(recovery, "POST", admin), 201)
    check(recovered["organizationId"] == org, "Recovery changed organization")
    check(recovered["apiKey"] != organization["apiKey"], "Recovery reused revoked key")
    new_tenant = {"X-API-Key": recovered["apiKey"]}
    assert_code(call("/api/v1/organization", headers=new_tenant), 200)
    assert_code(call("/api/v1/organization", headers=tenant), 401, "UNAUTHORIZED")
    second = assert_code(call("/api/v1/chat", "POST", new_tenant, {"prompt": "Hello"}), 200)
    check(Decimal(second["usage"]["costUsd"]) == Decimal("0.000018"), "Unexpected second simulated cost")
    usage = assert_code(call("/api/v1/usage", headers=new_tenant), 200)
    check(usage["successfulRequests"] == 2, "Expected precisely two settled calls")
    check(Decimal(usage["costUsd"]) == Decimal("0.000036"), "Settled cost mismatch")
    check(Decimal(usage["reservedUsd"]) == 0, "Outstanding reservation")
    assert_code(call("/api/v1/admin/metrics", headers=new_tenant), 403, "FORBIDDEN")
    snapshot = assert_code(call("/api/v1/admin/metrics", headers=admin), 200)
    # Snapshots are aggregate and completion can be just after delivery; previous
    # rejections have completed before recovery calls. Counts may also include
    # other tenants, so look for lower bounds rather than global equality.
    check(snapshot["statusCounts"]["HTTP_413"] >= 2, "Body-limit status metric missing")
    check(snapshot["rejectionCounts"]["REQUEST_BODY_TOO_LARGE"] >= 2, "Body-limit reason metric missing")
    serialized = json.dumps(snapshot)
    check(not any(secret in serialized for secret in (marker, ADMIN, tenant["X-API-Key"], new_tenant["X-API-Key"], org)),
          "Sensitive value found in metrics")

    print("GUARDRAIL | RELEASE SMOKE TEST")
    print("=" * 66)
    print("HTTP body limit (declared + chunked):     PASS | 413")
    print("Unsupported content encoding:           PASS | 415")
    print("Authentication before body read:        PASS | 401")
    print("Administrator-only recovery:            PASS | 403")
    print("Recovery blocked with active key:       PASS | 409")
    print("Last-key revocation and recovery:       PASS | 204 / 201")
    print("Revoked credential remains rejected:    PASS | 401")
    print("Administrator-only metrics:            PASS")
    print("Safe aggregate metrics:                 PASS")
    print("Successful settled calls:               2")
    print("Simulated provider cost USD:            0.000036")
    print("Outstanding reservation USD:           0")
    print("=" * 66)
    print("RELEASE SMOKE TEST PASSED | NO PAID API CALLS")


if __name__ == "__main__":
    main()
