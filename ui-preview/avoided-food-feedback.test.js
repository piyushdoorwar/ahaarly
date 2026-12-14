"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./views.js");

test("MP-35 LK-24 pending is scoped; interrupted claims have no retry", () => {
  const saving = V.avoidedFoodFeedback("okra", "confirming_preference", true, true, false);
  assert.equal(saving.detail, "Saving preference…");
  assert.equal(saving.enabled, false);
  assert.equal(V.avoidedFoodFeedback("okra", "ready", true, true, true).detail, "Dismissing…");
  assert.equal(V.avoidedFoodFeedback("peas", "ready", true, false, false).detail, "Wait for the current action to finish.");
  assert.equal(V.avoidedFoodFeedback("okra", "confirming_preference", false, false, false).open, false);
  assert.equal(V.avoidedFoodFeedback("okra", "confirmed", false, false, false).title, "Added okra to foods you avoid");
});

test("MP-35 LK-20 local storage rejection rolls back both offer and preferences", () => {
  const profile = {avoidedFoods:["peas"], allergies:["milk"]};
  const offer = {name:"okra", state:"ready"};
  assert.equal(V.finishAvoidedFoodFixture(profile, offer, false, () => { throw Error("storage"); }), false);
  assert.equal(offer.state, "ready");
  assert.deepEqual(profile.avoidedFoods, ["peas"]);
  assert.equal(V.finishAvoidedFoodFixture(profile, offer, false, () => {}), true);
  assert.deepEqual(profile.avoidedFoods, ["peas", "okra"]);
  assert.deepEqual(profile.allergies, ["milk"]);
  assert.equal(V.finishAvoidedFoodFixture(profile, offer, false, () => { throw Error("duplicate"); }), false);
  assert.equal(offer.state, "confirmed");
  const other = {name:"spinach",state:"offered"};
  assert.equal(V.finishAvoidedFoodFixture(profile, other, true, () => {}), true);
  assert.equal(other.state, "dismissed");
  assert.deepEqual(profile.avoidedFoods, ["peas","okra"]);
});
