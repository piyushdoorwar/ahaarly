# Open questions

Answer inline or in chat; answers move into the specs and this list shrinks.

## Open

| ID | Question | Proposed default | Affects |
|---|---|---|---|
| -- | None right now | -- | -- |

## Answered (2026-12-08)

| ID | Answer | Landed in |
|---|---|---|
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
| CHAT-Q5 | Food log is in the left menu, with a plate icon and a date picker in the log view. | 14 |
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
