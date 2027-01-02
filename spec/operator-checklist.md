# Operator checklist

Work that only the operator can do (accounts, consoles, keys, approvals, device checks) and
decisions only the operator can make. Development that does not depend on these continues
from the specs. Secret values never appear here; only names and dates. Items are worked one
at a time, in the order the operator chooses.

Status: Open, In progress, Done.

## How we work through it

One item at a time, in the order the operator chooses. Claude explains what is needed, the
operator does it in the console or terminal, then shares a screenshot or command output
(public values only, never secrets or passwords). Claude verifies where it can (secret
names only, fingerprints, scripts), then updates this table in a `spec:` commit. Nothing
secret is ever stored here.

State on 2026-12-16: items 1, 4 and 5 done. Item 2 signing done (per-app trader
confirmation and Terms link wait for the Terms page, item 13). Item 3 waits for Play to
validate the new upload key on 18 Dec 2026 12:25. Item 6 is done; confirm the Cloudflare side after the first release (see its row). `AHAARLY_ADMIN_ALLOWED_EMAILS` needs no re-check before a release (operator, 2026-12-30); look at it only if it changes. Next suggested: item 7 (Play payments profile), the longest lead time. The
Play dormant-account notice (act by 11 Feb 2027) clears after the first Play upload; if the
banner stays after an internal-track upload, ask Play support.

| # | Item | Needs | Status |
|---|---|---|---|
| 1 | Play developer account: personal account paid and verified, email and phone verified, trader status declared (2026-12-16). Dormant-account notice (act by 11 Feb 2027) clears when an app is published or updated on a Play track; ask Play support whether an internal-track release counts. | 23, PL-09 | Done, except the dormant notice (see 3 to 5) |
| 2 | Ahaarly app in Play Console: draft exists (`com.piyushdoorwar.ahaarly`). Play app signing key is the existing release key (fingerprints matched 2026-12-16). App pricing set to Free on 2026-12-17 (one-way; credits will be in-app purchases, spec 24 phase 2). Still to do: per-app trader confirmation (answer trader: yes, because credits are sold) and Terms of Service link on the App content page. | 23 PL-09 | In progress (signing and Free done) |
| 3 | Upload key: `ahaarly-upload` created and its four secrets exist in the repository. Play had registered the release key as the upload key too; a reset to the `ahaarly-upload` certificate was requested 2026-12-16 and becomes valid 18 Dec 2026 12:25. Then confirm the Upload key card shows the `ahaarly-upload` SHA-256. | 11 RL-06, 23 PL-09 | Done: operator confirmed on 2026-12-18 that the Upload key card shows the `ahaarly-upload` SHA-256, matching `AHAARLY_UPLOAD_CERT_SHA256` |
| 4 | Play service account `ahaarly-play-publisher`: secret `AHAARLY_PLAY_SERVICE_ACCOUNT_JSON` exists in `production`; the account is invited in Play Console for Ahaarly only, not admin, with View app information, View app quality information and Release apps to testing tracks (checked 2026-12-16). Not yet confirmed: the Google Play Android Developer API is enabled in the service account's Cloud project; the first CI upload shows it. | 23 PL-10 | Done (API enablement confirmed by first upload) |
| 5 | Release secret `AHAARLY_ADMIN_AI_KEY_ENCRYPTION_KEY` set in the `production` environment 2026-12-16; `scripts/release_secrets.py` reports all 11 secrets set. | 11 RL-07a, 18 PB-07 | Done |
| 6 | OAuth consent screen brand verification (PL-06): **verified 2026-12-16** ("branding has been verified and is being shown to users"). Project `ahaarly`: `piyushdoorwar.com` verified in Search Console and linked to the Play account; name, logo, support email, home, privacy and terms links set; the only authorised domain is `piyushdoorwar.com`. The Cloudflare Access Google client and `cloudflareaccess.com` domain were removed first (SC-11 now uses the Cloudflare login; decisions 2026-12-16). Still to confirm on the Cloudflare side: the `/admin` application accepts the Cloudflare login only and the Google identity provider is deleted; `/admin` gives 403 until the next API deploy delivers the single-email allowlist. | 23 PL-06, 27 SC-11 | Done (Cloudflare check pending)  |
| 7 | Play payments profile: existing Individual profile linked to the developer account; public merchant profile set (business name Ahaarly, Computer Software, statement name AHAARLY); Google created an India-only and a cross-border payments account (2026-12-16). Enrolled in the 15% service fee programme (2026-12-16), which HA-Q1 pricing should use. Still open: the cross-border merchant verification emailed from the payments partner (only needed for sales outside India); the India-only account's tax (PAN) and bank payout details; whether GST registration is required (CA, HA-Q1). | 24 HA-57, HA-Q1 | Partly done; finish the open parts before M10b (credit packs), because bank and PAN verification take days. Not needed for internal or closed testing. |
| 8 | Dedicated Anthropic workspace, hosted AI key and monthly spend limit; key entered in `/admin` only (HA-30) | 24 | Open |
| 9 | Hosted AI VM secrets `AHAARLY_HOSTED_AI_KEY_ENCRYPTION_KEY` and `AHAARLY_HOSTED_AI_VOUCHER_PEPPER` set in the `production` environment 2026-12-16 (the pepper was generated twice before any deploy or voucher existed; the second value is the one in use). `scripts/release_secrets.py` reports all 13 secrets set. Never regenerate the pepper once vouchers exist (they would stop redeeming). | 24, 18 PB-07 | Done |
| 10 | HA-Q2 decided 2026-12-16: no automatic starter credits; 100-credit vouchers (60-day validity) for closed-test testers | 24 HA-06 | Done |
| 11 | Create vouchers in `/admin` once phase 1 ships: about 20 tester vouchers of 100 credits and one reviewer voucher (up to 10 redemptions, 30-day validity, HA-44) | 24 | In progress: reviewer voucher created and entered in Play Console (operator, 2026-12-30); tester vouchers not confirmed |
| 12 | HA-Q1: pack prices with a CA's GST view (default: HA-51 prices). HA-Q3 and HA-Q4 answered as defaults 2026-12-21 (expiry allowed when shown before purchase, BL-70; records kept 8 years after the financial year, BL-53); the CA confirms the retention with the GST view. Before the open beta, not before building or testing | 24, 43 | Open (narrowed 2026-12-21) |
| 13 | Terms and privacy wording approved (TM-05, PL-28); lawyer review of the whole Terms and Privacy Policy before open testing (M10c) | 12 | In progress: wording approved by the operator 2026-12-21 for v0.25.0, and 2026-12-22 for the integrity and credit purchase additions, 2026-12-23 for the protein target and allergen warning additions, and 2026-12-24 for AI catalog review (section 13) and typed targets switching to Automatic (section 5), v0.28.0, and 2026-12-28 for the privacy sentence on the damaged copy kept 30 days (QR-03), Terms unchanged, v0.29.0, and 2026-12-29 for the wheat bread sentence in section 5 (version date kept at 24 December), the restore copy, drinks in chat lookups and sign out on all phones, v0.30.0; lawyer review still pending before open testing. 2026-12-30: Terms reviewed unchanged for v0.31.0 on 2026-12-30 (operator); confirmed again after the release review fixes, and the admin email setting re-checked (operator). 2027-01-01: Terms (section 6 activity credit, material, version 1 January 2027) and the meal planning privacy paragraph approved for v0.33.0 (operator). 2027-01-02: Terms reviewed unchanged, and the privacy sentence on the entries sent with Change approved, for v0.34.0 (operator) |
| 14 | Listing text and graphics approved (PL-12..PL-15) | 23 | In progress: text and graphics are in the default store listing (checked 2026-12-27); the operator's approval is still to be recorded. 2026-12-30: the operator had the listing sent to Google with the closed test |
| 15 | Drive sync device acceptance on the build with the BK-14 fix, then set DS-24 enforced (`spec/drive-sync-acceptance.json`). Internal testing may go first (DS-24a relaxed 2026-12-17); closed testing waits for this. Done so far: checks 1 and 2 observed on v0.18.2; checks 3 to 7 open (check 4 needs a day-old backup, 6 an old build, 7 a second account) | 32 | In progress. 2026-12-30: operator tested backup, reinstall and restore repeatedly and starts the closed test on that (decisions 2026-12-30); the recorded checks stay open and are due before open testing |
| 16 | Nutrition Insights device and TalkBack acceptance; DS-Q1 web client Drive test | 34, 32 | Open |
| 17 | Cloudflare DNS cutover and Access confirmed (PB-08); PostgreSQL restore verified (PB-06); Tunnel health and Grafana alerts (PB-L1, PB-12) | 18, 21 | Open |
| 18 | Closed-test testers: 16 people listed outside the repo plus 3 in reserve (2026-12-16); all on Android. Open: confirm each is on Android 14 or newer (minSdk 34), a Pixel and a 4 GB phone are not yet identified; operator accepts recruiting more only if fewer than 12 can install. | 23 PL-25 | In progress (accepted as is). 2026-12-30: 0.31.0 sent for review on the closed track (Alpha, India) with only the operator as tester; add at least 12 testers before the 14 days can count |
| 19 | RSI (spec 33): nothing blocks the Play internal test; no production learning is enabled. Operator touchpoints later: approve the privacy and Terms wording for the learning telemetry before release (part of item 13); run the pending phone acceptance checks listed in spec 33 once; at enablement, a separate operator Anthropic key with its own spend limit for the worker (RSI-09), budgets, approving drafts in `/admin` (RSI-13/14), a production migration with a verified backup, and live Grafana and PostgreSQL acceptance. RSI-22..26 stay proof of concept only. | 33 | Open (later) |
| 20 | Domain move to `ahaarly.com` (spec 36): domain registered on Cloudflare 2026-12-17 (zone active, auto-renew on, expires 2027-12-17). Steps D1..D10 below; work them one at a time. | 36 | In progress (D1 done) |
| 21 | Automatic calorie goal (spec 41), before the release that ships it: (a) Play Console, App content, Health Connect permissions declaration: add the automatic daily calorie goal, worked out on the phone, to the stated use of weight, height, steps and active calories (HX-04, PL-19). No new permission is declared (CG-17). (b) Data safety: no new data type, because the readings stay on the phone; re-read the Health info and fitness info row's purpose, which now also covers the calorie target in the profile context sent to Claude (PL-16, CG-18). (c) Read and approve the Terms and Privacy Policy wording the developer adds (CG Terms impact) and decide CG-Q1 (material change and re-acceptance or not). | 41, 23 PL-16, PL-19 | Done 2026-12-22: (c) wording approved 2026-12-21; (a) the Health apps declaration already names the automatic calorie goal; (b) Data safety data types and answers updated (operator reported) |
| 22 | Play Integrity (spec 42, log-only): steps I1..I8 below. Nothing in the build waits for them; the app asks for no token and the server reports "Not configured" until I1, I3 and I4 are done. | 42 | In progress: I1..I4 and I7 done 2026-12-22; I5 done 2026-12-23; I6 (optional) and I8 remain |
| 23 | Play Billing credit packs (spec 43): steps B1..B13 below. Nothing in the build waits for them; no Buy credits shows and the server answers "purchases unavailable" until B4 and B5 are done and the admin switch is `testers` or `on`. | 43 | In progress: B4 to B7 done 2026-12-22; B2, B3 and B8 onwards wait for the release |
| 24 | Before the release that ships CG-23..CG-28: Play Console Health Connect permissions declaration, add to the weight and height text that they are also shown in Profile > Personal information. No new permission. | 41 CG-23, 23 PL-19 | Done 2026-12-23: the weight and height declaration text names Profile > Personal information |
| 25 | Before the release that ships the automatic protein target (spec 44): (a) read and approve the new Terms and Privacy wording (site/terms/ sections 5, 6, 18, 19 and What changed; site/privacy/ Health Connect), TM-05; (b) Play Console Health Connect permissions declaration: add the automatic protein target as a use of weight, height, steps and active calories; check the health apps declaration; (c) Data safety health row: daily calorie and protein targets in the profile context. | 44, 23 PL-16, PL-19 | Done 2026-12-23: wording approved, declaration saved, Data safety rows confirmed |
| 26 | Before the release that ships allergen warnings (spec 45): (a) read the allergen word table in spec 45 AW-10, including the Hindi and Indian words (AW-Q2); (b) approve the new Terms section 5 paragraph (TM-05); its lawyer review moved to before open testing (item 13, decisions 2026-12-23); (c) run `scripts/live_claude_check.sh` with the AW-21 scenario, because the prompt and a tool description changed (CL-05f); (d) check the Play health apps and health content declarations. | 45, 12 TM-05 | In progress: (a), (b) and (d) done 2026-12-23; (c) runs in the release preflight |
| 27 | Name the low-end reference phone for the speed measurements (QR-Q1) and keep it for the run before each release that touches start-up, chat, lists or images. | 47 QR-17 | Open. v0.29.0 (start-up and chat) released without the measurement: no phone is named and the benchmark is not built (operator, 2026-12-28). v0.30.0, v0.31.0 and the next release (operator, 2026-12-31) also go out without it, for the same reason. v0.33.0 too (operator, 2027-01-01), and v0.34.0 (operator, 2027-01-02) |
| 28 | Before the open beta (M10c): the SEC-21 security pass is done and its result is in `decisions.md`. A development session runs it; you confirm the Cloudflare, Tunnel and Access settings with it. | 40 SEC-21 | Open |
| 29 | Before the release that ships the 2026-12-29 build round: (a) read and approve the added Terms sentence on names that usually mean wheat (section 5, AW-10a) and the Privacy Policy lines on the copy kept 7 days after a restore (BK-31) and logged drinks in chat lookups (SK-67); (b) run the live Claude check, because the prompt changed (CL-05f); (c) deploy the backend, which **Sign out on all phones** needs (GA-13); (d) the phone checks listed below. | 11 RL-21, 12 TM-05 | In progress: (a) done 2026-12-29; (b) and (c) done with v0.30.0 (preflight on cc2f494f; release run 52574575579, Verify passed); (d) open, the operator runs them on the released build (operator, 2026-12-29) |
| 30 | Before the release that ships the 2027-01-01 activity credit (spec 41): (a) read and approve the new Terms section 6 wording; (b) read the "What changed" line and decide CG-Q4 (material or not; default material); the TM-05 review as usual. No Play Console change: no new permission, data type or use. | 41 CG-07, 12 TM-05 | Done 2027-01-01: (a) wording approved; (b) material (operator) |


## Hosted AI release path (operator goal 2026-12-16: one release with hosted AI, Terms and Play)

Goal: the next version ships hosted AI phase 1 (spec 24) to the site and to the Play internal
track. Spec 24's status says phase 1 is not release-ready; this is what remains. Owner
"Dev" means the development work (any session), "Operator" means you.

| # | What | Owner | State 2026-12-16 |
|---|---|---|---|
| R1 | Android cutover: every Claude call goes through `POST /api/ai/v1/messages` with the Ahaarly session; remove `ApiKeyStore`, the key field, Test key and Models API refresh (HA-01..HA-04); pin one model id per tier; per-request `Ahaarly-Request-Id` (CL-19/HA-10) | Dev | Implemented and CI green (2026-12-16, run `49825881889`); live acceptance pending |
| R2 | App flows: summary refresh after hosted replies (HA-15), `402` and pause errors (HA-71), Usage in credits with UL-06 USD UI removed (HA-72, UL-07), first-run offer of Redeem voucher or Skip (HA-70, ST-16), quick entries work with no credits (HA-07), Credits/Usage preview parity (LK-25) | Dev | Implemented and CI green (2026-12-16: CI `49825881889`, UI preview `49818314648`); live acceptance pending |
| R3 | Admin: user detail (HA-63) and service overview (HA-64); users list (HA-62) and limits and rate-card editors | Dev | Implemented and CI green (2026-12-16, backend/E2E job in `49818315126`); live acceptance pending |
| R4 | Terms for credits (HA-82): clauses 9 and 15 were drafted by the dev session and the review date set to 2026-12-16 without the operator reading them (TM-05 requires a human reading). Review the hosted-AI language and confirm the liability text | Dev drafts, Operator reads and approves | Updated in repository; operator review remains open |
| R5 | Privacy policy, in-app privacy page, RL-16 and Data safety for hosted AI (HA-83, PL-16) | Dev drafts, Operator approves | Site and in-app copy updated; operator review and Data safety confirmation remain |
| R6 | Architecture diagrams and README for the new data path Android, Ahaarly API, Anthropic (ARCH-01) | Dev, same change as R1 | Updated and CI green (2026-12-16); visual inspection and XML/SVG validation passed |
| R7 | Hosted Anthropic key in a dedicated workspace with a monthly spend limit, entered in `/admin` (HA-30) | Operator (item 8) | Done 2026-12-17 (operator entered the hosted key in `/admin`); R8 and R9 next |
| R8 | In `/admin`: confirm the rate card and limits, then create about 20 tester vouchers of 100 credits and one reviewer voucher (HA-44) | Operator (item 11) | Open, after R3 deploys |
| R9 | Live acceptance of phase 1 on the phone: redeem, typed meal, photo meal, credits drop, key rotation, global cap pause (spec 24 Acceptance) | Operator | Open, after R1 |
| R10 | Play gates: DS-24 device evidence and `enforced: true` (item 15), upload key valid from 18 Dec 12:25 (item 3), App content forms and listing (item 14), preflight with the Anthropic key (RL-21), first upload may need to be manual (PL-10) | Operator | Open |
| R11 | Clear CI, preflight, tag. Done 2026-12-16: preflight passed on `2ebff9b3` (including the live Claude check); `v0.18.0` tagged and released; all release jobs and Verify live release passed; the Play internal upload was skipped because DS-24 is not enforced | Dev then Operator | Done for the site and backend |

Release state 2026-12-16: v0.18.1 is live (v0.18.0 reached the server without the three hosted AI keys because they were environment secrets; v0.18.1 delivers them from repository secrets; the Android build needed one re-run after a Maven Central download error). v0.18.0 was live on the site and backend (hosted AI proxy, credits, vouchers).
Hosted AI answers "paused" until the operator enters the hosted Anthropic key in `/admin` and switches it on
(R7), then creates vouchers (R8) and runs one real meal on a phone (R9). Still open before Play: the Terms
and privacy reading by the operator (R4, R5), DS-24 device test and `enforced: true`, the upload key
becoming valid on 18 Dec 12:25, and the Play Console forms.

## Dependencies

The dormant-account deadline (11 Feb 2027) makes the first Play upload urgent: 2 to 5 and 15
come first, then 6 and 13 before the closed test.

## Domain move steps (spec 36)

Hard cutover (decisions 2026-12-17): the operator is the only user. Owner "Dev" means
development work (any session), "Operator" means you. Do them in order (DM-11). Never
store secrets here.

| # | What | Owner | State 2026-12-17 |
|---|---|---|---|
| D1 | Register `ahaarly.com` on Cloudflare Registrar (1 year, auto-renew on, zone Active) | Operator | Done |
| D2 | Cloudflare for `ahaarly.com` (DM-04): tunnel ingress, proxied apex record, `www` redirect, zone settings, APK cache rule, `ahaarly.com/telemetry/*` Worker route, and `ahaarly.com/admin*` added to the existing Access application (audience unchanged). Checked 2026-12-17: `/api/health`, `/latest.json`, `/`, `/privacy/`, APK download, `/telemetry/health` answer on the new host; `www` redirects; `/admin` answers 401 as on the old host | Dev through the Cloudflare connector | Done 2026-12-17 |
| D3 | Search Console: `ahaarly.com` Domain property verified (2026-12-17) (DM-05) | Operator | Done 2026-12-17 |
| D4 | Implementation commit: host in app, site, backend, scripts, workflows, tests, specs, README, Terms and privacy wording (DM-02, DM-07..10). Android, backend, telemetry and release-generator tests pass | Dev | Done 2026-12-17 (`61230d46`); not yet released |
| D5 | Telemetry Worker route: added through the API on 2026-12-17, and `telemetry/cloudflare.config.ts` now names it, so the next `npx cf deploy` keeps it and drops the old route (DM-04) | Dev | Done (route live; config deploys with the next Worker change) |
| D6 | Google Cloud (project `ahaarly`): consent screen home, privacy and terms links on `ahaarly.com`, `ahaarly.com` authorised (with `piyushdoorwar.com` kept), `https://ahaarly.com` added to the Web client's JavaScript origins (DM-05); both saved 2026-12-17. Watch whether brand verification restarts | Operator | Done 2026-12-17 (brand verification state to watch) |
| D7 | Release `v0.18.2` (run `49972460295`) green on 2026-12-17, including Verify live release on `ahaarly.com`; manifest serves 0.18.2 and the APK downloads from the site. The Play internal upload job was skipped as expected. The CL-05f live step skipped all tests in the preflight; fixed in `f430b0cc` (run it once with a real key before the next tag) | Dev and Operator | Done 2026-12-17 |
| D8 | Phone on `v0.18.2`: sign-in, chat and Terms link work (operator, 2026-12-17). Old host removed from Cloudflare the same day: tunnel ingress, DNS record, telemetry Worker route, APK cache rule, and the Access application now lists `ahaarly.com` only (audience and policy unchanged) (DM-03) | Operator and Dev | Done 2026-12-17 |
| D9 | Play Console: privacy policy URL set to `https://ahaarly.com/privacy/` (2026-12-17). Still to set before publishing: account deletion URL `https://ahaarly.com/delete-account`, listing website `https://ahaarly.com`, and the Terms link on the App content page (DM-06) | Operator | In progress (privacy URL done; rest before publishing) |
| D10 | Decide DM-Q1 (branded contact address) | Operator | Open |
| D11 | Optional and independent: transfer `piyushdoorwar.com` registration from GoDaddy to Cloudflare (unlock, authorization code, about 5 days, one extra year at renewal) | Operator | Deferred by the operator 2026-12-17: the GoDaddy registration has a 3-year term already paid, so transfer at its next renewal rather than pay again |
| D12 | Turn on HSTS for `ahaarly.com` (Cloudflare, SSL/TLS, Edge Certificates): 6 months (`max-age=15552000`), no subdomains, no preload. Applied 2026-12-24 through the Cloudflare connector after the operator's one-week wait and approval; the live site sends the header (DM-04) | Operator approved, Dev applied | Done 2026-12-24 |
| D13 | Google Cloud: old `https://ahaarly.piyushdoorwar.com` origin removed from the Web client and `piyushdoorwar.com` removed from the consent screen's authorised domains (DM-05). The Branding page on 2026-12-17 shows only `ahaarly.com` authorised, home, privacy and terms links on `ahaarly.com`, and "branding has been verified and is being shown to users" | Operator | Done 2026-12-17 |
| D14 | Submit `https://ahaarly.com/sitemap.xml` in Search Console | Operator | Done 2026-12-17 (operator submitted the sitemap in Search Console) |
| D15 | Email routing (DM-12): enabled on `ahaarly.com` 2026-12-17; the operator's inbox verified as destination; rules `piyush@`, `legal@`, `support@` and `privacy@` forward to it, no catch-all. A test sent from Outlook to `support@` arrived (the operator judged one address enough since all four rules were created identically; a test sent from the destination Gmail itself does not arrive, because Gmail drops the duplicate) | Dev and Operator | Done 2026-12-17 |
| D16 | Terms clause 24 and TM-01 now say `legal@ahaarly.com` (committed 2026-12-17; reaches the site with the next release; re-read clause 24 at the TM-05 review). Consent screen support email stays the operator's Google account address (Google offers only that or a managed Group, 2026-12-17). Operator still sets the Play Console listing contact to `support@ahaarly.com` when filling in the store listing | Dev done; Operator open | In progress (Play contact open) |
| P1 | Play Console app forms (draft, nothing sent for review), filled 2026-12-17 from spec 23: Government apps (no), Financial features (none), Health (nutrition and weight management), app category (Health & fitness), store contact (support email and website), app-level trader status (yes, inherited) with the Terms link, store listing name and short and full descriptions, privacy policy, Free price, merchant account. Data safety saved through step 2 (collects data, encrypted in transit, OAuth sign-in, deletion URL). Still open: Sign-in details (reviewer Google test account and a reviewer voucher; credentials are the operator's), Target audience (waits for Sign-in details), Content rating (operator agrees to IARC's terms, then PL-17 answers), Data safety steps 3 and 4 (data types per PL-16), listing graphics (PL-15a CI artifact), review of the listing text (checklist 14) | 23 PL-12..PL-19 | Forms done, checked in Play Console 2026-12-27: App content shows nothing needing attention and 11 completed declarations (Sign-in details, Target audience 18+ and Content ratings 21 Dec; Data safety 22 Dec; Health apps 23 Dec), and the default store listing has its text and graphics. Nothing is sent for review yet; that happens with the closed testing release. Closed track not set up: countries, testers and a release remain |

## Play Integrity steps (spec 42)

Log-only: nothing is blocked whatever these steps show. Owner "Operator" means you. Never put
the service account key file in the repo, a chat or a screenshot.

| # | What | Owner | State 2026-12-21 |
|---|---|---|---|
| I1 | Play Console > Ahaarly > **Protected with Play** > next to **Play Integrity API**, **Get started** > **Link Cloud project**: choose project `ahaarly` (number `362336860135`, **Default**; overrule to use another project, then use its number in I4 and create I3 there). Linking enables the Play Integrity API in that project. Read and accept the Play Integrity API Terms of Service if asked. | Operator | Done 2026-12-22 (project `ahaarly`, `362336860135`, linked) |
| I2 | Same page > **Manage** > **Change responses**: turn on the `MEETS_BASIC_INTEGRITY` and `MEETS_STRONG_INTEGRITY` device labels and **recent device activity**; leave device attributes, device recall, app access risk and Play Protect off (PI-Q2). Changes take effect immediately; the server ignores fields it does not know, so the order of I2 and the deploy does not matter. | Operator | Done 2026-12-22 (screenshot: basic and strong labels and recent device activity on, the rest off) |
| I3 | Google Cloud console, project from I1 > **IAM & Admin** > **Service accounts** > **Create service account** `ahaarly-play-integrity` (separate from `ahaarly-play-publisher`; no Play Console invitation). **Keys** > **Add key** > JSON. Google's Android page names no IAM role for decoding; if the first decode returns `403` in admin (PI-30), share the admin's Google error status here and we check the role then. Delete the downloaded file after I4. | Operator | Done 2026-12-22 |
| I4 | GitHub repository settings: secret `AHAARLY_PLAY_INTEGRITY_SERVICE_ACCOUNT_JSON` (the whole JSON file content) and variable `AHAARLY_PLAY_INTEGRITY_CLOUD_PROJECT_NUMBER` (`362336860135` or the I1 project's number). Both optional for releases (RL-07a); they reach the VM with the next deploy. | Operator | Done 2026-12-22 (repository secret and variable present; local key file deleted) |
| I5 | After the release that ships spec 42 and I1, I3, I4: `/admin` > Hosted AI > **Integrity** shows **Logging**. On a phone with the Play internal-track build, send one typed meal and redeem one voucher; your user detail shows two decoded records (expected `pass`). Share a screenshot without the voucher code. | Operator | Done 2026-12-23: on the Play build 2700, one voucher redemption and two AI requests decoded as `pass` (Play recognised, licensed, basic, device and strong integrity) |
| I6 | Optional: Play Console > Protected with Play > Play Integrity API: set up test responses for a tester account to see other outcomes; they show as "Test response" in admin. | Operator | Open |
| I7 | Before the release that ships spec 42: approve the Terms clause 9 and 10 additions and the Privacy Policy section (PI-50, PI-51; part of item 13), and update the Data safety form: "Device or other IDs" adds Fraud prevention, security, and compliance and becomes not optional. | Operator | Done 2026-12-22: wording approved by the operator; Data safety updated |
| I8 | Before the open beta (M10c): check daily decodes in admin; if the 7-day peak passes 6,000, file Google's quota request form (linked from the Play Integrity setup page, needs the linked project, up to a week) (PI-Q3). | Operator | Open |

## Play Billing steps (spec 43)

Nothing is sold until B4 and B5 are done and the admin switch (B10) is `testers` or `on`; the
switch starts at `off`. Owner "Operator" means you. Never put a service account key file or
the billing secret in the repo, a chat or a screenshot. Console menu names are as Google's
pages give them on 2026-12-21 and may move.

| # | What | Owner | State 2026-12-21 |
|---|---|---|---|
| B1 | Finish the payments profile (item 7): Play Console > **Settings** > **Payments profile** (opens Google Payments Center): PAN and bank payout details for the India account. Bank and PAN verification can take days, so do it first. GST registration waits for the CA (item 12). | Operator | In progress: PAN, bank details and KYC submitted 2026-12-22; waiting for verification |
| B2 | Release a build that contains the billing library (the release that ships spec 43) to the internal track. Google enables billing features in Play Console only after an app version with the library is uploaded to any track. | Dev, then Operator | Done 2026-12-23: v0.27.0 release run uploaded the AAB to internal testing |
| B3 | First: the cost measurement of spec 46 has passed (CM-12, CM-13, CM-14) and is recorded in `decisions.md`. Then: Play Console > Ahaarly > **Monetize with Play** > **Products** > **One-time products** (Google also calls them managed products) > create three: `credits_trial_30` "30 credits" (INR 100), `credits_200` "200 credits" (INR 500), `credits_500` "500 credits" (INR 1,000) (HA-51 defaults; overrule the prices here, no release needed). Description, for example: "Ahaarly AI credits. Use within N days of purchase. No cash value." N is each pack's own validity: 30, 60 and 90 days in that order (HA-51). One purchase option each, no offers, multi-quantity off, available in India (the open beta is India only). Activate them. Never reuse a product id for a different pack. | Operator | Open |
| B4 | Google Cloud console, project `ahaarly` > **IAM & Admin** > **Service accounts** > **Create service account** `ahaarly-play-billing` (separate from `ahaarly-play-publisher` and `ahaarly-play-integrity`), **Keys** > **Add key** > JSON. Then Play Console > **Users and permissions** > **Invite new users**: the service account's email, app access Ahaarly only, permissions to view app information **View financial data** and **Manage orders and subscriptions** (Google's Developer API setup page lists both for the Billing APIs). No release or admin permissions. The Google Play Android Developer API must be enabled in this project (item 4 confirmed it for the publisher's project; check it is the same project). | Operator | Done 2026-12-22 (account Active in Play Console, Ahaarly only: view app information, view financial data, manage orders and subscriptions; the last is listed as required by Google's Developer API setup page and also allows refunds) |
| B5 | GitHub repository settings: secret `AHAARLY_PLAY_BILLING_SERVICE_ACCOUNT_JSON` (the whole JSON file), secret `AHAARLY_PLAY_BILLING_SECRET` (generate once with `openssl rand -base64 32`; never regenerate after the first purchase, because unfinished purchases would become unreadable), and, after B7, variable `AHAARLY_PLAY_BILLING_RTDN_PUSH_EMAIL`. All optional for releases (RL-07a); they reach the VM with the next deploy. Delete the downloaded key file afterwards. | Operator | Done 2026-12-22 (both secrets and the push email variable set; local key file deleted) |
| B6 | Google Cloud console, project `ahaarly` > **Pub/Sub** > **Topics** > **Create topic** `play-billing`. On the topic's **Permissions**, add principal `google-play-developer-notifications@system.gserviceaccount.com` with role **Pub/Sub Publisher**. No separate license-test topic (**Default**). | Operator | Done 2026-12-22 (topic `play-billing`, Google's notification account is its Publisher) |
| B7 | Create service account `ahaarly-play-rtdn-push` (no key). Pub/Sub > **Subscriptions** > **Create subscription** on topic `play-billing`: delivery type **Push**, endpoint `https://ahaarly.com/api/play/rtdn`, **Enable authentication** with service account `ahaarly-play-rtdn-push` and audience `https://ahaarly.com/api/play/rtdn`, the longest message retention offered. Google requires the Pub/Sub service agent (`service-<project number>@gcp-sa-pubsub.iam.gserviceaccount.com`) to have **Service Account Token Creator** on `ahaarly-play-rtdn-push`, and you need a role with `iam.serviceAccounts.actAs` on it to create the subscription; grant them in IAM if the console asks. Put the push account's email in B5's variable. | Operator | Done 2026-12-22 (push account without a key; subscription `play-billing-push` active; 31 days retention, never expires, exponential backoff, 60 s acknowledgement deadline) |
| B8 | Play Console > Ahaarly > **Monetize with Play** > **Monetization setup** > **Real-time developer notifications**: enable, topic `projects/ahaarly/topics/play-billing`, content **Subscriptions, voided purchases, and all one-time products**, Save, then **Send test notification**. After the deploy that carries B5, `/admin` > Hosted AI > **Play Billing** shows the test notification's time. | Operator | Done 2026-12-23: enabled and saved with all one-time products; the test notification shows in admin |
| B9 | Play Console > **Settings** > **License testing**: add your own Google account and the closed testers who will test purchases. Their purchases use test cards and are free; an unacknowledged test purchase is refunded after 3 minutes, not 3 days. | Operator | Done 2026-12-23: the operator's own list saved as license testers, response `RESPOND_NORMALLY`; others are added when they test purchases |
| B10 | `/admin` > Hosted AI > **Play Billing**: set **Sell credit packs** to `testers` with the license testers' emails and a reason; check the tab shows **Testers only** and no missing parts. Then run the acceptance list (BL-85) with a license tester on the internal or closed track, and share screenshots without order numbers. | Operator | Open |
| B11 | Play Console > Ahaarly > **Protected with Play** > **Play Billing protection**: read the four items, turn on each one, and share their names here (BL-Q1). Leave **Test and release** > **App integrity** > **Store listing device checks** at "No integrity checks" (operator decision). | Operator | Open |
| B12 | Before sales open to everyone (M10c): the CA's GST view and retention (item 12); approve the Terms (clauses 9, 10, 15, 19) and Privacy Policy wording the developer adds (BL-71, BL-72; part of item 13); Data safety "Purchase history" with both purposes (BL-73); content rating "digital purchases" yes (PL-17); then set **Sell credit packs** to `on` with a reason. | Operator | In progress: Terms and Privacy wording approved and Data safety "Purchase history" declared 2026-12-22; the CA view, content rating and the switch to `on` remain |
| B13 | After the first real purchases: check the Play Billing tab once a week for unconsumed grants, `verify_failed`, unclaimed and unmatched voids; each should be empty. | Operator | Open (later) |

## Phone checks for the 2026-12-29 build round

Each was tested on the JVM, in the preview or on an emulator; these need a real phone.

1. **Food log:** remove an entry and a whole meal, tap Undo within 10 seconds; move a meal to yesterday;
   change an entry in Health Connect from another app and settle the difference.
2. **Chat:** edit a sent message and send it again; correct a drink by message; airplane mode shows the
   no-connection line; the keyboard and composer move together; the message bar and listening motion.
3. **App lock:** fingerprint and PIN, coming back after the camera, and removing the phone's screen lock.
4. **Theme:** Light, Dark and Device setting on system bars, sheets and dialogs.
5. **Back:** the gesture and the arrow on an editor with unsaved text, a sheet, and a page opened from chat.
6. **Share and shortcuts:** share one photo, six photos and text from Gallery and Chrome, with the app
   closed and open; the four icon shortcuts.
7. **Photos and files:** delete one chat photo, then all photos in Settings; open the food log
   spreadsheet in Excel and Google Sheets; undo a restore.
8. **Accounts:** **Sign out on all phones** with two phones, after the backend deploy; **Erase this phone**
   on a test install only.
9. **Editors:** half-typed text comes back after Android ends the app; a long paste is shortened; an
   unlikely number and a repeated log show their notes; "You already have" appears for a saved name.
10. **Clock and covered taps:** change the phone's date and time zone; use the app with TalkBack and
    with another app's bubble over a Save button.

## Phone checks for Change as a reply (FU-08..FU-13, built 2027-01-02)

1. Tap **Change...** on an old card with a newer entry of the same name, type "make it 2", and check
   that the review edits the old entry. No ID shows anywhere.
2. Type first, then tap **Change...**; switch cards; close the strip. Text and photos stay.
3. Attach, leave the app, end it from recents, and come back. The strip is still there.
4. Attach, remove the entry in the Food log, and go back to the chat. Send is off with the reason;
   Undo turns it on again.
5. Send in airplane mode, then **Retry** with a connection.
6. A card with several items: "the dal was half" changes only the dal.
7. TalkBack, 200% text, a long food name, light and dark, with the keyboard open.
8. An older message that showed "Selected entry reference(s)" now shows only the name and the words.
9. Attach, type "2 roti" and send: the entry changes and no new roti is logged.
10. Attach, then **Log a portion** on a My Food card: the strip goes.
11. Attach, then dictate, and add a photo: the strip stays.

## Phone checks for the chat at midnight (NC-01..NC-20, built 2027-01-02)

To try midnight by day, set the phone's clock by hand, then set it back to automatic.

1. Close the app at 23:55 and open it at 00:03: an empty chat for the new day. It is first in the
   menu, marked "Today", with no options. Leave it for another chat and come back.
2. Keep the app open over 00:00 with nothing typed: it moves to the new chat. Do it again with text
   typed: it stays, and "Adding to" with the day appears above the message box.
3. In yesterday's chat at 00:05, add a food with Select food, a scan, a label, quick entry and water,
   and send one to Claude. Each is on yesterday in the Food log. "I just had milk" is on today.
4. Type a message and attach a photo in yesterday's chat, then tap **Go to today**: both come along.
5. Leave a card of yesterday unsaved. Today's empty chat shows "has food not saved"; tap it and the
   review opens. Save, and the line is gone.
6. Log water from the Dashboard at 00:05 with yesterday's chat open: it is in today's chat.
7. The line above the message box with the keyboard open, at 200% text, in light and dark, and read
   out by TalkBack when it appears.
8. Live Claude check: `scripts/live_claude_check.sh` with a key, for the scenario that starts
   "NC-07 NC-08".
