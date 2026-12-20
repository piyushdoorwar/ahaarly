# 29 Site refresh

Status: Approved (WS-18..20 V4 homepage approved and implemented, release verification pending, 2026-12-19; WS-13 current-app public content and public/admin shared visual refresh implemented 2026-12-14; CI and live visual acceptance pending; release consolidation and framework migration excluded). Earlier work: Approved 2026-12-11; WS-08 admin, WS-09 public design guardrails and WS-10 button polish approved 2026-12-12, planned (public redesign still Draft); WS-11 field outlines and WS-12 spacing implemented for web under WS-13 (CI/visual acceptance pending); admin console redesign implemented on main (WS-03, WS-07 and the admin portion of WS-02), with regression CI, visual acceptance and response-time measurement pending. Public-site release consolidation and the remaining navigation changes (WS-01, WS-02 public pages) remain Draft; WS-04 current content refreshed by WS-13; existing WS-05 analytics boundaries retained; WS-06 remains a future conditional migration. WS-Q1 and WS-Q3 are answered (WS-06; WS-Q3 in WS-04 and PL-28). Open point WS-Q2 in
[open-questions.md](open-questions.md) is outside this approved slice. Where it overlaps
[12 Site and updates](12-site-and-updates.md) (SU-01..SU-03, SU-05), this spec governs once
approved.

The public site at `https://ahaarly.com/` no longer describes the app, keeps a
Releases page nobody needs, reloads the whole page on every move between pages, and `/admin`
looks like a different product. This spec records what was found and how to fix it.

## What the site is today (2026-12-10)

- **Plain static pages, not a single-page app.** `site/` is hand-written HTML, CSS and a
  little JavaScript with no build step (SU-01): `index.html`, `privacy/index.html`,
  `releases/index.html` and `404.html`. Each is its own document, so every link between them
  is a full browser navigation. That is the reload. Nothing on the public site uses React or a
  client-side router. (`ui-preview/` is a separate local preview of the Android app's
  screens, served by `ui-preview/serve.py`; it is not the site.)
- **`/admin` is a separate interface on the same server.** The .NET API renders it on the
  server (`backend/Ahaarly.Api/Admin/AdminViews.cs`) as plain HTML forms with no JavaScript
  and a strict content security policy. It shares the origin and the container with the site,
  and Cloudflare Access protects it (SC-11, SC-24). It uses its own stylesheet,
  `site/assets/catalog-admin.css`: system fonts instead of DM Sans, its own colour values
  instead of the `DESIGN.md` tokens in `site/styles.css`, and its own header. That is why it
  feels like another product.
- **The Releases page duplicates the home page.** The home page already shows the current
  version, size, date and SHA-256 and has the Download button. `/releases/` lists every
  release from `releases.json`. It is linked from the header, the footer, the privacy page,
  the 404 page, `sitemap.xml` and `llms.txt`; it is the Download button's fallback (SU-03);
  and `latest.json`'s `notes_url` points at it (SU-05).
- **The copy is out of date.** Examples, each checked against the Built specs:
  - "Everything runs on your phone. The only service involved is Anthropic's API." Google
    sign-in is required (GA-01..GA-06), and the app uses the Ahaarly server for the account,
    profile sync, barcode lookup and product sharing (SC-04, SC-07, SC-08), and can send
    anonymous diagnostics (spec 21).
  - The install steps start with the Anthropic key. The app now starts with Google sign-in.
  - Missing features that are Built: barcode scanning with the Ahaarly catalog and label
    photos (specs 20, 27), drinks and the dashboard (17), the food log (26), body and
    activity context from Health Connect (15), dictation and in-chat actions (14).
  - Product sharing with Ahaarly (SC-07, SC-08) is not mentioned on the home page.
  - The terms page from SU-02 (PL-Q5) does not exist yet.

## Requirements

### WS-20 A meal becomes an estimate (approved 2026-12-19)

The approved V4 home page extends WS-18 with a single 4.1-second sequence. Show the
fictional lunch photograph first. Each labelled ingredient pours into one
illustrated estimate. Two rotis contribute 240 kcal, dal 190 and curd 92.
The result is a sample estimate of 522 kcal. Nothing in this illustration
implies a save, a live analysis, or a daily goal.

- Keep the headline, Google Play badge, credit disclosure and demo link immediately
  usable. Repeat the same meal in the WS-15/19 interactive demo directly below.
  Combine the walkthrough and demo, retain the nutrition detail, feature groups,
  data boundaries and installation requirements. Reduce repeated setup steps.
- V4 reveals each pin, connecting line and label as its pour begins, in order
  from rotis to dal to curd. Keep earlier labels visible. The photo settles
  from 104.2% to 100% inside its fixed crop. Use a soft highlight over the green
  liquid and keep the surrounding text, controls and estimate frame stationary.
  The running estimate reaches 240, 430 and 522 kcal in turn. Replay starts the
  sequence again. On interruption, show all three labels and the final total.
- Run the illustration once when in view, in under five seconds. Allow replay,
  never loop or control scrolling. Reserve all geometry and keep the text
  alternative constant. Show the complete estimate without animation for
  reduced motion, no scripts or missing animation support. Stop background work
  on exit. Retain the brief WS-18 demo and control effects.
- All three UP-14 links use a locally bundled English Google Play badge with
  intrinsic dimensions and an accessible name. Check the listing and current
  brand artwork before publication. Keep the page framework-free.
- *(test: WS-20)* Verify the progressive labels and subtotals, static fallback,
  replay, interruption, motion preference changes, link destinations, image
  dimensions and stability across widths.

Assets: reuse the approved generated ui-preview meal with the same RL-10 hash.
The site uses the English vector export from pioug/google-play-badges
(svg/en.svg, blob f01a95012743eac5ed291e433a8117565dd294b8). The export omits
the outer border, which the site supplies in CSS. Google Play and the Google Play logo are trademarks of Google LLC.

Terms and architecture impact: none. Static presentation and local assets only.
No new runtime service, external requests, storage, AI calls or deployment changes.

### WS-19 Homepage layout stability (approved 2026-12-19)

The first WS-18 preview placed attachments after bottom navigation, increasing
the demo height. Check actual geometry even for user input that a page-load
layout shift metric might exclude.

- The plus button toggles an explanatory popover above the composer, inside
  the phone. If the sticky header would cover it, open beside the plus instead.
  Close it with the same button, Close, Escape, outside activation or
  focus leaving. Restore focus on explicit dismissal. Never open a real picker.
  Attachments and review cannot overlap. Keep the review actions near the
  proposal and make overflow keyboard-scrollable inside the sheet.
- At a fixed width, opening and closing either layer, saving, discarding and
  resetting keep the phone, composer, bottom navigation, nearby copy, reset
  control and next section in place. Reserve space for changed content, including
  narrow wrapping. Announcements must not add rows. Avoid forced page scrolling
  for pointer actions. Keep keyboard focus visible and restore it on dismissal.
- Set up the enhanced homepage layout before the first content paint. Preserve
  no-script links. Constrain mobile navigation on short screens, dismiss it on
  outside activation or focus leaving, and keep fragment targets clear of the bar.
  The example nutrient table scrolls locally with a keyboard and its illustrative
  controls have no active styling. Native feature expansions intentionally reflow.
- *(test: WS-19)* Compare document positions during interactions including the
  open state, without relying on the browser's layout shift score. Verify narrow
  and wide layouts, reduced motion, both themes, repeated use and focus recovery.

Terms and architecture impact: none. Existing static assets and fictional examples
only. No new data collection, service, deployment or app behaviour.

### WS-18 Public home page motion and hierarchy (approved 2026-12-19)

Lead with the WS-20 lunch illustration and link to the matching Day Chat demo. Keep the headline, Google Play link
(UP-14 supersedes the older APK wording), credit disclosure and review path
visible from first paint. Group the fourteen feature descriptions by task in
independent native disclosures. Open the first by default. Use simple rows,
44px or larger summaries and a persistent open/closed indicator.

- Keep the demo footprint stable through review, save, discard and reset.
  Show the saved items with updated totals and a single check. Discard shows a
  neutral receipt with unchanged totals and no check. Keep feedback immediate,
  including focus restoration, Escape and announcements.
- Outside WS-20, limit motion to the demo and controls. Draw the macro strip once on entry
  (up to 400ms). Allow brief press feedback, a rotating disclosure indicator,
  and a review sheet that enters and exits within 240ms. A saved receipt may
  settle by at most 4px. No looping, scroll effects, hidden copy or input delays.
- Reduced motion skips these effects including smooth scrolling. With scripts
  disabled keep the example, feature disclosures and install links usable.
  Check desktop and phone widths in both themes, keyboard operation, repeated
  actions and reduced motion before release. *(test: WS-18)*

Terms and architecture impact: none. Presentation only, using existing local
assets and fictional data. No change to service calls, storage or deployment.

WS-17 current credit and review copy (approved 2026-12-17): the website describes the site build's voucher-based credit top-up and does not imply that purchasing or directly adding credit packs is available before HA-50..58. The review illustrations follow CF-11: food rows do not repeat meal time or meal name, and saving locally does not imply that Health Connect is required. Illustrations remain fictional. Keep the current release route and native download fallback. Implemented on main; CI and visual acceptance pending.

WS-16 contextual mobile review (approved 2026-12-17): for catalog draft review, show a compact decision bar within each proposal, identified by its proposal source. On narrow or touch screens at least 760 CSS px tall, keep that proposal's own decision bar visible at the bottom while its evidence is being inspected; constrain it to the proposal, so another draft's actions cannot be mistaken for it. On shorter screens retain normal flow to preserve reading space. Controls remain keyboard-accessible, at least 44px on touch, and do not cover focused evidence. Approval eligibility, editing, deletion confirmation, authorization, native forms and server-confirmed outcomes do not change. Implemented with per-draft form labels, a contextual source line and tall-screen sticky bar. Browser fixture checks tall and short phone layouts and action labels; CI, multi-draft, keyboard and live visual acceptance remain pending.

WS-15 marketing demo parity (approved 2026-12-17): keep the interactive, fictional Day Chat demo aligned with NV-01, NV-03 and NV-12: show Menu, centered wordmark/day and an illustrative credits ring in the header; show Dashboard, Food log, Chat, Meal plan and Profile in that order below the composer, with Chat selected. The navigation and credits are illustrative, not working controls. Retain the demo's review, attachment, reset, keyboard and no-write behavior. Do not imply a live account or credit balance. Implemented in the public demo; static markup check passed. Browser, CI and live visual acceptance remain pending.


WS-07a polish approved 2026-12-12: successful operator form posts redirect with a fixed, route-scoped notice code (no cookie, script, user text or private data in the URL). Notices are informational, not audit evidence; a reload may display them again. Duplicate add redirects distinguish an existing product from a newly published one. Use icon-labelled approved/hidden/pending/rejected/source pills wherever those states occur, compact history table, and clear action priority. Draft deletion and group rejection use dedicated GET confirmation pages with explicit reason/confirmation on the existing POST endpoints; existing form contracts remain compatible. Account deletion retains its typed reference confirmation. Access refusal and catalog problems render a standalone centred card, not the authenticated shell; MCP and stats status responses remain unchanged. The one-current-nav assertion applies to console pages, not standalone problem cards. No external lookup is added; the 400ms production target and screenshot acceptance remain separate measurement tasks.

Approved admin slice: retain the current server-rendered catalog, review, reports and account-deletion routes, form contracts, access checks and MCP. Share the design tokens and locally bundled licensed font with the public site; preserve public-page content and release routes. Include Reports and Account deletions in the console navigation as existing operator tools. Use the existing confirmed Material Symbols assets where they match the specified roles. Measure the 400ms target and verify light/dark, narrow and desktop layouts before marking this slice Built. The React migration is not part of this slice.

Implementation note: server-rendered shell, shared tokens and locally served licensed assets, active navigation, review count, header, status bar, responsive tables and native CSS view transitions are implemented. The integration and browser fixtures cover the shell and retained catalog actions. WS-07a adds route-scoped operator notices and CSS pulse, availability/source/pending badges, a version history table, confirmation pages and standalone refusal/problem cards. Integration and browser fixture assertions are added; Backend/website regression CI passed; visual/contrast and production response-time acceptance remain pending. Do not mark the whole spec Built. Browser support for cross-document transitions is progressive (MDN @view-transition); unsupported browsers navigate normally.

- WS-01 **One release, on the home page.** The Install section is the only place for the
  current release: version, date, size, SHA-256, the Download button, and a short "What's new"
  from `latest.json` `notes` (at most 2000 characters, shown as plain text with line breaks;
  links are not made clickable). The Releases page is removed:
  - `/releases/` and `/releases/index.html` answer `301` to `/#install`, so older apps' notes
    links and outside links still land somewhere useful.
  - The release workflow stops publishing `releases.json`; `latest.json` stays (UP-01) and its
    `notes_url` becomes `https://ahaarly.com/#install`.
  - Header, footer, privacy page, 404 page, `sitemap.xml` and `llms.txt` drop the link.
  - The Download button's fallback when `latest.json` cannot be loaded is
    `/downloads/latest`, which the server answers with a `302` to the site's own APK for
    the active manifest's version (SU-03; the manifest's `apk_url` points at GitHub, SU-05a) (the API already reads it for UP-10). With no active manifest it answers `404`
    and the button shows "Download unavailable. Try again later." *(test: e2e for the
    redirect, the fallback, and no remaining `/releases/` links)*
- WS-02 **Moving between pages feels seamless, without a framework.** The site stays static
  with no build step (SU-01). Every page opts in to cross-document view transitions
  (`@view-transition { navigation: auto; }`), with the header and footer named so they stay in
  place while the content changes, and a short cross-fade for the rest. Internal links are
  prefetched on hover or touch with Speculation Rules. In-page links (How it works, Features,
  Install) scroll smoothly and update the address without a reload. `prefers-reduced-motion`
  turns the transitions off. A browser without either feature navigates normally. Check
  current browser support and the exact syntax when building; do not rely on memory. Why: the
  site has three content pages (home, privacy, terms), which need to work without
  JavaScript, be indexable and load fast; a client-side router or React would add a build step
  and a JavaScript dependency for little gain (WS-06). *(test: e2e that each page carries the
  opt-in and that navigation still works with JavaScript off)*
- WS-03 **One look across the site and `/admin`.** The `DESIGN.md` tokens move to one shared
  stylesheet, `site/assets/tokens.css`, used by `site/styles.css` and the admin stylesheet,
  so colours, type, spacing, radius and dark mode match exactly. DM Sans is served from
  `site/assets/fonts/` (it is under the SIL Open Font License; check the current licence and
  files when building), which removes the Google Fonts request from the site (SU-04) and lets
  `/admin` keep `style-src 'self'` and `font-src 'self'`. The admin header uses the site's
  header style with an "Admin" label and a link back to the site, and admin pages opt in to
  the same view transitions (WS-02); its layout, the header included, is WS-07's console
  shell. `/admin` stays server-rendered by the API, with no
  scripts, behind Cloudflare Access, and is never linked from public pages, listed in
  `sitemap.xml` or `llms.txt`, or indexed (`X-Robots-Tag: noindex` on every admin
  response). Why: one product should look like one product, but the operator console should
  not share code or scripts with the public site; a shared look gives the first without
  weakening the second. *(test: admin responses carry `noindex`; the admin stylesheet
  imports the shared tokens)*
- WS-04 **The site says what the app does today.** Every claim on the public pages traces to
  a Built requirement; Draft features (meal planner, spec 25; hosted AI credits, spec 24;
  Google Play, spec 23) are not advertised until they are Built. The refresh covers at least:
  - Hero and features: chat and photo logging, barcode scanning with the Ahaarly catalog
    and label photos, My Foods, drinks and the dashboard, the food log, health context, every
    Health Connect nutrient, review before saving, backup, self-update.
  - Privacy in short: what stays on the phone, what Ahaarly sends to Anthropic through its hosted service,
    what the Ahaarly server holds (account, profile, product sharing that can be turned off,
    diagnostics), and Health Connect, consistent with the privacy policy (RL-16).
  - Install: Android 14 or newer, download, allow the install, sign in with Google, view
    Credits or redeem a voucher to use hosted AI, connect Health Connect.
  - The phone mock-ups use invented foods and match the current app screens (spec 16 header,
    spec 7 review table).
  - The terms page (SU-02, PL-Q5) ships on its own, before the Play closed test (PL-28),
    not with the refresh; the refresh keeps its footer link (WS-Q3).
  *(test: e2e for the section anchors and the install steps' order)*
- WS-05 Keep SU-04: no cookies, no tracking beyond the Cloudflare Web Analytics beacon, which
  stays off the 404 page and is never added to `/admin`.

- WS-06 **Static public pages; one React app for the signed-in pages.** The public site
  (home, privacy, terms, 404) stays static as WS-02 describes. Pages behind a login, `/admin`
  now and a web version of the app at `/app` later, become one React and TypeScript
  application with its own build, kept in the repository and served by the API container
  under those paths. Check the current stable versions of React, TypeScript and the build
  tool on their official release pages when building, and pin them (no versions from
  memory). Rules for that application:
  - It uses the shared tokens and fonts from WS-03, so the public site and the signed-in
    pages look like one product, and moving between them uses the same transitions.
  - It loads only scripts served from Ahaarly's own origin: `script-src 'self'` with no
    inline scripts, no third-party scripts, no analytics. Dependencies are pinned and
    reviewed like the backend's.
  - It talks to JSON endpoints on the same origin. `/admin` endpoints keep every SC-11 rule
    (Cloudflare Access assertion, the email allowlist, same-origin `Origin` on writes, the
    audit log); MCP stays where it is (SC-24). `/app` endpoints use the app session (GA-03).
  - `/admin` moves to it with the first admin feature that needs real interaction (for
    example side-by-side draft diffs, or bulk review with live filtering). Until then the
    server-rendered admin only takes the shared look (WS-03). Nothing is rewritten for its
    own sake.
  - The web app at `/app` gets its own spec, with data sync between the phone and the web as
    its first open question. It is not part of the first Play release.

- WS-07 **The admin is an operator console in Ahaarly's colours.** `/admin` is a tool for
  working through data, so it has its own layout: a console shell. It does not reuse the public
  site's marketing header. Every colour is a `DESIGN.md` token from `site/assets/tokens.css`
  (WS-03). No colour value is written in the admin stylesheet except the derived band shades
  below. Everything here is plain CSS, so it holds for the server-rendered admin (no scripts)
  and carries over unchanged to the React app (WS-06).
  - **Browser tab branding (WS-07b, approved).** Every Ahaarly-rendered admin HTML document, including standalone access refusal and error pages, links to the public site's existing `/assets/ahaarly.svg` favicon with an absolute same-origin path. The loopback admin preview uses the same rendering. Verify the icon link, anonymous asset delivery and SVG media type *(test)*. External Cloudflare sign-in pages are outside this scope. Terms impact: none; branding only.
  - **Shell.** On a window 1024px or wider: a 256px sidebar on the left, and on the right a
    header band above the page content. A status bar runs across the foot. The window itself
    never scrolls: the content area scrolls on its own, so the sidebar, band and status bar stay
    put. The canvas is `background`. Panels sit on it with 12px gaps (16px between sidebar and
    content), and content is centred up to 1440px wide. On a narrower window the sidebar sits
    above the band and its navigation becomes one row that scrolls sideways.
  - **Sidebar.** A `surface` card with a 1px `border` and 12px radius. At the top: the Ahaarly
    mark (34px), "Ahaarly" in 16px semibold `ink`, and "Admin" below it in 11px `muted`; this
    block links to `/admin`. Then the navigation in four groups, each with a small `muted`
    label: **Catalog** (Overview, Product catalog, Review queue, Catalog demand, AI check
    settings), **Reports** (AI reply reports, AI learning), **Hosted AI** (Hosted AI overview,
    Hosted AI users, Vouchers, Hosted AI settings) and **Accounts** (Account deletions).
    Items show their icon. Full names are kept so that no two links share an accessible name. Group labels
    are not links and are hidden on narrow windows, where the navigation is one scrolling row.
    Items are at least 40px high,
    8px radius, 14px text. The current page has `aria-current="page"` and is filled with
    `primary` in `onPrimary` medium text, with its icon in `primaryTint`. Other items are `ink`,
    and on hover or focus take a `primaryTint` fill with `accent` text and icon. A pending-draft
    count, when above zero, is a small pill after "Review queue". The sidebar has no footer:
    it ends with the navigation, so the account actions live in the avatar menu (below).
  - **Header band.** A 16px-radius band with 24px horizontal padding, filled with a
    120-degree gradient between two deep shades of `primary`
    (`color-mix(in srgb, var(--primary) 60%, black)` to `color-mix(in srgb, var(--primary) 45%,
    black)`; check browser support when building), dark enough that the green title words
    below reach 4.5:1 and white text over 10:1.
    It carries decorative shapes drawn as CSS background gradients in Ahaarly's greens only: a
    ring in the dark-mode `accent` green near the bottom right, a soft `primaryTint` disc at
    low opacity near the top, a thin white ring at about 20% opacity, and a faint glow at the
    top left. The shapes never sit behind the text, are hidden from assistive technology, and
    the band is the same in light and dark (`primary` does not change between modes). In it:
    the page title in 26px semibold, tracking -0.015em, with its first word in `onPrimary` and
    the rest in the dark-mode `accent` green ("Product **catalog**", "Review **queue**"), and
    below it one line in `onPrimary` at 85% saying what the page is for (hidden on very narrow
    windows). On the right, the signed-in operator's avatar: their initials from the Cloudflare
    Access email in the profile-avatar style (`primaryTint` with `accent` initials), 36px, with
    a thin ring of the `accent` green. The avatar is a button that opens an account menu (a
    native disclosure, so it works without script; a click outside or Escape closes it). Its
    accessible name is "Account menu for" plus the full email. The menu is a `surface` card
    with a 1px `border`, 12px radius and a soft shadow, anchored under the avatar on the right,
    with two items at least 40px high, 14px text and the icons in `ink`: "Back to site" (to
    `/`, `arrow_back`) and "Sign out" (to Cloudflare Access's logout, `logout`), under a small
    heading with the signed-in email and drawn above all page content (UC-04). Hover and focus
    use the same `primaryTint` fill and `accent` text as the sidebar. The page's
    main action ("Add product") sits at the top right of the content, not in the band.
  - **Cards.** Content groups are `surface` cards with a 1px `border` and 12px radius, 20px
    padding, and a 14px semibold `ink` title. There are no shadows except that a linked tile
    gains a 3px inset `accent` underline on hover or focus.
  - **Review lists.** Queues of many small items (AI reply reports, account deletions) are
    a list of compact rows, not one tall card each. A row shows its key facts on one line:
    date, reason or subject, model or app, and a one-line preview. The row is a native
    disclosure; opening it shows the full text and the action form, so the review action,
    its field names and the CSRF/receipt flow are unchanged. Rows collapse to two columns on
    narrow windows. *(test: each reported item renders its form action and note field)*
  - **Two-column settings.** A short settings page puts its current status on the left and
    its change forms on the right, in two columns that stack below 760px. Field names,
    validation and POST targets are unchanged. Applies to AI check settings.
  - **Detail pages.** A detail page pairs related forms side by side (manual credit
    adjustment with AI access and daily cap), and puts short related tables side by side on
    windows 1100px and wider (credit lots with credit ledger). Each panel keeps its heading,
    form and table; nothing is removed. Layout only.
  - **Overview tiles.** Each metric (approved products, pending drafts, lookups by outcome,
    accounts) is a tile: a 36px square of 8px radius in `primaryTint` with the `accent` icon,
    then the label in 13px `body` and the value in 23px semibold `ink` with tabular figures.
    Tiles sit in a grid of one, two or three columns by width. A tile that leads somewhere is a
    link with the hover underline above.
  - **Tables.** The product list, the review queue and version history are compact tables of
    13px text. The head is a `primaryTint` band with a 1px `border` line under it, and labels
    are 10.5px bold uppercase with 0.06em letter-spacing in `accent`. Rows have 10px vertical
    padding, a 1px `border` line between them (none under the last), body cells in `body`,
    and a `surfaceSubtle` hover. Short values (barcodes, dates, counts, status) stay on one
    line. A table wider than its card scrolls sideways inside the card rather than wrapping
    words. The first column has 12px left padding.
  - **Detail lists.** Product details, nutrition and draft fields are label and value rows: a
    144px label column in 13px `muted`, the value in `ink`, and a 1px `border` line between
    rows. A changed field in a draft keeps its "Previously ..." line in `muted` and gets a
    `primaryTint` row background.
  - **Badges.** Status (approved, pending, rejected, hidden, source) is a pill: 999px radius,
    11.5px medium text, 1px by 8px padding, with a small icon. Tones: neutral
    (`surfaceRaised` with `muted`), good (`primaryTint` with `accent`), check
    (`warning` text on a 10% `warning` fill), bad (`danger` text on a 10% `danger` fill).
  - **Controls.** Buttons and fields are 36px high with an 8px radius and 13px text. Primary:
    `primary` fill with `onPrimary` medium text, darkened on hover; one per page section at
    most. Secondary: `surface` with a 1px `border` and `ink` text, taking a `primaryTint` fill
    and an `accent` border and text on hover. Text button: no container, `muted` text, with a
    `surfaceRaised` hover. Small: 30px high, 12.5px text, for row actions. Danger: `danger`
    fill, only for actions that cannot be undone (permanent delete, reject group), and always
    after a confirmation page. Disabled controls are at 45% opacity with a not-allowed cursor.
    Fields have a 1px `border`, `borderStrong` on hover, and on focus an `accent` border with a
    3px ring of `accent` at low opacity; placeholders are `muted`. The catalog search has a
    search icon inside the field. Pagination is a row of secondary buttons around "Page N".
  - **Tabs**, where a page has more than one panel: a row of 13px medium labels over a 1px
    `border` line. The current tab has a 2px `accent` underline and `accent` text; the others
    are `muted` and get a `borderStrong` underline on hover.
  - **Notices.** Empty, success and error messages are one line in 13px with the IC-05 status
    glyph: `muted` for empty and done, `danger` for errors, and `role="alert"` on an error.
    A refusal or problem page (not on the allowlist, a failed catalog action) is a single
    centred `surface` card, at most 448px wide, with the Ahaarly mark (52px), "Ahaarly Admin" in
    12px `muted`, a 20px semibold title, one sentence in `body`, and one full-width primary
    action.
  - **Status bar.** 34px high, `surface` with a 1px `border` line on top, 12px `muted` text:
    "Ahaarly Admin", a middle dot, and the API's running version in tabular figures.
  - **Type.** DM Sans 400, 500 and 600 from `site/assets/fonts/` (WS-03). Base text is 14px;
    barcodes, IDs and hashes use the monospace stack at 12px. Numbers in tables and tiles
    use tabular figures.
  - **Icons.** Material Symbols, outlined, weight 400, grade 0, fill 0, at 16 to 20px, taken
    unchanged by name as IC-01 requires for the app. They are listed by role in a manifest
    and served as one same-origin SVG sprite (no icon font, no CDN), so `img-src 'self'`
    still holds. The candidate symbols are checked against the Material Symbols catalogue
    when the manifest is written, and a name that does not exist is replaced there and here:
    Overview `dashboard`, Product catalog `inventory_2`, Review queue `fact_check`, Add
    product `add`, Search `search`, Back to site `arrow_back`, Sign out `logout`, approved
    `check_circle`, pending `schedule`, rejected `block`, hidden `visibility_off`, label photo
    source `photo_camera`, web page source `link`, lookups `barcode_scanner`, accounts
    `group`.
  - **Motion.** Hover and focus colour changes take 120ms. Page changes use the WS-02 view
    transitions, with the sidebar, band and status bar named so they stay put while the content
    cross-fades. After a save, approve or reject, the success message on the page it returns
    to pulses once in CSS (scale 1.0 to 1.02 and back, 200ms), so the result is noticed
    without JavaScript. `prefers-reduced-motion` turns off all three.
  - **Choices and response.** A row offers at most three direct actions, most used first and
    destructive last; anything rarer is on the product's own page. Pages and form posts
    answer within 400ms on the server; a slower action (an Open Food Facts lookup) returns
    at once with its pending state shown and finishes in the background.
  - **Accessibility.** Text meets 4.5:1 against its background in both modes, the band text
    included, and focus is always visible (the field ring, or a 2px `accent` outline on links
    and buttons). The sidebar is a `nav` labelled "Admin", and the band's title is the page's
    `h1`.
  *(test: the admin stylesheet uses only token variables apart from the band shades; every
  admin page renders the sidebar with exactly one `aria-current="page"` item; the icon
  sprite holds every manifest role)*

## AI learning in operator console (planned)

RSI-13..16 ([spec 33](33-ai-continuous-improvement.md)) adds AI learning nav, queue, issue counts, candidate detail/diff, evaluation, history and approve/reject/request-change/rollback controls in WS-07 shell. Reuse WS-07a feedback/status, operator authorization and CSRF. Approval binds immutable evaluated revision, not live prompt deployment; release/rollback via CL-18/RL. Show audit/reasons, exclude private evidence; test authorization, stale approvals, counts and accessibility. Separate from catalog drafts and Reports; not part of built admin slice.

RSI-21/26 ([spec 33](33-ai-continuous-improvement.md)): AI learning operator view includes measured harness baseline/optimized results, guard/fallback rates and experiment status, optional memory-provider benchmark and adoption decision, provenance/expiry/conflict state and disable/rollback controls as applicable. No raw execution or private memory content; use existing operator authorization/audit. Experiments never activate themselves.

## Cross-surface UX extensions (WS-08/09, 2026-12-12)

- WS-08 **Admin interaction polish (approved, planned).** Apply LK-20..25 (spec 30) to Overview, Product catalog, Review queue, product/version details, draft edit/recheck, approval/rejection and any later operator pages. Keep dense desktop table controls and the existing three-direct-action maximum (WS-07); use generously sized non-overlapping hit areas (at least 44 CSS px on touch/coarse-pointer layouts for important actions; keyboard-visible focus and labelled icons on all layouts). Put primary review/approve near the relevant evidence, retain rare/destructive options on detail/confirmation pages, and preserve required reasons, provenance, permissions and confirmations. Stable rows, pending indicators, filters, scroll/page position and user-entered values survive asynchronous work and errors wherever context still applies. Existing success notices may pulse once only after server-verified completion; no repeat pulse per render, no optimistic approval/reject/delete. Acknowledge within 400 ms (LK-24), including server-rendered form/navigation flows; measure user-visible response separately from existing WS-07 server budget. Preserve a functional native HTML/no-JS fallback and CSP, access controls, audit trail, POST/redirect/GET and CSRF safeguards. For modals if used, stage focus and restore it; never replace existing destructive confirmation pages merely for animation. Keep native scroll, short transitions, and reduced-motion fallback. Validate admin browser preview with fixture data, keyboard, mobile/coarse pointer, throttled server, error and successful commit.
- WS-09 **Public site interaction polish (approved design guardrails, planned; existing public redesign remains Draft).** Apply LK-20..25 to navigation, download/install CTA, demo, privacy/account-deletion and future pages without authorizing WS-01/02-public/04/05 release or WS-06 migration. Clear primary CTA by section, predictable nav, full labelled links and generous touch hit regions (44 CSS px for important touch actions), no nested controls; keep legal/help/account deletion discoverable. Provide immediate feedback for slow navigation or form submits, meaningful pending and server-confirmed success/failure, keep form input on error and do not label a download complete just because a link was clicked. Preserve native links/HTML, SEO, reduced motion and keyboard accessibility. Existing simple fades remain default; an optional masked reveal is limited to a nonessential hero/demo illustration, once, only if validated in preview and it never hides core text/CTA, affects layout or delays input. No animation in recurring navigation or legal/safety-critical flows; avoid forced scroll elasticity. Test narrow/wide, reduced motion, JS-disabled core flows, keyboard focus, network latency and error handling before implementing/releasing the public redesign.

### Button microinteractions on the web (WS-10, approved 2026-12-12; planned)

Apply LK-26..32 (spec 30) to the existing operator console, public site and later web experiences, without expanding WS-09's public redesign approval or WS-06 migration. Admin approve/reject/retire/delete, draft save, recheck, search and account operations retain server-confirmed pending/terminal outcomes, idempotency/authorization/audit/CSRF, existing reason/typed-reference/confirmation pages and native no-JS behavior. Keep repeat queue work quiet, preserve filter/page/form values, give disabled controls a visible reason and field-specific accessible errors (existing `aria-invalid` / `aria-describedby` patterns), and permit copy feedback for explicitly copied permitted barcode, draft/reference ID or public link without logging copied contents. A copy label resets in place; fallback to manual selection when clipboard API is unavailable, and never add sensitive clipboard affordances merely for polish. Public download/install/demo/account-deletion controls follow the same truthful feedback/disabled-reason contract; a clicked download link is not a completed download. Native form/link fallback is mandatory; no gesture-only confirmation, no new glass admin theme, no shake by default, no custom bouncy switches or animated navigation on routine actions. Optional translucent public demo imagery controls and meaningful origin-to-detail transition are prototype-only subject to LK-29/32, not a mandate. Preview/browser acceptance: keyboard, touch/coarse pointer, no-JS core flows, reduced motion, clipboard unavailable, delayed/failed posts, validation, stale revision, and truthful committed success.

### Borders and field outlines on the web (WS-11, Draft 2026-12-13; not built)

- WS-11 Apply LK-33..35 (spec 30) to the operator console and any public-site form, without
  widening the public redesign's Draft scope. Admin inputs, selects and textareas take a new
  `--field-border` variable at rest with the `fieldBorder` values (at least 3:1 against
  `--surface` and `--bg` in each theme); hover may use `--border-strong` only if it stays at
  least 3:1, and focus and invalid states keep `--accent` and `--danger`. Panels, cards,
  tables and the sidebar keep `--border`. Admin tables keep row lines only (`td`/`th`
  bottom borders, no vertical rules); fact lists and grouped panels use one line per edge
  and no nested borders. *(test: the admin stylesheet gives resting fields `--field-border`,
  and its light and dark values are at least 3:1 against the surface and page background)*
  Preview first in the admin fixture; Terms: no change (visual only).

### Spacing on the web (WS-12, Draft 2026-12-13; not built)

- WS-12 Apply LK-36..40 (spec 30) to the operator console and any public-site form, without
  widening the public redesign's Draft scope. The stylesheets gain `--space-2xs` 2px,
  `--space-xs` 4px, `--space-s` 8px, `--space-m` 12px, `--space-l` 16px, `--space-xl` 24px
  and `--space-2xl` 32px, and every `padding`, `margin` and `gap` reads them (the admin now
  mixes 6px, 10px and `8px 10px` paddings). Gaps inside a group are smaller than between
  groups (LK-37); each page has one content gutter (LK-38); panels and cards have equal
  padding on every side (LK-39); touch targets keep WS-09's 44px on coarse pointers with at
  least `--space-s` between adjacent ones, and a form's submit button stays reachable
  without extra space above it (LK-40). *(test: the admin stylesheet uses no literal px in
  `padding`, `margin` or `gap` outside the `--space-*` definitions)* Preview first in the
  admin fixture; Terms: no change (visual only).

## Not in scope

- Moving the public pages to React or another framework (WS-06).
- Building the React application or the web app now (WS-06 says when).
- Merging `/admin` into the public site's pages.
- Changing what the app downloads (`latest.json`, UP-01..UP-10) beyond `notes_url`.

### WS-08..10 incremental implementation

- Public deletion confirmation acknowledges the pending request immediately in its existing status and disabled action, resets after failure/success and does not claim deletion. Existing native sign-in and server confirmation behavior unchanged. Admin stale-draft approval shows an actionable linked reason; selects expose validation semantics; narrow/touch operator actions and public navigation have larger hit areas. HTTP and browser regression/preview assertions added; CI and real browser/production acceptance pending. Remaining WS-08..10 scope is planned; no public redesign approval change.

- WS-08/10 touch-target follow-up: native confirmation/filter labels, catalog and review table links, back/cancel links and disclosures meet the 44 CSS px narrow/coarse-pointer minimum while retaining dense desktop layout and native semantics. The authenticated browser fixture checks narrow confirmation labels, catalog links, back links, disclosure size/keyboard activation and desktop density. CI and real-device/browser acceptance pending; other interaction feedback remains planned.

- WS-08/10 async form feedback: the server-rendered admin shell loads one same-origin deferred script (CSP script-src 'self', no inline/third-party code). Native GET/POST and constraint validation remain authoritative, including submitter name/value and formaction; no fetch replacement or automatic retry. Explicit submissions show a reserved live status immediately, preserve input and button bounds, and guard repeat submissions during navigation. Success/error remain server-rendered; a restored pending page warns that the outcome is unknown and requires checking current state before a manual retry. Browser fixture covers delayed POST, duplicate activation, validation/correction, actual committed redirect and no-JS search. Production timing, transport-error reconciliation and broader visual acceptance remain pending.

- WS-10 clipboard slice: existing product/draft detail and review-group pages expose the visible catalog GTIN as selectable text with an explicit progressively enhanced Copy barcode button. Clipboard success is acknowledged only after writeText resolves, resets after 1.6 seconds, and keeps button geometry; denied or unavailable access gives a visible manual-selection fallback. No clipboard reads, automatic copying, identifier telemetry, sensitive references or additional queue-row actions. The same control also copies the one-time voucher code on the "Voucher created" page (UC-03, spec 37), labelled "Copy code"; account IDs stay without one. The authenticated browser fixture checks exact clipboard content, keyboard activation, denied/unavailable access, reset, narrow touch size and no-JS manual selection. CI and production visual acceptance pending.

- WS-09/10 public download feedback slice: native APK links on home and release pages show a short scoped “Download requested” acknowledgement, announce browser download-manager guidance, and reset without changing link geometry. Only valid first-party APK links acknowledge; release-list fallbacks and modified activations retain native behavior. No completion/progress claim, new fetch, or blocked retries. Browser regression tests use a synthetic attachment, keyboard activation, stable bounds, reset and no-JS fallback. CI and production browser acceptance pending; public redesign remains Draft.

- WS-08/10 uncertain POST recovery slice: mark the originating history entry with a boolean only, never form contents or identifiers. If a native submission restores the old document or reloads that marked entry, show an explicit unknown-outcome notice, a read-only section link in a new tab and require operator acknowledgement before any further POST from the restored page. Preserve in-document edits, keep native GET/POST and server validation/authorization/CSRF unchanged, and never automatically replay or claim success. Slow/offline pending feedback remains locked while the original request may be active. The browser fixture verifies restored history, blocked repeat submission, retained inputs, safe navigation and explicit unlock. Browsers may discard history state or form values on network-error navigation; no guarantee of recovering lost form data or proving commit is made. Real transport-failure and production/browser acceptance pending; CI pending.

WS-11/12 draft visual comparison: a loopback-only Playwright overlay on real public and authenticated admin HTML uses the shared theme, 16px gutter, proposed spacing tokens, horizontal table rules and resting field contrast. Baseline native HTML, routes, access controls, form handling and release content stay unchanged. Screenshots compare admin add/catalog and public home/privacy/Terms/deletion in narrow/wide, light/dark layouts. This is a scoped draft prototype (not full WS-01..05 content/route redesign or production token migration); CI/rendered review pending.

### WS-13 Public website and shared design refresh (Approved 2026-12-14)

Piyush approved one iteration to update the public website to reflect the implemented app and reuse applicable app design rules (WS-04, WS-08..12, LK-20..40). Update the home page mock to the current Day Chat header (menu, Ahaarly, Food log, My Foods), date/totals strip, single outlined composer with plus attachment chooser, microphone and up-arrow Send with text, review table, and truthful local-save/optional sync receipt. Demonstration data is fictional, never sends a message or writes to Health Connect; make review, cancellation, attachment explanation and reset keyboard-accessible and keep core information visible without JavaScript. Include barcode lookup/label reading, saved foods, manual food and drink logging, dashboard/steps with permission, dictation, optional Drive and own-key AI, Google sign-in before AI setup, costs and review limitations. Do not advertise debug-only label insights or unapproved Terms/hosted features. Preserve existing privacy/Terms content, legal routes, account-deletion contracts, first-party APK links and fallback, manifest/release history, static SEO and analytics boundaries. WS-01 release consolidation and WS-06 migration are not authorized by this visual/content refresh. For public and admin use shared 2/4/8/12/16/24/32 spacing tokens, 16px minimum single outer gutter, equal panel padding, quiet horizontal table dividers, resting editable field borders >=3:1 in both themes, distinct focus/error colors, opaque controls and >=44 CSS px important touch targets on narrow/coarse layouts. Larger marketing sections may use responsive multiples of tokens; retain compact desktop admin controls. Native forms, no-JS links, security and server-confirmed feedback remain authoritative. Test real pages at desktop/mobile, light/dark, keyboard, reduced motion, no-JS, manifest failure, demo isolation, existing admin and deletion journeys. Preview screenshot evidence and physical/live acceptance are separate. Terms: no substantive change.

Implementation note (WS-13): site/index.html now shows the current app header, plus attachment disclosure, typed composer, review/save/Discard/Reset, sample Dashboard/My Foods, and local-first product/feature/installation/privacy summaries. The demo operates in page memory only. Shared website/admin tokens and field outlines, native focus, reduced motion, no-JS nav, readable tables and responsive grouping applied to real styles. Legal sections, Google deletion verification, release URLs and fallback remain unchanged; footer navigation is extended. llms.txt and DESIGN.md aligned. The public screenshot suite now checks the production CSS on real pages; admin adds contrast checks on its real add form. Scope excludes new backend/auth contracts, deployment, social-card raster regeneration and full release/SPA changes. CI/live visual acceptance pending.

- WS-08 review queue context slice: validated search, source, action and page are propagated through native group, add/edit, confirmation, bulk and individual POST/redirect/GET paths; contextual errors link back to the queue, and draft form validation retains entered values and context. No arbitrary return URL, script-required navigation, changed authorization/CSRF or optimistic mutation. HTTP and browser regressions added; CI and live acceptance pending. Exact scroll restoration across new documents and recovery of lost browser form state remain separate.

- WS-08 confirmation recovery: invalid destructive confirmation retains the entered reason with confirmation reset, a 400 response and the same validated queue context. Uncertain POST recovery links to the filtered read-only queue on its first page (records may shift after commit). No automatic retry or proof of outcome is inferred. No-JS navigation and recovery regressions added.

### WS-08/10 server receipts (implementation slice)

Shared admin POST/redirect/GET feedback uses a random, bounded, five-minute, actor- and exact-destination-bound, atomically consumed process-local receipt issued only after the handler confirms a committed action or explicit no-change result. Raw notice query codes cannot render success. Loss on restart/eviction is safe (no success assertion); no schema, authorization or mutation changes. Browser history removes the consumed token and restored BFCache documents remove the stale notice. Native GET and POST remain functional without script. HTTP, receipt unit and browser tests added; CI/live acceptance pending.

WS-08 queue continuity follow-up: tab-local state holds one bounded list of visible public row IDs (original, following, preceding), geometry and a hash of the canonical filter/page context, expiring after 30 minutes and consumed on return. Restore row and keyboard focus, main and horizontal scroll, then nearest surviving row or search field. A sticky committed notice remains visible on scrolled return. Explicit filter changes clear the position; native browser Back and no-script navigation remain usable. Browser fixture covers scrolled return, removed-row fallback, empty queue and receipt reload. CI and physical browser acceptance pending.

WS-08/10 / LK-24/25 admin interaction regression slice: authenticated loopback browser fixture measures eight scoped native DOM activation-to-next-animation-frame samples for approval (update/add), draft revision, invalid and valid rejection, bulk approval and bulk transport interruption before forwarding/after server commit. 400 ms is the acknowledgement budget, not a completion SLA or physical-paint measurement. Real fixture POSTs are held until pending status is observable, check form values/selection, geometry, live status, duplicate guard and absence of optimistic success. Server validation and committed receipts remain authoritative. The lost-after fixture forwards the actual POST without following its redirect then aborts Chromium delivery; native history recovery must show the existing uncertain banner, block manual retry until acknowledged, and reconcile via a separate read-only queue request preserving validated filters. No replay, production mutation, authorization, CSRF or receipt contract change. CI uploads a JSON timing artifact; CI and live browser/device acceptance pending. Browser-managed restoration of arbitrary unsaved form values after an error document is not guaranteed by this slice.


### WS-14 Admin operations modernisation (Approved 2026-12-15)

Use a compact neutral operations shell in both system themes, keeping Ahaarly green for active navigation, actions and semantic states. Preserve server-rendered native forms, responsive table scrolling, 44px touch targets, keyboard focus, reduced motion, authorization, receipt and 400ms acknowledgement contracts. The five approved slices are (a) shared shell/design system; (b) review queue and catalog; (c) product review details and editor; (d) overview and catalog demand; (e) learning, reports, deletions and cross-page audit. Do not enable production learning.

WS-14a and initial WS-14b implementation: neutral compact header, narrower desktop sidebar with tinted active destination, restrained table headers, flush table edges and compact shared filters; review name and brand on separate lines, wrapping long product names, compact provisional nutrition metadata without suppressing uncertainty, explicit manual-review eligibility, actual visible page group count, and bulk actions only where operator drafts exist. No change to eligibility rules or POST contracts; retain barcode links and validated queue context. Counts refer to visible product groups, not total pending drafts. Existing catalog adopts shared styling; deeper catalog-specific UX and remaining slices are planned. Authenticated admin browser fixture captures desktop light/dark and narrow dark review queue and asserts geometry. CI and live visual acceptance pending.

WS-14b implementation (2026-12-15): catalog groups product and brand, retains status, barcode, pack, energy, source, version and timestamp, adds page count and reset. Queue toolbar above rows shows selected/eligible counts, clear selection and approval disabled for zero selections with JS; native POST fallback and server eligibility remain unchanged. No automatic approval or select-all. Pending feedback stays in toolbar; uncertainty and duplicate guard unchanged. Compact nutrition metadata retains missing-check warnings. Browser fixture checks count, clear, enablement and transport and captures real screens. CI/live visual acceptance pending. Sorting and new nutrition claims not introduced.

WS-14c implementation (2026-12-15): product editor uses clearly labelled identity, nutrition, source, preview and applicable audit-reason sections with a contextual save/cancel action bar. Draft review uses a stable current-version baseline column and a vertical proposal stack, with a single column for new products or narrow screens. Changed fields are explicitly labelled, counted, listed first and retain previous values; unchanged fields and all nutrition evidence remain available. Review actions remain scoped to their own proposal, with desktop sticky action bars only on sufficiently wide/tall fine-pointer displays and normal-flow actions on narrow or touch screens. Live native-submit feedback belongs to the action bar; no mutation, approval eligibility, version, validation, destructive confirmation, nutrition evidence or recovery contract changes. Browser regression covers comparison geometry, changed-first order, action placement and light/dark/narrow previews. CI/live visual acceptance pending.

WS-14d implementation (2026-12-15): overview prioritises catalog, pending review and lookup misses; source shortcuts, outcome metrics and account admission are grouped into clear sections. Demand shows ranked unresolved barcodes, status counts and validated read-only status filters with native links, global rank preserved within the unresolved list, top 100 per filter, and evidence-specific sourcing/review/retired actions. Retired status wins over pending if both apply, matching prior behavior. The durable UTC window, dropped counts and anonymous event semantics remain explicit; no new personal data or tracking, no changes to ranking persistence, account admission or publishing. Browser previews include demand light/dark/phone; HTTP regression covers filters and existing evidence links. CI/live visual acceptance pending.

WS-14e implementation (2026-12-15): learning queue emphasises inactive proposals, candidate count and regression monitoring, makes evidence tables independently horizontally scrollable and clearly separates unavailable approval from permitted review decisions. Default unconfigured state has no actions. Reports group reason, technical metadata, encoded reply and review note; no new severity classification or reporter identity. Account deletion separates verified reference metadata and irreversible confirmation action, with no change to exact-reference confirmation or completion semantics. Shared browser audit covers all seven top-level destinations, both themes and 1320/393/320px widths, current navigation, neutral headers and touch targets. Operations screenshots use the real default-disabled/empty fixture; populated learning and report states have HTTP assertions. No production learning activation, permission, storage, retention or mutation changes. WS-14a–e implemented; full CI and live visual acceptance pending.

WS-14 visual acceptance follow-up (2026-12-15): downloaded the item-5 authenticated browser artifact and inspected real desktop and narrow captures. Selected queue controls were offscreen after scrolling; the narrow navigation strip hid the current destination and the long build identifier wrapped. Keep the bulk bar sticky on desktop, offset below the measured receipt, and keep restored focus below both; reveal the current nav destination horizontally on load/resize without changing focus or document scroll. Single-line footer with full build identifier retained in its title. Narrow/touch bulk bar stays in normal flow. Add regression assertions for scrolled selected controls, active nav visibility and footer. Original captured eight DOM feedback samples met the 400ms budget (1.6–11.6ms); these are fixture next-frame observations, not live network timings. Production authenticated visual review and populated operations visual states remain pending; no new production mutations or activation. Follow-up CI pending.

### WS-14f Review workbench: two panes, actions in the header (Approved 2026-12-20; built 2026-12-20, CI and live visual acceptance pending)

Asked for by the operator, who reviews many products a day: the draft detail page was one long
vertical stack (values, nutrition assessment, rule checks, AI check, then the actions at the
bottom of every draft), so each product took a lot of scrolling. This slice changes layout and
navigation only. Eligibility rules, POST routes and their fields, the stale-revision rule, the
400ms receipts, audit entries and Cloudflare Access gating (SC-11, SC-12, WS-14c) do not change.
Terms impact: none. Architecture impact: none (rendering only, ARCH-01).

- WS-14f-1 **Two panes at 1200px and wider.** The page is a workbench that fills the viewport
  under the shell header; the page itself does not scroll. The **data pane** (left, about 55%) and
  the **assessment pane** (right, about 45%) scroll independently. Below 1200px it is one
  column in this order: action strip, Check with AI, assessment, data. Keyboard focus order
  follows the visual order in both layouts. *(test: browser fixture at 1440x900 and 390 wide)*
- WS-14f-2 **Sticky action strip.** A strip stays at the top of the workbench with the barcode,
  product name, brand, pack size, source chip, a **New product** chip when there is no current
  approved version (this replaces the "No current approved version for comparison"
  paragraph), the draft count, **Previous** and **Next** product (inside the validated
  filtered queue context, as today) and, at the right, **Approve**, **Edit before approving**
  and **Delete draft** for the selected draft. They post to the same routes as today and
  keep their confirmations and eligibility (an action that is not allowed stays absent or
  disabled with its reason). **Reject all drafts for this barcode** moves into a native
  `<details>` overflow menu in the strip, keeping its reason prompt. The per-draft action
  bars at the bottom are removed. *(test: the actions are in the viewport at every scroll
  position of both panes)*
- WS-14f-3 **Drafts are tabs.** With more than one pending draft for the barcode, a tab strip
  under the action strip replaces the vertical stack. Each tab shows the submitter kind
  (Android, MCP, operator), the time and the AI state (not checked, n flags, stale, failed).
  The selected draft comes from a `draft` query parameter (kept with the queue context) and
  defaults to the latest submission; it is server-rendered, so no JavaScript is needed. Choosing
  a tab changes nothing in the data. The current approved version stays the comparison baseline
  (WS-14c). *(test)*
- WS-14f-4 **Data pane.** Product fields sit in a compact two-column grid: name, brand, pack,
  per-100 basis, FSSAI licence, source, source link (SC-01, AV-23) and the barcode-match
  mark. Nutrients are one dense table with the columns Nutrient, Draft, Current and, after a
  check, **Cited** (the AI-found value, AV-13); rows are about 32px (read-only rows are not
  touch targets). Changed fields are first and labelled, and every unchanged field stays
  visible (WS-14c). *(test: all fields present; changed first)*
- WS-14f-5 **Assessment pane, in this order.**
  1. **Check with AI** pinned at the top: the button (or **Check again**), checks left today,
     the one-line result (n flags, n suggestions, model, cost) and, below it, the flags, the
     suggestions with their checkboxes, **Save as source link** (AV-23), **Same product,
     checked by me** (AV-15) and **Apply selected** (AV-13). With no key it is the
     disabled button and the settings link (AV-06).
  2. **Rule checks**: one line, "No problems found", when clean; the list when not.
  3. **Nutrition assessment**: concerns and strengths as compact chips with the per-100
     value and limit, the "Incomplete, excluded or suppressed checks" disclosure kept, and
     the single experimental-composition line last (WS-14c wording unchanged; claims are
     still not evaluated).
- WS-14f-6 **Move on after a decision.** After **Approve**, **Delete draft** or **Reject all**,
  when no pending draft is left for the barcode the page goes to the next product in the
  filtered queue (the next barcode after this one in the validated context) and shows the
  action receipt there; with no next product it returns to the queue with the receipt.
  When other drafts for the barcode are still pending it stays and selects the next tab.
  **Edit**, **Apply selected** and **Check with AI** stay on the same page and draft.
  *(test: advance, last-item and remaining-draft cases)*
- WS-14f-7 **Keyboard, enhancement only.** `n` opens the next unchecked product (AV-06), `j` and `k`
  move to the next and previous product in the queue, and `c` runs the check on the selected
  draft (the same form, so the daily limit AV-17 and one-at-a-time rule AV-18 still apply).
  There is no key for Approve, Edit or Delete. Keys are ignored while focus is in a field,
  select or editable text and with any modifier. A one-line hint sits in the strip. The page
  works fully without JavaScript. *(test)*
- WS-14f-8 **Unchanged.** Light and dark themes, tokens, reduced motion, 44px touch targets for
  controls, keyboard focus and the 400ms acknowledgement contract apply as in WS-14. The
  queue list page (SC-12a) is not part of this slice.
