# Ahaarly

A personal Android app for logging food into Health Connect. Pick a day, describe or
photograph what you ate, and Claude (with your own Anthropic API key) estimates it. You
review and edit the estimate in a table, and only then is it written to Health Connect,
where other health apps can read it.

- One chat per day, text and photos
- Every nutrient Health Connect accepts, with an editable review before anything is saved
- Remembers your regular foods and habits to make better estimates
- No backend, no analytics; data stays on the phone except what you send to Claude

Status: early development. The behaviour is specified in [spec/](spec/).

## Build

Needs JDK 21 and the Android SDK (platform 37.2). See [CONTRIBUTING.md](CONTRIBUTING.md).

```bash
./gradlew assembleDebug
```

## Releases

Pushing a tag `vMAJOR.MINOR.PATCH` on `main` builds a signed APK and AAB and attaches them,
with `SHA256SUMS`, to a GitHub Release. The version name comes from the tag; the version
code is `major*10000 + minor*100 + patch`.

Signing uses four repository secrets: `AHAARLY_KEYSTORE_BASE64`, `AHAARLY_KEYSTORE_PASSWORD`,
`AHAARLY_KEY_ALIAS`, `AHAARLY_KEY_PASSWORD`. Create the keystore and set them in one go
(needs a JDK and a logged-in `gh`):

```bash
scripts/create_release_keystore.sh
```

It writes the keystore to `~/.android-keys/ahaarly-release.jks` (never inside the repo) and
prompts for the password. **Back the keystore and its password up offline**: without them,
new versions can't be installed over old ones, and it is the future Google Play upload key.

Then release:

```bash
git tag v0.0.1 && git push origin v0.0.1
```

## Licence

MIT, see [LICENSE](LICENSE).
