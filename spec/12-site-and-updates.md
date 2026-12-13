# 12 Site and in-app updates

Status: Approved (SU-02 terms page and links implemented; operator wording approval, CI and live publication pending, PL-28)

Ahaarly is distributed from its own site, not an app store (for now). The site serves the
latest signed APK from its own `/downloads/` path (PB-09), and the app checks the site for
newer versions and can update itself. While the repo is public (RL-18) and until the Play
release, the in-app update downloads the APK from the GitHub release instead of the site
(SU-05a); the website's Download button keeps the site copy.

## Site

- SU-01 Static site in `site/` (plain HTML, CSS, JS; no build step), served by the
  Ahaarly backend container through Cloudflare at `https://ahaarly.piyushdoorwar.com/`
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
    the law that governs the terms. Linked from the
    footer of every page, the sign-in screen (GA-05) and Settings. Live before the Play
    closed test (M10, PL-28); a lawyer reviews the text before the Play production release
    (M11).
  - 404 (self-contained, works at any base path).
  - `robots.txt`, `sitemap.xml`, `llms.txt` (plain-text summary for language models),
    Open Graph and Twitter meta with a 1200x630 social card (`assets/social-card.svg`,
    rendered once to `social-card.png`, pinned in the public guard, RL-10).
- SU-03 The Download button and version label come from `latest.json` (SU-05). The button
  links to the site's own copy, `/downloads/ahaarly-<version>.apk`, built from the
  manifest's version, not to `apk_url`. If the manifest cannot be loaded, the button falls
  back to the Releases page (`/releases/`).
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
  "notes_url": "https://ahaarly.piyushdoorwar.com/releases/",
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
  to GET/HEAD on `ahaarly.piyushdoorwar.com/downloads/ahaarly-*.apk`, respecting origin
  edge and browser TTL; manifests, API and admin paths are excluded. Verify full-file
  SHA-256, HTTP 206 byte ranges and warm-cache throughput of the site copy with
  `scripts/check_apk_download.sh`. Cache hits are not guaranteed across all edge locations.
  *(test)*

## In-app update check

- UP-01 The app fetches `https://ahaarly.piyushdoorwar.com/latest.json` at most once every
  24 hours, on app start, in the foreground, and on demand from Settings > About ("Check
  for updates"). Plain HTTPS GET with `User-Agent: Ahaarly/<version>`; no identifiers, no
  cookies. Failures are silent except on the manual check. *(test: due-check policy)*
- UP-02 Versions compare as `MAJOR.MINOR.PATCH` integers; a `-dev` build never prompts.
  *(test: comparison incl. 0.0.9 < 0.0.10, malformed input ignored)*
- UP-03 When a newer version exists, a quiet banner appears at the top of the main screen:
  "Ahaarly 0.0.2 is available" with **Update** and **Later**. Later hides the banner for that
  version (a newer one shows it again). Settings > About always shows the status.
  *(test: dismissal rule)*
- UP-04 Update downloads the APK inside the app (to app cache, progress shown), checks its
  size and SHA-256 against `latest.json`, and hands it to the system installer
  (`PackageInstaller` session). Android then asks me to confirm; it refuses any APK not
  signed with the same key as the installed app, so a tampered download cannot install.
  A hash mismatch deletes the file and shows "Download was corrupted, try again".
- UP-04a The installer's result comes back to the banner. Cancelled at the Android prompt:
  "Update cancelled" with Try again. Refused because the signature differs: "This update
  is signed with a different key and cannot be installed over this app" (no retry; it
  would fail again). Any other failure: "Update could not be installed" with Try again.
  The banner never stays on "Confirm the update" after the prompt is gone.
  *(test: status code to message mapping)*
- UP-05 This needs `REQUEST_INSTALL_PACKAGES`. The first time, Android sends me to "Install
  unknown apps" for Ahaarly; the app explains this in one line before opening that screen.
- UP-06 Downloaded APKs are deleted after install, on failure, and on the next start.
- UP-07 Settings > About has a "Check for updates automatically" switch (default on). Until
  the Settings screen exists (M2), the check is always on and the manual check is absent.
- UP-08 Only `https://` URLs on `ahaarly.piyushdoorwar.com` (manifest and, for
  APK files under `/downloads/`, first-party APK download) and
  `github.com` / `objects.githubusercontent.com` / `release-assets.githubusercontent.com`
  (APK, including redirects) are fetched; anything else is refused. *(test: URL allow-list)*

## Check for updates in Settings

- UP-03a In Settings > About, one **Version** row shows the installed version with the
  update status beneath it and a trailing refresh icon that runs **Check for updates**.
  During a manual check the icon becomes a progress indicator and the status reads
  “Checking for updates…”. When a newer version is available, show its version and a
  full-width primary **Download and install** action below the row. The
  automatic-check switch row and the source code link follow.
- UP-03b The Settings action uses the same in-app download, verification, and Android
  installer flow as **Update** in the chat banner. **Later** dismisses the chat banner
  for that version and keeps the install action available in Settings > About.
- UP-04b Both entry points show the same update state. While the APK downloads, show
  progress, then show the next action Android requires. If install permission is needed,
  show **Allow installs** and continue after I grant it and return to Ahaarly. A cancelled
  or recoverably failed update has a **Try again** action where it was started. Allow a
  single download and install attempt at a time.
- Verify the flow from an older signed release on a phone. Check for updates in
  Settings > About, choose **Download and install**, confirm in Android, and check
  that Ahaarly reopens on the newer version with its existing data. Repeat with the
  chat banner dismissed. Check that **Update** still works from the banner, and verify
  recovery after a cancelled install and the first-use permission flow.

- UP-10 The release workflow publishes the optional `AHAARLY_MIN_SUPPORTED_VERSION`
  repository variable as `latest.json`'s `min_supported`. The minimum must be a release
  version no higher than the APK shipped with that manifest. The API reads the active
  manifest to apply the same minimum to sign-in, account refresh, profile sync, and
  catalog requests. Without a minimum, existing clients continue as before. Android sends its
  release version in `X-Ahaarly-Version`. For older app builds that only send
  `User-Agent: Ahaarly/<version>`, compare that version. A version below the minimum
  or a request without a recognizable version receives `426 Upgrade Required` with
  `error: "update_required"` and `min_supported`. The default local build
  (`0.0.0-dev`) can use the API for development. Sign-out, health checks, manifests,
  and downloads stay accessible.
  An installed release below the manifest minimum, or an API `426`, shows
  **Update required** with the UP-04 install flow in place of sign-in or online barcode
  lookup, and beside the locally editable profile while sync is paused. The update
  action checks the manifest on demand when there is no suitable cached APK, even if
  automatic checks are off. Only offer an APK that meets a known minimum.
  Cached sessions stay signed in and queued profile edits stay on the device until they
  can sync. Local barcode matches, chat with Claude, the food log, Health Connect, and
  backups keep working for signed-in users. *(test)*

## Play build

- UP-09 Two product flavors in one `distribution` dimension, with the same application ID
  and the same `versionCode` and `versionName` for a release tag: `site` (the APK on the
  site, with the updater and `REQUEST_INSTALL_PACKAGES`) and `play` (the AAB for Google
  Play, without the updater, its Settings section, or that permission, since Play updates
  apps itself). Both are signed with the same app signing key (RL-14), so either can
  update the other. *(test: the `play` merged manifest has no `REQUEST_INSTALL_PACKAGES`
  and no updater component)*
