"use strict";
// LK-111..LK-115 (spec 30, "Ruled and solid") from the user's side, written from the spec only, with the
// neighbouring rules they must not break: CF-11, CF-15, LK-69, LK-86, LK-95, FL-09 and NV-17.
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
const options = { skip: !chromium && "Playwright not installed", timeout: 90000 };
const TABS = ["Dashboard", "Food log", "Chat", "Meal plan", "Profile"];
const CLEAR = "rgba(0, 0, 0, 0)";
const rgb = hex => `rgb(${[1, 3, 5].map(i => parseInt(hex.slice(i, i + 2), 16)).join(", ")})`;
const THEMES = Object.fromEntries(Object.entries({
  light: { primary: "#0E7A43", onPrimary: "#FFFFFF", accent: "#0E7A43", muted: "#65736B", surface: "#FFFFFF", raised: "#F3F6F4", border: "#DDE5E0", s1: "#2A78D6", s2: "#EB6834", s3: "#1BAF7A" },
  dark: { primary: "#0E7A43", onPrimary: "#FFFFFF", accent: "#3CC27A", muted: "#A1A7A3", surface: "#1E1E1E", raised: "#262727", border: "#303131", s1: "#3987E5", s2: "#D95926", s3: "#199E70" }
}).map(([theme, set]) => [theme, Object.fromEntries(Object.entries(set).map(([k, v]) => [k, rgb(v)]))]));

async function open(t, { change, theme = "light", size, text, motion = "reduce" } = {}) {
  const server = spawn("python3", ["-u", path.join(__dirname, "serve.py"), "--port", "0"], { stdio: ["ignore", "pipe", "ignore"] });
  t.after(() => server.kill());
  const url = await new Promise((resolve, reject) => {
    server.stdout.on("data", d => { const m = String(d).match(/http:\/\/127\.0\.0\.1:\d+/); if (m) resolve(`${m[0]}/`); });
    server.on("exit", () => reject(new Error("preview server did not start")));
  });
  const browser = await chromium.launch({ headless: true });
  t.after(() => browser.close());
  const page = await (await browser.newContext({ viewport: { width: 1280, height: 1400 }, reducedMotion: motion, hasTouch: false })).newPage();
  await page.goto(url);
  await page.evaluate(([key, source]) => {
    const d = Ahaarly.seed(); d.signed = true; d.settings.key = true;
    if (source) (0, eval)(source)(d);
    localStorage.setItem(key, JSON.stringify(d));
  }, [KEY, change && `(${change.toString()})`]);
  await page.reload();
  page.setDefaultTimeout(6000);
  await page.locator("#preview-theme").selectOption(theme);
  if (size) await page.locator("#preview-size").selectOption(size);
  if (text) await page.locator("#preview-text").selectOption(text);
  const app = page.locator("#app");
  const button = (name, exact = true) => app.getByRole("button", { name, exact });
  const tab = name => app.getByRole("navigation", { name: "Main" }).getByRole("button", { name, exact: true }).click();
  return { page, app, button, tab, c: THEMES[theme] };
}

const style = (locator, pseudo) => locator.evaluate((n, q) => {
  const s = getComputedStyle(n, q), r = n.getBoundingClientRect();
  return { bg: s.backgroundColor, color: s.color, weight: s.fontWeight, size: s.fontSize, line: s.lineHeight, numeric: `${s.fontVariantNumeric} ${s.fontFeatureSettings}`,
    border: s.borderTopWidth, borderColor: s.borderTopColor, radius: s.borderTopLeftRadius, shadow: s.boxShadow, content: s.content,
    top: s.top, left: s.left, right: s.right, width: s.width, height: s.height, x: r.x, y: r.y, w: r.width, h: r.height };
}, pseudo || null);

// Controls a user cannot reach, smaller than 48px, past the window's side, and text cut at its side.
const audit = (page, within = "#app") => page.evaluate(async within => {
  const app = document.querySelector("#app"), device = document.querySelector(".preview-device").getBoundingClientRect(), out = [];
  const name = n => (n.getAttribute("aria-label") || n.innerText || n.tagName).trim().replace(/\s+/g, " ").slice(0, 50);
  const shown = n => { const r = n.getBoundingClientRect(); return r.width > 1 && r.height > 1 && n.checkVisibility({ opacityProperty: true, visibilityProperty: true }); };
  const roots = [...document.querySelectorAll(within)], all = selector => roots.flatMap(root => [...root.querySelectorAll(selector)]);
  for (const n of all("button")) {
    if (!shown(n) || n.closest("[inert], [aria-hidden=true]")) continue;
    n.scrollIntoView({ block: "center" });
    await new Promise(done => setTimeout(done, 30));
    const r = n.getBoundingClientRect(), hit = document.elementFromPoint(r.x + r.width / 2, r.y + r.height / 2);
    if (!hit || !(n.contains(hit) || hit.contains(n))) out.push(`"${name(n)}" is covered or out of view`);
    if (r.height < 47.5 || r.width < 47.5) out.push(`"${name(n)}" is ${Math.round(r.width)} x ${Math.round(r.height)}`);
    if (r.left < device.left - 1 || r.right > device.right + 1) out.push(`"${name(n)}" runs past the window's side`);
  }
  for (const n of all("h1, h2, h3, p, button, strong, span")) {
    if (!shown(n) || !n.innerText?.trim()) continue;
    const r = n.getBoundingClientRect(), card = n.closest(".card, .meal-group");
    if (/hidden|clip/.test(getComputedStyle(n).overflowX) && n.scrollWidth > n.clientWidth + 1) out.push(`text cut: "${name(n)}"`);
    if (card) { const b = card.getBoundingClientRect(); if (r.right > b.right + 1 || r.left < b.left - 1) out.push(`"${name(n)}" spills out of its card`); }
  }
  return [...new Set(out)];
}, within);

// Text nodes that run into each other inside one box.
const overlaps = (locator) => locator.evaluate(root => {
  const boxes = [], walk = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
  for (let n; (n = walk.nextNode());) {
    if (!n.textContent.trim()) continue;
    const range = document.createRange(); range.selectNodeContents(n);
    // Lines hidden by a line clamp still have boxes, so each is clipped to what shows.
    let clip = n.parentElement;
    while (clip !== root && !/hidden|clip/.test(getComputedStyle(clip).overflowY)) clip = clip.parentElement;
    const c = clip.getBoundingClientRect();
    for (const r of range.getClientRects()) if (r.top < c.bottom - 2) boxes.push({ text: n.textContent.trim(), n, r });
  }
  const out = [];
  boxes.forEach((a, i) => boxes.slice(i + 1).forEach(b => {
    if (a.n !== b.n && Math.min(a.r.right, b.r.right) - Math.max(a.r.left, b.r.left) > 1 && Math.min(a.r.bottom, b.r.bottom) - Math.max(a.r.top, b.r.top) > 3) out.push(`"${a.text}" over "${b.text}"`);
  }));
  return out;
});

// ---------- LK-111 ----------
const SEGMENTS = [
  ["Food log and My Foods", async u => u.tab("Food log"), ["Food log", "My Foods"]],
  ["Dashboard period", async u => u.tab("Dashboard"), ["Today", "Last 7 days"]],
  ["Usage period", async u => { await u.tab("Profile"); await u.button("Settings").click(); await u.button("Usage").click(); }, ["Today", "7 days", "30 days"]],
  ["Automatic or Fixed", async u => { await u.tab("Profile"); await u.button("Daily targets").click(); }, ["Automatic", "Fixed"]]
];
for (const theme of ["light", "dark"]) for (const [title, go, names] of SEGMENTS) {
  test(`LK-111 ${title}, ${theme}: solid selected segment, muted others, raised track`, options, async t => {
    const u = await open(t, { theme });
    await go(u);
    const wrong = [];
    for (const pick of names.slice().reverse()) {
      if (title === "Food log and My Foods") await u.button(pick).first().click(); // switches page
      else await u.app.locator("[aria-pressed]").filter({ hasText: pick }).first().click();
      for (const name of names) {
        const segment = u.app.locator("[aria-pressed]").filter({ hasText: name }).first();
        const s = await style(segment), selected = name === pick;
        assert.equal(await segment.getAttribute("aria-pressed"), String(selected), `${name} announced state`);
        const want = selected ? { bg: u.c.primary, color: u.c.onPrimary, weight: "600" } : { bg: CLEAR, color: u.c.muted };
        for (const [key, value] of Object.entries(want)) if (s[key] !== value) wrong.push(`${name} ${selected ? "selected" : "unselected"} ${key}: expected ${value}, got ${s[key]}`);
        assert.ok(s.h >= 47.5, `${name} height ${s.h}`);
        const track = await style(segment.locator(".."));
        if (track.bg !== u.c.raised) wrong.push(`track: expected ${u.c.raised}, got ${track.bg}`);
      }
    }
    assert.deepEqual([...new Set(wrong)], []);
  });
}

test("LK-95 the Dashboard period keeps its accent border on the solid segment", options, async t => {
  for (const theme of ["light", "dark"]) {
    const u = await open(t, { theme });
    await u.tab("Dashboard");
    const s = await style(u.app.locator("[aria-pressed=true]").first());
    assert.equal(s.borderColor, u.c.accent, theme);
    assert.ok(parseFloat(s.border) >= 1, `${theme} border ${s.border}`);
  }
});

// ---------- LK-112, NV-17 ----------
for (const [theme, size, text] of [["light", "412"], ["dark", "412"], ["light", "360", "large"], ["dark", "360", "large"]]) {
  test(`LK-112 bottom bar ${theme} ${size} ${text || "default"}: one top bar, accent, 600, no pill`, options, async t => {
    const u = await open(t, { theme, size, text });
    for (const name of TABS) {
      await u.tab(name);
      const nav = u.app.getByRole("navigation", { name: "Main" });
      for (const other of TABS) {
        const item = nav.getByRole("button", { name: other, exact: true }), bar = await style(item, "::before");
        const label = await style(item.locator("span")), icon = await style(item.locator("svg")), self = await style(item);
        if (other !== name) {
          assert.equal(bar.content, "none", `${other} has no bar on ${name}`);
          assert.equal(label.color, u.c.muted);
          continue;
        }
        assert.equal(await item.getAttribute("aria-current"), "page");
        assert.deepEqual([bar.height, bar.top, bar.left, bar.right, bar.bg], ["3px", "0px", "16px", "16px", u.c.accent], name);
        assert.deepEqual([label.color, icon.color, label.weight], [u.c.accent, u.c.accent, "600"], name);
        assert.deepEqual([self.bg, icon.bg], [CLEAR, CLEAR], "no pill");
        assert.ok(parseFloat(bar.width) >= 24, `bar ${bar.width} wide on ${name}`);
        const span = await item.locator("span").evaluate(n => ({ cut: n.scrollWidth > n.clientWidth + 1 }));
        assert.equal(span.cut, false, `${name} label cut`);
      }
      assert.deepEqual(await overlaps(nav), [], `tab labels overlap on ${name}`);
    }
  });
}

for (const [theme, size, text] of [["light", "600"], ["dark", "960"], ["light", "640", "large"]]) {
  test(`LK-112 NV-17 rail ${theme} ${size} ${text || "default"}: same bar on the start edge`, options, async t => {
    const u = await open(t, { theme, size, text });
    for (const name of TABS) {
      await u.tab(name);
      const nav = u.app.getByRole("navigation", { name: "Main" }), item = nav.getByRole("button", { name, exact: true });
      await item.scrollIntoViewIfNeeded();
      const bar = await style(item, "::before"), self = await style(item), rail = await style(nav), label = await style(item.locator("span"));
      const tops = await nav.getByRole("button").evaluateAll(all => all.map(n => Math.round(n.getBoundingClientRect().x)));
      assert.equal(new Set(tops).size, 1, "destinations are stacked");
      assert.deepEqual([bar.width, bar.bg, label.weight, label.color, self.bg], ["3px", u.c.accent, "600", u.c.accent, CLEAR], name);
      assert.ok(self.x + parseFloat(bar.left) >= rail.x - 0.5 && self.x + parseFloat(bar.left) <= rail.x + 8, `bar at the rail's start edge (${self.x + parseFloat(bar.left)} vs ${rail.x})`);
      assert.ok(parseFloat(bar.height) >= 16, `bar ${bar.height} tall`);
    }
  });
}

// ---------- LK-113 ----------
const card = meals => d => {
  const names = ["Invented dal", "Invented rice", "Invented curd", "Invented greens"];
  const chat = d.chats.find(c => c.id === d.dayChat);
  chat.messages = [{ role: "user", text: "Lunch" }, { role: "assistant", text: "Here is the estimate.",
    proposal: { foods: MEALS.map((meal, i) => ({ id: 901 + i, name: names[i % 4], amount: 1, unit: "bowl", kcal: 162, p: 4, c: 20, f: 2, fiber: 2, meal, date: Ahaarly.today, time: "13:05" })), drinks: [] } }];
};
const seeded = (meals, extra = "") => new Function("d", `const MEALS=${JSON.stringify(meals)};(${card().toString()})(d);${extra}`);
const proposal = u => u.app.locator(".proposal-card");
// Full-width 1px lines and every box drawn inside the card.
const drawing = locator => locator.evaluate((root, clear) => {
  const lines = [], boxes = [];
  for (const n of root.querySelectorAll("*")) {
    const s = getComputedStyle(n), r = n.getBoundingClientRect();
    if (r.width < 2 || n.closest("svg")) continue;
    const sides = ["Top", "Right", "Bottom", "Left"].filter(side => parseFloat(s[`border${side}Width`]) > 0 && s[`border${side}Style`] !== "none" && s[`border${side}Color`] !== clear);
    if (r.width > root.clientWidth * 0.8) {
      if (r.height <= 1.5 && s.backgroundColor !== clear) lines.push({ y: r.y, color: s.backgroundColor });
      else for (const side of ["Top", "Bottom"]) if (sides.includes(side)) lines.push({ y: side === "Top" ? r.top : r.bottom - 1, color: s[`border${side}Color`] });
    }
    if (r.height > 2 && !n.matches("button.primary") && (s.backgroundColor !== clear || sides.length === 4)) boxes.push(n.className || n.tagName);
  }
  return { lines: lines.sort((a, b) => a.y - b.y), boxes };
}, CLEAR);
const rows = u => proposal(u).locator(".proposal-edit");
const rowInfo = u => rows(u).evaluateAll(all => all.map(n => ({ label: n.getAttribute("aria-label"), text: n.innerText.replace(/\s+/g, " ").trim(), icons: [...n.querySelectorAll("use")].map(x => x.getAttribute("href")) })));

for (const [theme, size, text] of [["light", "412"], ["dark", "412"], ["light", "360", "large"], ["dark", "360", "large"], ["light", "840"]]) {
  test(`LK-113 receipt ${theme} ${size} ${text || "default"}: lines, one meal, text button, total, buttons`, options, async t => {
    const u = await open(t, { theme, size, text, change: seeded(["Lunch", "Lunch", "Lunch"]) });
    const card = proposal(u);
    const { lines, boxes } = await drawing(card);
    assert.deepEqual(boxes, [], "no box inside the card");
    const meal = await card.locator(".card-meal").boundingBox(), items = [];
    for (const row of await rows(u).all()) items.push(await row.boundingBox());
    const total = card.getByText("Total", { exact: true }), at = await total.boundingBox();
    const between = (from, to) => lines.filter(l => l.y >= from - 1.5 && l.y <= to + 1.5);
    assert.ok(between(meal.y + meal.height, items[0].y).length >= 1, "line under the meal control");
    for (let i = 1; i < items.length; i++) assert.equal(between(items[i - 1].y + items[i - 1].height, items[i].y).length, 1, `one line between items ${i} and ${i + 1}`);
    assert.ok(between(items.at(-1).y + items.at(-1).height, at.y).length >= 1, "line above Total");
    lines.forEach(l => assert.equal(l.color, u.c.border));
    for (const row of await rowInfo(u)) {
      assert.doesNotMatch(row.text, /Breakfast|Lunch|Snack|Dinner/);
      assert.deepEqual(row.icons.filter(href => href.startsWith("#meal-")), []);
    }
    const nameLeft = (await rows(u).first().locator("strong").first().boundingBox()).x;
    for (const save of await card.getByRole("button", { name: "Save to My Foods" }).all()) {
      const icon = await save.locator("svg").boundingBox();
      assert.ok(Math.abs(icon.x - nameLeft) <= 4, `Save to My Foods starts at ${icon.x}, item text at ${nameLeft}`);
      const s = await style(save);
      assert.deepEqual([s.bg, s.border], [CLEAR, "0px"], "a text button");
    }
    const figure = await style(total.locator("..").locator(":scope > *").last());
    assert.equal(figure.weight, "600");
    assert.match(figure.numeric, /tabular|tnum/, "tabular figures on the total");
    if (!text) assert.deepEqual([figure.size, figure.line], ["24px", "32px"], "titleLarge");
    else assert.ok(parseFloat(figure.size) > 24);
    const review = await card.getByRole("button", { name: "Review and save" }).boundingBox();
    const discard = await card.getByRole("button", { name: "Discard" }).boundingBox();
    const inner = await rows(u).first().boundingBox();
    assert.ok(Math.abs(review.x - inner.x) <= 1.5, "Review and save starts at the content edge");
    assert.ok(Math.abs(discard.x + discard.width - (inner.x + inner.width)) <= 1.5, "Discard ends at the content edge");
    assert.ok(discard.x - (review.x + review.width) <= 16, "Review and save fills the width left");
    assert.deepEqual(await overlaps(card), []);
    assert.deepEqual(await audit(u.page, ".proposal-card"), []);
  });
}

test("LK-113 several meals show each item's name and icon, and go when CF-15 sets one meal", options, async t => {
  const u = await open(t, { change: seeded(["Lunch", "Snack", "Dinner"]) });
  const before = await rowInfo(u);
  ["Lunch", "Snack", "Dinner"].forEach((meal, i) => {
    assert.match(before[i].text, new RegExp(meal));
    assert.ok(before[i].icons.includes(`#meal-${meal.toLowerCase()}`), `${meal} icon`);
  });
  await u.button("Several meals", false).click();
  await u.app.getByRole("dialog").getByRole("button", { name: "Breakfast" }).click();
  await u.button("Meal: Breakfast. Change for all items").waitFor();
  const after = await rowInfo(u);
  for (const row of after) { assert.doesNotMatch(row.text, /Breakfast/); assert.deepEqual(row.icons.filter(h => h.startsWith("#meal-")), []); }
  assert.deepEqual(after.map(r => r.label), before.map(r => r.label), "what a row is called did not change");
});

test("LK-113 one row changed by hand brings back every item's meal, and changing it back removes them", options, async t => {
  const u = await open(t, { change: seeded(["Lunch", "Lunch"]) });
  const change = async meal => {
    await u.button("Edit Invented rice").click();
    await u.app.getByRole("dialog").getByLabel(/^Meal/).selectOption(meal);
    await u.button("Apply").click();
    await u.app.getByRole("dialog").waitFor({ state: "detached" });
  };
  await change("Dinner");
  const mixed = await rowInfo(u);
  assert.match(mixed[0].text, /Lunch/);
  assert.match(mixed[1].text, /Dinner/);
  await change("Lunch");
  for (const row of await rowInfo(u)) assert.doesNotMatch(row.text, /Lunch/);
});

test("LK-113 a drink beside food rows does not make them repeat the meal", options, async t => {
  const u = await open(t, { change: seeded(["Lunch"], "d.chats.find(c=>c.id===d.dayChat).messages[1].proposal.drinks=[{id:990,name:'Invented buttermilk',amount:200,date:Ahaarly.today,time:'13:05'}];") });
  await proposal(u).getByText("Invented buttermilk").first().waitFor();
  assert.doesNotMatch((await rowInfo(u))[0].text, /Lunch/);
  assert.deepEqual((await drawing(proposal(u))).boxes, []);
  assert.deepEqual(await audit(u.page, ".proposal-card"), []);
});

test("LK-113 long name, huge numbers and a low confidence row stay inside the card at 360 large", options, async t => {
  const u = await open(t, { size: "360", text: "large", change: seeded(["Lunch", "Dinner"], "Object.assign(d.chats.find(c=>c.id===d.dayChat).messages[1].proposal.foods[0],{name:'Invented slow cooked mixed vegetable khichdi with extra ghee and roasted papad on the side',kcal:999999,p:99999,c:99999,f:99999,fiber:99999,low:true,confidence:'low',note:'Portion guessed from the description'});") });
  assert.deepEqual(await audit(u.page, ".proposal-card"), []);
  assert.deepEqual(await overlaps(proposal(u)), []);
});

test("CF-11 the review sheet still lists each row with its meal and no time, and saving nothing on Back", options, async t => {
  const u = await open(t, { change: seeded(["Lunch", "Lunch"]) });
  await u.button("Review and save").click();
  const sheet = u.app.getByRole("dialog");
  await sheet.getByText("2 items").waitFor();
  const text = await sheet.innerText();
  assert.equal((text.match(/Lunch/g) || []).length >= 2, true, "each row names its meal");
  assert.doesNotMatch(text, /13:05/);
  await sheet.getByRole("button", { name: /^(Back|Close)/ }).first().click();
  const logged = await u.page.evaluate(key => JSON.parse(localStorage.getItem(key)).foodLog.filter(f => f.name.startsWith("Invented")).length, KEY);
  assert.equal(logged, 0);
});

// ---------- LK-114, LK-115 ----------
const groups = u => u.app.locator(".meal-group");
for (const [theme, size, text] of [["light", "412"], ["dark", "412"], ["light", "360", "large"], ["dark", "360", "large"], ["light", "600"], ["dark", "960"]]) {
  test(`LK-114 LK-115 Food log ${theme} ${size} ${text || "default"}: summary card and one ruled card per meal`, options, async t => {
    const u = await open(t, { theme, size, text });
    await u.tab("Food log");
    const summary = u.app.locator(".food-log-totals"), energy = summary.locator(".totals-energy > *");
    const figure = await style(energy.first()), unit = await style(energy.nth(1));
    assert.equal(await energy.nth(1).innerText(), "kcal");
    assert.deepEqual([figure.weight, unit.color], ["600", u.c.muted]);
    assert.match(figure.numeric, /tabular|tnum/);
    if (!text) assert.deepEqual([figure.size, figure.line, unit.size], ["32px", "40px", "11px"], "headlineMedium and labelSmall");
    for (const [label, series] of [["Protein", "s3"], ["Carbs", "s1"], ["Fat", "s2"]]) {
      const metric = summary.locator(".metric").filter({ hasText: label });
      const dot = await style(metric.locator(".macro-dot")), name = await metric.getByText(label).boundingBox();
      assert.equal(dot.bg, u.c[series], `${label} dot`);
      assert.ok(dot.x + dot.w <= name.x + name.width && dot.x <= name.x + 1, `${label} dot before the label`);
    }
    const all = await groups(u).all();
    assert.equal(all.length, 3);
    let previous = await summary.boundingBox();
    for (const group of all) {
      const s = await style(group), box = await group.boundingBox();
      assert.deepEqual([s.bg, s.border, s.borderColor, s.radius, s.shadow], [u.c.surface, "1px", u.c.border, "16px", "none"]);
      assert.ok(Math.abs(box.y - (previous.y + previous.height) - 12) <= 0.75, `12px between cards, got ${box.y - previous.y - previous.height}`);
      previous = box;
      const { lines } = await drawing(group);
      const heading = await group.locator(".meal-heading").boundingBox();
      const entries = await group.locator(".log-entry").all();
      assert.equal(lines.length, entries.length, `a line under the heading and between entries: ${lines.length} lines, ${entries.length} entries`);
      const first = await entries[0].boundingBox();
      assert.ok(lines[0].y >= heading.y + heading.height - 1.5 && lines[0].y <= first.y + 1.5, "first line sits between the heading and the first entry");
      lines.forEach(l => assert.equal(l.color, u.c.border));
      assert.match(await group.locator(".meal-heading").innerText(), /\d[\d,]* kcal/);
      assert.deepEqual(await overlaps(group), []);
    }
    assert.deepEqual(await overlaps(summary), []);
    assert.deepEqual(await audit(u.page), []);
  });
}

test("LK-115 two entries in a meal have a line between them; actions stay (FL-09)", options, async t => {
  const u = await open(t, { change: d => { d.foodLog.push({ ...d.foodLog.find(f => f.id === 11), id: 901, name: "Invented rice", synced: false }); } });
  await u.tab("Food log");
  const lunch = groups(u).filter({ hasText: "Lunch" });
  const entries = await lunch.locator(".log-entry").all();
  assert.equal(entries.length, 2);
  const { lines } = await drawing(lunch);
  assert.equal(lines.length, 2);
  const first = await entries[0].boundingBox(), second = await entries[1].boundingBox();
  assert.ok(lines[1].y >= first.y + first.height - 1.5 && lines[1].y <= second.y + 1.5);
  await u.button("Options for Dal tadka").click();
  const menu = u.app.getByRole("dialog");
  for (const name of ["Edit", "Remove", "Save to My Foods"]) await menu.getByText(name, { exact: false }).first().waitFor({ timeout: 2000 }).catch(() => assert.fail(`menu lacks ${name}`));
});

test("LK-115 long press opens the menu and a tap on the row opens the editor", options, async t => {
  const u = await open(t);
  await u.tab("Food log");
  const row = u.button("Edit Dal tadka");
  const box = await row.boundingBox();
  await u.page.mouse.move(box.x + 20, box.y + 20); await u.page.mouse.down();
  await u.page.waitForTimeout(800); await u.page.mouse.up();
  await u.app.getByRole("dialog").getByText("Remove").first().waitFor();
  await u.page.keyboard.press("Escape");
  await u.app.getByRole("dialog").waitFor({ state: "detached" });
  await row.click();
  await u.app.getByRole("dialog").getByRole("textbox", { name: "Quantity", exact: true }).waitFor();
});

test("LK-115 LK-69 removing a meal's only entry removes its card and totals follow", options, async t => {
  for (const motion of ["reduce", "no-preference"]) {
    const u = await open(t, { motion });
    await u.tab("Food log");
    await u.button("Options for Dal tadka").click();
    await u.app.getByRole("dialog").getByRole("button", { name: /^Remove/ }).click();
    const confirm = u.app.getByRole("dialog").getByRole("button", { name: /^Remove/ });
    await confirm.click();
    await u.app.getByRole("button", { name: "Edit Dal tadka" }).waitFor({ state: "detached" });
    await u.page.waitForTimeout(800);
    assert.equal(await groups(u).count(), 2, `${motion}: no empty card left`);
    assert.match(await u.app.locator(".food-log-totals").innerText(), /740/);
    const [a, b] = [await groups(u).nth(0).boundingBox(), await groups(u).nth(1).boundingBox()];
    assert.ok(Math.abs(b.y - a.y - a.height - 12) <= 0.75);
  }
});

test("LK-115 LK-86 long names, huge figures, a failed sync and Health Connect only rows at 360 large", options, async t => {
  const u = await open(t, { size: "360", text: "large", change: d => {
    Object.assign(d.foodLog.find(f => f.id === 10), { name: "Invented slow cooked mixed vegetable khichdi with extra ghee and roasted papad on the side", kcal: 999999, p: 99999, c: 99999, f: 99999, amount: 100000 });
    Object.assign(d.foodLog.find(f => f.id === 11), { synced: false, failed: true, syncFailed: true, status: "sync_failed", state: "sync_failed" });
    d.healthOnly[0].date = Ahaarly.today;
  } });
  await u.tab("Food log");
  assert.deepEqual(await audit(u.page), []);
  for (const group of await groups(u).all()) assert.deepEqual(await overlaps(group), []);
  assert.deepEqual(await overlaps(u.app.locator(".food-log-totals")), []);
});

test("LK-114 missing macros read as figures, never as broken text", options, async t => {
  const u = await open(t, { change: d => { d.foodLog = [{ id: 901, name: "Invented broth", amount: 1, unit: "cup", meal: "Dinner", time: "20:00", date: Ahaarly.today, synced: true }]; } });
  await u.tab("Food log");
  const text = await u.app.locator("[data-page]").innerText();
  assert.doesNotMatch(text, /undefined|NaN|null/);
  assert.equal(await groups(u).count(), 1);
});

test("LK-115 an empty day has no empty meal card", options, async t => {
  const u = await open(t, { change: d => { d.foodLog = []; d.healthOnly = []; } });
  await u.tab("Food log");
  assert.equal(await groups(u).count(), 0);
  assert.doesNotMatch(await u.app.locator("[data-page]").innerText(), /undefined|NaN|null/);
});
