"use strict";
const test=require("node:test"),assert=require("node:assert/strict"),N=require("./navigation-review.js");
const V=require("./views.js");
const nodes=n=>n?[n,...(n.children||[]).flatMap(nodes)]:[];

test("NV-14 back from a tab returns to the previous tab, then Chat, then nothing",()=>{
 let trail=["day"];
 trail=N.recordTab(trail,"foodLog");trail=N.recordTab(trail,"profile");
 assert.deepEqual(trail,["day","foodLog","profile"]);
 let step=N.tabBack(trail);assert.equal(step.page,"foodLog");trail=step.trail;
 step=N.tabBack(trail);assert.equal(step.page,"day");trail=step.trail;
 assert.equal(N.tabBack(trail),null);
});

test("NV-14 reopening a tab moves it to the end and opening Chat clears the trail",()=>{
 let trail=["day"];
 for(const page of ["foodLog","dashboard","foodLog"])trail=N.recordTab(trail,page);
 assert.deepEqual(trail,["day","dashboard","foodLog"]);
 assert.equal(N.tabBack(trail).page,"dashboard");
 assert.deepEqual(N.recordTab(trail,"day"),["day"]);
 assert.deepEqual(N.recordTab(["day","foodLog"],"foods"),["day","foodLog"]);
});

test("UC-16 a selected chip is marked beyond colour, except in the segmented period switch",()=>{
 const s=V.seed();
 const food=nodes({children:V.page(s,{page:"profile",data:{section:"food"},fields:{}}).children}).filter(n=>n.type==="chip");
 assert.ok(food.some(n=>n.selected));assert.ok(food.every(n=>n.check!==false));
 const dash=nodes({children:V.page(s,{page:"dashboard",period:"Today",data:{}}).preBody}).filter(n=>n.type==="chip");
 assert.ok(dash.length&&dash.every(n=>n.check===false));
});

test("UC-18 empty states say what to do next",()=>{
 const s=V.seed();s.calls=[];
 const text=n=>JSON.stringify(n);
 assert.match(text(V.page(s,{page:"usage",data:{}}).children),/No AI requests yet/);
});

test("NV-15 nested Settings and Backup preserve only the Profile root and one tap is not a no-op",()=>{
 const root={page:"profile",data:{section:"targets"},fields:{calories:"2000"},returnScroll:42};
 const ui={page:"backup",data:{},fields:{},history:[root,{page:"settings",data:{},fields:{}}]};
 assert.deepEqual(N.tabPlace(ui),{page:"profile",data:{section:"targets"},fields:{calories:"2000"},date:undefined,returnScroll:42});
 assert.equal(N.profileConnectionPage(ui),true);
 assert.equal(N.profileConnectionPage({...ui,history:[{page:"day"}]}),false);
 assert.equal(N.tabNoOp(ui,"profile",{}),false);
 assert.equal(N.tabNoOp({...root,history:[]},"profile",{}),true);
 assert.equal(N.tabNoOp({...root,history:[]},"profile",{section:"targets"}),false);
 assert.equal(N.tabPlace({page:"settings",history:[]}),null);
});

test("NB-01 LK-74 one 200ms fade-through timing with a 0.98 scale, disabled for reduced motion",()=>{
 assert.deepEqual(N.screenFadeTiming(false),{exit:70,enter:130,scale:.98});
 assert.equal(N.screenFadeTiming(true),null);
 assert.equal(N.screenTransition("day","dashboard",false).kind,"fade");
 assert.equal(N.screenTransition("day","dashboard",true),null);
});
test("LK-75 LK-76 rows grow into their page; Profile, Settings and setup steps move on the X axis",()=>{
 assert.deepEqual(N.screenTransition("foods","foodDetail",false),{kind:"grow",opening:true,duration:350});
 assert.deepEqual(N.screenTransition("nutrition","dashboard",false),{kind:"grow",opening:false,duration:350});
 assert.deepEqual(N.screenTransition("profile:overview","profile:targets",false),{kind:"axis",direction:1,duration:250});
 assert.deepEqual(N.screenTransition("backup","settings",false),{kind:"axis",direction:-1,duration:250});
 assert.deepEqual(N.screenTransition("onboarding:3","onboarding:2",false),{kind:"axis",direction:-1,duration:250});
 assert.equal(N.screenTransition("profile:overview","day",false).kind,"fade");
 assert.equal(N.screenTransition("credits","usage",false).kind,"fade");
});
test("PR-19 NV-15 Daily targets opened from the Dashboard never becomes Profile's remembered place",()=>{
 const ui={page:"profile",data:{section:"targets",dashboard:true},fields:{calories:"1800"},history:[{page:"dashboard",data:{},fields:{}}]};
 assert.equal(N.tabPlace(ui).page,"dashboard");
});
