const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./demo.js");
const food = {name:"Rice", kcal:100, p:0, c:20, f:0};
const review = {foods:[food],drinks:[]};
test("CF-11 LK-27 final review gates and invalid values", () => {
  assert.equal(V.reviewSaveReason(review),"");
  assert.match(V.reviewSaveReason(review,[],true),/progress/);
  assert.match(V.reviewSaveReason({...review,resolution:"saved"}),/changed/);
  assert.match(V.reviewSaveReason({foods:[],drinks:[]}),/Add an item/);
  for (const kcal of [-1, Infinity, NaN, 100001, "100"]) {
    assert.match(V.reviewSaveReason({foods:[{...food,kcal}],drinks:[]}),/Rice.*Energy/);
  }
  assert.equal(V.reviewSaveReason({foods:[],drinks:[{name:"Water",amount:250}]}),"");
  assert.match(V.reviewSaveReason({foods:[],drinks:[{name:"Water",amount:0}]}),/Water.*volume/);
  assert.equal(V.reviewNutrientInvalid({kcal:null},"kcal",100000),false);
});
