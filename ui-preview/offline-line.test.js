"use strict";
const test = require("node:test"), assert = require("node:assert/strict");
const V = require("./views.js");
const walk = n => Array.isArray(n) ? n.flatMap(walk) : n && typeof n === "object" ? [n, ...walk(n.children), ...walk(n.footer)] : [];
const lines = ui => walk(V.page(V.seed(), { page: "day", data: {}, fields: {}, photos: [], composer: "", mode: "offline", ...ui }))
  .filter(n => n.text === V.OFFLINE_LINE).length;

test("UC-28 one line above the composer once the connection has been gone two seconds", () => {
  assert.equal(V.OFFLINE_AFTER_MS, 2000);
  assert.equal(lines({ offlineShown: true }), 1);
  assert.equal(lines({ offlineShown: true, page: "mealPlan" }), 1);
  assert.equal(lines({ offlineShown: false }), 0, "not before");
  assert.equal(lines({ offlineShown: true, mode: "working" }), 0, "it leaves with the connection back");
});
