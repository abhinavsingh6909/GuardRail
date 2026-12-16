# GuardRail - Development Progress

## Current Status

- Start date: 2026-12-09
- Current development day: 8
- Current phase: Token accounting and billing
- Development strategy: Accelerated implementation
- Target completion date: 2026-12-23
- Application status: Verified locally
- Automated tests: 55 passing
- Previous committed checkpoint: `62a3e9d` (Day 7)

## Development Environment

| Component            | Configuration        |
| -------------------- | -------------------- |
| Architecture         | Apple Silicon ARM64  |
| Java                 | Temurin 25.0.5.1 LTS |
| Backend              | Spring Boot 4.0.10   |
| Database             | PostgreSQL 16.16     |
| Build                | Maven                |
| IDE                  | Visual Studio Code   |
| Local infrastructure | Docker Compose       |

## Completed

- [x] Development environment and GitHub repository setup
- [x] Application foundation and versioned REST endpoints
- [x] Simulated provider, validation, and structured error handling
- [x] Request correlation and sensitive-input regression tests
- [x] Provider failure and latency simulation
- [x] PostgreSQL, JDBC, HikariCP, Flyway, and Testcontainers
- [x] Multi-tenant authentication and tenant-scoped authorization

## Current Tasks - Day 8

- [x] Pass trusted tenant principal and request ID to gateway service
- [x] Implement deterministic UTF-8 token estimation
- [x] Implement configurable input/output prices and BigDecimal arithmetic
- [x] Add Flyway V2 billing ledger migration
- [x] Enforce composite tenant/key ownership and cost consistency in PostgreSQL
- [x] Persist successful request-level usage and historical price snapshots
- [x] Include estimated usage in chat responses
- [x] Add authenticated monthly usage endpoint
- [x] Differentiate database availability and operation failures
- [x] Preserve existing automated test coverage
- [x] Verify 19 additional tests and manual billing results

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
- Docker Compose and version-controlled Flyway migrations V1 and V2.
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

### Testing

- JUnit, MockMvc, AssertJ, Mockito, OutputCaptureExtension, and Testcontainers.
- Real PostgreSQL test containers separated from development data.
- 55 passing tests across eight test classes.

## Architecture Decisions

- Use Java 25, Spring Boot, and a modular monolith initially.
- PostgreSQL is the authoritative persistent data store; Redis is planned for rate limiting and caching.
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
- Define monthly usage as the current UTC calendar month, based on ledger creation time.
- Distinguish common transient/resource database failures from other database-operation failures.

## Known Limitations

- No real LLM provider integration; token counts and prices are simulated.
- Monthly budgets are stored but not enforced; concurrency-safe reservations and settlement are pending.
- No client-facing HTTP retry idempotency or real-provider charge reconciliation.
- Ledger rows may remain committed even if response delivery fails.
- No Redis integration, distributed rate limiting, or response caching.
- No automatic retries, upstream timeouts, circuit breakers, or provider failover.
- Single administrator credential; no granular key permissions or administrator-assisted last-key recovery.
- No authentication throttling or complete HTTP body-size enforcement.
- Production TLS and comprehensive security review pending.
- Status endpoint measures HTTP responsiveness rather than dependency readiness.
- Mockito dynamic Java agent and Flyway metadata warnings remain non-blocking.
- Docker Compose reports an orphan guardrail-redis container; Redis integration is planned for Day 10.
- Duplicate imports and formatting cleanup remain part of final review.

## Next Development Session

Day 9 - Concurrency-safe Budget Enforcement.

- Design monthly budget reservation and settlement semantics using exact decimal arithmetic.
- Preserve existing V1 and V2 migrations; introduce a new migration if needed.
- Account for existing settled billing records and in-flight reservations.
- Serialize competing reservations through PostgreSQL row-level locking or equivalent atomic operations.
- Keep provider calls outside financial database locks.
- Atomically settle successful requests and release failed reservations.
- Define recovery behavior for abandoned reservations and month boundaries.
- Test concurrent overspending prevention, rollback, and failure paths.

## Development Log

### Day 1 - 2026-12-09

Development environment verified and existing GitHub repository cloned. Initial documentation and repository configuration established.

### Day 2 - 2026-12-10

Initialized Maven-based Spring Boot application and GET /api/v1/status. Verified JSON serialization and default error handling. Manual checks returned HTTP 200 for valid GET, 404 for unknown endpoint, and 405 for unsupported POST. All three checks passed under the then-current API policy.

### Day 3 - 2026-12-12

Implemented the simulated LLM gateway, record DTOs, validation, provider abstraction, service layer, and constructor injection.

- Manual API tests: 6/6 passed.
- Automated tests: 6/6 passed.
- Maven clean verify: BUILD SUCCESS; executable JAR generated.
- Identified sensitive-input logging during validation failures.

### Day 4 - 2026-12-13

Implemented centralized exception handling, server-generated request IDs, MDC management, and controlled logging for input-related failures.

- Manual API tests: 5/5 passed.
- Automated tests: 10/10 passed.
- Maven clean verify: BUILD SUCCESS.
- Request IDs matched response headers, error bodies, and application logs.
- Confidential markers were absent from tested error responses and captured logs.

### Day 5 - 2026-12-14

Implemented deterministic provider failure modes, artificial latency, fail-fast configuration validation, typed exceptions, and cooperative interruption handling.

- Manual functional HTTP checks: 4/4 passed.
- Automated tests: 15/15 passed.
- Maven clean verify: BUILD SUCCESS; executable JAR generated.
- Artificial delay experiment: 0 ms configured produced 70.960 ms total HTTP time; 1500 ms configured produced 1593.852 ms; observed difference 1522.892 ms.
- One observation per configuration; not a production performance benchmark.

### Day 6 - 2026-12-15

Integrated PostgreSQL 16.16, Docker Compose, Spring JDBC, HikariCP, and Flyway. Created organizations and API keys schema with database constraints and indexes. Added isolated real PostgreSQL testing with Testcontainers.

- PostgreSQL healthy; V1 migration applied.
- Database integration tests: 6/6 passed.
- Total tests: 21/21 passed.
- Manual endpoint regression checks: 2/2 passed.
- Maven test and clean verify: BUILD SUCCESS; executable JAR generated.
- Commit: `78b615a`.

### Day 7 - 2026-12-15

Implemented stateless multi-tenant API key authentication, administrator-controlled onboarding, secure random credentials, SHA-256 storage, tenant authorization, and revocation.

- Security integration tests: 15/15 passed.
- Total automated tests: 36/36 passed using Java 25 after final verification.
- Two development organizations and three API keys created, including one revoked key.
- Stored hash verified; client identity spoofing ignored; cross-tenant revocation prevented; revoked credentials rejected.
- Initial startup failure resolved by starting PostgreSQL.
- Commit: `62a3e9d`.

### Day 8 - 2026-12-16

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
| ------------ | -------: | -----------: | ------------: | -------------------: |
| BillingAI    |        2 |            3 |            15 |       0.000033000000 |
| FinanceAI    |        1 |            1 |             7 |       0.000015000000 |
| Total        |        3 |            4 |            22 |       0.000048000000 |

- Initial usage was zero; monthly API totals matched database totals.
- All three successful request UUIDs matched ledger entries.
- Spoofed organization header did not expose another tenant's usage.
- Blank prompts and unauthenticated chat requests did not change usage; unauthenticated usage requests returned 401.
- Historical price snapshots matched configured prices.
- Failed simulated provider requests create no successful ledger row in the integration test.

No paid services used on Days 1-8. All costs above are simulated. Budget enforcement remains the next milestone.
