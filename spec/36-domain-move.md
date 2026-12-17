# 36 Move the public host to `ahaarly.com`

Status: Approved 2026-12-17 (the operator registered `ahaarly.com` on Cloudflare Registrar
and asked for a full cutover, because no one but the operator uses the app). Built and released in v0.18.2 on 2026-12-17 (DM-01..DM-02, DM-04..DM-10); DM-03 old-route removal and phone acceptance done the same day.
Changes the public host named in [12 Site and updates](12-site-and-updates.md)
(SU-01, SU-08, UP-01, UP-08), [18 Packaged food backend](18-packaged-food-backend.md)
(PB-08), [19 Google auth](19-google-auth.md) (GA-05, GA-L4),
[21 Observability](21-observability.md), [11 Release and repo](11-release-and-repo.md)
(RL-21..23, the GA-05 client test) and [23 Play launch](23-play-launch.md) (PL-06, PL-12).
Until the implementation commit lands those specs still describe the current host and
match the code; from then on they read as this spec says (DM-09).

Ahaarly is served from `ahaarly.piyushdoorwar.com`, a subdomain of the operator's personal
domain. The operator now owns `ahaarly.com` and wants it to be the one public host: the
site, the API, the update manifest, telemetry, sign-in, the Terms and privacy links, and
the Play listing.

## The constraint, and why a hard cutover is acceptable

Every installed build hard-codes the old host and refuses any other (`UpdateUrls` UP-08,
`AuthConfig` and `AuthUrls` GA-05, `TelemetryConfig`, the Terms, Privacy and delete-account
links). A build made before this change therefore stops signing in, spending credits and
reporting telemetry once the app moves, and a redirect cannot rescue it because those
checks reject redirects.

That is accepted: on 2026-12-17 the operator is the only user and no Play release exists.
So the code carries one host, not two. The operator reinstalls their own phone once
(DM-03). If real users ever exist before a later host change, that change needs its own
spec with a transition period.

## Requirements

- DM-01 **One canonical host.** `https://ahaarly.com` (the apex) is the only public origin
  the code knows. It serves what the old host serves: the static site at `/`, the API
  under `/api`, signed releases under `/downloads`, `/latest.json`, telemetry under
  `/telemetry/*` and the operator console under `/admin` (PB-08). `https://www.ahaarly.com`
  redirects permanently to the apex, keeping path and query. Both reach the same
  Lightsail Cloudflare Tunnel service (`127.0.0.1:8080`): one backend, one database.
- DM-02 **Code uses only the new host.** Every place that names the public host changes
  to `ahaarly.com`: the Android constants and strict allow-lists (`AuthConfig.ORIGIN_HOST`,
  `AuthUrls`, `UpdateUrls`, `TelemetryConfig`, the Terms, Privacy and delete-account
  links), the backend (`Admin:Origin` default, deploy settings in `apply.sh`), the site
  (canonical link, `og:*`, `twitter:image`, JSON-LD, `sitemap.xml`, `robots.txt`,
  `llms.txt`, `app.js`, `releases/releases.js`, 404 page), the release generator,
  `release.yml`, the scripts, the telemetry Worker route and zone, the Grafana host
  filters and links, the tests and fixtures, the README and DESIGN.md. Every existing
  URL rule (HTTPS only, no user info, no secrets in the query, fixed paths, port 443)
  applies unchanged to the new host. *(test: `UpdateCoreTest`, `AuthCoreTest`,
  `TelemetryCoreTest`, `BackendAuthClientHttpTest`, the backend origin tests and the
  release generator test assert the new host and reject the old host, a third host,
  `http`, user info, another port and `..` paths)*
- DM-03 **The old host is left alone, not supported.** Nothing in the code refers to
  `ahaarly.piyushdoorwar.com` after DM-02. The operator keeps its tunnel route live (it costs
  nothing) until their own phone runs the new build: an older build then reads
  `latest.json` there, which points at the GitHub release asset (SU-05a), and updates
  itself once. After that the operator removes the old tunnel route, the old telemetry
  route and its Access destination. Until then no redirect is added, because an older
  build would reject it.
- DM-04 **Cloudflare setup for the new zone**, mirroring PB-08, SU-08 and OB-01:
  - tunnel public hostnames for the apex and `www` to the existing tunnel service;
  - Cloudflare-managed WAF rules;
  - the explicit cache rule for GET/HEAD on `/downloads/ahaarly-*.apk` (manifests,
    API and admin excluded);
  - the telemetry Worker route `ahaarly.com/telemetry/*` ahead of the tunnel route;
  - `ahaarly.com/admin*` added as a destination of the existing Access application, so
    the audience (`CLOUDFLARE_ACCESS_AUDIENCE`) and the single-email policy do not
    change and no repository secret needs editing;
  - HTTPS only; HSTS stays off until the operator has run the site on the new host
    for a week.

  The backend does not check the `Host` header, so once the tunnel hostname exists the
  new host serves the currently deployed backend, which lets the operator verify
  `https://ahaarly.com/api/health`, `/latest.json` and `/admin` before any release.
  *(test: `scripts/check_apk_download.sh` takes the origin and passes on the new host)*
- DM-05 **Google and Search Console (operator).** `ahaarly.com` is verified in Search
  Console (a DNS record in the Cloudflare zone) and added as an authorised domain of the
  OAuth consent screen in project `ahaarly`; the consent screen's home, privacy and terms
  links move to the new host; the Web OAuth client's authorised JavaScript origins gain
  `https://ahaarly.com`, which the web delete-account page needs (GA-L4). The client id,
  the Android sign-in and the package name are unchanged. Changing the consent screen
  links may restart brand verification (PL-06); the operator does this before the first
  closed-test invitation. `piyushdoorwar.com` stays authorised until DM-03 is done.
- DM-06 **Play listing.** The website, privacy-policy and support URLs in the Play
  Console listing and the Data safety privacy link use the new host (PL-12) with the
  first Play upload (PL-09), which already carries DM-02.
- DM-07 **Terms: editorial.** Clause 1 (the website the Terms cover) names `ahaarly.com`
  instead of the old host. The services, data collected, processors and user-content
  paths do not change, so this is an editorial change under TM-04: `ahaarly-terms-version`
  and "What changed" do not move, no re-acceptance is asked, and the version date and
  `ahaarly-terms-reviewed` date are set at the tag (TM-05). The privacy policy changes
  the same way. The legal contact address changes separately, after the routing test (DM-13).
- DM-08 **Observability.** The Grafana dashboards that filter or link by host take the
  new host, and their zone variable moves to the `ahaarly.com` zone. Zone-level history
  before the cutover stays in the old zone and is not merged. *(test: the dashboard
  query contract tests assert the new host)*
- DM-09 **Other specs.** Specs 11, 12, 18, 19, 20, 21, 23, 27 and 29 and the README name
  the new host in the same commit as the code (DM-02). `decisions.md` entries keep the
  old host, because they are a dated log.
- DM-10 **Architecture (ARCH-01).** Assessment: a second public hostname and Cloudflare
  zone in front of the same tunnel, Worker, Access application, backend and database; the
  old route is removed later (DM-03). No new service, store, dependency or trust boundary.
  Update the README reference table (zone, health, admin, manifest links) and the
  platform diagram only if it names zones or hosts. At implementation, check
  `docs/architecture/ahaarly-platform.drawio` against the Cloudflare configuration; if it
  names neither, leave the diagrams unchanged and say so in the commit.
- DM-11 **Order.** (1) DM-04 and DM-05 on the live system: the new host serves the
  current backend, the operator checks health, manifest and `/admin` on it. (2) One
  implementation commit for DM-02, DM-07, DM-08, DM-09 and DM-10, tests passing.
  (3) Release: Terms review date, preflight and the watched release (RL-21..23); the
  release's live checks (`release.yml`) hit the new host, so step 1 must be done first.
  (4) The operator installs the new build (DM-03), then removes the old routes.
  (5) Play URLs with the first Play upload (DM-06).

## Terms impact

Editorial only (DM-07): the host named in clause 1 and the privacy policy. No change to
the services, data collected, processors or user content. No version move or
re-acceptance. The review date is set at the next tag (TM-05).

## Email on the domain (answers DM-Q1, 2026-12-17)

- DM-12 **Receive-only mail through Cloudflare Email Routing (free).** Email Routing is
  enabled on the `ahaarly.com` zone (its MX and SPF records are added by Cloudflare). Four
  custom addresses forward to the operator's own inbox, which is a verified destination
  address in the Cloudflare account and is not written in this repository: `piyush@`,
  `legal@`, `support@` and `privacy@ahaarly.com`. There is no catch-all rule and no
  `noreply@` address, so mail to any other address bounces. Nothing is sent from the
  domain in phase 1: replies go out from the operator's Gmail with its "Send mail as"
  setting, and automatic mail (voucher delivery, receipts) is a later spec with its own
  sending service. If the operator later moves to a hosted mailbox provider, its MX
  records replace Email Routing's. *(verify: send a test message from another account to
  each address and confirm it arrives)*
- DM-13 **Public contact switches only after the test passes.** Once DM-12 is verified, the
  published legal and grievance contact (TM-01, Terms clause 24) becomes `legal@ahaarly.com`;
  `support@ahaarly.com` is the Play listing contact (the operator sets it in the console; Play
  emails a verification code to it, which arrives through DM-12). The OAuth consent screen's
  support email stays the operator's Google account address: Google offers only that address
  or a Google Group the account manages, and a changed support email may restart brand
  verification (PL-06), so it is not changed; `privacy@ahaarly.com` is used wherever a
  privacy contact is needed. The IT Rules 2021 grievance duty (acknowledge within 24 hours,
  resolve within 15 days) follows the legal address, so it must be monitored in the
  forwarded inbox. The Terms change is editorial under TM-04 (one address replaced by
  another for the same operator and purpose): no version move, no re-acceptance, review
  date set at the tag (TM-05). It reaches the live site with the next release.
