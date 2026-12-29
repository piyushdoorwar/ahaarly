"use strict";
// FL-19, DH-51, MF-22, UC-23 in the browser preview: remove, Undo, and what ends the wait. Skipped without Playwright.
const test = require("node:test"), assert = require("node:assert/strict"), path = require("node:path");
const { spawn } = require("node:child_process");
let chromium;
for (const name of ["../backend/tests/e2e/node_modules/playwright", "playwright"]) {
  try { ({ chromium } = require(name)); break; } catch { /* try the next */ }
}
const KEY = "ahaarly-figma-preview-v1", skip = chromium ? false : "Playwright not installed";
let server, browser, url;
test.before(async () => {
  if (!chromium) return;
  server = spawn("python3", ["-u", path.join(__dirname, "serve.py"), "--port", "0"], { stdio: ["ignore", "pipe", "ignore"] });
  url = await new Promise((resolve, reject) => {
    server.stdout.on("data", d => { const m = String(d).match(/http:\/\/127\.0\.0\.1:\d+/); if (m) resolve(m[0] + "/"); });
    server.on("exit", () => reject(new Error("preview server did not start")));
  });
  browser = await chromium.launch({ headless: true });
});
test.after(async () => { await browser?.close(); server?.kill(); });

async function open(t) {
  const context = await browser.newContext({ viewport: { width: 1280, height: 1100 }, reducedMotion: "reduce" });
  t.after(() => context.close());
  await context.clock.install();
  const page = await context.newPage();
  page.setDefaultTimeout(4000);
  const errors = [];
  page.on("pageerror", e => errors.push(e.message));
  await page.goto(url);
  await page.evaluate(key => {
    const d = Ahaarly.seed(); d.signed = true; d.settings.key = true;
    localStorage.setItem(key, JSON.stringify(d));
  }, KEY);
  await page.reload();
  const app = page.locator("#app"), toast = page.locator("#toast");
  return { page, app, toast, errors,
    tab: name => app.getByRole("navigation", { name: "Main" }).getByRole("button", { name, exact: true }).click(),
    undo: () => toast.getByRole("button", { name: "Undo" }),
    state: () => page.evaluate(key => JSON.parse(localStorage.getItem(key)), KEY),
    async removeFood() {
      await this.tab("Food log");
      await app.getByRole("button", { name: /options|More|actions/i }).filter({ visible: true }).nth(0).click();
      await app.getByRole("button", { name: "Remove", exact: true }).click();
      await app.getByRole("dialog").waitFor({ state: "detached" });
    } };
}

test("FL-19 Undo puts a removed entry back exactly, asks nothing, and after 10 seconds it is final", { skip }, async t => {
  const u = await open(t), before = await u.state();
  await u.removeFood();
  assert.match(await u.toast.innerText(), /^Removed .+ from your log and Health Connect/);
  assert.equal((await u.state()).foodLog.length, before.foodLog.length - 1);
  const bar = await u.toast.boundingBox(), footer = await u.app.locator(".app-footer").boundingBox();
  assert.ok(Math.abs(footer.y - (bar.y + bar.height) - 8) <= 1.5, `8px above the tab bar: ${footer.y - bar.y - bar.height}`);
  await u.undo().click();
  assert.deepEqual((await u.state()).foodLog, before.foodLog);
  assert.deepEqual((await u.state()).drinks, before.drinks);
  assert.ok(await u.toast.isHidden());
  await u.removeFood();
  await u.page.clock.runFor(9900);
  assert.ok(await u.undo().isVisible());
  await u.page.clock.runFor(200);
  assert.ok(await u.toast.isHidden());
  assert.equal((await u.state()).foodLog.length, before.foodLog.length - 1);
  assert.deepEqual(u.errors, []);
});

test("FL-19 leaving the Food log ends the wait", { skip }, async t => {
  const u = await open(t);
  await u.removeFood();
  await u.tab("Profile");
  assert.ok(await u.toast.isHidden());
});

test("DH-51 a deleted drink can be brought back", { skip }, async t => {
  const u = await open(t), before = await u.state();
  await u.tab("Dashboard");
  await u.app.getByRole("button", { name: /View drinks/ }).first().click();
  await u.app.getByRole("button", { name: /^Delete / }).first().click();
  await u.app.getByRole("dialog").getByRole("button", { name: "Delete", exact: true }).click();
  assert.match(await u.toast.innerText(), /^Deleted [\d.,]+ mL /);
  await u.undo().click();
  assert.deepEqual((await u.state()).drinks, before.drinks);
  assert.deepEqual(u.errors, []);
});

test("FL-19 SK-20 a removal asked for in chat carries Undo on its own row", { skip }, async t => {
  const u = await open(t), before = await u.state();
  await u.app.locator("textarea").last().fill("Remove " + before.foodLog.find(row => row.date === before.date).name);
  await u.app.getByRole("button", { name: "Send", exact: true }).click();
  await u.page.clock.runFor(3000);
  await u.app.getByRole("button", { name: "Review", exact: true }).last().click();
  await u.app.getByRole("dialog").getByRole("button", { name: "Remove entry", exact: true }).click();
  assert.ok(await u.toast.isHidden());
  assert.match(await u.app.innerText(), /Removed from /);
  await u.app.getByRole("button", { name: "Undo", exact: true }).click();
  assert.deepEqual((await u.state()).foodLog, before.foodLog);
  assert.ok(await u.app.getByRole("button", { name: "Review", exact: true }).last().isVisible());
  assert.deepEqual(u.errors, []);
});
