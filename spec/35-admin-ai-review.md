# 35 AI-assisted catalog review in `/admin`

Status: AV-23 (source link for label-photo drafts) added 2026-12-20 and built the same day in the backend and admin at the operator's request. The applied link is recorded in the audit reason and the Applied count; no new column.
Approved 2026-12-15 (Piyush asked for it to be built). AV-01..AV-22 implemented
on main 2026-12-15 (CI passed per commit; live Anthropic check, the production
`AHAARLY_ADMIN_AI_KEY_ENCRYPTION_KEY` secret and Terms review before the tag pending). Extends the review queue of
[27 Shared food catalog](27-shared-food-catalog.md) (SC-11, SC-12, SC-12a) and keeps its
source rule (SC-01) unchanged. AV-Q1..AV-Q4 were answered on 2026-12-15 with the
proposed defaults ([open questions](open-questions.md)).

Drafts reach the review queue without the label photo (SC-07 never sends it), so the
operator often reviews numbers they cannot see. Some drafts are also incomplete:
cholesterol, sugars or sodium may be missing because the reader missed them or the
contributor typed only the main values. This spec gives an allowlisted operator a
**Check with AI** action on a pending draft. Claude, using that operator's own Anthropic
API key, does three things:

1. **Sanity check.** It flags values that look wrong: impossible combinations, energy that
   does not match the macros, a unit slip (per serving entered as per 100 g), a name or
   brand that does not fit the ingredients.
2. **Fill gaps from cited pages.** It searches the web for the same product and proposes a
   value for a missing field only when a cited HTTPS page shows it.
3. **Cross-check.** Where a cited page shows a value that differs from the draft, it says
   so.

4. **Source link.** When it finds a page that is the same product, it proposes that page
   as the draft's source link (AV-23), so a product read from a label photo can still
   point to where it was cross-checked.

Claude only suggests. The operator accepts or ignores each suggestion, and the draft
then goes through the normal SC-12 edit and approval path. Nothing is approved
automatically.

## Scope

Hosted AI (spec 24, Approved 2026-12-16) adds a separate production Anthropic key for user
requests (HA-30). Operator checks keep using each operator's own key as specified here and
never charge user credits; whether checks may use the hosted key later is a separate
decision.

In: storing one Anthropic API key per allowlisted operator on the server, a per-draft AI
check from the draft detail page, per-field suggestions with citations, applying the
selected suggestions and source link as a new draft revision, field-level source records for the values
that came from a cited page, cost display and a daily cap, and audit entries.

Out: AI checks for Android users, and for invited seeders (`Catalog:SeederEmails`) who are
not on `Admin:AllowedEmails` (AV-Q4);
running checks automatically when a draft arrives; checks on approved products (later, as an
operator action that creates a draft through SC-26, AV-Q3); MCP tools for the check (MCP clients bring their own AI, SC-24);
using values Claude knows without a cited page (SC-01, decision below); uploading
photos; any third-party product database or scraping (SC-01, SC-20).

## Operator API key

- AV-01 **One key per operator, stored encrypted.** `/admin/settings/ai` lets an operator
  whose Access email is in `Admin:AllowedEmails` (SC-11) save, replace or remove their own
  Anthropic API key. The key is stored in PostgreSQL only as AES-256-GCM ciphertext,
  keyed by the operator's normalised Access email. The encryption key comes from a
  `AdminAi:KeyEncryptionKey` secret delivered to the VM by the API deploy (as
  `Admin:AllowedEmails`, PB-07) and is never in the repo or the database. With no
  encryption key configured, the AI settings page and every AI check return
  "AI checks are not configured" and nothing is stored. *(test)*
- AV-02 **Never shown again.** After saving, the page shows only that a key is set, when it
  was set, and when it was last used. It never returns the key or any part of it, in
  HTML, JSON, error text, logs, audit entries, telemetry, exports or backups. The key
  is never put in a URL. The audit log records "key set", "key replaced" or "key
  removed" with the operator and time only. *(test: no response body, log line or
  audit row contains the key or its suffix)*
- AV-03 **Checked before saving.** Saving a key makes one inexpensive authenticated call
  to Anthropic (the models list, checked against current Anthropic API documentation
  when built). `401` from Anthropic rejects the key without storing it. A network
  failure stores nothing and asks the operator to try again. *(test)*
- AV-04 **Own key, own access.** An operator's check always uses that operator's own key.
  One operator can never use, see or replace another operator's key. Removing an email
  from `Admin:AllowedEmails` blocks its key immediately (SC-11 runs first). The stored
  ciphertext is deleted on the next start of the API, so an operator removed from the
  list does not leave a key behind. *(test)*
- AV-05 **Model.** The settings page offers the models returned by the models list call
  for that key. The default model is set in server configuration (`AdminAi:DefaultModel`),
  never hard-coded from memory. The model must support the web search server tool;
  if it does not, the check is refused with that reason.

## Running a check

- AV-06 **Where.** The draft detail page in **Review queue** (SC-12) shows **Check with AI**
  on each pending draft version, pinned at the top of the assessment pane of the review
  workbench ([29](29-site-refresh.md) WS-14f-5). With no key saved, the button is disabled and links to
  `/admin/settings/ai`. The queue list (SC-12a) shows a small state per draft: not
  checked, checked (with the number of flags and suggestions), stale, or failed. A
  **Next unchecked** link moves through the filtered queue one draft at a time.
- AV-07 **What is sent.** The check sends only the draft's product fields (SC-07: barcode,
  name, brand, pack quantity, per-100 basis, nutrients, serving size, ingredients, FSSAI
  licence number, `source`, source URL, barcode-match mark, reader). It never sends the
  submitting account ID, the operator's email, review history, other drafts or anything
  personal. *(test: the request builder output contains only those fields)*
- AV-08 **Request shape.** One Messages API request with the web search server tool
  (maximum uses set in configuration, default 5) and one hand-written JSON tool,
  `submit_review`, that Claude must call once to return its result. No other tools. The
  current Anthropic .NET SDK, or the plain HTTP API if the SDK does not support the
  server tool, is checked against official release pages before it is added (CLAUDE.md
  versions rule). The prompt lists the allowed nutrient keys, units and per-100 limits from
  the server's copy of `NutrientCatalog` (SC-09); no other nutrient list is written into
  the prompt. *(test: schema snapshot and request builder test)*
- AV-09 **What comes back.** `submit_review` returns:
  - `flags`: each with a field key (or `product`), a severity (`error`, `warning`,
    `info`) and a short reason, for example "energy is 40% above the 4/4/9 estimate" or
    "sodium looks like mg entered as g".
  - `suggestions`: each with a field key, a proposed value per 100 in the catalog unit,
    the kind (`fill` for a missing field, `differs` for a value that a page shows
    differently), the cited HTTPS URL, the exact text quoted from that page, the basis
    printed on the page (per 100 g, per 100 ml or per serving with its size), and whether
    the page shows the same barcode.
  - `identity`: whether the cited pages are the same product (brand, name, variant and
    pack size), with a short reason.
  - `reference`: the single cited HTTPS URL that best shows the same product, or none
    (AV-23). It needs no value suggestion: a page that only confirms the product still
    qualifies.
  The server validates the result before showing it. Suggestions without a URL that the
  web search actually returned (a `reference` is held to the same URL rule, and needs no
  quote), without a quote, with an unknown key, or outside the
  SC-09 limits are dropped and counted. A value printed only per serving is accepted when
  the same page prints the serving size; the server, not Claude, converts it to per 100
  and shows the conversion (AV-Q1). *(test)*
- AV-10 **The server's own checks run too.** Before calling Claude, the server runs the
  fixed checks it already has (SC-09 ranges and the energy rule), plus the per-100
  consistency rules: sugars no more than carbohydrate, saturated fat no more than total
  fat, sodium and salt consistent. Their results are shown as flags with the source
  "rule" so the operator can tell them from Claude's. These rules also run with no key.
  *(test)*
- AV-11 **Tied to a revision.** A check belongs to the exact draft revision it read
  (SC-12 revision ID). If the draft is edited, deleted, approved or rejected, the check is
  shown as stale and cannot be applied. Running a check again on the same revision
  replaces the shown result; earlier results stay in the audit log. *(test)*
- AV-12 **Failures.** Timeouts, Anthropic errors, an exhausted key, a refused or paused
  response, or a missing `submit_review` call show a plain reason and leave the draft
  unchanged. A failed check uses no daily allowance (AV-17). The error text never
  contains the key or the request body. *(test)*

## Applying suggestions

- AV-13 **Operator picks, field by field.** The result shows each flag and suggestion next to
  the draft's current value, with the cited page as a link that opens in a new tab and
  the quoted text. Each suggestion has a checkbox, off by default. **Apply selected**
  creates a new draft revision through the existing SC-12 edit path (same stale-revision
  rule, same audit entry, a reason prefilled as "AI check: n fields from cited pages").
  The operator then reviews and approves that revision as usual. **Apply selected** never
  approves. *(test)*
- AV-14 **Only cited values can be applied.** A value can be applied only when it has a
  cited HTTPS URL that the web search returned and a quote. Claude may say that a value
  looks wrong without a page, and that appears as a flag only, with no value to apply.
  This keeps SC-01: the catalog holds no AI values from memory. *(test)*
- AV-15 **Identity first.** When `identity` says the cited page may be a different product,
  or the page shows a different barcode, its suggestions are shown greyed with that
  reason and cannot be selected unless the operator ticks **Same product, checked by
  me**. That tick is recorded in the audit entry. "May be a different product" covers
  both `no` and `unsure`. *(test)*
- AV-16 **Field-level sources.** Drafts and approved products gain an optional
  `fieldSources` map: for each nutrient or field that came from a cited page instead of
  the product's main `source`, the URL and the date it was applied. The product's main
  `source` (`label_photo` or `web_search`) does not change. SC-14 returns `fieldSources`
  as an additive field; apps that do not know it ignore it. Approving copies the map;
  a later label-photo draft that supplies the same field removes it from the map.
  The Android app does not show field-level sources in v1; a later app spec decides how
  (AV-Q2). Each entry is `{"url": ..., "appliedOn": "YYYY-MM-DD"}` (UTC date), keyed by
  nutrient key, since v1 suggestions are nutrients only. The map is server-owned: a
  `fieldSources` value sent by the app, MCP or the admin form is ignored. A revision or
  edit keeps an entry only while that field's value is unchanged; a value an operator
  types over drops its entry. *(test)*

- AV-23 **Source link, including for label-photo drafts.** A draft or approved product may
  carry one optional source link (`sourceUrl`), whatever its `source`. A `label_photo`
  draft approved from the photo alone needs none. When the check returns a `reference`, the
  result shows it as **Save as source link** beside the draft's current link, with a
  checkbox off by default, selectable even when no value suggestion is chosen. Ticking it
  and pressing **Apply selected** sets `sourceUrl` on the new revision (AV-13 path). If
  the draft already has a link, the cited page replaces it, and the audit entry records
  the old and new URL (an AI correction of the link). Rules: *(test)*
  - The URL must be HTTPS and one the web search returned (AV-14); a typed link in the
    admin form (SC-22) must be HTTPS and pass the SC-09 URL validation.
  - AV-15 applies: if `identity` is `no` or `unsure`, or the page shows a different
    barcode, the link is greyed and needs **Same product, checked by me**.
  - It never changes `source`: a `label_photo` product stays `label_photo` (SC-01) and
    gains a link; it is not converted to `web_search`. A `web_search` row keeps its
    required URL, and applying a reference replaces it.
  - The server accepts and stores `sourceUrl` on `label_photo` drafts (SC-07), approval
    copies it, and SC-14 returns it as an additive field. An operator can clear it. The
    Android app does not show it in v1 (AV-Q2 applies).
  - A `sourceUrl` sent by the Android app or MCP is validated like any URL; one set by the
    AI check is recorded in the check's application receipt, separate from `fieldSources`
    (AV-16), which stays per nutrient.

## Cost and limits

- AV-17 **Visible cost, daily cap.** Each result shows the model, input and output tokens,
  web searches used and an estimated cost from a price table in server configuration
  (never hard-coded from memory). Each operator has a daily check limit
  (`AdminAi:DailyChecks`, default 50) and the page shows what is left. The limit only
  protects the operator's own key from a runaway loop; it is not billing. *(test)*
- AV-18 **One at a time.** At most one check runs per operator at once; a second click while
  one runs is refused with a clear message. A check runs in the request with a timeout
  from configuration (default 90 seconds); there is no background queue.

## Security and records

- AV-19 **Same gate as the rest of `/admin`.** Every AV route sits behind Cloudflare Access
  and the email allowlist (SC-11). Writes are `POST` with the Access token and a
  same-origin `Origin` header (SC-12). *(test)*
- AV-20 **Web content is untrusted.** Text from searched pages reaches only Claude's input
  and the quoted text shown to the operator, which is HTML-escaped. Claude's output is
  data: no instruction in it changes the request, calls another endpoint or alters any
  draft. The only way a value changes is AV-13, by the operator. *(test: a quote
  containing markup renders as text)*
- AV-21 **Stored check record.** Each check stores the draft revision ID, operator, time,
  model, token counts, search count, cost estimate, the validated flags and
  suggestions, and the outcome (`ok`, `failed` with reason). It never stores the raw
  request or response bodies (CL-15) or the key. Records are product data only and are
  kept with the draft's audit history.
- AV-22 **Telemetry is counts only.** Checks run, failed, suggestions shown, applied and
  dropped, tokens and estimated cost, per day, with no barcode, product name or operator
  email (OB-L5 style). No check record is copied into the learning service (spec 33)
  automatically. The totals cover the previous complete UTC day and ride the daily
  business snapshot as the `ai_check_totals` gauge (OB-L10); a restart can send the day
  again, so dashboards read the latest sample. *(test)*

## Architecture impact (ARCH-01)

AV-23 adds one optional column value on existing draft and product rows and reuses the
existing check, apply and approve flows: no new service, store, dependency or trust
boundary, so no diagram change beyond the README field list.

This adds the backend's first outbound call to Anthropic, a new secret
(`AdminAi:KeyEncryptionKey`), a new store of encrypted operator keys and a check-record
table. The implementation change updates the backend, data flow and trust boundary
diagrams and the README reference text (spec 01), and marks the feature as admin-only.

## Terms impact

No user's data is sent: the check sends product data only, and only allowlisted
operators can run it with their own keys. Section 13 of the Terms gains one sentence in
the release that ships this: catalog values may be checked with AI and completed from
cited public pages during review, and may still contain errors. The Privacy Policy
states that reviewed product data (never account data) may be sent to Anthropic during
operator review. Both are checked under TM-01..TM-05 before the tag.

AV-23 adds no new data flow: the URL is a public page the web search already returned,
and no user data is involved, so the Terms and Privacy text from above covers it.

## Decision

Recorded in [decisions.md](decisions.md) under 2026-12-15: AI gap filling uses cited
pages only, and SC-01 is unchanged.

### AV-11–18 / AV-21–22 / SC-12 transactional integrity follow-up

Acquire one normalized operator gate before reading key, draft or quota state; PostgreSQL uses a dedicated session advisory lock in a namespace separate from barcode transaction locks, with nonblocking refusal across API instances. Serialize key save/model/remove through the same gate. No database transaction spans an Anthropic request. Check the successful daily allowance inside the gate; failed checks do not consume allowance. Bind each rendered check form to a fresh UUIDv7 request identity, reserve its check record before provider dispatch and never automatically replay an existing identity. A reserved record with no terminal result is explicitly uncertain (reload to inspect; a fresh intentional check may be requested); no success, estimated token count or provider refund is invented. Finalize the existing receipt and audit together, including on request cancellation where persistence is possible, without overwriting a changed/deleted key. No raw body, key, operator identity in aggregate telemetry, or learning ingestion.

Apply selected values, field provenance, superseded draft, new draft, application receipt and audit in the same existing barcode transaction. Recheck latest check and pending draft inside that transaction; reject stale or already-applied requests without changing data. Reload the group after a lost response; do not automatically retry. Manual approval remains separate. Isolated HTTP and multi-origin PostgreSQL tests exercise quota, duplicate request, key lifecycle, rollback and concurrency. No production learning activation.

Transactional follow-up implementation (CI pending): PostgreSQL session advisory operator gate, shared check/key-change serialization, barcode-transaction reservation, UUIDv7 request identity, durable pending receipt, atomic draft revision and application receipt, stale latest-check refusal, uncertain response guidance. An uncertain reservation consumes an allowance until the next UTC day; a confirmed failure releases it. Pending usage is unknown, not zero provider cost; existing AV-22 aggregate counts include reserved attempts, failures count only confirmed failures, and reported token/cost totals are known usage only. Existing database columns are reused; no migration, auto-approval or production learning registration. Isolated HTTP and real two-origin PostgreSQL rollback/concurrency regressions added. Live provider, transport-disconnect and production acceptance remain open.
