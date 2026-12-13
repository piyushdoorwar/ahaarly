# Contributing

Ahaarly is built spec-first. `spec/` is the source of truth; start with
[spec/README.md](spec/README.md).

1. Describe the behaviour change as an edit to the relevant spec file, and commit it on
   its own (`spec: ...`).
2. Implement it, citing requirement IDs where it helps.
3. Add unit tests for acceptance criteria marked *(test)*; name the test after the ID.
4. Assess architecture impact ([ARCH-01](spec/01-architecture.md#architecture-documentation-maintenance)).
   For any changed architectural service, connection, data flow, boundary, deployment
   path or learning lifecycle, update the affected editable draw.io source, SVG and
   README Mermaid/reference text in the same implementation change. Verify the diagrams
   against the code and deployment configuration; no changes are needed for internal-only
   refactors. Follow the [diagram maintenance checklist](docs/architecture/README.md).

## Setup

- JDK 21 (builds target Java 17) and the Android SDK (platform 37.2, build-tools 36).
- `local.properties` with `sdk.dir=...` (not committed).
- Once per clone: `git config core.hooksPath .githooks` (runs the public guard).

```bash
./gradlew assembleSiteDebug assemblePlayDebug testSiteDebugUnitTest testPlayDebugUnitTest lintSiteDebug lintPlayDebug
```

## Never commit

API keys, keystores or signing passwords, real food logs, backups, screenshots or photos
with personal data. `scripts/public_guard.py` checks for these on commit, on push and in CI.
