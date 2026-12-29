"use strict";
const test = require("node:test"), assert = require("node:assert/strict");
const V = require("./views.js");
const all = view => [view, ...(view.children || []).flat(9).filter(Boolean).flatMap(all)];

test("DX-40 Settings offers Device setting, Light and Dark, one selected, and only those are kept", () => {
  const items = state => all(V.page(state, { page: "settings", data: {}, fields: {} })).find(n => n.type === "segmented" && n.label === "Theme").items;
  const s = V.seed();
  assert.deepEqual(items(s).map(i => [i.label, i.active]), [["Device setting", true], ["Light", false], ["Dark", false]]);
  assert.deepEqual(items(s)[2].action, ["setPreference", "theme", "Dark"]);
  s.settings.theme = "Dark";
  assert.deepEqual(items(s).filter(i => i.active).map(i => i.label), ["Dark"]);
  assert.ok(V.validPreviewPreference("theme", "Light") && !V.validPreviewPreference("theme", "Sepia"));
});
