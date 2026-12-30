# 48 Design consistency and redesigns

Status: Drafted 2026-12-29 from the first user-testing run. DX-04, DX-20 and DX-40 are built (phone
check pending); DX-41 waits for the sound and its licence. Requirements marked **Approved** were decided by the operator. The rest are **Draft** defaults that the
operator reviews before any code. Source: a blind tester and the operator on an emulator, 99
screenshots and a screen recording. Where a rule here disagrees with an older requirement or
with [DESIGN.md](../DESIGN.md), this spec wins once it is Approved, and the older text is
edited in the same commit as the approval.

Terms impact: none unless a requirement says so. Architecture impact (ARCH-01): none.

## Rules for every screen

- DX-01 **Alignment.** Centred: empty states, loading states, the sign-in art, and the title of
  the five tab pages. Everything else is start-aligned; figures in columns are end-aligned.
- DX-02 **One header.** The five tabs use the same 64dp top bar with a centred title and at most
  one action on each side. A page opened from a tab has Back and a start-aligned title. The
  green page band goes. Nothing changes header style on scroll. No heading under a header
  repeats its title. *(Changes LK-54 and NV-16. Why: the run found three header styles.)*
- DX-03 **Three button levels.** Filled: the one main action of a screen, sheet or dialog.
  Outlined: another action of equal weight. Text: leave or put off (Cancel, Not now, Back).
  In sheets and editors the filled button is full width and pinned at the bottom. No bare
  text link stands alone as an action in the middle of a page.
- DX-04 **One delete icon (Approved; built 2026-12-29, phone check pending).** Deleting or removing one thing is always the same bin
  icon in `danger`, in the header of its editor or at the end of its row, with a spoken label
  naming the thing. In an action sheet it is the last row, with the bin and the word. "Remove"
  takes something out of a log or card; "Delete" destroys it. What asks first and what offers
  Undo stays with [37](37-ui-conventions.md) UC-24. Account deletion, erasing the phone and
  deleting backups keep a worded button that names what goes.
- DX-05 **Never empty or zero before looking.** No screen shows an empty state, zero totals or
  "Not set" before it has read its data. On return to a tab the last values stay until new
  ones arrive; otherwise UC-26 applies. Covers Dashboard, Food log, the chat day totals, My
  Foods, History, Meal plan, Credits and Profile. *(Why: the recording shows the Dashboard,
  Food log and chat totals empty before the saved 780 kcal appears.)* Extends FL-23. *(test:
  no zero or empty text in the first frame when data exists)*
- DX-06 **No error before input.** A field is not red and shows no range hint until I have
  typed in it or pressed the main action.
- DX-07 **One way to write nutrients.** Outside editors and column tables, nutrients are named
  in words ("Protein 9 g"), and zero values are left out. A count takes its plural
  ("3 pieces").
- DX-08 **Spacing.** 16dp gutter, 24dp between groups, 12dp between related controls, 8dp
  between chip rows and between a checkbox and its label. Showing or hiding a hint never
  moves a control the finger is on.
- DX-09 **Small height and large text.** Under 480dp of height, or at 150% text and above, the
  chat day totals fold to one line that opens on tap, so messages keep at least half the
  screen. No label is cut. The credits figure stays readable or is left to the spoken label.
  A floating button never covers an action or a figure.

## Screen changes

- DX-20 **Proposal card: compact list (Approved; built 2026-12-29, phone check pending).** Per item: name, then kcal and a bookmark
  icon (Save to My Foods, with spoken label and saved state) on one line; portion and
  assumption on one line; non-zero nutrients in words; hydration as a small toggle chip. The
  "check this" tag, "+N more" and per-item meal (several meals only) stay. The footer says **This meal**, not Total, and only for two items or more (UC-34). Replaces the row layout of CF-01 and LK-113.
  Defaults (2026-12-29, the operator can overrule): the assumption is Claude's `note`; a food
  already in My Foods, by link or by the same name, brand and size, shows the filled bookmark,
  read "In My Foods", with nothing to press; the item and energy column heads go; the chip reads
  "Hydration 250 mL" with a drop, and changing the volume and **Remember for this food** stay in
  the review sheet (DH-36, DH-39), which still opens before anything is saved. A nutrient that is
  zero is not shown and TalkBack still reads the four main ones. Terms impact: none. Architecture
  impact (ARCH-01): none. *(test)*
- DX-21 **Edit food is a full-height sheet.** Title, bin (DX-04), close (UC-38). Name; quantity and
  unit with the amount chips; energy; protein, carbs, fat and fibre two per row; meal, date
  and time as three pickers that look alike; More nutrients folded. Apply pinned. At large
  text the pairs stack.
- DX-22 **Add drink is a bottom sheet.** Kind, then amount chips (DH-53), time, and a full-width
  Save.
- DX-23 **Discover catalog.** The keyboard's search key and one filled **Search** button. Filters
  is one chip that shows its count. **Clear** appears only when there is something to clear.
- DX-24 **Voucher waiting is said in words.** A one-line row under the chat header, "100 credits
  waiting for you", opens Credits and can be dismissed. The dot goes. *(Changes HA-48.)*
- DX-25 **Credits.** The ring shows credits left, the same number the page shows; its arc stays
  the share left. A waiting voucher is one card with one filled **Redeem**; "Have a code?" is
  a text button. A section with nothing to say is hidden. *(Changes NV-12.)*
- DX-26 **Restore offer on an empty chat.** One quiet card, "Have a backup? Restore from Google
  Drive", with a close button, in place of two loose links.
- DX-27 **Daily targets asks once.** Missing details appear in one "Add your details" block,
  each detail listed once, above both targets.
- DX-28 **Food preferences folds.** One row each for Meals, Allergies, Diet, Restrictions, Focus
  and Country, showing what is chosen; a row opens a sheet with its chips. Save appears when
  something changed.
- DX-29 **Meal plan, nothing planned.** A centred drawing and line with one filled **Plan my
  day**. No empty card and no greyed button.
- DX-30 **Food log rows.** The lettered tile shows only in a meal card where at least one entry
  has a photo. *(Changes IC-07 and LK-60.)*
- DX-31 **Action sheets.** Title in `titleMedium`; every row has an icon; bin last.
- DX-32 **Terms step.** The reader uses the app typeface; the separate Privacy Policy link under
  the checkbox goes, since the sentence and the Terms link to it.
- DX-33 **Settings.** Usage and Credits have different icons. A switch description is at most
  two lines at default text, with the rest behind an info target. Privacy disclosures are not
  shortened in meaning. Terms impact: none; recheck the privacy wording at that release.

## Theme and chime

- DX-40 **Theme (Approved, TH-Q1; built 2026-12-29 in the app and preview, phone check
  pending).** Settings has **Theme**: **Device setting** (default),
  **Light**, **Dark**, as a segmented control. It applies at once, is kept on the phone and in
  backups, and covers system bars and sheets. It is its own group directly under Connections,
  and changing it closes nothing. A backup without it follows the device. Terms impact: none.
  Architecture impact (ARCH-01): none, one more preference in the existing store. *(test: each choice against each device theme)*
- DX-41 **Reminder chime (Approved, SND-Q1).** Water reminders play Ahaarly's chime, under
  1.5 seconds. It needs a new notification channel, since Android keeps a channel's sound; the
  old channel is deleted and a choice to silence it is carried over where Android exposes it.
  Silent mode, Do Not Disturb and the channel settings apply. Changes DH-31. Before it ships:
  confirm its licence allows use in the app and record it.
  Chosen 2026-12-30: "Liquid Fill Glass" by Ezcah, from Freesound, marked CC0 1.0
  (https://freesound.org/people/Ezcah/sounds/206016), trimmed to 0.7 seconds, sped up and made
  louder; the app resource `water_chime`. CC0 needs no attribution and allows the file in the
  app and in the public repository. A silenced or lowered old channel keeps that importance
  and silence on the new one.

## Sign-in and setup

The first minute decides whether someone carries on. Seen in the run: the sign-in screen, the
Terms step and the Backup step. Welcome, Permissions, Credits and Done were skipped or not
captured, so their proposals come from [39](39-onboarding.md) and need a look on screen.
All **Draft**. Motion uses the LK motion tokens, animates only position, size, alpha and
scale, never delays a tap, and is still when "Remove animations" is on.

- DX-50 **One frame for every step.** A drawing in the top part, a short headline, one or two
  lines, the filled button pinned at the bottom with the skip under it (DX-03). Text is
  centred on these screens. *(The Backup step today is a paragraph over a blank page.)*
- DX-51 **One drawing family.** Each step has its own flat drawing in the style of the sign-in
  thali: bowl and sprout (Welcome), shield and camera (Permissions), bowl going to a cloud
  (Backup), stacked tokens (Credits), full thali (Done). Original artwork in theme colours,
  decorative for TalkBack; it shrinks away first on small screens or large text. Adds
  exceptions to IC-06.
- DX-52 **A quieter stepper.** A thin segmented progress bar in place of six numbered circles.
  Done segments fill; a skipped one stays outlined. TalkBack keeps ON-03. Steps already
  satisfied fill in visibly, so a jump from 1 to 4 is understood.
- DX-53 **Motion between steps.** The next step slides in (LK-76), its drawing settles in with
  a short rise and fade, then the text and button follow within 300 ms in total.
- DX-54 **Welcome shows the app.** Three small frames that build up once: you type "2 roti aur
  dal", an estimate card appears, a tick says it is saved. The estimates and not-medical-advice
  line of ON-05 stays in words. Invented food only.
- DX-55 **Terms reads kindly.** Above the reader, three plain lines: estimates can be wrong and
  are not medical advice; you must be 18 or older; what stays on your phone and what is sent.
  The full text, the scroll to the end and the tick stay (ON-04), since they are the proof of
  agreement. The reader uses the app typeface (DX-32). **Terms impact:** the three lines must
  match the Terms and Privacy Policy and say they do not replace them; review them with the
  Terms before release (TM-04).
- DX-56 **Permissions and Done answer back.** A granted row's mark draws a tick. Done lists
  what is on and what was skipped, with the one celebration of LK-82.

## Checked in the run, not yet decided

- Moving between days in the Food log: today it has no date control by design (FL-02). See
  FL-Q2 in [open questions](open-questions.md).
- Tab changes looked like hard cuts in the emulator recording, though LK-62 asks for a fade
  through. Check on a phone; if it cuts, that is a bug against LK-62, not a new rule.
- "Lunch 600 kcal", a chat starter, sat in the composer as typed text on first arrival at Chat,
  with the cursor before it. It may be a stray tap by the tester. Reproduce: a starter should
  fill the composer only on a tap and leave the cursor at the end.
- **Discover catalog** took about 2 seconds to open. Time it on a phone before specifying.

