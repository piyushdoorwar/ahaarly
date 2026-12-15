# Ahaarly specification

Ahaarly is built spec-first (SDD). This folder is the source of truth for what the app does.
Code follows the spec, never the other way round.

## The loop

1. **Spec first.** Any new behaviour or change to existing behaviour starts as an edit to
   the relevant file here: requirements, acceptance criteria, data model. Open questions go
   in [open-questions.md](open-questions.md); decisions with a reason go in
   [decisions.md](decisions.md).
2. **Commit the spec change on its own** (`spec: ...`), before any code for it.
3. **Implement** against the requirement IDs. Code comments and test names cite IDs where it
   helps (`HC-04`, `CL-07`).
4. **Tests prove the acceptance criteria.** Each criterion marked *(test)* has a unit test
   that names its ID.
5. **If implementation shows the spec is wrong**, stop, fix the spec (and say why in
   `decisions.md`), then continue. The spec and the code must never disagree on `main`.

## Status values

`Draft` (under discussion) -> `Approved` (ready to build) -> `Built` (code matches, tests
pass). A spec edited after `Built` goes back to `Approved` until the code catches up.
The commit that builds or changes requirements also updates that spec's `Status` line and
its row in the index below; a release review checks that every status matches the code.

## Index

| # | File | Area | Status |
|---|---|---|---|
| 00 | [00-product.md](00-product.md) | Goal, scope, milestones, glossary | Approved; spec 33 integration planned |
| 01 | [01-architecture.md](01-architecture.md) | Stack, versions, packages, file layout, living architecture diagrams | Approved (ARCH-01 diagram maintenance rule); spec 33 integration planned |
| 02 | [02-data-model.md](02-data-model.md) | Room schema and invariants | Approved (ND-01..04 implemented; regression CI pending); spec 33 integration planned |
| 03 | [03-health-connect.md](03-health-connect.md) | Permissions, write, update, delete | Built (HC-20/HC-20a implemented; CI/device acceptance pending) |
| 04 | [04-settings.md](04-settings.md) | API key storage, model choice, effort | Approved (ST-21 preference feedback, LI-14 label insights preference, ST-05b including key-removal preview parity and LK-21 modal focus and LK-27 custom glass size reason implemented; CI/device acceptance pending; Terms link implemented, publication pending, PL-28) |
| 05 | [05-day-chat.md](05-day-chat.md) | Date picker, day thread, photos | Approved (existing behavior built; DC-09/LK-27 attachment capacity and DC-10 camera readiness implemented, CI/device/browser acceptance pending; DC-04 visual acceptance tracked in 14) |
| 06 | [06-claude.md](06-claude.md) | Request assembly, tool schema, caching, errors | Approved (Built except MR-03 label routing and spec 28; CL-09b photo omission and extractive settled-text evaluation candidates with matched synthetic cost/quality gate implemented; live provider acceptance pending; CL-19 gated candidate implemented, validation pending); spec 33 integration planned |
| 07 | [07-confirmation.md](07-confirmation.md) | Editable proposal card, confirm, sync, edit mode | Approved (existing behavior built; UX integration planned); CF-04a implemented (CI passed; LK-26/27 drink proposal slice implemented, CI/device acceptance pending) |
| 08 | [08-memory.md](08-memory.md) | Folded into 13, 14 and 15 | Superseded |
| 09 | [09-backup.md](09-backup.md) | Export and import | Approved (BK-16a and BK-05a implemented; BK-16a destructive-action preview parity implemented; reviewed restore blocker feedback implemented (LK-27); LK-21 backup dialog keyboard focus/return slice implemented, Android/browser CI passed; physical-device acceptance pending; spec 32 replaces BK-11..BK-13; CI/device/browser acceptance pending) |
| 10 | [10-usage-log.md](10-usage-log.md) | Per-call token log, estimated cost | Approved (Built except UL-07, which waits for spec 24; UL-05a implemented including LK-25 preview parity and LK-21 modal focus, Android/browser CI passed; physical-device acceptance pending); spec 33 integration planned |
| 11 | [11-release-and-repo.md](11-release-and-repo.md) | CI, signing, public-repo hygiene | Approved (RL-27 CI verified; RL-28 CI verified; RL-29 tests implemented, CI acceptance pending; RL-14 Play app signing, PL-Q9, RL-26 worker HTTP, credential and session lifecycle tests implemented (CI acceptance pending), and RL-30 sign-in, SC-09 quota and GA-L2 real serialization retry CI verified; staged migration upgrade regression implemented (CI acceptance pending)); spec 33 integration planned |
| 12 | [12-site-and-updates.md](12-site-and-updates.md) | Download site, release manifest, in-app updates | Approved (Terms page implemented; TM-01..TM-05 Terms contents, upkeep and release gate approved; lawyer review before M11, PL-28) |
| 13 | [13-my-foods.md](13-my-foods.md) | Saved foods, nutrition capture, portions, and chat reuse | Approved (existing requirements built; MF-16 including LK-25 deletion preview parity and MF-17/RSI-05 implemented, acceptance pending; remaining spec 33 planned); previously Built |
| 14 | [14-chat-interaction.md](14-chat-interaction.md) | Conversations, streaming, dictation, Markdown, and in-app actions | Approved (MN-01..03, OC-01..07 and TS-01..02 implemented; CS-01 food-chat follow-newest implemented (CI/device/browser acceptance pending); LK-24/26 scoped food review action feedback implemented; LK-27 rename blank-title, Send report, composer Send and attachment capacity reasons implemented; acceptance pending); spec 33 integration planned |
| 15 | [15-lookup-tools-and-health-context.md](15-lookup-tools-and-health-context.md) | Lookup tools, body and activity data, goals | Approved (existing requirements built; spec 33 planned); previously Built |
| 16 | [16-profile-and-navigation.md](16-profile-and-navigation.md) | Profile in the chat menu footer, Settings entry, header, back navigation and page transitions | Approved (PR-09 implemented; PR-14/LK-21 discard focus and PR-15/LK-21 photo focus implemented; CI/device acceptance pending); NB-01..12 Draft, NB-05/06/10 browser prototype; Android not built except the NB-07 pop guard (built) |
| 17 | [17-dashboard-and-hydration.md](17-dashboard-and-hydration.md) | Today and seven-day progress, targets, and drink logging | Approved (ND-01, DH-17..19, MP-38 implemented; DH-20 Activity refresh, DH-16/RSI-05 hydration write receipt reconciliation and LK-27 Add/Edit drink Save reason implemented; regression CI and device acceptance pending) |
| 18 | [18-packaged-food-backend.md](18-packaged-food-backend.md) | Barcode lookup, PostgreSQL, and same-domain AWS deployment | Approved (Built and live except PB-11 load test and PB-12 live alerts, before M11; VM memory rule definition implemented, proxy metrics pending); spec 33 integration planned |
| 19 | [19-google-auth.md](19-google-auth.md) | Mandatory Google sign-in, user accounts, and basic profile sync | Approved (GA-06/LK-21 sign-out focus, GA-L2a submission including account-deletion preview parity and LK-21 keyboard focus and GA-L6 recovery/waitlist feedback implemented; CI/device acceptance pending; GA-07 pre-push checklist remains; GA-05 terms line and link implemented; GA-05b..GA-05f bottom-anchored sign-in and post-sign-in versioned Terms acceptance Draft, selectable browser prototype; production not built; publication pending, PL-28; GA-11a matched mixed-workload acquisition/wait measurement harness implemented, representative baseline/optimization pending, CI pending); spec 33 integration planned |
| 20 | [20-barcode-lookup.md](20-barcode-lookup.md) | Android barcode capture, catalog lookup, and review | Approved (existing spec 27 changes BC-04..BC-06 built; BC-05/LK-27 portion validation and BC-02/LK-27 typed barcode reason implemented, CI/device acceptance pending) |
| 21 | [21-observability.md](21-observability.md) | Cloudflare telemetry Worker, .NET/VM/DB metrics, Android usage and crashes, Grafana dashboards | Approved (OB-L6 five alert definitions and paused renderer implemented; CI/live activation and PB-L1 pending; OB-L11 overview dashboard/query contracts implemented for available metrics; CI/live acceptance and missing source contracts pending; OB-L7 historical Android exit reporting implemented; CI/device/live acceptance pending; OB-L1 account aggregate heartbeat, Worker and dashboards implemented; CI/live acceptance pending; OB-L13 dashboard/query contracts implemented; live configuration pending; OB-L14..16 implemented; CI/rollout acceptance pending; OB-L17 dashboard implemented; live setup pending; OB-L11 link implemented; spec 33 planned); previously Built |
| 22 | [22-assistant-skills.md](22-assistant-skills.md) | Chat skills: tool contracts, validators, self-correction, scenario tests | Approved (existing requirements built; LK-27 choice Send feedback implemented, CI/device acceptance pending; spec 33 planned); previously Built |
| 23 | [23-play-launch.md](23-play-launch.md) | Google Play build, review access, policy forms, listing, closed test | Approved (Built: PL-09; PL-10 internal upload implemented, CI/live acceptance pending; PL-28 Terms implementation pending approval, CI and publication) |
| 24 | [24-hosted-ai-credits.md](24-hosted-ai-credits.md) | Hosted AI through the Ahaarly API, Play Billing credits, cost levers | Draft |
| 25 | [25-meal-planner.md](25-meal-planner.md) | Food preferences, daily meal plans, week digest, plan nudge | Approved MP-01..04 implemented (CI and device acceptance pending); MP-10..22 and MP-30..32 engine code implemented; chat activation MP-23..27, MP-35..36, MP-45, MP-50 implemented (CI/live/device acceptance pending); MP-12, MP-38, MP-40..42 implemented (CI passed; live/device acceptance pending); MP-10a/MP-21a safeguards implemented (CI passed); MP-26a/MP-27a logging lifecycle and MP-26/24a and MP-35 card feedback slices implemented (CI/device acceptance pending); MP-26a/27a linked review preview and MP-01..04/38/40..42 management preview implemented (CI/browser acceptance pending); optional telemetry deferred; spec 33 integration planned |
| 26 | [26-food-log.md](26-food-log.md) | Food log from the chat header, layout fixes, row actions | Approved (FL-13..18 (including FL-18 recovery preview parity), LK-20/24/26/27 nutrition retry slice and LK-27 Log saved food Review reason implemented; CI/device acceptance pending); spec 33 integration planned |
| 27 | [27-shared-food-catalog.md](27-shared-food-catalog.md) | Own barcode catalog from label photos, operator seeding, admin review | Approved (Built except spec 28 OCR sharing, which waits for LR-10; SC-07/LK-24/26 web confirmation feedback and SC-08/LK-25/26 catalog-sharing preview parity implemented, CI/device/browser acceptance pending); spec 33 integration planned |
| 28 | [28-label-reading.md](28-label-reading.md) | Label photos read by on-device OCR and rules, Claude on OCR text, photo as last fallback | Approved (Built in My Foods except LR-10; food chat local single-label review and LR-06..08 OCR text/photo fallback implemented, CI/live acceptance pending; catalog-prefilled local editor and LK-27 validation feedback implemented (CI/device acceptance pending); LR-10 debug harness implemented (CI pending), real-pack calibration planned); spec 33 integration planned |
| 29 | [29-site-refresh.md](29-site-refresh.md) | Site content refresh, seamless navigation, one look with `/admin` | Approved (WS-13 current public content, mock and WS-11/12 shared web styling implemented; CI/live acceptance pending; WS-01 release consolidation and WS-02 public transitions remain Draft; WS-03/07/07a admin implemented; WS-08..10 partial; WS-06 future conditional migration) |
| 30 | [30-app-look.md](30-app-look.md) | App look: page band, chat menu, tile cards, table cards, step summary, badges and meters | Approved (existing look built except LK-19 partly built; LK-24/26/27 settings, AI choice, composer Send, attachment capacity and camera readiness feedback, meal-plan and food preference action feedback, local label review, packaged portion and drink proposal validation, reviewed backup restore blocker feedback, scoped food review action feedback, cited web-product confirmation feedback, catalog-sharing confirmation preview parity, saved-food deletion/usage-clear preview parity, and LK-20/24/26/27 food log retry slices partial; LK-21 shared modal focus and LK-22 attachment/date/review/search touch-target slices implemented (CI/device/browser acceptance pending); remaining LK-20..32 planned (LK-31 switch slices implemented: automatic update, Health Connect, Settings preview fixtures); LK-33..35 borders/field outlines and LK-36..40 spacing Approved; native field and broad token migration partial, visual/device acceptance pending) |
| 31 | [31-packaged-food-capture.md](31-packaged-food-capture.md) | One-pass pack capture from photos or a scan, save to My Foods on confirm, ask only for gaps, automatic catalog sharing | Approved (existing requirements built; BC-05/LK-27 portion validation and PK-18/LK-25/26 catalog-sharing preview parity implemented, CI/device/browser acceptance pending; spec 33 planned); previously Built |
| 32 | [32-drive-sync.md](32-drive-sync.md) | Incremental, continuous Drive backup; later sync with a second device and `/app` | Phase 1 implemented and enabled on main (DS-01..DS-23; DS-24 device acceptance pending; guard warns until the first Play upload, DS-24a), Draft phase 2 |
| 33 | [33-ai-continuous-improvement.md](33-ai-continuous-improvement.md) | Controlled RSI: telemetry, recovery, learning service, governance, guarded execution and optional memory PoC | Approved (RSI-01..03 execution/review telemetry, durable retry cost attribution, observed provider first-pass readiness including My Foods and scoped nutrition duplicate identity observation partial (CI/live acceptance pending); RSI-04..06 typed correction guard, editor/meal-plan classification, nutrition, hydration and My Foods save retry reconciliation and isolated engineering defect intake partial (CI pending); RSI-08/10 inactive candidate, isolated storage, evidence consolidation, explicit retirement and bounded retention foundation partial (CI pending); RSI-11/12 exact fixture manifest, offline runner and persisted provenance validation partial (CI pending); RSI-09/10 checkpoint/lease/budget and persistent RSI-09/16 worker restriction foundation partial (CI pending); RSI-13/14 inactive review console, atomic review/publication fence, lifecycle and draft lineage partial (CI pending); RSI-07 local confirmation guard implemented (CI/device acceptance pending); RSI-17/18 inactive Android typed graph, validator and guarded receipt eligibility foundations implemented (CI pending); RSI-15/16 draft integrity, isolated aggregate monitoring persistence, safety pause and operator guidance partial (CI pending); RSI-19 inactive callback certification boundary partial (CI pending); RSI-20 default-off synthetic evaluation foundation partial (CI pending); RSI-21 anonymous harness telemetry and dashboard query contracts partial (CI pending); remaining RSI-09..26 planned; RSI-22..26 PoC only; RSI-L1..L2 deferred); packaged-food recovery follow-up partial including Day Chat local ambiguity gate and explicit isolated photo-group selection, CI/device pending |
| 34 | [34-label-insights.md](34-label-insights.md) | Nutrition Insights: red concerns, green strengths, neutral dietary information, deterministic rules, explanations, filters and admin preview | Approved (LI-01..09 and LI-15..17 shared Kotlin/.NET ruleset and catalog API/MCP read integration implemented; CI pending; LI-10..14 UI, display preference and screen integration implemented for debug builds and browser preview; physical-device and TalkBack acceptance pending; LI-22 Terms implemented, approval and publication pending; release display disabled; ingredient insights LI-L1..L2 Draft; LI-23..28 expansion approved, planned; slice 1 core matrix LI-2026-2 specified; slice 2 candidate runners, 76 shared vectors, classification/evidence workflow, additive API/MCP reads and Android catalog calculation implemented, CI acceptance pending; slice 3 candidate barcode/editor UI and browser preview implemented (legacy saved-food path retained; visual/device/CI acceptance pending); slice 4 bounded catalog discovery and Android nutrition filters implemented (performance/device/CI acceptance pending); slice 5 admin provisional preview, approved comparison and read-only recalculation implemented; stabilisation batch item 1 website fix passed, full CI pending; item 2 integrity corrections implemented, retest pending; item 3 isolated PostgreSQL benchmark passed, live validation pending; item 4 accessibility corrections and automated checks implemented, CI/physical-device/TalkBack pending; item 5 no-go decision and release guard implemented (full CI, device, live performance and Terms approval outstanding); later claims and WHO adoption gated by LI-Q7..08) |
| -- | [open-questions.md](open-questions.md) | Questions waiting on an answer | -- |
| -- | [decisions.md](decisions.md) | Decision log | -- |

Design tokens and components live in [../DESIGN.md](../DESIGN.md).

[13 My Foods](13-my-foods.md) and [14 Chat interaction](14-chat-interaction.md)
govern overlapping older requirements. [22 Assistant skills](22-assistant-skills.md)
governs tool contracts and validation where it overlaps 06, 13, 14, 15 and 17.
[33 AI continuous improvement](33-ai-continuous-improvement.md) governs the shared learning lifecycle; domain contracts, consent and nutrition provenance remain authoritative.

Frequent action accessibility slice (LK-22/40): Food Log separate targets, saved-food picker rows, contextual meal actions and hydration edit/delete spacing implemented; native/browser regressions added, CI and physical-device acceptance pending.

Critical confirmation timing browser slice (LK-24/25/26): ordinary and plan-linked nutrition review, Usage clear and Drive backup regression coverage implemented; CI and physical-device acceptance pending. No production enablement.

Cross-surface interaction polish: [Spec 30 LK-20..25](30-app-look.md#cross-surface-interaction-polish-lk-2025-approved-2026-12-12-planned) and [Spec 29 WS-08/09](29-site-refresh.md) govern planned UI improvements across Android, public site, operator console and preview. Domain integrations in 04, 07, 09, 13, 14, 17, 25, 26, 31 and release acceptance in 11 remain planned; current implementation statuses and public-site Draft scope are unchanged except as explicitly noted.

Button microinteractions: [LK-26..32](30-app-look.md) and [WS-10](29-site-refresh.md) extend the existing cross-surface interaction standards; domain integrations in 04, 07, 09, 13, 14, 17, 19, 25, 26, 27 and 31 and release acceptance in 11 are planned. Optional gesture/visual prototypes are not approved implementations. Public redesign remains Draft.

Borders and field outlines: [LK-33..35](30-app-look.md) (Approved, native parity partial) and [WS-11](29-site-refresh.md) (separate web scope) group with space, inset list dividers, keep tables to horizontal lines and give editable fields a 3:1 resting outline. Preview first; Terms: no change.

Spacing: [LK-36..40](30-app-look.md) (Approved, native token migration partial) and [WS-12](29-site-refresh.md) (separate web scope) one spacing scale as tokens, small gaps inside groups and large between, one 16dp page margin, equal card padding and 8dp between touch targets. Preview first; Terms: no change.

Sign-in and Terms acceptance: [GA-05b..GA-05f](19-google-auth.md) (Draft, not built) put the sign-in actions at the bottom under animated vector artwork, ask nothing before sign-in, take the Terms agreement in a sheet after Google sign-in and before the account is stored, and record the accepted version per user so a material change asks again.

Back navigation and page transitions: [Spec 16 NB-01..12](16-profile-and-navigation.md) (Draft, not built) give every page one predictive-back transition, make the back arrow and the back gesture one handler, close sheets and the keyboard first, ask once about unsaved edits and unwind deep flows one level at a time. They extend LK-21 focus return. Terms: no change.

WS-08 review context reliability (Spec 29): validated review queue search/filter/page context carried through group, edit, confirmation, mutation redirects and error navigation; native HTML preserved. HTTP/browser regression coverage added; CI and live acceptance pending.

RSI-22 (Spec 33) isolated synthetic retrieval foundation: typed provider boundary, structured SQL recall, source verification, expiry/invalidation and draft-only reflection; no runtime activation. SQLite and PostgreSQL contract tests added; CI and provider evaluation pending.

PB-11a (Spec 18) capacity harness slice: isolated mixed HTTP workload, configurable target checks, optional backup overlap and JSON resource/latency reports; CI smoke wired. Actual production-size VM capacity evidence and release gate remain pending.

WS-08/10 follow-up (Spec 29): one-time server-confirmed admin receipts implemented; no mutation or consent change. CI/live acceptance pending.

WS-08 queue scroll/focus continuity follow-up: bounded tab-local context, surviving row fallback and sticky committed receipt added; CI and live acceptance pending.

OB-L3 (Spec 21): Android consent-scoped durable onboarding milestone claims, Worker allowlist and Grafana observed stage counts added; privacy disclosures updated; CI/live acceptance pending.

OB-L4 (Spec 21): consent-epoch daily foreground open, coarse age and cohort metadata, exact checkpoint return rates and coverage, Worker/Android/privacy/dashboard implementation; CI/live query acceptance pending.

RSI-24/25 (Spec 33): fenced synthetic retrieval enrollment, atomic lifecycle tombstones, bounded reconciliation and post-provider rechecks implemented; real provider purge/backup validation remains planned. CI pending.

PB-11a (Spec 18): sustained closed-loop ramp, payload validation, backup overlap and isolated origin-handover capacity harness v2 implemented; CI and actual VM-equivalent release-gate measurement pending.

OB-L2 execution routing and first streamed text timing slice: existing Day Chat/My Foods learning events, Worker and dashboard extended; logical-message aggregation and complete final outcomes remain partial. CI/live acceptance pending.

OB-L2 observed logical Day Chat reply/review attribution, retry token counts, active time, staged photo count and coarse food-row calorie-edit categories implemented; My Foods final save attribution and remaining outcome coverage partial; CI/live acceptance pending.

OB-L5 initial catalog demand ranking: bounded process-local canonical miss aggregates and protected operator sourcing links implemented; existing heartbeat totals reused. Durable demand history and live acceptance pending.

OB-L10/11 daily aggregate business and queue gauges implemented in existing heartbeat, Worker and operator overview. Spec 24 credit and hosted AI totals remain unavailable; CI/live acceptance pending.

RSI-03/05 DH-16 hydration write audit and duplicate guard implemented in existing retry path; aggregate dashboard and tests added, CI/device/live acceptance pending.

RSI-04/06 PK-04 sequential product-photo evidence retention: spec refinement and browser/native implementation retain unselected photos in local drafts, restore on explicit action, and promote to an empty-text composer after a committed independent turn. Tests added; CI/device acceptance pending. Native multi-proposal single-turn and within-image product association remain open.

OB-L8: Android telemetry capacity dashboard reports estimated point consumption, threshold and seven completed UTC dates plus today; CI/live provider comparison pending. No sampling or plan changes.

OB-L2 My Foods logical reply and latest AI draft save/discard attribution implemented with shared bounded retry receipts; full outcome coverage and CI/live acceptance pending.

OB-L5: durable bounded anonymous catalog-demand aggregate and operator ranking implemented; CI, PostgreSQL contention/capacity and live migration acceptance pending.

RSI-03/05 reviewed My Foods save and catalog delivery attempt integrity observation implemented with bounded fixed categories; Worker-first rollout and CI/live acceptance pending; independent remote duplicate verification remains open.

LK-24/25/26: destructive interaction timing regression coverage added for saved-food deletion, API key removal and Drive backup deletion; browser CI and device acceptance pending.

OB-L2 final-review edit and logical outcome slice: a committed My Foods AI draft final review emits a separate, non-cost `user_edited` observation only after consuming a matched draft receipt and only for changed product values. The coarse bucket is derived locally from the displayed draft and final review at the same reference; changed reference or unavailable kcal is unknown. The existing reviewed-save snapshot retains only the bucket, including during explicit retry; no additional raw food values, identifiers or costs enter diagnostics. Reconciled writes, discarded reviews and unmatched/manual saves do not emit edits. Grafana separates answered replies, action/plan offers and clarifications using existing skill categories, not assertions of completed action; matched confirmations/discards are separated from unmatched reviews, and complete-chain token totals include cache and request counts independently of timing. Regression coverage added; CI/live acceptance pending. Exact delivery deduplication, superseded/abandoned drafts, all-intent terminal action execution and independently verified correctness remain open.
