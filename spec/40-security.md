# 40 Security decisions and gaps

Status: Approved 2026-12-20. SEC-14..SEC-21 added 2026-12-25: SEC-14, SEC-15, SEC-17, SEC-18 and SEC-19
are built, SEC-13 app lock, SEC-16 and SEC-20 built 2026-12-29 with the phone check pending; SEC-21, the
security pass before the open beta, is not done.
SEC-01, SEC-03 and SEC-04 built on 2026-12-20; SEC-02 (LT-14) built on 2026-12-22. The operator asked for a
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
  app action behind its visible card and tap, and keeps every write behind the review table
  (a food the user picks with Select food is reviewed on its card, CF-20; Claude cannot create that card).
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
  refresh (`SessionAuthFilter`); the server revokes only on sign-out or account deletion.
  *(2026-12-25: the planned answer is now specified as **Sign out on all phones**,
  [19](19-google-auth.md) GA-13; not needed for the Play release.)* Until it is built, the
  Account deletion request (spec 19) is the only way to end another phone's session; changing
  the Google password does not end an Ahaarly session.

## Already in place (verified in code on 2026-12-20, for reference)

- SEC-08 `/admin` validates the Cloudflare Access JWT (issuer, audience, signing keys) and the
  email allowlist (SC-11). Writes need the same-origin `Origin` header (SC-12).
- SEC-09 Session tokens are random 256-bit values stored only as SHA-256 hashes; sign-in has a
  per-IP limit (20 a minute); request bodies are size-capped on the write endpoints.
- SEC-10 Photos lose their EXIF location before storing or sending (DC-11); the Terms reader's
  WebView has JavaScript and file access off; the app has no logging calls; the photo
  FileProvider is not exported; cleartext traffic is off by default; source URLs must be HTTPS
  with no credentials and are rendered escaped with `rel="noopener noreferrer"`; Dependabot
  covers Gradle, GitHub Actions, npm, NuGet and Docker (checked 2026-12-25); release signing
  is pinned (RL-04, RV-Q4).

## Not covered, to schedule

- SEC-11 Biometric app lock: written out as SEC-13, approved and built 2026-12-29.
- SEC-12 A deeper pass: dependency vulnerabilities (Gradle and NuGet), Cloudflare and tunnel
  settings, the Drive backup and restore flow, and a review of the hosted AI proxy against
  abuse. Raise it before Play production (spec 23). *(2026-12-25: its scope and date are SEC-21.)* Play Integrity checks on hosted AI and
  voucher redemption, log-only, are specified in [42](42-play-integrity.md) (PL-Q22); any
  enforcement waits for PI-Q1.

## Second round (SEC-13..SEC-21, 2026-12-25)

*(Source: the gap review, [47](47-gap-review.md): the Android code, manifest, backup reader and
chat renderer read against this spec and Android's security guidance. Defaults are marked
**Default**.)*

- SEC-13 **App lock (Approved and built 2026-12-29, phone check pending).** Settings > Data sharing gets **Lock Ahaarly**, Off by
  default. On, the app asks for the phone's fingerprint, face or screen lock (Android's own
  prompt) at a cold start and after 1 minute in the background (**Default**; the choices are
  Immediately, 1 minute and 5 minutes).
  - Until it is unlocked, a plain screen with the logo and **Unlock** covers everything; no food,
    chat or figure is drawn, read by TalkBack or shown in recent apps.
  - A reminder tap, an app icon shortcut (NV-18) or something shared in (DC-19) waits, and goes
    on after the unlock. A reply that is running goes on.
  - A phone with no screen lock shows "Set a screen lock on your phone first." and the switch
    stays Off. If the screen lock is removed later, the app opens and the switch turns Off with
    one message saying why, so nobody is locked out of their own log.
  - Turning it off needs an unlock. The setting is not in backups. It guards the screen; it does
    not encrypt anything more (SEC-06).
  - How it is built (2026-12-29): Android's `BiometricPrompt` with the screen lock allowed, which
    needs the `USE_BIOMETRIC` permission (granted at install, no question); Ahaarly only learns
    pass or fail. The time away counts all of the app's own screens as the app. While locked the
    app is not composed, so an open sheet or menu is closed; the page, its scroll and typed text
    that survives a restart are kept. Recent apps show the blank card while the lock is on, whatever
    ST-27 says. Closing the app from recent apps counts as a cold start. Terms impact: none.
    Architecture impact (ARCH-01): none. *(test: each time, the prompt's own trip to the
    background, a cancelled prompt, a closed app)*
- SEC-14 **Links in Claude's replies are inert until I agree** (built; written down now). Only
  `https://` links with a host are tappable; any other link shows as plain text. Tapping one
  asks first and names the site. The app never loads an image, preview or page named in a reply,
  so a planted link cannot send anything by being shown. Added in this round (built 2026-12-27): a host
  written with look-alike letters is shown in its `xn--` form, and an address carrying a user
  name or password is plain text. *(test: http, javascript, intent and data links; an image in
  Markdown makes no request; look-alike and user-name hosts)*
- SEC-15 **Copied health data is marked sensitive** (built 2026-12-27). Every copy the app makes of a
  message, log, total or voucher code sets Android's sensitive flag, so the system's clipboard
  preview hides it ([Android guidance](https://developer.android.com/privacy-and-security/risks/secure-clipboard-handling)).
  The flag hides the preview only; other rules of the clipboard are Android's. Product barcodes
  and the deletion reference are not flagged. The app never reads the clipboard by itself
  (UC-03). The voucher field turns off suggestions, autocorrect and keyboard learning. *(test:
  the flag per kind of copy)*
- SEC-16 **Screens that cannot be undone ignore covered taps** (built 2026-12-29). Terms acceptance,
  Buy credits, Redeem, account deletion, **Erase data on this phone** (ST-29), Drive restore and
  deleting Drive backups drop a tap that arrives while another app's window covers them, and say
  "Another app is covering this screen. Close it and try again."
  ([Android guidance on tapjacking](https://developer.android.com/privacy-and-security/risks/tapjacking)).
  No new permission. TalkBack, Switch Access and other declared accessibility tools keep
  working. A tap counts as covered when Android marks it as passed through another app's window;
  a bubble or side panel elsewhere on the screen does not block it, since a phone's own floating
  controls would then lock me out of these screens (**Default**). A restore from a file and the
  database recovery restore have the same guard. *(test: a covered tap does nothing on each
  screen; device check with TalkBack)*
- SEC-17 **What comes in is limited before it is used.** A backup file, a Drive backup and a
  shared item (DC-19) are read as untrusted.
  - Built: a photo in a backup is at most 8 MB, its name must be `<date>/<name>.jpg` or the
    profile photo, repeated fields and photos are refused, and nothing is written outside a
    staging folder before I confirm.
  - Built 2026-12-27 (**Defaults**): at most 20,000 photos and 200,000 rows of any kind; one row at
    most 2 MB; free space checked first (QR-02 in [47](47-gap-review.md)). Past a limit the whole
    import is refused with "This file is too large to be an Ahaarly backup." and nothing changes.
  - Built 2026-12-29 with DC-19: a shared image at most 50 MB and 100 megapixels
    before it is scaled down (DC-11).
  *(test: a name with `..`, a repeated photo, an oversized photo, too many rows, a huge image)*
- SEC-18 **The ways into the app are a closed list** (built as a test 2026-12-27). They are: the
  launcher, the Health Connect rationale and usage screens (HC-02), the water reminder's tap
  (DH-45), app icon shortcuts (NV-18) and sharing in (DC-19). None of them can send a message,
  log, edit, delete, redeem, buy, restore or change a setting: each opens a screen or stages
  something I then act on. Unknown actions, extras and links are ignored without a crash. A new
  exported component needs a line here first. Library parts that only Android or Google Play
  services can call (they need a permission no other app can hold) are not ways in, nor is the
  service the Health Connect library declares for its own use. *(test: the
  merged manifest of both flavors exports exactly this list; each way in with missing, wrong and
  extra data)*
- SEC-19 **TLS yes, pinning no** (decided 2026-12-25). All traffic is HTTPS with Android's default
  trust, which ignores certificates a user or employer installs. The app does not pin a
  certificate or key: Cloudflare renews the site's certificate on its own schedule, and a stale
  pin would lock every user out until they updated. The session token is what protects an
  account, and it is revocable (GA-13). *(test: no cleartext and no user-installed trust in the
  merged network configuration)*
- SEC-20 **Known holes fail the build** (built 2026-12-29). CI checks the Gradle, NuGet and npm
  dependencies of a push against a public advisory list and fails on a known high or critical
  vulnerability in something that ships. An exception is one line with a reason and an end date
  of at most 30 days (**Default**), in `.github/dependency-exceptions.txt`. The list is
  [OSV.dev](https://google.github.io/osv.dev/post-v1-querybatch/), which gathers the GitHub, NuGet,
  npm and Maven advisories; `scripts/check_dependencies.py` sends it the names and versions of
  what ships, nothing else, and an answer it can't get fails the step. Test and build tools are
  left out because they never reach a phone or the server. *(test: a fixture with a known vulnerable version fails; an expired exception
  fails)*
- SEC-21 **The deeper pass has a date and a list.** SEC-12's pass is done before the open beta
  (M10c), not only before production, because that is when strangers arrive. It covers: the
  SEC-20 result for every dependency; Cloudflare, Tunnel and Access settings against
  [18](18-packaged-food-backend.md); Drive connect, backup, restore and disconnect with a second
  account; the hosted AI proxy (replayed, oversized, malformed and parallel requests, another
  user's request ID); voucher and purchase abuse; the release APK opened for secrets and
  debug code; and each SEC line here. The result, with what was not covered, goes to
  `spec/decisions.md`. It is an item on the operator checklist.

## Terms and architecture impact

Terms: none for SEC-01..SEC-19 (no new data is collected; the app lock uses Android's prompt and
Ahaarly never sees a fingerprint or face). Architecture (ARCH-01): a rate limiter on an existing
endpoint, a preference and a window flag; no new service, store or data flow.
