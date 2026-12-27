"use strict";
// MN-05 and TS-06: any past day opens from the chat menu, and its strip opens its log. Runs in a
// browser, so it is skipped where none is installed.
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
const daysAgo = count => { const d = new Date(); d.setDate(d.getDate() - count);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`; };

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
  const label = date => page.evaluate(day => Ahaarly.dateLabel(day), date);
  const pick = async date => {
    await app.getByRole("button", { name: "Menu", exact: true }).click();
    await app.getByRole("button", { name: "Open a day" }).click();
    await app.getByLabel("Day", { exact: true }).fill(date);
  };
  return { page, app, label, pick };
}

test("MN-05 a day without a chat opens an empty one, kept out of the history until it is used", options, async t => {
  const { page, app, label, pick } = await open(t);
  const day = daysAgo(40), name = await label(day);
  await pick(day);
  await app.getByRole("button", { name: "OK", exact: true }).click();
  await app.getByText(name, { exact: true }).first().waitFor();
  await app.getByText("What did you eat?").waitFor();
  await app.getByRole("button", { name: "Menu", exact: true }).click();
  await app.getByRole("dialog").waitFor();
  assert.equal(await app.getByRole("dialog").getByText(name).count(), 0);
  await page.keyboard.press("Escape");
  await app.getByRole("dialog").waitFor({ state: "hidden" });
  await app.getByRole("textbox").last().fill("250 mL water");
  await app.getByRole("button", { name: "Send", exact: true }).click();
  await app.getByText("250 mL water").first().waitFor();
  await app.getByRole("button", { name: "Menu", exact: true }).click();
  await app.getByRole("dialog").getByText(name).first().waitFor();
});

test("MN-05 a day with a chat opens that chat, and tomorrow is not offered", options, async t => {
  const { app, pick } = await open(t);
  await pick(daysAgo(-1));
  assert.equal(await app.getByLabel("Day", { exact: true }).getAttribute("max"), daysAgo(0));
  await app.getByRole("button", { name: "OK", exact: true }).click();
  await app.getByText("Choose today or a day before it.").waitFor();
  await app.getByLabel("Day", { exact: true }).fill(daysAgo(0));
  await app.getByRole("button", { name: "OK", exact: true }).click();
  await app.getByText(/^Today · /).first().waitFor();
});

test("TS-06 a past day's strip opens that day's log, and Back keeps the draft", options, async t => {
  const { app, label, pick } = await open(t);
  const day = daysAgo(12), name = await label(day);
  await pick(day);
  await app.getByRole("button", { name: "OK", exact: true }).click();
  await app.getByRole("textbox").last().fill("invented half-typed dinner");
  await app.getByRole("button", { name: new RegExp(`Open food log for ${name.replace(",", "")}$`) }).click();
  await app.getByRole("heading", { name }).waitFor();
  await app.getByRole("button", { name: "Back", exact: true }).click();
  await app.getByText(name, { exact: true }).first().waitFor();
  assert.equal(await app.getByRole("textbox").last().inputValue(), "invented half-typed dinner");
  // The tab itself still opens today's log, with no Back, from the chat and from the day's log.
  await app.getByRole("button", { name: /Open food log for/ }).click();
  await app.getByRole("heading", { name }).waitFor();
  await app.getByRole("navigation", { name: "Main" }).getByRole("button", { name: "Food log" }).click();
  await app.getByRole("heading", { name: "Today" }).waitFor();
  assert.equal(await app.getByRole("button", { name: "Back", exact: true }).count(), 0);
  if (process.env.SHOT) await app.screenshot({ path: process.env.SHOT });
});

test("TS-06 a manually started chat has no strip", options, async t => {
  const { app } = await open(t);
  await app.getByRole("button", { name: "Menu", exact: true }).click();
  await app.getByRole("button", { name: "New chat" }).click();
  await app.getByText("What did you eat?").waitFor();
  assert.equal(await app.locator(".day-totals").count(), 0);
});
