"use strict";
// Black-box acceptance for spec 15 LT-21 (LT-07..LT-20, LT-12a) in the preview, used as a user would.
// All foods are invented or from the preview's sample data.
const test = require("node:test");
const assert = require("node:assert/strict");
const { spawn, execSync } = require("node:child_process");
const path = require("node:path");

let chromium;
for (const from of [() => "playwright", () => "../backend/tests/e2e/node_modules/playwright",
  () => execSync("npm root -g").toString().trim() + "/playwright"]) {
  try { ({ chromium } = require(from())); break; } catch { /* try the next place */ }
}

const PORT = 8765 + 137, URL_ = `http://127.0.0.1:${PORT}/`;
let server, browser;
test.before(async () => {
  if (!chromium) return;
  server = spawn("python3", ["-u", path.join(__dirname, "serve.py"), "--port", String(PORT)], { stdio: "ignore" });
  for (let i = 0; i < 100; i++) {
    try { if ((await fetch(URL_)).ok) break; } catch { await new Promise(r => setTimeout(r, 100)); }
  }
  browser = await chromium.launch({ headless: true });
});
test.after(async () => { await browser?.close(); server?.kill(); });

async function open(t, change = "") {
  const page = await browser.newPage({ viewport: { width: 1280, height: 1200 }, reducedMotion: "reduce" });
  t.after(() => page.close());
  page.setDefaultTimeout(8000);
  const errors = [];
  page.on("pageerror", e => errors.push(e.message));
  await page.goto(URL_);
  await page.evaluate(code => {
    const d = Ahaarly.seed(); d.signed = true; d.settings.key = true; if (code) eval(code);
    localStorage.setItem("ahaarly-figma-preview-v1", JSON.stringify(d));
  }, change);
  await page.reload();
  const app = page.locator("#app");
  const button = name => app.getByRole("button", { name, exact: true }).last();
  const text = async () => (await app.innerText()).replace(/\s+/g, " ");
  const settle = () => page.waitForTimeout(2500);
  const send = async m => { const box = app.getByRole("textbox").last(); await box.fill(m); await box.press("Enter"); await settle(); };
  const tap = async name => { await button(name).click(); await settle(); };
  const review = async () => { await button("Review and save").click(); await page.waitForTimeout(500); return (await text()).split("Tap an item to edit it.").pop(); };
  const connections = v => page.locator("#preview-connections").selectOption(v);
  return { page, app, button, text, send, tap, review, connections, errors };
}
const run = (name, body) => test(name, { skip: !chromium && "Playwright not installed", timeout: 90000 }, body);
const CARD = "Search the web for Example Snacks millet puffs? This uses about 1 credit.";

run("LT-21 a branded food that is not saved shows Ahaarly catalog with the catalog's numbers", async t => {
  const u = await open(t);
  await u.send("I had oat crunch cookies");
  assert.match(await u.text(), /Checked the Ahaarly catalog/);
  assert.match(await u.review(), /Oat Crunch Cookies Lunch Ahaarly catalog v1 138 2\.1 19\.8 5\.4/);
  assert.deepEqual(u.errors, []);
});

run("LT-08 close catalog matches are asked about, never picked", async t => {
  const u = await open(t);
  await u.send("I had a peak bar");
  const seen = await u.text();
  assert.match(seen, /Which one did you have\?.*Peak Bar Choco 40 g.*Peak Bar Almond 40 g/);
  assert.equal(await u.app.getByRole("button", { name: "Review and save" }).count(), 0);
});

run("LT-21 LT-07 2 rotis makes no lookup", async t => {
  const u = await open(t);
  await u.send("I had 2 rotis");
  const seen = await u.text();
  assert.doesNotMatch(seen, /Checked the Ahaarly catalog|Checked your saved foods|Read your food log/);
});

for (const food of ["plain curd", "Rolled oats", "Biscoff Caramelized Cookie"]) {
  run(`LT-21 LT-10 saved food "${food}" is used without a catalog search, marked My Foods`, async t => {
    const u = await open(t);
    await u.send(`I had ${food}`);
    assert.doesNotMatch(await u.text(), /Checked the Ahaarly catalog/);
    const table = await u.review();
    assert.match(table, /My Foods/, table);
  });
}

run("LT-21 LT-12 unknown packaged food shows the card; Not now spends nothing and estimates from memory", async t => {
  const u = await open(t);
  await u.send("I had millet puffs");
  assert.ok((await u.text()).includes(CARD));
  assert.doesNotMatch(await u.text(), /Nutrition estimate/);
  const spent = () => u.page.evaluate(() => JSON.parse(localStorage.getItem("ahaarly-figma-preview-v1")).calls);
  const before = (await spent()).length;
  await u.tap("Not now");
  assert.match(await u.text(), /No search ran/);
  assert.equal(await u.app.getByRole("button", { name: "Search", exact: true }).count(), 0);
  // The user's own "Not now" message is a button too, so only card buttons are counted.
  assert.equal(await u.app.locator("button:not(.user-message)").filter({ hasText: /^Not now$/ }).count(), 0);
  const added = (await spent()).slice(0, (await spent()).length - before).map(c => c.feature);
  assert.deepEqual(added.filter(f => f !== "Chat"), [], "no search is charged");
  assert.match(await u.review(), /Estimated from memory/);
});

run("LT-21 LT-12 Search adds a Web row with its link", async t => {
  const u = await open(t);
  await u.send("I had millet puffs");
  await u.tap("Search");
  assert.match(await u.review(), /Millet Puffs Lunch Web https:\/\/\S+/);
  assert.equal(await u.app.locator('a[href^="https://"]').filter({ hasText: "millet-puffs" }).count(), 1);
});

run("LT-16 the card survives a reload and nothing runs", async t => {
  const u = await open(t);
  await u.send("I had millet puffs");
  await u.page.reload();
  await u.page.waitForTimeout(2500);
  assert.ok((await u.text()).includes(CARD));
  assert.doesNotMatch(await u.text(), /Nutrition estimate/);
  assert.equal(await u.button("Search").isEnabled(), true);
});

run("LT-16 a new message while the card waits closes it", async t => {
  const u = await open(t);
  await u.send("I had millet puffs");
  await u.send("I had 2 rotis");
  assert.equal(await u.app.getByRole("button", { name: "Search", exact: true }).count(), 0);
  assert.equal(await u.app.locator("button:not(.user-message)").filter({ hasText: /^Not now$/ }).count(), 0);
});

run("LT-16 offline: Search is off with You are offline", async t => {
  const u = await open(t);
  await u.send("I had millet puffs");
  await u.connections("offline");
  assert.equal(await u.button("Search").isDisabled(), true);
  assert.match(await u.text(), /You are offline/);
});

run("LT-16 out of credits: the hosted AI message shows and the card stays", async t => {
  const u = await open(t);
  await u.send("I had millet puffs");
  await u.connections("credits-none");
  await u.tap("Search");
  const seen = await u.text();
  assert.match(seen, /Not enough credits/);
  assert.ok(seen.includes(CARD));
});

run("LT-20 an unavailable catalog is silent and the food is still proposed from memory", async t => {
  const u = await open(t);
  await u.connections("catalog-unavailable");
  await u.send("I had oat crunch cookies");
  assert.doesNotMatch(await u.text(), /unavailable|failed|couldn.t/i);
  assert.match(await u.review(), /Estimated from memory/);
});

run("LT-21 airplane mode after the reply leaves the review usable", async t => {
  const u = await open(t);
  await u.send("I had oat crunch cookies");
  await u.connections("offline");
  assert.match(await u.review(), /Ahaarly catalog/);
  await u.tap("Save");
  assert.match(await u.text(), /Logged to Lunch/);
});

async function searchAndSave(t, message, change) {
  const u = await open(t, change);
  await u.send(message);
  await u.tap("Search");
  await u.review();
  await u.tap("Save");
  const seen = await u.text();
  assert.match(seen, /Saved to My Foods/);
  return seen;
}
run("LT-12a sharing on: a web food with a barcode is queued", async t => {
  assert.match(await searchAndSave(t, "I had millet puffs"), /Catalog sharing queued|Shared with Ahaarly/);
});
run("LT-21 LT-12a sharing off: no draft", async t => {
  const seen = await searchAndSave(t, "I had millet puffs", "d.settings.shareCatalogProducts=false");
  assert.doesNotMatch(seen, /Catalog sharing|Shared with Ahaarly/);
});
run("LT-12a no barcode: nothing is queued", async t => {
  assert.doesNotMatch(await searchAndSave(t, "I had ragi wafers"), /Catalog sharing|Shared with Ahaarly/);
});

run("LT-16 large text on a small screen keeps the card inside the screen", async t => {
  const u = await open(t);
  await u.send("I had millet puffs");
  await u.page.locator("#preview-text").selectOption("large");
  await u.page.locator("#preview-size").selectOption("360");
  const frame = await u.app.boundingBox();
  for (const name of ["Search", "Not now"]) {
    const b = await u.button(name).boundingBox();
    assert.ok(b.x >= frame.x && b.x + b.width <= frame.x + frame.width, name);
  }
});
