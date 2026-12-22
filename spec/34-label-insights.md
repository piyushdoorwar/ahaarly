# 34 Label insights

Status: Approved 2026-12-13 (LI-Q1..LI-Q5 answered with the proposed defaults; LI-01..09 and LI-15..17 Kotlin/.NET runners, shared vectors and catalog read API/MCP implemented (CI pending; LI-10..14 Android badges, details/methodology sheet, display preference and cross-screen integration implemented for debug builds; physical-device and TalkBack acceptance pending; LI-22 Terms page implemented, operator approval and live publication pending; release display disabled); LI-L1..LI-L2 remain Draft; LI-23..28 expansion approved 2026-12-14, planned; slice 1 core matrix specified; slice 2 Kotlin/.NET candidate runners, shared vectors, approved classification/evidence workflow, additive API/MCP reads and Android catalog calculation implemented; slice 3 candidate badge and explanation UI implemented in barcode review/editor and browser preview, CI/visual acceptance pending; slice 4 bounded authenticated discovery/filter API and Android discovery sheet implemented, performance/CI acceptance pending; slice 5 admin provisional preview, comparison and recalculation implemented, end-to-end acceptance pending; later rules gated by LI-Q7..08). Replaces the "Label insight, later"
idea in [27 Shared food catalog](27-shared-food-catalog.md) (SC-L1..SC-L4) and answers
SC-Q4 (now LI-Q1).

When I scan a packaged food, or open one that is already known, I want to see at a glance
whether it is high in sugar, fat, saturated fat or salt, or high in protein or fibre,
without reading the back of the pack. Each label is worked out on the phone by fixed,
published rules from the nutrients we already hold. No AI is involved, so the same
product always gets the same labels. Each label shows the numbers and the rule behind it.

The labels are information, not a rating. Ahaarly does not score, grade or star a food,
does not call a food healthy or unhealthy, and does not imitate the FSSAI front-of-pack
warning that is still being drafted (see "Why these thresholds").

## Why these thresholds

Checked 2026-12-13 against the primary documents:

- **FSSAI front-of-pack warnings are not law yet.** On 2026-11-26 the Supreme Court
  (*3S and Our Health Society v. Union of India*) directed FSSAI to require separate
  "High Fat", "High Sugar" and "High Salt" warnings. It told FSSAI to treat **total
  sugars** and **saturated fat** as the nutrients of concern, alongside salt, and to set
  new thresholds. It said the Dietary Guidelines for Indians 2024 (Table 15.1) thresholds
  could not be used as they stood. FSSAI has about four months to draft the regulations,
  followed by a 365-day voluntary period. The FSSAI Labelling and Display compendium of
  2026-12-04 (Version IX) has no front-of-pack thresholds yet.
- **UK front-of-pack criteria (FSA/DHSC guidance)** are the most widely used published
  per-100 g thresholds for "high" in fat, saturates, total sugars and salt. They use total
  sugars and saturated fat, as the Supreme Court asked for. Each has a food table and a
  drink table, plus a per-portion rule for large portions. They are used here until FSSAI
  notifies its own (LI-20).
- **FSSAI Advertising and Claims Regulations 2018, Schedule I** (compendium Version II,
  2021-11-16) set the Indian conditions for "high/rich in protein" and "high/rich in
  fibre". The positive labels use these, so a green label means what the same claim
  would mean on an Indian pack.
- **Percent of calories is shown, but it does not decide.** A rule such as "high in
  sugar when sugar gives 10% or more of the calories" (the PAHO 2016 nutrient profile
  model) is easy to explain. On its own it labels plain milk and curd (about a third of
  their calories are lactose) and gives meaningless ratios for drinks with almost no
  calories. The Supreme Court also warned against thresholds so low that almost every
  pack carries a warning. So the per-100 g/ml rule decides, and the sheet also shows
  what share of the calories the nutrient gives (LI-12), which is the intuitive number.
  For example, sugar gives 41% of a hazelnut spread's calories.

## Inputs and eligibility

- LI-01 **Only label or catalog nutrients.** Labels are worked out only for a food whose
  nutrients come from a pack:
  - a catalog product (SC-14 response, or the catalog-prefilled editor),
  - a product capture under review (PK-01) whose nutrients come from `catalog`,
    `ocr_rules`, `claude_text`, `claude_image`, `web_search` or typed from the pack,
  - a saved food in My Foods linked to a barcode (BC-03).
  A food estimated by AI (a home-cooked dish, a restaurant meal) gets no labels, because
  the numbers are not reliable enough to label. See LI-Q3 for saved foods read from a
  label but saved without a barcode (v1: no labels until `my_food` stores provenance). *(test)*
- LI-02 **Per 100 basis.** Rules read nutrients per 100 g or per 100 ml (`NutrientCatalog`
  keys). A saved food stored per serving is scaled to per 100 only when its serving unit
  is `g` or `ml`. Otherwise it gets no labels. Basis `ml` uses the drink thresholds and
  basis `g` uses the food thresholds. *(test)*
- LI-03 **Never infer a missing value.** A rule whose nutrient is unknown does not fire,
  and the sheet lists it as "Not checked: sugar is not on record". A recorded zero is a
  value. Sodium (mg) becomes salt as `salt_g = sodium_mg × 2.5 / 1000`. Added sugar is
  not used: Health Connect and `NutrientCatalog` hold total sugar only, which is what the
  Supreme Court direction asks for. *(test)*
- LI-04 **Inconsistent labels.** If a sub-nutrient is greater than its parent (saturated
  fat above total fat, or sugar above total carbohydrate), only that pair's labels are
  withheld and the sheet says the pack's figures don't add up. Other labels still show. *(test)*

## Ruleset v1 (`LI-2026-1`)

- LI-05 **Warnings: "High in ..."**, shown when the value is **greater than** the limit:

  | Label | Food, per 100 g | Drink, per 100 ml | Portion rule (LI-06) |
  |---|---|---|---|
  | High in sugar | total sugar > 22.5 g | > 11.25 g | > 27 g food, > 13.5 g drink |
  | High in fat | total fat > 17.5 g | > 8.75 g | > 21 g food, > 10.5 g drink |
  | High in saturated fat | saturated fat > 5.0 g | > 2.5 g | > 6.0 g food, > 3.0 g drink |
  | High in salt | salt > 1.5 g (sodium > 600 mg) | > 0.75 g (300 mg) | > 1.8 g food, > 0.9 g drink |
  | Contains trans fat | trans fat ≥ 0.2 g | ≥ 0.2 g | none |

  The first four come from the UK front-of-pack criteria (tables 2 and 3). "Contains trans
  fat" fires when the food does not meet FSSAI's "trans fat free" condition (less than
  0.2 g per 100 g or 100 ml, Schedule I item 6). *(test)*
- LI-06 **Large portions.** When the pack's printed serving is more than 100 g (food) or
  more than 150 ml (drink), a warning also fires if the amount per serving exceeds the
  portion limit, even when the per-100 value does not. The sheet says which rule fired
  ("A 300 ml serving has 33 g of sugar"). With no printed serving, only the per-100 rule
  applies. *(test)*
- LI-07 **Positive labels**, shown when the value is **at least** the limit (FSSAI
  Schedule I "high/rich" conditions, applied per 100 g or ml only):

  | Label | Food, per 100 g | Drink, per 100 ml |
  |---|---|---|
  | High in protein | protein ≥ 10 g (20% of a 50 g reference, LI-Q2) | ≥ 5 g |
  | High in fibre | fibre ≥ 6 g | ≥ 3 g |

  Schedule I also allows a per-100 kcal route ("10% of RDA per 100 kcal", "3 g fibre per
  100 kcal"). v1 does not use it, because it would label low-calorie foods such as plain
  curd "high in protein" by ratio alone. The "source of" level is not shown either, to
  keep the labels to what stands out. *(test)*
- LI-08 **Percent of calories.** For each fired label on fat, saturated fat, sugar or
  protein, compute `g × factor / kcal × 100` with FSSAI's factors (fat 9, protein 4,
  carbohydrate and sugar 4 kcal/g). Show it only when energy is at least 20 kcal per 100
  and the result is between 0 and 100. Round half up to a whole percent. Salt and fibre have no
  percent. *(test)*
- LI-09 **Order.** Warnings first in table order, then positives. A food can carry both
  ("High in protein" and "High in fat" on roasted peanuts). Positives never hide or soften
  a warning.

### Golden examples (invented values, part of the test vectors)

| Food (per 100) | Values | Labels |
|---|---|---|
| Hazelnut cocoa spread, g | 540 kcal, fat 31, sat 10.6, sugar 56, protein 6.3, sodium 40 mg | High in sugar (41% of calories), High in fat (52%), High in saturated fat (18%) |
| Salted roasted peanuts, g | 600 kcal, protein 26, fat 49, sat 7.4, fibre 8, sugar 4, sodium 400 mg | High in fat (74%), High in saturated fat (11%), High in protein (17%), High in fibre. Salt 1.0 g is below the limit |
| Sweetened soft drink, ml, serving 300 ml | 44 kcal, sugar 11, sodium 10 mg | High in sugar (100% of calories), by the portion rule only: 33 g per serving. 11 g per 100 ml is below 11.25 g |
| Toned milk, ml | 58 kcal, fat 3, sat 2, sugar 4.7, protein 3.1 | none. Sugar is 32% of the calories but below the drink limit |
| Plain biscuit, g, sugar not printed | 480 kcal, fat 20, sat 9, sodium 350 mg | High in fat (38%), High in saturated fat (17%); "Not checked: sugar" |

## Engine and API

- LI-15 **One ruleset, two runners.** The thresholds live in one versioned data file,
  `shared/label-insights/LI-2026-1.json`, with the golden vectors beside it. The app
  evaluates it in pure Kotlin under `core/insight/`. The server evaluates the same file
  in .NET. Both run the same vector file in their tests, so they cannot drift. The rules
  are plain comparisons, not a general expression language. *(test)*
- LI-16 **App side, always local.** The app works the labels out on device from whatever
  nutrients it is showing, so they work offline, for catalog hits, fresh label reads and
  saved foods alike. Nothing is stored: no Room column, no backup field, no migration.
  A ruleset change applies to every food the next time it is shown. Printed serving metadata is used when available from a current catalog result or fresh capture; never infer it from net pack quantity or the amount eaten. If unavailable in a saved food, use per-100 rules only. *(test)*
- LI-17 **Server side.** SC-14 `GET /api/v1/catalog/products/{barcode}` adds an
  `insights` object computed from the approved row:
  `{ "ruleset": "LI-2026-1", "labels": [{ "id": "high_sugar", "kind": "warning",
  "rule": "per_100" | "portion", "value": 56.0, "limit": 22.5, "unit": "g",
  "energyPercent": 41 }], "notChecked": ["sugar"] }`. Other clients use it (the site,
  `/admin`'s product view, the catalog MCP server). The app shows its own LI-16 result,
  and a contract test checks that both agree for catalog rows. The server computes on read
  and caches with the row's `version`, nothing is stored. *(test)*
- LI-18 **Not for Claude, not for Health Connect.** Labels are not sent to Claude, are not
  in any tool schema, and never reach Health Connect or the CF-11 review table (LI-Q5).

## Where it shows

- LI-10 **First sight: badges.** Where a product is first seen in full, a row of badges
  sits under the name and brand: the BC-05 product preview and **Log packaged food**
  sheet, the catalog-prefilled editor, the product capture review (PK) and the My Foods
  detail page. Badges are LK-11 pills: warnings in the `check` tone with a small
  Material Symbols icon, positives in the `good` tone. A trailing `info` icon button
  ("About these labels", 16dp visible glyph, 48dp target) opens the LI-12 sheet. Badges wrap onto a second
  line rather than truncate. A food with no labels and nothing "not checked" shows no
  row. *(test: badge list for each golden example)*
- LI-11 **Afterwards: an info icon.** In compact lists, a food with at least one label shows
  a small outlined `info` icon (Material Symbols, `muted`, 16dp glyph, 48dp touch target) after its
  calories: My Foods rows, and food log rows whose entry links to an eligible saved food
  (`my_food_id`). Tapping it opens the LI-12 sheet and nothing else. Food log rows show
  the labels of the food, not of the amount eaten.
- LI-12 **The sheet.** A modal bottom sheet titled with the food name and a neutral
  **Experimental** badge (LK-11), then for each label:
  the label, the food's value per 100 g or ml (and per serving for the portion rule), the
  limit, the percent of calories (LI-08), and the source in one short line ("UK
  front-of-pack criteria" or "FSSAI claim conditions"). Then any "Not checked" lines.
  It ends with a fixed note:
  > Experimental. Worked out by Ahaarly from the label values we hold, using published
  > thresholds. It is not an FSSAI label or rating, and it can be wrong. If a value is
  > missing or misread, a label may not show, so no label does not mean low. General
  > information, not medical advice. Check the pack for the final word.
  It also has a **How these are worked out** link to a short in-app page with the LI-05
  and LI-07 tables, the LI-22 limits in plain words, a link to the Terms (`/terms/`,
  SU-02), and the ruleset version in small text.
- LI-13 **Wording.** Labels say "High in sugar", "High in fat", "High in saturated fat",
  "High in salt", "Contains trans fat", "High in protein", "High in fibre". Never
  "unhealthy", "bad", "avoid", "junk", a score, stars or a grade. No hexagon or other shape
  that could be mistaken for the coming FSSAI warning symbol, and no FSSAI logo. Colour
  never carries the meaning alone: every badge has its text (LK-13). *(test: string
  resources contain none of the banned words)*
- LI-14 **Can be turned off.** The Settings landing page has a **Show label insights**
  switch next to the packaged-food saving setting, on by default, persisted as ST-21
  describes. Off hides the badges, icons and sheet everywhere. It is a display
  preference only and changes no data.

## Later: ingredient insights (Draft)

- LI-L1 Flags read from the printed ingredients text (SC-07): "Contains palm oil",
  "Refined flour (maida) is the main ingredient", "Has added sugar" (sugar, jaggery,
  glucose syrup, invert syrup and so on in the list). These use a fixed word list per
  language with the matched words shown, never AI. Ingredients are often missing or
  imperfectly read (spec 28), so this waits until the catalog has ingredients for most
  rows (LI-Q4).
- LI-L2 When FSSAI notifies its front-of-pack thresholds, a new ruleset adopts them for
  sugar, saturated fat and salt, the sheet names the regulation, and the UK rows for those
  nutrients are retired. This is a spec edit first (LI-20).

## Change control

- LI-20 Any threshold, label or wording change is a spec edit and a new ruleset ID
  (`LI-YYYY-n`), committed with its updated vectors. The decision log says what source
  changed. Rulesets are never edited in place.
- LI-22 **Terms of service clause.** The Terms (SU-02, PL-28) have a "Label insights"
  section, written or approved by the operator and covered by the M11 lawyer's review,
  that says at least:
  - **Experimental.** Label insights are an experimental feature. They may change or be
    withdrawn, and labels shown earlier may change when the thresholds change (LI-20).
  - **Not FSSAI's.** They are worked out by Ahaarly. They are not issued, approved or
    endorsed by FSSAI or any other authority, and they are not the FSSAI front-of-pack
    warning label. They apply thresholds published by others (named on the in-app page),
    which may differ from the thresholds FSSAI sets.
  - **Can be wrong.** They depend on the nutrient values Ahaarly holds for a product.
    Those values can be misread from a photo, typed wrongly, out of date after a recipe
    change, or different from the pack in hand. A wrong value gives a wrong label.
  - **Missing data means missing labels.** When a value is not on record, that check is
    not made. A food may be high in fat, sugar, saturated fat or salt and show no label.
    No label does not mean a food is low in anything, or suitable for any diet.
  - **Not every food is checked.** Foods estimated by AI, foods without pack data and
    portions in units other than grams or millilitres get no labels (LI-01, LI-02).
  - **Not a rating or advice.** Labels describe nutrient content against a threshold.
    They are not a rating of a food, brand or manufacturer, and not medical, dietary or
    allergy advice. The pack's own label and a qualified professional come first.
  - **No reliance.** Users should not rely on labels alone for health decisions. The
    limits on Ahaarly's liability that apply to nutrition estimates apply here too.
  - **Turning it off.** The **Show label insights** switch in Settings (LI-14).
  Label insights do not ship in a release until this section is live on `/terms/`. *(test:
  the e2e check for `/terms/` (PL-28) finds the "Label insights" heading)*
  Release Android builds keep `LABEL_INSIGHTS_AVAILABLE` false until the operator approves the text and verifies the live page. Debug builds enable the feature for testing. Enabling release display requires a reviewed spec/code change.
- LI-21 Before **Built**: LI-22 is live, golden vectors pass
  on both runners, the sheet and badges are checked in light and dark on a phone, and
  TalkBack reads each badge as its full label.

LI-10..14 browser preview parity: shared LI-2026-1 threshold data, synthetic eligible products only, wrapping badges, distinct compact info targets, experimental details and nested methodology sheet matching the Android component, display preference, live capture editor feedback and explicit saved-food links in fixture food logs. No insights in final nutrition review, provider context or Health Connect; no release enablement or Terms change. CI and visual/device acceptance pending.

## Nutrition Insights expansion (Approved 2026-12-14; planned, not built)

The operator approved extending label insights into **Nutrition Insights**: red
nutrients of concern, green nutritional strengths and neutral dietary/ingredient
information. This section extends LI-01..22; the implemented LI-2026-1 behavior
remains the baseline until a separately versioned replacement is implemented and
accepted. It does not authorize production enablement or imitation of statutory
front-of-pack symbols.

### LI-23 — Taxonomy and semantics
- Warnings (red): high total sugar, high saturated fat, high salt, high total fat
  (supplementary), and the refined trans-fat threshold rule (LI-24). Highly sweetened
  beverage is a later category-specific candidate, not a synonym for high sugar.
- Strengths (green): high protein, high fibre, source of protein/fibre, low sugar,
  low sodium, low saturated fat; later low fat, low energy, sugar-free and high
  calcium, iron, vitamin D, B12 and omega-3, subject to the complete applicable
  claim conditions. A strength describes only that nutrient, not overall health.
- Information (neutral): no added sugar, lactose-free, gluten-free, vegetarian,
  vegan, caffeine, sweeteners, probiotics and future LI-L1 ingredient flags.
  Never infer these from absence of a nutrient or ingredient keyword. No added
  sugar is not sugar-free. Dietary information is not allergy clearance.
- Show only the strongest qualifying claim within a nutrient/claim hierarchy
  (high before source; free before low); retain all independent concerns and
  strengths. A green claim never offsets, suppresses or downgrades a red one.
  No overall score, rankings or healthy/unhealthy verdict. *(test)*

### LI-24 — Rule sources and activation (slice 1, core matrix finalized 2026-12-14)

Target ruleset ID: `LI-2026-2` (candidate runners implemented; not active). Do not edit
`LI-2026-1` or change the release guard. All values below are inclusive or
exclusive exactly as indicated, evaluated before display rounding. These are
Ahaarly composition insights derived from named reference standards, not
certification of a legal pack claim. The first implementation targets ordinary
packaged foods/beverages; specialized foods remain out of scope.

**Core warning rules** — UK November 2016 voluntary guidance, Annex 3, tables 2
and 3 (printed pp. 19–20). Portion route requires a verified printed serving
strictly greater than 100 g for food or 150 ml for drink, and a nutrient amount
strictly greater than its portion limit. OR with the per-100 route; one badge
per nutrient even if both fire.

| Stable ID | Food / 100 g | Drink / 100 ml | Food / drink portion |
|---|---:|---:|---:|
| high_sugar | >22.5 g total sugar | >11.25 g | >27 / >13.5 g |
| high_fat | >17.5 g total fat | >8.75 g | >21 / >10.5 g |
| high_saturated_fat | >5 g | >2.5 g | >6 / >3 g |
| high_salt | >600 mg sodium | >300 mg | >720 / >360 mg sodium |

Display salt equivalent using sodium × 2.5 / 1000 (g). Total fat is supplementary
composition context; it is not interchangeable with saturated fat. UK food
classification is not simply the pack's sales unit: a food sold by volume still
uses the food table. Use confirmed food/drink classification and matching
declared mass/volume basis; never apply drink cutoffs to a food solely because
it is sold in ml. Where classification or compatible basis cannot be established,
mark the applicable checks not checked; do not invent density.

**Trans fat** — existing concern at >=0.2 g per 100 g/ml for ordinary foods,
derived from FSSAI Schedule I item 6's strict free-claim threshold. Explain
that the badge means the reference cutoff is reached, not that smaller
positive amounts are zero or that a legal trans-fat maximum is exceeded.
The schedule separately provides a 1 g criterion for edible oils/fats; do
not apply the ordinary-food derived warning to those products or unknown
category. Defer a dedicated oil/fat trans-fat warning pending separate
review of applicable standards. Preserve the existing stable ID, but clarify
the display wording to "Trans fat ≥0.2 g/100" with the correct g/ml basis.

**Core strengths** — FSSAI Advertising and Claims Regulations, Schedule I
items 4, 10, 11, 13 and 14 (Version IV, printed schedule pages 8–9).
Select only the per-100 routes in this release. The engine is not a complete
legal claim verifier.

| Rule ID | Food / 100 g | Drink / 100 ml |
|---|---:|---:|
| high_protein | >=10.8 g | >=5.4 g |
| source_protein | >=5.4 g | >=2.7 g |
| high_fibre | >=6 g | >=3 g |
| source_fibre | >=3 g | >=1.5 g |
| low_sugar | <=5 g total sugar | <=2.5 g |
| low_sodium | <=120 mg | <=120 mg |
| low_saturated_fat | <=1.5 g AND <=10% energy | <=0.75 g AND <=10% energy |

Protein uses a fixed 54 g/day reference, the ICMR-NIN 2020 adult male RDA
(Table 2a, p. 5 of brief note; adult female RDA is 45.7 g/day). FSSAI defines
RDA by life stage/gender and refers to ICMR; 54 g is an explicit conservative
choice by Ahaarly for a consistent adult reference (higher of the two
nonpregnant adult references), not a universal Indian RDA or a personalized
target. This replaces the provisional 50 g only when the new ruleset is
activated. Explain it in methodology. Source/high are 10/20% for solids,
5/10% for liquids. Schedule I also allows protein per 100 kcal (5/10%)
or per serving (10/20%), fibre per 100 kcal (1.5/3 g). Deliberately defer
these alternative routes: maintain per-100 product comparability and avoid
ratio-only labels on dilute foods. Do not assert that failure means the
food cannot legally qualify via an alternative route.

Low saturated fat requires verified positive total energy and compatible
saturated fat; compute 9 × saturated-fat grams / kcal × 100 using the same
basis, without rounding; exactly 10% qualifies. Missing/zero/invalid energy
means not checked (never divide by zero), even with declared zero saturates.
LI-08's 20 kcal display floor does not determine compound-rule eligibility.
High beats source. If the same nutrient triggers a portion warning but meets
a per-100 low threshold, the warning takes presentation precedence: retain
the underlying low result in the explanation, suppress the contradictory
green badge and exclude it from low-label filters. Other independent green
labels always coexist with red warnings.

**Later strengths (disabled in slice 2):** low fat (<=3/1.5 g), low energy
(<=40/20 kcal), sugar-free (<=0.5 g either basis), vitamins/minerals high
(>=30/15% RDA; alternative routes 10% per 100 kcal, 30% per serving), and
omega-3 (separate ALA and EPA+DHA criteria; total omega-3 alone is insufficient).
The numeric criteria are documented for planning, not enabled by this spec
slice. Micronutrients require verified nutrient-specific RDA and units.

**Neutral evidence policy:** all neutral badge IDs remain disabled until
their required evidence fields and applicable checks exist (LI-Q8).
Schedule I item 18 lactose-free: <=0.1% lactose; item 19 gluten-free:
<=20 mg/kg gluten; do not infer either from nutrition/ingredient absence.
Item 15 probiotic source requires >=10^8 CFU in the recommended daily serving;
fermentation alone is insufficient. Regulation 6(1) no-added-sugar requires
no direct/indirect sugar addition, no sweetened ingredients or sugar
substitutes as ingredients, no processing increasing sugar above ingredient
contribution, and a naturally-occurring-sugars disclosure where applicable.
Record explicit version-matched manufacturer/pack claims and required
supporting evidence; do not derive this from zero added sugar alone.
Vegan/vegetarian, caffeine, sweeteners and other ingredient facts need
separate evidence mapping before activation; none imply allergy safety.

**Category policy:** ordinary foods with reliable applicable basis are
eligible; retain factual high-fat/sugar/salt warnings on plain nuts, honey,
sugar, salt, ghee and oils with context, not blanket proposed FSSAI exemptions.
Explain that naturally occurring nutrient content does not establish overall
food quality. For oils/fats apply the trans-fat exception above. Skip
special-purpose/supplement/infant-food categories pending their own rules.
An unknown classification cannot match category-dependent checks. Don't
guess that a product is an edible oil, drink, or specialized food from
its sales unit. Record incomplete classification as not checked.

**Verified primary references, 2026-12-14:**
- [FSSAI Advertising and Claims compendium Version IV, 14 Dec 2022](https://fssai.gov.in/upload/uploadfiles/files/Compendium_Advertising_Claims_Regulations_14_12_2022.pdf),
  definitions (reg. 2), non-addition (reg. 6), Schedule I items 1–19.
- [FSSAI amendments index](https://www.fssai.gov.in/food-law/regulations/amendments/advertising-claims).
- [UK front-of-pack guidance, Nov 2016, Annex 3 pp. 19–20](https://assets.publishing.service.gov.uk/media/5a80cd03ed915d74e33fc7c5/FoP_Nutrition_labelling_UK_guidance.pdf).
- [ICMR-NIN 2020 RDA brief, Table 2a](https://nin.res.in/rdabook/brief_note.pdf).
- [WHO SE Asia nutrient profile model, 25 Nov 2026](https://www.who.int/southeastasia/publications-detail/9789292800352).
  WHO publication scope (16 categories) verified, full document download
  inaccessible. It is a policy classification tool, not automatically a
  consumer badge system. LI-Q7 remains deferred for WHO adoption and any
  future FSSAI notified front-of-pack thresholds; UK interim rules retained.
  No WHO cutoffs or draft Indian exemptions are activated.

LI-Q6 resolved for the core per-100 rules only; future RDA-dependent claims
remain gated. LI-Q7 core interim policy resolved, WHO/regulatory adoption
deferred. LI-Q8 neutral evidence mapping deferred. LI-20 requires the new
version and shared golden vectors before activation. *(test)*

### LI-25 — Provenance, applicability and recalculation
Extend the shared deterministic Kotlin/.NET runners, not a new AI classifier.
Each versioned rule identifies the nutrient, comparator, threshold, unit, basis,
optional serving/compound conditions, applicable categories, evidence requirements,
source/version, semantic kind and enabled state. Keep existing stable IDs where
meaning is unchanged. Support explicit outcomes: applies, does not apply, not
checked (missing/unverified/inconsistent), not applicable, and disabled.
Only reliable declared pack values or verified catalog values produce definitive
badges. Fresh unverified capture may preview provisional results, explicitly
marked for review; it must not become an approved catalog claim by doing so.
Missing optional values are never zero; negative/nonfinite/incompatible-unit
values are invalid. Use LI-02/03/04/06; no conversion between mass and volume
without verified basis, no inferred serving size, no rounding before comparison.
Category handling must distinguish single-ingredient oils, ghee, nuts, honey,
sugar, salt and other inherently nutrient-dense foods from formulated products.
Use the interim category policy and trans-fat exception in LI-24;
do not silently exempt foods or describe a proposed Indian exemption as law.
Unknown category cannot trigger a category-specific rule. Neutral facts require
explicit pack/credible evidence, provenance and applicable regulatory conditions;
ingredient-derived guesses and absence of an ingredient are not sufficient.
For catalog revisions, calculate from the current row version and ruleset version;
invalidate stale caches on either change. Keep local offline evaluation and server
read parity (LI-15..17); no manual badge assignment, no mandatory catalog rewrite,
no historical food log mutation. *(test)*

### LI-26 — UI and explanations
Use existing LK-11 rounded pills, not official-looking octagons/hexagons, logos
or seals. Red concern, green strength and muted neutral informational tone must
have legible text and a distinct icon, meet contrast in both themes and be
announced by TalkBack. Distinguish red nutrition concern from amber data
uncertainty and destructive actions. Wrap rather than clip, use existing
48dp touch targets and spacing; warnings first, then strengths, then information.
On product details, barcode preview and capture, show all applicable labels
under the product name, grouped in the sheet as Nutrients of concern, Nutritional
strengths, Dietary information. Tap a badge or its accessible info action to see
actual value, threshold, basis, serving rule where relevant, source/version,
calculation rationale and missing/inapplicable checks (LI-12). Neutral facts
show evidence rather than a fabricated numeric threshold. Preserve experimental
disclosure and the LI-14 display preference. A compact list may show a bounded
number of badges plus a clearly labelled more/info action; never hide a
warning behind a positive badge. No badge does not mean low or safe. Preview
the one canonical design before native implementation. *(test)*

### LI-27 — Discovery and admin
Catalog search may filter by one or more calculated labels (AND within selected
filters), using the same active ruleset and eligibility as product details.
Unknown is not a low-nutrient match. Clear filters and distinguish no matches
from incomplete data. If the existing search architecture cannot evaluate
filters efficiently, measure before choosing an index/cache; any derived index
must invalidate by row and ruleset version. Saved foods and food log preserve
LI-11 compact info and eligibility; show food composition, never imply that the
amount consumed meets a badge threshold. Admin product editor and review queue
preview labels from proposed values, mark draft results and compare with approved
row when available. Recalculate when corrected, show missing inputs, never auto-
approve drafts or change moderation decisions. Catalog API/MCP read integration
returns versioned results with backward compatibility. Product comparison and
meal-planner usage are later scope and require separate approval (LI-18 remains).
*(test)*

### LI-28 — Delivery and acceptance
Work in five ordered spec-first slices:
1. Core rule matrix, cited source/RDA/category applicability and acceptance
   vectors specified (2026-12-14); unresolved later rules remain disabled.
2. Extend shared ruleset, Kotlin/.NET evaluation and API parity; prove boundary,
   missing/zero, invalid units, compound rule, provenance and cache tests.
3. Prototype one design, then implement red/green/neutral badges and explanation
   sheet in product detail, barcode/capture and eligible saved food screens.
4. Add compact search/list presentation and label filters, including empty,
   incomplete and offline states and query performance validation.
5. Add admin draft/approved preview, recalculation, end-to-end tests, light/dark
   and TalkBack/device checks; verify the Terms and existing release guard.
No production enablement in these slices without LI-21/22 and explicit release
approval. CI passing, preview approval and actual device evidence are tracked
independently; do not mark Built merely because code exists.

New golden cases supplement existing vectors: exactly at/just beyond each
threshold; source vs high and free vs low exclusivity; high protein plus high
sugar; low sodium vs missing sodium; missing energy on compound rule; verified
zero vs absent, invalid units and inconsistent totals; unverified draft versus
approved product; unknown category and single-ingredient contextual warning;
new row/ruleset invalidates cache and both runners agree. *(test)*

#### Slice 1 acceptance vectors for LI-2026-2 (synthetic, to implement in slice 2)

All examples assume ordinary eligible verified pack data and matching basis unless
stated otherwise; expectations refer to the nutrient under test, not unrelated
missing inputs. Shared executable vectors must include each exact and adjacent
threshold in the LI-24 tables, for both food and drink, using decimal quantities.

| Case | Inputs | Expected |
|---|---|---|
| Protein solid boundaries | 5.39, 5.4, 10.79, 10.8 g/100 g | none, source, source, high only |
| Protein liquid boundaries | 2.69, 2.7, 5.39, 5.4 g/100 ml | none, source, source, high only |
| Fibre solid boundaries | 2.99, 3, 5.99, 6 g/100 g | none, source, source, high only |
| Fibre liquid boundaries | 1.49, 1.5, 2.99, 3 g/100 ml | none, source, source, high only |
| Sugar low / high food | 5, 5.01, 22.5, 22.51 g/100 g | low, none, none, high |
| Sugar low / high drink | 2.5, 2.51, 11.25, 11.26 g/100 ml | low, none, none, high |
| Sodium | 0, null, 120, 120.01 mg/100 | low, not checked, low, none |
| Saturates compound food | 1.5 g with 135 vs 134.99 kcal/100 g | low vs none (10% inclusive) |
| Saturates compound drink | 0.75 g with 67.5 vs 67.49 kcal/100 ml | low vs none |
| Saturates missing energy | 0 g; energy null or 0 | not checked |
| Small-energy legitimate | 0.1 g saturates, 10 kcal/100 | low; no LI-08 displayed percent |
| Mixed independent claims | 12 g protein, 28 g sugar/100 g | high protein AND high sugar |
| Portion trigger | 11 g sugar/100 ml, 300 ml printed serving | high sugar by portion (33 g) |
| Portion eligibility boundary | 10 g sugar/100 ml; serving 150 vs 151 ml | none vs high sugar |
| Portion threshold equality | 9 g sugar/100 ml, 150 ml; or 6.75 g, 200 ml | no portion warning in either case |
| Same nutrient low and large portion | 2.5 g sugar/100 ml, 600 ml serving | high sugar; low check explained, no green badge or low filter match |
| Trans fat ordinary vs oil | 0.2 g/100, ordinary food vs edible oil | concern vs not applicable |
| Trans fat below cutoff | 0.19 g/100 g | no concern, not a zero claim |
| Food sold by volume | food category, per-100 ml only, no density | not checked, not drink thresholds |
| Unknown classification | no verified food/drink class | category-dependent checks not checked |
| Plain nuts | high fat, reliable composition | factual warning plus context, no blanket exemption |
| Unsupported neutral fact | 0 added sugar or ingredient list omits wheat | no no-added-sugar/gluten-free badge |
| Ineligible data | AI estimate, special-purpose food, unverified value | no definitive claim |
| Version transition | protein 10.2 g/100 g | v1 high; v2 source only; no cache reuse |

Additional parity cases: negative/nonfinite values, incompatible units, declared
zero vs absent, inconsistent nutrient parents, missing printed serving, draft
preview vs approved row, cache invalidation on row/ruleset change, disabled
micronutrient and neutral rules, settings off and release guard unchanged.

#### Slice 2 candidate implementation (2026-12-14; integration implemented, CI pending)

`shared/label-insights/LI-2026-2.json` defines 12 core rules; `golden-vectors-v2.json` contains 76 shared scenarios. `LabelInsightsV2.kt` and `LabelInsightsV2.cs` evaluate explicit verified classification/evidence, quantity and portion predicates, compound energy check, suppression, missing/inconsistent checks, and versioned server candidate caching. Both test suites consume the same fixtures and exercise legacy/v2 separation. Resource packaging includes the candidate in Android and .NET/Docker. The existing v1 files and display remain unchanged; the read contract is extended additively by LI-25a below. Classification and evidence are optional on the catalog document and operator/MCP review workflow; unknown existing products are not automatically classified. Android can evaluate from the approved catalog response, and server reads expose v2 alongside legacy v1. API/MCP parity, shared HTTP fixtures, stale evidence removal and Android local evaluation have regression coverage. Final CI acceptance is pending. The candidate requires verified inputs and returns no definitive result for unverified or special-purpose foods; provisional UI preview and full contextual explanation remain later work. No release enablement, no catalog mutation. CI and actual execution not yet verified.

#### LI-25a — Approved classification and read contract (Approved 2026-12-14)

Add optional paired product-document fields `nutritionClassification` (food, drink, edible_oil_fat, special_purpose) and `nutritionClassificationEvidence` (brief factual pack or cited page evidence, max 300 characters). Both absent means unknown; never infer from basis, product name or ingredient absence. Evidence must describe the version's actual product and be reviewed by the operator along with the product source and nutrients. Draft inputs may propose these fields, but only the approved product version is eligible. Operator edits and MCP corrections use the existing validation/review pathway; omitted classification on legacy documents remains unknown. Changing identity or source requires re-review of classification; clear it if not reconfirmed. No mass classification migration or auto-approval. Store in the existing product JSON document, not a separate mutable table.

Keep the legacy `insights` field unchanged for existing clients. Add optional sibling `nutritionInsights` containing LI-2026-2 checks, labels and suppressed results on authenticated catalog and MCP reads. Unknown classifications return not-checked, specialized products no definitive results. The Android catalog DTO decodes the same approved version and locally evaluates from declared values, classification and printed serving; never reconstruct classification from a saved food or persist it into AI tool/backup data. Local candidate calculation is exposed to the next UI slice; old saved foods without version-matched metadata stay on the existing display path until their provenance integration is designed. Both API and offline candidate parity must be tested; no production display enablement or change to LI-22. *(test)*

#### Slice 3 candidate UI (2026-12-14; implementation and acceptance)

The canonical browser preview uses the shared v2 rules for synthetic approved catalog products and retains the v1 path for legacy saved foods. Native barcode lookup retains the version-matched v2 result in the transient BarcodeMatch; packaged portion and My Foods catalog editor display it only while identity, source, basis, serving and nutrients remain unchanged. Editing relevant fields drops the result and printed-serving evidence. No new persistent MyFood/backup/tool metadata is introduced. Fresh unverified captures show a not-checked explanation (no definitive badges); legacy saved foods continue on the existing v1 path until version-matched provenance is available, including re-check via the approved catalog. This is deliberately conservative and does not claim v2 coverage for all saved foods or unverified captures.

Red concern pills, green strength pills and neutral informational text use the existing theme tokens, wrap, and open the grouped explanation via a 48dp info action. The sheet explains numeric thresholds, printed-serving rules, low saturated fat's compound condition, missing/invalid classification or nutrients, excluded trans-fat checks, suppressed low claims, references and the actual ruleset version. Neutral dietary claims remain disabled; a neutral message explains that they are not evaluated. The display preference closes/hides the sheet and badges; the production release guard is unchanged. No filter or admin-insight preview work from slices 4–5 is included. Unit and emulator smoke coverage added, browser preview tests extended; visual review, TalkBack/device and CI acceptance remain pending. Do not mark Built until LI-21/22 requirements are met.

#### LI-27a — Catalog discovery candidate contract (2026-12-14)

The existing consumer catalog is barcode-only; add an authenticated read-only POST /api/v1/catalog/search with JSON query, labelIds and offset, separate from operator search. Since 2026-12-22 the results also carry four nutrition values and the route has per-account limits ([27](27-shared-food-catalog.md) SC-28, SC-29). Only approved, non-retired rows are considered. Query uses existing normalized name/brand/barcode matching. Select exact visible LI-2026-2 label IDs (AND); suppressed, unchecked, unavailable and not-applicable checks never match. Reject unknown/disabled IDs. No filtering of legacy My Foods using guessed v2 classification. No persistent badge index in this slice: evaluate at most 100 matching candidate rows per request using the shared engine/cache, return at most 20 compact results, deterministic barcode ordering and a next offset when more candidates remain. Offset advances by candidates actually examined, not returned matches. Page reports examined and incomplete counts, not a catalog-wide total; no match on a partial page is not a global no-match. If the catalog changes during paging, start a new search to refresh; selection always reloads the current approved version through existing lookup. Search results count as served for SC-23 deletion protection. Bound request and response sizes, preserve session and account rate limits, and never send saved foods or log history. No background crawling.

Add a separate Discover catalog entry from My Foods, behind existing LI-14/22 availability and preference; query, filter chips, explicit search/clear, load next batch, loading/connection error/retry and incomplete data states. Compact results show up to two warning-first badges, an explicit remaining-concern count if necessary, and a details action to reload the product and open its full existing explanation/editor. No filters on old saved foods or unverified captures. Performance acceptance: exercise at least 100 candidates with sparse matches, assert bounded scan and no skipped matching rows across pages, log elapsed test timings without flaky wall-clock assertion. Measure real PostgreSQL latency/cardinality before enabling production or selecting an index. No release guard change. *(test)*

#### Slice 4 candidate discovery implementation (2026-12-14)

Implemented LI-27a using the existing approved catalog database and the same LI-2026-2 evaluator and row/version cache as details. No new badge index or database migration. POST /api/v1/catalog/search validates session, label IDs, query and offset; scan limits are 100 candidates and 20 results, with deterministic barcode order, next offset and incomplete count. Only returned current versions are marked served through the existing lookup protection. Android adds Discover catalog to My Foods under the existing display/release gate; explicit search, AND chips, Clear, continuation, error/retry, missing-data messaging and compact warning-first badges with additional counts. View details reloads the current product before opening the existing editor/explanation; no offline or legacy saved-food classification guesses. Regression coverage includes 105 synthetic SQLite candidates, sparse AND matches, missing sodium, retired/unknown products, served protection, endpoint authorization, DTO version/filter validation and badge ordering. Production PostgreSQL latency/cardinality, UI/device and final CI acceptance are not yet verified; do not enable release or select an index without measurement. Offset paging is not a snapshot under concurrent catalog changes. No admin preview changes.

#### LI-27b — Operator nutrition preview (2026-12-14)

Show a server-calculated LI-2026-2 preview on the catalog editor, draft editor, review group (current approved version and each proposal), and compact latest-proposal summary on the review queue. Draft/unsaved values are explicitly provisional and never returned as approved catalog claims. Use the existing deterministic evaluator uncached for proposals; approved rows use the normal versioned result. Retirement proposals do not imply nutrition changes. Compare visible badge IDs (added/removed) and report missing/inconsistent or not-applicable checks, suppressed low labels, serving thresholds and ruleset. If identity/source changes while classification evidence is unchanged, preview the same evidence clearing applied on publication. Do not invent classifications or treat missing values as zero. Invalid/incomplete input shows validation feedback and no definitive preview.

Recalculate unsaved edits with a debounced, cancellable same-origin authenticated read-only POST to /admin/nutrition-preview (form fields, no save, approval, draft mutation, audit mutation, or AI). Use the existing admin Access/origin check; permit only same-origin CSP connect. Return encoded server-rendered preview HTML, never reflect raw form data into executable markup. Mark previous results stale immediately, and ignore out-of-order responses. On failure, explain that preview is unavailable; native forms remain functional. Keep existing approval controls and version conflict checks unchanged. No consumer release enablement: LI-21/22, live Terms operator acceptance, real-device/TalkBack, and production performance verification remain separate. *(test)*

#### Slice 5 candidate operator implementation (2026-12-14)

Implemented LI-27b with the same server evaluator and publication evidence policy used by approved product reads. Operator editor and draft editor show an uncached provisional preview, current approved baseline and added/removed visible badge IDs. Review groups show current vs each proposal; queue rows summarize the latest matching draft with warning-first compact badges. Missing/inconsistent/not-applicable checks and suppressed low labels are explicit. Retirement does not imply nutrition changes. The read-only POST /admin/nutrition-preview uses the existing operator allowlist, same-origin check and no-store response; same-origin CSP connect permits debounced, cancellable recalculation. No form submission or approval, database writes, audit entries, catalog mutation, or AI request is performed by preview. HTML is server encoded, and the browser discards stale results. Native save/review controls remain unchanged. Regression tests cover access/origin, invalid form, evidence invalidation, comparison, queue and non-mutation; authenticated browser fixture covers recalculation and light/dark screenshots. Final slice CI/browser acceptance is pending.

Acceptance evidence checked during slice 5: Item 3 Android build/tests/lint and emulator smoke succeeded (CI run 49295208143); browser visual-review workflow succeeded (49295321424; no manual screenshot approval claimed). Item 4 backend unit/HTTP integration reported 166 passed, 3 skipped (49296826561), with the unrelated website download geometry E2E failure leaving CI red; Android emulator smoke succeeded on 49296873428, full Android job was not yet complete when checked. The repository Terms section 8 is present and release LABEL_INSIGHTS_AVAILABLE remains false (debug true; root also checks preference). Live Terms approval/publication and lawyer review, actual phone/TalkBack checks, production PostgreSQL performance, and final green CI remain acceptance gates. No production enablement or legal-text change. Do not mark LI-21 Built merely because all five implementation slices exist.

#### Stabilisation and release-readiness batch (approved 2026-12-14)

Five ordered acceptance items, with direct reviewed implementation commits to main and evidence recorded independently of implementation. Do not enable production or mark Built merely because a subset of jobs passes.

1. **CI baseline:** one full CI run for the same head revision, including shared vectors, Android Site/Play JVM/lint/build, emulator smoke, .NET unit/HTTP/PostgreSQL, authenticated admin browser and container/site Playwright. Fix actual failures without disabling or weakening checks; document skips. A manual full CI trigger is available irrespective of changed areas. Current evidence: Item 4 Android build/lint and emulator passed (49296873428), Item 5 backend tests 167 passed/3 skipped and one complete backend/website run passed (49298019163); later run 49298239978 failed the APK keyboard activation geometry assertion (viewport y changed, x/width/height stable). Correct the regression test to compare document-space geometry after font load and focus, retain keyboard activation, acknowledgment and reset assertions and permit only 0.5px subpixel rounding. Final full-head CI remains pending.
2. **Rules and catalog integrity:** audit exact matrix vs shared JSON and both runners; cover all golden vectors and provenance, compound predicates, missing/zero, cache/version invalidation, suppression, approved/draft isolation, discovery/API/MCP parity, evidence invalidation and old saved-food fallback. Resolve discrepancies spec-first; later rules stay disabled.
3. **Search performance:** seed representative PostgreSQL cardinalities and measure warm/cold queries, sparse matches and paging under concurrent updates; record p50/p95 and query counts, establish a measured acceptance budget before considering an index. Verify production read-only aggregate performance without exposing product/customer data or mutating live data for tests; distinguish test database evidence from live acceptance.
4. **UI and accessibility:** verify actual rendered admin/Android discovery, badge/sheet, opt-out and stale edit states in light/dark at narrow width, keyboard and TalkBack; include actual phone/device/version evidence and screenshots; browser/emulator alone do not satisfy physical-device acceptance. Capture unresolved operator/device checks explicitly.
5. **Release review:** confirm operator-approved live Terms and lawyer review, production deployment/readiness and rollback plan, final full-head CI and all preceding gates. Keep release LABEL_INSIGHTS_AVAILABLE false until explicit reviewed enablement. Record any blocked gate; do not manufacture approvals or device evidence.

#### Stabilisation item 2 — Integrity corrections (2026-12-14)

LI-24 boundaries are decimal comparisons of declared quantities, not binary floating-point approximations: for a stored serving compare nutrient × 100 against threshold × stored serving; for the printed-serving route compare nutrient × printed serving against portion limit × stored serving (100 if already per-100). Compare compound energy using the same original basis so normalization cancels. Use exact decimal cross-products of the finite input quantities before any display rounding; retain the approved thresholds and candidate LI-2026-2 ID. In particular 0.07 g saturated fat with 6.3 kcal is exactly 10%, not greater than 10%. Include below/equal/above cases for every threshold and portion rule, normalized serving inputs and explanations; browser preview consumes the same golden vectors. This corrects implementation, not a new nutrition standard. LI-25a requires fresh classification evidence when classification itself changes, as well as identity/source changes; unchanged evidence cannot substantiate a changed class. Apply the same evidence policy during operator preview, draft revision and approved publication. No automatic classification, approval, ruleset activation or historical rewrite. *(test)*

#### Stabilisation item 3 — PostgreSQL measurement harness (2026-12-14)

Added `PostgresCatalogDiscoveryTests` and the CI PostgreSQL benchmark step using only the existing isolated loopback port fixture, freshly created database, synthetic product documents and forced cleanup. Seed 10,000 then 40,000 approved fixture rows (40k is a catalog-scale test target, not a claim about live row count). For each size run 20 paired requests for browse, deep offset, selective text, sparse high-protein AND low-sodium, and no-match text (400 timed service calls total). Report nearest-rank p50/p95, SQL command min/max, candidates and hits; distinguish first-of-pair and immediate repeat, not a guaranteed cold database/app cache. Warm up model/connection separately. No wall-clock pass/fail threshold chosen without measured evidence. Test stable sparse continuations, overlapping independent reader contexts and an actual publication revision, fresh cache result and retirement exclusion. Offset paging remains non-snapshot; a refresh is required after concurrent catalog mutations.

Code inspection: the current discovery implementation performs one candidate query plus one lookup per hit and potentially one served-marker update per first-served hit (21–41 statements for a full 20-result page without retries). Existing unique barcode index supports ordering; substring predicates may scan many entries and OFFSET cost grows at depth. Do not confuse 100 evaluated candidates with 100 database rows scanned. No index, query semantics or production data changed before measuring. The diagnostic `backend/tests/catalog-discovery-readonly.sql` is a bounded, read-only operator-run aggregate/cardinality and EXPLAIN ANALYZE script; no live connection was used and it is not an API latency benchmark. Run off-peak with a read-only role and operator authorization. Production cardinality, p50/p95 and an evidence-based acceptance budget remain unverified; decide whether to batch served marking or add a search index only after results and race-safety review. Item 3 harness implemented, CI measurements and live validation pending. Existing release gate remains false.

Item 2 follow-up: CI 49300302611 found a test fixture sharing barcode/version/timestamp/classification with another fixture; assign distinct synthetic barcode in commit 5abad56 so the shared cache does not mix unrelated test products. This is a fixture correction, not evidence of production row-version reuse. Retest pending. Item 1 website geometry correction passed backend/site CI, full run 49299484618 remained red on Android.

#### Stabilisation item 4 — Accessibility acceptance (2026-12-14)

Use semantic headings for nutrition sections, explicit product-specific accessible detail actions, 48dp minimum filter/action targets, and polite live status for search progress, incomplete data, errors and changed filters. Provide a clear indication that displayed results belong to the previous search when controls change. Keep all concern counts visible, never depend on color alone, and retain keyboard/modal focus behavior. Test light/dark contrast against the actual semantic tokens (4.5:1 normal text), narrow layout and large font scaling. On the admin preview, verify keyboard activation, stale response hiding, narrow viewport, readable status and badge contrast. The physical-device checklist is recorded separately; no emulator, source inspection or synthetic screenshot substitutes for actual TalkBack/device evidence. No release enablement. *(test)*

Accessibility implementation: added semantic headings to native insight groups, product-specific detail action names, 48dp discovery targets and polite live status for pending/changed/empty/incomplete/error states. Compact badges tested at 280dp and 150% font scale, both themes and opt-out. Android normal-text token contrast measured by source color calculation: light concern 6.14:1, strength 4.95:1, muted 4.98:1; dark concern 5.19:1, strength 6.57:1, muted 6.80:1. Added actual-token JVM contrast assertion including uncertainty; authenticated browser fixture now checks computed red/green badge contrast, keyboard recalculation, 320px overflow and screenshots in both themes. New test executions pending. See [physical-device acceptance checklist](nutrition-insights-device-acceptance.md); all manual checks explicitly pending. No actual phone or TalkBack access in this session, and no human visual screenshot approval claimed. Release flag unchanged.

Earlier acceptance update: full CI 49300907397 backend/site and Android emulator passed; backend 168 passed/4 skipped (isolated PostgreSQL tests run separately), Item 3 PostgreSQL benchmark passed. At 40k rows first/repeat P95 ms: browse 39.28/19.60; deep offset 57.11/24.30; selective text 23.86/23.22; sparse AND 9.36/9.44; no-match 13.14/12.91. At 10k first/repeat P95 ms: browse 50.60/17.18; deep offset 47.86/18.87; selective text 22.84/21.34; sparse AND 5.67/5.22; no-match 3.91/3.88. Full pages use 41/21 SQL commands first/repeat; sparse, concurrent revision and retirement checks passed. These isolated timings do not prove live API performance. Keep existing index pending live measurement, with a provisional engineering target of service P95 <=100ms for the isolated 40k fixture, not an enforced timing test or production SLO. Android build/unit tests passed in same run, but schema verification failed because Room v10 schema JSON was missing, so lint was skipped. Full CI and physical-device acceptance still pending.

#### Stabilisation item 5 — Release readiness decision (2026-12-14)

See [release gate register and rollback procedure](nutrition-insights-release-readiness.md). **NO-GO for consumer enablement.** Checked latest available runs: backend/site/admin browser (49302206068) passed; native smoke failed on unavailable Compose `assertWidthIsAtMost`; replaced with supported unclipped bounds check (702081d). CI 49300907397 Android unit/build passed but Room v10 schema file absent; CI now regenerates from Room entities if missing, then runs unchanged migration comparison and captures schema artifact (9c430d7); release and local preflight perform schema verification after generation rather than before it. Verification of fixes pending. No fabricated schema. New LI-22 guard and regression tests enforce default false/debug true in CI, preflight and release prepare. Any future enablement requires a separately reviewed guard change with all acceptance evidence. This is a compile-time native display safeguard, not an API or remote kill switch. The repository Terms review date is 2026-12-13 and section 8 exists; live retrieval unsuccessful, current operator review and M11 lawyer approval not established. Do not edit review marker without human review. Phone/TalkBack and live performance are still pending; no release tag, deployment or feature enablement. Follow the documented forward hotfix/compatible backend rollback procedure; never blindly downgrade or restore data. Stabilisation implementation completed, acceptance not completed, LI-21 Built remains blocked.
