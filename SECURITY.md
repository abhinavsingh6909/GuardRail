# Security policy

GuardRail is an educational local-development gateway with simulated providers,
not a production-ready service. Use only test data and disposable credentials.
Do not expose the local HTTP ports on the public internet.

Report suspected security problems privately through GitHub's private
vulnerability reporting feature, rather than posting credentials,
exploitable details or confidential data in a public issue. If it is not
enabled, use a minimal public issue requesting a private contact channel,
without including sensitive details.

No production service, formal security SLA, or comprehensive vulnerability
audit is represented by this project. The dependency-review workflow reviews
changes in pull requests; enable repository dependency graph and Dependabot
alerts and inspect them before release.

Keep admin keys out of version control. Real provider integrations, TLS,
distributed tracing and durable recovery/reconciliation remain future work.

## CSRF threat model

GuardRail currently targets non-browser API clients. Authentication
requires an explicit X-API-Key or X-Admin-Key header on each request.
Cookie-based authentication, session authentication, HTTP Basic and
form login are not supported.

Spring CSRF token enforcement is intentionally disabled for this
authentication model. CodeQL alert #1 identifies this configuration. The maintainer reviewed and
accepted it for the current authentication model; it was not a code remediation.

Four additional regression tests in `TenantSecurityTest` verify that:

- Tenant and administrator credentials in cookies or request parameters
  cannot authenticate requests.
- An existing HTTP session cannot grant administrator access.
- Successful tenant authentication does not create a session.
- Untrusted cross-origin preflight requests do not receive CORS permission.

This decision is specific to the current non-browser API architecture.
Reassess CSRF protection before adding browser-based authentication,
automatically attached credentials, or a browser dashboard.
