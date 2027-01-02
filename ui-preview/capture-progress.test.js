const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./demo.js");
const states = rows => rows.map(row => row.state);
test("LR-18 rows look while working and a check needs a fact", () => {
  assert.deepEqual(states(V.captureRows({}, { phone: [], phoneDone: false })), Array(5).fill("looking"));
  assert.deepEqual(states(V.captureRows({}, { phone: ["code"], phoneDone: true })), ["looking", "looking", "looking", "looking", "found"]);
  assert.deepEqual(states(V.captureRows({}, { phone: [], phoneDone: true })).at(-1), "missing");
  assert.deepEqual(states(V.captureRows({ name: "Oats" }, null)), ["missing", "found", "missing", "missing", "missing"]);
});
test("LR-18 a failed message keeps what the phone read", () => {
  assert.deepEqual(states(V.captureRows(undefined, null, ["code", "nutrition"])), ["found", "missing", "missing", "missing", "found"]);
});
test("LR-18 the invented capture finds facts in steps and names only what is new", () => {
  const [first, second, third] = V.captureSteps.map(step => V.captureRows(step.food, step));
  assert.equal(V.captureNews(V.captureRows({}, { phone: [], phoneDone: false }), first), "Found: barcode");
  assert.equal(V.captureNews(first, second), "Found: nutrition table");
  assert.equal(V.captureNews(second, third), "Found: brand, pack size");
  assert.equal(third.find(row => row.row === "name").state, "looking");
  assert.equal(V.captureNews(third, third), "");
});
