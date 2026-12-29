# 09 Backup

Status: Approved (BK-29 spreadsheet export built 2026-12-29, phone check pending; BK-30 export before restore built 2026-12-26 in the app and preview, phone check pending; BK-16a and BK-05a implemented; BK-05a/LK-27 reviewed restore blocker feedback implemented; CI/device/browser acceptance pending)

- BK-01 Export writes one JSON file through the system "create document" picker (no storage
  permission). Default name `ahaarly-backup-2026-12-06.json`.
- BK-02 Format *(test: round trip)*:

```json
{
  "format": "ahaarly-backup",
  "version": 3,
  "exported_at": "2026-12-06T13:05:00+05:30",
  "app_version": "0.1.0",
  "food_entries": [],
  "drink_entries": [],
  "conversations": [],
  "messages": [],
  "my_foods": [],
  "chat_actions": [],
  "profile": {"name": "Asha", "about_me": {}},
  "usage_log": [],
  "settings": {"model": "claude-sonnet-5-5", "effort": "medium", "dashboard": {"targets": {}, "bottleMl": 500}, "waterReminder": {"on": true, "start": "08:00", "end": "22:00", "intervalHours": 2}},
  "images": {"2026-12-06/abc.jpg": "<base64>", "profile/photo.jpg": "<base64>"}
}
```

- BK-03 Never included: the Anthropic API key, the Ahaarly session token (`SessionStore`),
  any Google token, Health Connect records, the Tink keysets, the anonymous telemetry
  install ID or queued diagnostics (`OB-05`), or device permission and sharing choices.
  The backup retains lookup results already stored in chat history (HX-03).
  *(test)*
- BK-04 Photos still on the device (within retention) are included as base64 under
  `images`. Export streams the JSON to the file so a large backup does not need to fit in
  memory; import reads it the same way.
- BK-08 The backup includes the Profile name, photo, and About me (PR-07). The profile
  photo is stored under `images` as `profile/photo.jpg`. About me includes MP-01..04 structured food preferences and, from spec 41 (CG-21), the calorie goal mode and the optional Weight and Height with their saved dates (a backup without a mode restores as Fixed when it has a calorie target, otherwise Automatic); target history keeps the per-date automatic marker; old backups default them to empty and preserve legacy notes. Version 2 also includes local drink
  entries, target history, and the saved bottle capacity (DH-15). A version 1 backup restores
  without drink entries or a saved bottle, using DH-09 for existing Profile targets.
  Version 3 retains chat edit snapshots and proposal resolutions (SK-54 to SK-58). Older
  apps refuse these backups so they cannot restore an edit as a proposal to add another entry.
- BK-05 Import opens a file through the system picker, validates `format` and `version`,
  shows counts ("212 entries, 48 days, 15 my foods"), and asks to **replace** all local data.
  Stage and validate attachments before confirmation. Replace the Room rows in one
  transaction. Keep the profile and settings restore in that same transaction as a
  pending update, and finish applying it before opening the restored data. If the app
  stops after the transaction, finish applying the update at next startup.
- BK-05a **Restore failure recovery** (approved 2026-12-12; BK-15, DS-17, LK-19).
  Show operation-specific progress immediately for manual export/import and Drive actions.
  Keep the inspected counts, older-point warning and staged attachments during replacement;
  block dismissal, duplicate restores and other backup actions until it finishes. On a
  definitely rolled-back pre-commit failure, remove only newly installed files, keep the
  inspected preview and allow retry or cancel. Recheck the missing logged-entry count in
  the replacement transaction; if it changes, show the revised count and require a new
  confirmation. If staging is lost or the Drive owner changes, invalidate the preview and
  require a new inspection. Once rows have committed (or commit status cannot be established),
  never offer a second destructive restore: finish the durable pending update via startup
  recovery; do not claim success until recovery finishes. Cleanup and optional telemetry /
  Drive scheduling failures cannot misreport a completed restore as failed. Preserve the
  existing Drive history rotation before replacement (a failed pre-commit restore may start
  a fresh backup history; it must not append to the old head after replacement). Device
  acceptance remains required; no change to the DS-24 release guard. *(tests: pre/post-commit
  failures, staging lifetime, retry/reconfirmation, progress, meal-plan actions and settings
  in manual and incremental restore)*

- BK-06 Import does not write to Health Connect. Entries keep their status; because client
  record ids are the entry ids, a later Retry sync cannot duplicate records.
- BK-07 Older backup versions are migrated forward by `BackupMigrations`; a newer version
  than the app knows is refused with a clear message. *(test)*

- BK-20 Restore never refuses a whole backup because a saved food fails today's rules
  (for example a food saved before SK-16 without protein or a packaged brand). Such a food
  restores marked **Needs review**: My Foods lists it with a warning, it is left out of the
  chat's saved-food context and matching until it is fixed in the editor, and nothing else
  in the backup is affected. Malformed data (unreadable JSON, broken references, invalid
  numbers or photos) still refuses the restore as BK-05 and BK-07 say. *(test)*
- BK-21 A tightened rule never deletes or hides local data: when an app update adds a
  required field, existing saved foods that lack it are marked **Needs review** the same way
  on first start. *(test)*
- BK-22 A setting value from a backup that this version does not offer (for example an
  effort level) falls back to its default instead of refusing the restore. The model and
  effort fields of older backups are ignored (ST-06). *(test)*
- BK-23 Before replacing local data from a file or Drive, show how many logged food and
  drink entries on the device are missing from the backup and will be removed locally.
  Compare entry identifiers so an older meal logged after the backup is still counted.
  Count only entries that the backup would remove from the log. Exclude proposals and pending
  deletions. Say that records already in Health Connect stay there. Nutrition records
  that lose their local entry can appear under **In Health Connect only** (HC-19). *(test)*

## Manual backup acceptance

- Open Settings > Backup. Export to a location chosen in the system picker, then
  pick the same file to import. Cancel once and check the local library stays intact.
- Restore a backup with conversations, a food entry, a saved food, usage, an attachment,
  and a profile photo. Check the counts before replacing, then check the restored data
  and that Health Connect is untouched. Try a malformed file and a newer version.

## Google Drive backup

[Spec 32](32-drive-sync.md) phase 1 is built and replaces BK-11, BK-12 and BK-13 with
incremental, continuous sync, and changes BK-15's restore list. Those three stay below for
history; spec 32 governs where they differ.

The device stays the working copy: chat, review, and Health Connect sync read and write
local storage, offline included. Drive holds automatic copies of the backup file so a
reinstall or a new phone loses nothing. Chats, meal logs, and photos are never stored in
PostgreSQL ([spec 19](19-google-auth.md)); Drive holds the user's own backup files.

- BK-09 Drive backup is optional and off until I turn it on in Settings > Backup. Because I
  am already signed in with Google ([spec 19](19-google-auth.md)), **Connect Google Drive**
  uses Google's authorization API (`AuthorizationClient`) for my signed-in Google account
  (or lets me pick the account if needed) to request Drive access. If I decline, nothing
  changes and manual export and import (BK-01, BK-05) still work.
- BK-10 The app requests `https://www.googleapis.com/auth/drive.appdata` and stores
  backups in its hidden `appDataFolder` in my Google account. I manage these backups
  from Settings > Backup and can still use **Export backup** when I want a file.
  If I used Drive backup before this change, I connect Drive again and run **Back up now**
  to make my first backup in the hidden folder. Copies in the old **Ahaarly backups**
  folder stay in My Drive for me to remove there.
- BK-11 A Drive backup is the same file as a manual export (BK-02 to BK-04, BK-08), named
  `ahaarly-backup-<date>-<time>.json`, uploaded with a resumable upload and streamed from
  disk. It never contains the API key, the Tink keyset, or any Google token (BK-03).
  It is not encrypted by the app (PL-Q13): it is private to Ahaarly in the user's own
  `appDataFolder`, and Google encrypts it in transit and at rest. The privacy policy
  (RL-16) and the Data safety form (PL-16) say exactly this. An optional backup
  passphrase may come later if users ask; a lost passphrase would make a backup
  unreadable, which is why it is not the default.
- BK-12 With Drive connected, a WorkManager job backs up once a day when the device has an
  unmetered network and the battery is not low. It skips the upload when nothing has
  changed since the last successful backup. **Back up now** runs it immediately on any
  network.
- BK-13 Drive keeps the newest 5 backups. After a successful upload the app deletes older
  copies from its hidden storage. A failed upload never deletes anything.
- BK-14 Settings > Backup shows the connected account's email, the last successful backup
  time and size, and the last error if the latest attempt failed. A failure from tapping
  **Back up now** stays on screen only until a later backup succeeds, manual or automatic;
  the screen never shows an older failure above a newer success (found on a device
  2026-12-17: an offline manual attempt left "Couldn't back up to Drive." on screen after
  the automatic backup had succeeded, until the app was reopened) *(test)*. Errors include ("No connection", "Drive
  is full", "Access was removed; connect again"). There are no notifications. When Drive
  is connected and no backup has succeeded for 3 days, without any error (for example the
  daily job was held back by the system, R-04), the section shows "No backup since <date>"
  with **Back up now**. Measure 72 hours from the last successful upload or check that
  verified an unchanged backup is current, or from connection if neither has succeeded.
  After an intentional deletion of all backups, start that interval again. Existing
  connections with no recorded dates start it when next seen on the Backup screen.
  An explicit backup error takes precedence over the overdue warning. *(test)*
- BK-15 **Restore from Drive** lists the backups in the hidden folder (date, size) and, after I
  pick one, shows the counts and asks to replace local data, exactly as BK-05 to BK-07.
  On a fresh install with no local data, the empty chat offers **Restore from Google
  Drive** once, beside the API key shortcut.
- BK-24 Settings > Backup layout, Google Drive first since it is the everyday path:
  - **Google Drive**: when connected, an account row with a check icon, the account email
    and "Connected". Tapping it asks "Disconnect Google Drive?" with Cancel and Disconnect
    (BK-16). Below it the last backup line (BK-14), **Back up now** as the one primary
    button, and **More options**, which opens a bottom sheet with **Restore from Drive**
    (BK-15) and **Delete backups from Drive** (BK-16, danger colour). When not connected:
    one line of explanation and **Connect Google Drive**.
  - **Backup file**: one line of explanation and an **Export or import** row that opens a
    bottom sheet with **Export backup** (BK-01), **Import backup** (BK-05), and the note
    that the API key stays on the device.
  - The Settings row reads "Google Drive and backup file". The design is checked in the
    local preview first (`ui-preview/`).
- BK-16 **Disconnect** stops backups and revokes the app's Drive access. The backups
  already in Drive stay there. A separate **Delete backups from Drive** asks for
  confirmation, says it cannot be undone, and deletes the app's backup files.
- BK-16a **Reliable destructive-action feedback (LK-19, DS-18).** Keep the selected
  account-bound confirmation open during disconnect or deletion, immediately show
  action-specific progress, and prevent duplicate submission, dismissal and other
  backup actions while running. Show a safe error in the same dialog on failure and
  offer Retry or Cancel. A failed deletion may already have removed some cloud copies;
  do not imply rollback. A failed revocation may have paused backups; direct the user
  to retry disconnect, never imply that cloud copies were deleted. Close only when
  the operation returns successfully and announce the corresponding completion.
  Invalidate stale confirmations when the account changes; never retry against a new
  account. Retain existing Drive serialization, local data and outbox semantics.
  *(test: action identity, account guard, busy/dismiss guards, retry and success)*
- BK-17 Google access tokens are held by Google Play services, never stored by the app,
  never logged, and never put in a URL. Request and response bodies of Drive calls are
  never logged (as CL-15). Without Google Play services, the Drive section explains that
  it is unavailable and manual backup still works.
- BK-18 Backups in Drive are not encrypted by the app in this version; they are private
  to my Google account. The privacy text says what is uploaded, where, and how to remove
  it.
- BK-19 Setup (completed in Google Cloud project `362336860135` alongside
  [spec 19](19-google-auth.md)): Android OAuth clients registered for the release and debug
  signing certificates of `com.piyushdoorwar.ahaarly`, Web OAuth client
  `362336860135-t916ki1gq06j0uqjff09rs9fj1gvlcp0.apps.googleusercontent.com` registered,
  OAuth consent screen published to production, and Google Drive API enabled. An Android
  OAuth client has no client secret. Google Auth Platform's Data Access settings list
  `drive.appdata` as a non-sensitive scope.

- BK-28 **One note on the Backup screen (2026-12-20, UC-22).** The three notes about automatic
  backup, restore points and mobile data become one: "Changes back up automatically within
  minutes when online, on mobile data too after the first backup. Up to five restore points are
  kept. Ahaarly adds no encryption to backups." The notes that mention AI credentials are
  deleted (UC-09). The manual JSON export row says only what the file holds: "Chats, saved
  foods, entries and profile in one JSON file." *(test)*

- BK-29 **The food log as a spreadsheet** (approved 2026-12-25, built 2026-12-29). The backup file is for
  Ahaarly; a person or their dietitian cannot read it. **Export or import** gains **Food log as a
  spreadsheet**: choose Last 30 days, This year or Everything, then a place in the system picker.
  It writes one UTF-8 CSV file, `ahaarly-food-log-2026-11-26-to-2026-12-25.csv`, one row per
  logged food or drink, oldest first:
  - food day, time, meal, kind (food or drink), name, brand, amount, unit, volume in mL, then
    every nutrient of `NutrientCatalog` with its unit in the heading, then source and note;
  - an unknown nutrient is an empty cell, never 0; dates are `YYYY-MM-DD`, times 24-hour, decimals
    a point, at full stored precision; a food with a linked drink is one row with the volume;
  - proposals, removed entries, chats, photos, health readings, and other apps' records are
    left out. A text cell that starts with `=`, `+`, `-`, `@` or a tab gets a leading apostrophe,
    so a food name can never run as a formula.
  It works offline, cannot be imported back (the sheet says so) and changes nothing. *(test:
  columns match the catalog; unknown against zero; the formula rule; commas, quotes and line
  breaks in names; the three ranges on the 04:00 day)*
- BK-30 **A way back before replacing** (approved 2026-12-25, built 2026-12-26). The question before a file or
  Drive restore replaces local data (BK-05, BK-23) gains **Export current data first**, which
  writes the ordinary backup file (BK-01) and returns to the question with its counts kept. It is
  shown when the phone has any logged entry, chat or saved food, and is not the default button.
  *(Why: a restore is the one act that can remove months of logging in a tap.)* *(test: export, then the same question; a
  failed or cancelled export replaces nothing)*
- BK-31 **Undo a restore** (approved and built 2026-12-29 in the app and preview, phone check
  pending). Before a file or Drive restore
  replaces local data, the app writes a safety copy of the current data, without photos, to
  its private storage. Settings > Backup shows **Undo last restore** with the date for 7
  days. Undo asks first, naming what it replaces, and works like any restore; entries come
  back without their photos, and the question says so. The copy is removed after 7 days, by
  the next restore (which writes its own), and by erasing the phone or deleting the account.
  An undo is itself a restore, so it can be undone too. A phone with no entry, drink, chat or
  saved food has nothing to bring back, so no copy is written and no undo is offered. A restore
  that fails or is cancelled leaves the older copy as it was.
  It is never part of Android, Drive or file backups. If it cannot be written, the restore
  question says there will be no undo and lets me go on or stop.
  Terms impact: none expected (a local copy, no new data type or transfer); check the privacy
  page's on-device storage wording at that release. Architecture impact (ARCH-01): a new
  local store; update the diagrams with the implementation. *(test: undo brings entries back;
  expiry; a failed write is said before anything is replaced)*
- BK-29..BK-30 Terms impact: none; section 11 already leaves the care of exported files to the user.
  Architecture impact (ARCH-01): none; the same local file export as BK-01.

## Drive acceptance

- Connect Drive and run **Back up now**. Open **Restore from Drive** and check that the
  backup appears there. Check that My Drive gains no new files or folders. Run the backup
  twice more without changes and check that the restore list still shows one copy.
- Upgrade with an existing Drive connection. Check that the app asks to connect Drive
  and a fresh backup appears in the restore list after reconnecting and backing up.
- Make 6 backups across changes and check only the newest 5 remain.
- Uninstall, reinstall, connect Drive, restore, and check chats, entries, My Foods,
  profile, and photos are back, the API key is not, and Health Connect has no duplicates.
- Revoke the app's access in the Google account settings, then check Backup shows
  "Access was removed; connect again".

- BK-24a **Backup progress in place.** In the Google Drive section, replace Back up now with a non-interactive progress control of the same minimum 48dp height: dark green track, primary green fill, loading glyph and percentage when known. Preparation and maintenance are indeterminate. Use the actual acknowledged staged bytes (DS-25), not a time estimate. Keep the control until the backup attempt finishes; reserve 100% for committed success. Restore the normal action and show success, pending changes or error next to the Drive account, never duplicate Drive backup progress or results below Backup file. Disable competing Drive actions during transfer. Keep file operations distinct and retain their existing feedback. Respect reduced motion and accessibility progress semantics (LK-19a).

## Interaction polish integration (planned)

LK-20..25 (spec 30) extends BK-24a without replacing it: retain in-place progress, phase/percentage semantics, stable target and owning-section retry/terminal status. Acknowledge immediately; never fake progress or success before Drive commit and verification per spec 32. Retain prior backup metadata and usable local data on error. Review/restore remains a staged, accessible confirmation. Preview first backup, subsequent backup, unchanged, unknown denominator, offline, failure/retry and reduced motion.

Button microinteractions (LK-26..28): reuse BK-24a in-place phase/percentage; terminal tick only after verified commit, no false sync or success. Explain unavailable backup/restore actions, preserve the last verified state, and keep restore review/confirmation; a hold/slide could only be separately prototyped for destructive restore and cannot replace explicit accessible confirmation or spec 32 safeguards.

BK-05a / LK-27 restore review slice: Drive restore-point selection and the final local/Drive replacement confirmation use their existing eligibility gate for a visible and accessible disabled reason, retaining the reviewed counts and warnings when eligibility changes. The preview has a synthetic conflicting-chat/save fixture and checks the same gate on dispatch. Unit and preview regressions added; CI and real device/browser acceptance pending. No changes to backup contents, restore policy, Health Connect, architecture or Terms.

BK-16a / LK-25 preview slice: account-bound disconnect and deletion confirmations stay open during simulated work, block duplicate activation/dismissal, and show retryable errors. Partial cloud deletion and paused revocation are simulated explicitly; disconnect preserves backup copies, deletion preserves local data. No real Drive writes. CI and browser acceptance pending.

BK-25 (Approved 2026-12-14): Google Drive status-first filled surface, masked/actual connected account as appropriate, one Back up now or Connect action and in-place BK-24a progress. Overflow contains Disconnect and Delete Drive backups (existing confirmation/eligibility); Restore from Drive and local Export/Import appear as discoverable separate actions. Keep account-bound and paused/error/recovery status, safety explanations, encryption disclosure and actual backup metadata. Preserve all restore safeguards and no duplicate writes. Initial implementation committed in preview and Android; regression and physical-device acceptance tracked separately. Legal Terms still opens the authoritative browser document on Android; the preview links to it from a reading dialog. No new legal text or effective date inferred.

BK-26 (Approved 2026-12-14): In the connected Drive card, show provider, account and actual backup status; omit a redundant standalone “Connected” label. Place automatic backup/mobile-data explanation immediately below the Back up now button (or its in-place progress replacement) in a compact, non-interactive information row with a 16dp muted glyph. Keep paused, disconnected, overdue, failure and recovery states explicit. Explain key exclusion and lack of added encryption once in a contextual information row; preserve restore safety. File actions retain labels and distinct meaningful icons where supported. No backup behavior changes.

BK-26 implementation: preview and Android share the action-adjacent information convention; preview explicitly prioritizes paused state over a historical success label. Regression checks cover connected, in-progress, paused and disconnected layouts. Physical-device acceptance remains separate.

BK-27 (Approved 2026-12-14): Google Drive and the connected account email are one compact heading group with no added gap between lines. Overflow is aligned beside the group with a 48dp target. Keep 12dp separation between the group and backup status. Preserve natural text wrapping, progress, errors and all actions. See LK-51.

LK-21 backup modal focus slice: native Drive restore-point selection, final replacement review and destructive Drive confirmation stage keyboard focus on Cancel when available. The Drive restore row, file import and Drive options retain their originating focus target through asynchronous work and chained dialogs; the Export backup file row is a surviving fallback. Browser and Android regression checks added; CI and physical-device/TalkBack acceptance pending. Existing restore and authorization contracts are unchanged.
