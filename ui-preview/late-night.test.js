"use strict";
// DC-03, DC-03a, DC-13: days are midnight to midnight, and only the default chat waits until 04:00.
// The browser tests are skipped where no browser is installed.
const test = require("node:test");
const assert = require("node:assert/strict");
const { spawn } = require("node:child_process");
const path = require("node:path");
let chromium;
for (const name of ["../backend/tests/e2e/node_modules/playwright", "playwright", "/opt/node22/lib/node_modules/playwright"]) {
  try { ({ chromium } = require(name)); break; } catch { /* try the next */ }
}

const RealDate = Date;
function demoAt(year, month, day, hour, minute) {
  const now = new RealDate(year, month - 1, day, hour, minute).getTime();
  global.Date = class extends RealDate { constructor(...args) { args.length ? super(...args) : super(now); } static now() { return now; } };
  delete require.cache[require.resolve("./demo.js")];
  try { return { D: require("./demo.js"), now: new RealDate(now) }; }
  finally { global.Date = RealDate; delete require.cache[require.resolve("./demo.js")]; }
}

test("DC-03 DC-03a the date changes at midnight and the default chat at 04:00", () => {
  for (const [hour, minute, date, today, chatDay] of [
    [23, 59, 21, "2026-12-21", "2026-12-21"], [0, 0, 22, "2026-12-22", "2026-12-21"],
    [3, 59, 22, "2026-12-22", "2026-12-21"], [4, 0, 22, "2026-12-22", "2026-12-22"]]) {
    const { D } = demoAt(2026, 12, date, hour, minute);
    assert.deepEqual([D.today, D.chatDay], [today, chatDay], `${hour}:${minute}`);
  }
  const { D } = demoAt(2026, 12, 22, 1, 0);
  assert.equal(D.chatFoodDay({ date: "2026-12-21" }), "2026-12-22");
  assert.equal(D.chatFoodDay({ date: "2026-12-20" }), "2026-12-20");
  assert.equal(D.chatFoodDay({ date: "" }), "2026-12-22");
  assert.equal(D.chatDateFor("2026-12-22"), "2026-12-21");
  assert.equal(D.chatDateFor("2026-12-20"), "2026-12-20");
});

test("DC-13 a time is the clock time on its date, for drinks and moved meals", () => {
  const { D, now } = demoAt(2026, 12, 22, 2, 0);
  const water = { name: "Water", amount: 250, date: "2026-12-22", time: "01:00" };
  assert.equal(D.drinkProposalValidation(water, {}, now).reason, "");
  assert.equal(D.drinkProposalValidation(water, { time: "03:00" }, now).field, "time");
  assert.equal(D.drinkEditorValidation({ ...water, date: "2026-12-21", time: "23:30" }, {}, null, now).reason, "");
  const soup = { name: "Invented soup", meal: "Dinner", date: "2026-12-21", time: "01:30" };
  assert.equal(D.mealMove.issue([soup], "Dinner", "2026-12-22", now), "");
  assert.notEqual(D.mealMove.issue([{ ...soup, time: "21:00" }], "Dinner", "2026-12-22", now), "");
});

const KEY = "ahaarly-figma-preview-v1";
const options = { skip: !chromium && "Playwright not installed", timeout: 60000 };
async function preview(t, start) {
  const server = spawn("python3", ["-u", path.join(__dirname, "serve.py"), "--port", "0"], { stdio: ["ignore", "pipe", "ignore"] });
  t.after(() => server.kill());
  const url = await new Promise((resolve, reject) => {
    server.stdout.on("data", d => { const m = String(d).match(/http:\/\/127\.0\.0\.1:\d+/); if (m) resolve(`${m[0]}/`); });
    server.on("exit", () => reject(new Error("preview server did not start")));
  });
  const browser = await chromium.launch({ headless: true });
  t.after(() => browser.close());
  const context = await browser.newContext({ viewport: { width: 1280, height: 1200 }, reducedMotion: "reduce", timezoneId: "Asia/Kolkata" });
  const at = clock => context.clock.setFixedTime(new Date(clock + ":00+05:30"));
  await at(start);
  const page = await context.newPage();
  page.setDefaultTimeout(6000);
  await page.goto(url);
  await page.evaluate(key => {
    const d = Ahaarly.seed(); d.signed = true; d.settings.key = true;
    localStorage.setItem(key, JSON.stringify(d));
  }, KEY);
  await page.reload();
  const app = page.locator("#app");
  return { page, app, reopen: async clock => { await at(clock); await page.reload(); },
    header: async () => (await app.locator("header").first().innerText()).replace(/\s+/g, " "),
    strip: () => app.locator(".day-totals").getAttribute("aria-label"),
    state: () => page.evaluate(key => JSON.parse(localStorage.getItem(key)), KEY),
    addWater: async () => {
      await app.getByRole("button", { name: "Add", exact: false }).first().click();
      await app.getByRole("button", { name: "Add water" }).click();
      await app.getByRole("button", { name: "Save", exact: true }).click();
      await app.getByRole("dialog").waitFor({ state: "hidden" });
    } };
}

test("DC-03a the late chat stays open, its header and totals turn at midnight, and it is an earlier chat from 04:00", options, async t => {
  const u = await preview(t, "2026-12-21T23:59");
  assert.match(await u.header(), /Today · Mon, 21 Dec/);
  assert.match(await u.strip(), /Mon 21 Dec/);
  assert.doesNotMatch(await u.strip(), /Calories 0 kcal/);

  await u.reopen("2026-12-22T00:00");
  assert.match(await u.header(), /Today · Tue, 22 Dec/);
  assert.match(await u.strip(), /^Calories 0 kcal.*Tue 22 Dec$/);

  await u.reopen("2026-12-22T01:00");
  await u.addWater();
  const s = await u.state();
  const drink = s.drinks.at(-1).id > s.drinks[0].id ? s.drinks.at(-1) : s.drinks[0];
  assert.deepEqual([drink.date, drink.time], ["2026-12-22", "01:00"]);
  const chat = s.chats.find(c => c.id === s.dayChat);
  assert.equal(chat.date, "2026-12-21");
  assert.equal(chat.messages.filter(m => m.drinkTurn).length, 1);
  assert.ok(!s.chats.some(c => c.date === "2026-12-22"), "no new chat before 04:00");

  await u.reopen("2026-12-22T04:00");
  assert.match(await u.header(), /Today · Tue, 22 Dec/);
  assert.equal(await u.app.getByText("Added to hydration").count(), 0, "a new chat");
  await u.app.getByRole("button", { name: "Menu", exact: true }).click();
  await u.app.getByRole("button", { name: "Today's chat, 21 Dec" }).click();
  await u.app.getByText("Added to hydration").waitFor();
  assert.match(await u.header(), /Mon, 21 Dec/);
  assert.doesNotMatch(await u.header(), /Today/);
  assert.match(await u.strip(), /Mon 21 Dec/);
});

test("DC-03 DC-03a QR-01 a page left open turns its date at midnight and moves to the new chat at 04:00", options, async t => {
  const u = await preview(t, "2026-12-21T23:59");
  // What the page does when I look at it again; its own timer does the same.
  const look = async clock => {
    await u.page.context().clock.setFixedTime(new Date(clock + ":00+05:30"));
    await u.page.evaluate(() => document.dispatchEvent(new Event("visibilitychange")));
  };
  const tab = name => u.app.getByRole("button", { name, exact: true }).click();
  const openChat = async () => { const s = await u.state(); return s.chats.find(c => c.id === s.dayChat).date; };
  await look("2026-12-22T00:00");
  assert.match(await u.header(), /Today · Tue, 22 Dec/);
  assert.match(await u.strip(), /^Calories 0 kcal.*Tue 22 Dec$/);
  assert.equal(await openChat(), "2026-12-21");
  await tab("Food log");
  assert.equal((await u.state()).date, "2026-12-22");
  assert.equal(await u.app.getByText("Dal tadka").count(), 0, "yesterday's food is not today's");
  await tab("Chat");
  await u.app.getByRole("textbox", { name: "Message Ahaarly" }).fill("half a thought");
  await look("2026-12-22T04:00");
  assert.match(await u.header(), /Mon, 21 Dec/);
  assert.equal(await openChat(), "2026-12-21", "an unsent message is not left behind");
  await u.app.getByRole("textbox", { name: "Message Ahaarly" }).fill("");
  await look("2026-12-22T04:01");
  assert.match(await u.header(), /Today · Tue, 22 Dec/);
  assert.equal(await openChat(), "2026-12-22");
});
