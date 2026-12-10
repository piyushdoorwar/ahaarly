# 29 Site refresh

Status: Draft 2026-12-10, not built. WS-Q1 is answered (WS-06). Open points are WS-Q2 and
WS-Q3 in
[open-questions.md](open-questions.md). Where it overlaps
[12 Site and updates](12-site-and-updates.md) (SU-01..SU-03, SU-05), this spec governs once
approved.

The public site at `https://ahaarly.piyushdoorwar.com/` no longer describes the app, keeps a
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

- WS-01 **One release, on the home page.** The Install section is the only place for the
  current release: version, date, size, SHA-256, the Download button, and a short "What's new"
  from `latest.json` `notes` (at most 2000 characters, shown as plain text with line breaks;
  links are not made clickable). The Releases page is removed:
  - `/releases/` and `/releases/index.html` answer `301` to `/#install`, so older apps' notes
    links and outside links still land somewhere useful.
  - The release workflow stops publishing `releases.json`; `latest.json` stays (UP-01) and its
    `notes_url` becomes `https://ahaarly.piyushdoorwar.com/#install`.
  - Header, footer, privacy page, 404 page, `sitemap.xml` and `llms.txt` drop the link.
  - The Download button's fallback when `latest.json` cannot be loaded is
    `/downloads/latest`, which the server answers with a `302` to the APK in the active
    manifest (the API already reads it for UP-10). With no active manifest it answers `404`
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
  the same view transitions (WS-02). `/admin` stays server-rendered by the API, with no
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
  - Privacy in short: what stays on the phone, what goes to Anthropic with the user's key,
    what the Ahaarly server holds (account, profile, product sharing that can be turned off,
    diagnostics), and Health Connect, consistent with the privacy policy (RL-16).
  - Install: Android 14 or newer, download, allow the install, sign in with Google, add an
    Anthropic key, connect Health Connect.
  - The phone mock-ups use invented foods and match the current app screens (spec 16 header,
    spec 7 review table).
  - The terms page (SU-02, PL-Q5) is added with the refresh or tracked separately (WS-Q3).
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

## Not in scope

- Moving the public pages to React or another framework (WS-06).
- Building the React application or the web app now (WS-06 says when).
- Merging `/admin` into the public site's pages.
- Changing what the app downloads (`latest.json`, UP-01..UP-10) beyond `notes_url`.
