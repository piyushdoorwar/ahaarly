# 11 Release and public repo

Status: Approved (RL-27 shared contract tests CI verified. RL-28 CI verified; RL-29 secure-store and manual restore tests implemented; CI acceptance pending. Remaining: RL-14 Play app signing, PL-Q9, RL-26 worker HTTP, credential and authoritative session lifecycle regression tests implemented (CI acceptance pending), RL-30 PostgreSQL sign-in, quota and real deletion serialization retry CI verified; staged migration upgrade regression implemented (CI acceptance pending))

## Identity

- RL-01 `applicationId` and `namespace` are `com.piyushdoorwar.ahaarly`, fixed forever
  (changing it breaks upgrades and Health Connect permissions).
- RL-02 Version name comes from the git tag (`v0.1.0` -> `0.1.0`); version code is derived
  as `major*10000 + minor*100 + patch`. Local builds use `0.0.0-dev` / 1.

## CI (`ci.yml`, branch pushes and pull requests)

- RL-03 Gradle wrapper validation, public guard (`--history`), `assembleDebug`,
  `testDebugUnitTest`, `lintDebug`. Upload the debug APK as an artifact (14 days).
  Run the backend, telemetry Worker, and website checks in the same CI run (PB-05, OB-01).
- RL-03a The public guard runs on every push and pull request. The Android job runs only
  when Android sources or build files change; the backend and website job only when
  `backend/`, `site/`, `telemetry/` or the CI scripts change. A change limited to `spec/`,
  Markdown files, `ui-preview/`, the Git hooks, or repository templates runs neither.
  Any path the rules do not know runs both, and so does a push whose previous commit is
  unknown (a new branch). *(test: changed-area rules)*
- RL-03b Every release stage that deploys to AWS runs in the GitHub `production`
  environment, so the repository records each release as a production deployment. Its
  deployment policy allows `main` for manual dispatch and tags matching `v*.*.*` for
  automatic releases; the release workflow validates the exact version format and tag
  ancestry before deployment.

## Release (`release.yml`, automatic tags and manual dispatch from `main`)

- RL-04 Build `assembleRelease` with R8 on, signed with the keystore from the `production`
  environment (or repo) secrets: `AHAARLY_KEYSTORE_BASE64`, `AHAARLY_KEYSTORE_PASSWORD`,
  `AHAARLY_KEY_ALIAS`, `AHAARLY_KEY_PASSWORD`. Keep signing secrets out of job-level `env`
  and scope them to step-level `env` on only the keystore decode and release signing steps.
  The Android release runs as parallel jobs on the tagged commit: unit tests and the
  Room schema check (`android_tests`), the Site APK signed with the release key
  (`android_site`) and the Play AAB signed with the upload key (`android_play`). Each
  signing job decodes only its own keystore to the runner temp dir and deletes it
  immediately after the signing step, and verifies its own signature and certificate pin.
  The `android` collect job runs only when all three succeed (`needs`), writes `SHA256SUMS`
  and uploads the `android-release` artifact that publication reads; so nothing is
  collected, published or deployed from a commit whose tests failed, and a failed signing
  job stops the release. Pin workflow actions to full commit SHAs.
  **Certificate pins are required (RV-Q4, decided 2026-12-20).** The repository variables
  `AHAARLY_RELEASE_CERT_SHA256` (the Site APK's release key) and `AHAARLY_UPLOAD_CERT_SHA256`
  (the Play AAB's upload key) hold the expected certificate SHA-256 digests, as 64 hex digits
  (case and separators ignored). They are public fingerprints, so they are variables, not
  secrets. Each signing job compares its signed output's certificate digest with its
  variable and **fails when the variable is unset or empty, or the digests differ**; today an
  unset variable skips the check and only prints the digest. The error names the variable and
  prints both digests. Digest comparison is of the APK or AAB's signing certificate, never of
  a keystore password or file. The first values come from the digests of the last good release
  (v0.24.0): the release key from `apksigner verify --print-certs` on the published APK, the
  upload key from the Play Console app-signing page or the `android_play` log. A planned key
  change updates the variable in the same change, with a decisions entry. `release_preflight.sh`
  (RL-21) also fails before the tag when either variable is missing. *(test: the pin check is a
  small script exercised on match, mismatch, unset and malformed values)*
- RL-05 Create a GitHub Release for the tag with `ahaarly-<version>.apk`, `ahaarly-<version>.aab`,
  `ahaarly-<version>-mapping.txt.gz` (OB-06c) and `SHA256SUMS` attached, and notes generated from the commits since the previous tag.
  The APK signature is checked with `apksigner verify` before upload. Tags below `v1.0.0`
  are marked pre-release.
- RL-05a Tags are `vMAJOR.MINOR.PATCH` only; any other tag fails the workflow. Pushing a
  version tag automatically triggers `release.yml`. Manual dispatch from `main` remains
  available and accepts the tag as input. A separate `main` CI run need not finish first:
  the release workflow tests and builds the exact tagged commit, and gates publication and
  production changes on those checks. All builds and publication files come from the
  tagged commit. The Android jobs (RL-04) feed GitHub publication and website preparation. The
  backend build feeds the database backup, migration, and API rollout independently. Once
  the APK is published and the API is ready, switch the website and updater live and verify
  the release: `latest.json` names the tag and the GitHub `apk_url` (SU-05a), and both the
  site copy and the GitHub asset match its SHA-256 and size (PB-07, PB-09).
- RL-06 Without the secrets (forks), the signing step fails with a clear message. The
  release reads eight secrets: the four release-key secrets (RL-04) and the four Play
  upload-key secrets (`AHAARLY_UPLOAD_KEYSTORE_BASE64`, `AHAARLY_UPLOAD_KEYSTORE_PASSWORD`,
  `AHAARLY_UPLOAD_KEY_ALIAS`, `AHAARLY_UPLOAD_KEY_PASSWORD`, RL-14).
- RL-07 README documents creating the keystore and adding the four secrets, and backing the
  keystore up offline (losing it means uninstalling to upgrade).
  `scripts/create_release_keystore.sh` does it interactively: `keytool` prompts for the
  passwords, the keystore is written outside the repo, and the secrets are set with
  `gh secret set` reading from stdin, so no secret lands in a file in the repo or in shell
  history. `scripts/create_upload_keystore.sh` does the same for the Play upload key
  (`~/.android-keys/ahaarly-upload.jks`). Both find `keytool` from `JAVA_HOME` or the
  local JDK when it is not on `PATH`, and must be run in a real terminal (hidden prompts).
- RL-07a A change that makes a workflow read a new secret ships with the script or README
  step that creates it, and the secret is set before that change is merged. Why: the Play
  upload key (RL-14) was required by `release.yml` from 2026-12-10, but its secrets were
  never created, and the first release after it (v0.12.0) failed at the secret check.

## Before and after a release tag

- RL-21 **Preflight before tagging.** `scripts/release_preflight.sh` runs on the developer
  machine before a tag is pushed and stops at the first failure:
  1. the working tree is clean and the local branch equals `origin/main` after a fetch;
  2. every secret `release.yml` reads exists in the repository (names only, from
     `gh secret list`, compared with the names parsed from the workflow, so the list
     cannot drift). A secret that a job passes to a reusable workflow (`uses:`) must exist at
     repository level: that calling job cannot see environment secrets, so an environment-only
     secret would arrive empty (hosted AI keys, 2026-12-16);
  3. the Terms review date (TM-05) is today, after the Terms were read against every
     change since the last tag and updated where needed (the former UL-06 pricing-date
     check is removed because the rate card lives on the server, 24 HA-21);
  4. unit tests for both flavors, the backend unit tests (`dotnet test`, as CI runs them), lint, `public_guard.py --history`, the SQLite upgrade and
     sync-schema tests, release generator tests and DS-24 acceptance evidence check pass.
     `scripts/check_drive_acceptance.py` verifies the recorded device acceptance against
     a fingerprint of the tested sync implementation; the tagged release prepare job
     independently applies the same guard before any deployment. Missing or stale
     evidence blocks promotion once the gate is enforced; until the first Play upload it
     only warns until promotion beyond internal testing (DS-24a);
  5. the CL-05f live Claude check passes on this exact commit; a run that skipped its
     tests, or ran none, fails (06 CL-05f).
  It prints what it checked, never secret values. *(test: secret names parsed from the
  workflow)*
- RL-21a **The preflight never takes the computer down** (operator, 2026-12-31). It runs in its own
  systemd scope with a limit of 6 GB of memory and 1 GB of swap, so if it needs more it fails by
  itself. It first stops idle Gradle daemons (never a busy one) and stops with a message when less
  than 5 GB is free. Gradle and Kotlin share one JVM of 2.5 GB, and each test and lint task runs on
  its own. Idle Gradle daemons end after 10 minutes (`gradle.properties`). Every check of RL-21 still
  runs. Without systemd the other limits still apply.
- RL-22 **A release is finished only when its run is green.** After pushing a tag, watch the
  run until the Verify job passes. A run that fails or never starts (a billing hold, a
  missing secret) is reported at once, not left. Why: v0.11.0's jobs never started
  (Actions billing hold while the repo was private) and it was not noticed, so v0.12.0
  was the next release users could have received.
- RL-23 **Fix a failed release with a new patch tag.** A pushed tag is never moved or
  deleted. A failure that only needs a missing secret or an outage is fixed by re-running
  the failed jobs. A failure in a check that reads the tagged commit (pricing date, tests,
  schema) needs a new commit, so it is released as the next patch version (v0.12.0 failed
  the pricing guard and shipped as v0.12.1). A tag without a GitHub Release is left as it
  is; the next release's notes cover its commits.
- RL-24 **The backend may ship before the app.** RL-05a deploys the backend even when the
  Android build fails, so every backend change keeps working with the latest published
  app: API changes are additive (new fields optional), and migrations do not break the
  previous API version.
- RL-25 **Release work in a shared checkout.** Other sessions may edit and commit in the
  same working copy. Stage files by name, never a directory or `git add -A`, and check
  `git status` right before each commit. Prepare a release on a branch cut from
  `origin/main` and fast-forward `main` to it; do not rewrite commits that are already
  pushed. Why: on 2026-12-11 a spec commit staged with `git add spec/` swept in another
  session's unfinished Drive sync spec, and that commit was pushed before it could be split.
  One exception, decided 2026-12-16: removing `Co-authored-by` trailers that an assistant added
  against the commit rule in CLAUDE.md. That rewrite changes messages only (the tree stays
  identical), keeps a backup branch, is pushed with `--force-with-lease` while no other session
  is working, and the commit-msg hook (`.githooks/commit-msg`) refuses the lines from then on.

## Google Play readiness (later, but not blocked now)

- RL-14 The existing release keystore becomes Play's **app signing key**: it is uploaded to
  Play App Signing when the app is created in Play Console, so site APKs and Play installs
  carry the same signature and a site install can be updated in place by the Play build
  (PL-Q9). A separate **upload key** signs the `.aab` that CI sends to Play; Play re-signs
  it with the app signing key. Both keystores and their passwords live only in CI secrets
  and offline backups, never in the repo. The release workflow builds the site APK and the
  `play` AAB from the same tag.
- RL-15 Permissions: `INTERNET`, `WRITE_NUTRITION`, `READ_NUTRITION`, `RECORD_AUDIO`
  on demand for [dictation](14-chat-interaction.md#mic-dictation), `CAMERA` on demand
  for the in-app camera and barcode scanner (DC-10, BC-02), and in
  the site build only `REQUEST_INSTALL_PACKAGES` for self-update (UP-05, UP-09). No storage
  permissions (Photo Picker and SAF are used), no query-all-packages. Dashboard steps,
  external nutrition and hydration reads and hydration writes follow DH-07 and DH-16.
  Health Connect permissions are exactly eight (PL-Q7): write and read nutrition, write
  and read hydration, read steps, read active calories burned, read weight, read height.
  Body fat, exercise and health data history are not declared. *(test: manifest check)*
- RL-16 The in-app privacy page (HC-02) describes the data shared: text and photos I send
  go to Anthropic's API with my own key. Dictation uses Android speech recognition. The
  camera is used while its capture or scanner sheet is open. Scanner frames stay on
  the device and only the validated barcode is sent for catalog lookup. The
  optional fallback speech service may process audio online when I choose to continue.
  Ahaarly stores the transcript as an ordinary message after sending. Ahaarly writes
  approved nutrition to Health Connect and, with read permission, checks its own writes
  and reads nutrition for the day on screen (HC-13 to HC-17). Data read from Health
  Connect for the dashboard stays on the device. The user can also enable writes of
  reviewed hydration entries (DH-16). Updates come from Google Play on the phone through
  Play's in-app update (UP-13); the app sends nothing to Ahaarly for them and no longer reads
  a version file or downloads an APK itself (UP-12). No ads,
  and no third-party advertising or tracking SDKs.
  - **Account (GA-01..GA-06):** sign-in with a verified Google account is required. The
    Ahaarly server (AWS, behind Cloudflare) stores the Google account ID, email, name,
    and picture URL, optional basic profile fields (birth year, sex, goal, daily targets,
    diet notes), onboarding flags, sign-in count and timestamps, and hashed session tokens.
    It never stores chats, meal or drink logs, photos, Health Connect data, or the
    Anthropic API key. Sign out revokes the session when the server is reachable.
    An in-app deletion request is planned before the Play release (GA-L1..GA-L3).
  - **Barcode lookup (BC-04, PB-03):** a scanned or typed barcode is sent with the session
    to the Ahaarly server, which looks it up in its public product catalog and, when
    needed, asks Open Food Facts for that code only. The server keeps aggregate lookup
    counts, not which user looked up which product. Barcodes found in chat photos are
    looked up the same way (PK-05). A packaged food read from its label is saved to My
    Foods automatically, and a product new to the catalog is shared for review
    automatically while **Share new products with Ahaarly** is on (PK-17 to PK-20).
  - **Google Drive backup (BK-09..BK-18):** optional and off by default. When connected,
    the app uses `drive.appdata` to store copies of the on-device data in its hidden
    Drive storage. The app adds no encryption to these copies. Users can delete them
    from Settings > Backup.
  - **Diagnostics and usage (OB-05..OB-09):** on by default, with a **Diagnostics and
    usage** switch in Settings. When enabled, the app sends an anonymous random install ID
    (unlinked from the Google account), app and Android version, feature and Health Connect
    data-kind usage counts (without values), non-fatal error codes, and scrubbed crash stack
    traces to Ahaarly's Cloudflare Worker (`ahaarly.com/telemetry/*`), where
    they are retained in Cloudflare for up to 90 days and viewed in Cloudflare and Grafana
    Cloud. Food and drink names, chat messages, photos, barcodes, Health Connect values,
    profile notes, Google account identity, session tokens, and the Anthropic API key are
    never included. Turning the switch off stops collection, deletes queued events on the
    device, and resets the install ID. Enabled diagnostics also report counts of Android
    system-recorded ANR and low-memory exits by prior app version and last known screen area;
    no process ID, raw exit timestamp, system trace, description or memory measurements are sent.
  - **Server account counts (OB-L1):** independent of device diagnostics, the server sends
    only global aggregate counts of accounts, new registrations and 1/7/30-day activity
    to the existing authenticated telemetry receiver. No account or install IDs, location,
    health or chat information, or individual account activity leaves the database.
  The same text is the public privacy policy at `https://ahaarly.com/privacy/`
  (SU-02), which adds one section about the website itself: no cookies, Cloudflare Web
  Analytics (cookieless, aggregate page views, SU-04), Google Fonts, served through
  Cloudflare from the Ahaarly server on AWS (PB-06, PB-08).
- RL-17 `targetSdk` tracks the latest stable level so a Play upload is never blocked by it.

## Learning release gates (planned)

RSI-11..16 ([spec 33](33-ai-continuous-improvement.md)) requires independent synthetic regression evaluation, all hard privacy/safety/contract tests, operator approval tied to immutable evaluated revision and release/rollback path. Reuse spec-first and CL-18 versioning; worker cannot edit repo or deploy. Update RL-16 privacy disclosure and verify Play declarations before enabling new processing. Existing release requirements stay.

RSI-20/21/26 ([spec 33](33-ai-continuous-improvement.md)): per-skill guarded-execution flags default off until independent regression and measured efficiency gates pass; disable/fallback preserves ordinary chat. Optional Hindsight evaluation must pass privacy, removal and value gates with a separate adoption decision. No automatic framework integration or production deployment.

## Test coverage outside the AI path

The pure `core/` rules and the backend endpoints are well covered. The layers between them
are not: the app's side of each backend call, the Room repositories that hold user data, the
Health Connect sync, and the secure stores. RL-26 to RL-29 close those gaps before the Play
closed test (M10); RL-30 before production (M11). Every test uses invented data (RL-11),
runs in the JVM unit test tasks for both flavors (no device), and names the requirement it
proves. New test libraries (a local HTTP test server, Robolectric or similar): check the
official release pages for the current stable version and pin it in
`gradle/libs.versions.toml`.

- RL-26 **The app's backend clients are tested against a local HTTP server.** For each call
  in `BackendAuthClient` and `CatalogDraftWorker`, a test serves the real status codes and
  bodies and checks what the app does: sign-in (GA-01, GA-02), an expired or revoked
  session (GA-03: signed out, local data kept), a waitlisted account (GA-10), a pending
  deletion request (GA-L6) and a deleted account (GA-L7); the deletion request (GA-L1,
  GA-L2); a reply report, including that no session token, API key or credential-like value
  is in its body (RP-03, CL-15); and a catalog draft: sent only when sharing is on (SC-08),
  retried with the same draft after a network failure or `5xx` without creating a second
  one (SC-07), and stopped, not retried, on `400`, `401` and the daily limit's `429` (SC-09).
  The base URL is injected only in tests; a test checks that a production client refuses
  any host but `ahaarly.com` over HTTPS (GA-05). *(test)*
  The real worker attempt now runs against the same loopback HTTP harness for
  opt-out, consent/owner changes, lookup recheck, absent session, network failure,
  identical retry body, accepted draft, existing product, terminal errors and
  transient throttling. The report transport rejects known session credentials
  and credential-like API key strings; the app checks its saved API key before
  transport. Authoritative session-clear/local-data retention regression tests now cover the production
  rejection and clearing helpers, real loopback status responses, and actual encrypted
  session, settings and Room stores. CI and device acceptance remain pending. WorkManager scheduling itself is not
  exercised by these JVM attempt tests.
- RL-27 **One set of JSON examples is the contract between app and server.** Request and
  response bodies for every endpoint the app calls live once in the repo, with invented
  values, and both the Android tests (RL-26) and the backend tests read them: the app
  serialises and parses them, the backend accepts and produces them. A field renamed or
  dropped on one side fails CI on that side. *(test)*
  Shared fixtures live in `app/src/test/resources/contracts/`, including auth/profile,
  catalog/report/deletion operations, the public release manifest (read by the backend
  tests only since the app stopped parsing it, UP-12) and Android telemetry
  (the Worker consumes the telemetry fixture). Server-generated IDs and timestamps are
  checked for their wire types before normalization; no real account or food data is used.
- RL-28 **Health Connect sync and the repositories that hold user data are tested.**
  `HealthConnectGateway` sits behind an interface so tests can use an in-memory fake.
  Against an in-memory Room database and that fake: confirming twice leaves one record
  (HC-06, HC-07); a failed write leaves `sync_failed` and Retry sync writes it (HC-08);
  an edit rewrites with `hc_version + 1` (HC-09); a delete removes the record by client id
  before the local row, and a failed delete stays `pending_delete` (HC-10); and nothing is
  written without the review step (CF-11, HC-12). The retry selection already has its own
  tests (HC-20, HC-20a). `DayChatRepository`, `MyFoodRepository`,
  `DrinkRepository` and `PackagedSaveRepository` each get a test for their writes and the
  invariants in [02 Data model](02-data-model.md). *(test)*
  `RepositoryReliabilityTest` runs the production Room DAOs in memory under Robolectric
  with a fake write-side `HealthSyncGateway` and controlled settings. It also covers
  water-only duplicate review and transaction rollback when a linked drink disagrees.
- RL-29 **The secure stores and restore are tested.** `SessionStore`
  round-trip a value, clear it on sign-out and account deletion, and never write it in plain
  text to preferences, files or the database (CL-15, GA-05). Their encryption is injected so
  tests run without Android Keystore. A manual import through `BackupRepository` of an
  exported file brings back every table and photo, leaves the API key and session untouched
  (BK-03, BK-05, BK-06), and writes nothing to Health Connect. The Drive restore path is
  already covered by the DS-24 tests. *(test)*
  RL-29 uses real Tink AEAD with an injected in-memory wrapping key. GA-06 clears
  the session on sign-out/deletion; ST-05 removes the separately owned API key on
  explicit request. The manual restore fixture exercises backed-up domain tables
  and both photo types, not internal restore bookkeeping or credentials.
- RL-30 **Backend behaviour that depends on PostgreSQL is tested on PostgreSQL.** The
  in-process tests use SQLite. Tests whose outcome depends on the real database (the
  serialization retry in GA-L2, the daily draft limit under concurrent requests in SC-09,
  the waitlist order under concurrent sign-ins in GA-11, and the migrations in PB-05) also
  run against a PostgreSQL container in CI. Before production (M11). *(test)*
  GA-L2 PostgreSQL slice: a serializable snapshot reads an account before an independent
  HTTP deletion commits; the stale write must observe PostgreSQL 40001. The production
  retry clears tracked state, rereads the winning deletion and verifies one receipt,
  revoked sessions and the narrow idempotent receipt endpoint. CI passed.
  PB-05 migration regression extends the real deployment-bundle smoke test: upgrade
  populated historical schemas, preserve identity/session/catalog/deletion/report data,
  verify application-role access and FK/unique semantics, discard the obsolete OFF
  cache, retain existing admission state and reapply the latest migration without
  changing history. CI acceptance pending.

## Public repo hygiene

- RL-08 `.gitignore` covers keystores (`*.jks`, `*.keystore`), `local.properties`,
  `keystore.properties`, `.env*`, build output, APKs/AABs, logs, captures.
- RL-09 `scripts/public_guard.py` (same approach as my other public repos) fails on: key
  and keystore files, private-key headers, token patterns (including `sk-ant-`), populated
  secret assignments, unapproved binaries, and media other than approved assets. Runs in the
  pre-commit hook (staged), pre-push hook (full history) and CI.
- RL-10 Approved binaries are listed with SHA-256 in the guard: the Gradle wrapper jar, the
  DM Sans font files (OFL, licence text committed next to them), the site's social card
  PNG (rendered from its SVG, invented content only) and the water reminder chime (CC0, 48
  DX-41).
- RL-11 No real food logs, screenshots with my data, backups or API responses are committed.
  Test fixtures use invented foods.
- RL-12 Community files: `SECURITY.md` (how to report), `CONTRIBUTING.md` (spec-first loop),
  issue templates, Dependabot. Site: spec 12.
- RL-13 Commits carry only my name. No co-author or "generated with" lines.

## GitHub repository settings

- RL-18 The repo is public (since 2026-12-11). Code, full history, branches, tags,
  issues, pull requests and GitHub Actions logs are visible to anyone, so RL-08..RL-11
  apply to all of them: workflow steps never print secrets, personal data or request
  bodies, and nothing may be committed that could not be public. Standard GitHub-hosted
  runners cost no Actions minutes on a public repo, which is why CI runs on every push
  (RL-03a); larger runners would be billed and are not used.
- RL-18a **Licence: FSL-1.1-ALv2 (source-available), from v0.15.0.** The code stays public
  but is licensed under the Functional Source License 1.1 with the Apache 2.0 future
  licence: anyone may read, run, modify and contribute for any purpose except a Competing
  Use (a commercial product or service that substitutes for Ahaarly or offers
  substantially similar functionality), and each version becomes Apache 2.0 on the second
  anniversary of its release. `LICENSE` holds the unmodified official template with the
  notice "Copyright 2026 Piyush Doorwar". The name and logo are not licensed (the FSL
  trademark clause and Terms section 14). Versions published before the change remain
  available under MIT; the change applies to v0.15.0 onwards. Outside contributions need
  the contributor's agreement that they are licensed under the same terms (CONTRIBUTING).
  Terms: section 14 names the licence (TM-04). Why: Ahaarly is a product, and MIT let
  anyone republish it as a rival app; the public code still backs the privacy claims and
  keeps standard runners free (RL-18).
- RL-19 Settings, set with `gh`: description, topics, no wiki and no projects (the spec
  lives in the repo), issues on, merge commits off (trunk on `main`), Dependabot alerts and
  security updates on.
- RL-20 On switching to public (done 2026-12-11; settings below to confirm): run `public_guard.py --history`; review open issues;
  enable private vulnerability reporting (only available on public repos, and SECURITY.md
  links to it); enable secret scanning and push protection; add a branch rule on `main`
  blocking force pushes and deletion; enable Pages (GitHub Actions source) with the custom
  domain and HTTPS; set the repo homepage to the site.

## UI polish acceptance (planned)

For LK-20..25 and WS-08/09, require a preview-first interaction review and real device/browser acceptance evidence before marking implementation Built: light/dark where supported, narrow/wide, large text, keyboard/TalkBack, reduced motion, delayed/offline/failed requests, duplicate activation and input-to-visible-feedback measurements. Do not expand the existing public release approval or require a framework migration. CI tests should cover state/semantics and regression contracts; visual and measured acceptance may require manual checks.

Extend the LK-25 UI acceptance gate to LK-26..32 / WS-10: preview and real device/browser checks cover stable button states, clipboard feedback, visible disabled reasons, error correction, persisted toggle failure, contextual menu focus/dismissal and no-JS admin/public fallback. Optional gesture or visual prototypes require separate acceptance before implementation, including equivalent non-gesture interaction, cancellation, contrast and performance. No build status change merely from documenting these requirements.
- RL-31 **The release build finds the unit-test dependencies in the Gradle cache.** The
  release `android` job reads the Gradle cache and never writes it (RL-04). With no cache
  of its own it restores the newest Gradle home cache written by any CI job on `main`. Only
  the CI job that resolves the full unit-test classpath ("Android build, tests and lint")
  writes that cache; the emulator smoke job reads it but does not write, so the release
  cannot land on a cache that lacks the Robolectric artifacts and then depend on a live
  Maven Central download (which answered `429` on 2026-12-17). A `429` from Maven Central is
  an outage under RL-23: re-run the failed jobs.

