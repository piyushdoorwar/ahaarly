# Ahaarly

A private project for an Android food and drink log. Describe a meal in chat or attach a photo, review Claude’s estimate, then save it to Health Connect. Ahaarly uses Google sign-in, keeps the food log on the device, and can back it up to Google Drive.

## Quick links

| Open | What to check |
| --- | --- |
| [Ahaarly website](https://ahaarly.piyushdoorwar.com/) · [APK downloads](https://ahaarly.piyushdoorwar.com/releases/) · [Privacy policy](https://ahaarly.piyushdoorwar.com/privacy/) | The live site and the Android build offered for download. |
| [In-app update manifest](https://ahaarly.piyushdoorwar.com/latest.json) | The version, APK URL, and checksum the Android updater sees. |
| [API health](https://ahaarly.piyushdoorwar.com/api/health) · [API admin](https://ahaarly.piyushdoorwar.com/admin) | PostgreSQL readiness and the Access-protected catalog editor and review queue. |
| [Telemetry health](https://ahaarly.piyushdoorwar.com/telemetry/health) · [Cloudflare telemetry Worker](https://dash.cloudflare.com/eac1a135b1dfe709e3d8ad2371b84f15/workers/services/view/ahaarly-telemetry/production) | Check the telemetry route. Open **Observability** on the Worker for logs, errors, and invocation details. |
| [Grafana Android](https://epiclatte2878.grafana.net/d/ahaarly-android-obs) · [Grafana backend](https://epiclatte2878.grafana.net/d/ahaarly-backend-obs) | Android usage, crash-free installs, and Health Connect activity. Backend covers the VM, .NET, PostgreSQL, API traffic, and barcode catalog. |
| [Cloudflare zone](https://dash.cloudflare.com/eac1a135b1dfe709e3d8ad2371b84f15/piyushdoorwar.com) · [Cloudflare dashboard](https://dash.cloudflare.com/eac1a135b1dfe709e3d8ad2371b84f15) | DNS and edge analytics for `piyushdoorwar.com`. Use **Networking → Tunnels** for the Lightsail connection and **Zero Trust → Access** for the admin policy. |
| [AWS Lightsail](https://lightsail.aws.amazon.com/ls/webapp/home/instances) · [Systems Manager](https://ap-southeast-2.console.aws.amazon.com/systems-manager/home?region=ap-southeast-2) · [S3](https://s3.console.aws.amazon.com/s3/buckets?region=ap-southeast-2) · [CloudFormation](https://ap-southeast-2.console.aws.amazon.com/cloudformation/home?region=ap-southeast-2#/stacks) | Production is in Sydney (`ap-southeast-2`). Use [AWS Settings](https://settings.aws.com/) for project access and billing. Lightsail hosts the site, API, and database. Systems Manager runs deployments, S3 stores deploy bundles and PostgreSQL backups, and CloudFormation defines the supporting resources. |
| [GitHub Actions](https://github.com/piyushdoorwar/ahaarly/actions) · [GitHub Releases](https://github.com/piyushdoorwar/ahaarly/releases) | CI and production rollout status, signed APKs and AABs, and release checksums. |
| [Google Auth Platform](https://console.cloud.google.com/auth/clients) · [Claude Console](https://console.anthropic.com/) | Google OAuth clients for sign-in and Drive, plus Anthropic API keys and usage. |

## Repository layout

| Folder | What it holds |
| --- | --- |
| [`spec/`](spec/README.md) | The source of truth: requirements, decisions, and open questions. Every change starts here. |
| [`app/`](app/) | The Android app (Kotlin, Jetpack Compose). Pure logic in `core/` is tested on the JVM. |
| [`ui-preview/`](ui-preview/README.md) | A local HTML prototype of the Android screens, used to try design changes before building them. |
| [`backend/`](backend/README.md) | The .NET API with PostgreSQL, its tests, and the AWS deployment files. |
| [`site/`](site/) | The public website, release pages, and privacy policy, served by the API. |
| [`telemetry/`](telemetry/README.md) | The Cloudflare Worker that receives diagnostics, and the Grafana dashboards. |
| [`scripts/`](scripts/) | Repository tools: the public guard, the release keystore helper, and a database upgrade test. |
| [`.github/`](.github/) | CI and release workflows, with their helper scripts and tests. |

## How production fits together

```mermaid
flowchart LR
    App["Android app"] --> Edge["Cloudflare"]
    Web["Website and updater"] --> Edge
    Edge -->|"Tunnel"| Origin["AWS Lightsail · site + .NET API"]
    Origin --> DB["PostgreSQL"]
    App -->|"Chat"| Claude["Claude API"]
    App -->|"Sign-in and optional backup"| Google["Google and Drive"]
    App -->|"App telemetry"| Worker["Cloudflare telemetry Worker"]
    Origin -->|"Backend metrics"| Worker
    Worker --> Engine["Workers Analytics Engine"]
    Worker --> Logs["Workers Logs"]
    Engine --> Grafana["Grafana Cloud"]
```

[Backend setup and recovery](backend/README.md) · [Telemetry setup and dashboard definitions](telemetry/README.md)

## Design and local development

Use the [local HTML preview](http://127.0.0.1:8765/) for design review. The source lives in [`ui-preview/`](ui-preview/README.md). Run it from the repository root and sign in with the demo profile. After approving an interaction, update the [specification](spec/README.md) before implementing it in Android. [DESIGN.md](DESIGN.md) holds the shared visual conventions.

```bash
python3 ui-preview/serve.py
```

The Android build needs JDK 21 and the Android SDK (platform 37.2). See [CONTRIBUTING.md](CONTRIBUTING.md) for setup.

```bash
./gradlew assembleSiteDebug assemblePlayDebug testSiteDebugUnitTest testPlayDebugUnitTest lintSiteDebug lintPlayDebug
```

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

Release signs and publishes the APK and AAB while it builds and deploys the API. It updates the website and Android updater after both paths pass, then checks API readiness and the public APK checksum. Use **Re-run failed jobs** to retry a failed stage. A failed API readiness check restores the previous API and keeps the current site live.

Keep the existing Android signing key for upgrades. Release reads `AHAARLY_KEYSTORE_BASE64`, `AHAARLY_KEYSTORE_PASSWORD`, `AHAARLY_KEY_ALIAS`, and `AHAARLY_KEY_PASSWORD` from [GitHub Actions secrets](https://github.com/piyushdoorwar/ahaarly/settings/secrets/actions). For initial setup, [`scripts/create_release_keystore.sh`](scripts/create_release_keystore.sh) creates the key at `~/.android-keys/ahaarly-release.jks` and sets those secrets. Back up the key and password offline. UP-09/RL-14: enroll the existing release key as the Play app signing key, and configure a separate upload keystore using `AHAARLY_UPLOAD_KEYSTORE_BASE64`, `AHAARLY_UPLOAD_KEYSTORE_PASSWORD`, `AHAARLY_UPLOAD_KEY_ALIAS`, and `AHAARLY_UPLOAD_KEY_PASSWORD`; [`scripts/create_upload_keystore.sh`](scripts/create_upload_keystore.sh) creates that key at `~/.android-keys/ahaarly-upload.jks` and sets those secrets (run both scripts in a real terminal). CI signs the site APK with the release key and the Play AAB with the upload key; Play re-signs installs with the app signing key. See the [release specification](spec/11-release-and-repo.md) for the version code and signing rules.

Before pushing a release tag, run `scripts/release_preflight.sh ANTHROPIC_API_KEY` (RL-21). It checks the working tree matches `origin/main`, every secret `release.yml` reads exists, the pricing review is dated today, tests, lint and guards pass, and the live Claude check passes. After tagging, watch the release run until Verify passes; fix a failure in the tagged commit with a new patch tag, never by moving the tag (RL-22, RL-23).

## Licence

MIT, see [LICENSE](LICENSE).
