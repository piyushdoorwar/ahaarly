"use strict";
// Spec 37 UC-25..UC-33: the shared rules, checked on the preview.
const test = require("node:test"), assert = require("node:assert/strict");
const V = require("./views.js"), D = require("./demo.js");

test("UC-31 one reader for every amount, and whole numbers for targets", () => {
  for (const text of ["0,5", "0.5", "\u0966.\u096b", " 0.5 "]) assert.equal(D.amount(text), 0.5, text);
  for (const text of ["1,234.5", "-2", "1.2.3", "5 g"]) assert.ok(Number.isNaN(D.amount(text)), text);
  assert.equal(D.wholeNumber("\u0968\u0966\u0966\u0966"), 2000);
  assert.equal(D.wholeNumber("2000.5"), null);
  assert.equal(D.wholeNumber("10,000"), null);
  const reason = steps => V.profileBlockReason({ ...V.seed().profile, steps });
  assert.equal(reason("8000"), "");
  assert.match(reason("8000.5"), /whole-number step target/);
});

const flat = n => Array.isArray(n) ? n.flatMap(flat) : n && typeof n === "object" ? [n, ...flat(n.children)] : [];
const view = (page, mode, extra = {}) => ({ page, mode, data: {}, fields: {}, photos: [], composer: "", ...extra });
const words = n => flat(n).map(x => x.text || x.label || "").join(" | ");
test("UC-26 UC-27 credits: rows, the reason with Retry, or the remembered balance with its age", () => {
  const credits = mode => V.page(V.seed(), view("credits", mode));
  assert.ok(flat(credits("loading")).some(n => n.type === "loadingBlocks" && n.heights.length === 3));
  assert.match(words(credits("credits-unknown")), /Couldn't load credits\. Check your connection and retry\..*Retry/);
  assert.match(words(credits("offline")), /125 credits.*Last updated 14:05/);
  assert.match(words(credits("credits-none")), /0 credits.*Redeem voucher/);
});
test("UC-27 catalog search: rows, no match, failure and offline", () => {
  const search = (mode, asked) => V.overlay(V.seed(), view("foods", mode, { modal: { id: "discoverCatalog", data: {}, draft: { asked } } }));
  assert.ok(flat(search("loading", "oat")).some(n => n.type === "loadingBlocks"));
  assert.match(words(search("working", "oat")), /Oat upma mix/);
  assert.match(words(search("working", "zzz")), /No products match\. Try the brand name, or scan the barcode\./);
  assert.match(words(search("catalog-unavailable", "oat")), /Couldn't search the catalog\. Try again\..*Retry/);
  assert.match(words(search("offline", "oat")), /No connection\. Saved foods still work\./);
});

test("UC-29 no Yes, No or Submit button, and no failure that says failed or Something went wrong", () => {
  for (const file of ["views.js", "app.js", "demo.js", "billing.js"]) {
    const source = require("node:fs").readFileSync(require.resolve("./" + file), "utf8");
    assert.deepEqual(source.match(/button\("(Yes|No|Submit|Try again)"/g), null, file);
    assert.deepEqual(source.match(/"[^"\n]*(Something went wrong|\bfailed\.|[Cc]ould not |\bis invalid\b)[^"\n]*"/g), null, file);
  }
});

test("UC-32 a list row ends with its three-dot button, whose sheet is titled with the item", () => {
  const s = V.seed(), ui = view("foods", "working"), rows = flat(V.page(s, ui)).filter(n => n.type === "food");
  assert.ok(rows.length);
  for (const row of rows) {
    const sheet = V.overlay(s, { ...ui, modal: { id: row.options[1], data: row.options[2], draft: {} } });
    assert.deepEqual([sheet.kind, sheet.title, ...sheet.children.map(n => n.label)], ["sheet", row.label, "Edit", "Delete"]);
  }
  const log = flat(V.page(s, view("foodLog", "working"))).filter(n => n.type === "logEntry");
  assert.ok(log.length && log.every(n => n.menu));
});

test("QR-07 free text has a limit, and a counter for its last tenth", () => {
  assert.deepEqual(["Food name", "Drink name", "Unit", "Anything else", "Portion"].map(V.textLimit), [120, 80, 30, 300, 60]);
  assert.equal(V.limitCounter(3599, 4000), "");
  assert.equal(V.limitCounter(3600, 4000), "3,600 of 4,000");
});

test("UC-25 a dialog asks one question: forms, lists and item actions are sheets", () => {
  const source = require("node:fs").readFileSync(require.resolve("./views.js"), "utf8");
  assert.ok(!source.includes('"context"'), "no floating menu");
  const walk = n => Array.isArray(n) ? n.flatMap(walk) : n && typeof n === "object" ? [n, ...walk(n.children)] : [];
  const s = V.seed(), food = s.foods[0], entry = s.foodLog[0], drink = s.drinks[0];
  const ids = [...new Set([...source.slice(source.indexOf("function overlay(")).matchAll(/case "(\w+)": /g)].map(m => m[1]))];
  let seen = 0;
  for (const id of ids) for (const data of [{}, { id: food?.id }, { id: entry?.id }, { id: drink?.id }, { id: s.dayChat }]) {
    let shown;
    try { shown = V.overlay(s, { page: "day", data: {}, fields: {}, photos: [], modal: { id, data, draft: {} } }); } catch { continue; }
    if (!shown || shown.kind !== "alert") continue;
    seen++;
    const inputs = walk(shown.children).filter(n => n.type === "field");
    assert.ok(inputs.length <= 1, id + " holds " + inputs.map(n => n.label).join(", "));
  }
  assert.ok(seen > 20, "read " + seen + " dialogs");
  for (const [id, data] of [["editDrink", { id: drink?.id }], ["serving", { id: food.id }], ["chatOptions", { id: s.dayChat }], ["profileCountry", {}], ["foodEditor", { manual: true }]])
    assert.equal(V.overlay(s, { page: "day", data: {}, fields: {}, photos: [], modal: { id, data, draft: {} } }).kind, "sheet", id);
});
