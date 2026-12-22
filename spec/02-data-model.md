# 02 Data model

Status: Approved (ND-01..04 implemented; latest regression CI pending)

Room database `ahaarly.db`, app-private. Times are stored as epoch millis (UTC) plus the zone
offset in seconds where the local time matters. Dates are ISO `yyyy-MM-dd` strings. New record
IDs are UUIDv7 strings (PB-14); rows created before 2026-12-10 keep their UUID v4 IDs, and
code never reads a time or an order from an ID. Photo file names stay random v4. Macros are `Double`, never negative.

Refinements over the brief are marked **(new)**.

## food_entry

| Column | Type | Notes |
|---|---|---|
| id | TEXT PK | UUID. Also the Health Connect `clientRecordId` |
| date | TEXT | Day this entry belongs to |
| eaten_at | INTEGER | Epoch millis |
| eaten_at_offset | INTEGER | **(new)** Zone offset seconds at `eaten_at` |
| meal_type | TEXT | `breakfast` `lunch` `dinner` `snack` `unknown` |
| name | TEXT | |
| brand | TEXT? | **(new)** Copied from my_food when matched |
| quantity | REAL | |
| unit | TEXT | Free text (`g`, `ml`, `piece`, `katori`, ...) |
| kcal, protein_g, carbs_g, fat_g, fiber_g | REAL | Core nutrients, always present |
| nutrients | TEXT | **(new)** JSON map of extra nutrients, key = catalog key, value in catalog unit. Only known values; absent = unknown. `{}` when none |
| confidence | TEXT | **(new)** `low` `medium` `high` from Claude; `high` for my_food / manual |
| note | TEXT? | **(new)** Claude's assumption ("assumed 1 tsp ghee") |
| source | TEXT | **(new)** `claude` `my_food` `manual` |
| proposal_message_id | TEXT? | **(new)** Assistant message that proposed it |
| edit_snapshot | TEXT? | Schema 7. Original logged entry and its version, stored on the separate chat proposal row (SK-50..SK-57). |
| my_food_id | TEXT? | **(new)** FK my_food, if matched |
| status | TEXT | See state machine |
| hc_record_id | TEXT? | Health Connect record UID returned on insert |
| hc_version | INTEGER | **(new)** `clientRecordVersion`; starts at 1, +1 per edit after sync |
| synced_at | INTEGER? | **(new)** |
| sync_error | TEXT? | **(new)** Last failure, shown on the entry |
| created_at, updated_at | INTEGER | |

### Entry status machine

```
proposed --confirm--> confirmed --write ok--> synced
    |                    |  ^                   |
 discard            write fails            edit (version+1)
    v                    v  | retry             v
 (row deleted)      sync_failed            confirmed (re-upsert)
                                                |
synced --delete--> pending_delete --HC delete ok--> (row deleted)
```

Invariants *(test)*:
- D-01 Only `confirmed` and `sync_failed` entries are written to Health Connect.
- D-02 An entry's `id` never changes, so repeated writes upsert the same HC record.
- D-03 Editing a `synced` entry sets `status=confirmed` and increments `hc_version`.
- D-04 `proposed` entries never leave the device except inside a backup.
- A reviewed chat edit updates the original logged row in place. Its proposal row becomes
  `edited` and supplies the before and after values for the chat card and CL-08. It is excluded
  from the food log, nutrition totals, and Health Connect writes.

## message

| Column | Type | Notes |
|---|---|---|
| id | TEXT PK | |
| date | TEXT | Thread key |
| role | TEXT | `user` `assistant` |
| text | TEXT? | Visible text |
| image_paths | TEXT? | **(new)** JSON array of app-private relative paths (a turn can hold several photos) |
| api_content | TEXT? | **(new)** Exact assistant content blocks. User turns store their sent text, tool results, and ordered image paths, which reconstruct the image blocks for the turn that carries them; later requests replay a text marker per photo (CL-03, CL-09, CL-09c). |
| awaiting_reply | INTEGER | True for unresolved user turns, including failed and interrupted attempts (FR-01..FR-05). |
| reply_failure | TEXT? | Fixed reason code for an unresolved turn, added in schema 6. Null on an unresolved turn with no active attempt means interrupted. |
| proposal_resolution | TEXT? | Schema 7. `superseded` or `target_changed` closes the proposal locally without changing the stored assistant content. |
| ai_model, prompt_version | TEXT? | Schema 8. Actual model and prompt version for completed Claude messages, including proposal cards; null for older or non-AI messages (CL-18, RP-03). |
| created_at | INTEGER | |

## my_food

| Column | Type | Notes |
|---|---|---|
| id | TEXT PK | |
| name | TEXT | |
| brand | TEXT? | |
| serving | REAL | Serving size quantity |
| unit | TEXT | |
| kcal, protein_g, carbs_g, fat_g, fiber_g | REAL | Per serving |
| nutrients | TEXT | **(new)** Extra nutrients per serving, same JSON map as food_entry |
| aliases | TEXT? | **(new)** Comma-separated alternative names for matching |
| ingredients | TEXT? | Printed ingredients and allergen statements, up to 5,000 characters ([45](45-allergen-warnings.md) AW-13; not built) |
| times_used | INTEGER | |
| last_used_at | INTEGER? | **(new)** |
| created_at, updated_at | INTEGER | |

## day_summary

| Column | Type | Notes |
|---|---|---|
| date | TEXT PK | |
| text | TEXT | <= ~120 words |
| content_hash | TEXT | **(new)** Hash of the day's messages + confirmed entries it was built from |
| updated_at | INTEGER | |

## profile_summary

Single row, `id = 1`.

| Column | Type | Notes |
|---|---|---|
| text | TEXT | <= ~400 words, generated |
| my_notes | TEXT? | **(new)** Text I write myself (goals, diet). Never overwritten by regeneration; sent alongside |
| built_from | TEXT | **(new)** Latest day_summary date included |
| updated_at | INTEGER | |

## usage_log **(new table, spec 10)**

| Column | Type | Notes |
|---|---|---|
| id | INTEGER PK autoincrement | |
| created_at | INTEGER | |
| purpose | TEXT | `chat` `day_summary` `profile` |
| date | TEXT? | Day the call was for |
| model | TEXT | Model ID actually used (from the response) |
| input_tokens, output_tokens | INTEGER | |
| cache_creation_tokens, cache_read_tokens | INTEGER | |
| stop_reason | TEXT? | |
| prompt_version | TEXT? | `PROMPT_VERSION` that made the call (CL-18); null on rows written before it |
| request_id | TEXT? | Anthropic `request-id` response header (forwarded by the hosted proxy, 24 HA-13); matched against `GET /api/credits` `recentRequests[].anthropicRequestId` to fill `credits_micro`; null on older rows |
| credits_micro | INTEGER? | Credits charged, in micro-credits, from the server after settlement (24 HA-72, UL-07); null until matched and on pre-hosted rows; device-local only, excluded from backup and Drive sync (24 HA-73) |

## Nutrient catalog

Every value Health Connect's `NutritionRecord` accepts is loggable (checked against the
connect-client reference on 2026-12-06: `energy`, `energyFromFat` and 40 `Mass` fields).
The catalog lives in `core/model/NutrientCatalog.kt` and is the single place that knows a
nutrient's key, display name, unit, and Health Connect field. *(test: every HC field has
exactly one catalog entry; every entry maps to an HC field)*

Core (columns on the row): `kcal` -> energy, `protein_g` -> protein, `carbs_g` ->
totalCarbohydrate, `fat_g` -> totalFat, `fiber_g` -> dietaryFiber.

Extras (in the `nutrients` map), with the unit the app and Claude use:

| Unit | Keys (Health Connect field in camelCase) |
|---|---|
| kcal | `energy_from_fat` |
| g | `sugar`, `saturated_fat`, `trans_fat`, `monounsaturated_fat`, `polyunsaturated_fat`, `unsaturated_fat` |
| mg | `cholesterol`, `sodium`, `potassium`, `calcium`, `iron`, `magnesium`, `phosphorus`, `zinc`, `copper`, `manganese`, `chloride`, `caffeine`, `vitamin_c`, `vitamin_e`, `niacin`, `pantothenic_acid`, `riboflavin`, `thiamin`, `vitamin_b6` |
| mcg | `biotin`, `chromium`, `folate`, `folic_acid`, `iodine`, `molybdenum`, `selenium`, `vitamin_a`, `vitamin_b12`, `vitamin_d`, `vitamin_k` |

Health Connect valid ranges (validated before any write, HC-11): energy and energy from
fat 0-100000 kcal; protein, carbohydrate, fat, fibre, sugar and the fat subtypes
0-100000 g; every other nutrient 0-100 g (after unit conversion).

## Number display

Stored values keep full precision; these rules apply wherever a number is shown or copied
as text (chat totals strip, reviews, Food log, My Foods, dashboard, copied summaries).

- ND-01 One shared formatter in `core/` turns a value and its unit into display text. No
  screen formats a nutrient or volume itself; the dashboard uses it too. Counts that are
  not nutrients or volumes (token counts in Usage) may use a plain integer formatter.
  *(test: no screen under `ui/` formats a nutrient or volume itself)*
- ND-02 Rounding: kcal to a whole number; grams to 1 decimal place; mg and mcg to 1
  decimal place; mL to a whole number; any other unit (servings, cups, pieces, portions)
  to at most 2 decimal places. A trailing `.0` is dropped (`65.4 g`, `27 g`,
  `1,123 kcal`). Whole parts of 1,000 or more use the phone locale's grouping separator
  (`1,450 mL`, `2,000 kcal`). Values below the shown precision but above zero show as
  `<0.1` in their unit. *(test: 65.39999999999999 g shows as 65.4 g; 1450.4 mL shows as
  1,450 mL)*
- ND-03 Totals are summed at full precision and rounded once for display, never summed
  from rounded parts. *(test)*
- ND-04 Editable fields show the stored value with the same rules and accept up to 1
  decimal place for g, mg and mcg (CF-02 still rejects negatives).

## Not stored in Room

- Ahaarly session token: `SessionStore` (spec 19). Never in Room, logs, backup or crash output.
- Credits, lots and purchases: authoritative server only (24 HA-73), never in Room or backups. NV-12a keeps an account/session-scoped display summary in DataStore, excluding recent request identifiers; never synced or sent to telemetry.
- Models: pinned in `core/` per tier (24 HA-03); no stored model or effort.
- Photos: files under `filesDir/images/<date>/<uuid>.jpg`, already downscaled.

## Learning data (planned)

RSI-07..10 ([spec 33](33-ai-continuous-improvement.md)) keeps personal preferences and confirmed foods in existing local models and approved backup/sync paths. No central chat/user memory store. Shared non-personal candidates, evaluations, revisions and audit history live in the backend learning schema (18). No new Room table for shared lessons in v1; runtime uses released compatible instructions only.

RSI-17..19/22..25 ([spec 33](33-ai-continuous-improvement.md)): typed graph state and receipts stay turn-local in v1, with no new shared decision cache. Optional memory indexes are derived from versioned non-personal learning records; PostgreSQL approval/revision state remains authoritative, with expiry/invalidation and rebuild tests. No user memory table or mandatory vector extension.

## Migrations

Schema is exported. Every version bump ships a Room migration and a migration test.
Destructive migration is never enabled.

### Conversations and My Foods (schema 2)

The date on an existing message is retained. `chat_id` points to a chat with its
own title, optional default food day, creation time, and last-used time. Migration
creates one default chat for each legacy message date. Food entries keep their own
date and link to the original proposal message. Fibre can be absent in a food entry.

My Foods stores the reference portion, an optional equivalent weight or volume,
product size, aliases, and a nutrient map. The map contains known values, including
explicit zeroes. Chat actions are recorded with their source message, validated target,
and review outcome. A clipboard action is claimed before it is executed. Reviews can
be reopened from chat until they are confirmed or dismissed.

### Pending backup restore (schema 3)

`backup_restore` is a singleton (`id = 1`, `data` is JSON). It records the profile,
settings, and photos to reconcile after a local backup replaces the Room rows. The
restore writes it in that same transaction and removes it after DataStore and photo
cleanup finish. Ahaarly completes a pending restore before opening its main screens.
The migration creates the table without changing existing records.

ND regression coverage: `NumbersTest` covers rounding, grouping, non-finite values,
editor precision and locale-independent model text. `DayNutritionSummaryTest`
checks full-precision logged totals; proposals and pending removals are excluded.
Visual inspection and input testing on a device remain necessary; these unit tests
are not a substitute for auditing every UI formatting call site.
