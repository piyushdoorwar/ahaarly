# 40 Security decisions and gaps

Status: Approved 2026-12-20. SEC-01, SEC-03 and SEC-04 built on 2026-12-20; SEC-02 (LT-14) built on 2026-12-22. The operator asked for a
review of code against the specs for security gaps that were never decided. The review read the
Android manifest, the backend's auth, limits and URL handling, and the AI paths. It was targeted,
not a full audit: dependency vulnerabilities, the Cloudflare and tunnel configuration and the
Drive backup flow were not covered (SEC-12). Each item below has an owning spec for the detail.

## To build

- SEC-01 **Rate-limit the barcode lookup.** `GET /api/v1/catalog/products/{barcode}` (SC-14) had
  no limit, unlike sign-in, the AI proxy and draft submission, so any signed-in account could
  enumerate the catalog. It gets **600 lookups a day and 30 a minute per account**, `429` with
  `Retry-After`, counts only. Detail and test: [27](27-shared-food-catalog.md) SC-14. The new
  search endpoint (SC-28, SC-29) keeps its own limits.
- SEC-02 **Prompt injection into the food chat.** Web search results and catalog text reach
  Claude, which holds tools that can act; spec 35 AV-20 covered only the admin check. The chat
  now treats tool results and web text as data, validates the web-search query (product name only,
  at most 100 characters, no email, phone or URL, shown in the card before it runs), keeps every
  app action behind its visible card and tap, and keeps every write behind the review table.
  Detail and tests: [15](15-lookup-tools-and-health-context.md) LT-14, LT-12.
- SEC-03 **Blank recents thumbnail.** Food and health data showed in the recent-apps preview.
  A Settings switch, On by default, hides it with `setRecentsScreenshotEnabled(false)`
  (minSdk 34 supports it); screenshots stay allowed. Detail: [04](04-settings.md) ST-27. A
  biometric app lock is not decided; revisit if users ask (SEC-11).
- SEC-04 **The server never fetches a contributed URL.** The code already stores and links
  source URLs without fetching them; this makes it a rule so a later feature cannot add a
  server-side fetch of user-supplied URLs (server-side request forgery). Detail and tests:
  [27](27-shared-food-catalog.md) SC-31.

## Recorded decisions (nothing to build now)

- SEC-05 **Brute-force counters stay in memory.** The voucher failure limits (5 an hour per
  account, 20 an hour per IP) and the idempotency caches reset on an API restart, and are not
  shared across origins (RV-Q3, HA-84). Accepted: there is one origin, an attacker cannot force
  a restart, and the worst case is a few extra guesses against voucher codes or an "already
redeemed" message. Revisit with a second origin.
- SEC-06 **Local data relies on Android's own protection.** Room, photos and DataStore sit
  unencrypted in the app sandbox with Android backup off (ST-03); the session token is
  encrypted with Tink (spec 01). The app adds no database encryption (no SQLCipher): Android's
  file-based encryption protects a locked phone, and an unlocked or rooted phone exposes the
  data to its holder either way. Revisit if the app ever stores something Android's lock does
  not protect.
- SEC-07 **A lost phone cannot be signed out remotely.** Sessions last 90 days with a sliding
  refresh (`SessionAuthFilter`); the server revokes only on sign-out or account deletion. A later
  **Sign out of all devices** action in Profile is the planned answer; not needed for the
  Play release. Until then the Google account password change and the Account deletion request
  (spec 19) are the recovery routes.

## Already in place (verified in code on 2026-12-20, for reference)

- SEC-08 `/admin` validates the Cloudflare Access JWT (issuer, audience, signing keys) and the
  email allowlist (SC-11). Writes need the same-origin `Origin` header (SC-12).
- SEC-09 Session tokens are random 256-bit values stored only as SHA-256 hashes; sign-in has a
  per-IP limit (20 a minute); request bodies are size-capped on the write endpoints.
- SEC-10 Photos lose their EXIF location before storing or sending (DC-11); the Terms reader's
  WebView has JavaScript and file access off; the app has no logging calls; the photo
  FileProvider is not exported; cleartext traffic is off by default; source URLs must be HTTPS
  with no credentials and are rendered escaped with `rel="noopener noreferrer"`; Dependabot
  covers Gradle and Actions; release signing is pinned (RL-04, RV-Q4).

## Not covered, to schedule

- SEC-11 Biometric app lock (optional, later).
- SEC-12 A deeper pass: dependency vulnerabilities (Gradle and NuGet), Cloudflare and tunnel
  settings, the Drive backup and restore flow, and a review of the hosted AI proxy against
  abuse. Raise it before Play production (spec 23). Play Integrity checks on hosted AI and
  voucher redemption, log-only, are specified in [42](42-play-integrity.md) (PL-Q22); any
  enforcement waits for PI-Q1.

## Terms and architecture impact

Terms: none (no new data is collected). Architecture (ARCH-01): a rate limiter on an existing
endpoint, a preference and a window flag; no new service, store or data flow.
