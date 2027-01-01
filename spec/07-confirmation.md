# 07 Confirmation card

Status: Approved (CF-16 and CF-22 amount chips read in decimals with the multiplication sign, approved and built 2027-01-01, phone check pending; CF-20..CF-26 saved food saved from its card approved and built 2026-12-31, CF-22 and CF-24 as amended and CF-24b the same day, phone check pending; CF-15 whole-card meal and CF-16 amount chips built 2026-12-27, phone check pending; CF-17..18 repeat and unlikely-number notes built 2026-12-29, phone check pending; existing behavior built; CF-11 repeated date/time removed from proposal and final review rows, targeted tests passed; editors retain date/time; CI/device acceptance pending; LK-20..25 integration planned); CF-04a proposal editor persistence feedback implemented 2026-12-12 (CI passed); LK-26/27 drink proposal validation and preview persistence feedback implemented (CI/device acceptance pending)

- CF-01 A proposal renders as a table card in the thread, one row per item. *(Row layout replaced by [48](48-design-consistency.md) DX-20, built 2026-12-29.)* Columns: item
  (name, quantity + unit), meal, kcal, P, C, F, Fi. A low-confidence row shows a small
  "check this" tag; Claude's `note` shows in muted text under the name. If an item has extra
  nutrients, the row shows "+5 more". A proposal from a photo shows that photo in the
  card's header (spec 30 LK-60); column heads follow LK-59.
- CF-02 Every cell is editable: tapping a row opens an editor with all fields: name,
  quantity, unit, meal type, time, the five core values, and a "More nutrients" section
  listing every catalog nutrient (filled ones first, the rest empty and addable). Numeric
  fields accept decimals and reject negatives.
- CF-03 Changing quantity offers to scale the macros proportionally ("Scale macros?" toggle,
  on by default). A value whose text I did not touch keeps its stored figure, not the rounded
  one on screen (ND-04): 162.75 kcal shown as 163 becomes 325.5 at twice the quantity.
  *(test: scaling; a value shown rounded)*
- CF-04 Each row has Remove. A card totals line updates live.
- CF-04a **Reliable proposal edits and removal** (approved 2026-12-12; LK-19, CF-02/04/11, DH-12/13). From the card or review sheet, Apply and Remove show immediate local progress, lock fields and duplicate actions, and prevent dismissal during persistence. Keep the opened snapshot and entered values on failure, with an inline retryable error; if the proposal is resolved, removed or changed since opening, explain that it is stale and require reopening rather than overwriting newer data. Compare the original row and unresolved message in the same local transaction as the mutation, including linked hydration and packaged-capture updates. Close only after local commit; review stays available with updated totals (or closes when nothing remains). Do not log, call AI, or write Health Connect for an unconfirmed edit or removal. Existing manual/barcode editors keep their review-only flow. *(tests: stale/missing/resolved rows, feedback transitions, linked transaction, duplicate submission; device acceptance: both editors from both entry points)*
- CF-05 Buttons: **Review and save** (primary) and **Discard**. Review opens the review
  sheet (CF-11). A Select food card has **Save** instead (CF-20). Discard deletes the proposed rows after a 5-second Undo window
  ([30](30-app-look.md) LK-101, 2026-12-23). Both close the open `tool_use` with the
  right `tool_result` on the next call (CL-08).
- CF-11 **Review sheet: confirm before saving.** A full-height sheet titled "Save to Health
  Connect" shows one row per record with its name, meal, and every non-empty nutrient with
  its unit, plus a totals row. Do not repeat the food date or time in the row; tapping a row
  opens its editor, where the exact date and time remain visible and editable before saving.
  Drink rows likewise omit date/time and open their editor when tapped. The underlying record
  values are unchanged. Out-of-range values (HC-11) are highlighted and block saving.
  **Save** moves the items to `confirmed` and writes them (HC-07); **Back** returns to the
  card with nothing written. *(test: review rows omit date/time while row editors preserve
  them; the sheet's nutrients are built from the same mapper as NutritionRecords)*
- CF-14 **Estimate note.** Every proposal card from Claude shows one quiet line (the review sheet it opens does not repeat it, UC-34) in the secondary text style: "Estimates,
  not medical advice." It is not shown for rows typed by hand, saved foods, catalog
  products or quick entries (QE-05). *(test)* (PL-Q5)
- CF-12 Edits and deletes of synced entries go through the same sheet, showing before ->
  after for edits and the records to remove for deletes.
- CF-13 A proposal from Claude that edits logged entries uses the same card in edit mode
  ([22 Assistant skills](22-assistant-skills.md), SK-54 to SK-57): an **Editing** strip,
  **Was:** values on each edit row, **Review changes**, and the CF-12 sheet. Saving updates
  the entry in place.
- CF-06 After Confirm the card collapses to a summary row ("Logged 3 items, 640 kcal") with
  a sync state: synced, syncing, or failed with Retry.
- ~~CF-07~~ Replaced by [13 My Foods](13-my-foods.md) and spec 14's **Add this to My
  Foods** action.
- ~~CF-08~~ Replaced by the suggestion rule in [13 My Foods](13-my-foods.md).
- CF-09 A confirmed entry can be edited or deleted later from the "Logged today" list
  (HC-09, HC-10).
- CF-10 The day chat's + menu offers **Select food**, with no Claude
  call (MP-70; **Enter manually** left the menu on 2026-12-22; before 2026-12-18 these were the Food log's **Log manually** and **Log saved
  food**). Choosing a food adds a chat turn whose proposal card is the review (MP-73, CF-20).
  The food editor, still reached through **Enter manually** after a failed barcode or catalog
  lookup (specs 20, 27), opens on the selected food day with blank nutrition
  fields and the default time for that day (DC-13). Enter a name, positive quantity, unit,
  calories, protein, carbohydrate and fat. A supplied zero is valid and unknown optional
  nutrients stay blank. **Add to chat** posts the turn and its proposal card (CF-11). Cancel or dismiss before approving
  the review to leave the log and Health Connect untouched. Use `source = manual` for a
  from-scratch entry and `my_food` for a saved food.

## Faster and safer review (CF-15..CF-18, approved 2026-12-25; built 2026-12-27 and 2026-12-29)

*(Source: the gap review, [47](47-gap-review.md). Defaults are marked **Default**.)*

- CF-15 **Change the meal for the whole card.** On an unsaved proposal with two or more new rows
  (2026-12-30; one row shows its meal on its own line, "10 g · Other", and is changed by tapping
  it), the card header's meal
  (icon and "Meal: Snack", LK-09; "Several meals" when the new rows differ) is a button with a chevron, at least 48dp high, read as "Meal: Snack.
  Change for all items". It opens a sheet with Breakfast, Lunch, Snack and Dinner; choosing
  one sets every new row of the card in one transaction (CF-04a) and leaves edit rows (SK-54)
  alone. Rows can still be changed one by one (CF-02). It is off while a save runs. *(Why: a
  late lunch photo comes back as four snack rows, and each needed its own edit.)* *(test)*
- CF-16 **Amount chips in the row editor.** Under the quantity, the editor shows the plan
  editor's chips (MP-76): 0.5×, 0.75×, 1×, 1.5× and 2×. A chip sets the quantity and scales
  every nutrient from the values the editor opened with, so tapping 2× and then 0.5× gives
  half, not the same again. Typing a quantity clears the chip and follows CF-03; a nutrient I
  typed keeps my figure (CF-03). One line under the chips shows the resulting calories and
  protein, as in the plan editor. *(test: chips never compound; every nutrient scales; zeros
  stay zero)*
- CF-17 **A second log of the same thing is pointed out, not stopped.** When a new row has the
  same name (My Foods search normalisation) as an entry already logged for the same food day,
  with times within 2 hours of each other (**Default**), one line under the row says "Already logged at 13:05." (no amount, 2026-12-30) in `labelMedium` `muted` with the info glyph. Nothing is blocked,
  asked or sent to Claude. Edit rows and **Log again** copies show no line. *(test: inside and
  outside 2 hours, another day, an edit row, a copy)*
- CF-18 **Unlikely numbers get the "check this" tag from the app.** The app adds the CF-01 tag,
  with its reason under the row, to any row (AI, typed or saved) when:
  - energy is above 2,500 kcal for one row (**Default**): "2,900 kcal is a lot for one item.
    Check the amount.";
  - energy differs from 4 x protein + 4 x carbohydrate + 9 x fat by more than 40% of the larger
    of the two and by more than 100 kcal (**Default**): "Calories don't match protein, carbs and fat. Check the values.";
    a row named as alcohol (the SK-66 word list) is exempt, since alcohol has energy of its own;
  - one drink is above 3,000 mL (**Default**): "3,500 mL is a lot for one drink. Check the
    amount."
  The row editor and the My Foods editor show the same sentence beside the field. It never
  blocks saving and never changes a value; HC-11 stays the only hard limit. *(Why: 5000 typed
  for 500 passes every check today.)* *(test: each rule at, below and above its limit; alcohol;
  a sugar-free sweet of 97 g carbohydrate and 241 kcal gets no tag)*
- CF-15..CF-18 Terms impact: none; the existing estimate wording covers them and nothing is
  sent. Architecture impact (ARCH-01): none.

## Interaction polish integration (planned)

LK-20..25 (spec 30): the reviewed proposal stays the same identifiable element through edit, pending, local save and sync; use stable geometry, a single meaningful confirmed-save pulse, honest sync status, and focused review/return focus. Do not pulse for an estimate or pending remote write. Preserve draft on failure, prevent duplicate commits, retain explicit review and cancellation. Preview save, failure, uncertain remote state and retry at large text/reduced motion.

Button microinteractions (LK-26..28): keep review/save geometry and honest pending/commit/error states, explain missing/invalid required values near disabled Save, focus first correctable invalid field on attempted submission, preserve drafts. No hold/slide for regular meal logging or editing; existing explicit review remains mandatory. Use the existing save tick/haptic once, not a new effect.

CF-04a / LK-26/27 drink proposal follow-up: Apply explains the first blocker (volume, food day, clock time, future instant or unavailable action) and uses the same validated candidate. Linked drink date/time stays fixed. Remove is independent of invalid typed fields. The browser fixture uses a proposal-only edit path with scoped pending state, stale snapshot detection, rollback on storage failure and no simulated sync until confirmation. CI and device/browser acceptance pending.

CF-02/10 / LK-27 food entry editor slice: Apply and Review and save now expose the first actionable input blocker and accessible disabled-state explanation using the existing Android validation gate. The preview exposes and checks the same input categories before dispatch, and regression tests cover invalid values and valid zero. CI and device/browser acceptance pending; proposal persistence and final review behavior are unchanged.

CF-11 / LK-24/26/27 final review slice: Android exposes a shared Save blocker with accessible disabled-state text for pending, stale, invalid and empty review states. Preview uses the same gate at rendering and dispatch, highlights invalid nutrient cells, locks repeated actions during local persistence, preserves the review on browser storage failure and reports local save separately from simulated sync. Regression tests added; CI and actual device/browser acceptance pending. Existing Health Connect and local transaction contracts remain unchanged.

## Saved food saved from its card (CF-20..CF-26, approved and built 2026-12-31, phone check pending)

*(Operator request: logging one saved food takes six taps: +, Select food, the food, Add to
chat, Review and save, Save. It becomes four: +, Select food, the food, Save. Defaults are
marked **Default**.)*

- CF-20 **The card is the review.** Choosing a food in Select food (MP-70) closes the picker and
  adds its card to the chat at once, with no amount dialog. The card's main button is **Save**,
  beside **Discard**. Save writes the entry as the review sheet's Save does (HC-07, CF-06); the
  review sheet does not open. Nothing is written before Save. This applies only to the card of a
  Select food turn, including one still unsaved from an older version. Every other card (Claude,
  barcode, label, meal plan, **Log again**, quick entry, edits) keeps **Review and save** and
  CF-11 (**Default**). *(Why: I checked a saved food's values when I saved it; an estimate is new
  to me.)* *(test: four taps from + to saved; no write before Save; each other kind of card still
  opens the review sheet)*
- CF-21 **It starts at the amount I had last time.** The card opens with the amount and unit of my
  latest logged entry of that saved food, matched by saved food ID, on any day, including
  entries waiting to sync (**Default**). With no such entry, or if that amount no longer passes
  the CF-23 checks, it opens at the saved serving. Values come from the saved food as it is now,
  scaled to that amount, never from the old entry. Worked out on the phone; nothing is sent.
  *(test: last amount, first use, deleted entry, a changed saved food, a unit that no longer
  converts)*
- CF-22 **Amount chips on the card.** The card shows the CF-16 chips under the food: 0.5×, 0.75×,
  1×, 1.5× and 2× (decimals rather than fraction signs since 2027-01-01, followed by the multiplication sign "×", never the letter x; TalkBack wording is unchanged), with 1× selected. 1× is the amount the card opened with. A chip changes the
  amount, every nutrient and a linked drink's volume together, and never compounds: 2× then 0.5×
  gives half. 1× never moves (amended and built 2026-12-31, phone check pending; an edit used to make the current amount the
  new 1×):
  - an edit of only the meal, date, time or name leaves the amount and the selected chip as they are;
  - a typed amount or unit that equals one of the chips selects that chip; any other selects none,
    and tapping a chip then goes to that multiple of the opening amount, in its opening unit;
  - a nutrient I typed keeps my figure at the current amount and scales with later chips (CF-03).
  The amount and chip survive leaving the chat and restarting the app. Chips are at least
  48dp to touch, wrap at large text and are read as "Amount, 2 times, selected". The new amount is
  shown only on the food's own line, not again beside the chips. *(test: no compounding, all
  nutrients, linked drink, a meal edit at 2× stays 2×, a typed amount on and off a chip, a typed
  nutrient then a chip, restart)*
- CF-23 **Everything else is one tap away.** Tapping the food opens the row editor (CF-02) with
  every nutrient, meal, date and time. There, a change of amount or unit recalculates from the
  saved food, using its known weight or volume: a food saved as 1 cup = 85 g can be entered as
  170 g and gives two cups. A nutrient I typed keeps my figure (CF-03). A unit the food cannot
  convert shows "Use the saved unit or its known weight or volume." and blocks Apply. If the
  saved food was deleted meanwhile, the card keeps its values and scales by amount only.
  *(test: 170 g, unknown unit, typed nutrient, deleted food)*
- CF-24 **What the review sheet showed is on this card.** Because no sheet follows, the card shows:
  - allergen lines and the not-checked notes under the food, by the AW-14..AW-17 wording and
    rules; like today, they never disable or delay Save;
  - the full hydration line of DH-36 with its switch and editable volume in place of the
    DX-20 chip; when the volume is the same as the amount on the food's line ("500 ml") it reads only
    "Counts in hydration", and it shows the volume when that differs ("1 cup", or a changed volume);
    TalkBack always reads the volume (amended and built 2026-12-31, phone check pending); and **Remember for this food** by DH-39;
  - the repeat line (CF-17) and "check this" (CF-18), as on every card;
  - an out-of-range value (HC-11) in words beside a disabled Save, naming the nutrient;
  - saving, failed and already-changed states of the review sheet's Save (LK-24/26/27, CF-04a):
    one write however often I tap, and a failure keeps the card with Retry.
  "+N more" stays and opens the row editor, where all nutrients are listed. *(test: each line;
  out of range blocks; double tap writes once; failure keeps the card)*
- CF-24a **Clarified 2026-12-31 (Defaults, as built).** "Latest" in CF-21 is by time eaten, then by time
  created. The unit check in CF-23 blocks Apply only when the amount or unit changed. A saved food that
  now needs review counts as deleted. The card has no AW-16 summary line and no "Read without AI",
  because its food line and "From My Foods" already say it. Save is also blocked, in words, for an
  amount above 100,000 or a drink volume out of range.
- CF-24b **Settled after testing (built 2026-12-31, phone check pending).**
  - The row editor opened from this card shows the card's own chips: the same 1× (the opening amount)
    and the same chip selected. Other cards' editors keep CF-16.
  - With "Scale nutrients with quantity" off, the figures I leave belong to the new amount, and later
    chips scale from them.
  - The card has no My Foods bookmark, because "From My Foods" above it already says so.
  - Discard says "Food discarded", with the same Undo; "Estimate discarded" stays for estimates.
  - Hydration switched Off keeps the line and its switch, with the volume it had, also after leaving
    the chat or restarting, and never shows the DH-35a note. This holds for every proposal card and
    the review sheet, as DH-36 and DH-35a already say. *(test: each point)*
- CF-25 **Foods that cannot be logged yet.** Choosing a food marked **Needs review** (BK-20) keeps
  the picker open and shows "Complete this food's required details in My Foods." under that food.
  No turn is added. *(test)*
- CF-26 **The meal is suggested from the time.** On today's food day, a new Select food card opens
  with the meal for the phone's local time when I chose the food: Breakfast 04:00 to 10:59,
  Lunch 11:00 to 14:59, Snack 15:00 to 17:59, Dinner 18:00 to 03:59 (**Default**: the same four
  bands as the chat starters, EC-01). It is shown on the food's line as any meal is ("1 bowl ·
  Lunch"), with no extra text or question, and I change it in the row editor. Once the card
  exists its meal changes only when I change it: not as time passes, on reopening the app, or
  when I edit the entry's time. In an earlier day's chat (DC-03a) the meal stays Other at 12:00 (DC-13),
  because the current time says nothing about that meal (**Default**). Cards and entries made
  before this change keep their meal. Worked out on the phone. *(test: each boundary minute,
  02:00 is Dinner on the new date, an earlier day, a card left open into the next band)*
- CF-20..CF-26 Terms impact: no wording change. Terms section 6 says Ahaarly shows every proposed
  entry for review before anything is saved and that I decide what is saved; the card with its
  own Save does this. Confirm at the TM-05 review. Architecture impact (ARCH-01): none; no new
  service, store, data flow or trust boundary.

## Found in user testing (2026-12-29)

- CF-19 **A note never contradicts the row** (approved and built 2026-12-29 in the app and preview, phone check pending). Claude's `note`
  describes the amount it assumed. When I apply an edit that changes a row's quantity or unit,
  by typing or by an amount chip, the note is removed from that row, on the card and on the
  review sheet. Putting the quantity and unit back before **Apply** keeps it. Any other edit
  keeps it. The "check this" tag is unchanged. Terms impact: none. *(test: 2 to 3 removes
  the note; 2 to 3 to 2 keeps it; a name or calorie edit keeps it; in the app and preview)*
