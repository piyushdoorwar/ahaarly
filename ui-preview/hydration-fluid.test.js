"use strict";
// DH-34..39, OC-08, OC-09, MF-19, IR-15: preview parity for counting a drink in hydration.
const test = require("node:test"), assert = require("node:assert/strict"), V = require("./views.js");
const fizz = { id: 1, name: "Zero Sparkling Yuzu Orange", amount: 100, unit: "ml", kcal: 0, countsInHydration: true };
const eaten = { name: fizz.name, amount: 250, unit: "ml", date: "2026-12-21", time: "14:12", myFoodId: 1 };

test("DH-35 IR-15 an On saved food with a volume portion adds one linked 250 mL drink", () => {
  const drink = V.fluidDrinkFor(fizz, eaten);
  assert.equal(drink.amount, 250);
  assert.equal(drink.foodIndex, 0);
});

test("DH-38 IR-15 Off, Not set and weight-only foods add no drink on their own", () => {
  assert.equal(V.fluidDrinkFor({ ...fizz, countsInHydration: false }, eaten), null);
  assert.equal(V.fluidDrinkFor({ ...fizz, countsInHydration: null }, eaten), null);
  assert.equal(V.fluidDrinkFor(fizz, { ...eaten, unit: "g" }), null);
});

test("DH-39 a Not set food with a volume portion offers the switch Off and turns On to a drink", () => {
  const notSet = { ...fizz, countsInHydration: null };
  assert.equal(V.fluidCandidate(notSet, eaten), 250);
  assert.equal(V.fluidCandidate(fizz, eaten), null);
  const proposal = { foods: [eaten], drinks: [] };
  const on = V.setProposalFluid(proposal, 0, true, notSet);
  assert.deepEqual(on.drinks.map(d => d.amount), [250]);
  assert.equal(on.foods[0], eaten);
});

test("DH-36 switching Off removes only the drink row and leaves the food", () => {
  const proposal = { foods: [eaten], drinks: [V.fluidDrinkFor(fizz, eaten)] };
  const off = V.setProposalFluid(proposal, 0, false, fizz);
  assert.deepEqual(off.drinks, []);
  assert.deepEqual(off.foods, proposal.foods);
});

test("OC-08 a drink linked to an earlier turn's food gets an Added to hydration row with its food", () => {
  const foodLog = [{ id: 9, name: fizz.name, meal: "Other", date: "2026-12-21", time: "14:12" }];
  const outcome = V.hydrationOutcome({ id: 4, name: fizz.name, amount: 250, date: "2026-12-21", foodEntryId: 9 }, foodLog, "2026-12-21");
  assert.equal(outcome.title, "Added to hydration");
  assert.equal(outcome.item, "Zero Sparkling Yuzu Orange · 250 mL");
  assert.equal(outcome.linked, "Linked to Food log: Zero Sparkling Yuzu Orange, Other, 14:12");
  assert.match(outcome.description, /^Added to hydration, Zero Sparkling Yuzu Orange, 250 millilitres, linked to Food log entry/);
  assert.equal(V.hydrationOutcome({ id: 5, name: "Water", amount: 200, date: "2026-12-21" }, foodLog, "2026-12-21").linked, null);
});

test("OC-09 a saved turn with only a linked drink still yields a receipt row", () => {
  const s = V.seed();
  const food = { id: 9001, name: "Fixture fizz", meal: "Other", date: V.today, time: "14:12", amount: 250, unit: "ml", kcal: 0 };
  s.foodLog.push(food);
  s.drinks.push({ id: 9002, name: "Fixture fizz", amount: 250, date: V.today, time: "14:12", synced: true, foodEntryId: 9001 });
  s.chats.find(c => c.id === s.dayChat).messages.push({ role: "assistant", text: "Done", saved: { foods: [], drinks: [9002], edits: [] } });
  const json = JSON.stringify(V.page(s, { page: "day", data: {} }));
  assert.ok(json.includes("Added to hydration"));
  assert.ok(json.includes("Linked to Food log: Fixture fizz, Other, 14:12"));
});
