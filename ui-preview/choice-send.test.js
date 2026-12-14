"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./views.js");

test("LK-27 SK-43 choice Send explains missing selection and pending action", () => {
  assert.equal(V.choiceSendReason(false, [], false), "Select an option to continue.");
  assert.equal(V.choiceSendReason(true, [], false), "Select at least one option.");
  for (const multi of [false, true]) {
    assert.equal(V.choiceSendReason(multi, ["a"], false), "");
    for (const picked of [[], ["a"]])
      assert.equal(V.choiceSendReason(multi, picked, true), "Wait for the current action to finish.");
  }
});

test("LK-27 SK-43 preview Send uses the reason gate in both chats and disappears after answer", () => {
  const choice = {question: "Which food?", multi: true, options: [{label: "Rice", value: "a"}]};
  const findSend = node => node.type === "choiceSend" ? node :
    node.children.map(findSend).find(Boolean);
  for (const editor of [false, true]) {
    const footer = (props, busy = false) => findSend(V.choiceCard({...choice, ...props}, 2, busy, editor));
    assert.equal(footer({}).action, null);
    assert.equal(footer({}).reason, "Select at least one option.");
    assert.equal(footer({picks: ["a"]}, true).action, null);
    assert.equal(footer({picks: ["a"]}, true).reason, "Wait for the current action to finish.");
    assert.deepEqual(footer({picks: ["a"]}).action, ["sendChoice", 2, editor]);
    assert.equal(footer({picks: ["a"]}).reason, "");
    assert.equal(footer({answer: ["a"]}), undefined);
    assert.equal(footer({answer: [], typed: true}), undefined);
  }
});
