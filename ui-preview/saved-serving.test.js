"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const D = require("./demo.js");
const V = require("./views.js");

const food = { id: "test-bar", name: "Test oat bar", amount: 1, unit: "bar", equivalent: 40, equivalentUnit: "g",
  kcal: 160, p: 4, c: 24, f: 5 };

test("LK-27 Log saved food names the first blocker beside Review", () => {
  assert.equal(D.savedServingValidation({ ...food, kcal: undefined }, {}).reason, "Complete this food's required details in My Foods.");
  for (const amount of ["", "0", "-2", "abc"])
    assert.equal(D.savedServingValidation(food, { amount }).field, "amount");
  assert.equal(D.savedServingValidation(food, { unit: " " }).reason, "Enter a unit.");
  assert.equal(D.savedServingValidation(food, { unit: "ml" }).field, "unit");
});

test("LK-27 a valid saved serving yields the scaling basis", () => {
  assert.equal(D.savedServingValidation(food, {}).reason, "");
  const grams = D.savedServingValidation(food, { amount: "60", unit: "g" });
  assert.equal(grams.reason, "");
  assert.equal(grams.basis.amount, 40);
  assert.equal(grams.amount, 60);
});

test("LK-27 the saved food dialog disables Review with its reason", () => {
  const state = V.seed();
  state.foods = [...state.foods, food];
  const ui = { page: "foodLog", fields: {}, modal: { id: "serving", data: { id: food.id }, draft: { amount: "0" } } };
  const footer = V.overlay(state, ui).children.find(n => n.type === "drinkProposalFooter");
  assert.equal(footer.label, "Add to chat");
  assert.deepEqual(footer.action, ["reviewServing", food.id]);
  assert.equal(footer.field, "amount");
  assert.equal(footer.reason, "Enter an amount eaten above 0, up to 100,000.");
});
