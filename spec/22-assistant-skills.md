# 22 Assistant skills

Status: Approved (SK-70..71 the attached entry is the target approved 2027-01-02 (operator's request), SK-70 built 2027-01-02, live check SK-71 passed 2027-01-02 (v0.34.0), phone check pending; SK-67..69 drinks in lookups and corrections approved 2026-12-25, built 2026-12-29; the live check of the new prompt runs before the next tag; SK-65..66 fluid classification and in-proposal drink approved and built 2026-12-21; existing requirements built; LK-27 choice Send feedback implemented, CI/device acceptance pending; spec 33 learning integration planned). Previous status: Built

Claude's chat work is organised as **skills**: one skill per job the user can ask for.
A skill is app code, not an Anthropic Agent Skill. It runs on the phone, where the
database, Health Connect, and screens are. Each skill has five parts:

1. **Trigger**: what the user says or does that calls for it.
2. **Contract**: the tool (or `request_app_action` type) and its fields, in a hand-written
   JSON schema. Food proposals and My Foods drafts use strict schemas; app actions,
   choices and read-only lookup tools use non-strict schemas, validated by the app, to
   limit compiled grammar (CL-05e). A field Claude
   must always state is required. "Unknown" is an explicit `null`, never an omitted field.
3. **Guide**: a short playbook in the tool description (when to use it, what to ask
   first, one example). Tool definitions are static and prompt-cached (CL-01), so a guide
   costs cache reads, not fresh input, on every turn.
4. **Validator**: pure Kotlin in `core/` that accepts the call or rejects it with
   reasons. The validator, not the model, decides what reaches a review or an action.
5. **Tests**: unit tests on the validator and live scenario cases (SK-30..SK-33).

This spec governs where it overlaps [06 Claude](06-claude.md) (CL-05, CL-08),
[13 My Foods](13-my-foods.md), [14 Chat interaction](14-chat-interaction.md#in-app-actions-from-chat),
[15 Lookup tools](15-lookup-tools-and-health-context.md) and
[17 Dashboard and hydration](17-dashboard-and-hydration.md) (DH-12, DH-13).

## Why

A drink proposal without `volume_ml` passed the schema (the field was optional), was
dropped by the app, and the app showed its own question ("How much ... did you
drink?") as if Claude had asked it. Claude's next tool result only said `discarded`,
so it repeated the same call and the chat looped. Saved foods could likewise reach the
editor without protein or carbohydrate, because the schema kept them in an open list.
Asking to open the dashboard did nothing, because no action could express it.

## Skill catalog

| Skill | Trigger (examples) | Contract |
|---|---|---|
| SK-A Log food | "I had 2 rotis and dal", a meal photo, photos of a pack | `propose_food_entries.items`, with the `label` block for a pack (spec 31, PK-06) |
| SK-B Log drink | "300 ml coke zero", "finished my bottle" | `propose_food_entries.drinks` |
| SK-C Save to My Foods | "save this to my foods", a label photo in the My Foods chat | `draft_my_food` (new) or `request_app_action` `save_food` |
| SK-D Update a My Food | "the oats are 380 kcal per 100 g, fix it" | `draft_my_food` (update of an existing food) |
| SK-E Delete an entry | "remove yesterday's chai" | `request_app_action` `delete_entry` |
| SK-F Open a screen | "open the dashboard", "scan a barcode", "show my foods" | `request_app_action` `open_screen` |
| SK-G Copy | "copy today's totals" | `request_app_action` `copy_*` |
| SK-H Show a day's log | "what did I eat yesterday" | `request_app_action` `show_log` |
| SK-K Show a saved food | "how much protein is in my oats", "show my paneer wrap" | `request_app_action` `show_food` |
| SK-I Look up | "how much protein this week" | `search_my_foods`, `get_food_log`, `get_health_data` (spec 15) |
| SK-J Ask with options | Any question with a short list of answers: which saved food, which entry, which size | `ask_choice` |
| SK-K Plan meals | What should I eat today or tomorrow? | `get_week_digest`, then `propose_meal_plan` (MP-10..27); `request_app_action` `add_avoided_food` for explicit consent (MP-35) |
| SK-L Edit an entry | "actually it was 2 rotis", "make lunch dal one bowl", "that chai was yesterday" | `propose_food_entries.items[].replaces_entry_id`, `replaces_open_proposal` |
| SK-M Correct a drink | "actually that was 500 ml", "remove that water" | `request_app_action` `edit_drink`, `delete_entry` |

A skill does not need its own API tool. Several skills share a tool when that keeps the
strict-schema budget (CL-05c) and the cached prefix small; each still has its own guide
section, validator, and tests.

## Shared rules

- SK-01 Every field the validator needs is required in the schema. A value Claude does
  not know is `null`. An optional (omittable) field is allowed only where its absence has
  one meaning that needs no follow-up (for example `consumed_at_local`: no time given).
  *(test: schema check per skill)*
- SK-02 Validators live in `core/` and return either `Valid(payload)` or
  `Invalid(errors)`, where each error has a stable code, the field path, and a one-line
  reason written for Claude (the wire error list retains readable field-path strings;
  structured issue codes are also included for typed failures). Database lookups supply
  facts to pure validators; persistence and stale-write checks stay in the repository.
  Example: `drinks[0].volume_ml: missing; give the consumed mL or ask
  the user`). *(test)*
- SK-03 A call with any invalid part is rejected whole. Nothing from it is shown, saved
  or executed, so a corrected call replaces it cleanly.
- SK-04 A rejected call is answered in the same turn with a `tool_result` that has
  `is_error: true` and the error list as its content. Claude continues the turn and
  corrects the call. Each correction request writes its own usage row (purpose `chat`),
  like a lookup (LT-04).
- SK-05 At most 2 corrections per user message, counted separately from the 4 lookups
  (LT-02). After the second failed correction the app sends one more error result that
  tells Claude to stop calling that tool and ask the user one short question in its own
  words. If Claude still calls the tool, the app ends the turn with "Claude couldn't
  complete that request" and Retry. On the fast tier, the message is first retried once
  on a second try (MR-05, MR-13).
- SK-06 The app never writes text into the assistant's message. Questions such as "How
  much did you drink?", "Which saved latte did you have?", or "Which day?" come from
  Claude, prompted by a validator error. App status (progress, outcomes of approved
  actions) appears as app UI, not as chat text in Claude's voice.
- SK-07a The correction loop (SK-04, SK-05) and the choice card (SK-J) apply to the
  temporary My Foods chat as well as the food-logging chat.
- SK-07 Rejected calls and their error results are stored with the turn, append-only
  (CL-09), and replayed inside the 12-exchange window, so Claude can see what failed.
  While a correction runs, the status line reads "Checking the details…".
- SK-08 The CL-08 tool result for a reviewed proposal keeps its statuses. A `discarded`
  result also carries `"reason": "user_discarded"`, so Claude can tell a user's choice
  from a rejected call.
- SK-09 Dates in a call are resolved by the app. Claude passes a food date as
  `YYYY-MM-DD` computed from the turn's date line (CL-02), or `null` for the turn's food
  day, which is the day of the open chat (NC-06, NC-10; built 2027-01-02, live check passed
  2027-01-02; it was the current food day). Relative words ("yesterday", "last night") are resolved against the time the
  message was sent and calendar days (DC-03; spec 14). A date after today is rejected; a date
  after the chat's day and up to today is valid. See [49](49-midnight-chat.md).

## SK-A Log food

- SK-10 Contract unchanged from CL-05 and spec 13 (all item fields required, nullable
  where unknown).
- SK-11 Validator errors: negative or non-finite numbers; quantity not above 0; unknown
  `my_food_id`; a saved food with several matching variants and no evidence which one
  (`my_food_id: ambiguous; ask which of <names>`); `food_date` invalid or in the future;
  `eaten_at_local` not `HH:mm` or later than the send time.

- SK-25 Saved-food amount conversion. When the stated amount cannot be converted to the
  saved food's reference portion (for example `200 g` for a food saved per `1 cup` with no
  weight equivalent), the call is rejected with the saved portion, its unit, and any
  equivalent (`my_food_id: 200 g cannot be converted; saved per 1 cup, no weight known`).
  Claude then asks for the amount in a convertible unit, or, if the user prefers, logs the
  item as a fresh estimate without `my_food_id`. After such a case the review offers
  **Add a weight to the saved food** or **Add a volume to the saved food**, depending on
  the requested unit. If Claude asks for a different amount before a review exists,
  show the shortcut under its reply. The My Foods editor opens to the equivalent for
  that reference portion. Saving updates the same saved food for future estimates and
  returns to the open chat or review. Any existing estimate still requires review before
  being logged. Show the shortcut only while the saved food still needs that equivalent.
  *(test)*
- SK-26 Choosing between saved foods. Claude picks a saved food by its ID from the cached
  list or a `search_my_foods` result; the app does not guess from keywords in the user's
  messages. When several saved foods share a name and the conversation does not identify
  one, the call is rejected with each candidate's ID, brand, size, and serving, and
  Claude asks which one. The user's answer lets Claude send the chosen ID. A choice made
  once in a conversation holds for later mentions in it, including after the answer leaves
  the chat history sent to Claude. An explicit choice of a different brand or size takes
  precedence. A quantity the user ate is not enough to identify a package size. *(test)*

## SK-B Log drink

- SK-12 Contract change: `drinks[].volume_ml` is required and nullable. `my_bottle_fraction`
  stays optional. The other drink fields keep their current optionality. Tolerant read: if `items` or
  `drinks` arrives as a JSON-encoded string that parses to an array, the app uses the array; any other
  string is rejected with the usual field error for Claude to correct, never dropped. *(test: schema,
  stringified shape)*
- SK-13 Validator: exactly one of a positive `volume_ml` (at most the MAX_DRINK_ML limit)
  or a `my_bottle_fraction` in (0,1] for plain water (zero cannot log a drink). A fraction without a saved bottle
  size is rejected with `ask the user for the bottle capacity or the mL drunk`. A
  `food_item_index` must point to an item in the same call; an `existing_food_id` must be
  a logged entry without a linked drink. *(test)*
- SK-14 Guide: units such as "1 can" or "a glass" are converted by Claude to mL only when
  the pack size is stated or shown; otherwise Claude asks. "300 ml" is a volume.

## SK-C Save to My Foods and SK-D Update a My Food

- SK-15 Contract change to `draft_my_food`: add required, nullable top-level `kcal`,
  `protein_g`, `carbs_g`, and `fat_g` for the reference portion, and a required boolean
  `packaged`. Other nutrients stay in `values`. `name`, `portion` and `unit` stay
  required and non-null. *(test: schema)*
- SK-16 Validator: `name` not blank; `portion` above 0; `kcal`, `protein_g`, `carbs_g`
  and `fat_g` present (zero is valid, `null` is not). When `packaged` is true, `brand`
  and `size` are required. A missing value is rejected with `read it from the label or
  ask the user`; Claude never fills an unknown value with an estimate for a packaged
  food. **Amended 2026-12-20 (spec 15 LT-10):** the exception is a well-known packaged
  food that is not in My Foods or the catalog, which Claude may estimate from its own
  knowledge when confident, with `basis: "knowledge"`, `brand` and `size` still required,
  shown as **Estimated from memory** and saved as `ai_estimate`, never contributed (SC-16).
  A product Claude does not recognise still goes to web search (LT-12) or to the user.
  *(test)*
- SK-17 This matches the save rule in spec 13 (MF-Q6b): the editor's Save stays disabled
  for the same missing fields, so a draft that passed the validator can always be saved.
- SK-18 An update keeps every field the user did not ask to change. A draft that drops a
  saved value without a stated reason is rejected (`values.<key>: removed; keep the saved
  value unless the user asked to remove it`). *(test)*
- SK-27 A food saved per serving, piece, cup, or pack should also have a weight or volume
  equivalent so later amounts in g or mL convert (spec 13, MF-Q2). The validator accepts a
  draft without one, but the editor shows "Add a weight or volume so other amounts can be
  logged" until it is filled or dismissed.
- SK-19 `save_food` from the food chat no longer copies the item into the editor. It
  starts the spec 13 MF-12 save: the temporary My Foods session, seeded with the logged
  or proposed item, where Claude drafts one reference portion (MF-13). It is still
  rejected when the item lacks a required nutrient, so Claude asks for it first.
- SK-59 Validator for a draft seeded from an entry (MF-14). When the eaten amount and the
  reference portion convert to one unit, directly or through an equivalent, each
  nutrient must equal the entry's value times the ratio, within 2% or 0.5 of the
  nutrient's unit, whichever is larger. A mismatch is rejected once, with the expected
  values (`kcal: expected 120 for 1 bowl (100 ml) from 300 kcal per 250 ml`). If Claude
  sends the same values again with a reason in its reply (a label read, MF-15), the
  draft passes and the editor marks those nutrients. A nutrient on the entry that is
  missing from the draft is rejected (`values.<key>: carry the logged value, scaled`).
  If the amounts cannot be converted and there is no independent label basis
  (MF-15a), name the original eaten portion that lacks a conversion and the proposed
  reference separately. A household reference without an equivalent still needs
  its own weight or volume. Do not request the weight of an already measured 100 g
  reference.
- SK-59a Independent label branch (MF-15a): a complete, structurally valid
  label_photo draft with a known weight/volume reference, a supplied image or
  app-generated OCR evidence from a recognized label, and a reply citing the label
  can bypass log scaling only when no conversion exists. A prior unsaved estimate
  in this session can be replaced without retaining its stale portion equivalent
  or optional estimated nutrients; existing saved foods and prior label-derived
  drafts keep the normal update protection.
  In this case unknown optional nutrients from the log need not be present, and
  the draft goes straight to review, without requiring a repeated identical call.
  The review must not reapply the impossible scaling check. Preserve strict
  scaling/required-field/identity validation in other cases. *(test: 1 tbsp seed,
  20 g and 100 g label drafts, missing optional fibre, no label evidence, normal
  scaling, review validation)*

## SK-E Delete an entry

- SK-20 `delete_entry` targets one logged entry by ID from the current context or a
  `get_food_log` result. A target that matches several entries or none is rejected with
  the candidate names and dates, so Claude asks which one. The confirmation modal from
  spec 14 is unchanged.

## SK-F Open a screen

- SK-21 Add `open_screen` to `request_app_action` with a new optional `screen` field:
  `dashboard`, `food_log`, `my_foods`, `barcode_scanner`, `drinks`, `settings`, `profile`.
  `food_log` and `drinks` take the existing `date` field; without it they open today's
  food day. *(test)*
- SK-22 Opening a screen needs no confirmation; Back returns to the same chat and draft.
  The chat shows a small app line "Opened Dashboard" under the reply. `barcode_scanner`
  opens the scanner sheet of spec 20.

## SK-G Copy and SK-H Show a day's log

- SK-23 Contracts and behavior unchanged from spec 14. Their validators reject a missing
  target the same way as SK-20.
- SK-28 The tool call is the request. The app does not re-read the user's wording (for
  example with English phrase patterns) to decide whether a copy, delete, or save was
  "really" asked for; that judgment belongs to Claude and the guide, and the app checks
  only the target and the data.

## SK-K Show a saved food, and cards over numbers in text

Numbers I already have in the app (a saved food's nutrients, a day's log) are shown by
the app from its own data, not retyped by Claude, so a reply cannot misquote them.

- SK-60 Add `show_food` to `request_app_action`'s `type` enum. It names the saved food in
  the existing `query` field, by its ref (preferred) or exact name. No new field, so the
  strict-schema budget (SK-24) is unchanged. *(test: schema)*
- SK-61 Validator: `query` matches exactly one My Food by ref, name or alias. None or
  several are rejected with the candidates (as SK-20), so Claude asks with `ask_choice`.
  *(test)*
- SK-62 The card is built from the stored food only: its icon or lettered tile (DESIGN.md
  IC-04, IC-07), name, brand and product size, the reference portion, kcal and
  protein / carbs / fat / fibre, then any extra nutrients it has (none shown empty), and
  the follow-up buttons of FU-02. Like SK-H, it needs no confirmation and never writes.
  Preserve the stored values at the time the card is created in its local action
  payload; follow-up actions use the current saved food by ID and are unavailable
  when it is deleted. No food or hydration log is written by showing a card.
  *(test)*
- SK-63 Guide: when the answer is a saved food's values, use `show_food`; when it is a
  day's logged entries or totals, use `show_log` (SK-H). Then write only what matters
  about it (one or two sentences: how it compares, what to watch), never the card's
  numbers again in text or a Markdown table. Totals Claude works out across several days
  from `get_food_log` (no card covers them) stay in text, from the lookup's values only.
- SK-64 Live scenarios (SK-32): "how much protein is in my oats" with oats in My Foods
  yields `show_food` and a reply without the protein figure; with two oats foods it yields
  `ask_choice` first.

- SK-65 **Fluid classification (Approved and built 2026-12-21).** Contract change to
  `draft_my_food`: add a required, nullable boolean `counts_as_fluid` (hand-written JSON
  schema; never generated from classes). `true` for a DH-34 fluid, `false` for any other
  food including alcohol, `null` only when Claude cannot tell. `propose_food_entries`
  keeps its schema: the linked drink is the existing `drinks[]` row with `food_item_index`
  (SK-12, SK-13). *(test: schema)*
- SK-66 **Guide and validator.** The tool guide tells Claude to add the linked drink in
  the same proposal when the item is a DH-34 fluid with a known volume (DH-35), never for
  alcohol, soup or incidental moisture, never with an invented volume, and never to ask a question
  (no `ask_choice`) for a fluid with no volume; it just leaves the drink out. The app, not
  Claude, shows the "Not counted in hydration" note (DH-35a). The validator rejects a
  drink row whose `food_item_index` item is named alcohol (a small local keyword list
  beside the vocabulary, tested) with `alcohol does not count in hydration (DH-11)`, and
  keeps SK-13 for the rest. Live scenarios (SK-32): "250 ml Zero Sparkling Yuzu Orange"
  (food plus linked 250 mL drink), "a glass of buttermilk" (glass size), "a can of cola"
  with no pack size (live assertions only: proposal made, no drink row, no invented volume, no `ask_choice`; the note is a JVM and preview test, DH-35a), "two beers" (no drink row),
  "bowl of tomato soup" (no drink row), "200 ml black coffee" (hydration-only), and "this
  should count in hydration" after an earlier food (drink linked with `existing_food_id`,
  DH-13). A tool schema change needs the CL-05f live check before tagging. *(test)*

## SK-J Ask with options

Not every answer has to be typed. When Claude needs the user to pick from known answers,
it asks with tappable options, like a choice prompt in Claude's own apps.

- SK-40 New tool `ask_choice` in both chats, all fields required and non-null:
  `question` (string, at most 120 characters), `multi` (boolean), and `options` (array of
  2 to 6 objects with `label`, at most 60 characters, and `value`, a short string Claude
  can recognise later, such as a saved food or entry ID). *(test: schema)*
- SK-41 Guide: use `ask_choice` whenever the possible answers are known and few, for
  example two saved foods with the same name (SK-26), several matching entries for a
  delete (SK-20), a pack size for "1 can" (SK-14), or the day for an undated meal. Use a
  plain text question when the answer is open (a free amount, a description). `multi` is
  true only when several answers can apply at once, such as which of today's items to
  copy. `ask_choice` is the last call of the turn; Claude does not also propose or act in
  the same turn.
- SK-42 Validator: non-blank question; 2 to 6 options; labels non-blank and unique
  (case-insensitive); values non-blank and unique. A rejected call follows SK-04.
  *(test)*
- SK-43 The card renders under Claude's reply: the question, then one row per option with
  a radio button when `multi` is false or a checkbox when it is true, an **Other** row that
  focuses the composer, and a **Send** button enabled once a choice is made. With `multi`
  false, tapping a row selects it without sending, so a mis-tap is easy to undo. Rows are
  at least 48dp tall, use `ui/theme` tokens, and expose radio-group or checkbox semantics
  to TalkBack. LK-27: the open card explains an unavailable Send beside the button,
  including the single/multiple selection requirement and a pending operation; the
  same gate controls Send. Preview and regression tests cover the gate; device and
  browser acceptance pending. Terms: no change. *(test)*
- SK-44 Sending a choice adds a normal user message showing the chosen labels (for
  example "Amul Gold, 500 ml") and answers the open `ask_choice` with a `tool_result`
  `{"selected": [values]}` in the same user turn (CL-08). Typing a reply instead, or
  sending text after tapping **Other**, answers it with `{"selected": [], "answered_in_text": true}`
  and the typed message. **Other** only focuses the composer. Sending a choice leaves any
  separate text or photos in the composer. Retry keeps the original selection if its
  question is still open in Claude's context. *(test)*
- SK-45 A card is answerable once. After an answer, or once any later message is sent,
  it turns read-only and shows the chosen options checked. Reopening the chat or
  restoring a backup shows the same state. Resuming a My Foods draft restores its cards
  and answers. Copy on the reply copies the question and options as text, including when
  the question has no accompanying reply text.
- SK-46 When SK-05 stops corrections and the open question has known answers, Claude uses
  `ask_choice` for it.

## SK-L Edit an entry

Observed on the current build: asking to change something already logged ("make that 2
rotis") either logged the food a second time or needed an explicit delete before the
corrected item was added. Claude had no way to say "this replaces that entry", and the
confirmed tool result did not carry entry IDs, so the only tools it had were a new
proposal and `delete_entry`. An edit is a change to one existing entry, reviewed like
any other write.

- SK-50 Contract change to `propose_food_entries`: each `items[]` object gains a
  required, nullable string `replaces_entry_id`, like the item's other fields. `null`
  means a new entry; an ID means the item is the full corrected version of that logged
  entry. Required so Claude decides it for every item: when it was the only optional item
  field, Haiku left it out of corrections (SK-32). The top level gains a required
  boolean `replaces_open_proposal`, `false` unless the call replaces the most recent
  unsaved card; for the same reason, Haiku omitted it when it was optional. The SK-24
  test still passes. *(test: schema)*
- SK-51 Entry IDs reach Claude. The CL-08 tool result for a confirmed proposal adds
  `entry_id` to each item, and `get_food_log` already returns IDs. Earlier stored tool
  results stay as they are (CL-09); for those, Claude finds the ID with `get_food_log`.
  A confirmed result with items also carries `"edit_hint": "To correct a saved item, send
  it again with replaces_entry_id set to its entry_id."` *(Observed: with the rule only in
  the system prompt, Haiku answered "actually it was 3" with a new entry, which would log
  the food twice.)*
- SK-52 Validator for an item with `replaces_entry_id`: the ID is a logged entry
  (`confirmed`, `sync_failed` or `synced`), not `proposed` or `pending_delete`; each ID
  appears at most once per call; the item keeps every value of the entry the user did not
  ask to change, so an extra nutrient dropped without a stated reason is rejected
  (`items[0].values.<key>: removed; keep the logged value unless the user asked to
  remove it`), as SK-18 does for My Foods. An item identical to the entry is rejected
  (`items[0]: no change from the logged entry`). The date may change, which moves the
  entry to another food day (SK-09 still applies). An unknown or ambiguous target is
  rejected with the candidates, and Claude asks with `ask_choice` (SK-41). *(test)*
- SK-53 Guide: when the user corrects, updates or moves something already logged, send
  the corrected item with `replaces_entry_id`. Never log the corrected item as a new
  entry, and never pair `delete_entry` with a new proposal for a correction. Use
  `delete_entry` only when the user wants the entry gone. A call may mix new items and
  edits. When the thing being corrected is still an unsaved proposal card in this chat,
  send the corrected proposal with `replaces_open_proposal: true` instead. A changed
  amount scales the entry's nutrient values in proportion, including values the user
  stated as totals for the old amount, unless the user gives new values. When exactly one
  logged entry fits the correction (for example, a short "actually it was 3" right after
  a confirmed result that lists one item), Claude proposes the scaled edit directly and
  does not ask with `ask_choice`, neither which entry nor whether to scale; the review
  card is the confirmation. Claude asks which entry only when two or more fit.
  *(Observed: after "2 rotis, 240 kcal in total" was logged, Haiku answered "actually it
  was 3" with an `ask_choice` between scaling to 360 kcal and keeping 240 kcal in about
  1 live run in 4, SK-32.)*
- SK-54 **Edit mode on the card.** A proposal that edits entries shows that it is editing
  before anything else: a header strip with the edit (pencil) icon and **Editing 1 logged
  entry** (or **Editing 2 logged entries**; a mixed call reads **Editing 1 entry, adding
  2**), on `primaryTint` from `ui/theme`. Each edit row carries an **Edit** tag and shows
  the logged values under the new ones as muted **Was: 1 roti, 120 kcal, lunch, Tue 8 Dec**,
  with only the changed fields listed. The primary button reads **Review changes**. Every
  CF-02 editing control still works on an edit row.
- SK-55 Review and save follow CF-12: the review sheet shows before -> after for each
  edit row, and new rows as additions. **Save** updates the same entry in place (same ID
  and Health Connect client record ID, `hc_version + 1`, HC-09) and never creates a
  second record. A drink linked to the entry follows the change as the Food log edit
  does. **Discard** leaves the logged entry untouched. *(test: an approved edit leaves
  one entry and one Health Connect record with the new values)*
- SK-56 After saving, the collapsed card reads **Updated 1 entry** with the calorie change
  (**Roti: 120 -> 240 kcal**), plus **Logged N items** for any new rows. The totals strip
  and Food log refresh. The CL-08 result for an edit item carries `entry_id` and
  `"edited": true`.
- SK-57 If the target entry changes before the review is approved (edited or removed in
  the Food log, or by another proposal), **Review changes** is disabled and the card
  shows **This entry changed since Claude proposed this**. The CL-08 result is
  `discarded` with `"reason": "target_changed"`.
- SK-58 With `replaces_open_proposal: true`, the most recent unsaved proposal card in the
  conversation turns read-only with **Replaced by the proposal below**, and its CL-08
  result is `discarded` with `"reason": "superseded"`, reported as a status update when
  its `pending` result has already been sent (CL-08). With no unsaved card the flag is
  rejected (`replaces_open_proposal: no open proposal`). *(test)*
- SK-70 **The attached entry is the target (approved and built 2027-01-02, live check passed 2027-01-02).** When my message
  carries attached entries (FU-09):
  - Each counts as chosen in the SK-52 and SK-20 checks, so another entry with the same name never
    makes it ambiguous. This also holds for my next message when Claude's reply only asked a
    question, by choice card or in words.
  - A `propose_food_entries` call is rejected (SK-04) when none of its items corrects an attached
    entry and none of its drinks links to one. That covers a call that corrects only other
    entries and one that logs the food again as new. The reason names the attached entries and
    says: correct one of them with `replaces_entry_id`, or ask with `ask_choice` if the message
    clearly means something else. New items and other corrections beside an attached one are
    allowed; the review shows every row.
  - A `delete_entry` call for an entry that is not attached, or a drink not linked to one, is
    rejected the same way. Deleting an attached one shows the usual confirmation.
  - The rejections apply to the message that carries the entries and its retries only, never to a
    later message, so an answer to Claude's question can pick another entry. Attached entries in
    older messages have no effect.
  *(test: two same-named entries with the older one attached; the same after a choice answer and
  after a typed answer; only another entry; only a new item; attached plus new; linked drink;
  delete of attached and of another; a later message without a strip)*
- SK-71 Live scenarios (SK-32, and the live check CL-05f before the next tag): an old "Mysore pak"
  attached with a newer one logged, "make it 2" (expects one item with the attached ID); three
  entries attached, "the dal was half" (only the dal); three attached, "it was yesterday" (all
  three); an attached entry with "remove it" (`delete_entry` with its ID). The instruction is in
  the message's own block, so the static prompt, the tool schemas and `PROMPT_VERSION` (CL-18)
  do not change.
- SK-70..SK-71 Terms impact: none beyond FU-08..FU-13 ([14](14-chat-interaction.md)).
  Architecture impact (ARCH-01): none.

## SK-M Correct a drink and look drinks up (approved 2026-12-25, built 2026-12-29)

*(Observed in the code on 2026-12-25: `get_food_log` returns food only, so "how much water did I
have yesterday?" cannot be answered from the log; `delete_entry` finds only food; and SK-L edits
only food. A drink logged in chat could be corrected only in **View drinks**.)*

- SK-67 **`get_food_log` includes drinks.** Each day of the result gains `drinks` (ID, name,
  volume in mL, time, and the linked food's ID when there is one) and `fluids_ml`, the DH-11
  total. Only Ahaarly's own drinks are included, never those of other apps (HC-14). The
  4,000-character limit (LT-03) stays: when it is reached, food rows are kept and drinks fall
  back to `fluids_ml` alone. The **show_log** card gains one line, "Fluids 1,450 mL", when the
  day has any. A confirmed result for a drink carries its `drink_id`, as SK-51 does for food.
  *(test: two drinks and a linked one; the limit; other apps' drinks absent)*
- SK-68 **Correct or remove a drink from chat.** `request_app_action` (non-strict, CL-05e) gains
  the type `edit_drink` with the drink's ID (in `entry_id`, as for food) and any of `volume_ml`, `food_date` and
  `consumed_at_local`. The app opens the drink editor over the chat with the new values filled
  in and "Was: 250 mL, 14:00" under them; **Save** there is the review (DH-46), and closing it
  changes nothing. `delete_entry` also accepts a drink's ID and shows the same confirmation,
  naming the drink. For a drink linked to a food, only the volume can change this way; its time
  follows the food (SK-L). The volume rules are SK-13's; an unknown or ambiguous target follows
  SK-20. *(test: volume only, time only, linked drink, unknown ID, close without saving)*
- SK-69 Guide and scenarios: "actually that was 500 ml" right after a logged drink opens
  `edit_drink`, never a second drink; "remove that water" uses `delete_entry`; "how much did I
  drink yesterday?" uses `get_food_log`. All three join SK-32. The schema and prompt change
  needs a new `PROMPT_VERSION` (CL-18) and the live check (CL-05f).
- SK-67..SK-69 Terms impact: none new; drink names, volumes and times already reach Claude as
  chat history (DH-50) and only when the question needs them. Re-read the Privacy Policy's
  list of what a lookup sends at TM-05. Architecture impact (ARCH-01): none.

## Controlled reflection and reusable skill lessons (planned)

RSI-04..06, RSI-08..16 ([spec 33](33-ai-continuous-improvement.md)) extends SK-01..08 rather than replacing validators. Classify typed failures, preserve valid fields, correct within SK-05/MR-05 budgets, reconcile uncertain saves before retry, stop/ask if safe result unavailable. Test missing packaged identity/portion, repeated errors, transient/permanent failure, cancellation and duplicates. Skill-guide candidates are typed drafts with independent scenario evaluation, operator approval and normal versioned release. Contracts/confirmation remain authoritative; suspected software defects become engineering investigations, not learned bypasses.

RSI-17..20 ([spec 33](33-ai-continuous-improvement.md)): define allow-listed, typed read-only/pure skill continuations with exact resolved arguments, actual predecessor receipts, current-state guards and bounded lifetime. Reuse only uniquely eligible decisions through normal native validators; no cross-user reuse, writes, review bypass or unbounded graph execution. Regression-test equivalent outcomes, stale/ambiguous data, cancellation and safe fallback before enabling per skill.

## Strict-schema budget

- SK-24 The CL-05c limits hold for every request. The food-logging chat sends a strict
  `propose_food_entries` schema plus non-strict `request_app_action`, `ask_choice`,
  `propose_meal_plan` and lookup schemas (including `get_week_digest`); the My Foods chat sends strict `draft_my_food` and `request_label_photo`
  and non-strict `ask_choice`. Food chat OCR conversations additionally expose the
  same `request_label_photo` reason schema as non-strict with app validation, preserving
  the one strict food-chat grammar. Non-strict tools count towards the API's grammar too
  (measured 2027-01-02: the food-chat set plus `request_label_photo` is refused with
  `grammar_too_large`), so a message that carries `request_label_photo` leaves out
  `get_week_digest` (LR-07a). The CL-05f live check is the real gate: the API's compiled
  grammar limit is stricter than these counts. A unit test counts union and optional parameters across each request's
  strict tool set and fails above 16 unions or 24 optional parameters. *(test)*

## Tests

- SK-30 Each validator has unit tests named by requirement ID, using recorded tool inputs
  with invented foods (RL-11): a drink without volume, a drink with both volume and
  bottle fraction, a packaged My Food without protein, an unconvertible saved-food
  amount, two saved foods with the same name, a My Food update that drops a
  value, an ambiguous delete, an unknown screen, an edit that drops a logged value, an edit of a
  removed entry. *(test)*
- SK-31 A JVM test drives the correction loop with a fake Claude client: a rejected
  drink, then a corrected one, produces one proposal, three stored blocks (call, error
  result, corrected call), two usage rows, and no app-written chat text. A third failure
  ends the turn as SK-05 describes. *(test)*
- SK-32 A live scenario suite (`scripts/skill_scenarios`) sends scripted chats to the
  real API with a key from the developer's environment, never from the repo. Each case
  passes or fails on the tool call Claude makes after validation. Cases: "300 ml coke zero
  sugar"; "1 can coke zero" (asks for size or uses a stated 300 ml); "finished my bottle"
  with and without a saved size; "open the dashboard"; "scan a barcode"; "remove
  yesterday's chai" with one and with two chai entries; "save this to my foods" from a
  label described in text with protein missing; "save the dal to my foods" after logging 250 ml of dal (expects a
  household portion with its mL equivalent and values scaled by SK-59); "the oats are 380 kcal per 100 g";
  "200 g of <a food saved per cup>" with no weight equivalent; two saved foods with the
  same name and different sizes (expects `ask_choice` with both IDs); "2 rotis" logged,
  then "actually it was 3" (expects one item with `replaces_entry_id`, no new entry and no
  `delete_entry`); a proposal left unsaved, then "make it half" (expects
  `replaces_open_proposal: true`).
- SK-33 The scenario suite costs real API usage, so it runs on demand and before a
  release, not in CI. It prints a pass count and token usage; failures name the case and
  the validator errors. A case may expect an `ask_choice` call with given values in
  place of a proposal. Results are not committed when they contain model output beyond
  the tool call.
