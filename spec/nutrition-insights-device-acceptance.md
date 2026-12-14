# Nutrition Insights — physical-device and accessibility acceptance

Status: **Pending physical-device acceptance.** LI-21/22, stabilisation item 4.
Use a debug build from the same reviewed revision, synthetic or verified product data, and no live customer records. Emulator and browser automation are supporting evidence only.

## Record before testing

| Field | Evidence |
|---|---|
| Tested commit / build version and distribution | Pending |
| Physical device model / Android version | Pending |
| Date / tester | Pending |
| TalkBack version | Pending |
| Light/dark and font/display scale | Pending |
| Redacted screenshot references (no identifiers, account or health data) | Pending |

## Manual acceptance checklist

| Check | Expected result | Status |
|---|---|---|
| LI-26 ordinary verified product | Red and green labels coexist, warning-first, no clipping or horizontal scrolling in light and dark | Pending |
| LI-26 narrow display, 150% and largest supported text | Badges wrap; text, actions and sheet remain usable | Pending |
| LI-12 info action and sheet | 48dp target, accessible name; TalkBack announces sections, values, units, thresholds, version and disclaimer | Pending |
| LI-12 keyboard / Back | Enter opens; Escape/system Back/Close dismisses; keyboard focus returns to opener; no unexpected keyboard | Pending |
| LI-24 missing and contradictory checks | Unknown is not low; large-portion warning suppresses contradictory low badge; oil exception and missing-data reason are readable | Pending |
| LI-25 edit and scanner | Current approved barcode result; modifying nutrition/identity invalidates old v2 badges; fresh unverified capture not definitive; no data auto-approved | Pending |
| LI-14 preference | Turn off in Settings; badges, filters and open insight sheet disappear; turn on restores eligible views | Pending |
| LI-27a discovery | AND filters, selected states, Clear, previous-results notice, loading/empty/incomplete, retry and continuation; TalkBack announces progress and identifies product-specific details | Pending |
| LI-27a offline / version change | Clear error; retry works; opening details reloads current approved version; stale result not claimed current | Pending |
| LI-27b admin at 320px and desktop | Provisional and approved previews distinct; keyboard recalculation, missing data, delayed/out-of-order responses, no save or approval from preview | Pending |
| LI-22 release safety | Release build has availability false; no unofficial statutory label or medical advice; Terms link works | Pending |

Record each check as passed, failed, or blocked with a redacted observation and evidence location. Recheck impacted scenarios after code changes. Do not mark LI-21 Built until the physical checks, final CI, production performance and live Terms gates are all accepted. Do not change the release feature flag from this checklist.

## Supporting automation

- Android Compose smoke checks: v2 info sheet, opt-out, light/dark compact labels at 280dp and 150% font scale.
- JVM token contrast checks for concerns, strengths and uncertainty (4.5:1).
- Authenticated admin browser fixture: live recalculation, computed badge contrast, 320px layout and keyboard.
- CI artifact screenshots are synthetic and not physical-device evidence.

Actual run references/results: pending for this revision.
