"use strict";
// BK-29: the food log as a spreadsheet. All foods are invented.
const test = require("node:test"), assert = require("node:assert/strict"), D = require("./demo.js"), V = require("./views.js");
const state = { foodLog: [
  { id: 1, date: "2026-12-24", time: "13:05", meal: "Lunch", name: '=Dal, "tadka"', amount: 1, unit: "bowl", kcal: 210.5, p: 0, c: 27, f: 7, fiber: null, basis: "my_food", myFoodId: 3 },
  { id: 2, date: "2025-03-01", time: "09:00", meal: "Breakfast", name: "Masala chai", amount: 1, unit: "cup", kcal: 60, p: 2, c: 8, f: 2 }],
  drinks: [{ id: 5, date: "2026-12-24", time: "08:00", name: "Water", amount: 250 }, { id: 6, foodEntryId: 2, date: "2025-03-01", time: "09:00", name: "Masala chai", amount: 150 }] };
const today = "2026-12-25", rows = range => D.foodLogCsv(state, D.spreadsheetDays(range, today, state)).replace("\uFEFF", "").trimEnd().split("\r\n");

test("BK-29 the three ranges", () => {
  assert.deepEqual(D.spreadsheetDays("Last 30 days", today, state), ["2026-11-26", "2026-12-25"]);
  assert.deepEqual(D.spreadsheetDays("This year", today, state), ["2026-01-01", "2026-12-25"]);
  assert.deepEqual(D.spreadsheetDays("Everything", today, state), ["2025-03-01", "2026-12-24"]);
  assert.deepEqual(D.spreadsheetRanges.map(range => rows(range).length), [3, 3, 4]);
});

test("BK-29 oldest first, unknown empty and zero kept, formulas and quotes safe, one line for a food with its drink", () => {
  const [, chai, water, dal] = rows("Everything");
  assert.ok(chai.startsWith("2025-03-01,09:00,Breakfast,food,Masala chai,,1,cup,150,60,2,8,2,,"));
  assert.ok(water.startsWith("2026-12-24,08:00,,drink,Water,,,,250,,"));
  assert.ok(dal.startsWith(`2026-12-24,13:05,Lunch,food,"'=Dal, ""tadka""",,1,bowl,,210.5,0,27,7,,`));
});

test("BK-29 the sheet says it can't be imported back", () => {
  const text = JSON.stringify(V.overlay(V.seed(), { modal: { id: "spreadsheet", data: {}, draft: {} }, data: {}, photos: [] }));
  assert.match(text, /can't be imported back/);
  for (const range of D.spreadsheetRanges) assert.ok(text.includes(range));
});
