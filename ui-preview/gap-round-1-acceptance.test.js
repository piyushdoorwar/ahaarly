"use strict";
// NV-17, MN-05, TS-06, CL-26, CG-29, DH-52 and UC-31 from the user's side, written from the spec only.
// Runs in a browser, so it is skipped where none is installed.
const test = require("node:test");
const assert = require("node:assert/strict");
const { spawn } = require("node:child_process");
const path = require("node:path");
let chromium;
for (const name of ["../backend/tests/e2e/node_modules/playwright", "playwright", "/opt/node22/lib/node_modules/playwright"]) {
  try { ({ chromium } = require(name)); break; } catch { /* try the next */ }
}
const KEY = "ahaarly-figma-preview-v1";
const options = { skip: !chromium && "Playwright not installed", timeout: 55000 };
const TABS = ["Chat", "Dashboard", "Food log", "Meal plan", "Profile"];
const SIZES = ["360", "412", "600", "640", "840", "960"];
const LOW = "This is low for most adults. Check with a doctor or dietitian before eating this little.";
const daysAgo = count => { const d = new Date(); d.setDate(d.getDate() - count);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`; };

async function open(t, change) {
  const server = spawn("python3", ["-u", path.join(__dirname, "serve.py"), "--port", "0"], { stdio: ["ignore", "pipe", "ignore"] });
  t.after(() => server.kill());
  const url = await new Promise((resolve, reject) => {
    server.stdout.on("data", d => { const m = String(d).match(/http:\/\/127\.0\.0\.1:\d+/); if (m) resolve(`${m[0]}/`); });
    server.on("exit", () => reject(new Error("preview server did not start")));
  });
  const browser = await chromium.launch({ headless: true });
  t.after(() => browser.close());
  const page = await (await browser.newContext({ viewport: { width: 1280, height: 1400 }, reducedMotion: "reduce" })).newPage();
  await page.goto(url);
  await page.evaluate(key => {
    const d = Ahaarly.seed(); d.signed = true; d.settings.key = true;
    localStorage.setItem(key, JSON.stringify(d));
  }, KEY);
  await page.reload();
  page.setDefaultTimeout(5000);
  const app = page.locator("#app");
  const button = (name, exact = true) => app.getByRole("button", { name, exact });
  const tab = name => app.getByRole("navigation", { name: "Main" }).getByRole("button", { name, exact: true }).click();
  const size = value => page.locator("#preview-size").selectOption(value);
  const day = async date => {
    await button("Menu").click();
    await button("Open a day").click();
    await app.getByLabel("Day", { exact: true }).fill(date);
    await button("OK").click();
    await app.getByRole("dialog").waitFor({ state: "hidden" });
  };
  const label = date => page.evaluate(value => Ahaarly.dateLabel(value), date);
  const device = () => page.locator(".preview-device").boundingBox();
  const composer = () => app.getByRole("textbox", { name: "Message Ahaarly" });
  const save = async () => { await button("Save changes").click(); await app.getByText("Saving your profile…").first().waitFor({ state: "hidden" }); };
  return { page, app, button, tab, size, day, label, device, composer, save };
}

// What a user would notice on the page showing now: a control smaller than 48px, one that cannot be
// brought into view by scrolling, or text cut off at its side.
const audit = page => page.evaluate(async () => {
  const app = document.querySelector("#app"), device = document.querySelector(".preview-device").getBoundingClientRect(), out = [];
  const name = n => (n.getAttribute("aria-label") || n.innerText || n.id || n.tagName).trim().replace(/\s+/g, " ").slice(0, 50);
  const shown = n => { const r = n.getBoundingClientRect(); return r.width > 1 && r.height > 1 && getComputedStyle(n).visibility !== "hidden"; };
  const hiddenScroll = () => [...document.querySelectorAll("#app, #app *, .preview-device, .preview-device *")]
    .filter(n => n.scrollTop > 1 && /hidden|clip/.test(getComputedStyle(n).overflowY));
  for (const n of app.querySelectorAll("button, input, select, textarea, [role=switch]")) {
    if (!shown(n) || n.type === "file") continue;
    if (n.closest("[inert], [aria-hidden=true]") || !n.checkVisibility({ opacityProperty: true, visibilityProperty: true })) continue;
    const hits = () => { const b = n.getBoundingClientRect(), hit = document.elementFromPoint(b.x + b.width / 2, b.y + b.height / 2);
      return !!hit && (n.contains(hit) || hit.contains(n) || !!hit.closest("label")?.contains(n)); };
    const at = n.getBoundingClientRect(), whole = at.top >= device.top && at.bottom <= device.bottom && hits();
    if (!whole) n.scrollIntoView({ block: "center", inline: "center" });
    const stuck = whole ? [] : hiddenScroll();
    if (stuck.length) { out.push(`"${name(n)}" is cut off and no scrolling reaches it`); stuck.forEach(s => { s.scrollTop = 0; }); }
    if (!hits()) { // a header that folds on scroll: look again from the top of the page
      app.querySelectorAll("*").forEach(s => { if (s.scrollTop) s.scrollTop = 0; });
      await new Promise(done => setTimeout(done, 120));
    }
    const r = n.getBoundingClientRect();
    if (n.matches("button") && (r.height < 47.5 || r.width < 47.5)) out.push(`"${name(n)}" is ${Math.round(r.width)} x ${Math.round(r.height)}`);
    if (!hits()) out.push(`"${name(n)}" is covered or out of view`);
    if (r.left < device.left - 4 || r.right > device.right + 4) out.push(`"${name(n)}" runs past the window's side`);
  }
  for (const n of app.querySelectorAll("h1, h2, h3, p, button, strong, small, span, label")) {
    if (!shown(n) || !n.innerText?.trim()) continue;
    const c = getComputedStyle(n);
    if (/hidden|clip/.test(c.overflowX) && n.scrollWidth > n.clientWidth + 1) out.push(`text cut: "${name(n)}"`);
  }
  return [...new Set(out)];
});

test("NV-17 every tab at every size: nothing cut, out of reach or under 48px", options, async t => {
  const { page, tab, size } = await open(t);
  const found = [];
  for (const text of ["normal", "large"]) {
    await page.locator("#preview-text").selectOption(text);
    for (const value of SIZES) {
      await size(value);
      for (const name of TABS) { await tab(name); for (const line of await audit(page)) found.push(`${value} ${text} ${name}: ${line}`); }
    }
  }
  assert.deepEqual(found, []);
});

test("NV-17 a half-height split at 412px: nothing cut, out of reach or under 48px", options, async t => {
  const { page, tab, size } = await open(t);
  await size("412");
  await page.addStyleTag({ content: ":root[data-preview-size='412'] { --review-height: 440px !important; }" });
  const found = [];
  for (const name of TABS) { await tab(name); for (const line of await audit(page)) found.push(`${name}: ${line}`); }
  assert.deepEqual(found, []);
});

test("NV-17 Profile's pages and Settings on short and wide windows: nothing cut or out of reach", options, async t => {
  const { page, tab, size, button } = await open(t);
  const found = [];
  for (const value of ["640", "960"]) {
    await size(value);
    for (const name of ["Personal information", "Daily targets", "Food preferences", "Settings"]) {
      await tab("Profile");
      await button(name).click();
      for (const line of await audit(page)) found.push(`${value} ${name}: ${line}`);
      await button("Back").click();
    }
  }
  assert.deepEqual(found, []);
});

for (const [name, probe] of [["Chat", ".composer"], ["Dashboard", null], ["Food log", null], ["Meal plan", null], ["Profile", null]]) {
  test(`NV-17 ${name} keeps to a 640px column on wide windows`, options, async t => {
    const { app, tab, size } = await open(t);
    for (const value of ["840", "960"]) {
      await size(value);
      await tab(name);
      const boxes = [];
      for (const n of await app.locator(probe || "button:visible").all()) {
        if (await n.evaluate(e => !!e.closest("nav"))) continue;
        boxes.push(await n.boundingBox());
      }
      const left = Math.min(...boxes.map(b => b.x)), right = Math.max(...boxes.map(b => b.x + b.width));
      assert.ok(right - left <= 641, `${value}: content is ${Math.round(right - left)}px wide`);
    }
  });
}

test("NV-17 a short window: the rail stays put when the page is scrolled by the wheel", options, async t => {
  const { page, app, tab, size, device } = await open(t);
  await size("640");
  const rail = app.getByRole("navigation", { name: "Main" });
  for (const name of TABS) {
    await tab(name);
    const before = await rail.boundingBox(), d = await device();
    await page.mouse.move(d.x + d.width / 2, d.y + d.height / 2);
    await page.mouse.wheel(0, 1500);
    await page.waitForTimeout(150);
    const after = await rail.boundingBox();
    assert.ok(Math.abs(before.y - after.y) < 2, `${name}: rail moved from ${before.y} to ${after.y}`);
  }
});

test("NV-17 turning the phone keeps an open drink sheet, its typed amount and Save in reach", options, async t => {
  const { app, tab, size, button, device } = await open(t);
  await size("360");
  await tab("Dashboard");
  await button("Add drink").click();
  await button("Custom amount").click();
  await app.getByLabel("Amount drunk in mL").fill("333,5");
  for (const value of ["640", "960", "840", "360", "640"]) {
    await size(value);
    const sheet = await app.getByRole("dialog", { name: "Add drink" }).boundingBox();
    assert.ok(sheet.width <= 640, value);
    assert.equal(await app.getByLabel("Amount drunk in mL").inputValue(), "333,5", value);
  }
  await button("Save").click();
  await app.getByRole("dialog").waitFor({ state: "hidden" });
  const d = await device();
  assert.equal(Math.round(d.width), 642);
});

test("NV-17 a short window opens the drink sheet at full height with Save pinned in sight", options, async t => {
  const { app, tab, size, button, device } = await open(t);
  await size("640");
  await tab("Dashboard");
  await button("Add drink").click();
  const d = await device(), sheet = await app.getByRole("dialog").boundingBox(), save = await button("Save").boundingBox();
  assert.ok(save.y + save.height <= d.y + d.height, `Save ends at ${Math.round(save.y + save.height - d.y)} in a ${Math.round(d.height)}px window (sheet ${Math.round(sheet.height)}px)`);
});

test("NV-17 a short window: the item editor fills the height and its Apply is in sight", options, async t => {
  const { app, tab, size, button, device } = await open(t);
  await size("640");
  await tab("Food log");
  await button("Edit Dal tadka").click();
  const d = await device(), sheet = await app.getByRole("dialog").boundingBox(), apply = await button("Apply").boundingBox();
  assert.ok(sheet.height >= d.height - 4);
  assert.ok(apply.y + apply.height <= d.y + d.height);
});

test("NV-17 turning the phone keeps the item editor's typed values and its page", options, async t => {
  const { app, tab, size, button } = await open(t);
  await size("412");
  await tab("Food log");
  await button("Edit Dal tadka").click();
  await app.getByLabel("Name", { exact: true }).fill("Invented dal");
  await app.getByLabel("Protein (g)").fill("12,5");
  for (const value of ["640", "360", "960", "412"]) {
    await size(value);
    assert.equal(await app.getByLabel("Name", { exact: true }).inputValue(), "Invented dal", value);
    assert.equal(await app.getByLabel("Protein (g)").inputValue(), "12,5", value);
  }
  await button("Cancel").click();
  await app.getByRole("heading", { name: "Today" }).waitFor();
});

test("NV-17 turning the phone keeps the day picker, its date and at most 560px of width", options, async t => {
  const { app, size, button, label } = await open(t);
  await size("360");
  await button("Menu").click();
  await button("Open a day").click();
  await app.getByLabel("Day", { exact: true }).fill(daysAgo(33));
  for (const value of ["640", "960", "600", "360", "960"]) {
    await size(value);
    assert.equal(await app.getByLabel("Day", { exact: true }).inputValue(), daysAgo(33), value);
    assert.ok((await app.getByRole("dialog", { name: "Open a day" }).boundingBox()).width <= 560, value);
  }
  await button("OK").click();
  await app.getByRole("heading", { level: 1 }).getByText(await label(daysAgo(33))).waitFor();
});

test("NV-17 turning the phone keeps a Profile page and its unsaved values", options, async t => {
  const { app, tab, size, button } = await open(t);
  await tab("Profile");
  await button("Daily targets").click();
  await app.getByLabel("Calories per day").fill("1810");
  for (const value of ["640", "960", "360"]) {
    await size(value);
    assert.equal(await app.getByLabel("Calories per day").inputValue(), "1810", value);
    assert.ok(await button("Save changes").isEnabled(), value);
  }
});

test("NV-17 turning the phone keeps the scroll position", options, async t => {
  const { page, tab, size, device, button } = await open(t);
  await size("360");
  await tab("Food log");
  const row = button("Edit Dal tadka");
  const d = await device();
  await page.mouse.move(d.x + 200, d.y + 300);
  await page.mouse.wheel(0, 2000);
  await page.waitForTimeout(150);
  const top = async () => { const w = await device(), b = await row.boundingBox(); return b.y + b.height > w.y && b.y < w.y + w.height; };
  assert.ok(await top(), "row in sight before");
  await size("640");
  await page.waitForTimeout(150);
  assert.ok(await top(), "row in sight on its side");
  await size("360");
  await page.waitForTimeout(150);
  assert.ok(await top(), "row in sight again");
});

// The preview has no Stop button; Android has, and StopReplyTest covers it.
const NO_STOP = { ...options, todo: "the preview does not draw Stop reply" };
test("NV-17 CL-26 turning the phone keeps a running reply and Stop", NO_STOP, async t => {
  const { page, app, size, button, composer } = await open(t);
  await page.locator("#preview-connections").selectOption("stuck-reply", { force: true });
  await composer().fill("invented question while turning");
  await button("Send").click();
  await app.getByText("Working on your request…").waitFor();
  await size("640");
  assert.ok(await button("Stop reply").count(), "Stop while working");
  await app.getByText("Still working. This can take a little longer.").waitFor();
  await size("360");
  assert.ok(await button("Stop reply").count(), "Stop while still working");
  await app.getByText("The reply was interrupted. Try again.").waitFor();
  assert.equal(await app.getByText("invented question while turning", { exact: true }).count(), 1);
});

test("CL-26 Stop during Still working keeps the message and offers Retry, and nothing restarts by itself", NO_STOP, async t => {
  const { page, app, button, composer } = await open(t);
  await page.locator("#preview-connections").selectOption("stuck-reply", { force: true });
  await composer().fill("invented slow question");
  await button("Send").click();
  await app.getByText("Still working. This can take a little longer.").waitFor();
  await button("Stop reply").click();
  await button("Retry").waitFor();
  await page.waitForTimeout(3000);
  assert.equal(await app.getByText("Working on your request…").count(), 0);
  assert.equal(await app.getByText("Still working. This can take a little longer.").count(), 0);
  assert.equal(await app.getByText("invented slow question", { exact: true }).count(), 1);
  assert.equal(await button("Retry").count(), 1);
});

test("CL-26 a stuck reply never restarts by itself, and a second stuck try ends the same way", options, async t => {
  const { page, app, button, composer } = await open(t);
  await page.locator("#preview-text").selectOption("large");
  await page.locator("#preview-connections").selectOption("stuck-reply", { force: true });
  await composer().fill("invented stuck question");
  await button("Send").click();
  const ended = app.getByText("The reply was interrupted. Try again.");
  await ended.waitFor();
  await page.waitForTimeout(3000);
  assert.equal(await app.getByText("Working on your request…").count(), 0);
  await button("Retry").click();
  await app.getByText("Still working. This can take a little longer.").waitFor();
  await ended.waitFor();
  assert.equal(await ended.count(), 1);
  assert.equal(await app.getByText("invented stuck question", { exact: true }).count(), 1);
});

test("MN-05 the calendar button ends the Chats row and is 48px", options, async t => {
  const { app, button, size } = await open(t);
  for (const value of ["360", "640"]) {
    await size(value);
    await button("Menu").click();
    const row = await app.getByRole("dialog").getByText("Chats", { exact: true }).boundingBox();
    const b = await button("Open a day").boundingBox(), menu = await app.getByRole("dialog").boundingBox();
    assert.ok(b.width >= 48 && b.height >= 48, value);
    assert.ok(b.x > row.x && b.x + b.width > menu.x + menu.width - 40, value);
    assert.ok(row.y + row.height / 2 > b.y && row.y + row.height / 2 < b.y + b.height, value);
    await app.page().keyboard.press("Escape");
    await app.getByRole("dialog").waitFor({ state: "hidden" });
  }
});

test("MN-05 a draft stays with its own day", options, async t => {
  const { day, composer } = await open(t);
  await composer().fill("today's invented draft");
  await day(daysAgo(21));
  assert.equal(await composer().inputValue(), "");
  await composer().fill("old day's invented draft");
  await day(daysAgo(0));
  assert.equal(await composer().inputValue(), "today's invented draft");
  await day(daysAgo(21));
  assert.equal(await composer().inputValue(), "old day's invented draft");
});

test("MN-05 the same empty day twice makes no history row, then one once used", options, async t => {
  const { page, app, button, day, label, composer } = await open(t);
  const date = daysAgo(50), name = await label(date);
  const rows = async () => { await button("Menu").click(); await app.getByRole("dialog").waitFor();
    const count = await app.getByRole("dialog").getByText(name).count(); await page.keyboard.press("Escape"); await app.getByRole("dialog").waitFor({ state: "hidden" }); return count; };
  await day(date); await day(date);
  assert.equal(await rows(), 0);
  await composer().fill("250 mL water");
  await button("Send").click();
  await app.getByText("250 mL water").first().waitFor();
  await day(daysAgo(0)); await day(date);
  await app.getByText("250 mL water").first().waitFor();
  assert.equal(await rows(), 1);
});

test("MN-05 odd dates: a leap day and 1999 open, an empty date and tomorrow do not, Cancel changes nothing", options, async t => {
  const { app, button, day } = await open(t);
  const title = app.getByRole("heading", { level: 1 });
  await day("2024-02-29");
  assert.match(await title.innerText(), /29 Feb/);
  await day("1999-01-01");
  assert.match(await title.innerText(), /1 Jan/);
  await button("Menu").click();
  await button("Open a day").click();
  for (const value of ["", daysAgo(-1)]) {
    await app.getByLabel("Day", { exact: true }).fill(value);
    await button("OK").click();
    await app.getByText("Choose today or a day before it.").waitFor();
  }
  await button("Cancel").click();
  assert.match(await title.innerText(), /1 Jan/);
});

test("TS-06 from an old day's log, the tabs show today and the chat its day", options, async t => {
  const { app, button, day, label, tab, composer } = await open(t);
  const date = daysAgo(15), name = await label(date), strip = button(/Open food log for/, false);
  await day(date);
  await composer().fill("kept draft");
  await strip.click();
  await app.getByRole("heading", { name }).waitFor();
  await tab("Food log");
  await app.getByRole("heading", { name: "Today" }).waitFor();
  assert.equal(await button("Back").count(), 0);
  await tab("Chat");
  await composer().waitFor();
  await day(date);
  assert.equal(await composer().inputValue(), "kept draft");
});

test("TS-06 Dashboard, old day's strip, Back returns to the chat with its scroll position", options, async t => {
  const { page, app, button, day, label, tab, size, device } = await open(t);
  await size("640");
  await tab("Dashboard");
  await tab("Chat");
  await day(daysAgo(1));
  const d = await device();
  await page.mouse.move(d.x + 350, d.y + 220);
  await page.mouse.wheel(0, -2000);
  await page.waitForTimeout(200);
  const probe = button("Dal tadka and two rotis for lunch.");
  const before = await probe.boundingBox();
  await button(/Open food log for/, false).click();
  await app.getByRole("heading", { name: "Yesterday" }).waitFor();
  await button("Back").click();
  await app.getByRole("heading", { level: 1 }).getByText(await label(daysAgo(1))).waitFor();
  await page.waitForTimeout(200);
  const after = await probe.boundingBox();
  assert.ok(Math.abs(before.y - after.y) < 3, `message was at ${before.y}, now ${after.y}`);
});

test("TS-06 the strip opens the log from the keyboard and at large text in the dark theme", options, async t => {
  const { page, app, button, day, label } = await open(t);
  await page.locator("#preview-text").selectOption("large");
  await page.locator("#preview-theme").selectOption("dark");
  await day(daysAgo(9));
  const strip = button(/Open food log for/, false);
  assert.ok((await strip.boundingBox()).height >= 48);
  await strip.focus();
  await page.keyboard.press("Enter");
  await app.getByRole("heading", { name: await label(daysAgo(9)) }).waitFor();
});

for (const [sex, floor] of [["", 1200], ["Female", 1200], ["Male", 1500], ["Other", null]]) {
  test(`CG-29 ${sex || "no sex set"}: the line shows only below the floor and never blocks Save`, options, async t => {
    const { page, app, button, tab, save } = await open(t);
    await tab("Profile");
    if (sex) {
      await button("Personal information").click();
      await app.getByLabel("Sex", { exact: true }).selectOption({ label: sex });
      await save();
      if (await button("Back").count()) await button("Back").click();
    }
    await button("Daily targets").click();
    const field = app.getByLabel("Calories per day"), seen = [];
    for (const value of ["500", "1199", "1200", "1201", "1499", "1500", "1501"]) {
      await field.fill(value);
      seen.push([value, await app.getByText(LOW).count() === 1]);
      assert.ok(await button("Save changes").isEnabled(), `Save at ${value}`);
    }
    if (floor === null) { t.diagnostic(`Other: ${JSON.stringify(seen)}`); return; }
    assert.deepEqual(seen, seen.map(([value]) => [value, Number(value) < floor]));
    await field.fill("900");
    await save();
    for (const name of ["Dashboard", "Food log", "Chat", "Meal plan"]) { await tab(name); assert.equal(await app.getByText("This is low for most adults").count(), 0, name); }
    await tab("Dashboard");
    await app.getByText(/of 900 kcal/).waitFor();
    assert.equal(await app.getByText(/well done|great|good job|nice/i).count(), 0);
    await tab("Profile");
    if (await app.getByLabel("Calories per day").count() === 0) await button("Daily targets").click();
    await app.getByText(LOW).waitFor();
    await button("Automatic").click();
    assert.equal(await page.locator("#app").getByText(LOW).count(), 0);
  });
}

test("CG-29 the line sits under the field, whole, at large text on a small phone", options, async t => {
  const { page, app, button, tab, size } = await open(t);
  await size("360");
  await page.locator("#preview-text").selectOption("large");
  await tab("Profile");
  await button("Daily targets").click();
  await app.getByLabel("Calories per day").fill("800");
  const field = await app.getByLabel("Calories per day").boundingBox(), next = await app.getByLabel("Protein per day").boundingBox();
  const line = app.getByText(LOW), box = await line.boundingBox();
  assert.ok(box.y >= field.y + field.height - 1 && box.y + box.height <= next.y);
  assert.ok(await line.evaluate(n => n.scrollWidth <= n.clientWidth + 1));
});

test("DH-52 UC-31 a comma, a point and Indian digits are the same amount; odd input is refused", options, async t => {
  const { app, button, tab } = await open(t);
  await tab("Dashboard");
  const total = async () => Number((await app.innerText()).match(/Fluids\s*([\d,.]+)\s*mL/)[1].replace(/,/g, ""));
  const added = [];
  for (const value of ["250,5", "250.5", " 250,5 ", "२५०.५"]) {
    const before = await total();
    await button("Add drink").click();
    await button("Custom amount").click();
    await app.getByLabel("Amount drunk in mL").fill(value);
    await button("Save").click();
    await app.getByRole("dialog").waitFor({ state: "hidden" });
    await app.getByText("Fluids").waitFor();
    await app.page().waitForFunction(b => Number(document.querySelector("#app").innerText.match(/Fluids\s*([\d,.]+)\s*mL/)?.[1].replace(/,/g, "")) !== b, before);
    added.push(await total() - before);
  }
  for (const value of added) assert.ok(Math.abs(value - 250.5) <= 1, `added ${added}`);
  await button("Add drink").click();
  await button("Custom amount").click();
  for (const value of ["1,234.5", "-2", "+5", "1.2.3", "1,2,3", "2 50", "abc", "", "0", "0,0", "1e3", "100001"]) {
    await app.getByLabel("Amount drunk in mL").fill(value);
    assert.ok(await button("Save").isDisabled(), `refuses "${value}"`);
  }
  await app.getByLabel("Amount drunk in mL").fill("100000");
  assert.ok(await button("Save").isEnabled(), "the top of the range");
});

test("DH-52 the bottle field takes a comma, and half of it", options, async t => {
  const { app, button, tab } = await open(t);
  await tab("Dashboard");
  const fluids = async () => Number((await app.innerText()).match(/Fluids\s*([\d,.]+)\s*mL/)[1].replace(/,/g, ""));
  const before = await fluids();
  await button("Add drink").click();
  await button("My bottle").click();
  await app.getByLabel("Bottle capacity in mL").fill("701,0");
  await button("Half bottle").click();
  assert.equal(await app.getByLabel("Bottle capacity in mL").inputValue(), "701,0");
  await button("Save").click();
  await app.getByRole("dialog").waitFor({ state: "hidden" });
  await app.page().waitForFunction(b => Number(document.querySelector("#app").innerText.match(/Fluids\s*([\d,.]+)\s*mL/)?.[1].replace(/,/g, "")) !== b, before);
  assert.ok(Math.abs(await fluids() - before - 350.5) <= 1);
});

test("UC-31 the drink amount is selected on focus and shows a decimal keypad", { ...options, todo: "UC-31 is approved, not built" }, async t => {
  const { page, app, button, tab } = await open(t);
  await tab("Dashboard");
  await button("Add drink").click();
  await button("Custom amount").click();
  const field = app.getByLabel("Amount drunk in mL");
  await field.fill("400");
  await button("Water").focus();
  await field.click();
  await page.keyboard.type("90");
  assert.equal(await field.getAttribute("inputmode"), "decimal");
  assert.equal(await field.inputValue(), "90");
});
