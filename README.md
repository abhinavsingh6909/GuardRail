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
- Ten automated API integration tests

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

## Technology Stack

| Technology     | Purpose                                  |
| -------------- | ---------------------------------------- |
| Java 25        | Programming language                     |
| Spring Boot 4  | Backend framework                        |
| Maven          | Build and dependency management          |
| PostgreSQL     | Persistent storage and billing (planned) |
| Redis          | Rate limiting and caching (planned)      |
| Docker Compose | Local infrastructure (planned)           |
| JUnit          | Automated testing                        |
| MockMvc        | API integration testing                  |
| AssertJ        | Test assertions                          |
| SLF4J          | Application logging                      |
| GitHub Actions | Continuous integration (planned)         |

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

### Clone the repository

```bash
git clone https://github.com/abhinavsingh6909/GuardRail.git
cd GuardRail
```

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

| HTTP Status | Error Code           | Description                        |
| ----------- | -------------------- | ---------------------------------- |
| 400         | VALIDATION_FAILED    | Request validation failed          |
| 400         | INVALID_REQUEST_BODY | Missing or unreadable request body |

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

## Testing

### Run automated tests

```bash
mvn test
```

### Verify and package the application

```bash
mvn clean verify
```

### Latest Verification Results

| Verification                | Result        |
| --------------------------- | ------------- |
| Automated integration tests | 10/10 passed  |
| Day 4 manual API tests      | 5/5 passed    |
| Test failures               | 0             |
| Test errors                 | 0             |
| Skipped tests               | 0             |
| Maven clean verify          | BUILD SUCCESS |

Last verified: December 13, 2026.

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

## Documentation

- [Development Roadmap](ROADMAP.md)
- [Development Progress](PROGRESS.md)
- [ADR-001: Safe API Error Handling and Request Correlation](docs/decisions/ADR-001-safe-error-handling.md)

Architecture decisions, technical experiments, and
performance benchmark results are maintained in `docs/`.

## Project Status

Currently under active development.

The initial simulated gateway, request validation,
structured error handling, request correlation,
and automated testing foundation are implemented.

Database integration, authentication, budget enforcement,
distributed rate limiting, caching, and provider failover
are planned for subsequent development phases.

The application is currently intended for local development
and testing, not production use.
