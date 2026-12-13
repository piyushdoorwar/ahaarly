// WS-08/10 / LK-24/26: progressive enhancement, never replace native navigation.
// Keep submitter name/value and formaction intact: a disabled submitter would be omitted.
let active = null;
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
    const controls = [...form.elements].filter(control =>
      (control.type === "submit" || control.type === "image") && !control.disabled);
    active = { form, status, controls: controls.map(control => [control, control.getAttribute("aria-disabled")]), method };
    form.dataset.adminPending = "";
    for (const control of controls) control.setAttribute("aria-disabled", "true");
    status.textContent = method === "get" ? "Loading results…" : "Submitting… Waiting for the server.";
  });
}

// Native history restoration may bring back the original document after an
// uncertain POST. Never silently replay or claim that the write succeeded.
window.addEventListener("pageshow", () => {
  if (!active) return;
  const { form, status, controls, method } = active;
  delete form.dataset.adminPending;
  for (const [control, previous] of controls) {
    if (previous === null) control.removeAttribute("aria-disabled");
    else control.setAttribute("aria-disabled", previous);
  }
  status.textContent = method === "post"
    ? "Submission outcome is unknown. Check the current record before retrying."
    : "Search interrupted. You can search again.";
  active = null;
});
