"use strict";
// ON-14: a Health Connect grant from Settings > Permissions turns features on, as ON-06 does in setup.
const test = require("node:test"), assert = require("node:assert/strict");
const path = require("node:path"), { spawn } = require("node:child_process");

let chromium;
for (const id of ["playwright", "/opt/node22/lib/node_modules/playwright", "../backend/tests/e2e/node_modules/playwright"]) {
  try { ({ chromium } = require(id)); break; } catch { /* try the next */ }
}

const PORT = 8793;
const URL = `http://127.0.0.1:${PORT}/`;
let server, browser;

test.before(async () => {
  if (!chromium) return;
  server = spawn("python3", ["-u", "ui-preview/serve.py", "--port", String(PORT)], { cwd: path.join(__dirname, ".."), stdio: "ignore" });
  for (let i = 0; i < 100; i++) {
    try { if ((await fetch(URL)).ok) break; } catch { await new Promise(r => setTimeout(r, 100)); }
  }
  browser = await chromium.launch();
});
test.after(async () => { await browser?.close(); server?.kill(); });

test("ON-14 ON-06 a Health Connect grant from Settings > Permissions turns every health switch on",
  { skip: !chromium && "Playwright not installed", timeout: 60000 }, async t => {
    const context = await browser.newContext();
    t.after(() => context.close());
    const p = await context.newPage();
    p.setDefaultTimeout(5000);
    const tap = name => p.getByRole("button", { name, exact: true }).first().click();
    await p.goto(URL);
    await p.getByRole("button", { name: /Continue with Google/ }).click();
    await p.getByText("Ananya Rao").click();
    await p.locator(".terms-reader").evaluate(e => { e.scrollTop = e.scrollHeight; e.dispatchEvent(new Event("scroll")); });
    await p.getByRole("checkbox").first().check();
    for (const name of ["Agree and continue", "Continue", "Skip for now", "Not now", "Skip", "Start logging", "Profile", "Settings", "Permissions"]) await tap(name);
    await p.getByRole("button", { name: /^Health Connect, / }).click();
    await tap("Allow");
    await p.getByRole("button", { name: "Back", exact: true }).first().click();
    await tap("Health Connect");
    await tap("Manage AI health access");
    const states = await p.getByRole("switch").evaluateAll(all => all.map(e => e.getAttribute("aria-checked")));
    assert.ok(states.length > 4 && states.every(v => v === "true"), JSON.stringify(states));
  });
