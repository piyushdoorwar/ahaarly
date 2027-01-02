# 30 App look refresh

Status: Approved (LK-110 gained the capture checklist rows 2027-01-02, spec 28 LR-18, built 2027-01-02, phone check pending; LK-111..115 ruled and solid approved 2026-12-29, built in the app and preview (JVM and preview tests, lint passed; phone check pending); LK-103..110 motion for the states not yet covered approved 2026-12-25, built 2026-12-29, phone check pending; LK-83..98 accessibility, safety and states round approved and built 2026-12-23 in the app and preview (JVM and preview tests in CI; TalkBack, 200% font and phone acceptance pending; LK-99..102 follow-ups approved and built 2026-12-23, phone acceptance pending); LK-62..82 motion approved 2026-12-19 and LK-54..61 calmer look approved 2026-12-19, both implemented in the preview and native on 2026-12-19 (JVM and preview tests passed; device acceptance pending; approximations listed under LK-61 and LK-82); LK-53 edge bounce added 2026-12-18 and built in native and preview (unit tests passed, device acceptance pending); LK-22 photo-remove overlay implemented in Compose and preview; proposal/review rows omit repeated food date/time while editors retain it; targeted tests passed, instrumentation/device acceptance pending; existing look built except LK-19 partly built; LK-20..32 interaction and button polish approved 2026-12-12, LK-21 shared action/capture sheet and editor focus slice implemented; LK-22 date/review/search touch-target slice implemented; LK-24/26/27 partial (including meal-plan action feedback, local label review, packaged portion and drink proposal validation, reviewed backup restore blocker feedback, and scoped food review action feedback, cited web-product confirmation feedback, catalog-sharing confirmation preview parity, and saved-food deletion/usage-clear preview parity); LK-31 automatic update check switch slice implemented (website build) Health Connect screen switch slice and Settings switch preview fixtures (pending, failure, opt-out cleanup) implemented; CI/preview/device acceptance pending; LK-33..40 approved 2026-12-14; single 16px browser design implemented; LK-33 Dashboard group spacing implemented (CI/device acceptance pending); LK-36 FlowRow and food-detail divider spacing tokenized; broader native parity tracked separately) LK-10 status-line spacing (8dp to the reply, 24dp from the previous turn) built in native and preview on 2026-12-20 (JVM and preview tests passed; device acceptance pending).

The Developer Tools website (an internal tool I built elsewhere) has a look that works well:
a deep header band with a two-tone title and quiet decorative shapes, a sidebar card whose
current item is filled, icon tiles on cards, a tinted table head with small capital labels,
tinted status pills, and thin meters. The admin console already borrows this structure in
Ahaarly's colours (spec 29, WS-07). This spec brings the same ideas to the Android app, sized
for a phone, so the app, the site and the admin read as one product.

It borrows structure, not colours. Everything stays in Ahaarly's green family, and the chat
stays as quiet as it is now: logging food is the main job, and nothing here takes space from
the conversation or the composer.

These requirements govern the look where they overlap [DESIGN.md](../DESIGN.md),
[07 Confirmation](07-confirmation.md), [14 Chat interaction](14-chat-interaction.md),
[16 Profile and navigation](16-profile-and-navigation.md),
[17 Dashboard](17-dashboard-and-hydration.md), [26 Food log](26-food-log.md) and
[04 Settings](04-settings.md). When this spec is approved, its tokens and components move
into DESIGN.md first, and each screen is tried in the [local UI preview](../ui-preview/README.md)
before it is built in Compose.

## Principles

- LK-01 **Ahaarly's colours only.** The website's teal, lime, cyan, lilac and indigo are not
  used. Primary actions stay `primary` green with `onPrimary` text: there is one action colour,
  not a second one for buttons. Light and dark both follow the system setting, as now.
- LK-02 **The chat stays quiet.** The chat header (PR-01), the totals strip, messages and the
  composer keep their current layout (LK-55 only steps the totals' calorie figure up to
  `titleMedium`). The band (LK-04) is for the other top-level pages,
  where a clear page name helps and space is not tight.
- LK-03 **New tokens, no raw colours.** *(Revised by LK-54, 2026-12-19: the app band is a
  flat `bandStart` fill; `bandEnd` stays for progress tracks and `bandHighlight` only for the
  admin band.)* The band adds four tokens to `AhaarlyColors`, the
  same in light and dark (as `primary` is), derived exactly as the admin band (WS-07) so the
  two match:

  | Token | Value | Use |
  |---|---|---|
  | `bandStart` | `#084928` (`primary` 60%, black 40%) | Band gradient, top left |
  | `bandEnd` | `#06371E` (`primary` 45%, black 55%) | Band gradient, bottom right |
  | `onBand` | `#FFFFFF` | Band title's first word, description, icons |
  | `bandHighlight` | `#3CC27A` (dark-mode `accent`) | Rest of the band title, band ring |

  White on `bandStart` is about 10.5:1, and `bandHighlight` on `bandStart` about 4.6:1, so
  both pass for text. Everything else uses the existing tokens. *(test: the band composable
  and its shapes read only `AhaarlyColors`)*

## Page band

- LK-04 **A band names each top-level page.** Dashboard, Food log, My Foods and Settings
  (and the Meal planner, spec 25, once built) open with a band instead of a plain top bar.
  Detail pages (Profile, AI setup, Health Connect, Usage, the food label page), editors and
  sheets keep the plain top bar with Back.
  - **Shape.** *(Revised by LK-54 and LK-38.)* The band sits on the 16dp page margin and
    8dp below the status bar, with a 16dp radius and 12dp padding (LK-39), filled flat with
    `bandStart`. No gradient, no shadow.
  - **Content.** One compact row has Back (or the drawer button, where the page has one) on the
    left, a text column next to it, and the page's actions on the right. Icons use `onBand`
    and keep their 48dp touch targets. The text column has the title in `titleLarge`, all in
    `onBand` (one colour since LK-54). Below it, a `bodyMedium` line in `onBand` at 85%
    says what the page is for or shows the fixed day label (FL-02). The row grows when text
    wraps on a narrow screen or at a larger font size. TalkBack reads the title as a heading.
  - **Shapes.** *(Removed by LK-54, 2026-12-19.)* The band has no rings, disc or glow.
  - **Scrolling.** The band scrolls away with the page. Once it is out of view, a plain top
    bar (on `background`, `ink` title in one colour, the same Back and actions) fades in over
    150ms and stays pinned. It uses the same horizontal arrangement with 2dp vertical padding.
    With animations removed in system settings, it appears at once.

## Chat menu

- LK-05 **The chat menu reads like the site's sidebar.** Its contents (spec 14) stay; their
  look changes. Since NV-04 (2026-12-17) the drawer has no Dashboard row and no footer, so
  the Dashboard and Footer items below no longer apply; New chat follows Search chats
  directly:
  - **Top.** The Ahaarly mark in a 36dp tile and "Ahaarly" in `titleMedium` `ink` form
    a plain heading without an enclosing border or action. Its label lines up with
    the controls and chat names below it.
  - **Controls.** Leave 8dp after the heading and 6dp between Dashboard, Search chats
    and New chat. Use a shared 40dp leading slot centred horizontally and vertically,
    a 12dp gap, and a single label start edge for the heading, actions, search (both
    states), chat rows and profile. Standard action/chat glyphs are 24dp; the calendar
    is 32dp for legible digits, centred on the same axis.
  - **Dashboard** is a navigation row: 48dp high, 12dp radius, the icon and
    `bodyLarge` label in `ink`. Pressed, the row takes a `primaryTint` fill with
    `accent` text and icon.
  - **Search chats** is the inline search control (MN-02) below Dashboard: 56dp minimum
    height, 12dp radius, `surfaceRaised` fill, no resting border, and a 2dp `accent`
    outline on focus. The icon, placeholder/text and field geometry must not shift
    between inactive and editing states. The clear action stays at the trailing edge.
  - **New chat** is a borderless full-width navigation action below Search chats,
    matching Dashboard's height, radius, typography, pressed and focus states.
  - **Chats.** Leave 16dp before the small `labelMedium` `muted` section label "Chats".
    Keep the brand, controls and Chats label pinned above the independently scrollable
    conversation/search-results viewport (MN-04). Chat names keep the same start edge
    in every row. The open chat's `primary` fill
    spans the full row, including the space reserved for its options button. Its text
    uses `onPrimary` at medium weight and its calendar or chat icon uses `primaryTint`.
  - **Footer.** Superseded by NV-04 (no footer). The planned credits meter is replaced by
    the chat header's credits ring (NV-12).

## Cards, tiles and starters

- LK-06 **Domain icon tiles.** *(Narrowed by LK-59, 2026-12-19: only meal and table headers
  keep a tile; other cards use a plain `ink` glyph.)* A compact header (LK-09) uses a 32dp
  tile with a 12dp radius in `primaryTint`, holding the role's icon (IC-03) at 18dp in
  `accent`. The lettered tile (IC-07)
  keeps its own look, since it stands for a food, not a kind.
- LK-07 **Settings uses navigation rows (revised by LK-43..46).** AI setup, Health Connect,
  Backup and Usage form one Connections group; Privacy Policy and Terms of Service form a
  Legal group. A single column of flat rows uses a plain leading icon, readable title and
  optional muted description, and a trailing chevron. The whole row is actionable. Settings
  controls use open labelled sections. Important account content may use one filled surface.
  Interaction feedback follows LK-45; no resting outline around rows or icon tiles.
- LK-08 **Starters are cards.** The empty conversation (EC-01) keeps the bowl mark and
  prompt with no second line under it (UC-34), and shows its starters as full-width outlined cards instead of chips:
  `surfaceRaised` fill, no resting border, 16dp radius, `bodyLarge` `ink` text, 8dp
  apart, with the LK-45 focus/pressed feedback. The equal-width starter stack is centered on the same axis as the mark and prompt, fills the available width up to 372dp (372px in preview), and centers each label. Nothing is written under the composer (UC-34). Follow-up buttons (FU-01) stay chips.

## Tables, steps, badges and meters

- LK-09 **Table cards.** The proposal card (CF-01), the review sheet's table (CF-11) and the
  Food log's meal sections share one look:
  - A header row: a 32dp icon tile (the meal's icon, IC-04, or `restaurant` for a mixed
    proposal), the title in `titleSmall` `ink`, and the count at the trailing edge in
    `labelMedium` `muted` ("3 items").
  - A column head on the card's own surface with a 1dp `border` line under it, labels in
    `labelMedium` sentence case in `muted`, no letter spacing (revised by LK-59).
  - Rows with 12dp vertical padding and a 1dp `border` line between them (none under the
    last). Numbers use tabular figures.
- LK-10 **Finished steps are one quiet line.** While a turn runs, the status line stays as
  it is (spec 14, spec 15). When the turn ends with lookups or app actions done, one line
  above the reply in `labelMedium` `muted` with the IC-05 done glyph sums them up, grouping
  repeats with a count ("Checked your saved foods, read 3 foods"). Tapping it expands the
  list of steps, one per line, each with its status glyph; a failed step shows in `warning`.
  The line is collapsed by default and nothing about it is sent to Claude. The local replies
  of logging without Claude (25 MP-73: "From My Foods", "Entered by you", "From your meal
  plan", "Read from label") use the same line, with the same glyph, size and colour and
  nothing to expand, so every way of logging looks alike. *(test: repeated steps of the same kind group into one entry with their
  count; the four local replies render as this line)*
  **Spacing (added 2026-12-20).** *(Observed: the line, with its 48dp row, sat about 40dp
  below the previous message and 24dp above the card, so it read as floating.)* The line
  belongs to the reply under it: its text sits 24dp below the previous message (the normal
  turn gap) and 8dp above the card or reply it describes. The visible row is only as tall as
  its text; the tappable steps line keeps a 48dp touch target by extending the touch area
  past the row (Compose gives a clickable its default 48dp minimum touch target
  without growing the layout), never by adding visible space.
  The local replies, which expand to nothing, need no target. *(test)*
- LK-11 **Badges and meters.**
  - A badge is a pill: full radius, `labelSmall`, 2dp by 8dp padding, an optional 12dp icon.
    Tones: neutral (`surfaceRaised` with `muted`), good (`primaryTint` with `accent`), check
    (`warning` on a 10% `warning` fill), bad (`danger` on a 10% `danger` fill). The
    low-confidence "check this" tag becomes a check badge, a failed sync a bad badge, and a
    preview feature's "Beta" label a good badge.
  - A meter is a 6dp bar with full radius: a `border` track with an `accent` fill, and its
    figure as text beside or below it, never only in the bar. Dashboard target bars (DH-02)
    take this shape; their colours stay as spec 17 says.

## Motion and accessibility

- LK-12 Pressed and focused colour changes take 120ms; the pinned top bar fades in 150ms
  (LK-04). No bouncing (LK-64 and LK-62 add a press scale and springs without overshoot). All of it follows the system "remove animations" setting.
- LK-13 Text meets 4.5:1 against its background in both modes, band text included. Touch
  targets stay at least 48dp. Focus is always visible on cards and rows (a 2dp `accent`
  outline) for keyboard and switch access. Header icon buttons on the green band keep
  their `onBand` glyphs when pressed or focused: the Material ripple and pressed state are
  a translucent tint of `onBand` over the band, and the focus outline uses `onBand`. Their
  tooltips are Material tooltips, shown on long-press (and on mouse hover or keyboard
  focus where the phone has them); they are drawn in their own window above the screen,
  so the band never clips them, and they close when the screen or a sheet changes.
- LK-14 **A save is felt, not only read.** When a reviewed proposal is saved (CF-06), the
  summary row's done glyph draws its tick (200ms) and the row pulses once (scale 1.0 to
  1.03 and back, 200ms) with the system confirm haptic. A save to My Foods does the same on
  its confirmation row. Nothing else pulses: the effect stays rare so it keeps its meaning
  (widened to the LK-63 moments, 2026-12-19).
  With animations removed, the glyph appears at once and only the haptic remains.
- LK-15 **The same element changes in place.** A state change grows or shrinks the element
  the eye is on instead of swapping it for a new one: the proposal card collapses into its
  own summary row (CF-06), and the finished-steps line expands into its steps (LK-10), each
  animating its size over 200ms while the old and new content cross-fade. The list does not
  jump; content below moves with the size change.
- LK-16 **Icons in the same place cross-fade.** When one icon replaces another in the same
  spot (Send and Stop, SR-01; the sync state glyph, CF-06; mic and Send), the old one fades
  and scales to 0.8 while the new one fades and scales in from 0.8, over 150ms, with a light
  blur during the change where the OS supports it (Android 12 and later); otherwise a plain
  cross-fade. Never a hard swap, which reads as a glitch.
- LK-17 **Focus is staged.** A modal sheet or dialog (the CF-12 review sheet, edit sheets,
  confirmations) dims the screen behind it with the Material scrim, and nothing behind it
  animates while it is open. Lists use the edge bounce in LK-53 (amended 2026-12-18; before
  that, lists kept Android's own stretch overscroll and the app added no bounce).
- LK-18 **The more often something is used, the less it moves.** Everyday actions (opening
  the chat menu, sending a message, switching days, typing) use the short LK-62 motion
  and nothing more (revised by LK-62..82). The LK-14 to LK-16 effects are for moments that change state
  a few times a day. Menus list the actions for that item only, most used first and
  destructive last, and no more than five; rarer actions live on the screen they belong to.
- LK-19 **Every tap answers within 400ms.** The pressed state shows at once. A change the
  app can make locally appears at once: my message enters the chat before the request
  starts, and Save collapses the card to its summary with "Syncing" before the Health
  Connect write returns (CF-06). Work that waits on the network or Health Connect shows its
  progress or status text within 400ms (spec 14, streaming replies), never a frozen button.

- LK-19a **Consistent explicit refresh and check feedback.** Use the shared refresh action
  control for compact asynchronous reads/checks where a trailing refresh icon is appropriate.
  Preserve its 48dp slot, immediately show progress with an accessible operation label,
  reject duplicate activation while running, and keep progress perceptible for at least
  600ms on fast explicit checks (no extra network calls). Use the existing motion policy;
  when motion is disabled, keep a static progress glyph and accessible status instead.
  Preserve usable values during transient errors. End with truthful feedback: updated,
  unchanged/up to date, no data, failure/retry or a review ready for confirmation.
  Prefer a transient snackbar or the existing inline status; background refreshes do not
  announce routine successes. Do not label a review as synced or a cached read as fresh.
  Apply to Activity step refresh, website-APK update check and Drinks sync-review preparation;
  extend to catalog recheck and other relevant explicit retry/read controls as their
  existing state and confirmation flows permit. No automatic writes, no artificial success,
  and no delays to critical saves or navigation.

## Cross-surface interaction polish (LK-20..25, approved 2026-12-12; planned)

The uploaded 33-second “10 Design tips for better UI/UX” video shows pulse to confirm, shared-element expansion, icon crossfade/blur, native edge elasticity, masked reveals, staged focus, frequency of use, Fitts's law, Hick's law and the Doherty threshold. Frequency of use appears as an additional labelled example; the final numbered tip is not disclosed. LK-14..19a already govern much of this; do not rebuild compliant behavior. Apply the following extensions to new and existing screens, with WS-08/09 covering web surfaces.

- LK-20 **Truthful feedback and continuity.** Reserve the LK-14 tick/pulse for a confirmed meaningful local commit (food/drink saved, saved food created, plan saved, where the domain confirms persistence); never for navigation, a draft, an unchanged refresh, an AI estimate, a pending backup or remote sync. Distinguish “Saved locally” from “Synced” where they differ. Do not replay on recomposition, back navigation or restore. Preserve the triggering control's bounds, list identity and scroll anchor through loading, expanded details, retry and completion (LK-15/16, LK-19a, BK-24a); only resize a card when the content genuinely changes. A pending control remains recognisable, duplicate activation is prevented, and failure preserves entered values and offers a scoped retry. No new haptics for repetitive operations or non-success; no false progress.
- LK-21 **Focus and motion budget.** A sheet/dialog stages one task: move accessibility/keyboard focus into it, prevent interaction with background, suppress background decorative motion, and return focus to the opener (or logical surviving control) on dismiss. Preserve back/escape/cancel, scroll and draft state. Everyday chat, date changes, food logging, list/filter and queue actions must remain fast; use native defaults and the existing 120/150/200 ms timing conventions rather than adding entrance effects. Edge behaviour follows LK-53 (amended 2026-12-18: this rule used to say "no custom rubber band"); no masked entrance on Android. The 400 ms feedback budget is not extended by animations. Reduced motion removes optional movement/blur but retains text, focus, status and semantics; no animation may gate interaction.
- LK-22 **Fitts's law: reachable, generous actions.** Audit each frequent path (chat composer, Add food/drink, dashboard activity refresh, date navigation, My Foods scan/search, review/save, meal plan, Settings) for an effective target of at least 48dp, non-overlapping hit regions except for an intentional overlay whose foreground action takes precedence, enough spacing between adjacent targets to avoid accidental taps, accessible names for icon-only controls, and logical proximity to the content acted on. Prefer full-row targets for a single row action, separate trailing actions when present, and reachable primary actions on small screens with keyboard/large text. Keep existing navigation patterns; don't move destructive actions closer merely to reduce distance.
- LK-23 **Hick's law: progressively disclose choices.** Keep one dominant next action per task/section, use contextual secondary actions and existing LK-18 maximum five item-menu actions. Put rare advanced options in their owning detail/settings screen, not behind an unlabeled icon. Keep scan/photo/manual choices, correction/undo and safety-critical alternatives discoverable. For meal planning and capture, reveal the next relevant step/only missing fields and retain already known values. Do not hide nutrition provenance, unknown fields, sync status, or confirmation/consent controls. Validate that novice users can still find secondary tasks.
- LK-24 **Doherty response contract.** Preserve LK-19 immediate press state; every explicit user action must acknowledge within 400 ms of activation, measured to first visible meaningful feedback (not merely request start). For slow reads/writes, display scoped pending/progress, preserve previous usable content, provide honest determinate progress only with a denominator, and show terminal updated/unchanged/no-data/saved-local/synced/error as applicable. Local reversible changes may update immediately; nutrition persistence, Health Connect, Google Drive, account and operator mutations must never claim remote success before acknowledgement. Guard duplicate submissions; retain user input after failure; reconcile uncertain outcomes before retry. A 400 ms acknowledgment target is not a 400 ms completion guarantee. Existing fast-check 600 ms perceptibility rule (LK-19a) is not a delay to navigation or critical saves.
- LK-25 **Preview and acceptance gate.** Before changing UI code for an affected flow, update its local UI preview/design example, then review against Android (and web/admin where relevant); preview fixtures simulate latency, offline/error, retry, no data, unchanged, confirmed success and uncertain completion without real writes. Check light/dark, narrow and wide layouts where applicable, large text, keyboard/TalkBack, reduced motion, focus return, repeated rapid activation, stable scroll/geometry, and accessibility announcements. Measure input-to-feedback under ordinary and throttled/offline conditions; record timing samples and report exceptions (do not mark built solely on a preview). Use existing component contracts and tests first; add regression checks for state transitions, hit targets and duplicate prevention as appropriate. Release acceptance remains pending until real device/browser verification; do not treat a spec-only change as implemented.

## Button and control microinteractions (LK-26..32, approved 2026-12-12; planned)

Source: uploaded `uiux2.mp4` (~24 seconds), “11 app buttons that don't feel like AI SLOP”. Visual sequence: spinner/check (3–5s), hold to fill (5–7s), slide to confirm (7–8s), shake on error (8–9s), heart pop with buzz (9–11s), grows to screen (11–12s), “Copied” then reset (12–14s), explains why gray (14–16s), plus menu (16–18s), bouncy switch (18–20s), liquid glass (20–21s). The examples are inspiration, not literal component requirements. LK-14..25, LK-19a and BK-24a remain authoritative: no fake success, extra bounce, reduced-motion violations or slower routine actions.

- LK-26 **Async button state and copy feedback.** Extend existing shared action/progress and save-feedback components rather than inventing per-screen spinners. For an explicit operation, keep the control or its owning result row identifiable and its hit/label geometry stable: idle → meaningful pending (within LK-24 budget) → truthful terminal state (success tick/label, unchanged, failure/retry or pending reconciliation). Keep input and previous usable data; guard double-submit, respect cancellation where supported; show real percentages only when measurable. Check only after the relevant persistence/remote acknowledgment; local save is not Health Connect/Drive sync, draft is not approved, and a download request is not a completed download. Reuse LK-14 one-time tick/pulse and optional system confirmation haptic only for meaningful committed actions; do not add heart/favorite affordances, reward animations, or extra haptics for routine interactions. Explicit copy action gets immediate local “Copied” (optionally check icon) for about 1–2 seconds then resets without resizing; announce success once, avoid duplicate platform clipboard notices; fallback to an existing scoped snackbar/status if the initiating menu closes. Clipboard error must say copy failed, with retry/manual selection as appropriate. Do not copy automatically, expose secrets, persist clipboard contents in telemetry or add permanent per-message buttons contrary to spec 14. Copy feedback does not imply a food entry was duplicated.
- LK-27 **Explain unavailable actions and validation.** A disabled primary/task action has a visible, concise reason near the action or associated field, and actionable next step when one exists (e.g. “Enter a positive serving size”, “Allow Health Connect”, “Complete required nutrition values”, “Wait for this save to finish”, “Select a draft to review”). Show reasons without relying on hovering/tapping a disabled element, color, or icon alone; retain accessible description, readable contrast and native disabled semantics. Avoid repeating obvious busy text already shown. On validation failure, keep input, identify affected fields, use accessible error text and focus/scroll to the first actionable error on submit; for async failures distinguish validation, permission, offline, stale revision and server failure. Optional one brief, low-amplitude error emphasis only for an explicitly rejected input if prototype review demonstrates value (approved for a refused voucher code by LK-80); static error is the default, no repeated shake, no form/page movement, no motion in reduced-motion mode. Never reveal privileged availability details or mark valid fields invalid. No disabling the only route to a safe recovery.
- LK-28 **Deliberate confirmation, not gesture friction.** Hold-to-fill and slide-to-confirm from the video are optional prototype candidates only for rare irreversible high-impact actions (e.g. permanent product deletion, destructive restore where applicable), not ordinary saves, review approvals, toggles, consent, or account sign-in. Existing explicit dialogs/pages, typed reference, reason, authorization, reauthentication, audit and server-side confirmation rules remain mandatory. Never require a hold/drag as the only way; equivalent labelled click/tap and keyboard/screen-reader/switch-access confirmation is available with identical safety, and cancel/back works without mutation. If a prototype is chosen, fill represents gesture progress, not backend progress; release/cancel/pointer loss before threshold resets without submitting; at completion proceed once through the existing confirmation contract, not a second destructive path. Require accessibility and accidental-activation review before approving any actual gesture implementation; otherwise retain plain confirmation. No gesture implementation approved by this spec.
- LK-29 **Shared-element navigation continuity.** *(Approved for photos and rows by LK-71 and LK-75, 2026-12-19.)* Extend LK-15 beyond inline cards only where it makes origin/destination clearer: a food detail or image/capture preview may transition from its originating row/thumbnail into the destination and back with stable identity, scroll anchor and no duplicated semantics. Existing native predictive back and focus return remain; use default navigation or short fade when unsupported, interrupted, deep-linked, reduced-motion, or destination is not meaningfully related. Do not scale the whole screen, delay navigation, animate every menu tap or require a shared-element dependency. Prototype one meaningful case first; preserve existing review route and logical back behavior.
- LK-30 **Contextual add menu.** Reuse ActionSheet / CaptureSheet and existing labelled Add food and Barcode entry points. A compact plus may disclose 2–3 common related actions (manual entry, saved food, scan/capture only where supported by the domain); no new global floating action button, duplicate navigation or forced radial/speed-dial menu. Prefer a labelled normal button if only one action exists; for multiple choices keep the opener stable, show text plus icons, preserve existing permissions and scope, dismiss outside/back/Escape, stage focus, return focus, no overlapping targets or accidental activation, and retain a discoverable route to every existing action. Existing LK-18 and WS-07 limits still apply; no new capture route is implied.
- LK-31 **Preference switches reflect persisted truth.** Reuse native Material/native web switch semantics and ST-21; the thumb and track can transition naturally, without custom bounce or extra haptics (LK-12/18/21). During async persistence show scoped pending state, prevent duplicate updates where necessary, announce saved value or error, and keep the last committed value on failure except ST-21's opt-out cleanup case; never optimistically turn on sharing/diagnostics/privacy consent. Provide visible label and explanation; preserve keyboard, TalkBack, focus, contrast, and reduced-motion behavior. No extra animation for repeated toggles.
- LK-32 **Surface effects are bounded.** “Liquid glass” is not a product-wide theme. Keep existing opaque/token-based buttons, admin tables and brand colors. Optional translucent controls only over nonessential imagery/photo or capture previews where a prototype shows clearer content and controls still meet contrast in light/dark and over bright/dark imagery. Provide opaque fallback (unsupported blur, performance/battery, accessibility or reduced transparency); no live refractive distortion, no blurred nutrition text or sensitive content, no glass on primary save/confirm, admin data/forms or routine navigation. No theme migration or glass implementation approved by this spec.

Acceptance extends LK-25: add preview fixture cases for pending→success/error/unchanged, copy success/reset/failure, disabled reason and correction, duplicate activation, stable widths and anchors, focus/back/cancel, narrow/large-text and reduced-motion, and persisted switch failure/opt-out cleanup. If optional gestures or glass/shared-element experiments are pursued, preview first with cancellation, alternative input, contrast and performance; reject if they introduce friction, visual instability or unclear safety. No application or preview code is changed by this spec approval.

Initial LK-24/26/27 settings slice (partial): Profile explains invalid optional targets
beside Save with matching Android/preview validation, pending labels distinguish profile
and photo updates; AI key test has scoped pending and terminal feedback. Preview retains
local profile-save semantics when offline, prevents repeat submission and exercises the
validation gate. Existing secure-key handling, confirmations and persistence contracts
remain unchanged. CI, actual timing/accessibility/geometry checks, broader failure and
retry fixtures, and remaining app/admin/public surfaces are still pending.

## Borders, dividers and field outlines (LK-33..35, Approved 2026-12-14; native parity pending)

Source: uploaded `uiux3.mp4` (~85 seconds), "Stop adding borders", seven rules on a dark
settings panel: space instead of lines between groups, a background shift instead of a
border, one divider per level, lines at 6 to 8% opacity, inset row dividers, tables with
horizontal lines only, borders reserved for state, and the edge case that inputs keep a
3:1 outline. The closing plugin advert is not a recommendation. Ahaarly already follows
most of this: `border` is about 1.3:1 against `surface` in both themes (the video's 6 to 8%),
LK-09 tables have no vertical rules and no line under the last row, and state already uses
`accent` (LK-07 pressed line, focused field, selected chip). The real gap is field outlines:
Material's `outline` role is `borderStrong`, about 1.6:1 on `surface` in light mode and 1.7:1
in dark, and the admin's resting inputs use `border`, so an empty field can read as plain
text. These requirements extend LK-06..09 and LK-22..25; they do not replace the bordered
card, which stays Ahaarly's look (a fill alone cannot separate a card in light mode, where
`surface` on `background` is about 1.02:1).

- LK-33 **Space and fill group; lines do not.** Sibling groups on a page (Settings sections,
  Food log meal groups, Dashboard sections, Health Connect permission groups) are separated
  by a 24dp gap and their own label, not by a divider. Inside a bordered card, a sub-group is
  separated by spacing or a `surfaceSubtle` fill, never by a second, nested border (extending
  the saved-food snapshot rule in DESIGN.md to every card). Complex content cards keep a quiet boundary where needed; simple action cards and navigation under LK-43..46 use fill or open rows.
- LK-34 **One line per edge, inset in lists, horizontal in tables.** A list inside a bordered
  card draws a divider only between rows: none above the first row or under the last, where
  the card's border already is. In icon-led rows (tile or glyph, then text, such as
  turn outcomes, Settings rows, chat menu groups, Health Connect permissions) the divider
  starts at the text's start edge, so the icons line up as one column, and ends at the
  content's end edge; full-width dividers are only for tables. Tables (LK-09, the review
  sheet, Usage, admin tables) keep horizontal row lines and no vertical rules; columns are
  separated by alignment, with numbers end-aligned in tabular figures. Dividers stay 1dp
  `border`, never a stronger neutral. *(test: a list in a card draws no divider before the
  first row or after the last; an icon-led row's divider starts at the row's text start)*
- LK-35 **Field outlines are visible at rest; borders otherwise mean state.** A new token,
  `fieldBorder`, outlines every editable field at rest: text fields, form dropdowns
  (SelectField), the secure key field, and admin `input`, `select` and `textarea`. It meets
  at least 3:1 against both `surface` and `background` in each theme (WCAG 1.4.11). Approved
  values: light `#7F8B84` (about 3.5:1 on `surface`), dark
  `#757A77` (about 3.8:1 on `surface`). Focused fields keep `accent`, invalid fields
  `danger`, and a disabled field may fall back to `border` (disabled controls are exempt) as
  long as its label stays readable. `border` and `borderStrong` keep their values, so cards
  and dividers stay quiet. Map `fieldBorder` through the field colours, not by raising
  Material's `outline` role for every component, unless an audit shows nothing else reads
  `outline`. The composer keeps its quiet panel (LK-02): its resting panel uses `border`, not `fieldBorder`; focus uses `accent`. There is no alternate composer design. Outside fields, a neutral border never signals state: focus, selection,
  pressed and error use `accent` or `danger` (LK-07, LK-21), so no card gets a darker or
  thicker neutral border on press or hover. DESIGN.md's token table (where `borderStrong`
  is still described as the focused field border) and component rules are updated with the
  code. *(test: `fieldBorder` is at least 3:1 against `surface` and `background` in light and
  dark; the shared text-field colours use `fieldBorder` when unfocused and `accent` when
  focused)*

Preview first (LK-25): update the `ui-preview/` Settings, Profile, Food log and review-sheet
examples, check light and dark, large text and narrow widths, then change the composables.
The preview is implemented; native parity must be verified separately.
Terms: no change (visual only; no new feature, data flow, AI output or third-party service).

## Spacing scale, groups, margin and padding (LK-36..40, Approved 2026-12-14; native parity pending)

Source: uploaded `uiux4.mp4` (~38 seconds), "Messy to clean, 5 spacing rules", on a booking
screen: adding more space is the mistake (things float apart and the primary button drops
off the screen); instead pick one scale (8, 16, 24, no random numbers), group things (8
inside a group, 24 between groups), keep one margin so everything starts on the same line,
give a card the same padding on every side, and leave room for thumbs (48dp buttons, 8dp
between them). All five are sound and apply to a phone app. Where Ahaarly stands:

- **Scale.** DESIGN.md names 4, 8, 12, 16, 20, 24 and 32dp, but nothing enforces it: there
  is no spacing token in `ui/theme`, and the composables use about 110 off-scale paddings
  and gaps (6dp 36 times, 10dp 22, 14dp 20, plus 2, 3, 5, 7 and 9dp).
- **Groups.** LK-33 already puts 24dp between sibling groups. Inside groups, gaps of 4, 6, 8,
  10 and 12dp mix, sometimes in one card, so the inside and between gaps do not always
  read as two different distances.
- **Margin.** Pages start content on different lines: the chat, Settings, Food detail,
  Drinks and the meal plan at 20dp; Food log, Dashboard and My Foods lists at 12dp with a
  16dp header; the Dashboard overview at 14dp; the band (LK-04) at 12dp.
- **Padding.** Cards mostly use 16dp, but starters (LK-08) are 16 by 14dp and some cards
  use different top and side insets.
- **Thumbs.** 48dp targets are already the rule (DESIGN.md, LK-22), but LK-22 asks only for
  "enough spacing" between adjacent targets, without a number.

The video's three-value scale is too coarse for dense phone parts (badge padding, a label
over its value), so the scale keeps 4 and 12 and drops 20.

- LK-36 **One spacing scale, as tokens.** A new `AhaarlySpacing` in `ui/theme` holds the only
  spacing values: `xxs` 2dp (inside badges and pills only), `xs` 4dp, `s` 8dp, `m` 12dp,
  `l` 16dp, `xl` 24dp, `xxl` 32dp. Every padding, gap (`spacedBy`, `Spacer`,
  `PaddingValues`, content padding) in `ui/` reads it; component sizes (icon, tile, target
  and row heights, radii) are not spacing and keep their own values. Off-scale values move
  to a neighbour (6 to 4 or 8, 10 to 8 or 12, 14 to 12 or 16), chosen per place in the
  preview. DESIGN.md's scale becomes this list, and CLAUDE.md's token rule gains
  spacing. *(test: no padding or gap in `ui/` outside `ui/theme` uses a literal dp value)*
- LK-37 **Small gaps inside a group, large gaps between.** Within a group, related items sit
  `xs` (a label over its value, a title over its one-line description) or `s` apart (rows
  of chips, a field under its label, buttons in a row). Sibling cards in a list sit `m`
  apart (as LK-07). Groups sit `xl` apart with their own label (LK-33). The gap between two
  groups is always at least twice the largest gap inside either, so grouping reads from
  space alone.
- LK-38 **One page margin.** Every full-screen page lays its content on one start and end
  line, `l` (16dp) from the edge inside the existing 640dp centered column: the chat,
  composer, Food log, Dashboard, Drinks, My Foods, Food detail, meal plan, Settings and its
  pages, Profile, and the band's outer inset (replacing LK-04's 12dp and DESIGN.md's 20dp
  side insets). Card edges, section labels, band and full-width buttons start on that line;
  content inside a card is indented only by the card's padding. Sheets and dialogs use the
  same `l` inset. This deliberately changes the chat's side inset from 20 to 16dp, an
  exception to LK-02's "current layout", because one line on every page matters more than
  4dp; 16dp is the approved margin for every page, with no alternate design or gutter selector. *(test: page content paddings in `ui/` use
  `AhaarlySpacing.l` as their horizontal inset)*
- LK-39 **A card's padding is the same on every side.** Cards, sheets, dialogs, banners and
  the band have one inner padding on all four sides: `l` for cards, sheets, dialogs and
  starters (LK-08's 16 by 14dp becomes `l` all round), `m` for compact cards (the collapsed
  proposal row, saved-food snapshot cards) and the band. Rows inside a card are not containers: they keep a 48dp
  minimum height with `l` start and end and `m` top and bottom. Pills, badges and chips keep
  their wider-than-tall padding.
- LK-40 **Room for thumbs, without pushing the action away.** Every separate touch target is
  at least 48dp (unchanged) and adjacent targets in a row, column or wrapping group keep at
  least `s` (8dp) between their visible edges, with no overlapping hit regions (sharpening
  LK-22's "enough spacing"). Spacing changes never push the screen's primary action
  (Send, Save on the review sheet, Add on Food log and Drinks) below the fold on a 360 by
  640dp screen at default font size; where content does not fit, the action stays pinned
  (DESIGN.md) rather than gaining more space above it. *(test: buttons in the shared action
  rows are spaced by `AhaarlySpacing.s` and each is at least 48dp high)*

Preview first (LK-25): apply the scale, margin and padding to the `ui-preview/` chat, Food
log, Dashboard, My Foods, Settings and review-sheet examples, check light and dark, large
text, 360dp and 600dp widths, then change the composables screen by screen. The preview is implemented; native spacing migration and device acceptance remain separate.
Terms: no change (visual only; no new feature, data flow, AI output or third-party service).

## Not taken from the website

- The teal, lime, cyan, lilac and indigo colours, and a second colour for buttons (LK-01).
- A sidebar that is always on screen: on a phone the chat menu stays a drawer.
- The right-hand panel with chat space used and calls; LK-10 covers steps inside the chat.
- Card shadows: the app keeps no elevation shadows (DESIGN.md).
- Masked wipe reveals for entrances: the app has no hero imagery or entrance moments that
  need one, and plain fades suit its calm look.

## Acceptance

- Open Dashboard, Food log, My Foods and Settings in light and dark mode: each opens with
  the band, with the title and description beside Back and any actions. Check at larger font
  sizes that the text can wrap and the actions still have 48dp targets. Scrolling hides the
  band and pins a plain top bar. The chat screen and detail pages have no band.
- Long-press the Food log plus: the whole "Add food" tooltip is readable outside the band
  in both themes, and the pressed plus keeps its white glyph.
- Open the chat menu and check the label alignment from the brand through the controls
  and chat rows. The open chat's green fill reaches the trailing edge. Type a full date
  or message text into **Search chats** and check that the existing list shows the matches.
- Open an empty daily chat: starters are cards, and the estimates line shows under the
  composer until the first message is sent.
- Get a proposal that needed two lookups: the finished-steps line sums them up and expands
  to both; the proposal card has the header row and the tinted column head.
- With TalkBack, the band's shapes are skipped and its title is read as a heading.
- Save a proposal: the card collapses into its summary row in place, "Syncing" shows at
  once, then the tick draws and the row pulses once with a haptic (LK-14, LK-15, LK-19).
  Send a message and stop it: Send and Stop cross-fade, never swap hard (LK-16). Open the
  review sheet: the chat behind dims and stays still (LK-17). With "remove animations" on,
  each change happens at once.

### LK-27 incremental implementation

- My Foods/capture editor: the existing validation gate drives a visible reason immediately beside Save and its accessibility state description, including a missing requested equivalent. The fixture preview uses the same preview save gate for live feedback and dispatch. Regression tests added; CI and device/browser visual acceptance pending. Other LK-27 surfaces remain planned.

### LK-26 clipboard implementation slice

Direct chat clipboard feedback and explicit action-copy outcome now distinguish success, known failure and uncertain interruption without adding permanent per-message controls. Preview and unit tests added; CI and device/browser acceptance pending. Other LK-26 action-state coverage remains planned.

### LK-20/24/26/27 Food log retry implementation slice

Preview-first scoped retry feedback and Android target/receipt checks now distinguish
running, fully updated, partial and uncertain nutrition sync/removal outcomes, keep
retry labels and stable section/entry keys, prevent duplicate activation and explain
busy controls. Interrupted confirmed records show locally saved/sync pending instead
of claiming a write is running. Existing confirmation, permissions and HC-06
idempotency remain authoritative. Tests added; CI, timing, device/browser visual,
focus and accessibility acceptance and other interaction surfaces remain pending.

### LK-22 incremental touch-target slice

- Implemented in Compose and preview: each staged-photo remove target overlays the thumbnail at top right, keeps a 48dp hit target and distinct accessible name, and adds no row height; tapping the unobscured thumbnail still opens it. Proposal and final-review rows omit repeated food date/time; item editors retain those fields. Targeted JVM and browser tests pass; instrumentation and physical-device acceptance remain pending.
- Food-date navigation and editable nutrition/drink review rows reserve at least 48dp; chat search hits reserve a minimum row height and use a labelled button action. Existing 48dp primary composer, dashboard refresh and Settings icon controls remain unchanged.
- Preview updated first; Android UI smoke tests cover distinct photo actions, minimum bounds and date navigation. CI, narrow/large-text device review and remaining LK-22 acceptance are pending.

### LK-24/26/27 meal-plan action feedback

Preview-first MP-26/24a slice adds a scoped preparing/discarding state, reserved meal action slot and busy explanations; persisted projection alone indicates review pending, logged or discarded. Existing linked request guards and confirmation remain authoritative. Tests cover targeted, blocked, pending, logged and unavailable states. CI and actual accessibility/geometry/timing acceptance pending; plan generation and review polish remain planned.

### LK-24/26/27 account recovery feedback

GA-L6 recovery and waitlist actions identify the operation while busy and explain blocked actions. Existing confirmation and identity checks remain unchanged. Preview fixture and unit tests added; CI and device acceptance pending.

### LK-27 local label review validation

The LR-05 editor now exposes the first actionable blocker using the existing review validation, marks the relevant field and describes the disabled action accessibly. Preview updates the existing footer without replacing input fields. No new save, catalog share or Health Connect path. Regression tests added; CI and device/browser acceptance pending.

### LK-27 packaged portion validation

BC-05 packaged portion review now shares the displayed blocker and dispatch gate, validates scaled nutrition and optional time, and marks affected inputs. Preview updates the existing review footer in place. Unit/preview tests added; CI/device/browser acceptance pending.

### CS-01 chat follow interaction

Spec 14 CS-01 governs interruptible, reduced-motion-aware scrolling to the newest reply/action end, with manual history pause and explicit resume. Preserve LK-17 background motion and LK-24/25 focus and confirmation safeguards. Android end anchor and layout observation plus preview follow intent implemented; CI/device/browser acceptance pending.

### LK-26/27 drink proposal editor

CF-04a drink proposal validation exposes the first actionable blocker, highlights the affected input and provides accessibility descriptions for disabled Apply/Remove. Preview distinguishes local proposal edits from confirmed drink logs, locks actions while pending and preserves edits on storage failure. Regression tests added; CI and device/browser acceptance pending.

### LK-27 food entry editor validation

CF-02/10 / LK-27 food entry editor slice: Apply and Review and save now expose the first actionable input blocker and accessible disabled-state explanation using the existing Android validation gate. The preview exposes and checks the same input categories before dispatch, and regression tests cover invalid values and valid zero. CI and device/browser acceptance pending; proposal persistence and final review behavior are unchanged.

### CF-11 final confirmation feedback

CF-11 / LK-24/26/27 final review slice: Android exposes a shared Save blocker with accessible disabled-state text for pending, stale, invalid and empty review states. Preview uses the same gate at rendering and dispatch, highlights invalid nutrient cells, locks repeated actions during local persistence, preserves the review on browser storage failure and reports local save separately from simulated sync. Regression tests added; CI and actual device/browser acceptance pending. Existing Health Connect and local transaction contracts remain unchanged.

### MP-40/41 meal-plan generation feedback

MP-40/41 / LK-24/26/27 generation feedback slice: the suggestion keeps a scoped generating state until the existing chat operation completes; pre-request errors retain a retryable suggestion, and persisted requests continue to use the existing chat retry/discard path. The synthetic preview supports revising an existing plan, retaining it on generation/storage failure and replacing it only on local commit. No nutrition write or preference mutation is introduced. CI, live Claude and device/browser acceptance pending; typed manual planning continues to use normal chat status, and linked review preview implemented in the follow-up below.

### MP-26a/27a linked review preview

The synthetic preview now uses the ordinary review sheet and its shared Save gate for
planned meals, scopes the pending request and retry/discard controls, retains open reviews
on plan replacement, and derives Logged only from committed local matching food records.
No real AI/Health Connect writes; automated projection and validation tests added.
Browser/device timing, focus return and accessibility acceptance remain pending.

### LK-21 shared modal focus implementation slice

Preview first (LK-25): scoped opener identity, nested dismissal, focus preservation on modal redraw and Tab/Shift+Tab wrapping exclude disabled, hidden and inert background controls; Escape follows existing cancellation. Android shared ActionSheet/CaptureSheet and DialogHeader stage keyboard focus on Close (or the first available action for an untitled sheet), retain native modal accessibility/window isolation, and route Escape to the existing guarded dismissal. Attachment, food log add, My Foods barcode/manual add/detail actions and draft review, message options, label insight and backup option openers use a window-aware return target; nested capture/review chains wait for the surviving window and removed targets fall back where available. No forced keyboard display, added animation, scroll reset or save bypass. Existing native AlertDialog and other specialised modal paths are not all migrated. CI smoke, device TalkBack/keyboard, browser focus, reduced-motion and timing acceptance remain pending.

LK-21 smoke recovery: the API 34 report showed a timeout at the initial ActionSheet Close focus, with seven other tests passing and one calibration test skipped. Observe native window focus and touch-mode transitions for each modal root, retry a rejected request over at most four placement frames (no animation or wall-clock gate), and establish/verify the emulator keyboard mode before activation. Keep all nested-close, Escape and draft-preservation assertions. CI rerun/device acceptance pending.

LK-21 Rename Chat slice: native AlertDialog stages keyboard focus on Cancel in its own window without requesting the IME; Escape, Back, outside dismissal and Cancel share the existing MN-03 saving guard. On dismissal or acknowledged save the originating history row is restored by stable row identity, with Dashboard as fallback if the row is removed or filtered out. The browser alert has no Close icon; it stages focus on Cancel, matching native, and restores the originating row by chat ID, with a logical destination fallback. Regression checks cover keyboard dismissal, persistence guards, retained edits after failure and preview rename/return. Other specialized modal paths and physical-device accessibility acceptance remain pending.

LK-24/25 interaction timing slice: the browser review workflow now measures a real click event to a scoped visible pending status plus a rendering-frame opportunity, with a 400 ms budget. Six samples cover Dashboard step refresh and Settings packaged-food preference persistence in ordinary, synthetic 2 s slow-response, and offline browser/fixture modes. Verify retained previous values, disabled repeat actions, truthful success/unchanged/failure and retry availability. Persist per-sample timing and exceptions as a CI artifact; no production telemetry, no real provider calls, no physical display-paint or Android timing claim. Other frequent paths, actual throttled production requests and physical-device acceptance remain pending.

### LK-27 AI choice card validation slice

SK-43: both food chat and My Foods use a shared Send blocker with visible text and
accessible disabled-state description. The preview renders the same reason and checks
it on dispatch. Selection, busy and answered behavior are unchanged. Unit and preview
regressions added; CI/device/browser acceptance pending. No architecture or Terms change.

### LK-27 composer Send validation slice

Spec 14: shared Android composer Send gate supplies the visible and accessible reason, with no warning on mic or Stop. Preview gate also guards dispatch. No changes to chat requests, attachment limits, capture or dictation lifecycle. Regression tests added; CI/device/browser acceptance pending. No architecture or Terms change.

### LK-27 attachment capacity feedback slice

DC-09/10: photo-only actions use one capacity gate with a visible remove-photo recovery and accessible reason. Barcode scanning is independent of photo capacity; the existing photo removal and picker limits are unchanged. Preview and unit regressions added; CI/device/browser acceptance pending. No architecture or Terms change.

### LK-24/26/27 camera capture readiness slice

DC-10/BC-02: shared CameraX initialization feedback uses the existing reduced-motion-aware activity status; photo capture shares its eligibility and button copy, exposes accessible failure and retry, and retains the existing cancellation and fallback routes. Synthetic chat preview models local camera startup and capture, failure independent of connectivity, and ignores completion after dismissal. Unit and preview regressions added; CI/device/browser timing and accessibility acceptance pending. No architecture or Terms change.

### LK-20/24/26 food preference suggestion feedback slice

MP-35 / RSI-07: targeted Add/Not now pending copy and persisted outcome, duplicate guards, rejection and interrupted claim guidance; the existing account-bound preference write and manual recovery remain authoritative. Preview models local browser persistence and rollback, independently of connectivity. Regression tests added; CI/device/browser timing and accessibility acceptance pending. No architecture or Terms change.

### LK-27 backup restore eligibility feedback slice

BK-05a: reviewed Drive restore points and local/Drive replacement confirmation explain a conflicting chat/save or ongoing backup operation without discarding the review. Preview fixture and unit regression tests added; CI/device/browser acceptance pending. Existing restore and confirmation contracts are unchanged. No architecture or Terms change.

### LK-24/26 chat-generated food review action feedback

Spec 14: scoped preparation and dismissal feedback for food review offers and target choice. Guard repeated activation, keep failed selections retryable, and leave Save and removal confirmations unchanged. Unit and preview regressions added; CI/device/browser acceptance pending. No architecture or Terms change.

### LK-24/26 web-product confirmation feedback

SC-07: local save and save-before-share identify the pending choice, explain unavailable sharing, lock duplicate submission and retain retryable errors. Source opening failure is visible. Preview adds an invented cited result and failure fixture. Existing consent and persistence remain authoritative. CI/device/browser acceptance pending. No architecture or Terms change.

### LK-25/26 catalog-sharing confirmation preview parity

SC-08 / PK-18: align the label-sharing preview with the existing Android first-share decision and separate operator submission. Show scoped progress, preserve review on failure, and distinguish a local commit from a failed contribution. Guard repeated activation and Back; use synthetic fixtures only. CI/browser acceptance pending. No architecture or Terms change.

### LK-25/26 destructive confirmation preview parity

MF-16 / UL-05a: pending, failure/retry, cancel and committed local success for saved-food deletion and usage-log clear. Preserve target identity and unrelated records, guard repeat activation and dismissal; announce status on the initiating surface. Preview tests cover both flows and storage failure; manual browser/device and timing acceptance remains pending. No architecture or Terms change.

### BK-16a Drive destructive-action preview parity

LK-25/26: simulated account-bound confirmation, pending lock, partial deletion and paused revocation failures, retry and acknowledged completion. Local data remains untouched; no real cloud operations. CI and browser acceptance pending.

### ST-05b key removal preview parity

LK-25/26: synthetic pending, pre-deletion failure, partial cleanup failure, retry and completion states. No real credential operations; CI/browser acceptance pending.

### GA-L2a account deletion submission preview parity

LK-24/25/26: synthetic pending lock, retryable failure, accepted receipt, pending gate and session-rejection check path; no real account operations or local data removal. Regression tests added; CI/browser acceptance pending.

### FL-18 Health Connect-only recovery preview parity

LK-24/25/26: synthetic scoped row/dialog progress, mutually exclusive actions, retryable errors, stale target review and acknowledged fixture commits. No real external writes; CI/browser acceptance pending.

### LK-33..40 approved design and implementation status

The browser preview exposes one approved 16px gutter, seven-value spacing scale, section separation, card padding, inset receipt/list lines, field-only resting contrast, focus/error states, quiet composer and touch-target/row spacing rules. Theme, device and text controls remain; competing design/composer controls are removed. Native implementation now includes the shared spacing token, 16dp primary page insets for chat, food log, Dashboard, Drinks, My Foods, Food detail and Settings, quiet composer and the shared dropdown field-border token with a contrast test. Native token migration now covers ordinary padding and gaps in Settings, chat, food capture, Dashboard, shared components, auth, privacy and site-update UI (LK-36); common off-scale values map to nearby approved tokens and fixed icon/target dimensions are unchanged. Shared Settings group spacing, the remaining chat page gutter literals, the receipt follow-up action gap and Food detail rule divider now use tokens. The regression test checks the approved scale and direct literal spacing in the migrated screens, including nested conditional padding. Context-dependent offsets, semantic grouping, divider alignment, remaining complex expressions and actual browser/native layout, touch-target and device acceptance still need review; do not mark LK-36..40 fully Built. WS-11/12 actual admin/public alignment remains separate.

LK-35 Settings field slice: shared native field colours now cover Profile, SelectField, secure API key, custom glass size and food preference/country inputs. Resting/focused/error/disabled mapping is regression-tested; food capture/editor fields are covered by the follow-up below; CI/device acceptance remains pending.

LK-35 food capture/editor slice: shared outlined field colours now cover saved-food entry and search, nutrition proposal review, packaged portion and barcode entry, local label review, drink editing, food log, chat rename/report and the active drawer search field. The quiet chat composer remains exempt. The existing light/dark field palette and contrast regression tests apply; Android CI and device acceptance remain pending. Authentication and Terms fixtures do not approve unrelated GA/NB requirements. Future UI changes update this single design and the specification together.

LK-25 browser review foundation: path-filtered Playwright workflow measures selected frame/gutter dimensions, field styles in light/dark and input retention while changing theme/device/text controls, and captures synthetic chat/Settings/AI setup screenshots. Actual rendered visual review and device acceptance remain pending.

LK-22/40 preview action reachability: review/save, packaged portion and entry/saved-food editor validation footers remain outside the scrolling region. Existing validation and confirmation contracts are unchanged. Browser geometry checks pending; no Android draft-theme migration.

Management preview alignment: LK-22/24/26/27/31 Profile pinned Save, failed local-save retry, structured preference chips, Today's plan panel, daily suggestion toggle and scoped step refresh states. Draft management layouts avoid double dashboard insets and wrap headers/controls. Browser/device acceptance pending; no production theme change.

LK-25 cross-surface review: see [screen and state coverage](../ui-preview/coverage.md) for the explicit screen inventory, requirement groups, automated journey evidence and outstanding release gates. Coverage is not a claim that every state or device has been accepted. WS-11/12 draft fixture comparisons and remaining Settings preview parity are included; production Draft changes remain unapproved.

### 2026-12-14 canonical polish (approved)

- LK-02/08/27: no redundant idle composer helper such as “Type a message or attach a photo.” The placeholder, attachment and dictation controls are sufficient. Empty text/whitespace still cannot send; preserve actionable blocking feedback when the Send action is visible, and keep the existing estimate warning on empty chats. Apply to day and My Foods chat.
- LK-08: center the equal-width starter stack (maximum 372dp) and every label below the centered prompt. Existing starter selection, focus and eligibility behavior is unchanged.
- LK-41: app surfaces (drawer history, chat, lists, sheets and tables) use natural native scrolling with no persistent scrollbar/thumb. Preview hides scrollbar chrome within the simulated app while keeping touch, mouse wheel, keyboard and programmatic scrolling. Do not hide the host browser's scrollbar or change overflow to hidden to achieve this. Native LazyColumn scrolling remains unchanged.
- LK-42 / LI-10/11: compact contextual info glyphs use 16dp (16px at default preview text size), muted tint, vertically centered next to the row text, with a separate 48dp minimum actionable target and accessible label. Do not shrink the hit area or replace regular navigation/menu icons. Larger preview text may scale the glyph to 20px. Existing small inline estimate/warning glyphs remain unchanged.

Preview and native starter/label changes implemented; browser visual, CI and device acceptance pending.

## LK-43..46 — Surface hierarchy and navigation convention (Approved 2026-12-14)

Reference: operator's Ahaarly Settings and Uber Account screenshots (2026-12-14). Uber shows filled shortcut/promotion surfaces only where useful, and a flat list of secondary destinations with aligned icons, titles and optional supporting copy. Ahaarly's screenshot repeats a container outline and tinted icon background for every destination. Related external reference: [Uber Base](https://base.uber.com/), [navigation header](https://base.uber.com/6d2425e9f/v/0/p/34a642-navigation-header), [elevation](https://base.uber.com/6d2425e9f/p/595594-elevation). This is an Ahaarly convention derived from the comparison, not an assertion that Uber uses our exact tokens.

- LK-43 **Navigation is a row, not a card.** Use a single-column, flat, fully tappable row for ordinary destinations, even on tablets inside the centered column. Use a 40dp leading alignment slot with a plain 20dp glyph (`ink` since LK-56), no icon tile fill/outline; 12dp text gap; title in titleMedium/ink, optional bodyMedium/muted secondary line; 20dp muted trailing chevron for navigation to another screen. No chevron for toggles, direct actions or informational text. Minimum 56dp row height (48dp target minimum), 8dp vertical padding, 16dp page margin; wrap copy, do not clip. Group related rows by their heading and whitespace, not individual outlines. Preserve all existing destinations, actions, status, accessibility labels and navigation.
- LK-44 **Choose the surface by purpose.** Account identity and simple standalone action cards (starters, update shortcuts) may use surfaceRaised with 16dp radius, 16dp padding, no resting border and no shadow. Filled cards have 8–12dp separation; ordinary navigation rows need neither fill nor border. Complex nutrition/receipt/data cards retain their existing boundary where a fill alone is insufficient, especially in light theme. Editable fields, selection, errors, keyboard focus and other semantic boundaries retain appropriate outlines. No blanket removal of borders or icon tiles; domain illustrations/food tiles and table headers retain their purpose.
- LK-45 **Interaction is not decoration.** Flat rows and filled actions show ripple/pressed fill and a visible accent focus outline or accent underline; never add a permanent neutral border to imply clickability. Keep the navigation chevron, accessible single row action and 48dp independent target for separate controls. Use existing green brand and DM Sans, not Uber's brand or assets.
- LK-46 **Group and migrate consistently.** Settings: Connections (AI setup, Health Connect, Backup, Usage; the account block moved to Profile, ST-25a), Legal (Privacy Policy, Terms of Service), then existing preference/About/account management sections, with 24dp between major groups and 8dp inside them. Controls and descriptions keep their existing behavior and validation; retain sign-out and deletion affordances. Apply the shared navigation-row and filled-action convention to equivalent app destinations and simple actions (Settings/subpages, update shortcuts, drawer navigation, chat starters); audit other screens by semantic role before migration. Do not restyle complex receipts, input fields or food tiles just because they have a border. Keep one approved UI; no comparison modes. Spec and DESIGN.md are updated before code, then preview and Compose. Acceptance: light/dark, 360/412/600 widths, large text, focus, no resting borders on navigation, visible chevrons, normal scrolling and unchanged actions. Record partial implementation and outstanding screen-by-screen audit honestly.

Terms impact: none; presentation only. Implementation: Settings grouped flat rows and account fill in Android and preview; shared AppNavigationRow also replaces SettingsRow, shared InteractiveCard uses filled borderless action styling (chat starters and update shortcuts), and preview starter style matches. The drawer Dashboard destination uses the shared navigation-row convention (plain 20dp glyph and trailing chevron; preview parity); New chat remains a direct action without a chevron. Complex card and field boundaries deliberately unchanged. Other screen-by-screen audit, CI and device acceptance remain pending.

### LK-47 Form hierarchy and identity (Approved 2026-12-14)

Apply PR-11..14 throughout equivalent forms: plain selectable text for read-only values rather than imitation inputs; compact accessible photo edit control; purpose-based form sections with 24dp gaps and 12dp field spacing, functional editable outlines, visible unit suffixes, responsive field pairs, pinned primary form action enabled only for valid changes. Preserve privacy disclosures, errors, save/retry and accessibility. No change to underlying models or data flows.

### LK-48 Dashboard information hierarchy (Approved 2026-12-14)
Summaries prioritize primary actual values, small units, progress and concise target context; secondary metrics use open aligned rows, details remain on demand. Use filled borderless metric cards where surface contrast suffices, plain header glyphs and navigation chevrons; retain distinct add/refresh/source controls and functional outlines. Weekly summaries use trends, coverage and expandable daily values, not duplicated daily layouts. Meal summaries prioritize the next unlogged item. Apply DH-21..24; avatar edit actions group under one affordance (PR-15).

### LK-49 Settings subpage hierarchy (Approved 2026-12-14)
Major destinations retain branded page bands; secondary forms, connection management, analytics and legal reading use compact plain back headers. Status-first filled surfaces for connections and analytics; a single primary action, quiet overflow for less frequent/destructive actions with confirmation, open rows and sections for remaining actions. Use 16dp gutters, 24dp major-group spacing, 12dp related field spacing, 48dp targets, responsive wrapping, meaningful feedback and no unnecessary resting outlines. Use progressive disclosure for advanced detail without hiding errors, consent, billing or data handling. Legal reading preserves full text and external official document links. See ST-22..24, BK-25 and HC/UL refinements. One design only; spec precedes code.

### LK-50 Contextual information polish (Approved 2026-12-14)
Avoid repeating page titles or states already communicated by a status card. Place short explanatory notes immediately after the related action or control, using a plain muted 16dp information glyph and bodySmall text, top aligned with an 8dp gap, no new card or tap target for static text. Avoid duplicating disclosures within a screen; keep necessary safety, privacy, cost and recovery messages visible. Use explicit status labels when a state is otherwise ambiguous. Apply first to Backup, Health Connect and AI setup; no consent, permission or persistence changes. Information that requires user action keeps its accessible button and touch target.

### LK-51 Semantic spacing and visual grouping (Approved 2026-12-14)
Spacing conveys relationships, not merely a uniform rhythm. Title and its supporting subtitle, identity/account, label/value or short description belong in one leading text column: use zero added vertical gap by default (up to 4dp where necessary for readability), preserving natural line height. A trailing icon or 48dp action belongs beside the entire group and must never insert vertical space between its text lines. Use 8–12dp between distinct content blocks within a card (12dp for identity to status), 24dp between major sections. A shared compact heading component must wrap long text and respect font scaling without shrinking touch targets. Apply to status cards, navigation rows, identity blocks and equivalent metric/label groups; do not flatten form field spacing. Acceptance: verify actual title/subtitle bounds and following block spacing in preview at normal and enlarged text, and native layout where available. Backup provider/email is the reference example. No behavior changes.

### LK-52 Preserve effective patterns during refinement (Approved 2026-12-14)
Do not replace a clear existing interaction simply to make a screen look different. Full-width single-choice period tabs use equal segments, a visible selected state, 48dp targets and readable labels; unrelated overflow actions belong with their owning summary. For analytics, use one purposeful summary surface, open charts/legends, aligned tabular values and left-aligned expandable section headings with trailing chevrons. Compare actual before/after geometry and hierarchy, including narrow and enlarged text. See UL-06; retain functional and accessible behavior.

LK-33/34 list-boundary slice (2026-12-14): Food Log meal groups use whitespace instead of rules; Usage history draws only between calls within each day in native and preview; weekly daily values, nutrient detail and saved-food change lists use a shared between-row divider. Drink-only proposal rows use the text-aligned inset; receipt rows derive their existing inset from the leading icon and gap. Preserve nutrition tables, label rules, receipt status and persistent header/footer boundaries. Native and preview regression tests added. Full cross-screen visual and physical-device acceptance remains pending.

LK-33 Dashboard grouping slice: Today and detail views separate their sibling sections by 24dp in Android and preview; the seven-day metric card list keeps the approved 12dp card spacing. No data or navigation behavior changes. CI and physical-device visual acceptance remain pending.

LK-51 compact information slice (2026-12-14): shared native CompactInfoGroup now covers Settings status/identity and navigation copy, Profile name/email, Usage cost/metric/chart headings, Dashboard actual/label, macro values, weekly summary and selected-day details. Preview groups Profile identity, Usage chart and Dashboard daily/weekly values; preserves selectable email, existing action targets and separate form spacing. Added preview structure and rendered geometry checks at normal and enlarged text. Android CI, browser review and physical-device visual acceptance remain pending; no change to data, actions or consent.

LK-21 backup modal slice (2026-12-14): Backup stages keyboard focus on non-destructive Cancel and returns to the initiating restore/import/options control or surviving export row after the modal chain. Canonical browser and Android smoke regression coverage added; CI and physical-device/TalkBack acceptance pending. See spec 09. No restore policy or data-flow change.

LK-21 / UL-05a: Usage options-to-clear confirmation retains focus ownership. Cancel is safe entry and is restored after failure; cancellation restores the initiating overflow control, and committed clear selects the surviving active period rather than a disappearing overflow action. Android and preview regression coverage added; CI/device acceptance pending.

LK-21 / GA-L2a: account deletion confirmation uses safe initial Cancel focus and returns to its Settings opener on cancellation, including after retryable failure. Android and canonical browser regression cases added; CI and physical-device/TalkBack acceptance pending. Successful deletion request still enters the account gate.

LK-21 / ST-05b: API-key options-to-removal confirmation retains focus ownership, with safe Cancel entry and recovery after failure. Restore the original options action if the key remains, otherwise the surviving cleanup retry or key-setup action. Native and preview regression checks added; CI/device acceptance pending.

LK-21 / PR-14: Profile discard confirmation starts keyboard focus on Keep editing and restores the stable Back control (native) or actual initiating control/field (preview) when cancelled. Draft values and explicit discard semantics unchanged. Regression tests added; CI/device acceptance pending. No NB production migration.

LK-21 / GA-06: sign-out confirmation stages keyboard focus on Cancel and restores the signed-in opener on dismissal, with no return-focus request during confirmed sign-out. Native and preview regression coverage added; CI and physical-device/TalkBack acceptance pending.

LK-21 / PR-15: profile photo action and selection sheets preserve the original avatar edit focus owner until the system picker returns and any photo write settles. Native and canonical browser regression coverage added; CI and physical-device/TalkBack acceptance pending.

LK-24/25/26 critical confirmation timing slice: browser regression harness extends measured click-to-visible-feedback coverage to ordinary and plan-linked nutrition confirmation (CF-11/MP-26a), Usage clear (UL-05a) and Drive backup (BK-24a). Synthetic local write rejection, slow response and offline local/remote behavior exercise pending controls, unchanged stored data before acknowledgment, retry and committed results. No Android, sync, consent or data-contract changes. CI and physical-device acceptance pending; broader screen and real-service timing remain open.

LK-22/40 frequent action slice: native Food Log edit, compact nutrition info and options are sibling targets with 8dp separation; saved-food picker uses full-width 56dp-minimum action rows. Meal-plan Log this actions expose the meal title and stack below the summary at narrow or enlarged text; hydration edit/delete targets have an 8dp gap. Preview meal actions expose contextual accessible names and stack at enlarged text, and Food Log retry actions are no longer nested buttons. Added native component and browser geometry/structure regressions. CI and physical-device/TalkBack acceptance pending; this is not a full app accessibility audit. No model, data or Terms change.

LK-24/25/26 destructive interaction timing slice: extend real-click synthetic browser measurements to MF-16 saved-food deletion, ST-05b API key removal and BK-16a Drive backup deletion, with slow-response and offline fixtures, storage/remote failure, partial remote deletion and retry. Verify pending controls, unchanged data before acknowledgement and exact terminal mutation, including preservation of local food history. The full harness expects 41 samples. Preview only: no real key, Drive, food or account changes. CI/browser timing and physical-device acceptance pending.

BC-02/04/06 / LK-21/27 barcode modal continuity slice: canonical preview retains the typed barcode on rescan and makes cited web-search consent a nested confirmation with Cancel return to the barcode dialog. Native keyboard focus enters the manual barcode field or safe Cancel during a lookup/confirmation, returns to the web search action where available after confirmation cancellation, and preserves the existing validation, fallback and cancel paths. The Day Chat composer retains the attachment opener across the lookup/portion/review chain; saved-food recheck, detail and draft association and optional capture-editor barcode actions capture their actual opener or surviving fallback. Association failure retains input and prevents duplicate confirmation while busy. Native synthetic association and preview projection regressions added; CI/browser/device/TalkBack acceptance pending. No change to catalog, permission, AI billing or persistence semantics; camera-denial and physical focus acceptance remain separate.

GA-06 / GA-L2a / LK-24–26 account feedback regression slice: the synthetic browser interaction timing harness adds nine expected samples (deletion normal, slow, offline and explicit-failure retry, rejected session, and local sign-out online/offline), increasing the expected total to 50. It measures actual click-to-scoped visible pending feedback or completed local sign-out screen against 400 ms, checks blocked duplicate/dismissal, unchanged synthetic data, explicit retry and acknowledged reference versus rejected-session recovery. Slow deletion fixture uses the existing 2 s slow-response convention; no production delay or auth/backend changes. Native component/state regressions extend pending Back, failed retry and cancellation checks. CI measurements and physical-device/real-account acceptance remain pending; no live deletion requested.

WS-08/10 / LK-24/25 admin interaction regression slice: authenticated loopback browser fixture measures eight scoped native DOM activation-to-next-animation-frame samples for approval (update/add), draft revision, invalid and valid rejection, bulk approval and bulk transport interruption before forwarding/after server commit. 400 ms is the acknowledgement budget, not a completion SLA or physical-paint measurement. Real fixture POSTs are held until pending status is observable, check form values/selection, geometry, live status, duplicate guard and absence of optimistic success. Server validation and committed receipts remain authoritative. The lost-after fixture forwards the actual POST without following its redirect then aborts Chromium delivery; native history recovery must show the existing uncertain banner, block manual retry until acknowledged, and reconcile via a separate read-only queue request preserving validated filters. No replay, production mutation, authorization, CSRF or receipt contract change. CI uploads a JSON timing artifact; CI and live browser/device acceptance pending. Browser-managed restoration of arbitrary unsaved form values after an error document is not guaranteed by this slice.

LK-36/38–40/43–47/51 native shared-component consistency slice: align action-sheet title/rows to the approved 16dp gutter, use 8dp spacing between independent sheet actions and header controls, add visible accent keyboard focus on ordinary header icons and sheet rows, and keep title/detail in compact wrapping groups. The page band's internal padding now matches the already-approved 12dp preview, with natural title/subtitle line spacing; the pinned header uses the 16dp page inset. Dialog headers allow title wrapping and the local label-edit form scrolls independently of its review/cancel actions at enlarged text, with 12dp field spacing. Existing flat navigation, card/table boundaries, confirmation, period tabs, nutrition provenance and app behavior remain unchanged. The direct-literal spacing guard extends to 17 additional shared/secondary screen sources; native smoke regression checks large-text navigation grouping and distinct 48dp header targets with 8dp separation. This is a targeted source audit and implementation, not complete cross-screen visual/device/TalkBack acceptance; CI and physical-device geometry remain pending.

2026-12-15 MP-40..42 update: the existing contextual meal-planning action is in the shared day-chat composer + sheet, not a persistent suggestion row. Normal chat status and retry provide generation feedback; the existing draft, camera, photo and barcode paths are retained. Preview parity and regression coverage updated; CI and device/browser acceptance pending.

## LK-54..61 Calmer, richer look (Approved 2026-12-19)

Source: the operator found parts of the app's styling a little generic ("a bit like AI
slop") and asked for small visual changes that make it feel premium, not a restructure,
taking lessons from Uber and Zomato. Read on 2026-12-19: Uber's Base theming values
(v6 and v8 on baseweb.design: one font scale of 12, 14, 16, 18, 20, 24 and 32 with paired
line heights, a 4px sizing grid, four radii, shadows kept for floating layers), Uber's
"How we scale design using patterns" (white, black and one accent; five core spacing
sizes), Uber's 2018 brand redesign (black and white dominant, its blue used sparingly;
illustrations of simple shapes and limited colour), Zomato's "Making design collaboration
seamless with Sushi" (spacing fixed at 2, 4, 6, 8, 12, 16, 24 and 32; over 20 greys cut
back) and "Developing the Zomato design system" (every call to action green, red only for
deletion and cancellation, greys cut to three, palette to ten colours), and Zomato's iOS
update post (more photos help people decide what to eat). The apps themselves were not
opened. These are Ahaarly rules drawn from those patterns, in Ahaarly's own green and DM
Sans; nothing of Uber's or Zomato's brand is used. Measured in the preview stylesheets on
2026-12-19: 17 font sizes, about 12 corner radii, shadows on the selected segment and the
jump-to-latest button, and a gradient band with three decorative shapes and a two-tone
title. Where an earlier requirement disagrees, these win and the earlier text is marked.

- LK-54 **The page band is flat.** Dashboard, Food log, My Foods and Settings keep their
  band (LK-04) with a flat `bandStart` fill: no gradient, no rings, disc or glow, and the
  title in one colour (`onBand`). Radius 16dp (LK-57), 12dp padding, on the 16dp page
  margin. Contrast: white on `bandStart` about 10.5:1. *(test: the band composable draws no
  shapes and uses one title colour)*
- LK-55 **One type scale.** Text uses only the styles in DESIGN.md's typography table:
  sizes 11, 12, 14, 16, 18, 24 and 32 with their line heights, weights 400, 500 and 600.
  `titleMedium` moves from 17 to 18, `titleLarge` from 23 to 24, `headlineMedium` from
  30/36 to 32/40. A heading is the same size as its text (set apart by weight) or a clear
  step up, never one or two pixels larger. The big figure on the Dashboard nutrition
  summary and on the food page is `headlineMedium` with its unit in `labelSmall` `muted`;
  the chat's totals strip stays compact (LK-02) and leads with the calorie figure in
  `titleMedium`. Exceptions: the nutrition facts panel (a copy of a printed label), the
  calendar date fitted inside the drawer icon and the balance figure fitted inside the
  credits ring (NV-12), the two icon annotations. Large-text review in the preview
  approximates the system font scale and is not a design size. The Profile avatar's
  initials use `titleLarge` (24) at 84dp. *(test: `ui/theme` Type defines only these
  styles and no composable outside `ui/theme` sets a `fontSize` literal; the preview
  stylesheets use only these sizes outside the two exceptions)*
- LK-56 **Green means something.** `primary` and `accent` mark the main action, selected
  and focused states, links, progress fills and good status. Leading glyphs on rows and
  cards use `ink`; chevrons, info glyphs, column labels and secondary labels use `muted` or
  `body`. Kept green: the meal and table header tile (LK-59), the user message bubble, the
  profile avatar and the logo. The lettered tile (IC-07) becomes neutral. `danger` stays for
  errors and destructive actions only.
- LK-57 **Five corner radii.** 6dp (tags, chips, thumbnails, lettered tile), 12dp (buttons,
  fields, icon tiles, segments, other controls), 16dp (cards, starters, message bubbles, page
  band, drawer edge, segmented tracks), 24dp (composer, dialogs, sheets' top corners) and
  full (pills, badges, meters, avatars, round icon buttons). A control inside a padded track
  takes the next value down. Every other radius in `ui/` and the preview moves to the
  nearest of these. *(test: shapes in `ui/theme` are only these five)*
- LK-58 **Shadow only on what floats.** No shadow on cards, rows, bands, tabs or segments; a
  selected segment uses a `surface` fill. One shared shadow (0 2dp 8dp, `scrim` at 16%, 32%
  in dark) is allowed only on an element that floats over scrolling content: jump to latest
  and the toast or snackbar. Sheets and dialogs keep the scrim instead.
- LK-59 **Plain table heads; tiles only on meal and table headers.** Column heads on the
  proposal card (CF-01), the review table (CF-11) and Food log meal sections use
  `labelMedium` sentence case in `muted` on the card's surface with the 1dp `border` line
  under them: no tinted band, capitals or letter spacing. The 32dp `primaryTint` icon tile
  stays only where it leads a meal or table header. Other cards that named a thing with a
  40dp tile (LK-06) put a plain 20dp `ink` glyph in the same slot. This finishes LK-43 for
  every screen.
- LK-60 **The user's own meal photo.** When an entry came from a chat message with a photo
  and that photo is still kept (DC-14, ST-10), its Food log row (FL-08) shows the first
  photo as a 40dp leading thumbnail, 6dp corners, centre crop; rows without one show the
  lettered tile (IC-07), so every name starts on the same edge. The proposal card (CF-01)
  and its collapsed summary row show the same photo at 32dp in place of the meal tile.
  The thumbnail is part of the row: tapping the row does what it did, and TalkBack reads
  the row as before (the image adds no label). Thumbnails are decoded at their display size
  from the local file and cached; nothing is uploaded, sent to Claude, backed up again or
  read from the network. When retention removes the photo, the row falls back to the tile.
  *(test: a row whose photo is kept shows it; after removal it shows the lettered tile)*
- LK-61 **Empty screens get one drawing.** An empty Food log day, an empty My Foods list
  (not a search with no results) and a Dashboard day with no food show one flat drawing of
  food (96dp; 64dp inside the Dashboard nutrition card) above one short `bodySmall` line, with at most the one action that screen already offers (FL-13 still holds: the Food log adds no
  Add action). The three drawings are original, simple shapes in two or three theme colours
  (`primaryTint`, `accent`, `muted`), so they follow light and dark; TalkBack ignores them.
  They are listed in IC-06 as the only artwork besides the logo and the Food log plate,
  and the preview uses matching SVG copies. No photos of food and no stock art. Two drawings move. The Food log's (operator,
  2026-12-30) is a plate with a fork and a knife that slowly take table-manners positions in
  turn: set beside the plate, resting (angled towards each other), ready for the next course
  (crossed) and finished (side by side). Each position holds about 2s and takes 700ms to
  reach, then the round repeats. With system animations removed, or behind a sheet (LK-21),
  it stays set beside the plate. It carries no text and TalkBack ignores it. The Dashboard
  bowl's steam moves too (2026-12-30): three curly wisps that drift up one after another,
  swell and fade, 3.6s a round; still and fully drawn when animations are off. The Food log
  line reads "Nothing logged. Tell the chat what you ate." *(test)*

Preview first (LK-25): apply LK-54..61 in `ui-preview/` and check light and dark, 360 and
600dp widths and large text before Compose.
Implementation (2026-12-19): LK-54..61 built in the preview and native together, as the operator
asked, with source and unit tests per rule. The seeded demo meal carries a sample photo for
LK-60, so a saved preview state needs Reset demo to show it. Device acceptance pending: light
and dark, 360 and 600dp, large text and TalkBack on a phone.
Terms impact: none. These are presentation rules: no new feature, data flow, AI output or
third-party service. LK-60 shows a photo the user already took and keeps on the phone.
Architecture impact: none (ARCH-01).

## LK-62..82 Motion and micro-interactions (Approved 2026-12-19)

Source: the operator asked for fluid, premium motion "in all the places where it makes
sense", not one or two, with nothing heavy that slows the app, and named saving to My
Foods, submitting, redeeming credits, the saved-food picker, the profile photo, backup,
sending in chat and taking a photo as examples, open to apps beyond Uber and Zomato (for
example CRED). He approved all twenty ideas on 2026-12-19 and will try them in the
preview before deciding whether to undo any. Read on 2026-12-19: Material 3 motion tokens
(material-components-android `Motion.md`: emphasized decelerate `cubic-bezier(0.05, 0.7,
0.1, 1)` to enter, emphasized accelerate `cubic-bezier(0.3, 0, 0.8, 0.15)` to exit,
standard `cubic-bezier(0.2, 0, 0, 1)` in place, durations 50 to 1000ms that grow with
distance), Material 3 Expressive (shape-morphing buttons and loading), Android's Compose
shared-element guide, Compose performance best practices (read fast-changing values in
layout or draw), Android predictive back, Android haptics principles (clear, platform
constants, strength matched to importance, never buzzy), Apple's motion guidance
(purposeful, brief, little motion on frequent actions, cancellable, never the only
signal), Monzo's "How we design magic moments" (few chosen moments on a predictable base),
CRED's design page ("haptic-aware, multi-state" buttons, Lottie motion) and Zomato's
Lottie case study (JSON animations mostly under 100KB instead of video or GIF). These are
Ahaarly rules drawn from those sources. Where an earlier requirement disagrees, these win
and the earlier text is marked.

Ground rules

- LK-62 **One motion scale.** Enter uses emphasized decelerate, exit emphasized accelerate,
  in-place change standard (curves above). Small changes (icons, colour, press) 150ms;
  cards, sheets and rows 250 to 300ms; page changes up to 400ms; the credits sweep (LK-80)
  600ms is the one longer motion. Position and size use Material's standard spatial spring
  with no overshoot. Durations live as tokens in `ui/theme` (`AhaarlyMotion`) and the
  preview's CSS variables. *(test: composables read durations and easing only from
  `AhaarlyMotion`)*
- LK-63 **Five moments get more.** A richer effect (LK-14's tick and pulse, a count-up, a
  morph or a one-time celebration) is kept for: a save to Health Connect, a save to My
  Foods, a redeemed voucher or confirmed credit pack, the first completed backup and the end
  of setup. Every other action stays at 150 to 200ms. Each effect plays only after the real
  commit (LK-20), never for a draft, a pending sync or a cached read.
- LK-64 **Pressed feel.** Buttons, tappable cards and rows scale to 0.97 while held (100ms)
  and settle back on release with the spatial spring, without overshoot, beside the
  existing ripple. Save, Redeem and Back up now add the system confirm haptic when they
  commit.
- LK-65 **Platform haptics only.** `HapticFeedbackConstants.CONFIRM` on a commit (LK-63),
  `REJECT` on a refused input (LK-80), and the system's own feedback on long-press. Nothing
  on scrolling, typing, tab switches or repeated toggles. No custom vibration patterns.

Chat

- LK-66 **Sending.** My message enters from 12dp below with a fade (200ms, decelerate) as
  the composer clears. Attached photos move from the composer's preview row into the bubble
  as shared elements (300ms); without shared elements they fade.
- LK-67 **Replies.** Streamed text fades in chunk by chunk (each chunk 150ms), never letter
  by letter; the running status line (spec 14) cross-fades into the reply. Scrolling to
  follow the reply stays smooth and stops when the user scrolls (CS-01).
- LK-68 **Proposal card.** The card grows open from the status line (250ms) and its first
  five rows fade in 30ms apart; later rows appear with the fifth. On Save, LK-14 runs and
  the totals strip counts up from the old to the new figures (400ms, standard) while the
  macro bar segments grow to their new widths.
- LK-69 **List rows open and close in place.** A Food log or My Foods row that is added
  expands into place and fades in (250ms); a removed row fades and collapses (200ms); other
  rows move with it, so the list never jumps (lazy list item animation).

Photos

- LK-70 **Taking a photo.** The shutter control scales to 0.9 on press; the captured frame
  shrinks from the camera preview into its slot above the composer (300ms, shared bounds).
- LK-71 **Photo viewer.** The viewer grows from the tapped thumbnail and shrinks back into
  it on close (300ms, shared element). Dragging the photo down moves it with the finger and
  fades the backdrop; letting go past a third of the screen closes it, otherwise it springs
  back. This approves LK-29's shared-element case for photos.

My Foods

- LK-72 **Saved-food picker as a sheet.** "Choose a saved food" becomes a bottom sheet that
  opens at half height and drags to full height, search pinned at the top, each row with
  its photo or lettered tile (LK-60, IC-07), name, serving and kcal, 56dp rows. On first
  open the visible rows fade in 20ms apart (at most eight). Choosing a food highlights its
  row, the sheet leaves (200ms, accelerate) and the proposal card grows in (LK-68). Search,
  selection and focus rules stay as they are. When the keyboard opens for the search field,
  the sheet rises to full height and the list ends above the keyboard, so matching foods are
  visible while I type and I can scroll to the last one without closing it. Closing the
  keyboard leaves the sheet at full height. *(test)*
- LK-73 **Save to My Foods.** The bookmark glyph changes from outlined to filled (IC-01's
  fill 1, 150ms cross-fade), the confirm haptic plays, and a snackbar says "Saved to My
  Foods" with View. This is one of LK-63's moments.

Pages

- LK-74 **Tabs fade through.** Switching bottom tabs fades the old screen out and the new one
  in with a slight scale from 0.98 (200ms total). Scroll position per tab is kept.
- LK-75 **Rows grow into their page.** Opening a Food log entry, a My Foods food or a
  Dashboard detail grows the row into the page (container transform, 350ms); Back, and the
  predictive back gesture as it is dragged, shrinks it back to the row. Deep links and
  restored screens use a plain fade.
- LK-76 **Sideways for days and steps.** Changing day (chat date arrows, Food log) slides the
  content left or right in the date's direction (shared axis X, 250ms). Setup steps (spec
  39) and Settings subpages use the same axis, forward to the right.
- LK-77 **Sheets follow the finger.** Sheets rise with the scrim (300ms, decelerate), follow a
  drag on their handle and close faster than they open (200ms, accelerate). Dialogs fade and
  scale from 0.95 (200ms).

Profile, backup and credits

- LK-78 **Profile photo.** A new photo fades and scales in from 0.9 over the initials
  (250ms); while it saves a thin indeterminate ring runs around the avatar, and it stops when
  the save returns (PR-15 rules unchanged).
- LK-79 **Backup morphs.** Back up now turns into its progress control in place (BK-24a),
  fills to the end when the backup commits, then morphs back into the button with a check
  that draws itself (300ms); the "last backed up" line cross-fades to the new time. The first
  completed backup is one of LK-63's moments; later ones skip the haptic.
- LK-80 **Credits.** After a voucher is redeemed (HA-41) or Play confirms a credit pack and
  the server grants it (HA-50..58), Redeem or the purchase row turns into progress, then a
  check; the credits ring sweeps from the old to the new balance while the figure counts up
  (600ms, standard), with the confirm haptic. The first redemption on a phone also plays one
  small celebration animation (LK-82). A refused code gives the field one small horizontal
  shake (3 cycles, 4dp, 300ms) and the reject haptic, with the error text (LK-27).
- LK-81 **Dashboard fills on first view.** Rings and meters fill from empty to their values
  (400ms, decelerate) the first time a day is shown in the session; returning to the tab or
  refreshing moves them from their old values to the new ones, and an unchanged value does
  not move.

Limits

- LK-82 **Fast, optional and honest.** Only position, size, alpha and scale animate, applied
  through `graphicsLayer` or lambda modifiers so frames skip composition. No video or GIF;
  at most two Lottie files in the app (the LK-80 celebration and the end of setup), each
  under 100KB, played once and never looped. No animation blocks input, delays a save or
  navigation, or must finish before the next action; each can be interrupted. With system
  animations removed, every change is instant and the haptics and text stay. On low-RAM
  phones (`isLowRamDevice`) and Android below 12, shared-element and container transforms
  fall back to the LK-74 fade and blur is skipped. Before a release, frame timing for chat
  send, the proposal card, the picker sheet and tab switches is checked on a low-end phone
  with no janky frames above 5%. *(test: the reduced-motion and low-RAM flags select the
  fallback transitions)*

Overridden by LK-62..82: LK-12 (pressed scale and spatial springs are allowed; still no
overshoot), LK-14 ("nothing else pulses" widens to the LK-63 moments), LK-18 (everyday
actions get the short LK-62 motion, not only Material defaults), LK-27 (the optional error
emphasis is approved for a refused voucher code only), LK-29 (shared elements approved for
photos and rows) and DESIGN.md's line against reward animations (one celebration in
LK-80 and one at the end of setup).

Preview first (LK-25): the operator tries LK-62..82 in `ui-preview/` and may undo some
before Compose.
Implementation (2026-12-19): built in the preview and native together, as the operator asked.
Approximations, to judge on a phone: LK-66 photos fade into the bubble (no shared element);
LK-70 the captured photo lands with a scale and fade from its slot, not true shared bounds;
LK-75 applies to a My Foods food and the Dashboard Nutrition and Drinks pages (a Food log
entry opens a sheet), and Back shrinks the page on commit rather than following the
predictive back drag; LK-76 covers Profile and Settings subpages and the setup steps (no day
arrows exist yet); LK-77 native sheets keep Material's own sheet timing and drag, the
preview follows the tokens; LK-80 covers vouchers (Play credit packs are not built) and the
preview has no successful voucher to show the check and celebration; the LK-80 and LK-63
celebration is drawn in Compose and CSS, so no Lottie file is used; the preview has no
removal animation for LK-69. Device acceptance pending, including LK-82's frame timing on a
low-end phone and the haptics.
Terms impact: none. Presentation and haptics only; no new feature, data flow, AI output or
third-party service, and the Lottie files are bundled assets.
Architecture impact: none (ARCH-01).

## LK-53 Edge bounce (added 2026-12-18)

*(Observed: pulling the chat past its first message did nothing visible, so the app felt
flat next to apps that let a list give a little and spring back.)*

- LK-53 **Lists give a little at their ends.** On the main scrolling screens (the chat,
  Food log, My Foods and its picker, the Dashboard, the drink log, and every page built on
  the shared settings page: Settings, Profile, Usage, Credits, Backup, Health Connect,
  Meal plan) dragging past the first or last item moves the content with the finger, with
  resistance that grows until it stops at 96dp. Letting go springs it back to rest
  without overshoot (Material's medium-low stiffness, no bounce). Dragging back the other
  way first undoes the pull, then scrolls. A fling that reaches an end gives a small bump
  in the same spring, sized from the speed left over and capped, so it never travels far.
  - The moving list is clipped to its own area: it never draws over the header or the status
    bar (2026-12-30). *(test)*
  - It replaces Android's stretch overscroll in the app, so a list never stretches and
    bounces at once. Short sheets and dialogs have no edge effect.
  - It moves only the content's position, never its size or opacity, so text stays sharp
    and nothing is hidden. It never blocks a tap, a scroll or the chat's follow-newest
    behaviour (CS-01).
  - With system animations removed, or while a sheet is over the screen (LK-21), lists
    stop at their ends with no effect.
  - The preview mirrors it for touch and mouse-wheel scrolling on the same screens.
  - Terms impact: none. Motion only.
  *(test: the pull, release and bump rules)*


## LK-83..LK-98 Accessibility, safety and states round (Approved and built 2026-12-23; phone acceptance pending)

*(Source: an audit of every Android screen on 2026-12-23 against DESIGN.md, spec 37 and
Android accessibility practice: TalkBack, 200% font size, keyboard and switch access. Most
findings were places where an existing rule (LK-13, LK-27, UC-12..UC-19) was not yet met;
this round names them so each can be tested. Defaults chosen by the product owner are marked
"Default", and the operator can overrule any of them.)*

- LK-83 **A switch or checkbox row is one target.** Every row that pairs a label with a
  switch or checkbox toggles from anywhere on the row, is at least 48dp tall, and TalkBack
  reads it as one item: its label, its description when it has one, its role and its state
  ("Water reminders, switch, off"). The control itself is not a second focus stop. This
  covers every Settings switch, the water reminder switch, the onboarding Terms check, the
  proposal editor's **Counts in hydration** switch and its **Remember** check. Health
  Connect's switches already do this and are the pattern. *(device check: TalkBack)*
- LK-84 **Status that changes is spoken once.** A line that appears or changes without the
  user moving focus is a polite live region, so TalkBack reads it once without moving focus:
  the chat's working status, a failed reply's message, dictation's "Listening" and its
  errors, the review sheet's save error and save reason, and the barcode lookup error. The
  barcode lookup error uses the shared failed status line (warning tone and icon), not body
  text. *(device check: TalkBack)*
- LK-85 **Section titles are headings.** Titles that start a section are headings for
  TalkBack's heading navigation: the shared section header (Nutrition detail, Drinks, Add
  or Update food, the saved-food page), Profile's form sections, Settings' group titles,
  chip group titles (Allergies, Avoided foods, Meals I plan, Strength training, Glass
  size), the chat's date separators, the review sheet and food editor titles, the meal plan
  card title, and Usage section titles. On a saved food's page the food's name ("Saved food"
  when it has none) is the heading; the header beside Back draws and reads no empty title.
  *(device check)*
- LK-86 **Large text never hides an action.** At 200% font size on a 360 x 640dp screen:
  each onboarding step's content scrolls while its actions stay pinned at the bottom; the
  sign-in gate states (account deletion, rebind, waitlist) scroll; the chat's "Check
  estimates before you save." line wraps instead of being cut; and the in-app Terms reader
  scales its text with the system font size. *(device check)*
- LK-87 **Information is not announced as a button.** A row that only shows information
  (onboarding's Done summary, "Backup found", a permission that is already allowed) is a
  plain grouped item, not a disabled button. Rows that act stay buttons and say what they
  do ("Allow Camera"). *(device check)*
- LK-88 **Figures are spoken in words.** Where a row shows short macro labels ("P 12 g, C 30
  g, F 9 g, Fi 4 g"), TalkBack reads "Protein 12 grams, carbohydrate 30 grams, fat 9 grams,
  fibre 4 grams". A nutrient with no value shows "—" and is read as "<name> not logged",
  never as an empty value. A food's source icon is read as "From My Foods" or "From a
  barcode scan". *(test: the spoken macro text for full, partial and empty values)*
- LK-89 **Field errors sit under the field.** Profile's calorie, protein, fluid and step
  target fields, and My Foods' nutrient fields, show their error as the field's supporting
  text, in the UC-13 form ("Enter 0 to 900 kcal", with the catalog's maximum and unit), as
  birth year and glass size already do; the Profile target fields show the same sentence as
  the reason beside Save, the first wrong field's reason winning there;
  the reason beside Save stays (UC-19). *(test: the nutrient field error text names the
  range and unit)*
- LK-90 **The keyboard moves forward.** In Profile and its target fields, the keyboard's
  action is Next and moves to the next field; the last field's action is Done. My Foods
  search and catalog search show a Search action that runs the search; barcode entry shows
  Search and looks the code up when it is complete. The avoided-food field adds the food on
  Done. My Foods search has a clear button (labelled "Clear search") while it holds text.
  *(device check)*
- LK-91 **Lost work asks first; destructive actions look destructive.**
  - Closing the My Foods editor (outside tap, Back or X) after any change asks **Discard
    changes?** with **Keep editing** and **Discard** (danger). With no changes it closes at
    once. *(test: the changed and unchanged cases)*
  - **Discard** on My Foods' Unfinished food card asks **Discard this draft?** first, as
    the draft page already does.
  - **Discard** on a failed chat reply asks **Delete this message and its photos?** first.
  - Removing an item in the meal plan's item editor shows "Removed <item>" with **Undo** in
    the plan's notice line under the meal (the preview uses its short toast), and Undo uses
    the MP-77 undo level. Default: the line stays until the next plan change.
  - The confirm action is in the `danger` colour for Leave (onboarding), Disconnect (Drive),
    Clear plan and Remove entry (chat delete), as UC-17 asks.
- LK-92 **Dates and times read the way the phone does.** Delete and sync dialogs, the
  proposal delete dialog and the review sheet show a food day as "EEE, d MMM" (the
  Dashboard's format), never as "2026-12-23". Clock times on drink cards, Dashboard drink
  sources, Food log rows and the Usage history follow the phone's 12 or 24-hour setting;
  typed time fields keep HH:mm until LK-Q1 is decided. Credits and
  voucher times that are set on India time keep showing "IST" (HA rules). *(test: the
  formatter for 12 and 24-hour settings and the day format)*
- LK-93 **A step that is already done says Continue.** On onboarding's Credits step (ON-08),
  when the synced balance is above 0, the primary action is **Continue**, which marks the
  step done, and **Redeem voucher** becomes a secondary action. With no credits, the step is
  unchanged. *(test: balance above 0 marks the step done, not skipped)*
- LK-94 **Empty states teach (UC-18 met).** Usage with no AI requests in the period hides
  the empty chart and "Where credits went" and keeps UL's "No AI requests in this period."
  with "They appear here after you chat." under it. The Dashboard steps card with no
  data says "No steps recorded yet today." A My Foods search with no match says "No saved
  food matches “<query>”. Tap + to add it." An empty drink day shows only the UC-18 drinks
  line, not a second "0 mL" line. *(test: the strings shown)*
- LK-95 **Selected is shown, not only tinted (UC-16 met).** A dropdown's open menu shows a
  check mark beside the current option. The Dashboard period control's selected segment is marked like every other
  (LK-111; its 1.5dp border went on 2026-12-30). *(device check)*
- LK-96 **No dead ends.** When Health Connect is unavailable or needs an update, its
  Settings page offers **Get Health Connect** (the Play listing, as ON-09 does in
  onboarding). Opening the phone's notification settings from the water reminder never
  crashes when the phone has no such screen; it shows "Couldn't open settings" instead.
- LK-97 **One name for one thing.** The Usage row in Settings and Credits reads "AI requests
  and credits used" (Usage shows no tokens, UL-09). The catalog-sharing confirmation's
  action reads **Save and share**, not OK. Volume is written "mL" everywhere in the app.
  Opening the label camera is **Photograph the label** wherever it appears.
  *(test: no "ml" unit label remains in app UI strings)*
- LK-98 **I can keep typing while a reply runs.** While a reply runs (streaming, lookups and
  corrections, the SR-01 states in which Stop shows), once my message is saved in the chat,
  the composer's text field stays enabled and keeps focus and the keyboard, so I can write
  my next message. Before my message is saved, and during other work (saving a review,
  reading a label), the field stays locked as before, so the sent text is never mixed with
  new typing. Send stays Stop (SR-01) and Send stays blocked with its LK-27 reason
  until the reply ends; attachments and dictation stay off while it runs. *(device check;
  test: the composer state allows editing while busy)*

Not in this round, for the operator to decide (recorded in open-questions.md as LK-Q1..Q4):
date and time pickers instead of typed date and time fields; a + menu in My Foods with
**Enter manually** (LK-30); Undo instead of instant delete for the proposal card's
**Discard** (CF-05); and an always-visible chat More button with a Delete chat action.

Terms impact: none. Accessibility, layout and copy only; no new feature, data flow, AI
output or third-party service (TM-01).
Architecture impact: none (ARCH-01).

## LK-99..LK-102 Follow-ups chosen by the operator (Approved and built 2026-12-23; phone acceptance pending)

*(The operator answered LK-Q1..LK-Q4 on 2026-12-23 with "Build them", taking the proposed
defaults. Defaults the product owner added are marked "Default", and the operator can
overrule any of them.)*

- LK-99 **Dates and times are picked, not typed (LK-Q1).** In the food editor (Edit item and
  Enter food manually), the drink editor (Add drink and Edit drink), the drink proposal
  editor and the packaged portion sheet, the date and time fields are read-only fields that
  show the value the way the phone does (a date as "Wed, 23 Dec 2026", a time in the phone's
  12 or 24-hour setting, LK-92). Tapping the field, or pressing Enter or Space on it,
  opens the Material date picker or time picker, with **Cancel** and **OK**.
  - The date picker offers no day after today, the same limit as before.
  - The time picker follows the phone's 12 or 24-hour setting.
  - A time field that may stay empty shows "Now" (drink editor) or "Not set" (packaged
    portion) while it is empty. Default: once a time is picked it stays until the editor
    closes.
  - The labels lose their format hints: "Food date", "Time", "Food day". The existing
    validation and its reasons stay (a future time is still refused with its reason).
  - The preview uses the browser's date and time inputs.
  *(test: the shown date and time text; the picker limit)*
- LK-100 **My Foods' + offers both ways to add (LK-Q2, LK-30).** The **Add food** button on
  My Foods opens a sheet titled "Add food" with two rows: **Describe with AI**, which opens
  the food chat as + did before, and **Enter manually**, which opens the Add food manually
  editor. Barcode stays its own header button, so it is not repeated. Back, a tap outside
  or Escape closes the sheet and returns focus to +.
- LK-101 **Discard on a proposal can be undone (LK-Q3, CF-05).** **Discard** on a proposal
  card replaces the card in place (LK-15) with one line, "Estimate discarded", and an
  **Undo** button. The proposed rows are deleted only when that line has shown for 5 seconds
  (Default), when I leave the chat or when the screen closes; **Undo** before then brings
  the card back as it was. Nothing is written to Health Connect and no AI request is made
  during the wait; the open tool call is closed when the discard is committed (CL-08). After the
  wait the card's place keeps one quiet line, "Discarded", with no button, also after the chat
  is reopened or restored from a backup (2026-12-30). *(test)*
  Undo is a 48dp text button read as "Undo discard".
  *(test: the pending, undone and committed states)*
- LK-102 **Every chat has a More button, and a chat can be deleted (LK-Q4).** Each row in the
  chat menu shows its 48dp More button at all times (this replaces spec 14's "keep actions
  out of the resting chat list" and the hover-only button). Its menu lists **Rename** and,
  last and in the danger colour, **Delete chat**.
  - **Delete chat** asks "Delete <chat title>?" with "This removes its messages and photos
    from this phone and from your next Drive backup. It can't be undone." and **Cancel** and
    **Delete** (danger).
  - Default: a chat that holds saved food or drinks (any food or drink row from it that is
    not just a proposal) is not deleted; the dialog says "This chat has saved food or
    drinks, so it stays. Delete them in the Food log first if you want the chat gone." with
    **OK** only, under the title "Keep <chat title>". Unsaved proposals in the chat are deleted with it.
  - Deleting the open chat opens today's chat. A deleted daily chat comes back empty the
    next time that day is opened. The chat's draft and its photos are cleared too.
  - Delete chat is off while a reply or another action runs.
  - Drive backup records the delete like any other (the DS-01 change-log triggers). Nothing is sent to
    Claude or the Ahaarly server.
  *(test: a chat with saved food is kept; a chat with only messages and proposals is
  removed with its actions and proposals)*

Terms impact: none. Deleting a chat removes the user's own data on the phone, which section
11 already covers ("you are responsible for keeping your own backups"); no new data flow,
AI output or third-party service. The TM-05 release review checks it.
Architecture impact: none (ARCH-01); no new store, service or flow.

## LK-103..LK-110 Motion for the moments not yet covered (Approved 2026-12-25, built 2026-12-29, phone check pending)

*(Source: the gap review, [47](47-gap-review.md). LK-62..82 gave the app one scale and the big
moments. Loading, messages, the keyboard, errors and charts were left out, so they still
appear and vanish at once. These use the existing tokens in
`AhaarlyMotion` and add none.)*

- LK-103 **Content settles in, once.** When a placeholder (UC-26) or a "—" is replaced by real
  content, the two cross-fade in place (150ms). Nothing slides, and rows are not staggered.
  Content that was already on screen changes in place with no fade. *(test: first load fades;
  a refresh does not)*
- LK-104 **The message bar rises and leaves.** It enters from 16dp below with a fade (250ms,
  decelerate) and leaves faster (200ms, accelerate). A replacement cross-fades its text in the
  same bar (150ms). Undo closes the bar and the row grows back in place (LK-69).
- LK-105 **The keyboard and the composer move as one.** The composer, pinned actions and message
  bar follow the keyboard frame by frame, and the newest message stays just above the composer
  when following (CS-01). A list I scrolled up does not move. *(device check: no jump or gap
  while the keyboard opens, closes or is swiped away)*
- LK-106 **Reasons and errors open in place.** A field error or a "why is this off" line expands
  and fades in (150ms) and the content below moves with it (LK-15). A pinned button never
  moves because a message appeared. No shake except the refused voucher (LK-80).
- LK-107 **Every motion can be interrupted.** A second tap reverses an opening sheet, row or
  menu from where it is, without a jump. A new value takes over a running count-up or meter from
  its current figure. Turning the phone, leaving the app or losing focus ends a motion at its
  final state. Nothing replays when I come back, scroll a row back into view or restore the app.
  *(test: reversing mid-way starts from the current value; no replay after recreation)*
- LK-108 **Charts answer a touch.** Selecting a bar moves the highlight to it (150ms) and the
  figure cross-fades. Changing the period grows bars from their old heights to the new ones
  (250ms). Axis labels do not animate. Figures count up only where LK-68 and LK-80 say so.
- LK-109 **Listening looks alive.** While dictation listens, three bars beside "Listening" follow
  the microphone level the phone reports. With system animations removed they are a still
  microphone glyph; the word is always there. No sound is stored or sent for this.
- LK-110 **One list of every motion.** This table is the whole set. A motion that is not here is
  added here first. With system animations removed every row is instant and keeps its text and
  haptic (LK-82).

  | Moment | What moves | Token | Rule |
  |---|---|---|---|
  | Press | Scale to 0.97 | `PRESS` | LK-64 |
  | Icon or colour change | Cross-fade | `SMALL` | LK-16 |
  | Capture checklist: looking to found | Cross-fade, one row after another | `SMALL` for the change and for the gap between rows | 28 LR-18 |
  | Capture checklist appears | Height and fade | `CARD` | 28 LR-18 |
  | First content after loading | Cross-fade | `SMALL` | LK-103 |
  | Reason or error line | Height and fade | `SMALL` | LK-106 |
  | Message bar | Rise and fade | `CARD` in, `QUICK` out | LK-104 |
  | My message, reply chunks | Rise and fade | `QUICK`, `SMALL` | LK-66, LK-67 |
  | Proposal card opens | Height, rows fade | `CARD` | LK-68 |
  | Save: tick, pulse, totals | Draw, scale, count | `QUICK`, `PAGE` | LK-14, LK-68 |
  | List row added or removed | Height and fade | `CARD`, `QUICK` | LK-69 |
  | Sheet, dialog | Rise with scrim; fade and scale | `SHEET`, `QUICK` | LK-77 |
  | Photo to viewer, row to page | Shared bounds | `SHEET`, `TRANSFORM` | LK-71, LK-75 |
  | Tab change; day or step change | Fade through; sideways | `QUICK`, `CARD` | LK-74, LK-76 |
  | Chart selection, period | Highlight; bar height | `SMALL`, `CARD` | LK-108 |
  | Meters and rings, first view | Fill | `PAGE` | LK-81 |
  | Backup, credits | Morph; sweep | `SHEET`, `CREDITS` | LK-79, LK-80 |
  | End of a list | Position, spring | `spatial()` | LK-53 |

  *(test: every name in the Token column exists in `AhaarlyMotion`)*
- LK-103..LK-110 Terms impact: none; motion only. Architecture impact (ARCH-01): none.

## Ruled and solid (LK-111..115, approved 2026-12-29)

*(The owner asked for a cleaner, more finished look, learning from their game Decrypto. Taken
from it: ruled lines that give a card its structure, a selection that is unmistakable, figures
large enough to be read first and one clear main button. Not taken: full-colour screens, coins,
torn ticket edges and its typeface, which belong to a game. Ahaarly's colours, icons, DM Sans,
type scale, radii and shadow rules are unchanged. Sizes below are defaults; the operator may
overrule them.)*

- LK-111 **The selected segment is a soft tint.** Every segmented control shows the selected segment
  as a `primaryTint` fill with `accent` text in weight 600 and no border (changed 2026-12-30: the
  solid `primary` fill stood out too much; the Dashboard period's LK-95 border goes with it), on the existing `surfaceRaised`
  track; the others stay `muted`. This replaces LK-58's `surface` fill. The selected state
  is still announced to TalkBack. *(test)*
- LK-112 **The current tab carries a bar.** In the bottom bar the selected tab has a 3dp
  `accent` bar across its top edge, inside a 16dp inset on each side, with its icon and label
  in `accent` and the label in weight 600. The navigation rail (NV-17) has the same bar on its
  start edge. No pill behind the icon. *(test)*
- LK-113 **The proposal card reads as one receipt.** *(Rows and the total label replaced by 48 DX-20, built 2026-12-29.)* On the proposal card (CF-01):
  - A 1dp `border` line sits under the meal control and between items; the card has no
    box inside it.
  - When every new row has the card's meal, an item does not repeat the meal's name or icon
    under its own name. With several meals each item shows both, as before.
  - **Save to My Foods** is a text button that starts on the item's text edge, not centred.
  - **Total** has a line above it and its figure is `titleLarge` with tabular figures.
  - **Review and save** fills the width left beside **Discard**.
  What each control does, what TalkBack reads for a row and CF-11 are unchanged. *(test)*
- LK-114 **The day's energy is read first.** The Food log summary card (FL-14) shows its kcal
  figure in `headlineMedium` with "kcal" in `labelSmall` `muted`; protein, carbs and fat show
  their chart series dot (series3, series1, series2) before the label. *(test)*
- LK-115 **Each meal is one ruled card.** On the Food log, a meal's heading and entries sit in
  one card (`surface`, 1dp `border`, 16dp radius): the LK-59 heading row with its subtotal, a
  1dp `border` line under it and between entries, and 12dp between cards. This replaces FL-15.
  Row content, actions, photos and swipe or tap behaviour are unchanged. Large text wraps
  inside the card and hides no action (LK-86). *(test)*

Terms impact: none (layout only). Architecture impact (ARCH-01): none.

