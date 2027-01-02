# 19 Google sign-in and user accounts

Status: Approved (GA-13 sign out on all phones built 2026-12-29, phone check pending, needs the backend deploy; GA-12 first-run setup replaced by spec 39, 2026-12-18; GA-L2a submission and GA-L6 recovery/waitlist feedback implemented; CI/device acceptance pending; GA-07 pre-push checklist remains; GA-05's 18-or-older line and Terms of Service link implemented; GA-05b..GA-05f sign-in screen and post-sign-in Terms acceptance revised 2026-12-13, Draft, not built; CI/device acceptance and publication pending, PL-28)

Ahaarly requires a verified Google account before entering the app or calling
application APIs. PostgreSQL stores basic user account details, onboarding state,
and hashed session tokens so returning installs recover their basic profile and
we know who uses Ahaarly without storing chats, meal logs, or photos on the server.

## Backend authentication and user records

- GA-01 Configure the Google Web OAuth 2.0 Client ID in `GoogleAuth:WebClientId`
  (`362336860135-t916ki1gq06j0uqjff09rs9fj1gvlcp0.apps.googleusercontent.com`; no
  client secret in the repository or mobile app). Android OAuth clients are
  registered in Google Cloud project `362336860135` for the release and debug
  signing certificates of `com.piyushdoorwar.ahaarly`, with the OAuth consent screen
  published to production. `POST /api/v1/auth/google` accepts `{"idToken":"..."}`
  with per-IP rate limiting (`429`). Verify the RS256 Google ID token against
  Google's OIDC JWKS (`https://www.googleapis.com/oauth2/v3/certs`), requiring a
  valid signature, `iss` (`https://accounts.google.com` or `accounts.google.com`),
  `aud` matching `GoogleAuth:WebClientId`, lifetime within a one-minute clock skew,
  non-empty `sub` and `email`, and `email_verified == true`. Invalid or unverified
  tokens return `401`; disabled users return `403`; malformed requests return `400`.
  Never log ID tokens, session tokens, or request/response bodies. *(test)*
- GA-02 Store user accounts and sessions in PostgreSQL via EF Core migrations, in the
  `identity` schema with UUIDv7 IDs and row metadata (PB-13..PB-15):
  - `identity.users`: `Id`, unique `GoogleSub`, `Email`, `DisplayName`, `PictureUrl`,
    `ProfileJson` (optional basic profile preferences: birth year, sex, goal,
    daily calorie/protein/fluid/step targets, and diet notes up to 500 characters; the
    calorie target is the last Fixed value only, never the automatic goal, its mode, or the
    Profile weight and height, which stay on the phone, 41 CG-20),
    `SeenNoticesJson` (string keys recording onboarding or prompts already shown to
    the user), `SignInCount`, `CreatedAt`, `LastSeenAt`, and `DisabledAt`.
  - `identity.sessions`: `Id`, `UserId`, unique `TokenHash` (SHA-256 hex digest of a
    256-bit cryptographic bearer token; raw session tokens are never persisted in
    PostgreSQL), `CreatedAt`, `LastSeenAt`, `ExpiresAt` (90-day sliding window,
    extended when fewer than 60 days remain), and `RevokedAt`.
  First sign-in creates the `users` row and returns `isNewUser: true`; returning
  sign-ins increment `SignInCount`, update `Email` and `LastSeenAt`, preserve any
  saved `DisplayName` and `ProfileJson`, and return `isNewUser: false` with the
  stored profile and `seenNotices`. *(test)*
- GA-03 Authenticated endpoints accept `Authorization: Bearer <session_token>`.
  Missing, unknown, expired, or revoked tokens return `401`; disabled accounts
  return `403`.
  - `GET /api/v1/me` returns the signed-in user (`id`, `email`, `displayName`,
    `pictureUrl`, `profile`, `seenNotices`, `createdAt`, `lastSeenAt`) and updates
    `LastSeenAt`.
  - `PUT /api/v1/me/profile` validates and updates `displayName`, basic `profile`
    fields, and merged `seenNotices` keys (at most 64 keys of 1..64 ASCII characters),
    returning the updated user summary. Invalid input returns `400`.
  - `POST /api/v1/auth/logout` revokes the current session (`RevokedAt`) and
    returns `204`. *(test)*
- GA-04 No application API endpoint allows anonymous access: `GET /api/v1/products/{barcode}`
  requires a valid `Authorization: Bearer <session_token>` (`401` when missing or
  revoked, `403` when disabled). Only the public website, release manifests, signed
  APK downloads, and `GET /api/health` remain unauthenticated. `/admin` (protected
  by Cloudflare Access) includes aggregate counts (`totalUsers`,
  `activeUsersLast30Days`, `activeSessions`) without returning personal emails or
  tokens. *(test)* Under [spec 27](27-shared-food-catalog.md) (Approved), `/admin` also
  checks an operator email allowlist (SC-11) and gains a review queue (SC-12).

## Android mandatory sign-in and session persistence

- GA-05 Gate `MainActivity` behind a signed-in Ahaarly session. When signed out,
  show a dedicated **Sign in to Ahaarly** screen using `ui/theme` tokens, with the
  app mark, a concise note that a verified Google account is required, a primary
  **Continue with Google** button, a line under it: "By continuing you confirm you are
  18 or older and agree to the Terms of Service" (PL-Q5), and **Terms of Service** and
  **Privacy Policy** links. Use Jetpack
  Credential Manager (`androidx.credentials` + `googleid`) with `serverClientId`
  set to the Web OAuth Client ID, exchange the Google ID token at
  `https://ahaarly.com/api/v1/auth/google` (strict HTTPS host check),
  and encrypt the returned session token with Tink AEAD backed by Android Keystore
  (`SessionStore`). Never include the session token or ID token in logs, URLs, or
  backups (`BK-03`). *(test)*
- GA-05b **Explicit acceptance after Google sign-in (clickwrap), revised 2026-12-13, Draft,
  not built; the sheet becomes step 1 of the setup with an in-app reader that must be
  scrolled to the end before the tick enables, and re-acceptance does not need the scroll,
  revised 2026-12-18, see 39 ON-04.** Replaces GA-05's "By continuing" line and the earlier plan of a checkbox on
  the sign-in screen. The user signs in first; nothing is asked before **Continue with
  Google** (GA-05c). When the server answers that this Google account has not accepted the
  current Terms (GA-05d), the app shows the acceptance sheet over the sign-in screen,
  before any other screen, profile question or setup step:
  - Title "Before you start", then three short plain lines: estimates can be wrong and are
    not medical advice; AI features use your own Anthropic key and its charges are yours;
    your food log, chats and photos stay on this phone (and your own Google Drive if you
    turn on sync).
  - **Terms of Service** and **Privacy Policy** links that open the full pages, and the
    sheet stays as it was when the user comes back.
  - One unticked checkbox: "I am 18 or older and I agree to the Terms of Service and
    Privacy Policy". **Agree and continue** (primary, 48dp) stays disabled until it is
    ticked, with a visible reason (LK-27). **Not now** (text button) closes the sheet.
  - The sheet cannot be dismissed by an outside tap. Back, or **Not now**, returns to the
    sign-in screen, discards the Google ID token and stores nothing on the phone or the
    server. Signing in again shows the sheet again.
  - While the acceptance is being sent, **Agree and continue** shows progress in place and
    ignores repeat taps (LK-26). A failure keeps the tick and says what to do; an expired
    ID token re-runs Google sign-in once without asking again.
  Why after sign-in, not before: the sign-in screen stays one clear action, and the
  agreement is a single deliberate step instead of a small checkbox beside the button;
  an explicit tick with a recorded version is still the strongest proof of agreement
  under Indian law. Why before the account exists: under the DPDP Act the account's
  personal data (email, name) should not be stored before the user has seen and accepted
  the Privacy Policy. *(test: a declined sheet stores no account and no local session;
  Agree stays disabled until the box is ticked)*
- GA-05c **The sign-in screen is anchored to the bottom, with artwork above, revised
  2026-12-13, Draft, not built.** Today the mark, heading, a two-sentence note, a bordered
  card holding the button, and the links all sit centred. Instead:
  - **Artwork fills the top.** The upper part of the screen, edge to edge under the status
    bar, is Ahaarly's own artwork: an Indian meal theme (a thali, its bowls, steam) drawn as
    vector shapes in the `AhaarlyColors` green family, so it works in light and dark with no
    raw colours. It is decorative: skipped by TalkBack, no text in it. It may move gently
    (three staggered steam wisps, bowls drifting up to 3 vector units, a faint breathing plate halo, one seamless 8-second ease-in-out loop); the
    motion stops at a still frame when "Remove animations" is on or an account action is busy, pauses when the screen is
    not visible or a dialog is open, and never delays input. No video, photo, stock image or person, so it adds
    little to the APK (under 100 KB) and carries no licence or personal-data risk.
  - **Everything to act on sits at the bottom**, in the thumb zone, at the page margin
    (LK-38) and above the navigation bar inset: the app mark and name, one short line
    ("Log what you eat by chatting"), then **Continue with Google** full width at 48dp,
    then any error, then **Terms of Service** and **Privacy Policy** as small links on the
    last line. The bordered card around the button and the two-sentence note are removed;
    no "Welcome back" or other filler line.
  - **Fit.** On a 360 by 640dp screen at default font size the bottom block and the
    artwork both show without scrolling. With large text or a short screen the artwork
    shrinks first, down to nothing; the bottom block never scrolls off. At 600dp and wider
    the block keeps a 420dp maximum width, centred under the artwork.
  - **Other states use the same frame.** Update required, waitlist (GA-10), pending
    deletion, deleted account and rebind (GA-L6..GA-L8) keep their content and actions but
    show them in the bottom block, over a still, shorter artwork.
  - **Not taken from the source video**: sign in and sign up tabs (there is one way in),
    Apple and email buttons (Android, Google only, GA-05), and a "last used" badge (one
    method; Credential Manager already offers the last account).
  Preview first (LK-25) in light and dark, 360dp and 600dp widths, large text and reduced
  motion. *(test: the artwork has no content description and its animation is off when
  animations are disabled)*
- GA-05d **The accepted Terms version is recorded per user, revised 2026-12-13, Draft, not
  built.** The current Terms version is the date in the Terms page's
  `<meta name="ahaarly-terms-version" content="YYYY-MM-DD">`, beside a short "What changed"
  summary on the page (at most three lines). The backend build reads both from
  `site/terms/index.html`, so the page and the server cannot disagree. Only a material
  change (TM-04) moves the version; the per-release review date (TM-05) does not, so a
  routine release never shows the sheet again.
  - `POST /api/v1/auth/google` for a Google account with no `users` row and no
    `acceptedTermsVersion` in the request verifies the token, stores nothing, and returns
    `409` with reason `terms_required`, the current version and summary. The app then
    shows GA-05b. Agreeing re-sends the token with `acceptedTermsVersion`; the server
    rejects a version that is not the current one, otherwise creates the `users` row and
    the acceptance in one transaction, and only then applies the cap and waitlist (GA-09,
    GA-10).
  - A new append-only table `identity.terms_acceptances` keeps the proof: `Id`, `UserId`,
    `TermsVersion`, `AcceptedAt` (server time), `AppVersion`, `Platform` (`android` or
    `web`) and `Kind` (`first` or `updated`). No IP address or device identifier.
    `users.AcceptedTermsVersion` mirrors the latest row for a fast check. The app keeps the
    accepted version locally too, so it can show the gate offline.
  - `/me` and the sign-in response carry `acceptedTermsVersion`, `currentTermsVersion` and
    the summary. *(test: no `users` row exists after a `terms_required` answer; acceptance
    rows are never updated; account deletion moves them to evidence as GA-L7a describes)*
- GA-05e **Re-acceptance when the Terms change, revised 2026-12-13, Draft, not built.**
  When a signed-in user's accepted version is older than the current one, the app learns
  it at the next sign-in, `/me` refresh (GA-06) or app open while online, and shows the
  sheet before the next screen: title "We have updated our Terms", the new version date,
  the "What changed" lines, the links, the same tick and **Agree and continue**. **Not
  now** offers **Sign out** or **Request account deletion** (GA-L1). Until the user agrees,
  server endpoints other than `/me`, `POST /api/v1/me/terms` (the acceptance itself),
  logout and account deletion return `403` with reason `terms_required`, and the app keeps
  everything else closed. Local data is never deleted by declining. While offline the app
  keeps working on the version it last knew; it never blocks on a version it has not seen.
  Agreeing appends a `Kind = updated` row. *(test)*
- GA-05f **No questions before sign-in.** Install, then the sign-in screen, then the
  acceptance sheet, then the setup (39), then the app. There is no intro carousel, survey or profile question
  before the account exists; profile, targets and AI setup stay optional and come later,
  where they are used (ST-16..ST-20, the existing nutrition prompt).
  Terms impact (GA-05b..GA-05f): Terms section 2 ("Accepting these terms") says acceptance
  happens in the app after Google sign-in, that the accepted version and time are recorded,
  and that a material update is shown in the app and must be accepted to keep using the
  service; the Privacy Policy lists the acceptance record (version, time, app version,
  platform) and why it is kept. Both ship in the release that builds this. ARCH-01: the new
  table and the `terms_required` flow update the backend data and auth diagrams with the
  code.
- GA-06 Keep the user signed in across app restarts and temporary offline periods
  so local chat, food/drink logging, and Health Connect sync continue offline once
  authenticated. Hydrate blank local `profileName`, `AboutMe` / daily targets, and
  seen onboarding flags (`nutritionPromptSeen`) from the returned account state on
  sign-in, and sync local Profile edits and newly seen onboarding flags to
  `PUT /api/v1/me/profile` in the background when online. Refresh `GET /api/v1/me`
  on foreground resume at most once every six hours; transient network failures
  preserve the local session, while an authoritative `401` or `403` clears the
  session token and returns to the sign-in screen without deleting local logs.
  *(Amended and built 2026-12-29:)* if reading the saved session fails with a security
  error, the app tries once more after one second, and clears the session only if that also
  fails. Terms impact: none. *(test: one failure then success keeps the session; two clear it)*
  Show the signed-in Google account and a confirmed **Sign out** action on the Profile overview (PR-21; supersedes the Settings location)
  that calls `POST /api/v1/auth/logout` (best-effort offline) and clears the local
  session. *(test)*
- GA-07 Hold the privacy policy and website copy updates (`RL-16`,
  `site/privacy/index.html`, and `PrivacyActivity`) in the pre-push / DNS-cutover
  checklist (`PB-09`) so all account and backend disclosures ship together before
  anything is pushed or cut over.

- GA-08 The first verified Google account that signs in claims this installation's
  local data, including data created before sign-in was required. Store its Ahaarly
  user ID separately from the bearer session and signed-in account cache. Signing
  out, revocation, expiry, and backup restore preserve this association. A different
  account cannot unlock the local data, receive its profile preferences, or enable a
  backup for this installation. Show a message asking the user to sign in with the
  original account. Reinstalling or clearing app storage starts with a new local
  library. An explicitly selected manual backup can be restored as before. *(test)*

- GA-13 **Sign out on all phones** (SEC-07; approved 2026-12-25, built 2026-12-29; needs a backend deploy before the app release that offers it). Settings > Account
  management has **Sign out on all phones** above the erase and deletion actions, with the line
  "Use this if you lost a phone." It asks once: "Every phone signed in to <email> is signed out,
  including this one. A phone that is offline is signed out when it next goes online. Food logs
  stay on each phone." with **Cancel** and **Sign out everywhere**.
  - `POST /api/v1/auth/logout-all` revokes every session of the account in one transaction,
    rate-limited like the other account actions (PB-10). Unlike **Sign out** (GA-06) it needs a
    connection: a failure keeps this phone signed in and offers Retry, so it never claims what
    did not happen.
  - Another phone's next request gets `401` and returns to sign-in without deleting anything
    (GA-06). Its data stays on it behind the sign-in screen.
  - Signing in again on any phone starts a new session as usual. Account deletion already does
    this (GA-L2).
  *(test: two sessions, both refused afterwards; another account untouched; offline and server
  error keep the session; the rate limit)*
  Terms impact: none; name it on the privacy page beside sign-out at TM-05. Architecture impact
  (ARCH-01): one more endpoint on the existing auth service, no new flow.

## Account cap and waitlist

- GA-09 The server admits at most `Accounts:Cap` active accounts (configuration on the VM,
  starting at 500, raised by the operator as capacity allows). An account is active once
  admitted; disabled or deleted accounts do not count. Existing accounts are never
  affected by the cap. Serialize admissions with a database transaction and lock;
  grandfather existing accounts on migration and never revoke admission on cap reduction. *(test)*
- GA-10 A first sign-in while the cap is full creates the `users` row in a `waitlisted`
  state with its place in line, and returns `403` with reason `waitlisted` and that
  place. No session is created. The app shows **Ahaarly is full right now**: the place in
  line, that the app checks again each time it is opened, and **Check again** and **Sign
  out**. Local features that need no account stay closed until admitted (GA-05). *(test)*
- GA-11 When the cap is raised, waitlisted accounts are admitted in order of sign-up, up
  to the new cap. The next sign-in or **Check again** then signs in as usual, with
  `isNewUser: true`. `/admin` shows the cap, active accounts and waitlist length, and the
  operator can admit the next N by hand. There are no push notifications or emails for
  this yet (spec 00 out of scope). Reconcile available slots on startup/periodically
  and on sign-in; manual admission cannot exceed configured capacity. Queue ordering
  uses signup timestamp then ID for ties. Waitlisted devices store only account ID and
  last queue position (not Google tokens); reopen attempts fresh authorized Google
  credentials, and Check again permits interactive verification if needed. A check
  for a different Google account cannot silently switch the waiting account. *(test)*
- GA-11a **Approved, near-term.** Measure PostgreSQL lock waits and end-to-end latency
  for returning sign-ins while sign-ups, waitlist checks and operator admissions run.
  If meaningful contention is confirmed, shorten the admission transaction or keep
  returning sign-ins outside its lock where the existing account state allows it. Preserve
  atomic cap enforcement, queue ordering, session creation and revocation, and the existing
  suspension, deletion and reactivation rules. Verify those paths with concurrent requests
  against PostgreSQL and compare p95 returning sign-in latency before and after. This
  targeted check can run before the broader capacity test in PB-11a.
  Initial measurement harness implemented (CI pending): isolated PostgreSQL 17,
  two independent test origins, returning-only and mixed request p95, controlled
  lock-wait observation, cap/FIFO/session and deletion-cancellation assertions.
  Follow-up harness: three matched returning-only and mixed waves, with common-start
  returning, signup, waitlist check and operator admission tasks. Test-only EF command
  interception measures all successful admission lock acquisition statement durations
  (including execution/transport, excluding process-gate and transaction-open time).
  Independent PostgreSQL polling records distinct relation/mode waits using backend PID
  and waitstart, reporting observed lower-bound p50/p95/max and sample/poll counts;
  unobserved waits are unknown, not zero. Short waits can escape polling. HTTP returning
  p50/p95 and mixed/baseline p95 ratio are reported with matched denominators. Preserves
  cap, FIFO, session uniqueness/revocation and deletion cancellation assertions. This is
  an isolated synthetic baseline, not representative production traffic. No lock change
  is enabled and no before/after improvement is claimed; representative measurement,
  any justified optimization and its regression comparison remain pending. CI pending.

## Account deletion request, before Google Play

Status: Built (GA-L1..GA-L8), in the app, the backend and the `/delete-account` page. Required before publishing on Google Play.

- GA-L1 Put **Request account deletion** at the bottom of Settings in an Account
  management section after About, using danger-coloured text with a brief explanation.
  The in-app and website privacy-policy deletion links use the danger token; other links
  remain accent green. Explain that Ahaarly will
  suspend access while the request is reviewed. Explain that local data and files
  in the user's Drive remain under their control. Ask for confirmation before
  submitting the request.
- GA-L2 Verify the session, create a pending request in PostgreSQL and suspend the
  account in the same transaction. Revoke its active sessions. Keep one open request
  per account so a retry cannot create a duplicate. Return a receipt with the
  request reference and show it before returning to the sign-in screen. A failed
  submission shows how to retry. A subsequent sign-in for a pending request explains
  that access is suspended during review and shows the reference (GA-L6). *(test)*
- GA-L2a **Reliable request feedback (LK-19).** In the existing Android deletion
  flow, keep the confirmation open while submitting, show "Submitting request…"
  immediately, and block duplicate requests, sign-out, and dismissal while busy.
  Do not label a deletion request as signing out. On a retryable failure, preserve
  the signed-in account and confirmation, announce a safe error, and offer Retry
  or Cancel. Cancel only dismisses the local confirmation, not an accepted server
  request. On acceptance, preserve the existing receipt and pending-deletion gate;
  on authoritative session rejection, preserve the existing sign-in-to-check recovery.
  The progress/error uses a polite accessibility live region. No changes to server
  deletion, local food data, or Drive data. *(test: confirmation, busy guards,
  retry, cancel and mutual exclusion with sign-out)*
- GA-L3 An operator reviews pending requests, deletes the Ahaarly account and
  its server-stored profile and session data, and sends a confirmation to the
  verified account email. The request records when review and deletion happened.
  A cancelled request is removed. A pending request is retained until reviewed or cancelled.
  After deletion, retain only the reference, request/review/deletion dates and SHA-256
  Google subject hash for 90 days (GA-L7); purge expired records daily and on sign-in.
  Automated review and deletion can follow later. Deleting an account also removes its
  ID from any pending catalog drafts (SC-10) and deletes its Play Integrity records
  ([42](42-play-integrity.md) PI-25) and its Play Billing account reference; its purchase
  records are kept without the account link ([43](43-play-billing.md) BL-52, BL-53).
- GA-L4 **Web deletion page (PL-Q4).** `https://ahaarly.com/delete-account`
  lets someone request deletion without the app, for Play's data deletion URL. The page
  uses the site's design and explains what is deleted (the Ahaarly account, its
  server-stored profile, and sessions) and what is not (data on the phone, backups in
  the user's Drive, which they can delete there, and product data already shared to the
  catalog, which carries no account ID once reviewed, SC-10). It offers **Sign in with
  Google** (Google Identity Services with the same Web Client ID as GA-01), then
  **Request deletion** with a confirmation step. *(test)*
- GA-L4a **The page names the account (2027-01-02).** Before sign-in the Google button is the
  plain **Sign in with Google**, never Google's version with one account's name and email,
  because a person with two accounts could take it for the account to be deleted. After
  sign-in, "Signed in as" with the email from Google's token stands above **Request
  deletion**; signing in again with another account replaces it, and **Cancel** removes it.
  The email is read on the page for display only; the server still verifies the token
  (GA-L5). If it can't be read, the line is "Google account verified." Terms impact: none
  (no new data is collected or sent). *(test)*
- GA-L5 The page sends the Google ID token once to
  `POST /api/v1/account/deletion-request`, which verifies it exactly as GA-01 and creates
  no session or cookie. A known account gets the same pending request, suspension and
  session revocation as GA-L2, and the page shows the reference. A retry for an open
  request shows the existing reference. A Google account with no Ahaarly account gets
  "There is no Ahaarly account for this Google account" and nothing is created. The
  endpoint is rate-limited per IP (`429`) and never logs tokens or bodies. The site's
  privacy page and the in-app privacy page link to this page. *(test)*

### Signing in after a deletion request

- GA-L6 **Pending request.** Signing in, in the app or on the web page, while a request is
  pending returns `403` with reason `deletion_pending` and the reference. The app shows
  **Your account deletion is under review** with the reference and the date requested,
  and offers **Cancel request** and **Sign out**. **Cancel request** asks for
  confirmation, withdraws the request, lifts the suspension, and signs in as usual.
  Nothing has been deleted yet, so the account returns unchanged. *(test)*
- GA-L7 **Deleted account.** When GA-L3 deletes an account, the server keeps a deletion
  record: the request reference, the dates, and a SHA-256 hash of the Google `sub`, and
  nothing else. The record expires after 90 days. If the same Google account signs in
  while the record exists, the server does not create an account straight away: it
  returns `409` with reason `account_deleted` and the deletion date. The app shows **We
  no longer have an Ahaarly account for you**: the account was deleted on that date, at
  the user's request, and any data on this phone or in their Drive is still theirs.
  It offers **Start a new account** and **Sign out**. **Start a new account** repeats the
  sign-in with `startNew: true`, which creates a fresh account (`isNewUser: true`,
  empty profile) and removes the deletion record. After the record expires, the same
  sign-in simply creates a new account, as for anyone. *(test)*
- GA-L7a **Terms acceptance evidence is kept for three years after deletion (GA-Q3), Draft
  2026-12-13, not built.** When GA-L3 deletes an account, its `terms_acceptances` rows
  (GA-05d) are not deleted with it. In the same transaction the server copies, for each
  row, only `TermsVersion` and `AcceptedAt` into `identity.terms_acceptance_evidence`,
  together with the deletion request reference and the SHA-256 hash of the Google `sub`
  (as in GA-L7), and deletes the original rows. No email, name, app version or platform
  is kept. Evidence rows expire three years after the deletion date (the Limitation Act
  period for contract claims) and are purged daily; they are append-only until then,
  never shown in the app or `/admin` lists, and read only to answer a legal notice or
  dispute (TM-03a). This is separate from the 90-day deletion record: **Start a new
  account** removes that record but not the evidence, and a new account's acceptances
  start fresh. Terms impact: the Privacy Policy says that, after deletion, the Terms
  version and acceptance time are kept for three years as evidence of the agreement,
  then deleted; it ships with GA-05d. *(test: deletion leaves only version, time,
  reference and `sub` hash in evidence; rows older than three years after deletion are
  purged)*
- GA-L8 **Local data after a new account.** GA-08 binds this installation's local data to
  an Ahaarly user ID, which changes when an account is deleted and created again. So the
  app also stores a SHA-256 hash of the claiming Google `sub` with that binding. When a
  new Ahaarly account signs in with the same Google `sub` hash (after GA-L7), the app
  asks whether to keep this phone's data with the new account, then rebinds it. A
  different Google account is still refused, as GA-08 says. *(test)*

## Learning privacy and access (planned)

RSI-02, RSI-07..10, RSI-13 ([spec 33](33-ai-continuous-improvement.md)): no Google/account identifiers in shared learning, cross-account memory or new user-linked learning tables. Existing report/account deletion duties apply to user-linked material. Worker has least-privilege service identity; approval uses authenticated operator allowlist and audit, never user sessions/credentials.

RSI-18/23..25 ([spec 33](33-ai-continuous-improvement.md)): guarded decisions cannot cross account/turn boundaries. Shared memory experiments contain only synthetic/verified non-personal material, use isolated service credentials, and must validate deletion/invalidation of derived indexes. No personal memory externalization or new consent scope.

## Button microinteraction integration (planned)

LK-26..28 and WS-10: sign-in/waitlist/account-deletion submission gives truthful pending/terminal status and a visible safe reason for an unavailable action. Preserve accessible existing confirmation, authorization and identity checks; no hold/slide-only action, no invented success or disclosure of privileged eligibility details.

GA-L6/LK-24/26/27 recovery slice: account-gate operations distinguish verification, reconnection, waitlist checking and leaving, explain disabled actions, announce scoped status/errors and reject gate dismissal while busy. Confirmation, verified identity, session and library binding remain authoritative. Preview fixture and unit tests added; CI and device timing/accessibility acceptance pending.

GA-L2/2a / LK-25 preview parity: account deletion request confirmation retains signed-in state on simulated retryable failure and locks submission, sign-out and dismissal during pending work. A synthetic accepted receipt precedes the sign-in gate; subsequent sign-in retains the same pending reference until explicit cancellation is verified. Simulated session rejection goes to sign-in-to-check without asserting acceptance. Local log and Drive data remain unchanged. No real accounts or server calls. CI/browser acceptance pending.

GA-05b..f draft preview prototype: bottom-anchored token-based decorative thali artwork, reduced-motion still frame, single Google action, synthetic agreement after selection with unchecked checkbox, retry, preserved tick, simulated credential refresh, version comparison and gated decline. Existing current design remains available. Other account state fixtures (waitlist, deleted, rebind, pending deletion, update) use the same draft frame. Version dates are examples only; no production identity/API/schema/Terms publication changes or actual consent. Browser/device acceptance pending; requirements remain Draft.

2026-12-14 GA-05c artwork motion approved by operator: animate the existing canonical sign-in illustration only; no second design. Preview implements staggered steam and bowl drift with a subtle halo. Authentication, consent and other GA-05b/d/f changes are not approved by this visual decision. Native ordinary sign-in now uses the matching Compose Canvas loop and bottom action block, preserving the existing native consent notice and account handlers. Recovery/update/waitlist layouts remain unchanged. Browser/Android CI and physical-device acceptance remain pending.

GA-L2a / LK-21 account deletion focus slice: Android stages keyboard focus on Cancel when available and restores the initiating Settings action on cancellation or cancellation after a failed request. The canonical preview mirrors safe entry, retry recovery and opener restoration; acknowledged success still leaves the signed-in Settings surface. Regression coverage added; CI and physical-device/TalkBack acceptance pending. No change to server authorization, deletion scope, or account-state semantics.

GA-06 / LK-21 sign-out focus slice: the sign-out confirmation (originally in Settings; relocated by PR-21) stages keyboard focus on Cancel and restores the originating account action on cancellation or Back; confirmed sign-out retains the existing authentication and local-data contract. The canonical browser preview mirrors safe entry, cancellation and Escape. Android and browser regression checks added; CI and physical-device/TalkBack acceptance pending. No account or backend behavior changes.

GA-06 / GA-L2a / LK-24–26 account feedback regression slice: the synthetic browser interaction timing harness adds nine expected samples (deletion normal, slow, offline and explicit-failure retry, rejected session, and local sign-out online/offline), increasing the expected total to 50. It measures actual click-to-scoped visible pending feedback or completed local sign-out screen against 400 ms, checks blocked duplicate/dismissal, unchanged synthetic data, explicit retry and acknowledged reference versus rejected-session recovery. Slow deletion fixture uses the existing 2 s slow-response convention; no production delay or auth/backend changes. Native component/state regressions extend pending Back, failed retry and cancellation checks. CI measurements and physical-device/real-account acceptance remain pending; no live deletion requested.

GA-L2/L2a / RSI-05 / LK-24 uncertain deletion submission recovery: persist a local-only boolean before the explicit POST; a failed checkpoint blocks dispatch. A valid acknowledged receipt still opens the existing pending-deletion gate. Known pre-dispatch failures and endpoint rate-limit/update rejections retain the ordinary retry path; lost/malformed responses, cancellation, unexpected server/session errors and ambiguous checkpoint cleanup require verified Google sign-in without cancellation or new-account intent, not another deletion POST. Authentication cleanup preserves the marker and all local logs, profile, BYOK and Drive data; startup refuses the cached session while marked, and only the existing verified sign-in/library guard or known rejection clears the marker. The marker is not a receipt or proof of deletion, is not exported or uploaded, and a subsequent sign-in can recover the authoritative reference or ordinary access. Preview synthetic lost-response/offline scenarios and native HTTP, marker persistence and state tests added. No server authorization, endpoint, mutation, or live account changes. CI and physical-device acceptance pending.

## First-run setup (superseded 2026-12-18)

GA-12, GA-12a and GA-12b are replaced by [39 Onboarding](39-onboarding.md): a six-step
setup (Terms, Welcome, Permissions, Backup, Credits, Done) with a visible stepper, run once
per install and kept in local storage only (ON-01). Permission rules are ON-06 and ON-11;
the Play-policy wording rule of GA-12a is ON-06.

## Sign-in nonce and token age (built after the fact, 2026-12-17)

- GA-N1 `POST /api/v1/auth/nonce` returns a single-use random nonce. Android and the
  `/delete-account` page request one before asking Google for an ID token and pass it as
  the token's `nonce` claim. The server consumes the nonce when it verifies the token; a
  second use, an unknown nonce or an expired one gets `401 invalid_google_token`. A nonce
  lives 15 minutes, so a person can read the deletion confirmation before signing in. The
  in-memory store holds at most 10,000 live nonces and then drops the one that expires
  first. The endpoint sits behind the public-auth rate limit and stores no personal data.
  *(test)*
- GA-N2 A token without a `nonce` claim is still accepted, so builds before the nonce
  (v0.18.2 and older) keep signing in (RL-24). The nonce binding protects only clients
  that send one.
- GA-N3 The server rejects an ID token whose `iat` is more than 10 minutes old. A client
  that holds a token longer must ask Google again.
- GA-N4 In Production the Google certificate URL (`GoogleAuth:CertsUrl`) must be HTTPS;
  the API refuses to verify sign-ins otherwise. Plain HTTP to a loopback address or the
  `provider` test host is allowed only outside Production. The container smoke test
  (`backend/tests/smoke.sh`) therefore runs the API as `Staging` against its local Google
  stub. *(test: the release and CI smoke runs)*
- Terms impact: none. No new data is collected or retained.
