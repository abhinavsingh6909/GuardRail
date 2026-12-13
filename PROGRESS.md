# GuardRail - Development Progress

## Current Status

- Start date: 2026-12-09
- Current development day: 4
- Current phase: Application foundation
- Application status: Running locally

## Development Environment

| Component      | Configuration        |
| -------------- | -------------------- |
| Architecture   | Apple Silicon ARM64  |
| Java           | Temurin 25.0.5.1 LTS |
| Maven          | 3.10.0               |
| Git            | 2.50.1               |
| GitHub CLI     | 2.106.1              |
| IDE            | Visual Studio Code   |
| Docker         | 29.8.1               |
| Docker Compose | 5.5.1                |

## Completed

- [x] Verify development environment
- [x] Configure Java 25 for current terminal session
- [x] Verify Maven uses Java 25
- [x] Install and authenticate GitHub CLI
- [x] Configure VS Code terminal command
- [x] Verify Docker engine
- [x] Create local project directory
- [x] Clone existing GitHub repository
- [x] Verify remote repository and main branch

## Current Tasks

- [x] Create standardized API error DTO
- [x] Implement request ID filter
- [x] Implement MDC context management
- [x] Implement centralized exception handling
- [x] Prevent raw prompt logging in tested error paths
- [x] Verify five manual API tests
- [x] Implement four new automated tests
- [x] Verify all ten automated tests pass
- [x] Verify Maven clean build
- [x] Commit and push Day 4 implementation

## Implemented Features

- Spring Boot application foundation
- GET /api/v1/status
- POST /api/v1/chat
- JSON serialization and deserialization
- Declarative prompt validation
- Provider abstraction
- Simulated LLM provider
- Constructor dependency injection
- Automated MockMvc integration tests
- Standardized API error responses
- Server-generated UUID request identifiers
- Request correlation using MDC
- Centralized validation exception handling
- Safe logging for tested input-error paths
- Security regression tests using OutputCaptureExtension

## Architecture Decisions

- Java 25 LTS selected as the language runtime.
- Spring Boot selected as the backend framework.
- A modular monolith will be used initially.
- PostgreSQL will store persistent business data.
- Redis will support distributed rate limiting and caching.
- Simulated LLM providers will support zero-cost testing.
- Java records for request and response DTOs.
- Declarative validation using Jakarta Validation.
- Provider interface to reduce implementation coupling.
- Constructor injection for required dependencies.
- MockMvc for automated MVC integration testing.
- Local-only HTTP binding until authentication exists.
- Centralized exception handling using RestControllerAdvice.
- Stable application-specific error codes.
- Server-generated UUIDs for request correlation.
- Servlet filters for request context initialization.
- MDC cleanup and restoration using finally.
- Controlled logging fields instead of raw exception contents.
- Automated verification of sensitive-data protection.

## Known Limitations

- No real LLM provider integration.
- No authentication or tenant isolation.
- No PostgreSQL or Redis integration.
- No budget enforcement or rate limiting.
- Only validation and malformed-body errors have
  standardized application-specific responses.
- MDC context does not automatically propagate
  across asynchronous execution.
- Mockito dynamically attaches a Java agent.
- Comprehensive logging and security audit pending.

## Next Development Session

Day 5 - Provider failure simulation.

- Simulate controlled provider failures.
- Simulate provider response latency.
- Introduce provider-specific exceptions.
- Map provider failures to appropriate HTTP responses.
- Extend automated failure-handling tests.

## Development Log

### Day 1 - 2026-12-09

Development environment verified and existing GitHub
repository cloned. Initial project documentation and
repository configuration are in progress.

### Day 2 - 2026-12-10

Initialized the Maven-based Spring Boot application.

Implemented GET /api/v1/status using Spring MVC.
Verified JSON serialization and default error handling.

Manual verification results:

- Valid GET request: HTTP 200
- Unknown endpoint: HTTP 404
- Unsupported POST request: HTTP 405

All three manual API checks passed.

No paid services were used.

### Day 3 - 2026-12-12

Implemented the initial simulated LLM gateway.

Introduced request and response records, declarative
validation, provider abstraction, service layer,
and constructor dependency injection.

Verification:

- Manual API tests: 6/6 passed.
- Automated tests: 6/6 passed.
- Maven clean verify: BUILD SUCCESS.
- Executable JAR generated successfully.

Identified sensitive-input logging as a potential
security concern during validation failure testing.

No paid services were used.

### Day 4 - 2026-12-13

Implemented centralized API exception handling,
server-generated request IDs, MDC context management,
and safe logging for input-related failures.

Resolved the sensitive-prompt logging concern
identified during Day 3 validation testing.

Verification:

- Manual API tests: 5/5 passed.
- Automated tests: 10/10 passed.
- Maven clean verify: BUILD SUCCESS.
- Request IDs match across response headers,
  error bodies, and application logs.
- Confidential test markers absent from tested
  error responses and captured console logs.

No paid services were used.
