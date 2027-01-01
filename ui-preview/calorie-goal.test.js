"use strict";
// 41 CG-01..CG-22: the preview's automatic calorie goal against the spec's worked examples and fixtures.
const test = require("node:test");
const assert = require("node:assert/strict");
const C = require("./calorie-goal.js");
const V = require("./views.js");

const TODAY = "2026-12-21";
const year = age => 2026 - age;
const own = value => ({ value, date: "2026-12-18", source: "profile" });
const every = day => Array.from({ length: 7 }, () => ({ ...day }));
const goal = inputs => C.calorieGoal({ today: TODAY, ...inputs });
const E1 = { sex: "male", birthYear: year(30), weight: own(75), height: own(175), goal: "lose" };
const examples = {
  E1: [{ ...E1, days: every({ active: 400 }) }, { maintenance: 2040, adjustment: -200, floorRaise: 0, credit: 200, goal: 2040 }],
  E2: [{ sex: "female", birthYear: year(35), weight: own(60), height: own(160), goal: "maintain", days: every({ steps: 8000 }) },
    { maintenance: 1520, adjustment: 0, floorRaise: 0, credit: 160, goal: 1680 }],
  E3: [{ sex: "female", birthYear: year(70), weight: own(45), height: own(150), goal: "lose", days: every({ steps: 2000 }) },
    { maintenance: 1050, adjustment: -110, floorRaise: 260, credit: 20, goal: 1220 }],
  E4: [{ sex: "male", birthYear: year(25), weight: own(90), height: own(185), goal: "gain", days: every({ active: 1200 }) },
    { maintenance: 2320, adjustment: 230, floorRaise: 0, credit: 1100, goal: 3650 }],
  E5: [{ ...E1, days: [{ active: 600 }, {}, {}, { active: 600 }, {}, {}, {}] }, { maintenance: 2040, adjustment: -200, floorRaise: 0, credit: 0, goal: 1840 }],
  E6: [{ ...E1, days: [{ active: 500 }, { active: 300, steps: 12000 }, { steps: 9000 }, { steps: 6000 }, {}, {}, { active: 0 }] },
    { maintenance: 2040, adjustment: -200, floorRaise: 0, credit: 150, goal: 1990 }],
  E7: [{ ...E1, goal: "", days: [] }, { maintenance: 2040, adjustment: 0, floorRaise: 0, credit: 0, goal: 2040 }],
  E8: [{ sex: "female", birthYear: year(40), weight: own(70), height: own(165), goal: "lose", days: [] },
    { maintenance: 1640, adjustment: -160, floorRaise: 0, credit: 0, goal: 1480 }],
  E9: [{ sex: "male", birthYear: year(60), weight: own(55), height: own(160), goal: "lose", days: every({ active: 300 }) },
    { maintenance: 1510, adjustment: -150, floorRaise: 140, credit: 150, goal: 1650 }],
  E10: [{ ...E1, goal: "maintain", days: every({ active: 1200 }) },
    { maintenance: 2040, adjustment: 0, floorRaise: 0, credit: 1000, goal: 3040 }],
  E11: [{ sex: "female", birthYear: year(28), weight: own(55), height: own(162), goal: "gain",
    days: [{ active: 700 }, { active: 500 }, { active: 650 }, { active: 550 }, {}, {}, {}] },
    { maintenance: 1510, adjustment: 150, floorRaise: 0, credit: 660, goal: 2320 }],
  E12: [{ ...E1, goal: null, days: every({ active: 400 }) },
    { maintenance: 2040, adjustment: 0, floorRaise: 0, credit: 400, goal: 2440 }]
};

test("CG-07 cap points for each goal", () => {
  const credit = (goal, active) => C.activityCredit(every({ active }), 75, goal).credit;
  assert.deepEqual([989, 990, 1020].map(a => credit("lose", a)), [490, 500, 500]);
  assert.deepEqual([994, 995, 1020].map(a => credit("maintain", a)), [990, 1000, 1000]);
  assert.deepEqual([995, 996, 1020].map(a => credit("gain", a)), [1090, 1100, 1100]);
  assert.equal(credit("gain", 950), 1050);
});

for (const [id, [inputs, expected]] of Object.entries(examples)) {
  test(`CG-03..CG-08 ${id} matches the worked example`, () => {
    const r = goal(inputs);
    assert.equal(r.ok, true);
    for (const [key, value] of Object.entries(expected)) assert.equal(r[key], value, key);
  });
}

test("CG-14 breakdown lines sum exactly to the goal for E1 to E12", () => {
  for (const [id, [inputs]] of Object.entries(examples)) {
    const r = goal(inputs);
    assert.equal(r.lines.reduce((total, line) => total + line.kcal, 0), r.goal, id);
    assert.ok(r.lines.every(line => Number.isInteger(line.kcal)), id);
  }
});

test("CG-03 round10 rounds halves up", () => {
  assert.equal(C.round10(2035), 2040);
  assert.equal(C.round10(2034.9), 2030);
  assert.equal(C.round10(7.5), 10);
  assert.equal(C.round10(2038.5), 2040);
});

test("CG-14 E1 wording, signs and the From line", () => {
  const r = goal({ ...E1, weight: { value: 75, date: "2026-12-18", source: "health" }, days: every({ active: 400 }) });
  assert.deepEqual(r.lines.map(l => l.label + " " + l.text), ["Everyday needs 2,040 kcal", "Goal: lose weight \u2212200 kcal", "Recent activity +200 kcal"]);
  assert.deepEqual(r.lines[2].sub, ["Half of your 400 kcal daily average of active calories over 7 of the last 7 days"]);
  assert.equal(r.from, "From: 30 years, male, 75.0 kg (Health Connect, 18 Dec), 175 cm (Profile)");
  assert.match(r.lines[1].spoken, /minus 200/);
  assert.match(r.lines[2].spoken, /plus 200/);
  assert.equal(r.stale, "");
});

test("CG-14 E3 floor line, E4 cap line, E5 too few days, E2 steps and E6 mixed wording", () => {
  assert.equal(goal(examples.E3[0]).lines[2].label + " " + goal(examples.E3[0]).lines[2].text, "Raised to the 1,200 kcal minimum +260 kcal");
  assert.deepEqual(goal(examples.E4[0]).lines.at(-1).sub.at(-1), "Capped at 1,100 kcal");
  assert.match(goal(examples.E4[0]).lines.at(-1).sub[0], /^110% of your 1,200 kcal/);
  assert.deepEqual(goal(examples.E5[0]).lines.at(-1).sub, ["Not enough activity data in the last 7 days (2 of 7 days)"]);
  assert.equal(goal(examples.E5[0]).lines.at(-1).text, "0 kcal");
  assert.match(goal(examples.E2[0]).lines.at(-1).sub[0], /of steps, as calories, over 7 of the last 7 days/);
  assert.match(goal(examples.E6[0]).lines.at(-1).sub[0], /from active calories and steps over 4 of the last 7 days/);
  assert.equal(goal(examples.E7[0]).lines[1].label, "Goal not set, so maintaining");
});

test("CG-14 a weight more than 30 days old adds the newer-weight line", () => {
  const r = goal({ ...E1, weight: { value: 75, date: "2026-11-15", source: "profile" } });
  assert.equal(r.stale, "Weighed more than a month ago. A newer weight gives a better estimate.");
});

test("CG-10 M1 M2 M3 missing inputs give no goal and one row each", () => {
  assert.deepEqual(goal({ ...E1, sex: "" }).rows.map(r => r.label), ["Add your sex"]);
  assert.deepEqual(goal({ ...E1, sex: "Other" }).rows.map(r => r.label), ["Add your sex"]);
  assert.deepEqual(goal({ ...E1, birthYear: "" }).rows.map(r => r.label), ["Add your birth year"]);
  assert.deepEqual(goal({ ...E1, weight: null }).rows.map(r => r.label), ["Add your weight"]);
  const none = goal({});
  assert.equal(none.ok, false);
  assert.deepEqual(none.rows.map(r => r.label), ["Add your birth year", "Add your sex", "Add your weight", "Add your height"]);
});

test("CG-10 M7 age outside 18 to 100", () => {
  assert.equal(goal({ ...E1, birthYear: year(17) }).ageIssue, "Automatic goals are for adults 18 and over.");
  assert.equal(goal({ ...E1, birthYear: 1900 }).ageIssue, "Check your birth year in Personal information.");
  assert.equal(goal({ ...E1, birthYear: year(18) }).ok, true);
});

test("CG-02 M4 M5 the newer source wins and out-of-range records are skipped", () => {
  const hc = [{ value: 72.0, date: "2026-12-10" }];
  assert.equal(C.pickMeasurement("weight", hc, { value: "75.0", date: "2026-12-15" }).value, 75.0);
  assert.equal(C.pickMeasurement("weight", hc, { value: "75.0", date: "2026-12-05" }).value, 72.0);
  const m5 = C.pickMeasurement("weight", [{ value: 400, date: "2026-12-20" }, { value: 74.0, date: "2026-12-01" }], null);
  assert.deepEqual([m5.value, m5.source], [74.0, "health"]);
  assert.equal(C.pickMeasurement("height", [{ value: 119, date: "2026-12-01" }], { value: "", date: "" }), null);
});

test("CG-06 one source per day; zero counts as no data", () => {
  assert.deepEqual(C.dayValue({ active: 300, steps: 12000 }, 75), { value: 300, kind: "active" });
  assert.deepEqual(C.dayValue({ active: 0, steps: 9000 }, 75), { value: 225, kind: "steps" });
  assert.equal(C.dayValue({ active: 0, steps: 0 }, 75), null);
});

test("CG-16a weight and height field validation", () => {
  assert.equal(C.fieldReason("weight", ""), "");
  assert.equal(C.fieldReason("weight", "75.5"), "");
  assert.equal(C.fieldReason("weight", "75,5"), "");
  assert.match(C.fieldReason("weight", "75.55"), /weight between 30 and 250 kg/);
  assert.match(C.fieldReason("weight", "29.9"), /weight/);
  assert.equal(C.fieldReason("height", "172.5"), "");
  assert.match(C.fieldReason("height", "231"), /height between 120 and 230 cm/);
  assert.match(V.profileBlockReason({ weightKg: "300" }), /weight/);
});

test("CG-12 a profile without a mode is Fixed with a calorie target, otherwise Automatic", () => {
  assert.equal(C.calorieMode({ calories: 2000 }), "fixed");
  assert.equal(C.calorieMode({ calories: "" }), "automatic");
  assert.equal(C.calorieMode({ calories: 2000, calorieMode: "automatic", proteinMode: "automatic" }), "automatic");
  assert.equal(V.seed().profile.calorieMode, "fixed");
});

// CG-22: the preview fixtures, through the same views the browser draws.
const nodes = n => n ? [n, ...(n.children || []).flatMap(nodes)] : [];
const texts = screen => nodes({ children: [...screen.children, ...(screen.preBody || [])] }).flatMap(n => [n.label, n.text, n.amount, n.title, ...(n.sub || [])]).filter(Boolean);
const withFixture = id => {
  const s = V.seed();
  const f = C.fixture(id, V.today);
  s.calorieFixture = id;
  s.profile = { ...s.profile, ...f.profile };
  return s;
};
const dashboard = (s, ui = {}) => V.page(s, { page: "dashboard", period: "Today", data: {}, mode: "working", fields: {}, ...ui });
const targets = (s, fields = {}, open = false) => V.page(s, { page: "profile", fields, data: { section: "targets" }, mode: "working",
  settingsDetails: open ? { calorieHow: true } : {} });

for (const [id, expected] of [["e1", 2040], ["e3", 1220], ["e4", 3650], ["e5", 1840]]) {
  test(`CG-22 fixture ${id.toUpperCase()} shows ${expected} kcal on Daily targets and the Dashboard`, () => {
    const s = withFixture(id);
    assert.equal(V.automaticGoal(s, { mode: "working" }).goal, expected);
    assert.equal(C.fixture(id, V.today).goal, expected);
    const page = texts(targets(s));
    assert.ok(page.includes(V.number(expected) + " kcal"), page.join(" | "));
    assert.ok(page.includes("Today's goal"));
    assert.ok(page.includes(C.ESTIMATE) === false, "CG-13 the full wording waits behind the button");
    assert.ok(texts(targets(s, {}, true)).includes(C.ESTIMATE));
    const dash = nodes({ children: dashboard(s).children });
    assert.ok(!dash.some(n => n.label === "Auto"), "CG-16 no Auto button");
    assert.ok(dash.some(n => typeof n.text === "string" && n.text.startsWith("of " + V.number(expected) + " kcal")));
    assert.ok(nodes({ children: targets(s, {}, true).children }).filter(n => n.type === "calorieLine").length >= 3);
  });
}

test("CG-22 fixture E3 shows the floor line and E4 the cap, E5 too few days", () => {
  assert.ok(texts(targets(withFixture("e3"), {}, true)).includes("Raised to the 1,200 kcal minimum"));
  assert.ok(texts(targets(withFixture("e4"), {}, true)).includes("Capped at 1,100 kcal"));
  assert.ok(texts(targets(withFixture("e5"), {}, true)).includes("Not enough activity data in the last 7 days (2 of 7 days)"));
});

test("CG-22 CG-10 fixture M1 shows Add your sex on Daily targets and Add your details on the Dashboard", () => {
  const s = withFixture("m1");
  assert.equal(V.automaticGoal(s, { mode: "working" }).ok, false);
  const page = targets(s);
  const row = nodes({ children: page.children }).find(n => n.label === "Add your sex");
  assert.deepEqual(row.action, ["profileOpen", "personal"]);
  assert.ok(!texts(page).some(text => /^Today: |^Today's goal$/.test(text)));
  const dash = nodes({ children: dashboard(s).children });
  const details = dash.find(n => n.label === "Add your details");
  assert.deepEqual(details.action, ["go", "profile", { section: "targets", dashboard: true }]);
  assert.ok(!dash.some(n => n.label === "Set target" && /calories/.test(n.accessibleLabel || "")));
  assert.ok(!dash.some(n => n.label === "Auto" && /calorie/i.test(n.accessibleLabel || "")));
});

test("CG-11 CG-13 the mode control; Fixed keeps the calories field, Automatic follows the draft", () => {
  const s = V.seed();
  const fixed = nodes({ children: targets(s).children });
  const control = fixed.find(n => n.type === "segmented");
  assert.deepEqual(control.items.map(i => [i.label, i.active]), [["Automatic", false], ["Fixed", true]]);
  assert.deepEqual(control.items[0].action, ["profileTargetMode", "automatic"]);
  assert.ok(fixed.some(n => n.label === "Calories per day"));
  assert.ok(!fixed.some(n => n.className === "profile-pair" && n.children.some(c => c.label === "Calories per day")), "calories is full width");
  const draft = { calorieMode: "automatic", proteinMode: "automatic", year: String(year(30)), sex: "Male", goal: "Lose weight", weightKg: "75.0", heightCm: "175" };
  const auto = targets({ ...s, calorieFixture: "" }, draft);
  assert.ok(!nodes({ children: auto.children }).some(n => n.label === "Calories per day"));
  assert.ok(texts(auto).includes("Today's goal") && texts(auto).some(text => /^[\d,]+ kcal$/.test(text)));
  assert.equal(V.dirtyPage(s, { page: "profile", data: { section: "targets" }, fields: { calorieMode: "automatic", proteinMode: "automatic" } }), true);
});

test("CG-16a Personal information has optional Weight and Height after Sex, not in the summary", () => {
  const s = V.seed();
  const personal = V.page(s, { page: "profile", fields: { weightKg: "75.0", heightCm: "175" }, data: { section: "personal" }, mode: "working" });
  const labels = nodes({ children: personal.children }).map(n => n.label || n.text).filter(Boolean);
  assert.ok(labels.indexOf("Sex") < labels.indexOf("Weight (kg)") && labels.indexOf("Weight (kg)") < labels.indexOf("Height (cm)"));
  assert.ok(labels.includes("Used for automatic targets."));
  const overview = V.page(s, { page: "profile", fields: { weightKg: "75.0", heightCm: "175" }, data: {}, mode: "working" });
  const summary = nodes({ children: overview.children }).find(n => n.label === "Personal information").detail;
  assert.doesNotMatch(summary, /75|175|kg|cm/);
});

test("PR-17 CG-16 neither the summary nor Daily values says automatic (UC-35)", () => {
  const s = withFixture("e1");
  const overview = V.page(s, { page: "profile", fields: {}, data: {}, mode: "working" });
  assert.match(nodes({ children: overview.children }).find(n => n.label === "Daily targets").detail, /^2,040 kcal(?! \()/);
  const week = V.page(s, { page: "dashboard", period: "Last 7 days", weekDate: V.today, data: {}, mode: "working", fields: {}, dailyValues: { kcal: true } });
  const values = nodes({ children: week.children }).filter(n => n.type === "link" && /2,040 kcal target/.test(n.detail || ""));
  assert.equal(values.length, 7);
  assert.ok(values.every(n => n.detail.endsWith("2,040 kcal target")));
});

test("CG-09a HC-04 unavailable Health Connect gives the goal from Profile values and no credit", () => {
  const s = withFixture("e4");
  const r = V.automaticGoal(s, { mode: "health-unavailable" });
  assert.equal(r.ok, true);
  assert.equal(r.credit, 0);
  assert.equal(r.goal, 2550);
  // E1 takes its weight from Health Connect, so without it the weight is missing.
  assert.deepEqual(V.automaticGoal(withFixture("e1"), { mode: "health-unavailable" }).rows.map(x => x.label), ["Add your weight"]);
});

test("CG-29 a very low Fixed goal gets one line of care, below each floor only", () => {
  const note = "This is low for most adults. Check with a doctor or dietitian before eating this little.";
  for (const [sex, floor] of [["Female", 1200], ["", 1200], ["Other", 1200], ["Male", 1500]]) {
    assert.equal(C.lowFixedNote(String(floor - 1), sex), note, sex);
    assert.equal(C.lowFixedNote(String(floor), sex), "", sex);
    assert.equal(C.lowFixedNote(String(floor + 1), sex), "", sex);
    assert.equal(C.lowFixedNote("500", sex), note, sex);
  }
  // Outside the field's own range its error shows instead, and an empty field says nothing.
  for (const typed of ["499", "", "abc", null, "12.5"]) assert.equal(C.lowFixedNote(typed, "Male"), "");
  // Save stays on.
  assert.equal(V.profileBlockReason({ calories: "600", calorieMode: "fixed", proteinMode: "fixed" }) || "", "");
});
