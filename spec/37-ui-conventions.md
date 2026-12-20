# 37 UI conventions

Status: Approved 2026-12-17 (UC-01..08 implemented on `main` for the Android app, the UI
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
  drinks logged. Tap + to add one."; a food log day "Nothing logged for this day. Tell the chat
  what you ate, or add food from its + menu."; usage "No AI requests yet. They appear here after you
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
