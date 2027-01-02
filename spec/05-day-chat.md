# 05 Day chat

Status: Approved (DC-20 the draft keeps its attached entry approved 2027-01-02 (operator's request), built 2027-01-02, phone check pending; DC-03..DC-03b midnight days approved and built 2026-12-31, live check passed 2026-12-31, phone check pending; DC-18 delete a photo built 2026-12-29, phone check pending; DC-19 share into Ahaarly built 2026-12-29, phone check pending; existing behavior built; DC-09 photo-remove overlay implemented in Compose and preview, targeted tests passed; CI/device acceptance pending; DC-09/LK-27 capacity feedback and DC-10 camera readiness implemented, CI/device/browser acceptance pending; DC-04 visual acceptance tracked in spec 14; DC-07a initial viewport implemented, CI/device acceptance pending)

## Date

- DC-01 The chat header shows the open chat's day under the Ahaarly wordmark ("Today",
  "Yesterday", or `Sat, 5 Dec`); its layout is NV-03 and NV-16. Default is today.
  *(Changed 2026-12-25 to match the app: the previous/next arrows, the date picker and the
  Settings gear left the chat header with the bottom tabs, 2026-12-17. Another day opens
  from the chat menu, MN-02 and MN-05.)*
- DC-02 Future dates cannot be selected.
- DC-03 **A day is the calendar day** (amended and built 2026-12-31, phone check pending; it was 04:00 to 04:00). A food
  day runs from 00:00 to 24:00 local time in the phone's current zone. Wherever a spec says "food
  day", "today", "yesterday" or a date for food, drinks, totals, goals, steps, activity, the meal
  plan, the Food log, the Dashboard, usage or exports, it means this day. An entry is filed under
  the local date of its own clock time, which is also its Health Connect time. *(test: 23:59,
  00:00, 03:59, 04:00, and a DST change night)*
- DC-03a **Only the new chat waits until 04:00** (built 2026-12-31, phone check pending; to be replaced by
  [49](49-midnight-chat.md), approved, not built). Today's default chat
  starts at 04:00, so a late evening stays in one conversation. Between 00:00 and 03:59 the app
  opens on the chat that started the day before, and that is the current chat.
  - Food and drinks added there with no date are filed under the new date, at the current time.
  - Its header reads "Today" with the current date, and its totals line shows that date, so it
    starts again at 00:00 like the Dashboard (**Default**).
  - From 04:00 it is an earlier day's chat: its header shows the date it started on, and food
    added with no date is filed under that date (DC-13).
  - An app left open moves to the new default chat at 04:00 by itself. It waits while a reply is
    running, a sheet or editor is open, or there is an unsent draft, and leaves a chat I opened
    myself alone (**Default**, built 2026-12-31, phone check pending).
  - "Filed under that date" is for food added on the phone (Select food, quick entry, barcode, label,
    **Add water**). A message sent to Claude keeps spec 14's rule: undated food goes to the current
    food day (clarified 2026-12-31, no change).
  - A clock time still to come on the new date ("dal at 23:30", typed at 00:10) is not read on the
    phone; it goes to Claude, which asks which day (clarified 2026-12-31).
  - The chat list keeps showing a chat under the date it started on (clarified 2026-12-31).
  04:00 is a constant, not a setting. *(test: opening at 23:59, 00:00, 03:59 and 04:00; an entry
  at 01:00 is on the new date in the Food log and Dashboard and its message stays in the earlier
  chat; the header and totals at each time)*
- DC-03b **Earlier late-night entries move to their own date** (**Default**, built 2026-12-31, phone check pending).
  On the first start after the update, saved food and drink entries timed 00:00 to 03:59, which
  the old rule filed under the day before, are filed under the local date of their stored time
  and offset. It runs once, on the phone, in one transaction; a failure changes nothing and is
  tried again at the next start. Times, values, chats, saved targets and Health Connect are
  unchanged and nothing is written to Health Connect. Restoring a backup made under the old rule
  does the same: a new backup file says `"food_day": "calendar"` in its header, a file without it is
  re-filed when read, and a Drive restore always applies the rule, which matches only entries filed
  exactly one day early. Unsaved proposal cards are re-filed too. *(test: 00:00, 03:59 and 04:00; a linked drink; another time zone; run twice; an
  old and a new backup)*
- DC-03..DC-03b Terms impact: none. Architecture impact (ARCH-01): none; no new store, service or
  data flow. Claude's instructions name the 04:00 boundary and must change with the build, with
  the live check (CL-05f). The website's "A day runs from 4 am to 4 am" changes in the same release.
- DC-04 Under the date, a quiet totals line: kcal and P/C/F for confirmed + synced entries.
  Its look is [14](14-chat-interaction.md) TS-01.

## Thread

Food-logging chat follows the newest active reply under CS-01 (spec 14), including late proposal actions; manual history scrolling and search jumps take precedence. CS-01 implementation committed; CI/device acceptance pending.

- ~~DC-05~~ Replaced by [14 Chat interaction](14-chat-interaction.md): a food day has a
  default chat and conversations can span days.
- DC-06 Assistant messages show Claude's text. A proposal renders as a confirmation card
  inside the thread (spec 07). Confirmed and synced entries also appear in a compact
  "Logged today" list grouped by meal.
- DC-07 While a call is in flight the composer is disabled and a subtle progress row shows.
  Errors appear inline under the last user message with Retry.
- DC-07a **The chat opens at the newest message** (approved 2026-12-17). Opening a chat,
  including the first open after the app was closed and a chat opened from History, shows it
  already at the newest message, with no visible scroll from the top. Cause found: the list
  always started at the top and the follow-the-newest rule (CS-01, spec 14) then scrolled it
  to the end, with animation when motion is on, so the history seemed to scroll by itself.
  The start position is the end, set before the first frame; the animated follow stays for new
  replies while I am at the end. While the app stays open, switching tabs keeps my scroll spot
  (NV-14), and a search jump still wins (CS-01). *(tests: a long chat draws its first frame at
  the end with no scroll animation; a cold start and a chat opened from History do the same; a
  chat scrolled up keeps its spot across a tab switch; a new reply still follows)*
  Terms and architecture impact: none (scroll behaviour only). Implemented: the initial
  loaded list starts at its end anchor or search result, and cold-start viewport state is
  process-scoped. Local unit and browser regression coverage added; CI/device acceptance pending.

## Composer

- DC-08 A rounded composer sits below the conversation and above the keyboard. Its controls
  share one row with the text field: an **Attach photo** plus on the left that opens
  **Take photo** and **Choose photos**, the field in the middle, then the **Dictate** mic
  and a filled up-arrow **Send** button on the right. Photo thumbnails sit above that row.
  Center the unfilled plus on a 48dp target on the same row as the microphone.
  The + action sheet lists **Take photo**, **Choose photos**, **Scan barcode**, **Select food**
  and **Add water** (MP-70, spec 25). **Select food** adds a food to the chat as a turn with
  a proposal card (MP-73); **Add water** adds a drink turn (DH-44..47). Neither calls the AI. It has no planning
  shortcut, since planning lives in the Meal plan tab, and no meal planning chip or dismiss row
  sits above the composer.
  Send appears only when the draft has text or at least one photo, and stays visibly
  muted while a call is in flight or dictation is listening. I can
  talk to Claude with text alone, photos alone, or both. If I need a key, the chat opens
  **AI setup** from its setup link and keeps the draft.
- DC-09 Up to 4 photos per message, shown as removable thumbnails before sending.
  Put each 48dp remove target over the thumbnail's top-right corner rather than in a
  separate row, so removal adds no layout height. Keep the thumbnail open action
  available outside the remove target and give both controls distinct accessible
  names. Use this same treatment for staged photos in Day Chat and the My Foods chat.
  LK-27: at capacity, show the limit and the remove-photo recovery beside the draft and
  in the attachment sheet. Disable photo actions; leave barcode scanning available where
  supported. Removing a photo clears the reason and re-enables photo actions when idle.
  Use the same capacity gate for eligibility and feedback. *(test)* Terms: no change.
- DC-17 A chat's unsent draft (text and staged photos) is saved on the device per chat as
  it changes. It survives leaving the chat, the camera or photo picker handing back
  control, Android ending the app in the background, and a session expiry that returns to
  sign-in (GA-06). It is cleared when sent, when I clear it, or by **Sign out** only if
  another Google account then signs in (GA-08). Staged photos follow DC-12 storage and are
  removed with the draft. *(test)*
- DC-20 **The draft keeps its attached entry (approved and built 2027-01-02, phone check pending).** The strip of
  **Change...** (FU-08 in [14](14-chat-interaction.md)) is part of the chat's draft and follows
  DC-17 in every case, also with no text or photo beside it. It belongs to that chat only: another
  chat shows its own draft, and coming back shows the strip again.
  Deleting the text by hand leaves the strip. Like the rest of the draft it
  is not in backups. Terms impact: none. *(test: strip alone, with text, after the app is ended,
  across two chats, sent, cleared)*
- DC-16 Tapping a photo in a message, in the draft, or in the My Foods chat opens it full
  screen on a dark backdrop with a close X. I can pinch or double-tap to zoom, pan while
  zoomed, and swipe between the photos of the same message. A removed photo has nothing
  to open.
- DC-15 The header, composer, date picker, attachment menu, Settings, and nutrition review
  follow the system's light or dark mode. On a small handset, the filled Send button, gear,
  body text, and text field remain legible in both themes with the keyboard open or closed.

## Photos

- DC-10 **Take photo**, **Choose photos**, and **Scan barcode** open partial-height bottom
  sheets over the current screen. Keep its header and some content visible. Dismissing a
  panel returns to the same draft with its existing text and photos. The camera sheet binds
  the back camera while visible and captures into an app-private temporary file. Request
  camera permission only after entering the camera or scanner. When denied or unavailable,
  show the reason and keep **Choose photos** or manual barcode entry accessible. The photos
  sheet opens the system Photo Picker on request, using the remaining attachment slots as
  the selection limit. Use the stable system picker for library access and request no
  storage permission. Profile photo selection follows PR-06.
  LK-24/26/27: show camera initialization while binding, disable Capture until ready,
  identify capture in progress, and offer a scoped retry after a known failure. Keep
  the gallery/manual barcode fallback and existing draft; never add an attachment on
  a callback after dismissal. Preview fixture covers pending, failure and retry.
  *(test)* Terms: no change.
- DC-11 Before storing, each photo is decoded with EXIF orientation applied, downscaled so
  the long edge is at most 1568 px (never upscaled), and re-encoded as JPEG quality 85.
  EXIF metadata (including location) is dropped. *(test: size math in pure code)*
- DC-12 Only the downscaled copy is kept, under `filesDir/images/<date>/`. The camera's
  temporary full-size file is deleted.
- DC-14 Photos older than the retention setting (ST-10, default 30 days, counted from the
  day's date) are deleted on app start and once a day. The message keeps its text and shows
  "Photo removed after 30 days" where the thumbnail was. Entries are never affected.
  *(test: which files are due)*

- DC-18 **I can delete a photo** (approved 2026-12-25, built 2026-12-29). The photo viewer (DC-16) gains
  a delete button at the top right, for photos already sent. It asks **Delete this photo?**
  "It leaves this phone now. A copy in your Drive backup goes once older restore points are
  replaced. The message and the logged food stay." with **Cancel** and **Delete** (danger). The file is removed, the message shows "Photo
  deleted" where the thumbnail was, and a Food log row that used it shows its lettered tile
  (LK-60). Claude's later requests already carry only a text marker for it (CL-09c). There is no
  Undo, since a deleted photo should be gone. Drive keeps the file only while one of the five
  restore points needs it (DS-12, DS-13), which is what the dialog says. *(test:
  file gone; message, entry and stored turn unchanged; a row falls back to its tile)*
- DC-19 **Share a photo or text into Ahaarly** (approved 2026-12-25, built 2026-12-29). Ahaarly appears in
  Android's share sheet for images (one or several) and plain text, so a photo taken in the
  camera app or a dish name from another app can be logged. Sharing opens today's chat with the
  photos staged and the text in the composer; **nothing is sent** until I tap **Send**.
  - It adds to a draft already there. Photos past the limit of 4 (DC-09) are left out with "Only
    4 photos fit in one message." Text is cut at the composer limit (QR-07 in
    [47](47-gap-review.md)).
  - Not signed in, or setup unfinished: the shared items wait until the chat opens, then are
    staged. A failed read says "Couldn't open that photo. Try **Choose photos**."
  - What arrives is untrusted ([40](40-security.md) SEC-18): only `content://` images are read,
    copied at once and decoded by DC-11, which drops location data; everything else is ignored.
    A share brought back from the recent apps list is not a new one.
  - Shared text joins a draft on a new line. Android starts a share inside the other app, so the
    items are copied there and then Ahaarly itself comes forward, with one copy of the app open.
  *(test: one, four and six photos; text; a draft kept; a file that is not an image; signed out)*
  Terms impact: none; the user chooses each item and sends it as any other message.
  Architecture impact (ARCH-01): a new way into the app from other apps, so the platform
  diagram's phone box and trust boundary are updated when it is built.

## Default time for an entry

- DC-13 If Claude or I give a time, use it; it is the clock time on that
  date, so 01:00 on 8 Dec is early on 8 Dec (amended 2026-12-31, DC-03). Otherwise for today: now. For a past date:
  breakfast 08:30, lunch 13:30, snack 17:00, dinner 20:30, unknown 12:00, local time.
  *(test)*
