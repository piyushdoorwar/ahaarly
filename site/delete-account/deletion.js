"use strict";
const statusElement = document.getElementById("status");
const confirmation = document.getElementById("confirmation");
const submit = document.getElementById("submit");
const cancel = document.getElementById("cancel");
let credential = null;

// GA-L4a: for display only; the server verifies the token.
function signedInAs(token) {
  try {
    const payload = token.split(".")[1].replace(/-/g, "+").replace(/_/g, "/");
    const bytes = Uint8Array.from(atob(payload), character => character.charCodeAt(0));
    const { email } = JSON.parse(new TextDecoder().decode(bytes));
    if (typeof email === "string" && email) return "Signed in as " + email;
  } catch {
    // An unreadable token is still sent to the server, which decides.
  }
  return "Google account verified.";
}

async function initialize() {
  if (!window.google?.accounts?.id) {
    statusElement.textContent = "Google sign-in is unavailable. Reload this page to retry.";
    return;
  }
  let nonce;
  try {
    const res = await fetch("/api/v1/auth/nonce", { method: "POST", credentials: "omit", cache: "no-store" });
    if (res.ok) {
      const data = await res.json();
      if (typeof data?.nonce === "string" && data.nonce.length > 0) nonce = data.nonce;
    }
  } catch {
    // Proceed without nonce if offline; submit will still fail cleanly.
  }
  const initConfig = {
    client_id: "362336860135-t916ki1gq06j0uqjff09rs9fj1gvlcp0.apps.googleusercontent.com",
    callback: (response) => {
      if (submit.disabled) return;
      credential = response.credential;
      confirmation.hidden = !credential;
      statusElement.textContent = credential ? signedInAs(credential) : "Google sign-in failed.";
    },
  };
  if (nonce) initConfig.nonce = nonce;
  google.accounts.id.initialize(initConfig);
  // GA-L4a: under 200px wide, Google shows the plain button, never one account's name and email.
  google.accounts.id.renderButton(document.getElementById("google-button"),
    { type: "standard", theme: "outline", size: "large", text: "signin_with", width: 199 });
  statusElement.textContent = "";
}
cancel.addEventListener("click", () => {
  credential = null;
  confirmation.hidden = true;
  statusElement.textContent = "Request cancelled. Nothing was submitted.";
});
submit.addEventListener("click", async () => {
  if (!credential || submit.disabled) return;
  submit.disabled = true;
  cancel.disabled = true;
  submit.setAttribute("aria-busy", "true");
  submit.textContent = "Submitting…";
  statusElement.textContent = "Submitting your request. This does not mean your account has been deleted.";
  const idToken = credential;
  credential = null;
  try {
    const response = await fetch("/api/v1/account/deletion-request", {
      method: "POST", credentials: "omit", cache: "no-store",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ idToken }),
    });
    // SITE-4: branch on status first; error pages from the edge are HTML, not JSON.
    const isJson = (response.headers.get("content-type") || "").includes("application/json");
    const result = response.ok && isJson ? await response.json().catch(() => ({})) : {};
    if (response.ok && result.reference) {
      statusElement.textContent = "Your account deletion is under review. Reference: " + result.reference;
    } else if (response.status === 404) {
      statusElement.textContent = "There is no Ahaarly account for this Google account.";
    } else if (response.status === 401 || response.status === 403) {
      statusElement.textContent = "Google couldn't verify this account. Sign in again to retry.";
    } else if (response.status === 429) {
      statusElement.textContent = "Too many attempts. Please wait a few minutes and try again.";
    } else {
      statusElement.textContent = "Couldn't submit the request. Sign in again to retry.";
    }
  } catch {
    statusElement.textContent = "Couldn't reach Ahaarly. Sign in again to retry.";
  } finally {
    confirmation.hidden = true;
    submit.removeAttribute("aria-busy");
    submit.textContent = "Request deletion";
    submit.disabled = false;
    cancel.disabled = false;
  }
});
window.addEventListener("load", initialize, { once: true });
