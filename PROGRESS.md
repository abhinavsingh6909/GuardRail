# GuardRail - Development Progress

## Current Status

- Start date: 2026-12-09
- Current development day: 3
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

- [x] Configure validation dependencies
- [x] Create request and response DTOs
- [x] Define LLM provider interface
- [x] Implement simulated LLM provider
- [x] Implement gateway service
- [x] Implement POST chat endpoint
- [x] Restrict server to local connections
- [x] Verify six manual API tests
- [x] Implement six automated API tests
- [x] Verify Maven clean build
- [x] Commit and push Day 3 implementation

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

## Known Limitations

- No real LLM provider integration.
- No authentication or tenant isolation.
- No PostgreSQL or Redis integration.
- No budget enforcement or rate limiting.
- Default API errors lack application-specific codes.
- Validation errors can expose rejected input in logs.
- Prompt length is limited by string length, not tokens.
- Mockito dynamically attaches a Java agent.
- MockMvc tests do not exercise real network connections.

## Next Development Session

Day 4 - Error handling and safe logging.

- Introduce structured API error responses.
- Implement centralized exception handling.
- Prevent sensitive prompt content from entering logs.
- Introduce request correlation identifiers.
- Extend automated tests for error responses.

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
