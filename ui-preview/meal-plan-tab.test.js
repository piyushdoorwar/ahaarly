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
 const tabs=screen=>nodes({children:screen.preBody}).filter(n=>n.type==="planTab").map(n=>n.label);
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
 assert.ok(all.some(t=>/^[\d,]+ of 2,000 kcal$/.test(t)));
 assert.ok(all.some(t=>/^Carbs \d+ g · Fat \d+ g · Estimates, not medical advice\.$/.test(t)));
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
 assert.ok(texts(V.page(V.seed(),{page:"mealPlan"})).includes("Plan my day"));
 assert.ok(texts(V.page(state,{page:"mealPlan",planSlot:"lunch"})).includes("Swap lunch for something lighter"));
});

test("MP-74 the plan reads at a glance: meters, tab lines, macro line, chips and options",()=>{
 const state=planned();
 const screen=V.page(state,{page:"mealPlan",planSlot:"lunch"});
 const pre=nodes({children:screen.preBody});
 const tabs=pre.filter(n=>n.type==="planTab");
 assert.deepEqual(tabs.map(n=>n.detail),["350 kcal","495 kcal","110 kcal","660 kcal"]);
 assert.equal(tabs.find(n=>n.selected).name,"Lunch, 495 kcal");
 assert.ok(texts(screen).includes("495 kcal · 21 g protein · 80 g carbs · 11 g fat"));
 assert.ok(texts(screen).includes("Rolled oats")===false&&texts(screen).includes("1 bowl, 250 g"));
 assert.ok(pre.some(n=>n.label==="Plan options"));
 assert.ok(!nodes({children:screen.children}).some(n=>n.label==="Clear plan"));
 assert.deepEqual(V.planPrompts(state.mealPlan,V.planSlots(state.profile),"lunch"),["Swap lunch for something lighter","More protein at lunch"]);
 const emptySlot=V.mergePlan(state.mealPlan,{snack:{title:"",items:[]}});
 assert.deepEqual(V.planPrompts(emptySlot,V.planSlots(state.profile),"snack"),["Plan my day","Plan snack"]);
 assert.equal(V.planTabDetail(state,emptySlot,"snack").detail,"Empty");
 const turn=V.plannerTurn("More protein at lunch",V.planSlots(state.profile));
 assert.deepEqual(Object.keys(turn.changes),["lunch"]);
 const none=V.page(V.seed(),{page:"mealPlan"});
 assert.ok(texts(none).includes("Nothing planned yet."));
 assert.ok(!nodes({children:none.preBody}).some(n=>n.label==="Plan options"));
});

test("MP-75 the plan says when it was made and an old plan leads with Plan my day",()=>{
 const state=planned();
 const slots=V.planSlots(state.profile);
 assert.equal(state.mealPlan.plannedOn,V.today);
 assert.equal(V.planPlannedLine(state.mealPlan,slots),"Planned today");
 const earlier={...state.mealPlan,plannedOn:V.addDate(V.today,-2)};
 assert.match(V.planPlannedLine(earlier,slots),/^Planned \d{1,2} \w{3}\. Ask for a fresh plan for today\.$/);
 assert.equal(V.planPlannedLine({...state.mealPlan,plannedOn:null},slots),"Planned earlier. Ask for a fresh plan for today.");
 assert.equal(V.planPlannedLine({slots:{}},slots),null);
 assert.deepEqual(V.planPrompts(earlier,slots,"lunch",V.today),["Plan my day","Swap lunch for something lighter"]);
 assert.deepEqual(V.planPrompts(state.mealPlan,slots,"lunch",V.today),["Swap lunch for something lighter","More protein at lunch"]);
 assert.ok(texts(V.page(state,{page:"mealPlan"})).includes("Planned today"));
 state.mealPlan=earlier;
 assert.ok(texts(V.page(state,{page:"mealPlan",planSlot:"lunch"})).some(t=>/^Planned .*Ask for a fresh plan/.test(t)));
 assert.equal(texts(V.page(V.seed(),{page:"mealPlan"})).some(t=>/^Planned/.test(t)),false);
});

test("MP-76 an item is edited by hand: amount scales every nutrient, the portion stays honest, removing the last clears the slot",()=>{
 const state=planned();
 const before=state.mealPlan.slots.lunch.items[0];
 const doubled=V.planEditItem(state.mealPlan,"lunch",0,before.portion,2).slots.lunch.items[0];
 assert.equal(doubled.kcal,before.kcal*2);
 assert.equal(doubled.p,before.p*2);
 assert.equal(doubled.portion,"2 × "+before.portion);
 const halved=V.planEditItem(V.planEditItem(state.mealPlan,"lunch",0,before.portion,2),"lunch",0,doubled.portion,0.5).slots.lunch.items[0];
 assert.equal(halved.portion,"½ × "+before.portion);
 assert.equal(V.planEditItem(state.mealPlan,"lunch",0,"3 rotis",1).slots.lunch.items[0].portion,"3 rotis");
 const fewer=V.planRemoveItem(state.mealPlan,"snack",0);
 assert.equal(fewer.slots.snack,undefined);
 assert.equal(V.planRemoveItem(state.mealPlan,"lunch",0).slots.lunch.items.length,before&&state.mealPlan.slots.lunch.items.length-1);
 const screen=V.page(state,{page:"mealPlan",planSlot:"lunch"});
 const row=nodes({children:screen.preBody}).find(n=>n.type==="planItem");
 assert.deepEqual(row.action.slice(0,2),["open","planItem"]);
 const busy=V.page(state,{page:"mealPlan",planSlot:"lunch",busy:{operation:"planner"}});
 assert.equal(nodes({children:busy.preBody}).find(n=>n.type==="planItem").action,null);
 const dialog=V.overlay(state,{modal:{id:"planItem",data:{slot:"lunch",index:0},draft:{}}});
 const all=nodes(dialog).map(n=>n.text||n.label).filter(Boolean);
 assert.ok(all.includes("Remove item")&&all.includes("Save")&&all.includes("Amount"));
});

test("MP-77 undo restores one level after a Claude change or a hand edit, and Clear drops it",()=>{
 const state=planned();
 const slots=V.planSlots(state.profile);
 const base=structuredClone(state.mealPlan);
 const turn=V.plannerTurn("Swap dinner for something lighter",slots);
 const changed=V.mergePlan(base,turn.changes);
 assert.notEqual(changed.slots.dinner.title,base.slots.dinner.title);
 const back=V.planUndo(changed);
 assert.equal(back.slots.dinner.title,base.slots.dinner.title);
 assert.equal(back.undo,null);
 assert.equal(V.planUndo(back),back);
 const edited=V.planEditItem(base,"lunch",0,"x",2);
 assert.deepEqual(V.planUndo(edited).slots,base.slots);
 const optionTexts=plan=>{const s={...state,mealPlan:plan};return nodes(V.overlay(s,{modal:{id:"planOptions",data:{},draft:{}}})).map(n=>n.label).filter(Boolean);};
 assert.ok(optionTexts(changed).includes("Undo last change"));
 assert.ok(!optionTexts({...base,undo:null}).includes("Undo last change"));
});

test("MP-78 add all is offered for two or more available meals and skips pending or logged ones",()=>{
 const state=planned();
 const slots=V.planSlots(state.profile);
 const label=s=>nodes({children:V.page(s,{page:"mealPlan",planSlot:"lunch"}).preBody}).find(n=>n.type==="button"&&/^Add all/.test(n.label||""));
 assert.equal(V.planAvailableSlots(state,slots).length,4);
 assert.equal(label(state).label,"Add all 4 meals to today's log");
 assert.deepEqual(label(state).action,["planAddAll"]);
 const chat=V.planTodayChat(state);
 const built=V.planSlotProposal(state,"lunch");
 chat.messages.push({role:"user",text:built.text},{role:"assistant",proposal:built.proposal});
 assert.deepEqual(V.planAvailableSlots(state,slots),["breakfast","snack","dinner"]);
 assert.equal(label(state).label,"Add all 3 meals to today's log");
 state.mealPlan=V.planRemoveItem(V.planRemoveItem(state.mealPlan,"snack",0),"breakfast",0);
 state.mealPlan=V.planRemoveItem(V.planRemoveItem(V.planRemoveItem(state.mealPlan,"breakfast",0),"breakfast",0),"breakfast",0);
 assert.equal(label(state),undefined);
 assert.equal(label({...state,mealPlan:{slots:{},chat:[]}}),undefined);
});
