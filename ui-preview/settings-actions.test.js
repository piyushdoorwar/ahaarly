"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./views.js");
test("LK-27 profile optional fields and precise bounds", () => {
  assert.equal(V.profileBlockReason({},2026),"");
  assert.match(V.profileBlockReason({year:"1899"},2026),/birth year/);
  assert.match(V.profileBlockReason({calories:499}),/calories/);
  assert.match(V.profileBlockReason({protein:"1.5"}),/protein/);
  assert.match(V.profileBlockReason({fluids:0}),/fluid/);
  assert.match(V.profileBlockReason({steps:-1}),/step/);
  assert.equal(V.profileBlockReason({year:2026,calories:500,protein:1,fluids:1,steps:1},2026),"");
});
test("LK-27 profile gate recovers when input is corrected", () => {
  const state = V.seed();
  const ui = {page:"profile",data:{section:"targets"},fields:{calories:"499"}};
  const get = () => V.page(state,ui).footer.find(n=>n.type==="profileSave");
  assert.match(get().reason,/calories/);
  ui.fields.calories = "500";
  assert.equal(get().reason,"");
  ui.busy = {operation:"profileSave"};
  assert.equal(get().busy,true);
  assert.equal(get().pending,true);
});
