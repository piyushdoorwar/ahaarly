"use strict";
// MF-20, MF-21: the order of saved foods, and the question when the same food is saved twice. All foods are invented.
const test = require("node:test"), assert = require("node:assert/strict"), path = require("node:path");
const { spawn } = require("node:child_process");
const D = require("./demo.js");

let chromium;
for (const name of ["../backend/tests/e2e/node_modules/playwright", "playwright", "/opt/node22/lib/node_modules/playwright"]) {
  try { ({ chromium } = require(name)); break; } catch { /* try the next */ }
}

const KEY = "ahaarly-figma-preview-v1";
// The preview reads "today" and "now" from the browser clock, so both are pinned: any run sees 15:00 on the
// demo day in India, whatever the machine's date, time or TZ.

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

const food = (id, name, extra = {}) => ({ id, name, amount: 1, unit: "piece", kcal: 120, ...extra });
const ten = ["Idli", "Dosa", "Banana", "Upma", "Poha", "Roti", "Khichdi", "Apple", "Zucchini", "Oats"].map((name, i) => food(i + 1, name));
const log = [6, 2, 6, 99, 1, 3, 4, 8].map((id, i) => ({ myFoodId: id, date: "2026-12-2" + (9 - Math.floor(i / 2)), time: i % 2 ? "08:00" : "20:00" }));
const names = foods => foods.map(f => f.name);

test("MF-21 recent foods come newest first above A to Z, from ten foods on", () => {
  assert.deepEqual(names(D.foodShelf(ten, log, "", "2026-12-29").recent), ["Roti", "Dosa", "Idli", "Banana", "Upma"]);
  assert.deepEqual(D.foodShelf(ten.slice(1), log, "", "2026-12-29").recent, []);
  assert.deepEqual(D.foodShelf(ten, log, "", "2027-03-01").recent, []);
  assert.equal(names(D.foodShelf(ten, log, "", "2026-12-29").all)[0], "Apple");
});

test("MF-21 a search has no groups and ranks the start of the name, then any word, then the rest", () => {
  const foods = [...ten, food(11, "Jowar roti"), food(12, "Chapati", { aliases: "Roti plain" }), food(13, "Biscuit", { brand: "Rotimax" }), food(14, "Carotisserie mix")];
  const found = D.foodShelf(foods, log, "roti", "2026-12-29");
  assert.deepEqual(found.recent, []);
  assert.deepEqual(names(found.all), ["Roti", "Biscuit", "Chapati", "Jowar roti", "Carotisserie mix"]);
});

test("MF-20 the same name, brand and size is noticed, a near match and a barcode item are not", () => {
  const same = extra => D.sameFood({ name: " roti ", ...extra }, ten);
  assert.equal(same().id, 6);
  assert.equal(same({ name: "Roti with ghee" }), null);
  assert.equal(same({ size: "Large" }), null);
  assert.equal(same({ code: "8901234567894" }), null);
  assert.equal(D.sameFoodLine("Saved", ten[5]), "Saved: 1 piece, 120 kcal");
});

for (const [choice, count] of [["Keep both", 2], ["Update saved food", 1], ["Cancel", 1]])
  test("MF-20 saving Roti again: " + choice, { skip: !chromium }, async t => {
    const context = await browser.newContext({ viewport: { width: 1280, height: 1100 }, reducedMotion: "reduce" });
    t.after(() => context.close());
    const page = await context.newPage();
    page.setDefaultTimeout(4000);
    await page.goto(url);
    await page.evaluate(key => { const d = Ahaarly.seed(); d.signed = true; d.settings.key = true; d.foods = [{ id: 1, name: "Roti", amount: 1, unit: "piece", kcal: 120, p: 4, c: 22, f: 2, source: "manual" }]; localStorage.setItem(key, JSON.stringify(d)); }, KEY);
    await page.reload();
    const app = page.locator("#app");
    const button = name => app.getByRole("button", { name, exact: true });
    await app.getByRole("navigation", { name: "Main" }).getByRole("button", { name: "Food log", exact: true }).click();
    await app.getByRole("tab", { name: "My Foods", exact: true }).or(button("My Foods")).first().click();
    await button("Add food").click();
    await button("Enter manually").click();
    for (const [label, value] of [["Food name", "roti"], ["Energy (kcal)", "110"], ["Protein (g)", "3"], ["Carbohydrate (g)", "20"], ["Fat (g)", "2"]])
      await app.getByLabel(label, { exact: true }).fill(value);
    await button("Save").click();
    await app.getByText("You already have Roti").waitFor();
    await app.getByText("New: 1 serving, 110 kcal").waitFor();
    await button(choice).last().click();
    if (choice === "Update saved food") { await app.getByText("Changes to saved food").waitFor(); await button("Save").click(); }
    if (choice === "Cancel") assert.equal(await app.getByLabel("Food name", { exact: true }).inputValue(), "roti");
    const saved = await page.evaluate(key => JSON.parse(localStorage.getItem(key)).foods, KEY);
    assert.equal(saved.length, count);
    if (choice === "Update saved food") assert.equal(Number(saved[0].kcal), 110);
  });
