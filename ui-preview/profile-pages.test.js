"use strict";
const test=require("node:test"),assert=require("node:assert/strict"),V=require("./views.js");
const nodes=n=>n?[n,...(n.children||[]).flatMap(nodes)]:[];
const view=(s,ui)=>V.page(s,{page:"profile",fields:{},...ui,data:{...(ui?.data||{})}});
const labels=screen=>nodes({children:screen.children}).map(n=>n.label||n.title||n.text).filter(Boolean);

test("PR-16 the Profile overview shows three rows with summaries and no Save",()=>{
 const s=V.seed();s.profile.year=1990;s.profile.diet="vegetarian";s.profile.allergies=["peanuts"];
 const overview=view(s,{});
 const rows=nodes({children:overview.children}).filter(n=>n.type==="link");
 assert.deepEqual(rows.map(n=>n.label),["Personal information","Daily targets","Food preferences"]);
 assert.match(rows[0].detail,/Born 1990/);
 assert.match(rows[1].detail,/2,000 kcal · 90 g protein · 2,000 mL · 8,000 steps/);
 assert.equal(rows[2].detail,"Vegetarian · 1 allergy");
 assert.ok(!(overview.footer||[]).some(n=>n.type==="profileSave"));
 assert.deepEqual(rows.map(n=>n.action),[["profileOpen","personal"],["profileOpen","targets"],["profileOpen","food"]]);
 assert.ok(overview.actions.some(n=>n.label==="Settings"));
});

test("PR-16 PR-17 each page shows only its own fields and Daily targets includes Glass size",()=>{
 const s=V.seed();
 const personal=labels(view(s,{data:{section:"personal"}}));
 assert.ok(personal.includes("Name"));assert.ok(!personal.includes("Calories per day"));assert.ok(!personal.includes("Peanuts"));
 const targets=view(s,{data:{section:"targets"}});
 const t=labels(targets);
 for(const label of ["Calories per day","Protein per day","Fluids per day","Steps per day","Glass size","200 mL","250 mL","300 mL"])assert.ok(t.includes(label),label);
 assert.ok(!t.includes("Name"));assert.ok(!t.includes("Peanuts"));
 assert.ok(targets.footer.some(n=>n.type==="profileSave"));assert.equal(targets.back,true);assert.deepEqual(targets.actions,[]);
 const food=labels(view(s,{data:{section:"food"}}));
 for(const label of ["Peanuts","Meals I plan","Anything else"])assert.ok(food.includes(label),label);
 assert.ok(!food.includes("Calories per day"));
});

test("PR-18 one shared draft: edits on one page count as unsaved and show in the overview",()=>{
 const s=V.seed();
 const ui={page:"profile",data:{},fields:{calories:"1800"}};
 assert.equal(V.dirtyPage(s,ui),true);
 const rows=nodes({children:V.page(s,ui).children}).filter(n=>n.type==="link");
 assert.match(rows[1].detail,/1,800 kcal/);
 assert.equal(V.dirtyPage(s,{page:"profile",data:{},fields:{}}),false);
 assert.equal(V.dirtyPage(s,{page:"profile",data:{section:"targets"},fields:{glassMl:300}}),true);
 assert.equal(V.dirtyPage(s,{page:"profile",data:{section:"targets"},fields:{glassMl:250}}),false);
});

test("ST-25 Settings lists Legal immediately before Account management, with Data sharing and no Glass size",()=>{
 const s=V.seed();
 const titles=V.page(s,{page:"settings",data:{}}).children.map(n=>n.title).filter(Boolean);
 assert.equal(titles.at(-1),"Account management");assert.equal(titles.at(-2),"Legal");
 assert.ok(titles.includes("Data sharing"));assert.ok(!titles.includes("Privacy"));assert.ok(!titles.includes("Glass size"));
 assert.ok(titles.indexOf("Connections")<titles.indexOf("Photos"));assert.ok(titles.indexOf("About")<titles.indexOf("Legal"));
});

test("PR-19 the Dashboard Set target link and Daily targets icon open Daily targets on the Dashboard tab",()=>{
 const s=V.seed();s.profile.fluids=null;
 const dash=V.page(s,{page:"dashboard",period:"Today",data:{}});
 const goal=(dash.actions||[]).find(n=>n.label==="Daily targets");
 assert.equal(goal.name,"goals");
 const target=["go","profile",{section:"targets",dashboard:true}];
 assert.deepEqual(goal.action,target);
 assert.ok(!(dash.actions||[]).some(n=>n.label==="Edit targets"));
 const set=nodes({children:dash.children.concat(dash.preBody||[])}).filter(n=>n.label==="Set target");
 assert.ok(set.length&&set.every(n=>JSON.stringify(n.action)===JSON.stringify(target)));
 const page=V.page(s,{page:"profile",fields:{},data:{section:"targets",dashboard:true},history:[{page:"dashboard",data:{}}]});
 const bar=page.footer.find(n=>n.type==="tabBar");
 assert.equal(bar.items.find(i=>i.active).key,"dashboard");
 assert.ok(page.back);
});

test("ST-25a PR-21 sign out belongs only to the end of the Profile overview and deletion remains in Settings",()=>{
 const s=V.seed();
 const profile=view(s,{});
 assert.equal(profile.children.at(-1).label,"Sign out");
 assert.deepEqual(profile.children.at(-1).action,["profileSignOut"]);
 for(const section of ["personal","targets","food"])assert.ok(!labels(view(s,{data:{section}})).includes("Sign out"));
 const settings=V.page(s,{page:"settings",data:{}});
 assert.equal(settings.children[0].title,"Connections");
 assert.ok(!nodes(settings).some(n=>n.type==="account"||n.label==="Sign out"));
 assert.ok(labels(settings).includes("Request account deletion"));
 const dialog=V.overlay(s,{modal:{id:"signOut"}});
 assert.equal(dialog.title,"Sign out of Ahaarly?");
});

test("PR-21 unsaved edits ask before sign out, and busy or sub-page actions cannot open it",()=>{
 const s=V.seed();
 const ui={page:"profile",data:{},fields:{}};
 assert.equal(V.profileSignOutDialog(s,ui),"signOut");
 ui.fields.calories="1800";
 assert.equal(V.profileSignOutDialog(s,ui),"discardChanges");
 assert.equal(V.profileSignOutDialog(s,{...ui,data:{section:"targets"}}),null);
 assert.equal(V.profileSignOutDialog(s,{...ui,busy:{operation:"profileSave"}}),null);
});

test("ST-27 Settings has Hide app preview in recent apps, On by default, in Data sharing",()=>{
 const s=V.seed();
 const settings=V.page(s,{page:"settings",data:{}});
 const flat=n=>[n,...(n.children||[]).flatMap(flat)];
 const group=settings.children.find(n=>n.title==="Data sharing");
 const row=flat(group).find(n=>n.type==="switch"&&n.label==="Hide app preview in recent apps");
 assert.ok(row);assert.equal(row.checked,true);assert.deepEqual(row.action,["toggle","hideRecentsPreview"]);
 s.settings.hideRecentsPreview=false;
 const off=flat(V.page(s,{page:"settings",data:{}})).find(n=>n.label==="Hide app preview in recent apps");
 assert.equal(off.checked,false);
 assert.ok(!settings.children.some(n=>n.title==="Reminders"));
});

test("DH-28 DH-29 Daily targets has Water reminders after Glass size, On by default, saved outside the draft",()=>{
 const s=V.seed();
 const flat=n=>[n,...(n.children||[]).flatMap(flat)];
 const page=flat(V.page(s,{page:"profile",data:{section:"targets"},fields:{}}));
 const glass=page.findIndex(n=>n.label==="Glass size");
 const sw=page.findIndex(n=>n.type==="switch"&&n.label==="Water reminders");
 assert.ok(glass>=0&&sw>glass);
 assert.equal(page[sw].checked,true);
 assert.deepEqual(page[sw].action,["waterReminder",{on:false}]);
 assert.equal(page.find(n=>n.key==="waterReminderStart").value,"08:00");
 assert.equal(page.find(n=>n.key==="waterReminderEnd").value,"22:00");
 assert.equal(page.find(n=>n.type==="chip"&&n.label==="2 hours").selected,true);
 s.settings.waterReminder={on:false,start:"08:00",end:"22:00",intervalHours:2};
 const off=flat(V.page(s,{page:"profile",data:{section:"targets"},fields:{}}));
 assert.equal(off.find(n=>n.key==="waterReminderStart"),undefined);
 assert.equal(off.find(n=>n.type==="switch"&&n.label==="Water reminders").checked,false);
});

test("DH-29 the reminder window keeps the start before the end, an hour wide, every 1 to 3 hours",()=>{
 assert.equal(V.validWaterReminder({on:true,start:"08:00",end:"22:00",intervalHours:2}),true);
 assert.equal(V.validWaterReminder({on:true,start:"22:00",end:"08:00",intervalHours:2}),false);
 assert.equal(V.validWaterReminder({on:true,start:"08:00",end:"08:30",intervalHours:2}),false);
 assert.equal(V.validWaterReminder({on:true,start:"08:00",end:"22:00",intervalHours:4}),false);
 assert.deepEqual(V.waterReminderPatch({},{start:"22:00"}),{on:true,start:"22:00",end:"23:00",intervalHours:2});
 assert.equal(V.waterReminderPatch({},{end:"07:00"}),null);
 assert.equal(V.validPreviewPreference("waterReminder",V.waterReminderPatch({},{intervalHours:1})),true);
});
