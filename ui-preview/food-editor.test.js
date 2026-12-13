"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./views.js");
const valid = {name:"Food", amount:1, unit:"serving", kcal:0, p:0, c:0, f:0};
test("LK-27 required food values and zero nutrition", () => {
  assert.match(V.foodEditorBlockReason({...valid,name:""}), /name/);
  assert.match(V.foodEditorBlockReason({...valid,amount:0}), /portion/);
  assert.match(V.foodEditorBlockReason({...valid,p:""}), /protein/);
  assert.equal(V.foodEditorBlockReason(valid), "");
});
test("LK-27 optional unknown, invalid and equivalent inputs", () => {
  assert.equal(V.foodEditorBlockReason({...valid,fiber:""}), "");
  assert.match(V.foodEditorBlockReason({...valid,fiber:-1}), /range/);
  assert.match(V.foodEditorBlockReason({...valid,sodium:"bad"}), /range/);
  assert.match(V.foodEditorBlockReason({...valid,equivalent:0,equivalentUnit:"g"}), /equivalent/);
  assert.match(V.foodEditorBlockReason(valid,"g"), /requested/);
  assert.equal(V.foodEditorBlockReason({...valid,equivalent:100,equivalentUnit:"g"},"g"), "");
});
test("LK-27 editor fixture exposes the gate in the footer", () => {
  const state = V.seed();
  const ui = {modal:{id:"foodEditor",data:{food:valid},draft:{name:""}}};
  const footer = V.overlay(state,ui).children.find(n=>n.type==="foodEditorSave");
  assert.match(footer.reason,/name/);
  ui.modal.draft.name = "Food";
  assert.equal(V.overlay(state,ui).children.find(n=>n.type==="foodEditorSave").reason,"");
});

test("RSI-05 interrupted My Foods review distinguishes existing, missing and conflicting receipt", () => {
  const reviewed = {...valid,id:"reviewed"};
  const review = {food:reviewed};
  assert.equal(V.reviewedFoodSaveState(review, undefined),"ready");
  assert.equal(V.reviewedFoodSaveState(review, {...reviewed}),"saved");
  assert.equal(V.reviewedFoodSaveState(review, {...reviewed,p:2}),"conflict");
  const original = {...reviewed,p:2};
  assert.equal(V.reviewedFoodSaveState({...review,original}, original),"ready");
  assert.equal(V.reviewedFoodSaveState({...review,original}, undefined),"conflict");
});
