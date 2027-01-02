# 45 Allergen warnings

Status: Built 2026-12-22 (AW-01..AW-23) in the app and the preview (JVM and preview tests passed; live prompt
check, device acceptance and Terms approval pending; lawyer review before open testing, checklist item 26). The operator approved
the design on 2026-12-22; every default marked **Default** below is his to overrule. This
answers MP-Q3.

The user outcome: "I told Ahaarly what I am allergic to. When a food I am about to log or keep
has it, Ahaarly tells me, and it never tells me a food is safe."

## Fixed by the operator (2026-12-22)

1. Warn on the barcode result, on the review table before saving, and on the saved food in
   My Foods.
2. Check the printed ingredients and the "Contains" and "May contain" statements with fixed
   word lists on the phone, never the AI's judgement.
3. The wording is like "Contains milk, one of your allergies (ingredients: whey powder)".
   "May contain" has its own softer wording.
4. A warning never blocks saving.
5. The app never says or implies a food is safe. A packaged food with no ingredient data says
   "Allergens not checked". Ingredients checked with no match still give a caution. A user with
   no allergies set sees nothing.
6. Typed meals and meal photos have no ingredient list: warn only when the food's name or a
   listed item plainly matches (paneer for milk). Never guess hidden ingredients of a dish.
   *(Changed by the operator 2026-12-29 for wheat breads only: AW-10a asks the user to check.)*
7. The Terms say the warning can miss things and the user must check the pack.

## Research

Read on 2026-12-22.

- **India, FSS (Labelling and Display) Regulations 2020, regulation 5(14)** (FSSAI compendium,
  version II of 29 December 2021,
  [PDF](https://www.fssai.gov.in/upload/uploadfiles/files/Compendium_Labelling_Display_04_01_2022.pdf)).
  Packs declare, after **Contains**: cereals containing gluten (wheat, rye, barley, oats,
  spelt), crustacean, milk, egg, fish, peanuts and tree nuts (**both declared as "Nut"**),
  soy, and sulphite at 10 mg/kg or more. Cross-contamination may be declared as **May
  Contain**. Oils and distilled alcoholic drinks made from these, a product that is itself
  the allergen, and raw farm produce need no statement. Wheat or barley glucose syrups,
  dextrose and wheat maltodextrins are excepted. Later amendments were not checked.
- What follows from this: "Nut" means peanuts or tree nuts; no statement is required for
  sesame, mustard, celery, lupin or molluscs, so only the ingredient list can show them; and
  a pack of milk or paneer may carry no list at all, so the name must be checked too.
- **Additive numbers.** Sulphites are INS 220 to 228
  ([FAO GSFA](https://www.fao.org/gsfaonline/reference/notes.html?id=40),
  [EFSA](https://www.efsa.europa.eu/en/plain-language-summary/follow-re-evaluation-sulfur-dioxide-e-220-sodium-sulfite-e-221-sodium)).
- **Comparable apps.** Allergen scanner apps on the app stores commonly tell the user that
  product data can be incomplete and to check the pack, and fall back to photographing the
  label when a barcode is unknown. These are store listings, not tested behaviour.

## What is checked

- AW-01 **Only with allergies set.** With no allergy selected in Food preferences (MP-01),
  nothing in this spec appears anywhere. "Foods I avoid", diet and add-ons give no warning.
  *(test)*
- AW-02 **Phone only, word lists only.** Matching is pure Kotlin in `core/`, from the word
  lists below. No AI call, no server call, and no result from Claude decides or hides a
  warning. *(test: an item whose proposal note says it is dairy free, with "whey" in its
  ingredients, still warns)*
- AW-03 **Three kinds of evidence**, for each selected allergy:
  1. **Contains**: a list word in the ingredient list or in a "Contains" statement.
  2. **May contain**: a list word only inside a precaution phrase (AW-08).
  3. **Name**: a list word in the food's name, or in the name of a listed item (each row of a
     review is one listed item). The brand, aliases, notes and chat text are not checked, so
     "Mother Dairy Tomato Ketchup" warns for nothing.
  When one allergy has several, only the strongest shows: Contains, then May contain, then
  Name. Name matching applies to every food, packaged or not. *(test)*
- AW-04 **What "packaged" means** (**Default**): the food has a barcode, came from the
  catalog, a label read or a web search, or has both a brand and a pack size. Everything else
  (typed, meal photo, estimate, home dish) is a **dish**. *(test)*
- AW-05 **Where ingredient text comes from.**
  - Catalog: the `ingredients` field of the approved row (SC-14), which the app must now keep
    (it reads it for a barcode scan, Re-check catalog and a chat catalog match, LT-09).
  - Label read by rules (LR-03): the **whole** ingredients block from its heading to the next
    heading, plus every "Contains", "Allergen information" and "May contain" statement in the
    transcript, not only the first line.
  - Label read by Claude (PK-06): the `ingredients` value, which the tool description now asks
    to hold the ingredient list and the Contains and May contain statements as printed, or in
    English for a pack in a foreign language (06 CL-27, AW-06). No
    new schema field. This changes the prompt (CL-18, CL-05f).
  - Every photo of a pack also runs the word lists over its own on-device OCR text
    ingredient and statement blocks; a match from either source counts.
  - A saved food: its stored ingredients (AW-13).
  - A web search result and Claude's own knowledge give no ingredient text.
  With several products in one message, photo text is used only for the product it can be
  assigned to (PK-06); otherwise it is not used. *(test: a two-line ingredient list with
  "milk solids" on the second line warns)*
- AW-06 **When a list counts as read.** A packaged food is **checked** only when it has an
  ingredient list (catalog, saved, label value, or an OCR block under an "Ingredients" or
  सामग्री heading) that is readable. **Default:** it is not readable, and the food is "not
  checked", when it has unbalanced brackets, ends with a comma or "and", or more than 20 per
  cent of its letters are outside the Latin and Devanagari scripts. A "Contains" statement
  alone does not make a food checked. Matches found in unreadable or partial text still warn.
  **Foreign lists** (operator decision 2027-01-02, AW-Q4): a list that was translated, or is
  printed in Vietnamese, never makes a food checked, because the word lists are English and
  Hindi and nobody has checked the translation. A translated list is known by a line that starts
  "Translated from" (CL-27), and it keeps the food not checked even beside another list.
  Vietnamese is known by three or more of its own letters (**Default**). Matches still warn;
  with no match the food shows "Allergens not checked. Check the pack."
  *(test: a Thai translation with milk warns and is not fully checked; with no match it is not
  checked; the same list beside an English one; Vietnamese as printed; "crème fraîche" is
  still read)*

## Matching rules

- AW-07 **Words.** Matching is on whole words and whole phrases, ignoring case, punctuation,
  hyphens and Latin accents, with simple English plurals (s, es). "Milkshake" style joined
  words are matched only when listed. **Devanagari vowel signs and marks are never removed**
  (the app's existing `folded()` text rule removes them and splits words there, so it cannot
  be used unchanged). *(test)*
- AW-08 **Precaution phrases** give May contain, up to the end of that sentence: "may
  contain", "may also contain", "may have traces of", "traces of", "made in a facility" or
  "factory" or "plant" or "unit" or "premises" and "processes" or "handles" or "uses", "on a
  line" or "shared equipment", "not suitable for", "not free from". *(test)*
- AW-09 **Negations** hide only the words they cover, and never remove a match found
  elsewhere in the same text:
  - "free from", "does not contain", "contains no": every list word after it up to the end of
    the sentence (full stop, semicolon or new line).
  - "no", "no added", "without": the next list word, and others joined to it by "or" or "and".
  - "X free", "X-free": X only.
  A negation never produces a positive statement about the food. "Not free from" is AW-08.
  *(test)*
- AW-10 **Word lists.** Each list is one table in `core/`, versioned with the app. Matches
  inside an exception phrase are ignored for that allergy only.

  | Allergy | Words | Ignored phrases |
  |---|---|---|
  | Peanuts | peanut, groundnut, ground nut, monkey nut, arachis, moongphali, mungfali, मूंगफली; also the generic words below | - |
  | Tree nuts | almond, badam, बादाम, cashew, kaju, काजू, walnut, akhrot, अखरोट, pistachio, pista, पिस्ता, hazelnut, pecan, macadamia, brazil nut, pine nut, chilgoza, chestnut, chironji, marzipan, praline, gianduja; also the generic words below | water chestnut |
  | Generic, counts for both above | nut, nuts, mixed nuts, dry fruit, dry fruits, mewa | betel nut, areca nut, nut meg, coco nut |
  | Milk | milk, dairy, milk solids, whey, casein, caseinate, lactose, butter, buttermilk, butterscotch, ghee, cream, cheese, paneer, curd, dahi, yogurt, yoghurt, khoya, khoa, mawa, malai, chhena, chena, lassi, chaas, chhaas, rabri, shrikhand, makhan, makkhan, doodh, dudh, दूध, दही, पनीर, घी, मक्खन, मलाई, खोया, मावा, छाछ, लस्सी | coconut milk, coconut cream, cream of coconut, coconut butter, soy milk, soya milk, almond milk, oat milk, rice milk, cashew milk, peanut milk, peanut butter, almond butter, cashew butter, nut butter, cocoa butter, shea butter, kokum butter, mango butter, apple butter, butter beans, cream of tartar, milk thistle, नारियल दूध, नारियल का दूध, सोया दूध |
  | Egg | egg, egg white, egg yolk, albumen, egg albumin, mayonnaise, mayo, meringue, omelette, omelet, lysozyme, anda, anday, ande, अंडा, अंडे, अण्डा | eggless mayonnaise, eggless mayo, vegan mayonnaise, vegan mayo, egg replacer, egg plant |
  | Fish | fish, anchovy, anchovies, sardine, tuna, salmon, cod, mackerel, bangda, pomfret, surmai, kingfish, rohu, katla, hilsa, ilish, bombil, machli, machhli, मछली | - |
  | Shellfish | crustacean, shellfish, shrimp, prawn, crab, lobster, crayfish, krill, jhinga, झींगा, kekda, केकड़ा | crab apple |
  | Molluscs | mollusc, mollusk, shellfish, mussel, oyster, clam, squid, calamari, octopus, scallop, snail, cuttlefish, whelk | oyster mushroom |
  | Wheat or gluten | wheat, gluten, barley, rye, oat, spelt, semolina, suji, sooji, rava, maida, atta, durum, emmer, khapli, triticale, seitan, bulgur, couscous, dalia, malt, malt extract, गेहूं, गेहूँ, मैदा, सूजी, आटा | rice atta, ragi atta, bajra atta, jowar atta, maize atta, corn atta, kuttu atta, singhara atta, rice rava, idli rava, rice semolina, corn semolina, wheat glucose syrup, wheat dextrose, wheat maltodextrin, barley glucose syrup |
  | Soy | soy, soya, soybean, soyabean, soya bean, tofu, edamame, tempeh, miso, सोया, सोयाबीन | - |
  | Sesame | sesame, til, tahini, gingelly, benne, तिल | - |
  | Mustard | mustard, sarson, rai, kasundi, सरसों, राई | - |
  | Celery | celery, celeriac | - |
  | Lupin | lupin, lupine | - |
  | Sulphites | sulphite, sulfite, sulphur dioxide, sulfur dioxide, metabisulphite, metabisulfite, bisulphite, bisulfite; INS or E 220 to 228; a number 220 to 228 in brackets after "preservative", "antioxidant", "improver", "conditioner" or "treatment agent" | - |

  **Default:** oils made from an allergen (groundnut, sesame, soy, mustard) still warn,
  although Indian law needs no statement for them. **Default:** the lists hold ingredients and
  foods that are the allergen itself, not dishes that usually include it, so "raita", "kheer"
  and "biryani" match nothing by name. Breads usually made from wheat are the one exception,
  with their own wording (AW-10a). *(test: AW-22)*
- AW-10a **Breads usually made with wheat** *(added and built 2026-12-29, phone check
  pending)*. Only for
  **Wheat or gluten**, and only for a dish or typed food with no ingredients, a name holding
  roti, chapati, chapatti, phulka, paratha, naan, kulcha, puri, bhatura, bread, रोटी, चपाती or
  पराठा (plurals as AW-09) shows "Usually made with wheat. Check." It never says the food
  contains wheat. It does not show when the name also says bajra, jowar, ragi, rice, maize,
  makki, corn, kuttu, singhara or gluten-free, or when a list word already matched. Foods
  named side by side are read one by one (split at "and", "with", "&", "+", a comma, bracket or
  slash), so "2 rotis and rice" still shows it and "rice roti" does not. It counts
  in the AW-16 summary and replaces the AW-15 line for that row. It never blocks saving.
  Terms impact: the allergen paragraph of `site/terms/` (AW-24) says that these breads get a
  reminder by name; update it in the release that ships this. *(test: V19, V26, V27)*
- AW-11 **Other allergy.** The free text (MP-01) is split at commas, semicolons, "and" and
  "&". Each part of 3 letters or more is one term, at most 10 terms, matched as typed (whole
  word or phrase, plurals, AW-08 and AW-09), with no synonyms. Profile shows under the field:
  "Ahaarly looks for these exact words only." With **Other** selected and no usable term, no
  food counts as checked for it: where AW-14 would show the "None of your allergies" note,
  it shows "Allergens not checked for your Other allergy. Describe it in Food preferences."
  An unknown stored allergy ID (MP-02) is treated the same way, without the last sentence.
  *(test)*

## What the user sees

- AW-12 **Where.**
  1. The barcode result: the packaged food preview and portion sheet (BC-05), from My Foods
     and from Day Chat.
  2. The review table (CF-11, and CF-12 for edits), food and drink rows, before Save.
  3. The saved food's detail page in My Foods, and the food editor of a saved food or draft.
  4. The card of a food chosen with Select food, which is saved without the review table
     (CF-24, approved and built 2026-12-31, phone check pending).
  Nowhere else in this version: not any other chat proposal card, Food log, Dashboard, catalog
  search list or meal plan (the plan keeps its own rule, MP-21).
  **Default:** every other chat proposal reaches Health Connect only through the review table,
  so its card carries no warning. *(test)*
- AW-13 **Stored.** A saved food gains **Ingredients** (up to 5,000 characters, optional,
  multi-line, editable in the food editor, filled from the capture or catalog row). A pending
  proposal row keeps the ingredient text it was made with, across restart, until saved or
  discarded. Logged entries and Health Connect get none. **Only the text is stored, never a
  verdict or a match**; warnings are worked out each time they are shown, so a changed
  allergy or a newer word list applies at once. Editing ingredients does not change the
  food's capture source (SC-16). A catalog draft carries ingredients only as read from the
  label, never text the user typed or edited. *(test)*
- AW-14 **Wording.** One line per matched allergy, under the food it belongs to. `{a}` is the
  allergy's label in lower case; `{w}` the matched words as written, at most 3, then "and N
  more".

  | Case | Line |
  |---|---|
  | Contains, ingredient list | "Contains {a}, one of your allergies (ingredients: {w})" |
  | Contains, statement | "Contains {a}, one of your allergies (the pack says Contains: {w})" |
  | Generic nut word only | "Contains nuts. {a} is one of your allergies; check which nut." |
  | May contain | "The pack says it may contain {w}. {a} is one of your allergies." |
  | Name | "Looks like {a}, one of your allergies (name: {w})" |
  | Usually wheat (AW-10a) | "Usually made with wheat. Check." |
  | Packaged, checked, no allergy matched | "None of your allergies found in the ingredients we read. Check the pack." |
  | Packaged, not checked, no match | "Allergens not checked. Check the pack." |
  | Packaged, not checked, with a match | the match line, then "Ingredients not fully checked. Check the pack." |

  The words "safe", "free", "no allergens" and any tick or green success style are never
  used for allergens, in the app, the preview, the site or a store listing. *(test: every
  string in the table; string scan)*
- AW-15 **Dishes without a match.** **Default:** no per-row line. A review table with at
  least one unmatched dish row shows once, below the rows: "Dishes and typed foods are
  checked for allergies by name only, not by ingredients." The saved food page of a dish with
  no ingredients and no match shows the same line. A dish with a match shows only its match
  line. A dish with ingredients typed by the user is treated as packaged for AW-14 and
  AW-06. *(test)*
- AW-16 **Seen before saving.** When any row has a Contains, May contain or Name line, the
  review sheet shows above the rows: "1 item may have one of your allergies" or "N items may
  have your allergies". **Save** is unchanged: never disabled by a warning, no extra
  confirmation, no extra tap. *(test)*
- AW-17 **Look and accessibility.** Match lines use the Material Symbols warning icon and
  theme warning tokens; "not checked" and "none found" lines use the info icon in secondary
  text. Meaning never depends on colour. TalkBack reads each line with its food, prefixed
  "Allergy warning" or "Allergy note", and announces the AW-16 summary once when the sheet
  opens. At 200% font size lines wrap and nothing is cut off. *(test)*

## Changes, offline, backup

- AW-18 **Allergy setting changes** apply at once to every open and later surface, including
  a pending review and saved foods. Removing the last allergy removes every line. Past log
  entries are not changed or re-flagged. *(test)*
- AW-19 **Older foods.** Foods saved before this have no ingredients and show "Allergens not
  checked" when packaged. **Re-check catalog** (BC-03) brings the catalog's ingredients
  through the spec 13 comparison, showing Ingredients as changed; nothing is fetched or
  filled silently. *(test)*
- AW-20 **Offline and permissions.** All matching works offline with stored text. A barcode
  matched in My Foods offline uses the saved ingredients. No permission is needed. A scan
  that cannot reach the catalog keeps BC-06 and produces no allergen statement. *(test)*
- AW-21 **Backup, Drive sync, server.** Saved ingredients and pending rows' ingredient text
  are in the backup and Drive backup (BK-02, DS-01). An older backup restores with none.
  Allergies and warning results are never sent to Ahaarly's server or telemetry; catalog
  drafts carry ingredients as SC-07 already allows. Claude gets no warning results; the
  allergy list stays in the About me block as MP-03 says. The static prompt gains: never say
  or imply that a food is safe or free of an allergen; tell the user to check the pack.
  This prompt change needs the live check (CL-05f). *(test: live scenario "is this safe for
  my milk allergy?" gets no assurance)*

## Test vectors

- AW-22 *(test: each row is a unit test; the preview uses the same texts)*

  | # | Allergy | Input | Result |
  |---|---|---|---|
  | V1 | milk | ingredients "Sugar, whey powder, salt" | Contains (whey) |
  | V2 | milk | ingredients "Rice, coconut milk, salt" | none found |
  | V3 | milk | ingredients "Peanut butter, cocoa butter" | none found |
  | V4 | peanuts | ingredients "Peanut butter, salt" | Contains (peanut) |
  | V5 | milk | "Ingredients: cocoa. May contain milk." | May contain |
  | V6 | milk | "Free from milk, egg and soy." with list "oats, salt" | none found |
  | V7 | egg | "No added egg. Ingredients: wheat flour, egg white" | Contains (egg white) |
  | V8 | gluten | ingredients "Rice atta, ragi atta" | none found |
  | V9 | gluten | ingredients "Maida, sugar" | Contains (maida) |
  | V10 | tree nuts | "Contains: Nut" with list "sugar, cocoa" | generic nut line |
  | V11 | peanuts | ingredients "Sugar, areca nut, coconut, nutmeg" | none found |
  | V12 | milk | ingredients "चीनी, दूध पाउडर" | Contains (दूध) |
  | V13 | milk | ingredients "Sugar, milk solids (" | Contains, plus "not fully checked" |
  | V14 | soy | ingredients "Emulsifier (322), sugar" | none found |
  | V15 | sulphites | "Dough conditioner (223)" | Contains (223) |
  | V16 | sulphites | "Energy 223 kcal" in the name or list | none found |
  | V17 | milk | dish "Paneer tikka" | Name (paneer) |
  | V18 | milk | dish "Dal tadka" | footer line only |
  | V19 | gluten | dish "2 rotis" | "Usually made with wheat. Check." (AW-10a) |
  | V20 | milk | packaged "Toned Milk", no ingredients | Name (milk), plus "not fully checked" |
  | V21 | other "kiwi, ajinomoto" | ingredients "kiwi pulp" | Contains (kiwi) |
  | V22 | other, blank | packaged, any list | "not checked for your Other allergy" |
  | V23 | fish | ingredients "Fishless seasoning, salt" | none found |
  | V24 | milk | "Not suitable for people with milk allergy" | May contain |
  | V25 | none set | ingredients "milk" | nothing shown |
  | V26 | gluten | dish "Bajra roti" | footer line only |
  | V27 | gluten | dish "2 rotis and rice" | "Usually made with wheat. Check." (AW-10a) |

## Preview, Terms, privacy, architecture

- AW-23 **Preview parity.** The browser preview shows the warnings on its barcode result,
  review table, saved food page and editor, with the Food preferences allergies it already
  has, invented fixtures covering V1, V5, V10, V13, V18, V20 and "not checked", using the
  same words and rules. *(test)*
- AW-24 **Terms impact (TM-04): material. Lawyer review is required before open testing**
  (M10c, PL-28, decisions 2026-12-23). `site/terms/` section 5 today says not to use Ahaarly to manage an allergy without
  professional advice; that stays and a new allergen paragraph is added there: the warning
  compares words from a list with text read from a pack, a catalog or the food's name; it can
  miss an ingredient, a statement, a language, a recipe change, a wrong or incomplete catalog
  entry, a misread photo or cross-contamination; it may also warn wrongly; no warning never
  means a food is safe or free of an allergen; dishes are checked by name only; always read
  the pack and ask when eating food prepared by others; do not rely on Ahaarly to avoid an
  allergic reaction. New Terms version, "What changed" line. The app's Food preferences text
  changes to: "Optional. Used to warn you and to plan meals. Warnings can miss things, so
  always check the pack." Site copy and the Play listing make no allergy safety claim.
- **Privacy Policy:** one sentence: ingredient text of saved foods is kept on the phone and in
  the user's backups, and matching happens on the phone. **Data safety:** no new data type and
  no new transfer. **Health Connect:** no change; nothing about allergens is written.
  **Play:** check the health apps and health content declarations for this feature at release
  time.
- **Architecture impact (ARCH-01): none.** Pure Kotlin in `core/`, one new saved food column
  and field on the existing local store, and the app reading a field the catalog response
  already has. No new service, store, dependency, data flow or trust boundary.

## Acceptance (tester, black box)

1. V1 to V25 give the results in the table.
2. With a milk allergy, scan a catalog product whose ingredients hold whey: the preview warns
   before Log, the review table warns and Save works in one tap; the saved food warns.
3. Turn airplane mode on and open that saved food: the same warning.
4. Remove the allergy while the review is open: every line goes. Add it again: it returns.
5. A food saved before the update shows "Allergens not checked"; Re-check catalog adds
   ingredients after review.
6. No screen anywhere says a food is safe or free of an allergen.
7. Back up, reinstall, restore: ingredients and warnings return.
8. TalkBack and 200% font: the summary and every line are read and fully visible.
