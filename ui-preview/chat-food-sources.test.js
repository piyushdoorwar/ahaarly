"use strict";
const test = require("node:test"), assert = require("node:assert/strict"), D = require("./demo.js"), V = require("./views.js");

const ask = (text, state = D.seed(), mode = "working") =>
  D.responseTo(text, [], state.chats.find(c => c.id === state.dayChat), state, undefined, mode);
const card = (s, message) => {
  const chat = s.chats.find(c => c.id === s.dayChat);
  chat.messages = [{ role: "assistant", date: V.today, ...message }];
  return mode => JSON.stringify(V.page(s, { page: "day", mode, data: {}, fields: {}, photos: [], composer: "" }));
};

test("LT-07 LT-09 a branded food takes the catalog's values and a saved one comes first", () => {
  const reply = ask("I had oat crunch cookies");
  const [food] = reply.proposal.foods;
  assert.equal(D.sourceBadge(food), "Ahaarly catalog v1");
  assert.equal(food.kcal, 138);
  assert.equal(food.capture.food.kcal, 460);
  assert.deepEqual(reply.steps, ["Checked the Ahaarly catalog"]);
  const s = D.seed();
  s.foods.push({ id: 7000, ...food.capture.food });
  assert.equal(D.sourceBadge(ask("I had oat crunch cookies", s).proposal.foods[0]), "My Foods");
});

test("LT-07 LT-10 a generic food makes no lookup and says it is from memory", () => {
  const reply = ask("I had 2 roti");
  assert.equal(reply.steps, undefined);
  assert.equal(D.sourceBadge(reply.proposal.foods[0]), "Estimated from memory");
});

test("LT-08 LT-20 close matches are asked about; a failed search is silent", () => {
  assert.equal(ask("I had a peak bar").choice.options.length, 2);
  const failed = ask("I had oat crunch cookies", D.seed(), "catalog-unavailable");
  assert.equal(D.sourceBadge(failed.proposal.foods[0]), "Estimated from memory");
  assert.ok(!failed.text.includes("unavailable"));
});

test("LT-12 LT-16 the card shows the query, is off offline, and Search or Not now decide the source", () => {
  const reply = ask("I had millet puffs");
  assert.equal(reply.proposal, undefined);
  const draw = card(D.seed(), reply);
  assert.ok(draw("working").includes("Search the web for Example Snacks millet puffs? This uses about 1 credit."));
  assert.ok(draw("working").includes('["searchWeb",0]'));
  assert.ok(draw("offline").includes("You are offline"));
  assert.ok(!draw("offline").includes('["searchWeb",0]'));
  const searched = D.webSearchReply(reply.webSearch, true).proposal.foods[0];
  assert.equal(D.sourceBadge(searched), "Web");
  assert.equal(searched.sourceUrl, "https://brand.example.com/millet-puffs");
  assert.equal(D.sourceBadge(D.webSearchReply(reply.webSearch, false).proposal.foods[0]), "Estimated from memory");
});

test("LT-12a a web food is shared only with a barcode, sharing on and the cited values", () => {
  const row = ask_web("I had millet puffs");
  const saved = D.capturedSave(row, [], {});
  assert.equal(saved.food.source, "web_search");
  assert.equal(saved.outcome.share, "queued");
  assert.equal(D.capturedSave(row, [], { shareCatalogProducts: false }).outcome.share, null);
  const changed = D.capturedSave({ ...row, p: row.p + 5 }, [], {});
  assert.equal(changed.food.source, "manual");
  assert.equal(changed.outcome.share, null);
  const none = ask_web("I had ragi wafers");
  assert.equal(D.capturedSave(none, [], {}).outcome.share, null);
  assert.equal(D.capturedSave(row, [], { savePackagedFoods: false }), null);
  const s = D.seed();
  assert.ok(card(s, { proposal: { foods: [none], drinks: [] } })("working").includes("Scan barcode"));
});
function ask_web(text) { return D.webSearchReply(ask(text).webSearch, true).proposal.foods[0]; }
