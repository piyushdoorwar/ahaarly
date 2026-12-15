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

const forms = document.querySelectorAll("main form");
for (const form of forms) {
  const status = document.createElement("p");
  status.className = "admin-form-status";
  status.setAttribute("role", "status");
  form.append(status);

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
    const controls = [...form.elements].filter(control =>
      (control.type === "submit" || control.type === "image") && !control.disabled);
    active = { form, status, controls: controls.map(control => [control, control.getAttribute("aria-disabled")]), method };
    if (method === "post") markPostPending(true);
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

// WS-10 / LK-26: enhance only explicit public catalog barcode affordances.
// No clipboard reads, telemetry, automatic copying, or hidden sensitive values.
for (const row of document.querySelectorAll("main .admin-copy")) {
  const value = row.querySelector(".admin-copy-value");
  if (!value || !/^\d{8,14}$/.test(value.textContent)) continue;
  const button = document.createElement("button");
  button.type = "button";
  button.className = "admin-copy-button";
  button.setAttribute("aria-label", "Copy barcode");
  button.textContent = "Copy barcode";
  const status = document.createElement("span");
  status.className = "admin-copy-status";
  status.setAttribute("role", "status");
  row.append(button, status);
  let pending = false;
  let reset;
  button.addEventListener("click", async () => {
    if (pending) return;
    clearTimeout(reset);
    button.textContent = "Copy barcode";
    status.textContent = "";
    pending = true;
    button.setAttribute("aria-disabled", "true");
    try {
      if (typeof navigator.clipboard?.writeText !== "function") {
        status.textContent = "Clipboard unavailable. Select the barcode to copy manually.";
        return;
      }
      await navigator.clipboard.writeText(value.textContent);
      button.textContent = "Copied";
      status.textContent = "Barcode copied.";
      reset = setTimeout(() => {
        button.textContent = "Copy barcode";
        status.textContent = "";
      }, 1600);
    } catch {
      status.textContent = "Copy failed. Select the barcode to copy manually.";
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
