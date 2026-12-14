"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./views.js");
const flatten = n => [n,...(n.children || []).flatMap(flatten)];
const state = () => ({...V.seed(),signed:true,drive:true,driveFiles:[{id:1},{id:2}]});
const modal = (id,pending=false) => ({id,pending,data:{account:V.demo.email}});
test("BK-16a binds action and account and locks pending dismissal",()=>{
  const s=state(), m=modal("driveAccount");
  assert.ok(V.canStartDriveAction(s,m,"disconnectDrive"));
  assert.equal(V.canStartDriveAction(s,m,"deleteDrive"),false);
  assert.equal(V.canStartDriveAction(s,{...m,data:{account:"other"}}, "disconnectDrive"),false);
  assert.equal(V.canStartDriveAction({...s,signed:false},m,"disconnectDrive"),false);
  assert.equal(V.canStartDriveAction(s,m,"disconnectDrive",true),false);
  for (const id of ["driveAccount","deleteDrive"]) {
    const pending=modal(id,true), nodes=flatten(V.overlay(s,{modal:pending}));
    assert.ok(nodes.filter(n=>n.type==="button").every(n=>n.action===null));
    assert.ok(nodes.some(n=>n.live && /…$/.test(n.text)));
    const retry=flatten(V.overlay(s,{modal:{...modal(id),error:"Try again"}}));
    assert.ok(retry.some(n=>n.label==="Retry" && n.action));
    assert.ok(retry.some(n=>n.label==="Cancel" && n.action));
  }
});
test("BK-16a DS-18 partial deletion and retry keep all local data",()=>{
  const s=state(), before=structuredClone(s), m=modal("deleteDrive",true);
  let writes=0;
  const fail=V.commitDriveActionFixture(s,m,"drive-delete-failure",()=>writes++);
  assert.match(fail.error,/may have been deleted/);
  assert.equal(fail.next.driveFiles.length,1);
  assert.deepEqual(s,before);
  const result=V.commitDriveActionFixture(fail.next,m,"working",()=>writes++);
  assert.equal(writes,2);
  assert.deepEqual(result.next,{...s,driveFiles:[],driveError:null});
  assert.equal(result.message,"Drive backups deleted");
});
test("BK-16a failed revocation pauses backup without deleting files; retry disconnects",()=>{
  const s=state(), m=modal("driveAccount",true);
  const fail=V.commitDriveActionFixture(s,m,"drive-disconnect-failure",()=>{});
  assert.ok(fail.next.drivePaused);
  assert.ok(fail.next.drive);
  assert.deepEqual(fail.next.driveFiles,s.driveFiles);
  assert.equal(flatten(V.page(fail.next,{page:"backup",data:{}})).find(n=>n.label==="Back up now").action,null);
  const result=V.commitDriveActionFixture(fail.next,m,"working",()=>{});
  assert.deepEqual(result.next,{...s,drive:false,drivePaused:false,driveError:null});
  assert.equal(result.message,"Google Drive disconnected");
});
test("BK-16a offline, storage failure and stale account do not announce success",()=>{
  const s=state(),m=modal("deleteDrive",true),before=structuredClone(s);
  assert.ok(V.commitDriveActionFixture(s,m,"offline",()=>assert.fail("no write")).error);
  assert.ok(V.commitDriveActionFixture(s,m,"working",()=>{throw Error("fixture storage");}).error);
  assert.ok(V.commitDriveActionFixture(s,{...m,data:{account:"other"}},"working",()=>assert.fail("no write")).error);
  assert.deepEqual(s,before);
});
