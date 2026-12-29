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

test("ST-29 the erase page names what goes and what stays, and the tick turns the button on", () => {
  const s = V.seed(); s.foodLog[0].synced = false; s.foodLog.slice(1).forEach(f => { f.synced = true; });
  const page = fields => { const p = V.page(s, ui({ page: "eraseData", fields })); return walk([p.children, p.footer]); };
  const text = page({}).map(n => n.text).filter(Boolean).join(" ");
  assert.match(text, /\d+ foods, \d+ drinks, .*your profile and settings\./);
  assert.match(text, /1 entry is not in Health Connect and will be lost\./);
  assert.match(text, /Your Ahaarly account and credits, records in Health Connect, and backups in Google Drive\./);
  const erase = fields => page(fields).find(n => n.label === "Erase data").action;
  assert.equal(erase({}), null);
  assert.deepEqual(erase({ eraseTicked: true }), ["eraseData"]);
});
test("ST-29 every running action keeps it off with its own reason", () => {
  const D = require("./demo.js"), reason = operation => D.eraseBlockReason({ busy: operation && { operation }, fields: { eraseTicked: true } });
  assert.deepEqual(["chat", "driveBackup", "billing", "save", ""].map(reason), ["Wait for the reply to finish.", "Wait for the backup operation to finish.",
    "Wait for your purchase to finish.", "Wait for the save to finish.", ""]);
});
test("GA-13 ST-29 GA-L1 account management runs from the mildest action to the hardest", () => {
  const labels = walk(V.page(V.seed(), ui()).children).map(n => n.label);
  const at = ["Sign out on all phones", "Erase data on this phone", "Request account deletion"].map(name => labels.indexOf(name));
  assert.deepEqual(at, [...at].sort((a, b) => a - b));
});
