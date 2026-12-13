const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./demo.js");
test("LR-05 synthetic label pre-fills catalog identity but not intake", () => {
  const editor = V.labelEditor("log this", [V.labelSample]);
  assert.equal(editor.name, "Example snack");
  assert.equal(editor.amount, "");
  assert.equal(V.labelReview(editor.name, ""), null);
  assert.equal(V.labelEditor("log 25 g", [V.labelSample]).amount, "25");
  assert.equal(V.labelEditor("read the label", [V.labelSample]), null);
  assert.equal(V.labelEditor("log", [V.labelSample, V.samplePhoto]), null);
});
test("LR-05 review uses label values and no invented optional nutrients", () => {
  const food = V.labelReview("Example snack", "25");
  assert.equal(food.kcal, 25);
  assert.equal(food.p, 1.25);
  assert.equal(food.fiber, undefined);
  assert.equal(V.labelReview("", "25"), null);
  assert.equal(V.labelReview("Snack", "0"), null);
  assert.equal(V.labelReview("Snack", "999999999"), null);
});

test("LK-27 label review explains the first actionable blocker and clears it on correction", () => {
  for (const [name, quantity, expected] of [
    ["", "25", "Enter the product name."],
    ["x".repeat(121), "25", "Use a product name of at most 120 characters without control characters."],
    ["Snack", "", "Enter a positive consumed amount."],
    ["Snack", "0", "Enter a positive consumed amount."],
    ["Snack", "NaN", "Enter a positive consumed amount."],
    ["Snack", "999999999", "Nutrition exceeds supported limits. Check the consumed amount."]
  ]) {
    assert.equal(V.labelReviewValidation(name, quantity).reason, expected);
    assert.equal(V.labelReview(name, quantity), null);
  }
  const valid = V.labelReviewValidation("Snack", "25,5");
  assert.equal(valid.reason, null);
  assert.equal(valid.food.kcal, 25.5);
});
