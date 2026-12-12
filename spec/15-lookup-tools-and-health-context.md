# 15 Lookup tools and health context

Status: Approved (previous requirements built; spec 33 learning integration planned). Previous status: Built

Claude gets data when it asks for it, instead of in every request. The same mechanism
lets it read my body and activity data from Health Connect, so it can answer questions
such as "what should I eat tomorrow?" with my log, goals, and activity in view.

These requirements govern the saved-food context in
[13 My Foods](13-my-foods.md#use-a-food-in-chat). They replace the old memory spec
([08](08-memory.md), folded).

## Why lookups, and where they do not pay

- A saved-food line costs about 40 tokens, mostly its full ID. With 40 foods the list
  is about 1,600 tokens, and because it sits in the cached prefix a turn pays about a
  tenth of that (cache read).
- A lookup is not free: Claude stops, the app answers, and a second request re-sends the
  conversation (mostly cached) and waits for a new reply. That is an extra call and a
  few seconds per lookup.
- So a small library stays cheaper as a cached list, and lookups pay off for a large
  library and for data that is rarely needed (history, weight, activity).

## Lookup tools

- LT-01 The food-logging chat offers read-only lookup tools alongside
  `propose_food_entries` and `request_app_action`. Their schemas are hand-written JSON.
  - `search_my_foods(query)`: up to 10 saved foods matching a name, brand, alias, or
    size, each with its ref, name, brand, size, serving, and calories, protein,
    carbohydrate, and fat.
  - `get_food_log(from, to)`: logged entries and per-day totals for up to 14 food days.
  - `get_health_data(kinds, from, to)`: daily summaries (not raw samples) for up to 30
    days of the kinds I have shared (HX-01).
- LT-01a Lookup tool schemas are non-strict to keep the request's compiled grammar within
  the API limit (CL-05e). The app validates their arguments before reading data and
  returns a descriptive tool result for malformed input.
- LT-02 The app runs a lookup itself, without a review step, because it only reads. It
  sends the result back in the same turn and Claude continues. A message allows up to 4
  lookups; after that the app tells Claude to answer with what it has. While a lookup
  runs, the status line names it ("Checking your saved foods…", "Reading your activity…").
- LT-03 Lookup calls and their results are stored with the turn, append-only like other
  content blocks, and replayed inside the 12-exchange window. A result is trimmed to
  4,000 characters.
- LT-04 Every request in a lookup loop writes its own usage row (purpose `chat`), so
  Usage shows the real cost of lookups.

## Saved-food context

- LT-05 With 40 or fewer saved foods, keep the cached list in the system prompt (cheaper
  than lookups), but each line uses a short stable ref (the first 8 characters of the
  food ID) instead of the full ID. The app resolves the ref back to the food.
- LT-06 With more than 40, send no list. Claude calls `search_my_foods` when a message
  might mention a saved food. This replaces the local 40-match selection in MM-03.

## Health context

Dashboard access to step totals is covered separately in
[17 Dashboard and hydration](17-dashboard-and-hydration.md). These requirements govern chat.

- HX-01 Sharing body and activity data is off by default. Settings > Health Connect gets
  a **Body and activity** section with a switch per kind: weight, height, steps, and
  active calories burned. Body fat and exercise sessions were removed for the Play launch
  (PL-Q7); the app no longer declares or requests their permissions. Turning one on requests that
  Health Connect read permission. Turning it off stops lookups for that kind. The
  permission itself is revoked in Health Connect, which **Manage in Health Connect**
  opens (HC-18).
- HX-02 The app reads only when Claude calls `get_health_data`, only for kinds that are
  on and granted, and only in the foreground. It sends per-day summaries: latest weight
  and height, steps per day, and active calories per day. The `get_health_data` kind enum
  lists only these four.
- HX-03 Health data enters Claude's context only as a lookup result in the turn that
  asked for it. Ahaarly keeps no separate copy; the result stays in that chat's history
  like any other message content, and so is included in backups of that chat.
- ~~HX-07~~ Removed for the Play launch (PL-Q7): no **Older history** switch, and
  `READ_HEALTH_DATA_HISTORY` is no longer declared or requested. Reads stay within the
  default window; a `get_health_data` result whose range starts more than 30 days ago
  notes that older data may be missing. The old text follows for reference.
  **Body and activity** ended with an **Older history** switch, off by default.
  Turning it on requests `android.permission.health.READ_HEALTH_DATA_HISTORY`, so reads
  can reach records from before the default limit (about 30 days before access was first
  granted). It covers the shared kinds and the selected-day nutrition reads (HC-13). The
  switch is shown only when Health Connect reports the history-read feature as available.
  Enable a nutrition or body and activity read permission before requesting older history.
  Each lookup keeps its 30-day range limit (LT-01). With the switch off, a
  `get_health_data` result whose range starts more than 30 days ago notes that older data
  may be missing and that **Older history** in Settings allows it. If the Android
  permission is still granted after the switch is turned off, Ahaarly limits these
  lookups and selected-day nutrition reads to the last 30 days. Turning the switch
  off leaves permission revocation to Health Connect.
- HX-04 The privacy text lists each kind and why each is read. The Play Health Connect
  declaration justifies each permission: nutrition write and read (logging and checking
  its own writes, day totals), hydration write and read (drink logging, fluid totals),
  steps and active calories (dashboard and the day's energy context), weight and height
  (targets and context the user asks about). Before submitting, re-read Health Connect's
  data policy on sending data to a third party (here Anthropic, only in a lookup the
  user's question triggered) and record the result in `decisions.md`; if it is not
  allowed, body and activity data stays on the phone and `get_health_data` is removed.

## About me and goals

- HX-05 The **Profile** page (PR-05) holds **About me**, all optional: birth year, sex (for energy
  estimates), goal (lose, maintain, or gain weight), daily calorie and protein targets,
  and food preferences plus **Anything else** (the existing diet notes field, MP-01..04). Structured preferences stay local except Claude context and authorized backup; GA-06 basic profile sync is unchanged. It is stored on the device and
  sent as a short block in the cached system prompt, so it costs almost nothing per
  turn.

## Planning

- HX-06 For "what should I eat tomorrow?" or "how am I doing this week?", Claude may use
  the lookups and answers in chat. A structured plan uses `get_week_digest` and `propose_meal_plan` (MP-11, MP-20..27); nothing is logged or
  written to Health Connect from a plan. Logging still goes through the review.

## Individual learning boundary (planned)

RSI-07 ([spec 33](33-ai-continuous-improvement.md)) reuses About me/My Foods for confirmed durable preferences. Never infer a durable restriction from one correction or share personal context across accounts. HX-01..04 foreground permission/context rules stay; no Health Connect values, history, notes or lookup payloads enter shared learning or worker.

## Release checks

- With 10 and with 60 saved foods, mention a saved food and check the usage rows: one
  call for 10 foods, one lookup round for 60, and the right food in the review.
- Turn on weight and steps, ask "how active was I this week?", and check that only
  those kinds were read and that turning them off stops the lookups.
