"use strict";
// 43 BL-09..BL-25: preview-only Google Play Billing contracts. Nothing is paid, sent or stored
// outside this browser; Google Play and the Ahaarly server are fixtures chosen with Connections.
const PreviewBilling = (() => {
  // BL-06 / HA-51: version 1 of the pack table, as the credits summary carries it (BL-07).
  const PACKS = [
    { productId: "credits_trial_30", credits: 30, validityDays: 30 },
    { productId: "credits_200", credits: 200, validityDays: 60 },
    { productId: "credits_500", credits: 500, validityDays: 90 }
  ];
  // Google Play's answer to the product query: its own formatted price and the offer token.
  const PLAY_OFFERS = [
    { productId: "credits_trial_30", formattedPrice: "\u20b9100.00", offerToken: "preview-offer-trial-30" },
    { productId: "credits_200", formattedPrice: "\u20b9500.00", offerToken: "preview-offer-200" },
    { productId: "credits_500", formattedPrice: "\u20b91,000.00", offerToken: "preview-offer-500" }
  ];
  // BL-08: an invented reference of the derived shape (43 characters, base64url).
  const ACCOUNT_REF = "kyuXtJ0Gg8pCS-4lemn_jUY3NlHbdL84CQJMDiD4vIY";
  const PRODUCT_ID = /^[a-z0-9][a-z0-9_.]{0,63}$/;
  const ACCOUNT_REF_PATTERN = /^[A-Za-z0-9_-]{1,64}$/;
  const TERMS_VERSION = "2026-12-16";

  // BL-18 and BL-12..BL-22: every string the user sees, exactly as the spec writes it.
  const COPY = {
    title: "Buy credits",
    paidThrough: "Paid through Google Play. Credits have no cash value and can't be refunded except as Google Play or the law requires.",
    howCreditsWork: "How credits work",
    termsReason: "Accept the updated Terms of Service to buy credits.",
    // HA-70b names no acceptance error; this is the preview's existing agreement failure line.
    termsError: "Couldn't record agreement. Check your connection and retry.",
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

  // BL-25: the Connections fixtures, with what the summary, Google Play and the server do in each.
  const FIXTURES = {
    "billing-working": { label: "Billing: working" },
    "billing-pending": { label: "Billing: pending payment", pending: [{ productId: "credits_200", since: "2026-12-21T04:10:00Z" }] },
    "billing-play-unavailable": { label: "Billing: Google Play unavailable", launch: "BILLING_UNAVAILABLE" },
    "billing-not-offered": { label: "Billing: not offered", offered: false },
    "billing-offline-after-payment": { label: "Billing: Ahaarly offline after payment", serverDown: true },
    "billing-other-account": { label: "Billing: other account", answer: "other_account" },
    "billing-owed": { label: "Billing: owed after refund", balanceMicro: 0, lots: [], debtMicro: 149200000 },
    "billing-terms": { label: "Billing: Terms not accepted", termsAccepted: false }
  };
  const isFixture = mode => Object.hasOwn(FIXTURES, mode);

  // The credits summary (HA-15, BL-07) for a billing fixture; null for any other mode.
  function summary(mode) {
    const f = FIXTURES[mode];
    if (!f) return null;
    const lots = f.lots ?? [{ initialMicro: 200000000, remainingMicro: 125000000 }];
    return {
      balanceMicro: f.balanceMicro ?? 125000000, lots, debtMicro: f.debtMicro ?? 0,
      termsAccepted: f.termsAccepted ?? true, currentTermsVersion: TERMS_VERSION,
      playBilling: f.offered === false ? null : { accountRef: ACCOUNT_REF, packs: PACKS.map(p => ({ ...p })) },
      pendingPurchases: (f.pending || []).map(p => ({ ...p }))
    };
  }

  // BL-09 PlayBillingConfig.fromSummary, plus BL-01/BL-11: the site build never offers packs.
  function config(sum, build = "play") {
    if (build === "site") return { available: false };
    const pb = sum?.playBilling;
    if (!pb || typeof pb !== "object" || typeof pb.accountRef !== "string" || !ACCOUNT_REF_PATTERN.test(pb.accountRef)) return { available: false };
    const seen = new Set(), packs = [];
    for (const p of Array.isArray(pb.packs) ? pb.packs : []) {
      if (!p || typeof p.productId !== "string" || !PRODUCT_ID.test(p.productId) || seen.has(p.productId)) continue;
      if (!Number.isInteger(p.credits) || p.credits < 1 || p.credits > 10000) continue;
      if (!Number.isInteger(p.validityDays) || p.validityDays < 1 || p.validityDays > 365) continue;
      seen.add(p.productId);
      packs.push({ productId: p.productId, credits: p.credits, validityDays: p.validityDays });
    }
    return packs.length ? { available: true, accountRef: pb.accountRef, packs } : { available: false };
  }
  // BL-09: the pending list, invalid entries dropped.
  const pendingPurchases = sum => (Array.isArray(sum?.pendingPurchases) ? sum.pendingPurchases : [])
    .filter(p => p && typeof p.productId === "string" && PRODUCT_ID.test(p.productId) && !Number.isNaN(Date.parse(p.since)));

  const grouped = n => new Intl.NumberFormat("en-US").format(n);
  const creditsTitle = n => n === 1 ? "1 credit" : grouped(n) + " credits";
  const validityLine = d => d === 1 ? "Use within 1 day" : "Use within " + d + " days";
  // BL-13 PackRows.build: products in both lists with a price and an offer token, by credits then id.
  function packRows(serverPacks, playOffers) {
    const offers = new Map((playOffers || []).filter(o => o && o.productId).map(o => [o.productId, o]));
    return (serverPacks || []).flatMap(p => {
      const o = offers.get(p.productId);
      if (!o || !String(o.formattedPrice || "").trim() || !String(o.offerToken || "").trim()) return [];
      return [{ productId: p.productId, credits: p.credits, validityDays: p.validityDays, title: creditsTitle(p.credits),
        validityLine: validityLine(p.validityDays), formattedPrice: o.formattedPrice, offerToken: o.offerToken }];
    }).sort((a, b) => a.credits - b.credits || (a.productId < b.productId ? -1 : a.productId > b.productId ? 1 : 0));
  }
  // BL-12: the row is one button with this TalkBack label.
  const rowLabel = row => row.title + ", " + row.validityLine.charAt(0).toLowerCase() + row.validityLine.slice(1) + ", " + row.formattedPrice + ". Buy.";

  // BL-20 BillingOutcome.forLaunch.
  function forLaunch(name) {
    switch (name) {
      case "OK": return "Ok";
      case "USER_CANCELED": return "Silent";
      case "ITEM_ALREADY_OWNED": return "RecoverOwned";
      case "BILLING_UNAVAILABLE": case "FEATURE_NOT_SUPPORTED": return "PlayUnavailable";
      case "SERVICE_UNAVAILABLE": case "SERVICE_DISCONNECTED": case "NETWORK_ERROR": case "ERROR": case "SERVICE_TIMEOUT": return "RetryShortly";
      case "ITEM_UNAVAILABLE": return "ProductUnavailable";
      default: return "Failed";
    }
  }
  // BL-17 PurchaseOutcome.fromResponse; a null status means no answer.
  function purchaseOutcome(status, body, retryAfter) {
    if (status === 200) {
      const b = body && typeof body === "object" ? body : null;
      switch (b?.status) {
        case "granted": return Number.isFinite(b.credits) && b.expiresAt ? { kind: "Granted", credits: b.credits, expiresAt: b.expiresAt, keep: false } : { kind: "RetryLater", keep: true };
        case "pending": return { kind: "Pending", keep: true };
        case "cancelled": return { kind: "Cancelled", keep: false };
        case "other_account": return { kind: "OtherAccount", keep: false };
        case "rejected": return { kind: "Rejected", reason: b.reason || "", keep: false };
        default: return { kind: "RetryLater", keep: true };
      }
    }
    if (status === 400) return { kind: "Rejected", reason: "invalid_request", keep: false };
    if (status === 401) return { kind: "SignInNeeded", keep: true };
    if (status === 403) return { kind: "NotAvailableForAccount", keep: true };
    if (status === 429) { const after = Number(retryAfter); return { kind: "RetryLater", after: Number.isFinite(after) && after > 0 ? after : 60, keep: true }; }
    return { kind: "RetryLater", keep: true };
  }

  // The fixture's Google Play: what launchBillingFlow returns for a tap.
  function launchCode(mode, ownedIds, productId) {
    if (FIXTURES[mode]?.launch) return FIXTURES[mode].launch;
    if ((ownedIds || []).includes(productId)) return "ITEM_ALREADY_OWNED";
    return "OK";
  }
  // The fixture's server: its answer to POST /api/credits/play/purchases (BL-30..BL-37).
  function serverAnswer(mode, purchaseState, pack, now = Date.now()) {
    if (mode === "offline" || FIXTURES[mode]?.serverDown) return { status: null };
    if (purchaseState === "PENDING") return { status: 200, body: { status: "pending" } };
    if (FIXTURES[mode]?.answer) return { status: 200, body: { status: FIXTURES[mode].answer } };
    return { status: 200, body: { status: "granted", credits: pack.credits, expiresAt: new Date(now + pack.validityDays * 86400000).toISOString() } };
  }

  const IST_DATE = new Intl.DateTimeFormat("en-GB", { day: "numeric", month: "short", year: "numeric", timeZone: "Asia/Kolkata" });
  const IST_DAY = new Intl.DateTimeFormat("en-GB", { day: "numeric", month: "short", timeZone: "Asia/Kolkata" });
  // BL-18: the receipt, expiry date in IST.
  const receipt = (credits, expiresAt) => creditsTitle(credits) + " added. Use by " + IST_DATE.format(new Date(expiresAt)) + ".";
  // BL-21: one row per pending purchase, named from the pack table or by its product id.
  const pendingRows = (sum, packs) => pendingPurchases(sum).map(p => {
    const pack = (packs || []).find(k => k.productId === p.productId);
    return { productId: p.productId, title: pack ? creditsTitle(pack.credits) : p.productId,
      line: "Waiting for Google Play to confirm the payment since " + IST_DAY.format(new Date(p.since)) };
  });
  // BL-22: whole credits owed, rounded up, from one credit of debt.
  const debtLine = debtMicro => Number.isFinite(debtMicro) && debtMicro >= 1000000
    ? (Math.ceil(debtMicro / 1000000) === 1 ? "1 credit owed" : grouped(Math.ceil(debtMicro / 1000000)) + " credits owed") + ". New credits repay this first."
    : "";

  // BL-18: what the tapped row shows for each situation. `action` is the button the row adds.
  function rowStatus(kind, extra = {}) {
    switch (kind) {
      case "sheet": return { text: "", state: "running", busy: true, silent: true };
      case "accepting": return { text: "", state: "running", busy: true, silent: true };
      case "confirming": return { text: COPY.confirming, state: "running", busy: true };
      case "finishing": return { text: COPY.finishing, state: "running", busy: true };
      case "Granted": return { text: receipt(extra.credits, extra.expiresAt), state: "done", granted: true };
      case "Pending": return { text: COPY.pending, state: "waiting" };
      case "RetryLater": return { text: COPY.retryLater, state: "waiting", action: { label: COPY.checkNow, id: "billingCheckNow" } };
      case "OtherAccount": return { text: COPY.otherAccount, state: "waiting" };
      case "Rejected": return { text: COPY.rejected, state: "failed" };
      case "Cancelled": return { text: COPY.cancelled, state: "failed" };
      case "NotAvailableForAccount": return { text: COPY.notAvailable, state: "failed" };
      case "PlayUnavailable": return { text: COPY.playUnavailable, state: "failed", action: { label: COPY.tryAgain, id: "billingRetryRow" } };
      case "RetryShortly": return { text: "", state: "failed", action: { label: COPY.tryAgain, id: "billingRetryRow" } };
      case "Failed": return { text: COPY.failed, state: "failed", action: { label: COPY.tryAgain, id: "billingRetryRow" } };
      case "termsFailed": return { text: COPY.termsError, state: "failed" };
      default: return null;
    }
  }

  // BL-12/BL-14/BL-18: the Buy credits page as data. `sum` is the visible summary, `data` the page state.
  function pageModel(sum, build, data = {}) {
    const cfg = config(sum, build);
    const needsTerms = !!sum && sum.termsAccepted === false && cfg.available;
    const termsChecked = !!data.termsChecked;
    const terms = { needsTerms, termsChecked, termsReason: needsTerms && !termsChecked ? COPY.termsReason : "" };
    const base = { needsTerms: false, termsChecked, termsReason: "", rows: [], notice: null, locked: !!data.locked };
    // Opening the page refreshes the summary and asks Google Play for prices; both sit in the rows' place.
    if (data.phase === "loading") return { ...base, ...terms, notice: { text: COPY.loading, state: "running" } };
    if (data.phase === "summaryFailed") return { ...base, notice: { text: COPY.summaryFailed, state: "failed", action: { label: COPY.tryAgain, id: "billingReload" } } };
    if (!cfg.available) return { ...base, notice: { text: COPY.notOffered, state: "waiting", action: { label: COPY.redeemVoucher, id: "billingRedeem" } } };
    if (data.phase === "pricesTimeout") return { ...base, ...terms, notice: { text: COPY.pricesTimeout, state: "failed", action: { label: COPY.tryAgain, id: "billingReload" } } };
    const removed = new Set(data.removed || []);
    const rows = packRows(cfg.packs, data.offers || []).filter(r => !removed.has(r.productId));
    if (!rows.length) return { ...base, ...terms, notice: { text: COPY.noRows, state: "waiting" } };
    const gated = needsTerms && !termsChecked;
    return { ...base, ...terms, rows: rows.map(row => {
      const tapped = data.tapped === row.productId;
      const status = tapped ? rowStatus(data.rowState, data.rowExtra || {}) : null;
      return { ...row, label: rowLabel(row), status, busy: !!status?.busy,
        enabled: !data.locked && !gated, disabledReason: gated ? COPY.termsReason : "" };
    }) };
  }
  // BL-11: whether Buy credits shows for this summary and build.
  const offered = (sum, build = "play") => config(sum, build).available;

  // Preview-local results laid over the fixture summary: grants (repaying debt first), pending
  // purchases the user made here, and a recorded Terms acceptance. Nothing leaves this browser.
  function withLocal(sum, local) {
    if (!sum || !local) return sum;
    let next = sum;
    if (local.termsAccepted && next.termsAccepted === false) next = { ...next, termsAccepted: true };
    for (const g of local.grants || []) {
      const debt = next.debtMicro || 0, repay = Math.min(debt, g.micro);
      next = { ...next, debtMicro: debt - repay, balanceMicro: (next.balanceMicro || 0) + g.micro - repay,
        lots: [...(next.lots || []), { initialMicro: g.micro, remainingMicro: g.micro - repay, source: "play", expiresAt: g.expiresAt }] };
    }
    if ((local.pending || []).length) next = { ...next, pendingPurchases: [...pendingPurchases(next), ...local.pending] };
    return next;
  }

  return { PACKS, PLAY_OFFERS, ACCOUNT_REF, COPY, FIXTURES, isFixture, summary, config, offered, pendingPurchases, packRows,
    rowLabel, creditsTitle, validityLine, forLaunch, purchaseOutcome, launchCode, serverAnswer, receipt, pendingRows, debtLine,
    rowStatus, pageModel, withLocal };
})();
if (typeof module === "object") module.exports = PreviewBilling;
