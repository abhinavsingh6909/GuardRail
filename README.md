# GuardRail

A cost-aware, multi-tenant AI API gateway designed to control,
monitor, and optimize LLM API usage.

## Overview

Applications relying on external LLM providers face several infrastructure challenges:

- Unpredictable API spending
- Concurrent requests exceeding budget limits
- Provider rate limits and outages
- Redundant requests increasing cost and latency
- Limited visibility into token consumption

GuardRail aims to address these challenges through a centralized gateway
between client applications and LLM providers.

## Implemented Features

### Application Foundation

- Spring Boot application with an embedded HTTP server
- Versioned REST endpoints and JSON serialization/deserialization
- Java record DTOs and declarative request validation
- Layered architecture with constructor dependency injection
- Provider abstraction and simulated LLM provider

### Security and Error Handling

- Spring Security with stateless API key authentication
- Administrator-controlled organization onboarding
- Cryptographically secure 256-bit API key generation
- SHA-256 API key hash storage and indexed authentication
- Role-based authorization and authenticated tenant identity
- Tenant-scoped resource access, key creation, and revocation
- Structured error responses and centralized exception handling
- Server-generated UUID request IDs and MDC request correlation
- Safe logging for tested input and credential rejection paths

### Token Accounting and Billing

GuardRail currently estimates tokens using `ceil(UTF-8 byte length / 4)`
for the submitted prompt and simulated response. An empty string estimates
zero tokens. This is a deterministic simulation heuristic, not a model tokenizer.

Default demonstration prices (not commercial provider prices):

| Token type | USD per million tokens |
| ---------- | ---------------------: |
| Input      |               1.000000 |
| Output     |               2.000000 |

Cost is calculated using Java `BigDecimal`:

```text
costUsd = (inputTokens * inputPricePerMillion
         + outputTokens * outputPricePerMillion) / 1000000
```

Prices must be non-negative, at most 1000000 USD per million tokens, and
exactly representable at six decimal places. Costs are represented at twelve
decimal places without rounding away sub-microdollar charges.

```properties
guardrail.pricing.input-usd-per-million=1.000000
guardrail.pricing.output-usd-per-million=2.000000
```

Use `GUARDRAIL_INPUT_PRICE` and `GUARDRAIL_OUTPUT_PRICE` to override prices
before startup. Each ledger row snapshots both prices so later configuration
changes do not reinterpret historical charges.

### Request Lifecycle

1. Authenticate the API key and derive the trusted tenant principal.
2. Validate the request and estimate input tokens.
3. Invoke the simulated provider outside a database transaction.
4. Estimate output tokens and calculate the exact simulated charge.
5. Persist the billing row in a transaction using the server-generated request ID.
6. Return the simulated response and usage after the ledger write succeeds.

Rejected requests and simulated provider failures do not create successful
billing records. If the ledger operation fails, the gateway returns an error
instead of a successful chat response. No raw prompts, generated responses,
or raw API keys are stored in the billing ledger.

The unique request ID prevents duplicate ledger entries for the same internal
request ID, but does not provide client-facing HTTP retry idempotency.
A committed ledger entry may remain even if the client fails to receive the
response. Real provider charges and reconciliation are outside the current scope.
Monthly budgets are stored but not yet enforced.

## Provider Failure Simulation

- Configurable provider outages and upstream rate limiting
- Artificial provider latency injection
- Typed provider exceptions and cooperative thread interruption handling

### Token Accounting and Billing

- Authenticated tenant and request identity passed explicitly to the gateway service
- Deterministic UTF-8 byte-based simulated token estimation
- Configurable input and output prices per million tokens
- Exact BigDecimal cost calculations with 12 decimal places
- Persistent request-level billing ledger with price snapshots
- Database-enforced cost consistency and organization/API key ownership
- Authenticated current-month usage aggregation across an organization's keys
- No successful billing records for rejected requests or simulated provider failures
- Separate error codes for database availability and other database-operation failures

### Database and Testing

- PostgreSQL persistence using Spring JDBC and HikariCP
- Docker Compose database environment and Flyway migrations
- Organization and API key schema with database constraints and indexes
- Isolated PostgreSQL integration testing using Testcontainers
- 55 passing automated tests covering API behavior, security, provider failures, database integrity, token estimation, and billing

## Planned Features

- Concurrency-safe budget enforcement
- Distributed request and token rate limiting
- Exact-match response caching
- Semantic caching (experimental)
- Multi-provider routing and fault tolerance
- Application metrics and observability
- Performance benchmarking
- Continuous integration and application container packaging
- Real LLM provider integration

## Technology Stack

| Technology      | Purpose                               |
| --------------- | ------------------------------------- |
| Java 25         | Programming language                  |
| Spring Boot 4   | Backend framework                     |
| Spring Security | Authentication and authorization      |
| Maven           | Build and dependency management       |
| PostgreSQL 16   | Persistent storage                    |
| Spring JDBC     | Database access                       |
| HikariCP        | Database connection pooling           |
| Flyway          | Database schema migrations            |
| Docker Compose  | Local infrastructure                  |
| Redis           | Rate limiting and caching (planned)   |
| JUnit           | Automated testing                     |
| MockMvc         | API integration testing               |
| AssertJ         | Test assertions                       |
| Testcontainers  | Isolated database integration testing |
| SLF4J           | Application logging                   |
| GitHub Actions  | Continuous integration (planned)      |

## Engineering Principles

- Correctness before optimization
- Separation of concerns
- Secure tenant isolation
- Atomic financial operations
- Reproducible performance benchmarks
- Explicit handling of failure scenarios
- Sensitive-data protection
- Automated regression testing

## Getting Started

### Prerequisites

- Java 25
- Maven
- Docker with Docker Compose
- curl, OpenSSL, and Python 3 for the local API examples

### Clone the repository

```bash
git clone https://github.com/abhinavsingh6909/GuardRail.git
cd GuardRail
```

### Start PostgreSQL

Ensure Docker is running, then execute:

```bash
docker compose up -d --wait
docker compose ps
```

PostgreSQL is exposed locally at `127.0.0.1:5433`.
The database uses a persistent Docker volume.
Flyway automatically applies database migrations when GuardRail starts.
Default database credentials are intended exclusively for local development.

### Configure administrator credentials

Generate a local administrator credential if one does not already exist:

```bash
mkdir -p "$HOME/.guardrail"
chmod 700 "$HOME/.guardrail"

if [ ! -f "$HOME/.guardrail/admin-key" ]; then
    (umask 077; openssl rand -hex 32 > "$HOME/.guardrail/admin-key")
fi

chmod 600 "$HOME/.guardrail/admin-key"
export GUARDRAIL_ADMIN_KEY="$(cat "$HOME/.guardrail/admin-key")"
```

The credential must contain 64 lowercase hexadecimal characters.
Administrator authentication is disabled when the credential is absent.
Never commit administrator credentials or raw API keys to the repository.

### Run locally

```bash
mvn -v
mvn spring-boot:run
```

Verify that Maven uses Java 25. The application listens at `http://127.0.0.1:8080`.
Keep this terminal running and execute the API examples in a second terminal.
Load the same administrator credential in that terminal:

```bash
export GUARDRAIL_ADMIN_KEY="$(cat "$HOME/.guardrail/admin-key")"
```

## API Documentation

### Endpoint Reference

| Method | Endpoint                      | Required Access |
| ------ | ----------------------------- | --------------- |
| GET    | `/api/v1/status`              | Public          |
| POST   | `/api/v1/admin/organizations` | Administrator   |
| POST   | `/api/v1/chat`                | Tenant          |
| GET    | `/api/v1/organization`        | Tenant          |
| GET    | `/api/v1/usage`               | Tenant          |
| POST   | `/api/v1/keys`                | Tenant          |
| DELETE | `/api/v1/keys/{keyId}`        | Owning tenant   |

Tenant authentication uses the `X-API-Key` header.
Administrator authentication uses the `X-Admin-Key` header.
Tenant identity is derived from authenticated credentials, not client-supplied organization IDs.

### Service Status

```bash
curl -i http://localhost:8080/api/v1/status
```

Expected response (HTTP 200):

```json
{
  "service": "GuardRail",
  "status": "UP"
}
```

The status endpoint verifies HTTP responsiveness, not dependency health.

### Organization Onboarding

An administrator creates an organization and receives its initial API key.
The following commands capture the response without printing the raw credential:

```bash
ORG_JSON=$(curl -fsS -X POST http://localhost:8080/api/v1/admin/organizations \
  -H "X-Admin-Key: $GUARDRAIL_ADMIN_KEY" \
  -H "Content-Type: application/json" \
  -d '{"name":"StudyAI","monthlyBudgetUsd":100.00}')

API_KEY=$(printf '%s' "$ORG_JSON" | python3 -c 'import json,sys; print(json.load(sys.stdin)["apiKey"])')
ORG_ID=$(printf '%s' "$ORG_JSON" | python3 -c 'import json,sys; print(json.load(sys.stdin)["organizationId"])')
unset ORG_JSON

echo "Organization ID: $ORG_ID"
```

Example response (HTTP 201; placeholder values):

```json
{
  "organizationId": "generated-uuid",
  "apiKeyId": "generated-uuid",
  "apiKey": "gr_generated-secret"
}
```

The raw API key is returned only upon issuance. Only its SHA-256 hash is persisted.
Store the issued key securely if it is needed in future sessions.
The `API_KEY` shell variable is used in the following examples.
The monthly budget is currently stored but not enforced.

### Chat Request

```bash
curl -i -X POST http://localhost:8080/api/v1/chat \
  -H "X-API-Key: $API_KEY" \
  -H "Content-Type: application/json" \
  -d '{"prompt":"Hello"}'
```

Expected response (HTTP 200):

```json
{
  "provider": "simulated",
  "response": "Simulated response for: Hello",
  "usage": {
    "inputTokens": 2,
    "outputTokens": 8,
    "costUsd": 0.000018,
    "estimated": true
  }
}
```

The simulated provider does not perform real AI inference or incur external API charges.

### Monthly Usage

```bash
curl -i http://localhost:8080/api/v1/usage \
  -H "X-API-Key: $API_KEY"
```

Example response after one successful `Hello` request for a fresh organization
using the default simulation prices (December 2026 example):

```json
{
  "month": "2026-12",
  "timezone": "UTC",
  "successfulRequests": 1,
  "inputTokens": 2,
  "outputTokens": 8,
  "costUsd": 0.000018,
  "estimated": true
}
```

Usage covers the current UTC calendar month and all API keys belonging to the
authenticated organization. A client-supplied organization ID cannot override
that identity. An organization with no ledger entries in the current month
receives zero usage; zero cost may serialize as `0E-12`.

### Organization Information

```bash
curl -i http://localhost:8080/api/v1/organization \
  -H "X-API-Key: $API_KEY"
```

Expected response (HTTP 200):

```json
{
  "organizationId": "generated-uuid",
  "name": "StudyAI",
  "monthlyBudgetUsd": 100.0
}
```

### Create an Additional API Key

```bash
KEY_JSON=$(curl -fsS -X POST http://localhost:8080/api/v1/keys \
  -H "X-API-Key: $API_KEY" \
  -H "Content-Type: application/json" \
  -d '{"label":"secondary-development-key"}')

SECONDARY_KEY=$(printf '%s' "$KEY_JSON" | python3 -c 'import json,sys; print(json.load(sys.stdin)["apiKey"])')
SECONDARY_KEY_ID=$(printf '%s' "$KEY_JSON" | python3 -c 'import json,sys; print(json.load(sys.stdin)["apiKeyId"])')
unset KEY_JSON
```

Expected: HTTP 201. The new key belongs to the authenticated organization.

### Revoke an API Key

Revoke the secondary key using the original active credential:

```bash
curl -i -X DELETE "http://localhost:8080/api/v1/keys/$SECONDARY_KEY_ID" \
  -H "X-API-Key: $API_KEY"
```

Expected: HTTP 204 No Content. Subsequent authentication using the revoked key returns HTTP 401.
A tenant attempting to revoke another organization's key receives HTTP 404.
Avoid revoking the last active key: administrator-assisted key recovery is not yet implemented.

### Request Validation

Incoming prompts must not be null, empty, or whitespace-only and must have a maximum Java string length of 4000.
The current string-length restriction is not a token limit.

### Error Handling

Example invalid request using a valid API key:

```bash
curl -i -X POST http://localhost:8080/api/v1/chat \
  -H "X-API-Key: $API_KEY" \
  -H "Content-Type: application/json" \
  -d '{"prompt":""}'
```

Expected response (HTTP 400):

```json
{
  "code": "VALIDATION_FAILED",
  "message": "Prompt must be non-blank and at most 4000 characters.",
  "requestId": "generated-uuid"
}
```

Supported application error codes:

| HTTP Status | Error Code                | Description                                      |
| ----------- | ------------------------- | ------------------------------------------------ |
| 400         | VALIDATION_FAILED         | Request validation failed                        |
| 400         | INVALID_REQUEST_BODY      | Missing or unreadable request body               |
| 400         | INVALID_PARAMETER         | Invalid request parameter                        |
| 401         | UNAUTHORIZED              | Missing, invalid, or revoked credentials         |
| 403         | FORBIDDEN                 | Insufficient permissions                         |
| 404         | RESOURCE_NOT_FOUND        | Resource missing or inaccessible                 |
| 500         | DATABASE_OPERATION_FAILED | Other database or transaction operation failed   |
| 503         | DATABASE_UNAVAILABLE      | Database resource or transient operation failure |
| 503         | PROVIDER_UNAVAILABLE      | Upstream provider unavailable                    |
| 503         | PROVIDER_RATE_LIMITED     | Upstream provider rate limited                   |
| 503         | PROVIDER_INTERRUPTED      | Provider processing interrupted                  |

### Request Correlation

Requests passing through the request ID filter receive a server-generated UUID in the `X-Request-Id` response header.
For handled errors, the same identifier appears in the response header, JSON error body, and application logs.
Client-supplied request identifiers are not trusted.

### Sensitive Data Protection

During validation testing, Spring MVC's default exception resolver was observed logging the entire rejected prompt.
GuardRail addresses this issue through centralized exception handling and controlled logging fields.

Example application log:

```text
Request rejected: code=VALIDATION_FAILED, requestId=<uuid>
```

Regression tests verify that confidential test markers are absent from captured application logs and error responses for the tested validation, malformed-body, and invalid-credential paths.
This is not a comprehensive logging or security audit.

## Authentication and Tenant Isolation

GuardRail uses stateless API key authentication through Spring Security.
API keys contain 256 bits of cryptographically secure random data encoded using URL-safe Base64 with a `gr_` prefix.
Only SHA-256 hashes are stored in PostgreSQL.
Authentication performs an indexed hash lookup and rejects revoked credentials.

Organization onboarding and initial key issuance occur within a database transaction.
Administrator and tenant permissions are separate. Endpoint authorization is deny-by-default.
Tenant resource operations use the organization identity obtained from authenticated credentials.
Cross-tenant key revocation is rejected without revealing whether the requested resource exists.

## Token Accounting and Billing

GuardRail currently estimates tokens using `ceil(UTF-8 byte length / 4)`
for the submitted prompt and simulated response. An empty string estimates
zero tokens. This is a deterministic simulation heuristic, not a model tokenizer.

Default demonstration prices (not commercial provider prices):

| Token type | USD per million tokens |
| ---------- | ---------------------: |
| Input      |               1.000000 |
| Output     |               2.000000 |

Cost is calculated using Java `BigDecimal`:

```text
costUsd = (inputTokens * inputPricePerMillion
         + outputTokens * outputPricePerMillion) / 1000000
```

Prices must be non-negative, at most 1000000 USD per million tokens, and
exactly representable at six decimal places. Costs are represented at twelve
decimal places without rounding away sub-microdollar charges.

```properties
guardrail.pricing.input-usd-per-million=1.000000
guardrail.pricing.output-usd-per-million=2.000000
```

Use `GUARDRAIL_INPUT_PRICE` and `GUARDRAIL_OUTPUT_PRICE` to override prices
before startup. Each ledger row snapshots both prices so later configuration
changes do not reinterpret historical charges.

### Request Lifecycle

1. Authenticate the API key and derive the trusted tenant principal.
2. Validate the request and estimate input tokens.
3. Invoke the simulated provider outside a database transaction.
4. Estimate output tokens and calculate the exact simulated charge.
5. Persist the billing row in a transaction using the server-generated request ID.
6. Return the simulated response and usage after the ledger write succeeds.

Rejected requests and simulated provider failures do not create successful
billing records. If the ledger operation fails, the gateway returns an error
instead of a successful chat response. No raw prompts, generated responses,
or raw API keys are stored in the billing ledger.

The unique request ID prevents duplicate ledger entries for the same internal
request ID, but does not provide client-facing HTTP retry idempotency.
A committed ledger entry may remain even if the client fails to receive the
response. Real provider charges and reconciliation are outside the current scope.
Monthly budgets are stored but not yet enforced.

## Provider Failure Simulation

GuardRail supports configurable provider behavior for deterministic, zero-cost reliability testing.

| Mode         | Behavior                         |
| ------------ | -------------------------------- |
| SUCCESS      | Returns a simulated response     |
| RATE_LIMITED | Simulates an upstream rate limit |
| UNAVAILABLE  | Simulates an upstream outage     |

Default configuration:

```properties
guardrail.provider.mode=SUCCESS
guardrail.provider.delay-ms=0
```

The artificial delay must be between 0 and 10000 milliseconds.
Simulation settings are applied at startup. Stop the running server before starting any alternative configuration below. Keep PostgreSQL running and retain the same administrator environment variable if onboarding is needed.

### Simulate a Provider Outage

```bash
mvn spring-boot:run \
  -Dspring-boot.run.arguments="--guardrail.provider.mode=UNAVAILABLE"
```

### Simulate Provider Rate Limiting

```bash
mvn spring-boot:run \
  -Dspring-boot.run.arguments="--guardrail.provider.mode=RATE_LIMITED"
```

### Simulate Provider Latency

```bash
mvn spring-boot:run \
  -Dspring-boot.run.arguments="--guardrail.provider.delay-ms=1500"
```

Use the authenticated chat endpoint from the second terminal to verify each scenario:

```bash
curl -i -X POST http://localhost:8080/api/v1/chat \
  -H "X-API-Key: $API_KEY" \
  -H "Content-Type: application/json" \
  -d '{"prompt":"Hello"}' \
  -w '\nTotal time: %{time_total}s\n'
```

Upstream failures return structured HTTP 503 responses with request correlation identifiers.
Automatic retries, upstream timeouts, circuit breakers, and provider failover are not yet implemented.

## Database Architecture

GuardRail uses PostgreSQL as its persistent data store and Spring JDBC for explicit SQL-based database access.

| Table                 | Responsibility                                                 |
| --------------------- | -------------------------------------------------------------- |
| organizations         | Organization identity and configured monthly budget            |
| api_keys              | Organization-associated API key hashes and revocation status   |
| billing_ledger        | Request-level simulated token usage, price snapshots, and cost |
| flyway_schema_history | Applied database migration history                             |

One organization can have multiple API keys. Each key belongs to exactly one organization.
The schema enforces UUID primary keys, foreign keys, unique API key hashes, SHA-256 hexadecimal hash format, and non-negative budgets.
Monthly budgets and per-million-token prices use `NUMERIC(19,6)`;
ledger costs use `NUMERIC(25,12)`. No binary floating-point arithmetic is
used by the pricing engine.

The billing ledger uses the server-generated request UUID as its primary key.
A composite foreign key ensures that the recorded API key belongs to the
recorded organization. Database checks reject negative token counts, invalid
prices and inconsistent calculated costs. An organization/creation-time
index supports tenant-specific monthly queries. Revoked API keys remain
referenced by their historical billing entries.

### Environment Configuration

| Environment Variable   | Local Default                                 |
| ---------------------- | --------------------------------------------- |
| GUARDRAIL_DB_URL       | `jdbc:postgresql://127.0.0.1:5433/guardrail`  |
| GUARDRAIL_DB_USER      | `guardrail`                                   |
| GUARDRAIL_DB_PASSWORD  | `guardrail_local_dev`                         |
| GUARDRAIL_ADMIN_KEY    | Empty (administrator authentication disabled) |
| GUARDRAIL_INPUT_PRICE  | `1.000000` USD per million input tokens       |
| GUARDRAIL_OUTPUT_PRICE | `2.000000` USD per million output tokens      |

The default database password is for local development only.

### Database Migrations

Migrations are maintained in `src/main/resources/db/migration/`.
Applied migrations must not be modified; schema changes require new versioned migrations.

- V1: organizations and API keys.
- V2: billing ledger, composite ownership constraint, cost checks, and usage index.

## Testing

Docker must be running before executing automated tests.
Database integration tests use isolated PostgreSQL containers managed by Testcontainers rather than the persistent development database.

```bash
mvn test
mvn clean verify
```

### Latest Verification Results

| Test Class                            |    Passed |
| ------------------------------------- | --------: |
| GatewayApiTest                        |       6/6 |
| GatewayErrorTest                      |       4/4 |
| ProviderFailureTest                   |       7/7 |
| DatabaseIntegrationTest               |       6/6 |
| TenantSecurityTest                    |     15/15 |
| PricingEngineTest                     |       7/7 |
| BillingIntegrationTest                |       9/9 |
| BillingProviderFailureIntegrationTest |       1/1 |
| **Total**                             | **55/55** |

| Verification                                             | Result               |
| -------------------------------------------------------- | -------------------- |
| Java version                                             | 25.0.5.1             |
| Test failures / errors / skipped                         | 0 / 0 / 0            |
| Maven clean verify                                       | BUILD SUCCESS        |
| Executable JAR packaging                                 | Successful           |
| API key hash verification                                | Passed               |
| Cross-tenant key revocation prevention                   | Passed               |
| Revoked credential rejection                             | Passed               |
| Flyway V1 and V2                                         | Successfully applied |
| Tenant-specific monthly billing                          | Passed               |
| Exact cost and price snapshot verification               | Passed               |
| Rejected requests and simulated provider failure billing | Passed               |
| Request ID matches persisted billing row                 | Passed               |

Last verified: December 16, 2026.

The test suite covers status and chat endpoints, invalid prompts, malformed JSON, request correlation, sensitive-data leakage regressions, simulated provider failures, configuration validation, thread interruption, Flyway migrations, database integrity constraints, authentication, authorization, tenant isolation, and API key lifecycle operations. Day 8 additionally verifies UTF-8 token
estimation, exact and very small decimal costs, invalid prices, large token
counts, ledger persistence, multi-key aggregation, tenant identity spoofing,
month filtering, composite ownership constraints, duplicate request IDs,
incorrect costs, and simulated provider and database-operation failure handling.

### Manual Billing Verification (December 16, 2026)

| Organization | Successful requests | Input tokens | Output tokens | Simulated cost (USD) |
| ------------ | ------------------: | -----------: | ------------: | -------------------: |
| BillingAI    |                   2 |            3 |            15 |       0.000033000000 |
| FinanceAI    |                   1 |            1 |             7 |       0.000015000000 |
| Total        |                   3 |            4 |            22 |       0.000048000000 |

HTTP usage responses matched the persisted PostgreSQL totals. All three
successful request IDs matched their ledger entries. No paid API was invoked.

## Current Limitations

- Monthly budgets are stored but not enforced; budget reservations and concurrent overspending prevention are pending.
- Token counts and prices are simulated, not actual model tokenization or real provider charges.
- The ledger records successful simulated provider usage; real-provider reconciliation and client retry idempotency are pending.
- Usage is aggregated on demand for the current UTC month; historical usage queries are not exposed through the API.
- Real LLM integration, distributed rate limiting, caching, and automatic provider failover are pending.
- Administrator authentication uses a single environment-configured credential.
- All active keys within an organization have equal permissions; granular key scopes and administrator-assisted key recovery are pending.
- Authentication throttling and production TLS are not implemented.
- Key revocation prevents subsequent authentication but does not cancel already authenticated requests.
- Simulation configuration requires a restart, and status checks do not verify dependency health.
- Comprehensive security review and production deployment configuration are pending.

## Documentation

- [Development Roadmap](ROADMAP.md)
- [Development Progress](PROGRESS.md)
- [ADR-001: Safe API Error Handling and Request Correlation](docs/decisions/ADR-001-safe-error-handling.md)
- [ADR-002: Deterministic Provider Failure Simulation](docs/decisions/ADR-002-provider-failure-simulation.md)
- [ADR-003: PostgreSQL Persistence](docs/decisions/ADR-003-postgresql-persistence.md)
- [ADR-004: API Key Authentication and Tenant Isolation](docs/decisions/ADR-004-api-key-authentication.md)
- [ADR-005: Simulated Token Accounting and Billing Ledger](docs/decisions/ADR-005-token-accounting-and-billing.md)
- [Experiment 001: Provider Latency Simulation](docs/benchmarks/001-provider-latency-simulation.md)

Architecture decisions, technical experiments, and benchmark results are maintained in `docs/`.

## Project Status

Currently under active development.

The application foundation, provider simulation, structured error handling,
PostgreSQL infrastructure, multi-tenant API key authentication, and simulated token accounting with a persistent billing ledger are implemented and tested.
The next milestone is concurrency-safe budget enforcement.

GuardRail is currently intended for local development and testing, not production use.
