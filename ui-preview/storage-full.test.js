"use strict";
const test = require("node:test"), assert = require("node:assert/strict");
const V = require("./views.js");
const all = view => view ? [view, ...(view.children || []).filter(Boolean).flatMap(all)] : [];
const labels = view => all(view).filter(n => n.type === "button").map(n => n.label);

test("QR-02 a photo that cannot be stored offers to send the text without it", () => {
  assert.deepEqual(labels(V.chatStatus(false, V.storageFull.photo, "two rotis")), ["Send without the photo"]);
  assert.deepEqual(labels(V.chatStatus(false, V.storageFull.photo, "")), []);
  assert.equal(V.storageFull.save, "Couldn't save. Your phone is full.");
});
