# 49 The chat at midnight

Status: Approved 2027-01-02 (operator), with NC-18..NC-20 and the sentences marked "gap review",
added and approved the same day. Built 2027-01-02 on Android and in the UI preview, phone check
pending; the live Claude check (CL-05f) passed 2027-01-02 for v0.34.0. Sentences marked "build gap" were added while building,
on 2027-01-02; each is a **Default** the operator can overrule.

At 00:05 on 2027-01-02 the operator found the app still on the previous day's chat, with "Today",
the new date and empty totals above yesterday's messages. That was DC-03a working as written. The
operator wants a new chat at midnight, and the open chat to decide which day food goes to.

This replaces DC-03a ([05](05-day-chat.md)) and changes the dating rule in
[14](14-chat-interaction.md) "Conversations and dates" and SK-09 ([22](22-assistant-skills.md)).

Words used here: **today** is the phone's local calendar date now (DC-03). A **day chat** is the
default chat of one date. A **past chat** is a day chat dated before today. A **started chat** is
one opened with New chat; it has no day.

## A new chat at midnight

- NC-01 The current chat is today's day chat from 00:00. The 04:00 rule for the chat is removed.
  *(test: 23:59, 00:00, 00:05, 03:59)*
- NC-02 **Today's chat is there all day, even when empty** (operator, 2027-01-02). From 00:00 it is
  in the chat menu, first in the list and marked "Today", and I can leave it for another chat and
  come back to it. This changes spec 14, which adds a day chat to history only once used.
  - Once I send or add something, it stays in the history for good.
  - If I do neither, it is gone when the next day starts: that day shows only its own empty chat.
  - Text or photos not yet sent, or an attached entry (DC-20; build gap), keep the chat in the history until I send or clear them
    (**Default**, so a draft is never lost from view).
  - A day on which I never open the app leaves no chat.
  - Build gap: an older day whose chat holds only such a draft has a row under today's, titled with
    its date and "Not sent yet", with no Rename or Delete. Once used, today's row keeps its own
    title, with "Today" and the date under it, and stays first.

  The operator's example: the app is closed at 23:55 on 2 Jan and opened at 00:03. It shows an
  empty chat for 3 Jan, which stays all of 3 Jan. If nothing is sent, 4 Jan shows its own chat and
  there is none for 3 Jan. *(test: that example; the menu from another chat; a draft left unsent)*
- NC-03 **Opening the app** from closed lands on today's chat.
- NC-04 **Coming back, or left open across midnight**, on the old day chat: the app moves to
  today's chat, unless a reply is running, a sheet or editor is open, dictation is recording, there is an unsent
  draft (text, photos or an attached entry, DC-20; gap review), or
  I have sent or added something in this chat since midnight (**Default**: the chat I am using is
  not pulled away, and a review card that arrives after midnight stays in view). A held move
  happens once the reply, sheet or draft is gone, if nothing was sent or added. A chat I opened
  myself is never left. The next time I come back to the app after it has been in the background,
  a past chat I was only holding because I had used it gives way to today's. Build gap: "sent or
  added" also counts Retry, saving a card and a drink; the sheets include the attachment menu and an
  enlarged photo; "in the background" means the app left the screen, not a permission or share
  window over it. *(test: each case, app in front and resumed)*
- NC-05 Shortcuts, reminder taps, sharing into Ahaarly, adding from the Meal plan and the Food
  log's Log again always use today's chat, even when a past chat is held open. A drink logged from
  the Dashboard goes to the chat of the drink's own date (spec 17, unchanged; gap review). *(test: each at
  00:05)*

## Which day food goes to

- NC-06 **The open chat decides.** Food or drink with no date of its own is filed on the day
  chat's date, whether typed, dictated, sent as a photo or added on the phone (Select food, quick
  entry, barcode, label, water, Log again on a card). In a started chat it is filed today. This
  holds for every past chat, including one opened with Open a day. *(test: each way in, today's,
  yesterday's, an older and a started chat)*
- NC-07 **My words win.** A stated date, "yesterday", "today", "just now" or "this morning" is
  counted from the moment I sent the message, not from the chat's date. In yesterday's chat,
  "I just had milk" at 00:05 is today's; "milk" alone is yesterday's. Build gap: quick entry on the
  phone reads "just had", "just ate" and "just drank" the same way. *(test and live scenario)*
- NC-08 **Time of day** follows DC-13: a stated time is that clock time on the chosen date. With
  none, a past date gets the meal's usual time, or 12:00 when the meal is unknown. So a stated
  "dal at 23:30" sent at 00:10 in yesterday's chat is yesterday 23:30 with no question; in today's
  chat it is still to come and Claude asks which day. Build gap: **Log again** in a past chat
  follows this rule too; FU-04 used the current clock time, so a dinner copied at 00:05 would read
  00:05. *(test)*
- NC-09 No entry is ever filed after today. If the chat's date is after today (travel west, or a
  corrected clock), undated food is filed today and the app treats today's chat as current. Build
  gap: that chat shows the note of NC-14 with today's date, since its header shows another one.
  *(test)*
- NC-10 **What Claude is told.** The turn's `Food day` is the day of NC-06; `local time` stays the
  real send date and time. A null `food_date` means that food day. A date up to today is valid,
  also when later than the food day (amends SK-09), so "add this to today" works from a past
  chat, for food, drinks and edits. *(test: a past chat accepts today and rejects tomorrow; live
  check CL-05f, since the instructions change)*
- NC-11 **Questions and edits** with no date are about the chat's day: "what is my total" in
  yesterday's chat answers for yesterday, and "the dal was half" changes that day's dal.
  "Today" in my words means today. A Change or delete on a card still acts on the entry the card
  names, whatever its date. *(test and live scenario)*
- NC-12 A message keeps its day once sent: a reply that arrives after midnight, and Retry on any
  later day, use the chat's day (in a started chat, the day of the first send; gap review) and
  resolve words from the first send time. Edit and send again
  counts words from the new send. *(test: sent 23:59, answered 00:01; Retry next day)*
- NC-13 A review card keeps the dates it was made with; saving it after midnight moves nothing.
  *(test)*

## Telling me where it goes

- NC-14 **The past-chat note.** A past chat shows one line above the composer, "Adding to Thu,
  31 Dec", with a **Go to today** button. Today's chat and started chats show nothing. It appears
  at 00:00 on a chat held open (NC-04), stays with the keyboard open, cannot be dismissed, and is
  read out by TalkBack when it appears. Sending is never blocked or confirmed. *(test: note shown
  by chat kind; 200% text; light and dark)*
- NC-15 **Go to today** opens today's chat. Unsent text and photos come with me when today's draft
  is empty, so that a message typed across midnight can go to the new day; otherwise each chat
  keeps its own draft. A draft with an attached Change entry stays where it is, and so does one that
  corrects an unanswered message of that chat (FR-07; build gap). *(test)*
- NC-16 A past chat's header and totals show its own date (spec 14, unchanged), and update when
  food is added to it. Date dividers still show when a message was sent, so a past chat can hold a
  divider later than its date; the note says where the food goes.
- NC-17 **An unsaved card left behind.** When yesterday's chat holds a review card I neither saved
  nor discarded, today's empty chat shows one line, "Thu, 31 Dec has food not saved", which opens
  that card. It goes once the card is saved or discarded, or today's chat is used, and does not
  appear for older days (**Default**). It covers drink cards too (gap review). With several such
  cards it opens the newest. The card's review opens with it; a Select food card is its own review
  (CF-20), so the chat only scrolls to it (build gap). *(test)*

## Found in the gap review (2027-01-02, approved)

- NC-18 **Today's empty chat holds nothing yet.** Its row in the menu shows "Today" and the date,
  with no Rename or Delete. Nothing is stored for it, so backups, Drive sync and search are
  unchanged. Deleting today's chat after it was used leaves a new empty one in its place
  (**Default**). *(test: the row's actions; delete today's chat; a backup holds no empty chat)*
- NC-19 **A screen already open keeps its date.** Select food, a scan, a label or drink editor
  opened before midnight and saved after it files on the date it showed, and the card lands in the
  chat it was opened from, with NC-14's note (**Default**). Build gap: a drink saved with no time of
  its own gets the time its editor was opened, and the Dashboard's Add drink sheet keeps its date in
  the same way. *(test: open at 23:59, save at 00:01, each editor)*
- NC-20 **A new day's chat starts without yesterday's conversation.** "One more of the same" at
  00:05 in today's chat cannot see yesterday's messages; Claude looks in the food log (spec 15) or
  asks. This is the cost of starting at midnight instead of 04:00, and is accepted
  (**Default**). *(live scenario)*

## Unchanged

- DC-03: every day, total, goal, reminder, export and Health Connect time is midnight to midnight.
- DC-03b: filing earlier late-night entries, and reading old backups, still uses 04:00. The
  constant it shares with the chat rule must stay for this. *(test: existing DC-03b tests pass)*
- Existing chats keep their dates and messages; nothing is migrated.
- Terms impact: none; no new data leaves the phone and entries are still reviewed before saving.
  Architecture impact (ARCH-01): none.
- The UI preview shows NC-14 and NC-17.
