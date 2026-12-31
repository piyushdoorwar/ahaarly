# 03 Health Connect

Status: Built (HC-21..22 settling a difference and busy Health Connect built 2026-12-29, phone check pending; HC-20/HC-20a core retry selection and regression tests implemented; CI and device acceptance pending; HC-L1 is delivered by spec 17). HC-01 note for the automatic calorie goal (spec 41) Approved and built 2026-12-21 (no new permission)

## Permissions

- HC-01 The manifest declares `android.permission.health.WRITE_NUTRITION` and
  `android.permission.health.READ_NUTRITION`, requested together. The only other Health
  Connect permissions are the optional body, activity, and history reads in spec 15
  (HX-01, HX-07), and the dashboard reads and hydration write in spec 17 (DH-07, DH-16),
  each requested only when I turn it on. The automatic calorie goal (spec 41 CG-17) reads
  weight, height, steps and active calories on the phone with those same declared
  permissions, requested when I choose Automatic; it adds no permission.
- HC-02 The app declares the permission-rationale entry points Health Connect requires:
  an activity handling `androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE`, and on
  Android 14+ an `activity-alias` with `android.intent.action.VIEW_PERMISSION_USAGE` and
  category `android.intent.category.HEALTH_PERMISSIONS`. Both open the in-app privacy page.
- HC-03 On first launch, and whenever a write fails for lack of permission, the app shows a
  short explanation with actions to continue or dismiss. Continuing launches the Health
  Connect permission contract. If declined, the app still works. Confirm keeps entries as
  `sync_failed` with "Health Connect permission not granted" and an action to grant it.
- HC-04 On launch the app checks `HealthConnectClient.getSdkStatus`; if unavailable it shows
  a plain message and disables sync (logging still works).
- HC-18 When Health Connect is available, Settings > Health Connect has a **Manage in
  Health Connect** row. It opens Health Connect's full-page data and access screen for Ahaarly
  (`HealthConnectClient.getHealthConnectManageDataIntent`), where I can review data and
  revoke permissions. Changes take effect immediately, and Back returns to Ahaarly's
  Health Connect page. The row is shown whether or not permissions are granted.

## Writing

- HC-05 One `food_entry` maps to one `NutritionRecord` *(test: mapper)*:

| NutritionRecord | From |
|---|---|
| `name` | `name` (+ " (brand)" when brand set) |
| `mealType` | `meal_type` -> `MEAL_TYPE_BREAKFAST/LUNCH/DINNER/SNACK/UNKNOWN` |
| `startTime` / `startZoneOffset` | `eaten_at` / `eaten_at_offset` |
| `endTime` / `endZoneOffset` | `eaten_at + 1 minute` (Health Connect requires end > start) |
| `energy` | `kcal` as kilocalories |
| `protein`, `totalCarbohydrate`, `totalFat`, `dietaryFiber` | grams |
| every other nutrient field | `nutrients[key]` converted from the catalog unit (02); absent keys stay null |
| `metadata` | manual entry, `clientRecordId = id`, `clientRecordVersion = hc_version` |

- HC-06 Writes use `insertRecords`. Because `clientRecordId` is set, Health Connect upserts:
  writing the same entry twice leaves one record. A higher `clientRecordVersion` replaces the
  old values; an equal or lower one is ignored. *(test: idempotency covered by version logic)*
- HC-07 Confirm writes all items of a proposal in one `insertRecords` call. On success each
  entry stores the returned record id, `synced_at`, `status=synced`. On failure all stay
  `sync_failed` with the error text; nothing is half-marked.
- HC-08 A "Retry sync" action writes every `sync_failed` and `confirmed` entry for the day.
- HC-11 Before writing, every value is checked against Health Connect's valid ranges (02,
  Nutrient catalog). An out-of-range value blocks Confirm and is highlighted in the review
  table; it is never silently clamped. *(test)*
- HC-12 Nothing is written to Health Connect without the review step (CF-11): I see a table
  of exactly what will be written, changed or deleted, and approve it. For a food chosen with
  Select food, its proposal card is that review step (CF-20, approved and built 2026-12-31, phone check pending). One
  exception (approved and built 2026-12-29): my own **Remove** on a single food in the Food log, where the Undo
  wait of FL-19 takes the place of the review.

## Editing and deleting after sync

- HC-09 Editing a synced entry and pressing Save re-writes it with `hc_version + 1` (D-03).
- HC-10 Deleting a synced entry calls `deleteRecords` by client record id, then deletes the
  row. If the HC delete fails, the row stays as `pending_delete` and is retried with HC-08.

## Reading

- HC-13 For the selected day (DC-03 bounds), the app reads all `NutritionRecord`s in Health
  Connect. Records from Ahaarly are matched to entries by client record id; records from
  other apps are "other sources".
- HC-14 Other sources are shown under the day's log as "Also in Health Connect", with their total on one line naming the first
  app: "165 kcal from Google Fit", "from Google Fit +1" for more apps, or "from other apps"
  when the phone gives no name (2026-12-30). Each record is one row, "Banana · 165 kcal" with
  the time at the end; a row repeats neither "Health Connect" nor the app. The total is kept
  apart from the day's, so double logging is visible. *(test)* They are
  never edited, deleted, copied into Ahaarly, or sent to Claude.
- HC-15 A synced entry whose record is missing from Health Connect (deleted elsewhere) is
  marked "Not in Health Connect" with Re-save; one whose values differ (edited elsewhere)
  is marked "Changed in Health Connect". Ahaarly never overwrites silently.
- HC-19 A record written by Ahaarly (matched by package and client record id) with no local
  entry, for example after restoring an older backup or reinstalling without a restore, is
  shown under the day's log as **In Health Connect only** with its time, name and kcal. It
  offers **Remove from Health Connect** (with confirmation) and **Add back to my log**, which
  recreates the entry from the record's values as `synced`. It is never sent to Claude
  until added back. *(test)*
- HC-20 Entries that are not in Health Connect (`confirmed`, `sync_failed`, `pending_delete`)
  on any day are counted app-wide. While the count is above zero, the Food log shows "N
  entries are not in Health Connect" with **Retry all**, which runs HC-08 for each affected
  day, and lists each affected day as a button that opens that day's chat (FL-12). *(test)*
- HC-20a **Shared retry selection and fresh retry snapshot.** Use a tested core rule
  for the three retryable statuses: confirmed and sync_failed are writes; pending_delete
  is removal. Synced, proposed, edited and all other states are excluded. The Room
  selection and per-day retry share these status definitions. Deduplicate affected dates
  in chronological order; omit the displayed day only from navigation buttons, never
  from the count or Retry all. Retry all reads a fresh local database snapshot at action
  start and attempts each affected date once, continuing past isolated day failures and
  reporting incomplete retries. Cancellation propagates; no background Health Connect
  reads are added. *(tests: status selection, SQL parity, affected dates, fresh snapshot,
  per-day failure isolation, cancellation)*
- HC-16 After every write, the app reads the written records back and checks the core
  values match; a mismatch marks the entry `sync_failed` with the reason. *(test: compare)*
- HC-17 Reads only happen in the foreground (Health Connect rule) and only for the day on
  screen in the Food log. The dashboard reads its own range under DH-07. Without read permission the app still writes; HC-13..HC-16 are skipped.

- HC-21 **A difference can be settled** (approved 2026-12-25, built 2026-12-29, phone check pending). HC-15 marks an entry
  that is missing or changed in Health Connect but the app shows the words and no action. The
  mark becomes a 48dp row action that opens a sheet:
  - missing: **Save it again** (writes the entry through CF-12 with a higher version) or
    **Remove from my log** (FL-17, with nothing left to delete in Health Connect);
  - changed: **Keep Ahaarly's values** (writes them again through CF-12) or **Use Health
    Connect's values** (updates the entry after a before -> after review and writes nothing).
  Health Connect's values are its energy and nutrients; the name, amount, meal and time stay as
  logged, so a linked drink is not touched. They are read once more at **Save**. If it holds no
  energy, protein, carbohydrate or fat for the entry, that row is off and says so. Writing
  Ahaarly's values again uses a version above the one Health Connect holds.
  Closing the sheet changes nothing and the mark stays. *(test: each choice; no write for the
  last one; a record that changes again before Save needs a new review)*
- HC-22 **When Health Connect is busy or being updated** (approved 2026-12-25, built 2026-12-29). A
  write or read that Health Connect refuses for its own request limit, or because it is
  updating, is not a failure of the entry: the status says "Health Connect is busy. Try again
  in a few minutes." **Retry all** (HC-20) stops at the first such answer instead of sending the
  remaining days, says how many are left, and starts again from there. *(test: a limit answer
  on day 2 of 5 leaves days 2 to 5 pending and makes no further call)*

## Not done

- No background reads. No reading of data types other than those in HC-01 and specs 15, 17 and 41.
  History beyond what Health Connect allows by default (about 30 days before access was
  first granted) only with the optional history permission (HX-07).

## Hydration

- HC-L1 Water: log drinks as Health Connect `HydrationRecord`s (`WRITE_HYDRATION`),
  shown as their own row in the review table (CF-11) and synced like food entries. Water
  is a separate record type, not a `NutritionRecord` nutrient, so it stays outside
  `NutrientCatalog`. The proposed behavior is in [17 Dashboard and hydration](17-dashboard-and-hydration.md).

## Acceptance (M1 spike)

The M1 milestone build's test button writes one hardcoded record ("Ahaarly test", 100 kcal, now, plus a few extra
nutrients such as sugar, sodium and vitamin C) with a fixed client record id. On my phone
(Xiaomi 17, recent Android), pressing it twice shows one record in Health Connect's own data
view (Settings > Health Connect > Data and access > Nutrition), with the extra nutrients.
Then, in Samsung Health on the same phone (Settings > Health Connect, Nutrition read
allowed), the food tracker is refreshed and checked for the record. The result, shown or
not, is logged in `decisions.md`; it does not block M2 (R-01).

The chat build removes that test button. To verify a write in the chat build, review and
save an invented meal through CF-11, then check the resulting records in Health Connect.

## HC — Settings information hierarchy (approved 2026-12-14)
Separate Nutrition permission/availability and manage permissions, Dashboard data reads (nutrition, hydration, steps), Drink sync writes, and optional Share with Claude. Put granular Claude controls in a dedicated expandable subsection or subpage with visible description and enabled count when meaningful. Local dashboard reads never imply sharing. Preserve separate grants, paused/denied/unavailable, consent, disable/revoke, per-control pending/error and actual permission handling. Do not hide a blocking state or silently enable any permission. Initial implementation committed in preview and Android; regression and physical-device acceptance tracked separately. Legal Terms still opens the authoritative browser document on Android; the preview links to it from a reading dialog. No new legal text or effective date inferred.
