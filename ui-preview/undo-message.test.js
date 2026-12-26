"use strict";
const test = require("node:test"), assert = require("node:assert/strict"), fs = require("node:fs"), path = require("node:path");
const V = require("./views.js");
const app = fs.readFileSync(path.join(__dirname, "app.js"), "utf8");
const all = view => view ? [view, ...(view.children || []).filter(Boolean).flatMap(all)] : [];

test("UC-23 a message shows for 4 seconds, or 5 with an action", () => {
  assert.equal(V.messageMillis(false), 4000);
  assert.equal(V.messageMillis(true), 5000);
});
test("MF-22 Undo puts the same food back in its place unless its barcode moved", () => {
  const state = V.seed(), before = structuredClone(state.foods), food = state.foods[1];
  state.foods = state.foods.filter(row => row !== food);
  assert.equal(V.undoDeletedFood(state, food, 1), "");
  assert.deepEqual(state.foods, before);
  const coded = { ...food, id: 9001, code: "8900000000012" };
  state.foods.push({ ...food, id: 9002, code: coded.code });
  assert.equal(V.undoDeletedFood(state, coded, 0), "Couldn't undo. This barcode is on another food now.");
  assert.ok(!state.foods.some(row => row.id === 9001));
});
test("FL-19 DH-51 a removal waits, and what fails in Health Connect is recorded only after the wait", () => {
  const removal = app.slice(app.indexOf('case "deleteLog": {'), app.indexOf('case "addBackHealthRecord"'));
  assert.ok(removal.indexOf("onEnd") < removal.indexOf("pendingRemovals"));
  assert.match(removal, /screen: ui\.page/);
  assert.match(app, /toastWait\.screen !== ui\.page\) endMessage\(\)/);
});
