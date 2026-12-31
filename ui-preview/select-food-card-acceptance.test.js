"use strict";
// Black-box acceptance tests for CF-20..CF-26 (with CF-24a) and DC-03, DC-03a, DC-13, driven through the
// browser preview as a user would. Written from the spec only. All foods are invented.
// Skipped when Playwright is not installed.
const test = require("node:test");
const assert = require("node:assert/strict");
const path = require("node:path");
const { spawn } = require("node:child_process");

let chromium;
for (const name of ["../backend/tests/e2e/node_modules/playwright", "playwright", "/opt/node22/lib/node_modules/playwright"]) {
  try { ({ chromium } = require(name)); break; } catch { /* try the next */ }
}
const KEY = "ahaarly-figma-preview-v1", DAY = "2026-12-22";
const at = (clock, day = DAY) => new Date(`${day}T${clock}:00+05:30`);
const FOODS = [
  { id: "dal", name: "Invented dal", amount: 1, unit: "cup", equivalent: 85, equivalentUnit: "g", kcal: 160, p: 8, c: 20, f: 2, fiber: 4, sodium: 300 },
  { id: "milk", name: "Invented milk", amount: 250, unit: "ml", kcal: 150, p: 8, c: 12, f: 8, countsInHydration: true },
  { id: "shake", name: "Invented shake", amount: 200, unit: "ml", kcal: 190, p: 6, c: 28, f: 6 },
  { id: "tank", name: "Invented tank", amount: 60, unit: "L", kcal: 900, p: 20, c: 100, f: 40, countsInHydration: true },
  { id: "salt", name: "Invented salt mix", amount: 1, unit: "pack", kcal: 0, p: 0, c: 0, f: 0, sodium: 90000 },
];
const logged = (id, amount, unit, date, time, extra = "") =>
  `d.foodLog.push({id:${id},name:"Invented dal",myFoodId:"dal",amount:${amount},unit:"${unit}",kcal:1,p:0,c:0,f:0,meal:"Lunch",date:"${date}",time:"${time}",synced:true${extra}});`;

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

async function preview(t, { prepare = "", start = at("13:05") } = {}) {
  const context = await browser.newContext({ viewport: { width: 1280, height: 1100 }, reducedMotion: "reduce", timezoneId: "Asia/Kolkata" });
  t.after(() => context.close());
  await context.clock.setFixedTime(start);
  const page = await context.newPage();
  page.setDefaultTimeout(8000);
  const errors = [];
  page.on("pageerror", e => errors.push(e.message));
  await page.goto(url);
  await page.evaluate(([key, foods, src]) => {
    const d = Ahaarly.seed(); d.signed = true; d.settings.key = true; d.foods = foods; d.foodLog = []; d.drinks = [];
    d.chats.find(c => c.id === d.dayChat).messages = [];
    new Function("d", src)(d);
    localStorage.setItem(key, JSON.stringify(d));
  }, [KEY, FOODS, prepare]);
  await page.reload();
  const app = page.locator("#app"), dialog = app.locator(".dialog");
  const button = name => app.getByRole("button", { name, exact: true });
  const state = () => page.evaluate(key => JSON.parse(localStorage.getItem(key)), KEY);
  const u = {
    page, app, dialog, button, state, errors,
    text: async () => (await app.innerText()).replace(/\s+/g, " "),
    reopen: async when => { if (when) await context.clock.setFixedTime(when); await page.reload(); },
    pick: async name => {
      await button("Add attachment").click(); await button("Select food").click();
      await dialog.locator(".saved-food", { hasText: name }).first().click();
      await button(`Edit ${name}`).last().waitFor();
    },
    chip: async name => { const b = button(`Amount, ${name}`).last(); await b.click(); await app.locator(`[aria-label="Amount, ${name}"][aria-pressed="true"]`).last().waitFor(); },
    chosen: async () => (await app.locator('[aria-label^="Amount, "][aria-pressed="true"]').evaluateAll(b => b.map(x => x.getAttribute("aria-label")))),
    row: async name => (await button(`Edit ${name}`).last().innerText()).replace(/\s+/g, " "),
    edit: async (name, fields) => {
      await button(`Edit ${name}`).last().click();
      for (const [field, value] of Object.entries(fields)) {
        const input = field === "meal" ? dialog.getByRole("combobox", { name: "Meal" })
          : field === "kcal" ? dialog.getByLabel("Energy (kcal)") : dialog.locator(`input[name="${field}"]`);
        if (field === "meal") await input.selectOption(value); else await input.fill(value);
      }
      await button("Apply").click(); await dialog.waitFor({ state: "detached" });
    },
    save: async () => { await button("Save").click(); await button("Log again").last().waitFor(); },
  };
  return u;
}
const T = (name, body) => test(name, { skip: !chromium && "Playwright not installed", timeout: 60000 }, async t => { await body(t); });

T("CF-20 every other kind of card opens the review sheet, and nothing is logged before its Save", async t => {
  const send = text => async u => { await u.app.getByRole("textbox", { name: "Message Ahaarly" }).fill(text); await u.button("Send").click(); };
  const kinds = {
    "an estimate": send("2 roti and dal for lunch"),
    "a typed saved food": send("250 ml Invented milk"),
    "a barcode": async u => {
      await u.button("Add attachment").click(); await u.button("Scan barcode").click();
      await u.button("Scan sample barcode").click();
      await u.dialog.getByRole("button", { name: /Review nutrition|Add to chat/ }).click();
    },
  };
  for (const [kind, open] of Object.entries(kinds)) {
    const u = await preview(t);
    await open(u);
    await u.button("Review and save").waitFor();
    assert.equal(await u.button("Save").count(), 0, `${kind}: no Save on the card`);
    assert.equal(await u.app.locator('[aria-label^="Amount, "]').count(), 0, `${kind}: no chips on the card`);
    await u.button("Review and save").click();
    await u.dialog.getByRole("button", { name: "Save", exact: true }).waitFor();
    assert.equal((await u.state()).foodLog.length, 0, `${kind}: nothing before Save`);
    await u.dialog.getByRole("button", { name: "Back", exact: true }).click();
    await u.button("Review and save").waitFor();
    assert.equal((await u.state()).foodLog.length, 0, `${kind}: Back writes nothing`);
  }
});

T("CF-20 Log again of a food saved from its card opens the review sheet", async t => {
  const u = await preview(t);
  await u.pick("Invented dal"); await u.save();
  await u.button("Log again").click();
  await u.button("Review and save").click();
  await u.dialog.getByRole("button", { name: "Save", exact: true }).waitFor();
  assert.equal((await u.state()).foodLog.length, 1);
});

T("CF-20 Discard and Undo bring the card back with its amount; nothing is logged", async t => {
  const u = await preview(t);
  await u.pick("Invented dal"); await u.chip("2 times");
  await u.button("Discard").click();
  await u.app.getByRole("button", { name: /Undo/ }).click();
  await u.button("Save").waitFor();
  assert.deepEqual(await u.chosen(), ["Amount, 2 times"]);
  assert.match(await u.row("Invented dal"), /320 kcal 2 cup/);
  assert.equal((await u.state()).foodLog.length, 0);
});

T("CF-21 the next card opens at the amount just saved, and at the one before when that entry is gone", async t => {
  const u = await preview(t, { prepare: logged(900, 3, "cup", "2026-12-20", "12:00") + logged(901, 2, "cup", "2026-12-19", "23:00") });
  await u.pick("Invented dal");
  assert.match(await u.row("Invented dal"), /480 kcal 3 cup/, "latest by time eaten, values of the saved food now");
  await u.chip("half"); await u.save();
  await u.pick("Invented dal");
  assert.match(await u.row("Invented dal"), /240 kcal 1\.5 cup/);
  assert.deepEqual(await u.chosen(), ["Amount, 1 time"]);
  await u.page.evaluate(key => { const d = JSON.parse(localStorage.getItem(key)); d.foodLog = d.foodLog.filter(f => f.id === 901); localStorage.setItem(key, JSON.stringify(d)); }, KEY);
  await u.page.reload();
  await u.pick("Invented dal");
  assert.match(await u.row("Invented dal"), /320 kcal 2 cup/);
});

T("CF-22 in the editor: a meal and time edit at 2x stays 2x, and 1x is still the opening amount", async t => {
  const u = await preview(t);
  await u.pick("Invented dal"); await u.chip("2 times");
  await u.edit("Invented dal", { meal: "Dinner", time: "08:00" });
  assert.deepEqual(await u.chosen(), ["Amount, 2 times"]);
  assert.match(await u.row("Invented dal"), /320 kcal 2 cup · Dinner/);
  await u.reopen();
  await u.chip("1 time");
  assert.match(await u.row("Invented dal"), /160 kcal 1 cup · Dinner/);
});

T("CF-22 CF-23 in the editor: typed amounts on and off a chip, and chips return to the opening unit", async t => {
  const u = await preview(t);
  await u.pick("Invented dal");
  await u.edit("Invented dal", { amount: "3" });
  assert.deepEqual(await u.chosen(), []);
  assert.match(await u.row("Invented dal"), /480 kcal 3 cup/);
  await u.edit("Invented dal", { amount: "170", unit: "g" });
  assert.deepEqual(await u.chosen(), ["Amount, 2 times"]);
  assert.match(await u.row("Invented dal"), /320 kcal 170 g/);
  await u.edit("Invented dal", { amount: "100" });
  assert.deepEqual(await u.chosen(), []);
  await u.chip("1 and a half times");
  assert.match(await u.row("Invented dal"), /240 kcal 1\.5 cup/);
});

T("CF-22 CF-03 in the editor: a typed calorie figure stays at the current amount and scales with later chips", async t => {
  const u = await preview(t);
  await u.pick("Invented dal"); await u.chip("2 times");
  await u.edit("Invented dal", { kcal: "400" });
  assert.match(await u.row("Invented dal"), /400 kcal 2 cup .* 16 g protein/);
  await u.chip("half");
  assert.match(await u.row("Invented dal"), /100 kcal 0\.5 cup .* 4 g protein/);
  await u.save();
  const [entry] = (await u.state()).foodLog;
  assert.deepEqual([entry.amount, entry.kcal, entry.sodium, entry.fiber], [0.5, 100, 150, 2]);
});

T("CF-23 with the saved food deleted the card keeps its values, takes any unit and still saves", async t => {
  const u = await preview(t);
  await u.pick("Invented dal"); await u.chip("2 times");
  await u.page.evaluate(key => { const d = JSON.parse(localStorage.getItem(key)); d.foods = d.foods.filter(f => f.id !== "dal"); localStorage.setItem(key, JSON.stringify(d)); }, KEY);
  await u.page.reload();
  assert.match(await u.row("Invented dal"), /320 kcal 2 cup/);
  await u.edit("Invented dal", { amount: "3", unit: "ladle" });
  assert.match(await u.row("Invented dal"), /480 kcal 3 ladle/);
  await u.chip("1 time");
  assert.match(await u.row("Invented dal"), /160 kcal 1 cup/);
  await u.save();
  assert.equal((await u.state()).foodLog.length, 1);
});

T("CF-24 an out-of-range nutrient or drink volume names itself and blocks Save until the amount is lower", async t => {
  const u = await preview(t);
  for (const [food, reason] of [["Invented salt mix", "Sodium outside Health Connect's range"], ["Invented tank", "Drink volume is outside the supported range"]]) {
    await u.pick(food);
    assert.ok(await u.button("Save").last().isEnabled());
    await u.chip("2 times");
    await u.app.getByText(reason).waitFor();
    assert.ok(await u.button("Save").last().isDisabled(), food);
    await u.chip("half");
    assert.equal(await u.app.getByText(reason).count(), 0);
    assert.ok(await u.button("Save").last().isEnabled());
  }
  assert.equal((await u.state()).foodLog.length, 0);
});

T("CF-24 a volume changed on the card is shown, and follows later chips into the saved drink", async t => {
  const u = await preview(t);
  await u.pick("Invented milk");
  await u.button("Edit Invented milk volume").click();
  await u.dialog.getByRole("textbox", { name: "Amount drunk in mL" }).fill("400");
  await u.button("Apply").click();
  await u.app.getByText("Counts in hydration: 400 mL").waitFor();
  await u.app.getByRole("switch", { name: "Count in hydration, 400 millilitres, on" }).waitFor();
  await u.chip("half"); await u.save();
  const s = await u.state();
  assert.deepEqual([s.foodLog[0].amount, s.drinks.length, s.drinks[0].amount], [125, 1, 200]);
});

T("CF-24 DH-39 a food not set starts Off; On offers Remember, which saving applies only when ticked", async t => {
  for (const remember of [true, false]) {
    const u = await preview(t);
    await u.pick("Invented shake");
    const count = on => u.app.getByRole("switch", { name: `Count in hydration, 200 millilitres, ${on}` });
    await count("off").waitFor();
    assert.equal(await u.app.getByRole("switch", { name: "Remember for this food" }).count(), 0);
    await count("off").click(); await count("on").waitFor();
    const keep = u.app.getByRole("switch", { name: "Remember for this food" });
    assert.equal(await keep.getAttribute("aria-checked"), "true");
    if (!remember) await keep.click();
    await u.save();
    const s = await u.state();
    assert.equal(s.drinks.length, 1);
    assert.equal(s.foods.find(f => f.id === "shake").countsInHydration ?? null, remember ? true : null);
  }
});

T("CF-24 AW-16 the allergen line warns under the food and never holds up Save", async t => {
  const u = await preview(t, { prepare: 'd.profile.allergies=["milk"];' });
  await u.pick("Invented milk");
  await u.app.getByRole("note", { name: /^Allergy warning, Invented milk: Looks like milk, one of your allergies/ }).waitFor();
  assert.doesNotMatch(await u.text(), /may have (one of )?your allergies/);
  await u.save();
  assert.equal((await u.state()).foodLog.length, 1);
});

T("CF-24 AW-14 a packaged food shows its ingredient match, or that its allergens were not checked", async t => {
  const pack = '{amount:30,unit:"g",kcal:140,p:2,c:20,f:6,brand:"Fizzlo",size:"30 g"';
  const u = await preview(t, { prepare: `d.profile.allergies=["milk"];d.foods.push(${pack},id:"bun",name:"Invented bun",code:"8900000000024",ingredients:"Sugar, whey powder, salt"},${pack},id:"wafer",name:"Invented wafer",code:"8900000000017"});` });
  await u.pick("Invented bun");
  await u.app.getByText("Contains milk, one of your allergies (ingredients: whey)").waitFor();
  assert.ok(await u.button("Save").last().isEnabled());
  await u.pick("Invented wafer");
  await u.app.getByText("Allergens not checked. Check the pack.").waitFor();
  assert.ok(await u.button("Save").last().isEnabled());
});

T("CF-24 five quick taps save one card once and leave a second card of the same food alone", async t => {
  const u = await preview(t);
  await u.pick("Invented dal"); await u.pick("Invented dal");
  assert.equal(await u.button("Save").count(), 2);
  await u.button("Save").first().evaluate(b => { for (let i = 0; i < 5; i++) b.click(); });
  await u.app.getByText("Already logged at 13:05.").waitFor();
  assert.equal((await u.state()).foodLog.length, 1);
  assert.equal(await u.button("Save").count(), 1);
});

T("CF-24 a full phone keeps the card with Retry, also after the app restarts", async t => {
  const u = await preview(t);
  await u.pick("Invented dal"); await u.chip("2 times");
  await u.page.locator("#preview-connections").selectOption("storage-full");
  await u.button("Save").click();
  await u.button("Retry").waitFor();
  assert.match(await u.row("Invented dal"), /320 kcal 2 cup/);
  assert.equal((await u.state()).foodLog.length, 0);
  await u.page.locator("#preview-connections").selectOption("working");
  await u.reopen();
  await u.save();
  assert.deepEqual((await u.state()).foodLog.map(f => f.amount), [2]);
});

T("CF-26 every boundary minute, on the card a user sees", async t => {
  for (const [clock, meal] of [["00:00", "Dinner"], ["03:59", "Dinner"], ["04:00", "Breakfast"], ["10:59", "Breakfast"], ["11:00", "Lunch"],
    ["14:59", "Lunch"], ["15:00", "Snack"], ["17:59", "Snack"], ["18:00", "Dinner"], ["23:59", "Dinner"]]) {
    const u = await preview(t, { start: at(clock) });
    await u.pick("Invented dal");
    assert.match(await u.row("Invented dal"), new RegExp(`1 cup · ${meal}`), clock);
    const state = await u.state(), food = state.chats.find(c => c.id === state.dayChat).messages.at(-1).proposal.foods[0];
    assert.deepEqual([food.date, food.time], [DAY, clock]);
  }
});

T("CF-26 a card left open into the next band, and one whose time I change, keeps its meal", async t => {
  const u = await preview(t, { start: at("14:59") });
  await u.pick("Invented dal");
  await u.reopen(at("18:30"));
  assert.match(await u.row("Invented dal"), /· Lunch/);
  await u.edit("Invented dal", { time: "08:00" });
  assert.match(await u.row("Invented dal"), /· Lunch/);
});

T("CF-26 DC-13 in an earlier day's chat the meal is Other at 12:00 on that day", async t => {
  const u = await preview(t);
  await u.button("Menu").click();
  await u.app.getByRole("button", { name: /Lunch and water/ }).first().click();
  await u.pick("Invented dal");
  assert.match(await u.row("Invented dal"), /1 cup · Other/);
  const food = (await u.state()).chats.find(c => c.title === "Lunch and water").messages.at(-1).proposal.foods[0];
  assert.deepEqual([food.date, food.time], ["2026-12-21", "12:00"]);
});

T("DC-03 DC-03a a food chosen at 02:00 counts on the new date, and its open card survives into the earlier chat at 04:00", async t => {
  const u = await preview(t, { start: at("23:59", "2026-12-21") });
  await u.reopen(at("02:00"));
  await u.pick("Invented dal"); await u.save();
  await u.pick("Invented milk");
  let s = await u.state();
  assert.deepEqual([s.foodLog[0].date, s.foodLog[0].time, s.foodLog[0].meal], [DAY, "02:00", "Dinner"]);
  assert.equal(s.chats.find(c => c.id === s.dayChat).date, "2026-12-21");
  await u.button("Food log").click();
  await u.app.getByText(/1 cup · 02:00/).waitFor();
  await u.button("Chat").click();
  await u.reopen(at("04:00"));
  assert.equal(await u.button("Save").count(), 0, "a new, empty chat");
  assert.match(await u.app.locator(".day-totals").getAttribute("aria-label"), /^Calories 160 kcal/);
  await u.button("Menu").click();
  await u.app.getByRole("button", { name: "Today's chat, 21 Dec" }).click();
  await u.button("Save").click();
  await u.page.waitForFunction(key => JSON.parse(localStorage.getItem(key)).foodLog.length === 2, KEY);
  s = await u.state();
  assert.deepEqual(s.foodLog.map(f => [f.date, f.time]).sort(), [[DAY, "02:00"], [DAY, "02:00"]], "the open card keeps the date it was made with");
});

T("CF-22 CF-24 at large text on a small phone nothing is cut, chips wrap and stay 48dp, light and dark", async t => {
  for (const theme of ["light", "dark"]) {
    const u = await preview(t, { prepare: 'd.profile.allergies=["milk"];' });
    await u.page.locator("#preview-size").selectOption("360");
    await u.page.locator("#preview-text").selectOption("large");
    await u.page.locator("#preview-theme").selectOption(theme);
    await u.pick("Invented milk"); await u.chip("1 and a half times");
    const frame = await u.app.boundingBox(), rows = new Set();
    for (const chip of await u.app.locator('[aria-label^="Amount, "]').all()) {
      const box = await chip.boundingBox();
      assert.ok(box.width >= 47.5 && box.height >= 47.5, theme);
      assert.ok(box.x >= frame.x && box.x + box.width <= frame.x + frame.width, theme);
      rows.add(Math.round(box.y));
    }
    assert.ok(rows.size > 1, "wraps");
    for (const target of [u.button("Save"), u.button("Discard"), u.app.getByRole("switch")]) {
      const box = await target.boundingBox();
      assert.ok(box.height >= 47.5 && box.x + box.width <= frame.x + frame.width, theme);
    }
    assert.deepEqual(u.errors, []);
  }
});

T("CF-22 CF-24 the card says the amount, calories, name, meal and hydration once each", async t => {
  const u = await preview(t);
  await u.pick("Invented milk"); await u.chip("2 times");
  const card = (await u.text()).replace(/^.*Food to review/, "").replace(/Dashboard Food log.*$/, "");
  for (const said of ["500 ml", "300 kcal", "Invented milk", "Counts in hydration", "Lunch"]) {
    assert.equal(card.split(said).length - 1, 1, said);
  }
  assert.doesNotMatch(card, /500 mL|This meal|Meal:|Review|Estimates|Tap /);
});

T("CF-24 DH-36 DH-35a switching hydration Off keeps the switch, and never says no amount was given", async t => {
  const u = await preview(t);
  await u.pick("Invented milk");
  await u.app.getByRole("switch", { name: "Count in hydration, 250 millilitres, on" }).click();
  await u.page.waitForTimeout(400);
  assert.equal(await u.app.getByText("Not counted in hydration: no amount given").count(), 0);
  await u.app.getByRole("switch", { name: "Count in hydration, 250 millilitres, off" }).click();
  await u.app.getByRole("switch", { name: "Count in hydration, 250 millilitres, on" }).waitFor();
});

T("CF-24a an amount above 100,000 blocks Save in words", async t => {
  const u = await preview(t, { prepare: 'd.foods.push({id:"sack",name:"Invented sack",amount:60000,unit:"g",kcal:900,p:20,c:100,f:40});' });
  await u.pick("Invented sack"); await u.chip("2 times");
  assert.ok(await u.button("Save").isDisabled(), "120,000 g");
  await u.app.getByText("Enter a quantity above 0, up to 100,000.").waitFor();
});

T("DC-03 DC-03a a preview left open past midnight files a chosen food under the new date", async t => {
  const u = await preview(t, { start: at("23:59", "2026-12-21") });
  await u.page.context().clock.setFixedTime(at("00:01"));
  await u.button("Dashboard").click(); await u.button("Chat").click();
  await u.pick("Invented dal");
  const s = await u.state(), food = s.chats.find(c => c.id === s.dayChat).messages.at(-1).proposal.foods[0];
  assert.deepEqual([food.date, food.time], [DAY, "00:01"]);
});

T("CF-24 CF-01 extra nutrients show +N more, which opens the row editor", async t => {
  const u = await preview(t, { prepare: 'd.foods.push({id:"bar",name:"Invented bar",amount:1,unit:"bar",kcal:119,p:2,c:18,f:4,saturated_fat:2,sodium:92,sugar:9});' });
  await u.pick("Invented bar");
  await u.app.getByText("+3 more").click();
  await u.app.getByRole("dialog", { name: "Edit item" }).waitFor();
});
