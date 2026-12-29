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
