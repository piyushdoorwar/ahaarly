const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./demo.js");
const food = {name:"Rice", amount:1, unit:"serving", date:V.today, time:"12:00", kcal:0, p:0, c:0, f:0};
test("CF-02 CF-10 LK-27 entry edit reason and correction", () => {
  assert.equal(V.entryEditReason(food),"");
  for (const [patch, expected] of [
    [{name:""}, /name/], [{date:"invalid"}, /date/], [{amount:0}, /quantity/],
    [{unit:""}, /unit/], [{time:"24:00"}, /time/], [{p:""}, /protein/i],
    [{kcal:-1}, /energy/i], [{f:Infinity}, /fat/i]
  ]) assert.match(V.entryEditReason({...food,...patch}),expected);
  assert.equal(V.entryEditReason({...food,amount:"1,5"}),"");
  assert.equal(V.entryEditReason({...food,fiber:""}),"");
});
