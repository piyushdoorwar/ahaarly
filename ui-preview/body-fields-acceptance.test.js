"use strict";
// 41 CG-23..CG-28: tester's black-box checks for Weight and Height showing the Health Connect reading,
// written from the spec only. The browser checks skip when Playwright is not installed.
const test = require("node:test"), assert = require("node:assert/strict");
const { spawn } = require("node:child_process"), path = require("node:path");
const G = require("./calorie-goal.js");

const T = "2026-12-22", KEY = "ahaarly-figma-preview-v1";
// The preview reads "today" from the browser clock, so the browser checks pin both clock and time zone to T.
const ZONE = "Asia/Kolkata", NOW = `${T}T15:00:00+05:30`;
const rec = (value, date) => ({ value, date });
const hc = [rec(72.4, "2026-12-18")];
const view = (draft, saved, records = hc, kind = "weight") => G.bodyField(kind, draft, saved, records, T);

test("CG-23 reading in force: value, source line, spoken text", () => {
  const v = view(undefined, undefined);
  assert.equal(v.text, "72.4");
  assert.deepEqual(v.lines, ["From Health Connect, 18 Dec"]);
  assert.equal(v.spoken, "Weight, kilograms, 72.4, from Health Connect, 18 December");
  assert.equal(view(undefined, undefined, [rec(172, T)], "height").text, "172");
  assert.equal(view(undefined, undefined, [rec(172.5, T)], "height").text, "172.5");
});

test("CG-23 typed value over an older differing reading", () => {
  assert.deepEqual(view(undefined, rec(75, "2026-12-15"), [rec(72, "2026-12-10")]).lines,
    ["Entered by you, 15 Dec", "Health Connect has 72.0 kg from 10 Dec. Your newer entry is used."]);
});

test("CG-23 year shown outside the current year", () => {
  assert.deepEqual(view(undefined, undefined, [rec(70, "2025-12-31")]).lines, ["From Health Connect, 31 Dec 2025"]);
});

test("CG-24 untouched or retyped shown reading stores nothing", () => {
  for (const d of [undefined, "72.4", "72.40"]) assert.equal(G.bodySave("weight", d, undefined, hc), undefined, String(d));
  assert.equal(G.bodySave("weight", "72.5", undefined, hc), "72.5");
});

test("CG-25 newer wins, hidden typed value returns, clearing", () => {
  const saved = rec(75, "2026-12-15");
  assert.equal(view(undefined, saved, [rec(71, "2026-12-16")]).text, "71.0");
  assert.equal(view(undefined, saved, []).text, "75.0");
  assert.equal(G.bodySave("weight", undefined, saved, [rec(71, "2026-12-16")]), undefined);
  assert.deepEqual(view("", rec(75, "2026-12-20")).lines, ["Saving will use Health Connect: 72.4 kg, 18 Dec"]);
  assert.deepEqual(view("", saved, []).lines, ["Saving will remove your entry"]);
  assert.equal(G.bodySave("weight", "", saved, []), "");
  assert.equal(G.bodySave("weight", "", undefined, hc), undefined);
  assert.equal(view("", undefined).restoresOnBlur, true);
});

test("CG-26 out of range and no record", () => {
  assert.equal(view(undefined, undefined, [rec(400, T), rec(72.4, "2026-12-18")]).text, "72.4");
  assert.deepEqual(view(undefined, undefined, [rec(29.9, T)]).lines,
    ["Health Connect's reading is outside 30 to 250 kg. Enter your weight."]);
  assert.deepEqual(view(undefined, undefined, [rec(231, T)], "height").lines,
    ["Health Connect's reading is outside 120 to 230 cm. Enter your height."]);
  assert.deepEqual(view(undefined, undefined, []).lines, []);
});

let chromium;
try { ({ chromium } = require("../backend/tests/e2e/node_modules/playwright")); } catch {}

test("CG-23..CG-28 browser preview, as a user", { skip: !chromium && "Playwright not installed", timeout: 180000 }, async t => {
  const port = 8793, url = `http://127.0.0.1:${port}/`;
  const server = spawn("python3", ["-u", "ui-preview/serve.py", "--port", String(port)], { cwd: path.join(__dirname, ".."), stdio: "ignore" });
  t.after(() => server.kill());
  for (let i = 0; i < 100; i++) { try { if ((await fetch(url)).ok) break; } catch {} await new Promise(r => setTimeout(r, 100)); }
  const browser = await chromium.launch();
  t.after(() => browser.close());

  async function open(fixture, profile = {}) {
    const context = await browser.newContext({ viewport: { width: 1300, height: 1000 }, reducedMotion: "reduce", timezoneId: ZONE });
    await context.clock.setFixedTime(new Date(NOW));
    const page = await context.newPage();
    page.setDefaultTimeout(5000);
    const errors = []; page.on("pageerror", e => errors.push(e.message));
    await page.goto(url);
    await page.getByRole("button", { name: "Continue with Google" }).click();
    await page.getByText("ananya@example.com").click();
    await page.waitForTimeout(800);
    await page.evaluate(([key, profile]) => {
      const s = JSON.parse(localStorage.getItem(key));
      // These cases start from the plain seed, not the week the preview opens with.
      s.profile = Ahaarly.seed().profile; s.calorieFixture = ""; delete s.calorieHistory;
      s.signed = true; s.onboarding.finished = true; Object.assign(s.profile, profile);
      localStorage.setItem(key, JSON.stringify(s));
    }, [KEY, profile]);
    await page.reload(); await page.waitForTimeout(500);
    await page.selectOption("#preview-body", fixture);
    await nav(page, "Profile");
    await page.locator("#app").getByText("Personal information").click();
    await page.waitForTimeout(500);
    return { page, errors };
  }
  async function nav(page, name) { await page.locator("#app button", { hasText: new RegExp(`^\\s*${name}\\s*$`) }).last().click(); await page.waitForTimeout(400); }
  const weight = p => p.locator("#app input[name=weightKg]"), height = p => p.locator("#app input[name=heightCm]");
  const app = p => p.locator("#app").innerText();
  const save = p => p.locator("#app button", { hasText: "Save changes" });
  const stored = p => p.evaluate(key => JSON.parse(localStorage.getItem(key)).profile, KEY);
  const reopen = async p => { await nav(p, "Profile"); if (!(await weight(p).count())) await p.locator("#app").getByText("Personal information").click(); await p.waitForTimeout(400); };
  const readButton = p => p.locator("#app button", { hasText: "Read from Health Connect" });

  await t.test("CG-23 CG-24 reading shown; Save stays off; changing only the name stores no weight or height", async () => {
    const { page, errors } = await open("reading");
    assert.equal(await weight(page).inputValue(), "72.4");
    assert.equal(await height(page).inputValue(), "172");
    assert.match(await app(page), /From Health Connect, 18 Dec/);
    assert.match(await app(page), /Used for automatic targets\./);
    assert.equal(await save(page).isDisabled(), true);
    await weight(page).focus(); await page.locator("#app input[name=name]").focus();
    assert.equal(await save(page).isDisabled(), true, "focus alone");
    await page.locator("#app input[name=name]").fill("Test Person");
    await save(page).click(); await page.waitForTimeout(1200);
    const p = await stored(page);
    assert.equal(p.name, "Test Person");
    for (const k of ["weightKg", "weightSaved", "heightCm", "heightSaved"]) assert.equal(p[k], "", k);
    assert.deepEqual(errors, []);
  });

  await t.test("CG-24 retyping the shown number stores nothing and raises no discard question", async () => {
    const { page } = await open("reading");
    await weight(page).fill("72.4");
    assert.equal(await save(page).isDisabled(), true);
    await page.locator("#app button[aria-label=Back]").click(); await page.waitForTimeout(500);
    assert.doesNotMatch(await app(page), /Discard/);
    assert.equal((await stored(page)).weightKg, "");
  });

  await t.test("CG-25 focus selects all; type 75 and save; Entered by you, today", async () => {
    const { page } = await open("reading");
    await weight(page).click(); await page.waitForTimeout(100);
    assert.deepEqual(await weight(page).evaluate(e => [e.selectionStart, e.selectionEnd]), [0, 4]);
    await page.keyboard.type("75");
    assert.equal(await weight(page).inputValue(), "75");
    await save(page).click(); await page.waitForTimeout(1200);
    assert.equal(Number((await stored(page)).weightKg), 75);
    assert.equal((await stored(page)).heightCm, "", "height untouched");
    await reopen(page);
    assert.equal(Number(await weight(page).inputValue()), 75);
    assert.match(await app(page), /Entered by you, 22 Dec/);
  });

  await t.test("CG-25 emptying a shown reading: it returns on blur, nothing stored", async () => {
    const { page } = await open("reading");
    await weight(page).fill("");
    await page.locator("#app input[name=name]").focus(); await page.waitForTimeout(300);
    assert.equal(await weight(page).inputValue(), "72.4");
    assert.equal(await save(page).isDisabled(), true);
    assert.equal((await stored(page)).weightKg, "");
  });

  await t.test("CG-25 clearing a typed value: line before Save, reading returns after", async () => {
    const { page } = await open("typed");
    assert.equal(await weight(page).inputValue(), "75.0");
    assert.match(await app(page), /Health Connect has .* kg from .*\. Your newer entry is used\./);
    await weight(page).fill("");
    assert.match(await app(page), /Saving will use Health Connect: 72\.4 kg, 18 Dec/);
    await save(page).click(); await page.waitForTimeout(1200);
    assert.equal((await stored(page)).weightKg, "");
    await reopen(page);
    assert.equal(await weight(page).inputValue(), "72.4");
  });

  await t.test("CG-25 a typed value older than the reading is hidden and kept", async () => {
    const { page } = await open("reading", { weightKg: 80, weightSaved: "2026-12-01" });
    assert.equal(await weight(page).inputValue(), "72.4");
    await page.locator("#app input[name=name]").fill("Test Person");
    await save(page).click(); await page.waitForTimeout(1200);
    assert.equal(String((await stored(page)).weightKg), "80");
    assert.equal((await stored(page)).weightSaved, "2026-12-01");
  });

  for (const [field, value] of [["weightKg", "29.9"], ["weightKg", "250.1"], ["weightKg", "0"], ["weightKg", "99999"], ["weightKg", "abc"], ["heightCm", "119.9"], ["heightCm", "231"]]) {
    await t.test(`CG-25 out-of-range ${field} ${value} shows a reason and is not saved`, async () => {
      const { page, errors } = await open("reading");
      const input = page.locator(`#app input[name=${field}]`);
      await input.fill(value); await page.locator("#app input[name=name]").focus(); await page.waitForTimeout(300);
      const text = await app(page);
      if (await save(page).isEnabled()) { await save(page).click(); await page.waitForTimeout(1200); }
      assert.equal((await stored(page))[field], "");
      assert.match(text, field === "weightKg" ? /30.*250/ : /120.*230/, "field reason");
      assert.deepEqual(errors, []);
    });
  }

  await t.test("CG-26 CG-27 no permission, both Fixed: empty, no button, typing works", async () => {
    const { page } = await open("denied", { calorieMode: "fixed", proteinMode: "fixed" });
    assert.equal(await weight(page).inputValue(), "");
    assert.equal(await height(page).inputValue(), "");
    assert.equal(await readButton(page).count(), 0);
    await weight(page).fill("70");
    await save(page).click(); await page.waitForTimeout(1200);
    assert.equal(Number((await stored(page)).weightKg), 70);
  });

  await t.test("CG-26 CG-27 no permission, Automatic: button reads the values", async () => {
    const { page } = await open("denied", { calorieMode: "automatic", proteinMode: "automatic" });
    assert.equal(await weight(page).inputValue(), "");
    assert.equal(await readButton(page).count(), 1);
    assert.doesNotMatch(await app(page), /Couldn't read/);
    await readButton(page).click(); await page.waitForTimeout(500);
    assert.equal(await weight(page).inputValue(), "72.4");
  });

  await t.test("CG-27 both Fixed with permission: the reading shows", async () => {
    const { page } = await open("reading", { calorieMode: "fixed", proteinMode: "fixed" });
    assert.equal(await weight(page).inputValue(), "72.4");
  });

  await t.test("CG-26 read failed: message, Try again, typed value still shows", async () => {
    const { page } = await open("failed", { weightKg: 68, weightSaved: "2026-12-15" });
    assert.match(await app(page), /Couldn't read Health Connect\./);
    assert.equal(await weight(page).inputValue(), "68.0");
    assert.equal(await height(page).inputValue(), "");
    await page.locator("#app button", { hasText: "Retry" }).click(); await page.waitForTimeout(500);
    assert.equal(await height(page).inputValue(), "172");
  });

  await t.test("CG-26 Health Connect unavailable: no button, no line", async () => {
    const { page } = await open("reading", { calorieMode: "automatic", proteinMode: "automatic" });
    await page.selectOption("#preview-connections", "health-unavailable"); await page.waitForTimeout(500);
    assert.equal(await weight(page).inputValue(), "");
    assert.equal(await readButton(page).count(), 0);
    assert.doesNotMatch(await app(page), /From Health Connect|Couldn't read/);
  });

  await t.test("CG-23 large text at 360 wide: source lines wrap without clipping", async () => {
    const { page } = await open("typed");
    await page.selectOption("#preview-size", "360"); await page.selectOption("#preview-text", "large");
    await page.waitForTimeout(500);
    const clipped = await page.evaluate(() => [...document.querySelectorAll("#app .body-line")]
      .filter(e => e.scrollWidth > e.clientWidth + 1 || e.getBoundingClientRect().right > document.querySelector("#app").getBoundingClientRect().right + 1)
      .map(e => e.textContent));
    assert.deepEqual(clipped, []);
  });
});

const V = require("./views.js");
const textOf = n => JSON.stringify(n);
test("CG-25 the Automatic section uses the typed draft weight at once (CG-13)", () => {
  const s = V.seed();
  Object.assign(s.profile, { calorieMode: "automatic", proteinMode: "automatic", year: 1996, sex: "Male", goal: "Lose weight" });
  s.bodyFixture = "reading";
  const targets = fields => textOf(V.page(s, { page: "profile", fields, data: { section: "targets" } }).children).match(/[\d,]+ kcal/)?.[0];
  assert.ok(targets({}), "no goal shown");
  assert.notEqual(targets({ weightKg: "100" }), targets({}));
});
