# 36 Move the public host to `ahaarly.com`

Status: Draft 2026-12-17 (operator registered `ahaarly.com` on Cloudflare Registrar the same
day; this spec waits for the operator's approval and for DM-Q1). Changes the public host
named in [12 Site and updates](12-site-and-updates.md) (SU-01, SU-08, UP-01, UP-08),
[18 Packaged food backend](18-packaged-food-backend.md) (PB-08),
[19 Google auth](19-google-auth.md) (GA-05, GA-L4),
[21 Observability](21-observability.md), [11 Release and repo](11-release-and-repo.md)
(RL-21..23, the GA-05 client test) and [23 Play launch](23-play-launch.md) (PL-06, PL-12).
Until the implementation commits land, those specs still describe the current host and
match the code. After they land, they read as this spec says (DM-12).

Ahaarly is served from `ahaarly.piyushdoorwar.com`, a subdomain of the operator's personal
domain. The operator now owns `ahaarly.com` and wants it to be the public identity: the
site, the API, the update manifest, sign-in, the Terms and privacy links, and the Play
listing.

## The constraint that shapes everything

Every installed Ahaarly build calls one hard-coded host and refuses any other:

- `UpdateUrls` (UP-08): the manifest and first-party APK host.
- `AuthConfig.ORIGIN_HOST` and `AuthUrls` (GA-05): the API host for sign-in, credits, products.
- `TelemetryConfig` (OB-L*): the telemetry endpoint.
- Terms, Privacy and delete-account links open the same host in the browser.

A redirect cannot help for the first three: they reject any host but their own and refuse to
follow a redirect to another. So the legacy host must keep serving the API, manifest, APK
and telemetry exactly as today for as long as installed builds use it. Switching is
therefore an **addition** of a second host first, never a replacement.

## Scope

In: the new canonical host for the website and for new app builds; the legacy host kept
working beside it; Cloudflare, Google, Play and release-pipeline changes; Terms and privacy
wording; the architecture-impact assessment.

Out: the app's package name, signing keys and Web OAuth client id (none depend on a host);
the registrar move of `piyushdoorwar.com` from GoDaddy to Cloudflare (independent, its DNS
already runs on Cloudflare, PB-08; tracked in the operator checklist); a branded email
address (DM-Q1).

## Requirements

### Hosts

- DM-01 **Canonical host.** `https://ahaarly.com` (the apex) is the canonical public origin.
  `https://www.ahaarly.com` answers with a permanent redirect to it, preserving path and
  query. The canonical host serves the same origin as today: the static site at `/`, the
  API under `/api`, signed releases under `/downloads`, `/latest.json`, telemetry under
  `/telemetry/*`, and the operator console under `/admin`. Both hosts reach the same
  Lightsail Cloudflare Tunnel service (`127.0.0.1:8080`, PB-08), so there is one backend,
  one database and one release.
- DM-02 **Legacy host kept.** `https://ahaarly.piyushdoorwar.com` keeps serving `/api`,
  `/downloads`, `/latest.json`, `/telemetry/*` and `/admin` unchanged, with no redirect, for
  as long as any supported app build uses it. It has no retirement date: the operator
  keeps `piyushdoorwar.com` for other products, so the subdomain costs nothing and an
  old build never breaks. Retiring it is a separate spec change that states the supported
  version floor first.
- DM-03 **Pages redirect, services do not.** On the legacy host only, the browser pages
  (`/`, `/privacy/`, `/terms/`, `/releases/`, `/delete-account`, `/sitemap.xml`,
  `/robots.txt`, `/llms.txt`, `/assets/*`) answer with a permanent redirect to the same
  path on the canonical host. `/api`, `/downloads`, `/latest.json`, `/telemetry/*` and
  `/admin` never redirect. This starts only after DM-08 and the Terms link in the shipped
  app both resolve on the canonical host, so no installed build's Terms or Privacy link
  breaks. *(test: a script requests each path on both hosts and checks status and
  `Location`)*
- DM-04 **Cloudflare setup for the new zone.** The same rules exist for `ahaarly.com` as
  for `piyushdoorwar.com` (PB-08, SU-08, OB-L*): tunnel public hostnames for the apex and
  `www`; Cloudflare-managed WAF rules; the explicit APK cache rule limited to GET/HEAD on
  `/downloads/ahaarly-*.apk` (manifests, API and admin excluded); the telemetry Worker
  route `ahaarly.com/telemetry/*` ahead of the tunnel route (the existing legacy route
  stays); a Cloudflare Access application for `/admin` with the same single-email policy;
  HTTPS only, HSTS off until both hosts have run clean for a week. `scripts/check_apk_download.sh`
  takes the origin as an argument and passes on both hosts.

### Backend

- DM-05 **Two origins accepted.** Anything that names the one public origin accepts a
  configured list of hosts instead: `Admin:Origin` (`AdminAccess.SameOrigin`) takes the
  canonical and legacy origins; the Cloudflare Access audience covers the `/admin`
  application on each host. Configuration names the canonical host once
  (`Public:Origin`) and the legacy host once (`Public:LegacyOrigins`); no code path
  hard-codes either. Deploy settings (`AHAARLY_TELEMETRY_ENDPOINT` in `apply.sh`) point at
  the canonical host. An origin outside the list is refused as today. *(test: same-origin
  check accepts both listed origins, rejects a third, and rejects a missing or duplicated
  `Origin` exactly as before)*

### Android

- DM-06 **One place for hosts.** A single `ServiceHosts` object holds the canonical host
  and the legacy host. New builds call the canonical host for the API (`AuthConfig`),
  the manifest, telemetry and the Terms, Privacy and delete-account links. The API
  allow-list (`AuthUrls`, GA-05) and the telemetry check stay strict: the canonical host
  only. The update allow-list (`UpdateUrls`, UP-08) accepts the manifest from the
  canonical host and, for first-party APK URLs under `/downloads/`, from either host,
  because a manifest's `apk_url` stays on the legacy host until the supported-version
  floor is raised (DM-02, SU-05a). Every existing URL rule (HTTPS only, no user info, no
  query secrets, fixed paths) applies to both. *(test: `UpdateCoreTest`, `AuthCoreTest`
  and `TelemetryCoreTest` cover the new allow-lists, including a third host, `http`,
  user info, a port and `..` paths)*
- DM-07 **Old and new builds both update.** A build that still calls the legacy host reads
  the same `latest.json` and installs the new build (the APK URL it is given is on a host
  it accepts); a new build reads the canonical `latest.json`. `.github/scripts` generate
  the manifest once; `notes_url` uses the canonical host. *(test: the release generator
  test asserts `notes_url` on the canonical host and an `apk_url` that both an old
  and a new allow-list accept)*

### Website and documents

- DM-08 **Canonical everywhere on the site.** The canonical link, `og:url`, `og:image`,
  `twitter:image`, JSON-LD `url`, `image` and `installUrl`, `sitemap.xml`, `robots.txt`
  and `llms.txt` use the canonical host. `site/app.js` and `site/releases/releases.js`
  build APK URLs on the legacy host (DM-06) and accept either origin. The README, DESIGN.md
  and the specs that name the host read the canonical host in the same implementation
  change.
- DM-09 **Terms: editorial, both hosts named.** Clause 1 (the website the Terms cover)
  names `ahaarly.com` and, for as long as DM-02 holds, its earlier address
  `ahaarly.piyushdoorwar.com`, so no user is ever outside the Terms they accepted. No new
  service, data flow, third party or user-content path is added, so this is an editorial
  change under TM-04: `ahaarly-terms-version` and "What changed" do not move, no
  re-acceptance is asked, and the version date and the `ahaarly-terms-reviewed` date are
  set at the next tag (TM-05). The Privacy policy changes the same way. The legal
  contact address (TM-01) is unchanged unless DM-Q1 is answered.

### Google and Play (operator)

- DM-10 **Google Cloud and Search Console.** `ahaarly.com` is verified in Search Console
  (a DNS record in Cloudflare) and added as an authorised domain of the OAuth consent
  screen in project `ahaarly`; the consent screen's home, privacy and terms links move to
  the canonical host; `piyushdoorwar.com` stays authorised while DM-02 holds (PL-06). The
  Web OAuth client's authorised JavaScript origins gain `https://ahaarly.com`, which the
  web delete-account page needs (GA-L4); the client id does not change. Changing consent
  screen links may restart brand verification; the operator checks the console and does
  this before the first closed-test invitation so a pending review cannot block testers.
- DM-11 **Play listing.** The website, privacy policy and support URLs in the Play Console
  listing and the Data safety privacy link use the canonical host (PL-12). Because the app
  has no Play release yet, the first Play upload (PL-09) should already carry DM-06, so
  only the site and sideloaded builds ever use the legacy host.

### Documents that must stay true

- DM-12 **Other specs.** Where specs 11, 12, 18, 19, 20, 21, 23, 27 and 29 name
  `ahaarly.piyushdoorwar.com`, this spec governs from the first implementation commit; the
  same change rewrites those mentions (the legacy host stays named where DM-02, DM-06 or
  DM-07 depend on it) and the Status lines.
- DM-13 **Architecture (ARCH-01).** Assessment: a second public hostname and Cloudflare
  zone in front of the same tunnel, Worker, Access application, backend and database. No
  new service, store, dependency or trust boundary. Update the README reference table
  (links to the zone, health and admin) and the platform diagram only if it names zones or
  hosts; check `docs/architecture/ahaarly-platform.drawio` against the Cloudflare
  configuration at implementation. If neither names hosts, leave the diagrams unchanged
  and record that assessment in the commit.
- DM-14 **Observability.** Grafana dashboards that filter by host
  (`clientRequestHTTPHost`, `requestHost`, the `/admin` links in
  `ahaarly-overview.json`) take a list of both hosts so totals do not drop when traffic
  moves; the zone and account variables gain the `ahaarly.com` zone. *(test: the dashboard
  query contract tests assert both hosts)*

### Rollout and release

- DM-15 **Order.** Each step is safe before the next: (1) Cloudflare, Search Console and
  the backend origin list (DM-04, DM-05, DM-10 part 1), the canonical host then serves
  the site beside the legacy host; (2) site, Terms, privacy and docs (DM-08, DM-09);
  (3) Android, release generator, scripts and dashboards (DM-06, DM-07, DM-14) in one
  release; (4) DM-03 redirects after that release is on the site and verified; (5) Play
  console URLs with the first Play upload (DM-11). The Terms review, the release
  preflight and the watched release (RL-21..23) apply as for any tag. The release
  workflow's live checks (`release.yml`) and `scripts/check_apk_download.sh` pass on both
  hosts.
- DM-16 **Rollback.** Nothing in DM-04 or DM-05 removes the legacy host, so rolling back is
  removing DNS or tunnel routes for `ahaarly.com`; builds already installed from the new
  release keep working only while the canonical host works, so DM-15 step 3 ships only
  after steps 1 and 2 have run clean for 48 hours.

## Terms impact

Editorial only (DM-09): the host named in clause 1 and the privacy policy; no change to
the services, data collected, processors or user content. No version move or
re-acceptance. The review date is set at the next tag (TM-05).

## Open questions

- DM-Q1 Add a branded address (`support@ahaarly.com`, forwarding to the operator's Gmail
  with Cloudflare Email Routing, replying through Gmail "Send mail as")? It would replace
  the legal and grievance contact in TM-01 and the Terms clause 24, the Play contact,
  the OAuth consent screen's support email and the Privacy policy. Default: not yet;
  decide before the Play production listing. Changing it is a Terms change to review
  (TM-04), and the catalog grievance address must stay monitored (IT Rules 2021 rule
  3(2)).
