"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./demo.js");
test("LK-26 waits for a successful clipboard write", async () => {
  let resolve;
  const pending = new Promise(r => { resolve = r; });
  let completed = false;
  const result = V.clipboardWriteOutcome("sample", async text => {
    assert.equal(text,"sample");
    await pending;
  }).then(ok => { completed = true; return ok; });
  await Promise.resolve();
  assert.equal(completed,false);
  resolve();
  assert.equal(await result,true);
});
test("LK-26 denied, missing, or empty clipboard writes cannot confirm", async () => {
  assert.equal(await V.clipboardWriteOutcome("sample", async () => { throw Error("denied"); }),false);
  assert.equal(await V.clipboardWriteOutcome("sample", null),false);
  assert.equal(await V.clipboardWriteOutcome("", () => { assert.fail("empty write"); }),false);
});
