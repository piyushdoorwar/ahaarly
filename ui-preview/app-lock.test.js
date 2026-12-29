"use strict";
const test = require("node:test"), assert = require("node:assert/strict");
const V = require("./views.js");
const walk = n => Array.isArray(n) ? n.flatMap(walk) : n && typeof n === "object" ? [n, ...walk(n.children)] : [];

test("SEC-13 a locked app shows only the logo, one line and Unlock on every page", () => {
  const s = V.seed(); s.settings.appLock = true;
  for (const page of ["day", "foodLog", "dashboard", "settings", "profile"]) {
    const view = V.page(s, { page, data: {}, fields: {}, locked: true });
    const said = walk(view.children).flatMap(n => [n.text, n.label]).filter(Boolean);
    assert.deepEqual(said, ["Ahaarly is locked", "Unlock"], page);
  }
});
test("SEC-13 the lock is off by default, stays out of backups and shows its times only when on", () => {
  const s = V.seed(), rows = settings => walk(V.page({ ...s, settings }, { page: "settings", data: {}, fields: {} }).children);
  const off = rows(s.settings), on = rows({ ...s.settings, appLock: true });
  assert.equal(off.find(n => n.label === "Lock Ahaarly").checked, false);
  assert.ok(!off.some(n => n.label === "Ask again after"));
  assert.deepEqual(on.find(n => n.label === "Ask again after").items.map(i => [i.label, i.active]), [["Immediately", false], ["1 minute", true], ["5 minutes", false]]);
  assert.doesNotMatch(require("node:fs").readFileSync(__dirname + "/app.js", "utf8").match(/const preferences = Object\.fromEntries\(\[[^\]]*\]/)[0], /appLock/);
});
