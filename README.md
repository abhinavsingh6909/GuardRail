# GuardRail

A cost-aware, multi-tenant AI API gateway designed
to control, monitor, and optimize LLM API usage.

## Overview

Applications relying on external LLM providers face
several infrastructure challenges:

- Unpredictable API spending
- Concurrent requests exceeding budget limits
- Provider rate limits and outages
- Redundant requests increasing cost and latency
- Limited visibility into token consumption

GuardRail aims to address these challenges through
a centralized gateway between client applications
and LLM providers.

## Planned Features

- Multi-tenant API key authentication
- Concurrency-safe budget enforcement
- Token usage and billing ledger
- Distributed request and token rate limiting
- Exact-match response caching
- Semantic caching (experimental)
- Multi-provider routing and fault tolerance
- Application metrics and observability
- Automated testing and performance benchmarks

## Technology Stack

| Technology     | Purpose                         |
| -------------- | ------------------------------- |
| Java 25        | Programming language            |
| Spring Boot 4  | Backend framework               |
| Maven          | Build and dependency management |
| PostgreSQL     | Persistent storage and billing  |
| Redis          | Rate limiting and caching       |
| Docker Compose | Local infrastructure            |
| GitHub Actions | Continuous integration          |

## Engineering Principles

- Correctness before optimization
- Secure tenant isolation
- Atomic financial operations
- Reproducible performance benchmarks
- Explicit handling of failure scenarios
- Automated testing

## Project Status

Currently under active development.

Implemented:

- Spring Boot application foundation
- Embedded HTTP server
- Versioned REST status endpoint
- JSON response serialization
- Manual HTTP request verification

See [ROADMAP.md](ROADMAP.md) for planned milestones
and [PROGRESS.md](PROGRESS.md) for implementation status.

## Documentation

Architecture decisions, technical experiments,
and benchmark results will be documented in `docs/`.

## Project Status

Currently under active development.

Implemented:

- Spring Boot application foundation
- GET /api/v1/status endpoint
- POST /api/v1/chat endpoint
- Request and response DTOs using Java records
- Declarative request validation
- Provider abstraction and simulated LLM provider
- Service layer with constructor dependency injection
- Six automated API integration tests

See [ROADMAP.md](ROADMAP.md) for planned milestones
and [PROGRESS.md](PROGRESS.md) for implementation status.

## Getting Started

### Send a chat request

```bash
curl -X POST http://localhost:8080/api/v1/chat \
-H "Content-Type: application/json" \
-d '{"prompt":"Hello"}'
```

Example response:

```json
{
  "provider": "simulated",
  "response": "Simulated response for: Hello"
}
```

The current provider is simulated and does not
generate real AI responses or incur API charges.

### Run automated tests

```bash
mvn test
```

Current test suite covers successful requests,
invalid prompts, malformed JSON, oversized input,
and status endpoint regression testing.

### Prerequisites

- Java 25
- Maven

### Run locally

```bash
mvn spring-boot:run
```

### Verify the application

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
