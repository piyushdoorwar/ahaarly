# Open questions

Answer inline or in chat; answers move into the specs and this list shrinks.

## Open

| ID | Question | Proposed default | Affects |
|---|---|---|---|
| -- | None right now | -- | -- |

## My Foods batch 1

| ID | Question | Proposed default |
|---|---|---|
| MF-Q1 | Where should My Foods open from, and should the day-chat composer let me pick a food? | A My Foods screen plus a picker from day chat. Plain-text mentions work too. |
| MF-Q2 | Should a food support several named portions, and what happens when I omit the amount? | Allow named portions with known conversions. Use the saved default, visibly, when there is one. |
| MF-Q3 | If several foods match a name or its shorthand, how should day chat choose? | Ask me to choose. Allow aliases so a unique shorthand such as “my latte” can match directly. |
| MF-Q4 | Should a message made entirely of clear saved-food matches skip the AI call? What about a mix of saved and new foods? | Build the saved-only proposal locally. Use AI when needed for the rest of the meal and calculate saved nutrients from library values. |

## Answered (2026-12-06)

| ID | Answer | Landed in |
|---|---|---|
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
