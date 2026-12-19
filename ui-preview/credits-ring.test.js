"use strict";
const test=require("node:test"),assert=require("node:assert/strict"),V=require("./views.js");
const nodes=n=>n?[n,...(n.children||[]).flatMap(nodes),...(n.leading?nodes(n.leading):[]),...(n.actions||[]).flatMap(nodes)]:[];
const lot=(initial,remaining)=>({initialMicro:initial*1e6,remainingMicro:remaining*1e6});
test("NV-12 percentage left is the balance over the granted total of lots that still hold credit",()=>{
 assert.deepEqual(V.creditsRing({balanceMicro:125e6,lots:[lot(200,125)]}).percent,62);
 // A spent lot drops out once empty, so a fresh voucher reads 100.
 assert.equal(V.creditsRing({balanceMicro:100e6,lots:[lot(100,0),lot(100,100)]}).percent,100);
 // Holds and debt are already taken out of the balance; never above 100 or below 0.
 assert.equal(V.creditsRing({balanceMicro:150e6,lots:[lot(100,100)]}).percent,100);
 assert.equal(V.creditsRing({balanceMicro:999999,lots:[lot(100,1)]}).percent,0);
});
test("NV-12 ring states and labels",()=>{
 const unknown=V.creditsRing(null);
 assert.equal(unknown.state,"unknown");assert.equal(unknown.percent,null);
 assert.equal(unknown.label,"Credits, not loaded. Open Credits");
 const none=V.creditsRing({balanceMicro:0,lots:[]});
 assert.equal(none.state,"none");assert.equal(none.percent,0);assert.equal(none.label,"Credits: none left. Open Credits");
 assert.equal(V.creditsRing({balanceMicro:-5e6,lots:[lot(10,1)]}).state,"none");
 const low=V.creditsRing({balanceMicro:10e6,lots:[lot(100,10)]});
 assert.equal(low.state,"low");assert.equal(low.label,"Credits: 10% left, running low. Open Credits");
 const ok=V.creditsRing({balanceMicro:11e6,lots:[lot(100,11)]});
 assert.equal(ok.state,"ok");assert.equal(ok.label,"Credits: 11% left. Open Credits");
});
test("NV-03 NV-04 NV-12 chat header has Menu on the left and the credits ring on the right",()=>{
 const s=V.seed();s.signed=true;
 const view=V.page(s,{page:"day",data:{},fields:{},mode:"working"});
 const all=nodes(view);
 const menu=all.find(n=>n.type==="icon"&&n.label==="Menu");
 assert.ok(menu);assert.deepEqual(menu.action.slice(0,2),["open","menu"]);
 assert.ok(!all.some(n=>n.type==="icon"&&(n.label==="History"||n.label==="New chat")));
 const ring=all.find(n=>n.type==="creditsRing");
 assert.ok(ring);assert.deepEqual(ring.action.slice(0,2),["go","credits"]);assert.equal(ring.percent,62);
 const low=nodes(V.page(s,{page:"day",data:{},fields:{},mode:"credits-low"})).find(n=>n.type==="creditsRing");
 assert.equal(low.state,"low");
});
test("NV-04 the drawer opens from the start edge with search, New chat and the chats, and no footer",()=>{
 const s=V.seed();s.signed=true;
 const drawer=V.overlay(s,{modal:{id:"menu",data:{},draft:{}},page:"day",data:{}});
 assert.equal(drawer.kind,"drawer");assert.notEqual(drawer.side,"end");assert.ok(!drawer.footer);
 const all=nodes(drawer);
 assert.ok(all.some(n=>n.type==="drawerBrand"));assert.ok(all.some(n=>n.type==="chatSearch"));
 assert.ok(all.some(n=>n.type==="drawerAction"&&n.label==="New chat"));
 assert.ok(!all.some(n=>n.type==="drawerAction"&&n.label==="Dashboard"));
});

test("NV-12a cold restart and offline keep the last owner-scoped display balance",()=>{
 const initial=V.rememberedCredits(null,"a",V.creditsFixture("working"));
 const restarted=JSON.parse(JSON.stringify(initial));
 assert.equal(V.creditsRing(V.rememberedCredits(restarted,"a",V.creditsFixture("offline")).summary).percent,62);
 assert.equal(V.creditsRing(V.rememberedCredits(restarted,"a",V.creditsFixture("credits-low")).summary).percent,8);
 assert.equal(V.rememberedCredits(restarted,"b",null),null);
 assert.equal(V.rememberedCredits(restarted,null,null),null);
 assert.equal(V.creditsRing(V.creditsFixture("credits-unknown")).state,"unknown");
});
