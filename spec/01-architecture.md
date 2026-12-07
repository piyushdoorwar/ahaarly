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
| Settings | Jetpack DataStore (Preferences) | |
| Secret storage | DataStore + Tink AEAD, key in Android Keystore | `EncryptedSharedPreferences` is deprecated (security-crypto 1.1.0) |
| Health | `androidx.health.connect:connect-client` | Stable 1.1.x |
| Claude | Official Anthropic Java SDK (`com.anthropic:anthropic-java`) | Works on Android, see R-02 |
| JSON (ours) | kotlinx.serialization | Structured backup rows and tool input parsing. The backup streams its envelope and images with Jackson Core, which also ships with the Anthropic SDK. |
| Images | Platform `ImageDecoder` / `Bitmap` | No image library needed |
| Background | WorkManager | Drive backup (BK-12) |
| Google sign-in and Drive | Credential Manager with Sign in with Google, Google Identity authorization API, Drive REST v3 over HTTPS | Versions checked on their release pages when added (M6b) |
| Tests | JUnit 4 on the JVM (`src/test`) | Pure Kotlin logic kept Android-free so it tests on the JVM |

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
- Dependabot keeps Gradle dependencies and GitHub Actions current (weekly, grouped).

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
    time/                  Day boundaries, default eaten_at
  data/
    db/                    AhaarlyDatabase, entities, DAOs, migrations
    repo/                  DayRepository, EntryRepository, MyFoodRepository,
                           MemoryRepository, UsageRepository
    prefs/                 SettingsStore (DataStore)
    secure/                ApiKeyStore (DataStore + Tink + Keystore)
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
.github/workflows/ci.yml        build, unit tests, lint, public guard (push + PR)
.github/workflows/release.yml   signed release APK on tag v*
.github/dependabot.yml
.githooks/pre-commit            public guard on staged files
.githooks/pre-push              public guard on full history
scripts/public_guard.py         fails on keystores, keys, personal data patterns
spec/                           this specification
app/                            the Android app module
gradle/libs.versions.toml
CLAUDE.md  DESIGN.md  README.md  SECURITY.md  CONTRIBUTING.md  LICENSE
```
