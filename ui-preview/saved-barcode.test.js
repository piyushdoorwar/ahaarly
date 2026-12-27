"use strict";
// MF-23: change or remove a saved barcode. Runs in a browser, so it is skipped where none is installed.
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
  return { page, app };
}

test("MF-23 a code on another saved food is refused, and the code alone changes", () => {
  const V = require("./views.js");
  const state = V.seed(), food = state.foods.find(f => f.code), other = state.foods.find(f => !f.code);
  const before = structuredClone(food);
  other.code = "00012345678905";
  assert.equal(V.changeFoodBarcode(state, food.id, "012345678905"), "This barcode is already on another saved food.");
  assert.deepEqual(food, before);
  delete other.code;
  assert.equal(V.changeFoodBarcode(state, food.id, "012345678905"), "");
  assert.deepEqual({ ...food, code: before.code, catalogShare: before.catalogShare }, before);
  assert.equal(food.catalogShare, undefined);
  const undo = V.removeFoodBarcode(state, food.id);
  assert.equal(food.code, undefined);
  other.code = "00012345678905";
  assert.equal(undo(), "Couldn't undo. This barcode is on another food now.");
});

test("MF-23 the number opens three actions; Change and Remove act, and Undo puts the code back", options, async t => {
  const { page, app } = await open(t);
  const code = () => page.evaluate(key => JSON.parse(localStorage.getItem(key)).foods.find(f => f.name === "Rolled oats").code, KEY);
  const first = await code();
  await page.getByRole("navigation", { name: "Main" }).getByRole("button", { name: "Food log" }).click();
  await app.getByRole("button", { name: "My Foods" }).first().click();
  await app.getByRole("button", { name: /Rolled oats/ }).first().click();
  const number = app.getByRole("button", { name: /^Barcode .*options$/ });
  assert.ok((await number.boundingBox()).height >= 48);
  await number.click();
  const sheet = app.getByRole("dialog");
  assert.deepEqual((await sheet.locator(".sheet-action").allInnerTexts()).map(text => text.trim()),
    ["Re-check catalog", "Change barcode", "Remove barcode"]);
  await sheet.getByRole("button", { name: "Change barcode" }).click();
  await app.getByRole("button", { name: "Type barcode number" }).click();
  await app.getByLabel("Barcode number").fill("012345678905");
  await app.getByRole("button", { name: "Confirm barcode" }).click();
  await app.getByRole("button", { name: /^Barcode 00012345678905/ }).waitFor();
  await number.click();
  await app.getByRole("button", { name: "Remove barcode" }).click();
  await number.waitFor({ state: "detached" });
  await page.getByRole("button", { name: "Undo" }).click();
  await number.waitFor();
  assert.equal(await code(), "00012345678905");
  assert.notEqual(first, await code());
});
