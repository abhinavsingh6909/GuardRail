# GuardRail - Development Progress

## Current Status

- Current phase: Phase 10 — Release hardening verified; initial alpha publication pending
- Application status: Local simulated gateway verified; CI and CodeQL execution passed
- Automated tests: **143 passing**, zero failures/errors/skipped (139 release-hardening tests plus four authentication/CSRF regressions)
- Verified source checkpoint: `201b2f5` — CI and CodeQL passed; final documentation and pre-release publication remain

## Development Environment

| Component | Configuration |
| --- | --- |
| Architecture | Apple Silicon ARM64 |
| Java | Temurin 25.0.5.1 LTS |
| Backend | Spring Boot 4.0.10 |
| Database | PostgreSQL 16.16 |
| Quota and cache store | Redis 7 |
| Build | Maven Wrapper 3.9.9 / Spotless 3.10.0 |
| IDE | Visual Studio Code |
| Local infrastructure | Docker Compose |

## Completed

- [x] Development environment and GitHub repository setup
- [x] Application foundation and versioned REST endpoints
- [x] Simulated provider, validation, and structured error handling
- [x] Request correlation and sensitive-input regression tests
- [x] Provider failure and latency simulation
- [x] PostgreSQL, JDBC, HikariCP, Flyway, and Testcontainers
- [x] Multi-tenant authentication and tenant-scoped authorization

- [x] Simulated token accounting, pricing, and tenant-scoped billing ledger

- [x] Concurrency-safe budget reservations and settlement
- [x] Redis distributed request/token quotas and authentication throttling
- [x] Tenant-isolated exact-match response caching
- [x] Opt-in simulated provider resilience and local verification
- [x] Administrator-only bounded chat metrics, safe logging and local performance experiment
- [x] Targeted release hardening, local Docker packaging and regression verification
- [x] CI, CodeQL and dependency review workflows executed successfully

## Phase 9 Completion Checklist

- [x] Verify provider-resilience checkpoint on GitHub
- [x] Implement bounded chat metrics and administrator-only access
- [x] Measure synchronous HTTP latency, status, in-flight, thread and successful-response metadata
- [x] Add metric, filter and authenticated integration tests
- [x] Confirm full Surefire count (128 tests, zero failures/errors/skipped)
- [x] Run local platform/virtual thread comparison and generate report
- [x] Verify settled ledger totals, zero-budget probes and absence of pending reservations
- [x] Verify request-ID correlation and sensitive-log checks in tested paths
- [x] Push observability and release-hardening commits to GitHub

## Phase 10 Completion Checklist

- [x] Maven Wrapper and formatting, MIT license, CI configuration
- [x] Request body limit, safe errors and last-key recovery
- [x] Verify 143 automated tests and all 64 Java files under Java 25
- [x] Build and smoke-test container, verify non-root UID
- [x] Document measured local verification results
- [x] Verify remote CI and CodeQL; review dependency alerts and security scan findings
- [x] Document header-only authentication and add four regression tests
- [ ] Review final documentation changes and confirm CI on the release commit
- [ ] Publish `v0.1.0-alpha.1` as an explicitly simulated pre-release

A comprehensive dependency, container-image and production security audit is deferred; the alpha is not production-ready.

## Implemented Features

### Application and reliability

- Spring Boot application with JSON REST endpoints and Java record DTOs.
- Declarative prompt validation, provider abstraction, and constructor injection.
- Structured error responses, server-generated UUID request identifiers, and MDC.
- Controlled logging for tested validation, malformed-body, and credential rejection paths.
- Configurable simulated provider failures and artificial latency.
- Typed provider errors and cooperative thread interruption handling.

### Database and security

- PostgreSQL persistence through Spring JDBC and HikariCP.
- Docker Compose and version-controlled Flyway migrations V1, V2, and V3.
- Organization and API key schema with foreign keys, unique constraints, and indexes.
- Spring Security stateless authentication and separate administrator and tenant roles.
- Administrator-controlled onboarding; cryptographically random 256-bit API keys.
- SHA-256 indexed key-hash lookup, key issuance, soft revocation, and ownership checks.
- Tenant identity established through authenticated credentials.

### Billing

- UTF-8 byte-based simulated token estimates and configurable demonstration pricing.
- BigDecimal arithmetic and NUMERIC(25,12) ledger costs.
- Persistent billing records keyed by server-generated request UUID.
- Composite foreign key ensuring the API key belongs to the recorded organization.
- Historical input and output price snapshots and database cost consistency checks.
- Current UTC-month usage aggregation across organization keys.
- Rejected requests and simulated provider failures do not create successful billing records.
- Distinct structured errors for database unavailability and other database-operation failures.

### Budget enforcement

- Provider-declared output byte bounds and maximum-cost reservation before generation.
- Organization-scoped PostgreSQL row locks and READ_COMMITTED transactions.
- Persistent RESERVED, SETTLED, and RELEASED states and composite tenant/key ownership.
- Atomic settlement and billing insert; idempotent release of pending reservations.
- UTC accounting-month capture and backfill of existing ledger rows.
- HTTP 429 BUDGET_EXCEEDED when funds are insufficient.
- Single-statement monthly usage snapshot including settled, reserved, and remaining amounts.
- Conservative recovery policy for abandoned reservations.

### Distributed rate limiting

- Redis-backed fixed 60-second quota windows and atomic Lua admission.
- Organization-wide RPM and estimated maximum TPM across instances.
- Credential-bearing source-IP throttle before database lookup.
- Retry-After on temporary quota rejection; fail closed on Redis errors.
- Isolated Redis test containers.

### Exact-match response caching

- Disabled by default; configurable 1–3600 second TTL (default 300).
- Authenticated organization, provider namespace and SHA-256 exact UTF-8 prompt key.
- HIT returns zero provider usage; MISS and BYPASS retain normal budget and settlement behavior.
- Conservative RPM/TPM admission precedes lookup; cache hits do not bypass quota or authentication.
- Populate cache only after successful settlement; best-effort cache failures.
- Per-response cache status and estimated savings; no persistent cache metrics.

### Provider resilience

- Opt-in primary/fallback simulated provider router, independently configured slots.
- Per-slot CLOSED/OPEN/HALF_OPEN process-local circuits, generation-aware stale-completion protection and single recovery probes.
- Bounded worker pool and queue; per-attempt wait deadline, cooperative cancellation and capacity rejection.
- Explicit simulated non-chargeable rejection or primary circuit skip can use fallback at most once.
- No automatic retry on timeout, interruption, unexpected failure or saturation.
- One budget reservation across routes; winning provider identity travels with result; failed simulated requests release pending reservations.
- Routed requests bypass caching; direct exact-match cache behavior remains unchanged.

### Observability and performance

- Exact synchronous chat endpoint timing before security and completion counting in finally.
- Fixed-vocabulary, process-local synchronized counters and coherent snapshots for statuses, in-flight, peak, thread type, latency histogram and successful responses' cache/route/attempt metadata.
- Administrator-only metrics endpoint. No user content, identifiers, credentials or arbitrary path labels.
- Debug completion logs carry request correlation, numeric timing, status and actual thread type only.
- Repeatable authenticated platform/virtual-thread experiment with warm-up exclusion, independent financial verification and local JSON results.

### Release hardening

- Authorized POST body cap of 32 KiB, unsupported encoding rejection, safe correlated errors.
- Organization row lock serializes key creation, revocation and admin recovery; stale principals cannot mutate credentials.
- Maven Wrapper checksum, Spotless/AOSP Java formatting, explicit Mockito test agent and platform-specific Netty native DNS profiles.
- Docker app profile, non-root UID 10001, read-only filesystem and local-only ports.
- CI, dependency review and Dependabot configuration, MIT license and security policy.

### Testing

- JUnit, MockMvc, AssertJ, Mockito, OutputCaptureExtension, and Testcontainers.
- Real PostgreSQL and Redis test containers separated from development data.
- 143 passing tests (128 at the observability checkpoint, 11 release-hardening tests and four additional authentication regressions), zero failures/errors/skipped. Local executable application, format check, Docker HTTP smoke, GitHub CI and CodeQL execution verified.

## Architecture Decisions

- Use Java 25, Spring Boot, and a modular monolith initially.
- PostgreSQL is the authoritative persistent data store; Redis holds volatile rate-limit counters and optional cached response bodies.
- Simulated providers support deterministic, zero-cost testing.
- Use Java records, Jakarta Validation, a provider interface, and constructor injection.
- Use centralized error handling, stable error codes, server-generated UUIDs, and MDC cleanup in finally.
- Log controlled fields rather than raw prompts or exception content on tested rejection paths.
- Validate provider configuration at startup; preserve interrupted thread status.
- Map shared upstream availability failures to HTTP 503; defer automatic retries until retry safety is addressed.
- Use Spring JDBC for explicit SQL and transaction control, with database integrity constraints and forward-only migrations.
- Use Spring Security, high-entropy random keys, SHA-256 hash storage, default-deny authorization, and separate roles.
- Derive tenant identity from the authenticated principal; scope resource mutations to the owning organization.
- Use environment-configured administrator credentials and local-only HTTP binding for development.
- Pass the trusted tenant principal and server-generated request ID explicitly into the gateway service.
- Estimate simulated tokens using ceil(UTF-8 byte length / 4).
- Use exact decimal prices at scale 6 and costs at scale 12; persist historical price snapshots.
- Use request UUID uniqueness and composite ownership constraints in the ledger.
- Keep the provider call outside the database transaction; commit the ledger write before returning success.
- Define monthly usage as the current UTC calendar month; V3 assigns new ledger rows to the reservation month and backfills prior entries from UTC creation time.
- Distinguish common transient/resource database failures from other database-operation failures.

- Serialize financial decisions for an organization by locking its row before reading monthly ledger and reservation totals.
- Keep provider generation outside transactions; reserve and settle/release in separate transactions.
- Enforce the simulated output-byte bound even for zero-price requests.
- Persist pending reservations on crashes or cleanup failures; never automatically expire them without safe reconciliation.
- Read monthly totals from a single SQL snapshot.

- Use one atomic Redis quota key per organization, preserve first-admission TTL, count maximum estimated tokens, and never refund admitted quota.
- Fail closed during Redis quota errors and throttle credential-bearing requests using socket peer addresses.
- Use exact-match opt-in caching after quotas and before budget reservation; store only after settlement, with non-sliding TTL.
- Opt-in simulation-only routing, distinct local circuits and bounded executor; fall back only on definite non-chargeable simulated rejection or open primary circuit.
- Preserve one request reservation with winning provider identity and bypass the cache for routed requests.
- Collect a fixed-vocabulary, process-local operational snapshot; separate metrics from the persistent financial ledger. Keep the lock limited to in-memory updates.
- Limit operational telemetry to administrators and verify actual thread mode when benchmarking. Preserve client and server timing as distinct measurements.

## Known Limitations

- No real LLM provider integration; token counts and prices are simulated.
- Budget enforcement is scoped to bounded simulation and cooperating application writers; real-provider reconciliation and automated abandoned-reservation recovery are pending.
- Per-organization locking and aggregation may require optimization after measurement; multi-instance HTTP stress testing is pending.
- No client-facing HTTP retry idempotency or real-provider charge reconciliation.
- Ledger rows may remain committed even if response delivery fails.
- Exact-match cache is opt-in; no semantic caching, concurrent miss deduplication, persistent hit aggregation, or production response retention/security controls. Fixed-window quota counters reset on Redis restart; no Redis high availability or per-tenant policy configuration.
- No automatic retries or real-provider adapters; opt-in simulated timeout/failover and circuit breakers are local per process. No distributed circuit state or guaranteed real-upstream cancellation. Routed traffic bypasses caching.
- Chat metrics reset on restart and do not aggregate across instances; cache/route/attempt metrics only describe successful responses. No external metrics exporter or distributed tracing.
- One platform-first local performance experiment with a 16-thread baseline is not a general concurrency or production capacity benchmark; no isolated queue or database wait instrumentation yet.
- Single administrator credential; no granular key permissions or external identity verification for administrator-assisted recovery.
- Authentication throttling is source-IP based; shared proxies and distributed attacks remain limitations. Authorized synchronous POST bodies are bounded at 32 KiB; upstream limits, streaming and comprehensive admission control are pending.
- Production TLS and comprehensive security review pending.
- Status endpoint measures HTTP responsiveness rather than dependency readiness.
- Mockito explicit test agent and native macOS Netty resolver profiles configured; full diagnostic review remains pending. Redis reconnection can take time after restart.
- All 64 Java files pass Spotless; editor errors were cleared, but toolchain/version notifications may remain. A comprehensive dependency/image audit has not been performed.

## Next Development Session

Review the final documentation diff, confirm CI on the release commit, and publish the initial simulated-provider alpha. Future work is tracked in the roadmap; this milestone does not certify production readiness.

## Development Log

### Phase 1 - Application Foundation

#### Environment and repository setup

Development environment verified and existing GitHub repository cloned. Initial documentation and repository configuration established.

#### REST application

Initialized Maven-based Spring Boot application and GET /api/v1/status. Verified JSON serialization and default error handling. Manual checks returned HTTP 200 for valid GET, 404 for unknown endpoint, and 405 for unsupported POST. All three checks passed under the then-current API policy.

#### Simulated gateway and validation

Implemented the simulated LLM gateway, record DTOs, validation, provider abstraction, service layer, and constructor injection.

- Manual API tests: 6/6 passed.
- Automated tests: 6/6 passed.
- Maven clean verify: BUILD SUCCESS; executable JAR generated.
- Identified sensitive-input logging during validation failures.

#### Error handling and request correlation

Implemented centralized exception handling, server-generated request IDs, MDC management, and controlled logging for input-related failures.

- Manual API tests: 5/5 passed.
- Automated tests: 10/10 passed.
- Maven clean verify: BUILD SUCCESS.
- Request IDs matched response headers, error bodies, and application logs.
- Confidential markers were absent from tested error responses and captured logs.

#### Provider failure and latency simulation

Implemented deterministic provider failure modes, artificial latency, fail-fast configuration validation, typed exceptions, and cooperative interruption handling.

- Manual functional HTTP checks: 4/4 passed.
- Automated tests: 15/15 passed.
- Maven clean verify: BUILD SUCCESS; executable JAR generated.
- Artificial delay experiment: 0 ms configured produced 70.960 ms total HTTP time; 1500 ms configured produced 1593.852 ms; observed difference 1522.892 ms.
- One observation per configuration; not a production performance benchmark.

### Phase 2 - Database Infrastructure

Integrated PostgreSQL 16.16, Docker Compose, Spring JDBC, HikariCP, and Flyway. Created organizations and API keys schema with database constraints and indexes. Added isolated real PostgreSQL testing with Testcontainers.

- PostgreSQL healthy; V1 migration applied.
- Database integration tests: 6/6 passed.
- Total tests: 21/21 passed.
- Manual endpoint regression checks: 2/2 passed.
- Maven test and clean verify: BUILD SUCCESS; executable JAR generated.
- Commit: `78b615a`.

### Phase 3 - Multi-Tenant Authentication

Implemented stateless multi-tenant API key authentication, administrator-controlled onboarding, secure random credentials, SHA-256 storage, tenant authorization, and revocation.

- Security integration tests: 15/15 passed.
- Total automated tests: 36/36 passed using Java 25 after final verification.
- Two development organizations and three API keys created, including one revoked key.
- Stored hash verified; client identity spoofing ignored; cross-tenant revocation prevented; revoked credentials rejected.
- Initial startup failure resolved by starting PostgreSQL.
- Commit: `62a3e9d`.

### Phase 4 - Token Accounting and Billing

Implemented deterministic simulated token estimates, exact configurable pricing, and a persistent billing ledger. Added tenant-scoped monthly usage and passed authenticated identity explicitly into gateway processing. Improved database error classification.

Verification:

- Java 25.0.5.1; Spring Boot 4.0.10; PostgreSQL 16.16.
- Flyway V1 and V2 applied successfully in isolated test databases; existing development database migrated from V1 to V2.
- Maven test: 55/55 passed in 14.835 s.
- Maven clean verify: 55/55 passed in 11.628 s.
- No failures, errors, or skipped tests; executable JAR packaged.
- Compiled 26 production Java source files and 9 test source files (8 test classes and 1 test configuration).
- Added 19 tests without losing the previous 36.
- Pricing tests: 7/7; billing integration: 9/9; authenticated simulated provider-failure integration: 1/1; provider/component tests: 7/7 including two new database failure tests.

Manual experiment using default simulated prices of $1 input and $2 output per million tokens:

| Organization | Requests | Input tokens | Output tokens | Simulated cost (USD) |
| --- | ---: | ---: | ---: | ---: |
| BillingAI | 2 | 3 | 15 | 0.000033000000 |
| FinanceAI | 1 | 1 | 7 | 0.000015000000 |
| Total | 3 | 4 | 22 | 0.000048000000 |

- Initial usage was zero; monthly API totals matched database totals.
- All three successful request UUIDs matched ledger entries.
- Spoofed organization header did not expose another tenant's usage.
- Blank prompts and unauthenticated chat requests did not change usage; unauthenticated usage requests returned 401.
- Historical price snapshots matched configured prices.
- Failed simulated provider requests create no successful ledger row in the integration test.

No paid services were used for these experiments. All costs above are simulated. The next milestone was concurrency-safe budget enforcement.


### Phase 5 - Budget Enforcement

Implemented budget admission, reservations, settlement, and release through
PostgreSQL transactions. V3 adds a reservation table and explicit UTC billing
months, preserving the earlier billing ledger. Gateway generation is outside financial
locks, and the provider's maximum output-byte bound determines the reservation.
The usage endpoint now reports monthly budget, pending reservations, and remaining funds.

Verification:

- Java 25.0.5.1; Spring Boot 4.0.10; PostgreSQL 16.16.
- Maven test: 70/70 passed in 16.290 s.
- Maven clean verify: 70/70 passed in 13.361 s; executable JAR packaged.
- 27 production Java files; 11 test source files (10 test classes plus configuration).
- 15 new tests: 11 BudgetIntegrationTest and 4 BudgetGatewayTest; zero failures, errors, or skipped tests.
- V1–V3 applied successfully; prior BillingAI and FinanceAI rows retained.
- Expected warning during the deliberately simulated cleanup failure test; no pending reservations after the live experiment.

Manual concurrent HTTP correctness experiment (one app instance, two API keys,
one organization, 250 ms simulated provider delay):

| Metric | Observed result |
| --- | ---: |
| Concurrent requests | 20 |
| HTTP 200 | 5 |
| HTTP 429 BUDGET_EXCEEDED | 15 |
| Budget (USD) | 0.000090000000 |
| Per-request simulated cost (USD) | 0.000018000000 |
| Settled cost (USD) | 0.000090000000 |
| Outstanding reserved cost (USD) | 0.000000000000 |
| Remaining budget (USD) | 0.000000000000 |
| Overspending (USD) | 0.000000000000 |
| Input / output tokens | 10 / 40 |

PostgreSQL confirmed five SETTLED reservations and five matching ledger entries,
all with consistent billing months, and no RESERVED rows. Automated tests
also covered rejected budgets, ownership, rollback, output bounds, release,
legacy costs, accounting month, and interrupted or failed provider cleanup.

IDE diagnostics: six unused/duplicate import warnings, one Testcontainers
resource-lifecycle diagnostic, and one Spring Boot version notification.
Existing Flyway metadata, Mockito agent, and orphan Redis warnings remain
non-blocking for this build. Redis cleanup was addressed during distributed rate limiting; remaining
quality diagnostics will be investigated during release hardening.

No paid API calls were made. This is a correctness test of simulated charges,
not a production or performance claim. Documentation and Git checkpoint are
prepared after local verification; this was a historical checkpoint.

### Phase 6 - Distributed Rate Limiting

Integrated Redis 7, Spring Data Redis/Lettuce, organization RPM/TPM quotas, atomic Lua admission, source-IP authentication throttling and fail-closed error handling. Existing financial transactions and migrations are unchanged.

- Java 25.0.5.1; 28 production Java files; 13 test source files (12 test classes plus configuration).
- Maven clean verify: 81/81 tests passed, zero failures/errors/skipped, executable JAR packaged; 19.770 s.
- Two application instances on ports 8080/8081 shared Redis and PostgreSQL.
- 20 concurrent HTTP requests: five accepted, fifteen rate-limited; two keys shared one organization quota.
- RPM counter 5:40, settled cost USD 0.000075000000.
- TPM counter 2:50, input/output tokens 19/31, settled cost USD 0.000081000000.
- Redis counters had 32 seconds TTL when inspected; automated expiry test passed.
- No pending reservations for the experiment organizations.
- Redis outage returned HTTP 503 for credential-bearing traffic while public status remained 200. Both clients reconnected around 02:40:42 IST; later invalid credentials returned 401 without app restart. Old chat keys were absent after the Redis restart.
- New Netty macOS DNS warning and existing non-blocking diagnostics remain scheduled for final review.
- No real API charges. Local correctness experiment only, not a throughput benchmark.

Committed checkpoint: `ff46160` (distributed rate limiting).

### Phase 7 - Response Caching

Implemented opt-in, tenant-isolated exact-match response caching using Redis.
The gateway checks quota before cache lookup, skips financial mutations and
provider calls on hits, and stores eligible misses only after settlement.

- Java 25.0.5.1; Spring Boot 4.0.10; PostgreSQL 16.16; Redis 7; Apple Silicon.
- Maven clean verify: 98/98 tests passed, zero failures/errors/skipped; executable JAR packaged; 21.592 s.
- 17 additional tests: 8 CacheIntegrationTest, 5 CacheGatewayTest, 4 ResponseCacheTest.
- Flyway V1–V3 validated without schema changes; both application instances returned HTTP 200 status.
- Two local instances: cache disabled on 8080 and enabled on 8081; provider delay 250 ms; TTL 300 seconds; identical Hello prompt on each of ten sequential requests per fresh tenant.

| Metric | Disabled | Enabled |
| --- | ---: | ---: |
| Successful HTTP requests | 10 | 10 |
| Settled provider calls | 10 | 1 |
| Cache hits | 0 | 9 |
| Simulated cost (USD) | 0.000180 | 0.000018 |
| Median latency (baseline all requests / cache hits only) | 281.42 ms | 5.47 ms |

Estimated savings: USD 0.000162 (90%); cache hit rate 90%.
The third tenant missed independently. Two separate Redis keys had TTLs of
266 and 267 seconds. PostgreSQL confirmed 10, 1 and 1 provider ledger rows
respectively, matching expected costs; zero pending reservations for all cache experiment
experiment organizations. No paid provider calls. Results apply only to the
local simulated sequential workload, not production traffic.

IDE: 0 errors, 11 warnings, 1 informational diagnostic in the supplied
screenshots; individual warnings not yet inspected. Netty macOS DNS fallback
warning persists. Code formatting and diagnostics remain release-hardening
tasks, not evidence of a failed build.

Committed checkpoint: `f07f9d8` (response caching).

### Phase 8 - Provider Resilience

Implemented opt-in simulation-only provider resilience: primary and fallback slots,
per-slot process-local circuit breakers, single recovery probes, bounded executor/queue
and per-attempt timeout with cooperative cancellation. Actual winner ID is carried
with the response; one budget reservation covers both routes. No retry after timeout,
interruption, unexpected error or saturation. No new dependencies or migrations.

- 19 new tests: CircuitBreakerTest (4), ResilientLlmProviderTest (12), three authenticated integration tests (1 each); 117 tests total.
- Local Maven clean verify: BUILD SUCCESS, executable JAR packaged; 31.311 s. Aggregated Surefire XML: 117 tests, zero failures, zero errors, zero skipped.
- Primary unavailable with 250 ms delay, fallback healthy, two-failure threshold: HTTP 200 for all five requests, two primary rejections and three circuit skips.
- Median attempted-primary latency 285.41 ms (n=2); median circuit-skip latency 12.14 ms (n=3), approximately 95.7% lower in this small local simulation.
- Timeout: 3000 ms simulated primary delay, 250 ms attempt timeout, threshold one; first HTTP 504 in 290.38 ms, no settlement or same-request fallback. Subsequent request HTTP 200 through fallback.
- Total outage: two HTTP 503 results, first both slots unavailable and second both circuits open, no settlement.
- Independent PostgreSQL verification:

| Scenario | Settled | Released | Pending | Simulated cost (USD) |
| --- | ---: | ---: | ---: | ---: |
| Failover | 5 | 0 | 0 | 0.000090000000 |
| Timeout | 1 | 1 | 0 | 0.000018000000 |
| Total failure | 0 | 2 | 0 | 0 |
| Total | 6 | 3 | 0 | 0.000108000000 |

All settled ledger rows named simulated-fallback. No paid API calls, no pending
reservations. The script output ended PROVIDER RESILIENCE EXPERIMENT PASSED.
This was a correctness experiment using artificial latency, not production performance.
The supplied VS Code screenshots show zero errors, eleven warnings and one information
diagnostic; release cleanup remains pending. Committed checkpoint: `4d0a7b2` (provider resilience).


### Phase 9 - Observability and Performance

Implemented bounded process-local operational metrics for synchronous chat
requests, with administrator-only GET /api/v1/admin/metrics, coherent snapshots
and debug-level request completion logging. No new Maven dependencies or
database migrations. Added a reproducible authenticated local workload runner
(`scripts/day13-demo.py`) and virtual-thread verification.

- 11 additional tests (6 ChatMetricsTest, 3 ChatMetricsFilterTest, 2 ObservabilityIntegrationTest).
- Local Surefire XML aggregate: 128 tests, 0 failures, 0 errors, 0 skipped.
- Two sequential application processes; 100 ms simulated provider delay,
  48 client workers, 120 measured and 16 sequential warm-up requests per mode,
  Hikari pool 10 and platform request pool 16. Cache/resilience disabled,
  both modes using the same default simulated prices.
- Both measured workloads returned 120 HTTP 200 responses; actual virtual
  thread counts 0 and 120 respectively. No paid provider calls.

| Metric | Platform | Virtual |
| --- | ---: | ---: |
| Throughput (req/s) | 117.15 | 197.70 |
| Median HTTP latency (ms) | 344.83 | 188.73 |
| P95 HTTP latency (ms) | 416.78 | 265.07 |
| Mean server filter latency (ms) | 124.65 | 198.80 |
| Peak in-flight (since startup) | 16 | 48 |
| Settled provider calls with warm-up | 136 | 136 |
| Simulated cost (USD) | 0.002448 | 0.002448 |
| Pending reservation USD | 0 | 0 |

Observed throughput increased 68.8%, median HTTP latency fell 45.3% and p95
fell 36.4%; mean server filter latency increased 59.5%. The filter does not
measure pre-filter queue wait, so the higher server latency is compatible
with lower client-side latency and more requests admitted concurrently.
Potential database contention is a hypothesis, not directly measured.

The script reported metrics/ledger agreement, administrator-only access,
request-ID correlation and sensitive-log checks passed. Independent PostgreSQL
queries confirmed 136 settled rows each for the platform and virtual-thread
workload organizations; both separate probe organizations had zero settled rows,
all four had zero outstanding RESERVED rows. Combined simulated ledger cost
was USD 0.004896. Local JSON report saved as target/day13-performance.json;
this documentation transcribes the supplied terminal summary, not its raw
sample array. One run per mode, deliberately bounded platform baseline,
local synthetic delay, not a production or universal performance claim.

Committed checkpoint: `6201fcc` (observability and performance), pushed to GitHub.


### Phase 10 - Release Hardening

Local developer verification on Apple Silicon macOS, Temurin 25.0.5.1,
Spring Boot 4.0.10, PostgreSQL 16.16 and Redis 7. Full Maven Wrapper
`clean verify` succeeded in 28.957 seconds; this is build duration, not a
performance benchmark.

| Check | Observed result |
| --- | --- |
| Automated tests | **139 passed**, 0 failures, 0 errors, 0 skipped |
| New tests | 6 release integration, 4 body-limit, 1 unexpected-failure test |
| Spotless | 64 Java files compliant; 0 changes needed |
| Multi-stage Java 25 container | Built successfully after installing unzip |
| Application runtime UID | 10001 (non-root) |
| PostgreSQL / Redis | Both healthy; application served smoke traffic |
| Declared and chunked oversized body | HTTP 413 |
| Unsupported encoding | HTTP 415 |
| Unauthenticated oversized body | HTTP 401 |
| Tenant recovery request | HTTP 403 |
| Recovery with active key | HTTP 409 |
| Last-key revocation and administrator recovery | HTTP 204 / 201 |
| Revoked key after recovery | HTTP 401 |
| Administrator-only / safe aggregate metrics | Passed |
| Successful settled calls in smoke | 2 |
| Simulated cost (USD) | 0.000036 |
| Outstanding reservations (USD) | 0 |

The real HTTP smoke script reported every check passed. Billing amounts and
reservation state were checked through the usage API. No paid provider calls
were made. The container was smoke-tested before the final formatting-only
pass; the full Java 25 suite and formatter passed afterward.

Two setup issues were corrected: Maven Wrapper's ZIP checksum requires unzip
in the build image (otherwise Wrapper 3.3.4 can choose a tar.gz archive);
and the formatter must run under the intended Java 25 JDK rather than the
developer's default JDK 27. The checksum was retained. The initial Java 27
test execution also passed 139 tests, but the formatting stage failed; the
subsequent Java 25 verification succeeded. This was the initial local
release-hardening checkpoint; the subsequent CI and security verification
below supersedes its local-only status.

The release-hardening checkpoint was committed and pushed as `a0bf29b`. The subsequent verification below supersedes the earlier local-only status.

### Final Alpha Verification

The release-hardening suite grew from 139 to **143 tests** after adding four
header-only authentication regressions to `TenantSecurityTest`.

| Check | Final observed result |
| --- | --- |
| Java 25 Maven clean verify | 143 passed; 0 failures, 0 errors, 0 skipped |
| Spotless | 64 Java files compliant |
| GitHub Actions CI | [Passed](https://github.com/abhinavsingh6909/GuardRail/actions/runs/50515502081) at `201b2f5` |
| CodeQL execution | [Passed](https://github.com/abhinavsingh6909/GuardRail/actions/runs/50515502152) with explicit Java 25 build |
| Docker application | Built and ran as UID 10001; PostgreSQL and Redis healthy |
| Release HTTP smoke | All nine checks passed; two settled calls, USD 0.000036 simulated cost, zero outstanding reservations |

The CSRF configuration finding was reviewed and accepted by the maintainer
for the current non-browser, explicit API-key-header authentication model.
The four regressions cover credentials in cookies or request parameters,
session isolation, no session creation, and denied permission for untrusted
cross-origin preflight. See [SECURITY.md](SECURITY.md). This is a documented
exception, not a claim that CSRF is enabled or that all security risks are fixed.

Dependency review reruns succeeded, and the maintainer's GitHub views showed
no open Dependabot or secret-scanning alerts. These checks are not a complete
transitive dependency, container-image or production security audit. No paid
provider API calls were made.
