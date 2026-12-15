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

### Provider Failure Simulation

- Configurable provider outages and upstream rate limiting
- Artificial provider latency injection
- Typed provider exceptions and cooperative thread interruption handling

### Database and Testing

- PostgreSQL persistence using Spring JDBC and HikariCP
- Docker Compose database environment and Flyway migrations
- Organization and API key schema with database constraints and indexes
- Isolated PostgreSQL integration testing using Testcontainers
- 36 passing automated tests covering API behavior, security, provider failures, and database integrity

## Planned Features

- Token accounting, pricing engine, and billing ledger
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
  "response": "Simulated response for: Hello"
}
```

The simulated provider does not perform real AI inference or incur external API charges.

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

| HTTP Status | Error Code            | Description                              |
| ----------- | --------------------- | ---------------------------------------- |
| 400         | VALIDATION_FAILED     | Request validation failed                |
| 400         | INVALID_REQUEST_BODY  | Missing or unreadable request body       |
| 400         | INVALID_PARAMETER     | Invalid request parameter                |
| 401         | UNAUTHORIZED          | Missing, invalid, or revoked credentials |
| 403         | FORBIDDEN             | Insufficient permissions                 |
| 404         | RESOURCE_NOT_FOUND    | Resource missing or inaccessible         |
| 503         | DATABASE_UNAVAILABLE  | Database operation failed                |
| 503         | PROVIDER_UNAVAILABLE  | Upstream provider unavailable            |
| 503         | PROVIDER_RATE_LIMITED | Upstream provider rate limited           |
| 503         | PROVIDER_INTERRUPTED  | Provider processing interrupted          |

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

| Table                 | Responsibility                                               |
| --------------------- | ------------------------------------------------------------ |
| organizations         | Organization identity and configured monthly budget          |
| api_keys              | Organization-associated API key hashes and revocation status |
| flyway_schema_history | Applied database migration history                           |

One organization can have multiple API keys. Each key belongs to exactly one organization.
The schema enforces UUID primary keys, foreign keys, unique API key hashes, SHA-256 hexadecimal hash format, and non-negative budgets.
Financial values use `NUMERIC(19,6)` rather than binary floating-point data types.

### Environment Configuration

| Environment Variable  | Local Default                                 |
| --------------------- | --------------------------------------------- |
| GUARDRAIL_DB_URL      | `jdbc:postgresql://127.0.0.1:5433/guardrail`  |
| GUARDRAIL_DB_USER     | `guardrail`                                   |
| GUARDRAIL_DB_PASSWORD | `guardrail_local_dev`                         |
| GUARDRAIL_ADMIN_KEY   | Empty (administrator authentication disabled) |

The default database password is for local development only.

### Database Migrations

Migrations are maintained in `src/main/resources/db/migration/`.
Applied migrations must not be modified; schema changes require new versioned migrations.

## Testing

Docker must be running before executing automated tests.
Database integration tests use isolated PostgreSQL containers managed by Testcontainers rather than the persistent development database.

```bash
mvn test
mvn clean verify
```

### Latest Verification Results

| Test Class              |    Passed |
| ----------------------- | --------: |
| GatewayApiTest          |       6/6 |
| GatewayErrorTest        |       4/4 |
| ProviderFailureTest     |       5/5 |
| DatabaseIntegrationTest |       6/6 |
| TenantSecurityTest      |     15/15 |
| **Total**               | **36/36** |

| Verification                           | Result        |
| -------------------------------------- | ------------- |
| Java version                           | 25.0.5.1      |
| Test failures / errors / skipped       | 0 / 0 / 0     |
| Maven clean verify                     | BUILD SUCCESS |
| Executable JAR packaging               | Successful    |
| API key hash verification              | Passed        |
| Cross-tenant key revocation prevention | Passed        |
| Revoked credential rejection           | Passed        |

Last verified: December 15, 2026.

The test suite covers status and chat endpoints, invalid prompts, malformed JSON, request correlation, sensitive-data leakage regressions, simulated provider failures, configuration validation, thread interruption, Flyway migrations, database integrity constraints, authentication, authorization, tenant isolation, and API key lifecycle operations.

## Current Limitations

- Monthly budgets are stored but not enforced; billing and token accounting are pending.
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
- [Experiment 001: Provider Latency Simulation](docs/benchmarks/001-provider-latency-simulation.md)

Architecture decisions, technical experiments, and benchmark results are maintained in `docs/`.

## Project Status

Currently under active development.

The application foundation, provider simulation, structured error handling,
PostgreSQL infrastructure, and multi-tenant API key authentication are implemented and tested.
The next milestone is token accounting and billing, followed by concurrency-safe budget enforcement.

GuardRail is currently intended for local development and testing, not production use.
