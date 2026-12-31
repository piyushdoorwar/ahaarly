# CLAUDE.md

Guidance for working in the Ahaarly codebase.

## What Ahaarly is

A public Android app, first for India, distributed from the Ahaarly site and on Google Play, that logs food,
with every nutrient Health Connect accepts, into Health Connect. Each food day has a default chat,
and older conversations can continue across days. Claude estimates what was eaten through
Ahaarly's hosted AI service; the user reviews the proposal before Ahaarly writes
`NutritionRecord`s.
Package `com.piyushdoorwar.ahaarly`. The repo is public; user data never is.

## Spec-first (SDD): the hard rule

`spec/` is the source of truth. Read [spec/README.md](spec/README.md) first.

- Any change in behaviour starts as a spec edit, committed on its own (`spec: ...`),
  before the code. Never implement behaviour the spec does not describe.
- If code and spec disagree, stop and ask; then fix the spec first and log why in
  `spec/decisions.md`.
- Tests for acceptance criteria marked *(test)* name the requirement ID
  (`fun ``CL-06 rejects negative macros``()`).
- Open questions go in `spec/open-questions.md`, not in code comments.

## Roles: product owner, developer, tester

A feature goes through three roles, each its own session or subagent, so that no role
checks its own work. Definitions are in [.claude/agents/](.claude/agents/).

| Role | Owns | Never |
|---|---|---|
| **Product owner** ([product-owner](.claude/agents/product-owner.md)) | The spec. Researches comparable apps, user behaviour and UX; finds gaps and edge cases from the user's side; writes each feature as requirement IDs with acceptance criteria, defaults (each one stated so the operator can overrule it), open questions and the Terms impact. Commits `spec: ...` first. | Writes code or tests |
| **Developer** ([developer](.claude/agents/developer.md)) | The build, from the spec alone: Android, UI preview, backend. Security checks, ARCH-01 diagrams, code-level unit tests naming the IDs. Small commits to `main`. | Changes behaviour the spec does not describe; edits the spec without the product owner |
| **Tester** ([tester](.claude/agents/tester.md)) | Testing from the user's side, from the spec and its acceptance criteria only: black-box tests, the UI preview, edge cases. Reports failures and uncovered cases. | Reads the developer's diff, commits, or implementation bodies (public names and signatures only, to call them); fixes anything |

Flow: product owner spec commit, then developer commits, then tester report. A tester
failure goes back to the developer (code bug) or the product owner (spec gap); a fix that
changes behaviour goes through the spec again.

**Proportional.** A feature or behaviour change uses all three roles. A small change (copy,
a colour token, a one-line fix, a dependency bump, docs) skips the product owner and tester:
the developer updates the spec line if one is affected and commits.

**Per-commit check (light, a few minutes).** Before each push: the public guard, the unit
tests for the touched area (`./gradlew testSiteDebugUnitTest --tests '*Area*'`, or
`node --test ui-preview/<area>.test.js`), and a look that the commit matches its spec IDs.
CI on `main` runs the full suite after the push; a red CI on `main` is fixed before the next
feature starts, unless it is a known failure already recorded in the report. The release
keeps the heavy gate: RL-21 preflight, the live Claude check and the Terms review.

## Hard rules

- **Architecture diagrams must stay current (ARCH-01).** Before implementing a change,
  assess its architectural impact. Any changed service, cache/store, dependency, data
  flow, trust boundary, deployment path or learning lifecycle must update the affected
  draw.io source, matching SVG and README Mermaid/reference text in the same implementation
  change. Verify diagrams against code/configuration and distinguish planned/default-off
  capabilities from deployed ones. See [spec 01](spec/01-architecture.md#architecture-documentation-maintenance)
  and [diagram maintenance](docs/architecture/README.md). No diagram change is needed for
  an internal-only refactor with no architectural impact.

- **Never log, print, back up, or put in a URL an Anthropic API key.** The app does not
  store an Anthropic key; the hosted key is server-side and encrypted at rest.
  Never log request/response bodies or images (CL-15).
- **No real personal data in the repo**: no food logs, backups, screenshots with real data,
  API responses, keystores. Fixtures use invented foods. Run the public guard before commits.
- **Never commit the keystore or signing passwords.** Signing comes from CI secrets only.
- **No versions or model names from memory.** Check official release pages before adding or
  bumping a dependency; pin in `gradle/libs.versions.toml`. Stable releases only.
- **Tool schemas for Claude are hand-written JSON.** Never generate schemas from classes
  (crashes on Android).
- **Stored Claude turns are append-only.** Keep completed content blocks intact within the
  bounded request window described in [spec 14](spec/14-chat-interaction.md). The only
  exceptions are photos: past retention (CL-09a), and read once, so earlier photos replay
  as a text marker (CL-09c).
- **Colours, type, shapes come from `ui/theme` tokens** ([DESIGN.md](DESIGN.md)). Never
  hard-code a colour in a composable.
- **No emojis** in UI text, code, docs or commits. Icons are Material Symbols.
- **Commits carry only the user's name.** No co-author trailers, no "generated with" lines.
  Small commits, one feature or spec change each, directly on `main` (no feature branches).
- **Stage files by name, never `git add -A` or a directory.** Other sessions may have
  uncommitted work in this checkout; check `git status` right before each commit (RL-25).
- **Releases follow [spec 11](spec/11-release-and-repo.md) RL-21 to RL-23:** preflight before
  the tag, watch the run until Verify passes, and fix a failed check on the tagged commit
  with a new patch tag, never by moving a pushed tag.
- **The Terms of Service are a release blocker ([spec 12](spec/12-site-and-updates.md) TM-01..TM-05).**
  The operator is one person with personal liability. Every behaviour spec change states its
  Terms impact; any new feature, AI output, data flow, third-party service or user-content
  path updates `site/terms/` in the same release. Before every tag, read the Terms against
  all changes since the last tag and set the `ahaarly-terms-reviewed` date;
  `scripts/check_terms_review.py` enforces it. No clause that Indian law voids (no-suit,
  shortened claim periods); keep arbitration, the cap and severability intact.
- **Nothing reaches Health Connect without the review table** (CF-11), except a food picked
  with Select food, whose card is the review (CF-20). Nutrients go through
  `NutrientCatalog`; never hard-code a nutrient list anywhere else.

## Commands

Needs JDK 21 and the Android SDK (platform 37.2, build-tools 36.0.0). On this machine
they live in `~/.local/share/jdk/jdk-21.0.13.1+2` and `~/.local/share/android-sdk`
(`local.properties` points at the SDK; export `JAVA_HOME` if `java` is not on PATH).

```bash
./gradlew assembleSiteDebug          # debug APK
./gradlew testSiteDebugUnitTest      # JVM unit tests
./gradlew lintSiteDebug
./gradlew installSiteDebug           # to a connected phone (adb)
scripts/live_claude_check.sh ANTHROPIC_API_KEY   # CL-05f: real API, local only, before tagging and after any tool schema change
scripts/release_preflight.sh ANTHROPIC_API_KEY   # RL-21: every pre-tag check; tag only after it passes
python3 scripts/public_guard.py --staged    # also run by .githooks/pre-commit
git config core.hooksPath .githooks         # once per clone
```

## Architecture

See [spec/01-architecture.md](spec/01-architecture.md) for the stack and package layout.
In short: Compose + MVVM, Room, DataStore, Tink-encrypted session token, Health Connect client,
Anthropic Java SDK, WorkManager for summaries, manual DI in `AppContainer`.

`core/` is pure Kotlin with no Android imports, so parsing, memory policy, prompt
assembly and backup encoding are tested on the JVM.

## Build order

M0 scaffold -> M1 Health Connect hardcoded write (checked in Health Connect's data view) -> M2
settings + auth -> M3 chat + Claude -> M4 confirm card -> M5 memory -> M6 backup ->
M7 CI release -> M8 Play readiness -> M9 internal test -> M10 closed test -> M11 Play production.
Details in [spec/00-product.md](spec/00-product.md).
