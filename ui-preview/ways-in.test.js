"use strict";
// NV-18, DC-19: app icon shortcuts and sharing into the app, driven in the browser preview.
// Skipped when Playwright is not installed.
const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./views.js");
const path = require("node:path");
const { spawn } = require("node:child_process");

let chromium;
for (const name of ["../backend/tests/e2e/node_modules/playwright", "playwright", "/opt/node22/lib/node_modules/playwright"]) {
  try { ({ chromium } = require(name)); break; } catch { /* try the next */ }
}

const KEY = "ahaarly-figma-preview-v1";
// The preview reads "today" and "now" from the browser clock, so both are pinned: any run sees 15:00 on the
// demo day in India, whatever the machine's date, time or TZ.
const TODAY = "2026-12-22";
const ZONE = "Asia/Kolkata", NOW = `${TODAY}T15:00:00+05:30`;

let server, browser, url;
test.before(async () => {
  if (!chromium) return;
  server = spawn("python3", ["-u", path.join(__dirname, "serve.py"), "--port", "0"], { stdio: ["ignore", "pipe", "ignore"] });
  url = await new Promise((resolve, reject) => {
    server.stdout.on("data", d => { const m = String(d).match(/http:\/\/127\.0\.0\.1:\d+/); if (m) resolve(`${m[0]}/`); });
    server.on("exit", () => reject(new Error("preview server did not start")));
  });
  browser = await chromium.launch({ headless: true });
});
test.after(async () => { await browser?.close(); server?.kill(); });

async function preview(t, prepare = "") {
  const context = await browser.newContext({ viewport: { width: 1280, height: 1200 }, reducedMotion: "reduce", timezoneId: ZONE });
  t.after(() => context.close());
  await context.clock.setFixedTime(new Date(NOW));
  const page = await context.newPage();
  page.setDefaultTimeout(4000);
  page.on("pageerror", e => assert.fail(e.message));
  await page.goto(url);
  await page.evaluate(([key, src]) => {
    const d = Ahaarly.seed(); d.signed = true; d.settings.key = true;
    new Function("d", src)(d);
    localStorage.setItem(key, JSON.stringify(d));
  }, [KEY, prepare]);
  await page.reload();
  const app = page.locator("#app"), composer = app.locator(".composer textarea");
  return { page, app, composer, shortcut: name => page.getByLabel("App icon shortcut").selectOption(name),
    share: label => page.getByLabel("Share into Ahaarly").selectOption({ label }),
    chats: () => page.evaluate(key => JSON.parse(localStorage.getItem(key)).chats.map(c => c.messages.length).join(), KEY) };
}

test("DC-19 shared items join the draft, up to four photos and the composer's limit", () => {
  const draft = { composer: "Two rotis", photos: ["a"], remainingPhotos: ["b"] };
  const joined = V.shareInto(draft, [{ text: "Dal" }, { photos: ["c", "d", "e"] }]);
  assert.deepEqual(joined, { composer: "Two rotis\nDal", photos: ["a", "c", "d"], message: "Only 4 photos fit in one message." });
  assert.equal(V.shareInto(draft, [{ text: "x".repeat(9000) }]).composer.length, V.COMPOSER_LIMIT);
  assert.equal(V.shareInto({ composer: "", photos: [] }, [{ photos: [1, 2, 3, 4] }]).message, "");
});

test("NV-18 each shortcut opens its screen over today's chat and sends nothing", { skip: !chromium }, async t => {
  const u = await preview(t), before = await u.chats();
  await u.shortcut("Log food");
  assert.equal(await u.composer.evaluate(n => n === document.activeElement), true);
  for (const [name, seen] of [["Take photo", "Take photo"], ["Scan barcode", "Scan barcode"], ["Add water", "Add drink"]]) {
    await u.shortcut(name);
    await u.app.getByRole("heading", { name: seen, exact: true }).waitFor();
    await u.page.keyboard.press("Escape");
    await u.composer.waitFor();
  }
  assert.equal(await u.chats(), before);
});

test("DC-19 shared photos and text wait in today's draft; nothing is sent", { skip: !chromium }, async t => {
  const u = await preview(t), before = await u.chats();
  await u.composer.fill("Two rotis");
  await u.share("Text");
  assert.equal(await u.composer.inputValue(), "Two rotis\nPaneer tikka from the canteen");
  await u.share("Six photos");
  await u.page.getByText("Only 4 photos fit in one message.").first().waitFor();
  assert.equal(await u.app.getByRole("button", { name: /^Remove photo/ }).count(), 4);
  await u.share("A file that isn't an image");
  await u.page.getByText("Couldn't open that photo. Try Choose photos.").waitFor();
  assert.equal(await u.chats(), before);
});

test("NV-18, DC-19 signed out: a shortcut opens nothing and is forgotten", { skip: !chromium }, async t => {
  const u = await preview(t, "d.signed = false;");
  await u.shortcut("Add water");
  await u.share("Text");
  assert.equal(await u.composer.count(), 0);
  assert.equal(await u.app.getByRole("heading", { name: "Add drink" }).count(), 0);
  await u.app.getByRole("button", { name: /Google/ }).waitFor();
});

test("NV-18, DC-19 setup unfinished: shared items wait for the chat, a shortcut doesn't", { skip: !chromium }, async t => {
  const u = await preview(t, "d.onboarding = { ...Ahaarly.onboarding.start(d), step: 6 };");
  await u.shortcut("Add water");
  await u.share("Text");
  assert.equal(await u.composer.count(), 0);
  await u.app.getByRole("button", { name: "Start logging" }).click();
  await u.composer.waitFor();
  await u.page.waitForFunction(() => document.querySelector("#app .composer textarea")?.value === "Paneer tikka from the canteen");
  assert.equal(await u.app.getByRole("heading", { name: "Add drink" }).count(), 0);
});
