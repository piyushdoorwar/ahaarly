"use strict";
// Black-box acceptance tests for LR-14, LR-16 and LR-18 (spec 28) in the browser preview, written from the spec
// only. Skipped when Playwright is not installed.
const test = require("node:test");
const assert = require("node:assert/strict");
const path = require("node:path");
const { spawn } = require("node:child_process");

let chromium;
for (const name of ["../backend/tests/e2e/node_modules/playwright", "playwright"]) {
  try { ({ chromium } = require(name)); break; } catch { /* try the next */ }
}
const skip = chromium ? false : "Playwright is not installed";
const ROWS = ["Nutrition table", "Product name", "Brand", "Pack size", "Barcode (optional)"];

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

async function pack(t, { motion = "no-preference", connection } = {}) {
  const context = await browser.newContext({ viewport: { width: 1280, height: 1200 }, reducedMotion: motion });
  t.after(() => context.close());
  const page = await context.newPage();
  page.setDefaultTimeout(8000);
  await page.goto(url);
  await page.evaluate(() => {
    const d = Ahaarly.seed(); d.signed = true; d.settings.key = true;
    localStorage.setItem("ahaarly-figma-preview-v1", JSON.stringify(d));
  });
  await page.reload();
  const app = page.locator("#app"), press = name => app.getByRole("button", { name, exact: true }).click();
  await app.getByRole("navigation", { name: "Main" }).getByRole("button", { name: "Food log", exact: true }).click();
  for (const name of ["My Foods", "Add food", "Describe with AI", "Attach photo", "Use sample nutrition label",
    "Attach photo", "Choose photos", "Use sample photo"]) await press(name);
  if (connection) await page.locator("#preview-connections").selectOption({ label: connection });
  // Every distinct state of the checklist, with the chat text beside it.
  await page.evaluate(rows => {
    window.seen = [];
    (function look() {
      const app = document.querySelector("#app");
      const labels = [...app.querySelectorAll("[aria-label]")].map(e => e.getAttribute("aria-label")).filter(l => rows.some(r => l.startsWith(`${r}, `)));
      const now = { labels, text: app.innerText.replace(/\s+/g, " ") };
      if (JSON.stringify(now) !== JSON.stringify(window.seen.at(-1))) window.seen.push(now);
      requestAnimationFrame(look);
    })();
  }, ROWS);
  const list = { page, app, press, seen: () => page.evaluate(() => window.seen),
    labels: async () => (await page.evaluate(() => window.seen.at(-1))).labels,
    row: (name, state) => app.getByLabel(`${name}, ${state}`, { exact: true }).waitFor() };
  await app.getByRole("button", { name: "Send", exact: true }).click();
  return list;
}

test("LR-18 rows are checked in steps, never unchecked, and nothing is asked while it works", { skip }, async t => {
  const u = await pack(t);
  await u.app.getByText("Invented oat crackers").first().waitFor();
  const working = (await u.seen()).filter(s => s.labels.length);
  assert.ok(working.length >= 4);
  for (const s of working) {
    assert.deepEqual(s.labels.map(l => l.replace(/, \w+$/, "")), ROWS, "the same five rows, once");
    assert.doesNotMatch(s.text, /Barcode captured|Photograph the|Invented oat crackers|\?/);
  }
  const found = s => s.labels.filter(l => l.endsWith(", found"));
  for (let i = 1; i < working.length; i++) for (const row of found(working[i - 1])) assert.ok(found(working[i]).includes(row), `${row} stays checked`);
  assert.ok(working[0].labels.every(l => l.endsWith(", looking")));
  const second = working.find(s => s.text.includes("Reading the original label…"));
  assert.ok(second && found(second).includes("Brand, found") && second.labels.includes("Product name, looking"));
});

test("LR-18 LR-16 offline keeps what the phone read, stops looking, and Retry looks for the rest", { skip }, async t => {
  const u = await pack(t, { connection: "Offline" });
  await u.app.getByRole("button", { name: "Retry", exact: true }).waitFor();
  assert.deepEqual(await u.labels(), ["Nutrition table, found", "Product name, missing", "Brand, missing", "Pack size, missing", "Barcode (optional), found"]);
  await u.page.locator("#preview-connections").selectOption({ label: "Working" });
  await u.press("Retry");
  await u.row("Brand", "looking");
  assert.ok((await u.labels()).includes("Nutrition table, found"));
  await u.app.getByText("Invented oat crackers").first().waitFor();
});

test("LR-18 with reduced motion the indicator is still", { skip }, async t => {
  const u = await pack(t, { motion: "reduce" });
  await u.row("Brand", "looking");
  const moved = await u.page.evaluate(async () => {
    const icons = [...document.querySelectorAll('#app [aria-label$=", looking"] *')];
    const read = () => icons.map(e => { const s = getComputedStyle(e); return [s.transform, s.rotate, s.opacity].join(); }).join("|");
    const states = new Set();
    for (let i = 0; i < 6; i++) { states.add(read()); await new Promise(r => setTimeout(r, 90)); }
    return states.size;
  });
  assert.equal(moved, 1);
});
