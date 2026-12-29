# 39 Onboarding: one guided setup from Terms to Chat

Status: Approved 2026-12-18 (browser preview built for ON-01..13, ON-16; Android built for ON-01..13 and ON-16 with local Terms acceptance (ON-04 phase 1): JVM tests, debug build and lint pass; device and TalkBack acceptance pending; ON-14 Settings > Permissions page and Run setup again built in the preview and Android 2026-12-22: JVM tests, debug build, lint and preview tests pass, phone and TalkBack check pending; server Terms record GA-05d not built). Build order:
spec (this commit), then the `ui-preview` prototype, then Android.

A new user used to meet the Terms sheet, a credits page that could say "not available"
while the account was still syncing, a Health Connect dialog, then camera and microphone
prompts one by one over the first days, and finally had to find Drive backup in Settings.
This spec replaces that with one visible, skippable setup, a stepper that shows what is
done and what is left, and then Chat.

It supersedes the "First-run permission setup" section of [19](19-google-auth.md)
(GA-12, GA-12a, GA-12b), the first-run credits screen of [04](04-settings.md) (ST-16) and
[24](24-hosted-ai-credits.md) (HA-70), and closes open question GA-Q-perm. It builds on the
Terms acceptance in 19 GA-05b..GA-05f, which it changes only as OB-04 below says.

## The flow

Six steps, shown as a stepper at the top of every screen: a row of six numbered marks, a
tick on each finished step, a dash on each skipped one, the current one highlighted, the rest
plain. There is no "Step N of 6" text on screen (operator 2026-12-18: the numbers already
say where you are); the words exist only for TalkBack (ON-03). The sign-in screen (GA-05c) comes before step 1 and is not counted.

| Step | Screen | Primary action | Skip |
|---|---|---|---|
| 1 Terms | In-app Terms reader, tick, agree (OB-04) | Agree and continue | Not now (back to sign-in) |
| 2 Welcome | What Ahaarly does, estimates are not medical advice (OB-05) | Continue | none needed |
| 3 Permissions | One screen, three rows, one button (OB-06) | Allow all | Skip for now |
| 4 Backup | Google Drive backup, restore on a new phone (OB-07) | Back up to Google Drive | Not now |
| 5 Credits | Redeem voucher, later Buy credits (OB-08) | Redeem voucher | Skip |
| 6 Done | Short summary of what is on and what was skipped | Start logging | none |

## Requirements

- ON-01 **One setup, once per install.** After the Google sign-in and a successful account
  answer, the app opens step 1. Steps 1..6 are one route (`onboarding`) with one view
  model; the stepper never disappears between steps. Finishing step 6 stores a local `onboardingDone` flag and opens Chat. The flag and every result
  below live in local DataStore only. They are never sent to the server, never put in the
  account's `SeenNoticesJson`, and never exported in a backup. `allowBackup` is already
  `false`, so a reinstall or **Clear data** starts the setup again and asks for everything
  again (operator 2026-12-18). *(test: no onboarding value appears in the profile sync body
  or the backup export; clearing local state shows step 1)*

- ON-02 **Resume.** Rotation, process death and returning from a system dialog or the
  Drive sheet resume at the same step with the same ticks. The current step is saved when it
  changes. *(test)*

- ON-03 **Stepper.** Each step has one of four states: pending, current, done (tick),
  skipped (a muted dash, not a tick, so "skipped" is honest). TalkBack announces
  "Step N of 6, <name>, <state>" when a step opens. The tick draws in over 200 ms and is
  static when motion is off (reduced-motion setting, UC and DESIGN.md). Marks use `ui/theme`
  tokens only. A step is done when its action succeeded, skipped when the user chose
  Skip or declined every item in it. *(test: state of each mark for done, skipped, partly
  granted)*

- ON-04 **Terms is step 1, before the account exists, and changes GA-05b as follows.**
  - The sheet becomes a full screen inside the stepper. It still runs after Google returns
    an ID token and before any `users` row exists (GA-05d `terms_required`), so nothing
    personal is stored before the user has accepted, and **Not now** or Back still returns
    to sign-in, discards the ID token and stores nothing.
  - **First acceptance asks twice.** (1) The user reads the Terms in the in-app reader and
    scrolls to the end; only then does the tick become enabled. (2) The user ticks "I am
    18 or older and I agree to the Terms of Service and Privacy Policy"; only then does
    **Agree and continue** enable, with its visible disabled reason (LK-27: "Scroll to the
    end of the Terms first", then "Tick the box to continue").
    *(Added and built 2026-12-29 in the app and preview, phone check pending:)* the reason line keeps its height when it has no text, so
    ticking or unticking moves nothing: not the reader, the checkbox or the button. There is
    at least 8dp between the checkbox and its label. *(test: the checkbox and button positions
    are the same before and after ticking, at default and 200% text)*
  - Reader: the Terms render read-only inside the app from a copy bundled at build time
    from `site/terms/index.html`, so it works offline and cannot differ from what the server
    records. A CI check fails the build when the bundled copy's `ahaarly-terms-version`
    differs from the page's. Scroll position is kept across rotation. Content that fits
    without scrolling counts as read. When the end is reached the reader announces
    "End of the Terms" for TalkBack and a keyboard or switch user can jump to the end
    control. The **Privacy Policy** opens in the same reader from a link; reading it to the
    end is not required.
  - **Re-acceptance (GA-05e)** uses the same reader with the "What changed" lines first
    (at most three) and the same tick, but does not require another full scroll.
  - Everything else in GA-05b, GA-05d and GA-05e is unchanged: the server contract, the
    append-only acceptance record, the offline behaviour and the declined-sheet rule.
  - **Phase 1, Android first (operator 2026-12-18).** The server half of GA-05d
    (`terms_required`, `identity.terms_acceptances`, `acceptedTermsVersion`) is not built, so
    the first Android build works without it. After Google returns the ID token the app keeps
    it in memory only, shows step 1, and calls `POST /api/v1/auth/google` only after the user
    agrees; so no account exists before acceptance, as above. The accepted version and time
    are kept in local DataStore (never in the profile sync). A token that has expired by then
    makes the app say "Your sign-in timed out. Sign in again."; the second sign-in skips step 1
    because that version is already accepted on this phone. Reinstall or Clear data asks
    again. The version is the new `<meta name="ahaarly-terms-version">` on the Terms page (a
    date; only a material change, TM-04, moves it), bundled by the build with the page body.
    The server record and its migration stay a separate backend task (GA-05d); until it
    ships, acceptance is not provable server-side and Terms section 2 must not claim it is.
  *(test: Agree disabled until scrolled and ticked; a short document counts as read; Not now
  stores nothing; update flow does not require the scroll; bundled version matches the
  page)*

- ON-05 **Welcome (step 2).** Two short lines: what Ahaarly does (log food and drink
  with every nutrient Health Connect accepts) and that figures are estimates and not medical
  advice (the ST-16 line, moved here; the only onboarding instance, UC-22). No "what comes
  next" line. No survey, no profile
  questions, no telemetry text (ON-12). The Profile, targets and food preferences stay
  where they are used (GA-05f is unchanged).

- ON-06 **Permissions (step 3), one screen.** Three rows, each with a one-line reason that
  matches the Play listing and the privacy page (GA-12a):
  - **Health Connect** (nutrition, hydration, weight, height, steps and active calories as
    in 03): "Saves what you approve, shows your activity, and lets Claude use it when you
    ask." One request for all types.
  - **Camera**: "Photos of food and labels, and barcodes."
  - **Microphone**: "Say what you ate instead of typing."
  Each row shows Not asked, Allowed, or Skipped. Nothing is pre-ticked. **Allow all** runs
  the system requests in the order Health Connect, camera, microphone (Android shows them
  one after another; it cannot merge them) and updates each row as its dialog closes;
  **Skip for now** leaves all unasked and counts the step as skipped. A row can also be
  tapped to ask for that one permission. Granted state is read from the system when the
  screen opens, so an already granted row starts as Allowed (ON-11). When Health Connect
  is unavailable the row says so (ON-09) and **Allow all** asks only the other two.
  Allowing Health Connect here turns on everything that depends on it, since one request covers
  every type: saving approved nutrition and hydration, the dashboard reads (nutrition and
  drinks from other apps, steps, weight, height, active calories) and, by operator decision
  2026-12-18, sharing those summaries with Claude when a chat question needs them (HX-01),
  so nothing asks again and no switch is left half on. The Health Connect row says so in its
  one line ("Saves what you approve, shows your activity, and lets Claude use it when you
  ask."), and every switch can be turned off in Settings > Health Connect. The dashboard shows
  no "Connect nutrition" prompt afterwards. Denying Health Connect changes nothing.
  A grant from a row in Settings > Permissions does the same (ON-14, operator decision
  2026-12-23).
  The same Health Connect grant serves the automatic calorie goal ([41](41-calorie-goal.md)
  CG-17); onboarding still asks for no targets (CG-12). Notification permission is not requested here; it is asked once, when the first drink is saved (DH-28), and the app posts no other notifications. *(test:
  rows reflect granted state; order of requests; Skip asks nothing)*

- ON-07 **Backup (step 4).** One screen explains in one line that Ahaarly can keep a copy
  of the food log, chats and photos in the user's own Google Drive and that nothing goes to the
  Ahaarly server (spec 32). It does not point to Settings (UC-22).
  **Back up to Google Drive** opens the Drive consent with the existing authorization code
  path (spec 32, `DriveAuthorization`). After consent:
  - If Drive already holds an Ahaarly backup for this Google account, the screen asks
    **Restore it** or **Start fresh**, with the backup's date and size shown, and restoring
    uses spec 32 DS-14 and DS-15 (counts, replace confirmation, empty change log) before the
    setup continues. **Start fresh** does not delete the existing backup; it is left
    for the user and the screen says so.
  - If there is none, backup turns on and the step ticks.
  **Not now** leaves backup off and counts the step skipped. Failure shows a specific retry
  and never blocks the setup (LK-24/26). *(test: existing-backup choice; skip leaves backup
  off; failure keeps the step retryable)*

- ON-08 **Credits (step 5).** One line: AI estimates use credits, and logging by hand, My
  Foods and barcode lookups work without them (ST-17); the status line above it says
  whether the account has credits or a voucher waiting (UC-22). Actions: **Redeem voucher** (opens the HA-70a voucher subpage and returns
  to this step) and **Skip**; in the `play` build **Buy credits** is added while the credits summary offers packs
  ([43](43-play-billing.md) BL-11; it opens the Buy credits page and a grant ticks the step) and
  never appears in the `site` build. The step does not show a balance until
  the account and credits sync has finished: it shows a progress line for up to 10 seconds,
  then either the balance or "Couldn't load credits. You can check later in Settings."
  with no error screen, no blocking, and Skip always enabled. A successful redeem ticks the
  step. When a voucher assigned to the account's email is waiting (HA-48), the step adds
  "A voucher for N credits is waiting for you." and **Redeem voucher** opens the subpage for
  the soonest one. No free starter credits are granted (operator 2026-12-18); this is revisited
  later. *(test: slow sync shows progress then the calm message; Skip enabled throughout;
  redeem returns to the step)*

- ON-09 **Health Connect not available.** When `getSdkStatus` says unavailable or an
  update is needed, the Health Connect row says so, offers the Play listing link, and the
  setup continues. Logging still works and sync stays off (03 HC-04). *(test)*

- ON-10 **Back, skipping one step at a time, and leaving.** Back goes to the previous step without losing its
  result. Back on step 1 asks "Leave setup?", and leaving behaves as **Not now** (signs the
  user out of the unfinished sign-in, ON-04). Step 2 has no Back, since step 1 is
  already accepted and cannot be undone here. **There is no Skip all** (operator 2026-12-18):
  skipping everything must not be easy. Each of steps 3, 4 and 5 has its own skip (**Skip for
  now**, **Not now**, **Skip**), so a user who skips everything still passes through every
  screen and reads its explanation; Welcome is a single **Continue**. Sign out stays
  reachable from the overflow on steps 2..5. The system Back on step 6 finishes the setup.

- ON-11 **Denials are local and not re-asked at launch.** Each permission result
  (granted, denied, permanently denied) and the Drive result are saved locally. After the
  setup the app never shows a launch-time prompt for them. Each feature asks in context
  when it is first used, with the existing in-context explanation: camera on the first
  photo or barcode, microphone on the first dictation, Health Connect from the first review
  table save (HC-03), and Drive from Settings > Backup. A permanently denied permission,
  one Android will not show again, shows an **Open system settings** action instead of a
  dialog. A permission the user later grants in system settings is read from the system, so
  the local record is only a hint and never overrides what the system says.

- ON-12 **Telemetry is not part of the setup.** Onboarding contains no diagnostics text,
  choice or count, and the setup sends no onboarding or step events. Diagnostics and usage
  stays a Settings switch, default On (ST-15, OB-05). Notice to the user is the Terms and
  the Privacy Policy, which name diagnostics and where to turn it off (see Terms impact).

- ON-13 **Existing installs.** A signed-in install with no local `onboardingDone` (the
  internal testers, and everyone updating from before this feature) sees the setup once,
  starting at step 2 because Terms is already accepted (GA-05d) unless a newer version is
  required. Steps whose state is already satisfied start as done: permissions already
  granted, Drive already connected, credits already available. A user who has everything
  done sees only the Done step. *(test: each pre-satisfied combination)*

- ON-14 **Settings > Permissions and Run setup again.** Settings gains a **Permissions**
  page with the three rows of ON-06 (live state from the system, each tappable, or an Open
  system settings action when blocked) and a Drive row linking to Settings > Backup.
  **Run setup again** replays steps 2..6 with current states; it does not repeat Terms and
  never changes anything the user has not tapped. This replaces the GA-12 "Permissions"
  idea.
  A Health Connect grant from this page turns features on as ON-06 does, including sharing
  health summaries with Claude, so that chat can plan meals from health activity (operator
  decision 2026-12-23). On this page and in a replayed setup, only what the request newly
  grants is turned on: a switch the user turned off while its permission stayed granted
  stays off. A permission removed and then granted again is a new grant. A denied request
  changes no switch. Settings > Health Connect turns each switch off. *(test)*

- ON-15 **Sign-in states first.** Waitlist, deleted-account, rebind, pending deletion and
  update-required screens (GA-09, GA-L6, GA-L2) come before the setup; the setup starts
  only when the account state is ordinary. A Terms update (GA-05e) for an install that has
  already completed setup shows only the Terms reader, not the whole stepper.

- ON-16 **Layout and accessibility.** The stepper, content and bottom action block fit a
  small phone and landscape without hidden actions (the primary and skip actions stay at the
  bottom, 48dp, LK-22), respect system font scale and text-only fallbacks for icons, and
  use `ui/theme` tokens and Material Symbols. No emojis. Disabled actions give a visible
  reason (LK-27). Duplicate taps while a request is open are ignored with in-place progress
  (LK-26).

## Replaced and changed text

- 19: GA-12, GA-12a and GA-12b are replaced by a pointer to this spec. GA-05b..GA-05f
  keep their server contract and are changed only as ON-04 says. GA-05f's "then the app"
  becomes "then the setup (39), then the app". GA-06's list of synced seen flags is
  unchanged; no onboarding flag joins it (ON-01).
- 04: ST-16 is replaced by "After sign-in the setup in 39 introduces credits at step 5 and
  the estimates-not-advice line at step 2; the one-time hosted-AI intro screen no longer
  exists."
- 24: HA-70's "First run (ST-16)..." sentence is replaced by a pointer to ON-08.
- open-questions: GA-Q-perm is closed by this spec (answer: all permissions in the setup
  with in-context re-asks, ON-06, ON-11).
- 03: HC-03's "first launch" prompt is the Health Connect row of step 3; the in-context
  prompt on a failed write is unchanged.

## Terms and architecture impact

- **Terms impact (TM-01).** No new data collected and no new third party, but allowing Health
  Connect in the setup now also turns on sharing health summaries with Claude (ON-06), so the
  Terms and Privacy Policy must say that this is on once Health Connect is allowed and where to
  turn it off, and the Play Health Connect and data-safety declarations must match. The Terms and the
  Privacy Policy must (1) state that Diagnostics and usage is on by default, what it
  contains, and that it can be turned off in Settings > Diagnostics and usage; (2) say that
  acceptance happens in the app, after the user has read the Terms to the end on first
  acceptance (GA-05b wording already covers the recorded version and time). The text edits
  ship in the release that builds this spec and the `ahaarly-terms-reviewed` date is set
  against them (TM-05). The acceptance version only moves if TM-04 says the change is
  material; the diagnostics sentence only describes existing behaviour, so a version change
  is the operator's call at release.
- **Terms impact of the 2026-12-23 change (ON-14).** No new data and no new third party, but
  sharing with Claude now also turns on from Settings > Permissions. Terms section 7, the
  Privacy Policy's Health Connect section and the in-app privacy page name both places. It
  ships inside the unreleased 22 December 2026 Terms version, whose "What changed" line names
  section 7; no new version. The Play Health Connect and data-safety declarations must match.
  Architecture (ARCH-01): no change; the same data flow from another screen.
- **Architecture (ARCH-01).** No new service, store, dependency or trust boundary. The
  Terms copy is bundled in the app at build time with a CI version check. The local
  onboarding record is a DataStore addition. No diagram change is expected; confirm when
  built.

## Acceptance

Fresh install on a device with Health Connect and one without; denying each permission in
turn, including "Don't ask again"; revoking one in system settings and returning to the
app; rotation and process death on every step; signing in with a Google account that has a
Drive backup and one that has none; slow and offline credits sync; an existing signed-in
install updating to the build; TalkBack through all six steps; font scale 200%; landscape;
reduced motion on and off.

- ON-17 **Copy diet (2026-12-20).** Step copy follows UC-22 in [37](37-ui-conventions.md): the
  Terms step keeps only its heading, reader, scroll hint and tick; the Permissions step has no
  intro hint beyond the row reasons; the Done step has no "Here is where things stand" hint.
  *(test: the removed sentences do not appear)*
