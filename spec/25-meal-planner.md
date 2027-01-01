# 25 Meal planner

Status: Approved. MP-84a (six items a meal) and MP-84b (room to answer) approved and built 2027-01-01, live requests passed, phone check pending. MP-80..91 (skipping a meal, meeting the calorie and protein targets, low sugar by default, the
Updated mark, the Add button label) approved and built 2027-01-01 in the app and preview; live check (CL-05f) and device acceptance pending; the MP-80 amendment of 2027-01-01 (a skipped meal that was not emptied) built the same day. MP-70 and MP-73 amended 2026-12-31 for saving a saved food from its card (CF-20..26, built 2026-12-31, phone check pending). Preferences (MP-01..04), the digest, validator and easing-back guide
(MP-10..13, MP-21, MP-30..32), remembering a change (MP-35, MP-36) and the Meal plan tab
(MP-60..79, approved 2026-12-17 and 2026-12-18) are live in the spec; the chat-card design
is archived (see below). CI, live Claude and device acceptance are pending, with the
MP-65/66 handoff and atomicity regression among them. MP-51 telemetry is optional and
deferred. Open planning questions are in [open-questions.md](open-questions.md)
(MP-Q1 to MP-Q4).

Ahaarly already knows what I ate, my targets and my goal. The meal planner uses that to
suggest what to eat: meals that fit my allergies, diet and focus, food that is available
and in season where I live, and no repeat of what I had this week. If I went over my
targets in the last few days, the plan eases back gently. The plan lives in the Meal plan
tab (MP-60). I change it in the tab's small chat, and add a planned meal to today's log in
one tap, still through the review.

## Which requirements are live (cleanup 2026-12-18)

The Meal plan tab (MP-60..79) replaced the chat plan cards. The older requirements stay in
this file for history, marked **Archived**; they are not built, not tested and not
acceptance criteria. Where a number appears in both lists, the live one governs.

- **Live:** MP-01..04 (preferences), MP-10, MP-10a, MP-11, MP-12 (digest on the first
  message of an empty plan, MP-62), MP-13, MP-21 and MP-21a (validator), MP-30..32 (easing
  back), MP-35 and MP-36 (remembering a change), MP-45 (models and cost), MP-51 (telemetry,
  deferred), MP-60..79.
- **Live in part:** MP-20 (the tool name and the meal and item fields stand; `food_date`
  and `scope` are gone, MP-63), MP-22 (only the rule that the tool call is the last call of
  its turn, with the two-sentence answer of MP-62), MP-25 (only the rule that nothing in a
  plan is written to Health Connect), MP-50 (only the first sentence about preferences;
  the plan itself is stored as MP-62 and MP-68 describe).
- **Archived:** MP-23, MP-24, MP-24a, MP-26, MP-26a, MP-27, MP-27a (plan cards, Replaced,
  Discarded, Log this; MP-65 to MP-66 replace them), MP-38 (dashboard panel, DH-26),
  MP-40..42 (composer shortcut, chip, Settings switch; MP-67, MP-70).
- **Approved and built, live check pending:** MP-80..91 (2027-01-01). They add to MP-30, MP-36, MP-62..65 and,
  where they differ, govern.

When this spec is approved it governs where it overlaps
[15 Lookup tools and health context](15-lookup-tools-and-health-context.md) (HX-05,
HX-06), [16 Profile](16-profile-and-navigation.md) (PR-05),
[17 Dashboard](17-dashboard-and-hydration.md) and
[22 Assistant skills](22-assistant-skills.md) (skill catalog, SK-24 budget).

## Scope

In: food preferences in Profile, one fixed plan in the Meal plan tab with its own small
chat, a seven-day digest for planning, and adding a planned meal to today's log through
the review table.

Out, for now: plans for a specific date or a whole week, recipes and cooking steps, grocery lists, a pantry,
meal reminders and notifications, and allergen warnings when logging (MP-Q3, answered 2026-12-22 by [45](45-allergen-warnings.md); the planner keeps its own rules).

## Food preferences in Profile

Approved foundation: optional structured preferences use stable IDs, are included in local and Drive backup through AboutMe, and remain local except the cached Claude context and user-authorized backup. Existing GA-06 basic profile sync (including the legacy notes field, now labelled Anything else) stays compatible; do not send the new structured fields to the account API. Preserve pre-upgrade notes without truncation until edited; new edits are limited to 300 characters. Keep unknown IDs on read/edit/backup. Country uses ISO 3166 alpha-2 codes and a searchable localized list; do not infer it from locale. Planning validators and chat actions are separate later slices.

- MP-01 The About me section of **Profile** (HX-05) gains a **Food preferences** group.
  Every field is optional and set by tapping chips; nothing has to be typed.
  - **Allergies**, multi-select: peanuts, tree nuts, milk, egg, fish, shellfish, molluscs,
    wheat or gluten, soy, sesame, mustard, celery, lupin, sulphites, plus **Other** with a
    short text field.
  - **Diet**, single choice: no restriction, vegetarian, eggetarian, vegan, pescatarian,
    Jain. Add-ons, multi-select: halal, no beef, no pork, no alcohol.
  - **Focus**, multi-select: high protein, high fiber, low fat, low sugar, low sodium,
    whole foods. Focus is separate from the weight goal (lose, maintain, gain), which
    stays as it is.
  - **Country**, a single searchable list. Not taken from the phone's locale.
  - **Cuisines I eat**, multi-select from a short list (Indian North, Indian South,
    Indian West, Indian East, Chinese, Italian, Mexican, Mediterranean, Middle Eastern,
    Thai, Japanese, Western) plus **Other** with text.
  - **Foods I avoid**, a list of short free-text chips (such as "okra", "mushrooms") with
    add and remove. These are dislikes, not allergies.
  - **Anything else**, a free-text field (at most 300 characters). It replaces HX-05's
    diet notes; existing diet notes move into it on upgrade.
- MP-02 The chip lists live in one `PreferenceCatalog` in `core/`, with stable IDs, so
  labels can change without breaking stored data or backups. *(test: stored IDs round-trip
  and unknown IDs are kept, not dropped)*
- MP-03 Preferences are stored on the device with About me, included in backups (spec 09)
  and sent to Claude in the same short cached About me block (HX-05). They are never
  logged, never sent in telemetry (spec 21) and never written to Health Connect.
- MP-04 Allergies are a hard rule and only I set them, in Profile. Claude never adds or
  removes an allergy. Diet, add-ons and **Foods I avoid** are also rules for planning;
  focus and cuisines are preferences.

## Planning context

Implementation: pure Kotlin digest/validator, foreground adapter, non-strict planning tool schemas, prompt guide, terminal replay and typed action persistence are wired into Day Chat. MP-23..27 and MP-35..36 have cards and guarded actions; automated CI, live Claude and device acceptance remain pending. MP-12 nudge integration, MP-38 dashboard and MP-40..42 settings and daily suggestions implemented; acceptance and optional aggregate telemetry remain pending. MP-10a/MP-21a hard restriction screening and incomplete-source safeguards implemented, CI passed. MP-26a/MP-27a linked logging lifecycle implemented; regression CI, live and device acceptance pending. MP-30 is a guide, not a claim that estimated meals are medically safe.

Engine slice: build and test the read-only digest adapter, plan schema, deterministic validator and planning guide before exposing the terminal tool. Activate both tools together with the card, durable terminal-result/replay and plan persistence in the next slice (MP-23..25, MP-50); ordinary logging must not change until then. External nutrition follows DH-06 (enabled and granted, excludes own records); missing or unreadable values remain unknown, not zero. Redact the digest in replay like HX-03. For a rest-of-day plan, require known consumed energy to check the floor; if data is incomplete, ask or use a full-day plan instead. MP-Q1..4 retain their documented v1 defaults; never present a plan as a guarantee of allergen safety.

- MP-10 **Week digest.** `core/` builds a compact digest on the device, with no Claude
  call, from confirmed Ahaarly entries and other Health Connect nutrition (DH-06): for each
  of the last 7 completed food days and today so far, calories and protein against their
  targets, fiber when **high fiber** is a focus, and up to 8 distinct dish names; then the
  7-day averages and the net calories over or under target for the last 3 completed days.
  Days with no data say so instead of counting as zero. At most 2,000 characters.
  *(test: digest from fixture days, missing days, no targets)*
- MP-10b **My targets are part of planning.** Added 2027-01-01 (operator decision, MP-Q9). The
  digest carries today's calorie and protein targets even when nothing is logged yet, and the
  planner's fix request (MP-84) names them, whether they are Fixed or Automatic and whatever the
  Health Connect sharing switches say: a plan cannot be made to a target Claude is not told. This
  holds for the digest and the planner only. Weight, height, steps and active calories, and the
  breakdown of a target, are still never sent for planning, and the profile block of an ordinary
  chat keeps CG-18 and PT-19. The Privacy Policy and the in-app privacy text say so. Terms impact:
  none in the Terms; the Privacy Policy changes. *(test: nothing logged, today's targets in the
  digest; sharing off, the fix request names the numbers)*
- MP-11 New read-only lookup `get_week_digest()` (no parameters) returns the digest. It
  follows the lookup rules LT-02 to LT-04. Claude calls it when I ask for a plan or for
  what to eat next, so ordinary logging turns cost nothing extra.
- MP-12 A message started from the composer + menu shortcut (MP-40) carries the digest in that user turn
  already, so it needs no lookup round.
- MP-13 Claude gets the date and time from the turn's date line (CL-02) and the country
  from preferences, and uses them to judge what is in season and what is available. The
  app supplies no seasonal data.

## The plan

*Archived in part: see the map at the top. MP-20 (without `food_date` and `scope`), MP-21, MP-21a, MP-10a, MP-22 (last-call rule) and MP-25 (no Health Connect write) are live; MP-23, MP-24 and MP-24a describe plan cards that no longer exist.*

- MP-20 New skill **SK-K Plan meals**, contract `propose_meal_plan`, in the food-logging
  chat only. All fields required (SK-01):
  - `food_date`: `YYYY-MM-DD`, or `null` for the current food day (SK-09). Only today or
    tomorrow; anything else is rejected.
  - `scope`: `full_day` or `rest_of_day`.
  - `meals`: 1 to 6 objects, each with `slot` (`breakfast`, `lunch`, `snack`, `dinner`),
    `title` (at most 60 characters) and `items`: 1 to 6 objects with `name`, `portion`
    (text, such as "2 rotis" or "1 bowl, 250 g"), estimated `calories_kcal`, `protein_g`,
    `carbohydrate_g`, `fat_g` and `fiber_g`, `animal_products` (array from `meat`,
    `poultry`, `fish`, `shellfish`, `egg`, `dairy`, `honey`, possibly empty) and
    `allergens` (array of `PreferenceCatalog` allergen IDs, possibly empty).
  - `note`: one short paragraph (at most 300 characters) on why the plan looks the way it
    does, or an empty string.
- MP-21 Validator, in `core/` (SK-02):
  - `food_date` is today or tomorrow; `breakfast`, `lunch` and `dinner` appear at most once
    each, `snack` at most twice; numbers are finite and not negative.
  - No item lists an allergen I have set.
  - No item's `animal_products` breaks my diet or add-ons (vegetarian: no meat, poultry,
    fish or shellfish; eggetarian: as vegetarian, egg allowed; vegan: none; pescatarian: no
    meat or poultry; no beef and no pork are checked by name against the item, see MP-Q4).
  - No item name contains a **Foods I avoid** entry (case-insensitive).
  - With a calorie target set, the planned day (for `rest_of_day`: logged so far plus
    planned) is not below the calorie floor (MP-31).
  - MP-21a Safeguards (approved 2026-12-11): unknown allergy, diet or add-on IDs are
    retained in Profile but block planning until reviewed; unknown focus/cuisine IDs
    do not block it. Cross-check declared animal products against selected allergens,
    and check obvious name contradictions using short, conservative word lists. Halal
    rejects obvious pork and alcoholic ingredients; meat and poultry suggestions must
    explicitly identify a halal option (not a claim of certification). Ambiguous
    gelatin and explicitly non-halal items are rejected. Jain/no-beef/no-pork checks
    remain conservative name checks (MP-Q4). These checks cannot establish actual
    ingredients, preparation, certification or cross-contact; users must verify them.
    All per-item values and aggregate nutrient/day totals must remain finite.
    **Allergen words (AW-Q3, 2026-12-29):** the item's name and portion are read with the spec 45 lists
    (AW-10, AW-10a) for each allergy in the profile, the same words and exceptions as the warnings, so
    paneer, ghee, atta and Hindi names count and coconut milk or water chestnut do not. With a gluten
    allergy a roti, naan or bread that names no other grain is rejected too: the plan names one, such as
    "Jowar roti", and a portion that counts the same bread ("2 rotis") then adds no wheat reminder of its own. Other allergy is read as AW-11's separate words. The saved plan is not checked again.
    *(test: words only spec 45 has, its exceptions, plain and jowar roti, two other allergies)*
    Terms impact: none; section 5 already says the checks can miss things. Architecture: none.
  - MP-10a If the other-app nutrition source is enabled but permission/read fails,
    show reported local amounts as partial; do not use them as complete consumed
    energy, protein, weekly averages or three-day balance. An explicitly disabled
    source is out of scope and does not invalidate complete local records. Missing
    days remain unknown. MP-30 is guidance only; never infer a surplus from partial
    data. The calorie floor (MP-31/32) is unchanged and still applies without a target.
  A rejected call follows SK-03 to SK-05. *(test: one case per rule, including partial
  source data and conflicting ingredient declarations)*
- MP-22 Guide: `propose_meal_plan` is the last call of its turn, like `ask_choice`.
  Claude explains the plan in at most three sentences of text and leaves the numbers to the
  card. To change a plan, Claude sends a new complete `propose_meal_plan`; there is no
  partial edit.
- MP-23 **Plan card.** Under Claude's reply: the date and **Full day** or **Rest of today**,
  then one section per meal (slot, title, items with portions), each with its calories and
  protein; then the day total against my calorie and protein targets (for **Rest of
  today**, logged so far plus planned), using spec 17's neutral wording; then the note;
  then a footer **Estimates, not medical advice.** The app computes every total from the
  items. Colours and type come from `ui/theme` tokens.
- MP-24 A newer plan for the same `food_date` replaces the older one: the older card turns
  read-only and shows **Replaced**. The latest plan per date is the active plan.
- MP-24a The active plan card offers **Discard plan**, including tomorrow's plan.
  Persist the discarded state on its typed action, invalidate awaiting linked Log this
  requests, remove new Log this actions and remove the plan from Today's plan on the
  dashboard. Keep the historical card with **Discarded** and explanatory text.
  Discarding never reactivates an older replaced plan. Existing confirmed food and
  separately open reviews are unchanged. No nutrition writes occur.
  Ask in chat to revise a plan (MP-24); a typed discard request must explain the
  explicit control rather than claim the plan was already discarded.
  Report the actual discarded state in tool results and relevant next-turn app context.
  *(test: discard today/tomorrow, reopen/restore, pending request becomes obsolete,
  no older plan reactivates, confirmed and separately open entries remain unchanged.)*
- MP-25 Nothing in a plan is logged or written to Health Connect (HX-06 still holds). Plans
  are stored with the turn, append-only (CL-09), and replayed inside the 12-exchange
  window. A plan counts toward the SK-24 schema budget; it is added only if the budget
  test still passes.

## Logging a planned meal (Archived: replaced by MP-65 and MP-66)

*Archived 2026-12-18. The Log this button, its request lifecycle and its tests no longer apply; the Meal plan tab's Add to today's log (MP-65) and Logged state (MP-66) replace them.*

Approved chat implementation: only today's active plan exposes Log this. Sending it preserves unrelated composer drafts, bypasses local quick-read, and rechecks the active plan and pending/logged state before inserting the turn. Retrying the same user turn retains the link. Reject a linked proposal targeting a different date, meal slot or existing entry; nothing is logged until the ordinary review is confirmed. Deleting all linked confirmed entries clears Logged. A replaced plan retains history but cannot initiate logging. Avoided-food confirmation adds only that food; it never changes allergy or other profile fields.

- MP-26 On the active plan for today, each meal has **Log this**. Tapping it sends a normal
  user message ("Had lunch as planned: dal, 2 rotis, salad") with a reference to that plan
  meal. Claude answers with an SK-A proposal for the full nutrient set, and I edit and
  confirm it in the review table as usual (CF-11). If I ate something different, I type it
  instead.
- MP-26a **Linked logging lifecycle** (approved 2026-12-11). Before a retry and
  again in the commit transaction, require today's active plan, its original chat
  and meal, a still-pending request, and no other pending or confirmed linked
  meal. If stale, mark that request obsolete and show a non-retryable explanation;
  the user can discard it or log explicitly through ordinary chat. Never call
  Claude for an already obsolete request. Replacing a plan invalidates its
  unanswered Log this requests but does not silently discard open food reviews.
  A correction replacing an open linked proposal inherits its exact plan/meal
  reference, even if the plan is historical; it must propose new food entries for
  that date/slot and may include same-day drinks only (linked drinks must refer
  to newly proposed food). Reject drink-only, edit-existing, wrong-day/slot or
  unrelated replacement calls for linked requests. A plain clarification reply
  ends the request without logging; the user can start another explicit Log this.
- MP-27a Pending is derived only from a still-awaiting linked request or a
  proposed food row on an unresolved assistant message. Superseded/resolved
  rows remain in history but never keep a meal pending. A surviving confirmed
  linked food row counts as Logged only while its saved food date and meal slot
  match the plan meal; moving/deleting all such rows clears the mark. Explicit
  review of an already open proposal remains possible after plan replacement.
  Keep typed actions in existing backups; filter orphan links and resolved
  proposals on read, including after restore, with no schema migration.
  *(tests: retry/replacement, drink-only, resolved/deleted/moved food,
  backup-compatible projections and stale duplicate requests)*
- MP-27 A plan meal counts as **Logged** once entries from a proposal answering its
  **Log this** message are confirmed. Deleting those entries clears it.
  *(test: logged state follows confirm and delete)*

## Meal plan tab: a fixed plan with its own small chat (MP-60..69, approved 2026-12-17; implemented, MP-65/66 handoff and atomicity regression CI pending)

Requested by the owner to keep planning out of the food chat. This section supersedes the
chat activation described in MP-20 to MP-27a, MP-12 and MP-40 where they differ; the
validator rules (MP-21, MP-21a), the preference rules (MP-04), the easing-back guide
(MP-30..32) and the digest (MP-10, MP-11) are unchanged.

- MP-60 **One fixed plan.** The Meal plan tab (NV-07) holds exactly one plan. The top of
  the screen is fixed: slot tabs (MP-61) and the table for the selected slot (title, items
  with portions, calories, protein, and a day total against my targets in spec 17's neutral
  wording, plus **Estimates, not medical advice.**). Below it is a small chat (MP-62). The
  plan has no date and no Replaced or Discarded history; it is one table that Claude
  edits. **Clear plan** empties it after a confirmation.
- MP-61 **Slot tabs follow my meals.** The tabs are the meals I chose in Profile > Food
  preferences, a new **Meals I plan** chip group (breakfast, lunch, snack, dinner; at least
  one; default all four; stable IDs in `PreferenceCatalog`, kept in backups). An empty slot
  shows **Nothing planned**. Removing a meal from Profile hides its tab but keeps its saved
  items until I clear them.
- MP-62 **Planner chat.** A short chat under the table, kept apart from food chats: it is
  one conversation of kind `meal_plan`, never listed in chat history or search, not
  backed up as a food day, and replayed inside the usual window (CL-09, append-only).
  Claude answers in at most two sentences and calls `propose_meal_plan`; the numbers appear
  only in the table, never as a card in the chat. The first message of an empty plan
  starts from the digest (MP-12), and the composer shows prompt chips such as **Plan my
  day** and **Swap dinner for something lighter**.
- MP-63 **Edits touch only what changed.** `propose_meal_plan` loses `food_date` and
  `scope`; `meals` lists only the slots that change (1 to 4 objects, a slot appears once),
  each replacing that slot in the stored plan, and an empty `items` array clears it. The
  app merges them, runs MP-21 and MP-21a on the merged plan, and then updates the table
  in place. A rejected call follows SK-03 to SK-05 and leaves the table as it was. The
  calorie floor (MP-31) is checked only when every chosen slot has items.
- MP-64 **Stable while it updates.** *(See MP-88 for the mark's space.)* The table keeps its size and the selected tab; a slot
  that Claude changed shows a short **Updated** mark, with no card growing into the chat
  and no layout shift (HA-70c, LK-20). While Claude works, the table shows its previous
  values and a progress state on the chat send control.
- MP-65 **Add to today's log, no AI.** *(Label: MP-89.)* Each slot with items has **Add to today's log**. It
  needs no Claude call: the app appends one message to today's default food chat,
  "Had lunch as planned: dal, 2 rotis, salad", with a proposal built from the plan's items
  (name, portion, calories, protein, carbohydrate, fat, fiber) for that slot, and opens
  it for the review table (CF-11); nothing is written until I confirm. Nutrients the plan
  does not carry stay unknown, not zero, and the review labels the rows **From your meal
  plan**. The plan's slot maps to the same food-log meal slot. Credits are not used.
  Create the local turn, proposed rows and slot link atomically, checking the current slot
  state inside the transaction. Only a committed proposal opens its exact review; concurrent
  taps must not add a second pending or logged meal. A failed operation keeps the plan intact.
- MP-66 **Logged state.** A slot shows **Review pending** while its proposal is open and
  **Logged** once entries from it are confirmed; deleting them clears it (MP-27, MP-27a
  projection from the linked rows, no stored flag). While pending or logged, **Add to
  today's log** is disabled with that state as its label, so a slot is not added twice by
  accident. A slot whose items I changed after logging can be added again after I
  clear its Logged state by deleting the entries.
- MP-67 **Other entry points.** The composer + menu no longer has a planning shortcut
  (MP-70), the plan suggestion chip (MP-41) is gone and the Dashboard's Today's plan panel is
  gone (2026-12-18, DH-26). The Meal plan tab is the way in. The food chat
  no longer exposes `propose_meal_plan`; typed planning requests in it answer with one
  line pointing to the Meal plan tab.
- MP-68 **Existing plan cards.** Plan cards already in food chats stay visible and
  read-only (their old actions are removed). Nothing is migrated: the new plan starts
  empty, and **Plan my day** builds it. Old typed actions stay in backups and are ignored
  on read. Backup files gain the fixed plan and the planner chat (spec 09, additive): a
  backup without a plan, such as an older file, leaves the current plan as it is, and
  restoring one that has a plan replaces it. Incremental Drive sync does not carry the
  plan yet (open question MP-Q5).
- MP-69 **Terms impact.** None new: the same AI-estimated plan content, shown in a new
  place; the planner chat is another Claude request path using credits (spec 24), so the
  Terms' AI-output and credits clauses already cover it. Review at the next tag as usual.
  Architecture impact: a `meal_plan` conversation kind and a plan store; update the
  data-model diagram (ARCH-01) with the implementation.

- MP-70 **Select food replaces the planning shortcut in the + menu (approved 2026-12-17,
  amended 2026-12-18).** The day chat's + menu holds **Take photo**, **Choose photos**,
  **Scan barcode**, **Select food** (`bookmark`, IC-04) and **Add water** (`water_drop`,
  DH-44). **Enter manually** was removed on 2026-12-22 (built; device acceptance pending).
  **Plan today's meals** and **Plan the rest of today** are removed from it, because
  planning lives in the Meal plan tab (MP-60, MP-67), and no planning chip sits above the
  composer.
  **Select food** opens the saved-food picker from My Foods (search there is local), then
  adds it to the chat at once (CF-20, amended 2026-12-31; the amount dialog between them goes,
  and its LK-27 checks move to the card and row editor, CF-23). It is a turn, as if I had typed it, instead of opening the review table on its own (MP-73). **Add water** is
  DH-44..47; its sheet is the review, so it has no proposal card. Neither makes a Claude
  request, spends credits or sends a digest. A chosen food is not written to Health Connect
  until I press **Save** on its proposal card (CF-20). An empty My Foods shows the
  picker's normal empty state (spec 13). Opening the menu costs nothing, and the camera,
  photos and barcode actions keep their capacity and focus behaviour and 48dp targets.
  *(tests: the menu lists the five actions, no planning action and no Enter manually;
  Select food makes no Claude request and records no usage row; the proposal card still
  gates its write)*
- MP-73 **A chosen food is a chat turn (approved 2026-12-18).** Logging from the + menu
  reads in the chat like any other meal: my message, then Ahaarly's reply with a proposal
  card, saved in the chat's history and its backups like a barcode turn (BC-09). My message
  is the amount, unit and name, for example "1 bowl Homemade dal"; for Select food it is the
  name only, "Homemade dal", because the amount can change on the card (amended 2026-12-31;
  messages already stored keep their text). The reply is local text
  with no AI, and it is always one quiet line with the done glyph, drawn exactly like
  "Checked your saved foods" (30 LK-10: `labelMedium`, `muted`, IC-05 done glyph, no sentence
  under it): "From My Foods" for Select food, "Entered by you" for a food typed into the editor (old
  + menu turns, CF-10), "From
  your meal plan" for Add to today's log (MP-65) and "Read from label" for a label turn
  (28), so every local way of logging reads the same as a food Claude found. The old
  sentences ending "Review before saving." are gone; the review is still the proposal card
  below the line, which only Confirm turns into a write (CF-11). A chat saved earlier with
  an old sentence shows the new line (display only, no migration of stored text). The proposal card is the same card a Claude
  reply gets (CF-01..CF-04, CF-11), except that a Select food card is saved from the card
  itself (CF-20..CF-26): I can edit, remove or confirm rows, and only Confirm
  writes to Health Connect with `source = my_food` or `manual`. The turn is a local turn,
  so it is never sent to Claude as a request, never counted in usage and never reported
  (LG-05); later typed messages in the chat still carry it as history like the barcode
  turn does. The composer draft and its photos are left as they were. A failed save
  leaves the chat unchanged and shows the error under the composer.
  *(test: MP-73 a Select food turn stores the user text, the local reply and one proposal
  row with `my_food`, and makes no Claude request; the reply is drawn as the finished-step
  line "From My Foods" with the done glyph and an old stored "From My Foods. Review before
  saving." draws the same line; the four local replies are the four lines above)*
- MP-71 **The planner chat looks like the food chat.** The Meal plan tab's chat (MP-62)
  uses the same message bubbles, spacing, rounded composer, send button, progress row and
  inline error with Retry as the day chat (DC-07, DC-08, spec 30), so the two read as one
  product. It has no + button: the planner takes text and dictation only, so no camera, photo or
  barcode actions. Like the food chat's composer, an empty field shows the **Dictate** mic as
  its round button and a field with text shows a small mic beside **Send**, with the same
  listening state and errors (spec 14). The prompt chips (MP-62) sit above the composer in
  the shared chip style (UC-16). The plan table keeps its fixed place above the
  chat (MP-60, MP-64). Visual only: what is sent, the two-sentence answer rule (MP-62) and
  credits are unchanged. *(tests: the planner composer shows the field, Dictate and Send and no
  attach action; the ui-preview matches the app, LK-25)*
- MP-72 **Terms and architecture impact.** None new: Select food uses
  foods already saved on the device, with no AI request, and MP-71 is a
  visual change. Terms impact of MP-73: none; the Terms already cover food I log myself. No service, store, dependency,
  data flow or trust boundary changes, so no diagram change (ARCH-01).

- MP-74 **The plan reads at a glance (approved 2026-12-18).** Requested by the owner: the
  Meal plan tab should look better, work more directly and show its numbers more clearly.
  It changes only how the fixed plan (MP-60) is shown and offered; what is stored, sent and
  validated is unchanged. From the top:
  1. **Day summary.** No heading. **Plan options** (`more`) is an icon in the page header,
     at the right of "Meal plan", while the plan has items; it holds **Undo last change**
     (MP-77) and **Clear plan** (with the MP-60 confirmation). The screen opens on two
     meters: **Calories** ("1,925 of 2,000 kcal") and **Protein** ("78 of 90 g"), each a
     thin bar in the accent colour that fills to the target and stays full past it, in spec
     17's neutral wording, never red. Without a target the meter shows the value alone and no
     bar. A muted line follows: "Carbs 300 g · Fat 61 g · Estimates, not medical advice."
     With nothing planned the meters give way to the same disclaimer alone (UC-34). *(Amended 2026-12-18: the "Your plan" heading, and the Clear plan button
     under the chat before it, are gone; the options icon moved to the header.)*
  2. **Slot tabs.** Equal-width tabs, one per chosen meal (MP-61), each with the meal name
     and a second line: its planned calories ("495 kcal"), nothing while the slot is empty (UC-34), or, when its entries are
     logged or pending (MP-66), a check icon with "Logged" or "Pending". The selected tab
     has the selected-chip border. TalkBack reads "Lunch, 495 kcal, logged". Targets stay
     48dp, and with large text the second line wraps instead of being cut.
  3. **Meal table.** The fixed-height table (MP-64) lists each item on two lines: the name,
     then its portion in muted text, with its calories on the right in tabular figures.
     Its last line gives the meal's protein, carbs and fat; its calories are on the tab (UC-34). The **Updated** mark
     and **Add to today's log** with its states (MP-65, MP-66) are unchanged.
  4. **Prompt chips follow the selected meal.** With no plan: **Plan my day**. With the
     selected meal empty: **Plan my day** and **Plan lunch** (the meal's name). With it
     planned: **Swap lunch for something lighter** and **More protein at lunch**. A chip
     sends its words like a typed message (MP-62).
  5. **Chat intro.** An empty planner chat says "Ask for a whole day or one meal. Only the
     table above changes."
  The preview mirrors all of it (LK-25). *(test: summary meters and macro line, tab second
  lines and states, chips per selected meal, Clear plan only in Plan options)* Terms impact:
  none; display only, the same AI-estimated content. Architecture impact: none.

- MP-75 **The plan remembers the day it was made (approved 2026-12-18; amended the same
  day).** The plan records the food day (DC-03) on which Claude last changed it, its **planned
  on** date, with no line or label for it on the screen. When the plan is from an earlier day,
  or has no date, the prompt chips (MP-74.4) lead with **Plan my day** so a fresh plan is the
  first offer. Nothing is hidden or blocked: **Add to today's log** still adds to today.
  Manual edits (MP-76) do not change the date; Undo (MP-77) restores the date the plan had.
  *(test: the date is stamped by a Claude change; the chip order for a plan from today and
  from an earlier day; no date line on the screen)*
- MP-76 **Edit an item by hand.** Tapping an item row opens **Edit item**: the portion text
  (at most 60 characters), **Amount** chips (0.5×, 0.75×, 1×, 1.5×, 2× of the item as it
  stands; "×" is the multiplication sign, never the letter x, on chips and in portion text) with the resulting calories and protein shown, **Remove item** and **Save**. The
  amount scales calories, protein, carbohydrate, fat and fiber together; allergens and
  animal products are unchanged. If I leave the portion text alone and pick an amount other
  than 1×, the portion reads "2 × 1 bowl, 250 g" (a half reads "0.5 × 1 bowl, 250 g"), replacing any earlier amount prefix, so
  the text never contradicts the numbers. Removing the last item clears the slot. It needs
  no Claude call and spends no credits. The food is what I chose, so MP-21 and the calorie
  floor (MP-31) are not re-run; Claude still applies them to its own changes and sees the
  edited plan in the next planner message. The table keeps its size (MP-64). Editing is off
  while the planner is working or a meal is being added. Every edit is undoable (MP-77).
  *(test: scaling, prefix replacement, removing an item, removing the last item, no Claude
  request)*
- MP-77 **Undo the last change.** Before every change to the plan, Claude's or mine, the app
  keeps the previous slots and planned-on date as one level of undo, on the device with the
  plan. **Plan options** gains **Undo last change** above **Clear plan** while one is kept.
  Undoing restores them, drops the Updated marks, and spends the level; the planner chat is
  not edited. **Clear plan** (with its confirmation) also drops the level. The saved copy is
  part of the plan in backups, additive like the plan itself (MP-68). *(test: undo after a
  Claude change and after a manual edit, one level only, Clear drops it)*
- MP-78 *(Withdrawn 2026-12-18.)* An **Add all meals** button was specified and built, then
  removed on the owner's review: meals are added one at a time with **Add to today's log**
  (MP-65), which also gives the Meal plan screen more room for the chat.
- MP-79 **Terms and architecture impact.** None: the same AI-estimated content, shown with a
  date and edited by me on the device; no new service, store, dependency, data flow or trust
  boundary, so no diagram change (ARCH-01). The preview mirrors MP-75 to MP-77 (LK-25).

*(tests: slot tabs follow Profile; merge replaces only the listed slots; a rejected call
leaves the table; empty `items` clears a slot; Add to today's log makes a review with
no AI call and no Health Connect write until confirm; Logged/Review pending follow the
linked rows; planner chat absent from history and search; old plan cards read-only.)*

## Skipping a meal, meeting the targets and tidier meals (MP-80..91, approved and built 2027-01-01)

The user outcome: "The plan fits how I eat, adds up to my calorie and protein targets, does not
push sweets at me, and it is clear what each button adds." The operator agreed the five items;
every **Default** is his to overrule. Clear plan (MP-60) is unchanged.

### A meal I do not eat

- MP-80 **Saying it in the planner chat.** When I say I do not have, or will not have, a meal I
  plan ("no breakfast today", "I don't eat breakfast"), Claude empties that slot and resizes
  the other meals to make up the day (MP-82) in the same change. `propose_meal_plan` gains a
  required `skipped_meals` list (slot names; empty otherwise) that names the meals I said that
  about. Claude never suggests skipping a meal or fasting (MP-30); it only follows what I say.
  When I write about not eating in order to lose weight, fasting for a day or more, or in the
  other ways the health rule covers (spec 06, Eating distress), that rule applies instead,
  `skipped_meals` is empty and no button shows. A skipped slot is remembered for the current
  food day only: it does not count as missing for MP-31 or MP-83, and it counts again the next
  food day, or as soon as it has items. **Clear plan** forgets it; **Undo last change** restores
  what was remembered before.
  **The app makes the list and the table agree**
  (**Default**, amended 2027-01-01): a meal in `skipped_meals` that the change does not list, or
  lists with no items, is emptied by the app, marked **Updated** if it had items, and gets the
  MP-81 buttons. A meal in `skipped_meals` that the same change gives items to is not skipped:
  the items are kept and it gets no buttons. A meal I do not plan is ignored. *(test)*
- MP-81 **Two buttons.** Under Claude's reply the app shows, for each meal named, **Just today**
  and **Stop planning breakfast** (the meal's name). Nothing in Profile changes without a tap.
  - **Just today** removes the buttons. Nothing else changes.
  - **Stop planning breakfast** removes breakfast from **Meals I plan** (Profile > Food
    preferences, MP-61), so its tab goes. A notice reads "Breakfast removed from Meals I plan"
    with **Undo**, which puts the meal back in Profile. No request is made and no credits used.
    **Undo does not bring the two buttons back** (**Default**): the meal stays skipped for
    today, as after Just today, and if I say it again the buttons are offered again.
  - If it is the only meal I plan, only **Just today** shows (MP-61 needs one).
  - Not tapping is the same as Just today. The buttons stay for that food day, through leaving
    the tab and restarting the app, and are not shown on a later day or after a restore. After
    Just today, the pair is not offered again for that meal that day.
  Each button is a 48dp target, TalkBack reads its full label, and both wrap at 200% font.
  **Default:** the planner chat only. The food chat does not plan (MP-67) and gains no button
  (MP-Q7). *(test: no Profile change until the tap; one meal left; Undo)*

### Meeting the calorie and protein targets

- MP-82 **The two targets.** `day kcal` and `day protein` are the sums shown on the meters,
  rounded to whole numbers (halves up), and T and P are today's calorie and protein targets
  (Fixed, or the automatic ones, CG-19, PT-20, including the activity credit).
  - Calories pass when `day kcal` is from `T - 100` to `T + 100`, both included.
  - Protein passes when `day protein` is at least P and at most 1.15 x P (compared as
    `20 x day protein <= 23 x P`).
  - The floor of MP-31 still wins: the lower edge is never under it, and when T is under the
    floor the band is from the floor to the floor + 100.
  - **Easing back** (MP-30, when the digest's last 3 completed days are net over by more than
    500 kcal): the lower edge is `T - 300` (never under the floor), so an eased plan is not
    sent back up. The protein rule is unchanged.
  - With no calorie target there is no calorie rule; with no protein target no protein rule.
    **Default:** 100 kcal and 15%.

  | Targets | Passes | Is sent back |
  |---|---|---|
  | T 2,000, P 90 | 1,900 and 2,100 kcal; 90 and 103 g | 1,899 and 2,101 kcal; 89 and 104 g |
  | T 1,250, female | 1,200 to 1,350 kcal | 1,199 kcal |
  | Fixed T 1,000, female | 1,200 to 1,300 kcal | 1,100 kcal |
  | T 2,000, easing back | 1,700 to 2,100 kcal | 1,699 kcal |

- MP-83 **When the app checks.** After a Claude change, on the merged plan, when all of:
  I plan at least 2 meals (**Default**: one meal cannot be asked to carry the whole day), and
  every planned meal that is neither skipped today (MP-80) nor already logged today has items.
  - **Food already logged today counts.** `day kcal` and `day protein` are then what I have
    logged today plus the planned items of the meals not yet logged. A meal is logged when
    today has a confirmed entry in that meal's slot. Entries in any slot add to the total. The
    upper calorie edge is then the larger of `T + 100` and `logged + 300 x the number of
    breakfast, lunch and dinner still to come`, so a heavy morning never squeezes the next
    meal to nothing (MP-30; **Default** 300). If every planned meal is logged, there is no
    check.
  - When today's logged calories or protein are not completely known (MP-10a, or an entry with
    no protein value), that target is not checked.
  - The meters keep showing the planned items only, as today.
  - `propose_meal_plan` gains a required `asked_off_target` true or false: true only when my
    message asked for a day above or below my targets ("I want a light day"). Then this change
    is not checked against them. Every other rule (MP-21, MP-31) still applies.
  *(test: incomplete plan, one meal, skipped meal, logged breakfast and lunch leaving 400 to
  600 kcal for dinner and snack at T 2,000 with 1,500 logged)*
- MP-84 **One fix, then stop.** A plan that breaks a target (MP-82) or a hard rule (MP-21,
  MP-31) is sent back to Claude **once** for that message, with the reason. There is never a
  second automatic send. This replaces MP-63's SK-05 count for the planner. The table keeps
  its old values and the progress state until the final answer (MP-64), and the whole message
  is one change for **Undo**.
  - The fixed plan passes the hard rules: it is applied. If both the first and the fixed plan
    pass them, the app keeps the one that meets more targets, then the one whose calories are
    nearer the band, then the fixed one.
  - The second request fails (offline, no credits, no plan in the reply): the first plan is
    applied if it passed the hard rules; otherwise the table is unchanged and the error with
    **Retry** shows as today.
  - Neither plan passes the hard rules: the table is unchanged, as today.
  - A plan that is still short or over is applied as it is. The meters show the real totals;
    the app never rounds them to the target or calls the plan complete. Claude's reply to the
    fix says in one sentence why it could not reach them (for example the diet or allergies).
    The app adds no sentence of its own.
  - **Cost.** A message that needs the fix makes two requests: it can use up to about twice
    the credits and take up to about twice as long. Both are recorded in Usage.
  Hard rules are never relaxed to reach a target. *(test: a test double under target, then a
  good plan; under twice, shown as it is with two requests only; the second request failing)*
- MP-84a **Six items a meal.** Added 2027-01-01 (a plan was rejected on the phone with "provide
  1 to 6 items"). The planner's instructions tell Claude that a meal has at most 6 items and to
  combine small accompaniments. An answer with a longer meal breaks a hard rule: the one fix
  (MP-84) names each such meal and its item count, and asks for that meal again with 6 items or
  fewer, combining or dropping items. If it is still too long the table is unchanged and the
  message reads "Too many items for lunch in that plan. Try asking for a simpler meal." (with the
  meals concerned), never the profile wording, with **Retry**. Terms impact: none; same request,
  same provider. Architecture impact: none. *(test: a 7 item meal then a 6 item fix is applied;
  two 7 item answers name the meal in the fix request and the message)*
- MP-84b **Room to answer.** Added 2027-01-01: the planner request and its fix have CL-04's
  `max_tokens` 16000. At 4096, full-day plans at high targets were cut off in live runs.
  *(live check)*
- MP-85 **How a gap is filled.** Claude first adds to the **snack**; if I do not plan snacks,
  or the snack cannot take it, it enlarges one other meal. It keeps the items already there
  and adds items or enlarges portions, in believable household portions. The fix may change
  only the meals Claude changed for that message, plus the snack, so "Swap dinner" never
  rewrites lunch. A meal that is **Logged** or **Review pending** today is never changed by a
  fix. An over-target plan is trimmed the same way, snack first. *(test: snack planned; snack
  not planned; logged lunch untouched)*
- MP-86 **Hand edits never change other food.** Editing or removing an item (MP-76), Undo and
  Stop planning send nothing and change nothing else. When the plan is then complete (MP-83)
  and under the calorie band or under P, the first prompt chip is **Fill the gap**. It is not
  shown for an over-target plan, without targets, or while the planner is working. Tapping it
  sends "Fill the gap" as my message (credits, MP-62); the fix may change the snack, or one
  meal when there is no snack to take it. *(test: remove an item, chip shows, no request until
  tapped)*

### Sweets, the Updated mark and the button

- MP-87 **Low sugar by default.** The planner's instructions say: plan no sweets, desserts or
  sugary drinks (soft drinks, packaged juice, drinks with added sugar) unless I ask for one in
  the planner chat. Whole fruit and plain milk or curd are fine. A gap is not filled with
  sweets. The **low sugar** focus (MP-01) is stricter and stays. Items I already have or asked
  for are not removed. This is guidance to Claude: the app does not check it and never labels
  a plan low in sugar. Why: WHO advises keeping free sugars under 10% of energy
  ([WHO, Healthy diet](https://www.who.int/news-room/fact-sheets/detail/healthy-diet)); no
  number is enforced here.
- MP-88 **The Updated mark has its own space.** On the meal table (MP-64) the meal title and
  **Updated** never overlap or touch: the mark sits at the right with at least 8dp before it,
  and a long title (up to 60 characters) wraps in the width that is left. This holds at 200%
  font and on a narrow screen; neither text is cut off. *(test)*
- MP-89 **The button names the meal.** MP-65's button reads **Add breakfast to today's log**,
  **Add lunch to today's log**, **Add snack to today's log** or **Add dinner to today's log**,
  following the selected tab, on screen and to TalkBack, wrapping rather than cutting.
  **Logged**, **Review pending in chat** and "Adding to chat…" are unchanged. *(test: each of
  the four tabs)*

### Delivery

- MP-90 **Live check and preview.** The planner instructions and the `propose_meal_plan`
  schema (hand written) change, and a second request with a tool result is new for the
  planner, so the live check (CL-05f) runs before the release, including a planner request
  with the new schema and one fix round; the prompt version moves. The browser UI preview
  mirrors MP-80..89 with invented fixtures: the two buttons, a fixed plan, a plan still short,
  the Fill the gap chip, a long title with Updated, and the four button labels. *(test)*
- MP-91 **Terms, privacy, architecture.** Terms: no change; the plan is still an AI estimate,
  covered by sections 5, 6 and 18, and no text calls it healthy, complete or on target.
  Privacy Policy: says that meal planning sends the targets (MP-10b, which replaces the earlier
  rule that the fix request holds a number back when sharing is off). **Architecture
  impact (ARCH-01): none**; no new service, store, dependency or trust boundary.

## Easing back after a heavy few days

- MP-30 Guide: when the digest shows the last 3 completed days net over the calorie target
  by more than 500 kcal, Claude may plan lighter, by at most 300 kcal a day below target,
  spread over up to 3 days. It says so once, plainly and without judgement (no words such
  as "junk", "cheat" or "bad"), and never suggests skipping meals or fasting. Under-eating
  is never "made up" by planning above target.
- MP-31 Calorie floor *(amended and built 2026-12-29)*: a planned day is never below the
  higher of the floor for my sex ([41](41-calorie-goal.md) CG-05: 1,200 kcal female, 1,500
  kcal male; 1,200 when sex is not set) and my calorie target minus 500 kcal (MP-Q1). The
  floor wins over a lower target. Enforced by the validator (MP-21). Terms impact: none; the
  estimates and not-medical-advice clauses cover it. *(test: female, male and unset sex; a
  target below the floor)*
- MP-32 With no calorie target set, Claude does not plan lighter and the floor is the MP-31
  floor for my sex.
  With the automatic calorie goal ([41](41-calorie-goal.md) CG-19), "my calorie target" in
  MP-21 and MP-30..32 is today's automatic goal, and a plan for a later day uses today's goal.

## Remembering a change

- MP-35 When I reject a suggestion for a lasting reason ("I don't eat okra"), Claude may
  ask to remember it with a new `request_app_action` action `add_avoided_food` (`name`, at
  most 40 characters). The action card shows **Add "okra" to foods you avoid?** with
  **Add** and **Not now**; it is saved only on **Add**. Passing reasons ("mango is out of
  season", "not today") are not saved.
  LK-20/24/26: scope pending Add or Not now to the exact offer, block duplicate actions,
  and report Added or Not added only from persisted terminal state. Known rejection
  keeps the offer; an interrupted claim requires Profile inspection, never automatic
  replay. Other profile fields and allergies are unchanged. *(test)*
- MP-36 Claude cannot change allergies, diet, focus or country from chat (MP-04). If I ask,
  Claude offers to open Profile (SK-F `open_screen`). **Meals I plan** changes from the
  planner chat only through my tap on **Stop planning** (MP-81).

## Today's plan on the dashboard (Archived: removed by DH-26)

- MP-38 *(Superseded 2026-12-18 by DH-26: the plan shows only in the Meal plan tab.)* The dashboard (spec 17) shows a **Today's plan** panel when today has an active
  plan: each meal with its title, calories and a **Logged** mark (MP-27), the planned total
  against the calorie target, and **Open in chat**, which opens today's chat at the plan
  card. The panel is read-only. With no plan for today it is hidden.

## Composer planning shortcut (Archived: removed by MP-67 and MP-70)

*Archived 2026-12-18. Nothing below is built or tested.*

Approved 2026-12-15: move the contextual planning action into the existing composer + menu; no persistent suggestion strip or separate dismissal button. Keep the daily eligibility, settings preference, existing draft and preloaded digest path.

- MP-40 *(Superseded 2026-12-17 by MP-70: the + menu no longer offers a planning shortcut.)* Today's default daily chat offers **Plan today's meals** before the first confirmed food log and **Plan the rest of today** after it (including available other-app nutrition), within the existing + menu, once settings and the plan projection are loaded. It is absent when an active plan exists or a planning request has already started that food day; respect existing daily dismissal state for compatibility. Opening the menu costs no Claude call.
- MP-41 *(Superseded 2026-12-17 by MP-70.)* Selecting the action closes the menu and sends that text as a normal user turn with the digest (MP-12), without modifying the composer draft or its attachments. Closing the menu without choosing an action is not dismissal of the planning shortcut. Planning requests retain the typed message-linked action, existing chat generation status and retry/discard paths. A pre-request failure permits reselecting the eligible shortcut. The digest is computed only on explicit send/retry and is not persisted as a replay text block.
- MP-42 *(Superseded 2026-12-18: with no shortcut and no chip left, Settings no longer shows **Meal plan suggestion**.)* The stored value stays in DataStore and in backups (`meal_plan_suggestion`) so older and newer backups still restore, but nothing reads it.
- Keep camera, photos and barcode actions in the same menu, with their existing capacity and focus behavior. No extra footer row, additional AI request, or nutrition write. Dashboard navigation still opens the plan's owning conversation. Optional aggregate telemetry remains deferred.


## Models and cost

- MP-45 Planning messages follow the normal routing (MR-03): typed text goes to the fast
  tier. A plan that fails validation twice escalates like any other message (MR-05).
  Usage rows record them with the usual purpose `chat`.

## Data and backup

- MP-50 Preferences are stored with About me (MP-03). Each accepted `propose_meal_plan` call writes a typed `chat_action` row (`meal_plan`, id = message id), with its resolved food date, conversation, creation time, target snapshot and plan payload. Use this existing indexed message-linked table rather than a new `meal_plans` table: it is already backed up and synchronized by the outbox. Within the same transaction mark older plans for that date replaced and record the replacing id in their payload. The `plan_meal_request` action stores the source plan id and meal index on the user's Log this message; the corresponding assistant proposal has a `plan_meal_response` action with the same link. Derive Logged from surviving confirmed entries of linked proposals, and Pending from an unanswered request or an open proposal. All these rows are included in backups (spec 09). The dashboard queries typed actions, not raw chat transcripts. No database migration is needed.
- MP-51 Telemetry (spec 21) may count plans created, replaced and meals logged from a
  plan. It never carries plan content, preferences or dish names.

## Changes to other specs on approval (Archived: applied or superseded)

*Archived 2026-12-18. HX-05 and PR-05 changes stand; the dashboard panel (17) and Settings switch (04) were removed by DH-26 and MP-42.*

- HX-05: diet notes become **Anything else**; the About me block adds the food
  preferences.
- HX-06: plans are made with `propose_meal_plan` and shown as a card; the rule that nothing
  is logged from a plan stays.
- PR-05: Profile gains the Food preferences group.
- 22: skill catalog gains SK-K; `request_app_action` gains `add_avoided_food`; SK-24 counts
  the new tools.
- 17: the dashboard gains the Today's plan panel.
- 04: Settings gains the **Meal plan suggestion** switch.

## Learning from plans (planned)

RSI-01..03, RSI-06..08 ([spec 33](33-ai-continuous-improvement.md)): acceptance/replacement/rejection are signals, not nutrition-quality proof. Personal preference changes require MP-35..36 confirmation and edit controls. Shared improvements use aggregates or synthetic cases; no plan/digest/health values uploaded. MP-10a/21a hard restrictions, calorie floors, incomplete data, neutral language and MP-26a/27a lifecycle are regression gates. No automatic goals/preferences or unreviewed logging. MP-51 stays deferred until its approved instrumentation slice.

RSI-17..20 ([spec 33](33-ai-continuous-improvement.md)): evaluate reuse of unchanged permitted context within a turn only, invalidating on updated preferences, food day, digest, permissions or plan state. No reuse of stale health data, cross-user decisions or bypass of hard restriction and logging review checks.

## Acceptance

For the Meal plan tab (MP-60..79). The old chat-card steps are archived with their sections.

- Set a peanut allergy and a vegetarian diet, open the Meal plan tab and ask for a plan.
  Check no item contains peanuts or meat; force a plan with chicken through a test double
  and check the validator rejects it, the table keeps its previous values and Claude
  corrects it.
- Log three heavy days in fixtures and ask for a plan. Check it is lighter by at most 300
  kcal a day, not below the floor, and the wording is neutral.
- Check that dishes from the last 7 days do not reappear in a new plan unless I ask for
  them.
- Ask for "Swap dinner for something lighter". Check only dinner changes, shows **Updated**,
  the table keeps its size and selected tab, and the other slots are untouched.
- Remove **Dinner** under Meals I plan in Profile. Check its tab disappears and its items
  return when I add it back.
- Tap **Add to today's log** on lunch. Check no Claude request or credit use happens, the
  review table opens with rows labelled **From your meal plan**, and nothing reaches Health
  Connect until I confirm. Check the tab shows **Pending**, then **Logged** after confirming,
  and that deleting the entries clears it. Tap it twice quickly and check only one
  proposal is created.
- Open a plan made on an earlier day (or one with no date) and check the chips lead with
  **Plan my day**; with a plan made today they lead with Swap and More protein. No date line
  appears either way, and there is no "Your plan" heading.
- Tap an item, scale it to 2× and Save. Check calories and protein double, the portion reads
  "2 × ...", no Claude request or credit use occurs, and removing the last item clears the slot.
- After a Claude change and after a hand edit, open **Plan options** in the header and choose
  **Undo last change**; check the previous plan and date return and a second undo is not offered.
- In the planner chat, check the composer has Dictate (the mic as its round button when empty,
  a small mic beside Send with text) and no + button, and that there is no Add all button.
- Open **Plan options > Clear plan** and check the confirmation appears and the plan
  empties only on confirm.
- Say "I don't eat okra", tap **Add** and check okra appears in Foods I avoid and is
  rejected in later plans.
- Type a planning request in a food chat and check it answers with one line pointing to
  the Meal plan tab.
- Restore an older backup with no plan and check the current plan stays; restore one with
  a plan and check it replaces it.
- Send a plain logging message in a food chat and check no digest lookup happens.

## Interaction polish integration (Archived: described the chat plan cards)

*Archived 2026-12-18. The Meal plan tab's stability and states are MP-64, MP-66 and MP-74; button feedback follows LK-26..30.*

LK-20..25 (spec 30): Today's plan and plan cards retain stable identity while generating/editing, show timely pending/terminal state, expose the next meaningful action and progressively disclose swaps/advanced choices. Keep allergies, diet, provenance, explicit review and discard accessible. No saved/logged pulse until the corresponding commit, no duplicate log on retry. Preview generation, edits, discard, failure and retry.

Button microinteractions (LK-26..30): show generation/review/logging pending and honest completion in place, explain blocked plan/log actions (including invalid preference context), and keep swaps/correction discoverable. No gesture confirmation for regular planned-meal logging.

MP-26/24a interaction slice: the initiating card identifies the selected meal while preparing a review and the discard control while discarding; other actions explain the busy state. Logged, Review pending and Discarded remain derived from persisted plan/log state, never from request completion alone. Scoped errors retain the existing chat retry/AI setup path; the preview fixture is synthetic only. Generation, full review flow, timing/geometry and device acceptance remain pending.

MP-40/41 / LK-24/26/27 generation feedback slice: the suggestion keeps a scoped generating state until the existing chat operation completes; pre-request errors retain a retryable suggestion, and persisted requests continue to use the existing chat retry/discard path. The synthetic preview supports revising an existing plan, retaining it on generation/storage failure and replacing it only on local commit. No nutrition write or preference mutation is introduced. CI, live Claude and device/browser acceptance pending; typed manual planning continues to use normal chat status, and linked review preview implemented in the follow-up below.

MP-26a/27a / LK-24/25/26/27 linked review preview slice: the sample plan uses stable
chat/plan/meal links; Log this creates one persisted synthetic request and, on successful
preparation, an ordinary editable review proposal. Offline/AI failure retains the same
request for retry/discard; interrupted preparation recovers as retry, and replacement/
discard makes unanswered requests obsolete without closing existing reviews. The shared
review gate rejects wrong-date/slot, edit-existing, drink-only, orphan or duplicate linked
reviews; successful local save attaches the link to food records, independently of sync.
Typed preview corrections inherit the original link; wrong-date/slot replacements are rejected before superseding the open review.
Pending/Logged are projected from current unresolved requests/reviews and surviving
matching food rows, not stored meal status flags. Tests cover transitions and restore
projection. Preview only; no production nutrition mutation or new Android path. Browser
timing, focus, accessibility and physical-device acceptance remain pending; CI pending.

MP-01..04/38/40..42 browser preview parity: stable structured Profile choices, search by country name/code, editable disliked foods, today's read-only cross-chat plan projection and daily suggestion/preference. Synthetic planning only; no real Claude or Health Connect, and no release/device acceptance implied. Preview local-save failure preserves edits. CI/browser acceptance pending.
