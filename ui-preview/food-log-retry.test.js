"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./views.js");
test("LK-20 LK-24 food log retry distinguishes partial completion and missing rows", () => {
  const targets = [{id:1, removal:false},{id:2,removal:true},{id:3,removal:false}];
  assert.equal(V.foodLogRetryResult(targets,[{id:1,synced:true}],[]).remaining,1);
  assert.equal(V.foodLogRetryResult(targets,[{id:1,synced:true},{id:3,synced:false}],[{id:2}]).remaining,2);
  assert.equal(V.foodLogRetryResult(targets,[{id:1,synced:true},{id:3,synced:true}],[]).message,"Health Connect updated.");
  assert.equal(V.foodLogRetryResult([],[],[]).message,"Nothing to retry.");
});

test("LK-22 food log retry is a sibling rather than a button nested inside Edit",()=>{
  const state=V.seed();
  state.foodLog[0].synced=false;
  const flatten=n=>[n,...(n.children||[]).flatMap(flatten)];
  const nodes=flatten(V.page(state,{page:"foodLog",data:{}}));
  const entry=nodes.find(n=>n.type==="logEntry"&&n.name===state.foodLog[0].name);
  assert.ok(entry);
  assert.ok(nodes.some(n=>n.label==="Retry sync"));
  assert.ok(!flatten(entry).some(n=>n.type==="button"));
});
