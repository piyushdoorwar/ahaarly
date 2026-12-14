"use strict";
const test=require("node:test");
const assert=require("node:assert/strict");
const V=require("./views.js");
const flatten=n=>[n,...(n.children || []).flatMap(flatten)];
const state=()=>{const s=V.seed();s.settings.nutrition=true;s.date=s.healthOnly[0].date;return s;};
const attempt=(s,kind)=>({...V.orphanAttempt(s,s.healthOnly[0].id,kind),pending:true});
test("FL-18 removal confirmation identifies record and locks pending retry and cancel",()=>{
  const s=state(),a=attempt(s,"remove"),m={id:"removeHealthRecord",data:{id:a.id},attempt:a};
  const nodes=flatten(V.overlay(s,{modal:m}));
  assert.ok(nodes.some(n=>n.text?.includes(a.snapshot.name)));
  assert.ok(nodes.some(n=>n.text==="Removing from Health Connect…" && n.live));
  assert.ok(nodes.filter(n=>n.type==="button").every(n=>n.action===null));
  const failure={...a,pending:false,error:"Try again."};
  const failed=flatten(V.overlay(s,{modal:{...m,attempt:failure}}));
  assert.ok(failed.some(n=>n.label==="Retry" && n.action));
  assert.ok(failed.some(n=>n.label==="Cancel" && n.action));
});
test("FL-18 restore row acknowledges work and prevents conflicting actions",()=>{
  const s=state(),a=attempt(s,"restore");
  const nodes=flatten(V.page(s,{page:"foodLog",data:{},orphanRecovery:a,busy:{operation:"orphanRecovery"}}));
  assert.ok(nodes.some(n=>n.text==="Adding back to my log…" && n.live));
  for(const label of ["Adding back…","Remove from Health Connect"])
    assert.ok(nodes.some(n=>n.label===label && !n.action));
  const failed=flatten(V.page(s,{page:"foodLog",data:{},orphanRecovery:{...a,pending:false,error:"Try again."}}));
  assert.ok(failed.some(n=>n.label==="Retry add back" && n.action));
});
test("HC-19 FL-18 restores as synced without changing unrelated rows or other fixture data",()=>{
  const s=state(),a=attempt(s,"restore"),before=structuredClone(s);
  const result=V.commitOrphanRecoveryFixture(s,a,"working",()=>{});
  assert.deepEqual(result.next,{...s,healthOnly:[],foodLog:[...s.foodLog,{...s.healthOnly[0],synced:true}]});
  assert.deepEqual(s,before);
  assert.ok(V.commitOrphanRecoveryFixture(result.next,a,"working",()=>assert.fail("duplicate write")).stale);
});
test("HC-19 FL-18 removal affects only reviewed orphan and leaves local log intact",()=>{
  const s=state();s.healthOnly.push({...s.healthOnly[0],id:999});
  const a=attempt(s,"remove"),before=structuredClone(s);
  const result=V.commitOrphanRecoveryFixture(s,a,"working",()=>{});
  assert.deepEqual(result.next,{...s,healthOnly:[s.healthOnly[1]]});
  assert.deepEqual(s,before);
});
test("FL-18 refuses changed record identity, foreign record, wrong date, local duplicate and missing permission",()=>{
  const s=state(),a=attempt(s,"remove");
  const changed=structuredClone(s);changed.healthOnly[0].recordId="new";
  const foreign=structuredClone(s);foreign.healthOnly[0].ownRecord=false;
  const duplicate={...s,foodLog:[...s.foodLog,{...a.snapshot,date:V.today}]};
  for(const bad of [changed,foreign,duplicate,{...s,date:V.today},{...s,healthOnly:[]}])
    assert.ok(V.commitOrphanRecoveryFixture(bad,a,"working",()=>assert.fail("must not write")).stale);
  const denied={...s,settings:{...s.settings,nutrition:false}};
  assert.match(V.commitOrphanRecoveryFixture(denied,a,"working",()=>assert.fail("must not write")).error,/permission/);
  const stale={...a,pending:false,stale:true,error:"Review again"};
  assert.equal(V.orphanRecoveryFeedback(s,stale).enabled,false);
  assert.equal(V.orphanRecoveryFeedback(s,stale).dismissible,true);
});
test("FL-18 retryable service and persistence failures leave fixture intact until retry succeeds",()=>{
  const s=state(),before=structuredClone(s);
  for(const kind of ["restore","remove"]){
    const a=attempt(s,kind);
    for(const mode of ["health-unavailable","orphan-recovery-failure"])
      assert.ok(V.commitOrphanRecoveryFixture(s,a,mode,()=>assert.fail("must not write")).error);
    assert.ok(V.commitOrphanRecoveryFixture(s,a,"working",()=>{throw Error("fixture storage");}).error);
    assert.ok(V.commitOrphanRecoveryFixture(s,a,"orphan-recovery-stale",()=>assert.fail("must not write")).stale);
    assert.ok(V.commitOrphanRecoveryFixture(s,a,"working",()=>{}).next);
    assert.deepEqual(s,before);
  }
});
