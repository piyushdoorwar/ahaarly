"use strict";
// Black-box acceptance tests for spec 49 (NC-01..NC-20), written from the spec only. All foods are invented.
// The browser tests are skipped where no browser is installed.
const test = require("node:test");
const assert = require("node:assert/strict");
const { spawn } = require("node:child_process");
const fs = require("node:fs");
const path = require("node:path");

let chromium;
for (const name of ["../backend/tests/e2e/node_modules/playwright", "playwright", "/opt/node22/lib/node_modules/playwright"]) {
  try { ({ chromium } = require(name)); break; } catch { /* try the next */ }
}

// ---- The preview's public functions, at a fixed clock ----

const RealDate = Date;
const local = text => new RealDate(text); // no offset: the machine's own zone, as on a phone
function at(t, text) {
  const now = local(text).getTime(), files = ["./demo.js", "./views.js"].map(f => require.resolve(f));
  global.Date = class extends RealDate { constructor(...args) { args.length ? super(...args) : super(now); } static now() { return now; } };
  t.after(() => { global.Date = RealDate; files.forEach(f => delete require.cache[f]); });
  files.forEach(f => delete require.cache[f]);
  return require("./views.js");
}
const food = (extra = {}) => ({ id: 901, name: "Invented khichdi", amount: 1, unit: "bowl", kcal: 300, p: 9, c: 50, f: 6, fiber: 5,
  meal: "Dinner", date: "2026-12-21", time: "21:30", ...extra });
const said = (date, time, text = "invented words") => ({ role: "user", text, date, time });
const card = (date, time, proposal = {}) => ({ role: "assistant", text: "Check this.", date, time, proposal: { foods: [food()], drinks: [], ...proposal } });
const chat = (id, date, messages = [], title = `Invented ${id}`) => ({ id, title, date, messages });
const draft = (extra = {}) => ({ composer: "", photos: [], remainingPhotos: [], referenceText: "", change: null, replaces: null, ...extra });
const strip = { ids: [901], title: "Invented khichdi" };
const flat = node => !node || typeof node !== "object" ? [] : Array.isArray(node) ? node.flatMap(flat) : [node, ...Object.values(node).flatMap(flat)];
const words = node => flat(node).map(n => n.label || n.text).filter(w => typeof w === "string");
const screen = (V, s) => words(V.page(s, { page: "day", data: {}, composer: "", photos: [], fields: {} }));
const NOTE = /^Adding to /, LEFT = / has food not saved$/;
// What a message files, as date, time and meal.
const filed = (V, s, c, text, photos = []) => {
  const p = V.responseTo(text, photos, c, s).proposal || {};
  return [...p.foods || [], ...p.drinks || []].map(r => ({ date: r.date, time: r.time, meal: r.meal }));
};
const dates = (...args) => filed(...args).map(r => r.date);

test("NC-01 the day turns at 00:00 and at no other time", t => {
  const V = at(t, "2026-12-31T23:58");
  const turns = clock => [V.refreshDay(local(clock)), V.today];
  assert.deepEqual(turns("2026-12-31T23:59:59"), [false, "2026-12-31"]);
  assert.deepEqual(turns("2027-01-01T00:00:00"), [true, "2027-01-01"]);
  for (const clock of ["00:05", "03:59", "04:00", "04:01", "23:59"]) assert.deepEqual(turns(`2027-01-01T${clock}`), [false, "2027-01-01"], clock);
  assert.deepEqual(turns("2027-01-05T09:00"), [true, "2027-01-05"], "several days later");
});

test("NC-01 opened at each time, the current chat is that calendar day's and is empty", t => {
  for (const [clock, day] of [["2026-12-31T23:59", "2026-12-31"], ["2027-01-01T00:00", "2027-01-01"], ["2027-01-01T03:59", "2027-01-01"]]) {
    const V = at(t, clock), s = V.seed(), open = s.chats.find(c => c.id === s.dayChat);
    assert.deepEqual([V.today, open.date, open.messages.length], [day, day, 0], clock);
    assert.equal(screen(V, s).some(w => NOTE.test(w)), false, "no note on today's chat");
  }
});

test("NC-02 today's row is first even when empty; an older empty day has no row, a used one keeps it", t => {
  const V = at(t, "2026-12-22T00:05");
  const used = date => [said(date, "13:00")];
  const rows = (chats, drafts = {}) => V.menuChats(chats, drafts).map(r => [r.chat.id, r.empty]);
  const many = rows([chat(1, "2026-12-19"), chat(2, "2026-12-20", used("2026-12-20")), chat(3, "", used("2026-12-21")), chat(4, "2026-12-21"), chat(5, "2026-12-22")]);
  assert.deepEqual(many[0], [5, true]);
  assert.deepEqual(many.map(r => r[0]).sort(), [2, 3, 5]);
  assert.deepEqual(rows([chat(3, "", used("2026-12-22")), chat(5, "2026-12-22", used("2026-12-22"))])[0], [5, false], "a used today stays first");
  assert.deepEqual(rows([chat(5, "2026-12-22")]), [[5, true]], "first use: nothing but today");
});

test("NC-02 an older day with only a draft keeps a row under today's until the draft is cleared", t => {
  const V = at(t, "2026-12-22T00:05");
  const rows = d => V.menuChats([chat(4, "2026-12-21"), chat(5, "2026-12-22")], { 4: d }).map(r => [r.chat.id, r.empty]);
  assert.deepEqual(rows(draft({ composer: "0" })), [[5, true], [4, true]], "one character");
  assert.deepEqual(rows(draft({ photos: ["photo"] })), [[5, true], [4, true]], "a photo alone");
  assert.deepEqual(rows(draft({ composer: "  \n" })), [[5, true]], "spaces are not a draft");
  assert.deepEqual(rows(draft()), [[5, true]]);
});

test("NC-02 NC-18 in the menu today's empty row reads Today with its date", t => {
  const V = at(t, "2027-01-01T00:00"), s = V.seed();
  const rows = flat(V.overlay(s, { page: "day", data: {}, fields: {}, modal: { id: "menu", data: {}, draft: {} } })).filter(n => n.type === "history");
  assert.equal(rows[0].label, "Today");
  assert.match(rows[0].detail, /1 Jan/);
  assert.equal(rows.filter(r => r.label === "Today").length, 1);
});

test("NC-04 DC-20 text, a photo or an attached entry is a draft; blanks are not", t => {
  const V = at(t, "2026-12-22T00:05");
  assert.equal(V.draftHolds(draft({ composer: "half a roti" })), true);
  assert.equal(V.draftHolds(draft({ photos: ["photo"] })), true);
  assert.equal(V.draftHolds(draft({ composer: " \n " })), false);
  assert.equal(V.draftHolds(draft()), false);
  assert.equal(V.draftHolds(undefined), false, "a chat never typed in");
  assert.equal(V.draftHolds(draft({ composer: "make it half", change: strip })), true, "words beside the strip");
});

test("NC-04 DC-20 an attached entry with no words is a draft too", t => {
  assert.equal(at(t, "2026-12-22T00:05").draftHolds(draft({ change: strip })), true);
});

test("NC-04 only what I did since midnight counts as using the chat", t => {
  const V = at(t, "2026-12-22T00:05");
  const used = (...messages) => V.usedToday(chat(4, "2026-12-21", messages));
  assert.equal(used(), false);
  assert.equal(used(said("2026-12-21", "23:59")), false);
  assert.equal(used(said("2026-12-22", "00:00")), true);
  assert.equal(used(said("2026-12-21", "23:59"), { role: "assistant", text: "Sounds good.", date: "2026-12-22", time: "00:01" }), false, "a plain reply is not mine");
  assert.equal(used(said("2026-12-21", "23:59"), card("2026-12-22", "00:01")), true, "a review card that arrives after midnight stays in view");
});

test("NC-06 undated food and photos go to the open chat's day, and to today in a started chat", t => {
  const V = at(t, "2027-01-01T00:05"), s = V.seed();
  const cases = [["2027-01-01", "2027-01-01"], ["2026-12-31", "2026-12-31"], ["2026-12-02", "2026-12-02"], ["2024-02-29", "2024-02-29"], ["", "2027-01-01"]];
  for (const [date, day] of cases) {
    const c = chat(70, date);
    assert.equal(V.chatFoodDay(c), day, `chat ${date}`);
    assert.deepEqual(dates(V, s, c, "I had dal"), [day], `food in ${date}`);
    assert.deepEqual(dates(V, s, c, "200 ml water"), [day], `drink in ${date}`);
    assert.deepEqual([...new Set(dates(V, s, c, "", ["photo"]))], [day], `photo in ${date}`);
  }
});

test("NC-07 my words win over the chat's day, counted from the send", t => {
  const V = at(t, "2027-01-01T00:05"), s = V.seed();
  const older = chat(70, "2026-12-20"), today = chat(71, "2027-01-01"), started = chat(72, "");
  for (const c of [older, today, started]) {
    for (const text of ["I had dal yesterday", "Yesterday I had dal"]) assert.deepEqual(dates(V, s, c, text), ["2026-12-31"], `${text} in ${c.date}`);
    for (const text of ["I had dal today", "I had dal just now", "I had dal this morning", "I just had dal", "Just ate dal", "I just drank 200 ml water"])
      assert.deepEqual(dates(V, s, c, text), ["2027-01-01"], `${text} in ${c.date}`);
  }
  for (const text of ["i just had milk", "just ate 2 roti", "just drank water"]) assert.equal(V.saysJustNow(text), true, text);
  for (const text of ["milk", "just a roti", "had just one roti"]) assert.equal(V.saysJustNow(text), false, text);
});

test("NC-08 DC-13 each meal's usual time, and 12:00 when the meal is unknown", t => {
  const V = at(t, "2026-12-22T00:05");
  for (const [meal, time] of [["Breakfast", "08:30"], ["Lunch", "13:30"], ["Snack", "17:00"], ["Dinner", "20:30"], ["", "12:00"], [undefined, "12:00"]])
    assert.equal(V.usualTime(meal), time, String(meal));
});

test("NC-08 a stated time is that clock time on the past chat's day", t => {
  const V = at(t, "2026-12-22T00:10"), s = V.seed(), c = chat(70, "2026-12-21");
  for (const time of ["23:30", "00:20", "01:00"]) assert.deepEqual(filed(V, s, c, `I had dal at ${time}`).map(r => [r.date, r.time]), [["2026-12-21", time]]);
});

test("NC-08 food with no time in a past chat gets the meal's usual time", t => {
  const V = at(t, "2026-12-22T00:10"), s = V.seed(), c = chat(70, "2026-12-21");
  for (const [meal, time] of [["breakfast", "08:30"], ["lunch", "13:30"], ["dinner", "20:30"]])
    assert.deepEqual(filed(V, s, c, `I had dal for ${meal}`).map(r => [r.date, r.time]), [["2026-12-21", time]], meal);
});

test("NC-08 a drink with no time in a past chat gets 12:00", t => {
  const V = at(t, "2026-12-22T00:10"), s = V.seed();
  assert.deepEqual(filed(V, s, chat(70, "2026-12-21"), "200 ml water").map(r => [r.date, r.time]), [["2026-12-21", "12:00"]]);
});

test("NC-08 in today's chat a time still to come is asked about, not filed ahead of now", t => {
  const V = at(t, "2026-12-22T00:10"), s = V.seed(), c = chat(70, "2026-12-22");
  const ahead = filed(V, s, c, "I had dal at 23:30").filter(r => `${r.date}T${r.time}` > "2026-12-22T00:10");
  assert.deepEqual(ahead, []);
});

test("DC-13 food just eaten, with no time given, is filed at now", t => {
  const V = at(t, "2026-12-22T00:10"), s = V.seed();
  assert.deepEqual(filed(V, s, chat(70, "2026-12-22"), "I just had dal").map(r => [r.date, r.time]), [["2026-12-22", "00:10"]]);
});

test("NC-09 a chat dated after today files today and its note says today's date", t => {
  const V = at(t, "2026-12-31T22:00"), s = V.seed();
  for (const date of ["2027-01-01", "2027-06-01"]) {
    const c = chat(70, date);
    assert.deepEqual([V.chatFoodDay(c), V.chatNoteDay(c)], ["2026-12-31", "2026-12-31"], date);
    assert.deepEqual(dates(V, s, c, "I had dal"), ["2026-12-31"]);
  }
  s.chats.push(chat(70, "2027-01-01", [said("2027-01-01", "00:10")])); s.dayChat = 70;
  assert.ok(screen(V, s).includes("Adding to Thu, 31 Dec"));
});

test("NC-09 after the clock goes back a day, today's chat is current again", t => {
  const V = at(t, "2027-01-01T00:30");
  assert.equal(V.refreshDay(local("2026-12-31T22:30")), true);
  assert.equal(V.today, "2026-12-31");
  assert.equal(V.chatFoodDay(chat(70, "2027-01-01")), "2026-12-31");
  assert.equal(V.chatNoteDay(chat(71, "2026-12-31")), "");
});

test("NC-11 a question about my total is about the chat's day, and about today when I say today", t => {
  const V = at(t, "2026-12-22T00:10"), s = V.seed();
  s.drinks = []; s.foodLog = [food({ date: "2026-12-21", kcal: 300, p: 9 }), food({ id: 902, date: "2026-12-22", kcal: 77, p: 1 })];
  const answer = (date, text) => V.responseTo(text, [], chat(70, date), s).text;
  assert.match(answer("2026-12-21", "what is my total"), /\b300 kcal/);
  assert.match(answer("2026-12-22", "what is my total"), /\b77 kcal/);
  assert.match(answer("", "what is my total"), /\b77 kcal/);
  assert.match(answer("2026-12-21", "what is my total today"), /\b77 kcal/);
});

test("NC-14 the note and Go to today show on every past chat and only there", t => {
  const V = at(t, "2027-01-01T00:00"), s = V.seed();
  for (const [date, note] of [["2026-12-31", "Adding to Thu, 31 Dec"], ["2026-12-01", "Adding to Tue, 1 Dec"], ["2027-01-01", ""], ["", ""]]) {
    for (const messages of [[], [said("2026-12-31", "12:00")]]) {
      s.chats = s.chats.filter(c => c.id !== 70).concat(chat(70, date, messages)); s.dayChat = 70;
      const seen = screen(V, s);
      assert.deepEqual(seen.filter(w => NOTE.test(w)), note ? [note] : [], `${date} with ${messages.length}`);
      assert.equal(seen.includes("Go to today"), Boolean(note), date);
    }
  }
});

test("NC-14 the note appears on an open chat when its day ends", t => {
  const V = at(t, "2026-12-31T23:59"), s = V.seed(), open = s.chats.find(c => c.id === s.dayChat);
  assert.equal(V.chatNoteDay(open), "");
  V.refreshDay(local("2027-01-01T00:00"));
  assert.equal(V.chatNoteDay(open), "2026-12-31");
});

test("NC-15 text and photos come along only when today's draft is empty", t => {
  const V = at(t, "2026-12-22T00:05");
  const mine = [draft({ composer: "one more roti" }), draft({ photos: ["photo"] }), draft({ composer: "this", photos: ["photo"] })];
  for (const d of mine) {
    assert.equal(V.draftGoesToToday(d, draft()), true);
    assert.equal(V.draftGoesToToday(d, undefined), true, "today's chat never typed in");
    assert.equal(V.draftGoesToToday(d, draft({ composer: " " })), true, "blanks are empty");
    for (const other of [draft({ composer: "x" }), draft({ photos: ["other"] }), draft({ change: strip })]) assert.equal(V.draftGoesToToday(d, other), false);
  }
});

test("NC-15 a draft with an attached entry or a correction stays, with or without words", t => {
  const V = at(t, "2026-12-22T00:05");
  for (const composer of ["", "make it half"]) for (const tied of [{ change: strip }, { replaces: 1 }, { change: strip, photos: ["photo"] }])
    assert.equal(V.draftGoesToToday(draft({ composer, ...tied }), draft()), false, JSON.stringify(tied));
});

test("NC-17 yesterday's newest open card, food or drink, and no other day's", t => {
  const V = at(t, "2027-01-01T00:05");
  const y = (...messages) => chat(70, "2026-12-31", messages), open = card("2026-12-31", "21:00"), done = card("2026-12-31", "21:10", { resolution: "saved" });
  const index = (...chats) => V.unsavedYesterday(chats)?.index ?? null;
  assert.deepEqual([V.unsavedYesterday([y(open)]).date, index(y(open))], ["2026-12-31", 0]);
  assert.equal(index(y(open, open, said("2026-12-31", "21:05"), done)), 1, "the newest that is still open");
  assert.equal(index(y(card("2026-12-31", "21:00", { foods: [], drinks: [{ id: 1, name: "Invented chaas", amount: 200 }] }))), 0, "a drink card");
  assert.equal(index(y(card("2027-01-01", "00:02"))), 0, "a card that arrived after midnight");
  assert.equal(index(y(done)), null);
  assert.equal(index(y(card("2026-12-31", "21:00", { resolution: "discarded" }))), null);
  assert.equal(index(chat(71, "2026-12-30", [open])), null, "two days ago");
  assert.equal(index(chat(72, "", [open])), null, "a started chat");
  assert.equal(index(chat(73, "2027-01-01", [open])), null, "today's own card");
  assert.equal(index(), null);
});

test("NC-17 the line shows in today's empty chat only, and goes once today's chat is used", t => {
  const V = at(t, "2027-01-01T00:05"), s = V.seed(), today = s.dayChat;
  s.chats = [s.chats.find(c => c.id === today), chat(70, "2026-12-31", [card("2026-12-31", "21:00")]), chat(71, "")];
  const line = () => screen(V, s).filter(w => LEFT.test(w));
  assert.deepEqual(line(), ["Thu, 31 Dec has food not saved"]);
  s.dayChat = 71; assert.deepEqual(line(), [], "a started chat");
  s.dayChat = 70; assert.deepEqual(line(), [], "the chat with the card");
  s.dayChat = today; s.chats[0].messages.push(said("2027-01-01", "00:06")); assert.deepEqual(line(), [], "today's chat is used");
});

test("NC-19 a drink saved after midnight takes the time its editor was opened", t => {
  const V = at(t, "2027-01-01T00:01");
  assert.equal(V.newDrinkTime("2026-12-31", "2026-12-31", "23:59"), "23:59");
});

// ---- In the browser, as a user ----

const KEY = "ahaarly-figma-preview-v1";
const options = { skip: !(chromium && fs.existsSync(chromium.executablePath())) && "No browser installed", timeout: 90000 };
// `prepare` runs against the seeded state `d`, with `chat` its open day chat, before the app loads it.
async function preview(t, start, prepare = "") {
  const server = spawn("python3", ["-u", path.join(__dirname, "serve.py"), "--port", "0"], { stdio: ["ignore", "pipe", "ignore"] });
  t.after(() => server.kill());
  const url = await new Promise((resolve, reject) => {
    server.stdout.on("data", d => { const m = String(d).match(/http:\/\/127\.0\.0\.1:\d+/); if (m) resolve(`${m[0]}/`); });
    server.on("exit", () => reject(new Error("preview server did not start")));
  });
  const browser = await chromium.launch({ headless: true });
  t.after(() => browser.close());
  const context = await browser.newContext({ viewport: { width: 1280, height: 1200 }, reducedMotion: "reduce", timezoneId: "Asia/Kolkata" });
  const clock = text => context.clock.setFixedTime(new RealDate(`${text}:00+05:30`));
  await clock(start);
  const page = await context.newPage();
  page.setDefaultTimeout(8000);
  await page.goto(url);
  await page.evaluate(([key, src]) => {
    const d = Ahaarly.seed(); d.signed = true; d.settings.key = true;
    new Function("d", "chat", src)(d, d.chats.find(c => c.id === d.dayChat));
    localStorage.setItem(key, JSON.stringify(d));
  }, [KEY, prepare]);
  await page.reload();
  const app = page.locator("#app"), button = name => app.getByRole("button", { name, exact: true });
  const u = {
    page, app, button, box: app.getByRole("textbox", { name: "Message Ahaarly" }), menu: app.getByRole("dialog"),
    row: name => u.menu.getByRole("button", { name }),
    openMenu: async () => { await button("Menu").click(); await u.menu.waitFor(); },
    openChat: async name => { await u.openMenu(); await u.row(name).first().click(); await u.menu.waitFor({ state: "hidden" }); await u.box.waitFor(); },
    reopen: async text => { await clock(text); await page.reload(); await u.box.waitFor(); },
    look: async text => { await clock(text); await page.evaluate(() => document.dispatchEvent(new Event("visibilitychange"))); },
    header: async () => (await app.locator("header").first().innerText()).replace(/\s+/g, " "),
    gone: locator => locator.first().waitFor({ state: "hidden" }),
    send: async text => { await u.box.fill(text); await button("Send").click(); },
    // The dates on the newest card of the open chat, once there is one.
    cardDates: async () => {
      const read = key => {
        const s = JSON.parse(localStorage.getItem(key)), m = s.chats.find(c => c.id === s.dayChat)?.messages.at(-1);
        return m?.proposal ? [...m.proposal.foods || [], ...m.proposal.drinks || []].map(r => r.date) : null;
      };
      await page.waitForFunction(read, KEY);
      return page.evaluate(read, KEY);
    },
  };
  await u.box.waitFor();
  return u;
}
const openCard = `chat.messages.push({ role: "user", text: "invented dinner", date: d.date, time: "21:30" },
  { role: "assistant", text: "Check this.", date: d.date, time: "21:31", proposal: { foods: [${JSON.stringify(food())}], drinks: [] } });`;
const savedCard = `d.foodLog.push({ ...${JSON.stringify(food())}, synced: true });
  chat.messages.push({ role: "user", text: "invented dinner", date: d.date, time: "21:30" },
    { role: "assistant", text: "", date: d.date, time: "21:31", saved: { foods: [901], drinks: [] } });`;

test("NC-02 NC-03 NC-18 after two unused days only today's empty row is left, with no actions", options, async t => {
  const u = await preview(t, "2026-12-21T21:00");
  await u.reopen("2026-12-22T08:00");
  await u.reopen("2026-12-23T00:00");
  assert.match(await u.header(), /Today.*23 Dec/);
  await u.openMenu();
  const today = u.row(/^Today, 23 Dec/);
  await today.waitFor();
  assert.equal(await u.row(/^(Today|Today.s chat|New chat), .*2[12] Dec/).count(), 0, "no row for an unused day");
  const first = await u.row(/ Dec 2026/).first();
  assert.match(await first.getAttribute("aria-label") || await first.innerText(), /Today/, "today is first");
  await today.click({ button: "right" });
  await u.page.waitForTimeout(400);
  assert.equal(await u.app.getByRole("button", { name: /^(Rename|Delete chat)$/ }).count(), 0);
});

test("NC-06 NC-14 the same words go to yesterday in yesterday's chat and to today in a new one", options, async t => {
  const u = await preview(t, "2026-12-22T00:05");
  await u.openChat(/^Lunch and water,/);
  await u.app.getByText("Adding to Mon, 21 Dec").first().waitFor();
  await u.send("I had dal");
  assert.deepEqual([...new Set(await u.cardDates())], ["2026-12-21"]);
  await u.app.getByText("Adding to Mon, 21 Dec").first().waitFor();
  await u.openMenu();
  await u.button("New chat").click();
  await u.gone(u.app.getByText(/^Adding to /));
  await u.send("I had dal");
  assert.deepEqual([...new Set(await u.cardDates())], ["2026-12-22"]);
  assert.equal(await u.button("Go to today").count(), 0);
});

test("NC-15 a draft comes along once; with words in both chats each keeps its own", options, async t => {
  const u = await preview(t, "2026-12-22T00:05");
  const value = () => u.box.inputValue();
  await u.openChat(/^Lunch and water,/);
  await u.box.fill("one invented roti");
  await u.button("Go to today").click();
  await u.gone(u.button("Go to today"));
  assert.match(await u.header(), /Today/);
  assert.equal(await value(), "one invented roti");
  await u.openChat(/^Lunch and water,/);
  assert.equal(await value(), "", "it moved, it was not copied");
  await u.box.fill("for yesterday");
  await u.button("Go to today").click();
  await u.gone(u.button("Go to today"));
  assert.equal(await value(), "one invented roti");
  await u.openChat(/^Lunch and water,/);
  assert.equal(await value(), "for yesterday");
});

test("NC-04 DC-20 an attached entry with no words holds yesterday's chat past midnight", options, async t => {
  const u = await preview(t, "2026-12-21T23:50", savedCard);
  await u.button("Change...").last().click();
  const attached = u.app.getByLabel("Changing Invented khichdi", { exact: true });
  await attached.waitFor();
  await u.look("2026-12-22T00:01");
  await u.app.getByText("Adding to Mon, 21 Dec").first().waitFor();
  await u.page.waitForTimeout(500);
  assert.ok(await attached.isVisible(), "the strip is still in front of me");
});

test("NC-04 words typed at 23:59 hold the chat until I clear them", options, async t => {
  const u = await preview(t, "2026-12-21T23:50", savedCard);
  await u.box.fill("half an invented dosa");
  await u.look("2026-12-22T00:00");
  await u.app.getByText("Adding to Mon, 21 Dec").first().waitFor();
  assert.equal(await u.box.inputValue(), "half an invented dosa");
  await u.box.fill("");
  await u.look("2026-12-22T00:02");
  await u.gone(u.app.getByText("Adding to Mon, 21 Dec"));
  assert.match(await u.header(), /Today.*22 Dec/);
  assert.equal(await u.app.getByText("invented dinner").count(), 0, "today's chat is a new one");
});

test("NC-17 the line opens yesterday's card, and is gone once the card is discarded", options, async t => {
  const u = await preview(t, "2026-12-21T22:00", openCard);
  await u.reopen("2026-12-22T00:05");
  const line = u.button("Mon, 21 Dec has food not saved");
  await line.click();
  await u.app.getByRole("dialog").getByText("Invented khichdi").first().waitFor(); // its review opens with it
  await u.page.keyboard.press("Escape");
  await u.app.getByRole("dialog").waitFor({ state: "hidden" });
  await u.app.getByText("Adding to Mon, 21 Dec").first().waitFor();
  await u.button("Discard").last().click();
  await u.button("Go to today").click();
  await u.gone(u.button("Go to today"));
  await line.waitFor({ state: "hidden", timeout: 20000 }); // Discard can be undone for a while
});

test("NC-18 deleting today's used chat leaves a new empty one in its place", options, async t => {
  const u = await preview(t, "2026-12-22T09:00", openCard + `chat.title = "Invented supper";`);
  await u.app.getByText("invented dinner").first().waitFor();
  await u.openMenu();
  await u.row(/^Invented supper,/).first().click({ button: "right" });
  await u.button("Delete chat").last().click();
  await u.button("Delete").last().click();
  await u.gone(u.app.getByText("invented dinner"));
  assert.match(await u.header(), /Today.*22 Dec/);
  if (!await u.menu.count()) await u.openMenu();
  await u.row(/^Today, 22 Dec/).waitFor();
  assert.equal(await u.row(/^Invented supper,/).count(), 0);
});

test("NC-14 on a small phone with large text the note and its button fit, in light and dark", options, async t => {
  const u = await preview(t, "2026-12-22T00:05");
  await u.openChat(/^Lunch and water,/);
  await u.page.locator("#preview-size").selectOption("360", { force: true });
  await u.page.locator("#preview-text").selectOption("large", { force: true });
  for (const theme of ["light", "dark"]) {
    await u.page.locator("#preview-theme").selectOption(theme, { force: true });
    const phone = await u.app.boundingBox(), box = await u.box.boundingBox();
    for (const part of [u.app.getByText("Adding to Mon, 21 Dec").first(), u.button("Go to today")]) {
      const b = await part.boundingBox();
      assert.ok(b && b.x >= phone.x - 1 && b.x + b.width <= phone.x + phone.width + 1, `${theme}: inside the screen`);
      assert.ok(b.y + b.height <= box.y + 1, `${theme}: above the message box`);
    }
  }
});
