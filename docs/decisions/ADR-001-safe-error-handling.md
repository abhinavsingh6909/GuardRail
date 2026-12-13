# ADR-001: Safe API Error Handling and Request Correlation

## Status

Accepted

## Date

2026-12-13

## Context

During validation testing, Spring MVC's default
exception resolver logged the full rejected
4,001-character prompt.

In an AI gateway, prompts may contain confidential
business information, source code, or personal data.

Raw input logging creates unnecessary exposure of
sensitive information.

## Decision

Use centralized exception handlers for request
validation and unreadable request bodies.

Return structured error responses containing:

- Application error code
- Controlled error message
- Server-generated request identifier

Use a servlet filter to generate UUID request IDs
and establish MDC context.

Restore or remove request-specific context in a
finally block after downstream processing.

Log controlled error codes and request identifiers
instead of raw request or exception contents.

## Alternatives Considered

1. Disable validation warning logs entirely.
   Rejected because useful diagnostic information
   would be lost.

2. Implement exception handling in each controller.
   Rejected because of duplication and inconsistent
   error responses.

3. Log complete exceptions and redact them later.
   Rejected because sensitive data could already
   have entered the logging pipeline.

## Consequences

Benefits:

- Consistent error responses for handled failures.
- Reduced sensitive-data exposure.
- Improved request-level traceability.
- Centralized error-handling policy.

Trade-offs:

- Additional application code and tests.
- Explicit handling required for new error types.
- MDC propagation requires additional consideration
  for asynchronous execution.

## Verification

Four automated regression tests verify structured
errors, request identifiers, and sensitive-input
protection.

All ten existing and new automated tests pass.

## Limitations

The current guarantees apply to the tested validation
and malformed-request-body paths under the current
logging configuration.

This is not a comprehensive application security audit.
