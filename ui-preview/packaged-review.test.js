const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./demo.js");
const food = {name:"Snack", amount:100, unit:"g", kcal:400, p:5, c:50, f:20};
test("BC-05 LK-27 packaged review exposes blockers and permits corrected input", () => {
  const reason = (quantity, date = V.today, time = "", product = food) =>
    V.packagedReviewReason(product, quantity, date, time);
  assert.equal(reason("25"), "");
  assert.equal(reason("25,5", V.today, "9:05"), "");
  assert.equal(reason("25", V.today, "23:59"), "");
  for (const input of ["", "0", "-1", "Infinity", "NaN"])
    assert.equal(reason(input), "Enter an amount eaten above 0, up to 100,000.");
  assert.equal(reason("999999999"), "Nutrition exceeds supported limits. Check the amount eaten.");
  assert.equal(reason("25", V.addDate(V.today, 1)), "Choose today or an earlier food date.");
  for (const time of ["24:00", "12:60", "abc"])
    assert.equal(reason("25", V.today, time), "Enter a valid time (HH:mm), or leave it blank.");
  assert.equal(reason("25", V.today, "", {...food, p:undefined}), "Complete the required product details.");
});
