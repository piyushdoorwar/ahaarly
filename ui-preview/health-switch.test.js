"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./views.js");

const all = nodes => nodes.flatMap(n => [n, ...all(n.children || [])]);
const switches = page => all(page.children).filter(n => n.type === "switch");

test("LK-31 Health Connect switches show the saved value and lock while one saves", () => {
  const sx = { otherNutrition: true, syncDrinks: false, weight: true };
  const idle = V.healthSwitch("syncDrinks", sx, {});
  assert.equal(idle.checked, false);
  assert.deepEqual(idle.action, ["toggle", "syncDrinks"]);
  assert.equal(idle.pending, false);

  const ui = { busy: { operation: "healthSwitch", scope: { key: "weight" } } };
  const saving = V.healthSwitch("weight", sx, ui);
  assert.equal(saving.checked, true, "the switch does not move before the write is saved");
  assert.equal(saving.pending, true);
  assert.equal(saving.detail, "Saving…");
  const other = V.healthSwitch("otherNutrition", sx, ui);
  assert.equal(other.action, null, "no second save starts while one is pending");
  assert.equal(other.pending, false);
  assert.equal(other.detail, "");
});

test("LK-31 a failed Health Connect switch save keeps the saved value and names the switch", () => {
  const error = V.healthSwitchError("activeCalories");
  assert.equal(error, "Couldn't save active calories sharing. Try again.");
  const failed = V.healthSwitch("activeCalories", { activeCalories: false }, { healthSwitchErrors: { activeCalories: error } });
  assert.equal(failed.checked, false);
  assert.equal(failed.warning, true);
  assert.equal(failed.detail, error);
  assert.deepEqual(failed.action, ["toggle", "activeCalories"], "the switch stays usable to try again");
});

test("LK-31 the Health Connect page uses the persisted-truth switch for every toggle", () => {
  const state = V.seed();
  const collapsed = V.page(state, { page: "health", fields: {} });
  assert.equal(switches(collapsed).length,4);
  const page = V.page(state, { page: "health", fields: {}, settingsDetails:{healthAI:true}, busy: { operation: "healthSwitch", scope: { key: "steps" } } });
  const found = switches(page);
  assert.equal(found.length, Object.keys(V.healthSwitches).length);
  assert.equal(found.filter(n => n.pending).length, 1);
  assert.ok(found.every(n => n.action === null));
});
