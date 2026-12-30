"use strict";
// Black-box acceptance tests for the 2026-12-29 round: FL-19, FL-20, FL-22, FL-23, CF-17, CF-18, MF-20, MF-21,
// DC-18, DC-19, ST-28, NV-18, QR-05, QR-07, DX-04, DX-20 and DX-40, driven through the browser preview as a
// user would. Written from the spec only. All foods are invented.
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
      if (await app.getByRole("navigation", { name: "Main" }).count() === 0) await button("Back").click();
      await app.getByRole("navigation", { name: "Main" }).getByRole("button", { name, exact: true }).click();
    },
    dialog: app.getByRole("dialog").or(app.getByRole("alertdialog")).last(),
    dialogText: async () => (await u.dialog.innerText()).replace(/\s+/g, " "),
    field: label => app.getByLabel(label, { exact: true }),
    toast: async () => (await page.locator("#toast").innerText()).replace(/\s+/g, " "),
    log: async name => (await state()).foodLog.filter(e => e.date === TODAY && (!name || e.name === name)),
    connections: v => page.locator("#preview-connections").selectOption(v),
    composer: app.getByLabel("Message Ahaarly", { exact: true }),
    send: async text => { await u.composer.fill(text); await button("Send").click(); await button("Review and save").first().waitFor(); },
    // Saves finish after a short pending state, so stored results are polled.
    until: async (read, ok) => { let v; for (let i = 0; i < 30; i++) { v = await read(); if (ok(v)) break; await page.waitForTimeout(100); } return v; },
    settings: async () => { await u.tab("Profile"); await button("Settings").click(); await button("Dark").waitFor(); },
    myFoods: async () => { await u.tab("Food log"); await button("My Foods").click(); await button("Add food").waitFor(); },
    openChat: async title => { await button("Menu").click(); await app.getByRole("button", { name: new RegExp(`^${title},`) }).click(); },
    typeFood: async values => {
      await button("Add food").click(); await button("Enter manually").click();
      for (const [label, v] of Object.entries(values)) await u.field(label).fill(v);
    },
    mealOption: async (meal, row) => { await u.tab("Food log"); await button(`${meal} options`).click(); await button(row).click(); },
  };
  return u;
}

// One drink, one user message and one card, in one chat.

const opts = { skip: !chromium };
const T = (name, fn) => test(name, opts, async t => fn(t));
const GRANTED = "d.settings.nutrition = true;";
// Seven more lunch entries, so Lunch has eight.
const BIG_LUNCH = GRANTED + `for (let i = 1; i <= 7; i++) d.foodLog.push({ name: "Test dish " + i, amount: 1, unit: "bowl",
  meal: "Lunch", time: "13:1" + i, date: "${TODAY}", kcal: 100, p: 5, c: 15, f: 2, fiber: 1, id: 900 + i, synced: true });`;

T("FL-19 Remove asks nothing, updates totals, and Undo restores the entry exactly", async t => {
  const u = await preview(t, GRANTED);
  const was = await u.log("Dal tadka");
  await u.tab("Food log");
  await u.button("Options for Dal tadka").click();
  await u.button("Remove").click();
  assert.match(await u.toast(), /Removed Dal tadka from your log and Health Connect.*Undo/);
  assert.match(await u.text(), /740 kcal/);
  assert.equal((await u.log("Dal tadka")).length, 0);
  await u.page.locator("#toast").getByRole("button", { name: "Undo" }).click();
  assert.match(await u.text(), /950 kcal/);
  assert.deepEqual(await u.log("Dal tadka"), was);
  assert.deepEqual(u.errors, []);
});

T("FL-19 Undo stays past 8 seconds, and leaving the Food log ends the wait", async t => {
  const u = await preview(t, GRANTED);
  await u.tab("Food log");
  await u.button("Options for Dal tadka").click();
  await u.button("Remove").click();
  const undo = u.page.locator("#toast").getByRole("button", { name: "Undo" });
  await u.page.waitForTimeout(8000);
  assert.ok(await undo.isVisible(), "Undo is offered for 10 seconds");
  await u.tab("Chat");
  await u.page.waitForTimeout(300);
  assert.equal(await undo.isVisible().catch(() => false), false, "leaving the Food log ends the wait");
  assert.equal((await u.log("Dal tadka")).length, 0);
});

T("FL-19 removing a second food ends the first wait; Undo brings back only the second", async t => {
  const u = await preview(t, GRANTED);
  await u.tab("Food log");
  for (const n of ["Dal tadka", "Oats and banana"]) { await u.button(`Options for ${n}`).click(); await u.button("Remove").click(); }
  assert.match(await u.toast(), /Removed Oats and banana/);
  await u.page.locator("#toast").getByRole("button", { name: "Undo" }).click();
  assert.equal((await u.log("Oats and banana")).length, 1);
  assert.equal((await u.log("Dal tadka")).length, 0);
});

T("FL-20 Remove meal names five and '3 more', Escape cancels, one Undo restores all", async t => {
  const u = await preview(t, BIG_LUNCH);
  const was = await u.log();
  await u.mealOption("Lunch", "Remove meal");
  assert.match(await u.dialogText(), /and 3 more/);
  await u.page.keyboard.press("Escape");
  await u.page.waitForTimeout(200);
  assert.deepEqual(await u.log(), was, "Escape removes nothing");
  await u.mealOption("Lunch", "Remove meal");
  await u.dialog.getByRole("button", { name: "Remove", exact: true }).click();
  assert.match(await u.toast(), /Removed 8 items from Lunch/);
  assert.equal((await u.log()).length, was.length - 8);
  await u.page.locator("#toast").getByRole("button", { name: "Undo" }).click();
  const byId = l => [...l].sort((a, b) => a.id - b.id);
  assert.deepEqual(byId(await u.log()), byId(was));
});

T("FL-20 Move meal reviews every entry and Save updates the same entries in place", async t => {
  const u = await preview(t, BIG_LUNCH);
  const was = (await u.log()).filter(e => e.meal === "Lunch");
  await u.mealOption("Lunch", "Move meal");
  await u.button("Dinner").click();
  await u.button("Review").click();
  const review = await u.dialogText();
  for (const e of was) assert.ok(review.includes(e.name), `${e.name} is in the review`);
  assert.equal((await u.log()).filter(e => e.meal === "Lunch").length, 8, "nothing moves before Save");
  await u.button("Save").click();
  await u.button("Dinner options").waitFor();
  const moved = (await u.log()).filter(e => e.meal === "Dinner");
  assert.deepEqual(moved.map(e => e.id).sort(), was.map(e => e.id).sort());
  assert.deepEqual(moved.map(e => e.time).sort(), was.map(e => e.time).sort(), "clock times stay");
  assert.equal(await u.button("Lunch options").count(), 0);
});

const STEW = GRANTED + `d.foodLog.push({ name: "Test stew", amount: 1, unit: "bowl", meal: "Dinner", time: "20:30",
  date: "2026-12-21", kcal: 300, p: 10, c: 40, f: 8, fiber: 3, id: 950, synced: true });`;
async function moveStew(t) {
  const u = await preview(t, STEW);
  await u.openChat("Lunch and water");
  await u.app.getByRole("button", { name: /Open food log for Mon/ }).click();
  await u.button("Dinner options").click();
  await u.button("Move meal").click();
  u.day = async v => { await u.field("Food date").fill(v); await u.field("Food date").press("Tab"); await u.page.waitForTimeout(300); };
  u.stew = async () => (await u.state()).foodLog.find(e => e.id === 950);
  return u;
}

T("FL-20 a meal later than now cannot move to today", async t => {
  const u = await moveStew(t);
  await u.day(TODAY);
  await u.button("Lunch").click();
  assert.match(await u.dialogText(), /Some of these times are still to come on that day\. Choose an earlier day\./);
  assert.equal(await u.button("Review").isEnabled(), false);
  assert.equal((await u.stew()).date, "2026-12-21");
});

T("FL-20 changing only the day can be reviewed, without tapping a meal", async t => {
  const u = await moveStew(t);
  await u.day("2026-12-20");
  assert.ok(await u.button("Review").isEnabled(), "Review is on once the day differs");
});

T("FL-20 the move review shows the new day, and Save keeps the clock time", async t => {
  const u = await moveStew(t);
  await u.day("2026-12-20");
  await u.button("Lunch").click();
  await u.button("Review").click();
  await u.button("Save").waitFor();
  const review = await u.dialogText();
  await u.button("Save").click();
  const e = await u.until(u.stew, x => x.date !== "2026-12-21");
  assert.deepEqual([e.date, e.time, e.meal], ["2026-12-20", "20:30", "Lunch"]);
  assert.match(review, /21 Dec.*20 Dec/, "before -> after names both days");
});

T("FL-20 the three rows are off with a reason while an entry is being written", async t => {
  const u = await preview(t, GRANTED);
  await u.connections("health-busy");
  await u.mealOption("Lunch", "Move meal");
  await u.button("Dinner").click();
  await u.button("Review").click();
  await u.button("Save").click();
  await u.button("Dinner options").click();
  for (const row of ["Log again", "Move meal", "Remove meal"]) assert.equal(await u.button(row).isEnabled(), false, row);
  assert.match(await u.dialogText(), /Wait for Health Connect to finish\./);
});

T("FL-20 Log again copies the meal under new IDs, only after Save, and shows no CF-17 line", async t => {
  const u = await preview(t, GRANTED);
  await u.mealOption("Lunch", "Log again");
  await u.button("Save").waitFor();
  assert.match(await u.text(), /Copied from Tue/);
  assert.doesNotMatch(await u.text(), /You logged this at/, "CF-17: copies show no line");
  assert.equal((await u.log("Dal tadka")).length, 1);
  await u.button("Save").click();
  const copies = await u.until(() => u.log("Dal tadka"), l => l.length > 1);
  assert.equal(copies.length, 2);
  assert.notEqual(copies[0].id, copies[1].id);
});

T("FL-22 each Health Connect mark opens its choices; closing keeps the mark", async t => {
  const u = await preview(t, GRANTED);
  await u.connections("health-differs");
  await u.tab("Food log");
  const was = await u.log();
  await u.button("Not in Health Connect").click();
  assert.match(await u.dialogText(), /Save it again.*Remove from my log/);
  await u.page.keyboard.press("Escape");
  await u.button("Changed in Health Connect").click();
  assert.match(await u.dialogText(), /Keep Ahaarly's values.*Use Health Connect's values/);
  await u.page.keyboard.press("Escape");
  await u.button("Changed in Health Connect").waitFor();
  assert.deepEqual(await u.log(), was);
});

T("FL-22 Use Health Connect's values reviews first, then keeps name, amount and time", async t => {
  const u = await preview(t, GRANTED);
  await u.connections("health-differs");
  await u.tab("Food log");
  const [was] = await u.log("Oats and banana");
  await u.button("Changed in Health Connect").click();
  await u.app.getByRole("button", { name: /Use Health Connect's values/ }).click();
  assert.match(await u.dialogText(), /365 → 425/);
  await u.button("Save").click();
  const [now] = await u.until(() => u.log("Oats and banana"), l => l[0].kcal !== 365);
  assert.equal(now.kcal, 425);
  for (const k of ["id", "name", "amount", "meal", "time"]) assert.equal(now[k], was[k]);
});

T("FL-23 a slow first read never says nothing logged or zero; a read empty day does", async t => {
  const u = await preview(t);
  await u.connections("loading");
  await u.tab("Food log");
  for (let i = 0; i < 4; i++) {
    assert.doesNotMatch(await u.text(), /Nothing logged|\b0 kcal/);
    await u.page.waitForTimeout(300);
  }
  const e = await preview(t, `d.foodLog = d.foodLog.filter(x => x.date !== "${TODAY}");`);
  await e.tab("Food log");
  assert.match(await e.text(), /Nothing logged\. Tell the chat/);
});

T("CF-17 a repeat within 2 hours is pointed out and blocks nothing", async t => {
  const u = await preview(t, GRANTED);
  await u.send("1 bowl dal tadka and 2 roti");
  const text = await u.text();
  assert.match(text, /You logged this at 13:05 \(1 bowl\)\./);
  assert.equal(text.match(/You logged this/g).length, 1, "Roti is new today");
  assert.ok(await u.button("Review and save").isEnabled());
});

T("CF-17 the same food more than 2 hours away, or on another day, shows no line", async t => {
  for (const change of ['e.time = "06:00"', 'e.date = "2026-12-20"']) {
    const u = await preview(t, `d.foodLog.filter(e => e.id === 11).forEach(e => { ${change}; });`);
    await u.send("1 bowl dal tadka and 2 roti");
    assert.doesNotMatch(await u.text(), /You logged this/, change);
  }
});

T("CF-18 the card tags above 2,500 kcal, not at 2,500, and mismatched macros", async t => {
  const u = await preview(t);
  await u.send("1 bowl dal tadka and 2 roti");
  const edit = async v => {
    await u.button("Edit Roti").click();
    for (const [l, x] of Object.entries(v)) await u.field(l).fill(x);
    await u.button("Apply").click();
    await u.button("Apply").waitFor({ state: "hidden" });
    return u.text();
  };
  // 4 x 100 + 4 x 300 + 9 x 100 = 2,500
  assert.doesNotMatch(await edit({ "Energy (kcal)": "2500", "Protein (g)": "100", "Carbohydrate (g)": "300", "Fat (g)": "100" }), /Check this/i);
  assert.match(await edit({ "Energy (kcal)": "2900" }), /2,900 kcal is a lot for one item\. Check the amount\./);
  assert.match(await edit({ "Energy (kcal)": "900", "Protein (g)": "5", "Carbohydrate (g)": "10", "Fat (g)": "2" }),
    /Calories don't match protein, carbs and fat\. Check the values\./);
});

T("CF-18 the row editor shows the same sentence beside the field", async t => {
  const u = await preview(t);
  await u.send("1 bowl dal tadka and 2 roti");
  await u.button("Edit Roti").click();
  await u.field("Energy (kcal)").fill("2900");
  await u.field("Energy (kcal)").press("Tab");
  await u.page.waitForTimeout(300);
  assert.match(await u.dialogText(), /2,900 kcal is a lot for one item\. Check the amount\./);
});

T("CF-18 the My Foods editor shows the same sentence and still saves", async t => {
  const u = await preview(t);
  await u.myFoods();
  await u.typeFood({ "Food name": "Test feast", "Energy (kcal)": "2900", "Protein (g)": "100", "Carbohydrate (g)": "400", "Fat (g)": "100" });
  await u.field("Fat (g)").press("Tab");
  await u.page.waitForTimeout(300);
  assert.match(await u.dialogText(), /2,900 kcal is a lot for one item\. Check the amount\./);
  await u.button("Save").click();
  await u.button("Save").waitFor({ state: "hidden" });
  assert.ok((await u.state()).foods.some(f => f.name === "Test feast"));
});

const DUP = { "Food name": "homemade  DAL", "Energy (kcal)": "150", "Protein (g)": "5", "Carbohydrate (g)": "20", "Fat (g)": "5" };
T("MF-20 a same-name food asks; Cancel keeps the typed values; Keep both saves a second", async t => {
  const u = await preview(t);
  await u.myFoods();
  await u.typeFood(DUP);
  await u.button("Save").click();
  assert.match(await u.dialogText(), /You already have Homemade dal.*Saved: 1 bowl, 210 kcal.*New: 1 serving, 150 kcal/);
  await u.button("Cancel").click();
  assert.equal(await u.field("Energy (kcal)").inputValue(), "150");
  assert.equal((await u.state()).foods.length, u.before.foods.length);
  await u.button("Save").click();
  await u.button("Keep both").dblclick();
  await u.page.waitForTimeout(400);
  assert.equal((await u.state()).foods.length, u.before.foods.length + 1, "QR-05: a double tap saves one");
});

T("MF-20 Update saved food opens the changes review and updates in place; another size does not ask", async t => {
  const u = await preview(t);
  await u.myFoods();
  await u.typeFood(DUP);
  await u.button("Save").click();
  await u.button("Update saved food").click();
  assert.match(await u.dialogText(), /Changes to saved food.*210 kcal.*150 kcal/);
  await u.button("Save").click();
  await u.button("Save").waitFor({ state: "hidden" });
  const s = await u.state();
  assert.equal(s.foods.length, u.before.foods.length);
  assert.equal(s.foods.filter(f => /homemade\s+dal/i.test(f.name))[0].kcal, 150);
  await u.typeFood({ ...DUP, "Product size": "2 L tub" });
  await u.button("Save").click();
  await u.page.waitForTimeout(400);
  assert.doesNotMatch(await u.text(), /You already have/);
});

T("MF-21 Recent sits above All foods at 10 foods, not at 9, and search has no groups", async t => {
  const u = await preview(t);
  await u.myFoods();
  assert.match(await u.text(), /Recent R Rolled oats.*All foods A Aloo sabzi/);
  await u.field("Search saved foods").fill("co");
  await u.page.waitForTimeout(300);
  const found = await u.text();
  assert.doesNotMatch(found, /Recent|All foods/);
  assert.ok(found.indexOf("Cola zero sugar") < found.indexOf("Biscoff Caramelized Cookie"), "start of the name comes before a later word");
  const nine = await preview(t, "d.foods = d.foods.slice(0, 9);");
  await nine.myFoods();
  assert.doesNotMatch(await nine.text(), /Recent/);
});

T("DC-18 Delete photo asks, Cancel keeps it, Delete leaves message and entries", async t => {
  const u = await preview(t);
  await u.openChat("Lunch and water");
  await u.button("Open photo").click();
  await u.button("Delete photo").click();
  assert.match(await u.dialogText(), /Delete this photo\? It leaves this phone now\. A copy in your Drive backup goes once older restore points are replaced\. The message and the logged food stay\./);
  await u.button("Cancel").click();
  assert.doesNotMatch(await u.text(), /Photo deleted/);
  if (!await u.button("Delete photo").isVisible()) await u.button("Open photo").click();
  await u.button("Delete photo").click();
  await u.button("Delete").click();
  await u.page.waitForTimeout(400);
  const text = await u.text();
  assert.match(text, /Photo deleted/);
  assert.match(text, /Dal tadka and two rotis for lunch\./);
  assert.equal(await u.button("Open photo").count(), 0);
  assert.deepEqual((await u.state()).foodLog, u.before.foodLog);
  assert.doesNotMatch(await u.toast().catch(() => ""), /Undo/);
});

T("DC-19 shared items are staged, never sent, and add to the draft", async t => {
  const u = await preview(t);
  const share = v => u.page.locator("#preview-share").selectOption(v);
  await u.composer.fill("Half a plate of");
  await share("text");
  await u.page.waitForTimeout(300);
  assert.match(await u.composer.inputValue(), /Half a plate of\s+Paneer tikka from the canteen/);
  await share("6");
  await u.page.waitForTimeout(400);
  assert.match(await u.toast(), /Only 4 photos fit in one message\./);
  assert.equal(await u.button("Open photo").count(), 4);
  await share("bad");
  await u.page.waitForTimeout(300);
  assert.match(await u.toast(), /Couldn't open that photo\. Try Choose photos\./);
  assert.equal(await u.button("Open photo").count(), 4);
  assert.deepEqual((await u.state()).chats.map(c => c.messages.length), u.before.chats.map(c => c.messages.length));
  assert.deepEqual(u.outside, []);
});

T("DC-19 a share while signed out waits until the chat opens", async t => {
  const u = await preview(t, "d.signed = false;");
  await u.page.locator("#preview-share").selectOption("text");
  assert.match(await u.text(), /Continue with Google/);
  assert.equal(await u.composer.count(), 0);
});

T("ST-28 the photo sheet counts, asks once, Escape cancels, and Delete all empties", async t => {
  const u = await preview(t);
  await u.settings();
  assert.match(await u.text(), /Photos on this phone 1 photo, /);
  await u.button("Photos on this phone").click();
  await u.button("Delete all photos").click();
  assert.match(await u.dialogText(), /Delete 1 photo\?.*can't be undone/i);
  await u.page.keyboard.press("Escape");
  await u.page.waitForTimeout(200);
  assert.match(await u.text(), /Photos on this phone 1 photo/);
  if (!await u.button("Delete all photos").isVisible()) await u.button("Photos on this phone").click();
  await u.button("Delete all photos").click();
  await u.button("Delete").click();
  await u.page.waitForTimeout(400);
  assert.doesNotMatch(await u.text(), /1 photo\b/);
  assert.deepEqual((await u.state()).foodLog, u.before.foodLog);
});

T("NV-18 each shortcut opens its screen and logs nothing; signed out it is forgotten", async t => {
  const u = await preview(t);
  const go = async (page, label) => { await page.locator("#preview-shortcut").selectOption({ label }); await page.waitForTimeout(300); };
  await u.tab("Food log");
  await go(u.page, "Log food");
  assert.equal(await u.composer.evaluate(e => e === document.activeElement), true);
  for (const [label, want] of [["Take photo", /Capture photo/], ["Scan barcode", /Type barcode number/], ["Add water", /Amount drunk in mL/]]) {
    await u.tab("Food log");
    await go(u.page, label);
    assert.match(await u.dialogText(), want, label);
    await u.page.keyboard.press("Escape");
    await u.page.waitForTimeout(200);
    assert.ok(await u.composer.isVisible(), "Back goes to Chat");
  }
  const s = await u.state();
  assert.deepEqual([s.foodLog, s.drinks], [u.before.foodLog, u.before.drinks]);
  const out = await preview(t, "d.signed = false;");
  await go(out.page, "Add water");
  assert.match(await out.text(), /Continue with Google/);
  assert.equal(await out.app.getByLabel("Amount drunk in mL").count(), 0);
});

T("QR-05 double taps on Save, Send and Add water's Save act once", async t => {
  const u = await preview(t, GRANTED);
  await u.composer.fill("1 bowl dal tadka and 2 roti");
  await u.button("Send").dblclick();
  await u.button("Review and save").waitFor();
  assert.equal(await u.button("Review and save").count(), 1);
  await u.button("Review and save").click();
  await u.button("Save").dblclick();
  await u.page.waitForTimeout(2500);
  assert.equal((await u.log("Roti")).length, 1);
  await u.page.locator("#preview-shortcut").selectOption({ label: "Add water" });
  await u.button("Save").dblclick();
  await u.page.waitForTimeout(600);
  assert.equal((await u.state()).drinks.length, u.before.drinks.length + 1);
});

T("QR-07 the composer stops at 4,000, counts the last tenth, and says when a paste is cut", async t => {
  const u = await preview(t);
  await u.composer.fill("a".repeat(3500));
  await u.page.waitForTimeout(200);
  assert.doesNotMatch(await u.text(), /of 4,000/);
  await u.composer.fill("a".repeat(3700));
  await u.page.waitForTimeout(200);
  assert.match(await u.text(), /3,700 of 4,000/);
  await u.composer.fill("");
  await u.composer.evaluate(e => {
    e.focus();
    const dt = new DataTransfer(); dt.setData("text/plain", "b".repeat(4100));
    if (e.dispatchEvent(new ClipboardEvent("paste", { clipboardData: dt, bubbles: true, cancelable: true }))) document.execCommand("insertText", false, "b".repeat(4100));
  });
  await u.page.waitForTimeout(300);
  assert.equal((await u.composer.inputValue()).length, 4000);
  assert.match(`${await u.text()} ${await u.toast().catch(() => "")}`, /Shortened to fit\./);
});

T("QR-07 a food name is cut at 120 without splitting an emoji", async t => {
  const u = await preview(t);
  await u.myFoods();
  await u.typeFood({});
  const name = u.field("Food name");
  await name.focus();
  await u.page.keyboard.insertText("n".repeat(119) + "\u{1F35B}" + "tail");
  await u.page.waitForTimeout(200);
  const v = await name.inputValue();
  assert.ok(v.length <= 120, `length ${v.length}`);
  assert.doesNotMatch(v, /[\uD800-\uDBFF](?![\uDC00-\uDFFF])/, "no half emoji");
});

T("QR-07 other names for a saved food stop at 10 names of 80", async t => {
  const u = await preview(t);
  await u.myFoods();
  await u.typeFood({ "Food name": "Test bake", "Energy (kcal)": "100", "Protein (g)": "5", "Carbohydrate (g)": "10", "Fat (g)": "4",
    "Aliases, separated by commas": [...Array.from({ length: 11 }, (_, i) => `alias${i}`), "z".repeat(100)].join(", ") });
  await u.button("Save").click();
  await u.page.waitForTimeout(500);
  const saved = (await u.state()).foods.find(f => f.name === "Test bake");
  const names = [].concat(saved?.aliases || []).join(",").split(",").map(x => x.trim()).filter(Boolean);
  assert.ok(names.length <= 10, `${names.length} names were saved`);
  assert.ok(names.every(n => n.length <= 80), "a name over 80 characters was saved");
});

T("QR-07 a food amount of 0 or above 100,000 is not accepted", async t => {
  const u = await preview(t);
  await u.send("1 bowl dal tadka and 2 roti");
  await u.button("Edit Roti").click();
  for (const v of ["0", "100001"]) {
    await u.field("Quantity").fill(v);
    if (await u.button("Apply").isEnabled()) await u.button("Apply").click();
    await u.page.waitForTimeout(200);
    assert.ok(await u.button("Apply").isVisible(), `${v} stays in the editor`);
  }
  await u.page.keyboard.press("Escape");
  await u.page.waitForTimeout(200);
  assert.match(await u.text(), /Roti 240 kcal 2 piece/);
});

T("DX-04 Remove is the last sheet row with a bin, and the editor bin names the food", async t => {
  const u = await preview(t);
  await u.tab("Food log");
  await u.button("Options for Dal tadka").click();
  const last = u.dialog.getByRole("button").last();
  assert.equal((await last.innerText()).trim(), "Remove");
  assert.equal(await last.locator("svg").count(), 1, "the row has the bin");
  await u.page.keyboard.press("Escape");
  await u.tab("Chat");
  await u.send("1 bowl dal tadka and 2 roti");
  await u.button("Edit Roti").click();
  await u.button("Remove Roti").waitFor();
});

T("DX-20 the card is a compact list with This meal and bookmarks", async t => {
  const u = await preview(t);
  await u.send("1 bowl dal tadka and 2 roti");
  const text = await u.text();
  assert.match(text, /This meal 450 kcal/);
  assert.doesNotMatch(text, /Total 450|Item \/ meal/);
  await u.button("Save Roti to My Foods").waitFor();
  const saved = await preview(t, 'd.foods.push({ id: 990, name: "Roti", amount: 1, unit: "piece", kcal: 120, p: 4, c: 22, f: 2 });');
  await saved.send("1 bowl dal tadka and 2 roti");
  await saved.app.getByLabel("In My Foods", { exact: true }).waitFor();
  assert.equal(await saved.button("Save Roti to My Foods").count(), 0, "a saved food has nothing to press");
});

T("DX-40 Theme applies at once, survives a restart and closes nothing", async t => {
  const u = await preview(t);
  const bg = () => u.page.evaluate(() => getComputedStyle(document.querySelector("#app .app, #app main") || document.body).backgroundColor);
  await u.settings();
  assert.equal(await u.button("Device setting").getAttribute("aria-pressed"), "true");
  const light = await bg();
  await u.button("Dark").click();
  await u.page.waitForTimeout(900);
  assert.notEqual(await bg(), light);
  assert.ok(await u.button("Photos on this phone").isVisible(), "Settings stays open");
  await u.page.reload();
  await u.settings();
  assert.equal(await u.button("Dark").getAttribute("aria-pressed"), "true");
  await u.button("Light").click();
  await u.page.waitForTimeout(900);
  assert.equal(await bg(), light);
  const dark = await preview(t);
  await dark.page.emulateMedia({ colorScheme: "dark" });
  await dark.settings();
  await dark.page.waitForTimeout(500);
  const follows = await dark.page.evaluate(() => getComputedStyle(document.querySelector("#app .app, #app main") || document.body).backgroundColor);
  assert.notEqual(follows, light, "Device setting follows a dark device");
});
