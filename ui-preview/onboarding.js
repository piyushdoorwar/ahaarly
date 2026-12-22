"use strict";
// 39 ON-01..ON-14: preview-only onboarding contracts. No real permission, Drive, account or
// agreement is touched; every result is a fixture kept in this browser.
const PreviewOnboarding = (() => {
  const STEPS = [
    { key: "terms", label: "Terms" }, { key: "welcome", label: "Welcome" },
    { key: "permissions", label: "Permissions" }, { key: "backup", label: "Backup" },
    { key: "credits", label: "Credits" }, { key: "done", label: "Done" }
  ];
  const PERMISSIONS = [
    { key: "health", title: "Health Connect", reason: "Saves what you approve, shows your activity, and lets Claude use it when you ask.", icon: "food-log" },
    { key: "camera", title: "Camera", reason: "Photos of food and labels, and barcodes.", icon: "camera" },
    { key: "mic", title: "Microphone", reason: "Say what you ate instead of typing.", icon: "voice" }
  ];
  // Settings switches the single Health Connect request turns on, including sharing with Claude (operator 2026-12-18).
  const HEALTH_SWITCHES = ["nutrition", "otherNutrition", "otherDrinks", "steps", "syncDrinks", "weight", "height", "activeCalories", "shareSteps"];
  const PERMISSION_LABEL = { new: "Not asked", allowed: "Allowed", denied: "Skipped", unavailable: "Not available" };
  // ON-08: the longest the Credits step waits before it gives up calmly (10 s in the app).
  const CREDITS_WAIT_MS = 10000;

  function start() {
    return {
      step: 1, marks: {}, finished: false,
      terms: { read: false, checked: false, pending: false, error: "" },
      perms: { health: "new", camera: "new", mic: "new" },
      blocked: [], rerun: false,
      backup: { state: "new", error: "" },
      credits: { state: "new", redeemed: false, error: "" }
    };
  }
  const stepKey = onb => STEPS[onb.step - 1].key;
  // ON-03: pending, current, done (tick) or skipped (dash).
  function stepStates(onb) {
    return STEPS.map((step, index) => ({
      key: step.key, label: step.label, number: index + 1,
      state: index + 1 === onb.step ? "current" : onb.marks[step.key] || "pending"
    }));
  }
  function announcement(onb) {
    const current = stepStates(onb)[onb.step - 1];
    return "Step " + current.number + " of " + STEPS.length + ", " + current.label;
  }
  // ON-04: two agreements. Scroll to the end first, then tick, then agree.
  function termsFeedback(terms) {
    const readFirst = !terms.read;
    return {
      checkEnabled: terms.read && !terms.pending,
      enabled: terms.read && terms.checked && !terms.pending,
      label: terms.pending ? "Agreeing…" : terms.error ? "Retry" : "Agree and continue",
      reason: terms.pending ? "Recording simulated acceptance…"
        : readFirst ? "Scroll to the end of the Terms first."
        : !terms.checked ? "Tick the box to continue." : terms.error || ""
    };
  }
  // ON-06: rows with live state; Health Connect can be unavailable (ON-09).
  function permissionRows(onb, healthAvailable) {
    return PERMISSIONS.map(p => {
      const status = p.key === "health" && !healthAvailable ? "unavailable" : onb.perms[p.key];
      return { ...p, status, label: PERMISSION_LABEL[status], blocked: status === "denied" && !!onb.blocked?.includes(p.key) };
    });
  }
  const permissionQueue = (onb, healthAvailable) => permissionRows(onb, healthAvailable).filter(r => r.status === "new").map(r => r.key);
  const permissionSummary = (onb, healthAvailable) => {
    const rows = permissionRows(onb, healthAvailable);
    const allowed = rows.filter(r => r.status === "allowed").length;
    return { allowed, anyAllowed: allowed > 0, asked: rows.filter(r => r.status !== "new").length, total: rows.length };
  };
  function permissionAction(onb, healthAvailable) {
    const queue = permissionQueue(onb, healthAvailable);
    return { label: queue.length ? "Allow all" : "Continue", queue };
  }
  // ON-13: an install that already satisfies a step starts it as done.
  function preSatisfy(onb, facts) {
    const next = { ...onb, perms: { ...onb.perms }, marks: { ...onb.marks }, backup: { ...onb.backup }, credits: { ...onb.credits } };
    for (const key of Object.keys(next.perms)) if (facts.granted?.includes(key)) next.perms[key] = "allowed";
    if (facts.driveConnected) next.backup.state = "on";
    if (facts.creditsAvailable) next.credits.state = "loaded";
    return next;
  }
  function advance(onb, mark) {
    const key = stepKey(onb);
    const marks = { ...onb.marks, [key]: mark };
    return { ...onb, marks, step: Math.min(onb.step + 1, STEPS.length) };
  }
  // ON-11: a second refusal is the one Android will not ask about again.
  function answer(onb, key, allowed) {
    const rest = (onb.blocked || []).filter(k => k !== key);
    const blocked = !allowed && onb.perms[key] === "denied" ? [...rest, key] : rest;
    return { ...onb, perms: { ...onb.perms, [key]: allowed ? "allowed" : "denied" }, blocked };
  }
  // ON-14: what the system says wins over the record. The preview's one system-held grant is Health Connect.
  function systemState(onb, facts) {
    const next = { ...onb, perms: { ...onb.perms }, blocked: [...(onb.blocked || [])] };
    for (const key of Object.keys(next.perms)) {
      if (facts.granted?.includes(key)) { next.perms[key] = "allowed"; next.blocked = next.blocked.filter(k => k !== key); }
      else if (facts.revoked?.includes(key) && next.perms[key] === "allowed") next.perms[key] = "new";
    }
    return next;
  }
  // ON-14: replay steps 2..6 from current state; Terms is not repeated and nothing outside the progress changes.
  function runAgain(onb, facts) {
    const now = systemState(onb, facts);
    return { ...start(), step: 2, marks: { terms: "done" }, perms: now.perms, blocked: now.blocked, rerun: true,
      backup: { state: facts.driveConnected ? "on" : "new", error: "" } };
  }
  // ON-10: Back never leaves step 2 (Terms is already accepted); step 1 asks first.
  const canGoBack = onb => onb.step >= 3 && onb.step <= STEPS.length;
  function goBack(onb) { return canGoBack(onb) ? { ...onb, step: onb.step - 1 } : onb; }
  function finish(onb) { return { ...onb, marks: { ...onb.marks, done: "done" }, finished: true }; }
  // ON-08: balance only after the sync; calm message when it is slow or offline.
  function creditsView(onb) {
    const c = onb.credits;
    if (c.state === "loading") return { state: "loading", text: "Checking your credits…" };
    if (c.state === "unavailable") return { state: "unavailable", text: "Couldn't load credits. You can check later in Settings." };
    // BL-11: a pack bought from this step ticks it like a redeem.
    if (c.state === "loaded") return { state: "loaded", text: c.purchased ? "Credits added." : c.redeemed ? "Voucher redeemed. Credits added." : c.available ? "You have credits." : "You have no credits yet." };
    return { state: "new", text: "" };
  }
  // ON-07 summary lines for the Done step.
  function doneSummary(onb, healthAvailable) {
    const p = permissionSummary(onb, healthAvailable);
    const backup = onb.backup.state === "on" || onb.backup.state === "restored";
    return [
      { label: "Permissions", on: p.anyAllowed, text: p.anyAllowed ? p.allowed + " of " + p.total + " allowed" : "Skipped. Asked when first used." },
      { label: "Google Drive backup", on: backup, text: backup ? "On" : "Off. Turn on in Settings > Backup." },
      { label: "Credits", on: !!(onb.credits.redeemed || onb.credits.available), text: onb.credits.redeemed ? "Voucher redeemed"
        : onb.credits.available ? "You have credits." : "None yet. Add in Settings > Credits." }
    ];
  }
  return { STEPS, PERMISSIONS, HEALTH_SWITCHES, CREDITS_WAIT_MS, start, stepKey, stepStates, announcement, termsFeedback, permissionRows,
    permissionQueue, permissionSummary, permissionAction, preSatisfy, answer, systemState, runAgain, advance, canGoBack, goBack, finish,
    creditsView, doneSummary };
})();
if (typeof module === "object") module.exports = PreviewOnboarding;
