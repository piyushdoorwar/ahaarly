"use strict";

const V = Ahaarly;
const storageKey = "ahaarly-figma-preview-v1";
const app = document.querySelector("#app");
const toastNode = document.querySelector("#toast");
const profileKeys = new Set(Object.keys(V.seed().profile));
const samplePhoto = "assets/mark.svg";
let stored;
try { stored = JSON.parse(localStorage.getItem(storageKey)); } catch { /* The session still works with storage disabled. */ }
let state = stored || V.seed();
const ui = {
  page: state.signed ? "day" : "signIn",
  data: {}, history: [], modal: null, overlayHistory: [], period: "Today",
  usagePeriod: "Today", fields: {}, query: "", composer: "", photo: "", error: "",
  foodMessages: [], draft: null, weekDate: V.today,
  updateBanner: state.update === "available" && !state.installed
};
let toastTimer;
let lastFocus;

function el(tag, classes = "", text) {
  const node = document.createElement(tag);
  node.className = classes;
  if (text !== undefined) node.textContent = text;
  return node;
}
function add(parent, children) { for (const child of children.flat(Infinity)) if (child) parent.append(child); return parent; }
function labelIcon(name) {
  const icon = el("span", "icon");
  icon.setAttribute("aria-hidden", "true");
  icon.style.setProperty("--mask", 'url("assets/' + name + '.svg")');
  return icon;
}
function act(classes, label, action, children = [label]) {
  const button = el("button", classes);
  button.type = "button";
  if (label) button.setAttribute("aria-label", label);
  add(button, children);
  if (action) button.addEventListener("click", () => dispatch(action));
  else button.disabled = true;
  return button;
}
function fieldControl(d) {
  const label = el("label", "field");
  add(label, [el("span", "", d.label)]);
  const input = el(d.input === "textarea" ? "textarea" : d.input === "select" ? "select" : "input");
  input.name = d.key;
  if (d.input === "select") {
    for (const value of d.options) { const option = el("option", "", value || "Optional"); option.value = value; input.append(option); }
  } else if (input.tagName === "INPUT") {
    input.type = ["decimal", "numeric"].includes(d.input) ? "text" : d.input;
    if (d.input === "decimal" || d.input === "numeric") input.inputMode = d.input;
    if (d.input === "date") input.max = V.today;
    if (d.input === "file") input.accept = d.key === "image" ? "image/*" : "application/json,.json";
  }
  if (d.input !== "file") input.value = d.value ?? "";
  if (d.input === "file") input.addEventListener("change", () => { if (input.files[0]) readFile(d.key, input.files[0]); });
  else input.addEventListener("input", () => {
    if (ui.modal) ui.modal.draft[d.key] = input.value;
    else if (d.key === "query") ui.query = input.value;
    else ui.fields[d.key] = input.value;
    if (d.input === "search") refreshFilter(d.key);
  });
  label.append(input);
  return label;
}
function block(d) {
  const children = () => d.children.map(block);
  switch (d.type) {
    case "text": return el("p", "t " + d.style + " " + d.tone, d.text);
    case "col": return add(el("div", "col"), children());
    case "row": return add(el("div", "row " + d.mode), children());
    case "card": return add(el("div", "card"), children());
    case "section": return add(el("section", "section"), [d.title && el("h2", "t title", d.title), children()]);
    case "center": return add(el("div", "centered"), children());
    case "rule": return el("div", "divider rule");
    case "button": return act("button " + d.variant + (d.block ? " block" : ""), d.label, d.action);
    case "google": return act("button secondary block", "Continue with Google", d.action, [el("span", "google", "G"), "Continue with Google"]);
    case "chip": {
      const chip = act("chip" + (d.selected ? " selected" : ""), d.label, d.action);
      chip.setAttribute("aria-pressed", Boolean(d.selected));
      return chip;
    }
    case "icon": return act("icon-button", d.label, d.action, [labelIcon(d.name)]);
    case "link": return act("link-row", d.label, d.action, [
      d.name && labelIcon(d.name),
      add(el("span", "copy"), [el("strong", "", d.label), d.detail && el("small", "", d.detail)]),
      d.trailing && el("span", "trailing", d.trailing), labelIcon("next")
    ]);
    case "switch": {
      const button = act("switch-row", d.label, d.action, [add(el("span", "copy"), [el("strong", "", d.label), d.detail && el("small", "", d.detail)]), el("span", "switch" + (d.checked ? " on" : ""))]);
      button.setAttribute("role", "switch");
      button.setAttribute("aria-checked", Boolean(d.checked));
      return button;
    }
    case "field": return fieldControl(d);
    case "filter": { const list = add(el("div", "col"), children()); list.dataset.filter = d.key; return list; }
    case "mark": { const image = el("img", "mark"); image.src = samplePhoto; image.alt = "Ahaarly"; return image; }
    case "avatar": {
      const classes = "avatar" + (d.large ? " large-avatar" : "");
      if (d.photo) { const image = el("img", classes); image.src = d.photo; image.alt = "Profile photo"; return image; }
      return el("span", classes, V.initials(d.name) || "•");
    }
    case "account": return add(el("div", "card"), [add(el("div", "row"), [block({ type: "avatar", name: d.name }), add(el("div", "col"), [el("strong", "", d.name), el("small", "muted", d.email)])]), children()]);
    case "message": {
      const message = d.action ? act(d.role + "-message", "", d.action, [d.text]) : el("p", "t " + d.role + "-message", d.text);
      if (d.action) message.addEventListener("contextmenu", event => { event.preventDefault(); dispatch(d.action); });
      return message;
    }
    case "photo": {
      const image = el("img", "sample-photo" + (d.thumb ? " thumb" : ""));
      image.alt = "Attached photo";
      image.src = d.src;
      if (!d.thumb && ui.zoom) image.style.transform = "scale(" + ui.zoom + ")";
      return d.action ? act("look", "Open photo", d.action, [image]) : image;
    }
    case "food": return act("look", d.label, d.action, [
      add(el("div", "card row between nowrap"), [
        add(el("span", "col"), [el("strong", "title", d.label), d.detail && el("small", "muted", d.detail)]),
        add(el("span", "col"), [el("strong", "bodyMedium", d.value), el("small", "muted", d.portion)])
      ])
    ]);
    case "proposal": return act("look", "Edit " + d.food.name, d.action, [
      add(el("div", "row between"), [el("strong", "bodyMedium", d.food.name), el("strong", "bodyMedium", V.number(d.food.kcal) + " kcal")]),
      el("p", "t label muted", V.portion(d.food) + " · " + d.food.meal),
      el("p", "t label muted", V.macros(d.food)),
      d.food.low && el("span", "label warning", "Check this")
    ]);
    case "metrics": return add(el("div", "metrics"), d.items.map(([label, value]) => add(el("div", "metric"), [el("span", "label muted", label), el("strong", "", String(value))])));
    case "meter": {
      const total = d.values.length === 1 ? 100 : d.values.reduce((sum, [value]) => sum + value, 0);
      return add(el("div", "meter"), d.values.map(([value, color]) => { const segment = el("span"); segment.style.width = (total ? value / total * 100 : 0) + "%"; segment.style.setProperty("--series", "var(--" + color + ")"); return segment; }));
    }
    case "bars": {
      const max = Math.max(1, ...d.items.map(item => item[2]));
      return add(el("div", "bars"), d.items.map(([key, label, value]) => {
        const bar = el("i");
        bar.style.height = (Math.max(3, value / max * 92)) + "px";
        const button = act("", label + " · " + V.number(value), [d.action, key], [bar, label]);
        button.setAttribute("aria-pressed", key === d.selected);
        return button;
      }));
    }
    case "facts": return add(el("div", "col facts"), children());
    case "dateNav": return add(el("div", "row between nowrap"), [
      act("icon-button", "Previous day", ["shiftDay", -1], [labelIcon("previous")]),
      add(el("div", "date-label"), [act("button text", d.label, ["open", "date"], [el("strong", "title", d.label), el("span", "label muted", d.detail !== d.label ? " · " + d.detail : "")])]),
      act("icon-button", "Next day", d.next ? ["shiftDay", 1] : null, [labelIcon("next")])
    ]);
    case "calendar": {
      const date = new Date(d.selected + "T12:00:00Z");
      const first = d.selected.slice(0, 7) + "-01";
      const start = new Date(first + "T12:00:00Z").getUTCDay();
      const length = new Date(Date.UTC(date.getUTCFullYear(), date.getUTCMonth() + 1, 0)).getUTCDate();
      return add(el("div", "calendar"), [
        ["S", "M", "T", "W", "T", "F", "S"].map(day => el("span", "label center muted", day)),
        Array.from({ length: start }, () => el("span")),
        Array.from({ length }, (_, i) => {
          const day = V.addDate(first, i);
          return act("chip" + (day === d.selected ? " selected" : ""), String(i + 1), day <= V.today ? ["form", "date", day] : null);
        })
      ]);
    }
    case "review": return reviewTable(d);
    case "composer": return composer(d);
    case "scanner": return add(el("div", "scanner"), [labelIcon("barcode")]);
    default: return el("div");
  }
}

function reviewTable(d) {
  const header = add(el("tr"), ["Item / time / meal", ...V.nutrients.map(([, name, unit]) => name + " (" + unit + ")")].map(label => el("th", "", label)));
  const rows = d.foods.map((f, index) => add(el("tr"), [
    add(el("td"), [act("", "Edit " + f.name, ["open", "editItem", { index, proposal: d.source === "chat", review: d.source !== "chat", returnReview: d.source }], [f.name]), el("div", "muted", f.time + " · " + f.meal)]),
    V.nutrients.map(([key]) => el("td", "", V.number(f[key])))
  ]));
  const total = add(el("tr"), [el("th", "", "Total"), V.nutrients.map(([key]) => el("td", "", V.number(d.foods.reduce((sum, food) => sum + Number(food[key] || 0), 0))))]);
  return add(el("div", "table"), [add(el("table"), [add(el("thead"), [header]), add(el("tbody"), [rows, total])])]);
}
function composer(d) {
  const field = el("textarea");
  field.value = d.text || "";
  field.rows = 1;
  field.name = "composer";
  field.placeholder = "Message Ahaarly";
  field.setAttribute("aria-label", "Message Ahaarly");
  const send = act("icon-button send", "Send", ["send"], [labelIcon("send")]);
  send.disabled = !ui.composer.trim() && !ui.photo;
  field.addEventListener("input", () => { ui.composer = field.value; send.disabled = !field.value.trim() && !ui.photo; });
  field.addEventListener("keydown", event => { if (event.key === "Enter" && !event.shiftKey && !event.isComposing) { event.preventDefault(); if (!send.disabled) dispatch(["send"]); } });
  return add(el("div", "col"), [
    d.photo && add(el("div", "row"), [
      block({ type: "photo", src: d.photo, thumb: true, action: ["open", "photo", { src: d.photo }] }),
      act("icon-button", "Remove photo", ["removePhoto"], [labelIcon("close")])
    ]),
    add(el("div", "composer"), [act("icon-button", "Add attachment", ["open", "attachments", { editor: d.editor }], [labelIcon("add")]),
      field, act("icon-button", "Dictate", ["open", "dictation"], [labelIcon("mic")]), send])
  ]);
}
function draw() {
  const oldBody = app.querySelector(".body");
  const scroll = oldBody?.dataset.page === ui.page ? oldBody.scrollTop : 0;
  const view = V.page(state, ui);
  const surface = el("main", "app " + (view.className || ""));
  if (view.title) {
    const h = el("h1", "", view.title);
    if (view.subtitle) h.append(el("small", "", view.subtitle));
    add(surface, [add(el("header", "app-header" + (view.chat ? " chat" : "")), [
      view.leading ? block(view.leading) : view.back && act("icon-button", "Back", ["back"], [labelIcon("back")]), h,
      view.actions && add(el("div", "header-actions"), view.actions.map(block))
    ])]);
  }
  const body = add(el("div", "body"), view.children.map(block));
  body.dataset.page = ui.page;
  surface.append(body);
  if (view.footer) surface.append(add(el("footer", "app-footer"), view.footer.map(block)));
  const overlay = V.overlay(state, ui);
  if (overlay) {
    const shade = el("div", "overlay " + overlay.kind);
    const dialog = el("section", "dialog");
    dialog.setAttribute("role", "dialog");
    dialog.setAttribute("aria-modal", "true");
    dialog.setAttribute("aria-label", overlay.title || (overlay.kind === "drawer" ? "Chat menu" : "Actions"));
    dialog.tabIndex = -1;
    const header = add(el("header", "dialog-header"), [el("h2", "", overlay.title), act("icon-button", "Close", ["close"], [labelIcon("close")])]);
    add(dialog, [header, add(el("div", "dialog-body"), overlay.children.map(block)), overlay.footer && add(el("footer", "drawer-footer"), overlay.footer.map(block))]);
    shade.append(dialog);
    shade.addEventListener("click", event => { if (event.target === shade) dispatch(["close"]); });
    for (const child of surface.children) {
      child.inert = true;
      child.setAttribute("aria-hidden", "true");
    }
    surface.append(shade);
  }
  app.replaceChildren(surface);
  body.scrollTop = scroll;
}
function refreshFilter(key) {
  const container = app.querySelector('[data-filter="' + key + '"]');
  const view = ui.modal ? V.overlay(state, ui) : V.page(state, ui);
  const filter = view?.children.find(node => node.type === "filter" && node.key === key);
  if (container && filter) container.replaceChildren(...filter.children.map(block));
}
function notify(message) {
  toastNode.hidden = false;
  toastNode.textContent = message;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => { toastNode.hidden = true; }, 3200);
}
function persist() {
  try { localStorage.setItem(storageKey, JSON.stringify(state)); } catch { /* Keep the active session in memory. */ }
}
function open(id, data = {}, replace = false) {
  if (!ui.modal) lastFocus = document.activeElement?.getAttribute("aria-label");
  if (ui.modal && !replace && ui.modal.id !== "welcome") ui.overlayHistory.push(ui.modal);
  ui.modal = { id, data: data || {}, draft: {} };
  ui.zoom = 1;
}
function close(all = false) {
  if (all) ui.overlayHistory.length = 0;
  ui.modal = all ? null : ui.overlayHistory.pop() || null;
}
function go(page, data = {}) {
  ui.history.push({ page: ui.page, data: ui.data });
  close(true);
  ui.page = page;
  ui.data = data || {};
  ui.fields = {};
  if (page === "foods") ui.query = "";
}
function back(force = false) {
  if (ui.page === "foodChat" && ui.foodMessages.length && !force) { open("discardDraft"); return; }
  close(true);
  Object.assign(ui, ui.history.pop() || { page: state.signed ? "day" : "signIn", data: {} });
  ui.fields = {};
  ui.error = "";
}
function day() { return state.chats.find(c => c.id === state.dayChat) || state.chats[0]; }
function nextId() { return state.nextId++; }
function newChat(date = "") {
  const item = { id: nextId(), title: date === V.today ? "Today's chat" : date ? V.dateLabel(date) : "New chat", date, messages: [] };
  state.chats.unshift(item);
  return item;
}
function selectChat(chat) {
  if (!chat) return;
  state.dayChat = chat.id;
  state.date = chat.date || V.today;
  ui.page = "day";
  ui.history = [];
  ui.composer = "";
  ui.error = "";
  close(true);
}
function selectDate(date) {
  if (!validDate(date)) { notify("Choose a valid date up to today."); return; }
  state.date = date;
  if (ui.page === "day") selectChat(state.chats.find(c => c.date === date) || newChat(date));
  else close(true);
}
const validDate = value => /^\d{4}-\d{2}-\d{2}$/.test(value || "") && value <= V.today && Number.isFinite(Date.parse(value));
const value = input => String(input ?? "").trim();
const amount = input => Number(value(input).replace(",", "."));
const isPositive = input => Number.isFinite(amount(input)) && amount(input) > 0;
const loggedTime = input => /^([01]\d|2[0-3]):[0-5]\d$/.test(input || "");
function addUsage(feature) {
  state.calls.unshift({ id: nextId(), feature, input: 832, output: 247, write: 120, read: state.calls.length ? 512 : 0, date: V.today, time: "14:" + String(20 + state.calls.length % 35), model: state.settings.model });
}
function responseTo(text, photo) {
  const input = text.toLowerCase();
  const currentDate = day().date || V.today;
  const time = "13:05";
  const meal = V.meals.find(name => input.includes(name.toLowerCase())) || "Lunch";
  if (/^(what|show|how|tell|suggest|recommend|compare|can you)/.test(input) && !/\b(log|had|ate|drank)\b/.test(input)) {
    const today = state.foodLog.filter(item => item.date === currentDate);
    return { text: /protein|calor|log|total|today/.test(input) ?
      "Your food log for this day has " + today.length + " entries, totaling " + V.number(today.reduce((sum, row) => sum + row.kcal, 0)) + " kcal." :
      "Try a bowl of dal with roti and plain curd. Adjust the portions to your appetite and goals." };
  }
  const drinks = [];
  if (/water|drink|coffee|tea|mL\b/i.test(input)) {
    const match = input.match(/(\d+(?:\.\d+)?)\s*(ml|l|litre|liter)\b/i);
    drinks.push({ name: /coffee/.test(input) ? "Coffee" : /\btea\b/.test(input) ? "Tea" : "Water", amount: match ? Number(match[1]) * (match[2] === "ml" ? 1 : 1000) : 250, date: currentDate, time });
  }
  const foods = ["roti", "dal", "curd"].flatMap((name, i) => {
    if (!input.includes(name)) return [];
    const f = [V.roti, V.dal, V.curd][i];
    const match = input.match(new RegExp("(\\d+(?:\\.\\d+)?)\\s*(?:bowls? of |pieces? of )?" + name));
    const quantity = match ? Number(match[1]) : f.amount;
    return [{ ...scaleFood(f, quantity, f.unit), date: currentDate, time, meal, low: name === "curd" }];
  });
  if (/oats/.test(input)) foods.push({ ...scaleFood(V.product, 40, "g"), date: currentDate, time, meal });
  if (!foods.length && !drinks.length) {
    const name = photo && !text ? "Meal from photo" : text.replace(/^(i (ate|had)|log)\s+/i, "").slice(0, 64);
    foods.push({ ...V.dal, name: name || "Meal from photo", meal, date: currentDate, time, low: true, kcal: 320 });
  }
  return { text: foods.length ? "Here’s my estimate. Check the portions before saving." : "I’ve prepared a drink entry for you to review.", proposal: { foods, drinks } };
}
function reply(chat, text, photo) {
  const result = responseTo(text, photo);
  chat.messages.push({ role: "assistant", text: result.text });
  delete chat.pending;
  if (result.proposal) chat.proposal = result.proposal;
  addUsage("Chat");
}
function send() {
  const text = value(ui.composer);
  const photo = ui.photo;
  if (!text && !photo) return;
  ui.composer = "";
  ui.photo = "";
  ui.error = "";
  const message = { role: "user", text: text || "Attached photo", photo };
  if (ui.page === "foodChat") {
    ui.foodMessages.push(message);
    if (!state.settings.key) { ui.error = "Add an API key to continue."; return; }
    const previous = ui.draft || V.product;
    ui.draft = { ...previous, id: ui.data.id, name: photo || /oats/i.test(text) ? "Rolled oats" : text.replace(/^(add|save|create)\s+/i, "").split(/[,.]/)[0].slice(0, 72) };
    const serving = text.match(/(\d+(?:\.\d+)?)\s*(g|ml|serving|bowl|piece)\b/i);
    if (serving) { ui.draft.amount = Number(serving[1]); ui.draft.unit = serving[2]; }
    const kcal = text.match(/(\d+(?:\.\d+)?)\s*(kcal|calories)\b/i);
    if (kcal) ui.draft.kcal = Number(kcal[1]);
    ui.foodMessages.push({ role: "assistant", text: "I prepared a saved food draft. Review the reference portion and nutrient values." });
    addUsage("My Foods");
    return;
  }
  const current = day();
  if (current.proposal) { ui.composer = text; ui.photo = photo; notify("Review or discard the current estimate before sending another message."); return; }
  current.messages.push(message);
  if (!state.settings.key) { current.pending = true; ui.error = "Add an API key to connect Claude."; return; }
  reply(current, text, photo);
}
function scaleFood(food, quantity, unit) {
  const ratio = quantity / Number(food.amount || 1);
  const result = { ...food, amount: quantity, unit };
  for (const [key] of V.nutrients) result[key] = Math.round(Number(food[key] || 0) * ratio * 10) / 10;
  return result;
}
function upsert(list, item) {
  if (!item.id) item.id = nextId();
  const index = list.findIndex(row => row.id === item.id);
  if (index < 0) list.push(item);
  else list[index] = item;
}
function saveReview(source) {
  const chat = day();
  const pending = source === "chat" ? chat.proposal : ui.review;
  if (!pending) return;
  for (const food of pending.foods) upsert(state.foodLog, { ...food, synced: state.settings.nutrition });
  for (const drink of pending.drinks) upsert(state.drinks, { ...drink, synced: state.settings.syncDrinks });
  if (pending.saveFood) saveProduct(pending.saveFood);
  const count = pending.foods.length + pending.drinks.length;
  if (source === "chat") {
    chat.saved = "Logged " + count + (count === 1 ? " item" : " items") + (pending.foods.length ? ", " + V.number(pending.foods.reduce((sum, f) => sum + Number(f.kcal), 0)) + " kcal" : "");
    delete chat.proposal;
  }
  ui.review = null;
  close(true);
  notify(count === 1 ? "Entry saved" : count + " entries saved");
}
function saveProduct(food) {
  const existing = state.foods.find(f => f.code && f.code === food.code);
  upsert(state.foods, { ...food, id: existing?.id || food.id });
}
function review(foods, drinks = [], saveFood) {
  ui.review = { foods, drinks, saveFood };
  close(true);
  open("review", { source: "manual" });
}

function snapshot() {
  const { chats, foodLog, foods, drinks, profile, nextId, dayChat } = state;
  return JSON.parse(JSON.stringify({ chats, foodLog, foods, drinks, profile, nextId, dayChat }));
}
function prepareRestore(copy) {
  if (!copy || !["chats", "foodLog", "foods", "drinks"].every(key => Array.isArray(copy[key])) || !copy.chats.length || !copy.profile) {
    notify("Choose a valid Ahaarly preview backup.");
    return;
  }
  ui.restore = copy;
  ui.restoreCount = copy.chats.length + " chats · " + copy.foods.length + " saved foods · " + copy.foodLog.length + " food entries";
  open("restore", {}, true);
  draw();
}
async function readFile(key, file) {
  try {
    if (file.size > 10 * 1024 * 1024) { notify("Choose a file under 10 MB."); return; }
    if (key === "backupFile") { prepareRestore(JSON.parse(await file.text())); return; }
    const reader = new FileReader();
    reader.addEventListener("load", () => dispatch(["setPhoto", ui.modal?.data.target, String(reader.result)]));
    reader.readAsDataURL(file);
  } catch { notify("Couldn't open the selected file."); }
}
function exportBackup() {
  const url = URL.createObjectURL(new Blob([JSON.stringify(snapshot(), null, 2)], { type: "application/json" }));
  const anchor = el("a");
  anchor.href = url;
  anchor.download = "ahaarly-backup-" + V.today + ".json";
  anchor.click();
  setTimeout(() => URL.revokeObjectURL(url), 1500);
  notify("Backup exported");
}
function lookup(code, data) {
  if (!/^\d{8}$|^\d{12,14}$/.test(code)) {
    open("barcode", { ...data, code, problem: "Enter a valid 8, 12, 13 or 14 digit barcode." }, true);
    return;
  }
  const saved = state.foods.find(f => f.code === code);
  if (saved || [V.product.code, "3017620422003"].includes(code)) {
    open("packaged", { origin: data.origin, food: saved || { ...V.product, code } }, true);
  } else open("barcode", { origin: data.origin, code, missing: true }, true);
}

function dispatch(action) {
  const [id, a, b] = action;
  const m = ui.modal || { data: {}, draft: {} };
  const data = m.data;
  const draft = m.draft;
  const previousModal = ui.modal?.id;
  switch (id) {
    case "go": go(a, b); break;
    case "back": back(); break;
    case "open": open(a, b); break;
    case "close": close(); break;
    case "signIn":
      state.signed = true;
      selectChat(day());
      if (!state.askedNutrition) { state.askedNutrition = true; open("welcome"); }
      break;
    case "signInError": close(true); ui.error = "Couldn't sign in. Try again."; break;
    case "signOut":
      state.signed = false;
      close(true);
      Object.assign(ui, { page: "signIn", history: [], data: {}, fields: {}, composer: "", photo: "", error: "" });
      break;
    case "newChat": selectChat(newChat()); break;
    case "openDay": selectChat(state.chats.find(c => c.date === a) || newChat(a)); break;
    case "selectChat": selectChat(state.chats.find(c => c.id === a)); break;
    case "shiftDay": selectDate(V.addDate(state.date, a)); break;
    case "applyDay": selectDate(draft.date || state.date); break;
    case "openLog": state.date = a; go("foodLog"); break;
    case "suggestTitle": draft.name = day().messages.find(m => m.role === "user")?.text.slice(0, 36) || "Meals and notes"; addUsage("Chat titles"); break;
    case "rename": {
      const chat = state.chats.find(c => c.id === a);
      if (!value(draft.name)) { if (draft.name === undefined) close(); else notify("Enter a title."); break; }
      if (chat) chat.title = value(draft.name).slice(0, 65);
      close(); break;
    }
    case "form": draft[a] = b; break;
    case "formToggle": draft[a] = !(draft[a] ?? (a === "scale")); break;
    case "drinkAmount": draft.amountMode = a; if (a === "250 mL") draft.amount = 250; break;
    case "period": ui.period = a; ui.weekDate = state.date; break;
    case "weekDate": ui.weekDate = a; break;
    case "metric": ui.metric = a; break;
    case "usagePeriod": ui.usagePeriod = a; break;
    case "usageBar": ui.usageBar = a; break;
    case "send": send(); break;
    case "retryChat": {
      if (!state.settings.key) { go("ai"); break; }
      const chat = day();
      const latest = [...chat.messages].reverse().find(m => m.role === "user");
      if (latest) reply(chat, latest.text, latest.photo);
      ui.error = ""; break;
    }
    case "dictate": ui.composer = [ui.composer, "I had two rotis and a bowl of dal for lunch."].filter(Boolean).join(" "); close(true); break;
    case "samplePhoto": dispatch(["setPhoto", a, samplePhoto]); return;
    case "setPhoto":
      if (a === "profile") state.profile.photo = b;
      else if (a === "barcode") { ui.photo = b; go("foodChat"); }
      else ui.photo = b;
      close(true); break;
    case "removePhoto": ui.photo = ""; break;
    case "removeProfilePhoto": state.profile.photo = ""; break;
    case "zoom": ui.zoom = Math.min(3, Math.max(1, (ui.zoom || 1) + a * 0.5)); break;
    case "copyMessage": {
      const text = day().messages[a]?.text;
      if (text) {
        if (navigator.clipboard?.writeText) navigator.clipboard.writeText(text).then(() => notify("Copied"), () => notify("Clipboard unavailable in this preview"));
        else notify("Clipboard unavailable in this preview");
      }
      close(true); break;
    }
    case "discardProposal": delete day().proposal; notify("Estimate discarded"); break;
    case "removeProposalItem": day().proposal?.foods.splice(a, 1); close(); break;
    case "saveReview": saveReview(a); break;
    case "applyItem": {
      const rows = data.proposal ? day().proposal?.foods : data.review ? ui.review?.foods : state.foodLog;
      const index = data.proposal || data.review ? data.index : rows.findIndex(f => f.id === data.id);
      const old = rows?.[index];
      if (!old) break;
      const changed = { ...old, ...draft };
      if (!value(changed.name) || !value(changed.unit) || !isPositive(changed.amount) || !validDate(changed.date) || !loggedTime(changed.time)) { notify("Check the item name, portion, and date or time."); break; }
      const scaled = changed.scale === false ? old : scaleFood(old, amount(changed.amount), changed.unit);
      for (const [key] of V.nutrients) {
        if (draft[key] !== undefined && (!Number.isFinite(amount(draft[key])) || amount(draft[key]) < 0)) { notify("Enter nonnegative nutrient values."); return; }
        changed[key] = draft[key] === undefined ? scaled[key] : amount(draft[key]);
      }
      changed.amount = amount(changed.amount);
      if (data.id) {
        review([changed]);
      } else { rows[index] = changed; close(); }
      break;
    }
    case "reviewServing": {
      const f = state.foods.find(food => food.id === a);
      if (!f) break;
      const requested = draft.amount ?? f.amount;
      const unit = value(draft.unit ?? f.unit);
      const sameUnit = unit.toLowerCase() === f.unit.toLowerCase();
      const equivalent = unit.toLowerCase() === value(f.equivalentUnit).toLowerCase() && isPositive(f.equivalent);
      if (!isPositive(requested) || (!sameUnit && !equivalent)) { notify("Use the saved unit or its known weight or volume."); break; }
      const basis = equivalent && !sameUnit ? { ...f, amount: f.equivalent } : f;
      review([{ ...scaleFood(basis, amount(requested), unit), id: undefined, date: state.date, time: "14:30", meal: "Snack" }]);
      break;
    }
    case "deleteLog": state.foodLog = state.foodLog.filter(f => f.id !== a); close(true); notify("Food entry removed"); break;
    case "retryFood": {
      if (!state.settings.nutrition) { open("permission", { key: "nutrition" }); break; }
      const food = state.foodLog.find(f => f.id === a);
      if (food) food.synced = true;
      notify("Synced to Health Connect"); break;
    }
    case "saveDrink": {
      const rows = data.proposal ? day().proposal?.drinks : state.drinks;
      const previous = data.proposal ? rows?.[data.index] : rows.find(f => f.id === data.id);
      const drink = { name: "Water", amount: 250, time: "14:30", date: state.date, ...previous, ...draft };
      if (draft.type && draft.type !== "Other nonalcoholic drink") drink.name = draft.type;
      if (draft.amountMode === "My bottle") drink.amount = amount(draft.bottle ?? 750) / (draft.bottleSize === "Half bottle" ? 2 : 1);
      if (!value(drink.name) || !isPositive(drink.amount) || !validDate(drink.date) || !loggedTime(drink.time)) { notify("Check the drink name, amount, and date or time."); break; }
      drink.amount = amount(drink.amount);
      drink.synced = state.settings.syncDrinks;
      if (data.proposal && rows) rows[data.index] = drink;
      else upsert(state.drinks, drink);
      close(); notify(data.proposal ? "Drink updated" : "Drink saved"); break;
    }
    case "deleteDrink": state.drinks = state.drinks.filter(drink => drink.id !== a); close(); notify("Drink removed"); break;
    case "syncDrinks": for (const drink of state.drinks) drink.synced = true; close(); notify("Drinks synced"); break;
    case "lookup": lookup(value(draft.code ?? data.code), data); break;
    case "scanSample": lookup(V.product.code, data); break;
    case "scanUnknown": lookup("9999999999999", data); break;
    case "barcodeFallback": {
      const f = { name: "", brand: "", amount: 100, unit: "g", code: data.code };
      if (a) { go("foodChat"); ui.draft = f; ui.foodMessages = []; open("pickPhoto", { target: "composer", mode: "camera" }); }
      else open("foodEditor", { barcode: true, food: f, origin: data.origin });
      break;
    }
    case "reviewPackaged": {
      const f = data.food;
      const quantity = draft.amount ?? 40;
      const time = draft.time || "14:30";
      if (!isPositive(quantity) || !loggedTime(time)) { notify("Enter a valid amount and time."); break; }
      review([{ ...scaleFood(f, amount(quantity), f.unit), id: undefined, date: state.date, time, meal: draft.meal || "Snack" }], [], draft.add ? f : undefined); break;
    }
    case "savePackaged": saveProduct(data.food); close(true); notify("Saved to My Foods"); break;
    case "draftFood": go("foodChat", { id: a }); ui.draft = a ? state.foods.find(f => f.id === a) : null; ui.foodMessages = []; ui.composer = ""; break;
    case "saveFood": {
      const source = data.food || (data.draft ? ui.draft : data.id ? state.foods.find(f => f.id === data.id) : state.foodLog.find(f => f.id === data.fromLog));
      const f = { amount: 1, unit: "serving", ...source, ...draft };
      if (!value(f.name) || !value(f.unit) || !isPositive(f.amount) || !["kcal", "p", "c", "f"].every(key => value(f[key]) && Number.isFinite(amount(f[key])) && amount(f[key]) >= 0)) {
        notify("Enter a name, reference portion, and calories, protein, carbs, and fat."); break;
      }
      for (const [key] of V.nutrients) f[key] = amount(f[key]);
      f.amount = amount(f.amount);
      if (data.fromLog) delete f.id;
      if (data.origin === "day") { close(true); open("packaged", { food: f, origin: "day" }); break; }
      saveProduct(f); close(true);
      if (data.draft && ui.page === "foodChat") back(true);
      notify("Saved to My Foods"); break;
    }
    case "deleteSaved": state.foods = state.foods.filter(f => f.id !== a); back(true); notify("Saved food removed"); break;
    case "leaveFoodChat": ui.foodMessages = []; ui.draft = null; ui.photo = ""; ui.composer = ""; back(true); break;
    case "saveProfile": {
      const changed = Object.fromEntries(Object.entries(ui.fields).filter(([key]) => profileKeys.has(key)));
      if (changed.year && (amount(changed.year) < 1900 || amount(changed.year) > 2026)) { notify("Enter a birth year between 1900 and 2026."); break; }
      for (const key of ["calories", "protein", "fluids", "steps"]) if (changed[key] !== undefined) {
        if (changed[key] && !isPositive(changed[key])) { notify("Enter a positive number for each target."); return; }
        changed[key] = amount(changed[key]);
      }
      Object.assign(state.profile, changed); back(true); notify("Profile saved"); break;
    }
    case "choice": state.settings[a] = b; close(); break;
    case "saveKey":
      if (!value(draft.apiKey ?? ui.fields.apiKey)) { notify("Enter a value or use the demo key."); break; }
      // The preview only tracks whether setup is complete. Entered values are discarded.
      ui.fields.apiKey = ""; state.settings.key = true; close(); notify("Demo key saved"); break;
    case "demoKey": ui.fields.apiKey = ""; state.settings.key = true; close(); notify("Demo key saved"); break;
    case "removeKey": state.settings.key = false; close(); notify("Key removed"); break;
    case "toggle":
      if (a === "diagnosticsEnabled") state.settings[a] = !(state.settings[a] ?? true);
      else if (a !== "updates" && !state.settings[a]) open("permission", { key: a });
      else state.settings[a] = !state.settings[a];
      break;
    case "allowPermission": state.settings[a] = true; close(ui.page === "day" || previousModal === "permission" && !ui.overlayHistory.length); notify("Permission granted"); break;
    case "denyPermission": close(); notify("Permission declined"); break;
    case "managePermission": state.settings[a] = !state.settings[a]; break;
    case "clearUsage": state.calls = []; close(); notify("Usage cleared"); break;
    case "connectDrive": state.drive = true; close(); notify("Google Drive connected"); break;
    case "disconnectDrive": state.drive = false; notify("Google Drive disconnected"); break;
    case "backupDrive":
      state.driveFiles.unshift({ id: nextId(), label: "Ahaarly backup · " + V.dateLabel(V.today), size: "Demo backup", copy: snapshot() });
      state.driveFiles = state.driveFiles.slice(0, 5); notify("Backup saved to demo Drive"); break;
    case "prepareRestore": prepareRestore(state.driveFiles.find(f => f.id === a)?.copy); return;
    case "sampleBackup": {
      const sample = V.seed();
      prepareRestore({ chats: sample.chats, foodLog: sample.foodLog, foods: sample.foods, drinks: sample.drinks, profile: sample.profile, nextId: sample.nextId, dayChat: sample.dayChat });
      return;
    }
    case "restore":
      if (ui.restore) {
        for (const key of ["chats", "foodLog", "foods", "drinks", "profile", "dayChat"]) state[key] = ui.restore[key] ?? state[key];
        state.nextId = Math.max(state.nextId, Number(ui.restore.nextId || 0));
        ui.restore = null; selectChat(day()); notify("Backup restored");
      }
      break;
    case "retryRestore": ui.page = "day"; notify("Restore completed"); break;
    case "deleteDrive": state.driveFiles = []; close(true); notify("Drive backups deleted"); break;
    case "exportBackup": exportBackup(); break;
    case "dismissRestore": ui.restoreOffer = false; break;
    case "checkUpdates":
      state.update = state.installed ? "current" : "available"; ui.updateBanner = !state.installed;
      notify(state.installed ? "You're up to date" : "Update available"); break;
    case "dismissUpdate": ui.updateBanner = false; break;
    case "install": state.installed = true; state.update = "current"; ui.updateBanner = false; close(); notify("Demo update installed"); break;
    default: return;
  }
  persist();
  draw();
  if (ui.modal?.id !== previousModal) {
    if (ui.modal) app.querySelector(".dialog")?.focus();
    else if (lastFocus) Array.from(app.querySelectorAll("button")).find(button => button.getAttribute("aria-label") === lastFocus)?.focus();
  }
  if (id === "send" || id === "retryChat" || id === "saveReview") {
    const content = app.querySelector(".body");
    if (content) content.scrollTop = content.scrollHeight;
  }
}

document.addEventListener("keydown", event => {
  if (event.key === "Escape") { if (ui.modal) dispatch(["close"]); else if (ui.history.length) dispatch(["back"]); }
  if (event.key !== "Tab" || !ui.modal) return;
  const dialog = app.querySelector(".dialog");
  const focus = Array.from(dialog.querySelectorAll("button:not([disabled]), input, select, textarea"));
  const first = focus[0];
  const last = focus.at(-1);
  if (event.shiftKey && (document.activeElement === first || document.activeElement === dialog)) { event.preventDefault(); last?.focus(); }
  else if (!event.shiftKey && document.activeElement === last) { event.preventDefault(); first?.focus(); }
});

draw();
