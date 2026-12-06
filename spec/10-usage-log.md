# 10 Usage log

Status: Approved

- UL-01 Every completed API call (chat, My Foods, chat title, day summary, profile) writes one `usage_log` row
  from the response's `usage` and `model` (spec 02). Failed calls write nothing.
- UL-02 Settings > Usage shows: totals for today, last 7 days and last 30 days (input,
  output, cache write, cache read tokens), then a list of calls newest first with time,
  purpose, model and tokens.
- UL-03 Cache read tokens are shown separately so I can see prompt caching working.
- UL-04 No money amounts in v1 (prices change; the console is the source of truth).
- UL-05 "Clear usage log" deletes all rows after a confirmation.
