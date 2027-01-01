"use strict";
// MP-80..89 in the browser preview. Every food is invented.
const test = require("node:test"), assert = require("node:assert/strict"), V = require("./views.js");
const nodes = n => n ? [n, ...(n.children || []).flatMap(nodes)] : [];
const parts = screen => [...(screen.preBody || []), ...screen.children, ...(screen.footer || [])].flatMap(nodes);
const labels = screen => parts(screen).map(n => n.text || n.label).filter(Boolean);
const page = (state, ui = {}) => V.page(state, { page: "mealPlan", mode: "working", data: {}, fields: {}, ...ui });
const all = V.planSlotIds;
const item = (kcal, p) => ({ title: "Invented", items: [{ name: "Invented bowl", portion: "1 bowl", kcal, p, c: 1, f: 1, fiber: 1 }] });
const planOf = (kcal, p) => V.mergePlan({ slots: {}, chat: [] }, { breakfast: item(kcal - 1200, p - 60), lunch: item(500, 25), snack: item(200, 10), dinner: item(500, 25) });

test("MP-82 MP-86 the bands, and Fill the gap only for a complete short plan", () => {
  const targets = { calories: 2000, protein: 90 };
  const passes = (kcal, p) => { const c = V.planCheck(planOf(kcal, p), all, [], targets); return [c.kcal.passes, c.p.passes]; };
  assert.deepEqual([passes(1900, 90), passes(2100, 103), passes(1899, 89), passes(2101, 104)],
    [[true, true], [true, true], [false, false], [false, false]]);
  assert.deepEqual(V.planCalorieBand(1250, "Female"), [1200, 1350]);
  assert.deepEqual(V.planCalorieBand(1000, "Female"), [1200, 1300]);
  assert.deepEqual(V.planCalorieBand(2000, "", true), [1700, 2100]);
  assert.equal(V.planCanFill(planOf(1700, 90), all, [], targets), true);
  for (const [kcal, p] of [[2000, 90], [2300, 80], [1700, 120]]) assert.equal(V.planCanFill(planOf(kcal, p), all, [], targets), false);
  assert.equal(V.planCanFill(planOf(1700, 90), all, [], {}), false);
});

test("MP-80 MP-81 saying I skip a meal empties it, fills the day and offers the two buttons", () => {
  const plan = planOf(2000, 90), targets = { calories: 2000, protein: 90 };
  const turn = V.plannerTurn("I don't eat breakfast", all, { plan, targets, logged: {} });
  assert.deepEqual(turn.skipped, ["breakfast"]);
  const next = V.mergePlan(plan, turn.changes, V.today, turn.skipped);
  assert.deepEqual(V.planSkipped(next), ["breakfast"]);
  assert.equal(V.planCheck(next, all, ["breakfast"], targets).kcal.passes, true);
  assert.deepEqual(V.planSkipped(V.planUndo(next)), []);
  assert.equal(V.plannerTurn("I want to fast and skip dinner", all).skipped, undefined);
});

test("MP-81 the buttons, Just today, one planned meal and the profile", () => {
  const state = V.showcase(V.seed());
  assert.ok(["Just today", "Stop planning breakfast"].every(label => labels(page(state)).includes(label)));
  const answered = { ...state, mealPlan: V.planAnswer(state.mealPlan, "breakfast", true) };
  assert.ok(!labels(page(answered)).includes("Just today"));
  assert.deepEqual(V.planOffer(answered.mealPlan, ["breakfast"]), {});
  state.profile.mealSlots = ["breakfast"];
  assert.ok(labels(page(state)).includes("Just today"));
  assert.ok(!labels(page(state)).some(label => label.startsWith("Stop planning")));
});

test("MP-84 MP-85 MP-86 the preview opens short, Fill the gap fixes it, and one answer stays short", () => {
  const state = V.showcase(V.seed());
  const targets = V.planTargets(state, { mode: "working" }), logged = V.planLogged(state), slots = V.planSlots(state.profile);
  assert.ok(labels(page(state)).includes("Fill the gap"));
  const fixed = V.mergePlan(state.mealPlan, V.plannerTurn("Fill the gap", slots, { plan: state.mealPlan, targets, logged }).changes);
  const check = V.planCheck(fixed, slots, V.planSkipped(fixed), targets, logged);
  assert.deepEqual([check.kcal.passes, check.p.passes], [true, true]);
  assert.ok(!labels(page({ ...state, mealPlan: fixed })).includes("Fill the gap"));
  const short = V.plannerTurn("Fill the gap without dairy", slots, { plan: state.mealPlan, targets, logged });
  assert.match(short.reply, /couldn't reach/);
  assert.equal(V.planCheck(V.mergePlan(state.mealPlan, short.changes), slots, ["breakfast"], targets, logged).kcal.passes, false);
});

test("MP-88 MP-89 a long title keeps Updated, and each tab's button names its meal", () => {
  const state = V.showcase(V.seed());
  const screen = page(state, { planSlot: "snack", planUpdated: ["snack"] });
  assert.ok(labels(screen).includes("Updated"));
  assert.ok(state.mealPlan.slots.snack.title.length > 40 && state.mealPlan.slots.snack.title.length <= 60);
  state.mealPlan = V.mergePlan(state.mealPlan, V.plannerTurn("Plan my day", all).changes);
  for (const slot of all)
    assert.ok(labels(page(state, { planSlot: slot })).includes("Add " + slot + " to today's log"), slot);
});

test("MP-31 MP-83 a light day or a lighter swap never goes under the floor", () => {
  const state = V.showcase(V.seed());
  state.profile.mealSlots = ["lunch", "snack", "dinner"];
  const targets = V.planTargets(state, { mode: "working" }), slots = V.planSlots(state.profile);
  const floor = Math.max(1500, targets.calories - 500);
  for (const text of ["I want a light day", "Swap dinner for something lighter"]) {
    const turn = V.plannerTurn(text, slots, { plan: state.mealPlan, targets, logged: {} });
    const next = V.mergePlan(state.mealPlan, turn.changes, V.today, turn.skipped);
    assert.ok(V.planDayTotal(next, slots, "kcal") >= floor, text);
  }
});

test("MP-80 a meal marked skipped and left filled is emptied, and one given items is not skipped", () => {
  const plan = planOf(2000, 90), lunch = item(800, 40);
  const emptied = V.planAgreed({ changes: { lunch }, skipped: ["breakfast", "brunch"] }, plan, all);
  assert.deepEqual([emptied.skipped, emptied.changes.breakfast.items, emptied.updated.includes("breakfast")], [["breakfast"], [], true]);
  const none = V.planAgreed({ changes: { lunch }, skipped: ["breakfast"] }, V.mergePlan(plan, { breakfast: { title: "", items: [] } }), all);
  assert.deepEqual([none.skipped, none.updated.includes("breakfast")], [["breakfast"], false]);
  const kept = V.planAgreed({ changes: { breakfast: lunch }, skipped: ["breakfast"] }, plan, all);
  assert.deepEqual([kept.skipped, kept.changes.breakfast.items.length], [[], 1]);
});
