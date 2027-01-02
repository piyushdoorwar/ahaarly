# 14 Chat interaction

Status: Approved (FU-03 and FU-08..FU-13 change as a reply, with QE-08, approved 2027-01-02 (operator's request), built 2027-01-02, phone check pending; MN-05 open a day and TS-06 strip opens the log approved 2026-12-25, built in native and preview 2026-12-27 (device acceptance pending); FU-07 and FR-07 edit and send again built 2026-12-29, phone check pending; OC-08..09 added and built 2026-12-21 in the app and preview, device acceptance pending: a drink linked to an earlier food gets its own "Added to hydration" row and no saved turn renders blank; TS-03, FU-06 and the drink-row date rule added 2026-12-18 and built in native and preview (unit tests passed, device acceptance pending); proposal/review row date/time removed in native and preview, targeted tests passed; editors and chat timestamps retain date/time; CI/device acceptance pending; MN-01..03, OC-01..07 and TS-01..02 implemented; TS-05 (no targets in the totals strip, even macro columns at large text, protein green, carbs blue, fat orange) built in native and preview on 2026-12-20 (JVM and preview tests passed; device acceptance pending).
latest totals regression CI and device visual/accessibility acceptance pending; CS-01 food-chat follow-newest implemented (CI/device/browser acceptance pending); LK-24/26 food review preparation and dismissal feedback implemented; LK-27 rename blank-title, Send report and composer Send reasons implemented (CI/device acceptance pending))

These requirements apply to the food-logging chat and the temporary My Foods chat
unless a requirement names one of them. They govern chat behavior when they overlap
[02 Data model](02-data-model.md), [05 Day chat](05-day-chat.md),
[06 Claude integration](06-claude.md), [07 Confirmation](07-confirmation.md),
and [09 Backup](09-backup.md). ([08 Memory](08-memory.md) is folded into 13, 14 and 15.)

## Conversations and dates

- Opening the app fresh lands on today's chat. The app reopens the same default chat
  on the same food day and offers a fresh chat on the next one, from 00:00 (NC-01). Show a
  short prompt in a fresh daily chat so the change is clear. Today's chat is in the history all
  day, also while empty; an earlier day's stays once I have sent or added something (NC-02, built
  2027-01-02, phone check pending; it joined only after my first message).
- The header shows what the open chat is: "Today" with the date for today's default
  chat, the date (such as `Thu, 3 Dec`) for an earlier day's default chat, and the chat
  title for a chat I started manually. Reopening a default chat from history keeps it
  tied to its day. The totals strip under the header shows the logged totals for the
  open default chat's day (NC-16) and is hidden in a manually started chat, so **New chat**
  opens clean. The **Food log** (header plate icon, FL-01) has totals for any day.
- EC-01 **Starters.** A daily chat with no messages shows up to three tappable starters
  under the empty-conversation prompt, built on the phone from my own data with no Claude
  call, using the QE-04 example builder: a My Food I often log at this time of day with
  its usual amount ("2 roti"), a glass of water at my glass size, and "What did I eat
  yesterday?" when yesterday has entries. A new user without data gets fixed examples
  ("250 ml water", "2 roti and dal for lunch", "Lunch 600 kcal"). Use the last
  30 food days of confirmed local entries (including sync failures), match by saved
  food ID, rank by frequency in the current local meal-time band and choose the most
  frequent recorded amount/unit (latest breaks ties). Only suggest text that resolves
  unambiguously to that saved food. Yesterday uses the current food day, not the
  open chat's date. Water uses the configured glass volume. *(test)*
- EC-02 Tapping a starter puts its text in the composer and focuses it; it never sends,
  so I can change the amount first. Starters hide once the chat has a message or the
  composer has text. Without a key, only starters the rules can read (QE-01) are shown.
  Center the equal-width starter stack below the prompt (maximum 372dp), and center its labels (LK-08). *(test)*
- A conversation can continue across dates, with
  a date divider above the first message of each new food day. A day change while I
  am in a conversation keeps that conversation and its draft open; NC-04 ([49](49-midnight-chat.md)) says
  when an idle day chat gives way to today's.
- **New chat** opens a blank conversation on demand. I can reopen and continue a
  previous chat, including a previous day's default chat. Starting a new chat preserves
  the existing food logs, saved foods, and reviews associated with earlier conversations.
- Food entries carry their own date and time. A new food gets the open chat's day
  ([49](49-midnight-chat.md) NC-06; today in a chat started with New chat) unless I specify a date or the
  current exchange establishes one. The
  food day is the calendar day (DC-03). Relative dates such as “yesterday”
  use the time I sent the message, so a retry across midnight keeps its meaning.
  Follow-up questions and answers keep the date of the food being discussed.
- “I had this yesterday” can create a proposal dated yesterday in the current
  chat using the text or photo already shared. Different entries in a proposal can
  have different dates. Proposal cards and the final review omit repeated food
  dates and times; tapping an item opens its editor, where its exact date and time
  remain visible and editable before saving. A drink row on a proposal card shows only
  its name and amount ("Water · 250 mL"); it adds the date ("250 mL · Tue 15 Dec") only
  when the drink's date differs from the open chat's food day, or from today in a
  conversation with no fixed day (added 2026-12-18; observed: a water card showed
  "2026-12-18" on today's chat until it was accepted). Terms impact: none. The chat header identifies the open
  food day and chat messages retain their sent times. When the date matters and
  remains unclear, ask me to clarify it.
- Migrate each existing dated thread into that day's default chat. Preserve message,
  attachment, nutrition entry, Health Connect, and proposal identifiers and the
  original sent times. A date divider is derived from message time.

## Chat menu, history, and search

- Center the Ahaarly wordmark in the chat header. **Menu** is on the left and the
  credits ring on the right ([16 Profile and navigation](16-profile-and-navigation.md),
  NV-03, NV-12). Menu opens the chat drawer from the left with **Search chats**, **New
  chat** and the list of all conversations, starting with the most recently used (NV-04).
  Selecting a chat opens it and lets me continue it. The Food log and My Foods are bottom
  tabs (NV-05), not chat header icons ([26 Food log](26-food-log.md), FL-01 superseded).
  The three-dot menu and the drawer's footer are removed (NV-03, PR-02 to PR-04
  superseded), and the drawer has no Dashboard row (NV-04).
- Use a consistent icon for each menu action. A default
  daily chat has a calendar icon showing its day of the month, such as `6`. A chat I
  started manually has a chat icon. Show each chat's creation date in the list so
  the month and year are available alongside the title. The icon number is the date.
- MN-01 **The day number sits inside the calendar, clear of its top bar.** The number is
  centred in the calendar glyph's body (the area under its top bar), not in the whole
  glyph, so it sits a little lower than the glyph's centre. There is at least 2dp of clear
  space between the top of the digits and the top bar, and between the digits and the
  bottom edge, for one and two digits at the default and largest font sizes. The number is
  measured without font padding so the text box does not push it up or down.
  The calendar number is an icon annotation fitted using measured ink bounds at
  the fixed icon size; the adjacent full date label follows system font scaling.
  *(Device acceptance: verify days 1, 9, 10 and 31 at default and largest font size.)*
- MN-02 **Search in the chat menu.** **Search chats** is a single text field in the
  menu, with a search icon and a clear action when it contains text. Opening or
  reopening the drawer never focuses the editable search field or opens the soft
  keyboard, including when the composer was previously focused. Search starts
  editing only when I explicitly tap or activate Search chats with keyboard or
  accessibility controls. Closing the drawer ends search editing and dismisses
  the keyboard; reopening it leaves search inactive, even if a query is retained.
  Clearing an inactive search must not open the keyboard. The chat list filters
  as I type and shows all conversations again when I clear the field.
  *(acceptance: open the drawer by button or swipe with the keyboard hidden or
  visible; the drawer opens with the keyboard closed. Activate Search, type,
  close by Back/scrim/swipe or selecting a chat, and reopen; the keyboard stays
  closed until Search is activated again.)*
  Match chat titles, the dates shown on chat rows, and saved message text on the
  device. A full date can use a month name or abbreviation, ISO year-month-day
  (`2026-12-10`), or numeric day/month/year (`10/12/2026`). A daily chat matches
  its food day, and a manually started chat matches its creation date. A matching
  title or date opens the chat. A matching message shows its chat title and an
  excerpt and opens the chat at that message. *(test: a full date selects exactly
  its day and includes both daily and manually started chats shown on that date)*
- MN-04 **Pinned drawer controls and aligned history.** The Ahaarly heading,
  Search chats, New chat and Chats label stay fixed above the independently scrollable
  chat history (including matching message results). Since NV-04 (2026-12-17) the drawer
  has no Dashboard row and no profile/settings footer. History uses natural scrolling without a visible scrollbar (LK-41); the preview hides scrollbar chrome without disabling scroll. The history viewport takes the remaining height, including when search
  opens the keyboard. Centre all leading glyphs in a 40dp slot with a 12dp label gap;
  use the same search geometry before and after activation. Search has a filled resting
  surface, no resting border and a 2dp accent focus outline. New chat is borderless like
  Dashboard (LK-05). *(Acceptance: scroll a long history and search results in both
  directions; header/footer positions remain unchanged; verify icon and text alignment
  in both search states, light/dark and at enlarged text sizes.)*
- MN-05 **Any past day can be opened** (approved 2026-12-25, built 2026-12-27). The "Chats" label row of
  the chat menu ends with a 48dp calendar button (`calendar`), "Open a day". It opens the date
  picker (LK-99, no day after today). Choosing a day closes the menu and opens that day's
  default chat, or an empty one that joins the history once I send or log something. *(Why: a
  day with no chat could not be opened at all, so a forgotten meal from two weeks ago had no
  place to go.)* The Food log still has no date control of its own (FL-02): a day is reached
  through its chat, and from there through TS-06. *(test: a day with a chat opens it; a day
  without one opens an empty chat that is not in history until used; tomorrow is not offered)*
- Give each chat a short title based on what it is about after enough context is
  available. Use **New chat** while there is too little context. As a conversation
  develops, the app may refine the automatic title. **Rename** lets me set the title
  myself, and a custom title takes precedence over later automatic suggestions.
- Tapping the chat row opens the conversation. Long-press, right-click, or a keyboard
  context-menu action opens the row's actions, including **Rename**. Each row shows its
  accessible three-dot action at all times, with **Rename** and **Delete chat**
  ([30](30-app-look.md) LK-102, 2026-12-23; this replaced the hover-only action). Closing the rename alert returns to the same drawer and scroll position.
- Claude writes the automatic title: a 2 to 5 word phrase about the chat (such as
  "Millet bowl lunch" or "Weekend snacks"), not a copy of my first message. The app asks
  after the first completed reply and once more after the third, using the fast model tier (MR-02)
  at effort `low` with no tools and the visible text of recent messages. The title is
  plain text with no quotes, trailing punctuation, or emoji, at most 40 characters.
  Until Claude answers, or if the call fails, the chat keeps its current title.
  *(test: title clean-up)*
- The **Rename** dialog has a **Suggest a title** icon (sparkle) that asks Claude for a
  title from the whole chat and puts it in the field for me to edit or save. It shows
  progress while waiting and a short error if the call fails. Saving makes it a custom
  title.
- MN-03 **Reliable chat rename (LK-19).** Suggesting a title and saving a title are
  mutually exclusive. While suggesting, show progress and prevent edits or Save until
  the suggestion resolves; Cancel may close the dialog without applying it. On Save,
  show Saving immediately, prevent edits, duplicate Save and dismissal until the
  local database update completes. Close only after one conversation is updated.
  On failure or missing conversation, retain the entered title and show a retryable
  inline error. A rename trims the title and limits it to 80 characters as before.
  *(test: rename state transitions, normalization, missing row, persistence error)*
  LK-27 slice: a blank title keeps Save disabled with "Enter a title." beside it, read as
  Save's state description and marking the field; a suggestion or save in progress shows its
  own progress instead. The preview gates Save the same way and keeps the 80-character limit.

## Request context

- Send up to 12 preceding exchanges from the active conversation with the new turn. Keep recent
  exchanges together, including any follow-up answers, relevant active attachments,
  and related tool calls and results. The full conversation stays available on the
  device for scrolling and reopening. New chats begin with a fresh conversation
  context and can use My Foods.
- Supply the current local date and time as turn context plus the food day where
  needed. Only send other dates' entries when I ask about them or the active task
  needs them. Preserve completed content blocks that are still used for replay.
- Keep the stable My Foods context cacheable across turns and across new chats as
  described in [13 My Foods](13-my-foods.md#use-a-food-in-chat). Ask for context when a
  reference cannot be resolved from the active conversation. Daily log totals and any
  summary work continue to group entries by food day.

## Streaming replies

- After I send a message, immediately show an animated activity indicator and text
  such as “Working on your request…” where the reply will appear. Transition to the
  streamed reply as visible text arrives, or show the active app operation while it
  runs. Use a specific status when the app knows the operation, such as “Updating
  Health Connect…” after I confirm. Keep long replies readable as they stream and
  respect my scroll position when I scroll up.
- Show a nutrition proposal or execute an app action only after its complete payload
  arrives, passes validation, and the assistant turn finishes successfully. Save a
  completed assistant turn and its proposal together, once. Preserve the original API
  content blocks for replay and capture final token usage.
- If a stream is interrupted, show an inline error with Retry on the same turn. Retry
  uses the original message and attachments. Only completed replies enter history
  for subsequent requests. A retry can produce one completed reply for the turn.

- CS-01 **Follow the newest reply in food-logging chat.** After sending a new message
  or explicitly retrying, follow the active turn through its pending status, streamed
  text and validated result. Reveal the bottom of the completed reply, including the
  Review and save action, choices or inline retry, even when a card arrives after the
  message or is taller than the viewport. Use a smooth, interruptible scroll when
  motion is allowed, otherwise settle without animation. Track follow intent rather
  than testing whether the list is still at the bottom after content expands.
  Scrolling toward history pauses following immediately; scrolling back to the end
  or explicitly activating the floating **Jump to latest message** control resumes it.
  Use a horizontally centered circular down-arrow overlay at the bottom of the chat
  viewport, 8dp/px above the fixed suggestion/composer area, with a 48dp/px touch
  target, theme-aware surface and outline, and accessible name "Jump to latest message".
  Reserve no layout row or extra list padding for it. Show it only when following is
  paused, the chat has content below the viewport and the chat surface is active;
  hide it at the end, during active follow and behind overlays. Keep it above the
  suggestion, composer and keyboard as their heights change. Activating it resumes
  the existing interruptible smooth follow (instant with reduced motion). A search jump takes precedence and
  preserves the historical anchor. Do not scroll behind a drawer or modal, steal
  keyboard/accessibility focus, switch chats, replay old turns on reopening, or change
  the review/confirmation contract. For a tall reply, reveal its action end rather
  than forcing its whole card into the viewport. Keep the composer visible. Preview
  uses the same follow/pause policy. My Foods chat remains under its existing follow
  behavior in this slice. *(tests: follow intent, new send, history pause/resume,
  late/tall result; device/browser acceptance: slow/quick reply, long card, choice,
  error, scroll up during response, search jump, reduced motion, keyboard.)*

## Stopping a reply

- SR-01 While a reply is running (streaming, lookups, corrections), the composer's
  **Send** becomes **Stop** (the `stop` symbol, same place and size, labelled "Stop reply"
  for TalkBack). It is not offered once I confirm a review: a Health Connect write runs to
  the end. *(test)*
- SR-02 Stop cancels the request at once. Text already shown stays, muted, under a
  **Stopped** label; no proposal, choice card or app action from that turn is shown or run,
  since those need a completed turn (Streaming replies). Lookups already done are
  read-only, so nothing needs undoing.
  Stopped text is local display-only, attached to the unanswered turn; remove it
  on successful Retry or Discard. Stop is offered after the user turn is durable
  and until the final proposal commit begins. *(test)*
- SR-03 A stopped turn is handled like an interrupted one (FR-04 to FR-06): my message
  keeps Retry and Discard, the stopped text is never sent to Claude, and the composer is
  free at once. Usage rows for calls that completed before Stop stay (UL-01). *(test)*

## Fixing a message I sent (FU-07, FR-07, approved 2026-12-25, built 2026-12-29)

A sent message is never rewritten: Claude's stored turns are append-only (CL-09) and the log
may already rest on it. What I can do is send a corrected one without typing it again.

- FU-07 **Edit and send again.** The long-press sheet of my own messages gains **Edit and send
  again**, after Copy and Share. It puts the message's text, and its photos if the phone still
  keeps them, in the composer and focuses it; nothing is sent until I tap **Send**, and it goes
  as a new message. The old message and its reply stay. If the composer already holds a draft,
  the app asks **Replace your draft?** with **Keep draft** and **Replace**. It is off while a
  reply runs. *(test: text and kept photos are staged; the stored turn is unchanged; a draft is
  never lost without the question)*
- FR-07 **Edit a message that failed or was stopped.** Beside **Retry** and **Discard**, a
  failed or stopped message has **Edit**. It moves the text and photos to the composer with the
  same draft question. The unanswered message is removed when the corrected one is sent, not
  before, so leaving the app in between loses nothing. If I empty the composer instead, the
  link is dropped: what I type next is a new message and the old one stays. Both rules hold in
  the food chat and the My Foods chat. *(test)*
- Terms impact: none. Architecture impact (ARCH-01): none.

## Failed replies

Observed on v0.5.5 (2026-12-08): after "Key rejected, check Settings", I fixed the key, but
the day's chat stayed blocked. These requirements cover that case and every other failed
Claude call in either chat.

- FR-01 A failed reply never blocks the chat. Whatever the failure (key rejected, rate
  limit, overloaded, server error, no connection, interrupted stream, request rejected),
  the message I sent stays in place with an inline error and Retry, and the composer stays
  usable, on this food day and every other.
- FR-02 Retry after fixing the cause works at once. After I change the key in Settings,
  Retry on the failed message (or my next message) uses the new key; I never wait for the
  next food day or restart the app. A key error offers **Open Settings** beside Retry.
- FR-03 I can discard a failed message instead of retrying it. Discarding removes it and
  its attachments from the chat and from what is sent to Claude.
- FR-04 The error says what to do, using the OB-06a reason: `auth` asks me to check the
  key; `rate_limited`, `overloaded` and `server_error` say to retry in a moment;
  `network` says to check the connection; `interrupted` offers Retry; request problems
  (`grammar_too_large`, `prompt_too_long`, `invalid_tool_schema`, `invalid_request`,
  `model_not_found`) say it is an app problem that Diagnostics can report, add the CL-12
  detail line until the app restarts, and still allow Retry and discard. Only the reason
  code is stored.
- FR-05 A failed message and its error survive leaving the chat and restarting the app,
  so I can still retry or discard it later. *(test)*
- FR-06 While a request is running, only that attempt holds the composer. After an app restart,
  an unanswered turn with no recorded error is shown as interrupted. Unanswered turns
  are omitted from Claude's history until successfully retried. Retry keeps the original
  message ID, send time, food-day context and retained photos. If later exchanges already
  completed, a successful retry brings the original message and its reply to the end of
  the conversation, using the latest completed context. If another exchange completes
  while the attempt is in flight, the saved message's tool results are rebuilt for the
  message it now follows (06 CL-08a). Each failed attempt remains
  attached to its original message until a retry succeeds or the user discards it.

## Markdown, copy, and timestamps

- Render Markdown in assistant replies as formatted chat content. At minimum,
  support paragraphs, headings, bold, italic, lists, blockquotes, tables, links,
  and code formatting. Render available Markdown while a reply streams and apply the
  full formatting when it completes. Save the source so reopening a conversation
  or restarting the app displays the same formatting.
- User messages and completed assistant replies with text have a **Copy** action.
  It copies the readable text to the system clipboard. A nutrition proposal can also
  be copied as a readable text summary. Messages show no action buttons: a long press
  on a message opens a bottom sheet with **Copy** and **Share** (the Android share sheet
  with the same readable text). A single tap does nothing.
- Claude's replies and proposal cards also have **Report** in that sheet (RP-01).
- A message with photos and no text sends only the photos (and any app context) to
  Claude; the app never sends an empty text block.
- Both chats show each message's timestamp, including for photo messages, using the
  device's local time format. A retry preserves the original send time.

## Outcomes in the chat

Everything the app has done in a turn (logged food, logged a drink, edited or removed an
entry, saved to My Foods, an app action) shows the same way, so the thread reads as
messages and receipts instead of a mix of plain lines and boxes. *(Observed: "Logged 1
item", a drink line and the Save to My Foods question each had their own spacing and only
one had a border.)*

- OC-01 **One outcome card per turn.** All outcomes of one assistant turn sit in one card
  under Claude's text: `surface`, 1dp `border`, 16dp radius, 12dp vertical and 16dp
  horizontal padding. Claude's text, if any, stays plain above it (DESIGN.md assistant
  message). A turn with no outcome has no card. A saved proposal's collapsed state
  (FU-02) is this card; what tapping it does is unchanged.
- OC-02 **One row per outcome, one shape for every row.** A row has:
  - a 20dp leading icon in `accent`: the meal's icon (IC-04) for logged food, `water_drop`
    for a drink, `bookmark` for My Foods, `edit` for an edit, `delete` for a removal;
  - a title in `titleSmall` `ink` saying what happened ("Logged to Snack", "Added to
    hydration", "Saved to My Foods", "Updated Lunch", "Removed from Lunch"), with the kcal at
    the trailing edge in `labelLarge` `ink` for food (tabular figures, ND-01);
  - under it, in `bodyMedium` `body`, one line per item: name and amount ("Protein Chaach,
    Fresh Pudina Masala Buttermilk · 250 mL"), up to two lines each, with the item's kcal
    trailing in `muted` only when the row has more than one item.
  Rows are 12dp apart with a 1dp `border` divider between them, inset to start after the
  icon. Text starts at one edge in every row.
- OC-03 **A drink linked to a logged food is not its own row.** It shows as one more line
  under that food's item, in `labelMedium` `muted`: "250 mL counted as fluid" (DH). The line
  appears only when a stored, logged drink row is linked to that food in this turn; it is
  never inferred from the portion unit. A drink linked to a food from an earlier turn, or
  that is unlinked, is its own row (OC-08).
- OC-04 **Health Connect status once per card.** The card ends with one status line in
  `labelMedium` with its IC-05 glyph, after a 1dp `border` divider: "Saving to Health
  Connect" (running), "In Health Connect" (done, `muted`), or "Not in Health Connect" with
  the reason and a **Retry** text button (failed, `warning`). If only some rows failed,
  those rows carry the failed line themselves and the foot speaks for the rest. Rows that
  never go to Health Connect (My Foods) add nothing to the foot; a card with only such rows
  has no foot. Rows never repeat "Synced to Health Connect" under each item.
  Packaged-food outcomes (PK-08..10, PK-18) use the same card: a bookmark row
  names the product and its save state, with catalog status as secondary text.
  View, Undo, Update saved food and Save to My Foods remain available for their
  respective states. A skipped or undone save has no success row. A still-valid
  catalog contribution may have its own status row. A shown saved-food snapshot
  uses an unbordered bookmark row inside the card, with its stored nutrition
  values; its Log a portion and Edit actions sit beneath the card (FU-02).
- OC-05 **An offer is a row with buttons, then becomes an outcome.** The Save to My Foods
  offer (MF-11) is a row in the same card, with the `bookmark` icon, the title "Save to My
  Foods?" and the item name under it, and **Save** and **Not now** as chips (FU-01) under
  the row. It is never a separate bordered box. After Save it becomes the row "Saved to My
  Foods" with the done glyph; after **Not now** the row is removed. The card's follow-up
  buttons (FU-02) sit under the card, not inside it.
- OC-06 **Spacing and time.** Within a turn, Claude's text, the card and its follow-up
  buttons are 8dp apart. Turns are 24dp apart. Each turn's time sits under its last block
  in `labelSmall` `muted`: left-aligned for Claude's turn, right-aligned under my
  message, never above the turn. *(Observed: Claude's time sits above the reply while
  mine sits below my message.)*
- OC-07 The card's text is one TalkBack node per row ("Logged to Snack, Protein Chaach,
  250 millilitres, 109 kilocalories"), followed by the status line. The icons are
  decorative. *(test: one card holds every outcome of a turn, with one row per outcome and
  a linked drink folded into its food)*
- OC-08 **A drink added to an earlier food, or on its own, is its own row (2026-12-21).**
  *(Observed: the user typed "250 ml Zero Sparkling Yuzu Orange", then "This should count
  in hydration as well"; Claude linked a drink to the earlier Food log entry (DH-13), the
  user accepted the review, hydration was right, and the chat turn showed only a timestamp.)*
  When an accepted drink is not folded under a food saved or edited in the same turn
  (OC-03), the card gets a row in the OC-02 shape:
  - icon `water_drop`; title **Added to hydration** in `titleSmall` `ink`;
  - one item line in `bodyMedium` `body`: the drink name and volume ("Zero Sparkling Yuzu
    Orange · 250 mL"), up to two lines;
  - when the drink is linked to a food entry, a second line in `labelMedium` `muted`:
    "Linked to Food log: Zero Sparkling Yuzu Orange, Other, 14:12" (food name, meal, the
    entry's time; time omitted if the entry's day is not the drink's day, then the date);
  - an edited drink says **Updated drink** and a removed one **Removed from hydration**
    (volume only removed from a linked food: "Removed from hydration. The Food log entry
    stays");
  - the foot is the OC-04 status line for the drink's Health Connect state: once per card,
    "Saving to Health Connect", "In Health Connect", or "Not in Health Connect" with the
    reason and **Retry**; with hydration sync off the foot is omitted (the drink is local
    only, DH-16), never "In Health Connect".
  The row's TalkBack text reads "Added to hydration, Zero Sparkling Yuzu Orange, 250
  millilitres, linked to Food log entry Zero Sparkling Yuzu Orange". *(test)*
- OC-09 **No turn that changed something renders blank.** Every assistant turn in which the
  user accepted a review, or the app wrote, edited or removed anything (food entry, drink,
  My Foods item, preference, action), shows at least one OC-02 row for it, whatever the
  kind or the combination (food plus drink in any turns, drink only, linked-drink edit,
  removal). A kind the card builder does not recognise shows a generic row, title **Saved**,
  icon `check`, with the item name, never an empty card and never only a timestamp. The
  collapsed and expanded forms of a saved proposal (FU-02) keep this rule after an app
  restart, because the rows are rebuilt from stored rows, not from the live proposal.
  *(test: OC-08, OC-09: a drink linked to an earlier turn's food yields an "Added to
  hydration" row with name, volume, the food it links to and the OC-04 foot; a drink-only
  turn, an edit and a removal each yield a row; the same drink with a food in the same turn
  yields one folded line (OC-03) and no extra row; an unrecognised outcome yields a
  generic row; no turn with a stored outcome produces zero rows.)*
- OC-08, OC-09 Terms impact: none; they only show what was already saved. Architecture
  impact (ARCH-01): none (UI only).

## Totals strip

- TS-01 **The strip under the header reads as one quiet panel.** It sits on `background`
  with a 1dp `border` line under it and 12dp vertical, 20dp horizontal padding, in the
  same centred 640dp column as the chat. From the left:
  - **Energy**: the kcal figure in `titleMedium` `ink` with "kcal" in `labelMedium`
    `muted` beside it. With a calorie target set (spec 17), "of 2,000" follows in `muted`.
  - **Protein, Carbs, Fat**: three equal columns, each with an 8dp dot in its fixed series
    colour (`series3` protein, `series1` carbs, `series2` fat, as DESIGN.md and TS-05), the label in
    `labelSmall` `muted`, and the value in `labelLarge` `ink` below.
  - Under all four, a 4dp segmented bar with full radius showing the share of energy from
    protein, carbs and fat (4, 4 and 9 kcal per gram) in the same three colours with 2dp
    gaps. With nothing logged the bar is a plain `border` track.
  Figures use ND-01 formatting and tabular numbers. The colours are only on the dots and
  the bar, never on the text, so every figure still reads at full contrast; the bar is
  decorative to TalkBack, which reads the four figures.
- TS-02 The strip stays as tall as now or shorter: the bar replaces no line of text and
  adds at most 8dp. It is hidden in a manually started chat, as now.
- TS-03 **Four matching columns.** Added 2026-12-18; replaces the Energy part of TS-01.
  *(Observed: the kcal figure, "kcal" and "of 2,000" ran into the Protein column on a 360dp
  phone, and the first column sat lower than the three macro columns.)* Energy is a
  column like the other three, a little wider (1.4 to 1 for each macro), and all four are
  top-aligned with the same two lines:
  - the label in `labelSmall` `muted`: "Calories" with no dot, then "Protein", "Carbs" and
    "Fat" with their series dots as in TS-01;
  - the value in `labelLarge` `ink` with tabular numbers: "1,240" for energy, "52 g" for a
    macro. With a calorie target set, " / 2,000" follows the energy figure in `labelSmall`
    `muted` on the same baseline.
  Nothing in the row wraps or is cut at the default text size on a 360dp screen; at large
  text the row scrolls sideways (NV-09). TalkBack reads "Calories 1,240 of 2,000 kcal"
  and each macro as "Protein 52 grams". Colours, the bar and the panel are as in TS-01.
  *(test)*
- TS-04 **Terms impact: none.** Layout only; the figures are the same.
- TS-05 **No targets in the strip; protein, carbs and fat are one even group.** Added
  2026-12-20; replaces the target part of TS-01 and TS-03 and adds to NV-09.
  - *(The Dashboard already shows calories and protein against their targets (spec 17); the
    split of energy between protein, carbs and fat appears only here, so the strip keeps
    that and drops the duplicate.)* The Energy column shows the kcal figure alone, with no
    " / 2,000" whether or not a target is set, and no column shows a target. The four
    columns, the 4, 4 and 9 kcal per gram segmented bar and the empty `border` track stay as
    in TS-01 and TS-03. TalkBack reads "Calories 1,240" and each macro as "Protein 52 grams".
  - **Even spacing at every text size.** *(Observed on a phone with enlarged text: the row
    scrolls, each column took only the width of its own label, and the gaps between Protein,
    Carbs and Fat differed.)* Protein, Carbs and Fat are always three columns of equal
    width, so the dots, labels and figures sit at equal steps. When the row scrolls at large
    text (NV-09), all three take the width of the widest of them.
  - **Fill the width, scroll only on overflow (added 2026-12-22).** *(Observed on a phone with
    text only a little above default: the strip went left-packed, with the figures bunched at
    the left and the right half empty, although everything fitted.)* The row always spans the
    full width, with the four columns spread across it as in TS-03, at every text size. It
    scrolls sideways only when the figures do not fit that width, never because the text scale
    is above 1.0. When it scrolls, the three macro columns still share the width of the widest
    (above). "Large text" in TS-03 and NV-09 means that overflow case, not a fixed scale.
    **Terms impact: none. Architecture impact: none.** *(test)*
  - **Colours (changed 2026-12-20):** protein is green (`series3`), carbs blue (`series1`) and
    fat orange (`series2`) in the dots and the bar, here and wherever protein, carbs and fat
    share a split (spec 13 saved-food page, spec 17 Dashboard protein bar). *(Why: protein is
    the macro to look for and fat the one to watch; green and orange carry that, and blue keeps
    carbs clear of both.)*
  - **Terms impact: none.** **Architecture impact: none.** *(test)*

- TS-06 **The strip opens the day's log** (approved 2026-12-25, built 2026-12-27). Tapping the totals
  strip opens the Food log of that chat's day as a step (NV-05): the header names the day and
  Back returns to the same chat, scroll position and draft. The strip looks the same, answers
  a press like a row (LK-64) and TalkBack adds "Open food log for Tue 8 Dec". *(Why: since the
  bottom tabs, the tab always opens today and nothing in a past day's chat led to its log.)*
  *(test: a past day's strip opens that day; Back keeps the draft)* Terms and architecture
  impact: none.

## Mic dictation

- Add a **Dictate** microphone button beside **Send** on the composer row in the food-logging chat and
  the temporary My Foods chat. I can tap to speak and see a listening state with
  **Stop** and **Cancel**. Put the transcript in the existing editable draft so I
  can check quantities, units, and food names before tapping **Send**. Keep any
  text or photos already in the draft. The listening state and any dictation error
  show on a line above the composer row.
- Start listening after I tap the mic and grant permission when requested. End the
  session when I stop or cancel, leave the composer, or the speech service finishes.
  Cancel and recognition errors preserve the original draft. Show a concise error
  and keep typing available when microphone access or recognition is unavailable.
- Use [Android speech recognition](https://developer.android.com/reference/android/speech/SpeechRecognizer),
  preferring on-device recognition where available for the language being dictated.
  When on-device recognition is unavailable, offer the device's Android speech
  service if available. Explain before starting that the service may process the
  audio online and let me choose whether to continue.
  Ahaarly puts the transcript in the draft and sends it as ordinary message text when
  I tap **Send**. Dictation audio stays out of Ahaarly's saved messages and backups.

## In-app actions from chat

The assistant can request these specific app actions. The app resolves identifiers
and dates against its current data, asks for a choice when several items match,
and reports the result it actually reached. Actions use the existing app screens and
review steps.

| Request | Behavior |
|---|---|
| “Show me yesterday” | Show yesterday's logged entries using the calendar day (DC-03). The current conversation stays active. |
| “Log this for yesterday” | Show the usual editable nutrition proposal in the current chat with yesterday as the food date. Confirm it through the normal logging review. |
| “Actually it was 2 rotis” or “Move that chai to yesterday” | Show the proposal card in edit mode: an **Editing** strip and the logged values beside the new ones. Saving through the review updates the same entry in the log and in Health Connect, never a second copy ([22](22-assistant-skills.md), SK-50 to SK-58). |
| “Remove this from Health Connect” | Show a confirmation modal with the identified Ahaarly entry, its date, and where it will be removed. The existing review removes it from Health Connect and the day log after I confirm. |
| “Copy this” or “Give me today's totals to copy” | Copy the clearly identified message, entry, or totals as readable text when requested. Show what was copied and offer the result in chat when requested. |
| “Open the dashboard” or “Scan a barcode” | Open the named screen (dashboard, food log, My Foods, barcode scanner, drinks, Settings, Profile) without a confirmation. Back returns to the same chat and draft (SK-21, SK-22). |
| “Add this to My Foods” | Open the temporary My Foods AI session seeded with the item. Claude drafts one reference portion with scaled nutrients (spec 13, MF-12 to MF-15). I review and save it there. A **Save to My Foods** suggestion starts the same session. |

App actions have a validated target and execute at most once for a completed turn.
A target that cannot be validated goes back to Claude as an error so it asks me, and the
app never adds its own question to Claude's reply ([22 Assistant skills](22-assistant-skills.md),
SK-04 to SK-06). When the answer is one of a few known options, Claude asks with a
tappable choice card instead of a typed question (SK-40 to SK-46).
Dismiss a confirmation modal to return to the conversation. Show the resulting state
after an approved action succeeds or fails. The ordinary message actions and reviews
are available alongside the chat shortcuts.

## Follow-up buttons on cards

Claude chooses what to ask (SK-J); the app chooses the buttons under its own cards. The
labels and what they do are fixed app strings, never written by Claude.

- FU-01 A card shows at most three follow-up buttons in the Chip style (DESIGN.md), under
  its content. They are disabled while a reply runs or a review is open, and are not in
  the long-press sheet, which keeps Copy, Share and Report.
- FU-02 The buttons per card:

  | Card | Buttons |
  |---|---|
  | Saved proposal (collapsed, "Logged 3 items") | **Change...**, **Log again**, **Save to My Foods** (one item not from My Foods only) |
  | Day log card (SK-H) | **Change...** on a row, **Log again** on a row |
  | My Food card (SK-K) | **Log a portion**, **Edit** |

- FU-03 **Change...** never sends. It attaches the card's logged food entries to the composer as
  a strip (FU-08), focuses the composer and opens the keyboard. It writes nothing in the text
  field and leaves any draft text and photos as they are. I type what to change; Claude then
  edits that entry by SK-L, however old the card is and whatever was logged since (SK-70). On a
  day log card it attaches that row only. A card with only drinks has no **Change...**.
  (Revised 2027-01-02; it used to put "Change the <item name>: " and the entry's ID in the
  text.) *(test)*
- FU-04 **Log again** makes a new proposal card from the saved values with no Claude
  call, dated now on the open chat's food day, marked **Copied from Tue 8 Dec**. It goes
  through the usual review (CF-11) and its CL-08 result is sent with my next message like
  any other card. Copy the current logged rows by ID, including their linked fluid,
  into fresh proposal IDs; never copy sync IDs or edit targets. A copied food with no linked
  fluid, whose saved food now counts in hydration, gets one by DH-38. If an original is no
  longer logged, ask the user to choose again. For an older open food day the
  time is the meal's usual time, or 12:00 (DC-13, NC-08; it was the current clock time until
  2027-01-02). *(test)*
- FU-04a Display copied provenance with a 14dp copy icon and muted labelMedium text,
  not an assistant body paragraph. Explicit Discard records user_discarded on the
  copied proposal message in the same transaction as removing proposed food/drink rows.
  Keep provenance and a muted close icon with **Discarded · Not logged** in history.
  Confirmed copies keep the normal receipt. Legacy copies with no surviving rows
  and no explicit resolution show **No active copy** rather than guessing they were
  discarded (they may have been logged and later removed). No change to the original log.
- FU-06 **The time shares the button row.** Added 2026-12-18. When a Claude turn ends with
  the follow-up buttons of its outcome card (FU-02, the saved proposal row), the turn's
  sent time sits at the start of that row, before **Change...**, in `labelSmall` `muted`,
  centred on the buttons, and the separate time line under the turn is not shown. When
  the buttons wrap, the time stays at the start of the first line. A turn without those
  buttons keeps its own time line (timestamps above). The time reads the same as before.
  Terms impact: none. *(test)*
- FU-05 **Log a portion** puts "1 <portion> <name>" in the composer for me to adjust and
  send; with that text, a key is not needed (QE-01). **Edit** opens the My Food editor
  (spec 13). **Save to My Foods** is the existing suggestion (spec 13, MF-12).

### Change as a reply (FU-03, FU-08..FU-13, approved 2027-01-02, operator's request, built, phone check pending)

**Change...** works like replying to a message in a chat app: what I am changing sits above the
words I type, by name. The app knows which entry it is; I never see an ID. This is the food chat
only: the My Foods and Meal plan chats have no **Change...** and do not change.

- FU-08 **The strip.** One line at the top of the composer panel, above photos and text: the edit
  (pencil) icon, the title, and a 48dp close button. No ID, amount, kcal or date.
  - Title: one entry shows its name ("Logged items" if it has none); several show the first name and the count ("Roti and 2
    more"). It never wraps; a long title ends with an ellipsis. Drinks on the card are not
    attached or counted.
  - While it is there the empty composer's hint is **What should change?**.
  - Tapping **Change...** on another card replaces the strip and keeps my text and photos. On the
    same card it changes nothing but focus. There is one strip at a time.
  - Close removes only the strip. Text and photos stay, and the message is an ordinary one again.
  - **Log a portion** (FU-05) removes the strip, since it starts a new entry. Dictation, photos,
    a shared item (DC-19), and answering a choice card leave it alone.
  - The strip itself is not tappable. It appears and leaves with no motion of its own (LK-110).
  *(test: title for one, two and four entries and for one food with a drink; replace, same card,
  close, Log a portion; text and photos kept)*
- FU-09 **Sending it.** **Send** needs text or a photo; with the strip alone the composer shows the
  mic, as when empty. On **Send** the strip leaves the composer with the text, and my next message
  has none.
  - My sent message shows the same one-line title with the pencil above my words, from the moment
    it is sent. It is not tappable and keeps the name it was sent with.
  - **Copy**, **Share** and chat search use only my words. A message with a photo and no words
    shows the title and the photo.
  - The stored user turn holds one app-written text block, apart from my words, marked as data:
    for each attached entry its ID, name, amount, unit, meal, date, time, every stored nutrient
    and its linked fluid, as logged at the moment of sending. The message's own text is only my
    words. The app reads the title back from that block and never from text I typed.
  - The block tells Claude: these are the logged entries the user chose to change; correct them
    with `replaces_entry_id`. With several, change the ones the words name; a change that fits all
    ("it was yesterday", "make it lunch") applies to all; otherwise ask which with `ask_choice`.
  *(test: strip alone does not enable Send; the block's IDs and values; message text has no ID;
  Copy, Share and search; a typed copy of the block's wording shows no title; the block survives
  backup and restore)*
- FU-10 **The entry is gone.** If every attached entry has left the log before I send (removed here
  or in the Food log, including while Undo is still offered), **Send** is off and a line under
  the strip says "Mysore pak is no longer in your log. Remove it to send this as a new
  message." (several: "These items are no longer in your log. Remove them to send this as a new
  message."). Send reads that line as its state. Text and photos stay. Undo brings the strip back
  to normal. If only some are gone, they are left out and the title follows. An entry edited or
  moved to another day stays attached, with its current name and values. Tapping **Change...** on a
  card attaches only its entries still logged, and does nothing if none is. *(test: one, all and
  some gone, undone, edited, moved)*
- FU-11 **Retry and edit.**
  - **Retry** of a failed or stopped message sends the same entries, with their values as logged
    at the retry. If all of them are gone, Retry does not send and shows the FU-10 reason as
    "Mysore pak is no longer in your log." with **Edit** and **Discard**. The sent title keeps the
    name it was sent with (FU-09), also when the entry was renamed or some are gone.
  - **Edit** (FR-07) and **Edit and send again** (FU-07) bring the strip back with the words for
    the entries still logged, without a strip if none is, and replace any strip in the composer.
    **Replace your draft?** is asked only for text or photos, not for a strip alone.
  *(test)*
- FU-12 **Messages from before this change.** Messages sent with "Selected entry reference(s):"
  followed by entry IDs show no ID. The app hides that part, and the "Change the <name>: " or
  "Change " before my words, for display only, and shows the title as in FU-09: the name, or
  "Logged items" when the text has none. **Copy**, **Share** and **Edit and send again** use the
  cleaned words; a search excerpt hides only the reference part. The stored turn is not changed
  (CL-09). An unsent draft in that form becomes a strip and my words when it is loaded. Only that
  exact reference wording (at the start or after a blank line) followed by valid IDs separated by
  ", " is matched, with or without the "Change" start, which I may have rewritten; two of them in
  one message (**Change...** tapped on two cards) are both hidden. Words typed after the IDs are
  kept, and any other text shows as typed. **Retry** of such a message sends it as it was stored. *(test: one ID, several, words after the IDs, no words, a rewritten start,
  two references, a near miss, an old draft)*
- FU-13 **Access, size and looks.** TalkBack announces "Changing Mysore pak" on attach and reads the
  strip the same way; the close button is "Remove Mysore pak from this message"; the sent message
  reads "Change to Mysore pak", then my words. At 200% text the title stays on one line and the
  close button keeps 48dp. Colours are `ui/theme` tokens in light and dark (DESIGN.md, Attached
  entry). The app and the UI preview behave the same. *(test: labels; device check: TalkBack, 200%
  text, both themes, keyboard)*
- FU-03, FU-08..FU-13 defaults (the operator can overrule any): the titles and wording above,
  several entries attached together, keeping text when switching cards, a blocked Send for a
  removed entry, and a sent title that is not tappable.
- FU-03, FU-08..FU-13 Terms impact: Terms of Service, none. Privacy Policy, "Sent to Anthropic"
  gains one sentence in the same release: when I tap Change on a card, the logged entries I chose
  are sent with my message. Food log entries already go to Claude, but the policy names only
  lookups, and an old card can hold an old entry. No new party, permission or stored data.
  Architecture impact (ARCH-01): none; same services, stores and request path, no schema change.

## Reporting AI replies (PL-Q6)

Google Play requires apps with AI-generated content to let users report offensive content
from inside the app, and the developer to act on reports.

- RP-01 Every Claude reply and proposal card has **Report** in its long-press sheet. Quick
  entries (QE-05), **Log again** copies (FU-04) and Ahaarly's own help replies (QE-04) do
  not, since no AI wrote them.
- RP-02 **Report** opens a sheet with one reason (Offensive or harmful, Unsafe health
  advice, Wrong or misleading, Other), an optional comment of up to 500 characters, and a
  preview of exactly what will be sent. Nothing is sent until **Send report**. *(test)*
  LK-27 slice: while Send report is off, the line above it says why ("Choose a reason to
  send this report." or that the report is too long or contains credentials), from the
  same gate that enables it, and Send report reads that line as its state. The preview has
  no report sheet, so this slice is Android-only.
- RP-03 The report holds: the reported reply's text (and a proposal card's readable
  summary), the reason, the comment, the model that wrote it (MR-08), the prompt version (CL-18),
  and the app version.
  It never holds my other messages, photos, food logs, or the API key. It goes to
  `POST /api/v1/reports` with my session (GA-03), rate-limited per account (`429`).
  Offline, the sheet says so and keeps the report to send when online. The user retries
  explicitly; the sheet never sends in the background. Use a random report ID (not a
  chat or message ID) to make retries idempotent. Older replies without model/version
  metadata show unknown; never substitute the current model or prompt version. *(test)*
- RP-04 After sending, the reported reply is collapsed for me behind "You reported this
  reply", with **Show** to expand it. The stored turn is unchanged (append-only) and still
  replayed to Claude as before. *(test)*
- RP-05 Reports appear in a **Reports** queue in `/admin`, behind the same allowlist and
  write rules as the catalog review (SC-11, SC-12). Actions: mark reviewed, with a note;
  every action goes to the audit log. The reporter's account ID is kept until review,
  used only for the rate limit and blocking abuse, never shown, and removed at review, as
  for catalog drafts (SC-10). Reports are deleted 180 days after review. Patterns from
  reports feed prompt and skill fixes (spec 22). *(test)*
- RP-06 The privacy policy (RL-16) says that a report sends the reported reply and the
  reason to Ahaarly, only when I tap **Send report**. Before submitting to Play, re-read
  the current AI-generated content policy and record the check in `decisions.md`.

## Learning from chat outcomes (planned)

RSI-01..06 ([spec 33](33-ai-continuous-improvement.md)) extends FR/SK/OC/RP: measure typed failure/recovery and terminal outcomes with OB-07-safe events, not content. Preserve draft/known answers, ask only for gaps, respect Stop/confirmation, reconcile uncertain writes. Explicit reports retain RP-02 preview/consent and restricted queue; only sanitized operator-reviewed reproductions reach shared learning. No extra AI call on successful turns.

## Logging without AI

Simple entries do not need Claude. The app reads them with fixed rules, with or without
an API key, so a user without a key can still log by chat and a user with a key gets an
instant, free answer for plain entries (HA-10).

- QE-01 **What the rules read.** A message is a quick entry when the whole of it is one or
  more of these, joined by commas, "and" or new lines:
  - **A drink with a volume:** "250 ml water", "1 L water", "1 glass water", "my bottle".
    Plain water becomes a hydration-only row (DH-12). A glass uses a **Glass size** in
    Settings (default 250 mL); **my bottle** and half a bottle use the bottle preset
    (DH-10). Any other drink is read only when it matches a My Foods item (below), since
    the rules cannot know its nutrients.
  - **Stated numbers:** "lunch 600 kcal", "dinner 550 cal, 30 g protein, 60 g carbs". The
    entry carries exactly the stated values, is named after the meal word or the text
    ("Lunch"), and its meal type comes from the meal word. Calories are required; other
    nutrients are optional, use `NutrientCatalog` keys, and pass its range checks.
  - **A saved food with an amount:** "2 roti", "1 bowl dal", "half plate poha", when the
    name or an alias matches exactly one My Foods item (the existing `SavedFoodSelection`
    matching) and the amount is a number with that item's portion or a unit it can scale
    to (MF-14).
  - **A meal word or time**, optional on any of the above: "breakfast 2 roti", "at 9 pm
    250 ml water". Without one, the time is now on today's chat, or as DH-10 for an
    earlier day. *(test)*
- QE-02 **Vocabulary.** The words the rules understand live in one pure-Kotlin catalog in
  `core/` (`QuickEntryVocabulary`), never scattered in code: units and their spellings
  (ml, mL, millilitre, l, litre, liter, glass, cup, bottle, kcal, cal, calories, g, gram),
  number words and fractions (one, two, half, quarter, 1/2, ½, dedh, dhai), meal words
  (breakfast, lunch, dinner, snack, nashta, khana), drink words (water, pani, paani), and
  filler words that are ignored, including leading command verbs ("I had", "drank", "ate",
  "just", "add", "log", "please add", "i just had"; QE-02a). My Foods names and
  aliases extend it per user. Unit tests cover each entry. Adding a word is a change to
  the catalog and its tests only. *(test)*
- QE-02a **Command verbs are fillers.** "add 250 ml water" and "log 2 roti" are the commonest
  ways to type a plain entry; before this change the leading verb made the rules decline the
  whole message and a full Claude call (about 20,000 input tokens on a long chat, measured
  2026-12-17) answered it. The ignored leading words are "add", "log", "had", "drink",
  "please add", "please log", "i have had", "i just had", "i just drank" and "i just ate",
  stripped like the existing fillers and repeatable ("please add 250 ml water"). Only
  leading words are added; everything after them still has to satisfy QE-01 and QE-03, so
  nothing new is guessed and "add some water" or "add rajma chawal" still go to Claude.
  Terms impact: none (fewer AI calls, no new data flow). *(test)*
- QE-03 **All or nothing.** If any part of the message is not understood, the rules log
  nothing from it. With a key, the message goes to Claude as usual. Without a key, the app
  answers in the chat (QE-04). The rules never guess: an ambiguous food name (more than
  one My Foods match), a missing amount, or a volume out of range is not a quick entry.
  *(test)*
- QE-04 **Help reply without a key.** When a message is not understood, the app replies
  in the chat as Ahaarly, not as Claude: it says that without an AI key it understands
  simple entries only, lists what it did read if anything, and gives three examples built
  from the user's own data where possible (a My Foods item, their glass size, a meal word).
  The reply ends with **Set up AI**. The message stays in the chat and can be edited and
  sent again. These replies are local only and never sent to Claude later. *(test)*
- QE-05 **Review as usual.** A quick entry opens the same proposal card and review table
  as a Claude proposal (CF-11), marked **Read without AI**. Nothing reaches Health Connect
  without confirmation. Corrections ("actually 3") are not understood by the rules; the
  user edits the card instead, or Claude handles them when a key exists. The local
  proposal uses the existing review persistence and tool-result representation, but
  does not make an API call or write Usage. Unstated required legacy macro columns
  remain zero with a visible note that they were not supplied. Local help exchanges
  are excluded from AI replay and title input. *(test)*
- QE-06 **One-time note.** The first time a user without a key opens a chat, a single note
  explains: without an AI key, Ahaarly understands simple entries like "250 ml water",
  "lunch 600 kcal" or "2 roti" from My Foods; photos, descriptions and questions need AI.
  It links to **Set up AI** and is recorded in `seenNotices` (GA-02).
- QE-07 **Out of reach without AI:** meal photos, label photos the rules cannot read
  ([28 Label reading](28-label-reading.md), LR-09), free descriptions ("rajma
  chawal at a wedding"), corrections, questions, day summaries and the profile summary.
  The camera action says that meal photos need AI and that labels may be read without
  it, instead of failing after the photo is taken.
- QE-08 **A message with an attached entry is never a quick entry** (approved and built
  2027-01-02). With a strip (FU-08), "2 roti" means "make it 2 roti", so the message goes to Claude:
  the rules do not read it, and a label photo with it makes no local proposal or label editor
  (spec 28). The several-products check on photos (RSI-06) still runs. Signed out, it is not sent,
  the usual sign-in line shows, and text, photos and strip stay. Closing the strip makes the
  message eligible again. Terms impact: none. *(test: "2 roti" with and without a strip, a label
  photo, signed out)*

## Release checks

- Without a key, send "250 ml water", "lunch 600 kcal", "2 roti" (with roti in My Foods),
  "breakfast 2 roti and 1 glass water", and "rajma chawal at a wedding". Check the four
  proposal cards marked **Read without AI**, and the help reply with examples and
  **Set up AI** for the last. With a key, send "250 ml water" and check in Usage that no
  Claude call was made (QE-01..QE-07).

- Upgrade a database containing existing threads, photos, and Health Connect entries.
  Verify history search, continuing an old chat, today's default chat at midnight (NC-01, NC-04),
  and a mixed-date proposal in the same conversation.
- Check a long streamed Markdown reply and a connection interruption. Retry the same
  turn and verify one completed reply, preserved formatting after reopen, and copy.
- Try microphone permission grants and denial, cancelling dictation, and failure of
  the speech service. Confirm that typed content and photo attachments survive.
- Dismiss and then approve a My Foods or delete confirmation. Check the reported
  outcome against the library and Health Connect after approval.

TS-01/02 acceptance: `DayNutritionSummaryTest` covers the shared totals, 4/4/9
macro-energy split and empty track. DayScreen gates the strip to daily chats.
Verify strip height, label wrapping and alignment on narrow screens and at enlarged
font sizes before marking visual acceptance complete.

## Interaction polish integration (planned)

Apply LK-20..25 (spec 30) to composer Send/Stop/mic, chat menu/search, streaming/step disclosures, outcome cards and retry. Keep the composer, controls and list anchors stable; acknowledge Send/Stop within 400 ms; preserve drafts on errors, keep the drawer search opt-in (MN-03), suppress background animation when the menu/sheet opens, and return focus logically without reopening the keyboard. Keep primary actions distinct from rare actions. Distinguish saved locally, syncing, failed and synced. Preview rapid taps, streaming, cancellation, failure/retry and reduced motion. Existing chat and confirmation contracts remain authoritative.

Button microinteractions (LK-26..32): explicit message/proposal/totals copy uses short truthful “Copied” status or scoped fallback after the existing long-press menu closes; do not add permanent action buttons or confuse clipboard copy with FU copied-food provenance. Send/Stop/mic/follow-up disabled states expose actionable reasons when not obvious; preserve draft and stable composer. Validation/errors stay readable with no routine shake or extra celebration.

LK-26 implementation slice: direct message Copy closes only after successful OS clipboard write (Android minSdk 34 uses native confirmation); failure remains in the sheet. Explicit AI copy action reserves the row as copying before writing, then transitions to confirmed or copy_failed only after the attempt; explicit retry is available after a known failure, never automatic. An interrupted copying state is unconfirmed and never auto-replayed. Preview copy feedback lasts 1.5 seconds, reports failure without marking Copied, and guards overlapping action copies. CI/device acceptance pending.

LK-27 composer Send slice: food chat and My Foods share a blocker for an unavailable Send while an action is pending or dictation is active; the same gate enables the button and supplies visible, accessible text. Preserve the mic when empty, Stop during a stoppable reply, typed drafts and attachments. The preview explains its existing disabled Send and shares the gate with dispatch; dictation remains a modal sample. Unit and preview regressions added; CI, device/browser accessibility and timing acceptance pending. Terms: no change.

LK-27 / DC-09 attachment capacity slice: the shared composer and attachment sheet explain the four-photo limit, keep the food-chat barcode route available, and clear the reason after a photo is removed. My Foods keeps its existing photo-only route. Preview mirrors capacity and guards attachment intake. Unit and preview regressions added; CI/device/browser acceptance pending. Terms: no change.

DC-10 / LK-24/26/27 camera slice: the shared chat camera reports initialization, gates capture, retains the existing draft on failure and names Retry capture; barcode shares initialization feedback. Synthetic preview supports delayed capture, scoped failure/retry and dismissal without adding a photo. CI/device/browser acceptance pending. Terms: no change.

LK-24/26 food review action slice: Save/Review and Not now on chat-generated food offers identify the pending lookup or dismissal on the initiating card, guard repeat activation, and retain retryable errors. A multi-target review keeps its chooser on read failure; the existing review/editor and removal confirmation remain authoritative. Dismissal reports only the stored transition. Preview simulates scoped local delay/failure, with no real writes. Regression tests added; CI/device/browser acceptance pending. Terms and architecture: no change.
