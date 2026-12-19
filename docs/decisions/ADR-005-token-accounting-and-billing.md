# ADR-005: Simulated Token Accounting and Billing Ledger

## Status

Accepted

## Context

GuardRail must attribute LLM usage and estimated expenditure to an authenticated organization before enforcing its monthly budget. Real LLM calls incur costs and would introduce external dependencies during development. The existing gateway returns simulated text and has authenticated tenant identity, but previously recorded no per-request costs.

## Decision

### Token estimation and pricing

Use a deterministic simulation heuristic of ceil(UTF-8 byte length / 4) for input and output text. Label the resulting token counts and costs as estimated. This is not model tokenization.

Configure demonstration input and output prices per million tokens through startup properties. Defaults are USD 1 and USD 2 respectively. Accept non-negative prices up to USD 1,000,000 per million tokens, exactly representable at scale 6.

Compute cost using BigDecimal multiplication, addition, and division by one million (decimal-point movement). Represent each charge at scale 12 without rounding. Store prices as NUMERIC(19,6) and charges as NUMERIC(25,12).

### Persistence and ownership

Introduce the billing_ledger table through Flyway V2. Use the server-generated request UUID as the primary key. Record the organization, API key, provider, token counts, price snapshots, estimated cost, and creation timestamp. Do not store raw prompts, generated responses, or credentials in the ledger.

Enforce the key/organization relationship using a composite foreign key and a supporting unique constraint on api_keys. Enforce valid prices, non-negative token counts, and cost consistency in the database. Index organization ID and creation time for tenant-scoped aggregation.

### Request processing

Pass the authenticated TenantPrincipal and server-generated request UUID explicitly into gateway processing. Invoke the simulated provider outside a database transaction. On success, compute estimated usage and persist the ledger record transactionally before returning the chat response.

Rejected requests and failed simulated provider calls do not create successful billing records. Ledger persistence failures return an error rather than a successful response. Distinguish common database resource/transient failures (503) from other database-operation failures (500), without returning raw database exceptions.

Expose GET /api/v1/usage to authenticated tenants. Aggregate the organization's ledger rows for the current UTC calendar month using creation time and a half-open date range. All keys within the organization contribute to the same total. Ignore client-supplied organization identifiers.

## Alternatives Considered

1. Real provider tokenizers and prices now: deferred to preserve zero-cost deterministic development and avoid misrepresenting provider usage.
2. Binary floating-point arithmetic: rejected because financial precision and consistency matter.
3. Rounding charges to cents or six fractional digits: rejected because tiny charges can accumulate and should not be silently lost.
4. Store only aggregate monthly counters: rejected as the sole record because it would lose request-level attribution and historical price evidence. Aggregate counters may be added later for budget enforcement.
5. Hold database locks while the provider executes: rejected to avoid tying up financial resources during potentially slow external calls.
6. Trust a client-supplied tenant identifier: rejected in favor of the authenticated principal and database ownership constraints.

## Consequences

Benefits:

- Exact simulated cost calculations and request-level attribution.
- Historical pricing is preserved independently of future configuration changes.
- Database checks provide defense in depth against inconsistent costs and ownership errors.
- Tenant-specific monthly usage can be calculated from persistent records.
- Establishes a foundation for atomic budget reservations and settlement.

Trade-offs:

- Each successful request requires a database write.
- On-demand monthly aggregation can become expensive at high volumes.
- Simulated estimates do not match actual model tokenizers or real provider invoices.
- UTC calendar months are a deliberate initial policy, not configurable tenant billing periods.

## Verification

Java 25.0.5.1, PostgreSQL 16.16:

- 55/55 automated tests passed in both mvn test and mvn clean verify.
- Seven pricing/estimation tests, nine billing integration tests, one authenticated provider-failure billing test, and two new database-error component tests.
- V2 applied successfully in fresh test databases and the existing development database.
- Duplicate request IDs, mismatched tenant/key ownership, and inconsistent costs were rejected in integration tests.
- Multi-key aggregation, previous-month exclusion, identity spoofing prevention, and no billing for rejected requests were tested.
- Manual results: BillingAI had 2 requests, 3 input tokens, 15 output tokens, and USD 0.000033000000 estimated cost. FinanceAI had 1 request, 1 input token, 7 output tokens, and USD 0.000015000000 estimated cost.
- All three persisted request IDs matched the HTTP response headers; price snapshots and monthly API totals matched database results.

## Limitations and Follow-up

This decision implements estimated usage accounting, not budget enforcement or actual provider billing. A unique internal request ID does not implement HTTP retry idempotency. An already committed ledger record can remain if response delivery fails. Real provider calls may incur costs even when local persistence fails; reconciliation will require additional design.

The current ledger is an application-level insert-only accounting path, not a database-enforced immutable audit log. Monthly budget reservations, concurrency-safe settlement, abandoned reservation recovery, month boundary semantics for in-flight requests, and rollback testing are addressed by the subsequent [budget-enforcement decision](ADR-006-budget-enforcement.md), except that automated abandoned-reservation recovery remains future work.
