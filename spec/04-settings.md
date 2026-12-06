# 04 Settings

Status: Approved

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
- ST-05 "Remove key" deletes the ciphertext.

## Model

- ST-06 The model list comes from `GET /v1/models` (paginated through the SDK), shown by
  `display_name`, newest first. Cached in DataStore with the fetch time; refreshed on demand.
- ST-07 Default model: the newest model whose id starts with `claude-sonnet-` in the list
  (today `claude-sonnet-5-5`). If the list cannot be fetched, the default is
  `claude-sonnet-5-5`.
- ST-07a A second setting, **Summary model**, picks the model for day and profile summaries.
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

Links from Settings: Profile (spec 08), My foods (spec 08), Backup (spec 09), Usage (spec 10),
Health Connect permissions (spec 03), Privacy, About (version, licence, source link).
