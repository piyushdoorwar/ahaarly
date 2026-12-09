# 23 Google Play launch

Status: Draft. Filled in one decision at a time from the Play questions (PL-Q2..PL-Q16 in
[open-questions.md](open-questions.md)). Approved once those are answered; that is the
first step of milestone M8 ([00 Product](00-product.md)).

Ahaarly ships on Google Play next to the signed APK on the site. This spec collects what
Play needs: the Play build, review access, policy forms, the store listing, the closed
test and production. Decisions that change app behaviour live in the spec for that area
and are listed here.

## Decided elsewhere

| Question | Where it landed |
|---|---|
| PL-Q1 Public app, Play in scope | [00 Product](00-product.md): P-18, milestones M8 to M11, credits in M10b |
| PL-Q2 First run without an API key | [04 Settings](04-settings.md) ST-16..ST-20; [14 Logging without AI](14-chat-interaction.md#logging-without-ai) QE-01..QE-07 |
| PL-Q4 Web link for account deletion | [19 Google sign-in](19-google-auth.md) GA-L4, GA-L5; the URL goes in Play Console's data deletion field |
| PL-Q5 Terms, health disclaimer, minimum age 18 | [12 Site](12-site-and-updates.md) SU-02 terms page; [07 Confirmation](07-confirmation.md) CF-14; [19 Google sign-in](19-google-auth.md) GA-05; [04 Settings](04-settings.md) ST-16; Play content settings and target audience 18+ |
| PL-Q6 In-app reporting of AI replies | [14 Reporting AI replies](14-chat-interaction.md#reporting-ai-replies-pl-q6) RP-01..RP-06 |
| PL-Q7 Health Connect permissions | Eight kept: [11 Release](11-release-and-repo.md) RL-15; [15 Health context](15-lookup-tools-and-health-context.md) HX-01, HX-02, HX-04, HX-07 |

## Review access (PL-Q3)

- PL-01 Play reviewers sign in with any verified Google account (GA-01); no special
  reviewer account exists in Ahaarly. The Play Console **App access** notes say so.
- PL-02 Reviewers get an Anthropic API key from a separate Anthropic workspace used only
  for Play review, with a low monthly spend limit set in the Anthropic Console. The key
  appears only in the Play Console App access notes: never in the repo, the app, CI,
  logs or any spec. *(Hard rule, CL-15.)*
- PL-03 The App access notes give the steps: sign in with Google, open Settings > AI setup
  and paste the key, then type "2 rotis and dal" or photograph a meal and confirm the
  review. They also mention quick entries ("250 ml water") that work without the key.
- PL-04 After each review round the key is revoked and a new one created for the next
  submission. The date of each rotation is logged in `decisions.md`, never the key.
- PL-05 The review key covers the internal and closed-test reviews. From the production
  release (M11), which ships with credits (M10b), starter credits (HA-06) replace it and
  PL-02..PL-04 retire. There is no demo mode with canned AI replies. Why: reviewers should see what users
  get, and a fake mode is extra code to maintain.

## Google sign-in consent screen (PL-Q8)

- PL-06 Brand verification of the OAuth consent screen in Google Cloud project
  `362336860135` is complete before the closed test (M10): app name **Ahaarly**, the app
  logo, a support email, `piyushdoorwar.com` verified in Google Search Console (DNS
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
  AAB. Enrolling the existing key happens once, when the app is created in Play Console.
- PL-10 On each release tag, the release workflow uploads the signed `play` AAB to Play's
  **internal testing** track through the Google Play Developer API, using a Play Console
  service account with release rights for Ahaarly only. Its key is a GitHub secret in the
  `production` environment, never in the repo or logs. Release notes come from the same
  text as the site release (SU-05). Check the current API and any upload action's
  release page before choosing; pin it in the workflow.
- PL-11 Promotion from internal to closed testing and to production is a manual step in
  Play Console. CI never promotes. The site release and the internal upload use the same
  tag, so both stores show the same version.
