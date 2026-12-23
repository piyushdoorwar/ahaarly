"use strict";
// Black-box acceptance tests for spec 17 DH-44..DH-50 (drinks recorded in chat), driven through the
// browser preview as a user would. Written from the spec only. All drinks are invented.
// Skipped when Playwright is not installed.
const test = require("node:test");
const assert = require("node:assert/strict");
const path = require("node:path");
const { spawn } = require("node:child_process");

let chromium;
for (const name of ["../backend/tests/e2e/node_modules/playwright", "playwright", "/opt/node22/lib/node_modules/playwright"]) {
  try { ({ chromium } = require(name)); break; } catch { /* try the next */ }
}

const KEY = "ahaarly-figma-preview-v1";
// The preview reads "today" and "now" from the browser clock, so both are pinned: any run sees 15:00 on the
// demo day in India, whatever the machine's date, time or TZ.
const TODAY = "2026-12-22";
const ZONE = "Asia/Kolkata", NOW = `${TODAY}T15:00:00+05:30`;

let server, browser, url;
test.before(async () => {
  if (!chromium) return;
  server = spawn("python3", ["-u", path.join(__dirname, "serve.py"), "--port", "0"], { stdio: ["ignore", "pipe", "ignore"] });
  url = await new Promise((resolve, reject) => {
    server.stdout.on("data", d => { const m = String(d).match(/http:\/\/127\.0\.0\.1:\d+/); if (m) resolve(`${m[0]}/`); });
    server.on("exit", () => reject(new Error("preview server did not start")));
  });
  browser = await chromium.launch({ headless: true });
});
test.after(async () => { await browser?.close(); server?.kill(); });

// `prepare` is a script run against the seeded state `d` before the app loads it.
async function preview(t, prepare = "") {
  const context = await browser.newContext({ viewport: { width: 1280, height: 1200 }, reducedMotion: "reduce", timezoneId: ZONE });
  t.after(() => context.close());
  await context.clock.setFixedTime(new Date(NOW));
  const page = await context.newPage();
  page.setDefaultTimeout(4000);
  const errors = [], outside = [];
  page.on("pageerror", e => errors.push(e.message));
  page.on("request", r => { if (!r.url().startsWith(url) && !/^(data|blob):/.test(r.url())) outside.push(r.url()); });
  await page.goto(url);
  await page.evaluate(([key, src]) => {
    const d = Ahaarly.seed(); d.signed = true; d.settings.key = true;
    new Function("d", src)(d);
    localStorage.setItem(key, JSON.stringify(d));
  }, [KEY, prepare]);
  await page.reload();
  const app = page.locator("#app");
  const button = name => app.getByRole("button", { name, exact: true });
  const state = () => page.evaluate(key => JSON.parse(localStorage.getItem(key)), KEY);
  const before = await state();
  const u = {
    page, app, button, state, before, errors, outside,
    text: async () => (await app.innerText()).replace(/\s+/g, " "),
    tab: async name => {
      if (await app.getByRole("navigation", { name: "Main" }).count() === 0) await button("Back").click(); // View drinks
      await app.getByRole("navigation", { name: "Main" }).getByRole("button", { name, exact: true }).click();
    },
    sheetOpen: () => button("Cancel").and(app.locator(":visible")).count().then(n => n > 0),
    field: label => app.getByLabel(label, { exact: true }),
    plusWater: async () => { await button("Add attachment").click(); await button("Add water").click(); await button("Save").waitFor(); },
    save: async () => { await button("Save").click(); await button("Save").waitFor({ state: "hidden" }); },
    tapReminder: () => page.locator("#preview-water-tap").click(),
    openChat: async title => { await button("Menu").click(); await app.getByRole("button", { name: new RegExp(`^${title},`) }).click(); },
    viewDrinks: async () => { await u.tab("Dashboard"); await button("View drinks").click(); },
    // Drinks and chat messages that appeared since the test started.
    added: async () => {
      const s = await state();
      const ids = new Set(before.drinks.map(d => d.id));
      const chats = s.chats.map(c => ({ ...c, fresh: c.messages.slice(before.chats.find(b => b.id === c.id)?.messages.length || 0) }))
        .filter(c => c.fresh.length);
      return { drinks: s.drinks.filter(d => !ids.has(d.id)), chats, s };
    },
  };
  return u;
}

// One drink, one user message and one card, in one chat.
async function oneTurn(u, userText) {
  const a = await u.added();
  assert.equal(a.drinks.length, 1, "one drink");
  assert.equal(a.chats.length, 1, "one chat changed");
  assert.deepEqual(a.chats[0].fresh.map(m => m.role), ["user", "assistant"]);
  assert.equal(a.chats[0].fresh[0].text, userText);
  assert.equal(a.chats[0].fresh[1].text || "", "", "the reply has no text");
  return { drink: a.drinks[0], chat: a.chats[0], s: a.s };
}

const run = (name, fn) => test(name, { skip: !chromium && "Playwright not installed", timeout: 60000 }, async t => {
  await fn(t);
});
const clean = u => { assert.deepEqual(u.errors, []); assert.deepEqual(u.outside, [], "no outside request"); };

run("DH-44 the + menu offers Add water, which opens Add drink over the chat with Water and today", async t => {
  const u = await preview(t);
  await u.plusWater();
  assert.equal(await u.field("Amount drunk in mL").inputValue(), "250");
  assert.equal(await u.field("Food day (YYYY-MM-DD)").inputValue(), TODAY);
  for (const name of ["Water", "Coffee or tea", "Other nonalcoholic drink"]) assert.equal(await u.button(name).count(), 1, name);
  assert.equal(await u.button("Water").getAttribute("aria-pressed"), "true", "Water preselected");
  assert.match(await u.text(), /What did you eat\?/, "still over the chat");
  await u.button("Cancel").click();
  assert.equal((await u.added()).drinks.length, 0);
  assert.equal((await u.added()).chats.length, 0);
  clean(u);
});

run("DH-44 on an earlier day's chat the sheet starts on that day and asks for the time", async t => {
  const u = await preview(t);
  await u.openChat("Lunch and water");
  await u.plusWater();
  assert.equal(await u.field("Food day (YYYY-MM-DD)").inputValue(), "2026-12-21");
  assert.equal(await u.field("Time (HH:mm)").inputValue(), "");
  assert.equal(await u.button("Save").isDisabled(), true);
  await u.field("Time (HH:mm)").fill("14:00");
  await u.save();
  const { drink, chat } = await oneTurn(u, "250 mL Water at 14:00");
  assert.equal(drink.date, "2026-12-21");
  assert.equal(chat.title, "Lunch and water", "the open chat");
  assert.doesNotMatch(await u.text(), /250 mL · \w{3} 21 Dec/, "same day as the chat: no date on the item line");
  clean(u);
});

run("DH-44 DC-09 Add water stays available at the four photo limit, and draft and photos are kept (DH-47)", async t => {
  const u = await preview(t);
  await u.app.getByRole("textbox", { name: "Message Ahaarly" }).fill("half a paratha");
  for (let i = 0; i < 4; i++) {
    await u.button("Add attachment").click();
    await u.button("Use sample nutrition label").click();
  }
  const images = () => u.app.locator("img:visible").count();
  const photos = await images();
  assert.ok(photos >= 4, `photos staged: ${photos}`);
  await u.button("Add attachment").click();
  assert.equal(await u.button("Take photo").isDisabled(), true, "at the limit");
  assert.equal(await u.button("Add water").isEnabled(), true);
  await u.button("Add water").click();
  await u.save();
  await oneTurn(u, "250 mL Water");
  assert.equal(await u.app.getByRole("textbox", { name: "Message Ahaarly" }).inputValue(), "half a paratha");
  assert.equal(await images(), photos, "staged photos unchanged");
  clean(u);
});

for (const [from, open] of [["the Food log", u => u.tab("Food log")], ["the Dashboard", u => u.tab("Dashboard")],
  ["Profile", u => u.tab("Profile")], ["an older chat", u => u.openChat("Dinner at home")], ["today's chat", async () => {}]]) {
  run(`DH-45 a reminder tap from ${from} opens today's chat with the sheet; closing records nothing`, async t => {
    const u = await preview(t);
    await open(u);
    await u.tapReminder();
    await u.button("Save").waitFor();
    assert.equal(await u.button("Water").getAttribute("aria-pressed"), "true");
    assert.equal(await u.field("Food day (YYYY-MM-DD)").inputValue(), TODAY);
    await u.button("Cancel").click();
    assert.equal(await u.app.getByRole("textbox", { name: "Message Ahaarly" }).count(), 1, "left in chat");
    assert.match(await u.text(), /Today · Tue, 22 Dec/);
    const a = await u.added();
    assert.equal(a.drinks.length, 0);
    assert.equal(a.chats.length, 0);
    clean(u);
  });
}

run("DH-45 DH-46 a reminder tap then Save stores the turn in today's default chat", async t => {
  const u = await preview(t);
  await u.openChat("Dinner at home");
  await u.tapReminder();
  await u.save();
  const { chat, s } = await oneTurn(u, "250 mL Water");
  assert.equal(chat.id, s.dayChat);
  clean(u);
});

run("DH-45 signed out, a reminder tap opens no drink sheet and nothing can be recorded", async t => {
  const u = await preview(t, "d.signed = false;");
  await u.tapReminder();
  await u.page.waitForTimeout(500);
  assert.equal(await u.button("Save").count(), 0, "the Add drink sheet opened while signed out");
  clean(u);
});

run("DH-45 during setup (Terms not yet agreed), a reminder tap opens no drink sheet", async t => {
  const u = await preview(t);
  await u.page.evaluate(() => localStorage.clear());
  await u.page.reload();
  await u.button("Continue with Google").click();
  await u.app.getByRole("button", { name: /Ananya Rao/ }).click();
  await u.app.getByText("Scroll to the end to continue").first().waitFor();
  await u.tapReminder();
  await u.page.waitForTimeout(500);
  assert.equal(await u.button("Save").count(), 0, "the Add drink sheet opened over unfinished setup");
  clean(u);
});

run("DH-45 DH-46 with no chat for today a reminder tap and Save create one", async t => {
  const u = await preview(t, "d.chats = d.chats.filter(c => c.date !== d.date); d.dayChat = null;");
  await u.tapReminder();
  await u.save();
  const { chat } = await oneTurn(u, "250 mL Water");
  assert.equal(chat.date, TODAY);
  clean(u);
});

run("DH-46 + menu in a second chat today keeps the turn there; Dashboard uses the default chat", async t => {
  const u = await preview(t);
  await u.openChat("Packaged food receipt");
  await u.plusWater();
  await u.save();
  const first = await oneTurn(u, "250 mL Water");
  assert.equal(first.chat.title, "Packaged food receipt");
  await u.tab("Dashboard");
  await u.button("Add drink").click();
  await u.save();
  const a = await u.added();
  assert.equal(a.chats.find(c => c.id === a.s.dayChat)?.fresh.length, 2);
  clean(u);
});

run("DH-46 + menu: message, textless reply, one Added to hydration card", async t => {
  const u = await preview(t);
  await u.plusWater();
  await u.save();
  const { chat, s } = await oneTurn(u, "250 mL Water");
  assert.equal(chat.id, s.dayChat);
  const text = await u.text();
  assert.match(text, /250 mL Water .*Added to hydration Water · 250 mL/);
  assert.equal(text.match(/Added to hydration/g).length, 1);
  assert.doesNotMatch(text, /In Health Connect|Not in Health Connect/, "sync off: no status line");
  clean(u);
});

run("DH-46 Dashboard Add drink saves the turn and stays on the Dashboard", async t => {
  const u = await preview(t);
  await u.tab("Dashboard");
  await u.button("Add drink").click();
  await u.save();
  await oneTurn(u, "250 mL Water");
  assert.match(await u.text(), /Nutrition, hydration and activity/);
  assert.match(await u.text(), /Fluids 1,000 ?mL/);
  clean(u);
});

run("DH-46 View drinks plus saves the turn and stays on View drinks", async t => {
  const u = await preview(t);
  await u.viewDrinks();
  await u.button("Add drink").click();
  await u.save();
  await oneTurn(u, "250 mL Water");
  assert.equal(await u.app.getByRole("textbox", { name: "Message Ahaarly" }).count(), 0);
  assert.equal(await u.app.getByRole("button", { name: /^Delete / }).count(), 3);
  clean(u);
});

run("DH-46 a time other than now is added to the message; leaving now as it is adds nothing", async t => {
  const u = await preview(t);
  await u.plusWater();
  const now = await u.field("Time (HH:mm)").inputValue();
  await u.field("Time (HH:mm)").fill("08:00");
  await u.field("Time (HH:mm)").fill(now);
  await u.save();
  await oneTurn(u, "250 mL Water");
  await u.plusWater();
  // 04:00 starts the food day, so it is never later than now (00:00 would be tonight's midnight, DC-13).
  await u.field("Time (HH:mm)").fill("04:00");
  await u.save();
  const s = await u.state();
  assert.ok(s.chats.find(c => c.id === s.dayChat).messages.some(m => m.text === "250 mL Water at 04:00"));
  clean(u);
});

run("DH-46 + menu with another day chosen: turn stays in the open chat and the item line has the date", async t => {
  const u = await preview(t);
  await u.plusWater();
  await u.field("Food day (YYYY-MM-DD)").fill("2026-12-15");
  await u.field("Time (HH:mm)").fill("14:00");
  await u.save();
  const { chat, s, drink } = await oneTurn(u, "250 mL Water at 14:00");
  assert.equal(drink.date, "2026-12-15");
  assert.equal(chat.id, s.dayChat);
  assert.match(await u.text(), /250 mL · Tue 15 Dec/);
  clean(u);
});

run("DH-46 Dashboard drink on a day with no chat creates one default chat for that day and reuses it", async t => {
  const u = await preview(t);
  assert.equal(u.before.chats.filter(c => c.date === "2026-12-10").length, 0);
  for (const time of ["09:00", "10:00"]) {
    await u.tab("Dashboard");
    await u.button("Add drink").click();
    await u.field("Food day (YYYY-MM-DD)").fill("2026-12-10");
    await u.field("Time (HH:mm)").fill(time);
    await u.save();
  }
  const a = await u.added();
  assert.equal(a.drinks.length, 2);
  assert.equal(a.chats.length, 1);
  assert.equal(a.chats[0].date, "2026-12-10");
  assert.equal(a.s.chats.length, u.before.chats.length + 1);
  assert.deepEqual(a.chats[0].fresh.map(m => m.role), ["user", "assistant", "user", "assistant"]);
  await u.tab("Chat");
  await u.button("Menu").click();
  await u.app.getByRole("button", { name: /, 10 Dec 2026$/ }).first().click();
  assert.doesNotMatch(await u.text(), /250 mL · \w{3} 10 Dec/);
  assert.match(await u.text(), /250 mL Water at 09:00/);
  clean(u);
});

run("DH-46 DH-16 with drink sync on the card carries the Health Connect status once", async t => {
  const u = await preview(t, "d.settings.syncDrinks = true;");
  await u.plusWater();
  await u.save();
  await u.app.getByText(/In Health Connect|Not in Health Connect/).first().waitFor();
  assert.equal((await u.text()).match(/In Health Connect|Not in Health Connect/g).length, 1);
  clean(u);
});

run("DH-46 bottle, custom, tiny, largest and other-named drinks read back exactly", async t => {
  const u = await preview(t);
  const cases = [["0.5", "Water"], ["100000", "Water"], ["180", "Masala chaas with roasted jeera and a very long invented name"]];
  for (const [amount, name] of cases) {
    await u.plusWater();
    if (name !== "Water") {
      await u.button("Other nonalcoholic drink").click();
      await u.field("Drink name").fill(name);
    }
    await u.button("Custom amount").click();
    await u.field("Amount drunk in mL").fill(amount);
    await u.save();
  }
  await u.plusWater();
  await u.button("My bottle").click();
  assert.equal(await u.button("Save").isDisabled(), true, "bottle not set yet");
  await u.field("Bottle capacity in mL").fill("750");
  await u.button("Half bottle").click();
  await u.save();
  const s = await u.state();
  const mine = s.chats.find(c => c.id === s.dayChat).messages.filter(m => m.role === "user").map(m => m.text.replace(/,/g, ""));
  assert.deepEqual(mine, ["0.5 mL Water", "100000 mL Water", `180 mL ${cases[2][1].replace(/,/g, "")}`, "375 mL Water"]);
  assert.equal((await u.added()).drinks.length, 4);
  clean(u);
});

run("DH-46 DH-10 out-of-range amounts and a later time cannot be saved and leave no turn", async t => {
  const u = await preview(t);
  await u.plusWater();
  for (const amount of ["", "0", "-5", "100001", "abc"]) {
    await u.field("Amount drunk in mL").fill(amount);
    assert.equal(await u.button("Save").isDisabled(), true, `amount "${amount}"`);
  }
  await u.field("Amount drunk in mL").fill("250");
  await u.field("Time (HH:mm)").fill("23:59");
  assert.equal(await u.button("Save").isDisabled(), true, "later than now");
  await u.button("Cancel").click();
  const a = await u.added();
  assert.equal(a.drinks.length + a.chats.length, 0);
  clean(u);
});

run("DH-47 works with no key, no credit use and offline; no usage row and no outside request", async t => {
  const u = await preview(t, "d.settings.key = false;");
  await u.page.locator("#preview-connections").selectOption({ label: "Offline" });
  await u.plusWater();
  await u.save();
  const { s } = await oneTurn(u, "250 mL Water");
  assert.deepEqual(s.calls, u.before.calls);
  clean(u);
});

run("DH-47 a failed write stores neither, keeps the sheet and input with an error, and retry makes one", async t => {
  const u = await preview(t);
  await u.plusWater();
  await u.button("Custom amount").click();
  await u.field("Amount drunk in mL").fill("330");
  await u.page.evaluate(() => {
    window.__set = Storage.prototype.setItem;
    Storage.prototype.setItem = () => { throw new DOMException("full", "QuotaExceededError"); };
  });
  await u.button("Save").click();
  await u.page.waitForTimeout(500);
  assert.equal(await u.button("Save").count(), 1, "sheet stays open");
  assert.equal(await u.field("Amount drunk in mL").inputValue(), "330");
  assert.match(await u.text(), /could ?n.t|not saved|try again|failed/i, "an error is shown");
  await u.page.evaluate(() => { Storage.prototype.setItem = window.__set; });
  assert.equal((await u.added()).drinks.length, 0);
  await u.save();
  await oneTurn(u, "330 mL Water");
  assert.equal((await u.text()).match(/Added to hydration/g).length, 1, "no turn left over from the failure");
  clean(u);
});

run("DH-47 pressing Save twice quickly stores one drink and one turn", async t => {
  const u = await preview(t);
  await u.plusWater();
  await u.button("Save").dblclick();
  await u.page.waitForTimeout(800);
  await oneTurn(u, "250 mL Water");
  clean(u);
});

run("DH-48 editing in View drinks updates the card, adds no message, and a day move keeps the turn", async t => {
  const u = await preview(t);
  await u.plusWater();
  await u.save();
  const { chat } = await oneTurn(u, "250 mL Water");
  await u.viewDrinks();
  await u.button("Edit Water").last().click();
  // the last row is the latest time of day; assert it is the one just added
  assert.equal(await u.field("Time (HH:mm)").inputValue(), (await u.added()).drinks[0].time);
  await u.field("Amount drunk in mL").fill("400");
  await u.field("Food day (YYYY-MM-DD)").fill("2026-12-18");
  await u.field("Time (HH:mm)").fill("11:00");
  await u.save();
  await u.tab("Chat");
  const after = await u.added();
  assert.equal(after.chats.length, 1);
  assert.equal(after.chats[0].id, chat.id);
  assert.equal(after.chats[0].fresh.length, 2);
  assert.match(await u.text(), /Updated drink Water · 400 mL · Fri 18 Dec/);
  assert.doesNotMatch(await u.text(), /Added to hydration/);
  await u.page.reload();
  assert.match(await u.text(), /Updated drink Water · 400 mL/);
  clean(u);
});

run("DH-48 deleting in View drinks turns the card into Removed from hydration, also after restart", async t => {
  const u = await preview(t);
  await u.plusWater();
  await u.save();
  await u.viewDrinks();
  await u.button("Delete Water").last().click();
  await u.app.getByRole("button", { name: /^(Delete|Remove)( drink)?$/ }).last().click();
  await u.tab("Chat");
  assert.match(await u.text(), /Removed from hydration/);
  assert.doesNotMatch(await u.text(), /Added to hydration/);
  assert.equal((await u.added()).chats[0].fresh.length, 2);
  assert.equal((await u.added()).drinks.length, 0);
  await u.page.reload();
  assert.match(await u.text(), /250 mL Water .*Removed from hydration/);
  clean(u);
});

test("DH-48 deleting a chat keeps the drink",
  { skip: "not testable in the preview: a chat's menu offers Rename only" }, () => {});

run("DH-49 drinks saved before get no turn, also after a reload, and a typed drink is recorded once", async t => {
  const u = await preview(t);
  await u.page.reload();
  assert.doesNotMatch(await u.text(), /Added to hydration/);
  const s = await u.state();
  assert.deepEqual(s.chats.map(c => c.messages.length), u.before.chats.map(c => c.messages.length));
  const composer = u.app.getByRole("textbox", { name: "Message Ahaarly" });
  await composer.fill("I drank 350 mL water");
  await u.button("Send").click();
  await u.button("Review and save").click();
  await u.app.getByRole("button", { name: /^(Save|Confirm)/ }).last().click();
  await u.page.waitForTimeout(1500);
  const a = await u.added();
  assert.equal(a.drinks.length, 1);
  assert.equal(a.chats.flatMap(c => c.fresh).filter(m => m.role === "user").length, 1);
  assert.equal((await u.text()).match(/Added to hydration/g)?.length, 1);
  clean(u);
});

test("DH-48 the turn and its link survive backup, restore and Drive sync",
  { skip: "not testable in the preview: it rejects its own backup on restore (also before DH-44..50)" }, () => {});

run("DH-49 reading drinks from other apps adds no chat turn", async t => {
  const u = await preview(t);
  await u.viewDrinks();
  await u.button("Connect drinks").click();
  await u.button("Allow").click();
  await u.page.waitForTimeout(800);
  assert.equal((await u.added()).chats.length, 0);
  clean(u);
});
