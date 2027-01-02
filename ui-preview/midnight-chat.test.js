"use strict";
// Spec 49 and DC-03, DC-13: days and their chats turn at midnight, and the open chat decides where food goes.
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

test("NC-01 the date and today's chat change at midnight", () => {
  for (const [hour, minute, date, today] of [[23, 59, 21, "2026-12-21"], [0, 0, 22, "2026-12-22"], [0, 5, 22, "2026-12-22"], [3, 59, 22, "2026-12-22"]]) {
    const { D } = demoAt(2026, 12, date, hour, minute);
    assert.deepEqual([D.today, D.seed().chats[0].date], [today, today], `${hour}:${minute}`);
  }
});

test("NC-06 NC-09 NC-14 the open chat decides the day, and the note names it for a past chat", () => {
  const { D } = demoAt(2026, 12, 22, 0, 5);
  const days = [["2026-12-22", "2026-12-22", ""], ["2026-12-21", "2026-12-21", "2026-12-21"], ["2026-12-12", "2026-12-12", "2026-12-12"],
    ["", "2026-12-22", ""], ["2026-12-23", "2026-12-22", "2026-12-22"]];
  for (const [date, food, note] of days) assert.deepEqual([D.chatFoodDay({ date }), D.chatNoteDay({ date })], [food, note], date || "started");
});

test("NC-07 my own words win over the chat's day", () => {
  const { D } = demoAt(2026, 12, 22, 0, 5);
  const state = D.seed(), chat = { date: "2026-12-21", messages: [] };
  const day = text => D.responseTo(text, [], chat, state).proposal.foods[0].date;
  assert.equal(day("2 roti"), "2026-12-21");
  for (const text of ["I just had 2 roti", "2 roti this morning", "2 roti today"]) assert.equal(day(text), "2026-12-22", text);
  assert.equal(day("2 roti yesterday"), "2026-12-21");
});

test("NC-02 NC-18 today's chat is first and has no options while empty, and a draft keeps an unused day", () => {
  const { D } = demoAt(2026, 12, 22, 0, 5);
  const chat = (id, date, messages = [{ role: "user" }]) => ({ id, date, messages });
  const chats = [chat(5, ""), chat(3, "2026-12-20"), chat(4, "2026-12-21", []), chat(6, "2026-12-22", [])];
  const ids = drafts => D.menuChats(chats, drafts).map(row => [row.chat.id, row.empty]);
  assert.deepEqual(ids({}), [[6, true], [5, false], [3, false]]);
  assert.deepEqual(ids({ 4: { composer: "half a" } }), [[6, true], [4, true], [5, false], [3, false]]);
  assert.deepEqual(ids({ 4: { composer: "", photos: ["a"] } }).length, 4);
  assert.deepEqual(ids({ 4: { composer: "  ", photos: [] } }).length, 3);
});

test("NC-15 unsent text and photos go to today's empty draft, and a change or a correction stays", () => {
  const { D } = demoAt(2026, 12, 22, 0, 5);
  const draft = { composer: "2 roti", photos: [] };
  assert.equal(D.draftGoesToToday(draft, undefined), true);
  assert.equal(D.draftGoesToToday({ composer: "", photos: ["a"] }, { composer: " ", photos: [] }), true);
  for (const [from, waiting] of [[{ composer: "", photos: [] }], [draft, { composer: "tea" }], [draft, { change: { ids: [1] } }],
    [{ ...draft, change: { ids: [1] } }], [{ ...draft, replaces: {} }]]) assert.equal(D.draftGoesToToday(from, waiting), false);
});

test("NC-17 yesterday's unsaved card is found, drinks too, and no older one", () => {
  const { D } = demoAt(2026, 12, 22, 0, 5);
  const card = (date, ...proposals) => [{ id: 9, date, messages: proposals.map(proposal => ({ role: "assistant", proposal })) }];
  const open = { foods: [], drinks: [{ name: "Water" }] };
  assert.deepEqual(D.unsavedYesterday(card("2026-12-21", open, { ...open, resolution: "superseded" })), { date: "2026-12-21", chat: 9, index: 0 });
  assert.equal(D.unsavedYesterday(card("2026-12-21", undefined)), null);
  assert.equal(D.unsavedYesterday(card("2026-12-20", open)), null);
});

test("NC-08 NC-19 usual times on a past day, and a drink sheet keeps the day it was opened on", () => {
  const { D } = demoAt(2026, 12, 22, 0, 1);
  assert.deepEqual(["Breakfast", "Lunch", "Snack", "Dinner", "Other"].map(D.usualTime), ["08:30", "13:30", "17:00", "20:30", "12:00"]);
  assert.equal(D.newDrinkTime("2026-12-21", "2026-12-21", "23:59"), "23:59");
  assert.equal(D.newDrinkTime("2026-12-20", "2026-12-21", "23:59"), "", "another day needs a time");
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

// What the page does when I look at it again; its own timer does the same without counting as a return.
const looker = u => async clock => {
  await u.page.context().clock.setFixedTime(new Date(clock + ":00+05:30"));
  await u.page.evaluate(() => document.dispatchEvent(new Event("visibilitychange")));
};
const openDate = async u => { const s = await u.state(); return s.chats.find(c => c.id === s.dayChat).date; };
const box = u => u.app.getByRole("textbox", { name: "Message Ahaarly" });
const menu = u => u.app.getByRole("button", { name: "Menu", exact: true }).click();
async function openYesterday(u) {
  await menu(u);
  await u.app.getByRole("button", { name: /Lunch and water/ }).first().click();
}

test("NC-01 NC-02 NC-03 an empty day's chat is there all day and gone on the next", options, async t => {
  const u = await preview(t, "2027-01-02T23:55");
  await u.reopen("2027-01-03T00:03");
  assert.match(await u.header(), /Today · Sun, 3 Jan/);
  await u.app.getByText("What did you eat?").waitFor();
  await openYesterday(u);
  await menu(u);
  const today = u.app.getByRole("button", { name: /^Today, / });
  assert.equal(await u.app.locator(".history-link").first().getAttribute("aria-label"), await today.getAttribute("aria-label"), "first in the list");
  assert.equal(await u.app.getByRole("button", { name: /^Options for Today/ }).count(), 0, "NC-18");
  await today.click();
  assert.equal(await openDate(u), "2027-01-03");
  await u.reopen("2027-01-04T09:00");
  await menu(u);
  const rows = await u.app.locator(".history-link").evaluateAll(all => all.map(row => row.getAttribute("aria-label")));
  assert.match(rows[0], /^Today, /);
  assert.ok(!rows.some(row => /3 Jan/.test(row)), rows.join(" | "));
});

test("NC-06 NC-14 NC-16 a past chat says where food goes, adds it there and shows its own totals", options, async t => {
  const u = await preview(t, "2026-12-22T00:05");
  assert.equal(await u.app.getByRole("button", { name: "Go to today" }).count(), 0, "not in today's chat");
  await openYesterday(u);
  await u.app.getByText("Adding to Mon, 21 Dec").waitFor();
  assert.match(await u.header(), /Mon, 21 Dec/);
  await box(u).fill("2 roti");
  await box(u).press("Enter");
  await u.app.getByRole("button", { name: "Review and save" }).last().waitFor();
  const s = await u.state();
  assert.equal(s.chats.find(c => c.id === s.dayChat).messages.at(-1).proposal.foods[0].date, "2026-12-21");
  assert.match(await u.strip(), /Mon 21 Dec$/);
  await menu(u);
  await u.app.getByRole("button", { name: "New chat" }).click();
  assert.equal(await u.app.getByText(/^Adding to/).count(), 0, "not in a started chat");
});

test("NC-15 Go to today takes an unsent message along, and keeps both drafts when today has one", options, async t => {
  const u = await preview(t, "2026-12-22T00:05");
  const go = () => u.app.getByRole("button", { name: "Go to today" }).click();
  await openYesterday(u);
  await box(u).fill("half a thought");
  await go();
  assert.equal(await openDate(u), "2026-12-22");
  assert.equal(await box(u).inputValue(), "half a thought");
  await openYesterday(u);
  assert.equal(await box(u).inputValue(), "");
  await box(u).fill("for yesterday");
  await go();
  assert.equal(await box(u).inputValue(), "half a thought");
  await openYesterday(u);
  assert.equal(await box(u).inputValue(), "for yesterday");
});

test("NC-04 a page left open moves at midnight, waits for a draft, and stays with a chat I am using", options, async t => {
  const u = await preview(t, "2026-12-21T23:59"), look = looker(u);
  await look("2026-12-22T00:00");
  assert.match(await u.header(), /Today · Tue, 22 Dec/);
  assert.match(await u.strip(), /^Calories 0 kcal.*Tue 22 Dec$/);
  assert.equal(await openDate(u), "2026-12-22");
  await box(u).fill("half a thought");
  await look("2026-12-23T00:00");
  assert.match(await u.header(), /Tue, 22 Dec/);
  await u.app.getByText("Adding to Tue, 22 Dec").waitFor();
  await box(u).fill("");
  await look("2026-12-23T00:01");
  assert.equal(await openDate(u), "2026-12-23");
  await openYesterday(u);
  await look("2026-12-24T00:00");
  assert.equal(await openDate(u), "2026-12-20", "a chat I opened myself");
});

test("NC-17 today's empty chat leads back to yesterday's unsaved card until today's chat is used", options, async t => {
  const u = await preview(t, "2026-12-21T23:50");
  await box(u).fill("2 roti");
  await box(u).press("Enter");
  await u.app.getByRole("button", { name: "Review and save" }).last().waitFor();
  await u.reopen("2026-12-22T00:05");
  const line = u.app.getByRole("button", { name: "Mon, 21 Dec has food not saved" });
  await line.click();
  await u.app.getByRole("dialog").getByText("Roti").first().waitFor();
  assert.equal(await openDate(u), "2026-12-21");
  await u.page.keyboard.press("Escape");
  await u.app.getByRole("button", { name: "Go to today" }).click();
  await u.addWater();
  assert.equal(await line.count(), 0, "today's chat is used");
  await u.reopen("2026-12-23T00:05");
  assert.equal(await u.app.getByRole("button", { name: /has food not saved/ }).count(), 0, "not for older days");
});

test("NC-05 a drink from the Dashboard goes to the chat of its date, with yesterday's chat open", options, async t => {
  const u = await preview(t, "2026-12-22T00:05");
  await openYesterday(u);
  await u.app.getByRole("navigation", { name: "Main" }).getByRole("button", { name: "Dashboard" }).click();
  await u.app.getByRole("button", { name: "Add drink" }).first().click();
  await u.app.getByRole("button", { name: "Save", exact: true }).click();
  await u.app.getByRole("dialog").waitFor({ state: "hidden" });
  const s = await u.state();
  assert.equal(s.chats.find(c => c.messages.some(m => m.drinkTurn)).date, "2026-12-22");
});

test("NC-14 the note fits at 200% text in light and dark", options, async t => {
  const u = await preview(t, "2026-12-22T00:05");
  await openYesterday(u);
  for (const scheme of ["light", "dark"]) {
    await u.page.emulateMedia({ colorScheme: scheme, reducedMotion: "reduce" });
    const fits = await u.app.locator(".past-chat-note").evaluate(note => {
      note.style.fontSize = "28px"; for (const child of note.children) { child.style.fontSize = "28px"; child.style.lineHeight = "40px"; }
      const box = note.getBoundingClientRect();
      return [...note.children].every(child => { const r = child.getBoundingClientRect(); return r.left >= box.left - 1 && r.right <= box.right + 1 && child.scrollWidth <= child.clientWidth + 1; });
    });
    assert.ok(fits, scheme);
  }
});
