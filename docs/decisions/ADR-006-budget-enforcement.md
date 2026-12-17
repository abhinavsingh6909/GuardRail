# ADR-006: Concurrency-Safe Budget Enforcement

## Status

Accepted for bounded simulated provider requests.

## Date

2026-12-17

## Context

Day 8 established tenant-scoped accounting but did not prevent overspending.
Concurrent requests from multiple keys must not independently spend the same
available budget. Provider latency must not hold a financial database lock.
Existing billing records must continue to count toward monthly spending.

## Decision

Use PostgreSQL as the financial source of truth. V3 adds `budget_reservations`
and an explicit `billing_month` to `billing_ledger`, backfilled from UTC creation
time for existing rows. Both tables use organization/month indexes; pending
reservations have a partial index. Reservation amounts use `NUMERIC(25,12)`.

For each request:

1. Calculate maximum estimated cost from input tokens and the provider's declared output-byte bound using BigDecimal.
2. Start a READ_COMMITTED transaction, lock the organization row with `SELECT ... FOR UPDATE`, and determine the UTC month from the database clock after acquiring the lock.
3. In a subsequent SQL statement, sum settled monthly ledger costs and pending reservations. Admit only if their sum plus the proposed reservation is at most the configured budget.
4. Persist the RESERVED row and commit before invoking the provider. Insufficient budget returns HTTP 429 BUDGET_EXCEEDED before generation.
5. Call the provider outside financial transactions. Reject output exceeding its declared bound; calculate the actual simulated charge.
6. In a separate transaction, lock the same organization, verify the reservation belongs to the supplied principal and remains RESERVED, and verify the actual cost is non-negative and no greater than the reservation. Mark SETTLED and insert the ledger row atomically, using the reservation's month.
7. On failure, attempt a separate, owner-scoped release of the RESERVED row. Release is idempotent and cannot reverse a settled charge. Unused amounts cease to count as pending after successful settlement.

The usage endpoint aggregates settled costs and pending reservations from one
SQL statement and reports budget, reserved funds, and remaining funds. Remaining
funds are clamped at zero.

## Recovery Policy

A process crash or database failure may leave a pending reservation. Retain it
rather than automatically expiring it while execution could still be active.
Cleanup failure is logged using the request ID without replacing the original
error. An interrupted provider call allows the cleanup attempt before restoring
the interruption flag.

For local simulation, stop all gateway instances, verify requests have ended,
and reconcile each reservation against the ledger before releasing confirmed
abandoned reservations using the same financial locking protocol. A committed
charge may remain if delivery of the response fails. Automatic reconciliation
and external provider charge recovery remain future work.

## Alternatives Considered

- Check budget without locking: rejected because concurrent readers can spend the same balance.
- Hold a transaction open during provider generation: rejected because slow provider calls would retain database locks and connections.
- Use in-memory synchronization: rejected because independent gateway processes would not share the lock.
- Use Redis as the financial source of truth: deferred; PostgreSQL already provides persistent ledger records and transactional consistency.
- Automatically expire old reservations: rejected for now because age alone does not prove a request is no longer active.

## Consequences

Benefits: organization-wide budget admission across keys; exact decimal
calculations; atomic financial settlement; preserved historical accounting;
shorter transaction scope than wrapping provider generation in a transaction.

Trade-offs: each financial mutation takes an organization-row lock; aggregation
and lock contention may grow with usage; unresolved reservations may reduce
availability until recovered. The invariant assumes all financial mutations
follow the locking protocol, and a provider with an enforceable cost bound.
Real provider usage requires reliable caps and reconciliation. This is not
client-facing idempotency or production-ready financial infrastructure.

## Verification

On December 17, 2026, Java 25.0.5.1 and PostgreSQL 16.16:

- 70/70 automated tests passed in both Maven test and clean verify, including 15 new budget tests.
- V3 migrated the existing development database without losing Day 8 billing records.
- A local HTTP experiment used two API keys, 20 concurrent client threads, 250 ms simulated provider delay, and a $0.000090 monthly budget.
- Each successful Hello request cost an estimated $0.000018; five returned HTTP 200 and fifteen returned HTTP 429 BUDGET_EXCEEDED.
- Five settled reservations matched five ledger rows and their accounting months; expenditure equaled $0.000090 with zero overspending and zero outstanding reservations.
- Automated tests cover rollback, release, ownership, previous usage, accounting month, exact budget, zero-cost requests, output-bound violations, cleanup failure, and interruption.

These are local correctness results with a simulated provider, not throughput,
production, multi-instance HTTP performance, or real-provider billing claims.
