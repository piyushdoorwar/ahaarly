"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./views.js");

test("DC-09 LK-27 capacity blocks photos but not barcode; removal restores availability", () => {
  const reason = "Maximum 4 photos per message. Remove a photo to add another.";
  assert.deepEqual(V.attachmentCapacity(4, true), {reason, canAddPhoto: false, canOpen: true});
  assert.deepEqual(V.attachmentCapacity(4, false), {reason, canAddPhoto: false, canOpen: false});
  assert.deepEqual(V.attachmentCapacity(3, false), {reason: "", canAddPhoto: true, canOpen: true});
  assert.equal(V.attachmentCapacity(4, true, false).canOpen, false);
  assert.equal(V.attachmentCapacity(0, true, false).canAddPhoto, false);
});

test("DC-09 LK-27 full attachment sheet explains limit and preserves barcode", () => {
  const state = V.seed();
  const sheet = (count, editor) => V.overlay(state, {photos: Array(count).fill("sample"), modal: {id: "attachments", data: {editor}}});
  for (const editor of [false, true]) {
    const full = sheet(4, editor).children;
    assert.equal(full.find(n => n.label === "Take photo").action, null);
    assert.equal(full.find(n => n.label === "Choose photos").action, null);
    assert.ok(full.find(n => n.text?.includes("Remove a photo")));
    assert.ok(sheet(3, editor).children.find(n => n.label === "Take photo").action);
    assert.equal(Boolean(full.find(n => n.label === "Scan barcode")?.action), !editor);
    if (!editor) assert.equal(full.find(n => n.label === "Use sample nutrition label").action, null);
  }
});
