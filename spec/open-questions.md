# Open questions

Answer inline or in chat; answers move into the specs and this list shrinks.

## Open

| ID | Question | Proposed default | Affects |
|---|---|---|---|
| FL-Q2 | The Food log shows one day with no date control (FL-02); in user testing the only way to yesterday (Dashboard, Last 7 days, a bar) was not found. Add previous and next day arrows and a date picker? | Yes, arrows beside the date and tap the date to pick | 26 FL-02, FL-04 |
| QR-Q1 | Which phone is the low-end reference for the speed numbers? | The cheapest Android 14 phone you can borrow or buy; its model goes in QR-17 | 47 QR-17 |
| FS-Q4 | LT-12's card says "about 1 credit". A search costs 1 credit plus its tokens. Keep the words? | Keep until the spec 46 measurement; if the measured action averages above 1.5 credits, say the measured figure | 15 LT-12, 46 |
| CM-Q1 | GST and reverse charge on Anthropic's invoice, and whether Play's fee is on the tax-inclusive price (for the CA, with HA-Q1) | The worse case (46 CM-11) | 46, 24 HA-Q1 |
| AW-Q2 | Who checks the Hindi and Indian words of the allergen lists, and which other scripts matter (Tamil, Telugu, Bengali labels read nothing today)? | The operator reads the table once before the build; English and Devanagari only in v1 | 45 AW-06, AW-10 |
| IR-Q2 | Hit, ask and margin thresholds per tier | Set from the held-out fixtures (IR-10), conservative | 38 IR-05 |
| NV-Q5 | Moving between screens still has small rough edges the owner noticed on 2026-12-17 (not major, none listed yet). Which transitions or back paths need work? | Collect them in use; each becomes an NB or NV requirement | 16 NV-14, NV-14a, NB-01..13 |
| DS-Q1 | Can the website's Web OAuth client read the files the Android client wrote to `appDataFolder`? Google's docs say only "the application that created" them can, without saying whether that means one Cloud project or one client id. | Test with both clients of project `362336860135` before phase 2 is approved. If not shared, the website cannot use Drive sync as designed. | 32 DS-30 |
| PI-Q1 | Play Integrity enforcement: when, and on which outcomes, should a check limit or decline a hosted AI request, a voucher redemption or (later) a purchase? Caution: many budget and custom-ROM phones in India can fail `MEETS_DEVICE_INTEGRITY` while the user is honest (on Android 13+ that label needs a locked bootloader and a certified manufacturer image), and Google advises a range of responses (allow, allow with limits, challenge, deny) and not using the API as the only signal. Any enforcement is a material Terms change (PI-50). | Not before at least 4 weeks of log data covering the closed test and the open beta. Never deny on device labels alone; the first candidate is a lower daily cap (HA-35) for `app_unrecognized`, `unlicensed` and `absent` on the Play build, decided from the admin counts. | 42 PI-04, PI-50; 24 HA-11 |
| PI-Q4 | Google does not document the size of a standard token. Is the 16,384-character header cap (PI-21) enough, and does it pass Cloudflare and Kestrel header limits? | Measure on the internal track: record the largest token length seen (length only) during the first week, then keep or adjust the cap. | 42 PI-21 |
| BL-Q1 | Which four items make up "Play Billing protection" in Protected with Play (0 of 4)? The help page lists none, so they were not read. | Operator reads them in Play Console once a billing build is on a track (checklist B11) and turns on each one the build supports; any item the build does not cover becomes a spec change. | 43 BL-74 |
| BL-Q2 | Google does not document the length of a purchase token. Is the 4,096-character cap of the purchase endpoint enough? | Measure on the internal track: record the largest token length seen (length only) in the first week, then keep or change the cap. | 43 BL-30 |
| BL-Q4 | Google does not document what `purchases.products.consume` answers for a purchase that is already consumed. The build treats a `2xx`, or a `4xx` whose message contains "already consumed", as consumed (BL-35). Is that the real answer? | Check once during M10b: consume one already consumed license-tester purchase again (a one-off harness call; a replayed app send does not call consume) and record Google's status and message, never the token; if it differs, change BL-35's match. Until then a mismatch only leaves the purchase in admin's unconsumed warning, never a double grant. | 43 BL-35 |

## Pending: token cost per chat message (raised 2026-12-09)

A one-line question ("what is the time?") used about 17,000 tokens. Settings > Usage
for 7 days (116 calls) showed cache write 1,152,416 (66%), cache read 526,084 (30%),
input 9,236 (1%), output 49,572 (3%), about 20,000 tokens a chat call. These figures are
from 2026-12-09, before hosted AI, model routing and the CL-20 changes. Users now spend
Ahaarly credits (spec 24), and [46](46-ai-cost-measurement.md) measures the present cost
(it answers TC-Q1). Each change to requests still becomes a spec edit before any code.

| ID | Question | Proposed default | Affects |
|---|---|---|---|
| TC-Q2 | Should the default history be smaller, with older context fetched on demand? "Same drink as yesterday" can use `get_food_log`, and "what is the time?" needs none. | Send fewer recent exchanges plus a short summary of older ones; Claude uses `get_food_log` and possibly a new chat-history search tool for older references | 14 Request context, 15 LT-01, 08 |
| TC-Q3 | Where should cache breakpoints go, and is caching worth paying for on a cold message? Is the longer cache lifetime worth its higher write price? | Cache only the stable prefix; avoid writing the volatile tail when no quick follow-up is likely; keep the default lifetime unless data says otherwise | 06 CL-01, MR-07 |
| TC-Q4 | Can the fixed prefix shrink (tool schemas, system prompt, skills) without hurting answers? | Trim after TC-Q1 measures it; keep tool definitions byte-stable between calls | 06, 15, 22 |
| TC-Q5 | Should a fast-model classifier decide model and context per message, as many LLM chat apps do? | Not first: it adds a call and latency, and must see context to judge it. Revisit after TC-Q2..TC-Q4 under MR-09 | 06 MR-01, MR-09 |

## Pending: Google Play launch (raised 2026-12-08)

Found in the pre-launch review. In scope since 2026-12-09 (PL-Q1, milestones M8 to M11 in spec 00).
Each item becomes a spec edit before any code; answers are collected in [23 Play launch](23-play-launch.md).
Play requires new personal developer accounts to run a closed test with at least 12
testers opted in for 14 consecutive days before production access, so the closed test
start date drives the launch date.

| ID | Question | Proposed default | Affects |
|---|---|---|---|

## Hosted AI and credits (raised 2026-12-16)

Tracked in [24](24-hosted-ai-credits.md#open): HA-Q1 final pack prices (default adopted
2026-12-21; the CA's GST view before the open beta), HA-Q5 a subscription later. HA-Q3 and
HA-Q4 were answered as defaults on 2026-12-21 ([43](43-play-billing.md) BL-70, BL-53).

## Answered (2026-12-22)

| ID | Answer | Landed in |
|---|---|---|
| TC-Q1 | Measured by the spec 46 harness: block sizes by token counting and cost by real runs on invented data. | [46](46-ai-cost-measurement.md) CM-05..CM-07 |
| MP-Q3 | Yes: warn from fixed word lists on the barcode result, the review table and the saved food; never say a food is safe; never block saving. | [45](45-allergen-warnings.md) |

## Answered (2026-12-21)

| ID | Answer | Landed in |
|---|---|---|
| PL-Q22 | Operator decision 2026-12-21: build Play Integrity before go-live, log-only, in parallel with the closed test. Product owner defaults: standard requests on every hosted AI request and voucher redemption in the `play` build only (the `site` build never asks), bound by a request hash of the action and the existing request id, sent in `Ahaarly-Integrity-*` headers within an 800 ms (AI) or 2,000 ms (voucher) wait; decoded by Google asynchronously off the request path with per-account (100) and service (8,000) daily decode budgets; only the verdict summary kept 90 days and deleted with the account; admin Integrity tab, user detail and overview; Terms change not material. Enforcement is PI-Q1. | [42](42-play-integrity.md) PI-01..PI-53 |
| PL-Q23 | Operator decision 2026-12-21: build Play Billing before go-live, early enough to test and stabilise it on a Play track (M10b); billing protection goes on with it; store listing device checks stay off. Product owner defaults: consumable packs of HA-51 sold only in the `play` build, offered only when the server is configured and the admin switch is `testers` (M10b) or `on` (M10c), default `off`; HMAC account reference as `obfuscatedAccountId`; the server verifies with `purchases.productsv2`, grants once keyed on the purchase token, then consumes; pending payments grant nothing; app resend on start and when Credits opens, a 10-minute server retry job, authenticated Pub/Sub notifications and a daily voided poll; clawback with spent credits as debt; purchase records kept 8 years after the financial year without the account link; Play Integrity bound to the purchase token with a 2,000 ms wait; Terms change material (clause 15 rewritten). The four billing protection items are BL-Q1. | [43](43-play-billing.md) BL-01..BL-85; [24](24-hosted-ai-credits.md) HA-50..HA-58 |
| PB-Q1 | Specified on 2026-12-21 in its own spec, as asked: products, server verification, refunds and clawback, Terms clauses 9, 10, 15 and 19. Built before go-live (PL-Q23), not after the internal track settles. | [43](43-play-billing.md) |
| HA-Q3 | Expiring consumable credits are allowed: no Play policy page read forbids an expiry, and the Payments policy requires clear terms and pricing, so validity is shown on every pack row, the receipt and the Play product description, and the Terms say unused credits expire without refund. Default. | [43](43-play-billing.md) BL-70 |
| HA-Q4 | Purchase records and `play` ledger entries are kept 8 years after the end of the financial year of the purchase, with no account link after deletion, then purged. Default; the CA confirms it covers the GST and income-tax record periods. | [43](43-play-billing.md) BL-53; [24](24-hosted-ai-credits.md) HA-81 |

## Answered (2026-12-20)

| ID | Answer | Landed in |
|---|---|---|
| UC-Q1 | Rewrite the "hosted AI" copy per UC-09: delete the two backup notes that name AI credentials, "Hosted AI balance" becomes "Credits" in the app and the preview; add the string-scan test. Folded into the wider copy diet. | [37](37-ui-conventions.md) UC-09, UC-22 |
| RV-Q4 | Pin both signing certificates and make the pins required: the workflow and preflight fail when `AHAARLY_RELEASE_CERT_SHA256` or `AHAARLY_UPLOAD_CERT_SHA256` is missing or differs. The operator sets both variables from the v0.24.0 digests when it is built. | [11](11-release-and-repo.md) RL-04 |
| RV-Q5 | No required reviewers on the `production` environment; leave it so. The operator is the only operator, and the environment's tag policy (`main`, `v*.*.*`) already limits who can use the signing secrets. Checked on GitHub 2026-12-20. Add a reviewer if a collaborator joins. | [11](11-release-and-repo.md) RL-04 |
| RV-Q2 | Moot on 2026-12-20: the first-share note was removed, so no draft waits for an answer and none is lost; every eligible save is queued while sharing is on. | [31](31-packaged-food-capture.md) PK-18; [27](27-shared-food-catalog.md) SC-08 |

## Answered (2026-12-18)

| ID | Answer | Landed in |
|---|---|---|
| MP-Q2 | No longer applies: the Dashboard has no plan panel (DH-26); the plan shows only in the Meal plan tab. | [25](25-meal-planner.md) MP-38; [17](17-dashboard-and-hydration.md) DH-26 |
| MP-Q6 | Remove the switch and the chip. The owner: with planning gone from the + menu, the Settings toggle has nothing to hide. | [25](25-meal-planner.md) MP-42, MP-67; [04](04-settings.md) |

## Answered (2026-12-16)

| ID | Answer | Landed in |
|---|---|---|
| HA-Q2 | No automatic starter credits. Each closed-test tester gets one voucher of 100 credits, valid 60 days from redemption; further vouchers top up. | [24](24-hosted-ai-credits.md) HA-06 |
| UL-Q1 | Moot: the dollar estimate goes with bring-your-own-key; the server rate card prices web search per search (1 credit) and tokens together. | [24](24-hosted-ai-credits.md) HA-21, HA-23 |

## Answered (2026-12-15)

| ID | Answer | Landed in |
|---|---|---|
| AV-Q1 | Accept a value printed per serving when the same page prints the serving size; the server converts it to per 100 and shows the conversion. | [35](35-admin-ai-review.md) AV-09 |
| AV-Q2 | The Android app does not show field-level sources in v1; the API returns `fieldSources` and a later app spec decides the display. | [35](35-admin-ai-review.md) AV-16 |
| AV-Q3 | No checks on approved products in v1; later, as an operator action that creates a draft through SC-26. | [35](35-admin-ai-review.md) Scope |
| AV-Q4 | Invited seeders get no AI checks in v1; operator review only. | [35](35-admin-ai-review.md) AV-01 |

## Answered (2026-12-13)

| ID | Answer | Landed in |
|---|---|---|
| GA-Q3 | Keep the Terms version and acceptance time after account deletion, linked to the deletion reference and `sub` hash, for three years, then delete. | [19 Google sign-in](19-google-auth.md), GA-L7a |
| LI-Q1 | Plain labels, no score. UK front-of-pack "high" criteria for sugar, fat, saturated fat and salt until FSSAI notifies its own; FSSAI trans-fat-free condition; FSSAI Schedule I "high" conditions for protein and fibre. (Was SC-Q4.) | [34 Label insights](34-label-insights.md) LI-05..LI-07 |
| LI-Q2 | LI-2026-1 retains provisional 50 g; LI-2026-2 uses a fixed 54 g ICMR-NIN adult male RDA as a conservative nonpersonalized Ahaarly reference (10.8/5.4 g high). | [34](34-label-insights.md) LI-07 |
| LI-Q6 | Core per-100 strengths verified against FSSAI Version IV Schedule I; 54 g reference selected, alternative energy/serving routes deferred. | [34](34-label-insights.md) LI-24 |
| LI-Q3 | Barcode-linked and catalog foods only in v1; add a provenance field with the next `my_food` migration. | [34](34-label-insights.md) LI-01 |
| LI-Q4 | Ingredient flags after most catalog rows have ingredients text, as a separate ruleset. | [34](34-label-insights.md) LI-L1 |
| LI-Q5 | Claude does not see labels in v1; no tool or prompt change. | [34](34-label-insights.md) LI-18 |

## Answered (2026-12-12)

| ID | Answer | Landed in |
|---|---|---|
| WS-Q3 | Separately from the refresh, and live before the Play closed test (M10); the lawyer's review stays before production (M11). | [23 Play launch](23-play-launch.md) PL-28, [12 Site](12-site-and-updates.md) SU-02, [29](29-site-refresh.md) WS-04 |
| PL-Q18 | Chat text, photos and health lookups sent to Anthropic are "collected, not shared", for both own-key and credit users. | [23 Play launch](23-play-launch.md) PL-16 |
| PL-Q19 | Declare audio as collected, optional and processed ephemerally, for the online dictation fallback. | [23 Play launch](23-play-launch.md) PL-16 |
| PL-Q20 | Barcodes sent for catalog lookup are not linked to the user and need no Data safety entry. | [23 Play launch](23-play-launch.md) PL-16 |

## Answered (2026-12-10)

| ID | Answer | Landed in |
|---|---|---|
| PK-Q1 | Its own Settings switch, **Save packaged foods to My Foods**, on by default. | [31 Packaged food capture](31-packaged-food-capture.md) PK-08, PK-19 |
| PK-Q2 | Log the label values, keep the saved food, and offer **Update saved food**. | [31 Packaged food capture](31-packaged-food-capture.md) PK-09 |
| PK-Q3 | Link a barcode automatically only for one pack and one code; otherwise each item gets **Scan barcode**. | [31 Packaged food capture](31-packaged-food-capture.md) PK-04 |
| PK-Q4 | Superseded 2026-12-20: there is no first-share note; every share is silent (PK-18). Was: the first automatic share waits for the one-time note. | [31 Packaged food capture](31-packaged-food-capture.md) PK-18 |
| PK-Q5 | Each draft records `capture` (`chat`, `my_foods` or `seeding`) and the review queue shows it; validation is the same for all. | [31 Packaged food capture](31-packaged-food-capture.md) 27 SC-12, PK-17 |
| WS-Q1 | The public site stays static with view transitions and prefetch. The signed-in pages (`/admin` now, `/app` later) become one React and TypeScript app when admin first needs real interaction. | [29 Site refresh](29-site-refresh.md) WS-02, WS-06 |

## Answered (2026-12-09)

| ID | Answer | Landed in |
|---|---|---|
| PL-Q1 | Spec 00 is rewritten for public users, and Play publishing is in scope with milestones M8 to M11. | [00 Product](00-product.md) |
| PL-Q2 | A one-time **Set up AI** step with a link to get a key and a measured cost note; the app works without a key except for features that call Claude, which ask for one when used. | [04 Settings](04-settings.md) ST-16..ST-19 |
| PL-Q3 | Reviewers sign in with any Google account and get a spend-limited key from a review-only Anthropic workspace, given only in the Play Console App access notes and rotated after each review. No demo mode. | [23 Play launch](23-play-launch.md) PL-01..PL-05 |
| PL-Q4 | A site page with Google sign-in that creates the same pending deletion request as the app, without creating a session. | [19 Google sign-in](19-google-auth.md) GA-L4, GA-L5 |
| PL-Q5 | A terms page on the site, "Estimates, not medical advice" in onboarding and under AI estimates, and a minimum age of 18. | [23 Play launch](23-play-launch.md) |
| PL-Q6 | Required by Play. **Report** on every AI reply sends only that reply, a reason and an optional comment to an admin queue; the reporter's ID is removed at review. | [14 Chat interaction](14-chat-interaction.md) RP-01..RP-06 |
| PL-Q7 | Keep eight: nutrition and hydration write and read, steps, active calories, weight, height. Drop body fat, exercise sessions and older history from both builds. | [15 Health context](15-lookup-tools-and-health-context.md), [11 Release](11-release-and-repo.md) RL-15 |
| PL-Q8 | `drive.appdata` is non-sensitive, so no full app verification; brand verification of the consent screen before the closed test; no wider scopes. | [23 Play launch](23-play-launch.md) PL-06..PL-08 |
| PL-Q9 | `site` and `play` flavors with the same app ID and version code; CI uploads the `play` AAB to the internal track; the existing release key becomes Play's app signing key so site installs can move to Play in place. | [12 Site](12-site-and-updates.md) UP-09, [11 Release](11-release-and-repo.md) RL-14, [23 Play launch](23-play-launch.md) PL-09..PL-11 |
| PL-Q10 | Drafted for review: listing text, graphics plan, Data safety answers with open points, content rating, audience and health declarations. | [23 Play launch](23-play-launch.md) PL-12..PL-19 |
| PL-Q11 | Per-account rate limits on every signed-in endpoint plus the daily AI cap, a load test on the production VM before M11, and Grafana alerts for memory, proxy errors and latency. | [18 Backend](18-packaged-food-backend.md) PB-10..PB-12 |
| PL-Q12 | Pre-launch report on every test upload, a spread of tester devices common in India, CI UI smoke tests on an emulator, and the manual release checks before each promotion. | [23 Play launch](23-play-launch.md) PL-24..PL-27 |
| PL-Q13 | Keep Drive backups without app-level encryption; state clearly that they are private in the user's `appDataFolder` and encrypted by Google; an optional passphrase may come later. | [09 Backup](09-backup.md) BK-11 |
| PL-Q14 | Account deletion and the Play build in M8; Cloudflare Tunnel health alerts (PB-L1) before the open beta; edge request logs (PB-L2) after production. | [00 Product](00-product.md), [18 Backend](18-packaged-food-backend.md) |
| PL-Q16 | Own-key users see an estimated dollar cost from a price table shipped with the app and checked each release; credit users see credits only. | [10 Usage log](10-usage-log.md) UL-06..UL-08 |
| PL-Q15 | Statuses re-checked against code and passing tests (Android, backend, telemetry); spec 08 folded into 13, 14 and 15; superseded lines older than a release trimmed. Requirements whose tests do not yet name them are listed in each status. | [README](README.md) |
| PL-Q17 | Product fields only go to Ahaarly's review queue; nothing goes to Open Food Facts. | [27 Shared food catalog](27-shared-food-catalog.md) SC-07, SC-08 |
| SC-Q2 | **Share new products with Ahaarly** is on by default, described by the privacy policy and the Settings subtitle (the one-time note was removed 2026-12-20, PK-18). | [27 Shared food catalog](27-shared-food-catalog.md) SC-08 |
| SC-Q1 | A product draft keeps the submitting account's ID until review, for the daily limit and blocking abuse only; review removes it. | [27 Shared food catalog](27-shared-food-catalog.md) SC-10 |

## Answered (2026-12-08)

| ID | Answer | Landed in |
|---|---|---|
| MF-Q11 | Keep the My Foods session, draft and photos on the device until Save or Discard, and offer to resume. | [13 My Foods](13-my-foods.md) |
| OB-Q1 | Identify Android telemetry and crash events with an anonymous random install ID unlinked from the Google account. | [21 Observability](21-observability.md), OB-05 |
| OB-Q2 | Offer one **Diagnostics and usage** switch in Settings, on by default, disclosed in the privacy policy. | [04 Settings](04-settings.md) ST-15; [11 Release](11-release-and-repo.md) RL-16; [21 Observability](21-observability.md) OB-05, OB-09 |
| OB-Q3 | Skip OpenTelemetry SDKs for now; ingest compact JSON through a Cloudflare Worker into Workers Analytics Engine and Workers Logs, visualized in Grafana Cloud Free. | [21 Observability](21-observability.md), OB-01..OB-03, OB-08 |

## Answered (2026-12-07)

| ID | Answer | Landed in |
|---|---|---|
| REL-Q1 | Keep direct Claude API calls with the user's own key. Hosted AI waits for payments. | [00 Product](00-product.md) |
| GA-Q1 | Tie this installation's data to the first verified Google account. | [19 Google sign-in](19-google-auth.md), GA-08 |
| GA-Q2 | Defer in-app deletion requests until before the Play release. Confirm the request, suspend access, then review, delete and respond manually. | [19 Google sign-in](19-google-auth.md), GA-L1..GA-L3 |
| DH-Q1 | The dashboard reads steps, nutrition, and hydration from Health Connect, including meals and drinks logged in other apps. | [17 Dashboard and hydration](17-dashboard-and-hydration.md), DH-06 and DH-07 |

## Answered (2026-12-06)

| ID | Answer | Landed in |
|---|---|---|
| BK-Q1 | Data stays on the device; Drive keeps automatic backup copies so a reinstall loses nothing. No live sync, no server | 00 P-11; 09 BK-09 to BK-19 |
| HC-Q1 | Add a link from Settings into Health Connect and an optional older-history read; water logging is in scope for later | 03 HC-18, HC-L1; 15 HX-07 |
| PR-Q1 | Settings moves to the bottom of the chat menu beside a small profile (name and photo); the header keeps My Foods | 16 |
| Q-13 | Weight, height, body fat, steps, active calories burned, exercise sessions; each off until turned on | 15 HX-01 |
| Q-14 | About me asks for birth year and sex, both optional | 15 HX-05 |
| Q-15 | Above 40 saved foods, lookups only | 15 LT-06 |
| Q-16 | 4 lookups per message | 15 LT-02 |
| Q-17 | Drop the unbuilt summaries; use lookups and About me | 08, 15 |
| Q-01 | Xiaomi 17, recent Android. Health Connect is the target | 00, 01, 03 |
| Q-02 | Chat defaults to Sonnet; summaries can use Haiku (default Haiku, choosable) | 04 ST-07a, 06 CL-14, 08 |
| Q-03 | Photos included in backup; Google Drive sync later | 09 BK-04, BK-08 |
| Q-04 | Edits and deletes sync to Health Connect | 03 HC-09, HC-10 |
| Q-11 | Samsung Health is installed on the Mi 17; check it during M1, non-blocking | 00 R-01, 03 |
| Q-05 | A day runs 04:00 to 04:00; food after midnight belongs to the previous day. **Changed 2026-12-31:** days are midnight to midnight; only the new chat waits until 04:00 (DC-03, DC-03a). **Changed 2027-01-02:** the new chat starts at midnight too, and the open chat decides the day (NC-01, NC-06) | 05 DC-03, DC-13; 49 |
| Q-06 | Log every nutrient Health Connect accepts | 02 catalog, 03, 06, 07 |
| Q-07 | Photos kept 30 days by default, configurable | 04 ST-10, 05 DC-14 |
| Q-08 | Effort default `medium`, changeable | 04 ST-09 |
| Q-09 | Public repo; may publish on Google Play later | 11 RL-14..17 |
| Q-10 | Commit directly to `main` | CLAUDE.md |
| Q-12 | Settings opens a dedicated AI setup screen for the API key, model choices, and effort | 04 ST-11, 05 DC-01 and DC-08 |
| (extra) | Confirm before saving: show a table of what is written, editable | 07 CF-11, CF-12; 03 HC-12 |
| MF-Q1 | My Foods opens from a list icon beside Settings. Its searchable list opens the food detail view and Add food chat. | 13 |
| MF-Q2 | One reference portion per food, with a known weight or volume when available. Scale by the amount eaten. | 13 |
| MF-Q4 | Supply saved foods as context with prompt caching. An exact match skips fresh lookup and estimation. | 13 |
| MF-Q5 | Adding and updating a food starts with AI. The proposal is editable before saving and a saved food can be edited in the app. | 13 |
| MF-Q6 | Warn when a proposal is incomplete and let me correct it. The food chat accepts food photos, front and back packaging photos, and screenshots. | 13 |
| MF-Q6a | Missing essential values block saving. Unknown values stay blank and a supplied zero is valid. | 13 |
| MF-Q7 | A saved food does not require its original photos. The draft defaults to clearing the temporary photos after saving. | 13 |
| MF-Q2a, MF-Q3a | Chat asks for missing serving or product details when needed. It can use the photos already supplied. | 13 |
| MF-Q9 | Corrections to a saved food apply to future use. Past logs keep their saved values. | 13 |
| CHAT-Q1 | A conversation can span days. New chat starts a fresh conversation, and logging for yesterday keeps the same conversation and uses yesterday's food date. | 14 |
| CHAT-Q4 | The left chat menu provides search and access to all resumable conversations. Chats get a title based on the conversation and can be renamed. | 14 |
| CHAT-Q5 | Food log is in the left menu, with a plate icon and a date picker in the log view. Superseded 2026-12-09: it opens from the chat header on the open chat's day. | 14, 26 |
| CHAT-Q6 | Show a confirmation modal before deleting a food log entry or adding a food to My Foods from chat. Show progress while a request is in flight. | 14 |
| CHAT-Q7 | Open today's default chat on the same day and offer a fresh chat on the next food day. Previous chats can be continued. Show creation dates in the chat list, with day numbers on the default daily chat icons. | 14 |
| CHAT-Q8 | Use Android's on-device speech recognition when available. Offer the device's Android speech service as a fallback with a prompt explaining that it may process audio online. | 14 |
| UP-Q1 (2026-12-19) | Updates come from Google Play only; the website's Download button opens the Play listing, and every new version is a required update (UP-14). | 12 |
| UP-Q2 (2026-12-19) | Keep building the APK and keep it on GitHub Releases; the website offers no APK (UP-14 6). | 12 |
| UP-Q1 | The chat banner's update action already works on my phone. Add the install action to the manual update flow and improve the Settings update section. | 12 |
| CG-Q1 | Is the Terms change for the automatic calorie goal material (new Terms version, "What changed" line and re-acceptance once GA-05d is built), or an addition to the existing estimates clauses that does not move the version? | Decided 2026-12-21 by the operator: material (default). The Terms version moves to 2026-12-21, including the backend default; re-acceptance for existing users waits for GA-05d/GA-05e | 41, 12 TM-04 |
| CG-Q2 | The sedentary factor 1.2 already allows for some daily movement, so a step credit partly counts it again. Subtract a baseline (for example the first 3,000 steps a day) before the share (CG-07)? | No. Since 2027-01-01 the shares are 50% (lose), 100% (maintain) and 110% (gain), so more is counted twice; the operator was told and accepted it. A baseline adds a number users must be told about. Revisit if users report the goal running high, most likely for maintain and gain | 41 CG-06, CG-07 |
| CG-Q3 | Later: correct the automatic goal from the user's intake and weight trend over several weeks, as MacroFactor does, and an automatic protein target (grams per kg)? | Intake and weight trend: not now, look at usage. Protein target: approved and built 2026-12-22, spec 44 | 41 |
| CG-Q4 | Is the Terms section 6 change for the 2027-01-01 activity credit material (new version, "What changed" line, new acceptance), or editorial? | Material (default): the sentence users accepted, that only part of activity is counted, becomes untrue. The operator approved the section 6 wording (spec 41) on 2027-01-01; **Decided 2027-01-01:** material | 41, 12 TM-04 |
| DH-Q1 | Should Claude ever ask whether an ambiguous drink (smoothie, shake, thin soup) counts, instead of deciding? | ANSWERED 2026-12-21: No. Ask the user only for a very big confusion; otherwise decide by wording, and the user can say "add it to fluids" (DH-37). | 17 |
| DH-Q2 | Offer an on-demand **Check my foods for fluids** pass in My Foods that has Claude classify every Not set food with a volume portion (one batch, review table, credits cost shown first)? | ANSWERED 2026-12-21 (owner left it to the product owner): Not now; keep interaction minimal. Foods become On one tap at a time with Remember (DH-39). | 13, 17 |
| DH-Q3 | Does the View drinks link chip open the Food log on the entry's food day (scrolled to the entry), or stay a plain label if the Food log cannot take a target? | ANSWERED 2026-12-21: plain label, not tappable (DH-41). | 17, 26 |
| DH-Q4 | Should switching the review switch Off for the same saved food a second time offer to set that food Off? | ANSWERED 2026-12-21 (owner left it to the product owner): No offer; Off per entry only, change it in My Foods (DH-36). | 13, 17 |

## Defaults adopted for implementation

| ID | Decision | Landed in |
|---|---|---|
| MF-Q3b, MF-Q4a | Accept aliases. Use Claude for typed matching and stored nutrition for calculations. Manual selection uses the saved food directly. | 13 |
| MF-Q6b | Require name, portion, calories, protein, total carbohydrate, and total fat. Zero is valid and unknown optional fields stay blank. | 13 |
| MF-Q8, MF-Q10 | Include foods in whole-app backup. Suggest saving a recognizable branded item or repeat food once per conversation. | 13 |
| CHAT-Q2, CHAT-Q3 | Copy on an explicit request with a resolved target. Deletion uses the existing review and removes the approved entry from both the local log and Health Connect. | 14 |
| SEC-Q1 | Build the app lock (fingerprint, face or screen lock)? On 2026-12-20 you left it for later "if users ask". It is now written out as SEC-13 (Draft), Off by default. **Decided 2026-12-29:** Yes, before the open beta: it is small, off unless chosen, and expected of an app that holds health data **Built 2026-12-29 (SEC-13).** | 40 SEC-13 |
| NB-Q1 | Approve the back-navigation draft of 2026-12-13? NB-02..NB-06 and NB-08..NB-11 were never approved or built: arrow and gesture alike, close the top layer first, one Discard question, say why a busy page stays, focus returns to the opener. UC-24 and QR-05 rest on NB-05 and NB-07. **Decided 2026-12-29:** Yes, all of them, with NB-03 as revised (fade only) **Built 2026-12-29.** | 16 NB-02..NB-12 |
| FL-Q1 | Removing a logged food asks first and then offers Undo. With Undo in place, is the question still wanted for a single food? **Decided 2026-12-29:** Keep it: it is the review step for a Health Connect removal (HC-12), and you asked for it (CHAT-Q6) **Amended 2026-12-29:** no question for a single food; Undo for 10 s (26 FL-19, 03 HC-12). | 26 FL-19, 37 UC-24 |
| DH-Q5 | Add a Last 30 days view to the Dashboard? The phone already holds the data for food and drinks; steps would be limited to what Health Connect allows. **Decided 2026-12-29:** Yes, after the Play launch, as its own round | 17 DH-03 (requirements to be written) |
| BK-Q2 | Keep an automatic local copy for a week after a restore, so a restore can be undone? BK-30 only offers an export first. **Decided 2026-12-29:** Not now: it doubles the space used and needs photos kept too; look at it again if anyone restores by mistake **Amended 2026-12-29:** keep a 7-day safety copy without photos (09 BK-31). | 09 BK-30 |
| FS-Q5 | SC-06 shares a web result only after an explicit **Save and share**; LT-12a shares a chat web result automatically while the sharing switch is on. Intended difference? **Decided 2026-12-29:** Yes: LT-12a is the later decision and covers chat only; My Foods barcode search unchanged | 27 SC-06, 15 LT-12a |
| CM-Q2 | Is a 30% margin floor right? The 500 pack passes by under 2 points once GST-registered **Decided 2026-12-29:** Keep 30% | 46 CM-12, 24 HA-51 |
| AW-Q1 | Should dish words that nearly always mean wheat (roti, chapati, naan, paratha, bread) or milk (kheer, raita) warn by name? Today a gluten user logging "2 rotis" gets only the footer line. **Decided 2026-12-29:** No: the operator said never guess from a dish; bajra and jowar rotis exist. Revisit if users ask **Amended 2026-12-29:** wheat breads show "Usually made with wheat. Check." (45 AW-10a). | 45 AW-10 |
| AW-Q3 | Should the meal planner's shorter allergen words (MP-21a) be replaced by the spec 45 lists? **Decided 2026-12-29:** Yes, in its own planner change after spec 45 is built **Built 2026-12-29 (MP-21a).** | 25 MP-21a, 45 |
| PT-Q1 | The ISSN stand puts 1.4 to 2.0 g/kg as enough for most exercising people. The approved middle column (active or 1 day of strength) is 1.2 to 1.4, and maintain with strength starts at 1.4, under Morton's 1.62 break point. Raise any of them? **Decided 2026-12-29:** No; keep the operator's table. ISSN is written for athletes and exercising people, and the strength range already reaches 1.6 and more | 44 PT-05, PT-09 |
| PT-Q2 | The weight cap uses BMI 25. The 2009 consensus for Asian Indians puts overweight from 23 and obesity from 25 ([PubMed 19582986](https://pubmed.ncbi.nlm.nih.gov/19582986/)). Cap at 23 for this audience? **Decided 2026-12-29:** Keep 25 as approved; 23 would lower the target of everyone above it by 8% of the reference weight | 44 PT-04 |
| PT-Q3 | The top of the lose range, 2.4, rests mainly on one 4-week trial in 40 young men training hard 6 days a week (Longland); Morton excluded energy-restricted people. Show a lower top? **Decided 2026-12-29:** Keep 2.4; it is only the top of a range, never the target, and ISSN allows 2.3 to 3.1 in this case | 44 PT-09 |
| PT-Q4 | PROT-AGE advises 1.2 to 1.5 for older people with acute or chronic disease but a limit in severe kidney disease. The app cannot know either. Enough to advise Fixed? **Decided 2026-12-29:** Yes; the wording names kidney disease and medical conditions | 44 PT-07, PT-16 |
| PT-Q5 | A weekly activity average near 300 kcal can move the target day to day (75 kg maintaining: 75 g or 90 g). Add a buffer, for example stay active until below 270? **Decided 2026-12-29:** Not now; add it if users report it | 44 PT-06, PT-11 |
| PT-Q6 | Later, fill the strength answer from Health Connect exercise sessions (needs a new read permission and declaration)? **Decided 2026-12-29:** No; ask the one question | 44 PT-01 |
| HC-Q1 | Without the history permission the app sees other apps' weight and height only from 30 days before its first grant, so an old height is invisible. Request the history permission? The developer should also check on a device that the built CG-02 read (all time up to now) returns the visible readings rather than failing for this limit. **Decided 2026-12-29:** No new permission; the user types it once. Do the device check before building CG-23 | 41 CG-02, CG-23, 15 |
| IR-Q1 | Build Stage B (on-device embeddings) at all, and with which model (Universal Sentence Encoder, EmbeddingGemma 300M, multilingual MiniLM int8)? Decide only after Stage A and shadow counts show the lexical misses. **Decided 2026-12-29:** Not yet; Stage A and shadow mode first | 38 IR-04, IR-09 |
| IR-Q3 | Model delivery per flavor: Ahaarly host or GitHub for `site`, Play on-demand asset pack for `play` **Decided 2026-12-29:** Decide with IR-Q1 | 38 IR-09 |
| IR-Q4 | Charge credits for local routing later? **Decided 2026-12-29:** No; local stays free (operator 2026-12-17) | 38 IR-08 |
| UP-Q3 | The website no longer links the APK (UP-14 6), but the release publication still mirrors it to `ahaarly.com/downloads/` and the release verify step checks that copy. Stop the mirror, change the deploy script and its rollback, and remove the old files from the server? **Decided 2026-12-29:** Yes, in its own change before the next release that needs it; the GitHub asset and `latest.json` stay | 12 UP-14 (requirements to be written) |
| IR-Q5 | History window for the personal index **Decided 2026-12-29:** 90 days | 38 IR-02 |
| PK-Q6 | Should foods whose nutrition was typed or estimated (with a barcode) also go to the catalog as drafts? The server accepts only `label_photo` and `web_search` sources, so this needs a new source value (for example `typed`) on the server first, then the app. **Decided 2026-12-29:** Yes, as source `typed`, flagged in review; server change first, then the app (31 PK-17b) | 27 SC-07, 31 PK-17b (requirements to be written) |
| PK-Q7 | Should products without a barcode but with name, brand, pack size and label nutrition be shared? Catalog drafts are keyed by barcode, so this needs a no-barcode draft type and a way for lookups to find it. **Decided 2026-12-29:** Not yet; barcode lookups are the only way the catalog is read today | 27, 31 PK-17b |
| SZ-Q1 | Also drop `armeabi-v7a` from the site release APK (about 10 MB)? Answered 2026-12-17: keep it for now | 12 UP-15 |
| TK-Q1 | Which token reductions in [06](06-claude.md) CL-20 should be built first (history window, on-demand meal planning, shorter prompt)? Each needs the matched cost and quality test before production. CL-20a, d and e are dealt with in spec 06; the open ones are CL-20b and CL-20c. **Decided 2026-12-29:** Run the [46](46-ai-cost-measurement.md) measurement first; then CL-20b, then CL-20c, only if CM-14 or CM-15 calls for it | 06 CL-20, 46 |
| RSI-Q1 | Enable the learning sandbox worker on a non-production host, and with what monthly budget cap (the worker calls no provider yet)? **Decided 2026-12-29:** Not yet; see operator-checklist item 19 and the findings of 2026-12-17 | 33 |
| LI-Q7 | Evaluate WHO South-East Asia 2026 full tables and future FSSAI notified warnings; dedicated edible-oil/fat trans-fat warning. **Decided 2026-12-29:** Deferred; LI-2026-2 retains UK warnings, contextual single-ingredient handling and excludes oils/fats from ordinary trans-fat warning. WHO download unavailable. | 34 LI-24..25 |
| LI-Q8 | What evidence fields and category rules support neutral facts and later RDA-dependent claims? **Decided 2026-12-29:** Keep neutral/micronutrient rules disabled; verified primary conditions documented in LI-24, evidence mapping and nutrient-specific RDA pending. | 34 LI-23..25 |
| WS-Q2 | Show only the current release's notes on the home page, or also a short list of the last few versions? **Decided 2026-12-29:** Current release only (WS-01) | 29 WS-01 |
| NV-Q1 | ~~Final design of the Meal plan tab.~~ Answered 2026-12-17: one fixed plan, slot tabs and a small planner chat (25 MP-60..69). Resolved. | 16 NV-07, 25 |
| MP-Q5 | Should the fixed meal plan and planner chat join incremental Drive sync, not only backup files? **Decided 2026-12-29:** No for now: backup files carry them (MP-68); sync carries food data only. | 25 MP-68 |
| NV-Q2 | Tapping the Chat tab while already in Chat: do nothing, or open History? **Decided 2026-12-29:** Do nothing (NV-02). | 16 NV-02 |
| RV-Q1 | `SessionStore.useSaved()` clears the session on any `GeneralSecurityException`, so a transient Android Keystore failure signs the user out. Which errors prove the key is gone? **Decided 2026-12-29:** Keep as is for v0.19.0 (a stuck session is worse); classify the errors after a device check. **Amended 2026-12-29:** retry once before clearing (19 GA-06). | 19 GA-05 |
| RV-Q3 | The voucher and catalog draft idempotency caches live in memory, so a restart or a second origin loses them (HA-84). Move them to the database? **Decided 2026-12-29:** Keep in memory; the worst case is an "already redeemed" message after a lost reply. | 24 HA-84 |
| NV-Q3 | Does the bottom bar hide while the keyboard is open, to give the composer room? **Decided 2026-12-29:** Keep it visible; revisit on device. | 16 NV-01 |
| NV-Q4 | Is a gear icon enough to find Settings (AI setup, Health Connect, backup, account deletion), or does Profile also need a labelled row? **Decided 2026-12-29:** Gear only (NV-06), with the Settings screen's own section names. | 16 NV-06, 04 ST-12 |
| MP-Q1 | Is the calorie floor right: the higher of 1,200 kcal and target minus 500? Should it depend on sex or age (HX-05)? **Decided 2026-12-29:** Keep the flat rule for v1 **Amended 2026-12-29:** the floor follows sex as CG-05 does (25 MP-31). | 25 MP-31 |
| MP-Q4 | "No beef", "no pork" and Jain rules (no root vegetables) cannot be checked from `animal_products`. Add finer fields, or leave them to the guide? **Decided 2026-12-29:** Leave to the guide for v1; check names against a short word list in `PreferenceCatalog` | 25 MP-21 |
| RP-Q1 | Should Claude's replies have thumbs up and down (with an optional note) for answer quality, beside Report (RP-01)? Any rating that leaves the phone carries the reply text, which is my food data. **Decided 2026-12-29:** Not in v1. If added: local only, counted per skill and prompt version (CL-18) in telemetry with no text; text is sent only when I tap a separate Send with a preview, as RP-02 | 14 RP-01..RP-06, 21, 22 SK-32 |
| DS-Q2 | Should photos wait for Wi-Fi while rows go up on any network? **Decided 2026-12-29:** No; one photo is a few hundred KB and is sent once. Revisit if users ask. | 32 DS-07, DS-09 |
| DS-Q3 | Phase 2: with two Android phones, should both write web or other-device entries to their own Health Connect? **Decided 2026-12-29:** Yes; each phone's Health Connect is separate and client record ids prevent duplicates within it | 32 DS-33 |
| BR-Q1 | Should the logo gain a thali ring: a plate rim around a filled bowl (a food mound under the sprout)? Raised 2026-12-17; concept in `docs/brand/logo-concept-thali-ring.svg`, same green and one colour, ring inside the 66dp safe circle. **Decided 2026-12-29:** Keep the current mark. If adopted later: touch up the concept, check it at 24px and as the monochrome themed icon, then change DESIGN.md Logo and all logo files together. | DESIGN.md Logo |
| DS-Q4 | Phase 2: should chatting on the website send each turn to Drive right away so the phone sees it within seconds, or on the same 30-second debounce? **Decided 2026-12-29:** Same debounce as the app (DS-07) | 32 DS-07, DS-32 |
| PL-Q21 | App-side fixes for flaws the Play screenshots hide at capture time (PL-15c): the drink-chip tick is not vertically centred, the review table is wider than the sheet (Carbohydrate, Fat and Fibre need a horizontal scroll), the Add drink date field shows DD/MM/YYYY under a YYYY-MM-DD label, and the Hydration card title row wraps its tools onto a second line **Decided 2026-12-29:** Fix in the app as ordinary small changes; the screenshots keep their capture-time polish until then | 23 PL-15c |
| PI-Q2 | Turn on Play Integrity's optional environment verdicts (app access risk, Play Protect) or device recall? They make Google collect more (app activity) and change Data safety. **Decided 2026-12-29:** No; only the extra device labels and recent device activity (operator checklist I2). Revisit with PI-Q1. | 42 PI-24, PI-51 |
| PI-Q3 | Google's default is 10,000 decodes and 10,000 preparations a day per Cloud project. When should the operator ask Google for more? The request needs the app on Play, a linked project, and can take up to a week. **Decided 2026-12-29:** When the 7-day peak of daily decodes (admin, PI-32) passes 6,000, and in any case before the open beta (M10c) if the beta's expected AI requests a day exceed the service budget. | 42 PI-05, PI-23 |
| BL-Q3 | Should the server refund and revoke a purchase it rejects (`orders.refund` with revoke) instead of leaving it unconsumed for Google's automatic refund after 3 days? It needs a refund permission for the billing service account. **Decided 2026-12-29:** Not now: rejections are rare (a deleted account, an unknown product); the operator can refund sooner in Play Console. Revisit if admin shows rejected purchases. | 43 BL-34, BL-46 |
| SC-Q3 | Should home-cooked dishes (AI estimates per 100 g) go into the shared catalog too, or only barcoded products? **Decided 2026-12-29:** Barcoded products only at first; revisit once the review load is known | 27 |
| SND-Q1 | Later (noted 2026-12-29): give Ahaarly its own chime for notifications and alerts, recognisably the app's, made with ElevenLabs. Which alerts play it, and can it be turned off? Before use, check that the ElevenLabs plan allows commercial use in a shipped app, and the Terms impact. **Decided 2026-12-29:** Yes, after the user-testing fixes: one short chime of Ahaarly's own, made with ElevenLabs; the user can silence it; the phone's silent and Do Not Disturb settings apply. Which alerts play it, the licence and the Terms impact are settled in its requirements. **Amended 2026-12-29:** only water reminders send a notification, so the chime is theirs. Their channel has default importance (17 DH-31); a new sound needs a new channel. | Notifications, Settings, 12 TM-04 (requirements to be written) |
| TH-Q1 | Later (asked 2026-12-29): add a theme choice in Settings: Device setting, Light or Dark. Today the app only follows the device. **Decided 2026-12-29:** Yes; default Device setting, applied at once and remembered on the phone **Built 2026-12-29 (DX-40).** | 04 Settings, 30, DESIGN.md (requirements to be written) |
| BK-Q1 | A backup made by v0.30.0 can carry chat action fields that v0.29.0 cannot read, so restoring it on a phone still on v0.29.0 can fail when that chat opens. Read action payloads ignoring unknown fields from now on, or raise the backup version so older apps refuse the file? (v0.30.0 release review) | 09 |
| BK-Q2 | If the reply to an account deletion request is lost, the copy kept to undo a restore stays for up to 7 days, though BK-31 says deletion removes it. Remove it then too? (v0.30.0 release review) | 09 BK-31 |
| DC-Q1 | After export and restore, a deleted chat photo reads "Photo removed after N days" instead of "Photo deleted". Keep the difference in the backup? (v0.30.0 release review) | 04 DC-18 |
| CF-Q1 | A food logged with Select food always gets the meal "Other", because nothing sets it; changing it takes three taps. Should the card suggest the meal from the time of day, or from when I usually eat that food? (found 2026-12-31 while writing CF-20) **Decided 2026-12-31:** Yes, from the time of day. | 07 CF-26 |
| MR-Q1 | If the fast model is weak only on mixed plates, should a photo card offer **Check more carefully**, which runs that photo once on the deep model and costs more credits? Decide after the photo test or real use on the fast model. | 06 MR-10, MR-11 |
| DH-Q6 | Claude sometimes logs a drink with a stated volume ("200 ml apple juice") as food and leaves out the drink row, so it does not count in hydration, and the DH-35a note then wrongly says no amount was given. Measured 2026-12-31 on the fast model, three messages 12 times each: 36 of 36 right with the current prompt, 33 of 36 with v0.31.0; one more miss in a preflight. Should the app add the drink row itself when the food is a drink by the DH-35a test and its unit is mL or L? (proposed: yes, in the next release) **Decided 2027-01-01:** Yes, first for the next release. The app uses its own list of drink words, stricter than the DH-35a test, so oil, syrup and sauces are not counted. | 17 DH-35b |
| DH-Q7 | The weekly balance counts any day with food logged, so a half-logged day makes the week look further under. Leave out days that look incomplete, or say so on the card? | No (default): any rule for "incomplete" would guess, and "N of 6 days" with Daily values lets the user check. Revisit if the balance is reported as misleading | 17 DH-55 |
| MP-Q7 | Should the food chat also offer **Stop planning breakfast** when I say I skip it there? | No (default): the food chat does not plan (MP-67), and "no breakfast today" while logging is not a request to change the plan | 25 MP-81 |
| MP-Q8 | The automatic fix of a plan (MP-84) costs a second request. Charge it like any other? | Yes (default), as corrections are charged in the food chat; watch planner cost in Usage | 25 MP-84, 24 |
| MP-Q9 | The week digest sent to the planner includes each day's calorie and protein targets, including automatic ones, even when the Health Connect kinds behind them are not shared with Claude. CG-18 and PT-19 keep them out of the profile block. Leave them out of the digest too? | **Decided 2027-01-01:** No. Planning needs the targets, so they are always sent for it (MP-10b) and the Privacy Policy says so. | 25 MP-10, 41 CG-18, CG-19, 44 PT-19 |
| LR-Q1 | In the food chat, a table photo with no barcode in it plus a separate photo of the barcode is stopped with "Choose which product to review separately", even for one pack. Spec 28 LR-17 lifts this only in My Foods, where a session is one pack. Lift it in the food chat too? | No (default): a food chat message can hold two products, and a wrong pairing could reach the catalog. Revisit if it is reported | 28 LR-17, 31 PK-04 |
| LR-Q2 | Should the automatic second look also run in the food chat when a label item has no name, brand or pack size? | No (default): its photos of the front are already sent, and a reply there may ask about the amount eaten | 28 LR-15 |
| AW-Q4 | A pack in a foreign language can show "None of your allergies found in the ingredients we read. Check the pack." after a check that could not work. (1) An ingredient list in Vietnamese passes the AW-06 test, which only looks at the script, though the word lists are English and Hindi. (2) With CL-27 Claude's English translation of a Thai list passes too, where the Thai text today gives "Allergens not checked". Should such a list count as not fully read? | Open. Until it is answered CL-27 leaves ingredients as printed. Proposed: yes. Matches still warn, and with no match the food shows "Allergens not checked. Check the pack." | 45 AW-05, AW-06, AW-14; 06 CL-27 |
