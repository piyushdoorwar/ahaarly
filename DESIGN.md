# DESIGN.md

Ahaarly uses the green, quiet borders, and DM Sans of its own [product site](https://ahaarly.com/).
The Android app and [local UI preview](ui-preview/README.md) are the reference for current screen structure and behavior. The public [website mock-up](site/index.html) illustrates these flows with fictional data (WS-13); keep it aligned when the header, composer, review or other advertised features change. Public and admin use the shared [web tokens](site/assets/tokens.css) with responsive section spacing, quiet cards and readable fields. Light and dark follow the system setting. A Device, Light or Dark choice is approved and not built (spec 48 DX-40).

All values live in `ui/theme/` as tokens. Composables use tokens only.

Use the [local UI preview](ui-preview/README.md) to try Android screens and flows
before implementing changes in Compose.

[Spec 48](spec/48-design-consistency.md) holds app-wide consistency rules and redesigns found in
user testing. Those still marked Draft or not built do not describe the app yet.

## Colour tokens

| Token | Light | Dark | Use |
|---|---|---|---|
| `primary` | `#0E7A43` | `#0E7A43` | Filled primary buttons and the logo tile |
| `onPrimary` | `#FFFFFF` | `#FFFFFF` | Text/icons on primary |
| `accent` | `#0E7A43` | `#3CC27A` | Links, focus indicators, selected states, good status (LK-56) |
| `onAccent` | `#FFFFFF` | `#071C12` | Text/icons on bright accent controls |
| `primaryTint` | `#EEF7F1` | `#1B2A21` | Selected chip, user message bubble |
| `background` | `#FCFCFC` | `#141414` | Screen background |
| `surface` | `#FFFFFF` | `#1E1E1E` | Cards, sheets, fields |
| `surfaceSubtle` | `#FAFBFA` | `#232323` | Assistant message, quiet rows |
| `surfaceRaised` | `#F3F6F4` | `#262727` | Secondary controls and disabled buttons |
| `ink` | `#0F1A14` | `#F2F3F2` | Headings, primary text |
| `body` | `#253029` | `#D7D9D8` | Body text |
| `muted` | `#65736B` | `#A1A7A3` | Secondary text, notes, timestamps |
| `border` | `#DDE5E0` | `#303131` | Card and field borders (1dp) |
| `borderStrong` | `#C5D0C9` | `#424443` | Strong neutral border |
| `fieldBorder` | `#7F8B84` | `#757A77` | Resting editable field border (minimum 3:1) |
| `danger` | `#BA0724` | `#ED7181` | Errors, destructive buttons |
| `warning` | `#805000` | `#E3A443` | "Check this" (low confidence), sync failed |
| `scrim` | `#000000` | `#000000` | Full-screen photo viewer backdrop |
| `onScrim` | `#FFFFFF` | `#FFFFFF` | Icons on the photo viewer backdrop |
| `bandStart` | `#084928` | `#084928` | Page band fill (flat, LK-54) |
| `bandEnd` | `#06371E` | `#06371E` | Long-running progress track (BK-24a); no longer on the page band |
| `onBand` | `#FFFFFF` | `#FFFFFF` | Page band text and actions |
| `bandHighlight` | `#3CC27A` | `#3CC27A` | Not used by the app since LK-54; kept for the admin band (WS-07) |
| `series1` | `#2A78D6` | `#3987E5` | Chart category 1 (carbohydrate, input tokens) |
| `series2` | `#EB6834` | `#D95926` | Chart category 2 (fat, output tokens) |
| `series3` | `#1BAF7A` | `#199E70` | Chart category 3 (protein, cache write) |
| `series4` | `#EDA100` | `#C98500` | Chart category 4 (cache read) |

Chart series take `series1` to `series4` in that fixed order (nutrition: carbohydrate, fat, protein, in the order the colours run, so protein is green, carbohydrate blue and fat orange) and always sit beside a
labelled row with the figure (the light-mode aqua and yellow are under 3:1 against the
surface). Single-series charts use `accent`. Part-to-whole splits are thin segmented
bars, never pies or donuts.

The Material 3 primary role uses `accent` so text buttons, focus, date picker, and switches
read clearly in dark mode. Branded filled buttons use `primary` and white. Shells, fields,
menus, and sheets use the current theme's background and surface roles. System bars follow
the same mode. Dynamic colour and Android's automatic recolouring are disabled.

**Green means something (LK-56).** `primary` and `accent` mark only: the screen's main
action, a selected or focused state, a link, progress fills and good status (badges,
done states). Everything else that used green for decoration takes a neutral role:
leading glyphs on rows and cards use `ink`, trailing chevrons and info glyphs `muted`,
table column labels `muted`, secondary labels `muted` or `body`. The domain icon tile
(LK-59) and the user message bubble keep their `primaryTint`. Red (`danger`) stays for
errors and destructive actions only.

## Typography

DM Sans (bundled, OFL), weights 400, 500, 600. The original font and licence come from
[Google Fonts](https://github.com/google/fonts/tree/main/ofl/dmsans).

One type scale (LK-55). Seven sizes, 11, 12, 14, 16, 18, 24 and 32, each with one line
height; no other size is used in `ui/` or the preview.

| Style | Size / line | Weight | Use |
|---|---|---|---|
| `headlineMedium` | 32 / 40 | 600 | Empty conversation prompt; the main figure on Dashboard and the food page |
| `titleLarge` | 24 / 32 | 600 | Screen and dialog titles, page band title, app wordmark |
| `titleMedium` | 18 / 24 | 600 | Card titles, date, the day-totals calorie figure |
| `titleSmall` | 14 / 20 | 600 | Table and section headers |
| `bodyLarge` | 16 / 24 | 400 | Messages, inputs, starters |
| `bodyMedium` | 14 / 20 | 400 | Rows, secondary content |
| `labelLarge` | 14 / 20 | 500 | Buttons, row figures |
| `labelMedium` | 12 / 16 | 500 | Chips, tags, macro and column labels |
| `labelSmall` | 11 / 16 | 500 | Units beside a figure, badges, estimate note, chart axes |

A heading is either the same size as the text under it (set apart by weight) or a clear
step up the scale, never one or two pixels larger. A big figure pairs `headlineMedium` with
its unit in `labelSmall` `muted`. Two places keep their own sizes and are not part of the
scale: the nutrition facts panel, which copies a printed label (its 700 and 800 weights
too), and the two icon annotations, the calendar date fitted inside the drawer icon and the
balance figure inside the credits ring. Weights are 400, 500 and 600
everywhere else.

Numbers in macro rows use tabular figures (`fontFeatureSettings = "tnum"`).

## Shape and spacing

- Corner radius (LK-57): five values only. 6dp for tags, chips, thumbnails and the lettered
  tile; 12dp for buttons, fields, icon tiles, segments and other controls; 16dp for cards,
  starters, message bubbles, the page band, the drawer edge and segmented-control tracks;
  24dp for the composer, dialogs and sheets' top corners; full for pills, badges, meters,
  avatars and round icon buttons. A control inside a padded track uses the next value down
  (a 16dp track with 4dp padding holds 12dp segments).
- Borders are purposeful, not universal: no resting border on navigation rows or simple filled actions; keep semantic field/focus/state boundaries and complex content separation.
- Elevation (LK-58): cards, rows, bands, tabs and segments have no shadow (tonal elevation 0);
  a selected segment shows with a `primaryTint` fill (LK-111). Only an element that floats over scrolling
  content has one shared shadow, 0 2dp 8dp in `scrim` at 16% (32% in dark): the
  jump-to-latest button and the message bar. Sheets and dialogs use the scrim, not a
  shadow.
- Approved spacing scale 2 (badges only), 4, 8, 12, 16, 24, 32dp. All full-screen pages target a centered 640dp maximum width and a single 16dp horizontal gutter; the preview uses the equivalent 16px. Native migration is tracked in spec/30-app-look.md.
- One canonical app design, with no competing gutter or composer variants. Theme, device and text sizing remain independent review controls.
- Minimum touch target 48dp.

## Components

- **Primary button**: filled `primary`, `onPrimary` text, 12dp radius, 48dp touch target.
- **Secondary button**: `surface` with 1dp `border`, `ink` text.
- **Text button**: `primary` text, no container.
- **Card**: complex content uses `surface` and a quiet 1dp `border` where needed; simple standalone actions and account summaries use `surfaceRaised`, 16dp radius, no resting border or shadow (LK-44).
- **Text field**: outlined, 1dp `fieldBorder`, `accent` when focused, 12dp radius. Composer uses quiet `border` at rest.
- **Form dropdown**: the whole field opens the choices. A 20dp down chevron is centered
  vertically with a 12dp trailing inset. Keep the selected text clear of the chevron
  and the field at least 48dp high. An optional choice can be cleared with **Optional**.
- **Composer**: a single rounded panel with a border and one row of controls: a plus on
  the left, a multiline field without an inner outline, and a stable 48dp primary control
  on the right: mic when empty, filled up-arrow Send when there is content, Stop while a
  reply runs (SR-01). A secondary mic remains available beside Send for appending dictation.
  Photo previews sit above the row. Disabled Send uses a muted fill. The primary glyph
  cross-fades over 150ms (LK-16), shrinking to 0.8 on exit and growing from 0.8 on entry,
  with a light blur on Android 12+; older platforms use a plain fade. System reduced motion
  removes the transition. The panel sits above the
  keyboard and system navigation bar.
- **Attached entry** (FU-08, FU-09): one line at the top of the composer panel, above photos:
  `surfaceRaised`, 12dp radius, a 20dp `accent` edit icon, the title in `labelLarge` `body` on
  one line with an ellipsis, and a 20dp `muted` close icon in a 48dp target. In my sent message
  the same line sits above the words on `surface`, without the close button.
- **Message actions**: long press opens a bottom sheet (Copy, Share) with icon rows; no
  inline action buttons under messages.
- **Photo viewer**: full screen, dark backdrop, close X top right, pinch and double-tap
  zoom, swipe between a message's photos.
- **Action hierarchy**: a screen or dialog has at most one full-width primary button.
  Frequent secondary actions are icons (pencil for edit, trash for delete, refresh for
  reload) with labels for accessibility. Destructive actions use `danger` and ask for
  confirmation.
- **Message bar** (UC-23): one shared bar for passing messages, 8dp above the tab bar, composer
  or pinned action: `surface`, 12dp radius, the floating shadow, `bodyMedium`, one text action
  at most, one message at a time. No Android toasts.
- **Placeholder** (UC-26): still `surfaceRaised` blocks in the size and place of the real rows,
  shown only after 400ms with nothing else to show. No shimmer.
- **Container** (UC-25): a dialog asks one question; a bottom sheet holds actions, a pick list or
  a form of up to four fields; anything longer is a full-height sheet or a page.
- **Segmented control** (LK-111): a `surfaceRaised` track with 4dp padding and 16dp corners;
  12dp segments at least 48dp high. The selected segment is a `primaryTint` fill with `accent`
  text in weight 600 and no border, the others `muted`. Every segmented control uses it: Food log and
  My Foods, the Dashboard period, the Usage
  period (which keeps its outlined track, LK-52) and Automatic or Fixed.
- **Tab bar** (LK-112): the current tab has a 3dp `accent` bar across its top edge, 16dp in
  from each side, with icon and label in `accent` and the label in weight 600. No pill behind
  the icon.
- **Navigation rail** (NV-17): in windows 600dp or wider it replaces the bottom bar, with the
  same five destinations and labels, and the same bar on the current tab's start edge.
- **Alerts**: use a centered Material alert that wraps its content with a quiet scrim,
  24dp corners, a title, and text actions at the bottom. Cancel and outside dismissal
  return without applying the action.
- **Sheets and editors**: use a title and close X. Camera, Photos, and Barcode Scanner
  are bottom sheets with a visible portion of the previous screen.
- **Action lists**: the actions for one item (a food log entry, a message, attachments,
  account options) open a bottom sheet titled with the item, one shared action row each:
  optional 20dp icon, `labelLarge` text, 56dp minimum height, no chevron. The destructive
  action comes last in `danger`. Do not use a floating dropdown menu for these (LK-21).
- **Short free-text lists** (Foods I avoid): add with a field and an Add text button
  inline on the page, not in a dialog; each item is a chip that removes it when tapped.
- **Chip** (meal type): 6dp radius, `border` outline; selected uses `primaryTint` with
  `primary` text.
- **User message**: right-aligned, `primaryTint` background, 16dp radius, max 85% width.
- **Assistant message**: left-aligned, plain text on `background`, no bubble, `body` colour.
- **Proposal card** (LK-113, 48 DX-20): a compact list with no box inside the card. A 1dp
  `border` line sits under the meal control, between items and above **This meal**. An item is
  its name, kcal and a bookmark icon (Save to My Foods, filled once saved) on one line; the
  portion and Claude's assumption on the next; then its non-zero nutrients in words. It names
  the meal only when it differs from the card's meal control. A drink counted from a food is one
  "Hydration 250 mL" chip. The total is `titleLarge` with tabular figures. **Review and save**
  fills the width beside **Discard**. A Select food card (CF-20..CF-24) is saved from the card: the
  amount chips, allergen lines and the full hydration line sit under the food, and **Save** takes
  that place, with the reason it cannot save above it.
- **Food log totals** (LK-114): one card with the kcal figure in `headlineMedium` and "kcal"
  in `labelSmall` `muted`; protein, carbs and fat in equal columns, each with its series dot
  (`series3`, `series1`, `series2`) before the label.
- **Meal card** (LK-115): each Food log meal is one card (`surface`, 1dp `border`, 16dp
  radius): the heading with its subtotal, then its entries, with a 1dp `border` line under
  the heading and between entries, and 12dp between cards.
- **Confidence tag**: low only, "check this" in `warning` text on 6dp outlined tag.
- **Sync state**: small text + icon in `muted`; failed state in `warning` with Retry.
- **Top bar**: one 64dp header for Chat, Meal plan and Profile (NV-16): a 48dp slot on each
  side and the title centred. Chat has Menu on the left, the Ahaarly wordmark with the day
  under it, and the credits ring on the right (NV-03, NV-12). A quiet divider separates the
  header from the conversation.
- **Day totals**: four aligned figures above a 4dp macro energy bar. Calories lead in
  `titleMedium` with "kcal" in `labelSmall` `muted`; protein, carbs and fat use
  `labelLarge` (LK-55). Protein, carbs and fat use the chart series colours on their dots
  and bar segments. Figures use ink.
- **Turn outcomes**: one outlined card with icon-led rows and a shared Health Connect
  status where applicable. A linked drink appears under its food. Packaged saves,
  matches, incomplete captures and catalog contribution status use icon-led rows
  in the same card; saved-food snapshots have no nested border. Keep general
  follow-ups below the card and row-specific actions next to their outcome.
- **Page band**: Dashboard, Food log, My Foods and Settings open with an inset, 16dp
  rounded, flat `bandStart` band with no decorative shapes (LK-54). One row holds Back, the
  title in one colour (`onBand`) with its description below, and the actions. Icons keep 48dp targets. Actions repeat in a plain pinned bar
  after the band scrolls away. Insets, shapes and contrast follow spec 30.
- **Page band icon buttons** keep their `onBand` glyph. The ripple and pressed state
  tint the band beneath the glyph, and keyboard focus uses an `onBand` outline. Tooltips
  are Material tooltips on long-press, drawn above the band so it never clips them.
- **Chat menu**: align the brand, navigation, search, New chat, and conversation labels
  on the same start edge. New chat is a borderless navigation row like Dashboard. The
  selected conversation fills the full row, including the space for its options. Search
  rests as a filled, borderless, accessible activation control; it becomes an editable
  field only on intentional activation (MN-02) with identical icon/text geometry and
  a 2dp accent focus outline. Opening the drawer dismisses
  composer focus and the keyboard; closing ends search editing. A centred 40dp leading
  slot and 12dp label gap align the brand, history, navigation and profile rows; 24dp
  standard and 32dp calendar glyphs share one centre. The heading, actions and Chats
  label stay pinned; only history/search results scroll (MN-04).
  The calendar number is fitted to actual ink bounds within the icon body, with
  2dp clearance; it is an icon annotation, while the full date text scales normally.
  The 64dp-minimum footer grows if accessibility text needs space, and its
  navigation-bar inset stays below the row. The settings glyph is centred in its 48dp
  trailing touch target.
- **Domain icon tile** (LK-59): only a meal or table header leads with a tile: 32dp, 12dp
  corners, `primaryTint` fill and an 18dp `accent` glyph (Food log meal sections, the
  proposal card, the review table). Every other card and row puts a plain 20dp `ink` glyph
  in the same 40dp alignment slot, with no fill (LK-43).
- **Table cards**: a compact title and count, column labels in `labelMedium` `muted`
  sentence case on the card's own surface with a 1dp `border` line under them (no tinted
  band, capitals or letter spacing, LK-59), and tabular figures. Food log meals are meal
  cards (below).
- **Meal photo thumbnail** (LK-60): a Food log row and the proposal card show the user's own
  meal photo, when the entry came from a photo that is still kept, at 40dp (32dp in the
  proposal card's header, in place of its meal tile) with 6dp corners and centre crop.
  Without one, a Food log row shows the lettered tile, so every name starts on one edge.
- **Empty-state drawing** (LK-61): an empty Food log day, an empty My Foods list and a
  Dashboard day with no food show one flat food drawing (96dp, 64dp inside the Dashboard
  card) above one `bodyMedium` line, and at most the one action that screen already offers.
- **Badge**: full-radius label with a tinted fill, 2dp vertical and 8dp horizontal padding.
- **Meter**: 6dp rounded border-colour track, with a labelled value nearby.
- **My Foods row** uses a compact outlined card. The food name uses `titleMedium`, with
  the brand and product size in muted `labelMedium` below. At the trailing edge,
  `labelLarge` calories sit above the muted `labelMedium` reference serving. Rows are
  spaced 8dp apart and the whole card is a touch target.
- **Profile avatar**: use `primaryTint` and centered `accent` initials, with up to two
  initials in semibold. Use 84dp with 24sp initials in Profile and 40dp with 16sp
  initials in the drawer. Center the person icon when there are no initials or photo.
- **Empty conversation**: a centered bowl mark, meal prompt, and an API key shortcut when
  setup is needed, then up to three filled, borderless starter cards, centered as a stack (maximum 372dp), with centered labels. An estimate note sits beneath
  the composer until the first message. No redundant idle composer hint; real action blockers still have feedback.
- **Follow-up buttons**: Chip style, at most three, under the card they belong to (FU-01).
- **Settings**: AI setup and Health Connect each have a row that opens a dedicated page.
  Health Connect groups nutrition permissions, Dashboard reads, drink sync, and Claude access.
  Backup, Usage, Privacy Policy, photo retention, and release information stay on the main screen.
  The secure key field has an outline.
- **Backup (DS-10, DS-19, DS-23)**: show the connected account, then one live state line:
  backing up, pending record count, initial backup waiting for Wi-Fi/unmetered data, or
  relative time since the last committed change. Errors replace the normal state and
  show a recovery action; a 72-hour pending-change warning uses warning text.
  Back up now remains the primary action, with More options for restore points and
  deletion. Explain automatic mobile-data uploads and photo retention before connection.
  Restore groups Latest, Restore points and Older full backups. Keep manual files separate.

## Motion

Calm but fluid (spec 30 LK-62..82, 2026-12-19): one motion scale (emphasized decelerate to
enter, accelerate to exit, standard in place; 150ms small, 250-300ms cards and sheets, up to
400ms pages), a pressed scale on buttons and cards, shared elements for photos and rows,
fade through between tabs, shared axis for days and steps, platform haptics only, and five
richer moments (Health Connect save, My Foods save, credits, first backup, end of setup).
Only position, size, alpha and scale animate; low-RAM phones and Android below 12 fall back
to fades. Earlier baseline: default Material transitions, 150-200ms fades for card state changes. Lists give
a little at their ends and spring back without overshoot (spec 30 LK-53, replacing
Android's stretch overscroll). Respect the system "remove
animations" setting. Spec 30 LK-14 to LK-19 set the few deliberate effects: one pulse and
haptic on a save, elements that resize in place, icon cross-fades, dimmed backgrounds
behind sheets, less motion for everyday actions, and feedback within 400ms.
App-owned motion uses the foreground window's focus and system animator setting; the
chat drawer also suppresses motion in the same-window chat behind it. Progress status
remains readable while its spinner is still. Material owns modal scrims; LK-53 owns list edges.
Item action menus contain at most five actions, with destructive actions last; sync
recovery controls sit beside their status, not in the food-entry menu.

Page changes use one fade through, for the arrow and the back gesture alike (spec 16 NB-01);
nothing slides except days, setup steps and Settings subpages (LK-76). The full list of
motions, with the token each uses, is spec 30 LK-110; a motion that is not in it is added
there first.

## Logo

A bowl seen from the side with a two-leaf sprout rising from it: food, fresh, simple. An
original drawing (inspired by a stock bowl icon, no stock artwork used).

- One colour: white mark on `primary` green (`#0E7A43`). No outlines, no gradients, so it
  holds up at 24px and works as Android's monochrome themed icon.
- Geometry on a 108x108 grid (Android adaptive icon): bowl rim 54 wide, bowl depth 24, base
  bar 20 wide, sprout above the rim; everything inside the 66dp safe circle.
- Files: `app/src/main/res/drawable/ic_launcher_foreground.xml` (also the monochrome layer),
  `ic_launcher_background.xml` (solid green), `site/assets/ahaarly.svg` (rounded square,
  also the favicon). Change the mark in all of them together.

## Icons

Material Symbols (outlined). The Android drawable resources provide icon artwork to
both Compose and the local preview's generated SVG sprite. Center each icon within its
touch target. No emojis.

Icons are chosen by name, never drawn. Every glyph in the app comes from one icon set,
named in data, so the same thing always has the same icon.

- IC-01 **Taken, not drawn.** Every UI icon is a Material Symbols glyph (Apache 2.0, from
  Google's official release), taken unchanged by its official name: outlined, weight 400,
  grade 0, optical size 24, fill 0. A selected state may use the same symbol with fill 1.
  No hand-drawn or hand-edited paths. The only drawn artwork is the logo (below) and the
  exceptions listed in IC-06.
- IC-02 **One manifest.** `app/icons.json` lists each icon's role (`food_log`, `meal_lunch`,
  `status_failed`) and its symbol name. A script (`scripts/fetch_icons.py`) fetches the
  listed glyphs from the official release into `res/drawable/ic_<role>.xml`, and the local
  preview's sprite is generated from the same files. Adding an icon means adding a line to
  the manifest and running the script. *(test: every `ic_*` drawable except the launcher
  files is in the manifest, and every manifest role has its drawable)*
- IC-03 **One registry in code.** `ui/theme/AppIcons.kt` maps each role to its drawable.
  Composables ask for a role (`AppIcons.mealLunch`), never a raw drawable, so changing a
  symbol is a manifest edit only.
- IC-04 **Fixed icons for domain kinds**, used wherever that kind appears (chat cards,
  Food log, My Foods, review table, dashboard). The candidate symbols are checked against
  the Material Symbols catalogue when the manifest is written; a name that does not exist
  is replaced there and in this table:

  | Role | Symbol |
  |---|---|
  | Breakfast | `breakfast_dining` |
  | Lunch | `lunch_dining` |
  | Dinner | `dinner_dining` |
  | Snack | `cookie` |
  | Meal type unknown | `restaurant` |
  | Water and drinks | `water_drop` |
  | Saved food (My Foods) | `bookmark` |
  | Packaged food from a barcode | `barcode_scanner` |

- IC-05 **Fixed status glyphs** for anything the app or Claude is doing in the chat
  (lookups, Health Connect writes, sync, app actions): running `progress_activity` (as
  an indeterminate indicator), done `check_circle` in `muted`, failed `error` in `warning`,
  waiting `schedule` in `muted`. The same four mean the same thing on every screen.
- IC-06 **Exceptions are listed here and nowhere else.** Today: the Food log plate (two
  concentric circles, FL-01), until a Material Symbol replaces it; and the three empty-state
  food drawings (LK-61), which are original artwork, not icons. A new exception needs a
  line in this list and a reason in `spec/decisions.md`.
- IC-07 **Lettered tile when there is no picture.** A saved or packaged food with no
  image, and a Food log entry with no kept photo (LK-60), shows a 40dp tile with the first
  letter of its name in `body` on `surfaceRaised`, 6dp radius (neutral since LK-56, so a real
  photo is what stands out). Never a generic placeholder picture.

- **Save feedback (LK-14/19)**: use one transient confirmation for a committed My Foods
  write, including edits, barcode association and serving equivalents. An existing receipt
  can animate its own row instead. A capture-only edit or matched product is not a new save;
  optional telemetry and catalog delivery cannot invalidate a local commit. While the
  review is saving, show Saving… and keep the review until the local write completes.

### Explicit refresh and check actions (LK-19a)

Use a 48dp trailing icon target with an accessible name/tooltip, stable progress slot, duplicate-tap guard and reduced-motion support. Fast explicit checks retain progress for at least 600ms, then report actual updated/unchanged/no-data/error or review-ready outcomes through transient or existing inline feedback. Keep previous usable data while checking; routine background reads are quiet. A sync review is not a successful write. On Drinks, place sync-review then add icons on the date card, not in body buttons.

### Long-running primary actions (BK-24a)

For a measurable foreground/background transfer, replace the triggering primary button in place with a stable-height, non-interactive progress control. Use a dark primary track, primary fill and on-primary text with a motion-aware loading glyph. Show an honest percentage only when work has a known denominator; otherwise use a named indeterminate phase. Reserve completion for the actual commit. Keep outcome and retry in the owning section rather than duplicating progress at page bottom.

## Cross-surface interaction standard (LK-20..25, WS-08/09)

Keep Ahaarly calm and quick. Prefer native behavior and stable element identity; use existing 120/150/200 ms transitions only when they explain a state change. Rare confirmed saves can pulse once; pending or remote sync is not success. No decoration on repeated actions; respect reduced motion, keep accessible status even without animation. No custom bounce. Optional masked reveal only for a validated nonessential public-site illustration (not app/admin).

Use one dominant action per section, progressive disclosure and context-specific menus (app max five item actions; admin max three direct row actions). Keep critical confirmations and provenance visible. Android targets at least 48dp; important touch web/admin actions at least 44 CSS px on coarse-pointer layouts; separate adjacent hit areas and label icons. Stage focus in modals, block the background and restore focus to the appropriate control. Acknowledge actions visibly within 400 ms; show truthful pending, error, retry and completion in place. Do not confuse local save, remote sync, unchanged data or review-ready. Keep scroll, inputs and previous usable values stable and guard repeat submissions. Follow LK-25 preview and device/browser acceptance; implementation remains planned.

## Button microinteractions (LK-26..32, WS-10)

Use shared stateful controls: idle → pending → verified success/check, unchanged or scoped error/retry; preserve geometry, prevent duplicate submit, don't conflate local save with sync. Explicit copy shows “Copied” for about 1–2 seconds then resets (or existing scoped status when the menu closes), only on success; keep clipboard private. Explain disabled actions beside the control, not only by dimming it; use accessible inline validation and retain entered values. Native switches transition without custom bounce and reflect persisted truth. Prefer existing labelled action sheets over a new floating plus, and selective shared-element transitions over ubiquitous animation. Hold/slide confirmation, optional error emphasis and translucent image controls are prototype candidates only, never mandatory; retain equivalent accessible confirmation, token-based opaque fallback, reduced motion and domain safety. No heart-pop reward system or liquid-glass theme; beyond the rare save pulse/haptic, only the one-time credits and end-of-setup celebrations (LK-80, LK-82).

- **Natural scroll**: keep native scrolling without persistent scrollbar chrome; hide only the scrollbar in the simulated app, not the scroll interaction or outer browser scrollbar.
- **Contextual info**: use a quiet 16dp visible glyph beside row text and a separate accessible 48dp touch target. Keep ordinary navigation and action icons at their own specified sizes.

### Navigation and surface hierarchy (LK-43..46)

Ordinary destinations use flat full-width rows: 40dp alignment slot with plain 20dp accent icon, 12dp gap, titleMedium and optional muted bodyMedium copy, muted 20dp trailing chevron, minimum 56dp row and 8dp vertical padding. Group by whitespace (24dp between sections), not repeated outlines. Controls or direct actions have no navigation chevron. Simple filled actions use surfaceRaised, 16dp padding/radius and no resting border; keep ripple/visible accent focus. Account summary may use the same filled surface. Reserve outlines for functional boundaries and complex cards. Domain art/food tiles stay distinct. The specification is the source of truth and each UI change updates it before preview and app code.

### Form hierarchy (LK-47 / PR-11..14)

Display read-only identity and values as plain selectable text when copyability matters. Group fields by purpose, 24dp between sections and 12dp inside, preserve editable outlines and numeric units. Pairs stack on narrow content or enlarged text. Use a compact avatar edit glyph with independent 48dp target. Pin Save changes for long forms, enable only for valid edits, preserve unsaved confirmation and error/retry behavior. Keep contextual privacy disclosures visible.

### Summary hierarchy (LK-48)
Use one filled metric surface per meaningful group, no decorative nested tiles; large tabular actual values, smaller units, compact target context and plain secondary metrics. Chevron opens details, plus adds, refresh refreshes; source/status actions remain distinct. Steps uses the same metric hierarchy and keeps explicit refresh. Weekly charts retain data coverage and on-demand values. Avatar edit opens replace/remove actions rather than a separate permanent removal link.

### Settings subpages (LK-49)
Use compact plain secondary headers, status-first filled surfaces, a clear primary action, overflow for infrequent management, and readable open sections. Keep sensitive permissions distinct, consent and destructive confirmation intact; analytics shows cost/summary before detail and legal reading preserves complete disclosures. 16dp gutter, 24dp major groups, 12dp related controls, 48dp targets and visible focus. No new design variants.

### Contextual information (LK-50)
Avoid repeating headings or already clear status labels. Put action-specific explanatory text after its action in a compact open row (16dp muted info glyph, 8dp gap, bodySmall, top-aligned). Static information is not a button. Keep safety and actionable feedback visible and do not duplicate disclosures unnecessarily.

### Semantic spacing (LK-51)
Use zero added gap (maximum 4dp) between a title and its supporting subtitle/account or label/value. Treat them as one column beside any trailing action (48dp minimum target). Put the 12dp card gap AFTER the group, not between its lines; 24dp between major sections. Verify rendered geometry, not just token usage.

### Analytics refinement (LK-52 / UL-06)
Keep full-width equal segmented period choices with outlined track and clear selected state. Put overflow with the summary it manages, not beside the period tabs. Use a single filled summary, open charts and swatch legends, compact label/value grouping, and left-aligned disclosure headings with trailing chevrons. Preserve proven patterns; compare actual rendered layouts before accepting a redesign.

### Nutrition Insights (LI-23..28, approved; planned)

Use LK-11 rounded badges, not statutory-looking warning signs or logos. Red signals nutrient concern, green a nutrient strength, muted neutral a dietary fact; amber remains data uncertainty. Text and distinct icons convey meaning without colour, with contrast in light/dark and full TalkBack labels. Warnings precede strengths, then neutral information; wrap badges and never conceal a warning behind a positive. Use a 48dp accessible info target and the existing modal sheet for grouped explanations, actual values, rule basis, source/version and unavailable checks. Compact lists can show bounded labels plus an explicit more/info action; product detail shows all. Keep the experimental disclosure, display preference and draft provenance visible. One canonical preview first; no new variants or production enablement.


### Admin operations surfaces (WS-14)

Use the shared web tokens rather than a separate palette: neutral compact page header, quiet surfaces and table headings, green actions and active navigation, status semantics, compact desktop layout with responsive tables and 44px narrow/coarse-pointer targets. Separate product names, brands and provisional status; keep missing-data uncertainty and review eligibility explicit. Actual authenticated browser previews are the admin visual reference. Native forms, focus and review receipts remain authoritative.
