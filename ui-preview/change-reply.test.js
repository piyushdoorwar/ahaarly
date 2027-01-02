"use strict";
// FU-03, FU-08..FU-12, SK-70, QE-08: Change... attaches the entry like a chat reply.
const test = require("node:test"), assert = require("node:assert/strict");
const V = require("./views.js");
const walk = n => Array.isArray(n) ? n.flatMap(walk) : n && typeof n === "object" ? [n, ...walk(n.children)] : [];
const ID = "01a2d28a-a58e-71a7-a9be-586a1c13da30", ID2 = ID.slice(0, -1) + "1";
const ui = extra => ({ page: "day", data: {}, fields: {}, photos: [], composer: "", dayLimits: {}, chatDrafts: {}, ...extra });
const log = [{ id: 1, name: "Roti", amount: 2, unit: "piece", kcal: 240, p: 6, c: 44, f: 4, fiber: 6, meal: "Lunch", date: V.today, time: "13:00" },
  { id: 2, name: "Dal tadka", amount: 1, unit: "bowl", kcal: 220, p: 11, c: 28, f: 7, fiber: 7, meal: "Lunch", date: V.today, time: "13:00" },
  { id: 3, name: "Roti", amount: 1, unit: "piece", kcal: 120, p: 3, c: 22, f: 2, fiber: 3, meal: "Dinner", date: V.today, time: "20:00" }];

test("FU-08 FU-10 the strip follows the log by name and never shows an ID", () => {
  assert.equal(V.changeStrip(null, log), null);
  assert.deepEqual(V.changeStrip({ ids: [1, 2, 3], title: "old" }, log), { ids: [1, 2, 3], title: "Roti and 2 more", gone: "" });
  assert.deepEqual(V.changeStrip({ ids: [2, 9], title: "old" }, log), { ids: [2], title: "Dal tadka", gone: "" });
  assert.equal(V.changeStrip({ ids: [9], title: "Mysore pak" }, log).gone, "Mysore pak is no longer in your log. Remove it to send this as a new message.");
  assert.match(V.changeStrip({ ids: [8, 9], title: "x" }, log).gone, /^These items/);
  assert.equal(V.composerSendReason(true, false, true, "Gone."), "Gone.");
});
test("SK-70 QE-08 the attached entry changes, also when a newer one has its name", () => {
  const state = { foodLog: log };
  const edit = V.attachedReply("3 roti", [1], state).proposal.foods;
  assert.deepEqual(edit.map(f => [f.id, f.amount, f.before.amount]), [[1, 3, 2]]);
  assert.deepEqual(V.attachedReply("the dal tadka was half", [1, 2], state).proposal.foods.map(f => [f.id, f.amount]), [[2, 0.5]]);
  assert.deepEqual(V.attachedReply("it was yesterday", [1, 2], state).proposal.foods.map(f => f.id), [1, 2]);
  assert.equal(V.attachedReply("make it 2", [1, 2], state).choice.options.length, 2);
  assert.deepEqual(V.attachedReply("remove it", [1], state).action.targets, [1]);
});
test("FU-12 an older message shows the name and my words, not the reference", () => {
  const old = { role: "user", text: `Change the Mysore pak: make it 2\n\nSelected entry reference(s): ${ID}` };
  assert.equal(V.ownWords(old), "make it 2");
  assert.equal(V.shownChange(old).title, "Mysore pak");
  assert.equal(V.messageCopy(old), "make it 2");
  assert.deepEqual(V.legacyChange(`Change it was dinner\n\nSelected entry reference(s): ${ID}, ${ID2} please`),
    { change: { ids: [ID, ID2], title: "Logged items" }, words: "it was dinner please" });
  assert.equal(V.legacyChange("Change the Mysore pak: make it 2\n\nSelected entry reference(s): later"), null);
  const s = V.seed(), chat = s.chats.find(c => c.id === s.dayChat);
  chat.messages = [old];
  const shown = walk(V.page(s, ui()).children).find(n => n.type === "message");
  assert.deepEqual([shown.change, shown.text], ["Mysore pak", "make it 2"]);
});

// The rest runs in a browser, so it is skipped where none is installed.
const { spawn } = require("node:child_process"), path = require("node:path"), fs = require("node:fs");
let chromium;
for (const name of ["../backend/tests/e2e/node_modules/playwright", "playwright", "/opt/node22/lib/node_modules/playwright"]) {
  try { ({ chromium } = require(name)); break; } catch { /* try the next */ }
}
const options = { skip: !(chromium && fs.existsSync(chromium.executablePath())) && "No browser installed", timeout: 60000 };
async function open(t, context = {}) {
  const server = spawn("python3", ["-u", path.join(__dirname, "serve.py"), "--port", "0"], { stdio: ["ignore", "pipe", "ignore"] });
  t.after(() => server.kill());
  const url = await new Promise((resolve, reject) => {
    server.stdout.on("data", d => { const m = String(d).match(/http:\/\/127\.0\.0\.1:\d+/); if (m) resolve(`${m[0]}/`); });
    server.on("exit", () => reject(new Error("preview server did not start")));
  });
  const browser = await chromium.launch({ headless: true });
  t.after(() => browser.close());
  const page = await (await browser.newContext({ viewport: { width: 1280, height: 1000 }, reducedMotion: "reduce", ...context })).newPage();
  await page.goto(url);
  await page.evaluate(() => {
    const d = Ahaarly.seed(); d.signed = true; d.settings.key = true;
    const foods = [["Mysore pak", 10], ["Roti", 11], ["Dal tadka", 12]].map(([name, n]) => ({ ...d.foodLog[0], id: 900 + n, name, fixturePlanLink: undefined, date: Ahaarly.today }));
    d.foodLog.push(...foods);
    const chat = d.chats.find(c => c.id === d.dayChat);
    chat.messages = [{ role: "user", text: "Mysore pak", date: Ahaarly.today, time: "09:00" },
      { role: "assistant", text: "", date: Ahaarly.today, time: "09:00", saved: { foods: [910], drinks: [] } },
      { role: "user", text: "Roti and dal", date: Ahaarly.today, time: "13:00" },
      { role: "assistant", text: "", date: Ahaarly.today, time: "13:00", saved: { foods: [911, 912], drinks: [] } }];
    localStorage.setItem("ahaarly-figma-preview-v1", JSON.stringify(d));
  });
  await page.reload();
  page.setDefaultTimeout(6000);
  const app = page.locator("#app"), change = app.getByRole("button", { name: "Change..." }), box = app.locator('textarea[name="composer"]');
  return { page, app, change, box };
}

test("FU-03 FU-08 Change attaches the name, keeps what I typed, and close takes it away", options, async t => {
  const { app, change, box } = await open(t);
  await box.fill("make it 2");
  await change.first().click();
  await app.getByLabel("Changing Mysore pak").waitFor();
  assert.equal(await box.inputValue(), "make it 2");
  assert.equal(await box.evaluate(e => e === document.activeElement), true);
  await change.last().click();
  await app.getByLabel("Changing Roti and 1 more").waitFor();
  assert.equal(await app.locator(".composer .change-line").count(), 1);
  const close = app.getByRole("button", { name: "Remove Roti and 1 more from this message" }), size = await close.boundingBox();
  assert.ok(size.width >= 48 && size.height >= 48);
  await close.click();
  assert.equal(await app.locator(".composer .change-line").count(), 0);
  assert.equal(await box.inputValue(), "make it 2");
});
test("FU-09 SK-70 the sent message shows the name and the old entry is the one reviewed", options, async t => {
  const { app, change, box } = await open(t);
  await change.first().click();
  assert.equal(await box.getAttribute("placeholder"), "What should change?");
  assert.equal(await app.getByRole("button", { name: "Send", exact: true }).count(), 0, "the strip alone shows the mic");
  await box.fill("make it 2");
  await app.getByRole("button", { name: "Send", exact: true }).click();
  await app.locator(".user-message").getByLabel("Change to Mysore pak").waitFor();
  assert.equal(await app.locator(".composer .change-line").count(), 0);
  await app.getByText(/Editing 1 logged entry/).waitFor();
});
test("FU-08 a long name stays on one line at large text", options, async t => {
  const { page, app, change } = await open(t);
  await page.evaluate(() => { const key = "ahaarly-figma-preview-v1", d = JSON.parse(localStorage.getItem(key));
    d.foodLog.find(f => f.id === 910).name = "Almond strawberry and cream gateau with extra pistachio"; localStorage.setItem(key, JSON.stringify(d)); });
  await page.reload();
  await page.locator("#preview-text").selectOption("large");
  await page.locator("#preview-size").selectOption("360");
  await change.first().click();
  const line = await app.locator(".composer .change-line").boundingBox(), panel = await app.locator(".composer").boundingBox();
  assert.ok(line.height <= 49, "one line: " + line.height);
  assert.ok(line.x >= panel.x && line.x + line.width <= panel.x + panel.width);
});
