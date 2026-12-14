# 34 Label insights

Status: Approved 2026-12-13 (LI-Q1..LI-Q5 answered with the proposed defaults; LI-01..09 and LI-15..17 Kotlin/.NET runners, shared vectors and catalog read API/MCP implemented (CI pending; LI-10..14 Android badges, details/methodology sheet, display preference and cross-screen integration implemented for debug builds; physical-device and TalkBack acceptance pending; LI-22 Terms page implemented, operator approval and live publication pending; release display disabled); LI-L1..LI-L2 remain Draft; LI-23..28 expansion approved 2026-12-14, planned; candidate thresholds and category rules gated by LI-Q6..08). Replaces the "Label insight, later"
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
  (supplementary), and the existing contains-trans-fat rule. Highly sweetened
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

### LI-24 — Rule sources and activation
Retain the UK voluntary front-of-pack LI-05/06 warning rules and existing
LI-07 thresholds until the next ruleset passes shared tests. Use FSSAI Schedule I
for nutrient-content strengths, not as an assertion that the pack legally
qualifies. The following per-100 routes are candidate entries for the next
ruleset; the complete claim conditions, category scope and units must be checked
against the current official schedule before activation.

| Candidate | Food / 100 g | Drink / 100 ml |
|---|---:|---:|
| Source of protein | >= 10% of reference RDA | >= 5% of reference RDA |
| Source of fibre | >= 3 g | >= 1.5 g |
| Low sugar | <= 5 g | <= 2.5 g |
| Low sodium | <= 120 mg | <= 120 mg |
| Low saturated fat | verify full Schedule I conditions | verify full Schedule I conditions |
| Sugar-free (later) | <= 0.5 g | <= 0.5 g |
| Low fat (later) | <= 3 g | <= 1.5 g |
| Low energy (later) | <= 40 kcal | <= 20 kcal |
| High vitamins/minerals (later) | >= 30% of applicable RDA | >= 15% of applicable RDA |

Existing high protein/fibre routes remain as in LI-07. The 50 g protein reference
is provisional (LI-Q2); verify a fixed, cited reference before adding new
RDA-dependent rules. A user's personalized protein goal must never change a
product's badge. Evaluate alternative per-energy/serving routes explicitly:
do not silently enable them or imply full equivalence with the statutory claim.
Compound rules (e.g. saturated-fat quantity plus energy share where applicable)
must satisfy every required predicate; missing predicates mean not checked.
Exclude supplements/special-purpose food claims until their separate standards
are reviewed.

References reviewed 2026-12-14:
- [FSSAI Advertising and Claims amendments](https://fssai.gov.in/food-law/regulations/amendments/advertising-claims)
  and [2022 Gazette amendment, Schedule I](https://www.fssai.gov.in/upload/notifications/2022/12/63998e33c2ad6Gazette_Notification_Amendment_14_12_2022.pdf).
- [UK voluntary front-of-pack guidance](https://www.gov.uk/government/publications/front-of-pack-nutrition-labelling-guidance).
- [WHO South-East Asia Nutrient Profile Model, 2026-11-25](https://www.who.int/publications/i/item/9789292800352):
  16 categories, policy-oriented classification. Evaluate its full tables,
  applicability and category mapping before adopting any thresholds. Publication
  existence/scope verified; full tables and complete FSSAI amendment PDF not
  accessible in this review. Do not invent missing cut-offs.

LI-Q6..08 record unresolved source and category decisions. The expansion is
approved as product direction; unverified new rules remain disabled. LI-20
requires a new ruleset ID for changed labels/thresholds, with cited source version
and golden vectors. *(test)*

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
Until a sourced exception matrix is approved, retain v1 warnings with context;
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
1. Finalize and cite rule matrix, source/RDA/category applicability and vectors;
   keep unresolved rules disabled.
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
