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
