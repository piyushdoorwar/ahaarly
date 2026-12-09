# 27 Shared food catalog

Status: Draft. Direction agreed in discussion on 2026-12-09; open points are in
[open-questions.md](open-questions.md) (SC-Q2 to SC-Q4). Nothing here is built until it is
Approved.

Ahaarly builds its own catalog of packaged products from what users scan in India. A
product enters the catalog once: the first user who scans an unknown barcode reads its
label with AI, checks the values, and the product data (not who logged it) goes to a
review queue. After it is approved, every later scan of that barcode answers at once,
without AI. Open Food Facts stays useful, but only on the phone: the app looks products
up there directly and never sends anything from it to Ahaarly's server.

When this spec is approved it replaces the "Catalog sourcing (draft)" section of
[18 Packaged food backend](18-packaged-food-backend.md) and governs where it overlaps
PB-01..PB-04, [19 Google sign-in](19-google-auth.md) GA-04, and
[20 Barcode lookup](20-barcode-lookup.md) BC-04..BC-06. The list of what it replaces is
at the end.

## Scope

In: packaged products with a barcode, Open Food Facts lookups from the phone,
contributing products read from a label photo or a cited web page, a review queue in
`/admin`, and an email allowlist for `/admin`.

Out, for now: home-cooked dishes in the shared catalog (SC-Q3), contributing to Open Food
Facts, and health ratings (outlined under "Label insight, later").

## Sources and the licence boundary

- SC-01 The shared catalog holds only product data read from the product itself (a photo
  of its label) or from a cited web page. Every row records its `source`: `label_photo`
  or `web_search`, and for `web_search` the page URL. The catalog never holds data from
  Open Food Facts: not the name, brand, quantity, nutrients or ingredients, and not the
  link between a barcode and a product. It never holds AI values from memory or gaps that
  AI filled. Why: Open Food Facts is under ODbL, and copying one product at a time from
  every scan would rebuild their barcode-to-product mapping, making our catalog a derived
  database under share-alike. AI guesses for a specific product are not reliable enough
  to give every user. *(test)*
- SC-02 The app calls the Open Food Facts read API directly from the phone, without a key,
  with the Ahaarly User-Agent. The server does not proxy or cache it. A result is shown
  with ODbL attribution. I can log it and save it to my own My Foods, where it is marked
  `source = open_food_facts`. Missing fields can be filled by AI on the phone, marked as
  estimated. None of this is sent to Ahaarly's server, and a My Foods item whose source
  is Open Food Facts or an AI estimate is never offered as a contribution. *(test)*
- SC-03 Settings has a **Look up products on Open Food Facts** switch, on by default. The
  switch and the privacy policy say that Open Food Facts receives the barcode and the
  phone's IP address. With it off, the app skips that step.

## Scan flow

- SC-04 After a valid scan or typed barcode (BC-02), the app checks in this order and
  stops at the first match:
  1. My Foods on the phone (BC-03).
  2. The Ahaarly catalog: `GET /api/v1/catalog/products/{barcode}` (SC-14). A match
     opens the existing preview and portion sheets (BC-05) without any AI call.
  3. Open Food Facts from the phone (SC-02), when the switch is on.
  4. Nothing found: offer **Photograph the label**, **Search the web** (SC-06) and
     **Enter manually**.
  Offline, or when the catalog returns `429` or `503`, the app goes on to step 3 and
  then step 4 and says that the Ahaarly catalog could not be reached. *(test)*
- SC-05 After an Open Food Facts match, the sheet shows a quiet prompt: "Not in Ahaarly
  yet. Photograph the label to add it for everyone." It can be dismissed and does not
  block logging. It is not shown when contributions are off (SC-08).
- SC-06 **Label photo.** The existing label-photo flow (spec 13) reads the name, brand,
  pack size, nutrients per 100 g or 100 ml, serving size when printed, and the
  ingredients from the photo. I check them in the food editor before saving.
  **Web search** is the fallback when I cannot photograph the label: Claude searches only
  after a miss in steps 1 to 3, the app says it is about to search, and with my own API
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
  - app version
  It never holds the photo, how much I ate, when or which meal, my notes, or anything
  from Open Food Facts. A failed send is retried in the background and dropped after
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

## Admin and review

- SC-11 `/admin` stays behind Cloudflare Access with Google as the identity provider and an
  Allow policy for the operator's email only. The backend also reads the `email` claim
  from the validated Access token (`Cf-Access-Jwt-Assertion`) and returns `403` unless it
  matches `Admin:AllowedEmails` (configured on the VM, never in the repo). An empty or
  missing list denies everyone. This applies to every `/admin` route. *(test)*
- SC-12 `/admin` gains a review queue: drafts grouped by barcode, with every submitted
  version side by side, the source and its URL. I can approve one version, edit it first,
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
  step that answered (Ahaarly catalog, Open Food Facts, none). Counts only, no barcodes
  linked to accounts. Trends and charts live in Grafana (OB-L5), not in `/admin`.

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

- PB-01..PB-03: the server's Open Food Facts lookup, 30-day refresh and miss cache move to
  the phone (SC-02). The server's `products` table holds Open Food Facts data, so it
  cannot seed the shared catalog. Drop it when SC-02 ships.
- PB-04 and GA-04: `/admin` is no longer read-only (SC-11, SC-12).
- The "Catalog sourcing (draft)" section of spec 18 (CS-O1..CS-O5).
- BC-04 and BC-06: the lookup order (SC-04) and the miss actions.
- PL-Q11 (Open Food Facts request budget) and PL-Q17 (answered by SC-07, SC-08).
- RL-16, `site/privacy/index.html` and `PrivacyActivity`: Open Food Facts lookups from the
  phone (SC-03) and product sharing (SC-08).
