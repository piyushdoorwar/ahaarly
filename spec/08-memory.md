# 08 Memory

Status: Approved

> **Superseded in part (2026-12-06).** Saved-food selection (MM-03, MM-04) is now
> [15 LT-05, LT-06](15-lookup-tools-and-health-context.md#saved-food-context). The day and
> profile summaries and Settings > Profile (MM-06 to MM-11) were never built and are
> dropped: history comes from the `get_food_log` lookup and preferences from **About me**
> ([15 HX-05](15-lookup-tools-and-health-context.md#about-me-and-goals)). The text below is
> kept for history.

Three layers, cheapest first: the day's own messages, my foods, and a profile summary
built from day summaries.

## Layer 1: day messages

- MM-01 The full thread for the selected date is sent with every chat call (CL-01). Other
  days' threads are never sent.

## Layer 2: my foods

- MM-02 My foods are managed in Settings > My foods: list, search, edit, delete.
- MM-03 Relevant my foods for a call *(test: MyFoodMatcher)*:
  - If I have 40 or fewer, send all.
  - Otherwise send up to 40: every my food whose name, brand or alias shares a normalised
    token with the new message or the day's text, then fill by `times_used` descending.
  - Normalisation: lowercase, strip punctuation and diacritics, singularise trailing "s".
- MM-04 Sent as compact lines in system block 3:
  `mf_<id> | Amul toned milk | 200 ml | 116 kcal P6.2 C9.4 F6 Fi0`
- MM-05 When Claude returns a `my_food_id`, the item's macros are taken from my food scaled
  by quantity / serving, not from Claude's numbers. `source = my_food`, confidence `high`.
  `times_used` +1 and `last_used_at` set on Confirm.

## Layer 3: summaries

- MM-06 **Day summary.** When I leave a day (select another date, or the app goes to the
  background) and that day's `content_hash` differs from its stored summary's, a
  `SummaryWorker` job is queued for that date (unique per date, network required), using
  the summary model (ST-07a). Pending summaries are also checked on every app start, in case
  the phone's battery management delayed or killed the job (R-04). It sends
  the day's text messages (no images) and confirmed entries and asks for at most 120 words:
  what I ate, rough totals, anything notable (eating out, skipped meal, preferences I
  stated). *(test: SummaryPolicy decides when)*
- MM-07 **Profile summary.** After a day summary is written, the worker regenerates the
  profile from: the previous profile text + day summaries newer than `built_from`, capped
  at the last 30 days. Output at most 400 words of prose: typical meals and portions,
  regular brands, cooking style, patterns, stated goals. It must not include numbers it
  cannot support. *(test: prompt assembly and caps)*
- MM-08 `my_notes` (written by me in Settings > Profile) is never rewritten by the model.
  It is sent next to the profile and wins on conflict.
- MM-09 Settings > Profile shows the generated text (read-only, with last updated) and an
  editable "My notes" field, plus "Rebuild profile" (from all day summaries) and "Clear".
- MM-10 Summary jobs that fail retry with WorkManager backoff; a failure never blocks the chat.
- MM-11 A day with no messages and no entries gets no summary.
