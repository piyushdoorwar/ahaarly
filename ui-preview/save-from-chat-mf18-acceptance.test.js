"use strict";
// Black-box acceptance tests for spec 13 MF-18 (with MF-12 and spec 31 PK-09, PK-10), driven through
// the browser preview. Written from the spec only. All foods are invented.
// Skipped when Playwright is not installed.
const test = require("node:test");
const assert = require("node:assert/strict");
const path = require("node:path");
const { spawn } = require("node:child_process");

let chromium;
for (const name of ["../backend/tests/e2e/node_modules/playwright", "playwright", "/opt/node22/lib/node_modules/playwright"]) {
  try { ({ chromium } = require(name)); break; } catch { /* try the next */ }
}
const KEY = "ahaarly-figma-preview-v1";
const NAME = "Zorblat crisps";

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

const label = (extra = {}, drop = []) => {
  const food = { name: NAME, amount: 100, unit: "g", kcal: 100, p: 5, c: 11, f: 4, source: "label_photo", ...extra };
  for (const key of drop) delete food[key];
  return food;
};
const saved = (id, extra = {}) => ({ id, name: NAME, brand: "Example Foods", size: "60 g", amount: 100, unit: "g",
  kcal: 100, p: 5, c: 11, f: 4, ...extra });

// A chat with one unconfirmed label-read item, injected into the seeded demo state.
async function preview(t, { food = label(), foods = [], key = true, capture = true } = {}) {
  const context = await browser.newContext({ viewport: { width: 1280, height: 1200 }, reducedMotion: "reduce" });
  t.after(() => context.close());
  const page = await context.newPage();
  page.setDefaultTimeout(4000);
  const errors = [], outside = [];
  page.on("pageerror", e => errors.push(e.message));
  page.on("request", r => { if (!r.url().startsWith(url) && !/^(data|blob):/.test(r.url())) outside.push(r.url()); });
  await page.goto(url);
  await page.evaluate(([storage, food, foods, key, capture]) => {
    const d = Ahaarly.seed(); d.signed = true; d.settings.key = key;
    const row = Ahaarly.labelProposal(food.name || "Unnamed item", 25, d.date, "12:00");
    if (capture) { row.capture = { label: true, food }; if (food.brand) row.brand = food.brand; if (food.size) row.size = food.size; }
    else delete row.capture;
    d.foods.push(...foods);
    d.chats.find(c => c.id === d.dayChat).messages = [{ role: "user", text: "I had these", time: "12:00" },
      { role: "assistant", text: "Here is the item.", time: "12:00", proposal: { foods: [row], drinks: [] } }];
    localStorage.setItem(storage, JSON.stringify(d));
  }, [KEY, food, foods, key, capture]);
  await page.reload();
  const app = page.locator("#app");
  const button = name => app.getByRole("button", { name, exact: true }).first();
  const state = () => page.evaluate(k => JSON.parse(localStorage.getItem(k)), KEY);
  const u = {
    page, app, button, state, errors, outside,
    text: async () => (await app.innerText()).replace(/\s+/g, " "),
    confirm: async () => { await button("Review and save").click(); await button("Save").click(); await button("Log again").waitFor(); u.base = await state(); },
    receiptSave: async () => { await button("Save to My Foods").click(); },
    logSave: async () => {
      await app.getByRole("navigation", { name: "Main" }).getByRole("button", { name: "Food log", exact: true }).click();
      await button(`Options for ${food.name || "Unnamed item"}`).click();
      await button("Save to My Foods").click();
    },
    chatSave: async () => {
      await app.locator("textarea").last().fill(`Save ${food.name} to My Foods`);
      await button("Send").click();
      await button("Review").waitFor();
      // Typing the request is itself one chat turn; count calls from here on.
      u.base = await state();
      await button("Review").click();
    },
    field: name => app.getByLabel(name, { exact: true }).first(),
    dialogSave: () => button("Save"),
    newFoods: async () => { const s = await state(); const ids = new Set(u.base.foods.map(f => f.id)); return s.foods.filter(f => !ids.has(f.id)); },
    noAi: async () => { assert.deepEqual((await state()).calls, u.base.calls, "no Claude call is recorded"); assert.deepEqual(outside, []); assert.deepEqual(errors, []); },
  };
  return u;
}

const run = (name, fn) => test(name, { skip: !chromium && "Playwright not installed", timeout: 60000 }, fn);

async function assertGapEditor(u, missing) {
  await u.dialogSave().waitFor();
  const text = await u.text();
  assert.ok(text.includes(`Missing details: ${missing}`), text.slice(-700));
  assert.equal(await u.field("Food name").inputValue(), NAME);
  assert.equal(await u.field("Energy (kcal)").inputValue(), "100", "label reference, not the 25 g eaten");
}

for (const [where, open] of [["receipt", "receiptSave"], ["Food log row", "logSave"], ["chat request", "chatSave"]]) {
  run(`MF-18 Save to My Foods from the ${where} opens the gap editor with no Claude call`, async t => {
    const u = await preview(t);
    await u.confirm();
    await u[open]();
    await assertGapEditor(u, "brand, pack size");
    assert.equal(await u.dialogSave().isDisabled(), true);
    await u.noAi();
  });
}

run("MF-18 with no AI key the gap editor still opens", async t => {
  const u = await preview(t, { key: false });
  await u.confirm(); await u.logSave();
  await assertGapEditor(u, "brand, pack size");
  await u.noAi();
});

run("MF-18 closing the gap editor saves nothing", async t => {
  const u = await preview(t);
  await u.confirm(); await u.receiptSave();
  await u.button("Cancel").click();
  assert.deepEqual(await u.newFoods(), []);
  await u.noAi();
});

run("MF-18 PK-10 filling the gaps saves one food with the label values and leaves the log entry alone", async t => {
  const u = await preview(t);
  await u.confirm();
  const logged = u.base.foodLog.at(-1);
  await u.receiptSave();
  await u.field("Brand").fill("Example Foods");
  await u.field("Product size").fill("60 g");
  await u.dialogSave().click();
  const added = await u.newFoods();
  assert.equal(added.length, 1);
  assert.equal(added[0].brand, "Example Foods");
  assert.equal(Number(added[0].kcal), 100);
  assert.equal(Number((await u.state()).foodLog.at(-1).kcal), Number(logged.kcal));
  await u.noAi();
});

run("MF-18 PK-10 missing nutrients stay blank (not zero) and can be typed", async t => {
  const u = await preview(t, { food: label({}, ["p", "c"]) });
  await u.confirm(); await u.receiptSave();
  await u.dialogSave().waitFor();
  assert.equal(await u.field("Protein (g)").inputValue(), "");
  assert.equal(await u.field("Carbohydrate (g)").inputValue(), "");
  await u.field("Brand").fill("Example Foods");
  await u.field("Product size").fill("60 g");
  assert.equal(await u.dialogSave().isDisabled(), true);
  await u.field("Protein (g)").fill("0");
  await u.field("Carbohydrate (g)").fill("11");
  assert.equal(await u.dialogSave().isDisabled(), false, "zero is a valid value");
  await u.noAi();
});

// Spec gap: PK-10 lists "Photograph the label", but MF-18 allows no Claude call when the field can be typed,
// and no requirement says how a photo read from this editor returns to the logged item and its receipt.
test("MF-18 PK-10 unreadable nutrients offer Photograph the label",
  { skip: "spec gap: PK-10 Photograph the label against MF-18, waiting for the product owner", timeout: 60000 }, async t => {
  const u = await preview(t, { food: label({}, ["p", "c"]) });
  await u.confirm(); await u.receiptSave(); await u.dialogSave().waitFor();
  assert.match(await u.text(), /Photograph the label/);
});

run("MF-18 PK-10 a missing barcode offers Scan barcode", async t => {
  const u = await preview(t);
  await u.confirm(); await u.receiptSave(); await u.dialogSave().waitFor();
  assert.match(await u.text(), /Scan barcode/);
});

run("MF-18 one matching saved food: filling the gap makes no duplicate", async t => {
  const u = await preview(t, { foods: [saved(901)] });
  await u.confirm(); await u.receiptSave();
  await u.field("Brand").fill("  example FOODS ");
  await u.field("Product size").fill("60 g");
  await u.dialogSave().click();
  assert.deepEqual(await u.newFoods(), []);
  await u.noAi();
});

run("MF-18 PK-09 a matching saved food with other values is not overwritten", async t => {
  const u = await preview(t, { foods: [saved(901, { kcal: 222 })] });
  await u.confirm(); await u.receiptSave();
  await u.field("Brand").fill("Example Foods");
  await u.field("Product size").fill("60 g");
  await u.dialogSave().click();
  assert.deepEqual(await u.newFoods(), []);
  assert.equal(Number((await u.state()).foods.find(f => f.id === 901).kcal), 222);
  assert.match(await u.text(), /Update saved food|Changes to saved food/);
  await u.noAi();
});

run("MF-18 several matching saved foods: none is changed and no third is added", async t => {
  const u = await preview(t, { foods: [saved(901), saved(902, { kcal: 130 })] });
  await u.confirm(); await u.receiptSave();
  await u.field("Brand").fill("Example Foods");
  await u.field("Product size").fill("60 g");
  await u.dialogSave().click();
  const s = await u.state();
  assert.deepEqual(s.foods.filter(f => f.id === 901 || f.id === 902).map(f => Number(f.kcal)).sort(), [100, 130]);
  assert.deepEqual(await u.newFoods(), []);
  await u.noAi();
});

run("MF-18 an item with no label facts still opens the My Foods AI session", async t => {
  const u = await preview(t, { capture: false });
  await u.confirm(); await u.logSave();
  await u.page.waitForTimeout(1500);
  assert.doesNotMatch(await u.text(), /Missing details:/);
  assert.match(await u.text(), /Add food|draft|My Foods/i);
});

run("MF-18 PK-09 a brand typed in another letter case is the same saved food", async t => {
  const u = await preview(t, { foods: [saved(901)] });
  await u.confirm(); await u.receiptSave();
  await u.field("Brand").fill("example foods");
  await u.field("Product size").fill("60 g");
  await u.dialogSave().click();
  assert.deepEqual(await u.newFoods(), []);
});

run("MF-18 an already saved item says so and makes no second food", async t => {
  const u = await preview(t, { food: label({ brand: "Example Foods", size: "60 g" }), foods: [saved(901)] });
  await u.confirm(); await u.logSave();
  await u.page.getByText("Already in My Foods").last().waitFor();
  assert.deepEqual(await u.newFoods(), []);
  await u.noAi();
});

run("MF-18 PK-09 a complete label that differs from the saved food offers Update saved food", async t => {
  const u = await preview(t, { food: label({ brand: "Example Foods", size: "60 g" }), foods: [saved(901, { kcal: 222 })] });
  await u.confirm();
  assert.deepEqual(await u.newFoods(), []);
  assert.match(await u.text(), /Update saved food/);
});

run("MF-18 after Don't save, a later explicit save opens the editor with no gaps and saves once", async t => {
  const u = await preview(t, { food: label({ brand: "Example Foods", size: "60 g" }) });
  await u.button("Don't save").click();
  await u.confirm();
  assert.deepEqual(await u.newFoods(), []);
  await u.logSave();
  await u.dialogSave().waitFor();
  assert.doesNotMatch(await u.text(), /Missing details:/);
  await u.dialogSave().click();
  assert.equal((await u.newFoods()).length, 1);
  await u.noAi();
});

run("MF-18 the gap editor opens offline", async t => {
  const u = await preview(t);
  await u.confirm();
  await u.page.getByLabel("Connections").selectOption({ label: "Offline" });
  await u.receiptSave();
  await assertGapEditor(u, "brand, pack size");
  await u.noAi();
});

run("MF-18 PK-03 a label with brand and size but no protein or carbohydrate is not saved on confirm", async t => {
  const u = await preview(t, { food: label({ brand: "Example Foods", size: "60 g" }, ["p", "c"]) });
  await u.button("Review and save").click(); await u.button("Save").click(); await u.button("Log again").waitFor();
  assert.deepEqual((await u.state()).foods.filter(f => f.name === NAME), []);
});
