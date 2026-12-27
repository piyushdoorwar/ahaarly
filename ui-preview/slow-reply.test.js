"use strict";
// CL-26: slow is said, stuck is ended. Runs in a browser, so it is skipped where none is installed.
const test = require("node:test");
const assert = require("node:assert/strict");
const { spawn } = require("node:child_process");
const path = require("node:path");
let chromium;
for (const name of ["../backend/tests/e2e/node_modules/playwright", "playwright", "/opt/node22/lib/node_modules/playwright"]) {
  try { ({ chromium } = require(name)); break; } catch { /* try the next */ }
}
const KEY = "ahaarly-figma-preview-v1";

test("CL-26 a slow reply says so, then ends with its text kept and Retry offered", { skip: !chromium && "Playwright not installed", timeout: 60000 }, async t => {
  const server = spawn("python3", ["-u", path.join(__dirname, "serve.py"), "--port", "0"], { stdio: ["ignore", "pipe", "ignore"] });
  t.after(() => server.kill());
  const url = await new Promise((resolve, reject) => {
    server.stdout.on("data", d => { const m = String(d).match(/http:\/\/127\.0\.0\.1:\d+/); if (m) resolve(`${m[0]}/`); });
    server.on("exit", () => reject(new Error("preview server did not start")));
  });
  const browser = await chromium.launch({ headless: true });
  t.after(() => browser.close());
  const page = await (await browser.newContext({ viewport: { width: 1280, height: 1200 }, reducedMotion: "reduce" })).newPage();
  await page.goto(url);
  await page.evaluate(key => {
    const d = Ahaarly.seed(); d.signed = true; d.settings.key = true;
    localStorage.setItem(key, JSON.stringify(d));
  }, KEY);
  await page.reload();
  page.setDefaultTimeout(6000);
  const app = page.locator("#app");
  await page.locator("#preview-connections").selectOption("stuck-reply", { force: true });
  await app.getByRole("textbox").last().fill("what should I eat with dal");
  await app.getByRole("button", { name: "Send", exact: true }).click();
  await app.getByText("Working on your request…").waitFor();
  await app.getByText("Still working. This can take a little longer.").waitFor();
  await app.getByText("The reply was interrupted. Try again.").waitFor();
  await app.getByText("Two rotis and a bowl of dal come to").waitFor();
  await app.getByRole("button", { name: "Retry", exact: true }).waitFor();
  if (process.env.SHOT) await app.screenshot({ path: process.env.SHOT });
  await page.locator("#preview-connections").selectOption("working", { force: true });
  await app.getByRole("button", { name: "Retry", exact: true }).click();
  await app.getByText("Two rotis and a bowl of dal come to").waitFor({ state: "hidden" });
  assert.equal(await app.getByText("Still working. This can take a little longer.").count(), 0);
});
