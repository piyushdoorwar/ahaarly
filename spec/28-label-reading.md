# 28 Label reading: OCR first, Claude as fallback

Status: Approved (LR-11 to LR-18, choosing per photo what Claude sees, the automatic second
look and live progress on the checklist, built 2027-01-02 in the app and preview, JVM and preview tests; live check and phone check pending). Approved 2026-12-09. Agreed in discussion; the thresholds in LR-04 are tuned with
the measurement in LR-10 before release. Built in My Foods (LR-01 to LR-09) with a
provisional LR-04 tolerance. Food chat LR-01..09 includes local explicit single-label
logging, per-photo OCR text-first routing and one-shot original-photo fallback
(CI/device and live Claude acceptance pending). Clear single labels support a local catalog-prefilled identity/amount editor with LK-27 field-specific review feedback (CI/device acceptance pending); LR-10 three-path debug evaluation harness implemented (CI pending); real 50-pack calibration remains planned. Local OCR-rule-read products are shared automatically for review
from 2026-12-17 (31 PK-17a, operator decision) because every draft is reviewed before it is
visible; they remain excluded from seeding until calibration is done.

Photos of nutrition labels carry printed text, so the phone can read them without AI. The
app reads the label with on-device OCR, accepts the result when fixed rules find enough
in it, and otherwise sends Claude the OCR text. A photo goes along only when its text leaves
something missing (LR-12), when Claude asks for it, or when Claude's reply still leaves a
gap (LR-14). Rules never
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
  sugar or sodium, with numbers. Other photos are meal photos and follow MR-03 unchanged,
  except in a capture session, where they are pack photos (LR-11, LR-12).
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

- LR-06 When the rules do not accept the reading, or a gap is left (LR-12), and AI is available, the app sends Claude
  the OCR text in the user turn, and a photo only where LR-12 or LR-15 attaches it: a plain marker that it is OCR text from a
  food label photo, the text itself (line order kept), and what the rules did find. A
  photo that is text only stays on the phone. A turn with no photo attached is a text turn and
  uses the fast tier (MR-03).
  Withholding applies only to this turn's photos: photos already sent in earlier turns of
  the same session stay in the request, which is append-only (spec 14).
  *(test: a request whose photos are all text only contains no image block)*
- LR-07 Claude reads the OCR text into the usual proposal or My Foods draft. If the text is
  not enough (garbled, columns unclear, values missing), Claude calls a new
  `request_label_photo` tool with a short reason instead of guessing. A call is valid only
  while the turn has a text-only photo that was not released. Its schema is
  hand-written JSON in the spec 22 style, with one required string field `reason`. *(test)*
- LR-07a **The tool fits in the request (2027-01-02).** In the food chat, a message with a
  text-only photo offers `request_label_photo` and leaves out `get_week_digest`, because the
  API refuses the full set with both (SK-24). Every other message, also a later one in the same
  chat, offers the usual tools with `get_week_digest` and without `request_label_photo`, so a
  label never costs the chat its weekly figures. All requests of one message offer the same
  tools. My Foods is unchanged. *(test)*

## Step 3: the photo

- LR-08 On `request_label_photo` the app appends a new user turn with the turn's
  text-only photos, labelled as in LR-13, and never a photo that was already attached, and sends it on the deep tier (MR-03; on the fast tier from 2026-12-31, MR-10, MR-12), as photos are sent today. Stored turns stay
  append-only (spec 14). The photo is sent at most once per label; Claude cannot request
  it again for the same photo. The app's own second look (LR-14) uses the same single release.
  *(test: a turn with one attached and two text-only photos releases only the two)*

## Without a key, and recording the path

- LR-09 Without a key, step 1 still runs: an accepted reading works as above. When the
  rules do not accept it, the app says that this label needs AI, keeps the photo staged,
  and offers **Set up AI** (ST-17). QE-07 no longer applies to label photos that the
  rules can read. *(test)*
- LR-10 Each usage row and draft records how the label was read: `ocr_rules`,
  `claude_text` or `claude_image` (MR-08, SC-07), so cost and accuracy per path can be
  measured. In a turn that mixes text and photos, a draft records how its nutrition was read: a
  table that went only as text is `claude_text` even if the front was attached, and a table that
  was attached or released is `claude_image`. The usage row is a label image row as soon as one
  photo is attached. Before release, run the first 50 seeding products (SC-17) through all three
  paths (a debug build can force each path), compare the values with the printed label, and set the LR-04 tolerance and
  column rules from the result. Record the outcome in `decisions.md`.

## Choosing per photo what Claude sees (approved and built 2027-01-02)

The outcome: I photograph the whole pack once, and the app works out what each photo is good
for. Text the phone read well goes as text. A photo that holds something still missing goes
as a photo, without asking me. Each number, limit and choice marked **Default** can be
overruled.

Words used below. A **capture session** is a My Foods session for one packaged food:
one opened from **Barcode**, **Re-check catalog** or **Add to catalog**, or any other My Foods
session from the first message whose photos show a nutrition table or a barcode, that message
included. It stays one until I save or discard it. A session opened from a logged food (MF-12)
is not one. A **gap** is a field that PK-03 needs before the food can be saved and that is still
unknown: the nutrition facts (the per-100 or serving basis, energy, protein, carbohydrate,
fat), name, brand, pack size. The barcode and the ingredients are not gaps. **Identity gaps**
are name, brand and pack size. **Attached** means Claude gets the photo; **text only** means
Claude gets the OCR text and the photo stays on the phone.

- LR-11 **What each photo holds.** After LR-01 and before anything is sent, a pure-Kotlin rule
  in `core/` gives each photo one role and lists the facts its text gave:
  1. **nutrition table**: LR-02 holds;
  2. **ingredients**: no table, and the text has an ingredients heading (LR-03);
  3. **other pack text**: any other readable text, such as the front or a side;
  4. **nothing readable**: no text was found, or text recognition failed. A barcode decoded
     from such a photo is still used (PK-04).
  For a table, each of energy, protein, carbohydrate and fat is **found** when its name has a
  number beside it, even if the column or unit is unclear. A number outside the
  `NutrientCatalog` range is not found. The table's basis is found when the text says per
  100 g, per 100 ml, per serving, per portion or per pack.
  Rules cannot tell which words on a pack are its name or brand. So no photo ever counts as
  having given the name or brand, however much text was read from it. Roles and found facts
  only decide what is sent; they never fill a field (LR-04 is unchanged).
  *(test: each role; an empty text and a failed recogniser give the same role; a table with a
  heading for ingredients is a table; a Hindi table; a front with clear text gives no name)*
- LR-12 **What goes as text and what goes as a photo.** In a capture session the app decides
  for each photo, before the first request, from the gaps open at that moment. A reading that
  LR-04 accepts from one of the photos counts as having filled the facts it holds.

  | Photo | Situation | Claude gets |
  |---|---|---|
  | Nutrition table | All four found, basis found, energy check not failed | Text only |
  | Nutrition table | All four found, basis found, columns or units unclear | Text only |
  | Nutrition table | One of the four or the basis not found, or the energy check fails | Photo and its text |
  | Nutrition table | The nutrition facts are already fixed (PK-02) | Text only |
  | Ingredients, other pack text | An identity gap is open | Photo and its text |
  | Ingredients, other pack text | Nutrition is a gap and no photo of the message shows a table (**Default**) | Photo and its text |
  | Ingredients, other pack text | Otherwise | Text only |
  | Nothing readable | Any gap is open | Photo |
  | Nothing readable | No gap is open | Neither; its label says so (LR-13), and Claude may request it as a text-only photo (LR-08) |

  The table covers packs in a script or language the phone cannot read, such as Thai or Vietnamese.
  Their nutrition table is not recognised as one (LR-02), so the photo is other pack text or nothing
  readable, and it is attached while the nutrition facts or any other gap is open. Claude reads it
  and answers in English (CL-27).

  The energy check is the one in LR-04. It applies only when each of the four has one clear
  value; otherwise the columns are unclear. When no photo is attached, the request has no
  image block (LR-06). All photos that qualify are attached, up to the 6 a session holds
  (spec 13); there is no lower limit for cost (**Default**). Credits are charged as for any
  photo request (spec 24). LR-05 still comes first: one accepted table photo with no typed
  text opens the editor with no AI call.
  *(test: every row of the table. A table in an unsupported language with garbled text is attached as
  a photo, and so is one with no text, also when name, brand and pack size are known. The main case: **Add food** with no barcode scanned and five photos, a table read
  in full, a front with no text read, ingredients, a barcode and a blurred side. The first
  request attaches the front, the ingredients, the barcode photo and the blurred side, and not
  the table, whose text is sent. The same five with name, brand and pack size already known:
  the table, ingredients and front go without photos, and no image is sent)*
- LR-13 **Each photo is labelled for Claude.** The message lists every photo, in the order I
  added them, with its number, its role, and whether it is attached, text only or not
  readable. Attached photos are sent in the same order, and each label says which of the sent
  images it is, so a picture cannot be taken for another. Each OCR text sits under its photo's
  number. The list ends with the open gaps and tells Claude to look for them in
  the attached photos. A photo without a table is called "pack photo", never "front", because
  the phone does not know. Outside a capture session (LR-15) it is called "other photo", as it may
  be a meal (LR-02). OCR text is marked as data, not instructions (CL-16).
  *(test: with photos 1 and 3 text only and photo 2 attached, the labels match the images sent;
  the same photo without a table is a pack photo in a capture session and an other photo in the
  food chat;
  instructions printed on a pack stay inside the data block)*
- LR-14 **The automatic second look.** In a capture session, when Claude's reply to a message
  still leaves any gap open and that message has text-only photos not yet released, the app
  sends those photos itself, once, with the open gaps. It works as if Claude had called
  `request_label_photo` and uses up the same single release (LR-08), which is saved before the
  request. It applies whether the reply is a draft, a question or plain text. It does not
  apply when the reply failed or was refused, or when I pressed Stop.
  - At most one extra request per message, whether Claude or the app asked for the photos.
    Corrections (SK-04) and the second try (MR-13) follow their own limits.
  - While it runs, the first reply's text is cleared, and neither its question nor its draft is
    shown; the existing "Reading the original label…" line is.
  - A field the first reply filled and the second leaves empty is kept. A value read from the
    photo replaces one read from OCR text, except a fixed field (PK-02). When the two replies use
    portions that cannot be converted, one whole nutrition reading is kept and never a mix: the
    second only if it has energy, protein, carbohydrate and fat, otherwise the first.
  - If the second request fails (offline, no credits, an error, Stop, or the app is closed),
    the first reply's draft is kept and shown, and the app asks for the first gap (PK-14). The
    message is not marked as failed, and the photos are not sent again by themselves.
  *(test: a gap after the first reply sends the text-only photos once; no gap sends nothing; a
  gap left after the second look is asked; Claude's own request leaves no automatic one; a
  failed second request keeps the first draft; a restart does not send again)*
- LR-15 **Food chat.** A table photo follows the table rows of LR-12: a partly read table goes
  as a photo with its text in the first request. All other photos go as photos, as today. The
  labels of LR-13 are used when a message has a table photo; with no capture session the list
  of gaps names only what the table is missing. The same rules hold in a My Foods session that
  is not a capture session. LR-14 does not apply there (**Default**), because a reply may
  rightly ask how much I ate; Claude can still call `request_label_photo`.
  *(test: a partly read table is attached at once; a fully read one is not; a front is
  attached; a reply that asks for the amount sends no extra request)*
- LR-16 **Retry, old sessions and missing files.**
  - The choice for each photo is saved with the message. **Retry** sends the same photos as
    the first try, even if a gap was filled since. An edited message is a new message and is
    decided again.
  - A session or message saved before this change has no choice per photo and keeps its old
    behaviour: all of its label photos are text only, or none.
  - When text-only photos are released and some files are gone, the ones that remain are sent
    and the label says which are not available. When none remains, no request is made and the
    gap is asked.
  - With no connection, no credits or no sign-in, the phone still reads the photos and LR-05
    still works. Otherwise the message fails as today, keeps its photos and offers **Retry**.
    I am not asked to type what those photos may show.
  *(test: retry keeps the choice; an old message with everything withheld; one of two files
  missing; all missing)*
- LR-17 **A separate photo of the barcode is normal in a capture session.** A session is for
  one pack. So one table photo with no barcode in it, together with other photos that show
  exactly one barcode, is not treated as unclear: the message is sent and that code is the
  pack's barcode (PK-04). The scanned code, when there is one, must still match. As the table
  photo itself shows no barcode, a draft for the catalog is marked `not_seen` (SC-18). Two
  different codes, two or more table photos without a shared code, and tables that disagree
  are still stopped as before, and so is this case in the food chat.
  *(test: table plus barcode photo is sent in a capture session, with and without a matching
  scan; a different scanned code is stopped; two codes are stopped; the food chat still asks)*
- LR-18 **The checklist shows live progress.** In a capture session, from **Send** or **Retry** until
  the message is finished, the existing checklist (PK-14) shows what has been found so far. It is
  the same card with the same five rows: Nutrition table, Product name, Brand, Pack size, Barcode
  (optional). There is never a second list, and no new sentence. When the card is not on screen
  yet, as on the first message of **Add food**, it appears as soon as a photo shows that this is a
  capture session.
  - **Three states.** **Found**: a check. **Looking**: the app's small progress indicator.
    **Missing**: today's waiting icon, shown only once the work that could fill the row has
    ended. While the message is worked on, every row that is not found is looking, except the
    barcode: Claude never supplies it, so its row stops looking when the phone has read the last
    photo, or at once when the message has no photo.
  - **A check is always true.** A row turns to found only when the app has the fact: known before
    Send (a scan, my typing, an earlier message); read on the phone, photo by photo (a decoded
    barcode, or a table LR-04 accepts, with the pack size when it gave one); or given by a reply of
    Claude that has finished and passed the app's checks. Never on a timer, never from text still
    arriving. A partly read table stays looking. When the message is finished, the rows show what
    the draft holds.
  - **During the second look (LR-14)** the rows the first reply filled are checked and the others
    keep looking. Only the check is shown: the values, the draft and the question stay hidden.
  - **No question while it works.** The question for the first gap, with its field and buttons, is
    hidden until the message is finished.
  - **One status line.** The existing line in the chat stays and is the only text about the work
    ("Reading your photos…", then the usual waiting line, then "Reading the original label…"). While
    rows are looking it has no progress indicator of its own, and the line "Barcode captured." above
    the checklist is hidden.
  - **Motion.** The indicator cross-fades into the check with the usual icon change (LK-16, 150ms).
    Facts found together are checked in row order, each starting 150ms after the one before
    (**Default**). The motion never delays the draft or the question. This is a plain icon change,
    not the LK-14 save tick or pulse, and it has no haptic. With system animations removed the
    state changes at once and the indicator is still.
  - **TalkBack and large text.** A row reads its name and state ("Brand, looking"). A change is
    announced once, politely, and names only what is new, in row order ("Found: nutrition table, barcode"). At 200%
    font size a row wraps and its icon stays beside the first line.
  - **Failure, Stop, offline.** All indicators stop. What the phone read from the photos and what
    earlier messages gave stays checked; nothing is checked from a request that failed. What the
    phone read is saved with the message, so it is still checked after the app is reopened, and is
    dropped when the message is discarded or edited. **Retry** starts looking again for what is
    missing. A failed second look ends as LR-14 says, with the first reply's rows checked.
  - Seeding (SC-17) behaves the same. The food chat has no checklist and is not included
    (**Default**). The preview shows it with one invented capture (LK-25): three facts found in
    steps, a second look, a failure and reduced motion.
  *(test, on a pure state function: each state from each event above; five found facts at once
  keep row order; a partly read table is looking; the barcode row after the last photo and with no
  photo; second look after a reply with brand and no name; failure, Stop and Retry; no question
  while working; nothing is checked while a reply is still arriving)*
- LR-11..LR-18 Terms impact (TM-01): none. The Terms, the Privacy Policy and the in-app privacy
  text say that text and photos I send go to Anthropic through Ahaarly; none says that label
  photos stay on the phone. The Play data safety note (spec 23, PL-16) is reworded; the form's
  answers do not change. Architecture impact (ARCH-01): none. Same phone-side reading, same
  service, same recipient, and the README and both diagrams ("Local lookup and OCR routing",
  "Claude text/photo fallback") stay true.
- LR-11..LR-16 The description of `request_label_photo` and the app's capture instructions must
  say that some photos may already be attached and that only text-only ones can be requested.
  That changes what Claude is told, so `PROMPT_VERSION` changes (CL-18) and the live check runs
  before the tag (CL-05f).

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
