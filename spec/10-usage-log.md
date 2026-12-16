# 10 Usage log

Status: Approved (Built except UL-07, which waits for spec 24; UL-05a implemented including LK-25 preview parity and LK-21 modal focus, CI/device/browser acceptance pending)

- UL-01 Every completed API response writes one `usage_log` row from its `usage` and
  `model` (spec 02), with purpose `chat`, `my_food`, or `title`. That includes each request
  of a lookup or correction loop (LT-04, SK-04) and responses that stop with `refusal` or
  `max_tokens`. Save the row when the response completes, before evaluating it or making
  the next request. Later failures, interruptions and retries leave completed calls
  in Usage. Requests that fail before a complete response write nothing. *(test)*
- UL-02 Settings > Usage has a period selector (**Today**, **7 days**, **30 days**,
  default 7 days). For the period it shows, top to bottom: the total tokens and call
  count as headline figures; a bar chart of total tokens per day (per hour for Today),
  one colour, with a recessive axis and the peak labelled; the token mix as a thin
  segmented bar (input, output, cache write, cache read) with a row per kind giving a
  colour swatch, tokens and share; a breakdown by purpose (chat, My Foods, title, ...)
  with calls and tokens; then the calls newest first, grouped by day, each row with
  time, purpose, model and input/output tokens. *(test: period totals and buckets)*
- UL-03 Cache read tokens are shown separately so I can see prompt caching working.
- ~~UL-04~~ Replaced by UL-06 and UL-07 (PL-Q16): no money amounts in v1.
- UL-06 **Estimated cost for own-key users (PL-Q16).** For calls made with the user's own
  key, Usage adds an estimated cost in US dollars for the period, and the average per
  logged meal, beside the token headline. The estimate multiplies each row's input,
  output, cache write and cache read tokens by that model's prices from a price table
  shipped with the app (`core/`, pure Kotlin, with tests). The table is copied from
  Anthropic's pricing page when a release is built and refreshed every release, never
  written from memory, and records the date it was checked. The release fails when that
  date is older than the tagged commit, so the pricing page is reviewed on the day of
  tagging, as part of the RL-21 preflight. A model missing from the
  table shows "cost not known" for its rows rather than a guess. The figure is labelled
  "Estimate. Anthropic's console shows what you are billed", with a link. No other
  currency is shown. A meal is one distinct food-day/meal-type group of confirmed
  food entries (including local/sync-failed entries); repeated snacks of the same type
  on one day count as one group. The average divides all period spend by these groups,
  including non-AI meals, not a per-request meal attribution. With unknown prices show
  a known subtotal and no average. With zero meals show no average. Current list rates,
  not historical invoices; five-minute cache writes, global standard Messages API.
  Haiku 5.5's long-context tier uses the sum of uncached and cached input tokens.
  *(test)*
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

## UL — Summary-first Usage presentation (approved 2026-12-14)
Estimated USD cost is primary with tokens, calls and average per logged meal as supporting metrics; preserve unknown/partial cost semantics, actual pricing source/version, denominator and exact values. Compact period control and existing chart, plain token mix rows, expandable By feature and API call history (collapsed initially), pricing methodology available on demand. Clear usage log is available via overflow with existing confirmation, failure and receipt. Preview should include cost fixtures or equivalent known/unknown calculation, explicitly synthetic, never imply provider invoice. Preserve all individual call/model/token/cost data and date/food-day semantics. Initial implementation committed in preview and Android; regression and physical-device acceptance tracked separately. Legal Terms still opens the authoritative browser document on Android; the preview links to it from a reading dialog. No new legal text or effective date inferred.

UL-06 (Approved visual refinement 2026-12-14): retain the full-width equal-weight three-option outlined single-choice segmented period control from native Usage, with a clear selected fill/check, 48dp targets and no overflow menu competing for its width. Place Usage options in the cost summary heading. Keep one filled cost-first summary with large actual amount and separate partial/unknown qualifier, compact estimate note and supporting Tokens, Calls and Average per logged meal with readable tabular values. Keep the existing native open chart and open Token mix (no nested card), consistent colour swatches, exact counts and percentages in distinct aligned columns. Use left-aligned section disclosure rows with trailing chevron for feature breakdown, call history and methodology. Preserve all period, pricing, selection, confirmation and empty/error behavior. Preview synthetic records remain explicitly illustrative. Acceptance: compare prior native and canonical preview layouts, verify equal width/no wrapping at normal 360/412px, accessible wrapping or stacking on enlarged text, swatches, open mix and disclosure alignment. Native and preview must implement one canonical hybrid, not alternative designs.

UL-05a / LK-21 implementation slice: Usage options and clear confirmation share a keyboard focus owner. Cancel is the safe initial target in the confirmation and becomes available again after a failed clear. Cancelling restores the overflow opener; a committed clear returns to the selected period (including stacked large-text selector), even if the usage list has not refreshed yet. Preview mirrors the focus journey. Regression coverage added for cancellation, busy/failure recovery and successful clear; CI and physical-device keyboard/TalkBack acceptance pending. No deletion scope, pricing or receipt changes.
