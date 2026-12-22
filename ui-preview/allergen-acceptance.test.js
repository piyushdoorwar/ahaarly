"use strict";
// Black-box acceptance tests for spec 45 (allergen warnings) in the preview. All foods are invented.
const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./views.js");
const A = require("./allergen.js");

const flat = n => !n ? [] : Array.isArray(n) ? n.flatMap(flat) : [n, ...flat(n.children)];
const lines = nodes => flat(nodes).filter(n => n.type === "allergenLine").map(n => n.text);
const milk = "Contains milk, one of your allergies (ingredients: whey)";
const food = { id: 900, name: "Test biscuit", brand: "Example", size: "100 g", ingredients: "Sugar, whey powder, salt",
  amount: 100, unit: "g", kcal: 100, p: 1, c: 20, f: 1 };
function state(allergies = ["milk"], extra = {}) {
  const s = V.seed();
  s.profile.allergies = allergies;
  s.foods.unshift({ ...food, ...extra });
  return s;
}
const overlay = (s, id, data) => V.overlay(s, { page: "myfoods", fields: {}, modal: { id, data, draft: {} } });
const review = (s, foods) => V.overlay(s, { page: "chat", fields: {}, review: { foods, drinks: [] },
  modal: { id: "review", data: { source: "barcode" }, draft: {} } });
const detail = s => V.page(s, { page: "foodDetail", data: { id: 900 }, fields: {} });

test("AW-12 barcode portion sheet warns", () => {
  assert.deepEqual(lines(overlay(state(), "packaged", { food })), [milk]);
});
test("AW-12 food editor warns", () => {
  assert.deepEqual(lines(overlay(state(), "foodEditor", { id: 900 })), [milk]);
});
test("AW-12 AW-23 saved food page warns", () => {
  assert.deepEqual(lines(detail(state())), [milk]);
});
test("AW-15 AW-23 saved dish page shows the name-only line", () => {
  const s = state(["milk"], { name: "Dal tadka", brand: "", size: "", ingredients: "" });
  assert.ok(flat(detail(s)).some(n => n.label === A.DISH_NOTE || n.text === A.DISH_NOTE));
});
test("AW-12 AW-16 review table: summary above rows, Save not blocked", () => {
  const s = state();
  const without = review(state([]), [food]);
  const withAllergy = review(s, [food]);
  assert.deepEqual(lines(withAllergy), ["1 item may have one of your allergies", milk]);
  const nodes = flat(withAllergy);
  assert.ok(nodes.findIndex(n => n.type === "allergenLine") < nodes.findIndex(n => n.type === "review"));
  const footer = v => flat(v).find(n => n.type === "reviewSaveFooter");
  assert.equal(footer(withAllergy).reason, footer(without).reason);
});
test("AW-15 review shows the dish line once", () => {
  const dish = name => ({ ...food, name, brand: "", size: "", ingredients: undefined });
  const nodes = flat(review(state(), [dish("Dal tadka"), dish("Jeera rice")]));
  assert.equal(nodes.filter(n => n.label === A.DISH_NOTE || n.text === A.DISH_NOTE).length, 1);
});
test("AW-01 AW-18 no allergies shows nothing; removing and adding applies at once", () => {
  const s = state();
  assert.equal(lines(review(s, [food])).length, 2);
  s.profile.allergies = [];
  for (const view of [review(s, [food]), detail(s), overlay(s, "foodEditor", { id: 900 }), overlay(s, "packaged", { food })])
    assert.deepEqual(lines(view), []);
  s.profile.allergies = ["milk"];
  assert.equal(lines(review(s, [food])).length, 2);
});
test("AW-23 the fixtures give their vectors", () => {
  const got = id => { const f = A.fixture(id); return A.check(f.allergies, "", { ...f.food, packaged: A.isPackaged(f.food) }).lines.map(l => l.text); };
  assert.deepEqual(got("v1"), [milk]);
  assert.match(got("v5")[0], /may contain milk/);
  assert.match(got("v10")[0], /check which nut/);
  assert.equal(got("v13")[1], "Ingredients not fully checked. Check the pack.");
  assert.deepEqual(got("v18"), []);
  assert.match(got("v20")[0], /name: Milk/);
  assert.deepEqual(got("unchecked"), ["Allergens not checked. Check the pack."]);
});
test("AW-13 food editor has the Ingredients field", () => {
  assert.ok(flat(overlay(state(), "foodEditor", { id: 900 })).some(n => /ingredients/i.test(n.label || "") && n.type !== "allergenLine"));
});
test("AW-17 lines are spoken with their food", () => {
  const line = flat(overlay(state(), "packaged", { food })).find(n => n.type === "allergenLine");
  assert.match(line.spoken, /^Allergy warning.*Test biscuit/);
});
