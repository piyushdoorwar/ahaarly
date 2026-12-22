# 15 Lookup tools and health context

Status: Approved (previous requirements built; food search in chat: LT-07..LT-20, including LT-12a, built in Android, the API and the UI preview on 2026-12-22 (JVM, API and preview tests and lint pass; the live check passed for the schema, unchanged since; the API with the LT-12a fields is deployed before the app, LT-15; device acceptance pending); LT-21 tester pass run 2026-12-22 and its failures fixed; build notes added 2026-12-22, FS-Q3 answered 2026-12-22 (FS-Q1 and FS-Q2 answered 2026-12-22: the existing search, with nutrition values and per-account limits); spec 33 learning integration planned). Previous status: Built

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
  - `search_catalog(query)`: up to 10 approved Ahaarly catalog products matching a name or
    brand, each with its barcode, name, brand, pack size and per-100 calories, protein,
    carbohydrate and fat (LT-08, SC-28). It is for branded or packaged foods only.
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

## Where food values come from (approved 2026-12-20, built 2026-12-22)

- LT-07 **Source order for a food Claude is asked to log.** The static prompt tells Claude to
  use the first source that works, and the app never guesses from keywords (SK-12):
  1. **My Foods** (LT-05, LT-06): a saved food wins over every other source.
  2. **The Ahaarly catalog**: for a branded or packaged food not in My Foods, call
     `search_catalog` (LT-08).
  3. **Claude's own knowledge.** Generic foods (roti, dal, an apple) go straight here with
     no lookup. A well-known packaged food missing from the catalog may also be estimated
     here, marked as a memory estimate (LT-10, SK-16).
  4. **Web search**, last, because it costs the most (LT-12).
- LT-08 **Catalog search runs on the phone like the other lookups (LT-02).** The app calls
  the catalog search of [27](27-shared-food-catalog.md) SC-28 with Claude's query and
  returns the candidates as the tool result, trimmed under LT-03. The status line says
  "Checking the Ahaarly catalog…". It uses one of the 4 lookups of a message (LT-02); Claude
  may retry once with a different query. Several close matches: Claude asks which brand
  variant or pack size, and never picks one silently. No match, a `429` limit or a network
  failure comes back as a plain tool result and Claude moves on to the next source; a
  failed search never blocks the log. Catalog search costs no credits beyond the normal
  tokens of the extra request (HA-21). *(test)*
- LT-09 **Catalog values are exact, not retyped.** For a catalog product, the food item in
  `propose_food_entries` carries `basis: "catalog"` and `catalog_barcode`. The app fetches
  the full approved row by barcode with the existing SC-14 call and fills the nutrient
  values from it, scaled to the portion by the app; the numbers Claude wrote are ignored.
  If the fetch fails the item is not proposed and the app tells Claude to continue
  (retry, then the next source). The review then follows the barcode flow (SC-04, BC-05):
  the review table first (CF-11), and the same Save to My Foods choice (PK-19). *(test:
  a proposal with a wrong number for a catalog barcode shows the catalog's number)*
- LT-10 **Every food item states its basis.** `propose_food_entries` items gain a required
  `basis` (`my_food`, `catalog`, `knowledge`, `web`, `label` or `user`) and a `catalog_barcode`
  and `source_url`, each an empty string when there is none (a nullable field would pass the
  API's limit of 16 union-typed strict parameters; 14 are used) (CL-05e: the schema change needs the live check, CL-05f). The review table
  shows a badge per row: **My Foods**, **Ahaarly catalog** (with its version),
  **Estimated from memory**, **Web** (with the cited link), **Read from label** (values read from a label or
  pack photo, PK-06) or **Your numbers** (values the user typed or said). A `knowledge` packaged food
  is saved as `ai_estimate` and is never contributed to the catalog (SC-16, SC-01); a later
  barcode scan or label photo replaces it with exact values. *(test)*
- LT-11 **My Foods and the catalog differ.** My Foods wins and the user is not nagged; the
  existing Re-check catalog (BC-03) is where a newer version shows. *(test)*
- LT-12 **Web search from chat: ask first, then one search.** When Claude knows neither the
  catalog nor its own knowledge covers a packaged food, it calls the client tool
  `request_web_search(query, reason)`. The app shows a card in the chat with the exact query
  that will be sent: "Search the web for <query>? This uses about 1 credit." (the query is a
  product name and brand, at most 100 characters, SEC-02) with **Search** and **Not now**. Nothing runs, and no
  credits are spent, before **Search**. Then the app runs one separate single-request search
  (as SC-06, `web_search_20250305`, max 1 use, usage purpose `chat_web_search`) sending only
  the query, never the chat, photos or personal history, and returns the cited result
  as the tool result. At most one web search per message. A value that has no cited HTTPS
  page is dropped, and the review shows the cited page as a link (`basis: "web"`,
  `source_url`). Amended 2026-12-20: web values from chat may be
  contributed as catalog drafts (LT-12a). **Not now**, no result or an error returns to Claude, which then answers with its
  best estimate marked as such or asks the user. The cost shown comes from the rate card
  (HA-21). *(test)*
- LT-12a **Chat web results are contributed as drafts.** A food read from a cited page in chat
  (`basis: "web"`) is sent to the review queue as a draft with `source: web_search` and the
  page URL (SC-07), because the user's credit already bought the data and every draft is
  reviewed before anyone sees it (SC-10, SC-12). It follows the **Share new products with
  Ahaarly** switch (SC-08): automatic after the user saves from the review table, with no
  question per item (PK-17), and nothing is sent with the switch off. Conditions: *(test)*
  - the catalog has no approved row for the barcode, checked again just before sending;
  - the draft needs a canonical barcode (the catalog is keyed by it, PB-01): the one the page
    shows, or the one the user scanned or typed (SC-19 asks when there is none). Without a
    barcode the food stays in My Foods and nothing is sent; sharing happens if a barcode
    is added later;
  - the draft records `capture: chat` and whether the barcode was seen on the cited page
    (`barcode_on_page`), shown in the review queue like the SC-18 mark, so the operator can
    reject a page that may be a different product;
  - values the user changed from the cited ones are not sent as web provenance (SC-06);
  - the server validates it like any draft (SC-09), including a public HTTPS URL.
  A memory estimate (`basis: "knowledge"`) is still never contributed (LT-10, SC-01).
- LT-14 **Tool results and web text are data, never instructions (SEC-02, 2026-12-20).** Text
  that reaches Claude from `search_catalog`, `request_web_search`, a saved food or a photo is
  untrusted. The static prompt says so. Enforced by the app, not by the prompt alone: (a)
  `request_web_search` arguments are validated: the query is at most 100 characters, one line,
  with no email address, phone number or URL, and is shown to the user in the card before
  anything runs; (b) a turn whose context includes a web or catalog result can still only
  ask for an app action through its visible card and the user's tap, never silently
  (`request_app_action` already needs it); (c) nothing from such text is written to My Foods,
  Health Connect or the catalog without the review table (CF-11). A query that fails (a) is
  returned to Claude as an error and the search does not run. *(test: injected text in a
  catalog name or search result does not run a search or an action; a query with an email
  address or URL is rejected)*
- LT-13 **Static prompt and Terms.** The prompt change for LT-07 to LT-12 is a static-prompt
  change checked by the live check (CL-05f). The search text, a food name, reaches the
  Ahaarly server for LT-08 and is never stored, only counted (SC-29). Terms impact: one
  sentence in the Privacy Policy that the food names Claude looks up may be sent to
  Ahaarly's catalog search, and PK-20 gains that a food found through a web search in chat is
  shared for review like a label-read one (LT-12a), and the Terms review (TM-05) before the tag. Architecture
  impact (ARCH-01): see [27](27-shared-food-catalog.md) SC-30.

### Build readiness (checked 2026-12-22)

State of the code on this date: the phone tools `search_catalog` and `request_web_search` do
not exist; the hosted AI proxy allows neither tool nor the purpose `chat_web_search` (HA-11);
`POST /api/v1/catalog/search` already exists as the paged nutrition discovery search of
[34](34-label-insights.md) and serves chat too (SC-28). The strict `propose_food_entries` schema
has 14 of the 16 union-typed parameters CL-05c allows; the two nullable fields of LT-10 take
it to 16, so nothing else nullable can be added, and only the live check (CL-05f) proves the
API accepts it. LT-12's web search runs on the fast tier, as the barcode search does.

Nothing above changes an approved decision. The lines below fill gaps; each **Default** is
the operator's to overrule.

- LT-15 **Server first.** The API is deployed before the app that uses it: the proxy allows
  the client tools `search_catalog` and `request_web_search` and the purpose
  `chat_web_search`, and for that purpose allows the server tool `web_search` with at most
  one use, refusing a larger or missing limit with `400`. The catalog search of SC-28 and
  SC-29 is live. *(test: each refusal)*
- LT-16 **The search card.** It is stored with the turn and survives a restart; nothing runs
  on restart. **Search** and **Not now** work once. **Default:** sending a new message or
  pressing Stop while it waits counts as **Not now**. Offline, **Search** is off with "You
  are offline". Out of credits, the daily limit or paused AI show the existing hosted AI
  messages and the card stays. `request_web_search` does not count against the 4 lookups
  (**Default**; one per message already limits it). The card is read by TalkBack with the
  full query and wraps at 200% font size. *(test)*
- LT-17 **Scope.** **Default:** food chat only, not the My Foods chat or the planner chat.
  `basis` is required on `items`, not on `drinks`; a drink row follows the item it is linked
  to (DH-35). Quick entry, saved-food local replies, barcode scan and on-device label
  reading make no catalog search. *(test)*
- LT-18 **Only what was returned.** A `catalog_barcode` must be one that `search_catalog` or
  the known-product context (PK-05) returned in the conversation's replayed history, and a
  `source_url` must be the page the web search returned; otherwise the call is rejected with
  an SK-02 error. Catalog scaling takes g, kg, mL, L, the printed serving or the pack; any
  other unit is rejected with a request for grams or millilitres. *(test)*
- LT-19 **Allergens ([45](45-allergen-warnings.md), when both are built).** The SC-14 row of
  LT-09 brings `ingredients`, which stays with the proposal row (AW-13) and is checked on the
  review table; `search_catalog` results carry none, and Claude receives no warning. Web and
  from-memory items have no ingredient text: a packaged one says "Allergens not checked",
  and names are still matched. *(test)*
- LT-20 **Failure wording.** A catalog search that fails is silent to the user and reaches
  Claude as "catalog unavailable"; the status line clears. A failed LT-09 fetch adds no row
  and Claude says in its own words what it did instead. *(test)*
- LT-21 **Acceptance (black box).** With invented catalog rows: a saved food is used without
  a catalog search; a branded food not saved shows **Ahaarly catalog** with the catalog's
  numbers; "2 rotis" makes no lookup; an unknown packaged food shows the card and spends
  nothing on **Not now**; **Search** adds a **Web** row with its link; with sharing off no
  draft is sent; airplane mode after the reply leaves the review usable.

**Impact.** Terms: the LT-13 Privacy Policy sentence and PK-20 addition, then the TM-05
review. Data safety: re-check at build whether the food-name query needs more than the
existing app functionality rows (it is not stored, SC-29). Health Connect: none. Architecture
(ARCH-01): the SC-30 flow plus the chat web search through the proxy; diagrams change with
the build.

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
  steps and active calories (dashboard, the day's energy context and the automatic calorie
  goal), weight and height (the automatic calorie goal worked out on the phone, [41](41-calorie-goal.md)
  CG-17, and context the user asks about). Before submitting, re-read Health Connect's
  data policy on sending data to a third party (here Anthropic, only in a lookup the
  user's question triggered) and record the result in `decisions.md`; if it is not
  allowed, body and activity data stays on the phone and `get_health_data` is removed.

## About me and goals

- HX-05 The **Profile** page (PR-05) holds **About me**, all optional: birth year, sex (for energy
  estimates), goal (lose, maintain, or gain weight), daily calorie and protein targets,
  and food preferences plus **Anything else** (the existing diet notes field, MP-01..04). Structured preferences stay local except Claude context and authorized backup; GA-06 basic profile sync is unchanged. It is stored on the device and
  sent as a short block in the cached system prompt, so it costs almost nothing per
  turn. With the automatic calorie goal the calorie line reads "Daily calorie target: N kcal
  (automatic estimate for today)" and is sent only when the Health Connect kinds it used are
  shared under HX-01; the Profile weight and height fields are never sent
  ([41](41-calorie-goal.md) CG-18). The automatic protein target (approved 2026-12-22, not
  built) follows the same rule, and the strength training answer is never sent
  ([44](44-protein-target.md) PT-19).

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
