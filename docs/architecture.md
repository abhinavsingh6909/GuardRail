# GuardRail architecture

GuardRail is a modular monolith using Java 25 / Spring Boot, a simulated
provider, PostgreSQL and Redis. Its boundaries are deliberately small enough
for an initial portfolio project while exposing distributed-systems and
financial correctness concerns.

```mermaid
flowchart TD
    C[HTTP client] --> RID[Request ID and chat metrics filter]
    RID --> AUTH[API key authentication and authorization]
    AUTH --> BODY[Authorized POST body cap]
    AUTH <--> REDIS[(Redis)]
    AUTH <--> PG[(PostgreSQL)]
    BODY --> API[REST controllers]
    API --> G[Chat gateway]
    API --> T[Tenant and usage services]
    T <--> PG
    G --> Q[Distributed organization quota]
    Q <--> REDIS
    Q --> CACHE[Optional exact-match cache]
    CACHE <--> REDIS
    CACHE -->|Hit| RESP[HTTP response]
    CACHE -->|Miss or bypass| RES[Budget reservation]
    RES <--> PG
    RES --> P[Simulated provider / optional failover]
    P -->|Success| SET[Atomic settlement and ledger insert]
    P -->|Failure| REL[Release pending reservation]
    SET <--> PG
    REL <--> PG
    SET --> RESP
    REL --> RESP
    API --> MET[Admin-only local metrics snapshot]
```

## Invariants

- Tenant is authenticated from a hashed credential; never trust a client org ID.
- RPM/TPM admission before cache and provider invocation.
- Redis failures fail closed for admission. Cache hits avoid provider/billing
  but consume request/token quota.
- Reserve estimated maximum possible simulated provider cost before generation.
  Use the PostgreSQL organization row as a serialization point. Provider work
  occurs outside the DB transaction. Settle with actual simulated charge or
  release the pending reservation; do not invent real provider reconciliation.
- Organization key mutation and administrator recovery use the same parent
  row lock; no cross-tenant mutation.
- Provider routing is opt-in. Fall back only after explicit nonchargeable
  simulated rejection or an open primary circuit; never retry ambiguous timeout.
- Process-local circuit state and metrics reset on restart. PostgreSQL is the
  durable accounting authority.

## Deployment

Default Compose starts PostgreSQL/Redis for local Java development. Add
`--profile app` to build and start a non-root application container.
Ports are published only to local loopback, while the application connects
to internal Compose service names. No external service or LLM payment required. The local Docker smoke test
verified UID 10001, request security, protected metrics and exact simulated
settlement. The final local suite and remote CI passed (143 tests); CodeQL
execution also passed. See the [release checklist](release-checklist.md) for
publication status and deferred security review.

## Known limits

No TLS, durable observability export, real provider adapter, charge
reconciliation, distributed circuit state, abandoned-reservation automation,
or full production security audit. The benchmark is local artificial I/O;
virtual-thread results compare configurations, not universal capacity.
