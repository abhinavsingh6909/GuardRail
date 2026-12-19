# ADR-011: Release hardening and local deployment

- Status: Implemented; local verification, remote CI and CodeQL execution passed; alpha publication pending
- Prior checkpoint: verified observability implementation (128/128 locally passing tests)

## Context

Earlier increments proved authentication, tenant isolation, financial accounting,
quota, cache, resilience and local performance against simulated providers.
Before a first portfolio release, enforce reproducible builds, reduce known
diagnostics, package the app, and address concrete request/key lifecycle gaps.
Do not redesign the existing billing or rate-limit path.

## Decisions

### Synchronous HTTP body limit

Place a bounded POST-body filter inside the Spring Security chain after
authorization. Reject Content-Length over 32 KiB immediately, and independently
read no more than 32 KiB plus one byte regardless of declared length or chunked
transfer. Only identity content encoding is accepted, because a compressed
wire-size cap would not bound decompressed size. Reject oversize bodies with
413 REQUEST_BODY_TOO_LARGE and unsupported encoding with 415
UNSUPPORTED_CONTENT_ENCODING. Include server request IDs and finite metric
labels. Buffer accepted bytes for synchronous MVC JSON processing.
Anonymous/disallowed requests are rejected before the application reads a body.
Existing 4000-character validation still applies. Rejecting content before
deserialization also prevents provider calls, reservations and billing.

The size cap is separate from Tomcat's 16 KiB header cap and connection timeout.
This is not a global memory/admission bound or a complete protection against
slow/distributed clients. The servlet container may discard unread network
bytes itself. Asynchronous streaming, uploads, compressed request bodies,
public TLS and upstream proxy limits are out of scope.

### Key revocation and recovery

A compromised last key must be revocable. Permit final-key revocation as
before. Add administrator-only POST
/api/v1/admin/organizations/{organizationId}/recovery-key (no request JSON).
Recovery is possible only if the organization has no active keys; otherwise
return 409 ACTIVE_KEYS_EXIST. Unknown organizations return 404. Issue a
fresh random credential with only its hash stored; response contains
no-store. Do not reactivate revoked keys, create another organization, or
reset financial state.

Serialize key creation, revocation and recovery for an existing organization
with the same PostgreSQL organization row lock used by budget transactions.
Recheck that the calling tenant principal remains active after acquiring the
lock before mutating keys. READ COMMITTED and a separate active-key query
after the lock ensure concurrent recoveries cannot both issue a replacement.
Onboarding creates a new organization and initial key in one transaction.
In-flight provider/usage operations are not cancelled by a later revocation.

Alternative rejected: refusing final-key revocation, which can force an
organization to keep a compromised credential active. Recovery relies on a
single trusted administrator key; granular scopes, administrative audit
history and external identity verification are future work.

### Safe unexpected failures

Preserve specific typed handlers. For unexpected MVC runtime failures, return
a controlled 500 INTERNAL_ERROR and log only a stable code and correlated
request ID, not raw exception text or stack traces. Spring Security exceptions
remain under its security handling; recognized framework client-status
exceptions retain a controlled 4xx status. Disable container error-message,
stack trace, exception and binding-error serialization. This does not prove
that all third-party/container logs are free of confidential information.

### Build and packaging

Use official Maven Wrapper scripts (Maven 3.9.9, Wrapper plugin 3.3.4,
distribution checksum verified on generation); Java 25 and the existing
Spring Boot 4.0.10 dependency management. Apply Spotless/Google Java Format
(AOSP) and enforce a Maven verify check. Explicit Mockito test JVM agent
avoids dynamic attachment; use Boot-managed Netty's macOS native resolver
in architecture-specific profiles. Fix explicit duplicate/unused imports.
Testcontainers factory resources are Spring-managed; suppress only the
known resource-lifecycle false-positive diagnostic on those bean methods.
No blanket warning suppression or unverified application dependency upgrade.

Build the application in a Java 25 multi-stage Dockerfile; run the JAR as UID
10001, no Linux capabilities, no-new-privileges, read-only filesystem, writable
temporary storage. The opt-in app Compose profile connects to PostgreSQL and
Redis over the internal network and binds the published application port to
local loopback. Secrets remain environment configuration. Base image tags
are major-version tags, not immutable digests; dependency and image
vulnerability review remains necessary.

### CI and release ownership

Use read-only GitHub Actions permissions, full commit pins for official
actions, clean Maven verification, Testcontainers and a real container
smoke test. Dependency review runs on pull requests; Dependabot proposes
weekly updates. Repository alerts depend on enabled GitHub settings; this
configuration is not a complete dependency/image security audit.
The user selected MIT for the project source. Third-party dependencies and
generated wrapper scripts retain their respective licenses. Tag an initial
pre-release only after local verification and a successful CI run.

## Verification plan

- Preserve the 128 existing tests and add eleven hardening tests (target 139).
- Verify declared, unknown and chunked body handling; authentication order,
  compression rejection, no ledger side effects, safe error correlation.
- Verify last-key revocation, admin-only recovery, conflict with existing active
  keys, old credentials rejected and concurrent recovery issuing one key.
- Run wrapper format apply/check, complete Maven suite and non-root Docker
  application smoke. Inspect remaining diagnostics instead of claiming
  that every warning has disappeared.
- Check dependency alerts, run CI on push and complete documentation with
  measured output before release.

## Observed verification

At the initial release-hardening checkpoint, Java 25.0.5.1 Maven clean verify succeeded in 28.957 s,
with 139 tests, zero failures/errors/skipped and all 64 Java files clean.
Docker built successfully after adding curl and unzip to the build stage;
wrapper ZIP checksum validation remains enabled. A prior Java 27 run passed
tests but failed the formatter; explicitly selecting Java 25 resolved it.
The container ran as UID 10001 and the HTTP smoke experiment passed declared
and chunked limits, encoding rejection, authentication order, key recovery,
revocation and protected aggregate metrics. Exactly two settled simulated calls
cost USD 0.000036; outstanding reservation amount was zero, as reported by
usage API.

Final verification added four header-only authentication regressions, yielding
143 passing tests, zero failures/errors/skipped and 64 format-compliant Java
files. Remote CI (run 50515502081) and CodeQL (run 50515502152) succeeded at
`201b2f5`; a fresh local non-root container smoke test also passed. The
maintainer accepted the disabled-CSRF alert for the explicit header-only,
non-browser design documented in [SECURITY.md](../../SECURITY.md).
The finding is a documented exception, not a claim of code remediation.
Comprehensive dependency/image and production security review remains deferred.

## Limitations

Local development only; no real LLM costs or production-capacity claims.
No migrations or durable accounting model changes in this increment.
Publish the pre-release only after reviewing the final documentation and confirming CI on the release commit.
