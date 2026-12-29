"use strict";
const test = require("node:test"), assert = require("node:assert/strict");
const V = require("./views.js");
const walk = n => Array.isArray(n) ? n.flatMap(walk) : n && typeof n === "object" ? [n, ...walk(n.children)] : [];
const seeded = () => { const s = V.seed(); const chat = s.chats.find(c => c.id === s.dayChat);
  chat.messages = [{ role: "user", text: "2 rotis", date: V.today, time: "13:00", unanswered: true, failure: "offline" },
    { role: "user", text: "Tea", date: V.today, time: "13:01" }, { role: "assistant", text: "Noted.", date: V.today, time: "13:01" }];
  return s; };
const ui = extra => ({ page: "day", data: {}, fields: {}, photos: [], composer: "", ...extra });
const sheet = (index, extra = {}) => walk(V.overlay(seeded(), ui({ ...extra, modal: { id: "messageActions", data: { index }, draft: {} } })));

test("FU-07 Edit and send again follows Copy and Share, on my own messages only", () => {
  assert.deepEqual(sheet(1).filter(n => n.sheet).map(n => n.label), ["Copy", "Share", "Edit and send again"]);
  assert.deepEqual(sheet(2).filter(n => n.sheet).map(n => n.label), ["Copy", "Share"]);
  assert.equal(sheet(1, { busy: true }).find(n => n.label === "Edit and send again").action, null);
});
test("FU-07 a draft is replaced only after the question", () => {
  const dialog = V.overlay(seeded(), ui({ composer: "Coffee", modal: { id: "replaceDraft", data: { index: 1 }, draft: {} } }));
  assert.equal(dialog.title, "Replace your draft?");
  assert.deepEqual(walk(dialog).filter(n => n.type === "button").map(n => [n.label, n.action[0]]), [["Keep draft", "close"], ["Replace", "editMessage"]]);
});
test("FR-07 a failed message has Edit beside Retry and Discard, off while a reply runs", () => {
  const s = seeded(), chat = s.chats.find(c => c.id === s.dayChat);
  const actions = extra => walk(V.page(s, ui(extra)).children).filter(n => ["Retry", "Edit", "Discard"].includes(n.label));
  assert.deepEqual(actions().map(n => n.label), ["Retry", "Edit", "Discard"]);
  assert.ok(actions({ busy: { scope: chat, message: chat.messages[1] } }).every(n => !n.action));
});
