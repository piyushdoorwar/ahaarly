"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./views.js");

const footerFor = (draft, busy) => {
  const state = V.seed();
  const chat = state.chats[0];
  const ui = { page: "chat", fields: {}, busy, modal: { id: "rename", data: { id: chat.id }, draft } };
  return V.overlay(state, ui).children.find(n => n.type === "drinkProposalFooter");
};

test("LK-27 a blank chat title explains why Save is off", () => {
  const blank = footerFor({ name: "   " });
  assert.equal(blank.reason, "Enter a title.");
  assert.equal(blank.field, "name");
  assert.equal(blank.label, "Save");
  assert.equal(blank.action[0], "rename");
  assert.equal(footerFor({ name: "Lunch out" }).reason, "");
  assert.equal(footerFor({}).reason, "", "the current title can be saved as it is");
});

test("LK-27 a suggestion in flight shows progress rather than a reason", () => {
  assert.equal(V.renameFooter("", { operation: "title" }).reason, "");
});
