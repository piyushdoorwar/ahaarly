# 00 Product

Status: Approved

## Goal

An Android app for logging what I eat and drink into Health Connect. Health Connect is the
target; Samsung Health (and any other app reading Health Connect) picks it up from there.
Each food day has a default chat: I describe or photograph food, Claude (using my own
Anthropic API key directly from the phone, [spec 06](06-claude.md)) estimates it, I review
every figure, and Confirm writes `NutritionRecord`s (and optional `HydrationRecord`s).

Users sign in with a verified Google account ([spec 19](19-google-auth.md)). A small
first-party backend on AWS Lightsail + PostgreSQL ([spec 18](18-packaged-food-backend.md))
serves the website, signed APK downloads, user account/session records, basic profile
preferences, and packaged food barcode lookups ([spec 20](20-barcode-lookup.md)). Daily
chats, food and drink logs, and photos stay on the phone, with local JSON export/import and
Google Drive backup ([spec 09](09-backup.md)).

## In scope (v1)

| ID | Feature | Spec |
|---|---|---|
| P-01 | Health Connect nutrition write, idempotent | 03 |
| P-02 | Settings: API key (encrypted); the app routes each request to a fast or deep model (06 MR) | 04, 06 |
| P-03 | Date picker; one chat thread per date; text and photos | 05 |
| P-04 | Claude returns structured food proposals through tool use | 06 |
| P-05 | Editable confirmation card; Confirm writes to Health Connect | 07 |
| P-06 | Memory: day messages, my foods, day summaries, profile summary | 08 |
| P-07 | Full backup export/import as JSON | 09 |
| P-08 | Per-call usage log | 10 |
| P-09 | Signed release APK built by GitHub Actions on tag push | 11 |
| P-10 | Download site and in-app update from the latest release | 12 |
| P-11 | Optional automatic backup to my Google Drive, restore on reinstall | 09 |
| P-12 | Dashboard, daily targets, and drink / hydration logging | 17 |
| P-13 | Packaged food catalog backend, PostgreSQL, and same-domain AWS origin | 18 |
| P-14 | Mandatory Google Sign-In, user sessions, and basic profile sync | 19 |
| P-15 | Android barcode scanning and manual GTIN lookup in My Foods and chat | 20 |
| P-16 | First-party backend, VM, DB, and Android usage/crash observability via Cloudflare and Grafana | 21 |

## Out of scope

Storing chat threads, meal logs, or photos in PostgreSQL (they stay on-device and back up to
Google Drive, P-11), routing Claude API requests through the Ahaarly backend (Claude calls go
directly from the device with the user's own API key, [spec 06](06-claude.md)). Hosted AI is deferred until payments are available. Also out of scope are widgets,
push notifications, live multi-device sync, localisation (UI is English only).

## Later (designed not to block)

- Dashboard and drink logging, including Health Connect hydration records (HC-L1).
  See [17 Dashboard and hydration](17-dashboard-and-hydration.md).
- Publishing on Google Play (RL-14..RL-17, UP-09). v1 is distributed from the site
  (spec 12), but nothing in v1 may rule Play out. The pre-launch review left open
  items PL-Q1..PL-Q17 in [open-questions.md](open-questions.md).
- Hosted AI with credits bought through Google Play Billing, keeping the bring-your-own-key
  option ([24](24-hosted-ai-credits.md), Draft).
- First market: India. Catalog sourcing and store listing favour Indian products and
  conventions first ([18](18-packaged-food-backend.md#catalog-sourcing-draft)).

## Milestones (build order)

Each milestone is one or more small commits; each ends with the app building and tests
passing.

| M | Milestone | Done when |
|---|---|---|
| M0 | Repo scaffold, public guard, CI build of debug APK | `./gradlew assembleDebug test` passes in CI |
| M0b | Release pipeline (brought forward from M7) | Tag `v0.0.1` produces a signed APK and AAB on a GitHub Release |
| M0c | Site + in-app updates | Site live with Download; an installed older build offers and installs the newer release |
| M1 | Health Connect write with a hardcoded record | The record, with extra nutrients, shows in Health Connect's data view on my phone; writing twice leaves one record. Samsung Health on the same phone checked and the result logged (R-01) |
| M2 | Settings + encrypted API key + model list | Models load with my key; key survives restart; key never in logs |
| M3 | Day chat + Claude call (text and photo) | Claude replies in the day thread; usage row written |
| M4 | Confirmation card + review table + sync | Confirmed items appear in Health Connect with all their nutrients; re-saving does not duplicate; edits and deletes propagate |
| M5 | Memory layers | My foods offered and sent; summaries regenerate when leaving a day |
| M6 | Backup export/import | Round-trip on device restores everything except the API key |
| M6b | Google Drive backup | Daily backup appears under Restore from Drive in the app. Reinstall and restore brings back the exported data. |
| M7 | First usable release | Tag `v0.1.0` after M6, release notes describe the features |

## Risks

- **R-01 Samsung Health may not show third-party nutrition (non-blocking).** Samsung
  documents two-way `NutritionRecord` sync with Health Connect, but there are recent user
  reports of Samsung Health ignoring nutrition written by other apps. Samsung Health is
  installed on my Xiaomi 17, so M1 also checks it there. Health Connect is the target: if
  Samsung Health does not show the records, the build continues and the finding is logged
  in `decisions.md`.
- **R-02 Anthropic Java SDK on Android.** It works (community-verified on minSdk 26 with
  R8), but needs keep rules and must not use schema generation from Java classes
  (reflection on `AnnotatedType`, absent on Android). Tool schemas are hand-written JSON.
  See 01 and 06.
- **R-03 Estimates are estimates.** The app always shows confidence and lets me edit
  before anything is written. Micronutrient estimates are especially rough, so Claude leaves
  them out unless it has a real basis (CL-05b).
- **R-04 Aggressive battery management (HyperOS).** Xiaomi's OS can delay or kill
  background work. Summaries therefore also catch up on app start (MM-06); nothing that
  matters (Health Connect writes) runs in the background.

## Glossary

- **Day**: a local calendar date (`LocalDate` in the phone's zone). Owns one thread.
- **Proposal**: a set of food items Claude suggests through the `propose_food_entries` tool.
- **Entry**: one food item in my log (`food_entry`), proposed then confirmed then synced.
- **My food**: an exact item I eat repeatedly, with known serving and macros.
- **Day summary**: a short note describing one day's eating, written by Claude.
- **Profile summary**: compact prose about my habits and preferences, built from day summaries.
