# 28 Label reading: OCR first, Claude as fallback

Status: Approved 2026-12-09. Agreed in discussion; the thresholds in LR-04 are tuned with
the measurement in LR-10 before release. Built in My Foods (LR-01 to LR-09) with a
provisional LR-04 tolerance. Food chat LR-01..09 includes local explicit single-label
logging, per-photo OCR text-first routing and one-shot original-photo fallback
(CI/device and live Claude acceptance pending). Clear single labels support a local catalog-prefilled identity/amount editor with LK-27 field-specific review feedback (CI/device acceptance pending); LR-10 three-path debug evaluation harness implemented (CI pending); real 50-pack calibration remains planned. Local OCR-rule-read products are shared automatically for review
from 2026-12-17 (31 PK-17a, operator decision) because every draft is reviewed before it is
visible; they remain excluded from seeding until calibration is done.

Photos of nutrition labels carry printed text, so the phone can read them without AI. The
app reads the label with on-device OCR, accepts the result when fixed rules find enough
in it, and otherwise sends Claude the OCR text instead of the photo. Claude decides
whether the text is enough; only when it is not does the app send the photo. Rules never
have the final say on a doubtful label: Claude is always the fallback.

Applies wherever a photo is sent to read a label: the food chat ([05](05-day-chat.md),
[14](14-chat-interaction.md)), the My Foods chat ([13](13-my-foods.md)), and catalog
capture and seeding ([27](27-shared-food-catalog.md) SC-06, SC-17). It governs where it
overlaps photo routing in [06](06-claude.md) (MR-03) and QE-07 in spec 14. Meal photos
are unchanged: they go to Claude as photos.

## Recognising a label

- LR-01 Every photo staged for sending runs through on-device text recognition (ML Kit,
  Latin and Devanagari scripts) before anything is sent. Nothing leaves the phone for
  this step. Check the current ML Kit artifacts and versions when building; do not pin
  from memory. The same pass runs on-device barcode recognition (spec 31, PK-04).
  *(test: on fixture text)*
- LR-02 A photo counts as a label when its text contains a nutrition table: an energy line
  (energy, kcal, kJ, calories, urja) and at least two of protein, carbohydrate, fat,
  sugar or sodium, with numbers. Other photos are meal photos and follow MR-03 unchanged.
  The words live in `QuickEntryVocabulary` (QE-02) or a sibling catalog in `core/`, with
  tests. *(test)*

## Step 1: rules

- LR-03 A pure-Kotlin parser in `core/` reads from the OCR text: the per-100 g or per-100 mL
  column (and the serving column and serving size when printed), energy, protein,
  carbohydrate, total and added sugar, fat, saturated and trans fat, sodium, fibre, the
  ingredients text after "Ingredients", the FSSAI licence number, and any barcode digits.
  kJ converts to kcal. Nutrients use `NutrientCatalog` keys and units. *(test)*
- LR-04 The rules accept their reading only when all of these hold:
  - the per-100 column is identified without doubt (or the label prints only one column
    and says it is per 100 g or 100 mL);
  - energy, protein, carbohydrate and fat are all found;
  - energy is within a tolerance of 4 x protein + 4 x carbohydrate + 9 x fat (the
    tolerance is set by LR-10);
  - every value passes `NutrientCatalog` range checks.
  Anything else goes to step 2. A partial reading is never used on its own. *(test)*
- LR-05 An accepted reading opens the usual review (CF-11) or food editor, marked **Read
  from label**. The product name is not taken from OCR: the editor pre-fills it from the
  barcode's catalog row when there is one, and otherwise asks me to type or confirm it.
  No Claude call is made. *(test)*

## Step 2: OCR text to Claude

- LR-06 When the rules do not accept the reading and a key is saved, the app sends Claude
  the OCR text, not the photo, in the user turn: a plain marker that it is OCR text from a
  food label photo, the text itself (line order kept), and what the rules did find. The
  photo stays on the phone. This turn is a text turn and uses the fast tier (MR-03).
  Withholding applies only to this turn's photos: photos already sent in earlier turns of
  the same session stay in the request, which is append-only (spec 14).
  *(test: request contains no image block)*
- LR-07 Claude reads the OCR text into the usual proposal or My Foods draft. If the text is
  not enough (garbled, columns unclear, values missing), Claude calls a new
  `request_label_photo` tool with a short reason instead of guessing. Its schema is
  hand-written JSON in the spec 22 style, with one required string field `reason`. *(test)*

## Step 3: the photo

- LR-08 On `request_label_photo` the app appends a new user turn with the original photo
  and sends it on the deep tier (MR-03; on the fast tier from 2026-12-31, MR-10, MR-12), as photos are sent today. Stored turns stay
  append-only (spec 14). The photo is sent at most once per label; Claude cannot request
  it again for the same photo. *(test)*

## Without a key, and recording the path

- LR-09 Without a key, step 1 still runs: an accepted reading works as above. When the
  rules do not accept it, the app says that this label needs AI, keeps the photo staged,
  and offers **Set up AI** (ST-17). QE-07 no longer applies to label photos that the
  rules can read. *(test)*
- LR-10 Each usage row and draft records how the label was read: `ocr_rules`,
  `claude_text` or `claude_image` (MR-08, SC-07), so cost and accuracy per path can be
  measured. Before release, run the first 50 seeding products (SC-17) through all three
  paths (a debug build can force each path), compare the values with the printed label, and set the LR-04 tolerance and
  column rules from the result. Record the outcome in `decisions.md`.

## Learning from label-reading failures (planned)

RSI-06, RSI-11..12 ([spec 33](33-ai-continuous-improvement.md)): reuse LR-10 path/error categories and synthetic or appropriately licensed label fixtures to evaluate parsing, unit and image-routing improvements. Retain known fields, ask only for gaps. No raw user photos/OCR text in learning telemetry or automatic threshold/routing/nutrition changes. LR-10 calibration and sharing gates stay.

## Food chat incremental implementation

A single staged photo is checked with the existing bundled reader before checking the AI key.
An accepted table plus a narrow explicit user request (e.g. `log 25 g of Example snack`)
can create the existing local review with the matching mass/volume basis, scaled known
nutrients and the “Read from label” note. Product identity is supplied by the user,
not OCR; saved-food matches, ambiguous requests, uncertain labels and multiple photos
retain existing routes. The original photo is retained locally but not hydrated in
later provider requests; no packaged catalog-share action is produced. No model call
or Health Connect write occurs before review. LR-06..08 now withhold recognized label photos independently of mixed meal photos,
persist OCR text and the withheld decision before provider I/O, use the fast tier
when no new non-label images remain and expose an app-validated non-strict photo
request tool only in OCR conversations. A valid request reserves the one-shot
fallback before remote I/O, appends a hidden original-photo user turn on the fast (MR-10; until 2026-12-31 the deep)
tier, and retains the original OCR turn on replay. If interrupted after reservation,
retry keeps OCR-only and asks for missing facts or a new photo rather than silently
releasing the original again. Packaged drafts record Claude text/image provenance;
local OCR-rule reviews never create a share action. For clear single labels with missing identity/quantity, the draft stays attached and
the user receives a local amount/name hint instead of an unnecessary AI request for
photo-only or simple Log this requests (also available without a key). Each completed
OCR provider call uses a label-text or label-image usage purpose without changing
MR-08 routing or the database schema. The local review marker identifies OCR-rule
reads without creating a fictional provider usage row. Mixed turns may include
unrelated photo costs. LR-05 local editor slice: a simple logging request or explicit amount-only request
with one accepted label opens an editable product name and consumed quantity form.
Only a uniquely decoded barcode is looked up in the approved catalog; an exact
usable match pre-fills the name, never the consumed amount or nutrition. Offline,
no match or no barcode leaves identity blank. Existing saved-food conflicts keep
their existing path. Confirming the form creates the existing local nutrition
proposal, not a saved food, Health Connect write, provider call or catalog share.
Cancel leaves the draft photo attached. The preview uses a synthetic fixture;
CI, real device acceptance and LR-10 real-pack calibration remain pending.

## LR-10 operator calibration procedure (debug only)

Use a disposable debug/emulator install, not a personal production device. Prepare the first 50 distinct seeding packs in their original sequence, with rights to send the pack photos to Claude. Transcribe and independently verify each printed per-100 table before running; never use model output as truth. In the target app's private files directory create `lr10-calibration/` and put `manifest.json`, the 50 normalized JPEGs (each ≤4 MB, no personal metadata), and a temporary `provider.key` for the explicitly approved paid test. Manifest is a JSON array, with entries shaped as:

```json
{"id":"fixture-01","barcode":"04006381333931","photo":"fixture-01.jpg","basis":"ml","printed":{"kcal":60,"protein_g":3,"carbs_g":8,"fat_g":2,"sodium":50},"verified":true,"rounding":{}}
```

The example is synthetic. Use the catalog's units and include every printed supported nutrient, including explicit zeros; leave absent facts absent. Optional rounding tolerances must be independently justified per field, in the field's units (default exact apart from floating-point epsilon). Run `LabelCalibrationInstrumentedTest#compareFirst50SeedingPacks` with instrumentation argument `lr10=1`, e.g. `./gradlew :app:connectedSiteDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.piyushdoorwar.ahaarly.smoke.LabelCalibrationInstrumentedTest -Pandroid.testInstrumentationRunnerArguments.lr10=1`. This may make up to 100 paid provider attempts plus model discovery; standard CI skips it. No key or fixture files belong in git. Remove the temporary key and benchmark data after collecting the private `results.jsonl`. Existing results cannot be overwritten accidentally.

Each pack is read independently by the bundled OCR/rules, the fast model with only OCR text and the deep model with only the JPEG. No answers, truth values or earlier path outputs are shared between paths. No fallback within a measured path; refusals, missing text and invalid drafts count as unsuccessful reads. Result rows contain fixture ID, path, outcome, basis agreement, matched/missing/wrong/unverified nutrient keys, absolute errors, printed and read macro-energy residual, elapsed time and provider model/prompt/token usage. OCR has no provider usage. No raw image, OCR text, provider response or credential is written into results. This is a controlled one-shot extraction benchmark, not the full interactive correction workflow. Calculate accuracy with rejected reads included and review false acceptances, wrong columns and unit errors before proposing a threshold; use model-specific prices for cost. Record actual results and the approved LR-04 rule decision here and in decisions.md. No threshold or sharing gate changes until evidence is reviewed.

LK-27 follow-up: the local label review uses the same validation as repository dispatch to explain missing/invalid identity, invalid consumed amount, unavailable label or out-of-range scaled nutrition. The disabled Review nutrition action exposes the reason; corrected input remains in place. Preview and unit regression coverage added; CI and device/browser acceptance pending.
