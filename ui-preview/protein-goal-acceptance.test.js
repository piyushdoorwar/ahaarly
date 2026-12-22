"use strict";
// 44 PT-01..PT-22: tester's black-box acceptance checks for the preview, written from the spec's worked
// examples and acceptance list only. The browser checks need google-chrome or Playwright's Chromium.
const test = require("node:test"), assert = require("node:assert/strict");
const P = require("./protein-goal.js"), V = require("./views.js");

const T = "2026-12-22";
const hc = (value, date = "2026-12-18") => ({ value, date, source: "health" });
const prof = (value, date = "2026-12-01") => ({ value, date, source: "profile" });
const seven = (n, day) => Array.from({ length: 7 }, (_, i) => i >= 7 - n ? { ...day } : {});
const input = ({ age = 30, kg = 75, cm = 175, goal = null, days = [] } = {}) => ({ today: T,
  birthYear: age == null ? null : 2026 - age, goal, weight: kg == null ? null : hc(kg), height: cm == null ? null : prof(cm), days });
const ok = (i, s) => { const r = P.target(i, s); assert.equal(r.ok, true, JSON.stringify(r)); return r; };

const rows = [
  ["P1", { goal: "gain" }, "two_plus", "strength", 120, 165],
  ["P2", { age: 40, kg: 90, cm: 160, goal: "maintain" }, "none", "sedentary", 65],
  ["P3", { kg: 90, cm: 160, goal: "lose" }, "two_plus", "strength", 100, 155],
  ["P4", { kg: 90, cm: 160, goal: "lose" }, "none", "sedentary", 75],
  ["P5", { goal: "lose", days: seven(7, { active: 400 }) }, "none", "middle", 105],
  ["P6", { goal: "lose", days: seven(2, { active: 600 }) }, "none", "sedentary", 90],
  ["P7", { goal: "maintain" }, "one", "middle", 90],
  ["P8", { goal: "maintain", days: seven(7, { active: 299 }) }, "none", "sedentary", 75],
  ["P9", { goal: "maintain", days: seven(7, { active: 300 }) }, "none", "middle", 90],
  ["P10", { goal: "maintain", days: seven(7, { steps: 12000 }) }, "none", "middle", 90],
  ["P11", { goal: "maintain", days: seven(7, { steps: 11999 }) }, "none", "sedentary", 75],
  ["P12", { age: 70, kg: 55, cm: 155, goal: "maintain" }, "none", "sedentary", 65],
  ["P13", { age: 64, kg: 55, cm: 155, goal: "maintain" }, "none", "sedentary", 55],
  ["P14", { kg: 62.5, cm: 170, goal: "maintain" }, "two_plus", "strength", 90, 100],
  ["P15", { kg: 80, cm: 180, goal: "lose" }, "two_plus", "strength", 130, 190],
  ["P16", {}, "", "sedentary", 75],
];
for (const [id, i, s, column, grams, upper] of rows) test(`PT-02..PT-09 ${id} gives ${grams} g`, () => {
  const r = ok(input(i), s);
  assert.equal(r.grams, grams);
  assert.equal(r.upper ?? null, upper ?? null);
  assert.equal(/strength/i.test(r.column), column === "strength", r.column);
  assert.equal(r.range || "", upper ? `Range ${grams} to ${upper} g` : "");
});

test("PT-03 missing data and age bounds", () => {
  assert.deepEqual(P.target(input({ age: null, kg: null, cm: null }), "").rows, ["Add your birth year", "Add your weight", "Add your height"]);
  assert.equal(P.target(input({ age: 17 }), "").ageIssue, "Automatic targets are for adults 18 and over.");
  assert.equal(P.target(input({ age: 101 }), "").ageIssue, "Check your birth year in Personal information.");
  ok(input({ age: 18 }), ""); ok(input({ age: 100 }), "");
});

test("PT-01 PT-05 PT-06 unanswered equals None; activity rules", () => {
  assert.equal(ok(input({ days: seven(7, { active: 500 }) }), "").grams, ok(input({ days: seven(7, { active: 500 }) }), "none").grams);
  assert.equal(ok(input({ days: seven(2, { active: 2000 }) }), "").grams, 75);
  assert.equal(ok(input({ days: seven(3, { active: 300 }) }), "").grams, 90);
  assert.equal(ok(input({ days: seven(7, { active: 200, steps: 20000 }) }), "").grams, 75);
  assert.equal(ok(input({ days: seven(7, { active: 10 }) }), "one").grams, 90);
  assert.equal(ok(input({ kg: 90, cm: 160, days: seven(7, { steps: 10000 }) }), "").grams, 75);
});

test("PT-07 PT-08 PT-09 every weight in range matches exact integer arithmetic", () => {
  const table = { maintain: [10, 12, 14, 16], lose: [12, 14, 16, 24], gain: [12, 14, 16, 22] };
  const goalText = { maintain: "maintain", lose: "lose", gain: "gain" };
  const wrong = [];
  // Weight used in units of 0.000025 kg: tenths of kg and 25 x (mm)^2 are both whole numbers there.
  for (let tenth = 300; tenth <= 2500; tenth++) for (const mm of [1200, 1525, 1600, 1700, 1750, 2300])
    for (const [goal, c] of Object.entries(table)) {
      const used = BigInt(Math.min(tenth * 4000, mm * mm));
      const r5 = rate => Number((BigInt(rate) * used + 1000000n) / 2000000n) * 5;
      for (const [s, rate] of [["none", c[0]], ["one", c[1]], ["two_plus", c[2]]]) {
        const r = ok(input({ kg: tenth / 10, cm: mm / 10, goal: goalText[goal] }), s);
        if (r.grams !== r5(rate) || (s === "two_plus" && r.upper !== r5(c[3])))
          wrong.push(`${tenth / 10} kg ${mm / 10} cm ${goal} ${s}: expected ${r5(rate)} got ${r.grams}/${r.upper}`);
      }
    }
  assert.deepEqual(wrong.slice(0, 10), [], `${wrong.length} wrong`);
});

// ---- Screens, read from the rendered view tree ----
const nodes = n => n ? [n, ...(n.children || []).flatMap(nodes), ...(n.footer || []).flatMap(nodes), ...(n.items || []).flatMap(nodes), ...(n.preBody || []).flatMap(nodes)] : [];
const all = tree => JSON.stringify(tree);
const state = (profile = {}) => { const s = V.seed(); Object.assign(s.profile, { calories: "", protein: "", calorieMode: "automatic", proteinMode: "automatic" }, profile); return s; };
const fixture = id => { const s = state(P.fixture(id, V.seed().date).profile); s.proteinFixture = id; return s; };
const dash = s => V.page(s, { page: "dashboard", data: {}, fields: {} });
const targets = (s, open = false) => V.page(s, { page: "profile", data: { section: "targets" }, fields: {}, settingsDetails: open ? { proteinHow: true } : {} });
const sheet = s => V.overlay(s, { modal: { id: "proteinGoal", data: {} } });

test("PT-22 preview fixtures P1, P2, P6, P12 and a missing height", () => {
  for (const [id, grams] of [["p1", 120], ["p2", 65], ["p6", 90], ["p12", 65]])
    assert.ok(all(dash(fixture(id))).includes(`of ${grams} g`), `${id}`);
  const m = fixture("height");
  assert.ok(all(dash(m)).includes("Add your details"));
  assert.ok(all(targets(m)).includes("Add your height"));
});

test("PT-14 acceptance 2: no details gives Add your details and three rows, not sex", () => {
  const s = state({ year: "", weightKg: "", heightCm: "", sex: "" });
  assert.ok(all(dash(s)).includes("Add your details"));
  const t = all(targets(s));
  for (const row of ["Add your birth year", "Add your weight", "Add your height"]) assert.ok(t.includes(row), row);
  // Calories lists sex; the protein rows themselves must not add a second one.
  assert.equal(t.split('"Add your sex"').length - 1, 1);
});

test("PT-17 Auto button label and sheet", () => {
  const s = fixture("p1");
  const auto = nodes(dash(s)).find(n => n.label === "Auto" && /protein/.test(n.accessibleLabel || ""));
  assert.equal(auto?.accessibleLabel, "Automatic protein target, 120 grams. Show how it is worked out");
  const o = all(sheet(s));
  for (const want of ["How today's protein target is set", "Weight used 75.0 kg", "Change in Daily targets", P.ESTIMATE])
    assert.ok(o.includes(want), want);
  assert.ok(!all(dash(s)).includes("Range 120"), "the range is not on the Dashboard card");
});

test("PT-14 PT-16 section: collapsed note, open wording, strength row", () => {
  const s = fixture("p1");
  const closed = all(targets(s)), open = all(targets(s, true));
  assert.ok(closed.includes(P.SHORT_NOTE) && !closed.includes(P.ESTIMATE));
  assert.ok(open.includes(P.ESTIMATE) && !open.includes(P.SHORT_NOTE));
  assert.ok(!closed.includes("Add your strength training"));
  assert.ok(!all(targets(fixture("p2"))).includes("Add your strength training"), "None is an answer");
  s.profile.strength = "";
  const t = all(targets(s));
  assert.ok(t.includes("Add your strength training") && t.includes("Today's protein target"));
});

test("PT-12 four mode combinations", () => {
  for (const calorieMode of ["automatic", "fixed"]) for (const proteinMode of ["automatic", "fixed"]) {
    const s = state({ ...P.fixture("p1", V.seed().date).profile, calorieMode, proteinMode, calories: 2000, protein: 90 });
    const t = nodes(targets(s));
    assert.equal(t.some(n => n.label === "Protein per day"), proteinMode === "fixed", `${calorieMode}/${proteinMode}`);
    assert.equal(t.some(n => n.label === "Calories per day"), calorieMode === "fixed");
    assert.ok(t.some(n => n.label === "Protein target: Automatic or Fixed"));
  }
});

test("PT-13 acceptance 3: an upgraded protein target stays Fixed", () => {
  assert.equal(P.mode({ protein: 90 }), "fixed");
  assert.equal(P.mode({ protein: "" }), "automatic");
  assert.equal(P.mode({}), "automatic");
});

test("PT-17 Daily values marks the automatic protein target", () => {
  const t = all(V.page(fixture("p1"), { page: "dashboard", data: {}, fields: {}, period: "Last 7 days", dailyValues: { p: true } }));
  assert.ok(t.includes("120 g target (automatic)"), t.match(/.{40}target.{20}/g)?.join(" | "));
});

test("PT-01 PT-18 the strength answer is not in the Profile overview", () => {
  const t = all(V.page(fixture("p1"), { page: "profile", data: {}, fields: {} }));
  assert.ok(!/strength|2 or more days/i.test(t));
  assert.ok(t.includes("120 g protein"));
});

test("PT-14 the number and working follow unsaved edits", () => {
  const s = fixture("p1");
  const t = all(V.page(s, { page: "profile", data: { section: "targets" }, fields: { strength: "one" }, settingsDetails: { proteinHow: true } }));
  assert.ok(t.includes("105 g") && t.includes("strength training 1 day, gaining weight") && !t.includes("Range 120"));
});

test("PT-22 Health Connect unavailable leaves Profile values", () => {
  assert.ok(all(V.page(fixture("p1"), { page: "dashboard", data: {}, fields: {}, mode: "health-unavailable" })).includes("of 120 g"));
});

test("PT-15 an old weight reading brings the stale-weight line", () => {
  const i = input({ goal: "gain" });
  i.weight = hc(75, "2026-01-05");
  const r = ok(i, "two_plus");
  assert.ok(r.stale, "no stale line");
  assert.match(r.from, /^From: 30 years, 75\.0 kg \(Health Connect, 5 Jan.*\), 175 cm \(Profile/);
});

// ---- In a real browser, as a user would ----
let chromium;
try { ({ chromium } = require("../backend/tests/e2e/node_modules/playwright")); } catch { /* not installed */ }

test("PT-01 PT-12..PT-17 browser journey", { skip: !chromium && "Playwright not installed", timeout: 90000 }, async t => {
  const { spawn } = require("node:child_process"), path = require("node:path");
  const url = "http://127.0.0.1:8765/";
  const up = async () => { try { return (await fetch(url)).ok; } catch { return false; } };
  const server = await up() ? null : spawn("python3", ["-u", "ui-preview/serve.py"], { cwd: path.join(__dirname, ".."), stdio: "ignore" });
  t.after(() => server?.kill());
  for (let i = 0; i < 100 && !await up(); i++) await new Promise(r => setTimeout(r, 100));
  const browser = await chromium.launch({ headless: true });
  t.after(() => browser.close());
  const page = await browser.newPage({ viewport: { width: 1280, height: 1200 }, reducedMotion: "reduce" });
  page.setDefaultTimeout(5000);
  const errors = [];
  page.on("pageerror", e => errors.push(e.message));
  await page.goto(url);
  await page.evaluate(() => { const d = Ahaarly.seed(); d.signed = true; d.settings.key = false; localStorage.setItem("ahaarly-figma-preview-v1", JSON.stringify(d)); });
  await page.reload();
  const app = page.locator("#app");
  const nav = name => app.getByRole("navigation", { name: "Main" }).getByRole("button", { name, exact: true }).click();
  const button = name => app.getByRole("button", { name, exact: true });
  const text = async () => (await app.innerText()).replace(/\s+/g, " ");
  const save = async () => { await button("Save changes").click(); await app.getByText("Saving your profile\u2026").first().waitFor({ state: "hidden" }); };
  const personal = async () => { await nav("Profile"); await button("Personal information").or(app.getByRole("button", { name: /^Personal information/ })).first().click(); };

  await page.locator("#preview-protein").selectOption("p1");
  await nav("Dashboard");
  assert.match(await text(), /of 120 g/);

  // Acceptance 4: 2+ days to 1 day, save: 105 g at once, no range.
  await personal();
  const oneDay = button("1 day a week"), twoDays = button("2 or more days a week");
  const box = await oneDay.boundingBox();
  assert.ok(box.height >= 48, `strength option height ${box.height}`);
  assert.equal(await twoDays.getAttribute("aria-pressed"), "true", "selected state announced");
  await oneDay.click();
  await save();
  await nav("Dashboard");
  assert.match(await text(), /of 105 g/);
  await button("Automatic protein target, 105 grams. Show how it is worked out").click();
  const s = await text();
  assert.match(s, /1\.4 g for each kg: strength training 1 day, gaining weight/);
  assert.doesNotMatch(s, /Range \d/);
  await button("Change in Daily targets").click();

  // PT-13: Fixed with no earlier Fixed number starts from today's automatic target.
  const control = app.getByRole("group", { name: "Protein target: Automatic or Fixed" }).or(app.getByRole("radiogroup", { name: "Protein target: Automatic or Fixed" }));
  assert.equal(await control.count(), 1, "mode control has its accessible name");
  const fixed = control.getByRole("button", { name: "Fixed", exact: true }).or(control.getByRole("radio", { name: "Fixed", exact: true }));
  await fixed.click();
  const field = app.getByLabel(/Protein per day/).first();
  const filled = await field.inputValue();
  assert.ok(filled === "90" || filled === "105", `Fixed field shows ${filled}`);

  // PT-13: with no Fixed number ever saved, the field starts from today's automatic target.
  await page.evaluate(() => { const d = JSON.parse(localStorage.getItem("ahaarly-figma-preview-v1")); d.profile.protein = ""; d.profile.proteinMode = "automatic"; localStorage.setItem("ahaarly-figma-preview-v1", JSON.stringify(d)); });
  await page.reload();
  await nav("Dashboard");
  await button("Automatic protein target, 105 grams. Show how it is worked out").click();
  await button("Change in Daily targets").click();
  await fixed.click();
  assert.equal(await field.inputValue(), "105");

  // PT-01: tapping the selected option clears it, and the row appears.
  await page.reload();
  await page.locator("#preview-protein").selectOption("p1");
  await personal();
  await button("2 or more days a week").click();
  assert.equal(await button("2 or more days a week").getAttribute("aria-pressed"), "false");
  await save();
  await nav("Dashboard");
  assert.match(await text(), /of 90 g/); // 1.2 x 75, gain, sedentary.
  assert.deepEqual(errors, []);
});
