"use strict";
// Change as a reply: FU-03, FU-08..FU-13, QE-08 and DC-20, from the user's side, written from the spec only.
// The first half calls the public functions; the second half drives the preview in a browser and is
// skipped where none is installed. All foods are invented.
const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const { spawn } = require("node:child_process");
const V = require("./views.js");

let chromium;
try { ({ chromium } = require("../backend/tests/e2e/node_modules/playwright")); } catch { /* no browser here */ }
const options = { skip: !(chromium && fs.existsSync(chromium.executablePath())) && "No browser installed", timeout: 60000 };

const KEY = "ahaarly-figma-preview-v1";
const ID = "3f2b8c1e-9a4d-4c7e-8f10-2b3c4d5e6f70", ID2 = "0191c8a0-9a4d-7c7e-8f10-2b3c4d5e6f71";
const REF = "\n\nSelected entry reference(s): ";
const LONG = "Invented slow cooked ragi and jaggery festival pudding with roasted seeds and a very long name";
const reason = title => `${title} is no longer in your log. Remove it to send this as a new message.`;
const REASONS = "These items are no longer in your log. Remove them to send this as a new message.";
const walk = n => Array.isArray(n) ? n.flatMap(walk) : n && typeof n === "object" ? [n, ...walk(n.children)] : [];
const user = (text, extra) => ({ role: "user", text, ...extra });
const food = (id, name, extra) => ({ id, name, amount: 2, unit: "piece", meal: "Lunch", time: "13:05", date: V.today,
  kcal: 240, p: 8, c: 44, f: 4, fiber: 6, synced: true, ...extra });

// ---- Public functions ----

test("FU-08 the title is the name, or the first name and how many more", () => {
  assert.equal(V.changeTitle(["Invented pak"]), "Invented pak");
  assert.equal(V.changeTitle(["Roti", "Dal"]), "Roti and 1 more");
  assert.equal(V.changeTitle(["Roti", "Dal", "Rice"]), "Roti and 2 more");
  assert.equal(V.changeTitle(["Roti", "Dal", "Rice", "Tea"]), "Roti and 3 more");
  assert.equal(V.changeTitle(["Roti", "Roti"]), "Roti and 1 more", "the same name twice is still two entries");
  assert.equal(V.changeTitle([LONG]), LONG, "the whole name; the line shortens it on screen");
});

test("FU-08 FU-10 the strip follows the log: current names, none gone, some gone, all gone", () => {
  const log = [food(1, "Invented pak"), food(2, "Invented dal"), food(3, "Invented rice")];
  const strip = (ids, foods = log, title = "Invented pak") => V.changeStrip({ ids, title }, foods);
  assert.equal(strip([1]).title, "Invented pak");
  assert.ok(!strip([1]).gone);
  assert.equal(strip([1, 2, 3]).title, "Invented pak and 2 more");
  const first = strip([1, 2, 3], log.slice(1));
  assert.deepEqual([first.title, first.ids, Boolean(first.gone)], ["Invented dal and 1 more", [2, 3], false]);
  assert.equal(strip([1, 2, 3], log.slice(2)).title, "Invented rice", "one left reads as one");
  assert.equal(strip([1], []).gone, reason("Invented pak"));
  assert.equal(strip([1, 2], [], "Invented pak and 1 more").gone, REASONS);
  assert.ok(!strip([1]).gone, "Undo puts it back");
});

test("FU-10 an entry edited or moved to another day stays attached with its current name", () => {
  const moved = [food(1, "Invented pak, ghee", { amount: 5, date: V.addDate(V.today, -9), meal: "Dinner" })];
  const strip = V.changeStrip({ ids: [1], title: "Invented pak" }, moved);
  assert.deepEqual([strip.title, strip.ids, Boolean(strip.gone)], ["Invented pak, ghee", [1], false]);
});

test("FU-10 another entry with the same name does not stand in for the removed one", () => {
  assert.equal(V.changeStrip({ ids: [1], title: "Invented pak" }, [food(2, "Invented pak")]).gone, reason("Invented pak"));
});

test("FU-11 Retry names what is gone", () => {
  assert.equal(V.changeGoneOnRetry({ ids: [1], title: "Invented pak" }), "Invented pak is no longer in your log.");
  assert.equal(V.changeGoneOnRetry({ ids: [1, 2], title: "Invented pak and 1 more" }), "These items are no longer in your log.");
});

test("FU-12 an old message shows the name and my words, for one ID and several", () => {
  for (const ids of [ID, `${ID}, ${ID2}`]) {
    const message = user(`Change the Invented pak: make it 2${REF}${ids}`);
    assert.equal(V.shownChange(message).title, "Invented pak");
    assert.equal(V.ownWords(message), "make it 2");
    assert.equal(V.messageCopy(message), "make it 2");
  }
});

test("FU-12 no name reads Logged items", () => {
  const message = user(`Change it was yesterday${REF}${ID}, ${ID2}`);
  assert.equal(V.shownChange(message).title, "Logged items");
  assert.equal(V.ownWords(message), "it was yesterday");
});

test("FU-12 no words, words after the IDs, several lines and a colon in the name or words", () => {
  const words = text => { const m = user(text); return [V.shownChange(m)?.title, V.ownWords(m).replace(/\s+/g, " ").trim()]; };
  assert.deepEqual(words(`Change the Invented pak: ${REF}${ID}`), ["Invented pak", ""]);
  assert.deepEqual(words(`Change the Invented pak: make it 2${REF}${ID} and the rice too`), ["Invented pak", "make it 2 and the rice too"]);
  assert.deepEqual(words(`Change the Invented pak: ${REF}${ID}\nmake it 2`), ["Invented pak", "make it 2"]);
  assert.deepEqual(words(`Change the Invented pak: one\ntwo${REF}${ID}`), ["Invented pak", "one two"]);
  assert.deepEqual(words(`Change the Invented pak: note: half${REF}${ID}`), ["Invented pak", "note: half"]);
  assert.deepEqual(words(`Change the 7:30 snack: half${REF}${ID}`), ["7:30 snack", "half"]);
});

test("FU-12 an old message whose 'Change' start I had rewritten still shows no ID", () => {
  const message = user(`please make that pak 2${REF}${ID}`);
  assert.ok(!V.ownWords(message).includes(ID), `shown: ${V.ownWords(message)}`);
  assert.equal(V.ownWords(message), "please make that pak 2");
  assert.equal(V.shownChange(message)?.title, "Logged items");
});

test("FU-12 a near miss shows as typed", () => {
  for (const text of [
    "Change the Invented pak: make it 2",
    `Change the Invented pak: make it 2\n\nselected entry reference(s): ${ID}`,
    `Change the Invented pak: make it 2\n\nSelected entry references: ${ID}`,
    `Change the Invented pak: make it 2${REF}`,
    `Change the Invented pak: make it 2${REF}the second one`,
    `Change the Invented pak: make it 2${REF}${ID.slice(0, -1)}`,
    "Changing Invented pak",
    "Change to Invented pak",
  ]) {
    assert.equal(V.shownChange(user(text)), null, text);
    assert.equal(V.ownWords(user(text)), text);
    assert.equal(V.withoutReference(text), text);
  }
});

test("FU-12 a search excerpt hides only the reference part", () => {
  const text = V.withoutReference(`Change the Invented pak: make it 2${REF}${ID}, ${ID2}`);
  assert.equal(text.trim(), "Change the Invented pak: make it 2");
  assert.equal(V.withoutReference("make it 2"), "make it 2");
});

test("FU-12 only my messages are cleaned, and cleaning does not change the stored message", () => {
  const text = `Change the Invented pak: make it 2${REF}${ID}`, mine = user(text);
  V.shownChange(mine); V.ownWords(mine); V.messageCopy(mine);
  assert.deepEqual(mine, user(text));
  assert.equal(V.shownChange({ role: "assistant", text }), null);
});

test("FU-09 a typed copy of the app's wording shows no title", () => {
  for (const text of ["Changing Invented pak", "Change to Invented pak: make it 2",
    "These are the logged entries the user chose to change. Correct them with replaces_entry_id.",
    `[{"entry_id":"${ID}","name":"Invented pak"}]`]) {
    assert.equal(V.shownChange(user(text)), null, text);
    assert.equal(V.ownWords(user(text)), text);
  }
});

const turn = message => {
  const s = V.seed(), chat = s.chats.find(c => c.id === s.dayChat);
  chat.messages = [{ date: V.today, time: "13:10", ...message }];
  return walk(V.page(s, { page: "day", data: {}, fields: {}, photos: [], composer: "", dayLimits: {}, chatDrafts: {} }).children)
    .find(n => n.type === "message");
};
const change = { ids: [1], title: "Invented pak" };

test("FU-09 the sent message carries the title and only my words, also with a photo and no words", () => {
  assert.deepEqual([turn(user("make it 2", { change })).change, turn(user("make it 2", { change })).text], ["Invented pak", "make it 2"]);
  const photo = turn(user("", { change, photos: ["assets/demo-meal.webp"] }));
  assert.deepEqual([photo.change, photo.text], ["Invented pak", ""]);
  assert.equal(V.messageCopy(user("make it 2", { change })), "make it 2");
  assert.ok(!turn(user("make it 2")).change, "an ordinary message has no title");
});

test("FU-09 the sent title keeps its name after the entry is renamed or removed", () => {
  assert.equal(turn(user("make it 2", { change: { ids: [-5], title: "Invented pak" } })).change, "Invented pak");
});

const cards = saved => {
  const s = V.seed(), chat = s.chats.find(c => c.id === s.dayChat);
  s.foodLog.push(food(501, "Invented pak"), food(502, "Invented dal"));
  s.drinks.push({ id: 601, name: "Invented chaas", amount: 200, date: V.today, time: "13:05", synced: true });
  chat.messages = [{ role: "assistant", text: "", date: V.today, time: "13:06", saved }];
  return walk(V.page(s, { page: "day", data: {}, fields: {}, photos: [], composer: "", dayLimits: {}, chatDrafts: {} }).children)
    .filter(n => n.label === "Change...").length;
};
test("FU-03 a saved food card has Change...; a card with only drinks has none", () => {
  assert.equal(cards({ foods: [501], drinks: [] }), 1);
  assert.equal(cards({ foods: [501, 502], drinks: [601] }), 1);
  assert.equal(cards({ foods: [], drinks: [601] }), 0);
});

test("QE-08 FU-09 the demo reply corrects the attached entry, also with a newer entry of that name", () => {
  const s = V.seed();
  s.foodLog.push(food(501, "Invented pak", { amount: 1, date: V.addDate(V.today, -20) }), food(777, "Invented pak"));
  for (const words of ["2 roti", "make it 2"]) {
    const rows = V.attachedReply(words, [501], s).proposal?.foods;
    assert.deepEqual(rows?.map(r => [r.id, r.name, r.amount, r.before?.amount]), [[501, "Invented pak", 2, 1]], words);
  }
});

test("FU-09 with several attached: words that fit all change all, a name changes one, otherwise it asks", () => {
  const s = V.seed();
  s.foodLog.push(food(501, "Invented pak"), food(502, "Dal tadka"), food(503, "Invented rice"));
  const ids = [501, 502, 503], changed = words => V.attachedReply(words, ids, s).proposal?.foods.map(r => r.id);
  assert.deepEqual(changed("it was yesterday"), ids);
  assert.deepEqual(changed("make it dinner"), ids);
  assert.ok(V.attachedReply("make it 3", ids, s).choice, "which one is asked");
  assert.deepEqual(changed("the invented rice was half"), [503]);
});

test("FU-09 SK-71 three attached, 'the dal was half' changes only the dal", () => {
  const s = V.seed();
  s.foodLog.push(food(501, "Invented pak"), food(502, "Dal tadka"), food(503, "Invented rice"));
  const reply = V.attachedReply("the dal was half", [501, 502, 503], s);
  assert.deepEqual(reply.proposal?.foods.map(r => [r.id, r.amount]), [[502, 1]], JSON.stringify(reply).slice(0, 200));
});

// ---- In the browser, as a user ----

const PAK = 990501, DAL = 990502, RICE = 990503, TEA = 990504, LONG_ID = 990505;
// Cards in today's chat, oldest first: pak; dal, rice and tea with a drink; the long name.
const prepare = ([key, ids, long, extra]) => {
  const d = Ahaarly.seed(); d.signed = true; d.settings.key = true;
  const entry = (id, name) => ({ id, name, amount: 2, unit: "piece", meal: "Lunch", time: "13:05", date: d.date, kcal: 240, p: 8, c: 44, f: 4, fiber: 6, synced: true });
  const names = ["Invented pak", "Invented dal", "Invented rice", "Invented tea cake", long];
  ids.forEach((id, i) => d.foodLog.push(entry(id, names[i])));
  d.drinks.push({ id: 990601, name: "Invented chaas", amount: 200, date: d.date, time: "13:05", synced: true });
  const saved = (foods, drinks = []) => ({ role: "assistant", text: "", date: d.date, time: "13:06", saved: { foods, drinks } });
  const chat = d.chats.find(c => c.id === d.dayChat);
  chat.messages = [{ role: "user", text: "invented lunch", date: d.date, time: "13:05" },
    saved([ids[0]]), saved([ids[1], ids[2], ids[3]], [990601]), saved([ids[4]])];
  if (extra) new Function("d", "chat", extra)(d, chat);
  localStorage.setItem(key, JSON.stringify(d));
};

async function open(t, { extra = "", width = 1280 } = {}) {
  const server = spawn("python3", ["-u", path.join(__dirname, "serve.py"), "--port", "0"], { stdio: ["ignore", "pipe", "ignore"] });
  t.after(() => server.kill());
  const url = await new Promise((resolve, reject) => {
    server.stdout.on("data", d => { const m = String(d).match(/http:\/\/127\.0\.0\.1:\d+/); if (m) resolve(`${m[0]}/`); });
    server.on("exit", () => reject(new Error("preview server did not start")));
  });
  const browser = await chromium.launch({ headless: true });
  t.after(() => browser.close());
  const page = await (await browser.newContext({ viewport: { width, height: 1200 }, reducedMotion: "reduce" })).newPage();
  page.setDefaultTimeout(6000);
  const errors = [];
  page.on("pageerror", e => errors.push(e.message));
  await page.goto(url);
  await page.evaluate(prepare, [KEY, [PAK, DAL, RICE, TEA, LONG_ID], LONG, extra]);
  await page.reload();
  const app = page.locator("#app");
  const button = name => app.getByRole("button", { name, exact: true });
  const u = {
    page, app, button, errors,
    composer: app.locator('textarea[name="composer"]'),
    // Cards are numbered from the oldest: 0 pak, 1 dal + rice + tea cake, 2 the long name.
    change: async card => { await button("Change...").nth(card).click(); },
    strip: title => app.getByLabel(`Changing ${title}`, { exact: true }),
    strips: () => app.locator('[aria-label^="Changing "]:visible').count(),
    close: title => button(`Remove ${title} from this message`),
    sent: title => app.getByLabel(`Change to ${title}`),
    canSend: async () => { const send = button("Send").filter({ visible: true }); return await send.count() > 0 && await send.first().isEnabled(); },
    state: () => page.evaluate(key => JSON.parse(localStorage.getItem(key)), KEY),
    messages: async () => { const s = await u.state(); return s.chats.find(c => c.id === s.dayChat).messages; },
    mine: async () => (await u.messages()).filter(m => m.role === "user"),
    connection: value => page.locator("#preview-connections").selectOption(value, { force: true }),
    tab: name => app.getByRole("navigation", { name: "Main" }).getByRole("button", { name, exact: true }).click(),
    remove: async name => {
      await u.tab("Food log");
      await app.getByRole("button", { name: new RegExp(`^Options for ${name}`) }).first().click();
      await button("Remove").click();
      await app.getByRole("dialog").waitFor({ state: "detached" });
    },
    openChat: async title => { await button("Menu").click(); await app.getByRole("button", { name: new RegExp(`^${title},`) }).first().click(); await u.composer.waitFor(); },
    send: async words => { await u.composer.fill(words); await button("Send").click(); },
    fail: async words => { await u.connection("offline"); await u.send(words); await button("Retry").first().waitFor(); await u.connection("working"); },
    photo: async () => { await button("Add attachment").click(); await button("Use sample nutrition label").click(); await u.composer.waitFor(); },
    images: () => app.locator("img:visible").count(),
    noId: async () => assert.doesNotMatch(await app.innerText(), /9905\d\d|Selected entry reference/, "no ID on screen"),
  };
  await u.composer.waitFor();
  return u;
}

const button = (u, name) => u.button(name).last();

test("FU-03 FU-08 FU-13 Change... attaches by name, writes nothing, sends nothing and focuses the composer", options, async t => {
  const u = await open(t), before = (await u.messages()).length;
  await u.change(0);
  await u.strip("Invented pak").waitFor();
  assert.equal(await u.composer.inputValue(), "");
  assert.ok(await u.composer.evaluate(n => n === document.activeElement), "the composer has focus");
  assert.equal(await u.composer.getAttribute("placeholder"), "What should change?");
  assert.equal((await u.messages()).length, before);
  assert.equal(await u.canSend(), false, "FU-09 the strip alone does not enable Send");
  assert.doesNotMatch(await u.strip("Invented pak").innerText(), /\d|kcal|piece/, "no ID, amount, kcal or date");
  await u.noId();
  await u.composer.fill("   ");
  assert.equal(await u.canSend(), false, "spaces are not text");
  await u.composer.fill("make it 3");
  assert.equal(await u.canSend(), true);
  assert.deepEqual(u.errors, []);
});

test("FU-08 another card replaces the strip, the same card keeps it, and text and photos stay", options, async t => {
  const u = await open(t);
  await u.photo();
  await u.composer.fill("half of it");
  const images = await u.images();
  await u.change(0);
  await u.strip("Invented pak").waitFor();
  await u.change(1);
  await u.strip("Invented dal and 2 more").waitFor();
  assert.equal(await u.strips(), 1, "one strip at a time; the drink is not counted");
  await u.change(1);
  assert.equal(await u.strips(), 1);
  assert.ok(await u.composer.evaluate(n => n === document.activeElement));
  assert.equal(await u.composer.inputValue(), "half of it");
  assert.equal(await u.images(), images);
  await u.close("Invented dal and 2 more").click();
  assert.equal(await u.strips(), 0);
  assert.equal(await u.composer.inputValue(), "half of it", "close keeps the text");
  assert.equal(await u.images(), images, "and the photo");
  assert.deepEqual(u.errors, []);
});

test("FU-08 the strip itself is not tappable and adding a photo leaves it alone", options, async t => {
  const u = await open(t);
  await u.change(0);
  const strip = u.strip("Invented pak");
  assert.ok(!await strip.evaluate(n => n.matches("button, a, [role=button], [role=link]")));
  await strip.click({ position: { x: 30, y: 10 } });
  assert.equal(await u.app.getByRole("dialog").count(), 0);
  assert.equal(await u.strips(), 1);
  await u.photo();
  assert.equal(await u.strips(), 1);
  assert.equal(await u.canSend(), true, "a photo is enough to send");
  await u.composer.fill("words");
  await u.composer.fill("");
  assert.equal(await u.strips(), 1, "clearing the text is not closing the strip");
});

test("FU-09 QE-08 2 roti with a strip corrects that entry; the next message has no strip", options, async t => {
  const u = await open(t), logged = (await u.state()).foodLog.length;
  await u.change(0);
  await u.send("3 roti");
  await u.sent("Invented pak").waitFor();
  assert.equal(await u.strips(), 0, "the strip leaves with the text");
  assert.equal(await u.composer.inputValue(), "");
  await button(u, "Review changes").waitFor();
  const messages = await u.messages(), mine = messages.findLast(m => m.role === "user"), rows = messages.at(-1).proposal.foods;
  assert.equal(mine.text, "3 roti", "my words only");
  assert.deepEqual(rows.map(r => [r.id, r.name, r.amount]), [[PAK, "Invented pak", 3]]);
  assert.equal((await u.state()).foodLog.length, logged, "nothing is saved without the review");
  await u.noId();
  const sent = u.sent("Invented pak").first();
  assert.ok(!await sent.evaluate(n => n.matches("button, a")), "the sent title is not a button");
  assert.deepEqual(u.errors, []);
});

test("QE-08 closing the strip makes 3 roti an ordinary entry again", options, async t => {
  const u = await open(t);
  await u.change(0);
  await u.composer.fill("3 roti");
  await u.close("Invented pak").click();
  await u.button("Send").click();
  await button(u, "Review and save").waitFor();
  const rows = (await u.messages()).at(-1).proposal.foods;
  assert.ok(rows.every(r => !r.before && r.id !== PAK), "a new entry, not a correction");
  assert.equal(await u.app.locator('[aria-label^="Change to "]').count(), 0);
});

test("QE-08 a label photo with a strip makes no new food and opens no label editor", options, async t => {
  const u = await open(t);
  await u.change(0);
  await u.photo();
  await u.button("Send").click();
  await u.sent("Invented pak").waitFor();
  await u.page.waitForTimeout(2500);
  assert.equal(await u.app.getByRole("dialog").count(), 0);
  const messages = await u.messages(), mine = messages.findLast(m => m.role === "user");
  assert.equal(mine.text || "", "");
  assert.equal(mine.photos.length, 1);
  const fresh = messages.at(-1).role === "assistant" ? messages.at(-1).proposal?.foods || [] : [];
  assert.ok(fresh.every(r => r.id === PAK), JSON.stringify(fresh).slice(0, 200));
});

test("FU-10 the only entry removed: Send is off with the reason, text stays, closing frees it", options, async t => {
  const u = await open(t);
  await u.change(0);
  await u.composer.fill("make it 3");
  await u.remove("Invented pak");
  await u.tab("Chat");
  await u.app.getByText(reason("Invented pak"), { exact: true }).first().waitFor();
  assert.equal(await u.canSend(), false);
  assert.equal(await u.composer.inputValue(), "make it 3");
  await u.composer.press("Enter"); await u.composer.press("Control+Enter");
  assert.equal((await u.mine()).length, 1, "the keyboard does not send it either");
  await u.close("Invented pak").click();
  assert.equal(await u.app.getByText(reason("Invented pak"), { exact: true }).count(), 0);
  assert.equal(await u.canSend(), true);
});

test("FU-10 Undo in the Food log brings the strip back to normal", options, async t => {
  const u = await open(t);
  await u.change(0);
  await u.composer.fill("make it 3");
  await u.remove("Invented pak");
  await u.page.locator("#toast").getByRole("button", { name: "Undo" }).click();
  await u.tab("Chat");
  await u.strip("Invented pak").waitFor();
  assert.equal(await u.app.getByText(/no longer in your log/).count(), 0);
  assert.equal(await u.canSend(), true);
});

test("FU-10 some gone: they are left out and the title follows; all gone uses the plural", options, async t => {
  const u = await open(t);
  await u.change(1);
  await u.composer.fill("make it dinner");
  await u.remove("Invented dal");
  await u.tab("Chat");
  await u.strip("Invented rice and 1 more").waitFor();
  assert.equal(await u.canSend(), true);
  await u.remove("Invented rice");
  await u.tab("Chat");
  await u.strip("Invented tea cake").waitFor();
  await u.remove("Invented tea cake");
  await u.tab("Chat");
  await u.app.getByText(REASONS, { exact: true }).first().waitFor();
  assert.equal(await u.canSend(), false);
});

test("FU-11 Retry sends the same entry again", options, async t => {
  const u = await open(t);
  await u.change(0);
  await u.fail("make it 3");
  assert.equal(await u.sent("Invented pak").count(), 1, "the title shows from the moment it is sent");
  await u.button("Retry").first().click();
  await button(u, "Review changes").waitFor();
  const messages = await u.messages();
  assert.equal(messages.filter(m => m.role === "user").length, 2, "no second copy");
  assert.deepEqual(messages.at(-1).proposal.foods.map(r => [r.id, r.amount]), [[PAK, 3]]);
});

test("FU-11 Retry with the entry gone does not send and offers Edit and Discard", options, async t => {
  const u = await open(t);
  await u.change(0);
  await u.fail("make it 3");
  await u.remove("Invented pak");
  await u.tab("Chat");
  const before = (await u.messages()).length;
  const retry = u.button("Retry");
  if (await retry.count()) await retry.first().click();
  await u.app.getByText("Invented pak is no longer in your log.", { exact: true }).first().waitFor();
  await u.page.waitForTimeout(1500);
  assert.equal((await u.messages()).length, before, "no reply");
  assert.ok(await u.button("Edit").first().isVisible());
  assert.ok(await u.button("Discard").first().isVisible());
  await u.button("Edit").first().click();
  assert.equal(await u.composer.inputValue(), "make it 3");
  assert.equal(await u.strips(), 0, "no strip for an entry that is gone");
});

test("FU-11 Edit brings the strip and words back, and a strip alone is replaced without a question", options, async t => {
  const u = await open(t);
  await u.change(0);
  await u.fail("make it 3");
  await u.change(1);
  await u.strip("Invented dal and 2 more").waitFor();
  await u.button("Edit").first().click();
  await u.strip("Invented pak").waitFor();
  assert.equal(await u.app.getByText("Replace your draft?").count(), 0);
  assert.equal(await u.strips(), 1);
  assert.equal(await u.composer.inputValue(), "make it 3");
});

test("FU-11 Edit over typed text asks first, and Keep draft keeps text and strip", options, async t => {
  const u = await open(t);
  await u.change(0);
  await u.fail("make it 3");
  await u.change(1);
  await u.composer.fill("it was dinner");
  await u.button("Edit").first().click();
  await u.app.getByText("Replace your draft?").waitFor();
  await u.button("Keep draft").click();
  await u.strip("Invented dal and 2 more").waitFor();
  assert.equal(await u.composer.inputValue(), "it was dinner");
  await u.button("Edit").first().click();
  await u.button("Replace").click();
  await u.strip("Invented pak").waitFor();
  assert.equal(await u.composer.inputValue(), "make it 3");
});

const OLD = `chat.messages.push({ role: "user", text: "Change the Invented pak: make it quokka${REF.replaceAll("\n", "\\n")}${ID}", date: d.date, time: "13:20" }, { role: "assistant", text: "Done.", date: d.date, time: "13:20" });`;

test("FU-12 an old message shows the name and words, never the ID, also in chat search", options, async t => {
  const u = await open(t, { extra: OLD });
  assert.equal(await u.sent("Invented pak").count(), 1);
  const text = await u.app.innerText();
  assert.match(text, /make it quokka/);
  assert.doesNotMatch(text, /Selected entry|3f2b8c1e|Change the Invented pak:/);
  await u.button("Menu").click();
  await u.app.getByRole("dialog").getByRole("button", { name: "Search chats" }).click();
  const search = u.app.getByRole("dialog").getByLabel("Search chats").first();
  await search.fill("quokka");
  await u.app.getByRole("dialog").getByText(/quokka/).first().waitFor();
  assert.doesNotMatch(await u.app.getByRole("dialog").innerText(), /Selected entry|3f2b8c1e/);
  assert.match((await u.mine()).at(-1).text, /Selected entry reference\(s\): 3f2b8c1e/, "the stored message is unchanged");
});

test("FU-09 chat search finds my words, not the attached title", options, async t => {
  const u = await open(t, { extra: `chat.messages.push({ role: "user", text: "make it wombat", change: { ids: [${PAK}], title: "Quokka pudding" }, date: d.date, time: "13:20" });` });
  await u.button("Menu").click();
  const menu = u.app.getByRole("dialog"), search = menu.getByLabel("Search chats").first();
  await menu.getByRole("button", { name: "Search chats" }).click();
  await search.fill("wombat");
  await menu.getByText(/wombat/).first().waitFor();
  await search.fill("Quokka pudding");
  await menu.getByText(/wombat/).first().waitFor({ state: "hidden" });
  assert.equal(await menu.getByText(/Quokka/).count(), 0);
});

test("DC-20 the strip belongs to its chat, alone or with text, and comes back", options, async t => {
  const u = await open(t);
  await u.change(0);
  await u.openChat("Lunch and water");
  assert.equal(await u.strips(), 0, "another chat shows its own draft");
  await u.change(0);
  await u.strip("Roti and 1 more").waitFor();
  await u.openChat("Today's chat");
  await u.strip("Invented pak").waitFor();
  assert.equal(await u.strips(), 1);
  await u.composer.fill("make it 3");
  await u.tab("Profile");
  await u.tab("Chat");
  await u.strip("Invented pak").waitFor();
  assert.equal(await u.composer.inputValue(), "make it 3");
  await u.openChat("Lunch and water");
  await u.strip("Roti and 1 more").waitFor();
  assert.equal(await u.composer.inputValue(), "");
});

test("DC-20 after a reload the strip is there whenever the draft text is", options, async t => {
  const u = await open(t);
  await u.change(0);
  await u.composer.fill("make it 3");
  await u.page.reload();
  await u.composer.waitFor();
  const text = await u.composer.inputValue();
  assert.equal(await u.strips(), text ? 1 : 0, `draft text after the reload: "${text}"`);
});

test("FU-13 a long name at large text on a small screen stays on one line with a 48px close button", options, async t => {
  const u = await open(t);
  for (const theme of ["light", "dark"]) {
    await u.page.locator("#preview-theme").selectOption(theme, { force: true });
    for (const text of ["normal", "large"]) {
      await u.page.locator("#preview-size").selectOption("360", { force: true });
      await u.page.locator("#preview-text").selectOption(text, { force: true });
      await u.change(2);
      const strip = u.strip(LONG), where = `${theme} ${text}`;
      await strip.waitFor();
      const close = await u.close(LONG).boundingBox(), device = await u.page.locator(".preview-device").boundingBox(), field = await u.composer.boundingBox();
      assert.ok(close.width >= 47.5 && close.height >= 47.5, `${where}: ${close.width} x ${close.height}`);
      assert.ok(close.x + close.width <= device.x + device.width + 1, `${where}: the close button is on screen`);
      const lines = await strip.evaluate((n, name) => {
        const walker = document.createTreeWalker(n, NodeFilter.SHOW_TEXT);
        while (walker.nextNode()) if (walker.currentNode.textContent.includes(name.slice(0, 20))) {
          const range = document.createRange(); range.selectNodeContents(walker.currentNode);
          return { rows: new Set([...range.getClientRects()].map(r => Math.round(r.top))).size, overflow: getComputedStyle(walker.currentNode.parentElement).textOverflow };
        }
        return null;
      }, LONG);
      assert.deepEqual(lines, { rows: 1, overflow: "ellipsis" }, where);
      assert.ok(close.y + close.height <= field.y + 1, `${where}: the strip is above the text field`);
    }
  }
  assert.deepEqual(u.errors, []);
});
