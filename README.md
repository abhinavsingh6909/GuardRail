# GuardRail

A cost-aware, multi-tenant AI API gateway designed to control,
monitor, and optimize LLM API usage.

## Overview

Applications relying on external LLM providers face several
infrastructure challenges:

- Unpredictable API spending
- Concurrent requests exceeding budget limits
- Provider rate limits and outages
- Redundant requests increasing cost and latency
- Limited visibility into token consumption

GuardRail aims to address these challenges through a centralized
gateway between client applications and LLM providers.

## Implemented Features

- Spring Boot application foundation
- Embedded HTTP server
- Versioned REST API endpoints
- JSON serialization and deserialization
- Request and response DTOs using Java records
- Declarative request validation
- Provider abstraction and simulated LLM provider
- Service layer with constructor dependency injection
- Standardized API error responses
- Centralized exception handling
- Server-generated UUID request identifiers
- Request correlation using MDC
- Safe logging for validation and malformed-body errors
- Twenty-one automated tests covering API behavior,
  security regressions, provider failures, and database integrity
- Configurable provider failure simulation
- Artificial provider latency injection
- Typed provider exceptions
- Centralized upstream failure handling
- Cooperative thread interruption handling
- PostgreSQL persistence infrastructure
- Docker Compose database environment
- Flyway version-controlled database migrations
- Organization and API key database schema
- Database constraints and indexed API key hashes
- HikariCP database connection pooling
- Isolated PostgreSQL integration testing using Testcontainers

## Planned Features

- Multi-tenant API key authentication
- Concurrency-safe budget enforcement
- Token usage and billing ledger
- Distributed request and token rate limiting
- Exact-match response caching
- Semantic caching (experimental)
- Multi-provider routing and fault tolerance
- Application metrics and observability
- Performance benchmarking
- Continuous integration

| Technology     | Purpose                               |
| -------------- | ------------------------------------- |
| Java 25        | Programming language                  |
| Spring Boot 4  | Backend framework                     |
| Maven          | Build and dependency management       |
| PostgreSQL 16  | Persistent storage                    |
| Spring JDBC    | Database access                       |
| HikariCP       | Database connection pooling           |
| Flyway         | Database schema migrations            |
| Docker Compose | Local infrastructure                  |
| Redis          | Rate limiting and caching (planned)   |
| JUnit          | Automated testing                     |
| MockMvc        | API integration testing               |
| AssertJ        | Test assertions                       |
| Testcontainers | Isolated database integration testing |
| SLF4J          | Application logging                   |
| GitHub Actions | Continuous integration (planned)      |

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

### Clone the repository

```bash
git clone https://github.com/abhinavsingh6909/GuardRail.git
cd GuardRail
```

### Start PostgreSQL

```bash
docker compose up -d --wait
```

PostgreSQL is exposed locally on port 5433.

The database uses a persistent Docker volume.
Flyway automatically applies database migrations
when GuardRail starts.

Default database credentials are intended exclusively
for local development.

### Run locally

```bash
mvn spring-boot:run
```

The application runs locally at http://localhost:8080.

## API Documentation

### Service Status

GET /api/v1/status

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

The status endpoint verifies HTTP responsiveness.
Dependency health checks are not yet implemented.

### Chat Request

POST /api/v1/chat

```bash
curl -i -X POST http://localhost:8080/api/v1/chat \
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

The current provider is simulated and does not generate
real AI responses or incur API charges.

### Request Validation

Incoming prompts must:

- Not be null, empty, or whitespace-only.
- Have a maximum Java string length of 4000.

The current string-length restriction is not a token limit.

### Error Handling

Invalid requests return structured error responses.

Example invalid request:

```bash
curl -i -X POST http://localhost:8080/api/v1/chat \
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

| HTTP Status | Error Code            | Description                        |
| ----------- | --------------------- | ---------------------------------- |
| 400         | VALIDATION_FAILED     | Request validation failed          |
| 400         | INVALID_REQUEST_BODY  | Missing or unreadable request body |
| 503         | PROVIDER_UNAVAILABLE  | Upstream provider unavailable      |
| 503         | PROVIDER_RATE_LIMITED | Upstream provider rate limited     |
| 503         | PROVIDER_INTERRUPTED  | Provider processing interrupted    |

### Request Correlation

API requests passing through the request ID filter receive
a server-generated UUID in the X-Request-Id response header.

For handled errors, the same identifier appears in the
response header, JSON error body, and application logs.

Client-supplied request identifiers are not trusted.

### Sensitive Data Protection

During validation testing, the default exception resolver
was observed logging the entire rejected prompt.

GuardRail addresses this issue through centralized exception
handling and controlled logging fields.

Instead of logging raw rejected prompts, the application logs:

- Application error code
- Server-generated request identifier

Example application log:

```text
Request rejected: code=VALIDATION_FAILED, requestId=<uuid>
```

Automated regression tests verify that confidential test
markers are absent from captured console logs and error
responses for the tested validation and malformed-body paths.

## Provider Failure Simulation

GuardRail supports configurable provider behavior
for deterministic, zero-cost reliability testing.

### Simulation Modes

| Mode         | Behavior                         |
| ------------ | -------------------------------- |
| SUCCESS      | Returns a simulated response     |
| RATE_LIMITED | Simulates an upstream rate limit |
| UNAVAILABLE  | Simulates an upstream outage     |

### Configuration

```properties
guardrail.provider.mode=SUCCESS
guardrail.provider.delay-ms=0
```

The artificial delay must be between 0 and 10000
milliseconds.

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

Provider failures return structured HTTP 503
responses with request correlation identifiers.

Simulation settings are applied at application startup.

Automatic retries, timeouts, circuit breakers,
and provider failover are not yet implemented.

## Database Architecture

GuardRail uses PostgreSQL as its persistent data store
and Spring JDBC for explicit SQL-based database access.

### Database Tables

| Table                 | Responsibility                           |
| --------------------- | ---------------------------------------- |
| organizations         | Organization identity and monthly budget |
| api_keys              | Organization-associated API key hashes   |
| flyway_schema_history | Applied database migration history       |

The schema enforces:

- UUID primary keys.
- Foreign-key relationships.
- Unique API key hashes.
- SHA-256 hexadecimal hash format.
- Non-negative financial budgets.
- Indexed organization and API key lookups.

Financial values use NUMERIC(19,6) rather than
binary floating-point data types.

The API key schema stores hashes instead of raw keys.
Key generation and authentication are pending.

### Database Configuration

| Environment Variable  | Local Default                              |
| --------------------- | ------------------------------------------ |
| GUARDRAIL_DB_URL      | jdbc:postgresql://127.0.0.1:5433/guardrail |
| GUARDRAIL_DB_USER     | guardrail                                  |
| GUARDRAIL_DB_PASSWORD | guardrail_local_dev                        |

The default password is for local development only.

### Database Migrations

Database migrations are maintained in:

`src/main/resources/db/migration/`

Applied migrations must not be modified.
Schema changes require new versioned migrations.

## Testing

### Run automated tests

```bash
mvn test
```

### Verify and package the application

```bash
mvn clean verify
```

Docker must be running before executing automated tests.

Database integration tests use isolated PostgreSQL
containers managed by Testcontainers rather than
the persistent development database.

| Verification                      | Result               |
| --------------------------------- | -------------------- |
| Automated tests                   | 21/21 passed         |
| Database integration tests        | 6/6 passed           |
| Manual endpoint regression checks | 2/2 passed           |
| Flyway migration                  | Successfully applied |
| PostgreSQL container              | Healthy              |
| Test failures                     | 0                    |
| Test errors                       | 0                    |
| Skipped tests                     | 0                    |
| Maven clean verify                | BUILD SUCCESS        |

Last verified: December 15, 2026.

The current automated test suite covers:

- Status endpoint regression testing
- Successful chat requests
- Blank and missing prompts
- Oversized prompts
- Malformed JSON
- Structured error responses
- Server-generated request identifiers
- Request ID consistency
- Sensitive-data leakage regression testing
- Provider unavailability
- Upstream provider rate limiting
- Invalid provider configuration
- Thread interruption handling

## Documentation

- [Development Roadmap](ROADMAP.md)
- [Development Progress](PROGRESS.md)
- [ADR-001: Safe API Error Handling and Request Correlation](docs/decisions/ADR-001-safe-error-handling.md)
- [ADR-002: Deterministic Provider Failure Simulation](docs/decisions/ADR-002-provider-failure-simulation.md)
- [Experiment 001: Provider Latency Simulation](docs/benchmarks/001-provider-latency-simulation.md)
- [ADR-003: PostgreSQL Persistence](docs/decisions/ADR-003-postgresql-persistence.md)

Architecture decisions, technical experiments, and
performance benchmark results are maintained in `docs/`.

## Project Status

Currently under active development.

The application foundation, simulated provider,
request validation, safe error handling, request
correlation, provider failure simulation, and
PostgreSQL database infrastructure are implemented.

Multi-tenant authentication, token accounting,
budget enforcement, distributed rate limiting,
caching, and provider failover remain under development.

The application is intended for local development
and testing, not production use.
