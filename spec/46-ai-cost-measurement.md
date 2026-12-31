# 46 AI cost measurement and pack margin

Status: Approved 2026-12-22, harness built 2026-12-22, not run (CM-01..CM-16); not in v0.27.0 unless
the operator says so. It must run and pass **before the Play credit products are created**
(operator checklist B3). This answers TC-Q1 and gives TK-Q1 its evidence.

The operator outcome: "Before I sell a credit, I know what each action costs me in rupees,
what I receive for it, and that the difference is enough."

## What is already known, and what is not

A request is charged its token and search cost at Anthropic's list prices, at 100 credits
per US dollar (24 HA-21, HA-23). So **one credit is one US cent of Anthropic cost**, and the
margin on a sold credit depends on pack price, Play's fee, tax and the exchange rate, not on
how many tokens a meal uses. That holds only while the rate card matches Anthropic's prices
and requests are charged what they cost. Token use decides something else: how many meals a
pack buys. Neither has been measured. The figures in [open questions](open-questions.md)
(2026-12-09, about 20,000 tokens a chat call) predate hosted AI, model routing and the cache
changes of CL-20.

## Prices checked

Anthropic's [pricing page](https://platform.claude.com/docs/en/about-claude/pricing), read
2026-12-22, USD per million tokens. They equal rate card version 1 (HA-23).

| Model | Input | Cache write 5m | Cache write 1h | Cache read | Output |
|---|---|---|---|---|---|
| Claude Haiku 5.5, prompt up to 100,000 tokens | 0.10 | 0.125 | 0.20 | 0.01 | 0.50 |
| Claude Haiku 5.5, prompt over 100,000 tokens | 0.50 | 0.625 | 1.00 | 0.05 | 2.50 |
| Claude Sonnet 5.5 | 2.00 | 2.50 | 4.00 | 0.10 | 10.00 |

- Web search: USD 10 per 1,000 searches, plus the tokens of the results. A search that errors
  is not billed. Token counting is free and is an estimate that ignores caching
  ([token counting](https://platform.claude.com/docs/en/build-with-claude/token-counting)).
- [Prompt caching](https://platform.claude.com/docs/en/build-with-claude/prompt-caching):
  default life 5 minutes, refreshed by each hit, counted from the start of the request;
  minimum cacheable prompt 512 tokens on both models; at most 4 breakpoints, each looking
  back at most 20 positions; order tools, system, messages, and a change invalidates that
  level and later ones; adding or removing images invalidates the messages level. Usage
  reports `cache_creation_input_tokens`, `cache_read_input_tokens` and `input_tokens`.
- Google Play ([service fees](https://support.google.com/googleplay/android-developer/answer/112622),
  read 2026-12-22): 15% on the first USD 1M a year for enrolled developers in markets where
  the new fees have not rolled out. The page gives new structures for some countries (20%
  plus a 5% billing fee for new installs) and says updated fees will reach all markets,
  without an India date or figure.

## Measurement

- CM-01 **Harness.** A local, opt-in test in test code only, started by a script like the
  live check (CL-05f), never in CI and never part of the app. It builds every request with
  the app's own request code, so prompt, tools, routing, effort and `max_tokens` are the
  shipped ones. Without its opt-in variable it does nothing and spends nothing. *(test: a
  plain unit test run makes no network call)*
- CM-02 **Credentials.** It takes, from named environment variables, the operator's own
  Anthropic key (test code only, for token counting and direct runs, as the live check does)
  and a test account session (for runs through the hosted proxy, which show the credits
  actually charged). Both are needed for a pass. Neither is printed or written.
- CM-03 **Invented data only.** Profile, saved foods, chats, labels and catalog rows are
  invented and in the repo. Photos are generated, or taken by the operator for this run and
  kept outside the repo, at the size the app sends. No personal log, no real user's data.
- CM-04 **Output is counts only.** Scenario id, model, cache state, token counts by kind,
  search count, computed USD, charged micro-credits, stop reason and elapsed time. Never a
  request or response body, image, header, key or session token (CL-15). *(test: a fixture
  run's output file holds only these fields)*
- CM-05 **Block sizes.** With token counting, on both models, report each block by adding one
  at a time: tool definitions; static instructions; profile block; saved foods (0, 10, 40);
  history (0, 6 and 12 invented exchanges); the new typed message; one photo; label OCR
  text; a lookup result at the 4,000 character trim (LT-03); a meal plan digest. State which
  blocks are sent on every call.
- CM-06 **Cache states.** Each chat scenario runs: **cold** (an invented marker inside the
  instruction block so nothing is cached), **shared warm** (tools and instructions cached,
  per-user part new, the usual first call of a meal, CL-20e) and **warm** (repeated within 5
  minutes with one more turn). The state is confirmed from the usage fields; a run whose
  cache fields do not match is marked invalid and repeated.
- CM-07 **Scenarios.** Each at least 3 times; the report gives median and highest.

  | Id | Action | Route |
  |---|---|---|
  | S1 | Typed meal, new user (no saved foods, no history) | fast |
  | S2 | Typed meal, heavy user (40 saved foods, 12 exchanges, full profile) | fast |
  | S3 | Correction of S2 ("actually 3") | fast |
  | S4 | Meal photo, heavy user | deep |
  | S5 | Escalation after failed corrections (MR-05), whole message | fast then deep |
  | S6 | Label photo read as OCR text | fast |
  | S7 | Label photo sent as an image | deep |
  | S8 | Barcode web search, one that searches as often as allowed (SC-06) | fast |
  | S9 | A message with one lookup round (all its requests) | fast |
  | S10 | Meal plan for a day in the planner chat, with digest | as routed |
  | S11 | My Foods draft from text, and from one photo | fast, deep |
  | S12 | Chat title | fast |
  | S13 | Chat web search from the card (LT-12), once built | fast |

  S5 runs fast, then fast at high effort (MR-13). The photo routes (S4, S7, S11) follow MR-12: photos are on fast from 2026-12-31, so S4, S7 and the S11
  photo draft are measured on fast.

  A barcode found in My Foods or the catalog, a label read by rules and a quick entry make
  no AI request; the report lists them as 0 credits after checking that no request is made.
  An **action** is everything one user message triggers, including lookups, corrections and
  the title.
- CM-08 **Spend cap.** **Default:** the run stops at USD 3 of computed cost and reports what
  is missing as incomplete, which is not a pass.
- CM-09 **Prices on the day.** The operator or developer re-reads the three official pages
  above, records the date and prices in the report input, and the harness fails when they
  differ from the active rate card. *(test)*

## The calculation

- CM-10 **Per action.** `usd` = sum of tokens by kind times the official price (the long
  Haiku prices when the whole prompt is over 100,000) plus searches times 0.01.
  `rupees = usd x FX x (1 + forex markup) x (1 + unrecovered tax on the invoice)`.
  `credits` = the charge the proxy reports. *(test: worked example)*
- CM-11 **Per pack**, for each row of HA-51, price `P` including tax, credits `C`:
  `net per credit = P x (1 - Play fee - tax share) / C`, where `tax share` is `g / (1 + g)`
  when GST-registered and 0 when not; `cost per credit = 0.01 x FX x (1 + markup) x (1 + t)`;
  `margin = (net - cost) / net`. *(test: the table below)*

  | Input | Default the operator can overrule |
  |---|---|
  | FX | The RBI reference rate on the day of the run (example below: 92.37, 18 December 2026, from an [archive mirror](https://www.msei.in/markets/Currency/Historical-Data/RBIReferenceRateArchives.aspx)) |
  | Forex markup on the card paying Anthropic | 3%, replaced by the card's real figure |
  | Play fee | 15% of the tax-inclusive price |
  | GST `g` | 18% when registered (24, HA-Q1 findings) |
  | Unrecovered tax `t` on Anthropic's invoice | Not registered: 18%. Registered: 0 (input credit). Both need the CA (CM-Q1) |

  Arithmetic at these defaults (not a measurement):

  | Pack | Revenue per credit (INR) | Margin, not registered | Margin, registered | Registered, fee 25% |
  |---|---|---|---|---|
  | 30 for 100 | 3.33 | 60.4% | 59.1% | 52.2% |
  | 200 for 500 | 2.50 | 47.2% | 45.4% | 36.3% |
  | 500 for 1,000 | 2.00 | 34.0% | 31.8% | 20.4% |

## Pass or fail

- CM-12 **Margin.** **Default:** every pack on sale has a margin of at least **30%** in both
  tax cases at the 15% fee. It covers what is not in the sum: the server, free voucher
  credits, refunds after credits are spent (HA-56), requests Anthropic bills that Ahaarly
  releases, and exchange movement. The 25% fee column is reported; **Default:** below 15%
  there is a warning. *(test)*
- CM-13 **Fidelity.** For every scenario run through the proxy, charged credits are between
  **100% and 110%** of `usd x 100` computed from the provider's usage (**Default**). Below
  100% the service pays more than it charges; above 110% the user is overcharged. *(test)*
- CM-14 **Value, reviewed not failed.** The report gives, per pack, how many cold and warm
  S1, S4 and S6 actions it buys, and a reference day (**Default**: 3 typed meals, one of them
  cold, 1 cold meal photo, 1 correction) in credits against the pack's validity. **Default:**
  the operator must accept it in writing when the 30-credit pack buys fewer than 10 cold
  meal photos, or when a heavy user's reference day would spend the 500 pack in under 30
  days.
- CM-15 **On failure, before any Play product exists.** In this order: correct the rate card
  and re-run (fidelity); cut a large token block (CL-20b, CL-20c), with their matched quality
  test, and re-run (value); change the pack's credits or price in spec 24 HA-51 and BL-06,
  spec first (margin); or do not create that product. Product ids name their credit count and
  are never reused, which is why this comes before B3. Selling stays `off` until a pass is
  recorded.
- CM-16 **Record and repeat.** The pass or fail, date, prices, inputs and per-action medians
  go into `decisions.md`, numbers only; HA-23 gets the checked date. Re-run when a model,
  price, prompt version that changes block sizes by more than 10%, pack, fee, tax status or
  the exchange rate (by more than 10%) changes, and **before M10c**, when the operator also
  compares one month of Anthropic's invoice with the credits charged (admin) and records the
  ratio.

## Impact

Terms: none (no user-visible change; a change of price or credits follows CM-15 and its own
spec edit). Data safety and Health Connect: none. Architecture (ARCH-01): none; a local test
harness using the existing proxy flow.

## Open

| ID | Question | Proposed default |
|---|---|---|
| CM-Q1 | For the CA with HA-Q1: does Anthropic's invoice carry GST or reverse charge, is it recoverable, and is Play's fee computed on the tax-inclusive price? | Use the CM-11 defaults, which assume the worse case |
| CM-Q2 | Is 30% the right floor? The 500 pack passes it by under 2 points once registered, and would not at a 25% fee. | Keep 30%; revisit the 500 pack's price or credits if Play announces an India fee |
