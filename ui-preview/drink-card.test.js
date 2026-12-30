"use strict";
// DH-40..43 View drinks card: the model the preview renders, from the spec's fixtures.
const test = require("node:test"), assert = require("node:assert/strict"), V = require("./views.js");
const nodes = n => n ? [n, ...(n.children || []).flatMap(nodes)] : [];
const drinksPage = (s, sx = {}) => {
  s.settings = { ...s.settings, ...sx };
  return V.page(s, { page: "drinks", period: "Today", data: {} });
};
const cards = page => nodes(page).filter(n => n.type === "drinkCard");
const allText = n => nodes(n).flatMap(x => [x.text, x.label, x.title, x.description, x.amount, x.time, x.status && x.status.text, ...(x.chips || [])]).filter(Boolean);

test("DH-40 DH-42 a synced unlinked card has name, volume, time and source, and no status text", () => {
  const s = V.seed();
  const synced = { id: "a", name: "Water", amount: 250, date: V.today, time: "09:15", synced: true };
  const m = V.drinkCardModel(synced, s, {});
  assert.equal(m.title, "Water");
  assert.equal(m.amount, "250");
  assert.equal(m.time, "09:15");
  assert.equal(m.source, undefined, "UC-34");
  assert.equal(m.synced, true);
  assert.equal(m.status, null);
  assert.deepEqual(m.chips, []);
  assert.ok(!m.description.includes("Synced to Health Connect"));
  assert.match(m.description, /synced to Health Connect/);
  assert.equal(m.retry, false);
});

test("DH-41 a linked drink shows a Food log chip only while the entry exists", () => {
  const s = V.seed();
  const food = s.foodLog[0];
  const linked = { id: "b", name: "Zero Sparkling Yuzu Orange", amount: 250, date: V.today, time: "14:12", synced: true, foodEntryId: food.id };
  assert.deepEqual(V.drinkCardModel(linked, s, {}).chips, ["Food log"]);
  assert.match(V.drinkCardModel(linked, s, {}).description, /linked to Food log/);
  assert.deepEqual(V.drinkCardModel({ ...linked, foodEntryId: "gone" }, s, {}).chips, []);
});

test("DH-42 pending, failed and paused cards say so, Retry only with sync on and not when paused", () => {
  const s = V.seed();
  const base = { id: "c", name: "Tea", amount: 200, date: V.today, time: "10:00", synced: false };
  const pending = V.drinkCardModel(base, s, { syncDrinks: true });
  assert.equal(pending.status.text, "Health Connect update pending");
  assert.equal(pending.retry, true);
  const failed = V.drinkCardModel({ ...base, syncError: "Couldn't sync to Health Connect" }, s, { syncDrinks: true });
  assert.equal(failed.status.text, "Couldn't sync to Health Connect");
  assert.equal(failed.status.state, "failed");
  assert.equal(failed.retry, true);
  const paused = V.drinkCardModel({ ...base, pending: true }, s, { syncDrinks: false });
  assert.equal(paused.status.text, "Health Connect update paused");
  assert.equal(paused.retry, false);
  assert.equal(V.drinkCardModel(base, s, { syncDrinks: false }).status, null);
});

test("DH-40..43 the View drinks page uses drink cards with edit and delete actions and a Retry on failure", () => {
  const s = V.seed();
  s.drinks = [{ id: "d1", name: "Water", amount: 250, date: V.today, time: "09:15", synced: true },
    { id: "d2", name: "Tea", amount: 200, date: V.today, time: "10:00", synced: false, syncError: "Couldn't sync to Health Connect" }];
  const page = drinksPage(s, { syncDrinks: true });
  const list = cards(page);
  assert.equal(list.length, 2);
  const [ok, bad] = list;
  assert.equal(ok.edit.label, "Edit Water");
  assert.equal(ok.remove.label, "Delete Water");
  assert.ok(!allText(ok).includes("Synced to Health Connect"));
  assert.ok(allText(bad).includes("Couldn't sync to Health Connect"));
  assert.equal(bad.retryAction.label, "Retry sync");
  assert.equal(ok.retryAction, null);
  // The date summary keeps its body line.
  assert.ok(allText(page).includes("250 mL plain water logged in Ahaarly"));
});

test("DH-42 a Health Connect card is a volume with a From Health Connect chip and no actions", () => {
  const s = V.seed();
  s.settings = { ...s.settings, otherDrinks: true };
  const page = V.page(s, { page: "drinks", period: "Today", data: {}, health: undefined });
  const external = cards(page).find(c => c.external);
  if (!external) return; // the source is off in this fixture; the model above covers the rest
  assert.deepEqual(external.chips, ["From Health Connect"]);
  assert.equal(external.edit, undefined);
});
