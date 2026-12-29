"use strict";
// Spec 37 UC-25..UC-33: the shared rules, checked on the preview.
const test = require("node:test"), assert = require("node:assert/strict");
const V = require("./views.js"), D = require("./demo.js");

test("UC-31 one reader for every amount, and whole numbers for targets", () => {
  for (const text of ["0,5", "0.5", "\u0966.\u096b", " 0.5 "]) assert.equal(D.amount(text), 0.5, text);
  for (const text of ["1,234.5", "-2", "1.2.3", "5 g"]) assert.ok(Number.isNaN(D.amount(text)), text);
  assert.equal(D.wholeNumber("\u0968\u0966\u0966\u0966"), 2000);
  assert.equal(D.wholeNumber("2000.5"), null);
  const reason = steps => V.profileBlockReason({ ...V.seed().profile, steps });
  assert.equal(reason("8000"), "");
  assert.match(reason("8000.5"), /whole-number step target/);
});

test("UC-25 a dialog asks one question: forms, lists and item actions are sheets", () => {
  const source = require("node:fs").readFileSync(require.resolve("./views.js"), "utf8");
  assert.ok(!source.includes('"context"'), "no floating menu");
  const walk = n => Array.isArray(n) ? n.flatMap(walk) : n && typeof n === "object" ? [n, ...walk(n.children)] : [];
  const s = V.seed(), food = s.foods[0], entry = s.foodLog[0], drink = s.drinks[0];
  const ids = [...new Set([...source.slice(source.indexOf("function overlay(")).matchAll(/case "(\w+)": /g)].map(m => m[1]))];
  let seen = 0;
  for (const id of ids) for (const data of [{}, { id: food?.id }, { id: entry?.id }, { id: drink?.id }, { id: s.dayChat }]) {
    let shown;
    try { shown = V.overlay(s, { page: "day", data: {}, fields: {}, photos: [], modal: { id, data, draft: {} } }); } catch { continue; }
    if (!shown || shown.kind !== "alert") continue;
    seen++;
    const inputs = walk(shown.children).filter(n => n.type === "field");
    assert.ok(inputs.length <= 1, id + " holds " + inputs.map(n => n.label).join(", "));
  }
  assert.ok(seen > 20, "read " + seen + " dialogs");
  for (const [id, data] of [["editDrink", { id: drink?.id }], ["serving", { id: food.id }], ["chatOptions", { id: s.dayChat }], ["profileCountry", {}], ["foodEditor", { manual: true }]])
    assert.equal(V.overlay(s, { page: "day", data: {}, fields: {}, photos: [], modal: { id, data, draft: {} } }).kind, "sheet", id);
});
