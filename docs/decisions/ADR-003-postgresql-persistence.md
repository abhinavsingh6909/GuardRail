# ADR-003: PostgreSQL Persistence and Schema Management

## Status

Accepted

## Date

2026-12-15

## Context

GuardRail requires persistent organization records,
API key hashes, financial budgets, and billing data.

Future financial operations require reliable database
transactions and explicit concurrency control.

## Decision

Use PostgreSQL 16 as the primary persistent data store.

Use Spring JDBC for explicit SQL-based database access.

Use HikariCP for database connection pooling.

Manage schema changes through Flyway migrations.

Store financial values using NUMERIC(19,6).

Enforce data integrity using database constraints
and indexes.

Use Testcontainers for isolated PostgreSQL testing.

## Alternatives Considered

1. In-memory application storage.

   Rejected because application restarts would lose
   business records and financial state.

2. JPA and Hibernate.

   Deferred in favor of explicit SQL control for
   upcoming transactional financial operations.

3. H2 for integration testing.

   Rejected because database behavior may differ
   from our actual PostgreSQL environment.

## Consequences

Benefits:

- Persistent relational business data.
- Explicit SQL and transaction management.
- Database-enforced integrity constraints.
- Reproducible schema migrations.
- Isolated testing against real PostgreSQL.

Trade-offs:

- Additional infrastructure dependency.
- More explicit SQL code and mapping.
- Docker required for database integration testing.

## Verification

- Six database integration tests passed.
- All twenty-one automated tests passed.
- Flyway migration V1 applied successfully.
- Maven clean verify completed successfully.

## Limitations

The database foundation is implemented.

Authentication, tenant authorization, billing,
and concurrency-safe budget enforcement are
not yet implemented.
