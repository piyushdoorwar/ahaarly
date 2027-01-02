"use strict";

const V = Ahaarly;
const N = PreviewNavigation;
const O = PreviewOnboarding;
const B = PreviewBilling;
const Motion = PreviewMotion;
// Kept from the folder's old name so demo data saved in the browser survives the rename.
const storageKey = "ahaarly-figma-preview-v1";
const app = document.querySelector("#app");
const iconTooltip = document.querySelector("#icon-tooltip");
const toastNode = document.querySelector("#toast");
const profileKeys = new Set(Object.keys(V.seed().profile));
const { samplePhoto, scaleFood, canonicalBarcode, value, amount, isPositive, validDrink, loggedTime, validDate, responseTo } = V;
const theme = document.querySelector("#preview-theme");
const connections = document.querySelector("#preview-connections");
// BL-01 / BL-25: which build the preview stands in for; the site build offers no purchase.
const buildControl = document.querySelector("#preview-build");
const calorieFixture = document.querySelector("#preview-calorie-goal");
const bodyControlSelect = document.querySelector("#preview-body");
const proteinFixtureSelect = document.querySelector("#preview-protein");
const allergenFixtureSelect = document.querySelector("#preview-allergen");
const resetButton = document.querySelector("#preview-reset");
// SEC-13: what coming back to the app does; with the app lock on it is locked and nothing under it is drawn.
document.querySelector("#preview-reopen")?.addEventListener("click", () => { ui.locked = state.settings.appLock === true; if (ui.locked) ui.modal = null; draw(); });
document.querySelector("#preview-water-tap")?.addEventListener("click", () => waterReminderTap());
// NV-18, DC-19: outside the phone, like the launcher and the share sheet. Each choice acts once.
const shortcutPicker = document.querySelector("#preview-shortcut"), sharePicker = document.querySelector("#preview-share");
for (const name of V.SHORTCUTS) shortcutPicker?.append(new Option(name, name));
shortcutPicker?.addEventListener("change", () => { const name = shortcutPicker.value; shortcutPicker.value = ""; openShortcut(name); });
sharePicker?.addEventListener("change", () => { const what = sharePicker.value; sharePicker.value = ""; shareIn(what); });
const reviewControls = ["size", "text"];

function readStorage(key) {
  try { return JSON.parse(localStorage.getItem(key)); } catch { return null; }
}

let state = readStorage(storageKey) || V.showcase(V.seed());
// CG-21 / PT-21: demo data saved before specs 41 and 44 gets empty weight, height and strength; no mode is chosen.
if (state.profile && !Object.hasOwn(state.profile, "strength")) {
  state.profile = { goal: "", strength: "", weightKg: "", weightSaved: "", heightCm: "", heightSaved: "", ...state.profile };
}
// CG-12: with nothing chosen, Automatic is stored as soon as both targets can be worked out.
function adoptAutomaticMode() {
  const p = state.profile;
  if (!p || V.CalorieGoal.modeChosen(p) || V.CalorieGoal.calorieMode(p) === "automatic") return;
  if (!V.automaticGoal(state, ui, p)?.ok || !V.automaticProtein(state, ui, p)?.ok) return;
  state.profile = { ...p, calorieMode: "automatic", proteinMode: "automatic" };
}
recoverPreviewTurns(state.chats);
if (state.signed) {
  state.dayChat = todayChat().id;
  state.date = V.today;
}
function initialUi() {
  return {
    page: state.onboarding && !state.onboarding.finished && (state.signed || state.onboarding.step === 1) ? "onboarding" : state.signed && !state.previewRequiredTermsVersion ? "day" : "signIn",
    onboarding: state.onboarding || null,
    data: {}, history: [], modal: null, overlayHistory: [], period: "Today",
    usagePeriod: "7 days", fields: {}, query: "", composer: "", photos: [], error: "",
    chatDrafts: {}, remainingPhotos: [], referenceText: "", dayFollow: {}, dayScroll: {}, followPending: {}, foodMessages: [], draft: null, weekDate: V.today, mode: "working",
    termsGate:state.signed&&state.previewRequiredTermsVersion?V.termsGate(state,"updated"):null,
    recoveryFixture: Boolean(state.deletionReceipt), draftDesign: true,
    build: buildControl?.value === "site" ? "site" : "play",
    // BL-25: results of simulated purchases in this browser session, laid over the fixture summary.
    billingLocal: { grants: [], pending: [], owned: [], termsAccepted: false },
  };
}
let ui = initialUi();
if(ui.termsGate)ui.modal={id:"termsAcceptance",data:{},draft:{}};
let serviceTimer;
let toastTimer;
let focusOrigin;
let pendingFocus;
let suppressChatClick = false;
let healthTimer;
let tooltipTrigger;

function checkDashboardHealth() {
  clearTimeout(healthTimer);
  ui.healthChecking = ui.mode === "health-checking";
  if (ui.healthChecking) healthTimer = setTimeout(() => {
    ui.healthChecking = false;
    draw();
  }, 1400);
}

function el(tag, classes = "", text) {
  const node = document.createElement(tag);
  node.className = classes;
  if (text !== undefined) node.textContent = text;
  return node;
}
function add(parent, children) { for (const child of children.flat(Infinity)) if (child) parent.append(child); return parent; }
function hideIconTooltip() {
  tooltipTrigger = null;
  iconTooltip.hidden = true;
}
function showIconTooltip(button, text) {
  if (button.disabled || !button.isConnected) return;
  const frame = app.getBoundingClientRect();
  const anchor = button.getBoundingClientRect();
  const container = button.closest(".page-band")?.getBoundingClientRect() || anchor;
  const left = Math.max(frame.left, 0) + 6;
  const right = Math.min(frame.right, window.innerWidth) - 6;
  const top = Math.max(frame.top, 0) + 6;
  const bottom = Math.min(frame.bottom, window.innerHeight) - 6;
  if (right <= left || bottom <= top || anchor.bottom <= top || anchor.top >= bottom) return;
  tooltipTrigger = button;
  iconTooltip.textContent = text;
  iconTooltip.style.maxWidth = (right - left) + "px";
  iconTooltip.hidden = false;
  const { width, height } = iconTooltip.getBoundingClientRect();
  const centered = anchor.left + (anchor.width - width) / 2;
  const below = container.bottom + 6;
  const preferredY = below + height <= bottom ? below : container.top - height - 6;
  iconTooltip.style.left = (Math.max(left, Math.min(centered, right - width)) - frame.left) + "px";
  iconTooltip.style.top = (Math.max(top, Math.min(preferredY, bottom - height)) - frame.top) + "px";
}
function bindIconTooltip(button, label) {
  button.addEventListener("pointerenter", event => {
    if (event.pointerType !== "touch") showIconTooltip(button, label);
  });
  button.addEventListener("pointerleave", () => {
    if (tooltipTrigger === button && !button.matches(":focus-visible")) hideIconTooltip();
  });
  button.addEventListener("focus", () => {
    if (button.matches(":focus-visible")) showIconTooltip(button, label);
  });
  button.addEventListener("blur", () => {
    if (tooltipTrigger === button && !button.matches(":hover")) hideIconTooltip();
  });
}
function labelIcon(name) {
  const svg = "http://www.w3.org/2000/svg";
  const icon = document.createElementNS(svg, "svg");
  icon.setAttribute("class", "icon");
  icon.setAttribute("aria-hidden", "true");
  const use = document.createElementNS(svg, "use");
  use.setAttribute("href", "#" + name);
  icon.append(use);
  return icon;
}
// LK-78: the large avatar's last drawn photo, so only a new one animates.
let avatarDrawn;
// LK-73: a bookmark that has just turned filled cross-fades in (150ms); a redraw does not replay it.
const glyphsDrawn = new Map();
function filledGlyph(icon, name, key) {
  if (!key) return icon;
  if (V.glyphFilling(glyphsDrawn, key, name)) icon.classList.add("is-filling");
  return icon;
}
function foodTile(name) {
  const [initial] = (name || "").trim();
  if (!initial) return null;
  const tile = el("span", "food-initial", initial.toUpperCase());
  tile.setAttribute("aria-hidden", "true");
  return tile;
}
// LK-61, IC-06: three original flat food drawings in theme colours; screen readers skip them.
const emptyDrawings = {
  "food-log": '<circle cx="48" cy="50" r="30" class="fill-tint"/><circle cx="48" cy="50" r="30" class="line-accent" stroke-width="3"/><circle cx="48" cy="50" r="19" class="line-accent half" stroke-width="2"/>'
    // LK-61: the fork and knife are drawn upright around their middles; styles.css moves them.
    + '<g class="cutlery fork"><rect x="-2" y="-6" width="4" height="30" rx="2" class="fill-muted"/><path d="M-4 -22v12M0 -22v12M4 -22v12M-4 -9h8" class="line-muted" stroke-width="2.5" stroke-linecap="round"/></g>'
    + '<g class="cutlery knife"><rect x="-3" y="-23" width="6" height="27" rx="3" class="fill-muted"/><rect x="-2" y="-1" width="4" height="25" rx="2" class="fill-muted"/></g>',
  "my-foods": '<rect x="24" y="26" width="48" height="58" rx="12" class="fill-tint"/><rect x="24" y="26" width="48" height="58" rx="12" class="line-accent" stroke-width="3"/><rect x="30" y="14" width="36" height="12" rx="6" class="fill-accent"/><ellipse cx="48" cy="55" rx="12" ry="7" class="fill-muted"/><path d="M39 55h18" class="line-tint" stroke-width="2" stroke-linecap="round"/>',
  dashboard: '<path d="M14 54a34 26 0 0 0 68 0z" class="fill-accent"/><rect x="10" y="50" width="76" height="6" rx="3" class="fill-tint"/><rect x="38" y="80" width="20" height="6" rx="3" class="fill-accent"/>'
    // LK-61: three curly wisps; styles.css lifts them one after another.
    + [34, 48, 62].map(x => '<path d="M' + x + ' 44c-6 -6.5 6 -6.5 0 -13c-6 -6.5 6 -6.5 0 -13" class="line-muted steam" stroke-width="3" stroke-linecap="round"/>').join("")
};
function emptyDrawing(kind, size) {
  const holder = el("span", "empty-drawing");
  holder.innerHTML = '<svg viewBox="0 0 96 96" width="' + size + '" height="' + size + '" aria-hidden="true" focusable="false">' + emptyDrawings[kind] + "</svg>";
  return holder;
}
// LK-69: a Food log or My Foods row added while its list is open expands into place once.
const rowsSeen = new Map();
function enterRow(node, id) {
  if (id && V.rowEntering(rowsSeen, ui.page + ":" + state.date, id)) node.classList.add("row-enter");
  return node;
}
// LK-70: a photo just taken or chosen lands in its composer slot once.
function landing(src) {
  const list = ui.landingPhotos || [];
  if (!list.includes(src)) return false;
  ui.landingPhotos = list.filter(item => item !== src);
  return true;
}
// LK-81: Dashboard meters fill from empty the first time a day is shown in this session (400ms,
// decelerate), then move from their old width to the new one; an unchanged value does not move.
const meterWidths = new Map();
function fillMeter(segment, key, width) {
  const from = V.meterFrom(meterWidths, key, width);
  if (!segment || from == null || Motion.reduced()) return;
  segment.animate([{ width: from + "%" }, { width: width + "%" }], { duration: Motion.ms.page, easing: Motion.ease.enter });
}
// LK-80: the credits ring's last drawn share, so only a rise sweeps.
let ringShown = null;
// LK-80: a refused voucher code shakes the field once (3 cycles, 4px, 300ms); the phone adds the reject haptic.
let voucherShaken = null;
function shakeVoucher() {
  const at = ui.page === "redeemVoucher" ? ui.data?.voucherErrorAt : null;
  if (!at || at === voucherShaken) return;
  voucherShaken = at;
  const input = app.querySelector('input[name="voucherCode"]');
  if (!input || Motion.reduced()) return;
  input.animate(V.shakeFrames(), { duration: Motion.ms.sheet, easing: "linear" });
}
// LK-72, LK-77: the open sheet slides away, then the action runs; never during reduced motion.
let leavingSheet = false;
function leaveSheet(action, highlight = false) {
  if (leavingSheet) { leavingSheet = false; return false; }
  const shade = app.querySelector(".overlay.sheet:not(.photo-view), .overlay.capture-sheet");
  const dialog = shade?.querySelector(".dialog");
  if (!shade || !dialog || Motion.reduced() || (ui.overlayHistory?.length && !highlight)) return false;
  if (highlight) (focusOrigin || document.activeElement)?.closest?.(".saved-food, .saved-food-insight-row")?.classList.add("is-chosen");
  const run = () => { leavingSheet = true; if (action[0] === "open") ui.pickerExpanded = false; dispatch(action); };
  shade.animate([{ backgroundColor: getComputedStyle(shade).backgroundColor }, { backgroundColor: "transparent" }],
    { duration: Motion.ms.quick, easing: Motion.ease.exit, fill: "forwards" });
  dialog.animate([{ translate: "0 0" }, { translate: "0 100%" }], { duration: Motion.ms.quick, easing: Motion.ease.exit, fill: "forwards" })
    .finished.then(run, run);
  return true;
}
// LK-71: grow the viewer from its thumbnail, shrink it back on close, and drag down to dismiss.
function photoParts() {
  const overlay = app.querySelector(".overlay.photo-view");
  return { overlay, image: overlay?.querySelector(".sample-photo"), viewport: overlay?.querySelector(".photo-viewport") };
}
function flipFrom(image, origin) {
  const to = image.getBoundingClientRect();
  if (!origin || !to.width || !to.height) return null;
  const scale = origin.width / to.width;
  return "translate(" + (origin.left + origin.width / 2 - (to.left + to.width / 2)) + "px, " + (origin.top + origin.height / 2 - (to.top + to.height / 2)) + "px) scale(" + scale + ")";
}
function growPhoto() {
  const { overlay, image, viewport } = photoParts();
  if (!overlay || !image) return;
  if (viewport && !viewport.dataset.drag) {
    viewport.dataset.drag = "";
    let start = null, offset = 0;
    viewport.addEventListener("pointerdown", event => { if (ui.zoom === 1 && event.isPrimary) start = event.clientY; });
    viewport.addEventListener("pointermove", event => {
      if (start == null) return;
      offset = event.clientY - start;
      image.style.translate = "0 " + offset + "px";
      overlay.style.backgroundColor = "rgb(0 0 0 / " + V.viewerBackdrop(offset, overlay.clientHeight) + ")";
    });
    const end = () => {
      if (start == null) return;
      start = null;
      if (V.viewerDismisses(offset, overlay.clientHeight)) { dispatch(["close"]); return; }
      image.style.transition = "translate " + Motion.ms.card + "ms " + Motion.ease.standard;
      image.style.translate = "0 0"; overlay.style.backgroundColor = "";
      setTimeout(() => { image.style.transition = ""; }, Motion.ms.card);
      offset = 0;
    };
    for (const name of ["pointerup", "pointercancel", "pointerleave"]) viewport.addEventListener(name, end);
  }
  if (!ui.photoGrow) return;
  ui.photoGrow = false;
  const kind = Motion.choose("shared", { reducedMotion: Motion.reduced(), lowEndDevice: Motion.lowEnd() });
  if (kind === "none") return;
  const from = kind === "shared" && flipFrom(image, ui.photoOrigin);
  overlay.animate([{ opacity: 0 }, { opacity: 1 }], { duration: Motion.ms.sheet, easing: Motion.ease.enter });
  if (from) image.animate([{ transform: from }, { transform: "none" }], { duration: Motion.ms.sheet, easing: Motion.ease.enter });
}
function shrinkPhoto() {
  const { overlay, image } = photoParts();
  if (!overlay || !image || overlay.dataset.closing || Motion.reduced()) return false;
  overlay.dataset.closing = "";
  const kind = Motion.choose("shared", { lowEndDevice: Motion.lowEnd() });
  const to = kind === "shared" && flipFrom(image, ui.photoOrigin);
  const done = () => { ui.photoOrigin = null; close(); draw(); };
  overlay.animate([{ opacity: 1 }, { opacity: 0 }], { duration: Motion.ms.sheet, easing: Motion.ease.exit, fill: "forwards" });
  (to ? image.animate([{ transform: "none" }, { transform: to }], { duration: Motion.ms.sheet, easing: Motion.ease.exit, fill: "forwards" })
    : image.animate([{ opacity: 1 }, { opacity: 0 }], { duration: Motion.ms.sheet, fill: "forwards" })).finished.then(done, done);
  return true;
}
// LK-68: the first five proposal rows fade in 30ms apart; later rows come with the fifth.
function withRow(node, row) {
  if (row != null) node.style.setProperty("--row", String(Math.min(row, 4)));
  return node;
}
// LK-68: after a save the totals strip counts from the old figures to the new ones (400ms).
const shownTotals = new Map();
function countUpTotals() {
  [...document.querySelectorAll("#app .day-totals .totals-value")].forEach((figure, index) => {
    const key = [ui.page, state.dayChat, state.date, index].join(":");
    const text = figure.textContent;
    const target = Number((text.match(/[0-9.,]+/) || [""])[0].replace(/,/g, ""));
    const unit = text.replace(/^[0-9.,]+/, "");
    const from = shownTotals.get(key);
    shownTotals.set(key, target);
    if (from == null || from === target || !Number.isFinite(target) || Motion.reduced()) return;
    const start = performance.now();
    const step = now => {
      const t = Math.min(1, (now - start) / Motion.ms.page), eased = 1 - Math.pow(1 - t, 3);
      figure.textContent = V.number(from + (target - from) * eased) + unit;
      if (t < 1 && figure.isConnected) requestAnimationFrame(step);
    };
    requestAnimationFrame(step);
  });
}
function mealThumb(src, size) {
  if (!src) return null;
  const image = el("img", "meal-thumb");
  image.alt = "";
  image.setAttribute("aria-hidden", "true");
  image.decoding = "async";
  image.width = size; image.height = size;
  image.src = src;
  return image;
}
function act(classes, label, action, children = [label]) {
  const button = el("button", classes);
  button.type = "button";
  if (label) button.setAttribute("aria-label", label);
  add(button, children);
  if (action) {
    if (Array.isArray(action)) button.dataset.focusAction = JSON.stringify(action);
    button.addEventListener("click", event => {
      const prior = focusOrigin;
      focusOrigin = event.currentTarget;
      try { if (typeof action === "function") action(event); else dispatch(action); }
      finally { focusOrigin = prior; }
    });
  }
  else button.disabled = true;
  return button;
}
// CG-23..CG-25: the source lines under Weight and Height, select-all on a shown reading, and its return on blur.
function bodyFieldBehaviour(label, input, d) {
  const help = el("span", "body-lines t label muted");
  help.setAttribute("aria-live", "polite");
  let showsReading = d.showsReading;
  const show = view => {
    help.replaceChildren(...view.lines.map(line => el("span", "body-line", line)));
    help.hidden = !view.lines.length;
    input.setAttribute("aria-label", view.spoken);
    showsReading = view.showsReading;
  };
  show(d);
  queueMicrotask(() => label.append(help));
  input.addEventListener("focus", () => { if (showsReading) setTimeout(() => input.select()); });
  input.addEventListener("input", () => {
    ui.fields[d.body] = input.value;
    ui.bodyDirty = { ...ui.bodyDirty, [d.body]: V.bodySave(state, ui, d.body) !== undefined };
    show(V.bodyFieldView(state, ui, d.body));
    refreshProfileSave();
  });
  input.addEventListener("blur", () => {
    if (!V.bodyFieldView(state, ui, d.body).restoresOnBlur) return;
    delete ui.fields[d.body];
    if (ui.bodyDirty) delete ui.bodyDirty[d.body];
    const view = V.bodyFieldView(state, ui, d.body);
    input.value = view.text;
    show(view);
  });
}

// QR-07: typing stops at the limit, a paste is cut with a word about it, and a counter shows for the last tenth.
function limitText(input, limit, host) {
  if (!limit) return;
  input.maxLength = limit;
  const counter = el("span", "t label muted limit-counter");
  counter.setAttribute("aria-live", "polite");
  const show = () => { counter.textContent = V.limitCounter(input.value.length, limit); counter.hidden = !counter.textContent; };
  show();
  input.addEventListener("input", show);
  input.addEventListener("paste", event => {
    const pasted = event.clipboardData?.getData("text") || "", kept = input.value.length - (input.selectionEnd - input.selectionStart);
    if (kept + pasted.length > limit) setTimeout(() => notify(V.SHORTENED));
  });
  queueMicrotask(() => host.append(counter));
}
function fieldControl(d) {
  const label = el("label", d.outlined ? "field outlined-field" : "field");
  if (d.picker) {
    label.classList.add("pick-file");
    label.append(labelIcon("photos"));
  }
  const caption = el("span", "", d.label);
  if (!d.outlined) label.append(caption);
  const input = el(d.input === "textarea" ? "textarea" : d.input === "select" ? "select" : "input");
  input.name = d.key;
  input.setAttribute("aria-label", d.label);
  if (d.outlined) input.placeholder = d.label;
  if (d.input === "select") {
    for (const value of d.options) { const option = el("option", "", value || "Optional"); option.value = value; input.append(option); }
  } else if (input.tagName === "INPUT") {
    input.type = ["decimal", "numeric"].includes(d.input) ? "text" : d.input;
    if (d.input === "decimal" || d.input === "numeric") input.inputMode = d.input;
    if (d.input === "date") input.max = V.today;
    if (d.input === "file") {
      input.accept = d.key === "image" ? "image/*" : "application/json,.json";
      input.multiple = Boolean(d.multiple);
    }
  }
  if (d.input !== "file") input.value = d.value ?? "";
  // UC-31: an amount is selected on focus, so typing replaces it.
  if (["decimal", "numeric"].includes(d.input) && !d.body) {
    // The click that brought the focus would put the cursor back, so it selects once more.
    let focusing = false;
    input.addEventListener("focus", () => { focusing = true; setTimeout(() => input.select()); });
    input.addEventListener("click", () => { if (focusing) input.select(); focusing = false; });
    input.addEventListener("input", () => { focusing = false; });
  }
  if (["text", "textarea"].includes(d.input)) limitText(input, V.textLimit(d.label), label);
  if (d.body) bodyFieldBehaviour(label, input, d);
  if (d.disabled || ui.busy?.operation==="profileSave") input.disabled = true;
  if (d.invalid) input.setAttribute("aria-invalid", "true");
  if (d.readOnly) input.readOnly = true;
  else if (d.input === "file") input.addEventListener("change", () => { if (input.files.length) readFiles(d.key, Array.from(input.files)); });
  else if (d.preference) input.addEventListener("change",()=>dispatch(["setPreference",d.key,input.value]));
  else if (d.waterReminder) input.addEventListener("change",()=>dispatch(["waterReminder",{[d.waterReminder]:input.value}]));
  else if (d.setting) input.addEventListener("change", () => {
    state.settings[d.key] = input.value;
    persist();
  });
  else input.addEventListener("input", () => {
    if (ui.modal) ui.modal.draft[d.key] = input.value;
    else if (d.key === "query") ui.query = input.value;
    else ui.fields[d.key] = input.value;
    if (d.input === "search") refreshFilter(d.key);
    if (ui.modal?.id === "editItem") {
      // CF-16: typing a quantity clears the chip; the line under the chips follows every value.
      if (d.key === "amount") ui.modal.draft.chip = null;
      if (d.key === "amount" || d.key === "unit") refreshScaledNutrients();
      const chips = app.querySelector(".dialog .item-amount");
      const shown = V.overlay(state, ui)?.children.find(node => node?.className === "col item-amount");
      if (chips && shown) chips.replaceWith(block(shown));
      refreshEntryEditReason();
    }
    if (ui.modal?.id === "foodEditor") refreshFoodChanges();
    if (["editItem", "foodEditor"].includes(ui.modal?.id)) {
      const slot = app.querySelector(".dialog .unlikely-slot"), find = nodes => (nodes || []).flat(9)
        .reduce((hit, n) => hit || (n?.className === "col unlikely-slot" ? n : find(n?.children)), null);
      const shown = slot && find(V.overlay(state, ui)?.children);
      if (shown) slot.replaceWith(block(shown));
    }
    if (ui.modal?.id === "moveMeal") draw();
    if (ui.modal?.id === "redeemOnb") {
      const redeem = app.querySelector('.dialog button[aria-label="Redeem"]');
      // The button is rendered without an action while the field is empty, so bind it here.
      if (redeem) {
        redeem.disabled = !input.value.trim();
        redeem.onclick = input.value.trim() ? () => dispatch(["onbRedeem"]) : null;
      }
    }
    if (ui.modal?.id === "localLabel") {
      const footer = app.querySelector(".dialog [data-local-label-footer]");
      const updated = V.overlay(state, ui)?.children.find(node => node.localLabelFooter);
      if (footer && updated) footer.replaceWith(block(updated));
    }
    if (ui.modal?.id === "packaged") {
      const footer = app.querySelector(".dialog [data-packaged-review-footer]");
      const updated = V.overlay(state, ui)?.children.find(node => node.type === "packagedReviewFooter");
      if (footer && updated) {
        const reason = footer.querySelector("#packaged-review-reason");
        const review = footer.querySelector('button[aria-label="Review nutrition"]');
        reason.textContent = updated.reason;
        reason.hidden = !updated.reason;
        review.disabled = Boolean(updated.reason);
        if (updated.reason) review.setAttribute("aria-describedby", reason.id);
        else review.removeAttribute("aria-describedby");
      }
    }
    if (["editDrink", "rename", "barcode"].includes(ui.modal?.id)) {
      const footer = app.querySelector(".dialog [data-drink-proposal-footer]");
      const updated = V.overlay(state, ui)?.children.find(node => node.type === "drinkProposalFooter");
      if (footer && updated) {
        const reason = footer.querySelector("#drink-proposal-reason");
        const apply = footer.querySelector("button[data-footer-primary]");
        reason.textContent = updated.reason;
        reason.hidden = !updated.reason;
        if (apply) {
          apply.disabled = Boolean(updated.reason);
          if (updated.reason) apply.setAttribute("aria-describedby", reason.id);
          else apply.removeAttribute("aria-describedby");
        }
        for (const field of app.querySelectorAll(".dialog input")) {
          if (field.name === updated.field) field.setAttribute("aria-invalid", "true");
          else field.removeAttribute("aria-invalid");
        }
      }
    }
    if (!ui.modal && ui.page === "profile") refreshProfileSave();
    if (!ui.modal && ui.page === "ai" && d.key === "apiKey") refreshKeySave();
  });
  if (d.input === "select") {
    const chevron = labelIcon("next");
    chevron.classList.add("select-field-chevron");
    label.append(add(el("span", "select-field-control"), [input, chevron]));
  } else if (d.suffix) {
    label.append(add(el("span","field-unit-control"),[input,el("span","field-unit",d.suffix)]));
  } else {
    label.append(input);
  }
  if (d.outlined) label.append(caption);
  return d.trailing ? add(el("div", "field-with-action"), [label, block(d.trailing)]) : label;
}
function chatOptions(button, id) {
  if (!button.isConnected || ui.modal?.id !== "menu") return;
  dispatch(["openChatOptions", { id }]);
}
function chatHistoryItem(d) {
  const badge = add(el("span", "history-badge" + (d.dayOfMonth ? " calendar-badge" : "")), [
    labelIcon(d.dayOfMonth ? "calendar" : "chat"), d.dayOfMonth && el("span", "calendar-day", d.dayOfMonth)
  ]);
  badge.setAttribute("aria-hidden", "true");
  const button = act("link-row history-link", d.label + ", " + d.detail, d.action, [
    badge,
    add(el("span", "copy"), [el("strong", "", d.label), el("small", "", d.detail)])
  ]);
  if (d.selected) button.setAttribute("aria-current", "true");
  let start;
  let timer;
  const cancelPress = () => { clearTimeout(timer); start = null; };
  button.addEventListener("pointerdown", event => {
    if (d.fixed || !event.isPrimary || !["touch", "pen"].includes(event.pointerType)) return;
    start = { x: event.clientX, y: event.clientY };
    timer = setTimeout(() => {
      if (!button.isConnected) return;
      suppressChatClick = true;
      chatOptions(button, d.id);
    }, 500);
  });
  button.addEventListener("pointermove", event => {
    if (start && Math.hypot(event.clientX - start.x, event.clientY - start.y) > 10) cancelPress();
  });
  for (const event of ["pointerup", "pointercancel"]) button.addEventListener(event, cancelPress);
  button.addEventListener("contextmenu", event => {
    event.preventDefault();
    if (d.fixed) return;
    if (start) suppressChatClick = true;
    cancelPress();
    chatOptions(button, d.id);
  });
  button.addEventListener("keydown", event => {
    if (d.fixed || event.key !== "ContextMenu" && !(event.shiftKey && event.key === "F10")) return;
    event.preventDefault();
    chatOptions(button, d.id);
  });
  const more = !d.fixed && act("icon-button chat-more", "Options for " + d.label, () => chatOptions(more, d.id), [labelIcon("more")]);
  if (more) more.setAttribute("aria-haspopup", "dialog");
  const row = add(el("div", "chat-history-item" + (d.selected ? " is-current" : "")), [button, more]);
  row.dataset.chatId = d.id;
  return row;
}
function block(d) {
  const children = () => d.children.map(block);
  switch (d.type) {
    case "status": {
      const status = add(el("p", "t bodyMedium status " + (d.state === "failed" ? "warning" : "muted")),
        [labelIcon("status-" + d.state), el("span", "", d.text)]);
      if (d.state === "running") {
        status.classList.add("is-busy");
        status.setAttribute("role", "status");
      }
      else if (d.live) status.setAttribute("aria-live", "polite");
      return status;
    }
    case "captureChecklist": {
      const list = el("ul", "capture-checklist");
      let order = 0;
      for (const row of d.rows) {
        const isNew = row.state === "found" && d.before?.some(old => old.row === row.row && old.state !== "found");
        const item = add(el("li", "is-" + row.state + (isNew ? " is-new" : "")), [
          labelIcon("status-" + { found: "done", looking: "running", missing: "waiting" }[row.state]), el("span", "t bodySmall", row.label)]);
        if (isNew) item.style.setProperty("--order", order++);
        item.setAttribute("aria-label", row.label + ", " + row.state);
        list.append(item);
      }
      const news = d.before ? V.captureNews(d.before, d.rows) : "";
      if (!news) return list;
      const live = el("p", "sr-only", news);
      live.setAttribute("aria-live", "polite");
      return add(el("div"), [list, live]);
    }
    case "termsReason": {
      const line = block({ type: "status", text: d.text || "Tick the box to continue.", state: d.state, live: Boolean(d.text) });
      if (!d.text) { line.style.visibility = "hidden"; line.setAttribute("aria-hidden", "true"); }
      return line;
    }
    case "loadingBlocks": {
      const box = el("div", "loading-blocks");
      box.setAttribute("role", "status"); box.setAttribute("aria-label", "Loading " + d.page);
      return add(box, d.heights.map(height => { const row = el("span"); row.style.height = height + "px"; return row; }));
    }
    case "mealTile": return add(el("span", "icon-tile"), [labelIcon(d.name)]);
    case "mealThumb": return mealThumb(d.src, d.size);
    case "emptyState": return add(el("div", "empty-state"), [emptyDrawing(d.kind, d.size || 96), el("p", "t label muted", d.text)]);
    case "tableHeading": return add(el("div", "row table-heading"), [
      add(el("span", "icon-tile"), [labelIcon(d.name)]),
      el("strong", "titleSmall", d.label), el("span", "label muted", d.count === 1 ? "1 item" : d.count + " items")
    ]);
    case "doneLine": return add(el("p", "done-line label muted"), [labelIcon("status-done"), el("span", "", d.text)]);
    case "finishedSteps": {
      const counts = new Map();
      for (const label of d.steps) counts.set(label, (counts.get(label) || 0) + 1);
      const summary = [...counts].map(([label, count]) => label + (count > 1 ? " ×" + count : "")).join(", ");
      return add(el("details", "finished-steps"), [
        add(el("summary", "label muted"), [labelIcon("status-done"), el("span", "", summary)]),
        d.steps.map(label => add(el("p", "status t label muted"), [labelIcon("status-done"), label]))
      ]);
    }
    case "chatMessage": {
      const message = add(el("div", "chat-message"), children());
      message.dataset.message = d.index;
      // LK-66/67: a message that arrives while the chat is open enters once; older ones never replay.
      const entering = V.turnEntering(turnsSeen, ui.page + ":" + state.dayChat, d.index);
      if (entering) message.classList.add(d.role === "user" ? "is-sent" : "is-replied");
      return message;
    }
    case "logEntry": {
      const content = act("log-entry-content col", "Edit " + d.name, d.disabled ? null : d.edit, children());
      if (!d.disabled) {
        let start;
        let timer;
        const stop = () => { clearTimeout(timer); start = null; };
        content.addEventListener("pointerdown", event => {
          if (!event.isPrimary || event.button !== 0) return;
          start = { x: event.clientX, y: event.clientY };
          timer = setTimeout(() => { suppressChatClick = true; dispatch(d.menu); }, 500);
        });
        content.addEventListener("pointermove", event => {
          if (start && Math.hypot(event.clientX - start.x, event.clientY - start.y) > 10) stop();
        });
        for (const event of ["pointerup", "pointercancel", "pointerleave"]) content.addEventListener(event, stop);
        content.addEventListener("contextmenu", event => { event.preventDefault(); stop(); dispatch(d.menu); });
      }
      // LK-60: the user's own meal photo, or the lettered tile, so every name starts on one edge.
      return enterRow(add(el("div", "log-entry"), [mealThumb(d.photo, 40) || foodTile(d.name), content,d.insight&&block(d.insight),
        act("icon-button", "Options for " + d.name, d.disabled ? null : d.menu, [labelIcon("more")])]), d.rowId);
    }
    case "strip": return add(el("div", "photo-strip row"), children());
    case "choiceOption": {
      const item = act("choice-option" + (d.selected ? " selected" : ""), d.label, d.action,
        [el("span", "choice-mark " + (d.multi ? "check" : "radio")), d.label]);
      item.setAttribute("role", d.multi ? "checkbox" : "radio");
      item.setAttribute("aria-checked", String(d.selected));
      return item;
    }
    case "inlineIcon": return filledGlyph(labelIcon(d.name), d.name, d.key);
    case "celebration": {
      // LK-63, LK-80: twelve dots move out and fade (600ms), once per device, never with reduced motion.
      const burst = el("span", "celebration");
      burst.setAttribute("aria-hidden", "true");
      if (!V.claimMoment(localStorage, d.moment) || Motion.reduced()) return burst;
      V.celebrationDots().forEach(([x, y], i) => {
        const dot = el("i", "tone-" + (i % 3));
        dot.style.setProperty("--x", (x * 48).toFixed(1) + "px");
        dot.style.setProperty("--y", (y * 48).toFixed(1) + "px");
        burst.append(dot);
      });
      return burst;
    }
    case "dashboardAmount": return add(el("div", "dashboard-amount"), [d.value, el("small", "", d.unit)]);
    case "structured": {
      const node = d.action ? add(act(d.className, d.ariaLabel, d.action, []), children()) : add(el("div", d.className), children());
      if (d.ariaLabel && !d.action) { node.setAttribute("role", d.atomic ? "img" : "group"); node.setAttribute("aria-label", d.ariaLabel); }
      if (d.localLabelFooter) {
        node.dataset.localLabelFooter = "";
        if (d.localLabelReason) {
          const reason = node.querySelector("p");
          const review = node.querySelector('button[aria-label="Review nutrition"]');
          if (reason && review) {
            reason.id = "local-label-review-reason";
            review.setAttribute("aria-describedby", reason.id);
          }
        }
      }
      return node;
    }
    case "reviewSaveFooter": {
      const reason = el("p", "t bodyMedium muted", d.reason);
      reason.id = "review-save-reason";
      reason.hidden = !d.reason;
      reason.setAttribute("role", "status");
      const save = act("button primary block", d.pending ? "Saving…" : "Save", d.reason ? null : ["saveReview", d.source, d.message]);
      if (d.reason) save.setAttribute("aria-describedby", reason.id);
      return add(el("div", "col"), [reason, save, act("button text", "Back", d.pending ? null : ["close"])]);
    }
    case "chosenSave": {
      // CF-20, CF-24: the card's own Save, with the reason it cannot save in words.
      const text = d.saving ? "" : d.error || d.issue;
      const reason = el("p", "t bodyMedium danger", text);
      reason.id = "chosen-save-reason-" + d.message;
      reason.hidden = !text;
      reason.setAttribute("role", "status");
      const save = act("button primary", d.saving ? "Saving…" : d.error ? "Retry" : "Save", ["saveChosen", d.message]);
      save.disabled = Boolean(d.saving || d.busy || d.issue);
      if (text) save.setAttribute("aria-describedby", reason.id);
      return add(el("div", "col chosen-save"), [reason, add(el("div", "row proposal-actions"), [save,
        act("button text", "Discard", d.saving || d.busy ? null : d.discard)])]);
    }
    case "entryEditFooter": {
      const reason = el("p", "t bodyMedium muted", d.reason);
      reason.id = "entry-edit-reason";
      reason.hidden = !d.reason;
      reason.setAttribute("aria-live", "polite");
      const apply = act("button primary", d.label, ["applyItem"]);
      apply.disabled = Boolean(d.reason);
      if (d.reason) apply.setAttribute("aria-describedby", reason.id);
      const footer = add(el("div", "col"), [reason, add(el("div", "row end"), [act("button text", "Cancel", ["close"]), apply])]);
      footer.dataset.entryEditFooter = "";
      return footer;
    }
    case "drinkProposalFooter": {
      const reason = el("p", "t bodyMedium muted", d.reason);
      reason.id = "drink-proposal-reason";
      reason.hidden = !d.reason;
      reason.setAttribute("role", "status");
      const apply = act("button primary", d.label, d.action || ["applyDrinkProposal", "apply"]);
      apply.dataset.footerPrimary = "";
      apply.disabled = Boolean(d.reason);
      if (d.reason) apply.setAttribute("aria-describedby", reason.id);
      const cancel = act("button text", "Cancel", d.busy ? null : ["close"]);
      const footer = add(el("div", "col"), [reason, add(el("div", "row end"), [cancel, apply])]);
      footer.dataset.drinkProposalFooter = "";
      return footer;
    }
    case "packagedReviewFooter": {
      const reason = el("p", "t bodyMedium muted", d.reason);
      reason.id = "packaged-review-reason";
      reason.hidden = !d.reason;
      const review = act("button primary", "Review nutrition", ["reviewPackaged"]);
      review.disabled = Boolean(d.reason);
      if (d.reason) review.setAttribute("aria-describedby", reason.id);
      const cancel = act("button text", "Cancel", ["close"]);
      const footer = add(el("div", "col"), [reason, add(el("div", "row end"), [cancel, review])]);
      footer.dataset.packagedReviewFooter = "";
      return footer;
    }
    case "logPortionComparison": {
      const comparison = add(el("div", "col"), children());
      comparison.dataset.logPortionComparison = "";
      return comparison;
    }
    case "dashcard": return add(el("section", "card dashboard-card"), [
      add(el("div", "card-title"), [
        d.name && add(el("span", "row-glyph"), [labelIcon(d.name)]), el("h2", "t title", d.title), d.action && block(d.action)
      ]), children()
    ]);
    case "drinkCard": {
      // DH-40..43: row 1 name and time, row 2 volume, source and actions, an optional foot.
      const card = el("section", "drink-card");
      const title = add(el("div", "drink-card-title"), [labelIcon("drink"), el("h2", "t title", d.title),
        d.synced && labelIcon("status-done"), el("span", "t label muted drink-time", d.time)]);
      title.setAttribute("role", "group");
      title.setAttribute("aria-label", d.description);
      for (const part of title.children) if (part.nodeName !== "svg") part.removeAttribute("aria-label");
      const actions = d.external ? null : add(el("div", "drink-card-actions"), [block(d.edit), block(d.remove)]);
      const volume = add(el("div", "drink-card-volume", ""), [el("span", "t title drink-amount", d.amount + " mL"),
        d.source && el("span", "t label muted", d.source)]);
      volume.setAttribute("aria-hidden", "true");
      const chips = (d.chips || []).map(label => {
        const chip = el("span", "drink-chip t label muted"); chip.setAttribute("aria-hidden", "true");
        if (label === "Food log") chip.append(labelIcon("link"));
        chip.append(el("span", "", label)); return chip;
      });
      const status = d.status && add(el("p", "t label status " + (d.status.state === "failed" ? "warning" : "muted")),
        [labelIcon("status-" + d.status.state), el("span", "", d.status.text)]);
      if (status) status.setAttribute("aria-hidden", "true");
      const foot = (chips.length || status || d.retryAction) && add(el("div", "drink-card-foot"), [...chips, status, d.retryAction && block(d.retryAction)]);
      return add(card, [title, add(el("div", "drink-card-body"), [volume, actions]), foot]);
    }
    case "infoNote": { const glyph=labelIcon("info");glyph.setAttribute("aria-hidden","true");const note=add(el("div","settings-info-note"),[glyph,el("p","t label muted",d.text)]);if(d.care){note.dataset.lowGoal="";note.hidden=!d.text;}return note; }
    case "officialLink": { const a=el("a","official-link",d.label);a.href=d.url;a.target="_blank";a.rel="noopener noreferrer";return a; }
    case "text": { const text = el("p", "t " + d.style + " " + d.tone, d.text); if (d.hidden) text.hidden = true; return text; }
    case "col": return add(el("div", "col"), children());
    case "row": return add(el("div", "row " + d.mode), children());
    case "card": return add(el("div", "card" + (d.className ? " " + d.className : "")), children());
    case "section": return add(el("section", "section"), [
      d.title && add(el("h2", "t title row nowrap"), [d.glyph && labelIcon(d.glyph), el("span", "", d.title)]), children()
    ]);
    case "center": return add(el("div", "centered"), children());
    case "rule": return el("div", "divider rule");
    case "backupProgress": {
      const control = el("div", "backup-progress");
      control.setAttribute("role", "progressbar");
      control.setAttribute("aria-label", d.label);
      if (d.percent != null) {
        control.setAttribute("aria-valuenow", d.percent);
        const fill = el("div", "backup-progress-fill");
        fill.style.width = d.percent + "%";
        control.append(fill);
      }
      return add(control, [add(el("div", "backup-progress-label status is-busy"), [labelIcon("status-running"), d.label + (d.percent == null ? "" : " " + d.percent + "%")])]);
    }
    case "choiceSend": {
      const send = act("button primary", "Send", d.action);
      const reason = el("p", "t label muted", d.reason);
      reason.id = d.reasonId;
      reason.hidden = !d.reason;
      if (d.reason) send.setAttribute("aria-describedby", reason.id);
      return add(el("div", "col"), [reason, send]);
    }
    case "cameraCaptureButton": {
      const control = act("button primary block", d.label, d.action);
      if (!d.enabled && d.reason) control.setAttribute("aria-description", d.reason);
      if (d.label === "Taking photo…") control.setAttribute("aria-busy", "true");
      return control;
    }
    case "button": {
      const button = act("button " + d.variant + (d.block ? " block" : "") + (d.className ? " " + d.className : ""), d.label, d.action,
        [d.name && labelIcon(d.name), d.label]);
      if (d.disabledReason && !d.action) button.setAttribute("aria-description", d.disabledReason);
      if (d.accessibleLabel) button.setAttribute("aria-label", d.accessibleLabel);
      if (d.disabled) button.disabled = true;
      if (typeof d.expanded === "boolean") { button.setAttribute("aria-expanded",String(d.expanded)); const chevron=labelIcon("next");chevron.classList.add("disclosure-chevron");button.append(chevron); }
      return button;
    }
    case "authArtwork": {
      const ns="http://www.w3.org/2000/svg",svg=document.createElementNS(ns,"svg");
      svg.setAttribute("viewBox","0 0 420 320");svg.setAttribute("aria-hidden","true");svg.setAttribute("focusable","false");
      svg.classList.add("thali-art");if(d.still)svg.classList.add("still");
      const shape=(tag,attrs,parent=svg)=>{const n=document.createElementNS(ns,tag);for(const [k,v] of Object.entries(attrs))n.setAttribute(k,String(v));parent.append(n);return n;};
      shape("circle",{cx:210,cy:170,r:142,class:"thali-halo thali-motion"});
      shape("circle",{cx:210,cy:170,r:135,class:"thali-plate"});shape("circle",{cx:210,cy:170,r:121,class:"thali-rim"});
      for(const [i,[x,y,r]] of [[145,111,44],[264,109,44],[265,223,42]].entries()){
        const bowl=shape("g",{class:"thali-drift thali-motion thali-drift-"+i});
        shape("circle",{cx:x,cy:y,r,class:"thali-bowl"},bowl);shape("circle",{cx:x,cy:y,r:r-7,class:"thali-food"},bowl);
        for(const [dx,dy] of [[-13,-7],[12,9],[0,16],[-8,5]])shape("circle",{cx:x+dx,cy:y+dy,r:4,class:"thali-garnish"},bowl);
      }
      shape("ellipse",{cx:147,cy:220,rx:53,ry:37,transform:"rotate(-18 147 220)",class:"thali-roti"});shape("ellipse",{cx:144,cy:210,rx:48,ry:31,transform:"rotate(12 144 210)",class:"thali-roti"});
      for(const [x,y] of [[129,206],[151,220],[159,197],[120,218]])shape("circle",{cx:x,cy:y,r:3,class:"thali-garnish"});
      for(const [i,d] of ["M131 54 Q118 43 131 31 Q143 19 131 8","M157 53 Q144 40 157 28 Q168 16 157 5","M251 53 Q239 41 251 29 Q263 17 251 5"].entries())
        shape("path",{d,class:"thali-steam thali-motion thali-steam-"+i});
      return add(el("div","auth-art"),[svg]);
    }
    case "stepper": {
      const list=el("ol","onb-stepper");list.setAttribute("aria-label",d.announce);
      for(const step of d.steps){
        const item=el("li","onb-step is-"+step.state);
        if(step.state==="current")item.setAttribute("aria-current","step");
        const dot=el("span","onb-dot");
        if(step.state==="done")dot.append(labelIcon("check"));
        else if(step.state==="skipped")dot.append(el("span","onb-dash"));
        else dot.append(el("span","onb-num",String(step.number)));
        const sr=el("span","sr-only",step.label+", "+(step.state==="skipped"?"skipped":step.state==="done"?"done":step.state==="current"?"current":"not started"));
        add(item,[dot,sr]);list.append(item);
      }
      // No visible "Step N of 6" text: the numbered marks already show it. TalkBack gets it from the list label.
      return add(el("div","onb-progress"),[list]);
    }
    case "termsReader": {
      const box=el("div","terms-reader");box.tabIndex=0;box.setAttribute("role","region");box.setAttribute("aria-label","Terms of Service, scroll to the end");
      for(const [h,body] of TERMS_SAMPLE)add(box,[el("h3","",h),el("p","t bodyMedium",body)]);
      const end=el("p","label muted terms-end",d.read?"End of the Terms":"Scroll to the end to continue");end.setAttribute("aria-live","polite");box.append(end);
      const check=()=>{if(!d.read&&box.scrollTop+box.clientHeight>=box.scrollHeight-4)dispatch(["onbTermsRead"]);};
      box.addEventListener("scroll",()=>{ui.onbReaderScroll=box.scrollTop;check();});
      requestAnimationFrame(()=>{if(ui.onbReaderScroll)box.scrollTop=ui.onbReaderScroll;check();});
      return box;
    }
    case "onbRow": {
      const content=[add(el("span","row-glyph"),[labelIcon(d.icon)]),
        add(el("span","copy"),[el("strong","",d.title),el("small","",d.reason)]),
        el("span","onb-state is-"+d.status,d.label)];
      const row=d.action?act("onb-row",d.title+", "+d.label,d.action,content):add(el("div","onb-row"),content);
      return row;
    }
    case "termsCheckbox": {
      const label=el("label","terms-check");const input=el("input");input.type="checkbox";input.checked=d.checked;input.disabled=d.disabled;
      input.addEventListener("change",()=>dispatch([d.action||"togglePreviewTerms",input.checked]));
      return add(label,[input,el("span","",d.label||"I am 18 or older and I agree to the Terms of Service and Privacy Policy")]);
    }
    case "voucherTermsConsent": {
      const label=el("label","terms-check");const input=el("input");input.type="checkbox";input.checked=d.checked;input.disabled=d.disabled;
      input.addEventListener("change",()=>dispatch(["toggleVoucherTerms",input.checked]));
      return add(label,[input,el("span","","I agree to the updated Terms of Service")]);
    }
    case "google": return act("button primary block", d.busy ? "Signing in…" : "Continue with Google", d.busy ? null : d.action);
    case "chip": {
      const chip = act("chip" + (d.selected ? " selected" : ""), d.label, d.action,
        // UC-16: a selected chip shows a check mark as well as the tint.
        d.selected && d.check !== false ? [labelIcon("check"), el("span", "", d.label)] : [d.name && labelIcon(d.name), d.label]);
      if (d.accessibleLabel) chip.setAttribute("aria-label", d.accessibleLabel);
      chip.setAttribute("aria-pressed", Boolean(d.selected));
      return chip;
    }
    case "planItem": return add(act("plan-item-button", d.name, d.action, []), children());
    case "planTab": {
      // MP-74: equal-width meal tabs with a second line for calories or state.
      const detail = el("span", "plan-tab-detail" + (d.state === "logged" || d.state === "pending" ? " done" : ""));
      add(detail, d.state === "logged" ? [labelIcon("check"), el("span", "", d.detail)] : [d.detail]);
      const tab = act("plan-tab" + (d.selected ? " selected" : ""), d.name, d.action, [el("span", "plan-tab-label", d.label), detail]);
      tab.setAttribute("aria-pressed", Boolean(d.selected));
      return tab;
    }
    case "tabBar": {
      const nav = el("nav", "tab-bar");
      nav.setAttribute("aria-label", "Main");
      for (const item of d.items) {
        const tab = act("tab-item" + (item.active ? " active" : ""), item.label, item.action, [labelIcon(item.name), el("span", "", item.label)]);
        if (item.active) tab.setAttribute("aria-current", "page");
        nav.append(tab);
      }
      return nav;
    }
    case "segmented": {
      const group = el("div", "segmented" + (d.className ? " " + d.className : ""));
      group.setAttribute("role", "group");
      group.setAttribute("aria-label", d.label || "Food");
      for (const item of d.items) {
        const option = act("", item.label, item.action, [item.label]);
        option.setAttribute("aria-pressed", String(!!item.active));
        group.append(option);
      }
      return group;
    }
    case "icon": {
      const button = act("icon-button " + (d.tone || ""), d.label, d.action, [labelIcon(d.name)]);
      if (d.tooltip) bindIconTooltip(button, d.label);
      return button;
    }
    case "creditsRing": {
      // NV-12: a 28px ring in a 48px target; the label and tooltip carry the state, not colour.
      const ns = "http://www.w3.org/2000/svg", svg = document.createElementNS(ns, "svg");
      svg.setAttribute("class", "credits-ring-svg"); svg.setAttribute("viewBox", "0 0 28 28"); svg.setAttribute("aria-hidden", "true");
      const circle = cls => { const c = document.createElementNS(ns, "circle");
        for (const [k, v] of Object.entries({ cx: 14, cy: 14, r: 12.5, pathLength: 100, class: cls })) c.setAttribute(k, String(v));
        svg.append(c); return c; };
      circle("credits-ring-track");
      const arc = d.percent > 0 ? circle("credits-ring-arc") : null;
      arc?.setAttribute("stroke-dasharray", d.percent + " 100");
      // LK-80: when credits are added the ring sweeps up from the old share and the figure counts up (600ms).
      const from = ringShown; ringShown = d.percent;
      const sweeps = V.creditsSweeps(from, d.percent, !Motion.reduced());
      const button = act("icon-button credits-ring " + d.state, d.label, d.action,
        [svg, d.percent != null && el("span", "credits-ring-value", String(d.percent)),
          // HA-48: a waiting voucher adds a small accent dot; the label says it too.
          d.waiting && el("span", "credits-ring-dot")]);
      if (sweeps) {
        arc?.animate([{ strokeDasharray: from + " 100" }, { strokeDasharray: d.percent + " 100" }], { duration: Motion.ms.credits, easing: Motion.ease.standard });
        const value = button.querySelector(".credits-ring-value"), start = performance.now();
        const step = now => {
          const t = Math.min(1, (now - start) / Motion.ms.credits);
          if (value) value.textContent = String(Math.round(from + (d.percent - from) * t));
          if (t < 1) requestAnimationFrame(step);
        };
        requestAnimationFrame(step);
      }
      bindIconTooltip(button, d.label);
      return button;
    }
    case "drawerBrand": return add(el("div", "drawer-brand"), [
      block({ type: "mark", filled: true }), el("h2", "", "Ahaarly")
    ]);
    case "drawerAction": return act("drawer-action" + (d.destination ? " drawer-destination" : ""), d.label, d.action, [
      add(el("span", "drawer-leading"), [labelIcon(d.name)]), el("span", "drawer-action-label", d.label),
      d.destination && labelIcon("next")
    ]);
    case "chatSearch": {
      if (!d.active) {
        const activate = act("chat-search-activate", "Search chats", () => {
          ui.modal.draft.searchActive = true;
          draw();
          activeDialog()?.querySelector('input[name="query"]')?.focus();
        }, [add(el("span", "drawer-leading"), [labelIcon("search")]), el("span", "search-query" + (d.value ? " has-query" : ""), d.value || "Search chats")]);
        const clear = act("icon-button", "Clear search", () => {
          ui.modal.draft.query = "";
          draw();
          activeDialog()?.querySelector(".chat-search-activate")?.focus();
        }, [labelIcon("close")]);
        clear.hidden = !d.value;
        return add(el("div", "chat-search"), [activate, clear]);
      }
      const input = el("input");
      input.type = "search";
      input.name = "query";
      input.value = d.value;
      input.placeholder = "Search chats";
      input.setAttribute("aria-label", "Search chats");
      const clear = act("icon-button", "Clear search", () => {
        input.value = "";
        input.focus();
        updateQuery();
      }, [labelIcon("close")]);
      clear.hidden = !input.value;
      function updateQuery() {
        ui.modal.draft.query = input.value;
        clear.hidden = !input.value;
        refreshFilter("query");
      }
      input.addEventListener("input", updateQuery);
      return add(el("div", "chat-search"), [add(el("label"), [add(el("span", "drawer-leading"), [labelIcon("search")]), input]), clear]);
    }
    case "history": return chatHistoryItem(d);
    case "profileLink": return act("link-row", "Open Profile", d.action, [block({ type: "avatar", name: d.name, photo: d.photo }), el("span", "profile-name", d.label)]);
    case "packRow": {
      // BL-12 / BL-23: the whole pack row is one button; its outcome shows in the row (BL-18), announced politely.
      const button = act("pack-row-button", d.label, d.action, [
        add(el("span", "copy"), [el("strong", "", d.title), el("small", "", d.validity)]),
        d.busy ? labelIcon("status-running") : el("span", "pack-price", d.price)
      ]);
      button.setAttribute("aria-label", d.label);
      button.dataset.packRow = d.productId;
      if (d.disabledReason && !d.action) button.setAttribute("aria-description", d.disabledReason);
      if (d.busy) button.setAttribute("aria-busy", "true");
      const status = d.status && add(el("div", "col pack-row-status"), [
        d.status.text && block({ type: "status", text: d.status.text, state: d.status.state, live: true, children: [] }),
        d.status.action && act("button secondary block", d.status.actionLabel, d.status.action)
      ]);
      return add(el("div", "pack-row"), [button, status]);
    }
    case "link": {
      const button = act("link-row" + (d.sheet ? " sheet-action" : "") + (d.danger ? " danger" : ""), d.label, d.action, [
        d.name && labelIcon(d.name),
        add(el("span", "copy"), [el("strong", "", d.label), d.detail && el("small", "", d.detail)]),
        d.trailing && el("span", "trailing", d.trailing), !d.sheet && labelIcon("next")
      ]);
      if (d.disabledReason && !d.action) button.setAttribute("aria-description", d.disabledReason);
      return button;
    }
    case "switch": {
      const detail = d.detail && el("small", d.warning ? "warning" : "", d.detail);
      if (detail && (d.pending || d.warning)) detail.setAttribute("aria-live", "polite");
      const button = act("switch-row", d.label, d.action, [add(el("span", "copy"), [el("strong", "", d.label), detail]), el("span", "switch" + (d.checked ? " on" : ""))]);
      button.setAttribute("role", "switch");
      button.setAttribute("aria-checked", Boolean(d.checked));
      if (d.pending) { button.disabled = true; button.setAttribute("aria-busy", "true"); }
      if (d.accessibleLabel) button.setAttribute("aria-label", d.accessibleLabel);
      // DH-36: a row whose text opens the volume keeps the switch as its own target.
      if (d.edit) {
        button.className = "switch-only";
        button.setAttribute("aria-label", d.accessibleLabel || d.label);
        button.querySelector(".copy").remove();
        return add(el("div", "switch-row"), [act("look copy", d.edit.label, d.edit.action, [el("span", "label muted", d.label)]), button]);
      }
      return button;
    }
    case "profileSave": {
      const reason = el("p", "t bodyMedium muted", d.pending ? "Saving your profile…" : d.reason || d.error);
      reason.id = "profile-save-reason";
      reason.hidden = !reason.textContent;
      reason.setAttribute("aria-live","polite");
      const save = act("button primary block", d.pending ? "Saving…" : "Save changes", ["saveProfile"]);
      save.disabled = d.busy || !d.changed || Boolean(d.reason);
      if (!reason.hidden) save.setAttribute("aria-describedby", reason.id);
      const footer = add(el("div", "col"), [reason, save]);
      footer.dataset.profileSave = "";
      return footer;
    }
    case "foodEditorSave": {
      const reason = el("p", "t bodyMedium muted", d.reason);
      reason.id = "food-editor-save-reason";
      reason.hidden = !d.reason;
      const save = act("button primary", "Save", ["saveFood"]);
      save.disabled = Boolean(d.reason);
      if (d.reason) save.setAttribute("aria-describedby", reason.id);
      const footer = add(el("div", "col"), [reason,
        add(el("div", "row end"), [act("button text", "Cancel", ["close"]), save])]);
      footer.dataset.foodEditorSave = "";
      return footer;
    }
    case "field": return fieldControl(d);
    case "allergenLine": {
      // AW-17: an icon and words, never colour alone.
      const line = add(el("p", "t bodyMedium allergen-line " + (d.warning ? "warning" : "muted")),
        [labelIcon(d.warning ? "status-failed" : "info"), el("span", "", d.text)]);
      line.setAttribute("aria-label", d.spoken);
      line.setAttribute("role", d.live ? "status" : "note");
      return line;
    }
    case "calorieLine": {
      // CG-14: one focusable item per breakdown line; the label speaks the sign as minus or plus.
      const line = add(el("div", "calorie-line"), [
        add(el("div", "calorie-line-main"), [el("span", "t bodyMedium", d.label), el("strong", "t bodyMedium calorie-line-amount", d.amount)]),
        (d.sub || []).map(text => el("p", "t label muted", text))]);
      line.tabIndex = 0;
      line.setAttribute("role", "group");
      line.setAttribute("aria-label", d.spoken);
      return line;
    }
    case "filter": { const list = add(el("div", "col"), children()); list.dataset.filter = d.key; return list; }
    case "mark": return add(el("span", "mark" + (d.filled ? " mark-filled" : "")), [labelIcon("bowl")]);
    case "avatar": {
      const classes = "avatar" + (d.large ? " large-avatar" : "");
      // LK-78: a newly chosen photo fades and scales in from 0.9 over the initials.
      const arriving = d.large && d.photo && avatarDrawn !== undefined && avatarDrawn !== d.photo;
      if (d.large) avatarDrawn = d.photo || "";
      if (d.photo) {
        const image = el("img", classes); image.src = d.photo; image.alt = "Profile photo";
        if (!arriving) return image;
        image.classList.add("is-arriving");
        return add(el("span", "avatar-arrival"), [el("span", classes, V.initials(d.name) || ""), image]);
      }
      return el("span", classes, V.initials(d.name) || "•");
    }
    case "account": return add(el("div", "account-card"), [
      add(el("span", "avatar"), [labelIcon("person")]),
      add(el("div", "account-identity"), [el("strong", "", d.name), el("small", "muted", d.email)]),
      children()
    ]);
    case "version": return add(el("div", "version-row"), [
      add(el("span", "copy"), [el("strong", "", d.label), el("small", d.warning ? "warning" : "muted", d.status)]),
      act("icon-button", "Check for updates", d.action, [labelIcon("refresh")])
    ]);
    case "message": {
      const line = d.change && changeLine(d.change, "Change to " + d.change);
      const message = d.action ? act(d.role + "-message", "", d.action, line ? [line, d.text && el("span", "", d.text)] : [d.text]) : el("p", "t " + d.role + "-message", d.text);
      if (d.action) message.addEventListener("contextmenu", event => { event.preventDefault(); dispatch(d.action); });
      return message;
    }
    case "photo": {
      const image = el("img", "sample-photo" + (d.thumb ? " thumb" : ""));
      image.alt = "Attached photo";
      image.src = d.src;
      if (!d.thumb && ui.zoom) image.style.transform = "scale(" + ui.zoom + ")";
      if (d.interactive) {
        image.addEventListener("dblclick", () => dispatch(["toggleZoom"]));
        let start;
        image.addEventListener("touchstart", event => { start = event.touches[0]?.clientX; }, { passive: true });
        image.addEventListener("touchend", event => {
          const distance = event.changedTouches[0]?.clientX - start;
          if (ui.zoom === 1 && Math.abs(distance) > 60 && ui.modal.data.photos?.length > 1) dispatch(["changePhoto", distance < 0 ? 1 : -1]);
        }, { passive: true });
      }
      return d.action ? act("look", "Open photo", d.action, [image]) : image;
    }
    // MF-23: the number opens Re-check catalog, Change barcode and Remove barcode.
    case "barcodeNumber": {
      const button = act("barcode-number", "Barcode " + d.code + ", options", d.action, [
        add(el("span", "row barcode-label"), [labelIcon("packaged-food"), el("span", "t label muted", "Barcode")]),
        el("span", "t barcode-value", d.code)
      ]);
      button.dataset.focusName = "barcode-number";
      return button;
    }
    case "foodHeading": return add(el("h1", "t food-title row nowrap"), [foodTile(d.label), el("span", "", d.label)]);
    case "insightPill": return add(el("span","insight-pill "+d.kind),[d.kind==="warning"?labelIcon("info"):d.kind==="positive"?labelIcon("check"):labelIcon("info"),el("span","",d.label)]);
    case "labelInsightAccess": { const n=add(el("div","insight-access"),children());n.dataset.insightAccess="";n.hidden=!!d.hidden;return n; }
    case "food": {
      const primary=act("saved-food", d.label, d.action, [
      foodTile(d.label),
      add(el("span", "saved-food-copy"), [el("strong", "title", d.label), d.detail && el("small", "", d.detail)]),
      add(el("span", "saved-food-amount"), [d.value && el("strong", "", d.value), d.portion && el("small", "", d.portion)])
      ]);
      if (!d.options) return enterRow(d.insight?add(el("div","saved-food-insight-row"),[primary,block(d.insight)]):primary, d.rowId);
      // UC-32: the three-dot button ends the row, and a long press opens the same sheet.
      primary.addEventListener("contextmenu", event => { event.preventDefault(); dispatch(d.options); });
      return enterRow(add(el("div","saved-food-insight-row"),[primary,d.insight&&block(d.insight),
        act("icon-button", "Options for " + d.label, d.options, [labelIcon("more")])]), d.rowId);
    }
    case "macroLegend": {
      const swatch = el("span", "macro-swatch");
      swatch.style.setProperty("--series", "var(--" + d.color + ")");
      return add(el("div", "macro-legend"), [
        swatch, el("span", "", d.label), d.value && el("strong", "", d.value), el("span", "muted", d.share + "%")
      ]);
    }
    case "nutrientLine": return add(el("div", "facts-nutrient" + (d.indented ? " indented" : "") + (d.separateValue ? " separate-value" : "")), [
      el("span", "nutrient-name", d.label), el("span", "", d.value)
    ]);
    case "cardMeal": {
      const button = act("card-meal", "Meal: " + d.meal + ". Change for all items", d.action, [
        labelIcon(V.mealIcon(d.meal)), el("span", "t bodyMedium", d.meal === "Several meals" ? d.meal : "Meal: " + d.meal), labelIcon("next")]);
      button.dataset.focusName = "card-meal";
      return button;
    }
    case "proposal": {
      const f = d.food, source = V.foodSourceIcon(f), more = V.moreNutrients(f), nutrients = [V.shownMacros(f), more && "+" + more + " more"].filter(Boolean).join(" \u00b7 ");
      const edit = act("look proposal-edit", "Edit " + f.name, d.action, [
        d.was && el("span", "label accent", "Edit"),
        add(el("div", "row between nowrap"), [
          add(el("span", "row nowrap"), [source && !((d.save || d.plain) && f.source === "my_food") && labelIcon(source), el("strong", "bodyMedium", f.name)]),
          el("strong", "bodyMedium proposal-kcal", V.number(f.kcal) + " kcal")]),
        // LK-113: the card's meal control already names the meal.
        add(el("p", "t label muted row nowrap"), [!d.hideMeal && labelIcon(V.mealIcon(f.meal)),
          el("span", "", [V.portion(f), !d.hideMeal && f.meal, f.note].filter(Boolean).join(" \u00b7 "))]),
        nutrients && el("p", "t label muted", nutrients),
        d.was && el("p", "t label muted", "Was: " + d.was),
        (f.low || d.unlikely) && el("span", "label warning badge", "Check this"),
        d.unlikely && el("p", "t label warning", d.unlikely),
        d.repeat && add(el("p", "t label muted row nowrap repeat-line"), [labelIcon("info"), el("span", "", d.repeat)])
      ]);
      // DX-20: every row keeps the bookmark's width, so the energy figures stay in one column.
      const mark = d.save && add(el("span", "proposal-save"), [
        d.save.saved ? (() => { const icon = labelIcon("saved-food-done"); icon.removeAttribute("aria-hidden"); icon.setAttribute("role", "img"); icon.setAttribute("aria-label", "In My Foods"); return icon; })()
          : !d.save.hidden && block({ type: "icon", name: "saved-food", label: "Save " + f.name + " to My Foods", action: d.save.action, tooltip: true })]);
      return withRow(add(el("div", "proposal-row"), [edit, mark]), d.row);
    }
    case "usageSwatch": { const swatch=el("span","usage-swatch");swatch.style.background="var(--"+d.color+")";swatch.setAttribute("aria-hidden","true");return add(el("div","usage-mix-row"),[swatch,el("span","usage-mix-label",d.label),el("span","usage-mix-value",d.value),el("span","usage-mix-share",d.share)]); }
    case "metrics": return add(el("div", "metrics"), d.items.map(([label, value, series]) => {
      const name = el("span", "label muted", label);
      if (series) { const dot = el("span", "macro-dot " + series); dot.setAttribute("aria-hidden", "true"); name.classList.add("dotted"); name.prepend(dot); }
      return add(el("div", "metric"), [name, el("strong", "", String(value))]);
    }));
    case "meter": {
      const total = d.values.length === 1 ? 100 : d.values.reduce((sum, [value]) => sum + value, 0);
      if (d.segmented) {
        const meter = el("div", "meter segmented-meter");
        if (d.decorative) meter.setAttribute("aria-hidden", "true");
        else {
          meter.setAttribute("role", "img");
          meter.setAttribute("aria-label", d.label);
        }
        return add(meter, d.values.map(([value, color]) => {
          const segment = el("span");
          segment.style.flexGrow = value;
          segment.style.setProperty("--series", "var(--" + color + ")");
          return segment;
        }));
      }
      const bar = add(el("div", "meter"), d.values.map(([value, color]) => { const segment = el("span"); segment.style.width = (total ? value / total * 100 : 0) + "%"; segment.style.setProperty("--series", "var(--" + color + ")"); return segment; }));
      if (d.fillKey) fillMeter(bar.firstElementChild, d.fillKey, total ? d.values[0][0] / total * 100 : 0);
      return bar;
    }
    case "bars": {
      const max = Math.max(1, ...d.items.map(item => item[2] || 0));
      return add(el("div", d.compact ? "bars usage-bars" : "bars"), d.items.map(([key, label, value, hint]) => {
        const bar = el("i");
        bar.style.height = (d.compact && !value ? 0 : Math.max(3, (value || 0) / max * (d.compact ? 140 : 92))) + "px";
        const button = act("", label + " · " + (hint || V.number(value)), [d.action, key], [bar, !d.compact && label]);
        button.setAttribute("aria-pressed", key === d.selected);
        return button;
      }));
    }
    case "facts": return add(el("section", "facts"), children());
    case "foodChanges": {
      const comparison = el("section", "food-changes");
      comparison.dataset.foodChanges = "";
      comparison.hidden = !d.changes.length;
      if (comparison.hidden) return comparison;
      return add(comparison, [
        el("h2", "t title", "Changes to saved food"),
        add(el("dl", "food-change-list"), d.changes.map(({ label, before, after }) => add(el("div", "food-change"), [
          el("dt", "", label),
          add(el("dd"), [
            before && [el("span", "food-change-sr", "Saved value: "), el("del", "", before)],
            before && after && el("span", "food-change-arrow", "→"),
            before && !after && el("span", "food-change-status", "Removed"),
            !before && after && el("span", "food-change-status", "Added"),
            after && [before && el("span", "food-change-sr", "Proposed value: "), el("strong", "", after)]
          ])
        ]))),
        d.checkServing && el("p", "t bodyMedium muted", "Check the nutrient amounts for the new serving size.")
      ]);
    }
    case "review": return reviewTable(d);
    case "composer": return composer(d);
    case "listening": { const mark = el("span", "listening"); mark.setAttribute("aria-hidden", "true"); mark.append(el("i"), el("i"), el("i")); return mark; }
    case "plannerComposer": return plannerComposer(d);
    case "viewfinder": {
      const frame = el("div", "viewfinder " + (d.photo ? "camera-viewfinder" : "barcode-viewfinder"));
      if (d.photo) {
        const photo = el("img");
        photo.src = d.photo;
        photo.alt = "Sample meal in the camera viewfinder";
        frame.append(photo);
      } else add(frame, [add(el("div", "barcode-guide"), [labelIcon("packaged-food")])]);
      return add(frame, [el("span", "viewfinder-label", d.photo ? "Sample camera" : "Sample scanner")]);
    }
    case "samplePhotoChoice": {
      const photo = el("img");
      photo.src = d.photo;
      photo.alt = "";
      return act("sample-photo-choice", "Use sample photo", d.action, [photo, el("span", "", "Use sample photo")]);
    }
    default: return el("div");
  }
}

function sourceLink(url) {
  const link = el("a", "official-link", url);
  link.href = url;
  link.target = "_blank";
  link.rel = "noopener noreferrer";
  return link;
}
function reviewTable(d) {
  const columns = V.nutrients.filter(([key]) => d.foods.some(food => food[key] != null));
  const header = add(el("tr"), ["Item / meal", ...columns.map(([, name, unit]) => name + " (" + unit + ")")].map(label => el("th", "", label)));
  const rows = d.foods.map((f, index) => add(el("tr"), [
    add(el("td"), [act("row nowrap", "Edit " + f.name, d.pending || d.fixed ? null : ["open", "editItem", { index, proposal: d.source === "chat", review: d.source !== "chat", message: d.message }],
      [V.foodSourceIcon(f) && labelIcon(V.foodSourceIcon(f)), f.name]),
      add(el("div", "muted row nowrap"), [labelIcon(V.mealIcon(f.meal)), el("span", "", f.meal)]),
      V.sourceBadge(f) && el("div", "t label muted", V.sourceBadge(f)),
      f.basis === "web" && f.sourceUrl && sourceLink(f.sourceUrl)]),
    columns.map(([key, label, , max]) => {
      const after = f[key] == null ? "—" : V.number(f[key]);
      const invalid = V.reviewNutrientInvalid(f,key,max);
      const cell = el("td", invalid ? "warning" : "", f.before && f.before[key] !== f[key] ? (f.before[key] == null ? "—" : V.number(f.before[key])) + " → " + after : after);
      if (invalid) cell.setAttribute("aria-label", label + ": " + after + ", outside supported range");
      return cell;
    })
  ]));
  const total = d.foods.length > 1 && add(el("tr"), [el("th", "", "Total"), columns.map(([key]) => el("td", "", V.number(V.sum(d.foods, key))))]);
  return add(el("div", "review-table"), [
    block({ type: "tableHeading", label: "Nutrition", name: "meal-unknown", count: d.foods.length, children: [] }),
    add(el("div", "table"), [add(el("table"), [add(el("thead"), [header]), add(el("tbody"), [rows, total])])])
  ]);
}
// MP-62: the planner chat has its own composer: the food chat's field, Dictate and Send, with no + button.
function plannerComposer(d) {
  const field = el("textarea");
  field.value = d.text || "";
  field.rows = 1;
  field.name = "planner";
  field.placeholder = "Ask to plan or change a meal";
  field.setAttribute("aria-label", "Message the meal planner");
  field.disabled = d.disabled;
  const send = act("icon-button send", "Send", ["planSend"], [labelIcon("send")]);
  const dictate = act("icon-button", "Dictate", d.disabled ? null : ["open", "dictation", { target: "plan" }], [labelIcon("voice")]);
  const update = () => { send.disabled = d.disabled || !field.value.trim(); };
  update();
  field.addEventListener("input", () => { ui.planText = field.value; update(); });
  field.addEventListener("keydown", event => { if (event.key === "Enter" && !event.shiftKey && !event.isComposing) { event.preventDefault(); if (!send.disabled) dispatch(["planSend"]); } });
  const planner = add(el("div", "col"), [add(el("div", "composer"), [field, dictate, send])]);
  limitText(field, V.PLANNER_LIMIT, planner);
  return planner;
}
// FU-08, FU-09: one line with the pencil and the title, in the composer and above my sent words.
function changeLine(title, spoken) {
  const line = el("div", "change-line"), name = el("span", "change-title");
  name.setAttribute("role", "img");
  name.setAttribute("aria-label", spoken);
  return add(line, [add(name, [labelIcon("edit"), el("span", "", title)])]);
}
function composer(d) {
  const field = el("textarea");
  field.value = d.text || "";
  field.rows = 1;
  field.name = "composer";
  field.placeholder = d.change ? "What should change?" : "Message Ahaarly"; // FU-08
  field.setAttribute("aria-label", "Message Ahaarly");
  field.disabled = d.disabled;
  const send = act("icon-button send", "Send", ["send"], [labelIcon("send")]);
  const reason = el("p", "t label muted");
  reason.id = d.editor ? "food-composer-send-reason" : "day-composer-send-reason";
  // FU-10: said even before I type.
  const gone = el("p", "t label warning", d.change?.gone || "");
  gone.id = "day-composer-change-gone";
  const update = () => {
    // The preview uses a modal sample dictation flow, not a live recognizer.
    const hasContent = Boolean(field.value.trim() || d.photos.length);
    const blocker = V.composerSendReason(!d.disabled, false, hasContent);
    send.disabled = Boolean(blocker || d.change?.gone);
    // The empty composer uses Dictate, not Send. An empty draft is not an error.
    const visibleReason = hasContent ? blocker : "";
    reason.textContent = visibleReason;
    reason.hidden = !visibleReason;
    if (d.change?.gone) send.setAttribute("aria-describedby", gone.id);
    else if (visibleReason) send.setAttribute("aria-describedby", reason.id);
    else send.removeAttribute("aria-describedby");
  };
  update();
  field.addEventListener("input", () => { ui.composer = field.value; if (!field.value.trim() && !d.photos.length) ui.replaces = null; update(); });
  field.addEventListener("keydown", event => { if (event.key === "Enter" && !event.shiftKey && !event.isComposing) { event.preventDefault(); if (!send.disabled) dispatch(["send"]); } });
  const capacity = V.attachmentCapacity(d.photos.length+(d.remainingPhotos||[]).length, !d.editor, !d.disabled);
  const attachment = act("icon-button", d.editor ? "Attach photo" : "Add attachment",
    capacity.canOpen ? ["open", "attachments", { editor: d.editor }] : null, [labelIcon("add")]);
  const capacityText = el("p", "t label muted", capacity.reason);
  capacityText.id = d.editor ? "food-attachment-capacity" : "day-attachment-capacity";
  capacityText.hidden = !capacity.reason;
  if (capacity.reason) attachment.setAttribute("aria-describedby", capacityText.id);
  const photoRow = d.photos.length && add(el("div", "row"), d.photos.map((src, index) => add(el("div", "photo-attachment" + (landing(src) ? " is-landing" : "")), [
      block({ type: "photo", src, thumb: true, action: ["open", "photo", { photos: d.photos, index }] }),
      act("icon-button", "Remove photo " + (index + 1), d.disabled ? null : ["removePhoto", index], [labelIcon("close")])
    ])));
  const composer = add(el("div", "col"), [
    !d.change && photoRow,
    capacityText,
    d.identityHint && block({type:"status",text:d.identityHint,state:"waiting",live:true,children:[]}),
    d.productChoices?.length && add(el("div","col"), [
      el("p","muted","Choose one product. Other photos stay in this draft for later. Your original instructions are kept as a reference. Enter only this product’s own details."),
      ...d.productChoices.map(indices=>act("button text", "Use photo"+(indices.length===1?" ":"s ")+indices.map(i=>i+1).join(", "), ["keepProductPhotos",indices,[...d.photos]]))
    ]),
    d.referenceText && add(el("details","col"),[el("summary","muted","Original instructions (reference only)"),el("p","muted",d.referenceText)]),
    d.remainingPhotos?.length && add(el("div","col"),[
      el("p","muted",d.remainingPhotos.length+" remaining photos kept for later."),
      !d.editor && act("button text","Restore remaining photos",d.disabled?null:["restoreRemainingPhotos"])
    ]),
    d.change?.gone && gone,
    add(el("div", "composer" + (d.change ? " has-change" : "")), [
      // FU-08: what this message changes, by name, above the photos and the words.
      d.change && add(changeLine(d.change.title, "Changing " + d.change.title), [
        act("icon-button", "Remove " + d.change.title + " from this message", d.disabled ? null : ["removeChange"], [labelIcon("close")])]),
      d.change && photoRow,
      attachment,
      field, act("icon-button", "Dictate", d.disabled ? null : ["open", "dictation"], [labelIcon("voice")]), send]),
    reason
  ]);
  limitText(field, V.COMPOSER_LIMIT, composer);
  return composer;
}
// LK-77: which overlay was drawn last, so a new sheet or dialog enters once.
let drawnOverlay = null;
function overlayLayer(overlay, id) {
  const shade = el("div", "overlay " + overlay.kind);
  if (id !== drawnOverlay) shade.classList.add("is-opening");
  if (String(overlay.kind).includes("picker-sheet")) {
    // LK-72: opens at half height; the handle (or a drag on it) takes it to full height.
    if (ui.pickerExpanded) shade.classList.add("is-expanded");
    const handle = act("sheet-handle", ui.pickerExpanded ? "Show less" : "Show more", ["togglePickerHeight"], [el("span", "")]);
    let start = null;
    handle.addEventListener("pointerdown", event => { start = event.clientY; });
    handle.addEventListener("pointerup", event => {
      if (start == null) return;
      const moved = event.clientY - start; start = null;
      if (Math.abs(moved) > 24) { event.preventDefault(); if ((moved < 0) !== !!ui.pickerExpanded) dispatch(["togglePickerHeight"]); else if (moved > 0) dispatch(["close"]); }
    });
    shade.dataset.handle = "";
    shade.append(handle);
    // LK-72: typing in search raises the sheet. No redraw, which would take the focus away.
    shade.addEventListener("focusin", event => {
      if (event.target.type !== "search") return;
      ui.pickerExpanded = true;
      shade.classList.add("is-expanded");
      handle.setAttribute("aria-label", "Show less");
    });
  }
  const dialog = el("section", "dialog");
  dialog.setAttribute("role", "dialog");
  dialog.setAttribute("aria-label", overlay.title || (overlay.kind === "drawer" ? "Chat menu" : "Actions"));
  dialog.tabIndex = -1;
  if (overlay.kind !== "drawer") {
    add(dialog, [add(el("header", "dialog-header"), [
      overlay.title && el("h2", "", overlay.title),
      // DX-04: the one bin takes away what this sheet edits.
      overlay.bin && add(el("span", "header-bin"), [block({ type: "icon", name: "delete", label: overlay.bin.label, action: overlay.bin.action, tone: "danger", tooltip: true })]),
      overlay.kind !== "alert" && !overlay.noClose && act("icon-button", "Close", id === "review" && ui.modal?.pending ? null : ["close"], [labelIcon("close")])
    ])]);
  }
  // Keep review actions outside the scroll region so the main action remains reachable.
  // The same descriptors still drive validation/dispatch and in-place field updates.
  const pinTypes = new Set(["reviewSaveFooter","foodEditorSave","packagedReviewFooter","entryEditFooter","drinkProposalFooter"]);
  const last = overlay.children.at(-1);
  // UC-25: a sheet's actions stay in sight below what scrolls.
  const pinned = last && (pinTypes.has(last.type) || overlay.kind === "sheet" && (last.localLabelFooter || last.type === "row" && last.mode === "end"));
  const body = add(el("div", "dialog-body"), (pinned?overlay.children.slice(0,-1):overlay.children).map(block));
  body.dataset.modal = id;
  if(pinned)dialog.classList.add("has-review-footer");
  add(dialog, [body, pinned&&add(el("footer","review-action-footer"),[block(last)]),
    overlay.footer && add(el("footer", "drawer-footer"), overlay.footer.flat(Infinity).filter(Boolean).map(block))]);
  shade.append(dialog);
  if (shade.dataset.handle !== undefined) dialog.prepend(shade.querySelector(".sheet-handle"));
  shade.addEventListener("click", event => { if (event.target === shade && !overlay.noOutside) dispatch(["close"]); });
  return shade;
}
function activeDialog() {
  return app.querySelector(".overlay:not([inert]) > .dialog");
}
// LK-21: retain a scoped identity, not a DOM node replaced by draw().
const focusSelector = 'button, input, select, textarea, a[href], [tabindex="0"]';
function availableFocus(root) {
  return Array.from(root?.querySelectorAll(focusSelector) || []).filter(node =>
    !node.disabled && node.tabIndex >= 0 && !node.closest('[inert], [hidden], [aria-hidden="true"]') &&
    node.getClientRects().length && getComputedStyle(node).visibility !== "hidden");
}
function focusKey(node) {
  // A control whose label is its value (CF-15) keeps one name, so focus returns to it after the value changes.
  if (node.dataset.focusName) return node.dataset.focusName;
  return JSON.stringify([node.tagName, node.dataset.focusAction || "", node.name || "",
    node.getAttribute("aria-label") || node.textContent?.trim() || ""]);
}
function captureFocus(node) {
  if (!node || !app.contains(node)) return null;
  const root = activeDialog() || app;
  const candidates = availableFocus(root);
  if (!candidates.includes(node)) return null;
  const key = focusKey(node);
  const ordinal = candidates.filter(item => focusKey(item) === key).indexOf(node);
  return { page: app.querySelector(".body")?.dataset.page, modal: activeDialog()?.querySelector(".dialog-body")?.dataset.modal || null,
    key, ordinal, start: node.selectionStart, end: node.selectionEnd };
}
function restoreFocus(snapshot) {
  const dialog = activeDialog();
  const currentModal = dialog?.querySelector(".dialog-body")?.dataset.modal || null;
  const currentPage = app.querySelector(".body")?.dataset.page;
  const nodes = availableFocus(dialog || app);
  const valid = snapshot && snapshot.page === currentPage && snapshot.modal === currentModal;
  const matching = valid ? nodes.filter(node => focusKey(node) === snapshot.key) : [];
  const selected = V.modalFocusIndex(matching.length, valid ? snapshot.ordinal : -1);
  const safeCancel = ["rename","clearUsage","accountDeletion","removeKey","signOut","webSearchFixture"].includes(currentModal) ? nodes.find(node => node.getAttribute("aria-label") === "Cancel" || node.textContent.trim() === "Cancel") : null;
  const usageFallback = !dialog && valid && currentPage === "usage" && ui.usageCleared
    ? nodes.find(node => node.closest(".usage-period") && node.getAttribute("aria-pressed") === "true") : null;
  // ST-05b / LK-21: the saved-key overflow vanishes after deletion; prefer the
  // remaining cleanup action, then the key setup link after confirmed cleanup.
  const keyRemovalFallback = !dialog && valid && currentPage === "ai" &&
    /API key options|Retry cleanup/.test(snapshot.key)
    ? nodes.find(node => node.textContent.trim() === "Retry cleanup") ||
      nodes.find(node => node.textContent.trim() === "Get a key" || node.getAttribute("aria-label") === "Get a key") : null;
  const keepEditing = currentModal === "discardChanges" && currentPage === "profile"
    ? nodes.find(node => node.getAttribute("aria-label") === "Keep editing" || node.textContent.trim() === "Keep editing") : null;
  const barcodeEntry = currentModal === "barcode" && !ui.busy
    ? nodes.find(node => node.name === "code" || node.getAttribute("aria-label") === "Barcode number") : null;
  const target = selected >= 0 ? matching[selected] : dialog
    ? keepEditing || safeCancel || barcodeEntry || dialog.querySelector('.dialog-header button:not([disabled])') || dialog
    : usageFallback || keyRemovalFallback || nodes.find(node => node.getAttribute("aria-label") === "Back") || nodes[0] || app.querySelector("h1");
  if (!target) return;
  if (target.tagName === "H1") target.tabIndex = -1;
  target.focus({ preventScroll: true });
  if (selected >= 0 && typeof snapshot.start === "number") {
    try { target.setSelectionRange(snapshot.start, snapshot.end); } catch {}
  }
}
function focusOverlay() {
  const dialog = activeDialog();
  if (!dialog) return;
  if (dialog.contains(document.activeElement) && !(ui.modal?.id === "menu" && ui.chatActionId != null)) return;
  if (ui.modal?.id === "chatOptions") dialog.querySelector("button")?.focus({ preventScroll: true });
  else if (ui.modal?.id === "menu" && ui.chatActionId != null) {
    const link = dialog?.querySelector('[data-chat-id="' + ui.chatActionId + '"] .history-link');
    delete ui.chatActionId;
    (link || dialog.querySelector(".drawer-destination") || dialog)?.focus({ preventScroll: true });
  } else restoreFocus(null);
}
const creditsCacheKey = storageKey + "-credits-display";
// LK-66/67: per open chat, the highest message index already shown.
const turnsSeen = new Map();
function draw() {
  applyTheme();
  adoptAutomaticMode();
  if (toastWait?.screen && toastWait.screen !== ui.page) endMessage(); // FL-19: leaving the screen ends the wait.
  if (!toastNode.hidden) requestAnimationFrame(placeMessage);
  if (waterTapPending && readyForWaterTap()) queueMicrotask(openPendingWaterTap);
  if (sharePending.length && readyForWaterTap()) queueMicrotask(takeShare);
  const cache = V.rememberedCredits(readStorage(creditsCacheKey), state.signed ? "demo-account" : null, V.creditsFixture(ui.mode));
  ui.creditsSummary = B.withLocal(cache?.summary ?? null, ui.billingLocal);
  try {
    if (cache) localStorage.setItem(creditsCacheKey, JSON.stringify(cache));
    else localStorage.removeItem(creditsCacheKey);
  } catch { /* The preview still works without persistent storage. */ }
  const oldDialog = activeDialog();
  const oldModal = oldDialog?.querySelector(".dialog-body")?.dataset.modal || null;
  const previousFocus = oldDialog ? captureFocus(document.activeElement) : null;
  hideIconTooltip();
  const oldSurface = app.querySelector(".app:not(.screen-fade-out)");
  const oldBody = oldSurface?.querySelector(".body");
  const dialogScroll = new Map(Array.from(app.querySelectorAll(".dialog-body"), body => [body.dataset.modal, body.scrollTop]));
  const screenKey = ui.page === "day" ? "day:" + state.dayChat
    : ui.page === "dashboard" ? "dashboard:" + ui.period : ui.page === "foodLog" ? "foodLog:" + state.date : ui.page;
  const unchanged = oldBody?.dataset.page === screenKey;
  const scroll = unchanged ? oldBody.scrollTop : 0;
  const oldHeight = unchanged ? oldBody.scrollHeight : 0;
  if (oldBody?.dataset.page?.startsWith("day:")) ui.dayScroll[oldBody.dataset.page.slice(4)] = oldBody.scrollTop;
  const view = V.page(state, ui);
  const surface = el("main", "app " + (view.className || ""));
  surface.dataset.screen = ui.page === "profile" ? "profile:"+(ui.data.section||"overview")
    : ui.page === "day" ? "day:"+state.dayChat : ui.page === "onboarding" ? "onboarding:"+(ui.onboarding?.step||1) : ui.page;
  const fade = oldSurface?.dataset.screen && oldSurface.dataset.screen!==surface.dataset.screen && !oldDialog && !ui.modal
    ? N.screenTransition(oldSurface.dataset.screen, surface.dataset.screen, matchMedia("(prefers-reduced-motion: reduce)").matches) : null;
  const outgoing = fade ? oldSurface.cloneNode(true) : null;
  if(outgoing){
    outgoing.inert=true;
    outgoing.setAttribute("aria-hidden","true");
    outgoing.querySelectorAll("[id]").forEach(node=>node.removeAttribute("id"));
    outgoing.classList.add("screen-fade-out");
  }
  let pinned;
  let refreshPinned;
  if (view.title || view.back) {
    const h = view.title ? el("h1", "", view.title) : el("span", "header-spacer");
    if (view.subtitle) h.append(el("small", "", view.subtitle));
    // NV-16: Chat, Meal plan and Profile share one centred header with a reserved 48px slot on each side.
    pinned = add(el("header", "app-header" + (view.chat || view.tabRoot ? " chat" : "") + (view.tabRoot ? " tab-root" : "")), [
      view.leading ? block(view.leading) : view.back ? act("icon-button", "Back", ["back"], [labelIcon("back")]) : view.tabRoot && el("span", "header-slot"), h,
      view.actions || view.tabRoot ? add(el("div", "header-actions"), (view.actions || []).map(block)) : null
    ]);
    if (!view.band) surface.append(pinned);
  }
  const preBody = view.preBody && !view.band ? view.preBody.flat(Infinity).filter(Boolean).map(block) : [];
  add(surface, preBody);
  const body = add(el("div", "body" + (view.chat ? " chat-body" : "")), view.children.map(block));
  body.dataset.page = screenKey;
  if (view.band) {
    const band = add(el("header", "page-band"), [
      view.back !== false && act("icon-button", "Back", ["back"], [labelIcon("back")]),
      add(el("div", "band-copy"), [
        el("h1", "", view.title),
        el("p", "", view.band)
      ]),
      view.actions?.length && add(el("div", "header-actions"), view.actions.map(block))
    ]);
    body.classList.add("with-band");
    body.prepend(...[band, ...(view.preBody || []).flat(Infinity).filter(Boolean).map(block)].filter(Boolean));
    pinned.classList.add("pinned-header");
    pinned.inert = true;
    pinned.setAttribute("aria-hidden", "true");
    surface.append(pinned);
    const updatePinned = () => {
      const visible = band.getBoundingClientRect().bottom <= body.getBoundingClientRect().top;
      pinned.inert = !visible;
      pinned.setAttribute("aria-hidden", String(!visible));
      pinned.classList.toggle("is-pinned", visible);
      band.inert = visible;
      band.setAttribute("aria-hidden", String(visible));
    };
    refreshPinned = updatePinned;
    body.addEventListener("scroll", updatePinned, { passive: true });
    requestAnimationFrame(updatePinned);
  }
  surface.append(body);
  const latest = ui.page === "day" && day().messages.length ? act("icon-button jump-to-latest", "Jump to latest message", () => {
    resumeDayFollow();
    latest.hidden = true;
    delete ui.followPending[state.dayChat];
    scrollToLatest();
  }, [labelIcon("back")]) : null;
  if (view.footer) {
    const footer = add(el("footer", "app-footer"), view.footer.flat(Infinity).filter(Boolean).map(block));
    if (latest) {
      latest.hidden = true;
      footer.classList.add("day-chat-footer");
      footer.prepend(latest);
    }
    surface.append(footer);
  }
  // NV-17: where the page has no room for a fixed part, it scrolls with the list below it.
  const fixedPart = preBody.find(node => node.classList?.contains("plan-fixed"));
  const placeFixedPart = () => {
    const large = document.documentElement.dataset.previewText === "large";
    const inList = surface.clientHeight < (large ? 780 : 600);
    if (inList === (fixedPart.parentElement === body)) return;
    if (inList) body.prepend(fixedPart); else surface.insertBefore(fixedPart, body);
  };
  if (fixedPart) new ResizeObserver(placeFixedPart).observe(surface);
  const previous = ui.overlayHistory.at(-1);
  if (previous?.id === "menu" && ["chatOptions", "rename"].includes(ui.modal?.id)) {
    surface.append(overlayLayer(V.overlay(state, ui, previous), previous.id));
  }
  const topOverlay = V.overlay(state, ui);
  if (topOverlay) {
    for (const child of surface.children) {
      child.inert = true;
      child.setAttribute("aria-hidden", "true");
    }
    const shade = overlayLayer(topOverlay, ui.modal.id);
    shade.firstElementChild.setAttribute("aria-modal", "true");
    surface.append(shade);
  }
  app.replaceChildren(surface);
  if (fixedPart) placeFixedPart();
  if(outgoing){
    app.append(outgoing);
    const outgoingBody=outgoing.querySelector(".body");
    if(outgoingBody)outgoingBody.scrollTop=oldBody?.scrollTop||0;
    const done=()=>outgoing.remove();
    if(fade.kind==="axis"){
      // LK-76: shared X axis, about 30dp, forward to the right.
      const shift=30*fade.direction;
      outgoing.animate([{opacity:1,translate:"0 0"},{opacity:0,translate:(-shift)+"px 0"}],{duration:fade.duration,easing:Motion.ease.exit,fill:"forwards"}).finished.then(done,done);
      surface.animate([{opacity:0,translate:shift+"px 0"},{opacity:1,translate:"0 0"}],{duration:fade.duration,easing:Motion.ease.enter,fill:"backwards"});
    }else if(fade.kind==="grow"&&ui.growOrigin){
      // LK-75: the page grows out of the row that opened it and shrinks back into it on Back.
      const box=app.getBoundingClientRect(),r=ui.growOrigin;
      const inset=`inset(${r.top-box.top}px ${box.right-r.right}px ${box.bottom-r.bottom}px ${r.left-box.left}px round 16px)`;
      const open="inset(0px 0px 0px 0px round 0px)";
      if(fade.opening){
        outgoing.animate([{opacity:1},{opacity:0}],{duration:fade.duration,easing:Motion.ease.standard,fill:"forwards"}).finished.then(done,done);
        surface.animate([{clipPath:inset,opacity:.6},{clipPath:open,opacity:1}],{duration:fade.duration,easing:Motion.ease.standard,fill:"backwards"});
      }else{
        outgoing.animate([{clipPath:open,opacity:1},{clipPath:inset,opacity:0}],{duration:fade.duration,easing:Motion.ease.standard,fill:"forwards"}).finished.then(done,done);
        ui.growOrigin=null;
      }
    }else{
      const timing=fade.kind==="fade"?fade:N.screenFadeTiming(false);
      outgoing.animate([{opacity:1},{opacity:0}],{duration:timing.exit,easing:Motion.ease.exit,fill:"forwards"}).finished.then(done,done);
      surface.animate([{opacity:0,scale:timing.scale},{opacity:1,scale:1}],{duration:timing.enter,delay:timing.exit,easing:Motion.ease.enter,fill:"backwards"});
    }
  }
  const dayId = ui.page === "day" ? state.dayChat : null;
  const openingChat = dayId != null && (!unchanged || ui.openAtNewest);
  if (openingChat) {
    body.scrollTo({top:V.initialChatScroll(body.scrollHeight,ui.dayScroll[dayId],ui.openAtNewest,ui.dayFollow[dayId]),behavior:"instant"});
    delete ui.openAtNewest;
    delete ui.followPending[dayId];
  } else body.scrollTop = ui.returnScroll ?? scroll;
  delete ui.returnScroll;
  // Resolve pinned vs scrolling header before selecting a focus target.
  refreshPinned?.();
  for (const dialogBody of app.querySelectorAll(".dialog-body")) dialogBody.scrollTop = dialogScroll.get(dialogBody.dataset.modal) || 0;
  if (ui.jumpToMessage != null) {
    if (dayId != null) { ui.dayFollow[dayId] = false; delete ui.followPending[dayId]; }
    body.querySelector('[data-message="' + ui.jumpToMessage + '"]')?.scrollIntoView({ block: "start" });
    delete ui.jumpToMessage;
  }
  if (dayId != null && latest) {
    bindDayFollow(body, latest, dayId);
    if (!ui.modal && ui.dayFollow[dayId] !== false &&
        !openingChat && (ui.followPending[dayId] || unchanged && body.scrollHeight > oldHeight)) {
      delete ui.followPending[dayId];
      scrollToLatest();
    }
  }
  countUpTotals();
  growPhoto();
  drawnOverlay = ui.modal?.id || null;
  shakeVoucher();
  if (pendingFocus) {
    const requested = pendingFocus;
    pendingFocus = null;
    restoreFocus(requested);
    if (ui.modal?.id === "menu" && ui.chatActionId != null) focusOverlay();
  } else if (ui.modal) {
    if (oldModal === ui.modal.id && previousFocus) restoreFocus(previousFocus);
    else focusOverlay();
  }
}
function refreshScaledNutrients() {
  const descriptors = V.overlay(state, ui)?.children || [];
  for (const descriptor of descriptors) {
    if (descriptor.type !== "field" || !(V.nutrients.some(([key]) => key === descriptor.key))) continue;
    const input = app.querySelector('.dialog input[name="' + descriptor.key + '"]');
    if (input) input.value = descriptor.value ?? "";
  }
}
function refreshEntryEditReason() {
  const footer = app.querySelector(".dialog [data-entry-edit-footer]");
  const updated = V.overlay(state, ui)?.children.find(node => node.type === "entryEditFooter");
  if (!footer || !updated) return;
  const reason = footer.querySelector("#entry-edit-reason");
  const apply = footer.querySelector("button.primary");
  if (reason.textContent !== updated.reason) reason.textContent = updated.reason;
  reason.hidden = !updated.reason;
  apply.disabled = Boolean(updated.reason);
  if (updated.reason) apply.setAttribute("aria-describedby", reason.id);
  else apply.removeAttribute("aria-describedby");
}
function refreshProfileSave() {
  // CG-29: the care line follows the typed Fixed goal.
  const care = app.querySelector("[data-low-goal]");
  if (care) {
    const p = {...state.profile, ...ui.fields};
    const text = PreviewCalorieGoal.lowFixedNote(p.calories, p.sex);
    care.querySelector("p").textContent = text; care.hidden = !text;
  }
  const footer = app.querySelector("[data-profile-save]");
  if (!footer) return;
  const reason = footer.querySelector("#profile-save-reason");
  const save = footer.querySelector("button");
  const message = ui.busy?.operation === "profileSave" ? "Saving your profile…" : V.profileBlockReason({...state.profile,...ui.fields,notesEdited:Object.hasOwn(ui.fields,"notes")});
  reason.textContent = message;
  reason.hidden = !message;
  save.disabled = Boolean(message) || Boolean(ui.busy) || !V.dirtyPage(state,ui);
  if (message) save.setAttribute("aria-describedby", reason.id);
  else save.removeAttribute("aria-describedby");
}
// ST-05a, as in the app: Save key stays off and the hint shows until a key is entered.
function refreshKeySave() {
  const blank = !(ui.fields.apiKey || "").trim();
  const save = app.querySelector('button[aria-label="Save key"]');
  if (save) save.disabled = blank || Boolean(ui.busy);
  for (const hint of app.querySelectorAll("p, span, div")) if (hint.childElementCount === 0 && hint.textContent === "Enter your Anthropic API key to save.") hint.hidden = !blank;
}
function refreshFoodChanges() {
  const children = V.overlay(state, ui)?.children || [];
  const insight = app.querySelector(".dialog [data-insight-access]");
  const revisedInsight = children.find(node=>node.type==="labelInsightAccess");
  if(insight&&revisedInsight)insight.replaceWith(block(revisedInsight));
  const footer = app.querySelector(".dialog [data-food-editor-save]");
  const saveState = children.find(node => node.type === "foodEditorSave");
  if (footer && saveState) {
    const reason = footer.querySelector("#food-editor-save-reason");
    const button = footer.querySelector('button[aria-label="Save"]');
    if (reason.textContent !== saveState.reason) reason.textContent = saveState.reason;
    reason.hidden = !saveState.reason;
    button.disabled = Boolean(saveState.reason);
    if (saveState.reason) button.setAttribute("aria-describedby", reason.id);
    else button.removeAttribute("aria-describedby");
  }
  for (const [attribute, type] of [["food-changes", "foodChanges"], ["log-portion-comparison", "logPortionComparison"]]) {
    const comparison = app.querySelector(".dialog [data-" + attribute + "]");
    const update = children.find(node => node.type === type);
    if (comparison && update) comparison.replaceWith(block(update));
  }
}
function refreshFilter(key) {
  const container = app.querySelector('[data-filter="' + key + '"]');
  const view = ui.modal ? V.overlay(state, ui) : V.page(state, ui);
  const filter = view?.children.find(node => node.type === "filter" && node.key === key);
  if (container && filter) container.replaceChildren(...filter.children.map(block));
}
// UC-23: the one message bar. A new message replaces the old one, whose Undo is then final (onEnd runs once).
let toastWait = null;
function endMessage() {
  const wait = toastWait;
  toastWait = null;
  clearTimeout(toastTimer);
  toastNode.hidden = true;
  wait?.onEnd?.();
}
function notify(message, millis, action = null, wait = null) {
  endMessage();
  toastWait = wait;
  toastNode.hidden = Boolean(wait?.inPlace);
  toastNode.replaceChildren(el("span", "toast-text", message));
  // LK-73: a message may carry one text action, such as View after a save to My Foods.
  if (action) {
    const button = el("button", "toast-action", action.label);
    button.type = "button";
    button.addEventListener("click", () => {
      if (!wait) { endMessage(); dispatch(action.action); return; }
      undoRemoval();
    });
    toastNode.append(button);
  }
  placeMessage();
  toastTimer = setTimeout(endMessage, millis || V.messageMillis(Boolean(action)));
}
// 8px above the tab bar, composer or pinned action, whichever is highest.
function placeMessage() {
  const frame = toastNode.parentElement.getBoundingClientRect();
  const tops = [...app.querySelectorAll(app.querySelector(".overlay.sheet") ? ".overlay.sheet:not([inert]) .review-action-footer" : ".app-footer")].map(node => node.getBoundingClientRect())
    .filter(box => box.height && box.top > frame.top + frame.height / 2).map(box => box.top);
  // A short sheet without a pinned button, such as a menu, keeps its rows free: the message sits above it.
  const sheet = tops.length ? null : app.querySelector(".overlay.sheet:not([inert]) .dialog")?.getBoundingClientRect();
  if (sheet && sheet.top > frame.top + 72) tops.push(sheet.top);
  toastNode.style.bottom = (tops.length ? Math.max(8, frame.bottom - Math.min(...tops) + 8) : 16) + "px";
}
// FL-19, DH-51, MF-22: nothing leaves Health Connect until the wait ends, so Undo only puts the rows back.
function waitWithUndo(text, { undo, onEnd = null, screen = null, inPlace = false, millis = 0 }) {
  notify(text, millis, { label: "Undo" }, { undo, onEnd, screen, inPlace });
}
function undoRemoval() {
  const wait = toastWait;
  if (!wait?.undo) return;
  toastWait = null;
  endMessage();
  const problem = wait.undo();
  persist(); draw();
  if (problem) notify(problem);
}
// LK-73: a save to My Foods confirms with View, the bookmark fills and the confirm haptic plays (phone only).
function savedToMyFoods(message = "Saved to My Foods") {
  notify(message, 0, ui.page === "foods" ? null : { label: "View", action: ["go", "foods"] });
}
function persist() {
  try {
    if (ui.page === "foodChat") {
      const { foodMessages: messages, draft, composer, photos, sourceFood } = ui;
      state.foodSession = messages.length || draft || composer || photos.length || ui.remainingPhotos?.length
        ? { id: ui.data.id, messages, draft, composer, photos, sourceFood, remainingPhotos:ui.remainingPhotos||[], referenceText:ui.referenceText||"", sourceAction: ui.data.sourceAction,
          catalogBarcode: ui.data.catalogBarcode, catalogPhotoReady: ui.data.catalogPhotoReady, seeding: ui.data.seeding } : null;
    }
    localStorage.setItem(storageKey, JSON.stringify(state));
    ui.storageWarning = false;
  } catch {
    if (!ui.storageWarning) notify("Browser storage is unavailable. This session is still open.");
    ui.storageWarning = true;
  }
}
function open(id, data = {}, replace = false) {
  // LK-71: the photo viewer grows from the thumbnail that was tapped.
  if (id === "photo" && !replace) { ui.photoOrigin = (focusOrigin || document.activeElement)?.getBoundingClientRect?.() || null; ui.photoGrow = true; }
  const opener = replace && ui.modal ? ui.modal.opener : captureFocus(focusOrigin || document.activeElement);
  pendingFocus = null;
  if (ui.modal && !replace && ui.modal.id !== "welcome") ui.overlayHistory.push(ui.modal);
  ui.modal = { id, data: data || {}, draft: {}, opener };
  if (id === "deleteSaved") {
    const food = state.foods.find(item=>item.id===data.id);
    ui.modal.data = {...data,label:food ? [food.name,food.brand,food.size].filter(Boolean).join(", ") : "Saved food"};
  }
  if (id === "clearUsage") ui.usageCleared = false;
  if (["driveAccount","deleteDrive"].includes(id)) ui.modal.data = {...data,account:V.demo.email};
  if (id === "removeHealthRecord") ui.modal.attempt = V.orphanAttempt(state,data.id,"remove");
  if (id === "pickPhoto" && data?.mode === "camera" && data.target === "composer") {
    const modal = ui.modal;
    modal.camera = {ready: false, busy: false};
    setTimeout(() => {
      if (ui.modal !== modal) return;
      modal.camera.ready = true;
      draw();
    }, 350);
  }
  if (id === "editDrink" && !data?.proposal && !data?.id) ui.modal.data = { ...data, now: clockNow(), opened: V.today };
  if (id === "editDrink" && data?.proposal) {
    const proposal = proposalAt(day(), data.message);
    const original = proposal?.drinks[data.index];
    ui.modal.snapshot = original ? JSON.stringify(original) : null;
    ui.modal.original = original ? JSON.parse(ui.modal.snapshot) : null;
    ui.modal.proposalRef = proposal;
  }
  ui.zoom = 1;
}
function close(all = false) {
  if (ui.modal) pendingFocus = (all ? ui.overlayHistory[0]?.opener || ui.modal.opener : ui.modal.opener) || {};
  if (all) ui.overlayHistory.length = 0;
  ui.modal = all ? null : ui.overlayHistory.pop() || null;
}
// Bottom tabs replace the history stack: a tab is a destination, not a step.
// NV-14: the tabs I visited, with Chat as the base; back goes to the previous one.
const TAB_PAGES = ["day", "dashboard", "foodLog", "foods", "mealPlan", "profile"];
const tabKey = page => N.tabKey(page);
function recordTab(page) { ui.tabTrail = N.recordTab(ui.tabTrail, page); }
// NV-14 / UC-14: back from a tab's own page returns to the previous tab, with its place kept.
function backToPreviousTab(force = false) {
  const step = N.tabBack(ui.tabTrail);
  if (!TAB_PAGES.includes(ui.page) || ui.history.length || !step) return false;
  if (!force && ui.page === "profile" && V.dirtyPage(state, ui)) { open("discardChanges", { tab: step.page, tabData: {}, tabBack: true }); return true; }
  ui.tabTrail = step.trail;
  switchTab(step.page, {}, true, true);
  return true;
}
function switchTab(page, data = {}, force = false, fromBack = false) {
  if (N.tabNoOp(ui,page,data)) return;
  // NV-15: explicit links override any remembered page; a tab tap restores only its root state.
  if (!force && ui.draftDesign && ui.page === "profile" && !ui.modal && V.dirtyPage(state, ui)) {
    open("discardChanges", { tab: page, tabData: data }); return;
  }
  rememberChatDraft();
  ui.tabPlaces ||= {};
  const place = N.tabPlace(ui);
  if (place) {
    if (place.page === ui.page) {
      place.returnScroll=app.querySelector(".body")?.scrollTop ?? 0;
      if(place.page==="foodLog"&&!ui.data?.step)place.date=state.date;
    }
    if(place.page==="dashboard"){place.period=ui.period;place.weekDate=ui.weekDate;}
    // A confirmed discard must not be restored on the next visit.
    if(force&&place.page==="profile")place.fields={};
    ui.tabPlaces[place.page]=place;
  }
  const named = Object.keys(data||{}).length>0;
  const target = named ? null : ui.tabPlaces[page];
  if (!fromBack) recordTab(page);
  close(true);
  ui.history = [];
  ui.page = page;
  ui.data = named ? data : target?.data || {};
  ui.fields = named ? {} : target?.fields || {};
  if(target?.returnScroll != null) ui.returnScroll=target.returnScroll;
  if (page === "foods") ui.query = "";
  if (page === "foodLog") state.date = ui.data.date || target?.date || V.today;
  if (page === "dashboard") { ui.period = target?.period || "Today"; ui.weekDate = target?.weekDate || V.today; checkDashboardHealth(); }
  if(page==="day"){followClock(true);state.date=V.chatFoodDay(day());Object.assign(ui,ui.chatDrafts[state.dayChat]||{composer:"",photos:[],remainingPhotos:[],referenceText:"",change:null,replaces:null});}
}

function go(page, data = {}) {
  rememberChatDraft();
  // LK-75: remember the row or card that opens a page it grows into.
  if (["foodDetail", "nutrition", "drinks"].includes(page))
    ui.growOrigin = (focusOrigin || document.activeElement)?.closest?.(".saved-food, .dashboard-card, .card")?.getBoundingClientRect?.() || null;
  ui.history.push({ page: ui.page, data: ui.data, fields: ui.fields, date: state.date, chatId: state.dayChat,
    returnScroll: app.querySelector(".body")?.scrollTop, pageOpener:ui.modal?ui.overlayHistory[0]?.opener||ui.modal.opener:captureFocus(focusOrigin||document.activeElement) });
  close(true);
  ui.page = page;
  ui.data = data || {};
  ui.fields = {};
  if (page === "foods") ui.query = "";
  if (page === "foodLog") state.date = ui.data.date || V.today;
  if (page === "dashboard") { ui.period = "Today"; ui.weekDate = V.today; checkDashboardHealth(); }
  if (page === "buyCredits") loadBillingPage();
  if (page === "permissions") readPermissions();
}
function back(force = false) {
  if (ui.page === "onboarding") { onbBack(); return; }
  // PR-16/18: Back on a Profile page returns to the overview; unsaved edits ask first.
  if (ui.page === "profile" && ui.data?.section) {
    if (ui.modal) { dispatch(["close"]); return; }
    const reason = V.busyReason(ui); if (reason) { notify(reason); return; }
    if (!force && V.dirtyPage(state, ui)) { open("discardChanges", { profileOverview: !ui.data.dashboard }); return; }
    if (!ui.data.dashboard) { ui.fields = {}; ui.data = {}; return; }
    force = true; // PR-19: Daily targets from the Dashboard goes back to the Dashboard.
  }
  if (!force && !ui.modal && backToPreviousTab()) return;
  if(!force&&ui.draftDesign){
    if(ui.modal){dispatch(["close"]);return;}
    const reason=V.busyReason(ui);if(reason){notify(reason);return;}
    if(V.dirtyPage(state,ui)){open("discardChanges");return;}
    if(!ui.history.length)return;
  }
  if (ui.page === "foodChat" && ui.busy?.scope === ui.foodMessages) return;
  if (ui.page === "foodChat" && (ui.foodMessages.length || ui.draft || ui.composer || ui.photos.length || ui.remainingPhotos?.length) && !force) { open("discardDraft"); return; }
  if (ui.page === "day" && ui.data.foodLogBack && ui.busy) return;
  rememberChatDraft();
  close(true);
  const { date, chatId, pageOpener, ...previous } = ui.history.pop() || { page: state.signed ? "day" : "signIn", data: {}, fields: {} };
  Object.assign(ui, previous);
  if(ui.draftDesign)pendingFocus=pageOpener||{};
  if (chatId != null) state.dayChat = chatId;
  if (ui.page === "foodLog") state.date = date;
  if (ui.page === "day") {
    state.date = V.chatFoodDay(day());
    Object.assign(ui, ui.chatDrafts[state.dayChat] || { composer: "", photos: [], remainingPhotos: [], referenceText:"", change: null, replaces: null });
  }
  ui.error = "";
}
function day() { return state.chats.find(c => c.id === state.dayChat) || state.chats[0]; }
function nextId() { return state.nextId++; }
// NC-01: today's chat starts at 00:00.
function todayChat() { return state.chats.find(c => c.date === V.today) || newChat(V.today); }
function newChat(date = "") {
  const item = { id: nextId(), title: date === V.today ? "Today's chat" : date ? V.dateLabel(date) : "New chat", date, created: V.today, messages: [] };
  state.chats.unshift(item);
  return item;
}
function rememberChatDraft() {
  if (ui.page === "day") ui.chatDrafts[state.dayChat] = { composer: ui.composer, photos: ui.photos, remainingPhotos: ui.remainingPhotos || [], referenceText:ui.referenceText||"", change: ui.change || null, replaces: ui.replaces || null };
}
function selectChat(chat, messageIndex, keepBack = ui.page === "day" && ui.data.foodLogBack) {
  if (!chat) return;
  rememberChatDraft();
  state.dayChat = chat.id;
  state.date = V.chatFoodDay(chat);
  ui.page = "day";
  if (!keepBack) { ui.history = []; ui.data = {}; }
  Object.assign(ui, ui.chatDrafts[chat.id] || { composer: "", photos: [], remainingPhotos: [], referenceText:"", change: null, replaces: null });
  ui.error = ""; ui.labelHint="";
  ui.jumpToMessage = messageIndex;
  ui.openAtNewest = messageIndex == null;
  if(ui.openAtNewest)ui.dayFollow[chat.id]=true;
  close(true);
}
function addUsage(feature) {
  ui.usageCleared = false;
  // MR-13: every turn, photos and second tries included, uses the fast tier.
  const model = "Claude Haiku 5.5";
  state.calls.unshift({ id: nextId(), feature, input: 832, output: 247, write: 120, read: state.calls.length ? 512 : 0, date: V.today, time: "14:" + String(20 + state.calls.length % 35), model });
}
// LK-31 / ST-21: a Settings switch saves before it moves. Offline, a sharing opt-out is fixtured as
// saved with its cleanup unfinished, so the switch stays off and locked until Retry.
function savePreference(key, wanted) {
  if (ui.busy||!V.validPreviewPreference(key,wanted)) return;
  const errors = { ...ui.preferenceErrors };
  if (wanted && errors[key]?.cleanupPending) return;
  delete errors[key];
  ui.preferenceErrors = errors;
  simulate("preference", (online,mode) => {
    const write=next=>localStorage.setItem(storageKey,JSON.stringify(next));
    if (online&&mode!=="preference-save-failure") {
      const next={...state,settings:{...state.settings,[key]:wanted}};
      try{write(next);state=next;return;}catch{/* retain committed value */}
    }
    const cleanup = wanted===false && Boolean(V.preferenceSwitches[key]?.cleanup) && !online;
    let cleaned=false;
    if(cleanup){const next={...state,settings:{...state.settings,[key]:false}};try{write(next);state=next;cleaned=true;}catch{}}
    ui.preferenceErrors[key] = { wanted, cleanupPending: cleaned, message: V.preferenceFailure(key, cleaned) };
  }, { key });
}
// LK-31: a Health Connect switch saves before it moves; offline keeps the saved value with an error.
function saveHealthSwitch(key, wanted) {
  if (ui.busy) return;
  ui.healthSwitchErrors = { ...ui.healthSwitchErrors };
  delete ui.healthSwitchErrors[key];
  simulate("healthSwitch", online => {
    if (online) {state.settings[key] = wanted;if(key==="steps"&&!wanted){delete ui.stepRead;delete ui.stepRefreshToken;ui.stepsRefreshing=false;}}
    else ui.healthSwitchErrors[key] = V.healthSwitchError(key);
  }, { key });
}
// MP-62..64: a canned planner turn; only the listed slots change and the table keeps its place.
function planSend(retryText) {
  if (ui.busy) return;
  const text = retryText || value(ui.planText);
  if (!text) return;
  state.mealPlan ||= { slots: {}, chat: [] };
  const slots = V.planSlots(state.profile);
  ui.planLast = text; ui.planText = ""; ui.planError = "";
  if (!retryText) state.mealPlan.chat.push({ role: "user", text });
  simulate("planner", online => {
    if (!online) { ui.planError = "Couldn't update the plan. Try again."; return; }
    const turn = V.planAgreed(V.plannerTurn(text, slots, { plan: state.mealPlan, targets: V.planTargets(state, ui), logged: V.planLogged(state) }),
      state.mealPlan, slots);
    const offer = V.planOffer(state.mealPlan, turn.skipped);
    const earlier = state.mealPlan.chat.map(m => m.offer ? { ...m, offer: m.offer.filter(id => !(offer.offer || []).includes(id)) } : m);
    state.mealPlan = { ...V.mergePlan(state.mealPlan, turn.changes, V.today, turn.skipped), chat: [...earlier, { role: "assistant", text: turn.reply, ...offer }] };
    ui.planUpdated = turn.updated;
    delete ui.planLast;
    setTimeout(() => { if (ui.page === "mealPlan") scrollToLatest(); });
  });
  draw();
}
// MP-65: add each slot's turn to today's chat; returns the first new proposal's message index, or -1.
function addPlannedMeals(slots) {
  const chat = V.planTodayChat(state);
  if (!chat) return -1;
  let first = -1;
  for (const slot of slots) {
    const built = V.planSlotProposal(state, slot);
    if (!built) continue;
    chat.messages.push({ role: "user", text: built.text, date: V.today, time: new Date().toTimeString().slice(0, 5) },
      { role: "assistant", text: "From your meal plan", proposal: built.proposal });
    if (first < 0) first = chat.messages.length - 1;
  }
  return first;
}
function simulate(operation, complete, scope = null) {
  if (ui.busy) return;
  ui.busy = { operation, scope };
  const mode = ui.mode;
  // CL-26: the fixture shortens 15 seconds and 4 minutes so both states can be seen.
  const stuck = operation === "chat" && mode === "stuck-reply";
  if (stuck) { const current = ui.busy; setTimeout(() => { if (ui.busy === current) { current.slow = true; draw(); } }, 1500); }
  serviceTimer = setTimeout(() => {
    delete ui.busy;
    complete(mode !== "offline", mode);
    persist();
    if (operation === "chat" && scope?.id) ui.followPending[scope.id] = true;
    draw();
    if (operation === "chat" && ui.page === "foodChat") scrollToLatest();
    if (ui.modal) focusOverlay();
  }, mode === "offline" && ["chat", "planner"].includes(operation) ? 0 : stuck ? 4000 : mode === "slow-response" ? 2000 : 550);
}
function scrollToLatest() {
  const body = app.querySelector(".body");
  if (!body || ui.modal) return;
  const behavior = matchMedia("(prefers-reduced-motion: reduce)").matches ? "instant" : "smooth";
  body.scrollTo({top:body.scrollHeight, behavior});
}
function resumeDayFollow() {
  if (ui.page !== "day") return;
  ui.dayFollow[state.dayChat] = true;
  ui.followPending[state.dayChat] = true;
}
function bindDayFollow(body, button, id) {
  let last = body.scrollTop;
  let touchY = null;
  const atEnd = () => body.scrollHeight - body.clientHeight - body.scrollTop <= 2;
  const update = () => { button.hidden = !V.showJumpToLatest(ui.dayFollow[id] !== false, !atEnd(), !ui.modal); };
  const pause = () => {
    ui.dayFollow[id] = false;
    body.scrollTo({top:body.scrollTop, behavior:"instant"});
    update();
  };
  body.addEventListener("wheel", event => { if (event.deltaY < 0) pause(); }, {passive:true});
  body.addEventListener("touchstart", event => { touchY = event.touches[0]?.clientY ?? null; }, {passive:true});
  body.addEventListener("touchmove", event => {
    const y = event.touches[0]?.clientY;
    if (touchY != null && y != null && y > touchY + 3) pause();
    touchY = y ?? null;
  }, {passive:true});
  body.addEventListener("keydown", event => {
    if (["ArrowUp", "PageUp", "Home"].includes(event.key)) pause();
  });
  body.addEventListener("scroll", () => {
    const next = body.scrollTop;
    ui.dayScroll[id] = next;
    if (next !== last) ui.dayFollow[id] = V.chatFollowAfterScroll(ui.dayFollow[id] !== false, next < last, atEnd());
    last = next;
    update();
  }, {passive:true});
  update();
}
function recoverPreviewTurns(chats) {
  for (const chat of chats) {
    const last = chat.messages.at(-1);
    if (chat.pending && last?.role === "user") {
      last.unanswered = true;
      last.failure = "interrupted";
    }
    delete chat.pending;
    delete chat.problem;
  }
}
function finishReply(messages, message, response) {
  messages.splice(messages.indexOf(message), 1);
  delete message.failure;
  delete message.unanswered;
  messages.push(message, { role: "assistant", date: V.today, time: new Date().toTimeString().slice(0, 5), ...response });
}
function reply(chat, message) {
  // FU-11: a retry changes what is still logged; with nothing left it does not go.
  const attached = message.change && V.changeStrip(message.change, state.foodLog);
  if (attached?.gone) { message.failure = "entry_gone"; return; }
  if (!V.hasUsableCredits(ui)) { message.failure = "no_credits"; return; }
  simulate("chat", (online, mode) => {
    delete message.stoppedText;
    if (!online) { message.failure = "network"; return; }
    if (mode === "stuck-reply") { message.failure = "interrupted"; message.stoppedText = "Two rotis and a bowl of dal come to"; return; }
    if (mode === "key-rejected") { message.failure = "auth"; return; }
    if (mode === "claude-follow-up") {
      // UL-01: one completed lookup response uses tokens before the follow-up loses its connection.
      addUsage("Chat");
      message.failure = "network";
      return;
    }
    const result = attached ? V.attachedReply(message.text, attached.ids, state) : responseTo(message.savedFoodRequest || message.correction || message.text,
      message.photos || (message.photo ? [message.photo] : []), chat, state, message.targetId, mode);
    // DH-35b: the same rule as the app, once, as the card is first shown.
    if (result.proposal) result.proposal = V.addMissingDrinks(result.proposal,
      { message: message.text, library: state.foods, replaced: result.supersedes?.proposal });
    if (result.supersedes) {
      result.supersedes.proposal.resolution = "superseded";
      delete result.supersedes;
    }
    // LT-07, LT-21: a food from memory makes no lookup, so it shows none.
    if (result.proposal?.foods?.length && !result.steps) result.steps = result.proposal.foods
      .filter(food => food.source === "my_food").map(() => "Checked your saved foods");
    finishReply(chat.messages, message, result);
    addUsage("Chat");
    if (result.opened) result.opened.page === "scanner" ? open("scanner", { origin: "day" })
      : go(result.opened.page, result.opened.page === "foodLog" ? { date: V.chatFoodDay(chat) } : {});
  }, chat);
  ui.busy.message = message;
}
// LR-14, LR-18: an invented pack read in steps, with the second look for its name.
function captureFood(message) {
  const busy = ui.busy = { operation: "chat", scope: ui.foodMessages, message };
  const offline = ui.mode === "offline";
  const show = step => {
    const before = V.captureRows({ ...ui.draft, ...busy.capture.food }, busy.capture);
    busy.capture = { ...step, phone: [...new Set([...(message.phoneRead || []), ...step.phone])], before };
    message.phoneRead = busy.capture.phone;
    draw();
    scrollToLatest();
  };
  busy.capture = { phone: message.phoneRead || [], phoneDone: false };
  delete message.failure;
  const finish = () => {
    delete ui.busy;
    if (offline) message.failure = "network";
    else {
      delete message.phoneRead;
      ui.draft = { ...V.product, ...ui.draft, name: "Invented oat crackers", brand: "Invented Foods", size: "200 g", source: "label_photo", code: "4006381333931" };
      finishReply(ui.foodMessages, message, { text: "I prepared a saved food draft. Review the reference portion and nutrient values." });
      addUsage("My Foods");
    }
    persist();
    draw();
    scrollToLatest();
  };
  const steps = offline ? V.captureSteps.slice(0, 2) : V.captureSteps;
  const next = index => { serviceTimer = setTimeout(() => {
    if (ui.busy !== busy) return;
    if (index === steps.length) finish(); else { show(steps[index]); next(index + 1); }
  }, ui.mode === "slow-response" ? 2000 : 900); };
  next(0);
}
function replyFood(message) {
  if (!V.hasUsableCredits(ui)) { message.failure = "no_credits"; return; }
  if (message.photos?.includes(V.labelSample) && !ui.sourceFood) { captureFood(message); return; }
  simulate("chat", (online, mode) => {
    delete message.stoppedText;
    if (!online) { message.failure = "network"; return; }
    if (mode === "stuck-reply") { message.failure = "interrupted"; message.stoppedText = "Two rotis and a bowl of dal come to"; return; }
    if (mode === "key-rejected") { message.failure = "auth"; return; }
    if (mode === "claude-follow-up") {
      addUsage("My Foods");
      message.failure = "network";
      return;
    }
    const text = message.text;
    if (ui.sourceFood) {
      const draft = entryFoodDraft(ui.sourceFood, text);
      if (draft) ui.draft = draft;
      finishReply(ui.foodMessages, message, { text: draft ? "Review the reference portion and scaled nutrients." : "What is the weight or volume of the reference portion?" });
      addUsage("My Foods");
      return;
    }
    if (/\b(?:which|choose)\b.*\b(?:pack|size)\b/i.test(text)) {
      finishReply(ui.foodMessages, message, { choice: { question: "Which pack size should I use?", multi: false, options: [
        { label: "250 g pack", value: "250g" }, { label: "500 g pack", value: "500g" }
      ] } });
      addUsage("My Foods");
      return;
    }
    const labelPhoto = ui.data.catalogBarcode && message.photos.length;
    if (labelPhoto) ui.data.catalogPhotoReady = true;
    const previous = labelPhoto ? { ...V.product, code: ui.data.catalogBarcode, source: "label_photo" }
      : ui.draft || (message.photos.length || /oats/i.test(text) ? V.product : {});
    const name = text.match(/^(?:add|save|create)\s+([^,.:]+)/i)?.[1];
    ui.draft = { ...previous, id: ui.data.id || previous.id, name: name || previous.name || text.split(/[,.]/)[0].slice(0, 72) };
    const portion = /(\d+(?:\.\d+)?)\s*(g|grams?|ml|serving|bowl|piece)\b/i;
    const serving = text.match(new RegExp("\\bto\\s+" + portion.source, "i")) || text.match(portion);
    if (serving) {
      ui.draft.amount = Number(serving[1]);
      ui.draft.unit = /^gram/i.test(serving[2]) ? "g" : serving[2].toLowerCase();
    }
    const labels = { kcal: "kcal|calories", p: "g protein", c: "g carbs?", f: "g fat", fiber: "g fib[er][er]" };
    for (const [key, label] of Object.entries(labels)) {
      const match = text.match(new RegExp("(\\d+(?:\\.\\d+)?)\\s*(?:" + label + ")\\b", "i"));
      if (match) ui.draft[key] = Number(match[1]);
    }
    const needed = [!ui.draft.amount && "reference portion", ...V.coreNutrients.slice(0, 4).filter(([key]) => ui.draft[key] == null).map(([, label]) => label)].filter(Boolean);
    finishReply(ui.foodMessages, message, {
      text: needed.length ? "What are the " + needed.join(", ") + " for this food?" : "I prepared a saved food draft. Review the reference portion and nutrient values."
    });
    addUsage("My Foods");
  }, ui.foodMessages);
  ui.busy.message = message;
}
function send(answer) {
  if (ui.busy) return;
  const text = answer?.labels.join(", ") ?? value(ui.composer);
  const photos = answer ? [] : ui.photos;
  const change = answer || ui.page !== "day" ? null : V.changeStrip(ui.change, state.foodLog);
  if (V.composerSendReason(!ui.busy, false, Boolean(text || photos.length), change?.gone)) return;
  const issue=V.photoIdentityIssue(photos,ui.page==="foodChat"?ui.data.catalogBarcode:null);
  if(issue){ui.labelHint=issue+" Your draft is unchanged.";ui.error="";return;}
  ui.labelHint="";
  const editor = !answer && !change && ui.page === "day" ? V.labelEditor(text, photos) : null;
  if (editor) {
    open("localLabel", { editor, chatId:state.dayChat });
    ui.modal.draft = {...editor};
    return;
  }
  if (!V.hasUsableCredits(ui)) {
    // HA-71: a "Not enough credits" sheet; the draft and photos stay in the composer.
    ui.error = "";
    open("noCredits");
    return;
  }
  if (ui.mode === "storage-full") { ui.error = photos.length ? V.storageFull.photo : V.storageFull.save; return; }
  ui.error = "";
  const message = { role: "user", text, photos, date: V.today, time: new Date().toTimeString().slice(0, 5), unanswered: true };
  if (answer?.choice.correction) Object.assign(message, { correction: answer.choice.correction, targetId: Number(answer.values[0]) });
  if (answer?.choice.savedFoodRequest) Object.assign(message, { savedFoodRequest: answer.choice.savedFoodRequest, targetId: Number(answer.values[0]) });
  if (change) message.change = { ids: change.ids, title: change.title }; // FU-09
  if (!answer) {
    ui.composer = "";
    ui.change = null;
    ui.photos = ui.page === "day" ? (ui.remainingPhotos || []) : [];
    if(ui.page === "day") { ui.remainingPhotos = []; if(!ui.photos.length)ui.referenceText=""; }
  }
  const messages = ui.page === "foodChat" ? ui.foodMessages : day().messages;
  if (answer) answer.choice.answer = answer.values;
  // SK-45: sending a later message closes an open choice card.
  for (const earlier of messages) {
    if (earlier.choice && !earlier.choice.answer) Object.assign(earlier.choice, { answer: [], typed: true });
    // LT-16: a new message while the search card waits counts as Not now.
    if (earlier.webSearch?.state === "ready") earlier.webSearch.state = "dismissed";
  }
  if (!answer) removeReplaced(messages);
  messages.push(message);
  resumeDayFollow();
  if (ui.page === "foodChat") {
    replyFood(message);
    return;
  }
  reply(day(), message);
}
// FR-07: the corrected message is sent, so the unanswered one it replaces goes; an answered one never does.
function removeReplaced(messages) {
  const index = messages.indexOf(ui.replaces);
  if (index >= 0 && messages[index].unanswered) messages.splice(index, 1);
  ui.replaces = null;
}
// FU-07, FR-07: my message goes back to the composer; a draft already there is asked about first.
function editMessage(index, editor, confirmed) {
  const message = (editor ? ui.foodMessages : day().messages)[index];
  if (ui.busy || message?.role !== "user") return;
  if (!confirmed && (value(ui.composer) || ui.photos.length || ui.remainingPhotos?.length)) { open("replaceDraft", { index, editor }); draw(); return; }
  if (ui.modal) close(true);
  const kept = V.changeStrip(V.shownChange(message), state.foodLog);
  Object.assign(ui, { change: kept && !kept.gone ? kept : null, composer: V.ownWords(message), photos: [...(message.photos || [])], remainingPhotos: [], referenceText: "", labelHint: "", replaces: message.unanswered ? message : null });
  draw();
  app.querySelector('textarea[name="composer"]')?.focus();
}
// LT-12: Search runs once; the reply then carries the cited row. Not now answers from memory, free.
function answerWebSearch(index, searched) {
  const chat = day(), card = chat.messages[index]?.webSearch;
  if (ui.busy || card?.state !== "ready") return;
  if (searched && ui.mode === "offline") return;
  if (!V.hasUsableCredits(ui)) { open("noCredits"); return; }
  card.state = searched ? "done" : "dismissed";
  const message = { role: "user", text: searched ? "Search the web" : "Not now", date: V.today,
    time: new Date().toTimeString().slice(0, 5), unanswered: true };
  chat.messages.push(message);
  resumeDayFollow();
  simulate("chat", online => {
    if (!online) { message.failure = "network"; return; }
    if (searched) addUsage("Chat");
    const found = V.webSearchReply(card, searched);
    found.proposal = V.addMissingDrinks(found.proposal, { message: message.text, library: state.foods });
    finishReply(chat.messages, message, found);
    addUsage("Chat");
  }, chat);
  ui.busy.message = message;
}
function setNutrients(food, base, changes) {
  for (const [key, label, , max] of V.nutrients) {
    const input = changes[key] ?? base[key];
    if (!value(input)) { delete food[key]; continue; }
    const parsed = amount(input);
    if (!Number.isFinite(parsed) || parsed < 0 || parsed > max) {
      notify(label + " is outside the supported range."); return false;
    }
    food[key] = parsed;
  }
  return true;
}
function upsert(list, item) {
  if (!item.id) item.id = nextId();
  const index = list.findIndex(row => row.id === item.id);
  if (index < 0) list.push(item);
  else list[index] = item;
}
function proposalAt(chat, index) {
  return index == null ? chat.proposal : chat.messages[index]?.proposal;
}
function saveReview(source, index, shareWeb = false, onCard = null) {
  const chat = day();
  const message = index == null ? chat : chat.messages[index];
  const pending = source === "chat" ? proposalAt(chat, index) : ui.review;
  const blocked = V.reviewSaveReason(pending, state.foodLog, Boolean(ui.busy), day());
  if (blocked) { if (onCard) onCard(blocked); else ui.modal.error = blocked; return; }
  const previous = structuredClone(state);
  const writesNutrition = state.settings.nutrition && !ui.busy;
  const saved = { foods: [], drinks: [], edits: [] };
  const foodIds = [];
  const packagedOutcomes = [];
  for (const [foodIndex, food] of pending.foods.entries()) {
    const { before, capture, ...values } = food;
    const packaged = before ? null : V.capturedSave(food, state.foods, state.settings);
    if (packaged?.food) upsert(state.foods, packaged.food);
    // MF-18: the logged row keeps what the chat read, for a later Save to My Foods.
    if (!before && capture?.label) values.labelCapture = capture;
    let outcome;
    if (packaged) {
      outcome = {...packaged.outcome};
      packagedOutcomes.push(outcome);
      // PK-09/PK-10: only a saved or matched food is linked; an incomplete or ambiguous one is not.
      if (["created", "matched", "different"].includes(outcome.state))
        values.myFoodId = outcome.savedId ?? state.foods.find(f => f.name === outcome.name && f.brand === values.brand)?.id;
      if (outcome.state === "different") values.captureDifferent = true;
    }
    const item = { ...values, version: (values.version || 0) + 1, synced: false, syncError: "Health Connect permission not granted" };
    if (pending.planLink) item.fixturePlanLink = {...pending.planLink};
    upsert(state.foodLog, item);
    if (outcome) outcome.entryId = item.id;
    foodIds[foodIndex] = item.id;
    if (before) {
      saved.edits.push({ id: item.id, name: item.name, kcal: item.kcal, previousKcal: before.kcal });
      const drink = state.drinks.find(row => row.foodEntryId === item.id);
      if (drink) Object.assign(drink, { date: item.date, time: item.time,
        amount: item.unit.toLowerCase() === "ml" && item.amount !== before.amount ? item.amount : drink.amount });
    } else saved.foods.push(item.id);
  }
  for (const drink of pending.drinks) {
    const { foodIndex, remember, ...rest } = drink;
    const item = { ...rest, synced: false };
    // DH-36, DH-39: the drink links to its food; Remember for this food sets the saved food On.
    if (foodIndex != null && foodIds[foodIndex]) {
      item.foodEntryId = foodIds[foodIndex];
      const savedFood = state.foods.find(f => f.id === pending.foods[foodIndex].myFoodId);
      if (savedFood && savedFood.countsInHydration == null && remember !== false) savedFood.countsInHydration = true;
    }
    if (state.settings.syncDrinks) item.syncError = "Health Connect sync pending";
    else delete item.syncError;
    upsert(state.drinks, item);
    saved.drinks.push(item.id);
  }
  if (pending.saveFood) saveProduct(pending.saveFood);
  const written = [...saved.foods, ...saved.edits.map(edit => edit.id)];
  const count = written.length + saved.drinks.length;
  if (source === "chat") {
    message.saved = saved;
    if (packagedOutcomes.length) message.packagedOutcomes = packagedOutcomes;
    delete message.proposal;
    const foodKey = food => V.folded([food.name, food.brand, food.size].filter(Boolean).join(" "));
    const seen = new Set(chat.messages.flatMap(turn => (turn.suggestions || []).map(suggestion => suggestion.key)));
    const savedKeys = new Set(state.foods.map(foodKey));
    message.suggestions = saved.foods.flatMap(id => {
      const food = state.foodLog.find(item => item.id === id);
      const key = foodKey(food);
      const repeats = state.foodLog.filter(item => V.folded(item.name) === V.folded(food.name)).length;
      if (food.source === "my_food" || food.myFoodId != null || seen.has(key) || savedKeys.has(key) ||
          !V.coreNutrients.slice(0, 4).every(([nutrient]) => food[nutrient] != null) ||
          (!value(food.brand) && repeats < 3)) return [];
      seen.add(key);
      return [{ id, key }];
    });
  }
  try {
    if (["review-save-failure", "storage-full"].includes(ui.mode)) throw new Error("Preview storage rejection");
    localStorage.setItem(storageKey, JSON.stringify(state));
    ui.storageWarning = false;
  } catch {
    state = previous;
    const full = ui.mode === "storage-full" && V.storageFull.save;
    if (onCard) onCard(full || "Couldn't complete that action. Try again.");
    else ui.modal.error = full || "Couldn’t save to Ahaarly. Your review is still open. Try again.";
    return;
  }
  const healthValues = ui.review?.healthValues;
  ui.review = null;
  close(true);
  const drinkWrites = state.settings.syncDrinks ? saved.drinks : [];
  if (healthValues) state.foodLog.filter(f => written.includes(f.id)).forEach(f => { f.synced = true; delete f.syncError; }); // HC-21: nothing is written there.
  else if ((writesNutrition && written.length) || drinkWrites.length) syncLog(writesNutrition ? written : [], drinkWrites);
  notify(shareWeb ? "Entry saved locally. Sample catalog review requested."
    : count === 1 ? "Entry saved locally" : count + " entries saved locally");
  return true;
}
function syncLog(ids, drinkIds = []) {
  if (ui.busy) return;
  const foods = state.foodLog.filter(food => ids.includes(food.id) && !food.synced);
  const removals = (state.pendingRemovals || []).filter(food => ids.includes(food.id));
  const targets = foods.map(food => ({ id: food.id, removal: false })).concat(removals.map(food => ({ id: food.id, removal: true })));
  const logDate = ui.page === "foodLog" ? state.date : null;
  if (logDate) ui.foodLogRetry = { date: logDate, pending: true };
  ui.foodWrites = foods.map(food => food.id);
  ui.foodRemovals = removals.map(food => food.id);
  simulate("foodSync", (online, mode) => {
    online = online && mode !== "health-unavailable" && mode !== "health-busy";
    const canWrite = online && state.settings.nutrition;
    const reason = !state.settings.nutrition ? "Health Connect permission not granted" : mode === "health-busy" ? V.HEALTH_BUSY : "Couldn't sync to Health Connect";
    for (const food of foods) {
      food.synced = canWrite;
      if (canWrite) delete food.syncError; else food.syncError = reason;
    }
    for (const drink of state.drinks.filter(drink => drinkIds.includes(drink.id))) {
      drink.synced = online && state.settings.syncDrinks;
      if (drink.synced) delete drink.syncError;
      else drink.syncError = "Couldn't sync to Health Connect";
    }
    if (canWrite) state.pendingRemovals = (state.pendingRemovals || []).filter(food => !ids.includes(food.id));
    else removals.forEach(food => { food.syncError = !state.settings.nutrition || mode === "health-busy" ? reason : "Couldn't remove from Health Connect"; });
    delete ui.foodWrites;
    delete ui.foodRemovals;
    const result = V.foodLogRetryResult(targets, state.foodLog, state.pendingRemovals || []);
    if (mode === "health-busy") result.message = V.HEALTH_BUSY + " " + result.remaining + (result.remaining === 1 ? " entry is left." : " entries are left.");
    if (logDate) ui.foodLogRetry = { date: logDate, ...result, pending: false };
    else {
      const drinkFailures = drinkIds.filter(id => !state.drinks.some(drink => drink.id === id && drink.synced)).length;
      notify(drinkFailures ? "Some drinks still need Health Connect sync." : targets.length ? result.message : online ? "Updated Health Connect" : "Couldn't update Health Connect");
    }
  });
}
function saveProduct(food) {
  const existing = V.savedFoodFor(state.foods, food);
  const { id, meal, time, date, synced, syncError, low, ...reference } = food;
  upsert(state.foods, { ...reference, id: existing?.id || id });
}
function review(foods, drinks = [], saveFood) {
  ui.review = { foods, drinks, saveFood };
  close(true);
  open("review", { source: "manual" });
}
// DH-46: the + menu writes into the open chat; other entry points into the chat of the drink's own date (NC-05).
function addDrinkTurn(drink, chosenTime, inOpenChat) {
  const chat = inOpenChat ? day() : state.chats.find(c => c.date === drink.date) || newChat(drink.date);
  chat.messages.push(...V.drinkTurnMessages(drink, chosenTime, V.today, clockNow()));
}
function clockNow() { return new Date().toTimeString().slice(0, 5); }
// DH-45: the water reminder tap lands in today's chat with the sheet over it, once I am signed in and
// set up. A tap made before that waits.
let waterTapPending = false;
let sharePending = [];
const readyForWaterTap = () => state.signed && !ui.termsGate && !state.previewRequiredTermsVersion
  && ui.page !== "signIn" && ui.page !== "onboarding" && (!state.onboarding || state.onboarding.finished);
function waterReminderTap() {
  waterTapPending = true;
  openPendingWaterTap();
}
function openPendingWaterTap() {
  if (!waterTapPending || !readyForWaterTap()) return;
  waterTapPending = false;
  if (ui.modal) close(true);
  state.dayChat = todayChat().id;
  switchTab("day", {}, true);
  open("editDrink", { date: V.today, chat: true });
  draw();
}
function openTodayChat() {
  if (ui.modal) close(true);
  state.dayChat = todayChat().id;
  switchTab("day", {}, true);
}
// NV-18: opens its screen and does nothing else; forgotten when the app can't open its chat.
function openShortcut(name) {
  if (!name || !readyForWaterTap() || ui.busy) return;
  openTodayChat();
  if (name === "Take photo") open("pickPhoto", { target: "composer", mode: "camera" });
  if (name === "Scan barcode") open("scanner", { origin: "day" });
  if (name === "Add water") open("editDrink", { date: V.today, chat: true });
  draw();
  if (name === "Log food") document.querySelector("#app .composer textarea")?.focus();
}
// DC-19: joins today's draft; nothing is sent.
function shareIn(what) {
  if (!what) return;
  sharePending.push(what === "text" ? { text: "Paneer tikka from the canteen" } : what === "bad" ? { refused: true }
    : { photos: Array(Number(what)).fill(samplePhoto) });
  if (readyForWaterTap()) takeShare();
}
function takeShare() {
  const items = sharePending;
  if (!items.length || !readyForWaterTap() || ui.busy) return;
  sharePending = [];
  openTodayChat();
  const joined = V.shareInto({ composer: ui.composer, photos: ui.photos, remainingPhotos: ui.remainingPhotos }, items);
  ui.composer = joined.composer;
  ui.photos = joined.photos;
  draw();
  if (joined.message) notify(joined.message);
}
// MP-73: Select food posts a local chat turn; the proposal card is the review.
function chosenFoodTime(date) { return date === V.today ? new Date().toTimeString().slice(0, 5) : "12:00"; }
function addChosenFoodTurn(food) {
  const chat = day();
  chat.messages.push(...V.chosenFoodChatTurn({ ...food, id: food.id ?? nextId() }, food.date, food.time, state.foods));
  close(true);
  persist();
  draw();
}
function beginFoodDraft(id, draft = null) {
  if (ui.page === "foodDetail") back(true);
  rememberChatDraft();
  go("foodChat", { id });
  Object.assign(ui, { draft, foodMessages: [], composer: "", photos: [], remainingPhotos:[], referenceText:"", change: null, error: "", labelHint:"", sourceFood: null });
}
function entryFoodDraft(source, input = "") {
  const physical = /^(g|ml)$/i.test(source.unit);
  const equivalent = input.match(/(\d+(?:\.\d+)?)\s*(ml|g)\b/i);
  if (!physical && !equivalent) return null;
  const reference = physical ? Number(equivalent?.[1] ?? 100) : Number(equivalent[1]) / source.amount;
  const eaten = physical ? source.amount : Number(equivalent[1]);
  const unit = physical ? source.unit : equivalent[2];
  const portion = source.brand ? "pack" : /dal|rice|oats/i.test(source.name) ? "bowl" : physical ? unit : source.unit;
  const { id, date, time, meal, synced, syncError, ...food } = V.scaleFood(source, source.amount * reference / eaten, portion);
  return { ...food, name: source.name.replace(/^\d+(?:\.\d+)?\s*(?:ml|g)\s*/i, ""),
    amount: portion === unit ? reference : 1, equivalent: portion === unit ? undefined : reference,
    equivalentUnit: portion === unit ? undefined : unit };
}
// PK-09: the saved food stays as it is until this comparison is saved.
function openSavedComparison(food, existing, entryId, replace = false) {
  open("foodEditor", { id: existing.id, food: V.captureUpdate(food, existing), compare: true, entryId }, replace);
}
function beginFromEntry(source, origin = {}) {
  if (!source) { notify("This item is no longer available."); return; }
  const offer = V.captureSaveOffer(source, state.foods);
  if (offer?.saved) { notify("Already in My Foods"); return; }
  if (offer?.ambiguous) { notify("Several saved foods match; review them in My Foods"); return; }
  if (offer?.existing) { openSavedComparison(offer.food, offer.existing, source.id); return; }
  if (offer) { open("foodEditor", { food: offer.food, capture: true, entryId: source.id, saveOrigin: origin }); return; }
  if (state.foodSession) { open("finishExistingFood"); return; }
  beginFoodDraft(undefined);
  ui.sourceFood = { ...source };
  ui.data.sourceAction = origin;
  const draft = entryFoodDraft(source);
  ui.draft = draft;
  ui.foodMessages.push({ role: "assistant", text: draft ? "Review the reference portion and scaled nutrients."
    : "What is the weight or volume of the logged portion?" });
}
function leaveFoodDraft(saved=false) {
  const next=saved?V.nextProductSession(ui):null;
  back(true);
  state.foodSession = next;
  Object.assign(ui, { foodMessages: [], draft: null, composer: "", photos: [], remainingPhotos:[], referenceText:"", change: null, error: "", sourceFood: null });
  if (ui.page === "day") Object.assign(ui, ui.chatDrafts[state.dayChat]);
}
function snapshot() {
  const { chats, foodLog, foods, drinks, profile, calls, bottleCapacity } = state;
  const preferences = Object.fromEntries(["retention","quickGlassMl","savePackagedFoods","mealPlanSuggestion","theme"].filter(key=>V.validPreviewPreference(key,state.settings[key])).map(key=>[key,state.settings[key]]));
  return { version: 1, chats, foodLog, foods, drinks, profile, calls, bottleCapacity, preferences };
}
// BK-31: the safety copy a restore leaves for 7 days. It holds no photos.
function undoCopy() {
  const copy = structuredClone(snapshot());
  copy.profile.photo = "";
  copy.chats.forEach(chat => chat.messages.forEach(message => { delete message.photo; delete message.photos; }));
  return { at: Date.now(), copy };
}
function prepareRestore(copy, undoing = null) {
  if (V.restoreBlockReason(ui)) { notify(V.restoreBlockReason(ui)); return; }
  if (ui.mode === "storage-full") { notify(V.storageFull.space); return; }
  const records = (rows, valid) => Array.isArray(rows) && rows.every(row => row && Number.isSafeInteger(row.id) && row.id > 0 && valid(row));
  const photo = url => typeof url === "string" && (!url || url === samplePhoto || url === "assets/mark.svg" || url === "assets/demo-meal.webp" || /^data:image\/(?:webp|jpeg|png|gif);base64,/.test(url));
  const food = row => typeof row.name === "string" && typeof row.unit === "string" && isPositive(row.amount)
    && V.nutrients.every(([key]) => row[key] == null || (typeof row[key] === "number" && Number.isFinite(row[key])));
  const message = row => row && ["user", "assistant"].includes(row.role) && (row.text == null || typeof row.text === "string")
    && (row.photo == null || photo(row.photo)) && (row.photos == null || Array.isArray(row.photos) && row.photos.every(photo));
  const valid = copy && (copy.version == null || copy.version === 1)
    && records(copy.chats, chat => typeof chat.title === "string" && (!chat.date || validDate(chat.date))
      && Array.isArray(chat.messages) && chat.messages.every(message)) && copy.chats.length
    && records(copy.foodLog, row => food(row) && validDate(row.date))
    && records(copy.foods, food)
    && records(copy.drinks, row => typeof row.name === "string" && validDrink(row.amount) && validDate(row.date))
    && typeof copy.profile?.name === "string" && photo(copy.profile.photo || "");
  if (!valid) {
    notify("Choose a valid Ahaarly preview backup.");
    return;
  }
  ui.restore = copy;
  ui.exportNote = "";
  ui.restoreUndoing = undoing; ui.restoreNoUndo = false;
  open("restore", {}, true);
  draw();
  focusOverlay();
}
async function imageData(file) {
  if (!file.type.startsWith("image/") || file.type === "image/svg+xml") throw new Error("Unsupported photo");
  const bitmap = await createImageBitmap(file);
  const scale = Math.min(1, 640 / Math.max(bitmap.width, bitmap.height));
  const canvas = el("canvas");
  canvas.width = Math.max(1, Math.round(bitmap.width * scale));
  canvas.height = Math.max(1, Math.round(bitmap.height * scale));
  try {
    canvas.getContext("2d").drawImage(bitmap, 0, 0, canvas.width, canvas.height);
    return canvas.toDataURL("image/webp", 0.75);
  } finally {
    bitmap.close();
  }
}
async function readFiles(key, files) {
  const modal = ui.modal;
  try {
    if (files.some(file => file.size > 10 * 1024 * 1024)) { notify("Choose files under 10 MB."); return; }
    if (key === "backupFile") {
      const copy = JSON.parse(await files[0].text());
      if (ui.modal === modal) prepareRestore(copy);
      return;
    }
    const target = modal?.data.target;
    const photos = await Promise.all(files.slice(0, target === "profile" ? 1 : 4 - ui.photos.length).map(imageData));
    if (ui.modal === modal) dispatch(["setPhotos", target, photos]);
  } catch { notify("Couldn't open the selected file."); }
}
function exportBackup() {
  if (ui.mode === "storage-full") { notify(V.storageFull.space); return; }
  download(JSON.stringify(snapshot(), null, 2), "application/json", "ahaarly-backup-" + V.today + ".json");
  notify("Backup exported");
}
function exportFoodLog(range) {
  if (ui.mode === "storage-full") { notify(V.storageFull.space); return; }
  const days = V.spreadsheetDays(range, V.today, state), text = V.foodLogCsv(state, days);
  if (text.trim().split("\r\n").length < 2) { notify("Nothing is logged in that time."); return; }
  download(text, "text/csv", "ahaarly-food-log-" + days.join("-to-") + ".csv");
  notify("Food log saved as a spreadsheet.");
}
function download(text, type, name) {
  const url = URL.createObjectURL(new Blob([text], { type }));
  const anchor = el("a");
  anchor.href = url;
  anchor.download = name;
  anchor.click();
  setTimeout(() => URL.revokeObjectURL(url), 1500);
}
function lookup(input, data) {
  const code = canonicalBarcode(input);
  if (!code) {
    open("barcode", { ...data, code: input, problem: "Enter a valid 8, 12, 13 or 14 digit barcode." }, true);
    return;
  }
  if (data.changeId) {
    // MF-23: linked on this phone only; no catalog request and nothing shared.
    const problem = V.changeFoodBarcode(state, data.changeId, code);
    if (problem) open("barcode", { ...data, code: input, problem }, true);
    else { close(); notify("Barcode changed"); }
    return;
  }
  const saved = state.foods.find(f => canonicalBarcode(f.code) === code);
  if (saved && !data.recheck && !data.seed) {
    if (data.origin === "foods") go("foodDetail", { id: saved.id, barcodeMatch: true });
    else open("packaged", { ...data, food: saved, saved: true }, true);
    return;
  }
  if (ui.mode === "update-required" && !state.installed) {
    open("barcode", { ...data, code: input, problem: "" }, true);
    return;
  }
  open("barcode", { ...data, code: input }, true);
  const lookupModal = ui.modal;
  simulate("barcode", online => {
    if (ui.modal !== lookupModal) return;
    if (!online) open("barcode", { ...data, code: input, problem: "Couldn't reach the Ahaarly catalog. Try again.", unavailable: true }, true);
    else if (code === canonicalBarcode(V.product.code)) {
      if (data.seed) {
        open("seedAlreadyListed", { product: V.product.name }, true);
        return;
      }
      const linkedCode = data.linked && saved?.id === data.savedId ? saved.code : code;
      const food = { ...V.product, code: linkedCode, id: data.savedId, catalog: true };
      if (data.origin === "foods") open("foodEditor", { barcode: true, catalog: true, food }, true);
      else open("packaged", { ...data, food }, true);
    } else if (data.seed) {
      beginFoodDraft(undefined, { code });
      ui.data.catalogBarcode = code;
      ui.data.seeding = true;
      open("pickPhoto", { target: "composer", mode: "camera" });
    } else open("barcode", { ...data, code: input, missing: true }, true);
  });
}
function handleChatAction(index, target) {
  const entry = day().messages[index]?.action;
  if (!entry || entry.done) return;
  if (entry.type === "copy") {
    if (copyingEntries.has(entry)) return;
    copyingEntries.add(entry);
    copyText(entry.text, () => { entry.done = "Copied"; persist(); draw(); })
      .finally(() => copyingEntries.delete(entry));
    return;
  }
  if (entry.drinkId != null) {
    if (ui.busy) return;
    if (!state.drinks.some(drink => drink.id === entry.drinkId)) { notify("This drink is no longer available."); return; }
    if (entry.type === "drink-remove") open("removeChatDrink", { id: entry.drinkId, item: entry.item, actionIndex: index });
    else { open("editDrink", { id: entry.drinkId, was: entry.was, actionIndex: index }); ui.modal.draft = { ...entry.change }; draw(); }
    return;
  }
  prepareFixtureFoodReview(index, null, false, target);
}
function prepareFixtureFoodReview(index, itemId, dismissing, target = null) {
  if (ui.busy) return;
  const chat = day(), message = chat.messages[index];
  const offer = itemId == null ? message?.action : message?.suggestions?.find(item => item.id === itemId);
  if (!offer || offer.done || offer.dismissed) return;
  const key = V.foodReviewKey(chat.id,index,itemId);
  const issues = ui.foodReviewIssues ||= {};
  delete issues[key];
  const modal = ui.modal;
  simulate("foodReview", (_,mode) => {
    if (ui.page !== "day" || day() !== chat || ui.modal !== modal ||
        (itemId == null ? chat.messages[index]?.action : chat.messages[index]?.suggestions?.find(item => item.id === itemId)) !== offer ||
        offer.done || offer.dismissed) return;
    if (mode === "food-review-failure") {
      issues[key] = dismissing ? "Couldn't confirm dismissal. Try again." : "Couldn't prepare this review. Try again.";
      return;
    }
    if (dismissing) {
      offer.dismissed = true;
      try { localStorage.setItem(storageKey, JSON.stringify(state)); }
      catch (_) { delete offer.dismissed; issues[key] = "Couldn't confirm dismissal. Try again."; }
      return;
    }
    const targets = (itemId == null ? offer.targets || [] : [itemId]).filter(id => state.foodLog.some(food => food.id === id));
    if (!targets.length || target != null && !targets.includes(target)) {
      issues[key] = "This item is no longer available."; return;
    }
    if (target == null && targets.length > 1) { open("chooseEntry", {index,targets}); return; }
    const selected = target ?? targets[0];
    if (itemId == null && offer.type === "remove") open("removeFood", {id:selected,actionIndex:index}, Boolean(modal));
    else beginFromEntry(state.foodLog.find(food => food.id === selected),
      itemId == null ? {actionIndex:index} : {suggestionIndex:index,itemId});
  }, {key,dismissing});

}
const copyingEntries = new WeakSet();
async function copyText(text, done = () => {}) {
  const succeeded = await V.clipboardWriteOutcome(text, navigator.clipboard?.writeText?.bind(navigator.clipboard));
  if (succeeded) { notify("Copied", 1500); done(); }
  else notify("Couldn't copy. Open the message and try again, or select the text yourself.");
}
// LK-24/26: keep the reviewed label and consent open until the fixture write succeeds.
function startCatalogFixtureSave(modal, food, seed, choice) {
  if (ui.modal !== modal || ui.busy || modal.pending) return;
  const feedback = V.catalogConfirmationFeedback(state.settings,seed,null,null);
  if (seed ? choice !== "seed" || !feedback.canShare
      : !["local","off","share"].includes(choice) || choice === "share" && !feedback.canShare ||
        choice === "off" && feedback.localChoice !== "off") return;
  const origin = ui.data.sourceAction;
  const page = ui.page;
  const mode = ui.mode;
  modal.pending = choice;
  modal.error = "";
  draw();
  setTimeout(() => {
    if (ui.modal !== modal || ui.page !== page) return;
    delete modal.pending;
    const result = V.catalogFixtureSave(state,food,choice,seed,mode,origin);
    if (result.error) modal.error = result.error;
    else {
      try {
        localStorage.setItem(storageKey,JSON.stringify(result.next));
        state = result.next;
        close(true);
        if (ui.page === "foodChat") leaveFoodDraft(!seed);
        if (seed) open("scanner",{origin:"foods",seed:true});
        notify(result.message);
      } catch (_) {
        modal.error = "Couldn't save the review in this browser. Your changes are still here; try again.";
      }
    }
    draw();
    if (ui.modal) focusOverlay();
  },350);
}
// MF-16 / UL-05a: acknowledge immediately, commit once, and leave failures retryable.
function startRemovalFixture(modal, action, id) {
  if (ui.modal !== modal || !V.canStartRemoval(modal,action,id,Boolean(ui.busy))) return;
  const page = ui.page, mode = ui.mode;
  modal.pending = true;
  modal.error = "";
  draw();
  setTimeout(() => {
    if (ui.modal !== modal || ui.page !== page) return;
    const result = V.commitRemovalFixture(state,modal,mode,next=>localStorage.setItem(storageKey,JSON.stringify(next)));
    delete modal.pending;
    if (result.error) modal.error = result.error;
    else {
      const foodAt = action === "deleteSaved" ? state.foods.findIndex(food => food.id === id) : -1, food = state.foods[foodAt];
      state = result.next;
      if (action === "deleteSaved" && ui.page === "foodDetail" && ui.data.id === id) back(true);
      else close();
      if (action === "clearUsage") {
        ui.usageCleared = true;
        ui.usageBar = null;
      } else waitWithUndo(result.message, { undo: () => V.undoDeletedFood(state, food, foodAt) });
    }
    draw();
    if (ui.modal) focusOverlay();
  },mode === "slow-response" ? 2000 : 650);
}
// BK-16a: never close the reviewed confirmation until the fixture acknowledges success.
function startDriveActionFixture(modal, action) {
  if (ui.modal !== modal || !V.canStartDriveAction(state,modal,action,Boolean(ui.busy))) return;
  const page = ui.page, mode = ui.mode;
  modal.pending = true;
  modal.error = "";
  draw();
  setTimeout(() => {
    if (ui.modal !== modal || ui.page !== page) return;
    const result = V.commitDriveActionFixture(state,modal,mode,next=>localStorage.setItem(storageKey,JSON.stringify(next)));
    delete modal.pending;
    if (result.next) state = result.next;
    if (result.error) {
      modal.error = result.error;
      ui.backupChecked = false;
    } else {
      ui.backupChecked = false;
      close(true);
      notify(result.message);
    }
    draw();
    if (ui.modal) focusOverlay();
  },mode === "slow-response" ? 2000 : 650);
}
// ST-05b: the confirmation owns the operation until both deletion and cleanup succeed.
function startKeyRemovalFixture(modal) {
  if (ui.modal !== modal || !V.keyRemovalFeedback(state,modal,Boolean(ui.busy)).enabled) return;
  const page = ui.page, mode = ui.mode;
  modal.pending = true;
  modal.error = "";
  draw();
  setTimeout(() => {
    if (ui.modal !== modal || ui.page !== page) return;
    const result = V.commitKeyRemovalFixture(state,modal,mode,next=>localStorage.setItem(storageKey,JSON.stringify(next)));
    delete modal.pending;
    if (result.next) {
      state = result.next;
      ui.keyTestFeedback = null;
    }
    if (result.error) modal.error = result.error;
    else {
      ui.fields.apiKey = "";
      close();
      notify(result.message);
    }
    draw();
    if (ui.modal) focusOverlay();
  },mode === "slow-response" ? 2000 : 650);
}
// GA-L2a: acceptance must be acknowledged before entering the pending account gate.
function startAccountDeletionFixture(modal) {
  if (ui.modal !== modal || !V.accountDeletionFeedback(state,modal,Boolean(ui.busy)).enabled) return;
  const page = ui.page, mode = ui.mode;
  modal.pending = true;
  modal.error = "";
  draw();
  setTimeout(() => {
    if (ui.modal !== modal || ui.page !== page) return;
    const result = V.commitAccountDeletionFixture(state,modal,mode,next=>localStorage.setItem(storageKey,JSON.stringify(next)));
    delete modal.pending;
    if (result.error) {
      modal.error = result.error;
      draw();
      focusOverlay();
      return;
    }
    state = result.next;
    close(true);
    ui = initialUi();
    ui.mode = connections.value;
    if (result.uncertain) ui.error = "";
    else if (result.checkSignIn) ui.error = "Your session is no longer valid. Sign in to check your account status.";
    else ui.page = "deletionReceipt";
    draw();
  },mode === "slow-response" ? 2000 : 550);
}
// FL-18: use the same reviewed target for pending, failure and explicit retry.
function startOrphanRecovery(id,kind,modal=null) {
  if (ui.page!=="foodLog" || ui.busy || ui.orphanRecovery?.pending || modal?.attempt?.pending) return;
  if (kind==="remove" && (ui.modal!==modal || modal?.id!=="removeHealthRecord" || modal.attempt?.id!==id)) return;
  if (kind==="restore" && ui.modal) return;
  const previous=ui.orphanRecovery;
  const retry=previous?.id===id && previous?.day===state.date && previous?.kind===kind && !previous.stale;
  const reviewed=modal ? modal.attempt : retry ? previous : V.orphanAttempt(state,id,kind);
  const issue=V.orphanRecoveryIssue(state,reviewed);
  if (reviewed.stale) return;
  const setAttempt=attempt=>{if (modal) modal.attempt=attempt; else ui.orphanRecovery=attempt;};
  if (issue) {setAttempt({...reviewed,...issue,pending:false});draw();return;}
  const attempt={...reviewed,pending:true,error:""};
  setAttempt(attempt);
  if (modal) delete ui.orphanRecovery;
  const page=ui.page, mode=ui.mode;
  ui.busy={operation:"orphanRecovery"};
  draw();
  setTimeout(()=>{
    if (ui.page!==page || ui.busy?.operation!=="orphanRecovery" ||
        (modal ? ui.modal!==modal || modal.attempt!==attempt : ui.orphanRecovery!==attempt)) return;
    const result=V.commitOrphanRecoveryFixture(state,attempt,mode,next=>localStorage.setItem(storageKey,JSON.stringify(next)));
    delete ui.busy;
    if (result.error) setAttempt({...attempt,...result,pending:false});
    else {
      state=result.next;
      delete ui.orphanRecovery;
      if (modal) close(true);
      notify(result.message);
    }
    draw();
    if (ui.modal) focusOverlay();
  },350);
}
const TERMS_SAMPLE=[
  ["1. About Ahaarly","Ahaarly lets you log food and drink by chatting and saves what you approve to Health Connect. This is sample text for the preview; the real Terms are read from the website copy bundled with the app."],
  ["2. Estimates, not advice","Nutrition figures are estimates produced by AI and label data. They can be wrong. They are general information and are not medical advice. Check anything that matters with a qualified professional."],
  ["3. Who can use it","You must be 18 or older. You sign in with a Google account, and you are responsible for activity on it."],
  ["4. Your data","Your food log, chats and photos stay on your phone and, if you turn on backup, in your own Google Drive. Diagnostics and usage are on by default and can be turned off in Settings."],
  ["5. Credits and vouchers","AI estimates use credits. Credits and vouchers have no cash value and may expire as shown in the app."],
  ["6. Accepting these terms","Acceptance is recorded in the app with the version and time. A material change is shown in the app and must be accepted to keep using the service."],
  ["7. Changes and contact","We may update these Terms. The current version is always available on the website and in the app. Questions can be sent to the address on the website."]
];
function setOnb(next){state.onboarding=ui.onboarding=next;persist();}
// ON-14: the preview's system state is the Health Connect switch and the simulated Drive connection.
const systemFacts=()=>({granted:state.settings.nutrition?["health"]:[],revoked:state.settings.nutrition?[]:["health"],driveConnected:!!state.drive});
function readPermissions(){setOnb(O.systemState(state.onboarding||{...O.start(),step:6,finished:true},systemFacts()));}
function startOnboarding(step=1,facts={}){
  let onb=O.start();
  if(step>1)onb={...onb,step,marks:{terms:"done"}};
  onb=O.preSatisfy(onb,facts);
  ui.onbReaderScroll=0;ui.page="onboarding";ui.history=[];setOnb(onb);enterStep();
}
// HA-48 / LK-80: a redeemed waiting voucher adds a lot, leaves the list and lets the ring sweep up.
function grantWaitingVoucher(voucher){
  const summary=Object.hasOwn(ui,"creditsSummary")&&ui.creditsSummary?ui.creditsSummary:V.creditsFixture(ui.mode);
  const micro=voucher.credits*1e6;
  ui.creditsSummary={...summary,termsAccepted:true,balanceMicro:(summary?.balanceMicro||0)+micro,
    lots:[...(summary?.lots||[]),{initialMicro:micro,remainingMicro:micro}],
    waitingVouchers:V.waitingVouchers(summary).filter(v=>v.id!==voucher.id)};
  return "Voucher redeemed. "+voucher.credits+" credits added.";
}
function enterStep(){
  clearTimeout(ui.onbTimer);
  const onb=ui.onboarding;if(!onb||O.stepKey(onb)!=="credits"||!["new","loading"].includes(onb.credits.state))return;
  // ON-14: a replayed setup says so when the account already holds credits.
  const balance=Object.hasOwn(ui,"creditsSummary")?ui.creditsSummary:V.creditsFixture(ui.mode);
  const available=!!onb.rerun&&(balance?.balanceMicro||0)>=1e6;
  setOnb({...onb,credits:{...onb.credits,state:"loading"}});
  const slow=["credits-unknown","offline","onboarding-credits-slow"].includes(ui.mode);
  ui.onbTimer=setTimeout(()=>{
    const cur=ui.onboarding;if(!cur||O.stepKey(cur)!=="credits"||cur.credits.state!=="loading")return;
    setOnb({...cur,credits:{...cur.credits,state:slow?"unavailable":"loaded",available:!slow&&available}});draw();
  },slow?2600:1200);
}
function onbAdvance(mark){setOnb(O.advance(ui.onboarding,mark));ui.error="";enterStep();}
function onbBack(){
  if(ui.modal){dispatch(["close"]);return;}
  if(ui.busy)return;
  const onb=ui.onboarding;
  if(onb.step===1){open("leaveSetup");return;}
  if(O.canGoBack(onb)){clearTimeout(ui.onbTimer);setOnb(O.goBack(onb));enterStep();}
}
function onbQueueNext(){
  const queue=ui.onbQueue||[];
  if(!queue.length){
    delete ui.onbQueue;close(true);
    if(ui.onbAuto){delete ui.onbAuto;const sum=O.permissionSummary(ui.onboarding,ui.mode!=="health-unavailable");onbAdvance(sum.anyAllowed?"done":"skipped");}
    return;
  }
  const [key,...rest]=queue;ui.onbQueue=rest;
  if(ui.modal)close(true);
  open("sysPermission",{key});
}
function onbAction(id,a,b){
  const onb=ui.onboarding;
  switch(id){
    case "onbTermsRead": if(!onb.terms.read)setOnb({...onb,terms:{...onb.terms,read:true}}); return true;
    case "onbTermsCheck": setOnb({...onb,terms:{...onb.terms,checked:!!a}}); return true;
    case "onbAgree": {
      if(!O.termsFeedback(onb.terms).enabled)return true;
      setOnb({...onb,terms:{...onb.terms,pending:true,error:""}});draw();
      simulate("onbTerms",(online,mode)=>{
        const cur=ui.onboarding;
        if(!online||mode==="terms-acceptance-failure"){setOnb({...cur,terms:{...cur.terms,pending:false,error:"Couldn't record agreement. Check your connection and retry."}});return;}
        state.previewTermsVersion=V.termsVersion;state.signed=true;
        selectChat(todayChat());ui.page="onboarding";
        setOnb({...cur,terms:{...cur.terms,pending:false}});onbAdvance("done");
      });
      return true;
    }
    case "onbLeave": open("leaveSetup"); return true;
    case "onbLeaveConfirm":
      close(true);state.signed=false;delete state.onboarding;ui.onboarding=null;ui.page="signIn";ui.history=[];persist();return true;
    case "onbNext": onbAdvance("done"); return true;
    case "onbAsk": ui.onbQueue=[];open("sysPermission",{key:a}); return true;
    case "onbAllowAll": ui.onbQueue=O.permissionQueue(onb,ui.mode!=="health-unavailable");ui.onbAuto=true;onbQueueNext(); return true;
    case "onbPermission":
      // ON-06: the one Health Connect request covers every type, so the Settings switches that depend on it turn on
      // (nutrition write, reads, hydration write, and sharing with Claude); the row says so and Settings can turn any off.
      // ON-14: a grant from Settings > Permissions does the same. A row only asks while Health Connect is not allowed,
      // so this is always a new grant.
      if(a==="health"&&b)for(const key of O.HEALTH_SWITCHES)state.settings[key]=true;
      setOnb(O.answer(onb,a,b));onbQueueNext(); return true;
    case "onbPermissionsDone": onbAdvance(O.permissionSummary(onb,ui.mode!=="health-unavailable").anyAllowed?"done":"skipped"); return true;
    case "onbSystemSettings": notify("Opens the system settings for this permission in the app."); return true;
    case "onbRunAgain": {
      ui.onbReaderScroll=0;ui.page="onboarding";ui.history=[];ui.data={};
      setOnb(O.runAgain(onb,systemFacts()));enterStep(); return true;
    }
    case "onbGetHealth": notify("Opens the Health Connect page in Google Play."); return true;
    case "onbSkip": onbAdvance("skipped"); return true;
    case "onbDrive":
      close(true);
      if(!a)return true;
      setOnb({...onb,backup:{state:"busy",error:""}});
      simulate("onbDrive",(online,mode)=>{
        const cur=ui.onboarding;
        if(!online){setOnb({...cur,backup:{state:"new",error:"Couldn't connect to Google Drive. Check your connection and retry."}});return;}
        // ON-07: consent connects Drive for the whole app, so Settings shows the same thing.
        state.drive=true;state.drivePaused=false;state.driveError=null;
        setOnb({...cur,backup:{state:mode==="onboarding-backup-found"?"found":"on",error:""}});
      });
      return true;
    case "onbRestore": simulate("onbRestore",online=>{const cur=ui.onboarding;
      if(!online){setOnb({...cur,backup:{state:"found",error:"Couldn't restore. Check your connection and retry."}});return;}
      setOnb({...cur,backup:{state:"restored",error:""}});}); return true;
    case "onbFresh": setOnb({...onb,backup:{state:"on",error:""}}); return true;
    case "onbRedeem": {
      const code=String(ui.modal?.draft?.code||"").trim();const waiting=ui.modal?.data?.voucher;if(!code&&!waiting)return true;
      close(true);
      simulate("onbRedeem",online=>{const cur=ui.onboarding;
        if(!online){notify("Couldn't redeem. Check your connection and retry.");return;}
        if(waiting)grantWaitingVoucher(waiting);
        // BL-11: the later of a purchase and a voucher decides the line, so a voucher clears purchased.
        setOnb({...cur,credits:{...cur.credits,state:"loaded",redeemed:true,purchased:false}});});
      return true;
    }
    case "onbDone": onbAdvance(a); return true;
    case "onbFinish": setOnb(O.finish(onb));ui.page="day";ui.history=[];ui.data={};
      selectChat(todayChat()); return true;
  }
  return false;
}
function finishPreviewSignIn() {
  delete state.deletionCheckRequired;
  delete state.deletionCheckFixtureAccepted;
  state.signed=true;
  selectChat(todayChat());
  if(state.onboarding&&!state.onboarding.finished&&state.onboarding.step>1){
    // ON-02: signing in again after signing out of the setup resumes the same step.
    ui.page="onboarding";ui.history=[];ui.onboarding=state.onboarding;enterStep();
  } else if(!state.onboarding?.finished){
    // ON-13: an install that is already signed in sees the setup once, starting after Terms.
    startOnboarding(2,{granted:state.settings?.nutrition?["health"]:[],driveConnected:!!state.drive,creditsAvailable:false});
  }
}
function declineTermsFixture() {
  if(!ui.termsGate||ui.termsGate.pending)return;
  if(ui.termsGate.kind==="updated"){open("termsDeclined");return;}
  delete ui.termsGate;close(true);ui.error="";
}
function startTermsFixture() {
  const gate=ui.termsGate;if(!V.termsFeedback(gate).enabled)return;
  gate.pending=true;gate.error="";const owner=ui,mode=ui.mode;
  draw();
  const submit=()=> {
    if(ui!==owner||ui.termsGate!==gate)return;
    const result=V.acceptTerms(state,gate,mode,next=>localStorage.setItem(storageKey,JSON.stringify({...next,signed:mode!=="auth-waitlist"})));
    if(result.refresh){gate.refreshed=true;setTimeout(submit,350);return;}
    gate.pending=false;
    if(result.error){gate.error=result.error;draw();focusOverlay();return;}
    state=result.next;delete ui.termsGate;close(true);
    if(mode==="auth-waitlist"){state.signed=false;ui.authFixture="waitlist";}else finishPreviewSignIn();
    persist();draw();if(ui.modal)focusOverlay();
  };
  setTimeout(submit,350);
}
// BL-12 / BL-18 / BL-25: Buy credits refreshes the summary when it opens, then asks the fixture Google
// Play for its prices. Nothing is paid or sent: Google Play and the Ahaarly server are Connections fixtures.
const billingDelay = () => ui.mode === "slow-response" ? 2000 : 550;
const billingPack = id => B.config(ui.creditsSummary).packs?.find(p => p.productId === id) || B.PACKS.find(p => p.productId === id);
function loadBillingPage() {
  const owner = ui.data;
  clearTimeout(owner.priceTimer);
  Object.assign(owner, { phase: "loading", offers: [], removed: [], tapped: null, rowState: null, rowExtra: null, locked: false });
  setTimeout(() => {
    if (ui.data !== owner || owner.phase !== "loading") return;
    // Offline, or credits that never load: the summary refresh fails and no rows show.
    if (!V.creditsFixture(ui.mode)) { clearTimeout(owner.priceTimer); owner.phase = "summaryFailed"; draw(); return; }
    if (!B.offered(ui.creditsSummary, ui.build)) { clearTimeout(owner.priceTimer); owner.phase = "ready"; draw(); return; }
    setTimeout(() => {
      if (ui.data !== owner || owner.phase !== "loading") return;
      clearTimeout(owner.priceTimer);
      owner.offers = B.PLAY_OFFERS.map(o => ({ ...o })); owner.phase = "ready"; draw();
    }, billingDelay());
  }, billingDelay());
  // BL-18: after 10 seconds without prices the page says so and offers Try again.
  owner.priceTimer = setTimeout(() => { if (ui.data === owner && owner.phase === "loading") { owner.phase = "pricesTimeout"; draw(); } }, 10000);
}
function billingBuy(productId) {
  const owner = ui.data;
  if (ui.page !== "buyCredits" || owner.locked) return;
  const model = B.pageModel(ui.creditsSummary, ui.build, owner);
  const row = model.rows.find(r => r.productId === productId);
  if (!row || !row.enabled) return;
  Object.assign(owner, { tapped: productId, rowState: null, rowExtra: null, locked: true });
  if (!model.needsTerms) { billingLaunch(owner, row); return; }
  // BL-14: record the Terms acceptance first; Google Play's sheet opens only after it succeeds.
  owner.rowState = "accepting"; draw();
  setTimeout(() => {
    if (ui.data !== owner) return;
    if (ui.mode === "offline") { owner.locked = false; owner.rowState = "termsFailed"; draw(); return; }
    ui.billingLocal.termsAccepted = true;
    billingLaunch(owner, row);
    draw();
    if (ui.modal) focusOverlay();
  }, billingDelay());
}
function billingLaunch(owner, row) {
  const outcome = B.forLaunch(B.launchCode(ui.mode, ui.billingLocal.owned.map(p => p.productId), row.productId));
  if (outcome === "Ok") {
    owner.rowState = "sheet";
    open("playSheet", { productId: row.productId, title: row.title, validity: row.validityLine, price: row.formattedPrice });
    return;
  }
  if (outcome === "RecoverOwned") {
    // BL-18, BL-20: finish the earlier purchase and show its outcome in the row (for a grant, its receipt).
    // Google Play's sheet is not opened again by itself: the user taps the row again to buy another pack.
    const earlier = ui.billingLocal.owned.find(p => p.productId === row.productId);
    if (!earlier) { owner.locked = false; owner.rowState = "Failed"; return; }
    owner.rowState = "finishing";
    billingSend(owner, earlier);
    return;
  }
  if (outcome === "ProductUnavailable") { owner.removed = [...(owner.removed || []), row.productId]; owner.locked = false; owner.rowState = null; return; }
  owner.locked = false; owner.rowState = outcome;
}
function billingSheet(choice) {
  const owner = ui.data, sheet = ui.modal?.id === "playSheet" ? ui.modal.data : null;
  close(true);
  if (ui.page !== "buyCredits" || !sheet) return;
  // BL-18: closing Google Play's sheet shows nothing and unlocks the rows; focus returns to the tapped row.
  if (choice === "close") { owner.locked = false; owner.rowState = null; return; }
  const purchase = { productId: sheet.productId, state: choice === "later" ? "PENDING" : "PURCHASED", since: new Date().toISOString() };
  // BL-16: a paid purchase stays in the outbox (and owned on Google Play) until the server gives a final answer.
  if (purchase.state === "PURCHASED") ui.billingLocal.owned.push(purchase);
  owner.rowState = "confirming";
  billingSend(owner, purchase);
}
function billingCheckNow(productId) {
  const owner = ui.data;
  if (ui.page !== "buyCredits" || owner.locked) return;
  const purchase = ui.billingLocal.owned.find(p => p.productId === productId);
  if (!purchase) return;
  Object.assign(owner, { tapped: productId, locked: true, rowState: "confirming", rowExtra: null });
  billingSend(owner, purchase);
}
function billingSend(owner, purchase) {
  draw();
  setTimeout(() => {
    const answer = B.serverAnswer(ui.mode, purchase.state, billingPack(purchase.productId));
    const outcome = B.purchaseOutcome(answer.status, answer.body);
    if (!outcome.keep) ui.billingLocal.owned = ui.billingLocal.owned.filter(p => p !== purchase);
    if (outcome.kind === "Granted") ui.billingLocal.grants.push({ micro: outcome.credits * 1e6, expiresAt: outcome.expiresAt });
    // BL-21: the server lists a pending payment until Google Play confirms it.
    if (purchase.state === "PENDING" && !purchase.listed) { purchase.listed = true; ui.billingLocal.pending.push({ productId: purchase.productId, since: purchase.since }); }
    if (ui.data !== owner) { draw(); return; }
    owner.locked = false;
    // A pending payment that Ahaarly could not reach is still pending on Google Play.
    owner.rowState = purchase.state === "PENDING" && outcome.kind === "RetryLater" ? "Pending" : outcome.kind;
    owner.rowExtra = outcome;
    // ON-08: a grant from setup ticks the Credits step like a redeem.
    if (outcome.kind === "Granted" && owner.fromOnboarding && ui.onboarding && O.stepKey(ui.onboarding) === "credits")
      setOnb({ ...ui.onboarding, credits: { ...ui.onboarding.credits, state: "loaded", redeemed: true, purchased: true } });
    draw();
  }, billingDelay());
}
// DC-03, NC-04: the page follows the clock while it stays open. The dates move at once; the open day chat gives
// way to the new one at 00:00 when nothing is under way in it and I have not used it since, or when I come back.
function followClock(moveChat, returned = false) {
  const before = V.today, moved = V.refreshDay();
  if (moved) {
    if (state.date === before) state.date = V.today;
    if (ui.weekDate === before) ui.weekDate = V.today;
    if (day()?.date === before) ui.leavingChat = state.dayChat;
  }
  if (ui.leavingChat != null && (ui.leavingChat !== state.dayChat || day()?.date === V.today)) delete ui.leavingChat;
  const draft = ui.page === "day" ? ui : ui.chatDrafts[state.dayChat];
  if (!moveChat || !state.signed || ui.leavingChat == null || ui.modal || ui.busy || ui.cardSave?.pending ||
    draft?.composer || draft?.photos?.length || draft?.remainingPhotos?.length || draft?.referenceText || draft?.change ||
    !returned && V.usedToday(day())) return moved;
  delete ui.leavingChat;
  if (ui.page === "day") selectChat(todayChat()); else state.dayChat = todayChat().id;
  return true;
}
setInterval(() => { if (followClock(true)) { persist(); draw(); } }, 15_000);
document.addEventListener("visibilitychange", () => { if (!document.hidden && followClock(true, true)) { persist(); draw(); } });
function dispatch(action) {
  followClock(false);
  const [id, a, b, replace] = action;
  // LK-71: the viewer shrinks back into its thumbnail before it closes; nothing redraws meanwhile.
  if (id === "close" && ui.modal?.id === "photo" && shrinkPhoto()) return;
  // BL-25: Escape on the simulated Google Play sheet is its Close.
  if (id === "close" && ui.modal?.id === "playSheet") { billingSheet("close"); draw(); return; }
  // LK-72: choosing a saved food highlights its row and the sheet leaves before the next step.
  // CF-26: the meal follows the moment of the tap, not of the closed sheet.
  if (id === "chooseFood" && ui.modal?.id === "pickFood" && V.canChooseFood(state.foods.find(f => f.id === a)) &&
    leaveSheet([id, a, b, replace || clockNow()], true)) return;
  // LK-77: a sheet closes faster than it opened (200ms, accelerate).
  if (id === "close" && leaveSheet(action)) return;
  if (id === "togglePickerHeight") { ui.pickerExpanded = !ui.pickerExpanded; draw(); return; }
  if (id.startsWith("onb") && ui.onboarding && onbAction(id, a, b)) { draw(); return; }
  const m = ui.modal || { data: {}, draft: {} };
  const data = m.data;
  const draft = m.draft;
  const previousModal = ui.modal?.id;
  if(ui.page==="redeemVoucher"&&ui.data?.voucherBusy&&["back","close","go"].includes(id))return;
  // BL-15 / LK-26: one purchase at a time; rows and Back stay locked until the result shows.
  if(ui.page==="buyCredits"&&ui.data?.locked&&["back","go","tab","open"].includes(id))return;
  if(ui.busy?.operation==="profileSave"){if(id==="back"||id==="close")notify(V.busyReason(ui));return;}
  if(ui.termsGate?.pending){if(id==="back"||id==="close")notify("Wait for agreement to finish.");return;}
  if(ui.termsGate&&!["togglePreviewTerms","acceptPreviewTerms","declinePreviewTerms","open","close","back","signOut","demoAccountDeletion"].includes(id))return;
  if(ui.termsGate&&id==="open"&&!["terms","privacyPolicy","accountDeletion"].includes(a))return;
  if(ui.termsGate&&id==="open"&&a==="accountDeletion"&&m.id!=="termsDeclined")return;
  if (V.accountDeletionLocked(m) || ui.orphanRecovery?.pending || m.id === "removeHealthRecord" && m.attempt?.pending) return;
  if ((["review","webProductReview","shareCatalogProduct","foodEditor","deleteSaved","clearUsage","driveAccount","deleteDrive","removeKey"].includes(m.id) || m.id === "editDrink" && m.data.proposal) && m.pending) return;
  switch (id) {
    case "go": go(a, b); break;
    case "noCreditsRedeem": close(true); go("credits"); break;
    case "noCreditsBuy": close(true); go("buyCredits"); break;
    case "billingBuy": billingBuy(a); break;
    case "billingSheet": billingSheet(a); break;
    case "billingCheckNow": billingCheckNow(a); break;
    case "billingRetryRow": if(ui.page==="buyCredits"&&!ui.data.locked){ui.data.rowState=null;billingBuy(a);} break;
    case "billingReload": if(ui.page==="buyCredits"&&!ui.data.locked)loadBillingPage(); break;
    case "billingRedeem": {
      // UC-34: Redeem voucher outside Credits opens the soonest waiting voucher, else code entry.
      const summary=Object.hasOwn(ui,"creditsSummary")&&ui.creditsSummary?ui.creditsSummary:V.creditsFixture(ui.mode);
      const waiting=summary?.waitingVouchers?.[0];
      // HA-48: a waiting voucher is shown, not redeemed, until Redeem is tapped on its page.
      go("redeemVoucher",{termsAccepted:Boolean(waiting&&summary?.termsAccepted),currentTermsVersion:"2026-12-16",...(waiting&&{voucher:waiting})});
      break;
    }
    case "voucherCode": if(!ui.data?.voucherBusy){delete ui.data.voucher;draw();} break;
    case "tab": switchTab(a, b); break;
    case "toggleVoucherTerms":
      if(ui.page==="redeemVoucher"&&!ui.data?.voucherBusy){ui.data.voucherTermsChecked=!!a;draw();}
      // BL-14: the same Terms panel gates the pack rows on Buy credits.
      if(ui.page==="buyCredits"&&!ui.data?.locked){ui.data.termsChecked=!!a;draw();}
      break;
    case "redeemWaiting": {
      // HA-48: Redeem on a waiting voucher opens the subpage for it; with the Terms accepted the tap is the redemption.
      const summary=Object.hasOwn(ui,"creditsSummary")&&ui.creditsSummary?ui.creditsSummary:V.creditsFixture(ui.mode);
      const accepted=Boolean(summary?.termsAccepted);
      go("redeemVoucher",{termsAccepted:accepted,currentTermsVersion:"2026-12-16",voucher:a});
      if(accepted)dispatch(["redeemVoucher"]);
      break;
    }
    case "redeemVoucher":
      if(ui.page==="redeemVoucher"&&!ui.data?.voucherBusy&&!ui.data?.voucherSuccess&&
        (ui.data?.termsAccepted||ui.data?.voucherTermsChecked)){
        const owner=ui.data;owner.voucherBusy=true;owner.voucherError="";draw();
        setTimeout(()=>{if(ui.page==="redeemVoucher"&&ui.data===owner){
          owner.voucherBusy=false;
          if(owner.voucher&&ui.mode!=="offline"){owner.voucherSuccess=grantWaitingVoucher(owner.voucher);}
          else{owner.voucherError=owner.voucher?"Couldn't redeem the voucher. Retry when online.":"This code can't be used";owner.voucherErrorAt=Date.now();}
          draw();
        }},350);
      }
      break;
    case "back": back(); break;
    case "discardPageChanges": if(m.id==="discardChanges"&&!ui.busy){if(m.data?.profileSignOut){ui.fields={};open("signOut",{},true);}else if(m.data?.profileOverview){close(true);ui.fields={};ui.data={};}else if(m.data?.tabBack){close(true);ui.fields={};backToPreviousTab(true);}else if(m.data?.tab){ui.fields={};switchTab(m.data.tab,m.data.tabData,true);}else if(ui.page==="foodChat")leaveFoodDraft();else back(true);}break;
    case "togglePreviewTerms": if(m.id==="termsAcceptance"&&ui.termsGate)ui.termsGate.checked=!!a;break;
    case "declinePreviewTerms": if(m.id==="termsAcceptance"&&ui.termsGate)declineTermsFixture();break;
    case "acceptPreviewTerms": if(m.id==="termsAcceptance")startTermsFixture();break;
    case "checkAuthFixture": if(ui.authFixture==="waitlist")simulate("authFixture",()=>{ui.error="Still on the simulated waitlist. Try again later.";});break;
    case "restartAuthFixture": if(ui.authFixture==="deleted"){delete ui.authFixture;ui.error="";ui.termsGate=V.termsGate({...state,previewTermsVersion:null});open("termsAcceptance");}break;
    case "confirmRebindFixture": if(ui.authFixture==="rebind"){delete ui.authFixture;finishPreviewSignIn();}break;
    case "open": open(a, b, replace); break;
    case "retryCredits":
      if (["credits-unknown", "offline"].includes(ui.mode)) notify("Couldn't load credits. Check your connection and retry.");
      break;
    case "openChatOptions":
      ui.chatActionId = a.id;
      open("chatOptions", a);
      break;
    case "deleteChat": {
      // LK-102: only a chat with no saved food or drinks goes; the open chat moves to today's.
      const target = state.chats.find(c => c.id === a);
      if (ui.busy || !target || !V.chatDeletable(target)) break;
      state.chats = state.chats.filter(c => c.id !== a);
      if (state.dayChat === a) {
        const today = todayChat();
        state.dayChat = today.id;
        state.date = V.today;
      }
      close(); notify("Chat deleted"); break;
    }
    case "renameFromMenu":
      open("rename", { id: a }, true);
      break;
    case "close": if(m.id==="termsAcceptance"&&ui.termsGate)declineTermsFixture();else if(m.id==="termsDeclined")close();else if (!(m.id === "chooseEntry" && ui.busy?.operation === "foodReview")) close(); break;
    case "signIn":
      if (ui.mode === "update-required" && !state.installed) { close(true); break; }
      close(true);
      ui.error = "";
      simulate("signIn", (online,mode) => {
        if (!online) { ui.error = "Couldn't sign in. Try again."; return; }
        if (state.deletionCheckRequired && state.deletionCheckFixtureAccepted) {
          state.deletionReceipt = {reference:"PREVIEW-DELETION-001",date:V.today};
          delete state.deletionCheckRequired;
          delete state.deletionCheckFixtureAccepted;
        }
        if (state.deletionReceipt) {
          state.signed = false;
          ui.recoveryFixture = true;
          return;
        }
        if(ui.draftDesign||state.previewRequiredTermsVersion){
          if(mode==="auth-deleted"){ui.authFixture="deleted";return;}
          if(mode==="auth-rebind"){ui.authFixture="rebind";return;}
          const gate=V.termsGate(state,mode==="terms-updated"||state.previewRequiredTermsVersion?"updated":"first");
          if(gate&&gate.kind==="first"&&mode!=="auth-waitlist"){startOnboarding(1);return;}
          if(gate){ui.termsGate=gate;open("termsAcceptance");return;}
          if(mode==="auth-waitlist"){ui.authFixture="waitlist";return;}
        }
        finishPreviewSignIn();
      });
      break;
    case "demoAccountDeletion": startAccountDeletionFixture(m); return;
    case "continueDeletionReceipt":
      if (ui.page !== "deletionReceipt" || !state.deletionReceipt) break;
      ui.page = "signIn";
      ui.recoveryFixture = true;
      break;
    case "confirmRecoveryFixture":
      if (ui.busy || !ui.recoveryFixture) break;
      close(true);
      ui.error = "";
      simulate("recoveryFixture", online => {
        if (!online) { ui.error = "Couldn't verify account status. Check your connection and try again."; return; }
        delete ui.recoveryFixture;
        delete state.deletionReceipt;
        state.signed = true;
        selectChat(todayChat());
      });
      break;
    case "exitRecoveryFixture":
      if (!ui.busy) { delete ui.recoveryFixture; ui.error = ""; }
      break;
    case "tickErase": ui.fields.eraseTicked = Boolean(a); break;
    case "eraseData":
      if (ui.page !== "eraseData" || V.eraseBlockReason(ui)) break;
      simulate("erase", () => { dispatch(["resetDemo"]); state.signed = false; persist(); });
      break;
    case "signOutEverywhere": {
      const modal = ui.modal;
      if (modal?.id !== "signOutEverywhere" || modal.pending) break;
      Object.assign(modal, { pending: true, error: "" });
      simulate("account", ok => {
        modal.pending = false;
        if (!ok) { modal.error = "Couldn't sign out your phones. Check your connection and try again."; return; }
        dispatch(["signOut"]);
      });
      break;
    }
    case "signOut":
      state.signed = false;
      clearTimeout(serviceTimer);
      recoverPreviewTurns(state.chats);
      ui = initialUi();
      ui.mode = connections.value;
      break;
    case "resetDemo":
      try { localStorage.removeItem(creditsCacheKey); } catch { /* Preview only. */ }
      clearTimeout(serviceTimer);
      state = V.showcase(V.seed());
      ui = initialUi();
      connections.value = "working";
      if (buildControl) buildControl.value = "play";
      ui.build = "play";
      calorieFixture.value = state.calorieFixture || "";
      if (bodyControlSelect) bodyControlSelect.value = "";
      if (proteinFixtureSelect) proteinFixtureSelect.value = "";
      if (allergenFixtureSelect) allergenFixtureSelect.value = "";
      break;
    // NC-15: today's chat, with the unsent text and photos when it has none of its own.
    case "goToToday": {
      if (ui.busy) break;
      const from = state.dayChat, draft = { ...ui }, chat = todayChat();
      const goes = V.draftGoesToToday(draft, ui.chatDrafts[chat.id]);
      selectChat(chat);
      if (goes) {
        delete ui.chatDrafts[from];
        Object.assign(ui, { composer: draft.composer, photos: draft.photos, remainingPhotos: draft.remainingPhotos || [], referenceText: draft.referenceText || "" });
      }
      break;
    }
    // NC-17: yesterday's card, with its review open; a Select food card is its own review (CF-20).
    case "openUnsaved": {
      const chat = state.chats.find(c => c.id === a), proposal = b == null ? chat?.proposal : chat?.messages[b]?.proposal;
      if (ui.busy || !proposal) break;
      selectChat(chat, b ?? undefined);
      if (!V.isSelectFoodCard(chat.messages[b], proposal)) open("review", { source: "chat", message: b });
      break;
    }
    case "newChat": selectChat(newChat()); break;
    case "selectChat": selectChat(state.chats.find(c => c.id === a), b); break;
    case "openLog": go("foodLog", { date: a, step: true }); break;
    case "openDay": {
      const picked = draft.day ?? a;
      if (!picked || picked > V.today) { draft.problem = "Choose today or a day before it."; break; }
      const chat = state.chats.find(c => c.date === picked) || newChat(picked);
      selectChat(chat);
      break;
    }
    case "openAffectedChat": {
      go("day", { foodLogBack: true });
      selectChat(state.chats.find(c => c.date === a) || newChat(a), undefined, true);
      break;
    }
    case "suggestTitle": {
      if (!V.hasUsableCredits(ui)) { draft.problem = "Not enough credits. Redeem a voucher in Credits."; break; }
      const target = state.chats.find(c => c.id === data.id);
      if (!target) break;
      const modal = ui.modal;
      delete draft.problem;
      simulate("title", online => {
        if (ui.modal !== modal) return;
        if (online) {
          draft.name = target.messages.find(m => m.role === "user" && m.text)?.text.slice(0, 36) || "Meals and notes";
          addUsage("Chat titles");
        } else draft.problem = "Couldn't suggest a title. Try again.";
      });
      break;
    }
    case "rename": {
      const chat = state.chats.find(c => c.id === a);
      if (!value(draft.name)) { if (draft.name === undefined) close(); break; }
      if (chat) chat.title = value(draft.name).slice(0, 80);
      close(); break;
    }
    case "form": draft[a] = b; break;
    case "itemAmount": draft.amount = String(b); draft.chip = a; draft.scale = true; if (replace) draft.unit = replace; break;
    case "setCardMeal": {
      const card = proposalAt(day(), data.message);
      if (!card || ui.busy) break;
      card.foods.filter(food => !food.before).forEach(food => { food.meal = a; });
      close(); break;
    }
    case "formToggle":
      draft[a] = !(draft[a] ?? (a === "scale" || (a==="add"&&m.id==="packaged"&&V.packagedSaveDefault(state.settings))));
      break;
    case "setFluidAttr": draft.countsInHydration = a; break;
    case "addFluidAmount": {
      const target = a == null ? day().proposal : day().messages[a]?.proposal;
      if (!target) break;
      const added = V.addProposalAmount(target, b, draft.amount ?? "");
      if (added.reason) break;
      target.drinks = added.proposal.drinks;
      close(); break;
    }
    case "setFluid": case "rememberFluid": {
      // DH-36, DH-39: the switch changes only this proposal's drink row; Remember is applied when the review saves.
      const target = a == null ? day().proposal : day().messages[a]?.proposal;
      if (!target) break;
      const foodIndex = b, saved = state.foods.find(food => food.id === target.foods[foodIndex]?.myFoodId);
      if (id === "rememberFluid") { const drink = target.drinks.find(d => d.foodIndex === foodIndex); if (drink) drink.remember = replace; break; }
      const next = V.setProposalFluid(target, foodIndex, replace, saved);
      // CF-24b: the Off choice and its volume stay with the card.
      target.drinks = next.drinks; target.removedFluids = next.removedFluids;
      break;
    }
    case "drinkAmount": draft.amountMode = a; if (a === V.glassSize(state.settings)+" mL") draft.amount = V.glassSize(state.settings); break;
    case "period": ui.period = a; ui.weekDate = V.today; break;
    case "weekDate": ui.weekDate = a; break;
    case "dailyValues": ui.dailyValues = { ...ui.dailyValues, [a]: !ui.dailyValues?.[a] }; break;
    case "toggleSettingsDetail": ui.settingsDetails={...ui.settingsDetails,[a]:!ui.settingsDetails?.[a]}; break;
    case "usagePeriod": ui.usagePeriod = a; ui.usageBar = null; break;
    case "usageBar": ui.usageBar = ui.usageBar === a ? null : a; break;
    case "openMealPlan": {
      // MP-67: the chip opens the Meal plan tab; nothing is sent to chat.
      if (ui.busy || m.id !== "attachments" || m.data?.editor || ui.page !== "day") break;
      close(true);
      switchTab("mealPlan");
      break;
    }
    case "send": send(); break;
    case "focusComposer": app.querySelector('textarea[name="composer"]')?.focus(); return;
    case "retryReply": {
      const messages = b ? ui.foodMessages : day().messages;
      const message = messages[a];
      if (message?.unanswered && !ui.busy && !["ambiguous_product","entry_gone"].includes(message.failure)) {
        if(V.photoIdentityIssue(message.photos,b?ui.data.catalogBarcode:null)){message.failure="ambiguous_product";break;}
        if (b) replyFood(message);
        else { resumeDayFollow(); reply(day(), message); }
      }
      break;
    }
    case "editMessage": editMessage(a, b, action[3]); return;
    case "discardReply": {
      const messages = b ? ui.foodMessages : day().messages;
      if (messages[a]?.unanswered && !ui.busy) messages.splice(a, 1);
      if (ui.modal?.id === "discardFailedReply") close();
      break;
    }
    case "dictate":
      if (ui.modal?.data?.target === "plan") ui.planText = [ui.planText, "Plan my dinner with more protein."].filter(Boolean).join(" ");
      else ui.composer = [ui.composer, "I had two rotis and a bowl of dal for lunch."].filter(Boolean).join(" ");
      close(true); break;
    case "captureSampleCamera": {
      const camera = m.camera;
      if (m.id !== "pickPhoto" || data.target !== "composer" || data.mode !== "camera" || !camera ||
          !V.cameraCaptureFeedback(camera.ready, camera.busy, camera.error).enabled ||
          !V.attachmentCapacity(ui.photos.length, false, !ui.busy).canAddPhoto) break;
      camera.busy = true;
      camera.error = "";
      const fail = ui.mode === "camera-failure";
      setTimeout(() => {
        if (ui.modal !== m) return;
        camera.busy = false;
        if (fail) {
          camera.error = "Couldn’t take the photo. Try again.";
          draw();
        } else dispatch(["setPhotos", "composer", [samplePhoto]]);
      }, 550);
      break;
    }
    case "samplePhoto": dispatch(["setPhotos", a, [samplePhoto]]); return;
    case "sampleLabel": dispatch(["setPhotos", "composer", [V.labelSample]]); return;
    case "sampleSecondLabel": dispatch(["setPhotos", "composer", [V.secondLabelSample]]); return;
    case "reviewLocalLabel": {
      const chat=day(),time=new Date().toTimeString().slice(0,5);
      const date=V.chatFoodDay(chat);
      const food=V.labelProposal(draft.name,draft.amount,date,date===V.today?time:"12:00");
      if (!food || state.dayChat !== data.chatId || !V.labelEditor(ui.composer, ui.photos)) break;
      removeReplaced(chat.messages);
      chat.messages.push({role:"user", text:"Log " + food.amount + " g of " + food.name, photos:[...ui.photos], date:V.today, time});
      chat.messages.push({role:"assistant", text:"Read from label", date:V.today, time,
        proposal:{foods:[food],drinks:[]}});
      ui.composer = ""; ui.photos = ui.remainingPhotos || []; ui.remainingPhotos = []; if(!ui.photos.length)ui.referenceText=""; ui.error = "";
      close(true); break;
    }
    case "setPhotos":
      ui.labelHint="";
      if (a !== "profile" && ui.mode === "storage-full") { ui.error = V.storageFull.photo; close(true); break; }
      if (a === "profile") { ui.fields.photo = b[0]; }
      else if (V.attachmentCapacity(ui.photos.length+(ui.remainingPhotos||[]).length, false, !ui.busy).canAddPhoto)
        { ui.photos = [...ui.photos, ...b].slice(0, V.MAX_ATTACHMENTS-(ui.remainingPhotos||[]).length); ui.landingPhotos = b; }
      close(true); break;
    case "sendWithoutPhoto": ui.photos = []; ui.error = ""; send(); return;
    case "keepProductPhotos": {
      const editor=ui.page==="foodChat";
      if (ui.busy || !Array.isArray(a) || JSON.stringify(ui.photos)!==JSON.stringify(b) ||
          !(ui.page==="day" || editor && !ui.data.seeding && !ui.sourceFood &&
          (ui.data.catalogBarcode || !ui.data.id && !ui.draft && !ui.foodMessages.length))) return;
      const selected=V.selectProductEvidence(ui,a,editor?ui.data.catalogBarcode:null);
      if(!selected)return;
      Object.assign(ui,selected);
      ui.labelHint="";
      notify("Selected product ready. Enter only its own amount or details.");
      break;
    }
    case "restoreRemainingPhotos":
      if(ui.page==="day"&&!ui.busy){
        Object.assign(ui,V.restoreProductEvidence(ui));ui.labelHint="";
      }
      break;
    case "removePhoto": ui.photos = ui.photos.filter((_, index) => index !== a); ui.labelHint=""; break;
    case "removeProfilePhoto": if (!ui.busy) { ui.fields.photo = ""; close(true); } break;
    case "zoom": ui.zoom = Math.min(3, Math.max(1, (ui.zoom || 1) + a * 0.5)); break;
    case "toggleZoom": ui.zoom = ui.zoom > 1 ? 1 : 2; break;
    case "changePhoto": data.index = Math.max(0, Math.min(data.photos.length - 1, data.index + a)); ui.zoom = 1; break;
    case "copyMessage": copyText(V.messageCopy((data.editor ? ui.foodMessages : day().messages)[a])); close(true); break;
    case "shareMessage": {
      const text = V.messageCopy((data.editor ? ui.foodMessages : day().messages)[data.index]);
      if (text && navigator.share) navigator.share({ text }).catch(() => {});
      else open("share", data);
      break;
    }
    case "chatAction": handleChatAction(a, b); break;
    case "changeFromCard": {
      // FU-03, FU-08: Change... never sends; it attaches the entries by name and leaves the text and photos alone.
      const m = day().messages[a];
      const foods = state.foodLog.filter(food => m?.saved?.foods?.includes(food.id));
      if (!foods.length || ui.busy) break;
      ui.change = { ids: foods.map(food => food.id), title: V.changeTitle(foods.map(food => food.name)) };
      draw();
      app.querySelector(".composer textarea")?.focus();
      return;
    }
    case "removeChange": ui.change = null; draw(); app.querySelector(".composer textarea")?.focus(); return;
    case "logAgain": {
      // FU-04: a copied proposal with no Claude call, dated on the open chat's food day.
      const chat = day(), m = chat.messages[a];
      if (!m?.saved || ui.busy) break;
      const date = V.chatFoodDay(chat), timeOf = meal => date === V.today ? clockNow() : V.usualTime(meal);
      const strip = ({ synced, syncError, labelCapture, ...rest }) => rest;
      const sources = state.foodLog.filter(food => m.saved.foods?.includes(food.id));
      const foods = sources.map(food => ({ ...strip(food), id: nextId(), date, time: timeOf(food.meal) }));
      const drinks = state.drinks.filter(d => (m.saved.drinks?.includes(d.id) && !d.foodEntryId) || sources.some(f => f.id === d.foodEntryId))
        .map(({ foodEntryId, ...d }) => ({ ...strip(d), id: nextId(), date, time: timeOf(sources.find(f => f.id === foodEntryId)?.meal),
          foodIndex: foodEntryId ? sources.findIndex(f => f.id === foodEntryId) : undefined }));
      drinks.push(...V.savedFluidDrinks(state.foods, foods, drinks));
      if (!foods.length && !drinks.length) break;
      chat.messages.push({ role: "assistant", text: "", date: V.today, time: clockNow(), proposal: { foods, drinks, copiedFrom: m.date || date } });
      persist();
      break;
    }
    case "logEntryAgain": {
      // FL-20, FL-21: one entry or a whole meal again in today's chat, dated now, with its review open. No Claude call.
      const foods = [a].flat().map(id => state.foodLog.find(item => item.id === id)), food = foods[0];
      if (!foods.length || foods.includes(undefined) || ui.busy) break;
      const time = chosenFoodTime(V.today);
      const drinks = foods.flatMap((source, foodIndex) => state.drinks.filter(d => d.foodEntryId === source.id)
        .map(({ synced: _, foodEntryId, ...d }) => ({ ...d, id: nextId(), foodIndex, date: V.today, time })));
      const copies = foods.map(({ synced, syncError, labelCapture, healthSettled, ...rest }) => ({ ...rest, id: nextId(), date: V.today, time }));
      drinks.push(...V.savedFluidDrinks(state.foods, copies, drinks));
      const chat = todayChat();
      chat.messages.push({ role: "user", text: "Log again: " + foods.map(f => f.name).join(", "), date: V.today, time });
      chat.messages.push({ role: "assistant", text: "", date: V.today, time,
        proposal: { foods: copies, drinks, copiedFrom: food.date } });
      selectChat(chat);
      persist();
      open("review", { source: "chat", message: chat.messages.length - 1 });
      break;
    }
    case "starter":
      ui.composer = a;
      draw();
      app.querySelector(".composer textarea")?.focus();
      return;
    case "dismissSuggestedFood": prepareFixtureFoodReview(a,b,true); break;
    case "retryTurn": syncLog(a, b); break;
    case "reviewSuggestedFood": prepareFixtureFoodReview(a,b,false); break;
    case "saveEntryFood": beginFromEntry(state.foodLog.find(food => food.id === a)); break;
    case "saveProposedFood": beginFromEntry(proposalAt(day(), a)?.foods[b]); break;
    case "searchWeb": answerWebSearch(a, true); break;
    case "declineWeb": answerWebSearch(a, false); break;
    case "skipCapture": {
      const food = proposalAt(day(), a)?.foods[b];
      if (food?.capture) food.capture.skip = true;
      break;
    }
    case "webBarcode": {
      const food = proposalAt(day(), a)?.foods[b];
      if (food?.capture) open("webBarcode", { message: a, index: b, name: food.name });
      break;
    }
    case "sampleGapBarcode": m.draft.code = "8901234500040"; break;
    case "sampleWebBarcode": m.draft.code = "8901234500040"; break;
    case "confirmWebBarcode": {
      const food = proposalAt(day(), data.message)?.foods[data.index];
      const code = canonicalBarcode(value(draft.code));
      if (!food?.capture) { m.error = "This review changed. Close and reopen it."; break; }
      if (!code || state.foods.some(f => f.code === code)) {
        m.error = "Couldn't attach this barcode. Check the number; it may belong to another saved food.";
        break;
      }
      food.capture.food.code = code;
      close(true);
      break;
    }
    case "pickChoice": {
      const message = (replace ? ui.foodMessages : day().messages)[a];
      if (!message?.choice || message.choice.answer) break;
      const picks = message.choice.picks || [];
      message.choice.picks = message.choice.multi ? (picks.includes(b) ? picks.filter(v => v !== b) : [...picks, b]) : [b];
      break;
    }
    case "sendChoice": {
      const message = (b ? ui.foodMessages : day().messages)[a];
      const picks = message?.choice?.picks || [];
      if (!message?.choice || message.choice.answer || V.choiceSendReason(message.choice.multi, picks, ui.busy)) break;
      send({ choice: message.choice, values: picks, labels: message.choice.options.filter(o => picks.includes(o.value)).map(o => o.label) });
      break;
    }
    case "openScreen": {
      const opened = day().messages[a]?.opened;
      if (opened) opened.page === "scanner" ? open("scanner", { origin: "day" })
        : go(opened.page, opened.page === "foodLog" ? { date: V.chatFoodDay(day()) } : {});
      break;
    }
    case "pendingDiscard": {
      // LK-101: the rows go after DISCARD_UNDO_MS unless Undo is chosen first.
      const chat = day();
      const proposal = a == null ? chat.proposal : chat.messages[a]?.proposal;
      if (!proposal) break;
      proposal.discardPending = true;
      setTimeout(() => {
        if (!proposal.discardPending) return;
        if (a == null) { if (chat.proposal === proposal) { delete chat.proposal; chat.discarded = true; } }
        else if (chat.messages[a]?.proposal === proposal) { delete chat.messages[a].proposal; chat.messages[a].discarded = true; }
        draw();
      }, 5000);
      break;
    }
    case "undoDiscard": {
      const proposal = a == null ? day().proposal : day().messages[a]?.proposal;
      if (proposal) delete proposal.discardPending;
      break;
    }
    case "discardProposal":
      if (a == null) delete day().proposal; else delete day().messages[a]?.proposal;
      notify("Estimate discarded");
      break;
    case "removeProposalItem": {
      const proposal = proposalAt(day(), data.message);
      if (proposal) {
        proposal.foods.splice(a, 1);
        // Each drink, On or Off, stays with its own food; the removed food's drink goes with it.
        const at = i => i > a ? i - 1 : i;
        proposal.drinks = proposal.drinks.filter(d => d.foodIndex !== a).map(d => d.foodIndex == null ? d : { ...d, foodIndex: at(d.foodIndex) });
        if (proposal.removedFluids) proposal.removedFluids = Object.fromEntries(Object.entries(proposal.removedFluids).filter(([i]) => Number(i) !== a).map(([i, d]) => [at(Number(i)), { ...d, foodIndex: at(Number(i)) }]));
        if (!proposal.foods.length && !proposal.drinks.length) {
          if (data.message == null) delete day().proposal;
          else delete day().messages[data.message].proposal;
          if (ui.overlayHistory.at(-1)?.id === "review") close();
        }
      }
      close(); break;
    }
    case "saveReview": {
      if (m.id !== "review" || a !== data.source || b !== data.message) return;
      const pending = a === "chat" ? proposalAt(day(), b) : ui.review;
      const blocked = V.reviewSaveReason(pending, state.foodLog, Boolean(ui.busy), day());
      if (blocked) { m.error = blocked; draw(); return; }
      if (pending.saveFood?.webResult) {
        open("webProductReview", {food:pending.saveFood,origin:a === "chat" ? "chat" : "day",message:b});
        break;
      }
      m.pending = true;
      m.error = "";
      draw();
      setTimeout(() => {
        if (ui.modal !== m) return;
        delete m.pending;
        saveReview(a, b);
        draw();
        if (ui.modal) focusOverlay();
      }, ui.mode === "slow-response" ? 2000 : 650);
      return;
    }
    case "healthUnavailable": notify("Health Connect is unavailable on this device."); break;
    case "refreshSteps": {
      if(ui.stepsRefreshing||ui.healthChecking||!state.settings.steps||ui.mode==="health-unavailable")break;
      const owner=ui,mode=ui.mode,previous=V.stepsProjection(state.settings,mode,ui.stepRead).value;
      const token={};ui.stepRefreshToken=token;
      ui.stepRead={date:V.today,value:previous,detail:""};ui.stepsRefreshing=true;
      setTimeout(()=>{
        if(ui!==owner||ui.stepRefreshToken!==token)return;
        delete ui.stepRefreshToken;ui.stepsRefreshing=false;
        if(!state.settings.steps||ui.mode==="health-unavailable"){delete ui.stepRead;draw();return;}
        ui.stepRead=V.finishStepsFixture(mode,previous);
        if(ui.page==="dashboard"&&ui.period==="Today")notify(ui.stepRead.detail);
        draw();
      },mode==="slow-response"?2000:650);
      break;
    }
    case "retryDashboard": {
      ui.healthRetrying = true;
      draw();
      setTimeout(() => { ui.healthRetrying = false; draw(); }, 550);
      break;
    }
    case "applyItem": {
      const rows = data.proposal ? proposalAt(day(), data.message)?.foods : data.review ? ui.review?.foods : state.foodLog;
      const index = data.proposal || data.review ? data.index : rows.findIndex(f => f.id === data.id);
      const old = rows?.[index];
      if (!old) break;
      const changed = { ...old, ...draft };
      const blocked = V.overlay(state, ui)?.children.find(node => node.type === "entryEditFooter")?.reason;
      if (blocked) { notify(blocked); break; }
      const card = data.proposal && proposalAt(day(), data.message), chosen = card && V.isSelectFoodCard(day().messages[data.message], card);
      const saved = chosen && state.foods.find(food => food.id === old.myFoodId);
      const scaled = changed.scale === false ? old : chosen ? V.chosenValues(old, saved, card.oneX?.typed, changed.amount, changed.unit)
        : scaleFood(old, amount(changed.amount), changed.unit);
      if (!setNutrients(changed, scaled, draft)) break;
      delete changed.more; delete changed.chip;
      changed.amount = amount(changed.amount);
      // CF-19: a note about the amount Claude assumed goes when the quantity or unit changes.
      if (changed.amount !== amount(old.amount) || String(changed.unit).trim() !== String(old.unit).trim()) delete changed.note;
      const finalReason = V.entryEditReason(changed);
      if (finalReason) { notify(finalReason); break; }
      if (data.id) {
        review([changed]);
      } else if (chosen) {
        delete changed.scale;
        // CF-24b: figures left alone with scaling off belong to the new amount, so they are mine as well.
        const moved = changed.amount !== amount(old.amount) || value(changed.unit) !== value(old.unit), kept = draft.scale === false && moved;
        const typed = V.nutrients.map(([key]) => key).filter(key => kept ? changed[key] != null && changed[key] !== "" : key in draft && Number(draft[key]) !== Number(old[key]));
        Object.assign(card, V.applyChosenEdit(card, changed, saved, typed)); close();
      } else { rows[index] = changed; close(); }
      break;
    }
    case "chooseFood": {
      const f = state.foods.find(food => food.id === a), chat = day(), now = replace || clockNow();
      if (!f || ui.busy) break;
      const row = V.chosenFoodRow(f, state.foodLog, V.chatFoodDay(chat), now, nextId());
      if (!row) { draft.incomplete = b + ":" + a; break; }
      addChosenFoodTurn(row);
      return;
    }
    case "chosenScale": {
      const proposal = proposalAt(day(), a);
      if (!proposal || ui.busy || ui.cardSave?.pending) break;
      Object.assign(proposal, V.setChosenScale(proposal, b));
      delete ui.cardSave;
      break;
    }
    case "saveChosen": {
      const chat = day(), proposal = proposalAt(chat, a);
      // CF-24: one write however often it is tapped.
      if (!proposal || ui.busy || ui.cardSave?.pending || V.chosenSaveIssue(proposal)) break;
      const pending = ui.cardSave = { chat: chat.id, message: a, pending: true };
      draw();
      setTimeout(() => {
        if (ui.cardSave !== pending) return;
        delete ui.cardSave;
        saveReview("chat", a, false, error => { ui.cardSave = { chat: chat.id, message: a, error }; });
        draw();
      }, ui.mode === "slow-response" ? 2000 : 650);
      return;
    }
    case "setDraft": if (ui.modal) ui.modal.draft[a] = b; break;
    case "reviewMealMove": {
      const entries = state.foodLog.filter(f => f.date === state.date && f.meal === a);
      if (entries.length && !V.mealMove.issue(entries, b.meal, b.date)) review(V.mealMove.move(entries, b.meal, b.date));
      break;
    }
    case "removeMeal": {
      // FL-20: all or nothing, one message and one Undo for the whole meal.
      const entries = state.foodLog.filter(f => f.date === state.date && f.meal === a), ids = new Set(entries.map(f => f.id));
      if (!entries.length || ui.busy) break;
      const foodLog = state.foodLog, drinks = state.drinks;
      state.foodLog = foodLog.filter(f => !ids.has(f.id));
      state.drinks = drinks.filter(d => !ids.has(d.foodEntryId));
      const removedDrinks = drinks.filter(d => ids.has(d.foodEntryId));
      close(true);
      waitWithUndo(V.mealMove.removed(entries, a), { millis: V.REMOVAL_MILLIS, screen: ui.page,
        undo: () => { state.foodLog.push(...entries); state.drinks.push(...removedDrinks); },
        onEnd: () => {
          if (!state.settings.nutrition || ui.mode === "offline") (state.pendingRemovals ||= []).push(...entries.map(f => ({ ...f,
            syncError: state.settings.nutrition ? "Couldn't remove from Health Connect" : "Health Connect permission not granted" })));
          persist(); requestAnimationFrame(draw);
        } });
      break;
    }
    case "reviewHealthSave": { const food = state.foodLog.find(f => f.id === a); if (food) review([{ ...food, healthSettled: true, before: food }]); break; }
    case "reviewHealthValues": {
      const food = state.foodLog.find(f => f.id === a), held = V.healthDifference(food, state.foodLog, ui.mode)?.held;
      if (held) { review([{ ...food, ...held, healthSettled: true, before: food }]); ui.review.healthValues = true; draw(); }
      break;
    }
    case "deleteLog": {
      const entry = state.foodLog.find(food => food.id === a);
      if (!entry) break;
      const linked = state.drinks.filter(drink => drink.foodEntryId === a);
      const foodAt = state.foodLog.indexOf(entry);
      state.foodLog = state.foodLog.filter(f => f.id !== a);
      state.drinks = state.drinks.filter(drink => drink.foodEntryId !== a);
      const reason = !state.settings.nutrition ? "Health Connect permission not granted"
        : ui.mode === "offline" ? "Couldn't remove from Health Connect" : null;
      const chatAction = data.actionIndex != null ? day().messages[data.actionIndex].action : null;
      if (chatAction) Object.assign(chatAction, { done: "Removed from " + (entry.meal || "Food log"), undo: true });
      close(true);
      // FL-19: the Food log asks nothing first, so its Undo is longer and names Health Connect.
      waitWithUndo("Removed " + entry.name + (chatAction ? "" : " from your log and Health Connect"), {
        millis: chatAction ? 0 : V.REMOVAL_MILLIS, screen: ui.page, inPlace: Boolean(chatAction),
        undo: () => {
          state.foodLog.splice(foodAt, 0, entry); state.drinks.push(...linked);
          if (chatAction) { delete chatAction.done; delete chatAction.undo; }
        },
        onEnd: () => {
          if (chatAction) delete chatAction.undo;
          if (reason) (state.pendingRemovals ||= []).push({ ...entry, syncError: reason });
          persist(); requestAnimationFrame(draw);
        }
      });
      break;
    }
    case "addBackHealthRecord": startOrphanRecovery(a,"restore"); return;
    case "removeHealthRecord": startOrphanRecovery(a,"remove",m); return;
    case "retryFood": {
      if (ui.busy) break;
      close(true);
      syncLog([].concat(a));
      break;
    }
    case "applyDrinkProposal": {
      if (m.id !== "editDrink" || !data.proposal || !["apply", "remove"].includes(a)) return;
      const chat = day();
      const holder = data.message == null ? chat : chat.messages[data.message];
      const current = () => day() === chat && holder?.proposal === m.proposalRef &&
        V.drinkProposalCurrent(holder.proposal, m.snapshot, data.index);
      if (!current()) { m.error = "This proposal changed. Close and reopen it."; draw(); return; }
      const validated = V.drinkProposalValidation(m.original, draft);
      if (a === "apply" && validated.reason) { m.error = validated.reason; draw(); return; }
      m.pending = a;
      m.error = "";
      draw();
      setTimeout(() => {
        delete m.pending;
        if (ui.modal !== m) return;
        if (!current()) { m.error = "This proposal changed. Close and reopen it."; draw(); return; }
        const proposal = holder.proposal;
        const previousRows = proposal.drinks, previousOff = proposal.removedFluids, removed = a === "remove" && previousRows[data.index];
        const nextRows = [...previousRows];
        if (a === "remove") nextRows.splice(data.index, 1);
        else nextRows[data.index] = validated.drink;
        proposal.drinks = nextRows;
        // DH-36: removing a food's drink is switching its hydration Off.
        if (removed?.foodIndex != null) proposal.removedFluids = { ...previousOff, [removed.foodIndex]: removed };
        const empty = !nextRows.length && !proposal.foods.length;
        if (empty) delete holder.proposal;
        try {
          localStorage.setItem(storageKey, JSON.stringify(state));
          ui.storageWarning = false;
        } catch {
          holder.proposal = proposal;
          proposal.drinks = previousRows; proposal.removedFluids = previousOff;
          m.error = "Couldn’t save the proposal changes. Try again.";
          draw();
          return;
        }
        close();
        if (empty && ui.modal?.id === "review") close();
        notify(a === "remove" ? "Drink removed from proposal" : "Proposal updated");
        draw();
        if (ui.modal) focusOverlay();
      }, 350);
      return;
    }
    case "saveDrink": {
      if (data.proposal) return;
      const rows = state.drinks;
      const previous = rows.find(f => f.id === data.id);
      const newDate = draft.date ?? data.date ?? state.date;
      const form = { name: "Water", amount: V.glassSize(state.settings), time: V.newDrinkTime(newDate, data.opened || V.today, data.now), date: data.date || state.date, ...previous, ...draft };
      // LK-27: Save is disabled with its reason shown; this check only guards a stale press.
      const checked = V.drinkEditorValidation(form, draft, state.bottleCapacity);
      if (checked.reason) break;
      const drink = { ...form, ...checked.drink };
      // DH-47: the drink and its turn are stored together or not at all.
      const stored = structuredClone({ drinks: state.drinks, chats: state.chats, bottleCapacity: state.bottleCapacity, nextId: state.nextId });
      if (checked.capacity != null) state.bottleCapacity = checked.capacity;
      drink.synced = state.settings.syncDrinks && ui.mode !== "offline";
      if (state.settings.syncDrinks && !drink.synced) drink.syncError = "Couldn't sync to Health Connect";
      else delete drink.syncError;
      for (const key of ["type", "amountMode", "bottle", "bottleSize"]) delete drink[key];
      upsert(state.drinks, drink);
      // LK-27 and DH-47: a new drink adds one turn; an edit adds no message (DH-48).
      if (!previous) addDrinkTurn(drink, V.drinkChosenTime(draft.time, drink.date, V.today, clockNow(), data.now), Boolean(data.chat));
      try {
        if (["drink-save-failure", "storage-full"].includes(ui.mode)) throw new Error("fixture");
        localStorage.setItem(storageKey, JSON.stringify(state));
      } catch {
        Object.assign(state, stored);
        ui.modal.error = ui.mode === "storage-full" ? V.storageFull.save : "Couldn't update the drink log. Try again.";
        break;
      }
      if (data.actionIndex != null) { day().messages[data.actionIndex].action.done = "Drink updated"; persist(); }
      close(); notify("Drink saved"); break;
    }
    case "deleteDrink": {
      const at = state.drinks.findIndex(drink => drink.id === a), drink = state.drinks[at];
      if (!drink) break;
      state.drinks = state.drinks.filter(row => row.id !== a);
      const asked = data.actionIndex != null ? day().messages[data.actionIndex].action : null;
      if (asked) Object.assign(asked, { done: "Removed from drink log", undo: true });
      close();
      waitWithUndo("Deleted " + V.number(drink.amount) + " mL " + drink.name,
        { screen: ui.page, inPlace: Boolean(asked), undo: () => { state.drinks.splice(at, 0, drink); if (asked) { delete asked.done; delete asked.undo; } },
          ...(asked && { onEnd: () => { delete asked.undo; persist(); requestAnimationFrame(draw); } }) });
      break;
    }
    case "undoRemoval": undoRemoval(); return;
    case "retryDrink":
    case "syncDrinks": {
      const online = ui.mode !== "offline";
      for (const drink of state.drinks.filter(d => !d.synced && (a == null || d.id === a))) {
        drink.synced = online;
        if (online) delete drink.syncError; else drink.syncError = "Couldn't sync to Health Connect";
      }
      if (id === "syncDrinks") close();
      notify(online ? "Drinks synced" : "Couldn't sync to Health Connect"); break;
    }
    case "shareSavedFood": {
      // PK-17b: Send now or Try again queues one send; the preview settles it at once.
      const food = state.foods.find(f => f.id === a);
      if (!food?.code || ui.busy) break;
      food.catalogShare = "submitted";
      notify("Shared with Ahaarly"); break;
    }
    case "recheckBarcode": {
      const food = state.foods.find(f => f.id === a);
      if (food?.code && !ui.busy) lookup(food.code, { origin: "foods", recheck: true, savedId: a, linked: true });
      break;
    }
    case "removeFoodBarcode": {
      const food = state.foods.find(f => f.id === a);
      if (!food?.code || ui.busy) break;
      const undo = V.removeFoodBarcode(state, a);
      close();
      waitWithUndo("Removed the barcode from " + food.name, { undo });
      break;
    }
    case "barcodeRescan":
      if (m.id === "barcode" && !ui.busy) open("scanner", { ...data, code: draft.code ?? data.code ?? "" }, true);
      break;
    case "lookup": lookup(value(draft.code ?? data.code), data); break;
    case "scanSample": lookup(V.product.code, data); break;
    case "scanUnknown": lookup(V.unknownBarcode, data); break;
    case "webSearchFixture": {
      if (ui.busy || m.id !== "webSearchFixture" || data.seed || !data.missing) break;
      const code = canonicalBarcode(data.code);
      if (!code) break;
      const food = {...V.product, name:"Sample oat flakes", brand:"Example brand", code,
        webResult:true, sourceUrl:"https://example.invalid/sample-product", id:data.savedId};
      // Return to the owning barcode dialog before replacing it with the product review.
      close();
      open(data.origin === "day" ? "packaged" : "foodEditor",
        {...data,food,barcode:true},true);
      break;
    }
    case "saveWebProduct": {
      if (m.id !== "webProductReview" || ui.busy) break;
      const feedback = V.webProductFeedback(state.settings.shareCatalogProducts !== false,
        Boolean(data.food?.webResult), m.pending,m.error,Boolean(ui.busy));
      if (!feedback.enabled || a && !feedback.canShare) break;
      m.pending = a ? "share" : "local";
      m.error = "";
      draw();
      const mode = ui.mode;
      setTimeout(() => {
        if (ui.modal !== m) return;
        delete m.pending;
        if (mode === "web-product-save-failure") {
          m.error = "Couldn't save the food. Your review is still here; try again.";
        } else if (data.origin === "day") {
          const shareNow = a && state.settings.shareCatalogProducts !== false && data.food.webResult;
          if (a && !shareNow) m.error = "Sharing is no longer available. Choose Save locally.";
          else if (ui.review?.saveFood !== data.food) m.error = "This review changed. Go back and review it again.";
          else saveReview("manual",undefined,Boolean(shareNow));
        } else if (data.origin === "chat") {
          const pending = proposalAt(day(), data.message);
          const shareNow = a && state.settings.shareCatalogProducts !== false && data.food.webResult;
          if (a && !shareNow) m.error = "Sharing is no longer available. Choose Save locally.";
          else if (pending?.saveFood !== data.food) m.error = "This review changed. Go back and review it again.";
          else saveReview("chat",data.message,Boolean(shareNow));
        } else {
          const previous = structuredClone(state);
          if (a && (state.settings.shareCatalogProducts === false || !data.food.webResult)) {
            m.error = "Sharing is no longer available. Choose Save locally.";
          } else {
            try {
              saveProduct(data.food);
              localStorage.setItem(storageKey,JSON.stringify(state));
              close(true);
              savedToMyFoods(a ? "Saved to My Foods. Sample catalog review requested." : "Saved to My Foods");
            } catch (_) {
              state = previous;
              m.error = "Couldn't save the food. Your review is still here; try again.";
            }
          }
        }
        draw();
        if (ui.modal) focusOverlay();
      },350);
      return;
    }
    case "barcodeFallback": {
      const code = canonicalBarcode(draft.code ?? data.code ?? data.food?.code);
      if (!code) { notify("Enter a valid 8, 12, 13 or 14 digit barcode."); break; }
      const saved = data.recheck && state.foods.find(food => food.id === data.savedId);
      const f = data.food || saved || { id: data.savedId, name: "", brand: "", amount: "", unit: "", code };
      if (a) {
        if (data.origin !== "day") {
          beginFoodDraft(f.id, f);
          ui.data.catalogBarcode = code;
        } else close(true);
        open("pickPhoto", { target: "composer", mode: "camera" });
      } else {
        close(true);
        open("foodEditor", { barcode: true, food: f, origin: data.origin, date: data.date });
      }
      break;
    }
    case "reviewPackaged": {
      if (m.id !== "packaged" || ui.busy) break;
      const f = data.food;
      const quantity = draft.amount ?? V.packagedAmount(f);
      const date = draft.date ?? data.date ?? V.chatFoodDay(day());
      const reason = V.packagedReviewReason(f, quantity, date, draft.time ?? "");
      if (reason) { notify(reason); break; }
      const time = draft.time ? draft.time.padStart(5, "0") : new Date().toTimeString().slice(0, 5);
      const saveFood = !data.saved && (draft.add ?? V.packagedSaveDefault(state.settings)) ? f : undefined;
      if (data.origin === "day") {
        const chat = day();
        chat.messages.push(...V.barcodeChatTurn(f, amount(quantity), date, time, draft.meal || "Other",
          saveFood, nextId(), Boolean(data.saved)));
        close(true);
        persist();
        draw();
        notify("Barcode scan added to chat.");
      } else review([{ ...scaleFood(f, amount(quantity), f.unit), id: nextId(), myFoodId:data.saved?f.id:undefined,
        source:data.saved?"my_food":"barcode", date, time, meal:draft.meal||"Other" }], [], saveFood);
      break;
    }
    case "draftFood": beginFoodDraft(a, state.foods.find(f => f.id === a) || null); break;
    case "resumeFoodChat": {
      const saved = state.foodSession;
      if (!saved) break;
      beginFoodDraft(saved.id, saved.draft);
      ui.data.sourceAction = saved.sourceAction;
      ui.data.catalogBarcode = saved.catalogBarcode;
      ui.data.catalogPhotoReady = saved.catalogPhotoReady;
      ui.data.seeding = saved.seeding;
      Object.assign(ui, { foodMessages: saved.messages, composer: saved.composer, photos: saved.photos, remainingPhotos:saved.remainingPhotos||[], referenceText:saved.referenceText||"", sourceFood: saved.sourceFood });
      break;
    }
    case "discardFoodSession": state.foodSession = null; close(); break;
    case "discardFoodSaveRecovery": state.foodSaveRecovery = null; close(); break;
    case "retryFoodSaveRecovery": {
      const review = state.foodSaveRecovery;
      if (!review) { close(); break; }
      const current = state.foods.find(food => food.id === review.food.id);
      const result = V.reviewedFoodSaveState(review, current);
      if (result === "conflict") {
        review.error = "The saved food changed. Review the current record before trying again.";
        close(); break;
      }
      if (result === "ready") upsert(state.foods, review.food);
      state.foodSaveRecovery = null;
      if (review.sessionId && state.foodSession?.id === review.sessionId) state.foodSession = V.nextProductSession(state.foodSession);
      close();
      if (result === "saved") notify("Food was already saved."); else savedToMyFoods();
      break;
    }
    case "deletePhoto": {
      const message = day().messages[data.message];
      if (message?.photos?.[data.index] != null) V.deletePhotos([{ message, index: data.index }]);
      close(true);
      break;
    }
    case "deletePhotos": {
      const { all, old } = V.keptPhotos(state, V.today);
      close(true);
      notify("Deleted " + V.photoCount(V.deletePhotos(data.days ? old : all)));
      break;
    }
    case "keepBothFoods": close(); dispatch(["saveFood", null, true]); return;
    case "updateSameFood": {
      const { food, saved } = data;
      close(true);
      open("foodEditor", { id: saved.id, food: { ...food, id: saved.id, code: saved.code, aliases: food.aliases || saved.aliases,
        ingredients: food.ingredients || saved.ingredients, countsInHydration: food.countsInHydration ?? saved.countsInHydration }, compare: true });
      break;
    }
    case "saveFood": {
      const source = data.food || (data.draft ? ui.draft : data.id ? state.foods.find(f => f.id === data.id) : state.foodLog.find(f => f.id === data.fromLog));
      const f = { amount: 1, unit: "serving", ...source, ...draft };
      const blocked = V.foodEditorBlockReason(f, data.equivalentFor);
      if (blocked) { notify(blocked); break; }
      if (!setNutrients(f, source || {}, draft)) break;
      delete f.more;
      if (data.capture && V.captureGaps(f).length) { notify("Complete the missing details before saving."); break; }
      delete f.scanCode;
      if (data.capture && f.code && !V.canonicalBarcode(f.code)) { notify("Check the barcode number, or clear it."); break; }
      if (f.equivalent || f.equivalentUnit) {
        if (!isPositive(f.equivalent) || !/^(g|ml)$/i.test(f.equivalentUnit)) { notify("Enter an equivalent amount in g or mL."); break; }
        f.equivalent = amount(f.equivalent);
      }
      f.amount = amount(f.amount);
      // QR-07: 10 other names of 80 characters.
      const names = [...new Set(String(f.aliases || "").split(",").map(name => name.trim()).filter(Boolean))];
      const keptNames = names.slice(0, 10).map(name => name.slice(0, 80));
      if ("aliases" in draft && keptNames.join() !== names.join()) { f.aliases = keptNames.join(", "); setTimeout(() => notify(V.SHORTENED)); }
      if (data.equivalentFor) {
        if (!source || V.needsSavedEquivalent(f, data.equivalentFor)) {
          notify("Enter an equivalent in the requested measure."); break;
        }
        upsert(state.foods, { ...source, equivalent: f.equivalent, equivalentUnit: f.equivalentUnit });
        close();
        savedToMyFoods();
        break;
      }
      if (source?.webResult) {
        const unchanged = V.unchangedWebFixture(source,f);
        if (!unchanged) { delete f.webResult; delete f.sourceUrl; }
        if (data.origin !== "day") {
          open("webProductReview",{food:f,origin:"foods"});
          break;
        }
      }
      if (data.capture) {
        const match = V.savedMatch(f, state.foods);
        if (match.kind === "ambiguous") { m.error = "Several saved foods match; review them in My Foods"; break; }
        if (match.kind === "new") upsert(state.foods, f);
        const id = (match.existing || f).id;
        const result = {new: "created", match: "matched", different: "different"}[match.kind];
        const entry = state.foodLog.find(food => food.id === data.entryId);
        if (entry) Object.assign(entry, {myFoodId: id, captureDifferent: result === "different" || undefined,
          labelCapture: {...entry.labelCapture, food: {...f, id: undefined}}});
        for (const message of day().messages || [])
          for (const outcome of message.packagedOutcomes || [])
            if (outcome.entryId === data.entryId) Object.assign(outcome, {state: result, missing: undefined});
        if (result === "different") { openSavedComparison(f, match.existing, data.entryId, true); break; }
        const { actionIndex, suggestionIndex, itemId } = data.saveOrigin || {};
        if (actionIndex != null) day().messages[actionIndex].action.done = "Saved to My Foods";
        const suggested = day().messages[suggestionIndex]?.suggestions?.find(item => item.id === itemId);
        if (suggested) suggested.done = true;
        close(true);
        if (result === "matched") notify("Already in My Foods"); else savedToMyFoods();
        break;
      }
      if (!b && !data.compare && !(f.id && state.foods.some(food => food.id === f.id)) && !(data.draft && ui.data.seeding)) {
        const same = V.sameFood(f, state.foods);
        if (same) { open("sameFood", { food: f, saved: same }); break; } // MF-20
      }
      if (data.compare) {
        const entry = state.foodLog.find(food => food.id === data.entryId);
        if (entry) delete entry.captureDifferent;
      }
      if (data.fromLog) delete f.id;
      if (data.origin === "day") { close(true); open("packaged", { food: f, origin: "day", date: data.date }); break; }
      if (data.draft && ui.data.seeding) {
        if (!ui.data.catalogPhotoReady) { notify("Photograph the back of the pack before submitting."); break; }
        if (state.settings.shareCatalogProducts === false) {
          notify("Turn on Share new products with Ahaarly in Settings.");
          break;
        }
      }
      if (data.draft && ui.data.catalogPhotoReady) {
        const eligible = Boolean(V.canonicalBarcode(f.code) && f.brand && f.size && f.source === "label_photo");
        const seed = Boolean(ui.data.seeding);
        const route = V.catalogSaveRoute(state.settings,eligible,seed);
        if (route === "blocked") {
          m.error = "Complete the label details and enable sharing before submitting.";
          break;
        }
        if (route === "confirm") {
          open("shareCatalogProduct", {food:f,seed});
          break;
        }
        if (route === "automatic" || route === "local") {
          startCatalogFixtureSave(m,f,false,route === "automatic" ? "share" : "local");
          return;
        }
      }
      saveProduct(f);
      if (data.draft && ui.data.sourceAction) {
        const { actionIndex, suggestionIndex, itemId } = ui.data.sourceAction;
        if (actionIndex != null) day().messages[actionIndex].action.done = "Saved to My Foods";
        const suggestion = day().messages[suggestionIndex]?.suggestions?.find(item => item.id === itemId);
        if (suggestion) suggestion.done = true;
      }
      if (data.actionIndex != null) day().messages[data.actionIndex].action.done = "Saved to My Foods";
      if (data.suggestionIndex != null) {
        const suggestion = day().messages[data.suggestionIndex]?.suggestions?.find(item => item.id === data.fromLog);
        if (suggestion) suggestion.done = true;
      }
      close(true);
      if (data.draft && ui.page === "foodChat") leaveFoodDraft(true);
      savedToMyFoods(); break;
    }
    case "saveCatalogProduct": {
      if (m.id !== "shareCatalogProduct" || !data.food) break;
      const feedback = V.catalogConfirmationFeedback(state.settings,Boolean(data.seed),m.pending,m.error,Boolean(ui.busy));
      if (!feedback.enabled || (data.seed ? a !== "seed" : a !== "share" && a !== feedback.localChoice)) break;
      startCatalogFixtureSave(m,data.food,Boolean(data.seed),a);
      return;
    }
    case "deleteSaved": startRemovalFixture(m,id,a); return;
    case "leaveFoodChat": if (!ui.busy) leaveFoodDraft(); break;
    case "profileChoice": {
      if(ui.page!=="profile"||ui.busy)break;const selected=V.toggleProfileChoice({...state.profile,...ui.fields},a,b);if(selected!==null)ui.fields[a]=selected;break;
    }
    case "chooseProfileCountry": if(ui.page==="profile"&&!ui.busy&&(a===""||V.countryChoices(a).some(([code])=>code===a))){ui.fields.country=a;close();}break;
    case "removeAvoided": if(ui.page==="profile"&&!ui.busy)ui.fields.avoidedFoods=(ui.fields.avoidedFoods??state.profile.avoidedFoods??[]).filter(name=>name!==a);break;
    case "addProfileAvoided": {
      if(ui.page!=="profile"||ui.busy)break;const name=String(ui.fields.avoidedDraft||"").trim();const old=ui.fields.avoidedFoods??state.profile.avoidedFoods??[];
      if(!name||name.length>40||old.length>=30||old.some(x=>x.toLowerCase()===name.toLowerCase())){notify("Enter a new food name, up to 40 characters.");break;}
      ui.fields.avoidedFoods=[...old,name];delete ui.fields.avoidedDraft;break;
    }
    case "profileSignOut":
      if(V.profileSignOutDialog(state,ui)==="discardChanges")open("discardChanges",{profileSignOut:true});
      else if(V.profileSignOutDialog(state,ui)==="signOut")open("signOut");
      break;
    case "bodyFixture": state.bodyFixture = a; if (bodyControlSelect) bodyControlSelect.value = a; persist(); break;
    case "profileOpen": if (ui.page === "profile" && !ui.busy && ["personal","targets","food"].includes(a)) ui.data = { ...ui.data, section: a }; break;
    case "profileGlass": if (ui.page === "profile" && !ui.busy) ui.fields.glassMl = a; break;
    case "profileStrength": if (ui.page === "profile" && !ui.busy) ui.fields.strength = (ui.fields.strength ?? state.profile.strength) === a ? "" : a; break;
    case "profileTargetMode": {
      if (ui.page !== "profile" || ui.busy || !["automatic","fixed"].includes(a)) break;
      const draft = {...state.profile, ...ui.fields};
      // CG-12, PT-13: Fixed keeps the last Fixed number, else takes today's automatic value, else stays empty.
      if (a === "fixed" && V.CalorieGoal.calorieMode(draft) === "automatic") {
        if (!String(draft.calories ?? "").trim()) { const auto = V.automaticGoal(state, ui, draft); if (auto.ok) ui.fields.calories = String(auto.goal); }
        if (!String(draft.protein ?? "").trim()) { const auto = V.automaticProtein(state, ui, draft); if (auto.ok) ui.fields.protein = String(auto.grams); }
      }
      ui.fields.calorieMode = a;
      ui.fields.proteinMode = a;
      break;
    }
    case "saveProfile": {
      if (ui.busy || !V.dirtyPage(state,ui)) break;
      const reason = V.profileBlockReason({...state.profile,...ui.fields,notesEdited:Object.hasOwn(ui.fields,"notes")});
      if (reason) { notify(reason); break; }
      const changed = Object.fromEntries(Object.entries(ui.fields).filter(([key]) => profileKeys.has(key)));
      const glass = ui.fields.glassMl === undefined ? null : V.amount(ui.fields.glassMl);
      for (const key of ["year","calories","protein","fluids","steps"]) if (changed[key] !== undefined)
        changed[key] = V.wholeNumber(changed[key]);
      // CG-11: in Automatic mode the hidden fields keep the last Fixed numbers. CG-12: a typed number chooses Fixed.
      if (V.CalorieGoal.calorieMode({...state.profile, ...ui.fields}) === "automatic") { delete changed.calories; delete changed.protein; }
      else if (["calories","protein"].some(key => changed[key] !== undefined && String(changed[key] ?? "") !== String(state.profile[key] ?? "")))
        changed.calorieMode = changed.proteinMode = "fixed";
      // CG-02 / CG-16a: a saved weight or height is dated, so the newer of it and Health Connect wins.
      for (const [key, saved] of [["weightKg","weightSaved"],["heightCm","heightSaved"]]) if (changed[key] !== undefined) {
        // CG-24: a shown reading is not a typed value.
        const raw = V.bodySave(state, ui, key);
        if (raw === undefined) { delete changed[key]; continue; }
        changed[key] = raw;
        if (key === "weightKg" && raw) changed[key] = Number(raw).toFixed(1);
        changed[saved] = raw ? V.today : "";
      }
      delete ui.profileSaveError;
      simulate("profileSave", (online,mode) => {
        const next={...state,profile:{...state.profile,...changed}};
        if (glass != null) next.settings = { ...state.settings, quickGlassMl: glass };
        try {
          if(mode==="profile-save-failure")throw Error("fixture");
          localStorage.setItem(storageKey,JSON.stringify(next));
        }catch{ui.profileSaveError="Couldn't save your profile. Your edits are unchanged. Try again.";return;}
        state=next;
        // PR-18: after Save, a page returns to the overview with its edits committed.
        if (ui.page === "profile" && ui.data?.dashboard) { ui.fields = {}; back(true); }
        else if (ui.page === "profile") { ui.fields = {}; ui.data = {}; }
        notify("Profile saved locally");
      });
      break;
    }
    case "saveKey":
      if (!value(draft.apiKey ?? ui.fields.apiKey)) { notify("Enter a value or use the demo key."); break; }
      // The preview only tracks whether setup is complete. Entered values are discarded.
      ui.fields.apiKey = ""; state.settings.key = true; state.keyCleanupPending = false; ui.keyTestFeedback = null; close(); notify("Demo key saved"); break;
    case "demoKey": ui.fields.apiKey = ""; state.settings.key = true; state.keyCleanupPending = false; ui.keyTestFeedback = null; close(); notify("Demo key saved"); break;
    case "testKey":
      if (ui.busy || !state.settings.key) break;
      ui.keyTestFeedback = null;
      simulate("keyTest", online => {
        ui.keyTestFeedback = {ok: online, text: online ? "Key accepted." : "Couldn't reach Claude. Try again."};
      });
      break;
    case "removeKey": startKeyRemovalFixture(m); return;
    case "turnOffAppLock": close(); savePreference("appLock", false); break;
    case "setPreference": if(ui.page==="settings"&&V.validPreviewPreference(a,b))savePreference(a,b);break;
    // DH-28: Water reminders save at once on Daily targets, outside the profile draft.
    case "waterReminder": { const next = V.waterReminderPatch(state.settings, a || {}); if (ui.page === "profile" && next) savePreference("waterReminder", next); break; }
    case "toggle":
      // SEC-13: On needs a screen lock on the phone; Off needs the phone's own prompt.
      if (a === "appLock" && state.settings.appLock) { open("appLockOff"); break; }
      if (V.preferenceSwitches[a]) savePreference(a, !(state.settings[a] ?? a !== "appLock"));
      else if (V.healthSwitches[a]) {
        // LK-31: turning on asks for the permission first; either way the value changes only once saved.
        if (ui.busy) break;
        if (!state.settings[a]) open(V.healthShareKinds.includes(a) ? "shareConsent" : "permission", { key: a });
        else saveHealthSwitch(a, false);
      }
      else if (!state.settings[a]) open("permission", { key: a });
      else state.settings[a] = !state.settings[a];
      break;
    case "retryPreference": if (ui.preferenceErrors?.[a]) savePreference(a, ui.preferenceErrors[a].wanted); break;
    case "allowPermission":
      close(); notify("Permission granted");
      if (V.healthSwitches[a] && ui.page === "health") saveHealthSwitch(a, true);
      else state.settings[a] = true;
      break;
    case "denyPermission": close(); notify("Permission declined"); break;
    case "managePermission": state.settings[a] = !state.settings[a]; if(a==="steps"&&!state.settings[a]){delete ui.stepRead;delete ui.stepRefreshToken;ui.stepsRefreshing=false;} break;
    case "clearUsage": startRemovalFixture(m,id); return;
    case "connectDrive":
      simulate("drive", online => {
        if (online) { state.drive = true; state.drivePaused = false; state.driveError = null; close(); }
        notify(online ? "Google Drive connected" : "Couldn't connect to Google Drive. Try again.");
      });
      break;
    case "disconnectDrive": startDriveActionFixture(m,id); return;
    case "backupDrive": {
      if (ui.busy || state.drivePaused || !state.drive) break;
      ui.busy = { operation: "driveBackup" };
      ui.backupPhase = "Preparing backup…";
      ui.backupPercent = null;
      const online = ui.mode !== "offline";
      // Browser-only fixture: simulate discrete acknowledged chunks, not a production estimate.
      const stages = online ? [0, 18, 46, 72, 99] : [0, 18];
      const next = () => {
        if (ui.busy?.operation !== "driveBackup") return;
        if (stages.length) {
          ui.backupPercent = stages.shift();
          ui.backupPhase = ui.backupPercent === 99 ? "Finalizing backup…" : "Backing up…";
          draw();
          serviceTimer = setTimeout(next, 650);
          return;
        }
        // LK-79: the progress fills to the end before it turns back into the button.
        if (online && ui.backupPercent !== 100 && !Motion.reduced()) {
          ui.backupPercent = 100;
          draw();
          serviceTimer = setTimeout(next, Motion.ms.sheet);
          return;
        }
        delete ui.busy;
        delete ui.backupPercent;
        delete ui.backupPhase;
        if (!online) state.driveError = "No connection. Try again.";
        else {
          state.driveError = null;
          ui.backupChecked = true;
          ui.backupDone = !Motion.reduced();
          if (ui.backupDone) setTimeout(() => { ui.backupDone = false; draw(); }, 1500);
          state.driveFiles.unshift({ id: nextId(), label: "Ahaarly backup · " + V.dateLabel(V.today), size: "Demo backup", copy: structuredClone(snapshot()) });
          state.driveFiles = state.driveFiles.slice(0, 5);
        }
        persist(); draw();
      };
      serviceTimer = setTimeout(next, 600);
      break;
    }
    case "prepareRestore": prepareRestore(state.driveFiles.find(f => f.id === a)?.copy); return;
    case "undoRestore": {
      const undo = V.undoableRestore(state);
      if (undo) prepareRestore(structuredClone(undo.copy), undo.at);
      return;
    }
    case "sampleBackup": {
      const sample = V.seed();
      sample.foodLog = sample.foodLog.filter(row => row.date !== V.today);
      prepareRestore(sample);
      return;
    }
    case "restore":
      if (ui.restore && !V.restoreBlockReason(ui)) {
        const damaged = ui.mode === "database-damaged", keep = !damaged && !ui.restoreNoUndo && V.hasDataToKeep(state);
        // BK-31: no room for the copy is said before anything is replaced.
        if (keep && ui.mode === "restore-no-undo") { ui.restoreNoUndo = true; draw(); return; }
        if (keep) state.undoRestore = undoCopy(); else delete state.undoRestore;
        const kept = new Set(ui.restore.foodLog.map(food => food.id));
        const records = new Map((state.healthOnly || []).concat(state.foodLog.filter(food => food.synced))
          .map(food => [food.id, food]));
        state.healthOnly = [...records.values()].filter(food => !kept.has(food.id));
        for (const key of ["chats", "foodLog", "foods", "drinks", "profile", "calls"]) state[key] = structuredClone(ui.restore[key] ?? state[key]);
        recoverPreviewTurns(state.chats);
        state.foodSession = null;
        for (const key of ["retention","quickGlassMl","savePackagedFoods","mealPlanSuggestion","theme"]) {
          if (V.validPreviewPreference(key,ui.restore.preferences?.[key])) state.settings[key] = ui.restore.preferences[key];
        }
        const ids = [state.chats, state.foodLog, state.foods, state.drinks, state.calls, state.driveFiles, state.healthOnly].flat().map(row => row.id);
        state.nextId = ids.reduce((next, id) => Math.max(next, id + 1), state.nextId);
        state.bottleCapacity = ui.restore.bottleCapacity;
        ui.restore = null;
        ui.chatDrafts = {}; ui.remainingPhotos = []; ui.referenceText=""; ui.change = null;
        ui.composer = "";
        ui.photos = [];
        selectChat(todayChat());
        if (ui.mode === "database-damaged") ui.mode = connections.value = "working";
        notify(ui.restoreUndoing ? "Your data from before the restore is back." : "Backup restored");
      }
      break;
    case "deleteDrive": startDriveActionFixture(m,id); return;
    case "exportBackup": exportBackup(); break;
    case "exportFoodLog": close(true); exportFoodLog(a); break;
    // BK-30: the file is written, then the same question stays open.
    case "exportBeforeRestore":
      if (ui.mode === "storage-full") ui.exportNote = V.storageFull.space;
      else { exportBackup(); ui.exportNote = "Backup exported."; }
      break;
    // QR-03 fixtures: the real app opens the file again or writes it through the system picker.
    case "unlock": ui.locked = false; break;
    case "dataRetry": ui.dataRecovery = { text: "Still can't open the data. It is unchanged on this phone.", failed: true }; break;
    case "dataSaveCopy": ui.dataRecovery = { text: "Copy saved." }; break;
    case "planSlot": ui.planSlot = a; break;
    case "planPrompt": ui.planText = a; planSend(); return;
    case "planSend": planSend(); return;
    case "planJustToday": state.mealPlan = V.planAnswer(state.mealPlan, a, true); break;
    case "planStop": {
      // MP-81: Profile changes only on this tap; no request and no credits.
      const slots = V.planSlots(state.profile);
      if (ui.busy || slots.length < 2 || !slots.includes(a)) break;
      state.profile = { ...state.profile, mealSlots: slots.filter(id => id !== a) };
      state.mealPlan = V.planAnswer(state.mealPlan, a, false);
      ui.planUpdated = [];
      notify(V.planSlotLabel(a) + " removed from Meals I plan", 0, { label: "Undo", action: ["planStopUndo", a] });
      break;
    }
    case "planStopUndo":
      state.profile = { ...state.profile, mealSlots: V.planSlotIds.filter(id => id === a || V.planSlots(state.profile).includes(id)) };
      break;
    case "planRetry": if (ui.planLast) planSend(ui.planLast); return;
    case "planAdd": {
      // MP-65: no AI call. A message and a proposal are added to today's chat; CF-11 still gates the write.
      if (ui.busy || V.planSlotProjection(state, a).state !== "available") break;
      const first = addPlannedMeals([a]);
      if (first < 0) break;
      const chat = V.planTodayChat(state);
      persist();
      switchTab("day");
      selectChat(chat, first);
      open("review", { source: "chat", message: first });
      break;
    }
    case "planItemSave": {
      // MP-76: no Claude call, no credits.
      if (ui.busy) break;
      state.mealPlan = V.planEditItem(state.mealPlan, a, b, draft.portion, draft.amount ?? 1);
      ui.planUpdated = [];
      close(); break;
    }
    case "planItemRemove": {
      if (ui.busy) break;
      const removed = state.mealPlan?.slots?.[a]?.items?.[b]?.name;
      state.mealPlan = V.planRemoveItem(state.mealPlan, a, b);
      ui.planUpdated = [];
      // LK-91: the removal names the item and offers Undo (MP-77).
      close(); notify("Removed " + ((removed || "").trim() || "item"), 0, { label: "Undo", action: ["planUndo"] }); break;
    }
    case "planUndo":
      // MP-77: one level, for Claude's changes and mine.
      if (ui.busy) break;
      state.mealPlan = V.planUndo(state.mealPlan);
      ui.planUpdated = [];
      close(); notify("Last change undone"); break;
    case "planClear":
      state.mealPlan = { ...(state.mealPlan || {}), slots: {}, plannedOn: null, undo: null, skipped: [], skippedOn: null };
      ui.planUpdated = [];
      close(); notify("Plan cleared"); break;
    case "refreshCredits":
      simulate("credits", online => notify(online ? "Credits updated" : "Couldn't refresh credits"));
      break;
    case "checkUpdates":
      simulate("updates", online => {
        // UP-14: a newer version found by the check is a required update.
        state.update = !online ? "failed" : state.installed ? "current" : "required";
        notify(!online ? "Couldn't check for updates" : state.installed ? "Up to date" : "Update required");
      });
      break;
    case "install": {
      state.installed = true; state.update = "current"; delete ui.updateOutcome;
      close();
      if (ui.modal?.id === "barcode") lookup(ui.modal.data.code, ui.modal.data);
      notify("Ahaarly restarted on the new version");
      break;
    }
    default: return;
  }
  persist();
  draw();
  if (ui.modal?.id !== previousModal) {
    if (ui.modal) focusOverlay();
  }
  if (ui.page === "foodChat" && (id === "send" || id === "sendChoice" || id === "retryReply")) scrollToLatest();
}

document.addEventListener("pointerdown", () => { suppressChatClick = false; }, true);
document.addEventListener("click", event => {
  if (!suppressChatClick || event.detail === 0) return;
  suppressChatClick = false;
  event.preventDefault();
  event.stopImmediatePropagation();
}, true);
document.addEventListener("keydown", event => {
  if (event.key === "Escape" && tooltipTrigger) {
    hideIconTooltip();
    event.preventDefault();
    return;
  }
  if (event.key === "Escape") {
    if (ui.modal) { event.preventDefault(); dispatch(["close"]); }
    else if (ui.history.length) { event.preventDefault(); dispatch(["back"]); }
    // NV-14 / NV-06: back from a tab's root returns to the previous tab; Profile asks first when edited.
    else if (state.signed && ["dashboard", "foodLog", "foods", "mealPlan", "profile"].includes(ui.page)) { event.preventDefault(); if (!backToPreviousTab()) dispatch(["tab", "day"]); draw(); }
    return;
  }
  if (event.key !== "Tab" || !ui.modal) return;
  const dialog = activeDialog();
  if (!dialog) return;
  const focus = availableFocus(dialog);
  const index = focus.indexOf(document.activeElement);
  const next = V.modalTabWrap(index, focus.length, event.shiftKey);
  if (next !== null) {
    event.preventDefault();
    (focus[next] || dialog).focus({ preventScroll: true });
  }
});
document.addEventListener("scroll", hideIconTooltip, { capture: true, passive: true });
// Decorative motion never runs in a hidden browser tab.
function updatePreviewVisibility(){document.documentElement.toggleAttribute("data-preview-hidden",document.hidden);}
document.addEventListener("visibilitychange",updatePreviewVisibility);
updatePreviewVisibility();
window.addEventListener("resize", hideIconTooltip);

theme.value = readStorage(storageKey + "-theme") || "system";
// DX-40: the app's own Theme setting wins over the device theme picked above the preview.
function applyTheme() {
  const chosen = { Light: "light", Dark: "dark" }[state.settings.theme] || theme.value;
  if (document.documentElement.dataset.theme !== chosen) document.documentElement.dataset.theme = chosen;
}
applyTheme();
theme.addEventListener("change", () => {
  applyTheme();
  try { localStorage.setItem(storageKey + "-theme", JSON.stringify(theme.value)); } catch { /* Theme works for this visit. */ }
});
// Review controls are presentation-only: no demo state mutation, redraw, or lost input.
for (const name of reviewControls) {
  const control = document.querySelector("#preview-" + name);
  const key = storageKey + "-review-" + name;
  const saved = readStorage(key);
  if (Array.from(control.options).some(option => option.value === saved)) control.value = saved;
  const apply = () => { document.documentElement.setAttribute("data-preview-" + name, control.value); };
  apply();
  control.addEventListener("change", () => {
    apply();
    hideIconTooltip();
    try { localStorage.setItem(key, JSON.stringify(control.value)); } catch { /* Review works for this visit. */ }
  });
}
buildControl?.addEventListener("change", () => {
  ui.build = buildControl.value === "site" ? "site" : "play";
  draw();
});
let offlineTimer;
connections.addEventListener("change", () => {
  ui.mode = connections.value;
  clearTimeout(offlineTimer);
  ui.offlineShown = false;
  if (ui.mode === "offline") offlineTimer = setTimeout(() => { ui.offlineShown = ui.mode === "offline"; draw(); }, V.OFFLINE_AFTER_MS);
  if(ui.draftDesign&&ui.mode==="terms-updated"&&state.signed&&!ui.termsGate&&state.previewTermsVersion!==V.updatedVersion&&!ui.busy){
    state.previewRequiredTermsVersion=V.updatedVersion;persist();
    ui.page="signIn";ui.termsGate=V.termsGate(state,"updated");close(true);open("termsAcceptance");
  }
  if(ui.mode==="health-unavailable"||!state.settings.steps){delete ui.stepRead;delete ui.stepRefreshToken;ui.stepsRefreshing=false;}
  ui.backupChecked = false;
  ui.dataRecovery = null;
  if (ui.page === "dashboard") checkDashboardHealth();
  draw();
});
// CG-22: a calorie-goal fixture sets the demo Profile to its invented details, on Automatic, and supplies its
// Health Connect weight and activity days. Demo data keeps the Profile as it is.
if (calorieFixture) {
  calorieFixture.value = state.calorieFixture || "";
  calorieFixture.addEventListener("change", () => {
    const fixture = V.CalorieGoal.fixture(calorieFixture.value, V.today);
    state.calorieFixture = fixture ? fixture.id : "";
    delete state.calorieHistory;
    if (fixture) {
      state.profile = { ...state.profile, ...fixture.profile };
      if (ui.page === "profile") for (const key of Object.keys(fixture.profile)) delete ui.fields[key];
    }
    persist();
    draw();
  });
}
if (proteinFixtureSelect) {
  proteinFixtureSelect.value = state.proteinFixture || "";
  proteinFixtureSelect.addEventListener("change", () => {
    const fixture = PreviewProteinGoal.fixture(proteinFixtureSelect.value, V.today);
    state.proteinFixture = fixture ? fixture.id : "";
    if (fixture) {
      state.profile = { ...state.profile, ...fixture.profile };
      if (ui.page === "profile") for (const key of Object.keys(fixture.profile)) delete ui.fields[key];
    }
    persist();
    draw();
  });
}
// AW-23: a fixture sets the demo allergies and adds its invented food to My Foods, where it can be opened.
if (allergenFixtureSelect) {
  allergenFixtureSelect.addEventListener("change", () => {
    const fixture = PreviewAllergen.fixture(allergenFixtureSelect.value);
    state.foods = state.foods.filter(food => food.id !== 900);
    if (fixture) {
      state.profile = { ...state.profile, allergies: fixture.allergies };
      state.foods.unshift({ id: 900, amount: 100, unit: "g", kcal: 100, p: 1, c: 20, f: 1, ...fixture.food });
    } else state.profile = { ...state.profile, allergies: [] };
    persist();
    draw();
  });
}
if (bodyControlSelect) {
  bodyControlSelect.value = state.bodyFixture || "";
  bodyControlSelect.addEventListener("change", () => {
    state.bodyFixture = bodyControlSelect.value;
    // The typed fixture is a newer entry over the older Health Connect reading.
    if (state.bodyFixture === "typed") {
      state.profile = { ...state.profile, weightKg: "75.0", weightSaved: V.today };
      state.bodyFixture = "reading";
    }
    ui.bodyDirty = {};
    if (ui.page === "profile") { delete ui.fields.weightKg; delete ui.fields.heightCm; }
    persist();
    draw();
  });
}
resetButton.addEventListener("click", () => dispatch(["open", "resetDemo"]));

// DC-07a: a font that arrives after the first draw re-wraps the text and changes the page height. A chat that
// was following the newest message stays at its end instead of opening short of it.
document.fonts?.addEventListener("loadingdone", () => {
  if (ui.page !== "day" || ui.dayFollow[state.dayChat] === false) return;
  const body = app.querySelector(".app:not(.screen-fade-out) .body");
  if (body) body.scrollTo({ top: body.scrollHeight, behavior: "instant" });
});

draw();

// LK-53: main screens give a little past their ends and spring back; sheets and dialogs do not.
(function edgeBounce() {
  const max = 96;
  let offset = 0, lastY = null, release = null, target = null;
  const reduced = () => matchMedia("(prefers-reduced-motion: reduce)").matches;
  const scroller = event => {
    const body = event.target?.closest?.(".body");
    return body && !body.closest(".dialog") && !reduced() ? body : null;
  };
  const atStart = body => body.scrollTop <= 0;
  const atEnd = body => Math.ceil(body.scrollTop + body.clientHeight) >= body.scrollHeight;
  const paint = body => { body.style.transform = offset ? "translateY(" + offset + "px)" : ""; };
  const settle = body => {
    if (!body) return;
    offset = 0;
    body.style.transition = "transform " + Motion.ms.sheet + "ms " + Motion.ease.standard; // LK-62 spatial settle
    paint(body);
    setTimeout(() => { if (!offset) body.style.transition = ""; }, Motion.ms.sheet + 20);
  };
  const move = (body, delta) => {
    body.style.transition = "";
    if (offset && Math.sign(offset) !== Math.sign(delta)) offset = V.edgeRelease(offset, delta);
    else if ((delta > 0 && atStart(body)) || (delta < 0 && atEnd(body))) offset = V.edgePull(offset, delta, max);
    else return;
    paint(body);
  };
  app.addEventListener("wheel", event => {
    const body = scroller(event);
    if (!body || !event.deltaY) return;
    move(body, -event.deltaY);
    clearTimeout(release);
    if (offset) release = setTimeout(() => settle(body), 120);
  }, { passive: true });
  app.addEventListener("touchstart", event => {
    target = scroller(event);
    lastY = event.touches[0]?.clientY ?? null;
  }, { passive: true });
  app.addEventListener("touchmove", event => {
    const y = event.touches[0]?.clientY;
    if (!target || lastY == null || y == null) return;
    move(target, y - lastY);
    lastY = y;
  }, { passive: true });
  const end = () => { if (target && offset) settle(target); target = null; lastY = null; };
  app.addEventListener("touchend", end, { passive: true });
  app.addEventListener("touchcancel", end, { passive: true });
})();
