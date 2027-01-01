"use strict";
// Tester's black-box checks for the preview: DH-35b, CG-07, Terms section 6 (spec 41), DH-55/56,
// amount chips (CF-16, CF-22, MP-76) and MP-82. Invented foods, numbers worked out from the spec.
const test = require("node:test"), assert = require("node:assert/strict"), fs = require("node:fs"), path = require("node:path");
const V = require("./views.js"), G = require("./calorie-goal.js");

const food = (name, amount = 200, unit = "ml") => ({ name, amount, unit, date: "2027-01-01", time: "13:05" });
const added = (foods, options) => V.addMissingDrinks({ foods, drinks: [] }, options).drinks.map(d => d.amount);

test("DH-35b the preview uses the same rule as the app for the spec's lists", () => {
  for (const name of ["Orange juice", "Masala chai", "Buttermilk", "Nimbu pani", "Protein shake", "ORS", "Coconut water"])
    assert.deepEqual(added([food(name)]), [200], name);
  assert.deepEqual(added([food("Milk", 0.5, "L")]), [500]);
  assert.deepEqual(added([food("Apple juice", 100000)]), [100000]);
  for (const name of ["Olive oil", "Honey", "Maple syrup", "Tomato ketchup", "Mint chutney", "Vinegar", "Orange squash concentrate",
    "Coconut milk", "Tomato soup", "Beer", "Rum and coke", "Lemon juice", "Lime juice", "Rose water", "Condensed milk", "Milk powder",
    "Tea ice cream", "Watermelon", "Milkfish"])
    assert.deepEqual(added([food(name)]), [], name);
  for (const [amount, unit] of [[0, "ml"], [100001, "ml"], [1, "glass"], [200, "g"], [1, "cup"]])
    assert.deepEqual(added([food("Apple juice", amount, unit)]), [], `${amount} ${unit}`);
  for (const message of ["don't count it", "DONT COUNT it", "do not count it", "no hydration", "not in hydration", "don\u2019t count it"])
    assert.deepEqual(added([food("Apple juice")], { message }), [], message);
});

const seven = kcal => Array.from({ length: 7 }, () => ({ active: kcal }));
const credit = (goal, kcal) => G.calorieGoal({ today: "2027-01-02", birthYear: 1997, sex: "male", goal,
  weight: { value: 75, date: "2026-12-30", source: "health" }, height: { value: 175, date: "2026-12-01", source: "profile" }, days: seven(kcal) }).credit;

test("CG-07 shares, caps and the points where each cap is reached", () => {
  for (const [goal, average, want] of [["lose", 989, 490], ["lose", 990, 500], ["lose", 1020, 500], ["maintain", 994, 990], ["maintain", 995, 1000],
    [null, 995, 1000], [null, 1020, 1000], ["gain", 950, 1050], ["gain", 995, 1090], ["gain", 996, 1100], ["gain", 5000, 1100]])
    assert.equal(credit(goal, average), want, `${goal} ${average}`);
});

test("CG-07 Terms section 6 carries the wording approved in spec 41", () => {
  const html = fs.readFileSync(path.join(__dirname, "../site/terms/index.html"), "utf8");
  assert.ok(html.includes("Activity readings from phones and wearables can be inaccurate and often overstate what was burned. The automatic calorie goal adds a share of your recent average activity, up to a limit: half if your goal is to lose weight, all of it to maintain weight or with no goal set, and 110% to gain weight. A goal that relies on those readings can be too high or too low. You decide whether to use them."));
  assert.ok(!html.includes("only part of your recent activity is counted"));
  assert.ok(html.includes("Version: 1 January 2027"));
});

test("DH-55 DH-56 the 5% line and a zero day", () => {
  const one = (actual, target) => V.weeklyBalance([{ eaten: actual, target }]).headline;
  assert.equal(one(2100, 2001), "On track");
  assert.equal(one(2102, 2001), "101 over");
  assert.equal(one(0, 2000), "2,000 under");
});

test("CF-16 CF-22 MP-76 five amounts in decimals, no fraction signs", () => {
  assert.deepEqual([...V.planScales], [0.5, 0.75, 1, 1.5, 2]);
  assert.deepEqual(V.planScales.map(s => V.planScaleLabel(s)), ["0.5\u00d7", "0.75\u00d7", "1\u00d7", "1.5\u00d7", "2\u00d7"]);
});

const slots = ["breakfast", "lunch", "snack", "dinner"];
const plan = (kcal, protein) => ({ slots: Object.fromEntries(slots.map(s => [s, { title: "Test " + s,
  items: [{ name: "Test item", portion: "1 bowl", kcal: kcal / 4, p: protein / 4, c: 1, f: 1, fiber: 1 }] }])), chat: [] });
const passes = (kcal, protein) => { const c = V.planCheck(plan(kcal, protein), slots, [], { calories: 2000, protein: 90 }); return [c.kcal.passes, c.p.passes]; };

test("MP-82 both edges of both targets", () => {
  assert.deepEqual(passes(1900, 90), [true, true]);
  assert.deepEqual(passes(2100, 103), [true, true]);
  assert.deepEqual(passes(1899, 89), [false, false]);
  assert.deepEqual(passes(2101, 104), [false, false]);
});
