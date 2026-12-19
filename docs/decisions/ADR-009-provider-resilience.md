# ADR-009: Simulation-Only Provider Resilience

- Status: Accepted; local correctness experiment verified
- Date: 2026-12-19
- Related: ADR-002 (provider simulation), ADR-005 (billing), ADR-006 (budget), ADR-007 (rate limiting), ADR-008 (cache)

## Context

Slow and unavailable providers can increase latency, waste resources, and
cause repeated failures. GuardRail needs bounded failure handling without
weakening authentication, tenant quotas, or financial accounting.
Real-provider integration is not implemented. In contrast to the deterministic
simulation, a real provider may have charged for an ambiguous or timed-out
request; blindly retrying it is financially unsafe.

## Decision

Add an opt-in `ResilientLlmProvider` using two independently configured
`SimulatedLlmProvider` slots. Keep the direct provider as the default and
introduce no new Maven dependency or database migration.

### Routing policy

- A healthy primary is preferred. A definite non-chargeable simulated
  UNAVAILABLE or RATE_LIMITED rejection permits at most one fallback attempt.
- An open primary circuit (including an already occupied half-open probe)
  permits an eligible fallback without executing the primary.
- A timeout, interruption, capacity exhaustion, or unexpected error is not
  automatically retried or failed over for the same request.
- Both slots have independent circuit breakers. If both are unavailable,
  return a structured error instead of looping.
- Successful results carry the true winning provider identity (simulated or
  simulated-fallback), number of attempted slots and primary outcome.
- The router deliberately returns no cache namespace. Routed requests
  bypass response caching because the actual provider is not known before
  routing. The direct Day 11 cache path remains unchanged.

### Circuit breaker

Each slot has a process-local circuit with synchronized state transitions,
using monotonic time and a generation number. No lock spans execution.

| State | Admission behavior | Transition |
| --- | --- | --- |
| CLOSED | Permit attempts | Threshold of consecutive observed failures opens circuit |
| OPEN | Reject until cooldown elapses | First eligible request admits one HALF_OPEN probe |
| HALF_OPEN | Permit only the already admitted probe | Success closes; failure/inconclusive probe reopens |

Explicit rejections and timeouts count as failures. A successful completion
resets the failure count; neutral outcomes do not count toward it. Completion
from an older generation is ignored so an old in-flight request cannot
overwrite newer circuit state. The cooldown is a local duration, not a
distributed health guarantee.

### Bounded execution

Use a fixed ThreadPoolExecutor whose worker count and ArrayBlockingQueue
capacity each use the configured worker limit. Each attempt waits with
FutureTask.get(timeout), including queue time. On timeout or caller
interruption request cancellation, interrupt the worker where possible,
and remove a cancelled waiting task from the queue. Preserve the caller's
interruption status. Rejected execution maps to HTTP 503
PROVIDER_CAPACITY_EXHAUSTED. Timeout maps to HTTP 504 PROVIDER_TIMEOUT;
unavailable circuit maps to HTTP 503 PROVIDER_CIRCUIT_OPEN.

A request with two eligible attempts may wait up to twice the configured
attempt timeout, plus gateway/database overhead. A local task cancellation
is cooperative, not an end-to-end deadline or guaranteed real-provider
cancellation. A queue wait timeout is conservatively counted as failure.
The bean owns its worker lifecycle and cancels queued work on shutdown.

### Integration with financial correctness

Authenticate, validate and admit the tenant quota before routing. The maximum
successful output-byte bound across both slots determines the conservative
reservation and quota cost. Both slots use the same simulated price schedule.
One reservation belongs to one request ID; the successful winning result
settles it once and inserts one billing ledger row bearing the actual provider
identity. An unsuccessful request attempts to release its pending reservation.
No database transaction or organization lock is held during provider work.

Only simulation-defined non-chargeable rejections permit same-request fallback.
Failed simulated attempts do not create ledger charges. A timeout cannot
establish a real upstream charge outcome; real adapters will require
provider-specific pricing, explicit idempotency and charge reconciliation
before applying any cross-provider failover policy.

## Alternatives and trade-offs

| Alternative | Decision |
| --- | --- |
| Retry the same unavailable provider | Rejected; repeated work and ambiguous charge risk |
| Always fallback after timeout | Rejected; uncertain outcome may create duplicate billing |
| Unlimited threads or task queues | Rejected; overload could consume unbounded resources |
| Distributed circuit state | Deferred; local isolation is enough for deterministic initial simulation |
| Share the direct cache namespace with the router | Rejected; provider identity is unknown at lookup |
| Add a resilience library immediately | Deferred; small explicit local state machine is inspectable and tested |

Circuit state is shared among tenants within one process, independent across
application instances, and reset on restart. Fixed-mode simulators do not
recover dynamically without configuration change; the unit test uses a
controlled provider that can recover. There is no real provider integration,
automatic retry, cross-instance circuit coordination, per-tenant circuit
policy, real upstream cancellation guarantee, or persistent route metrics.

## Verification

December 19, 2026, local Apple Silicon MacBook. Maven clean verify reported
BUILD SUCCESS, JAR packaging completed and total build time 31.311 s.
19 new tests (4 circuit tests, 12 router tests and 3 authenticated
integration tests), with 117 executed in the full suite. Aggregated Surefire
XML reports confirmed zero failures, zero errors and zero skipped.

The reproducible script runs three independent application configurations
sequentially on port 8080 with fresh tenants and shared local PostgreSQL/Redis.

| Case | Observed outcome | Settled | Released | Pending |
| --- | --- | ---: | ---: | ---: |
| Primary unavailable, fallback healthy | 5/5 HTTP 200, 2 primary rejections, 3 circuit skips | 5 | 0 | 0 |
| Primary timeout then new request | HTTP 504 followed by HTTP 200 via fallback | 1 | 1 | 0 |
| Both unavailable | 2 HTTP 503 | 0 | 2 | 0 |

For the outage scenario (250 ms injected primary delay, threshold two,
60-second cooldown), median HTTP latency was 285.41 ms for the two
attempted-primary requests versus 12.14 ms for the three circuit-skip
requests. The 250 ms attempt-timeout scenario returned the first HTTP 504
in 290.38 ms including gateway overhead. PostgreSQL independently showed
six simulated-fallback ledger rows with total cost USD 0.000108000000,
three RELEASED reservations and no RESERVED rows. Failed simulated
requests incurred no settled charge.

No real API calls. The latency measurement is a small local correctness
experiment using artificial delay, not a production performance benchmark.

## Consequences

The gateway can preserve service for eligible simulated outages while
avoiding repeated work against open circuits. Financial safety remains
a first-class design constraint. The next milestone is observability and
reproducible load/performance tests, followed by release hardening.
