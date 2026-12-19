"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./views.js");
const nodes = n => n ? [n, ...(n.children || []).flatMap(nodes)] : [];

test("UP-14 a newer Play version takes the place of the app until it is installed", () => {
  const s = V.seed(); s.signed = true; s.update = "required";
  const view = nodes(V.page(s, { page: "day", data: {}, fields: {}, photos: [], composer: "" }));
  assert.ok(view.some(n => n.text === "Update Ahaarly"));
  const update = view.find(n => n.label === "Update");
  assert.deepEqual(update.action, ["install"]);
  assert.ok(!view.some(n => n.label === "Later"), "there is no Later");
  const cancelled = nodes(V.page(s, { page: "day", data: {}, fields: {}, updateOutcome: "Update cancelled" }));
  assert.ok(cancelled.some(n => n.text === "Update cancelled"));
  s.installed = true;
  assert.ok(!nodes(V.page(s, { page: "day", data: {}, fields: {}, photos: [], composer: "" })).some(n => n.text === "Update Ahaarly"));
});

test("UP-14 Settings shows the version status with no update switch or install button", () => {
  const s = V.seed(); s.signed = true;
  const view = nodes(V.page(s, { page: "settings", data: {}, fields: {} }));
  const version = view.find(n => n.type === "version");
  assert.equal(version.status, "Up to date");
  assert.ok(!view.some(n => n.label === "Check for updates automatically"));
  assert.ok(!view.some(n => n.label === "Download and install" || n.label === "Restart"));
  s.update = "failed";
  assert.equal(nodes(V.page(s, { page: "settings", data: {}, fields: {} })).find(n => n.type === "version").status, "Could not check for updates");
});
