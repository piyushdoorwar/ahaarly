# 20 Android barcode lookup and packaged food UX

Status: Approved (BC-07..09 three-read stability, bounded wait/zoom and local Day Chat proposal flow implemented; targeted JVM and browser tests passed, CI/device acceptance pending; existing BC-04..BC-06 changes under spec 27 built; BC-05/LK-27 portion validation and BC-02/LK-27 typed barcode reason and shared DC-10 camera initialization feedback implemented, CI/device acceptance pending)

Packaged foods can be found by scanning or typing a barcode in **My Foods** or in the
food-logging chat. Barcode lookup uses the signed-in Ahaarly session ([spec 19](19-google-auth.md))
and the PostgreSQL / Open Food Facts catalog ([spec 18](18-packaged-food-backend.md))
without making or modifying any Claude API call ([spec 06](06-claude.md)). Nothing
reaches Health Connect without the existing review table ([spec 07](07-confirmation.md),
CF-11).

> Under [spec 27](27-shared-food-catalog.md) (Approved), its lookup order (SC-04) replaces
> the server request in BC-04 and the miss actions in BC-06: My Foods, then Ahaarly's
> catalog, then a label photo or web search. Open Food Facts is no longer used.

## Entry points and capture

- BC-01 **My Foods** ([spec 13](13-my-foods.md)) adds a **Barcode** icon button beside
  **Add food** in its top bar, and a **Scan barcode** action inside the manual food
  editor. The header icon opens barcode lookup directly for ordinary accounts. Accounts
  with catalog seeding access choose a mode under the same icon (SC-17).
  The food-logging composer ([spec 05](05-day-chat.md), DC-08) adds **Scan
  barcode** to its existing `+` attachment menu alongside **Take photo** and **Choose
  photo**, keeping the single-row composer layout unchanged.
- BC-02 Selecting a barcode action opens a partial-height scanner sheet over the current
  screen. Use the shared CameraX viewfinder (DC-10) with on-device ML Kit recognition
  limited to retail GTIN formats (EAN-8, UPC-A, EAN-13, ITF-14). Offer **Type barcode number**
  as an immediate alternative and show it when the camera is unavailable or denied.
  Process frames only while the scanner is open. Scan results stay on device until a
  validated code reaches lookup (BC-04).
  Validate typed or scanned input locally with the exact GTIN-8/12/13/14 check-digit and
  canonical 14-digit rule from `PB-01` before any network request; show inline feedback
  for an incomplete or invalid code. *(test)*
- BC-07 **Stable scan and bounded wait.** Accept a camera scan only after three
  consecutive analyzer results each contain exactly one distinct, valid canonical GTIN
  and all three values match. A missing decode, invalid code, multiple distinct valid
  codes, or a different code resets the consecutive-read count; none is sent to lookup.
  Start a 30-second scan window when camera analysis is ready. If it expires, stop
  accepting frames and show **Try scanning again** and **Type barcode number** without
  discarding the current screen or opener. A retry starts a fresh window. *(test:
  three matching valid reads, reset on each ambiguous/invalid/missing result, timeout,
  retry and manual fallback)*
- BC-09 **Gentle zoom.** Apply ML Kit zoom suggestions gradually, in steps no larger
  than 0.1x and no more often than once every 250 ms, capped at 2x. Keep the camera's
  native lower and upper limits; never jump directly to an uncapped suggestion. *(test:
  step, rate and maximum bounds)*

## Local match, authenticated lookup, and nutrient mapping

- BC-03 A saved food in **My Foods** may store an optional canonical 14-digit `barcode`
  (unique when present, preserved in local Room storage and backup/restore,
  [spec 09](09-backup.md)). Before calling the server, check **My Foods** for that
  canonical barcode:
  - In **My Foods**, an existing match opens that saved food's detail page with a banner
    noting it is already in My Foods (from where I can edit it or re-check the catalog).
  - In **Day Chat**, an existing match opens the portion sheet pre-filled from my saved
    food immediately, even offline. *(test)*
  - **Re-check catalog** on a linked food looks up its saved barcode directly. Show the
    returned values in the existing food editor with the comparison from spec 13. Cancel
    leaves the saved item intact. Retry uses the same code. If the catalog has no match,
    show that result and return to the saved item on dismissal.
- BC-04 When no saved food matches locally, request
  `GET https://ahaarly.com/api/v1/products/{barcode}` with
  `Authorization: Bearer <sessionToken>` from `SessionStore` (`GA-05`, strict HTTPS host
  check via `AuthUrls`, tokens never logged or placed in URLs). Show a non-blocking
  loading sheet ("Looking up barcode...") with **Cancel**.
  Map the response through `NutrientCatalog` ([spec 02](02-data-model.md)) only:
  - `energy-kcal` -> `kcal` (`kcal`)
  - `proteins` -> `protein_g` (`g`)
  - `carbohydrates` -> `carbs_g` (`g`)
  - `fat` -> `fat_g` (`g`)
  - `fiber` -> `fiber_g` (`g`)
  - `sugars` -> `sugar` (`g`)
  - `saturated-fat` -> `saturated_fat` (`g`)
  - `trans-fat` -> `trans_fat` (`g`)
  - `sodium` (reported in grams per 100 units by Open Food Facts) -> `sodium` (`mg`,
    multiplied by `1000`); when `sodium` is absent and `salt` (grams) is present, derive
    `sodium` (`mg`, `salt * 400`).
  Leave any absent nutrient blank (`PB-02`). Set the reference portion from `basis`
  (`100 g` -> `100 g`, `100 mL` -> `100 ml`). *(test)*

## Review, saving, and fallback UX

- BC-05 **Product preview and portion sheet** (using `ui/theme` tokens and Material
  Symbols, no hardcoded colours or emojis):
  - **From My Foods:** pre-fill the existing food editor with the product name, brand,
    package quantity (`size`), canonical `barcode`, `100 g` / `100 ml` reference portion,
    and mapped nutrients. Display Open Food Facts ODbL attribution and, when
    `stale == true`, a quiet note that cached catalog figures are shown. If Open Food
    Facts omitted a required macro (`kcal`, `protein_g`, `carbs_g`, or `fat_g`,
    [spec 13](13-my-foods.md)), highlight the missing required field so I can type it
    from the packet or switch to **Estimate from label photo with AI** before **Save**
    enables.
  - **From Day Chat:** show a compact **Log packaged food** sheet with the product name,
    brand, package quantity, per-100 nutrition summary, an editable **Amount eaten**
    (`g` or `ml`, defaulting to `100` or a parsed single-pack weight/volume when
    unambiguous), meal type and date/time (defaulting to the open chat's food day,
    [spec 14](14-chat-interaction.md)), and an optional **Save to My Foods** switch (off
    when already saved). If required macros are missing from the catalog entry, let me
    fill them in or jump to **Photograph the label** (LK-97; was "Snap nutrition label for AI"). Confirming scales every
    mapped nutrient locally by `amount / 100` and adds a local, reviewable proposal to
    the current Day Chat. The scan action does not call Claude to compose this turn and
    does not write a confirmed food-log entry or Health Connect record. **Review and save** opens the
    standard review table (`CF-11`); only its explicit **Save** can persist the food
    locally or sync it to Health Connect. A committed barcode entry can use the existing
    **Log again** action to create another proposal in chat. Claude request assembly,
    prompt history and tool schemas (`spec 06`) are untouched. *(test: local chat
    proposal, no Claude call or pre-confirmation write, review/save, repeat action)*
- BC-08 **Day Chat barcode proposal.** Represent the completed scan and its matched
  product as a local user/assistant turn in the open conversation, using the existing
  append-only local proposal format. The assistant message identifies the product and
  offers the usual proposal-card review action; it must not include the barcode digits.
  Preserve the selected food day, amount, meal and any entered time in the proposed
  record. Do not create a second proposal on duplicate activation. *(test)* Terms:
  no change; existing terms cover on-device chat/log data and catalog barcode lookup,
  with no new external recipient or data use.
- BC-06 **Clear error and miss states:**
  - `404` (`product_not_found`): show "This barcode isn't in the catalog yet" with two
    clear actions: **Scan or photograph label with AI** (opening the existing photo flow)
    and **Enter manually** (opening the food editor with the barcode pre-filled).
  - `401` / `403`: route through `AuthPolicy.isAuthoritativeSignOutStatus` (`GA-06`) so
    revoked or disabled sessions return cleanly to **Sign in to Ahaarly** without losing
    local data.
  - `429`, `503`, or offline: keep the typed/scanned barcode, explain that lookup is
    temporarily unavailable, and offer **Try again** and **Enter manually**. Retry
    uses the same code. Manual entry keeps the validated canonical barcode and opens
    the existing editor. When rechecking a saved food, open it prefilled for editing
    and leave the saved item intact until **Save**.

BC-02 / LK-27 typed barcode follow-up: the **Type barcode number** dialog and the SC-19 **Attach barcode** dialog name why their action is off under the field ("Enter the barcode number." for a blank field, otherwise "Enter a valid 8, 12, 13 or 14 digit barcode."), from the same local check that enables **Look up** or **Confirm barcode**, and expose it as the action's state description. The preview gates **Look up** the same way. No network request or lookup behaviour changes. CI and device/browser acceptance pending.

BC-05 / LK-27 follow-up: the packaged portion review shows the first actionable reason near its disabled review action and exposes the reason through accessibility semantics. The same gate checks required product details, positive finite amount, scaled nutrition bounds, food day and strict optional time before review. Preview and regression tests cover correcting invalid fields without resetting other inputs. No changes to confirmation or persistence. CI/device acceptance pending.

BC-02/04/06 / LK-21/27 barcode modal continuity slice: canonical preview retains the typed barcode on rescan and makes cited web-search consent a nested confirmation with Cancel return to the barcode dialog. Native keyboard focus enters the manual barcode field or safe Cancel during a lookup/confirmation, returns to the web search action where available after confirmation cancellation, and preserves the existing validation, fallback and cancel paths. The Day Chat composer retains the attachment opener across the lookup/portion/review chain; saved-food recheck, detail and draft association and optional capture-editor barcode actions capture their actual opener or surviving fallback. Association failure retains input and prevents duplicate confirmation while busy. Native synthetic association and preview projection regressions added; CI/browser/device/TalkBack acceptance pending. No change to catalog, permission, AI billing or persistence semantics; camera-denial and physical focus acceptance remain separate.
