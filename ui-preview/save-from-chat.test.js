"use strict";
const test = require("node:test"), assert = require("node:assert/strict"), D = require("./demo.js"), V = require("./views.js");

const row = () => D.labelProposal("Invented snack", 25, D.today, "12:00");

test("MF-18 an incomplete label is not saved on confirm; the receipt names what to add", () => {
  const result = D.capturedSave(row(), [], {});
  assert.equal(result.food, null);
  assert.equal(result.outcome.state, "ready");
  assert.equal(result.outcome.missing, "To save it, add: brand, pack size");
  assert.equal(D.captureStatus(row(), [], {}), "To save it, add: brand, pack size");
});

test("MF-18 a label read opens the gap editor from the stored facts; other items start the session", () => {
  assert.deepEqual(D.captureSaveOffer(row(), []).food, row().capture.food);
  assert.equal(D.captureSaveOffer({ name: "Invented dal" }, []), null);
  const saved = D.captureSaveOffer({ ...row(), myFoodId: 7 }, [{ id: 7, name: "Invented snack" }]);
  assert.equal(saved.saved.id, 7);
});

test("MF-18 PK-10 the gap editor asks for the gaps first and blocks Save until they are filled", () => {
  const state = D.seed();
  const ui = { modal: { id: "foodEditor", data: { food: row().capture.food, capture: true }, draft: {} } };
  const drawn = () => V.overlay(state, ui);
  const footer = () => drawn().children.find(node => node.type === "foodEditorSave");
  const text = JSON.stringify(drawn());
  assert.ok(text.includes("Missing details: brand, pack size"));
  assert.ok(text.indexOf('"brand"') < text.indexOf('"name"'));
  assert.ok(text.includes("Scan barcode (optional)"));
  assert.equal(footer().reason, "Complete the brand, pack size before saving.");
  Object.assign(ui.modal.draft, { brand: "Example Foods", size: "60 g" });
  assert.equal(footer().reason, "");
});
