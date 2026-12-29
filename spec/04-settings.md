# 04 Settings

Status: Approved (ST-28 photos on this phone and ST-29 erase data built 2026-12-29, phone check pending; ST-21 preference feedback, LI-14 label insights preference, ST-05b and LK-27 custom glass size reason implemented; CI/device acceptance pending; Terms of Service link implemented, CI/device acceptance and publication pending, PL-28) ST-25a: Sign out relocation implemented in Android and preview; ST-13 shared fade implemented, CI/device acceptance pending.

## Hosted AI replaces the API key (spec 24, Approved 2026-12-16; phase 1 not deployed, HA-15 summary page partial)

When spec 24 phase 1 ships, **AI setup becomes Credits** (HA-70) and these change:

The HA-15 implementation adds an authenticated, read-only Credits summary page alongside
the existing AI setup. The HA-41/HA-70a/b voucher UI, authenticated client and Terms
consent gate are also implemented in the repository. Neither credits route is deployed;
hosted Claude requests and replacing the API-key flow remain unimplemented, so this is not
the phase 1 release behavior. Terms and Privacy Policy have been updated for HA-82/HA-83.

The voucher subpage keeps the entered code
only in memory, displays the same generic invalid-code result for every unusable voucher,
and shows a success receipt before refreshing the balance and lots. When HA-15 says the
current Terms version is not accepted, the subpage requires an unchecked consent checkbox
and a current Terms link before enabling Redeem. Consent is sent with the redemption and
is confirmed only when the server confirms the transaction. A Terms-version conflict
retains the code but clears consent and requires review again. See [spec 24](24-hosted-ai-credits.md#app-phase-1).
Repository implementation is not deployed or live-accepted.

- ST-01..ST-05b, ST-05a, ST-07 and ST-22's key states are removed: there is no key field,
  Test key, Replace or Remove key, and no Models API refresh (HA-01, HA-03).
- ST-11: the Settings row is **Credits**, opening the HA-70 page (balance, lots with
  expiry, today's use, approximate cost per action, Redeem voucher, Usage, and Buy
  credits in the `play` build from phase 2).
- ST-16: the one-time first-run screen keeps the estimates-not-advice line and explains
  that AI uses credits; it offers Redeem voucher, Buy credits (`play`, phase 2) and Skip
  for now. Get a key goes.
- ST-17 and ST-19: "without a key" means "without usable credits" (HA-07, HA-41); the
  sheet reads "Not enough credits" with Redeem voucher and (Play) Buy credits, and staged
  drafts and photos still wait (DC-17).
- ST-18: the cost note shows approximate credits per action from the server (HA-24).
- ST-06 stays: there is no model or effort choice anywhere.

Terms: changes as described in 24 HA-82.

## M2 acceptance checks

- Open Settings and select **AI setup**. Save a key, restart the app, and verify that
  AI setup shows only its last four characters.
  **Test key** still works after restart. Remove the key and verify it is cleared after
  restarting again (ST-01 to ST-05).
- Test with a valid key, a rejected key, and while offline. Verify the model count covers
  all pages and that failures show the safe messages in ST-04. Check that the key is absent
  from the app's logs and verify the Android backup exclusions (ST-03, ST-04, ST-06).
- Save a key and verify AI setup shows no model or effort controls, and that a meal photo
  and a typed drink are answered by different models in Settings > Usage (ST-06, MR-03).
- Verify About shows the update status and offers the manual check and automatic-check
  switch described in [spec 12](12-site-and-updates.md#in-app-update-check) (UP-01, UP-03,
  UP-07).
- Open **Health Connect** from Settings. Check nutrition permissions, Dashboard reads, drink
  sync, and Claude access on that page. Change a permission, return from Android, and check
  the updated state. Verify that Usage and Privacy Policy open directly from Settings.
- Sign in as a new account with no key. Check that **Set up AI** shows once, that **Get a
  key** opens the browser, and that **Skip for now** lands in chat. Without a key, add a
  food by hand, log it, scan a catalog barcode, and check the dashboard; then attach a
  photo and check that the key sheet opens and the draft is kept (ST-16..ST-19).
- On gesture navigation, swipe inward and release from the left edge in Settings, AI setup,
  and Health Connect. Check that the previous page returns with the shared fade (NB-01, no slide),
  and a cancelled swipe restores the current page. Check that the header Back button
  still returns to the same destination.

## Navigation

- ST-11 The Settings landing page has an **AI setup** row. API key controls appear on that
  destination. Photo retention stays in Settings.
- ST-12 Settings opens from the gear icon in the Profile header (NV-06). It is not in the
  chat header or the History sheet. About me moved to the Profile page (PR-08).
- ST-13 System back from Settings, AI setup, or Health Connect follows the horizontal gesture.
  *(Revised 2026-12-17 by NB-01: the page no longer slides; the shared fade runs for the arrow and
  the gesture alike.)* The previous page returns with that fade. Releasing a
  completed gesture returns to that page. Cancelling it restores the current page.
  The header Back button also returns to the previous page.
- ST-14 Settings opens a dedicated **Health Connect** page for nutrition permissions, Dashboard
  reads, drink sync, and Claude access. Show the current permission and switch states and
  let users reconnect a paused Dashboard source on that page. Keep Usage and Privacy Policy
  directly accessible from Settings.

## Hosted AI and credits

The Android key-entry, test, replacement and removal flows below (ST-01..ST-05a and
ST-07) are retired by [24 HA-01](24-hosted-ai-credits.md#phases). The app uses the
session-authenticated hosted proxy; current credit, voucher and error behavior is specified
in [24 HA-70..HA-73](24-hosted-ai-credits.md#app-phase-1).

- ST-16 Replaced 2026-12-18 by [39 Onboarding](39-onboarding.md). The estimates-not-medical-advice
  line moves to the Welcome step (ON-05) and credits are introduced at the Credits step
  (ON-08). The separate one-time hosted-AI intro screen no longer exists. No Anthropic
  account or key is required.
- ST-17 Without usable credits, everything that does not call Claude works: the food log,
  My Foods
  (adding and editing by hand, barcode lookup and catalog hits, SC-04), logging a saved
  food or a catalog product through the portion sheet, the dashboard, drinks with a stated
  volume, Health Connect sync, backup, and Settings. Chat reads simple entries with
  fixed rules ([14 Logging without AI](14-chat-interaction.md#logging-without-ai), QE-01..
  QE-07) and replies with examples when it cannot. Claude-dependent actions require
  credits. On insufficient credits, staged photos and drafts stay in place and the user
  can redeem a voucher before retrying (HA-71).
- ST-18 Credit estimates are returned by the hosted credits summary under HA-24; do not
  ship Anthropic dollar estimates in the app.
- ST-19 The Credits page replaces AI setup in Settings. Users who skip the introduction
  can still view credits and redeem a voucher from Settings (HA-70).

## Meal planning

- MP-42 *(Superseded 2026-12-18.)* Settings has no **Meal plan suggestion** switch and no Meal planning section, since nothing in the chat suggests planning any more (MP-70, spec 25). The stored value stays only for backup compatibility.

## Model and effort

- ST-06 There is no model or effort choice in the app. Ahaarly picks the model and effort
  for each request itself ([06 Claude](06-claude.md#model-routing), MR-01 to MR-08).
  *(Replaces the chat model, summary model, and effort
  settings: ST-06 to ST-09 before 2026-12-08.)*
- ST-07 Models are pinned by the app and allowlisted by the active server rate card
  (24 HA-03..HA-04); there is no Models API refresh.

## Photos

- ST-10 **Keep photos** uses the shared form dropdown (PR-10). The choices are 7 days,
  30 days (default), 90 days, and Keep forever (DC-14). Selecting a value saves it immediately.
- ST-20 **Glass size** for quick entries (QE-01): 200, 250 (default) or 300 mL, or a custom
  value within DH-10's limits. Moved on 2026-12-17: it is edited in Profile > Daily targets and
  saved with Save changes (PR-17); Settings no longer has a Glass size section. The values,
  limits and the Save reason below are unchanged.
  LK-27 slice: in the custom dialog, Save stays off with "Enter a glass size greater than 0
  and at most 100,000 mL." under the field, read as Save's state, from the same check that
  enables it. A comma decimal is accepted as in the other amount fields. The browser preview now includes the same control and validation as a fixture.

- ST-28 **Photos on this phone** (approved 2026-12-25, built 2026-12-29). Under **Keep photos** (ST-10), one
  row shows what chat photos take, "120 photos, 48 MB", worked out when Settings opens. It opens
  a sheet with **Delete photos older than 7 days** and **Delete all photos** (danger). Each asks
  once with the number of photos and "can't be undone", then behaves as DC-18 for each photo.
  The profile photo and a draft's staged photos are not counted or deleted. *(test: count and
  size; each choice; messages and entries unchanged)*

- ST-25 **Settings order and Legal at the bottom** (approved 2026-12-17). The landing page
  reads top to bottom: **Connections** (Credits, Health
  Connect, Backup, Usage), the preference groups (**Photos**, **Meal planning**, **Packaged
  foods**, **Data sharing**), **About**, then **Legal** (Privacy Policy, Terms of Service)
  directly above **Account management** (Request account deletion). The group that held the
  catalog-sharing and diagnostics switches was called Privacy; it is renamed **Data sharing**
  so it is not confused with the Privacy Policy link. Nothing else about the switches
  changes. *(test: preview Settings lists Legal immediately before Account management and has no
  Glass size or Privacy section)*
- ST-25a **No account block in Settings; Sign out lives in Profile** (approved 2026-12-17).
  Settings no longer shows the avatar, name, email or Sign out, because the Profile tab already
  shows name and email (PR-11) and the block repeated them. Settings starts at **Connections**
  (ST-25) and keeps **Request account deletion** under Account management. **Sign out** is at
  the bottom of the Profile overview (PR-21). *(tests: preview and app Settings have no identity
  row and no Sign out; account deletion is still reachable)* Terms impact: none. *(2026-12-25: **Sign out on all phones**
  (GA-13) is an account action for a lost phone and does sit in Account management; the plain
  **Sign out** stays in Profile only.)*

## Reminders

- ST-26 **Water reminders live in Profile, not Settings** (approved 2026-12-20; built in the preview and Android on 2026-12-20, phone check pending).
  The switch, window and interval are in **Profile > Daily targets** after Glass size
  (PR-17, [17](17-dashboard-and-hydration.md) DH-28..DH-33). Settings gets no Reminders group
  and its landing order (ST-25) is unchanged. *(test: Settings has no Reminders section)*

## Recent apps

- ST-27 **Hide app preview in recent apps (2026-12-20, SEC-03).** Settings has a
  **Hide app preview in recent apps** switch, **On** by default, as one row in the **Data sharing**
  group (ST-25), not a new group. On, the app calls
  `setRecentsScreenshotEnabled(false)` so the recents thumbnail is blank; it does not block
  screenshots or screen recording (no `FLAG_SECURE`). Off restores the thumbnail. It applies
  at once and is a device preference included in the settings backup (spec 09). *(test: the
  preference is read at activity start; default On)*

## Other settings screens

- ST-15 Settings includes a **Diagnostics and usage** switch (default **On**,
  [spec 21](21-observability.md)) with a short summary explaining that anonymous usage
  counts and crash diagnostics are sent to Ahaarly. Turning it off immediately stops
  collection, deletes queued telemetry on the device, and resets the anonymous install ID
  (`OB-05`).
- ST-21 **Reliable preference persistence (LK-19).** On the Settings landing page,
  retention, packaged-food saving, meal suggestions, catalog sharing and
  diagnostics use the persisted value as the source of truth. Show per-setting saving
  feedback immediately and disable conflicting preference changes until the write and
  required cleanup finish. On failure announce a safe inline error and offer retry of
  the selected value. Never optimistically display an
  uncommitted switch value. Distinguish a failed write from a successful opt-out whose
  cleanup still needs retry; keep the latter switch off and block re-enabling that
  preference until cleanup finishes. Catalog opt-out waits for WorkManager cancellation
  and pending receipt transitions. Diagnostics enablement begins only after persistence;
  a failed write reconciles runtime collection to the persisted preference, failing closed
  if it cannot be read. Existing privacy semantics and data ownership are unchanged.
  *(test: busy guard, per-setting failure, retry, cleanup guard and success)*

Settings links to Backup (spec 09), Usage (spec 10), Health Connect (spec 03), Privacy
Policy, and Terms of Service (PL-Q5). About shows the version and links to the source code and licence.

## Account management

- GA-L1: keep Request account deletion at the bottom, after About, in a separate Account management card with a short explanation and danger-coloured action. Keep confirmation and backend behavior unchanged.

- ST-29 **Erase data on this phone** (approved 2026-12-25, built 2026-12-29). For a phone that is being
  sold, shared or handed back. Until now the only way was Android's "Clear storage", which the
  app never mentioned. Account management, top to bottom: **Sign out on all phones** (GA-13),
  **Erase data on this phone**, **Request account deletion** (GA-L1).
  - It opens a page, not a dialog. The page says what goes, with counts ("214 foods, 63 drinks, 48
    chats, 31 saved foods, 120 photos, your profile and settings"), and what stays: "Your
    Ahaarly account and credits, records in Health Connect, and backups in Google Drive."
  - Above the action it shows the last backup (BK-14) with **Back up now**, or **Export a file**
    when Drive is off, and, when it applies, "3 entries are not in Health Connect and will be
    lost."
  - **Erase data** (danger) is on only after the box "I understand this can't be undone" is
    ticked, and off with its reason while a reply, save, backup or purchase is running.
  - It stops reminders and background work, signs this phone out, disconnects Drive without
    deleting backups, and removes the database, settings, photos, drafts, queued diagnostics,
    install ID and keys. Android's own "clear storage" does the removing, so nothing the app
    keeps can be missed; it also ends the app, and the page says so: "This phone is signed out and
    Ahaarly closes. Open it again to start as new." The app then opens as a new install: sign-in,
    then setup (ON-01). Offline, the sign-out and the Drive disconnect are skipped and the erase
    goes on (**Default**: 8 seconds each at most). If it is interrupted, or Android refuses, it
    finishes at the next start before anything is shown.
  - A different Google account may then use the phone (GA-08). The "sign in with the original
    account" message gains the line "To use another account, sign in with the original one and
    erase this phone's data in Settings."
  *(test: nothing of the old library is left in app storage; Drive files, Health Connect records
  and the account are untouched; an interruption part-way finishes; each blocked state)*
  Terms impact: none; section 11 already leaves local copies and backups to the user, and the
  privacy page may name it as a choice at TM-05. Architecture impact (ARCH-01): none.

## Interaction polish integration (planned)

LK-20..25 (spec 30): immediate truthful preference feedback, stable controls and preserved input on error, reachable labelled rows, progressive disclosure of advanced settings, and staged confirmations for account deletion and other destructive operations. Keep safety/privacy/help choices discoverable, preserve existing ST-21 and GA-L1 rules, and respect reduced motion.

Button microinteractions (LK-26..28/31): prefer native switch motion; show persisted value and scoped pending/error with ST-21 opt-out cleanup exception, reason and recovery for unavailable controls. No optimistic privacy consent, custom bounce or gesture-only confirmation. Account deletion/key removal retain existing deliberate confirmation requirements.

ST-05b / LK-25 preview parity: simulated removal locks the confirmation during work, preserves the saved-key indicator on pre-deletion failure, and exposes a persistent cleanup retry after partial success even if the confirmation is dismissed. Replacement input is retained until successful removal; a new key save supersedes cleanup feedback. No actual key, encrypted storage or provider cache is accessed. Regression tests added; CI/browser acceptance pending.

ST-20/21 preview parity: retained values for photo retention and glass size, scoped pending/failure/retry, custom validation, quick drink default and validated backup preferences. PK-19 packaged-food save preference controls the initial portion-sheet choice; explicit user selection still overrides it. No real settings writes outside browser fixture data. CI/browser acceptance pending.

## ST-22..24 — Settings subpage hierarchy (Approved 2026-12-14)
- ST-22 AI setup: first-use form keeps optional AI, direct Anthropic billing, nutrition estimate and no-AI logging disclosures and get-key link. Configured state uses a single filled status surface with masked key suffix, Test connection as the primary action, and an accessible overflow for Replace key and Remove key. Saved is not tested; retain actual pending/success/failure and cleanup states. Keep existing input, validation, confirmation, cache refresh and model selection behavior. Display text/photo model names from configured routing, not new fixed model assumptions.
- ST-23 Legal: use compact secondary header, readable constrained-width document content and clear topic headings. Keep full policy access and account deletion discoverable. Terms opens the official complete document; show an effective date only if present in the authoritative content. Never shorten or change required consent/legal disclosures or change Terms acceptance rules as a visual change.
- ST-24 Shared Settings subpages follow LK-49: status first, primary action second, advanced actions in accessible menus, purpose-based sections, 16dp gutters, 24dp group separation, 12dp field spacing, plain glyphs, no unnecessary resting borders. Preserve focus, 48dp targets, validation, permission and destructive confirmations. Preview must exercise the same visible interactions; native-only features remain explicit fixtures. Initial implementation committed in preview and Android; regression and physical-device acceptance tracked separately. Legal Terms still opens the authoritative browser document on Android; the preview links to it from a reading dialog. No new legal text or effective date inferred.

ST-05b / LK-21 key-removal focus slice: the saved-key options, unreadable-key removal and persistent model-cleanup retry retain a shared modal focus owner. Cancel is the safe keyboard entry and regains focus after failure. Before deletion, cancellation returns to the original control; after partial deletion it returns to the surviving cleanup action, and after confirmed cleanup to key setup. Android and canonical browser regression coverage added; CI and physical-device/TalkBack acceptance pending. No key persistence, provider, consent or model-cache semantics changed.
