"use strict";
// PK-09, DH-39, SK-18: "Update saved food" keeps what only the saved food has. Invented foods.
const test = require("node:test");
const assert = require("node:assert/strict");
const path = require("node:path");
const { spawn } = require("node:child_process");
const D = require("./demo.js");

const kept = { aliases: "puffs, evening snack", countsInHydration: false, ingredients: "Rice, salt", code: "08901234500040" };
const saved = { id: 901, name: "Zorblat crisps", brand: "Example Foods", size: "60 g", amount: 100, unit: "g",
  kcal: 222, p: 5, c: 11, f: 4, ...kept };
const pick = food => Object.fromEntries(Object.keys(kept).map(key => [key, food[key]]));

test("PK-09 DH-39 the comparison proposes the label values and keeps the saved food's own fields", () => {
  const read = { name: saved.name, brand: saved.brand, size: saved.size, amount: 100, unit: "g", kcal: 100, p: 5, c: 11, f: 4 };
  for (const countsInHydration of [true, false, undefined]) {
    const update = D.captureUpdate({ ...read, countsInHydration: true }, { ...saved, countsInHydration });
    assert.deepEqual(pick(update), { ...kept, countsInHydration });
    assert.equal(update.kcal, 100);
  }
  assert.equal(D.captureUpdate({ ...read, ingredients: "Corn" }, saved).ingredients, "Corn");
});

let chromium;
for (const name of ["../backend/tests/e2e/node_modules/playwright", "playwright", "/opt/node22/lib/node_modules/playwright"]) {
  try { ({ chromium } = require(name)); break; } catch { /* try the next */ }
}

for (const [where, labelled] of [["receipt", true], ["gap editor", false]]) {
  test(`PK-09 DH-39 saving Update saved food from the ${where} loses nothing`,
    { skip: !chromium && "Playwright not installed", timeout: 60000 }, async t => {
    const server = spawn("python3", ["-u", path.join(__dirname, "serve.py"), "--port", "0"], { stdio: ["ignore", "pipe", "ignore"] });
    t.after(() => server.kill());
    const url = await new Promise((resolve, reject) => {
      server.stdout.on("data", d => { const m = String(d).match(/http:\/\/127\.0\.0\.1:\d+/); if (m) resolve(`${m[0]}/`); });
      server.on("exit", () => reject(new Error("preview server did not start")));
    });
    const browser = await chromium.launch({ headless: true });
    t.after(() => browser.close());
    const page = await browser.newPage({ viewport: { width: 1280, height: 1200 }, reducedMotion: "reduce" });
    page.setDefaultTimeout(4000);
    await page.goto(url);
    await page.evaluate(([saved, labelled]) => {
      const d = Ahaarly.seed(); d.signed = true; d.settings.key = true;
      const row = Ahaarly.labelProposal(saved.name, 25, d.date, "12:00");
      if (labelled) Object.assign(row.capture.food, { brand: saved.brand, size: saved.size }), Object.assign(row, { brand: saved.brand, size: saved.size });
      d.foods.push(saved);
      d.chats.find(c => c.id === d.dayChat).messages = [{ role: "assistant", text: "Here.", time: "12:00", proposal: { foods: [row], drinks: [] } }];
      localStorage.setItem("ahaarly-figma-preview-v1", JSON.stringify(d));
    }, [saved, labelled]);
    await page.reload();
    const app = page.locator("#app");
    const button = name => app.getByRole("button", { name, exact: true }).first();
    await button("Review and save").click(); await button("Save").click(); await button("Log again").waitFor();
    if (labelled) await button("Update saved food").click();
    else {
      await button("Save to My Foods").click();
      await app.getByLabel("Brand", { exact: true }).fill(saved.brand);
      await app.getByLabel("Product size", { exact: true }).fill(saved.size);
      await button("Save").click();
    }
    await app.getByText("Update saved food").last().waitFor();
    await button("Save").click();
    const food = await page.evaluate(() => JSON.parse(localStorage.getItem("ahaarly-figma-preview-v1")).foods.find(f => f.id === 901));
    assert.equal(Number(food.kcal), 100);
    assert.deepEqual(pick(food), kept);
  });
}
