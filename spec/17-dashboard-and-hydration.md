# 17 Dashboard and hydration

Status: Approved (DH-54..58 weekly calorie balance on Last 7 days approved and built 2027-01-01 in the app and preview, phone check pending; DH-35b app-added drink row and the DH-35a change approved and built 2027-01-01 in the app and preview, phone check pending, with the DH-35b point 4 word amendment of the same day approved, not built; DH-05a whole-day step reads approved and built 2026-12-31, phone check pending; DH-51 drink undo built 2026-12-26 in the app and preview, phone check pending; DH-52 number entry approved 2026-12-25, built 2026-12-27; DH-44..50 drinks recorded in chat approved 2026-12-22, built in app and preview, device acceptance pending; DH-09b automatic protein target, spec 44, approved and built 2026-12-22; DH-34..39 drinks count in hydration by default and DH-40..43 View drinks card layout approved and built 2026-12-21 in the app and preview, device acceptance pending; DH-09a automatic calorie goal in target history, spec 41, Approved and built 2026-12-21, device acceptance pending; ND-01 and DH-17..19 implemented; MP-38 Today's plan panel removed 2026-12-18 (DH-26); DH-20 Activity refresh implemented 2026-12-11; DH-16/RSI-05 explicit hydration write receipt reconciliation implemented; LK-27 Add/Edit drink Save reason implemented; regression CI and device acceptance pending) DH-27 (one 24dp rhythm on Today and Last 7 days, selector 12dp under the band) built in native and preview on 2026-12-20 (JVM and preview tests passed; device acceptance pending).

The Dashboard answers four questions at a glance. How much have I eaten? How much protein
have I logged? How much have I had to drink? How much have I walked? It shows progress
against my own targets today and how those same measures changed over the past seven days.

## Screens and navigation

- DH-01 **Dashboard** is the first bottom tab (NV-01, NV-08). The dashboard opens on
  **Today** and follows the current food day even when opened from an older chat. Leaving
  it switches tabs and keeps the chat draft (NV-02).
- DH-02 **Today** shows four figures in three groups. **Nutrition** shows calories and protein
  against their targets, plus logged carbs, fat and fiber. **Hydration** shows total fluids
  against the target and **Add drink**; the plain-water subtotal (DH-11) is on **View
  drinks** (DH-14), not on the card (DH-19). **Activity** shows steps and their target.
  Show the logged amount against the target, for example **1,450 / 2,000 mL**, and the
  amount remaining below target. Show **Set target** if one is missing. Calories use neutral
  language such as **150 kcal above target**. Protein, fluids and steps can show **Target
  reached**. Values above target remain visible even when the progress bar is full.
  Put calories and protein together at the top, with secondary nutrients below them. Group
  drink logging and activity in separate cards. The eye icon for details is the trailing
  action on every Dashboard card that offers it. In the Hydration header, put the
  **Add drink** plus immediately before the **View drinks** eye. Both have accessible
  labels and tooltips.
  The period selector is the only header context above the overview cards.
- DH-03 **Last 7 days** shows today and the previous six food days. Show seven daily bars
  per measure for calories, protein, fluids and steps.
  Mark today's value **So far** and show the target for each day that has one. Selecting a
  bar or its date highlights that date across charts and shows its actual, target and difference
  directly below each chart (moved into the card's summary row by DH-25). Keep **Open food log** and nutrition details available for nutrition,
  and **View drinks** for fluids, as header icons (DH-25). Each chart has an expandable **Daily values** list for TalkBack
  and large text. Missing data appears as a gap with a text label.
- DH-04 Weekly insights use completed days with data. Show the mean and coverage together,
  such as **6,820 steps per day across 4 of 6 completed days**. The calories card shows a
  weekly balance in place of the mean (DH-54..57, approved 2027-01-01). For protein, fluids and steps,
  show how many completed days met the target out of the completed days with both data and a
  target. With no eligible days, leave the count and mean unavailable as applicable. Today is
  visible in the chart and excluded from those calculations until the food day ends. Nutrition
  and hydration averages describe amounts logged. A day with a log can still be incomplete.
- DH-05 Use the midnight-to-midnight local food day (DC-03, amended 2026-12-31) across all three groups. Group
  locally logged entries by saved food date and query steps for the whole of that day in the
  phone's current time zone (DH-05a). Refresh the view after saves,
  on return to the foreground, and when the food day or time zone changes. Navigating across
  time zones preserves the saved dates of local entries.

- DH-05a **Steps are read for the whole day** (built 2026-12-31, phone check pending). Every step and active
  calorie read (Dashboard, refresh, the calorie goal, Claude's summaries) asks Health Connect for
  local 00:00 to the next local 00:00, also for today: never from 04:00 and never only up to the
  current time. *(Why: some apps save a day's steps as one record from 00:00 to 23:59; a
  community report from about 2024 says Samsung Health does. Health Connect counts only the share
  of a record inside the time asked for, so 8,000 such steps read at 18:00 from 04:00 came out as
  about 4,667.)* Ahaarly shows Health Connect's own total and does not add up apps, choose a
  source or scale the number. A count can still differ from another app's when Health Connect has
  not received its latest steps, ranks another source higher, or has that source removed from its
  list. *(test: the bounds for today and a past day, and on a DST change; a 00:00 to 23:59 record
  counts in full at any hour)* *(device: with Samsung Health connected, today's steps equal
  Health Connect's own total for the day at two different hours)* Terms impact: none.
  Architecture impact (ARCH-01): none.

## Sources and targets

| Measure | What counts | Target |
|---|---|---|
| Calories and protein | Confirmed Ahaarly Food log entries plus nutrition from other Health Connect apps when connected | Existing daily targets in **Profile**; calories may be the automatic goal ([41](41-calorie-goal.md)) |
| Carbs, fat and fiber | The same local and Health Connect entries. Show the sum of the reported values with no extra label (DH-19); leave wholly unreported values blank | — |
| Fluids | Confirmed Ahaarly drink volumes plus hydration from other Health Connect apps when connected. Plain water is a subtotal of identifiable local entries | Optional daily fluid target in mL |
| Steps | Health Connect's `StepsRecord.COUNT_TOTAL` for the food day | Optional daily step target |

- DH-06 Dashboard totals combine confirmed local entries, including entries awaiting sync,
  with other apps' records from Health Connect when the corresponding read is enabled and
  granted. Exclude proposals, pending deletions, and all Ahaarly-origin Health Connect copies.
  Exclude any external record with the same app-qualified record ID if returned twice. Count
  distinct records as logged and label sources in the nutrition and drink details so a meal or
  drink recorded independently in two apps is visible. External records are read-only and stay
  out of chat and backups. The dated Food log retains its separate external nutrition section
  (HC-14). Sum only reported amounts per nutrient and show the available nutrients using the
  existing catalog. Preserve explicit zeros. Health Connect hydration records lack a beverage
  label, so show their volumes under the source app and omit them from the plain-water subtotal.
- DH-07 Today and Last 7 days offer independent Health Connect connections for steps, external
  nutrition and external hydration. Each is off until enabled on the dashboard or in Settings >
  Health Connect. Use the existing nutrition read permission and request only the read permission
  relevant to each connection. These controls are independent of Claude sharing (HX-01) and
  hydration writes (DH-16). Read in the foreground for the displayed seven days. Aggregate
  step totals through Health Connect's overlap handling. Distinguish disabled, permission
  removed, Health Connect unavailable, empty and retriable read errors for each metric. Failed
  or disconnected sources leave local totals usable and labelled. Show source names and
  connected data in the detail pages. On overview cards, show source status when action
  is available or a changing condition needs explaining. Dashboard calculations work
  on the device without a Claude key. [Android step tracking](https://developer.android.com/health-and-fitness/health-connect/features/steps) · [Health Connect aggregation](https://developer.android.com/health-and-fitness/health-connect/aggregate-data)
- DH-07a **No connection flash on open.** "Not checked yet" is its own state, never shown
  as disconnected. Until the app knows a source's state (saved setting read, Health Connect
  availability and granted permissions checked), its card shows no **Connect**, permission,
  unavailable or error message. Local totals render at once. Each Health Connect figure
  holds its final size with a neutral placeholder of the same height until it has a value
  or a settled state, so nothing above or below it moves (no layout shift). Only a settled
  state (DH-07: disabled, permission removed, unavailable, empty, read error) may show an
  action, and it shows in the card header (DH-17), never as a line in the card body. *(Observed: on first open the cards briefly show **Connect**, then it disappears
  once the check returns.)*
- DH-07b The connection check does not wait for the dashboard. The app checks availability
  and granted permissions at app start and on return to the foreground, off the main
  thread, and keeps the last result in memory; the dashboard starts from it and refreshes
  in the background. A change found by the refresh (for example a permission revoked in
  Health Connect) updates only that card's message, in place. *(test: a dashboard state
  built before the check finishes contains no Connect action)*
- DH-17 **Connection state lives in the card header, as one icon.** On Today and Last 7
  days alike, a card that reads from Health Connect (DH-07) shows its source state as one
  icon button in the header, placed before the card's other header icons (Add drink,
  View details), so its appearing or going away moves nothing else. With a 48dp target and a
  content description and tooltip:
  - **Connect** (`link`, `accent`): the source is off or its permission was removed. Tapping
    it turns the source on and asks for that read permission (DH-07). Once granted, the icon
    goes away and the figures fill in, in place.
  - **Read failed** (`status_failed`, `warning`): tapping it retries the read.
  - **Health Connect unavailable** (`link_off`, `muted`, added to the icon manifest, IC-02):
    tapping it shows one line saying why, in a snackbar.
  - Connected and read, or not checked yet (DH-07a): no icon.
  Status lines such as "Connect Health Connect to see steps" are no longer drawn in the card
  body on either tab. *(test: no dashboard card body holds a connection or permission
  message; the header icon follows the source state)*
- DH-18 **A card is only as tall as its content.** No card reserves blank space for a
  status line, a message that may appear, or a fixed height; the space under the last row
  of a card is its normal padding, on Today and on every Last 7 days chart card. The DH-07a
  placeholders hold only the figures themselves. Figures that come only from Health Connect
  (steps) show "—" in `muted` and an empty meter track while the source is not connected,
  in the same size as a value, so connecting fills them without moving anything. Figures
  with local data (calories, protein, carbs, fat, fiber, fluids) show the local totals as
  normal. *(Observed: the Nutrition and Hydration cards end in a large empty area.)*
- DH-19 **No extra notes on the overview cards.** The fiber tile (and carbs and fat) shows
  its value with no "Logged" label under it, even when only some entries reported it. The
  Hydration card shows fluids, the target, the meter and the remaining amount, and nothing
  under them: the "N mL plain water logged in Ahaarly" line moves to **View drinks**. The
  same applies to the matching Last 7 days cards. Source names and partial reporting stay
  on the detail pages (DH-07, DH-06).
- DH-20 **Refresh today's steps.** The Activity card on Today has a trailing refresh
  icon (the same 48dp action target, tooltip and accessible label as View nutrition /
  View drinks). Keep the existing source-state icon before it. Refresh is enabled when
  step reading is connected (including a recoverable read failure), disabled while
  checking/refreshing or disconnected. On tap immediately show in-place progress and
  read only Health Connect's aggregate steps for the whole current food day (current
  zone; DH-05a). Do not request nutrition, hydration, AI or
  Health Connect writes. Preserve the last displayed count during a same-day refresh,
  update it and its target meter as soon as the read completes, and preserve previous
  days' step values. A successful empty result is no data, not zero. Recheck availability,
  permissions and source opt-in; clear cached counts if access is lost. On a transient
  read failure show retry feedback and retain the last known count (clearly marked by
  the error state). Prevent duplicate taps and stale periodic reads from overwriting the
  manual result; do not apply results for a different food day/zone. Existing automatic
  refresh and Last 7 days behavior remain. The action reads what Health Connect has
  received, not a forced wearable sync. *(test: today-only bounds, empty/failure,
  permission changes, duplicate and overlapping refreshes; device acceptance: icon,
  progress and current count)*
  Follow LK-19a: at least 600ms visible manual progress, then a short snackbar reporting
  updated, unchanged, no data, or error. Background reads remain quiet.

- DH-08 Keep all four optional targets editable in **Profile** and link to them from the
  dashboard. Keep the user's existing calorie and protein targets and their validation. Accept
  positive whole numbers for fluids and steps. Let the user clear any target. The targets for
  fluids and steps stay local. The existing sharing behavior for calories and protein follows
  HX-05.
- DH-09 Track the food day a target was set, changed or cleared. A change applies to the current
  food day and later days, with the last saved value applying if it changes twice that day.
  Earlier dates keep the targets effective then. When upgrading, use current Profile targets
  from the first day the dashboard is available and show older dates as **No target recorded**
  if there is no target history. Profile and Dashboard use the same stored targets.
- DH-09a **Automatic calorie goal (spec 41, approved 2026-12-21).** With Automatic on, the
  calorie target for a food day is worked out on the phone once per food day and recorded in
  this history with a marker that it was automatic (CG-09, CG-16). The DH-09 rules still
  apply: the last saved value for a day applies, a day with no entry takes the latest earlier
  one, and past entries are never recomputed. Today's card shows no control for
  it (2026-12-23, CG-16); **Add your details** replaces **Set target** while inputs are
  missing (CG-10).
- DH-09b **Automatic protein target (spec 44, approved and built 2026-12-22).** With protein
  on Automatic, the same history keeps its target with its own automatic marker, and the
  protein card shows no control for it either (PT-11, PT-17, PT-18).

## Logging drinks

- DH-10 **Add drink** opens a sheet with **Water** preselected, a beverage selector, and
  **250 mL**, **My bottle**, and **Custom amount**. The **My bottle** preset uses a single
  user-set capacity and offers to set it on first use. The sheet allows a full or half bottle,
  or entry of the amount actually drunk in mL. The sheet's chips and fields show the drink,
  volume, day and time before **Save**. No sentence under them repeats those values or says
  where the drink is saved or synced (2026-12-30). Today defaults to now. On an earlier day's
  drink detail, use that day, show it in a **Food day** field and ask for the time. A drink can be logged at or before the current time. Manual and
  chat entries require a finite volume above zero and within Health Connect's 100 L per-record
  limit. Flag out-of-range values in the review. [Health Connect hydration volume range](https://developer.android.com/reference/android/health/connect/datatypes/HydrationRecord.Builder)
- DH-11 The hydration total counts the consumed volume of plain water and explicitly logged
  nonalcoholic drinks, including black coffee and unsweetened tea. Alcohol and moisture in
  foods such as fruit or soup are outside this total. A 500 mL water bottle plus 200 mL black
  coffee gives **700 mL fluids**, of which **500 mL** is plain water. Use the actual portion
  consumed. Changing the saved bottle size affects future entries.
- DH-12 Chat can propose a hydration-only row for **I had 200 mL black coffee** or **I
  finished my bottle**. The app resolves **my bottle** against the preset. If the bottle
  or amount is unclear, ask for the capacity and amount consumed, or accept a clearly
  identified capacity from the current context and an explicit consumed portion. A bare
  **coffee** or **bottle** without a known consumed amount does not create a volume. Preserve
  the existing food-day rules for **yesterday** and for retrying the same turn (spec 14).
  The review shows the drink, consumed volume and date/time before anything is logged.
  Every drink in a proposal states its volume or `null`; a drink without a usable volume
  goes back to Claude to ask, never to an app-written question (SK-12, SK-13, SK-06).
- DH-12a Proposal drink editing and removal follows CF-04a: compare the opened snapshot and unresolved proposal in the local transaction, keep input on failure, and never sync an unconfirmed drink. Linked food edits/removals are atomic with their proposed drink.
- DH-13 A drink with nutrition to log, such as a milk coffee, can have a nutrition row and a
  linked hydration row in the same review. Save the pair in one local transaction. The
  nutrition row contributes nutrients and the hydration row contributes volume once. Record
  black coffee and water as hydration-only by default. When the drink is already logged,
  connect the hydration row to the explicitly identified Food log entry instead of creating a
  second food entry. Never create hydration entries by scanning old food or chat logs.
- DH-14 **View drinks** lists a selected day's drinks by time and lets the user edit or delete
  them. Put the Sync existing drinks refresh icon (only when hydration sync is enabled)
  and Add drink plus, in that order, in the date summary card header. Both have 48dp
  targets and tooltips; remove their redundant body buttons. Sync opens the existing
  review of eligible records across days, never writes on icon tap, and reports the
  empty review when all are synced. Keep independent read-source and row retry actions. A linked drink represents one event. Edits to its date or time affect both parts. Edits
  to a food serving expressed in volume update the linked fluid volume in the review. For
  servings with no volume conversion, keep the reviewed amount editable. Deleting the food
  entry reviews and removes the linked hydration entry too. Removing just the linked fluid
  volume leaves the food entry. A repeated save or retry of one approved operation keeps the
  same identifiers and contributes one volume to the total. The card layout is DH-40..43.

## Storage, sync and privacy

- DH-15 Persist each drink with a stable ID, saved food date, consumed instant and offset,
  label, category, volume in mL, optional link to a food entry, and sync state. Allow at most
  one hydration entry per linked food entry. Preserve the last reviewed volume as entered,
  independent of the bottle preset. Back up local drinks, the bottle size and target history
  through spec 09. Older backups restore with no drink history and unset step and fluid
  targets. Apply the same migration rule as DH-09 to any restored calorie and protein targets
  with no dated history. Restore makes no Health Connect writes.
- DH-16 **Sync hydration to Health Connect** is off until enabled in Settings > Health Connect.
  Request `WRITE_HYDRATION` at that point. The review shows the volume and time approved
  for sync if enabled. Map each approved drink to one `HydrationRecord` using the consumed
  time as the start of a short, positive interval and the stable drink ID as the client record
  ID. Increment the version for edits and retry failures without creating a duplicate record.
  Save locally when Health Connect is unavailable or permission is denied. Show the sync
  status and allow a foreground retry of reviewed writes and deletions. Enabling sync offers a
  reviewed **Sync existing drinks** action. Turning it off pauses writes and removals. Local
  edits or deletes of previously synced drinks show that the Health Connect copy still needs
  updating, and retain enough state to retry after sync is reenabled. Health Connect hydration
  reads use their own control under DH-07. RSI-05 explicit retry reconciles previously
  attempted hydration writes only with that read control enabled, existing permission
  and the seven-day read bound. Owned matching ID/version, time, offsets and volume
  settle the pending receipt; conflicting equal/newer receipts remain pending with a
  reason. Missing, older or unreadable receipts use the stable-ID/version upsert.
  No inference of deletion from absence; deletion retains the same-ID retry.
  Update the privacy screen to cover these controls. [Android HydrationRecord](https://developer.android.com/reference/kotlin/androidx/health/connect/client/records/HydrationRecord) · [Writing data to Health Connect](https://developer.android.com/health-and-fitness/health-connect/write-data)

## Acceptance

- For DH-01 to DH-03, open Dashboard from a historical chat with an unsent draft. Check it shows
  today's totals, then select a previous day in Last 7 days and open that day's Food log or
  drinks. Navigate back and check the chat and draft are still there. Check that large text and
  TalkBack expose the date, value, target and missing-data state for each chart point.
- For DH-07a and DH-07b, cold-start the app with all three sources connected and open the
  Dashboard at once: no **Connect** or permission message appears at any point and no card
  jumps. Repeat with one source disconnected: its **Connect** icon appears in the card
  header without moving the cards or the other header icons; tap it, grant the
  permission, and check the icon goes away and the figures fill in, in place. On both tabs,
  no card ends in blank space, the fiber tile has no "Logged" label, and the Hydration card
  has no plain-water line. Revoke a permission in Health Connect, return to the app, and
  check only that card's message changes.
- For DH-04 to DH-06 *(test)*, log 500 mL water and 200 mL black coffee at 23:59, another drink at
  00:00, and a zero-calorie food entry. Verify day assignment and distinguish a measured zero,
  an empty day, a partial day, pending deletion, and a local save awaiting sync. Verify the
  seven dates, the completed-day denominator and the goal achievement count with gaps.
- For DH-07, grant dashboard step access without turning on Claude sharing. Read steps with two
  overlapping sources and verify the result matches the Health Connect aggregate. Revoke the
  permission, test a read error, and verify local logs remain usable. Read external nutrition
  and hydration, verify their sources, and check that Ahaarly copies never increase the totals.
- For DH-08 to DH-09 *(test)*, set a new target today, change it twice, and clear it the following
  day. Check that older dates keep their target or show that none was recorded.
- For DH-10 to DH-14 *(test)*, verify full and half bottle amounts, coffee with and without a known
  volume, and one mixed drink with both rows. Cancel before save, then save and retry. Edit the
  mixed drink's time and amount, delete both parts through the Food log, and verify totals and
  records agree after each step.
- For DH-15 to DH-16 *(test)*, restore an older backup and a backup with drinks and goals. Verify
  restore leaves Health Connect alone. Retry after a denied or failed write, then edit and
  delete the same drink and check Health Connect has one version and then no record. Exercise a
  partial sync failure on a mixed drink and verify local totals stay accurate.

## Implementation order

1. Add dated targets and the Dashboard Today and Last 7 days views using local food and
   Health Connect steps, external nutrition and external hydration.
2. Add drink storage, manual logging with the bottle preset, and hydration totals.
3. Extend the chat review for drink proposals and linked food entries. Add hydration sync
   and verify backup, restore and retry before release.

Exercise minutes, active calories, weight trends and other health measures can be considered
after these daily measures are in use.

DH-17..19 acceptance: `DashboardTest` covers connection action mapping, suppression
of premature Connect prompts, disconnected-step placeholders and preservation of
local totals. Inspect Today and Last 7 days on a device for header alignment,
content-driven card height, empty meter, and absence of redundant notes. The
plain-water subtotal stays on View drinks.


## Today's plan (MP-38, removed)

Removed 2026-12-18 (DH-26). Meal planning has its own tab (MP-60), and the owner does not
want it on the Dashboard.

## Interaction polish integration (planned)

LK-20..25 (spec 30): keep Activity refresh and drinks controls in stable, labelled 48dp slots, retain existing LK-19a and DH-20 behavior, keep existing values while checking, and disclose details in place where helpful. Distinguish drink saved locally from Health Connect sync. Keep frequent logging and date navigation quiet; one primary next action per section. Preview no-data, unchanged, failure/retry, fast refresh and large text/reduced motion.

Button microinteractions (LK-26..32): reuse refresh and add-drink controls, honest updated/unchanged/error states, scoped unavailable reasons and native motion; no new achievement rewards or frequent haptics. Any metric/detail transition is optional and must preserve return scroll and semantics.

LK-27 Add/Edit drink slice: Save stays disabled with the first blocker shown beside it (bottle capacity, amount, food day, time, future time), in the same words as the CF-04a drink proposal editor. One check drives both the reason and Save, and the preview uses the same order. A blank name for another drink falls back to the drink type on both surfaces. CI and device/browser acceptance pending.

DH-20 browser preview adds retained same-day count during refresh, explicit updated/unchanged/empty/failure fixtures and no count when access is unavailable. Synthetic only; real overlapping periodic reads, zones and device acceptance remain Android checks.

## DH-21..24 — Dashboard summary hierarchy (Approved 2026-12-14)
- DH-21: Today and Last 7 days use borderless filled metric cards (surfaceRaised, 16dp radius/padding); plain 20dp accent header glyphs, no decorative tile. Details use muted trailing chevrons, not eye icons. Preserve distinct 48dp add, refresh and source actions. Period picker remains at least 48dp per target, with compact padding. Maintain light/dark contrast, 16dp page gutters and accessible responsive wrapping.
- DH-22: Today prioritizes actual value, unit, progress and a concise target/difference line (e.g. “of 2,000 kcal · 885 kcal left”). Keep no-target action, no-data versus zero, target exceeded/reached, and disconnected/failed states distinct. Carbs, fat and fibre are a plain aligned secondary metric row, without nested tiles. Steps follows the same hierarchy, retains refresh, previous usable count during refresh, source actions and feedback (DH-20). Never invent steps or show missing data as zero. Use existing series colours consistently; no change to calculations.
- DH-23 *(Superseded 2026-12-18 by DH-26: the Dashboard has no Today's plan.)* Today's plan summarizes logged count and the next not-logged meal in existing plan order, including review-pending status; show completion if all logged. Preserve scope, total/target and explicit “Open in chat” action to the full plan. No change to meal selection, generation or logging.
- DH-24: Last 7 days keeps daily average of completed days (calories: the weekly balance, DH-54), coverage, target attainment, chart/date selection and expandable daily values. Selected-day details are open within the card, without another decorative container. Preserve date-specific targets, missing days, accessibility and source actions. Use the same filled card hierarchy for Steps and all metrics; do not replace historical data with today's target. Acceptance: narrow/wide, light/dark, large text, source states, refresh, no-target, over-target, all meal states, weekly selection and daily expansion. Implemented in preview and native Dashboard summary components: filled Today/weekly cards, plain header glyphs and macro row, compact target context, navigation chevrons, retained Steps refresh, next-meal summary, and open selected-day details. Browser visual review passed; interaction CI rerun and physical-device acceptance pending. Existing native/preview historical fixture differences remain outside this visual change.

DH-16/RSI-03 hydration write audit implemented using existing explicit retry reads: distinct owned persisted identity conflicts block replay; fixed aggregate checked, duplicate, unobserved, conflicting and reconciled counts only. No additional read or permission, no health values/identities; ordinary writes remain unobserved. CI/device acceptance pending.

## DH-25..26 — Tidier Last 7 days and no plan panel (Approved 2026-12-18)

- DH-25 **Last 7 days cards carry their actions as header icons.** The owner: text buttons
  inside the weekly cards take room that small icons in the card header would not. Each
  weekly card keeps every value it shows today (DH-03, DH-04, DH-24) and changes only layout:
  1. **Header icons.** Calories and Protein put **Open food log** (`food_log` icon, opens the
     selected day's log) in the header before the details chevron; the outlined Open food log
     button inside the card is gone. Fluids keeps **View drinks** as its chevron. Each icon
     has a 48dp target, a tooltip and a TalkBack label that names the day, such as "Open food
     log for 15 Dec".
  2. **One summary row** (on the calories card the weekly balance of DH-54 takes the average's
     place). The daily average and the selected day sit side by side at the top:
     the average on the left with its coverage line ("4 of 6 days"), the selected day on the
     right with its value and, under it, the target and difference. On narrow widths or large
     text the right block wraps under the left one.
     **Same layout on every card and phone (added 2026-12-22).** *(Observed on a phone: the
     Calories card put "Today · So far 150 kcal" on its own row, right-aligned under a full-width
     "Target 2,200 kcal (automatic) · 2,050 kcal remaining" line, while Protein, with a shorter
     line, kept it beside the average. The preview never showed it because its Calories line
     lacked "(automatic)".)* The decision depends on the card's width, not on the length of
     its text: from 300dp of card content width (multiplied by the font scale from 1.0), the
     selected day sits beside the average and takes the remaining width, its lines right-aligned;
     its target line wraps inside that width rather than widening the block. Below that
     width it wraps under the average, left-aligned, at the full width. Every weekly card uses
     the same rule, so Calories, Protein, Fluids and Steps line up alike. The selected-day target
     line carries "(automatic)" for an automatic calorie target, as Daily values do (CG-16), in
     the preview as well as the app. *(test)* Target attainment stays as one muted line
     ("Target met on 3 of 4 days with a target"). Then the chart and **Daily values**.
  3. No value, day, target or state is dropped; only the order and the button style change.
  *(test: the weekly nutrition card has a header Open food log action naming the selected day
  and no in-card Open food log button; the selected day's value, target and difference are
  still shown)*
- DH-26 **No meal plan on the Dashboard.** The Today's plan panel (MP-38, DH-23) is removed.
  The Meal plan tab is the only place the plan shows. The Dashboard no longer reads the plan.
  *(test: a day with a fixed plan shows no plan panel on the Dashboard)*
- DH-27 **One vertical rhythm on Today and Last 7 days.** Added 2026-12-20. *(Observed: the
  period selector and the first card sat 12dp higher on Last 7 days than on Today, so
  everything moved when I switched.)* The page band, the period selector and every section
  or card below it keep the same positions and spacing on both periods: the selector sits
  at the same place, and the selector, each card and the next card are 24dp apart (LK-33).
  Last 7 days has no smaller card gap. Switching the period changes only the cards, never the
  band or the selector, and the first card starts at the same offset. *(test)*
  **The band and the selector read as one header block**, as on Food log and My Foods: the
  selector sits 12dp below the band, and the first card 24dp below the selector, so the
  larger gap marks where the content starts. The 12dp and 24dp are the same on both periods.
  **Terms impact: none.** **Architecture impact: none.**
- DH-25..26 Terms impact: none. Layout only; the same data is read, stored and sent.
  Architecture impact: none (ARCH-01); the Dashboard stops reading the plan store, which the
  diagrams do not draw as a Dashboard dependency.

## Water reminders (approved 2026-12-20; built in the preview and Android on 2026-12-20, phone check pending)

A local reminder to drink water. The app schedules and posts it itself: no server, no push
service, no account data leaves the phone. Meal reminders stay out of scope (MP-Q3).

- DH-28 **On by default, set in Daily targets.** The **Water reminders** switch sits in
  **Profile > Daily targets**, right after **Glass size** (PR-17), because it supports the
  Fluids per day target. It is **On** on a new install and after a restore. It saves
  instantly like a Settings switch (ST-21) and is outside the Save changes draft (PR-18).
  The window and interval rows appear only while it is On. The notification permission is
  asked **once, in context, the first time a drink is saved** (DH-10, DH-12), never at
  onboarding (ON-13), with a line saying why. Until the permission is granted nothing is
  posted. If it was denied, or later revoked, the switch row shows "Notifications are
  blocked. Allow them in the phone's settings" with a link; the app does not ask again by
  itself, only when the user turns the switch off and on. *(test)*
- DH-29 **Window and interval.** The user sets a window (default **08:00 to 22:00**, local
  clock, the start before the end and at least one hour wide) and an interval of **1, 2 or 3
  hours** (default **2**). The window follows the phone's clock and time zone, not the
  food day (DC-03). *(test)*
- DH-30 **When a reminder is posted.** At each check, a reminder is posted only when all of
  these hold: the switch is On and the permission is granted; the app is set up (onboarding
  finished); now is inside the window; no drink counted by DH-11 has a consumed instant
  within the last interval; no reminder was posted within the last interval; fewer than 6
  reminders were posted today (local calendar day); and, when a daily hydration target is
  set (DH-08), today's fluids are below it: once the target is met, no more reminders that
  day, and they resume the next day. A drink saved by hand, from chat or edited in
  **View drinks** counts the same, so water, black coffee and a milk coffee with a drink
  row all reset the wait. Alcohol is outside DH-11 and does not reset it. Deleting a drink
  can make a reminder due again. The first reminder of a day is due at the window start or
  one interval after the last drink, whichever is later. *(test: a pure `core/` policy
  function over a fake clock, drinks and settings, with a case per condition)*
- DH-31 **The notification.** One channel, **Water reminders**, default importance, Ahaarly's
  own chime (48 DX-41). Title "Time for some water", body "Log a drink when you have had one."
  It carries no amount, total, name or food. Tapping it opens today's food chat with the
  **Add drink** sheet over it, Water preselected (DH-10, DH-45; before 2026-12-22 it opened
  on the Dashboard); it never logs anything itself and has no action buttons in v1
  (CF-11: nothing is written without the review). It is cleared when a drink is saved.
  *(test: no figures in the text)*
- DH-32 **Delivery is best effort.** The check runs from WorkManager and does not use exact
  alarms (no `SCHEDULE_EXACT_ALARM` or `USE_EXACT_ALARM`). A reminder can be late by many
  minutes under Doze or battery limits, and does not post while the app is force-stopped or
  a phone maker's battery manager blocks background work. A reminder that is overdue by more
  than one interval when a check finally runs is posted once, never several at a time. The
  Settings page says so in one line. It survives a restart of the phone. *(test: overdue
  checks post one reminder)*
- DH-33 **Stored with settings.** The switch, window and interval are device preferences in
  DataStore and are included in the settings part of the backup (spec 09) and restore;
  the permission is never restored. Reminder history is not stored beyond today's count.
  Existing installs that update to this version get the switch On and are asked for
  permission at their next saved drink. Terms impact: none (nothing is sent). Architecture impact (ARCH-01): a local WorkManager
  job and notification channel only, no new service, store, data flow or trust boundary;
  the phone box of the platform diagram names the job when it is built.

## DH-34..39 Drinks count in hydration by default (Approved and built 2026-12-21; device acceptance pending)

*(Observed: "250 ml Zero Sparkling Yuzu Orange" resolved from My Foods as a 0 kcal food
and did not count in hydration; the user had to type "This should count in hydration as
well". Comparable apps split on this: Cronometer counts water inside drinks and food in a
separate Total Water figure and keeps its water goal to drinking water only, with a user
request for drinks to count automatically; the Garmin forum has the same request; none asks
a follow-up. Ahaarly already has DH-11: nonalcoholic drinks count, alcohol and food moisture
do not. These requirements make that happen in the first proposal. Sources:
[Cronometer on tracking water](https://cronometer.com/blog/how-to-track-water-in-cronometer),
[Garmin forum request](https://forums.garmin.com/apps-software/mobile-apps-web/f/garmin-connect-mobile-andriod/428919/nutrition-add-drink-to-hydration).)*

- DH-34 **What counts as a fluid.** A food counts as a fluid when it is a drinkable,
  nonalcoholic liquid taken as a drink: plain, sparkling and flavoured water, zero-calorie
  and ordinary soda, juice, coconut water, milk and milk drinks, buttermilk and chaas,
  lassi, tea, coffee, sherbet, oral rehydration drinks, energy and sports drinks, and
  protein or meal-replacement shakes drunk from a bottle. It does not count: alcohol (also
  low-alcohol), soup, broth, dal and kadhi eaten as a dish, curd and yogurt, ice cream,
  smoothie bowls, fruit and any food whose moisture is incidental (DH-11). Claude decides
  by what it is and how it is consumed, never by volume alone. *(Default; the operator may
  move any example to the other list.)*
- DH-35 **First proposal includes the drink.** When Claude proposes a food that is a fluid
  (DH-34) with a known consumed volume, the same proposal carries one linked drink row for
  it (`drinks[].food_item_index`, DH-13, SK-12), so no follow-up is needed. A drink with no
  nutrition worth logging (water, black coffee or tea) stays hydration-only (DH-13). The
  consumed volume is the amount stated ("250 ml", "a litre"), a glass size stated or set
  (ST-20 for a bare "glass"), or the pack size when the product is identified (SK-14).
  With no usable volume there is no drink row: the food is still proposed, Claude never
  makes up a volume (DH-12) and never asks a question for it (no `ask_choice`), and the
  **app** (not Claude) shows the DH-35a note. Alcohol never gets an automatic drink row,
  and Claude does not offer one. *(Owner decision 2026-12-21: live tests showed the model
  does not reliably write a sentence, so the note is deterministic app text.)* Where Claude
  leaves out the drink row for an amount in mL or L, the app adds it by DH-35b.
- DH-35b **The app adds a drink row that Claude left out (Approved and built 2027-01-01).** *(Observed:
  "200 ml apple juice" is sometimes proposed as food with no drink row, DH-Q6.)* This covers a
  food chat proposal from Claude. Before the card is first shown, the app gives a proposed
  food one linked drink row when all of these hold. Anything unclear adds nothing.
  1. **A new food** with no linked drink row. An item that corrects a logged entry
     (`replaces_entry_id`) never gets one, whether that entry has a drink or not.
  2. **Unit is mL or L** ("ml", "millilitre", "milliliter", "l", "litre", "liter", any case,
     singular or plural). The quantity is the total amount eaten in that unit; L is multiplied
     by 1,000. The result is above 0 and at most 100,000 mL (DH-10). Glass, cup, can, bottle,
     spoon, serving and weight units never get an app-added row.
  3. **Not alcohol** by the SK-66 alcohol word list.
  4. **It is a drink.** Either the item comes from a saved food with Counts in hydration On
     (DH-38), whatever its name, or its name passes both word lists below. A saved food set
     Off never gets a row. A Not set saved food uses the word lists (DH-39).
     - The name has at least one of these whole words: water, pani, paani, juice, milk, doodh,
       buttermilk, chaas, chhaas, lassi, tea, chai, coffee, espresso, latte, cappuccino,
       frappe, soda, cola, coke, pepsi, lemonade, sparkling, sherbet, sharbat, shikanji,
       jaljeera, thandai, smoothie, shake, milkshake, drink, kombucha, electrolyte, ORS, or a
       soft drink name: Thums Up, ThumsUp, Limca, Sprite, Fanta, Mirinda, Maaza, Frooti, 7Up,
       7 Up, Mountain Dew, Appy Fizz, Red Bull (a two-word name matches as a phrase).
       Each single word here, and each single blocking word below, also matches with an "s"
       added ("Fruit juices", "Soft drinks", "syrups"). (Amended 2027-01-01.)
     - The name has none of these: any DH-35a non-fluid word (soup, dal, curd, yogurt, ice,
       cream and the rest of that list), oil, ghee, syrup, sauce, chutney, dressing, vinegar,
       gravy, curry, concentrate, condensed, evaporated, powder, or the phrases "coconut milk",
       "lemon juice", "lime juice", "rose water". Two exceptions (amended 2027-01-01): "lime
       juice" does not block when "sweet" comes straight before it ("Sweet lime juice", which is
       mosambi), and the word "ice" does not block when "tea" or "coffee" comes straight after it
       ("Ice tea", "Ice coffee"; "Tea ice cream" stays blocked).
  5. **Not already in the proposal.** No drink row that is not linked to a proposed item
     (hydration-only, or linked to a logged entry) is the same drink. It is the same drink
     when all the words of one name are in the other ("Juice" and "Apple juice"), or when it
     is not plain water and has the same volume. Such a row covers one food only. The app
     leaves Claude's row as it is and does not link it.
  6. **I did not say no.** The message this proposal answers does not contain "don't count",
     "dont count", "do not count", "no hydration" or "not in hydration" (any case, straight or
     curly apostrophe). It then covers every food in the proposal. Earlier messages are not read.
  7. **Not left out of the card it replaces.** In a replacement (`replaces_open_proposal`), a
     food gets no app-added row when the replaced card had a food of the same name, in mL or L,
     with no drink row switched On. So a drink I switched Off, or asked not to count, does not
     come back. A food first given in another unit and corrected to mL can get one.

  The added row is an ordinary linked drink (DH-13): the food's name, day and time, the volume
  from point 2, plain water only when the name is "water", "plain water", "drinking water",
  "mineral water" or "warm water". I see the DH-36 chip and switch, On, as if Claude had sent
  it. There is no new text, mark or question. Switching it Off, editing, discarding, saving,
  Health Connect sync, backup and the receipt work as for any linked drink. The app adds the
  row once; opening the chat again, restarting or restoring never adds it again, and cards and
  logged entries that existed before this change are not touched. It needs no Claude call and
  never causes a proposal to be rejected or retried. Claude's stored turn stays as Claude sent
  it (append-only, CL-09). What later turns are told about the saved card, and get_food_log
  (SK-67), read the saved rows, so they include the added drink. The tool schema, the prompt,
  the prompt version and the SK-66 live scenarios do not change. The browser preview applies
  the same rule with the same word lists.
  *(All points are defaults the operator may overrule.)*
  *(test, app and preview, each naming DH-35b: "Apple juice" 200 mL and "Milk" 0.5 L with no
  drink row get one of 200 mL and 500 mL, switch On (so do "Sweet lime juice", "Fruit juices", "Soft
  drinks", "Thums Up", "Ice tea", "Iced tea" and "Ice coffee". "Lime juice", "Lemon juice" and
  "Tea ice cream" get none; "Lemonade" and "Nimbu pani" get one, as before); Apply saves one food and one drink, and
  Off then Apply saves no drink. No row for: "Olive oil" 15 mL, "Honey" 15 mL, "Maple syrup"
  30 mL, "Tomato ketchup" 20 mL, "Mint chutney" 30 mL, "Vinegar" 10 mL, "Orange squash
  concentrate" 30 mL, "Coconut milk" 100 mL, "Tomato soup" 250 mL, "Beer" 330 mL; juice in g or
  glass; 0 or 100,001 mL; a saved food set Off; a correction of a logged juice. A saved food
  set On named "Yuzu Orange", 250 mL, gets one. "Apple juice" 200 mL beside a hydration-only
  "Juice" row counts 200 mL once; beside a plain "Water" 200 mL row both count. "200 ml juice,
  don't count it" adds none. A replacement of a card with the drink switched Off adds none.)*
- DH-35a **Not-counted note, written by the app.** In the proposal card and in the final
  review, a food item shows one line under it in `labelMedium` `muted`, exactly "Not
  counted in hydration: no amount given", when all of these hold: (1) the item looks like
  a fluid by the app-only test below; (2) the proposal has no linked drink row for it;
  (3) the user has not switched it off in the review (DH-36; an Off choice or a saved food
  set Off never shows the note); (4) its quantity unit is not mL or L, because an amount was
  then given and the line would be wrong (changed 2027-01-01, DH-35b; this also applies to a
  saved food set On). **Fluid test, on the device, no AI call:** the item is
  not alcohol, soup, broth, dal, kadhi, curd, yogurt or other DH-34 non-fluid (the same
  small local keyword list as the SK-66 validator, tested), and either it is a saved food
  with Counts in hydration On (DH-38) whose portion gave no usable volume, or its stated
  quantity unit is glass, cup, can or bottle. The test uses no new tool field:
  `counts_as_fluid` stays on `draft_my_food` only (SK-65), `propose_food_entries` and the
  prompt are unchanged, and no prompt-version change is needed. A fluid the test misses
  simply shows no note (the cost is one missing line). Beside the line sits a text button
  **Add amount** (48dp target, TalkBack "Add amount to count in hydration"); it opens the
  existing drink editor (spec 07) with the volume empty and the item linked, validated as
  DH-10, and saving the drink adds the linked drink row to this proposal (DH-36), so the
  note disappears. The note never blocks Apply, and never writes anything to Health
  Connect: only the review's Apply does (CF-11). The chat outcome card after save (OC-02)
  does not repeat the note, and a past entry never shows it. *(test: JVM for the rule,
  preview for the line and the path)*
- DH-36 **The review shows it and can switch it off.** Nothing reaches Health Connect
  without the review (CF-11). In the proposal and in the final review, a food with a
  linked drink shows one extra line under the item *(on the proposal card a "Hydration 250 mL"
  chip since [48](48-design-consistency.md) DX-20; the volume and Remember are in the review
  sheet, except on a Select food card, which shows the full line, CF-24)* in `labelMedium` `muted`, "Counts in
  hydration: 250 mL", with a **Count in hydration** switch (48dp target, On). Turning it
  Off removes only the drink row from the proposal (DH-12a); the food entry is unchanged
  and the proposal never needs a second review. The switch label and state are read by
  TalkBack ("Count in hydration, 250 millilitres, on"). The volume is editable in the same
  place (spec 07 drink editor, DH-10 validation). Turning the switch Off does not change
  the saved food (DH-38); it applies to this entry only.
- DH-37 **Ambiguous items default to the review, with no question.** When it is unclear
  whether an item is drunk or eaten (a smoothie, a milkshake, a ready-to-drink lassi in a
  cup, a thin soup), Claude decides by wording: named as a drink, shake, smoothie, juice
  or lassi counts; soup, broth, kadhi, dal, payasam, kheer and anything eaten with a spoon
  does not. It never asks a question just to classify, because a wrong default is one tap
  to correct in the review (DH-36). The user's later correction in chat ("this should count
  in hydration", "don't count that") is handled by DH-13 (link to the earlier entry) or by
  removing the drink row (DH-14) as today. *(Default: decide, do not ask; open question
  DH-Q1.)*
- DH-38 **My Foods remembers it.** Each saved food has an attribute **Counts in hydration**
  with three states: On, Off and Not set (MF-19). A saved food that is On and has a volume
  portion (reference portion in mL or L, or a stated volume equivalent, MF-14) logs with the
  linked drink row in the same review (DH-36), through Claude, the local intent router
  (IR-15), quick entry, the saved-food picker (MP-73) and **Log again** (FU-04) alike, with the
  volume scaled to the amount eaten. On with a
  weight-only portion (g) and no volume equivalent adds no drink row and no guess; the My
  Foods editor says so. Off never adds a drink row. Not set behaves as in DH-39.
- DH-39 **Foods saved before this change stay Not set; nothing is back-filled silently.**
  An update does not change any saved food, change stored entries or make an AI call. A Not
  set food with a volume portion that is logged locally shows the line "Counts in
  hydration: 250 mL" with the switch **Off** and a second control, **Remember for this
  food**, shown only after the switch is turned On (default checked); saving then sets the
  food On, and an Off choice leaves it Not set (a single rejection teaches nothing). A Not set
  food logged through Claude follows DH-35 for that entry only. Past entries are never
  re-linked or scanned (DH-13). *(Default; the alternative of one on-demand "Check my foods"
  pass over old items is open question DH-Q2.)*
- DH-34..39 acceptance *(test)*: (1) a proposal for "250 ml Zero Sparkling Yuzu Orange" from
  Claude, from an On saved food, and from quick entry each contain a food item and one linked
  drink of 250 mL with the switch On; (2) switch Off then Apply writes the food and no drink,
  and a hydration total unchanged; (3) "I had 200 ml whisky" and a "bowl of tomato soup"
  produce no drink row; (4) "a can of cola" with no pack size and no known product produces
  no drink row, no ask_choice, and the DH-35a note shows under the food; "Add amount" opens
  the drink editor with the volume empty, and a saved amount adds the linked drink and hides
  the note; the note is absent for alcohol, soup, a food switched Off, and the outcome card;
  Apply works with the note showing and writes no drink; (5) a weight-only On food produces no drink row;
  (6) a Not set food shows the switch Off, and On plus Remember sets it On for the next
  log; (7) a volume above 100 L or at or below 0 is rejected as in DH-10; (8) the receipt
  of the turn shows the folded line "250 mL counted as fluid" (OC-03) and the hydration
  total includes 250 mL once on the View drinks page.
- DH-34..39 **Terms impact: none.** The same estimate and no-medical-advice clauses already
  cover AI food and drink output, and a fluid classification is another such estimate; the
  review remains the control. No new data leaves the phone: one boolean per saved food is
  added to the saved-food context already sent to Claude (spec 13 MF-Q4), under the same
  consent. **Architecture impact (ARCH-01): none.** No service, store, flow or boundary is
  added; one Room column on the saved-food table (migration with a Not set default, spec 02
  note in MF-19) and one schema field (SK-65).

## DH-40..43 View drinks card layout (Approved and built 2026-12-21; device acceptance pending)

*(Observed on the device: each drink card spent a full title row, a body line, a
"Synced to Health Connect" line and, for linked drinks, a full-size "Linked to Food log"
line; the list was tall and the secondary facts looked as important as the volume.)* This
extends DH-14 and changes layout only. Every value and state shown today stays.

- DH-40 **One drink card, two rows and an optional foot.** Replace the per-drink
  `DashboardCard` on **View drinks** with a compact row card: `surface`, 1dp `border`, 16dp
  radius (same shape as DashboardCard), padding 12dp vertical (`AhaarlySpacing.m`) and 16dp
  horizontal (`l`). Cards are `AhaarlySpacing.s` (8dp) apart; the date summary card is
  `m`-gapped below it as before.
  - **Row 1:** a 20dp `water_drop` icon in `accent` (decorative), the drink name in
    `titleSmall` `ink` (up to two lines, then ellipsis), and the time at the trailing edge
    in `labelLarge` `muted`, tabular figures (ND-01), local clock, same format as today
    (`HH:mm`). The time is the right-hand element of this row.
  - **Row 2:** the volume at the start in `titleMedium` `ink` tabular ("300 mL", unit in
    the same style), immediately followed by the source in `labelMedium` `muted` ("Ahaarly"),
    separated by 8dp; then, at the trailing edge, the edit and delete icon buttons. Each
    is a 48dp touch target around a 20dp icon, 8dp apart, edit in `ink`, delete in
    `danger`, with the tooltips and descriptions "Edit {name}" and "Delete {name}". Row 2
    is 48dp high.
  - **Foot (only when it has content):** one `FlowRow`, 8dp horizontal and 4dp vertical
    gaps, 8dp below row 2, holding the link chip (DH-41) and the unsettled sync status
    (DH-42). No foot, no space.
  A synced, unlinked drink is therefore about 96dp high at default font size (24dp padding,
  24dp row 1, 48dp row 2), against roughly twice that before. *(Default numbers; the
  operator may overrule.)*
- DH-41 **"Linked to Food log" is a small chip.** A drink with a food entry shows a chip in
  the foot: a 14dp `link` icon and the text "Food log" in `labelSmall` `muted`, 1dp `border`,
  8dp radius, 8dp horizontal and 4dp vertical padding. It is a plain label, not a control:
  no tap, no 48dp target, not its own TalkBack stop. The card's merged description says
  "linked to Food log" (decided by the operator 2026-12-21, DH-Q3). If the entry no longer
  exists the chip is not shown.
- DH-42 **Health Connect status is quiet when settled and visible when not.**
  - **Synced** (hydration sync on, row written): no text. A 16dp `check_circle` glyph
    (IC-05 done, `muted`) sits just before the time in row 1, with the description "Synced
    to Health Connect". It is the only trace of the status.
  - **Pending, deleting, failed, or paused** (hydration sync off): a foot line in
    `labelMedium` with its IC-05 glyph (waiting `muted`; failed or paused `warning`) and the
    same words as today ("Health Connect update pending", the stored error, "Health Connect
    update paused"). With sync on, a **Retry sync** text button follows in the same foot
    (visible height 36dp, 48dp target), calling the existing retry. Retry is hidden while
    paused, as today.
  - A drink never synced because hydration sync was always off and not pending shows no
    status at all.
  - **Health Connect (external) cards**: same row shape. Row 1 is the source name as the
    title and the time; row 2 is the volume only (no actions); the foot holds a chip
    "From Health Connect" in `labelSmall` `muted` (replacing the plain "Health Connect"
    line). No edit, delete or sync status.
- DH-43 **Date summary card and list.** The date summary card keeps its header (date, then
  **Sync existing drinks** and **Add drink** icons, DH-14) and its facts, with the body
  line "{n} mL plain water logged in Ahaarly" in `bodyMedium` `body` and the empty note
  unchanged; its inner gap is 8dp. A transient status or error stays below, in the
  same body. The list is a group, so `s` (8dp) between cards (LK-36).
- DH-40..43 **Accessibility and large text.** The text of each card (name, volume, time,
  source, link, sync) is one merged TalkBack node in that order ("Zero Sparkling Yuzu
  Orange, 250 millilitres, 14:12, Ahaarly, linked to Food log, synced to Health
  Connect"); edit, delete and Retry are separate stops. At large text
  (system scale 1.3 and above) the name wraps to up to four lines and the time drops under
  the name if it does not fit beside it, never truncating the time; row 2 wraps the source
  below the volume before the actions move; actions never overlap or clip. Targets are 48dp
  with at least 8dp between them (LK-22). Colour is never the only carrier of state (a
  failed line has words and a glyph). Only `ui/theme` tokens; no hard-coded colour, size
  literal or font (LK-36, spec 37).
- DH-40..43 **Browser preview parity.** `ui-preview` renders the same card from the same
  fixtures: synced, pending, failed (with error text), paused (sync off), linked, long
  name, large text, external Health Connect, empty day. *(test: preview test names
  DH-40..43 and checks that a synced unlinked card is at most 104dp high at default size,
  the time sits right of the name, there is no "Synced to Health Connect" text, the link
  chip text is "Food log", delete and edit are each at least 48dp and 8dp apart, and a
  failed card shows its error text and Retry.)*
- DH-40..43 **Terms impact: none** (layout only; the same data is read, stored and sent).
  **Architecture impact (ARCH-01): none.**


## DH-44..50 Drinks are recorded in chat (Approved 2026-12-22, built in app and preview; device acceptance pending)

*(Requested by the operator: Ahaarly is chat first and the chat should hold the whole
history, but a drink added from **Add drink** or a water reminder goes to the Dashboard and
leaves no trace in chat.)*

- DH-44 **Add water in the + menu.** The food chat's + menu has **Add water** (`water_drop`,
  MP-70). It opens the existing **Add drink** sheet (DH-10) over the chat, with Water
  preselected and the other beverages still selectable. The date starts as the open chat's
  food day; on an earlier day the sheet asks for the time (DH-10). It stays available at the
  photo limit (DC-09). *(test)*
- DH-45 **A reminder tap lands in chat.** Tapping the water reminder (DH-31) opens today's
  default food chat with the same sheet over it, once I am signed in and set up. Closing the
  sheet leaves me in that chat and records nothing. *(test)*
- DH-46 **Every drink saved in the sheet is a chat turn.** This covers the + menu, a reminder
  tap, the Dashboard's **Add drink** and the **View drinks** plus. The sheet, which shows the
  drink, volume and food date/time before **Save**, is the review: **Save** writes the drink
  at once, with no second confirmation, as it does today (DH-16 for Health Connect). The turn
  is:
  - my message: volume and drink, for example "250 mL Water", with " at 14:00" added when I
    chose a time other than now;
  - Ahaarly's reply: no text, only the OC-08 **Added to hydration** card with the OC-04
    status. When the drink's food day is not the chat's day, the item line adds the date
    ("250 mL · Tue 15 Dec").

  The turn goes into the open chat for the + menu, and otherwise into the default chat of the
  drink's food day, which is created if it does not exist. From the Dashboard or **View
  drinks** I stay on that screen. *(test: each of the four entry points stores one drink, one
  user message and one card)*
- DH-47 **Local and safe.** No Claude request, credits, usage row or network is needed, and
  nothing is reported (LG-05). The drink and its turn are saved in one local transaction: if
  it fails, neither is stored, the sheet stays open with its input and shows the error, and
  pressing **Save** again never creates two. The composer draft and staged photos are left as
  they were. Later typed messages in that chat carry the turn as history, as with other local
  turns (MP-73). *(test)*
- DH-48 **The card follows the drink.** Editing or deleting the drink in **View drinks** adds
  no new message; the card shows the drink as it now is, **Updated drink** or **Removed from
  hydration** (OC-08). An edit that moves the drink to another day does not move the turn.
  Deleting a chat does not delete the drink. The link between turn and drink survives an app
  restart, backup and restore, and Drive sync (additive). *(test)*
- DH-49 **No back-fill.** Drinks saved before this change, restored drinks and drinks read
  from other Health Connect apps get no chat turn. Drinks already logged through chat
  (typed, quick entry, proposals) are unchanged and never recorded twice.
- DH-50 **Terms and architecture impact.** Terms and Privacy Policy: no change; chat messages
  sent with later AI requests are already disclosed, and they may now include a drink's name,
  volume and time. Architecture impact (ARCH-01): none; no new service, store, data flow or
  trust boundary.

## DH-51..52 Drinks can be put back and found (Approved 2026-12-25; DH-51 built 2026-12-26)

- DH-51 **A deleted drink can be brought back.** Deleting a drink keeps its question ("Delete
  drink?"), then the message bar says "Deleted 250 mL Water" with **Undo** for 5 seconds, by the
  FL-19 rules: the drink is `pending_delete`, nothing is sent to Health Connect during the wait,
  and Undo restores it with the same ID, version and link. Its chat card (DH-48) shows **Removed
  from hydration** and changes back on Undo. The water reminder (DH-30) counts the drink again
  after Undo. *(test)*
- DH-52 **Every number field accepts what the phone types.** The bottle and amount fields of the
  drink sheet refuse a decimal comma ("0,5") that every other amount field accepts. They use the
  shared number field ([37](37-ui-conventions.md) UC-31). *(test: "250,5" and "250.5" are the
  same amount)*
- DH-51..52 Terms impact: none. Architecture impact (ARCH-01): none.
- DH-53 **Add drink starts with my glass size** (approved and built 2026-12-29 in the app and preview, phone check pending). A new drink
  opens with the amount chip for my glass size ([04](04-settings.md) ST-20, 250 mL unless I
  change it) selected and its amount filled in, so **Save** works at once. The chip reads that
  size, and replaces DH-10's fixed **250 mL**. **My bottle** and **Custom amount** stay one tap
  away. **Edit drink** shows the logged amount. The range hint appears only for an amount I
  typed that is out of range, not on opening. Terms impact: none. *(test: glass 250 and 300;
  Save enabled on open; editing a 120 mL drink; in the app and preview)*

## DH-54..58 Weekly calorie balance (Approved and built 2027-01-01)

The user outcome: "I can see at a glance whether my week as a whole was under or over my
calorie goals, so one heavy day does not look worse than it is." The operator approved the
design from a mockup: the calories card only.

- DH-54 **The balance replaces the average on the calories card.** On Dashboard > Last 7 days,
  the calories card's left column, which read "Daily average", the amount and "N of 6 days",
  reads, top to bottom:
  1. "Weekly balance"
  2. the result, large: "700 under", "800 over" or "On track"
  3. "8,900 of 9,600 kcal" (eaten, then target, both for the counted days)
  4. "4 of 6 days"
  The card shows no daily average beside it. The selected-day column, bars, target marks,
  header icons and **Daily values** stay as they are, as do the protein, fluids and steps
  cards. Selecting a bar or a date never changes the balance. *(test)*
- DH-55 **Which days count, and the sums.** A day counts when all three hold: it is one of the
  six completed days before today; it has a calorie amount on the card (food logged, including
  entries from other apps when connected, and including an amount of 0); and it has a recorded
  calorie target (DH-09), Automatic or Fixed. Today never counts. A day with no food logged is
  left out, never counted as zero. **Eaten** is the sum of the counted days' amounts, added
  before rounding and then rounded once to a whole kcal, halves up. **Target** is the sum of
  the same days' own recorded targets, so days with different goals add up as they were. The
  activity credit (CG-07) is already inside a recorded target and is not added again. "N of 6"
  counts these days and no others. The balance is worked out when shown, from what the card
  holds; it is not stored, and it changes when a past entry is added, edited or deleted.
  *(test)*
- DH-56 **The result.** `difference = eaten - target`, from the two whole numbers on line 3.
  - **On track** when the difference, either way, is **5% of the target total or less**
    (**Default**; exactly 5% is on track; compared as `20 × |difference| <= target`, with no
    rounding of the 5%).
  - Otherwise "N under" or "N over", where N is the exact whole difference (not rounded to 10),
    with the phone's usual thousands grouping. No plus or minus sign.
  The result is in the same ink colour in all three cases, with no icon, arrow, praise or
  warning: under is good for a lose goal and bad for a gain goal (DH-02, MP-30). No sentence
  explains it (UC-22). One day is enough to show it (**Default**). *(test)*

  | # | Counted days: eaten / target | Line 2 | Line 3 | Line 4 |
  |---|---|---|---|---|
  | W1 | 2,100, 2,600, 1,900, 2,300 / 2,400 each; two days not logged | 700 under | 8,900 of 9,600 kcal | 4 of 6 days |
  | W2 | four days totalling 10,400 / 2,400 each | 800 over | 10,400 of 9,600 kcal | 4 of 6 days |
  | W3 | four days totalling 9,120 / 9,600 | On track | 9,120 of 9,600 kcal | 4 of 6 days |
  | W4 | totalling 9,119 / 9,600 | 481 under | 9,119 of 9,600 kcal | 4 of 6 days |
  | W5 | totalling 10,080 / 9,600 | On track | 10,080 of 9,600 kcal | 4 of 6 days |
  | W6 | totalling 10,081 / 9,600 | 481 over | 10,081 of 9,600 kcal | 4 of 6 days |
  | W7 | 2,100 / 2,000 and 2,100 / 2,240 | On track | 4,200 of 4,240 kcal | 2 of 6 days |
  | W8 | 1,500 / 2,000, one day | 500 under | 1,500 of 2,000 kcal | 1 of 6 days |

- DH-57 **When no day counts** (**Default**). In this order:
  1. No completed day has a calorie amount (first use, or nothing logged): "Weekly balance",
     "—" in `muted`, "No data on completed days".
  2. No completed day has a calorie target, and at least one has food: the column stays as it
     was before this change ("Daily average", the amount, "N of 6 days"), so a user with no
     target loses nothing.
  3. Targets and food exist but never on the same completed day: as case 2.
  Where at least one day counts, days with food but no target are left out of both totals and
  of N, with no extra line; **Daily values** still lists them with "No target recorded".
  *(test: each case; a day with food before the first recorded target is left out of W8)*
- DH-58 **Layout, TalkBack, preview.** The column keeps the DH-25 rule for sitting beside or
  above the selected day. Numbers wrap and are never cut off at 200% font or with six-digit
  totals. TalkBack reads the column as one item: "Weekly balance, 700 kilocalories under,
  8,900 of 9,600 kilocalories, 4 of 6 days"; "Weekly balance, on track, ..." for On track;
  "Weekly balance, no data on completed days" when empty. The browser UI preview shows the same
  column with the same rules, with invented fixtures whose calorie targets are recorded per
  day and differ on at least one day, and covering W1, an over week, On track and both DH-57
  cases. *(test)*
- DH-54..58 **Terms and Privacy:** no change. It is arithmetic on the phone over amounts and
  targets the user already sees; nothing new is stored, sent or given to Claude, and the
  existing estimate and no-warranty clauses cover it. **Architecture impact (ARCH-01): none.**
  No new permission or Play declaration.

