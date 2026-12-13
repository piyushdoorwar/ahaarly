const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./demo.js");
test("CS-01 follow survives late result growth, pauses on history navigation and resumes at end", () => {
  assert.equal(V.chatFollowAfterScroll(true,false,false),true);
  assert.equal(V.chatFollowAfterScroll(true,true,false),false);
  assert.equal(V.chatFollowAfterScroll(false,false,false),false);
  assert.equal(V.chatFollowAfterScroll(false,false,true),true);
  assert.equal(V.chatFollowAfterScroll(true,true,true),false);
});
