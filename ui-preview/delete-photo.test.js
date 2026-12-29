"use strict";
// DC-18, ST-28: a chat photo can be deleted, one at a time or together. All photos are drawn samples.
const test = require("node:test"), assert = require("node:assert/strict"), D = require("./demo.js"), V = require("./views.js");
const walk = n => Array.isArray(n) ? n.flatMap(walk) : n && typeof n === "object" ? [n, ...walk(n.children)] : [];
const today = "2026-12-29";
const state = () => ({ foodLog: [{ id: 1, name: "Idli" }], chats: [
  { id: 1, date: today, messages: [{ role: "user", text: "Lunch", photos: ["a", "b"] }, { role: "assistant", saved: { foods: [1] } }] },
  { id: 2, date: "2026-12-22", messages: [{ role: "user", photos: ["c"] }] }, { id: 3, date: "2026-12-21", messages: [{ role: "user", photos: ["d", "e"] }] }] });

test("ST-28 the row counts the photos, and each choice removes what it says", () => {
  assert.equal(D.keptPhotosLine(120, 48.2e6), "120 photos, 48 MB");
  assert.equal(D.keptPhotosLine(1), "1 photo, less than 1 MB");
  const s = state(), { all, old } = D.keptPhotos(s, today);
  assert.deepEqual([all.length, old.map(p => p.src)], [5, ["d", "e"]]);
  assert.equal(D.deletePhotos(old), 2);
  assert.equal(D.keptPhotos(s, today).all.length, 3);
  D.deletePhotos(D.keptPhotos(s, today).all);
  assert.equal(D.keptPhotosLine(D.keptPhotos(s, today).all.length), "No photos");
  assert.equal(s.chats[0].messages[0].text, "Lunch");
  assert.equal(s.foodLog.length, 1);
});

test("DC-18 the message says Photo deleted where the thumbnail was; the text and the entry stay", () => {
  const s = V.seed(), chat = s.chats.find(c => c.messages?.some(m => m.photos?.length)), message = chat.messages.find(m => m.photos?.length);
  s.dayChat = chat.id;
  const before = message.text, count = message.photos.length, page = () => walk(V.page(s, { page: "day", data: {}, dayLimits: {}, chatDrafts: {}, fields: {}, photos: [] }));
  const thumb = page().find(n => n.type === "photo" && n.thumb);
  const asked = V.overlay(s, { modal: { id: "photo", data: thumb.action[2], draft: {} }, zoom: 1, data: {}, photos: [] });
  assert.ok(walk(asked).some(n => n.label === "Delete photo"));
  D.deletePhotos([{ message, index: 0 }]);
  assert.equal(message.photos.length, count - 1);
  assert.equal(message.text, before);
  assert.ok(page().some(n => n.text === "Photo deleted"));
});
