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

See [ROADMAP.md](ROADMAP.md) for planned milestones
and [PROGRESS.md](PROGRESS.md) for implementation status.

## Documentation

Architecture decisions, technical experiments,
and benchmark results will be documented in `docs/`.

## Getting Started

Installation and usage instructions will be added
when the initial gateway implementation is ready.
