# Screen and state review inventory (LK-25)

This inventory maps the browser preview's visible pages and overlay handlers to requirements.
It is a coverage ledger, not a statement of release acceptance. All data and account flows are
synthetic; production Android, public content and authenticated actions must be tested separately.
The automated test fails if a new page/overlay is added without an inventory entry.

| Page | Requirement family | Review evidence / planned check |
| --- | --- | --- |
| signIn | GA-05/05b..f | Current and draft browser journey |
| onboarding | ON-01..16 (39) | Browser journey + onboarding.test.js |
| deletionReceipt | GA-L2a/L6 | Account deletion fixtures/unit tests |
| database-damaged (Connections fixture) | QR-03 (47) | data-recovery.test.js; phone check pending |
| privacy | GA-L1, RL-16 | Manual review |
| day | DC, CS, SK, CF, MP | Browser journey |
| foodLog | FL, HC-19 | Browser journey + recovery tests |
| dashboard | ND, DH, CG-16 | Browser journey + calorie-goal.test.js |
| mealPlan | MP-60..69 (fixed plan, slot tabs, planner chat) | Browser journey |
| nutrition | ND-01..04 | Manual review |
| drinks | DH-10..20 | Unit + manual review |
| foods | MF, BC | Browser journey |
| foodDetail | MF, LI-10 | Browser journey |
| foodChat | MF, LR, RSI-06 | Unit + manual journey |
| settings | ST-20/21, LK-31, PK-19 | Browser journey |
| credits | HA-15, HA-70 | Browser journey + parity tests |
| redeemVoucher | HA-41, HA-70a/b | Browser journey + Terms-gate tests |
| buyCredits | BL-11..BL-23, BL-25 (43) | Billing Connections fixtures + billing.test.js |
| health | HC, LK-31 | Browser journey |
| permissions | ON-14 | onboarding.test.js; phone check pending |
| healthPermissions | HC-18 | Simulated device page, manual |
| profile | PR, MP-01..04, CG-11..13, CG-16a | Browser journey + calorie-goal.test.js |
| backup | BK, DS | Browser journey + unit recovery |
| usage | UL-05a | Browser journey + clear tests |

## Overlay groups

**Consent, account and legal (GA, PL, ST)**: `google`, `welcome`, `termsAcceptance`, `termsDeclined`, `fixtureRecovery`, `accountDeletion`, `signOut`, `source`, `terms`, `privacyPolicy`, `resetDemo`, `sysPermission`, `driveConsent`, `leaveSetup`, `redeemOnb`, `noCredits` (HA-71, ST-17/19), `playSheet` (simulated Google Play sheet, BL-25).

**Chat, navigation and profile (DC, CS, NB, PR, MP)**: `menu`, `openDay`, `chatOptions`, `rename`, `attachments`, `pickPhoto`, `photo`, `dictation`, `messageActions`, `share`, `chooseEntry`, `appLockOff`, `discardChanges`, `discardDraft`, `discardFoodSession`, `discardFailedReply`, `replaceDraft`, `signOutEverywhere`, `removeChatDrink`, `deleteChat`, `addFoodOptions`, `discoverCatalog`, `savedFoodOptions`, `sameFood`, `deletePhoto`, `keptPhotos`, `deletePhotos`, `spreadsheet`, `profileCountry`, `profilePhotoActions`, `finishExistingFood`.

**Food, label and review (CF, FL, MF, LR, PK, BC, SC, LI, RSI)**: `localLabel`, `review`, `webBarcode`, `editItem`, `pickFood`, `serving`, `logOptions`, `mealOptions`, `moveMeal`, `removeMeal`, `healthDifference`, `removeFood`, `barcode`, `labelInsights`, `labelMethodology`, `webSearchFixture`, `webProductReview`, `barcodeActions`, `barcodeOptions`, `cardMeal`, `scanner`, `packaged`, `foodSaveRecovery`, `discardFoodSaveRecovery`, `foodEditor`, `shareCatalogProduct`, `seedAlreadyListed`, `deleteSaved`, `removeHealthRecord`.

**Hydration and preferences (DH, ST, HC, UL)**: `editDrink`, `addFluidAmount`, `deleteDrink`, `syncDrinks`, `shareConsent`, `permission`, `clearUsage`, `usageOptions`.

**Backup (BK, DS)**: `driveAuth`, `driveAccount`, `deleteDrive`, `driveMore`, `backupFile`, `importBackup`, `driveList`, `restore`.

## Cross-surface review

| Surface | Existing browser contract | Draft comparison |
| --- | --- | --- |
| Android-style local preview | design-review-browser.cjs; 360/412/600 frame controls, light/dark, text scale, reduced motion | LK-33..40 single approved preview; GA-05b..f and NB-05/06/10 prototype |
| Public site | origin.spec.mjs: native download, static links, deletion failure, legal footer, no-JS, refreshed demo keyboard/save/reset | WS-13 applied spacing and outlines to actual HTML; home/privacy/terms/releases/deletion screenshot checks |
| Admin | admin-preview.mjs: SC-22, validation, native POST, pending/duplicate, uncertain result, clipboard, no-JS, touch and density | WS-13 real field contrast and shared spacing; historic WS-11/12 draft comparison retained |

## Outstanding acceptance and design decisions

- LK-33..40 use the approved single 16px preview design; remaining native Compose parity and WS-11/12 production web styles require separate implementation and acceptance. Full normalization of every CSS spacing declaration, table/detail refinements, public content/one-release/navigation changes WS-01/02/04/05 and WS-06 migration remain outside the approved slice.
- GA-05b..f agreement is synthetic; server acceptance/version evidence, verified legal copy, full policy navigation and real account gates are not implemented by the prototype.
- NB-12 requires physical Android 15+ predictive-back progress/cancellation, one-pop and keyboard/TalkBack; browser does not model native motion. Review/editor-specific dirty/busy guards still need systematic native acceptance.
- Manual review: all pages/overlays in both themes, 360/412/600 and large text, empty/error/retry/offline, touch targets, focus restore, screen reader announcements, rapid activation, layout/scroll continuity. Existing automated journeys cover a subset, not all combinations.
- ST-20/21/PK-19 browser Settings fixture represents glass size, retention and save preference. Real automatic packaged-food receipt save/undo, OCR provenance, Drive/Health Connect, AI and recovery remain device/live tests.
- Reviewed 27 actual app-preview screenshots from the earlier successful workflow (49228779655). Found three visual defects: Hydration title broke mid-word at 360px, large-text sign-in actions sat too high, local-label review showed undefined time/meal. Corrected the title wrapping, bottom anchoring, label proposal metadata and local-save title; added browser/unit checks. Re-review new screenshots after CI. No golden pixel baseline or physical-device sign-off. Record ordinary/throttled input-to-feedback timing (LK-24/25, WS-08/09); admin pending-feedback timing assertions are fixtures, not production SLA measurements.
- Future/conditional features (hosted credits, multi-device Drive phase 2, ingredient insights and learning surfaces) are not current product acceptance.

LK-24/25 automated interaction timing: `interaction-timing-browser.cjs` checks Dashboard step refresh and packaged-food preference saves for scoped visible pending feedback within 400 ms, ordinary / synthetic slow response / offline modes, stable committed values, duplicate prevention and terminal outcomes. CI publishes `interaction-feedback-timing.json` with measured samples and failures. Browser frame opportunities are not native/physical-device paint measurements or real service timings; broader paths and production checks remain open.

Run `node --test ui-preview/*.test.js` and the workflows linked in README. Use screenshot
artifacts for review and record any exception against its requirement ID. Do not set Built
merely because an entry exists here.

LK-49: status-first Settings subpages, key/usage overflow sheets (`keyOptions`, `usageOptions`), optional health and usage detail disclosure, direct backup file actions and official legal links.

LK-24/25/26 critical confirmation timing extension: synthetic ordinary food and plan-linked reviews, Usage clearing and Drive backup now exercise visible pending feedback and durable terminal states. Local writes are tested offline as local successes, explicit write failures retain the review/usage rows and retry, and failed remote backup retains restore points before retry. Slow local write fixtures keep pending state measurable. CI and physical-device acceptance remain separate; this is not a production latency measurement.

LK-22/40: meal actions have contextual names and stack with enlarged text; browser geometry checks verify the targets. Food Log retry actions are siblings of the edit control; unit structure check covers nested buttons. Native saved-food picker rows and meal-action geometry are covered by component smoke tests; physical-device acceptance remains pending.

LK-24/25/26 additional synthetic timing coverage: saved-food deletion, API key removal and Drive backup deletion in ordinary, slow, offline and explicit failure modes, including partial remote deletion and retry. The full harness expects 41 click-to-visible-feedback samples; local history and unrelated records are retained and pending actions cannot be repeated. Actual browser CI and native-device accessibility/timing acceptance remain pending.


WS-14a/initial WS-14b: authenticated `backend/tests/e2e/admin-preview.mjs` captures the actual shared shell and review queue in light/dark and narrow dark, checks neutral header height, separate brand, wrapping product names, flush table geometry, page count and touch targets. Existing action timing, continuity and native form tests remain. CI and live acceptance pending.

WS-14b: real catalog light/dark and selected bulk toolbar captures; browser assertions for grouped brand, page count, selection count, clear and zero-selection disabled state, existing transport recovery. CI/live acceptance pending.

WS-14c: actual admin review comparison and product editor screenshots; browser checks explicit changed-first summary, baseline/proposal layout, responsive action bars and reserved submit feedback. Server integration asserts changed markers and prior value. CI/live acceptance pending.

WS-14d: real admin overview priorities and demand status links, active filter, narrow layout and light/dark/phone demand screenshots; HTTP integration verifies filtered ranked demand and existing authorization/evidence behavior. CI/live acceptance pending.

WS-14e: authenticated seven-destination shared-shell audit across light/dark and desktop/393/320 widths; operations screenshots for learning, reports and deletions; populated learning/report HTTP assertions retain existing approval and privacy checks. Default operations screenshot fixture is disabled/empty; populated visual acceptance and full CI pending.

WS-14 visual acceptance follow-up: reviewed item-5 real desktop/narrow captures; scrolled bulk toolbar and active horizontal navigation visibility assertions, single-line footer. Original fixture timing samples 1.6–11.6 ms (8/8 within 400 ms). Follow-up CI and live visual acceptance pending.
