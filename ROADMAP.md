# GuardRail Development Roadmap

## Objective

Build a cost-aware, multi-tenant AI API gateway with secure authentication, financial correctness, distributed rate limiting, caching, provider resilience, and bounded operational observability.

## Development Schedule

Start date: 2026-12-09
Target completion: 2026-12-23

Core functionality and correctness take priority over experimental features and schedule targets.

## Phase 1 - Application Foundation

Days 1-5

- [x] Development environment and repository setup
- [x] Spring Boot application foundation
- [x] Versioned REST endpoints
- [x] Request validation
- [x] Provider abstraction
- [x] Simulated LLM provider
- [x] Automated API testing
- [x] Structured exception handling
- [x] Safe application logging
- [x] Request correlation
- [x] Provider failure simulation
- [x] Configurable artificial latency

## Phase 2 - Database Infrastructure

Day 6

- [x] PostgreSQL Docker Compose environment
- [x] Spring JDBC integration
- [x] HikariCP connection pooling
- [x] Flyway database migrations
- [x] Organization schema
- [x] API key schema
- [x] Database constraints and indexes
- [x] Testcontainers integration
- [x] Database integrity tests

## Phase 3 - Multi-Tenant Authentication

Day 7

- [x] Organization onboarding
- [x] Secure random API key generation
- [x] SHA-256 API key hashing
- [x] Indexed authentication
- [x] Authenticated tenant context
- [x] API key revocation
- [x] Tenant isolation tests

## Phase 4 - Token Accounting and Billing

Day 8

- [x] Simulated token accounting
- [x] Configurable pricing engine
- [x] Precise financial calculations
- [x] Flyway V2 billing ledger and cost constraints
- [x] Organization usage tracking and authenticated monthly usage endpoint
- [x] Billing correctness tests
- [x] Explicit trusted tenant context in gateway service
- [x] Database error classification improvement
- [x] Authenticated simulated provider failure billing test

Verified: 55/55 automated tests passing, Java 25, December 16, 2026.

## Phase 5 - Budget Enforcement

Day 9

- [x] Budget reservations
- [x] Budget settlement
- [x] Transactional budget enforcement, including existing ledger costs
- [x] Database row-level locking
- [x] Concurrent request handling
- [x] Reservation recovery policy and month boundary semantics
- [x] Concurrent overspending prevention tests
- [x] Transaction failure and rollback tests
- [ ] Review financial invariants and committed implementation after push

Verified locally: 70/70 automated tests passing on Java 25, December 17, 2026. The 20-request HTTP experiment returned five HTTP 200 and fifteen HTTP 429 responses, with exact budget settlement, zero overspending, and zero outstanding reservations.

## Phase 6 - Distributed Rate Limiting

Day 10

- [x] Redis infrastructure
- [x] Request rate limiting
- [x] Token rate limiting
- [x] Atomic Lua operations
- [x] Independent organization counters with shared limits across keys and instances
- [x] Distributed concurrency tests
- [x] Source-IP authentication abuse protection
- [x] Fail-closed Redis outage behavior and reconnection verification

Verified locally: 81/81 automated tests passing on Java 25, December 18, 2026. Two-instance HTTP experiment accepted five of twenty concurrent requests; separate token experiment reached exactly 50 tokens. Redis recovered without application restart.

## Phase 7 - Response Caching

Day 11

- [x] Exact-match response caching
- [x] Tenant-isolated cache keys
- [x] Cache expiration
- [x] Cache hit and miss tracking
- [x] Cache correctness and isolation tests
- [x] Cost-saving measurements
- [ ] Experimental semantic caching (deferred until correctness and quality review)

Verified locally: 98/98 tests passing on Java 25, December 18, 2026. Ten identical sequential requests per tenant: ten provider calls without caching vs. one with caching, nine hits, 90% lower simulated cost, zero pending reservations. Cache-hit median latency was 5.47 ms vs. 281.42 ms baseline under a 250 ms simulated provider delay. Local simulation only.

## Phase 8 - Provider Resilience

Day 12

- [x] Primary/fallback routing across two simulated provider slots
- [x] Bounded provider attempt timeouts and cooperative cancellation
- [x] Process-local circuit breakers and single recovery probes
- [x] Explicit conservative failover policy; no automatic retries after ambiguous outcomes
- [x] Bounded executor capacity and queue
- [x] Authenticated failure handling and ledger/reservation verification
- [x] Reproducible local provider resilience experiment
- [ ] Real-provider adapters, pricing and reconciliation (deferred)

Verified locally December 19, 2026: Maven BUILD SUCCESS, 117/117 tests passed (19 additional tests, zero failures/errors/skipped). Five requests succeeded through fallback despite primary outage; two attempted-primary median 285.41 ms vs. three circuit-skip median 12.14 ms. Timeout returned 504 without retry, next request succeeded through fallback; both unavailable returned two 503 responses. Six settled charges, three released reservations and zero outstanding reservations. Simulation only.

## Phase 9 - Observability and Performance

Day 13

- [x] Administrator-only bounded, process-local chat metrics
- [x] Request latency measurements (server filter and client HTTP)
- [x] Throughput measurements
- [x] Concurrent load testing
- [x] Virtual thread experiment with actual request-thread verification
- [x] Reproducible performance runner and local JSON reports
- [x] Request context and sensitive-log verification

Verified locally December 19, 2026: 128/128 tests, zero failures/errors/skipped.
Both configurations served 120/120 measured requests, with 48 concurrent clients
and simulated 100 ms provider delay. Throughput was 117.15 vs. 197.70 req/s
(16 platform threads vs. virtual threads); median HTTP latency 344.83 vs.
188.73 ms; p95 416.78 vs. 265.07 ms. Mean server filter latency rose from 124.65
to 198.80 ms. Identical 136 settled calls and USD 0.002448 per workload including
warm-up; no charges for the separate zero-budget probes, no outstanding
reservations. Single local run per configuration, not a production benchmark.

## Phase 10 - Release

Day 14

- [x] Final integration tests (139/139)
- [x] GitHub Actions CI configuration and dependency review workflow
- [x] Docker application packaging and non-root runtime
- [x] Targeted security/correctness hardening and regression tests
- [x] Last-key revocation and administrator-assisted recovery
- [x] HTTP body-size limits and safe unexpected error handling
- [x] Java formatting and import cleanup (64 Java files)
- [x] Maven Wrapper with checksum and MIT licensing
- [x] Architecture documentation and reproducible setup
- [x] Technical demonstration (local Docker HTTP smoke)
- [ ] Verify first GitHub Actions run after pushing
- [ ] Inspect remaining editor/compiler diagnostics and dependency/image alerts
- [ ] Initial alpha release

Verified locally December 19, 2026: Java 25.0.5.1, Maven BUILD SUCCESS,
139 tests passed, 64 Java files format-compliant. Docker app built and ran
as UID 10001, smoke passed all HTTP security and metrics checks; two
settled simulated calls cost USD 0.000036, zero outstanding reservations.
CI and comprehensive security review remain pending. The scope is local
simulated functionality, not production readiness.

## Engineering Requirements

- Correctness before optimization.
- Secure tenant isolation.
- No raw credentials in persistent storage or logs.
- Atomic financial operations.
- Do not hold database locks during external provider calls.
- Automated regression testing.
- Reproducible experimental results.
- No unsupported performance claims.
- Explicit documentation of limitations.

## Future Improvements

Features that cannot be completed safely within the initial release schedule will be deferred.

- Real LLM provider integrations and charge reconciliation
- Client-facing retry idempotency
- Granular API key scopes
- Advanced semantic caching
- Administrative dashboard
- External metrics export, distributed aggregation and distributed tracing
- Cloud deployment and production TLS
