"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./views.js");
test("MP-26 LK-24 LK-26 LK-27 plan action states never imply unconfirmed logging", () => {
  const f = V.mealPlanFeedback;
  assert.deepEqual(f("available", true, true, false, false), {label:"Log this",enabled:true});
  assert.deepEqual(f("available", true, true, true, true), {label:"Preparing review…",enabled:false});
  assert.deepEqual(f("available", true, true, true, false), {label:"Log this",enabled:false});
  assert.deepEqual(f("pending", true, true, false, false), {label:"Review pending",enabled:false});
  assert.deepEqual(f("logged", false, false, false, false), {label:"Logged",enabled:false});
  assert.equal(f("available", false, true, false, false).enabled,false);
  assert.equal(f("available", true, false, false, false).enabled,false);
});
