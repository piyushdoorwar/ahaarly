"use strict";
// FL-21: the entry menu of the Food log. Runs in a browser, so it is skipped where none is installed.
const test = require("node:test");
const assert = require("node:assert/strict");
const { spawn } = require("node:child_process");
const path = require("node:path");
let chromium;
for (const name of ["../backend/tests/e2e/node_modules/playwright", "playwright", "/opt/node22/lib/node_modules/playwright"]) {
  try { ({ chromium } = require(name)); break; } catch { /* try the next */ }
}
const KEY = "ahaarly-figma-preview-v1";
const options = { skip: !chromium && "Playwright not installed", timeout: 60000 };

async function open(t) {
  const server = spawn("python3", ["-u", path.join(__dirname, "serve.py"), "--port", "0"], { stdio: ["ignore", "pipe", "ignore"] });
  t.after(() => server.kill());
  const url = await new Promise((resolve, reject) => {
    server.stdout.on("data", d => { const m = String(d).match(/http:\/\/127\.0\.0\.1:\d+/); if (m) resolve(`${m[0]}/`); });
    server.on("exit", () => reject(new Error("preview server did not start")));
  });
  const browser = await chromium.launch({ headless: true });
  t.after(() => browser.close());
  const page = await (await browser.newContext({ viewport: { width: 1280, height: 1000 }, reducedMotion: "reduce" })).newPage();
  await page.goto(url);
  await page.evaluate(key => {
    const d = Ahaarly.seed(); d.signed = true; d.settings.key = true;
    localStorage.setItem(key, JSON.stringify(d));
  }, KEY);
  await page.reload();
  page.setDefaultTimeout(6000);
  const app = page.locator("#app");
  await page.getByRole("navigation", { name: "Main" }).getByRole("button", { name: "Food log" }).click();
  return { page, app };
}

test("FL-21 the entry menu has at most five actions, Log again second and Remove last", options, async t => {
  const { app } = await open(t);
  await app.getByRole("button", { name: /^Options for / }).first().click();
  const rows = (await app.getByRole("dialog").getByRole("button").allInnerTexts()).map(text => text.trim()).filter(Boolean);
  assert.ok(rows.length <= 5, rows.join(", "));
  assert.deepEqual(rows.slice(0, 2), ["Edit", "Log again"]);
  assert.equal(rows.at(-1), "Remove");
});

test("FL-21 a failed entry shows Retry beside its status and not in the menu", options, async t => {
  const { page, app } = await open(t);
  await page.evaluate(key => {
    const d = JSON.parse(localStorage.getItem(key));
    d.foodLog.filter(food => food.date === Ahaarly.today).forEach(food => { food.synced = false; food.syncError = "Health Connect refused the entry"; });
    localStorage.setItem(key, JSON.stringify(d));
  }, KEY);
  await page.reload();
  await app.getByRole("navigation", { name: "Main" }).getByRole("button", { name: "Food log" }).click();
  await app.getByRole("button", { name: "Retry sync" }).first().waitFor();
  await app.getByRole("button", { name: /^Options for / }).first().click();
  await app.getByRole("dialog").waitFor();
  assert.equal(await app.getByRole("dialog").getByRole("button", { name: "Retry sync" }).count(), 0);
});

test("FL-21 Log again opens today's chat with the copy ready to review, and nothing is logged yet", options, async t => {
  const { page, app } = await open(t);
  const logged = () => page.evaluate(key => JSON.parse(localStorage.getItem(key)).foodLog.length, KEY);
  const before = await logged();
  await app.getByRole("button", { name: "Options for Dal tadka" }).click();
  await app.getByRole("button", { name: "Log again", exact: true }).click();
  await app.getByRole("dialog").getByRole("button", { name: "Save", exact: true }).waitFor();
  await app.getByText(/^Copied from /).first().waitFor();
  assert.equal(await logged(), before);
  await app.getByRole("dialog").getByRole("button", { name: "Save", exact: true }).click();
  await app.getByRole("dialog").waitFor({ state: "hidden" });
  await page.waitForFunction(([key, count]) => JSON.parse(localStorage.getItem(key)).foodLog.length === count + 1, [KEY, before]);
});

test("FL-20 a copied entry keeps its own linked drink", options, async t => {
  const { page, app } = await open(t);
  await page.evaluate(key => {
    const d = JSON.parse(localStorage.getItem(key)), food = d.foodLog.find(f => f.date === Ahaarly.today);
    d.foodLog = [food];
    d.drinks = [{ id: 990, name: "Invented lassi", amount: 250, counts: true, date: food.date, time: food.time, foodEntryId: food.id, synced: true }];
    localStorage.setItem(key, JSON.stringify(d));
  }, KEY);
  await page.reload();
  await app.getByRole("navigation", { name: "Main" }).getByRole("button", { name: "Food log" }).click();
  await app.getByRole("button", { name: /^Options for / }).first().click();
  await app.getByRole("dialog").getByRole("button", { name: "Log again" }).click();
  const linked = await page.evaluate(key => {
    const d = JSON.parse(localStorage.getItem(key)), chat = d.chats.find(c => c.id === d.dayChat);
    return chat.messages.at(-1).proposal.drinks.map(drink => [drink.name, drink.foodIndex, "foodEntryId" in drink]);
  }, KEY);
  assert.deepEqual(linked, [["Invented lassi", 0, false]]);
});
