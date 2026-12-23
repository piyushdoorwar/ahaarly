"use strict";
// Spec 44: the automatic daily protein target, the same calculation as core/goal/ProteinGoal.kt.
const PreviewProteinGoal = (() => {
  const CG = typeof module === "object" ? require("./calorie-goal.js") : PreviewCalorieGoal;
  const STRENGTH = { none: "None", one: "1 day a week", two_plus: "2 or more days a week" };
  const HELPER = "Exercises that work your muscles against weight or resistance, such as weights, bands or push-ups. Used for the automatic protein target.";
  const ESTIMATE = "An estimate from your weight, height, age, goal and training. It is not medical or dietary advice. If you have kidney disease, are pregnant or breastfeeding, have another medical condition or are on a supervised diet, use a Fixed target agreed with your doctor or dietitian.";
  const SHORT_NOTE = "An estimate. With kidney disease or in pregnancy, use Fixed.";
  const RATES = { sedentary: { maintain: 1.0, lose: 1.2, gain: 1.2 }, active: { maintain: 1.2, lose: 1.4, gain: 1.4 },
    strength: { maintain: 1.4, lose: 1.6, gain: 1.6 } };
  const UPPER = { maintain: 1.6, lose: 2.4, gain: 2.2 };
  // PT-08: nearest 5 g, halves up; the epsilon undoes binary error on exact halves (87.5).
  const round5 = value => Math.floor(value / 5 + 0.5 + 1e-9) * 5;
  const one = value => value.toFixed(1);
  const cm = value => String(Math.round(value * 10) / 10);

  // PT-12: protein has no mode of its own.
  const mode = profile => CG.calorieMode(profile);

  // PT-02..PT-09 and PT-15. `inputs` is CalorieGoal.goalInputs; sex is not read.
  function target(inputs, strength) {
    const { today, weight, height } = inputs;
    const birth = Number(inputs.birthYear);
    const age = birth ? Number(today.slice(0, 4)) - birth : null;
    const ageIssue = age == null ? "" : age < 18 ? "Automatic targets are for adults 18 and over."
      : age > 100 ? "Check your birth year in Personal information." : "";
    const rows = [age == null && "Add your birth year", !weight && "Add your weight", !height && "Add your height"].filter(Boolean);
    if (rows.length || ageIssue) return { ok: false, rows, ageIssue };
    const goal = CG.normaliseGoal(inputs.goal), goalKey = goal || "maintain";
    const answer = STRENGTH[strength] ? strength : "";
    const window = (inputs.days || []).slice(-7);
    const values = window.map(day => CG.dayValue(day, weight.value)).filter(Boolean);
    const average = values.length ? values.reduce((sum, v) => sum + v.value, 0) / values.length : 0;
    const active = values.length >= 3 && average >= 300 - 1e-9;
    const column = answer === "two_plus" ? "strength" : answer === "one" || active ? "active" : "sedentary";
    const table = RATES[column][goalKey];
    const rate = age >= 65 ? Math.max(table, 1.2) : table;
    const used = Math.min(weight.value, 25 * (height.value / 100) ** 2);
    const grams = round5(rate * used);
    const upper = column === "strength" ? round5(UPPER[goalKey] * used) : null;
    const why = column === "strength" ? "strength training 2 or more days" : answer === "one" ? "strength training 1 day"
      : column === "active" ? "active" : "mostly sitting";
    const doing = { lose: "losing weight", gain: "gaining weight", maintain: "maintaining weight" }[goal] || "goal not set, so maintaining";
    const range = upper ? "Range " + grams + " to " + upper + " g" : "";
    const lines = [
      { text: "Weight used " + one(used) + " kg", label: "Weight used", amount: one(used) + " kg", sub: used < weight.value
        ? ["Your weight is " + one(weight.value) + " kg. For " + cm(height.value) + " cm, protein is worked out on " + one(used) + " kg."] : [] },
      { text: one(rate) + " g for each kg: " + why + ", " + doing, label: "Protein for each kg", amount: one(rate) + " g",
        note: (why + ", " + doing).replace(/^./, c => c.toUpperCase()) },
      rate > table && { text: "At least 1.2 g for each kg from age 65", label: "Minimum from age 65", amount: "1.2 g" },
      answer !== "one" && answer !== "two_plus" && (values.length < 3
        ? { text: "Not enough activity data in the last 7 days (" + values.length + " of 7 days), so counted as not active.",
          label: "Recent activity", amount: "Not active", note: "Not enough data in the last 7 days (" + values.length + " of 7 days)." }
        : { text: "Recent activity: " + Math.floor(average) + " kcal a day on average. 300 or more counts as active.",
          label: "Recent activity", amount: Math.floor(average) + " kcal a day", note: "300 or more counts as active." }),
      { text: "Today's target " + grams + " g (rounded to 5 g)", label: "Today's target", amount: grams + " g", note: "Rounded to 5 g" },
      range && { text: range + ". The target is the low end; more, up to the top, is also reasonable with strength training.",
        label: "Range", amount: grams + " to " + upper + " g", note: "The target is the low end; more, up to the top, is also reasonable with strength training." }
    ].filter(Boolean).map(line => ({ sub: [], ...line, spoken: line.text.replace(/(\d) g\b/g, "$1 grams") }));
    const source = choice => choice.source === "health"
      ? "Health Connect, " + new Date(choice.date + "T12:00:00Z").toLocaleDateString("en-GB", { day: "numeric", month: "short", timeZone: "UTC" }) : "Profile";
    const from = "From: " + age + " years, " + one(weight.value) + " kg (" + source(weight) + "), " + cm(height.value) + " cm (" + source(height) + ")";
    const stale = weight.date && Math.round((Date.parse(today) - Date.parse(weight.date)) / 86400000) > 30
      ? "Weighed more than a month ago. A newer weight gives a better estimate." : "";
    return { ok: true, grams, upper, range, column, lines, from, stale };
  }

  // PT-22: invented fixtures with the spec table's numbers.
  const FIXTURES = {
    p1: { label: "P1: gain, strength 2+ days", goal: "Gain weight", strength: "two_plus", age: 30, kg: "75.0", cm: "175", days: [] },
    p2: { label: "P2: weight capped", goal: "Maintain weight", strength: "none", age: 40, kg: "90.0", cm: "160", days: [] },
    p6: { label: "P6: too few days of activity", goal: "Lose weight", strength: "none", age: 30, kg: "75.0", cm: "175", days: [{ active: 600 }, {}, {}, { active: 600 }, {}, {}, {}] },
    p12: { label: "P12: age 70", goal: "Maintain weight", strength: "none", age: 70, kg: "55.0", cm: "155", days: [] },
    height: { label: "Missing height", goal: "Lose weight", strength: "", age: 30, kg: "75.0", cm: "", days: [] }
  };
  function fixture(id, today) {
    const f = FIXTURES[id];
    return f ? { id, days: f.days, profile: { year: Number(today.slice(0, 4)) - f.age, goal: f.goal, strength: f.strength,
      weightKg: f.kg, weightSaved: today, heightCm: f.cm, heightSaved: f.cm ? today : "", proteinMode: "automatic", calorieMode: "automatic" } } : null;
  }

  return { target, mode, round5, fixture, STRENGTH, HELPER, ESTIMATE, SHORT_NOTE };
})();
if (typeof module === "object") module.exports = PreviewProteinGoal;
