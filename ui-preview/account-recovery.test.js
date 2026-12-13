"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./views.js");
test("GA-L6 LK-26 recovery labels distinguish verification from success", () => {
  for (const [kind, label] of [["cancel","Verifying cancellation…"],["restart","Verifying account…"],["rebind","Reconnecting data…"],["waitlist","Checking…"],["leave","Signing out…"]]) {
    assert.deepEqual(V.recoveryFeedback(kind,true),{label,enabled:false});
    assert.equal(V.recoveryFeedback(kind,false).enabled,true);
  }
});
