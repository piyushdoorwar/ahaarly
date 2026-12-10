# 24 Hosted AI and credits

Status: Draft. Scheduled as milestone M10b: built and tested during the Play closed test
(M10) and on sale from the open beta (M10c, [00 Product](00-product.md)). The design
below is agreed; prices and billing rules (HA-Q1..HA-Q5) are settled from closed-test
usage data (OB-L2) before release.

Today every Claude call goes from the phone with the user's own API key ([06](06-claude.md)).
Later, users can buy credits in the app and use Ahaarly without an Anthropic account.
Credits only feel worth buying if they last, so cost control comes before pricing.

## Agreed direction

- HA-01 **Bring your own key stays.** It remains a free option in AI setup for users who
  have an Anthropic key. Credits are the default for everyone else.
- HA-02 **A thin proxy, not a second copy of the logic.** The app keeps all request
  assembly, routing (MR-01 to MR-08), skills and validators (spec 22). It builds the same
  request either way and sends it to Anthropic with the user's key, or to
  `POST /api/v1/ai/messages` with the user's session for credits. The proxy only:
  - checks the request: models from the routing tiers only, Ahaarly's tool names only,
    a cap on input size and `max_tokens`, no server tools beyond those the app uses;
  - checks the balance and the per-user limits (HA-14) before forwarding;
  - adds Ahaarly's Anthropic key and forwards, streaming the response back unchanged;
  - meters the tokens from the response usage and debits the balance.
  The phone never holds Ahaarly's key. Request and response bodies are never stored or
  logged (CL-15); only per-request token counts, model and cost are kept with the
  account. *(test: a request with another model, an unknown tool or an oversized body is
  rejected with `400`)*
- HA-03 **Google Play Billing sells credits.** Play requires its billing system for
  digital goods bought in a Play app. Credits are consumable in-app products; the API
  verifies each purchase token with Google before adding credits, and grants each
  purchase once.
  Users pay with whatever methods Google Play offers them (in India, for example UPI,
  cards and Play balance); Ahaarly never handles payment details. Set up the Play Console
  payments (merchant) profile early in M10, since its verification can take days, and
  test purchases with license testers on the internal and closed tracks. The open beta
  (M10c) starts with credits on sale.
- HA-04 **Credits are shown per action, not per token.** The app shows estimated costs such
  as "typed meal: 1 credit", "photo log: 3 credits", with the balance always visible in
  AI setup and before a photo is sent when the balance is low. The API still meters actual
  tokens; the action prices are set from OB-L2 data so the average holds.
- HA-05 **Measure before pricing.** OB-L2 (AI cost per message) ships and runs for real
  usage before any price is set. The closed test (M10) provides the first data.
- HA-06 **Starter credits.** Every new account gets a small free balance, sized from
  measured cost to cover about a week of typical use. One grant per Google account and
  per device (a device check through the Play Integrity API; check its current terms when
  building). Starter credits let new users try the AI before paying, and let Play
  reviewers test it without a key: once credits are on sale in the open beta (M10c), PL-02's review key is retired.
  A daily budget for starter grants (configuration, starting from measured cost) caps
  what free credits can cost; when it is used up, new accounts get their starter credits
  the next day and are told so.
- HA-07 **Play build only at first.** Play Billing works only in the `play` flavor
  (UP-09). The `site` build keeps bring-your-own-key and quick entries; another payment
  provider for the site is a later decision.
- HA-08 **Small packs first.** Offer low entry prices (in the range of ₹99 and ₹299) as
  well as a larger pack, since a large first purchase converts poorly in India. Exact
  amounts come from HA-05 and must cover Anthropic cost, Play's fee and taxes.

## Cost levers, in expected order of savings

- HA-10 Skip Claude when the answer is known: barcode catalog hits (spec 27), and quick
  entries read by fixed rules: drinks with a volume, stated calories, and exact saved
  food matches ([14 Logging without AI](14-chat-interaction.md#logging-without-ai)).
- HA-11 Route by need (MR-03): the fast tier for text, the deep tier only for photos and
  escalations.
- HA-12 Smaller meal photos: send meal photos at a lower resolution than label and
  packaging photos, since image tokens grow with pixel count. Measure estimate quality
  before and after.
- HA-13 Keep prompt caching effective (CL-01) and the replayed history short (spec 14's
  12-exchange window; revisit the window size with OB-L2 data).
- HA-14 Per-user daily limits on the API to cap abuse, with a clear message when reached.

## Open for later

| ID | Question |
|---|---|
| HA-Q1 | Credit packs and prices (HA-08), and the size of the starter grant (HA-06). |
| HA-Q2 | Whether a subscription with a monthly credit allowance is offered next to packs. |
| HA-Q3 | Refund and expiry rules for unused credits, consistent with Play's policies. |
| HA-Q4 | Answered by HA-02: requests pass through the proxy without being stored or logged. |
| HA-Q5 | Privacy policy and Data safety changes for server-side AI processing. |
