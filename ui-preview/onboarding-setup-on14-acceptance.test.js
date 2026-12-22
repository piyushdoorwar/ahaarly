// Tester's black-box acceptance for spec 39: Settings > Permissions and Run setup again
// (ON-14), with ON-01, ON-02, ON-06, ON-08, ON-09, ON-10, ON-11 and ON-16. Written from the
// spec and the running preview only.
const test = require("node:test");
const assert = require("node:assert/strict");
const path = require("node:path");
const { spawn } = require("node:child_process");

let chromium;
for (const id of ["playwright", "/opt/node22/lib/node_modules/playwright", "../backend/tests/e2e/node_modules/playwright"]) {
  try { ({ chromium } = require(id)); break; } catch { /* try the next */ }
}

const PORT = 8791;
const URL = `http://127.0.0.1:${PORT}/`;
let server, browser;

test.before(async () => {
  if (!chromium) return;
  server = spawn("python3", ["-u", "ui-preview/serve.py", "--port", String(PORT)], { cwd: path.join(__dirname, ".."), stdio: "ignore" });
  for (let i = 0; i < 100; i++) {
    try { if ((await fetch(URL)).ok) break; } catch { await new Promise(r => setTimeout(r, 100)); }
  }
  browser = await chromium.launch();
});
test.after(async () => { await browser?.close(); server?.kill(); });

const button = (p, name) => p.getByRole("button", { name, exact: true });
const tap = (p, name) => button(p, name).click();
const has = async (p, name) => (await button(p, name).count()) > 0;
const bodyText = p => p.locator("body").innerText();
const pause = (p, ms = 300) => p.waitForTimeout(ms);

async function session(t, viewport = { width: 1200, height: 900 }) {
  const context = await browser.newContext({ viewport });
  const p = await context.newPage();
  p.setDefaultTimeout(5000);
  t.after(() => context.close());
  await p.goto(URL);
  await p.getByRole("button", { name: /Continue with Google/ }).click();
  await p.getByText("Ananya Rao").click();
  await p.locator(".terms-reader").evaluate(e => { e.scrollTop = e.scrollHeight; e.dispatchEvent(new Event("scroll")); });
  await p.getByRole("checkbox").first().check();
  await tap(p, "Agree and continue");
  await tap(p, "Continue");
  return p;
}

async function allowDialogs(p, answers) {
  for (const answer of answers) {
    await tap(p, answer ? "Allow" : "Don't allow");
    await pause(p, 150);
  }
}

/** Finishes first setup from step 3. */
async function finishSetup(p, { permissions = false, drive = false, voucher = false } = {}) {
  if (permissions) { await tap(p, "Allow all"); await allowDialogs(p, [true, true, true]); } else await tap(p, "Skip for now");
  if (drive) { await tap(p, "Back up to Google Drive"); await tap(p, "Allow"); await tap(p, "Continue"); } else await tap(p, "Not now");
  if (voucher) {
    await tap(p, "Redeem voucher");
    await p.getByRole("textbox", { name: "Voucher code" }).fill("TEST-1234");
    await tap(p, "Redeem");
    await tap(p, "Continue");
  } else await tap(p, "Skip");
  await tap(p, "Start logging");
}

async function settings(p) {
  await tap(p, "Profile");
  if (await has(p, "Settings")) await tap(p, "Settings");
}
async function permissionsPage(p) { await settings(p); await tap(p, "Permissions"); }
const row = (p, title) => p.getByRole("button", { name: new RegExp(`^${title}, `) });
const rowName = (p, title) => row(p, title).getAttribute("aria-label");

async function switches(p) {
  await settings(p);
  await tap(p, "Health Connect");
  if (!await p.locator(`[role=switch][data-focus-action='["toggle","weight"]']`).count()) await tap(p, "Manage AI health access");
  return Object.fromEntries(await p.getByRole("switch").evaluateAll(all => all.map(e => [e.getAttribute("data-focus-action"), e.getAttribute("aria-checked")])));
}
const back = p => p.getByRole("button", { name: "Back", exact: true }).first().click();

const opts = { skip: !chromium && "Playwright not installed", timeout: 60000 };

test("ON-14 Settings has a Permissions page: three ON-06 rows, a Drive row and Run setup again", opts, async t => {
  const p = await session(t);
  await finishSetup(p);
  await permissionsPage(p);
  const text = await bodyText(p);
  for (const line of ["Saves what you approve, shows your activity, and lets Claude use it when you ask.",
    "Photos of food and labels, and barcodes.", "Say what you ate instead of typing.", "Run setup again"]) assert.ok(text.includes(line), line);
  assert.equal(await p.getByRole("button", { name: /^Google Drive backup/ }).count(), 1);
  await p.getByRole("button", { name: /^Google Drive backup/ }).click();
  assert.ok(await has(p, "Connect Google Drive"), "Drive row opens Settings > Backup");
});

test("ON-14 ON-06 each row is tappable and asks only for itself", opts, async t => {
  const p = await session(t);
  await finishSetup(p);
  await permissionsPage(p);
  await row(p, "Microphone").click();
  await allowDialogs(p, [true]);
  assert.equal(await has(p, "Allow"), false, "no second dialog");
  // An allowed row may stop being a button, so read the page text.
  assert.match(await bodyText(p), /Microphone\s+Say what you ate instead of typing\.\s+Allowed/);
  assert.doesNotMatch(await rowName(p, "Camera"), /Allowed/);
  assert.doesNotMatch(await rowName(p, "Health Connect"), /Allowed/);
});

test("ON-14 ON-11 rows show live system state after Health Connect access is removed", opts, async t => {
  const p = await session(t);
  await finishSetup(p, { permissions: true });
  await settings(p);
  await tap(p, "Health Connect");
  await tap(p, "Manage in Health Connect");
  const toggles = p.getByRole("switch");
  for (let i = 0; i < await toggles.count(); i++) {
    if (await toggles.nth(i).getAttribute("aria-checked") === "true") { await toggles.nth(i).click(); await pause(p); }
  }
  await back(p);
  await back(p);
  await tap(p, "Permissions");
  assert.doesNotMatch(await rowName(p, "Health Connect"), /Allowed/);
});

test("ON-14 ON-07 Drive backup turned on in setup shows as on in Settings > Permissions and Backup", opts, async t => {
  const p = await session(t);
  await finishSetup(p, { drive: true });
  await permissionsPage(p);
  const drive = await p.getByRole("button", { name: /^Google Drive backup/ }).innerText();
  assert.doesNotMatch(drive, /\bOff\b/, "setup said backup is on");
  await p.getByRole("button", { name: /^Google Drive backup/ }).click();
  assert.equal(await has(p, "Connect Google Drive"), false, "Backup page must not ask to connect again");
});

test("ON-14 Run setup again starts at step 2 without Terms or Back", opts, async t => {
  const p = await session(t);
  await finishSetup(p);
  await permissionsPage(p);
  await tap(p, "Run setup again");
  await p.getByText("Welcome to Ahaarly").waitFor();
  assert.equal(await p.locator(".terms-reader").count(), 0);
  assert.equal(await p.getByRole("checkbox").count(), 0);
  assert.equal(await has(p, "Back"), false);
  assert.match(await p.locator("ol").first().getAttribute("aria-label"), /^Step 2 of 6, Welcome/);
});

test("ON-14 Run setup again replays steps 3 to 6 and shows the current state", opts, async t => {
  const p = await session(t);
  await finishSetup(p, { permissions: true, voucher: true });
  await permissionsPage(p);
  await tap(p, "Run setup again");
  await tap(p, "Continue");
  for (const title of ["Health Connect", "Camera", "Microphone"]) assert.ok((await bodyText(p)).includes(title));
  assert.equal(await has(p, "Allow all"), false, "everything is already allowed");
  await tap(p, "Continue");
  await p.getByText("Back up to your Google Drive").waitFor();
  await tap(p, "Not now");
  await pause(p, 1500);
  assert.doesNotMatch(await bodyText(p), /You have no credits yet/);
});

test("ON-14 Run setup again that only skips changes no permission, switch or backup", opts, async t => {
  const p = await session(t);
  await finishSetup(p);
  const before = await switches(p);
  await back(p);
  await tap(p, "Permissions");
  await tap(p, "Run setup again");
  await tap(p, "Continue");
  await tap(p, "Skip for now");
  await tap(p, "Not now");
  await tap(p, "Skip");
  await tap(p, "Start logging");
  assert.deepEqual(await switches(p), before);
  await back(p);
  await tap(p, "Permissions");
  for (const title of ["Health Connect", "Camera", "Microphone"]) assert.doesNotMatch(await rowName(p, title), /Allowed/);
});

test("ON-14 Run setup again does not turn back on switches the user turned off, even with Allow all for the rest", opts, async t => {
  const p = await session(t);
  await row(p, "Health Connect").click();
  await allowDialogs(p, [true]);
  await tap(p, "Skip for now");
  await tap(p, "Not now");
  await tap(p, "Skip");
  await tap(p, "Start logging");
  await switches(p);
  for (const key of ["steps", "syncDrinks", "weight"]) {
    await p.locator(`[role=switch][data-focus-action='["toggle","${key}"]']`).click();
    await pause(p, 800);
  }
  const before = Object.fromEntries(await p.getByRole("switch").evaluateAll(all => all.map(e => [e.getAttribute("data-focus-action"), e.getAttribute("aria-checked")])));
  assert.equal(before['["toggle","steps"]'], "false", "precondition: switch is off");
  await back(p);
  await tap(p, "Permissions");
  await tap(p, "Run setup again");
  await tap(p, "Continue");
  await tap(p, "Allow all");
  await allowDialogs(p, [true, true]);
  await tap(p, "Not now");
  await tap(p, "Skip");
  await tap(p, "Start logging");
  assert.deepEqual(await switches(p), before);
});

test("ON-14 ON-06 Health Connect first allowed during Run setup again turns its switches on", opts, async t => {
  const p = await session(t);
  await finishSetup(p);
  await permissionsPage(p);
  await tap(p, "Run setup again");
  await tap(p, "Continue");
  await tap(p, "Allow all");
  await allowDialogs(p, [true, true, true]);
  await tap(p, "Not now");
  await tap(p, "Skip");
  await tap(p, "Start logging");
  const state = await switches(p);
  assert.ok(Object.values(state).every(v => v === "true"), JSON.stringify(state));
});

test("ON-14 ON-07 Drive connected in Settings shows On in the row and as done in Run setup again", opts, async t => {
  const p = await session(t);
  await finishSetup(p);
  await settings(p);
  await tap(p, "Backup");
  await tap(p, "Connect Google Drive");
  await tap(p, "Allow");
  await back(p);
  await tap(p, "Permissions");
  assert.match(await p.getByRole("button", { name: /^Google Drive backup/ }).innerText(), /\bOn\b/);
  await tap(p, "Run setup again");
  await tap(p, "Continue");
  await tap(p, "Skip for now");
  assert.match(await bodyText(p), /Backup is on/);
  assert.equal(await has(p, "Back up to Google Drive"), false);
});

test("ON-14 ON-02 a reload during Run setup again resumes at the same step", opts, async t => {
  const p = await session(t);
  await finishSetup(p);
  await permissionsPage(p);
  await tap(p, "Run setup again");
  await tap(p, "Continue");
  await tap(p, "Skip for now");
  await p.reload();
  await p.getByText("Back up to your Google Drive").waitFor();
  await tap(p, "Not now");
  await tap(p, "Skip");
  await tap(p, "Start logging");
  await p.reload();
  await pause(p, 800);
  assert.equal(await has(p, "Start logging"), false, "setup stays finished");
  assert.equal(await has(p, "Chat"), true);
});

test("ON-06 nothing is pre-ticked and Allow all asks Health Connect, camera, microphone", opts, async t => {
  const p = await session(t);
  for (const title of ["Health Connect", "Camera", "Microphone"]) assert.match(await rowName(p, title), /Not asked/);
  assert.equal(await p.getByRole("checkbox").count(), 0);
  await tap(p, "Allow all");
  for (const expected of [/access Health Connect\?/, /take pictures\?/, /record audio\?/]) {
    await p.getByText(expected).waitFor();
    await allowDialogs(p, [true]);
  }
  await p.getByText("Back up to your Google Drive").waitFor();
});

test("ON-06 denying Health Connect leaves every health switch off", opts, async t => {
  const p = await session(t);
  await tap(p, "Allow all");
  await allowDialogs(p, [false, true, true]);
  if (await has(p, "Continue")) await tap(p, "Continue");
  await tap(p, "Not now");
  await tap(p, "Skip");
  await tap(p, "Start logging");
  const state = await switches(p);
  assert.ok(Object.values(state).every(v => v === "false"), JSON.stringify(state));
});

test("ON-09 Health Connect unavailable: rows say so with a Play link and Allow all asks the other two", opts, async t => {
  const p = await session(t);
  await p.locator("#preview-connections").selectOption({ label: "Health Connect unavailable" });
  await pause(p);
  assert.match(await bodyText(p), /Health Connect[\s\S]*Not available/);
  const link = await p.locator("a[href*='play.google.com']").count() + await p.getByRole("button", { name: /Get Health Connect|Play Store|Install|Update/i }).count();
  assert.ok(link > 0, "Play listing link offered");
  await tap(p, "Allow all");
  await p.getByText(/take pictures\?/).waitFor();
  await allowDialogs(p, [true]);
  await p.getByText(/record audio\?/).waitFor();
  await allowDialogs(p, [true]);
  await tap(p, "Not now").catch(async () => { await tap(p, "Continue"); await tap(p, "Not now"); });
  await tap(p, "Skip");
  await tap(p, "Start logging");
  await permissionsPage(p);
  assert.match(await bodyText(p), /Health Connect[\s\S]*Not available/);
  assert.ok(await p.locator("a[href*='play.google.com']").count() + await p.getByRole("button", { name: /Get Health Connect|Play Store|Install|Update/i }).count() > 0,
    "Play listing link on the Permissions page");
});

test("ON-11 ON-14 a permission refused twice offers Open system settings, in setup and on the page", opts, async t => {
  const p = await session(t);
  for (let i = 0; i < 2; i++) { await row(p, "Camera").click(); await allowDialogs(p, [false]); }
  assert.ok(await has(p, "Open system settings"), "in setup");
  await finishSetup(p);
  await permissionsPage(p);
  assert.ok(await has(p, "Open system settings"), "on Settings > Permissions");
  assert.equal(await row(p, "Camera").count(), 0, "no dialog can be requested for the blocked row");
});

test("ON-11 ON-01 after setup a reload shows no permission prompt and no setup", opts, async t => {
  const p = await session(t);
  await finishSetup(p);
  await p.reload();
  await pause(p, 800);
  const text = await bodyText(p);
  assert.doesNotMatch(text, /System dialog|Allow Ahaarly/);
  assert.equal(await has(p, "Chat"), true);
});

test("ON-10 Sign out is reachable from the overflow on the setup steps", opts, async t => {
  const p = await session(t);
  const overflow = await p.getByRole("button", { name: /More|Menu|Overflow|Sign out/i }).count();
  assert.ok(overflow > 0, "no overflow or Sign out control on step 3");
});

for (const [name, viewport] of [["small phone", { width: 360, height: 640 }], ["landscape", { width: 740, height: 360 }]]) {
  test(`ON-14 ON-16 ${name}: rerun actions and Run setup again are visible or scrollable, large text`, opts, async t => {
    const p = await session(t, { width: 1200, height: 900 });
    await finishSetup(p);
    await permissionsPage(p);
    await p.locator("#preview-text").selectOption({ label: "Large" });
    await p.setViewportSize(viewport);
    await button(p, "Run setup again").scrollIntoViewIfNeeded();
    await tap(p, "Run setup again");
    await tap(p, "Continue");
    for (const action of ["Allow all", "Skip for now"]) {
      await button(p, action).scrollIntoViewIfNeeded();
      const box = await button(p, action).boundingBox();
      assert.ok(box && box.height >= 47.5 && box.x >= 0 && box.x + box.width <= viewport.width + 0.5, `${action} ${JSON.stringify(box)}`);
    }
  });
}
