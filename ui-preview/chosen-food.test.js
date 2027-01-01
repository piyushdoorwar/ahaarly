"use strict";
// CF-20..CF-26: a saved food goes from Select food to its own card, which has the only Save.
const test = require("node:test");
const assert = require("node:assert/strict");
const { spawn } = require("node:child_process");
const path = require("node:path");
const V = require("./views.js");
let chromium;
for (const name of ["../backend/tests/e2e/node_modules/playwright", "playwright", "/opt/node22/lib/node_modules/playwright"]) {
  try { ({ chromium } = require(name)); break; } catch { /* try the next */ }
}
const walk = n => Array.isArray(n) ? n.flatMap(walk) : n && typeof n === "object" ? [n, ...walk(n.children), ...walk(n.content)] : [];
const dal = { id: "dal", name: "Invented dal", amount: 1, unit: "cup", equivalent: 85, equivalentUnit: "g", kcal: 162.75, p: 9, c: 20, f: 0, sodium: 310 };
const milk = { id: "milk", name: "Invented milk", amount: 250, unit: "ml", kcal: 150, p: 8, c: 12, f: 8, countsInHydration: true };
const chosen = (food = dal, { log = [], date = V.today, clock = "13:05", library = [food] } = {}) =>
  V.chosenFoodChatTurn(V.chosenFoodRow(food, log, date, clock, 901), date, clock, library)[1].proposal;
const cardNodes = (proposal, change, ui = {}) => {
  const s = V.seed(), chat = s.chats.find(c => c.id === s.dayChat);
  s.foods = [dal, milk]; s.foodLog = [];
  chat.messages = [{ role: "user", text: proposal.foods[0].name }, { role: "assistant", text: "From My Foods", proposal }];
  change?.(s, chat);
  return walk(V.page(s, { page: "day", data: {}, fields: {}, ...ui }).children);
};
const saveNode = nodes => nodes.find(n => n.type === "chosenSave");

test("CF-20 only a Select food card has its own Save, an older one included", () => {
  assert.equal(saveNode(cardNodes(chosen())).message, 1);
  assert.ok(!JSON.stringify(cardNodes(chosen())).includes("Review and save"));
  assert.ok(saveNode(cardNodes(chosen(), (_, chat) => { chat.messages[1].text = "From My Foods. Review before saving."; })));
  for (const text of ["Here is your lunch.", "Entered by you", "From your meal plan", "Read from label", "Scanned Invented dal. Review this item before saving."]) {
    const nodes = cardNodes(chosen(), (_, chat) => { chat.messages[1].text = text; });
    assert.ok(!saveNode(nodes) && nodes.some(n => n.label === "Review and save"), text);
  }
  assert.ok(!saveNode(cardNodes({ ...chosen(), copiedFrom: V.today })), "Log again");
});

test("CF-21 the card opens at the last amount with the food's values of now", () => {
  const log = [{ myFoodId: "dal", amount: 3, unit: "cup", date: "2026-01-02", time: "09:00" },
    { myFoodId: "dal", amount: 170, unit: "g", date: V.today, time: "08:00", kcal: 1 }, { myFoodId: "milk", amount: 9, unit: "ml", date: V.today, time: "12:00" }];
  const food = chosen(dal, { log }).foods[0];
  assert.deepEqual([food.amount, food.unit, food.kcal, food.sodium], [170, "g", 325.5, 620]);
  const first = chosen(dal, { log: [{ myFoodId: "dal", amount: 1, unit: "ladle", date: V.today, time: "08:00" }] }).foods[0];
  assert.deepEqual([first.amount, first.unit, first.kcal], [1, "cup", 162.75]);
});

test("CF-22 chips never compound; every nutrient and the linked drink follow", () => {
  let card = chosen();
  card = V.setChosenScale(V.setChosenScale(card, 2), 0.5);
  assert.deepEqual([card.foods[0].amount, card.foods[0].kcal, card.foods[0].f, card.foods[0].sodium], [0.5, 81.375, 0, 155]);
  assert.equal(V.setChosenScale(card, 1).foods[0].kcal, 162.75);
  let drink = V.setChosenScale(chosen(milk), 2);
  assert.equal(drink.drinks[0].amount, 500);
  drink = V.setChosenScale({ ...drink, drinks: [{ ...drink.drinks[0], amount: 400 }] }, 0.5);
  assert.equal(drink.drinks[0].amount, 100, "a volume I set scales too");
  const off = V.setChosenScale(V.setProposalFluid(chosen(milk), 0, false, milk), 2);
  assert.equal(V.setProposalFluid(off, 0, true, milk).drinks[0].amount, 500, "switched off at 1x, on again at 2x");
});

test("CF-22 the chip is part of the stored card and read as an amount", () => {
  const stored = JSON.parse(JSON.stringify(V.setChosenScale(chosen(), 2)));
  const chips = cardNodes(stored).filter(n => n.type === "chip" && /^Amount, /.test(n.accessibleLabel || ""));
  assert.deepEqual(chips.map(c => [c.label, c.selected]), [["0.5×", false], ["0.75×", false], ["1×", false], ["1.5×", false], ["2×", true]]);
  assert.equal(chips[4].accessibleLabel, "Amount, 2 times");
  assert.equal(V.setChosenScale(stored, 0.5).foods[0].amount, 0.5);
});

// The row editor's Apply: the values follow the amount as the editor shows them.
const applied = (card, change, saved, typed = []) => {
  const old = card.foods[0], next = { ...old, ...change };
  return V.applyChosenEdit(card, { ...old, ...V.chosenValues(old, saved, card.oneX?.typed, next.amount, next.unit), ...change }, saved, typed);
};
const chosenAmountOf = card => [card.foods[0].amount, card.foods[0].unit, card.foods[0].kcal, V.chosenScale(card)];

test("CF-22 a meal, date, time or name edit at 2x stays 2x, and 1x is still the opening amount", () => {
  let card = applied(V.setChosenScale(chosen(milk), 2), { meal: "Dinner", time: "19:00", name: "Invented hot milk" }, milk);
  assert.deepEqual(chosenAmountOf(card), [500, "ml", 300, 2]);
  assert.equal(card.drinks[0].amount, 500);
  card = V.setChosenScale(JSON.parse(JSON.stringify(card)), 1);
  assert.deepEqual([...chosenAmountOf(card), card.foods[0].meal, card.drinks[0].amount], [250, "ml", 150, 1, "Dinner", 250]);
});

test("CF-22 a typed amount or unit selects its chip or none, and a chip returns to the opening unit", () => {
  let card = applied(chosen(), { amount: 3 }, dal);
  assert.deepEqual(chosenAmountOf(card), [3, "cup", 488.25, null]);
  assert.deepEqual(chosenAmountOf(V.setChosenScale(card, 2)), [2, "cup", 325.5, 2]);
  card = applied(card, { amount: 0.5 }, dal);
  assert.equal(V.chosenScale(card), 0.5);
  card = applied(card, { amount: 100, unit: "g" }, dal);
  assert.equal(V.chosenScale(card), null);
  assert.deepEqual(chosenAmountOf(V.setChosenScale(card, 1)), [1, "cup", 162.75, 1]);
  assert.equal(V.chosenScale(applied(card, { amount: 170 }, dal)), 2, "170 g of 1 cup = 85 g");
  const gone = applied(chosen(milk), { amount: 2, unit: "glass" }, undefined);
  assert.equal(V.chosenScale(gone), null);
  const back = V.setChosenScale(gone, 1);
  assert.deepEqual([...chosenAmountOf(back), back.drinks[0].amount], [250, "ml", 150, 1, 250]);
});

test("CF-22 CF-03 a nutrient I typed keeps my figure at the current amount and scales with later chips", () => {
  const card = applied(V.setChosenScale(chosen(milk), 2), { kcal: 400 }, milk, ["kcal"]);
  assert.deepEqual(chosenAmountOf(card), [500, "ml", 400, 2]);
  const half = V.setChosenScale(card, 0.5);
  assert.deepEqual([half.foods[0].kcal, half.foods[0].p], [100, 4]);
  const later = V.chosenValues(card.foods[0], milk, card.oneX.typed, 1000, "ml");
  assert.deepEqual([later.kcal, later.p], [800, 32]);
});

test("CF-24 the hydration line leaves out a volume that the food's line already says", () => {
  const label = card => cardNodes(card).find(n => n.type === "switch" && /^Counts in hydration/.test(n.label));
  const twice = V.setChosenScale(chosen(milk), 2), line = label(twice);
  assert.equal(line.label, "Counts in hydration");
  assert.equal(line.accessibleLabel, "Count in hydration, 500 millilitres, on");
  assert.equal(line.edit.label, "Edit Invented milk volume");
  assert.equal(label({ ...twice, drinks: [{ ...twice.drinks[0], amount: 400 }] }).label, "Counts in hydration: 400 mL");
  const cup = { ...twice, foods: [{ ...twice.foods[0], amount: 1, unit: "cup" }] };
  assert.equal(label(cup).label, "Counts in hydration: 500 mL");
  const off = label(V.setProposalFluid(twice, 0, false, milk));
  assert.deepEqual([off.label, off.accessibleLabel], ["Counts in hydration", "Count in hydration, 500 millilitres, off"]);
});

test("CF-23 170 g of 1 cup = 85 g is two cups; an unknown unit blocks; a deleted food scales by amount", () => {
  const source = chosen().foods[0];
  assert.equal(V.chosenValues(source, dal, [], 170, "g").kcal, 325.5);
  assert.equal(V.chosenUnitReason(source, dal, 1, "ladle"), "Use the saved unit or its known weight or volume.");
  assert.equal(V.chosenUnitReason(source, dal, 170, "g"), "");
  assert.equal(V.chosenUnitReason(source, undefined, 1, "ladle"), "");
  assert.equal(V.chosenValues(source, undefined, [], 2, "cup").kcal, 325.5);
});

test("CF-24 the card carries the allergen lines, the full hydration line, the notes and the range limit", () => {
  const nodes = cardNodes(chosen(milk), s => { s.profile.allergies = ["milk"]; });
  assert.ok(nodes.some(n => n.type === "allergenLine" && n.warning));
  assert.ok(!nodes.some(n => /item may have/.test(n.text || "")), "no summary of one item");
  const line = nodes.find(n => n.type === "switch" && n.label === "Counts in hydration");
  assert.equal(line.edit.label, "Edit Invented milk volume");
  assert.ok(!nodes.some(n => n.type === "chip" && /^Hydration/.test(n.label)));
  const notSet = { ...milk, countsInHydration: null };
  const on = V.setProposalFluid(chosen(notSet), 0, true, notSet);
  assert.ok(cardNodes(on, s => { s.foods = [notSet]; }).some(n => n.label === "Remember for this food"));
  const dish = cardNodes(chosen(), s => { s.profile.allergies = ["fish"]; });
  assert.ok(dish.some(n => /checked for allergies by name only/.test(n.text || "")));
  const repeat = cardNodes(chosen(), s => { s.foodLog = [{ id: 1, name: "Invented dal", date: V.today, time: "13:00" }]; });
  assert.equal(repeat.find(n => n.type === "proposal").repeat, "Already logged at 13:00.");
  const wrong = chosen(); wrong.foods[0].kcal = 1e9;
  assert.match(saveNode(cardNodes(wrong)).issue, /outside Health Connect's range$/);
});

test("CF-22 the amount is on the food's own line only", () => {
  const text = cardNodes(V.setChosenScale(chosen(), 2)).filter(n => typeof n.text === "string").map(n => n.text).join("|");
  assert.ok(!/2 cup/.test(text));
});

test("CF-25 a food that needs review keeps the picker open with its reason and adds no turn", () => {
  const s = V.seed(); s.foods = [{ ...dal, kcal: undefined }];
  assert.equal(V.canChooseFood(s.foods[0]), false);
  assert.equal(V.chosenFoodRow(s.foods[0], [], V.today, "13:00", 1), null);
  const open = draft => JSON.stringify(V.overlay(s, { page: "day", fields: {}, modal: { id: "pickFood", data: {}, draft } }));
  assert.ok(!open({}).includes("Complete this food"));
  assert.ok(open({ incomplete: ":dal" }).includes("Complete this food's required details in My Foods."));
});

test("CF-26 each boundary minute gives the meal of its band, and an earlier day stays Other at 12:00", () => {
  const meals = { "04:00": "Breakfast", "10:59": "Breakfast", "11:00": "Lunch", "14:59": "Lunch", "15:00": "Snack", "17:59": "Snack",
    "18:00": "Dinner", "23:59": "Dinner", "00:00": "Dinner", "02:00": "Dinner", "03:59": "Dinner" };
  for (const [clock, meal] of Object.entries(meals)) assert.equal(chosen(dal, { clock }).foods[0].meal, meal, clock);
  const earlier = chosen(dal, { date: "2026-01-02", clock: "08:00" }).foods[0];
  assert.deepEqual([earlier.meal, earlier.time], ["Other", "12:00"]);
});

const KEY = "ahaarly-figma-preview-v1";
const options = { skip: !chromium && "Playwright not installed", timeout: 90000 };
async function openChat(t) {
  const server = spawn("python3", ["-u", path.join(__dirname, "serve.py"), "--port", "0"], { stdio: ["ignore", "pipe", "ignore"] });
  t.after(() => server.kill());
  const url = await new Promise((resolve, reject) => {
    server.stdout.on("data", d => { const m = String(d).match(/http:\/\/127\.0\.0\.1:\d+/); if (m) resolve(`${m[0]}/`); });
    server.on("exit", () => reject(new Error("preview server did not start")));
  });
  const browser = await chromium.launch({ headless: true });
  t.after(() => browser.close());
  const page = await (await browser.newContext({ viewport: { width: 1280, height: 1000 }, reducedMotion: "reduce" })).newPage();
  await page.goto(url);
  await page.evaluate(([key, foods]) => {
    const d = Ahaarly.seed(); d.signed = true; d.settings.key = true; d.foods = foods; d.foodLog = [];
    d.chats.find(c => c.id === d.dayChat).messages = [];
    localStorage.setItem(key, JSON.stringify(d));
  }, [KEY, [dal, milk, { ...dal, id: "gap", name: "Invented gap", kcal: undefined }]]);
  await page.reload();
  page.setDefaultTimeout(8000);
  const app = page.locator("#app"), stored = () => page.evaluate(key => JSON.parse(localStorage.getItem(key)), KEY);
  return { page, app, stored };
}
async function pick(app, name) {
  await app.getByRole("button", { name: "Add attachment" }).click();
  await app.getByRole("button", { name: "Select food" }).click();
  await app.locator(".dialog .saved-food", { hasText: name }).first().click();
}

test("CF-24b the card has no bookmark, and Discard speaks of a food", () => {
  assert.equal(cardNodes(chosen()).find(n => n.type === "proposal").save, false);
  const text = card => cardNodes(card).map(n => n.text).filter(Boolean);
  assert.ok(text({ ...chosen(), discardPending: true }).includes("Food discarded"));
  const estimate = cardNodes({ ...chosen(), discardPending: true }, (_, chat) => { chat.messages[1].text = "Here is your lunch."; });
  assert.ok(estimate.some(n => n.text === "Estimate discarded"));
});

test("CF-24b figures left with scaling off belong to the new amount, and later chips scale from them", () => {
  const card = chosen(), next = V.applyChosenEdit(card, { ...card.foods[0], amount: 2 }, dal, ["kcal", "p", "c", "f", "sodium"]);
  assert.deepEqual(chosenAmountOf(next), [2, "cup", 162.75, 2]);
  assert.deepEqual(chosenAmountOf(V.setChosenScale(next, 1)), [1, "cup", 81.375, 1]);
});

test("DC-03 the same page reads the date again after midnight and the default chat's at 04:00", () => {
  const start = new Date(), later = (days, hour) => new Date(start.getFullYear(), start.getMonth(), start.getDate() + days, hour, 0);
  const date = V.today;
  try {
    V.refreshDay(later(1, 3));
    assert.deepEqual([V.today, V.chatDay], [V.addDate(date, 1), date]);
    assert.ok(V.refreshDay(later(1, 4)));
    assert.equal(V.chatDay, V.today);
    assert.equal(V.refreshDay(later(1, 5)), false);
  } finally { V.refreshDay(start); }
});

test("CF-20 four taps from + to saved, and nothing is logged before Save", options, async t => {
  const { app, stored } = await openChat(t);
  await pick(app, "Invented dal");
  const save = app.getByRole("button", { name: "Save", exact: true });
  await save.waitFor();
  assert.equal(await app.locator(".dialog").count(), 0);
  assert.equal((await stored()).foodLog.length, 0);
  await save.click();
  await assert.doesNotReject(app.getByText("Added to Food log").or(app.locator(".receipt")).first().waitFor());
  assert.equal((await stored()).foodLog.length, 1);
});

test("CF-22 CF-24 the chip survives a reload, a double tap writes once and a failure keeps the card with Retry", options, async t => {
  const { page, app, stored } = await openChat(t);
  await pick(app, "Invented milk");
  await app.getByRole("button", { name: "Amount, 2 times" }).click();
  await page.reload();
  assert.equal(await app.getByRole("button", { name: "Amount, 2 times" }).getAttribute("aria-pressed"), "true");
  await app.getByRole("switch", { name: "Count in hydration, 500 millilitres, on" }).waitFor();
  await app.getByText("Counts in hydration", { exact: true }).waitFor();
  for (const chip of await app.locator(".chosen-review .chip").all()) {
    const box = await chip.boundingBox();
    assert.ok(box.width >= 47.5 && box.height >= 47.5);
  }
  await page.locator("select").filter({ has: page.locator('option[value="review-save-failure"]') }).selectOption("review-save-failure");
  await app.getByRole("button", { name: "Save", exact: true }).click();
  await app.getByRole("button", { name: "Retry" }).waitFor();
  assert.equal((await stored()).foodLog.length, 0);
  await page.locator("select").filter({ has: page.locator('option[value="review-save-failure"]') }).selectOption({ index: 0 });
  await app.getByRole("button", { name: /^(Retry|Save)$/ }).evaluate(b => { b.click(); b.click(); });
  await page.waitForFunction(key => JSON.parse(localStorage.getItem(key)).foodLog.length > 0, KEY);
  await page.waitForTimeout(900);
  const s = await stored();
  assert.deepEqual([s.foodLog.length, s.foodLog[0].amount, s.drinks.filter(d => d.foodEntryId === s.foodLog[0].id).map(d => d.amount)], [1, 500, [500]]);
});

test("CF-23 170 g gives two cups in the row editor, and an unknown unit blocks Apply", options, async t => {
  const { app, stored } = await openChat(t);
  await pick(app, "Invented dal");
  await app.getByRole("button", { name: "Edit Invented dal" }).click();
  await app.locator('.dialog input[name="unit"]').fill("ladle");
  await app.getByText("Use the saved unit or its known weight or volume.").waitFor();
  assert.ok(await app.getByRole("button", { name: "Apply" }).isDisabled());
  await app.locator('.dialog input[name="amount"]').fill("170");
  await app.locator('.dialog input[name="unit"]').fill("g");
  await app.getByRole("button", { name: "Apply" }).click();
  await app.locator(".dialog").waitFor({ state: "detached" });
  const s = await stored(), food = s.chats.find(c => c.id === s.dayChat).messages.at(-1).proposal.foods[0];
  assert.deepEqual([food.amount, food.unit, food.kcal], [170, "g", 325.5]);
  assert.equal(await app.getByRole("button", { name: "Amount, 2 times" }).getAttribute("aria-pressed"), "true");
});

test("CF-25 in the picker the reason shows under the food and no turn is added", options, async t => {
  const { app, stored } = await openChat(t);
  await pick(app, "Invented gap");
  await app.locator(".dialog").getByText("Complete this food's required details in My Foods.").waitFor();
  const s = await stored();
  assert.equal(s.chats.find(c => c.id === s.dayChat).messages.length, 0);
});

const HYDRATION_NOTE = "Not counted in hydration: no amount given";
test("CF-24b DH-36 on an estimate's card and its review sheet Off keeps the switch, also after a reload", options, async t => {
  const { page, app } = await openChat(t);
  await app.getByRole("textbox", { name: "Message Ahaarly" }).fill("250 ml Invented milk");
  await app.getByRole("button", { name: "Send", exact: true }).click();
  await app.getByRole("button", { name: "Count in hydration, 250 millilitres, on" }).click();
  const off = app.getByRole("button", { name: "Count in hydration, 250 millilitres, off" });
  await off.waitFor();
  await page.reload();
  await off.waitFor();
  await app.getByRole("button", { name: "Review and save" }).click();
  const sheet = app.locator(".dialog");
  await sheet.getByText("Counts in hydration: 250 mL").waitFor();
  assert.equal(await app.getByText(HYDRATION_NOTE).count(), 0);
  await sheet.getByRole("switch").click();
  assert.equal(await sheet.getByRole("switch").getAttribute("aria-checked"), "true");
  await sheet.getByRole("switch").click();
  await sheet.getByRole("button", { name: "Save", exact: true }).click();
  await page.waitForFunction(key => JSON.parse(localStorage.getItem(key)).foodLog.length > 0, KEY);
  assert.equal((await page.evaluate(key => JSON.parse(localStorage.getItem(key)).drinks.filter(d => d.foodEntryId), KEY)).length, 0);
});

test("CF-24b Off follows the chips and survives a reload on the Select food card", options, async t => {
  const { page, app, stored } = await openChat(t);
  await pick(app, "Invented milk");
  await app.getByRole("switch").click();
  await app.getByRole("button", { name: "Amount, 2 times" }).click();
  await page.reload();
  await app.getByRole("switch", { name: "Count in hydration, 500 millilitres, off" }).click();
  await app.getByRole("switch", { name: "Count in hydration, 500 millilitres, on" }).waitFor();
  const s = await stored();
  assert.equal(s.chats.find(c => c.id === s.dayChat).messages.at(-1).proposal.drinks[0].amount, 500);
});

test("CF-24b the row editor shows the card's 1x and chip, and a chip there goes back to the opening unit", options, async t => {
  const { app } = await openChat(t);
  await pick(app, "Invented dal");
  await app.getByRole("button", { name: "Amount, 2 times" }).click();
  await app.getByRole("button", { name: "Edit Invented dal" }).click();
  const sheet = app.locator(".dialog"), chosenChip = async () => (await sheet.locator('.item-amount [aria-pressed="true"]').allInnerTexts()).map(x => x.trim());
  assert.deepEqual(await chosenChip(), ["2\u00d7"]);
  await sheet.locator('input[name="amount"]').fill("100");
  await sheet.locator('input[name="unit"]').fill("g");
  assert.deepEqual(await chosenChip(), []);
  await sheet.locator(".item-amount").getByRole("button", { name: "1\u00d7", exact: true }).click();
  assert.deepEqual([await sheet.locator('input[name="amount"]').inputValue(), await sheet.locator('input[name="unit"]').inputValue()], ["1", "cup"]);
  await sheet.getByRole("button", { name: "Apply" }).click();
  await app.locator('[aria-label="Amount, 1 time"][aria-pressed="true"]').waitFor();
});
