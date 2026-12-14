# 26 Food log

Status: Approved (FL-13..18 implemented; LK-20/24/26/27 scoped nutrition retry slice implemented; LK-27 Log saved food Review reason implemented; regression CI/device acceptance pending)

The Food log is the dated list of what I logged, with Health Connect state, for one food
day. It is not a second way through the day: the chat already runs per food day. So the
log opens from the chat header, on the open chat's day, instead of from the chat menu.
This spec governs where it overlaps [03 Health Connect](03-health-connect.md) (HC-13 to
HC-20), [07 Confirmation](07-confirmation.md) (CF-09, CF-10, CF-12),
[14 Chat interaction](14-chat-interaction.md), [16 Profile and navigation](16-profile-and-navigation.md)
and [17 Dashboard and hydration](17-dashboard-and-hydration.md) (DH-01).

## Opening it

- FL-01 The chat header has a **Food log** icon button (the plate icon, two concentric
  circles) on the right, beside the My Foods icon (PR-01). It has a 48dp target, the
  content description and tooltip "Food log", and opens the Food log.
- FL-02 The log opens on the open chat's food day: the default chat's own day, or, in a
  chat I started manually, the current food day. The log belongs to that day and has no
  date picker, previous/next arrows or other way to change the date. The header shows
  the day as a fixed label under the title ("Today", "Yesterday" or `Sat, 5 Dec`).
  To see another day, I open that day's chat. Back returns to the same chat, scroll
  position and draft. *(test: no date control is shown)*
- FL-03 The chat menu no longer has a **Food log** item. The menu reads **Dashboard**,
  **Search chats**, **New chat**, then the conversations.
- FL-04 Other ways in stay: the dashboard's **Open food log** (DH-03) and `open_screen`
  `food_log` from chat (SK-21). Each opens the log fixed to the day it names, with the
  same fixed label and no date control (FL-02).

## Layout

- FL-05 From the top: the header with Back, the title and the fixed day label, and the
  **Add** button on the right (FL-13); any HC-20 banner; the day's totals (FL-14); then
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
  linked to the entry shows its mL on the row.
- FL-09 Row actions do not sit in one fixed row of text buttons, which clips on a small
  phone. Tapping a row opens it (CF-02 editor via **Edit**); a three-dot button on the row,
  and long-press, open a menu with **Edit**, **Remove**, **Save to My Foods** (not for a
  `my_food` entry; starts the spec 13 MF-12 AI save), **Open in chat** (FL-11), and **Retry sync** only when the entry is
  `sync_failed`. Retry is never offered while a write is running.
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

- FL-13 **One Add button in the header.** A plus icon button on the right of the
  header, with a 48dp target and the content description and tooltip "Add food", opens the
  **Add food** bottom sheet using the same pattern as Backup. It has two choices with
  icons: **Log manually** (the pencil) and **Log saved food** (`bookmark`, IC-04). Selecting
  a choice dismisses the sheet and opens its flow (CF-10) for the day shown in the log.
  A day with no entries shows "Nothing logged for this day." in `muted`. On all days the
  two choices appear only in the sheet.
- FL-14 **Totals as one summary card.** The day's totals sit in one card (`surface`, 1dp
  `border`, 16dp radius, 16dp padding): energy first, as the kcal figure in `titleLarge`
  with "kcal" in `muted` beside it; then protein, carbs and fat in three equal columns,
  each a `labelMedium` `muted` label over its value in `labelLarge` `ink`. All figures use
  tabular numbers.
- FL-15 **Meals are separated; entries in a meal are not.** A full-width 1dp `border`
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

## From the log to the chat

- FL-11 **Open in chat** opens the conversation that proposed the entry
  (`proposal_message_id`) at that message. It is hidden for manual and saved-food entries
  logged from the Food log, and when that message no longer exists.

## Learning and recovery (planned)

RSI-04..06 ([spec 33](33-ai-continuous-improvement.md)): entry edits and failed actions signal recovery through typed outcomes only. Reconcile uncertain saves with current entry/sync state before retry; respect target food day and edit/delete confirmation. Never interpret an edit as new meal or upload log contents as learning evidence.

## Acceptance

- Open a past day's default chat, tap the Food log icon: the log shows that day. Back
  returns to the same chat with the draft intact. In a manually started chat the icon
  opens today's food day. The log has no date picker or arrows, only the fixed day
  label. An HC-20 day button opens that day's chat, not a different log date.
- The chat menu has no Food log item; the dashboard and `open_screen` still open the log.
- On a small handset at the largest font size, a day with a pending removal, an Ahaarly
  record only in Health Connect, and another app's record shows every heading and line
  without overlap, and each entry's actions are reachable from its menu.
- An entry being written shows **Saving to Health Connect** and no Retry; after a forced
  failure it shows the reason and **Retry sync**.
- **Open in chat** on a Claude-logged entry lands on its proposal message.
- On empty and populated days, the header's plus opens a bottom sheet with **Log manually**
  and **Log saved food**. The food list has neither action.
- A day with three meals shows a divider between meal groups only. A saved-food entry and
  a typed entry start their names at the same edge, with kcal in one right-hand column.

FL-13..16 acceptance: `DayNutritionSummaryTest` covers logged totals, canonical
meal order and chronological grouping. On device verify the single Add food
entry point, summary card, meal-only dividers, three-line entry layout and
large-text touch targets. These visual checks remain pending.

## Interaction polish integration (partial)

LK-20..25 (spec 30): maintain stable row identity, date and scroll anchor during edit, sync, retry and deletion; separate full-row detail targets from trailing actions, keep rare/destructive actions in their existing contextual menu and confirmations, and avoid false synced/saved feedback. Preview pending, partial/failed sync, retry, confirmed deletion and accessibility/focus behavior.

Button microinteractions (LK-26..30): retain existing Add food ActionSheet (manual/saved-food options per domain); do not duplicate it with a speed dial. Keep contextual actions reachable, explain blocked actions and sync recovery, preserve rows/scroll, use confirmed save feedback only once and existing edit/delete review.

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
