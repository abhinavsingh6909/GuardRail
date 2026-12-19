# GuardRail

A cost-aware, multi-tenant AI API gateway designed to control,
monitor, and optimize LLM API usage.

## Overview

Applications relying on external LLM providers face several infrastructure challenges:

- Unpredictable API spending
- Concurrent requests exceeding budget limits
- Provider rate limits and outages
- Redundant requests increasing cost and latency
- Limited visibility into token consumption

GuardRail aims to address these challenges through a centralized gateway
between client applications and LLM providers.

**Release status:** Initial alpha candidate — 143 automated tests passed, zero
failures, errors or skipped tests. All 64 Java files pass formatting; GitHub CI,
CodeQL execution and the non-root Docker smoke test passed. Providers remain
simulated; GuardRail is not production-ready.

### Engineering evidence

| Capability | Observed result |
| --- | --- |
| Concurrent budget enforcement | 5 accepted, 15 rejected, zero overspending in a 20-request correctness experiment |
| Tenant-isolated response cache | 9 of 10 identical requests served from cache; 90% lower simulated cost |
| Provider resilience | 5/5 requests succeeded through fallback during simulated primary outage |
| Concurrency experiment | 117.15 vs. 197.70 successful requests/s (16 platform threads vs. virtual threads) |
| Release verification | 143 tests passed; Docker runtime UID 10001; smoke checks passed |

These results are from local simulated workloads, not production benchmarks or
real-provider savings. See the [architecture](docs/architecture.md),
[roadmap](ROADMAP.md), [verification record](PROGRESS.md), and
[benchmark methodology](docs/benchmarks/002-concurrency-and-observability.md).

## Implemented Features

### Application Foundation

- Spring Boot application with an embedded HTTP server
- Versioned REST endpoints and JSON serialization/deserialization
- Java record DTOs and declarative request validation
- Layered architecture with constructor dependency injection
- Provider abstraction and simulated LLM provider

### Security and Error Handling

- Spring Security with stateless API key authentication
- Administrator-controlled organization onboarding
- Cryptographically secure 256-bit API key generation
- SHA-256 API key hash storage and indexed authentication
- Role-based authorization and authenticated tenant identity
- Tenant-scoped resource access, key creation, and revocation
- Structured error responses and centralized exception handling
- Server-generated UUID request IDs and MDC request correlation
- Safe logging for tested input and credential rejection paths
- Authorized synchronous POST body limit (32 KiB) and unsupported encoding rejection
- Administrator-assisted recovery of an organization with no active keys; old keys stay revoked
- Controlled unexpected MVC runtime error responses

### Billing and Budget Enforcement

- Authenticated tenant and server-generated request identity passed explicitly to the gateway service
- Deterministic UTF-8 byte-based simulated token estimation and configurable pricing
- Exact `BigDecimal` cost calculations with 12 decimal places
- Persistent request-level billing ledger with historical price snapshots
- Database-enforced cost consistency and organization/API key ownership
- Organization-wide monthly budget reservations, settlement, and release
- PostgreSQL row-level locking to serialize competing financial decisions
- Provider generation outside financial transactions
- Authenticated current-month usage, reserved funds, and remaining budget
- HTTP 429 `BUDGET_EXCEEDED` before provider generation when funds are insufficient
- Separate error codes for database availability and other database-operation failures

### Distributed Rate Limiting

- Shared Redis-backed RPM and TPM quotas across API keys and application instances
- Atomic Lua admission checks with fixed-duration windows and expiration
- Source-IP authentication throttling before database lookup
- Fail-closed Redis error handling and retry-after responses

### Exact-Match Response Caching

- Opt-in Redis response cache with organization, provider-version and SHA-256 prompt identity
- Exact UTF-8 prompt matching (no normalization); configurable write-time TTL
- Cache hits consume organization quotas but incur no provider call or settled charge
- Cache population only after successful financial settlement
- Per-response HIT, MISS, BYPASS status and estimated avoided simulated cost
- Best-effort cache failures without bypassing authentication, quota or budget checks

### Provider Simulation

- Configurable provider outages and upstream rate limiting
- Artificial provider latency injection
- Typed provider exceptions and cooperative thread interruption handling

### Provider Resilience

- Opt-in routing between two independently configured simulated provider slots.
- Explicit non-chargeable simulated failures can fall back at most once; no automatic retries after timeouts, interruptions, saturation or unexpected failures.
- Independent process-local circuit breakers with CLOSED, OPEN and single-probe HALF_OPEN states.
- Bounded provider worker pool and queue, per-attempt timeout and cooperative cancellation.
- Actual winning provider identity follows the response into the ledger; one reservation per request, no settled charge for failed simulated requests.
- Routed requests deliberately bypass caching; direct provider caching remains unchanged.

### Observability and Performance

- Administrator-only, process-local chat metrics at `GET /api/v1/admin/metrics`.
- Coherent, bounded-cardinality snapshots of request counts, in-flight requests, peak concurrency, HTTP statuses, rejection classes, latency buckets and actual request-thread type.
- Successful-response cache, route and provider-attempt counters; no prompts, response text, credentials, tenant IDs or arbitrary request paths in metric labels.
- Debug-level completion logs with server-generated request ID, HTTP status, elapsed time and thread type.
- Reproducible authenticated platform-thread vs. virtual-thread experiment with independent ledger/reservation verification; 128 automated tests passed locally.

### Database and Testing

- PostgreSQL persistence using Spring JDBC and HikariCP
- Docker Compose database environment and Flyway migrations
- Organization and API key schema with database constraints and indexes
- Isolated PostgreSQL and Redis integration testing using Testcontainers
- 143 passing automated tests, zero failures, errors or skipped tests.

### Build and Release Engineering

- Maven Wrapper pinned to Maven 3.9.9 with distribution SHA-256 verification.
- Spotless with Google Java Format; automated formatting check in Maven verify.
- Multi-stage Docker app build and non-root runtime; opt-in Compose profile.
- GitHub Actions for build/tests and container smoke, explicit Java 25 CodeQL analysis, dependency review and Dependabot; remote CI and review runs passed.
- MIT project license, security policy, architecture and release checklist.

## Planned Features

- Semantic caching (experimental)
- Real-provider adapters and charge-aware routing/reconciliation
- External metrics export, dashboards, and distributed tracing
- Additional repeated and multi-instance performance experiments
- Comprehensive dependency/image and production security review

## Technology Stack

| Technology | Purpose |
| --- | --- |
| Java 25 | Programming language |
| Spring Boot 4 | Backend framework |
| Spring Security | Authentication and authorization |
| Maven Wrapper / Spotless | Reproducible build and Java formatting |
| PostgreSQL 16 | Persistent storage |
| Spring JDBC | Database access |
| HikariCP | Database connection pooling |
| Flyway | Database schema migrations |
| Docker Compose | Local infrastructure |
| Redis 7 | Distributed quota state and optional response caching |
| Spring Data Redis / Lettuce | Redis access and Lua execution |
| JUnit | Automated testing |
| MockMvc | API integration testing |
| AssertJ | Test assertions |
| Testcontainers | Isolated PostgreSQL and Redis integration testing |
| SLF4J | Application logging |
| GitHub Actions | Verified CI, integration tests, container smoke and CodeQL |

## Engineering Principles

- Correctness before optimization
- Separation of concerns
- Secure tenant isolation
- Atomic financial operations
- Reproducible performance benchmarks
- Explicit handling of failure scenarios
- Sensitive-data protection
- Automated regression testing

## Getting Started

### Prerequisites

- Java 25
- Maven Wrapper (checked in; installed Maven only needed to regenerate it)
- Docker with Docker Compose
- curl, OpenSSL, and Python 3 for the local API examples

### Clone the repository

```bash
git clone https://github.com/abhinavsingh6909/GuardRail.git
cd GuardRail
```

### Start PostgreSQL and Redis

Ensure Docker is running, then execute:

```bash
docker compose up -d --wait
docker compose ps
```

PostgreSQL is exposed locally at `127.0.0.1:5433`.
The database uses a persistent Docker volume.
Flyway automatically applies database migrations when GuardRail starts.
Default database credentials are intended exclusively for local development.
Redis is exposed locally at `127.0.0.1:6380` and holds volatile rate-limit state and optional cached responses.
Verify Redis with `docker compose exec redis redis-cli ping` (expected: `PONG`).

### Configure administrator credentials

Generate a local administrator credential if one does not already exist:

```bash
mkdir -p "$HOME/.guardrail"
chmod 700 "$HOME/.guardrail"

if [ ! -f "$HOME/.guardrail/admin-key" ]; then
    (umask 077; openssl rand -hex 32 > "$HOME/.guardrail/admin-key")
fi

chmod 600 "$HOME/.guardrail/admin-key"
export GUARDRAIL_ADMIN_KEY="$(cat "$HOME/.guardrail/admin-key")"
```

The credential must contain 64 lowercase hexadecimal characters.
Administrator authentication is disabled when the credential is absent.
Never commit administrator credentials or raw API keys to the repository.

### Run locally

```bash
./mvnw --version
./mvnw spring-boot:run
```

Verify that Maven uses Java 25. The application listens at `http://127.0.0.1:8080`.
Keep this terminal running and execute the API examples in a second terminal.
Load the same administrator credential in that terminal:

```bash
export GUARDRAIL_ADMIN_KEY="$(cat "$HOME/.guardrail/admin-key")"
```

## Release verification and container setup

Release verification has passed 143 automated tests, formatting checks,
GitHub CI and the container smoke test. The MIT license covers the project source; third-party
dependencies retain their own licenses.

Use the committed wrapper with a Java 25 JDK. On macOS, if several JDKs are installed, explicitly select Java 25 before running Maven.

```bash
export JAVA_HOME="$(/usr/libexec/java_home -v 25)" # macOS only
export PATH="$JAVA_HOME/bin:$PATH"
./mvnw --version
./mvnw -B -ntp clean verify
```

To format edited Java files, run `./mvnw -B -ntp spotless:apply`.
When regenerating the wrapper, use `bash scripts/setup-wrapper.sh` with installed
Maven. Keep the distribution checksum intact; the Docker build installs unzip.
To run the optional application container, first stop previous local JARs
on port 8080 and export your existing administrator key:

```bash
docker compose --profile app up -d --build --wait
python3 -u scripts/day14-smoke.py
docker compose exec -T app id -u
```

The container uses the internal Compose service names for PostgreSQL/Redis;
published ports remain local-only. UID 10001 is expected. The smoke script
creates a fresh test organization, tests declared and chunked request limits,
safe errors, key revocation and admin recovery, metrics, and exact simulated
billing. Stop only the app with `docker compose stop app` to continue using
the local infrastructure; do not delete database volumes.

See [architecture](docs/architecture.md), [release checklist](docs/release-checklist.md),
[ADR-011](docs/decisions/ADR-011-release-hardening.md), [security policy](SECURITY.md),
and [MIT license](LICENSE).

## API Documentation

### Endpoint Reference

| Method | Endpoint | Required Access |
| --- | --- | --- |
| GET | `/api/v1/status` | Public |
| POST | `/api/v1/admin/organizations` | Administrator |
| POST | `/api/v1/admin/organizations/{organizationId}/recovery-key` | Administrator (no active keys) |
| GET | `/api/v1/admin/metrics` | Administrator |
| POST | `/api/v1/chat` | Tenant |
| GET | `/api/v1/organization` | Tenant |
| GET | `/api/v1/usage` | Tenant |
| POST | `/api/v1/keys` | Tenant |
| DELETE | `/api/v1/keys/{keyId}` | Owning tenant |

Tenant authentication uses the `X-API-Key` header.
Administrator authentication uses the `X-Admin-Key` header.
Tenant identity is derived from authenticated credentials, not client-supplied organization IDs.

### Service Status

```bash
curl -i http://localhost:8080/api/v1/status
```

Expected response (HTTP 200):

```json
{
  "service": "GuardRail",
  "status": "UP"
}
```

The status endpoint verifies HTTP responsiveness, not dependency health.

### Organization Onboarding

An administrator creates an organization and receives its initial API key.
The following commands capture the response without printing the raw credential:

```bash
ORG_JSON=$(curl -fsS -X POST http://localhost:8080/api/v1/admin/organizations \
  -H "X-Admin-Key: $GUARDRAIL_ADMIN_KEY" \
  -H "Content-Type: application/json" \
  -d '{"name":"StudyAI","monthlyBudgetUsd":100.00}')

API_KEY=$(printf '%s' "$ORG_JSON" | python3 -c 'import json,sys; print(json.load(sys.stdin)["apiKey"])')
ORG_ID=$(printf '%s' "$ORG_JSON" | python3 -c 'import json,sys; print(json.load(sys.stdin)["organizationId"])')
unset ORG_JSON

echo "Organization ID: $ORG_ID"
```

Example response (HTTP 201; placeholder values):

```json
{
  "organizationId": "generated-uuid",
  "apiKeyId": "generated-uuid",
  "apiKey": "gr_generated-secret"
}
```

The raw API key is returned only upon issuance. Only its SHA-256 hash is persisted.
Store the issued key securely if it is needed in future sessions.
The `API_KEY` shell variable is used in the following examples.
The monthly budget is enforced across all of the organization's API keys for bounded simulated requests.

### Chat Request

```bash
curl -i -X POST http://localhost:8080/api/v1/chat \
  -H "X-API-Key: $API_KEY" \
  -H "Content-Type: application/json" \
  -d '{"prompt":"Hello"}'
```

Expected response (HTTP 200):

```json
{
  "provider": "simulated",
  "response": "Simulated response for: Hello",
  "usage": {
    "inputTokens": 2,
    "outputTokens": 8,
    "costUsd": 0.000018000000,
    "estimated": true
  },
  "cacheStatus": "BYPASS",
  "estimatedSavingsUsd": 0.000000000000,
  "providerAttempts": 1,
  "primaryOutcome": "SUCCESS"
}
```

The simulated provider does not perform real AI inference or incur external API charges. The example uses the default disabled cache and direct provider path. On a cache hit, provider usage and providerAttempts are zero, primaryOutcome is NOT_ATTEMPTED, and estimatedSavingsUsd describes the avoided simulated charge. On a routed success, provider identifies the winning slot and providerAttempts is the number of attempted slots (one or two); primaryOutcome identifies the initial routing decision.

### Monthly Usage

```bash
curl -i http://localhost:8080/api/v1/usage \
  -H "X-API-Key: $API_KEY"
```

Example response after one successful `Hello` request for a fresh organization
using the default simulation prices (illustrative billing-month example):

```json
{
  "month": "2026-12",
  "timezone": "UTC",
  "successfulRequests": 1,
  "inputTokens": 2,
  "outputTokens": 8,
  "costUsd": 0.000018000000,
  "estimated": true,
  "monthlyBudgetUsd": 100.000000000000,
  "reservedUsd": 0.000000000000,
  "remainingUsd": 99.999982000000
}
```

The usage endpoint reports settled provider calls, not total successful HTTP chat responses or failed provider attempts; cache hits do not produce ledger rows. Usage covers the current UTC calendar month and all API keys belonging to the
authenticated organization. A client-supplied organization ID cannot override
that identity. An organization with no ledger entries in the current month
receives zero settled usage; pending reservations still reduce its available budget. Zero decimal amounts may serialize as `0E-12`. Remaining budget is clamped at zero. The endpoint reads totals in one SQL statement so they share a consistent committed snapshot.

### Organization Information

```bash
curl -i http://localhost:8080/api/v1/organization \
  -H "X-API-Key: $API_KEY"
```

Expected response (HTTP 200):

```json
{
  "organizationId": "generated-uuid",
  "name": "StudyAI",
  "monthlyBudgetUsd": 100.000000
}
```

### Create an Additional API Key

```bash
KEY_JSON=$(curl -fsS -X POST http://localhost:8080/api/v1/keys \
  -H "X-API-Key: $API_KEY" \
  -H "Content-Type: application/json" \
  -d '{"label":"secondary-development-key"}')

SECONDARY_KEY=$(printf '%s' "$KEY_JSON" | python3 -c 'import json,sys; print(json.load(sys.stdin)["apiKey"])')
SECONDARY_KEY_ID=$(printf '%s' "$KEY_JSON" | python3 -c 'import json,sys; print(json.load(sys.stdin)["apiKeyId"])')
unset KEY_JSON
```

Expected: HTTP 201. The new key belongs to the authenticated organization.

### Revoke an API Key

Revoke the secondary key using the original active credential:

```bash
curl -i -X DELETE "http://localhost:8080/api/v1/keys/$SECONDARY_KEY_ID" \
  -H "X-API-Key: $API_KEY"
```

Expected: HTTP 204 No Content. Subsequent authentication using the revoked key returns HTTP 401.
A tenant attempting to revoke another organization's key receives HTTP 404.
Avoid revoking the last active key: administrator-assisted key recovery is not yet implemented.

### Request Validation

Incoming prompts must not be null, empty, or whitespace-only and must have a maximum Java string length of 4000.
The current string-length restriction is not a token limit.

### Error Handling

Example invalid request using a valid API key:

```bash
curl -i -X POST http://localhost:8080/api/v1/chat \
  -H "X-API-Key: $API_KEY" \
  -H "Content-Type: application/json" \
  -d '{"prompt":""}'
```

Expected response (HTTP 400):

```json
{
  "code": "VALIDATION_FAILED",
  "message": "Prompt must be non-blank and at most 4000 characters.",
  "requestId": "generated-uuid"
}
```

Supported application error codes:

| HTTP Status | Error Code | Description |
| --- | --- | --- |
| 400 | VALIDATION_FAILED | Request validation failed |
| 400 | INVALID_REQUEST_BODY | Missing or unreadable request body |
| 400 | INVALID_PARAMETER | Invalid request parameter |
| 401 | UNAUTHORIZED | Missing, invalid, or revoked credentials |
| 403 | FORBIDDEN | Insufficient permissions |
| 404 | RESOURCE_NOT_FOUND | Resource missing or inaccessible |
| 409 | ACTIVE_KEYS_EXIST | Recovery is unavailable while active keys exist |
| 413 | REQUEST_BODY_TOO_LARGE | Authorized POST exceeds 32 KiB |
| 415 | UNSUPPORTED_CONTENT_ENCODING | Non-identity or duplicate encoding header |
| 500 | INTERNAL_ERROR | Controlled unexpected MVC runtime failure |
| 429 | RATE_LIMITED | Organization request or token quota exhausted |
| 429 | TOKEN_LIMIT_EXCEEDED | Request exceeds an empty token window |
| 429 | AUTH_RATE_LIMITED | Credential-bearing source quota exhausted |
| 503 | RATE_LIMIT_UNAVAILABLE | Redis quota check unavailable |
| 429 | BUDGET_EXCEEDED | Insufficient available monthly budget |
| 500 | BUDGET_RESERVATION_INVALID | Reservation cannot be settled safely |
| 500 | DATABASE_OPERATION_FAILED | Other database or transaction operation failed |
| 503 | DATABASE_UNAVAILABLE | Database resource or transient operation failure |
| 503 | PROVIDER_UNAVAILABLE | Upstream provider unavailable |
| 503 | PROVIDER_RATE_LIMITED | Upstream provider rate limited |
| 503 | PROVIDER_INTERRUPTED | Provider processing interrupted |
| 504 | PROVIDER_TIMEOUT | Routed provider attempt exceeded its wait deadline |
| 503 | PROVIDER_CIRCUIT_OPEN | No eligible attempt on the selected circuit |
| 503 | PROVIDER_CAPACITY_EXHAUSTED | Local provider worker pool and queue saturated |

### Request Correlation

Requests passing through the request ID filter receive a server-generated UUID in the `X-Request-Id` response header.
For handled errors, the same identifier appears in the response header, JSON error body, and application logs.
Client-supplied request identifiers are not trusted.

### Sensitive Data Protection

During validation testing, Spring MVC's default exception resolver was observed logging the entire rejected prompt.
GuardRail addresses this issue through centralized exception handling and controlled logging fields.

Example application log:

```text
Request rejected: code=VALIDATION_FAILED, requestId=<uuid>
```

Regression tests verify that confidential test markers are absent from captured application logs and error responses for the tested validation, malformed-body, and invalid-credential paths.
This is not a comprehensive logging or security audit.

### Administrator-assisted key recovery

An administrator may issue a fresh key for an existing organization **only**
if all previous keys have been revoked. The final key may be revoked normally.
Recovery returns 201 with the new organization's existing identifier and a
new key. It does not reactivate old credentials or reset usage or budgets.
If any key is still active, recovery returns 409 ACTIVE_KEYS_EXIST.

```bash
RECOVERY_JSON=$(curl -fsS -X POST \
  "http://localhost:8080/api/v1/admin/organizations/$ORG_ID/recovery-key" \
  -H "X-Admin-Key: $GUARDRAIL_ADMIN_KEY")
API_KEY=$(printf '%s' "$RECOVERY_JSON" | python3 -c 'import json,sys; print(json.load(sys.stdin)["apiKey"])')
unset RECOVERY_JSON
```

Do not expose or screenshot the raw key returned by the administrator recovery
endpoint. Securely deliver it only to the verified intended organization.
Authenticated POST bodies are limited to 32768 bytes (413); compressed content
encoding is rejected (415). Ordinary prompt validation still applies.

## Authentication and Tenant Isolation

GuardRail uses stateless API key authentication through Spring Security.
API keys contain 256 bits of cryptographically secure random data encoded using URL-safe Base64 with a `gr_` prefix.
Only SHA-256 hashes are stored in PostgreSQL.
Authentication performs an indexed hash lookup and rejects revoked credentials.

Organization onboarding and initial key issuance occur within a database transaction.
Administrator and tenant permissions are separate. Endpoint authorization is deny-by-default.
Tenant resource operations use the organization identity obtained from authenticated credentials.
Cross-tenant key revocation is rejected without revealing whether the requested resource exists.

## Token Accounting and Billing

GuardRail currently estimates tokens using `ceil(UTF-8 byte length / 4)`
for the submitted prompt and simulated response. An empty string estimates
zero tokens. This is a deterministic simulation heuristic, not a model tokenizer.

Default demonstration prices (not commercial provider prices):

| Token type | USD per million tokens |
| --- | ---: |
| Input | 1.000000 |
| Output | 2.000000 |

Cost is calculated using Java `BigDecimal`:

```text
costUsd = (inputTokens * inputPricePerMillion
         + outputTokens * outputPricePerMillion) / 1000000
```

Prices must be non-negative, at most 1000000 USD per million tokens, and
exactly representable at six decimal places. Costs are represented at twelve
decimal places without rounding away sub-microdollar charges.

```properties
guardrail.pricing.input-usd-per-million=1.000000
guardrail.pricing.output-usd-per-million=2.000000
```

Use `GUARDRAIL_INPUT_PRICE` and `GUARDRAIL_OUTPUT_PRICE` to override prices
before startup. Each ledger row snapshots both prices so later configuration
changes do not reinterpret historical charges.

## Concurrency-Safe Budget Enforcement

Each request requiring provider generation reserves its maximum estimated cost before any attempt. The routed output bound is the maximum of both simulated slots, and they share the same price schedule. An admitted cache hit needs no reservation or billing row.
The current simulated provider can determine its output byte bound from its
fixed response prefix and prompt. The gateway rejects an output exceeding
that bound, even when the configured price is zero.

```text
available = monthly budget - settled monthly cost - pending reservations
```

### Request Lifecycle

1. Throttle credential-bearing requests, authenticate and validate the request; derive trusted tenant and request IDs.
2. Estimate input tokens and a maximum output-token count; calculate the maximum cost and admit the request through the Redis organization quota.
3. If the optional cache returns a valid hit, return the stored response with zero provider usage; otherwise continue to the budget transaction.
4. In a `READ_COMMITTED` transaction, lock the organization row with `SELECT ... FOR UPDATE`, obtain the current UTC accounting month from the database clock, and check settled and reserved totals in a subsequent statement.
5. Reject an unaffordable request with HTTP 429 `BUDGET_EXCEEDED`, or insert a `RESERVED` record and commit.
6. Call the provider (or opt-in simulated router) outside financial transactions. Estimate actual output tokens and calculate the actual cost using the successful result and winning provider identity.
7. In a second transaction, acquire the same organization lock, verify reservation ownership and state, ensure actual cost does not exceed the reservation, and atomically mark it `SETTLED` and insert the billing row.
8. After settlement commits, best-effort populate an eligible cache miss and return the response and usage. Unused reserved funds become available again.

A provider or settlement failure triggers a release attempt in a separate
transaction. Release affects only a matching `RESERVED` record, and never
undoes a settled charge. If cleanup fails, the original error is preserved
and a safe warning identifies the request ID.

### Accounting Period and Concurrency

- The reservation captures the UTC calendar month after acquiring the organization lock. Settlement records that same month even if the provider call crosses a month boundary.
- All financial mutations in the application follow the same organization-row locking protocol. Different keys for one organization share the budget; other organizations have independent locks.
- Existing ledger entries count toward the budget. V3 backfills their accounting month from their UTC creation time.
- Ledger insertion and settlement roll back together if the transaction fails.
- Budget rejection happens before provider generation; no successful ledger entry is created for rejected requests or failed simulated provider calls.
- Unique request IDs and composite ownership foreign keys prevent duplicate records and mismatched tenant/key references. This is not client-facing retry idempotency.

### Reservation Recovery

A reservation has one of three states: `RESERVED`, `SETTLED`, or `RELEASED`.
Abandoned reservations remain pending if the process crashes or cleanup
cannot reach the database. They are not automatically expired, since releasing
an active reservation would weaken the budget invariant. For local recovery,
stop all application instances, verify no corresponding requests are active,
reconcile each reservation with its ledger record, then release only confirmed
abandoned reservations under the same locking protocol. Do not delete the
ledger or database volume. Automated reconciliation is not yet implemented.

The guarantee applies to the bounded simulated provider and cooperating
application writers; it is not a guarantee of real provider charges. A
committed charge may remain even if the client does not receive the response.

## Distributed Rate Limiting

Redis is shared by all GuardRail instances. PostgreSQL remains the authoritative financial store. After authentication and prompt validation, the gateway checks both organization quotas before reserving budget or invoking the provider.

| Policy | Default per 60-second window |
| --- | ---: |
| Chat requests per organization (RPM) | 120 |
| Estimated maximum tokens per organization (TPM) | 120000 |
| Credential-bearing requests per socket peer (authentication RPM) | 600 |

The chat quota key is `guardrail:rl:chat:<organization-id>`; its value is `request_count:token_count`. The authentication quota uses `guardrail:rl:auth:<remote-address>`. All active keys for an organization share its chat counters; organizations are isolated from one another. Limits are uniform across organizations and configurable at startup, not individual tenant policies.

`src/main/resources/redis/rate-limit.lua` atomically checks both counters before updating either. The first accepted request starts a 60-second window; subsequent accepted requests preserve its TTL (`KEEPTTL`). Rejected requests do not increment the corresponding quota. Chat admission counts estimated input plus maximum output tokens; admitted quota is not refunded for later budget or provider failures. This resource quota is separate from settled monetary charges.

Credential-bearing requests, including malformed and duplicate credentials, are throttled before credential verification. The socket peer address is used rather than trusting client-supplied forwarding headers. The public status endpoint bypasses this throttle.

Temporary quota rejections return HTTP 429 with a rounded-up `Retry-After` value in seconds. A request too large for an empty token window returns `TOKEN_LIMIT_EXCEEDED` without a retry header. Redis failures return HTTP 503 rather than bypassing quota checks. No automatic retry of an uncertain quota write is performed.

The local Redis service uses a 128 MB memory limit, `noeviction`, and no RDB or AOF persistence. Counters are volatile. Redis restarts can reset quotas; this is not a durable or highly available quota service. All application instances should use consistent quota configuration.

## Exact-Match Response Caching

Caching is disabled by default because responses may contain tenant data.
Enable only for workloads where this data-retention policy is acceptable.

```properties
guardrail.cache.enabled=false
guardrail.cache.ttl-seconds=300
```

Set `GUARDRAIL_CACHE_ENABLED=true` to opt in and
`GUARDRAIL_CACHE_TTL_SECONDS` to set a TTL from 1 to 3600 seconds.
Changes require application restart. Successful simulated responses use
the provider namespace `simulated-v1`; failure simulations bypass caching.
Other providers must explicitly opt in with a versioned namespace covering
response behavior.

Keys have the form
`guardrail:cache:v1:<organization-uuid>:<provider-namespace>:<sha256-of-utf8-prompt>`.
The organization comes from authenticated credentials. Keys are shared by an
organization's active API keys, never by different organizations. Exact case,
whitespace and Unicode are preserved; strings that cannot be encoded as UTF-8
bypass caching. Redis stores the response string, not a raw prompt key. SHA-256
is not encryption and the response itself may repeat sensitive prompt data.

The gateway authenticates, validates and checks RPM/TPM before cache lookup.
A valid HIT returns the response with zero provider input/output tokens, zero
cost, no budget reservation and no ledger row, even when the monthly budget
is exhausted. Estimated savings use the current simulated pricing and cached
response's token estimate. A MISS follows the normal budget/provider/settlement
path, and only after settlement commits is the response stored with a TTL.
Reads do not renew expiry. A cache read failure returns BYPASS and follows the
normal financial path; a cache write failure does not undo a settled charge.
The shared Redis quota check still fails closed if Redis is unavailable.

| cacheStatus | Meaning |
| --- | --- |
| HIT | Valid cached response; no provider invocation |
| MISS | Eligible cache lookup found no valid response; provider path used |
| BYPASS | Cache disabled, provider ineligible, key ineligible or lookup unavailable |

The chat response includes `cacheStatus` and `estimatedSavingsUsd`. The latter
is zero for MISS/BYPASS; the monthly usage endpoint counts settled provider
requests, not cache hits. There is no persistent hit/savings aggregate yet.

Limitations: concurrent cold misses can independently invoke and charge the
provider (no single-flight). There is no semantic lookup or global cache.
The Redis store is volatile, uses local development security, and contains
response bodies in plaintext. Hashing a prompt does not make it confidential.
Production rollout requires retention, access control, encryption, cache
invalidation and provider-specific request identity review.

## Provider Failure Simulation

GuardRail supports configurable provider behavior for deterministic, zero-cost reliability testing.

| Mode | Behavior |
| --- | --- |
| SUCCESS | Returns a simulated response |
| RATE_LIMITED | Simulates an upstream rate limit |
| UNAVAILABLE | Simulates an upstream outage |

Default configuration:

```properties
guardrail.provider.mode=SUCCESS
guardrail.provider.delay-ms=0
```

The artificial delay must be between 0 and 10000 milliseconds.
Simulation settings are applied at startup. Stop the running server before starting any alternative configuration below. Keep PostgreSQL and Redis running and retain the same administrator environment variable if onboarding is needed.

### Simulate a Provider Outage

```bash
mvn spring-boot:run \
  -Dspring-boot.run.arguments="--guardrail.provider.mode=UNAVAILABLE"
```

### Simulate Provider Rate Limiting

```bash
mvn spring-boot:run \
  -Dspring-boot.run.arguments="--guardrail.provider.mode=RATE_LIMITED"
```

### Simulate Provider Latency

```bash
mvn spring-boot:run \
  -Dspring-boot.run.arguments="--guardrail.provider.delay-ms=1500"
```

Use the authenticated chat endpoint from the second terminal to verify each scenario:

```bash
curl -i -X POST http://localhost:8080/api/v1/chat \
  -H "X-API-Key: $API_KEY" \
  -H "Content-Type: application/json" \
  -d '{"prompt":"Hello"}' \
  -w '\nTotal time: %{time_total}s\n'
```

In the default direct provider mode, upstream failures return structured HTTP 503 responses with request correlation identifiers. Enable the resilience router explicitly to exercise bounded attempts, timeouts and failover.

## Provider Resilience (Opt-In)

Set `GUARDRAIL_RESILIENCE_ENABLED=true` (or `--guardrail.resilience.enabled=true`) to enable the router. The primary retains the existing provider mode and artificial delay configuration; the fallback has independent mode and delay settings. Both are deterministic simulated providers, not real API adapters. No new dependency or database migration is required.

| Configuration property | Default | Meaning |
| --- | --- | --- |
| guardrail.resilience.enabled | false | Enable router |
| guardrail.resilience.fallback-mode | SUCCESS | Fallback simulation mode |
| guardrail.resilience.fallback-delay-ms | 0 | Fallback artificial delay (0–10000 ms) |
| guardrail.resilience.attempt-timeout-ms | 1000 | Wait per attempt including queue time (1–10000 ms) |
| guardrail.resilience.failure-threshold | 3 | Consecutive observed failures before opening (1–100) |
| guardrail.resilience.cooldown-ms | 30000 | Open circuit cooldown (1–300000 ms) |
| guardrail.resilience.workers | 8 | Worker and queue capacity each (1–64) |

### Routing and bounded failure handling

After authentication and organization quota admission, the gateway reserves the maximum simulated cost across both provider slots. The router executes the primary when its circuit permits. It may attempt the fallback once only when the primary returns an explicit non-chargeable simulated UNAVAILABLE/RATE_LIMITED response or its circuit is open. It does not retry the primary. Each successful response carries its actual provider identity (`simulated` or `simulated-fallback`), attempt count and primary outcome.

A timeout returns HTTP 504 PROVIDER_TIMEOUT, cancels the local task cooperatively and does not invoke the fallback for that request. Similarly, interruption, saturation and unexpected errors do not trigger failover. Subsequent requests can use the fallback when the primary circuit is open. The local executor has a fixed worker count and equally bounded queue; attempt waits include queue time. Two eligible attempts can take up to twice the configured wait, plus application and database overhead. This is not an end-to-end HTTP deadline.

Each slot owns a process-local circuit breaker: CLOSED permits attempts; enough consecutive observed failures transition it to OPEN; after cooldown, HALF_OPEN allows one probe. A successful probe closes it; failure or an inconclusive probe reopens it. Stale completions cannot overwrite a newer state. Explicit rejections and timeouts count as failures; successful completions reset the failure count; neutral outcomes do not count as failures. There is no lock held during provider execution.

### Accounting and cache compatibility

The gateway reserves once, settles once with the successful winning provider, or attempts to release the pending reservation on failure. Failed simulated provider attempts do not create settled billing rows. This relies on simulation-only, known non-chargeable rejection semantics and shared pricing. Real providers may charge even when the gateway times out; do not reuse this policy without idempotency, per-provider pricing and reconciliation.

Routed requests bypass the response cache because the final provider identity is not known before routing. Direct exact-match caching remains unchanged. Successful chat responses include `providerAttempts` and `primaryOutcome`:

| Response route | providerAttempts | primaryOutcome |
| --- | ---: | --- |
| Direct or healthy primary | 1 | SUCCESS |
| Fallback after explicit primary rejection | 2 | UNAVAILABLE or RATE_LIMITED |
| Fallback after circuit skip | 1 | CIRCUIT_OPEN |
| Direct cache hit | 0 | NOT_ATTEMPTED |

Circuit state and executor capacity are local to each application process and shared across its tenants. They reset on restart; no distributed circuit state, real provider integration, automatic retries, or client-facing retry idempotency is implemented.

The [resilience demonstration script](scripts/day12-demo.py) runs three application configurations sequentially, checks authenticated HTTP responses, accounting and reservation totals, and stops its own Java processes. See the verification section for reproduction.

## Observability and Performance

The administrator can read a coherent process-local snapshot while the gateway is running:

```bash
curl -fsS http://localhost:8080/api/v1/admin/metrics \
  -H "X-Admin-Key: $GUARDRAIL_ADMIN_KEY" | python3 -m json.tool
```

Anonymous callers receive 401 and tenant credentials receive 403. A metrics read
does not itself increment chat metrics. Only exact synchronous POST /api/v1/chat
requests are counted, including security and validation rejections.
Independent app instances have separate counters; a restart resets them.

| Snapshot field | Meaning |
| --- | --- |
| `started`, `completed`, `inFlight`, `peakInFlight` | Request lifecycle and peak since startup |
| `statusCounts`, `rejectionCounts` | Fixed HTTP status and known rejection buckets; pre-MVC 429s use OTHER_429 |
| `successfulCacheCounts`, `successfulRouteCounts`, `successfulProviderAttempts` | Successful HTTP 200 response metadata only |
| `virtualThreadRequests`, `platformThreadRequests` | Actual request-thread type |
| `totalLatencyNanos`, `maxLatencyNanos`, `latencyBuckets` | Server-side elapsed time in the filter; disjoint histogram buckets |

The latency histogram is not a percentile estimator; the runner computes
nearest-rank p95 and median from individual measured HTTP client latencies.
Server filter timing excludes requests queued before the filter and final
network delivery. PostgreSQL remains the authoritative billing ledger.

Reproduce the local benchmark from the repository root with Docker Desktop
running, an executable JAR, administrator key exported and port 8080 free:

```bash
docker compose up -d --wait
mvn clean verify
python3 -u scripts/day13-demo.py
```

The runner starts and stops two owned app processes sequentially. It compares
a 16-thread platform request pool with the Spring Boot virtual-thread mode
using 48 concurrent clients, 120 measured requests and 16 warm-up requests
per configuration. The simulated provider sleeps 100 ms; Hikari pool is 10,
JVM heap cap 384 MiB, cache and failover disabled. Full machine/JVM configuration,
individual HTTP samples and metrics deltas are written locally to
`target/day13-performance.json` (not committed automatically).

### Observed local results

| Metric | 16 platform threads | Virtual threads |
| --- | ---: | ---: |
| Successful measured HTTP requests | 120 | 120 |
| Throughput (requests/s) | 117.15 | 197.70 |
| Median HTTP latency (ms) | 344.83 | 188.73 |
| P95 HTTP latency (ms) | 416.78 | 265.07 |
| Mean server filter latency (ms) | 124.65 | 198.80 |
| Peak in-flight (since startup) | 16 | 48 |
| Actual virtual-thread requests | 0 | 120 |
| Settled provider calls (including warm-up) | 136 | 136 |
| Simulated cost (USD, including warm-up) | 0.002448 | 0.002448 |
| Pending reservations (USD) | 0 | 0 |

In this configured experiment, measured throughput increased 68.8%, median HTTP
latency decreased 45.3%, and p95 decreased 36.4%. Mean server filter latency
increased 59.5%. More concurrent requests entered the filter in virtual mode;
less pre-filter queuing and greater internal contention are plausible explanations,
not separately measured causes. Financial results were identical, and both
zero-budget probe organizations had zero settled charges.

One local run per mode, platform first, simulated I/O, deliberately bounded
platform pool, debug logging and shared database resources. No paid calls.
This is not a general claim of virtual-thread superiority or production capacity.
See [Experiment 002](docs/benchmarks/002-concurrency-and-observability.md) and
[ADR-010](docs/decisions/ADR-010-operational-metrics.md).

## Database Architecture

GuardRail uses PostgreSQL as its persistent data store and Spring JDBC for explicit SQL-based database access.

| Table | Responsibility |
| --- | --- |
| organizations | Organization identity and configured monthly budget |
| api_keys | Organization-associated API key hashes and revocation status |
| billing_ledger | Request-level simulated usage, price snapshots, cost, and accounting month |
| budget_reservations | Maximum reserved cost, owning tenant/key, accounting month, and lifecycle state |
| flyway_schema_history | Applied database migration history |

One organization can have multiple API keys. Each key belongs to exactly one organization.
The schema enforces UUID primary keys, foreign keys, unique API key hashes, SHA-256 hexadecimal hash format, and non-negative budgets.
Monthly budgets and per-million-token prices use `NUMERIC(19,6)`;
ledger costs use `NUMERIC(25,12)`. No binary floating-point arithmetic is
used by the pricing engine.

The billing ledger uses the server-generated request UUID as its primary key.
A composite foreign key ensures that the recorded API key belongs to the
recorded organization. Database checks reject negative token counts, invalid
prices and inconsistent calculated costs. V3 adds a dedicated organization/month
index for ledger aggregation and a partial index for pending reservations.
The reservation table has a composite ownership foreign key and checks for
non-negative amounts, valid month starts, and valid state/timestamp combinations.
Revoked API keys remain referenced by their historical billing and reservation entries.

### Environment Configuration

| Environment Variable | Local Default |
| --- | --- |
| GUARDRAIL_DB_URL | `jdbc:postgresql://127.0.0.1:5433/guardrail` |
| GUARDRAIL_DB_USER | `guardrail` |
| GUARDRAIL_DB_PASSWORD | `guardrail_local_dev` |
| GUARDRAIL_ADMIN_KEY | Empty (administrator authentication disabled) |
| GUARDRAIL_INPUT_PRICE | `1.000000` USD per million input tokens |
| GUARDRAIL_OUTPUT_PRICE | `2.000000` USD per million output tokens |
| GUARDRAIL_REDIS_HOST | `127.0.0.1` |
| GUARDRAIL_REDIS_PORT | `6380` |
| GUARDRAIL_RPM | `120` |
| GUARDRAIL_TPM | `120000` |
| GUARDRAIL_AUTH_RPM | `600` |
| GUARDRAIL_CACHE_ENABLED | `false` |
| GUARDRAIL_CACHE_TTL_SECONDS | `300` (1–3600 seconds) |
| GUARDRAIL_RESILIENCE_ENABLED | `false` |
| GUARDRAIL_FALLBACK_MODE | `SUCCESS` |
| GUARDRAIL_FALLBACK_DELAY_MS | `0` |
| GUARDRAIL_PROVIDER_TIMEOUT_MS | `1000` |
| GUARDRAIL_PROVIDER_FAILURE_THRESHOLD | `3` |
| GUARDRAIL_PROVIDER_COOLDOWN_MS | `30000` |
| GUARDRAIL_PROVIDER_WORKERS | `8` |

The default database password is for local development only.

### Database Migrations

Migrations are maintained in `src/main/resources/db/migration/`.
Applied migrations must not be modified; schema changes require new versioned migrations.

- V1: organizations and API keys.
- V2: billing ledger, composite ownership constraint, cost checks, and usage index.
- V3: billing month backfill and constraint, organization/month index, budget reservations and pending-reservation index.

## Testing

Docker must be running before executing automated tests.
Integration tests use isolated PostgreSQL and Redis containers managed by Testcontainers rather than the development services. Reset custom quota/pricing environment variables before running the full suite.

```bash
./mvnw test
./mvnw clean verify
```

### Phase 7 — Response Caching Verification

| Test Class | Passed |
| --- | ---: |
| GatewayApiTest | 6/6 |
| GatewayErrorTest | 4/4 |
| ProviderFailureTest | 7/7 |
| DatabaseIntegrationTest | 6/6 |
| TenantSecurityTest | 15/15 |
| PricingEngineTest | 7/7 |
| BillingIntegrationTest | 9/9 |
| BillingProviderFailureIntegrationTest | 1/1 |
| BudgetIntegrationTest | 11/11 |
| BudgetGatewayTest | 4/4 |
| RateLimitIntegrationTest | 9/9 |
| RateLimitGatewayTest | 2/2 |
| CacheIntegrationTest | 8/8 |
| CacheGatewayTest | 5/5 |
| ResponseCacheTest | 4/4 |
| **Total** | **98/98** |

| Verification | Result |
| --- | --- |
| Java version | 25.0.5.1 |
| Test failures / errors / skipped | 0 / 0 / 0 |
| Maven clean verify | BUILD SUCCESS |
| Executable JAR packaging | Successful |
| API key hash verification | Passed |
| Cross-tenant key revocation prevention | Passed |
| Revoked credential rejection | Passed |
| Flyway V1–V3 | Successfully applied |
| Tenant-specific monthly billing | Passed |
| Exact cost and price snapshot verification | Passed |
| Rejected requests and simulated provider failure billing | Passed |
| Request ID matches persisted billing row | Passed |
| Concurrent HTTP budget experiment | 5 accepted, 15 rejected, zero overspending |
| Settlement rollback and month consistency | Passed |
| Previous development billing records | Preserved |

Response-caching checkpoint build duration: 21.592 s. This is not a performance benchmark.

### Phase 8 — Provider Resilience Verification

Local `mvn clean verify` completed with BUILD SUCCESS and an executable JAR, total build duration 31.311 s. Aggregating all Surefire XML reports confirmed 117 executed tests, zero failures, zero errors and zero skipped. Provider resilience added 19 tests to the previously verified 98.

| New test class | Test count |
| --- | ---: |
| CircuitBreakerTest | 4 |
| ResilientLlmProviderTest | 12 |
| ProviderFailoverIntegrationTest | 1 |
| ProviderTimeoutIntegrationTest | 1 |
| ProviderTotalFailureIntegrationTest | 1 |
| **New total** | **19** |
| **Verified full-suite total** | **117/117** |

Reproduce the executed total from the existing build reports:

```bash
python3 -c 'import glob,xml.etree.ElementTree as E; r=[E.parse(p).getroot() for p in glob.glob("target/surefire-reports/TEST-*.xml")]; print({k:sum(int(x.get(k,0)) for x in r) for k in ("tests","failures","errors","skipped")})'
```

Observed report summary: 117 tests, 0 failures, 0 errors, 0 skipped. Tests exercise circuit transitions and stale completions, recovery, routing and non-retry policy, bounded capacity and interruption, and authenticated accounting across fallback, timeout, and total failure.

The test suite covers status and chat endpoints, invalid prompts, malformed JSON, request correlation, sensitive-data leakage regressions, simulated provider failures, configuration validation, thread interruption, Flyway migrations, database integrity constraints, authentication, authorization, tenant isolation, and API key lifecycle operations. The billing phase additionally verifies UTF-8 token
estimation, exact and very small decimal costs, invalid prices, large token
counts, ledger persistence, multi-key aggregation, tenant identity spoofing,
month filtering, composite ownership constraints, duplicate request IDs,
incorrect costs, and simulated provider and database-operation failure handling.
The budget-enforcement phase adds exact-budget acceptance and rejection, concurrent requests across two keys,
pending reservation accounting, release, smaller actual charges, duplicate and
invalid settlement protection, rollback, historical costs, UTC-month consistency,
tenant ownership, zero-cost requests, output-bound enforcement, and cleanup failure
and interruption handling. The distributed rate-limiting phase adds 11 tests for shared organization quotas, independent tenants, dual-counter admission, concurrency, expiry, authentication throttling, malformed Redis state, and rejection before budget/provider work.

The response-caching phase adds 17 tests covering exact prompt/provider/tenant identity, shared
organization cache across active keys, expiry, zero charges on hits, exhausted
budgets, quota ordering, revocation, cache read/write failure handling,
oversized cache values, and non-population after provider or settlement failure.

### Phase 9 — Observability Verification

The supplied local Surefire summary confirms 128 tests executed, 0 failures,
0 errors, 0 skipped. The executable application was run in the authenticated
performance experiment.

| New test class | Passed |
| --- | ---: |
| ChatMetricsTest | 6/6 |
| ChatMetricsFilterTest | 3/3 |
| ObservabilityIntegrationTest | 2/2 |
| **Additional tests** | **11/11** |
| **Full suite** | **128/128** |

Coverage includes fixed metric vocabulary, coherent snapshots, bounded
rejection classification, histogram boundaries, successful route/attempt
metadata, concurrent updates, filter scope and exceptional completion,
administrator-only metrics access, quota/budget/cache/authentication
classification and sensitive-data exclusion. Both HTTP workloads returned
120/120 successful responses. The script verified actual request-thread type,
ledger/metrics agreement, request-ID correlation and sensitive-log checks.
Independent PostgreSQL queries confirmed 136 settled rows per measured
organization (272 overall including warm-up), zero charge for each probe
organization, and no RESERVED rows for the four experiment organizations.

### Phase 10 — Release Hardening Verification (Initial Checkpoint)

Local developer verification on Apple Silicon macOS, Temurin 25.0.5.1,
Spring Boot 4.0.10, PostgreSQL 16.16 and Redis 7. Full Maven Wrapper
`clean verify` succeeded in 28.957 seconds; this is build duration, not a
performance benchmark.

| Check | Observed result |
| --- | --- |
| Automated tests | **139 passed**, 0 failures, 0 errors, 0 skipped |
| New tests | 6 release integration, 4 body-limit, 1 unexpected-failure test |
| Spotless | 64 Java files compliant; 0 changes needed |
| Multi-stage Java 25 container | Built successfully after installing unzip |
| Application runtime UID | 10001 (non-root) |
| PostgreSQL / Redis | Both healthy; application served smoke traffic |
| Declared and chunked oversized body | HTTP 413 |
| Unsupported encoding | HTTP 415 |
| Unauthenticated oversized body | HTTP 401 |
| Tenant recovery request | HTTP 403 |
| Recovery with active key | HTTP 409 |
| Last-key revocation and administrator recovery | HTTP 204 / 201 |
| Revoked key after recovery | HTTP 401 |
| Administrator-only / safe aggregate metrics | Passed |
| Successful settled calls in smoke | 2 |
| Simulated cost (USD) | 0.000036 |
| Outstanding reservations (USD) | 0 |

The real HTTP smoke script reported every check passed. Billing amounts and
reservation state were checked through the usage API. No paid provider calls
were made. The container was smoke-tested before the final formatting-only
pass; the full Java 25 suite and formatter passed afterward.

Two setup issues were corrected: Maven Wrapper's ZIP checksum requires unzip
in the build image (otherwise Wrapper 3.3.4 can choose a tar.gz archive);
and the formatter must run under the intended Java 25 JDK rather than the
developer's default JDK 27. The checksum was retained. The initial Java 27
test execution also passed 139 tests, but the formatting stage failed; the
subsequent Java 25 verification succeeded. This was the initial local
release-hardening checkpoint; the subsequent CI and security verification
below supersedes its local-only status.

### Final Alpha Verification

The release-hardening suite grew from 139 to **143 tests** after adding four
header-only authentication regressions to `TenantSecurityTest`.

| Check | Final observed result |
| --- | --- |
| Java 25 Maven clean verify | 143 passed; 0 failures, 0 errors, 0 skipped |
| Spotless | 64 Java files compliant |
| GitHub Actions CI | [Passed](https://github.com/abhinavsingh6909/GuardRail/actions/runs/50515502081) at `201b2f5` |
| CodeQL execution | [Passed](https://github.com/abhinavsingh6909/GuardRail/actions/runs/50515502152) with explicit Java 25 build |
| Docker application | Built and ran as UID 10001; PostgreSQL and Redis healthy |
| Release HTTP smoke | All nine checks passed; two settled calls, USD 0.000036 simulated cost, zero outstanding reservations |

The CSRF configuration finding was reviewed and accepted by the maintainer
for the current non-browser, explicit API-key-header authentication model.
The four regressions cover credentials in cookies or request parameters,
session isolation, no session creation, and denied permission for untrusted
cross-origin preflight. See [SECURITY.md](SECURITY.md). This is a documented
exception, not a claim that CSRF is enabled or that all security risks are fixed.

Dependency review reruns succeeded, and the maintainer's GitHub views showed
no open Dependabot or secret-scanning alerts. These checks are not a complete
transitive dependency, container-image or production security audit. No paid
provider API calls were made.

### Manual Billing Verification

| Organization | Successful requests | Input tokens | Output tokens | Simulated cost (USD) |
| --- | ---: | ---: | ---: | ---: |
| BillingAI | 2 | 3 | 15 | 0.000033000000 |
| FinanceAI | 1 | 1 | 7 | 0.000015000000 |
| Total | 3 | 4 | 22 | 0.000048000000 |

HTTP usage responses matched the persisted PostgreSQL totals. All three
successful request IDs matched their ledger entries. No paid API was invoked.

### Manual Budget Concurrency Verification

One local application instance, PostgreSQL 16.16, Java 25.0.5.1, simulated
provider delay of 250 ms, two API keys for one fresh organization, and 20
client threads released together. Each `Hello` request had an estimated
charge of $0.000018000000; the organization's budget was $0.000090.

| Metric | Observed result |
| --- | ---: |
| Concurrent HTTP requests | 20 |
| HTTP 200 | 5 |
| HTTP 429 (`BUDGET_EXCEEDED`) | 15 |
| Successful input tokens | 10 |
| Successful output tokens | 40 |
| Settled expenditure (USD) | 0.000090000000 |
| Pending reservations (USD) | 0.000000000000 |
| Remaining budget (USD) | 0.000000000000 |
| Overspending (USD) | 0.000000000000 |

PostgreSQL confirmed five settled reservations, five matching ledger rows,
matching accounting months, and zero outstanding reservations. The earlier billing experiment's three
billing records were preserved. This is a local correctness experiment, not
a throughput benchmark or a multi-instance load test.

### Manual Distributed Rate-Limit Verification

Two local Java application instances on ports 8080 and 8081 shared one Redis and PostgreSQL deployment. Both used RPM=5, TPM=50, authentication RPM=600, and a simulated provider delay of 250 ms. Two distinct API keys shared an organization's quota during a 20-request concurrent HTTP experiment.

| Metric | RPM experiment | TPM experiment |
| --- | ---: | ---: |
| Successful requests | 5 | 2 |
| Input tokens | 5 | 19 |
| Output tokens | 35 | 31 |
| Total tokens | 40 | 50 |
| Redis counter | `5:40` | `2:50` |
| Simulated settled cost (USD) | 0.000075000000 | 0.000081000000 |

The RPM experiment returned 5 HTTP 200 and 15 HTTP 429 responses. The separate TPM experiment admitted a 42-token request, rejected a 10-token request, admitted an 8-token request, and rejected another 8-token request. Both counters had 32 seconds of remaining TTL when inspected. PostgreSQL confirmed zero pending reservations for the experiment organizations.

During a deliberate Redis outage, the public status endpoint returned 200 and a credential-bearing request returned 503 `RATE_LIMIT_UNAVAILABLE`. After Redis became healthy, the client briefly continued returning 503 while reconnecting. Both application logs recorded reconnection at approximately 02:40:42 IST; subsequent requests with invalid credentials returned 401 on both ports without restarting either application. The final Redis scan found no old chat keys after the restart. Natural expiry is separately covered by an automated test; the post-restart scan alone does not establish natural expiration.

This is a local correctness and recovery experiment with simulated provider charges, not a throughput or availability benchmark. No real API charges were incurred.

### Manual Exact-Match Cache Verification

Two local Java instances on ports 8080 (disabled) and 8081 (enabled), sharing
PostgreSQL and Redis, with default simulated pricing, 250 ms provider delay,
RPM=120, TPM=120000, and cache TTL=300 seconds. Each fresh organization sent
10 sequential identical `Hello` requests; a third organization tested isolation.

| Metric | Disabled | Enabled |
| --- | ---: | ---: |
| Successful HTTP chat requests | 10 | 10 |
| Settled provider calls | 10 | 1 |
| Cache hits | 0 | 9 |
| Simulated cost (USD) | 0.000180 | 0.000018 |
| Median HTTP latency (all baseline requests / cache hits only) | 281.42 ms | 5.47 ms |

Estimated avoided simulated cost: $0.000162 (90%); cache hit rate: 90%.
Cache-hit median HTTP latency was approximately 51.4 times lower than the
baseline median in this specific experiment. The third tenant produced an
independent MISS; Redis showed separate organization keys with remaining TTLs
of 266 and 267 seconds. PostgreSQL confirmed 10, 1 and 1 ledger rows for the
baseline, cached and isolation organizations respectively, and zero pending
reservations for all three. No real LLM calls or charges occurred.

Reproduction: start PostgreSQL and Redis with Docker Compose; build the JAR
using Java 25, then run two instances with the same administrator credential
and the configuration above (set `--server.port=8080 --guardrail.cache.enabled=false`
and `--server.port=8081 --guardrail.cache.enabled=true --guardrail.cache.ttl-seconds=300`
respectively; both use `--guardrail.provider.mode=SUCCESS --guardrail.provider.delay-ms=250`).
Create fresh organizations using the administrator endpoint, send ten sequential
authenticated identical prompts to each instance, and compare chat responses,
HTTP timing, monthly usage, Redis TTL, and PostgreSQL ledger totals. Verify
a third tenant's first request is a MISS.

This is a small local simulation with artificially induced provider latency;
it is not a production performance benchmark or a prediction of paid savings.

### Manual Provider Resilience Verification

Apple Silicon MacBook, Java 25 project, local PostgreSQL/Redis Docker Compose. The demo starts three configurations sequentially on port 8080, creates fresh tenants, checks authenticated HTTP responses and validates usage; independent SQL queries confirmed the ledger and reservation results.

| Scenario | Successful HTTP responses | Settled | Released | Pending | Simulated cost (USD) |
| --- | ---: | ---: | ---: | ---: | ---: |
| Primary unavailable, fallback healthy (5 requests) | 5 | 5 | 0 | 0 | 0.000090 |
| Primary timeout, subsequent fallback (2 requests) | 1 | 1 | 1 | 0 | 0.000018 |
| Both unavailable (2 requests) | 0 | 0 | 2 | 0 | 0 |
| **Total** | **6** | **6** | **3** | **0** | **0.000108** |

Primary-outage experiment: the primary had a configured 250 ms artificial delay, a two-failure circuit threshold and 60-second cooldown. The first two calls attempted the primary and fell back; the last three skipped the open circuit. All five returned HTTP 200. Median HTTP latency was 285.41 ms when the primary was attempted (n=2) and 12.14 ms when skipped (n=3), a 95.7% reduction for this tiny local simulated workload.

Timeout experiment: primary delay 3000 ms, attempt wait 250 ms, threshold one. First request returned HTTP 504 in 290.38 ms with zero settled charges. Next request returned HTTP 200 via fallback and settled once. Both-unavailable experiment: two HTTP 503 responses, no settled charges. All six ledger rows across the experiment belonged to `simulated-fallback`; no outstanding reservations remained.

Reproduce from the repository root with Docker running and port 8080 free:

```bash
docker compose up -d --wait
mvn clean verify
export GUARDRAIL_ADMIN_KEY="$(cat "$HOME/.guardrail/admin-key")"
python3 -u scripts/day12-demo.py
```

Use the actual local administrator key path if different. The script creates fresh local development organizations and starts/stops only its own Java child processes. No paid API calls. This run is a correctness experiment with intentionally injected delays, not a production benchmark or availability guarantee.

## Current Limitations

- Budget enforcement currently applies only to bounded simulated provider calls through the cooperating application services. Real-provider token caps, charge reconciliation, and recovery require additional work.
- Abandoned reservations are intentionally retained until reconciled; automated crash recovery is pending.
- Per-organization locking and on-demand aggregation may become contention or scaling bottlenecks; additional contention profiling and repeated stress testing are pending.
- Token counts and prices are simulated, not actual model tokenization or real provider charges.
- The ledger records successful simulated provider usage; real-provider reconciliation and client retry idempotency are pending.
- Usage is aggregated on demand for the current UTC month; historical usage queries are not exposed through the API.
- Real LLM integration, per-provider pricing, charge reconciliation and semantic caching are pending. Provider routing/failover is opt-in and simulation-only.
- Circuit state and bounded worker capacity are per application instance and shared across tenants; no distributed circuits, automatic retries or true upstream cancellation guarantee. Routed traffic deliberately bypasses caching.
- Exact-match caching is opt-in and organization-wide, with no concurrent miss deduplication, persistent savings aggregate or production data-retention controls.
- Fixed windows allow boundary bursts. Redis quotas are volatile, uniform across organizations, and dependent on one local Redis service; no high availability.
- Socket-peer authentication throttling can affect multiple clients behind a shared proxy and does not stop attacks from many IPs.
- Redis reconnection is not instantaneous; requests can remain fail-closed during recovery.
- Administrator authentication uses a single environment-configured credential.
- All active keys within an organization have equal permissions; granular key scopes and external identity verification for administrator-assisted recovery are pending.
- Authenticated synchronous POST body size is capped at 32 KiB. Production TLS, general streaming/body admission controls, and granular authentication policy remain pending.
- Key revocation prevents subsequent authentication but does not cancel already authenticated requests.
- Simulation configuration requires a restart, and status checks do not verify dependency health.
- Operational metrics are process-local, volatile, chat-only, and not durable accounting. Successful-response route/attempt counters omit failed provider attempts. No external metrics collector, distributed aggregation or comprehensive tracing. The single-run local benchmark is not a production capacity claim.
- Comprehensive security review and production deployment configuration are pending.

## Documentation

- [Development Roadmap](ROADMAP.md)
- [Development Progress](PROGRESS.md)
- [ADR-001: Safe API Error Handling and Request Correlation](docs/decisions/ADR-001-safe-error-handling.md)
- [ADR-002: Deterministic Provider Failure Simulation](docs/decisions/ADR-002-provider-failure-simulation.md)
- [ADR-003: PostgreSQL Persistence](docs/decisions/ADR-003-postgresql-persistence.md)
- [ADR-004: API Key Authentication and Tenant Isolation](docs/decisions/ADR-004-api-key-authentication.md)
- [ADR-005: Simulated Token Accounting and Billing Ledger](docs/decisions/ADR-005-token-accounting-and-billing.md)
- [ADR-006: Concurrency-Safe Budget Enforcement](docs/decisions/ADR-006-budget-enforcement.md)
- [ADR-007: Redis Distributed Rate Limiting](docs/decisions/ADR-007-distributed-rate-limiting.md)
- [ADR-008: Tenant-Isolated Exact-Match Response Caching](docs/decisions/ADR-008-exact-match-response-caching.md)
- [ADR-009: Simulation-Only Provider Resilience](docs/decisions/ADR-009-provider-resilience.md)
- [ADR-010: Bounded Operational Metrics](docs/decisions/ADR-010-operational-metrics.md)
- [ADR-011: Release Hardening](docs/decisions/ADR-011-release-hardening.md)
- [Architecture](docs/architecture.md)
- [Release checklist](docs/release-checklist.md)
- [Security policy](SECURITY.md)
- [MIT license](LICENSE)
- [Experiment 001: Provider Latency Simulation](docs/benchmarks/001-provider-latency-simulation.md)
- [Experiment 002: Concurrency and Observability](docs/benchmarks/002-concurrency-and-observability.md)

Architecture decisions, technical experiments, and benchmark results are maintained in `docs/`.

## Project Status

Initial simulated-provider alpha candidate.

The application foundation, provider simulation, structured error handling,
PostgreSQL infrastructure, multi-tenant API key authentication, simulated token accounting, persistent billing, concurrency-safe budget enforcement, Redis-backed rate limiting, opt-in exact-match response caching, opt-in simulated provider resilience, and bounded chat observability are implemented and locally exercised.
Release verification is complete for the tested scope: 143 automated tests, formatter, GitHub CI, CodeQL execution and the non-root Docker smoke experiment. Initial alpha tagging remains pending. Comprehensive dependency/image and production security review is outside the verified scope.

GuardRail is currently intended for local development and testing, not production use.
