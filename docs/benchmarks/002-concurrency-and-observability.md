# Experiment 002: Local Concurrency and Observability

- Date: 2026-12-19
- Status: Local developer experiment verified from terminal and PostgreSQL output
- Runner: [scripts/day13-demo.py](../../scripts/day13-demo.py)
- Prerequisite committed checkpoint: `4d0a7b2` (Day 12); Day 13 implementation applied locally
- No paid API calls

## Question

With a simulated I/O-bound provider, how do the configured platform and virtual
thread modes behave under the same concurrent HTTP workload, and do operational
metrics agree with financial accounting?

## Configuration

| Setting | Value |
| --- | --- |
| Development machine | Previously recorded Apple Silicon MacBook Air M4, 16 GB RAM |
| Runtime | Java 25 development setup, Spring Boot 4.0.10 |
| Infrastructure | Local PostgreSQL 16 and Redis 7 with Docker Compose |
| Application | One app instance at a time, localhost port 8080 |
| JVM heap limit | 384 MiB |
| Workload | Same Hello prompt, cache and failover disabled |
| Provider | Simulated SUCCESS with 100 ms delay |
| Measured requests per mode | 120 |
| Client worker count | 48 |
| Sequential warm-up per mode | 16 (excluded from measured HTTP latency and throughput) |
| Platform request pool | Max 16, min spare 8 |
| Virtual request mode | Spring Boot virtual threads enabled; platform pool cap does not apply |
| Hikari connection pool | Max 10 |
| Order | Platform first, virtual second |
| Log level | Debug for completion filter in both modes |
| Price | USD 1 per million input tokens, USD 2 per million output tokens; simulated |

The raw machine settings, JVM version, JAR SHA-256, individual client samples
and metric deltas are written by the runner to `target/day13-performance.json`.
That raw report was not supplied here; this record transcribes the developer's
actual terminal output. Hardware/runtime information is from the prior project
development environment and was not re-read from the raw Day 13 report.

## Reproduce

From the repo root with Docker Desktop running and no previous application
listening on port 8080:

```bash
docker compose up -d --wait
mvn clean verify
# Set the existing admin key without printing it.
export GUARDRAIL_ADMIN_KEY="$(cat "$HOME/.guardrail/day7-admin-key")"
python3 -u scripts/day13-demo.py
```

The runner launches two owned JVMs sequentially, waits for status, onboards
fresh organizations, warms up, collects pre/post metric snapshots and measures
full client HTTP duration per request. Throughput is successful measured
responses divided by total measured wall-clock duration. P95 is nearest-rank
p95 of individual client durations, not derived from the server histogram.
The filter's mean is the total nanosecond delta divided by the number
of measured requests. Completion logging is enabled in both configurations.
Separate probes check rejection, metrics access, correlation and sensitive
data; these are outside the measured workload.

## Observed results

| Metric | Platform mode | Virtual mode |
| --- | ---: | ---: |
| Successful measured HTTP requests | 120 | 120 |
| Throughput (req/s) | 117.15 | 197.70 |
| Median HTTP latency (ms) | 344.83 | 188.73 |
| P95 HTTP latency (ms) | 416.78 | 265.07 |
| Mean server filter latency (ms) | 124.65 | 198.80 |
| Peak in-flight (since startup) | 16 | 48 |
| Actual virtual-thread requests | 0 | 120 |
| Settled calls (measured + warm-up) | 136 | 136 |
| Simulated cost USD | 0.002448 | 0.002448 |
| Pending reservation USD | 0 | 0 |

Relative to the configured platform baseline:

- Throughput: +68.8% (1.69x).
- Median HTTP latency: -45.3%.
- P95 HTTP latency: -36.4%.
- Mean server filter latency: +59.5%.
- Peak observed in-flight requests: 16 to 48.

The client latency and filter latency populations are measured at different
boundaries: the filter does not include queue wait before the request enters
the servlet chain or delivery to the client. With a 16-thread baseline and 48
clients, queueing may account for some of the observed benefit of admitting
more work at once. Higher internal latency is compatible with competing
database connection/organization locks and greater concurrency, but those
wait times were not separately measured.

## Correctness evidence

The script returned:

- Metrics / ledger agreement: PASS
- Administrator-only access: PASS
- Request ID correlation: PASS
- Sensitive-log check: PASS
- OBSERVABILITY & PERFORMANCE EXPERIMENT PASSED

The developer independently queried PostgreSQL:

| Organization | Settled calls | Simulated cost USD |
| --- | ---: | ---: |
| Day13Platform-9ef8a7e7 | 136 | 0.002448000000 |
| Day13PlatformProbe-5e2df872 | 0 | 0 |
| Day13Virtual-bc2304b0 | 136 | 0.002448000000 |
| Day13VirtualProbe-3044cee4 | 0 | 0 |
| Total | 272 | 0.004896000000 |

The separate RESERVED-reservation query returned zero rows. Warm-up accounted
for 32 successful calls; both measured workloads accounted for 240.
The separate budget-denied probes incurred no settled charge.
Full Surefire XML aggregate: 128 tests, zero failures, errors, or skips.

## Limitations

One run per mode, platform first, small synthetic workload and local client
and infrastructure. The virtual-thread mode admits up to the 48 offered
client workers, while the platform configuration uses a deliberately
bounded 16-thread pool. This is a comparison of configurations, not an
isolated demonstration of virtual threads outperforming an equally sized
platform pool. More concurrency may increase DB contention, CPU overhead,
memory, or throttling pressure. Warm-up, JVM compilation, OS scheduling,
logging and background load can influence the numbers. No resource
profiling, statistically repeated trials, long-duration capacity test,
real LLM integration, or production throughput guarantee.

A follow-up experiment should compare platform baselines at different pool
sizes, alternate mode order, repeat trials, vary client concurrency, and
instrument queue/connection/lock waits and resource utilization. Keep
financial and security invariants enabled during all comparisons.
