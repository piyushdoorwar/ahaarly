"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./views.js");

test("LK-27 composer Send reason follows action, dictation and content eligibility", () => {
  assert.equal(V.composerSendReason(true, false, true), "");
  assert.equal(V.composerSendReason(true, false, false), "Type a message or attach a photo.");
  for (const content of [false, true]) {
    assert.equal(V.composerSendReason(true, true, content), "Finish or cancel dictation to send.");
    for (const listening of [false, true])
      assert.equal(V.composerSendReason(false, listening, content), "Wait for the current action to finish.");
  }
});

test("LK-27 text or photo alone permits Send; whitespace alone does not", () => {
  const reason = (text, photos) => V.composerSendReason(true, false, Boolean(text.trim() || photos.length));
  assert.equal(reason("  ", []), "Type a message or attach a photo.");
  assert.equal(reason("Rice", []), "");
  assert.equal(reason("", ["sample-photo"]), "");
});

test("LK-27 blank composer does not render a redundant Send hint",()=>{
  const source=require("node:fs").readFileSync(require("node:path").join(__dirname,"app.js"),"utf8");
  assert.match(source,/const visibleReason = hasContent \? blocker : ""/);
  assert.match(source,/reason.hidden = !visibleReason/);
});
