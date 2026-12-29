"use strict";
const test = require("node:test"), assert = require("node:assert/strict");
const V = require("./views.js");
const walk = n => Array.isArray(n) ? n.flatMap(walk) : n && typeof n === "object" ? [n, ...walk(n.children)] : [];
const ui = extra => ({ page: "settings", data: {}, fields: {}, photos: [], ...extra });
const dialog = modal => V.overlay(V.seed(), ui({ modal: { id: "signOutEverywhere", data: {}, draft: {}, ...modal } }));

test("GA-13 sign out on all phones sits above account deletion and says when to use it", () => {
  const labels = walk(V.page(V.seed(), ui()).children).filter(n => n.label).map(n => n.label);
  assert.ok(labels.indexOf("Sign out on all phones") > 0);
  assert.ok(labels.indexOf("Sign out on all phones") < labels.indexOf("Request account deletion"));
});
test("GA-13 one question, no way out while it runs, and a failure offers Retry", () => {
  const buttons = modal => walk(dialog(modal)).filter(n => n.type === "button").map(n => [n.label, Boolean(n.action)]);
  assert.deepEqual(buttons({}), [["Cancel", true], ["Sign out everywhere", true]]);
  assert.deepEqual(buttons({ pending: true }), [["Cancel", false], ["Sign out everywhere", false]]);
  assert.deepEqual(buttons({ error: "Couldn't sign out your phones. Check your connection and try again." }), [["Cancel", true], ["Retry", true]]);
});
