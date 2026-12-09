# 07 Confirmation card

Status: Approved (CF-10 and CF-13 Built)

- CF-01 A proposal renders as a table card in the thread, one row per item. Columns: item
  (name, quantity + unit), meal, kcal, P, C, F, Fi. A low-confidence row shows a small
  "check this" tag; Claude's `note` shows in muted text under the name. If an item has extra
  nutrients, the row shows "+5 more".
- CF-02 Every cell is editable: tapping a row opens an editor with all fields: name,
  quantity, unit, meal type, time, the five core values, and a "More nutrients" section
  listing every catalog nutrient (filled ones first, the rest empty and addable). Numeric
  fields accept decimals and reject negatives.
- CF-03 Changing quantity offers to scale the macros proportionally ("Scale macros?" toggle,
  on by default). *(test: scaling)*
- CF-04 Each row has Remove. A card totals line updates live.
- CF-05 Buttons: **Review and save** (primary) and **Discard**. Review opens the review
  sheet (CF-11). Discard deletes the proposed rows. Both close the open `tool_use` with the
  right `tool_result` on the next call (CL-08).
- CF-11 **Review sheet: confirm before saving.** A full-height sheet titled "Save to Health
  Connect" shows a table of exactly what will be written: one row per record with time,
  meal, name, and every non-empty nutrient with its unit, plus a totals row. Values are
  still editable here. Out-of-range values (HC-11) are highlighted and block saving.
  **Save** moves the items to `confirmed` and writes them (HC-07); **Back** returns to the
  card with nothing written. *(test: the sheet's rows are built from the same mapper that
  builds the NutritionRecords)*
- CF-14 **Estimate note.** Every proposal card from Claude, and the review sheet (CF-11)
  when it holds AI values, shows one quiet line in the secondary text style: "Estimates,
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
- CF-07 (Superseded by [13 My Foods](13-my-foods.md) and spec 14's **Add this to My
  Foods** action.) "Save as my food" appears on each confirmed row whose `source` is `claude`. It saves
  name, brand (optional prompt), serving = quantity, unit, core values and extra nutrients
  to `my_food`.
- CF-08 (Superseded by the suggestion rule in [13 My Foods](13-my-foods.md).) The app
  also suggests it: when I have confirmed an item with the same normalised
  name 3 or more times and it is not a my food, a quiet chip "Save as my food?" appears.
  *(test: suggestion rule)*
- CF-09 A confirmed entry can be edited or deleted later from the "Logged today" list
  (HC-09, HC-10).
- CF-10 **Food log** offers **Log manually** and **Log saved food**, with no Claude call.
  **Log manually** opens the food editor on the selected food day with blank nutrition
  fields and the default time for that day (DC-13). Enter a name, positive quantity, unit,
  calories, protein, carbohydrate and fat. A supplied zero is valid and unknown optional
  nutrients stay blank. **Review and save** opens CF-11. Cancel or dismiss before approving
  the review to leave the log and Health Connect untouched. Use `source = manual` for a
  from-scratch entry and `my_food` for a saved food.
