"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./views.js");
const flatten = n => [n,...(n.children || []).flatMap(flatten)];
const state = () => ({...V.seed(),signed:true});
const modal = (pending=false,error="") => ({id:"accountDeletion",pending,error});
test("GA-L2a pending submission locks duplicate actions, sign-out and dismissal",()=>{
  const s=state(), m=modal(true), nodes=flatten(V.overlay(s,{modal:m}));
  assert.ok(V.accountDeletionLocked(m));
  assert.equal(V.accountDeletionLocked(modal()),false);
  assert.equal(V.accountDeletionFeedback(s,m).enabled,false);
  assert.equal(V.accountDeletionFeedback(s,modal(),true).enabled,false);
  assert.equal(V.accountDeletionFeedback({...s,signed:false},modal()).enabled,false);
  assert.ok(nodes.filter(n=>n.type==="button").every(n=>n.action===null));
  assert.ok(nodes.some(n=>n.text==="Submitting request…" && n.live));
});
test("GA-L2a failed submission retains the signed-in account and offers retry/cancel",()=>{
  const s=state(),before=structuredClone(s);
  for (const mode of ["account-deletion-failure"]) {
    const fail=V.commitAccountDeletionFixture(s,modal(true),mode,()=>assert.fail("no write"));
    assert.match(fail.error,/still signed in/);
    assert.deepEqual(s,before);
    const nodes=flatten(V.overlay(s,{modal:modal(false,fail.error)}));
    assert.ok(nodes.some(n=>n.label==="Retry" && n.action));
    assert.ok(nodes.some(n=>n.label==="Cancel" && n.action));
    assert.ok(nodes.some(n=>n.text===fail.error && n.live));
  }
});
test("GA-L2 receipt and GA-L6 gate preserve data and disallow repeated accepted requests",()=>{
  const s=state(),before=structuredClone(s);let writes=0;
  const ok=V.commitAccountDeletionFixture(s,modal(true),"working",()=>writes++);
  assert.equal(writes,1);
  assert.deepEqual(ok.next,{...s,signed:false,deletionReceipt:ok.receipt});
  assert.deepEqual(s,before);
  const receipt=flatten(V.page(ok.next,{page:"deletionReceipt",data:{}}));
  const gate=flatten(V.page(ok.next,{page:"signIn",data:{},recoveryFixture:true}));
  for (const nodes of [receipt,gate]) assert.ok(nodes.some(n=>n.text==="Reference: "+ok.receipt.reference));
  assert.ok(receipt.some(n=>n.label==="Continue to sign in"));
  assert.ok(gate.some(n=>n.label==="Cancel request"));
  assert.ok(V.commitAccountDeletionFixture(ok.next,modal(true),"working",()=>assert.fail("duplicate write")).error);
});
test("GA-L2a rejected session requires sign-in check without inventing acceptance",()=>{
  const s=state(),result=V.commitAccountDeletionFixture(s,modal(true),"account-deletion-session-rejected",()=>{});
  assert.equal(result.checkSignIn,true);
  assert.equal(result.receipt,undefined);
  assert.deepEqual(result.next,{...s,signed:false});
  assert.ok(V.commitAccountDeletionFixture(s,modal(true),"working",()=>{throw Error("fixture storage");}).error);
  assert.ok(V.commitAccountDeletionFixture(s,modal(),"working",()=>assert.fail("no write")).error);
});

 test("GA-L2a retry after failure must receive an acknowledgement before leaving Settings",()=>{
  const s=state(),before=structuredClone(s);let writes=0;
  const fail=V.commitAccountDeletionFixture(s,modal(true),"account-deletion-failure",()=>writes++);
  assert.equal(writes,0);
  assert.equal(fail.next,undefined);
  assert.equal(fail.receipt,undefined);
  const retry=modal(false,fail.error);
  assert.equal(V.accountDeletionFeedback(s,retry).label,"Retry");
  assert.ok(V.commitAccountDeletionFixture(s,retry,"working",()=>writes++).error);
  assert.equal(writes,0);
  const result=V.commitAccountDeletionFixture(s,{...retry,pending:true,error:""},"slow-response",()=>writes++);
  assert.equal(writes,1);
  assert.deepEqual(s,before);
  assert.deepEqual(result.next,{...before,signed:false,deletionReceipt:result.receipt});
  assert.equal(V.accountDeletionFeedback(result.next,modal()).enabled,false);
});

test("RSI-05 lost response and offline outcome require verification, not another POST",()=>{
  const s=state(),before=structuredClone(s);
  for(const mode of ["offline","account-deletion-lost-response"]){
    let writes=0;
    const result=V.commitAccountDeletionFixture(s,modal(true),mode,()=>writes++);
    assert.equal(writes,1);assert.equal(result.uncertain,true);
    assert.equal(result.receipt,undefined);assert.equal(result.next.deletionReceipt,undefined);
    assert.equal(result.next.signed,false);assert.equal(result.next.deletionCheckRequired,true);
    assert.equal(result.next.deletionCheckFixtureAccepted,mode==="account-deletion-lost-response");
    assert.deepEqual(s,before);
    assert.equal(V.accountDeletionFeedback(result.next,modal()).enabled,false);
    const nodes=flatten(V.page(result.next,{page:"signIn",data:{},draftDesign:true}));
    assert.ok(nodes.some(n=>n.text?.includes("outcome is unknown")));
  }
});
