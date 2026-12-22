const test = require("node:test");
const assert = require("node:assert/strict");
const P = require("./protein-goal.js");

const today = "2026-12-22";
const days = (count, day) => Array.from({ length: count }, () => ({ ...day }));
const run = ({ goal = "", age = 30, kg = 75, cm = 175, activity = [], strength = "" }) => P.target({
  today, birthYear: 2026 - age, goal, weight: { value: kg, date: today, source: "profile" },
  height: { value: cm, date: today, source: "profile" }, days: activity }, strength);
const of = input => { const r = run(input); return [r.grams, r.upper]; };

test("PT-08 worked examples P1 to P16", () => {
  const cases = [
    [{ goal: "gain", strength: "two_plus" }, [120, 165]],
    [{ goal: "maintain", age: 40, kg: 90, cm: 160, strength: "none" }, [65, null]],
    [{ goal: "lose", kg: 90, cm: 160, strength: "two_plus" }, [100, 155]],
    [{ goal: "lose", kg: 90, cm: 160, strength: "none" }, [75, null]],
    [{ goal: "lose", strength: "none", activity: days(7, { active: 400 }) }, [105, null]],
    [{ goal: "lose", strength: "none", activity: days(2, { active: 600 }) }, [90, null]],
    [{ goal: "maintain", strength: "one" }, [90, null]],
    [{ goal: "maintain", strength: "none", activity: days(7, { active: 299 }) }, [75, null]],
    [{ goal: "maintain", strength: "none", activity: days(7, { active: 300 }) }, [90, null]],
    [{ goal: "maintain", strength: "none", activity: days(7, { steps: 12000 }) }, [90, null]],
    [{ goal: "maintain", strength: "none", activity: days(7, { steps: 11999 }) }, [75, null]],
    [{ goal: "maintain", age: 70, kg: 55, cm: 155, strength: "none" }, [65, null]],
    [{ goal: "maintain", age: 64, kg: 55, cm: 155, strength: "none" }, [55, null]],
    [{ goal: "maintain", kg: 62.5, cm: 170, strength: "two_plus" }, [90, 100]],
    [{ goal: "lose", kg: 80, cm: 180, strength: "two_plus" }, [130, 190]],
    [{}, [75, null]]
  ];
  cases.forEach(([input, expected], i) => assert.deepEqual(of(input), expected, "P" + (i + 1)));
});

test("PT-03 missing data and ages give no target", () => {
  assert.deepEqual(P.target({ today, days: [] }, "").rows, ["Add your birth year", "Add your weight", "Add your height"]);
  assert.equal(run({ age: 17 }).ageIssue, "Automatic targets are for adults 18 and over.");
  assert.equal(run({ age: 101 }).ageIssue, "Check your birth year in Personal information.");
});

test("PT-13 a set target is Fixed, none is Automatic", () => {
  assert.equal(P.mode({ protein: 90 }), "fixed");
  assert.equal(P.mode({ protein: "" }), "automatic");
});
