const test = require("node:test");
const assert = require("node:assert/strict");
const D = require("./demo.js");

function fixture() {
  const s = D.seed(), chat = s.chats.find(c => c.id === 41), plan = chat.messages[0].mealPlanFixture;
  const link = D.fixtureMealLink(chat,plan,plan.meals[1]);
  const status = () => D.fixtureMealProjection(chat,link,s.foodLog);
  const request = {role:"user",fixtureRequest:{link,status:"awaiting"}};
  const response = {role:"assistant",proposal:D.fixtureMealProposal(link)};
  return {s,chat,plan,link,status,request,response};
}
test("MP-26/27 fixture derives pending and logged from durable linked records", () => {
  const {s,chat,plan,link,status,request,response} = fixture();
  assert.equal(D.fixtureMealProjection(chat,D.fixtureMealLink(chat,plan,plan.meals[0]),s.foodLog).state,"logged");
  assert.equal(status().state,"available");
  chat.messages.push(request);
  assert.equal(status().state,"pending");
  request.fixtureRequest.status = "retry";
  assert.equal(D.fixtureRequestReason(chat,request,s.foodLog),"");
  assert.equal(status().requestIndex,1);
  request.fixtureRequest.status = "resolved";
  chat.messages.push(response);
  assert.equal(status().reviewIndex,2);
  assert.equal(D.reviewSaveReason(response.proposal,s.foodLog,false,chat),"");
  const rows = response.proposal.foods.map((f,i) => ({...f,id:100+i,fixturePlanLink:link}));
  delete response.proposal;
  s.foodLog.push(...rows);
  assert.equal(status().state,"logged");
  rows[0].meal = "Dinner";
  assert.equal(status().state,"logged");
  s.foodLog = s.foodLog.filter(f => f.id !== 101);
  // The projection is recalculated from the current log; no stored Logged flag.
  assert.equal(D.fixtureMealProjection(chat,link,s.foodLog).state,"available");
});
test("MP-26a stale and duplicate requests are blocked while existing reviews survive replacement", () => {
  const {s,chat,plan,link,status,request,response} = fixture();
  chat.messages.push(request);
  const duplicate = structuredClone(request);
  chat.messages.push(duplicate);
  assert.match(D.fixtureRequestReason(chat,request,s.foodLog),/already/);
  chat.messages.pop();
  plan.replaced = true;
  D.invalidateFixtureRequests(chat,plan);
  assert.equal(request.fixtureRequest.status,"obsolete");
  assert.match(D.fixtureRequestReason(chat,request,s.foodLog),/obsolete/);
  chat.messages.push(response);
  assert.equal(status().state,"pending");
  assert.equal(D.reviewSaveReason(response.proposal,s.foodLog,false,chat),"");
  response.proposal.resolution = "superseded";
  assert.equal(status().state,"available");
});
test("MP-26a linked review blocks wrong day/slot existing entry orphan and duplicate", () => {
  const {s,chat,link,response} = fixture();
  chat.messages.push(response);
  const review = response.proposal;
  const check = changed => D.reviewSaveReason(changed,s.foodLog,false,chat);
  const food = review.foods[0];
  assert.match(check({...review,foods:[{...food,meal:"Dinner"}]}),/original/);
  assert.match(check({...review,foods:[{...food,date:D.addDate(link.date,-1)}]}),/original/);
  assert.match(check({...review,foods:[{...food,id:11}]}),/new food/);
  assert.match(check({...review,foods:[],drinks:[{name:"Water",amount:250,date:link.date}]}),/new food/);
  assert.match(check({...review,planLink:{...link,chatId:999}}),/no longer exists/);
  assert.match(check({...review}),/Another review/);
  s.foodLog.push({...food,id:100,fixturePlanLink:link});
  assert.match(check(review),/already logged/);
});
test("MP-27a discarded requests and reviews, orphans and restored resolved proposals do not keep pending", () => {
  const {s,chat,plan,link,status,request,response} = fixture();
  chat.messages.push(request);
  request.fixtureRequest.status = "discarded";
  assert.equal(status().state,"available");
  chat.messages.push(response);
  assert.equal(status().state,"pending");
  delete response.proposal;
  assert.equal(status().state,"available");
  chat.messages.push({proposal:{...D.fixtureMealProposal(link),resolution:"saved"}});
  const restored = structuredClone(chat);
  assert.equal(D.fixtureMealProjection(restored,link,s.foodLog).state,"available");
  assert.equal(D.fixtureMealProjection(restored,{...link,planId:999},s.foodLog).state,"available");
  assert.equal(D.nextFixturePlanId(chat),plan.fixtureId+1);
});

test("MP-26a typed corrections inherit the link and reject wrong-slot or day replacements before superseding", () => {
  const {s,chat,link,response} = fixture();
  chat.messages.push(response);
  const original = response.proposal;
  const revised = D.responseTo("Actually make dal tadka 2 bowls",[],chat,s);
  assert.equal(revised.supersedes,response);
  assert.deepEqual(revised.proposal.planLink,link);
  assert.equal(revised.proposal.foods[0].amount,2);
  for (const input of ["Move dal tadka to dinner", "Actually dal tadka was yesterday"]) {
    const denied = D.responseTo(input,[],chat,s);
    assert.equal(denied.proposal,undefined);
    assert.match(denied.text,/existing review is unchanged/);
  }
  assert.equal(response.proposal,original);
  assert.equal(original.resolution,undefined);
});
