"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./views.js");

function controls(view) {
  return [view, ...(view.children || []).flatMap(controls)];
}
test("BK-05a LK-27 restore gate describes a busy backup or a conflicting chat or save", () => {
  assert.equal(V.restoreBlockReason({mode:"working"}), "");
  assert.match(V.restoreBlockReason({mode:"restore-blocked"}), /current chat or save/);
  assert.match(V.restoreBlockReason({mode:"restore-blocked",busy:{operation:"restore"}}), /backup operation/);
});
test("BK-05a LK-27 keeps reviewed data and disables only restore when eligibility changes", () => {
  const s = V.seed();
  const ui = {mode:"restore-blocked",restore:V.seed(),modal:{id:"restore"}};
  const find = mode => controls(V.overlay(s,{...ui,mode})).find(node => node.label === "Replace and restore");
  const blocked = find("restore-blocked");
  assert.equal(blocked.action,null);
  assert.equal(blocked.disabledReason,V.restoreBlockReason(ui));
  assert.deepEqual(find("working").action,["restore"]);
  const view = controls(V.overlay(s,ui));
  assert.ok(view.some(node => node.label === "Cancel" && node.action));
  assert.ok(view.some(node => node.text === V.restoreBlockReason(ui)));
  assert.ok(view.some(node => node.text === "Records already saved to Health Connect stay there."));
});
test("BK-30 the question offers an export first only when there is something to lose", () => {
  const s = V.seed(), ui = {mode:"working",restore:V.seed(),modal:{id:"restore"}};
  const offer = data => controls(V.overlay(data,ui)).find(node => node.label === "Export current data first");
  assert.deepEqual(offer(s).action,["exportBeforeRestore"]);
  assert.equal(offer(s).variant,"text");
  assert.equal(offer({...s,foodLog:[],drinks:[],foods:[],chats:s.chats.map(chat => ({...chat,messages:[]}))}),undefined);
});
test("BK-05a LK-27 Drive restore points show the same blocker", () => {
  const s = V.seed();
  s.driveFiles = [{id:1,label:"Example restore point",size:"1 KB"}];
  const ui = {mode:"restore-blocked",modal:{id:"driveList"}};
  const row = controls(V.overlay(s,ui)).find(node => node.label === "Example restore point");
  assert.equal(row.action,null);
  assert.equal(row.disabledReason,V.restoreBlockReason(ui));
  const ready = controls(V.overlay(s,{...ui,mode:"working"})).find(node => node.label === row.label);
  assert.deepEqual(ready.action,["prepareRestore",1]);
});
