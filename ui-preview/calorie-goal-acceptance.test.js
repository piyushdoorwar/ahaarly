"use strict";
// 41 CG-01..CG-22: tester's black-box acceptance checks for the preview calculation, written from the
// spec's worked examples and missing-data cases only. Numbers are worked out by hand from the spec.
const test = require("node:test"), assert = require("node:assert/strict");
const G = require("./calorie-goal.js");

const T = "2026-12-21";
const yearFor = age => 2026 - age;
const hc = (value, date = "2026-12-18") => ({ value, date, source: "health" });
const prof = (value, date = "2026-12-01") => ({ value, date, source: "profile" });
const seven = day => Array.from({ length: 7 }, () => ({ ...day }));
const input = (sex, age, kg, cm, goal, days = [], weight = hc) => ({ today: T, birthYear: age == null ? null : yearFor(age), sex, goal,
  weight: kg == null ? null : weight(kg), height: cm == null ? null : prof(cm), days });

const E = {
  E1: [input("male", 30, 75, 175, "lose", seven({ active: 400 })), { maintenance: 2040, adjustment: -200, floorRaise: 0, credit: 100, goal: 1940 }],
  E2: [input("female", 35, 60, 160, "maintain", seven({ steps: 8000 })), { maintenance: 1520, adjustment: 0, floorRaise: 0, credit: 80, goal: 1600 }],
  E3: [input("female", 70, 45, 150, "lose", seven({ steps: 2000 })), { maintenance: 1050, adjustment: -110, floorRaise: 260, credit: 10, goal: 1210 }],
  E4: [input("male", 25, 90, 185, "gain", seven({ active: 1200 })), { maintenance: 2320, adjustment: 230, floorRaise: 0, credit: 500, goal: 3050 }],
  E5: [input("male", 30, 75, 175, "lose", [{ active: 600 }, {}, {}, { active: 600 }, {}, {}, {}]), { maintenance: 2040, adjustment: -200, floorRaise: 0, credit: 0, goal: 1840 }],
  E6: [input("male", 30, 75, 175, "lose", [{ active: 500 }, { active: 300, steps: 12000 }, { steps: 9000 }, { steps: 6000 }, {}, {}, { active: 0 }]),
    { maintenance: 2040, adjustment: -200, floorRaise: 0, credit: 70, goal: 1910 }],
  E7: [input("male", 30, 75, 175, null, [], prof), { maintenance: 2040, adjustment: 0, floorRaise: 0, credit: 0, goal: 2040 }],
  E8: [input("female", 40, 70, 165, "lose"), { maintenance: 1640, adjustment: -160, floorRaise: 0, credit: 0, goal: 1480 }],
  E9: [input("male", 60, 55, 160, "lose", seven({ active: 300 })), { maintenance: 1510, adjustment: -150, floorRaise: 140, credit: 80, goal: 1580 }],
  E10: [input("male", 30, 75, 175, "maintain", seven({ active: 1200 })), { maintenance: 2040, adjustment: 0, floorRaise: 0, credit: 500, goal: 2540 }],
  E11: [input("female", 28, 55, 162, "gain", [{ active: 700 }, {}, { active: 500 }, {}, { active: 650 }, {}, { active: 550 }]),
    { maintenance: 1510, adjustment: 150, floorRaise: 0, credit: 300, goal: 1960 }],
  E12: [input("male", 30, 75, 175, null, seven({ active: 400 })), { maintenance: 2040, adjustment: 0, floorRaise: 0, credit: 200, goal: 2240 }],
};
const ok = i => { const r = G.calorieGoal(i); assert.equal(r.ok, true, JSON.stringify(r)); return r; };
const allText = r => r.lines.flatMap(l => [`${l.label} ${l.text}`, ...(l.sub || [])]).concat(r.from || [], r.stale || []);

for (const [id, [i, want]] of Object.entries(E)) {
  test(`CG-01..CG-08 ${id} worked example gives ${want.goal}`, () => {
    const r = ok(i);
    for (const k of Object.keys(want)) assert.equal(r[k], want[k], `${id} ${k}`);
    assert.equal(r.goal % 10, 0);
  });
  test(`CG-14 ${id} breakdown lines add up exactly to the goal`, () => {
    const r = ok(i);
    assert.equal(r.lines.reduce((s, l) => s + l.kcal, 0), r.goal);
    const t = allText(r).join(" ").toLowerCase();
    for (const bad of ["earned", "burn it off", "cheat", "reward"]) assert.ok(!t.includes(bad), bad);
  });
}

test("CG-03 round10 halves up and the spec examples", () => {
  assert.equal(G.round10(2035), 2040);
  assert.equal(G.round10(2034.9), 2030);
  assert.equal(G.round10(2025), 2030);
  assert.equal(G.round10(5), 10);
  assert.equal(G.round10(4.9999), 0);
  assert.equal(G.round10(7.5), 10);
  assert.equal(G.round10(2038.5), 2040);
  assert.equal(G.round10(1516.8), 1520);
  assert.equal(G.round10(1644.3), 1640);
  assert.equal(G.round10(73.4375), 70);
});

test("CG-02 M4 newer of Health Connect and Profile wins", () => {
  assert.deepEqual(G.pickMeasurement("weight", [{ value: 72, date: "2026-12-10" }], { value: 75, date: "2026-12-15" }), { value: 75, date: "2026-12-15", source: "profile" });
  assert.deepEqual(G.pickMeasurement("weight", [{ value: 72, date: "2026-12-10" }], { value: 75, date: "2026-12-05" }), { value: 72, date: "2026-12-10", source: "health" });
});

test("CG-02 M5 out-of-range newest record falls back to the older one", () => {
  assert.deepEqual(G.pickMeasurement("weight", [{ value: 400, date: "2026-12-15" }, { value: 74, date: "2026-12-10" }], null), { value: 74, date: "2026-12-10", source: "health" });
});

test("CG-02 range bounds: 30 and 250 kg, 120 and 230 cm used; just outside skipped", () => {
  for (const v of [30, 250]) assert.equal(G.pickMeasurement("weight", [{ value: v, date: "2026-12-10" }], null).value, v);
  for (const v of [120, 230]) assert.equal(G.pickMeasurement("height", [], { value: v, date: "2026-12-10" }).value, v);
  assert.equal(G.pickMeasurement("weight", [{ value: 29.9, date: "2026-12-15" }], { value: 250.1, date: "2026-12-10" }), null);
  assert.equal(G.pickMeasurement("height", [{ value: 119.9, date: "2026-12-15" }], { value: 230.1, date: "2026-12-10" }), null);
  assert.deepEqual(G.pickMeasurement("weight", [{ value: 29.9, date: "2026-12-15" }], { value: 70, date: "2026-12-05" }).source, "profile");
  assert.deepEqual(G.pickMeasurement("height", [{ value: 175, date: "2026-12-05" }], { value: 230.1, date: "2026-12-15" }).source, "health");
});

test("CG-02 newest Health Connect record is used whatever the list order", () => {
  assert.equal(G.pickMeasurement("weight", [{ value: 70, date: "2026-12-05" }, { value: 71, date: "2026-12-15" }, { value: 72, date: "2026-12-10" }], null).value, 71);
});

test("CG-02 M3 no weight anywhere gives no goal", () => {
  assert.equal(G.pickMeasurement("weight", [], null), null);
  const r = G.calorieGoal({ ...E.E1[0], weight: null });
  assert.equal(r.ok, false);
  assert.deepEqual(r.missing, ["weight"]);
  assert.deepEqual(r.rows.map(x => x.label), ["Add your weight"]);
});

test("CG-06 one source per day: active wins over steps, zero is no data", () => {
  const r = ok(input("male", 30, 75, 175, "lose", seven({ active: 200, steps: 20000 })));
  assert.equal(r.credit, 50);
  assert.equal(r.activity.kind, "active");
  const z = ok(input("male", 30, 75, 175, "lose", [{ active: 0, steps: 12000 }, { active: 0, steps: 12000 }, { active: 0, steps: 0 }, { steps: 0 }, {}, {}, {}]));
  assert.equal(z.activity.daysWithData, 2);
  assert.equal(z.credit, 0);
});

test("CG-06 steps convert with the chosen weight (90 kg, 10,000 steps -> 300; maintain 150, lose 75 -> 80)", () => {
  assert.equal(ok(input("male", 30, 90, 175, "maintain", seven({ steps: 10000 }))).credit, 150);
  assert.equal(ok(input("male", 30, 90, 175, "lose", seven({ steps: 10000 }))).credit, 80);
});

test("CG-07 exactly 3 days give a credit, exactly 2 do not", () => {
  const three = ok(input("male", 30, 75, 175, "lose", [{ active: 400 }, {}, { active: 400 }, {}, {}, {}, { active: 400 }]));
  assert.equal(three.credit, 100);
  assert.equal(three.activity.daysWithData, 3);
  const two = ok(input("male", 30, 75, 175, "lose", [{ active: 900 }, { active: 900 }, {}, {}, {}, {}, {}]));
  assert.equal(two.credit, 0);
  assert.equal(two.goal, 1840);
});

test("CG-07 lose cap: average 1000 gives 250, 1020 capped at 250, 980 rounds to 250, 960 gives 240", () => {
  const c = a => ok(input("male", 30, 75, 175, "lose", seven({ active: a })));
  assert.equal(c(1000).credit, 250);
  assert.equal(c(1020).credit, 250);
  assert.equal(c(1020).activity.capped, true);
  assert.equal(c(980).credit, 250);
  assert.equal(c(960).credit, 240);
  assert.equal(c(960).activity.capped, false);
});

const credit = (goal, a) => ok(input("male", 30, 75, 175, goal, seven({ active: a })));

for (const goal of ["maintain", "gain", null]) {
  test(`CG-07 ${goal ?? "goal not set"} cap points: 960, 990, 1020 give 480, 500, 500`, () => {
    assert.equal(credit(goal, 960).credit, 480);
    assert.equal(credit(goal, 960).activity.capped, false);
    assert.equal(credit(goal, 990).credit, 500);
    assert.equal(credit(goal, 1020).credit, 500);
    assert.equal(credit(goal, 1020).activity.capped, true);
    assert.equal(credit(goal, 980).credit, 490);
    assert.equal(credit(goal, 5000).credit, 500);
  });
}

test("CG-07 too few days give 0 for every goal", () => {
  for (const goal of ["lose", "maintain", "gain", null])
    assert.equal(ok(input("male", 30, 75, 175, goal, [{ active: 600 }, {}, {}, { active: 600 }, {}, {}, {}])).credit, 0, String(goal));
});

test("CG-07 CG-09 changing only the goal changes the share and the cap at once", () => {
  assert.deepEqual(["lose", "maintain", "gain"].map(g => credit(g, 400).credit), [100, 200, 200]);
  assert.deepEqual(["lose", "maintain", "gain"].map(g => credit(g, 400).goal), [1940, 2240, 2440]);
  assert.deepEqual(["lose", "maintain", "gain"].map(g => credit(g, 1200).credit), [250, 500, 500]);
});

test("CG-07 E1 and E12 differ only in the goal: +100 against +200", () => {
  assert.equal(ok(E.E1[0]).credit, 100);
  assert.equal(ok(E.E12[0]).credit, 200);
});

test("CG-07 E11 summary: 4 days, mean 600, not capped", () => {
  const a = ok(E.E11[0]).activity;
  assert.equal(a.daysWithData, 4);
  assert.equal(a.capped, false);
});

test("CG-07 only 7 days count: an eighth entry is ignored", () => {
  const r = ok(input("male", 30, 75, 175, "lose", [...seven({ active: 400 }), { active: 4000 }]));
  assert.equal(r.credit, 100);
});

test("CG-07 activityCredit directly: fewer than 3 days is not enough; share and cap follow the goal key", () => {
  const a = G.activityCredit([{ active: 400 }, { active: 400 }], 75);
  assert.equal(a.credit, 0);
  assert.equal(a.enough, false);
  const three = [{ active: 400 }, { active: 400 }, { active: 400 }];
  assert.equal(G.activityCredit(three, 75, "lose").credit, 100);
  assert.equal(G.activityCredit(three, 75, "maintain").credit, 200);
  assert.equal(G.activityCredit(three, 75, "gain").credit, 200);
  assert.equal(G.activityCredit(three, 75).credit, 200);
  const heavy = seven({ active: 1200 });
  assert.equal(G.activityCredit(heavy, 75, "lose").credit, 250);
  assert.equal(G.activityCredit(heavy, 75, "gain").credit, 500);
  assert.equal(G.activityCredit(heavy, 75).credit, 500);
});

test("CG-05 floor applies to maintain and gain too; planned exactly at the floor is not raised", () => {
  const g = ok(input("female", 100, 30, 120, "gain"));
  assert.equal(g.maintenance, 470);
  assert.equal(g.adjustment, 50);
  assert.equal(g.floorRaise, 680);
  assert.equal(g.goal, 1200);
  const atFloor = ok(input("male", 51, 50, 160, "maintain"));
  assert.equal(atFloor.maintenance, 1500);
  assert.equal(atFloor.floorRaise, 0);
  assert.ok(!allText(atFloor).some(t => t.includes("Raised to")));
});

test("CG-01 goal unset counts as maintain with the unset wording", () => {
  const r = ok({ ...E.E1[0], goal: null });
  assert.equal(r.adjustment, 0);
  assert.equal(r.goal, 2240); // E12: 2,040 maintenance + 200 (maintain share 50% of 400)
  assert.equal(r.credit, 200);
  assert.ok(allText(r).some(t => t.includes("Goal not set, so maintaining")), allText(r).join(" | "));
});

test("CG-10 M1 sex not set; unknown sex is never guessed", () => {
  for (const sex of [null, "", "other"]) {
    const r = G.calorieGoal({ ...E.E1[0], sex });
    assert.equal(r.ok, false, String(sex));
    assert.deepEqual(r.rows.map(x => x.label), ["Add your sex"]);
  }
});

test("CG-10 M2 birth year not set", () => {
  const r = G.calorieGoal({ ...E.E1[0], birthYear: null });
  assert.equal(r.ok, false);
  assert.deepEqual(r.rows.map(x => x.label), ["Add your birth year"]);
});

test("CG-10 everything missing lists four rows in order", () => {
  const r = G.calorieGoal({ today: T, birthYear: null, sex: "", goal: "", weight: null, height: null, days: [] });
  assert.deepEqual(r.rows.map(x => x.label), ["Add your birth year", "Add your sex", "Add your weight", "Add your height"]);
});

test("CG-10 M7 age 17 and above 100 give no goal with their messages; 18 and 100 work", () => {
  assert.equal(G.calorieGoal({ ...E.E1[0], birthYear: yearFor(17) }).ageIssue, "Automatic goals are for adults 18 and over.");
  assert.equal(G.calorieGoal({ ...E.E1[0], birthYear: yearFor(101) }).ageIssue, "Check your birth year in Personal information.");
  assert.equal(G.calorieGoal({ ...E.E1[0], birthYear: 1900 }).ageIssue, "Check your birth year in Personal information.");
  assert.equal(ok({ ...E.E1[0], birthYear: yearFor(18) }).age, 18);
  assert.equal(ok({ ...E.E1[0], birthYear: yearFor(100) }).age, 100);
});

test("CG-14 breakdown wording: needs, goal, floor, activity sub-lines and From line", () => {
  const e1 = allText(ok(E.E1[0]));
  assert.ok(e1.some(t => t.includes("Everyday needs") && t.includes("2,040 kcal")), e1.join(" | "));
  assert.ok(e1.some(t => t.includes("Goal: lose weight") && t.includes("200 kcal")));
  assert.ok(e1.includes("A quarter of your 400 kcal daily average of active calories over 7 of the last 7 days"));
  assert.ok(e1.includes("From: 30 years, male, 75.0 kg (Health Connect, 18 Dec), 175 cm (Profile)"), e1.join(" | "));
  assert.ok(allText(ok(E.E3[0])).some(t => t.includes("Raised to the 1,200 kcal minimum") && t.includes("+260")));
  assert.ok(allText(ok(E.E9[0])).some(t => t.includes("Raised to the 1,500 kcal minimum") && t.includes("+140")));
  assert.ok(allText(ok(E.E4[0])).some(t => t.includes("Goal: gain weight") && t.includes("+230")));
  assert.ok(allText(ok(E.E2[0])).some(t => t.includes("Goal: maintain weight") && t.includes("0 kcal")));
  assert.ok(allText(ok(E.E2[0])).some(t => t.includes("of steps, as calories")));
  assert.ok(allText(ok(E.E6[0])).some(t => t.includes("from active calories and steps")));
  assert.ok(allText(ok(E.E4[0])).includes("Capped at 500 kcal"), allText(ok(E.E4[0])).join(" | "));
  assert.ok(!allText(ok(E.E4[0])).includes("Capped at 250 kcal"));
  assert.ok(allText(ok(E.E5[0])).includes("Not enough activity data in the last 7 days (2 of 7 days)"));
  assert.ok(!allText(ok(E.E8[0])).some(t => t.includes("Raised to")));
});

test("CG-14 sub-line names the share: A quarter for lose, Half for maintain, gain and unset", () => {
  const e1 = allText(ok(E.E1[0]));
  assert.ok(!e1.some(t => t.includes("Half of your")));
  const e12 = allText(ok(E.E12[0]));
  assert.ok(e12.includes("Half of your 400 kcal daily average of active calories over 7 of the last 7 days"), e12.join(" | "));
  assert.ok(!e12.some(t => t.includes("A quarter")));
  const e2 = allText(ok(E.E2[0]));
  assert.ok(e2.some(t => t.startsWith("Half of your 160 kcal daily average") && t.includes("of steps, as calories")), e2.join(" | "));
  const e11 = allText(ok(E.E11[0]));
  assert.ok(e11.includes("Half of your 600 kcal daily average of active calories over 4 of the last 7 days"), e11.join(" | "));
  assert.ok(allText(ok(E.E6[0])).some(t => t.startsWith("A quarter of your") && t.includes("from active calories and steps")));
});

test("CG-14 cap sub-line: 250 for lose, 500 for maintain and gain, none below the cap", () => {
  assert.ok(allText(ok(E.E10[0])).includes("Capped at 500 kcal"));
  const loseCapped = allText(credit("lose", 1200));
  assert.ok(loseCapped.includes("Capped at 250 kcal"), loseCapped.join(" | "));
  assert.ok(!loseCapped.includes("Capped at 500 kcal"));
  assert.ok(!allText(ok(E.E11[0])).some(t => t.includes("Capped at")));
  assert.ok(!allText(ok(E.E12[0])).some(t => t.includes("Capped at")));
  assert.ok(ok(E.E4[0]).lines.some(l => l.kcal === 500 && `${l.label} ${l.text}`.includes("+500")));
});

test("CG-14 spoken text says minus and plus", () => {
  const lines = ok(E.E1[0]).lines;
  assert.ok(lines.find(l => l.kcal === -200).spoken.includes("minus"));
  assert.ok(lines.find(l => l.kcal === 100).spoken.includes("plus"));
});

test("CG-14 stale weight line only when more than 30 days old", () => {
  const stale = d => ok({ ...E.E1[0], weight: hc(75, d) }).stale;
  assert.equal(stale("2026-11-20"), "Weighed more than a month ago. A newer weight gives a better estimate.");
  assert.ok(!stale("2026-11-21"));
  assert.ok(!stale("2026-12-18"));
  assert.ok(ok({ ...E.E1[0], weight: prof(75, "2026-10-01") }).stale);
});

test("CG-15 estimate wording matches the spec", () => {
  assert.equal(G.ESTIMATE, "An estimate from a standard formula and your recent activity. It is not medical or dietary advice. If you are pregnant or breastfeeding, have a medical condition, or are on a supervised diet, use a Fixed goal agreed with your doctor or dietitian.");
});

test("CG-12 mode defaults: a calorie target means Fixed, none means Automatic, a stored mode is kept", () => {
  assert.equal(G.calorieMode({ calories: 2000 }), "fixed");
  assert.equal(G.calorieMode({ calories: "" }), "automatic");
  assert.equal(G.calorieMode({}), "automatic");
  assert.equal(G.calorieMode({ calorieMode: "automatic", calories: 2000 }), "automatic");
  assert.equal(G.calorieMode({ calorieMode: "fixed", calories: "" }), "fixed");
});

test("CG-16a Personal information weight and height validation", () => {
  for (const ok_ of [["weight", "30"], ["weight", "250"], ["weight", "75.5"], ["height", "120"], ["height", "230"], ["height", "175.5"], ["weight", ""]])
    assert.equal(G.fieldReason(...ok_), "", ok_.join(" "));
  for (const bad of [["weight", "29.9"], ["weight", "250.1"], ["weight", "75.25"], ["height", "119.9"], ["height", "230.5"]])
    assert.ok(G.fieldReason(...bad), bad.join(" "));
});

test("CG-02 goalInputs: newer Profile weight beats an older Health Connect weight; no Health Connect still works", () => {
  const profile = { year: 1996, sex: "male", goal: "lose", weightKg: "80.0", weightSaved: T, heightCm: "175", heightSaved: "2026-12-01" };
  const i = G.goalInputs(profile, { weights: [{ value: 75, date: "2026-12-18" }], heights: [], days: [] }, T);
  assert.equal(i.weight.value, 80);
  assert.equal(i.weight.source, "profile");
  const none = G.goalInputs(profile, null, T);
  const r = ok(none);
  assert.equal(r.credit, 0);
  // 80 kg male 30 175 cm: 800+1093.75-150+5 = 1748.75 * 1.2 = 2098.5 -> 2100; -210 = 1890.
  assert.equal(r.goal, 1890);
});

test("CG-22 preview fixtures E1, E3, E4, E5 match the spec table and M1 has no goal", () => {
  const want = { e1: 1940, e3: 1210, e4: 3050, e5: 1840 };
  for (const [id, goal] of Object.entries(want)) {
    const f = G.fixture(id, T);
    assert.ok(f, id);
    const r = G.calorieGoal(G.goalInputs(f.profile, f.health, T));
    assert.equal(r.goal, goal, id);
    assert.equal(r.lines.reduce((s, l) => s + l.kcal, 0), goal, id);
  }
  const m1 = G.fixture("m1", T);
  const r = G.calorieGoal(G.goalInputs(m1.profile, m1.health, T));
  assert.equal(r.ok, false);
  assert.deepEqual(r.rows.map(x => x.label), ["Add your sex"]);
});

// ---- Preview screens (CG-11, CG-13, CG-14, CG-15, CG-16, CG-16a, CG-17, CG-22), read from the rendered view tree ----
const V = require("./views.js");
const nodes = n => n ? [n, ...(n.children || []).flatMap(nodes), ...(n.footer || []).flatMap(nodes), ...(n.items || []).flatMap(nodes)] : [];
const strings = tree => nodes(tree).flatMap(n => Object.entries(n).filter(([k, v]) => typeof v === "string" && !["type", "id", "icon", "className", "style", "tone", "variant", "key", "input", "kind", "name", "mode", "fillKey", "unit"].includes(k)).map(([, v]) => v));
const withFixture = id => { const s = V.seed(); const f = G.fixture(id, s.date); Object.assign(s.profile, f.profile); s.calorieFixture = id; return s; };
const dashboard = (s, ui = {}) => V.page(s, { page: "dashboard", data: {}, fields: {}, ...ui });
const targets = (s, fields = {}, open = false) => V.page(s, { page: "profile", data: { section: "targets" }, fields,
  settingsDetails: open ? { calorieHow: true } : {} });

test("CG-16 Dashboard E1: target line, Auto button and its TalkBack label", () => {
  const d = dashboard(withFixture("e1"));
  assert.ok(strings(d).some(t => /^of 1,940 kcal/.test(t)), strings(d).join(" | "));
  const auto = nodes(d).find(n => n.label === "Auto");
  assert.ok(auto);
  assert.equal(auto.accessibleLabel, "Automatic calorie goal, 1,940 kilocalories. Show how it is worked out");
});

test("CG-16 the Auto sheet: title, breakdown, estimate wording and Change in Daily targets", () => {
  const o = V.overlay(withFixture("e1"), { modal: { id: "calorieGoal", data: {} } });
  const t = strings(o);
  assert.ok(t.includes("How today's goal is set"));
  for (const want of ["2,040 kcal", "\u2212200 kcal", "+100 kcal"]) assert.ok(t.includes(want), want);
  assert.ok(t.includes(G.ESTIMATE));
  assert.ok(t.includes("Change in Daily targets"));
});

test("CG-22 Dashboard fixtures E3, E4, E5 show the table's numbers", () => {
  for (const [id, goal] of [["e3", "1,210"], ["e4", "3,050"], ["e5", "1,840"]]) {
    const t = strings(dashboard(withFixture(id)));
    assert.ok(t.some(x => x.startsWith(`of ${goal} kcal`)), `${id}: ${t.join(" | ")}`);
  }
});

test("CG-14 CG-22 the E4 Auto sheet shows +500 kcal and Capped at 500 kcal", () => {
  const t = strings(V.overlay(withFixture("e4"), { modal: { id: "calorieGoal", data: {} } }));
  assert.ok(t.includes("+500 kcal"), t.join(" | "));
  assert.ok(t.some(x => x.includes("Capped at 500 kcal")), t.join(" | "));
  // Sub-lines may sit in an array or inside the spoken label, so look in all of the sheet's text.
  assert.ok(JSON.stringify(V.overlay(withFixture("e4"), { modal: { id: "calorieGoal", data: {} } })).includes("Half of your 1,200 kcal"), t.join(" | "));
});

test("CG-07 CG-09 manual 3a: E1 with the goal changed to Maintain shows 2,240 and Half", () => {
  const s = withFixture("e1");
  s.profile.goal = "maintain";
  assert.ok(strings(dashboard(s)).some(t => t.startsWith("of 2,240 kcal")), strings(dashboard(s)).join(" | "));
  const sheet = strings(V.overlay(s, { modal: { id: "calorieGoal", data: {} } }));
  assert.ok(sheet.includes("+200 kcal"));
  assert.ok(JSON.stringify(V.overlay(s, { modal: { id: "calorieGoal", data: {} } })).includes("Half of your 400 kcal"), sheet.join(" | "));
  assert.ok(!JSON.stringify(V.overlay(s, { modal: { id: "calorieGoal", data: {} } })).includes("A quarter of your"));
});

test("CG-10 CG-22 M1: Dashboard shows Add your details and Daily targets lists Add your sex", () => {
  const s = withFixture("m1");
  const d = dashboard(s);
  assert.ok(nodes(d).some(n => n.label === "Add your details"));
  assert.ok(!nodes(d).some(n => n.label === "Auto"));
  const rows = nodes(targets(s)).filter(n => /^Add your /.test(n.label || "")).map(n => n.label);
  assert.deepEqual(rows, ["Add your sex"]);
  assert.ok(!strings(targets(s)).includes("Today's goal"));
});

test("CG-11 CG-13 Daily targets in Automatic: mode control, summary card, collapsed working, no Calories field", () => {
  const t = targets(withFixture("e1"));
  const mode = nodes(t).find(n => n.type === "segmented" && n.label === "Calorie goal");
  assert.ok(mode);
  assert.deepEqual(mode.items.map(i => [i.label, i.active]), [["Automatic", true], ["Fixed", false]]);
  const s = strings(t);
  assert.ok(s.includes("Today's goal") && s.includes("1,940 kcal"));
  assert.ok(s.includes("Worked out from your profile and recent activity"));
  assert.ok(s.includes("An estimate, not medical advice."));
  const how = nodes(t).find(n => n.label === "How it is worked out");
  assert.ok(how && how.expanded === false && how.name === "info");
  assert.deepEqual(how.action, ["toggleSettingsDetail", "calorieHow"]);
  assert.ok(!s.includes(G.ESTIMATE) && !s.some(x => x.includes("2,040 kcal")), "collapsed on open");
  const open = strings(targets(withFixture("e1"), {}, true));
  assert.ok(open.includes(G.ESTIMATE) && open.some(x => x.startsWith("From: ")));
  assert.ok(!open.includes("An estimate, not medical advice."), "the short note hides while open");
  assert.ok(!nodes(t).some(n => n.label === "Calories per day"));
});

test("CG-13 the Today number follows unsaved draft edits", () => {
  const s = withFixture("e1");
  // 80 kg typed today: 2,098.5 -> 2,100, -210, +100 activity = 1,990.
  assert.ok(strings(targets(s, { weightKg: "80.0", weightSaved: s.date })).includes("1,990 kcal"));
});

test("CG-11 CG-12 the demo account with a calorie target is on Fixed with no Auto", () => {
  const s = V.seed();
  assert.equal(G.calorieMode(s.profile), "fixed");
  const d = dashboard(s);
  assert.ok(strings(d).some(t => t.startsWith("of 2,000 kcal")));
  assert.ok(!nodes(d).some(n => n.label === "Auto"));
  const t = targets(s);
  assert.ok(nodes(t).some(n => n.label === "Calories per day"));
  assert.ok(!strings(t).includes("Today's goal"));
});

test("CG-16 Last 7 days Daily values marks automatic targets", () => {
  const t = strings(dashboard(withFixture("e1"), { period: "Last 7 days", dailyValues: { kcal: true } }));
  assert.ok(t.some(x => x.endsWith("1,940 kcal target (automatic)")), t.join(" | "));
  const fixed = strings(dashboard(V.seed(), { period: "Last 7 days", dailyValues: { kcal: true } }));
  assert.ok(!fixed.some(x => x.includes("(automatic)")));
});

test("CG-16a Personal information has Weight and Height after Sex with the helper and validation", () => {
  const s = withFixture("e1");
  const p = V.page(s, { page: "profile", data: { section: "personal" }, fields: {} });
  const labels = nodes(p).map(n => n.label).filter(Boolean);
  const i = labels.indexOf("Sex");
  assert.ok(i >= 0);
  assert.deepEqual(labels.slice(i + 1, i + 3), ["Weight (kg)", "Height (cm)"]);
  assert.ok(strings(p).includes("Used for the automatic calorie goal when Health Connect has no newer reading. Stays on this phone."));
  const bad = V.page(s, { page: "profile", data: { section: "personal" }, fields: { heightCm: "231" } });
  assert.ok(nodes(bad).some(n => n.reason === "Enter a height between 120 and 230 cm, with at most one decimal."));
});

test("CG-16a the Profile overview summary does not show weight or height", () => {
  const s = withFixture("e3");
  const details = nodes(V.page(s, { page: "profile", data: {}, fields: {} })).filter(n => n.type === "link").map(n => n.detail || "");
  assert.ok(!details.some(d => /\bkg\b|\bcm\b/.test(d)), details.join(" | "));
});

test("CG-17 Health Connect unavailable: goal from Profile values with no activity credit", () => {
  const s = withFixture("e3");
  const g = V.automaticGoal(s, { mode: "health-unavailable" });
  assert.equal(g.ok, true);
  assert.equal(g.credit, 0);
  assert.equal(g.goal, 1200);
  assert.ok(strings(dashboard(s, { mode: "health-unavailable" })).some(t => t.startsWith("of 1,200 kcal")));
  // E1's weight only exists in Health Connect, so without it the goal asks for a weight.
  assert.deepEqual(V.automaticGoal(withFixture("e1"), { mode: "health-unavailable" }).missing, ["weight"]);
});
