# 27 Shared food catalog

Status: Draft. Direction agreed in discussion on 2026-12-09; open points are in
[open-questions.md](open-questions.md) (SC-Q2 to SC-Q4). Nothing here is built until it is
Approved.

Ahaarly builds its own catalog of packaged products from what users scan in India. A
product enters the catalog once: the first user who scans an unknown barcode reads its
label with AI, checks the values, and the product data (not who logged it) goes to a
review queue. After it is approved, every later scan of that barcode answers at once,
without AI. Ahaarly uses no outside product database: not Open Food Facts, not on the
server and not on the phone. To cover common products early, the operator photographs
them through the same flow (SC-17).

When this spec is approved it replaces the "Catalog sourcing (draft)" section of
[18 Packaged food backend](18-packaged-food-backend.md) and governs where it overlaps
PB-01..PB-04, [19 Google sign-in](19-google-auth.md) GA-04, and
[20 Barcode lookup](20-barcode-lookup.md) BC-04..BC-06. The list of what it replaces is
at the end.

## Scope

In: packaged products with a barcode, contributing products read from a label photo or a
cited web page, a check that the label photo matches the scanned barcode, operator
seeding, a review queue in `/admin`, and an email allowlist for `/admin`.

Out: Open Food Facts and any other outside product database, scraping retailer sites, and
bulk web searches by barcode. Out for now: home-cooked dishes in the shared catalog
(SC-Q3) and health ratings (outlined under "Label insight, later").

## Sources

- SC-01 The shared catalog holds only product data read from the product itself (a photo
  of its label) or from a cited web page. Every row records its `source`: `label_photo`
  or `web_search`, and for `web_search` the page URL. It never holds data from an outside
  product database, AI values from memory, or gaps that AI filled. Why: an outside
  database brings its own licence and gaps, and AI guesses for a specific product are not
  reliable enough to give every user. *(test)*
- ~~SC-02~~ Removed 2026-12-09: no Open Food Facts lookup from the phone.
- ~~SC-03~~ Removed 2026-12-09: no Open Food Facts switch in Settings.
- SC-16 A saved food in My Foods records how its values were captured: `label_photo`,
  `web_search` (with its URL), `ai_estimate`, `manual`, or `unknown`. Only `label_photo`
  and `web_search` foods can be contributed (SC-07). Foods saved before this ships,
  including any from the current server lookup (PB-01), are `unknown` and are never
  contributed. Backup and restore keep the value (spec 09). *(test)*

## Scan flow

- SC-04 After a valid scan or typed barcode (BC-02), the app checks in this order and
  stops at the first match:
  1. My Foods on the phone (BC-03).
  2. The Ahaarly catalog: `GET /api/v1/catalog/products/{barcode}` (SC-14). A match
     opens the existing preview and portion sheets (BC-05) without any AI call.
  3. Nothing found: "Not in Ahaarly yet." Offer **Photograph the label** (SC-06),
     **Search the web** (SC-06) and **Enter manually**.
  Offline, or when the catalog returns `429` or `503`, the app says the Ahaarly catalog
  could not be reached and offers the same three actions plus **Try again**. *(test)*
- ~~SC-05~~ Removed 2026-12-09: there is no Open Food Facts match to prompt from.
- SC-06 **Label photo.** The existing label-photo flow (spec 13) reads the name, brand,
  pack size, nutrients per 100 g or 100 ml, serving size when printed, and the
  ingredients from the photo. I check them in the food editor before saving. The app also
  looks for a barcode in the label photo on the device (ML Kit, BC-02 formats) and
  records the result for the draft (SC-18).
  **Web search** is the fallback when I cannot photograph the label: Claude searches only
  after a miss in steps 1 and 2, the app says it is about to search, and with my own API
  key the search is billed to my key. A web result can be contributed only when it cites
  the page it came from (the brand's site or a retailer listing). Check how the current
  Anthropic SDK exposes web search before building this; do not rely on memory.

## Contribution

- SC-07 After I save a product from a label photo or a cited web result, and the Ahaarly
  catalog has no approved row for its barcode, the app sends a draft to
  `POST /api/v1/catalog/drafts` (signed-in session, as GA-03). The draft holds:
  - canonical barcode, name, brand, pack quantity
  - per-100 basis (`g` or `ml`) and nutrients per 100, keyed by `NutrientCatalog` keys
  - serving size, when printed
  - ingredients text, as printed
  - `source` (`label_photo` or `web_search`) and, for web, the source URL
  - for `label_photo`, whether the scanned barcode was also seen in the photo (SC-18)
  - app version
  It never holds the photo, how much I ate, when or which meal, or my notes. A failed send is retried in the background and dropped after
  seven days. *(test)*
- SC-08 Settings has a **Share new products with Ahaarly** switch. Proposed default: on,
  shown once with a short explanation the first time a product would be shared, and
  described in the privacy policy (SC-Q2). With it off, nothing is sent.
- SC-09 The server validates each draft before storing it: the GTIN check digit (PB-01),
  nutrient keys and ranges per 100 units matching the app's `NutrientCatalog` limits,
  energy roughly consistent with protein, carbohydrate and fat, text length limits, and an
  `https` URL for web sources. Invalid drafts return `400`. Each account can send a
  limited number of drafts a day (`429` above it). Drafts for the same barcode are grouped
  for review. *(test)*
- SC-10 Drafts are never returned to users. Only approved rows are served (SC-14).
  A draft keeps the submitting account's ID until it is reviewed (SC-Q1). The ID is used
  only for the daily limit (SC-09) and for blocking abuse. It is never shown in `/admin`,
  never exported, and never copied to an approved row or the audit log. Approving or
  rejecting a draft group removes the IDs from every draft in it. *(test)*
- SC-18 **Barcode match.** When the label photo shows a barcode that differs from the
  scanned one, the app says so and asks me to retake the photo or rescan. I can still log
  the food and save it to My Foods, but it is not contributed until the codes match.
  When no barcode is visible in the photo, the draft is sent marked `not_seen`, and the
  review queue shows that mark. Why: pairing one product's barcode with another
  product's label is the most likely way wrong data enters the catalog. *(test)*

## Admin and review

- SC-11 `/admin` stays behind Cloudflare Access with Google as the identity provider and an
  Allow policy for the operator's email only. The backend also reads the `email` claim
  from the validated Access token (`Cf-Access-Jwt-Assertion`) and returns `403` unless it
  matches `Admin:AllowedEmails` (configured on the VM, never in the repo). An empty or
  missing list denies everyone. This applies to every `/admin` route. *(test)*
- SC-12 `/admin` gains a review queue: drafts grouped by barcode, with every submitted
  version side by side, the source and its URL, and the barcode-match mark (SC-18). I can approve one version, edit it first,
  or reject the group with a reason. Write actions are `POST` requests that need the
  Access token and a same-origin `Origin` header, and every action is written to an audit
  log (who, when, which barcode, the action, and the values before and after). *(test)*
- SC-13 An approved product has one current row per barcode with a version number.
  Changing it creates a new version and keeps the history. Entries already logged and My
  Foods copies keep the values they were saved with. **Re-check catalog** (BC-03) shows
  the new version through the spec 13 comparison. *(test)*
- SC-14 `GET /api/v1/catalog/products/{barcode}` needs a signed-in session (`401`/`403` as
  GA-03), validates the barcode (`400`), and returns the current approved row: the SC-07
  fields, `source`, `version` and `updatedAt`. It returns `404` when there is no approved
  row. It makes no upstream call. *(test)*
- SC-15 `/admin` adds counts: drafts pending, approved products, and scan results by the
  step that answered (My Foods, Ahaarly catalog, none). Counts only, no barcodes
  linked to accounts. Trends and charts live in Grafana (OB-L5), not in `/admin`.

## Seeding

- SC-17 The operator seeds the catalog by scanning and photographing common products
  with the normal app flow (SC-04, SC-06), signed in with an account whose email is in
  `Admin:AllowedEmails`. The server recognises those drafts, exempts them from the daily
  limit (SC-09), and lets the review queue approve them in bulk. They still pass
  validation, and every bulk approval is written to the audit log. Nothing is scraped or
  imported. *(test)*

## Label insight, later

Status: idea for a later spec. The aim is that someone who scans a product understands
what is in it without reading the label.

- SC-L1 Flags such as "high sodium", "high added sugar", "contains palm oil" or "refined
  flour first", each shown with its reason. Plain flags come first; a single score maybe
  later.
- SC-L2 Fixed rules applied to the stored nutrients and ingredients decide the flags, not
  AI, so the same product always gets the same answer and the rules can be tested.
- SC-L3 Thresholds come from a named published standard chosen when this is specified
  (SC-Q4). Before choosing, check the Nutri-Score trademark terms and the current status
  of FSSAI's Indian Nutrition Rating. Wording is general information, not medical advice.
- SC-L4 This needs the ingredients text, another reason contributions are read from the
  label.

## What this replaces once approved

Kept in place until the code catches up, each marked with a pointer here:

- PB-01..PB-03: the server's Open Food Facts lookup, 30-day refresh and miss cache are
  removed, along with the Open Food Facts client and User-Agent. The server's `products`
  table holds Open Food Facts data, so it cannot seed the shared catalog. Drop it when
  SC-14 ships.
- PB-04 and GA-04: `/admin` is no longer read-only (SC-11, SC-12).
- The "Catalog sourcing (draft)" section of spec 18 (CS-O1..CS-O5).
- BC-04 and BC-06: the lookup order (SC-04) and the miss actions. BC-05: the Open Food
  Facts attribution and the stale-figures note go; nutrient mapping reads SC-14 fields.
- OB-L5: barcode results are counted by the SC-04 step, not by outside source.
- PL-Q11 (Open Food Facts request budget) and PL-Q17 (answered by SC-07, SC-08).
- RL-16, `site/privacy/index.html` and `PrivacyActivity`: remove the Open Food Facts
  lookup disclosure and describe product sharing (SC-08).
