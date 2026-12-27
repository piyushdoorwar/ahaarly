"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const D = require("./demo.js");
const V = require("./views.js");

const date = D.addDate(D.today, -1);
const form = (extra = {}) => ({ name: "Water", amount: 250, date, time: "12:30", ...extra });

test("LK-27 Add drink names the first blocker beside Save", () => {
  assert.equal(D.drinkEditorValidation(form(), {}).reason, "");
  for (const amount of ["", "0", "-5", "100001"])
    assert.equal(D.drinkEditorValidation(form({ amount }), {}).field, "amount");
  assert.equal(D.drinkEditorValidation(form(), { amountMode: "My bottle", bottle: "0" }).field, "bottle");
  assert.equal(D.drinkEditorValidation(form({ date: "2026-02-30" }), {}).field, "date");
  assert.equal(D.drinkEditorValidation(form({ time: "25:00" }), {}).field, "time");
  const future = D.drinkEditorValidation(form({ date: D.today, time: "23:00" }), {}, null, new Date(D.today + "T12:00:00"));
  assert.equal(future.reason, "Choose a time that is not in the future.");
});

test("LK-27 a valid Add drink yields the saved values", () => {
  const half = D.drinkEditorValidation(form(), { amountMode: "My bottle", bottle: "750", bottleSize: "Half bottle" });
  assert.equal(half.drink.amount, 375);
  assert.equal(half.capacity, 750);
  const other = D.drinkEditorValidation(form({ name: "" }), { type: "Other nonalcoholic drink" });
  assert.equal(other.drink.name, "Other nonalcoholic drink", "a blank name falls back to the type, as on Android");
  assert.equal(D.drinkEditorValidation(form({ name: "Lemonade" }), { type: "Coffee or tea" }).drink.name, "Coffee or tea");
});

test("LK-27 the Add drink dialog disables Save with its reason", () => {
  const state = V.seed();
  const ui = { page: "dashboard", fields: {}, modal: { id: "editDrink", data: { date }, draft: { amount: "0" } } };
  const dialog = V.overlay(state, ui);
  const footer = dialog.children.find(n => n.type === "drinkProposalFooter");
  assert.equal(footer.label, "Save");
  assert.deepEqual(footer.action, ["saveDrink"]);
  assert.equal(footer.field, "amount");
  assert.match(footer.reason, /Enter an amount/);
});

test("DH-52 UC-31 a decimal comma and Indian digits read as the same amount; mixed separators are refused", () => {
  for (const amount of ["250,5", "250.5", "२५०.५"]) {
    const read = D.drinkEditorValidation(form({ amount }), {});
    assert.equal(read.reason, "", amount);
    assert.equal(read.drink.amount, 250.5, amount);
  }
  assert.equal(D.drinkEditorValidation(form(), { amountMode: "My bottle", bottle: "750,5" }).capacity, 750.5);
  for (const amount of ["1,234.5", "1.2.3", "1e3", "250 ml"])
    assert.equal(D.drinkEditorValidation(form({ amount }), {}).field, "amount", amount);
});
