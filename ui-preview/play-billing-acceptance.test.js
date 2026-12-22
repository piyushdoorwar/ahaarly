"use strict";
// 43 BL-07..BL-25: tester's black-box acceptance checks for the preview's Google Play Billing, written from the
// spec and the preview's public functions and rendered view trees only.
const test = require("node:test"), assert = require("node:assert/strict");
const fs = require("node:fs"), path = require("node:path");
const B = require("./billing.js"), V = require("./views.js"), O = require("./onboarding.js");

const nodes = n => n ? Array.isArray(n) ? n.flatMap(nodes) : [n, ...(n.children || []).flatMap(nodes)] : [];
const all = view => [...nodes(view), ...(view?.footer || []).flatMap(nodes)];
const texts = list => list.flatMap(n => [n.text, n.label, n.title, n.validity, n.price]).filter(v => typeof v === "string");
const has = (list, s) => texts(list).some(t => t === s || t.includes(s));
const buttons = (list, label) => list.filter(n => n.type === "button" && n.label === label);
const page = (ui, s = V.seed()) => all(V.page(s, { data: {}, fields: {}, ...ui }));
const ref = "kyuXtJ0Gg8pCS-4lemn_jUY3NlHbdL84CQJMDiD4vIY";

// ---------- BL-25 fixtures ----------

const LABELS = {
  "billing-working": "Billing: working",
  "billing-pending": "Billing: pending payment",
  "billing-play-unavailable": "Billing: Google Play unavailable",
  "billing-not-offered": "Billing: not offered",
  "billing-offline-after-payment": "Billing: Ahaarly offline after payment",
  "billing-other-account": "Billing: other account",
  "billing-owed": "Billing: owed after refund",
  "billing-terms": "Billing: Terms not accepted"
};

test("BL-25 the eight Connections fixtures exist with the spec's labels", () => {
  for (const [mode, label] of Object.entries(LABELS)) {
    assert.ok(B.isFixture(mode), mode);
    assert.equal(B.FIXTURES[mode].label, label);
  }
  const html = fs.readFileSync(path.join(__dirname, "index.html"), "utf8");
  for (const [mode, label] of Object.entries(LABELS)) assert.ok(html.includes(`<option value="${mode}">${label}</option>`), mode);
  assert.equal(B.isFixture("working"), false);
});

test("BL-07 every offered fixture's summary carries playBilling and pendingPurchases", () => {
  for (const mode of Object.keys(LABELS)) {
    const sum = B.summary(mode);
    assert.ok(sum, mode);
    assert.ok(Array.isArray(sum.pendingPurchases), mode + " pendingPurchases always present");
    if (mode === "billing-not-offered") assert.equal(sum.playBilling, null);
    else {
      assert.equal(sum.playBilling.accountRef.length, 43);
      assert.deepEqual(sum.playBilling.packs.map(p => p.productId), ["credits_trial_30", "credits_200", "credits_500"]);
    }
  }
  assert.equal(B.summary("working"), null);
});

// ---------- BL-09 configuration parsing ----------

const pb = (packs, accountRef = ref) => ({ playBilling: { accountRef, packs }, pendingPurchases: [] });
const p = (productId, credits = 200, validityDays = 60) => ({ productId, credits, validityDays });

test("BL-09 missing or null playBilling is unavailable", () => {
  assert.equal(B.config({}).available, false);
  assert.equal(B.config({ playBilling: null }).available, false);
  assert.equal(B.config(null).available, false);
  assert.equal(B.config(undefined).available, false);
});

test("BL-09 bad and 65-character references are unavailable, 64 is accepted", () => {
  for (const bad of ["", "a+b", "a/b", "a=", "a b", "\u00e9"]) assert.equal(B.config(pb([p("credits_200")], bad)).available, false, bad);
  assert.equal(B.config(pb([p("credits_200")], "x".repeat(64))).available, true);
  assert.equal(B.config(pb([p("credits_200")], "x".repeat(65))).available, false);
  assert.equal(B.config(pb([p("credits_200")], 123)).available, false);
});

test("BL-09 one bad pack among good ones is dropped; all bad is unavailable", () => {
  const c = B.config(pb([p("credits_200"), p("BAD"), p("credits_0", 0), p("credits_x", 10001), p("credits_y", 10, 366), p("credits_z", 10, 0), p("credits_500", 500, 90)]));
  assert.equal(c.available, true);
  assert.deepEqual(c.packs.map(x => x.productId), ["credits_200", "credits_500"]);
  assert.equal(B.config(pb([p("BAD"), p("credits_0", 0)])).available, false);
  assert.equal(B.config(pb([])).available, false);
});

test("BL-09 boundaries of a pack: 1 and 10,000 credits, 1 and 365 days, 64-character id", () => {
  const c = B.config(pb([p("one", 1, 1), p("max", 10000, 365), p("a" + "b".repeat(63), 5, 30), p("a" + "b".repeat(64), 5, 30)]));
  assert.deepEqual(c.packs.map(x => x.credits), [1, 10000, 5]);
});

test("BL-09 a duplicate product id keeps the first", () => {
  const c = B.config(pb([p("credits_200", 200, 60), p("credits_200", 999, 90)]));
  assert.deepEqual(c.packs, [{ productId: "credits_200", credits: 200, validityDays: 60 }]);
});

test("BL-01 BL-11 the site build is never offered packs", () => {
  assert.equal(B.config(B.summary("billing-working"), "site").available, false);
  assert.equal(B.offered(B.summary("billing-working"), "site"), false);
  assert.equal(B.offered(B.summary("billing-working"), "play"), true);
  assert.equal(B.offered(B.summary("billing-not-offered"), "play"), false);
});

// ---------- BL-13 pack rows ----------

const offer = (productId, formattedPrice, offerToken = "tok-" + productId) => ({ productId, formattedPrice, offerToken });

test("BL-13 rows need both sides, a non-blank price and offer token, and keep Play's price as given", () => {
  const rows = B.packRows(
    [p("credits_trial_30", 30, 30), p("credits_200"), p("credits_500", 500, 90), p("credits_x", 7, 30)],
    [offer("credits_200", "\u20b9500.00"), offer("credits_500", " "), offer("credits_trial_30", "\u20b9100.00", ""), offer("credits_only_play", "\u20b91.00")]);
  assert.deepEqual(rows.map(r => r.productId), ["credits_200"]);
  assert.equal(rows[0].formattedPrice, "\u20b9500.00");
  assert.equal(rows[0].offerToken, "tok-credits_200");
  assert.equal(rows[0].title, "200 credits");
  assert.equal(rows[0].validityLine, "Use within 60 days");
});

test("BL-13 ordering by credits then product id; 1 and 1,000 credits; 1 day", () => {
  const rows = B.packRows([p("z", 1000, 30), p("b", 100, 30), p("a", 100, 30), p("one", 1, 1)],
    [offer("z", "3"), offer("b", "2"), offer("a", "2"), offer("one", "1")]);
  assert.deepEqual(rows.map(r => r.productId), ["one", "a", "b", "z"]);
  assert.equal(rows[0].title, "1 credit");
  assert.equal(rows[0].validityLine, "Use within 1 day");
  assert.equal(rows[3].title, "1,000 credits");
  assert.equal(B.creditsTitle(10000), "10,000 credits");
  assert.equal(B.validityLine(90), "Use within 90 days");
});

test("BL-12 the row's TalkBack label", () => {
  const [row] = B.packRows([p("credits_200")], [offer("credits_200", "\u20b9500.00")]);
  assert.equal(B.rowLabel(row), "200 credits, use within 60 days, \u20b9500.00. Buy.");
});

// ---------- BL-17 outcomes ----------

test("BL-17 one case per answer row", () => {
  const cases = [
    [200, { status: "granted", productId: "credits_200", credits: 200, expiresAt: "2027-02-19T18:29:59Z" }, "Granted", false],
    [200, { status: "pending", productId: "credits_200" }, "Pending", true],
    [200, { status: "cancelled" }, "Cancelled", false],
    [200, { status: "other_account" }, "OtherAccount", false],
    [200, { status: "rejected", reason: "no_account" }, "Rejected", false],
    [200, { status: "something_new" }, "RetryLater", true],
    [200, null, "RetryLater", true],
    [400, null, "Rejected", false],
    [401, null, "SignInNeeded", true],
    [403, null, "NotAvailableForAccount", true],
    [429, null, "RetryLater", true],
    [503, null, "RetryLater", true],
    [500, null, "RetryLater", true],
    [null, null, "RetryLater", true]
  ];
  for (const [status, body, kind, keep] of cases) {
    const o = B.purchaseOutcome(status, body);
    assert.equal(o.kind, kind, `${status} ${JSON.stringify(body)}`);
    assert.equal(o.keep, keep, `${status} ${JSON.stringify(body)} keep`);
  }
  const g = B.purchaseOutcome(200, cases[0][1]);
  assert.equal(g.credits, 200);
  assert.equal(B.purchaseOutcome(400, null).reason, "invalid_request");
  assert.equal(B.purchaseOutcome(200, { status: "rejected", reason: "unknown_product" }).reason, "unknown_product");
});

test("BL-17 429 reads Retry-After seconds, else 60", () => {
  assert.equal(B.purchaseOutcome(429, null, "120").after, 120);
  assert.equal(B.purchaseOutcome(429, null).after, 60);
  assert.equal(B.purchaseOutcome(429, null, "soon").after, 60);
  assert.equal(B.purchaseOutcome(429, null, "Wed, 21 Oct 2026 07:28:00 GMT").after, 60);
});

// ---------- BL-20 ----------

test("BL-20 one case per response name and an unknown name", () => {
  const want = {
    OK: "Ok", USER_CANCELED: "Silent", ITEM_ALREADY_OWNED: "RecoverOwned",
    BILLING_UNAVAILABLE: "PlayUnavailable", FEATURE_NOT_SUPPORTED: "PlayUnavailable",
    SERVICE_UNAVAILABLE: "RetryShortly", SERVICE_DISCONNECTED: "RetryShortly", NETWORK_ERROR: "RetryShortly",
    ERROR: "RetryShortly", SERVICE_TIMEOUT: "RetryShortly", ITEM_UNAVAILABLE: "ProductUnavailable",
    DEVELOPER_ERROR: "Failed", ITEM_NOT_OWNED: "Failed", SOMETHING_NEW: "Failed"
  };
  for (const [name, outcome] of Object.entries(want)) assert.equal(B.forLaunch(name), outcome, name);
  assert.equal(B.forLaunch(undefined), "Failed");
});

test("BL-25 BL-20 the Google Play unavailable fixture fails the launch, an owned product recovers", () => {
  assert.equal(B.forLaunch(B.launchCode("billing-play-unavailable", [], "credits_200")), "PlayUnavailable");
  assert.equal(B.forLaunch(B.launchCode("billing-working", [], "credits_200")), "Ok");
  assert.equal(B.forLaunch(B.launchCode("billing-working", ["credits_200"], "credits_200")), "RecoverOwned");
});

// ---------- BL-18 strings and row states ----------

const SPEC = {
  title: "Buy credits",
  paidThrough: "Paid through Google Play. Credits have no cash value and can't be refunded except as Google Play or the law requires.",
  howCreditsWork: "How credits work",
  termsReason: "Accept the updated Terms of Service to buy credits.",
  loading: "Loading prices from Google Play",
  pricesTimeout: "Couldn't load prices from Google Play.",
  summaryFailed: "Can't reach Ahaarly right now. Check your connection and try again.",
  notOffered: "Buying credits isn't available right now. You can still redeem a voucher.",
  playUnavailable: "Google Play can't take payments on this phone right now. Check that you're signed in to Google Play and it's up to date.",
  noRows: "No credit packs are available right now.",
  confirming: "Confirming your purchase",
  pending: "Payment pending. Credits are added when Google Play confirms the payment. You can leave this screen.",
  retryLater: "Google Play took your payment. Ahaarly will add your credits as soon as it can be reached, usually within a few minutes.",
  otherAccount: "This purchase was made on another Ahaarly account, and its credits were added there.",
  rejected: "These credits couldn't be added. If you were charged, Google Play refunds a purchase that isn't completed after 3 days.",
  cancelled: "Google Play cancelled this payment, so no credits were added.",
  notAvailable: "Purchases aren't available for this account.",
  finishing: "Finishing an earlier purchase",
  failed: "Something went wrong with Google Play. Try again.",
  pendingTitle: "Payment pending",
  tryAgain: "Try again",
  checkNow: "Check now",
  redeemVoucher: "Redeem voucher"
};

test("BL-18 every string appears exactly as the spec writes it", () => {
  for (const [k, v] of Object.entries(SPEC)) assert.equal(B.COPY[k], v, k);
});

test("BL-18 each outcome's row text and action", () => {
  const want = {
    Pending: [SPEC.pending, null],
    RetryLater: [SPEC.retryLater, "Check now"],
    OtherAccount: [SPEC.otherAccount, null],
    Rejected: [SPEC.rejected, null],
    Cancelled: [SPEC.cancelled, null],
    NotAvailableForAccount: [SPEC.notAvailable, null],
    PlayUnavailable: [SPEC.playUnavailable, "Try again"],
    Failed: [SPEC.failed, "Try again"],
    confirming: [SPEC.confirming, null],
    finishing: [SPEC.finishing, null]
  };
  for (const [kind, [text, action]] of Object.entries(want)) {
    const s = B.rowStatus(kind);
    assert.equal(s.text, text, kind);
    assert.equal(s.action?.label ?? null, action, kind);
  }
  assert.equal(B.rowStatus("confirming").busy, true);
  assert.equal(B.rowStatus("finishing").busy, true);
});

test("BL-18 SignInNeeded shows no row message (the usual session path) and Silent shows nothing", () => {
  assert.equal(B.rowStatus("SignInNeeded"), null);
  assert.equal(B.rowStatus("Silent"), null);
});

test("BL-18 the Granted receipt uses the expiry date in IST", () => {
  const s = B.rowStatus("Granted", { credits: 200, expiresAt: "2027-02-19T18:29:59.999Z" });
  assert.equal(s.text, "200 credits added. Use by 19 Feb 2027.");
  assert.equal(B.receipt(200, "2027-02-19T18:30:00Z"), "200 credits added. Use by 20 Feb 2027.");
  assert.equal(B.receipt(1, "2027-02-19T10:00:00Z"), "1 credit added. Use by 19 Feb 2027.");
  assert.equal(B.receipt(1000, "2027-02-19T10:00:00Z"), "1,000 credits added. Use by 19 Feb 2027.");
});

// ---------- BL-12, BL-14, BL-18 page model ----------

const working = B.summary("billing-working");

test("BL-18 loading, price timeout, summary failure, not offered and no rows notices", () => {
  assert.equal(B.pageModel(working, "play", { phase: "loading" }).notice.text, SPEC.loading);
  assert.deepEqual(B.pageModel(working, "play", { phase: "loading" }).rows, []);
  const timeout = B.pageModel(working, "play", { phase: "pricesTimeout" }).notice;
  assert.equal(timeout.text, SPEC.pricesTimeout);
  assert.equal(timeout.action.label, "Try again");
  const failed = B.pageModel(working, "play", { phase: "summaryFailed", offers: B.PLAY_OFFERS });
  assert.equal(failed.notice.text, SPEC.summaryFailed);
  assert.equal(failed.notice.action.label, "Try again");
  assert.deepEqual(failed.rows, [], "no rows when the summary refresh failed");
  const notOffered = B.pageModel(B.summary("billing-not-offered"), "play", { offers: B.PLAY_OFFERS });
  assert.equal(notOffered.notice.text, SPEC.notOffered);
  assert.equal(notOffered.notice.action.label, "Redeem voucher");
  assert.deepEqual(notOffered.rows, []);
  assert.equal(B.pageModel(working, "play", { offers: [] }).notice.text, SPEC.noRows);
});

test("BL-12 rows show only with a Google Play price, in pack order with labels", () => {
  const m = B.pageModel(working, "play", { offers: B.PLAY_OFFERS });
  assert.equal(m.notice, null);
  assert.deepEqual(m.rows.map(r => r.label), [
    "30 credits, use within 30 days, \u20b9100.00. Buy.",
    "200 credits, use within 60 days, \u20b9500.00. Buy.",
    "500 credits, use within 90 days, \u20b91,000.00. Buy."
  ]);
  assert.ok(m.rows.every(r => r.enabled));
  const partial = B.pageModel(working, "play", { offers: [offer("credits_200", "\u20b9500.00"), offer("credits_500", "")] });
  assert.deepEqual(partial.rows.map(r => r.productId), ["credits_200"]);
});

test("BL-14 Terms not accepted disables every row with the reason until ticked", () => {
  const sum = B.summary("billing-terms");
  const m = B.pageModel(sum, "play", { offers: B.PLAY_OFFERS });
  assert.equal(m.needsTerms, true);
  assert.equal(m.termsReason, SPEC.termsReason);
  assert.ok(m.rows.length === 3 && m.rows.every(r => !r.enabled && r.disabledReason === SPEC.termsReason));
  const ticked = B.pageModel(sum, "play", { offers: B.PLAY_OFFERS, termsChecked: true });
  assert.ok(ticked.rows.every(r => r.enabled));
  assert.equal(B.pageModel(working, "play", { offers: B.PLAY_OFFERS }).needsTerms, false);
});

test("BL-15 while a purchase runs every row is locked", () => {
  const m = B.pageModel(working, "play", { offers: B.PLAY_OFFERS, locked: true });
  assert.equal(m.locked, true);
  assert.ok(m.rows.every(r => !r.enabled));
});

// ---------- BL-12 rendered page ----------

test("BL-12 the Buy credits page renders its parts in order", () => {
  const view = page({ page: "buyCredits", mode: "billing-working", data: { offers: B.PLAY_OFFERS } });
  const t = texts(view);
  const iPaid = t.indexOf(SPEC.paidThrough);
  const iRow = t.findIndex(x => x.includes("200 credits, use within 60 days, \u20b9500.00. Buy."));
  const iHow = t.indexOf(SPEC.howCreditsWork);
  assert.ok(iPaid >= 0, "paid-through line");
  assert.ok(iRow > iPaid, "rows after the line");
  assert.ok(iHow > iRow, "How credits work after the rows");
  assert.ok(has(view, "Use within 60 days"));
  assert.ok(has(view, "\u20b9500.00"));
  const row = view.find(n => n.label === "200 credits, use within 60 days, \u20b9500.00. Buy.");
  assert.ok(row && row.action, "the row is one actionable target");
  assert.equal(row.title, "200 credits");
  assert.equal(row.validity, "Use within 60 days");
  assert.equal(row.price, "\u20b9500.00");
  assert.deepEqual(row.children ?? [], [], "no separate inner targets in the row");
  assert.ok(has(view, SPEC.title));
});

test("BL-12 BL-18 the page with no Play prices yet writes no price of its own", () => {
  const view = page({ page: "buyCredits", mode: "billing-working", data: { phase: "loading" } });
  assert.ok(has(view, SPEC.loading));
  assert.ok(!texts(view).some(t => /\u20b9|\$|Buy\.$/.test(t)), "no price before Google Play answers");
});

test("BL-14 the rendered Terms fixture shows the panel reason and no row action", () => {
  const view = page({ page: "buyCredits", mode: "billing-terms", data: { offers: B.PLAY_OFFERS } });
  assert.ok(has(view, SPEC.termsReason));
  const row = view.find(n => n.label === "200 credits, use within 60 days, \u20b9500.00. Buy.");
  assert.ok(row, "row still listed");
  assert.equal(row.action ?? null, null);
});

// ---------- BL-11 where Buy credits appears ----------

const creditsPage = (mode, build = "play") => page({ page: "credits", mode, build });

test("BL-11 Credits page: Buy credits is primary below the balance and Redeem voucher steps down", () => {
  const view = creditsPage("billing-working");
  const [buy] = buttons(view, SPEC.title);
  const [redeem] = buttons(view, SPEC.redeemVoucher);
  assert.ok(buy, "Buy credits shown");
  assert.equal(buy.variant, "primary");
  assert.ok(redeem);
  assert.notEqual(redeem.variant, "primary");
  assert.ok(view.indexOf(buy) < view.indexOf(redeem), "Buy credits above Redeem voucher");
});

test("BL-11 BL-25 not offered and the site build show no Buy credits and keep Redeem voucher primary", () => {
  for (const [mode, build] of [["billing-not-offered", "play"], ["billing-working", "site"], ["working", "play"]]) {
    const view = creditsPage(mode, build);
    assert.equal(buttons(view, SPEC.title).length, 0, `${mode} ${build}`);
    const [redeem] = buttons(view, SPEC.redeemVoucher);
    assert.ok(redeem, `${mode} ${build} redeem`);
    assert.equal(redeem.variant, "primary", `${mode} ${build}`);
  }
});

test("BL-11 the Not enough credits sheet offers Buy credits beside Redeem voucher only when offered", () => {
  const sheet = (mode, build = "play") => all(V.overlay(V.seed(), { mode, build, data: {}, modal: { id: "noCredits" } }));
  assert.equal(buttons(sheet("billing-working"), SPEC.title).length, 1);
  assert.ok(has(sheet("billing-working"), SPEC.redeemVoucher));
  assert.equal(buttons(sheet("billing-not-offered"), SPEC.title).length, 0);
  assert.equal(buttons(sheet("billing-working", "site"), SPEC.title).length, 0);
});

test("BL-11 the setup Credits step offers Buy credits beside Redeem voucher and Skip only when offered", () => {
  const onb = { ...O.start(), step: 5, credits: { state: "loaded" } };
  const step = (mode, build = "play") => page({ page: "onboarding", mode, build, onboarding: onb });
  const view = step("billing-working");
  assert.equal(buttons(view, SPEC.title).length, 1);
  assert.ok(buttons(view, "Skip").length >= 1);
  assert.equal(buttons(step("billing-not-offered"), SPEC.title).length, 0);
  assert.equal(buttons(step("billing-working", "site"), SPEC.title).length, 0);
});

test("BL-11 nowhere else: the chat day page shows no Buy credits", () => {
  const view = page({ page: "day", mode: "billing-working", photos: [], composer: "" });
  assert.equal(buttons(view, SPEC.title).length, 0);
});

// ---------- BL-21 pending section, BL-22 owed line ----------

test("BL-21 the pending fixture lists the payment with its IST date", () => {
  const view = creditsPage("billing-pending");
  assert.ok(has(view, SPEC.pendingTitle));
  assert.ok(has(view, "200 credits"));
  assert.ok(has(view, "Waiting for Google Play to confirm the payment since 21 Dec"));
});

test("BL-21 a pending product missing from the pack table shows its product id; no pending, no section", () => {
  const sum = { ...working, pendingPurchases: [{ productId: "credits_old_9", since: "2026-12-20T18:30:00Z" }] };
  const rows = B.pendingRows(sum, B.PACKS);
  assert.equal(rows.length, 1);
  assert.ok(JSON.stringify(rows[0]).includes("credits_old_9"));
  assert.ok(JSON.stringify(rows[0]).includes("since 21 Dec"), "18:30 UTC on 20 Dec is 21 Dec in IST");
  assert.ok(!has(creditsPage("billing-working"), "Waiting for Google Play to confirm"));
});

test("BL-22 owed line: under one credit nothing, rounded up above", () => {
  const empty = v => v == null || v === "";
  assert.ok(empty(B.debtLine(0)));
  assert.ok(empty(B.debtLine(400000)));
  assert.ok(empty(B.debtLine(999999)));
  assert.equal(B.debtLine(149200000), "150 credits owed. New credits repay this first.");
  assert.equal(B.debtLine(1000001), "2 credits owed. New credits repay this first.");
  assert.match(B.debtLine(1000000), /^1 credits? owed\. New credits repay this first\.$/);
});

test("BL-22 BL-25 the owed fixture shows the line on the Credits page in both builds", () => {
  for (const build of ["play", "site"]) assert.ok(has(creditsPage("billing-owed", build), "150 credits owed. New credits repay this first."), build);
});

// ---------- BL-25 simulated Google Play sheet and server fixtures ----------

test("BL-25 the simulated Google Play sheet has Pay, Pay later and Close", () => {
  const sheet = all(V.overlay(V.seed(), { mode: "billing-working", data: {}, modal: { id: "playSheet", productId: "credits_200" } }));
  for (const label of ["Pay", "Pay later", "Close"]) assert.equal(buttons(sheet, label).length, 1, label);
});

test("BL-25 server fixtures: working grants, pending waits, offline answers nothing, other account", () => {
  const pack = B.PACKS[1];
  const now = Date.parse("2026-12-21T05:00:00Z");
  const granted = B.purchaseOutcome(...Object.values(B.serverAnswer("billing-working", "PURCHASED", pack, now)));
  assert.equal(granted.kind, "Granted");
  assert.equal(granted.credits, 200);
  // 60 days after 21 Dec 2026 is 19 Feb 2027 (IST), the spec's receipt example.
  assert.equal(B.receipt(granted.credits, granted.expiresAt), "200 credits added. Use by 19 Feb 2027.");
  assert.equal(B.purchaseOutcome(...Object.values(B.serverAnswer("billing-working", "PENDING", pack, now))).kind, "Pending");
  assert.equal(B.purchaseOutcome(...Object.values(B.serverAnswer("billing-offline-after-payment", "PURCHASED", pack, now))).kind, "RetryLater");
  assert.equal(B.purchaseOutcome(...Object.values(B.serverAnswer("billing-other-account", "PURCHASED", pack, now))).kind, "OtherAccount");
});

test("BL-03 BL-25 a local grant shows on the balance only through the summary", () => {
  const before = working.balanceMicro;
  const after = B.withLocal(working, { grants: [{ micro: 200e6, expiresAt: "2027-02-19T18:29:59Z" }], pending: [], owned: [], termsAccepted: true });
  assert.equal(after.balanceMicro, before + 200e6);
  assert.equal(working.balanceMicro, before, "the fixture summary is not mutated");
});
