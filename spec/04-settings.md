# 04 Settings

Status: Approved

## M2 acceptance checks

- Open Settings and select **AI setup**. Save a key, restart the app, and verify that
  AI setup shows only its last four characters.
  **Test key** still works after restart. Remove the key and verify it is cleared after
  restarting again (ST-01 to ST-05).
- Test with a valid key, a rejected key, and while offline. Verify the model count covers
  all pages and that failures show the safe messages in ST-04. Check that the key is absent
  from the app's logs and verify the Android backup exclusions (ST-03, ST-04, ST-06).
- Select chat and summary models independently. Refresh the model list with a saved model
  missing and verify the warning and fallback for that selection (ST-06 to ST-08).
- Verify About shows the update status and offers the manual check and automatic-check
  switch described in [spec 12](12-site-and-updates.md#in-app-update-check) (UP-01, UP-03,
  UP-07).
- Open **Health Connect** from Settings. Check nutrition permissions, Dashboard reads, drink
  sync, and Claude access on that page. Change a permission, return from Android, and check
  the updated state. Verify that Usage and Privacy Policy open directly from Settings.
- On gesture navigation, swipe inward and release from the left edge in Settings, AI setup,
  and Health Connect. Check that the page slides left at full size, the previous page is revealed,
  and a cancelled swipe restores the current page. Check that the header Back button
  still returns to the same destination.

## Navigation

- ST-11 The Settings landing page has an **AI setup** row. API key controls, model choices,
  and chat effort appear on that destination. The model and effort controls are shown once
  a key is saved. Photo retention stays in Settings.
- ST-12 Settings opens from the gear in the chat menu's footer (PR-04), not from the chat
  header. About me moved to the Profile page (PR-08).
- ST-13 System back from Settings, AI setup, or Health Connect follows the horizontal gesture. The
  current page slides left at full size to reveal the previous page. Releasing a
  completed gesture returns to that page. Cancelling it restores the current page.
  The header Back button also returns to the previous page.
- ST-14 Settings opens a dedicated **Health Connect** page for nutrition permissions, Dashboard
  reads, drink sync, and Claude access. Show the current permission and switch states and
  let users reconnect a paused Dashboard source on that page. Keep Usage and Privacy Policy
  directly accessible from Settings.

## API key

- ST-01 I paste the key into a password field. The field never shows the saved key again;
  it shows "Key saved (ends in ...xxxx)" using the last 4 characters only.
- ST-02 The key is encrypted with Tink AEAD (AES-256-GCM). The Tink keyset is wrapped by a
  master key in the Android Keystore. The ciphertext lives in a DataStore file in app-private
  storage. *(Replaces EncryptedSharedPreferences, which is deprecated.)*
- ST-03 The key is never logged, never put in crash reports, never written to backups, never
  shown in the usage log, never placed in a URL, and excluded from Android Auto Backup
  (`android:allowBackup="false"`, plus data extraction rules excluding everything).
- ST-04 "Test key" calls the Models API. Success shows the model count; failure shows the
  API's error type (401 "Key rejected", network error "No connection"), never the key.
- ST-05 "Remove key" deletes the ciphertext after I confirm in a dialog.
- ST-05a With no key saved, AI setup shows the password field and a full-width **Save key**
  primary action. With a key saved, it shows a key card instead: "Key saved", "Ends in
  ...xxxx", and the latest test result, with **Test key**, **Replace**, and **Remove**
  (danger colour). The password field appears only after **Replace**, with **Save key**
  and **Cancel**.

## Model

- ST-06 The model list comes from [Anthropic's Models API](https://platform.claude.com/docs/en/api/java/models/list)
  (`GET /v1/models`, paginated through the SDK), shown by
  `display_name`, newest first. Saving a key starts a model fetch after encryption.
  A successful list is cached in DataStore with the fetch time. If the fetch fails, the
  saved key stays in place, AI setup shows the error, and I can retry with **Test key**.
  The list can also be refreshed on demand from a refresh icon in the **Chat
  preferences** section header, which shows progress while loading.
- ST-06a The chat and summary model lists show only models that support what Ahaarly
  sends: images, strict tool use, and `output_config.effort`, read from each model's
  `capabilities` in the Models API response. A saved model that lacks one of them is
  treated as missing (ST-08). The list never offers a model whose every request would be
  rejected. *(test)*
- ST-07 Default model: the newest model whose id starts with `claude-sonnet-` in the list
  (today `claude-sonnet-5-5`). If the list cannot be fetched, the default is
  `claude-sonnet-5-5`.
- ST-07a A second setting, **Summary model**, picks the model for short background calls:
  chat titles (spec 14) today, since day and profile summaries were dropped (Q-17).
  Default: the newest model whose id starts with `claude-haiku-` (today `claude-haiku-5-5`),
  falling back to `claude-haiku-5-5`. Any listed model can be chosen, including the chat
  model.
- ST-08 If a saved model disappears from a later list, the app shows a warning and falls
  back to the default for the next call.

## Effort

- ST-09 Effort setting for chat: `low`, `medium` (default), `high`. Sent as
  `output_config.effort`. Lower is cheaper and faster; higher thinks harder on tricky plates.

## Photos

- ST-10 Photo retention: 7 days, 30 days (default), 90 days, or Keep forever (DC-14).

## Other settings screens

- ST-15 Settings includes a **Diagnostics and usage** switch (default **On**,
  [spec 21](21-observability.md)) with a short summary explaining that anonymous usage
  counts and crash diagnostics are sent to Ahaarly. Turning it off immediately stops
  collection, deletes queued telemetry on the device, and resets the anonymous install ID
  (`OB-05`).

Settings links to Backup (spec 09), Usage (spec 10), Health Connect (spec 03), and Privacy
Policy. About shows the version and links to the source code and licence.
