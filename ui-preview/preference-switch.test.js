"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./views.js");

const all = nodes => nodes.flatMap(n => [n, ...all(n.children || [])]);
const sw = nodes => nodes.find(n => n.type === "switch");

test("LK-31 Settings switches keep the saved value while saving and lock every switch", () => {
  const sx = { diagnosticsEnabled: true, shareCatalogProducts: true };
  const ui = { busy: { operation: "preference", scope: { key: "diagnosticsEnabled" } } };
  const saving = V.preferenceSwitch("diagnosticsEnabled", sx, ui).filter(Boolean);
  assert.equal(sw(saving).checked, true, "the switch does not move before the write is saved");
  assert.equal(sw(saving).action, null);
  assert.ok(saving.some(n => n.type === "status" && n.state === "running" && n.text === "Saving…"));
  const other = V.preferenceSwitch("shareCatalogProducts", sx, ui).filter(Boolean);
  assert.equal(sw(other).action, null, "no second save starts while one is pending");
  assert.equal(other.length, 1);
});

test("LK-31 a failed save keeps the saved value with a named error and Retry", () => {
  const key = "showLabelInsights";
  const message = V.preferenceFailure(key, false);
  assert.equal(message, "Couldn't save label insights. Try again.");
  const nodes = V.preferenceSwitch(key, { showLabelInsights: true }, { preferenceErrors: { [key]: { wanted: false, message } } }).filter(Boolean);
  assert.equal(sw(nodes).checked, true);
  assert.deepEqual(sw(nodes).action, ["toggle", key], "the switch stays usable");
  assert.ok(nodes.some(n => n.type === "status" && n.state === "failed" && n.live && n.text === message));
  assert.ok(nodes.some(n => n.type === "button" && n.label === "Retry" && n.action[0] === "retryPreference"));
});

test("LK-31 ST-21 an opt-out whose cleanup failed stays off and locked until Retry", () => {
  const key = "shareCatalogProducts";
  assert.equal(V.preferenceSwitches[key].cleanup, true);
  assert.equal(V.preferenceSwitches.showLabelInsights.cleanup, undefined, "label insights has no cleanup step");
  const failure = { wanted: false, cleanupPending: true, message: V.preferenceFailure(key, true) };
  const nodes = V.preferenceSwitch(key, { [key]: false }, { preferenceErrors: { [key]: failure } }).filter(Boolean);
  assert.equal(sw(nodes).checked, false, "the opt-out did save");
  assert.equal(sw(nodes).action, null, "it cannot be turned back on before cleanup finishes");
  assert.match(nodes.find(n => n.type === "status").text, /cleanup couldn't finish/);
  assert.ok(nodes.some(n => n.type === "button" && n.label === "Retry"));
});

test("LK-31 the Settings page uses the persisted-truth switches", () => {
  const state = V.seed();
  const page = V.page(state, { page: "settings", fields: {}, preferenceErrors: { diagnosticsEnabled: { wanted: true, message: "x" } } });
  const labels = all(page.children).filter(n => n.type === "switch").map(n => n.label);
  Object.values(V.preferenceSwitches).forEach(p => assert.ok(labels.includes(p.label)));
  assert.ok(all(page.children).some(n => n.type === "button" && n.label === "Retry"));
});
