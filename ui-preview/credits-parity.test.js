"use strict";
const test=require("node:test"),assert=require("node:assert/strict"),V=require("./views.js");
const nodes=n=>n?[n,...(n.children||[]).flatMap(nodes)]:[];

test("HA-15 Settings exposes Credits and its preview shows the hosted summary fields",()=>{
 const state=V.seed();
 const settings=nodes(V.page(state,{page:"settings"}));
 const credits=settings.find(node=>node.label==="Credits");
 assert.deepEqual(credits.action,["go","credits",undefined]);

 const page=nodes(V.page(state,{page:"credits"}));
 for(const label of ["Available balance","125 credits","Today's use","Approximate cost per action",
   "Credit lots","Expires 15 Jan 2027","Usage"]) {
   assert.ok(page.some(node=>node.text===label||node.label===label||node.title===label),`missing ${label}`);
 }
 assert.ok(page.some(node=>typeof node.text==="string"&&node.text.includes("no cash value")));
 assert.ok(page.some(node=>typeof node.text==="string"&&node.text.includes("resets at 12:00 AM IST")));
});
