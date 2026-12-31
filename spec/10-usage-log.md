# 10 Usage log

Status: Approved (UL-09 plain usage approved 2026-12-18; UL-07 implemented, UL-06 retired; UL-05a implemented including LK-25 preview parity and LK-21 modal focus, CI/device/browser acceptance pending)

- UL-01 Every completed API response writes one `usage_log` row from its `usage` and
  `model` (spec 02), with purpose `chat`, `my_food`, or `title`, or one of the purposes named in spec 24
  (including `chat_web_search`, spec 15 LT-12). That includes each request
  of a lookup or correction loop (LT-04, SK-04) and responses that stop with `refusal` or
  `max_tokens`. Save the row when the response completes, before evaluating it or making
  the next request. Later failures, interruptions and retries leave completed calls
  in Usage. Requests that fail before a complete response write nothing. *(test)*
- ~~UL-02~~ Replaced by UL-09 (2026-12-18): Usage no longer shows tokens, the token mix
  or model names. The period selector and the period totals and buckets carry over to UL-09.
- ~~UL-03~~ Retired by UL-09: cache tokens stay in `usage_log` for telemetry (RSI-01) but
  are not shown to users.
- ~~UL-04~~ Replaced by UL-06 and UL-07 (PL-Q16): no money amounts in v1.
- ~~UL-06~~ Replaced by UL-07 (24 HA-72): the user-facing USD estimate, average per logged
  meal, `CostPricingNote` and release pricing-date guard (`scripts/check_pricing_review.py`)
  are removed. A minimal internal reference table remains in `core/usage/UsagePricing.kt`
  solely for `LearningSummary` telemetry cost totals (`knownCostMicros`) and offline
  replay experiments (see `decisions.md` 2026-12-16).
- UL-07 **Credits, not dollars (24 HA-72).** With spec 24 phase 1 every call is hosted:
  each call row shows the credits it used with two decimals (`credits_micro`, filled from
  the server after settlement), and the period headline is credits used (two decimals).
  `GET /api/credits` (24 HA-15) returns `recentRequests` entries with `anthropicRequestId`
  and `chargedMicro`; on each summary refresh the app matches `anthropicRequestId` to
  `usage_log.request_id` and stores `credits_micro` locally. `credits_micro` is
  device-local and excluded from local backups and Google Drive sync (24 HA-73). UL-06's
  dollar estimate is removed from Usage; the rate card lives on the server (HA-21). Rows
  from before the switch (or before settlement arrives) keep their tokens and show no
  credits. *(test: period credit totals, settlement matching, backup/sync exclusion)*
- UL-08 The Credits page's approximate cost per action comes from the server (24 HA-24),
  not from a table in the app.
- UL-09 **Plain usage (2026-12-18).** Usage answers two questions: how many credits I
  used and where they went. It never names a Claude model and never shows tokens, cache
  counts or input/output splits; those stay stored in `usage_log` (UL-01) for telemetry
  and the learning metrics below. Top to bottom:
  1. The period selector: **Today**, **7 days**, **30 days**, default 7 days, unchanged.
  2. One summary card: "Credits used" with the period's settled credits as the headline
     (two decimals, "No AI requests yet" when the period has none, a dash when none has
     settled), Usage options in the heading, then one muted line with the request count
     and the balance, as "4 AI requests · Balance 82 credits". When some requests have not
     settled yet, a second muted line says "1 request is still being counted."
  3. "Credits per day" (per hour for Today): one-colour bars of settled credits on the
     food day (midnight to midnight, DC-03), peak labelled, tap a bar to read it ("Mon 14 Dec · 1.20
     credits"). Unsettled requests add nothing to the bars.
  4. "Where credits went", always open: a thin segmented bar and four rows, each with a
     swatch, the feature, its credits and its share. The features group the purposes:
     **Chat** (`chat`, `chat_label_text`, `chat_label_image`), **My Foods** (`my_food`,
     `my_food_label_text`, `my_food_label_image`), **Web searches**
     (`barcode_web_search`, `chat_web_search`) and **Chat titles** (`title`). An unknown purpose counts as
     Chat. A feature with nothing in the period shows 0.00 and 0%.
  5. "Request history", collapsed at first: the requests newest first, grouped by day,
     each one row with its time and feature on the left and its credits on the right, or
     "Counting" when it has not settled. Separators only between rows of a day (LK-34).
  6. With no requests in the period: "No AI requests in this period."
  Clear usage log (UL-05, UL-05a) is unchanged, except that its confirmation says "This
  clears the usage history on this phone. Your credits and food logs stay as they are."
  The preview mirrors this with synthetic rows. *(test: feature grouping and credit
  totals, no model or token text on Usage)* Terms impact: none; display only, no new data
  or flow.
- UL-05 "Clear usage log" deletes all rows after a confirmation.
- UL-05a **Reliable clear feedback (LK-19).** Keep the confirmation open while the
  local deletion is running and show "Clearing…" immediately. Disable duplicate
  confirmation and dismissal until it completes. On failure keep the confirmation
  open, show a retryable error, and allow Cancel or another attempt. Close only after
  the database deletion returns successfully and show "Usage log cleared." The
  operation deletes usage rows only, not food logs or chats. Announce progress and
  failure with a polite accessibility live region. *(test: confirm, busy guard,
  failure, retry, dismissal, success feedback)*

## Learning metrics (planned)

RSI-01..03 ([spec 33](33-ai-continuous-improvement.md)) extends OB-L2 and reuses usage rows and CL-18 provenance. Aggregate requests/tokens/cost, attempts, latency and outcomes per skill without uploading raw rows/content. Distinguish cost per successful task from cost per call; worker uses operator budget, not user credits/BYOK.

RSI-21/26 ([spec 33](33-ai-continuous-improvement.md)): distinguish actual provider requests from skipped reasoning callbacks, include fallback overhead, and compare total tokens/cost and p50/p95 latency per successful task. Keep background memory/embedding experiment cost in operator budget, not user credits; aggregate only.

LR-10: completed label OCR provider requests have purpose `chat_label_text`,
`chat_label_image`, `my_food_label_text` or `my_food_label_image` (displayed separately
in Usage). Existing MR-08 model routing remains independent. Local OCR-only reviews
do not create API usage rows; their local source marker records the path. Mixed
photo/chat requests include all request tokens, not a label-only cost allocation.

UL-05a / LK-25/26 preview acceptance slice: clear retains the confirmation while a simulated local write runs, locks repeat activation and dismissal, preserves rows on failure, and provides retry or Cancel. A committed clear removes usage rows across all periods only and announces a persistent success receipt on Usage. Synthetic storage and failure modes; no real writes. Regression tests added; CI and manual browser acceptance pending.

## UL — Summary-first Usage presentation (approved 2026-12-14, layout replaced by UL-09)
Estimated USD cost is primary with tokens, calls and average per logged meal as supporting metrics; preserve unknown/partial cost semantics, actual pricing source/version, denominator and exact values. Compact period control and existing chart, plain token mix rows, expandable By feature and API call history (collapsed initially), pricing methodology available on demand. Clear usage log is available via overflow with existing confirmation, failure and receipt. Preview should include cost fixtures or equivalent known/unknown calculation, explicitly synthetic, never imply provider invoice. Preserve all individual call/model/token/cost data and date/food-day semantics. Initial implementation committed in preview and Android; regression and physical-device acceptance tracked separately. Legal Terms still opens the authoritative browser document on Android; the preview links to it from a reading dialog. No new legal text or effective date inferred.

UL-06 (Approved visual refinement 2026-12-14; UL-09 replaces the token metrics, Token mix and per-call model and token lines, and keeps the period control, summary card shape, chart style, swatch rows and disclosure rows): retain the full-width equal-weight three-option outlined single-choice segmented period control from native Usage, with a clear selected fill/check, 48dp targets and no overflow menu competing for its width. Place Usage options in the cost summary heading. Keep one filled cost-first summary with large actual amount and separate partial/unknown qualifier, compact estimate note and supporting Tokens, Calls and Average per logged meal with readable tabular values. Keep the existing native open chart and open Token mix (no nested card), consistent colour swatches, exact counts and percentages in distinct aligned columns. Use left-aligned section disclosure rows with trailing chevron for feature breakdown, call history and methodology. Preserve all period, pricing, selection, confirmation and empty/error behavior. Preview synthetic records remain explicitly illustrative. Acceptance: compare prior native and canonical preview layouts, verify equal width/no wrapping at normal 360/412px, accessible wrapping or stacking on enlarged text, swatches, open mix and disclosure alignment. Native and preview must implement one canonical hybrid, not alternative designs.

UL-05a / LK-21 implementation slice: Usage options and clear confirmation share a keyboard focus owner. Cancel is the safe initial target in the confirmation and becomes available again after a failed clear. Cancelling restores the overflow opener; a committed clear returns to the selected period (including stacked large-text selector), even if the usage list has not refreshed yet. Preview mirrors the focus journey. Regression coverage added for cancellation, busy/failure recovery and successful clear; CI and physical-device keyboard/TalkBack acceptance pending. No deletion scope, pricing or receipt changes.
