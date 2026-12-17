"use strict";
const test=require("node:test"),assert=require("node:assert/strict"),V=require("./views.js");
const nodes=n=>n?[n,...(n.children||[]).flatMap(nodes)]:[];
test("MP-38 MP-67 Today's plan reads the fixed plan and opens the Meal plan tab",()=>{
 const s=V.seed();
 const dash=()=>nodes(V.page(s,{page:"dashboard",period:"Today",data:{}}));
 assert.ok(!dash().some(n=>n.title==="Today's plan"));
 s.mealPlan=V.mergePlan({slots:{},chat:[]},V.plannerTurn("Plan my day",V.planSlots(s.profile)).changes);
 const view=dash();
 assert.ok(view.some(n=>n.title==="Today's plan"));
 assert.ok(view.some(n=>n.text==="0 of 4 meals logged"));
 assert.ok(view.some(n=>n.text==="Next meal"));
 assert.deepEqual(view.find(n=>n.label==="Open meal plan").action,["tab","mealPlan"]);
 for(const slot of V.planSlots(s.profile)){const built=V.planSlotProposal(s,slot);s.foodLog.push({...built.proposal.foods[0],id:900+s.foodLog.length,fixturePlanLink:{...built.proposal.planLink}});}
 const complete=dash();
 assert.ok(complete.some(n=>n.text==="All planned meals logged"));assert.ok(!complete.some(n=>n.text==="Next meal"));
 s.mealPlan.slots={};assert.ok(!dash().some(n=>n.title==="Today's plan"));
});
test("MP-40..42 MP-67 suggestion is daily-only, hides once a plan exists and respects dismiss and preference",()=>{
 const s=V.seed(),chat=s.chats[0];assert.equal(V.planSuggestion(s,chat),"Plan today's meals");
 s.foodLog=[];assert.equal(V.planSuggestion(s,chat),"Plan today's meals");
 assert.equal(V.planSuggestion(s,s.chats[1]),"");s.settings.mealPlanSuggestion=false;assert.equal(V.planSuggestion(s,chat),"");
 s.settings.mealPlanSuggestion=true;s.mealPlanDismissedDay=V.today;assert.equal(V.planSuggestion(s,chat),"");
 delete s.mealPlanDismissedDay;s.mealPlan={slots:{lunch:{title:"Dal",items:[{name:"Dal",portion:"1 bowl",kcal:200,p:10,c:20,f:5,fiber:5}]}},chat:[]};
 assert.equal(V.planSuggestion(s,chat),"");
 s.mealPlan.slots={};assert.equal(V.planSuggestion(s,chat),"Plan today's meals");
});
test("MP-67 a typed planning request in the food chat points to the Meal plan tab",()=>{
 const s=V.seed(),chat=s.chats[0];
 const answer=V.responseTo("Plan today's meals",[],chat,s);
 assert.match(answer.text,/Meal plan tab/);
 assert.equal(answer.mealPlanFixture,undefined);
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
 const view=V.page(s,{page:"profile",data:{section:"food"},fields:{}});assert.ok(nodes(view).some(n=>n.label==="Peanuts"));assert.ok(view.footer.some(n=>n.type==="profileSave"));
 assert.ok(V.profileBlockReason({notes:"x".repeat(301),notesEdited:true}));assert.equal(V.profileBlockReason({notes:"x".repeat(301)}),"");
});

test("MP-40 planning shortcut lives in the day chat + menu only",()=>{
 const s=V.seed(),chat=s.chats[0];s.chats=s.chats.filter(c=>c.id!==41);s.dayChat=chat.id;
 const ui={page:"day",data:{},photos:[],composer:"keep draft",modal:{id:"attachments",data:{editor:false}}};
 const menu=()=>nodes(V.overlay(s,ui));
 assert.ok(!JSON.stringify(V.page(s,ui).footer).includes("openMealPlan"));
 assert.ok(!JSON.stringify(V.page(s,ui).footer).includes("Dismiss meal plan suggestion"));
 const labels=()=>menu().map(n=>n.label);
 assert.ok(labels().includes("Plan today's meals"));
 assert.deepEqual(menu().find(n=>n.label==="Plan today's meals").action,["openMealPlan"]);
 assert.ok(labels().includes("Take photo"));assert.ok(labels().includes("Scan barcode"));
 ui.photos=Array(4).fill("sample");assert.equal(menu().find(n=>n.label==="Take photo").action,null);
 assert.ok(menu().find(n=>n.label==="Plan today's meals").action);
 ui.photos=[];
 s.foodLog=[];assert.ok(labels().includes("Plan today's meals"));
 ui.modal.data.editor=true;assert.ok(!labels().includes("Plan today's meals"));
 ui.modal.data.editor=false;s.settings.mealPlanSuggestion=false;assert.ok(!labels().includes("Plan today's meals"));
});
