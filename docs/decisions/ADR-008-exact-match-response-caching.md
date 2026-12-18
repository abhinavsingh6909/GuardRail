# ADR-008: Tenant-Isolated Exact-Match Response Caching

- Status: Accepted; verified locally
- Date: 2026-12-18
- Related: ADR-004 (tenant authentication), ADR-005 (billing), ADR-006 (budget), ADR-007 (distributed rate limiting)

## Context

Repeated identical prompts can trigger unnecessary provider calls, latency and
cost. Caching must not expose another organization's response, weaken rate limits,
or create incorrect financial records. Real provider calls are not yet supported;
all current costs and token counts are simulated.

## Decision

Use a best-effort, opt-in Redis exact-match cache. Reuse the existing shared Redis
infrastructure. Keep PostgreSQL authoritative for billing and reservations.

### Identity and lifetime

- Key: `guardrail:cache:v1:<authenticated-organization-uuid>:<provider-namespace>:<sha256-of-exact-utf8-prompt>`.
- No normalization of case, whitespace, or Unicode. Bypass malformed strings
  that cannot be encoded as UTF-8 rather than risking replacement-character collisions.
- The provider must explicitly return a versioned namespace for cacheable responses.
  The successful simulated provider opts in as `simulated-v1`; failure modes do not.
  A future provider's key identity must account for every response-affecting setting.
- Cache disabled by default; enabled with `GUARDRAIL_CACHE_ENABLED=true`.
- `GUARDRAIL_CACHE_TTL_SECONDS`: default 300; allowed interval 1–3600.
  Write using a single Redis set-with-expiration operation; reads do not extend TTL.
- Cache stores the response string. Reject cached values that cannot be encoded
  as UTF-8 or exceed the provider output byte bound.

### Request lifecycle and accounting

1. Apply credential-bearing request throttle, authenticate, and validate.
2. Estimate input and maximum output tokens; atomically admit organization RPM/TPM.
3. Look up an eligible cache key. On HIT return the cached response with zero
   provider token usage, zero cost, no provider invocation, reservation or ledger row.
4. On MISS/BYPASS follow normal reserve, provider generation and settlement/release.
5. Populate the cache only for a MISS after successful settlement commits.

All active API keys in one organization share cache entries. Revoked or invalid
credentials cannot read the warmed cache. Hits consume the same conservative
admission quota as misses, including estimated maximum tokens. Since a hit
costs zero, it can succeed when the monthly budget is exhausted; misses cannot
bypass the budget check.

The response exposes `cacheStatus` (HIT, MISS, BYPASS) and
`estimatedSavingsUsd`, calculated on hits from current simulated pricing and
the cached output's token estimate. Savings are not a real provider charge
or a persistent aggregate. Monthly usage continues to count settled provider
requests rather than all successful HTTP requests.

### Failure semantics

- A Redis quota failure still fails closed (HTTP 503); the cache cannot
  override rate-limiting or authentication availability.
- If quota admission succeeds but cache lookup raises a data-access error,
  return BYPASS and proceed through the normal financial path.
- Cache write errors are best effort and do not undo settlement or fail an
  otherwise successful response for the handled data-access error.
- Provider failure or settlement failure cannot populate the cache.
- Cache loss, expiry or a cache value outside the output bound leads to a
  provider path, subject to admission and available budget.
- Concurrent cold misses are not coalesced; each admitted provider invocation
  must reserve and settle independently.

## Alternatives and trade-offs

| Alternative | Decision |
| --- | --- |
| Per-instance memory cache | Rejected for now: entries would not be shared across instances. |
| Global cache across tenants | Rejected: risks exposing tenant data across organizations. |
| Semantic matching | Deferred: similarity can change meaning and requires a quality evaluation. |
| Cache before rate limiting | Rejected: cached traffic still consumes gateway resources. |
| Cache before settlement | Rejected: could expose a response from a failed financial operation. |
| Distributed single-flight | Deferred: correctness and recovery complexity; duplicate cold calls remain possible. |

Redis is a shared dependency and the local store has finite memory and no
persistence. Cache state is disposable, not financial state. Hashing prompts
reduces raw prompt exposure in key names but does not encrypt them or stop
guessing low-entropy prompts. Responses themselves remain plaintext in Redis;
they may contain sensitive inputs. Organization-level sharing assumes each
active API key has equal permissions. Production enablement requires retention,
access control, TLS/encryption, deletion/invalidation and provider identity review.
No global metrics or persistent saved-cost history exists yet.

## Verification

- 98 automated tests passed (17 new tests: 8 integration, 5 gateway, 4 cache unit).
- `mvn clean verify`: BUILD SUCCESS; executable JAR packaged; 21.592 s.
- Integration tests verify exact key and tenant boundaries, use across active keys,
  revocation, expiry, exhausted budgets, quota consumption, failed cache reads and
  invalid cached output. Unit/gateway tests verify TTL validation, cache opt-in,
  write failures, ordering and absence of cache writes after provider or settlement failure.

Local manual experiment: Apple Silicon Mac, Java 25.0.5.1/Spring Boot 4.0.10,
PostgreSQL 16.16 and Redis 7; two app instances sharing the same infrastructure.
Provider: deterministic simulation with 250 ms artificial delay; default simulated
pricing; TTL 300 seconds. Ten sequential identical Hello requests per fresh tenant.

| Metric | Disabled (8080) | Enabled (8081) |
| --- | ---: | ---: |
| HTTP 200 | 10 | 10 |
| Settled provider calls | 10 | 1 |
| Cache hits | 0 | 9 |
| Simulated charge (USD) | 0.000180 | 0.000018 |
| Median HTTP latency (all baseline requests / hits only) | 281.42 ms | 5.47 ms |

Estimated avoided simulated cost USD 0.000162 (90%). A third fresh tenant
independently missed and produced a separate Redis key and ledger entry.
Remaining TTLs were 266 and 267 seconds. Zero pending reservations remained.
This is a local demonstration, not a production performance benchmark or actual
money saved. In particular, latency results reflect the artificial provider delay.

## Consequences

Redundant exact-match requests can avoid provider work while retaining
authentication, quota and financial isolation. The gateway now distinguishes
successful HTTP requests from billable provider requests. The next development
phase is provider resilience; future routing and adapters must preserve or
explicitly opt out of the cache identity and accounting contracts.
