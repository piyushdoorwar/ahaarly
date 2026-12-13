const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./views.js");
test("MP-40 LK-24 generation feedback distinguishes pending, failure and available", () => {
  const f = V.mealPlanGenerationFeedback;
  assert.equal(f(false,false,null,true).label,"Revise sample plan");
  assert.equal(f(false,false,null,false).label,"Generate sample plan");
  assert.deepEqual(f(true,true,null,true),{label:"Generating meal plan…",enabled:false,detail:"Nothing is logged while planning."});
  assert.equal(f(true,false,null,true).enabled,false);
  assert.deepEqual(f(false,false,"Connection failed",true),{label:"Retry plan generation",enabled:true,detail:"Connection failed"});
});
