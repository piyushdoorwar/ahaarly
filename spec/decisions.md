# Decisions

Newest first. Each entry: date, decision, why, alternatives considered.

## 2027-01-02: packs in foreign languages are recorded in English (CL-27)

- Operator, before a trip to Vietnam and Thailand: the AI should read such packs and record things in
  English, even when OCR cannot.
- CL-23 asks only for Latin letters, so a Thai pack could be saved under a Thai name spelled in Latin
  letters, which the user cannot search for or understand.
- The phone reads Latin and Devanagari only, and its nutrition words are English and Hindi. So these
  tables are not recognised, and LR-12 already sends the photo. No new recogniser is added.
- Rejected: keeping the original name beside the English one (CL-23 showed that mixed names get
  through), and translating the brand.
- Found: the allergen check can read as if such a pack had been checked (AW-Q4). Decided by the
  operator the same day: translate the ingredients, and never count such a list as checked. The
  text itself says "Translated from ...", so the rule holds wherever the food is saved or shared.
- Terms impact: none. Architecture impact (ARCH-01): none.

## 2027-01-02: the capture checklist shows live progress (LR-18)

- Operator: reading photos and a second look take time, and a spinner alone feels stuck. Show, on the
  check marks already there, what has been found so far.
- Only real facts are checked, so a wait can pass with no new check. A timed or invented step was
  rejected: a check that later turns out empty is worse than waiting.
- The barcode row stops looking once the phone has read the photos, since Claude never gives a barcode.
- One line of text and one list: the chat's status line stays, without its own indicator.
- Rejected: showing values as they are read (they can still change), and a check from text still
  arriving (it has not passed the app's checks).
- Terms impact: none. Architecture impact (ARCH-01): none.

## 2027-01-02: the app decides per photo what Claude sees, and looks again by itself (LR-11..LR-17)

- Operator: I photograph the whole pack, OCR misses the name on the cover, the app says it was not
  found, and I have to type it. If OCR has everything, send text; if not, label the photos and send
  the ones needed, without asking me.
- Cause: once one photo showed a table, My Foods withheld every photo of the message, and relied on Claude to ask for them. Claude often
  returned a draft with an empty name instead.
- A photo without a table never counts as having given the name: rules cannot tell a name from a
  slogan. Google's guidance asks for about 16 x 16 pixels per character and good focus
  ([ML Kit](https://developers.google.com/ml-kit/vision/text-recognition/v2/android)). Open Food Facts
  asks for the same set of photos (front, ingredients, nutrition) and describes automatic extraction
  for nutrition and ingredients, not for the name
  ([tutorial](https://openfoodfacts.github.io/openfoodfacts-server/api/tutorials/adding-missing-products)).
- Found while writing: the identity check stopped a table photo plus a separate barcode photo, so the
  operator's own five photos would never have been sent. Lifted in a capture session only (LR-17);
  two codes, two tables and a mismatch with the scan are still stopped. PK-04 already took the one
  code of a message as its barcode.
- Added to the operator's rule: with nutrition missing and no table recognised in any photo, pack
  photos go as photos at once, as a table read too poorly to be recognised looks like other text.
- Cost: a capture's first request now often carries images, and a second look adds one request at
  most. Accepted; a typed answer or a retake costs the user more.
- Rejected: always sending every photo (pays for tables OCR reads well); only telling Claude more
  firmly to ask for the photo (not certain); an on-screen step to label photos.
- Terms impact: none. Architecture impact (ARCH-01): none.

## 2027-01-02: the food name rule for Claude is stated more plainly (CL-23)

- The live check before v0.34.0 got an item named "रोटी (roti)". CL-23 already asks for Latin letters,
  so the requirement is unchanged; only the instruction's wording and `PROMPT_VERSION` change.
- Measured with the app's own request, 124 calls for each wording: v0.33.0 gave 1 such name, the
  v0.34.0 instructions 6, and the plainer rule ("Latin letters only", with that form as an example of
  what not to write) 0.
- Rejected: running the check again until it passes, and a looser test.
- Terms impact: none. Architecture impact (ARCH-01): none.

## 2027-01-02: Change on a card works like a reply (FU-03, FU-08..13, SK-70..71, QE-08, DC-20)

- The operator: tapping Change should attach the item to the message as a chat app's reply does,
  with a little of its title, and never show its ID. Replaces the 2026-12-10 choice of putting
  the name and the entry ID in the draft text. The purpose stays: an old card's Change must not
  reach the newest entry.
- Checked: Signal cancels a reply with an X in the compose area
  (https://support.signal.org/hc/en-us/articles/6851465208986-Reply-to-a-specific-message).
  Stream's chat kit shows the quote above the input, closes it with an X, keeps it in the draft
  and drops it if the original is deleted
  (https://getstream.io/chat/docs/sdk/react/features/messaging/quoted-replies/). Telegram's API
  names one message per reply (https://core.telegram.org/constructor/inputReplyToMessage).
- Different on purpose: a removed entry blocks Send instead of dropping out quietly. Without its
  target, "make it 2" could change or log something else.
- The entry travels as the app's own block in the user turn, like the planned meal did. Rejected:
  a hidden ID in the message text (it leaks into Copy, search and Edit), a database column, and a
  prompt or tool schema change (each needs a migration or a new prompt version; the block needs
  neither).
- A message with a strip always goes to Claude: the quick rules would log "2 roti" as new. It
  costs credits, as any correction by chat does.
- A reply that only logs the food as new is rejected too, since that is the double log SK-L was
  written for. The cost is one extra question when I attach an entry but mean something new.
- Old messages are cleaned on screen only; stored turns stay as they are (CL-09).
- Found in testing: an old message whose filled-in start was rewritten still showed its ID, so the
  reference part alone is enough to match (FU-12).
- Terms impact: none; one sentence in the Privacy Policy. Architecture impact (ARCH-01): none.

## 2027-01-01: gaps the tester found (DH-35b, MP-80, MP-81, CF-22)

- "Sweet lime juice" is mosambi and must count, while lime and lemon juice still do not. Plurals,
  "ice tea", "ice coffee" and common Indian soft drink names count. The list stays short: Slice,
  Sting and Rooh Afza are left out, as their names also mean other foods or a syrup.
- A meal Claude marks skipped but leaves filled is emptied by the app, since I said I do not
  have it. Items sent for it in the same change win over the mark.
- Undo after Stop planning does not bring the buttons back: Just today's result already holds.
- Amounts are written with "×". Terms impact: none. Architecture impact (ARCH-01): none.

## 2027-01-01: the planner meets the targets and follows a skipped meal (MP-80..91)

- The operator: a 2,000 kcal target with a 1,700 kcal plan should be filled, through the snack
  or another meal; protein should be at or a little above target; little sugar unless asked;
  a meal he does not eat should be removable from the chat; the Updated mark must not touch
  the title; the button should name the one meal it adds.
- Defaults: within 100 kcal; protein up to 15% above; one automatic fix per message, since
  each costs credits and time and some targets cannot be met within a diet or allergy.
- The app, not Claude, checks the sums. Logged food counts for today. Hand edits spend nothing;
  **Fill the gap** is a tap.
- No shortfall sentence from the app: the meters already show the totals.
- Skipping: the app follows what I say and never suggests it (MP-30). Profile changes only on
  a tap. Planner chat only.
- Not claimed: sugar is guidance, with no app check.
- Found while writing: MP-63 says a rejected plan is corrected as SK-05 says, but the built
  planner makes one request. MP-84 sets one correction.
- Terms impact: none. Architecture impact (ARCH-01): none.

## 2027-01-01: Last 7 days shows a weekly calorie balance (DH-54..58)

- The operator: days over and days within the limit even out, so the week's calories can
  matter more than one day's spike. He approved a mockup: calories card only, the balance in
  place of the daily average. Protein, fluids and steps already say how many days met target.
- Each counted day keeps its own target, because automatic goals vary by day. A day not logged
  is left out; counting it as zero would show a large false "under".
- Neutral wording and one colour: under helps a lose goal and works against a gain goal.
- Product owner defaults: On track within 5% inclusive; one counted day is enough; the old
  daily average stays only when no completed day has both food and a target.
- Terms impact: none. Architecture impact (ARCH-01): none.

## 2027-01-01: the activity credit is 50% to lose, 100% to maintain, 110% to gain (CG-07)

- The operator: at maintain, adding only half of what he burns would make him lose weight, so
  maintain adds the whole 7-day average. Caps are lose 500, maintain 1,000, gain 1,100 kcal.
  Goal not set counts as maintain. The base (resting x 1.2, -10% or +10%, floors), data-day
  rules and once-a-day timing are unchanged. Replaces the 2026-12-21 shares (25%, 50%, 50%).
- Gain: with +10% on the base and 110% of activity, the goal is 10% above both. At 100% the
  surplus would stay the same however active the person is. 120% was rejected as too fast. A
  first answer the same day of 100% for gain was replaced by this.
- Accepted by the operator, having been told: the 1.2 factor already covers some everyday
  movement, so a full credit counts a little twice; wearables overstate burn (15% to 48%), so
  some may gain slowly on maintain and weight loss may be slower on lose. A Fixed goal stays.
- Product owner default (CG-09c): today's stored goal is worked out once more when the update
  arrives; past days are not rewritten. Rejected: waiting until the next food day, which would
  show one number on Daily targets and another on the Dashboard.
- Terms impact: section 6 says only part of recent activity is counted, which becomes false;
  it changes in the same release (CG-Q4). The operator approved the replacement wording
  (spec 41) on 2027-01-01. Privacy Policy and in-app text: none. Architecture impact
  (ARCH-01): none.

## 2027-01-01: the app adds a drink row that Claude leaves out (DH-35b, DH-Q6)

- The operator: a drink with a clear amount, like "200 ml juice", is sometimes left out of
  hydration; fix it first in the next release. Prompt wording alone measured 33 to 36 of 36.
- A list of drink words plus a blocking list, not the DH-35a test. That test only rules out a few
  non-fluids, so it would count 15 mL of oil, syrup or ketchup. A miss leaves things as before; a
  wrong add inflates the total. So anything unclear adds nothing.
- mL and L only: they give the volume without a guess. A glass or a can needs a size.
- DH-35a no longer shows "no amount given" for mL or L. The line was wrong there. The cost: a
  drink the lists miss shows no line and no **Add amount**; I can still ask in chat (DH-13).
  Rejected for now: a second, shorter line.
- Corrections of logged entries get nothing: a missing drink there may be my own choice.
- Rejected: a schema or prompt change (needs the live check and still depends on the model), and
  asking Claude to retry (costs credits and time).
- Terms impact: none. The same estimate and review clauses cover it; nothing new is sent, and a
  saved drink already reaches Claude (DH-50). Architecture impact (ARCH-01): none.

## 2026-12-29 The rest of the gap round built: how the open details were settled

The operator asked for everything in the spec since 2026-12-24 that needs no decision of theirs. Where
the spec left a detail open, the build took these defaults; each is the operator's to overrule.

- **Removing and moving (FL-19, FL-20, FL-23):** one message names the meal and the count; a move to today
  is held back while a time is still to come. A failed save names its cause.
- **Health Connect differences (HC-21)** compare energy and nutrients only, not names or notes.
- **Chat (FU-07, FR-07, SK-67..SK-69):** editing a sent message fills the composer, and emptying it cancels
  the edit. A drink correction names the entry by its ID; a drink that belongs to a food keeps the
  food's day and time.
- **Repeat and unlikely numbers (CF-17, CF-18):** calories are compared with protein, carbs and fat only
  when all are known. The drink sheets say it too.
- **My Foods (MF-20, MF-21):** Update keeps the saved food's other names, ingredients and hydration.
  Recent lists the foods logged from My Foods.
- **Photos (DC-18, ST-28)** covers photos in chats, not the open My Foods session. The place of a deleted
  photo is kept as an empty marker.
- **Spreadsheet (BK-29)** writes where each value came from in words. An empty range says so and saves
  nothing. **Undo a restore (BK-31)** makes no copy when the phone holds nothing to keep.
- **App lock (SEC-13):** while locked, the app is not drawn at all. Screens that the app itself opens, such
  as the camera, do not count as leaving it.
- **Covered taps (SEC-16)** are refused only when the button itself is covered.
- **Sign out on all phones (GA-13)** also signs out here when the server says the session is already over.
- **Erase this phone (ST-29)** clears Android's own storage for the app and closes it.
- **Libraries (SEC-20):** checked against OSV.dev, shipped ones only, and a high finding fails the build. The
  first run found one in Guava, updated the same day.
- **Theme (DX-40)** uses Android's own night setting for the app, so system bars and dialogs follow.
- **Back (NB-02..NB-11):** pages fade with the gesture; they do not shrink.
- **Allergen names (AW-10a):** a name printed beside its allergen is split before the word lists are read.
- **Meal plans (AW-Q3, MP-21a)** read the spec 45 allergen words. With a gluten allergy a plain roti is
  rejected, not only warned about, because a plan is a suggestion and can name another grain.
- **Clock (QR-01):** a phone date before the day the app was built is wrong. The newest entry counts meals
  and drinks. **Limits (QR-07):** invisible characters are removed, but the joiners that Indian scripts
  and emoji need stay. **Refreshing (QR-13):** 1, 2, 4, 8, then 15 minutes after failures, per account.
  **Usage rows (QR-14):** older than 13 months are removed once a day. **Editors (QR-04)** come back with
  their text after Android ends the app, unless another chat opens first.
- **Sharing in and shortcuts (DC-19, NV-18):** the app sets its shortcuts itself, because Android would
  close an open editor for listed ones. A share is copied by the copy of the app that Android starts,
  then the app itself comes forward.
- **Test round:** a separate tester, reading only the spec, found four differences, fixed the same day:
  day-only moves and the new day in the preview's review, the unlikely-number line while typing in
  the preview, and other names past the limit, which are now left out with a message in both.
- **Not built, and why:** the Draft items of spec 48 wait for the operator's review; DX-41 for the sound
  and its licence; QR-10 and QR-17 for the reference phone (QR-Q1); QR-08 and QR-09 are next; PK-Q6
  and UP-Q3 need their requirements written first; DH-Q5 comes after the Play launch.
- **Terms:** no material change. At TM-05 the operator approves the added sentence on allergen names and the
  privacy wording for the kept copy of a restore, drinks in chat lookups and signing out everywhere.
- **Architecture (ARCH-01):** the platform diagram names the copy kept after a restore and what other apps
  can share in.

## 2026-12-27 Gap round: the items the Play release needs, and what was settled while building them

- **Order.** The operator asked for the most important items first while the app goes into Play review,
  so the answers on health and distress (CL-22..CL-25) came before the rest of slice 2, then slow
  replies (CL-26), the low-goal line (CG-29), window sizes (NV-17), past days (MN-05, TS-06) and
  the first security items (SEC-14, SEC-15, SEC-18).
- **The Food log tab always shows today** (NV-05). It used to come back to a day opened from
  somewhere else, and that page has no date control to leave the day with, so TS-06 would have
  left people on an old day. Alternative: a **Today** button on the page; rejected because FL-02
  gives the log no date control.
- **Turning the phone no longer restarts the screen** (NV-17): the app handles the size change itself,
  so an open sheet, typed values and a running reply stay.
- **A fixed part scrolls where it does not fit** (Meal plan, under 600dp of page height), so small
  phones with the keyboard open reach the text field too.
- **A changed barcode is not shared by itself** (MF-23); the share line under the label offers it.
- **A typed nutrient survives an amount chip** (CF-16), as it does when a quantity is typed (CF-03).
- **Found on the way:** the entry editor compared rounded text with the stored value, so 162.75 kcal
  (shown as 163) did not change with the quantity and could be saved as 163. Fixed under CF-03.
- **SEC-18 lists what is ours.** The Health Connect library declares one exported service of its own. It
  is named in the test, not removed, because removing it could not be checked on a phone.
- Terms impact: none. Architecture impact (ARCH-01): none.

## 2026-12-26 Slice 1 of the gap round built: how the open details were settled

- **QR-03 premise confirmed** on an Android 16 emulator: Room deleted each damaged file and opened an
  empty log. The restore is built in a second database and swapped in only when complete, so the
  damaged file is never touched before that.
- **Save a copy writes a zip**, not the bare file: the newest rows can still be in SQLite's
  write-ahead log beside it. Alternative: the one file; rejected because it could lack them.
- **A removal asked for in chat shows Undo on its own row and no bar**, so there is one Undo on screen.
- **Diagnostics gain `database_error`** with three codes (spec 21); the telemetry Worker must be
  deployed before the app that sends them, or it drops them.
- Terms impact: none. Architecture impact (ARCH-01): the platform diagram shows the kept copy.

## 2026-12-25 Gap round: change, undo, consistency, safety and speed (spec 47)

- **The operator asked for one review of the spec before more building**, with sensible defaults
  chosen and the gaps filled: interface, motion, security, edge cases, how features answer,
  speed. The review read 25 or so specs against the Android code and added requirements to 17 of them
  and a new [47](47-gap-review.md) that lists them, the change-and-remove table, QR-01..QR-17
  and a build order. Every number marked **Default** is the operator's to change.
- **Undo is a delay, not a second write.** Removing a logged food or drink waits 5 seconds before
  Health Connect is told, so Undo writes nothing and "nothing reaches Health Connect without the
  review" (CF-11) holds without an exception. Alternative: delete at once and write the record
  again on Undo; rejected because it would be a write with no review.
- **The question before a removal stays** although UC-24 prefers Undo to a question, because the
  operator asked for it (CHAT-Q6) and it names what leaves Health Connect. Open as FL-Q1.
- **Sent messages are not rewritten.** Edit and send again (FU-07) makes a new message. Alternative:
  replace the old turn as other chat apps do; rejected because stored turns are append-only
  (CL-09) and logged food may rest on them.
- **Offline messages are not queued.** An automatic send would spend credits and make an estimate
  nobody is looking at. The user presses Retry.
- **The Food log still has no date control** (FL-02 stands). Older days are reached through the chat
  menu (MN-05) and the totals strip (TS-06). Before this, a day more than seven days old had no
  way to its log.
- **No certificate pinning** (SEC-19): Cloudflare renews certificates on its own schedule and a stale
  pin would lock users out.
- **CL-12 corrected to match the code:** the SDK's automatic retries are off, not 2. With hosted
  credits every attempt can be charged, so a retry is the user's choice. The code was already
  this way with no decision on record.
- **Large screens are a requirement, not an extra** (NV-17): the app targets API 37, where Android
  ignores orientation and resizing limits on screens 600dp and wider with no opt-out.
- **Housekeeping:** status lines for work built on 21 and 22 December now say built; the second
  CL-20 is CL-21 and the second UP-10 is UP-15; DC-01 and DESIGN.md describe today's header and
  page motion.
- Terms impact: none material; notes for TM-05 are in spec 47. Architecture impact (ARCH-01): none
  now; DC-19, QR-03 and QR-09 update the diagrams when built.

## 2026-12-24 The catalog accepts sugar-free labels and rejects impossible weights (SC-09)

- **For a sugar-free product the energy check has a lower floor**, and per 100 g the three
  macronutrients may not add up to more than 105 g.
- Why: a sorbitol mint printing 241 kcal and 97 g carbohydrate was rejected, while a
  misread 400 kcal with 102.75 g of macronutrients passed. 105 g, not 100, leaves room for
  label rounding.
- Alternatives: a polyol nutrient field (rejected: labels often omit the amount and it
  would change `NutrientCatalog`); a lower floor for every product (rejected: it would let
  misread energy through for ordinary foods).
- Not covered: the on-device label rules (LR-04) still hand such a label to Claude.
- Terms impact: none. Architecture impact (ARCH-01): none.

## 2026-12-24 The catalog MCP may approve any pending draft (SC-25, SC-26)

- **The operator decided that `approve_draft` publishes any pending draft**, including one
  the same MCP identity proposed. This removes the self-approval block added on 2026-12-17
  (`self_approval_blocked`).
- Why: about 300 proposed drafts were waiting, each needing approval by hand in `/admin`.
  The operator wants assistants to review and approve them, ideally a different session
  from the one that edited a draft. The server cannot tell sessions apart, so that second
  look is a working practice, not a control.
- Risk accepted: an AI can publish a value it read wrongly with no person checking it.
  The audit log and versioned rows stay, so a bad value can be corrected or retired.
- Alternatives: keep the block and approve in bulk in `/admin`; a separate reviewer
  identity for MCP.
- Terms impact: section 13 says review and publication may be done by AI tools without a
  person checking each entry (wording approved by the operator 2026-12-24, TM-05). Architecture
  impact (ARCH-01): none; no new service, store or flow, and the same authenticated MCP
  endpoint.

## 2026-12-23 One Automatic or Fixed choice for calories and protein

- **The operator replaced the two controls with one** on Daily targets: everything automatic or
  everything fixed, and Automatic by default when everything needed is available, including for
  someone who had typed numbers but never chose a mode.
- Why: cleaner; only the operator uses the app today, so no special handling of old mixed
  settings beyond the default rule. Supersedes the independent protein choice of 2026-12-22.
- Terms impact: none (no new data, output or flow). Architecture impact (ARCH-01): none.

## 2026-12-23 Lawyer review of Terms and Privacy moves to before open testing

- **The operator decided that a lawyer reviews the whole Terms and Privacy Policy before
  open testing (M10c)**, not before each release and no longer only before production (M11).
  This includes the allergen paragraph, so AW-24 no longer holds back v0.27.0; the operator
  still approves the wording (TM-05).
- Why: the wording will keep changing until then, no lawyer is available for each change,
  and closed testers are people the operator knows, so the operator judged the risk low and
  accepted it.
- Alternatives considered: review before v0.27.0 (AW-24 as written); keep it at M11.

## 2026-12-23 v0.27.0 ships everything on main

- **The operator decided that v0.27.0 includes all that is built on `main`**, including
  allergen warnings (spec 45), the automatic protein target (spec 44) and the Health Connect
  weight and height readings (CG-23..CG-28). This replaces the "not in v0.27.0" notes in
  earlier entries. Operator checklist items 24, 25 and 26 are therefore needed before the tag.
- Alternative considered: keep those features out of v0.27.0.

## 2026-12-22 Drinks are recorded in chat; Add water replaces Enter manually (DH-44..50)

- **Every drink saved in the Add drink sheet also becomes a chat turn.** Why: the app is
  chat first and the operator wants the whole history there. The reminder tap opens today's
  chat instead of the Dashboard.
- **The sheet is the review.** The operator chose saving at once over a proposal card with
  Confirm: the sheet already shows drink, volume and time.
- **Dashboard and View drinks stay put** and record the same turn (operator choice over
  jumping to chat).
- **The + menu reuses the full drink sheet**, not a water-only pop-up.
- **Enter manually leaves the + menu.** A food can still be typed to the chat, or added in
  My Foods and picked with Select food; barcode and catalog fallbacks keep Enter manually.
- Defaults the operator can overrule: the reply is the card with no text line; later edits
  and deletes update the card without a new message; no back-fill of older drinks.
- Terms and Privacy, architecture: no change.

## 2026-12-22 AI cost is measured before the Play credit products exist (spec 46)

- **A pass is required before operator step B3.** Why: no measurement shows what an action
  costs now, and product ids carry their credit count and cannot be reused.
- **Margin and value are separate.** At 100 credits per dollar the margin per credit follows
  from price, fee, tax and exchange rate; tokens decide how many meals a pack buys. So the
  gate checks margin, that charges equal provider cost, and reports what a pack buys.
- Defaults the operator can overrule: 30% margin floor, charge within 100% to 110% of cost,
  3% forex markup, the worse tax case until the CA answers, USD 3 spend cap.
- Alternative: rely on the 30-day averages of HA-24. Rejected: they need real sales traffic
  first, which is too late.
- Terms, Data safety, Health Connect, architecture: none.

## 2026-12-22 Food search in chat checked for build (LT-15..LT-21)

- **No approved behaviour changed.** Gaps filled: server deploy order and proxy limits, the
  search card's states, food chat only, barcodes and links must come from a tool result,
  and how rows feed allergen warnings. Stale `HA-175` reference and own-API-key wording fixed.
- **Contradictions are questions, not edits:** the search route already in use (FS-Q1), no
  limit on discovery (FS-Q2), `basis` without a label or typed value (FS-Q3), the credit
  wording (FS-Q4), two sharing rules for web results (FS-Q5).
- Terms impact: as LT-13. Architecture (ARCH-01): as SC-30, at build.

## 2026-12-22 Allergen warnings from word lists (spec 45), not built, not in v0.27.0

- **Warn from fixed lists on the phone; never say safe; never block.** The operator approved
  the three surfaces, the wording style, the "not checked" and "none found" cautions, name
  matching for dishes and the Terms note. A new file, because it spans barcode, review, My
  Foods, label reading and Terms.
- **Product owner defaults:** dishes with no match get one footer line per review table, not a
  line per row (noise); only the text is stored, never a verdict; Contains beats May contain
  beats Name; brand is not matched; oils of allergens warn; dishes are not in the lists;
  no warning on the chat proposal card; no extra confirmation.
- **Name matching covers packaged foods too**, because FSSAI needs no statement when the
  product is itself the allergen (a pack of milk or paneer).
- **One ingredients string, no new tool field.** Claude is asked to include the Contains and
  May contain statements in it, which keeps the grammar budget (CL-05c).
- Alternative: ask Claude whether a food has the allergen. Rejected by the operator: not
  repeatable, not testable, and it would read as assurance.
- Terms impact: material, lawyer review (AW-24). Privacy: one sentence. Data safety, Health
  Connect: none. Architecture (ARCH-01): none.

## 2026-12-22 Automatic daily protein target, not built, not in v0.27.0 (spec 44)

- **Protein gets its own Automatic or Fixed choice.** The operator fixed the grams per kg
  table, the range with the low end as the target, one strength training question, the 300
  kcal line for active, 1.2 from age 65, the BMI 25 weight cap, rounding to 5 g, no sex
  multiplier, goal unset as maintain, adults only, and Fixed staying for existing users.
- **A new file (44), not more of spec 41.** It has its own mode, inputs, question and
  disclaimer; spec 41 is built and shipping. Shared rules (weight and height source, activity
  value, once a day, permissions) are cited from 41, not copied.
- **Product owner defaults:** unanswered strength counts as none; sex not required, height
  required (for the cap); actual weight for the steps conversion, capped weight only for
  grams; fewer than 3 activity days means not active; single number outside the strength
  column; range in Daily targets and the sheet, not on the Dashboard card; no cap against
  calories and no floor; no smoothing around 300 kcal; strength answer, range and breakdown
  never sent to Claude; onboarding unchanged; Terms change treated as material at build.
- Alternative: detect strength work from Health Connect exercise sessions (they have strength
  training and weightlifting types) instead of asking. Not taken: it needs a new exercise
  read permission and many people log none (PT-Q6).
- Terms impact: none now and none for v0.27.0; at build, sections 5, 6, 18, 19 and the
  Privacy Policy (spec 44). Data safety: no new type. Health Connect declaration: add the use.
  Architecture (ARCH-01): none.

## 2026-12-22 Weight and Height show the Health Connect reading (CG-23..CG-28), not built

- **The fields show the reading in force with its source and date; only a changed number is
  stored.** Why: blank fields looked like a question the app could already answer; storing a
  shown reading would freeze it, back it up and make it look newer than the next one.
- **The page reads for display even when both targets are Fixed, but never asks for
  permission then** (CG-27). Alternative: no reads in Fixed (rejected: blank fields again).
- **No history permission.** Readings from more than 30 days before the first grant stay
  invisible and are typed once. Alternative: request the history permission (removed for the
  Play launch, PL-Q7; HC-Q1).
- Terms impact: none; one Privacy Policy line at build. Data safety: no change. Architecture:
  none.

## 2026-12-20 One centred header for Chat, Meal plan and Profile (NV-16)

- **The three tab screens share one header: 48dp slots left and right, title centred, one
  height.** Why: Chat was centred and the others left-aligned; on the phone the Meal plan header
  also changed height depending on whether its icon showed, so the title jumped. Chat already
  centres, and the Profile body below is centred, so centring all three is the smaller change.
  Alternative: left-align Chat too (rejected: the Menu button and credits ring make a
  symmetrical bar, and Chat's subtitle reads best under a centred title).

## 2026-12-20 Chat status lines sit close to the card they describe (LK-10)

- **The steps line and the local-reply lines ("From My Foods" and the like) sit 8dp above their
  card and 24dp below the previous message.** Why: a 48dp row gave about 16dp of empty space
  on each side of a 16dp line, so it floated between messages. It describes the reply under
  it, so it hugs that reply (LK-51). The touch target stays 48dp by extending past the row.
  Alternative: keep the 48dp row and shrink the gap after it (rejected: the line would still
  sit far from the previous message and the empty padding would stay).

## 2026-12-20 Voucher Terms consent as one panel (HA-70b)

- **The checkbox, its label and the Read link sit in one panel; the link is under the label.**
  Why: on the phone the box touched its label and the link had its own left edge, so the three
  looked like unrelated pieces. One panel with a 12dp gap and a shared text edge reads as one
  decision. The operator suggested the link could go lower; under the label is where it sits.
  Alternative: link above the checkbox so it is read first (not chosen: the label already
  names the Terms, and the link stays one tap away).

## 2026-12-20 Dashboard keeps one spacing on Today and Last 7 days (DH-27)

- **Last 7 days uses the same 24dp rhythm as Today.** Why: the weekly view had a 12dp card
  gap that lived only in code (`dashboardSectionSpacing`) and its test, not in the spec, and
  LK-33 already says Dashboard sections are 24dp apart. The smaller gap also pulled the
  selector and first card up, so the screen jumped when switching. Alternative rejected: keep
  12dp between weekly cards and only fix the selector gap (two rhythms on one screen).
- **Band and selector sit 12dp apart, then 24dp to the first card.** Why: at 24dp the selector
  looked detached from the band; Food log and My Foods group band and control closely and leave
  the larger gap before the content. Operator's call after seeing it in the preview.

## 2026-12-20 Totals strip drops the calorie target and keeps the macro split (TS-05)

- **The strip shows today's calories and macro grams with the split bar, and no targets.**
  Why: the Dashboard already shows calories and protein against their targets, but the
  protein, carbs and fat split of energy appears only in chat, so that is what the strip
  should keep. A high fat share is the signal a reader wants at a glance. Alternatives tried
  in the preview and rejected by the operator: bar as calorie progress with a protein
  target; calories left; a pace marker; a bar split by meal; a ring.
- **Macro colours become protein green, carbs blue, fat orange (was blue, orange, green).**
  Why: the operator wants protein to read as the good macro and fat as the one to watch.
  Blue for carbs stays clear of both. Alternative rejected: green, amber, orange (amber and
  orange sit side by side in the bar). The tokens keep their values; only which macro uses
  which changed. Android must follow (`Color.kt` users) before this is released.

## 2026-12-19 Vouchers can be assigned to an email (HA-45..HA-49)

- The operator asked for a voucher to show in the recipient's app so he does not have to send
  the code. Defaults chosen in the spec, each open to the operator's overrule: the match is
  the trimmed, lower-cased Google sign-in email with no Gmail dot or plus folding; the match
  is made at each request, so a voucher can wait for someone who has no account yet; an
  assigned voucher is single-use and only that account can redeem it, by one tap or by its
  code; the app shows the voucher (credits, validity, redeem-by, code ending), never the
  code, because the server keeps only its hash; a dot on the credits ring and a line on the
  Settings Credits row and setup step are the only notice, with no email or push; deleting
  the account removes the address and revokes an unredeemed assigned voucher. Why: one tap
  for the person, no new sender or store, and no plain codes on the server. Alternatives:
  storing the plain code so the app can show it (rejected, breaks HA-40), binding the
  voucher to an account id at creation (rejected, needs an existing account), sending an
  email (rejected, no mail sender in the product), and redeeming in place on the Credits row
  (rejected, the subpage already carries the Terms gate and the LK-80 moment).

## 2026-12-16 Hosted AI cutover status corrected

- The Android repository now routes Claude requests through the authenticated Ahaarly
  proxy and removes the app's Anthropic key UI and store. The previous readiness entry
  still described direct-key traffic, so update the architecture and settings specs to
  reflect repository behavior while preserving the not-deployed/not-release-ready
  boundary. Remaining HA-71 UX, preview parity, live/device acceptance and deployment
  are not implied complete. Why: implementation status must not contradict source code or
  imply that a repository change is a live capability. No service is declared deployed.

## 2026-12-16 Hosted AI readiness means deployed end-to-end

- Spec 24 is not considered built or release-ready until phase 1 is deployed and passes
  live acceptance. Its backend endpoints and admin functions may be implemented and
  tested in the repository, but the Android app still uses the user's Anthropic key.
  Keep the end-to-end architecture path planned until the Android cutover and live
  acceptance are complete. Why: code present in the repository is not a deployed product
  capability. Alternatives: mark phase 1 built from backend CI alone (rejected).

## 2026-12-14 Nutrition Insights core matrix finalized (LI-24, LI-28 slice 1)

- Verified FSSAI Schedule I Version IV (14 Dec 2022), UK Nov 2016 guidance Annex 3 and ICMR-NIN 2020 Table 2a. Target LI-2026-2 uses 54 g fixed adult reference (adult male, higher than 45.7 g female; explicit conservative Ahaarly choice, not universal RDA), per-100 routes only, inclusive low/strength predicates and compound saturated-fat energy check. Preserve UK interim warning cutoffs and printed-serving boundaries; require compatible product classification and basis. Correct ordinary trans-fat threshold wording and exclude edible oils/fats pending separate warning research. Independent warning/strength badges coexist; a same-nutrient portion warning takes precedence over a low badge. Neutral facts and future micronutrients remain disabled pending evidence contracts, WHO full tables inaccessible. Alternatives: retain provisional 50 g indefinitely, personalize catalog badges, adopt energy/serving routes immediately, blanket single-ingredient exemptions, or guess WHO values (rejected/deferred). Core spec and synthetic acceptance cases complete; runners, executable vectors, UI and release gate unchanged. See LI-Q6..08.

## 2026-12-14 Nutrition Insights expansion (LI-23..28, Approved)

- Operator approved the spec-first expansion of existing label insights: red nutrient concerns, green strengths, muted neutral dietary information, explainable thresholds, search filters and admin preview. Keep independent labels rather than a composite score; do not copy official-looking warning signs. Extend the shared Kotlin/.NET deterministic ruleset and offline calculation, with evidence gates and row/ruleset invalidation. Preserve the existing release/Terms guard and current LI-2026-1 until a new version passes acceptance. Why: useful information without a health halo or false regulatory endorsement. Alternatives: manual catalog labels, AI-generated claims, backend-only scoring and an overall health rating (rejected). New source/RDA/category decisions remain open (LI-Q6..08); unverified candidate rules stay disabled. Review Terms scope before release; no release or legal-text change approved here.

## 2026-12-13 LR-10 evaluation harness; calibration pending

- Use an explicitly opted-in, isolated debug test to compare the three label readers independently against 50 verified printed labels. Separate rejection/missing, basis mismatch, incorrect and unverified fields; record tokens and elapsed time. No paid run or real-pack evidence yet. Keep LR-04 provisional and OCR-only catalog sharing/seeding blocked. Alternatives: treating synthetic fixtures or Claude consensus as ground truth (rejected). See spec 28 for the operator procedure.

## 2026-12-12 Performance, capacity and recovery improvements approved

- **Near-term.** Reduce optional Claude history to lower token usage (item 1, [CL-09b](06-claude.md#closing-the-tool-loop)), measure and address sign-in lock contention if confirmed (item 3, [GA-11a](19-google-auth.md#account-cap-and-waitlist)), and reuse the Claude client within a turn to reduce follow-up latency (item 4, [CL-19](06-claude.md#responses-and-errors)).
- **Scheduled later.** Benchmark concurrent usage on the current VM size before the production release gate (item 2, [PB-11a](18-packaged-food-backend.md#capacity-and-per-user-limits-pl-q11)) and reconcile the S3 recovery settings with the deployment template (item 5, [PB-09a](18-packaged-food-backend.md#code-and-deployment)). The review found limited traffic on which to base a capacity or savings estimate, so keep the current VM size pending benchmark results.

## 2026-12-12 DS-24 device gate warns until the first Play upload (DS-24a)

- **Site releases go out while the real-device Drive checklist is pending.** The guard
  blocked v0.13.0 with all seven checks pending. The app is not on Play yet; the
  developer tests the site build on their own phone. The gate is switched on, with
  evidence, before the first Play upload (PL-10) and stays on. Why: the checklist needs a
  spare device and a throwaway Google account, which are not ready, and holding every
  site release on it stops unrelated fixes. Alternatives: delete the guard (loses the
  Play-time protection); run the checklist now (no spare device today). Risk accepted:
  site users get continuous Drive backup that has passed automated tests only.

## 2026-12-12 Status: the AWS origin is live, account deletion is built

- **PB-06..PB-09 are live; the GA-L section is built.** The operator confirmed the Lightsail
  VM, Cloudflare Tunnel, domain cutover and AWS publishing are in production; spec 18 still
  called them "Approved for deployment". The account deletion section of spec 19 still said
  "Deferred" though the Settings action, the backend endpoints and tests, and the
  `/delete-account` page exist. Why: status lines must match the code (spec README). PB-11
  and PB-12 stay open for M11.

## 2026-12-12 Test coverage outside the AI path before the closed test (RL-26..RL-30)

- **The layers between `core/` and the backend get their own tests before M10.** A review of
  the suites (328 app unit tests, 36 backend tests, the container smoke and Playwright
  checks, the telemetry Worker tests) found the pure rules and the server endpoints well
  covered, and the Drive restore (DS-24) and retry selection (HC-20) have their own tests,
  but nothing tests the app's side of any backend call over HTTP (`BackendAuthClient`,
  `CatalogDraftWorker`; only the draft content rules are tested), the Room repositories,
  the Health Connect writes, updates and deletes, `ApiKeyStore` and `SessionStore`, or the
  manual import. Nothing pinned the JSON shared by app and
  server, so a renamed field would first show up on a phone. Why before the closed test:
  testers are real users, and a sync or session bug there costs real food logs.
  PostgreSQL-only behaviour (RL-30) waits for production because the container smoke test
  already covers the main routes on PostgreSQL.
- Alternatives: instrumented tests on an emulator for all of it (slower, flakier, and PL-26
  already keeps a small emulator set for the main paths); rely on the closed test to find
  these bugs (finds them in testers' data); move the backend suite to PostgreSQL entirely
  (slower for every change, for a handful of tests that need it).

## 2026-12-12 Spec 23 approved; the terms page comes before the closed test (PL-Q18..PL-Q20, WS-Q3)

- **Spec 23 moves to Approved with the last Data safety points settled.** Anthropic-bound
  chat text, photos and health lookups are "collected, not shared" (own key: the user
  starts each transfer to a provider they chose; credits: Anthropic is Ahaarly's service
  provider). Audio is declared as optional and processed ephemerally for the online
  dictation fallback. Barcodes need no entry. Why: these were the only points left before
  M8 could start. Alternatives: declare Anthropic as sharing (reads worse on the listing,
  and Play's exceptions cover both paths); leave audio undeclared (Ahaarly never touches
  the audio, but a reviewer could still flag the microphone permission).
- **`/terms/` is live before the closed test (PL-28), not only before production.** Why:
  closed testers are real users who agree to the terms at sign-in. The lawyer's review
  stays before M11. Alternatives: before production only (testers would agree to a page
  that does not exist); drop the page (reverses PL-Q5).
- **Status lines for specs 04, 12 and 19 go back from Built.** A check of the code found no
  `/terms/` page, no Terms of Service link in Settings, and no 18-or-older line or Terms
  link on the sign-in screen, though the specs described them and marked them Built. The
  spec was right; the status was not. Each status now names what is missing.

## 2026-12-12 Guarded execution and optional advanced memory (RSI-17..26)

- Adopt HarnessMM-inspired typed execution graphs, observed-receipt guards and native callback substitution for settled read-only/pure continuations, evaluated per skill against the existing harness. Preserve all validators, budgets, permissions and confirmations; fallback on ambiguity, stale state or cancellation. No external harness dependency, autonomous rewriting or presumed benchmark savings.
- Approve a provider-neutral background memory boundary and isolated Hindsight proof of concept for non-personal shared lessons only. Compare with structured PostgreSQL baseline on held-out scenarios, provenance, deletion, cost, latency and operational burden; adoption requires separate decision. PostgreSQL remains authoritative; no foreground calls, raw chat/health data or personal-memory externalization. Existing RSI governance applies. See spec 33 for research references, dependencies and acceptance.
- Alternatives: integrate full frameworks now (unproven value/overhead), build semantic memory from scratch (premature), rely only on prompt caching (does not eliminate redundant reasoning). Documentation only; no code, dependency, migration or deployment changes.

## 2026-12-12 Controlled AI continuous learning (spec 33, RSI-01..16)

- Approve first four backlog slices: telemetry/feedback, bounded reflection/recovery, persistent personal/shared learning and logical background service, then independent evaluation and operator approval/version/rollback. Integrate relevant domain sections; spec 33 governs the lifecycle, not existing SK/FR/MR, RP, OB, MP or catalog contracts.
- Personal memory stays local/confirmed; shared lessons use aggregate or non-personal synthetic/operator-reviewed evidence. Reuse .NET/PostgreSQL, diagnostic controls, admin shell and spec-first release. Worker drafts only, no user credentials/data or production/repo mutation; approval alone does not change deployed prompts. Backend defects become engineering investigations. Never bypass validation, policy, confirmation or nutrition provenance.
- Alternatives: autonomous self-modification/fine-tuning (deferred; hard to validate/rollback), parallel telemetry (duplicates OB-L2), separate deployment immediately (unnecessary overhead), raw chat/health collection (privacy risk). Automated prompt search and autonomous workflow generation deferred RSI-L1. Documentation only, no implementation/release change.

## 2026-12-11 Meal-plan logging lifecycle (MP-26a, MP-27a)

- Inherit a linked proposal's meal reference on explicit replacement and validate its date/slot and new food rows. Pending derives from unresolved proposals and awaiting requests, not retained historical rows. Invalidate stale unanswered requests on plan replacement or retry, check again at commit. Preserve open reviews and confirmed history rather than deleting food when a plan changes. Moving a confirmed entry out of its planned date/slot clears its Logged contribution. No schema migration.

## 2026-12-11 Explicit Activity refresh (DH-20)

- Add a trailing refresh icon on the Today Activity card. Read only today's Health Connect steps, immediately, rather than trigger the whole dashboard or poll faster. Preserve the existing automatic minute/foreground refresh and source-permission controls. Guard overlapping results and show progress/errors; do not promise a wearable sync.

## 2026-12-11 Meal planner safeguards (MP-10a, MP-21a)

- Treat unreadable enabled nutrition sources as incomplete, not as a complete local day. A disabled source is intentionally excluded. Reject unknown hard restriction IDs and cross-check model tags with obvious ingredient names; for halal, require explicitly halal meat/poultry suggestions and reject obvious pork, alcohol and ambiguous gelatin. This is conservative screening, not verification of halal status or allergen safety. Keep the existing schema and calorie floor; MP-30 remains guidance because a below-target plan is not necessarily a compensatory adjustment. Alternatives: rely only on model instructions (misses contradictions), add certification claims to the schema (cannot verify them), or silently ignore an unknown restriction (unsafe).

## 2026-12-11 Release review of v0.11.0..v0.12.1: lessons kept as requirements

- **Each failure from this release now has a requirement, so the next one is caught before
  the tag.** What happened: v0.11.0 never started (Actions billing hold) and nobody
  noticed (RL-22). The live check found that the PK-06 label block made every food-chat
  request fail with `grammar_too_large`, after the code was merged (CL-05f now runs on
  schema changes). The v0.12.0 run stopped at missing Play upload secrets (RL-07a), then
  at a pricing date older than the tag (UL-06), and was released as v0.12.1 (RL-23). A
  spec commit staged a whole directory and pushed another session's work (RL-25). Spec
  status lines lagged the code (spec README). The My Foods OCR path dropped earlier turns'
  photos (LR-06). The RL-21 preflight script runs the pre-tag checks in one command.
- Alternatives: rely on the release workflow alone (finds these only after the tag, one at
  a time, as here); a written checklist without a script (easy to skip a step).

## 2026-12-11 Make room for the PK-06 label block: app actions and choices go non-strict (CL-05e, CL-05f)

- **`request_app_action` and `ask_choice` become non-strict; `propose_food_entries` stays
  strict. `label.per_100[].nutrient` is a plain string the app checks.** Why: the
  pre-release live check (CL-05f) for v0.12.0 failed every food-chat request with
  `grammar_too_large`, though the local CL-05c counts passed. A live probe of variants
  showed the v0.11.0 food-chat tool set was already at the API's compiled grammar limit:
  every label block was rejected, even one with two string fields, and making only one of
  the two tools non-strict was not enough. With both non-strict, the full label block is
  accepted. Both are already validated by the app before anything acts on them, so a
  malformed call costs a correction round trip, not bad data; the lookup tools made the
  same trade (2026-12-08).
- Alternatives: make `propose_food_entries` non-strict (accepted by the API, but it is the
  tool whose values reach Health Connect); ship without the label block (loses PK-06 to
  PK-08 in the chat); shrink `propose_food_entries` by moving rarely used nullable fields
  into `extra_nutrients` (frees real budget and keeps every tool strict, but changes the
  core proposal contract; a candidate for a later release); route each message to a
  subset of tools (an extra call per message, and it breaks the cached tool prefix).
- Cost: the food chat now fits with little to spare, so the next field added to a strict
  food-chat tool will likely exceed the limit again; the live check catches it before a
  release.

## 2026-12-11 Incremental, continuous Drive sync (spec 32)

- **Replace the daily full-file Drive backup with per-device change segments, daily
  snapshots, and photos stored once by hash.** Why: every change re-uploaded the whole
  library (one new chat on 12 MB sent 13 MB), photos as base64 made up most of it, and a
  once-a-day Wi-Fi job could lose a day of logging. Segments are a few KB, so they can go
  up within a minute on any network. Each device writes only its own files, so a second
  phone or the future `/app` website can read and merge without Drive write conflicts.
  Snapshots keep the 5 daily restore points users have today, so an accidental delete,
  which sync would otherwise carry forward, can still be undone.
- Alternatives: keep full files and only upload more often (still sends the whole library
  each time); one shared database file in Drive (two writers overwrite each other);
  storing data on the Ahaarly server (spec 19 keeps chats and photos off PostgreSQL);
  Drive's own revision history (one file per library still re-uploads everything).
- Cost: a change log table with SQL triggers, a string id for `usage_log`, and a second
  format beside the manual export file. Phase 2 (merge, other devices, website) stays
  Draft until DS-Q1 is tested.

## 2026-12-11 Motion and feedback rules from a UI tips review (LK-14 to LK-19, WS-07)

- **Take seven of ten common UI tips into the app spec, and three into the admin.** Pulse
  to confirm, expand the same element, cross-fade icons, staged focus, less motion for
  frequent actions, Hick's law and the 400ms Doherty threshold each fill a gap: saves felt
  silent, the card-to-summary change and Send/Stop swap had no rule, and nothing set a
  response time. Fitts's law was already covered by the 48dp targets (LK-13). Rubber-band
  overscroll stays Android's own effect rather than a custom bounce, in keeping with "no
  bouncing". Masked reveals are not taken: no hero imagery or entrance moments need them.
  The admin takes the save pulse, three actions per row and the 400ms server answer; the
  public site has nothing that needs them.

## 2026-12-11 In-app updates download the APK from GitHub (SU-05a)

- **`latest.json` points `apk_url` at the GitHub release asset; the website keeps its own
  `/downloads/` copy.** Why: on Cloudflare's free plan the site's APK path is served from
  Paris for Indian users and crawls at 10-30 KB/s, while the GitHub release CDN is fast,
  and the repo is now public so release assets need no sign-in. The manifest's size and
  SHA-256 still gate the install, and the app's allow-list (UP-08) already accepted GitHub,
  so no app change is needed and installed versions follow it from the next tag.
  Alternatives: an S3 bucket in `ap-south-1` behind CloudFront for `/downloads/` (the
  longer-term fix, more setup), or a paid Cloudflare plan. Cost: in-app downloads leave
  the OB-L16 counts. Revisit before the Play release.

## 2026-12-11 Make the repo public and run CI on every push again (RL-03a, RL-18)

- **The repo is public, and CI runs on every push and pull request again, with the
  changed-area rules.** Why: standard GitHub-hosted runners cost no Actions minutes on a
  public repo, so the tag-only CI from earlier today is no longer needed and only made
  breakage on `main` surface late. The repo was always run as if public (RL-18); a full
  history scan before switching found no secrets or personal data. Commit author emails
  and existing Actions logs (AWS resource names, no secrets) became public and were
  accepted. Releases go back to testing the tagged commit themselves without waiting for
  branch CI (RL-05a).

## 2026-12-11 Run CI only on release tags (RL-03a)

- **No workflow runs on branch pushes, merges or pull requests; the full CI runs as the
  first stage of each tagged release.** Why: CI on every push to `main` used up the free
  GitHub Actions minutes for the month, and most pushes are small changes that ship only
  at the next tag. The release now validates the tag, runs every CI check on the tagged
  commit, and only then builds, publishes and deploys, so nothing reaches users untested.
  The changed-area rules are dropped because a release always runs everything. Checks the
  CI stage already covers are not repeated in the release build jobs. Cost: a broken
  `main` is found at tag time or by a local run, not at push time; a manual CI dispatch
  remains for when a check is wanted before tagging.

## 2026-12-10 PK-06 strict label wire encoding

- Keep the proposal tool strict. Unknown label fields are absent on the wire and null in
  Kotlin. Encode per-100 nutrients as unique catalog-key/amount pairs, then convert to
  a map. Why: a nullable union per label field or an optional property per nutrient
  exceeds CL-05c/SK-24; an unrestricted JSON map also defeats the strict contract.
  The approved capture behavior and required facts are unchanged.

## 2026-12-10 One-pass packaged food capture (spec 31)

- Photos of a pack in the food chat now carry what they show: the app reads the barcode
  on the phone, checks My Foods and the catalog first, and Claude returns a `label`
  block with the label's own values. On confirm a complete product is saved to My Foods
  without a second AI session, and shared with the catalog without a question per item.
  Why: the old flow read the same label twice, asked to scan a barcode already in the
  photo, and never contributed chat products, so the catalog would not grow.
- Sharing is automatic while the existing switch is on (on by default, SC-Q2), with one
  note before the first send. Alternative considered: ask per item; rejected because
  most users would decline or ignore it and the catalog depends on these drafts. The
  safeguards stay: product data only, barcode seen on the pack, label values not edited
  or estimated, server validation and review.
- The app, not Claude, decides what is missing, and known fields are fixed facts.
  Claude is asked only for gaps, and the user only for what neither the photos nor
  Claude could read, one question at a time. Why: repeated and multi-part questions made
  the My Foods label session unreliable.

## 2026-12-10 Release review of v0.10.0..main (PRs #2..#25)

- Google sign-in runs inside the account admission lock (GA-09) rather than the
  deletion lifecycle's serializable retry. Both rewrote the endpoint; the two
  transaction helpers cannot nest. The admission lock is a share-row-exclusive lock
  on `identity.users`, and every deletion path writes `users`, so sign-in, cancel,
  start-new and operator deletion stay serialized. Deletion endpoints keep their
  serializable retry. Alternative: a serializable sign-in with the table lock inside
  it; rejected as two retry models for one row.
- **Log again** copies are local, like quick entries, so they are not reportable
  (RP-01). A copy carries no model or prompt version to report.
- The barcode web search prompt and tool join the CL-18 fingerprint. The prompt text
  is unchanged since it shipped in no release, so `2026-12-10.4` is re-pinned rather
  than bumped.
- AI reply reports use only their per-account limits (RP-03, PB-10), not the sign-in
  per-IP bucket, and their `429` carries `Retry-After` like every other limit.

## 2026-12-10 Cited barcode web fallback (SC-04, SC-06, SC-07)

- Verified Anthropic Java v3.17.0 BetaToolUnion/BetaWebSearchTool20250305 and
  official web-search API docs (https://platform.claude.com/docs/en/agents-and-tools/tool-use/web-search-tool).
  Isolate one call, max three searches, no chat/profile/food log context. Require
  provider search-result URL, final citation and quoted exact GTIN evidence on that
  page. Fail closed when source or values are incomplete. Why: prevent guessed
  product variants from entering the shared catalog. User verifies page and values.
- Reuse review/editor and existing background draft submission. Explicit sharing,
  settings/account checks, and confirmed catalog miss before submission; no automatic
  publication. Manual nutrition/identity changes invalidate web provenance. Token
  usage recorded separately; search tool fees are additional and not in token totals.

## 2026-12-10 Barcode nudges (SC-19)

- Store local dismissed product identity hashes in DataStore, independent of serving
  amount. Ahaarly's local library belongs to one verified account. No sync, telemetry
  payload or schema migration. Different pack sizes remain separate. Existing linked
  saved foods suppress the nudge. Manual Add barcode remains accessible in details.
- Scan directly with the existing scanner and validated manual fallback. Confirm
  association and reject duplicate codes; do not replace values with catalog lookup.
  Day entry opens a separate local My Foods review without auto-sending to AI. Only
  an actual label read with SC-07 consent and SC-18 match can queue a contribution.

## 2026-12-10 Skill validation (SK-02, SK-13, SK-18, SK-30..31)

- Introduce typed core validation results with field path, stable issue code and
  readable reason. Use repository-provided link facts instead of Room in validators.
  Keep existing readable error strings for compatibility and add structured details
  to typed rejections. Validate a single terminal tool call, reject invalid turns
  before persistence, and answer all rejected calls with matching tool IDs.
- My Foods updates cannot silently remove stored nutrient values; require explicit
  user removal intent and matching explanation. Preserve absent optional identity
  metadata when updating unless the user explicitly requests removal. Share the
  correction budget policy across both chats and test it independently.

## 2026-12-10 Account capacity (GA-09..11)

- Nullable waitlisted timestamp on users, existing rows grandfathered. First admitted
  sign-in uses SignInCount=0 to retain isNewUser. Serialize admissions in PostgreSQL
  with a transaction-scoped lock, including manual and periodic reconciliation.
  Existing admitted users remain admitted even if cap falls. Manual admission is
  limited to available capacity; configure Accounts:Cap on the VM first.
- Store only the pending account ID and queue position locally; no Google token,
  application session or access to local food data. Recheck with a fresh credential
  and expected account ID. No notification or email.

## 2026-12-10 Shared account request limit (PB-10)

- Use a singleton partitioned fixed-window limiter after session authentication and
  before activity writes, keyed by verified user ID, not token or IP. All authenticated
  app routes share 60/minute by default; sign-in retains 20/minute/IP. Replacing the
  old IP lookup bucket avoids shared-network contention. Configurable on the single
  origin, no new persistent data; revisit distributed enforcement before multiple
  replicas. Return 429, rate_limited, no-store and Retry-After in seconds.
- Keep the catalog's separate UTC daily draft quota. Android foreground sign-in,
  barcode lookup and seeding show retry timing; background draft/profile work retains
  pending data. Future hosted AI 20/minute and daily AI cap remain spec 24 work.

## 2026-12-10 Local personalized starters (EC-01..02)

- Use the same deterministic example builder for quick-entry help and daily empty chat.
  Rank saved food IDs by local time band in a bounded 30-food-day history; choose
  the most frequently logged amount/unit, tie-break by recency, and round-trip
  candidates through the quick parser. Ignore deleted/ambiguous foods and drafts.
  Water uses the configured glass volume; yesterday follows the 04:00 food day.
- No API calls, no network or new data storage. Recompute locally as the clock,
  log, saved foods or settings change. A tap only fills an empty composer.

## 2026-12-10 Card follow-ups (FU-01..05)

- Local Log again re-reads logged entries by ID, includes linked hydration,
  allocates fresh identities and persists a complete local proposal turn atomically.
  Preserve review, prior tool results and subsequent CL-08 replay; no AI or usage call.
- Day log snapshots contain entry references and readable rows. Older cards without
  references keep their original summary. Change prefills editable text and selected
  IDs; it never sends. Save to My Foods uses the existing editor, not a direct write.
- Keep historical receipt dates, use current local time on selected food day for copies,
  and disable chips while busy or in review. Local copy marker excludes reporting when
  merged with RP-01. Why: avoid accidental edits, duplicate sync IDs and phantom logs.

## 2026-12-10 Saved food information cards (SK-60..64)

- Reuse request_app_action query and validate exact full/short ref or normalized name/alias;
  reject ambiguous matches and ambiguous variant guesses using the existing SK-26 evidence.
  Store a local snapshot in the action payload for historical display, not AI-supplied
  nutrients. Follow-ups resolve the current saved food by ID. Why: accurate historical
  cards, no schema migration, no food log or Health Connect write from showing a card.
- Prompt and tool schema change requires a new CL-18 version/fingerprint when integrated
  with the pending prompt versioning PR. FU-02 saved-food buttons share the existing
  editor and composer; remaining follow-up actions belong to the next PR.

## 2026-12-10 Stop reply (SR-01..03)

- Cancel only an active, durable unanswered turn; never cancel review confirmation
  or sync. Make blocking stream reads interruptible and guard the final commit.
  Preserve displayed partial text in a local-only chat action on the unanswered
  user turn (or saved My Foods turn); never include it in API blocks or diagnostics.
  Remove it on successful Retry/Discard. Completed API usage rows remain.
  Why: avoid late proposals and preserve retry semantics without a Room migration.

## 2026-12-10 Optional AI onboarding (ST-16..ST-19)

- Gate the first signed-in screen on a per-account ai_setup_v1 notice; use the existing
  encrypted key entry and model refresh. Skip is valid without a key. Existing users
  with a key see the disclosure once and Continue. Show the pricing-link fallback
  from UL-08 until representative samples exist. API keys URL checked against
  https://platform.claude.com/docs/en/get-api-key on 2026-12-10.
- Resume an explicitly staged send only after a newly saved key verifies; no automatic
  send on skip, back, failed verification or ordinary Settings visits. In My Foods, offer
  manual entry independently of the AI chat. Preserve draft contents on setup navigation.

## 2026-12-17 Catalog sharing is automatic, including OCR reads and saved foods (PK-17a)

- **Why:** the operator scanned and saved products in My Foods and still got a "Submit for
  review" dialog. Cause in code: automatic sharing (PK-17) only accepted labels read by
  Claude (`claude_text`, `claude_image`); local OCR reads (`ocr_rules`, the free path) were
  excluded pending LR-10 calibration, and foods saved earlier fell to a manual button with a
  confirm dialog. A manual step gets perhaps one in ten users; an on-by-default switch
  gets most, and the catalog only grows if data arrives (SC-Q2).
- **Decision:** OCR reads are eligible (not for seeding); an automatic sweep queues saved
  label foods with no receipt; the dialog goes; the Settings switch is the only control.
  Review in `/admin` (SC-10) is the quality gate and sees the reader path.
- Alternatives: keep OCR excluded until the 50-pack calibration (slow, starves the catalog);
  prompt once per session (still a manual step). Terms impact: privacy wording only.

## 2026-12-17 Unbundled ML Kit in the Play flavor (UP-11)

- Measured: Play AAB 44.77 MB to 16.28 MB; no `libmlkit_google_ocr_pipeline.so` or `libbarhopper_v3.so` in it; merged play manifest has the DEPENDENCIES meta-data; `testPlayDebugUnitTest` passes. Device acceptance (first-use model download, offline) pending.
- Operator chose smaller Play downloads over offline-from-install OCR and scanning: models
  come from Google Play services after install. Site flavor stays bundled. armeabi-v7a stays
  in the site APK for now (SZ-Q1). Alternatives: bundled everywhere (16 MB per ABI more);
  unbundled for site too (breaks devices without Play services).

## 2026-12-17 Site APK without x86 libraries (UP-10)

- Measured with unsigned release builds: site APK 77.99 MB to 42.53 MB after excluding
  `x86` and `x86_64` from the site release variant (packaged libs: arm64-v8a and
  armeabi-v7a only, checked with `unzip -l`). Play AAB 44.77 MB, unchanged (Play splits
  per ABI). Remaining big parts: ML Kit OCR pipeline 11.1 MB and barcode 4.9 MB per ABI,
  dex 12.5 MB. Not done, need the operator: drop armeabi-v7a (SZ-Q1), unbundled ML Kit
  for the Play flavor (behaviour change: first-use model download).

## 2026-12-17 Command verbs are quick-entry fillers (QE-02a)

- **Why:** the operator's first hosted-AI day (10.84 credits, 18 calls) showed "add 250 ml
  water" costing a full chat call (about 20,400 input tokens, cache write, 0.25 credits)
  although QE-01 reads "250 ml water" with no AI. The parser's filler list had "i had",
  "drank" and "ate" but not "add" or "log". Fix is vocabulary only: leading command verbs
  are ignored; the rest of the message must still be fully understood (QE-03).
- Alternatives: let Claude decide (what happens today, costly); a general natural-language
  parser (guesses, breaks QE-03 all-or-nothing). Terms impact: none.

## 2026-12-10 Deterministic quick entries (QE-01..07, ST-20)

- Match the whole text against explicit local grammar and the unique saved-food
  name/alias, scaling only supported units; unknown portions fall back to AI or
  local help. Preserve review and confirmation and use no API calls or auto-title
  for local entries. Use local-only empty API blocks for help pairs and an explicitly
  marked local proposal with existing tool-result structure for later corrections.
- Legacy required macro columns are zero when omitted; attach a note identifying
  unprovided macros rather than estimating them. Glass size defaults to 250 mL,
  is stored locally and included in backup; use existing DH-10 volume validation.
- OCR and first-run AI setup remain separate requirements. No-key staged photos
  stay in the draft instead of being discarded.

## 2026-12-10 Own-key cost estimates (UL-06, UL-08)

- Official USD list prices checked at https://platform.claude.com/docs/en/about-claude/pricing
  and https://www.anthropic.com/claude-haiku-5-5. Use exact model IDs, five-minute
  cache-write rates and model-specific cache-read rates, including the Haiku 5.5
  100k input-token threshold. Never guess unknown prices.
- A logged meal is a distinct confirmed food-day/meal-type group, not a food item or
  an API call. All period spend divided by these groups is an approximate average.
  Unknown prices suppress the average. Repeated snacks are grouped; label this.
- Check prices for each release before tagging; the release workflow requires a
  check date no earlier than the tagged commit's UTC date. No measured representative
  day/photo sample is available yet, so AI setup uses the approved pricing-link fallback.
  UL-07 credits remain outside this change.

## 2026-12-10 AI reply reporting (RP-01..RP-06)

- Play policy checked 2026-12-10: https://support.google.com/googleplay/android-developer/answer/13985936
  requires in-app reporting and using reports to inform moderation. Re-check before submission.
- Reports contain only the selected visible reply and readable proposal summary,
  reason, optional comment, and actual model/prompt/app version. Unknown historical
  provenance remains unknown. A random request ID makes retry safe without sending
  chat identifiers. Five submissions per account per minute; explicit retry, never
  background sending. Review removes the account link; audit retains only the report
  reference and operator action, not reply text or reporter identity. Account deletion
  unlinks reports via the user foreign key. Why: privacy, moderation and abuse control.

## 2026-12-10 AI prompt policy and provenance (CL-16..CL-18)

- One shared food-scope and untrusted-data policy for food chat and My Foods;
  the title prompt treats the transcript as data only. Preserve user-requested
  edits and existing tool validators.
- Persist actual model/version on completed assistant messages as well as usage
  rows so reports (RP-03) do not infer provenance from a clearable usage log or
  the current app version. Historical metadata remains unknown.
- Pin effective static prompts, tool lists and expanded schemas in a JVM test.
  Live behavior checks use invented data and the existing opt-in Claude suite.

## 2026-12-10 Explicit APK delivery cache and download checks (SU-08)

- Preserve first-party signed versioned downloads; explicitly enable edge caching for
  APK GET/HEAD only, respect origin TTL, and avoid caching missing files. Verify range
  responses, checksum and transfer time independently of the app. Why: avoid repeated
  origin transfers and detect regressions; cache eligibility alone does not prove a hit.
  Alternatives: R2 migration (deferred pending measurements), reverting the custom
  scanner (not part of a delivery fix). The APK grew from 8,937,533 bytes at v0.4.0
  to 31,799,346 at v0.5.0, which introduced CameraX and bundled ML Kit recognition.
  Investigate package contents separately before changing scanning behavior.

## 2026-12-10 Account deletion record retention (GA-L3, GA-L7)

- Keep pending requests only until resolved; cancellation removes the request. On deletion,
  retain the minimal subject hash and dates for 90 days, then purge daily and on sign-in.
  Why: support the requested re-registration window without retaining email or profile.
  Alternatives: indefinite audit records (rejected: unnecessary account-linked data).
- GA-L7 takes precedence over PB-15 for the minimal deletion record; no actor metadata
  is kept. GA-L4 permits Google's Identity Services script only on the deletion page,
  as an explicit exception to SU-04 for verified deletion without an app session.

## 2026-12-10 Health Connect sharing with Anthropic (HX-03, HX-04)

- [Google Play's Android Health Permissions guidance](https://support.google.com/googleplay/android-developer/answer/12991134)
  requires explicit, informed consent before sharing health data with a third party. Ahaarly
  requests consent for each kind before allowing Claude lookups, even when Health Connect
  read access was previously granted. The disclosure names Anthropic, the daily summaries
  sent to it, and where the summaries are stored. Historical lookup results stay in the
  local chat and its backups. Ahaarly replaces those results with an explanation before
  sending the conversation in a later turn.

## 2026-12-10 Dashboard connection icon and compact cards (DH-17..DH-19)

- **Health Connect state is a header icon, not a line in the card.** Why: the body kept
  room for a message that might appear, which left large empty areas, and a message that
  appears or goes away moves the layout. A fixed icon slot before the existing header icons
  changes nothing else when it appears. Alternatives: keep the reserved space (rejected:
  looks broken); show the message only when settled without reserving space (rejected:
  layout shift, DH-07a).
- **No "Logged" label on fiber and no plain-water line on the Hydration card.** Why: both
  explained a detail most visits do not need; the detail pages already show sources,
  partial reporting and the plain-water subtotal.

## 2026-12-10 One outcome card per turn and a coloured totals strip (OC, TS)

- **Every outcome of a turn goes in one card, one row each, with Health Connect status
  once at the foot.** Why: logged food, drinks and the My Foods offer each had their own
  look and spacing, and "Synced to Health Connect" repeated under every line. One receipt
  shape is easier to scan and quieter. Alternatives: all outcomes as plain lines with no
  card (rejected: they blend into Claude's text); one card per outcome (rejected: three
  boxes for one message).
- **The My Foods offer is a row in that card, not its own box.** Why: it is about the same
  item; a second bordered box made it look like a different message.
- **Totals strip: colour only on dots and a thin split bar.** Why: the series colours
  already mean protein, carbs and fat on the dashboard, so the strip teaches the same key;
  keeping text in `ink` keeps contrast. Alternatives: coloured figures (rejected: the
  light-mode series colours fail text contrast); a green band like spec 30's (rejected:
  the chat stays quiet, LK-02).

## 2026-12-10 Food log layout and chat menu alignment (FL-13..FL-16, PR-09, MN-01)

- **One plus in the Food log header replaces the two logging buttons.** Why: the buttons
  took a full row on every visit for an occasional action; a header plus with a two-item
  menu is cleaner and still one tap away. An empty day keeps both as buttons so the first
  entry is easy to find. Alternatives: a floating action button (rejected: it covers the
  last rows and the three-dot buttons); keep the buttons (rejected: clutter).
- **Dividers only between meals; entries in a meal are spaced, not ruled.** Why: a line
  under every entry made the list look like one long table and hid where a meal ends.
  Space groups a meal's entries; a divider marks the change of meal. Alternative: a card
  per meal (rejected for now: spec 30's table cards may cover it, and cards on cards add
  borders on a small screen).
- **Entry rows in three lines with kcal in a right-hand column and the source mark on the
  second line.** Why: names start on one edge, kcal reads down one column, and the amount
  no longer wraps into the name.
- **The chat menu has one 16dp inset, and the calendar's day number is centred in the
  calendar body.** Why: observed on a phone, the footer and the day number did not match the
  UI preview.

## 2026-12-10 The app takes the console look in its own greens (spec 30)

- **The app borrows the Developer Tools website's structure (header band, filled current
  item, icon tiles, tinted table heads, pills, meters), not its colours.** Why: the admin
  already uses that structure in Ahaarly's greens (WS-07); giving the app the same band and
  components makes the app, site and admin read as one product, and the patterns make
  pages easier to tell apart and tables easier to scan. Alternatives: copy the website's
  teal, lime and indigo (rejected: it is another product's look, and a second action colour
  weakens the one green primary); leave the app as it is (rejected: top-level pages look
  alike, and the chat menu does not show which chat is open at a glance).
- **No band on the chat screen.** Why: the chat is where food is logged, with the keyboard
  open; a band would take space from the conversation. Alternative: a smaller band on the
  chat (rejected for the same reason).
- **Band tokens are fixed shades of `primary`, the same as the admin's.** Why: one band
  across the admin and the app, with contrast checked once. Alternative: separate light and
  dark bands (rejected: `primary` already does not change between modes).

## 2026-12-10 The admin becomes an operator console (WS-07)

- **`/admin` gets a console shell (sidebar, header band, scrolling content, status bar)
  instead of the public site's header.** Why: the admin is used to work through lists and
  review drafts, not to read about the app. A fixed sidebar keeps the three sections one
  click away, a band names the page clearly, and compact tables, badges and tiles fit more
  rows on screen than the marketing layout. WS-03 still holds: the same tokens, DM Sans and
  transitions, so it reads as Ahaarly. Alternatives: give the admin the public site's header
  and page width (rejected: it wastes space on data pages and makes the admin look like a
  marketing page); a component library theme (rejected: scripts and a build step the
  server-rendered admin does not have, WS-06).
- **The band is the one place with derived colours.** Why: white and green type on
  `primary` itself fails contrast, so the band uses two deeper mixes of `primary`
  computed in CSS rather than new hex values, and the shapes use only Ahaarly's greens.
- **Admin icons follow IC-01** (Material Symbols by name, from a manifest), served as a
  same-origin sprite, so the strict content security policy is unchanged.

## 2026-12-09 Ideas from reviewing another Claude chat assistant

A review of a web-based Claude assistant (a tool loop over an MCP server, with
approval cards) found patterns Ahaarly lacked. Only the ideas are taken; no code.

- **Icons come from Material Symbols by name, through one manifest and one registry
  (IC-01..IC-07).** Why: the drawables were copied or drawn by hand one at a time
  (the Food log plate is hand-drawn), so nothing kept them in one style or checked that a
  kind always used the same glyph. Naming icons in data, with fixed glyphs per food kind
  and per status, keeps them consistent and makes a new icon a one-line change.
  Alternatives: bundling the Material Symbols variable font and drawing glyphs by
  ligature (rejected: several MB for a few dozen icons, and the preview sprite reads
  drawables); keep hand-made drawables (rejected: the drift this fixes). The plate stays
  as the one listed exception until a symbol replaces it.
- **Outside text is data, never instructions (CL-16).** Why: the system prompt had no
  such rule, while label OCR, shared-catalog names and Health Connect data now reach
  Claude, and some of that text is written by other people. The validators already
  gate every write; the prompt rule stops Claude acting on planted text before that.
- **Claude stays on food (CL-17).** Why: the prompt never said what is out of scope. On
  hosted credits an off-topic essay costs Ahaarly money; with an own key it costs the
  user. A one-sentence decline costs little and keeps the chat open. Alternative: a
  classifier call first (rejected: a call and latency on every message, MR-01).
- **A pinned prompt version on usage rows and reports (CL-18).** Why: prompt changes
  were invisible after the fact, so a bad reply in a report could not be tied to the
  prompt that wrote it. A hash test forces the bump.
- **`pause_turn` and unknown stop reasons are treated as interrupted (CL-10).** Why:
  CL-10 listed only four reasons; Ahaarly sends no server-side tools, so continuing the
  loop (what a server-tool assistant does) is not needed, but the reason must not fall
  through to "complete".
- **Stop a running reply (SR-01..SR-03).** Why: a long or wrong reply could only be
  waited out, since the composer is held until the turn ends. A stopped turn reuses the
  interrupted-turn rules, so nothing half-done is replayed or saved.
- **App-built follow-up buttons on cards (FU-01..FU-05).** Why: common next steps
  (change it, log it again) took typing. Buttons that fill the composer rather than send
  keep me in control of the wording; **Log again** needs no Claude call at all.
  Alternative: Claude-written suggestions (rejected: costs tokens and its labels could
  promise actions the app does not have).
- **Starters in an empty daily chat (EC-01, EC-02).** Why: a blank chat gives no hint of
  what works, above all without a key. The QE-04 builder already makes examples from my
  own data; showing them up front costs nothing.
- **Show saved values on an app card, not in Claude's text (SK-60..SK-64).** Why: asked
  "how much protein in my oats", Claude answers by retyping the stored figures,
  which it can misquote. A card built from the database, plus a rule not to repeat its numbers,
  makes the figure come from one place. `show_food` reuses `request_app_action`'s
  `query`, so no strict-schema budget is spent.

## 2026-12-10 Static public site, React for the signed-in pages (WS-02, WS-06)

- **The public site stays static; seamless navigation comes from cross-document view
  transitions and prefetch.** Why: it is a few pages that must load instantly, rank in
  search and work without JavaScript. A React site would need pre-rendering to match that,
  which is a build pipeline for pages that rarely change.
- **`/admin` and a later web app at `/app` become one React and TypeScript application.**
  Why: the admin console will keep growing (review, diffs, bulk actions, search), the web
  app needs a real client, and both are behind a login where search does not matter. One
  codebase shares components between them. The shared tokens (WS-03) and transitions make
  the static site and the React pages feel like one product without sharing code.
- **The move happens when admin first needs real interaction, not as a rewrite.** Why: the
  server-rendered admin runs no JavaScript at all, which is its strongest protection. A
  React admin keeps that bar with own-origin scripts only, pinned dependencies and the same
  Access and same-origin checks on its JSON endpoints.
- Alternatives: React for everything (rejected: worse first load and search for the public
  pages); keep server-rendered admin forever (rejected: it does not scale to the planned
  tools or share anything with a web app).

## 2026-12-10 `/admin` settings come from GitHub (PB-07, SC-11)

- **The admin allowlist is a `production` environment secret, and the Access issuer and
  audience are environment variables, delivered by the API deploy.** Why: setting them
  by hand on the VM is easy to forget, and the allowlist empty means even the operator
  is locked out. Delivering them with each release, like the telemetry secret, keeps
  one place to change them and lets a rollback keep the settings it was deployed with.
  The email is a secret so it never appears in logs; the issuer and audience identify
  the Access application and are not secret. Alternative: write them into
  `runtime.env` from the workflow (rejected: it edits a hand-managed file and a
  rollback would not restore the old values).

## 2026-12-10 Database schemas, UUIDv7 IDs and row metadata (PB-13..PB-16)

- **Tables live in per-area schemas** (`catalog.*`, `identity.*`), singular schema and
  plural tables. Why: the flat `public` names (`catalog_products`, `user_sessions`) carried
  the area in every name and mixed areas in one namespace. `identity` instead of `user`,
  because `user` is reserved in PostgreSQL and would need quoting in every statement.
- **Products are keyed by a UUIDv7 `Id`, with barcode a unique optional column.** Why:
  foods without a barcode may enter the catalog later (SC-Q3). For now every entry path
  still requires a barcode, so no behaviour changes. Alternative: keep barcode as the key
  (rejected: a later change of key touches every reference).
- **New record IDs are UUIDv7.** Why: time-ordered keys index better and sort by creation.
  The anonymous telemetry install ID and sync nonces stay random v4, because a v7 ID
  reveals when it was made.
- **Revisions, drafts, audit entries and draft quotas stay as tables.** Why: revisions
  serve `/admin` history; drafts hold proposals apart from approved rows; the audit keeps
  before and after values, which last-writer metadata cannot; the quota survives the
  account ID being cleared at review (SC-10).
- **Row metadata is set by the database context**, with actors `app` and `system` instead
  of account IDs, so SC-10 holds. Only the server tables get it; the phone's Room tables
  are single-user and unchanged.
- The two catalog migrations that were never released are replaced by one migration that
  also moves the live user tables.

## 2026-12-10 Saved-food provenance and the seeding loop (SC-16, SC-17)

- Store provenance inside the existing My Foods document, which is already backed up.
  Older documents decode as unknown. Editing the underlying product or nutrient facts
  manually changes provenance. An equivalent weight or alias edit preserves it.
- Seeder access comes from the signed-in catalog capability. Seed products go straight
  from label review to draft intake and return to the scanner after acceptance.

## 2026-12-10 Approve drafts from the site or MCP (SC-12, SC-25, SC-26)

- Android and MCP product submissions enter the review queue. The operator can correct
  and approve any pending revision through the site or MCP. Both use the same
  publication transaction. The approval action names the exact revision being reviewed.

## 2026-12-10 Separate draft editing from approval (SC-07, SC-12, SC-25)

- Keep pending proposals and approved versions in separate tables with the same product
  fields. Editing a proposal creates a new pending ID so an earlier review cannot approve
  values the reviewer has not seen. Admin can publish directly or save a draft.
- The MCP tools can read pending drafts and revise or withdraw their own drafts.
  Android's label photo flow submits product values for review after user confirmation.

## 2026-12-10 Shared catalog implementation details (SC-09, SC-14, SC-23..SC-26)

- The catalog and Android use the same nutrient definitions. Validation allows label
  rounding and macro energy differences within 25 kcal or 25%. Review protects against
  stale writes by requiring the expected product version.
- Managed OAuth lives at Cloudflare Access. A signed service client ID can map to an
  allowlisted operator on the MCP route. Browser writes still require the site Origin.
- Record the first public lookup before returning a product. Require retirement and a
  second confirmation before permanent deletion. The old lookup route remains a miss
  for pre-upgrade clients that display the old attribution in code.

## 2026-12-09 Catalog management in `/admin` and an operator MCP server (SC-21..SC-27)

- **`/admin` gets a product list, search, add, edit and retire.** Why: the operator needs
  to fix and add products quickly, not only approve drafts. Retire instead of delete keeps
  version history and lets a mistake be undone.
- **An MCP server behind the same Cloudflare Access and allowlist as `/admin`.** Why: the
  operator can read label photos in any AI chat app within that app's own allowance and
  add products without spending Ahaarly's AI budget. One access rule for both routes.
- **MCP writes become operator drafts, approved in bulk.** Why: an AI can misread a label
  digit; a quick bulk approval is cheaper than a wrong value served to every user.

## 2026-12-09 Code to change to match the spec (found while naming tests)

- **The dashboard moves to the shared number formatter (ND-01, ND-02).** It formatted
  every number to one decimal with locale grouping, so kcal and mL could show decimals.
  The spec wins; grouping moves into the shared formatter. Alternative: let the dashboard
  keep its own, rejected because the same value would read differently on two screens.
- **Restore falls back to the default for an unknown setting (BK-22).** The code refused
  the whole backup for an unoffered photo retention value. The spec wins.
- **Validators move from the chat repository into `core/` (SK-02).** Why: they mix Room
  calls with pure checks, so SK-13, SK-18, SK-30, SK-31 and HC-20 cannot be unit-tested on
  the JVM. A refactor with no behaviour change, followed by the missing tests.
- All three are code work for the next session; the specs are already right or updated.

## 2026-12-09 Ahaarly is a public app; Google Play is in scope (PL-Q1)

- **Grafana is the one place to watch Ahaarly (OB-L10..OB-L12).** Why: alerts must run
  when nobody is looking, and the business numbers live in PostgreSQL behind `/admin`,
  which no connector reaches. The heartbeat sends daily totals to Grafana and one
  overview dashboard sits on top. An artifact dashboard built from connectors was
  considered: it cannot alert and cannot see accounts or credits; it may come later as a
  summary view of Grafana.
- **Usage shows an estimated cost for own-key users (UL-06..UL-08, PL-Q16).** Why: public
  users paying Anthropic want to know what Ahaarly costs them. A shipped price table,
  checked against Anthropic's pricing page each release and dated, keeps the estimate
  honest; unknown models show no figure rather than a guess. Credit users see credits.
- **Drive backups stay without app-level encryption (BK-11, PL-Q13).** Why: a key kept
  only on the phone is lost exactly when a restore is needed, and a user passphrase that
  is forgotten makes the backup unreadable with no recovery. The folder is private to
  Ahaarly and Google encrypts it; this is disclosed plainly.
- **Open beta in India with a server account cap and waitlist (M10c, PL-20..PL-23,
  GA-09..GA-11).** Why: limits sign-ups while the VM, the operator's review time and the
  starter-credit budget are unproven; the server cap works for both builds and does not
  depend on Play settings, and a waitlist keeps people who arrive while full. Credits go
  on sale with the open beta, so the review key retires there.
- **Per-account limits, a load test and alerts before production (PB-10..PB-12, PL-Q11).**
  Why: with credits, every AI request from a credit user crosses one Lightsail VM, and
  the proxy mostly holds open streams, so concurrency, not CPU, sets capacity. Limits
  start conservative and are tuned from the load test.
- **Credits ship with the production launch (M10b, spec 24).** Built and tested during
  the 14-day closed test, priced from its usage data, and on sale from the first
  production release. Why: most Indian users will never set up an Anthropic key, so
  without credits the main feature would not reach most early users, and a weak start
  is discouraging. Cost: production waits for credits to be ready. Earlier the same day
  this was planned as M12, after launch; changed on reflection.
- **The credits backend is a thin proxy (HA-02).** Why: a second copy of routing, skills
  and validators in .NET would drift from the app's. The proxy checks, forwards, meters
  and debits; it rejects other models, unknown tools and oversized requests so it cannot
  be used as free Claude.
- **Starter credits replace the review key from the production release (HA-06).** Why: new users and Play
  reviewers both see the AI without an Anthropic account. One grant per account and
  device limits abuse.
- **Credits on the Play build only at first (HA-07).** Why: Play Billing works only there;
  a site payment provider can come later.
- **The existing release key becomes Play's app signing key (RL-14, PL-Q9).** Why: with
  Play's own key, site and Play builds would have different signatures and site users
  would have to uninstall (and restore a backup) to move to Play. A separate upload key
  signs what CI sends. Alternative: a Play-generated key, simpler but splits the users.
- **`site` and `play` flavors from one tag; CI uploads to the internal track only.**
  Why: one version number everywhere, and a person promotes each release in Play Console.
- **Brand verification, not full OAuth verification (PL-06..PL-08, PL-Q8).** Why: the only
  extra scope, `drive.appdata`, is non-sensitive (checked 2026-12-09 on Google's Drive
  scope page), and a branded consent screen avoids putting off testers and users.
- **Eight Health Connect permissions for launch (PL-Q7).** Dropped body fat, exercise
  sessions and older history from both builds. Why: each permission needs a Play
  justification tied to a visible feature; these three only added context for Claude,
  and history reads draw the most scrutiny. They can return with a feature of their own.
- **Report action on AI replies (RP-01..RP-06, PL-Q6).** Why: Play's AI-generated content
  policy requires in-app reporting and acting on reports. Only the reported reply, a
  reason and a comment are sent, after a preview, because it is the one case where chat
  text leaves the phone. Reports share the admin allowlist, audit log and ID-removal rule
  with catalog drafts.
- **Minimum age 18, terms page, and an estimate note on AI values (PL-Q5).** Why: 18+
  keeps Ahaarly out of Play's Families policy and avoids verified parental consent for
  children under India's DPDP Act; the note sits where the estimate is read, not only in
  a policy page.
- **Signing in after deletion is handled explicitly (GA-L6..GA-L8).** A pending request
  can be cancelled at sign-in. A deleted account gets "We no longer have an Ahaarly
  account for you" and a choice to start a new one, instead of silently becoming a new
  account. Why: a silent new account is confusing and, under GA-08, would lock the user
  out of their own phone data. The server keeps only a hashed Google `sub` for 90 days to
  recognise the case; the phone keeps the same hash to rebind its data.
- **Account deletion on the web uses Google sign-in (GA-L4, GA-L5, PL-Q4).** Why: it
  proves the requester owns the account with the check the backend already has, and feeds
  the same review queue as the app. The endpoint takes the ID token once and creates no
  session. Alternative: email instructions, simpler but every request is manual.
- **Play reviewers get a spend-limited review key, not a demo mode (PL-01..PL-05, PL-Q3).**
  Why: reviewers must see the real AI working; a separate Anthropic workspace with a low
  spend limit caps the risk, the key lives only in the Play Console notes, and it is
  rotated after each review. A demo mode would be extra code showing fake behaviour.

- **Label photos are read on the phone first (spec 28).** OCR plus rules; when the rules
  are not sure, Claude gets the OCR text instead of the photo and asks for the photo
  (`request_label_photo`) only if the text is not enough. Why: a label is printed text, so
  on-device OCR is free and private, and text costs far less than an image. Claude stays
  the fallback so a doubtful label is never decided by rules alone. Meal photos are
  unchanged. Thresholds are tuned on the first 50 seeding products (LR-10).
- **Chat reads simple entries with fixed rules, with or without a key (QE-01..QE-07).**
  Why: "250 ml water", "lunch 600 kcal" and "2 roti" from My Foods need no AI, so users
  without a key can still log by chat, and users with a key get an instant, free answer
  (HA-10). A message counts only when all of it is understood, the rules never guess, and
  every entry still goes through the review card. One vocabulary catalog holds the words,
  including common Hindi ones, so it can grow with tests.
- **A new user can use the app without an API key (ST-16..ST-19, PL-Q2).** Why: most
  public users have no key, and a key wall at first launch loses them before they see the
  app. Only features that call Claude ask for a key, at the moment they are used, and the
  message waits until the key is saved. The cost note uses measured figures, never guesses.

- **Spec 00 describes a public app for users in India, distributed from the site and on
  Google Play.** Why: the app already has accounts, a backend and a shared catalog built
  for many users, and the Play questions (PL-Q2..PL-Q16) can only be settled once Play is
  a goal. Milestones M8 (readiness) to M11 (production) follow M7. Alternative: keep Play
  under Later, which left the launch checklist without an owner.
- **The site APK stays.** Why: existing installs update from it, and it does not depend on
  Play review.

## 2026-12-09 No third-party product sources; back photo first; seeding mode (spec 27)

- **Product sharing is on by default (SC-08, SC-Q2).** Why: only product data is sent,
  the submitter's ID is removed at review (SC-10), and the catalog only grows if sharing
  is the norm. A one-time note and the privacy policy say what is shared and how to stop.

- **No third-party product database or lookup API for now.** Why: FSSAI publishes no
  product data (FoSCoS lists food businesses only); GS1 India DataKart has no public API
  or reuse terms we could find; using another register's barcode-to-name mapping repeats
  the Open Food Facts problem. GS1 and brand files stay possible with written terms.
- **One photo of the back of the pack, the front only when the name is missing (SC-06).**
  Why: FSSAI rules put the nutrition table, ingredients, brand, manufacturer and licence
  number on the pack, so one photo usually gives everything.
- **Keep the FSSAI licence number in drafts.** Why: the operator can check a doubtful
  manufacturer on FoSCoS by hand.
- **No scraping retailer or delivery apps (Amazon, Blinkit, Swiggy Instamart).** Why:
  their terms forbid it, pages rarely show the barcode, and photos may show old labels.
  Manual use of a page is allowed only when the barcode is visible, recorded as a cited
  web source without its images (SC-20).
- **Seeding mode for the operator and invited seeders (SC-17).** Why: 1,000 to 2,000
  barcodes from real packs is a few store visits, and gives the catalog a start before
  users arrive.
- **Nudge for the barcode on every packaged food logged without one (SC-19).** Why: the
  barcode is the lookup key; without it a product cannot be found again or shared.

## 2026-12-09 No Open Food Facts at all; barcode match check and operator seeding (spec 27)

- **Drop Open Food Facts from the phone too (SC-02, SC-03, SC-05 removed).** Why: Indian
  coverage is thin, and dropping it removes the licence boundary, the IP disclosure, a
  Settings switch, and the rule that its data must never be contributed. Cost: an empty
  catalog at first, so every early scan needs a label photo and an AI call.
- **Seed by photographing products, not by scraping (SC-17).** Why: the operator's own
  label photos are the best data and carry no terms-of-service or licence risk. Retailer
  scraping is usually against their terms, and bulk web search by barcode matches poorly
  because Indian retail pages rarely show the code.
- **Check that the label photo shows the scanned barcode (SC-18).** Why: a barcode paired
  with the wrong product's label is the likeliest bad contribution.
- **My Foods records how each food was captured (SC-16).** Why: only label-photo and cited
  web foods can be contributed; older foods, including any from the current Open Food
  Facts lookup, are `unknown` and stay private.

## 2026-12-09 Own shared food catalog; Open Food Facts only on the phone (spec 27, Draft)

Partly superseded by the entry above: Open Food Facts is no longer used on the phone.

- **No import from Open Food Facts; Ahaarly builds its own barcode catalog.** Why: Indian
  packaged foods are thinly covered, the full export is too large for the VM, and every
  Indian pack prints its nutrition panel and ingredients, so a label photo is a better
  source. Alternatives: a filtered import (CS-O1), fan-out lookups (CS-O2).
- **The shared catalog holds only label-photo and cited web data (SC-01).** Why: sending
  Open Food Facts names and brands from every scan would rebuild their barcode mapping
  and bring our catalog under ODbL share-alike; AI guesses for a specific product are too
  unreliable to give everyone. Alternative considered: Open Food Facts identity plus AI
  filling the gaps, rejected for both reasons.
- **Open Food Facts is called from the phone and nothing from it reaches the server
  (SC-02).** Why: the rate limit applies per phone instead of to our one server, and we
  store none of their data. Cost: Open Food Facts sees the user's IP and barcode, so it is
  disclosed and can be switched off (SC-03).
- **Barcodes stay.** Why: matching a product by name is unreliable, and scanning is how
  someone finds out what is in a product, which is where label insight (SC-L1) is going.
- **`/admin` checks an email allowlist behind Cloudflare Access (SC-11).** Why: the
  backend verified the Access token but not whose it was, and `/admin` gains write
  actions.
- **A draft keeps the submitter's account ID until review (SC-10, SC-Q1).** Why: without
  it the daily limit and blocking a spammer are impossible; removing it at review keeps
  approved catalog rows unlinked from any person. Alternative: fully anonymous drafts,
  rejected because a per-IP limit is weak behind mobile networks.

## 2026-12-09 `replaces_entry_id` is required and nullable (SK-50)

- **Claude must state `replaces_entry_id` (an ID or `null`) on every item.** Why: with the
  correction hint in place, the live check still got a new entry for "actually it was 3".
  The field was the only optional one on a strict item, where every other field is
  required and nullable, so Claude skipped it. Alternative: the app-side duplicate check,
  kept as a fallback because it has to guess.
- **`replaces_open_proposal` is required too.** The next live run edited correctly, then
  answered "make it half" on an unsaved card without the flag, so it left two live cards.

## 2026-12-09 Confirmed results carry a correction hint (CL-08, SK-51)

- **A confirmed tool result adds `edit_hint` telling Claude to correct a saved item with
  `replaces_entry_id`.** Why: the live check (SK-32) showed Haiku proposing a corrected
  amount as a new entry even with the rule and the schema description in place. The hint
  sits beside the entry IDs at the point Claude decides. Alternative: an app check that
  rejects a new item repeating an entry from the meal just saved (rejected for now: it has
  to guess, and could block a real second helping).

## 2026-12-09 Save from chat goes through the My Foods AI session (MF-12..MF-15, SK-59)

- **Save to My Foods from chat seeds the temporary My Foods AI session with the logged item.
  Claude chooses one reference portion and scales the nutrients to it.** Why: copying the
  entry into the editor saved the eaten amount as the portion (250 ml of dal as the
  serving), often without a unit, equivalent or pack size, and values drifted. **Add food**
  in My Foods already gave good drafts. Alternatives: a fixed rule in the app (per 100 g
  or 100 ml), rejected because it cannot pick a bowl, roti or pack; or a smarter prefilled
  modal, rejected because it would be a second editor to maintain.
- **The app checks the scaling, Claude chooses the portion.** Choosing a household portion
  and its equivalent needs judgement. Scaling is arithmetic, so SK-59 checks it and
  allows a reasoned label override (MF-15).

## 2026-12-09 The Food log is fixed to its chat's day (FL-02, FL-12)

- **No date picker in the Food log.** Why: the log opened from a chat is a view of that
  chat's day. Moving to another date there showed a day the chat was not about. Each
  day already has its own chat for that. HC-20 day buttons now open that day's chat.
  Alternative: keep the picker but reset it on Back (rejected: still two ways to move
  between days).

## 2026-12-09 Fix a missing serving equivalent from chat (SK-25)

- Offer the editor from a review or from Claude's follow-up if the conversion failure
  left no review to open. Saving the equivalent changes future estimates and preserves
  the values already proposed or logged.

## 2026-12-09 Report proposal resolution after a pending result was sent (CL-08, SK-57, SK-58)

- A correction may supersede a proposal after the correction request already sent its
  `pending` tool result. Report the later `discarded` status and original tool-use ID as
  app context on the next user turn. This preserves the original request and avoids a
  second tool result for a call that has already received one.

## 2026-12-09 Dashboard never flashes Connect while it is still checking (DH-07a, DH-07b)

- **"Not checked yet" is a separate state from "not connected", and the check starts at
  app start rather than when the dashboard opens.** Why: on first open the cards showed
  **Connect** and then removed it once the permission check returned, which shifts the
  layout and looks like the app forgot the connection. Alternatives: a full-screen
  loading spinner (rejected: hides local totals that are ready at once), or a fixed delay
  before showing actions (rejected: still flashes on a slow check and delays a real
  **Connect**).

## 2026-12-09 Food log opens from the chat header (FL-01..FL-11)

- **Move the Food log from the chat menu to a header icon beside My Foods, opening on
  the open chat's day.** Why: each food day already has its own chat, so a separate
  dated destination in the menu repeated the chat's job; the log is a view of the day I
  am looking at. Replaces CHAT-Q5. Alternatives: keep both entries (rejected: two ways to
  the same screen), or show the log inline in the chat (rejected: it would push the
  conversation away and duplicates the totals strip).
- **Fix what a review of the current screen found** (FL-06 to FL-10): grouped headings
  overlapping their text, a fixed row of up to four text buttons per entry, Retry shown
  while a write is still running, no macros or meal subtotals on rows, and status text
  placed below the whole list.

## 2026-12-09 Edit a logged entry from chat (SK-50..SK-58)

- **Claude edits an entry by ID inside `propose_food_entries`, not with a new action.**
  Why: asking to change a logged food added it again, or needed a delete first, because
  no tool could say "this replaces that entry" and confirmed results carried no IDs. An
  optional `replaces_entry_id` reuses the card, editor, review sheet and validator, and
  keeps the strict-schema union count unchanged. Alternatives: an `edit_entry` app action
  (rejected: it would need its own nutrient fields and editor), or delete then re-add
  (rejected: two writes, a new Health Connect record, and the current failure).
- **The card says it is editing.** An **Editing** strip and **Was:** values make clear
  nothing new is being logged, so the review is not mistaken for a duplicate.
- **An unsaved card can be replaced** with `replaces_open_proposal`, so "make it half"
  before saving does not leave two live cards.

## 2026-12-09 Keep the CL-12 detail line beside FR-04 copy in the chats

- **Show the API's own message for request problems again, without storing it.** Why: the
  FR-04 rewrite replaced it with a generic "app problem" line, so a bad request could no
  longer be diagnosed from the screen (the point of CL-12). Only the reason code is
  persisted, so the line lasts until the app restarts. Alternatives: store the API message
  with the turn (rejected: keeps response text on disk), or drop CL-12 in the chats
  (rejected: telemetry alone does not carry the message).

## 2026-12-09 Restore impact, usage, and barcode recovery (BK-23, UL-01, BC-06)

- **Compare IDs to show the impact of restoring.** A food's logging date can predate
  when it was added to the log. IDs also work for older files and backups from another
  phone with a different clock.
- **Save usage as each response completes.** A lookup or correction can succeed and
  use tokens even if the next request fails.
- **Keep manual barcode entry available after a temporary catalog failure.** The
  validated code and any existing saved values can go straight to the editor.

## 2026-12-09 Retry unresolved chat turns (FR-01..FR-05)

- **Store a fixed failure reason with each unanswered message.** A retry keeps the
  original input and timestamp. Once it succeeds, the exchange goes after any newer
  completed exchanges so their stored tool calls and results can be replayed intact.

## 2026-12-08 A failed Claude reply must never block the chat (FR-01..FR-05, to build)

- **Record the requirement now and build it later.** Why: testing OB-06a on v0.5.5 with a
  wrong key showed "Key rejected, check Settings", and after fixing the key the day's chat
  stayed blocked. Every failure reason needs a way forward: retry with the fixed cause,
  discard, and an error that says what to do.

## 2026-12-08 Make Claude errors diagnosable from telemetry (OB-06a..OB-06c)

- **Claude errors carry status, a fixed reason code and the model tier; errors upload
  within a minute; release builds keep class names.** Why: the v0.5.0 grammar rejection
  reached Grafana as `unexpected:c10` at `gl8.L:767`, 13 times, with no status, no reason,
  obfuscated names, no mapping to decode them, and up to 15 minutes of delay. Alternatives:
  sending the API's error message (rejected: it may echo request content, CL-15); keeping
  obfuscation and decoding only with the mapping (rejected: the source is public, so
  obfuscation hides nothing and every reader would need the decode step).

## 2026-12-08 Check request shapes against the live API before releases (CL-05f)

- **A local, opt-in live check sends each request shape the app builds to the real API.**
  Why: v0.5.0 shipped a food chat request the API rejected as too large a compiled
  grammar, although the CL-05c union and optional counts passed; only the API knows the
  real limit. Alternatives: a tighter local heuristic (cannot match the server's
  compiler) or running it in CI (needs a paid key as a repository secret).

## 2026-12-08 Allow validated version tags in the production environment (RL-03b)

- **Keep `main` allowed and add `v*.*.*` as a tag deployment rule.** Why: after releases
  began triggering from tag pushes, the `production` environment's existing `main`-only
  rule rejected the migration stage before it could run. The workflow validates the
  semantic version and confirms the tag points to `main`.

## 2026-12-08 Automatically run releases when version tags are pushed (RL-05a)

- **A `vMAJOR.MINOR.PATCH` tag push triggers `release.yml`; manual dispatch from `main`
  remains available.** Why: tagging is the release action, and a separate manual dispatch
  added an unnecessary step. The release workflow itself tests and builds the tagged
  commit and gates deployment on those checks, so it does not need to wait for branch CI.

## 2026-12-08 Rename the UI preview folder to ui-preview

- **`figma-preview/` becomes `ui-preview/`.** Why: design work moved off Figma to this local
  HTML preview earlier today, so the old name pointed at a tool the project no longer uses.
  Earlier entries keep the old path as written at the time.

## 2026-12-08 Keep read-only lookup tools non-strict (CL-05e)

- **Only food proposals, app actions, and choices use strict schemas in the food chat.**
  Lookup tools keep their JSON schemas but are non-strict, and the app validates their
  arguments before reading. Why: Anthropic rejected the combined strict-tool grammar as
  too large; lookup tools are read-only and removing their strict compilation reduces
  grammar size without weakening write/action validation.

## 2026-12-08 Simpler Backup screen (BK-24)

- **One primary action (Back up now); restore, delete, disconnect and file export one tap
  away.** Why: the screen showed six buttons with equal weight. Daily use is Drive backup;
  restore and delete are rare and destructive, so they live in a sheet, and Disconnect
  moves onto the account row with a confirmation.

## 2026-12-08 Unsynced days as buttons (HC-20)

- **List affected days as buttons above the Food log instead of marking the date picker.**
  Why: the picker is a compact day stepper with no month grid to mark; buttons show every
  affected day at once and open it in one tap.

## 2026-12-08 Automatic model routing; telemetry, credits and catalog direction

- **No model or effort choice for the user; the app routes each message (MR-01..MR-09).**
  Deep tier (newest Sonnet) for turns with photos and for escalation after failed
  corrections; fast tier (newest Haiku) for everything else, with fixed effort. Why: users
  should not need to know models, a wrong pick broke every call (the ST-06a problem goes
  away), and on current prices the fast tier costs a small fraction of the deep tier for
  the bulk of messages, which matters for credits later.
- **Rules, not a classifier call.** Why: a Haiku "which model?" call before every message
  adds latency and cost, and photos are already a reliable signal. Revisit with OB-L2 data
  (MR-09).
- **Telemetry grows in priority order (OB-L1..OB-L9):** server account totals, AI cost per
  message, onboarding funnel, retention buckets, barcode misses, alerts, ANRs. OpenTelemetry
  waits until Claude calls go through the API. Why: these answer how many people use the
  app and what AI costs, without content or identifiers.
- **Hosted AI with Play Billing credits is the direction, not yet a plan (spec 24, Draft).**
  Bring-your-own-key stays free. Credits are priced per action from measured data.
- **Catalog sourcing stays open (spec 18, draft).** Why: the full Open Food Facts download
  is about 16 GB and the live API is rate-limited, so the choice between a filtered import,
  fan-out lookups, a collation job, and community products needs miss data first.
- **First market: India.**

## 2026-12-08 Audit of settings, sign-in, updates, barcode, chat, review and usage

- **Offer only models that can serve Ahaarly's requests (ST-06a).** Why: any listed model
  could be chosen, but older ones reject `effort` or strict tools, so every chat or title
  call would fail with a 400.
- **Persist chat drafts per chat (DC-17).** Why: drafts and staged photos lived only in
  the ViewModel and were lost when Android ended the app during a camera handoff, which
  HyperOS does often (R-04).
- **A minimum supported version (UP-10).** Why: nothing let the server tell an old app to
  update after an API change; server-backed features now say "Update required" while the
  on-device features keep working.
- **Usage purposes and loop rows (UL-01).** Why: the spec still listed summary purposes
  that no longer exist and said nothing about loop requests.
- **One save-suggestion rule (spec 13).** Why: CF-08 (3 confirmations) and spec 13
  (branded or repeat, once per conversation) disagreed; the code follows neither exactly.
- Sign-in session handling (GA-06), the update flow (UP-01..UP-09), barcode miss and error
  states (BC-06), and retry of an interrupted reply already match their specs.

## 2026-12-08 Audit of backup, Health Connect sync, dashboard and My Foods

- **Restore tolerates saved foods that fail current rules (BK-20..BK-22).** Why: restore
  validated every saved food with today's rules and refused the whole backup on one
  incomplete food. Tightening My Food rules (SK-16) would have made existing Drive backups
  unrestorable. Such foods now restore as **Needs review**.
- **Show Ahaarly's own records that have no local entry (HC-19).** Why: own-package records
  are filtered out of "Also in Health Connect", so records orphaned by restoring an older
  backup were invisible and could not be removed or re-added from the app.
- **App-wide unsynced count with Retry all (HC-20).** Why: Retry sync works per day, so a
  failed sync on a day I never reopen stayed failed silently.
- **Warn when Drive backups stop without an error (BK-14).** Why: the daily job can be
  held back by HyperOS (R-04) and the screen only showed errors.
- **My Foods chat keeps session photos in every request.** Why: the 12-exchange window
  could drop the turn holding the label photo after several corrections.
- The dashboard read paths and Health Connect paging already match spec 17 and 03.

## 2026-12-08 Questions with known answers use tappable options (SK-40..SK-46)

- **Claude asks with an `ask_choice` card: radio buttons for one answer, checkboxes for
  several, plus Other.** Why: picking a saved food, an entry, or a pack size by typing is
  slow and error-prone, and the typed answer was what the old keyword matching failed on.
  A selected value is an ID Claude already knows, so the next call is exact.
- Alternatives: app-built pickers outside the chat (rejected: the question belongs to the
  conversation and is replayed with it); quick-reply chips that send text (rejected: no
  multi-select and the answer is still free text).

## 2026-12-08 Chat work organised as code skills with validators (spec 22)

- **Each chat job is a skill: a strict tool contract, a guide in the tool description,
  a `core/` validator, and tests.** Why: a drink proposal without `volume_ml` passed the
  optional schema field, the app dropped it and posted its own question in Claude's
  voice, and the tool result only said `discarded`, so the chat looped. Saved foods
  reached the editor without macros for the same reason. Required (nullable) fields,
  validator errors returned to Claude as `is_error` tool results, and at most 2 silent
  corrections make behavior predictable and testable.
- **The app never writes into Claude's reply.** Questions come from Claude after a
  validator error, so the user always answers something Claude actually asked.
- **Selective required fields.** The food chat already uses 11 of the 16 union-typed
  parameters allowed across strict tools (CL-05c), so only `volume_ml` becomes required
  and nullable for drinks; the budget is enforced by a test (SK-24).
- **Live scenario suite on demand, not in CI.** It spends real API tokens; validator unit
  tests cover regressions for free.
- Alternatives: Anthropic Agent Skills (rejected: they run in Anthropic's code-execution
  sandbox, add container cost, and cannot reach the phone's database, Health Connect, or
  screens); putting all task instructions in the system prompt (rejected: grows every
  request and gives no validation); one API tool per skill (rejected for now: exceeds the
  strict-schema budget; skills share tools where needed).
- **Saved-food choice and conversion go back to Claude (SK-25, SK-26).** Why: the app
  picked between same-name saved foods by matching keywords in recent messages and asked
  its own "Which saved ... did you have?"; an answer that named neither brand nor size
  looped. An amount that could not convert to the saved serving (no weight equivalent,
  often from an incomplete first save) looped the same way.
- **One number formatter (ND-01..ND-04).** The totals strip showed `65.39999999999999 g`
  because screens format sums themselves; display rounding now lives in one place.

## 2026-12-08 Use the local preview for Android UI design

The free Figma plan's MCP limits interrupted design iterations. Maintain the prototype in
`figma-preview/` and try UI changes there before building them in Compose. The browser preview
provides a clickable wireframe for internal review and runs without a deployment. The native
app remains the place to verify Android permissions, components, and service integrations.

## 2026-12-08 Provision backend telemetry on each API release

- The API deploy provisions the Worker ingest secret through the existing private
  release channel and derives the backend version from the tag. A replacement host
  receives telemetry configuration on its first release without a manual secrets edit.
- Android retries queued telemetry during an active session. Grafana tracks fixed daily
  and monthly install totals and the crash-free share for the selected time range.

## 2026-12-08 First-party observability via Cloudflare Worker and Grafana Cloud (spec 21)

- **Ingest both `.NET`/VM/PostgreSQL heartbeats and Android usage/error/crash events
  through a Cloudflare Worker into Workers Analytics Engine and Workers Logs, visualized
  in Grafana Cloud Free.** Why: Android cannot embed a Grafana write token in the public
  APK, and reporting mobile errors to the Lightsail `.NET` container would drop telemetry
  whenever the VM or tunnel is down. A Cloudflare Worker on
  `ahaarly.piyushdoorwar.com/telemetry/*` validates, scrubs, and rate-limits payloads at
  the edge with zero APK secrets, retains structured time-series data for 90 days on
  Workers Free (100k writes/day, vs 14 days on Grafana Cloud Free OTLP storage), keeps full
  crash and `5xx` stack traces in Workers Logs, and exposes a read-only SQL API that
  Grafana Cloud queries directly via the ClickHouse plugin.
- **Use built-in `.NET 10` `System.Diagnostics` + `/proc` + `pg_stat_activity` instead of
  the OpenTelemetry SDK.** Why: Cloudflare does not natively store inbound OTLP without a
  Worker, and `Ahaarly.Api` is a single three-package Minimal API container. Sampling GC
  heap, working set, CPU, thread-pool queue, disk/RAM, PostgreSQL ping/connections/size,
  and HTTP/catalog rollups directly avoids six extra NuGet dependencies while writing exact
  fixed-column data points for Grafana.
- **Anonymous install ID and a single default-on Settings switch for Android (`OB-05`,
  `ST-15`).** Why: an unlinked random UUIDv4 measures active installs, crash-free rates,
  and feature adoption without tying app behaviour or errors to a user's Google identity.
  Disclosing collection clearly in `RL-16` / `/privacy/` and offering one **Diagnostics
  and usage** toggle (which clears queued events and resets the UUID when turned off) gives
  visibility out of the box while keeping user control simple and Play-ready.
- Alternatives: OpenTelemetry SDK pushing OTLP directly to Grafana Cloud (rejected for now:
  14-day free retention, extra NuGet dependencies, still requires a separate edge proxy for
  secretless Android ingestion); Firebase Crashlytics or Sentry mobile SDKs (rejected:
  third-party SDKs inside the APK and broader third-party data-processor footprint).

## 2026-12-07 Edge observability on Cloudflare Free (spec 18)

- **Use free Cloudflare Tunnel Health Alerts, Edge Analytics, and optional Logpush
  after cutover (`PB-L1`, `PB-L2`).** Why: all public traffic already terminates at
  Cloudflare before reaching the Lightsail Tunnel. Tunnel Health Alerts and Edge
  Analytics are included at no cost, and self-service Logpush includes 25 GB/month
  free to private object storage without paying for Cloudflare Log Explorer or Pro
  standalone Health Checks. Keep tokens and request/response bodies out of logs.

## 2026-12-07 Account deletion requests before Google Play

- Add the request flow before a Google Play release. The first version confirms
  the request in the app, records it for review, and suspends account access.
  An operator deletes the account and sends a confirmation. Keep automation for
  a later release.

## 2026-12-07 Release scope and local account ownership

- Keep Claude API calls on the phone using the user's Anthropic key. Hosted AI waits
  until payments are available.
- The first verified account claims an installation's local data. Keeping the
  owner ID across sign-out prevents a different account from reading the local
  library or receiving its profile. The existing manual backup flow can still
  restore a file the user explicitly selects.

## 2026-12-07 Mandatory Google sign-in and basic user profile in PostgreSQL (spec 19)

- **Require a verified Google account for app access and all app APIs (including
  barcode lookup).** Why: anonymous API endpoints invite bot traffic and prevent
  knowing who uses the app. Requiring Sign in with Google on launch and bearer
  sessions on `/api/v1/*` blocks anonymous scraping while keeping `/`, `/latest.json`,
  `/downloads/*`, and `/api/health` public for distribution and health checks.
- **Verify Google ID tokens directly against Google's JWKS; issue SHA-256-hashed
  90-day Ahaarly session tokens.** Why: Google ID tokens expire after one hour and
  need no client secret to verify via RS256 JWKS. Issuing an opaque 256-bit bearer
  token (stored hashed in `user_sessions` and Tink-encrypted on Android) keeps users
  signed in long-term, works offline after sign-in, and allows instant server-side
  session revocation or account disabling.
- **Store basic profile and seen-onboarding notices in PostgreSQL; keep chats, food
  logs, and photos on-device.** Why: storing basic user identity, preferences, and
  which onboarding notices were already shown lets returning installs pick up cleanly
  at negligible database cost, while leaving large chat/photo backups to Google Drive
  in a later round.

## 2026-12-07 Packaged food backend, same-domain origin, and cutover plan (spec 18)

- **Public product catalog in PostgreSQL behind .NET 10 Minimal APIs (REPR).** Why:
  packaged food labels change slowly and Open Food Facts is public under ODbL, so
  normalizing and caching products for 30 days (with a 6-hour miss cache, 30-minute
  failure backoff serving stale records, single-flight coalescing per barcode, and an
  upstream rate budget) avoids AI calls while keeping meal history and user identity
  strictly off the server.
- **Single Lightsail VM behind Cloudflare Tunnel and Access, private database network.**
  Why: Cloudflare terminates HTTPS, enforces WAF rules, gates `/admin` with Access JWTs,
  and forwards traffic over Tunnel to loopback, so the VM firewall opens zero public
  application or database ports. PostgreSQL runs on an internal-only container network
  with separate migration and runtime roles and off-host S3 backups.
- **Publish the transition APK before the sign-in release.** Installed builds enforce
  `UP-08`, so a signed transition APK that accepts the first-party download path ships
  while GitHub Pages and GitHub Releases are still active. Prepare the privacy and site
  changes before the push and describe both hosting stages in the policy. Offer the
  sign-in APK once the API is reachable at the public hostname.
- **Three-layer automated verification (`dotnet test`, Docker/Postgres contract smoke,
  Playwright browser E2E).** Why: spec-first AI development depends on deterministic
  checks across requirement-named unit/HTTP contract tests, real PostgreSQL container
  migrations and network isolation, and real Chromium browser checks of `/`, `/releases/`,
  `/privacy/`, 404 handling, `latest.json` hydration, and `/downloads/*.apk` delivery.

## 2026-12-07 Dashboard sources (spec 17)

- **Read steps, nutrition and drinks from Health Connect.** The dashboard reflects activity
  and intake logged across apps. It adds other apps' intake to Ahaarly's own confirmed log
  and leaves out Ahaarly's synced copies so its entries contribute once.
- **Separate dashboard connections from chat sharing.** Connecting a source to the dashboard
  grants local visibility without sharing those readings with Claude.

## 2026-12-08 Hide automatic backups in Google Drive

- Use Drive's `appDataFolder` with `drive.appdata` so automatic backups stay out of
  My Drive. Use Settings > Backup to restore or delete them. Manual export still
  creates a file the user can keep.
- Ask existing users to reconnect Drive and make a fresh backup. The old
  **Ahaarly backups** folder can be removed in My Drive.

## 2026-12-06 Google Drive backup, local data stays primary

- **Drive holds backups; the device stays the working copy.** Why: reading the live app
  data from Drive would make chat and sync slow and break offline, and two devices would
  need conflict handling. A daily backup with restore on reinstall gives "never lose my
  data" without a server.
- The original `drive.file` approach used a visible folder so users could download
  backups directly from Drive. The 2026-12-08 decision supersedes this choice.
- **Keep 5 backups, daily on unmetered network.** Why: enough to recover from a bad
  change, small enough not to fill Drive with photos.
- **No app-level encryption for now.** Why: the files are private to my account and a
  forgotten passphrase would make them useless. Revisit before a Play release.
- Alternatives: a server with its own sync (rejected: cost and a place for my data);
  Android Auto Backup (rejected: it would need to include the encrypted key store, which
  ST-03 forbids, and restores are not under my control).

## 2026-12-06 Health Connect link, older history, water later

- **Manage in Health Connect row.** Why: Settings told me to revoke permissions in Health
  Connect but gave no way to get there.
- **Older history is a separate, optional permission.** Why: without it Health Connect
  limits reads to about 30 days before the first grant, so long-range questions (weight
  since summer) see nothing. Keeping it a switch keeps the default request small.
- **Water later, as hydration records.** Why: Health Connect stores water outside
  `NutritionRecord`, so it needs its own write permission and review row; it is useful
  but not urgent.

## 2026-12-06 Profile and Settings move to the chat menu footer (spec 16)

- **Settings leaves the header for the menu footer, beside a small profile.** Why: I open
  Settings rarely and My Foods often; a footer with name and photo is where chat apps put
  the account and settings entry. The header keeps the menu, wordmark, and My Foods.
- **About me moves to Profile.** Why: personal details belong in one place; Settings
  keeps app configuration.
- **Name and photo stay out of Claude requests.** Why: they do not help estimate food,
  and leaving them out keeps requests free of identifying details.

## 2026-12-06 AI setup has its own screen

- A single AI setup row keeps Claude configuration together and the Settings landing page
  shorter (ST-11). Saving a key requests its models so the choices can populate as part of
  setup. Chat links straight to the same screen and preserves the draft (DC-08).

## 2026-12-06 Android chat styling and dark mode

- The Android chat follows Ahaarly's product site. A single composer panel holds the photo
  menu and a prominent filled Send button. The header keeps API key settings one tap away.
  Larger touch targets and a centered conversation column adapt the site mock-up to Android.
- Dark mode separates the bright text accent from the filled green button, and all screens
  use the same system theme surfaces. Bundle the DM Sans font already used on the site.
- Keep the day navigation and gear visually independent. Use dividers and spacing to group
  header and Settings content, with borders reserved for the composer, nutrition proposal,
  and controls that need them.

## 2026-12-06 Chat composer and proposal approval

- The composer groups camera and gallery under one attachment icon (DC-08). The editable
  proposal and the final Health Connect review stay in the conversation flow (CF-05, CF-11).
- Save and Discard apply locally. The next message carries the resulting tool feedback
  (CL-08), so approving an entry does not require another network call. User image blocks
  replay from their retained JPEGs so retention can remove the image bytes completely.
  Pending tool results carry no item values so edits to unapproved entries stay local
  (D-04).
- The M1 test button came before the review flow. The chat build removes it so every
  write starts from the approved values in the review (HC-12). The local message stores
  whether it is awaiting a reply, so a retry reuses the user turn after an app restart.
- The earlier privacy text still described write-only access. The permission rationale
  and public privacy page describe the selected-day reads and post-write verification
  already approved in HC-13 through HC-17.
- Anthropic Java SDK 3.17.0 has a typed `fallbacks` option on the beta Messages API.
  Chat uses its `default` mode with the `server-side-fallback-2026-07-01` header (CL-11).
  The model recorded in Usage is the model returned by the API.

## 2026-12-06 Read nutrition in v1 (HC-13..HC-17)

- Requested: the app must see what is in Health Connect. Own records cannot collide
  (client record ids are per app), but other apps' records double-count and external edits
  or deletes go unnoticed without reading. Scope kept to nutrition for the day on screen;
  other apps' data is shown, never modified or sent to Claude.
- M1 on the emulator: the test record landed once after two writes, extras converted
  correctly. Health Connect's viewer listed every unset nutrient as "0 g" and did not list
  protein although the record carries it. Read-back (HC-16) confirmed protein 2.0 g is
  stored: a quirk of the built-in viewer, not a data problem.
## 2026-12-06 Install result reaches the banner (UP-04a)

- Found on the emulator: after Android refused a differently-signed APK (as it must), the
  banner stayed on "Confirm the update in the Android prompt" forever. The installer's
  status is now passed back to the banner, with a message per outcome.
## 2026-12-06 Site redesign and Cloudflare Web Analytics

- **Site brought up to yamlet/dockyard level** (SU-02): HTML/CSS product mock-ups instead
  of screenshots (no real data can leak, both themes for free), a releases page fed by
  the existing `releases.json`, `llms.txt`, a social card. Still plain HTML/CSS/JS, no
  build step; `latest.json` and the generator contract are unchanged, since the app reads
  them.
- **Cloudflare Web Analytics on the site, not the app** (SU-04, RL-16). Why: I want to
  know whether anyone visits and from where, as on my other sites. It is cookieless and
  aggregate, so no consent banner is needed. Same beacon token as yamlet and dockyard.
  Alternatives: none (keeps the site blind), GoatCounter or Plausible (another account
  and service for the same numbers). The app stays analytics-free.
- **Social card PNG pinned by checksum** (RL-10). Why: link previews mostly ignore SVG
  `og:image`. The PNG is rendered from the committed SVG and holds only invented content.

## 2026-12-06 Renamed Thali to Ahaarly

- **Name: Ahaarly** (from *ahaar*, food), package `com.piyushdoorwar.ahaarly`, repo
  `piyushdoorwar/ahaarly`, site `ahaarly.piyushdoorwar.com`. Why: "Thali", "Ahaar",
  "Katori" and "Morsel" are all existing calorie-tracker apps; a coined name is
  searchable and safe to publish. Renamed before the repo went public and before any
  install, the only time the package id can change for free (RL-01).
- **New signing key under the new name.** Nothing was installed from the Thali key, so the
  keystore is recreated as `ahaarly-release.jks` and the secrets become `AHAARLY_*`.
  The `v0.0.1` Thali pre-release is obsolete.

## 2026-12-06 Site distribution and self-update

- **Distribute from the site, not Play (for now).** Simpler, matches my other projects;
  Play stays possible (UP-09).
- **Manifest generated at deploy time, as in yamlet.** No bot commits to `main`; the
  Pages workflow re-runs after each release and reads the GitHub API.
- **In-app download + system installer, not "open the browser".** Requested: update
  without visiting the site. Costs `REQUEST_INSTALL_PACKAGES` in the site build. Safety
  comes from SHA-256 against the manifest plus Android's same-signing-key rule.
- **The app reads `latest.json` from the site, not the GitHub API.** No rate limits, one
  tiny static file, and the site is the single public face.

## 2026-12-06 M0 scaffold

- **compileSdk 37.2, targetSdk 37.** Compose 1.13 (BOM 2026.12.00) refuses to compile
  against anything below 37.1.
- **JDK 21 for the build, Java 17 bytecode.** No Gradle toolchain provisioning; the JDK
  that runs Gradle compiles. Local and CI both use Temurin 21.
- **Adaptive launcher icon in `drawable/`.** `mipmap-anydpi` (what lint suggests at minSdk
  34) is not resolved by the resource linker; `drawable/` works and lint is clean. The
  icon is a placeholder plate mark.
- **DM Sans deferred to the first real UI (M2).** Bundling it means adding the OFL font
  files and their checksums to the public guard; until then the system sans is used.

## 2026-12-06 Answers to the first questions

- **Day cut-off at 04:00.** Late-night food belongs to the day I'm still living in; the
  record keeps its real time in Health Connect.
- **Health Connect is the target; Samsung Health is a non-blocking check.** My phone is a
  Xiaomi 17 with Samsung Health installed. M1 passes on "visible in Health Connect"; the
  Samsung Health result on the same phone is logged but does not block.
- **All Health Connect nutrients, as core columns + a catalog-driven JSON map.** Why: 42
  fields as columns would bloat the schema, the tool, and the UI. Five core values are
  always filled; the 37 extras are optional and only sent when Claude has a basis. One
  `NutrientCatalog` drives storage, tool enum, prompt units, HC mapping and range checks.
- **Two-step save (card, then review table).** Why: requested; nothing reaches Health
  Connect without seeing the exact values that will be written. Also covers edits and
  deletes.
- **Summaries on Haiku by default.** Why: summaries are simple and frequent; chat quality
  matters more. Both models are choosable.
- **Photo retention 30 days; plain-text replay for days past retention.** Why: requested
  default; replaying old history without its photos is an edit, so it is sent in a
  simplified form (CL-09a), to be verified against the API at M3.
- **Play-ready from day one.** Keystore usable as an upload key, AAB built, minimal
  permissions, privacy text written now.

## 2026-12-06 Initial proposals (approved with the answers above)

- **DataStore + Tink + Keystore for the API key, not EncryptedSharedPreferences.**
  Why: `androidx.security:security-crypto` (EncryptedSharedPreferences) is deprecated as of
  1.1.0; Google points to DataStore with Tink. Same protection (Keystore-wrapped key,
  AES-GCM), maintained path.
- **Official Anthropic Java SDK, not raw OkHttp.** Why: the brief prefers it, and it is
  verified to work on Android (minSdk 26+, R8 with keep rules). Constraint: hand-written
  tool schemas only. Fallback: OkHttp + kotlinx.serialization if it breaks.
- **`tool_choice: auto` + `strict: true`, not forced tool use.** Why: current models reject
  forced `tool_choice` (`any` / `tool`). Auto also lets Claude ask a clarifying question in
  plain text when a meal is ambiguous.
- **Replay assistant content verbatim; thread is append-only.** Why: current models tie
  thinking blocks to the conversation and check that history is not edited; it also keeps
  the prompt cache prefix stable.
- **Prompt cache breakpoint after the profile summary; my foods after it.** Why: profile
  changes at most once a day; relevant my foods change per message. Current Sonnet caches
  prefixes from 512 tokens, so system prompt + profile is enough to cache.
- **minSdk 34.** Why: Health Connect is built into Android 14+, single user on a modern
  phone (Xiaomi 17).
- **Manual DI, no Hilt.** Why: a handful of singletons; Hilt adds build time and ceremony.
- **WorkManager for summaries.** Why: summaries run after I leave a day, often as the app
  goes to the background; WorkManager survives process death and waits for network.
- **Confidence as `low|medium|high`, not 0..1.** Why: easier for the model to be
  consistent and for me to read.
- **Spec-first workflow in `spec/`, requirement IDs cited by tests.** Why: requested (SDD).

## 2026-12-06 Lighter chat chrome

- **One-row composer and Send only with content.** Why: the two-row composer took space
  from the conversation; a single row with plus, field, mic and Send is the familiar chat
  layout, and a Send button with nothing to send added noise.
- **Copy on tap.** Why: a Copy icon under every message cluttered the thread. The action
  stays one tap away.
- **No empty text blocks.** Why: the API rejects a text block with empty text, so a
  photo-only message in the My Foods chat failed with an error.

## 2026-12-06 Clear action hierarchy in My Foods and Settings

- **One primary action, icons for the rest.** Why: My Foods detail, About, and AI setup
  showed several look-alike text buttons, so the main action was hard to find and Delete
  or Remove sat next to harmless actions. A single primary button, icon actions, a header
  close, and confirmed destructive actions make each screen readable at a glance.

## 2026-12-06 Chat header follows the open chat; diagnosable API errors

- **Header and totals follow the open chat.** Why: the header always showed today's date
  and today's totals, so an earlier day's chat looked like today's, and a new chat looked
  like it still held today's log.
- **Show the API's error message for rejected requests.** Why: "Claude could not process
  the request" hid every 4xx cause, and an Update food failure could not be diagnosed.
  The API message describes the request, never the key, and is only shown, not logged.

## 2026-12-06 Long press for message actions; full-screen photos

- **Long press, not tap, for Copy.** Why: tap-to-reveal fired while scrolling and differs
  from chat apps (Claude, messaging apps), where long press opens message actions.
- **Photo viewer.** Why: thumbnails were too small to check a label or a portion.

## 2026-12-06 Nullable enums in tool schemas use anyOf

- **`anyOf` of a string enum and `null`, not a type list with an enum.** Why: the API
  rejected `draft_my_food` with 400 "enum value g does not match the declared type" for
  `{"type": ["string", "null"], "enum": ["g", "ml", null]}`, so every My Foods chat
  failed. A test now checks every tool schema for that pattern.

## 2026-12-06 Claude writes chat titles

- **Short AI titles from the summary model.** Why: titles copied the first message, so the
  chat list repeated what I typed. A low-effort Haiku call costs little, runs at most twice
  per chat, and matches how chat apps name conversations. A sparkle in Rename asks again
  on demand.

## 2026-12-06 Food label page and a usage chart

- **A full page with a nutrition facts label for a saved food.** Why: the popup crammed
  the label and actions together; a page with a familiar label (as in health apps) reads
  faster and has room for the macro split.
- **Segmented bar, not a pie, for the token and macro split.** Why: shares laid on one bar
  beside labelled figures are read more accurately than pie angles; a per-day bar chart
  shows when usage happened.

## 2026-12-06 Lookup tools and health context (spec 15)

- **Cached list for small libraries, lookups for large ones.** Why: a cached list of 40
  foods costs about 160 tokens a turn, less than one extra lookup request; past 40 the
  local text match can miss foods, and a search tool cannot.
- **Health data on request, per kind, off by default.** Why: body and activity data is
  sensitive and rarely needed; reading it only when Claude asks keeps it out of most
  requests and lets me share exactly what I choose.
- **Drop day and profile summaries.** Why: they were never built; About me plus the food
  log lookup give Claude the same context with less background work.

## 2026-12-07 Compact My Foods rows

- The food name leads, with the brand and product size below. A trailing column pairs
  calories with their reference serving so a package size can differ from the serving
  without implying different nutrition values.

## 2026-12-07 Settings back gesture

- Use Navigation Compose's predictive pop transitions for Settings and AI setup so
  the exit slides left at full size with gesture progress and reverses on cancellation.

## 2026-12-07 Strict schema limits (CL-05c)

- **Optional fields for drinks and app actions, not nullable ones.** Why: the API caps
  strict schemas at 16 union-typed parameters per request. Six nullable drink fields
  brought the chat request to 21, so every chat turn failed with a 400. Optional fields
  count against a separate limit of 24, and the parsers already treat a missing field
  as null. Alternative: dropping `strict` from `request_app_action`; rejected because it
  alone still leaves 17.

## 2026-12-11 Save from log: independent label reference (MF-15a, SK-59a)

- A label-derived reference portion is independent of a prior estimate. Do not require
  the user to convert the eaten tablespoon into grams merely to save nutrition per
  100 g from its label. Preserve the original entry; do not manufacture comparison
  values or carry unknown optional nutrients across an unconvertible portion.

## 2026-12-12 Cross-surface UX interaction polish (LK-20..25, WS-08/09)

- Extend the existing motion/accessibility/response rules from Spec 30 and Spec 29 instead of duplicating them or introducing a new design system. The uploaded video largely validates the current direction. Prioritize meaningful feedback, continuity, reachability, progressive disclosure, and measurable responsiveness over decorative animation. Keep Android masked reveals excluded; public-site illustration reveals optional and gated. Preserve public-site Draft scope, existing admin server rendering, domain confirmation/sync/provenance rules and reduced-motion accessibility. Preview first; spec-only approval does not mark features built.

## 2026-12-12 Button microinteractions from second UX video (LK-26..32, WS-10)

- Adopt truthful spinner/check, explicit transient copy acknowledgment, visible disabled reasons and accessible validation. Extend existing shared-element/card, save-feedback, ActionSheet and ST-21 switch contracts rather than duplicate. Adapt heart pop and bouncy switch to existing restrained native feedback; no new favorites/rewards. Hold/slide for rare high-impact operations, brief error emphasis, selective shared-element navigation and image-only translucency require prototype review; never substitute gestures for existing accessible confirmation, nor add a glass theme. Public redesign stays Draft. Preview-first and documentation-only now; implementation and real acceptance remain pending.

## 2026-12-13 Label insights: per-100 thresholds decide, percent of calories explains (spec 34, approved)

- **UK front-of-pack "high" criteria until FSSAI notifies its own.** Why: the Supreme
  Court's 2026-11-26 order makes FSSAI set front-of-pack warning thresholds for total sugars,
  saturated fat and salt, but none are notified yet (FSSAI labelling compendium Version IX,
  2026-12-04). The UK criteria are published, per 100 g/ml with a drink table, and already
  use total sugars and saturated fat. Positive labels use FSSAI's own claim conditions.
- **Percent of calories alone does not trigger a label.** Why: a PAHO-style "10% of
  calories from sugar" rule labels plain milk and curd and breaks down for near-zero-calorie
  drinks, and the court warned against thresholds so low that almost everything is flagged.
  The percent is still shown, since it is the most intuitive figure. Alternative: PAHO
  model as the trigger; rejected for the false positives above.
- **Computed on read, never stored; one ruleset file for app and server.** Why: thresholds
  will change when FSSAI acts. Recomputing avoids migrations and backfills, and a shared
  vector file stops the Kotlin and .NET runners drifting.
- **Pill badges, not hexagons, and no score.** Why: Ahaarly is not the regulator. A
  look-alike of the coming FSSAI symbol or a rating would read as an official verdict.

## 2026-12-13 Label insights are labelled experimental, with their limits in the Terms (LI-22)

- The in-app sheet says "Experimental" and that no label does not mean low. The Terms
  get a "Label insights" section, and the feature does not ship until that section is live.
  Why: the thresholds are not FSSAI's, and a missing or misread value silently drops a
  label. Users need to know that a label not showing is not evidence the food is fine.

## 2026-12-13 Terms protect a single-person operator, stay current, and gate every release (TM-01..TM-05, GA-05b)

- **Comprehensive Terms, firm but enforceable.** Ahaarly is run by one individual, so
  liability is personal. The Terms add an INR 1,000 aggregate cap, exclusion of indirect
  loss, user indemnity, disclaimers, licence for catalog contributions and severability,
  each "to the fullest extent permitted by law". Why: Indian courts and consumer
  commissions can set aside one-sided standard terms; a defensible clause protects more
  than an absolute one that fails.
- **Arbitration in Mumbai, not "you may not sue".** The operator asked about Disney's 2024
  attempt to rely on a Disney+ free-trial arbitration clause. In India, Contract Act
  section 28 voids agreements barring legal proceedings or shortening the time to claim,
  but allows arbitration. Consumer commissions remain open regardless (Supreme Court), so
  the Terms say so. Alternative rejected: a no-suit or shortened-limitation clause, void.
- **Terms are reviewed before every tag (TM-05) and every behaviour spec states its Terms
  impact (TM-04).** Why: a feature shipped without matching Terms is an uncovered risk.
- **Clickwrap acceptance with a recorded version (GA-05b).** Why: an explicit tick is
  stronger evidence of agreement than continuing past a line of text. Not built yet.

## 2026-12-13 Licence changes from MIT to FSL-1.1-ALv2 (RL-18a)

- **Source-available, not private.** Why: MIT allowed anyone to republish Ahaarly as a
  competing app. FSL blocks competing commercial use while keeping the repo public, so
  CI on standard runners stays free (RL-18; a private repo's billing hold stopped
  v0.11.0) and anyone can verify that personal data stays on the phone. Alternatives:
  PolyForm Shield (similar, no conversion, less familiar), AGPL-3.0 (still allows
  commercial clones that publish source), private and all rights reserved (loses free
  CI and public verification). The operator is the sole author, so relicensing needs no
  other consent. Code already published under MIT stays MIT.

## 2026-12-13 A quantity correction scales and edits, without asking (SK-53)

- **A changed amount scales the logged nutrients in proportion, and with one matching
  entry Claude proposes the edit instead of asking.** Why: during the v0.15.0 release
  check, Haiku answered "actually it was 3" (after "2 rotis, 240 kcal in total" was
  logged) with an `ask_choice` between scaling to 360 kcal and keeping 240 kcal, in
  about 1 live run in 4 (SK-32). The request had not changed since v0.14.0. The rule
  "keep all fields and nutrients the user did not change" left it unsure whether stated
  totals follow the amount. A question here adds a tap for an obvious answer, and the
  review card already confirms the edit before anything is written (CF-11). Terms
  impact: none; no new feature, data flow or AI output type.

## 2026-12-13 Borders and field outlines from third UX video (LK-33..35, WS-11, Draft)

- **Fold in the video's border rules only where Ahaarly falls short; keep bordered cards.**
  The video ("Stop adding borders", `uiux3.mp4`) gives seven rules. Already met: dividers
  at 6 to 8% (`border` is about 1.3:1 in both themes), tables with horizontal lines only and
  no line under the last row (LK-09), and state shown in `accent` (LK-07, focused fields,
  selected chips). Adopted: a 24dp gap between sibling groups instead of a divider, no nested
  borders inside a card (LK-33), dividers between rows only and inset to the text in
  icon-led lists (LK-34). Adopted as the one real gap: editable fields get a `fieldBorder`
  token with at least 3:1 contrast at rest (LK-35, WS-11), because Material's `outline` is
  `borderStrong` (about 1.6:1) and admin inputs rest on `border` (about 1.3:1), below WCAG
  1.4.11. Rejected: replacing card borders with background fills, since `surface` on
  `background` is about 1.02:1 in light mode and the quiet bordered card is the product's
  look (DESIGN.md); and the closing plugin advert, which is not a design rule. The composer
  stays quiet (LK-02) unless a preview comparison shows its panel is hard to find. Draft
  until the user approves; preview first (LK-25); not built. Terms impact: none; visual
  only, no new feature, data flow or AI output.


## 2026-12-13 One back behaviour and one page transition (NB-01..12, Draft)

- **Use Android's predictive back pattern for every page change, set once on the NavHost.**
  Why: the arrow pop used Navigation Compose's default cross-fade on every route while the
  gesture slid five Settings routes left and cross-faded the rest, and two in-screen detail
  pages swapped with no animation, so the same back looked different depending on how it was
  given. The pattern in Android's predictive back design guide (exit 100% to 90%, enter 110% to
  100%, fade through at 35%, standard decelerate) is what the system and Material components
  already play, it can be driven by finger progress, and the arrow can play the same thing
  over 200 ms, so arrow and gesture look identical. Alternatives: Material shared axis X
  (a horizontal slide, as in the 2026-12-07 Settings gesture), rejected because a slide that
  follows the finger reads as a swipe between peers and does not match the system
  back-to-home and cross-activity animations around it; the plain default cross-fade,
  rejected because it gives no sense of depth on a gesture. This replaces the
  2026-12-07 "Settings back gesture" decision. Arrow and system back share one handler per
  page; always-on `BackHandler`s, which remove the preview, are replaced by predictive
  handling with guards applied on commit; pops are accepted only from the resumed page so a
  double tap cannot pop two levels. Terms impact: none; navigation and motion only.

## 2026-12-13 Build the NB-07 pop guard ahead of the rest of NB (blank screen fix)

- **Accept a back pop only from the page on top of the back stack, now, before NB-01..12.**
  Why: on v0.15.0 a quick second tap after the Food log back arrow landed on the leaving
  Food log page, still drawn and still taking input during its exit fade, and its arrow
  called `popBackStack()` again. With only the chat left that popped the root, the
  `NavHost` had nothing to show, and the app stayed on an empty screen with no crash until
  restarted. The user hit it often, because the chat's menu button sits exactly where the
  Food log arrow was. NB-07 already required the guard; the rest of NB (transitions,
  shared handlers, dialogs) is a larger Draft and waits for its own approval.
  Check: "the page asking is the current back stack entry" rather than "the page is
  RESUMED", so a back tap during a page's own enter transition still works (NB-09: no page
  waits for an animation before it accepts input). Alternatives: disabling input on
  leaving pages, rejected as wider and dependent on transition internals; refusing only
  the root pop, rejected because a quick double tap would still skip a level (NB-07).
  Terms impact: none; navigation only, no new feature, data flow or service (TM-04).

## 2026-12-13 One spacing scale, one page margin, equal card padding (LK-36..40, WS-12, Draft)

- **Adopt the five spacing rules from the fourth UX video as tokens and rules, not as a
  one-off restyle.** Why: DESIGN.md already lists a scale, but with no spacing token about
  110 paddings and gaps in the composables are off it, pages start content at 12, 14, 16 or
  20dp, and LK-22 never put a number on the gap between targets. A token plus a source test
  keeps the scale from drifting again, the way colour tokens did.
  Scale 2 (badges only), 4, 8, 12, 16, 24, 32dp: the video's 8/16/24 alone is too coarse
  for badge padding and label-over-value pairs, and 12 is the existing card-list gap
  (LK-07); 20 is dropped because it was only the chat's side inset. Page margin 16dp,
  replacing the chat's 20dp (an explicit exception to LK-02's "keep the current layout"):
  16 is Android's standard compact margin, on the scale, and gives a 360dp phone 8dp more
  text width; the preview may still pick 20, but only as the single margin for every page.
  Alternatives: keep 20 everywhere, rejected as off the 8dp rhythm and narrowing lists by
  16dp; only fix the worst screens, rejected because without a token the values drift back.
  Terms impact: none; visual only, no new feature, data flow, AI output or service (TM-04).

## 2026-12-13 Sign-in screen anchored to the bottom; Terms accepted after Google sign-in (GA-05b..GA-05f, Draft)

- **Move the sign-in actions to the bottom under Ahaarly's own animated artwork, and take
  the Terms agreement in a sheet after Google sign-in instead of a checkbox before it.**
  Why: the sign-in screen is the first thing a new user sees. Centred content with a
  bordered card and a two-sentence note reads cluttered, and the button sits mid-screen,
  out of easy thumb reach. The source video (`signin.mp4`, about 18 seconds) moves
  everything down, uses real artwork and keeps Terms and Privacy at the bottom; its tabs,
  Apple and email buttons and "last used" badge do not apply to a Google-only Android app.
  The operator asked for sign-up first, with no questions before it, then a pop-up to
  agree. Taking agreement before the server creates the account (a `terms_required`
  answer that stores nothing) keeps DPDP consent ahead of storing the email and name.
  Recording the version per user, in an append-only table, is what makes re-acceptance and
  proof possible as the Terms change. The version is a date in the Terms page itself, read
  by the backend build, so there is one source; only material changes move it, so routine
  releases do not nag. Artwork is vector, drawn from tokens, with gentle motion that stops
  under reduced motion: no stock images, people, licences or APK weight.
  Alternatives: keep the checkbox on the sign-in screen (the approved GA-05b), rejected at
  the operator's request and because it crowds the one action; create the account then
  ask, rejected because personal data would be stored before consent; a questionnaire
  before sign-up, rejected by the operator as friction; an autoplaying video background,
  rejected for size, battery and licence risk.
  Terms impact: section 2 and the Privacy Policy change in the release that builds this
  (stated in GA-05f).

## 2026-12-13 Keep Terms acceptance evidence for three years after account deletion (GA-L7a, GA-Q3)

- **Keep only the accepted Terms version and acceptance time, linked to the deletion
  reference and the Google `sub` hash, for three years after deletion, then purge.**
  Why: the operator carries personal liability, and a claim on the contract can be
  brought for three years under the Limitation Act; without the record there is no proof
  of what the user agreed to. Keeping only version and time, with no email or name, is
  the minimum that proves it, which fits DPDP's purpose and storage limits. Answered by
  the operator (GA-Q3). Alternatives: delete with the account, rejected as leaving no
  evidence; keep the full rows, rejected as more data than the purpose needs.
  Terms impact: the Privacy Policy states this retention (GA-L7a).

## 2026-12-14 Public website visual/content refresh (WS-13)

Approved by Piyush: one iteration, update current app representations and product copy, apply the universal spacing, outline, feedback and accessibility principles to public/admin web surfaces. Preserve download/release compatibility and legal/account security; no change to unapproved native designs, backend consent, or React migration. The marketing site may have larger responsive section spacing than the Android app. The site should not become an exact phone layout on desktop.

## 2026-12-14 One canonical app design (LK-33..40, Approved)

- The operator approved the 16px/16dp gutter and one design for Ahaarly. Retain quiet composer borders, shared spacing, field-only contrast and grouped content. Remove preview variants and composer comparison; keep theme, device, text and connection simulation controls. The preview always opens the same design. Future changes amend that design rather than introducing parallel variants. Native and web implementation status and acceptance remain tracked independently; this is not approval of unrelated sign-in/Terms behavior.

## 2026-12-14 Flat navigation and purposeful surfaces (LK-43..46, Approved)

- Operator's Ahaarly/Uber screenshots establish a new semantic surface hierarchy: flat navigation with plain aligned icons and retained chevrons; filled borderless simple action/account cards; functional outlines and complex content boundaries retained. Group by space. One approved design and spec-first changes. No new service, data flow or terms. Implementation and acceptance tracked separately.


## 2026-12-15 Admin operations modernisation (WS-14)

Approved by Piyush: five-slice admin-only design refresh using shared theme tokens, compact layout and predictable review controls. Keep native forms, approval eligibility, queue continuity, action receipts and feedback timing; no production learning activation. Shared shell and initial review queue changes implemented; remaining page-specific refinements planned. CI/live visual acceptance pending.

## 2026-12-15 AI-assisted catalog review fills gaps from cited pages only (spec 35)

- **The admin AI check may apply a value only when a cited HTTPS page from the web search
  shows it; AI values from memory appear as flags, never as values.** Why: SC-01 keeps
  the catalog to printed or cited data because an AI guess about one product is served
  to every user, and drafts arrive without their label photo, so a cited page is the
  only checkable source the operator has. Chosen by Piyush. Alternatives: marked
  `ai_estimate` fields (rejected: weakens the printed-values promise and would need app
  display rules); flags only with no filling (rejected: leaves the operator to search by
  hand for every gap).
- **Each operator stores their own key on the server, encrypted with a VM secret, and
  never sees it again.** Why: the backend has no Anthropic key of its own and hosted AI
  (spec 24) is not built; the operator pays for their own reviews. Alternative: run the
  check through the catalog MCP server from the operator's chat app (SC-24), kept as is,
  but it does not show the result next to the draft or record per-field sources.
  Terms impact: one sentence in section 13 and the Privacy Policy (spec 35).

## 2026-12-15 Spec 35 approved for build

Approved by Piyush: build AV-01..AV-22 on main. The open questions AV-Q1..AV-Q4 stay
open; the build follows the spec as written, which already matches their proposed
defaults (per-serving page values converted on the server under AV-09; no Android
display of `fieldSources`, no checks on approved products and no seeder checks in v1).
The check calls Anthropic through the official Anthropic .NET SDK (NuGet `Anthropic`,
stable 13.21.0, published 2026-12-14), which supports the web search server tool, so
the plain-HTTP fallback in AV-08 is not used. Terms impact: as stated in spec 35.

## 2026-12-15 AV-10 sodium and salt rule

The catalog stores sodium (mg) and has no salt field, so "sodium and salt consistent"
is checked as: sodium per 100 units may not exceed what 100 g of pure salt holds
(39,340 mg, salt being 39.34% sodium). A higher value is flagged as a likely grams to
milligrams slip. If a salt field is added later, the rule compares the two directly
(salt = sodium x 2.5 / 1000).

## 2026-12-15 AV-15 and AV-16 details

`identity.sameProduct` of `unsure` is treated like `no` for AV-15: those suggestions need
the operator's **Same product, checked by me** tick, because most pages do not print the
barcode and a wrong-product value is worse than one extra tick. `fieldSources` entries
are `{url, appliedOn}` keyed by nutrient key, written only by **Apply selected**; values
sent by clients are ignored so no channel can claim a cited source it did not cite. An
entry survives revisions, edits and approval while the value stays the same, and a new
label-photo draft that supplies the field drops it (AV-16). Alternatives: letting MCP
clients send `fieldSources` (rejected: unverifiable), treating `unsure` as same product
(rejected: too permissive).

## 2026-12-16 Hosted AI replaces bring-your-own-key (spec 24 rewritten and approved)

Decided by Piyush. Terms impact: material change (24 HA-82, TM-02a).

- **No bring-your-own-key; every Claude call goes through the Ahaarly API with credits.**
  Why: most users in India have no Anthropic account, and a key setup step loses them
  before the first meal. Supersedes the earlier Draft's HA-01 (key kept as a free option)
  and HA-06 (starter credits for every account).
- **The proxy stays thin; the logic stays in Kotlin.** Why: Claude's tools mostly run on
  the phone (Health Connect, My Foods, the local log), so the chat loop cannot move to
  .NET without round-tripping every tool call, and moving it would be a large rewrite.
  Alternative considered: server-owned prompts and routing; rejected for now.
- **Models are pinned per tier in the app**, not resolved as the newest model. Why: a new
  model is tested and released deliberately; the server only allows models on its rate
  card.
- **A credit is Ahaarly's own unit, priced through an editable, versioned rate card**
  (100 credits per US dollar of Anthropic list cost to start), not a fixed token count.
  Why: token prices differ by model and token kind, and the rate card lets prices change
  without repricing packs. The ledger uses integer micro-credits.
- **Vouchers first, Play Billing second.** Why: vouchers let the operator, friends,
  testers and Play reviewers use hosted AI before billing is built and tested. Razorpay
  on the site was considered and rejected: Play requires its own billing for digital
  goods in the Play app, and a pay-on-the-web round trip loses users.
- **No Redis.** Why: one API instance; in-process caching covers the key and rate card,
  and voucher and credit correctness needs PostgreSQL transactions anyway. Revisit when
  a second API instance exists.
- **Credits expire per lot** (vouchers 30 or 60 days from redemption; packs 30, 60 or 90
  days by size), have no cash value, are not refunded except where Google Play or the law
  requires, and are forfeited on account deletion.
- **Voucher format and Phase 1 Terms gate (clarified 2026-12-16).** Voucher codes keep the
  16-character `AHRL-XXXX-XXXX-XXXX` shape (`AHRL` plus 12 CSPRNG Crockford base32
  characters = 60 bits). While `GA-05b..GA-05f`'s sign-in clickwrap remains Draft, Phase 1
  records and enforces acceptance of the updated Terms version on the first voucher
  redemption (`HA-82`).

## 2026-12-16 Play developer account and trader status

Decided by Piyush. The Play developer account is a personal account, paid and verified.
Trader status is declared as **trader**, because Ahaarly will sell credits (spec 24 phase 2).
Why: declaring non-trader and then selling would breach Play policy. Consequence: the
operator's name, address, email and phone are shown publicly on the listing worldwide
(App support). Each app also needs its own trader confirmation and a Terms link on the
App content page (PL-28). A dormant-account notice shows until an app is published or
updated; deadline 11 Feb 2027. Terms impact: none. Tracked in
[operator-checklist.md](operator-checklist.md).

## 2026-12-16 Play app signing key and upload key (PL-09)

The Play app signing key for Ahaarly is the existing release key; SHA-256 and SHA-1 were
compared with `ahaarly-release.jks` and matched. Play had also registered that same key as
the upload key, so CI's separate `ahaarly-upload` key would have been rejected. An upload
key reset to the `ahaarly-upload` certificate was requested the same day and takes effect
18 Dec 2026 12:25. Spec 23 PL-09 gains one sentence: after enrolling the existing key as
the app signing key, register the separate upload key in Play Console before the first CI
upload. Terms impact: none.

## 2026-12-16 Cloudflare Access uses the Cloudflare login, not Google (SC-11)

Decided by Piyush. `/admin` stays behind Cloudflare Access with an Allow policy for the
operator's emails, but the identity provider changes from Google to Cloudflare's own
(sign-in with the operator's Cloudflare account, restricted to account members). Why: the
Google client "Cloudflare Access admin" lived in the same Google Cloud project as
Ahaarly's sign-in, and Google adds each redirect URI's domain (`cloudflareaccess.com`,
not ours) to the consent screen's authorised domains. That domain cannot be verified in
Search Console and could stall or fail brand verification (PL-06). The Cloudflare login
needs no Google project. Alternatives considered: a separate Google project for Access
(more work, same result); one-time PIN (works today with no deploy, kept as the fallback
and briefly recorded here as the first choice). The Cloudflare account email differs from
the original allowlisted email, so the operator uses the Cloudflare account email as the
only `/admin` identity: the Access policy and `AHAARLY_ADMIN_ALLOWED_EMAILS` hold that one
address. `/admin` returns `403` from the moment the policy changes until the next API
deploy delivers the new allowlist to the VM; the operator accepted this gap. The backend still checks the `email` claim against
`Admin:AllowedEmails`, so authorisation is unchanged. Terms impact: none. Architecture
impact: none (same Access application and trust boundary; the diagrams do not name the
identity provider).

## 2026-12-16 OAuth brand verification complete (PL-06, PL-07)

Google Auth Platform branding for project `ahaarly` was verified on 2026-12-16 (app name
Ahaarly, logo, support email, `/privacy/` and `/terms/` links, one authorised domain
`piyushdoorwar.com`, which is verified in Search Console). The only scope beyond sign-in
remains `drive.appdata` (PL-07). PL-08 scope re-check is still due before each Play
submission. Terms impact: none.

## 2026-12-16 Beta testers get 100-credit vouchers (HA-Q2)

Decided by Piyush. No automatic starter credits for any account (HA-06 stands). Each
closed-test tester gets one voucher of 100 credits, valid 60 days from redemption; the
operator can issue more as top-ups. Why: vouchers keep the Anthropic bill under the
operator's control. Estimate for sizing, not a promise: at about 3 credits a call (the
app's price table and the 7-day usage in open-questions, one credit being one US cent)
100 credits is roughly 30 calls, which light use can spend in about a week, so expect to
top some testers up. Terms impact: none beyond HA-82.

## 2026-12-16 One-time history rewrite to remove Copilot co-author trailers (RL-25 exception)

Decided by Piyush. Five commits on `main` (`9071ccd8`, `b47e0209`, `65a2efc4`, `c243840f`,
`4f687a4a`) carried `Co-authored-by: Copilot`, against the rule that commits carry only the
operator's name. Their messages were rewritten (19 commits from `9071ccd8` change hash; file
contents verified identical) and force-pushed with `--force-with-lease`, with a backup branch
kept. Why an exception to RL-25: the trailer is attribution the operator does not want on a
public history, and no tag points at the affected range. A commit-msg hook now refuses these
lines. Alternative considered: leaving the history and only blocking new trailers (rejected by
the operator). Terms impact: none.

## 2026-12-16 Usage credits_micro is device-local and matched by anthropicRequestId (HA-15, HA-72, HA-73, UL-07)

- **Match settled charges via `recentRequests[].anthropicRequestId` -> `usage_log.request_id`, and keep `credits_micro` device-local.**
  Why: `usage_log.request_id` already stores Anthropic's `request-id` response header (forwarded
  unchanged by the hosted proxy), and the server stores `AnthropicRequestId` on each
  `ai_requests` row. Returning `anthropicRequestId` in `GET /api/credits` `recentRequests` lets
  the app fill `usage_log.credits_micro` after settlement without adding a new endpoint or
  changing the streaming protocol. Resolving HA-73 ("backups and sync never contain credits")
  against UL-07 (local per-call credits in Usage): `credits_micro` is marked transient for
  backup/Drive serialization and omitted from `sync_usage_log_update` triggers, just like
  Health Connect sync metadata on `food_entry`. A restored device keeps all token counts and
  refills recent rows on the next credits summary refresh; older rows simply show no credits.
  Alternative considered: syncing `credits_micro` in backups (rejected: violates HA-73).
  Terms impact: none (no new server storage or external data flow).

## 2026-12-16 Retire UL-06 USD estimate UI and release guard; keep minimal internal table for telemetry

- **Remove the USD estimate from Usage and remove `scripts/check_pricing_review.py` from RL-21 and `release.yml`, while keeping a minimal `UsagePricing.cost()` table for `LearningSummary` telemetry and offline replay experiments.**
  Why: with hosted AI (spec 24), Usage shows authoritative server-settled credits (HA-72,
  UL-07) and the rate card lives on the server (HA-21). Keeping a user-facing USD estimate
  would conflict with HA-20 ("never shown as money") and require a daily pricing-page check
  on every tag. However, `LearningExecution` (`core/telemetry/LearningSummary.kt`) computes
  `knownCostMicros` synchronously at turn completion before `GET /api/credits` settlement
  arrives, and existing Cloudflare Worker and Grafana telemetry contracts expect micro-USD.
  Keeping a minimal internal `UsagePricing.cost()` lookup (with no UI formatting, meal
  averages, console links, or `CHECKED_ON` release blocker) preserves learning telemetry
  and offline replay tests without leaking USD into the app UI.
  Alternative considered: replacing `LearningSummary.knownCostMicros` with server credits
  (rejected for phase 1: settlement is asynchronous after the turn, and changing telemetry
  units requires coordinated Worker and Grafana dashboard updates).
  Terms impact: none.

## 2026-12-16 Credits keeps a prominent primary Redeem voucher button (HA-70a, LK-25)

- **Place **Redeem voucher** as a full-width primary button directly below the Available balance card on Settings > Credits (matching `ui-preview/`), rather than a navigation row at the bottom.**
  Why: in phase 1 (before Play Billing), redeeming a voucher is the primary action users take
  when opening Credits, especially on first run or after hitting `402`. Keeping it prominent
  at the top of Credits matches the canonical browser preview (`LK-25`).
  Terms impact: none.

## 2026-12-16 Bottom tabs and chat header (NV-01..11)

- Replaced the three-dot chat menu and its footer with five bottom tabs (Dashboard, Food
  log, Chat, Meal plan, Profile) and a chat header with New chat on the left and History on
  the right. Food log and My Foods are one tab with a two-option switch. Settings opens from
  the gear in the Profile header. Chosen in the UI preview first, then written here.
  Why: four or five fixed destinations are easier to reach than a menu behind three dots,
  and five keeps Chat in the centre. Alternatives: keep the drawer (rejected: hides the main
  destinations), four tabs (rejected: Chat off-centre), My Foods as its own tab (deferred:
  it belongs with the food log). Terms impact: none.

## 2026-12-17 Public host moves to `ahaarly.com` in one hard cutover (spec 36)

- **Make `https://ahaarly.com` the only public host the code knows: site, API, update
  manifest, telemetry, sign-in, Terms and privacy links and the Play listing. No dual-host
  code, no redirect period. The old host's tunnel route stays up only until the operator's
  own phone has updated, then goes.**
  Why: every installed build hard-codes the old host and rejects any other, so a switch
  breaks old builds whatever we do; supporting both would add allow-list code and tests to
  protect users who do not exist yet. The operator confirmed on 2026-12-17 that no one else
  uses the app and that downtime is fine, and the first Play upload has not happened, so
  nothing public carries the old host except the site and release v0.18.x. An older build
  on the operator's phone still updates once through the old host (its manifest points at
  the GitHub asset, SU-05a). The apex is canonical (shorter), `www` redirects. The
  Cloudflare Access application gains `ahaarly.com/admin*` as a destination instead of a
  second application, so the audience secret does not change.
  Alternatives considered: keep both hosts in the code with the old one as legacy (rejected
  above); move only the website and leave the app and API on the old host (cheaper, no
  OAuth re-verification risk, rejected because the operator wants one public identity); a
  wholesale redirect from the old host (rejected: installed apps reject redirects).
  Terms impact: editorial, clause 1 names the new host (DM-07); no version move.

## 2026-12-17 The CL-05f live check reads the operator's key again and a skipped run fails the preflight

- **`LiveClaudeContractTest` builds a direct Anthropic client from `AHAARLY_LIVE_CLAUDE_KEY`
  (test code only), keeps `AHAARLY_LIVE_SESSION_TOKEN` as the proxy alternative, and
  `scripts/live_claude_check.sh` fails unless a live test passed and nothing but the
  opt-in CL-09b experiment was skipped.**
  Why: the hosted-AI cutover changed the test to read only a session token while the
  script and the preflight kept passing the key, so on 2026-12-17 all ten live tests
  skipped and the v0.18.2 preflight still printed "passed". A session token cannot be made
  from an Anthropic key (it needs a Google sign-in), and the API's compiled-grammar limit,
  the reason for CL-05f, is the same whether the request arrives directly or through the
  thin proxy. Alternatives considered: an operator-only endpoint that mints test session
  tokens (rejected: new server surface and credentials for a local check); only failing on
  skip, leaving the token as the single input (rejected: the operator could not run it).
  Terms impact: none.

## 2026-12-17 Bottom tabs: back, dated logs and unsaved Profile (NV-02, NV-05, NV-06)

- Building NV-01..11 in Android needed three details the preview does not show. System back
  from a non-Chat tab returns to Chat and back from Chat leaves the app, the usual Android
  pattern for a start tab; "no back step" means tabs visited in between are not replayed. A
  Food log opened for a named day (from a chat or the dashboard) keeps its Back arrow so
  FL-02's return to the same chat still works; the tab root has none. Leaving Profile with
  unsaved edits asks first, because a tab switch would otherwise drop typed values silently.
  Alternatives: back from any tab leaves the app (rejected: surprising from Dashboard), no
  Profile guard (rejected: silent data loss). Terms impact: none.

## 2026-12-17 The live-check guard reads JUnit results, not console text

- **`scripts/check_live_claude_output.py` takes Gradle's JUnit XML for `LiveClaudeContractTest`
  and counts passed, failed and skipped tests there.** Why: the first version looked for
  `PASSED` lines in the filtered console output, but Gradle prints those only for skips and
  failures in this setup, so the first real run (all but the opt-in CL-09b test ran, real
  stop reasons printed) was reported as "no live test passed". The result file is the
  source Gradle itself writes. The script deletes the old file before the run so a stale
  result cannot pass. Terms impact: none.

## 2026-12-17 Shared UI conventions after a UI pass (spec 37, UC-01..08)

- **Piyush asked for a pass over the whole app and admin for basic UI gaps; the shared rules
  that fell out of it became spec 37 instead of one-off fixes.** Credits had a Refresh text
  button in its balance card where every other page puts page actions in the header, so the
  refresh moves to a header icon (UC-01, HA-70). The one-time voucher code had no copy
  action, so the WS-10 copy control now also covers it; WS-10's "no sensitive references"
  still keeps account IDs without one, because the voucher code is shown precisely so the
  operator can pass it on (UC-03, HA-61). The admin account menu could be covered by page
  content (the band's view transition makes it its own stacking layer, below later
  positioned fields and sticky bars) and its avatar sat lower than the title, so the band
  is lifted above content and the menu names the signed-in email (UC-04). Four sidebar
  items pointed at icons the sprite never had, and three shared one name, so each
  destination gets its own icon and a test checks every referenced icon exists (UC-06).
  Tables inside panels were boxed twice, row-header cells were styled as column heads and
  long reasons widened tables, so UC-05 sets one frame, right-aligned numbers and wrapping
  free text. Alternatives: fix only the reported examples (rejected: the same gaps would
  return on the next screen), restyle the table head to the earlier WS-07 tinted band
  (rejected: WS-14's neutral head is the later decision). Terms impact: none.

## 2026-12-17 Receive-only email on ahaarly.com through Cloudflare Email Routing (spec 36 DM-12, DM-13)

- **Use the free Cloudflare Email Routing: `piyush@`, `legal@`, `support@` and `privacy@` forward
  to the operator's inbox; no catch-all, no `noreply@`, nothing sent from the domain.**
  Why: the app and backend send no email, so phase 1 needs only public contact addresses,
  and forwarding costs nothing and takes minutes. Replies use Gmail "Send mail as", which
  works for low volume though some receivers show "via gmail.com". Alternatives considered:
  a paid mailbox provider now (rejected: a monthly cost for sending quality nobody needs
  yet; its MX records can replace Email Routing later); a catch-all (rejected: it collects
  spam); a `noreply@` forward (rejected: a rule-less address bounces, which is what no-reply
  should do). Terms impact: editorial, legal address replaced (DM-13).

## 2026-12-17 Shorter estimate note under the composer (spec 30)

With the bottom bar under the composer, the empty-chat note now reads "Check estimates before
you save." so it stays on one line at 360dp. The app and the UI preview already used the
short text; spec 30 still had the two-sentence version. Same meaning, no Terms impact.

## 2026-12-17 A later successful backup replaces an earlier manual Back up now failure on screen (BK-14)

- **The Backup screen shows a manual failure only if no backup has succeeded since it.**
  Why: the DS-24 device run showed "Couldn't back up to Drive." still on screen about five
  minutes after the automatic backup had uploaded the offline entry and recorded "Backed up"
  (job history and the status line after reopening confirm the data went up). The view
  model keeps a manual failure until the next manual action and the screen ranked it above
  the stored status. The fix compares the failure time with the last successful backup
  time. Alternatives considered: clearing the message when the screen reopens (rejected:
  it still shows a false error while open); recording the manual failure in the Drive
  status store (rejected: heavier, and the status store already owns the real last error).
  The change touches covered DS-24 files, so the device acceptance is recorded on the build
  that contains it. Terms impact: none.

## 2026-12-17 Chat drawer back on the left, credits ring on the right (NV-03, NV-04, NV-12)

- The owner asked for the left-side drawer back in Chat, holding New chat, Search and the
  chat list, and for a small ring on the right showing the share of credits left that
  opens Credits. The bottom tabs already cover Dashboard, Profile and Settings, so the
  drawer drops its Dashboard row and footer. The Menu icon is the standard `menu` glyph;
  the owner said "three dots", but the overflow glyph means "more actions", not a drawer.
- The percentage has to have a base. The server already returns the balance after holds
  and debt and each unexpired lot's initial amount, so the ring uses balance over the
  granted total of the lots that still hold credit, with no API change. A spent lot drops
  out once empty, so a new voucher reads 100. Alternatives: share of all credits ever
  granted (rejected: an old voucher would make a fresh one read low), a plain balance
  number (rejected: the owner asked for a percentage, and the number is on Credits).
- Colour alone never carries the state (danger at none left, warning at 10% or less);
  the number and the label do. Terms impact: none (NV-13).

## 2026-12-17 Play internal testing may start before the Drive device acceptance passes (DS-24a, PL-10)

- **The DS-24 gate now blocks promotion from internal testing to closed testing, not the
  first internal upload.** `spec/drive-sync-acceptance.json` gains
  `internal_track_before_acceptance`; with it `true` the release workflow uploads the AAB to
  the internal track while `enforced` is `false`. Enforcing remains irreversible.
  Why: the internal track reaches only the operator and a few chosen testers, Drive backup is
  opt-in and holds no one else's data, and the remaining checks need a day-old backup, an old
  build and a second account, so waiting for them would delay the Play pipeline by days with
  little risk reduction. The checks still guard what they were written for: real users'
  backups, which first appear in closed testing. Alternatives considered: keep the gate before
  any upload (rejected for the delay above); drop the gate entirely (rejected: closed testing
  has 16 people who may enable backup); let CI refuse promotion (impossible, promotion is a
  manual Play Console step, so it stays a rule the operator follows). Terms impact: none.


## 2026-12-17: the version gate covers AI, credits and reports without locking out older apps (UP-10, RL-24)

Commit 5eddba54 extended the minimum-version gate to `/api/ai`, `/api/credits` and
`/api/v1/reports`, but v0.18.2 sends no version on those calls, so setting any
`min_supported` would have returned `426` to every installed v0.18.2 AI request.
UP-10 now lists the routes and lets a request with no version through on those three
routes only; a present version below the minimum is still refused.

## 2026-12-17: release review of v0.18.2..main, what was fixed and what was kept (RL-24)

Fixed: version gate for older apps on AI routes (UP-10), HSTS removed from the origin
(DM-04), earlier photos replay as images again (CL-09; commit db810b2f had changed it),
refresh signs out the token it sent, Google sign-in survives rotation, scanner no longer
flashes on recheck, nonce lifetime and store bound, atomic admin request ids, voucher
receipts bound to the code, the release secret check follows DS-24a, remaining actions
pinned to SHAs. Behaviours built without a spec now have one: GA-N1..3, HA-84..87, WS-S1/2,
CL-20, OB per-event rejects.

Kept as designed: a `401` stops the catalog draft worker (RL-26 test: the session is gone);
the in-memory idempotency caches (a restart loses them, HA-84); the 6 per minute telemetry
limit (the app retries `429` later). Open items went to `open-questions.md`.

## 2026-12-17 Credits refresh spins in place; Today's use drops the remaining line (HA-70c)

Tapping Refresh credits added a "Refreshing credits..." line inside the balance card and
pushed everything below it down, then pulled it back (layout shift). The header icon now
spins in its own slot, as the dashboard's step refresh does, and the values update in
place. Today's use also repeated the same fact twice ("used of cap" and "remaining"), so
it is now one used-of-cap row, a meter and a reset time. The backend field
`remainingCapMicro` is unchanged; the app no longer shows it. Terms impact: none.

## 2026-12-17 Meal planning moves out of chat into a fixed plan with its own small chat (MP-60..69)

Plan cards in the food chat mixed planning into the food log history, one card per
change. The Meal plan tab now holds one plan table with slot tabs (the meals chosen in
Profile) and a short planner chat that Claude uses only to edit that table, slot by
slot. The planner chat is not in chat history. **Add to today's log** appends a message
and a proposal to today's chat built from the plan's own estimates, with no AI call and
no credits, and the review table still gates every write (CF-11). Chosen over
migrating old plans (nothing converts; old cards stay read-only) and over plans for
several dates (one plan, no date). Rest-of-day and tomorrow planning are dropped;
the user asks Claude for the slots they want. Terms impact: none new (MP-69).

## 2026-12-17 Meal plan tab: older backups keep the current plan, and the chip opens the tab (MP-67, MP-68)

Restoring a backup that has no plan leaves the current plan alone instead of emptying it,
because a restore should not silently delete planning work the backup never held. The
composer shortcut and the plan suggestion chip open the Meal plan tab and the chip hides
once the plan has a meal. The food chat no longer offers `propose_meal_plan` (prompt
version 2026-12-17.1); the app has no local account-deletion wipe for any data, so the
plan follows the same rule as chats. Terms impact: none.

## 2026-12-17 Settings puts Legal last; Profile becomes an overview with three pages (ST-25, PR-16..20)

Legal sits next to Account management so the preference groups come first, and the Privacy
switch group is renamed Data sharing. Glass size moves into Profile > Daily targets beside
the other targets, saved with Save changes. Profile was growing past one screen, so it is an
overview of three rows with their own pages, but with one shared draft and one Save so the
existing save, failure and discard behaviour (PR-14) is not duplicated per page. Targets stay
in Profile (one editor); the Dashboard opens them rather than editing them. Chosen over
putting targets on the Dashboard (two editors for one number) and over separate Save per page
(lost edits when moving between pages). Terms impact: none.

## 2026-12-17 Back returns to the previous tab; pages slide and tabs fade; design-tip guidance (NV-14, NB-01, NB-13, UC-11..21)

The owner reported that Food log, then Profile, then Back landed on Chat, and that some back
gestures shrink the page toward the centre from the four corners. The first was spec: NV-02
said back from any tab returns to Chat. It now returns to the previous tab with a trail and
each tab keeps its place (NV-14). The second was the library's default predictive back, which
the 2026-12-13 NB-01 draft had even asked for; the owner disliked it, so NB-01 is a horizontal
slide set explicitly for every route, and tab-to-tab changes fade (NB-13). The ten tips in the
video are recorded as UC-11..UC-21 with what the app already met and what changes: the check
mark on selected chips (UC-16), empty-state copy (UC-18) and a readable prose width on the site
(UC-20). Terms impact: none.


## 2026-12-17 Select food replaces the planning shortcut in the + menu; the planner chat looks like the food chat (MP-70..72)

- **Why:** the owner moved planning into its own Meal plan tab (MP-60), so the + menu slot is
  better used for picking a saved food directly, which needs no AI, no credits and no search by
  Claude. The tab's planner chat also looked unlike the food chat, so it now shares its look.
- **Decision:** the + menu is Take photo, Choose photos, Scan barcode and Select food, reusing
  the Log saved food flow and its review table (CF-11). The planner chat uses the food chat's
  bubbles, composer and chips without a + button. MP-40..42 are marked superseded; what the
  Meal plan suggestion switch still controls is MP-Q6.
- Alternatives: keep the planning shortcut beside Select food (crowds the menu and duplicates
  the tab). Terms impact: none.

## 2026-12-17 The credits ring is remembered across restarts (NV-12a)

- **Why:** the owner closed and reopened the app and the percentage in the chat header was
  blank until the first credits refresh finished. NV-12 said the ring shows only its track
  until a summary loads in the session, so a cold start always began empty.
- **Decision:** keep the last summary on the device for the signed-in account and show it at
  once; replace it with each newer summary; keep it when a refresh fails. Cleared on sign-out.
- Alternatives: show a spinner until loaded (still empty on open); persist only the percentage
  (Credits and Usage would still start blank). Terms impact: none (the balance is already
  shown). Architecture impact: one device-local entry (ARCH-01).

## 2026-12-17 The chat opens at the newest message (DC-07a)

- **Why:** on reopening the app the whole chat was seen scrolling down. The list started at the
  top and CS-01's follow-the-newest rule then scrolled to the end, animated when motion is on.
- **Decision:** the first frame is already at the end; animation stays for new replies only.
  Scroll spot across tab switches (NV-14) and search jumps are unchanged. Terms impact: none.

## 2026-12-17 A tab opens its own page, never a remembered Settings (NV-14a)

- **Why:** Settings, then Chat, then the Profile tab landed on Settings. Cause in code: leaving
  for Chat saves the Profile tab's back stack, Settings included, and tapping Profile restores
  it. NV-14's "keep their place" and NV-02's "Settings is part of the Profile tab" allowed it.
- **Decision:** a tab's place is its own state only; pages opened from a tab are dropped when
  I leave for another tab. Other transition roughness is collected as NV-Q5. Terms impact: none.

## 2026-12-17 Sign out moves to Profile; Settings drops the account block (ST-25a, PR-21)

- **Why:** Settings opened with the avatar, name, email and Sign out, which Profile already
  shows (PR-11). The owner wants Settings cleaner and Sign out beside the account details.
- **Decision:** remove the block from Settings; put Sign out at the bottom of the Profile
  overview with the same confirmation. Deletion stays in Settings. UI, preview and code follow
  later. Terms impact: none.

## 2026-12-17 One fade for every screen change, no slide (NB-01, NB-03, NB-13, ST-13)

- **Why:** the owner likes how the bottom bar changes screens and dislikes the slide when going
  from Profile to Settings; with the slide, Settings, then Chat felt wrong. The same day's earlier
  decision (NB-01 slide, NB-13 pages slide) is reversed.
- **Decision:** every push, pop and tab change uses the bottom bar's fade through (90 ms out,
  150 ms in). The back gesture commits the same fade and the page does not follow the finger.
  NB-02 (arrow and gesture are one handler) and the guards (NB-05, NB-06) are unchanged.
  DESIGN.md Motion follows with the code. Alternatives: slide only for deeper pages (the
  rejected design); no transition at all (a hard cut; the fade is already what the bar does).
  Terms impact: none. Not built: the app and the NB-01 test change later.

## 2026-12-17 Tab taps and links always land on the page they name (NV-15, PR-19)

- **Why:** the owner reported three cases on the phone: with Settings open, the Profile tab did
  nothing visible and only Back left it; Settings, then Chat, then Profile returned to Settings;
  the Dashboard Edit targets pencil opened Settings, not Daily targets. NV-14 kept a tab's whole
  place, Settings included, and PR-19 did not say a link beats it.
- **Decision:** four rules (NV-15): a tab opens its own page; tapping the current tab closes the
  pages opened from it; a named link drops any remembered place and shows its page; a restored
  tab brings back only its own state. The first two were already NV-14a's intent; the code branch
  for rule 2 failed on the owner's phone and is to be diagnosed with the fix. Terms impact: none.

## 2026-12-17: privacy text names the device-local credits summary (NV-12a)

- **Why:** release review of v0.20.0..HEAD. NV-12a keeps the last credit balance summary in
  DataStore, scoped to the account and session, cleared on sign-out. The "Stored on your phone"
  lists (site and in-app, RL-16) did not name it.
- **Decision:** add one clause to both lists and set the privacy page date to 17 December 2026.
  Terms impact: none; credits clauses (9, 15) and the data clause (11) already cover it, and no
  new service, AI output or off-device flow exists in the range. Terms wording and Version date
  unchanged.

## 2026-12-18 Food from My Foods or typed by hand is logged in the chat (MP-70, MP-73, FL-13, MP-42)

- **Why:** the owner: logging from the Food log never showed up in the chat, so the day's
  conversation missed meals. He wants Select food and a manual entry in the chat's + menu,
  posted as if he had asked, following the normal proposal flow but with no AI tokens. The
  Meal plan suggestion switch in Settings had nothing left to hide once planning left the + menu.
- **Decision:** the + menu gains **Enter manually** beside **Select food**. Finishing either posts
  my message and a local reply with the usual proposal card (MP-73), the same local-turn shape
  as a scanned barcode. The Food log's Add button and sheet go (FL-13 superseded). The switch,
  the leftover plan chip and the preview's planning action go; the stored value stays for backup
  compatibility (MP-42, MP-Q6 answered).
- **Alternatives:** keep the Food log entry and also post a chat turn from it (two ways to do
  one thing, and a turn appearing in a chat I was not looking at); open the review table first
  and post the turn after Confirm (the chat would miss proposals I dismiss, unlike every
  other turn).
- **Terms impact:** none. No new AI output, data flow or service; the Terms already cover food
  I log myself. Architecture impact: none (ARCH-01): the existing local-turn path.

## 2026-12-18 Daily targets opens on the Dashboard tab; the Dashboard loses the plan panel (PR-19, NV-15, DH-25, DH-26)

- **Why:** the owner: the Dashboard pencil opened Daily targets inside Profile, so Profile then
  stayed on it, and Dashboard then Profile brought it back. A pencil also reads as editing on the
  spot. He no longer wants the meal plan on the Dashboard, and the weekly cards spend room on a
  text button.
- **Decision:** the Dashboard's **Daily targets** (`flag` icon) and **Set target** open the Daily
  targets page on the Dashboard tab's own stack; Back, Save and a Dashboard tap return there and
  Profile keeps its own place (PR-19, NV-15 rule 3). The Today's plan panel goes (DH-26, MP-38
  and DH-23 superseded, MP-Q2 answered). Weekly cards move Open food log to a header icon and put
  the average and the selected day in one row (DH-25).
- **Alternatives:** keep Daily targets in Profile and reset Profile to its overview on the next
  tap (still moves me to another tab, and still surprises the next Profile tap); edit targets in
  a Dashboard sheet (a second copy of the target fields and their checks); a trophy icon (reads
  as an achievement, which the app does not have); keep the plan panel behind a setting (the
  setting he just asked to remove for chat).
- **Terms impact:** none. Navigation and layout only.

## 2026-12-18 Chat totals as four matching columns; time beside the follow-up buttons; drink dates only when they differ (TS-03, FU-06)

- Why: on a 360dp phone the energy figure, "kcal" and "of 2,000" ran into the Protein
  column and sat lower than the macro columns. Under a saved proposal the time took a
  line of its own below the Change... and Log again buttons. A drink on a proposal card
  showed its ISO date even on today's chat, and the date went away once accepted.
- Decision: energy becomes a column like the macros (label above, value below, a little
  wider), with the target as a muted " / 2,000" after the figure. The turn's time moves
  to the start of the follow-up button row when that row shows. A proposed drink shows
  its date only when it differs from the chat's food day.
- Alternatives: two rows of totals (taller strip, rejected by TS-02); dropping the calorie
  target from the strip (loses data the dashboard and chat both rely on); the time at
  the end of the button row (it then jumps when the buttons wrap).
- Terms impact: none. Layout and display only.

## 2026-12-18 Lists get an edge bounce of their own (LK-53)

- Why: Piyush asked for the feel of apps where a list gives a little past its end and
  comes back with motion; on his phone the chat did nothing visible at the top. The
  2026-12-11 entry kept Android's stretch and ruled out a custom rubber band; he has now
  asked for one.
- Decision: one shared edge bounce on the main scrolling screens, a resisted pull capped at
  96dp that springs back with no overshoot, plus a small capped bump when a fling reaches
  an end. It replaces the stretch effect in the app and is off when system animations are
  removed or a sheet is open.
- Alternatives: keep Android's stretch (what he found flat); an iOS-style bouncy spring
  with overshoot (reads as playful and slows everyday scrolling, against LK-18).
- Terms impact: none. Motion only.

## 2026-12-18 Usage shows credits only (UL-09)

- **Usage drops tokens and model names.** Why: Piyush asked for a usage screen that stays
  useful without the detail from the own-key days; with hosted credits (spec 24), users
  pay in credits, so tokens, cache counts and model names only add noise. Usage now shows
  credits used, a request count with the balance, credits per day, where credits went by
  four plain features, and a one-line-per-request history. Tokens and models stay stored
  for telemetry (UL-01, RSI-01). UL-02 and UL-03 are replaced. Terms impact: none.

## 2026-12-18 The meal plan reads at a glance (MP-74)

- **Day meters, informative tabs, two-line items and chips that follow the meal.** Why:
  Piyush found the Meal plan tab "still not optimal" in looks, in how it works and in how it
  shows data. The day total was one long muted sentence, a tab showed nothing until opened,
  item rows ran name and portion together, the chips always offered dinner, and Clear plan
  sat at the end of the chat. Now the top reads as calories and protein meters with carbs
  and fat, each tab shows its calories or state, items put the portion on a second line,
  chips name the selected meal and Clear plan moves into Plan options. MP-71 (the planner
  composer matching the food chat) is built in the app in the same round. Terms impact:
  none.

## 2026-12-18 Every label food with a barcode is shared, status shrinks to one line (PK-17b)

- Observed: saved foods still said "Not shared: check brand, pack size and complete label
  nutrition", and the food detail spent a heading, a paragraph and a button on it.
- Operator: share everything with a barcode or enough information, since every draft is
  reviewed; make the shared/not shared label small and near the bottom.
- Decision: the app requires only what the server requires (barcode, name, basis, energy,
  protein, carbs, fat, energy consistency); brand, pack size and other nutrients are sent
  when known. One more saved-food sweep applies the wider rule. Typed or estimated foods and
  foods without a barcode stay local until the catalog can hold them (PK-Q6, PK-Q7), because
  the server accepts only `label_photo` and `web_search` sources and keys drafts by barcode.

## 2026-12-18 Meal planner spec cleanup: archive the chat-card design (MP-20..74)

- Observed: spec 25 still carried the chat-card design (plan cards, Replaced and Discarded,
  Log this, the dashboard panel, the composer shortcut and Settings switch) next to the
  Meal plan tab that replaced it (MP-60..74). The Acceptance section tested only the old
  design, so no step described the tab that ships.
- Decision: no behaviour change. Add a map of live, live-in-part and archived requirements
  at the top of the spec, mark each superseded section **Archived** in place (numbers and
  text kept so decisions and tests that cite them still resolve), shorten the status
  header, rewrite Scope and Acceptance for the tab, and update the spec index row.
- Why: spec-first needs the acceptance list to match what is built. Deleting the old
  requirements would break references in decisions and tests.
- Alternatives: delete the archived text (loses history); move it to a separate file
  (breaks section links). Terms and architecture impact: none.

## 2026-12-18 Meal plan: planned-on date, hand edits, undo and add all (MP-75..79)

- Observed: the fixed plan never expires, so an old plan looks current; any change, even
  one portion, costs a chat round trip and credits; a change Claude made can only be undone
  by asking again; and each meal is added to the log one tap at a time.
- Owner: do all of it and decide the details; improvements come later.
- Decision: show the date the plan was made and say so when it is from an earlier day
  (nothing blocked); let me edit or remove an item by portion text and amount chips, locally;
  keep one level of undo for any change; add every available meal to the log in one
  transaction, each through its own review. Why: trust in what the plan shows, no credits for
  small changes, fewer taps on a day I follow the plan.
- Alternatives: expire or auto-clear an old plan (loses my edits); full nutrient editing
  per item (the review table already does that after Add); several undo levels (more state
  than the need justifies). Terms and architecture impact: none.

## 2026-12-18 Meal plan screen: options in the header, no date line, no Add all, dictation in the planner (MP-71, MP-74, MP-75, MP-78)

- Observed: the owner reviewed the built Meal plan screen. The "Your plan" heading with its
  options icon, the "Planned earlier" line and the Add all button took room the planner chat
  needs.
- Decision: Plan options moves to the page header and the heading goes; the date line goes
  (the plan still records the day and old plans still lead with Plan my day); Add all is
  withdrawn, since meals are added one at a time; the planner composer gains Dictate like the
  food chat, still with no + button.
- Why: more room for the chat and a screen closer to the food chat. Alternatives: keep the
  date line only when old (still one more line to read). Terms and architecture impact:
  none; dictation uses the same Android speech path as the food chat (privacy text already
  covers it).

## 2026-12-18 Plan: Play updates the app and the in-app GitHub download is removed (UP-12)

- Operator: builds are released through Google Play (internal testing from v0.19 on, then
  the automatic upload from v0.22.0). The in-app update that downloads the APK from GitHub
  (SU-05a) should go, and updating should be automatic through the Play Store.
- Decision: record it as a planned requirement (12 UP-12) and an open question (UP-Q1, what
  the website's Download button does). Nothing is built or changed now; it is work for later.
- Why: two update paths for one app is more to maintain and to explain, and Play already
  updates apps itself (UP-09). Alternatives: keep the site APK and its updater for people
  outside Play (kept as the answer to UP-Q1 if wanted). Terms and architecture impact: none
  now; UP-12 lists them for when it is built.

## 2026-12-18 Onboarding: one guided six-step setup, local-only state (spec 39)

- Observed: the operator found the first run haphazard: a credits page saying "not
  available" while the account synced, then Health Connect, camera and microphone prompts
  at separate moments, and Drive backup only in Settings.
- Decision: one setup after sign-in with a visible stepper: Terms (in-app reader, scroll to
  the end, then tick), Welcome, Permissions (one screen), Backup (with restore on a new
  phone), Credits, Done. All permissions are asked once up front; denials are remembered
  locally, never sent to the server, and re-asked only in context. Clearing data or
  reinstalling runs the whole setup again. Credits stays inside the setup, skippable, with
  no starter credits. No telemetry text or events in the setup; Diagnostics stays a Settings
  switch, named in the Terms and Privacy Policy.
- Why: one clear path, nothing left half-configured, and the operator wants users to
  finish setup in minutes. This reverses the earlier recommendation of GA-Q-perm (b), which
  asked camera and microphone only in context; they stay available in context as a
  fallback. Alternatives: Health Connect only at launch (users still meet scattered
  prompts); syncing the done flag with the account (rejected: the operator wants a reset to
  ask everything again). Terms impact: the Terms and Privacy Policy gain the diagnostics
  default-on sentence and the in-app reading step; set the review date at release.
  Architecture impact: none expected (bundled Terms copy with a CI version check).

## 2026-12-18 Onboarding: no Skip all (spec 39 ON-10)

- Operator: skipping the whole setup must not be easy. Decision: the stepper has no Skip all;
  each of Permissions, Backup and Credits has its own skip, one step at a time, and Terms
  cannot be skipped. Why: users who decline still see each explanation once, and the setup
  keeps its purpose. Alternative rejected: a Skip all link on steps 2..5. Terms and
  architecture impact: none.

## 2026-12-18 Tool calls and results always pair in a request (CL-08a, FR-06)

- Observed: on v0.22.0 a food chat failed every reply with the API's 400 "unexpected
  `tool_use_id` found in `tool_result` blocks". The stored history can fall out of order:
  a user turn's tool results are fixed against the last completed message when the request
  starts, and FR-06 moves the turn to the end when it is saved. A local turn added while
  the request was running (Add to today's log on the Meal plan tab does not wait for the
  chat) then sits between the turn and the call it answers. From then on every request in
  that chat replays the broken pair and fails, retry included.
- Decision: rebuild the saved turn's results for the message it now follows, and check
  every assembled request before sending: drop a result with no matching call in the
  previous message, answer an unanswered call with an `is_error` result, and put results
  first. The check repairs chats already saved in a broken order. Why: the API rejects the
  whole request for one unpaired block, so one bad turn made the chat unusable.
- Why the checks missed it: the CL-05f live check sends hand-built request shapes, one
  tool round trip at a time, never a history assembled by the app's repository; no unit
  test ran a multi-turn conversation through the repository against an API that enforces
  pairing. A CI test now does (CL-08a), with local turns, lookups, a retry and a turn added
  mid-request. Alternatives: block the Meal plan Add while a chat reply runs (still leaves
  broken chats on devices, rejected alone); drop the whole history after a 400 (loses
  context, rejected). Terms impact: none (no new feature, data flow or AI output).
  Architecture impact: none (request assembly inside the app).


## 2026-12-19 Terms and Privacy Policy move to version 19 December 2026 (TM-04, ON-04)

- Decision: the operator approved the Terms and Privacy Policy edits that spec 39 requires
  and chose a version bump. The Terms gain (1) in-app acceptance after reading the Terms to
  the end (section 2), (2) Health Connect setup turning on health summaries for Claude
  (section 7) and (3) Diagnostics and usage on by default and where to turn it off
  (section 11). The Privacy Policy no longer says body and activity sharing is off by
  default and names Settings > Diagnostics and usage. The visible version date is the
  in-app acceptance version (ON-04), so it moves to 19 December 2026; the review date
  (TM-05) is 2026-12-19. Why: the Health Connect default changes what Claude can read, so
  the change is material rather than editorial.
- Not built yet: the server Terms record and the re-acceptance prompt for existing users
  (GA-05d, GA-05e). Until they ship, the new version applies to first acceptance on a new
  install and does not prompt existing installs. Play Health Connect and data-safety
  declarations must match the new text (operator task).

## 2026-12-19 Terms version moves the backend default too; preflight runs the backend tests (RL-21, RL-23, HA-70b)

- Observed: the v0.22.1 release run failed in "Build, test and push backend image":
  `HA_70b_default_terms_version_is_the_date_on_the_published_terms_page` expected the
  backend default `2026-12-17` and the published Terms page says 19 December 2026. v0.22.1
  is not moved or deleted (RL-23); the fix ships as v0.22.2.
- Decision: `VoucherService.DefaultTermsVersion` becomes `2026-12-19`. This also corrects
  the note in the entry above: the backend version is the one voucher redemption and credit
  purchase check, so existing accounts are asked to accept the new Terms at their next
  redemption (the app already shows the checkbox when `currentTermsVersion` differs).
  The wider re-acceptance prompt (GA-05d, GA-05e) is still not built.
- Why the preflight passed: RL-21 step 4 ran the Android checks only, while CI also runs the
  backend tests on the tagged commit. RL-21 step 4 now includes the backend unit tests
  (`dotnet test backend/Ahaarly.Api.Tests`), so a Terms or backend-version mismatch fails
  before the tag. Terms impact: none beyond the entry above.

## 2026-12-19 Terms asset runs before every lint task, and the preflight builds the release lint model (ON-04, RL-21)

- Observed: the v0.22.1 release run failed "Build and sign the Site APK" and "Build and sign
  the Play AAB". Gradle rejected `generateSiteReleaseLintVitalReportModel` because it reads
  the Terms asset folder that `generateTermsAsset` writes, with no declared dependency. The
  dependency rule listed task names one by one and missed the lint-vital model task, which
  only the release build runs; debug builds, unit tests and lint passed.
- Decision: every task whose name contains `Lint` now depends on `generateTermsAsset`
  (ON-04), instead of a list of names. The preflight also runs the release lint-vital model
  together with the release asset merge (`:app:mergeSiteReleaseAssets
  :app:generateSiteReleaseLintVitalReportModel`, and the same for Play), which fails on this
  mistake without signing keys. The release ships as v0.22.2 (RL-23). Terms impact: none.

## 2026-12-19 Play in-app updates for the `play` flavor (UP-13)

- Observed: after v0.22.2 was published, the app installed from Play showed no update option.
  The `play` flavor has no updater (UP-09), so a new version reached the phone only through
  the Play Store.
- Decision: add UP-13, planned and not built. The `play` flavor uses Google Play's In-App
  Updates API: a flexible update banner by default (check at most daily, Later per version
  code, Restart when downloaded), Play's immediate flow only for the UP-10 minimum-version
  gate, and a link to the Play listing when Play cannot offer an immediate update. The
  version comes from Play on the phone; nothing is sent to Ahaarly. Why: the in-app prompt
  is what Play users expect, and it covers the fix-release case (a broken build) without a
  GitHub download. Alternatives: let Play auto-update only (rejected: slow and not under
  Ahaarly's control after a bad build); force immediate for every update (rejected: blocks
  the app for a routine patch); reuse the `latest.json` banner with a Play link (rejected:
  a second, weaker prompt that cannot install). UP-12 (removing the GitHub updater) is
  unchanged and still open (UP-Q1).
- Terms impact: when built, name Google Play as the source of in-app updates in section 10.
  Privacy Policy: one line. Architecture impact: new `playImplementation` dependency and
  an on-device Google Play trust boundary; diagrams and README change with the code (ARCH-01).

## 2026-12-19 Remove the in-app GitHub download now; build Play in-app updates (UP-12, UP-13)

- Decision: the operator asked to remove the in-app GitHub update download ("we don't
  need that now"), moving UP-12 from planned to decided, and to build UP-13 with it. The
  operator then said only the spec is needed for now: the code is not built and the specs say
  so. A draft of the code is parked in a git stash for when it is wanted. UP-01..UP-08,
  UP-03a, UP-03b, UP-04a and UP-04b are marked removed (kept for history). The `site` flavor
  keeps only the Version row; the version gate (UP-10) still shows **Update required** on an
  API `426`, opening Google Play (`play`) or ahaarly.com (`site`). The app no longer reads
  `latest.json`, so the manifest minimum is no longer a client trigger; the API `426` is.
- Kept on purpose: the release workflow still publishes `latest.json` and the APK asset.
  Installed v0.22.x site builds read them to reach the first build without an updater, the
  backend reads the manifest for `min_supported`, and the website's Download button links the
  APK. A site install made from this release on has no way to update itself and must download
  again from ahaarly.com; that, and the Download button's future, stay open (UP-Q1). Why not
  delete the manifest too: it would strand every installed site build with no path forward.
- Terms impact: section 10 names Google Play (editorial, no Terms version change, TM-04).
  Privacy Policy: the daily version-file check and the Settings switch for it are removed;
  one line says updates come from Google Play. Architecture impact: the GitHub download
  path and the `latest.json` read leave the update data flow, and a Google Play on-device
  boundary is added in the `play` flavor (ARCH-01). Telemetry: `update_action` stays and the
  Play flow reuses it; `update_error` hash_mismatch is no longer emitted.

## 2026-12-19 A food chosen from My Foods reads as one quiet done-line (MP-73, LK-10)

- Observed: on the phone, adding a food with + then Select food showed the sentence "From My
  Foods. Review before saving." as plain body text, while Claude's own My Foods lookup shows
  the quiet line "Checked your saved foods" with a done tick. The two looked unrelated.
- Decision: the local reply becomes the line "From My Foods" with the same tick, size and
  colour (LK-10), without "Review before saving". The proposal card below it is still the
  review and still gates the write (CF-11), so nothing about the safety rule changes. Old
  stored replies show the new line without any data migration. Enter manually, From your
  meal plan and Read from label are unchanged for now and tracked as MP-Q-LINE. Terms impact:
  none (wording and layout only). Architecture impact: none. Code is not built yet.

## 2026-12-19 All local logging replies are the same quiet done-line (MP-73, LK-10, MP-Q-LINE)

- Decision: the operator answered MP-Q-LINE with "match all". Select food, Enter manually,
  Add to today's log and a label turn now all reply with one quiet done-line ("From My
  Foods", "Entered by you", "From your meal plan", "Read from label") in the style of
  "Checked your saved foods", without "Review before saving"; the proposal card stays the
  review and the only write gate (CF-11). MP-Q-LINE is closed.
- Code gaps to close when this is built: `ChosenFood.SAVED_REPLY` and `MANUAL_REPLY`, the
  meal-plan reply in `DayChatRepository`, the browser preview texts in `ui-preview`
  (`demo.js`, `app.js`, `management-review.test.js`); the label reply already reads "Read
  from label" in the app and only the preview adds the sentence. Terms impact: none.
  Architecture impact: none. Not built yet.

## 2026-12-19 Built: Play in-app updates, GitHub download removed, quiet local replies (UP-12, UP-13, MP-73)

- Built on main: UP-12 removes the site updater (banner, Check for updates, automatic-check
  switch, install receiver, `REQUEST_INSTALL_PACKAGES`, manifest and APK URL parsing and their
  tests and preview fixtures). `BackendVersionGate` keeps only the API `426`. UP-13 adds
  `com.google.android.play:app-update` 2.1.0 (latest stable on the official In-App Updates
  release notes, checked 2026-12-19) as a `playImplementation` dependency; the due check,
  per-version dismissal, route choice, status copy and the flow live in `core/update` behind
  a Play wrapper interface, tested with a fake. The Android RL-27 test of the release manifest
  is removed with the parser; the fixture stays for the backend.
- Required update: the **Update required** notice runs Play's immediate flow when its
  **Update** button is pressed, rather than starting it as soon as the notice appears, so a
  sign-in or barcode screen is not taken over without a tap. Open to change if the operator
  wants it to start on its own.
- MP-73: the four local replies are stored as the new lines and drawn with the LK-10 done
  glyph; old stored sentences draw the same line without a migration.
- Terms impact: section 10 names Google Play as the source of app updates (editorial, no
  version change). Privacy Policy: the Update check section becomes App updates. The site
  home page drops the website-build update copy. Architecture: platform diagram and README
  show the on-device Google Play boundary; the website no longer serves an updater.

## 2026-12-19 Every new version is a required update; Download opens Google Play (UP-14, UP-Q1)

- Operator answer to UP-Q1 and the required-update question: updates come from Google Play
  only, and every new release gets a pop-up that has to be completed, so that no one runs a
  build many versions behind an API that has moved on.
- Decision: UP-14. Any newer version that Play reports for this phone opens a full-screen
  Update Ahaarly screen and Play's immediate update, with no Later; cancel or failure keeps
  the screen with Update; no Play answer never blocks. The check runs on every start and
  foreground. The flexible banner of UP-13 3 is removed. The home page's Download buttons
  open the Play listing; the Releases page keeps its APK history until UP-Q2 is settled.
- Gaps the implementer filled: a release reaches each phone through Play on Play's schedule,
  so the server gate (`min_supported`, UP-10) remains the real protection for an
  incompatible API; offline with a known update still blocks; the Play listing is only
  visible to testers until open testing (M10c), so the website's button opens a page most
  visitors cannot install from until then.
- Terms impact: none beyond UP-13. Privacy Policy: one sentence. Architecture: label of the
  Play boundary only.

## 2026-12-19 The APK stays on GitHub; the website offers none (UP-Q2, UP-14 6)

- Operator: "We can keep it in GitHub. Don't offer the apk on website anymore."
- Decision: the release workflow keeps building the signed APK and attaching it to the GitHub
  release; `latest.json` stays (the backend reads `min_supported`, installed v0.22.x site builds
  read `apk_url`). The Releases page keeps the notes and drops its Download button, APK links
  and checksum; the site's browser script no longer reads `latest.json`.
- Left for its own change (UP-Q3): the publication still mirrors the APK to `/downloads/` and
  the release verify step checks it, because stopping that touches the deploy script's
  rollback. Nothing on the website links it.
- Terms impact: none. Privacy Policy: unchanged (it already says updates come from Google Play).

## 2026-12-19 A calmer, richer app look from Uber and Zomato patterns (LK-54..61)

- Operator asked for small styling changes that make the app feel premium rather than
  generic, learning from Uber and Zomato, then approved all eight proposed ideas: "I agree
  on it. So we should apply it into the spec. And if there are some conflicting changes, we
  would have to overwrite".
- Decision: flat page band; one seven-size type scale; green only where it means
  something; five corner radii; one shadow only for floating elements; plain column heads
  with tiles only on meal and table headers; the user's own kept meal photo on Food log
  rows and the proposal card; three original empty-state drawings. Sources are listed in
  spec 30.
- Overwritten: LK-03 and LK-04 (gradient, decorative shapes, two-tone title, 20dp radius),
  LK-06 (40dp tiles on content cards), LK-09 (tinted capital column heads), LK-43 (accent
  row glyph), DESIGN.md's type sizes (17, 23 and 30 move to 18, 24 and 32), radii (8dp
  thumbnails, 20dp band) and the no-shadow rule (one floating shadow allowed), and IC-07
  (the lettered tile is neutral, no longer green).
- Gaps filled: the chat's totals strip stays compact (LK-02), so its calorie figure steps
  up to `titleMedium` rather than the display size; the Food log still gets no Add action
  in its empty state (FL-13); the nutrition facts panel keeps its own label sizes.
- Left for its own change: the admin band (spec 29 WS-07) still matches the old gradient
  band and keeps `bandHighlight`; it changes only with a spec 29 edit.
- Terms impact: none (presentation only; LK-60 shows a photo the user already keeps on the
  phone, with no new data flow). Architecture: none.

## 2026-12-19 Motion and micro-interactions across the app (LK-62..82)

- Operator asked for fluid motion wherever premium apps have it, without slowing the app,
  then approved all twenty proposed ideas: "let's fold all of those into the spec ... I'll
  try applying those into the UI preview to see how it feels, and then we'll see if I want
  to undo something."
- Decision: one motion scale and tokens, five richer moments, pressed scale, platform
  haptics, and specific motion for chat sending and replies, the proposal card, list rows,
  photo capture and viewer, a sheet-based saved-food picker, Save to My Foods, tabs, rows to
  pages, days and steps, sheets, profile photo, backup, credits and Dashboard, plus
  performance and reduced-motion limits (LK-82). Sources are listed in spec 30.
- Overwritten: LK-12, LK-14, LK-18, LK-27 (refused voucher only) and LK-29 as marked in spec
  30, and DESIGN.md's motion summary and its line against reward animations.
- Gaps filled: exact durations, the shake size, the low-RAM and Android 12 fallback and the
  5% janky-frame check were chosen from Material, Android and Apple guidance; the operator
  will judge them in the preview.
- Terms impact: none (presentation and haptics only). Architecture: none.

## 2026-12-19 Type scale exceptions while building LK-55

- While building LK-55, two sizes in the app were not on the seven-size scale: the figure
  inside the credits ring (10, fitted inside a 28dp ring like the calendar date) and the
  Profile avatar initials (27). Decision: the ring figure is the second icon annotation
  next to the calendar date; the avatar initials move to `titleLarge` (24), the nearest
  step. The preview's large-text setting approximates the system font scale and is not
  checked against the scale.
- Terms impact: none. Architecture: none.

## 2026-12-19 NB-01's one fade gives way where LK-74..76 say (built with LK-74..76)

- While building LK-74..76, NB-01 (2026-12-17) still said every page change is the one
  90/150 ms fade with no movement or scale. LK-74..76 were approved later the same week, with
  the operator's note that he will try them in the preview and undo what he dislikes.
- Decision: NB-01 keeps one shared transition, now LK-74's 200 ms fade through (70 ms out,
  130 ms in, the incoming page scaling from 0.98), for tabs and every page change not named
  below. LK-75's grow-into-page applies to a My Foods food and a Dashboard detail (both
  in-screen detail pages); a Food log entry opens an action sheet, not a page, so LK-77
  covers it. LK-76's shared X axis applies to Profile subpages, the pages opened from
  Settings, and the setup steps. Neither the chat nor the Food log has day arrows today
  (dates change through the chat list and the Food log's own routes), so LK-76's day slide
  has nothing to attach to yet. This reverses the 2026-12-17 "no slide" choice for those
  pages only; if the operator still dislikes the slide next to the bottom bar, LK-76 is the
  one to undo.
- Terms impact: none (presentation only). Architecture: none.

## 2026-12-19 How LK-54..82 were built, and what was approximated

- The operator asked for LK-54..82 to be built in the preview and the app together, straight
  to main in small commits, and will check the preview and the tests locally before a release.
- Decisions made while building: the celebration (LK-63, LK-80) is drawn in Compose and CSS
  (twelve theme-coloured dots, 600ms, once per phone), so no Lottie dependency or file is
  added; LK-82 allows up to two Lottie files but requires none. A filled bookmark (IC-01's
  fill 1) is fetched by `scripts/fetch_icons.py`, which now accepts `<symbol>_fill1`. The
  moments that play once per phone keep a local flag that is not backed up.
- Approximations, listed in spec 30 under LK-82: the LK-66 and LK-70 photo moves use scale
  and fade rather than shared bounds; LK-75 does not follow the predictive back drag; LK-77
  native sheets keep Material's timing; LK-80 covers vouchers only until Play credit packs
  exist. Each can be tightened after the phone check.
- Terms impact: none (presentation and haptics only). Architecture: none.

## 2026-12-19 Photos are read once (CL-09c, MF-18)

- The operator saw Chat rows of 4.34, 5.55, 7.72 and 7.81 credits on 2026-12-19 beside rows
  under 1.4. Learning telemetry for chat turns over 30 days: Sonnet (photo, MR-03) turns
  average 21,000 to 24,000 cache-write tokens and up to about 30,000, with no cache read,
  for 5.8 to 8.3 credits at rate card version 1 (cache write $2.50 per million on Sonnet).
  Haiku and Sonnet caches are separate, so a photo turn's whole prompt is written cold.
  The server prices real usage once per call; nothing is charged twice. A pair in the same
  minute is one turn's second call reading the cache.
- Part of the prompt was earlier photos: every retained photo in the 12-message window
  went again as a full image on every request. A change on 2026-12-17 (db810b2) sent images
  only for the latest turn, outside the spec (CL-09 said replay unchanged); the refactor
  that moved replay into `DayChatReplay` minutes later (20ca2a8) dropped it, so production
  kept full replay, which matched the spec.
- Decision (the operator, 2026-12-19): a photo is processed once. Later requests replay
  text: the turn's own text and app context, Claude's reply as the photo's record, and a
  marker per photo. The photo turn carries a one-request note so Claude records what later
  turns need. This is a second exception to CL-09's append-only replay beside CL-09a; the
  CLAUDE.md rule on stored turns names it. Saving a chat item to My Foods should reuse that
  record and the barcode instead of uploading the photo again (MF-18, approved, not built).
- Cost of the change: Claude can no longer look at an earlier photo again; a question about
  it is answered from its reply, or the user sends the photo again. The cache prefix now
  changes at the previous photo turn once, which is far smaller than the images it drops.
- Terms impact: none (fewer photo sends to the same processor for the same purpose).
  Architecture: none (same components and flows; only what a request carries shrinks).


## 2026-12-20 Source link allowed on label-photo products (AV-23, SC-01, SC-07)

- **A `label_photo` product may carry an optional source link, set by an operator in
  review or from the admin AI check's cited page; `source` stays `label_photo`.** Why: most
  Android drafts come from a label photo with no URL, but once an operator runs Check with
  AI and finds the same product on a cited page, that page is a useful, checkable record
  of where the values were cross-checked, and a later correction can replace the link.
  Alternatives: convert the row to `web_search` (rejected: it misstates where the values
  were read from and weakens SC-01); per-field `fieldSources` only (kept for nutrients,
  but it records nothing when the page only confirms the product). Chosen by Piyush.
- Scope: the link follows AV-14 and AV-15 (a URL the search returned, identity checked or
  ticked by the operator). The Android app sends none and displays none in v1.
- Terms impact: none (public page URL, operator action). Architecture: none (one optional
  field on existing rows; same flows).

## 2026-12-20 Local water reminders; no server push (spec 17 DH-28..DH-33)

- **The app posts an opt-in water reminder itself, from a WorkManager check against the
  local drink log; there is no server push.** Why: the reminder depends only on on-device
  data (last drink, clock), so a server would add FCM, a token store and a data flow for
  nothing, and the repo keeps user data on the phone. Alternatives: server push (rejected:
  new service and privacy surface); exact alarms (rejected: restricted permission, Play
  review, unneeded precision for this).
- **Default On, set in Profile > Daily targets after Glass size; 2-hour interval (1 to 3
  selectable), window 08:00 to 22:00, at most 6 a day, skipped after any drink counted in
  the fluids total, and stopped for the day once the fluids target is met.** Why: the
  reminder supports the Fluids target, so it sits beside it, and Piyush wants it on for
  everyone; hourly would get switched off. It saves instantly, outside the targets draft.
  Because Android needs the notification permission, nothing posts until it is granted; it
  is asked once, in context, at the first saved drink, which changes spec 39 (it said the
  app never requests it). Chosen by Piyush on 2026-12-20; no Log 250 mL action and no
  dashboard offer in v1.
- Cost: delivery is best effort under Doze and phone-maker battery limits. Terms impact:
  none. Architecture: a local job and channel only.

## 2026-12-20 Chat searches the shared catalog; source order; web search asks first (spec 15 LT-07..LT-13, spec 27 SC-28..SC-30)

- **The food chat gets a `search_catalog` tool backed by a new narrow endpoint,
  `POST /api/v1/catalog/search`, not a proxy-side tool.** Why: the tool then runs on the
  phone like `search_my_foods` (stored, trimmed, append-only), the proxy stays a
  pass-through (HA-13), and no stream rewriting is needed. Anti-scraping instead of
  no-endpoint: a query of at least 3 characters with wildcards stripped, 10 rows with no
  paging, thin rows (the full row stays behind SC-14 by barcode), 60 a day and 10 a minute
  per account, counts only. Alternatives: the proxy runs the tool loop (rejected: stream
  surgery, usage settlement, stored-turn changes) or fills the tool result in transit
  (rejected: replays and cache prefixes change). Chosen by Piyush.
- **Source order: My Foods, then catalog, then Claude's knowledge, then web search.**
  Generic foods skip the lookups. Catalog values come from the SC-14 row, never retyped by
  Claude (LT-09). Why: cheapest and most exact first; the web costs credits.
- **Claude may estimate a well-known packaged food from memory (amends SK-16).** It is
  marked "Estimated from memory", saved as `ai_estimate` and never contributed (SC-16,
  SC-01), so the catalog still holds only label or cited-page data. Chosen by Piyush.
- **Web search from chat asks first and runs once per message (LT-12).** The card states the
  credit cost; new usage purpose `chat_web_search`; its values are never contributed.
- Terms impact: one Privacy Policy sentence (food names sent to catalog search, not stored),
  Terms review before the tag. Architecture: new phone-to-API flow and allowlist entries,
  diagrams updated with the implementation (ARCH-01).

## 2026-12-20 Review page becomes a two-pane workbench (WS-14f)

- **The review detail page splits into a data pane and an assessment pane (Check with AI on
  top), with Approve, Edit and Delete in a sticky header strip, drafts as tabs, and a move to
  the next product after a decision.** Why: the operator reviews many products a day and the
  single vertical stack, with actions at the bottom of each draft, meant long scrolls for every
  product. Keyboard keys cover navigation and the check only, never Approve, so nothing is
  approved by accident. Alternatives: side-by-side drafts (rejected: cramped); a bottom action
  bar (rejected: needs scrolling). Chosen by Piyush. Layout only: no change to eligibility,
  POST contracts, audit or the stale-revision rule. Terms and architecture impact: none.

## 2026-12-20 Chat web results are contributed as drafts (amends LT-12; SC-06, SC-07)

- **A food found through web search in chat may be contributed to the review queue as a
  `web_search` draft with its cited URL, following the Share switch (spec 15 LT-12a).**
  Why: the user's credit already paid for the data, every draft is reviewed before anyone
  sees it, and the operator can reject a bad one; more drafts means a fuller catalog.
  Replaces the same-day rule that chat web values are never contributed. Safeguards kept:
  a canonical barcode is required (from the page or the user, else the food stays in My
  Foods), the draft records `barcode_on_page`, edited values are not sent as web
  provenance, a catalog miss is rechecked before sending. Chosen by Piyush.
- **Memory estimates (`basis: "knowledge"`) stay allowed when Claude is confident, as
  decided earlier, and are still never contributed (SC-01, LT-10).** Open for the operator:
  whether memory estimates should also be sent as drafts.
- Terms impact: PK-20 and the Privacy Policy sentence name web-found foods; Terms review
  before the tag. Architecture: none (the same draft route).

## 2026-12-20 First catalog draft is held, not dropped, until the sharing note is answered (RV-Q2, PK-18)

- **With sharing on and the one-time note unanswered, an eligible draft is stored as a pending
  share row and the note is shown; OK sends it, Turn off deletes it.** Why: the code skipped
  the draft when the note had not been seen (the direct enqueue sites in `DayViewModel`),
  so a new user's first shared product was silently lost and no prompt appeared, and the new
  chat web contributions (LT-12a) would have hit the same gap. Nothing leaves the phone
  before the user answers, so privacy is unchanged. Chosen by Piyush on 2026-12-20, taking the
  proposed default. Terms impact: none. Architecture: none (the same outbox and worker).

## 2026-12-20 No first-share note: sharing is silent while the switch is on (supersedes the RV-Q2 decision, PK-18, SC-08)

- **The one-time OK / Turn off note before the first share is removed. With the switch on
  (default) and the user signed in, every eligible save is queued and sent; the receipt says
  "Shared with Ahaarly" and Settings holds the switch.** Why: the operator wants more
  drafts; sharing is on by default and product data is not personal data, so a note before the
  first share only delays or loses the first contribution, and a user who objects turns it off
  in Settings. This also removes the lost-first-draft bug (RV-Q2) at its root instead of
  holding drafts as pending rows, which the same-day decision above did; that mechanism is
  withdrawn. Chosen by Piyush.
- Cost: no in-context notice at the first share. The Privacy Policy and the Settings
  subtitle are the disclosure (PK-19, PK-20), so both must say plainly that product data (barcode,
  name, brand, pack size, label nutrition, cited page URL) is shared for review by default and
  how to turn it off. Check the Play Data safety form against this before the tag (spec 23),
  and read the Terms and Privacy text (TM-05). Architecture: none.

## 2026-12-20 No required reviewers on the production environment (RV-Q5, RL-04)

- **The GitHub `production` environment keeps no required reviewers.** Why: the operator is
  the only person with access, so an approval gate would only add a click to every tag, while
  the environment's deployment policy (branch `main`, tags `v*.*.*`) already stops other
  branches from reading the signing secrets. Verified against the repository's environment
  settings on 2026-12-20. Revisit if a collaborator is added. Chosen by Piyush. Terms and
  architecture impact: none.

## 2026-12-20 Signing certificate pins are required (RV-Q4, RL-04, RL-21)

- **The release workflow fails when `AHAARLY_RELEASE_CERT_SHA256` or `AHAARLY_UPLOAD_CERT_SHA256`
  is unset or does not match the signed output, and the preflight fails before the tag when
  either is missing.** Why: with the pins optional, a wrong or swapped keystore secret would
  sign and publish a release that installed phones and Play reject (and that breaks in-app
  updates), found only after the fact; the digests are public fingerprints, so pinning costs
  nothing and fails early. Initial values: the digests of v0.24.0. Chosen by Piyush.
  Implementation is the next pickup. Terms and architecture impact: none.

## 2026-12-20 Copy diet for in-app text (UC-22; closes UC-Q1)

- **Screens explain only what the user needs to decide: no repeated Terms or Privacy text, no
  process narration, no restating system dialogs, one sentence per hint.** Why: the operator
  found small messages, mostly in onboarding, that add reading without helping a decision.
  Safety and health disclaimers, the Health Connect to Anthropic note, the Settings sharing
  subtitle and destructive warnings are exempt. Twelve specific cuts are listed in UC-22.
  Two choices worth recording: "Estimates, not medical advice" stays once in onboarding (on
  Welcome, not on the Terms step), because PL-Q5 and the Play listing promise it there; and
  "Ahaarly adds no encryption to backups" stays as the single backup note's last sentence.
  Chosen by Piyush on 2026-12-20, taking the proposed defaults. Terms impact: none.
  Architecture: none.

## 2026-12-20 Security review: gaps closed in spec, risks recorded (spec 40)

- **Four gaps get requirements (SEC-01..04) and three accepted risks are recorded
  (SEC-05..07).** Gaps: the barcode lookup had no rate limit (now 600 a day and 30 a minute
  per account); chat tool results and web text are untrusted with a validated, user-visible
  web query (LT-14); the recents preview is blanked by default (ST-27); the server never
  fetches a contributed URL (SC-31). Recorded: in-memory brute-force counters, no database
  encryption beyond Android's, and no remote sign-out of a lost phone. Why: the review found
  these were never decided in the specs. Also corrected SC-29, which wrongly said search was
  no faster than the unlimited SC-14. Chosen by Piyush, taking the proposed defaults. A
  deeper pass (dependencies, Cloudflare, Drive flow, proxy abuse) is scheduled before Play
  production (SEC-12). Terms impact: none. Architecture: none.

## 2026-12-21 Automatic daily calorie goal (spec 41)

- **The calorie target can be worked out on the phone each food day (Automatic), with the
  typed number kept as Fixed.** Fixed by the operator: Mifflin-St Jeor resting energy × 1.2,
  minus 10% to lose or plus 10% to gain, plus 25% of a rolling 7-day average of active calories
  (steps converted by body weight when there are no active calories), capped at about 250 kcal,
  all on the phone, labelled an estimate in the app and the Terms. Why: users should not have to
  look up a number, and comparable apps that add 100% of tracker calories during the day draw
  complaints about a climbing goal, double counting and over-generous wearable figures
  (MyFitnessPal, Lifesum; MyNetDiary adds 50% for that reason; MacroFactor adds none).
- **Product owner defaults, each the operator's to overrule:** floor 1,200 kcal female and
  1,500 kcal male (Harvard Health), applied after the goal adjustment and before the activity
  credit, so activity still shows at the floor; rounding to the nearest 10 kcal, halves up, per
  line so the breakdown adds up; steps converted at weight ÷ 3,000 kcal per step (100 steps a
  minute is about 3 METs, CADENCE-Adults; only the energy above rest counts); one activity
  source per day, active calories first, never both, and a zero total counts as no data; the 7
  completed food days before today, at least 3 with data, mean over the days with data; the
  goal is set once per food day and changes that day only on a saved edit or a recovered read,
  so it holds still and the cached Claude prompt stays stable; weight and height from the newer
  of Health Connect and new optional Profile fields (30 to 250 kg, 120 to 230 cm), because many
  users in India have no weight in Health Connect; no goal without birth year, sex, weight and
  height (no guessed sex), goal unset counts as maintain, adults 18 to 100 only; new installs
  and installs with no calorie target start on Automatic, installs with a target stay Fixed,
  never switched silently; Claude gets the automatic number only when the Health Connect kinds
  it used are shared with Claude (HX-01), and never weight, height or the breakdown; nothing new
  goes to Ahaarly's server (the profile sync keeps the last Fixed number); no new permission and
  no new Data safety type, but the Health Connect declaration text names the new use (operator
  checklist item 21); the Terms change is treated as material (CG-Q1). Terms impact: Terms
  sections 5, 6, 18 and 19 and the Privacy Policy's Health Connect section. Architecture: none
  (inside the existing app, existing read types and stores).

## 2026-12-21 CG-18 Claude line uses plain digits

The tester found that the automatic Claude line reads "1940 kcal" while acceptance item 8
showed "1,940". The spec now says plain digits, matching the existing Fixed line
("Daily calorie target: N kcal"), because a prompt that changes with the phone's number
format would rebuild the cached prompt and differ between users for no gain. Screens keep
grouped numbers (CG-13, CG-14, CG-16).

## 2026-12-21 Activity credit by goal (CG-07)

- **The activity credit's share and cap now depend on the Profile goal.** Lose keeps 25% of
  the 7-day average, capped at 250 kcal; maintain, gain and an unset goal (which counts as
  maintain, CG-01) use 50%, capped at 500 kcal. Decided by the operator on 2026-12-21, after
  spec 41 was first approved and built with 25% and 250 kcal for every goal. Why: wearables
  overstate burn (15% to 48% in the study MacroFactor cites), and over-crediting stalls weight
  loss, so lose stays conservative; for maintain and gain the risk is the other way, since at
  25% an active person is credited a few hundred kcal a day less than they burn, which works
  against a gain goal. 50% is MyNetDiary's default, already in the spec's research.
- **Spec changes:** CG-07 formula `min(cap, round10(share × average))` with the share and cap
  taken from the goal in force for the food day; the cap is reached from an average of 980
  (lose) or 990 (maintain and gain) because round10 rounds halves up; saving a different goal
  changes the share and cap at once (CG-09). Worked examples E2 (1,560 to 1,600) and E4 (2,800
  to 3,050, capped at 500) recomputed; new E10 (maintain, capped at 500, 2,540), E11 (gain, 300
  below the cap, 1,960) and E12 (goal not set, 2,240); lose rows E1, E3, E5, E6, E8, E9
  unchanged. CG-14 sub-line reads "A quarter of your ..." for lose and "Half of your ..." for
  maintain, gain and unset, with "Capped at 250 kcal" or "Capped at 500 kcal". CG-Q2's answer
  updated. Terms impact: none; section 6 already says only part of recent activity is counted,
  which stays true. Architecture: none.

## 2026-12-21 Calorie goal Terms change is material; Terms version moves to 2026-12-21 (CG-Q1, TM-04)

- Decision: the operator read and approved the Terms (sections 5, 6, 18, 19) and Privacy
  Policy wording for the automatic calorie goal and chose the default for CG-Q1: the change
  is material, because it adds a health-related output. The visible Terms version date and
  the review date (TM-05) are 2026-12-21, and `VoucherService.DefaultTermsVersion` becomes
  `2026-12-21` so the HA-70b test and the voucher and credit-purchase acceptance check agree
  with the published page (same fix as the 2026-12-19 entry).
- Not built yet: the wider re-acceptance prompt for existing users (GA-05d, GA-05e); existing
  accounts are asked at their next voucher redemption. Terms impact: as above.

## 2026-12-21 Drinks count in hydration by default; a drink linked to an earlier food gets a chat row; View drinks card (DH-34..43, OC-08..09, MF-19, SK-65..66, IR-15)

- Observed on the device: "250 ml Zero Sparkling Yuzu Orange" resolved from My Foods as a 0 kcal food
  without hydration; "This should count in hydration as well" produced an accepted DH-13 link review and a
  blank chat turn. Cause of the blank turn: the outcome card showed a linked drink only under a food saved or
  edited in the same turn (OC-03). Decision: OC-08 gives such a drink its own "Added to hydration" row and OC-09
  makes "no saved turn renders blank" a rule with a test. OC-03 also says the "counted as fluid" line comes only
  from a stored linked drink, never from the portion unit.
- Automatic counting: a per-food tri-state attribute (On, Off, Not set) rather than a name list in the app,
  because the local router has no model and a keyword list would count soup or miss "chaas". Claude classifies at
  save (SK-65), the user can switch it in My Foods, and every proposal shows a per-entry switch (DH-36) so
  CF-11 is kept and a wrong default costs one tap. Alternatives rejected: always asking (a follow-up is the
  complaint), a global drink-word list (wrong for soup and kadhi), and counting any food measured in mL (soup, curd).
- Comparable apps: Cronometer keeps a drinking-water goal and a Total Water figure from food and drinks; Garmin
  users ask for drinks to count automatically. Ahaarly's DH-11 (nonalcoholic drinks count, food moisture does not)
  is kept.
- Defaults chosen, all overrulable: classification examples (DH-34); decide, do not ask, for ambiguous items
  (DH-37); no drink row without a usable volume, with one sentence from Claude (DH-35); legacy foods stay Not set
  and no silent back-fill or AI pass (DH-39); alcohol never gets an automatic drink row and the validator rejects
  one (SK-66); Remember for this food defaults checked only after the user turns the switch On.
- View drinks card: volume made the prominent figure, time to the trailing edge, source and sync state demoted,
  link shrunk to a chip, synced state reduced to a glyph, cards 8dp apart; about 96dp per synced unlinked card.
  Link chip is a plain label (owner, 2026-12-21, DH-Q3). DH-Q1: no asking for ambiguous drinks unless the confusion is very
  large; the user can say "add it to fluids". DH-Q2 and DH-Q4: no extra prompts or passes, keep interaction minimal.
- Terms impact: none for any of these (same estimate clauses; one boolean added to the saved-food context already
  sent). Architecture impact (ARCH-01): none (one Room column with migration, one schema field).

## 2026-12-21 The app writes the not-counted note (DH-35, DH-35a, SK-66)

- Live tests against the real API showed the fast model proposes a fluid with no volume correctly (food, no drink
  row, no invented volume) but does not reliably write the sentence DH-35 asked of it; sometimes it sends the
  proposal with no text. The owner decided the app writes the note, and that interaction stays minimal: no question
  and no `ask_choice` for such a food.
- Chosen: a deterministic on-device test (not alcohol or soup keywords, and either a saved food On whose portion gave
  no volume, or a unit of mL, L, glass, cup, can or bottle) shows "Not counted in hydration: no amount given" with an
  Add amount path to the drink editor. Rejected: a new `propose_food_entries` field (needs a schema change, a
  prompt-version bump and a live re-check for a line the app can derive), and a second AI call. Cost of a miss is one
  missing line; the review switch and My Foods remain the controls.
- Terms impact: none (app text, no new data or AI output). Architecture impact (ARCH-01): none.

## 2026-12-21 Play Integrity, log-only, on hosted AI and voucher redemption (spec 42, PL-Q22)

- **Fixed by the operator:** build Play Integrity before go-live, start log-only with nothing
  blocked, run it in parallel with the closed test; the product owner makes the other
  defaults. Why (PL-Q22): hosted AI and vouchers cost money per use, and a script or modified
  app with a real session is the main abuse risk.
- **Standard requests, not classic (PI-02).** Google: standard requests are for "frequent,
  on-demand checks" with a few hundred milliseconds of latency after a warm-up; classic
  requests are for occasional checks of the highest-value actions, cost more and take
  seconds (overview, classic pages). Every hosted AI HTTP request and every voucher
  redemption is frequent enough for standard. Alternative: classic for vouchers (rejected:
  seconds of wait for a log-only signal, a second code path, and nonce bookkeeping).
- **Binding (PI-12).** `requestHash` = SHA-256 hex of `ahaarly-integrity-v1|action|request
  id`, using the ids the server already has (`Ahaarly-Request-Id`, `Idempotency-Key`). Google:
  at most 500 characters, hash rather than put data in plain text, recompute on the server
  and compare (standard page). The hash leaves out the account id and the voucher code: the
  request id is already unique per account (HA-11 check 3), and Google sees the hash.
  Known limit: a genuine device could mint tokens for request ids a script then uses (a
  token farm); Google's replay mitigation and recent device activity help, and log-only does
  not depend on it.
- **Inline header with a short wait, decode off the request path (PI-13, PI-20, PI-22).**
  The app waits at most 800 ms (AI) or 2,000 ms (voucher) for the token and then sends an
  error code instead; the server only queues the header and a worker decodes later. Why: the
  operator required no noticeable delay and no failed action; inline headers are also the
  path an enforcing mode would use later, so the log measures the real thing (including the
  app's wait, `Ahaarly-Integrity-Ms`, to tune the budget). Alternative: send the token in a
  separate call after the action (zero wait, but double the requests and not the path
  enforcement would use). Waits are admin settings returned in the credits summary, so the
  operator can tune them without an app release.
- **The server switch drives the app (PI-05, PI-06).** The app asks for tokens only when the
  credits summary carries `integrity`, which it does only when the mode is `log` and both the
  service account key and the Cloud project number are set. Why: nothing waits on the
  operator's console steps, a missing step costs no quota or latency, and it starts working
  when he adds them. The Cloud project number comes from the server, not the build, so no
  app release is needed to link a project.
- **Decode budgets (PI-23): 100 per account and 8,000 for the service per IST day.** Google's
  defaults are 10,000 decryptions and 10,000 token requests (classic plus standard
  preparations) per day per Cloud project, and 5 preparations a minute per app instance
  (setup, classic pages). 8,000 leaves headroom for tests and spikes. 100 per account covers
  a normal day's calls; a heavy account can reach about 200 Haiku calls at the 25-credit
  per-user cap (HA-23 worked example, about 0.11 credits a call), and checks after its first
  100 are recorded as skipped, which is enough for a log and stops one account using the
  service budget. Prepares are capped at 10 per
  install per day with Google's 5/10/20 s background retry schedule (error-codes page).
- **Never decode twice, never retry a decode (PI-22).** Google: repeated decryption returns
  empty device recognition and `UNEVALUATED` app and licensing verdicts (standard page). A
  `401`/`403`/`429` pauses decoding for 15 minutes so a credential or quota problem does not
  burn the budget.
- **Outcomes (PI-23a).** Request checks first (package, hash, a 120 s / -60 s timestamp
  window; Google states no maximum age and leaves the window to the developer, verdicts
  page), then `UNEVALUATED` (replay-like), app recognition, device labels, licensing.
  `device_basic_only` is kept separate from `device_failed` so the log can tell custom ROMs
  and unlocked bootloaders (which Google's text puts under `MEETS_BASIC_INTEGRITY`, "locked or
  unlocked") from devices with signs of attack. Google: on Android 13+
  `MEETS_DEVICE_INTEGRITY` needs "hardware-backed proof that the device bootloader is locked
  and the loaded Android OS is a certified device manufacturer image" (verdicts page). No
  official source quantifies false fails on Indian budget phones; the log-only stance stands
  and enforcement is PI-Q1.
- **Optional verdicts:** turn on `MEETS_BASIC_INTEGRITY`, `MEETS_STRONG_INTEGRITY` and recent
  device activity; leave device recall, app access risk and Play Protect off (PI-Q2). Why:
  the labels and activity level answer the abuse question; environment details make Google
  collect app activity and widen Data safety. The server ignores unknown fields because
  Play Console response changes "take effect immediately" (setup page).
- **Storage (PI-24, PI-25).** Only the verdict summary, never the token, hash, certificate
  digests or device recall; 90 days; deleted with the account. Play Integrity API Terms:
  "You may not use the Play Integrity API to fingerprint or track individual users or
  devices" (terms page), so records are per account and never joined across accounts.
- **Terms not material (PI-50).** Nothing is blocked, limited or charged; clauses 9 and 10 gain
  a short disclosure, and the version stays. Enforcement later is material. Alternative:
  treat it as material now (rejected: re-acceptance for a change with no effect on the user's
  rights would add friction before the closed test for no protection).
- **Privacy and Data safety (PI-51).** Google lists what the API collects (request hash,
  app metadata, licence status, a key attestation certificate and device attestation token)
  and says data "is not transferred to any third parties" and is deleted after a fixed
  retention period, and that the developer is "solely responsible" for the form (terms
  page). Play: data sent off the phone by an SDK must be declared; fraud prevention is its
  own purpose (Data safety help). So "Device or other IDs" gains Fraud prevention, security,
  and compliance and becomes not optional.
- **Library:** `com.google.android.play:integrity`, latest listed 1.7.0 (2026-12-16) on the
  release notes page, read 2026-12-21. Not verified as stable on Google Maven:
  `dl.google.com` and `developers.google.com` are blocked from this machine, so the developer
  confirms before pinning (Versions policy). The REST reference and any IAM role for the
  decoding service account were also not readable; the developer page names only a service
  account in the linked project and the `playintegrity` scope.
- Sources: https://developer.android.com/google/play/integrity/standard,
  https://developer.android.com/google/play/integrity/classic,
  https://developer.android.com/google/play/integrity/overview,
  https://developer.android.com/google/play/integrity/verdicts,
  https://developer.android.com/google/play/integrity/error-codes,
  https://developer.android.com/google/play/integrity/setup,
  https://developer.android.com/google/play/integrity/terms,
  https://developer.android.com/google/play/integrity/reference/com/google/android/play/core/release-notes,
  https://googleapis.github.io/google-api-python-client/docs/dyn/playintegrity_v1.v1.html,
  https://support.google.com/googleplay/android-developer/answer/10787469 (all read 2026-12-21).
- Terms impact: clauses 9 and 10, not material (PI-50). Architecture impact (ARCH-01): new
  flows to Google Play services and the Play Integrity API, a new secret, worker and table;
  platform diagram and README (PI-53).

## 2026-12-21 Google Play Billing credit packs (spec 43, PL-Q23, HA-Q3, HA-Q4, PI-40)

- **Fixed by the operator (PL-Q23):** build Play Billing before go-live, early enough to test
  and stabilise it on a Play track (M10b); billing protection goes on with it; store listing
  device checks stay off. The product owner makes the other defaults.
- **Own spec (43) with BL ids; HA-50..HA-58 stay as the summary.** Why: phase 2 needs about 60
  testable requirements (app, server, notifications, admin, Terms); spec 24 is already long and
  mostly built. Alternative: extend spec 24 (rejected: mixes built phase 1 with unbuilt phase 2).
- **Library 9.2.1, consumables, pending purchases enabled, auto reconnection (BL-01, BL-10).**
  Release notes list 9.2.1 (2026-12-08) as newest; the deprecation page accepts version 8
  until 31 Aug 2027 and 9 until 31 Aug 2028; "Your app must enable and support pending
  transactions for one-time products" (integrate page). Google Maven was not readable, so the
  developer confirms 9.2.1 there before pinning.
- **Selling switch `off` / `testers` / `on`, default `off` (BL-05, BL-05a).** Why: nothing may
  wait on the operator's console steps, and closed testers are real users who could pay real
  money; `testers` limits offers to license testers' emails during M10b, `on` opens sales at
  M10c. A paid purchase is finished in every state. Alternative: a build flag (rejected: needs
  a release to start or stop selling).
- **Server-derived HMAC account reference as `obfuscatedAccountId` (BL-08).** Google: limited
  to 64 characters, no PII in cleartext ("results in purchases being blocked"), use "a one-way
  hash" (BillingFlowParams.Builder reference). HKDF of one billing secret, then HMAC-SHA-256 of
  the account id, base64url, 43 characters, stored per account. Why stored: notifications carry
  only a token, so the server must find the account from the reference that Google returns in
  `obfuscatedExternalAccountId`; this also grants a purchase to the account it was made for
  when another account on the same phone sends it. Alternative: the app computes a plain
  SHA-256 of the account id (rejected: anyone with an account id could link it; and an app-side
  value cannot be changed without a release).
- **Verify, grant once, then consume; keyed on the token (BL-31..BL-35).** Google: verify on a
  backend before granting; grant only when `PURCHASED`; acknowledge within three days or the
  purchase is refunded; for consumables with a backend use `purchases.products.consume`, which
  "also acknowledges"; "purchaseToken is globally unique ... primary key"; "Don't use orderId to
  check for duplicate purchases ... not all purchases generate an orderId" (integrate,
  lifecycle and security pages). So the unique key is the token hash, the order id becomes
  nullable and not unique, and consume runs only after the grant commits. The server uses
  `purchases.productsv2.getproductpurchasev2`, the method the one-time lifecycle page names.
- **The server keeps the token encrypted only while it must call Google (BL-38).** Why: the
  retry job and pending checks need the token; HA-58 wanted only a hash. The ciphertext is
  deleted at consume or any final state.
- **Rejected purchases are left for Google's automatic refund (BL-34, BL-Q3).** Google advises
  an explicit refund rather than relying on the 3-day window. Not chosen now: rejections need a
  deleted account or an unknown product, and refunds need a broader Play Console permission
  for the server's key. The operator can refund sooner by hand.
- **Notifications by Pub/Sub push with OIDC, plus a daily voided poll (BL-40..BL-44).** Google:
  push "is generally easier to implement"; grant `google-play-developer-notifications@system.gserviceaccount.com`
  Pub/Sub Publisher; choose "Subscriptions, voided purchases, and all one-time products";
  notifications "tell you only that the purchase state changed", so the server calls the API;
  check `messageId` for duplicates (getting-ready, RTDN reference). Pub/Sub: the push carries a
  Google-signed JWT; check `email`, `aud` and `email_verified`; the Go sample accepts only
  `accounts.google.com` and `https://accounts.google.com` as issuer; 102, 200, 201, 202 and 204
  acknowledge (Pub/Sub push and authentication pages). Voided Purchases API: only the past 30
  days, 6,000 queries a day, `type=0` for one-time products; voidedSource 0 user, 1 developer,
  2 Google; voidedReason 0 to 8 including 7 chargeback and 8 unacknowledged purchase.
- **Clawback: unused credits first, spent credits become debt, expired credits never do
  (BL-45).** HA-56 said spent credits become debt; the formula excludes credits that expired
  unused because the user got nothing from them. Debt already blocks new AI requests (HA-33);
  the Credits page now says how much is owed (BL-22).
- **Expiring credits allowed (HA-Q3, BL-70).** The Payments policy requires Play billing for
  virtual items and that developers "clearly and accurately inform users about the terms and
  pricing" and that "In-app pricing must match the pricing displayed in the user-facing Play
  billing interface"; neither it nor the product-types page addresses expiry. So validity is
  shown before purchase, on the receipt, in the Play product description and in the Terms,
  and the app shows only Google Play's formatted price.
- **Retention 8 years after the financial year (HA-Q4, BL-53).** A product-owner default chosen
  to be longer than any period the CA is expected to name; not a statement of the legal
  period, which the CA confirms with HA-Q1.
- **Prices (HA-Q1).** Keep the HA-51 prices as defaults. Service fees page: India falls under
  "All other markets", 15% on the first USD 1M a year for enrolled developers; the operator
  enrolled. Prices live in Play Console only. The CA's GST view is still needed before M10c.
- **Play Integrity on purchases (PI-40, BL-60, BL-61).** Bound to the purchase token, not a
  UUID: it ties Google's answer to the purchase being claimed, and the server has the token in
  the body. Wait 2,000 ms, the same as vouchers, because purchases are rare and the user is
  already waiting. Log-only.
- **Terms change is material (BL-71).** TM-04 lists a paid feature as a Terms change; this one
  adds Google Play as the payment processor, expiry without refund, and a negative balance
  after a refund that blocks hosted AI. Moving the version means every buyer accepted this text
  before paying (BL-14). Alternative: not material, because clauses 2, 9 and 15 already mention
  purchases (rejected: the owed balance and expiry without refund are new obligations, and the
  operator carries personal liability).
- **Billing protections (BL-74, BL-Q1).** The Protected with Play help page lists four groups
  but no items under Play Billing protection, so the four items were not read; the operator
  reads them in Play Console and anything the build lacks becomes a spec change.
- Could not read or confirm: Google Maven (9.2.1 availability), the exact Play Console
  permission names for the billing service account beyond "View financial data", whether
  `consume` is idempotent (BL-35 treats "already consumed" as success), the size of a purchase
  token (BL-Q2).
- Sources (read 2026-12-21): https://developer.android.com/google/play/billing/release-notes,
  https://developer.android.com/google/play/billing/deprecation-faq,
  https://developer.android.com/google/play/billing/integrate,
  https://developer.android.com/reference/com/android/billingclient/api/BillingFlowParams.Builder,
  https://developer.android.com/reference/com/android/billingclient/api/ProductDetails.OneTimePurchaseOfferDetails,
  https://developer.android.com/google/play/billing/errors,
  https://developer.android.com/google/play/billing/lifecycle/one-time,
  https://developer.android.com/google/play/billing/getting-ready,
  https://developer.android.com/google/play/billing/rtdn-reference,
  https://developer.android.com/google/play/billing/security,
  https://developer.android.com/google/play/billing/test,
  https://developers.google.com/android-publisher/api-ref/rest/v3/purchases.productsv2,
  https://developers.google.com/android-publisher/api-ref/rest/v3/purchases.productsv2/getproductpurchasev2,
  https://developers.google.com/android-publisher/api-ref/rest/v3/purchases.products/consume,
  https://developers.google.com/android-publisher/api-ref/rest/v3/orders,
  https://developers.google.com/android-publisher/voided-purchases,
  https://developers.google.com/android-publisher/api-ref/rest/v3/purchases.voidedpurchases,
  https://docs.cloud.google.com/pubsub/docs/authenticate-push-subscriptions,
  https://docs.cloud.google.com/pubsub/docs/push,
  https://support.google.com/googleplay/android-developer/answer/9858738,
  https://support.google.com/googleplay/android-developer/answer/16431770,
  https://support.google.com/googleplay/android-developer/answer/112622,
  https://support.google.com/googleplay/android-developer/answer/13857328.
- Terms impact: material; clauses 9, 10, 15 and 19 (BL-71). Privacy and Data safety: BL-72,
  BL-73. Architecture impact (ARCH-01): new flows to Google Play billing, the Play Developer
  API and from Pub/Sub, new secrets, tables and background jobs; platform diagram, SVG, README
  and spec 01 (BL-80).

## 2026-12-21 Play Integrity build clarifications (spec 42)

Gaps and contradictions found by the developers and a spec-only tester while building spec 42,
resolved by the product owner. Each is a **Default** the operator can overrule.

- **Project number (PI-05, PI-07).** One rule for both sides: a JSON string of 1 to 18
  digits, no sign, first digit not zero. Why: the app holds it as a signed 64-bit integer
  (19 digits at most, and not every 19-digit string fits), real numbers are 12 digits, and
  one rule removes the 19-versus-20 mismatch. A JSON number is `Off`, so a server or proxy
  that turns the string into a float cannot silently change the digits. Changes the built
  code: the server accepted 1 to 20 digits and the app 1 to 19.
- **Transient prepare retries (PI-11 rule 3).** Retries after the 1st, 2nd and 3rd
  consecutive transient failure wait 5, 10 and 20 s; after the 4th the app waits until a
  restart or configuration change. These waits replace the 60 s gap. Matches the build and
  Google's 5/10/20 s retry schedule (error-codes page); the old "stop after three" wording
  contradicted the three listed waits.
- **Configuration change and when prepares run (PI-10).** A new project number, or `Off`
  then `On`, clears failure state and the last-attempt time and keeps the IST day count (the
  daily cap still protects Google's quota); a waits-only change keeps the provider. Only
  transient retries use timers; the 6-hour refresh and the re-prepare after a dropped
  provider happen at the next action. Why: no background work when the user is idle, and the
  next action is when a token is needed. Matches the build.
- **UUID form (PI-12).** Only the hyphenated 36-character form, any case. Braces, no
  hyphens, `urn:uuid:` or spaces are not UUIDs (app `null`, server `no_request_id`). Applies
  to `ai_request` and `voucher_redeem`; purchases bind to the purchase token (BL-61).
  Matches the build.
- **Error code for an unusable id or a refused token header (PI-13): `UNKNOWN`.** Neither
  happens with the app's own UUIDs and a valid Play token, so a new code would be noise. A
  prepare that fails during the action's wait reports its own Play code. Matches the build.
- **Privacy page exemption (PI-15).** The in-app privacy page carries the PI-51 section; it
  is the one screen that mentions integrity. PI-15 contradicted PI-51.
- **Malformed reasons and `Ms` (PI-21).** Reason codes `both_headers`, `repeated_header`,
  `empty_value`, `token_too_large`, `token_characters`, `error_code`; `Ms` valid only as plain
  digits 0 to 60,000, once. Matches the build.
- **Verdict field types (PI-23a).** Google's REST JSON encodes int64 fields as strings
  (protobuf JSON mapping), so string or number is accepted; a wrong type counts as missing.
  Device labels: at most 8 stored, each `[A-Z0-9_]{1,64}`. Matches the build.
- **Decode failures and in-memory state (PI-22).** A 2xx without `tokenPayloadExternal` is
  `decode_failed` with that status; timeout, network or access-token failure is status 0.
  Up to 1 decode over budget is accepted from the two concurrent decodes, which is cheaper
  than a lock for a log-only signal. Pause, last success and last error live in memory and
  reset on restart. Matches the build.
- **Admin settings (PI-05).** Editor ranges: waits 100 to 3,000 ms (the same as the app's
  clamp), per-account decodes 0 to 10,000, service decodes 0 to 1,000,000. Own versioned
  table `credits.integrity_settings_versions`, audited like HA-35. The request path reads a
  cached mode refreshed at least every minute and at once on save; before the first load it
  assumes `log` and the worker drops items when the loaded mode is `off`. Why: no database
  call on the request path (PI-20), and no capture is stored against an `off` setting.
  Replaces "within 5 minutes" with "within a minute". Matches the build.
- **Admin time zone (PI-30..PI-32): IST, labelled.** Budgets and day counts are IST days, so
  showing record times in IST keeps a record in the same day as its count; the label avoids
  confusion with the UTC used elsewhere in admin. Alternative: UTC everywhere (rejected: a
  record at 19:00 UTC would show on a different day from the budget day it counted in).
- **Purchase wait (PI-07, PI-40).** `purchaseWaitMs` is parsed by PI-07 (BL-60) and is a
  spec 43 setting (BL-05), not one of the five integrity settings.
- Terms impact: none (no change to what is collected, kept or shown to users; PI-50 stands).
  Architecture impact (ARCH-01): none beyond PI-53 (the settings table is inside the existing
  `credits` schema and the in-memory cache is inside the API).

## 2026-12-21 Play Billing build clarifications (spec 43)

Gaps and contradictions found by the three developers (server, app, UI preview) and a
spec-only tester while building spec 43, resolved by the product owner. Each is a **Default**
the operator can overrule. "Matches the build" means the code already does it.

- **Partial refunds are not applied (BL-42, BL-44, BL-45).** Packs are sold one at a time
  (multi-quantity off, checklist B3), so a quantity-based partial refund should not happen; a
  notification reporting one is recorded as `partial_refund`, takes nothing and is listed in
  admin's warning, and the voided poll does not ask for them. Why: applying a part-refund
  needs quantities the product setup never creates, and the operator can act by hand on a
  case that should not exist. Alternative: apply `PlayClawback` with the voided quantity
  (kept as a tested function for later). Matches the build.
- **A second consume counts as success (BL-35).** A `2xx`, or a `4xx` whose message contains
  "already consumed". Google does not document the answer, so BL-Q4 checks it on the internal
  track. Matches the build.
- **Missing quantity is 1; an empty account reference is absent (BL-32).** Google omits
  defaults in JSON; an empty reference cannot belong to an account, and treating it as absent
  lets a promo code grant to the sender. The quantity matches the build; the developer
  confirms the empty-reference rule.
- **Abandoned rows drop the token ciphertext (BL-38). Changes the build.** BL-38 keeps the
  encrypted token only while the server needs it to call Google; an abandoned row is never
  called again unless the app or a notification sends the token, and both carry it.
  Alternative: keep it (the build), rejected because it would sit for 8 years for nothing.
- **No billing secret: notifications answer 503 (BL-42).** The token cannot be stored
  encrypted without the secret, so Pub/Sub keeps the message and delivers it later. Matches
  the build.
- **Retry schedule (BL-43).** Delays are between attempts; `attempts` counts the first inline
  call; windows run from the grant (consume), first seen (verify, pending) and the consume
  (price); a due time exactly at the window's end is used and a later one stops. Why: it
  reads the original list as written and gives the same number of calls to Google either way.
  Matches the build.
- **Retention purge (BL-53).** By first-seen time in IST, rows before 1 April of (current
  financial year's start year minus 8); it deletes the purchase rows and their lots' ledger
  entries and keeps the lot rows and debt entries so balances still add up. Matches the build.
- **Admin totals (BL-56, BL-57).** Last payment is the newest grant time of non-test
  purchases; total paid is the gross of non-test order totals, voided ones included because
  each shows its void. Matches the build.
- **Editor limits (BL-05).** 200 tester emails, 50 pack rows, purchase wait 100 to 3,000 ms.
  Matches the build.
- **The retry job's consume takes no lock (BL-35).** Consume is repeatable and the job picks
  only unconsumed granted rows, so a race costs one extra call and no credits. Matches the
  build.
- **No stored submitter (BL-33).** Notifications and the retry job decide without one, so a
  reference-less purchase they verify becomes `unclaimed` until the app sends it. Only promo
  codes lack the reference and none are issued. Alternative: store the submitting account
  (rejected for now: a column and a rule for a case that does not exist yet). Matches the
  build.
- **Push email must be a user-managed service account (BL-46).** The deploy fails on a set but
  malformed value (as for the secret), never on a missing one. Matches the build.
- **Audience may be a list (BL-40).** It must contain the configured audience exactly, as
  OpenID Connect allows several audiences. The developer confirms the code does "contains".
- **Inactive packs still grant their listed values (BL-06).** The active flag only decides
  what is offered. The developer confirms the lookup.
- **Terms and Privacy integrity text covers purchases (BL-71, BL-72).** BL-61 checks
  purchases, so clause 9's integrity paragraph and the privacy section say so. Not material
  by itself; it ships in the 22 December 2026 version, whose "What changed" line already names
  section 9. Changes the built text. The version is 22 December, not the commit date, because
  2026-12-21 already shipped in v0.26.0 and a new version must differ from every released one.
- **"What changed" line (BL-71).** Under the version line in the Terms page header; the in-app
  reader shows it once GA-05d is built. Matches the build.
- **App copy adopted as built (BL-17, BL-18, BL-20, BL-22).** `RetryShortly` uses `Failed`'s
  text (the user's next step is the same: try again); `RetryLater` on a pending purchase shows
  the pending text; singulars "1 credit added." and "1 credit owed."; "Loading credits…" (the
  app's existing line); any failed price query other than `PlayUnavailable` shows "Couldn't
  load prices from Google Play." with **Try again**; statuses outside the BL-17 table and a
  malformed `granted` are `RetryLater`, a `rejected` without reason is `Rejected("unknown")`;
  credits must be plain JSON integers; a repeated Play product keeps the first; a null
  response name is `Failed`.
- **Terms acceptance before buying (BL-14).** `POST /api/credits/terms` existed on the server
  without a spec; now specified (200 for the current version, also repeated; 409
  `terms_required` otherwise; 400 for a missing field). One failure sentence for the app and
  the preview: "Couldn't record your acceptance of the Terms. Check your connection and try
  again." (the app's; it names what failed). On 409: "The Terms changed. Review and accept the
  current version before buying." and the box clears. Changes the preview's sentence.
- **14-day outbox drop (BL-19).** A dropped entry that Google Play still lists comes back at
  the next sync with a new first-seen time: a purchase Google still holds is never given up,
  and the 14 days only bounds entries Google no longer lists. Matches the build.
- **Check now (BL-17)** sends at once, ignoring the sync waits; one tap is one send. Matches
  the build. **Start sync (BL-19)** runs once per process after the first summary of a
  signed-in account. Matches the build.
- **Finishing an earlier purchase does not relaunch Google Play (BL-18, BL-20). Changes the
  build.** After `ITEM_ALREADY_OWNED` the earlier purchase is finished and its outcome (for a
  grant, its receipt) shows in the row; the user taps again to buy another. Why: the user
  tapped because they wanted those credits; reopening the payment sheet at once hides that the
  earlier credits just arrived and invites a second purchase they may not want. Alternative:
  relaunch once (the original wording and the build).
- **Outcomes for purchases the page did not start (BL-18)** show in that product's row.
  Matches the build.
- **Setup step (BL-11, ON-08).** **Buy credits** is a secondary button between **Redeem
  voucher** and **Skip**; after a purchase the line reads "Credits added." Changes the app
  (it showed "Voucher redeemed. Credits added."); the preview already does this.
- **402 sheet (BL-11, HA-71).** When packs are offered: "Your message and photos are saved. Buy
  credits or redeem a voucher, then retry the message." **Redeem voucher** keeps its style and
  **Buy credits** is secondary. Changes the text in the app and the preview.
- **Credits page order (BL-11)**: balance, Buy credits, Payment pending, vouchers waiting,
  Redeem voucher; purchase lots are labelled "Credit pack". Matches the preview; the app
  confirms.
- **Large text (BL-23).** The price moves under the title from font scale 1.5. Matches the
  build.
- Terms impact: the clause 9 and privacy integrity sentences above, inside the already
  material 22 December 2026 version; no new version. Architecture impact (ARCH-01): none
  beyond BL-80, whose text in 01 is now written.

## 2026-12-22: Daily targets shows the goal first, the working behind an info button (CG-13..CG-15)

- Daily targets, Automatic, was a long run of text (number, four breakdown lines with sub-lines,
  the "From" line and a paragraph of disclaimer) above the targets. Now a summary card shows the
  goal and one line; **How it is worked out** opens the breakdown, "From:" line and the full
  CG-15 wording. Collapsed on every visit (not remembered). The Dashboard sheet is unchanged.
- The full CG-15 disclaimer is hidden while the working is closed, with the short note "An
  estimate, not medical advice." always visible beside it. Why: the operator approved the
  lighter screen; the full wording stays one tap away and on the Dashboard sheet.
  Alternative: keep the full paragraph visible (the previous behaviour).
- Terms impact: none; the disclaimer text is unchanged and still reachable in the same screen.
  Architecture impact (ARCH-01): none.

## 2026-12-22: the totals strip fills the width and scrolls only on overflow (TS-05, NV-09)

- The app switched to a left-packed scrolling row at any font scale above 1.0, so on a phone with
  slightly enlarged text the calories, protein, carbs and fat bunched at the left. The spec and
  preview only described "large text", and the preview's Large setting hid it. Now the row fills the
  width and scrolls only when the figures do not fit. Changes the app and the preview; matches the
  intent of the spec. Terms impact: none. Architecture impact (ARCH-01): none.

## 2026-12-22: Last 7 days summary row decides by width, not text length (DH-25)

- The app's Calories card wrapped the selected day under the average on a normal phone because its
  target line ("... (automatic) · 2,050 kcal remaining") was one unbreakable line wider than the
  space beside the average; Protein, with a shorter line, did not. Now one width rule (300dp of card
  content, times font scale) applies to every weekly card, and the target line wraps in place. The
  preview also shows "(automatic)" on that line so it can reproduce the case. Terms impact: none.
  Architecture impact (ARCH-01): none.

## 2026-12-22: Dependabot skips .NET major versions

- Dependabot opened .NET 11 updates for the backend's `dotnet/sdk` and `dotnet/aspnet` images. Alone
  they break the build: `global.json` pins SDK 10 and the projects target `net10.0`, so a .NET major
  has to move the SDK, target frameworks, packages, CI and the production runtime together. Piyush
  chose to close those pull requests and have Dependabot skip .NET majors until such an upgrade is
  planned. Minor and patch updates still arrive. Terms impact: none. Architecture impact (ARCH-01):
  none; no service, store, data flow or deployment path changes.

## 2026-12-22: chat search reuses the discovery search (FS-Q1, FS-Q2)

- SC-28 planned a narrow route for chat, but its path already served discovery search. Piyush
  chose to reuse that route: add kcal, protein, carbohydrate and fat to each result and limit
  each account to 60 searches a day and 10 a minute. Chat takes one page and keeps 10. Accepted
  cost: the route keeps paging, so an account can reach 1,200 rows a day rather than the 600
  SC-29 aimed at; SC-14 already allows 600 barcode lookups a day. Terms impact: none; the
  Privacy Policy sentence of LT-13 ships with chat search. Architecture impact (ARCH-01): a new
  phone-to-API flow from chat and a per-account counter, drawn with the implementation.

## 2026-12-22: two more food sources on the review table (FS-Q3)

- LT-10 listed four bases and so had none for a food read from a label photo or given in the
  user's own numbers. Piyush approved adding `label` ("Read from label") and `user` ("Your
  numbers"). Terms impact: none; the badges describe where values came from. Architecture
  impact (ARCH-01): none.

## 2026-12-23 Health Connect allowed from Settings > Permissions turns features on (ON-06, ON-14)

- Observed: ON-06 turned Health Connect switches on, sharing with Claude included, for the
  setup only; ON-14 did not say what a grant from Settings > Permissions does, and the first
  build granted the permission and turned nothing on.
- Decision: the operator chose that it turns features on, as ON-06 does, "so that chat can
  plan your meal based on your health activity" (the developer's and coordinator's reading of
  that reply). Only newly granted permissions turn their switches on, so a switch turned off
  earlier stays off. Alternative rejected: granting only, which leaves a row saying Claude can
  use the data while sharing stays off.
- Terms impact: Terms section 7, the Privacy Policy and the in-app privacy page say sharing
  turns on from Settings > Permissions as well as during setup; inside the unreleased
  22 December 2026 version. Architecture impact (ARCH-01): none.

## 2026-12-23 Composer stays editable while a reply runs (LK-98)

- Observed: the whole composer, text field included, was disabled while a reply ran, so the
  keyboard closed on every send and a typed thought was lost until the reply ended. SR-01
  only turns Send into Stop; LK-27 asks that typed drafts are kept.
- Decision (product owner default): only Send, attachments and dictation wait for the reply;
  the text field stays editable. Alternative rejected: keeping it locked, which reads as a
  frozen screen (LK-19) on slow replies.
- Terms impact: none. Architecture impact (ARCH-01): none.

## 2026-12-23 Onboarding Credits says Continue when there are credits (LK-93)

- Observed: with credits already on the account, ON-08's only way forward was **Skip**, and
  the stepper then marked the step skipped although nothing was missing.
- Decision (product owner default): **Continue** marks it done; **Redeem voucher** stays as a
  secondary action. Terms impact: none. Architecture impact: none.

## 2026-12-23 LK-83..98 build clarifications (developer, product owner agreed)

- LK-85: the saved-food page already shows the food's name in its body, so that name is the
  heading and the empty header title is not drawn, instead of repeating the name beside Back.
- LK-91: the meal plan already has a notice line under the meal with a polite live region,
  so "Removed <item>" and Undo go there rather than a separate snackbar.
- LK-94: UL item 6 already words an empty Usage period; the UC-18 teaching sentence is added
  under it. The saved-food picker keeps "Save one in My Foods first.", because it has no +.
- LK-92: Food log rows show clock times too, so they follow the same phone setting.
- Terms impact: none. Architecture impact (ARCH-01): none.

## 2026-12-23 LK-Q1..LK-Q4 answered: build the four follow-ups (LK-99..LK-102)

- The operator answered "Build them" to the proposed defaults: pickers for date and time,
  a + menu in My Foods, Undo for proposal Discard, and an always-visible chat More button
  with Delete chat.
- Product owner defaults added: Discard waits 5 seconds and commits early when the chat is
  left; a chat with saved food or drinks is kept (deleting it would leave Food log rows
  without their chat and could disturb Health Connect retries), and unsaved proposals go with
  the chat. Alternative rejected for now: deleting the messages and keeping saved entries.
- Terms impact: none (section 11 covers user-removed data). Architecture impact: none.

## 2026-12-29 Ruled and solid look (LK-111..115)

- The owner asked to apply what suits Ahaarly from the Decrypto web game, and left the choice
  to the agent.
- Taken: ruled cards, a solid selected segment, a bar on the current tab, larger day figures
  and a wider main button. Kept: colours, icons, typeface, type scale, radii, shadow rules.
- Rejected: full-colour screens, coins, torn ticket edges and a second typeface.
- FL-15 is replaced: meals become ruled cards, with lines between entries.
- Terms impact: none. Architecture impact (ARCH-01): none.

## 2026-12-29 Open questions settled in one pass

- The operator accepted the proposed default of every open question that did not wait on an
  outside fact, a measurement or a test.
- Approved to build: NB back navigation (16 NB-02..NB-12, NB-03 fade only), a theme setting
  (TH-Q1), the app lock (40 SEC-13, before the open beta), ending the APK mirror on
  ahaarly.com (UP-Q3), the planner using the spec 45 allergen words (AW-Q3, after spec 45),
  sharing typed or estimated barcoded foods as drafts (PK-Q6, server first), a notification
  chime (SND-Q1) and a 30-day Dashboard view (DH-Q5, after the Play launch).
- TH-Q1, SND-Q1, DH-Q5, AW-Q3, UP-Q3 and PK-Q6 need requirements, with their Terms impact,
  before any code. NB and SEC-13 already have requirements.
- Everything else moved to "Defaults adopted" in open-questions.md as current behaviour or
  "not yet". What stays open waits on the accountant, the operator, a measurement or a test.
- Terms impact of this entry: none; it changes no shipped behaviour. Architecture impact
  (ARCH-01): none until the items are built.

## 2026-12-29 Six answers improved on a second look

- The operator asked for a second pass over the answers recorded the same day, then approved
  these changes: the planner floor follows sex (MP-31); wheat breads ask the user to check
  (45 AW-10a); one retry before a session is cleared (19 GA-06); a 7-day safety copy to undo
  a restore (09 BK-31); no question when removing a single food, with Undo for 10 seconds
  (26 FL-19); the chime belongs to water reminders, the only notification (SND-Q1).
- FL-19 makes one exception to the review step (03 HC-12) and overrules CHAT-Q6 for that one
  action. AW-10a narrows the operator's rule of 2026-12-22 never to guess a dish's contents.
- None is built. Terms impact: AW-10a changes the allergen paragraph in its release; BK-31
  needs the privacy wording checked; the rest none. Architecture impact (ARCH-01): BK-31 adds
  a local store, drawn when it is built.

## 2026-12-29 Four fixes from the first user-testing run

- A blind tester and the operator used the debug build on an emulator. Approved to specify:
  CF-19 (stale assumption note), DH-53 (Add drink ignored the glass size), FL-23 (empty Food
  log shown too early) and ON-04 (the Terms step moved on ticking).
- Default chosen for DH-53: the saved "250 mL preference" is the ST-20 glass size.
- Terms impact: none. Architecture impact (ARCH-01): none.

## 2026-12-29 Design consistency spec (48) from the first user-testing run

- The operator asked for a critical design review written into the spec, with app-wide rules
  rather than one-off fixes, and no code yet.
- Decided by the operator: one bin icon for delete (DX-04), the compact proposal card
  (DX-20), a theme choice (DX-40) and the reminder chime (DX-41).
- Everything else in spec 48 is the agent's proposed default, kept Draft until the operator
  reviews it. Older requirements it would change stay as written until then.
- Terms impact: none now. Architecture impact (ARCH-01): none.

## 2026-12-30: Add drink drops the two lines above Save (DH-10)

- Operator: the summary line ("Water · 250 mL · date at time") and "Saves to Ahaarly and syncs
  to Health Connect." repeat what the sheet already shows and crowd it. Both are removed, in
  the app and preview. An earlier day's sheet shows a **Food day** field, since the summary
  line was the only place that named the day.
- Terms impact: none. Architecture impact (ARCH-01): none.

## 2026-12-30: Say it once (UC-34)

- Operator: no screen may show the same thing twice; keep one copy, reworded if that helps.
- Kept the estimate notice on the proposal card, the first place estimates appear, and removed
  it from the review sheet and the empty chat. Why: the chat's review sheet opens from a
  card. Food log reviews keep their line. The Terms section on estimates is unchanged.
- Redeem: no way to redeem is removed. The Credits page could not redeem a waiting voucher
  from **Redeem voucher** (it opened an empty code field), so that button gives way to the
  voucher's **Redeem** and **Have a code?**.
- Terms impact: none; section 8 and the privacy text do not promise where the notice appears.
  Architecture impact (ARCH-01): none.

## 2026-12-30: no "automatic" markers outside Daily targets (UC-35)

- Operator: the choice is made once in Daily targets; repeating it on the Profile row and the
  Dashboard is noise, and the Dashboard already holds a lot. Only the display changes; history
  keeps the per-day marker.
- Terms impact: none. Architecture impact (ARCH-01): none.

## 2026-12-30: Settings and Profile: a title and one small line (UC-36)

- Operator: option subtexts were too wordy; the privacy policy covers the detail, and the app
  should not carry a disclaimer on every setting.
- Kept: one line on each sharing switch saying what is sent, because that is what the person
  agrees to while it is on (default on); the allergy warning line, for safety; consent dialogs,
  destructive confirmations and purchase wording, which are unchanged.
- Terms impact: none; privacy policy and Terms text are unchanged. Architecture impact
  (ARCH-01): none.
- Amended the same day: the operator wants every row to keep a small subtitle for a consistent
  look, rather than none. Lines are shortened, not removed.

## 2026-12-30: chat review card (CF-15, CF-17, LK-101)

- Operator: a one-item card showed the meal as a second item and repeated the amount; a discard
  left nothing behind. Agreed: one item carries its meal on its own line; the repeat note stays,
  shortened, because it guards against logging twice; a discarded estimate leaves a lasting line.
- The line reuses the message's `proposal_resolution = user_discarded`, already stored and
  backed up. No schema change. Terms impact: none. Architecture impact (ARCH-01): none.

## 2026-12-30: reminder chime chosen, publishing the file is open (DX-41)

- Operator picked a 0.42 second take made with ElevenLabs Sound Effects v3 on the paid
  Creator plan, trimmed, sped up and made louder.
- ElevenCreative Terms, Exhibit 4 section 2 (last updated 2026-12-18): output may be used in
  applications, combined with other material, commercially where the plan permits; it may not
  be made available as isolated audio files. Our reading, not legal advice: the chime inside
  the app is within this; a raw file in a public repository may not be. No attribution is
  required by the pages read.
- Open: written permission from ElevenLabs, or the operator accepting the risk. The FSL
  licence of this repository must not be read as covering the chime.
- Terms impact: none, no new data flow or service at run time. Architecture impact (ARCH-01):
  none.

## 2026-12-30: the chime is a CC0 recording instead (DX-41, SND-Q1)

- Replaces the ElevenLabs take chosen earlier the same day: its terms forbid making output
  available as an isolated file, which a public repository would do. SND-Q1 said the chime
  would be made with ElevenLabs; the operator changed that.
- Operator chose "Liquid Fill Glass" by Ezcah (Freesound 206016), CC0 1.0 on its page,
  checked 2026-12-30. Processed from the public MP3 preview: trimmed, sped up 15%, louder.
- Terms impact: none. Architecture impact (ARCH-01): none.

## 2026-12-30: the sharing switch names barcodes (UC-36, PK-19)

- Release review: "Label details only" left out barcodes and products found by web search,
  both of which are sent. Operator approved "Barcodes and product details. No photos or food
  log." What is sent is unchanged and already described on the privacy pages.
- Terms impact: none. Architecture impact (ARCH-01): none.

## 2026-12-30: Redeem voucher no longer redeems on opening (HA-48, UC-34)

- Release review: from Buy credits and setup, a waiting voucher was redeemed as soon as the
  page opened (with the Terms accepted), starting its validity and leaving no chance to enter
  another code. Operator chose to fix it: only the Credits row's Redeem is one tap.
- Terms impact: none; redemption, validity and the Terms gate are unchanged. Architecture
  impact (ARCH-01): none.

## 2026-12-30: closed test starts before the recorded Drive acceptance (DS-24a, PL-11)

- Operator: Drive backup was tested several times, including uninstall, reinstall and restore,
  and everything worked; start the closed test now. The individual checks (offline, older
  restore point, interrupted upload, upgrade, account switch) have no recorded result, so
  `drive-sync-acceptance.json` is unchanged and `enforced` stays `false`.
- Risk accepted: a fault in one of those paths would reach testers' food logs.
- Operator also reports the reviewer voucher created and entered in Play Console.
- Terms impact: none. Architecture impact (ARCH-01): none.

## 2026-12-31: a saved food is saved from its card (CF-20..CF-25, HC-12, MP-70, MP-73, AW-12)

- Operator: six taps to log one saved food is too many. Decided: choosing the food puts its card
  in the chat at once, and **Save** on that card writes it, without the review sheet.
- Why it is safe: the user picked the food and already checked its values when saving it, and
  the card shows everything the sheet warned about (allergens, hydration, range limits).
- Rejected: only removing the amount dialog (five taps); saving on choosing the food (three taps,
  but a wrong tap or amount goes straight to Health Connect).
- Product owner defaults the operator can overrule: Select food cards only; start at the last
  logged amount; the row editor's five chips; the chat message is the food's name only.
- Terms impact: no wording change. Architecture impact (ARCH-01): none.

## 2026-12-31: a Select food card suggests the meal from the time (CF-26, CF-Q1)

- Operator: suggest the meal. Before this, every food logged with Select food was "Other".
- Product owner defaults: the four time bands the chat starters already use, so the app has one
  idea of meal times; an earlier day stays Other, since the clock says nothing about that meal.
- Rejected: learning it from when I usually eat the food (tea is had at any time, and a new food
  has no history).
- Terms impact: none. Architecture impact (ARCH-01): none.

## 2026-12-31: days are midnight to midnight; only the new chat waits until 04:00 (DC-03..DC-03b, DH-05a)

- Operator reported fewer steps in Ahaarly than in Google Fit, Google Health and Samsung Health,
  and had meant 04:00 for the new chat only. Decided: midnight to midnight for everything else.
  This replaces "Day cut-off at 04:00" (2026-12-06, Q-05).
- Accepted effect: food logged at 01:00 counts on the new date, though its message is in the
  chat of the day before.
- Fault found: steps were read from 04:00 to now. Health Connect's source
  (`ValueColumnAggregationData`, AOSP main, read 2026-12-31) counts a record that is partly
  outside the range by its share of time. A record for the whole day therefore came out low
  until the day ended, and never complete. Midnight alone does not fix it; the read must also
  run to the end of the day. Checked the same day
  on the operator's phone: Ahaarly's count equalled Health Connect's own day total times the
  share of the day from 04:00 to the time of reading, to the nearest step, which fits one
  whole-day record from the source ranked first (Samsung Health). The individual records were not
  viewed. A second, separate cause is outside the app: that source's low whole-day record
  replaces the higher counts of sources ranked below it.
- Product owner defaults the operator can overrule: older 00:00 to 03:59 entries move to their own
  date; the current chat's header and totals follow the new date from 00:00.
- Rejected: midnight for steps only (two kinds of day on one Dashboard); choosing or adding up
  step sources ourselves (double counting, and it would disagree with Health Connect).
- Terms impact: none. Architecture impact (ARCH-01): none.

## 2026-12-31: photos move to the fast model if a photo test passes (MR-10..MR-12)

- Operator: photo messages on the deep model use too many credits, the logic is simple enough for
  the fast one, and one model keeps one cache. Agreed, after a test on real meal photos.
- Findings (Anthropic's model and vision pages, read 2026-12-31): deep costs 20 times as much per
  token, which matters more than the split cache; both models are in the same high-resolution
  image tier; no published comparison on food photos was found, and our live check has none.
- The risk is a believable wrong portion, which no validator catches.
- Rejected: switching without a test; keeping every photo on deep; removing deep entirely (it
  remains the one retry when the fast model's answers fail validation).
- Product owner defaults the operator can overrule: 30 photos, the pass limits and the USD 4 cap.
- Terms impact: none. Architecture impact (ARCH-01): none.

## 2026-12-31: weighed research photos for the photo test (MR-11)

- Operator: use photos found online instead of taking 30. Agreed for research sets in which the food
  was weighed; ordinary web photos have no true amount and would show only whether the models agree.
- Checked the same day: the ICVGIP 2025 Indian Thali paper describes 267 weighed plates of 41 dishes,
  but its project page did not load, so access and terms are open. Nutrition5k's README states
  CC BY 4.0; it is not focused on Indian food.
- Kept: a few operator photos, since research photos can be easier than real ones.
- Terms impact: none. Architecture impact (ARCH-01): none.

## 2026-12-31: photos go to the fast model without waiting for the test (MR-10, MR-12)

- Operator: move photos to Haiku now. This replaces the same day's rule that a photo test must pass
  first. Reasons: about 20 times less per token, and one model keeps one cache.
- Accepted risk: wrong but believable portions may reach testers, with only the user's review to
  catch them. No accuracy result exists for either model on our photos.
- Kept: deep as the one escalation retry, one constant per photo kind for a quick way back, and the
  test tool for later.
- Terms impact: none; section 6 already says estimates can be wrong and must be checked. Same
  provider, same photos. Architecture impact (ARCH-01): none.

## 2026-12-31: the Select food card says things once and 1x never moves (CF-22, CF-24)

- Operator, on the built card: do not show the volume twice, and an edit must not be confusing.
- 1x is always the opening amount. Resetting it on any edit made 2 bowls read as 1x after only the
  meal was changed. Rejected: resetting only when the amount changes (the chips would still change
  meaning).
- Terms impact: none. Architecture impact (ARCH-01): none.

## 2026-12-31: the server marks photo messages for the cost figures (HA-24a)

- "Meal photo" cost was worked out as chat on the deep model. With photos on the fast model it would
  have shown only escalations. The server already reads the request to check it, so it records whether
  a photo is present. Rejected: a new purpose sent by the app (older apps would stay wrong, and the
  server would have to ship first).
- Terms impact: none. Architecture impact (ARCH-01): none; no new store or flow.

## 2026-12-31: Select food card points settled after testing (CF-24b)

- The tester found two meanings of 1x (card and editor), "From My Foods" beside an "In My Foods"
  bookmark, and "Estimate discarded" for a food that is not an estimate. Settled by the operator's
  rules: say things once, do not confuse. Switching hydration Off lost the switch and showed a false
  note; that was already against DH-35a and DH-36.
- Terms impact: none. Architecture impact (ARCH-01): none.

## 2026-12-31: what the first photo run showed, and four fixes (CL-04a, CL-24a, PK-06a, MR-11)

- Early signal only, fast model alone, 25 photos twice, USD 0.063, prompt 2026-12-31.1. Packs: 18 of 20
  answers usable, calories within 11% of the label data. Meals: 19 of 30 gave a card; of those 14 were
  inside the range estimated beforehand by Claude Opus 5.6, median difference 7%, none over 50%, and 54
  of 66 main foods found. 11 meal answers gave no card. The meal values are estimates, not measured.
- Most likely cause of the missing cards: the photos had no text and nothing told Claude that a photo
  alone is a meal to log. Not confirmed, since the tool did not record how an answer ended.
- One reply ran to the 16,000 limit on an easy photo. Rejected: a higher limit (slower and dearer for
  the same failure).
- Next: run again after the fixes. If single plates get cards, the operator wants the escalation to
  the deep model replaced by a second try on the fast one, so nothing uses deep.
- Terms impact: none; estimates still need the user's review. Architecture impact (ARCH-01): none.

## 2026-12-31: everything on the fast model (MR-13)

- Second photo run after CL-04a, CL-24a and PK-06a: fast alone, prompt 2026-12-31.2, 15 meals once,
  USD 0.018. All 15 gave a card at once, none asked, none failed. 49 of 56 main foods found; 11 of 15
  inside the range estimated beforehand by Claude Opus 5.6; median difference 15%, one over 50% (a
  dosa whose sambar and chutney were left out). Of the packs, the 7 asked again were within 15%.
- Single dishes came out low (poha, dosa, omelette). Not tuned: one photo each, against estimates.
- Early signal only: nothing was weighed and the deep model was not asked about the meals. On 3 packs
  in the first run it did no better (2 of 6 answers failed).
- Operator: use the fast model for everything. The deep retry becomes a second fast try at high effort.
- Terms impact: none. Architecture impact (ARCH-01): none.

## 2026-12-31: the preflight has a memory limit (RL-21a)

- The developer machine has 12 GB. Its log shows 10 out-of-memory kills from 26 to 31 December, 7 of
  them Java processes of 3 to 5.4 GB, and twice the whole desktop session was killed (30 and 31
  December). On 31 December the preflight and an idle Gradle daemon of about 4 GB ran together.
- Cause: up to 4 GB for Gradle, by default as much again for the Kotlin daemon, tests and lint of both
  flavors in one process, and idle daemons kept for 3 hours.
- Rejected: skipping checks; a bigger swap file (slower, and the desktop still suffers).
- Terms impact: none. Architecture impact (ARCH-01): none.

## 2027-01-01: meal planning always gets the targets (MP-10b)

- The release review found that the week digest sent the automatic calorie and protein targets to
  Claude with sharing off, against the Privacy Policy (MP-Q9, there since before v0.32.0).
- Operator: change the policy, not the app's sharing: a meal plan without the targets is useless.
  Only the two target numbers are covered; other Health Connect data keeps its switches.
- So the planner's fix request, which held the numbers back with sharing off, now names them, and
  the digest carries today's targets before anything is logged.
- Terms impact: none in the Terms; Privacy Policy and in-app privacy text updated. Architecture
  impact (ARCH-01): none, no new flow.

## 2027-01-02: a new chat at midnight; the chat decides the day (spec 49, approved)

- Operator, after seeing yesterday's messages under "Today" at 00:05: start the new chat at
  midnight, let a past day's chat add to that day, and say so in the app.
- Replaces DC-03a (2026-12-31), which kept a late evening in one conversation until 04:00.
- It also removes a difference found on 2027-01-02: in a past chat, food added on the phone was
  filed on that day, while the same food typed to Claude was filed today.
- Rejected: asking "which day?" on each late message (a step on every entry).
- Filled while building (same day, all defaults): a note in a chat dated after today; menu rows for
  older days that hold only a draft; a draft correcting an unanswered message stays in its chat;
  Log again in a past chat uses the meal's usual time instead of the clock (FU-04), because a dinner
  copied just after midnight would otherwise read 00:05 on the day before; "just had" in quick entry
  means now; a drink editor left open over midnight keeps the time it was opened.
- Terms impact: none. Architecture impact (ARCH-01): none.

## 2027-01-02: A label message leaves out the weekly digest tool (LR-07a, SK-24, CL-05f)

- The spec 46 cost run (v0.34.0) had all 12 requests of S6, a label sent as text, refused:
  "The compiled grammar is too large". The food-chat tools were at the limit, and
  `request_label_photo` came on top. The live check never sent that set.
- A live probe of the same request: refused as sent; accepted without `request_label_photo`,
  without `get_week_digest`, or with no strict tool.
- Chosen: leave out `get_week_digest`, because a message about a label does not need the week's
  figures. Rejected: no strict `propose_food_entries` (its values reach Health Connect); no
  `request_label_photo` (Claude would guess unclear values).
- The tool was also offered in every later message of a chat that had used it. Now only the
  message with the text-only photo offers it.
- Not measured: how much room is left. The live check now sends this set and the message after it.
- Retrying does not help: the same request is always refused. Terms impact: none. Architecture
  impact (ARCH-01): none.
