# Ahaarly

A personal Android app for logging food into Health Connect. Pick a day, describe or
photograph what you ate, and Claude (with your own Anthropic API key) estimates it. You
review and edit the estimate in a table, and only then is it written to Health Connect,
where other health apps can read it.

- A daily chat with text and photos, plus conversations you can resume across days
- Every nutrient Health Connect accepts, with an editable review before anything is saved
- Remembers your regular foods and habits to make better estimates
- Google sign-in and packaged food lookup through the Ahaarly API
- Local food logs with manual export and optional Google Drive backup

Status: early development. The behaviour is specified in [spec/](spec/).

## Build

Needs JDK 21 and the Android SDK (platform 37.2). See [CONTRIBUTING.md](CONTRIBUTING.md).

```bash
./gradlew assembleDebug
```

## Releases

**CI** builds and checks Android, the backend, and the website on branch pushes
and pull requests. **Release** runs on demand from `main` and takes a pushed
`vMAJOR.MINOR.PATCH` tag. The Android version name comes from the tag and the
version code is `major*10000 + minor*100 + patch`.

The release graph builds and signs Android alongside the backend image and
pushes the tested image to GitHub Container Registry. Once both builds pass,
Android publication and the PostgreSQL backup and migration run in parallel.
Website preparation starts as soon as the APK is published. The API rolls out by
image digest after publication and migration succeed. The workflow then switches
the website and in-app update and verifies the public API, site, and APK checksum.

Keep using the same Android signing key for updates. Signing uses four repository secrets: `AHAARLY_KEYSTORE_BASE64`, `AHAARLY_KEYSTORE_PASSWORD`,
`AHAARLY_KEY_ALIAS`, `AHAARLY_KEY_PASSWORD`. For a first release, create the keystore and set
the secrets together (needs a JDK and a logged-in `gh`):

```bash
scripts/create_release_keystore.sh
```

It writes the keystore to `~/.android-keys/ahaarly-release.jks` (never inside the repo) and
prompts for the password. **Back the keystore and its password up offline**: without them,
new versions can't be installed over old ones, and it is the future Google Play upload key.

On GitHub, open **Actions → Release → Run workflow**, select `main`, and enter
the tag. The equivalent commands are:

```bash
git switch main
git pull --ff-only
git tag v0.3.2
git push origin v0.3.2
gh workflow run release.yml --ref main -f tag=v0.3.2
```

Use **Re-run failed jobs** to retry a failed stage. A retry reuses the signed
assets of a published release. If the API fails its readiness check, the
deployment restores the previous API and keeps the existing website live.

The website, API and APK mirror use the same origin after the AWS cutover.
See [backend deployment and verification](backend/README.md) for the cutover order.

## Licence

MIT, see [LICENSE](LICENSE).
