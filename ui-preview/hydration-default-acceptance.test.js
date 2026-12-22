"use strict";
// Tester black-box acceptance for OC-03, OC-08, OC-09, DH-34..43, MF-19, IR-15 (preview public API only).
const test = require("node:test"), assert = require("node:assert/strict"), V = require("./views.js");
const nodes = n => n ? Array.isArray(n) ? n.flatMap(nodes) : [n, ...(n.children || []).flatMap(nodes)] : [];
const fizz = { id: 1, name: "Zero Sparkling Yuzu Orange", amount: 100, unit: "ml", kcal: 0, countsInHydration: true };
const eaten = (amount, unit) => ({ name: fizz.name, amount, unit, date: "2026-12-21", time: "14:12", myFoodId: 1 });
const day = s => JSON.stringify(V.page(s, { page: "day", data: {}, fields: {}, photos: [], composer: "" }));
function withTurn(saved, extra) {
  const s = V.seed();
  s.foodLog.push({ id: 9001, name: fizz.name, meal: "Other", date: V.today, time: "14:12", amount: 250, unit: "ml", kcal: 0 });
  s.drinks.push({ id: 9002, name: fizz.name, amount: 250, date: V.today, time: "14:12", synced: true, foodEntryId: 9001 });
  s.chats.find(c => c.id === s.dayChat).messages.push({ role: "assistant", text: "", saved, ...extra });
  return s;
}

test("OC-08 OC-09 scenario 1: follow-up drink turn is not blank and shows Added to hydration with its link", () => {
  const j = day(withTurn({ foods: [], drinks: [9002], edits: [] }));
  assert.ok(j.includes("Added to hydration"));
  assert.ok(j.includes("Linked to Food log: Zero Sparkling Yuzu Orange, Other, 14:12"));
});

test("OC-03 same drink with its food in one turn folds into one line, no extra row", () => {
  const j = day(withTurn({ foods: [9001], drinks: [9002], edits: [] }));
  assert.ok(j.includes("counted as fluid"));
  assert.ok(!j.includes("Added to hydration"));
});

test("OC-08 a linked entry on another day shows the date instead of the time", () => {
  const o = V.hydrationOutcome({ id: 4, name: "Fizz", amount: 250, date: "2026-12-20", foodEntryId: 9 },
    [{ id: 9, name: "Fizz", meal: "Other", date: "2026-12-21", time: "14:12" }], "2026-12-20");
  assert.match(o.linked, /Other, 2026-12-21$/);
});

test("OC-08 a drink whose food entry no longer exists is a plain row, not a dangling link", () => {
  const o = V.hydrationOutcome({ id: 4, name: "Fizz", amount: 250, date: "2026-12-21", foodEntryId: 99 }, [], "2026-12-21");
  assert.equal(o.linked, null);
});

test("OC-08 Updated drink / Removed from hydration titles exist (developer-reported gap)", () => {
  const d = { id: 4, name: "Fizz", amount: 250, date: "2026-12-21" };
  const titles = ["edited", "updated", "removed"].map(k => V.hydrationOutcome(d, [], "2026-12-21", { kind: k }).title);
  assert.ok(titles.includes("Updated drink") && titles.includes("Removed from hydration"), "titles: " + titles);
});

test("OC-09 an unrecognised outcome yields a generic Saved row (developer-reported gap)", () => {
  const j = day(withTurn({ foods: [], drinks: [], edits: [], mystery: [{ name: "Thing" }] }));
  assert.ok(j.includes('"Saved"'), "no generic Saved row");
});

test("DH-35 volume boundaries: litres convert; zero, negative, NaN, over 100 L and weight units give no drink", () => {
  assert.equal(V.fluidDrinkFor(fizz, eaten(1, "l")).amount, 1000);
  for (const [a, u] of [[0, "ml"], [-5, "ml"], [NaN, "ml"], [101, "l"], [100001, "ml"], [250, "g"]])
    assert.equal(V.fluidDrinkFor(fizz, eaten(a, u)), null, a + u);
  assert.ok(V.fluidDrinkFor(fizz, eaten(100000, "ml")));
});

test("DH-38 an Off food never adds a drink and a Not set food only offers the switch Off", () => {
  assert.equal(V.fluidDrinkFor({ ...fizz, countsInHydration: false }, eaten(250, "ml")), null);
  assert.equal(V.fluidDrinkFor({ ...fizz, countsInHydration: null }, eaten(250, "ml")), null);
  assert.equal(V.fluidCandidate({ ...fizz, countsInHydration: null }, eaten(250, "ml")), 250);
  assert.equal(V.fluidCandidate({ ...fizz, countsInHydration: false }, eaten(250, "ml")), null);
});

test("DH-36 the switch Off removes only the drink; Off is idempotent", () => {
  const p = { foods: [eaten(250, "ml")], drinks: [V.fluidDrinkFor(fizz, eaten(250, "ml"))] };
  const off = V.setProposalFluid(p, 0, false, fizz);
  assert.deepEqual(off.drinks, []);
  assert.deepEqual(V.setProposalFluid(off, 0, false, fizz).drinks, []);
  assert.deepEqual(off.foods, p.foods);
});

test("DH-36 a switch turned Off can be turned back On for an On saved food (developer-reported gap)", () => {
  const p = { foods: [eaten(250, "ml")], drinks: [V.fluidDrinkFor(fizz, eaten(250, "ml"))] };
  const back = V.setProposalFluid(V.setProposalFluid(p, 0, false, fizz), 0, true, fizz);
  assert.equal(back.drinks.length, 1, "Off cannot be undone");
});

test("DH-41 chip is a plain label and disappears when the food entry is gone", () => {
  const s = V.seed(), food = s.foodLog[0];
  const d = { id: "b", name: "Fizz", amount: 250, date: V.today, time: "14:12", synced: true, foodEntryId: food.id };
  assert.deepEqual(V.drinkCardModel(d, s, {}).chips, ["Food log"]);
  assert.deepEqual(V.drinkCardModel({ ...d, foodEntryId: "gone" }, s, {}).chips, [], "existence check");
});

test("DH-42 pending and failed show status; Retry only with sync on; synced unlinked has no status", () => {
  const s = V.seed(), base = { id: "c", name: "Tea", amount: 200, date: V.today, time: "10:00", synced: false };
  const pending = V.drinkCardModel({ ...base, pending: true }, s, { syncDrinks: true });
  const failed = V.drinkCardModel({ ...base, error: "No permission" }, s, { syncDrinks: true });
  assert.ok(pending.status || failed.status);
  assert.equal(failed.retry, true);
  assert.equal(V.drinkCardModel({ ...base, error: "No permission" }, s, { syncDrinks: false }).retry, false);
  assert.equal(V.drinkCardModel({ ...base, synced: true }, s, { syncDrinks: true }).status, null);
});

test("DH-40 the card model orders name, volume, time, source in one description", () => {
  const m = V.drinkCardModel({ id: "z", name: "Water", amount: 300, date: V.today, time: "09:15", synced: true }, V.seed(), {});
  assert.match(m.description, /^Water, 300 millilitres, 09:15, Ahaarly/);
});
