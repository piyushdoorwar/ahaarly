"use strict";
// CF-15, CF-16: the meal of a whole card and the amount chips. Runs in a browser, so it is skipped where none is installed.
const test = require("node:test");
const assert = require("node:assert/strict");
const { spawn } = require("node:child_process");
const path = require("node:path");
let chromium;
for (const name of ["../backend/tests/e2e/node_modules/playwright", "playwright", "/opt/node22/lib/node_modules/playwright"]) {
  try { ({ chromium } = require(name)); break; } catch { /* try the next */ }
}
const KEY = "ahaarly-figma-preview-v1";
const options = { skip: !chromium && "Playwright not installed", timeout: 60000 };

async function open(t) {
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
  await page.evaluate(key => {
    const d = Ahaarly.seed(); d.signed = true; d.settings.key = true;
    localStorage.setItem(key, JSON.stringify(d));
  }, KEY);
  await page.reload();
  page.setDefaultTimeout(6000);
  const app = page.locator("#app");
  return { page, app };
}
const seedCard = page => page.evaluate(key => {
  const d = JSON.parse(localStorage.getItem(key)), chat = d.chats.find(c => c.id === d.dayChat);
  const item = (id, name, kcal) => ({ id, name, amount: 1, unit: "bowl", kcal, p: 4.5, c: 20, f: 0, fiber: 2, meal: "Snack", date: Ahaarly.today, time: "13:05" });
  chat.messages = [{ role: "user", text: "Lunch" }, { role: "assistant", text: "Here is the estimate.",
    proposal: { foods: [item(901, "Invented dal", 162.75), item(902, "Invented rice", 200)], drinks: [] } }];
  localStorage.setItem(key, JSON.stringify(d));
}, KEY).then(() => page.reload());
const card = page => page.evaluate(key => {
  const d = JSON.parse(localStorage.getItem(key));
  return d.chats.find(c => c.id === d.dayChat).messages[1].proposal.foods;
}, KEY);

test("CF-15 one tap changes the meal of every new row and nothing else", options, async t => {
  const { page, app } = await open(t);
  await seedCard(page);
  const before = await card(page);
  await app.getByRole("button", { name: "Meal: Snack. Change for all items" }).click();
  assert.deepEqual((await app.getByRole("dialog").locator(".sheet-action").allInnerTexts()).map(text => text.trim()),
    ["Breakfast", "Lunch", "Snack", "Dinner"]);
  await app.getByRole("dialog").getByRole("button", { name: "Lunch" }).click();
  const meal = app.getByRole("button", { name: "Meal: Lunch. Change for all items" });
  await meal.waitFor();
  assert.ok((await meal.boundingBox()).height >= 48);
  assert.deepEqual(await card(page), before.map(food => ({ ...food, meal: "Lunch" })));
});

test("CF-16 chips start from the opened amount, never compound, and keep zeros", options, async t => {
  const { page, app } = await open(t);
  await seedCard(page);
  await app.getByRole("button", { name: "Edit Invented dal" }).click();
  const quantity = app.getByRole("textbox", { name: "Quantity", exact: true });
  await app.getByRole("button", { name: "2×", exact: true }).click();
  assert.equal(await quantity.inputValue(), "2");
  await app.getByRole("button", { name: "0.5×", exact: true }).click();
  assert.equal(await quantity.inputValue(), "0.5");
  await app.getByRole("button", { name: "Apply" }).click();
  await app.getByRole("dialog").waitFor({ state: "detached" });
  const [food] = await card(page);
  assert.deepEqual([food.amount, food.kcal, food.p, food.c, food.f, food.fiber], [0.5, 81.375, 2.25, 10, 0, 1]);
});

test("CF-16 typing a quantity clears the chip and the line follows every value", options, async t => {
  const { page, app } = await open(t);
  await seedCard(page);
  await app.getByRole("button", { name: "Edit Invented rice" }).click();
  await app.getByRole("button", { name: "2×", exact: true }).click();
  await app.getByText("400 kcal · 9 g protein").waitFor();
  await app.getByRole("textbox", { name: "Quantity", exact: true }).fill("3");
  await app.getByText("600 kcal · 13.5 g protein").waitFor();
  assert.equal(await app.locator(".item-amount .chip[aria-pressed=true]").count(), 0);
  for (const chip of await app.locator(".item-amount .chip").all()) assert.ok((await chip.boundingBox()).width >= 48);
});

test("CF-19 a note goes when the quantity or unit changes and stays for any other edit", options, async t => {
  const { page, app } = await open(t);
  const editRice = async change => {
    await seedCard(page);
    await page.evaluate(key => {
      const d = JSON.parse(localStorage.getItem(key));
      d.chats.find(c => c.id === d.dayChat).messages[1].proposal.foods[1].note = "Assumed one invented bowl";
      localStorage.setItem(key, JSON.stringify(d));
    }, KEY);
    await page.reload();
    await app.getByRole("button", { name: "Edit Invented rice" }).click();
    await change(label => app.getByRole("textbox", { name: label, exact: true }));
    await app.getByRole("button", { name: "Apply" }).click();
    await app.getByRole("dialog").waitFor({ state: "detached" });
    return (await card(page))[1].note;
  };
  assert.equal(await editRice(field => field("Quantity").fill("3")), undefined);
  assert.equal(await editRice(async () => { await app.getByRole("button", { name: "2×", exact: true }).click(); }), undefined);
  assert.equal(await editRice(field => field("Unit").fill("cup")), undefined);
  assert.equal(await editRice(async field => { await field("Quantity").fill("3"); await field("Quantity").fill("1"); }), "Assumed one invented bowl");
  assert.equal(await editRice(field => field("Name").fill("Invented red rice")), "Assumed one invented bowl");
});

test("CF-15 focus returns to the meal button after a choice", options, async t => {
  const { page, app } = await open(t);
  await seedCard(page);
  await app.getByRole("button", { name: "Meal: Snack. Change for all items" }).press("Enter");
  await app.getByRole("dialog").getByRole("button", { name: "Dinner" }).press("Enter");
  await app.getByRole("dialog").waitFor({ state: "detached" });
  assert.equal(await page.evaluate(() => document.activeElement.getAttribute("aria-label")), "Meal: Dinner. Change for all items");
});
