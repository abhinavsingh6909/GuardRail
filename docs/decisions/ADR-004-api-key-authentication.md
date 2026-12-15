# ADR-004: API Key Authentication and Tenant Isolation

## Status

Accepted

## Date

2026-12-15

## Context

GuardRail serves multiple organizations that require
independent access credentials, budgets, usage records,
and resource policies.

Unauthenticated access would prevent reliable tenant
identification and authorization.

## Decision

Use Spring Security with stateless API key authentication.

Generate API keys using 256 bits of cryptographically
secure random data.

Store SHA-256 hashes rather than raw API keys.

Authenticate through indexed PostgreSQL hash lookups.

Separate administrator and tenant permissions.

Derive tenant identity from the authenticated principal.

Enforce resource ownership within database queries.

Support API key revocation using a revocation timestamp.

Return raw API keys only when they are issued.

## Alternatives Considered

1. Plaintext API key storage.

   Rejected because database exposure could directly
   reveal usable credentials.

2. JWT-based authentication.

   Deferred because immediate database-backed key
   revocation better fits the current requirements.

3. Custom authentication without Spring Security.

   Rejected in favor of established authentication
   and authorization infrastructure.

4. Client-supplied organization identifiers.

   Rejected because clients must not determine their
   own trusted tenant identity.

## Consequences

Benefits:

- Database-backed credential verification.
- Reduced credential exposure in persistent storage.
- Explicit tenant identity and authorization.
- Revocable API keys.
- Centralized endpoint access policies.
- Indexed authentication queries.

Trade-offs:

- Database lookup required for authentication.
- Authentication depends on database availability.
- Administrator credential management requires
  additional production infrastructure.
- All active tenant keys currently have equal permissions.

## Verification

Fifteen security integration tests verify authentication,
authorization, hashed credential storage, tenant isolation,
key revocation, and credential leakage prevention.

All thirty-six automated tests passed.

Manual testing confirmed that an authenticated tenant
cannot revoke another organization's API key.

## Limitations

Current implementation is intended for local development.

Production TLS, authentication throttling, granular
key permissions, and administrator identity management
remain future work.
