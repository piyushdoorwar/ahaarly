"use strict";
// DH-54..58: Last 7 days shows a weekly calorie balance on the calories card. Fixtures are invented.
const test = require("node:test"), assert = require("node:assert/strict"), V = require("./views.js");

const nodes = n => n ? [n, ...(n.children || []).flatMap(nodes)] : [];
const week = (state, ui = {}) => V.page(state, { page: "dashboard", period: "Last 7 days", weekDate: V.today, data: {}, mode: "working",
  fields: {}, ...ui });
const column = tree => nodes(tree).find(n => n.className?.includes("week-balance"));
const day = i => V.addDate(V.today, i - 6);
// Six completed days of [eaten, target]; null eaten is not logged and null target records none from then on.
function state(days) {
  const s = V.seed();
  s.foodLog = days.flatMap(([eaten], i) => eaten == null ? [] : [{ id: 100 + i, name: "Sample", date: day(i), kcal: eaten }]);
  s.calorieHistory = Object.fromEntries(days.flatMap(([, target], i) => target === undefined ? [] : [[day(i), target]]));
  return s;
}
const shown = days => nodes(column(week(state(days)))).flatMap(n => n.value ? [n.value] : n.text ? [n.text] : []);

test("DH-54 DH-55 DH-56 W1, an over week and On track, each day with its own target", () => {
  assert.deepEqual(shown([[2100, 2400], [2600, 2400], [null, 2400], [1900, 2400], [null, 2400], [2300, 2400]]),
    ["Weekly balance", "700 under", "8,900 of 9,600 kcal", "4 of 6 days"]);
  assert.deepEqual(shown([[2800, 2400], [2800, 2400], [2400, 2400], [2400, 2400], [null, 2400], [null, 2400]]),
    ["Weekly balance", "800 over", "10,400 of 9,600 kcal", "4 of 6 days"]);
  assert.deepEqual(shown([[2100, 2000], [2100, 2240], [null, 2000], [null, 2000], [null, 2000], [null, 2000]]),
    ["Weekly balance", "On track", "4,200 of 4,240 kcal", "2 of 6 days"]);
  for (const [eaten, want] of [[9120, "On track"], [9119, "481 under"], [10080, "On track"], [10081, "481 over"]])
    assert.equal(V.weeklyBalance([{ eaten, target: 9600 }]).headline, want, String(eaten));
});

test("DH-54 only the calories card changes, and selecting a day leaves the balance", () => {
  const s = state([[2100, 2400], [2600, 2400], [null], [1900], [null], [2300]]);
  const all = nodes(week(s)).filter(n => n.text === "Daily average");
  assert.equal(all.length, 3);
  assert.deepEqual(column(week(s, { weekDate: day(0) })), column(week(s)));
});

test("DH-57 no data, and the daily average stays when no day has both", () => {
  const none = column(week(state(Array.from({ length: 6 }, () => [null, 2400]))));
  assert.equal(none.ariaLabel, "Weekly balance, no data on completed days");
  const noTarget = week(state([[2100], [null], [null], [null], [null], [null]]));
  assert.equal(column(noTarget), undefined);
  assert.equal(nodes(noTarget).filter(n => n.text === "Daily average").length, 4);
  // A day with food before the first recorded target is left out and listed as such.
  const mixed = state([[900], [1500, 2000], [null], [null], [null], [null]]);
  assert.equal(column(week(mixed)).ariaLabel, "Weekly balance, 500 kilocalories under, 1,500 of 2,000 kilocalories, 1 of 6 days");
  const values = nodes(week(mixed, { dailyValues: { kcal: true } })).filter(n => n.type === "link").map(n => n.detail);
  assert.ok(values.includes("900 kcal · No target recorded"), values.join(" | "));
});

test("DH-58 CG-07 DH-35b what the preview opens with shows all three", () => {
  const s = V.showcase(V.seed());
  assert.equal(column(week(s)).ariaLabel,
    "Weekly balance, 900 kilocalories under, 11,250 of 12,150 kilocalories, 5 of 6 days");
  assert.equal(new Set(Object.values(s.calorieHistory)).size > 1, true);
  const goal = V.automaticGoal(s, { mode: "working" });
  assert.deepEqual([goal.credit, goal.goal], [400, 2440]);
  const card = s.chats.find(c => c.id === s.dayChat).messages.at(-1).proposal;
  assert.deepEqual([card.foods[0].name, card.drinks[0].amount, card.drinks[0].foodIndex], ["Apple juice", 200, 0]);
});
