"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const D = require("./demo.js");
const V = require("./views.js");

const food = { id: "test-bar", name: "Test oat bar", amount: 1, unit: "bar", equivalent: 40, equivalentUnit: "g",
  kcal: 160, p: 4, c: 24, f: 5 };

test("LK-27 CF-23 an amount of a saved food names its first blocker", () => {
  assert.equal(D.savedServingReason({ ...food, kcal: undefined }, 1, "bar"), "Complete this food's required details in My Foods.");
  for (const amount of ["", "0", "-2", "abc"])
    assert.equal(D.savedServingReason(food, amount, "bar"), "Enter an amount eaten above 0, up to 100,000.");
  assert.equal(D.savedServingReason(food, 1, " "), "Enter a unit.");
  assert.equal(D.savedServingReason(food, 1, "ml"), "Use the saved unit or its known weight or volume.");
  assert.equal(D.savedServingReason(food, 100000, "bar"), "Nutrition exceeds supported limits. Check the amount eaten.");
  assert.equal(D.savedServingReason(food, 60, "g"), "");
});

test("CF-23 the saved unit or the known weight gives the number of servings", () => {
  assert.equal(D.savedRatio(food, 60, "g"), 1.5);
  assert.equal(D.savedRatio(food, 0.06, "kg"), 1.5);
  assert.equal(D.savedRatio(food, 2, "Bar"), 2);
  assert.equal(D.savedRatio(food, 1, "bowl"), null);
});

test("CF-20 choosing a food is the last step: there is no amount dialog", () => {
  const s = V.seed(), rows = JSON.stringify(V.overlay(s, { page: "day", fields: {}, modal: { id: "pickFood", data: {}, draft: {} } }));
  assert.ok(rows.includes('["chooseFood"'));
  assert.ok(!rows.includes("Add to chat"));
  const gone = V.overlay(s, { page: "day", fields: {}, modal: { id: "serving", data: { id: s.foods[0].id }, draft: {} } });
  assert.ok(!JSON.stringify(gone ?? null).includes("Amount eaten"));
});
