"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./views.js");

test("LK-31 automatic update switch shows the saved value, locks while saving and keeps it on failure", () => {
  const idle = V.autoUpdateSwitch({ updates: true }, {});
  assert.equal(idle.checked, true);
  assert.deepEqual(idle.action, ["toggle", "updates"]);
  assert.equal(idle.pending, false);
  assert.equal(idle.detail, "");

  const saving = V.autoUpdateSwitch({ updates: true }, { busy: { operation: "updatesAuto" } });
  assert.equal(saving.checked, true, "the switch does not move before the write is saved");
  assert.equal(saving.action, null, "a second tap cannot start another save");
  assert.equal(saving.pending, true);
  assert.equal(saving.detail, "Saving…");

  const failed = V.autoUpdateSwitch({ updates: true }, { updatesAutoError: "Couldn't save automatic checks. Try again." });
  assert.equal(failed.checked, true, "a failed save keeps the last saved value");
  assert.equal(failed.warning, true);
  assert.match(failed.detail, /Couldn't save/);
  assert.deepEqual(failed.action, ["toggle", "updates"], "the switch stays usable to try again");
});

test("LK-31 settings page uses the persisted-truth switch for automatic checks", () => {
  const state = V.seed();
  const page = V.page(state, { page: "settings", fields: {}, busy: { operation: "updatesAuto" } });
  const find = nodes => nodes.flatMap(n => [n, ...find(n.children || [])]);
  const sw = find(page.children).find(n => n.type === "switch" && n.label === "Check for updates automatically");
  assert.ok(sw);
  assert.equal(sw.pending, true);
});
