"use strict";
const test=require("node:test"),assert=require("node:assert/strict"),V=require("./views.js");
const nodes=n=>n?[n,...(n.children||[]).flatMap(nodes)]:[];
test("DH-26 a day with a fixed plan shows no plan panel on the Dashboard",()=>{
 const s=V.seed();
 s.mealPlan=V.mergePlan({slots:{},chat:[]},V.plannerTurn("Plan my day",V.planSlots(s.profile)).changes);
 const view=nodes(V.page(s,{page:"dashboard",period:"Today",data:{}}));
 assert.ok(!view.some(n=>n.title==="Today's plan"));
 assert.ok(!view.some(n=>n.label==="Open meal plan"));
});
test("DH-25 weekly nutrition cards open the food log from a header icon and keep the selected day",()=>{
 const s=V.seed();
 const cards=V.page(s,{page:"dashboard",period:"Last 7 days",weekDate:V.today,data:{}}).children.flat(Infinity).filter(n=>n&&n.type==="dashcard");
 const calories=cards.find(n=>n.title==="Calories");
 const header=nodes(calories.action);
 const log=header.find(n=>n.label&&n.label.startsWith("Open food log for "));
 assert.deepEqual(log.action,["openLog",V.today]);
 const body=nodes({children:calories.children});
 assert.ok(!body.some(n=>n.label==="Open food log"));
 assert.ok(body.some(n=>n.text==="Weekly balance"),"DH-54 in place of the average");
 assert.ok(body.some(n=>typeof n.text==="string"&&n.text.startsWith("Target ")));
 const fluids=cards.find(n=>n.title==="Fluids");
 assert.ok(!nodes(fluids.action).some(n=>n.label&&n.label.startsWith("Open food log")));
});
test("MP-73 a chosen food is a local chat turn with a proposal card and no AI",()=>{
 const food={...V.dal,amount:1,unit:"bowl",source:"my_food",meal:"Lunch",date:V.today,time:"13:00",id:91};
 const [user,reply]=V.chosenFoodChatTurn(food,V.today,"13:00");
 assert.equal(user.role,"user");assert.equal(user.text,V.dal.name,"CF-22: the amount can change on the card");
 assert.equal(reply.text,"From My Foods");
 assert.equal(reply.proposal.foods.length,1);assert.equal(reply.proposal.foods[0].source,"my_food");
 const milk={id:7,countsInHydration:true};
 const drunk={name:"Invented milk drink",amount:250,unit:"ml",myFoodId:7,source:"my_food",date:V.today,time:"13:00"};
 assert.equal(V.chosenFoodChatTurn(drunk,V.today,"13:00",[milk])[1].proposal.drinks[0].amount,250,"DH-38: a picked drink counts");
 assert.equal(V.savedFluidDrinks([milk],[drunk],[{foodIndex:0}]).length,0,"FU-04: a copied link is not doubled");
 const [,manual]=V.chosenFoodChatTurn({...food,source:"manual"},V.today,"13:00");
 assert.equal(manual.text,"Entered by you");
 assert.equal(V.chosenFoodText({name:"Poha",amount:1.5,unit:"bowl"}),"1.5 bowl Poha");
});
test("MP-73 LK-10 the four local replies draw as one quiet done-line, old sentences included",()=>{
 for (const line of V.localReplyLines) {
  assert.equal(V.localDoneLine({role:"assistant",text:line}),line);
  assert.equal(V.localDoneLine({role:"assistant",text:line+". Review before saving."}),line);
 }
 assert.equal(V.localDoneLine({role:"assistant",text:"Checked the label for you."}),null);
 assert.equal(V.localDoneLine({role:"user",text:"From My Foods"}),null);
 const s=V.seed(),chat=s.chats.find(c=>c.id===s.dayChat)||s.chats[0];
 chat.messages.push(...V.chosenFoodChatTurn({...V.dal,amount:1,unit:"bowl",source:"my_food",meal:"Lunch",date:V.today,time:"13:00",id:92},V.today,"13:00"));
 const view=nodes(V.page(s,{page:"day",data:{},fields:{},photos:[],composer:""}));
 assert.ok(view.some(n=>n.type==="doneLine"&&n.text==="From My Foods"));
 assert.ok(!view.some(n=>n.type==="message"&&n.text==="From My Foods"));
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

test("MP-70 DH-44 the day chat + menu offers Select food and Add water and no planning action",()=>{
 const s=V.seed(),chat=s.chats[0];s.chats=s.chats.filter(c=>c.id!==41);s.dayChat=chat.id;
 const ui={page:"day",data:{},photos:[],composer:"keep draft",modal:{id:"attachments",data:{editor:false}}};
 const menu=()=>nodes(V.overlay(s,ui));
 assert.ok(!JSON.stringify(V.page(s,ui).footer).includes("openMealPlan"));
 const labels=()=>menu().map(n=>n.label);
 for(const label of ["Take photo","Choose photos","Scan barcode","Select food","Add water"])assert.ok(labels().includes(label),label);
 assert.ok(!labels().some(l=>/^Plan /.test(l||"")));
 assert.ok(!JSON.stringify(menu()).includes("openMealPlan"));
 assert.ok(!labels().includes("Enter manually"));
 assert.deepEqual(menu().find(n=>n.label==="Add water").action,["open","editDrink",{date:V.today,chat:true},true]);
 ui.photos=Array(4).fill("sample");assert.equal(menu().find(n=>n.label==="Take photo").action,null);assert.ok(menu().find(n=>n.label==="Add water").action);
 assert.ok(menu().find(n=>n.label==="Select food").action);
 ui.photos=[];ui.modal.data.editor=true;assert.ok(!labels().includes("Select food"));
});
test("FL-13 the Food log has no Add button and Settings has no meal plan switch",()=>{
 const s=V.seed();
 const log=V.page(s,{page:"foodLog",data:{},fields:{}});
 assert.ok(!JSON.stringify(log).includes("Add food"));
 const settings=JSON.stringify(V.page(s,{page:"settings",data:{},fields:{}}));
 assert.ok(!settings.includes("Meal plan suggestion"));
});
