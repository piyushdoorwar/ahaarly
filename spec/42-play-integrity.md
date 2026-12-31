# 42 Play Integrity (log-only)

Status: Approved 2026-12-21 (PI-01..PI-53; PI-03 and PI-40 updated the same day for purchases,
spec 43; gaps found while building resolved the same day, `decisions.md` 2026-12-21 "Play
Integrity build clarifications"). Built 2026-12-21 in the app, server, deploy wiring and
diagrams; CI passed 2026-12-21 (Android build, tests and lint; backend tests); operator setup (I1..I8) and phone acceptance pending. Answers PL-Q22.
Every value marked
**Default** is the product owner's choice and the operator's to overrule (`decisions.md`
2026-12-21).

Hosted AI (spec 24) costs money on every request, and vouchers grant credits that cost money.
The main abuse risk is a script or a modified app that calls the Ahaarly API directly with a
real session. Google Play's Play Integrity API lets the Play build ask Google Play on the
phone for a signed statement that the request comes from the genuine Ahaarly app, installed
from Play, on a genuine Android device. This spec adds that check in **log-only** form: the
server records what Google says and nothing is blocked, charged or limited on the result.

The operator outcome: "I can see, per account and per day, whether hosted AI and voucher
traffic comes from the genuine Play app on genuine phones, before any real user depends on
it, and no honest tester or user is ever locked out by it."

## Fixed by the operator (2026-12-21)

- Play Integrity is built before go-live (PL-Q22), not after.
- It starts **log-only**: nothing is blocked, limited or charged on a verdict.
- It runs in parallel with the closed test; the closed test does not wait for it.
- The product owner makes every other default decision.

## Sources (official, read 2026-12-21)

- Standard requests: https://developer.android.com/google/play/integrity/standard
- Classic requests: https://developer.android.com/google/play/integrity/classic
- Overview: https://developer.android.com/google/play/integrity/overview
- Verdicts: https://developer.android.com/google/play/integrity/verdicts
- Error codes: https://developer.android.com/google/play/integrity/error-codes
- Setup and limits: https://developer.android.com/google/play/integrity/setup
- Terms and data safety: https://developer.android.com/google/play/integrity/terms
- Release notes: https://developer.android.com/google/play/integrity/reference/com/google/android/play/core/release-notes
- Decode response fields (Google API client reference):
  https://googleapis.github.io/google-api-python-client/docs/dyn/playintegrity_v1.v1.html
- Play Data safety help: https://support.google.com/googleplay/android-developer/answer/10787469

What these say, as used below: standard requests are for frequent, on-demand checks of any
action, with "a few hundred milliseconds" typical latency after a warm-up; classic requests
are for occasional one-off checks of the highest-value actions and are more expensive. A
standard token must be decrypted on Google's servers (`decodeIntegrityToken`) with a service
account of the Cloud project linked to the app; local decryption exists only for classic
requests. `requestHash` is at most 500 characters and must not hold sensitive data in plain
text. Decoding the same token again returns blanked verdicts. The default limits are 10,000
token requests a day (classic requests and standard preparations together) and 10,000
decryptions a day, per Cloud project; each app instance may prepare at most 5 times a minute.
Google says the API "works best when used alongside other signals ... and not as your sole
anti-abuse mechanism" and suggests running it "without enforcement" first to gather data.
`developers.google.com` (the REST reference and the service account role list) could not be
read from this machine; see PI-26 and the operator checklist.

## Scope

- PI-01 **Play build only.** Only the `play` flavor (UP-09), debug and release, links the
  Play Integrity library (`com.google.android.play:integrity`, a `playImplementation`
  dependency) and requests tokens. The `site` flavor has no Play Integrity dependency, never
  requests a token and never sends any `Ahaarly-Integrity-*` header. The developer pins the
  library from its official release notes page (latest listed on 2026-12-21: 1.7.0, dated
  2026-12-16; confirm it is a stable release on Google Maven before pinning, which could not
  be read from this machine). *(test: the `siteRelease` runtime classpath has no
  `com.google.android.play:integrity`; the `playRelease` one has it)*
- PI-02 **Standard requests only.** Ahaarly uses standard requests for every action. Classic
  requests are not used. **Default.** Why: the actions are frequent (every hosted AI HTTP
  request) and the classic path is for rare checks and costs seconds.
- PI-03 **Which actions carry a token** (each an `IntegrityAction`, wire value in brackets):
  - every hosted AI HTTP request to `POST /api/ai/v1/messages`, whatever its purpose
    (`ai_request`);
  - every voucher redemption, `POST /api/credits/vouchers/redeem`, typed code or waiting
    voucher (`voucher_redeem`);
  - every Play Billing purchase sent to `POST /api/credits/play/purchases` (`play_purchase`),
    specified in [43](43-play-billing.md) BL-60, BL-61 (PI-40). Nothing else (sign-in, credits summary, barcode lookup, catalog drafts, reports,
    deletion) carries a token. **Default.**
- PI-04 **Log-only, always.** No user-facing behaviour depends on the integrity result or on
  whether a token was obtained: the request is processed, charged and answered exactly as it
  would be without this spec, and the app never shows an integrity message or a Play
  remediation dialog. An enforcing mode is not built (PI-Q1). *(test: an AI request and a
  voucher redemption give the same status and body with a valid token, an error code, a
  malformed header and no header)*

## Configuration

- PI-05 **Server settings.** Two values come from the VM and are optional (RL-07a: the release
  never fails when they are missing):
  - `PlayIntegrity:ServiceAccountJson`, a secret: the JSON key of the decoding service
    account (PI-26);
  - `PlayIntegrity:CloudProjectNumber`, not secret: the number of the Google Cloud project
    linked to the app in Play Console.
  Five values are versioned admin settings with a required reason, stored in their own
  versioned table `credits.integrity_settings_versions` (one row per saved version, the
  newest is in force) and written to the admin audit log with operator, time and reason, as
  HA-35:

  | Setting | Default | Editor accepts |
  |---|---|---|
  | Integrity mode | `log` | `log` or `off` |
  | Decodes per account per IST day | 100 | whole number 0 to 10,000 |
  | Decodes for the whole service per IST day | 8,000 | whole number 0 to 1,000,000 |
  | Token wait for AI requests | 800 ms | whole number 100 to 3,000 |
  | Token wait for voucher redemption | 2,000 ms | whole number 100 to 3,000 |

  The editor ranges are **Defaults**. A value outside its range, a non-integer or an empty
  reason is refused with a field error and saves nothing. Before any version is saved, the
  defaults above are in force. The wait for purchases is a spec 43 setting (BL-05, BL-60),
  not one of these five.

  **Valid project number** (**Default**, one rule for both sides): a string of 1 to 18
  ASCII digits, no sign, no spaces, first digit not `0` (so the value is greater than zero).
  Real Cloud project numbers are 12 digits; 18 digits always fits a signed 64-bit integer.
  The server applies this rule to `PlayIntegrity:CloudProjectNumber` after trimming
  surrounding whitespace from the VM value; anything else counts as missing.

  The service is **configured** when the service account JSON parses with a `client_email`
  and a `private_key` and the project number is valid. The **effective state** is: `off`
  when the mode is `off`; `not_configured` when the mode is `log` and the service is not
  configured; `logging` otherwise. Admin shows it (PI-30).

  **How a change takes effect.** The request path (PI-20) reads the mode from an in-memory
  cache, never from the database per request. The cache is reloaded at least once a minute
  and at once when an admin saves a new version on the same API process. Until the first
  load completes after the API starts, the request path assumes `log` and captures; the
  worker checks the loaded mode before it handles each item and drops the item, storing
  nothing, when the loaded mode is `off`. The budgets are read by the worker from the same
  cache. The waits reach the app with its next credits summary (PI-06). No deployment is
  needed for any change.
  *(test: each combination of mode and the two VM values gives the stated effective state;
  project numbers `1`, `123456789012` and 18 nines are valid; empty, `0`, `0123`, `-5`,
  `+5`, `12a`, 19 digits and 20 digits are not; each editor bound and one past it; an item
  captured before the first load is dropped by the worker when the loaded mode is `off`)*
- PI-06 **The app learns the configuration from the credits summary.** `GET /api/credits`
  (HA-15) adds `integrity`: when the effective state is `logging` it is
  `{"cloudProjectNumber": "<digits>", "aiWaitMs": <int>, "voucherWaitMs": <int>}`, the
  number as a JSON string, plus `"purchaseWaitMs": <int>` once spec 43 is built (BL-07,
  BL-60); otherwise it is `null`. The app keeps it with the summary it already remembers (NV-12a).
  A `play` build requests tokens only while the last summary it has (fresh or remembered)
  holds a non-null `integrity`. With no summary ever loaded, it requests none.
  *(test: summary with and without `integrity` for each effective state)*
- PI-07 **Config parsing in `core/`.** `IntegrityConfig.fromSummary(json)` returns `Off`
  when `integrity` is missing, `null`, not an object, or its `cloudProjectNumber` is not a
  JSON string holding a valid project number (PI-05: 1 to 18 digits, no sign, first digit
  not `0`). A JSON number in `cloudProjectNumber` (for example `123456789012` without
  quotes) is `Off`. Otherwise it returns `On(cloudProjectNumber: Long, aiWaitMs,
  voucherWaitMs, purchaseWaitMs)`, with each wait clamped to 100..3,000 ms and a missing or
  non-integer wait (including a JSON string such as `"800"`) replaced by its default (800,
  2,000 and 2,000; `purchaseWaitMs` is BL-60). The server sends the number as a string, the
  same digits as the VM value after trimming. *(test: missing, null, empty string, letters,
  a leading zero, a sign, 19 digits, a JSON number, `"123456789012"` gives `On`, wait 0
  becomes 100, wait 10,000 becomes 3,000, missing wait becomes default, `purchaseWaitMs`
  missing becomes 2,000)*

## App (play flavor)

- PI-10 **Warm-up and configuration changes.** When the configuration turns `On` (at app
  start from the remembered summary, or when a summary refresh first returns it), the app
  prepares a standard token provider in the background with the configured Cloud project
  number. Preparing never runs on the main thread and never delays the first screen. When
  the configuration turns `Off`, the app drops the provider and stops requesting tokens.
  A **configuration change** is a summary whose configuration differs from the one in use:
  - a different Cloud project number, or `Off` followed later by `On`: the app drops any
    held provider and clears the consecutive transient failures, the non-retryable stop and
    the time of the last prepare attempt, so PI-11 allows a prepare at once; the count of
    prepare attempts in the current IST day is kept;
  - only the waits differ (same project number, still `On`): the held provider and all
    prepare state are kept; the new waits apply to the next action.
  **When the app asks PI-11.** It runs the prepare policy and prepares when it says
  `Prepare`: (a) on a configuration change and when the configuration turns `On`; (b) at the
  start of each PI-03 action; (c) right after a provider is dropped
  (`INTEGRITY_TOKEN_PROVIDER_INVALID`, PI-13); (d) when a transient-retry timer (PI-11 rule
  3) fires. Only transient retries use timers. The 6-hour refresh (rule 6) and any prepare
  that PI-11 refuses at (c) happen at the next action start; the app runs no other
  background timer for integrity. *(test: a fake provider source sees one prepare after an
  `On` summary and none after an `Off` one; a new project number prepares at once even
  within 60 seconds of the last attempt and keeps the day count; a waits-only change
  prepares nothing; a provider 6 hours old is refreshed at the next action, not before)*
- PI-11 **Prepare policy in `core/`.** `IntegrityPreparePolicy.decide(now, state)` returns
  `Prepare` or `Wait`. `state` holds: whether a provider is held, whether a prepare is in
  flight, the time of the last prepare attempt, the number of prepare attempts in the current
  IST day, the consecutive transient failures, whether a non-retryable failure has stopped
  preparing, and the provider's age. Rules, in order:
  1. a prepare in flight: `Wait`;
  2. 10 prepare attempts already this IST day: `Wait` (**Default**, well inside Google's 5 a
     minute per instance and the 10,000 a day shared limit);
  3. after consecutive transient failures (PI-13): after the 1st, the next attempt is
     allowed 5 seconds after the time of the last prepare attempt; after the 2nd, 10 seconds; after
     the 3rd, 20 seconds; after the 4th, `Wait` until the app process restarts or a
     configuration change (PI-10) clears it (Google's background retry schedule,
     error-codes page). Before its delay has passed, `Wait`; once it has passed, `Prepare`
     (also when a failed refresh left the older provider in use). These delays replace rule 5's
     60-second gap while there are consecutive transient failures; a successful prepare
     resets the count to 0;
  4. after a non-retryable failure (PI-13), `Wait` until the app process restarts or a
     configuration change clears it;
  5. no provider held and at least 60 seconds since the last attempt (or no attempt yet):
     `Prepare`;
  6. a provider held that is 6 hours old or older, and at least 60 seconds since the last
     attempt: `Prepare` (refresh, **Default**; Google advises re-preparing periodically but
     gives no lifetime); the old provider stays in use until the new one is ready;
  7. otherwise `Wait`.
  Every prepare attempt, whatever its result, counts toward rule 2 and sets the time of the
  last attempt. The day count resets at midnight IST (the calendar day, not the phone's food
  day). *(test: one case per rule, including: 4.9 s after the 1st transient failure `Wait`
  and 5 s `Prepare`; 10 s after the 2nd; 20 s after the 3rd; after the 4th `Wait` at any
  later time; a transient retry at 5 s is allowed although less than 60 s have passed; the
  midnight IST reset)*
- PI-12 **Request hash in `core/`.** `IntegrityRequestHash.compute(action, requestId)`
  returns the lowercase hexadecimal SHA-256 (64 characters) of the UTF-8 bytes of
  `ahaarly-integrity-v1|<action wire value>|<requestId>`, where `requestId` is the request's
  UUID written in lowercase with hyphens. This function and the UUID rule apply to
  `ai_request` and `voucher_redeem` only; `play_purchase` binds to the purchase token instead
  (BL-61, PI-40). A **UUID** here is exactly the 36-character hyphenated form
  `8-4-4-4-12` of hexadecimal digits, in any letter case, with no other characters. Braces
  (`{...}`), the 32-digit form without hyphens, a `urn:uuid:` prefix, and leading or
  trailing spaces are not UUIDs: the app's function returns `null`, and the server treats
  the id as unusable (outcome `no_request_id`, PI-22). Version and variant digits are not
  checked. Input case does not matter (an upper-case UUID gives the same hash). The hash holds no
  voucher code, account id, email, prompt or other personal data. The server computes the
  same function (PI-22) and both sides test the same vectors: *(test)*

  | Action | Request id | requestHash |
  |---|---|---|
  | `ai_request` | `3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f` | `d32627342b5f46628d7fb392b54f4713605229c37bce9daf5dc5916a94f1bb10` |
  | `ai_request` | `3F2B8C1E-5D4A-4E7B-9C0D-1A2B3C4D5E6F` | `d32627342b5f46628d7fb392b54f4713605229c37bce9daf5dc5916a94f1bb10` |
  | `voucher_redeem` | `3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f` | `84899424662fb0a6e515dd200308472578e47a82a3863cbb97d060799699fcf1` |
  | `ai_request` | `00000000-0000-4000-8000-000000000001` | `fc8e732bc9c09f7634e0be29d522ee9ec197b9e4c1238c3319c3a15cecebe1c2` |
  | `ai_request` | `not-a-uuid` | `null` |
  | `ai_request` | `{3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f}` | `null` |
  | `ai_request` | `3f2b8c1e5d4a4e7b9c0d1a2b3c4d5e6f` | `null` |
  | `ai_request` | ` 3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f` (leading space) | `null` |

  The request id is the one the server already sees: `Ahaarly-Request-Id` for an AI request
  (HA-10, one per HTTP attempt), and `Idempotency-Key` for a voucher redemption (HA-84). With
  integrity `On`, the app always sends a new UUID `Idempotency-Key` with each redemption it
  starts (a retry of the same redemption reuses its key, as HA-84 allows), so the hash can
  always be recomputed.
- PI-13 **Getting the token, within a wait budget.** For each action of PI-03, while the
  configuration is `On`:
  1. the app starts the token request as soon as the request id exists, in parallel with
     the rest of the request's preparation;
  2. it waits for the token at most the action's wait (`aiWaitMs` or `voucherWaitMs`),
     counted from that start; if a prepare is in flight, that wait covers it too;
  3. with a token in time, it sends `Ahaarly-Integrity-Token`; otherwise it sends
     `Ahaarly-Integrity-Error` with one code, and discards any token that arrives later;
  4. it always sends `Ahaarly-Integrity-Ms`: the whole milliseconds it waited, 0 to 60,000;
  5. it never retries a token request inside an action, and never delays, cancels or fails
     the action because of the token. The action proceeds the moment the token arrives or
     the wait ends, whichever is first.
  Error codes sent (**Default**):
  - the Play library's error code name, as reported (for example `NETWORK_ERROR`,
    `TOO_MANY_REQUESTS`, `GOOGLE_SERVER_UNAVAILABLE`, `CLIENT_TRANSIENT_ERROR`,
    `INTERNAL_ERROR`, `INTEGRITY_TOKEN_PROVIDER_INVALID`, `API_NOT_AVAILABLE`,
    `PLAY_STORE_NOT_FOUND`, `PLAY_SERVICES_NOT_FOUND`, `PLAY_STORE_VERSION_OUTDATED`,
    `PLAY_SERVICES_VERSION_OUTDATED`, `CLOUD_PROJECT_NUMBER_IS_INVALID`, `APP_NOT_INSTALLED`,
    `APP_UID_MISMATCH`, `CANNOT_BIND_TO_SERVICE`, `REQUEST_HASH_TOO_LONG`);
  - `TIMEOUT` when the wait ended first;
  - `PROVIDER_NOT_READY` when no provider is held and none is being prepared (for example the
    prepare policy is waiting);
  - `UNKNOWN` for any other failure, including: an `ai_request` or `voucher_redeem` whose
    request id is not a UUID (PI-12 gives `null`, so no token is requested and `Ms` is 0);
    and a token that arrived in time but that the app's HTTP client refuses as a header
    value (the token is discarded and the error header sent instead).
  When no provider is held and a prepare is in flight or starts at the action (PI-10 (b)),
  the action waits for that prepare and then the token within the same wait. If that
  prepare fails before the wait ends, the header carries that prepare's Play error code
  (for example `NETWORK_ERROR`), not `PROVIDER_NOT_READY`; if the wait ends first, `TIMEOUT`.
  `IntegrityErrorCode.normalise(raw)` in `core/` maps a raw name to the header value: a name
  that matches `[A-Z0-9_]{1,64}` passes unchanged; anything else, including an empty or null
  value, becomes `UNKNOWN`. *(test)*
  `INTEGRITY_TOKEN_PROVIDER_INVALID` also drops the provider so the prepare policy (PI-11)
  prepares a new one in the background. `NETWORK_ERROR`, `TOO_MANY_REQUESTS`,
  `GOOGLE_SERVER_UNAVAILABLE`, `CLIENT_TRANSIENT_ERROR` and `INTERNAL_ERROR` from a prepare
  count as transient failures for PI-11; every other prepare error counts as non-retryable.
  *(test: with a fake token source that answers after the budget, the request is sent with
  `TIMEOUT` and no later than the budget plus 50 ms; with a fake that fails, the action
  proceeds at once with the error code)*
- PI-14 **Header builder in `core/`.** `IntegrityHeaders.of(result, waitedMs)` returns the
  headers to add: for a token, `Ahaarly-Integrity-Token` and `Ahaarly-Integrity-Ms`; for an
  error, `Ahaarly-Integrity-Error` (normalised by PI-13) and `Ahaarly-Integrity-Ms`; for
  `Off`, no headers. `waitedMs` is clamped to 0..60,000. Never both token and error.
  *(test)*
- PI-15 **Nothing about the token is kept or shown.** The app does not store the token, the
  provider or verdicts in Room, DataStore, backups, Drive sync, telemetry, crash reports or
  logs; it holds them in memory only. No screen, label or setting mentions integrity,
  except the in-app privacy page, which carries the PI-51 section.
  Diagnostics and usage telemetry (spec 21) gets nothing new. **Default.**

## Server

- PI-20 **Capture on the request path, never decode there.** While the mode is `log`, the
  hosted AI proxy and the voucher redemption endpoint read the three integrity headers for
  every request whose session is valid and whose account is active (HA-11 check 1, or the
  session check of HA-41), before any other check, and hand one capture item to an in-process
  bounded queue without waiting. Capturing adds no database or network call to the request
  path. The integrity headers are never forwarded to Anthropic (HA-13), never logged, and
  never written to error reports or telemetry; the token stays in memory only until it is
  decoded or dropped. With the mode `off`, the headers are ignored and nothing is captured.
  *(test: a request with a token header shows the same latency path, the forwarded upstream
  request has no `Ahaarly-Integrity-*` header, and no log line contains the token)*
- PI-21 **Reading the headers.** `PlayIntegrityCapture.Read(headers)` returns exactly one of:
  - `Token(value, waitedMs)`: one `Ahaarly-Integrity-Token` value of 1 to 16,384 characters
    from the set `A-Z a-z 0-9 - _ . = + /` and no `Ahaarly-Integrity-Error`;
  - `ClientError(code, waitedMs)`: one `Ahaarly-Integrity-Error` value matching
    `[A-Z0-9_]{1,64}` and no token;
  - `Absent`: neither header;
  - `Malformed(reason)`, with exactly one of these reason codes, checked in this order:
    `both_headers` (a token and an error header are both present), `repeated_header` (the
    token or the error header appears more than once, or one header holds a comma-joined
    list), `empty_value` (the token or error header is present with an empty value),
    `token_too_large` (a token over 16,384 characters), `token_characters` (a token with a
    character outside the set above), `error_code` (an error value that does not match
    `[A-Z0-9_]{1,64}`).
  `waitedMs` is the `Ahaarly-Integrity-Ms` value when it appears exactly once and is plain
  ASCII digits only (no sign, no spaces, no decimal point) with a value from 0 to 60,000;
  otherwise it is null. So `250` gives 250; `+250`, ` 250`, `250.0`, `-1`, `60001`, an
  empty value and a repeated `Ms` header give null. A null `waitedMs` never makes the read
  `Malformed`. The 16,384-character cap is a **Default** (PI-Q4). *(test: one case per
  branch and per reason code, and each `Ms` example above)*
- PI-22 **Decode worker.** A background worker takes capture items from the queue (capacity
  1,000, **Default**) and handles each one; at most 2 decodes run at a time (**Default**).
  For each item it works out the request id (the AI request's `Ahaarly-Request-Id`, or the
  redemption's `Idempotency-Key`, else the body's `requestId`; usable only when it is a UUID
  by PI-12's rule) and the expected hash (PI-12; for `play_purchase`, BL-61), then decides:
  1. `Absent`, `ClientError` or `Malformed`: store the record (PI-24) with outcome
     `absent`, `client_error` or `malformed`, no decode;
  2. no usable request id: outcome `no_request_id`, no decode;
  3. service not configured: outcome `not_configured`, no decode;
  4. decoding paused (below): outcome `decode_paused`, no decode;
  5. budget (PI-23) says skip: outcome `budget_account` or `budget_global`, no decode;
  6. otherwise call Google's `decodeIntegrityToken` for package `com.piyushdoorwar.ahaarly`
     with a 10-second timeout, once. The token is never decoded twice and a failed decode is
     never retried (a second decode returns blanked verdicts). Outcome `decode_failed`,
     with the stored Google HTTP status, when: Google answers with a non-2xx status (that
     status); Google answers 2xx but the body is not JSON or has no `tokenPayloadExternal`
     object (that 2xx status); or there is no answer within 10 seconds, the connection
     fails, or an access token cannot be obtained (status 0). A `401`, `403` or `429` from
     Google also pauses decoding for 15 minutes (**Default**) and is shown in admin. A 2xx
     with a `tokenPayloadExternal` object is a success and is summarised by PI-23a.
  The pause, the time and status of the last Google error, the time of the last successful
  decode and the dropped-items counter are held in the API's memory only: they are not
  stored, and an API restart clears them (no pause, no last error, no last success shown
  until the next decode). Because up to 2 decodes run at once, the budget check (PI-23) of
  one item can run before another in-flight decode is counted, so a day's decodes may
  exceed a budget by at most 1 (concurrency minus 1); this is accepted.
  When the queue is full, the item is dropped and an in-process counter of dropped items
  (since the API started) goes up; nothing else happens. The worker never affects the
  request, its charge or its answer. *(test: with a fake decoder, one case per step; a 403
  pauses and the next item within 15 minutes is `decode_paused`; a full queue drops)*
- PI-23 **Decode budget.** `PlayIntegrityBudget.Decide(accountDecodesToday,
  serviceDecodesToday, perAccountLimit, serviceLimit)` returns `Decode`, `SkipAccount` or
  `SkipService`. `SkipService` when `serviceDecodesToday >= serviceLimit`; else
  `SkipAccount` when `accountDecodesToday >= perAccountLimit`; else `Decode`. Counts are
  decodes attempted (records whose outcome came from a Google call, including
  `decode_failed`) in the current IST calendar day, read with a database count, not loaded
  rows. Defaults 100 and 8,000 (PI-05): 8,000 leaves 2,000 of Google's default 10,000
  daily decryptions for testing and spikes. *(test: limits of 0, equal, one below, service
  checked before account)*
- PI-23a **Verdict summary.** `PlayIntegrityVerdict.Summarise(payload, expectedPackage,
  expectedHash, receivedAt)` takes the decoded `tokenPayloadExternal` and returns one outcome,
  the first that applies:
  1. `request_mismatch`: `requestDetails.requestPackageName` is not `expectedPackage`, or
     `requestDetails.requestHash` is not `expectedHash` (exact, case-sensitive), or either is
     missing;
  2. `stale`: `requestDetails.timestampMillis` is missing, more than 120 seconds before
     `receivedAt`, or more than 60 seconds after it (**Default** window; Google states no
     maximum age);
  3. `unevaluated`: `appIntegrity.appRecognitionVerdict` is `UNEVALUATED` or missing (this
     is also what a replayed token looks like);
  4. `app_unrecognized`: `appRecognitionVerdict` is `UNRECOGNIZED_VERSION` (or any value other
     than `PLAY_RECOGNIZED`), or `appIntegrity.packageName` is not `expectedPackage`;
  5. `device_failed`: `deviceIntegrity.deviceRecognitionVerdict` holds neither
     `MEETS_DEVICE_INTEGRITY` nor `MEETS_BASIC_INTEGRITY` (including missing or empty);
  6. `device_basic_only`: it holds `MEETS_BASIC_INTEGRITY` but not `MEETS_DEVICE_INTEGRITY`;
  7. `unlicensed`: `accountDetails.appLicensingVerdict` is not `LICENSED`;
  8. `pass`.
  **Field types.** Google sends its 64-bit integer fields (`requestDetails.timestampMillis`,
  `appIntegrity.versionCode`) as JSON strings of digits; the server accepts either a JSON
  string of digits or a JSON integer for them. Any field of the wrong JSON type (for example
  a number where a string is expected, an object where a list is expected, or a string that
  is not digits for an integer field) is treated as missing, with the result the rules
  above give for missing. **Device labels** are stored only when each matches
  `[A-Z0-9_]{1,64}`; others are dropped; at most the first 8 matching labels are stored.
  Fields the server does not know (new verdicts Google adds, or optional ones the operator
  turns on in Play Console) are ignored, never an error (Play Console response changes
  "take effect immediately"). `testingDetails.isTestingResponse` true is kept as a flag on
  the record and does not change the outcome. *(test: one payload per outcome, the order
  between them, unknown extra fields, the window edges at exactly 120 s and 60 s)*
- PI-24 **What is stored per check.** One row per capture item in `credits.integrity_checks`
  (PB-13 schema, EF Core migration): id, account id, action, request id (when usable),
  received at, outcome, client error code (for `client_error`), malformed reason, app wait
  ms, decode latency ms, Google HTTP status (for `decode_failed`), and from a decoded payload
  only: `appRecognitionVerdict`, `appIntegrity.versionCode`, the device recognition labels
  (as a list), `recentDeviceActivity.deviceActivityLevel` (if present),
  `appLicensingVerdict`, token age in ms (`receivedAt` minus `timestampMillis`) and the
  testing flag. Never stored or logged: the token, the request hash, certificate digests,
  device recall values, `deviceAttributes`, environment details, request or response bodies,
  voucher codes. **Default.** *(test: after a decode, no column or log holds the token or
  the request hash)*
- PI-24a **Retention.** Records older than 90 days (by received at) are deleted by a daily job.
  **Default.** *(test)*
- PI-25 **Account deletion.** When an account is deleted (GA-L3, HA-81), its integrity records
  are deleted in the same transaction; none are kept after deletion. Pending (queued) items
  for a deleted account are discarded. *(test)*
- PI-26 **Google credentials.** The worker builds Google access tokens from
  `PlayIntegrity:ServiceAccountJson` with the `playintegrity` OAuth scope (standard request
  page), using Google's official .NET client or auth library pinned from its official
  release page; it caches the access token until shortly before it expires. The JSON key is
  never logged, shown in admin, written to the database, put in a URL, telemetry, exports or
  backups (AV-02 rules), and is delivered like the other VM secrets (PB-07): repository
  secret `AHAARLY_PLAY_INTEGRITY_SERVICE_ACCOUNT_JSON` and repository variable
  `AHAARLY_PLAY_INTEGRITY_CLOUD_PROJECT_NUMBER`, both optional in `release_secrets.py` and the
  deploy (RL-07a): when absent, the deploy writes nothing and the API reports
  `not_configured`. Admin shows only whether the key is set and the part of the service account's
  `client_email` before the `@`. The exact IAM role the service
  account needs, if any, is confirmed at setup (operator checklist I3): the developer page
  names only "a service account created in the Google Cloud project linked to your app".
  *(test: missing secret, invalid JSON and a valid fake key give `not_configured`,
  `not_configured` with "Key unreadable" in admin, and `logging`)*

## Admin

All under the existing `/admin` access rules (Cloudflare Access, `Admin:AllowedEmails`).
Nothing in admin ever shows a token or a request hash.

- PI-30 **Hosted AI > Integrity tab.** The HA-60 tab bar gains **Integrity** after **Rate
  card**. It shows: effective state (**Logging**, **Off**, or **Not configured** with what is
  missing: "Service account key", "Cloud project number", or both); key set or not and the
  service account name; Cloud project number; last successful decode time; last Google error
  (status and time); "Decoding paused until" when paused (these three and the dropped count
  are in memory and reset on an API restart, PI-22); items dropped since the API
  started; today's decodes against the service budget. An editor for the five PI-05 admin
  settings creates a new version with a required reason, as HA-35, within the PI-05 ranges. *(test: each effective
  state renders its label)*
- PI-31 **User detail (HA-63).** A section **Integrity checks** shows, for the last 30 days,
  counts by action and outcome, and the latest 20 records: time (IST), action, outcome,
  app recognition, device labels, licensing, activity level, version code, app wait ms and a
  "Test response" mark when the testing flag is set. Empty state: "No integrity checks in the
  last 30 days." Times and day boundaries in this section, in the Integrity tab (PI-30) and
  in PI-32 are in IST and labelled "IST" (for example the column header **Time (IST)**),
  because the decode budgets and day counts are IST days; the rest of admin keeps its own
  time zone. **Default.** *(test: a record received at 2026-12-20 19:00 UTC shows as
  2026-12-21 00:30 IST and counts in the 2026-12-21 IST day)*
- PI-32 **Service overview (HA-64).** Per IST day: captures, decodes, counts by outcome,
  budget skips, decode failures, and accounts with at least one `pass`. Read-only. *(test)*

## Play Billing hook

- PI-40 **Purchases (decided in [43](43-play-billing.md), 2026-12-21).** `POST
  /api/credits/play/purchases` carries the integrity headers with action `play_purchase`,
  captured and decoded as here, still log-only. The bound value is the purchase token, not a
  UUID: `requestHash` = SHA-256 hex of `ahaarly-integrity-v1|play_purchase|<purchaseToken>`
  (BL-61); PI-12's UUID rule does not apply to it. The wait budget is the spec 43 admin
  setting **Token wait for purchases** (BL-05), default 2,000 ms, stored with the Play
  Billing settings and not in `credits.integrity_settings_versions`, returned as
  `integrity.purchaseWaitMs` whenever `integrity` is not null and parsed by PI-07 like the
  other waits (BL-60). Integrity records for purchases keep the purchase's token hash instead of a request
  id (BL-61). Built with spec 43, not under this spec.

## Terms, privacy, Data safety and architecture

- PI-50 **Terms impact (TM-04): not material.** Nothing is blocked, limited or charged on a
  verdict, no user obligation, right, charge, limit, eligibility or liability changes, so the
  Terms version and earlier acceptances stand; the TM-05 review date moves with the release
  as usual. The developer adds this paragraph at the end of clause 9 ("AI services and
  credits"):

  > **App integrity checks.** In the version of Ahaarly installed from Google Play, the app
  > asks Google Play's integrity service to confirm that a hosted AI request or a voucher
  > redemption comes from the genuine app on a genuine Android device. We record the result
  > to detect misuse of hosted AI and vouchers. At present a failed or missing check does not
  > block, limit or charge anything. Before we use these checks to limit or decline requests,
  > we will update these Terms and tell you in the app. The version of Ahaarly from our
  > website does not use this check.

  and in clause 10 changes "Google Play, which provides app updates" to "Google Play, which
  provides app updates and, in the Google Play version, app integrity checks". Turning on
  any enforcement later is a material change (PI-Q1). Spec 43 widens this paragraph to
  credit purchases (BL-71, 2026-12-21).
- PI-51 **Privacy Policy, in-app privacy page (RL-16) and Data safety (PL-16).** The
  website's Privacy Policy and the in-app privacy page add a section **App integrity checks
  (Google Play version)**, in these words or close to them:

  > When the app installed from Google Play sends an AI request or redeems a voucher, it asks
  > Google Play on your phone to confirm that it is the genuine Ahaarly app from Google Play
  > on a genuine Android device. To answer, Google Play collects information about the app
  > and your device, under Google's own terms. The app sends the encrypted answer to
  > Ahaarly's server, which asks Google to read it and keeps only the result (for example
  > whether the app was recognised, whether the device passed Google's checks, the action
  > and the time) with your account for 90 days, to detect misuse of AI credits and vouchers.
  > Ahaarly does not keep the encrypted answer, does not use it to track you, and does not
  > currently block or limit anything because of it. These records are deleted with your
  > account. The version of Ahaarly from this website does not use this check.

  Data safety, from the release that ships this: "Device or other IDs" gains the purpose
  **Fraud prevention, security, and compliance** and becomes **not optional**, because the
  Play build sends a device attestation token with every AI request and redemption (the
  random install ID stays optional for analytics). Collected, not shared: Google Play
  states that the API transfers no data to third parties, and Ahaarly uses the results only
  for its own abuse detection. Re-read Play's definitions when filling in the form (PL-Q18
  convention); over-declare rather than under-declare.
  Spec 43 widens the privacy section to credit purchases (BL-72, 2026-12-21).
- PI-52 **No tracking.** Records are used only to detect misuse of hosted AI, vouchers and
  (later) purchases. They are never used to identify a device across accounts, joined with
  telemetry, or shared (Play Integrity API Terms: "You may not use the Play Integrity API to
  fingerprint or track individual users or devices").
- PI-53 **Architecture impact (ARCH-01).** New third-party data flows: phone to Google Play
  services (token request, `play` flavor only) and Ahaarly API to Google's Play Integrity API
  (`decodeIntegrityToken`, outbound HTTPS); a new server secret (service account key); a new
  in-process queue and worker in the API; a new table `credits.integrity_checks`. The
  developer updates `docs/architecture/ahaarly-platform.drawio`, its matching
  `ahaarly-platform.svg`, and the platform Mermaid reference and architecture text in the
  root README, showing the flow as log-only and as not configured until the operator steps
  are done. `ahaarly-learning.*` is unaffected.

## Acceptance

- Unit and integration tests for every *(test)* above, with fake token sources and a fake
  Google decoder; CI makes no call to Google.
- Operator, on a Play-installed internal-track build on a certified phone, after checklist
  I1..I5: one typed meal and one voucher redemption each show a decoded record in the
  account's user detail, expected outcome `pass`; the same build with integrity `off` in
  admin sends no integrity headers after the next summary refresh; a `site` build's requests
  show `absent`.

## Open

Tracked in [open-questions.md](open-questions.md): PI-Q1 enforcement, PI-Q2 optional
environment verdicts, PI-Q3 Google's daily quota before the open beta, PI-Q4 token size
against the header cap.
