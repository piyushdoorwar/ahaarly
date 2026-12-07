# Security

Ahaarly stores food logs in private storage on the phone. The AWS backend holds accounts,
basic profile settings and a public product catalog. Android stores the Ahaarly session
token and the user's Anthropic API key with Android Keystore protection. The phone sends
the Anthropic key only to Anthropic. Manual exports and optional Google Drive backups
exclude the API key and sign-in tokens. Approved entries are written to Health Connect.

If you find a security problem, please report it privately through
[GitHub security advisories](https://github.com/piyushdoorwar/ahaarly/security/advisories/new)
rather than opening a public issue.
