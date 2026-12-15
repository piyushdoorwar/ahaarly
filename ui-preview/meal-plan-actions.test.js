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

test("LK-22 planned meal buttons have distinct contextual accessible names",()=>{
  const state=V.seed(); state.dayChat=41;
  const flatten=n=>[n,...(n.children||[]).flatMap(flatten)];
  const nodes=flatten(V.page(state,{page:"day",data:{}}));
  const actions=nodes.filter(n=>n.label==="Log this");
  assert.equal(actions.length,2);
  assert.equal(new Set(actions.map(n=>n.accessibleLabel)).size,2);
  assert.ok(actions.every(n=>n.accessibleLabel.startsWith("Log this: ")));
});
