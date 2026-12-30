"use strict";
const test = require("node:test"), assert = require("node:assert/strict");
const V = require("./views.js");
const all = view => view ? [view, ...(view.children || []).flat(9).filter(Boolean).flatMap(all)] : [];
const text = nodes => nodes.map(n => n.text || "").join(" | ");

test("FL-23 the Food log says nothing about an empty day before the day is read", () => {
  const state = V.seed();
  state.foodLog = [];
  const loading = all(V.page(state, { page: "foodLog", data: {}, fields: {}, mode: "loading" }));
  assert.equal(loading.filter(n => n.type === "loadingBlocks" && n.page === "Food log").length, 1);
  assert.ok(!/Nothing logged/.test(text(loading)) && !loading.some(n => /food-log-totals/.test(n.className)));
  const read = all(V.page(state, { page: "foodLog", data: {}, fields: {} }));
  assert.match(text(read), /Nothing logged\. Tell the chat/);
  assert.ok(!read.some(n => n.type === "loadingBlocks"));
});
