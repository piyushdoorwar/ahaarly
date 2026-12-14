"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./views.js");
test("SC-07 LK-24 LK-26 web choices are explicit, scoped and retain a retry", () => {
  assert.equal(V.webProductFeedback(true,true,null,"").canShare,true);
  assert.equal(V.webProductFeedback(false,true,null,"").canShare,false);
  assert.equal(V.webProductFeedback(true,false,null,"").canShare,false);
  assert.equal(V.webProductFeedback(true,true,"share","").enabled,false);
  assert.match(V.webProductFeedback(true,true,"share","").detail,/before requesting/);
  assert.equal(V.webProductFeedback(true,true,"local","").detail,"Saving on this device…");
  assert.equal(V.webProductFeedback(true,true,null,"Try again").enabled,true);
});
test("SC-07 web fixture never shares edited product facts as cited provenance", () => {
  const original = {...V.product,webResult:true};
  assert.equal(V.unchangedWebFixture(original,{...original}),true);
  for (const changed of [{name:"Changed"},{kcal:400},{code:"123"},{amount:50}])
    assert.equal(V.unchangedWebFixture(original,{...original,...changed}),false);
});
test("SC-07 LK-26 pending modal locks both choices and Back; failed review is retained", () => {
  const s = V.seed(), food = {...V.product,webResult:true,sourceUrl:"https://example.invalid/sample-product"};
  s.settings.shareCatalogProducts = true;
  const modal = {id:"webProductReview",data:{food,origin:"foods"}};
  const flat = n => [n,...(n.children || []).flatMap(flat)];
  const controls = m => flat(V.overlay(s,{modal:m}));
  assert.ok(controls({...modal,pending:"share"}).filter(n=>n.type==="button").every(n=>n.action===null));
  const retry = controls({...modal,error:"Try again"});
  assert.deepEqual(retry.find(n=>n.label==="Save and share").action,["saveWebProduct",true]);
  assert.deepEqual(retry.find(n=>n.label==="Save locally").action,["saveWebProduct",false]);
  assert.ok(retry.some(n=>n.text==="Try again"));
  s.settings.shareCatalogProducts=false;
  assert.equal(controls(modal).some(n=>n.label==="Save and share"),false);
});
