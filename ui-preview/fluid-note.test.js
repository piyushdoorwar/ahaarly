"use strict";
// DH-35a: the app writes the not-counted note; Add amount adds the linked drink row.
const test = require("node:test"), assert = require("node:assert/strict"), V = require("./views.js");
const cola = { name: "Fizzlo Zero cola", amount: 1, unit: "can", date: "2026-12-21", time: "14:12" };

test("DH-35a the note text is exact", () => {
  assert.equal(V.NOT_COUNTED_NOTE, "Not counted in hydration: no amount given");
});

test("DH-35a a fluid by unit with no drink row shows the note; alcohol, soup, Off and a drink row do not", () => {
  assert.equal(V.fluidNoteApplies(cola, null, false, false), true);
  assert.equal(V.fluidNoteApplies({ ...cola, name: "Brewly lager beer" }, null, false, false), false);
  assert.equal(V.fluidNoteApplies({ ...cola, name: "Tomato soup", unit: "cup" }, null, false, false), false);
  assert.equal(V.fluidNoteApplies(cola, null, false, true), false);
  assert.equal(V.fluidNoteApplies(cola, null, true, false), false);
  assert.equal(V.fluidNoteApplies({ name: "Roti", amount: 2, unit: "roti" }, null, false, false), false);
});

test("DH-35a a saved food Off never shows the note; On without a volume does", () => {
  const shake = { countsInHydration: true, amount: 40, unit: "g" };
  assert.equal(V.fluidNoteApplies({ name: "Shake", amount: 40, unit: "g" }, shake, false, false), true);
  assert.equal(V.fluidNoteApplies(cola, { ...shake, countsInHydration: false }, false, false), false);
});

test("DH-35a Add amount validates as DH-10 and adds the linked drink, hiding the note", () => {
  const proposal = { foods: [cola], drinks: [] };
  for (const bad of ["", "0", "-5", "100001", "abc"]) assert.ok(V.addProposalAmount(proposal, 0, bad).reason, bad);
  const added = V.addProposalAmount(proposal, 0, "330");
  assert.equal(added.reason, "");
  assert.deepEqual(added.proposal.drinks.map(d => [d.amount, d.foodIndex]), [[330, 0]]);
  assert.equal(V.fluidNoteApplies(cola, null, added.proposal.drinks.length > 0, false), false);
});

test("DH-35a the proposal card shows the note and an Add amount button, and the outcome card does not", () => {
  const s = V.seed();
  const chat = s.chats.find(c => c.id === s.dayChat);
  chat.messages.push({ role: "assistant", text: "Here you go", proposal: { foods: [{ ...cola, id: undefined, meal: "Snack", kcal: 0 }], drinks: [] } });
  const page = JSON.stringify(V.page(s, { page: "day", data: {} }));
  assert.ok(page.includes("Not counted in hydration: no amount given"));
  assert.ok(page.includes("Add amount"));
  chat.messages.pop();
  chat.messages.push({ role: "assistant", text: "Saved", saved: { foods: [], drinks: [], edits: [] } });
  assert.ok(!JSON.stringify(V.page(s, { page: "day", data: {} })).includes("Not counted in hydration"));
});
