# Security policy

GuardRail is an educational local-development gateway with simulated providers,
not a production-ready service. Use only test data and disposable credentials.
Do not expose the local HTTP ports on the public internet.

Report suspected security problems privately through GitHub's private
vulnerability reporting feature if enabled, rather than posting credentials,
exploitable details or confidential data in a public issue. If it is not
enabled, use a minimal public issue requesting a private contact channel,
without including sensitive details.

No production service, formal security SLA, or comprehensive vulnerability
audit is represented by this project. The dependency-review workflow reviews
changes in pull requests; enable repository dependency graph and Dependabot
alerts and inspect them before release.

Keep admin keys out of version control. Real provider integrations, TLS,
distributed tracing and durable recovery/reconciliation remain future work.
