# 24 Hosted AI and credits

Status: Approved 2026-12-16 (HA-24a photo cost figures built 2026-12-31; phase 2 Play Billing detailed in spec 43 BL-01..BL-85, Approved 2026-12-21, built 2026-12-21, CI, operator steps B1..B13 and M10b acceptance pending; HA-Q3 and HA-Q4 answered as defaults; HA-18 Play Integrity hook to spec 42 Approved 2026-12-21, built 2026-12-21, CI and operator setup pending; phase 1 development is implemented on `main`, deployed since v0.18.0 and answering "paused" until the operator enters the hosted key in `/admin` (operator checklist R7), with live acceptance (R9) pending. Android hosted-proxy cutover with per-request `Ahaarly-Request-Id`, BYOK removal, credits summary refresh and Usage credit settlement (`HA-72`/`UL-07`, device-local `credits_micro`), UL-06 USD UI and pricing guard removal, Credits/voucher UI and `ui-preview/` parity (`LK-25`), HA-71 low-credit UX, and Terms consent are implemented. Backend ledger, proxy, vouchers, rate card and limits, HA-61..64 admin pages, and pause counters are implemented. Remaining work: CI verification, operator Terms/Privacy review, production key/vouchers, and live/device acceptance). Rewritten from the earlier Draft: bring-your-own-key HA-70b voucher Terms panel layout built in native and preview on 2026-12-20 (JVM and preview tests passed; device acceptance pending); the preview chat now gates on usable credits, not a key (HA-71, ST-17).
is removed, every Claude call goes through the Ahaarly API, and credits come from vouchers
first and Google Play Billing second. See `decisions.md` 2026-12-16.

Users do not need an Anthropic account. The app keeps building every Claude request as it
does today; instead of sending it to Anthropic with the user's key, it sends it to the
Ahaarly API with the user's Ahaarly session. The API checks the user's credits, forwards the
request to Anthropic with Ahaarly's own key, streams the reply back unchanged, and charges
the credits the call actually used.

Where another spec says "the user's key", "own key", "Test key" or "without a key", read
it as hosted AI under this spec: "without a key" means "with no usable credits" (HA-41).
Those specs are updated when the code that implements them changes.

## Phases

| Phase | Scope | When |
|---|---|---|
| 1 | Hosted AI endpoint, credits ledger, rate card, limits, vouchers, the admin pages for key, rate card, limits, vouchers and users (HA-60..HA-64), the app's Credits page, removal of bring-your-own-key | Before the Play internal test (M8b, [00](00-product.md)) |
| 2 | Google Play Billing credit packs (HA-50..HA-58, detailed in [43](43-play-billing.md)), purchase history in the admin user view | Built before go-live and tested on a Play track during the closed test (M10b, operator 2026-12-21, PL-Q23); on sale to everyone from the open beta (M10c) |

Phase 1 alone is a complete product for the site build, testers and Play reviewers.

## Scope decisions

- HA-01 **No bring-your-own-key.** The Anthropic key field, **Test key**, `ApiKeyStore`,
  the Models API refresh and the Set up AI key flow are removed. Every Claude call from the
  app goes through HA-10. *(test: the app has no code path that calls `api.anthropic.com`)*
- HA-02 **A thin proxy, not a second copy of the logic.** The app keeps request assembly,
  routing (MR-01..MR-12), tools, skills, validators and conversation history (specs 06, 14,
  22). The server does not build prompts, run tools or store conversations.
- HA-03 **Models are pinned in the app.** Each routing tier names one exact model id in
  `core/` (today fast = `claude-haiku-5-5`, deep = `claude-sonnet-5-5`), and effort stays
  fixed per call type (MR-06). A new model is adopted only by changing those constants,
  testing (including CL-05f live checks) and releasing the app. The server never swaps a
  model. Replaces MR-02's newest-model lookup. *(test: routing table names exact ids)*
- HA-04 **The server allows only models on the active rate card** (HA-21). Before an app
  release that pins a new model, the operator adds that model to the rate card; the RL-21
  preflight fails if a pinned model is not on the production rate card (read from
  HA-15). A model stays on the rate card while any supported app version still pins it.
- HA-05 **Every Claude call costs credits.** Chat, My Foods, titles, label reading on OCR
  text or photos, packaged-food capture, barcode web search, summaries, escalations and
  correction loops. Nothing that calls Claude is free.
- HA-06 **No starter credits for every new account.** Free credits come only from vouchers
  (HA-40). Decided 2026-12-16 (HA-Q2): beta testers get no automatic grant either; each closed-test
  tester receives one voucher of 100 credits valid 60 days from redemption (the operator may
  issue another voucher to top up).
- HA-07 **Without credits, nothing that skips Claude stops working**: the food log, My
  Foods by hand, barcode catalog hits, saved-food logging, quick entries (QE-01..QE-07),
  drinks, dashboard, Health Connect, backup and Settings (as ST-17 did without a key).

## The call (phase 1)

- HA-10 **Endpoint.** `POST /api/ai/v1/messages` on the Ahaarly API, with the same body
  as Anthropic's Messages API. The app's Anthropic Java SDK points at base URL
  `https://<site>/api/ai` and sends the Ahaarly session as `Authorization: Bearer`
  (GA-03) in place of `x-api-key`; confirm the SDK's base URL and bearer options when
  building. Streaming and non-streaming requests both work. The app sends:
  - `Ahaarly-Request-Id`: a new UUID per HTTP attempt;
  - `Ahaarly-Purpose`: one of the usage purposes (UL-01, LR-10), for counts only.
- HA-11 **Checks before forwarding**, in this order. Each failure returns before any cost:
  1. session valid (`401`); account active and hosted AI not blocked for it (`403`
     `ai_blocked`);
  2. hosted AI switched on and the global daily cap not reached (`503` `ai_paused`);
  3. request id not seen before for this account (`409` `duplicate_request`);
  4. body within the size cap, `model` on the active rate card, `max_tokens` at most the
     cap (16,000, CL-04), every client tool name on Ahaarly's allowlist (including `search_catalog` and
     `request_web_search`, spec 15 LT-01, LT-12), and server tools
     only `web_search` (and only with a purpose that uses it: `barcode_web_search`, SC-06, or
     `chat_web_search`, spec 15 LT-12, whose request allows one search use), and only
     top-level request fields on an allowlist (`model`, `max_tokens`, `messages`, `system`,
     `stream`, `tools`, `tool_choice`, `output_config`, `cache_control`, `fallbacks`,
     `thinking`, `metadata`, `temperature`, `top_p`, `top_k`, `stop_sequences`); any other
     field, such as `service_tier`, `speed`, `mcp_servers` or `container`, is refused
     because it can change Anthropic's price or reach beyond Ahaarly's tools; otherwise
     `400` `invalid_request` with a short reason (`disallowed_field` for a refused field);
  5. fewer than the per-user concurrency limit in flight (default 2; `429`
     `too_many_requests`);
  6. the user's daily credit cap not reached (`429` `daily_limit`, `Retry-After` until
     local midnight IST);
  7. available balance at least the minimum to start (default 1 credit; `402`
     `insufficient_credits` with the balance).
  *(test: one case per check)*
- HA-12 **Hold.** The server records a hold for the estimated cost: the body's input at
  the uncached input rate plus an output allowance (admin setting, default 4,000 tokens)
  at the output rate, capped at the available balance. Holds and the balance update in
  one SQL transaction with a row lock on the account's balance, so parallel requests
  cannot overspend. *(test: two concurrent requests on a small balance)*
  The daily totals the checks need (HA-11 checks 2 and 6) are SQL sums over today's
  requests, not rows loaded into memory, so a request start costs the same however many
  requests the day has.
- HA-13 **Forward and stream.** The server forwards the body to Anthropic's Messages API
  with Ahaarly's key (HA-30), the `anthropic-version` header and only allowlisted
  `anthropic-beta` values, and streams Anthropic's bytes back unchanged. It reads the
  stream only to take `usage` from `message_start` and the final `message_delta`
  (including `server_tool_use.web_search_requests`). Region is always `global`.
- HA-14 **Settle.** When the reply ends, the server prices the actual usage with the rate
  card version that was active when the request started (HA-22) and replaces the hold
  with a debit. The debit may exceed the hold; the balance may then go below zero
  (HA-33). Settlement and the request record are one transaction.
  - Anthropic error before any output: release the hold; no charge. Anthropic's error
    status and JSON are passed through (no key, no body echo).
  - App disconnects or Stop: the server cancels the upstream request and charges the
    input from `message_start` plus output estimated from the streamed bytes, rounded up.
    If a non-streaming request is cancelled or times out, or a stream is cancelled or
    times out before `message_start`, the server settles it at the hold estimate so
    unmeasured upstream work still counts toward credits and daily caps.
  - No upstream byte for 120 seconds on a stream (or 300 seconds total on a non-streaming
    request): cancel and settle the same way. When nothing has been written to the client
    yet on a timeout, the server returns HTTP `504` JSON (`upstream_timeout`).
  - Server restart with holds open: holds older than 15 minutes are settled at their
    estimate by a sweeper and marked `abandoned`.
  *(test: complete, upstream error, client cancel, idle timeout, sweeper)*
- HA-15 **Credits summary.** `GET /api/credits` returns the balance (micro-credits and the
  whole-credit display value), each unexpired lot with its remaining amount, source and
  expiry, today's use against the daily cap, the approximate credits per action
  (HA-24), the active rate card's model ids, and `recentRequests` (the latest 50 settled
  hosted requests for the account, each with `requestId`, `anthropicRequestId`,
  `chargedMicro`, `status`, and `startedAt`). The app refreshes it after each reply,
  on opening Credits or Usage, and on app start, and matches each `recentRequests`
  entry's `anthropicRequestId` to `usage_log.request_id` to store `credits_micro` on
  the local row (UL-07).
- HA-16 **Nothing about the conversation is stored or logged.** Request and response
  bodies, images, prompts and tool inputs are never written to the database, logs,
  telemetry or error reports (CL-15). Per request the server stores only: request id,
  account, purpose, model, status, token counts by kind, web search count, rate card
  version, credits held and charged, Anthropic's request id, start time and duration.
  *(test: no body text appears in logs for a request that fails at every stage)*
- HA-17 **Rate limits stay.** The per-account limits of PB-10 apply to this endpoint in
  addition to HA-11.
- HA-18 **Play Integrity, log-only ([42](42-play-integrity.md)).** In the `play` build, this
  endpoint and voucher redemption (HA-41) also receive `Ahaarly-Integrity-*` headers; the
  server captures them before the HA-11 checks without changing any check, charge or answer,
  decodes them later off the request path and shows the results in admin (PI-30..PI-32).
  `GET /api/credits` adds `integrity` (PI-06). Integrity records are deleted with the account
  (PI-25).

## Credits, rate card and ledger

- HA-20 **Unit.** One credit is Ahaarly's own unit, never shown as money. The ledger
  stores whole micro-credits (1 credit = 1,000,000 micro-credits) as 64-bit integers.
  No floating point anywhere in the ledger.
- HA-21 **Rate card.** One rate card for the whole service, edited in admin. It has:
  - credits per US dollar of Anthropic cost (starting value 100);
  - per model: Anthropic's list price in USD per million tokens for input, 5-minute
    cache write, 1-hour cache write, cache read and output, and an optional prompt-length
    threshold above which a second set of prices applies (Haiku 5.5's long-context tier
    counts uncached input, cache writes and cache reads together);
  - web search price in USD per search;
  - each model's tier label (fast or deep), for display and reporting only.
  The credit rate for each token kind is USD price × credits per USD; credits per
  million tokens equals micro-credits per token. A request's charge is the sum over
  token kinds, rounded up to a whole micro-credit. *(test: worked examples below)*
- HA-22 **Rate card history.** Every change creates a new version with effective time,
  operator, and a required reason; versions are never edited or deleted. In the operator
  console the model prices are one table: one row per model with its tier, and one column
  per price kind (input, cache write 5m, cache write 1h, cache read, output), in USD per
  million tokens. Optional long-context prices are a second table with the same rows, so
  a price's column always means the same thing. The layout is display only: the stored
  values, validation and save contract are unchanged. A request is
  priced by the version active when it started, recorded on the request.
- HA-23 **Starting rate card (version 1).** Anthropic list prices checked on 2026-12-16
  from the official pricing page; re-check on the day it is loaded.

  | Setting | Value |
  |---|---|
  | Credits per US dollar | 100 |
  | Web search | $0.01 per search = 1 credit |
  | Region | global (no `inference_geo`) |

  | Model | Tier | Input | Cache write 5m | Cache write 1h | Cache read | Output |
  |---|---|---|---|---|---|---|
  | claude-haiku-5-5, prompt up to 100,000 tokens | fast | $0.10 = 10 | $0.125 = 12.5 | $0.20 = 20 | $0.01 = 1 | $0.50 = 50 |
  | claude-haiku-5-5, prompt over 100,000 tokens | fast | $0.50 = 50 | $0.625 = 62.5 | $1 = 100 | $0.05 = 5 | $2.50 = 250 |
  | claude-sonnet-5-5 | deep | $2 = 200 | $2.50 = 250 | $4 = 400 | $0.10 = 10 | $10 = 1000 |

  Prices are USD per million tokens = credits per million tokens. Worked example: a
  Haiku call with 2,000 input, 15,000 cache read and 1,500 output tokens costs
  2,000×10 + 15,000×1 + 1,500×50 = 110,000 micro-credits = 0.11 credits.
- HA-24 **Approximate cost per action.** The app shows credits per typical action (typed
  meal, meal photo, barcode web search) from measured averages over the last 30 days of
  hosted requests per purpose, computed by the server and returned by HA-15. Until 30
  days of data exist, it shows "Costs depend on use" and no figures. Never written from
  memory.
- HA-24a **Photo messages are counted by their photo, not their model** (built 2026-12-31; needed
  because photos moved to the fast model, MR-10). When a request arrives with purpose `chat` and its
  messages carry an image, the server records it as `chat_photo`. It keeps only that fact, never the
  image or its details (CL-15). The app sends nothing new, so every app version is counted alike.
  "Meal photo" averages `chat_photo` and the label image purposes; "typed meal" averages `chat` on the
  fast model. Chat requests on the deep model without a recorded photo, from before this change or from
  a typed escalation, count in neither. With no photo requests yet, the photo figure is left out.
  Charging, caps and Usage are unchanged. *(test: a photo request on each model, a typed one, a typed
  escalation, a replayed photo marker, old rows)*
- HA-25 **Lots.** Each grant (voucher, purchase, admin adjustment) creates a lot with an
  amount, remaining amount, source, grant time and expiry. Debits take from the lot that
  expires first; lots with equal expiry are taken oldest first. *(test)*
- HA-26 **Expiry.** A lot expires at the end of its validity in IST (23:59:59 on the last
  day). Expired remaining credits are written off with an `expired` ledger entry by a
  daily job and stop counting toward the balance at the expiry instant. Validity:
  vouchers 30 or 60 days from redemption (chosen when the voucher is created); Play packs
  30, 60 or 90 days from purchase (HA-51). *(test)*
- HA-27 **Ledger.** An append-only table records every change: `grant`, `hold`,
  `release`, `debit`, `expired`, `refund_clawback`, `adjustment`, `debt_repaid`, with
  amount, lot, request or source id, operator for manual entries, and time. The balance
  is the sum of unexpired lot remainders minus open holds and debt, and a consistency
  check recomputes it from the ledger daily and alerts on any difference. *(test)*
- HA-28 **Display.** The app shows the balance as a whole number rounded down (never more
  than the user has). Usage shows each call's credits with two decimals. Lots show
  "N credits, expire 12 Feb".

## Ahaarly's Anthropic key (phase 1)

- HA-30 **One production key, managed in admin.** `/admin/settings/hosted-ai` stores one
  Anthropic API key for hosted AI, separate from operators' review keys (spec 35). It is
  stored only as AES-256-GCM ciphertext with a VM secret `HostedAi:KeyEncryptionKey`
  delivered like AV-01's, never shown again, never in a URL, log, audit text, telemetry,
  export or backup (AV-02 rules). Saving makes one inexpensive authenticated check; a
  `401` rejects the key without storing it.
- HA-31 **Changes apply within seconds, no deployment.** The API caches the decrypted key
  in memory for at most 5 minutes and drops the cache immediately when an operator saves
  or removes it. If Anthropic answers `401` or `403` for the key, the API stops using it,
  pauses hosted AI (`503` `ai_paused`), and admin shows "Key rejected" with the time.
- HA-32 **Spend backstop outside Ahaarly.** The key belongs to an Anthropic workspace used
  only for hosted AI, with a monthly spend limit set in the Anthropic Console. The limit
  and workspace are recorded in `decisions.md` by date, never the key.
- HA-33 **Debt.** A settled debit larger than the remaining balance leaves debt, which the
  next grant repays first (`debt_repaid`). With debt, the user cannot start a request.
  Concurrency (HA-11) bounds debt to about two requests.

## Limits and switches (phase 1, editable in admin)

- HA-35 Starting values, each a versioned admin setting with reason:

  | Setting | Default |
  |---|---|
  | Hosted AI on | On |
  | Global daily cap (credits, IST day) | 500 |
  | Per-user daily cap (credits) | 25 |
  | Per-user concurrent requests | 2 |
  | Minimum balance to start | 1 credit |
  | Output allowance for holds | 4,000 tokens |
  | Request body cap | 20 MB |

  An operator can override the daily cap or block hosted AI for one account, with a
  reason. Reaching the global cap pauses hosted AI until midnight IST and alerts the
  operator (OB-L6).

## Vouchers (phase 1)

- HA-40 **Create.** In admin, an operator creates a voucher with: credits (whole, 1 to
  1,000), validity after redemption (30 or 60 days), redeem-by date (default 90 days from
  creation), maximum redemptions (default 1), and an optional private note. Each account
  can redeem a given voucher once. The full code is shown once at creation; the database
  stores an HMAC-SHA-256 of the normalised code (secret `HostedAi:VoucherPepper`) and its
  last four characters. Codes are `AHRL` followed by 12 characters of Crockford base32
  from a CSPRNG (60 bits, 16 characters in all), shown as `AHRL-XXXX-XXXX-XXXX`; input
  ignores case, spaces and dashes.
- HA-41 **Redeem.** Settings > Credits has **Redeem voucher**. `POST /api/credits/vouchers/redeem`
  locks the voucher row, checks it is active, not past its redeem-by date, below its
  maximum, and not already redeemed by this account, then records the redemption,
  increments the count, and grants the lot in one transaction. A unique (voucher,
  account) constraint backs the check. The response gives the credits added and the
  expiry. Errors: not found, expired, used up, already redeemed, all as one generic
  "This code can't be used" to the user, with the specific reason only in admin.
  *(test: double redemption from two parallel requests grants once)*
- HA-42 **Abuse limits.** At most 5 failed redemptions per account per hour and 20 per
  client IP per hour (`429`). Failures are counted per voucher prefix in admin; a spike
  alerts the operator.
- HA-43 **Revoke.** An operator can revoke an unredeemed or partly redeemed voucher; credits
  already granted stay. Every create, revoke and redemption is in the admin audit log.
- HA-44 **Reviewers.** Play review uses one voucher with a maximum of 10 redemptions and
  30-day validity, created per review round, placed only in the Play Console App access
  notes (never the repo, app, CI or logs), and revoked after the round (PL-02..PL-05).

### Vouchers assigned to an email (HA-45..HA-49, approved 2026-12-19)

The operator asked for this on 2026-12-19: a voucher can carry the email of the person it is
for, so it shows in that person's app ready to redeem and the operator no longer has to send
the code. Plain shareable codes (HA-40..HA-44) keep working unchanged. Each default below is
an operator decision that can be overruled (`decisions.md` 2026-12-19).

- HA-45 **Assign at creation.** The create form (HA-61) has an optional **Assign to email**
  field. Left blank, the voucher is a plain code as today. Filled in, the voucher is for that
  one address: maximum redemptions must be 1 (any other value is refused with "A voucher
  assigned to an email can be redeemed once."), and everything else in HA-40 applies,
  including the one-time display of the full code, so the operator can still hand the code
  over too. The address is normalised by trimming and lower-casing (invariant culture); no
  Gmail dot or plus folding. It is valid when it has one `@`, a non-empty part before it, a
  domain with a dot after it, no spaces, and at most 254 characters. The assignment cannot be
  edited later; to change it, revoke and create another. *(test)*
- HA-46 **Who it waits for.** An assigned voucher is waiting for an account when the
  account's sign-in email (`identity.users.Email`, Google's verified address, refreshed at
  every sign-in, GA-03), normalised as in HA-45, equals the assigned address, the voucher is
  not revoked, its redeem-by date has not passed, it is below its maximum, and the account has
  not redeemed it. The match is made by address each time, not tied to an account when the
  voucher is created, so the operator can assign a voucher before the person has an account:
  it waits until someone signs in with that address. *(test)*
- HA-47 **Only that account redeems it.** The waiting account can redeem it with one tap
  (HA-48) or by typing its code (HA-41). Any other account that types the code gets the same
  generic "This code can't be used"; admin's failure counts record the reason
  `assigned_other` (HA-42). *(test)*
- HA-48 **In the API and the app.** `GET /api/credits` adds `waitingVouchers`: for each
  waiting voucher its `id`, `credits`, `validityDays`, `redeemBy` and `codeLast4`, soonest
  redeem-by first, at most 10. It never holds the code (the server keeps only its hash,
  HA-40) or the email. `POST /api/credits/vouchers/redeem` takes either `code` or
  `voucherId` (both, or neither, is invalid); a `voucherId` redeems only a voucher waiting for
  the signed-in account, with the same Terms gate (HA-82), abuse limits (HA-42), transaction,
  idempotency (HA-84) and generic errors as HA-41. In the app and the preview:
  - **Credits page.** Below the balance card, in place of the **Redeem voucher** button (UC-34), a **Waiting for
    you** section lists each waiting voucher as one row: "100 credits" as the title, a muted
    line "Lasts 60 days after you redeem it. Redeem by 19 Mar 2027.", and a **Redeem** button
    at the end. The section is absent when nothing waits.
  - **One tap.** **Redeem** on a row opens the HA-70a subpage for that voucher: the code
    field is replaced by the voucher's credits and dates. When the account has already
    accepted the current Terms, the tap is the redemption: it starts at once and the subpage
    shows the LK-80 progress, check and receipt. When Terms still need accepting, the
    subpage shows the HA-70b checkbox and **Redeem**, exactly as for a typed code. A failure
    shows the HA-70a message and **Redeem** to try again; nothing retries by itself. After a
    success the summary refreshes and the row is gone. Only the row's **Redeem** redeems on
    the tap: **Redeem voucher** on Buy credits or in setup opens the same subpage and waits
    for **Redeem** there, so a different code can be entered first (2026-12-30).
  - **Where it is noticed.** The app loads waiting vouchers with the summary it already
    refreshes (on start, after each reply, on opening Credits or Usage, NV-12a), and
    remembers them with it. The chat header's credits ring (NV-12) shows a small `accent`
    dot at its top end while at least one voucher waits, and its label adds ", voucher
    waiting". The Settings **Credits** row's supporting text becomes "1 voucher waiting" or
    "2 vouchers waiting". The setup's Credits step (ON-08) shows "A voucher for 100 credits
    is waiting for you." and its **Redeem voucher** opens the subpage for the soonest one.
  - **No message is sent.** Ahaarly sends no email, push or other notification about an
    assigned voucher; the person sees it the next time the app loads credits.
- HA-49 **Admin, revoke, expiry and deletion.** Issued vouchers (HA-61) show "For
  person@example.com" under the code ending of an assigned voucher, and "Account found" or
  "No account yet" by whether an account with that address exists now. The "Voucher created"
  page adds "It will show on the Credits page of the account signed in with
  person@example.com." Revoking (HA-43) and the redeem-by date work as for any voucher: a
  revoked or expired voucher leaves the app's list at the next summary load. The audit log
  records `assigned: true` with the voucher, never the address. When an account is deleted
  (HA-81, GA-L2), every voucher assigned to its address loses the address, and one still
  unredeemed is also revoked with the reason "Assigned account deleted". Otherwise the
  address stays with the voucher as the operator's record of who it was for. *(test)*
- **Terms impact (TM-04).** Clause 9 says that a voucher may be assigned to an email
  address and then only the account signed in with that address can redeem it. Not a
  material change, so the Terms version and earlier acceptances stand. The Privacy Policy
  says the server stores the address with the voucher, shows the voucher only to the account
  signed in with it, and removes the address if that account is deleted.
- **Architecture impact (ARCH-01).** None: no new service, store, dependency or trust
  boundary. The address is one more column on the existing voucher row, and waiting
  vouchers come back in the existing credits summary.
- **Implementation (2026-12-19).** Built in the backend (migration `AssignedVouchers`), admin,
  `ui-preview/` (Connections > Voucher waiting) and the app. Pending: deploying the migration,
  and checking on a phone the one-tap redemption, the ring's dot and the setup step.

## Google Play Billing (phase 2)

Detailed in [43](43-play-billing.md) (BL-01..BL-85, Approved 2026-12-21, not built). The lines
below are the summary; where they differ, spec 43 governs.

- HA-50 **Play build only.** Billing exists only in the `play` flavor (UP-09, BL-01). The `site`
  build shows the balance, lots and Redeem voucher, with no purchase option.
- HA-51 **Packs** (checked by the [46](46-ai-cost-measurement.md) measurement before the products are created). Consumable in-app products:

  | Product id | Price (INR, tax included) | Credits | Validity |
  |---|---|---|---|
  | `credits_trial_30` | 100 | 30 | 30 days |
  | `credits_200` | 500 | 200 | 60 days |
  | `credits_500` | 1000 | 500 | 90 days |

  Credits and expiry are shown on each pack before purchase (BL-12, BL-70). The prices are the
  defaults the operator sets in Play Console; the app shows the price Google Play returns and
  never writes a price of its own (BL-13). Credits and validity come from the server's credit
  pack table (BL-06), whose version 1 is this table. The CA's GST view confirms the prices
  before sales open to everyone (HA-Q1); a price change needs no release.
- HA-52 **Purchase flow.** The app starts the billing flow with `obfuscatedAccountId` = the
  account reference the server derives with an HMAC of the account id and returns in the
  credits summary (BL-07, BL-08), then sends the purchase token and product id to
  `POST /api/credits/play/purchases`. The server verifies the token with the Google Play
  Developer API (`purchases.productsv2`): state purchased, a product in the pack table, and the
  account reference, which decides the account that gets the credits (BL-32, BL-33). It grants
  the lot once, keyed on the purchase token (unique token hash; Google says the order id is not
  always present and is not a duplicate key), then consumes the purchase through the API
  (BL-34, BL-35). Only then does the app show the new balance. *(test: replayed token grants
  once; a purchase made for another account is granted to that account, not the sender)*
- HA-53 **Pending payments.** A pending purchase (for example UPI awaiting approval) grants
  nothing until Play reports it purchased (BL-33); the Credits page lists it (BL-21).
- HA-54 **Acknowledge in time.** A purchase not acknowledged within 3 days is refunded by Play;
  consuming also acknowledges. A server job retries verification and consumption (BL-43), and
  the app resends unconfirmed tokens from `queryPurchasesAsync` on start and when Credits opens
  (BL-19).
- HA-55 **Real-time notifications.** Play's real-time developer notifications (Pub/Sub push to
  `/api/play/rtdn`, authenticated with a Google-signed token, BL-40..BL-42) update purchase
  state; a daily Voided Purchases API poll catches missed events (BL-44).
- HA-56 **Refunds and voids.** When Play reports a purchase refunded or voided, the server
  claws back that lot's remaining credits; credits already spent become debt (HA-33), and
  credits that expired unused do not (BL-45). Ahaarly does not refund credits itself (HA-80).
- HA-57 **Testing.** Play license testers on the internal and closed tracks test every path
  before the open beta (BL-85): success, pending then success, pending then cancelled, refund,
  replayed token, app killed before the server call, server down during purchase, another
  account on the same phone. The Play Console payments profile is finished early in M10,
  since verification can take days.
- HA-58 **Purchase records.** Each purchase stores account, product, order id, a hash of the
  token, price and currency as Play reports them, purchase, consume and void times (BL-50).

## Admin (phase 1, purchase fields in phase 2)

All pages are behind Cloudflare Access and `Admin:AllowedEmails` like the rest of
`/admin`. Every change is in the audit log with operator, time and reason.

- HA-60 **Hosted AI settings:** key status (set, set at, last used, last error), on/off
  switch, limits (HA-35), rate card versions (HA-22) with an editor that creates a new
  version. The key, limits and rate card pages share one tab bar, **Key**, **Limits** and
  **Rate card**, so the key page no longer has a panel of links to the other two. Limits
  fields sit in a compact three-column grid. The spend-backstop note stays on the key page.
  Layout only: routes, validation, versioning and the save contract are unchanged.
- HA-61 **Vouchers:** create (HA-40, with the optional email of HA-45), list with status, redemptions and remaining uses,
  revoke. The page is one panel with three tabs, **Create voucher**, **Issued vouchers**
  and **Redemption failures**; only the selected tab's content is shown, so the page does
  not stack three long panels. Each tab is a link with `aria-current="page"`, selected by a
  `tab` query value (`create`, `issued`, `failures`); the default is **Create voucher**. The
  create form is compact: credits, validity and redeem-by share one row of three columns,
  maximum redemptions and the optional **Assign to email** (HA-45) share the next row, the
  private note sits below them, and the button below that. The
  layout is display only; field names, validation and the one-time code rule are unchanged.
  The "Voucher created" page shows the one-time code in large monospace with a **Copy code**
  button (UC-03) and **Create another voucher** beside **Done**. Issued vouchers show status
  as a badge, numbers right-aligned, and the revoke reason and button on one line (UC-05).
- HA-62 **Users list:** search by email; columns: email, joined, last active, balance,
  credits used in 30 days, AI calls in 30 days, last payment, blocked state.
- HA-63 **User detail:** account dates and status; balance, debt, lots with expiry; the
  ledger; vouchers redeemed; AI requests by day with purpose, model, tokens and credits
  (never content); barcode lookup count by day (count only, no barcode values, RL-16);
  caps hit; per-user cap override and hosted AI block; manual adjustment with required
  reason (a positive grant creates a lot with chosen validity, a negative one debits).
  Phase 2 adds: purchases (count, total, last payment date, each purchase and its
  state), refunds and voids (BL-56); the Play Billing tab is BL-55.
- HA-63a **User detail tabs and pages (2026-12-23).** The page has four tabs under the account
  email, each a link with `aria-current="page"`, chosen by a `tab` query value: **Overview**
  (`overview`, the default: account facts, manual adjustment, AI access and daily cap),
  **Credits** (`credits`: lots, ledger, vouchers redeemed, purchases, manual adjustments), **AI
  usage** (`usage`: AI requests by day, recent AI requests, barcode lookups by day) and
  **Integrity** (`integrity`: PI-31, unchanged). Only the selected tab's data is read. Every
  table on Credits and AI usage shows 25 rows, newest first, with Previous and Next, so older
  rows stay reachable; each table pages on its own. AI requests and lookups stay within the
  last 90 days. Purchase totals (BL-56) cover every purchase, not only the page shown. After an
  adjustment or access change the page returns to Overview. *(test)*
- HA-64 **Service overview:** per day: credits granted by source, used, expired, clawed
  back; Anthropic cost in USD at list price against credits charged; requests, errors
  and pauses by reason; active users with AI calls.

## App (phase 1)

- HA-70 **Settings > Credits** (also opened from the chat header's credits ring, NV-12) replaces AI setup: balance (HA-28), lots with expiry,
  today's use against the cap, approximate cost per action (HA-24), **Redeem voucher**,
  link to Usage, and in the `play` build **Buy credits** (phase 2, BL-11, BL-12). The page refreshes the
  summary when it opens; a **Refresh credits** icon at the top right of the header refreshes
  it again (UC-01), and the balance card holds no refresh button. Refreshing causes no layout
  shift (HA-70c). First run is the Credits step of
  the setup in [39](39-onboarding.md) (ON-08), not a separate screen.
- HA-70c **No layout shift while credits refresh; Today's use is one compact block.**
  While a refresh runs, the header **Refresh credits** icon keeps its 48dp slot and turns
  into the spinning progress glyph (the dashboard's refresh control, LK-19a, static when
  motion is off) labelled "Refreshing credits" for TalkBack; it is not tappable meanwhile.
  The page adds no "Refreshing credits..." line, and the balance and every section below keep
  their position while the new value replaces the old one. A failed refresh keeps the last
  values on screen. **Today's use** shows one row, "Used today" with "3.50 of 10.00
  credits" at the end, a meter of used over the daily cap beneath it, and one muted line
  "Resets at 12:00 AM IST". It does not repeat the remaining amount (it is the cap minus
  what the row already shows). *(test: preview Credits refresh shows a spinning header icon
  and no refreshing text; Today's use has no "Remaining")*
- HA-70a **Voucher redemption screen.** Credits has one prominent primary **Redeem voucher**
  button below the balance summary card that opens a dedicated subpage with a code field
  and **Redeem** action. Accept the voucher
  code as entered; the server normalizes case, spaces and dashes (HA-40). Do not persist,
  log or include voucher codes in diagnostics. Lock submission and navigation dismissal
  while the request is pending. On success, clear the code, show the credits added and
  expiry in IST, and refresh the summary. Preserve the code on a retryable failure.
  Invalid, expired, used-up and already-redeemed codes all show the same generic
  "This code can't be used" message (HA-41). A 429 gives a safe rate-limit message and
  retry timing; a 503 shows the server's safe unavailable message; a 404 shows
  "Voucher redemption isn't available yet." Preserve the code on all failures. Never
  automatically retry a redemption.
- HA-70b **Terms re-acceptance.** The server's current Terms version (`HostedAi:TermsVersion`,
  default in code) is the ISO date shown as the version on the published Terms page
  (`site/terms/`); a backend test fails when they differ, so a Terms change cannot ship
  without invalidating earlier acceptances. The credits summary contract's `currentTermsVersion`
  and `termsAccepted` fields govern the voucher screen. If the account has not accepted
  that version, show a required, initially unchecked **I agree to the updated Terms of
  Service** checkbox and a link that opens the current Terms. Keep **Redeem** disabled
  until the user checks it. **Layout (added 2026-12-20).** *(Observed: the box touched its
  label, and the link sat on its own line with a different left edge.)* Under the section
  title **Updated Terms of Service**, one quiet `surfaceRaised` panel (16dp radius, 16dp
  padding) holds the checkbox row, then the link below it. The checkbox is 24dp, then a 12dp
  gap, then the label, which wraps inside its column and never under the box; the whole row is
  a 48dp target. The link **Read the updated Terms of Service** is a text action in `accent`
  with a 48dp target, left-aligned with the label text, not with the box. The panel and the
  voucher code field share the screen's 16dp gutters, and sections are 24dp apart (LK-33).
  *(test)* **Terms impact: none.** Layout only. Send `acceptedTermsVersion` with that redemption attempt;
  the server records consent only in the same transaction that successfully grants the
  voucher. A failed or invalid redemption does not show consent as recorded. If the server
  returns `409 terms_required`, refresh the summary, retain the code, clear consent, and
  require the user to review and accept the current version again; do not retry
  automatically. The response success is the only confirmation that redemption and any
  required Terms acceptance were recorded. *(test: unchecked gate, successful
  acceptance/redemption, invalid code does not claim consent, changed Terms version)*
- HA-71 **Errors shown to the user.** `402`: a sheet "Not enough credits" with Redeem
  voucher and (Play, when packs are offered, BL-11) Buy credits; staged photos and drafts stay (DC-17) and send after
  credits arrive. `429 daily_limit`: "Daily AI limit reached. It resets at midnight."
  `503 ai_paused`: "AI is paused right now. Logging without AI still works." `403`:
  "AI is not available for this account." The balance falls below 5 credits: a quiet
  line on the composer's AI actions.
- HA-72 **Usage.** Each call row shows credits with two decimals; the period headline is
  credits used. UL-06's dollar estimate is removed.
- HA-73 **Backups and sync** never contain credits, lots or purchases; the authoritative records live on
  the server and follow the account. NV-12a retains a local display-only summary, excluded from backups and sync. Local `usage_log.credits_micro` (UL-07) is
  device-local only and is excluded from local backups and Google Drive sync (see
  `decisions.md` 2026-12-16).

## Account, Terms and privacy

- HA-80 **No cash value.** Credits have no cash value, cannot be transferred, sold or
  exchanged, and are not refunded, except where Google Play's own refund process or the
  law requires it. A Play refund claws back credits (HA-56).
- HA-81 **Account deletion** forfeits all credits. Purchase and ledger records needed for
  accounting and tax are kept without the email or Google subject for 8 years after the end
  of the financial year of the purchase (BL-53, default answering HA-Q4, a CA confirms); AI
  request records are deleted with the account (GA-L2).
- HA-82 **Terms impact (TM-04).** A material Terms change, re-accepted before the first
  redemption or purchase (in phase 1, while `GA-05b..GA-05f` remains Draft, `GET /api/credits`
  reports `currentTermsVersion` and whether the account has accepted it, and
  `POST /api/credits/vouchers/redeem` requires `acceptedTermsVersion` matching the current
  Terms version when not yet recorded on the account, returning `409` `terms_required`
  otherwise):
  - remove the user's own Anthropic key and its charges from TM-02;
  - replace "free of charge, with any future paid feature only on new terms" with a
    credits section: what credits are, how they are charged per use with the rate card
    able to change for future requests, lots and expiry shown at purchase or redemption,
    no cash value, no transfer, no refunds except where Google Play or the law requires,
    clawback on refund, daily limits and pauses, forfeiture on account deletion or
    termination for breach, vouchers are promotional and revocable before redemption;
  - liability cap becomes the greater of INR 1,000 or what the user paid Ahaarly in the
    12 months before the claim;
  - Anthropic is Ahaarly's service provider for hosted AI.
  Arbitration, severability and the TM-03 carve-outs stay as they are.
  Phase 2 adds a second material change before sales start: clause 15 on purchases, expiry,
  refunds and an owed balance, with small changes to clauses 9, 10 and 19 (BL-71).
- HA-83 **Privacy Policy and Data safety.** Chat text, photos and health context sent for
  AI pass through Ahaarly's server to Anthropic and are not stored by Ahaarly;
  Anthropic's own retention terms apply. Ahaarly stores per-request usage records, credit
  balances, voucher redemptions, purchase history (phase 2) and per-account barcode
  lookup counts, and the operator can see an account's email and these records. Data
  safety adds purchase history and app interactions as collected and linked to the
  account (re-read Play's definitions when filling in the form, PL-Q18). Phase 2 wording and
  purposes: BL-72, BL-73.

## Server data (schema `credits`, PB-13)

`rate_card_versions`, `rate_card_models`, `settings_versions`, `accounts_credit` (balance
cache, debt, lock row), `lots`, `ledger_entries`, `ai_requests`, `vouchers`,
`voucher_redemptions`, `play_purchases`, `play_account_refs` and `play_events` (phase 2,
BL-08, BL-42, BL-50), `admin_adjustments`; hosted key ciphertext in the
admin schema. EF Core migrations as PB-04. Money-like amounts are `bigint` micro-credits;
USD prices are `numeric(12,6)`.

## Acceptance

- Phase 1: on the closed track and the site build, a tester with no Anthropic account
  redeems a voucher, logs a typed meal and a meal photo, sees the balance drop and each
  call's credits in Usage; a second redemption of a single-use code fails; the operator
  replaces the key in admin and the next request uses it without a deployment; the global
  cap pauses AI and quick entries still work.
- Phase 2 (M10b): a license tester buys each pack, logs a meal, sees the balance drop;
  a refunded test purchase claws back its credits. Full list: BL-85.

## Open

| ID | Question |
|---|---|
| HA-Q1 | Final pack prices. Default adopted 2026-12-21: the HA-51 prices, set in Play Console (the app shows Play's price, so a change needs no release). Play's service fee for India is 15% on the first USD 1M a year for enrolled developers (Play Console Help "Service fees", read 2026-12-21; the operator enrolled, checklist item 7). Still needed before sales open to everyone (M10c), not before building or testing: the CA's GST view (findings below, not tax advice) and the closed-test cost per meal. |
| HA-Q5 | A subscription with a monthly allowance next to packs. Later. |

Answered 2026-12-21 as defaults the operator can overrule: HA-Q3 expiring consumables are
allowed when disclosed before purchase ([43](43-play-billing.md) BL-70); HA-Q4 records are
kept 8 years after the end of the financial year without an account link (BL-53), which the
CA confirms with HA-Q1.

### HA-Q1 GST findings (researched 2026-12-16, not tax advice)

- **Google's role for developers located in India:** the developer determines and pays
  GST on sales to Indian users. Google, as the e-commerce operator, collects GST TCS
  (CGST Act section 52) and deducts income tax at source. A GSTIN is needed only by
  developers whom GST law requires to register; PAN (Aadhaar-linked for individuals) is
  required from everyone. Source: Google Payments Center "India tax information".
- **Registration threshold:** services suppliers register above ₹20 lakh aggregate
  turnover a year (₹10 lakh in special category states). Notification 65/2017-Central
  Tax waives compulsory registration for services supplied through an e-commerce
  operator below that threshold; app credits are not among the section 9(5) services
  it excludes. Turnover counts all supplies under the operator's PAN, probably the gross
  amount users pay rather than Google's payout.
- **Open risk, reverse charge:** Google says the developer pays any tax on the Play
  service fee but does not name the charging entity. If a foreign Google entity charges
  it, GST may be payable under reverse charge, and section 24(iii) then makes
  registration compulsory regardless of turnover. The same question applies to Anthropic
  and AWS charges for the service.
- **Pricing effect:** while unregistered, no GST comes out of a pack price (₹100 leaves
  about ₹85 after a 15% Play fee); once registered, 18% does. Income tax applies from
  the first rupee either way; Google's TDS counts toward it.
- **Questions for the CA before phase 2:** the Notification 65/2017 exemption below
  ₹20 lakh; reverse charge on Google's service fee and whether it forces registration
  from day one; the same for Anthropic and AWS; claiming Google's TCS and TDS; which
  turnover figure counts toward the threshold; and whether the 8-year record retention of BL-53 covers the
  GST and income-tax record periods.

## Idempotent redemption and catalog drafts (built after the fact, 2026-12-17)

- HA-84 Voucher redemption accepts an `Idempotency-Key` header (or a `requestId` in the
  body). A retry with the same key and the same code replays the first receipt instead of
  returning "already redeemed". A reused key with a different code is a new redemption.
  The cache is in memory and expires after 24 hours; after an API restart a retry gets the
  normal "already redeemed" answer even though the credits were granted. Two simultaneous
  requests with the same key are not merged; the second gets the normal error. *(test)*
- HA-85 Catalog draft submissions accept the same header and replay the stored draft id
  for the same user and key (SC-09). The draft daily quota resets at midnight IST.
- HA-86 Admin forms that credit a user or create a voucher carry a one-time request id; the
  server claims it atomically, so a double click or a replay applies the action once.
- HA-87 A hosted AI request that is cancelled by the client or times out is settled at
  the hold estimate when no output was measured (HA-14). A request dropped before the first
  byte can therefore cost the whole estimate. Terms clause 9 says so, and the privacy page says that mail to ahaarly.com passes through Cloudflare Email Routing (DM-12).
