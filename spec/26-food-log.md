# 26 Food log

Status: Approved (FL-02, FL-05 and FL-12 Built; FL-09 My Foods AI handoff to build)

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
- FL-03 The chat menu no longer has a **Food log** item. The menu reads **New chat**,
  **Search chats**, **Dashboard**, then the conversations.
- FL-04 Other ways in stay: the dashboard's **Open food log** (DH-03) and `open_screen`
  `food_log` from chat (SK-21). Each opens the log fixed to the day it names, with the
  same fixed label and no date control (FL-02).

## Layout

- FL-05 From the top: the header with Back, the title and the fixed day label, any HC-20
  banner, the day's totals (kcal and P/C/F, DC-04), **Log manually** and **Log saved
  food** (CF-10), then the entries grouped by meal, then **Removal pending**, **In
  Health Connect only** (HC-19) and **Also in Health Connect** (HC-14).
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

- FL-12 The HC-20 banner keeps its app-wide count and **Retry all**. Its other affected
  days no longer switch the log's date. Each day button opens that day's default chat;
  Back returns here. The day on screen is not listed as a button.

## From the log to the chat

- FL-11 **Open in chat** opens the conversation that proposed the entry
  (`proposal_message_id`) at that message. It is hidden for manual and saved-food entries
  logged from the Food log, and when that message no longer exists.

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
