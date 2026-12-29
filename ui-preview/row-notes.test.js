"use strict";
// CF-17, CF-18: a second log and unlikely numbers are pointed out on the estimate, never blocked.
const test = require("node:test"), assert = require("node:assert/strict"), D = require("./demo.js"), V = require("./views.js");

test("CF-18 energy, macros and drinks at, below and above their limits", () => {
  const food = (kcal, p, c, f, name = "Poha") => D.unlikelyFood({ name, kcal, p, c, f });
  assert.equal(food(2500, 80, 330, 95), "");
  assert.equal(food(2900, 80, 400, 110), "2,900 kcal is a lot for one item. Check the amount.");
  assert.equal(food(265, 10, 20, 5), "");
  assert.equal(food(280, 10, 20, 5), "Calories don't match protein, carbs and fat. Check the values.");
  assert.equal(food(280, 0, 6, 0, "Red wine"), "");
  assert.equal(food(241, 0, 97, 0, "Sugar-free sweet"), "");
  assert.equal(food(280, "", 20, 5), "");
  assert.equal(D.unlikelyDrink(3000), "");
  assert.equal(D.unlikelyDrink(3500), "3,500 mL is a lot for one drink. Check the amount.");
});

test("CF-17 the same name on the same food day within two hours is pointed out", () => {
  const row = { name: "Idli", date: "2026-12-27", time: "12:05" }, was = (time, extra = {}) => [{ id: 1, name: "idli", date: "2026-12-27", time, amount: 1, unit: "bowl", ...extra }];
  assert.equal(D.repeatLine(row, was("13:05")), "You logged this at 13:05 (1 bowl).");
  assert.equal(D.repeatLine(row, was("14:05")), "You logged this at 14:05 (1 bowl).");
  assert.equal(D.repeatLine(row, was("14:06")), "");
  assert.equal(D.repeatLine(row, was("12:05", { date: "2026-12-26" })), "");
  assert.equal(D.repeatLine(row, was("12:05", { name: "Idli sambar" })), "");
});

test("CF-17 CF-18 the estimate card carries the notes; edits and copies carry no repeat line", () => {
  const state = V.seed(), chat = state.chats.find(c => c.id === state.dayChat);
  const food = { ...state.foodLog.find(f => f.date === state.date), id: undefined, kcal: 2900 };
  const rows = proposal => {
    chat.messages = [{ role: "assistant", proposal: { drinks: [], ...proposal } }];
    const found = [], walk = node => { if (!node || typeof node !== "object") return; if (Array.isArray(node)) return node.forEach(walk);
      if (node.type === "proposal") found.push(node); Object.values(node).forEach(walk); };
    walk(V.page(state, { page: "day", data: {}, dayLimits: {}, chatDrafts: {} }));
    return found;
  };
  const [row] = rows({ foods: [food] });
  assert.match(row.unlikely, /a lot for one item/);
  assert.match(row.repeat, /^You logged this at /);
  assert.ok(!rows({ foods: [food], copiedFrom: "2026-12-20" })[0].repeat);
  assert.ok(!rows({ foods: [{ ...food, before: food }] })[0].repeat);
});
