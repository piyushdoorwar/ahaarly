# Ahaarly UI preview

Run this command from the repository root and open [the preview](http://127.0.0.1:8765).

```sh
python3 ui-preview/serve.py
```

Select **Continue with Google** and choose Ananya Rao. Sample chats, meals, drinks,
and saved foods are ready to browse. From chat, choose **Set up API key** and
**Use demo key** to try sending messages.

- Send `I had two rotis and a bowl of dal for lunch`, then edit a portion and save the estimate.
- Log `I had 2 rotis for lunch` and save it, then send `Actually it was 3`. Review the
  changes and save to update that entry. Try `Make it half` with an unsaved estimate to
  replace the open card.
- Send `I drank 350 mL water`, then open Dashboard and view Drinks.
- Choose **Add water** in the chat + menu, or select **Water reminder tap** above the preview,
  then save: the drink appears in the chat. Edit or delete it in View drinks to see the card change.
- Select **Health Connect checking**, then open Dashboard. Check that local totals appear
  immediately and the header icons settle without moving the other actions. Switch to
  **Health Connect unavailable** to try the unavailable icon and its explanation.
- Food sources (spec 15): send `I had oat crunch cookies` for an invented Ahaarly catalog row,
  `I had a peak bar` to be asked which one, `I had millet puffs` for the web search card (**Search** or
  **Not now**), or `I had ragi wafers` to search and then **Scan barcode**, which a page without one needs
  before the product is shared. Review rows show where their values came from. Switch **Connections** to
  **Catalog unavailable** for an estimate from memory, or **Offline** with a card open.
- Send `I drank a coke` to get a choice card, pick a size and select **Send**.
- Send `Open the dashboard` or `Scan a barcode` to open that screen from chat.
- In My Foods, open **Barcode → Look up barcode**, then **Scan unknown barcode**. Choose **Photograph the
  label**, capture the sample photo, and send it with the demo key. Review and save
  the product to see the catalog sharing prompt. Choose **Save to My Foods only** to
  keep the product local.
- The demo account is a catalog seeder. Open **Barcode → Add to catalog**, scan the sample
  barcode to see the already-listed result, then choose **Scan next** and scan the
  unknown barcode. Submit the reviewed sample label to return to the scanner.
- Switch **Connections** to **Offline** to try failed sign-in, chat, catalog, Drive, update, and sync flows. Switch back to **Working** to retry.
- In **Offline** mode, scan the unknown barcode. **Enter manually** keeps its number in the editor. For a saved food, **Re-check catalog** keeps its existing values available for manual editing.
- From **Settings > Backup > Export or import > Import backup**, choose **Use sample backup** to see which local entries would be removed. **Cancel** returns without restoring. If you restore with nutrition access enabled, the demo's saved nutrition records are visible under **In Health Connect only** in Food log.
- Select **Claude follow-up fails**, send a chat message, then open **Settings > Usage**. The completed request appears in the call count. Switch to **Working** to retry the message from its inline error.
- Select **Claude key rejected** to see **Open Settings** beside **Retry** and **Discard**. Select **Update required** to review the prompt in sign-in, Profile, and online barcode lookup.
- Log and review a bowl of dal to see a repeat meal offered for **Save to My Foods**.
- Open the sample **Packaged food receipt** chat to inspect the shared food-log,
  My Foods and catalog-status card (OC-01, PK-08/18). The packaged outcome is a
  static layout fixture; live View/Undo and save transitions are tested in Android.
- Open **Food log > Add food > Log manually** to enter a food and review it before saving.
- Open **Lunch and water** from the chat menu, then tap **Food log** in the header.
  Open a lunch entry's menu and choose **Open in chat** to jump to its proposal.
- Choose **Save to My Foods** from a Food log row. Review the AI draft and its portion
  calculation. Edit a nutrient to see the scaled value beside it before saving.
- Connect demo Drive in **Backup**, then select **Drive backup overdue** in **Connections**. **Back up now** clears the warning.
- In the **Add food** chat, send `Which pack size should I use?`. Select a pack and send it, or tap **Other** to type an answer. Reload and resume the draft from My Foods to check the saved choice.
- In the food chat, send `I had 170 g Homemade dal`. Use **Add a weight to the saved food**
  to set one bowl to 85 g, then send the message again and review the two-bowl estimate.
- Send `I had an iced latte`, then choose Regular or Large. Send `I had another iced latte`
  in the same chat to try the remembered choice.
- Sign in as Ananya Rao to see the onboarding setup (spec 39): a stepper, the in-app Terms reader
  (scroll to the end, tick, agree), one Permissions screen with simulated system dialogs, Drive
  backup, Credits with a voucher, and Done. Switch **Connections** to **Onboarding: Drive backup
  exists** to see Restore or Start fresh, **Onboarding: credits sync slow** for the calm credits
  message, **Health Connect unavailable** for that row, or **Offline** for failures. Reload
  mid-way to check it resumes at the same step. After setup, **Settings > Permissions** shows the
  three rows and Google Drive backup, and **Run setup again** replays steps 2 to 6 (ON-14); refuse
  Camera twice to see **Open system settings**. **More** on steps 2 to 5 holds **Sign out**.
- Switch **Connections** to **Billing: working** to see **Buy credits** on Credits (spec 43). Open it,
  tap a pack and use the simulated Google Play sheet: **Pay** adds the credits, **Pay later** leaves the
  payment pending, **Close** cancels. The other **Billing:** fixtures show a pending payment on Credits,
  Google Play unable to take payments, selling switched off (no Buy credits anywhere), Ahaarly offline
  after payment (switch to **Billing: working** and choose **Check now**, or tap the same pack again to
  finish the earlier purchase), a purchase on another account, credits owed after a refund (also opens the
  **Not enough credits** sheet from chat), and the Terms gate. Set **Build** to **Site** to check that the
  site build offers no purchase. Simulated purchases last until you reload or reset.
- Select **Data can't be opened** to see the recovery screen (QR-03). **Restore from a file** and
  **Use sample backup** opens the app again; the damaged file and its copy are only described here.
- Select **Phone is full** (QR-02), then attach a photo, save a food or drink, send a message or export a
  backup. Each keeps what you entered; a photo offers **Send without the photo** when there is text.
- Use **Theme** to check light and dark mode. **Reset demo** restores the sample data after confirmation.

The preview uses fixture responses for services and device features. Camera and
dictation have sample inputs. You can also pick local photos and round-trip a
preview backup through a JSON file. Changes stay in this browser.

Use the Android app to verify device behavior and real integrations. The
[design workflow](../spec/01-architecture.md#android-ui-design-workflow) explains
where to prototype and when to update the spec and Compose screens.

## Where the preview differs from the app

The preview runs in a browser, so a few things only stand in for Android behaviour.
The specs describe the app; these notes describe the preview.

- **Manage in Health Connect** (HC-18) opens a simulated page with the same Back flow
  instead of Health Connect's own screen.
- Form dropdowns, Activity level included, use the same chevron alignment as the app's
  shared dropdown (PR-10).
- Band tooltips appear on hover and keyboard focus and close on Escape; the app uses
  Material tooltips on long-press (LK-13).

## Catalog admin preview

The browser fixture opens the production admin pages on a loopback address with
an ephemeral Access signing key and synthetic product data. It saves screenshots
of the add form, MCP review, and catalog at desktop and phone widths.

```sh
npm --prefix backend/tests/e2e ci
npx --prefix backend/tests/e2e playwright install chromium
AHAARLY_ADMIN_PREVIEW_DIR=/tmp/ahaarly-admin-preview \
  dotnet test backend/Ahaarly.Api.Tests --filter FullyQualifiedName~browser_preview
```

## Icons

To change a symbol, edit [the icon manifest](../app/icons.json) and run
`python3 scripts/fetch_icons.py` from the repository root. Refresh the preview to
load the generated artwork. Compose and the preview each apply their own sizing and tint.

Drawer acceptance (MN-01/02/04, LK-05, NV-04): open the chat drawer with **Menu** on the left of the chat header (no Dashboard row or footer since NV-04), verify no search keyboard until explicit activation, type and clear, close and reopen. In light and dark themes, verify the icon centres and text start edges align for both search states, New chat and calendar/chat history. Search is filled and borderless at rest; its focus outline does not move the contents. New chat is borderless. With enough history and search results to overflow, scroll both ways: the brand, controls and Chats label must stay fixed. Check one- and two-digit dates and a narrow viewport. On Android repeat with the IME open, largest font size and TalkBack; the browser preview is not a substitute for actual IME and font rendering tests.

ST-25a / PR-21: Profile overview ends with Sign out; Settings begins with Connections and has no account card. Confirmations keep Cancel as the safe action; unsaved Profile edits must be discarded before sign-out confirmation.

Account-deletion acceptance (GA-L1): the Settings action is at the bottom after About, and the Privacy action uses the same danger colour. The preview confirmation never submits a real account request. Android copied-log and meal-plan discard acceptance: see FU-04a and MP-24a; the browser prototype does not implement those full flows.

UP-12 / UP-14 acceptance: Settings > About shows the Version row with its status and a refresh icon, and no automatic-check switch. Check for updates in Settings: a newer version replaces the app with **Update Ahaarly** (no Later) until **Update** installs it. Select **Update required** to see the server gate. Android: verify on a Play internal-track install with a newer build on the track (open the app, see Update Ahaarly, cancel Play once, then update and keep data), and that the site APK shows only the Version row.

LK-31 Health Connect switches: open **Settings > Health Connect** and turn **Sync logged drinks** off. Every switch on the page locks, the drink switch shows **Saving…** and stays where it was, then moves once the save finishes. Turning a switch on asks for the permission first and saves after **Allow**. In **Offline** the switch keeps its saved value and names the setting it couldn't save. Android: the same on both builds, with a **Retry** button under the error and TalkBack reading the pending and error lines.

LK-31 Settings switches: in **Settings**, turn **Show label insights** off. Every switch locks, **Saving…** shows under it and the switch moves once the save finishes. In **Offline** it keeps its saved value, names the setting it couldn't save and offers **Retry**. In **Offline**, turning off **Share new products with Ahaarly** or **Diagnostics and usage** fixtures the ST-21 case where the opt-out saved but its cleanup didn't finish: the switch stays off and locked until **Retry** succeeds online. Android already implements these under ST-21.

LK-27 Add drink: open **Add drink** from Today and clear the amount. **Save** turns off and the line above it says what to fix. Try a bottle capacity of 0, an invalid food day, a time like 25:00 and a later time today: each names its own blocker, and Save turns back on once the value is valid. Android: the same on the drink log, with TalkBack reading the reason on Save.

NC-01..19 chat at midnight: open a past day's chat from the menu. "Adding to" with its date shows above the message box, and food you send there has that date. Type something and press **Go to today**: it comes along. Leave a card unsaved and open the preview the next day: today's empty chat leads back to it. Run `node --test ui-preview/midnight-chat.test.js`.

CF-20..26 Select food: open the chat **+** menu, choose **Select food** and a food. Its card opens with the last logged amount and the meal of the time, with amount chips and its own **Save**. Tap the food and enter `170` `g` for a food with a known weight, or a unit of `ml` for one without a volume: **Apply** turns off and the line above it says why. Switch **Connections** to the review save failure to see **Retry**. Run `node --test ui-preview/saved-serving.test.js ui-preview/chosen-food.test.js`.

LK-27 Rename chat: open a chat's menu, choose **Rename** and clear the title. **Save** turns off with "Enter a title." beside it and comes back once any title is typed; while a suggested title is loading, only its progress shows. Run `node --test ui-preview/rename-chat.test.js`. Android: the same, with TalkBack reading the reason on Save.

LK-27 Type barcode number: open the scanner and choose **Type barcode number**. With the field blank, **Look up** is off with "Enter the barcode number." beside it; type `123` and the line asks for a valid 8, 12, 13 or 14 digit barcode. A valid code turns Look up back on. Run `node --test ui-preview/barcode-entry.test.js`. Android: the same, and on **Attach barcode** for **Confirm barcode**.

LK-19a / DH-20 / DH-14 acceptance: in Dashboard Today with steps enabled, tap refresh, observe a stable spinning slot and unchanged-data toast; repeat in Offline for failure and with reduced motion for static progress. On Drinks the date card has sync-review (when enabled) and add icons, and sync still requires review. Android: verify real changed, unchanged, empty and error results, repeat taps, permission changes and TalkBack. In Settings check the Play update status and progress.

BK-24a acceptance: open Backup, connect demo Drive, tap Back up now. Observe preparation, simulated acknowledged progress and finalization in the button area; no duplicate footer status. Success appears in Google Drive; Offline shows failure in the same section. Android device acceptance uses real staged bytes, not these demo steps, and must cover first backup, incremental, reused photos, failure/retry and changes during transfer.

LK-27 My Foods editor acceptance: open a new food, verify the disabled Save reason by the action; fill name, positive portion/unit and required nutrition (zero is valid), observe the reason update without moving focus; enter an out-of-range optional nutrient or incompatible equivalent, then correct it. Verify Save enables only when the fixture is valid. Run `node --test ui-preview/food-editor.test.js` for the fixture gate regression tests. Real device/browser visual and accessibility review remains separate.

LK-26 clipboard acceptance: long-press a message and Copy; a successful fixture clipboard write shows Copied for 1.5 seconds, denied/unavailable clipboard shows failure without confirming the action, and rapid repeated action activation while a copy is pending does not duplicate it. Run `node --test ui-preview/*.test.js` for preview gate and clipboard unit tests; real browser permissions/device clipboard acceptance remains pending.

LR-05 preview: in the food chat attachment menu choose **Use sample nutrition label** (a synthetic fixture), send with no AI key, verify catalog name is filled and quantity blank; enter 25 g and open the existing nutrition review (25 kcal, no automatic save). Cancel preserves the composer attachment. Android device acceptance uses a real decoded catalog barcode, a miss/offline lookup, a saved-food conflict and a clear label with no barcode.

MP-60..69 preview: sign in and open the **Meal plan** tab. Tap Plan my day, switch slot tabs, then Swap dinner for something lighter and see only Dinner change with an Updated mark. Add to today's log adds a message and an editable review to today's chat with no AI call (Review pending, then Logged after saving; deleting the entries clears Logged). Meals I plan in Profile changes the tabs. The chat's plan card from **Meal plan feedback fixture** is read-only. Planner replies are canned, not personalized or allergy checked. Review on Android separately.

GA-L6/LK-26/27 recovery fixture: in Settings request simulated account deletion, confirm, then on the mock pending-deletion gate confirm Cancel request. Observe verification and blocked repeat actions; Offline retains the fixture with an error, Working simulates verified return to chat. No real account request or credentials are used. Reset exits the fixture.

BC-05 / LK-27 packaged portion acceptance: open the sample barcode in Day Chat, clear or correct Amount eaten, try a quantity that exceeds supported nutrient limits, and correct the date or time. Review nutrition stays disabled with a visible accessible reason until valid; the other input fields stay intact. Blank time remains optional. No fixture save occurs until the existing confirmation. Run `node --test ui-preview/packaged-review.test.js`; device/browser acceptance remains separate.

CF-04a / LK-26/27 drink proposal acceptance: open a proposed drink from the card or review sheet; enter zero, excessive volume, invalid date/time and a future instant. Correct inputs without losing the draft. Apply and Remove show scoped pending feedback, prevent duplicate clicks/dismissal and return only on local fixture commit; storage failure retains values. A removed final row closes the empty review. No Health Connect sync before confirmation. Run `node --test ui-preview/drink-proposal.test.js`; actual device/browser acceptance remains separate.

CS-01 acceptance: send a food logging request with enough history to overflow. Verify smooth follow to the completed Review and save/choice/error action, including a long result. Scroll upward before the response arrives: the position stays anchored and the centered circular down-arrow (Jump to latest message) appears over the bottom of the scroll viewport, without a dedicated row; return to the bottom or activate the arrow to resume. Check that it disappears at the end and when following, stays above suggestions/composer at both device widths and in light/dark themes, and is keyboard accessible. Search jumps override follow; modal open and reduced motion do not animate the underlying chat. Device acceptance also checks late same-message cards and IME changes. Run `node --test ui-preview/chat-follow.test.js`.

FL-18: on a food day with **In Health Connect only**, choose **Health Connect-only recovery fails**, then Add back or confirm Remove. The row/dialog retains the record, shows pending/error, locks conflicting actions and allows retry in Working mode. Choose **Health Connect-only record changed** for fresh-review handling. These are synthetic records and failures only.

## Approved design review (LK-33–40)

The preview always opens the single approved 16px-gutter design with the quiet composer border, seven-value spacing scale, and field-only resting outlines. Use **Device** for the simulated viewport (360×640, 412×820, 600×900, and for NV-17 640×360, 840×1180 and 960×600), **Text** for approximate large text and **Theme** for light/dark. These controls preserve the open screen, input and demo data. Use a wide desktop window for exact geometry. Review Settings, Profile, Food log, Dashboard, My Foods, Chat and review dialogs in both themes. No design or composer variant selector remains. Android font-scale and physical-device acceptance and admin/public fixture alignment remain separate. Run `node --test ui-preview/design-draft.test.js` for token/contrast/control checks.

Automated browser review: `npm --prefix backend/tests/e2e ci`, `npx --prefix backend/tests/e2e playwright install chromium`, then `AHAARLY_UI_REVIEW_DIR=/tmp/ahaarly-ui-review node ui-preview/design-review-browser.cjs`. The path-filtered **UI preview visual review** workflow uploads synthetic screenshots and checks computed geometry/contrast and unsaved-input preservation. Screenshots are review evidence, not an approved golden baseline or physical-device sign-off.

LI-10..14: open My Foods > Rolled oats, use About these labels, then How these are worked out and Back to labels. Check the same info control on its linked Food log row and in a packaged-food preview. Settings > Show label insights hides all insight controls; this is experimental synthetic data and does not enable release display. The final nutrition review never includes these labels.

RSI-06: in Day Chat or My Foods chat, attach the sample nutrition label and the second product label, then Send. The preview keeps the entire draft and prompts one-product-at-a-time review; remove the unrelated photo. These are fixture identities, not actual barcode/OCR recognition. Persisted ambiguous replies cannot retry unchanged photos.

LK-22/40: nutrition confirmation, packaged portion, food editor and entry editor actions use a non-scrolling footer in the preview. The visual review workflow exercises local label review, checks that the final Save stays in the device and does not move when scrolling the nutrition content. Browser/device acceptance remains separate.

Management review: the fixed plan shows only in the Meal plan tab, not on the Dashboard (DH-26), and the daily chat + menu has no planning action (MP-70). Profile supports structured local draft choices, country search, food dislikes and a pinned Save with a local-save-failure fixture. Activity refresh has updated, empty, unchanged and transient failure fixtures. Preview planning output is synthetic, not personalized or allergy checked. No production change.

Management browser review additionally exercises the Today/weekly dashboard, updated/failure/empty steps, opening a plan's owning chat, structured Profile selections and save failure/retry, food log, Settings suggestion switch, Health Connect, Backup and Usage at 360px and 600px. Screenshots are synthetic review evidence; actual device acceptance remains pending.

Sign-in/navigation demo review: sign out to see the single preview design. Authentication and Terms scenarios remain synthetic fixtures, not production approval. The vector thali uses theme tokens, staggered rising steam, gently drifting bowls and a faint breathing halo on an 8-second loop. It is still with reduced motion, in recovery/busy states, or during dialogs; hidden tabs pause motion. Google selection opens a synthetic agreement (no credentials/network); compare failure, expired credential, updated Terms, waitlist, deleted and rebind fixture modes. Not now on first acceptance discards the temporary gate; updated Terms keeps access gated. Use the draft Profile/AI/food editor Back or Escape to review the shared unsaved-changes dialog. NB-12 explicitly excludes browser predictive motion; Android arrow/gesture transitions and physical-device checks remain unimplemented.

ST-20/21/PK-19 Settings review: select a glass preset or Custom, enter 0 then a valid comma decimal; try preference-save-failure/Working and Retry. Retention and glass keep the persisted value while saving. The packaged-food save preference sets the portion sheet default; explicit choice remains possible. The browser uses synthetic local data only.

## Cross-surface acceptance

See [coverage.md](coverage.md) for the screen/overlay inventory and open gates. The normal visual workflow now also exercises photo retention and packaged-food saving in Settings, and glass size in Profile > Daily targets. The authenticated SC-22 fixture and public origin Playwright suite load a separate draft stylesheet only on loopback for WS-11/12 screenshots. Production styles and public routes are unchanged. Inspect CI artifacts before approving draft design choices.

WS-13: public website refreshed to match the current Day Chat header, plus attachment chooser, review receipt and updated feature/install copy, with illustrated Dashboard/My Foods. The public E2E screenshot suite now checks the actual site CSS, not a draft overlay. Admin real-form contrast checks cover both themes. App preview remains separate; native draft choices are unchanged.

Canonical polish (LK-08/27/41/42): empty chat retains the estimate warning, not an idle Send hint; starter cards and their labels are centered. Scroll the drawer and other app content normally (no visible scrollbar); label details use a 16px glyph with 48px independent target. Browser review checks the centered geometry, scrollability and icon dimensions.

LK-43..46: Settings uses flat grouped Connections and Legal rows with plain aligned icons and retained chevrons. Account and empty-chat starter cards are filled, not outlined. Field/focus/error outlines and complex nutrition surfaces stay intact. Review in light/dark, narrow/wide and larger text.

DH-21..24 and PR-15: Dashboard Today/Last 7 days use filled metric surfaces, plain header glyphs, compact targets and next-meal summary, preserving Steps refresh and source states. Profile avatar edit opens a photo action sheet with Change/Replace and conditional Remove; preview photo edits remain staged until Save changes.

## Play store graphics

`node ui-preview/store-graphics-browser.cjs` (after the Playwright install above) renders the
Play listing graphics (PL-15a) into `ui-preview/store-graphics/`, which git ignores: the
512 x 512 icon from `store/play-icon.svg`, the 1024 x 500 feature graphic from
`store/feature-graphic.svg`, and six 1080 x 1920 phone screenshots of the seeded demo
account. The **Play store graphics** workflow runs the same script and uploads the files as
the `ahaarly-play-store-graphics` artifact, ready to upload in Play Console.


WS-14 admin modernisation uses the real authenticated browser preview (`backend/tests/e2e/admin-preview.mjs`), not the Android mock. New artifacts: `admin-review-queue-light.png`, `admin-review-queue-dark.png`, `admin-review-queue-phone-dark.png`; shared overview captures also reflect the compact shell. CI/live visual acceptance pending.

WS-14b: admin-catalog-dark.png and admin-review-bulk-selected.png are generated by the actual authenticated admin browser fixture, not Android mock screens.

WS-14c: admin-review-detail-dark.png and admin-review-detail-mobile-dark.png complement admin-review.png and the existing editor light/dark and narrow captures. Admin previews use the real authenticated server-rendered pages.

WS-14d: authenticated browser preview also captures admin-catalog-demand-light.png, admin-catalog-demand-dark.png and admin-catalog-demand-phone-dark.png; overview screenshots show the new priority sections.

WS-14e: admin-operations-{learning,reports,deletions}-{light,dark}-{1320,393}.png generated by real default authenticated browser fixture. The cross-page audit checks all seven admin destinations at three viewport widths in both themes. Populated learning/report states also exercised by server integration tests; no production learning enablement.

Credits ring acceptance (NV-12): the ring on the right of the chat header shows the share of credits left (62 with the demo voucher). Use **Connections** to see **Credits running low** (warning colour), **No credits left** (0, danger colour) and **Credits not loaded** (track only). Hover or focus shows the label as a tooltip; tapping opens Credits, and Back returns to Chat.

## Still to design

- **Meal plan (bottom tab):** built as MP-60..69 (fixed plan table, slot tabs, small planner chat). Day-by-day planning for other dates is out of scope.
PR-16..19 / ST-25 preview: open Profile for the overview (Personal information, Daily targets, Food preferences). Edit a value on one page, go Back (Keep editing or Discard), and Save changes saves every page's edits. Glass size is under Daily targets. Settings lists Legal just above Account management, and the Dashboard header Daily targets icon (flag) opens Daily targets on the Dashboard tab, where Back and Save return to the Dashboard (PR-19). No production change.

NV-14 / UC-14/16/18 preview: open Food log, then Profile, then press Escape (the preview's system back): you return to Food log, then Chat, then nothing. Each tab keeps its scroll position while another is open. Selected chips show a check mark (the Today / Last 7 days switch does not). The preview models no page-to-page motion (NB-01 and NB-13 are checked on a device).

DH-25 preview: Dashboard, Last 7 days. Calories and Protein open the food log from a header icon, and the daily average sits beside the selected day with its target and difference. No production change.

## Automatic calorie goal (spec 41, CG-11..CG-16a, CG-22)

Use the **Calorie goal** control in the toolbar. **Demo data** keeps the demo Profile as it is (it starts on
**Fixed** at 2,000 kcal, CG-12). Each fixture sets the demo Profile to invented details on **Automatic** and supplies
its own Health Connect weight and activity days: **E1** (lose weight, 400 active kcal a day, 1,940 kcal), **E3**
(raised to the 1,200 kcal minimum, 1,210 kcal), **E4** (gain weight, half the activity average, capped at 500, 3,050 kcal), **E5** (2 of 7 days, no
credit, 1,840 kcal) and **M1** (sex not set). The numbers come from `calorie-goal.js`, the same calculation as the
spec's worked examples; run `node --test ui-preview/calorie-goal.test.js`.

- Dashboard, Today: the calories line reads "of 1,940 kcal · … left" followed by **Auto**, which opens
  **How today's goal is set** with the breakdown, the estimate wording and **Change in Daily targets**. With M1 the
  card shows **Add your details** instead of **Set target**.
- Profile > Daily targets: **Automatic** or **Fixed** above the calories value. Automatic shows "Today: N kcal", the
  breakdown and the estimate wording, or one row per missing item that opens Personal information. Switching to
  Fixed keeps the last Fixed number, or fills in today's automatic goal when there is none.
- Profile > Personal information: optional **Weight (kg)** and **Height (cm)** after Sex. A saved value is dated today,
  so it wins over an older Health Connect reading (E1's weight comes from Health Connect three days ago).
- Last 7 days > Calories > **Daily values** marks each target "(automatic)".
- **Health Connect unavailable** or **Offline** in Connections gives the goal from Profile values only, with no
  activity credit; E1 then asks for a weight.

Where the preview differs: it keeps no target history, so every day of Last 7 days shows today's automatic goal; it
works the goal out live rather than once per food day (CG-09); choosing Automatic asks for no Health Connect
permissions and there is no **Connect** row (CG-17); the Goal field is added to Personal information beside the
preview's existing Activity level; sex **Other** counts as not set.

## Weight and height from Health Connect (spec 41, CG-23..CG-28)

Profile > Personal information. Use **Weight and height** in the toolbar for invented fixtures: **Health Connect
reading** (72.4 kg and 172 cm with their source lines), **Newer typed value over a reading** (75 kg entered today,
the older reading named under it; empty the field to see what Save will use), **No Health Connect permission**
(**Read from Health Connect** appears while the calorie goal is Automatic) and **Read failed**. **Read from Health
Connect** and **Retry** stand for the system request and the retry.

## Automatic protein target (spec 44, PT-01..PT-22)

Use **Protein target** in the toolbar: **P1**, **P2**, **P6**, **P12** (the spec's worked examples) and **Missing
height**. Each sets the demo Profile to invented details with protein on **Automatic**. Profile > Personal
information has **Strength training**; Daily targets has its own **Automatic** or **Fixed** above protein; the
Dashboard shows **Auto** after the protein line, and Last 7 days marks the target "(automatic)". The preview keeps
no target history, as for calories. `node --test ui-preview/protein-goal.test.js` checks P1 to P16.

## Allergen warnings (spec 45, AW-01..AW-24)

Use **Allergen warnings** in the toolbar: it selects the allergy and adds an invented food to My Foods (V1, V5, V10,
V13, V18, V20 and a packaged food that is not checked). Open it in My Foods, or log it and open the review. The
warnings show on the barcode portion sheet, the review sheet and the food editor. `node --test
ui-preview/allergen.test.js` runs the spec's vectors. `allergen.js` holds a copy of the word table.
