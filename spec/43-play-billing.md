# 43 Google Play Billing credit packs

Status: Approved 2026-12-21 (BL-01..BL-85; gaps found while building resolved the same day,
`decisions.md` 2026-12-21 "Play Billing build clarifications (spec 43)"). Built 2026-12-21 in
the server, app, UI preview, deploy wiring and diagrams; CI passed 2026-12-21 (Android build, tests and lint; backend and preview tests); operator steps B1..B13 and
the M10b acceptance (BL-85) pending. Details phase 2 of [24](24-hosted-ai-credits.md)
(HA-50..HA-58) and answers PL-Q23 and PB-Q1. Every value marked **Default** is the product
owner's choice and the operator's to overrule (`decisions.md` 2026-12-21).

In the version of Ahaarly installed from Google Play, a person can buy a pack of credits
through Google Play's billing system. Google Play takes the payment; Ahaarly's server checks
the purchase with Google, adds the credits to the right Ahaarly account exactly once, and then
tells Google the purchase was used. Refunds and chargebacks take the credits back.

The user outcome: "When I run out of credits, I can buy more in the app with the payment
methods Google Play offers me (including UPI), see the price and how long the credits last
before I pay, and get the credits on my account even if the app closes or my payment takes a
while."

The operator outcome: "Sales start working the moment I finish the Play Console and Google
Cloud steps, I can stop selling from admin without a release, and every purchase, refund and
clawback is visible per account."

## Fixed by the operator (2026-12-21)

- Play Billing is built before go-live, early enough to test and stabilise it on a Play track
  (M10b), not after production is ready (PL-Q23).
- Play's billing protections go on with it.
- Store listing device checks ("Prevent installs on risky devices") stay off for now.
- The product owner makes every other default decision.

## Sources (official, read 2026-12-21)

- Play Billing Library release notes: https://developer.android.com/google/play/billing/release-notes
- Library version deadlines: https://developer.android.com/google/play/billing/deprecation-faq
- Integrate the library: https://developer.android.com/google/play/billing/integrate
- `BillingFlowParams.Builder`: https://developer.android.com/reference/com/android/billingclient/api/BillingFlowParams.Builder
- `ProductDetails.OneTimePurchaseOfferDetails`: https://developer.android.com/reference/com/android/billingclient/api/ProductDetails.OneTimePurchaseOfferDetails
- Response codes: https://developer.android.com/google/play/billing/errors
- One-time purchase lifecycle: https://developer.android.com/google/play/billing/lifecycle/one-time
- Getting ready (RTDN set-up, payments profile): https://developer.android.com/google/play/billing/getting-ready
- RTDN reference: https://developer.android.com/google/play/billing/rtdn-reference
- Fight fraud and abuse: https://developer.android.com/google/play/billing/security
- Testing: https://developer.android.com/google/play/billing/test
- `purchases.productsv2`: https://developers.google.com/android-publisher/api-ref/rest/v3/purchases.productsv2
  and `getproductpurchasev2`: https://developers.google.com/android-publisher/api-ref/rest/v3/purchases.productsv2/getproductpurchasev2
- `purchases.products.consume`: https://developers.google.com/android-publisher/api-ref/rest/v3/purchases.products/consume
- `orders`: https://developers.google.com/android-publisher/api-ref/rest/v3/orders
- Voided Purchases API: https://developers.google.com/android-publisher/voided-purchases and
  https://developers.google.com/android-publisher/api-ref/rest/v3/purchases.voidedpurchases
- Pub/Sub push authentication: https://docs.cloud.google.com/pubsub/docs/authenticate-push-subscriptions
- Pub/Sub push delivery: https://docs.cloud.google.com/pubsub/docs/push
- Play Payments policy: https://support.google.com/googleplay/android-developer/answer/9858738
- Product types: https://support.google.com/googleplay/android-developer/answer/16431770
- Service fees: https://support.google.com/googleplay/android-developer/answer/112622
- Protected with Play: https://support.google.com/googleplay/android-developer/answer/13857328

What these say, as used below. The newest library listed is 9.2.1 (2026-12-08); version 8 is
the oldest Play still accepts, until 31 Aug 2027. Pending transactions for one-time products
must be enabled and supported. The app should verify every purchase on its backend before
granting anything, grant only in the `PURCHASED` state, and acknowledge "within three days so
that the purchase isn't automatically refunded"; for consumables with a backend Google
recommends the server's `purchases.products.consume`, which "also acknowledges the purchase".
`queryPurchasesAsync` should run when the connection is set up and in `onResume()`. The
obfuscated account id is "limited to 64 characters" and must not hold PII in cleartext
("Storing PII in this field results in purchases being blocked"). "purchaseToken is globally
unique, so you can safely use this value as a primary key"; "Don't use orderId to check for
duplicate purchases ... not all purchases generate an orderId". RTDN messages "tell you only
that the purchase state changed", so the server calls the API for the state. Voided purchases
can be listed only for the past 30 days. Push subscriptions carry a Google-signed OpenID
Connect JWT whose `email` and `aud` the endpoint must check. The Payments policy requires Play
billing for in-app digital items and that developers "clearly and accurately inform users
about the terms and pricing"; it says nothing about expiry of purchased items. For India
("all other markets") the service fee is 15% on the first USD 1M a year for enrolled
developers (the operator enrolled, checklist item 7). Purchases by license testers are free,
and an unacknowledged test purchase is refunded after 3 minutes.

Not readable or not documented: the four items behind "Play Billing protection" in Protected
with Play (the help page lists none, BL-74, BL-Q1); the exact Play Console permission names
the server's service account needs beyond **View financial data** (operator checklist B4);
the size of a purchase token (BL-Q2); whether `consume` is idempotent; Google Maven (to
confirm 9.2.1 is published), which `dl.google.com` blocks from this machine.

## Scope

- BL-01 **Play build only.** Only the `play` flavor (UP-09), debug and release, depends on the
  Play Billing Library (`com.android.billingclient:billing`, a `playImplementation`
  dependency) and shows any purchase option. The `site` flavor has no billing dependency and
  never shows **Buy credits** (HA-50). The developer pins the library from its release notes
  page (9.2.1 on 2026-12-08) after confirming it on Google Maven, and uses
  `Purchase.getProductsList()`, not the methods 9.2.1 deprecated. *(test: the `siteRelease`
  runtime classpath has no `com.android.billingclient`; the `playRelease` one has it)*
- BL-02 **What is sold.** Consumable one-time products only, each one pack of credits (HA-51).
  No subscriptions (HA-Q5), no offers or discounts at launch, no rewards. Each product has one
  purchase option. Play promo codes, if the operator ever issues them, work like a purchase
  (BL-33 grants them to the account that sends them). **Default.**
- BL-03 **Nothing is granted on the phone.** Only the server adds credits, and only after
  Google's Play Developer API says the purchase is `PURCHASED` (BL-32). The app never calls
  `consumeAsync` or `acknowledgePurchase`; the server consumes (BL-35). The balance the app
  shows always comes from the credits summary (HA-15).
- BL-04 **Nothing waits on the operator's console steps.** Until the operator has done the
  steps in the operator checklist (B1..B13), the build and the API run normally: the credits
  summary carries no `playBilling` (BL-07), so no **Buy credits** appears anywhere, and the
  purchase endpoint answers `503 purchases_unavailable` (BL-30). Each part starts working when
  its step is done, without a release.

## Configuration

- BL-05 **Server values and the selling switch.** From the VM, all optional (RL-07a; the
  release never fails when they are missing):
  - `PlayBilling:ServiceAccountJson`, a secret: the JSON key of the service account invited in
    Play Console for billing (BL-46);
  - `PlayBilling:Secret`, a secret: at least 32 random bytes, base64; the source of the account
    reference key (BL-08) and the token encryption key (BL-38);
  - `PlayBilling:RtdnPushEmail`, not secret: the email of the service account the Pub/Sub push
    subscription signs as (BL-40);
  - `PlayBilling:RtdnAudience`, not secret, default `https://ahaarly.com/api/play/rtdn`.
  Admin settings, versioned with a required reason like HA-35:

  | Setting | Default |
  |---|---|
  | Sell credit packs | `off` (the other values are `testers` and `on`) |
  | Tester emails (for `testers`) | empty |
  | Credit pack table | HA-51 (BL-06) |
  | Token wait for purchases (Play Integrity) | 2,000 ms (BL-60) |

  Editor limits (**Default**, added 2026-12-21): the tester list holds at most 200 emails; the
  pack table holds at most 50 rows; the purchase token wait is 100 to 3,000 ms, the same range
  the app clamps to (BL-60). A save outside a limit is refused with the reason and creates no
  new version. *(test: 201 emails, 51 rows, 99 and 3,001 ms refused; 200, 50, 100 and 3,000
  accepted)*
  The service is **configured** when the service account JSON parses with a `client_email`
  and `private_key`, and the secret decodes to at least 32 bytes. The **effective state** is:
  `off` when the setting is `off`; `not_configured` when it is not `off` and the service is not
  configured; otherwise `testers` or `on`, as set. Changing a setting applies within 5 minutes
  without a deployment. Notifications (RTDN) are configured separately: when
  `PlayBilling:RtdnPushEmail` is missing, purchases still work through the app, the retry job
  and the voided poll, and admin warns (BL-55). *(test: `PlayBillingState.Effective(setting,
  serviceAccountReadable, secretValid)` gives `off` for `off` whatever the values; for
  `testers` and `on`, `not_configured` when either value is missing or invalid and the setting
  otherwise)*
- BL-05a **Who is offered packs.** `PlayBillingState.IsOffered(effective, accountEmail,
  testerEmails, aiBlocked)` is true only when the effective state is `on`, or it is `testers`
  and the account's sign-in email, normalised as HA-45, is in the tester list (each entry
  normalised the same way); and the account's hosted AI is not blocked (HA-35). **Default:**
  `off` until the operator chooses `testers` for M10b and `on` for the open beta (M10c), so no
  closed tester can pay real money by accident. *(test: each state with and without the email
  in the list, case and spaces ignored, blocked account false)*
- BL-06 **Credit pack table.** The server's table of what each product id grants is a
  versioned admin setting: product id, credits (whole, 1 to 10,000), validity in days (30, 60
  or 90), and active (yes or no). Version 1 is HA-51 (`credits_trial_30` 30 credits 30 days,
  `credits_200` 200 credits 60 days, `credits_500` 500 credits 90 days, all active). A product
  id matches `[a-z0-9][a-z0-9_.]{0,63}` and appears once per version. Only active products are
  offered (BL-07). A grant uses the credits and validity of the product id's row in the newest
  version that lists it, active or not: when the version active at grant time lists the
  product, even marked inactive, its values there apply; when that version no longer lists it,
  the newest earlier version that lists it applies, so a withdrawn pack bought earlier still
  grants. The active flag only decides what is offered, never what a grant gives (clarified
  2026-12-21). A product id never defined in any version is unknown (BL-33). Prices are not in
  this table: the operator
  sets them in Play Console and the app shows Google Play's price (BL-13). *(test: validation
  of each field; grant lookup for an active, an inactive and an unknown product)*
- BL-07 **The app learns what to sell from the credits summary.** `GET /api/credits` (HA-15)
  adds:
  - `playBilling`: when `IsOffered` is true, `{"accountRef": "<BL-08>", "packs":
    [{"productId": "credits_200", "credits": 200, "validityDays": 60}, ...]}` with the active
    packs in table order; otherwise `null`;
  - `pendingPurchases`: always present, the account's purchases in state `pending` (BL-51),
    each `{"productId", "since"}` (first seen, ISO 8601 UTC), oldest first, at most 10;
  - in `integrity` (PI-06), when it is not null, `purchaseWaitMs` (BL-60).
  The account reference is created and stored the first time `playBilling` is returned for
  the account (BL-08). *(test: summary for each effective state, tester and non-tester,
  blocked account, a pending purchase)*
- BL-08 **Account reference (`obfuscatedAccountId`).** The server derives one value per
  account and stores it in `credits.play_account_refs` (account id unique, reference unique,
  created at). Derivation: `refKey = HKDF-SHA-256(ikm = PlayBilling:Secret bytes, salt =
  empty, info = "ahaarly-play-account-ref-v1", length 32)`; `accountRef =
  base64url-without-padding(HMAC-SHA-256(refKey, UTF-8 of the account id as a lowercase
  hyphenated UUID))`, 43 characters. Once stored, a reference is never recomputed, so a later
  change of the secret affects only accounts that have none yet. The app never holds the key;
  it only receives the value (BL-07). Why an HMAC: Google sees the value, and a keyed hash
  cannot be linked to the account id by anyone without the secret. *(test,
  `PlayAccountRef.Derive(secret, accountId)`, secret = the 32 bytes 0x00..0x1f, base64
  `AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=`)*

  | Account id | accountRef |
  |---|---|
  | `0192f3a4-5b6c-7d8e-9f01-23456789abcd` | `kyuXtJ0Gg8pCS-4lemn_jUY3NlHbdL84CQJMDiD4vIY` |
  | `0192F3A4-5B6C-7D8E-9F01-23456789ABCD` | `kyuXtJ0Gg8pCS-4lemn_jUY3NlHbdL84CQJMDiD4vIY` |
  | `00000000-0000-0000-0000-000000000001` | `jPSiCdlJoz6rOIadloKmT2jB70QFU2DQhym4bNp8oMQ` |

  The intermediate `refKey` for that secret is
  `b7e5cb549851295d2f03bdbdb91b2d4b44a5de72341cec1dce4d9d8f47a59a3c` (hex).
- BL-09 **Config parsing in `core/`.** `PlayBillingConfig.fromSummary(json)` returns
  `Unavailable` when `playBilling` is missing or `null`, when `accountRef` does not match
  `[A-Za-z0-9_-]{1,64}`, or when no valid pack remains; otherwise `Available(accountRef,
  packs)`. A pack is kept only when its product id matches BL-06's pattern, credits are 1 to
  10,000 and validity is 1 to 365 days; a repeated product id keeps the first. Credits and
  validity must be JSON numbers written as plain integers: a JSON string ("200"), a fraction
  (200.5 or 200.0) or an exponent (2e2) drops the pack. `pendingPurchases`
  is parsed separately into a list (invalid entries dropped). *(test: missing, null, bad
  reference, 65-character reference, one bad pack among good ones, all packs bad, duplicate
  ids, pending list with an invalid entry, credits as a string and as a fraction)*

## App (play flavor)

- BL-10 **Billing client.** The app holds one `BillingClient` for the process, built with
  `enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())`
  and `enableAutoServiceReconnection()`, and connects it only when needed: when the **Buy
  credits** page opens, and for the purchase sync (BL-19). Connecting never runs on the main
  thread and never delays the first screen. The client is ended when the process ends.
- BL-11 **Where Buy credits appears.** Only in the `play` build and only while the latest
  summary (fresh or remembered, NV-12a) gives `PlayBillingConfig.Available`:
  - **Credits page (HA-70):** a full-width **Buy credits** button directly below the balance
    card. While it shows, it is the page's primary button (UC-02) and **Redeem voucher** below
    it becomes the secondary style; without it, **Redeem voucher** stays primary as today.
    **Default.** The page reads, top to bottom: the balance card (with the BL-22 line), **Buy
    credits**, the **Payment pending** section (BL-21), the assigned vouchers waiting for the
    account (HA-48), then **Redeem voucher**. A lot that came from a purchase is labelled
    "Credit pack" in the lots list (HA-70). *(test: preview order)*
  - **Not enough credits sheet (HA-71):** **Buy credits** as a secondary (outlined) button beside
    **Redeem voucher**, which keeps its style; it opens the Buy credits page, and after a grant
    the staged message sends as HA-71 says. While **Buy credits** shows, the sheet's text is
    "Your message and photos are saved. Buy credits or redeem a voucher, then retry the
    message."; without it, the text stays "Your message and photos are saved. Redeem a voucher
    in Credits, then retry the message." *(test: both texts in the preview and the app)*
  - **Setup Credits step (ON-08):** **Buy credits** as a secondary (outlined) button between
    **Redeem voucher** and **Skip**; it opens the Buy credits page and returns to the step; a
    grant ticks the step like a redeem. After a purchase grant the step's status line reads
    "Credits added."; after a voucher it stays "Voucher redeemed. Credits added." (when both
    happened, the later one decides). *(test: the line after a grant and after a redeem)*
  Nowhere else (no banner, no chat prompt, no notification). *(test: preview and app, each
  place with `playBilling` present and null, and in the site build)*
- BL-12 **Buy credits page.** A subpage with the title **Buy credits** and the usual back
  arrow. From top to bottom:
  1. one muted line: "Paid through Google Play. Credits have no cash value and can't be
     refunded except as Google Play or the law requires.";
  2. the Terms panel of HA-70b when the account has not accepted the current Terms version
     (BL-14);
  3. one row per pack (BL-13): the title "200 credits", a muted line "Use within 60 days", and
     at the end the price exactly as Google Play formats it (for example "₹500.00"). The whole
     row is one button labelled for TalkBack "200 credits, use within 60 days, ₹500.00. Buy.";
  4. a text link **How credits work**, which opens the Terms at clause 15.
  The page refreshes the credits summary when it opens. It writes no price of its own: a price
  shows only when Google Play returned it. *(test: preview row text and label; no row without
  a Play price)*
- BL-13 **Pack rows in `core/`.** `PackRows.build(serverPacks, playOffers)` takes the summary's
  packs and, for each product Google Play returned, its first one-time purchase offer (`productId`,
  `formattedPrice`, `offerToken`), and returns one row per product id present in both with a
  non-blank price and offer token: `productId`, `title` ("1 credit" or "N credits" with a
  comma for thousands), `validityLine` ("Use within 1 day" or "Use within N days"),
  `formattedPrice` as given, `offerToken`. Rows are ordered by credits ascending, then product
  id. Products Google did not return (an unfetched product, or one not yet created in Play
  Console) are left out. When Google Play returns the same product id twice, the first one
  returned is used. *(test: matching, missing on either side, blank price, ordering, 1
  and 1,000 credits, a repeated Play product)*
- BL-14 **Terms before paying.** When the summary says the current Terms are not accepted
  (HA-70b, HA-82), every pack row is disabled with the reason "Accept the updated Terms of
  Service to buy credits." under the panel (LK-27) until the box is ticked. Tapping a pack then
  first records acceptance with `POST /api/credits/terms` and opens Google Play's purchase
  sheet only after it succeeds. The purchase endpoint itself never refuses a paid purchase for
  Terms (BL-30).
  - **The acceptance endpoint (specified 2026-12-21; it already exists on the server and is
    used by no other spec).** `POST /api/credits/terms`, session-authenticated like the rest of
    `/api/credits`, body `{"acceptedTermsVersion": "<version>"}` with the summary's
    `currentTermsVersion`. Answers: `200` when the version equals the server's current Terms
    version (HA-70b); the acceptance is recorded on the account with the time, and sending the
    same version again also answers `200` and changes nothing; `409` `{"error":
    "terms_required"}` when the version is not the current one; `400` `invalid_request` when the
    field is missing or not a string; `401` and `403` as the rest of `/api/credits`. It grants
    nothing and is not counted against the purchase limit (BL-30).
  - **What the user sees.** While the call runs, the tapped row shows progress and every row
    is locked (BL-15). On `409`, the summary refreshes, the box clears and the panel shows "The
    Terms changed. Review and accept the current version before buying."; on `401`, the
    session-expired path (GA-03); on any other failure or no answer, "Couldn't record your
    acceptance of the Terms. Check your connection and try again." with the box still ticked.
    In every failure no purchase sheet opens. The same two sentences are used in the app and
    the preview.
  *(test: preview: rows disabled until ticked; a failed acceptance opens no sheet; the `409`
  clears the box; server: current version 200 twice, old version 409, missing field 400)*
- BL-15 **Starting a purchase.** Tapping a row calls `launchBillingFlow` with that row's
  product details and offer token and `setObfuscatedAccountId(accountRef)` from the summary
  that built the page. One purchase at a time: from the tap until the result is shown, every
  row and the back gesture are locked (LK-26), and a second tap does nothing. The result of
  `launchBillingFlow` and of the purchase sheet is mapped by BL-20.
- BL-16 **Purchases returned by Google Play.** For each purchase in `onPurchasesUpdated` or in
  `queryPurchasesAsync` whose state is `PURCHASED` or `PENDING`, the app first writes an outbox
  entry (purchase token, product id, first seen time, last sent time, last outcome) to its
  private storage, then sends it (BL-17). The outbox is not in backups or Drive sync (HA-73)
  and holds nothing else. An entry is removed when the server gives a final outcome (BL-17) or
  when it is 14 days old.
- BL-17 **Sending a purchase and reading the answer.** The app sends `POST
  /api/credits/play/purchases` with the session, the body `{"productId", "purchaseToken"}`, the
  integrity headers (BL-60), and a 30-second timeout. `PurchaseOutcome.fromResponse(httpStatus,
  body)` in `core/` (null status means no answer: network failure or timeout) returns:

  | Answer | Outcome | Outbox entry |
  |---|---|---|
  | 200 `status: granted` | `Granted(credits, expiresAt)` | removed |
  | 200 `status: pending` | `Pending` | kept |
  | 200 `status: cancelled` | `Cancelled` | removed |
  | 200 `status: other_account` | `OtherAccount` | removed |
  | 200 `status: rejected` | `Rejected(reason)` | removed |
  | 200 with any other `status`, or a body that does not parse | `RetryLater` | kept |
  | 400 | `Rejected("invalid_request")` | removed |
  | 401 | `SignInNeeded` | kept |
  | 403 | `NotAvailableForAccount` | kept |
  | 429 | `RetryLater(after)` from `Retry-After` seconds, else 60 | kept |
  | 503, other 5xx, no answer | `RetryLater` | kept |
  | any status not listed (for example 3xx, 404, 409, 413, 426) | `RetryLater` | kept |

  A `granted` answer without `credits` as a whole number of at least 1, or without `expiresAt`
  as an ISO 8601 time, is `RetryLater` (entry kept). A `rejected` answer without a `reason`
  string is `Rejected("unknown")`. (Clarified 2026-12-21.)

  The app never retries a send by itself while the Buy credits page shows; the user's **Check
  now** or the next sync (BL-19) sends again. **Check now** sends that row's entry at once,
  without the 60-second and 15-minute waits of BL-19, and is locked while its send runs.
  *(test: one case per row, the three answers above)*
- BL-18 **What the user sees** (Buy credits page, in the row that was tapped, announced in a
  polite live region; LK-80 for the success moment):

  | Situation | Shown |
  |---|---|
  | Summary refreshing on open | progress and "Loading credits…" |
  | Loading prices | the rows' place shows progress and "Loading prices from Google Play"; after 10 seconds without an answer, or when Google Play answers the price query with any code other than `OK` that is not `PlayUnavailable` (BL-20), "Couldn't load prices from Google Play." and **Try again** |
  | Summary refresh failed on open | "Can't reach Ahaarly right now. Check your connection and try again." and **Try again**; no rows |
  | `playBilling` became null | "Buying credits isn't available right now. You can still redeem a voucher." and **Redeem voucher** |
  | Google Play can't take payments (BL-20 `PlayUnavailable`) | "Google Play can't take payments on this phone right now. Check that you're signed in to Google Play and it's up to date." and **Try again** |
  | No rows after loading | "No credit packs are available right now." |
  | User closed Google Play's sheet | nothing; the rows unlock |
  | After Google Play's sheet, while sending | the row turns into progress, "Confirming your purchase" |
  | `Granted` | LK-80 check and ring sweep; the receipt "200 credits added. Use by 19 Feb 2027." (expiry date in IST; "1 credit added." for one credit); the summary refreshes |
  | `Pending` | "Payment pending. Credits are added when Google Play confirms the payment. You can leave this screen." |
  | `RetryLater` after a `PURCHASED` purchase | "Google Play took your payment. Ahaarly will add your credits as soon as it can be reached, usually within a few minutes." and **Check now** |
  | `RetryLater` after a `PENDING` purchase | the `Pending` text above |
  | Google Play answers the launch with `RetryShortly` or `Failed` (BL-20) | "Something went wrong with Google Play. Try again." and **Try again** |
  | `OtherAccount` | "This purchase was made on another Ahaarly account, and its credits were added there." |
  | `Rejected` | "These credits couldn't be added. If you were charged, Google Play refunds a purchase that isn't completed after 3 days." |
  | `Cancelled` | "Google Play cancelled this payment, so no credits were added." |
  | `SignInNeeded` | the app's usual session-expired path (GA-03); the entry stays in the outbox |
  | `NotAvailableForAccount` | "Purchases aren't available for this account." |
  | Finishing an earlier purchase (BL-20 `RecoverOwned`) | the row shows progress, "Finishing an earlier purchase", then the earlier purchase's outcome from the rows above (for a grant, its receipt); Google Play's sheet is not opened again by itself, and the user taps the row again to buy another pack |
  | A purchase the page did not start (for example a pending payment that completes while the page shows) | its outcome shows in that product's row as above; when the product has no row, nothing shows on the page and a grant still refreshes the summary |

  *(test: preview fixture for each row; the strings above appear exactly)*
- BL-19 **Purchase sync (resend after a kill or an outage).** The app runs one start sync per
  process: after the first credits summary answer or failure of a signed-in account in that
  process (an account that signs in later in the same process gets it after its first
  summary). It also runs a sync each time the Credits page or the Buy credits page comes to
  the foreground. A sync connects the billing
  client, calls `queryPurchasesAsync` for one-time products, and sends what
  `PurchaseSyncPlan.plan(now, playPurchases, outbox)` in `core/` returns, one at a time. It
  runs whether or not `playBilling` is present, so purchases made before selling was switched
  off are still finished. Rules of `plan`:
  1. candidates are every Play purchase in state `PURCHASED` or `PENDING` (added to the outbox
     if missing) and every outbox entry not in Google Play's list;
  2. outbox entries first seen 14 days ago or more are returned as `drop` and not sent; when
     Google Play still lists that purchase as `PURCHASED` or `PENDING`, the next sync adds it
     again under rule 1 with a new first-seen time, so a purchase Google Play still holds is
     never given up (clarified 2026-12-21);
  3. a candidate whose last send was less than 60 seconds ago is skipped;
  4. a candidate whose last outcome was `Pending` and whose last send was less than 15 minutes
     ago is skipped;
  5. at most 10 are sent, oldest first seen first.
  No sync runs while one is running. The result of each send is applied as BL-17; a `Granted`
  during a sync refreshes the summary, which moves the ring (LK-80) with no other message.
  *(test: one case per rule, including the 60-second and 15-minute edges and the 14-day drop)*
- BL-20 **Google Play response codes in `core/`.** The Android layer passes the library's
  `BillingResponseCode` constant name; `BillingOutcome.forLaunch(name)` returns: `OK` -> `Ok`;
  `USER_CANCELED` -> `Silent`; `ITEM_ALREADY_OWNED` -> `RecoverOwned` (run a sync for that
  product and show the earlier purchase's outcome in the row, BL-18; the purchase is not
  relaunched by itself, changed 2026-12-21); `BILLING_UNAVAILABLE`, `FEATURE_NOT_SUPPORTED` ->
  `PlayUnavailable`;
  `SERVICE_UNAVAILABLE`, `SERVICE_DISCONNECTED`, `NETWORK_ERROR`, `ERROR`, `SERVICE_TIMEOUT`
  -> `RetryShortly` (the page shows **Try again**; no automatic retry inside the purchase
  sheet); `ITEM_UNAVAILABLE` -> `ProductUnavailable` (the row is removed and the products are
  queried again); `DEVELOPER_ERROR`, `ITEM_NOT_OWNED`, any other name and a missing (null)
  name -> `Failed` ("Something went wrong with Google Play. Try again." with **Try again**;
  `RetryShortly` shows the same text). During a sync, every outcome except `Ok` just ends the
  sync quietly. *(test: one case per name, an unknown name and null)*
- BL-21 **Pending payments on the Credits page.** When `pendingPurchases` is not empty, a
  **Payment pending** section below the balance card lists each as one row: "200 credits"
  (from the pack table, or the product id when unknown) and a muted "Waiting for Google Play to
  confirm the payment since 21 Dec". It disappears when the server no longer lists it.
  *(test: preview fixture)*
- BL-22 **Debt after a refund.** When the summary's `debtMicro` is at least one credit, the
  balance card adds one line: "150 credits owed. New credits repay this first." (whole credits,
  rounded up; "1 credit owed. New credits repay this first." for one). Applies to both builds,
  since debt also comes from HA-33. *(test: 0.4 credits of debt shows nothing; 149.2 shows
  "150 credits owed"; 1 shows "1 credit owed")*
- BL-23 **Large text and TalkBack.** From a font scale of 1.5 (150% text) up, a pack row wraps:
  the title and validity stay on the left and the price moves under them, never cut; the row
  stays one target of at
  least 48dp. Each state change in BL-18 is announced once. Focus returns to the tapped row
  after Google Play's sheet closes (LK-21).
- BL-24 **Nothing else is kept or sent.** The purchase token lives only in the outbox and in
  memory; it is never logged, put in telemetry, crash reports or diagnostics (spec 21), backups
  or Drive sync. The app keeps no copy of prices or packs beyond the remembered summary.
- BL-25 **UI preview parity (LK-25, UC-07).** Before the Android UI, `ui-preview/` shows the
  Buy credits button on the Credits page, the 402 sheet and the setup Credits step, the Buy
  credits page, a simulated Google Play sheet (Pay, Pay later for pending, Close), the pending
  section and the debt line, with **Connections** fixtures: "Billing: working", "Billing:
  pending payment", "Billing: Google Play unavailable", "Billing: not offered" (no button
  anywhere), "Billing: Ahaarly offline after payment", "Billing: other account", "Billing:
  owed after refund", and "Billing: Terms not accepted". The `site` preview mode shows no
  purchase option. *(test: `ui-preview` tests for each fixture and the strings of BL-18)*

## Server

- BL-30 **Purchase endpoint.** `POST /api/credits/play/purchases`, session-authenticated like
  the rest of `/api/credits`. Checks in order, each returning before any Google call:
  1. session valid (`401`); account active (`403`, including an account pending deletion);
  2. integrity headers captured as BL-61 (never changes the answer);
  3. the service is not configured (BL-05), whatever the selling switch says: `503`
     `purchases_unavailable` with `Retry-After: 3600`. A configured service never refuses for
     the switch (`off` or `testers`): an already paid purchase is always finished. Terms
     acceptance is not checked here (BL-14);
  4. body: `productId` matching BL-06's pattern and `purchaseToken` of 1 to 4,096 characters
     from 0x21 to 0x7E (**Default**, BL-Q2), else `400` `invalid_request`;
  5. at most 30 requests per account per hour (`429` `too_many_requests`), in addition to PB-10.
  Then it processes the purchase (BL-31) and answers BL-37. *(test: one case per check)*
- BL-31 **One purchase, one lock.** Processing is keyed on `tokenHash` = lowercase hex SHA-256
  of the token's UTF-8 bytes. The server inserts the purchase row if missing (unique
  `token_hash`) and locks it for the rest of processing, so the app, a notification (BL-42)
  and the retry job (BL-43) never process the same purchase at the same time. A row already in
  a final state (BL-51) answers from the row without calling Google: `granted` with its
  credits and expiry (and starts a consume if it is not consumed yet), `cancelled`,
  `rejected`, or `voided` as `cancelled`. *(test: a replayed token grants once and answers
  `granted` again; two parallel sends of one new token make one Google call and one grant)*
- BL-32 **Verification with Google.** For a row not in a final state, the server calls
  `purchases.productsv2.getproductpurchasev2` for package `com.piyushdoorwar.ahaarly` and the
  token, with a 10-second timeout, and reads: `purchaseStateContext.purchaseState`,
  `productLineItem[]` (`productId`, `productOfferDetails.quantity`), `obfuscatedExternalAccountId`,
  `orderId`, `regionCode`, `purchaseCompletionTime`, `testPurchaseContext` and
  `acknowledgementState`. A line item without `productOfferDetails.quantity` has quantity 1.
  An `obfuscatedExternalAccountId` that is missing, null, empty or only spaces counts as
  absent. A `404` or `410` from Google, or an answer without a purchase state,
  rejects the token (`invalid_token`). Any other failure or timeout leaves the row in
  `verify_failed`, schedules a retry (BL-43) and answers `503` `play_unavailable` with
  `Retry-After: 60`; the token ciphertext is kept (BL-38).
- BL-33 **Decision, pure.** `PlayPurchaseDecision.Decide(view, submitterAccountId,
  refOwnerAccountId, knownProductIds)` returns the first that applies:
  1. state `PENDING`: `Pending`;
  2. state `CANCELLED`: `Cancelled`;
  3. state other than `PURCHASED`: `VerifyFailed` (retried as BL-32);
  4. not exactly one line item: `Reject(multiple_line_items)`;
  5. product id not in `knownProductIds` (every product id in any pack table version):
     `Reject(unknown_product)`;
  6. quantity below 1: `Reject(invalid_quantity)`;
  7. `obfuscatedExternalAccountId` present and `refOwnerAccountId` found:
     `Grant(refOwnerAccountId, productId, quantity, otherAccount = submitterAccountId is not
     null and differs)`;
  8. `obfuscatedExternalAccountId` present and no owner (for example a deleted account):
     `Reject(no_account)`;
  9. no `obfuscatedExternalAccountId` and a submitter (a promo code redeemed in the Play
     Store): `Grant(submitterAccountId, productId, quantity, otherAccount = false)`;
  10. no `obfuscatedExternalAccountId` and no submitter (a notification): `Unclaimed`.
  The submitter is the account whose app sent the token in this request; it is not stored. A
  notification (BL-42) and the retry job (BL-43) decide with no submitter, so a purchase
  without an account reference that they verify becomes `Unclaimed`; it is granted to the
  submitter when the app sends it (an `Unclaimed` row is not final, BL-51). Only a Play Store
  promo code can lack the reference (BL-02), and the app sends its purchases at start and on
  the Credits pages (BL-19), usually well inside Google's 3-day window. **Default.**
  *(test: one case per rule and the order between them; an empty reference counts as absent)*
- BL-34 **Granting exactly once.** A `Grant` runs in one transaction under the account lock
  (HA-12): the purchase row becomes `granted` with the account, credits and lot; a lot is
  created with source `play`, source id the purchase id, amount `credits x quantity` from the
  pack table (BL-06) in micro-credits, and expiry `CreditsUnits.LotExpiry(grant time,
  validityDays)` (end of the IST day, as vouchers, HA-26); the ledger records `grant`; debt is
  repaid first (HA-33). The unique `token_hash` and the row lock make a second grant
  impossible. `Pending`, `Cancelled`, `Unclaimed` and `Reject` update the row's state only.
  `Unclaimed` and `Reject` are never consumed, so Google Play refunds them after its 3-day
  window. **Default:** the server does not call `orders.refund`; the operator can refund sooner
  in Play Console (BL-Q3). *(test: grant amount and expiry; quantity 2 grants twice the
  credits in one lot; debt repaid; parallel grant attempts give one lot)*
- BL-35 **Consume after the grant.** After the grant commits, the server calls
  `purchases.products.consume` (10-second timeout). Success sets `consumed_at` and deletes the
  token ciphertext (BL-38). A failure leaves the row `granted` without `consumed_at` for the
  retry job (BL-43); the answer to the app is still `granted`. A `2xx`, or a `4xx` whose error
  message contains "already consumed" (case ignored), counts as success; every other answer is
  a failure. Never consume before the grant has committed, and never consume a purchase that
  was not granted. The retry job's consume does not take the purchase lock of BL-31: consume
  is repeatable (a second consume counts as success by the rule above) and the job only picks
  rows that are `granted` without `consumed_at`, so a race with the app's request costs at most
  one extra consume call and changes no credits. *(test with a fake Google client:
  grant then consume; consume failure keeps credits and schedules a retry; a 400 "already
  consumed" counts as consumed)*
- BL-36 **Price paid.** After the consume, the server calls `orders.get` for the `orderId`
  once (10-second timeout) and stores the order's `total` and its currency; a failure leaves
  them empty and the retry job tries again at its next run for up to 7 days. Purchases without
  an `orderId` keep them empty. The app never reports a price to the server.
- BL-37 **Answer.** `200` with `{"status": "granted", "productId", "credits",
  "expiresAt"}`, `{"status": "pending", "productId"}`, `{"status": "cancelled"}`,
  `{"status": "other_account"}` (no detail about that account) or `{"status": "rejected",
  "reason"}` where reason is `no_account`, `unknown_product`, `multiple_line_items`,
  `invalid_quantity` or `invalid_token`; `Unclaimed` cannot happen for an app request. Errors
  as BL-30 and BL-32.
- BL-38 **The token on the server.** The server stores `token_hash` (BL-31) for every purchase.
  It also stores the token encrypted, only while it needs it to call Google: AES-256-GCM with
  `tokenKey = HKDF-SHA-256(PlayBilling:Secret, salt empty, info "ahaarly-play-token-v1",
  length 32)`, a random 96-bit nonce and the token hash as associated data. The ciphertext is
  deleted when the purchase is consumed, cancelled, rejected, voided or becomes `abandoned`
  (changed 2026-12-21: every way back for an abandoned row, an app send or a notification,
  carries the token again), and when an `Unclaimed` row is 3 days old (counted from first
  seen). The token never appears in logs, admin, telemetry, error
  reports, exports or backups. *(test: round trip; wrong hash as associated data fails;
  ciphertext gone after consume)*
- BL-39 **Logging.** Log lines name the purchase id, state, product id and Google HTTP status,
  never the token, its hash, the order id, the account reference or the email.
- BL-40 **Notification endpoint and its authentication.** `POST /api/play/rtdn` takes Pub/Sub
  push requests. It is not session-authenticated. It requires `Authorization: Bearer <JWT>`,
  verifies the signature against Google's published OAuth 2.0 certificates with Google's
  official .NET auth library (pinned from its release page), and then
  `RtdnTokenCheck.Validate(claims, expectedAudience, expectedEmail, now)` requires: `aud`, a
  single value or a list, contains `PlayBilling:RtdnAudience` exactly (case and trailing slash
  matter; an empty list fails); `iss` is `accounts.google.com` or
  `https://accounts.google.com`; `email` equals `PlayBilling:RtdnPushEmail` (case ignored);
  `email_verified` is true; `exp` is after `now` minus 60 seconds. Any failure, or a missing
  `PlayBilling:RtdnPushEmail`, answers `401` with no body and records nothing but a counter.
  Bodies over 64 KB are refused with `413`. *(test of `Validate`: each claim wrong, missing,
  the issuer without scheme, exp at the 60-second edge, an audience list with and without the
  expected value, an empty list)*
- BL-41 **Parsing notifications, pure.** `RtdnParser.Parse(body)` reads the push wrapper
  (`message.data` base64, `message.messageId`) and the decoded developer notification, ignoring
  unknown fields, and returns: `OneTime(messageId, type, token, sku)` for
  `oneTimeProductNotification` (type 1 purchased, 2 canceled, any other number kept as
  `Other(n)`); `Voided(messageId, token, orderId, productType, refundType)` for
  `voidedPurchaseNotification`; `Test(messageId)` for `testNotification`; `Ignored(messageId,
  reason)` when `packageName` is not `com.piyushdoorwar.ahaarly` or the notification is for a
  subscription; `Invalid(reason)` for a wrapper or data that does not parse. *(test: one
  sample per kind, unknown extra fields, bad base64, wrong package)*
- BL-42 **Notifications are queued, then processed.** For anything but `Invalid`, the endpoint
  inserts one row in `credits.play_events` (message id unique, kind, token hash and token
  ciphertext when a token is present, order id for voids, received at) and answers `204`; a
  repeated message id answers `204` without a second row. When `PlayBilling:Secret` is missing
  or invalid (BL-05), the token cannot be encrypted, so after authentication the endpoint
  answers `503` and stores nothing; Pub/Sub delivers the message again later. `Invalid` answers `400` so Pub/Sub
  retries and the operator sees it. A background worker processes rows within seconds:
  `OneTime` purchased or canceled runs BL-31..BL-35 with no submitter (a granted or voided row
  that Google now reports `CANCELLED` is voided, BL-45); `Voided` runs BL-45 when its
  `refundType` is 1 (full refund) or missing, and a quantity-based partial refund
  (`refundType` 2) is recorded with the detail `partial_refund`, takes nothing and is listed
  in the Play Billing tab's warning (BL-55) for the operator; `Test` records
  "last test notification" for admin. While the service is not configured, rows wait and are
  tried again every 10 minutes. Rows are deleted after 30 days. *(test: duplicate
  message id; a purchased notification for an app-submitted token grants nothing twice; no
  billing secret answers 503 and stores no row; a partial refund takes nothing)*
- BL-43 **Retry job.** Every 10 minutes the server works through purchases that need Google,
  using `PlayRetrySchedule.Next(kind, attempts, firstSeenAt, lastAttemptAt)`, whose third
  argument is the start of that kind's window (below), and which returns the time the next
  attempt is due, or nothing (null) when it would be due after the window ends. The
  delays are between attempts, counted from the last attempt; `attempts` counts every call
  already made for that kind, including the first one made inline by the request, notification
  or consume that created the work (so after that first call `attempts` is 1). A due time
  exactly at the window's end is still used; a later one stops. A due attempt runs at the
  job's next run, so it can start up to 10 minutes late. (Clarified 2026-12-21.)
  - `consume` (granted, not consumed; window from the grant): 1, 5 and 15 minutes after
    attempts 1, 2 and 3, then 30 minutes after each later one, until 3 days after the grant;
    then it stops (Google refunds; the void arrives as BL-44);
  - `verify` (`verify_failed`; window from first seen): 1, 5, 15 and 60 minutes after attempts
    1 to 4, then 60 minutes after each later one, until 3 days after first seen; then the row
    becomes `abandoned`;
  - `pending` (window from first seen): 1 hour after each attempt made less than 3 days after
    first seen, 6 hours after each later one, until 14 days after first seen; then the row
    becomes `abandoned`;
  - `price` (BL-36; window from the consume): 1 day after each attempt, until 7 days after
    the consume; then the price stays empty.
  A `401`, `403` or `429` from Google pauses all billing calls to Google for 15 minutes and
  shows in admin. Admin warns about any granted purchase not consumed 24 hours after its grant
  (BL-55). *(test: each kind's sequence and stop point, including a due time exactly at the
  window's end and one minute after it)*
- BL-44 **Daily voided purchases poll.** At 04:30 IST the server calls
  `purchases.voidedpurchases.list` with `type=0` (one-time products), `startTime` the end of the
  last successful poll minus 2 days (never earlier than 30 days ago), `maxResults` 1000, and
  follows `nextPageToken`. It does not set `includeQuantityBasedPartialRefund`, so Google lists
  only full refunds and voids (BL-45). Each entry is matched by token hash, else by order id, and voided as
  BL-45; an unmatched entry is recorded once as a `void_unmatched` event for admin. Admin has a
  **Check refunds now** button that runs the same poll (audited). The poll's end time is saved
  only when every page succeeded. *(test with a fake client: two pages, a match by order id, an
  unmatched entry, a failed page keeps the old end time)*
- BL-45 **Refunds, voids and clawback (HA-56).** Voiding a granted purchase runs once, in one
  transaction under the account lock: it records voided at, source and reason (Google's numbers,
  shown in admin with Google's names) and voided quantity; then
  `PlayClawback.Compute(initialMicro, remainingMicro, expiredMicro, grantedQuantity,
  voidedQuantity)` gives the credits to take: `voided = initial` when `voidedQuantity` is null,
  else `initial x min(voidedQuantity, grantedQuantity) / grantedQuantity`; `clawback =
  min(remaining, voided)` taken from the lot (ledger `refund_clawback`); `debt = min(spent,
  voided - clawback)` where `spent = initial - remaining - expired`, added to the account's
  debt (HA-33). Credits that expired unused are never turned into debt. A void for a purchase
  that was never granted only records the void. A second void of the same purchase does
  nothing.

  **Partial refunds are not applied (Default, 2026-12-21).** The products are sold one at a time
  (multi-quantity off, checklist B3), so a quantity-based partial refund should never happen.
  If a notification reports one anyway (`refundType` 2, BL-42), the server records it as
  `partial_refund`, takes no credits and lists it in the Play Billing tab's warning (BL-55) for
  the operator to handle by hand; the voided poll does not ask for them (BL-44). The processing
  therefore calls `Compute` with `voidedQuantity` null; the quantity rows of the table stay as
  unit tests of the function, ready for multi-quantity packs. *(test, in credits:)*

  | Initial | Remaining | Expired | Qty | Voided qty | Clawback | Debt |
  |---|---|---|---|---|---|---|
  | 200 | 200 | 0 | 1 | none | 200 | 0 |
  | 200 | 50 | 0 | 1 | none | 50 | 150 |
  | 200 | 0 | 120 | 1 | none | 0 | 80 |
  | 400 | 300 | 0 | 2 | 1 | 200 | 0 |
  | 400 | 50 | 0 | 2 | 1 | 50 | 150 |
  | 400 | 0 | 0 | 2 | 3 | 0 | 400 |

- BL-46 **Google credentials.** The server builds access tokens from
  `PlayBilling:ServiceAccountJson` with the scope `https://www.googleapis.com/auth/androidpublisher`,
  using the same official Google auth library as PI-26, and caches each token until shortly
  before it expires. The key follows AV-02 rules and is delivered like PI-26: repository secret
  `AHAARLY_PLAY_BILLING_SERVICE_ACCOUNT_JSON`, repository secret `AHAARLY_PLAY_BILLING_SECRET`,
  repository variable `AHAARLY_PLAY_BILLING_RTDN_PUSH_EMAIL`, all optional in
  `release_secrets.py` and the deploy (RL-07a). A missing value never fails the deploy; a value
  that is set but malformed does, with an error that names the variable: the secret must be at
  least 32 bytes in base64 (43 or more base64 characters, then up to two `=`), and the push
  email must match `^[a-z0-9-]+@[a-z0-9-]+\.iam\.gserviceaccount\.com$`, a user-managed
  service account such as `ahaarly-play-rtdn-push` (checklist B7). **Default.** Admin shows only whether each is set and the
  part of the service account's `client_email` before the `@`. This service account is not the
  CI publisher (`ahaarly-play-publisher`) or the integrity decoder (PI-26). **Default.**
  *(test: missing values, unreadable JSON and a valid fake key give `not_configured`,
  `not_configured` with "Key unreadable", and configured)*

## Records and retention

- BL-50 **Purchase record (HA-58).** `credits.play_purchases` holds per purchase: id, account
  (nullable), state, product id, quantity, credits granted, lot, token hash (unique), token
  ciphertext (nullable, BL-38), order id (nullable, not unique: Google says not every purchase
  has one and it is not a duplicate key), region code, test purchase flag, Play's purchase
  completion time, first seen, granted, consumed, voided times, voided source, reason and
  quantity, clawed-back and debt-added micro-credits, order total and currency (nullable,
  BL-36), attempts, next attempt, last Google status and time. The existing table is migrated
  to this shape (the current required `OrderId` unique index and non-null price become
  nullable).
- BL-51 **States.** `received` (row created, not yet verified), `verify_failed`, `pending`,
  `granted`, `cancelled`, `unclaimed`, `rejected` (with reason), `voided`, `abandoned`. Final
  states: `granted`, `cancelled`, `rejected`, `voided`, `abandoned` (a `granted` row may still
  be voided; an `abandoned` row is processed again if the app or a notification sends its
  token).
- BL-52 **Account deletion (HA-81, GA-L3).** Deleting an account forfeits its credits as
  today, deletes its account reference (BL-08), and keeps its purchase rows with the account
  removed. The retry job still consumes a purchase granted before the deletion. A later
  notification or app send for a purchase whose reference has no owner is `Reject(no_account)`
  and is refunded by Google after 3 days. *(test)*
- BL-53 **Retention (answers HA-Q4).** Purchase rows and the ledger entries of `play` lots are
  kept for 8 years after the end of the Indian financial year (1 April to 31 March) in which the
  purchase was made, without any account link after deletion, then deleted by a daily job.
  Notification rows are deleted after 30 days. **Default**, chosen to be longer than any record
  period the operator's CA is expected to name; the CA confirms before the open beta
  (checklist B12). How the daily job decides (clarified 2026-12-21): a purchase belongs to the
  financial year of its first-seen time in IST; on a day in the financial year that starts on
  1 April of year Y, the job deletes purchase rows first seen before 1 April of Y minus 8, IST
  (a purchase first seen on 31 March 2027 is deleted from 1 April 2035; one first seen on 1
  April 2027, from 1 April 2036). With each purchase row it deletes the ledger entries of that
  purchase's `play` lot. It keeps the lot row itself (expired years earlier) and any debt the
  purchase added to the account with its ledger entry, because the account's balance and debt
  must still add up. *(test: the purge boundary at 31 March and 1 April, IST, and that the
  lot row and the debt entry stay)*

## Admin

All under the existing `/admin` access rules. Nothing in admin shows a purchase token, its
hash, the account reference or the order's buyer address.

- BL-55 **Hosted AI > Play Billing tab**, after **Integrity** (PI-30): effective state
  (**Off**, **Testers only**, **Selling**, or **Not configured** with what is missing:
  "Service account key", "Billing secret"); notifications configured or "Notifications not
  configured"; the service account name; last notification and last test notification times;
  last voided poll (time, entries, error) and **Check refunds now**; "Google calls paused until"
  when paused; counts of purchases by state today; a warning listing granted purchases not
  consumed 24 hours after the grant, and `verify_failed`, `unclaimed`, `void_unmatched` and
  `partial_refund` items; editors for the selling switch with tester emails, the credit pack table (new version
  with reason) and the purchase token wait. *(test: each effective state renders its label;
  the warning shows for a 25-hour-old unconsumed grant)*
- BL-56 **User detail (HA-63 phase 2).** A **Purchases** section: count, total paid by currency
  (the sum of the stored order totals, BL-36, of purchases that are not test purchases, voided
  ones included since each shows its void; test purchases are counted separately), last
  payment date (the newest grant time among purchases that are not test purchases, a later
  void included, shown as a date in IST), and each purchase:
  time (IST), product, credits, state, test mark, price, consumed, voided with reason, clawback
  and debt added, and its Play Integrity outcome when one was recorded (BL-61). Empty state:
  "No purchases."
- BL-57 **Users list and overview (HA-62, HA-64).** The users list's "last payment" ignores
  test purchases and uses the same rule as BL-56. The overview adds per IST day: purchases granted (count and credits), paid
  totals by currency without test purchases, test purchases, voids, credits clawed back, debt
  added, and unconsumed grants.
- BL-58 **Audit.** Every change to the selling switch, tester list, pack table and purchase
  wait, and every **Check refunds now**, is in the admin audit log with operator, time and
  reason; tester emails are recorded as a count, not addresses.

## Play Integrity on purchases (answers PI-40)

- BL-60 **Wait budget: 2,000 ms.** **Default**, the same as vouchers: a purchase is rare and the
  user already waits for confirmation. It is the admin setting of BL-05, returned as
  `integrity.purchaseWaitMs`. `IntegrityConfig.fromSummary` (PI-07) also reads
  `purchaseWaitMs`, clamped to 100..3,000 ms, default 2,000 when missing or not an integer.
  *(test: missing, 0, 10,000, a string)*
- BL-61 **Bound to the purchase token.** Action `play_purchase` on every `POST
  /api/credits/play/purchases` the app sends while integrity is `On`, including sync resends.
  `IntegrityRequestHash.computeForPurchase(purchaseToken)` returns the lowercase hex SHA-256 of
  the UTF-8 bytes of `ahaarly-integrity-v1|play_purchase|<purchaseToken>` (the token exactly
  as given), or null for an empty token. Why the token and not a UUID: it ties Google's answer
  to the one purchase being claimed, and the server already has it. The server captures the
  headers as PI-20 and PI-21, and its worker (PI-22) uses the body's token for the expected
  hash. For these records the request id is empty and the record stores the purchase's token
  hash (BL-31) so admin can show the verdict beside the purchase; the request hash itself is
  never stored (PI-24). Log-only as PI-04: nothing is refused or delayed on the result.
  Notification-driven processing carries no integrity check. *(test: both sides use these
  vectors)*

  | Purchase token | requestHash |
  |---|---|
  | `opaque-test-token-0001` | `ba51ea2f784d3e82b5905303721d8197be6b519349900865402bd373b33409d6` |
  | `opaque-test-token-0002` | `5edcb85cb32e2f94cf7d7471c8e0942ebd048b53ae42e32db3e4046d8d3ee13b` |
  | empty | null |

  The token hashes (BL-31) of the same two tokens are
  `ef9335818bf0cb8a3da1945429e9f8ce91ef2085cbcc56f905f56e021d43f50a` and
  `6d9cef1a567d1461ea19b4737f837a1ed2c50ca1e0f57407d4a8456a58af6fa9`.

## Policy, Terms, privacy and Data safety

- BL-70 **Expiring credits are allowed and disclosed (answers HA-Q3).** No Play policy page read
  forbids an expiry on a consumable; the Payments policy requires that terms and pricing are
  clear and that in-app prices match Play's. So: validity stays 30, 60 or 90 days (HA-51); each
  pack row shows "Use within N days" before the purchase sheet opens (BL-12); the receipt and
  the lot show the date (BL-18, HA-28); the Play product description says it too (checklist
  B3); and the Terms say unused credits expire without refund (BL-71). The app shows only
  Google Play's price (BL-12). **Default.**
- BL-71 **Terms (TM-04): a material change.** Why: it starts a paid feature, adds Google Play
  as the payment processor, and adds an owed balance after a refund. The visible Terms version
  date and `HostedAi:TermsVersion` move to a new date, the date of the commit that adds this
  text unless that date is already a released version (HA-70b test), so every buyer has
  accepted it (BL-14). Built: 22 December 2026, because 2026-12-21 already shipped in v0.26.0
  for the calorie goal change and a version must differ from every released one to require
  re-acceptance. The developer makes these changes in
  `site/terms/` and the in-app reader:
  - Clause 15, retitled **Credits, purchases and price**, replaced by:

    > Ahaarly may give promotional voucher credits. In the version of Ahaarly installed from
    > Google Play, you can also buy credit packs through Google Play's billing system. Google
    > Play processes the payment under Google's own terms; the price, any taxes and the payment
    > method are those Google Play shows when you confirm. Before you buy, Ahaarly shows how
    > many credits a pack gives and how long they last. Credits from a pack expire at the end of
    > their last day (India Standard Time), and unused credits are not refunded when they
    > expire.
    >
    > Credits are added to the Ahaarly account that was signed in when you bought them, and
    > only after Google Play confirms the payment. A pending payment adds nothing until it
    > completes, and a payment that Google Play cancels adds nothing. If we cannot add credits
    > for a purchase, for example because the account it was made for no longer exists, we do
    > not complete it, and Google Play refunds it.
    >
    > If Google Play refunds, reverses or charges back a purchase, we remove that pack's unused
    > credits. Credits from it that you have already used become a negative balance, which
    > later credits repay first; while your balance is negative, hosted AI is not available.
    >
    > We may change packs and prices, or stop selling packs, at any time. This does not affect
    > credits already added. The version of Ahaarly from our website does not sell credits.
    > Ahaarly's hosted AI features require credits when that service is available. You may
    > still pay third parties, such as your mobile network, directly.
  - Clause 9: "A refund may result in a corresponding credit clawback." becomes "A refund,
    reversal or chargeback removes credits as described in section 15."
  - Clause 10: the Google list's "Google Play, which provides app updates" (or, once PI-50 has
    landed, "... and, in the Google Play version, app integrity checks") becomes "Google Play,
    which provides app updates and, in the Google Play version, app integrity checks and
    payments for credit packs".
  - Clause 19, third bullet: "the amount you paid Ahaarly in the 12 months before the claim"
    becomes "the amount you paid for Ahaarly credits, including through Google Play, in the 12
    months before the claim".
  - The "What changed" summary: "Credit packs can be bought through Google Play; how purchases,
    expiry, refunds and an owed balance work (sections 9, 10, 15 and 19)." It is the line
    "What changed: ..." directly under the "Version: ..." line in the Terms page header. Until
    GA-05d is built, the in-app Terms reader shows the clauses and not the header line; the
    HA-70b panel's link opens the full Terms. **Default** (clarified 2026-12-21).
  - Clause 9's **App integrity checks** paragraph (PI-50) also covers purchases, because BL-61
    checks them: its first two sentences become "In the version of Ahaarly installed from
    Google Play, the app asks Google Play's integrity service to confirm that a hosted AI
    request, a voucher redemption or a credit purchase comes from the genuine app on a genuine
    Android device. We record the result to detect misuse of hosted AI, vouchers and
    purchases." The rest of the paragraph is unchanged. Not material by itself (log-only,
    nothing blocked); it ships inside this version, and the "What changed" line already names
    section 9 (added 2026-12-21).
  Arbitration, the cap's INR 1,000 floor, severability and the TM-03 carve-outs stay as they
  are. Clauses 2 and 17 already cover acceptance before the first purchase and forfeiture for
  breach.
- BL-72 **Privacy Policy and in-app privacy page (HA-83, RL-16).** Add a section **Credit
  purchases (Google Play version)**, in these words or close to them:

  > When you buy credits in the app installed from Google Play, Google Play handles the payment
  > and Ahaarly never sees your card, UPI or bank details. The app gives Google Play a random-
  > looking reference for your Ahaarly account (not your email) so the purchase can be matched
  > to your account. Ahaarly's server asks Google Play to confirm each purchase and stores: the
  > pack, the credits added, the order number, the amount and currency paid, your billing
  > country, the times of the purchase, any refund or reversal and its reason given by Google,
  > and a one-way hash of the purchase token. The operator can see these with your account. We
  > use them to add and remove credits, to handle refunds and to keep accounts and tax records.
  > When you delete your account, the link between these records and you is removed, and the
  > records are kept without it for 8 years after the end of the financial year of the
  > purchase, then deleted.

  The **App integrity checks (Google Play version)** section (PI-51) also covers purchases
  (added 2026-12-21): its first sentence becomes "When the app installed from Google Play sends
  an AI request, redeems a voucher or sends a credit purchase to Ahaarly, it asks Google Play on
  your phone to confirm that it is the genuine Ahaarly app from Google Play on a genuine Android
  device.", and "to detect misuse of AI credits and vouchers" becomes "to detect misuse of AI
  credits, vouchers and purchases". The rest is unchanged. Data safety needs no new entry: the
  device attestation is already declared (PI-51).
- BL-73 **Data safety (PL-16).** "Purchase history": collected, not shared; purposes **App
  functionality** (credit balance) and **Fraud prevention, security, and compliance** (refunds
  and clawback); optional (only people who buy). No financial payment info is collected:
  Google Play handles payment details. Re-read Play's definitions when filling in the form
  (PL-Q18 convention).
- BL-74 **Play billing protections (PL-Q23).** Turn on every item under **Protected with Play >
  Play Billing protection** that the build supports, once it is on a track (checklist B11).
  The help page lists no items, so the four were not read; the build covers the protections
  Google's billing pages describe: server verification of every purchase (BL-32), the
  obfuscated account id (BL-08), real-time notifications (BL-40..42), the Voided Purchases API
  with clawback (BL-44, BL-45), and Play Integrity on purchases (BL-61). An item the build does
  not cover becomes a spec question (BL-Q1). **Store listing device checks** stay at "No
  integrity checks" (operator decision).

## Architecture (ARCH-01)

- BL-80 **Impact.** New third-party flows: phone to Google Play billing (`play` flavor);
  Ahaarly API to the Google Play Developer API (outbound HTTPS: `productsv2` get, `products`
  consume, `orders` get, `voidedpurchases` list); Google Cloud Pub/Sub to a new inbound route
  `/api/play/rtdn` (a new trust boundary, authenticated by a Google-signed token, BL-40). New
  secrets: the billing service account key and the billing secret. New stores:
  `credits.play_account_refs`, `credits.play_events`, and new columns on
  `credits.play_purchases`. New background work in the API: the notification worker, the
  retry job and the daily voided poll. The developer updates
  `docs/architecture/ahaarly-platform.drawio`, its matching `ahaarly-platform.svg`, the platform
  Mermaid reference and the architecture text in the root README and
  [01](01-architecture.md), showing billing as not configured until the operator steps are
  done. `ahaarly-learning.*` is unaffected. Done 2026-12-21: the diagrams, SVG and README by
  the developer, the text in [01](01-architecture.md) by the product owner.

## Testing and acceptance

- BL-85 **Acceptance (M10b, HA-57).** Unit and integration tests for every *(test)* above with
  a fake Google client and fake billing client; CI makes no call to Google. Then, with
  checklist B1..B10 done and the selling switch at `testers`, a license tester on the internal
  or closed track, on a Play-installed build:
  1. buys each pack with the test card that approves; the balance and lot appear with the
     right expiry; admin shows the purchase `granted`, consumed and a Play Integrity record;
  2. buys with the slow test card that approves: the pending section shows, then the credits
     arrive with the app closed (by notification); in a second try, with the push
     subscription switched to pull delivery in Google Cloud for the test, they arrive through
     the hourly pending check (BL-43) or at the next app start (BL-19);
  3. buys with the slow test card that declines: pending, then gone, no credits;
  4. turns on airplane mode right after Google Play's sheet confirms, kills the app, restores
     the network and opens the app: the credits arrive once;
  5. buys while the API is stopped: the "Ahaarly will add your credits" message, then credits
     once the API is back;
  6. has a granted purchase refunded in Play Console (Order management, refund with revoke):
     the clawback and, if credits were spent, the owed line appear after the notification or
     **Check refunds now**;
  7. sends a replayed token (from a test harness against the API) and gets `granted` again with
     no second lot;
  8. buys on one Ahaarly account, signs in to another on the same phone: the second account's
     sync answers `other_account` and adds nothing;
  9. with the selling switch `off`, no Buy credits shows after the next summary refresh, and a
     pending purchase made before still completes.
  The operator also sends a test notification from Play Console and sees it in admin.

## Open

Tracked in [open-questions.md](open-questions.md): BL-Q1 the four Play Billing protection
items, BL-Q2 purchase token length, BL-Q3 server-side refunds through `orders.refund`, BL-Q4 Google's
answer to a second consume.
