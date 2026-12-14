"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./views.js");
test("LK-24 LK-26 food review pending and failure are scoped to the exact offer", () => {
  const key = V.foodReviewKey(1,2,3);
  const busy = {operation:"foodReview",scope:{key,dismissing:false}};
  assert.deepEqual(V.foodReviewFeedback({busy},1,2,3),
    {enabled:false,pending:true,dismissing:false,detail:"Preparing review…",failed:false});
  assert.equal(V.foodReviewFeedback({busy},1,2,4).pending,false);
  assert.equal(V.foodReviewFeedback({busy},2,2,3).pending,false);
  assert.equal(V.foodReviewFeedback({busy:{...busy,scope:{key,dismissing:true}}},1,2,3).detail,"Dismissing…");
  const ui = {foodReviewIssues:{[key]:"Couldn't prepare this review. Try again."}};
  assert.equal(V.foodReviewFeedback(ui,1,2,3).failed,true);
  assert.equal(V.foodReviewFeedback(ui,1,2,3).enabled,true);
  assert.equal(V.foodReviewFeedback(ui,1,2,4).failed,false);
});
test("LK-24 LK-26 chooser retains targets and blocks duplicate review while pending", () => {
  const s = V.seed();
  const id = s.foodLog[0].id;
  const modal = {id:"chooseEntry",data:{index:0,targets:[id]}};
  const ui = {modal,busy:{operation:"foodReview",scope:{key:V.foodReviewKey(s.dayChat,0)}}};
  const flatten = n => [n,...(n.children || []).flatMap(flatten)];
  const nodes = flatten(V.overlay(s,ui));
  assert.equal(nodes.find(n => n.type === "link").action,null);
  assert.equal(nodes.find(n => n.label === "Cancel").action,null);
  assert.ok(nodes.some(n => n.text === "Preparing review…"));
  assert.deepEqual(flatten(V.overlay(s,{modal})).find(n => n.type === "link").action,["chatAction",0,id]);
});
