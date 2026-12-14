# Experiment 001: Provider Latency Simulation

## Date

2026-12-14

## Objective

Verify that GuardRail can introduce controlled
artificial provider latency.

## Environment

- Apple MacBook Air M4
- 16 GB RAM
- Java 25
- Spring Boot 4.0.10
- Local HTTP server
- Simulated LLM provider
- curl HTTP client

## Methodology

Send the same chat request under two configurations:

1. Artificial provider delay of 0 ms.
2. Artificial provider delay of 1500 ms.

Measure total HTTP response time using curl.

One observation was recorded per configuration.

## Results

| Configuration            | Total Response Time |
| ------------------------ | ------------------- |
| No artificial delay      | 70.960 ms           |
| 1500 ms artificial delay | 1593.852 ms         |
| Observed difference      | 1522.892 ms         |

## Analysis

The observed increase in response time is consistent
with the configured artificial provider delay.

Total response time includes HTTP processing,
serialization, deserialization, server initialization,
and operating-system scheduling.

## Limitations

- Single observation per configuration.
- No controlled warm-up period.
- No concurrent traffic.
- No percentile measurements.
- No real external provider communication.

These results verify simulation functionality and
must not be interpreted as production performance
benchmarks.

## Conclusion

GuardRail can reproduce controlled provider latency
without calling external LLM APIs.

This provides a foundation for future concurrency,
timeout, circuit breaker, and failover experiments.
