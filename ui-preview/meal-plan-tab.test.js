"use strict";
const test=require("node:test"),assert=require("node:assert/strict"),V=require("./views.js");
const nodes=n=>n?[n,...(n.children||[]).flatMap(nodes)]:[];
const texts=screen=>[...(screen.preBody||[]),...screen.children,...(screen.footer||[])].flatMap(nodes).map(n=>n.text||n.label).filter(Boolean);
const planned=()=>{
 const state=V.seed();
 state.mealPlan=V.mergePlan({slots:{},chat:[]},V.plannerTurn("Plan my day",V.planSlots(state.profile)).changes);
 state.mealPlan.chat=[];
 return state;
};

test("MP-60 MP-61 slot tabs follow the meals chosen in Profile",()=>{
 const state=V.seed();
 const tabs=screen=>nodes({children:screen.preBody}).filter(n=>n.type==="chip").map(n=>n.label);
 assert.deepEqual(tabs(V.page(state,{page:"mealPlan"})),["Breakfast","Lunch","Snack","Dinner"]);
 state.profile.mealSlots=["lunch","dinner"];
 assert.deepEqual(tabs(V.page(state,{page:"mealPlan"})),["Lunch","Dinner"]);
 assert.deepEqual(V.toggleProfileChoice({mealSlots:["dinner"]},"mealSlots","dinner"),["dinner"]);
});

test("MP-63 an edit replaces only the listed slots and an empty slot clears",()=>{
 const state=planned();
 const before=state.mealPlan.slots;
 const turn=V.plannerTurn("Swap dinner for something lighter",V.planSlots(state.profile));
 assert.deepEqual(Object.keys(turn.changes),["dinner"]);
 const next=V.mergePlan(state.mealPlan,turn.changes);
 assert.equal(next.slots.lunch.title,before.lunch.title);
 assert.notEqual(next.slots.dinner.title,before.dinner.title);
 assert.equal(V.mergePlan(next,{dinner:{title:"",items:[]}}).slots.dinner,undefined);
});

test("MP-60 MP-64 the table shows the selected slot, totals and no chat card",()=>{
 const state=planned();
 const screen=V.page(state,{page:"mealPlan",planSlot:"lunch",planUpdated:["lunch"]});
 const all=texts(screen);
 assert.ok(all.includes("Dal, roti and salad"));
 assert.ok(all.some(t=>/^Planned today: .* of 2,?000 kcal/.test(t)));
 assert.ok(all.includes("Updated"));
 assert.ok(all.includes("Add to today's log"));
 const empty=V.page(V.seed(),{page:"mealPlan"});
 assert.ok(texts(empty).includes("Nothing planned"));
 assert.equal(nodes({children:empty.children}).find(n=>n.type==="button"&&n.label==="Add to today's log"),undefined);
});

test("MP-65 MP-66 Add to today's log builds a linked review with no AI call and projects the state",()=>{
 const state=planned();
 assert.equal(V.planSlotProjection(state,"lunch").state,"available");
 const built=V.planSlotProposal(state,"lunch");
 assert.match(built.text,/^Had lunch as planned: dal tadka/);
 assert.ok(built.proposal.foods.every(f=>f.meal==="Lunch"&&f.date===V.today&&f.id==null));
 const chat=V.planTodayChat(state);
 chat.messages.push({role:"user",text:built.text},{role:"assistant",proposal:built.proposal});
 assert.equal(V.planSlotProjection(state,"lunch").state,"pending");
 assert.equal(V.reviewSaveReason(built.proposal,state.foodLog,false,chat),"");
 const screen=V.page(state,{page:"mealPlan",planSlot:"lunch"});
 assert.ok(texts(screen).includes("Review pending in chat"));
 assert.equal(nodes({children:screen.preBody}).find(n=>n.type==="button"&&n.label==="Review pending in chat").action,null);
 chat.messages.pop();
 state.foodLog.push({...built.proposal.foods[0],id:900,fixturePlanLink:{...built.proposal.planLink}});
 assert.equal(V.planSlotProjection(state,"lunch").state,"logged");
 assert.ok(texts(V.page(state,{page:"mealPlan",planSlot:"lunch"})).includes("Logged"));
 state.foodLog.pop();
 assert.equal(V.planSlotProjection(state,"lunch").state,"available");
});

test("MP-62 the planner updates busy state in place and offers prompt chips",()=>{
 const state=planned();
 const busy=V.page(state,{page:"mealPlan",busy:{operation:"planner"}});
 assert.ok(texts(busy).includes("Updating your plan…"));
 const addButton=nodes({children:busy.preBody}).find(n=>n.type==="button"&&n.label==="Add to today's log");
 assert.equal(addButton.action,null);
 assert.ok(texts(V.page(state,{page:"mealPlan"})).includes("Plan my day"));
});
