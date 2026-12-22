const test = require("node:test");
const assert = require("node:assert/strict");
const G = require("./calorie-goal.js");

const T = "2026-12-22";
const reading = [{ value: 72.4, date: "2026-12-18" }];
const none = { value: "", date: "" };

test("CG-23 a reading and a newer typed value show their sources", () => {
  const shown = G.bodyField("weight", undefined, none, reading, T);
  assert.equal(shown.text, "72.4");
  assert.deepEqual(shown.lines, ["From Health Connect, 18 Dec"]);
  assert.equal(shown.spoken, "Weight, kilograms, 72.4, from Health Connect, 18 December");
  const typed = G.bodyField("weight", undefined, { value: "75", date: "2026-12-20" }, [{ value: 72, date: "2025-12-10" }], T);
  assert.deepEqual(typed.lines, ["Entered by you, 20 Dec",
    "Health Connect has 72.0 kg from 10 Dec 2025. Your newer entry is used."]);
});

test("CG-24 untouched or retyped readings store nothing", () => {
  for (const draft of [undefined, "72.4", "72,4"]) assert.equal(G.bodySave("weight", draft, none, reading), undefined);
});

test("CG-25 clearing and retyping", () => {
  const typed = { value: "75", date: "2026-12-20" };
  assert.equal(G.bodySave("weight", "", typed, reading), "");
  assert.deepEqual(G.bodyField("weight", "", typed, reading, T).lines, ["Saving will use Health Connect: 72.4 kg, 18 Dec"]);
  assert.deepEqual(G.bodyField("weight", "", typed, [], T).lines, ["Saving will remove your entry"]);
  const hidden = { value: "75", date: "2026-12-10" };
  assert.equal(G.bodySave("weight", "75", hidden, reading), "75");
  assert.equal(G.bodySave("weight", "", hidden, reading), undefined);
  assert.equal(G.bodyField("weight", "", hidden, reading, T).restoresOnBlur, true);
});

test("CG-26 out of range readings ask for the value", () => {
  assert.deepEqual(G.bodyField("weight", undefined, none, [{ value: 400, date: "2026-12-18" }], T).lines,
    ["Health Connect's reading is outside 30 to 250 kg. Enter your weight."]);
});
