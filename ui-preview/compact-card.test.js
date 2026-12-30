"use strict";
const test = require("node:test"), assert = require("node:assert/strict");
const V = require("./views.js");
const walk = n => Array.isArray(n) ? n.flatMap(walk) : n && typeof n === "object" ? [n, ...walk(n.children), ...walk(n.content)] : [];
const food = (id, name, extra = {}) => ({ id, name, amount: 1, unit: "bowl", kcal: 160, p: 9, c: 20, f: 0, fiber: 2, meal: "Lunch", date: V.today, time: "13:00", source: "claude", ...extra });
const card = (foods, drinks = [], change) => {
  const s = V.seed(), chat = s.chats.find(c => c.id === s.dayChat);
  s.foods = [{ id: 71, name: "Invented Oats", brand: "", size: "", kcal: 1 }]; change?.(s);
  chat.messages = [{ role: "user", text: "Lunch" }, { role: "assistant", text: "", proposal: { foods, drinks } }];
  return walk(V.page(s, { page: "day", data: {}, fields: {} }).children);
};

test("DX-20 nutrients are said in words and zero is left out", () => {
  assert.equal(V.shownMacros(food(1, "x")), "9 g protein \u00b7 20 g carbs \u00b7 2 g fiber");
  assert.equal(V.shownMacros({ p: 0, c: 0, f: 0, fiber: 0 }), "");
});
test("DX-20 the bookmark is filled for a food already in My Foods and absent while editing an entry", () => {
  const rows = card([food(1, "Invented dal"), food(2, "invented oats"), food(3, "Linked", { myFoodId: 71 })]).filter(n => n.type === "proposal");
  assert.deepEqual(rows.map(r => [r.save.saved, r.save.hidden]), [[false, false], [true, false], [true, false]]);
  const old = V.seed().foodLog[0];
  assert.equal(card([{ ...old, before: old }]).find(n => n.type === "proposal").save.hidden, true);
});
test("DX-20 hydration is one toggle chip on the card and the footer says This meal", () => {
  const nodes = card([food(1, "Invented lassi")], [{ name: "Invented lassi", amount: 250, foodIndex: 0, date: V.today, time: "13:00" }]);
  const chip = nodes.find(n => n.type === "chip" && /^Hydration/.test(n.label));
  assert.deepEqual([chip.label, chip.selected, chip.action], ["Hydration 250 mL", true, ["setFluid", 1, 0, false]]);
  assert.match(chip.accessibleLabel, /250 millilitres, on/);
  assert.ok(!nodes.some(n => n.type === "switch"));
  // UC-34: one item is its own total.
  assert.ok(!nodes.some(n => n.text === "This meal" || n.text === "Total"));
  assert.ok(card([food(1, "Invented lassi"), food(2, "Invented roll")], []).some(n => n.text === "This meal"));
});
