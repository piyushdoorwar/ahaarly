"use strict";
const test = require("node:test"), assert = require("node:assert/strict"), V = require("./views.js");
const nodes = n => n ? Array.isArray(n) ? n.flatMap(nodes) : [n, ...(n.children || []).flatMap(nodes)] : [];
const water = (extra = {}) => ({ id: 9100, name: "Water", amount: 250, date: V.today, time: "14:00", synced: true, ...extra });
function chatWith(drink, stored = drink) {
  const s = V.seed(), chat = s.chats.find(c => c.id === s.dayChat);
  chat.messages = V.drinkTurnMessages(drink, null, V.today, "14:00");
  if (stored) s.drinks.push(stored);
  return JSON.stringify(V.page(s, { page: "day", data: {}, fields: {}, photos: [], composer: "" }));
}

test("DH-46 my message is the volume and drink, with a time only when it is not now", () => {
  assert.equal(V.drinkTurnText(water(), null), "250 mL Water");
  assert.equal(V.drinkTurnText(water(), "14:00"), "250 mL Water at 14:00");
  assert.equal(V.drinkChosenTime(undefined, V.today, V.today, "15:07"), null);
  assert.equal(V.drinkChosenTime("15:07", V.today, V.today, "15:07"), null);
  assert.equal(V.drinkChosenTime("14:00", V.today, V.today, "15:07"), "14:00");
  assert.equal(V.drinkChosenTime("15:07", V.addDate(V.today, -1), V.today, "15:07"), "15:07");
  assert.equal(V.drinkChosenTime("15:06", V.today, V.today, "15:07", "15:06"), null);
});

test("DH-46 the reply has no text and only the Added to hydration card", () => {
  const [user, reply] = V.drinkTurnMessages(water(), null, V.today, "14:00");
  assert.equal(user.text, "250 mL Water");
  assert.equal(reply.text, "");
  const page = chatWith(water());
  assert.ok(page.includes("Added to hydration"));
  assert.ok(page.includes("Water · 250 mL"));
});

test("DH-46 a drink on another food day adds the date to the item line", () => {
  const date = V.addDate(V.today, -7);
  const line = V.hydrationOutcome(water({ date }), [], V.today, { chatDay: V.today }).item;
  assert.match(line, /^Water · 250 mL · [A-Z][a-z]{2} \d{1,2} [A-Z][a-z]{2}$/);
});

test("DH-48 the card shows the drink as it now is, updated or removed, with no new message", () => {
  assert.ok(chatWith(water(), water({ amount: 300 })).includes("Updated drink"));
  const removed = chatWith(water(), null);
  assert.ok(removed.includes("Removed from hydration"));
  assert.ok(!removed.includes("Added to hydration"));
});

test("DH-49 an older drink has no chat turn", () => {
  const s = V.seed();
  assert.ok(!s.chats.some(c => (c.messages || []).some(m => m.drinkTurn)));
});
