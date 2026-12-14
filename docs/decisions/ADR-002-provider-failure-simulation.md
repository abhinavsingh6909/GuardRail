# ADR-002: Deterministic Provider Failure Simulation

## Status

Accepted

## Date

2026-12-14

## Context

External LLM providers can experience outages,
rate limits, and unpredictable response latency.

Testing these conditions using real providers
introduces costs, external dependencies, and
non-deterministic behavior.

GuardRail requires a controlled environment for
reproducible failure testing.

## Decision

Implement configurable simulated provider modes
using Java enums:

- SUCCESS
- RATE_LIMITED
- UNAVAILABLE

Support artificial latency through externalized
configuration.

Validate configuration during application startup.

Represent provider failures using custom unchecked
exceptions with typed failure reasons.

Map shared upstream availability failures to
HTTP 503 responses using centralized exception handling.

Preserve thread interruption status when interrupted
during simulated provider execution.

## Alternatives Considered

1. Use real LLM APIs for failure testing.

   Rejected because of cost and unpredictable
   external service behavior.

2. Generate failures randomly.

   Rejected because tests would be more difficult
   to reproduce reliably.

3. Use arbitrary exception message strings.

   Rejected because string-based failure classification
   is fragile and may expose sensitive information.

## Consequences

Benefits:

- Deterministic failure reproduction.
- Zero-cost local reliability testing.
- Explicit provider failure classification.
- Improved automated test coverage.
- No changes required to the gateway controller
  or service layer.

Trade-offs:

- Configuration changes require a restart.
- Simulated behavior does not reproduce every
  real-world network or provider condition.
- Artificial blocking latency occupies worker
  threads in the current execution model.

## Verification

Five new automated tests verify provider failure
handling, successful responses, configuration
validation, and thread interruption behavior.

All fifteen automated tests pass.

## Limitations

This decision establishes failure simulation
infrastructure, not automatic fault tolerance.

Timeout enforcement, retries, circuit breakers,
and provider failover remain future work.
