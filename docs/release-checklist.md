# Initial Alpha Release Checklist

Phase 10 is the initial implementation milestone for a simulated-provider
gateway. It is not certification for production service.

## Verified locally

- [x] Maven Wrapper and distribution checksum retained.
- [x] Java 25 selected; Spotless check passes (64 files).
- [x] Maven clean verify: 143 tests, zero failures/errors/skipped.
- [x] Docker app profile builds and starts; container UID 10001.
- [x] HTTP release smoke passes: declared/chunked body limits, encoding rejection,
      authentication order, key recovery/revocation, protected metrics and exact
      simulated financial accounting.
- [x] No outstanding reservation balance in the final smoke experiment.
- [x] Four additional authentication regression tests cover the non-browser
      header-only threat model.

## Verified on GitHub

- [x] Implementation and security-regression commits pushed to main.
- [x] [CI](https://github.com/abhinavsingh6909/GuardRail/actions/runs/50515502081)
      and [CodeQL](https://github.com/abhinavsingh6909/GuardRail/actions/runs/50515502152)
      passed at the verified source checkpoint `201b2f5`.
- [x] Dependency graph, Dependabot alerts, private vulnerability reporting,
      secret scanning and push protection enabled, as reported by the maintainer.
- [x] Dependency review reruns passed; no open Dependabot or secret-scanning
      alerts shown in the maintainer's review.
- [x] CSRF finding reviewed and accepted for explicit key-header-only
      authentication; see [security policy](../SECURITY.md).

## Publication

- [ ] Review and commit the final documentation; check the staged diff for
      credentials, private reports, database dumps and generated build files.
- [ ] Confirm CI and CodeQL on the release commit.
- [ ] Create and push the annotated tag `v0.1.0-alpha.1`.
- [ ] Publish a GitHub pre-release with the simulated scope and known limitations.

## Deferred beyond this alpha

Comprehensive direct/transitive dependency and base-image vulnerability review,
full compiler/toolchain diagnostic review, production security assessment, TLS,
real-provider adapters, payment/charge reconciliation and deployment hardening.
A passing scanner or smoke test does not establish absence of vulnerabilities.

No release artifacts are published automatically by CI. This is deliberate.
