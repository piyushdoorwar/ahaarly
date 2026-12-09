# 24 Hosted AI and credits

Status: Draft. Direction is agreed; details are settled when this is picked up, after the
Play launch (spec 23) and after OB-L2 has measured real usage.

Today every Claude call goes from the phone with the user's own API key ([06](06-claude.md)).
Later, users can buy credits in the app and use Ahaarly without an Anthropic account.
Credits only feel worth buying if they last, so cost control comes before pricing.

## Agreed direction

- HA-01 **Bring your own key stays.** It remains a free option in AI setup for users who
  have an Anthropic key. Credits are the default for everyone else.
- HA-02 **Claude calls move to the Ahaarly API for credit users.** The API holds
  Ahaarly's Anthropic key, applies the same routing (MR-01 to MR-08), skills and validators
  (spec 22), meters tokens per request, and debits the user's credit balance. The phone
  never holds Ahaarly's key. Request and response bodies are never logged (CL-15).
- HA-03 **Google Play Billing sells credits.** Play requires its billing system for
  digital goods bought in a Play app. Credits are consumable in-app products; the API
  verifies each purchase token with Google before adding credits, and grants each
  purchase once.
- HA-04 **Credits are shown per action, not per token.** The app shows estimated costs such
  as "typed meal: 1 credit", "photo log: 3 credits", with the balance always visible in
  AI setup and before a photo is sent when the balance is low. The API still meters actual
  tokens; the action prices are set from OB-L2 data so the average holds.
- HA-05 **Measure before pricing.** OB-L2 (AI cost per message) ships and runs for real
  usage before any price is set.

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
| HA-Q1 | Credit packs, prices, and whether new accounts get free starter credits. |
| HA-Q2 | Whether a subscription with a monthly credit allowance is offered next to packs. |
| HA-Q3 | Refund and expiry rules for unused credits, consistent with Play's policies. |
| HA-Q4 | Whether chats sent through the API pass through any server storage (default: none, as today). |
| HA-Q5 | Privacy policy and Data safety changes for server-side AI processing. |
