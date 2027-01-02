# 23 Google Play launch

Status: Approved 2026-12-12. Every Play question is answered (PL-Q18..PL-Q20 settled the
last Data safety points, see [open-questions.md](open-questions.md)). Built: the `play`
flavor (PL-09). PL-10 internal-track upload workflow implemented; CI and live Play acceptance pending. Not complete: the CI acceptance of full navigation smoke tests (PL-26). PL-28 terms page and links implemented, awaiting operator wording approval, CI and live publication. The rest is Play Console and operator work, done when each
milestone (M8 to M11, [00 Product](00-product.md)) reaches it.

Ahaarly ships on Google Play next to the signed APK on the site. This spec collects what
Play needs: the Play build, review access, policy forms, the store listing, the closed
test and production. Decisions that change app behaviour live in the spec for that area
and are listed here.

## Decided elsewhere

| Question | Where it landed |
|---|---|
| PL-Q1 Public app, Play in scope | [00 Product](00-product.md): P-18, milestones M8 to M11, credits in M10b, open beta M10c |
| PL-Q2 First run without an API key | [04 Settings](04-settings.md) ST-16..ST-20; [14 Logging without AI](14-chat-interaction.md#logging-without-ai) QE-01..QE-07 |
| PL-Q12 Device coverage and testing | PL-24..PL-27 below |
| PL-Q13 Drive backup encryption | [09 Backup](09-backup.md) BK-11: no app-level encryption, disclosed |
| PL-Q14 When deferred items land | Account deletion and the Play build in M8; PB-L1 in M10c; PB-L2 after M11 ([00](00-product.md), [18](18-packaged-food-backend.md)) |
| PL-Q16 Cost shown to users | [10 Usage log](10-usage-log.md) UL-06..UL-08 |
| PL-Q4 Web link for account deletion | [19 Google sign-in](19-google-auth.md) GA-L4, GA-L5; the URL goes in Play Console's data deletion field |
| PL-Q5 Terms, health disclaimer, minimum age 18 | [12 Site](12-site-and-updates.md) SU-02 terms page; [07 Confirmation](07-confirmation.md) CF-14; [19 Google sign-in](19-google-auth.md) GA-05; [04 Settings](04-settings.md) ST-16; Play content settings and target audience 18+ |
| PL-Q6 In-app reporting of AI replies | [14 Reporting AI replies](14-chat-interaction.md#reporting-ai-replies-pl-q6) RP-01..RP-06 |
| PL-Q7 Health Connect permissions | Eight kept: [11 Release](11-release-and-repo.md) RL-15; [15 Health context](15-lookup-tools-and-health-context.md) HX-01, HX-02, HX-04, HX-07 |
| PL-Q11 Backend under load | [18 Backend](18-packaged-food-backend.md) PB-10..PB-12 |

## Review access (PL-Q3)

- PL-01 Play reviewers sign in with any verified Google account (GA-01); no special
  reviewer account exists in Ahaarly. The Play Console **App access** notes say so.
- PL-02..PL-05 are replaced by 24 HA-44 when spec 24 phase 1 ships: reviewers get one
  reviewer voucher (up to 10 redemptions, 30-day validity) in the App access notes only,
  created per review round and revoked after it; the steps become sign in, Settings >
  Credits > Redeem voucher, then log a meal. The text below applies until then.
- PL-02 Reviewers get an Anthropic API key from a separate Anthropic workspace used only
  for Play review, with a low monthly spend limit set in the Anthropic Console. The key
  appears only in the Play Console App access notes: never in the repo, the app, CI,
  logs or any spec. *(Hard rule, CL-15.)*
- PL-03 The App access notes give the steps: sign in with Google, open Settings > AI setup
  and paste the key, then type "2 rotis and dal" or photograph a meal and confirm the
  review. They also mention quick entries ("250 ml water") that work without the key.
- PL-04 After each review round the key is revoked and a new one created for the next
  submission. The date of each rotation is logged in `decisions.md`, never the key.
- PL-05 The review key covers the internal and closed-test reviews. From the open beta
  (M10c), which ships with credits (M10b), starter credits (HA-06) replace it and
  PL-02..PL-04 retire. There is no demo mode with canned AI replies. Why: reviewers should see what users
  get, and a fake mode is extra code to maintain.

## Google sign-in consent screen (PL-Q8)

- PL-06 Brand verification of the OAuth consent screen in Google Cloud project
  `362336860135` is complete before the closed test (M10): app name **Ahaarly**, the app
  logo, a support email, `ahaarly.com` (spec 36 DM-05) and `piyushdoorwar.com` verified in Google Search Console (DNS
  record in Cloudflare), and the privacy policy (`/privacy/`) and terms (`/terms/`) links
  on that domain.
- PL-07 The only Google API scope beyond sign-in is `drive.appdata` (BK-10), which Google
  lists as non-sensitive, so full OAuth app verification is not needed. Ahaarly never
  requests wider Drive or other Google scopes; adding one is a spec change first.
- PL-08 Before each Play submission, re-check the scope categories shown in the Cloud
  Console and record the date and result in `decisions.md`.

## Build, signing and upload (PL-Q9)

- PL-09 The `play` flavor (UP-09) is the Play build. Its signing follows RL-14: the
  existing release key is Play's app signing key, and a separate upload key signs the
  AAB. Enrolling the existing key happens once, when the app is created in Play Console. Play then registers that key as the upload key too, so request an upload key reset to the separate upload key's certificate (it takes effect in about two days) before the first CI upload.
- PL-10 Internal testing may start before DS-24 passes (DS-24a, relaxed 2026-12-17, with
  `internal_track_before_acceptance` in the evidence file); the gate must be enforced with
  passing evidence before promotion to closed testing (PL-11). On each release tag, the release workflow uploads the signed `play` AAB to Play's
  **internal testing** track through the Google Play Developer API, using a Play Console
  service account with release rights for Ahaarly only. Its key is a GitHub secret in the
  `production` environment, never in the repo or logs. Release notes come from the same
  text as the site release (SU-05). Check the current API and any upload action's
  release page before choosing; pin it in the workflow.
  Implementation: release.yml checks DS-24 on the tagged revision and skips Play unless
  the gate is enforced or the internal-track flag is set. After site verification it checks the signed AAB
  checksum, reuses the website release notes (limited to 500 characters per locale),
  and uses the pinned upload action v1.1.5 for the internal track only. Configure
  `AHAARLY_PLAY_SERVICE_ACCOUNT_JSON` in the production environment after Play Console
  app creation, signing enrollment and any required first manual upload; the internal-track
  rule above applies to that manual upload too. CI cannot certify a live Play upload without
  operator setup. No automatic promotion.
- PL-11 Promotion from internal to closed testing and to production is a manual step in
  Play Console. CI never promotes. The site release and the internal upload use the same
  tag, so both stores show the same version.

## Store listing and Play Console forms (PL-Q10)

Draft for review. Nothing here goes into Play Console until the operator approves it.
Re-read each Play Console form when filling it in; the questions change.

### Listing

- PL-12 **App name:** Ahaarly. **Category:** Health & Fitness. **Contact:** a support
  email and `https://ahaarly.com`. **Privacy policy:** `/privacy/`. No ads.
- PL-13 **Short description** (80 characters at most; this draft is 76):

  > Log Indian meals by chat or photo and save every nutrient to Health Connect.

- PL-14 **Full description** (draft; no emojis, no ranking or "best" claims, which Play
  does not allow):

  > Ahaarly is a food log you talk to. Type "2 rotis, dal and a bowl of rice" or take a
  > photo of your thali, and Ahaarly estimates calories, protein, carbs, fat and the
  > other nutrients Health Connect accepts. You check every figure before anything is
  > saved, then Ahaarly writes it to Health Connect, where other health apps can read it.
  >
  > What you can do:
  > - Log meals and drinks by typing, speaking or taking a photo.
  > - Scan a packaged food's barcode, or photograph its label to read the nutrition
  >   table.
  > - Save foods you eat often and log them again in one tap.
  > - See today's and this week's totals against your own targets.
  > - Log water and other drinks, and track your daily fluids.
  > - Simple entries such as "250 ml water" or "lunch 600 kcal" work without AI.
  > - Back up to your own Google Drive.
  >
  > AI estimates use Claude, by Anthropic, paid for with credits you buy in the app.
  > No Anthropic account needed.
  >
  > Your meals, chats and photos stay on your phone. What you send for an AI estimate
  > passes through Ahaarly's server to Anthropic and is not stored by Ahaarly. The server
  > keeps your account, basic profile, credit balance and usage counts.
  >
  > Nutrition figures are estimates, not medical advice. Ahaarly is for adults (18+).

- PL-15 **Graphics:** the app icon (512 x 512), a feature graphic (1024 x 500), and six
  phone screenshots: a day's chat with a meal estimate, the review table before Health
  Connect, a barcode result, the dashboard, My Foods, and the drink sheet. All from the
  local UI preview (`ui-preview/`) with invented foods and numbers (RL-11); never from a
  real device log.
- PL-15b **Screenshot design.** Each phone screenshot is a framed marketing image at
  1080 x 1920, not a bare app capture. Why: the screenshots decide whether a visitor
  installs, and a bare capture does not say what the screen is for.
  - **One short headline per screen**, five words or fewer, no paragraph and no
    sub-copy: "Type or snap your meal" (chat estimate), "You check every figure"
    (review), "Scan any packaged food" (barcode), "Your day at a glance" (dashboard),
    "Favourites in one tap" (My Foods), "Log water and drinks" (drink sheet). No
    ranking or "best" claim, no medical or weight-loss promise, no emoji, no rating
    badge (there are no ratings yet; never invent one).
  - **A large phone, cropped by the bottom edge**, so the app screen is readable at
    thumbnail size. The capture is the same preview image as before, in a plain
    rounded device outline with no real handset brand.
  - **Dark mode throughout (operator 2026-12-21):** the app captures are taken in the
    preview's dark theme, and the frame, the feature graphic and the wave use a deep
    green dark palette with the dark-theme accent (`#3CC27A`). Why: the operator wants a
    dark, premium look that stands out in the Play carousel. The app icon is unchanged:
    Play shows it on its own tile, and it is the brand mark.
  - **Solid colours, no stacked gradients:** one deep green behind white headline text,
    the phone on top with a light outline so a dark screen does not melt into the
    background. One calm shape (a soft green wave) flows across all six screenshots as
    a single drawing cut into six slices, so they read as one set in the Play carousel.
  - **Strongest screens first:** the order is the PL-15 order, and the first two carry
    the product's promise (estimate, then review before saving).
  - The **feature graphic** uses the same dark palette and treatment: the
    wordmark and promise at the left, a larger estimate card at the right, text at least
    32 px so it stays legible at the small size Play shows.
  Terms impact: none; listing graphics add no feature, data flow or service. Architecture
  impact: none.
- PL-15c **Screenshots are polished at capture time, not in the app (operator
  2026-12-21).** The listing must look right without waiting for an app release, and
  must not change every time the app does. So `store-graphics-browser.cjs` applies small
  cosmetic corrections to the preview while it captures, and the app itself is not
  touched. Why: the screenshots are the first thing a visitor sees, and layout flaws in a
  screen the listing depends on cost installs. Current corrections: tick marks vertically
  centred in the drink chips; the review table narrowed to the columns that fit the sheet,
  with wrapped headers; the chat thread scrolled to the top with step summaries,
  timestamps, the jump button and "Save to My Foods" rows hidden, so the estimate and its
  Review and save button are fully visible; the barcode screen without the "already in My
  Foods" notice and the refresh button; the dashboard without the Today / Last 7 days strip
  and with a clear gap under the header; the drink sheet without the date and time fields
  (the preview shows the date as DD/MM/YYYY under a YYYY-MM-DD label). Each correction
  hides or restyles only; none adds content, figures or a feature the app does not have.
  Real app fixes for the same flaws are tracked in `spec/open-questions.md`, not here.
  Terms impact: none. Architecture impact: none.
- PL-15a **How the graphics are made.** `ui-preview/store-graphics-browser.cjs` renders
  all eight files in CI, in the **Play store graphics** workflow (run by hand, and on any
  change to the preview or the graphic sources). The six screenshots come from the
  preview's 360 x 640 device in dark mode at 3x, so each is 1080 x 1920, from the seeded
  demo account only, in an Indian locale and time zone, with seeded foods that carry another
  company's brand left out (a listing shows no third-party trademarks). The icon is `ui-preview/store/play-icon.svg`: the launcher mark
  (`ic_launcher_foreground` on `ic_launcher_background`) cropped to the adaptive icon's
  visible area and drawn full-bleed, because Play rounds the corners itself. The feature
  graphic is `ui-preview/store/feature-graphic.svg`, in the site's colours and type, with
  the short description's wording. The PNGs are a workflow artifact that the operator
  downloads and uploads in Play Console; they are not committed. Why: committed PNGs
  would each need a pinned checksum (RL-10) and go stale with every UI change, while the
  sources stay reviewable as text. The script fails if a screenshot shows a page error or
  a size other than Play's. Terms impact: none; listing graphics add no feature, data
  flow or service. Architecture impact: none (a CI artifact, no deployed component).

### Data safety answers

- PL-16 Draft answers, from RL-16 and the specs named. "Collected" means sent off the
  phone; data only processed on the phone is not declared. All transfers use HTTPS. Users
  can request deletion in the app and on the web (GA-L1..GA-L5).

  | Data type (Play) | Collected | Shared | Why | Optional | Source |
  |---|---|---|---|---|---|
  | Name, email address, user IDs | Yes | No | Account management | No (sign-in required) | GA-02 |
  | Health info, fitness info (nutrition, weight, height, steps, active calories) | Yes | No | App functionality: sent to Claude only in a lookup the user's question triggers, and the daily calorie and protein targets in the profile context (automatic ones are worked out on the phone; only their numbers are sent, CG-18, 44 PT-19) | Yes | HX-02, LT-01, HX-05, 41 CG-18 |
  | Photos | Yes | No | App functionality: meal photos, and pack and label photos when the text read on the phone is not enough | Yes | DC-10, LR-08, LR-12, LR-14 |
  | Other in-app messages (chat text) | Yes | No | App functionality: sent to Claude to estimate food | No | 06 |
  | Other user-generated content (product data, AI reply reports) | Yes | No | App functionality, fraud prevention | Yes | SC-07, RP-03 |
  | Purchase history | Yes | No | App functionality: credit balance; Fraud prevention, security, and compliance: refunds and clawback | Yes (only people who buy) | HA-83, 43 BL-73 |
  | Crash logs, diagnostics, other app performance data | Yes | No | Analytics | Yes (Diagnostics and usage switch) | OB-05, OB-06 |
  | App interactions | Yes | No | Analytics | Yes | OB-06 |
  | Device or other IDs (random install ID) | Yes | No | Analytics | Yes | OB-05 |
  | Audio (voice or sound recordings) | Yes | No | App functionality: dictation, when the phone's speech service processes it online; processed ephemerally, never received or stored by Ahaarly | Yes | RL-16, 14 Mic dictation |

  DS-23: optional Google Drive backup copies chats, entries (nutrition and hydration),
  My Foods, profile and backed-up settings, usage records and retained photos into
  the user's hidden Drive storage within minutes of changes, including on mobile data
  after the initial automatic unmetered snapshot. Manual Back up now may use mobile
  data. Photos follow in-app retention; kept restore points can retain older copies
  until they expire. No app-level encryption. API keys, authentication tokens and
  Health Connect records/device-specific sync state are excluded. Disconnecting stops
  transfers, and Delete backups from Drive removes the Drive copies. Review these
  optional app-functionality transfers and the applicable service-provider/user-directed
  transfer exceptions when completing the actual Data safety form.

  Settled 2026-12-12 (PL-Q18..PL-Q20):
  - Chat text, photos and health lookups that reach Anthropic are **collected, not
    shared**. With the user's own key, the user starts each transfer to a provider they
    chose; with credits, Anthropic is Ahaarly's service provider. Re-read Play's
    definition of sharing and its exceptions when filling in the form; if they no longer
    fit, that is a spec change before submitting. With hosted AI (spec 24) all of it
    passes through Ahaarly's server, which stores none of it (HA-16): check whether
    that counts as processed ephemerally, and add purchase history and per-account usage
    counts as collected and linked (HA-83).
  - Audio is declared (row above) even though the phone's speech service, not Ahaarly,
    handles it. Why: over-declaring costs a line on the listing; under-declaring can cost
    a rejection.
  - Barcodes sent for catalog lookup are not linked to the user (RL-16) and need no
    entry. Product data a user shares is covered by "Other user-generated content".

  Play Integrity (spec 42 PI-51, from the release that ships it): "Device or other IDs"
  adds the purpose Fraud prevention, security, and compliance and becomes not optional,
  because the Play build sends a device attestation token with every AI request and voucher
  redemption. Operator checklist I7.

### Content rating and audience

- PL-17 **Content rating (IARC questionnaire):** no violence, sexual content, profanity,
  drugs, alcohol or tobacco references beyond food logging, no gambling, no location
  sharing, no user-to-user communication. Answer yes to digital purchases (credits).
  Answer honestly any question about AI-generated content or a chatbot: Ahaarly has one,
  with in-app reporting (RP-01). Expected result: a general-audience rating with in-app
  purchases noted.
- PL-18 **Target audience and content:** 18 and over only (PL-Q5), so the Families
  policy does not apply. Not designed for children. No ads; not a news, government or
  financial app.
- PL-19 **Health declarations:** the Health Connect permissions declaration (HX-04,
  PL-Q7; it names the automatic calorie goal as a use of weight, height, steps and active
  calories, 41 CG-17, that weight and height are also shown in Profile, 41 CG-23, and the automatic protein target as a use of the same four, 44 PT-22, operator checklist items 21, 24 and 25) and Play's health apps declaration, stating that Ahaarly is a nutrition log, not
  a medical device, and gives no diagnosis or treatment.

## Before the closed test (M10)

- PL-28 **The terms page is live before the closed test.** `/terms/` (SU-02) is published
  and linked from the sign-in screen (GA-05), Settings (spec 04) and the footer of every
  site page before the first upload to the closed track. The operator writes or approves
  the text before it is published. A lawyer's review of the Terms and Privacy Policy comes before open
  testing (M10c, SU-02). Why: closed testers are real users who agree to the terms at sign-in (GA-05), so
  the page they agree to must exist. *(test: e2e for `/terms/` and the footer link)*

## Open beta (M10c)

- PL-20 After the closed test, Ahaarly goes to Play's **open testing** track before
  production: anyone in India can join from the store listing, Play marks it as early
  access, and feedback reaches the developer privately instead of as public ratings.
  Check when setting it up whether the closed-test requirement for new personal accounts
  must be met first, and the smallest tester cap Play allows.
- PL-21 Availability is India only, in both open testing and production, until another
  market is chosen (spec 00).
- PL-22 Open testing has a maximum number of testers, set at or above the server's
  account cap (GA-09), so the server cap is what actually limits sign-ups and the waitlist
  (GA-10) handles the rest. Raising either is a manual operator decision.
- PL-23 Promotion to production (M11) happens when the load test (PB-11), alerts, review
  time for catalog drafts and reports, and the starter-credit budget all show room for
  more users. The account cap stays in place after production.

## Device coverage and testing (PL-Q12)

- PL-24 Every upload to a Play test track gets Play's **pre-launch report**. It is read
  before each promotion (internal to closed, closed to open, open to production); crashes,
  ANRs and serious accessibility findings block the promotion until fixed or explained in
  `decisions.md`.
- PL-25 Closed-test testers are recruited to cover phones common in India: at least one
  each of Samsung, Xiaomi or Redmi, Realme or Oppo, and a Pixel, plus one phone with
  4 GB of memory or less and one on the oldest Android version the app supports. The
  tester list stays outside the repo.
- PL-26 CI runs a small set of UI smoke tests on an Android emulator for each pull to
  `main`, with invented data and fakes for Google sign-in, Health Connect and Claude:
  sign-in screen to chat; "250 ml water" to the review card to saved (QE-01); adding a
  food in My Foods; a backup export. Keep the set small and stable; it guards the main
  paths, not every screen. Check the current emulator and test library releases when
  adding them; pin in `gradle/libs.versions.toml`. *(test)*
  Implementation: CI provisions a headless API 34 emulator for Play debug. The initial
  component-level smoke suite uses production Compose screens, real in-memory Room
  repositories, and isolated callbacks (no Google, Claude, Drive or Health Connect network).
  A second instrumentation test launches MainActivity and navigates sign-in, chat review,
  My Foods and backup. The fake Credential Manager/backend and document destination exist
  only in the instrumentation APK. Real Google account/provider and system document picker
  acceptance remain device checks, not smoke-suite dependencies. CI acceptance pending.
- PL-27 Before each promotion, run the release checks in each spec on the developer's
  phone, and before production review the open beta's crash-free rate and ANRs (spec 21,
  OB-L7).
