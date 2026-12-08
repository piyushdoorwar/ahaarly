# DESIGN.md

Ahaarly uses the green, quiet borders, and DM Sans of its own [product site](https://ahaarly.piyushdoorwar.com/).
The phone mock-up in [site/styles.css](site/styles.css) is the reference for the day bar,
conversation, nutrition cards, and filled Send control. The Android app uses wider spacing,
larger touch targets, and its own bowl mark. Light and dark follow the system setting.

All values live in `ui/theme/` as tokens. Composables use tokens only.

Use the [local UI preview](figma-preview/README.md) to try Android screens and flows
before implementing changes in Compose.

## Colour tokens

| Token | Light | Dark | Use |
|---|---|---|---|
| `primary` | `#0E7A43` | `#0E7A43` | Filled primary buttons and the logo tile |
| `onPrimary` | `#FFFFFF` | `#FFFFFF` | Text/icons on primary |
| `accent` | `#0E7A43` | `#3CC27A` | Links, focus indicators, selected states |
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
| `borderStrong` | `#C5D0C9` | `#424443` | Focused field border |
| `danger` | `#BA0724` | `#ED7181` | Errors, destructive buttons |
| `warning` | `#805000` | `#E3A443` | "Check this" (low confidence), sync failed |
| `scrim` | `#000000` | `#000000` | Full-screen photo viewer backdrop |
| `onScrim` | `#FFFFFF` | `#FFFFFF` | Icons on the photo viewer backdrop |
| `series1` | `#2A78D6` | `#3987E5` | Chart category 1 (protein, input tokens) |
| `series2` | `#EB6834` | `#D95926` | Chart category 2 (carbohydrate, output tokens) |
| `series3` | `#1BAF7A` | `#199E70` | Chart category 3 (fat, cache write) |
| `series4` | `#EDA100` | `#C98500` | Chart category 4 (cache read) |

Chart series take `series1` to `series4` in that fixed order and always sit beside a
labelled row with the figure (the light-mode aqua and yellow are under 3:1 against the
surface). Single-series charts use `accent`. Part-to-whole splits are thin segmented
bars, never pies or donuts.

The Material 3 primary role uses `accent` so text buttons, focus, date picker, and switches
read clearly in dark mode. Branded filled buttons use `primary` and white. Shells, fields,
menus, and sheets use the current theme's background and surface roles. System bars follow
the same mode. Dynamic colour and Android's automatic recolouring are disabled.

## Typography

DM Sans (bundled, OFL), weights 400, 500, 600. The original font and licence come from
[Google Fonts](https://github.com/google/fonts/tree/main/ofl/dmsans).

| Style | Size / line | Weight | Use |
|---|---|---|---|
| `headlineMedium` | 30 / 36 | 600 | Empty conversation prompt |
| `titleLarge` | 23 / 30 | 600 | Screen titles and app wordmark |
| `titleMedium` | 17 / 24 | 600 | Card titles, date |
| `bodyLarge` | 16 / 24 | 400 | Messages, inputs |
| `bodyMedium` | 14 / 20 | 400 | Rows, secondary content |
| `labelLarge` | 14 / 20 | 500 | Buttons |
| `labelMedium` | 12 / 16 | 500 | Chips, tags, macro labels |

Numbers in macro rows use tabular figures (`fontFeatureSettings = "tnum"`).

## Shape and spacing

- Corner radius: 12dp for buttons and fields, 16dp for cards, and 24dp for composer and
  sheets' top corners. Compact tags and thumbnails use 6–8dp. The composer actions are round.
- Borders 1dp `border`; no elevation shadows anywhere (tonal elevation 0).
- Spacing scale 4, 8, 12, 16, 20, 24, 32dp. The conversation and composer share a centered
  column with 20dp side insets and a 640dp maximum width. Settings uses the same width.
- Minimum touch target 48dp.

## Components

- **Primary button**: filled `primary`, `onPrimary` text, 12dp radius, 48dp touch target.
- **Secondary button**: `surface` with 1dp `border`, `ink` text.
- **Text button**: `primary` text, no container.
- **Card**: `surface`, 1dp `border`, 16dp radius, no shadow.
- **Text field**: outlined, 1dp `borderStrong`, `accent` when focused, 12dp radius.
- **Composer**: a single rounded panel with a border and one row of controls: a plus on
  the left, a multiline field without an inner outline, then the mic and a filled up-arrow
  Send on the right. Photo previews sit above the row. Send appears only when there is
  something to send and uses a muted fill while disabled. The panel sits above the
  keyboard and system navigation bar.
- **Message actions**: long press opens a bottom sheet (Copy, Share) with icon rows; no
  inline action buttons under messages.
- **Photo viewer**: full screen, dark backdrop, close X top left, pinch and double-tap
  zoom, swipe between a message's photos.
- **Action hierarchy**: a screen or dialog has at most one full-width primary button.
  Frequent secondary actions are icons (pencil for edit, trash for delete, refresh for
  reload) with labels for accessibility. Destructive actions use `danger` and ask for
  confirmation.
- **Alerts**: use a centered Material alert that wraps its content with a quiet scrim,
  24dp corners, a title, and text actions at the bottom. Cancel and outside dismissal
  return without applying the action.
- **Sheets and editors**: use a title and close X. Camera, Photos, and Barcode Scanner
  are bottom sheets with a visible portion of the previous screen.
- **Chip** (meal type): 6dp radius, `border` outline; selected uses `primaryTint` with
  `primary` text.
- **User message**: right-aligned, `primaryTint` background, 16dp radius, max 85% width.
- **Assistant message**: left-aligned, plain text on `background`, no bubble, `body` colour.
- **Proposal card**: card with rows (name + quantity on the left, kcal on the right, P/C/F/Fi
  line in `muted` below). Totals row at the bottom, then Confirm (primary) and Discard
  (text button).
- **Confidence tag**: low only, "check this" in `warning` text on 6dp outlined tag.
- **Sync state**: small text + icon in `muted`; failed state in `warning` with Retry.
- **Top bar**: three-dot chat menu on the left, Ahaarly wordmark centred, My Foods icon on
  the right (PR-01). Date text and day navigation arrows sit directly on the background in the row
  below. A quiet divider separates the header from the conversation.
- **Day totals and saved entries**: compact text rows on the conversation background, with
  the nutrient values and sync state clearly visible.
- **My Foods row** uses a compact outlined card. The food name uses `titleMedium`, with
  the brand and product size in muted `labelMedium` below. At the trailing edge,
  `labelLarge` calories sit above the muted `labelMedium` reference serving. Rows are
  spaced 8dp apart and the whole card is a touch target.
- **Profile avatar**: use `primaryTint` and centered `accent` initials, with up to two
  initials in semibold. Use 84dp with 27sp initials in Profile and 40dp with 16sp
  initials in the drawer. Center the person icon when there are no initials or photo.
- **Empty conversation**: a centered bowl mark, meal prompt, and an API key shortcut when
  setup is needed.
- **Settings**: AI setup and Health Connect each have a row that opens a dedicated page.
  Health Connect groups nutrition permissions, Dashboard reads, drink sync, and Claude access.
  Backup, Usage, Privacy Policy, photo retention, and release information stay on the main screen.
  The secure key field has an outline.

## Motion

Minimal: default Material transitions, 150-200ms fades for card state changes, no bouncing.
Respect the system "remove animations" setting.

From Settings, AI setup, and Health Connect, the predictive back gesture slides the current page left
at full size and reveals the previous page in place.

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
