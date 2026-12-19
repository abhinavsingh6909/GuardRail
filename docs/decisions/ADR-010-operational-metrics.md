# ADR-010: Bounded Operational Metrics

- Status: Accepted; locally verified
- Date: 2026-12-19
- Related: ADR-001 (safe errors/correlation), ADR-005 (ledger), ADR-006 (budget), ADR-007 (quota), ADR-008 (cache), ADR-009 (resilience)

## Context

GuardRail has financial accounting, auth, quotas, cache and provider resilience,
but needs operational visibility and a repeatable performance methodology.
A financial ledger cannot describe failed HTTP requests, concurrency or
client-observed latency. Operational telemetry must not create a second billing
authority or expose tenant inputs.

## Decision

Introduce a process-local `ChatMetrics` registry and `ChatMetricsFilter`.
Instrument only exact synchronous POST /api/v1/chat. The filter runs after
the request-ID filter and before security: begin before the chain and finish
in finally, including pre-controller failures. An escaping exception is
classified as 500 for this registry even if the actual container response
differs. Skip other endpoints and default error redispatch.

Use monotonic elapsed nanoseconds, fixed status/error/cache/route enums,
disjoint fixed latency buckets, actual platform vs. virtual thread classification,
and started/completed/in-flight/peak counters. Snapshot copies are immutable.
A short synchronized section makes counts coherent; no database access,
provider call, HTTP serialization or log I/O happens under the lock. No
unbounded label keys or per-request samples are retained by the registry.

Only successful HTTP 200 responses with trusted gateway metadata contribute
to cache, route and provider-attempt counters. Errors are classified from
server-defined MVC codes or fixed HTTP buckets. Pre-MVC HTTP 429 falls in
OTHER_429; unrecognized rejection codes map to a bounded fallback class.
The registry does not establish real provider attempts or charges for failures.

Expose GET /api/v1/admin/metrics via the existing administrator security role.
No tenant credentials or anonymous reads. The endpoint itself is not chat
traffic, and auth throttling continues to apply. Completion logs are debug-level
and contain server-generated request ID, status, elapsed milliseconds and
thread type only. No prompts, response strings, credential values, tenant or
IP identifiers, or arbitrary request paths are used as labels.

## Alternatives

- Micrometer/Actuator and Prometheus: useful standard integration for external
  monitoring, but requires deliberate endpoint exposure, metric configuration
  and deployment decisions. Defer an exporter rather than expose all actuator
  endpoints or imply distributed metrics are already provided.
- Persist every operational event in PostgreSQL: durable but introduces
  high-volume writes, privacy/retention burdens and unnecessary coupling to the
  financial path.
- Per-tenant/per-request labels or unbounded sample lists: rejected because
  cardinality and confidentiality risks increase with traffic.

## Verification

Six registry tests cover immutable snapshots, finite vocabulary, classification,
histogram boundaries, successful attempt counting and concurrency.
Three filter tests cover endpoint scope, exceptional completion and route
classification; two real-context integration tests verify role enforcement,
metric results and controlled logs. Full local Surefire summary: 128/128,
zero failures/errors/skipped.

The benchmark runner checks actual thread type, response status, latency
histogram cardinality, ledger totals and reservation state. It compares a
deliberately capped 16-platform-thread Tomcat pool to virtual-thread mode,
not Java thread models at identical admission capacity. Spring Boot virtual
thread configuration: https://docs.spring.io/spring-boot/reference/features/spring-application.html#features.spring-application.virtual-threads.

## Consequences and limits

Counters reset at process restart, do not aggregate across application
instances, and do not guarantee client delivery. Metrics are chat-only and
are not a full service observability stack. Server filter timing excludes
pre-filter queue wait and network delivery; client timing differs.
Successful-response counts do not cover all upstream attempts.
PostgreSQL remains the durable source of billing truth.

The registry's short synchronized updates can still introduce contention at
higher rates. Debug logging is optional and adds overhead in the measured
configuration. No production latency SLO, distributed exporter, real-provider
monitoring, or comprehensive sensitive-data audit is claimed.
