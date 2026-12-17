"use strict";
const test=require("node:test"),assert=require("node:assert/strict"),V=require("./views.js");
const nodes=n=>n?[n,...(n.children||[]).flatMap(nodes)]:[];
test("ST-20 PR-17 glass size lives in Profile > Daily targets with the same reason, and Settings has none",()=>{
 const s=V.seed();assert.equal(V.glassSize(s.settings),250);
 for(const input of ["",0,-1,"NaN",100001])assert.match(V.glassSizeReason(input),/greater than 0/);
 assert.equal(V.glassSizeReason("330,5"),"");
 const ui={page:"profile",data:{section:"targets"},fields:{glassMl:"0"}};
 const save=()=>V.page(s,ui).footer.find(n=>n.type==="profileSave");
 assert.match(save().reason,/greater than 0/);
 ui.fields.glassMl="330,5";assert.equal(save().reason,"");
 assert.ok(nodes(V.page(s,{page:"profile",data:{section:"targets"},fields:{}})).some(n=>n.label==="250 mL"));
 const settings=nodes(V.page(s,{page:"settings",data:{}}));
 assert.ok(!settings.some(n=>n.title==="Glass size"));
 s.settings.quickGlassMl=330.5;
 assert.ok(nodes(V.overlay(s,{modal:{id:"editDrink"}})).some(n=>n.label==="330.5 mL"));
});
test("ST-21 persisted Settings fields lock and show scoped retry",()=>{
 const s=V.seed();const ui={page:"settings",data:{},busy:{operation:"preference",scope:{key:"retention"}}};
 const n=nodes(V.page(s,ui));
 assert.ok(n.some(n=>n.key==="retention"&&n.disabled));assert.ok(n.some(n=>n.text==="Saving…"));
 assert.ok(n.filter(n=>n.type==="switch").every(n=>!n.action));
 assert.equal(V.validPreviewPreference("retention","forever maybe"),false);
 assert.equal(V.validPreviewPreference("quickGlassMl","250"),false);
 delete ui.busy;ui.preferenceErrors={retention:{wanted:"7 days",message:"Couldn't save photo retention. Try again."}};
 assert.ok(nodes(V.page(s,ui)).some(n=>n.label==="Retry"&&n.action[1]==="retention"));
});
test("PK-19 packaged save preference sets initial choice, explicit choice overrides and saved match cannot duplicate",()=>{
 const s=V.seed(),m={id:"packaged",data:{food:V.product},draft:{}};
 const checked=()=>nodes(V.overlay(s,{modal:m})).find(n=>n.label==="Save to My Foods");
 assert.equal(checked().checked,true);s.settings.savePackagedFoods=false;assert.equal(checked().checked,false);
 m.draft.add=true;assert.equal(checked().checked,true);
 m.data.saved=true;assert.equal(checked(),undefined);
});

test("LR-05/CF-11 local label proposal has a valid food day, time and meal before review",()=>{
 const proposal=V.labelProposal("Synthetic snack",50,V.today,"12:00");
 assert.equal(proposal.date,V.today);assert.equal(proposal.time,"12:00");assert.equal(proposal.meal,"Other");
 assert.equal(proposal.kcal,50);assert.equal(V.labelProposal("Synthetic snack",50,V.today,"25:00"),null);
 const s=V.seed(),ui={modal:{id:"review",data:{source:"manual"}},review:{foods:[proposal],drinks:[]}};
 assert.equal(V.overlay(s,ui).title,"Review and save");s.settings.nutrition=true;assert.equal(V.overlay(s,ui).title,"Save to Health Connect");
});
