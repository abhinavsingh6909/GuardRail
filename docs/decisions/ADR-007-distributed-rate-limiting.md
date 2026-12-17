# ADR-007: Redis Distributed Rate Limiting

## Status

Accepted

## Date

2026-12-18

## Context

Budget reservations prevent financial overspending but do not independently protect request throughput, token throughput or authentication database capacity. Multiple application instances must share quota decisions.

## Decision

Use Redis 7 through Spring Data Redis and Lettuce. Execute a single Lua script per quota admission, checking request and token counters atomically before updating either. Store one `request_count:token_count` value per organization and preserve a 60-second TTL from first admission. Use separate source-peer credential-bearing quotas before authentication. Ignore client-provided forwarding headers. Apply organization admission before financial reservation and provider invocation; count estimated input plus maximum output tokens and do not refund quota on later failure.

Defaults: 120 RPM, 120000 TPM, 600 credential-bearing RPM per socket peer. Limits are configurable at startup and must be consistent across cooperating instances. Temporary rejections return 429 and Retry-After; requests exceeding an empty token window receive TOKEN_LIMIT_EXCEEDED. Redis failures return 503 RATE_LIMIT_UNAVAILABLE; uncertain writes are not automatically retried. Public status remains liveness-only.

Configure local Redis with noeviction, 128 MB maximum memory, and no persistence. PostgreSQL remains authoritative for financial records.

## Alternatives considered

- In-process counters: rejected because independent instances would not share admission decisions.
- Separate Redis operations for requests and tokens: rejected because partial updates could occur under concurrency.
- Sliding windows or token buckets: deferred for the initial implementation; fixed-duration windows are simpler but permit boundary bursts.
- Fail open when Redis is unavailable: rejected because quota protection would be bypassed.

## Consequences

- Shared admission across instances and API keys, with independent tenant counters.
- A Redis round trip for credential-bearing and admitted chat requests; temporary Redis outages affect authenticated traffic.
- Counters are volatile and reset after restart; no durable quotas or high availability.
- Socket-peer throttling can group clients behind a proxy; distributed abuse needs further controls.
- Uniform quotas, estimated token bounds and no refund policy are deliberate initial constraints.

## Verification

81 automated tests passed, including 11 new rate-limit tests. Two local instances shared Redis/PostgreSQL; 20 concurrent HTTP requests resulted in five accepted and fifteen rejected. A separate TPM test admitted exactly 50 estimated tokens across two requests. The persisted costs were USD 0.000075 and USD 0.000081, with no pending reservations for either organization. A Redis outage returned 503 on a credential-bearing request; both instances subsequently reconnected without restarting and returned 401 for invalid credentials. Recovery was not instantaneous. No real provider charges were incurred.

## Future work

Production Redis authentication/TLS, high availability and quota persistence strategy, per-organization configuration, proxy-aware trusted network policy, improved observability and optional smoother admission algorithms.
