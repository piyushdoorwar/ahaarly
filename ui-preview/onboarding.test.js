"use strict";
const test=require("node:test"),assert=require("node:assert/strict"),V=require("./views.js"),O=require("./onboarding.js");
const nodes=n=>n?[n,...(n.children||[]).flatMap(nodes)]:[];
const all=view=>[...nodes(view),...(view.footer||[]).flatMap(nodes)];
const states=onb=>O.stepStates(onb).map(s=>s.state);
test("ON-03 stepper marks: pending, current, done and skipped are distinct",()=>{
  let onb=O.start();assert.deepEqual(states(onb),["current","pending","pending","pending","pending","pending"]);
  onb=O.advance(onb,"done");onb=O.advance(onb,"done");onb=O.advance(onb,"skipped");
  assert.deepEqual(states(onb),["done","done","skipped","current","pending","pending"]);
  assert.equal(O.announcement(onb),"Step 4 of 6, Backup");
});
test("ON-04 Agree needs the scroll to the end and then the tick",()=>{
  const t={read:false,checked:false,pending:false,error:""};
  assert.equal(O.termsFeedback(t).enabled,false);assert.equal(O.termsFeedback(t).checkEnabled,false);
  assert.equal(O.termsFeedback(t).reason,"Scroll to the end of the Terms first.");
  const read={...t,read:true};assert.equal(O.termsFeedback(read).checkEnabled,true);assert.equal(O.termsFeedback(read).enabled,false);
  assert.equal(O.termsFeedback(read).reason,"Tick the box to continue.");
  assert.equal(O.termsFeedback({...read,checked:true}).enabled,true);
  assert.equal(O.termsFeedback({...read,checked:true,pending:true}).enabled,false);
  assert.equal(O.termsFeedback({...read,checked:true,error:"x"}).label,"Retry");
});
test("ON-04 step 1 renders the reader, tick, Agree and Not now",()=>{
  const view=nodes(V.page(V.seed(),{page:"onboarding",data:{},onboarding:O.start()}));
  assert.ok(view.some(n=>n.type==="termsReader"));assert.ok(view.some(n=>n.type==="stepper"));
  assert.ok(view.some(n=>n.type==="termsCheckbox"&&n.disabled===true));
});
test("ON-06 permission rows, order and Skip",()=>{
  const onb=O.start(),rows=O.permissionRows(onb,true);
  assert.deepEqual(rows.map(r=>r.key),["health","camera","mic"]);assert.ok(rows.every(r=>r.status==="new"&&r.label==="Not asked"));
  assert.deepEqual(O.permissionQueue(onb,true),["health","camera","mic"]);
  assert.equal(O.permissionAction(onb,true).label,"Allow all");
  const asked={...onb,perms:{health:"allowed",camera:"denied",mic:"allowed"}};
  assert.equal(O.permissionAction(asked,true).label,"Continue");assert.equal(O.permissionSummary(asked,true).allowed,2);
  assert.equal(O.permissionRows(asked,true)[1].label,"Skipped");
});
test("ON-09 unavailable Health Connect is skipped by Allow all",()=>{
  const onb=O.start();assert.equal(O.permissionRows(onb,false)[0].label,"Not available");
  assert.deepEqual(O.permissionQueue(onb,false),["camera","mic"]);
});
test("ON-08 credits wait ends calmly and never blocks Skip",()=>{
  const onb={...O.start(),step:5};
  assert.equal(O.creditsView({...onb,credits:{state:"loading"}}).state,"loading");
  assert.match(O.creditsView({...onb,credits:{state:"unavailable"}}).text,/check later in Settings/);
  const view=all(V.page(V.seed(),{page:"onboarding",data:{},onboarding:{...onb,credits:{state:"loading"}}}));
  const skip=view.find(n=>n.type==="button"&&n.label==="Skip");assert.ok(skip&&skip.action);
});
test("ON-10 Back never goes to Terms and there is no Skip all",()=>{
  let onb=O.advance(O.start(),"done");assert.equal(O.canGoBack(onb),false);
  onb=O.advance(onb,"done");assert.equal(O.canGoBack(onb),true);assert.equal(O.goBack(onb).step,2);
  assert.equal(O.skipAll,undefined);
  for(let step=1;step<=6;step++){
    const labels=all(V.page(V.seed(),{page:"onboarding",data:{},onboarding:{...O.start(),step}})).map(n=>n.label);
    assert.ok(!labels.includes("Skip all"),"step "+step);
  }
});
test("ON-13 an existing install starts pre-satisfied steps as done",()=>{
  const onb=O.preSatisfy(O.start(),{granted:["health","camera","mic"],driveConnected:true,creditsAvailable:true});
  assert.equal(O.permissionAction(onb,true).label,"Continue");assert.equal(onb.backup.state,"on");assert.equal(onb.credits.state,"loaded");
});
test("ON-07 existing backup offers Restore or Start fresh",()=>{
  const onb={...O.start(),step:4,backup:{state:"found",error:""}};
  const labels=all(V.page(V.seed(),{page:"onboarding",data:{},onboarding:onb})).filter(n=>n.type==="button").map(n=>n.label);
  assert.ok(labels.includes("Restore it")&&labels.includes("Start fresh"));assert.ok(!labels.includes("Back up to Google Drive"));
});
test("ON-12 the setup has no telemetry text",()=>{
  for(let step=1;step<=6;step++){
    const text=all(V.page(V.seed(),{page:"onboarding",data:{},onboarding:{...O.start(),step}})).map(n=>[n.text,n.label,n.reason].join(" ")).join(" ").toLowerCase();
    assert.ok(!/telemetry|diagnostic/.test(text),"step "+step);
  }
});
test("ON-06 allowing Health Connect turns on every Health Connect switch, including sharing with Claude",()=>{
  for(const key of ["nutrition","otherNutrition","otherDrinks","steps","syncDrinks","weight","height","activeCalories","shareSteps"])assert.ok(O.HEALTH_SWITCHES.includes(key),key);
  assert.match(O.PERMISSIONS[0].reason,/Claude/);
});
const settingsView=(page,extra={})=>all(V.page(V.seed(),{page,data:{},fields:{},...extra}));
test("ON-14 Settings has a Permissions page with the three rows, Drive and Run setup again",()=>{
  assert.ok(settingsView("settings").some(n=>n.label==="Permissions"));
  const view=settingsView("permissions",{onboarding:{...O.start(),finished:true}});
  assert.deepEqual(view.filter(n=>n.type==="onbRow").map(n=>n.title),["Health Connect","Camera","Microphone"]);
  assert.ok(view.some(n=>n.label==="Google Drive backup"&&n.action[1]==="backup"));
  assert.ok(view.some(n=>n.label==="Run setup again"));
});
test("ON-14 a blocked row offers system settings instead of a request",()=>{
  let onb=O.answer(O.start(),"camera",false);assert.equal(O.permissionRows(onb,true)[1].blocked,false);
  onb=O.answer(onb,"camera",false);assert.equal(O.permissionRows(onb,true)[1].blocked,true);
  const view=settingsView("permissions",{onboarding:{...onb,finished:true}});
  assert.ok(view.some(n=>n.label==="Open system settings"));
  assert.equal(view.find(n=>n.type==="onbRow"&&n.title==="Camera").action,null);
  assert.equal(O.permissionRows(O.systemState(onb,{granted:["camera"]}),true)[1].status,"allowed");
});
test("ON-14 Run setup again replays steps 2 to 6 with current states and never Terms",()=>{
  const done={...O.start(),step:6,finished:true,perms:{health:"allowed",camera:"allowed",mic:"new"},
    credits:{state:"loaded",redeemed:true,error:""}};
  const again=O.runAgain(done,{granted:[],revoked:["health"],driveConnected:true});
  assert.equal(again.step,2);assert.equal(again.finished,false);assert.equal(O.canGoBack(again),false);
  assert.deepEqual(states(again),["done","current","pending","pending","pending","pending"]);
  assert.equal(again.perms.health,"new");assert.equal(again.perms.camera,"allowed");
  assert.equal(again.backup.state,"on");assert.equal(again.credits.redeemed,false);
});
test("ON-14 Done does not say none yet to an account with credits",()=>{
  const onb={...O.start(),step:6,credits:{state:"loaded",available:true}};
  assert.equal(O.doneSummary(onb,true)[2].text,"You have credits.");
});
test("ON-04 the reason line keeps its place when there is nothing to say",()=>{
  for(const terms of [{read:true,checked:false},{read:true,checked:true}]){
    const view=all(V.page(V.seed(),{page:"onboarding",data:{},onboarding:{...O.start(),terms:{...O.start().terms,...terms}}}));
    assert.equal(view.filter(n=>n.type==="termsReason").length,1);
  }
});
