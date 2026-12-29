# 16 Profile and navigation

Status: NV-17 (large screens, landscape and split screen) Approved 2026-12-25, built in Android and the preview 2026-12-27 (device acceptance pending). NV-18 (app icon shortcuts) Approved 2026-12-25, built 2026-12-29 (phone check pending). Personal information additions for spec 41 (CG-23..CG-27) Approved and built 2026-12-22 (device acceptance pending). PR-17 additions for spec 44 Approved and built 2026-12-22. PR-16/PR-17/PR-19 amended for the automatic calorie goal (spec 41: Automatic or Fixed, Weight and Height fields, Add your details) Approved and built in Android and the preview 2026-12-21 (device acceptance pending). NV-01..11 bottom tabs and chat header approved for the UI preview on 2026-12-16 and built in Android on 2026-12-17. NV-03 and NV-04 revised and NV-12..13 added on 2026-12-17 (Menu drawer from the left and the credits ring, requested by the owner; built in the preview and Android on 2026-12-17) (device acceptance pending: the drawer's swipe from the start edge, the ring at large text, the bar above the keyboard and large text are checked on a phone before release). PR-01..04 and PR-09 describe the earlier chat-menu footer and are superseded where NV says so. PR-05..08, PR-10..15 and NB-01..12 are unchanged; NB-01..12 are Draft 2026-12-13, not built, except the NB-07 pop guard (Approved and built 2026-12-13). PR-21: Sign out relocation implemented in Android and preview; CI/device acceptance pending. NV-16 (one centred header with 48dp side slots for Chat, Meal plan and Profile) built in native and preview on 2026-12-20 (JVM and preview tests passed; device acceptance pending).

These requirements govern navigation where they overlap [04 Settings](04-settings.md),
[13 My Foods](13-my-foods.md), [14 Chat interaction](14-chat-interaction.md),
[17 Dashboard](17-dashboard-and-hydration.md) and [26 Food log](26-food-log.md).

## Bottom tabs and chat header (NV)

- NV-01 **Five bottom tabs.** Dashboard, Food log, Chat, Meal plan and Profile sit in a
  bar at the foot of every top-level screen, below the composer on Chat. The order is
  fixed. Chat is the centre tab and the screen the app opens on. Five tabs keep Chat in
  the centre. The menu and the three-dot chat menu are removed.
- NV-02 **Tab behaviour.** Each tab is a destination. Switching tabs replaces the current
  screen and does not add a back step. The active tab has `aria-current="page"`, the accent
  colour and its label. Each tab is at least 48dp high, with an icon (Material Symbols,
  outlined) above a text label. Labels are always shown and grow with the Text setting,
  from 12sp at default to 14sp at large text; they do not truncate. System back from a
  tab returns to the tab I was on before (NV-14), and back from Chat with nothing before it
  leaves the app. The bar also shows on Settings, which counts as part of the Profile tab
  (as in the UI preview); pages opened from a tab screen, such as Credits, Backup or a food
  editor, hide it.
- NV-14 **Back returns to where I was, and tabs keep their place** (approved 2026-12-17,
  after the owner found that Food log, then Profile, then Back landed on Chat). The app keeps
  a trail of the tabs I visited, with Chat as its base. Opening a tab adds it to the end of
  the trail (moving it there if it is already in the trail); opening Chat clears the trail
  back to Chat. System back and the back arrow on a tab's own page go to the previous tab in
  the trail and drop the current one; with only Chat left, back leaves the app (NB-08).
  Pages opened from a tab (Settings, Credits, a food editor) pop first, one per back (NB-04),
  and a guard such as Profile's unsaved-edits question (PR-18) still asks first. While another
  tab is open, a tab keeps its place: scroll position, the selected day or segment, an open
  Profile page and its unsaved draft, and the planner chat. Returning by back or by tapping
  the tab restores it; only the process being killed resets it (UC-14). A log opened for a day
  (NV-05, TS-06) is a step, not the Food log tab's place: the tab itself always shows today,
  since that page has no date control to leave an older day with (clarified 2026-12-27).
  *(test: Chat, Food log, Profile, back lands on Food log, then Chat; reopening a tab already
  in the trail moves it to the end; opening Chat clears the trail; a scrolled Food log is at
  the same position after Profile and back)*
- NV-14a **A tab opens its own page, not a remembered Settings** (approved 2026-12-17, after
  the owner went Settings, then Chat, then tapped Profile and landed on Settings). A tab's
  remembered place (NV-14) covers its own state only: scroll position, selected day or
  segment, and for Profile an open Profile page with its unsaved draft. Pages opened from a
  tab (Settings, Credits, Backup, a food editor, My Foods) are not part of that place:
  leaving one for another tab discards it, and tapping the tab later shows the tab's own page
  (for Profile, the overview or the Profile page that was open, PR-16, PR-18). NV-15 sets
  the full tap and link rules, and Back from a tab still lands on the previous tab (NV-14). *(tests: Settings, Chat, Profile shows the
  overview; Profile, a Profile page, Chat, Profile shows that page with its draft; Settings,
  Food log, Profile, Back lands on Food log)* Terms and architecture impact: none.
- NV-15 **What a tab tap or a link lands on** (approved 2026-12-17, after the owner hit these on
  the phone: Profile, then Settings, then the Profile tab stayed on Settings and only Back left
  it; Settings, then Chat, then Profile returned to Settings; the Dashboard pencil opened
  Settings instead of Daily targets). One set of rules for every way into a tab, each with a test.
  1. **Tab bar, from another tab.** Shows that tab's own page and its own remembered state
     (NV-14, NV-14a). It never lands on a page opened from the tab (Settings, Credits, Backup,
     Health Connect, a food editor, My Foods). *(test: Settings, Chat, Profile shows the Profile
     overview; Profile, Settings, Food log, Profile shows it too)*
  2. **Tab bar, the tab I am already on.** On the tab's own page nothing happens (NV-Q2). On a
     page opened from it (Settings from Profile; Credits, Backup or Health Connect from
     Settings), one tap closes every such page and shows the tab's own page, so Back is never
     needed: Profile shows the overview, or the Profile page that was open with its draft. The
     unsaved-edits question (NB-05) still asks first. *(test: Profile, Settings, tap Profile
     lands on the overview in one tap; Profile, Settings, Backup, tap Profile does the same)*
  3. **A link that names a page.** The Dashboard **Daily targets** button and **Set target**
     link (PR-19, amended 2026-12-18) and the credits ring (NV-12) show exactly the page they
     name. Any remembered place in the target tab, such as an open Settings or an earlier
     Profile page, is dropped first, so a link can never land on Settings or on an older page.
     Daily targets from the Dashboard opens on the Dashboard tab itself (PR-19), so Back and a
     Dashboard tab tap return to the Dashboard and the Profile tab keeps its own place. *(test:
     Profile, Settings, Dashboard, Daily targets opens Daily targets; then Profile shows the
     Profile overview, not Daily targets; Dashboard, Daily targets, Back lands on Dashboard)*
  4. **No tab restores a stack that hides its own page.** Restoring a tab (NV-14) puts back
     scroll, selection and an open Profile page with its draft, and nothing else.
  The cause is not fully known: leaving Profile for another tab saves its back stack, Settings
  included, and the Profile tab restores it, which explains rules 1 and 3. The code has a branch
  for rule 2 that did not work for the owner, so diagnose it with the fix and fix it under this
  rule. Terms and architecture impact: none.
  Implementation: canonical tab roots alone are saved; child pages are popped without saving,
  including a legacy restored child. Profile-owned connection pages expose its tab bar for
  one-tap return (the Chat-origin Credits page still hides it). Browser and native regression
  checks added; CI/device acceptance pending.
- NV-03 **Chat header.** Revised 2026-12-17: **Menu** is on the left, a 48dp icon button
  with the Material Symbols `menu` icon, labelled "Menu", which opens the chat drawer
  (NV-04). The Ahaarly wordmark and the day label are centred. The credits ring (NV-12) is
  on the right. The header has no three-dot menu and no separate New chat or History
  buttons; both are in the drawer. Food log and My Foods icons are removed from the header
  (FL-01 and PR-01 are superseded). When the chat was opened from the Food log, **Back to
  Food log** sits to the left of Menu (FL-02).
- NV-04 **Chat drawer.** Revised 2026-12-17: Menu, or a swipe from the start edge, opens the
  chat drawer from the start (left) edge, as before the bottom tabs. From the top it holds
  the Ahaarly heading with the app mark, **Search chats** (MN-02), **New chat**, the
  "Chats" label and the conversation list, with MN-01, MN-02 and MN-04 unchanged for
  search, scrolling and focus. It has no Dashboard row and no profile or settings footer,
  because those are bottom tabs (NV-01, NV-06). New chat and selecting a conversation
  open the chat and close the drawer. Back, the scrim and a swipe close it, and focus
  returns to Menu. The bottom bar sits under the scrim while the drawer is open.
- NV-05 **Food log tab.** The tab opens today's log (FL-02 applies to the day shown). The
  header title is the day label ("Today", "Yesterday" or `Sat, 5 Dec`), with the subtitle
  "Meals and totals for the day". A two-option switch sits at the top, **Food log** and
  **My Foods**, and is the way between the two screens. Add food stays on the header's
  right. Switching between the two options replaces the screen and adds no back step.
  A log opened for a given day from somewhere else (a chat's day, the dashboard's **Open
  food log**, FL-04) is a step, not the tab root: it keeps a Back arrow, the bar shows Food
  log as active, and Back returns to where it was opened (FL-02).
- NV-06 **Profile tab.** Profile shows identity and About me (PR-05). Settings opens from a
  48dp gear icon button on the right of the Profile header, labelled "Settings". There is
  no Settings row in the body. Settings has a Back header and returns to Profile (ST-13).
  Profile has no Back arrow; saving keeps me on Profile. Leaving Profile with unsaved
  changes by a tab or by system back asks first, with the same keep editing or discard
  choice as PR-14. Settings opened from chat (`open_screen` `settings`) also returns to
  Profile.
- NV-07 **Meal plan tab.** A fixed plan table with slot tabs and a small planner chat
  below it, kept out of the food chat; **Add to today's log** copies a slot to today's
  chat without AI. Defined in [25 Meal planner](25-meal-planner.md) MP-60..79 (built).
- NV-08 **Dashboard tab.** The tab opens the dashboard on **Today** (DH-01), with no back
  arrow. **Last 7 days** keeps its place in the screen.
- NV-09 **Composer and totals on Chat.** The day totals stay on one row, laid out as four
  matching columns (TS-03 in [14](14-chat-interaction.md)). At large text the
  row scrolls sideways rather than wrapping. The empty-chat note reads "Check estimates
  before you save." on one line.
- NV-10 **Profile and Settings reuse.** Settings keeps the sections in [04 Settings](04-settings.md)
  and its back gesture (ST-13). Nothing in Settings changes for this pass.
- NV-11 **Terms impact: none.** Navigation only. No data, consent or AI behaviour changes.
  The Terms review date still applies to any release.
- NV-12 **Credits ring.** Added 2026-12-17. A 48dp button on the right of the chat header
  shows how much of my credits is left as a ring: a 28dp circle with a 3dp track in
  `border`, a progress arc drawn clockwise from the top, and the whole-number percentage
  inside it without a % sign. The number is an icon annotation at a fixed size, like the
  calendar day (MN-01); the full meaning is in the button's label and tooltip, which follow
  the Text setting.
  - **Percentage left** is the balance (HA-27, `balanceMicro` from HA-15, after holds and
    debt) divided by the total granted in the unexpired lots that still hold credit
    (each lot's `initialMicro`), rounded down and kept between 0 and 100. A new voucher
    therefore shows 100, and a fully spent lot stops counting once it is empty. It
    uses the summary the app already refreshes on start, after each reply and on opening
    Credits or Usage (HA-15); the ring adds no request of its own. *(test)*
  - **States.** Not known yet (signed out, or this account has never received a summary on this
    device): the track alone, with no number or arc, labelled "Credits, not loaded.
    Open Credits". While a refresh runs, the ring keeps the last value, with no spinner.
    None left (no lots, or a balance of 0 or less): the number 0 and the track in
    `danger`, labelled "Credits: none left. Open Credits". Running low (10% or less): the
    arc and number in `warning`, labelled "Credits: N% left, running low. Open Credits".
    Otherwise the arc is `accent`, labelled "Credits: N% left. Open Credits". Colour is
    never the only signal: the number and the label carry the state. *(test)*
  - **Tap** opens Settings > Credits (HA-70) as a step from Chat: it has a Back arrow that
    returns to Chat and hides the bottom bar (NV-02). Credits shows the balance, lots and
    the link to Usage. A long press or hover shows the label as a tooltip (TooltipIconButton).
  - **Waiting voucher (HA-48, 2026-12-19).** While the summary lists a voucher assigned to
    this account's email, the ring shows a small `accent` dot at its top end and its label
    adds ", voucher waiting". The dot is never the only signal. *(test)*
  - The ring replaces the drawer-footer credits meter planned in spec 30 (LK-11 note),
    since the drawer no longer has a footer.
  - **Remembered across restarts (NV-12a, approved 2026-12-17).** The owner saw the ring
    empty after closing and reopening the app, until the first refresh finished. The app
    keeps the last credits summary it received (HA-15) on the device, for the signed-in
    account, and draws the ring from it on the first frame of a cold start; Credits and
    Usage show it too while their refresh runs. Every newer summary replaces it at once,
    with no spinner and no layout shift (HA-70c); a failed or offline refresh keeps the
    remembered value. It is cleared on sign-out, never shown to another account, and is
    not in backups, sync or telemetry. It is a display only: a request that needs credits
    still follows the server's answer (HA-71). *(tests: a cold start with a remembered
    summary shows its percentage before any request completes; a newer summary replaces
    it; a failed refresh keeps it; sign-out clears it; another account never sees it)*
- NV-16 **One header for the three tab screens.** Added 2026-12-20. *(Observed: Chat's header
  was centred with two icons, while Meal plan and Profile were left-aligned, and on the phone
  the Meal plan header was about 20dp shorter whenever it had no Plan options icon.)* Chat,
  Meal plan and Profile share one header:
  - **Height.** Exactly one height on all three: a 48dp slot on each side plus 8dp above and
    below (64dp), whether or not an icon shows. The title never moves when an icon appears.
  - **Layout.** A 48dp left slot, the title centred in `titleLarge`, and a 48dp right slot.
    Chat has Menu on the left and the credits ring on the right (NV-03, NV-12) with the day
    under the title in `labelSmall` `muted`. Meal plan has an empty left slot and Plan
    options on the right when a plan exists (MP-74). Profile has an empty left slot and the
    Settings gear on the right (NV-06). An empty slot stays reserved.
  - Pages opened from a tab (Settings, Personal information, My Foods and so on) keep the
    Back arrow on the left and their left-aligned title.
  *(test)* **Terms impact: none.** Layout only.
- NV-13 **Terms impact of NV-03, NV-04 and NV-12: none.** The ring shows the balance the
  Credits page already shows; no new data, request, AI output or third-party service.
  Remembering it (NV-12a) adds a device-local copy of that summary: update the data-model
  diagram with the implementation (ARCH-01). Terms impact of NV-12a: none.

## Chat header (superseded in part by NV-03)

- PR-01 The chat header has the three-dot chat menu on the left, the Ahaarly wordmark in
  the centre, and on the right the Food log icon (plate, [26](26-food-log.md) FL-01)
  followed by the My Foods icon. Settings is not in the header. The
  AI setup shortcuts in the empty chat and in key errors stay as they are (DC-08).

## Menu footer

- PR-02 The chat menu (spec 14) has a footer pinned to its bottom edge. Only the conversation
  list and search results scroll above it; the footer and top controls do not scroll (MN-04).
- PR-03 The footer shows my profile on the left: a 40dp round avatar and my name. The
  avatar is my photo, or else my initials on `primaryTint`, or else a person icon when no
  name is set. With no name set, the text reads **Add your name**. Tapping the avatar or
  name opens **Profile**.
- PR-04 A Settings (gear) icon button sits on the right of the footer, with a 48dp touch
  target. It opens Settings and closes the menu.
- PR-09 **The footer lines up with the menu above it**, as in the UI preview. The menu
  uses one 16dp start and end inset for everything: the menu actions, the chat rows and
  the footer. The avatar is centred in the same 40dp leading slot as the icons above;
  the name starts on the shared text column. The gear is centred within its 48dp
  touch target at the trailing edge rather than pushed against the content boundary. The footer row is at least 64dp high
  (64dp at the default font size, grows if accessibility text requires it), with the
  avatar, the name and the gear all centred on one horizontal line; the name is one line
  in `labelLarge`, ellipsized, with 12dp between the avatar and the name. The system
  navigation bar inset is added below the row, never inside it, so the row does not sit
  off-centre on phones with gesture navigation. *(Observed: the avatar, name and gear sit
  at different insets from the rows above and look unaligned.)*

## Profile page

- PR-05 **Profile** is a full page with a Back header. The centered identity header has an 84dp round avatar, an accessible edit affordance overlapping its lower trailing edge (48dp target, compact visible glyph), the saved display name and plain selectable verified Google email derived from the session. No read-only email input. Expose Remove photo only in the avatar edit menu when a photo exists. The editable Name is optional and remains in Personal information. See PR-11..14 for grouping and save behavior.
- PR-06 **Change photo** uses the system photo picker, so no storage permission is
  needed. The app crops the picked image to a centred square, scales it to at most
  512 px, and stores it as a JPEG in app-private storage, replacing any previous photo.
  Photo retention (ST-10) does not apply to it.
- PR-07 Name, photo, and About me are stored on the device. They are included in backups
  (spec 09). Name and photo are never sent to Claude, never logged, and never written to
  Health Connect. About me reaches Claude only as described in HX-05.
- PR-08 Settings no longer has an About me row; About me lives on the Profile page.
- PR-10 **Aligned dropdown fields.** Use the shared form dropdown for single-choice
  Profile fields, including Sex and Goal (HX-05). The field is the touch target and is
  at least 48dp high. A decorative 20dp down chevron is centered vertically, with 12dp
  between its icon box and the field's trailing border. Reserve space for the chevron
  so selected values stay clear of it at larger text sizes. An optional field offers
  **Optional** to clear its selected value.

## Acceptance

- Open the menu: the footer and top controls stay put while only the conversation list
  and search results scroll; the gear opens
  Settings; the avatar opens Profile.
- Set a name and pick a photo, restart the app, and check the footer shows both. Remove
  the photo and check the initials appear. Clear the name and check **Add your name**.
- Copy the address from Profile, then save a different name and check the address
  still comes from the active session.
- Open the Profile dropdowns. Check that their chevrons line up and that selecting
  **Optional** clears a choice.
- Send a chat message and confirm the request carries About me but not the name or photo.

## Back navigation and screen transitions (NB-01..13; NB-01 and NB-13 revised 2026-12-17, built with NV-14, then revised again the same day to a fade only, implemented; CI/device acceptance pending; the rest, drafted 2026-12-13, Approved and built 2026-12-29, NB-12 phone check pending)

The top-bar back arrow works through deep flows such as Settings, then Health Connect, but
the system back gesture does not behave the same way: some pages slide, some fade, some
vanish, and a gesture can feel like it lands somewhere other than the arrow would. Ahaarly
should behave like any well-made Android app: one plain transition, and back means the same
thing whichever way it is given. These requirements govern back and page transitions on
every screen; they extend LK-21 (focus return), LK-29 (shared-element continuity stays an
optional prototype) and DESIGN.md Motion, and they replace the Settings-only predictive
slide from the 2026-12-07 decision.

### Current behaviour (code survey, 2026-12-13, v0.15.x `main`)

`MainActivity` has one `NavHost` with no `enterTransition`, `exitTransition`,
`popEnterTransition` or `popExitTransition`, so every push and every arrow pop uses
Navigation Compose's default cross-fade. It sets `predictivePopEnterTransition` and
`predictivePopExitTransition` only: for `settings`, `ai_setup`, `ai_setup_day_draft`,
`ai_setup_food_draft` and `health_connect` the gesture slides the page left (linear 200 ms)
over a previous page that does not animate; every other route uses `DefaultNavTransitions`.
The manifest does not set `android:enableOnBackInvokedCallback`; with `targetSdk` 37 the
system's predictive back is on by default. Pinned: navigation-compose 2.10.2 (latest stable),
activity-compose 1.13.0, Compose BOM 2026.12.00.

| Screen (route) | Arrow | Gesture | Animation, arrow / gesture |
|---|---|---|---|
| Chat (`day`, root) | none | system back-to-home; closes the chat menu first (M3 drawer) | none / system back-to-home |
| Chat opened from Food log (`day` over `food_log`) | "Back to Food log" reopens the original chat and pops | `BackHandler` does the same; ignored while a reply is busy | fade / no preview (handler intercepts) |
| Food log (`food_log/{date}`) | pop | pop | fade / default predictive |
| Dashboard (`dashboard`) | pop | pop | fade / default predictive |
| Dashboard, Hydration detail (in-screen state) | closes detail | `BackHandler` closes detail | instant swap / instant swap, no preview |
| My Foods (`my_foods`) | pop | pop | fade / default predictive |
| My Foods, food detail (in-screen state) | closes detail | `BackHandler` closes detail | instant swap / instant swap, no preview |
| Food editor chat (`food_editor_chat`) | `close()`: discard dialog when a draft exists, ignored while saving | always-on `BackHandler` calls `close()` | fade / no preview |
| Catalog seed (`catalog_seed`) | pop | pop | fade / default predictive |
| Settings (`settings`) | pop | pop | fade / slide left, previous page still |
| AI setup (`ai_setup`, both draft variants) | pop, ignored while the key is busy | pop; first run uses a `BackHandler` with the same guard | fade / slide left (first run: no preview) |
| Health Connect (`health_connect`) | pop | pop | fade / slide left |
| Usage (`usage`) | pop | pop | fade / default predictive |
| Profile (`profile`) | pop, unsaved edits are lost without asking | same | fade / default predictive |
| Backup (`backup`) | ignored while busy | `BackHandler` swallows it while busy, with no feedback | fade / default predictive (none while busy) |
| Privacy (`PrivacyActivity`) | finishes the activity | finishes the activity | system cross-activity |
| Sheets (ActionSheet, CaptureSheet, review, report) | Close | M3 `ModalBottomSheet` closes first | M3 sheet predictive back |
| Dialogs (AlertDialog, PhotoViewer, Barcode nudge) | Cancel | dismiss, except while busy | none |

Why it looks inconsistent: the arrow always fades while the gesture slides on five routes and
cross-fades on the others; in-screen detail pages (My Foods food detail, Hydration detail)
swap with no animation either way; always-on `BackHandler`s (Food editor chat, Chat over Food
log, AI setup first run) turn off the preview so the page just disappears on release; and the
arrow calls `popBackStack()` directly, so a quick double tap (or an arrow tap while a gesture's
transition is still settling) can pop two levels, which the gesture never does. The survey
found no route where one back method targets a different page from the other when used once;
the "different place" report is most likely the double pop. Device check pending (NB-12).

### Requirements

- NB-01 **One transition for every page change: the fade** (revised twice on 2026-12-17).
  Every change of screen uses the one transition the bottom bar already uses: a short fade
  through, the old page fading out over 90 ms and the new one in over 150 ms, with no
  movement. That covers tab to tab, opening a page from a tab (Profile to Settings, Credits,
  Backup, a food editor, My Foods), and going back by the arrow or the system gesture. It is
  set once on the `NavHost` (`enterTransition`, `exitTransition`, `popEnterTransition`,
  `popExitTransition`, `predictivePopEnterTransition`, `predictivePopExitTransition`) and
  not per route, and in-screen detail pages use the same fade. No page slides, scales or is
  shown from the four corners. Withdrawn: the earlier 2026-12-17 horizontal slide, because
  the owner finds it odd next to the bottom bar and Settings, then Chat felt wrong with it,
  and the 2026-12-13 scale-down. The back gesture commits the same fade; the page does not
  follow the finger. Reduced motion follows NB-09. *(test: every route registered in the
  `NavHost` resolves to the shared fade spec, and none of its transitions uses an offset or a
  scale; a push, a pop and a tab-to-tab change all run the same fade)*
  Revised 2026-12-19 by spec 30 LK-74..76: the shared fade through is now 200ms in all
  (70ms out, 130ms in) with the incoming page scaling from 0.98 (LK-74); a row that opens
  its own page grows into it (LK-75); Profile and Settings subpages and the setup steps
  move on the shared X axis (LK-76). Every other page change keeps the one fade through.
  Implementation: all six NavHost transitions and Profile, Dashboard and My Foods detail
  switches share the 90/150 ms fade-through. Reduced motion disables it; the preview uses
  an inert outgoing snapshot. CI and device acceptance pending.
- NB-13 **Tabs and pages share the fade.** Superseded by NB-01 (2026-12-17): there is no
  slide anywhere, so a tab change and a page change look the same. Reduced motion follows
  NB-09. *(test: tab-to-tab and push or pop transitions have no horizontal offset)*
- NB-02 **Arrow and gesture do the same thing.** On every page the top-bar back arrow and
  the system back (gesture, three-button back, keyboard Escape where it already applies)
  call one handler per page, so they reach the same destination, run the same guards and
  show the same transition. A page that needs custom back handling gives that handler to
  both the arrow and the system back; there is no arrow-only or gesture-only logic.
  *(test: for each destination, a Compose UI test performs the arrow and, from the same
  starting state, `Espresso.pressBack()`/the activity's back dispatcher, and asserts the same
  resulting route, saved-state and visible page)*
- NB-03 **Predictive preview everywhere.** *(Revised 2026-12-17 by NB-01: the preview, where
  the platform shows one, is the shared fade, never a slide or a scale, and the page does not
  follow the finger. Everything else here stands.)* The gesture previews the page underneath on every
  page, including in-screen detail pages and pages with guards. Back handling uses Navigation
  Compose's built-in predictive pop or `PredictiveBackHandler`; a plain always-on
  `BackHandler` that intercepts without progress is not used on a page, since it removes the
  preview. Guards (NB-05, NB-06) apply on commit, not by blocking the preview. The app keeps
  predictive back on: it never sets `android:enableOnBackInvokedCallback="false"` and does
  not intercept back on the root page (NB-08). *(test: no `BackHandler` is enabled on a
  resting page with no open sheet, dialog, draft or busy state)*
- NB-04 **Close the top layer first, one per back.** Back closes, in order and one per
  press or gesture: the soft keyboard (system behaviour), an open menu or dropdown, the
  top sheet or dialog (M3 sheets and the chat menu drawer keep their own predictive
  animation), a selection or search field state that the page shows as a mode, and only
  then the page. Closing a layer keeps the page's draft, scroll and input (LK-21). A busy,
  non-cancellable sheet or dialog stays open and shows why (LK-27) rather than swallowing
  back silently. *(test: with the keyboard and an ActionSheet open on Food log, back closes
  the sheet and Food log remains; the next back leaves Food log)*
- NB-05 **Unsaved edits ask once, the same way.** A page with unsaved user input asks
  before leaving, with one shared dialog: title "Discard changes?", actions **Keep editing**
  (default) and **Discard** (`danger`). The same dialog appears for the arrow and the
  gesture; the gesture preview plays, and on release the page settles back and the dialog
  opens. Pages: Profile (changed name, photo, About me or targets), Food editor chat (draft
  text, photos or turns, replacing its own dialog copy only where it differs), AI setup
  (a typed but unsaved key), and any review or editor page that holds unsaved values.
  Back with nothing changed leaves at once. Discard never deletes saved data. *(test:
  Profile with an edited name shows the dialog for the arrow and for system back; Keep
  editing keeps the value; unchanged Profile leaves without a dialog)*
- NB-06 **Busy pages say why they wait.** While a page cannot be left safely (Backup
  restore or upload in progress, a key check, a save in flight), the arrow and system back
  both stay on the page and show the page's existing busy status or a short message such
  as "Wait for the backup to finish" (LK-27); neither swallows back silently. Operations
  that can be cancelled offer Cancel instead. *(test: Backup busy: arrow and system back
  both keep Backup and show the reason)*
- NB-07 **Deep flows unwind one level at a time.** Back pops exactly one page: Health
  Connect returns to Settings, Settings returns to the chat. A pop is accepted only from the
  page that is currently resumed, so a double tap, a tap during a running transition or a
  gesture right after a tap cannot pop two levels. Flows that deliberately return further
  (Backup restore finishing, Food log "open chat", AI setup returning to its draft) keep
  their existing explicit destinations and are not triggered by back. *(test: from
  Settings, then Health Connect, two rapid arrow taps leave the user on Settings)*
  The pop guard alone is Approved and built ahead of the rest of NB (2026-12-13, see
  decisions): every arrow, close or "done" pop goes through one helper that pops only when
  the page asking is still the top of the back stack. A page that is already leaving can
  still take a tap during its exit transition; that tap is ignored. Field report on
  v0.15.0: Food log, then its back arrow, then a quick tap on the chat's menu button
  (which sits where the Food log arrow was) popped the chat itself, the root page, and
  left an empty screen until the app was restarted. Back never empties the back stack.
  *(test: NB-07, on the real activity: Food log, back arrow, then a second tap on the
  leaving page's back arrow inside its exit transition leaves the chat showing)*
- NB-08 **The root behaves like Android.** On the chat page with nothing open, back leaves
  the app with the system back-to-home animation; the app does not intercept it, show
  "press again to exit" or pop to another page. The chat opened from Food log is not the
  root: its back returns to Food log (existing behaviour, now with the NB-01 preview).
- NB-09 **Reduced motion.** When the system "Remove animations" setting is on (animator
  duration scale 0), page changes are instant for the arrow and on gesture release; the
  gesture may still show the system's own preview. No page waits for an animation to
  finish before it accepts input (LK-21). *(test: with animations off, an arrow pop
  completes in the next frame)*
- NB-10 **Focus returns to the opener.** After a pop, accessibility and keyboard focus go to
  the control that opened the page left behind (the Settings row for Health Connect, the
  food row for a food detail), using the LK-21 return-target mechanism; if that control is
  gone, to the page's first heading. TalkBack announces the page title on arrival. The same
  applies to in-screen detail pages. *(test: open Health Connect from Settings, go back,
  and the Health Connect row is focused)*
- NB-11 **In-screen detail pages follow the same rules.** My Foods food detail and Dashboard
  Hydration detail either become `NavHost` routes or use the same transition and predictive
  handling as routes, so they are indistinguishable from route pages for back (NB-01..10).
  Moving them to routes is the preferred implementation.
- NB-12 **Acceptance.** The `ui-preview/` pages model no page-to-page motion, so LK-25's
  preview step covers only the NB-05 dialog and NB-06 messages. Before this is marked Built: on a physical Android 15+ phone, for every row of the table above,
  check arrow and gesture land on the same page with the same transition, cancel a gesture
  half-way and see the page return untouched, check rapid double taps, an open keyboard,
  an open sheet, unsaved Profile edits, a busy Backup, Remove animations on, and TalkBack
  focus after return. Record the results in the release notes for the version that ships it.

DESIGN.md Motion ("From Settings, AI setup, and Health Connect, the predictive back gesture
slides the current page left...") is updated with the code to describe NB-01.
Built 2026-12-29: one handler per page for the arrow and the system back (`PageBackHandler`, a
`PredictiveBackHandler` that commits on release, NB-02, NB-03, NB-11); a busy Backup, purchase,
voucher, save or reply says why it waits (NB-06); each page is announced by its title and the row
that opened it gets focus back (NB-10). NB-04, NB-05, NB-07, NB-08 and NB-09 already held through
the shared sheets, the discard dialog, `popFrom`, the tab trail (NV-14) and `NavMotion`. The food
editor chat keeps its own words in the discard dialog, since it also ends an AI chat. NB-12 is
the phone check. Architecture impact (ARCH-01): none.
Terms: no change (navigation and motion only; no new feature, data flow, AI output or
third-party service; TM-04).

NB-05/06/10 draft browser prototype: shared discard dialog for changed Profile, typed AI key and food editor draft, same Back/Escape handler, busy reason and page-opener focus on pop. Unchanged pages exit directly. NB-12 explicitly limits the browser prototype: native predictive preview, gesture parity, transition animation and physical Android 15+ acceptance remain outstanding. Draft, not production implementation.

## PR-11..14 Profile refinement (Approved 2026-12-14)

- PR-11 **Identity and read-only information.** Center the avatar and committed name (fallback “Add your name”) and plain copyable muted email. The photo edit icon opens the existing photo picker flow, with a 48dp accessible target named Change photo; Remove photo is accessible inside the edit menu, not as a persistent header link. Do not alter storage or identity semantics. Existing photo updates may be persisted immediately on Android; form Save applies to the unsaved form fields.
- PR-12 **Purposeful form groups.** Personal information: editable Name, optional Birth year and Sex, existing Goal/activity context as supported by the underlying model. Daily nutrition goals: calorie and protein targets with visible kcal/g suffixes; retain Food preferences, Anything else and Dashboard targets (mL and steps). Keep the concise visible disclosure before the optional AI context: “Optional details stay on this phone until sent with a food chat to Claude to personalize estimates and suggestions.” Name, photo and email are not sent as profile context. Preserve existing fields, validation, preference actions and data contracts; do not introduce a new activity model as a visual change.
- PR-13 **Responsive forms.** 16dp page gutter, 24dp between groups and 12dp between fields. Pair Birth year/Sex and Calories/Protein only when available width is at least 360dp/px and font scale is normal (stack on narrower or enlarged text); maintain functional field outlines, explicit labels and unit suffixes. Plain read-only text, not disabled-looking input, is the app-wide convention for non-editable identity/value displays; preserve copyability where required.
- PR-14 **Pinned Save changes.** Keep Save changes in a fixed bottom action area above navigation/keyboard insets. Enable only for changed, valid form values while not busy; no idle warning for unchanged data. Preserve failure feedback and drafts; do not enable duplicate writes. Back asks for confirmation if unsaved edits exist, with Keep editing and Discard. Already persisted photo changes are not undone by discarding form edits. Native predictive-back transition work remains separate (NB). Test unchanged, edited, reverted, invalid, saving, failure/retry, copyable email, photo actions and narrow/large-text layout in preview and Android.

Implementation: canonical preview and native Profile header, selectable email, grouped forms, responsive pairs, visible units, pinned dirty-save footer, native form discard guard and preview regression checks. Native photo storage remains immediate as before; browser photo fixture remains staged until Save. Existing Goal (native) and Activity level (preview fixture) remain unchanged pending separate model-parity review. CI and device acceptance pending; no Terms or data-flow change.

## PR-16..18 Profile overview and sub-pages (Approved 2026-12-17)

Requested by the owner because Profile was growing long. Supersedes the single-page layout of
PR-05 and the group list in PR-12; PR-11, PR-13 and PR-14 still apply to each sub-page.

- PR-16 **Overview and sub-pages.** The Profile tab opens a short overview: the identity header
  (PR-11) and three rows, each with a one-line summary: **Personal information** (for example
  "Born 1990 · Lose weight", or "Not set"), **Daily targets** ("2,000 kcal · 90 g protein ·
  2,000 mL · 8,000 steps", leaving out unset targets) and **Food preferences** ("Vegetarian ·
  1 allergy", or "Not set"). The gear for Settings stays in the header. A row opens its page
  inside the Profile tab: a Back arrow returns to the overview and the tab bar stays. The
  overview has no Save. Personal information holds Name, Birth year, Sex and Goal, and from
  2026-12-21 the optional Weight (kg) and Height (cm) used only for the automatic calorie goal
  ([41](41-calorie-goal.md) CG-16a; local, not in the summary, not sent to Claude). Food
  preferences holds the chip groups, Country, Foods I avoid and Anything else (MP-01, MP-61).
- PR-17 **Daily targets.** One group replaces Daily nutrition goals and Dashboard targets:
  Calories per day and Protein per day (a pair, PR-13), Fluids per day (mL), Steps per day and
  **Glass size** (ST-20: 200, 250 or 300 mL chips, or a typed value within DH-10's limits, with
  the same reason text when it is invalid). Glass size is saved with the other targets and no
  longer saves instantly. After Glass size, **Water reminders** (DH-28): a switch, and while it
  is On a start time, an end time and an interval of 1, 2 or 3 hours. Unlike the targets, these
  save instantly and are outside the shared draft of PR-18; the Fluids per day field above
  also stops the reminders for a day once met (DH-30).
  Amended 2026-12-21 (spec 41): Calories per day gains an **Automatic** or **Fixed** choice
  (CG-11..CG-13). Fixed is the existing field; Automatic shows today's worked-out goal, its
  breakdown and the estimate wording. Calories then takes the full width and is no longer
  paired with Protein. The PR-16 summary shows the automatic number as "1,940 kcal (auto)".
  Amended 2026-12-23: one Automatic or Fixed choice at the top of the page covers calories and
  protein ([44](44-protein-target.md) PT-12..PT-14, summary "120 g protein (auto)");
  Personal information gains **Strength training** (PT-01); and its Weight and Height fields
  show Health Connect readings ([41](41-calorie-goal.md) CG-23..CG-27).
- PR-18 **One draft, one Save.** All three pages share one set of unsaved edits for the visit.
  Each page has the pinned Save changes (PR-14), which saves every edited field on any page.
  Leaving a sub-page by Back, or Profile by another tab, with unsaved edits asks Keep editing or
  Discard; Discard drops the edits on all pages. Moving between the overview and a page keeps
  the edits. Photo changes stay immediate (PR-15).
- PR-19 **Dashboard entry (amended 2026-12-18).** On the Dashboard, a **Set target** link and
  a **Daily targets** icon button (Material Symbol `flag`) in the Today header open the Daily targets page
  as a page of the Dashboard tab, not of Profile. It is the same page with the same fields,
  checks, pinned Save changes (PR-14) and discard question (NV-06); the draft belongs to that
  visit and is separate from any Profile draft. Back, Save and a Dashboard tab tap return to the
  Dashboard; tapping another tab with unsaved edits asks first. The Profile tab is never changed by
  it: tapping Profile afterwards shows Profile's own remembered place (NV-14). The Dashboard still
  never edits a target itself. The pencil is gone, because a pencil reads as editing in place.
  With the automatic calorie goal on and inputs missing, **Add your details** takes the place
  of **Set target** for calories and opens the same page ([41](41-calorie-goal.md) CG-10).
  *(test: Dashboard, Daily targets, Back lands on Dashboard; Dashboard, Daily targets, Profile
  shows the Profile overview; Save returns to Dashboard with the new target shown)*
- PR-20 **Terms impact: none.** Layout and navigation only; the same data is stored, backed up
  and sent as before (PR-07, HX-05). *(tests: overview rows and summaries; each page shows only
  its fields; edits persist across pages; Save saves all pages' edits; Discard clears them all;
  Daily targets includes Glass size and Settings does not; Dashboard Set target and Daily targets
  open Daily targets)*
- PR-21 **Sign out at the bottom of the Profile overview** (approved 2026-12-17). Below the
  three rows (PR-16) sits a **Sign out** action: a plain text row, 48dp high, in the style of
  the existing sign-out confirmation, with no icon tile. It opens the same confirmation as
  before ("Sign out of Ahaarly?") with focus on Cancel (GA-06, LK-21); a confirmed sign-out
  behaves as before (session cleared, local data kept). It shows on the overview only, not on
  the three pages, and with unsaved Profile edits the existing question (PR-18) comes first.
  *(tests: the overview ends with Sign out; the confirmation focuses Cancel; unsaved edits ask
  first)* Terms impact: none; the same action in a new place. No architecture impact.

PR-15 (Approved 2026-12-14): the avatar edit affordance opens a small action sheet with Change photo (or Replace photo when set) and Remove photo only when a photo exists. The replace action opens the existing picker; removal uses the existing photo update path. No persistent Remove photo link on Profile. Preserve accessible names, busy guard, cancel and existing persistence semantics (native immediate, preview staged). Implemented in preview and Android; existing picker and persistence paths retained. Visual review passed; unit CI rerun and physical-device acceptance pending.

PR-14 / LK-21 Profile discard focus slice: safe keyboard entry on Keep editing; cancellation (including modal Back) preserves unsaved values and returns keyboard focus to the stable Profile Back control on Android. The canonical preview returns to the initiating Back control or focused field for Escape. Explicit Discard retains existing navigation and persistence semantics. Android and browser regression coverage added; CI and physical-device/TalkBack acceptance pending. NB predictive navigation remains Draft and unchanged.

PR-15 / LK-21 photo focus slice: retain the avatar edit opener across photo actions, the selection sheet, external picker result (including cancellation), and any immediate photo write. The shared sheets stage keyboard focus on Close; restore the avatar action when the chain is settled, with the Profile Back control as fallback. Preview already preserves opener ownership across replaced sheets; regression coverage now checks cancellation, selection and removal. Native test simulates activity-result and write completion; physical system-picker/TalkBack acceptance and CI pending. Existing picker, permission and native-immediate/preview-staged persistence contracts unchanged.

## Large screens and shortcuts (NV-17..NV-18, approved 2026-12-25; NV-17 built 2026-12-27, NV-18 2026-12-29)

- NV-17 **Every window size works.** Ahaarly targets Android 17 (API 37). On screens 600dp or
  wider Android now ignores an app's orientation and resizing limits, and there is no opt-out
  ([Android Developers](https://developer.android.com/blog/posts/prepare-your-app-for-the-resizability-and-orientation-changes-in-android-17)),
  so tablets, foldables and split screen already show the app at any shape. The spec said
  nothing about it. These rules use the size of the app's window, not the device.
  - **Under 600dp wide:** as today.
  - **600dp or wider:** the bottom bar becomes a navigation rail at the start edge, with the same
    five destinations, order, icons, labels and rules (NV-01, NV-02, NV-15). Content keeps its
    640dp centred column in the space left (LK-38). Sheets and dialogs are at most 640dp and
    560dp wide, centred. **Default:** no two-pane layouts yet.
  - **Under 480dp high** (a phone on its side, a small split window): page bands scroll away as
    now; while the keyboard is open the totals strip and the tab bar hide, so the message I am
    typing and the text field stay visible (an exception to NV-Q3); sheets open at full height;
    pinned actions stay pinned. The camera sheet keeps its shutter reachable: its controls stand
    beside the view here, and the view never grows past what leaves them in sight. A window both
    short and 600dp wide keeps the rail, which takes no height from the text field.
  - A page with a fixed part above its list (the Meal plan's day, tabs and table) scrolls that
    part with the list where the page has less than 600dp of height, or more at larger text, so
    its text field and buttons are always in reach.
  - The app locks no orientation. Turning, folding or resizing keeps the tab, scroll position,
    open sheet, typed values, staged photos and a running reply (UC-14).
  - **Default:** a fold's hinge is not treated specially.
  *(test: rail or bar by width; typed values and an open sheet survive a size change. Device or
  emulator check at 360 x 640, 640 x 360, 600 x 960, 960 x 600 and 840 x 1180dp and in a
  half-height split: no clipped text, no unreachable action, 48dp targets)*
- NV-18 **Shortcuts on the app icon** (built 2026-12-29). Long-pressing the launcher icon offers **Log food** (today's
  chat with the keyboard open), **Take photo** (today's chat with the camera sheet), **Scan
  barcode** and **Add water** (the DH-44 sheet), in that order, with the app's own icons
  (IC-03). Each opens its screen and does nothing else; nothing is logged or sent. Not signed in
  or setup unfinished: the app opens where it would anyway, and the shortcut is forgotten.
  The app sets them when it starts, so they show from the first time it is opened. Android would
  close the running app, and an open editor, for shortcuts listed in the manifest.
  Home screen widgets stay out of scope ([00](00-product.md)). *(test: each shortcut's
  destination, signed in and signed out; Back goes to Chat)*
- NV-17..NV-18 Terms impact: none. Architecture impact (ARCH-01): none; the shortcuts open
  existing screens inside the app ([40](40-security.md) SEC-18).
