"use strict";
const test=require("node:test"),assert=require("node:assert/strict"),V=require("./views.js");
const nodes=n=>n?[n,...(n.children||[]).flatMap(nodes)]:[];
test("MP-38 active plan dashboard comes from its owning chat and uses linked logged state",()=>{
 const s=V.seed(),p=V.activeTodayPlan(s);assert.equal(p.chat.id,41);assert.equal(V.fixturePlanTotal(p.plan),1230);
 const view=nodes(V.page(s,{page:"dashboard",period:"Today",data:{}}));
 assert.ok(view.some(n=>n.title==="Today's plan"));assert.ok(view.some(n=>n.text?.includes("1 of 3 meals logged")));assert.ok(view.some(n=>n.text==="Next meal"));assert.ok(view.some(n=>n.text===p.plan.meals[1].title));
 for(const meal of p.plan.meals){const link=V.fixtureMealLink(p.chat,p.plan,meal);s.foodLog.push({date:link.date,meal:link.slot,fixturePlanLink:link});}
 const complete=nodes(V.page(s,{page:"dashboard",period:"Today",data:{}}));
 assert.ok(complete.some(n=>n.text==="All planned meals logged"));assert.ok(!complete.some(n=>n.text==="Next meal"));
 assert.deepEqual(view.find(n=>n.label==="Open in chat").action,["selectChat",41,p.index]);
 p.plan.discarded=true;assert.ok(!nodes(V.page(s,{page:"dashboard",period:"Today",data:{}})).some(n=>n.title==="Today's plan"));
});
test("MP-40..42 suggestion is daily-only and respects active plan, dismiss and preference",()=>{
 const s=V.seed(),chat=s.chats[0];assert.equal(V.planSuggestion(s,chat),"");
 s.chats=s.chats.filter(c=>c.id!==41);assert.equal(V.planSuggestion(s,chat),"Plan the rest of today");
 s.foodLog=[];assert.equal(V.planSuggestion(s,chat),"Plan today's meals");
 assert.equal(V.planSuggestion(s,s.chats[1]),"");s.settings.mealPlanSuggestion=false;assert.equal(V.planSuggestion(s,chat),"");
 s.settings.mealPlanSuggestion=true;s.mealPlanDismissedDay=V.today;assert.equal(V.planSuggestion(s,chat),"");
 delete s.mealPlanDismissedDay;chat.messages.push({role:"user",text:"Plan tomorrow's meals",date:V.today});assert.equal(V.planSuggestion(s,chat),"");
});
test("DH-20 refresh outcomes retain count on failure and distinguish empty and permission loss",()=>{
 const s=V.seed();s.settings.steps=true;
 assert.equal(V.stepsProjection(s.settings,"working",null).value,5930);
 const failed=V.finishStepsFixture("steps-refresh-failure",5930);assert.equal(failed.value,5930);assert.ok(failed.failed);
 assert.equal(V.finishStepsFixture("steps-refresh-empty",5930).value,null);
 assert.equal(V.finishStepsFixture("steps-refresh-updated",5930).value,6450);
 assert.equal(V.stepsProjection({...s.settings,steps:false},"working",failed).value,null);
 assert.equal(V.stepsProjection(s.settings,"health-unavailable",failed).value,null);
});

test("MP-01..04 structured preferences preserve unknown IDs and don't infer country",()=>{
 const s=V.seed();assert.equal(s.profile.country,"");
 assert.deepEqual(V.toggleProfileChoice({allergies:["future_id","milk"]},"allergies","egg"),["future_id","milk","egg"]);
 assert.deepEqual(V.toggleProfileChoice({allergies:["future_id","milk"]},"allergies","milk"),["future_id"]);
 assert.equal(V.toggleProfileChoice({diet:"vegan"},"diet","jain"),"jain");
 assert.ok(V.countryChoices("India").some(([code])=>code==="IN"));
 const view=V.page(s,{page:"profile",data:{},fields:{}});assert.ok(nodes(view).some(n=>n.label==="Peanuts"));assert.ok(view.footer.some(n=>n.type==="profileSave"));
 assert.ok(V.profileBlockReason({notes:"x".repeat(301),notesEdited:true}));assert.equal(V.profileBlockReason({notes:"x".repeat(301)}),"");
});

test("MP-40 planning shortcut lives in the day chat + menu only",()=>{
 const s=V.seed(),chat=s.chats[0];s.chats=s.chats.filter(c=>c.id!==41);s.dayChat=chat.id;
 const ui={page:"day",data:{},photos:[],composer:"keep draft",modal:{id:"attachments",data:{editor:false}}};
 const menu=()=>nodes(V.overlay(s,ui));
 assert.ok(!JSON.stringify(V.page(s,ui).footer).includes("sendPlanSuggestion"));
 assert.ok(!JSON.stringify(V.page(s,ui).footer).includes("Dismiss meal plan suggestion"));
 const labels=()=>menu().map(n=>n.label);
 assert.ok(labels().includes("Plan the rest of today"));
 assert.deepEqual(menu().find(n=>n.label==="Plan the rest of today").action,["sendPlanSuggestion"]);
 assert.ok(labels().includes("Take photo"));assert.ok(labels().includes("Scan barcode"));
 ui.photos=Array(4).fill("sample");assert.equal(menu().find(n=>n.label==="Take photo").action,null);
 assert.ok(menu().find(n=>n.label==="Plan the rest of today").action);
 ui.photos=[];
 s.foodLog=[];assert.ok(labels().includes("Plan today's meals"));
 ui.modal.data.editor=true;assert.ok(!labels().includes("Plan today's meals"));
 ui.modal.data.editor=false;s.settings.mealPlanSuggestion=false;assert.ok(!labels().includes("Plan today's meals"));
});
