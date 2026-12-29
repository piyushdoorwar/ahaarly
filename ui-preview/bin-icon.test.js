"use strict";
const test = require("node:test"), assert = require("node:assert/strict");
const V = require("./views.js");
const all = view => [view, ...(view.children || []).flat(9).filter(Boolean).flatMap(all)];

test("DX-04 an editor takes its item away with a bin in the header that names it", () => {
  const s = V.seed(), chat = s.chats.find(c => c.id === s.dayChat);
  chat.messages.push({ role: "assistant", text: "", proposal: { foods: [{ ...s.foodLog[0], name: "Invented dal" }], drinks: [] } });
  const at = chat.messages.length - 1;
  const edit = V.overlay(s, { page: "day", data: {}, fields: {}, modal: { id: "editItem", data: { proposal: true, index: 0, message: at }, draft: {} } });
  assert.equal(edit.bin.label, "Remove Invented dal");
  assert.ok(!all(edit).some(n => /^Remove/.test(n.label || "")), "no second, worded button");
  const logged = V.overlay(s, { page: "foodLog", data: {}, fields: {}, modal: { id: "editItem", data: { id: s.foodLog[0].id }, draft: {} } });
  assert.ok(!logged.bin, "a logged entry is removed from its menu");
});
test("DX-04 an action sheet's last row carries the bin and the word", () => {
  const s = V.seed(), sheet = V.overlay(s, { page: "foodLog", data: {}, fields: {}, modal: { id: "logOptions", data: { id: s.foodLog[0].id }, draft: {} } });
  const last = sheet.children.at(-1);
  assert.deepEqual([last.label, last.name || last.icon], ["Remove", "delete"]);
});
