"use strict";
// Black-box acceptance tests for spec/30-app-look.md LK-99..LK-102 (preview side), with
// spec/07 CF-05 and the chat menu text in spec 14. Written from the spec and public view
// descriptors only. Dispatch (app.js) needs a browser, so pending/undone states are set on
// the proposal directly (proposal.discardPending) and the rendered descriptors are checked.
// All foods are invented.
const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./views.js");

const flat = root => { const out = []; const walk = n => { if (!n || typeof n !== "object") return; if (Array.isArray(n)) return n.forEach(walk); out.push(n); Object.values(n).forEach(v => { if (v && typeof v === "object") walk(v); }); }; walk(root); return out; };
const fields = view => flat(view).filter(n => n.type === "field");
const buttons = view => flat(view).filter(n => n.type === "button");
const texts = view => flat(view).map(n => n.text).filter(Boolean);
const FORMAT_HINT = /YYYY|yyyy|MM|DD|dd|HH|hh:mm|\bmm\b|24-hour|12-hour|\(|e\.g\./;

// ---------- LK-99 ----------
function withFoodProposal(extra = {}) {
  const s = V.seed();
  const row = V.labelProposal("Zorblat crisps", 25, s.date, "12:00");
  delete row.capture;
  s.chats.find(c => c.id === s.dayChat).messages = [
    { role: "user", text: "I had these", time: "12:00" },
    { role: "assistant", text: "Here is the item.", time: "12:00", proposal: { foods: [row], drinks: [], ...extra } }];
  return { s, row };
}
function withDrinkProposal() {
  const s = V.seed();
  const drink = { name: "Water", amount: 300, date: s.date, time: "10:00", kind: "water" };
  s.chats.find(c => c.id === s.dayChat).messages = [
    { role: "user", text: "a glass of water" },
    { role: "assistant", text: "Logged as a proposal.", proposal: { foods: [], drinks: [drink] } }];
  return s;
}
const editors = () => {
  const { s, row } = withFoodProposal();
  const ds = withDrinkProposal();
  const existing = s.drinks[0];
  return [
    { name: "Edit item", view: V.overlay(s, { page: "day", fields: {}, modal: { id: "editItem", data: { index: 0, review: true }, draft: {} }, review: { foods: [row], drinks: [] } }), date: "Food date", time: "Time" },
    { name: "Add drink", view: V.overlay(s, { page: "dashboard", fields: {}, modal: { id: "editDrink", data: { date: V.today }, draft: {} } }), date: "Food day", time: "Time" },
    { name: "Edit drink", view: V.overlay(s, { page: "dashboard", fields: {}, modal: { id: "editDrink", data: { id: existing.id }, draft: {} } }), date: "Food day", time: "Time" },
    { name: "Drink proposal", view: V.overlay(ds, { page: "day", fields: {}, modal: { id: "editDrink", data: { proposal: true, index: 0, message: 1 }, draft: {} } }), date: "Food day", time: "Time" },
    { name: "Packaged portion", view: V.overlay(s, { page: "day", fields: {}, modal: { id: "packaged", data: { food: V.product }, draft: {} } }), date: "Food date", time: "Time, optional" },
  ];
};

test("LK-99 each editor names its date and time fields without format hints", () => {
  for (const e of editors()) {
    const f = fields(e.view);
    const date = f.find(n => n.key === "date"), time = f.find(n => n.key === "time");
    assert.ok(date, e.name + " has a date field");
    assert.ok(time, e.name + " has a time field");
    assert.equal(date.label, e.date, e.name);
    assert.equal(time.label, e.time, e.name);
    for (const n of [date, time]) assert.doesNotMatch(n.label, FORMAT_HINT, e.name + ": " + n.label);
  }
});

test("LK-99 the preview uses the browser's date and time inputs, not text", () => {
  for (const e of editors()) {
    const f = fields(e.view);
    assert.equal(f.find(n => n.key === "date").input, "date", e.name);
    assert.equal(f.find(n => n.key === "time").input, "time", e.name);
  }
});

test("LK-99 no text near the editors carries a typed-format hint", () => {
  for (const e of editors()) {
    for (const t of texts(e.view)) assert.doesNotMatch(t, /YYYY|yyyy|HH:MM|hh:mm|DD\/MM/, e.name + ": " + t);
  }
});

test("LK-99 the existing values show in the fields (date and time kept)", () => {
  const [item, , edit, prop, pack] = editors();
  assert.equal(fields(item.view).find(n => n.key === "date").value, V.seed().date);
  assert.equal(fields(item.view).find(n => n.key === "time").value, "12:00");
  assert.ok(fields(edit.view).find(n => n.key === "time").value, "an existing drink keeps its time");
  assert.equal(fields(prop.view).find(n => n.key === "time").value, "10:00");
  assert.equal(fields(pack.view).find(n => n.key === "time").value, "", "optional time starts empty");
});

// ---------- LK-100 ----------
test("LK-100 My Foods' Add food opens the Add food sheet; Barcode stays its own header control", () => {
  const p = V.page(V.seed(), { page: "foods", data: {}, fields: {} });
  const add = p.actions.find(a => a.label === "Add food");
  const barcode = p.actions.find(a => a.label === "Barcode");
  assert.ok(add, "header has Add food");
  assert.ok(barcode, "header keeps Barcode");
  assert.equal(add.action[0], "open");
  assert.equal(add.action[1], "addFoodOptions");
  assert.notDeepEqual(barcode.action, add.action);
});

test("LK-100 the Add food sheet lists Describe with AI and Enter manually, no Barcode row", () => {
  const sheet = V.overlay(V.seed(), { page: "foods", data: {}, modal: { id: "addFoodOptions", data: {}, draft: {} } });
  assert.equal(sheet.title, "Add food");
  assert.equal(sheet.kind, "sheet");
  const rows = flat(sheet).filter(n => n.action);
  assert.deepEqual(rows.map(n => n.label), ["Describe with AI", "Enter manually"]);
  assert.ok(!flat(sheet).some(n => /barcode/i.test(n.label || "")), "Barcode is not repeated");
  assert.deepEqual(rows[0].action, ["draftFood"], "Describe with AI opens the food chat as + did before");
  assert.equal(rows[1].action[0], "open");
  assert.equal(rows[1].action[1], "foodEditor");
  assert.equal(rows[1].action[2].manual, true);
});

test("LK-100 Enter manually opens an editor titled Add food manually", () => {
  const sheet = V.overlay(V.seed(), { page: "foods", data: {}, modal: { id: "addFoodOptions", data: {}, draft: {} } });
  const [, , data] = flat(sheet).find(n => n.label === "Enter manually").action;
  const editor = V.overlay(V.seed(), { page: "foods", data: {}, fields: {}, modal: { id: "foodEditor", data, draft: {} } });
  assert.equal(editor.title, "Add food manually");
  assert.ok(fields(editor).some(n => n.key === "name"), "a blank food form");
});

// ---------- LK-101 ----------
const dayView = s => V.page(s, { page: "day", data: {}, composer: "", photos: [], fields: {} });

test("LK-101 CF-05 an open proposal offers Review and save and Discard", () => {
  const { s } = withFoodProposal();
  const b = buttons(dayView(s));
  assert.ok(b.some(n => n.label === "Review and save" && n.variant === "primary"));
  const discard = b.find(n => n.label === "Discard");
  assert.ok(discard);
  assert.equal(discard.action[0], "pendingDiscard", "Discard starts a pending discard, not a delete");
  assert.equal(discard.action[1], 1, "names the proposal's message");
});

test("LK-101 pending discard shows Estimate discarded with Undo in place of the card", () => {
  const { s } = withFoodProposal({ discardPending: true });
  const view = dayView(s);
  assert.ok(texts(view).includes("Estimate discarded"));
  const undo = buttons(view).find(n => n.label === "Undo" || n.label === "Undo discard");
  assert.ok(undo, "Undo button");
  assert.deepEqual(undo.action, ["undoDiscard", 1]);
  assert.ok(!buttons(view).some(n => n.label === "Review and save" || n.label === "Discard"), "the card's actions are replaced");
  // Not committed yet: the proposal row is still held in state.
  const msg = s.chats.find(c => c.id === s.dayChat).messages[1];
  assert.equal(msg.proposal.foods.length, 1, "rows kept during the wait");
  assert.ok(!msg.proposal.resolution, "nothing resolved during the wait");
});

test("LK-101 the pending line sits in a live region so the change is announced", () => {
  const { s } = withFoodProposal({ discardPending: true });
  const line = flat(dayView(s)).find(n => Array.isArray(n.children) && n.children.some(c => c.text === "Estimate discarded"));
  assert.ok(line);
  assert.equal(line.live, true);
});

test("LK-101 Undo is read as Undo discard", () => {
  const { s } = withFoodProposal({ discardPending: true });
  const undo = buttons(dayView(s)).find(n => n.action && n.action[0] === "undoDiscard");
  // The preview renderer uses the button label as its accessible name.
  assert.equal(undo.label === "Undo discard" || undo.spoken === "Undo discard" || undo.ariaLabel === "Undo discard" || undo.accessibleLabel === "Undo discard", true,
    "accessible name: " + JSON.stringify(undo));
});

test("LK-101 after Undo (pending cleared) the card returns as it was", () => {
  const { s } = withFoodProposal({ discardPending: true });
  const before = JSON.stringify(withFoodProposal().s.chats.find(c => c.id === s.dayChat).messages[1].proposal.foods);
  delete s.chats.find(c => c.id === s.dayChat).messages[1].proposal.discardPending;
  const view = dayView(s);
  assert.ok(!texts(view).includes("Estimate discarded"));
  assert.ok(buttons(view).some(n => n.label === "Review and save"));
  assert.ok(buttons(view).some(n => n.label === "Discard"));
  assert.equal(JSON.stringify(s.chats.find(c => c.id === s.dayChat).messages[1].proposal.foods), before);
});

// ---------- LK-102 ----------
test("LK-102 chat options list Rename then Delete chat in the danger colour", () => {
  const o = V.overlay(V.seed(), { page: "day", data: {}, fields: {}, modal: { id: "chatOptions", data: { id: 3 }, draft: {} } });
  const b = o.children.filter(n => n.type === "link");
  assert.equal(o.kind, "sheet", "UC-25: the shared action sheet, not a floating menu");
  assert.deepEqual(b.map(n => n.label), ["Rename", "Delete chat"]);
  assert.equal(b[1].danger, true);
  assert.notEqual(b[0].danger, true);
  assert.deepEqual(b[1].action.slice(0, 3), ["open", "deleteChat", { id: 3 }]);
});

test("LK-102 Delete chat is off while a reply or another action runs", () => {
  const o = V.overlay(V.seed(), { page: "day", data: {}, fields: {}, busy: true, modal: { id: "chatOptions", data: { id: 3 }, draft: {} } });
  assert.equal(o.children.find(n => n.label === "Delete chat").action, null);
});

const DELETE_BODY = "This removes its messages and photos from this phone and from your next Drive backup. It can't be undone.";
const KEPT_BODY = "This chat has saved food or drinks, so it stays. Delete them in the Food log first if you want the chat gone.";

test("LK-102 a chat with only messages asks Delete <title>? with Cancel and Delete", () => {
  const s = V.seed();
  for (const id of [1, 3]) {
    const title = s.chats.find(c => c.id === id).title;
    const d = V.overlay(s, { page: "day", data: {}, fields: {}, modal: { id: "deleteChat", data: { id }, draft: {} } });
    assert.equal(d.title, "Delete " + title + "?");
    assert.ok(texts(d).includes(DELETE_BODY));
    const b = buttons(d);
    assert.deepEqual(b.map(n => n.label), ["Cancel", "Delete"]);
    assert.deepEqual(b[0].action, ["close"]);
    assert.equal(b[1].variant, "danger");
    assert.deepEqual(b[1].action, ["deleteChat", id]);
  }
});

test("LK-102 a chat with saved food or drinks stays, with OK only", () => {
  const s = V.seed();
  for (const id of [2, 39]) {
    const d = V.overlay(s, { page: "day", data: {}, fields: {}, modal: { id: "deleteChat", data: { id }, draft: {} } });
    assert.ok(texts(d).includes(KEPT_BODY), id);
    assert.ok(!texts(d).includes(DELETE_BODY), id);
    const b = buttons(d);
    assert.deepEqual(b.map(n => n.label), ["OK"], id);
    assert.deepEqual(b[0].action, ["close"]);
    assert.ok(!flat(d).some(n => n.action && n.action[0] === "deleteChat"), "no way to delete it");
  }
});

test("LK-102 a chat whose only food came as a saved drink also stays", () => {
  const s = V.seed();
  s.chats.push({ id: 900, title: "Drinks only", date: s.date, messages: [{ role: "user", text: "tea" }, { role: "assistant", saved: { foods: [], drinks: [7] } }] });
  const d = V.overlay(s, { page: "day", data: {}, fields: {}, modal: { id: "deleteChat", data: { id: 900 }, draft: {} } });
  assert.ok(texts(d).includes(KEPT_BODY));
});

test("LK-102 chatDeletable truth table", () => {
  const chat = messages => ({ id: 99, title: "Sample", messages });
  const rows = [
    ["no messages", [], true],
    ["text only", [{ role: "user", text: "hi" }, { role: "assistant", text: "hello" }], true],
    ["unsaved proposal", [{ role: "assistant", text: "x", proposal: { foods: [{ name: "Zorblat crisps" }], drinks: [] } }], true],
    ["pending discard proposal", [{ role: "assistant", proposal: { foods: [{ name: "Zorblat crisps" }], drinks: [], discardPending: true } }], true],
    ["saved block with nothing in it", [{ role: "assistant", saved: { foods: [], drinks: [] } }], true],
    ["saved food", [{ role: "assistant", saved: { foods: [12], drinks: [] } }], false],
    ["saved drink", [{ role: "assistant", saved: { foods: [], drinks: [5] } }], false],
    ["proposal plus saved food", [{ role: "assistant", proposal: { foods: [{ name: "a" }], drinks: [] } }, { role: "assistant", saved: { foods: [3], drinks: [] } }], false],
  ];
  for (const [name, messages, want] of rows) assert.equal(V.chatDeletable(chat(messages)), want, name);
  const s = V.seed();
  assert.equal(V.chatDeletable(s.chats.find(c => c.id === 2)), false, "seed chat with saved foods");
  assert.equal(V.chatDeletable(s.chats.find(c => c.id === 3)), true, "seed chat with only messages");
});
