"use strict";
const test = require("node:test"), assert = require("node:assert/strict");
const V = require("./views.js");
const walk = n => Array.isArray(n) ? n.flatMap(walk) : n && typeof n === "object" ? [n, ...walk(n.children)] : [];
const at = (id, meal, time, date = V.today) => ({ id, name: "Invented " + id, meal, time, date, amount: 1, unit: "bowl", kcal: 100, p: 5, c: 11, f: 4, fiber: 1, synced: true });
const day = (...foods) => { const s = V.seed(); s.date = V.today; s.foodLog = foods; return s; };
const log = (s, ui = {}) => walk(V.page(s, { page: "foodLog", data: {}, fields: {}, ...ui }).children);
const sheet = (s, id, data, ui = {}) => V.overlay(s, { page: "foodLog", data: {}, fields: {}, ...ui, modal: { id, data, draft: ui.draft || {} } });

test("FL-20 every meal heading has options, off while an entry is being written", () => {
  const s = day(at(1, "Lunch", "13:00"), at(2, "Lunch", "13:10"), at(3, "Snack", "17:00"));
  assert.deepEqual(log(s).filter(n => n.type === "icon" && / options$/.test(n.label)).map(n => n.label), ["Lunch options", "Snack options"]);
  const rows = ui => sheet(s, "mealOptions", { meal: "Lunch" }, ui).children.map(n => [n.label, Boolean(n.action), n.detail]);
  assert.deepEqual(rows(), [["Log again", true, ""], ["Move meal", true, ""], ["Remove meal", true, ""]]);
  assert.deepEqual(rows({ foodWrites: [2] }).map(r => r.slice(1)), Array(3).fill([false, "Wait for Health Connect to finish."]));
});
test("FL-20 a move keeps each clock time and lists the entry before and after", () => {
  const [moved] = V.mealMove.move([at(1, "Lunch", "13:00")], "Dinner", "2026-01-02");
  assert.deepEqual([moved.id, moved.meal, moved.date, moved.time, moved.before.meal], [1, "Dinner", "2026-01-02", "13:00", "Lunch"]);
  assert.match(V.mealMove.issue([at(1, "Lunch", "13:00", "2026-01-02")], "Lunch", V.today, new Date(V.today + "T09:00:00")), /still to come/);
  assert.equal(V.mealMove.issue([at(1, "Lunch", "08:00", "2026-01-02")], "Lunch", V.today, new Date(V.today + "T09:00:00")), "");
});
test("FL-20 removing asks once, naming five and counting the rest", () => {
  const s = day(...[1, 2, 3, 4, 5, 6, 7, 8].map(i => at(i, "Lunch", "13:0" + i)));
  assert.match(walk(sheet(s, "removeMeal", { meal: "Lunch" })).map(n => n.text).join(" "), /Invented 5 and 3 more will leave/);
});
test("HC-21 FL-22 a difference opens its own choices and is not shown twice", () => {
  const s = day(at(1, "Lunch", "13:00"), at(2, "Lunch", "13:10")), ui = { mode: "health-differs" };
  assert.deepEqual(log(s, ui).filter(n => n.className === "difference").map(n => n.label), ["Changed in Health Connect", "Not in Health Connect"]);
  assert.deepEqual(sheet(s, "healthDifference", { id: 1 }, ui).children.map(n => n.label), ["Keep Ahaarly's values", "Use Health Connect's values"]);
  assert.deepEqual(sheet(s, "healthDifference", { id: 2 }, ui).children.map(n => n.label), ["Save it again", "Remove from my log"]);
});
test("HC-22 a busy answer is waiting, not a failed entry", () => {
  const s = day({ ...at(1, "Lunch", "13:00"), synced: false, syncError: V.HEALTH_BUSY });
  const lines = log(s).filter(n => n.type === "status" || n.state).map(n => [n.text, n.state]);
  assert.ok(lines.some(([text, state]) => text === V.HEALTH_BUSY && state === "waiting"));
  assert.ok(!lines.some(([text]) => text === "Not in Health Connect"));
});
