# 04 Settings

Status: Approved (ST-21 preference feedback, LI-14 label insights preference, ST-05b and LK-27 custom glass size reason implemented; CI/device acceptance pending; Terms of Service link implemented, CI/device acceptance and publication pending, PL-28)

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
  and Health Connect. Check that the page slides left at full size, the previous page is revealed,
  and a cancelled swipe restores the current page. Check that the header Back button
  still returns to the same destination.

## Navigation

- ST-11 The Settings landing page has an **AI setup** row. API key controls appear on that
  destination. Photo retention stays in Settings.
- ST-12 Settings opens from the gear in the chat menu's footer (PR-04), not from the chat
  header. About me moved to the Profile page (PR-08).
- ST-13 System back from Settings, AI setup, or Health Connect follows the horizontal gesture. The
  current page slides left at full size to reveal the previous page. Releasing a
  completed gesture returns to that page. Cancelling it restores the current page.
  The header Back button also returns to the previous page.
- ST-14 Settings opens a dedicated **Health Connect** page for nutrition permissions, Dashboard
  reads, drink sync, and Claude access. Show the current permission and switch states and
  let users reconnect a paused Dashboard source on that page. Keep Usage and Privacy Policy
  directly accessible from Settings.

## API key

- ST-01 I paste the key into a password field. The field never shows the saved key again;
  it shows "Key saved (ends in ...xxxx)" using the last 4 characters only.
- ST-02 The key is encrypted with Tink AEAD (AES-256-GCM). The Tink keyset is wrapped by a
  master key in the Android Keystore. The ciphertext lives in a DataStore file in app-private
  storage. *(Replaces EncryptedSharedPreferences, which is deprecated.)*
- ST-03 The key is never logged, never put in crash reports, never written to backups, never
  shown in the usage log, never placed in a URL, and excluded from Android Auto Backup
  (`android:allowBackup="false"`, plus data extraction rules excluding everything).
- ST-04 "Test key" calls the Models API. Success shows the model count; failure shows the
  API's error type (401 "Key rejected", network error "No connection"), never the key.
- ST-05 "Remove key" deletes the ciphertext after I confirm in a dialog.
- ST-05b **Reliable key removal feedback (LK-19).** Keep the confirmation open and
  show "Removing…" immediately while deletion is running. Prevent repeated confirmation
  and dismissal while busy. If encrypted storage deletion fails, retain the existing key
  display and any replacement input, show a safe error inside the dialog, and offer Retry
  or Cancel. If the key is deleted but model-cache clearing fails, show that the key is
  already removed and offer retry of the idempotent removal/cleanup; do not claim the key
  is still saved. Cancel after partial success leaves a visible cleanup retry action;
  starting a new key save supersedes the old removal feedback. Close the dialog and clear
  replacement input only when both operations succeed. Announce progress and error text
  through a polite accessibility live region. Never expose the key or exception details.
  *(test: duplicate/dismiss guards, failure before and after key deletion, retry and success)*
- ST-05a With no key saved, AI setup shows the password field and a full-width **Save key**
  primary action. With a key saved, it shows a key card instead: "Key saved", "Ends in
  ...xxxx", and the latest test result. **Test key** is a text-labeled action. A pencil
  and a trash icon sit together at the trailing edge of the card header, with 48dp
  targets, tooltips, and accessible labels **Replace key** and **Remove key**. The
  trash icon uses `danger` and opens the removal confirmation (ST-05). The password
  field appears only after **Replace key**, with **Save key** and **Cancel**.

## First run without a key (PL-Q2)

Most new users have no Anthropic API key. The app explains how to get one and stays useful
without it; only the features that call Claude ask for a key.

- ST-16 After the first sign-in (GA-05), a one-time **Set up AI** screen says that
  Ahaarly's nutrition figures are estimates, not medical advice (PL-Q5), and explains in
  plain words that Ahaarly uses the user's own Anthropic API key, that Anthropic bills the user
  directly, and what a typical day of logging costs (ST-18). It offers **Get a key**
  (opens the Anthropic Console's API keys page in the browser; check the current URL when
  building), a key field with **Save key** (as ST-01..ST-05a), and **Skip for now**. Seen
  once per account, recorded in `seenNotices` (GA-02). Existing accounts without the
  notice see it once after upgrading, even if they already have a key. The notice
  is persisted locally per account before syncing, so offline Skip is not repeated.
  A staged send resumes only from the explicit Set up AI action after a verified
  key save; backing out or a failed key check never sends it. *(test)*
- ST-17 Without a key, everything that does not call Claude works: the food log, My Foods
  (adding and editing by hand, barcode lookup and catalog hits, SC-04), logging a saved
  food or a catalog product through the portion sheet, the dashboard, drinks with a stated
  volume, Health Connect sync, backup, and Settings. Chat reads simple entries with
  fixed rules ([14 Logging without AI](14-chat-interaction.md#logging-without-ai), QE-01..
  QE-07) and replies with examples when it cannot. Anything else that needs Claude
  (a meal photo, a label the rules cannot read (LR-09), web search) opens a short sheet
  instead: "Add your
  API key to log with AI", with **Set up AI** and **Not now**. Staged photos and drafts
  stay in place (DC-17) and send once a key is saved. *(test)*
- ST-18 The cost note shows a range per typical day of logging and per photo, taken from
  measured usage (OB-L2, the usage log in spec 10), shipped with the app and refreshed with
  each release. It is labelled as an estimate and never written from memory. Until
  measured figures exist, the note says that cost depends on use and links to the
  Anthropic pricing page. Shares its price table with Usage (UL-06, UL-08).
- ST-19 The empty-chat prompt to set up AI (the existing `ConversationPrompt`) stays for
  users who skipped ST-16. AI setup and the Settings row show "Not set up" until a key is
  saved.

## Meal planning

- MP-42 Settings includes **Meal plan suggestion**, on by default. Turning it off hides the contextual planning shortcut in today's chat + menu only; existing plans and manual planning remain available. The toggle is included in backups (spec 25).

## Model and effort

- ST-06 There is no model or effort choice in the app. Ahaarly picks the model and effort
  for each request itself ([06 Claude](06-claude.md#model-routing), MR-01 to MR-08). AI
  setup holds only the API key. *(Replaces the chat model, summary model, and effort
  settings: ST-06 to ST-09 before 2026-12-08.)*
- ST-07 Saving or testing a key also refreshes the cached model list that routing uses
  (MR-02). A failed refresh keeps the key and the previous list, and AI setup shows the
  error with **Test key** to retry.

## Photos

- ST-10 **Keep photos** uses the shared form dropdown (PR-10). The choices are 7 days,
  30 days (default), 90 days, and Keep forever (DC-14). Selecting a value saves it immediately.
- ST-20 **Glass size** for quick entries (QE-01): 200, 250 (default) or 300 mL, or a custom
  value within DH-10's limits.
  LK-27 slice: in the custom dialog, Save stays off with "Enter a glass size greater than 0
  and at most 100,000 mL." under the field, read as Save's state, from the same check that
  enables it. A comma decimal is accepted as in the other amount fields. The browser preview now includes the same control and validation as a fixture.

## Other settings screens

- ST-15 Settings includes a **Diagnostics and usage** switch (default **On**,
  [spec 21](21-observability.md)) with a short summary explaining that anonymous usage
  counts and crash diagnostics are sent to Ahaarly. Turning it off immediately stops
  collection, deletes queued telemetry on the device, and resets the anonymous install ID
  (`OB-05`).
- ST-21 **Reliable preference persistence (LK-19).** On the Settings landing page,
  retention, glass size, packaged-food saving, meal suggestions, catalog sharing and
  diagnostics use the persisted value as the source of truth. Show per-setting saving
  feedback immediately and disable conflicting preference changes until the write and
  required cleanup finish. On failure announce a safe inline error and offer retry of
  the selected value (including a custom glass size). Never optimistically display an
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
