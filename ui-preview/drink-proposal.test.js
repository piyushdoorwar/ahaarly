const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./demo.js");
const date = V.addDate(V.today, -2);
const source = {id:"drink", name:"Water", amount:250, date, time:"12:30"};
test("CF-04a LK-27 proposal validation and linked timing", () => {
  const check = draft => V.drinkProposalValidation(source, draft);
  for (const amount of ["", "0", "-1", "Infinity", "100001"])
    assert.equal(check({amount}).field, "amount");
  assert.equal(check({date:"invalid"}).field, "date");
  assert.equal(check({time:"24:00"}).field, "time");
  assert.equal(check({amount:"250,5"}).drink.amount, 250.5);
  assert.equal(check({amount:"100000"}).reason, "");
  const future = V.drinkProposalValidation(source, {date, time:"03:00"}, new Date(date + "T12:00:00"));
  assert.equal(future.field, "time");
  assert.equal(V.drinkProposalValidation({...source,foodEntryId:"food"}, {date:"invalid",time:"invalid"}).drink.date,date);
  assert.equal(source.amount,250);
});
test("CF-04a stale and resolved snapshots cannot be applied", () => {
  const proposal = {drinks:[source], foods:[]};
  const snapshot = JSON.stringify(source);
  assert.equal(V.drinkProposalCurrent(proposal,snapshot,0),true);
  assert.equal(V.drinkProposalCurrent({...proposal,resolution:"saved"},snapshot,0),false);
  assert.equal(V.drinkProposalCurrent({drinks:[{...source,amount:300}]},snapshot,0),false);
  assert.equal(V.drinkProposalCurrent({drinks:[]},snapshot,0),false);
});
