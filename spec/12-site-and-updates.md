# 12 Site and in-app updates

Status: Approved

Ahaarly is distributed from its own site, not an app store (for now). The site links the
latest signed APK from GitHub Releases, and the app checks the site for newer versions
and can update itself.

## Site

- SU-01 Static site in `site/` (plain HTML, CSS, JS; no build step), deployed to GitHub
  Pages at `https://ahaarly.piyushdoorwar.com/`, in the house style of my other product
  sites: DM Sans, light by default with dark tokens under `prefers-color-scheme`, Ahaarly
  green accent (DESIGN.md colours).
- SU-02 Pages (v1): Home (what it is, how it works in three steps, privacy in one
  paragraph, Download button with version and size, install steps), Privacy policy
  (`/privacy/`, the RL-16 text), 404. `robots.txt` and `sitemap.xml`.
- SU-03 The Download button and version label come from `latest.json` (SU-05). If it
  cannot be loaded, the button falls back to the GitHub Releases page.
- SU-04 The site never collects anything: no analytics, no cookies, no third-party scripts.
  Google Fonts CSS is the only external request.

## Release manifest

- SU-05 `site/latest.json` and `site/releases.json` are generated at deploy time by
  `.github/scripts/generate_site_releases.py` from the GitHub Releases API (they are not
  committed; the repo holds placeholders). The newest non-draft release by version number
  wins, pre-releases included. *(test: script unit test is not required; the app side is)*

```json
{
  "schema": 1,
  "version": "0.0.2",
  "tag": "v0.0.2",
  "published_at": "2026-12-08T10:00:00Z",
  "apk_url": "https://github.com/piyushdoorwar/ahaarly/releases/download/v0.0.2/ahaarly-0.0.2.apk",
  "apk_sha256": "<64 hex>",
  "apk_size": 1254439,
  "notes_url": "https://github.com/piyushdoorwar/ahaarly/releases/tag/v0.0.2",
  "notes": "Release notes markdown, at most 2000 characters"
}
```

- SU-06 The Pages workflow deploys on pushes to `main` touching `site/**` or the generator,
  after every completed Release workflow (`workflow_run`), and manually.
- SU-07 The custom domain is set in the repository's Pages settings, with a DNS `CNAME`
  record `ahaarly` -> `piyushdoorwar.github.io` (my side, once).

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
- UP-05 This needs `REQUEST_INSTALL_PACKAGES`. The first time, Android sends me to "Install
  unknown apps" for Ahaarly; the app explains this in one line before opening that screen.
- UP-06 Downloaded APKs are deleted after install, on failure, and on the next start.
- UP-07 Settings > About has a "Check for updates automatically" switch (default on). Until
  the Settings screen exists (M2), the check is always on and the manual check is absent.
- UP-08 Only `https://` URLs on `ahaarly.piyushdoorwar.com` (manifest) and
  `github.com` / `objects.githubusercontent.com` / `release-assets.githubusercontent.com`
  (APK, including redirects) are fetched; anything else is refused. *(test: URL allow-list)*

## Play Store later

- UP-09 If the app is ever published on Google Play, the Play build drops the updater and
  `REQUEST_INSTALL_PACKAGES` (Play restricts that permission and updates apps itself),
  through a separate build flavor. The site build keeps it.
