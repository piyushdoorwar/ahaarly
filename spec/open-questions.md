# Open questions

Answer inline or in chat; answers move into the specs and this list shrinks.

## Open

| ID | Question | Proposed default | Affects |
|---|---|---|---|
| MP-Q1 | Is the calorie floor right: the higher of 1,200 kcal and target minus 500? Should it depend on sex or age (HX-05)? | Keep the flat rule for v1 | 25 MP-31 |
| MP-Q2 | Should tomorrow's active plan also show somewhere before tomorrow starts (dashboard or chat)? | No; it shows on the dashboard once it is today | 25 MP-38 |
| MP-Q3 | Should logging warn when a proposed food lists one of my allergens? | Later, using the same allergen IDs as the plan | 22 SK-A, 25 |
| MP-Q4 | "No beef", "no pork" and Jain rules (no root vegetables) cannot be checked from `animal_products`. Add finer fields, or leave them to the guide? | Leave to the guide for v1; check names against a short word list in `PreferenceCatalog` | 25 MP-21 |

## Pending: token cost per chat message (raised 2026-12-09)

A one-line question ("what is the time?") used about 17,000 tokens. Settings > Usage
for 7 days (116 calls) showed cache write 1,152,416 (66%), cache read 526,084 (30%),
input 9,236 (1%), output 49,572 (3%). A chat call averages about 20,000 tokens
(1,633,298 over 80 calls). A cache write costs more than plain input (about 1.25x) and a
read much less (about 0.1x), so caching saves only about 11% over no caching. The cause is
likely the cache lifetime (about 5 minutes) against meals logged hours apart, plus model
switches (MR-07). Most cold messages rewrite the whole prefix: tools, system prompt,
profile, My Foods and up to 12 exchanges (CL-01, 14 Request context). Users pay with their
own key, so this matters. Check current pricing and cache options before designing.
Each item becomes a spec edit before any code.

| ID | Question | Proposed default | Affects |
|---|---|---|---|
| TC-Q1 | How large is each part of a chat request (tools, static system prompt, profile, My Foods, replayed history), and which parts are fixed overhead on every call? | Measure with token counting on invented data; record the split per block before changing anything | 06 CL-01, 21 |
| TC-Q2 | Should the default history be smaller, with older context fetched on demand? "Same drink as yesterday" can use `get_food_log`, and "what is the time?" needs none. | Send fewer recent exchanges plus a short summary of older ones; Claude uses `get_food_log` and possibly a new chat-history search tool for older references | 14 Request context, 15 LT-01, 08 |
| TC-Q3 | Where should cache breakpoints go, and is caching worth paying for on a cold message? Is the longer cache lifetime worth its higher write price? | Cache only the stable prefix; avoid writing the volatile tail when no quick follow-up is likely; keep the default lifetime unless data says otherwise | 06 CL-01, MR-07 |
| TC-Q4 | Can the fixed prefix shrink (tool schemas, system prompt, skills) without hurting answers? | Trim after TC-Q1 measures it; keep tool definitions byte-stable between calls | 06, 15, 22 |
| TC-Q5 | Should a fast-model classifier decide model and context per message, as many LLM chat apps do? | Not first: it adds a call and latency, and must see context to judge it. Revisit after TC-Q2..TC-Q4 under MR-09 | 06 MR-01, MR-09 |

## Pending: Google Play launch (raised 2026-12-08)

Found in the pre-launch review. Parked while app bugs and the design update come first.
Each item becomes a spec edit (most likely a new spec 23 Play launch) before any code.
Play requires new personal developer accounts to run a closed test with at least 12
testers opted in for 14 consecutive days before production access, so the closed test
start date drives the launch date.

| ID | Question | Proposed default | Affects |
|---|---|---|---|
| PL-Q1 | Spec 00 is written for one user ("my phone", "my key"). How should it describe a public app, and does Play publishing move from Later into scope? | Rewrite 00 for public users; move Play into scope with its own milestones | 00 |
| PL-Q2 | How does a new user without an Anthropic API key get started? What does the app explain about getting a key and its cost, and what works before a key is saved? | Guided first-run step with a link to the Anthropic console, a plain cost note, and a usable app (log view, My Foods, dashboard) without a key | 04, 05, new 23 |
| PL-Q3 | How do Play reviewers get past Google sign-in and see the AI working? | Provide reviewer instructions and a reviewer account in Play Console; decide whether a demo mode is needed | 19, new 23 |
| PL-Q4 | Play also asks for a web link to request account deletion, not only the in-app flow (GA-L1..GA-L3). What does the web page do? | A site page that explains the steps and accepts a request for a signed-in Google account | 12, 19 |
| PL-Q5 | Terms of service, a health disclaimer ("estimates, not medical advice") and a minimum age: what do they say and where do they appear? | Terms page on the site, disclaimer in onboarding and the privacy page, 18+ | 12, 11 RL-16, 19 |
| PL-Q6 | Does Play's AI-generated content policy require in-app reporting of offensive AI responses? Check the current wording, then decide the flow. | If required, a Report action in the message long-press menu (MessageActions) | 14, new 23 |
| PL-Q7 | Which Health Connect permissions stay? Each one needs a justification in Play's Health Connect declaration. | Keep nutrition and hydration read/write and steps; review weight, height, body fat, active calories, exercise and older history | 03, 15, 17, 11 RL-15 |
| PL-Q8 | Google OAuth consent screen: move to production with branding verification, and confirm how Google classifies the `drive.appdata` scope. | Verify branding before the closed test; check the scope classification in the Cloud console | 09, 19 |
| PL-Q9 | Play build and release pipeline: the separate flavor without the updater (UP-09), uploading the AAB to Play from CI, and keeping version codes monotonic across site and Play builds. | `site` and `play` flavors; CI uploads the `play` AAB to the internal or closed track | 11, 12 |
| PL-Q10 | Store listing and Play Console forms: Data safety (from RL-16), content rating, short and long description, feature graphic, screenshots. | Screenshots from the local preview or invented data only (RL-11) | 11, 12 |
| PL-Q11 | Backend under public load: per-user rate limits on authenticated endpoints, Open Food Facts limits, and Lightsail capacity. | Add per-user limits and an OFF request budget; check capacity before production | 18, 19, 21 |
| PL-Q12 | Device coverage and test depth: only tested on one Xiaomi phone, no UI or instrumented tests. | Use the closed test for device spread; add smoke UI tests for sign-in, chat, confirm and backup | 01, new 23 |
| PL-Q13 | Drive backups have no app-level encryption ("revisit before a Play release", decisions 2026-12-06). Keep as is? | Keep unencrypted (private `appDataFolder`), state it clearly in the privacy text | 09, 11 RL-16 |
| PL-Q14 | Already specified but not built for Play: account deletion (GA-L1..GA-L3) and the Play flavor (UP-09). Also deferred: edge alerts and logs (PB-L1, PB-L2). When do they land? | Deletion and flavor before the closed test; PB-L1/L2 after launch | 12, 18, 19 |
| PL-Q16 | UL-04 shows no money amounts. Public users pay Anthropic with their own key and will want to know what Ahaarly costs them. Show an estimate? | Show an estimated cost per period from a price table shipped with the app, labelled as an estimate with a link to the Anthropic console | 10 |
| PL-Q17 | Answered 2026-12-09 by spec 27 (SC-07, SC-08): product fields only go to Ahaarly's review queue; nothing goes to Open Food Facts. Default of the switch is SC-Q2. | -- | 27 |
| SC-Q2 | Is **Share new products with Ahaarly** on by default (with a one-time notice and the privacy policy), or off until I turn it on? | On by default: SC-Q1 removes the account ID at review | 27 SC-08, 11 RL-16 |
| SC-Q3 | Should home-cooked dishes (AI estimates per 100 g) go into the shared catalog too, or only barcoded products? | Barcoded products only at first; revisit once the review load is known | 27 |
| SC-Q4 | Which published standard sets the label insight thresholds, and do flags come before a score? | Plain flags first; pick the standard when SC-L1 becomes its own spec | 27 SC-L1..SC-L4 |
| PL-Q15 | Spec hygiene: the index marks every area Approved even where the code is done, and spec 08 is mostly superseded by 15. | Mark finished areas Built; retire or fold spec 08; strike superseded lines in 05 (DC-05) and 07 (CF-07, CF-08), already marked | README, 08 |

## Answered (2026-12-09)

| ID | Answer | Landed in |
|---|---|---|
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
| Q-05 | A day runs 04:00 to 04:00; food after midnight belongs to the previous day | 05 DC-03, DC-13 |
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
| UP-Q1 | The chat banner's update action already works on my phone. Add the install action to the manual update flow and improve the Settings update section. | 12 |

## Defaults adopted for implementation

| ID | Decision | Landed in |
|---|---|---|
| MF-Q3b, MF-Q4a | Accept aliases. Use Claude for typed matching and stored nutrition for calculations. Manual selection uses the saved food directly. | 13 |
| MF-Q6b | Require name, portion, calories, protein, total carbohydrate, and total fat. Zero is valid and unknown optional fields stay blank. | 13 |
| MF-Q8, MF-Q10 | Include foods in whole-app backup. Suggest saving a recognizable branded item or repeat food once per conversation. | 13 |
| CHAT-Q2, CHAT-Q3 | Copy on an explicit request with a resolved target. Deletion uses the existing review and removes the approved entry from both the local log and Health Connect. | 14 |
