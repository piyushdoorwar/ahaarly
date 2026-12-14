"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./views.js");

test("DC-10 LK-27 camera feedback gates initialization and pending capture", () => {
  assert.deepEqual(V.cameraCaptureFeedback(false, false, ""), {label:"Capture photo", enabled:false, reason:"Starting camera…"});
  assert.deepEqual(V.cameraCaptureFeedback(true, false, ""), {label:"Capture photo", enabled:true, reason:""});
  assert.deepEqual(V.cameraCaptureFeedback(true, true, ""), {label:"Taking photo…", enabled:false, reason:""});
  assert.deepEqual(V.cameraCaptureFeedback(true, false, "Capture failed"), {label:"Retry capture", enabled:true, reason:"Capture failed"});
});

test("DC-10 LK-26 fixture sheet offers retry and preserves gallery fallback", () => {
  const state = V.seed();
  const sheet = camera => V.overlay(state, {modal:{id:"pickPhoto", data:{target:"composer", mode:"camera"}, camera}}).children;
  const capture = camera => sheet(camera).find(n => n.type === "cameraCaptureButton");
  assert.equal(capture({ready:false}).action, null);
  assert.equal(capture({ready:true, busy:true}).action, null);
  assert.equal(sheet({ready:true, busy:true}).find(n => n.label === "Choose photos").action, null);
  const failed = {ready:true, error:"Capture failed"};
  assert.deepEqual(capture(failed).action, ["captureSampleCamera"]);
  assert.equal(capture(failed).label, "Retry capture");
  assert.ok(sheet(failed).find(n => n.label === "Choose photos").action);
});
