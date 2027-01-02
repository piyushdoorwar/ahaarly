# 31 Packaged food capture

Status: Approved (PK-13 and PK-14 amended 2027-01-02 for the choice per photo and the automatic second look, and for live progress on the checklist, spec 28 LR-11..LR-18, built 2027-01-02, live check and phone check pending; PK-17b wider sharing and one-line status approved 2026-12-18; existing requirements built; BC-05/LK-27 portion validation implemented (CI/device acceptance pending); PK-18/LK-25/26 catalog-sharing preview parity implemented (CI/browser acceptance pending); spec 33 learning integration planned; RSI-04/06 / PK-06 proposal-level evidence isolation implemented, CI pending). Previous status: Built 2026-12-11 (PK-01 to PK-20). Products read by the spec 28 OCR rules are
saved but not shared until the LR-10 calibration is done. PK-Q1..PK-Q5 answered 2026-12-10 with the
proposed defaults ([open questions](open-questions.md)).

Observed 2026-12-10: in the food chat I send photos of a pack (the nutrition table, the
front with the name, and the barcode). Claude logs it, but saving it to My Foods starts a
second AI session that reads the label again, and the barcode nudge (SC-19) then asks me
to scan the barcode that was already in the photo. The product never reaches the shared
catalog from the food chat, because a chat entry carries no proof it was read from a
label. In My Foods, after **Barcode** and a catalog miss, the label session does not
know what is already known, asks for several things at once, and sometimes asks again
for something a photo already shows.

This spec makes capture one pass: whatever the scan, photos, catalog or My Foods already
show is used as is, the app asks me only for what is missing, and a complete packaged
product is saved to My Foods and shared with the catalog without a per-item question.
It governs where it overlaps [13 My Foods](13-my-foods.md) (MF-11, MF-12, Add food),
[22 Assistant skills](22-assistant-skills.md) (SK-A, `propose_food_entries`),
[27 Shared food catalog](27-shared-food-catalog.md) (SC-06, SC-07, SC-08, SC-17, SC-19)
and [28 Label reading](28-label-reading.md).

## Product capture

- PK-01 **One record per pack.** For each packaged item the app keeps a product capture,
  pure Kotlin in `core/`: canonical barcode, name, brand, pack size, per-100 basis (`g`
  or `ml`), nutrients per 100 (`NutrientCatalog` keys), serving size, ingredients and
  FSSAI licence number. Each field records where it came from: `scan`, `photo_barcode`,
  `catalog`, `my_foods`, `ocr_rules`, `claude_text`, `claude_image`, `web_search` or
  `user`. The food chat, the My Foods session and seeding (SC-17) all use it. *(test)*
- PK-02 **Known fields are fixed.** A field from the scan, a barcode in a photo, the
  catalog, a saved food, or typed by me is never asked for again, and Claude is not
  asked to read it again. Claude gets these fields as fixed facts and is asked only for
  the missing ones. If Claude returns a different value for a fixed field, the app keeps
  the fixed value and shows the difference with the spec 13 comparison; it never
  overwrites silently. *(test)*
- PK-03 **Two levels of complete, computed by the app, not by Claude.**
  - Complete to save: name, brand, pack size, a reference portion, and kcal, protein,
    carbohydrate and fat (spec 13 packaged rules, SK-16). The barcode is optional.
  - Complete to share: complete to save, plus a valid barcode (BC-02), the per-100
    basis, and the four required nutrients per 100 read from the label (`ocr_rules`,
    `claude_text` or `claude_image`), not estimated and not typed over (SC-01, SC-09).
  *(test)*

## Food chat

- PK-04 **Barcode from photos.** Every photo staged in the food chat runs on-device barcode
  recognition (ML Kit, the BC-02 formats) beside the LR-01 text recognition, before
  anything is sent. Nothing leaves the phone for this step. Exactly one distinct valid
  code across the turn's photos becomes that turn's barcode (`photo_barcode`). Several
  distinct codes are not linked automatically. Digits printed under the bars and
  read by OCR never replace a decoded barcode. *(test)*
- PK-05 **Known product first.** Before the turn goes to Claude, the app looks up the
  turn's barcode as SC-04 steps 1 and 2: My Foods, then the Ahaarly catalog. On a hit,
  Claude gets that product's saved or approved values as fixed product context, in the
  same form as the saved-food block, and the label photos are not read or sent unless my
  text asks about the label itself. On a miss, or when the catalog cannot be reached,
  label reading continues as spec 28 says; the catalog check is repeated before any
  sharing (PK-17). *(test)*
- PK-06 **Label block in the proposal.** Each `propose_food_entries` item gains an
  optional nullable `label` object, hand-written JSON in the spec 22 style: `name`,
  `brand`, `pack_size`, `serving_size`, `basis` (`g` or `ml`), `per_100` (nutrient key to
  amount), `ingredients` and `fssai`. Claude fills only what the label or pack shows and
  leaves the rest null (omitted fields decode as null); it never estimates into this block.
  To stay within CL-05c and SK-24, the strict wire schema represents `per_100` as an array
  of unique `{nutrient, amount}` pairs, converted to a map by the app. Unreadable inner
  fields are optional rather than nullable on the wire. The validator rejects a
  block whose per-100 values do not scale to the item's eaten values within rounding, or
  that contradicts a fixed field (PK-02), with an SK-02 error for Claude. Only items with
  a valid label block count as read from a label. This changes the tool schema, so
  `PROMPT_VERSION` is bumped (CL-18). *(test)*
- PK-06a **The app does the label arithmetic** (built 2026-12-31, live check passed 2026-12-31; amends PK-06's scaling check).
  For each nutrient in `per_100` that can be scaled to the eaten amount, the app compares Claude's
  eaten value with label value x amount. Within 10%, or within 1 kcal or 0.5 of the nutrient's unit
  when that is larger (**Default**), it accepts the item and uses the label's own scaled value. A
  bigger difference is still an SK-02 error, because the amount or the label was misread. A nutrient
  on the label that Claude left out of the item is filled from the label the same way. Every other
  PK-06 check is unchanged. *(Why: a partly visible panel with 15 values was refused three times,
  most likely over a rounding slip.)* *(test: a slip, just inside and outside each limit, a missing
  nutrient, a zero, a wrong amount)*
- PK-07 **Say what will happen, do not ask.** Under a label-read item the proposal card
  shows one quiet line for after **Confirm**: "Will be saved to My Foods", "Will be saved
  to My Foods and shared with Ahaarly", "Already in My Foods", or "To save it, add: brand,
  pack size" with **Add details**. A **Don't save** text action on the line skips saving
  for this item only. No dialog and no question per item. *(test)*
- PK-08 **Save on confirm.** When I confirm (CF-11) an item whose capture is complete to
  save, the app saves it to My Foods in the same database transaction as the log entry
  and links the entry to it. A discarded or unconfirmed proposal saves nothing. The saved
  food takes name, brand, pack size and barcode from the capture, a reference portion as
  MF-13 (the printed serving when there is one, otherwise `1 pack` with its weight or
  volume, otherwise `100 g` or `100 ml`), nutrients scaled from the per-100 values, and
  `label_photo` provenance with how it was read (SC-16, LR-10). No AI call is made. The
  receipt shows "Saved to My Foods" with **View** and **Undo**, in the shared
  outcome card (OC-01..07), not a separate confirmation. **Undo** deletes the saved
  food when nothing else links to it and unlinks the entry; the logged entry and Health
  Connect are never changed. *(test)*
- PK-09 **Already in My Foods.** Match by barcode first, then by the local product identity
  (normalized name, brand and pack size, as SC-19). On a match no second food is created
  and the entry links to the saved one. When the label's per-100 values match the saved
  food within rounding, nothing else happens. When they differ, the saved food stays as
  it is, the entry keeps the label values (what I ate), and the receipt offers **Update
  saved food**, which opens the spec 13 comparison. A saved food matched by
  identity that has no barcode gets the turn's barcode attached when its values match,
  and otherwise through the same **Update saved food**. *(test)*
- PK-10 **Incomplete: ask only for the gaps.** A capture that is not complete to save never
  blocks logging. The receipt shows **Save to My Foods** with the missing fields named
  ("Add brand and pack size to save"). It opens the food editor, not a new AI session,
  prefilled from the capture, with the missing fields first and highlighted and the
  known fields shown as read, each still editable. A missing barcode offers **Scan
  barcode** (needed only for sharing). Unreadable nutrients offer **Photograph the
  label**, which reads only those fields (PK-02). A missing name offers **Photograph the
  front** or typing. For label-read packaged items this replaces MF-11 and MF-12; those
  stay for dishes, loose foods and entries with no label block. *(test)*
- PK-11 **Edits in review.** Changing the amount eaten, meal or time keeps the label
  provenance. Changing the name, brand, pack size or a nutrient in the review saves the
  food as `manual` (SC-16): it is still saved to My Foods but never shared. *(test)*

## My Foods

- PK-12 **Scan first, then only what is missing.** After **Barcode** and a catalog miss
  (SC-04), **Photograph the label** opens a capture session seeded with the scanned code
  as a fixed `scan` field and the fact that the catalog has no row for it. Claude never
  asks for the barcode, and the app sets the `draft_my_food` barcode itself, ignoring any
  value Claude returns. **Add food** without a barcode uses the same session with the
  barcode as an optional gap. *(test)*
- PK-13 **Capture order.**
  1. The staged photos run barcode recognition (an SC-18 check against the scanned code)
     and the spec 28 rules (LR-03, LR-04).
  2. The app computes the gaps (PK-03).
  3. With gaps and AI access, Claude gets the known fields, the OCR text and the photos that
     may hold a gap (LR-12, LR-13), and is asked only for the gaps.
  4. If a gap is still open, the photos that went as text only are sent once, by Claude's
     request (LR-08) or by the app (LR-14).
  5. Gaps still left are asked of me (PK-14).
  As soon as the capture is complete to save, the editor opens with the values; there is
  no further chat turn. *(test)*
- PK-14 **One question at a time.** The session asks for one gap at a time, the most
  blocking first: per-100 nutrients, then name, then brand, then pack size, then barcode.
  Each question offers the quickest answer: a specific photo ("Photograph the nutrition
  table", "Photograph the front"), `ask_choice` when the answers are few (per 100 g or per
  100 ml, which of two columns, SK-41), or a typed field. A question never asks for
  something a photo already sent shows, unless that photo was read and the field was not
  found. No gap is asked until Claude has seen every photo of the message that may hold it, as a
  photo (LR-12, LR-14); the exceptions are the local editor of LR-05 and a second look that
  could not be made (LR-14, LR-16). The draft card shows a short checklist of the fields with a Material Symbols
  check or gap icon each, so I can see what is done. While a message is worked on, the same
  checklist shows live progress and no question (LR-18). *(test: gap order, no repeated
  question, and no question for the name while a text-only photo is unreleased)*
- PK-15 Something I type in the session ("it's the 500 ml pack") fills its field as `user`
  and is fixed from then on (PK-02).
- PK-16 **Re-check catalog** (BC-03) and seeding (SC-17) use the same capture and gap
  order; seeding still skips the portion sheet and does not save to My Foods.

## Sharing

- PK-17 **Automatic contribution.** With **Share new products with Ahaarly** on (SC-08,
  on by default), a product saved by PK-08, PK-10 or PK-13 whose capture is complete to
  share is sent as an SC-07 draft after it is saved, without a question per item, when
  the catalog still has no approved row for its barcode. The draft records
  `capture`: `chat`, `my_foods` or `seeding`. It holds product data only (SC-07):
  never a photo, the amount, the time, the meal or my notes. Web search results (SC-06)
  are still shared only after their explicit review. A barcode from a photo that differs
  from the scanned one blocks sharing as SC-18 says. *(test)*
- PK-17a **Sharing is automatic; the Settings switch is the only control.** Operator
  decision 2026-12-17: a manual "submit" step would reach about one user in ten, while
  an automatic one with an off switch reaches most. With **Share new products with
  Ahaarly** on and signed in (PK-18, no first-share note), nothing asks the user
  to submit. Three gaps closed:
  1. **Local OCR reads are eligible** (My Foods and food chat, not seeding): `ocr_rules`
     joins `claude_text` and `claude_image` in PK-17, with every existing check kept
     (complete product facts, brand, pack quantity, energy consistency, barcode match
     SC-18, no typed nutrition). The draft records `labelReader: ocr_rules` (LR-10) so
     operator review sees the path. This replaces the rule "local OCR-rule-read products
     are never shared" (spec 28), because every draft is reviewed in `/admin` before anyone
     sees it (SC-10) and the pending LR-10 calibration is a review-quality concern, not a
     reason to withhold data. Seeding (SC-17) stays Claude-read only.
  2. **Saved foods are shared without a button, once.** When My Foods opens, a one-time
     sweep per account (recorded in settings) queues every food already saved from a label
     with a barcode, complete facts (`CaptureQuestions.complete`) and no catalog receipt,
     provided the switch is on, the user is signed in and the note has been answered (until
     then the sweep waits and retries on the next open). A food with an existing receipt
     is skipped. The sweep never repeats for the same account: foods saved later decide at
     capture time, so a capture blocked by SC-18 or an identity check is not shared by a
     later sweep. The draft carries no reader or capture (unknown for old foods), as for
     the former reviewed path.
  3. **No confirmation dialog.** The food detail "Shared catalog" row is a status line
     ("Shared with Ahaarly", "Waiting to send", "Already in the catalog", "Not shared:
     ..." with the reason). The only action is **Retry** for a failed send, one tap, no
     dialog. With the switch off it says "Sharing is off in Settings".
  4. **Labels corrected by Claude after OCR are eligible.** A label first read locally and
     then completed or corrected in the My Foods chat is shared like any complete label;
     its recorded reader is the Claude path that supplied the final values.
  5. **A barcode added later shares too.** When a barcode is attached to a saved label food
     (SC-19) and the food is complete, it is queued at once, with the same conditions as
     item 2.
  What still needs a person: foods with no barcode, missing or incomplete facts, nutrition
  the user typed rather than read from a label (unverifiable), and web search results
  (SC-06), which stay explicit because the source is a page, not the pack.
  Product data only (SC-07): never photos, amount, time, meal or notes. Terms impact: the
  privacy page's sharing paragraph says products already saved are included, and that the
  reading method is `on-device` or AI; clause 13 is unchanged (it already covers
  contributions). Terms review before the next tag (TM gate) applies. *(test)*
- PK-17b **Every label food with a barcode is shared; the status is one small line.**
  Approved 2026-12-18 (operator: "share everything that has a barcode or enough decent
  information... it's going into draft, you're going to review yourself"). Every draft is
  reviewed in `/admin` (SC-10), so the app no longer withholds a label product because a
  detail is missing; it sends what it has and review fills or rejects the rest.
  1. **What is enough.** A saved label food (any reader, chat or My Foods) is shared when it
     has a valid barcode, a name, a per-100 g or ml basis and the four values the catalog
     itself requires (energy, protein, carbohydrate, fat) with energy consistent with the
     macros, the same checks the server applies. Brand, pack size and every other label
     nutrient are sent when known and are no longer required. The PK-17 SC-18 barcode
     mismatch and identity checks at capture still block, and seeding (SC-17) still needs
     the complete capture of `seedReady`.
  2. **Saved foods get one more sweep.** The PK-17a sweep runs once more per account under
     the wider rule, so foods it skipped for a missing brand or pack size are queued. It
     cannot tell which old captures were blocked by SC-18; such a draft carries
     `barcodeMatch: not_seen` and no reader, so review treats it as unverified.
  3. **Still not shared**, each for a reason the catalog or the operator set: no barcode
     (the catalog is keyed by barcode, PK-Q7), nutrition typed or estimated rather than read
     from a label (the catalog has no source for it yet, PK-Q6), a missing one of the four
     required values, and cited web results until reviewed (SC-06).
  4. **The status is one small line at the bottom.** On the food detail the "Shared catalog"
     heading, paragraph and button are replaced by one muted `labelMedium` line with the
     share icon, below the nutrition label, shown only for a food with a barcode: "Shared
     with Ahaarly", "Sending to Ahaarly", "Already in the Ahaarly catalog", "Not shared:
     sharing is off or you're signed out", "Daily sharing limit reached, it retries later",
     "Not shared: the catalog couldn't accept these values", "Not shared: typed or estimated
     nutrition", "Not shared: needs energy, protein, carbs and fat" and "Not sent yet". A
     small **Retry** sits on the same line only for a send that failed or expired, and
     **Send now** only for an eligible food with no send yet. In the chat receipt the share
     status stays the last muted line of the product row.
  Terms impact: none to the Terms. The privacy pages already say eligible label products
  are sent with barcode, name, brand, pack size and label nutrition; brand and pack size
  are now sent when known, which that sentence covers. Architecture: no change (same
  outbox, worker and endpoint). *(test)*
- PK-18 **Sharing is silent, with no first-share note (changed 2026-12-20, RV-Q2).** The one-time
  OK / Turn off note is removed. With **Share new products with Ahaarly** on and the user
  signed in, every eligible save is queued to the outbox at once, on every save path: the label
  saves of PK-17, the cited-web saves of spec 15 LT-12a and the two direct enqueue sites in the
  day view model. Nothing is skipped or held for an answer, so no first draft is lost. The
  receipt line says "Shared with Ahaarly" and stays on the product card; Settings holds the
  switch (PK-19). With the switch off, or signed out, nothing is queued or sent. The
  `catalogSharingNoticeSeen` preference and the consent branch of the share decision are
  removed. On update, a draft still waiting for consent is sent if sharing is on and deleted
  if it is off; a user who had turned sharing off stays off. *(test: first save is queued and
  sent; switch off queues nothing; a waiting draft on update is sent, or deleted when off)*
- PK-19 **Settings.** Settings has **Save packaged foods to My Foods**, on by default, which controls PK-08 and PK-09 (with it off, the receipt offers PK-10's **Save
  to My Foods** instead). The SC-08 switch keeps its name with the subtitle "Barcodes
  and product details. No photos or food log." (37 UC-36; what is sent is set out on the
  privacy pages, PK-20). *(test)*
- PK-20 **Privacy.** The site and in-app privacy pages (RL-16) say that barcodes found in
  chat photos are looked up in the Ahaarly catalog, that a packaged food read from its
  label is saved to My Foods automatically, that a new product's data, including one found through a web search in chat (spec 15
  LT-12a), is shared for review automatically when sharing is on, and how to turn each off.

## Recovery and learning (planned)

RSI-04..06, RSI-11 ([spec 33](33-ai-continuous-improvement.md)): retain known packaged identity, label values and portion; resolve only gaps and retry within skill budget. Reconcile uncertain saves first; confirmed log/My Foods/catalog draft side effects remain idempotent. Synthetic tests: packaged cheese spread in a meal, ambiguous size/product, incomplete label, lost save response. Backend failures become engineering defects, not permission to invent nutrition or bypass PK/SC review.

RSI-17..20 ([spec 33](33-ai-continuous-improvement.md)): evaluate guarded reuse for already resolved barcode/product/portion facts and deterministic scaling; require fresh source/target/receipt checks and revert to normal chat on ambiguity, changed quantity or stale data. No substitution for confirmation, catalog sharing or writes.

## Release checks

- In the food chat, send the nutrition table, front and barcode of a pack that is not in
  the catalog. Confirm the log: the food is saved once with its barcode and shared once,
  and no barcode nudge or second AI session appears.
- Send the same pack again: the barcode finds the saved food, the label is not read
  again, and no duplicate is created.
- Send only the nutrition table: the receipt asks only for the missing fields, and
  **Scan barcode** is offered only for sharing.
- In My Foods, scan an unknown barcode and photograph only the back: the session asks for
  the name and nothing else, and never asks for the barcode.
- Edit a nutrient in the review: the food is saved as `manual` and is not shared.

## Interaction polish integration (planned)

LK-20..25 (spec 30): show capture/session progress in the existing element, ask only for missing facts and preserve typed/verified values through retry, use reachable scan/photo/manual controls and a single next step, keep nutrition uncertainty and source visible, stage review focus and confirm only successful persistence. Do not treat OCR/catalog match as saved or shared. Preview cancellation, no match, incomplete label, error, retry and confirmed save.

Button microinteractions (LK-26..32): keep existing capture choices, show blocked/invalid field reasons and scoped recovery, retain verified fields, distinguish lookup/OCR/draft from save. Optional photo-overlay translucency or image-to-preview transition is prototype-only with opaque fallback/contrast and no sensitive-content blur; retain existing capture/review routes.

BC-05 / LK-27 portion review follow-up: retain the existing scanned/saved product and portion inputs while explaining invalid quantity, time, date or missing product details; reject scaled nutrition outside supported limits before opening the existing review. No catalog sharing or local logging before confirmation. CI and device acceptance pending.

RSI-04/06 / PK-04 Day Chat: explicit local clarification for detected conflicting codes, multiple unresolved label panels or conflicting accepted label facts before a proposal request. The draft remains attached and editable; the user selects the intended product by removing unrelated photos and sending separate turns. Persisted ambiguous retries require changed evidence. No automatic multi-product linking, new catalog authority, or new provider call. CI/device acceptance pending.

PK-19 preview: the Settings switch sets the default Save to My Foods choice on the packaged portion sheet. Existing saved identities do not offer duplicate saving. Explicit selection overrides the preference. The combined receipt's later save action and real label completeness/automatic sharing still require Android acceptance; browser fixture is not a full capture engine.

RSI-04/06 explicit Day Chat product-photo selection: local ambiguity now exposes conservative alternatives with the actual Android attachment thumbnails. Group only photos sharing one canonical decoded GTIN and nonconflicting accepted label evidence; split conflicting panels, keep unidentified recognized labels separate, exclude mixed-barcode photos and leave ordinary unassigned photos out of suggestions. An unlinked label and another photo's decoded barcode also require clarification (not in a My Foods capture session from 2027-01-02, LR-17). Selecting a group explicitly removes the other staged photos, keeps the message unchanged and requires a fresh Send (and existing review/confirmation); no inference, automatic provider call, catalog write or save. Cancel retains the entire draft. Selection is bound to the exact chat and draft, and stale choices are rejected. Browser uses synthetic known-product fixtures and inline choices; tests cover conservative grouping and draft retention. CI/device acceptance pending. Arbitrary multi-product association within one image, multiple independent proposals in one turn and unreadable identities remain open; My Foods continues its existing single-product guard.

RSI-04/06 / PK-04 multi-product evidence retention (implementation refinement): selecting a conservative product-photo group moves only its photographs into the active composer and retains every other staged photo (including unassigned/mixed images) in a separate local remainder for that chat. No automatic cross-product associations, no automatic send or save. Show the remaining count and a Restore remaining photos action; restoring combines only locally staged evidence and requires another explicit choice if ambiguous. Keep the original text editable for the selected group and warn to check it; never copy that text to subsequent products. After the selected turn is durably started or local review created, move the remaining photos to a fresh, empty-text composer, for another explicit choice/Send. Failed or cancelled pre-commit work leaves both sets available; keep remaining filenames in the existing local draft store, prune only photos not referenced by either set, and keep the existing combined attachment limit. No new catalog write authority or provider request; existing single-product validation, confirmation and deduplication remain authoritative. Browser fixture must model selection, restoration and progression. Native multi-proposal single-turn generation, grouping multiple products within one image, and My Foods multi-product editing remain outside this slice; no inference from photo order or missing identifiers. *(test: retained groups, stale choices, local draft restart, no text duplication and independent confirmation)*

RSI-04/06 / PK-01/02/04 shared photo-identity recovery slice: Day Chat and My Foods (including scan-first/recheck/seeding) use the same local attachment-level ambiguity check (except one table photo plus a separate barcode photo in a capture session, LR-17), with the My Foods fixed-barcode check taking precedence. Independently readable conflicting per-100 panels within one OCR transcript, including an alternate local recognizer transcript, require a new isolated photograph; incomplete/multi-column OCR without independent contradictory panels retains ordinary LR fallback. An internally conflicting photo is never offered as a single-product choice, even when its decoded barcode matches another attachment. Fresh blocked sends preserve text, photos and reviewed facts before provider I/O; persisted ambiguous My Foods turns are marked non-retryable using the existing ambiguity reason, requiring changed evidence. Catalog contribution review rechecks retained local photo evidence before the existing barcode, consent and provenance gates. No automatic within-image association, crop inference, new telemetry, nutrition write, share, or permission. Regression fixtures cover conflicting/identical/partial panels, isolated choices, fixed scan targets and cross-route gate parity; Android CI and real-device/OCR acceptance pending. Undetected/unreadable identities, multi-item proposals in one turn and physical evidence recovery remain open.

RSI-04/06 / PK-06 **Proposal-level evidence isolation (approved continuation).** The current attachment pipeline establishes at most one pack identity, not independently associated label evidence for several proposal rows. Before resolving any proposed rows or save actions, reject a response containing more than one non-null label block with the typed `ambiguous_product` issue. The existing bounded correction path must request clarification or a separately reviewed product rather than assign the same turn's evidence to several packs. Ordinary multi-food meals and a single label-bearing row alongside ordinary foods keep their existing behavior; label facts, portion validation and catalog/confirmation gates remain unchanged. No new tool schema, automatic association, mutation, or learning activation. *(test: zero, one and multiple label blocks, including identical blocks and mixed labeled/unlabeled rows)*

### Independent evidence association — sequential review (RSI-04/06, PK-01–06)

When ambiguous photos are split, move the original multi-product instruction into a locally retained, read-only reference. The active product starts with blank text: the user supplies its own amount/details explicitly. Neither the reference nor deferred photographs are sent to the model or used to authorize catalog contributions. Show the reference and deferred count; preserve them across restart and carry them into the next isolated review. Restoring photographs never silently restores mixed portion text. In My Foods, permit explicit product selection for a fresh capture, or for a fixed barcode only when the selected group has that decoded identity; never change an existing product target. A saved product's remaining photographs become a fresh independent session after a confirmed/reconciled save, with no inherited barcode, product facts, turns, portion or catalog authority. Persist this transition before removing the reviewed-save receipt; retry cleanup idempotently. Mixed/conflicting individual photos remain ineligible and require retake. Ordinary single-product paths, local confirmation and SC-07/LR-10 sharing policy remain unchanged. No automatic multi-product save or optimization.

Sequential review implementation: Android and browser now retain original mixed instructions as read-only local reference, start selected products with blank active text, constrain fixed-barcode choices, and preserve deferred evidence in a clean successor session after a confirmed My Foods save. A proposed label is rejected before packaged-save creation if its selected saved product has a different decoded barcode or it contradicts readable active-photo basis/nutrition. Android draft persistence and successor regressions passed (49708602221, 49708608761, 49708617628); preview interaction regressions passed (49710088927 public guard). Final Android active-panel validation CI and browser visual smoke pending. This supersedes earlier statements about retaining mixed text in the active composer and My Foods having no isolation recovery. Native multi-product proposals in one provider turn, physical-device/OCR acceptance, within-image segmentation and unobservable identity remain open.
