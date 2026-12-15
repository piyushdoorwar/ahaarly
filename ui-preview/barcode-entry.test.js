"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const D = require("./demo.js");
const V = require("./views.js");

test("LK-27 a typed barcode names why Look up is off", () => {
  assert.equal(D.barcodeEntryIssue(""), "Enter the barcode number.");
  for (const code of ["123", "12345678901", "00000000", "abcdefgh"])
    assert.equal(D.barcodeEntryIssue(code), "Enter a valid 8, 12, 13 or 14 digit barcode.", code);
  assert.equal(D.barcodeEntryIssue(V.product.code), "");
});

test("LK-27 the barcode dialog disables Look up with its reason", () => {
  const state = V.seed();
  const footerFor = code => V.overlay(state, { page: "chat", fields: {}, modal: { id: "barcode", data: {}, draft: { code } } })
    .children.find(n => n.type === "drinkProposalFooter");
  const blank = footerFor("");
  assert.equal(blank.label, "Look up");
  assert.deepEqual(blank.action, ["lookup"]);
  assert.equal(blank.field, "code");
  assert.equal(footerFor("123").reason, "Enter a valid 8, 12, 13 or 14 digit barcode.");
  assert.equal(footerFor(V.product.code).reason, "");
});

 test("LK-21 barcode rescan and nested web confirmation preserve the owning modal", () => {
  const s = V.seed();
  const flat = n => [n, ...(n.children || []).flatMap(flat)];
  const nodes = data => flat(V.overlay(s, {page:"chat", fields:{}, modal:{id:"barcode", data, draft:{code:V.product.code}}}));
  assert.deepEqual(nodes({}).find(n=>n.label==="Scan barcode").action, ["barcodeRescan"]);
  const web = nodes({missing:true, code:V.product.code}).find(n=>n.label==="Search the web (sample)");
  assert.equal(web.action[0], "open");
  assert.equal(web.action[1], "webSearchFixture");
  assert.notEqual(web.action[3], true);
});
