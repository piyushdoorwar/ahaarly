# 32 Drive sync: incremental, continuous backup

Status: Approved 2026-12-11 for phase 1 (DS-01 to DS-24). Phase 2 (DS-30 to DS-37,
other devices and the `/app` website) is Draft. Phase 1 implementation (DS-01 to DS-23)
is enabled on main. DS-24 physical-device acceptance is deferred for site releases
(DS-24a). It is not required for Play internal testing (relaxed 2026-12-17) but remains a
prerequisite for promoting to closed testing or wider; do not mark the phase Built until
it passes. The Play Data safety
answers are updated in the draft, not submitted to Play Console.
Shared-photo cleanup is conservative when multiple device histories exist; cross-device
garbage collection is deferred to phase 2.

Today a Drive backup re-uploads the whole file (chats, entries, My Foods, and every photo
as base64) whenever anything changes (BK-11, BK-12). One new chat on a 12 MB library
uploads 13 MB, and the copy runs at most once a day on Wi-Fi, so up to a day of logging
can be lost with the phone. This spec replaces that with small uploads of only what changed,
sent soon after each change, so a connected user loses at most the last few minutes.
The same Drive data is laid out so that a second device, and later the `/app` website
(WS-Q1), can read it and write to it.

The device stays the working copy: chat, review, and Health Connect sync read and write
local storage, offline included. Drive holds the user's data; PostgreSQL never does
([spec 19](19-google-auth.md)).

## What changes from spec 09

- DS replaces BK-11 (one full file per backup), BK-12 (daily job, skip when unchanged), and
  BK-13 (keep the newest 5 files). BK-15's **Restore from Drive** now lists restore points
  (DS-14).
- Unchanged: BK-09 and BK-10 (opt-in, `drive.appdata` scope, hidden `appDataFolder`),
  BK-03 (what is never included), BK-14's status and overdue rules, BK-16 (disconnect and
  delete), BK-17 (tokens), BK-18 (not encrypted by the app), and manual export and import
  (BK-01 to BK-08, BK-20 to BK-23).
- Manual export stays one self-contained JSON file. Drive sync and the file are separate
  formats.

## Phase 1: incremental, continuous backup from one phone

### Recording changes

- DS-01 Every synced table records its changes in a local change log (`sync_outbox`): the
  table, the row id, insert-or-update or delete, and a change time. SQL triggers on the
  tables fill it, so a DAO cannot forget, and deletes are captured even though the row is
  gone. Synced tables: `food_entry`, `drink_entry`, `conversation`, `message`, `chat_action`,
  `my_food`, `usage_log`, plus the profile, About me, targets, bottle and other backed-up
  settings (BK-08) as single records. *(test)*
- DS-02 Every synced row has a stable string id that is unique across devices. `usage_log`
  gains a string `uid` (a random UUID, backfilled for existing rows); its numeric id stays
  local. *(test)*
- DS-03 A change time is the device clock in milliseconds, but never earlier than the
  newest change time this device has written or applied, plus one. Two changes with the
  same time are ordered by device id. *(test)*
- DS-04 Device-local fields do not sync: Health Connect state (`hc_record_id`, `synced_at`,
  `sync_error`, `mayBeSynced`, `syncError`) and anything BK-03 excludes. A change to only
  those fields does not create a change log row. *(test)*

### Layout in `appDataFolder`

- DS-05 Each device has a random device id, created when it first connects Drive and kept
  with the Drive connection (not backed up). A device writes only its own files, so two
  devices never edit the same Drive file:
  - `head-<device>.json`: this device's newest segment number, newest snapshot, device
    label (for example "Pixel 8"), app version, last write time and the five explicitly
    published restore point numbers. Small and rewritten in place. A snapshot whose
    publication was interrupted is not a restore point until the head names it.
  - `seg-<device>-<n>.json`: one batch of changes, numbered from 1 with no gaps. Each
    change is the whole row as it is after the change, or a delete marker (id, table,
    time). Never edited after upload.
  - `snap-<device>-<n>.json`: the full data (BK-02 rows, without `images`) as of segment
    `n`. Never edited after upload.
  - `img-<sha256>.jpg`: one photo, named by the hash of its bytes, uploaded once and shared
    by every device. Rows refer to photos by this hash.
- DS-06 Every file carries `format`, `version`, and the device id. A reader refuses a newer
  `version` than it knows, as BK-07, and says to update the app. *(test)*

### When it uploads

- DS-07 With Drive connected, the app uploads pending changes:
  - about 30 seconds after the last local change while the app is open, so a burst of
    edits (a confirmed meal, its reply, the proposal resolution) goes up as one segment;
  - when the app goes to the background;
  - when the app opens, if anything is still pending;
  - from the daily job (BK-14's overdue rule still applies).
  Uploads run as unique WorkManager work that needs a network connection, on mobile data
  too. They run without a notification and never block chat. *(test: debounce and
  coalescing)*
- DS-08 One upload sends, in this order: photos not yet in Drive, then one segment with
  every pending change, then the head. Change log rows are cleared only after the head is
  written. A failure at any step keeps them, and the next run sends them again; a
  re-sent segment number replaces the incomplete one, never skipping a number. *(test)*
- DS-09 A segment is small: rows only, no photos. A typical meal (an entry, its messages
  and actions) is a few KB. A photo (DC-11: at most 1568 px, JPEG 85, a few hundred KB) is
  sent once, however many backups follow.
- DS-10 Offline changes wait in the change log and go up when the device is back online.
  Settings > Backup shows "Backed up just now", "Backed up 2 hours ago", or "12 changes
  waiting to back up" (with BK-14's errors taking precedence).

### Snapshots, restore points and clean-up

- DS-11 Once a day, when something changed since the last snapshot, the daily job writes a
  new snapshot and updates the head. Segments covered by the newest snapshot are deleted
  after the head that points at it is written.
- DS-12 Keep the 5 newest snapshots per device as restore points. Older snapshots are
  deleted after a successful snapshot, never after a failure (as BK-13).
- DS-13 A photo file is deleted when no kept snapshot, segment, or local row refers to it.
  Photo retention (DC-14) applies to Drive too: a photo removed on the phone by retention
  leaves Drive once no restore point needs it. *(test)*
- DS-14 **Restore from Drive** lists "Latest" (newest snapshot plus every later segment)
  and then each restore point by date. Picking one builds the data locally, downloads the
  photos it refers to, then shows the counts and asks to replace local data exactly as
  BK-05, BK-06, BK-07 and BK-23. *(test: rebuild equals the original data)*
- DS-15 A restore replaces local data and sets the change log to empty. The device's next
  upload starts from the restored state, so the restore is not sent back as changes.
  Restoring an older point on a connected phone asks first: "Later changes in Drive will
  stay there but this phone will not show them. Back up from this phone from now on?"

### Moving from today's full-file backups

- DS-16 The first sync after this update uploads a snapshot and every photo once. This is
  the one large upload; it waits for an unmetered network unless I tap **Back up now**.
  Until it finishes, the old full-file backups stay as they are.
- DS-17 Old `ahaarly-backup-*.json` files in `appDataFolder` stay listed under **Restore
  from Drive** as "Older full backups". Restoring one works as before. They are deleted
  when a snapshot is 30 days old, or by **Delete backups from Drive** (BK-16).
- DS-17a Manual/legacy and incremental restore use the same BK-05a commit-boundary recovery and preview rules. Never retry replacement after a possible commit. DS-24 physical-device acceptance is unchanged.
- DS-18 **Delete backups from Drive** deletes every file this app keeps in
  `appDataFolder`: heads, segments, snapshots, photos and old full backups. Local data
  and the change log are untouched; the next upload starts again with DS-16.

### Status, failures and limits

- DS-19 BK-14 applies with the meaning "last change sent to Drive". "No backup since
  <date>" shows when changes have waited for 72 hours or more.
- DS-20 Drive errors map as BK-14 ("No connection", "Drive is full", "Access was removed;
  connect again"). Retries use backoff, never more than WorkManager's limits, and a full
  Drive or revoked access stops further tries until I act.
- DS-21 Request and response bodies, photos and row contents are never logged (BK-17,
  CL-15). Telemetry may record a backup's count of changes and bytes, never contents
  (OB-05).
- DS-22 Without Google Play services the Drive section works as BK-17 says today.

### Privacy text

- DS-23 The privacy policy (RL-16) and Data safety form (PL-16) say that, with Drive
  connected, chats, entries, My Foods, profile and photos are copied to the app's hidden
  Drive storage within minutes of a change, on mobile data too, and that photos follow the
  in-app retention setting. They stay unencrypted by the app (PL-Q13).

### Acceptance (phase 1)

- DS-24 Manual checks (pending on a real device with a disposable Google Drive test
  account; run before release promotion, record results in the release notes):
  Automated tests cover row reconstruction, delete replay, publication order, failed
  upload retry, retention boundaries, backup status and scheduling decisions. They do
  not replace the live OAuth, Drive transport, Android WorkManager or Health Connect checks.
  `DriveIntegrationTest` exercises the production object-store adapter, restore reader
  and maintenance code against an in-memory Drive; `IncrementalUploaderTest` checks
  the account guard before outbox acknowledgement. Real-device evidence is recorded
  in `spec/drive-sync-acceptance.json` (initially all pending). Run
  `python3 scripts/check_drive_acceptance.py --fingerprint` on the clean tested
  checkout, record that fingerprint, test date, device model and Android version
  (no account names, IDs, tokens or backup contents), and mark each check passed
  only after observing its result. Commit the evidence. RL-21 preflight and the
  tagged release's prepare job refuse missing, incomplete or stale evidence.
  Changes to the covered sync implementation require a new acceptance run.
- DS-24a **Gate deferred until promotion beyond Play internal testing.**
  `spec/drive-sync-acceptance.json` carries `enforced`. While it is `false`, the guard prints
  every missing item as a warning and lets site releases through; while `true`, it blocks as
  DS-24 says. It is set to `true`, with passing evidence for the tagged code, before the
  first promotion from internal testing to closed testing or wider (PL-11, a manual step the
  operator takes in Play Console; CI never promotes), and never set back to `false` after
  that. Until then the developer runs the checklist on their own phone as each release is
  tried. *Relaxed 2026-12-17:* the same file may carry `internal_track_before_acceptance:
  true`, the operator's recorded decision that the release workflow uploads the signed AAB
  to the **internal testing** track (the operator and a few chosen testers) while `enforced`
  is still `false`; the guard still warns about every missing item. Once `enforced` is
  `true` the flag has no effect. *(test: unenforced evidence warns and passes; enforced
  evidence blocks; the Play upload runs when enforced, or when unenforced with the internal
  flag, and not otherwise)* *Overruled for closed testing 2026-12-30:* the operator starts the
  closed test on their own repeated uninstall, reinstall and restore tests. The seven checks
  below are not each recorded, so `enforced` stays `false`; it is still set to `true`, with
  evidence, before open testing or production.
  - Connect Drive on a library with photos. Check the first upload sends every photo once.
    Log one meal with a photo and check the next upload is that photo plus one small
    segment, not the whole library.
  - Log a meal in airplane mode. Check Backup says changes are waiting, then turn the
    network on and check they go up without opening Settings.
  - Delete an entry, back up, then restore "Latest" on a fresh install. Check the entry
    stays deleted and everything else is back, and Health Connect gets no duplicates
    (BK-06).
  - Restore yesterday's restore point and check the deleted entry is back.
  - Kill the app during an upload. Check the next run completes it with no gap in segment
    numbers and nothing duplicated after restore.
  - Upgrade a phone with old full backups in Drive. Check they stay restorable and are
    cleaned up after 30 days.
  - Change the signed-in account while inspecting a backup and during an upload;
    check that the old preview cannot replace the library and unsent changes
    remain queued. Delete backups from Drive and verify local data is untouched,
    all backup objects are gone and the next connected backup starts a fresh history.

## Phase 2 (Draft): a second device and the `/app` website

Not built until phase 1 is Built and the open questions below are answered.

- DS-30 Any device or browser signed in with the same Google account that grants
  `drive.appdata` reads every device's head, the newest snapshot of each, and the
  segments after it, then merges them. The website asks for Drive access itself with
  the Web OAuth client (BK-19); it learns the user uses Drive sync by finding a head in
  `appDataFolder`, not from the app or PostgreSQL.
- DS-31 Merge rule: for each row, the change with the newest change time (DS-03) wins,
  ties broken by device id. A delete is a change like any other. Messages are append-only
  for their content (CLAUDE.md), so concurrent turns in the same chat both survive and are
  ordered by `created_at`. *(test: merge is the same in any order)*
- DS-32 Devices pick up other devices' changes on open, on return to the foreground, and
  through Drive's changes feed (`changes.list` with `spaces=appDataFolder`), not by
  listing every file.
- DS-33 Health Connect stays on the phone. An entry confirmed on the website arrives as
  `confirmed` and the phone writes it on its next sync; the entry id is the client record
  id, so two writes upsert the same record (D-02, BK-06).
- DS-34 The API key never syncs (BK-03). The website needs its own key entry, kept in that
  browser only, or hosted AI credits ([spec 24](24-hosted-ai-credits.md)).
- DS-35 A device that has been disconnected for more than 30 days writes a new snapshot
  before its first new segment.
- DS-36 Each device writes only its own files (DS-05), so heads never conflict. The one
  exception: a device not seen for 90 days is folded into the next snapshot of an active
  device, and only then may that device delete the stale device's files.
- DS-37 The app comes first. Only the Android app creates an Ahaarly account (GA-05), because
  the phone is what writes to Health Connect. Signing in on `/app` with Google never creates
  an account: it verifies the ID token as GA-01 and opens only for an existing, admitted
  account (not waitlisted, GA-10, nor disabled). A Google account with no Ahaarly account
  sees "Sign up in the Ahaarly app first" with the download link, and nothing is created
  (as GA-L5). An account with no Drive sync data (no head in `appDataFolder`, DS-30) sees
  "Connect Google Drive in the app first". *(test)*

- DS-25 **Observable transfer coverage.** After consistent capture and payload serialization, use the sum of staged photo and snapshot/segment bytes as the stable denominator for the captured batch. Count Drive-acknowledged chunk offsets and verified already-present objects; do not count bytes merely sent, double-count retries, or include changes created after capture. Report monotonic progress capped at 99% until head publication, account recheck, outbox acknowledgement and status persistence complete. Preparation, no-change verification and daily restore-point maintenance have no invented percentage. A failed or cancelled run must clear the running UI without claiming success; pending changes remain visible. Do not expose content in progress telemetry.
