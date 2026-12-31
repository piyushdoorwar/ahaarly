# 00 Product

Status: Approved (rewritten 2026-12-09 for public users; Play publishing moved into scope, PL-Q1)

## Goal

Ahaarly is a public Android app for logging what people eat and drink into Health Connect,
first for users in India. Health Connect is the target; Samsung Health (and any other app
reading Health Connect) picks it up from there. Each food day has a default chat: the user
describes or photographs food, Claude estimates it ([spec 06](06-claude.md)), the user
reviews every figure, and Confirm writes `NutritionRecord`s (and optional
`HydrationRecord`s). Nothing reaches Health Connect without that review (CF-11; for a saved food
I pick myself, its card is the review, CF-20).

Users need no Anthropic account. The app builds every Claude request on the phone and
sends it through a thin Ahaarly proxy, which charges the user's credits and forwards it to
Anthropic with Ahaarly's key ([24](24-hosted-ai-credits.md)). Credits come from vouchers
first and, in the Play build, from Google Play Billing packs.

Users sign in with a verified Google account ([spec 19](19-google-auth.md)). A small
first-party backend on AWS Lightsail + PostgreSQL ([spec 18](18-packaged-food-backend.md))
serves the website, signed APK downloads, user account and session records, basic profile
preferences, and Ahaarly's own reviewed catalog of packaged products
([spec 27](27-shared-food-catalog.md)). Daily chats, food and drink logs, and photos stay
on the phone, with local JSON export/import and Google Drive backup
([spec 09](09-backup.md)).

The app is distributed in two ways: as a signed APK from the Ahaarly site
([spec 12](12-site-and-updates.md)) and on Google Play (P-18). Both builds come from the
same code; the Play build drops the in-app updater (UP-09).

## In scope

| ID | Feature | Spec |
|---|---|---|
| P-01 | Health Connect nutrition write, idempotent | 03 |
| P-02 | Settings: Credits (balance, lots, vouchers); the app routes each request to a pinned fast or deep model (06 MR, 24 HA-03) | 04, 06, 24 |
| P-03 | Date picker; one chat thread per date; text and photos | 05 |
| P-04 | Claude returns structured food proposals through tool use | 06 |
| P-05 | Editable confirmation card; Confirm writes to Health Connect | 07 |
| P-06 | Memory: the bounded chat context, My Foods, and lookups for history and About me | 13, 14, 15 |
| P-07 | Full backup export/import as JSON | 09 |
| P-08 | Per-call usage log | 10 |
| P-09 | Signed release APK and AAB built by GitHub Actions on tag push | 11 |
| P-10 | Download site and in-app update from the latest release (site build only) | 12 |
| P-11 | Optional automatic backup to the user's Google Drive, restore on reinstall | 09 |
| P-12 | Dashboard, daily targets, and drink / hydration logging | 17 |
| P-13 | First-party backend, PostgreSQL, and same-domain AWS origin | 18 |
| P-14 | Mandatory Google Sign-In, user sessions, and basic profile sync | 19 |
| P-15 | Android barcode scanning and typed barcode lookup in My Foods and chat | 20, 27 |
| P-16 | First-party backend, VM, DB, and Android usage/crash observability via Cloudflare and Grafana | 21 |
| P-17 | Shared catalog of packaged products from label photos, seeding, and admin review | 27 |
| P-18 | Publishing on Google Play: Play build, store listing and policy forms, account deletion, closed test, production | 11 RL-14..RL-17, 12 UP-09, 19 GA-L1..GA-L3, new 23 |
| P-19 | Hosted AI through the Ahaarly API with credits: vouchers and admin first (M8b), Google Play Billing packs next (built in M10b, on sale from the open beta, M10c). No bring-your-own-key | 24 |
| P-20 | Controlled AI continuous learning: telemetry, recovery, reusable lessons, evaluation and approval | 33, 21, 22, 29 |

## Out of scope

Storing chat threads, meal logs, or photos in PostgreSQL (they stay on-device and back up to
Google Drive, P-11). Storing prompts, replies or images on the Ahaarly server: the hosted AI
proxy forwards them and keeps only usage counts (24 HA-16). Bring-your-own Anthropic key (24 HA-01). Third-party product databases or
lookup APIs, and scraping retailer apps ([spec 27](27-shared-food-catalog.md)). Home screen widgets
(shortcuts on the app icon are in, 16 NV-18), server push notifications (local water reminders are in, spec 17 DH-28, set in Profile > Daily targets), live multi-device sync, and localisation (UI is English only).

## Later (designed not to block)

- Meal planner ([25](25-meal-planner.md), Draft).
- Label insight: plain health flags for scanned products ([27](27-shared-food-catalog.md),
  SC-L1..SC-L4).
- Markets beyond India. The first market is India: the catalog, store listing and
  conventions favour Indian products first.

## Milestones (build order)

Each milestone is one or more small commits; each ends with the app building and tests
passing.

| M | Milestone | Done when |
|---|---|---|
| M0 | Repo scaffold, public guard, CI build of debug APK | `./gradlew assembleDebug test` passes in CI |
| M0b | Release pipeline (brought forward from M7) | Tag `v0.0.1` produces a signed APK and AAB on a GitHub Release |
| M0c | Site + in-app updates | Site live with Download; an installed older build offers and installs the newer release |
| M1 | Health Connect write with a hardcoded record | The record, with extra nutrients, shows in Health Connect's data view on the developer's phone; writing twice leaves one record. Samsung Health on the same phone checked and the result logged (R-01) |
| M2 | Settings + encrypted API key + model list | Models load with the key; key survives restart; key never in logs |
| M3 | Day chat + Claude call (text and photo) | Claude replies in the day thread; usage row written |
| M4 | Confirmation card + review table + sync | Confirmed items appear in Health Connect with all their nutrients; re-saving does not duplicate; edits and deletes propagate |
| M5 | Memory layers | My foods offered and sent; summaries regenerate when leaving a day |
| M6 | Backup export/import | Round-trip on device restores everything except the API key |
| M6b | Google Drive backup | Daily backup appears under Restore from Drive in the app. Reinstall and restore brings back the exported data. |
| M7 | First usable release | Tag `v0.1.0` after M6, release notes describe the features |
| M8 | Play readiness | Spec 23 is Approved with the PL questions answered; the `play` build without the updater (UP-09), account deletion (GA-L1..GA-L3), first run without an API key, terms and health disclaimer are built; the RL-26..RL-29 tests pass; the AAB passes Play's pre-launch report |
| M8b | Hosted AI with vouchers (spec 24 phase 1) | The app has no Anthropic key path; a tester with no Anthropic account redeems a voucher, logs a typed meal and a photo, and sees the credits used; the operator changes the key, rate card, limits and vouchers in admin without a deployment |
| M9 | Play internal test | CI uploads the `play` AAB to the internal track; the store listing, Data safety, content rating and Health Connect declaration are submitted |
| M10 | Play closed test | At least 12 testers opted in for 14 consecutive days (the Play rule for new personal developer accounts; check the current wording before starting); crashes and ANRs from the test are fixed |
| M10b | Play Billing credit packs (spec 24 phase 2, detailed in spec 43), built before go-live and tested during the closed test (PL-Q23) | Default pack prices set in Play Console (HA-51; the CA's GST view before M10c, HA-Q1); the Play payments profile is set up; sales limited to license testers (43 BL-05a); on the closed track, a license tester buys each pack, logs a meal, and sees the balance drop; a refunded test purchase claws back its credits (HA-57) |
| M10c | Open beta in India | Open testing on Play, available in India only, with a tester cap; the server account cap and waitlist (GA-09..GA-11) live; credit packs on sale (M10b); the load test (PB-11), alerts (PB-12) and Cloudflare Tunnel health alerts (PB-L1) done |
| M11 | Play production | Moved to production once the open beta shows the VM, review time and budget can take more users; the account cap stays as a safety valve; the website links the Play listing and no longer offers the APK as the way to install (UP-14); the `site` build uses vouchers only (HA-50) |

## Risks

- **R-01 Samsung Health may not show third-party nutrition (non-blocking).** Samsung
  documents two-way `NutritionRecord` sync with Health Connect, but there are recent user
  reports of Samsung Health ignoring nutrition written by other apps. Samsung Health is
  installed on the developer's Xiaomi 17, so M1 also checks it there. Health Connect is the
  target: if Samsung Health does not show the records, the build continues and the finding
  is logged in `decisions.md`.
- **R-02 Anthropic Java SDK on Android.** It works (community-verified on minSdk 26 with
  R8), but needs keep rules and must not use schema generation from Java classes
  (reflection on `AnnotatedType`, absent on Android). Tool schemas are hand-written JSON.
  See 01 and 06.
- **R-03 Estimates are estimates.** The app always shows confidence and lets the user edit
  before anything is written. Micronutrient estimates are especially rough, so Claude leaves
  them out unless it has a real basis (CL-05b).
- **R-04 Aggressive battery management (HyperOS).** Xiaomi's OS can delay or kill
  background work, so nothing that matters (Health Connect writes) runs in the
  background.
- **R-05 Play review.** Health Connect permissions each need a justification, AI features
  fall under Play's AI-generated content policy, and reviewers must get past Google sign-in
  and see the AI work without paying, through a reviewer voucher (PL-Q3, PL-Q6, PL-Q7, HA-44). A rejection delays M9
  to M11, so these are settled in spec 23 before M9.
- **R-06 AI costs the operator money.** With hosted AI every call is paid from Ahaarly's
  key. The rate card, per-user and global daily caps, the Anthropic workspace spend limit
  and the cost levers in specs 06 and 14 bound it (24 HA-21, HA-32, HA-35).

## Glossary

- **Day**: a local calendar date (`LocalDate` in the phone's zone). Owns one thread.
- **Proposal**: a set of food items Claude suggests through the `propose_food_entries` tool.
- **Entry**: one food item in the user's log (`food_entry`), proposed then confirmed then
  synced.
- **My food**: an exact item the user eats repeatedly, with known serving and macros.
- **Shared catalog**: Ahaarly's own reviewed packaged products, keyed by barcode (27).
