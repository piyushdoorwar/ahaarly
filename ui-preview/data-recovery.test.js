"use strict";
const test = require("node:test"), assert = require("node:assert/strict");
const V = require("./views.js");
const all = view => [view, ...(view.children || []).filter(Boolean).flatMap(all)];
const labels = (s, ui) => all(V.page(s, ui)).filter(n => n.type === "button").map(n => n.label);

test("QR-03 the recovery screen replaces every page and offers the four choices", () => {
  const s = V.seed();
  for (const page of ["day", "foodLog", "settings"]) {
    assert.deepEqual(labels({ ...s, drive: true }, { page, mode: "database-damaged" }),
      ["Retry", "Restore from Google Drive", "Restore from a file", "Save a copy"]);
  }
  assert.ok(!labels({ ...s, drive: false }, { page: "day", mode: "database-damaged" }).includes("Restore from Google Drive"));
  assert.ok(all(V.page(s, { page: "day", mode: "database-damaged" }))
    .some(n => n.text === "Ahaarly can't open its data on this phone."));
});
test("QR-03 the restore question says the damaged data is kept, and an ordinary restore does not", () => {
  const s = V.seed(), ui = { page: "day", restore: V.seed(), modal: { id: "restore" } };
  const texts = mode => all(V.overlay(s, { ...ui, mode })).map(n => n.text || n.label);
  assert.ok(texts("database-damaged").includes("The data that can't be opened is kept on this phone for 30 days, then deleted."));
  assert.ok(texts("database-damaged").includes("Restore"));
  assert.ok(texts("working").includes("Replace and restore"));
});
