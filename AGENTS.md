# GuardRail - Development Guidelines

## Project Objective

Build a reliable, cost-aware AI API gateway that
demonstrates practical backend engineering,
distributed systems, concurrency, security,
database design, and performance optimization.

## Development Workflow

- Follow an incremental development approach.
- Implement one clearly defined feature at a time.
- The developer writes and reviews code manually.
- Provide file-by-file implementation guidance.
- Explain unfamiliar concepts before implementation.
- Avoid unnecessary complexity and dependencies.
- Do not assume a feature works without verification.

## Technical Explanations

For significant implementation decisions, explain:

1. What problem is being solved?
2. How does the implementation work?
3. Why was this approach selected?
4. What alternatives were considered?
5. What are the trade-offs?
6. What failure scenarios must be handled?
7. How can correctness be verified?

## Engineering Standards

- Use Java 25 and Maven.
- Use a modular monolithic architecture initially.
- Follow clear separation of responsibilities.
- Protect secrets and sensitive configuration.
- Enforce tenant isolation.
- Use precise decimal arithmetic for financial data.
- Design explicitly for concurrent requests.
- Avoid holding database locks during external calls.
- Define timeouts for external dependencies.
- Write tests for important business invariants.

## Cost Constraints

Development and testing must remain free.

Use simulated LLM providers for integration tests,
failure experiments, and performance benchmarks.

Do not introduce paid services without approval.

## Performance Standards

- Never fabricate benchmark results.
- Document hardware and workload configurations.
- Distinguish simulated traffic from real usage.
- Record limitations alongside measured results.
- Prioritize correctness before optimization.

## Session Continuity

Before starting a new development session:

1. Read README.md.
2. Read ROADMAP.md.
3. Read PROGRESS.md.
4. Review relevant architecture decisions.
5. Inspect the current implementation.

At the end of a session:

1. Verify the completed implementation.
2. Update PROGRESS.md.
3. Record significant architecture decisions.
4. Document tests and known limitations.
5. Identify the next development task.
6. Prepare an appropriate Git commit.

## Documentation

Architecture decisions belong in docs/decisions/.

Technical explanations belong in
docs/interview-preparation/.

Performance experiments belong in docs/benchmarks/.

Public documentation must distinguish implemented,
planned, and experimental functionality.
