# 27 Shared food catalog

Status: Approved 2026-12-09. Operator catalog management, MCP, server draft intake
and the reviewed barcode lookup are built. My Foods can share a reviewed barcode
label-photo draft, with on-device barcode matching and background retry. Cited web
search and barcode nudges are built (SC-07/LK-24/26 confirmation feedback implemented; CI/device/browser acceptance pending), and so is automatic capture and sharing from
[31 Packaged food capture](31-packaged-food-capture.md) (PK-17 to PK-20), which changes
SC-06, SC-07, SC-08 and SC-19. On-device text reading (spec 28) is built in My Foods;
its products are not shared until the LR-10 calibration is done. My Foods provenance and the allowlisted seeding loop are
implemented with the existing label-photo reader. "Label insight, later" stays an idea
for a separate spec. See [open questions](open-questions.md) (SC-Q3 and SC-Q4).

Ahaarly builds its own catalog of packaged products from what users scan in India. A
product enters the catalog once: the first user who scans an unknown barcode reads its
label with AI, checks the values, and the product data (not who logged it) goes to a
review queue. After it is approved, every later scan of that barcode answers at once,
without AI. Ahaarly uses no third-party product source for now: no outside database or
lookup API, on the server or on the phone. The barcode is the key, so the app nudges me
to scan it whenever I log a packaged food (SC-19). To cover common products early, the
operator and invited seeders photograph them in a fast seeding mode (SC-17).

This spec replaces the "Catalog sourcing (draft)" section of
[18 Packaged food backend](18-packaged-food-backend.md) and governs where it overlaps
PB-01..PB-04, [19 Google sign-in](19-google-auth.md) GA-04, and
[20 Barcode lookup](20-barcode-lookup.md) BC-04..BC-06. The list of what it replaces is
at the end.

## Scope

In: packaged products sold in India with a barcode, catalog management in `/admin` and
through an operator MCP server, capturing them from a photo of the
back of the pack, nudges to scan the barcode, contributing products read from a label
photo or a cited web page, a check that the label photo matches the scanned barcode,
seeding, a review queue in `/admin`, and an email allowlist for `/admin`.

Out: Open Food Facts and any other third-party product database or lookup API, and
automated collection (scraping) from retailer or delivery apps and sites such as Amazon,
Blinkit or Swiggy Instamart. Why: their terms forbid it, their pages rarely show the
barcode, and their photos may show an older label. Out for now: home-cooked dishes in the
shared catalog (SC-Q3) and health ratings (outlined under "Label insight, later").

Possible future sources, each only with written terms that allow storing and serving the
data: GS1 India DataKart (the register of Indian `890` barcodes) and bulk files from
brands. FSSAI publishes no product or nutrition data; its FoSCoS register covers food
businesses only.

## Sources

- SC-01 The shared catalog holds only product data read from the product itself (a photo
  of its label) or from a cited web page. Every row records its `source`: `label_photo`
  or `web_search`, and for `web_search` the page URL. A `label_photo` row may also carry an
  optional **source link** to a cited page for the same product (AV-23); the link is a
  reference and never changes `source`. It never holds data from an outside
  product database, AI values from memory, or gaps that AI filled. Why: an outside
  database brings its own licence and gaps, and AI guesses for a specific product are not
  reliable enough to give every user. *(test)*
- ~~SC-02~~ Removed 2026-12-09: no Open Food Facts lookup from the phone.
- ~~SC-03~~ Removed 2026-12-09: no Open Food Facts switch in Settings.
- SC-16 A saved food in My Foods records how its values were captured: `label_photo`,
  `web_search` (with its URL), `ai_estimate`, `manual`, or `unknown`. Only `label_photo`
  and `web_search` foods can be contributed (SC-07). Foods saved before this ships,
  including any from the current server lookup (PB-01), are `unknown` and are never
  contributed. Backup and restore keep the value (spec 09). Confirming a label draft
  retains its capture source. A manual change to a saved product's identity or nutrition
  records manual provenance. Alias and equivalent-weight edits keep the original
  provenance. Approved catalog copies retain the cited source. *(test)*

## Scan flow

- SC-04 After a valid scan or typed barcode (BC-02), the app checks in this order and
  stops at the first match:
  1. My Foods on the phone (BC-03).
  2. The Ahaarly catalog: `GET /api/v1/catalog/products/{barcode}` (SC-14). A match
     opens the existing preview and portion sheets (BC-05) without any AI call.
  3. Nothing found: "Not in Ahaarly yet." Offer **Photograph the label** (SC-06),
     **Search the web** (SC-06) and **Enter manually**.
  Offline, or when the catalog returns `503`, the app says the Ahaarly catalog could not
  be reached; on `429` it says when to try again (PB-10). Both offer the same three
  actions plus **Try again**. *(test)*
- ~~SC-05~~ Removed 2026-12-09: there is no Open Food Facts match to prompt from.
- SC-06 **Label photo, back of the pack first.** After a miss the app asks for one photo
  of the back of the pack, where Indian labels print the nutrition table, ingredients,
  brand, manufacturer, FSSAI licence number and net quantity. The existing label-photo
  flow (spec 13) reads from it the name, brand, pack size, nutrients per 100 g or 100 ml,
  serving size when printed, ingredients, and the 14-digit FSSAI licence number. Only
  when no clear product name is found does the app ask for one photo of the front, or let
  me type the name. I check the values in the food editor before saving. The label is
  read on the phone first, with Claude as the fallback ([28 Label reading](28-label-reading.md)). The app also
  looks for a barcode in the label photo on the device (ML Kit, BC-02 formats) and
  records the result for the draft (SC-18).
  **Web search** is the fallback when I cannot photograph the label: Claude searches only
  after a miss in steps 1 and 2, the app says it is about to search, and the search costs
  credits (spec 24). A web result can be contributed only when it cites
  the page it came from (the brand's site or a retailer listing). Check how the current
  Anthropic SDK exposes web search before building this; do not rely on memory.
  Use a separate single-request search with `web_search_20250305` (max 3 uses),
  verified in anthropic-java 3.17.0. Send only the scanned GTIN and product research
  instructions, not the chat, photos or personal history. Require a successful
  search result, a cited HTTPS product page and barcode evidence from that page;
  no match, unsupported model, paused/error response or missing required nutrient
  leaves the manual and photo paths available. Display the citation and ask the
  user to verify it. Do not contribute changed identity/nutrition values as web
  provenance. Web results are queued only after an explicit Save and share and a
  confirmed catalog miss (retry checks for an approved row before contribution); label
  products are shared automatically (PK-17).

## Contribution

- SC-07 After I save a product from a label photo or a cited web result, and the Ahaarly
  catalog has no approved row for its barcode, the app sends a draft to
  `POST /api/v1/catalog/drafts` (signed-in session, as GA-03). The draft holds:
  - canonical barcode, name, brand, pack quantity
  - per-100 basis (`g` or `ml`) and nutrients per 100, keyed by `NutrientCatalog` keys
  - serving size, when printed
  - ingredients text, as printed
  - FSSAI licence number, when printed (for checking the manufacturer on FoSCoS by hand
    during review)
  - `source` (`label_photo` or `web_search`) and, for web, the source URL. The server also
    accepts an optional HTTPS source link on a `label_photo` draft (same validation as the
    web URL); the Android app does not send one, and operators add it in review (AV-23)
  - for `label_photo`, whether the scanned barcode was also seen in the photo (SC-18), and
    how the label was read (`ocr_rules`, `claude_text` or `claude_image`, LR-10)
  - app version
  It never holds the photo, how much I ate, when or which meal, or my notes. A failed
  send is retried in the background and dropped after seven days. A product read from
  its label in the food chat or My Foods is sent automatically once its capture is
  complete to share, with no question per item (spec 31, PK-17); the draft also
  records `capture` (`chat`, `my_foods` or `seeding`). Repeating an identical pending
  submission from the same account returns its existing draft.
  *(test)*
- SC-08 Settings has a **Share new products with Ahaarly** switch, on by default (SC-Q2),
  with the subtitle in PK-19. **There is no first-share note and no question** (operator
  decision 2026-12-20: the aim is more shared drafts, and a user who does not want it turns
  the switch off in Settings). Every eligible save is queued and sent while the switch is on
  and the user is signed in; none is held or dropped (PK-18). The privacy policy describes it
  (PK-20), and each saved product's receipt says "Shared with Ahaarly". With the switch off,
  nothing is sent. *(test)*
- SC-09 The server validates each draft before storing it: the GTIN check digit (PB-01),
  nutrient keys and ranges per 100 units matching the app's `NutrientCatalog` limits,
  and energy within the greater of 25 kcal or 25% of the 4/4/9 kcal estimate. Energy,
  protein, carbohydrate and fat are required. For web sources a public `https` URL is
  required. Invalid drafts return `400`. The default limit is 20 drafts per UTC day
  (`429` above it), configurable on the server. The quota stores an aggregate per
  account and day so reviewing a draft cannot reset it. Drafts for the same barcode
  are grouped for review. *(test)*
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

## Barcode nudges

- SC-19 The app asks for the barcode whenever a packaged food is logged without one. It
  never asks when the barcode was already found in a photo of the same turn or scanned
  (PK-04, PK-12):
  - After a label photo in chat or My Foods, the review card offers **Scan barcode** so
    the product can be found next time and shared (SC-07).
  - A My Foods item captured from a label photo without a barcode shows **Add barcode**
    on its detail page.
  - The nudge is a single, dismissable line. It never blocks logging or saving, and a
    dismissed nudge is not shown again for that food. Use the normalized name, brand
  and pack size as the local product identity; distinct variants remain independent.
  In Day Chat, an item with a valid `label` block (PK-06) is label-read; other
  branded packaged entries with a pack size are eligible but never treated as
  verified label data. Scan attaches a
  code to a separate editable My Foods draft, never changes the logged amount or
  nutrients. Existing saved-food details can attach a code without an AI call.
  Share only through the existing SC-07 review and SC-18 barcode match checks;
  require a fresh label if the original label evidence cannot be identified. *(test)*

## Admin and review

- SC-11 `/admin` stays behind Cloudflare Access with Cloudflare's own identity provider
  (sign-in with the operator's Cloudflare account, restricted to account members; changed
  from Google 2026-12-16, see `decisions.md`) and an Allow policy for the operator's
  emails only. The backend also reads the `email` claim
  from the validated Access token (`Cf-Access-Jwt-Assertion`) and returns `403` unless it
  matches `Admin:AllowedEmails` (a GitHub secret the API deploy delivers to the VM, PB-07;
  never in the repo). An empty or
  missing list denies everyone. This applies to every `/admin` route. *(test)*
- SC-12 `/admin` gains a review queue: drafts grouped by barcode, with every submitted
  version side by side, the source and its URL, and the barcode-match mark (SC-18). I can approve one version, edit it first,
  or reject the group with a reason. The operator can also create a draft from
  **Review queue**, save edits without publishing, and delete a single draft with
  confirmation and a reason. Editing replaces the pending draft with a new revision
  ID. A stale approval or edit fails and leaves the latest revision pending. Deleting
  a draft clears its submitting account ID and keeps its audit record. The draft and
  approved tables use the same product fields. Drafts also record provenance, review
  state, and the approved version they were based on. Write actions are `POST` requests that need the
  Access token and a same-origin `Origin` header, and every action is written to an audit
  log (who, when, which barcode, the action, and the values before and after). *(test)*
- SC-13 An approved product has one current row in `catalog.products`, keyed by its own
  UUIDv7 `Id`, with a unique barcode and a version number (PB-13, PB-14).
  Changing it creates a new version and keeps the history. Entries already logged and My
  Foods copies keep the values they were saved with. **Re-check catalog** (BC-03) shows
  the new version through the spec 13 comparison. *(test)*
- SC-14 `GET /api/v1/catalog/products/{barcode}` needs a signed-in session (`401`/`403` as
  GA-03), validates the barcode (`400`), and returns the current approved row: the SC-07
  fields, `source`, the source link when it has one (`sourceUrl`, additive), `version` and
  `updatedAt`. It returns `404` when there is no approved
  row. It makes no upstream call. The legacy `/api/v1/products/{barcode}` route returns
  a miss for valid signed-in requests so a pre-upgrade app cannot display the new data
  with its hardcoded Open Food Facts attribution. **Limited (2026-12-20, SEC-01):** per account
  **600 lookups a day** (IST day) and **30 a minute**, counting every valid-barcode lookup
  including `404`s; over either is `429` with `Retry-After`. Before this change the route had no
  limit, so any signed-in account could enumerate the catalog by barcode. A normal day of
  scans is a handful. Counts only are stored (SC-29 style). *(test)*
- SC-15 `/admin` adds counts: drafts pending, approved products, and scan results by the
  step that answered (My Foods, Ahaarly catalog, none). Counts only, no barcodes
  linked to accounts. Trends and charts live in Grafana (OB-L5), not in `/admin`.


- SC-12a Review queue discoverability (approved): server-side search across pending
  product name, brand and barcode; source (Android, MCP, admin) and action filters
  combine with search before grouped pagination. Show the latest matching product
  name, brand and submission origin per barcode, matching draft count and time;
  the detail page still exposes all pending versions. Bulk selection is limited to
  matching drafts the operator is already authorized to approve. Keep query/filter
  values across pages and provide a clear/reset action and filtered empty state.
  Overview exposes direct search to review or approved catalog, and clickable
  pending counts by submission source. Anonymous aggregate lookup metrics remain
  aggregates; do not create per-user or per-barcode scan histories. *(test)*

- SC-12b / PK-17/18 My Foods catalog delivery reliability (approved): commit the
  eligible, explicitly consented product-only submission receipt in the same Room
  transaction as the reviewed local food save. Recover pending receipts independently
  of the editor on app startup; network retries are bounded by the existing seven-day
  expiry and server idempotency. A local save is not a server acknowledgment.
  Show pending, submitted for review, already listed, not shared, and actionable
  failure status on the saved food detail. No private photos, chat or account ID in
  the submission document. Bind work to the original local account and exact receipt;
  opt-out, deletion, changed product and restore invalidate pending work. Never
  import delivery receipts from backups. For existing saved label-derived products,
  offer an explicit review/confirmation of printed product values before sharing;
  no automatic retroactive sharing, invented reader or barcode-photo match, or
  promotion of estimates/manual values. The reviewed saved-label request uses
  `source=label_photo`, `barcodeMatch=not_seen`, no capture channel and a nullable
  historical reader. The draft endpoint accepts that combination; fresh capture
  channels still require the actual reader, and a claimed match without a reader
  or any mismatch is rejected. All other product validation, lookup, daily quota,
  and pending-only review requirements remain unchanged. Validation logs record
  code-owned field identifiers and a request trace identifier only, not product
  values, account identifiers or request bodies. *(test)*

- SC-12c AI-assisted review (Draft): an allowlisted operator can check a pending draft
  with Claude using their own stored key, see sanity flags and apply only values from
  cited pages as a new draft revision, and may save the cited page as the draft's source
  link even for a `label_photo` draft (AV-23). SC-01's `source` rule is unchanged. See
  [35 AI-assisted catalog review](35-admin-ai-review.md).

## Seeding

Target: the first 1,000 to 2,000 barcodes, starting with the most-bought categories
(biscuits, namkeen, noodles, dairy, beverages, atta and ready mixes). Each pack size has
its own barcode, so variants count separately. Measure the AI cost on the first 50 before
going further.

- SC-17 **Seeding mode.** Accounts whose email is in `Admin:AllowedEmails` or
  `Catalog:SeederEmails` (configured on the VM, never in the repo) get **Look up barcode**
  and **Add to catalog** under the My Foods **Barcode** icon. With an unfinished food draft,
  **Add to catalog** is disabled. Other accounts open lookup directly from **Barcode**.
  Seeding loops: scan the barcode, photograph the back (and the front if asked,
  SC-06), check the values, next. It skips the portion sheet and logging, and does not
  save to My Foods. Barcodes already approved in the catalog are reported and skipped.
  The signed-in capabilities endpoint reports seeder access. Seed submission uses
  the draft endpoint and returns to the scanner after acceptance. Failed submissions
  keep the editor open for retry.
  Drafts from these accounts are exempt from the daily limit (SC-09). The operator's own
  drafts can be approved in bulk; invited seeders' drafts go through normal review. All
  drafts still pass validation, and every approval is written to the audit log.
  *(test)*
- SC-20 **Where seed data comes from.** Physical packs in a store or at home come first:
  the label is current and the barcode is certain. A retailer product page may be used
  by hand, never by script, only when one of its photos clearly shows the back of the
  pack with the barcode, which the seeder scans from the screen. Such an entry is a
  `web_search` source with the page URL, its values are typed or read by AI from the
  page, and no image from the page is stored. A later label photo from a user can
  replace it in review.

## Catalog management in `/admin`

- SC-21 **Product list.** `/admin/catalog` lists approved products, 50 per page, newest
  change first, with barcode, name, brand, pack quantity, kcal per 100, source, version
  and last change. A search box matches an exact or partial barcode, or name and brand
  (case and accent ignored, partial words). Paging keeps the search. Retired products are
  hidden unless **Show retired** is ticked. Same allowlist and write rules as SC-11 and
  SC-12. *(test)*
- SC-22 **Add and edit.** A form with every SC-07 field: barcode (GTIN check and canonical
  form, PB-01), name, brand, pack quantity, per-100 basis, nutrients by `NutrientCatalog`
  key with their units, serving size, ingredients, FSSAI licence number, `source`
  (`label_photo` or `web_search`) and the source link: required for web, optional for
  `label_photo` (AV-23). It passes the same validation as
  drafts (SC-09) and shows each error beside its field. Adding a barcode that already
  exists opens that product instead. Saving an edit creates a new version (SC-13) and asks
  for a short reason. Every save goes to the audit log. *(test)*
- SC-23 **Retire, not delete.** **Retire** (with confirmation and a reason) hides a product
  from lookups (SC-14 then returns `404`) but keeps its versions and audit history, and
  **Restore** brings it back. Permanent deletion is only for a product added by mistake
  that was never served, and needs a second confirmation. A product is retired before
  it can be permanently deleted. Public lookups atomically mark it as served. The audit
  log keeps the deletion record. *(test)*

## Catalog MCP server

The operator can also manage the catalog from an AI chat app of their choice (reading a
label photo there, within that app's own allowance) through an MCP server, so adding
products in bulk costs no Ahaarly AI tokens.

- SC-24 A remote MCP server at `https://ahaarly.com/admin/mcp`, behind the same
  Cloudflare Access application and email allowlist as `/admin` (SC-11). Chat apps
  connect through [Cloudflare Access Managed OAuth](https://developers.cloudflare.com/cloudflare-one/access-controls/applications/http-apps/managed-oauth/).
  The origin validates the Access assertion on every request. An MCP service token may
  be mapped by its signed client ID to an allowlisted operator. *(test: requests without a valid Access token or
  with an email outside the allowlist get `403`)*
- SC-25 Tools, with hand-written JSON schemas:
  - `search_products(query, page)`: as SC-21, 50 per page, with a next page marker.
  - `get_product(barcode)`: the current version, or not found.
  - `add_product(...)`: the SC-22 fields, `source` required.
  - `update_product(barcode, changes, reason)`: only the fields to change.
  - `retire_product(barcode, reason)`.
  - `list_drafts(barcode?, page?)` and `get_draft(draft_id)`: pending product data,
    the action and base version, and the draft ID. Submitting accounts are omitted.
  - `update_draft(draft_id, changes, reason)` and `delete_draft(draft_id, reason)`:
    revise any pending draft for review and withdraw the operator's own MCP drafts.
    `add_product` creates a new draft.
  - `approve_draft(draft_id, reason?)`: publish the exact pending revision the operator
    reviewed. For a correction, call `update_draft` first, then review and approve its
    returned ID. Android and MCP submissions only create drafts. Direct publication is
    available in the admin browser.
  Errors come back as the SC-09 field reasons, written for the AI to correct and retry.
  The tools take product fields only; no photo is uploaded to Ahaarly.
- SC-26 **Draft submission and approval are separate.** Android submits at
  `POST /api/v1/catalog/drafts`. The site approves at
  `POST /admin/review/{barcode}/approve/{draftId}`. MCP clients call the distinct
  `approve_draft` tool through `/admin/mcp`. The site and MCP use the same atomic
  approval and audit rules. **MCP product writes land as operator drafts.** `add_product` and `update_product` create
  drafts marked `via_mcp` in the review queue (SC-12), shown with a diff against the
  current version, and the operator approves them one by one or in bulk (SC-17). Why: an
  AI reading a label can misread a digit, and one look before going live is cheaper than
  serving a wrong value to every user. `retire_product` also waits for approval. Reads
  are immediate. Every tool call is in the audit log with `via_mcp`. Approval requires
  that the current version still matches the version the proposal was based on. A bulk
  approval is atomic. *(test)*
- SC-27 The source rules still apply (SC-01): a product added through MCP is
  `label_photo` when read from a pack the operator photographed, or `web_search` with the
  page URL. Data from Open Food Facts or any other product database is never added, by
  any route.

## Catalog search for chat (approved 2026-12-20, not built)

The food chat can search the approved catalog by name (LT-07, LT-08). The endpoint is for
that and must not become a way to copy the catalog. Note 2026-12-22: the path named below is
already used by the nutrition discovery search ([34](34-label-insights.md)); see FS-Q1 and
FS-Q2 in [open questions](open-questions.md) before building.

- SC-28 **`POST /api/v1/catalog/search`.** A signed-in session on an active account (`401`/`403`
  as GA-03), JSON body `{"query": "..."}` (a POST so the food name stays out of URLs and
  access logs). It searches approved, non-retired rows only (SC-10, SC-23) by name and brand,
  partial words and accents ignored (the SC-12a/SC-21 matching). It needs a query: after
  normalising, at least **3 letters or digits** and at most 80 characters, wildcard
  characters (`%`, `_`, `*`, `\`) removed. Anything shorter, empty or wildcard-only is `400`
  `query_too_short`. It returns at most **10** rows ranked by relevance, with **no offset,
  cursor, page or sort parameter** (such fields are refused with `400`), and only: barcode,
  name, brand, pack quantity, per-100 basis, kcal, protein, carbohydrate, fat and
  `version`. Ingredients, FSSAI number, source URL, nutrients beyond those four and
  audit data are never in the result; the full row stays behind SC-14 by exact barcode.
  *(test: empty, one-letter, `%%`, 80+ character and paging-parameter cases; result shape)*
- SC-29 **Limits.** Per account **60 searches a day** (IST day, as HA-11) and **10 a minute**;
  over either is `429` with `Retry-After`. Only accepted searches count, not `400`s. At 10
  rows a search an account can reach at most 600 rows a day, which is
  slower than the exact-barcode lookups SC-14 allows (600 a day, SEC-01), so search adds no
  faster way out. The server stores counts only (searches,
  hits, rejections, limit hits) for the limits and telemetry, never the query text, and
  never lists or exports catalog rows from this route. The route makes no upstream call.
  *(test: limits, no query text in logs, telemetry or audit)*
- SC-30 **Architecture and Terms impact (ARCH-01).** A new phone-to-API data flow reading
  `catalog.products` (and a small per-account counter), plus the proxy allowlist change
  (spec 24 HA-11). The platform diagram, its README text and the Mermaid reference gain the
  flow in the implementation change. Terms: none beyond LT-13's Privacy Policy sentence.
  Nothing here changes what the catalog holds (SC-01) or who can edit it.

- SC-31 **The server never fetches a contributed URL.** A source URL (SC-07, SC-22, AV-23),
  a cited page or any URL in a draft is stored and shown as a link only. No server route, worker
  or admin action fetches, resolves, previews or screenshots it, so a contributed URL cannot
  make the server request an internal address (SEC-04). Links render escaped with
  `target="_blank"` and `rel="noopener noreferrer"` in `/admin`, and only HTTPS URLs that pass
  SC-09 are stored. *(test: no HTTP client is constructed from a draft URL; the escaping
  and rel tests)*

## Catalog discovery learning (planned)

RSI-06, RSI-08 and RSI-15 ([spec 33](33-ai-continuous-improvement.md)): use aggregate miss/source signals and synthetic lookup cases to propose better resolution/verification/gap-question workflows. Learning events contain no barcode, name or label content. OB-L5 operator catalog sourcing remains within its existing approved scope; no automatic copying into learning. Never infer GTIN, ingredients or nutrients, circumvent LR-10 or publish from a learning candidate; SC provenance/review/draft approval remain authoritative.

## Label insight, later

Moved to [34 Label insights](34-label-insights.md) on 2026-12-13. SC-L1 (nutrient flags)
and SC-L2 (fixed rules, not AI) are LI-01..LI-18, SC-L3 (the standard, SC-Q4) is set out
under "Why these thresholds", and SC-L4 (ingredient flags) is LI-L1.

## What this replaces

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

## Button microinteraction integration (planned)

WS-10 (spec 29) and LK-26..32 (spec 30): operator action feedback reflects committed draft or approved revision separately; maintain existing confirmation, reason, stale revision, authorization and audit contracts. Explain unavailable approve/delete/add actions and preserve field errors/input; support explicit permitted identifier copying with truthful local feedback. No gesture-only destructive action, no optimistic approval, no new persistent clipboard logging.

SC-07 / LK-24/26 web confirmation slice: name the local save or save-before-share operation on the existing confirmation, lock repeated activation and Back while saving, explain unavailable sharing and source-opening failure, and retain errors for retry. Local save, explicit contribution consent, provenance and catalog worker contracts are unchanged. Preview uses an invented cited result and simulated local storage failure; no provider calls or actual contribution. Unit and preview regressions added; CI/device/browser acceptance pending. No architecture or Terms change.

SC-08 / PK-18 / LK-25/26 preview parity (the notice described here was removed on 2026-12-20, PK-18): show the one-time OK/Turn off notice for eligible label saves; later eligible saves proceed automatically. Turn off saves locally and disables sharing in the fixture. Operator seeding keeps its own confirmation. Pending actions lock all controls, failed local saves or seed submissions retain the exact review for retry, and a failed catalog queue after a local commit reports the committed local outcome separately. Back retains editor input. Synthetic browser storage only; no real submission or preference changes outside the preview. Android persistence, consent and server contracts unchanged. Preview regression tests added; CI and browser acceptance pending. No architecture or Terms change.
