"use strict";
// NV-17: rail or bar by the window's width, room for the keyboard in a short window, and nothing
// lost when the size changes. Runs in a browser, so it is skipped where none is installed.
const test = require("node:test");
const assert = require("node:assert/strict");
const { spawn } = require("node:child_process");
const path = require("node:path");
let chromium;
for (const name of ["../backend/tests/e2e/node_modules/playwright", "playwright", "/opt/node22/lib/node_modules/playwright"]) {
  try { ({ chromium } = require(name)); break; } catch { /* try the next */ }
}
const KEY = "ahaarly-figma-preview-v1";

async function open(t) {
  const server = spawn("python3", ["-u", path.join(__dirname, "serve.py"), "--port", "0"], { stdio: ["ignore", "pipe", "ignore"] });
  t.after(() => server.kill());
  const url = await new Promise((resolve, reject) => {
    server.stdout.on("data", d => { const m = String(d).match(/http:\/\/127\.0\.0\.1:\d+/); if (m) resolve(`${m[0]}/`); });
    server.on("exit", () => reject(new Error("preview server did not start")));
  });
  const browser = await chromium.launch({ headless: true });
  t.after(() => browser.close());
  const page = await (await browser.newContext({ viewport: { width: 1280, height: 1400 }, reducedMotion: "reduce" })).newPage();
  await page.goto(url);
  await page.evaluate(key => {
    const d = Ahaarly.seed(); d.signed = true; d.settings.key = true;
    localStorage.setItem(key, JSON.stringify(d));
  }, KEY);
  await page.reload();
  page.setDefaultTimeout(6000);
  return { page, app: page.locator("#app"), size: value => page.locator("#preview-size").selectOption(value) };
}
const options = { skip: !chromium && "Playwright not installed", timeout: 60000 };

test("NV-17 the tabs stand at the side from 600px wide, in the same order", options, async t => {
  const { page, app, size } = await open(t);
  const tabs = app.getByRole("navigation", { name: "Main" });
  const labels = await tabs.getByRole("button").allInnerTexts();
  for (const [value, rail] of [["360", false], ["412", false], ["600", true], ["640", true], ["840", true], ["960", true]]) {
    await size(value);
    const bar = await tabs.boundingBox();
    const device = await page.locator(".preview-device").boundingBox();
    assert.equal(bar.height > bar.width, rail, value);
    if (rail) assert.ok(bar.x - device.x < 3 && Math.abs(bar.height - device.height) < 4, value);
    assert.deepEqual(await tabs.getByRole("button").allInnerTexts(), labels, value);
    for (const tab of await tabs.getByRole("button").all()) {
      const box = await tab.boundingBox();
      assert.ok(box.height >= 48 && box.width >= 48, value);
      assert.ok(await tab.evaluate(node => node.scrollWidth <= node.clientWidth), `${value}: label fits`);
    }
  }
});

test("NV-17 the page keeps its centred 640px column beside the rail", options, async t => {
  const { page, app, size } = await open(t);
  await size("960");
  const device = await page.locator(".preview-device").boundingBox();
  const composer = await app.locator(".composer").boundingBox();
  assert.ok(composer.width <= 640);
  const middle = device.x + 81 + (device.width - 81) / 2;
  assert.ok(Math.abs(composer.x + composer.width / 2 - middle) < 2);
});

test("NV-17 typing in a short window hides the totals; the rail stays", options, async t => {
  const { app, size } = await open(t);
  const field = app.getByRole("textbox").last();
  await size("640");
  await app.locator(".day-totals").waitFor();
  await field.focus();
  await app.locator(".day-totals").waitFor({ state: "hidden" });
  assert.ok(await app.getByRole("navigation", { name: "Main" }).isVisible());
  await size("412");
  await field.focus();
  await app.locator(".day-totals").waitFor();
  assert.ok(await app.getByRole("navigation", { name: "Main" }).isVisible());
});

test("NV-17 typing in a short, narrow window hides the tab bar too", options, async t => {
  const { page, app, size } = await open(t);
  await size("360");
  await page.addStyleTag({ content: ":root[data-preview-size='360'] { --review-height: 400px !important; }" });
  const tabs = app.getByRole("navigation", { name: "Main" });
  await tabs.waitFor();
  const field = app.getByRole("textbox").last();
  await field.focus();
  await tabs.waitFor({ state: "hidden" });
  await app.locator(".day-totals").waitFor({ state: "hidden" });
  await field.blur();
  await tabs.waitFor();
});

test("NV-17 a size change keeps the typed text and an open sheet", options, async t => {
  const { app, size } = await open(t);
  const field = app.getByRole("textbox").last();
  await field.fill("invented half-typed lunch");
  await app.locator(".composer button").first().click();
  await app.getByRole("dialog", { name: "Add attachment" }).waitFor();
  for (const value of ["640", "960", "360", "840", "412"]) {
    await size(value);
    await app.getByRole("dialog", { name: "Add attachment" }).waitFor();
  }
  await app.getByRole("button", { name: "Close" }).first().click();
  assert.equal(await field.inputValue(), "invented half-typed lunch");
});

test("NV-17 the camera's shutter is in view without scrolling in a short window", options, async t => {
  const { page, app, size } = await open(t);
  await size("640");
  await app.locator(".composer button").first().click();
  await app.getByRole("button", { name: "Take photo" }).click();
  const device = await page.locator(".preview-device").boundingBox();
  const shutter = await app.getByRole("dialog").getByRole("button", { name: /^(Take|Use|Capture)/ }).first().boundingBox();
  assert.ok(shutter.y + shutter.height <= device.y + device.height);
  if (process.env.SHOT) await page.locator(".preview-device").screenshot({ path: process.env.SHOT });
});
