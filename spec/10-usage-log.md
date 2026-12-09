# 10 Usage log

Status: Approved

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
- UL-04 No money amounts in v1 (prices change; the console is the source of truth).
- UL-05 "Clear usage log" deletes all rows after a confirmation.
