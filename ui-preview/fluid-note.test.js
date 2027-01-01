"use strict";
// DH-35a: the app writes the not-counted note; Add amount adds the linked drink row.
const test = require("node:test"), assert = require("node:assert/strict"), V = require("./views.js");
const cola = { name: "Fizzlo Zero cola", amount: 1, unit: "can", date: "2026-12-21", time: "14:12" };

test("DH-35a the note text is exact", () => {
  assert.equal(V.NOT_COUNTED_NOTE, "Not counted in hydration: no amount given");
});

test("DH-35a a fluid by unit with no drink row shows the note; alcohol, soup, Off and a drink row do not", () => {
  assert.equal(V.fluidNoteApplies(cola, null, false, false), true);
  assert.equal(V.fluidNoteApplies({ ...cola, name: "Brewly lager beer" }, null, false, false), false);
  assert.equal(V.fluidNoteApplies({ ...cola, name: "Tomato soup", unit: "cup" }, null, false, false), false);
  assert.equal(V.fluidNoteApplies(cola, null, false, true), false);
  assert.equal(V.fluidNoteApplies(cola, null, true, false), false);
  assert.equal(V.fluidNoteApplies({ name: "Roti", amount: 2, unit: "roti" }, null, false, false), false);
});

test("DH-35a a saved food Off never shows the note; On without a volume does", () => {
  const shake = { countsInHydration: true, amount: 40, unit: "g" };
  assert.equal(V.fluidNoteApplies({ name: "Shake", amount: 40, unit: "g" }, shake, false, false), true);
  assert.equal(V.fluidNoteApplies(cola, { ...shake, countsInHydration: false }, false, false), false);
});

test("DH-35a Add amount validates as DH-10 and adds the linked drink, hiding the note", () => {
  const proposal = { foods: [cola], drinks: [] };
  for (const bad of ["", "0", "-5", "100001", "abc"]) assert.ok(V.addProposalAmount(proposal, 0, bad).reason, bad);
  const added = V.addProposalAmount(proposal, 0, "330");
  assert.equal(added.reason, "");
  assert.deepEqual(added.proposal.drinks.map(d => [d.amount, d.foodIndex]), [[330, 0]]);
  assert.equal(V.fluidNoteApplies(cola, null, added.proposal.drinks.length > 0, false), false);
});

test("DH-35a the proposal card shows the note and an Add amount button, and the outcome card does not", () => {
  const s = V.seed();
  const chat = s.chats.find(c => c.id === s.dayChat);
  chat.messages.push({ role: "assistant", text: "Here you go", proposal: { foods: [{ ...cola, id: undefined, meal: "Snack", kcal: 0 }], drinks: [] } });
  const page = JSON.stringify(V.page(s, { page: "day", data: {} }));
  assert.ok(page.includes("Not counted in hydration: no amount given"));
  assert.ok(page.includes("Add amount"));
  chat.messages.pop();
  chat.messages.push({ role: "assistant", text: "Saved", saved: { foods: [], drinks: [], edits: [] } });
  assert.ok(!JSON.stringify(V.page(s, { page: "day", data: {} })).includes("Not counted in hydration"));
});

const food = (name, amount = 200, unit = "ml", extra = {}) => ({ name, amount, unit, date: "2027-01-01", time: "13:05", ...extra });
const added = (foods, options, drinks = []) => V.addMissingDrinks({ foods, drinks }, options).drinks.slice(drinks.length)
  .map(d => [d.foodIndex, d.amount]);

test("DH-35a DH-35b an amount in mL or L never shows the note", () => {
  for (const unit of ["ml", "mL", "L", "litres"]) {
    assert.equal(V.fluidNoteApplies(food("Invented chaas", 300, unit), null, false, false), false, unit);
    assert.equal(V.fluidNoteApplies(food("Invented shake", 300, unit), { countsInHydration: true, amount: 40, unit: "g" }, false, false), false, unit);
  }
});

test("DH-35b a drink in mL or L with no row gets one, and Off then leaves the food alone", () => {
  assert.deepEqual(added([food("Apple juice"), food("Milk", 0.5, "L")]), [[0, 200], [1, 500]]);
  const proposal = V.addMissingDrinks({ foods: [food("Apple juice")], drinks: [] });
  const off = V.setProposalFluid(proposal, 0, false, null);
  assert.deepEqual([off.foods.length, off.drinks.length], [1, 0]);
  assert.equal(V.addMissingDrinks(off).drinks.length, 0);
});

test("DH-35b no row for other foods, other units, a bad volume, a saved food Off or a correction", () => {
  for (const name of ["Olive oil", "Honey", "Maple syrup", "Tomato ketchup", "Mint chutney", "Vinegar",
    "Orange squash concentrate", "Coconut milk", "Tomato soup", "Beer"])
    assert.deepEqual(added([food(name)]), [], name);
  for (const unit of ["g", "glass", "cup", "serving"]) assert.deepEqual(added([food("Apple juice", 1, unit)]), [], unit);
  for (const amount of [0, 100001]) assert.deepEqual(added([food("Apple juice", amount)]), []);
  const library = [{ id: 1, countsInHydration: false }, { id: 2, countsInHydration: true }];
  assert.deepEqual(added([food("Apple juice", 200, "ml", { myFoodId: 1 })], { library }), []);
  assert.deepEqual(added([food("Yuzu Orange", 250, "ml", { myFoodId: 2 })], { library }), [[0, 250]]);
  assert.deepEqual(added([food("Apple juice", 200, "ml", { before: { id: 9 } })]), []);
});

test("DH-35b a drink already in the proposal is not added twice", () => {
  assert.deepEqual(added([food("Apple juice")], {}, [{ name: "Juice", amount: 200 }]), []);
  assert.deepEqual(added([food("Apple juice")], {}, [{ name: "Water", amount: 200 }]), [[0, 200]]);
  assert.deepEqual(added([food("Apple juice"), food("Milk")], {}, [{ name: "Milk", amount: 200 }]), [[0, 200]]);
});

test("DH-35b saying not to count it, or a replaced card with the drink Off, adds none", () => {
  assert.deepEqual(added([food("Apple juice")], { message: "200 ml juice, don\u2019t count it" }), []);
  const replaced = { foods: [food("Apple juice")], drinks: [] };
  assert.deepEqual(added([food("apple juice", 250)], { replaced }), []);
  assert.deepEqual(added([food("Apple juice", 250)], { replaced: { foods: [food("Apple juice", 1, "glass")], drinks: [] } }), [[0, 250]]);
});

test("DH-35b the canned reply without a drink row gets one", () => {
  const state = { foods: [], foodLog: [], drinks: [], settings: {} };
  const result = V.responseTo("200 ml apple juice", [], { messages: [] }, state);
  assert.equal(result.proposal.drinks.length, 0);
  assert.deepEqual(V.addMissingDrinks(result.proposal, { message: "200 ml apple juice" }).drinks.map(d => [d.amount, d.foodIndex]), [[200, 0]]);
});

test("DH-35b plurals, soft drink names, sweet lime juice and iced tea or coffee count", () => {
  for (const name of ["Sweet lime juice", "Fruit juices", "Soft drinks", "Thums Up", "ThumsUp", "7-Up", "Mountain Dew",
    "Red Bull", "Frooti", "Ice tea", "Iced tea", "Ice coffee", "Lemonade", "Nimbu pani"])
    assert.deepEqual(added([food(name)]), [[0, 200]], name);
  for (const name of ["Lime juice", "Lemon juice", "Tea ice cream", "Coffee syrups", "Milk powders", "Slice"])
    assert.deepEqual(added([food(name)]), [], name);
});
