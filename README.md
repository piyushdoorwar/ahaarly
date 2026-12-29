# Ahaarly

Ahaarly is a local-first Android nutrition, hydration and meal-planning assistant. Log food or drinks in chat, attach a meal photo, scan a barcode or capture a nutrition label, review the proposed entries, and optionally sync them to Health Connect. The app also provides My Foods, daily and seven-day dashboards, meal plans, and food preferences.

The phone owns the personal food log and chat history. Google sign-in authenticates access to the shared catalog, account, and hosted AI services; opt-in Google Drive backup preserves personal data in the user's own Drive. On `main`, every Claude call routes through Ahaarly's hosted AI proxy with the user's Ahaarly session and credits (spec 24 phase 1; deployment, operator key/voucher setup, Terms review and live acceptance pending). The backend is not a personal nutrition database.

This README describes the architecture in `main`. The [release manifest](https://ahaarly.com/latest.json) identifies the publicly offered Android version; new code in `main` is not necessarily deployed or device-accepted. See the [specification index](spec/README.md) for feature-level acceptance status.

## Quick links

| Open | What to check |
| --- | --- |
| [Ahaarly website](https://ahaarly.com/) · [APK downloads](https://ahaarly.com/releases/) · [Privacy policy](https://ahaarly.com/privacy/) | The live site and the Android build offered for download. |
| [Release manifest](https://ahaarly.com/latest.json) | The version, APK URL, checksum and `min_supported` floor the backend reads. The app no longer reads it (UP-12); installed v0.22.x site builds still do to reach the first build without an updater. |
| [API health](https://ahaarly.com/api/health) · [API admin](https://ahaarly.com/admin) | PostgreSQL readiness and the Access-protected operator console: catalog, review, accounts, reports, deletion requests and the gated learning view. |
| [Telemetry health](https://ahaarly.com/telemetry/health) · [Cloudflare telemetry Worker](https://dash.cloudflare.com/eac1a135b1dfe709e3d8ad2371b84f15/workers/services/view/ahaarly-telemetry/production) | Check the telemetry route. Open **Observability** on the Worker for logs, errors, and invocation details. |
| [Grafana Android](https://epiclatte2878.grafana.net/d/ahaarly-android-obs) · [Grafana backend](https://epiclatte2878.grafana.net/d/ahaarly-backend-obs) | Android usage, crash-free installs, Health Connect activity and anonymous AI execution/review metrics. Backend covers the VM, .NET, PostgreSQL, API traffic and barcode catalog. [Operational overview definition](telemetry/grafana/ahaarly-overview.json) and additional audience dashboards are in the repo; see [telemetry setup](telemetry/README.md) for live import and remaining data-source dependencies. |
| [Cloudflare zone](https://dash.cloudflare.com/eac1a135b1dfe709e3d8ad2371b84f15/ahaarly.com) · [Cloudflare dashboard](https://dash.cloudflare.com/eac1a135b1dfe709e3d8ad2371b84f15) | DNS and edge analytics for `ahaarly.com`. Use **Networking → Tunnels** for the Lightsail connection and **Zero Trust → Access** for the admin policy. |
| [AWS Lightsail](https://lightsail.aws.amazon.com/ls/webapp/home/instances) · [Systems Manager](https://ap-southeast-2.console.aws.amazon.com/systems-manager/home?region=ap-southeast-2) · [S3](https://s3.console.aws.amazon.com/s3/buckets?region=ap-southeast-2) · [CloudFormation](https://ap-southeast-2.console.aws.amazon.com/cloudformation/home?region=ap-southeast-2#/stacks) | Production is in Sydney (`ap-southeast-2`). Use [AWS Settings](https://settings.aws.com/) for project access and billing. Lightsail hosts the site, API, and database. Systems Manager runs deployments, S3 stores deploy bundles and PostgreSQL backups, and CloudFormation defines the supporting resources. |
| [GitHub Actions](https://github.com/piyushdoorwar/ahaarly/actions) · [GitHub Releases](https://github.com/piyushdoorwar/ahaarly/releases) | CI and production rollout status, signed APKs and AABs, and release checksums. |
| [Google Auth Platform](https://console.cloud.google.com/auth/clients) · [Claude Console](https://console.anthropic.com/) | Google OAuth clients for sign-in and Drive, plus Anthropic API keys and usage. |

## Repository layout

| Folder | What it holds |
| --- | --- |
| [`spec/`](spec/README.md) | The source of truth: requirements, decisions, and open questions. Every change starts here. |
| [`app/`](app/) | The Android app (Kotlin, Jetpack Compose). Pure logic in `core/` is tested on the JVM. |
| [`ui-preview/`](ui-preview/README.md) | A local HTML prototype of the Android screens, used to try design changes before building them. |
| [`backend/`](backend/README.md) | .NET API, identity and catalog, admin/MCP, isolated AI learning foundations, tests and AWS deployment. |
| [`site/`](site/) | The public website, release pages, and privacy policy, served by the API. |
| [`telemetry/`](telemetry/README.md) | Cloudflare Worker, telemetry validation and scrubbers, and Grafana dashboard definitions. |
| [`docs/architecture/`](docs/architecture/) | Editable draw.io sources, self-contained SVG exports, and diagram maintenance notes. |
| [`shared/`](shared/) | Shared versioned label-insight rules and golden test vectors consumed by Kotlin and .NET. |
| [`scripts/`](scripts/) | Repository tools: the public guard, the release keystore helper, and a database upgrade test. |
| [`.github/`](.github/) | CI and release workflows, with their helper scripts and tests. |

## Architecture

### Application and production infrastructure

The following diagram shows the deployed service topology and the application paths implemented on `main`. See the feature status below for capabilities still awaiting a release or physical-device acceptance.

![Ahaarly product and platform architecture](docs/architecture/ahaarly-platform.svg)

[Open full-size SVG](docs/architecture/ahaarly-platform.svg) · [Editable draw.io source](docs/architecture/ahaarly-platform.drawio)

<details>
<summary>Detailed Mermaid reference (all service connections)</summary>

```mermaid
flowchart TB
    User["Android user"]
    Operator["Operator browser / MCP client"]
    Mailbox["Operator mailbox · verified forwarding destination"]
    Visitor["Website visitor"]

    subgraph Device["Android · local-first trust boundary"]
        UI["Compose UI · chat, My Foods, dashboard, meal planner"]
        Core["Kotlin skills · OCR / barcode, local chat proposals, tool validation and review"]
        Data["Room · private log, chats, foods, plans / preferences, usage · damaged database kept aside 30 days after a restore (QR-03) · copy from before a restore kept 7 days (BK-31)"]
        Keys["DataStore · Tink / Android Keystore · scoped credits display cache"]
        Sync["WorkManager · incremental Drive backup · local water reminder check (DH-30)"]
        UI <--> Core
        OtherApps["Other apps on the phone"] -->|"share sheet · content:// images and plain text only · size checked · joins today's draft, nothing sent (DC-19)"| UI
        Core <-->|"Local proposals, including no-AI barcode scans"| Data
        UI --> Keys
        Data <--> Sync
    end

    User --> UI
    UI <-->|"play flavor only · In-App Updates API · every new version is a required immediate update · nothing sent to Ahaarly"| PlayUpdate["Google Play on the phone"]
    Core -.->|"play flavor only · Play Integrity standard token per hosted AI request / voucher redemption (PI-01..PI-03) · log-only, only while the credits summary says logging"| PlayServices["Google Play services on the phone · Play Integrity"]
    UI -.->|"play flavor only · Play Billing Library · Buy credits sheet and Google's purchase screen · shown only while the credits summary carries playBilling (spec 43)"| PlayBuy["Google Play billing on the phone"]
    Core <-->|"Permissioned reads and confirmed writes"| HC["Android Health Connect"]
    UI <-->|"Google identity"| Google["Google sign-in"]
    Sync <-->|"Opt-in segments, snapshots and photos"| Drive["User's Google Drive appDataFolder"]

    subgraph CF["Cloudflare edge"]
        Edge["DNS / HTTPS / routing"]
        Access["Zero Trust Access · admin and MCP"]
        Worker["Telemetry Worker · /telemetry/* · Durable Object 80k points/day Android budget · rate limit 6/min per IP"]
        MailRt["Email Routing · legal@, support@, privacy@ · receive only"]
        Engine["Workers Analytics Engine"]
        Logs["Workers Logs"]
        Edge --> Access
        Edge --> Worker
        Worker --> Engine
        Worker --> Logs
    end

    Core <-->|"Session-authenticated account / catalog APIs · chat catalog search by food name (SC-28)"| Edge
    UI -->|"POST /api/v1/auth/nonce before Google sign-in, also web delete-account page"| Edge
    MailRt -->|"Forward inbound mail"| Mailbox
    UI -.->|"HA-15 summary / HA-41 voucher code + Terms version · API routes deployed, hosted AI paused until the key is set · play flavor adds Ahaarly-Integrity-* headers (PI-13) · play flavor posts purchase tokens to /api/credits/play/purchases (BL-30)"| Edge
    UI -->|"Explicit reply reports"| Edge
    UI -->|"Scrubbed app diagnostics and anonymous AI summaries"| Worker
    Visitor --> Edge
    Operator --> Access

    subgraph AWS["AWS Lightsail · Sydney · Docker Compose"]
        Tunnel["cloudflared tunnel connector"]
        API["◆ .NET 10 API · public site and release files"]
        Identity["Account, session, admission, report and deletion services · single-use auth nonce"]
        Caches["In-process caches · auth nonces, voucher / catalog draft / admin form idempotency, health probe 5s"]
        Catalog["Barcode lookup · reviewed catalog and draft intake"]
        Admin["Protected admin · catalog review / accounts / reports / MCP"]
        HostedAI["Hosted AI / credits · deployed, paused until the hosted key is set (spec 24)"]
        Billing["Play Billing · purchase verify / grant / consume · RTDN worker, retry job, daily voided poll · not configured until the operator steps (spec 43)"]
        Integrity["Play Integrity capture · bounded in-process queue (1,000) · decode worker (2 at a time) · log-only, never blocks or charges (spec 42)"]
        PG[("PostgreSQL 17 · identity and catalog schemas · sealed operator AI keys / AI check records")]
        Tunnel --> API
        API --> Identity
        API --- Caches
        API --> Catalog
        API --> Admin
        Identity --> PG
        Catalog --> PG
        Admin --> PG
        API -.-> HostedAI
        HostedAI -.->|"Credits schema: ledger, rate card, vouchers · deployed"| PG
        HostedAI -.->|"Capture integrity headers without waiting (PI-20)"| Integrity
        Integrity -.->|"credits.integrity_checks · verdict summary only, no token or hash · 90-day retention, deleted with the account"| PG
        HostedAI -.->|"Purchase submissions and RTDN (BL-30, BL-40)"| Billing
        Billing -.->|"credits.play_purchases (token hash, token AES-GCM ciphertext until done), play_events, play_account_refs, play lots in the ledger · deleted with the account / FY+8 retention"| PG
    end

    Edge -->|"Public and app API routes"| Tunnel
    Access -->|"Authenticated operator routes"| Tunnel
    Identity -->|"Verify Google ID tokens"| Google
    Admin -.->|"Admin-only AI check · product data only · operator key (setup pending)"| Claude
    Core -.->|"Implemented in Android · Ahaarly session; route deployed, paused until the hosted key is set"| Edge
    HostedAI -.->|"Streaming proxy · 504 on upstream timeout · Ahaarly key; paused until the key is set"| Claude
    Billing -.->|"Google Play Developer API · productsv2 get, products consume, orders get, voidedpurchases list · billing service account key (VM secret) · not configured until the operator adds the key and billing secret"| PlayBilling["Google Play Developer API"]
    PubSub["Google Cloud Pub/Sub · push subscription · Play real-time developer notifications"] -.->|"POST /api/play/rtdn · new trust boundary · Google-signed OIDC token (audience, push account email) checked before anything is read (BL-40)"| Edge
    Integrity -.->|"decodeIntegrityToken · service account key (VM secret) · log-only · not configured until the operator adds the key and Cloud project number"| PlayIntegrityAPI["Google Play Integrity API"]
    API -->|"Authenticated backend / VM / DB metrics"| Worker
    Engine -->|"Read-only SQL API"| Grafana["Grafana Cloud"]
    Edge -.->|"Web / HTTP analytics query definitions"| Grafana
    Grafana -.->|"Alert rule definitions (OB-L6) · email activation pending"| Operator

    subgraph Delivery["Build, release and recovery"]
        Actions["GitHub Actions · CI with OSV.dev dependency check / tagged release · production environment gates signing"]
        Releases["GitHub Releases · signed APK / AAB"]
        GHCR["GHCR · tested backend image"]
        S3["Private S3 · deploy bundles / DB backups"]
        SSM["AWS Systems Manager · deploy / migrate"]
        Play["Google Play · internal track (PL-10, off until enabled)"]
        Actions --> Releases
        Actions -.->|"publish_play job · production environment · after verify · inactive"| Play
        Releases -.->|"Upload-key signed AAB and mapping from release assets"| Play
        Actions --> GHCR
        Actions --> S3
        Actions --> SSM
        GHCR --> SSM
        S3 --> SSM
    end

    SSM -->|"Staged rollout and readiness"| API
    %% Release job chain: publish_android -> prepare_site -> site -> verify -> publish_play; the production environment gates the android (signing) and publish_play jobs.
    Releases -->|"Verified website APK publication"| API
    PG -->|"Backup / restore via host tooling"| S3

    %% Vendor-inspired colors; explicit foreground colors retain contrast in both themes.
    classDef android fill:#E5F6EA,stroke:#16803D,color:#123B23,stroke-width:1.5px
    classDef kotlin fill:#F1E8FF,stroke:#7952B3,color:#38205D,stroke-width:1.5px
    classDef claude fill:#FAE9DF,stroke:#B95D38,color:#5D2918,stroke-width:1.5px
    classDef google fill:#E8F0FE,stroke:#4285F4,color:#174174,stroke-width:1.5px
    classDef cloudflare fill:#FFF0DE,stroke:#F48120,color:#713A0B,stroke-width:1.5px
    classDef aws fill:#FFF2D5,stroke:#C77D00,color:#583600,stroke-width:1.5px
    classDef dotnet fill:#EDE5FF,stroke:#512BD4,color:#34206A,stroke-width:1.5px
    classDef postgres fill:#E3EFF8,stroke:#336791,color:#173C5A,stroke-width:2px
    classDef github fill:#E8EBEF,stroke:#57606A,color:#24292F,stroke-width:1.5px
    classDef actions fill:#E3EDFF,stroke:#2088FF,color:#173D75,stroke-width:1.5px
    classDef grafana fill:#FCE8DD,stroke:#D95C15,color:#6F2908,stroke-width:1.5px
    classDef storage fill:#E6F3DD,stroke:#568B32,color:#294C16,stroke-width:1.5px
    class UI,Data,Keys,Sync,HC android
    class Core kotlin
    class Claude claude
    class Google,Drive google
    class Edge,Access,Worker,Engine,Logs,Tunnel,MailRt cloudflare
    class SSM aws
    class API,Identity,Catalog,Admin,Caches,Integrity,Billing dotnet
    class PG postgres
    class Releases,GHCR github
    class Play,PlayUpdate,PlayServices,PlayIntegrityAPI,PlayBuy,PlayBilling,PubSub google
    class Actions actions
    class Grafana grafana
    class S3 storage
```

</details>

**Damaged data (QR-03).** The database is opened once, before anything reads it. If it is damaged or an
upgrade step fails, the app leaves the file as it is and shows a recovery screen. A restore from Drive or a
file is built in a second database; only when it is complete does the damaged file move to app-private
storage that Android backup never copies, where it is deleted after 30 days.

**Undo a restore (BK-31).** Before a file or Drive restore replaces anything, the app writes one ordinary
backup of the current data, without photos, to the same kind of private storage. Settings > Backup offers
**Undo last restore** for 7 days; the copy then goes, as it does when the next restore writes its own or the
account is deleted. It is never uploaded.

**Data and security boundaries.** Room, app-private images, permissioned Health Connect
records and opt-in Drive backups are personal data stores, not the shared catalog. The
backend stores accounts, hashed sessions, catalog products/revisions/drafts, audit data,
and explicitly submitted reports and deletion requests. It does not receive the normal
chat history, meal log, personal backup or a user's Anthropic key. Allowlisted operators
may save their own Anthropic key in the admin console, sealed with the
`AdminAi:KeyEncryptionKey` secret, to check a pending catalog draft with Claude (spec 35);
that admin-only call sends product data, never account data, and stays off until the
secret and key are set. The telemetry path is separate
from user-submitted reports; its allow-listed metrics exclude raw chat, nutrition and
health values, photos and credentials. Access-protected operator mutations remain
subject to origin authorization and protected POST checks. Before Google sign-in the
Android app and the web delete-account page fetch a single-use nonce from
`POST /api/v1/auth/nonce`; the ID token carries it and the API consumes it. The API also keeps
small in-process caches (auth nonces, idempotency keys for voucher redemption, catalog drafts
and admin forms, and a 5-second health probe), which reset on restart. The Telemetry Worker
caps Android diagnostics with a Durable Object daily budget (80,000 points per day) and a
6 per minute per-IP rate limit. Inbound mail to `legal@`, `support@` and `privacy@ahaarly.com`
is forwarded by Cloudflare Email Routing to the operator mailbox; nothing is sent from the domain.
App updates come from Google Play: the `play` flavor asks Google Play on the phone through the
In-App Updates API on every start and sends nothing to Ahaarly, and any newer version must be
installed before the app is used (UP-14). The `site` flavor no longer checks `latest.json` or
installs an APK itself, and the website's install buttons open the Play listing. An API `426`
opens Google Play or ahaarly.com (UP-12, UP-13, UP-10).
**Play Integrity (spec 42, log-only).** The `play` flavor asks Google Play services on the phone
for a standard Play Integrity token with each hosted AI request and voucher redemption, only while
the credits summary carries `integrity`, and sends it in `Ahaarly-Integrity-*` headers; the `site`
flavor never does. The API reads the headers after the session check, queues them in memory
without waiting and never forwards them to Anthropic or logs them; a background worker decodes at
most two at a time with Google's `decodeIntegrityToken`, within per-account and service daily
budgets, and stores only the verdict summary in `credits.integrity_checks` (90 days, deleted with
the account). Nothing is blocked, limited or charged on a verdict. Decoding needs the optional VM
secret `PlayIntegrity:ServiceAccountJson` and `PlayIntegrity:CloudProjectNumber`; until the
operator sets them, admin and the API report `not_configured`.
**Play Billing (spec 43, credit packs).** The `play` flavor sells one-time credit packs through
Google Play billing, only while the credits summary carries `playBilling`; the `site` flavor never
does. The phone posts each purchase token to `POST /api/credits/play/purchases`; the API
verifies it with the Google Play Developer API (`productsv2` get), grants a dated credit lot once
per token in the ledger, then consumes it (`products` consume) and reads the price (`orders` get).
Google Cloud Pub/Sub pushes real-time developer notifications to `/api/play/rtdn`, a new inbound
trust boundary accepted only with a Google-signed token for the configured audience and push
service account; a worker processes them, a retry job finishes verify, consume and price reads,
and a daily poll of `voidedpurchases` claws back refunded credits. The token is stored only as a
SHA-256 hash and, until the purchase is finished, as AES-256-GCM ciphertext keyed from the
billing secret; `credits.play_account_refs` holds the per-account reference sent to Google.
Everything needs the optional VM secrets `PlayBilling:ServiceAccountJson` and `PlayBilling:Secret`
(plus `PlayBilling:RtdnPushEmail` for notifications); until the operator sets them and turns on
selling in admin, no Buy credits shows and the purchase route answers `503 purchases_unavailable`.
The release jobs run `publish_android`, `prepare_site`, `site`, `verify`, then `publish_play`
(Play internal track, from the GitHub release assets, off unless enabled); the `production`
environment gates the signing and Play upload jobs.

**Catalog workflow.** Scan or look up a product in My Foods and the reviewed catalog.
For unknown packs, use label capture and user review; eligible contributions enter a
server draft queue. Operators can also seed or edit via the admin UI and MCP.
Only approved catalog revisions are returned as authoritative catalog products.
Operators can ask Claude to check a pending draft: it flags doubtful values and proposes
missing ones from cited pages; selected values become a new draft revision that still
needs normal approval.
Local OCR-rule-read contributions remain blocked pending real-pack calibration.

### AI execution and controlled improvement

The second diagram expands the AI architecture. Solid arrows describe implemented
foreground execution and isolated control paths; dashed arrows denote future integration
or deliberately inactive boundaries. The learning subsystem is implemented in code and
tested independently, **not registered in production startup**: the background worker
starts only in the isolated `LearningSandbox` environment with `LearningWorker:Enabled`, and
the versioned learning schema migration is a separate maintenance step, never run by deploy.

![Ahaarly AI execution and controlled improvement](docs/architecture/ahaarly-learning.svg)

[Open full-size SVG](docs/architecture/ahaarly-learning.svg) · [Editable draw.io source](docs/architecture/ahaarly-learning.drawio)

<details>
<summary>Detailed Mermaid reference (all service connections)</summary>

```mermaid
flowchart TB
    subgraph Foreground["Android · foreground execution"]
        Input["Text / meal photo / barcode / label"]
        Route["Local lookup and OCR routing"]
        Model["Claude SDK · text, image or tools as needed"]
        Validate["Typed skills · validation and bounded correction"]
        Review["Editable review and explicit confirmation"]
        Save["Local log / My Foods / meal-plan action"]
        Health["Health Connect sync and safe retry"]
        Input --> Route
        Route -->|"Local or catalog result"| Validate
        Route -->|"Only when needed"| Model
        Model --> Validate
        Validate -->|"Request missing information"| Model
        Validate --> Review
        Review -->|"Confirmed"| Save
        Save --> Health
        Guarded["Typed graph / receipt guards / isolated Room + owner-state comparison"]
        Guarded -.->|"Comparison only; normal flow remains authoritative"| Validate
    end

    subgraph Observation["Observability"]
        Summary["Anonymous execution and proposal-review summaries"]
        Telemetry["Cloudflare Worker / Analytics Engine"]
        Dash["Grafana dashboard queries"]
        Summary --> Telemetry --> Dash
    end
    Validate --> Summary
    Review --> Summary

    subgraph Learning["◆ Isolated .NET learning foundations · not deployed"]
        Draft["Typed inactive candidate / engineering triage / daily evidence"]
        Jobs["Checkpointed jobs · sandbox-only worker · leases / budgets / retries"]
        Offline["Offline held-out fixture evaluation"]
        Governance["Review · reject / request changes · immutable successor"]
        Monitor["Aggregate regression policy and monitoring history"]
        Control["Persistent pause / kill and concurrency fence"]
        Retention["Bounded stale-evidence retention"]
        LearningDB[("Separate LearningDraftDb · versioned learning schema · restricted worker / reviewer roles")]
        Draft -->|"Lesson candidates without evidence conflicts"| Jobs --> Offline --> Governance
        Draft -->|"Engineering-only investigations"| Governance
        Governance -->|"New draft only"| Draft
        Monitor -->|"Regression / safety / budget block"| Control
        Control -->|"Fence execution and publication"| Jobs
        Control --> Retention
        Draft --> LearningDB
        Offline --> LearningDB
        Governance -->|"Restricted reviewer connection guard"| LearningDB
        Monitor --> LearningDB
        Control --> LearningDB
        Retention --> LearningDB
    end

    Dash -.->|"Future independently trusted cohort adapter"| Monitor
    Dash -.->|"Future reviewed aggregate candidate source"| Draft
    Governance -.->|"Blocked until trusted evidence and release governance"| Release["Future explicit approval / normal spec-repo-release path"]

    %% Match the infrastructure palette; dashed borders mark inactive capabilities.
    classDef android fill:#E5F6EA,stroke:#16803D,color:#123B23,stroke-width:1.5px
    classDef kotlin fill:#F1E8FF,stroke:#7952B3,color:#38205D,stroke-width:1.5px
    classDef claude fill:#FAE9DF,stroke:#B95D38,color:#5D2918,stroke-width:1.5px
    classDef cloudflare fill:#FFF0DE,stroke:#F48120,color:#713A0B,stroke-width:1.5px
    classDef grafana fill:#FCE8DD,stroke:#D95C15,color:#6F2908,stroke-width:1.5px
    classDef isolated fill:#EDE5FF,stroke:#512BD4,color:#34206A,stroke-width:1.5px
    classDef postgres fill:#E3EFF8,stroke:#336791,color:#173C5A,stroke-width:2px
    classDef safety fill:#FFF0D6,stroke:#B7791F,color:#63410D,stroke-width:1.5px
    classDef inactive fill:#F0F1F3,stroke:#777E88,color:#363C45,stroke-dasharray:5 3
    class Input,Review,Save,Health android
    class Route,Validate,Summary kotlin
    class Model claude
    class Telemetry cloudflare
    class Dash grafana
    class Draft,Jobs,Offline,Governance,Retention isolated
    class Monitor,Control safety
    class LearningDB postgres
    class Guarded,Release inactive
```

</details>

The isolated subsystem contains the draft, evaluation, checkpoint, review, revision-link,
monitoring and retention stores. It preserves decisions and audit history, prevents
stale evaluation publication, and cannot enable itself or change runtime instructions.
Engineering investigations reuse the isolated candidate store and operator queue but cannot enter the runtime-lesson evaluation path. No live defect intake is wired. The isolated daily evidence ledger deduplicates complete UTC windows, excludes conflicts and preserves operator retirement history. A passing synthetic evaluation does not approve a candidate. No production learning
migration, hosted evaluator, automatic scheduler, trusted cohort ingestion, approval or
rollback path has been enabled. The protected learning page reports that storage is
unavailable without the isolated context. There is no foreground dependency on learning.

### Feature and rollout status

| Area | Implemented in the repository | Boundaries / remaining acceptance |
| --- | --- | --- |
| Android logging and dashboard | Local food/drink entries, barcode-to-chat proposals, chat review, My Foods, hydration, activity and Health Connect retry | Barcode scans remain proposals until explicit review; no Claude or Health Connect write occurs during scanning. New UX and device checks follow the individual specs. |
| Meal planning | Structured preferences, planning engine, today/tomorrow chat, linked meal review and dashboard suggestions | Live Claude and physical-device acceptance remain feature-specific. |
| Label capture and insights | CameraX / ML Kit barcode and OCR, rules-first label reading, Claude text/photo fallback; shared Kotlin/.NET nutrient insight rules | Real-pack OCR calibration pending; Android insight display is debug-only pending release acceptance. |
| Drive backup | Phase 1 incremental outbox, segments, restore points and deduplicated photos, enabled on main | Physical-device acceptance pending; multi-device sync and web app remain draft. |
| Accounts and catalog | Google sessions, admission/waitlist, reviewed products, protected admin, MCP, reply reports and account deletion | Account/capacity and rollout checks follow the specs. |
| Observability | Edge diagnostics, backend metrics, anonymous AI summaries, dashboard definitions | New audience/learning dashboards and live data sources require their documented acceptance; no trusted learning cohort adapter. |
| Controlled AI improvement | Isolated draft lifecycle, offline evaluation, review, worker restrictions, retention, monitoring and guarded execution foundations | Default-off; no production learning, autonomous prompt promotion or remote registry. |
| Hosted AI and credits | Android proxy cutover, post-reply summary refresh and HA-71 low-credit UX are implemented; backend ledger, proxy, vouchers, rate card, limits and HA-61..64 admin pages are in the repository. Not deployed or release-ready. | UI-preview alignment, deployment, live endpoint and device acceptance are pending. Play Billing is tracked in its own row. No Redis. |
| Play Billing credit packs | Server purchase route, verify / grant / consume / price, RTDN route and worker, retry job, daily voided poll and clawback, account reference, token encryption, retention, deletion and the admin Play Billing tab (spec 43) | Not configured until the operator sets the billing key, billing secret and push email and turns on selling (checklist B1..B13). Android purchase flow and device acceptance follow spec 43. |
| Play Integrity (log-only) | Server capture, decode worker, verdict summary, `credits.integrity_checks`, retention, deletion and the admin Integrity tab (spec 42) | Log-only; not configured until the operator sets the service account key and Cloud project number (checklist I1..I5). Play-build token requests and device acceptance follow spec 42. |

### Architecture references

[Stack and package structure](spec/01-architecture.md) ·
[Assistant skills](spec/22-assistant-skills.md) ·
[Meal planner](spec/25-meal-planner.md) ·
[Shared catalog](spec/27-shared-food-catalog.md) ·
[OCR and label routing](spec/28-label-reading.md) ·
[Drive sync](spec/32-drive-sync.md) ·
[AI improvement and safety](spec/33-ai-continuous-improvement.md) ·
[Label insights](spec/34-label-insights.md)

[Backend setup and recovery](backend/README.md) ·
[Telemetry setup and dashboard definitions](telemetry/README.md)

## Design and local development

Use the [local HTML preview](http://127.0.0.1:8765/) for design review. The source lives in [`ui-preview/`](ui-preview/README.md). Run it from the repository root and sign in with the demo profile. After approving an interaction, update the [specification](spec/README.md) before implementing it in Android. [DESIGN.md](DESIGN.md) holds the shared visual conventions.

```bash
python3 ui-preview/serve.py
```

The Android build needs JDK 21 and the Android SDK (platform 37.2). See [CONTRIBUTING.md](CONTRIBUTING.md) for setup. The preview is local-only, uses fixtures, and is not packaged into the APK or public site.

```bash
./gradlew assembleSiteDebug assemblePlayDebug testSiteDebugUnitTest testPlayDebugUnitTest lintSiteDebug lintPlayDebug
```

For backend, telemetry and preview verification, see the corresponding component READMEs. CI also exercises Android emulator smoke, PostgreSQL contention and migration/restore, authenticated admin browser fixtures and site/API E2E tests. Learning persistence tests use isolated SQLite and disposable PostgreSQL instances, including restricted worker and reviewer logins; deployed PostgreSQL learning acceptance is separate.

## Releases

Before tagging, run `scripts/live_claude_check.sh <ENV_VAR_WITH_YOUR_KEY>` locally. It sends every request shape the app builds to the real Claude API (a few cents) and fails if the API rejects one.

Push a `vMAJOR.MINOR.PATCH` tag on a commit in `main` to automatically start the [Release workflow](https://github.com/piyushdoorwar/ahaarly/actions/workflows/release.yml). It tests and builds the tagged commit before publishing or deploying; the separate [CI workflow](https://github.com/piyushdoorwar/ahaarly/actions/workflows/ci.yml) may run in parallel. Manual dispatch from `main` is still available.

```bash
git switch main
git pull --ff-only
read -r -p 'Release tag (vMAJOR.MINOR.PATCH): ' release_tag
git tag -a "$release_tag" -m "Ahaarly $release_tag"
git push origin "$release_tag"
```

For a manual run from `main`, use `gh workflow run release.yml --ref main -f "tag=$release_tag"`.

Release signs and publishes the APK and AAB while it builds and deploys the API. It updates the website and its release manifest after both paths pass, then checks API readiness and the public APK checksum. Use **Re-run failed jobs** to retry a failed stage. A failed API readiness check restores the previous API and keeps the current site live.

Keep the existing Android signing key for upgrades. Release reads `AHAARLY_KEYSTORE_BASE64`, `AHAARLY_KEYSTORE_PASSWORD`, `AHAARLY_KEY_ALIAS`, and `AHAARLY_KEY_PASSWORD` from [GitHub Actions secrets](https://github.com/piyushdoorwar/ahaarly/settings/secrets/actions). For initial setup, [`scripts/create_release_keystore.sh`](scripts/create_release_keystore.sh) creates the key at `~/.android-keys/ahaarly-release.jks` and sets those secrets. Back up the key and password offline. UP-09/RL-14: enroll the existing release key as the Play app signing key, and configure a separate upload keystore using `AHAARLY_UPLOAD_KEYSTORE_BASE64`, `AHAARLY_UPLOAD_KEYSTORE_PASSWORD`, `AHAARLY_UPLOAD_KEY_ALIAS`, and `AHAARLY_UPLOAD_KEY_PASSWORD`; [`scripts/create_upload_keystore.sh`](scripts/create_upload_keystore.sh) creates that key at `~/.android-keys/ahaarly-upload.jks` and sets those secrets (run both scripts in a real terminal). CI signs the site APK with the release key and the Play AAB with the upload key; Play re-signs installs with the app signing key. PL-10: once DS-24 device acceptance is enforced, Release also uploads the AAB to the Play internal testing track with `AHAARLY_PLAY_SERVICE_ACCOUNT_JSON`; until then that step is skipped and the secret is not required. See the [release specification](spec/11-release-and-repo.md) for the version code and signing rules.

Before pushing a release tag, run `scripts/release_preflight.sh ANTHROPIC_API_KEY` (RL-21). It checks the working tree matches `origin/main`, every secret `release.yml` reads exists, the pricing review and the Terms review (TM-05) are dated today, tests, lint and guards pass, and the live Claude check passes. After tagging, watch the release run until Verify passes; fix a failure in the tagged commit with a new patch tag, never by moving the tag (RL-22, RL-23).

## Licence

Source-available under the [Functional Source License 1.1, Apache 2.0 future licence](LICENSE) (FSL-1.1-ALv2), from v0.15.0. You may read, run, modify and contribute for any purpose except a competing commercial product or service. Each version becomes Apache 2.0 two years after its release. The Ahaarly name and logo are not licensed. Versions before v0.15.0 were released under MIT.
