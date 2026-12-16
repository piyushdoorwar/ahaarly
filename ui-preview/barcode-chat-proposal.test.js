"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./demo");

test("BC-08 barcode scan becomes a no-AI chat proposal with selected amount and timing", () => {
  const turns = V.barcodeChatTurn(V.product, 50, "2026-12-10", "13:45", "Lunch", undefined, 81);
  const [user, assistant] = turns;
  const proposal = assistant.proposal.foods[0];
  assert.equal(user.role, "user");
  assert.equal(assistant.role, "assistant");
  assert.match(user.text, /^Scanned barcode: /);
  assert.match(assistant.text, /Review this item before saving\.$/);
  assert.equal(proposal.source, "barcode");
  assert.equal(proposal.amount, 50);
  assert.equal(proposal.date, "2026-12-10");
  assert.equal(proposal.time, "13:45");
  assert.equal(proposal.meal, "Lunch");
  assert.equal(Object.hasOwn(proposal, "code"), false);
  assert.doesNotMatch(turns.map(turn => turn.text).join("\n"), new RegExp(V.product.code));
});

test("BC-08 saved barcode match keeps its saved-food identity", () => {
  const saved = { ...V.product, id: 17 };
  const [, assistant] = V.barcodeChatTurn(saved, 25, "2026-12-10", "08:10", "Breakfast", undefined, 82, true);
  const proposal = assistant.proposal.foods[0];
  assert.equal(proposal.source, "my_food");
  assert.equal(proposal.myFoodId, 17);
  assert.equal(proposal.amount, 25);
});
