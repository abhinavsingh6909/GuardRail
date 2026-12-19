# Initial release checklist

Day 14 is the final scheduled implementation milestone, not certification
for production service.

## Local verification

- [x] Clean Day 13 checkout and release patch applied.
- [x] Official Maven Wrapper generated and distribution checksum present.
- [x] Java 25 selected; Spotless apply and check pass (64 files).
- [x] Full Maven verify: 139 tests, zero failures/errors/skipped.
- [x] Docker app profile builds and starts; container UID 10001.
- [x] Declared and chunked body limits, safe errors, administrator recovery,
      revoked key rejection, financial/metrics consistency smoke passes.
- [ ] Review remaining compiler, Flyway, IDE, Mockito, Netty and JVM diagnostics.
- [ ] Review dependency tree, GitHub dependency graph/Dependabot alerts,
      direct and transitive vulnerability reports, base image risk.
- [ ] No credentials, private reports, database dumps or generated build
      files in tracked changes.

## GitHub

- [x] Update documentation with actual local results.
- [ ] Commit Day 14 after staged-file review.
- [ ] Push both Day 13 and Day 14 together to main.
- [ ] Verify remote commit and GitHub Actions result.
- [ ] Enable private vulnerability reporting and Dependabot alerts in repo settings.
- [ ] Tag v0.1.0-alpha.1 only after CI succeeds; clearly label simulated scope.

No release artifacts are published automatically by CI. This is deliberate.
