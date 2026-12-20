// WS-08/10 / LK-24/26: progressive enhancement, never replace native navigation.
// Keep submitter name/value and formaction intact: a disabled submitter would be omitted.
let active = null;
// Persist only a boolean on the originating browser history entry. No form
// fields, CSRF tokens, action URLs, operator identifiers or request bodies.
const pendingKey = "ahaarlyAdminPostPending";
let uncertain = false;
let recovery = null;
let pageWasHidden = false;
window.addEventListener("pagehide", () => { pageWasHidden = true; });
function markPostPending(pending) {
  try {
    const state = history.state && typeof history.state === "object" ? {...history.state} : {};
    if (pending) state[pendingKey] = true;
    else delete state[pendingKey];
    history.replaceState(state, "");
  } catch { /* in-memory recovery still works for a restored document */ }
}
function recoveryDestination() {
  const path = location.pathname;
  // Fixed read-only destinations; never navigate to a mutation URL or replay
  // the originating POST. A separate tab keeps the original draft in place.
  for (const section of ["catalog", "review", "reports", "account-deletions", "learning"]) {
    if (path === "/admin/" + section || path.startsWith("/admin/" + section + "/"))
      return section === "review" ? reviewRecoveryDestination() : "/admin/" + section;
  }
  return "/admin";
}
function reviewRecoveryDestination() {
  const current = new URLSearchParams(location.search);
  const filters = new URLSearchParams();
  const q = (current.get("q") || "").trim();
  const source = current.get("source");
  const action = current.get("action");
  // Retain the filters for reconciliation, but start from page one: an approval
  // may have shifted the queue. Never propagate notice or arbitrary URLs.
  if (q && q.length <= 200) filters.set("q", q);
  if (["android", "via_mcp", "admin"].includes(source)) filters.set("source", source);
  if (["add", "update", "retire", "restore"].includes(action)) filters.set("action", action);
  return "/admin/review" + (filters.size ? "?" + filters : "");
}
function showRecovery() {
  uncertain = true;
  if (recovery && recovery.querySelector("button")) return;
  recovery?.remove();
  const main = document.querySelector("main");
  if (!main) return;
  recovery = document.createElement("section");
  recovery.className = "admin-recovery";
  recovery.setAttribute("aria-label", "Uncertain submission");
  const text = document.createElement("p");
  text.setAttribute("role", "status");
  text.textContent = "Submission outcome is unknown. The server may have committed the change. Check the current record before retrying; do not resubmit blindly.";
  const check = document.createElement("a");
  check.href = recoveryDestination();
  check.target = "_blank";
  check.rel = "noopener noreferrer";
  check.textContent = "Check current records (new tab)";
  const acknowledge = document.createElement("button");
  acknowledge.type = "button";
  acknowledge.textContent = "I checked the record — allow manual retry";
  acknowledge.addEventListener("click", () => {
    uncertain = false;
    markPostPending(false);
    text.textContent = "Manual submission is available. Retry only if the change is still needed.";
    check.remove();
    acknowledge.remove();
  });
  recovery.append(text, check, acknowledge);
  main.prepend(recovery);
}
// A consumed receipt must not pulse or announce again on a restored document.
// Remove the opaque query token from the visible history without navigation.
const receipt = document.querySelector("[data-action-receipt]");
if (receipt) {
  try {
    const url = new URL(location.href);
    url.searchParams.delete("receipt");
    history.replaceState(history.state, "", url.pathname + url.search + url.hash);
  } catch { /* server consumption still prevents replay on reload */ }
  window.addEventListener("pageshow", event => { if (event.persisted) receipt.remove(); });
}

// WS-14 acceptance: reveal the current destination in the narrow horizontal nav
// without moving the document or stealing keyboard focus.
const adminNav = document.querySelector('nav[aria-label="Admin"]');
function revealAdminDestination() {
  const link = adminNav?.querySelector('[aria-current="page"]');
  if (!link || adminNav.scrollWidth <= adminNav.clientWidth) return;
  const viewport = adminNav.getBoundingClientRect(), bounds = link.getBoundingClientRect();
  if (bounds.left < viewport.left) adminNav.scrollLeft += bounds.left - viewport.left;
  else if (bounds.right > viewport.right) adminNav.scrollLeft += bounds.right - viewport.right;
}
revealAdminDestination();
window.addEventListener("resize", revealAdminDestination);
window.addEventListener("pageshow", revealAdminDestination);
document.fonts?.ready.then(revealAdminDestination);

// Keep the sticky desktop toolbar below the actual committed receipt height.
const bulkBar = document.querySelector("[data-bulk-toolbar]");
function updateQueueStickyInset() {
  if (!bulkBar) return;
  const height = receipt?.isConnected ? receipt.getBoundingClientRect().height : 0;
  const margin = height ? parseFloat(getComputedStyle(receipt.firstElementChild || receipt).marginBottom) || 0 : 0;
  bulkBar.style.setProperty("--receipt-inset", (height + margin) + "px");
}
if (bulkBar) {
  updateQueueStickyInset();
  if (receipt && typeof ResizeObserver !== "undefined") new ResizeObserver(updateQueueStickyInset).observe(receipt);
  window.addEventListener("resize", updateQueueStickyInset);
  window.addEventListener("pageshow", updateQueueStickyInset);
}

// WS-08: bounded tab-local continuity for the explicit queue -> review -> queue
// journey. No mutation, form values, credentials, or raw search text in storage.
const queueStateKey = "ahaarlyReviewQueuePosition";
const queueFilters = document.querySelector("[data-review-queue]");
const queueMain = document.querySelector("main");
function clearQueueState() {
  try { sessionStorage.removeItem(queueStateKey); } catch { /* optional enhancement */ }
}
function queueRows() { return [...document.querySelectorAll("tr[data-review-row]")]; }
function scrollContainer() {
  return queueMain && getComputedStyle(queueMain).overflowY !== "visible" ? queueMain : document.scrollingElement;
}
function rememberQueue(row) {
  if (!queueFilters || !row) return;
  const rows = queueRows();
  const i = rows.indexOf(row);
  if (i < 0) return;
  const ordered = [row, ...rows.slice(i + 1), ...rows.slice(0, i).reverse()].slice(0, 50);
  const viewport = scrollContainer();
  const state = {
    key: queueFilters.dataset.reviewQueue,
    rows: ordered.map(item => item.dataset.reviewRow),
    top: row.getBoundingClientRect().top,
    scroll: viewport?.scrollTop || 0,
    horizontal: document.querySelector("form[data-review-bulk] .scroll")?.scrollLeft || 0,
    at: Date.now(),
  };
  try { sessionStorage.setItem(queueStateKey, JSON.stringify(state)); } catch { /* native navigation still works */ }
}
function restoreQueue() {
  if (!queueFilters) return;
  let state;
  try { state = JSON.parse(sessionStorage.getItem(queueStateKey) || "null"); } catch { /* ignore */ }
  clearQueueState();
  if (!state || state.key !== queueFilters.dataset.reviewQueue || !Array.isArray(state.rows) ||
      state.rows.length > 50 || !state.rows.every(id => typeof id === "string" && /^\d{8,14}$/.test(id)) ||
      !Number.isFinite(state.at) || Date.now() - state.at > 30 * 60 * 1000) return;
  let referrer;
  try { referrer = new URL(document.referrer); } catch { return; }
  if (referrer.origin !== location.origin || !/^\/admin\/review(?:\/|$)/.test(referrer.pathname)) return;
  const rows = queueRows();
  const target = state.rows.map(id => rows.find(row => row.dataset.reviewRow === id)).find(Boolean);
  const link = target?.querySelector(".review-product [data-review-open]");
  const viewport = scrollContainer();
  if (link && viewport) {
    if (Number.isFinite(state.scroll)) viewport.scrollTop = Math.max(0, state.scroll);
    const table = document.querySelector("form[data-review-bulk] .scroll");
    if (table && Number.isFinite(state.horizontal)) table.scrollLeft = Math.max(0, state.horizontal);
    link.focus({preventScroll: true});
    if (Number.isFinite(state.top)) viewport.scrollTop += target.getBoundingClientRect().top - state.top;
    // Respect changed viewport geometry. Don't leave the focused row under a sticky receipt.
    const bounds = link.getBoundingClientRect();
    const outer = viewport === document.scrollingElement ? {top: 0, bottom: innerHeight} : viewport.getBoundingClientRect();
    const barBottom = bulkBar && getComputedStyle(bulkBar).position === "sticky" ? bulkBar.getBoundingClientRect().bottom : 0;
    const top = Math.max(outer.top, receipt?.getBoundingClientRect().bottom || 0, barBottom);
    if (bounds.top < top) viewport.scrollTop -= top - bounds.top + 8;
    else if (bounds.bottom > outer.bottom) viewport.scrollTop += bounds.bottom - outer.bottom + 8;
    // Make the restored focus visible horizontally on narrow tables.
    if (table && (link.getBoundingClientRect().left < table.getBoundingClientRect().left ||
        link.getBoundingClientRect().right > table.getBoundingClientRect().right))
      table.scrollLeft += link.getBoundingClientRect().left - table.getBoundingClientRect().left - 8;
  } else {
    queueFilters.querySelector('input[type="search"]')?.focus();
  }
}
if (queueFilters) {
  queueFilters.addEventListener("submit", clearQueueState);
  document.addEventListener("click", event => {
    const link = event.target.closest("a");
    if (!link || event.defaultPrevented || event.button !== 0 || event.ctrlKey || event.metaKey || event.shiftKey || event.altKey) return;
    if (link.matches("[data-review-open]")) rememberQueue(link.closest("tr"));
    else clearQueueState();
  });
  restoreQueue();
  // Native history back already restores the original DOM/scroll/focus.
  window.addEventListener("pageshow", event => { if (event.persisted) clearQueueState(); });
}

const forms = document.querySelectorAll("main form");
for (const form of forms) {
  const status = document.createElement("p");
  status.className = "admin-form-status";
  status.setAttribute("role", "status");
  const bulkToolbar = form.querySelector("[data-bulk-toolbar]");
  const bulkCount = bulkToolbar?.querySelector("[data-bulk-count]");
  const bulkApprove = bulkToolbar?.querySelector("[data-bulk-approve]");
  const bulkClear = bulkToolbar?.querySelector("[data-bulk-clear]");
  const bulkChoices = [...form.querySelectorAll('[name="draft"]')];
  const selectedDrafts = () => bulkChoices.filter(control => !control.disabled &&
    (control.type === "checkbox" ? control.checked : !!control.value));
  const refreshBulk = () => {
    if (!bulkToolbar) return;
    const count = selectedDrafts().length;
    const summary = count + " selected · " + bulkChoices.length + " eligible";
    if (bulkCount.textContent !== summary) bulkCount.textContent = summary;
    bulkApprove.disabled = count === 0;
    bulkClear.disabled = count === 0;
  };
  if (bulkToolbar) {
    bulkToolbar.append(status);
    bulkCount.setAttribute("aria-live", "polite");
    bulkClear.hidden = false;
    form.addEventListener("change", refreshBulk);
    bulkClear.addEventListener("click", () => {
      if (active || uncertain) return;
      for (const choice of bulkChoices) {
        if (choice.type === "checkbox") choice.checked = false;
        else choice.value = "";
      }
      refreshBulk();
      bulkChoices[0]?.focus();
    });
    window.addEventListener("pageshow", refreshBulk);
    refreshBulk();
  } else {
    const actionBar = form.matches("[data-admin-action-bar]") ? form : form.querySelector("[data-admin-action-bar]");
    (actionBar || form).append(status);
  }

  // Block repeat activation before native submission starts. A second native
  // navigation attempt may otherwise interrupt the first in some browsers.
  form.addEventListener("click", event => {
    const control = event.target.closest("button, input");
    if (active && control?.form === form && ["submit", "image"].includes(control.type)) {
      event.preventDefault();
    }
  }, true);
  form.addEventListener("keydown", event => {
    if (active && event.key === "Enter" && event.target instanceof HTMLInputElement) {
      event.preventDefault();
    }
  }, true);

  form.addEventListener("submit", event => {
    if (event.defaultPrevented) return;
    if (active) {
      // Covers repeated clicks, keyboard submission and requestSubmit().
      event.preventDefault();
      return;
    }
    const submitter = event.submitter;
    const action = new URL(submitter?.hasAttribute("formaction") ? submitter.formAction : form.action);
    const target = submitter?.getAttribute("formtarget") || form.target;
    const method = (submitter?.getAttribute("formmethod") || form.method).toLowerCase();
    if (action.origin !== location.origin || !["", "_self"].includes(target) || !["get", "post"].includes(method)) return;
    if (method === "post" && uncertain) {
      event.preventDefault();
      status.textContent = "Check the current record and acknowledge the uncertain submission before retrying.";
      return;
    }
    if (form.matches("[data-review-bulk]") && selectedDrafts().length === 0) {
      event.preventDefault();
      status.textContent = "Select at least one eligible draft.";
      return;
    }
    const controls = [...form.elements].filter(control =>
      (control.type === "submit" || control.type === "image") && !control.disabled);
    active = { form, status, controls: controls.map(control => [control, control.getAttribute("aria-disabled")]), method };
    if (method === "post") {
      markPostPending(true);
      if (form.matches("[data-review-bulk]")) {
        const selected = [...form.querySelectorAll('[name="draft"]')].find(control =>
          control.type === "checkbox" ? control.checked : !!control.value);
        rememberQueue(selected?.closest("tr") || queueRows()[0]);
      }
    }
    const attempt = active;
    attempt.timer = setTimeout(() => {
      if (active !== attempt) return;
      status.textContent = method === "post"
        ? "Still waiting for the server. The outcome is not known yet. Do not submit again."
        : "Still loading results…";
    }, 8000);
    form.dataset.adminPending = "";
    for (const control of controls) control.setAttribute("aria-disabled", "true");
    status.textContent = method === "get" ? "Loading results…" : "Submitting… Waiting for the server.";
  });
}

// Native history restoration may bring back the original document after an
// uncertain POST. Never silently replay or claim that the write succeeded.
window.addEventListener("pageshow", event => {
  if (!active) {
    if (history.state?.[pendingKey] === true) showRecovery();
    return;
  }
  // Only history restoration, never the initial document load, unlocks a pending native navigation.
  if (!event.persisted && !pageWasHidden) return;
  pageWasHidden = false;
  const { form, status, controls, method, timer } = active;
  clearTimeout(timer);
  delete form.dataset.adminPending;
  for (const [control, previous] of controls) {
    if (previous === null) control.removeAttribute("aria-disabled");
    else control.setAttribute("aria-disabled", previous);
  }
  status.textContent = method === "post"
    ? "Submission outcome is unknown. Check the current record before retrying."
    : "Search interrupted. You can search again.";
  active = null;
  if (method === "post") showRecovery();
});
window.addEventListener("offline", () => {
  if (active?.method === "post")
    active.status.textContent = "Connection lost. Submission outcome is not known. Do not submit again.";
});
if (history.state?.[pendingKey] === true) showRecovery();

// WS-10 / LK-26 / UC-03: enhance only explicit copy affordances: a public catalog
// barcode, or the one-time voucher code on "Voucher created".
// No clipboard reads, telemetry, automatic copying, or hidden sensitive values.
const copyKinds = {
  barcode: { pattern: /^\d{8,14}$/, label: "Copy barcode", done: "Barcode copied.", noun: "barcode" },
  voucher: { pattern: /^AHRL(-[0-9A-HJKMNP-TV-Z]{4}){3}$/, label: "Copy code", done: "Voucher code copied.", noun: "voucher code" },
};
for (const row of document.querySelectorAll("main .admin-copy")) {
  const value = row.querySelector(".admin-copy-value");
  const kind = copyKinds[row.dataset.copyKind === "voucher" ? "voucher" : "barcode"];
  if (!value || !kind.pattern.test(value.textContent.trim())) continue;
  const text = value.textContent.trim();
  const button = document.createElement("button");
  button.type = "button";
  button.className = "admin-copy-button";
  button.setAttribute("aria-label", kind.label);
  button.textContent = kind.label;
  const status = document.createElement("span");
  status.className = "admin-copy-status";
  status.setAttribute("role", "status");
  row.append(button, status);
  let pending = false;
  let reset;
  button.addEventListener("click", async () => {
    if (pending) return;
    clearTimeout(reset);
    button.textContent = kind.label;
    status.textContent = "";
    pending = true;
    button.setAttribute("aria-disabled", "true");
    try {
      if (typeof navigator.clipboard?.writeText !== "function") {
        status.textContent = `Clipboard unavailable. Select the ${kind.noun} to copy manually.`;
        return;
      }
      await navigator.clipboard.writeText(text);
      button.textContent = "Copied";
      status.textContent = kind.done;
      reset = setTimeout(() => {
        button.textContent = kind.label;
        status.textContent = "";
      }, 1600);
    } catch {
      status.textContent = `Copy failed. Select the ${kind.noun} to copy manually.`;
    } finally {
      pending = false;
      button.removeAttribute("aria-disabled");
    }
  });
}


// LI-27b: preview is a separate read-only request, never a native submit.
// Abort prior work and hide stale calculations immediately on each edit.
for (const form of document.querySelectorAll("[data-nutrition-preview-form]")) {
  const result = form.querySelector("[data-nutrition-preview-result]");
  const status = form.querySelector("[data-nutrition-status]");
  const button = form.querySelector("[data-nutrition-recalculate]");
  if (!result || !status || !button) continue;
  button.hidden = false;
  let timer, controller, generation = 0;
  function schedule(delay) {
    clearTimeout(timer);
    controller?.abort();
    const requestId = ++generation;
    result.hidden = true;
    status.textContent = "Preview out of date. Recalculating…";
    timer = setTimeout(async () => {
      controller = new AbortController();
      const signal = controller.signal;
      try {
        const response = await fetch("/admin/nutrition-preview", {
          method: "POST", credentials: "same-origin", redirect: "error",
          body: new URLSearchParams(new FormData(form)), signal
        });
        if (!response.ok) throw new Error("Preview unavailable");
        const html = await response.text();
        if (generation !== requestId || signal.aborted) return;
        // Only this authenticated same-origin endpoint returns encoded markup.
        result.innerHTML = html;
        result.hidden = false;
        status.textContent = "Preview recalculated. Nothing saved.";
      } catch {
        if (generation !== requestId || signal.aborted) return;
        status.textContent = "Preview unavailable. Retry when connected; your edits are not saved.";
      }
    }, delay);
  }
  form.addEventListener("input", () => schedule(350));
  form.addEventListener("change", () => schedule(350));
  button.addEventListener("click", () => schedule(0));
  form.addEventListener("submit", () => {
    clearTimeout(timer); controller?.abort(); generation++;
  });
  window.addEventListener("pagehide", () => {
    clearTimeout(timer); controller?.abort(); generation++;
  });
}

// AV-15: values from a page that may show another product stay unselectable until the
// operator ticks "Same product, checked by me". The server enforces the same rule.
for (const form of document.querySelectorAll("form[data-ai-apply]")) {
  const tick = form.querySelector("[data-ai-same-product]");
  if (!tick) continue;
  const sync = () => {
    for (const box of form.querySelectorAll("tr[data-ai-doubtful] input[name='apply'], [data-ai-source-link][data-ai-doubtful] input[name='sourceLink']")) {
      box.disabled = !tick.checked;
      if (!tick.checked) box.checked = false;
    }
  };
  tick.addEventListener("change", sync);
  sync();
}

// HA-40: do not restore a revealed voucher code from browser history.
const voucherCode = document.querySelector("[data-voucher-code]");
if (voucherCode) {
  const clearVoucherCode = () => { voucherCode.textContent = "Code no longer available"; };
  window.addEventListener("pagehide", clearVoucherCode);
  window.addEventListener("pageshow", event => { if (event.persisted) clearVoucherCode(); });
}

// Account menu (header avatar): the native disclosure works without script; this only
// closes it on an outside click or Escape, and returns focus to the avatar on Escape.
const accountMenu = document.querySelector(".account");
if (accountMenu) {
  const accountToggle = accountMenu.querySelector("summary");
  document.addEventListener("click", event => {
    if (accountMenu.open && !accountMenu.contains(event.target)) accountMenu.open = false;
  });
  document.addEventListener("keydown", event => {
    if (event.key === "Escape" && accountMenu.open) {
      accountMenu.open = false;
      accountToggle.focus();
    }
  });
}

// WS-14f-7: keys on the review workbench, an enhancement only. n opens the next unchecked
// product, j and k the next and previous product, c runs the AI check on the selected draft
// through its own form. No key approves, edits or deletes.
const workbench = document.querySelector("[data-review-workbench]");
if (workbench) {
  const hint = workbench.querySelector("[data-review-keys]");
  if (hint) hint.hidden = false;
  const links = { n: "[data-next-unchecked]", j: "[data-review-next]", k: "[data-review-previous]" };
  document.addEventListener("keydown", event => {
    if (event.defaultPrevented || event.repeat || event.altKey || event.ctrlKey || event.metaKey || event.shiftKey) return;
    const target = event.target;
    if (target instanceof HTMLElement &&
      (target.isContentEditable || target.closest("input, select, textarea, [contenteditable]"))) return;
    if (links[event.key]) {
      const link = workbench.querySelector(links[event.key]);
      if (!link) return;
      event.preventDefault();
      link.click();
    } else if (event.key === "c") {
      const form = workbench.querySelector("[data-ai-check-form]");
      const button = form?.querySelector('button:not([disabled]):not([type="button"])');
      if (!button) return;
      event.preventDefault();
      form.requestSubmit(button);
    }
  });
}
