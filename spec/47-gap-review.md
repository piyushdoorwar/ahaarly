# 47 Gap review: change, undo, robustness and speed

Status: Approved 2026-12-25 (requirements and defaults from the operator's review request; every
**Default** is his to overrule). Slice 1 of the build order (QR-02, QR-03, BK-30, UC-23, UC-24,
FL-19, MF-22, DH-51) is built in the app and the preview (2026-12-26, tests on the JVM and an
emulator; phone check pending). Built 2026-12-27, phone check pending: CL-22..CL-26, CG-29, TS-06,
MN-05, DH-52, NV-17, FL-21, MF-23, CF-15, CF-16, SEC-14, SEC-15, SEC-17, SEC-18 and the differences
1, 2, 4 and 5 below. Built 2026-12-29, phone check pending: everything else in the round except
QR-08 (paged chat), QR-09 (search index), QR-10 and QR-17 (they need the reference phone, QR-Q1) and
SEC-21 (the security pass). QR-01..QR-17 live in this file; the
other requirements of the round live in the specs that own them and are listed below.

The operator asked on 2026-12-25 for one review of the spec before more building: things the app
should handle that the spec does not mention, above all interface consistency, motion, security,
edge cases, how features answer, and speed. The rule for the round: choose sensible defaults, say
which they are, and fill the gaps in the spec first.

## How it was done, and what it did not cover

- Read: specs 00 to 07, 09, 10, 13 to 17, 19, 22, 25, 26, 30, 32, 37, 39 to 41, 44, 45 and the open
  questions, against the Android code (screens, database, backup reader, chat renderer, manifest).
- Only skimmed, by requirement headings: 01, 12, 18, 20, 21, 23, 24, 27, 28, 31, 33 to 35, 38, 42, 43
  and 46. The website, `/admin` and the server code were **not** reviewed. SEC-21 covers the
  server side before the open beta.
- Nothing was run on a phone. Statements about today's behaviour come from reading the code.

## What was added

| Area | Requirements | Spec |
|---|---|---|
| Undo, whole-meal actions, entry menu | FL-19..FL-22 | [26](26-food-log.md) |
| Whole-card meal, amount chips, repeats, unlikely numbers | CF-15..CF-18 | [07](07-confirmation.md) |
| Settle a difference with Health Connect; busy Health Connect | HC-21..HC-22 | [03](03-health-connect.md) |
| Open any past day; strip opens its log; edit and send again | MN-05, TS-06, FU-07, FR-07 | [14](14-chat-interaction.md) |
| Duplicates, order, undo and barcode change in My Foods | MF-20..MF-23 | [13](13-my-foods.md) |
| Drinks: undo, number entry, lookup and correction by chat | DH-51..52, SK-67..69 | [17](17-dashboard-and-hydration.md), [22](22-assistant-skills.md) |
| Delete a photo; share into Ahaarly | DC-18..DC-19 | [05](05-day-chat.md) |
| One message bar, undo rule, containers, loading, offline, words, number field | UC-23..UC-33 | [37](37-ui-conventions.md) |
| Motion for loading, messages, keyboard, errors, charts; the full motion list | LK-103..LK-110 | [30](30-app-look.md) |
| Tablets, foldables, landscape, split screen; icon shortcuts | NV-17..NV-18 | [16](16-profile-and-navigation.md) |
| Health, distress, language, unusable photos, reply shape, slow replies | CL-22..CL-26, CG-29 | [06](06-claude.md), [41](41-calorie-goal.md) |
| App lock (Draft), links, clipboard, covered taps, limits, ways in, dependencies | SEC-13..SEC-21 | [40](40-security.md) |
| Sign out on all phones; erase this phone; photo storage | GA-13, ST-28..ST-29 | [19](19-google-auth.md), [04](04-settings.md) |
| Spreadsheet export; export before a restore | BK-29..BK-30 | [09](09-backup.md) |
| Time, storage, damage, limits, long histories, speed | QR-01..QR-17 | below |

## Can I change it, undo it, remove it?

One row for each thing a user can create. "By chat" means Claude can do it on request. A new kind
of data adds its row here before it is built.

| Thing | Change | By chat | Remove | Undo |
|---|---|---|---|---|
| Logged food | Editor (CF-02, CF-16) | Yes (SK-L) | Yes, asks (FL-17) | 5 s (FL-19) |
| A whole meal | Move, log again (FL-20) | Yes, several edits in one card | Yes, asks (FL-20) | 5 s (FL-20) |
| Logged drink | Editor (DH-14) | Yes (SK-68) | Yes, asks | 5 s (DH-51) |
| Unsaved estimate | Rows, whole-card meal (CF-15) | Yes (SK-58) | Discard | 5 s (LK-101) |
| Message I sent | Not rewritten; edit and send again (FU-07) | - | Only with its chat (LK-102) | No |
| Failed or stopped message | Edit (FR-07) or Retry | - | Discard, asks (LK-91) | No |
| Claude's reply | No: stored turns are append-only (CL-09); Report hides it | - | Only with its chat | - |
| Chat | Rename (MN-03) | - | Yes, unless it holds logged food (LK-102) | No |
| Photo in a chat | No | - | Yes (DC-18), or by age and in bulk (DC-14, ST-28) | No |
| Saved food | Editor or AI (13) | Yes (SK-D) | Yes, asks (MF-16) | 5 s (MF-22) |
| Barcode on a saved food | Change (MF-23) | - | Yes (MF-23) | 5 s |
| Product shared with the catalog | No; a correction is a new draft | - | No: drafts carry no account once reviewed (SC-10) | - |
| Meal plan item | Editor (MP-76) | Planner chat | Yes | One level (MP-77) |
| Whole plan | Planner chat | - | Clear plan, asks (MP-60) | No |
| Targets, glass size, details, preferences | Profile, one Save (PR-18) | Avoided foods only (MP-35) | Clear the field | Discard before Save |
| Profile photo and name | Profile (PR-15) | - | Yes | No |
| Usage history | No | - | Clear, asks (UL-05a) | No |
| Drive backups | New one at any time | - | Delete all, asks (BK-16) | No |
| Credits, vouchers, purchases | No | - | No; expiry and refunds only (24, 43) | - |
| Everything on this phone | - | - | Erase data (ST-29) | No |
| Account | No; the name and email are Google's | - | Deletion request, can be cancelled while pending (GA-L6) | While pending |

Not offered on purpose, so nobody builds it by accident: rewriting or deleting one message inside a
chat, deleting a single Claude reply, sending anything automatically when the connection returns,
and writing to Health Connect from any undo.

## Robustness

- QR-01 **A wrong or moving clock does not spoil the log.** *(Food days and entry times come from the
  phone's clock, and nothing handled a wrong one.)*
  - When the phone's date is earlier than the day this version was built, or more than 24 hours
    behind the newest entry, one message bar per app start says "Check your phone's date and
    time. New entries use it." Logging still works.
  - An entry already saved never changes its food day because the clock or time zone changed
    (DH-05). Flying west can bring the same date twice: both parts of it are one food day.
  - When the clock or zone changes while the app is open, "Today", the default chat, the
    reminder window and the automatic goal follow at once, and an open editor keeps its date.
  *(test: clock back a year, back an hour, forward a day; Mumbai to London at 01:00; a DST
  night)*
- QR-02 **A full phone fails cleanly.** *(Nothing in the app handled a full disk.)*
  - Before an import, a restore, an export or a snapshot, the app checks for free space of twice the
    expected size plus 50 MB (**Default**), and otherwise says "Not enough free space. Ahaarly
    needs about 120 MB. Free some space, then try again."
  - A photo that cannot be stored says "Couldn't save the photo. Your phone is almost full." and
    offers **Send without the photo** when there is text.
  - A food, drink or message that cannot be written stays in its editor or composer with
    "Couldn't save. Your phone is full." and is never shown as saved. Nothing goes to Health
    Connect for it.
  *(test: a full disk at each of these points; no half-written file or row; the screen keeps
  the input)*
- QR-03 **A damaged database is never thrown away.** *(Android's database helper deletes a file it
  finds damaged and starts empty
  ([SupportSQLiteOpenHelper.Callback](https://developer.android.com/reference/androidx/sqlite/db/SupportSQLiteOpenHelper.Callback)),
  and the app does not override it. A user could open Ahaarly to an empty log with no word of
  why. Confirmed on an Android 16 emulator on 2026-12-26: a halved, a one-page, a 50-byte and a
  broken-header file were each deleted and an empty log opened.)*
  - On damage, or an upgrade step that fails, the app keeps the file untouched and shows a screen
    of its own: "Ahaarly can't open its data on this phone." with **Retry**, **Restore from
    Google Drive** (when it was connected), **Restore from a file** and **Save a copy** (the damaged file,
    through the system picker, for support).
  - Restoring first moves the damaged file aside. It is kept for 30 days (**Default**) and then
    deleted. Nothing is ever deleted without one of these choices.
  - The event is counted for diagnostics by kind only (OB-07), never with contents.
  *(test: a truncated file, a failed upgrade step, and each choice; the original bytes are still
  there after each)*
- QR-04 **Typed values survive.** Turning the phone, changing the text size or theme, resizing the
  window or going to another app keeps what is typed in every editor, sheet and dialog, and the
  sheet stays open. After Android ends the app in the background, the chat draft (DC-17), the My
  Foods session (13) and a reviewed save (MF-17) come back; so do the food editor, the drink sheet
  and unsaved Profile edits (**new**). A voucher code does not. *(test: each editor through
  recreation; the three new ones through process death)*
- QR-05 **Two taps are one act.** Every button that saves, sends, buys, deletes or opens a page takes
  one tap until its result is known (LK-24, NB-07). A save that may or may not have been written
  is checked before it is offered again. This gathers rules already in LK-24, MF-17, BK-05a and
  BL-19 so a new flow does not miss them. *(test: a double tap on each primary action of a new
  flow)*
- QR-06 **Background work is small and listed.** The only background jobs are the water reminder
  check (DH-32), Drive backup (DS-07) with the job that starts it after a change, and catalog drafts
  (SC-12b), those from My Foods included.
  None holds the phone awake, needs an exact alarm or a foreground service, or runs more often
  than its spec says. A new job needs a line here. Built 2026-12-29 as a test. *(test: the scheduled jobs are exactly these)*

## Limits

- QR-07 **Every text field has a limit, and says so in time.** Typing stops at the limit; a counter
  appears for the last tenth; pasted text is cut with "Shortened to fit." Older, longer values stay
  whole until they are edited. (**Defaults**, using limits already in the code where there is one.)

  | Field | Limit |
  |---|---|
  | Chat message | 4,000 characters |
  | Planner message | 600 |
  | Food name, brand | 120 |
  | Size, drink name, chat title, unit | 80, 80, 80, 30 |
  | Other names for a saved food | 10 names of 80; on Save the rest is left out, with "Shortened to fit." |
  | Ingredients | 5,000 (AW-13) |
  | Anything else (Profile) | 300 (MP-01) |
  | A food I avoid; a plan item's portion | 40; 60 |
  | Report comment | 500 (RP-02) |
  | Amount of a food | More than 0, up to 100,000 |
  | Amount of a drink | More than 0, up to 100 L (DH-10) |

  Names keep any script, accents and symbols; line breaks and invisible control characters are
  removed. *(test: at, over and pasted over each limit; an emoji or a joined Indian letter is
  never cut in half)*

## Speed

*(The spec had one speed rule, LK-82's 5% janky frames. Google counts a cold start of 5 seconds or
more as slow, and lowers a Play listing's reach when more than 1.09% of daily users see a crash or
0.47% a freeze ([Play Console help](https://support.google.com/googleplay/android-developer/answer/9844486),
[Android vitals](https://developer.android.com/topic/performance/vitals)). The numbers below are
Ahaarly's own **Defaults** and have not been measured; QR-17's first run may move them.)*

- QR-08 **A long chat opens like a short one.** The app reads a whole conversation into memory each time
  it opens. Instead it loads the newest 40 messages and fetches 40 more as I scroll up, before I
  reach the top, without moving what I am reading. Opening at the newest message (DC-07a),
  following (CS-01) and a search jump, which loads around its hit, work as before. What is sent to
  Claude does not change (14, Request context). *(test: 2,000 messages: first load, scrolling
  back, a jump to the middle, a new reply arriving while I read old ones)*
- QR-09 **Search stays quick.** Message search reads every message on each pause in typing. It uses an
  on-device text index instead and shows results within 300 ms for 20,000 messages. It finds words
  by their beginning ("pane" finds "paneer") in Latin and Indian scripts, and still finds dates
  and titles as MN-02 says. The index is built once after the update, in the background, and is
  not in backups. *(test: word beginnings, Devanagari, a deleted chat leaves no hit)*
- QR-10 **The app is ready fast.** On the reference phone (QR-17), median of 10 starts: chat drawn with
  its newest messages within 1.5 seconds cold and 0.5 seconds warm. Nothing on the network, no
  Health Connect read, no clean-up and no job set-up runs before that first drawing; the update
  check (UP-14), account and credits refresh follow it. The release builds carry a Baseline Profile
  for start, opening a chat, sending, the proposal and its review, and tab switches
  ([Android guidance](https://developer.android.com/topic/performance/baselineprofiles/measure-baselineprofile)).
  *(test: the profile is in both release builds; nothing on the network is called before the first
  frame)*
- QR-11 **Scrolling stays smooth with a full library.** LK-82's limit of 5% janky frames also holds for
  the chat (1,000 messages with 100 photos), the Food log (60 entries), My Foods (500 foods), the
  chat menu (1,000 chats) and Last 7 days, and while a reply streams. No tap waits more than 400 ms
  for its first answer (LK-24), and no database, file or image work runs on the main thread.
  Built 2026-12-29: the check, which
  fails the emulator test when our own code reads or writes a file on the main thread; the frame
  measurements wait for QR-17. *(test: strict-mode check in debug builds)*
- QR-12 **Pictures cost what they show.** A thumbnail is decoded at the size it is drawn and kept in a
  bounded memory cache; the full photo is decoded only in the viewer. A photo is prepared for
  sending once and reused by Retry. *(test: the decoded size of a thumbnail; one encode for a send
  and its retry)*
- QR-13 **Only ask the server when something may have changed.** Switching tabs, turning the phone or
  coming back within 60 seconds (**Default**) starts no account, credits or catalog request that has
  just been answered. A refresh I ask for always runs. A failed background refresh waits longer
  each time, up to 15 minutes. *(test: requests counted over a tab tour)*
- QR-14 **Old bookkeeping does not grow for ever.** Usage rows older than 13 months (**Default**) are
  removed once a day; Usage shows 30 days at most. Food, drinks, chats and saved foods are never
  removed by age. Finished diagnostics, temporary camera files, import staging and exports in the
  cache are removed at the next start. *(test: what is and is not removed)*
- QR-15 **Tokens are part of speed.** No change here. The levers are CL-20b and CL-20c, decided after
  the [46](46-ai-cost-measurement.md) measurement (TK-Q1). CL-22..CL-26 and SK-67..SK-69 add text to
  the shared cached block, so the measurement runs after them, not before.
- QR-16 **The download stays small.** The Play download for an ordinary phone is recorded for each
  release, and a rise of more than 2 MB (**Default**) needs a reason in the release notes for the
  operator (UP-11, UP-15). Built 2026-12-29: the release run writes the size, estimated from the
  bundle, and the change since the last release in its summary; it never stops a release.
- QR-17 **Measured, then guarded.** The operator names one low-end reference phone. A benchmark on it
  records QR-08 to QR-12 before a release that touches start-up, chat, lists or images. The first
  run sets the baseline; afterwards a result more than 20% worse (**Default**) stops the release
  until it is fixed or the operator accepts it in writing. After launch, crash and freeze rates in
  Play Console are read monthly against Google's limits above. *(The first run also says whether
  the QR-10 numbers are right.)*

## Where the code and the spec already differ

Found while reading. Each is a small fix for the developer; the spec text stands.

1. The chat prompt still tells Claude to write "Hydration was not counted because no amount was
   given." DH-35a (2026-12-21) moved that note to the app, so it can appear twice. *(Fixed 2026-12-27.)*
2. The drink sheet refuses a decimal comma (DH-52); ST-20 says every amount field accepts it.
   *(Fixed 2026-12-27.)*
3. HC-15 promises **Re-save** on an entry missing from Health Connect; the app shows the words and
   no action (HC-21).
4. DESIGN.md says sync recovery sits beside the status; the Food log has it in the entry menu
   (FL-21). *(Fixed 2026-12-27.)*
5. `app/build.gradle.kts` cites UP-10 for the APK's CPU libraries; that rule is now UP-15.
   *(Fixed 2026-12-27.)*

## Suggested build order

Each slice is one feature round (developer, then tester). Preview first where the interface
changes (LK-25).

1. **Never lose data:** QR-03, QR-02, BK-30, then FL-19, MF-22 and DH-51 on the shared message bar
   (UC-23, UC-24).
2. **Everything can be reached and corrected:** TS-06, MN-05, FL-20..FL-22, CF-15..CF-16, FU-07, FR-07,
   MF-23, SK-67..SK-69, and the five fixes above.
3. **Every window size:** NV-17, because Android already applies it to the installed app.
4. **Before strangers arrive (open beta, M10c):** CL-22..CL-26, CG-29, SEC-14..SEC-18, SEC-20, SEC-21,
   GA-13, ST-29.
5. **One look and feel:** UC-25..UC-33, LK-103..LK-110.
6. **Speed:** QR-17's first measurement, then QR-08..QR-12.
7. **Nice to have:** DC-19, NV-18, BK-29, ST-28, DC-18, MF-20..MF-21, CF-17..CF-18, QR-13..QR-14.

## Terms and architecture impact

- **Terms (TM-01, TM-04):** no requirement in this round collects new data, adds a third party or
  changes what the user agrees to, so none is a material change on its own. At TM-05, for the
  release that ships each: the Privacy Policy's list of choices may name deleting a photo, erasing
  the phone, signing out everywhere and the spreadsheet; what a chat lookup can send includes the
  day's drinks (SK-67); and the Terms must not suggest that Ahaarly watches for emergencies or
  distress (CL-22).
- **Architecture (ARCH-01):** no diagram changes with this spec commit. With the build: DC-19 adds a
  way in from other apps (platform diagram, trust boundary); QR-09 adds an on-device index beside
  Room; QR-03 adds a kept copy of the database. The rest stays inside existing parts.
