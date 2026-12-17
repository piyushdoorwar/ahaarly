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

