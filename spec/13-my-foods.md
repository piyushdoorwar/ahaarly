# 13 My Foods

Status: Approved (MF-22 undo of a deletion built 2026-12-26 in the app and preview, phone check pending; MF-23 barcode change and removal built 2026-12-27, phone check pending; MF-20..21 duplicates and order built 2026-12-29, phone check pending; MF-19 counts-in-hydration attribute approved and built 2026-12-21 in the app and preview, device acceptance pending; MF-18 built 2026-12-22 except its token measurement; previous requirements built; MF-16 (including LK-25 deletion preview parity) and MF-17/RSI-05 implemented, CI verified 2026-12-15; device/browser acceptance pending; remaining spec 33 learning integration planned). Previous status: Built

My Foods is a personal library of foods I eat again. A saved item supplies the nutrition
values for a later entry, such as a Third Wave Coffee café latte or Amul rabdi.
These requirements govern My Foods when they overlap the folded [08 Memory](08-memory.md) and
[07 Confirmation](07-confirmation.md).

## Open My Foods

- **My Foods** is the second option of the Food log tab's switch (NV-05), not a chat
  header icon. The screen has a searchable list of saved foods and an **Add food** plus
  icon at the right of its header.
- Each compact row puts the food name first, with the optional brand and product size
  in smaller text below. Calories sit at the trailing edge, with their saved reference
  serving directly beneath them. For example, `162.75 kcal` above `1 pack` describes
  the saved one-pack serving. Package size is separate from that serving. Omit empty
  metadata and let long names and serving labels wrap. The whole row opens the food.
- Tapping a saved food opens its own full screen (not a popup). The header has **Back**
  on the left and **Edit** (pencil) and **Delete** (trash, danger colour) icons on the
  right. The page shows the name, then brand, size and aliases, then a macro split: a
  thin segmented bar of the calories from protein, carbohydrate and fat (4, 4 and 9 kcal
  per gram) with a row per macro giving grams and share. Below it is a nutrition facts
  label in the app's colours: a bordered panel titled **Nutrition facts**, the serving
  size, a heavy rule, a large **Calories** figure, then fat (with saturated, trans,
  polyunsaturated, monounsaturated and unsaturated indented), cholesterol, sodium,
  carbohydrate (with fibre and sugar indented) and protein, each separated by thin
  rules, then a heavy rule and the remaining vitamins, minerals and other nutrients.
  Only saved values appear. The label order comes from the nutrient catalog.
  *(test: every catalog nutrient except calories appears once on the label)*
  If the food has a linked barcode, show the saved number beside the name and a refresh icon
  labelled **Re-check catalog** (BC-03). Let the group wrap below the title at narrow widths.
  **Update with AI** is the single full-width primary action pinned at the bottom.
  **Edit** opens the food editor; **Delete** asks for confirmation.
- MF-16 **Reliable saved-food deletion (LK-19).** The confirmation names the selected
  saved food and explains that past log entries are unchanged. Delete immediately
  shows progress and prevents duplicate submissions, cancellation and dismissal until
  the local deletion finishes. Close and return to the list only after success (an
  already absent food is also success). On failure retain the target and confirmation,
  show an inline error, and permit Retry or Cancel. Keep the operation state across
  activity recreation; a late result must not affect another selected food. No AI,
  catalog or Health Connect write is initiated by deletion. *(test: duplicate actions,
  failure and retry, success, cancellation, target identity)*
- The food editor has a header with its title and a **Close** icon; **Save** is a
  full-width primary action at the bottom.

## Add and edit a food

- A saved food has a name and one reference amount and unit for its nutrition values.
  Examples include 100 g, 100 ml, one cup, or one bottle. A named portion can include
  its known equivalent weight or volume, such as one cup = 85 g.
- Brand, product size, and aliases are optional. I can save homemade dal without a brand and keep
  two milks with the same name under different brands. For a Third Wave Coffee iced
  latte, size can distinguish items that have different nutrition values.
- **Add food** starts with a temporary AI chat scoped to one item. I can attach photos
  of the food, the front and back of its packaging, or a screenshot, and give context
  in text. I can refine the AI's proposal in chat or edit its fields before saving.
  A packaged food, with or without a scanned barcode, uses the product capture of
  [31 Packaged food capture](31-packaged-food-capture.md) (PK-12 to PK-15): known fields
  are fixed, and the session asks one question at a time for what is still missing.
- I can reopen a saved food for a direct edit or start an AI update with new text or
  photos. An AI update opens an editable draft based on the existing food. I review
  and save the draft to apply its changes.
- An update to a saved food shows **Changes to saved food** in the AI draft and the
  editor, including a catalog recheck. Compare with the currently saved record for
  the same food. For each changed field show the saved value struck through and the
  proposed value beside it. Label values that appear or disappear **Added** or
  **Removed**. Include identity, serving size and equivalent, barcode, and all catalog
  nutrients. An explicit zero is a value. Show only differences and update them when
  fields are edited. If the serving changes with no nutrient changes, prompt me to check
  the nutrient amounts for the new serving. Save applies the final reviewed values.
- The editor uses the full
  [Health Connect nutrient catalog](02-data-model.md#nutrient-catalog), including
  calories, fat, cholesterol, and calcium. Incomplete proposals show a warning that
  identifies missing essential fields and unreadable values. I can edit the fields
  or send clearer evidence in chat. The required fields are the name,
  reference portion, calories, protein, total carbohydrate, and total fat. If a
  required field is blank, Save is disabled. Nutrients that are unknown stay blank.
  A zero provided by the source or entered by me is a valid value. A packaged food also
  needs its brand and size. The AI draft is checked against the same fields before it
  reaches the editor, and a gap goes back to Claude to read the label or ask me
  ([22 Assistant skills](22-assistant-skills.md), SK-15 to SK-19).
- Photos belong to the temporary chat and can be reused during corrections and Retry.
  Keep the structured food details after saving and clear
  the temporary attachments when the session is saved or discarded.
- Updates supply values for future proposals. A past entry keeps the nutrition,
  amount, and serving details from when it was logged.
- Saved foods use the existing local Room database and are included when the app's
  [backup](09-backup.md) is available.

- A food marked **Needs review** (BK-20, BK-21) shows what is missing in the list and the
  detail view, opens straight into the editor, and is not used for logging until saved
  with the required fields.
- The temporary My Foods chat keeps every photo of the session in each request while the
  session lasts, so label photos stay available after many corrections. A session holds
  at most 6 photos; adding more asks to remove one first.
- The session (chat turns, draft, and photos) is saved on the device as it changes and
  kept until **Save** or **Discard**. If Android ends the app mid-session, the next visit to
  My Foods offers **Resume** or **Discard** for it. Its photos follow the same retention
  rules as chat photos and are not part of backups.
- MF-17 **Interrupted reviewed save (RSI-05).** Persist one exact explicitly reviewed save locally before the Room write, with a stable new-food ID or the existing edit target, original values, optional source action and account binding. Use the same identity across retries; a matching current receipt resolves without another write, a conflicting or removed edit target stays blocked. Transition a linked source action in the same transaction as the food. Offer an explicit Check save or Discard review on My Foods after interruption; never replay on startup. Clearing a review does not delete any saved food. Do not replay catalog submission on recovery. The local recovery slot is independent of the temporary draft and is excluded from backup. *(test)* CI verified 2026-12-15; device and browser acceptance pending.

## Use a food in chat

- When I mention a saved food and a supported amount, the app uses the saved values
  and scales each known nutrient by the ratio of the amount eaten to the reference
  amount. Two cups use twice the values for one cup. When one cup is saved as 85 g,
  170 g resolves to the same amount. For a food saved per 100 g, 150 g uses 1.5 times
  each value.
- The food-logging chat includes a compact saved-food block with IDs, names, and matching details
  such as brand, size, and serving. When the library fits the context budget, use a
  stable order and a cache breakpoint that includes this block. Keep per-turn and
  usage details outside that prefix. Changes to a food's matching details refresh
  the block on the next request. With at most 40 foods, include all in stable ID
  order with short refs; with more, Claude searches with the `search_my_foods` lookup
  ([15 LT-05, LT-06](15-lookup-tools-and-health-context.md#saved-food-context)). Selecting a saved food in the manual
  entry flow uses its stored values directly.
- When AI identifies an exact saved match, it returns the food ID and amount. The app
  computes every known nutrient from the saved values. An exact match skips web lookup
  and re-estimation for that item, including when a message also contains unsaved foods.
- Ask a short follow-up when the amount, homemade or packaged source, brand, or size
  would change what gets logged and is unclear. Use answers and any attached photos
  already provided in the conversation. If two saved lattes match, ask which one.
- Food log entries use the existing [Health Connect review](07-confirmation.md) before
  writing. Saving a library item makes it available for later logging.
- MF-11 Packaged items read from a label are saved on confirm instead (spec 31, PK-08 to
  PK-10); this suggestion covers everything else. After confirming a chat proposal, offer
  **Save to My Foods** for a food with a
  brand in the reviewed entry or at least three logged entries with the same normalised
  name, counting the current confirmation. Compare names using the same normalisation
  as My Foods search. Count locally confirmed entries even if Health Connect sync is
  pending or failed. Exclude unconfirmed proposals and entries pending deletion.
  Offer it once per food per conversation, keyed by normalised name, brand, and size
  together. Skip foods already in My Foods and foods that would fail the save rules.
  Selecting the suggestion starts the MF-12 save. I can also ask to save a food directly
  in chat. *(test)*

## Save a logged food

A logged entry records what I ate, such as 250 ml of dal. A saved food records one
reference portion, such as 1 bowl = 100 ml, so later amounts scale from it. Copying the
entry's fields into the editor saves the eaten amount as the portion. It can also leave the
portion without a unit or equivalent. So a save from chat goes through the same AI session
as **Add food**.

- MF-12 For a label-read packaged item, **Save to My Foods** opens the editor with only
  the gaps to fill (PK-10), not an AI session. Otherwise, **Save to My Foods** from a chat proposal, the MF-11 suggestion, a Food log row
  (FL-09) or a chat request (`save_food`, SK-19) opens the temporary My Foods AI session
  (Add and edit a food) seeded with the logged item. It does not open a modal prefilled
  with the entry's fields. The seed is app context, not a message I typed. It contains
  the name, brand, size, amount and unit eaten, any weight or volume equivalent, and every
  nutrient value of the entry. It also contains the text from the source conversation
  that describes the item and the chat's record of its photos (MF-18), never the photos
  themselves. Claude's
  first reply is a `draft_my_food` card, which I can refine in that chat or edit before
  Save, as for **Add food**. *(test: the seed carries every entry nutrient)*
- MF-13 Claude chooses the reference portion; the app does not take it from the entry.
  - A packaged food uses the label's serving or the whole pack (`1 pack`) with its
    weight or volume, and its brand and size.
  - A dish or loose food uses a household portion with its equivalent, such as
    `1 bowl = 100 ml`, `1 roti = 40 g` or `1 cup = 240 ml`. Use `100 g` or `100 ml` only
    when no natural portion fits.
  - Weight or volume is always kept: if the entry was in g or mL, the portion carries the
    equivalent (SK-27).
  - When the unit is unclear (`1 pack` of unknown size, `a bowl` with no volume) Claude
    asks, with `ask_choice` where the answers are few (SK-41). It does not guess the unit.
  - The name drops the amount (`250 ml dal` saves as `Dal`).
- MF-14 Nutrients scale from the entry to the chosen portion: each value is the entry's
  value times the portion's amount divided by the amount eaten, in the same unit. For
  250 ml of dal at 300 kcal saved as `1 bowl = 100 ml`, the saved bowl is 120 kcal.
  Every nutrient on the entry is carried, with zeros kept as zeros. The app checks the
  draft against this ratio (SK-59). The editor shows a line such as
  `From your log: 250 ml = 300 kcal, so 1 bowl (100 ml) = 120 kcal` above the
  values. *(test)*
- MF-15 If the source conversation has a clearer source than the entry, such as a label
  photo, Claude may use the label values instead. It must say which values changed and
  why. The editor marks those nutrients **Differs from your log** with the scaled value
  beside them. Saving the food does not change the logged entry.
- MF-18 **Reuse what the chat already read (Approved 2026-12-19; built 2026-12-22 except the
  token measurement).** The
  operator's direction on 2026-12-19: a photo is processed once (CL-09c), so saving a chat
  item to My Foods uses what the chat already captured from the photo (Claude's reply,
  the `label` object, app OCR text, the decoded barcode, which is kept) and does not
  upload the photo again. First step (approved and built 2026-12-19): the MF-12 session is seeded
  with that record and no photo. The record is, for each source turn that had photos, the
  app context sent with it (barcode header, label OCR text, catalog facts), Claude's reply
  to that turn, and the proposal's `label` object for this item. A label object or label
  OCR text in the record counts as label evidence for MF-15 and MF-15a, as an attached
  label photo did. Without photos the session runs on the fast tier (MR-03). *(test: the seed carries the
  record and the label evidence, and no photo)*
  Operator observation: when I photograph a product in chat, the chat already holds a
  lot (the OCR text or Claude's reading, the `label` object of PK-06, per-100 values,
  brand, size, barcode, the proposal rows), yet **Save to My Foods** from that chat opens a
  new AI session seeded only with the logged item (MF-12), which can re-read the photo and
  spend tokens again. Required: when the source chat turn has label facts already read
  and validated (PK-06 label object, app OCR text, decoded barcode, accepted proposal), the
  save builds the saved-food draft from those stored facts through the existing scaler
  and `NutrientCatalog`, opens the PK-10 gap editor (only the missing fields), and makes
  no photo read and no Claude call unless a required field is genuinely missing and
  cannot be asked in the editor. Stored Claude turns are untouched (CL-09); photos are
  never re-sent for this. Measure the saving as tokens per save in Usage detail. To
  verify when this is picked up: trace the code path from the Day chat **Save to My Foods**
  action to confirm whether it still opens an AI session for a chat-read label (this
  spec text, MF-12, says it does for non-label-read items; the code was not traced on
  2026-12-17). Terms impact: none. *(test)*
  **Built 2026-12-22.** Traced first: the receipt's save already opened the PK-10 editor, but
  the Food log row and a chat request (`save_food`) still opened the AI session for a label
  item. Both now open the gap editor from the stored capture, with no Claude call (every
  field can be typed there). Items with no `label` object, and catalog or cited-web items
  outside their receipt, still take the MF-12 session. The editor offers Scan barcode but not
  PK-10's Photograph the label or Photograph the front. **Update saved food** from a label
  capture keeps the saved food's aliases and Counts in hydration (DH-39), and its ingredients and
  barcode when the capture has none (SK-18). Unit tests and the preview cover it;
  device acceptance is pending. **Not built:** tokens per save in Usage detail, because
  UL-09 (spec 10) says Usage never shows tokens.
- MF-15a **Independent label reference.** When a legible package nutrition label supplies
  the required nutrients for a known weight or volume, it is sufficient to draft the
  saved food even when the earlier eaten portion cannot be converted (for example
  a tablespoon of cheese sauce with unknown weight, then a label per 100 g, a 20 g
  serving and a 200 g pack). The label may be supplied during the Add food session.
  Treat eaten amount, label nutrition basis, label serving and pack size separately.
  Use the label's values on one consistent basis, with brand and pack size for a
  packaged food. Do not ask for a weight already inherent in a g/mL reference.
  If no conversion exists, do not mix in or require old estimated optional nutrients,
  including estimated zeros; omit unknowns rather than invent or scale them. Explain
  the independent label basis and that the old portion cannot be compared; the review
  shows this limitation instead of a fabricated comparison. A valid label draft is
  reviewable immediately. Require explicit label-photo provenance, an available image
  supplied to the model or the app-generated OCR text of a recognized label (LR-06),
  and a reply identifying the label as the source; an ordinary estimate or meal
  photo alone is not an override. Keep OCR-first routing and its existing photo
  privacy rules. A previously displayed, unsaved estimate may be replaced by this
  independently sourced draft; do not carry its stale equivalent or optional
  estimates into the label draft. Do not relax preservation rules for existing
  saved foods or already label-derived values. Without such evidence, retain
  strict log-scaling validation and ask for the specific missing conversion of the
  original eaten portion, or propose the original household portion with a known
  equivalent. Normal validation and confirmation still apply. Do not change the
  original food log, Health Connect or catalog contribution rules. *(test)*

- MF-19 **Counts in hydration (Approved and built 2026-12-21).** Each saved food has a
  tri-state attribute **Counts in hydration**: On, Off, Not set (stored as a nullable
  boolean; Not set is null). The food editor shows it as a switch row, "Count in
  hydration when logged", under the portion fields, with the note "Needs a portion in mL
  or L, or a volume equivalent" when the food is weight-only. A new food from Claude
  (`draft_my_food`, SK-65) arrives with the switch preset by Claude's DH-34 classification
  and editable before Save. A food saved from a logged entry that has a linked drink
  (MF-12) arrives On. A food added by hand or from a packaged label with no AI
  classification arrives Not set shown as Off. Foods saved before this requirement are
  Not set and are never changed by an update (DH-39). Behaviour when logging is DH-38.
  Backup carries the attribute (spec 09); an older backup restores every food as Not set;
  a restore never turns the attribute On. Past log entries keep what they saved (MF-Q9).
  Terms impact: none (DH-34..39). Architecture impact: none beyond a nullable Room
  column with a migration. *(test: round trip through Room and backup; Not set after
  restoring an old backup; editing the switch leaves nutrients untouched; a weight-only
  food On adds no drink on log.)*

## Keeping the library tidy (MF-20..MF-23, approved 2026-12-25; MF-22 built 2026-12-26, MF-23 2026-12-27)

*(Source: the gap review, [47](47-gap-review.md). Defaults are marked **Default**.)*

- MF-20 **Saving the same food twice is noticed.** When I save a new food whose name, brand and
  size match a saved one (My Foods search normalisation; packaged items with a barcode keep
  PK-09), the app asks **You already have Roti** and shows both on two lines ("Saved: 1 piece,
  120 kcal", "New: 1 roti, 110 kcal") with **Update saved food**, **Keep both** and **Cancel**.
  Update opens the existing Changes to saved food review; Keep both saves a second food;
  Cancel returns to the editor with its values. *(Why: two foods with one name make Claude ask
  which one every time, SK-26.)* *(test: match and near-match, each choice, a barcode item)*
- MF-21 **What I eat most is on top.** With 10 or more saved foods, My Foods and the saved-food
  picker (LK-72) open with a **Recent** group: up to 5 foods logged in the last 30 days, newest
  first. Then **All foods**, A to Z in the phone's language order. A recent food is also in the
  A to Z list. While I search there are no groups; matches at the start of the name come
  first, then at the start of any word, brand or alias, then the rest. Built from local
  entries, with nothing stored or sent. (**Default**: 10, 5 and 30.) *(test: order, both
  groups, the 10-food limit, search ranking)*
- MF-22 **A deleted food can be brought back.** After MF-16 finishes, the message bar says
  "Deleted Roti" with **Undo** for 5 seconds. Undo saves the same food again under the same ID
  with every value, alias, barcode, ingredient and hydration setting, unless a food with that
  barcode was saved meanwhile (then: "Couldn't undo. This barcode is on another food now.").
  Past entries never change. *(test: a full round trip; the barcode conflict)*
- MF-23 **A linked barcode can be changed or removed.** On a food's page, tapping the barcode
  number opens a sheet: **Re-check catalog** (BC-03), **Change barcode** (scan or type; a code
  already on another saved food is refused, as today) and **Remove barcode**, which acts at once
  and offers **Undo**. Neither changes the nutrition values, past entries or anything already
  shared with the catalog, and a changed barcode is not shared by itself: the share line under
  the label offers it (**Default**). Undo puts back only the barcode, so an edit made meanwhile
  stays; if another food took that barcode, it says "Couldn't undo. This barcode is on another
  food now." *(Why: a wrong scan could be linked and never unlinked.)* *(test)*
- MF-20..MF-23 Terms impact: none. Architecture impact (ARCH-01): none.

## Release checks

- Check a branded food, a food with no brand, and a product whose package size differs
  from its serving. Verify the calories and serving read together and the row stays
  legible with long names and larger text.
- Save a label-derived food with one cup equal to 85 g, explicitly enter a zero,
  and leave an unknown optional nutrient blank. Log 2 cups and 170 g and verify the
  same nutrient totals in both reviews. Change the saved food and check past entries.
- Ask for a product with two matching brands or sizes. Check that chat asks which
  item, uses the selected food's saved values, and confirms before saving an entry.
- Log 250 ml of dal in chat and choose **Save to My Foods**. The AI session opens with a
  draft such as `1 bowl = 100 ml` whose values are the logged ones times 100/250. Then
  log `2 bowls` and check 200 ml worth of nutrients. Log `1 pack` of a snack with no
  pack size shown and check that Claude asks for the size before drafting.

## Learning from corrections (planned)

RSI-06..08 ([spec 33](33-ai-continuous-improvement.md)): confirmed food/portion corrections stay in existing user-local My Foods review. One-time corrections are not global facts. Typed errors and synthetic fixtures improve recovery; preserve known fields, ask only for gaps. No bypass of review, inferred overwrite, personal food upload or reviewed catalog mutation.

## Interaction polish integration (planned)

LK-20..25 (spec 30): preserve list identity/scroll and selection during search, recheck, edit and save; give scan/add/search reachable, labelled targets; expose contextual secondary actions without concealing manual entry. Keep unknown nutrition and provenance visible. Confirm only successful persistence, distinguish shared/catalog review from local save, preserve draft values and support retry. Preview scan, lookup/no match, edit, confirmed save and failure.

Button microinteractions (LK-26..30): explain disabled Save (e.g. missing positive portion/required nutrients) beside the action; optional nutrients remain unknown, not zero. Reuse existing Barcode and add action sheets, show pending/local save/catalog status truthfully, retain form on error. Optional shared-element detail transition must preserve search/scroll/back; do not introduce extra floating plus or gesture-only delete.

MF-16 / LK-25/26 deletion preview acceptance slice: show the reviewed saved-food identity, lock duplicate and different-target activation and dismissal while the simulated local deletion runs, retain the exact confirmation on failure with Retry or Cancel, and navigate back only on committed success. Historical food log rows and unrelated saved foods remain unchanged. Synthetic browser storage only. Regression tests added; CI and manual browser acceptance pending.

RSI-03/05 targeted saved-food edit slice: card edits, saved barcode association and equivalent-portion edits compare the full reviewed original and desired payload in the existing Room transaction. An exact current desired value returns already-matches without rewriting, invalidating catalog receipts or replaying success feedback; a deleted or differing target or conflicting barcode stays blocked. The user can retry while the reviewed original is retained; this is not a durable operation receipt across restart and does not establish that a prior request committed. Existing MF-17 durable reviewed saves remain authoritative for create/edit from My Foods. Consent-generation-gated `my_food_edit` audit uses fixed acknowledged/already_matches/receipt_conflict/uncertain categories; all are unobserved for independent duplicate identity. No raw values, barcode, identity or additional reads for telemetry. Worker-first compatibility rollout and physical-device/live acceptance pending; CI verified 2026-12-15. Regression tests cover repeated edits, stale and deleted targets, preserved nutrition and conflicting barcodes. Broader write auditing remains partial.

RSI-05 / MF-17 / SC-19 targeted edit recovery: Day Chat card and equivalent-portion edits and saved barcode attachment now use the existing local reviewed-save journal with a typed targeted-edit marker, original and desired payload, exact record/operation and owner. One process-wide mutex serializes checkpoint, transaction and cleanup with ordinary reviewed saves; an unrelated pending review is never replaced. The existing My Foods Interrupted save card observes journal/account changes and offers explicit check/retry or discard, never startup replay. Room compares the full original/desired payload and validates barcode uniqueness before mutation; missing or different target is a conflict, exact current desired is a no-op (not proof of prior operation). Recovery does not recreate missing food, re-submit catalog drafts, change consent, or replay commit success; ordinary catalog receipt invalidation on genuine edits remains unchanged. Matching state is not independent duplicate evidence. Regression tests cover persisted/reopened journal, unrelated owner/review, deleted/changed target, duplicate barcode and equivalent field preservation. CI verified 2026-12-15; physical-device restart acceptance pending; no new UI surface or schema migration.
