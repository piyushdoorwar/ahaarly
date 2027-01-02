# 37 UI conventions

Status: Approved 2026-12-17 (UC-23..24 message bar and ask-or-undo rule built 2026-12-26 in the app and preview, phone and TalkBack check pending; UC-25..33 built 2026-12-29, phone check pending; UC-34..38 built 2026-12-30, phone check pending; UC-01..08 implemented on `main` for the Android app, the UI
preview and `/admin`; CI pending; device and live browser acceptance pending)

Short, shared rules for every screen in the Android app ([30](30-app-look.md),
[DESIGN.md](../DESIGN.md)) and the operator console ([29](29-site-refresh.md) WS-07/WS-14).
They came out of a UI pass on 2026-12-17 that found the same small gaps in several places:
a refresh button inside a card, a one-time code with no copy action, an account menu hidden
behind page content, navigation icons missing from the sprite and tables boxed twice. A new
screen follows these rules; where an older requirement disagrees, this spec wins and the
older one is edited to match.

Terms impact: none. These are layout and interaction rules; no data flow, AI output or
third-party service changes.

[48 Design consistency](48-design-consistency.md) adds rules on alignment, headers, buttons, the
delete icon, loading, errors and spacing (DX-01..DX-09).

## Page actions

- UC-01 **Page-level actions live in the header.** Refresh, add, settings and the overflow
  menu are trailing icon buttons in the page's band or top bar: 48dp touch targets in the
  app (36px, 44px on touch, in `/admin`), each with an accessible label and a tooltip in the
  app. They are never a text button inside a card. A **Retry** that answers a specific
  failure stays next to that failure's message, since it belongs to the message, not the
  page. While the page is refreshing, its refresh icon stays in its slot and spins (static
  glyph when motion is off) with a "Refreshing ..." label for TalkBack; the page adds no
  loading text that moves content (LK-19a, HA-70c). *(test: Credits shows a "Refresh credits"
  header icon and no Refresh text button)*
- UC-02 **One primary button style.** The app's primary actions use the shared
  `PrimaryButton` (48dp minimum height, `primary` fill, `surfaceRaised`/`muted` when
  disabled), never a bare Material `Button` with its own colours or height. `/admin` keeps
  at most one `.primary` per section (WS-07).

## Codes and references

- UC-03 **A code the user must keep or pass on has a Copy button.** It sits next to the
  value, which stays selectable text. The button reports "Copied" only after the clipboard
  write succeeds; when the clipboard is unavailable or the write fails it says so and asks
  the user to select the value. Nothing is copied automatically and nothing reads the
  clipboard. This covers the catalog barcode (WS-10), the one-time voucher code on the
  admin's "Voucher created" page (HA-61) and the account deletion reference on the app's
  sign-in gate. Private identifiers that are not meant to be passed on, such as account IDs,
  get no Copy button (WS-10).

## Menus

- UC-04 **Menus open above everything and say who is signed in.** The admin account menu
  (WS-07) is drawn above page content, sticky receipts, action bars and fields. It opens
  with "Signed in as" on its own line and the full email below it (the menu is wide enough,
  280px, for a normal address on one line), then "Back to site" and "Sign out" stacked
  under a full-width divider line (never a dot). The avatar lines up with the page title in the header band. Outside click and
  Escape close it (Escape returns focus to the avatar); items are at least 40px (44px on
  touch).

## Tables

- UC-05 **Admin tables have one frame and read cleanly.**
  - A table inside a panel has no second border or radius of its own; a table that stands
    alone keeps its card frame (WS-11, no nested borders).
  - Columns of numbers (credits, counts, tokens, costs) are right-aligned with tabular
    figures, header included.
  - Short values (dates, codes, counts, status) stay on one line; free text (reasons,
    notes, sources) wraps instead of widening the table.
  - A row header cell (`th scope="row"`, such as the day in a daily table) looks like a
    body cell in `ink`, not like the column head.
  - Status is a badge (WS-07 tones), not plain text.
  - A row action that needs a short field (a revocation reason) is one compact line: the
    field and a small button side by side, the field labelled for assistive technology.

## Icons

- UC-06 **Every navigation destination has its own icon, and every icon exists.** No two
  admin sidebar items share a glyph, and every icon a page references is in the served
  sprite and its manifest (IC-01 names from Material Symbols, pinned revision). Overview
  `dashboard`, Product catalog `inventory_2`, Review queue `fact_check`, Catalog demand
  `barcode_scanner`, AI check settings `key`, AI reply reports `report`, AI learning
  `school`, Hosted AI overview `analytics`, Hosted AI users `group`, Vouchers
  `confirmation_number`, Hosted AI settings `settings`, Account deletions `delete`, Copy
  `content_copy`. *(test: every `admin-icons.svg#name` on the admin pages is in the
  manifest and the sprite)*

## Applying the rules

- UC-07 **The preview follows the same rules.** `ui-preview/` shows the Credits refresh
  icon in the header and nothing in the card, as the app does (LK-25 parity).
- UC-08 **New screens are checked against this list** before they are built: header
  actions, primary button, copy for codes, menu layering, table frame and alignment, and
  icons present.
- UC-09 **The app and the site speak of "AI" and "credits", not "hosted AI".** "Hosted AI"
  is an internal name for the server-side proxy (spec 24, GitHub, `/admin`, the operator
  checklist). Screens, notes and buttons in the Android app, the UI preview and the
  marketing pages do not use it, and do not explain where credentials live when no screen
  asks for it (for example, the backup notes must not mention AI credentials at all).
  The Terms of Service and the privacy policy may name the service where the law or
  accuracy needs it. *(test: a unit test scans app and preview string literals for
  "hosted ai", case-insensitively, with the Terms and privacy pages excluded)*
- UC-10 **A release is never hidden by a cached admin page.** Cloudflare and the browser keep
  `.css`, `.js` and `.svg` files for hours, so the admin pages link their stylesheet,
  script and icon sprite with a `?v=` stamp taken from the served file's modified time. A
  new release changes the stamp, so the edge fetches the new file at once. *(test: the admin
  pages reference each of the three assets with a `v` value)*

## Interaction guidance (UC-11..UC-21, approved 2026-12-17)

From a review of a "10 design tips for better UI/UX" video the owner shared. Each tip was
checked against the app; this records what applies and what changed. They apply to the
Android app, the UI preview, the site and `/admin` wherever the thing exists.

- UC-11 **The main action stays in one place.** A page or flow has one primary action, pinned
  in the footer above the tab bar (PR-14, MP-60, the review save), at the same width and
  position on every step, so it does not jump when the content above it changes. Nothing else
  on the page looks like it.
- UC-12 **Labels sit with the field, always.** Every input has a visible label that stays
  while the field is empty or filled; a placeholder is only an example or "Optional", never the
  label. The shared outlined field with its label meets this; a field with only a placeholder
  does not.
- UC-13 **An error says what to do.** One short sentence that names the problem and the fix,
  next to the field, with the input kept: "Enter calories between 500 and 10000", "Check your
  connection, then retry". Never "Something went wrong", "Invalid" or a code alone. A
  failure that blocks only part of the app says what still works.
- UC-14 **Back and tabs keep my place.** Returning to a page by back or by a tab restores its
  scroll position, selected day or segment, expanded sections and unsaved draft (NV-14, NB-07).
- UC-15 **Multi-step flows show progress.** A flow of two or more steps shows "Step n of m"
  in its header; a long operation shows determinate progress when the amount is known (Backup
  already does). No current flow has more than one step; this governs new ones.
- UC-16 **Selected is obvious without colour.** A selected chip or option shows a check mark
  and a filled border as well as the tint, and TalkBack reads it as selected. Every chip in the
  app goes through one shared chip so it cannot be missed. *(test: every `FilterChip` call in
  the app is the shared chip)*
- UC-17 **Destructive actions stand apart.** They are never beside the primary action, use the
  `danger` colour as a text action, sit in their own section or after a gap (Account management,
  Clear plan), and a one-way action names what it removes in its confirmation.
- UC-18 **Empty states teach.** An empty page says what belongs there and offers the next
  step, not "No data". Copy: saved foods "No saved foods yet. Tap + to add one."; drinks "No
  drinks logged. Tap + to add one."; a food log day "Nothing logged. Tell the chat
  what you ate."; usage "No AI requests yet. They appear here after you
  chat." *(test: those strings are the ones shown)*
- UC-19 **A disabled button says why.** A disabled primary action shows the unmet condition
  beside or under it (LK-27, PR-14, MP-65), read with the button. The one exception is a form
  with no changes, which stays quiet (PR-14).
- UC-20 **Reading text stays between 45 and 75 characters a line.** Page content is capped at
  `ScreenContentWidth` in the app, and prose on the site, Terms and Privacy pages at about 70
  characters (`72ch`); long free text in `/admin` wraps instead of widening a table (UC-05).
- UC-21 **Terms impact: none.** Layout, copy and navigation only. *(Checked and already met:
  UC-11 on Profile and the meal plan, UC-12 labels, UC-17 in Settings and `/admin`, whose
  deletions already use a separate confirm page, and UC-19 Save reasons.)*


- UC-22 **Copy diet: a screen explains only what the user needs to decide** (approved 2026-12-20,
  built in the preview and Android on 2026-12-20). The operator found small messages in onboarding and Settings that repeat the
  Terms, narrate the next step or restate what a system dialog already says. The rule: no
  sentence that repeats Terms or Privacy text, narrates a process ("Next: ..."), restates a
  system dialog, or duplicates another line on the same screen; a hint is one sentence.
  **Exempt, and kept:** safety and health disclaimers (allergy note, "no badge does not mean
  low or safe", "Estimates, not medical advice." under AI estimates, ST/FI label notes), the
  Health Connect to Anthropic note, the Settings sharing subtitle (PK-19, now the only
  sharing disclosure, PK-18), destructive-action warnings, and the Terms and privacy pages.
  The changes, by owner:
  1. **Onboarding Terms step (ON-04):** remove "Nutrition estimates can be wrong and are not
     medical advice." and "Your food log, chats and photos stay on this phone...". The heading,
     the reader, the scroll hint and the tick stay.
  2. **Welcome (ON-05):** one line on what Ahaarly does, plus the single onboarding
     "Figures are estimates and are not medical advice." (kept once because PL-Q5 and the Play
     listing promise it in onboarding). Remove the "Next: a few permissions..." line.
  3. **Permissions (ON-06):** remove "Android asks for each one in turn. You can say no to any
     of them." The row reasons stay.
  4. **Backup step (ON-07):** keep the one Google Drive line; remove "You can change this
     later in Settings > Backup."; the Backup found row reads "Restore it to this phone, or
     start fresh. Starting fresh keeps the backup in Drive."
  5. **Credits step (ON-08):** one line, "Estimates from chat use credits. Logging by hand,
     My Foods and barcode lookups work without them."; remove "New accounts start with none.
     If you have a voucher, redeem it now."
  6. **Done step (ON-10):** remove "Here is where things stand. Anything off can be turned on
     later in Settings."
  7. **Backup screen (spec 09):** three notes become one (BK-28). The two notes that name
     AI credentials ("Your hosted AI credentials are managed by Ahaarly..." and "Hosted AI
     credentials are not included.") are deleted (UC-09).
  8. **Credits screen:** remove "Credits are Ahaarly's unit and have no cash value." (Terms
     and HA-80 carry it).
  9. **Profile:** remove "Existing notes retained; edits have a 300-character limit."; the
     counter shows the limit.
  10. **Attachment sheet:** "Photos and descriptions use AI credits. Saved and manual foods are
      free." shows only when the account has no usable credits, not on every open.
  11. **Web contribution review:** keep the "check the source page" line; the sharing line
      becomes one sentence, "Save and share sends the product details and source URL for
      review, never photos or your log."
  12. **UC-09 audit (UC-Q1):** the Settings Credits row fallback "Hosted AI balance" becomes
      "Credits" in the app and in `ui-preview/views.js`.
  *(test: a unit test scans app and preview string literals for each removed sentence and for
  "hosted ai" (UC-09); the attachment-sheet note appears only with zero credits)*
  Terms impact: none (copy only; every disclosure the Terms or Play listing relies on is
  kept). Architecture impact: none.

## One behaviour everywhere (UC-23..UC-33, approved 2026-12-25; UC-23..24 built 2026-12-26)

*(Source: the gap review of 2026-12-25, [47](47-gap-review.md), which read every screen's code.
It found three kinds of passing message (Android toasts in nine places, a snackbar on the
Dashboard only, and a separate saved-food notice), long forms inside small centred dialogs, a
floating menu in the chat list where every other item uses a sheet, and no rule for what a
screen shows while it loads or when the phone is offline. Where research is cited it is from
Nielsen Norman Group and Material. Defaults are marked **Default**.)*

- UC-23 **One message bar.** Every passing message (saved, deleted, copied, refreshed, "Barcode
  already matches.") uses one shared bar. No screen uses an Android toast.
  - Place: bottom, 8dp above the tab bar, composer or pinned action, inside the page margin,
    `surface` with the LK-58 shadow, 12dp radius, `bodyMedium` text, at most two lines and one
    text action (Undo, View or Retry).
  - One at a time: a new message replaces the old one, and an Undo it replaces is then final.
  - Time: 4 seconds, or 5 with an action (**Default**), longer when the phone's accessibility
    setting for time to take action asks for it. It pauses while TalkBack focus is on it.
  - Changing screen keeps it, except that an FL-19 or LK-101 wait ends when its screen closes.
    A sheet or dialog that is open shows the message inside itself.
  - It is only for things that worked or need no answer. A failure that needs a fix stays
    beside its control (UC-13), and nothing important is said only here.
  *(test: no `Toast` in the app sources; replace, timing and accessibility timeout rules)*
- UC-24 **Ask, undo, or neither: one rule.** Undo is better than a question, and a question is
  only for what cannot be taken back or touches something outside the app.

  | What I do | Question first | Afterwards |
  |---|---|---|
  | Remove a single logged food in the Food log | No | Undo, 10 s, naming Health Connect (FL-19) |
  | Remove a logged meal or drink | Yes, it says what leaves Health Connect | Undo, 5 s (FL-19, DH-51) |
  | Delete a saved food | Yes (MF-16) | Undo, 5 s (MF-22) |
  | Discard an estimate; remove a plan item or a barcode link | No | Undo (LK-101, LK-91, MF-23) |
  | Leave typed work unsaved | Yes: Keep editing or Discard (NB-05) | Nothing |
  | Delete a chat or a photo; clear the plan or the usage log | Yes, with "can't be undone" | Nothing |
  | Restore a backup | Yes, naming what goes and that it can be undone for 7 days | Undo last restore in Settings > Backup (BK-31) |
  | Delete Drive backups, erase this phone, delete the account | Yes, naming what goes, with "can't be undone" | Nothing |

  A new action finds its row here before it is built. *(test: the table is checked by one test
  per row in the area that owns it)*
- UC-25 **The container follows the job** (built 2026-12-29).
  - A **dialog** asks one question, with at most one text field and two actions.
  - A **bottom sheet** holds the actions for an item, a list to pick from, or a form of up to
    four fields. Its primary action is pinned and stays above the keyboard.
  - A **full-height sheet or page** holds anything longer, or anything that scrolls at the
    default text size.
  To move out of centred dialogs: Add and Edit drink, the drink proposal editor, the packaged
  portion, the label review, the plan item editor, the amount of a chosen food and the Country
  list become sheets; the food editor becomes a full-height sheet. The chat list's Rename and
  Delete menu becomes the shared action sheet (DESIGN.md). Fields, checks and focus rules
  (LK-21, LK-27) stay as they are. The lists behind "Which entry?", "Choose one product",
  "Restore from Drive" and "Sync existing drinks" are sheets too. Pulling a sheet down while its
  work runs brings it back up. *(test: no dialog in `ui/` holds more than one text field;
  no floating menu except a form dropdown)*
- UC-26 **Loading keeps the shape of the page** (built 2026-12-29).
  - Up to 400 ms: show nothing new (LK-19 still answers the tap).
  - After 400 ms with nothing to show: placeholder blocks in `surfaceRaised`, the size and place
    of the real rows (three rows for a list), still, with no shimmer. TalkBack hears "Loading
    <page>" once.
  - With older content: keep it and spin the header's refresh icon (UC-01). Never blank a page
    that had content.
  - After 10 seconds: the text "Still loading. Check your connection." with **Retry**, or
    **Cancel** where the work can be cancelled. A known amount shows a percentage (BK-24a).
  - A single button's work shows in the button (LK-26), never as a full-screen spinner.
  ([NN/G on skeleton screens](https://www.nngroup.com/articles/skeleton-screens/) and
  [progress indicators](https://www.nngroup.com/articles/progress-indicators/): none under a
  second, placeholders for a whole page, a percentage past ten.) *(test: the four time
  windows; content is never replaced by a placeholder)*
- UC-27 **Every screen has its five states written down** (built 2026-12-29): loading, empty, content, error and
  offline. Local means the phone already has the data, so there is no loading or offline state.

  | Screen | Loading | Empty | Error | Offline |
  |---|---|---|---|---|
  | Chat | Local | Starters (EC-01) | Under the message (FR-04) | UC-28 line above the composer |
  | Chat menu | Local | never empty: today's chat is always in it (NC-02) | - | Local |
  | Food log | Local | UC-18 text and drawing | Status on the row (FL-08) | Local |
  | My Foods | Local | UC-18 text and drawing; search LK-94 | Status on the food | Local |
  | Catalog search | UC-26 rows | "No products match. Try the brand name, or scan the barcode." | "Couldn't search the catalog. Try again." with Retry | "No connection. Saved foods still work." |
  | Barcode result | Progress in the sheet | BC-06 miss actions | BC-06 | BC-06, with typed entry kept |
  | Dashboard | DH-07a placeholders | Zeros, and "—" for steps (DH-18) | Header icon (DH-17) | Local |
  | View drinks | Local | UC-18 text | Status on the drink (DH-42) | Local |
  | Meal plan | Local | "Nothing planned yet." (MP-74) | Under the planner message | UC-28 line above the planner composer |
  | Credits | Remembered summary (NV-12a), else UC-26 rows | "0 credits" with Redeem voucher | "Couldn't load credits. Check your connection and retry." | Remembered summary with "Last updated 14:05" |
  | Usage | Local | LK-94 | - | Local; unsettled requests stay "Counting" |
  | Backup | Local status | "Not backed up yet" with Connect or Back up now | Beside the account (BK-24a) | "12 changes waiting to back up" (DS-10) |

  A new screen adds its row before it is built. *(test: the preview has a fixture for each cell
  that is not Local or -, LK-25)*
- UC-28 **Offline is said once, calmly** (built 2026-12-29). No connection means Android offers no
  network with internet; a network that is only slow goes by CL-26 instead. When that has lasted 2
  seconds, one line sits above the composer in `labelMedium` `muted` with the info glyph: "No
  connection. Plain entries, saved foods and drinks still work." It leaves by itself when the
  connection returns. Sending a message that needs AI while offline fails at once with the
  `network` reason (FR-04) instead of waiting for a timeout; a plain entry (QE-01) works as
  always. **Nothing is queued to send later** (**Default**): a reply costs credits and needs my
  review, so I press Retry. *(test: shown after 2 s and not before; an AI message offline fails
  without a request; a plain entry works; nothing sends on reconnect)*
- UC-29 **The same words for the same act** (built 2026-12-29).
  - **Remove** takes something out of the log, a plan or a list. **Delete** destroys something I
    made or saved (saved food, drink, chat, photo, backup, account). **Discard** drops what was
    never saved. **Clear** empties a whole list. **Cancel** closes without a change; **Close**
    closes something that had no change to make.
  - **Retry** is always the button. Sentences may end "Try again."
  - A failure reads "Couldn't <do the thing>. <What to do next>." with no "failed", "error",
    "invalid", exclamation mark or code.
  - A finished act is the past tense of its button: "Removed", "Deleted", "Saved".
  - Buttons name the act (**Delete chat**, **Save and share**). **OK** closes information and the
    date and time pickers only; **Yes**, **No** and **Submit** are not used.
  *(test: a string scan of the app and the preview for "Yes", "No", "Submit", "failed." and
  "Something went wrong" as button or status text)*
- UC-30 **Dialogs are built alike** (built 2026-12-29). The title is the question ("Delete drink?"). The body is one
  or two sentences on what happens, most important first. Cancel is on the left and the act on
  the right, both text buttons; a destructive act is in `danger` and keyboard focus starts on
  Cancel (LK-21). While it works, the act's button shows progress and both stay in place.
  Outside tap and Back mean Cancel, except while it works. *(test: the shared dialog component
  is the only one used)*
- UC-31 **One number field** (built 2026-12-29). Every amount, nutrient, target, volume and body measure uses one
  shared field: decimal keypad, unit shown at the end, the value selected on focus so typing
  replaces it, and the same reader. The reader accepts a decimal point or comma and the digits
  of Indian scripts, and refuses a value with both separators, more than one separator, a sign
  or letters, with the UC-13 text for its range. Spaces around the number are ignored.
  Daily targets are whole numbers in the same field and digits. A target with a point or comma
  before three or more digits, such as "10,000", is refused, not read as 10. A barcode and a birth year are
  digits, not amounts, and keep the plain digit keypad.
  *(test: "0,5", "0.5", "०.५", "1,234.5", "-2", "1.2.3"; every numeric field in `ui/` uses it)*
- UC-32 **Same thing, same place on every list** (built 2026-12-29). A list row reads, from the start: picture or
  tile, name (two lines, then ellipsis), detail line, and at the end the figure, then the
  three-dot button. Item actions open the shared action sheet titled with the item. Long-press
  opens the same sheet. No action exists only behind a swipe or a long-press.
  My Foods rows offer Edit and Delete. A drink card in View drinks keeps its Edit and Delete in
  sight (DH-40), and a request history row has no actions, so neither needs the button. *(test: Food log,
  My Foods, View drinks, chat list and request history rows use the shared row order)*
- UC-34 **Say it once** (approved by the operator 2026-12-30, built the same day in the app and
  preview, phone check pending). Nothing on a screen, sheet or card repeats what it already
  shows. Where an older line differs, this one wins.
  - Meal plan: an empty slot says **Nothing planned** once; no "Nothing planned yet.", "Empty",
    "Ask below..." or "Ask for a whole day..." line. A planned meal's foot shows protein, carbs
    and fat, not its calories again.
  - Empty chat: "What did you eat?" with no second line and no note under the composer.
  - Proposal card and review: **This meal** and the table's **Total** row show only for two items
    or more. "Estimates, not medical advice." is on the card, not again on the review sheet opened
    from it. A review opened from the Food log has no card, so it keeps the line.
  - Saved food: **Calories from macros** shows shares; grams are in **Nutrition facts** only.
  - Daily targets: no "Worked out from your profile..." line; the protein note is "With kidney
    disease or in pregnancy, use Fixed."
  - Backup: a row's line never repeats its title (wording in UC-36).
  - Read from label: no "Review the nutrition before saving..." line.
  - Credits: while a voucher waits, its own **Redeem** is the one redeem button, and **Have a
    code?** under it opens code entry. **Redeem voucher** elsewhere (Buy credits, setup) opens
    the soonest waiting voucher, and that page also offers **Have a code?**, so a code can
    always be entered. Nothing is redeemed until **Redeem** is tapped on that page (HA-48).
  - View drinks: a card does not name Ahaarly as its source; Health Connect cards still do.
  - Health Connect: no "Read data locally for your dashboard." under **Dashboard data**.
  *(test)*
- UC-35 **Automatic is shown where it is chosen** (operator, 2026-12-30, built the same day in
  the app and preview, phone check pending). Only **Profile > Daily targets** says Automatic or
  Fixed. The Profile row reads "1,940 kcal · 120 g protein" with no "(auto)", and no Dashboard
  target line, day value or screen-reader label says "(automatic)". This replaces the wording in
  CG-16, PR-17, PT-12, PT-17 and spec 17. Target history still records which days were
  automatic, and backups keep it. *(test)*
- UC-36 **A title and one small line** (operator, 2026-12-30, built the same day in the app and
  preview, phone check pending). Every row, switch and section under Settings and Profile has a
  title and one short line under it, so they look alike. A row that shows a value or state uses
  that as its line. Where many switches would repeat one line, the section carries it once
  (UC-34). The privacy policy carries the explanations. Where an older requirement fixes longer
  wording, this wins.
  - Settings: heading "Manage your app and connections"; Health Connect "What Ahaarly reads and
    writes"; Permissions "Health Connect, camera, microphone"; Backup "Google Drive and files";
    Usage "Credits used"; Credits the balance, else "Balance and vouchers"; Save packaged foods "Saves complete products you log."; label insights
    "Experimental nutrient labels."; Share new products "Barcodes and product details. No photos
    or food log."; Diagnostics "Anonymous counts and crash reports."; Hide app preview "Blanks Ahaarly in
    recent apps."; Lock Ahaarly "Open with fingerprint, face or screen lock."; Water reminders
    "A nudge when you haven't logged a drink."; Source code and licence "On GitHub"; Privacy
    Policy "How your data is handled"; Terms "Conditions of use"; Sign out on all phones "For a
    lost phone."; Erase data "Before you give this phone away."; account deletion "Removes your
    Ahaarly account."
  - Health Connect: Dashboard data "Shown on your Dashboard."; Sync logged drinks "Writes your
    drinks to Health Connect."; Share with Claude "Read only when your question needs it."
  - Profile: personal information "Used for your estimates."; weight and height "Used for
    automatic targets."; Food preferences "Warnings can miss things. Check the pack."; Foods I
    avoid "Dislikes, not allergies."; strength training "Weights, bands, push-ups and the like."
  - Backup: "Backs up automatically. Keeps five restore points."; Restore from Drive "Replaces
    data on this phone"; Export "One JSON file"; Import "Bring back an exported file";
    spreadsheet "For reading. Not a backup."
  - Still removed: the reminder battery note and the empty Usage hint.
  *(test)*
- UC-37 **A section break reads at a glance** (operator, 2026-12-30, built the same day in the
  app and preview, phone check pending). This applies LK-37 and LK-51 (spec 30), which the
  screens did not follow. On every Settings and Profile page: groups are 24dp apart, each with
  its own `titleMedium` label; items inside a group are 12dp apart or less; a heading and its
  line have no gap. No group label repeats the page's title. Daily targets has three groups:
  **Calories and protein**, **Activity** (steps) and **Water** (fluids, glass size, water
  reminders). *(test)*
- UC-38 **Close is at the end** (operator, 2026-12-30, built the same day in the app and
  preview, phone check pending). Every sheet, full-height editor and the photo viewer puts its
  close X at the far end of the header, after any other header action; the title starts at the
  start edge. Rows inside a sheet keep their icon and text at the start. A page's back arrow is
  not a close button and stays at the start. *(test)*
- UC-33 **The rules are checked by the build, not by memory** (built 2026-12-29, `UiConventionsTest`
  and `ui-preview/ui-conventions.test.js`). The tests above run in CI with the
  existing scans (UC-09, LK-36, LK-55, LK-57). A screen that must break a rule says so in the
  spec that owns it.
- UC-23..UC-33 Terms impact: none; copy, layout and interaction only. Architecture impact
  (ARCH-01): none. Build order: preview first (LK-25), then the shared message bar, number
  field and dialog, then screen by screen.
