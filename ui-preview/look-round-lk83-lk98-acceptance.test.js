"use strict";
// Black-box acceptance tests for spec/30-app-look.md LK-83..LK-98 (preview side).
const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./views.js");
const O = require("./onboarding.js");

// Walk every object in a view descriptor (children, footer and any nested fields).
const flat = root => { const out = []; const walk = n => { if (!n || typeof n !== "object") return; if (Array.isArray(n)) return n.forEach(walk); out.push(n); Object.values(n).forEach(v => { if (v && typeof v === "object") walk(v); }); }; walk(root); return out; };
const texts = view => flat(view).map(n => n.text).filter(Boolean);
const copy = view => flat(view).flatMap(n => Object.entries(n)
  .filter(([k, v]) => typeof v === "string" && !["type", "name", "key", "input", "variant", "kind"].includes(k))
  .map(([, v]) => v));
const buttons = view => flat(view).filter(n => n.type === "button");

test("LK-94 Usage with no AI requests in the period hides the chart and Where credits went", () => {
  const s = V.seed(); s.calls = [];
  const view = V.page(s, { page: "usage", fields: {}, data: {}, settingsDetails: { usageCalls: true } });
  const t = texts(view);
  assert.ok(t.includes("No AI requests in this period."));
  assert.ok(t.includes("They appear here after you chat."));
  assert.ok(t.indexOf("They appear here after you chat.") > t.indexOf("No AI requests in this period."), "hint sits under the empty line");
  assert.ok(!t.includes("Where credits went"));
  assert.ok(!flat(view).some(n => n.type === "usageSwatch"), "no feature rows when empty");
});

test("LK-94 Usage with requests still shows Where credits went (control case)", () => {
  const t = texts(V.page(V.seed(), { page: "usage", fields: {}, data: {}, settingsDetails: { usageCalls: true } }));
  assert.ok(t.includes("Where credits went"));
  assert.ok(!t.includes("No AI requests in this period."));
});

test("LK-94 UC-18 an empty drink day shows only the drinks line, no 0 mL line", () => {
  const s = V.seed(); s.drinks = [];
  const t = texts(V.page(s, { page: "drinks", period: "Today", data: {} }));
  assert.ok(t.includes("No drinks logged. Tap + to add one."));
  assert.ok(!t.some(x => /^0\s*m[lL]\b/.test(x) || /\b0 mL\b/.test(x)), "no second 0 mL line: " + JSON.stringify(t));
});

test("LK-94 My Foods search with no match names the query and the next step", () => {
  const s = V.seed();
  const t = texts(V.page(s, { page: "foods", data: {}, fields: {}, query: "zzqx noodle" }));
  assert.ok(t.includes("No saved food matches \u201czzqx noodle\u201d. Tap + to add it."), JSON.stringify(t));
});

test("LK-94 My Foods search that matches shows no empty line", () => {
  const s = V.seed();
  const t = texts(V.page(s, { page: "foods", data: {}, fields: {}, query: "dal" }));
  assert.ok(!t.some(x => x.startsWith("No saved food matches")));
});

test("LK-97 Settings and Credits Usage rows read AI requests and credits used", () => {
  for (const page of ["settings", "credits"]) {
    const row = flat(V.page(V.seed(), { page, data: {}, fields: {} })).find(n => n.label === "Usage");
    assert.ok(row, page + " has a Usage row");
    assert.equal(row.detail, "AI requests and credits used", page);
    assert.ok(!/token/i.test(row.detail));
  }
});

test("LK-93 Credits step with credits loaded shows Continue and Redeem voucher, no Skip", () => {
  const onb = { ...O.start(), step: 5, credits: { state: "loaded", available: true } };
  const b = buttons(V.page(V.seed(), { page: "onboarding", data: {}, onboarding: onb }));
  const labels = b.map(n => n.label);
  assert.ok(labels.includes("Continue"), JSON.stringify(labels));
  assert.ok(labels.includes("Redeem voucher"));
  assert.ok(!labels.includes("Skip"));
  const cont = b.find(n => n.label === "Continue"), redeem = b.find(n => n.label === "Redeem voucher");
  assert.equal(cont.variant, "primary");
  assert.notEqual(redeem.variant, "primary", "Redeem voucher becomes secondary");
  assert.ok(cont.action, "Continue acts");
});

test("LK-93 Continue marks the Credits step done, not skipped", () => {
  const onb = { ...O.start(), step: 5, credits: { state: "loaded", available: true } };
  const states = O.stepStates(O.advance(onb, "done")).map(s => s.state);
  assert.equal(states[4], "done");
  const cont = buttons(V.page(V.seed(), { page: "onboarding", data: {}, onboarding: onb })).find(n => n.label === "Continue");
  assert.ok(!JSON.stringify(cont.action).includes("Skip") && !JSON.stringify(cont.action).includes("onbSkip"), JSON.stringify(cont.action));
});

test("LK-93 while credits load, and with no credits, the step is unchanged (Skip remains)", () => {
  for (const credits of [{ state: "loading" }, { state: "loaded", available: false }, { state: "unavailable" }]) {
    const onb = { ...O.start(), step: 5, credits };
    const labels = buttons(V.page(V.seed(), { page: "onboarding", data: {}, onboarding: onb })).map(n => n.label);
    assert.ok(labels.includes("Skip"), JSON.stringify(credits));
    assert.ok(labels.includes("Redeem voucher"));
    assert.ok(!labels.includes("Continue"), JSON.stringify(credits));
  }
});

test("LK-91 Discard on the Unfinished food card opens a confirm first", () => {
  const s = V.seed(); s.foodSession = { draft: { name: "Sample poha" } };
  const discard = buttons(V.page(s, { page: "foods", data: {}, fields: {} })).find(n => n.label === "Discard");
  assert.ok(discard, "card has Discard");
  assert.equal(discard.action[0], "open");
  assert.equal(discard.action[1], "discardFoodSession");
  const dialog = V.overlay(s, { page: "foods", data: {}, modal: { id: "discardFoodSession", data: {}, draft: {} } });
  assert.equal(dialog.title, "Discard this draft?");
  const confirm = buttons(dialog).find(n => n.label === "Discard");
  assert.equal(confirm.variant, "danger");
  assert.ok(buttons(dialog).some(n => n.action && n.action[0] === "close"), "a way to keep the draft");
});

test("LK-91 Discard on a failed chat reply asks Delete this message and its photos?", () => {
  const s = V.seed();
  s.chats[0].messages.push({ role: "user", text: "Two idlis", photos: [V.samplePhoto], unanswered: true, failure: "network" });
  const discard = buttons(V.page(s, { page: "day", data: {}, composer: "", photos: [] })).find(n => n.label === "Discard");
  assert.ok(discard, "failed reply has Discard");
  assert.equal(discard.action[0], "open");
  assert.equal(discard.action[1], "discardFailedReply");
  const dialog = V.overlay(s, { page: "day", data: {}, modal: { id: "discardFailedReply", data: discard.action[2], draft: {} } });
  assert.equal(dialog.title, "Delete this message and its photos?");
  const b = buttons(dialog);
  assert.ok(b.some(n => n.variant === "danger" && n.action && n.action[0] !== "close"), "a danger confirm");
  assert.ok(b.some(n => n.action && n.action[0] === "close"), "a way to keep it");
});

test("LK-91 UC-17 confirm actions are danger: Leave, Disconnect, Clear plan, Remove entry, Discard changes", () => {
  const s = { ...V.seed(), signed: true, drive: true, driveFiles: [{ id: 1 }] };
  const cases = [["leaveSetup", {}, "Leave"], ["driveAccount", { account: V.demo.email }, "Disconnect"],
    ["clearPlan", {}, "Clear plan"], ["removeFood", {}, "Remove entry"], ["discardChanges", {}, "Discard"]];
  for (const [id, data, label] of cases) {
    const b = buttons(V.overlay(s, { page: "day", data: {}, modal: { id, data, draft: {} } })).find(n => n.label === label);
    assert.ok(b, id + " has " + label);
    assert.equal(b.variant, "danger", id);
  }
  const keep = buttons(V.overlay(s, { modal: { id: "discardChanges", data: {}, draft: {} } })).map(n => n.label);
  assert.ok(keep.includes("Keep editing"));
});

test("LK-97 no lowercase ml unit label in any preview page or overlay copy; volume is mL", () => {
  const src = require("fs").readFileSync(require("path").join(__dirname, "views.js"), "utf8");
  const ids = [...new Set([...src.matchAll(/case "([a-zA-Z]+)"/g)].map(m => m[1]))];
  const s = { ...V.seed(), signed: true }; const food = s.foods[0];
  const out = new Set();
  for (const id of ids) for (const data of [{}, { food }, { food: V.product }, { index: 0 }, { missing: true }]) {
    try { copy(V.overlay(s, { page: "day", data: {}, fields: {}, modal: { id, data, draft: { ...food } }, review: { foods: [V.product], drinks: [] } })).forEach(t => out.add(t)); } catch (_) { /* fixture not valid for this overlay */ }
    try { copy(V.page(s, { page: id, data: {}, fields: {} })).forEach(t => out.add(t)); } catch (_) { /* not a page */ }
  }
  assert.ok(out.size > 500, "sweep rendered real copy");
  const offenders = [...out].filter(t => /\bml\b/.test(t));
  assert.deepEqual(offenders, []);
  assert.ok(![...out].includes("Per 100 ml"));
  assert.ok(![...out].some(t => /g or ml/.test(t)));
  assert.ok([...out].some(t => /g or mL/.test(t)), "editor names the equivalent unit as g or mL");
});

test("LK-97 catalog-sharing confirmation action reads Save and share, not OK", () => {
  const s = V.seed();
  const dialog = V.overlay(s, { modal: { id: "shareCatalogProduct", data: { food: { ...V.product, code: V.unknownBarcode, source: "label_photo" }, seed: false } } });
  const labels = buttons(dialog).map(n => n.label);
  assert.ok(labels.includes("Save and share"), JSON.stringify(labels));
  assert.ok(!labels.includes("OK"));
});

test("LK-97 opening the label camera from a missing barcode is Photograph the label", () => {
  const s = V.seed();
  const labels = buttons(V.overlay(s, { page: "chat", fields: {}, modal: { id: "barcode", data: { missing: true }, draft: { code: V.unknownBarcode } } })).map(n => n.label);
  assert.ok(labels.includes("Photograph the label"), JSON.stringify(labels));
});
