# Thali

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

## Licence

MIT, see [LICENSE](LICENSE).
