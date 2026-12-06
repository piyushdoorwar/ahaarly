# DESIGN.md

Ahaarly's visual system, matching yamlet.piyushdoorwar.com. Calm, minimal, low-energy: lots
of whitespace, subtle borders instead of shadows, one green accent. Light and dark follow
the system setting; there is no in-app theme switch.

All values live in `ui/theme/` as tokens. Composables use tokens only.

## Colour tokens

| Token | Light | Dark | Use |
|---|---|---|---|
| `primary` | `#0E7A43` | `#15904F` | Primary buttons, selected states, links |
| `onPrimary` | `#FFFFFF` | `#FFFFFF` | Text/icons on primary |
| `primaryTint` | `#EEF7F1` | `#1B2A21` | Selected chip, user message bubble |
| `background` | `#FCFCFC` | `#141414` | Screen background |
| `surface` | `#FFFFFF` | `#1E1E1E` | Cards, sheets, fields |
| `surfaceSubtle` | `#FAFBFA` | `#232323` | Assistant message, quiet rows |
| `ink` | `#0F1A14` | `#F2F3F2` | Headings, primary text |
| `body` | `#253029` | `#D7D9D8` | Body text |
| `muted` | `#78857D` | `#8E9290` | Secondary text, notes, timestamps |
| `border` | `#DDE5E0` | `#303131` | Card and field borders (1dp) |
| `borderStrong` | `#C5D0C9` | `#424443` | Focused field border |
| `danger` | `#BA0724` | `#DE4058` | Errors, destructive buttons |
| `warning` | `#B26A00` | `#E3A443` | "Check this" (low confidence), sync failed |

Mapped onto the Material 3 `ColorScheme` (primary, onPrimary, background, surface,
surfaceContainer*, onSurface, onSurfaceVariant, outline, outlineVariant, error) so stock
components inherit them. Dynamic colour is off.

## Typography

DM Sans (bundled, OFL), weights 400, 500, 600. No other family.

| Style | Size / line | Weight | Use |
|---|---|---|---|
| `titleLarge` | 22 / 28 | 600 | Screen titles |
| `titleMedium` | 17 / 24 | 600 | Card titles, date |
| `bodyLarge` | 16 / 24 | 400 | Messages, inputs |
| `bodyMedium` | 14 / 20 | 400 | Rows, secondary content |
| `labelLarge` | 14 / 20 | 500 | Buttons |
| `labelMedium` | 12 / 16 | 500 | Chips, tags, macro labels |

Numbers in macro rows use tabular figures (`fontFeatureSettings = "tnum"`).

## Shape and spacing

- Corner radius: 8dp for buttons, cards, fields, sheets' top corners; 6dp for small elements
  (chips, tags, thumbnails, the confidence tag).
- Borders 1dp `border`; no elevation shadows anywhere (tonal elevation 0).
- Spacing scale 4, 8, 12, 16, 24, 32dp. Screen side padding 16dp; card padding 16dp; 12dp
  between cards.
- Minimum touch target 48dp.

## Components

- **Primary button**: filled `primary`, `onPrimary` text, 8dp radius, 44dp tall.
- **Secondary button**: `surface` with 1dp `border`, `ink` text.
- **Text button**: `primary` text, no container.
- **Card**: `surface`, 1dp `border`, 8dp radius, no shadow.
- **Text field**: outlined, 1dp `border`, `borderStrong` when focused, 8dp radius.
- **Chip** (meal type): 6dp radius, `border` outline; selected uses `primaryTint` with
  `primary` text.
- **User message**: right-aligned, `primaryTint` background, 8dp radius, max 85% width.
- **Assistant message**: left-aligned, plain text on `background`, no bubble, `body` colour.
- **Proposal card**: card with rows (name + quantity on the left, kcal on the right, P/C/F/Fi
  line in `muted` below). Totals row at the bottom, then Confirm (primary) and Discard
  (text button).
- **Confidence tag**: low only, "check this" in `warning` text on 6dp outlined tag.
- **Sync state**: small text + icon in `muted`; failed state in `warning` with Retry.
- **Top bar**: date in `titleMedium`, chevrons either side, settings icon at the end. No
  colour fill, a 1dp `border` line below.

## Motion

Minimal: default Material transitions, 150-200ms fades for card state changes, no bouncing.
Respect the system "remove animations" setting.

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

Material Symbols (outlined). No emojis.
