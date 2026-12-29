"use strict";
const test = require("node:test"), assert = require("node:assert/strict");
const V = require("./views.js"), D = require("./demo.js");
const walk = n => Array.isArray(n) ? n.flatMap(walk) : n && typeof n === "object" ? [n, ...walk(n.children)] : [];
const start = drink => { const s = V.seed(); const chat = s.chats.find(c => c.id === s.dayChat); s.foodLog = [];
  s.drinks = [{ id: 71, name: "Water", amount: 250, date: V.today, time: "14:00", ...drink }];
  chat.messages = D.drinkTurnMessages(s.drinks[0], null, V.today, "14:00"); return { s, chat }; };
const reply = ({ s, chat }, text) => D.responseTo(text, [], chat, s);
const sheet = (s, id, data, draft = {}) => walk(V.overlay(s, { page: "day", data: {}, fields: {}, photos: [], modal: { id, data, draft } }));

test("SK-68 SK-69 a correction opens that drink's editor with what it was, never a second drink", () => {
  const set = start(), { action } = reply(set, "actually that was 500 ml");
  assert.deepEqual([action.type, action.drinkId, action.change, action.was], ["drink-edit", 71, { amount: 500 }, "250 mL, 14:00"]);
  assert.equal(set.s.drinks[0].amount, 250);
  const editor = sheet(set.s, "editDrink", { id: 71, was: action.was }, action.change);
  assert.ok(editor.some(n => n.text === "Was: 250 mL, 14:00"));
  assert.ok(editor.some(n => n.label === "Time"));
});
test("SK-68 a drink of a food takes a volume only", () => {
  const { s } = start({ foodEntryId: 9 });
  assert.ok(!sheet(s, "editDrink", { id: 71, was: "250 mL, 14:00" }).some(n => ["Time", "Food day"].includes(n.label)));
});
test("SK-68 a removal names the drink and asks once", () => {
  const set = start(), { action } = reply(set, "remove that water");
  assert.deepEqual([action.type, action.drinkId], ["drink-remove", 71]);
  assert.ok(sheet(set.s, "removeChatDrink", { id: 71, item: action.item }).some(n => /Water · 250 mL/.test(n.text)));
});
test("SK-67 the shown log ends with the day's fluids, and has no line without drinks", () => {
  const set = start({ amount: 1450 });
  assert.equal(reply(set, "show my log").action.fluids, "Fluids 1,450 mL");
  set.s.drinks = [];
  assert.equal(reply(set, "show my log").action.fluids, undefined);
});
