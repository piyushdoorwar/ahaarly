"use strict";
const test=require("node:test"),assert=require("node:assert/strict"),V=require("./views.js");
const nodes=n=>n?[n,...(n.children||[]).flatMap(nodes)]:[];
test("GA-05c draft sign-in is single-action, decorative artwork and no pre-sign-in agreement",()=>{
 const s=V.seed(),view=nodes(V.page(s,{page:"signIn",draftDesign:true,data:{}}));
 assert.ok(view.some(n=>n.type==="authArtwork"));assert.ok(view.some(n=>n.type==="google"));
 assert.ok(!view.some(n=>n.type==="termsCheckbox"));assert.ok(!view.some(n=>n.text?.includes("By continuing")));
 assert.ok(nodes(V.page(s,{page:"signIn",data:{}})).some(n=>n.text?.includes("By continuing")));
});
test("GA-05b agreement checkbox, retry, and outside dismissal contract",()=>{
 const s=V.seed(),gate=V.termsGate(s),ui={modal:{id:"termsAcceptance"},termsGate:gate};
 const first=V.overlay(s,ui);assert.equal(first.noOutside,true);assert.equal(first.noClose,true);
 assert.equal(nodes(first).find(n=>n.label==="Agree and continue").action,null);
 assert.equal(V.acceptTerms(s,gate,"working",()=>assert.fail("no write")).error,"Review and tick the agreement first.");
 gate.checked=true;gate.pending=true;
 assert.equal(V.termsFeedback(gate).dismissible,false);
 assert.ok(V.acceptTerms(s,gate,"offline",()=>assert.fail("no write")).error);
 assert.ok(V.acceptTerms(s,gate,"terms-token-expired",()=>assert.fail("no write")).refresh);
 gate.refreshed=true;let calls=0;
 const r=V.acceptTerms(s,gate,"terms-token-expired",()=>calls++);
 assert.equal(calls,1);assert.equal(s.signed,false);assert.equal(r.next.signed,true);
 assert.equal(r.next.previewTermsVersion,gate.version);assert.equal(V.termsGate(r.next),null);
 assert.equal(V.termsGate(r.next,"updated").kind,"updated");
 assert.equal(V.termsGate({...r.next,previewTermsVersion:V.updatedVersion}),null);
});
test("NB-05 dirty page compares committed values and retains food draft",()=>{
 const s=V.seed();
 assert.equal(V.dirtyPage(s,{page:"profile",fields:{calories:String(s.profile.calories)}}),false);
 assert.equal(V.dirtyPage(s,{page:"profile",fields:{name:"changed"}}),true);
 assert.equal(V.dirtyPage(s,{page:"ai",fields:{apiKey:" "}}),false);
 assert.equal(V.dirtyPage(s,{page:"ai",fields:{apiKey:"typed"}}),true);
 assert.equal(V.dirtyPage(s,{page:"foodChat",photos:["sample"]}),true);
 const dialog=nodes(V.overlay(s,{modal:{id:"discardChanges"}}));
 assert.ok(dialog.some(n=>n.label==="Keep editing"));assert.ok(dialog.some(n=>n.label==="Discard"));
});
test("NB-06 busy guard reports meaningful reasons for writes and key tests",()=>{
 assert.match(V.busyReason({busy:{operation:"driveBackup"}}),/backup/);
 assert.match(V.busyReason({busy:{operation:"keyTest"}}),/key check/);
 assert.match(V.busyReason({busy:{operation:"profileSave"}}),/profile/);
 assert.equal(V.busyReason({page:"settings"}),"");
});

test("PR-14 profile footer is gated by actual changes",()=>{
 const s=V.seed();
 assert.equal(V.dirtyPage(s,{page:"profile",fields:{name:s.profile.name}}),false);
 assert.equal(V.dirtyPage(s,{page:"profile",fields:{name:"new"}}),true);
});

test("PR-15 photo action sheet only offers removal when a photo exists",()=>{
 const s=V.seed();const ui={page:"profile",fields:{},modal:{id:"profilePhotoActions",data:{}}};
 assert.ok(nodes(V.overlay(s,ui)).some(n=>n.label==="Change photo"));
 assert.ok(!nodes(V.overlay(s,ui)).some(n=>n.label==="Remove photo"));
 ui.fields.photo="sample";const actions=nodes(V.overlay(s,ui));
 assert.ok(actions.some(n=>n.label==="Replace photo"));assert.ok(actions.some(n=>n.label==="Remove photo"));
});

test("LK-49 subpages show summaries first and retain advanced actions",()=>{
 const s=V.seed(), ui={data:{},fields:{},settingsDetails:{}};s.settings.key=true;
 const ai=nodes(V.page(s,{...ui,page:"ai"}));assert.ok(ai.some(n=>n.label==="Test connection"));assert.ok(ai.some(n=>n.label==="API key options"));assert.ok(!ai.some(n=>n.label==="Remove key"));
 const key=nodes(V.overlay(s,{...ui,modal:{id:"keyOptions",data:{}}}));assert.ok(key.some(n=>n.label==="Remove key"));assert.ok(key.some(n=>n.label==="Replace key"));
 const health=nodes(V.page(s,{...ui,page:"health"}));assert.ok(health.some(n=>n.label==="Manage AI health access"&&n.expanded===false));
 const usage=nodes(V.page(s,{...ui,page:"usage"}));assert.ok(usage.some(n=>n.text==="Estimated AI cost (USD)"));assert.ok(usage.some(n=>n.label==="API call history"&&n.expanded===false));
 const expanded=nodes(V.page(s,{...ui,page:"usage",settingsDetails:{usageCalls:true}}));assert.ok(expanded.some(n=>n.text?.includes("Claude Sonnet 4.6")));
 const backup=nodes(V.page(s,{...ui,page:"backup"}));assert.ok(backup.some(n=>n.label==="Import backup file"));assert.ok(backup.some(n=>n.label==="Export backup file"));
});

test("BK-26 contextual backup explanation follows the action and never repeats connected status",()=>{
 const s=V.seed(),ui={page:"backup",fields:{},backupChecked:true};s.drive=true;
 const card=()=>V.page(s,ui).children[0].children;
 const note="Changes back up automatically, including on mobile data after the first backup.";
 const initial=card();
 assert.equal(initial.some(n=>n.text==="Connected"),false);
 assert.equal(initial.findIndex(n=>n.type==="infoNote"&&n.text===note),initial.findIndex(n=>n.label==="Back up now")+1);
 ui.busy={operation:"driveBackup"};assert.equal(card().findIndex(n=>n.type==="infoNote"),card().findIndex(n=>n.type==="backupProgress")+1);
 delete ui.busy;s.drivePaused=true;
 assert.equal(card().find(n=>n.label==="Back up now").action,null);
 assert.ok(card().some(n=>n.text?.startsWith("Backups are paused.")));
 assert.ok(!card().some(n=>n.text===note||n.text?.includes("Backup is up to date")));
 s.drive=false;s.drivePaused=false;
 const disconnected=nodes(V.page(s,ui));
 assert.equal(disconnected.filter(n=>n.text?.includes("Ahaarly adds no encryption")).length,1);
});

test("LK-51 provider and account share one compact heading with its overflow",()=>{
 const s=V.seed();s.drive=true;s.settings.key=true;
 for(const [page,title,subtitle,action] of [["backup","Google Drive","ananya@example.com","Google Drive options"],["ai","Key saved","Ends in …demo","API key options"],["health","Nutrition access",null,null]]){
  const view=V.page(s,{page,fields:{}});
  const heading=nodes(view).find(n=>n.className==="settings-status-heading");assert.ok(heading);
  assert.equal(heading.children[0].className,"settings-heading-copy");assert.equal(heading.children[0].children[0].text,title);
  if(subtitle) assert.equal(heading.children[0].children[1].text,subtitle);
  if(action) assert.equal(heading.children[1].label,action);
 }
 const card=V.page(s,{page:"backup",fields:{},backupChecked:true}).children[0];
 assert.equal(card.children[1].text,"Backup is up to date · Backed up just now");
});

test("UL-06 hybrid Usage keeps the full-width period group separate and an open swatch legend",()=>{
 const s=V.seed(),view=V.page(s,{page:"usage",fields:{}}),items=nodes(view);
 const period=items.find(n=>n.className==="usage-period");assert.deepEqual(period.children.map(n=>n.label),["Today","7 days","30 days"]);assert.equal(period.children.filter(n=>n.selected).length,1);
 const summary=items.find(n=>n.className==="settings-status-card");assert.ok(nodes(summary).some(n=>n.label==="Usage options"));assert.ok(!nodes(period).some(n=>n.label==="Usage options"));
 const mix=items.find(n=>n.className==="usage-token-mix");assert.equal(mix.type,"structured");assert.deepEqual(mix.children.filter(n=>n.type==="usageSwatch").map(n=>n.color),["series1","series2","series3","series4"]);
});

test("LK-34 Usage history has separators only between calls in each day",()=>{
 const s=V.seed();s.calls.push({...s.calls[0],id:99,time:"09:30"});
 const view=nodes(V.page(s,{page:"usage",fields:{},settingsDetails:{usageCalls:true}}));
 const history=view.find(n=>n.className==="settings-disclosure"&&n.children.some(c=>c.label==="API call history"));
 assert.ok(history);
 const groups=history.children.filter(n=>n.type==="col");
 assert.equal(groups.length,2);
 const rows=groups.map(group=>group.children.filter(n=>n.type==="col"));
 assert.deepEqual(rows.map(group=>group.length),[2,1]);
 for(const group of rows) group.forEach((row,index)=>{
   const rules=row.children.filter(n=>n.type==="rule");
   assert.equal(rules.length,index===0?0:1);
   if(index>0) assert.equal(row.children[0].type,"rule");
   assert.notEqual(row.children.at(-1).type,"rule");
 });
});

test("LK-51 profile identity and Usage chart title/support share a compact group",()=>{
 const s=V.seed();
 const profile=nodes(V.page(s,{page:"profile",fields:{}})).find(n=>n.className==="profile-photo");
 assert.ok(profile);const identity=profile.children.find(n=>n.className==="compact-info-group");
 assert.equal(identity.children.length,2);assert.equal(identity.children[1].selectable,true);
 const usage=nodes(V.page(s,{page:"usage",fields:{}}));
 const chart=usage.find(n=>n.className==="compact-info-group"&&n.children[0].text==="Tokens per day");
 assert.ok(chart);assert.equal(chart.children.length,2);
});
