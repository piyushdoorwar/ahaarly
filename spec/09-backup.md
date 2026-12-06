# 09 Backup

Status: Approved

- BK-01 Export writes one JSON file through the system "create document" picker (no storage
  permission). Default name `ahaarly-backup-2026-12-06.json`.
- BK-02 Format *(test: round trip)*:

```json
{
  "format": "ahaarly-backup",
  "version": 1,
  "exported_at": "2026-12-06T13:05:00+05:30",
  "app_version": "0.1.0",
  "food_entries": [],
  "messages": [],
  "my_foods": [],
  "day_summaries": [],
  "profile": {},
  "usage_log": [],
  "settings": {"model": "claude-sonnet-5-5", "effort": "medium"},
  "images": {"2026-12-06/abc.jpg": "<base64>"}
}
```

- BK-03 Never included: the API key, Health Connect data, the Tink keyset. *(test)*
- BK-04 Photos still on the device (within retention) are included as base64 under
  `images`. Export streams the JSON to the file so a large backup does not need to fit in
  memory; import reads it the same way.
- BK-08 Later (not v1): optional sync of the backup to my Google Drive.
- BK-05 Import opens a file through the system picker, validates `format` and `version`,
  shows counts ("212 entries, 48 days, 15 my foods"), and asks to **replace** all local data.
  Import is all-or-nothing in one Room transaction; on any error nothing changes.
- BK-06 Import does not write to Health Connect. Entries keep their status; because client
  record ids are the entry ids, a later Retry sync cannot duplicate records.
- BK-07 Older backup versions are migrated forward by `BackupMigrations`; a newer version
  than the app knows is refused with a clear message. *(test)*
