"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./views.js");

test("LK-21 exact surviving opener ordinal or logical fallback", () => {
  assert.equal(V.modalFocusIndex(2, 1), 1);
  assert.equal(V.modalFocusIndex(1, 1), -1);
  assert.equal(V.modalFocusIndex(0, 0), -1);
});
test("LK-21 trap tab at modal boundaries and recover from lost focus", () => {
  assert.equal(V.modalTabWrap(-1, 3, false), 0);
  assert.equal(V.modalTabWrap(-1, 3, true), 2);
  assert.equal(V.modalTabWrap(0, 3, true), 2);
  assert.equal(V.modalTabWrap(2, 3, false), 0);
  assert.equal(V.modalTabWrap(1, 3, false), null);
  assert.equal(V.modalTabWrap(1, 3, true), null);
  assert.equal(V.modalTabWrap(-1, 0, false), -1);
});
