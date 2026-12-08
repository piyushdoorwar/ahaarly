# Ahaarly UI preview

Run this command from the repository root and open http://127.0.0.1:8765.

```sh
python3 -m http.server 8765 --bind 127.0.0.1 --directory figma-preview
```

Try Android screen and interaction changes here before implementing them in Compose.
Walk through the affected flow with the demo account and sample records. Use invented
inputs when trying chat, photos, and backup import. Browser storage keeps the demo state
between visits. Clear site data in the browser to start over.

This is a clickable wireframe for internal use. It simulates sign-in, Health Connect,
Claude, and updates in the browser. Verify those integrations and device behavior in
the Android app. See [the design spec](../spec/01-architecture.md#android-ui-design-workflow)
for the preview-first workflow and its release exclusions.
