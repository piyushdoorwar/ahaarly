# 26 Food log

Status: Approved (FL-19 undo built 2026-12-26 in the app and preview, phone check pending; FL-21 entry menu with Log again built 2026-12-27, phone check pending; FL-20 and FL-22 meal actions and differences built 2026-12-29, phone check pending; FL-13..18 implemented; LK-20/24/26/27 scoped nutrition retry slice implemented; LK-27 Log saved food Review reason implemented; regression CI/device acceptance pending)

The Food log is the dated list of what I logged, with Health Connect state, for one food
day. It is not a second way through the day: the chat already runs per food day. So the
log is a bottom tab on today's day (NV-05), and the chat's own day opens the same log
from a chat (FL-02).
This spec governs where it overlaps [03 Health Connect](03-health-connect.md) (HC-13 to
HC-20), [07 Confirmation](07-confirmation.md) (CF-09, CF-10, CF-12),
[14 Chat interaction](14-chat-interaction.md), [16 Profile and navigation](16-profile-and-navigation.md)
and [17 Dashboard and hydration](17-dashboard-and-hydration.md) (DH-01).

## Opening it

- FL-01 **Superseded by NV-05 (2026-12-16).** The Food log is the **Food log** bottom tab
  (plate icon, two concentric circles). The tab has a 48dp target, the label "Food log", and
  opens today's log. The chat header no longer has a Food log icon.
- FL-02 The log opens on the open chat's food day: the default chat's own day, or, in a
  chat I started manually, the current food day. The log belongs to that day and has no
  date picker, previous/next arrows or other way to change the date. The header shows
  the day as a fixed label under the title ("Today", "Yesterday" or `Sat, 5 Dec`).
  To see another day, I open that day's chat. Back returns to the same chat, scroll
  position and draft. *(test: no date control is shown)*
- FL-03 The History sheet has no Food log item (NV-04). Food log is reached from its tab.
- FL-04 Other ways in stay: the dashboard's **Open food log** (DH-03) and `open_screen`
  `food_log` from chat (SK-21). Each opens the log fixed to the day it names, with the
  same fixed label and no date control (FL-02).

## Layout

- FL-05 From the top: the header with Back, the title and the fixed day label (no Add
  button, FL-13); any HC-20 banner; the day's totals (FL-14); then
  the entries grouped by meal (FL-15, FL-16); then **Removal pending**, **In Health
  Connect only** (HC-19) and **Also in Health Connect** (HC-14). The list has no
  **Log manually** or **Log saved food** buttons of its own.
- FL-06 Each group renders as one block: a heading and its explanation or total sit one
  under the other, never on top of each other. This applies to the pending-removal rows
  (summary, error, **Allow Health Connect**, **Retry removal**), the **In Health Connect
  only** heading and its explanation, and the **Also in Health Connect** heading and its
  total. *(Observed: these are emitted as separate children of one list item and
  overlap.)*
- FL-07 Each meal heading shows that meal's kcal subtotal beside its name.
- FL-08 An entry row shows the name and amount, the time, kcal, and P/C/F on a second
  line, and a sync state: synced (no mark), **Saving to Health Connect** while
  `confirmed`, or **Not in Health Connect** with the reason when `sync_failed`. A drink
  linked to the entry shows its mL on the row. The row leads with the entry's kept meal
  photo or, without one, the lettered tile (spec 30 LK-60).
- FL-09 Row actions do not sit in one fixed row of text buttons, which clips on a small
  phone. Tapping a row opens it (CF-02 editor via **Edit**); a three-dot button on the row,
  and long-press, open a menu with **Edit**, **Remove**, **Save to My Foods** (not for a
  `my_food` entry; starts the spec 13 MF-12 AI save), **Open in chat** (FL-11), and **Retry sync** only when the entry is
  `sync_failed`. Retry is never offered while a write is running. *(FL-21 changes this menu:
  **Log again** joins it and **Retry sync** moves beside the failed status.)*
- FL-10 Progress and errors from an action show where I can see them: a status line under
  the header or a snackbar, not as the last list item below a long log.
- FL-17 **Reliable food log removal (LK-19, HC-19).** On Remove from the Food log,
  capture the reviewed food and linked drink together. Show immediate local removal
  progress in the confirmation and block duplicate confirmation and dismissal. Compare
  the reviewed snapshots in the same local transaction; changed entries require Cancel
  and reopening, and an already absent food counts as locally removed. On a local
  failure keep the confirmation and show an inline retryable error. Close only after
  the local transaction commits (or the entry is already absent), then show Health
  Connect progress outside the dialog. A subsequent sync failure leaves removal pending
  with its existing retry action; never invite a second local removal. The confirmation
  state survives activity recreation. Past My Foods reference values are unchanged.
  *(tests: reviewed snapshots, duplicate confirmation, retry/stale states, local commit
  precedes linked drink synchronization, post-commit failure)*
- FL-18 **Health Connect-only recovery feedback (HC-19, LK-19).** For Add back to
  my log, show operation-specific progress and any retryable error on the record row.
  For Remove from Health Connect, keep the confirmation open with progress until the
  external deletion succeeds; show failures inline and allow Retry or Cancel. Block
  duplicate and conflicting actions while either operation is running. Keep the target
  and confirmation across activity recreation. Before acting, re-read the visible food
  day's own Health Connect records with foreground read permission, match the reviewed
  record ID and client ID, and refuse if the client ID is already in the local database
  on any day. A changed or unavailable target requires a fresh review. Restore the
  current record as synced in a local transaction without overwriting an existing row
  or writing to Health Connect; removal deletes only the reviewed external record.
  After success, remove the recovered record from the orphan list immediately and refresh.
  *(tests: target identity, duplicate actions, retry and stale review, success and cancellation)*

- FL-12 The HC-20 banner keeps its app-wide count and **Retry all**. Its other affected
  days no longer switch the log's date. Each day button opens that day's default chat;
  Back returns here. The day on screen is not listed as a button.

- FL-13 *(Superseded 2026-12-18 by MP-70 and MP-73.)* The Food log has no Add button and no
  **Add food** sheet: logging a saved food or a manual entry moves to the chat's + menu, so it
  shows in the chat as well as here. A day with no entries shows "Nothing logged for this
  day. Tell the chat what you ate, or add food from its + menu." in `muted` (UC-18).
- FL-14 **Totals as one summary card.** The day's totals sit in one card (`surface`, 1dp
  `border`, 16dp radius, 16dp padding): energy first, as the kcal figure in `headlineMedium`
  (LK-114) with "kcal" in `muted` beside it; then protein, carbs and fat in three equal columns,
  each a `labelMedium` `muted` label over its value in `labelLarge` `ink`. All figures use
  tabular numbers.
- FL-15 *(Replaced by LK-115, 2026-12-29.)* **Meals are separated; entries in a meal are not.** A full-width 1dp `border`
  divider with 16dp of space on each side sits between one meal group and the next, and
  nowhere else: no lines between the entries of a meal. Entries in a meal are 12dp apart.
  The meal heading is a row: the meal's icon (IC-04) at 20dp in `accent`, the meal name
  in `titleMedium` `ink`, and the subtotal (FL-07) at the trailing edge in `labelLarge`
  `muted`, in line with the entries' kcal column below. Entries within a meal are in time
  order.
- FL-16 **An entry row reads in three short lines, on one start edge.**
  - Line 1: the name in `bodyLarge` `ink` (up to two lines, then ellipsized) and, at the
    trailing edge in line with the first line, the kcal in `labelLarge` `ink`, then the
    three-dot button (FL-09).
  - Line 2, in `bodyMedium` `muted`: a 16dp source mark when there is one (`bookmark`
    for a saved food, `barcode_scanner` for a packaged one, IC-04), then the amount and
    the time ("2 tbsp · 09:41"), then any sync state (FL-08).
  - Line 3, in `labelMedium` `muted`: "P 68 g  C 6 g  F 12 g".
  All names start at the same left edge whether or not the entry has a source mark, and
  all numbers use tabular figures. The whole row is the touch target for opening the
  entry (FL-09). *(Observed: the saved-food mark before the name indents some names and
  not others; the amount wraps into the name; the kcal and macros run together on one
  line.)*

## Never say empty before looking (FL-23)

- FL-23 **The empty state waits for the answer** (approved and built 2026-12-29 in the app and
  preview, phone check pending). "Nothing
  logged for this day" and zero totals show only after the phone has read that day's entries
  and found none. Until then the page follows [37](37-ui-conventions.md) UC-26: nothing new
  for 400 ms, then placeholders. An entry I have saved appears from the phone's own data at
  once and never waits for Health Connect. *(Why: in user testing the log showed 0 kcal and
  "Nothing logged" for 20 to 30 seconds after a save, which reads as lost food. Found while
  building: the page drew an unread day as an empty one from its first frame, so any slow
  first read of the phone's data looked like an empty day. The save was not waiting for Health
  Connect, which a test with a stuck Health Connect now proves, and the day was the right one.
  Why the first read took that long on the test emulator was not reproduced, so time it on a
  phone.)*
  Terms impact: none. *(test: no empty text before the first read; a just-saved entry shows
  with Health Connect slow or off)*

## Change, undo and repeat (FL-19..FL-22, approved 2026-12-25; FL-19 built 2026-12-26)

*(Source: the gap review of 2026-12-25, [47](47-gap-review.md). A logged entry could be edited
and removed one at a time, but a wrong tap on Remove could not be taken back, a whole meal
could not be moved or logged again, and a day older than the Dashboard's seven had no way to
its log. MyFitnessPal and Cronometer both offer copying a meal or a day and acting on several
entries at once
([MyFitnessPal help](https://support.myfitnesspal.com/hc/en-us/articles/360032623811),
[Cronometer help](https://support.cronometer.com/hc/en-us/articles/360018695932-Mobile-Copy-Paste)).
Defaults are marked **Default** and the operator can overrule each.)*

- FL-19 **A removed entry can be brought back.** *(Amended 2026-12-29, the
  amendment built 2026-12-29 in the app and preview, phone check pending.)* **Remove** on a single food in the Food log asks no question. The entry and its
  linked drink leave the log and the totals at once and the message bar
  ([37](37-ui-conventions.md) UC-23) says "Removed Dal from your log and Health Connect" with
  **Undo** for 10 seconds. The FL-17 rules on snapshots, stale entries and local failure
  still apply, with the error shown in the message bar in place of the dialog. Removing a
  whole meal (FL-20) or a drink (DH-51) is unchanged and still asks.
  - During those seconds the entry is `pending_delete` on the phone and nothing is sent to
    Health Connect. **Undo** puts the entry and its drink back exactly as they were (same ID,
    values, version and sync state) in one local transaction. Because nothing was deleted,
    Undo writes nothing to Health Connect, so CF-11 holds.
  - The wait ends early when I leave the Food log, the app goes to the background or I remove
    something else. The Health Connect removal then runs as today (HC-10, FL-17); if Android
    stops the app first, the entry stays `pending_delete` as below.
  - **Retry sync** and **Retry all** (HC-20) skip an entry that is still waiting, and the HC-20
    count leaves it out. If the app is killed during the wait, the entry stays
    `pending_delete` and the HC-20 banner offers to finish the removal, as today.
  - A removal asked for in chat (SK-20) works the same way: its **Removed from Lunch** row
    carries **Undo** for 5 seconds. What chat asks before removing is unchanged.
  *(test: Undo restores entry, linked drink, version and sync state and makes no Health
  Connect call; no delete is sent before the wait ends; leaving the screen ends it; an entry
  in its wait is not retried; a killed app leaves `pending_delete`)*
- FL-20 **A meal can be handled as one.** *(Built 2026-12-29, phone check pending.)* Each meal heading ends with a three-dot button
  (48dp, labelled "Lunch options") that opens an action sheet with three rows:
  - **Log again** makes one proposal card from every entry of that meal, by the FU-04 rules
    (new IDs, linked drinks included, "Copied from Tue 8 Dec"), in today's chat, dated now, and
    opens it for review. No AI request, no credits.
  - **Move meal** opens a sheet with the four meals as chips and the food day (LK-99 picker, no
    day after today). Its review lists every entry before -> after (CF-12); **Save** updates
    the same entries in place (HC-09). Changing only the meal keeps the clock times; changing
    the day keeps each clock time on the new food day (DC-03). Linked drinks follow (DH-14).
    A time that is still to come on the chosen day cannot be reviewed; the sheet says "Some of
    these times are still to come on that day. Choose an earlier day."
  - **Remove meal** (danger, last) asks once, naming up to five entries and then "and 3
    more", and removes them all in one local transaction (FL-17). One message, "Removed 4
    items from Lunch", has one **Undo** for all of them (FL-19).
  While any entry of the meal is being written, the three rows are off with the reason "Wait
  for Health Connect to finish." If one Health Connect write of a move fails, that entry shows
  its failed state and the others keep theirs. *(test: log again copies every entry and drink
  under new IDs; a move updates in place with no second record; remove and undo are all or
  nothing on the phone; the three rows are off during a write)*
- FL-21 **The entry menu has five actions at most** (LK-18, built 2026-12-27): **Edit**, **Log again** (FL-20 for
  one entry), **Save to My Foods**, **Open in chat** and, last and in danger, **Remove**.
  **Retry sync** leaves the menu and sits beside the failed status on the row, as DESIGN.md
  says for sync recovery, so the fix is where the problem shows. *(test: a failed entry shows
  Retry beside its status and not in the menu)*
- FL-22 **A row that differs from Health Connect says what I can do.** *(Built 2026-12-29.)* The "Changed in Health
  Connect" and "Not in Health Connect" marks open the choices of HC-21.
- FL-19..FL-22 Terms impact: none; they act on the user's own entries through the existing
  reviews. Architecture impact (ARCH-01): none.

## From the log to the chat

- FL-11 **Open in chat** opens the conversation that proposed the entry
  (`proposal_message_id`) at that message. It is hidden for manual and saved-food entries
  logged from the Food log, and when that message no longer exists.

## Learning and recovery (planned)

RSI-04..06 ([spec 33](33-ai-continuous-improvement.md)): entry edits and failed actions signal recovery through typed outcomes only. Reconcile uncertain saves with current entry/sync state before retry; respect target food day and edit/delete confirmation. Never interpret an edit as new meal or upload log contents as learning evidence.

## Acceptance

- Open a past day's default chat and tap its totals strip (TS-06): the log shows that day.
  Back returns to the same chat with the draft intact. A manually started chat has no strip;
  the Food log tab opens today's food day. The log has no date picker or arrows, only the fixed day
  label. An HC-20 day button opens that day's chat, not a different log date.
- The chat menu has no Food log item; the dashboard and `open_screen` still open the log.
- On a small handset at the largest font size, a day with a pending removal, an Ahaarly
  record only in Health Connect, and another app's record shows every heading and line
  without overlap, and each entry's actions are reachable from its menu.
- An entry being written shows **Saving to Health Connect** and no Retry; after a forced
  failure it shows the reason and **Retry sync**.
- **Open in chat** on a Claude-logged entry lands on its proposal message.
- On empty and populated days, the header has no Add button and the list has no Log
  manually or Log saved food action (FL-13 superseded).
- A day with three meals shows three meal cards, with lines between the entries of each (LK-115). A saved-food entry and
  a typed entry start their names at the same edge, with kcal in one right-hand column.

FL-13..16 acceptance: `DayNutritionSummaryTest` covers logged totals, canonical
meal order and chronological grouping. On device verify the single Add food
entry point, summary card, meal-only dividers, three-line entry layout and
large-text touch targets. These visual checks remain pending.

## Interaction polish integration (partial)

LK-20..25 (spec 30): maintain stable row identity, date and scroll anchor during edit, sync, retry and deletion; separate full-row detail targets from trailing actions, keep rare/destructive actions in their existing contextual menu and confirmations, and avoid false synced/saved feedback. Preview pending, partial/failed sync, retry, confirmed deletion and accessibility/focus behavior.

Button microinteractions (LK-26..30): the Add food ActionSheet moved to the chat + menu (MP-70, 2026-12-18); do not add a speed dial. Keep contextual actions reachable, explain blocked actions and sync recovery, preserve rows/scroll, use confirmed save feedback only once and existing edit/delete review.

Implemented LK-20/24/26/27 nutrition retry slice: per-entry and app-wide retries
retain their target IDs, show pending on affected rows, keep existing action labels,
prevent duplicate activation and show terminal feedback based on reread local sync
receipts (same ID/version and synced, or confirmed absent pending removal). Missing
or changed write targets and unknown outcomes are not success. Interrupted locally
confirmed entries remain individually recoverable when no write is active. Stable
list keys cover section headings and totals; contextual menu includes retry within
its existing five-action cap. Preview-first fixtures and regression tests added.
Physical large-text/focus/scroll/400 ms measurements and other interaction flows
remain pending; no new save pulse for remote sync.

LK-27 Log saved food slice: in the amount dialog that opens after picking a saved food,
Review stays disabled with the first blocker shown beside it and read as its state
description: the food's required details are incomplete in My Foods, the amount eaten
is not positive, the unit is blank, the unit is neither the saved unit nor its known
weight or volume, or the scaled nutrition exceeds supported limits. The affected field is
marked and the inputs stay as typed. One check drives the reason and Review, so Review
no longer closes the dialog without opening the review table. The preview uses the same
order except the nutrition limit, which only Android computes. CI and device/browser
acceptance pending.

FL-18 / LK-25 preview parity: Add back shows scoped row progress and retry, Remove keeps the reviewed confirmation and blocks dismissal/competing actions during simulated work. Revalidate the synthetic own record, date, snapshot and local duplicate before committing. Add back restores a synced row; removal affects only the selected orphan. Fixture failures preserve data and stale confirmations require reopening. No real Health Connect calls; browser reload/activity recreation and device acceptance are not established by preview tests. CI/browser acceptance pending.
