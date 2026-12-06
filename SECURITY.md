# Security

Ahaarly has no backend. It stores everything on the phone, in app-private storage. The only
network calls go to the Anthropic API, using the API key you enter, which is encrypted with
a key held in the Android Keystore and never logged or backed up. Nutrition is written to
Health Connect on the same phone.

If you find a security problem, please report it privately through
[GitHub security advisories](https://github.com/piyushdoorwar/ahaarly/security/advisories/new)
rather than opening a public issue.
