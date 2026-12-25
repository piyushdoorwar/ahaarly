# 01 Architecture

Status: Approved

## Stack

| Concern | Choice | Notes |
|---|---|---|
| Language | Kotlin | |
| UI | Jetpack Compose, Material 3 | Single activity, Navigation Compose |
| Pattern | MVVM + repositories | ViewModels expose `StateFlow<UiState>` |
| DI | Manual (`AppContainer`) | App is small; no Hilt |
| Local DB | Room (KSP) | Schema exported to `app/schemas/` and committed |
| Settings | Jetpack DataStore (Preferences) | Account/session-scoped display-only credits summary (NV-12a), excluded from backups and sync |
| Secret storage | DataStore + Tink AEAD, key in Android Keystore | `SessionStore` (Ahaarly session token); `ApiKeyStore` is removed with bring-your-own-key (24 HA-01); `EncryptedSharedPreferences` is deprecated |
| Health | `androidx.health.connect:connect-client` | Stable 1.1.x |
| Claude | Official Anthropic Java SDK (`com.anthropic:anthropic-java`) on the phone, pointed at the Ahaarly hosted AI proxy with the Ahaarly session (24 HA-10); the proxy forwards to Anthropic with Ahaarly's key | Android and backend code target the hosted path; deployment and live acceptance remain pending. See R-02 |
| JSON (ours) | kotlinx.serialization | Structured backup rows, auth/catalog wire models, and tool input parsing. Backup streams envelope and images with Jackson Core. |
| Images | Platform `ImageDecoder` / `Bitmap` | No image library needed |
| Background | WorkManager | Drive backup (BK-12); local water reminder check (17 DH-30, DH-32), no exact alarms, no push |
| Google Sign-In & Drive | Jetpack Credential Manager (`androidx.credentials` 1.6.0, `googleid` 1.2.1), Google Identity authorization API, Drive REST v3 over HTTPS | Mandatory sign-in (`spec 19`, built); Drive backup (`spec 09`, approved) |
| Camera and barcode scanning | CameraX viewfinder and image capture, ML Kit retail barcode recognition, manual GTIN entry | In-app panels with camera access requested on use (`spec 05`, `spec 20`) |
| Backend & DB | .NET 10 Minimal APIs (REPR), EF Core 10 + Npgsql, PostgreSQL 17 | Single container serving `site/` and `/api` behind Cloudflare Tunnel & Access on AWS Lightsail (`spec 18`, `spec 19`) |
| Observability | Cloudflare Worker (`cf`), Workers Analytics Engine + Workers Logs, Grafana Cloud (SQL API) | First-party `.NET`/VM/PostgreSQL metrics and anonymous Android usage/error/crash telemetry (`spec 21`) |
| Automated tests | JUnit 4 (Android JVM), xUnit + `WebApplicationFactory` (.NET 10), Vitest / Worker unit tests, Docker Compose + PostgreSQL 17 smoke, Playwright Chromium E2E | Every `*(test)*` criterion covered by ID |

## Architecture documentation maintenance

- ARCH-01 (Approved 2026-12-13): Architecture diagrams are living documentation.
  Every change that adds, removes, replaces or materially changes an architectural
  component or connection, however small, must update the affected diagrams as part
  of the same implementation change, before it is considered complete. This includes
  services, data stores and caches, queues/workers, integrations and dependencies,
  data flows, trust/authentication boundaries, deployment topology, observability,
  and AI execution/learning lifecycle or safety controls.
- Update the relevant architecture specification first, following the spec-first
  workflow. In the implementation commit, update the affected editable `.drawio`
  source and matching `.svg` in [docs/architecture/](../docs/architecture/), and
  the corresponding detailed Mermaid reference, architecture text and rollout
  status in the [root README](../README.md#architecture) where affected. Keep both
  diagrams consistent when a change crosses their scopes.
- Show relationships, directions, data ownership, security boundaries and whether
  capabilities are implemented, default-off, deployed, or only planned. Preserve
  unaffected connections. Keep the SVG self-contained and its editable source in
  sync; verify links, rendering/legibility and factual accuracy against the code
  and deployment configuration. Do not expose credentials or private data.
- Purely internal refactors, dependency patch updates and UI changes with no
  architectural impact do not require diagram edits. Explicitly assess architectural
  impact during implementation review and state why diagrams are unchanged when
  relevant. A proposed service is not a deployed service.
- Example (illustrative, not an approved design): if Redis is introduced for barcode
  lookup caching, document the cache, its API/database read path, hit/miss fallback,
  invalidation/TTL and ownership/failure boundaries at the appropriate level.
  Update the deployment path if Redis is provisioned separately. Do not depict
  Redis as present until the corresponding architecture change is implemented.

Acceptance is a documentation review in the same change; diagrams are not a
substitute for code tests or deployment acceptance.

## AI continuous improvement (planned)

[Spec 33](33-ai-continuous-improvement.md) RSI-09..10 adds an independently enabled logical .NET background worker using the existing backend/PostgreSQL and provider abstractions. Separate deployment only if justified. Bounded jobs, no Android background wakeups, user credentials, private chat/health access, production mutation or deployment tools; no foreground chat dependency. Existing tool validation and consent remain authoritative. RSI-06 engineering-only investigations reuse the isolated candidate store and operator view; they are excluded from the lesson evaluation/promotion path. No live aggregate adapter or production registration is enabled. RSI-08/10 adds immutable daily evidence windows and conflict/retirement controls within the same isolated store; conflicting evidence halts lesson evaluation.

RSI-17..21 adds native typed, turn-scoped guarded continuations to existing Kotlin/.NET execution paths, not a new agent framework. RSI-22..26 evaluates a provider-neutral background memory adapter with PostgreSQL baseline and optional isolated Hindsight sandbox; neither introduces a foreground dependency or approved new deployment. See [spec 33](33-ai-continuous-improvement.md).

## Hosted AI proxy (phase 1 not deployed, spec 24)

The app keeps request assembly, routing, tools, validators and history; only the
transport changes. The repository contains `/api/ai/v1/messages` (session-authenticated
streaming pass-through to Anthropic with one admin-managed key), `/api/credits` (balance,
lots and voucher redemption) and admin pages for the key, rate card, limits, vouchers,
users, user details and service overview. A PostgreSQL `credits` schema holds the rate
card, ledger, lots, request usage records, vouchers and Play purchases. Android code
sends Claude requests through the hosted path and uses the authenticated HA-15 credits
summary; the API route and credits schema are not deployed, and live acceptance is
pending. The repository code is not yet a deployed or release-ready product path.
Prompts, replies and images pass through
API memory only and are never stored (HA-16). No cache service is added: the key and rate
card are cached in process and invalidated on save, and all correctness (holds, voucher
redemption, purchase grants) rests on PostgreSQL transactions. Phase 2, Play Billing, is
described below. Trust boundaries: the phone never holds an Anthropic key after
the cutover; the API holds one, encrypted at rest with a VM secret. Diagrams show the
hosted-AI path as planned until deployment and live acceptance (ARCH-01).

Play Billing credit packs ([spec 43](43-play-billing.md) BL-80; built 2026-12-21, not
configured until the operator steps B1..B13): only the `play` flavor depends on the Play
Billing Library and shows **Buy credits**, and only while the credits summary carries
`playBilling`; the `site` flavor has no billing dependency. The phone never grants or consumes:
it keeps each purchase token in a private outbox (not in backups or Drive sync) and posts it to
`POST /api/credits/play/purchases`, resending at start and when the Credits pages open. The API
verifies the token with the Google Play Developer API (`purchases.productsv2` get), grants a
dated `play` lot once per token in one PostgreSQL transaction (unique token hash and a
per-token lock), then consumes it (`purchases.products.consume`) and reads the price (`orders`
get). New trust boundary: Google Cloud Pub/Sub pushes real-time developer notifications to
`/api/play/rtdn`, accepted only with a Google-signed token whose audience and push service
account match the configuration; the endpoint only queues them in `credits.play_events`. New
background work inside the API: the notification worker, a 10-minute retry job (verify,
consume, pending, price) and a daily voided-purchases poll that claws back refunded credits
and turns spent ones into debt. New stores: `credits.play_account_refs` (the HMAC account
reference sent to Google as `obfuscatedAccountId`), `credits.play_events`, the reshaped
`credits.play_purchases` and versioned billing settings and pack tables. The purchase token is
stored only as a SHA-256 hash and, until the purchase is finished, as AES-256-GCM ciphertext
keyed from the billing secret. New VM secrets, all optional: `PlayBilling:ServiceAccountJson`,
`PlayBilling:Secret` and `PlayBilling:RtdnPushEmail`. Without the key or the secret, the
purchase route answers `503 purchases_unavailable` and no Buy credits shows; without the push
email, notifications are refused and purchases still complete through the app, the retry job
and the voided poll.
Play Integrity checks purchases log-only, bound to the purchase token (BL-61). The platform
diagram, its SVG and the README Mermaid show billing as not configured until the operator
steps are done; the learning diagram is unaffected.

Play Integrity ([spec 42](42-play-integrity.md), built, waiting on operator setup): the `play` build asks
Google Play services on the phone for a standard integrity token and sends it in a header
with hosted AI requests and voucher redemptions; the API queues it in process and a
background worker decodes it with Google's Play Integrity API using a service account key
(VM secret), storing only a verdict summary in `credits.integrity_checks`. Log-only, off the
request path, and not configured until the operator links the Cloud project and adds the key
(PI-53 lists the diagram changes).

Day Chat barcode scans use the existing on-device scanner, validator and authenticated
catalog lookup. After the user accepts a matched product and portion, the app appends a
local proposal turn to the open chat and stores its unconfirmed proposal in Room. This
path does not call Claude or write to Health Connect until the existing review/confirmation
flow is completed; it adds no service or deployment component.

## Android UI design workflow

Record approved UI conventions and behavior in the relevant specification and DESIGN.md first. Prototype the approved change in [the local UI preview](../ui-preview/) before implementing it in Compose. Exploratory ideas may be described in the spec as drafts, but do not introduce competing preview designs without operator approval. Walk through the flow with sample data, including the
loading and error states it needs. Update the relevant specification with the approved behavior
before implementing it in the app. The specification governs behavior and DESIGN.md governs
shared visual conventions. Verify native behavior, accessibility, and real integrations on Android.
Include corresponding preview updates whenever a change affects an Android screen or interaction
so both versions are available for review together.

The checked-in preview is the maintained design reference and runs locally from the repo.
Keep it out of the APK, backend image, public site, and release artifacts. The preview uses
fixtures and browser-local state, so UI changes can be tested without a release or access to
production services.

## Versions policy

- No version is written from memory. At M0 each dependency is checked against its official
  release page (Google Maven / developer.android.com, Maven Central, kotlinlang.org) and
  pinned in `gradle/libs.versions.toml`.
- Only stable releases. No alpha/beta/rc unless a spec requires a feature that exists only
  there (then logged in `decisions.md`).
- Pinned at M0 (2026-12-06), see `gradle/libs.versions.toml`: AGP 9.5.3 (built-in Kotlin,
  no `kotlin-android` plugin), Kotlin 2.5.0, KSP 2.3.15, Gradle 9.9.3, Compose BOM
  2026.12.00, connect-client 1.1.0 (1.2 is alpha), anthropic-java 3.17.0, Room 2.8.5,
  DataStore 1.3.0, Tink 1.24.0, WorkManager 2.12.0.
- Toolchain: JDK 21 runs the build; bytecode targets Java 17.
- Dependabot keeps Gradle dependencies and GitHub Actions current (weekly, grouped), and npm,
  NuGet and Docker base images weekly. It skips .NET major versions (the `dotnet/*` images and
  the ASP.NET Core, EF Core, Npgsql EF and `dotnet-ef` packages that follow them): moving the
  backend to a new .NET major is a planned upgrade of the SDK, target frameworks, packages and
  production runtime together.

## SDK levels

- `minSdk` = **34** (Android 14). Health Connect is part of the OS from 14, so no "install
  Health Connect" flow is needed, and the Java SDK's need for API 26+ (`java.time`,
  `Optional`) is covered without desugaring. My phone (Xiaomi 17) runs a recent Android,
  well above this.
- `compileSdk` = 37.2 (Compose 1.13 requires 37.1+), `targetSdk` = 37: the latest stable
  levels AGP 9.5 supports.

## Anthropic SDK on Android (R-02)

- Hand-write every JSON schema. Never derive schemas from classes.
- R8 keep rules (verify at M3, documented in `app/proguard-rules.pro` with a comment per rule):
  keep `com.anthropic.core.**`, keep `com.fasterxml.jackson.**`, keep annotation/signature
  attributes; `-dontwarn` for `com.github.victools.**`, `java.lang.reflect.AnnotatedType`,
  `java.beans.**`.
- Exclude duplicate `META-INF/*` resources from transitive jars in `packaging {}`.
- If the SDK proves unworkable, fall back to OkHttp + kotlinx.serialization against the
  Messages API, and log it in `decisions.md`.

## Package layout (proposed)

```
app/src/main/java/com/piyushdoorwar/ahaarly/
  AhaarlyApp.kt              Application; builds AppContainer
  MainActivity.kt          Single activity, theme, NavHost
  AppContainer.kt          Manual DI wiring
  core/                    Pure Kotlin, no Android imports (unit-tested on the JVM)
    model/                 Domain types: FoodItem, Macros, MealType, Proposal, Confidence
    proposal/              ProposalParser (tool input JSON -> Proposal), validation
    memory/                MyFoodMatcher, SummaryPolicy, ContextBudget
    prompt/                SystemPrompt, RequestPlan (ordering, cache breakpoints)
    backup/                BackupCodec (versioned JSON), BackupMigrations
    telemetry/             Allow-listed event models and PII/secret scrubber (spec 21)
    time/                  Day boundaries, default eaten_at
  data/
    db/                    AhaarlyDatabase, entities, DAOs, migrations
    repo/                  DayRepository, EntryRepository, MyFoodRepository,
                           MemoryRepository, UsageRepository
    prefs/                 SettingsStore (DataStore)
    secure/                SessionStore (DataStore + Tink + Keystore)
    images/                ImageStore (app-private files), ImageDownscaler
  claude/                  ClaudeService (SDK calls), ModelsService, mapping to/from SDK types
  health/                  HealthConnectGateway, NutritionRecordMapper, permission contract
  work/                    SummaryWorker
  ui/
    theme/                 Color, Type (DM Sans), Shape, AhaarlyTheme
    components/            Shared composables (cards, fields, chips)
    day/                   DayScreen, DayViewModel, composer, message list, proposal card
    settings/              SettingsScreen, UsageScreen, BackupScreen, ProfileScreen
    onboarding/            Health Connect permission + rationale screen
    privacy/               PrivacyPolicyActivity (required by Health Connect)
app/src/test/java/...      JVM unit tests mirroring core/ and data mappers
```

## Repository layout (proposed)

```
.github/workflows/ci.yml          Android and backend builds, tests, lint and site E2E (push + PR)
.github/workflows/release.yml     tag input on main, signed Android artifacts, GHCR and production rollout
.github/workflows/deploy-aws.yml  reusable Lightsail stages via OIDC, private S3 and SSM
.github/dependabot.yml
.githooks/pre-commit              public guard on staged files
.githooks/pre-push                public guard on full history
scripts/public_guard.py           fails on keystores, keys, personal data patterns
spec/                             this specification
app/                              the Android app module
backend/                          .NET 10 Minimal API, EF Core migrations, deploy scripts, E2E tests
site/                             static website and privacy policy served from the shared origin
ui-preview/                       local Android UI prototype and design reference
telemetry/                        Cloudflare telemetry Worker and Grafana dashboard JSON (spec 21)
gradle/libs.versions.toml
CLAUDE.md  DESIGN.md  README.md  SECURITY.md  CONTRIBUTING.md  LICENSE
```
