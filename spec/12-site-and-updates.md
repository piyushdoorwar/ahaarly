# 12 Site and in-app updates

Status: Approved (SU-02 terms page and links implemented; TM-01..TM-05 Terms contents and release guard implemented, CI and live publication pending; lawyer review before open testing, M10c; PL-28)

Since 2026-12-19 Ahaarly is installed and updated through Google Play (UP-12..UP-14). The
signed APK stays on GitHub Releases only; the website offers no APK (UP-14 6). The history
below describes the earlier site distribution.

Earlier: Ahaarly was distributed from its own site. The site served the
latest signed APK from its own `/downloads/` path (PB-09), and the app checked the site for
newer versions and could update itself. While the repo is public (RL-18) and until the Play
release, the in-app update downloads the APK from the GitHub release instead of the site
(SU-05a).

## Site

- SU-01 Static site in `site/` (plain HTML, CSS, JS; no build step), served by the
  Ahaarly backend container through Cloudflare at `https://ahaarly.com/`
  (PB-06, PB-08), in the house style of my other product
  sites: DM Sans, light by default with dark tokens under `prefers-color-scheme`, Ahaarly
  green accent (DESIGN.md colours).
- SU-02 Pages, at the level of my other product sites (yamlet, dockyard). [29 Site
  refresh](29-site-refresh.md) (Draft) proposes removing the Releases page and refreshing
  this content (WS-01..WS-04):
  - Home: hero with the Download button (version, size, date from SU-03) and a phone
    mock-up of a day's chat drawn in HTML/CSS (invented foods, no screenshots); how it works
    in three steps; the review table before Health Connect, as a second mock-up; features
    (every nutrient Health Connect accepts, photos, my foods memory, daily summaries,
    backup, self-update); privacy in short; install steps with the APK's SHA-256; a closing
    call to action.
  - Releases (`/releases/`): every release from `releases.json` (SU-05) with version, date,
    pre-release badge and release notes. The latest release has the first-party APK
    download. Public pages and release notes leave out links to the GitHub repository.
    Keep public navigation on the website, with install help on the home page.
  - Privacy policy (`/privacy/`, the RL-16 text).
  - Terms of service (`/terms/`, PL-Q5): who may use Ahaarly (18 or older), that nutrition
    figures are estimates and not medical, dietary or treatment advice, that users bring
    and pay for their own Anthropic key, acceptable use of the shared catalog (SC-07),
    account deletion (GA-L1..GA-L5), the label insights limits (spec 34 LI-22:
    experimental, not from FSSAI, can be wrong, missing data means missing labels), and
    the law that governs the terms; full contents in TM-01..TM-05. Linked from the
    footer of every page, the sign-in screen (GA-05) and Settings. Live before the Play
    closed test (M10, PL-28); a lawyer reviews the Terms and Privacy Policy before open testing
    (M10c).
  - The footers of Home, Releases, Privacy and Terms link with their logos (named for screen
    readers) to Ahaarly on Instagram (`https://www.instagram.com/ahaarly/`), LinkedIn
    (`https://www.linkedin.com/company/ahaarly/`), YouTube
    (`https://www.youtube.com/@ahaarly`) and X (`https://x.com/ahaarly`). Plain links only:
    no embeds, follow widgets or third-party scripts (SU-04).
  - 404 (self-contained, works at any base path).
  - `robots.txt`, `sitemap.xml`, `llms.txt` (plain-text summary for language models),
    Open Graph and Twitter meta with a 1200x630 social card (`assets/social-card.svg`,
    rendered once to `social-card.png`, pinned in the public guard, RL-10).
- SU-03 The website's install buttons open the Google Play listing and no page links an
  APK (UP-14 6, 2026-12-19). The site no longer reads `latest.json` in the browser.
  *(test: no `/downloads/` or `.apk` link on the home or Releases page)*
- SU-04 The site sets no cookies and collects nothing about visitors beyond Cloudflare Web
  Analytics: the cookieless beacon (`static.cloudflareinsights.com`) on every page except
  the 404, which counts page views, referrers, country and browser in aggregate, with no
  fingerprinting and no cross-site tracking. No other analytics or third-party scripts.
  Google Fonts CSS and the beacon are the only external requests, except Google Identity
  Services on the account deletion page (GA-L4); that page creates no Ahaarly session or cookie. First-party app
  diagnostics and usage follow [spec 21](21-observability.md) (`RL-16`), including the
  separate global server-side account-count disclosure (OB-L1).

## Release manifest

- SU-05 `site/latest.json` and `site/releases.json` are generated at deploy time by
  `.github/scripts/generate_site_releases.py` from the GitHub Releases API (they are not
  committed; the repo holds placeholders). The newest non-draft release with a signed APK
  wins, pre-releases included. The notes URL is on Ahaarly’s domain; the APK URL follows
  SU-05a. Keep the public release descriptions and strip GitHub repository links and
  generated repository metadata before publishing either manifest; `apk_url` is the only
  GitHub link. *(test)*
- SU-05a `apk_url` is the GitHub release asset,
  `https://github.com/piyushdoorwar/ahaarly/releases/download/v<version>/ahaarly-<version>.apk`.
  Why: the site's APK path is slow from India on Cloudflare's free plan, and GitHub's
  release CDN is fast; the APK's size and SHA-256 in the manifest still gate the install
  (UP-04), so the host adds no trust. The generator checks the asset's URL matches that
  form, and still verifies the asset and publishes the same file to `/downloads/` for the
  website. Applies from the first release tagged after this change; already installed
  apps accept the URL because UP-08 allows GitHub. Revisit before the Play release.
  *(test)*

```json
{
  "schema": 1,
  "version": "0.0.2",
  "tag": "v0.0.2",
  "published_at": "2026-12-08T10:00:00Z",
  "apk_url": "https://github.com/piyushdoorwar/ahaarly/releases/download/v0.0.2/ahaarly-0.0.2.apk",
  "apk_sha256": "<64 hex>",
  "apk_size": 1254439,
  "notes_url": "https://ahaarly.com/releases/",
  "notes": "Release notes markdown, at most 2000 characters"
}
```

- SU-06 The Release workflow publishes the website and the verified APK after the
  Android build is published and the API passes readiness checks (RL-05a, PB-09).
- SU-07 The public hostname routes through Cloudflare Tunnel to the Ahaarly server
  (PB-08, PB-09).
- SU-08 Serve versioned signed APKs as attachments with their exact length, an ETag,
  byte-range support and `Cache-Control: public, max-age=31536000, immutable, no-transform`.
  Do not cache failed download responses. Cloudflare has an explicit cache rule limited
  to GET/HEAD on `ahaarly.com/downloads/ahaarly-*.apk`, respecting origin
  edge and browser TTL; manifests, API and admin paths are excluded. Verify full-file
  SHA-256, HTTP 206 byte ranges and warm-cache throughput of the site copy with
  `scripts/check_apk_download.sh`. Cache hits are not guaranteed across all edge locations.
  *(test)*

## In-app update check

- UP-01 **Removed by UP-12 (2026-12-19); kept for history.** The app fetches `https://ahaarly.com/latest.json` at most once every
  24 hours, on app start, in the foreground, and on demand from Settings > About ("Check
  for updates"). Plain HTTPS GET with `User-Agent: Ahaarly/<version>`; no identifiers, no
  cookies. Failures are silent except on the manual check. *(test: due-check policy)*
- UP-02 **Removed by UP-12 (2026-12-19); kept for history.** Versions compare as `MAJOR.MINOR.PATCH` integers; a `-dev` build never prompts.
  *(test: comparison incl. 0.0.9 < 0.0.10, malformed input ignored)*
- UP-03 **Removed by UP-12 (2026-12-19); kept for history.** When a newer version exists, a quiet banner appears at the top of the main screen:
  "Ahaarly 0.0.2 is available" with **Update** and **Later**. Later hides the banner for that
  version (a newer one shows it again). Settings > About always shows the status.
  *(test: dismissal rule)*
- UP-04 **Removed by UP-12 (2026-12-19); kept for history.** Update downloads the APK inside the app (to app cache, progress shown), checks its
  size and SHA-256 against `latest.json`, and hands it to the system installer
  (`PackageInstaller` session). Android then asks me to confirm; it refuses any APK not
  signed with the same key as the installed app, so a tampered download cannot install.
  A hash mismatch deletes the file and shows "Download was corrupted, try again".
- UP-04a **Removed by UP-12 (2026-12-19); kept for history.** The installer's result comes back to the banner. Cancelled at the Android prompt:
  "Update cancelled" with **Retry**. Refused because the signature differs: "This update
  is signed with a different key and cannot be installed over this app" (no retry; it
  would fail again). Any other failure: "Couldn't install the update" with **Retry**.
  The banner never stays on "Confirm the update" after the prompt is gone.
  *(test: status code to message mapping)*
- UP-05 **Removed by UP-12 (2026-12-19); kept for history.** This needs `REQUEST_INSTALL_PACKAGES`. The first time, Android sends me to "Install
  unknown apps" for Ahaarly; the app explains this in one line before opening that screen.
- UP-06 **Removed by UP-12 (2026-12-19); kept for history.** Downloaded APKs are deleted after install, on failure, and on the next start.
- UP-07 **Removed by UP-12 (2026-12-19); kept for history.** Settings > About has a "Check for updates automatically" switch (default on). Until
  the Settings screen exists (M2), the check is always on and the manual check is absent.
- UP-08 **Removed by UP-12 (2026-12-19); kept for history.** Only `https://` URLs on `ahaarly.com` (manifest and, for
  APK files under `/downloads/`, first-party APK download) and
  `github.com` / `objects.githubusercontent.com` / `release-assets.githubusercontent.com`
  (APK, including redirects) are fetched; anything else is refused. *(test: URL allow-list)*

## Check for updates in Settings

- UP-03a **Removed by UP-12 (2026-12-19); kept for history.** In Settings > About, one **Version** row shows the installed version with the
  update status beneath it and a trailing refresh icon that runs **Check for updates**.
  During a manual check the icon becomes a progress indicator and the status reads
  “Checking for updates…”. When a newer version is available, show its version and a
  full-width primary **Download and install** action below the row. The
  automatic-check switch row and the source code link follow.
- UP-03b **Removed by UP-12 (2026-12-19); kept for history.** The Settings action uses the same in-app download, verification, and Android
  installer flow as **Update** in the chat banner. **Later** dismisses the chat banner
  for that version and keeps the install action available in Settings > About.
- UP-04b **Removed by UP-12 (2026-12-19); kept for history.** Both entry points show the same update state. While the APK downloads, show
  progress, then show the next action Android requires. If install permission is needed,
  show **Allow installs** and continue after I grant it and return to Ahaarly. A cancelled
  or recoverably failed update has a **Retry** action where it was started. Allow a
  single download and install attempt at a time.
- **Removed by UP-12 (2026-12-19); kept for history.** Verify the flow from an older signed release on a phone. Check for updates in
  Settings > About, choose **Download and install**, confirm in Android, and check
  that Ahaarly reopens on the newer version with its existing data. Repeat with the
  chat banner dismissed. Check that **Update** still works from the banner, and verify
  recovery after a cancelled install and the first-use permission flow.

- UP-10 The release workflow publishes the optional `AHAARLY_MIN_SUPPORTED_VERSION`
  repository variable as `latest.json`'s `min_supported`. The minimum must be a release
  version no higher than the APK shipped with that manifest. The API reads the active
  manifest to apply the same minimum to sign-in, account refresh, profile sync,
  catalog, hosted AI (`/api/ai`), credits and AI report requests. Because v0.18.2 and older
  send no version on the AI, credits and report routes, a request with no version on those
  three routes is not refused (RL-24); a version below the minimum still is. Without a minimum, existing clients continue as before. Android sends its
  release version in `X-Ahaarly-Version`. For older app builds that only send
  `User-Agent: Ahaarly/<version>`, compare that version. A version below the minimum
  or a request without a recognizable version receives `426 Upgrade Required` with
  `error: "update_required"` and `min_supported`. The default local build
  (`0.0.0-dev`) can use the API for development. Sign-out, health checks, manifests,
  and downloads stay accessible.
  An API `426` shows **Update required** in place of sign-in or online barcode
  lookup, and beside the locally editable profile while sync is paused. The app no longer
  reads `latest.json` itself (UP-12): the `426` is the only trigger. In the `play` flavor
  the notice runs Play's immediate update, or opens the Play listing when Play cannot
  offer one (UP-13); in the `site` flavor it opens `https://ahaarly.com/` where the
  download is. No flavor installs an APK from inside the app.
  Cached sessions stay signed in and queued profile edits stay on the device until they
  can sync. Local barcode matches, chat with Claude, the food log, Health Connect, and
  backups keep working for signed-in users. *(test)*

## Play build

- UP-09 Two product flavors in one `distribution` dimension, with the same application ID
  and the same `versionCode` and `versionName` for a release tag: `site` (the APK on the
  site, with no updater and no `REQUEST_INSTALL_PACKAGES`, UP-12) and `play` (the AAB for Google
  Play, without the GitHub updater, its Settings section, or that permission, since Play
  updates apps itself; it prompts through Play's own in-app update, UP-13). Both are signed with the same app signing key (RL-14), so either can
  update the other. *(test: neither flavor's merged manifest has `REQUEST_INSTALL_PACKAGES`
  or an install-result receiver)*

- UP-12 **The in-app GitHub download is removed (operator 2026-12-19). Implemented
  2026-12-19; CI and device acceptance pending.** Play updates the
  app (UP-13). The `site` flavor no longer checks `latest.json`, downloads an APK or installs
  one. Scope of the change:
  1. Remove the update banner, **Check for updates** and the automatic-check switch in
     Settings > About, the update download and install flow, the install-result receiver,
     `REQUEST_INSTALL_PACKAGES`, the update-manifest and APK-URL parsing (UP-01..UP-08 above)
     and their tests and preview fixtures. Settings > About keeps the Version row.
  2. The server version gate stays (UP-10): an API `426` shows **Update required**. It opens
     Google Play in the `play` flavor and `https://ahaarly.com/` in the `site` flavor. The
     app no longer reads the manifest minimum.
  3. The release workflow keeps publishing `latest.json` and the APK asset: installed
     v0.22.x site builds still read them to reach this release, the backend reads the
     manifest for `min_supported` (UP-10), and the Releases page lists the APK. The home
     page's Download buttons open Google Play (UP-14 6, UP-Q1 answered 2026-12-19).
  4. Update the Privacy Policy (the daily version-file check goes away), the specs, the
     telemetry notes and the architecture diagrams (ARCH-01: the GitHub download path
     leaves the update data flow) in the same change. The Terms already name Google; they
     gain Google Play (UP-13).
  *(test: no flavor's merged manifest has `REQUEST_INSTALL_PACKAGES`; no updater class,
  manifest parser or APK installer remains in either flavor; the `426` notice opens the right
  place per flavor.)*

- UP-13 **Decided 2026-12-19, implemented with UP-12 (CI and device acceptance pending); items
  2, 3 and 5 are replaced by UP-14: the `play` flavor offers the update
  inside the app through Google Play's In-App Updates API.** I installed from Play, saw no
  update option, and the update arrives only when I open the Play Store. The `play` flavor
  asks Play whether a newer version exists and, if so, lets me update without leaving Ahaarly.
  The `site` flavor has no in-app update (UP-12).
  1. **Where.** The `play` flavor only, through the Play `AppUpdateManager` (the library is a
     `playImplementation` dependency, so the `site` APK carries none of it). It sends nothing
     to Ahaarly or `ahaarly.com`; Google Play on the phone decides whether an update is
     available. A build not installed by Play (a debug build, a sideload, a phone without Play)
     reports no update and shows nothing.
  2. **When.** On app start in the foreground, at most once every 24 hours (kept in DataStore), and on demand from Settings > About. A failed or unavailable
     check is silent except on the manual check, which says "Couldn't check for updates".
  3. **Flexible by default.** When Play reports an update and allows a flexible update, a
     quiet banner at the top of the main screen appears ("A new version of Ahaarly is available", **Update** and
     **Later**; Later hides it for that version code, a newer one shows it again). **Update**
     starts Play's flexible flow: Play asks for consent, the download runs in the background
     with progress in the banner, and I keep using the app. When it has downloaded the banner
     reads "Update ready" with **Restart**, which installs and reopens Ahaarly. If the app
     returns to the foreground with an update already downloaded but not installed, the
     **Restart** banner shows again. Cancelled at Play's prompt: "Update cancelled" with
     **Retry**. Any other failure: "Couldn't install the update" with **Retry**.
     One update attempt at a time.
  4. **Immediate only when required.** A build below the manifest minimum or an API `426`
     (UP-10, RL-24) uses Play's immediate flow: a full-screen
     update that must finish before the app is used, beside the locally editable profile while
     sync is paused. If Play does not allow an immediate update (no newer version has reached
     this phone yet), the same **Update required** screen opens the app's Play listing
     instead of a download. An update priority from Play alone never forces an immediate
     update.
  5. **Settings > About (`play`).** The Version row shows the installed version with its
     status ("Up to date", "Update available", "Downloading", "Ready to restart") and the
     refresh icon that runs the check. There is no automatic-check switch, because
     the check reads Play on the phone and sends no data to Ahaarly. The **Update** action
     uses the same flow as the banner; both show one state.
  6. **Policy in plain Kotlin.** The due check, the once-per-version dismissal, the choice
     between flexible, immediate, listing and nothing (from Play's availability, the update
     types it allows and the UP-10 gate), and the status-to-message mapping live in `core/`
     with no Android imports; a thin Play wrapper behind an interface calls the library.
  7. **Impact.** Terms: section 10 already names Google; the Terms name Google Play as the
     source of in-app updates when this is built. Privacy Policy: one line that updates come
     from Google Play and no data is sent to Ahaarly for them. Architecture (ARCH-01): a new
     dependency and an on-device trust boundary (Google Play) in the `play` flavor; update the
     draw.io source, the SVG and the README reference in the same change and verify against
     the code. The dependency version comes from the official release page when it is added
     (CLAUDE.md), never from memory.
  *(test: due check; dismissal per version code and a newer code showing again; flexible,
  immediate, listing and nothing from availability, allowed types and the UP-10 gate; the
  status messages; a fake Play wrapper driving the banner from available to ready to
  restarted, and through cancelled and failed; the `play` merged manifest keeps no
  `REQUEST_INSTALL_PACKAGES` and the `site` APK has no Play update classes. Device: with an
  older build installed from Play and a newer one on the internal track, open the app, see
  the banner, update, restart and keep existing data.)*

- UP-14 **Every new version is a required update (operator 2026-12-19). Replaces UP-13 2's
  24-hour cadence, UP-13 3 (the flexible banner, Later and Restart) and UP-13 5's flexible
  statuses; UP-13 1, 4, 6 and 7 stand. Implemented 2026-12-19; CI passed, device acceptance
  pending.** "I don't want
  people who are running the app 10 versions behind and then the API becomes backward
  incompatible. Every time we do an update, they get a pop-up to update and they have to go
  through that."
  1. **When.** The `play` flavor asks Play on every app start and every return to the
     foreground, and on demand from Settings > About. The check reads Play on the phone and
     sends nothing to Ahaarly.
  2. **Blocking.** When Play reports a newer version (`UPDATE_AVAILABLE`, or an update
     already in progress), a full-screen **Update Ahaarly** screen takes the place of the
     app ("A new version of Ahaarly is ready. Update to keep using the app.") and starts
     Play's immediate update. The update must finish before the app is used. There is no
     Later and no flexible download. Play installs the new version and reopens Ahaarly;
     local data stays.
  3. **Cancelled or failed.** If I close Play's update screen or it fails, the Update Ahaarly
     screen stays, says "Update cancelled" or "Couldn't install the update", and **Update**
     starts Play's update again. If Play does not allow an immediate update for that version,
     **Update** opens the app's Play listing instead.
  4. **Gaps, decided by the implementer (2026-12-19).**
     - Play only knows about a release once it has reached this phone (staged rollout,
       track membership and Play's own refresh can delay that). Until then the app runs.
     - A build that Play cannot answer for (a debug build, a sideload, a phone without Play,
       or an error from Play) is never blocked by this rule.
     - With a newer version known and no connection, the screen still blocks, because the
       rule is that a known update is installed before use; Play's update fails until the
       phone is online.
     - This rule does not protect the API by itself. The server gate stays the guarantee
       (UP-10): a release that breaks older clients also raises `min_supported`, so the API
       answers `426` to any build that Play has not updated yet.
  5. **Settings > About (`play`).** The Version row shows "Checking for updates…", "Up to
     date", "Couldn't check for updates" or "Update required", with the refresh icon.
  6. **Website.** Every Download button on the home page opens the Google Play listing
     ("Get it on Google Play"); the install steps describe installing from Google Play.
     The website offers no APK anywhere (UP-Q1, UP-Q2, operator 2026-12-19: "We can keep it in
     GitHub. Don't offer the apk on website anymore"): the Releases page shows each version's
     notes with no Download button, APK link or checksum, and links Google Play. The release
     workflow keeps building the signed APK and attaching it to the GitHub release. Phones that
     installed the `site` APK get no prompt; they see the Play listing on the website.
     Still built for now: the release publication mirrors the APK to `/downloads/` (PB-09,
     SU-08), which nothing on the website links; stopping that mirror changes the deploy
     script and its rollback, so it is its own change (UP-Q3).
  7. **Impact.** Terms: none beyond UP-13 (section 10 names Google Play). Privacy Policy:
     the App updates text says each new version must be installed before use. Site: the
     Download buttons and install steps. Architecture: the Play boundary is already drawn;
     its label changes from a flexible banner to a required update. Telemetry: `update_action`
     keeps `available`, `installed`, `cancelled` and `failed`.
  *(test: any newer version from Play routes to the immediate update, or to the listing when
  immediate is not allowed; no update, no Play or an error never blocks; the check runs on
  every start and foreground; a cancelled or failed update keeps the screen with Update;
  Settings statuses. Device: with an older build from Play and a newer one on the internal
  track, open the app, see Update Ahaarly, update, and keep existing data.)*

- UP-15 **The site APK carries phone CPU libraries only.** *(Numbered UP-10 until 2026-12-25;
  UP-10 is the minimum supported version. `app/build.gradle.kts` still cites the old number.)*
  Measured 2026-12-17 on the
  v0.19.2 sources: the universal site release APK is 77.99 MB, of which the ML Kit OCR and
  barcode native libraries are 61.5 MB across four ABIs (x86 17.75, x86_64 17.61,
  arm64-v8a 16.07, armeabi-v7a 10.07) and the dex is 12.5 MB. The site **release** variant
  packages `arm64-v8a` and `armeabi-v7a` only; `x86` and `x86_64` (emulators and
  Chromebooks, not phones, since the app needs Android 14 and Health Connect) are excluded
  from that variant alone. Debug builds, the CI emulator, and the `play` AAB (which Play
  already splits per device, so users never download the other ABIs) are unchanged.
  Expected site APK after: about 42.6 MB. Dropping `armeabi-v7a` as well (about 32.5 MB)
  needs an operator decision on 32-bit-only phones (open-questions SZ-Q1). Behaviour is
  otherwise identical. Terms impact: none. *(test: the packaged site release APK lists no
  `lib/x86*` entries; checked once by hand and recorded in `decisions.md`)*

- UP-11 **Play flavor uses the unbundled ML Kit models.** Operator decision 2026-12-17.
  The `play` flavor depends on Google Play services' ML Kit (`play-services-mlkit-text-recognition`,
  `-text-recognition-devanagari`, `play-services-mlkit-barcode-scanning`) instead of the bundled
  `com.google.mlkit` artifacts; the `site` flavor keeps the bundled ones, since sideloaded
  devices may lack Play services. The Kotlin API and package names are the same, so no
  call site changes. The play manifest declares `com.google.mlkit.vision.DEPENDENCIES`
  (`ocr,ocr_devanagari,barcode`) so Play services downloads the models when the app is
  installed or updated. The OCR and barcode native libraries (about 16 MB per ABI) leave the
  AAB. If a model is not yet downloaded or the device is offline, the existing failure
  paths apply: a label read returns nothing and the photo or Claude fallback (LR-06..08)
  runs; barcode scanning shows its existing unavailable state. Photos and scans stay on the
  device; only Google's model files are downloaded, by Google Play services. Pinned
  versions are in `gradle/libs.versions.toml`, checked against Google Maven on 2026-12-17.
  Terms impact: none (no Ahaarly data flow); the privacy page's on-device reading statement
  stays true. *(test: the play merged manifest contains the DEPENDENCIES meta-data and the
  play AAB has no `libmlkit_google_ocr_pipeline.so` or `libbarhopper_v3.so`; checked by hand and
  recorded in `decisions.md`; device acceptance pending)*

## Terms of service (TM)

Ahaarly is run by one person, not a company, so a gap in the Terms is a personal financial
risk to the operator. The Terms are written to protect the operator as far as Indian law
allows, while staying fair enough that a court or consumer commission will not strike them
down: an unreasonable clause is worse than a firm, defensible one. They are a living
document. A lawyer still reviews them before open testing (M10c, SU-02).

- TM-01 **Who the parties are.** The Terms name the operator as an individual (Piyush
  Doorwar, India), not a company, and give one published contact for legal notices and
  complaints, `legal@ahaarly.com` (forwarded to the operator's inbox, spec 36 DM-12;
  it replaced a Gmail plus-address on 2026-12-17, an editorial Terms change under TM-04). The same address is the grievance
  contact for the shared catalog (IT Rules 2021 rule 3(2): acknowledge within 24 hours,
  resolve within 15 days).
- TM-02 **Required sections.** The Terms cover, in plain words: acceptance and the
  binding agreement; eligibility (18 or older, capacity to contract, not barred by law);
  the account and the user's responsibility for it, their device and API key; what
  Ahaarly is and is not (a logging tool; not a medical device, not medical, dietary,
  allergy, diagnosis or treatment advice; no doctor-patient or fiduciary relationship);
  AI output and nutrition estimates (can be wrong; user reviews every value before
  saving; sole responsibility for reliance); the review step before Health Connect
  (CF-11) and that the user decides what is written; label insights (LI-22); the user's
  own Anthropic key and every charge made through it, including when caused by a bug or
  retry; third-party services (Anthropic, Google, Health Connect, Google Drive,
  Cloudflare, AWS, GitHub) under their own terms and outside the operator's control;
  user data, local storage and backups (user keeps own backups; no liability for loss);
  acceptable use and prohibited conduct; catalog contributions (user warrants the right
  to share, grants a perpetual, irrevocable, worldwide, royalty-free licence, and the
  operator may edit or remove); feedback; intellectual property and the source-available
  licence of the code being separate from the service; free of charge, with any future
  paid feature only on new, explicitly accepted terms; changes to or ending of the
  service, features or the Terms; suspension and termination; disclaimer of warranties
  ("as is", "as available"); limitation of liability with an aggregate cap; exclusion
  of indirect and consequential loss; indemnity by the user; force majeure; the user's
  assumption of risk for reliance on estimates; dispute resolution (TM-03a); governing
  law (India); severability, no waiver, entire agreement, assignment, survival, no
  third-party beneficiaries, language and how notices are given. The Terms do not
  shorten the time to bring a claim. Why: Indian Contract Act section 28 voids
  agreements that bar legal proceedings or extinguish rights before the limitation
  period, so such a clause would fail and weaken the rest.
- TM-03 **Firm but enforceable.** Each limitation applies "to the fullest extent
  permitted by law" and the Terms state that nothing excludes liability or rights that
  cannot lawfully be excluded (fraud, and mandatory consumer and data protection
  rights). Severability keeps the rest in force if one clause fails. The liability cap
  for a free service is INR 1,000 in total. Why: Indian courts and consumer commissions
  can set aside one-sided standard terms; a reasonable cap with carve-outs is more
  likely to survive than a total exclusion.
- TM-03a **Disputes: notice, then arbitration in Mumbai.** A user first sends written
  notice to the TM-01 address and both sides try to settle for 30 days. Unresolved
  disputes go to final, binding arbitration under the Arbitration and Conciliation Act,
  1996, by a sole arbitrator appointed by agreement (otherwise under the Act, never
  appointed by the operator alone), seated in Mumbai, in English, conducted online or on
  documents where the arbitrator allows. Claims are brought individually, not as a class
  or representative action, to the extent the law allows. Courts at Mumbai have
  exclusive jurisdiction for anything not arbitrable and for interim relief. The Terms
  say plainly that this does not take away a right the law gives to approach a consumer
  commission. Why: section 28's exception allows arbitration while a "you may not sue"
  clause is void; the Supreme Court has held that consumer complaints may proceed
  despite an arbitration clause, so claiming otherwise would be unenforceable and look
  unfair. Unilateral appointment of an arbitrator has been held invalid.
- TM-02a **Hosted AI and credits (24 HA-82, Approved 2026-12-16).** When spec 24 phase 1
  ships, TM-02's own-key clauses go, and "free of charge, with any future paid feature
  only on new, explicitly accepted terms" becomes the credits section of HA-82. TM-03's
  cap becomes the greater of INR 1,000 or what the user paid Ahaarly in the 12 months
  before the claim. This is a material change: new version and re-acceptance before the
  first redemption or purchase (GA-05d).
- TM-04 **The Terms stay current.** Every spec change that adds or changes user-visible
  behaviour, an AI or health-related output, a data flow, a third-party service, user
  content handling, a paid feature or an account rule states its Terms impact in the
  same spec change ("Terms: no change" or what changes). Code that ships such a change
  ships with the Terms update in the same release. The Terms page shows a version date;
  a material change moves `ahaarly-terms-version` and its "What changed" summary, is
  announced in the app and needs re-acceptance (GA-05d, GA-05e). Editorial fixes and the
  per-release review (TM-05) do not move the version.
- TM-05 **Release gate.** Before every tag the operator (or the session preparing the
  release, with the operator's approval) reads the Terms against every change since the
  last tag and records the review in the Terms page:
  `<meta name="ahaarly-terms-reviewed" content="YYYY-MM-DD">`.
  `scripts/check_terms_review.py` fails unless that date is no earlier than the UTC date
  of the commit being tagged and no later than today, and the visible version date is
  present. Once GA-05d is built it also fails unless `ahaarly-terms-version` and the
  "What changed" summary are present and the version is no later than the review date. It runs in `scripts/release_preflight.sh` (RL-21) and in the tagged release's
  prepare job, like the pricing guard (UL-06). *(test: the guard rejects a stale or
  missing review date)*

## Response security headers (built after the fact, 2026-12-17)

- WS-S1 Every response outside `/admin` carries `Content-Security-Policy: frame-ancestors
  'none'`, `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff` and
  `Referrer-Policy: strict-origin-when-cross-origin`, so the deletion page cannot be framed.
  `/admin` sets its own stricter policy and `X-Robots-Tag: noindex`.
- WS-S2 The origin never sends `Strict-Transport-Security`. HSTS is turned on at Cloudflare
  after the operator's one-week wait (DM-04, checklist D12).
