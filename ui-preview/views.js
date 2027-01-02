"use strict";

const Ahaarly = (() => {
  const D = typeof module === "object" ? require("./demo.js") : PreviewDemo;
  const I = typeof module === "object" ? require("./label-insights.js") : PreviewInsights;
  const N = typeof module === "object" ? require("./navigation-review.js") : PreviewNavigation;
  const O = typeof module === "object" ? require("./onboarding.js") : PreviewOnboarding;
  const CG = typeof module === "object" ? require("./calorie-goal.js") : PreviewCalorieGoal;
  const PG = typeof module === "object" ? require("./protein-goal.js") : PreviewProteinGoal;
  const B = typeof module === "object" ? require("./billing.js") : PreviewBilling;
  let today = D.today;
  const { demo, meals, nutrients, coreNutrients, extraNutrients, roti, product, dateLabel, addDate,
    number, portion, macros, sum, packagedAmount } = D;

  // View descriptions are rendered as interactive HTML.
  const AL = typeof module === "object" ? require("./allergen.js") : PreviewAllergen;
  const node = (type, props = {}, children = []) => ({ type, ...props, children: children.flat(Infinity).filter(Boolean) });
  const t = (text, style = "bodyMedium", tone = "") => node("text", { text: String(text), style, tone });
  const col = (...children) => node("col", {}, children);
  const compactGroup = (...children) => node("structured", {className:"compact-info-group"}, children);
  const row = (mode, ...children) => node("row", { mode }, children);
  const card = (...children) => node("card", {}, children);
  const statusCard = (...children) => node("structured",{className:"settings-status-card"},children);
  // BK-28 / UC-22: the one note on the Backup screen, the same text as the app.
  const BACKUP_NOTE = "Backs up automatically. Keeps five restore points.";
  const statusHeading = (title,subtitle,action) => node("structured",{className:"settings-status-heading"},[node("structured",{className:"settings-heading-copy"},[t(title,"title"),subtitle&&t(subtitle,"bodyMedium","muted")]),action]);
  const infoNote = text => node("infoNote",{text});
  const disclosure = (label,ui,key,...children) => node("structured",{className:"settings-disclosure"},[
    {...button(label,["toggleSettingsDetail",key],"text",true),expanded:!!ui.settingsDetails?.[key]},
    ui.settingsDetails?.[key] && children
  ]);
  const officialLink = (label,url) => node("officialLink",{label,url});
  const section = (title, ...children) => node("section", { title }, children);
  // UC-36: one small line under a section heading.
  const sectionNote = text => t(text, "bodyMedium", "muted");
  const center = (...children) => node("center", {}, children);
  const button = (label, action, variant = "primary", block = false, name) => node("button", { label, action, variant, block, name });
  const icon = (name, label, action, tooltip = false) => node("icon", { name, label, action, tooltip });
  const glyph = (name, key) => node("inlineIcon", { name, key });
  // PK-17b: the shared/not shared status is one muted line at the bottom of a saved food.
  const shareStatusLine = (food, settings) => {
    const line = D.catalogShareLine(food, settings);
    return line && row("catalog-share-line", glyph("share"), t(line.text, "label", "muted"),
      line.action && button(line.action, ["shareSavedFood", food.id], "text"));
  };
  const statusLine = (text, state) => node("status", { text, state });
  // LR-18: one status line; its indicator is off while the rows show theirs.
  const captureStatusLine = (work, slow) => t(!work.phoneDone ? "Reading your photos…" : work.secondLook ? "Reading the original label…"
    : slow ? "Still working. This can take a little longer." : "Working on your request…", "bodyMedium", "muted");
  const mealIcon = meal => ({
    Breakfast: "meal-breakfast", Lunch: "meal-lunch", Dinner: "meal-dinner", Snack: "meal-snack"
  })[meal] || "meal-unknown";
  const foodSourceIcon = food => ({ my_food: "saved-food", barcode: "packaged-food" })[food.source];
  const chip = (label, action, selected, check) => node("chip", { label, action, selected, check });
  const link = (label, detail, action, trailing = "", name = "") => node("link", { label, detail, action, trailing, name });
  // LK-21 shared ActionSheetRow: one action per row in a sheet, no navigation chevron.
  const sheetAction = (label, action, name = "", { detail = "", danger = false } = {}) => node("link", { label, detail, action, name, sheet: true, danger });
  const field = (label, key, value = "", input = "text", options = []) => node("field", { label, key, value, input, options });
  const photoRetentionOptions = ["7 days", "30 days", "90 days", "Keep forever"];
  const toggle = (label, checked, action, detail = "") => node("switch", { label, checked, action, detail });
  const mark = (filled = false) => node("mark", { filled });
  const avatar = (name, photo = "", large = false) => node("avatar", { name, photo, large });
  const message = (role, text, action) => node("message", { role, text, action });
  const metrics = (...items) => node("metrics", { items });
  const meter = (...values) => node("meter", { values });
  const bars = (items, selected, action) => node("bars", { items, selected, action });
  // LK-27: share Send eligibility and the reason with the renderer and dispatch.
  function composerSendReason(enabled, listening, hasContent, gone = "") {
    if (gone) return gone; // FU-10
    if (!enabled) return "Wait for the current action to finish.";
    if (listening) return "Finish or cancel dictation to send.";
    if (!hasContent) return "Type a message or attach a photo.";
    return "";
  }
  // DC-10 / LK-24/26/27: fixture camera state, not a real device permission or capture.
  function cameraCaptureFeedback(ready, busy, error) {
    if (busy) return {label: "Taking photo…", enabled: false, reason: ""};
    if (!ready) return {label: "Capture photo", enabled: false, reason: "Starting camera…"};
    return {label: error ? "Retry capture" : "Capture photo", enabled: true, reason: error || ""};
  }
  const MAX_ATTACHMENTS = 4;
  // DC-09 / LK-27: barcode availability is independent of photo capacity.
  function attachmentCapacity(count, hasBarcode, enabled = true) {
    const reason = count >= MAX_ATTACHMENTS ? `Maximum ${MAX_ATTACHMENTS} photos per message. Remove a photo to add another.` : "";
    return {reason, canAddPhoto: enabled && !reason, canOpen: enabled && (!reason || hasBarcode)};
  }
  /** UC-26: still blocks where the rows will stand, drawn after a quiet 400 ms. */
  const loadingRows = page => node("loadingBlocks", { page, heights: [72, 72, 72] });
  const CATALOG_HITS = [{ name: "Vegetable upma mix", brand: "Example Foods", quantity: "200 g" }, { name: "Oat upma mix", brand: "Example Foods", quantity: "400 g" }];
  // UC-27: catalog search, one fixture for each of its states.
  const catalogSearch = (ui, draft) => {
    const asked = draft.asked, hits = asked === undefined ? [] : CATALOG_HITS.filter(h => h.name.toLowerCase().includes(asked.trim().toLowerCase()));
    return asked === undefined ? null : ui.mode === "loading" ? loadingRows("catalog results")
      : ui.mode === "offline" ? t("No connection. Saved foods still work.", "bodyMedium", "warning")
      : ui.mode === "catalog-unavailable" ? col(t("Couldn't search the catalog. Try again.", "bodyMedium", "warning"), button("Retry", ["form", "asked", asked], "text"))
      : hits.length ? hits.map(h => card(t(h.name, "title"), t(h.brand + " · " + h.quantity, "bodyMedium", "muted")))
      : t("No products match. Try the brand name, or scan the barcode.", "bodyMedium", "muted");
  };
  // QR-07: the limit of each free text field, by its label; a counter shows for the last tenth.
  const TEXT_LIMITS = { "Food name": 120, Name: 120, Brand: 120, "Product name": 120, "Product size": 80, "Pack size": 80, Size: 80, "Drink name": 80,
    Title: 80, Unit: 30, "Equivalent unit (g or mL)": 30, Portion: 60, "Anything else": 300, "Add a food": 40, "Other allergy": 80, "Other cuisine": 80, Ingredients: 5000 };
  // NV-18: long-pressing the app icon, in this order.
  const SHORTCUTS = ["Log food", "Take photo", "Scan barcode", "Add water"];
  // DC-19: what the draft holds after shared items join it.
  function shareInto(draft, items) {
    const photos = items.flatMap(item => item.photos || []), kept = draft.remainingPhotos?.length || 0;
    const slots = Math.max(0, MAX_ATTACHMENTS - draft.photos.length - kept);
    const composer = items.reduce((text, item) => {
      const more = String(item.text || "").trim();
      return !more ? text : (text.trim() ? text.trimEnd() + "\n" + more : more).slice(0, COMPOSER_LIMIT);
    }, draft.composer || "");
    const message = photos.length > slots ? "Only 4 photos fit in one message."
      : items.some(item => item.refused) ? "Couldn't open that photo. Try Choose photos." : "";
    return { composer, photos: [...draft.photos, ...photos.slice(0, slots)], message };
  }
  const COMPOSER_LIMIT = 4000, PLANNER_LIMIT = 600, SHORTENED = "Shortened to fit.";
  const textLimit = label => TEXT_LIMITS[label] || 0;
  const limitCounter = (length, limit) => limit && length * 10 >= limit * 9 ? length.toLocaleString("en-US") + " of " + limit.toLocaleString("en-US") : "";
  // UC-28: said once above a composer, two seconds after the connection went.
  const OFFLINE_LINE = "No connection. Plain entries, saved foods and drinks still work.", OFFLINE_AFTER_MS = 2000;
  const offlineLine = ui => ui.offlineShown && ui.mode === "offline" ? [row("estimate-note offline-line", glyph("info"), t(OFFLINE_LINE, "label", "muted"))] : [];
  // NC-14: one line above a past chat's composer; the button wraps under it at large text.
  const pastChatNote = (chat, busy) => { const date = D.chatNoteDay(chat);
    return date ? [node("structured", { className: "row between past-chat-note", live: true }, [t("Adding to " + dateLabel(date), "bodyMedium"),
      button("Go to today", busy ? null : ["goToToday"], "text")])] : []; };
  // NC-17: in today's empty chat, the way back to a card of yesterday that was neither saved nor discarded.
  const unsavedCardNote = (s, chat, busy) => { const card = chat.date === today && !chat.messages.length && !chat.proposal && D.unsavedYesterday(s.chats);
    return card ? [button(dateLabel(card.date) + " has food not saved", busy ? null : ["openUnsaved", card.chat, card.index], "secondary", true)] : []; };
  const compose = (ui, editor = false, disabled = false, foodLog = []) => node("composer", { text: ui.composer, photos: ui.photos, editor, disabled,
    change: editor ? null : D.changeStrip(ui.change, foodLog),
    identityHint: ui.labelHint && D.photoIdentityIssue(ui.photos,editor?ui.data?.catalogBarcode:null) ? ui.labelHint : "",
    productChoices: ui.labelHint && (ui.page === "day" || editor && !ui.data?.seeding && !ui.sourceFood && (ui.data?.catalogBarcode || !ui.data?.id && !ui.draft && !ui.foodMessages?.length)) ? D.productPhotoChoices(ui.photos,editor?ui.data?.catalogBarcode:null) : [],
    remainingPhotos: ui.remainingPhotos || [], referenceText: ui.referenceText || "" });
  const screen = (title, children, opts = {}) => ({ title, children: children.flat(Infinity).filter(Boolean), ...opts });
  const modal = (title, children, kind = "alert", opts = {}) => screen(title, children, { kind, ...opts });
  const go = (page, data) => ["go", page, data];
  const open = (page, data, replace = false) => ["open", page, data, replace];
  // TS-05: protein green, carbs blue, fat orange wherever the three share a split.
  const macroColour = { p: "series3", c: "series1", f: "series2" };
  // TS-05: no targets in the strip; the macro split is the point.
  // TS-06: tapping the strip opens the log of the chat's day.
  const totalsStrip = (rows, date) => {
    const macros = [["Protein", "p", macroColour.p, 4], ["Carbs", "c", macroColour.c, 4], ["Fat", "f", macroColour.f, 9]];
    const energy = macros.map(([, key, color, factor]) => [sum(rows, key) * factor, color]).filter(([amount]) => amount > 0);
    const figures = ["Calories " + number(sum(rows, "kcal")) + " kcal", ...macros.map(([label, key]) => label + " " + number(sum(rows, key)) + " grams")];
    return node("structured", { className: "day-totals col", action: ["openLog", date],
      ariaLabel: figures.join(", ") + ". Open food log for " + dateLabel(date).replace(",", "") }, [
      // TS-03: four top-aligned columns, label above value.
      node("structured", { className: "totals-figures" }, [
        col(row("nowrap macro-label", t("Calories", "label", "muted")),
          row("baseline nowrap", t(number(sum(rows, "kcal")), "label totals-value totals-kcal"))),
        macros.map(([label, key, color]) => col(
          row("nowrap macro-label", node("structured", { className: "macro-dot " + color }), t(label, "label", "muted")),
          t(number(sum(rows, key)) + " g", "label totals-value")))
      ]),
      node("meter", { values: energy, segmented: true, decorative: true })
    ]);
  };
  const foodDayLabel = date => date === today ? "Today" : date === addDate(today, -1) ? "Yesterday" : dateLabel(date);
  const dashboardMetrics = [
    { label: "Calories", unit: "kcal", key: "kcal", target: "calories", source: "otherNutrition", color: "accent" },
    { label: "Protein", unit: "g", key: "p", target: "protein", source: "otherNutrition", color: "series3" },
    { label: "Fluids", unit: "mL", key: "amount", target: "fluids", source: "otherDrinks", color: "series1" },
    { label: "Steps", unit: "steps", key: "steps", target: "steps", source: "steps", color: "series3" }
  ];
  const lastSeven = () => Array.from({ length: 7 }, (_, i) => addDate(today, i - 6));
  let recentDays = lastSeven();
  // DC-03: the date moves on while the page stays open.
  function refreshDay(now) {
    if (!D.refreshDay(now)) return false;
    today = D.today; recentDays = lastSeven();
    Object.assign(api, { today });
    return true;
  }
  const byDate = (rows, date) => rows.filter(x => x.date === date);
  // LK-102: a chat holding saved food or drinks stays.
  const chatDeletable = chat => !(chat?.messages || []).some(m => m.saved?.foods?.length || m.saved?.drinks?.length);
  const logOrigin = (s, id) => s.chats.flatMap(chat => chat.messages.flatMap((message, index) =>
    message.saved?.foods?.includes(id) ? [{ chat: chat.id, index }] : [])).at(0);
  const initials = name => (name || "").trim().split(/\s+/).slice(0, 2).map(part => part[0]).join("").toUpperCase();
  function profileBlockReason(p, year = new Date().getFullYear()) {
    if(String(p.notes??"").length>300 && p.notesEdited) return "Use at most 300 characters for Anything else.";
    // CG-16a: optional weight and height use the same field-reason pattern (LK-27).
    const measure = CG.fieldReason("weight", p.weightKg) || CG.fieldReason("height", p.heightCm);
    if (measure) return measure;
    const ranges = [["year",1900,year,"Enter a birth year between 1900 and " + year],
      // CG-11: the calories field is only on screen, and only validated, in Fixed mode.
      ...(CG.calorieMode(p) === "fixed" ? [["calories",500,10000,"Enter calories between 500 and 10000"]] : []),
      ...(PG.mode(p) === "fixed" ? [["protein",1,1000,"Enter protein between 1 and 1000 g"]] : []),
      ["fluids",1,2147483647,"Enter a positive whole-number fluid target"],
      ["steps",1,2147483647,"Enter a positive whole-number step target"]];
    for (const [key,min,max,message] of ranges) {
      const typed = D.wholeNumber(p[key]);
      if (String(p[key] ?? "").trim() && (typed === null || typed < min || typed > max)) return message;
    }
    if (p.glassMl !== undefined) { const reason = D.glassSizeReason(p.glassMl); if (reason) return reason; }
    return "";
  }
  const profileSave = (s,ui) => node("profileSave", {
    reason: profileBlockReason({...s.profile,...ui.fields,notesEdited:Object.hasOwn(ui.fields||{},"notes")}), error:ui.profileSaveError,
    busy: Boolean(ui.busy), changed: N.dirtyPage(s,ui), pending: ui.busy?.operation === "profileSave"
  });
  const profileFields = p => ({
    name: field("Name", "name", p.name), year: field("Birth year", "year", p.year, "number"),
    sex: field("Sex", "sex", p.sex, "select", ["", "Female", "Male", "Other"]),
    // PR-16 / CG-01: the Profile goal the automatic calorie goal uses.
    goal: field("Goal", "goal", p.goal, "select", ["", ...Object.values(CG.GOAL_LABELS)]),
    activity: field("Activity level", "activity", p.activity, "select", ["", "Sedentary", "Lightly active", "Moderately active", "Very active"]),
    // CG-16a: optional, local, used only for the automatic calorie goal.
    weight: {...field("Weight (kg)", "weightKg", p.weightKg, "decimal"), suffix:"kg", invalid: !!CG.fieldReason("weight", p.weightKg)},
    height: {...field("Height (cm)", "heightCm", p.heightCm, "decimal"), suffix:"cm", invalid: !!CG.fieldReason("height", p.heightCm)},
    calories: {...field("Calories per day", "calories", p.calories, "decimal"),suffix:"kcal"},
    protein: {...field("Protein per day", "protein", p.protein, "decimal"),suffix:"g"},
    notes: field("Anything else", "notes", p.notes, "textarea"),
    fluids: {...field("Fluids per day", "fluids", p.fluids, "decimal"),suffix:"mL"}, steps: field("Steps per day", "steps", p.steps, "decimal")
  });
  // 41 CG-02/CG-06: the preview's Health Connect readings for the goal. Offline or unavailable reads give none,
  // so the goal uses Profile values and no activity credit (CG-09a, HC-04). Fixtures are invented (CG-22).
  const demoPastSteps = [6400, 5540, 4135, 5326, 4878, 4230];
  // MP-82, MP-83: today's targets and today's food, as the planner checks them.
  function planTargets(s, ui) {
    const automatic = CG.calorieMode(s.profile) === "automatic", goal = automatic ? automaticGoal(s, ui) : null;
    const protein = PG.mode(s.profile) === "automatic" ? automaticProtein(s, ui) : null;
    return { calories: automatic ? (goal.ok ? goal.goal : 0) : Number(s.profile.calories) || 0,
      protein: protein ? (protein.ok ? protein.grams : 0) : Number(s.profile.protein) || 0, sex: s.profile.sex };
  }
  function planLogged(s) {
    const foods = s.foodLog.filter(food => food.date === today);
    return { slots: [...new Set(foods.map(food => String(food.meal || "").toLowerCase()))], calories: sum(foods, "kcal"), protein: sum(foods, "p") };
  }
  function calorieHealth(s, ui) {
    if (["offline", "health-unavailable"].includes(ui?.mode)) return { weights: [], heights: [], days: [] };
    const protein = s.proteinFixture && PG.fixture(s.proteinFixture, today);
    if (protein) return { weights: [], heights: [], days: protein.days };
    const f = s.calorieFixture && CG.fixture(s.calorieFixture, today);
    const health = f ? f.health : { weights: [], heights: [], days: demoPastSteps.map(steps => ({ steps })) };
    if (!s.bodyFixture) return health;
    return { ...health, ...bodyReadings(s, ui) };
  }
  // CG-28: invented Health Connect weight and height readings for Personal information.
  function bodyReadings(s, ui) {
    if (ui?.mode === "health-unavailable" || ["denied", "failed"].includes(s.bodyFixture)) return { weights: [], heights: [] };
    if (s.bodyFixture) return { weights: [{ value: 72.4, date: addDate(today, -4) }], heights: [{ value: 172, date: addDate(today, -40) }] };
    const f = s.calorieFixture && CG.fixture(s.calorieFixture, today);
    return f ? { weights: f.health.weights, heights: f.health.heights } : { weights: [], heights: [] };
  }
  const BODY_KEYS = { weightKg: ["weight", "weightSaved"], heightCm: ["height", "heightSaved"] };
  function bodyContext(s, ui, key) {
    const [kind, savedKey] = BODY_KEYS[key];
    return [kind, { value: s.profile[key], date: s.profile[savedKey] }, bodyReadings(s, ui)[kind + "s"]];
  }
  function bodyFieldView(s, ui, key) {
    const [kind, saved, records] = bodyContext(s, ui, key);
    return CG.bodyField(kind, ui.fields?.[key], saved, records, today);
  }
  function bodySave(s, ui, key) {
    const [kind, saved, records] = bodyContext(s, ui, key);
    return CG.bodySave(kind, ui.fields?.[key], saved, records);
  }
  // CG-13 / CG-25: the Automatic section uses a typed, unsaved weight or height at once, dated today.
  function withBodyDrafts(s, ui, p) {
    const next = { ...p };
    for (const [key, [, savedKey]] of Object.entries(BODY_KEYS)) {
      if (ui.fields?.[key] === undefined) continue;
      const typed = bodySave(s, ui, key);
      next[key] = typed === undefined ? s.profile[key] : typed;
      next[savedKey] = typed === undefined ? s.profile[savedKey] : typed ? today : "";
    }
    return next;
  }
  function bodyControl(s, ui, key, control) {
    const view = bodyFieldView(s, ui, key);
    return { ...control, value: view.text, body: key, lines: view.lines, spoken: view.spoken,
      showsReading: view.showsReading };
  }
  // CG-26 / CG-27: the reasons there is no reading to show.
  function bodyNotes(s, ui, p) {
    return [t("Used for automatic targets.", "label", "muted"), s.bodyFixture === "failed" && [t("Couldn't read Health Connect.", "bodyMedium", "warning"), button("Retry", ["bodyFixture", "reading"], "text")],
      s.bodyFixture === "denied" && (CG.calorieMode(p) === "automatic" || PG.mode(p) === "automatic") && button("Read from Health Connect", ["bodyFixture", "reading"], "text")];
  }
  // CG-08 / CG-13: today's goal from the given profile values (the draft on Daily targets, saved values elsewhere).
  function automaticGoal(s, ui, p = s.profile) {
    return CG.calorieGoal(CG.goalInputs(p, calorieHealth(s, ui), today));
  }
  // CG-14, PT-15: the rows sit in one bordered card.
  const breakdownCard = rows => node("structured", { className: "calorie-breakdown" }, rows);
  // CG-14: one focusable item per line; the spoken label says minus and plus.
  const calorieLines = result => [
    breakdownCard(result.lines.map(l => node("calorieLine", { label: l.label, amount: l.text, sub: l.sub, spoken: l.spoken }))),
    t(result.from, "label", "muted"),
    result.stale && t(result.stale, "label", "warning")
  ];
  // CG-11, PT-12: one Automatic or Fixed choice for calories and protein, then both targets.
  function targetModeControl(ui, p) {
    const mode = CG.calorieMode(p);
    const choice = mode => ui.busy ? null : ["profileTargetMode", mode];
    return node("segmented", { label: "Calories and protein: Automatic or Fixed", className: "calorie-mode", items: [
      { label: "Automatic", active: mode === "automatic", action: choice("automatic") },
      { label: "Fixed", active: mode === "fixed", action: choice("fixed") }] });
  }
  // CG-13 / CG-15: the Automatic number follows the draft.
  function calorieTargetSection(s, ui, p, fields) {
    if (CG.calorieMode(p) === "fixed") return [fields.calories, node("infoNote", { text: CG.lowFixedNote(p.calories, p.sex), care: true })];
    const result = automaticGoal(s, ui, withBodyDrafts(s, ui, p));
    const toPersonal = ui.busy ? null : ["profileOpen", "personal"];
    return [t("Calorie goal", "titleSmall"), node("structured", { className: "col calorie-auto" }, [
      result.ok ? calorieSummary(result, ui) : [
        result.ageIssue && (result.ageIssue.startsWith("Check") ? link(result.ageIssue, "", toPersonal) : t(result.ageIssue, "bodyMedium")),
        result.rows.map(row => link(row.label, "", toPersonal, "", "add"))],
      result.ok ? !ui.settingsDetails?.calorieHow && t("An estimate, not medical advice.", "label", "muted") : t(CG.ESTIMATE, "label", "muted")])];
  }
  // Daily targets only: the number first, the working behind one info button (the Dashboard sheet keeps the full list).
  function calorieSummary(result, ui) {
    const open = !!ui.settingsDetails?.calorieHow;
    const rows = result.lines.map(l => node("calorieLine", { label: l.label, amount: l.text, sub: l.sub, spoken: l.spoken }));
    return node("structured", { className: "calorie-summary" }, [
      node("structured", { className: "calorie-hero" }, [
        t("Today's goal", "label", "muted"),
        t(number(result.goal) + " kcal", "headline")]),
      node("structured", { className: "settings-disclosure calorie-how" }, [
        { ...button("How it is worked out", ["toggleSettingsDetail", "calorieHow"], "text", true, "info"), expanded: open },
        open && [breakdownCard(rows), t(result.from, "label", "muted"), result.stale && t(result.stale, "label", "warning"),
          t(CG.ESTIMATE, "label", "muted")]])]);
  }
  // PT-02: today's protein target from the given profile values and the same readings as the calorie goal.
  function automaticProtein(s, ui, p = s.profile) {
    return PG.target(CG.goalInputs(p, calorieHealth(s, ui), today), p.strength);
  }
  const proteinLines = result => [
    breakdownCard(result.lines.map(l => node("calorieLine", { label: l.label, amount: l.amount, sub: [l.note, ...l.sub].filter(Boolean), spoken: [l.spoken, ...l.sub].join(". ") }))),
    t(result.from, "label", "muted"),
    result.stale && t(result.stale, "label", "warning")
  ];
  // PT-14: the Automatic number follows the draft.
  function proteinTargetSection(s, ui, p, fields) {
    if (PG.mode(p) === "fixed") return [fields.protein];
    const result = automaticProtein(s, ui, withBodyDrafts(s, ui, p));
    const toPersonal = ui.busy ? null : ["profileOpen", "personal"];
    const open = !!ui.settingsDetails?.proteinHow;
    return [t("Protein per day", "titleSmall"), node("structured", { className: "col calorie-auto" }, [
      result.ok ? node("structured", { className: "calorie-summary" }, [
        node("structured", { className: "calorie-hero" }, [
          t("Today's protein target", "label", "muted"),
          t(number(result.grams) + " g", "headline"),
          result.range && t(result.range, "bodyMedium")]),
        node("structured", { className: "settings-disclosure calorie-how" }, [
          { ...button("How it is worked out", ["toggleSettingsDetail", "proteinHow"], "text", true, "info"), expanded: open,
            accessibleLabel: "How the protein target is worked out" },
          open && [proteinLines(result), t(PG.ESTIMATE, "label", "muted")]]),
        !open && t(PG.SHORT_NOTE, "label", "muted")]) : [
        result.ageIssue && link(result.ageIssue, "", toPersonal),
        result.rows.map(row => link(row, "", toPersonal, "", "add")),
        t(PG.ESTIMATE, "label", "muted")],
      !p.strength && link("Add your strength training", "", toPersonal, "", "add")])];
  }
  // PR-16: one-line summaries on the Profile overview, from the shared draft.
  const profileSummaries = (p, auto, protein) => {
    const n = D.wholeNumber;
    const automatic = CG.calorieMode(p) === "automatic";
    const catalog = D.preferenceCatalog;
    const allergies = (p.allergies || []).length;
    return {
      personal: [p.year && "Born " + p.year, p.goal, p.activity, p.sex].filter(Boolean).join(" · ") || "Not set",
      // PR-17, UC-35: the automatic number is not marked.
      targets: [automatic ? auto?.ok && number(auto.goal) + " kcal" : n(p.calories) && number(n(p.calories)) + " kcal", PG.mode(p) === "automatic" ? protein?.ok && number(protein.grams) + " g protein" : n(p.protein) && number(n(p.protein)) + " g protein",
        n(p.fluids) && number(n(p.fluids)) + " mL", n(p.steps) && number(n(p.steps)) + " steps"].filter(Boolean).join(" · ") || "Not set",
      food: [p.diet && catalog.diet[p.diet], allergies && allergies + (allergies === 1 ? " allergy" : " allergies")].filter(Boolean).join(" · ") || "Not set"
    };
  };
  // AW-12, AW-18: worked out on every draw from the food's text and the allergies now saved.
  const allergenReport = (s, food, packaged) => AL.check(s.profile.allergies, s.profile.otherAllergy,
    { name: food.name, ingredients: food.ingredients, packaged: packaged ?? AL.isPackaged(food) });
  const allergenLines = (report, name) => report.lines.map(l => node("allergenLine", { text: l.text, warning: l.warning,
    spoken: (l.warning ? "Allergy warning, " : "Allergy note, ") + (name || "this food") + ": " + l.text }));
  const allergenNotes = (report, name) => [allergenLines(report, name), report.dishUnmatched && t(AL.DISH_NOTE, "label", "muted")];
  function reviewAllergens(s, foods) {
    const reports = foods.map(f => [f.name, allergenReport(s, f)]);
    return { summary: AL.summary(reports.filter(([, r]) => r.warns).length),
      lines: [reports.filter(([, r]) => r.lines.length).map(([name, r]) => [reports.length > 1 && t(name, "titleSmall"), allergenLines(r, name)]),
        reports.some(([, r]) => r.dishUnmatched) && t(AL.DISH_NOTE, "label", "muted")] };
  }
  function preferenceGroup(p,key,label,busy) {
    const selected=key==="diet"?[p.diet]:key==="mealSlots"?D.planSlots(p):p[key]||[];
    return node("structured", { className: "col form-group" }, [t(label,"title"),row("preference-chips",Object.entries(D.preferenceCatalog[key]).map(([id,name])=>
      chip(name,busy?null:["profileChoice",key,id],selected.includes(id)))),
      selected.filter(id=>id&&!Object.hasOwn(D.preferenceCatalog[key],id)).map(id=>t("Previously saved: "+id,"label","muted")),
      key==="allergies"&&selected.includes("other")&&[field("Other allergy","otherAllergy",p.otherAllergy),t(AL.HELPER,"label","muted")],
      key==="cuisines"&&selected.includes("other")&&field("Other cuisine","otherCuisine",p.otherCuisine)]);
  }
  const unlikelyLine = text => text && t(text, "label", "warning");
  // CF-18: always there in an editor, so typing can fill or clear it in place.
  const unlikelySlot = f => node("structured", { className: "col unlikely-slot" }, [unlikelyLine(D.unlikelyFood(f))]);
  const nutrientFields = (f, extra = false) => (extra ? extraNutrients : coreNutrients)
    .map(([key, label, unit]) => field(label + " (" + unit + ")", key, f[key], "decimal"));
  const foodAmount = new Intl.NumberFormat("en", { useGrouping: false, maximumFractionDigits: 12 });
  const serving = f => f.amount && f.unit ? foodAmount.format(f.amount) + " " + f.unit : "";
  function foodChanges(foods, proposed) {
    const saved = D.savedFoodFor(foods, proposed);
    if (!saved) return null;
    const changes = [];
    const addChange = (label, before, after) => {
      if (before !== after) changes.push({ label, before, after });
    };
    const quantity = (amount, unit) => {
      const input = D.value(amount);
      if (!input) return "";
      const parsed = D.amount(input);
      return [Number.isFinite(parsed) ? String(parsed) : input, D.value(unit)].filter(Boolean).join(" ");
    };

    for (const [key, label] of [["name", "Food name"], ["brand", "Brand"], ["size", "Product size"], ["aliases", "Aliases"]]) {
      addChange(label, D.value(saved[key]), D.value(proposed[key]));
    }
    const savedServing = quantity(saved.amount, saved.unit);
    const proposedServing = quantity(proposed.amount, proposed.unit);
    addChange("Serving size", savedServing, proposedServing);
    addChange("Serving equivalent", quantity(saved.equivalent, saved.equivalentUnit), quantity(proposed.equivalent, proposed.equivalentUnit));
    if (D.canonicalBarcode(saved.code) !== D.canonicalBarcode(proposed.code)) {
      addChange("Barcode", D.value(saved.code), D.value(proposed.code));
    }
    const metadataChanges = changes.length;
    for (const [key, label, unit] of nutrients) {
      addChange(key === "kcal" ? "Calories" : label, quantity(saved[key], unit), quantity(proposed[key], unit));
    }
    return node("foodChanges", { changes, checkServing: savedServing !== proposedServing && metadataChanges === changes.length });
  }
  function logPortionComparison(source, draft) {
    const unit = source.unit.toLowerCase();
    const ratio = draft.equivalentUnit?.toLowerCase() === unit ? Number(draft.equivalent) / Number(source.amount)
      : draft.unit?.toLowerCase() === unit ? Number(draft.amount) / Number(source.amount) : null;
    if (!(ratio > 0)) return null;
    return node("logPortionComparison", {}, [
      t("From your log: " + portion(source) + " = " + number(source.kcal) + " kcal, so " + portion(draft) +
        (draft.equivalent ? " (" + number(draft.equivalent) + " " + draft.equivalentUnit + ")" : "") + " = " + number(source.kcal * ratio) + " kcal", "label", "muted"),
      nutrients.filter(([key]) => source[key] != null && draft[key] != null &&
        Math.abs(Number(draft[key]) - source[key] * ratio) > (source[key] === 0 ? 0 : Math.max(0.5, source[key] * ratio * 0.02)))
        .map(([key, label, unit]) => t(label + " · Differs from your log (" + number(source[key] * ratio) + " " + unit + ")", "label", "warning"))
    ]);
  }
  const labelOrder = ["f", "saturated_fat", "trans_fat", "polyunsaturated_fat", "monounsaturated_fat", "unsaturated_fat",
    "cholesterol", "sodium", "c", "fiber", "sugar", "p"];
  const indentedNutrients = new Set(["saturated_fat", "trans_fat", "polyunsaturated_fat", "monounsaturated_fat", "unsaturated_fat", "fiber", "sugar"]);
  const labeledDate = new Intl.DateTimeFormat("en-GB", { day: "numeric", month: "short", year: "numeric", timeZone: "UTC" });
  const historyDate = date => labeledDate.format(new Date(date + "T12:00:00Z"));
  const chatDate = chat => chat.date || (D.validDate(chat.created) ? chat.created : today);
  const searchableDateFormats = ["en-GB", "en-US"].flatMap(locale =>
    ["short", "long"].map(month => new Intl.DateTimeFormat(locale, { day: "numeric", month, year: "numeric", timeZone: "UTC" })));
  const dateSearchKey = text => folded(text).replace(/\b0+(?=\d)/g, "");
  function chatDateMatches(date, query) {
    if (query === "today") return date === today;
    const key = dateSearchKey(query);
    if (!key) return false;
    const [year, month, day] = date.split("-");
    const numeric = [dateSearchKey(date), dateSearchKey([day, month, year].join(" "))];
    if (/^(\d{4} \d{1,2} \d{1,2}|\d{1,2} \d{1,2} \d{4})$/.test(key)) return numeric.includes(key);
    const labeled = searchableDateFormats.map(format => dateSearchKey(format.format(new Date(date + "T12:00:00Z"))));
    return [...numeric, ...labeled].some(candidate => (" " + candidate).includes(" " + key));
  }
  const labelRule = width => node("structured", { className: "facts-rule facts-rule-" + width });
  const facts = f => {
    const main = labelOrder.map(key => nutrients.find(item => item[0] === key)).filter(([key]) => f[key] != null);
    const extra = extraNutrients.filter(([key]) => !labelOrder.includes(key) && f[key] != null);
    const servingSize = serving(f) + (f.equivalent && f.equivalentUnit ? " (" + foodAmount.format(f.equivalent) + " " + f.equivalentUnit + ")" : "");
    const lines = (values, separateValue) => values.map(([key, label, unit], index) => [
      index > 0 && labelRule("thin"),
      node("nutrientLine", { label, value: foodAmount.format(f[key]) + " " + unit, indented: indentedNutrients.has(key), separateValue })
    ]);
    return node("facts", {}, [
      t("Nutrition facts", "facts-heading"), labelRule("thin"),
      row("between facts-serving", t("Serving size"), t(servingSize || "—")),
      labelRule("heavy"), t("Amount per serving", "facts-caption"),
      row("between facts-energy", t("Calories"), t(f.kcal == null ? "—" : foodAmount.format(f.kcal))),
      labelRule("medium"), lines(main, false),
      extra.length > 0 && [labelRule("heavy"), lines(extra, true)]
    ]);
  };
  function macroSplit(f) {
    const parts = [["p", "Protein", 4, macroColour.p], ["c", "Carbohydrate", 4, macroColour.c], ["f", "Fat", 9, macroColour.f]]
      .map(([key, label, factor, color]) => {
        const grams = Number(f[key] || 0);
        return { label, grams, color, calories: grams * factor };
      });
    const calories = sum(parts, "calories");
    const withShare = parts.map(part => ({ ...part, share: calories ? Math.round(part.calories / calories * 100) : 0 }));
    return node("structured", { className: "macro-split" }, [
      t("Calories from macros", "macro-heading"),
      node("meter", { segmented: true, label: withShare.map(part => part.label + " " + part.share + " percent").join(", "),
        values: parts.filter(part => part.calories > 0).map(part => [part.calories, part.color]) }),
      withShare.map(part => node("macroLegend", { ...part, value: "" }))
    ]);
  }
  const savedFoodDetail = (f, separator = ", ") => [f.brand, f.size].filter(Boolean).join(separator);
  // BK-20, BK-21: a saved food missing a required value is listed as Needs review.
  const missingCore = f => [["kcal", "Energy"], ["p", "Protein"], ["c", "Carbohydrate"], ["f", "Fat"]].filter(([key]) => f[key] == null).map(([, label]) => label);
  const insightNote = "Experimental. Worked out by Ahaarly from the label values we hold, using published thresholds. It is not an FSSAI label or rating, and it can be wrong. If a value is missing or misread, a label may not show, so no label does not mean low. General information, not medical advice. Check the pack for the final word.";
  const insightNumber = n => new Intl.NumberFormat("en",{maximumFractionDigits:3}).format(n);
  const insightPill = (label, kind) => node("insightPill",{label,kind});
  function insightAccess(settings, food, origin, compact=false, placeholder=false) {
    const result = origin==="catalog" ? I.evaluateV2(food,origin,food?.printedServing) : origin==="capture" ? null : I.evaluate(food,origin,food?.printedServing);
    if(origin==="capture"&&settings?.showLabelInsights!==false&&!compact) return t("Nutrition insights not checked: pack classification and values need verification.","bodyMedium","muted");
    const visible = I.show(settings,result,compact);
    const info = visible ? icon("info","About these labels",open("labelInsights",{name:food.name||"Packaged food",result}),true) : null;
    if (compact) return info;
    return visible || placeholder ? node("labelInsightAccess",{hidden:!visible},visible ? [
      result.ruleset==="LI-2026-2"&&t("Nutrition insights","titleSmall"),result.labels.map(l=>insightPill(l.id==="contains_trans_fat"&&result.ruleset==="LI-2026-2"?l.label+" "+result.basis:l.label,l.kind)),info,
      result.ruleset==="LI-2026-2"&&!result.labels.length&&t(result.checks.some(c=>c.reason==="classification_or_basis")?"Not checked: product classification or basis is unverified.":"No badges from the available values. This does not mean low or safe.","bodyMedium","muted")
    ] : []) : null;
  }
  function captureOrigin(food,context={}) {
    if (context.catalog||food?.catalog) return "catalog";
    if (context.saved) return "saved";
    if (food?.source==="label_photo"||food?.source==="web_search"||food?.webResult) return "capture";
    return "";
  }
  const foodRow = (f, action, settings) => node("food", { label: f.name, insight:insightAccess(settings,f,"saved",true),
    detail: missingCore(f).length ? "Needs review: " + missingCore(f).join(", ") : savedFoodDetail(f),
    value: f.kcal == null ? "" : foodAmount.format(f.kcal) + " kcal", portion: serving(f), action, rowId: "food:" + f.id,
    options: action?.[0] === "go" && open("savedFoodOptions", { id: f.id }) });
  const folded = value => value.normalize("NFD").replace(/\p{M}/gu, "").toLowerCase().replace(/[^\p{L}\p{N}]+/gu, " ").trim();
  function recoveryFeedback(kind, busy) {
    const labels = {
      cancel: ["Cancel request", "Verifying cancellation…"],
      restart: ["Start a new account", "Verifying account…"],
      rebind: ["Keep this phone's data", "Reconnecting data…"],
      waitlist: ["Check again", "Checking…"],
      leave: ["Sign out", "Signing out…"]
    };
    const pair = labels[kind] || labels.cancel;
    return { label: pair[busy ? 1 : 0], enabled: !busy };
  }
  const requiresUpdate = (s, ui) => ui.mode === "update-required" && !s.installed;
  // UP-13 4: a required update runs Play's immediate flow in place of the app.
  const requiredUpdate = detail => card(t("Update required", "title"), t(detail), button("Update", ["install"], "primary"));
  const failureCopy = {
    network: "Check your internet connection, then retry.",
    auth: "AI is not available for this account.",
    no_credits: "Not enough credits. Redeem a voucher in Credits, then retry.",
    ambiguous_product: "The photos may describe different products or conflicting labels. Discard this request and send photos of one product at a time."
  };
  // FL-20: the meal, day and time an edit changes to, beside what they were.
  const movedTo = f => {
    const changed = D.logChanges(f.before, f);
    return [changed.includes("meal") && f.meal, changed.includes("date") && dateLabel(f.date), changed.includes("time") && f.time].filter(Boolean);
  };
  const previousDetails = f => {
    if (!f.before) return "";
    const changed = D.logChanges(f.before, f);
    const description = [changed.includes("name") && f.before.name,
      changed.some(key => key === "amount" || key === "unit") && portion(f.before),
      ...nutrients.filter(([key]) => changed.includes(key)).map(([key, label, unit]) => f.before[key] == null ? label + " unreported" : number(f.before[key]) + " " + unit + (key === "kcal" ? "" : " " + label.toLowerCase())),
      changed.includes("meal") && f.before.meal, changed.includes("date") && dateLabel(f.before.date), changed.includes("time") && f.before.time];
    return description.filter(Boolean).join(", ");
  };
  const equivalentButtons = (s, offers, busy) => (offers || []).map(offer => {
    const food = s.foods.find(f => f.id === offer.id);
    if (!food || !D.needsSavedEquivalent(food, offer.unit)) return null;
    const label = /^(g|kg)$/i.test(offer.unit) ? "Add a weight to the saved food" : "Add a volume to the saved food";
    return button(label, busy ? null : open("foodEditor", { id: food.id, equivalentFor: offer.unit }), "text");
  });
  // DH-36, DH-39: one muted line under the item with a 48dp switch; Remember follows once a Not set food is turned On.
  const mealEntries = (s, meal) => byDate(s.foodLog, s.date).filter(f => f.meal === meal).sort((a, b) => (a.time || "").localeCompare(b.time || ""));
  function fluidLine(proposal, i, messageIndex, busy, s, compact, onCard) {
    const food = proposal.foods[i], saved = food.myFoodId == null ? null : s.foods.find(x => x.id === food.myFoodId);
    const drink = (proposal.drinks || []).find(d => d.foodIndex === i);
    const candidate = D.fluidCandidate(saved, food);
    const amount = drink ? drink.amount : proposal.removedFluids?.[i]?.amount ?? candidate;
    if (proposal.resolution === "superseded") return null;
    // DH-35a: the app writes the note; a food switched Off (removedFluids) never shows it.
    if (amount == null) return D.fluidNoteApplies(food, saved, false, Boolean(proposal.removedFluids?.[i]))
      ? node("structured", { className: "row fluid-note" }, [t(D.NOT_COUNTED_NOTE, "label", "muted"),
          button("Add amount", busy ? null : open("addFluidAmount", { message: messageIndex, index: i }), "text")]) : null;
    const on = Boolean(drink);
    // DX-20: on the card a chip; the volume and Remember for this food are in the review sheet.
    if (compact) return node("structured", { className: "row fluid-line" }, [{ ...chip("Hydration " + number(amount) + " mL",
      busy ? null : ["setFluid", messageIndex, i, !on], on), name: "drink",
      accessibleLabel: "Count in hydration, " + number(amount) + " millilitres, " + (on ? "on" : "off") }]);
    return node("structured", { className: "col fluid-line" }, [
      // CF-24: the food's line is right above on the card, so a volume it already says is not repeated.
      node("switch", { label: "Counts in hydration" + (onCard && D.volumeOnFoodLine(food, amount) ? "" : ": " + number(amount) + " mL"), checked: on,
        action: busy ? null : ["setFluid", messageIndex, i, !on], detail: "",
        // CF-24: no review sheet follows this card, so its volume is edited here.
        ...(onCard ? { accessibleLabel: "Count in hydration, " + number(amount) + " millilitres, " + (on ? "on" : "off") } : {}),
        ...(onCard && on ? { edit: { label: "Edit " + drink.name + " volume", action: busy ? null : open("editDrink", { proposal: true, index: proposal.drinks.indexOf(drink), message: messageIndex }) } } : {}) }),
      on && candidate != null && node("switch", { label: "Remember for this food", checked: drink.remember !== false,
        action: busy ? null : ["rememberFluid", messageIndex, i, drink.remember === false] })]);
  }
  // CF-20..CF-24: a Select food card is its own review, so it carries the chips, the allergen lines and Save.
  function chosenReview(proposal, index, busy, s) {
    return node("structured", { className: "col chosen-review" }, [
      node("structured", { className: "row wrap item-amount" }, D.planScales.map(v => ({ ...chip(D.planScaleLabel(v),
        busy ? null : ["chosenScale", index, v], D.chosenScale(proposal) === v), accessibleLabel: D.spokenAmount(v) }))),
      allergenNotes(allergenReport(s, proposal.foods[0]), proposal.foods[0].name),
      fluidLine(proposal, 0, index, busy, s, false, true)]);
  }
  function estimate(proposal, index, busy, s, cardSave) {
    const messages = s.chats.find(c => c.id === s.dayChat)?.messages || [];
    const chosen = D.isSelectFoodCard(messages[index], proposal);
    const save = chosen && cardSave?.message === index && cardSave.chat === s.dayChat ? cardSave : {};
    busy = busy || save.pending;
    // LK-101: a discarded estimate keeps its place for a few seconds with Undo.
    if (proposal.discardPending) return node("structured", { className: "row discarded-line", live: true }, [
      t(chosen ? "Food discarded" : "Estimate discarded", "bodyMedium", "muted"),
      { ...button("Undo", ["undoDiscard", index], "text"), accessibleLabel: "Undo discard" }]);
    const edits = proposal.foods.filter(f => f.before).length;
    const adds = proposal.foods.length - edits + proposal.drinks.length;
    const stale = proposal.foods.some(food => D.changedLogTarget(food, s.foodLog));
    const readonly = proposal.resolution === "superseded";
    // LK-60: the user's own meal photo leads the card at 32px.
    const photo = index == null ? null : D.turnPhoto(messages, index);
    const heading = edits ? node("structured", { className: "row editing-strip" }, [node("inlineIcon", { name: "edit" }),
        t(adds ? "Editing " + edits + (edits === 1 ? " entry" : " entries") + ", adding " + adds
          : "Editing " + edits + " logged " + (edits === 1 ? "entry" : "entries"), "title")])
        : t(proposal.copiedFrom ? "Copied entries to review" : chosen ? "Food to review" : "Nutrition estimate", "title");
    // CF-15: one meal for every new row; edit rows keep theirs.
    const mealControl = !stale && !readonly && adds - proposal.drinks.length > 1;
    const meals = new Set(proposal.foods.filter(f => !f.before).map(f => f.meal)), meal = meals.size === 1 ? [...meals][0] : "Several meals";
    // LK-113: lines, not boxes, separate the meal control, each item and the total.
    const rule = () => node("structured", { className: "rule" });
    const items = [
      ...proposal.foods.map((f, i) => [node("proposal", { food: f, row: i, unlikely: !proposal.resolution && D.unlikelyFood(f), repeat: !proposal.resolution && !f.before && !proposal.copiedFrom && D.repeatLine(f, s.foodLog), was: previousDetails(f), hideMeal: mealControl && f.meal === meal,
          // CF-24b: "From My Foods" above a Select food card already says what the bookmark would.
          plain: chosen, save: !readonly && !chosen && { saved: D.inMyFoods(f, s.foods) && !f.before && !f.capture, hidden: Boolean(f.before || f.capture || stale), action: busy ? null : ["saveProposedFood", index, i] },
          action: busy || stale || readonly ? null : open("editItem", { proposal: true, index: i, message: index }) }),
        !stale && !readonly && (chosen ? chosenReview(proposal, index, busy, s) : fluidLine(proposal, i, index, busy, s, true)),
        // PK-07, LT-12a: what saving will do, and the pack's barcode when the page showed none.
        f.capture && !stale && !readonly && col(t(D.captureStatus(f, s.foods, s.settings), "label", "muted"),
          !f.capture.skip && row("", f.capture.food.source === "web_search" && !f.capture.food.code &&
              button("Scan barcode", busy ? null : ["webBarcode", index, i], "text"),
            D.packagedSaveDefault(s.settings) && button("Don't save", busy ? null : ["skipCapture", index, i], "text")))]),
      // Spec 14: a proposed drink shows its date only when it differs from the chat's food day.
      ...proposal.drinks.map((d, i) => d.foodIndex != null && proposal.foods[d.foodIndex] && !readonly ? null : link(d.name, [number(d.amount) + " mL", d.date && d.date !== D.chatFoodDay(s.chats.find(c => c.id === s.dayChat)) && dateLabel(d.date)].filter(Boolean).join(" · "),
        busy || stale || readonly ? null : open("editDrink", { proposal: true, index: i, message: index }), "", "drink"))
    ].filter(Boolean);
    return node("card", { className: "proposal-card" }, [
      photo ? row("nowrap proposal-heading", node("mealThumb", { src: photo, size: 32 }), heading) : heading,
      proposal.copiedFrom && row("nowrap copied-from", node("inlineIcon", { name: "copy" }), t("Copied from " + dateLabel(proposal.copiedFrom), "label", "muted")),
      mealControl && node("cardMeal", { meal, action: busy ? null : open("cardMeal", { message: index }) }),
      items.map((item, i) => [(i > 0 || mealControl) && rule(), item]),
      rule(),
      proposal.foods.length > 1 && row("between proposal-total", t("This meal", "titleSmall"), t(number(sum(proposal.foods, "kcal")) + " kcal", "large")),
      // CF-14, UC-34: the card carries the one estimate line; its review does not repeat it.
      (proposal.foods.some(f => !["catalog", "my_food", "user"].includes(f.basis) && f.source !== "my_food" && f.myFoodId == null) ||
        proposal.drinks.some(d => d.foodIndex == null)) && t("Estimates, not medical advice.", "label", "muted"),
      readonly ? t("Replaced by the proposal below", "label", "muted") : [
        stale && t("This entry changed since Claude proposed this", "label", "warning"),
        chosen ? node("chosenSave", { message: index, saving: Boolean(save.pending), error: save.error || "", issue: D.chosenSaveIssue(proposal), busy: Boolean(busy),
          discard: ["pendingDiscard", index] })
        : row("proposal-actions", button(edits ? "Review changes" : "Review and save", busy || stale ? null : open("review", { source: "chat", message: index })),
          button("Discard", busy || stale ? null : ["pendingDiscard", index], "text"))
      ]
    ]);
  }
  const receiptRow = (name, title, amount, items, actions = null, sync = [], photo = null, key = null, description = null) => ({
    content: node("structured", { className: "receipt-row", ariaLabel: description }, [photo ? node("mealThumb", { src: photo, size: 32 }) : glyph(name, key), col(
      row("entry-heading", t(title, "titleSmall"), amount && t(amount, "label")),
      items, actions
    )]), sync
  });
  const receiptFoodName = food => [food.name, food.brand, food.size].filter(Boolean).join(", ");
  const receiptItem = (text, amount) => row("entry-heading", t(text), amount && t(amount, "label", "muted"));
  // LK-24/26: one review offer owns feedback, not every receipt in the chat.
  // SC-08 / PK-18: a first label contribution waits for consent, later eligible ones do not.
  // MF-16 / UL-05a: the modal owns the operation and its immutable reviewed target.
  function removalFeedback(modal, busy = false) {
    const deleting = modal?.id === "deleteSaved";
    const pending = Boolean(modal?.pending);
    return {enabled: !pending && !busy, pending,
      label: pending ? deleting ? "Deleting…" : "Clearing…" : deleting ? modal?.error ? "Retry" : "Delete" : "Clear",
      detail: pending ? deleting ? "Deleting…" : "Clearing…" : modal?.error || (busy ? "Wait for the current action to finish." : "")};
  }
  function canStartRemoval(modal, action, id, busy = false) {
    return modal?.id === action && ["deleteSaved","clearUsage"].includes(action) &&
      removalFeedback(modal,busy).enabled && (action !== "deleteSaved" || id != null && id === modal.data?.id);
  }
  // No fixture state changes until persistence acknowledges the candidate.
  function commitRemovalFixture(state, modal, mode, write) {
    if (!modal?.pending || !["deleteSaved","clearUsage"].includes(modal.id) ||
        modal.id === "deleteSaved" && modal.data?.id == null) return {error:"Review the action again."};
    const deleting = modal.id === "deleteSaved";
    const error = deleting ? "Couldn't delete the saved food. Try again." : "Couldn't clear the usage log. Try again.";
    if (mode === (deleting ? "saved-food-delete-failure" : "usage-clear-failure")) return {error};
    const next = structuredClone(state);
    const name = deleting && state.foods.find(food=>food.id === modal.data.id)?.name;
    if (deleting) next.foods = next.foods.filter(food=>food.id !== modal.data.id);
    else next.calls = [];
    try { write(next); } catch (_) { return {error}; }
    return {next, message:deleting ? "Deleted " + (name || "saved food") : "Usage log cleared."};
  }
  // UC-23 Defaults: 4 seconds, or 5 with an action.
  const messageMillis = action => action ? 5000 : 4000;
  // FL-19: Remove in the Food log asks no question.
  const REMOVAL_MILLIS = 10000;
  // MF-22: the same food under the same ID, unless its barcode is on another food now.
  function undoDeletedFood(state, food, at) {
    if (state.foods.some(other => other.id === food.id || food.code && other.code === food.code))
      return "Couldn't undo. This barcode is on another food now.";
    state.foods.splice(at, 0, food);
    return "";
  }
  // MF-23: the barcode alone changes or goes; nutrition, past entries and the catalog stay. Returns a problem or "".
  function changeFoodBarcode(state, id, code) {
    const food = state.foods.find(f => f.id === id), canonical = D.canonicalBarcode(code);
    if (!food || !canonical) return "Enter a valid 8, 12, 13 or 14 digit barcode.";
    if (state.foods.some(f => f.id !== id && D.canonicalBarcode(f.code) === canonical)) return "This barcode is already on another saved food.";
    if (D.canonicalBarcode(food.code) !== canonical) { food.code = canonical; delete food.catalogShare; }
    return "";
  }
  function removeFoodBarcode(state, id) {
    const food = state.foods.find(f => f.id === id), { code, catalogShare } = food;
    delete food.code; delete food.catalogShare;
    return () => {
      const now = state.foods.find(f => f.id === id);
      if (!now || now.code || state.foods.some(f => f.code === code)) return "Couldn't undo. This barcode is on another food now.";
      now.code = code;
      if (catalogShare) now.catalogShare = catalogShare;
      return "";
    };
  }
  // BK-16a / DS-18: browser-only account-bound destructive action fixtures.
  function driveActionFeedback(state, modal, busy = false) {
    const deleting = modal?.id === "deleteDrive";
    const valid = Boolean(state.signed && state.drive && modal?.data?.account === demo.email &&
      ["deleteDrive","driveAccount"].includes(modal?.id));
    const pending = Boolean(modal?.pending);
    return {enabled: valid && !pending && !busy, dismissible: !pending,
      label: pending ? deleting ? "Deleting backups…" : "Disconnecting…" :
        modal?.error ? "Retry" : deleting ? "Delete backups" : "Disconnect",
      detail: pending ? deleting ? "Deleting backups…" : "Disconnecting…" :
        !valid ? "Drive account changed. Close and review again." : modal?.error ||
        (busy ? "Wait for the current action to finish." : "")};
  }
  function canStartDriveAction(state, modal, action, busy = false) {
    return (action === "deleteDrive" && modal?.id === "deleteDrive" ||
      action === "disconnectDrive" && modal?.id === "driveAccount") &&
      driveActionFeedback(state, modal, busy).enabled;
  }
  function commitDriveActionFixture(state, modal, mode, write) {
    const deleting = modal?.id === "deleteDrive";
    if (!modal?.pending || !canStartDriveAction(state,{...modal,pending:false},deleting ? "deleteDrive" : "disconnectDrive"))
      return {error:"Drive account changed. Close and review again."};
    const next = structuredClone(state);
    let error = "";
    if (mode === "offline") error = "No connection. Try again.";
    else if (deleting && mode === "drive-delete-failure") {
      next.driveFiles = next.driveFiles.slice(1);
      next.driveError = "Some backup copies may have been deleted. Retry deletion to remove remaining copies.";
      error = next.driveError;
    } else if (!deleting && mode === "drive-disconnect-failure") {
      next.drivePaused = true;
      next.driveError = "Backups may be paused. Retry disconnect. Existing Drive copies were not deleted.";
      error = next.driveError;
    } else if (deleting) {
      next.driveFiles = [];
      next.driveError = next.drivePaused ? "Backups may be paused. Retry disconnect." : null;
    } else {
      next.drive = false;
      next.drivePaused = false;
      next.driveError = null;
    }
    if (mode === "offline") return {error};
    try { write(next); } catch (_) { return {error:"Couldn't save the simulated result. Try again."}; }
    return {next,error,message:error ? "" : deleting ? "Drive backups deleted" : "Google Drive disconnected"};
  }
  // ST-05b: only a synthetic boolean and cleanup marker are persisted; never key contents.
  function keyRemovalFeedback(state, modal, busy = false) {
    const pending = Boolean(modal?.pending);
    const cleanup = !state.settings.key && Boolean(state.keyCleanupPending);
    const valid = modal?.id === "removeKey" && (state.settings.key || cleanup);
    return {enabled: Boolean(valid && !pending && !busy), dismissible: !pending,
      label: pending ? cleanup ? "Clearing cache…" : "Removing…" : modal?.error || cleanup ? "Retry" : "Remove",
      detail: pending ? cleanup ? "Clearing model cache…" : "Removing…" : modal?.error ||
        (cleanup ? "Key already removed. Retry model-cache cleanup." :
          busy ? "Wait for the current action to finish." : !valid ? "No saved key to remove." : "")};
  }
  function commitKeyRemovalFixture(state, modal, mode, write) {
    if (!modal?.pending || !keyRemovalFeedback(state,{...modal,pending:false}).enabled)
      return {error:"Review key removal again."};
    if (state.settings.key && mode === "key-removal-failure")
      return {error:"Couldn't remove the key. Your existing key is still saved. Try again."};
    const next = structuredClone(state);
    next.settings.key = false;
    next.keyCleanupPending = mode === "key-cleanup-failure";
    try { write(next); } catch (_) {
      return {error: state.settings.key ? "Couldn't remove the key. Your existing key is still saved. Try again." :
        "Key already removed. Couldn't finish model-cache cleanup. Try again."};
    }
    return next.keyCleanupPending ? {next,error:"Key already removed. Couldn't clear the model cache. Retry cleanup."} :
      {next,message:"Key removed"};
  }
  // GA-L2a: synthetic request/receipt only, never a real account or service call.
  function accountDeletionFeedback(state, modal, busy = false) {
    const pending = Boolean(modal?.pending);
    const valid = modal?.id === "accountDeletion" && state.signed && !state.deletionReceipt;
    return {enabled:Boolean(valid && !pending && !busy),dismissible:!pending,
      label:pending ? "Submitting request…" : modal?.error ? "Retry" : "Request deletion",
      detail:pending ? "Submitting request…" : !valid ? "Sign in to your account before requesting deletion." :
        modal?.error || (busy ? "Wait for the current action to finish." : "")};
  }
  function accountDeletionLocked(modal) {
    return modal?.id === "accountDeletion" && Boolean(modal.pending);
  }
  function commitAccountDeletionFixture(state, modal, mode, write) {
    if (!accountDeletionLocked(modal) || !accountDeletionFeedback(state,{...modal,pending:false}).enabled)
      return {error:"Review the account deletion request again."};
    if (mode === "account-deletion-failure")
      return {error:"Couldn't submit the deletion request. Your account is still signed in. Try again."};
    if (mode === "offline" || mode === "account-deletion-lost-response") {
      const next = {...state,signed:false,deletionCheckRequired:true,
        deletionCheckFixtureAccepted:mode === "account-deletion-lost-response"};
      try { write(next); } catch (_) { return {error:"Couldn't save the simulated account status. Try again."}; }
      return {next,uncertain:true};
    }
    const next = structuredClone(state);
    next.signed = false;
    if (mode === "account-deletion-session-rejected") {
      try { write(next); } catch (_) { return {error:"Couldn't save the simulated account status. Try again."}; }
      return {next,checkSignIn:true};
    }
    next.deletionReceipt = {reference:"PREVIEW-DELETION-001",date:today};
    try { write(next); } catch (_) { return {error:"Couldn't save the simulated request. Your account is still signed in. Try again."}; }
    return {next,receipt:next.deletionReceipt};
  }
  // FL-18: the preview has synthetic own records; its id represents the client id.
  // The optional recordId represents the separate external identity when supplied.
  function orphanAttempt(state,id,kind) {
    const record = (state.healthOnly || []).find(f=>f.id===id && f.date===state.date);
    return {id,day:state.date,kind,snapshot:record ? structuredClone(record) : null,pending:false};
  }
  function orphanRecoveryIssue(state,attempt) {
    if (!attempt || !["restore","remove"].includes(attempt.kind) || !attempt.snapshot ||
        attempt.day!==state.date || attempt.snapshot.id!==attempt.id ||
        attempt.snapshot.date!==attempt.day)
      return {error:"This record is no longer available. Review the refreshed list.",stale:true};
    if (!state.settings.nutrition) return {error:"Health Connect permission not granted. Check permissions and try again."};
    const current = (state.healthOnly || []).find(f=>f.id===attempt.id && f.date===attempt.day);
    if (!current || current.ownRecord===false ||
        JSON.stringify(current)!==JSON.stringify(attempt.snapshot) ||
        state.foodLog.some(f=>f.id===attempt.id) ||
        (state.pendingRemovals || []).some(f=>f.id===attempt.id))
      return {error:"This record is no longer an orphan or has changed. Review the refreshed list.",stale:true};
    return null;
  }
  function orphanRecoveryFeedback(state,attempt,busy=false) {
    const pending=Boolean(attempt?.pending), removing=attempt?.kind==="remove";
    const issue=orphanRecoveryIssue(state,attempt);
    const detail=pending ? removing ? "Removing from Health Connect…" : "Adding back to my log…" :
      attempt?.error || issue?.error || (busy ? "Wait for the current action to finish." : "");
    return {enabled:!pending && !busy && !attempt?.stale && !issue,dismissible:!pending,detail,
      label:pending ? removing ? "Removing…" : "Adding back…" :
        attempt?.error && !attempt?.stale ? "Retry" : removing ? "Remove" : "Add back to my log"};
  }
  function commitOrphanRecoveryFixture(state,attempt,mode,write) {
    if (!attempt?.pending) return {error:"Review the record again.",stale:true};
    const issue=orphanRecoveryIssue(state,attempt);
    if (issue) return issue;
    const removing=attempt.kind==="remove";
    if (mode==="health-unavailable") return {error:"Health Connect unavailable. Try again."};
    if (mode==="orphan-recovery-failure") return {error:removing ?
      "Couldn't remove the record from Health Connect. Try again." :
      "Couldn't add the record back to your log. Try again."};
    if (mode==="orphan-recovery-stale") return {error:"This record has changed. Review the refreshed list.",stale:true};
    const next=structuredClone(state);
    const current=next.healthOnly.find(f=>f.id===attempt.id && f.date===attempt.day);
    if (!removing) {
      const {recordId,ownRecord,...local}=current;
      next.foodLog.push({...local,synced:true});
    }
    next.healthOnly=next.healthOnly.filter(f=>f.id!==attempt.id);
    try { write(next); } catch (_) { return {error:removing ?
      "Couldn't confirm removal in the preview. Try again." :
      "Couldn't add the record back to your log. Try again."}; }
    return {next,message:removing ? "Removed from Health Connect." : "Added back to my log."};
  }
  function catalogSaveRoute(settings, eligible, seed) {
    if (settings.shareCatalogProducts === false || !eligible) return seed ? "blocked" : "local";
    // PK-18 (2026-12-20): no first-share note; only seeding confirms.
    return seed ? "confirm" : "automatic";
  }
  function catalogConfirmationFeedback(settings, seed, pending, error, busy = false) {
    const canShare = settings.shareCatalogProducts !== false;
    return {canShare, enabled:!pending && !busy, pending:Boolean(pending),
      localChoice:!seed ? "local" : null,
      detail:pending === "seed" ? "Submitting draft for review…"
        : pending === "share" ? "Saving on this device before requesting catalog review…"
        : pending === "off" ? "Turning sharing off and saving locally…"
        : pending === "local" ? "Saving on this device…" : error || ""};
  }
  // All writes here are browser fixtures. Construct a candidate before attempting persistence.
  function catalogFixtureSave(state, food, choice, seed, mode, origin) {
    if (seed ? choice !== "seed" : !["local","off","share"].includes(choice))
      return {error:"Choose an available action."};
    if (["share","seed"].includes(choice) && state.settings.shareCatalogProducts === false)
      return {error:"Sharing is turned off. Return to review or save locally."};
    if (seed && state.canSeedCatalog === false)
      return {error:"This account no longer has seeding access."};
    if (seed && (mode === "offline" || mode === "catalog-seed-failure"))
      return {error:"Couldn't submit the draft. Your review is still available to retry."};
    if (!seed && mode === "catalog-local-failure")
      return {error:"Couldn't save the food. Your changes are still here; try again."};
    const next = structuredClone(state);
    if (!seed) {
      const existing = D.savedFoodFor(next.foods,food);
      const {id,meal,time,date,synced,syncError,low,...reference} = food;
      const record = {...reference,id:existing?.id || id || next.nextId++};
      const at = next.foods.findIndex(item=>item.id===record.id);
      if (at < 0) next.foods.push(record); else next.foods[at] = record;
      const chat = next.chats.find(c=>c.id===next.dayChat);
      if (origin?.actionIndex != null && chat?.messages[origin.actionIndex]?.action)
        chat.messages[origin.actionIndex].action.done = "Saved to My Foods";
      const suggestion = chat?.messages[origin?.suggestionIndex]?.suggestions?.find(item=>item.id===origin?.itemId);
      if (suggestion) suggestion.done = true;
    }
    if (choice === "off") next.settings.shareCatalogProducts = false;
    next.foodSession = null;
    const queueFailed = choice === "share" && mode === "catalog-queue-failure";
    return {next, message:seed ? "Sample draft submitted for review"
      : queueFailed ? "Food saved locally. Sharing couldn't be queued."
      : choice === "share" ? "Saved to My Foods. Sample product queued for review."
      : choice === "off" ? "Saved to My Foods. Sharing turned off." : "Saved to My Foods"};
  }
  function webProductFeedback(sharing, cited, pending, error, busy = false) {
    const canShare = sharing && cited;
    return {canShare,enabled:!pending && !busy,pending:Boolean(pending),
      unavailable:!sharing ? "Sharing is turned off in Settings. You can still save locally."
        : !cited ? "This result is not eligible for sharing. You can still save locally." : "",
      detail:pending === "share" ? "Saving on this device before requesting catalog review…"
        : pending === "local" ? "Saving on this device…" : error || ""};
  }
  function unchangedWebFixture(original, reviewed) {
    return Boolean(original?.webResult) &&
      ["name","brand","size","code","amount","unit",...D.nutrients.map(([key])=>key)]
        .every(key => (original[key] ?? null) === (reviewed[key] ?? null));
  }
  function foodReviewKey(chatId, index, itemId = null) {
    return JSON.stringify([chatId,index,itemId]);
  }
  function foodReviewFeedback(ui, chatId, index, itemId = null) {
    const key = foodReviewKey(chatId,index,itemId);
    const pending = ui?.busy?.operation === "foodReview" && ui.busy.scope?.key === key;
    const busy = Boolean(ui?.busy);
    const dismissing = pending && ui.busy.scope.dismissing;
    return {enabled: !busy, pending: Boolean(pending), dismissing: Boolean(dismissing),
      detail: pending ? (dismissing ? "Dismissing…" : "Preparing review…")
        : busy ? "Wait for the current action to finish." : ui?.foodReviewIssues?.[key] || "",
      failed: !busy && Boolean(ui?.foodReviewIssues?.[key])};
  }
  function foodReviewStatus(feedback) {
    return feedback.detail && node("status", {text:feedback.detail,
      state:feedback.pending ? "running" : feedback.failed ? "failed" : "waiting", live:true});
  }
  // DH-40..42: one compact drink card. Settled sync is a glyph only; pending, failed and paused say so in words.
  function drinkSyncState(d, sx) {
    if (d.synced) return { state: "synced", text: "" };
    if (d.syncError) return { state: "failed", text: d.syncError, retry: Boolean(sx.syncDrinks) };
    if (d.pending || sx.syncDrinks) return sx.syncDrinks ? { state: "pending", text: "Health Connect update pending", retry: true }
      : { state: "paused", text: "Health Connect update paused", retry: false };
    return { state: "none", text: "" };
  }
  function drinkCardModel(d, s, sx) {
    const sync = drinkSyncState(d, sx);
    // DH-41: the chip is shown only while the Food log entry still exists.
    const linked = Boolean(d.foodEntryId) && s.foodLog.some(food => food.id === d.foodEntryId);
    const words = [d.name, number(d.amount) + " millilitres", d.time, "Ahaarly", linked && "linked to Food log",
      sync.state === "synced" ? "synced to Health Connect" : sync.text].filter(Boolean).join(", ");
    return { id: d.id, title: d.name, amount: number(d.amount), time: d.time, synced: sync.state === "synced",
      chips: linked ? ["Food log"] : [], status: sync.text ? { text: sync.text, state: sync.state === "failed" ? "failed" : "waiting" } : null,
      retry: Boolean(sync.retry), description: words };
  }
  function drinkCard(d, s, sx) {
    const m = drinkCardModel(d, s, sx);
    return node("drinkCard", { ...m, edit: icon("edit", "Edit " + d.name, open("editDrink", { id: d.id })),
      remove: icon("delete", "Delete " + d.name, open("deleteDrink", { id: d.id })),
      retryAction: m.retry ? button("Retry sync", ["retryDrink", d.id], "text") : null });
  }
  function turnOutcomes(m, index, s, ui, busy) {
    const rows = [];
    const saved = m.saved && typeof m.saved === "object" ? m.saved : {};
    if (typeof m.saved === "string") rows.push(receiptRow("check", m.saved));
    const foods = s.foodLog.filter(food => saved.foods?.includes(food.id));
    const writes = ui?.foodWrites || [];
    const foodSync = food => ({
      state: food.synced ? "done" : writes.includes(food.id) ? "running" : "failed",
      food: food.id, reason: food.syncError
    });
    const drinkSync = drink => drink.synced ? [{ state: "done" }] : drink.syncError
      ? [{ state: "failed", drink: drink.id, reason: drink.syncError }] : [];
    const foodRow = (label, items, edited = false) => {
      const sync = [];
      const details = items.map(food => {
        const drink = s.drinks.find(d => d.foodEntryId === food.id);
        const current = s.foodLog.find(entry => entry.id === food.id);
        if (current) sync.push(foodSync(current));
        if (drink) sync.push(...drinkSync(drink));
        const detail = [receiptFoodName(food), food.amount != null && food.unit && portion(food)].filter(Boolean).join(" · ");
        return [receiptItem(detail,
          items.length > 1 && number(food.kcal) + " kcal"),
          drink && t(number(drink.amount) + " mL counted as fluid", "label", "muted")];
      });
      // LK-60: the collapsed summary row shows the same meal photo as the card.
      const photo = !edited && !rows.length && index != null ? D.turnPhoto(s.chats.find(c => c.id === s.dayChat)?.messages || [], index) : null;
      rows.push(receiptRow(edited ? "edit" : mealIcon(items[0].meal), label, number(sum(items, "kcal")) + " kcal", details, null, sync, photo));
    };
    for (const meal of new Set(foods.map(food => food.meal))) foodRow("Logged to " + meal, foods.filter(food => food.meal === meal));
    const edits = (saved.edits || []).map(edit => ({ ...s.foodLog.find(food => food.id === edit.id), ...edit }));
    for (const meal of new Set(edits.map(food => food.meal || "food log"))) foodRow("Updated " + meal, edits.filter(food => (food.meal || "food log") === meal), true);
    // OC-08: a drink folded under a food saved in this turn is on that food's row; every other one is its own row.
    const foldedHere = new Set(foods.map(food => food.id));
    // DH-46, DH-48: a drink turn's card follows the drink, or says it was removed.
    const turn = m.drinkTurn;
    const openChat = s.chats.find(c => c.id === s.dayChat);
    const chatDay = turn ? openChat?.date ? D.chatFoodDay(openChat) : m.date : null;
    for (const drink of s.drinks.filter(d => saved.drinks?.includes(d.id) && !foldedHere.has(d.foodEntryId))) {
      const changed = turn && (turn.name !== drink.name || Number(turn.amount) !== Number(drink.amount) || turn.date !== drink.date);
      const outcome = D.hydrationOutcome(drink, s.foodLog, today, { chatDay, kind: changed ? "updated" : "added" });
      rows.push(receiptRow("drink", outcome.title, null, col(receiptItem(outcome.item), outcome.linked && t(outcome.linked, "label", "muted")), null, drinkSync(drink), null, null, outcome.description));
    }
    if (turn && !s.drinks.some(d => d.id === turn.id)) {
      const outcome = D.hydrationOutcome(turn, s.foodLog, today, { chatDay, kind: "removed" });
      rows.push(receiptRow("drink", outcome.title, null, col(receiptItem(outcome.item)), null, [], null, null, outcome.description));
    }
    for (const [kind, list] of [["edited", saved.drinkEdits], ["removed", saved.drinksRemoved]]) for (const drink of list || []) {
      const outcome = D.hydrationOutcome(drink, s.foodLog, today, { kind });
      rows.push(receiptRow("drink", outcome.title, null, col(receiptItem(outcome.item), outcome.linked && t(outcome.linked, "label", "muted")), null, [], null, null, outcome.description));
    }
    // OC-09: an outcome kind this builder does not know still shows a generic row, never a blank turn.
    const known = new Set(["foods", "drinks", "edits", "drinkEdits", "drinksRemoved"]);
    for (const [key, list] of Object.entries(saved)) if (!known.has(key) && Array.isArray(list)) for (const item of list) {
      rows.push(receiptRow("check", "Saved", null, receiptItem(typeof item === "string" ? item : item?.name || key), null, []));
    }
    for (const suggestion of m.suggestions || []) {
      const entry = s.foodLog.find(food => food.id === suggestion.id);
      if (suggestion.dismissed) continue;
      const feedback = foodReviewFeedback(ui, s.dayChat, index, suggestion.id);
      // LK-73, IC-01: the bookmark is filled once the food is saved.
      rows.push(receiptRow(suggestion.done ? "saved-food-done" : "saved-food", suggestion.done ? "Saved to My Foods" : "Save to My Foods?", null,
        col(entry ? receiptItem(receiptFoodName(entry)) : !suggestion.done && t("This item is no longer available.", "label", "muted"),
          suggestion.done && statusLine("Saved", "done"), !suggestion.done && foodReviewStatus(feedback)),
        !suggestion.done && row("", chip("Save", feedback.enabled && entry ? ["reviewSuggestedFood", index, suggestion.id] : null),
          chip("Not now", feedback.enabled ? ["dismissSuggestedFood", index, suggestion.id] : null)), [], null, "suggested:" + s.dayChat + ":" + index + ":" + suggestion.id));
    }
    // PK-08..10/18: packaged confirmations belong to this receipt, not a second card.
    for (const product of m.packagedOutcomes || []) {
      const titles = {created: "Saved to My Foods", matched: "Already in My Foods", different: "Update saved food", ready: "Save to My Foods?", ambiguous: "Saved food match needs review"};
      const title = titles[product.state];
      const share = {shared: "Shared with Ahaarly", queued: "Catalog sharing queued", ready: "Catalog sharing queued", already_listed: "Already in the Ahaarly catalog"}[product.share];
      if (title || share) rows.push(receiptRow(product.state === "created" ? "saved-food-done" : "saved-food", title || share, null, col(receiptItem(product.name), product.missing && t(product.missing, "label", "muted"), title && share && t(share, "label", "muted")),
        ["ready", "different"].includes(product.state) && product.entryId != null &&
          chip(product.state === "ready" ? "Save to My Foods" : "Update saved food", busy ? null : ["saveEntryFood", product.entryId]), [], null, "packaged:" + s.dayChat + ":" + index + ":" + product.name));
    }
    if (m.opened) rows.push(receiptRow("visibility", "Opened " + m.opened.label, null, null, button("Open again", ["openScreen", index], "text")));
    const a = m.action;
    if (a) {
      const isReview = a.type !== "copy" && a.type !== "show";
      const feedback = foodReviewFeedback(ui, s.dayChat, index);
      const drink = a.drinkId != null && s.drinks.find(d => d.id === a.drinkId);
      rows.push(receiptRow(a.type === "copy" ? "copy" : a.type === "delete" ? "delete" : a.drinkId != null ? "drink" : "food-log", a.done || a.title,
        null, col(a.drinkId != null && receiptItem(drink ? drink.name + " · " + number(drink.amount) + " mL" : a.item),
          a.was && t("Was: " + a.was, "bodyMedium", "muted"), a.text && t(a.text), a.fluids && t(a.fluids), isReview && !a.done && foodReviewStatus(feedback)),
        a.undo ? button("Undo", ["undoRemoval"], "text") : !a.done && a.type !== "show" && button(a.type === "copy" ? "Copy" : "Review",
          (isReview ? feedback.enabled : !busy) ? ["chatAction", index] : null, "text")));
    }
    const all = rows.flatMap(row => row.sync);
    const mixed = all.some(status => status.state === "failed") && all.some(status => status.state !== "failed");
    const status = (values, inset = false) => {
      if (!values.length) return null;
      const failed = values.filter(status => status.state === "failed");
      const state = failed.length ? "failed" : values.some(status => status.state === "running") ? "running" : "done";
      const label = { failed: "Not in Health Connect", running: "Saving to Health Connect", done: "In Health Connect" }[state];
      const reasons = [...new Set(failed.map(status => status.reason).filter(Boolean))];
      const foodIds = failed.map(status => status.food).filter(Boolean);
      const drinkIds = failed.map(status => status.drink).filter(Boolean);
      return node("structured", { className: "receipt-status" + (inset ? " inset" : "") }, [
        statusLine([label, ...reasons].join(" · "), state),
        failed.length > 0 && button("Retry", busy ? null : ["retryTurn", foodIds, drinkIds], "text")
      ]);
    };
    return rows.length && node("structured", { className: "card receipt" }, [
      rows.map(({content, sync}, i) => [i > 0 && node("structured", { className: "divider receipt-divider" }), content,
        mixed && status(sync.filter(value => value.state === "failed"), true)]),
      all.length > 0 && [node("rule"), status(mixed ? all.filter(value => value.state !== "failed") : all)]
    ]);
  }
  // SK-43: radio buttons for one answer, checkboxes for several; read-only once answered.
  const messageCopy = m => !m ? "" : [
    D.ownWords(m) || (m.role === "user" ? "" : m.text), m.choice && [m.choice.question, ...m.choice.options.map(option => "- " + option.label)].join("\n")
  ].filter(Boolean).join("\n\n");
  // LK-27 / SK-43: one gate for the visible explanation and Send dispatch.
  function choiceSendReason(multi, picked, busy) {
    if (busy) return "Wait for the current action to finish.";
    if (picked.length) return "";
    return multi ? "Select at least one option." : "Select an option to continue.";
  }
  function choiceCard(choice, index, busy, editor) {
    const picked = choice.answer || choice.picks || [];
    const answered = Boolean(choice.answer);
    const reason = choiceSendReason(choice.multi, picked, busy);
    return card(message("assistant", choice.question, open("messageActions", { index, editor })),
      choice.options.map(option => node("choiceOption", { label: option.label, multi: choice.multi, selected: picked.includes(option.value),
        action: answered || busy ? null : ["pickChoice", index, option.value, editor] })),
      answered ? (choice.typed && t("Answered in chat", "label", "muted"))
        : col(button("Other", busy ? null : ["focusComposer"], "text"),
          node("choiceSend", { reason, reasonId: `choice-${editor ? "food" : "day"}-${index}-send-reason`,
            action: reason ? null : ["sendChoice", index, editor] })));
  }
  // LT-12, LT-16: the query that will be sent, then Search or Not now, once.
  function webSearchPrompt(search, index, busy, ui) {
    const offline = ui?.mode === "offline";
    return col(t(D.webSearchCardText(search.query), "bodyMedium"),
      search.state === "ready" && offline && t("You are offline", "label", "muted"),
      search.state === "ready" && row("", button("Search", busy || offline ? null : ["searchWeb", index]),
        button("Not now", busy ? null : ["declineWeb", index], "text")));
  }
  // MP-26 / LK-24/26/27: only durable fixture state may say Logged or Review pending.
  // MP-35 / RSI-07: only persisted terminal states can report an outcome.
  function avoidedFoodFeedback(name, state, busy, targeted, dismissing, error = "") {
    const title = state === "confirmed" ? "Added " + name + " to foods you avoid" : state === "dismissed" ? "Not added"
      : state === "confirming_preference" && !(busy && targeted) ? "Preference save not confirmed" : 'Add "' + name + '" to foods you avoid?';
    const open = ["ready", "offered"].includes(state);
    const pending = busy && targeted && (open || state === "confirming_preference");
    const detail = pending ? (dismissing ? "Dismissing…" : "Saving preference…")
      : state === "confirming_preference" ? "Check Foods I avoid in Profile before trying again."
      : open && busy ? "Wait for the current action to finish." : open ? error : "";
    return {title, open: open || pending, enabled: open && !busy, pending, detail, failed: !pending && !busy && Boolean(open && error)};
  }
  function avoidedFoodFixture(offer, index, ui, s) {
    const pending = ui.busy?.operation === "avoidedFood" && ui.busy.scope?.chatId === s.dayChat && ui.busy.scope?.index === index;
    const f = avoidedFoodFeedback(offer.name, offer.state, !!ui.busy, pending, pending && ui.busy.scope.dismiss, offer.error);
    return card(t(f.title, "title"),
      f.open && t("This changes only your dislikes in Profile, not allergies.", "bodyMedium", "muted"),
      f.detail && node("status", {text:f.detail, state:f.pending ? "running" : f.failed ? "failed" : "waiting", live:true}),
      f.open && row("end", button("Add", f.enabled ? ["fixtureAvoidedFood", index, false] : null, "text"),
        button("Not now", f.enabled ? ["fixtureAvoidedFood", index, true] : null, "text")));
  }
  // Preview transaction: rollback both the preference and offer if browser storage rejects the write.
  function finishAvoidedFoodFixture(profile, offer, dismiss, write) {
    if (!["ready", "offered"].includes(offer.state)) return false;
    const previous = offer.state, oldFoods = profile.avoidedFoods;
    if (!dismiss) {
      const foods = oldFoods || [];
      profile.avoidedFoods = foods.some(n => n.toLowerCase() === offer.name.toLowerCase()) ? [...foods] : [...foods, offer.name];
    }
    offer.state = dismiss ? "dismissed" : "confirmed";
    delete offer.error;
    try { write(); return true; }
    catch {
      if (oldFoods === undefined) delete profile.avoidedFoods;
      else profile.avoidedFoods = oldFoods;
      offer.state = previous;
      offer.error = dismiss ? "Couldn’t dismiss this suggestion. Try again." : "Couldn’t add this food. Review Foods I avoid in Profile.";
      return false;
    }
  }
  // MP-68: a plan card already in a chat is read-only reference; plans live in the Meal plan tab.
  function mealPlanFixture(plan) {
    return card(t("Earlier meal plan · " + dateLabel(plan.date), "title"),
      plan.meals.map(meal => col(t(meal.title, "title"), t(meal.description, "bodyMedium", "muted"))),
      t("Kept for reference. Plan and log meals in the Meal plan tab.", "label", "muted"));
  }
  function chatTurn(m, index, priorDate, s, busy, editor = false, running, ui) {
    const photos = m.photos || (m.photo ? [m.photo] : []);
    const followUps = turnFollowUps(m, index, s, busy, editor);
    return node("chatMessage", { index, role: m.role }, [
      m.date && m.date !== priorDate && t(dateLabel(m.date), "label", "muted"),
      m.steps?.length && node("finishedSteps", { steps: m.steps }),
      photos.length > 0 && node("strip", {}, photos.map((src, at) => node("photo", { src, thumb: true, action: open("photo", { photos, index: at, ...(editor || running === m ? {} : { message: index }) }) }))),
      m.deletedPhotos > 0 && Array.from({ length: m.deletedPhotos }, () => t("Photo deleted", "label", "muted")),
      (m.text || D.shownChange(m)) && (D.localDoneLine(m) ? node("doneLine", { text: D.localDoneLine(m) })
        : node("message", { role: m.role, text: D.ownWords(m), change: D.shownChange(m)?.title, action: open("messageActions", { index, editor }) })),
      m.unanswered && running !== m && col(
        // SR-02, CL-26: text already shown stays, muted, when the app ends a stuck reply.
        m.stoppedText && [t("Stopped", "labelMedium", "muted"), t(m.stoppedText, "bodyLarge", "muted")],
        t((m.failure === "entry_gone" && m.change ? D.changeGoneOnRetry(m.change) : failureCopy[m.failure]) || "The reply was interrupted. Try again.", "bodyMedium", "warning"),
        row("", !["ambiguous_product", "entry_gone"].includes(m.failure) && button("Retry", busy ? null : ["retryReply", index, editor], "text"),
          button("Edit", busy ? null : ["editMessage", index, editor], "text"),
          // LK-91: discarding a failed reply deletes the message and its photos, so it asks first.
          button("Discard", busy ? null : open("discardFailedReply", { index, editor }), "text"),
          ["auth", "no_credits"].includes(m.failure) && button("Open Credits", busy ? null : go("credits"), "text"))),
      m.proposal && estimate(m.proposal, index, busy, s, ui?.cardSave),
      // LK-101: a discarded estimate leaves one quiet line in its place.
      !m.proposal && m.discarded && t("Discarded", "label", "muted"),
      m.choice && choiceCard(m.choice, index, busy, editor),
      !editor && m.webSearch && webSearchPrompt(m.webSearch, index, busy, ui),
      !editor && m.mealPlanFixture && mealPlanFixture(m.mealPlanFixture),
      !editor && m.avoidedFoodOffer && avoidedFoodFixture(m.avoidedFoodOffer, index, ui, s),
      turnOutcomes(m, index, s, ui, busy),
      !m.proposal && equivalentButtons(s, m.equivalentOffers, busy),
      followUps ? followUps : m.time && t(m.time, "label turn-time " + m.role, "muted")
    ]);
  }
  // FU-02, FU-06: a saved turn's Change... and Log again buttons share one row with its time.
  function turnFollowUps(m, index, s, busy, editor) {
    if (editor || m.role !== "assistant" || !m.saved || typeof m.saved !== "object") return null;
    const foods = s.foodLog.filter(food => m.saved.foods?.includes(food.id));
    const drinks = s.drinks.filter(d => m.saved.drinks?.includes(d.id) && !foods.some(food => food.id === d.foodEntryId));
    if (!foods.length && !drinks.length) return null;
    const single = foods.length === 1 && !drinks.length ? foods[0] : null;
    return node("structured", { className: "row follow-ups" }, [
      m.time && t(m.time, "label turn-time", "muted"),
      foods.length > 0 && chip("Change...", busy ? null : ["changeFromCard", index]),
      chip("Log again", busy ? null : ["logAgain", index]),
      single && single.source !== "my_food" && !single.myFoodId && !(m.packagedOutcomes || []).some(o => o.entryId === single.id) &&
        chip("Save to My Foods", busy ? null : single.labelCapture ? ["saveEntryFood", single.id] : open("foodEditor", { fromLog: single.id }))
    ]);
  }
  // QR-02: the full-phone words, for saves, photos and backups.
  const storageFull = { save: "Couldn't save. Your phone is full.", photo: "Couldn't save the photo. Your phone is almost full.",
    space: "Not enough free space. Ahaarly needs about 120 MB. Free some space, then try again." };
  // CL-26: slow is said after 15 seconds with no text and no named step.
  const chatStatus = (busy, problem, text, slow) => busy
    ? statusLine(slow ? "Still working. This can take a little longer." : "Working on your request…", "running")
    : problem === storageFull.photo ? col(statusLine(problem, "failed"), text && button("Send without the photo", ["sendWithoutPhoto"], "text"))
    : problem ? col(statusLine(problem, "failed"), button("Open Credits", go("credits"), "text")) : null;

  function dashboard(s, ui, opts) {
    const sx = s.settings;
    const checking = ui.healthChecking;
    const week = ui.period === "Last 7 days";
    const date = week ? ui.weekDate : today;
    const healthUnavailable = ["offline", "health-unavailable"].includes(ui.mode);
    const stepRead=D.stepsProjection(sx,ui.mode,ui.stepRead,checking);
    const nutrition = chosen => byDate(s.foodLog, chosen).concat(!checking && !healthUnavailable && sx.otherNutrition && chosen === today
      ? [{ name: "Banana", kcal: 165, p: 2, c: 42, f: 1, fiber: 4 }] : []);
    const fluids = chosen => byDate(s.drinks, chosen).concat(!checking && !healthUnavailable && sx.otherDrinks && chosen === today ? [{ amount: 250 }] : []);
    const actual = (m, date) => {
      if (m.key === "steps") return date===today?stepRead.value:!checking && !healthUnavailable && sx.steps ? pastSteps(date) : undefined;
      const values = (m.key === "amount" ? fluids(date) : nutrition(date)).filter(item => item[m.key] != null);
      return values.length ? sum(values, m.key) : undefined;
    };
    // CG-22: a calorie-goal fixture's step days also drive the Steps card, so both read the same day.
    const fixtureDays = s.calorieFixture ? calorieHealth(s, ui).days : null;
    const pastSteps = date => fixtureDays ? Number(fixtureDays[-recentDays.indexOf(date) + 5]?.steps) || undefined
      : [4230, 4878, 5326, 4135, 5540, 6400, 5930][recentDays.indexOf(date)];
    // CG-16 / DH-09a: with Automatic on, today's calorie target is the worked-out goal. The preview keeps
    // calorie targets per day only where a fixture records them (DH-58); otherwise every day shows today's.
    const automatic = CG.calorieMode(s.profile) === "automatic";
    const auto = automatic ? automaticGoal(s, ui) : null;
    const proteinAutomatic = PG.mode(s.profile) === "automatic";
    const autoProtein = proteinAutomatic ? automaticProtein(s, ui) : null;
    const isAuto = m => m.key === "kcal" ? automatic : m.key === "p" && proteinAutomatic;
    const targetOf = m => m.key === "kcal" && automatic ? (auto.ok ? auto.goal : 0)
      : m.key === "p" && proteinAutomatic ? (autoProtein.ok ? autoProtein.grams : 0) : Number(s.profile[m.target]) || 0;
    // DH-09, DH-55: a past day keeps the latest calorie target recorded up to it; a day before any has none.
    const targetOn = (m, day) => {
      if (m.key !== "kcal" || day === today || !s.calorieHistory) return targetOf(m);
      const recorded = Object.keys(s.calorieHistory).filter(key => key <= day).sort().at(-1);
      return recorded ? Number(s.calorieHistory[recorded]) || 0 : 0;
    };
    const note = (label) => t(label, "label", "muted");
    const dashcard = (title, name, action, ...children) => node("dashcard", { title, name, action }, children);
    const sourceInfo = {
      otherNutrition: ["nutrition", "Nutrition from other apps"], otherDrinks: ["drinks", "Drinks from other apps"], steps: ["steps", "Steps"]
    };
    const source = key => {
      const [kind, label] = sourceInfo[key];
      return checking ? null : sx[key] ? note(label) : button("Connect " + kind, open("permission", { key }), "secondary");
    };
    const sourceIcon = key => {
      const [kind] = sourceInfo[key];
      let action;
      if (!checking) {
        if (ui.mode === "health-unavailable") action = { ...icon("link-off", "Health Connect unavailable for " + kind, ["healthUnavailable"], true), tone: "muted" };
        else if (!sx[key]) action = { ...icon("link", "Connect " + kind, open("permission", { key }), true), tone: "accent" };
        else if (ui.mode === "offline" && !ui.healthRetrying) action = { ...icon("status-failed", "Retry " + kind + " read", ["retryDashboard"], true), tone: "warning" };
      }
      return node("structured", { className: "dashboard-source-slot" }, [action]);
    };
    const targetDifference = (m, value, target) => {
      if (value < target) return number(target - value) + " " + m.unit + " left";
      if (m.key !== "kcal") return "Target reached";
      return value === target ? "At target" : number(value - target) + " " + m.unit + " above target";
    };
    const stat = (m, empty) => {
      const value = actual(m, today);
      const target = targetOf(m);
      return node("structured", { className: "col dashboard-metric" }, [
        compactGroup(t(m.label, "label"),
          value == null ? node("structured", { className: "dashboard-amount placeholder" }, [t(checking || m.key === "steps" && (!sx.steps || healthUnavailable) ? "—" : empty || "No data", "title")])
            : node("dashboardAmount", { value: number(value), unit: m.unit })),
        // LK-81: the meter carries its day so it fills from empty the first time the day is shown.
        // CG-09a: while the first read is pending the automatic target is a placeholder, never Set target.
        isAuto(m) && checking ? note("\u00a0")
        : target ? [{...meter([value == null ? 0 : Math.min(100, value / target * 100), m.color]), fillKey: m.key + ":" + today},
          note("of " + number(target) + " " + m.unit + (value == null ? "" : " · " + targetDifference(m, value, target)))
        ] : isAuto(m)
          // CG-10: missing inputs show Add your details in place of Set target, opening Daily targets (PR-19).
          ? {...button("Add your details", go("profile", { section: "targets", dashboard: true }), "text", false, "add"), accessibleLabel: "Add your details for the automatic " + (m.key === "kcal" ? "calorie goal" : "protein target")}
          : {...button("Set target", go("profile", { section: "targets", dashboard: true }), "text", false, "add"), accessibleLabel: "Set " + m.label.toLowerCase() + " target"} // DH-02, as in the app
      ]);
    };
    const [calories, protein, hydration, steps] = dashboardMetrics;
    const period = node("structured", { className: "period-switch" }, ["Today", "Last 7 days"]
      .map(label => chip(label, ["period", label], ui.period === label, false)));
    if (ui.page === "nutrition") {
      const rows = nutrition(date);
      const localCount = byDate(s.foodLog, date).length;
      return screen("Nutrition", [
        dashcard(dateLabel(date), "", null,
          button("Open food log", ["openLog", date], "secondary", false, "food-log"),
          !rows.length && note("No nutrition values logged"),
          nutrients.filter(([key]) => rows.some(food => food[key] != null))
            .map(([key, label, unit]) => col(node("rule"), row("between", t(label), t(number(sum(rows, key)) + " " + unit))))),
        dashcard("Sources", "", null, localCount > 0 && t("Ahaarly · " + localCount + (localCount === 1 ? " entry" : " entries")),
          !checking && !healthUnavailable && sx.otherNutrition && date === today && col(t("Banana", "title"), note("Health Connect · 11:05")), source("otherNutrition", true))
      ], { ...opts, className: "dashboard-screen dashboard-detail" });
    }
    if (ui.page === "drinks") {
      const local = byDate(s.drinks, date);
      const external = !checking && !healthUnavailable && sx.otherDrinks && date === today;
      return screen("Drinks", [
        dashcard(dateLabel(date), "drink", row("nowrap dashboard-card-tools",
          sx.syncDrinks && icon("refresh", "Sync existing drinks", open("syncDrinks"), true),
          icon("add", "Add drink", open("editDrink", { date }), true)), !local.length && !external && note("No drinks logged. Tap + to add one."),
          // LK-94: an empty day shows only the UC-18 line.
          (local.length || external) && note(number(sum(local.filter(d => d.name.toLowerCase() === "water"), "amount")) + " mL plain water logged in Ahaarly")),
        local.map(d => drinkCard(d, s, sx)),
        external && node("drinkCard", { external: true, title: "Health Connect", amount: "250", time: "10:00", chips: ["From Health Connect"],
          description: "Health Connect, 250 millilitres, 10:00, from Health Connect" }),
        source("otherDrinks", true)
      ], { ...opts, className: "dashboard-screen dashboard-detail" });
    }
    const weeklyCard = (m) => {
      const points = recentDays.map(d => actual(m, d));
      const completed = points.slice(0, -1).filter(value => value != null);
      const value = actual(m, date);
      const label = m.key === "amount" ? "View drinks" : m.key === "steps" ? "" : "View nutrition";
      const detail = m.key === "amount" ? "drinks" : "nutrition";
      const showValues = Boolean(ui.dailyValues?.[m.key]);
      const target = targetOn(m, date);
      const met = completed.filter(point => point >= target).length;
      // DH-54: the calories card shows the weekly balance in place of the average, unless no day can be counted.
      const balance = m.key === "kcal" ? D.weeklyBalance(recentDays.slice(0, -1)
        .map((day, i) => ({ eaten: points[i] ?? null, target: targetOn(m, day) }))) : null;
      // DH-25: actions are header icons; the average and the selected day share one row.
      return dashcard(m.label, "", row("nowrap dashboard-card-tools", sourceIcon(m.source),
        m.source === "otherNutrition" && icon("food-log", "Open food log for " + dateLabel(date), ["openLog", date], true),
        label && icon("next", label, go(detail), true)),
        node("structured", { className: "week-summary" }, [node("structured", { className: "week-summary-grid" }, [
          balance ? node("structured", { className: "compact-info-group week-balance", ariaLabel: balance.spoken, atomic: true }, [
              note("Weekly balance"),
              balance.empty ? node("structured", { className: "dashboard-amount placeholder" }, [t(balance.headline, "title", "muted")])
                : node("dashboardAmount", { value: balance.headline, unit: "" }),
              !balance.empty && note(balance.amounts),
              note(balance.coverage)])
            : compactGroup(note("Daily average"),
              node("dashboardAmount", { value: completed.length ? number(completed.reduce((sum, point) => sum + point, 0) / completed.length) : "—",
                unit: completed.length ? m.unit : "" }),
              note(completed.length ? completed.length + " of 6 days" : "No data on completed days")),
          node("structured", { className: "col week-selected" }, [compactGroup(note(dateLabel(date)),
            t(value == null ? "No data" : number(value) + " " + m.unit, "title"),
            note(target ? "Target " + number(target) + " " + m.unit + (value == null ? "" : " · " + targetDifference(m, value, target)) : "No target recorded"))])
        ])]),
        m.key !== "kcal" && completed.length > 0 && target > 0 &&
          note("Target met on " + met + " of " + completed.length + " days with a target"),
        bars(points.map((point, index) => [recentDays[index], recentDays[index].slice(-2), point, point == null ? "No data" : number(point) + " " + m.unit]), date, "weekDate"),
        node("rule"), button(showValues ? "Hide daily values" : "Daily values", ["dailyValues", m.key], "text"),
        showValues && recentDays.map((day, index) => link(dateLabel(day), [points[index] == null ? "No data" : number(points[index]) + " " + m.unit,
          // CG-16: a calorie target that was automatic is marked in Daily values.
          m.key === "kcal" && s.calorieHistory && !targetOn(m, day) ? "No target recorded"
            : isAuto(m) && targetOn(m, day) > 0 && number(targetOn(m, day)) + " " + m.unit + " target"].filter(Boolean).join(" · "), ["weekDate", day]))
      );
    };
    const rows = nutrition(today);
    return screen("Dashboard", [
      week ? dashboardMetrics.map(weeklyCard) : [
        dashcard("Nutrition", "meal-unknown", row("nowrap dashboard-card-tools", sourceIcon("otherNutrition"),
          icon("next", "View nutrition", go("nutrition"), true)),
          // LK-61: a day with no food shows the 64px drawing above one line.
          !checking && !rows.length ? node("emptyState", { kind: "dashboard", size: 64, text: "No food logged for this day yet." }) : [
          node("structured", { className: "dashboard-metrics" }, [stat(calories), stat(protein)]),
          node("structured", { className: "dashboard-macros" }, [
            metrics(...[["c", "Carbs"], ["f", "Fat"], ["fiber", "Fibre"]]
              .map(([key, label]) => [label, rows.some(f => f[key] != null) ? number(sum(rows, key)) + " g" : "\u00a0"]))
          ])]),
        dashcard("Hydration", "drink", row("nowrap dashboard-card-tools", sourceIcon("otherDrinks"),
          icon("add", "Add drink", open("editDrink", { date: today }), true),
          icon("next", "View drinks", go("drinks"), true)),
          stat(hydration, "No drinks logged")),
        dashcard("Activity", "footsteps", row("nowrap dashboard-card-tools", sourceIcon("steps"),
          ui.stepsRefreshing ? { ...icon("status-running", "Refreshing steps", null), tone: "refresh-running" }
            : icon("refresh", "Refresh steps", !checking && sx.steps && ui.mode !== "health-unavailable" ? ["refreshSteps"] : null, true)),
          node("structured",{className:"steps-feedback-slot"},[
            ui.stepsRefreshing?node("status",{text:"Refreshing steps…",state:"running",live:true}):stepRead.detail&&node("status",{text:stepRead.detail,state:stepRead.failed?"failed":"waiting",live:true})
          ]), stat(steps, "No steps recorded yet today."))
      ]
    ], { ...opts, className:"dashboard-screen" + (week ? " dashboard-week" : ""), band: "Nutrition, hydration and activity",
      // PR-19: Daily targets opens on the Dashboard tab; the Dashboard never edits a target itself.
      actions: week ? [] : [icon("goals", "Daily targets", go("profile", { section: "targets", dashboard: true }), true)], preBody: [node("structured", { className: "dashboard-period" }, [period])] });
  }

  const privacy = [
    ["Dashboard and drinks", "You can connect the dashboard to read steps, nutrition and hydration from Health Connect. Dashboard totals stay on your device."],
    ["Why Health Connect", "Ahaarly saves approved nutrition to Health Connect. Read permission lets it verify writes and read the selected day."],
    ["On your phone", "Your chats, photos, food and drink entries, and saved foods are stored privately on your phone."],
    ["Google sign-in", "The app stores your verified Google sign-in details. This installation’s food log is tied to the first verified account."],
    ["Barcode lookups", "Ahaarly checks the catalog when it needs to identify a barcode."],
    ["Catalog contributions", "You can share confirmed product details for review. The submission excludes your photo and food log."],
    ["Google Drive backup", "If connected, changes to chats, logs, My Foods, profile and photos are copied to hidden Drive storage within minutes, including on mobile data. Photos follow your retention setting; restore points may keep older copies until they expire. No app-level encryption; API keys, sign-in tokens and Health Connect records are excluded."],
    ["Sent to Anthropic", "The Android app uses your own key to send text, photos and relevant context to Claude for estimates."],
    ["Dictation", "Android turns speech into text. Ahaarly saves the text you send as a message."],
    ["App updates", "The app installed from Google Play asks Google Play on your phone for a newer version. Nothing is sent to Ahaarly for this."],
    ["Diagnostics and usage", "The Android app sends anonymous feature usage counts and crash reports by default. You can turn this off in Settings."]
  ];

  // ON-06 / ON-14: the three permission rows, shared by the setup and Settings > Permissions.
  function permissionRowNodes(onb, healthOk, busy) {
    return [O.permissionRows(onb, healthOk).map(r => [
      node("onbRow", { icon: r.icon, title: r.title, reason: r.reason, status: r.status, label: r.label,
        action: busy || r.blocked || r.status === "allowed" || r.status === "unavailable" ? null : ["onbAsk", r.key] }),
      r.blocked && button("Open system settings", ["onbSystemSettings", r.key], "text")]),
      !healthOk && statusLine("Health Connect isn't available on this phone. Logging still works without it.", "waiting"),
      !healthOk && button("Get Health Connect", ["onbGetHealth"], "text")].flat(2).filter(Boolean);
  }
  // 39 ON-01..ON-16: the six-step setup. Actions sit in the footer so they stay on screen.
  function onboardingPage(s, ui) {
    const onb = ui.onboarding, busy = !!ui.busy, healthOk = ui.mode !== "health-unavailable", key = O.stepKey(onb);
    const stepper = node("stepper", { steps: O.stepStates(onb), announce: O.announcement(onb) });
    const go = (label, action, variant = "primary") => button(label, busy ? null : action, variant, true);
    let body = [], footer = [];
    switch (key) {
      case "terms": {
        const f = O.termsFeedback(onb.terms);
        // UC-22 / ON-17: heading, reader, scroll hint and tick only.
        body = [t("Before you start", "large"),
          node("termsReader", { read: onb.terms.read }),
          row("auth-links", button("Privacy Policy", onb.terms.pending ? null : open("privacyPolicy"), "text")),
          node("termsCheckbox", { checked: onb.terms.checked, disabled: !f.checkEnabled, action: "onbTermsCheck" }),
          // ON-04: the line keeps its height with no text, so ticking moves nothing.
          node("termsReason", { text: f.reason, state: onb.terms.pending ? "running" : onb.terms.error ? "failed" : "waiting" }),
          t("Draft preview only. No real agreement is recorded.", "label", "muted")];
        footer = [button(f.label, f.enabled ? ["onbAgree"] : null, "primary", true),
          button("Not now", onb.terms.pending ? null : ["onbLeave"], "text", true)];
        break;
      }
      case "welcome":
        body = [row("auth-brand", mark(true), t("Welcome to Ahaarly", "large")),
          t("Log what you eat by chatting. Ahaarly turns it into entries with the nutrients Health Connect accepts.", "bodyLarge"),
          t("Figures are estimates and are not medical advice.", "bodyLarge")];
        footer = [go("Continue", ["onbNext"])];
        break;
      case "permissions": {
        const action = O.permissionAction(onb, healthOk);
        body = [t("Allow what Ahaarly needs", "large"), permissionRowNodes(onb, healthOk, busy)];
        footer = [go(action.label, action.queue.length ? ["onbAllowAll"] : ["onbPermissionsDone"]),
          action.queue.length ? go("Skip for now", ["onbSkip"], "text") : null];
        break;
      }
      case "backup": {
        const b = onb.backup;
        body = [t("Back up to your Google Drive", "large"),
          t("Ahaarly can keep a copy of your food log, chats and photos in your own Google Drive. Nothing goes to the Ahaarly server.", "bodyLarge"),
          b.state === "found" && card(t("Backup found", "title"), t("Latest: 16 Dec 2026 \u00b7 214 entries \u00b7 38 photos", "bodyMedium", "muted"),
            t("Restore it to this phone, or start fresh. Starting fresh keeps the backup in Drive.", "bodyMedium")),
          (b.state === "on" || b.state === "restored") && statusLine(b.state === "restored" ? "Backup restored and turned on." : "Backup is on.", "done"),
          b.state === "busy" && statusLine("Connecting to Google Drive\u2026", "running"),
          b.error && statusLine(b.error, "failed")];
        footer = b.state === "found" ? [go("Restore it", ["onbRestore"]), go("Start fresh", ["onbFresh"], "secondary")]
          : b.state === "on" || b.state === "restored" ? [go("Continue", ["onbDone", "done"])]
          : [button(b.state === "busy" ? "Connecting\u2026" : b.error ? "Retry" : "Back up to Google Drive", busy ? null : open("driveConsent"), "primary", true),
            go("Not now", ["onbSkip"], "text")];
        break;
      }
      case "credits": {
        const c = O.creditsView(onb);
        // HA-48 / ON-08: a voucher assigned to this account's email shows here once credits load.
        const waiting = c.state === "loaded" && !onb.credits.redeemed ? waitingVouchers(visibleCredits(ui))[0] : null;
        body = [t("AI credits", "large"),
          t("Estimates from chat use credits. Logging by hand, My Foods and barcode lookups work without them.", "bodyLarge"),
          waiting ? node("status", { text: "A voucher for " + waiting.credits + " credits is waiting for you.", state: "done", live: true })
            : c.text && node("status", { text: c.text, state: c.state === "loading" ? "running" : c.state === "unavailable" ? "waiting" : "done", live: true })];
        footer = onb.credits.redeemed ? [go("Continue", ["onbDone", "done"])]
          // LK-93: credits already on the account; going on marks the step done, not skipped.
          : c.state === "loaded" && onb.credits.available ? [go("Continue", ["onbDone", "done"]),
            go("Redeem voucher", open("redeemOnb", waiting ? { voucher: waiting } : undefined), "secondary")]
          : [go("Redeem voucher", open("redeemOnb", waiting ? { voucher: waiting } : undefined)),
            // ON-08 / BL-11: Buy credits opens the Buy credits page and comes back to this step.
            canBuy(ui) && go(B.COPY.title, ["go", "buyCredits", { fromOnboarding: true }], "secondary"),
            go("Skip", ["onbSkip"], "text")];
        break;
      }
      default:
        // LK-63: the end of setup gets the one small celebration, once on this device.
        body = [node("structured", { className: "celebration-host" }, [t("You're all set", "large"), node("celebration", { moment: "end_of_setup" })]),
          O.doneSummary(onb, healthOk).map(r => node("onbRow", { icon: r.on ? "check" : "info", title: r.label, reason: r.text, status: r.on ? "allowed" : "denied", label: r.on ? "On" : "Off", action: null }))];
        footer = [go("Start logging", ["onbFinish"])];
    }
    // ON-10: Sign out stays reachable from the overflow on steps 2 to 5.
    const header = onb.step >= 2 && onb.step <= 5
      ? row("nowrap onb-header", stepper, icon("more", "More", busy ? null : open("onbMore"), true)) : stepper;
    return { title: "", children: [header, ...body].flat(Infinity).filter(Boolean), footer: footer.filter(Boolean), className: "onboarding" };
  }
  function draftSignIn(s,ui,receipt=false) {
    const busy=!!ui.busy;
    const state=receipt?"receipt":requiresUpdate(s,ui)?"update":ui.recoveryFixture?"recovery":ui.authFixture||"signIn";
    const blocks={
      receipt:[t("Deletion request submitted","large"),t("Reference: "+(s.deletionReceipt?.reference||"Unavailable")),
        s.deletionReceipt?.date&&t("Requested: "+dateLabel(s.deletionReceipt.date)),t("Your local and Drive data remain unchanged. Preview only.","bodyMedium","muted"),
        button("Continue to sign in",["continueDeletionReceipt"],"primary",true)],
      update:[t("Update required","large"),t("Install a newer version to sign in."),button("Update",["install"],"primary",true)],
      recovery:[t("Your account deletion is under review","large"),s.deletionReceipt&&t("Reference: "+s.deletionReceipt.reference),
        t("Your local and Drive data remain yours.","bodyMedium","muted"),button(recoveryFeedback("cancel",busy).label,busy?null:open("fixtureRecovery"),"primary",true),
        button("Sign out",busy?null:["exitRecoveryFixture"],"text")],
      waitlist:[t("You're on the waitlist","large"),t("Ahaarly is at capacity. Your access has not been granted.","bodyMedium","muted"),
        button(recoveryFeedback("waitlist",busy).label,busy?null:["checkAuthFixture"],"primary",true),button("Sign out",busy?null:["signOut"],"text")],
      deleted:[t("Your account was deleted","large"),t("Your food log and photos on this phone remain yours. You can start a new account.","bodyMedium","muted"),
        button("Start a new account",busy?null:["restartAuthFixture"],"primary",true),button("Sign out",busy?null:["signOut"],"text")],
      rebind:[t("Keep this phone's data?","large"),t("This is a different simulated account. Your existing local data is not removed.","bodyMedium","muted"),
        button("Keep this phone's data",busy?null:["confirmRebindFixture"],"primary",true),button("Sign out",busy?null:["signOut"],"text")],
      signIn:[row("auth-brand",mark(true),t("Ahaarly","large")),t("Log what you eat by chatting","bodyLarge","muted"),
        s.deletionCheckRequired&&statusLine("Deletion request outcome is unknown. Sign in with Google to check your account status. Your local data remains on this phone.","waiting"),
        node("google",{action:busy?null:open("google"),busy:ui.busy?.operation==="signIn"})]
    };
    return screen("",[node("authArtwork",{still:state!=="signIn"||busy||!!ui.modal}),node("structured",{className:"auth-bottom"},[
      blocks[state]||blocks.signIn,ui.error&&statusLine(ui.error,"failed"),
      busy&&state!=="signIn"&&statusLine("Checking account status…","running"),
      row("auth-links",button("Terms of Service",busy?null:open("terms"),"text"),button("Privacy Policy",busy?null:open("privacyPolicy"),"text"))
    ])],{className:"sign-in auth-draft"});
  }
  // NV-12: share of credits left = balance (after holds and debt) over the granted total of the
  // unexpired lots that still hold credit. Colour never carries the state alone; the label does.
  function creditsRing(summary) {
    if (!summary || !Number.isFinite(summary.balanceMicro)) return { state: "unknown", percent: null, label: "Credits, not loaded. Open Credits" };
    const granted = (summary.lots || []).filter(l => l.remainingMicro > 0).reduce((n, l) => n + (Number(l.initialMicro) || 0), 0);
    const percent = granted > 0 && summary.balanceMicro > 0 ? Math.max(0, Math.min(100, Math.floor(summary.balanceMicro * 100 / granted))) : 0;
    // HA-48 / NV-12: a voucher assigned to this account adds a dot and a word to the label.
    const waiting = waitingVouchers(summary).length > 0;
    const more = waiting ? ", voucher waiting" : "";
    if (percent <= 0 || summary.balanceMicro <= 0) return { state: "none", percent: 0, waiting, label: "Credits: none left" + more + ". Open Credits" };
    if (percent <= 10) return { state: "low", percent, waiting, label: "Credits: " + percent + "% left, running low" + more + ". Open Credits" };
    return { state: "ok", percent, waiting, label: "Credits: " + percent + "% left" + more + ". Open Credits" };
  }
  // HA-48: vouchers assigned to the signed-in account's email, soonest redeem-by first.
  const waitingVouchers = summary => Array.isArray(summary?.waitingVouchers) ? summary.waitingVouchers : [];
  const IST_DATE = new Intl.DateTimeFormat("en-GB", { day: "numeric", month: "short", year: "numeric", timeZone: "Asia/Kolkata" });
  const voucherLine = v => "Lasts " + v.validityDays + " days after you redeem it. Redeem by " + IST_DATE.format(new Date(v.redeemBy)) + ".";
  const waitingCount = n => n === 1 ? "1 voucher waiting" : n + " vouchers waiting";
  // Preview fixtures for the ring's states, chosen with the Connections control.
  const creditsFixture = mode => mode === "credits-unknown" || mode === "offline" ? null : B.isFixture(mode) ? B.summary(mode) : ({
    "credits-low": { balanceMicro: 16000000, lots: [{ initialMicro: 200000000, remainingMicro: 16000000 }] },
    "credits-none": { balanceMicro: 0, lots: [] },
    // HA-48: one voucher assigned to this account, with the Terms already accepted so one tap redeems it.
    "credits-voucher": { balanceMicro: 125000000, termsAccepted: true, lots: [{ initialMicro: 200000000, remainingMicro: 125000000 }],
      waitingVouchers: [{ id: "waiting-1", credits: 100, validityDays: 60, redeemBy: "2027-03-19T18:29:59Z", codeLast4: "7KQ2" }] }
  })[mode] ?? { balanceMicro: 125000000, lots: [{ initialMicro: 200000000, remainingMicro: 125000000 }] };
  const rememberedCredits = (cache, owner, incoming) =>
    !owner ? null : incoming ? { owner, summary: incoming } : cache?.owner === owner ? cache : null;
  const visibleCredits = ui => Object.hasOwn(ui, "creditsSummary") ? ui.creditsSummary : creditsFixture(ui.mode);
  // BL-01 / BL-25: the preview's Build control; the site build never offers a purchase.
  const buildOf = ui => ui?.build === "site" ? "site" : "play";
  const canBuy = ui => B.offered(visibleCredits(ui), buildOf(ui));
  // ST-17/19, HA-07, HA-71: "no AI" means "no usable credits". An unknown balance still tries, because the server decides.
  const hasUsableCredits = ui => { const c = visibleCredits(ui); return c == null || (c.balanceMicro ?? 0) >= 1000000; };
  // Five bottom tabs (Dashboard, Food log, Chat, Meal plan, Profile). Chat sits in the centre.
  // Food log and My Foods share the Food log tab through a segmented control.
  const tabOf = { dashboard: "dashboard", foodLog: "food", foods: "food", day: "chat", mealPlan: "plan", profile: "profile", settings: "profile" };
  const tabItems = active => [
    { key: "dashboard", label: "Dashboard", name: "dashboard", action: ["tab", "dashboard"] },
    { key: "food", label: "Food log", name: "food-log", action: ["tab", "foodLog"] },
    { key: "chat", label: "Chat", name: "chat", action: ["tab", "day"] },
    { key: "plan", label: "Meal plan", name: "calendar", action: ["tab", "mealPlan"] },
    { key: "profile", label: "Profile", name: "person", action: ["tab", "profile"] }
  ].map(item => ({ ...item, active: item.key === active }));
  // UP-14: a newer version from Google Play takes the place of the app until it is installed.
  function requiredPlayUpdate(s, ui) {
    return node("structured", { className: "update-gate" }, [
      t("Update Ahaarly", "large"),
      t("A new version of Ahaarly is ready. Update to keep using the app.", "bodyLarge", "muted"),
      ui.updateOutcome && t(ui.updateOutcome, "bodyMedium", "warning"),
      button("Update", ui.busy ? null : ["install"], "primary", true),
      t("Preview: Google Play's full-screen update finishes at once.", "label", "muted")
    ]);
  }
  // QR-03: the data cannot be opened. Four choices, and none of them deletes the damaged file.
  function dataRecovery(s, ui) {
    const go = action => ui.busy ? null : action;
    return node("structured", { className: "update-gate" }, [
      t("Ahaarly can't open its data on this phone.", "large"),
      t("Nothing has been deleted.", "bodyMedium", "muted"),
      button("Retry", go(["dataRetry"]), "primary", true),
      s.drive && button("Restore from Google Drive", go(open("driveList")), "secondary", true),
      button("Restore from a file", go(open("importBackup")), "secondary", true),
      button("Save a copy", go(["dataSaveCopy"]), "secondary", true),
      ui.dataRecovery && t(ui.dataRecovery.text, "bodyMedium", ui.dataRecovery.failed ? "warning" : "muted")
    ]);
  }
  function page(s, ui) {
    if (ui.mode === "database-damaged") return dataRecovery(s, ui);
    // SEC-13: locked, this is all there is.
    if (ui.locked && s.settings.appLock) return screen("", [center(mark(true), t("Ahaarly is locked", "headline"), button("Unlock", ["unlock"]))], { className: "app-lock", noTabs: true });
    if (s.update === "required" && !s.installed && s.signed) return requiredPlayUpdate(s, ui);
    const view = pageContent(s, ui);
    const profileChild = N.profileConnectionPage(ui);
    // PR-19: Daily targets opened from the Dashboard belongs to the Dashboard tab.
    const active = ui.page === "profile" && ui.data?.dashboard ? "dashboard" : tabOf[ui.page] || (profileChild ? "profile" : null);
    if (!active) return view;
    const food = ui.page === "foodLog" || ui.page === "foods";
    const segments = node("segmented", { items: [
      { label: "Food log", active: ui.page === "foodLog", action: ["tab", "foodLog", { date: s.date }] },
      { label: "My Foods", active: ui.page === "foods", action: ["tab", "foods"] }
    ] });
    // Tab screens are destinations: no back arrow. Chat keeps its history menu; Settings is a step inside Profile.
    const plain = ui.page !== "day" && ui.page !== "settings";
    const profilePage = ui.page === "profile" && ui.data?.section;
    return { ...view, back: ui.page === "settings" || profilePage || profileChild || (ui.page === "foodLog" && ui.data?.step && ui.history?.length) ? view.back : false, leading: plain ? undefined : view.leading,
      children: food ? [segments, ...view.children] : view.children,
      // Profile's header carries the gear; Settings opens from it (the body no longer repeats it).
      actions: ui.page === "profile" ? (profilePage ? [] : [icon("settings", "Settings", go("settings"))]) : view.actions,
      footer: [...(view.footer || []), node("tabBar", { items: tabItems(active) })] };
  }
  function pageContent(s, ui) {
    const p = ui.page;
    const current = s.chats.find(c => c.id === s.dayChat) || s.chats[0];
    const foodLog = byDate(s.foodLog, s.date);
    const sx = s.settings;
    const back = true;
    const opts = { back };
    const selectedFood = s.foods.find(f => f.id === ui.data?.id) || product;

    switch (p) {
      case "deletionReceipt": if(ui.draftDesign)return draftSignIn(s,ui,true); return screen("", [center(mark(true),
        t("Deletion request submitted", "large"),
        node("status",{text:"Your access is suspended while the simulated request is reviewed.",state:"done",live:true}),
        t("Reference: " + (s.deletionReceipt?.reference || "Unavailable")),
        s.deletionReceipt?.date && t("Requested: " + dateLabel(s.deletionReceipt.date)),
        t("Your food log and Drive backups remain unchanged. Preview only.", "bodyLarge", "muted"),
        button("Continue to sign in", ["continueDeletionReceipt"], "primary", true))], {className:"sign-in"});
      case "signIn": if(ui.draftDesign||ui.termsGate||ui.authFixture)return draftSignIn(s,ui); return screen("", [center(mark(true), requiresUpdate(s, ui)
        ? requiredUpdate("Install a newer version to sign in to Ahaarly.")
        : ui.recoveryFixture ? [
          t("Your account deletion is under review", "large"),
          s.deletionReceipt && t("Reference: " + s.deletionReceipt.reference),
          s.deletionReceipt && t("Requested: " + dateLabel(s.deletionReceipt.date)),
          t("Your data on this phone and in Google Drive remains yours. Preview only.", "bodyLarge", "muted"),
          button(recoveryFeedback("cancel", !!ui.busy).label, ui.busy ? null : open("fixtureRecovery"), "primary", true),
          button("Sign out", ui.busy ? null : ["exitRecoveryFixture"], "text"),
          ui.busy && statusLine("Wait for verification to finish.", "running"),
          ui.error && statusLine(ui.error, "failed")
        ] : [t("Sign in to Ahaarly", "large"),
          t("Continue with a verified Google account to use Ahaarly. Your food log, daily chats, and photos stay on this phone.", "bodyLarge", "muted"),
          card(node("google", { action: open("google"), busy: ui.busy?.operation === "signIn" }), t("By continuing you confirm you are 18 or older and agree to the Terms of Service", "bodySmall", "muted"), ui.error && t(ui.error, "bodyMedium", "warning"))],
        button("Terms of Service", ui.busy ? null : open("terms"), "text"), button("Privacy Policy", ui.busy ? null : go("privacy"), "text"))], { className: "sign-in" });
      case "onboarding": return onboardingPage(s, ui);
      case "privacy": return screen("Privacy", [officialLink("Full privacy policy","https://ahaarly.com/privacy/"),privacy.map(([title, description]) => section(title,t(description))), button("Request account deletion", open("accountDeletion"), "danger")], {...opts,className:"settings-subpage legal-reading"});
      case "day": {
        const busy = ui.busy?.scope === current;
        const totalsDay = current.date; // NC-16
        const dayLog = totalsDay ? byDate(s.foodLog, totalsDay) : [];
        const preBody = [
          totalsDay && totalsStrip(dayLog, totalsDay)
        ].filter(Boolean);
        return screen("Ahaarly", [
          current.messages.length ? [
            current.messages.map((m, i) => chatTurn(m, i, current.messages[i - 1]?.date, s, busy, false, ui.busy?.message, ui)),
            current.proposal && estimate(current.proposal, null, busy, s, ui?.cardSave), !current.proposal && current.discarded && t("Discarded", "label", "muted"), turnOutcomes(current, null, s, ui, busy)
          ] : center(mark(), t("What did you eat?", "headline"),
            !hasUsableCredits(ui) && button("Redeem voucher", go("credits"), "text"),
            current.date && !ui.composer && !ui.photos?.length && node("structured", { className: "starters col" },
              ["250 mL water", "2 roti and dal for lunch", "Lunch 600 kcal"].map(starter => button(starter, ["starter", starter], "starter", true)))),
          chatStatus(busy, ui.error, (ui.composer || "").trim(), ui.busy?.slow)
        ], {
          chat: true, preBody, subtitle: current.date === today ? "Today · " + dateLabel(today) : current.date ? dateLabel(current.date) : current.title,
          leading: row("nowrap", ui.data.foodLogBack && icon("back", "Back to Food log", ["back"]), icon("menu", "Menu", open("menu"))),
          actions: [node("creditsRing", { ...creditsRing(visibleCredits(ui)), action: go("credits") })],
          footer: [...offlineLine(ui), ...pastChatNote(current, busy), ...unsavedCardNote(s, current, busy), compose(ui, false, busy, s.foodLog)]
        });
      }
      case "foodLog": {
        // HC-20: entries on any day not in Health Connect, with each affected day and one retry for all.
        const pending = s.pendingRemovals || [];
        const unsynced = s.foodLog.filter(f => !f.synced).concat(pending);
        const days = [...new Set(unsynced.map(f => f.date))].filter(date => date !== s.date).sort();
        const healthOnly = byDate(s.healthOnly || [], s.date);
        const retry = ui.foodLogRetry?.date === s.date ? ui.foodLogRetry : null;
        const retrying = !!retry?.pending;
        return screen(foodDayLabel(s.date), [
        (unsynced.length || retrying) && col(t(unsynced.length + (unsynced.length === 1 ? " entry is" : " entries are") + " not in Health Connect", "title", "warning"),
          days.length && row("", days.map(d => button(dateLabel(d), ui.busy ? null : ["openAffectedChat", d], "text"))),
          button("Retry all", ui.busy ? null : ["retryFood", unsynced.map(f => f.id)], "text"),
          ui.busy && !retrying && t("Wait for the current action to finish.", "label", "muted")),
        // FL-23, UC-26: until the day is read, blocks the size of the page; never zeros or "Nothing logged".
        ...ui.mode === "loading" ? [node("loadingBlocks", { page: "Food log", heights: [112, 72, 72, 72] })] : [
        node("structured", { className: "card food-log-totals" }, [
          // LK-114: the energy figure is read first; macros carry their chart series dot.
          row("baseline totals-energy", t(number(sum(foodLog, "kcal")), "headline"), t("kcal", "label", "muted")),
          metrics(...[["Protein", "p", "series3"], ["Carbs", "c", "series1"], ["Fat", "f", "series2"]].map(([label, key, series]) => [label, number(sum(foodLog, key)) + " g", series]))
        ]),
        foodLog.length ? col(meals.map(meal => {
          const entries = foodLog.filter(f => f.meal === meal).sort((a, b) => (a.time || "").localeCompare(b.time || ""));
          if (!entries.length) return null;
          return node("structured", { className: "meal-group col" }, [
            row("meal-heading", node("mealTile", { name: mealIcon(meal) }), t(meal, "title"), t(number(sum(entries, "kcal")) + " kcal", "label", "muted"),
              icon("more", meal + " options", open("mealOptions", { meal }))),
            entries.map(f => {
            const difference = D.healthDifference(f, s.foodLog, ui.mode);
            const drink = s.drinks.find(d => d.foodEntryId === f.id);
            const writing = ui.foodWrites?.includes(f.id);
            const pcFat = ["P " + number(f.p) + " g", "C " + number(f.c) + " g", "F " + number(f.f) + " g"].join("  ");
            return col(node("logEntry", { rowId: "log:" + f.id, name: f.name, photo: D.mealPhoto(s.chats, f.id), edit: open("editItem", { id: f.id }), menu: open("logOptions", { id: f.id }), disabled: !!ui.busy, insight:insightAccess(sx,s.foods.find(saved=>saved.id===f.myFoodId),"saved",true) }, [
              row("entry-heading", t(f.name, "bodyLarge"), t(number(f.kcal) + " kcal", "label")),
              row("entry-meta", foodSourceIcon(f) && glyph(foodSourceIcon(f)),
                t([portion(f), f.time, drink && number(drink.amount) + " mL"].filter(Boolean).join(" · "), "bodyMedium", "muted"),
                writing ? statusLine("Saving to Health Connect", "running") : !f.synced && (f.syncError === D.HEALTH_BUSY ? statusLine(D.HEALTH_BUSY, "waiting") : statusLine("Not in Health Connect", "failed"))),
              t(pcFat, "label", "muted"),
              !writing && f.syncError && f.syncError !== D.HEALTH_BUSY && t(f.syncError, "label", "warning")
            ]), difference && row("", { ...button(difference.mark, ui.busy ? null : open("healthDifference", { id: f.id }), "text"), className: "difference" }), !f.synced && row("", button("Retry sync", ui.busy ? null : ["retryFood", f.id], "text"),
                !writing && f.syncError === "Health Connect permission not granted" && button("Allow Health Connect", ui.busy ? null : open("welcome"), "text")));
          })]);
        })) : node("emptyState", { kind: "food-log", text: "Nothing logged. Tell the chat what you ate." })],
        byDate(pending, s.date).length > 0 && section("Removal pending", byDate(pending, s.date).map(f => col(
          t(f.name + " · " + number(f.kcal) + " kcal"),
          ui.foodRemovals?.includes(f.id) ? statusLine("Removing from Health Connect…", "running") : t(f.syncError, "label", "warning"),
          f.syncError === "Health Connect permission not granted" && button("Allow Health Connect", ui.busy ? null : open("welcome"), "text"),
          button("Retry removal", ui.busy ? null : ["retryFood", f.id], "text")))),
        sx.nutrition && healthOnly.length > 0 && section("In Health Connect only",
          t("Ahaarly wrote these, but they are not in this food log.", "bodyMedium", "muted"),
          healthOnly.map(food => {
            const attempt=ui.orphanRecovery?.id===food.id && ui.orphanRecovery?.day===s.date ? ui.orphanRecovery : null;
            const feedback=attempt && orphanRecoveryFeedback(s,attempt);
            const locked=Boolean(ui.busy || ui.orphanRecovery?.pending);
            return col(t(food.name + " · " + food.time + " · " + number(food.kcal) + " kcal"),
              feedback?.detail && node("status",{text:feedback.detail,state:attempt.pending ? "running" : "failed",live:true}),
              row("",button(attempt?.pending ? "Adding back…" : attempt?.error && !attempt.stale ? "Retry add back" : "Add back to my log",
                locked ? null : ["addBackHealthRecord",food.id],"text"),
                button("Remove from Health Connect",locked ? null : open("removeHealthRecord",{id:food.id}),"text")));
          })),
        sx.otherNutrition && s.date === today && section("Also in Health Connect", t("165 kcal from Google Fit", "bodyMedium", "muted"),
          row("between nowrap", t("Banana · 165 kcal"), t("11:05", "bodyMedium", "muted")))
      ], { ...opts, band: "Meals and totals for the day", preBody: [(retry || ui.foodWrites?.length > 0 || ui.foodRemovals?.length > 0) &&
        node("structured", { className: "fixed-date" }, [statusLine(retrying || !retry ? "Updating Health Connect…" : retry.message,
          retrying || !retry ? "running" : retry.remaining ? "failed" : "done")])] });
      }
      case "dashboard":
      case "nutrition":
      case "drinks": return dashboard(s, ui, opts);
      case "foods": {
        const search = folded(ui.query || "");
        const shelf = D.foodShelf(s.foods, s.foodLog, ui.query, today), foods = shelf.all;
        const foodLine = f => foodRow(f, go("foodDetail", { id: f.id }), sx);
        return screen("My Foods", [
          node("field", { label: "Search saved foods", key: "query", value: ui.query || "", input: "search", outlined: true }),
          s.foodSaveRecovery && card(t("Interrupted save", "title"),
            t(s.foodSaveRecovery.food.name, "bodyMedium", "muted"),
            t("Check the reviewed save before trying again. Catalog sharing will not be repeated.", "bodyMedium"),
            s.foodSaveRecovery.error && t(s.foodSaveRecovery.error, "bodyMedium", "warning"),
            row("", button("Check save", open("foodSaveRecovery"), "text"), button("Discard review", open("discardFoodSaveRecovery"), "danger"))),
          s.foodSession && card(t("Unfinished food", "title"), t(s.foodSession.draft?.name || "A food you were adding with AI", "bodyMedium", "muted"),
            row("", button("Resume", ["resumeFoodChat"], "text"), button("Discard", open("discardFoodSession"), "danger"))),
          button("Discover catalog", open("discoverCatalog"), "text"),
          node("filter", { key: "query" }, [
            foods.length ? [shelf.recent.length && [t("Recent", "titleSmall", "muted"), shelf.recent.map(f => ({ ...foodLine(f), rowId: undefined })), t("All foods", "titleSmall", "muted")], foods.map(foodLine)] : search ? t("No saved food matches \u201c" + (ui.query || "").trim() + "\u201d. Tap + to add it.", "bodyMedium", "muted")
              : node("emptyState", { kind: "my-foods", text: "No saved foods yet. Tap + to add one." })
          ])
        ], { back, className: "my-foods", band: "Find and manage your saved foods", actions: [
          icon("packaged-food", "Barcode", s.canSeedCatalog === false ? open("scanner", { origin: "foods" }) : open("barcodeActions")),
          icon("add", "Add food", open("addFoodOptions"))
        ] });
      }
      case "foodDetail": {
        const f = selectedFood;
        const detail = savedFoodDetail(f, " · ");
        return screen("", [
          node("structured", { className: "food-detail-heading" }, [
            node("structured", { className: "food-detail-intro" }, [
              node("foodHeading", { label: f.name }),
              detail && t(detail, "bodyLarge"),
              f.source === "label_photo" && t("Read from a label photo", "bodyMedium", "muted"),
              f.aliases && t("Also called " + f.aliases, "bodyMedium", "muted")
            ]),
            f.code && node("structured", { className: "food-barcode" }, [
              node("barcodeNumber", { code: f.code, action: ui.busy ? null : open("barcodeOptions", { id: f.id }) }),
              icon("refresh", "Re-check catalog", ui.busy ? null : ["recheckBarcode", f.id], true)
            ])
          ]),
          allergenNotes(allergenReport(s, f), f.name),
          insightAccess(sx,f,"saved"),
          ui.data?.barcodeMatch && t("This barcode is already in My Foods.", "bodyMedium", "muted"),
          macroSplit(f), facts(f),
          shareStatusLine(f, s.settings)
        ], { back, className: "food-detail", footer: [button("Update with AI", ["draftFood", f.id], "primary", true)],
          actions: [icon("edit", "Edit " + f.name, open("foodEditor", { id: f.id })), icon("delete", "Delete " + f.name, open("deleteSaved", { id: f.id }))] });
      }
      case "foodChat": {
        const busy = ui.busy?.scope === ui.foodMessages;
        const captureWork = busy && ui.busy.capture;
        const failedCapture = !busy && ui.foodMessages.find(m => m.unanswered && m.phoneRead);
        return screen(ui.data.seeding ? "Add catalog product" : ui.data.id ? "Update food" : "Add food", [
          ui.foodMessages.length ? ui.foodMessages.map((m, i) => chatTurn(m, i, ui.foodMessages[i - 1]?.date, s, busy, true, ui.busy?.message))
            : t("Share a label, food photo, or nutrition details.", "bodyMedium", "muted"),
          ui.data.catalogBarcode && !ui.data.catalogPhotoReady &&
            t("Photograph the back of the pack so the nutrition table and barcode are visible.", "bodyMedium", "muted"),
          ui.draft && !captureWork && col(t(ui.draft.name || "New food", "large"), insightAccess(sx,ui.draft,captureOrigin(ui.draft,{saved:!!ui.data.id})), facts(ui.draft), foodChanges(s.foods, ui.draft),
            button("Review draft", busy ? null : open("foodEditor", { draft: true }), "primary", true)),
          captureWork && node("captureChecklist", { rows: D.captureRows({ ...ui.draft, ...captureWork.food }, captureWork), before: captureWork.before }),
          failedCapture && node("captureChecklist", { rows: D.captureRows(ui.draft, null, failedCapture.phoneRead) }),
          captureWork ? captureStatusLine(captureWork, ui.busy?.slow) : chatStatus(busy, ui.error, (ui.composer || "").trim(), ui.busy?.slow)
        ], { back, footer: [...offlineLine(ui), compose(ui, true, busy)] });
      }
      case "settings": return screen("Settings", [
        section("Connections", node("structured", { className: "settings-navigation" }, [
          link("Credits", waitingVouchers(visibleCredits(ui)).length ? waitingCount(waitingVouchers(visibleCredits(ui)).length) : visibleCredits(ui)?.balanceCredits != null ? visibleCredits(ui).balanceCredits + " credits" : "Balance and vouchers", go("credits"), "", "dashboard"),
          link("Health Connect", "What Ahaarly reads and writes", go("health"), "", "link"),
          link("Permissions", "Health Connect, camera, microphone", go("permissions"), "", "privacy"),
          link("Backup", "Google Drive and files", go("backup"), "", "backup"),
          link("Usage", "Credits used", go("usage"), "", "dashboard")
        ])),
        // DX-40: applies at once, to the whole app.
        section("Theme", node("segmented", { label: "Theme", items: ["Device setting", "Light", "Dark"].map(label =>
          ({ label, active: (sx.theme || "Device setting") === label, action: ui.busy ? null : ["setPreference", "theme", label] })) }), preferenceFeedback("theme", ui)),
        section("Photos", { ...field("Keep photos", "retention", sx.retention || "30 days", "select", photoRetentionOptions), preference:true, disabled:!!ui.busy },preferenceFeedback("retention",ui),
          link("Photos on this phone", D.keptPhotosLine(D.keptPhotos(s, today).all.length), D.keptPhotos(s, today).all.length ? open("keptPhotos") : null)),
        section("Packaged foods", preferenceSwitch("savePackagedFoods",sx,ui),preferenceSwitch("showLabelInsights", sx, ui)),
        section("Data sharing", preferenceSwitch("shareCatalogProducts", sx, ui), preferenceSwitch("diagnosticsEnabled", sx, ui), preferenceSwitch("hideRecentsPreview", sx, ui),
          node("structured", { className: "col" }, [preferenceSwitch("appLock", { appLock: sx.appLock === true }, ui),
            sx.appLock && t("Ask again after", "label"),
            sx.appLock && node("segmented", { label: "Ask again after", items: ["Immediately", "1 minute", "5 minutes"].map(label =>
              ({ label, active: (sx.lockAfter || "1 minute") === label, action: ui.busy ? null : ["setPreference", "lockAfter", label] })) })].flat())),
        section("About",
          node("version", {
            label: s.installed ? "Version 0.5.0" : "Version 0.4.0",
            status: ui.busy?.operation === "updates" ? "Checking for updates…" : s.update === "failed" ? "Couldn't check for updates"
              : s.update === "required" ? "Update required" : "Up to date",
            warning: s.update === "failed",
            action: ui.busy ? null : ["checkUpdates"]
          }),
          // UP-13 5: no automatic-check switch; the check reads Google Play on the phone.
          link("Source code and licence", "On GitHub", open("source"))),
        section("Legal", node("structured", { className: "settings-navigation" }, [
          link("Privacy Policy", "How your data is handled", go("privacy"), "", "privacy"),
          link("Terms of Service", "Conditions of use", open("terms"), "", "info")
        ])),
        section("Account management", link("Sign out on all phones", "For a lost phone.", open("signOutEverywhere")),
          link("Erase data on this phone", "Before you give this phone away.", go("eraseData")),
          t("Removes your Ahaarly account.", "bodyMedium", "muted"),
          button("Request account deletion", open("accountDeletion"), "danger"))
      ], { ...opts, className: "settings-screen", band: "Manage your app and connections" });
      case "credits": { const summary = visibleCredits(ui); const buy = canBuy(ui);
        const pending = B.pendingRows(summary, B.config(summary).packs); return screen("Credits", [
        // UC-26, UC-27: rows while the first summary loads, the reason with Retry, or the remembered balance and its age.
        ui.mode === "loading" ? loadingRows("credits") : ui.mode === "credits-unknown" ?
          statusCard(t("Couldn't load credits. Check your connection and retry.", "bodyMedium", "warning"), button("Retry", ["retryCredits"], "text"))
        : ui.mode === "offline" ? statusCard(statusHeading("Available balance", "125 credits"), t("Last updated 14:05", "bodyMedium", "muted"), button("Retry", ["retryCredits"], "text"))
        : statusCard(statusHeading("Available balance", summary ? Math.max(0, Math.floor(summary.balanceMicro / 1e6)) + " credits" : "Not loaded"),
          // BL-22: debt from a refund (or HA-33) is one line in the balance card, in both builds.
          B.debtLine(summary?.debtMicro) && t(B.debtLine(summary.debtMicro), "bodyMedium", "muted")),
        // BL-11: in the play build, while packs are offered, Buy credits sits directly below the balance card.
        buy && button(B.COPY.title, go("buyCredits"), "primary", true),
        // BL-21: purchases Google Play has not confirmed yet, one row each, until the server stops listing them.
        pending.length > 0 && section(B.COPY.pendingTitle, pending.map(p =>
          col(t(p.title, "bodyMedium"), t(p.line, "bodyMedium", "muted")))),
        // HA-48: vouchers assigned to this account wait below the balance, each with its own Redeem.
        waitingVouchers(summary).length > 0 && section("Waiting for you", waitingVouchers(summary).map(v =>
          node("structured", { className: "waiting-voucher" }, [
            col(t(v.credits + " credits", "bodyMedium"), t(voucherLine(v), "bodyMedium", "muted")),
            button("Redeem", ["redeemWaiting", v], "secondary")]))),
        // BL-11 / UC-02: Buy credits is the page's primary button while it shows; Redeem voucher steps down.
        // UC-34: a waiting voucher has its own Redeem above; only a different code needs another way in.
        button(summary?.waitingVouchers?.length ? "Have a code?" : "Redeem voucher", ["go", "redeemVoucher", {
          termsAccepted: false, currentTermsVersion: "2026-12-16"
        }], summary?.waitingVouchers?.length ? "text" : buy ? "secondary" : "primary", true),
        section("Today's use",
          row("between", t("Used today", "bodyMedium"), t("3.50 of 10.00 credits", "bodyMedium", "muted")),
          meter([35, "accent"]),
          t("Resets at 12:00 AM IST", "bodyMedium", "muted")),
        section("Approximate cost per action",
          row("between", t("Typed meal", "bodyMedium"), t("0.12 credits", "bodyMedium", "muted")),
          row("between", t("Meal photo", "bodyMedium"), t("0.45 credits", "bodyMedium", "muted")),
          row("between", t("Barcode web search", "bodyMedium"), t("Not measured", "bodyMedium", "muted"))),
        section("Credit lots",
          summary?.lots.length ? summary.lots.map(lot => row("between", col(t(lot.source === "play" ? "Credit pack" : "Voucher", "bodyMedium"),
            t("Expires " + (lot.expiresAt ? IST_DATE.format(new Date(lot.expiresAt)) : "15 Jan 2027"), "bodyMedium", "muted")),
            t((lot.remainingMicro / 1e6).toFixed(2) + " credits", "bodyMedium", "muted")))
            : t(summary ? "No credits left. Redeem a voucher to add some." : "Refresh to load your credit lots.", "bodyMedium", "muted")),
        link("Usage", "Credits used", go("usage"), "", "dashboard")
      ], {...opts, className:"settings-subpage", actions: [
        // UC-01 / UC-07: refresh is a header action, not a button in the balance card.
        // HA-70c: the icon keeps its slot and spins while refreshing; no text is added.
        ui.busy?.operation === "credits" ? { ...icon("status-running", "Refreshing credits", null, true), tone: "refresh-running" }
          : icon("refresh", "Refresh credits", ui.busy ? null : ["refreshCredits"], true)]}); }
      case "buyCredits": {
        // BL-12 / BL-14 / BL-18 / BL-23: one muted line, the Terms panel when needed, one row per pack, then the Terms link.
        const data = ui.data || {};
        const model = B.pageModel(visibleCredits(ui), buildOf(ui), data);
        const notice = model.notice;
        return screen(B.COPY.title, [
          t(B.COPY.paidThrough, "bodyMedium", "muted"),
          model.needsTerms && node("structured", { className: "col terms-section" }, [
            t("Updated Terms of Service", "title"),
            node("structured", { className: "col terms-consent" }, [
              node("voucherTermsConsent", { checked: model.termsChecked, disabled: model.locked }),
              button("Read the updated Terms of Service", model.locked ? null : open("terms"), "text")
            ]),
            // LK-27: the reason the rows are off sits under the panel, not only on the rows.
            model.termsReason && node("status", { text: model.termsReason, state: "waiting", live: true })
          ]),
          notice && node("structured", { className: "col pack-notice" }, [
            node("status", { text: notice.text || B.COPY.loading, state: notice.state, live: true }),
            notice.action && button(notice.action.label, [notice.action.id], "secondary", true)
          ]),
          model.rows.length > 0 && node("structured", { className: "col pack-rows" }, model.rows.map(r =>
            node("packRow", { productId: r.productId, title: r.title, validity: r.validityLine, price: r.formattedPrice,
              label: r.label, busy: r.busy, disabledReason: r.disabledReason,
              action: r.enabled && !r.busy ? ["billingBuy", r.productId] : null,
              status: r.status && (r.status.text || r.status.action) ? { text: r.status.text, state: r.status.state,
                action: r.status.action ? [r.status.action.id, r.productId] : null, actionLabel: r.status.action?.label } : null }))),
          button(B.COPY.howCreditsWork, model.locked ? null : open("terms", { anchor: "price" }), "text")
        ], {...opts, className:"settings-subpage"});
      }
      case "redeemVoucher": {
        const data = ui.data || {};
        const needsTerms = !data.termsAccepted;
        const checked = Boolean(data.voucherTermsChecked);
        const error = data.voucherError;
        const waiting = data.voucher;
        const done = Boolean(data.voucherSuccess);
        return screen("Redeem voucher", [
          // HA-48: a waiting voucher shows its credits and dates in place of the code field.
          waiting ? card(t(waiting.credits + " credits", "title"), t(voucherLine(waiting), "bodyMedium", "muted"))
            : t("Enter your voucher code.", "bodyMedium", "muted"),
          !waiting && {...field("Voucher code", "voucherCode", ui.fields?.voucherCode || ""),
            disabled: Boolean(data.voucherBusy)},
          // UC-34: a different code can always be entered, whichever button opened this page.
          waiting && !done && button("Have a code?", data.voucherBusy ? null : ["voucherCode"], "text"),
          // HA-70b: title, then one panel holding the checkbox row and the Read link under its label.
          needsTerms && node("structured", { className: "col terms-section" }, [
            t("Updated Terms of Service", "title"),
            node("structured", { className: "col terms-consent" }, [
              node("voucherTermsConsent", { checked, disabled: Boolean(data.voucherBusy) }),
              button("Read the updated Terms of Service", data.voucherBusy ? null : open("terms"), "text")
            ])
          ]),
          error && t(error, "bodyMedium", "warning"),
          // LK-80: the receipt confirms with a drawn check; the first redemption on this device celebrates once.
          done && node("structured", { className: "celebration-host" }, [statusLine(data.voucherSuccess, "done"),
            node("celebration", { moment: "first_voucher_redemption" })]),
          button(data.voucherBusy ? "Redeeming…" : done ? "Done" : "Redeem",
            done ? ["back"] : data.voucherBusy || (needsTerms && !checked) ? null : ["redeemVoucher"],
            "primary", true)
        ], {...opts, className:"settings-subpage"});
      }
      case "health": return screen("Health Connect", [
        statusCard(statusHeading("Nutrition access",sx.nutrition ? "Ahaarly can save and read nutrition records." : "Nutrition read and write access is off."),
          !sx.nutrition && button("Allow nutrition access", open("permission", { key: "nutrition" })), link("Manage in Health Connect", "", go("healthPermissions"))),
        section("Dashboard data", sectionNote("Shown on your Dashboard."), healthSwitch("otherNutrition", sx, ui), healthSwitch("otherDrinks", sx, ui), healthSwitch("steps", sx, ui)),
        section("Write to Health Connect", sectionNote("Writes your drinks to Health Connect."), healthSwitch("syncDrinks", sx, ui)),
        section("Share with Claude", // HX-01: the four kinds the app shares; body fat, exercise and older history were removed (PL-Q7).
          sectionNote("Read only when your question needs it."),
          disclosure("Manage AI health access",ui,"healthAI",[...healthShareKinds.map(key => healthSwitch(key, sx, ui))]))
      ], {...opts,className:"settings-subpage"});
      case "permissions": return screen("Permissions", [
        ...permissionRowNodes(ui.onboarding || O.start(), ui.mode !== "health-unavailable", !!ui.busy),
        node("structured", { className: "settings-navigation" }, [link("Google Drive backup", s.drive ? "On" : "Off", go("backup"), "", "backup")]),
        button("Run setup again", ui.busy ? null : ["onbRunAgain"], "secondary", true)
      ], { ...opts, className: "settings-subpage" });
      case "healthPermissions": return screen("Health Connect permissions",
        Object.entries(healthLabels).map(([key, label]) => toggle(label, !!sx[key], ["managePermission", key])), opts);
      case "mealPlan": {
        // MP-60..69, MP-74: one fixed plan, read at a glance, edited by a small planner chat; nothing here is a chat card.
        const plan = s.mealPlan || { slots: {}, chat: [] };
        const slots = D.planSlots(s.profile);
        const slot = slots.includes(ui.planSlot) ? ui.planSlot : slots[0];
        const entry = plan.slots[slot];
        const projection = D.planSlotProjection(s, slot);
        const planning = ui.busy?.operation === "planner";
        const updated = (ui.planUpdated || []).includes(slot);
        const hasPlan = slots.some(id => plan.slots[id]);
        // MP-89: the button names the one meal it adds.
        const addLabel = projection.state === "logged" ? "Logged" : projection.state === "pending" ? "Review pending in chat"
          : "Add " + D.planSlotLabel(slot).toLowerCase() + " to today's log";
        const addAction = !entry || planning ? null : projection.state === "available" ? ["planAdd", slot] : null;
        const day = key => D.planDayTotal(plan, slots, key);
        const targets = planTargets(s, ui);
        const summary = D.planSummary(plan, slots, { calories: targets.calories, protein: targets.protein });
        const fillGap = !planning && D.planCanFill(plan, slots, D.planSkipped(plan), targets, planLogged(s));
        const tabs = node("structured", { className: "plan-tabs" }, slots.map(id => {
          const tab = D.planTabDetail(s, plan, id);
          return node("planTab", { label: D.planSlotLabel(id), detail: tab.detail, state: tab.state, selected: id === slot,
            action: ["planSlot", id], name: D.planSlotLabel(id) + ", " + tab.spoken });
        }));
        const table = node("structured", { className: "plan-table col" }, [
          row("between nowrap", t(entry ? entry.title : D.planSlotLabel(slot), "title"),
            { ...t("Updated", "label", "accent"), className: "plan-updated", hidden: !updated }),
          entry ? [
            // MP-76: tap an item to edit its portion and amount, or remove it.
            entry.items.map((i, index) => node("planItem", { name: "Edit " + i.name, action: planning || ui.busy ? null : open("planItem", { slot, index }) },
              [row("between nowrap plan-item", col(t(i.name, "bodyMedium"), t(i.portion, "label", "muted")),
                t(number(i.kcal) + " kcal", "bodyMedium", "muted"))])),
            t(D.planMacroLine(entry.items), "label", "muted")
          ] : [t("Nothing planned", "bodyMedium", "muted")]
        ]);
        const meters = hasPlan ? node("structured", { className: "plan-meters" }, summary.meters.map(m =>
          node("structured", { className: "plan-meter col" }, [row("between nowrap", t(m.label, "label", "muted"), t(m.text, "label")),
            m.share != null && { ...meter([m.share, "accent"]), className: "plan-meter-bar" }])))
          : null;
        return screen("Meal plan", [
          plan.chat.map(m => [node("structured", { className: "planner-msg " + m.role }, [t(m.text, "bodyMedium", m.role === "user" ? "" : "muted")]),
            // MP-81: two buttons for each meal named, on the reply's food day only.
            m.offerDay === today && (m.offer || []).filter(id => slots.includes(id)).map(id => row("preference-chips planner-offer",
              button("Just today", ["planJustToday", id], "text"),
              slots.length > 1 && button("Stop planning " + D.planSlotLabel(id).toLowerCase(), planning ? null : ["planStop", id], "text")))]),
          planning && statusLine("Updating your plan…", "running"),
          ui.planError && col(t(ui.planError, "bodyMedium", "warning"), button("Retry", ["planRetry"], "text"))
        ], { ...opts, className: "plan-screen", tabRoot: true,
          // Plan options sit in the page header, so the summary needs no "Your plan" row.
          actions: hasPlan ? [icon("more", "Plan options", planning ? null : open("planOptions"), true)] : [],
          preBody: [node("structured", { className: "plan-fixed" }, [
            node("structured", { className: "plan-summary col" }, [
              meters,
              t(hasPlan ? "Carbs " + number(day("c")) + " g · Fat " + number(day("f")) + " g · Estimates, not medical advice." : "Estimates, not medical advice.", "label", "muted")]),
            tabs,
            table,
            button(addLabel, addAction, projection.state === "available" ? "primary" : "secondary", true)
          ])],
          footer: [row("preference-chips", D.planPrompts(plan, slots, slot, today, fillGap).map(text => chip(text, planning ? null : ["planPrompt", text], false))),
            ...offlineLine(ui),
            node("plannerComposer", { text: ui.planText || "", disabled: planning })] });
      }
      case "profile": {
        const p = { ...s.profile, glassMl: ui.fields?.glassMl ?? D.glassSize(sx), ...ui.fields };
        const fields = profileFields(p);
        const section_ = ui.data?.section || null;
        const identity = node("structured", { className: "profile-photo" }, [
          node("structured", {className:"profile-avatar-edit"}, [avatar(s.profile.name, p.photo, true), {...icon("edit","Change photo",ui.busy?null:open("profilePhotoActions")), profileEdit:true}]),
          compactGroup(t(s.profile.name || "Add your name","large"),node("text",{text:demo.email,style:"bodyMedium",tone:"muted",selectable:true}))]);
        const notice = requiresUpdate(s, ui) && requiredUpdate("Profile changes stay on this phone until you update and sync resumes.");
        const open_ = key => ui.busy ? null : ["profileOpen", key];
        if (!section_) {
          const sum = profileSummaries(p, CG.calorieMode(p) === "automatic" ? automaticGoal(s, ui, p) : null,
            PG.mode(p) === "automatic" ? automaticProtein(s, ui, p) : null);
          // PR-16: a short overview; each row opens its own page inside the Profile tab.
          return screen("Profile", [notice, identity, node("structured", { className: "settings-navigation" }, [
            link("Personal information", sum.personal, open_("personal"), "", "person"),
            link("Daily targets", sum.targets, open_("targets"), "", "dashboard"),
            link("Food preferences", sum.food, open_("food"), "", "meal-unknown")
          ]), button("Sign out", ui.busy ? null : ["profileSignOut"], "danger", true)], {...opts,className:"profile-screen profile-overview",tabRoot:true});
        }
        const glass = D.glassSize({ quickGlassMl: Number(p.glassMl) });
        const glassChips = [200,250,300].map(ml => chip(ml + " mL", ui.busy ? null : ["profileGlass", ml], Number(p.glassMl) === ml));
        const pages = {
          personal: ["Personal information", [
            section("About you", sectionNote("Used for your estimates."),
            fields.name,
            node("structured",{className:"profile-pair"},[fields.year,fields.sex])),
            section("Body and goal",
            // CG-16a: Weight and Height follow Sex; they are not in the summary and not sent to Claude.
            node("structured",{className:"profile-pair"},[bodyControl(s, ui, "weightKg", fields.weight), bodyControl(s, ui, "heightCm", fields.height)]),
            bodyNotes(s, ui, p),
            fields.goal),
            // PT-01: one optional question; tapping the selected answer clears it.
            section("Strength training",
            row("preference-chips", Object.entries(PG.STRENGTH).map(([id, name]) => chip(name, ui.busy ? null : ["profileStrength", id], p.strength === id))),
            t(PG.HELPER, "label", "muted")),
            fields.activity]],
          targets: ["Daily targets", [
            section("Calories and protein", targetModeControl(ui, p),
            calorieTargetSection(s, ui, p, fields),
            proteinTargetSection(s, ui, p, fields)),
            section("Activity", fields.steps),
            section("Water", fields.fluids,
            // PR-17 / ST-20: glass size is edited here and saved with Save changes.
            t("Glass size for quick drink entries","titleSmall"),
            row("preference-chips", glassChips),
            {...field("Glass size", "glassMl", p.glassMl, "decimal"), suffix:"mL"},
            ...waterReminderRows(sx, ui))]],
          food: ["Food preferences", [
            t(AL.PREFERENCES_TEXT,"bodyMedium","muted"),
            preferenceGroup(p,"mealSlots","Meals I plan",ui.busy),
            preferenceGroup(p,"allergies","Allergies",ui.busy),preferenceGroup(p,"diet","Diet",ui.busy),
            preferenceGroup(p,"addOns","Diet restrictions",ui.busy),preferenceGroup(p,"focus","Focus",ui.busy),
            node("structured", { className: "form-group" }, [link("Country",D.countryLabel(p.country),ui.busy?null:open("profileCountry"))]),
            preferenceGroup(p,"cuisines","Cuisines I eat",ui.busy),
            node("structured", { className: "col form-group" }, [t("Foods I avoid","title"),t("Dislikes, not allergies.","label","muted")]),
            row("preference-chips",(p.avoidedFoods||[]).map(name=>button(name+" ×",ui.busy?null:["removeAvoided",name],"secondary"))),
            // Same as the app: an inline field with an Add button, no dialog.
            row("nowrap avoid-add",field("Add a food","avoidedDraft",p.avoidedDraft||""),button("Add",ui.busy?null:["addProfileAvoided"],"text")),fields.notes]]
        };
        const [title, content] = pages[section_] || pages.personal;
        return screen(title, [notice, content], {...opts,className:"profile-screen profile-page",back:true,footer:[profileSave(s,ui)]});
      }
      // ST-29: what goes, what stays, the last backup, then one tick and one button.
      case "eraseData": {
        const count = (n, name) => n ? n + " " + name + (n === 1 ? "" : "s") : null;
        const photos = s.chats.flatMap(chat => chat.messages).reduce((n, m) => n + (m.photos?.length || 0), 0);
        const goes = [count(s.foodLog.length, "food"), count(s.drinks.length, "drink"), count(s.chats.length, "chat"), count(s.foods.length, "saved food"),
          count(photos, "photo"), "your profile and settings"].filter(Boolean).join(", ");
        const lost = s.foodLog.filter(food => !food.synced).length;
        const reason = D.eraseBlockReason(ui);
        return screen("Erase data on this phone", [
          section("What goes", t(goes[0].toUpperCase() + goes.slice(1) + "."),
            lost > 0 && t(lost === 1 ? "1 entry is not in Health Connect and will be lost." : lost + " entries are not in Health Connect and will be lost.", "bodyMedium", "warning")),
          section("What stays", t("Your Ahaarly account and credits, records in Health Connect, and backups in Google Drive.")),
          section("Last backup", t(s.drive ? s.driveFiles.length || ui.backupChecked ? "Backed up " + (ui.backupChecked ? "just now" : "2 hours ago") : "Not backed up yet" : "Google Drive backup is off.", "bodyMedium", "muted"),
            ui.busy?.operation === "driveBackup" ? node("backupProgress", { percent: ui.backupPercent, label: ui.backupPhase })
              : button(s.drive ? "Back up now" : "Export a file", ui.busy ? null : [s.drive ? "backupDrive" : "exportBackup"], "text")),
          t("This phone is signed out and Ahaarly closes. Open it again to start as new.", "bodyMedium", "muted"),
          node("termsCheckbox", { checked: Boolean(ui.fields?.eraseTicked), disabled: ui.busy?.operation === "erase", action: "tickErase", label: "I understand this can't be undone" })
        ], { ...opts, className: "settings-subpage", footer: [reason && t(reason, "label", "muted"),
          button(ui.busy?.operation === "erase" ? "Erasing…" : "Erase data", reason || ui.busy ? null : ["eraseData"], "danger", true)] });
      }
      // Backup: Drive is the everyday path; restore, delete and file export sit one tap away.
      case "backup": return screen("Backup", [
        statusCard(statusHeading("Google Drive",s.drive?demo.email:null,s.drive && icon("more","Google Drive options",ui.busy?null:open("driveMore"),true)), s.drive ? [
          ui.busy?.operation === "driveBackup" ? null : s.drivePaused ? t("Backups are paused. Open Google Drive options to retry disconnect or reconnect.","bodyMedium","warning") : s.driveError ? t(s.driveError, "bodyMedium", "warning")
            : ui.mode === "backup-overdue" && !ui.backupChecked ? t("12 changes waiting to back up", "bodyMedium", "muted")
            : ui.backupChecked ? (ui.backupDone ? node("structured", { className: "backup-fresh" }, [t("Backup is up to date · Backed up just now", "bodyMedium", "muted")])
              : t("Backup is up to date · Backed up just now", "bodyMedium", "muted"))
            : s.driveFiles.length ? t("Backed up 2 hours ago", "bodyMedium", "muted")
            : t("First backup waiting for Wi-Fi or unmetered data", "bodyMedium", "muted"),
          ui.busy?.operation !== "driveBackup" && !s.drivePaused && ui.mode === "backup-overdue" && !ui.backupChecked && !s.driveError && t("No backup since " + dateLabel(addDate(today, -4)), "bodyMedium", "warning"),
          ui.busy?.operation === "driveBackup" ? node("backupProgress", { percent: ui.backupPercent, label: ui.backupPhase })
            // LK-79: after a backup commits, the button comes back with a check that draws itself.
            : ui.backupDone ? node("structured", { className: "backup-done" }, [button("Back up now", ui.busy || s.drivePaused ? null : ["backupDrive"], "primary", true, "check")])
            : button("Back up now", ui.busy || s.drivePaused ? null : ["backupDrive"], "primary", true),
          !s.drivePaused && infoNote(BACKUP_NOTE)
        ] : [t(BACKUP_NOTE, "bodyMedium", "muted"),
          button("Connect Google Drive", open("driveAuth"), "primary", true)]),
        section("Backup files", s.drive && link("Restore from Drive","Replaces data on this phone",ui.busy?null:open("driveList"),"","backup"),
          link("Export backup file","One JSON file",ui.busy?null:["exportBackup"],"","backup"),
          link("Import backup file","Bring back an exported file",ui.busy?null:open("importBackup"),"","backup"),
          // BK-31: offered for 7 days after a restore.
          undoableRestore(s) && link("Undo last restore","Go back to your data from before "+restoreTime(undoableRestore(s).at),ui.busy?null:["undoRestore"],"","backup"))
      ], {...opts,className:"settings-subpage"});
      case "usage": {
        // UL-09: credits only, never model names or tokens.
        const usagePeriod = ui.usagePeriod || "7 days";
        const days = usagePeriod === "Today" ? 0 : usagePeriod === "7 days" ? 6 : 29;
        const calls = s.calls.filter(c => c.date >= addDate(today, -days));
        const credit = c => Number.isFinite(c.creditsMicro) ? c.creditsMicro : 0;
        const formatCredits = micro => (Math.trunc(micro / 10000) / 100).toFixed(2);
        const creditedCalls = calls.filter(c => Number.isFinite(c.creditsMicro));
        const uncreditedCalls = calls.length - creditedCalls.length;
        const totalCreditsMicro = creditedCalls.reduce((total, c) => total + c.creditsMicro, 0);
        const features = usageFeatures.map(label => {
          const value = calls.filter(c => usageFeature(c.feature) === label).reduce((total, c) => total + credit(c), 0);
          return { label, value };
        });
        const hourly = usagePeriod === "Today";
        const bucketKeys = hourly ? Array.from({ length: 24 }, (_, i) => String(i).padStart(2, "0"))
          : Array.from({ length: days + 1 }, (_, i) => addDate(today, i - days));
        const buckets = bucketKeys.map(key => [key, hourly ? key + ":00" : dateLabel(key),
          calls.filter(c => (hourly ? c.time.slice(0, 2) : c.date) === key).reduce((total, c) => total + credit(c), 0)]);
        const peak = buckets.reduce((a, b) => b[2] > a[2] ? b : a);
        const selected = buckets.find(b => b[0] === ui.usageBar);
        const shown = selected || (peak[2] ? peak : null);
        const daysWithCalls = [...new Set(calls.map(c => c.date))].sort().reverse();
        const balance = visibleCredits(ui);
        const requests = calls.length + (calls.length === 1 ? " AI request" : " AI requests");
        return screen("Usage", [node("structured",{className:"usage-period"},["Today","7 days","30 days"].map(label=>({...chip(label,["usagePeriod",label],usagePeriod===label),check:true}))),
          statusCard(node("structured",{className:"settings-status-heading"},[
            node("structured",{className:"settings-heading-copy"},[t("Credits used","bodyMedium","muted"),
              t(!calls.length?"No AI requests yet":!creditedCalls.length?"—":formatCredits(totalCreditsMicro)+" credits","headline")]),
            s.calls.length>0&&icon("more","Usage options",ui.busy?null:open("usageOptions"),true)]),
          t([calls.length ? requests : "", balance ? "Balance " + Math.floor(balance.balanceMicro/1e6) + " credits" : ""].filter(Boolean).join(" · "),"bodyMedium","muted"),
          uncreditedCalls>0&&t(uncreditedCalls+(uncreditedCalls===1?" request is":" requests are")+" still being counted.","label","muted")),
          // LK-94: an empty period shows no empty chart or breakdown.
          calls.length>0&&col(compactGroup(t(hourly ? "Credits per hour" : "Credits per day", "title"),
            t(shown ? shown[1] + " · " + formatCredits(shown[2]) + " credits" + (selected ? "" : " (peak)") : "No usage yet", "bodyMedium", "muted")),
            node("bars", { items: buckets, selected: selected?.[0], action: "usageBar", compact: true }),
            row("between", t(buckets[0][1], "label", "muted"), t(buckets.at(-1)[1], "label", "muted"))),
          calls.length>0&&node("structured",{className:"usage-feature-mix"},[t("Where credits went","title"),
            {...meter(...features.map((part,i)=>[part.value,"series"+(i+1)]).filter(([value])=>value>0)),segmented:true,decorative:true},
            features.map((part,i)=>node("usageSwatch",{label:part.label,color:"series"+(i+1),value:formatCredits(part.value),share:(totalCreditsMicro?Math.round(part.value/totalCreditsMicro*100):0)+"%"}))]),
          !calls.length&&t("No AI requests in this period.","bodyMedium","muted"),
          calls.length>0&&disclosure("Request history",ui,"usageCalls",daysWithCalls.map(day => col(t(day === today ? "Today" : dateLabel(day), "label", "muted"),
            calls.filter(c => c.date === day).map((c, index) => col(index > 0 && node("rule"),
              row("between", t(c.time + " · " + usageFeature(c.feature)),
                Number.isFinite(c.creditsMicro) ? t(formatCredits(c.creditsMicro) + " credits", "label") : t("Counting", "label", "muted"))))))),
          ui.usageCleared && node("status",{text:"Usage log cleared.",state:"done",live:true})], {...opts,className:"settings-subpage usage-screen"});
      }
      default: return screen("Ahaarly", [button("Open chat", go("day"))]);
    }
  }

  // UL-09: four plain features; label-photo purposes belong to the feature they came from.
  const usageFeatures = ["Chat", "My Foods", "Barcode lookups", "Chat titles"];
  const usageFeature = feature => usageFeatures.includes(feature) ? feature
    : /^My Foods/.test(feature || "") ? "My Foods" : "Chat";

  const healthShareKinds = ["weight", "height", "shareSteps", "activeCalories"];
  const healthLabels = { nutrition: "Nutrition access", otherNutrition: "Read nutrition from other apps", otherDrinks: "Read drinks from other apps", steps: "Read steps", syncDrinks: "Write hydration records", weight: "Read weight", height: "Read height", shareSteps: "Read steps for Claude", activeCalories: "Read active calories" };
  const cancel = () => button("Cancel", ["close"], "text");
  const confirm = (title, description, label, action, variant = "primary") => modal(title, [t(description), row("end", cancel(), button(label, action, variant))]);
  const editAmount = (name, value) => field(name, "amount", value, "decimal");
  const actionFooter = (label, action) => row("end", cancel(), button(label, action));

  function overlay(s, ui, selectedModal = ui.modal) {
    if (!selectedModal) return null;
    const { id, data = {}, draft = {} } = selectedModal;
    const chat = s.chats.find(c => c.id === s.dayChat) || s.chats[0];
    const proposal = data.message == null ? chat.proposal : chat.messages[data.message]?.proposal;
    switch (id) {
      case "profileCountry": return modal("Country",[field("Search countries","query",draft.query||"","search"),node("filter",{key:"query"},[link("Not set","",["chooseProfileCountry",""]),D.countryChoices(draft.query).map(([code,label])=>link(label,code,["chooseProfileCountry",code]))])],"sheet");
      case "noCredits": {
        // BL-11 / HA-71: in the play build, while packs are offered, Buy credits sits beside Redeem voucher
        // and the text names both.
        const buyable = canBuy(ui);
        return modal("Not enough credits", [t(buyable
            ? "Your message and photos are saved. Buy credits or redeem a voucher, then retry the message."
            : "Your message and photos are saved. Redeem a voucher in Credits, then retry the message."),
          row("end", button("Later", ["close"], "text"), button("Redeem voucher", ["noCreditsRedeem"]),
            buyable && button(B.COPY.title, ["noCreditsBuy"], "secondary"))]);
      }
      case "resetDemo": return confirm("Reset preview?", "This replaces your preview data in this browser with the sample records.", "Reset", ["resetDemo"], "danger");
      case "termsAcceptance": {
        const gate=ui.termsGate;if(!gate)return null;const feedback=N.termsFeedback(gate);
        return modal(gate.kind==="updated"?"We have updated our Terms":"Before you start",[
          gate.kind==="updated"&&t("Example version: "+gate.version+" · What changed: clearer explanations of estimates and consent.","bodyMedium","muted"),
          row("auth-links",button("Terms of Service",gate.pending?null:open("terms"),"text"),button("Privacy Policy",gate.pending?null:open("privacyPolicy"),"text")),
          node("termsCheckbox",{checked:gate.checked,disabled:gate.pending}),
          node("termsReason",{text:feedback.reason,state:gate.pending?"running":gate.error?"failed":"waiting"}),
          t("Draft preview only. No real agreement is recorded.","label","muted"),
          button(feedback.label,feedback.enabled?["acceptPreviewTerms"]:null,"primary",true),
          button("Not now",feedback.dismissible?["declinePreviewTerms"]:null,"text",true)
        ],"sheet",{noOutside:true,noClose:true});
      }
      case "sysPermission": {
        const copy = { health: ["Allow Ahaarly to access Health Connect?", "Read and write nutrition, hydration, weight, height, steps and active calories you choose."],
          camera: ["Allow Ahaarly to take pictures?", "Used for photos of food and labels, and barcodes."],
          mic: ["Allow Ahaarly to record audio?", "Used only while you dictate what you ate."] }[data.key];
        return modal(copy[0], [t("System dialog (preview)", "label", "muted"), t(copy[1]),
          row("end", button("Don't allow", ["onbPermission", data.key, false], "text"), button("Allow", ["onbPermission", data.key, true]))], "alert", { noOutside: true });
      }
      case "driveConsent": return modal("Allow Ahaarly to use Google Drive?", [t("Google sheet (preview)", "label", "muted"),
        t("Ahaarly keeps its backup in a private app folder. It cannot see your other Drive files."),
        row("end", button("Cancel", ["onbDrive", false], "text"), button("Allow", ["onbDrive", true]))], "alert", { noOutside: true });
      case "onbMore": return modal("More", [sheetAction("Sign out", ["signOut"], "", { danger: true })], "sheet");
      case "leaveSetup": return modal("Leave setup?", [t("You'll be signed out. Nothing is saved until you agree to the Terms."),
        row("end", button("Stay", ["close"], "text"), button("Leave", ["onbLeaveConfirm"], "danger"))]);
      case "redeemOnb": return data.voucher ? modal("Redeem voucher", [
          card(t(data.voucher.credits + " credits", "title"), t(voucherLine(data.voucher), "bodyMedium", "muted")),
          button("Have a code?", open("redeemOnb"), "text"),
          row("end", button("Cancel", ["close"], "text"), button("Redeem", ["onbRedeem"]))])
        : modal("Redeem voucher", [field("Voucher code", "code", draft.code || "", "text"),
        t("Any code works in this preview.", "label", "muted"),
        row("end", button("Cancel", ["close"], "text"), button("Redeem", String(draft.code || "").trim() ? ["onbRedeem"] : null))]);
      case "termsDeclined": return modal("Not now",[
        t("Access stays closed until you agree. Your data is not deleted."),
        button("Sign out",["signOut"],"secondary",true),
        button("Request account deletion",open("accountDeletion"),"danger",true),
        button("Back to agreement",["close"],"text",true)
      ]);
      case "appLockOff": return modal("Turn off app lock", [t("Your phone asks for your fingerprint, face or screen lock here."),
        row("end", button("Cancel", ["close"], "text"), button("Unlock", ["turnOffAppLock"]))]);
      case "discardChanges": return modal("Discard changes?",[t("Unsaved edits will be discarded. Saved data will not change."),row("end",button("Keep editing",["close"],"text"),button("Discard",["discardPageChanges"],"danger"))]);
      case "google": return modal("Choose an account", [t("Continue to Ahaarly", "bodyMedium", "muted"),
        link(demo.name, demo.email, ["signIn"], "", "person"), cancel()]);
      case "welcome": return modal("Connect nutrition", [t("Ahaarly uses Health Connect to save the food entries you approve and verify that they synced."),
        row("end", button("Not now", ["close"], "text"), button("Continue", open("permission", { key: "nutrition" })))]);
      case "menu": {
        const query = (draft.query || "").trim().toLowerCase();
        // NC-02, MN-05: today's chat is always there; another day's once something is sent in it, or while a draft waits.
        const drafts = { ...ui.chatDrafts, ...(ui.page === "day" && { [s.dayChat]: ui }) };
        const chats = D.menuChats(s.chats, drafts).filter(({ chat: c, empty }) => !query || !empty && (c.title.toLowerCase().includes(query) || chatDateMatches(chatDate(c), query)));
        const matches = query ? s.chats.flatMap(c => c.messages.flatMap((m, index) => {
          const text = D.withoutReference(m.text), offset = text.toLowerCase().indexOf(query);
          if (offset < 0) return [];
          return [link(c.title, text.slice(Math.max(0, offset - 28), offset + 112), ["selectChat", c.id, index])];
        })) : [];
        // NV-04: the chat drawer opens from the start edge with search, New chat and the chats.
        return modal("", [
          node("drawerBrand"),
          node("structured", { className: "drawer-actions col" }, [
            node("chatSearch", { value: draft.query || "", active: !!draft.searchActive }),
            node("drawerAction", { label: "New chat", name: "new-chat", action: ["newChat"] })
          ]),
          // MN-05: any past day opens from here, whether or not it has a chat yet.
          row("between nowrap drawer-chats-row", t("Chats", "label drawer-chats-label", "muted"),
            icon("calendar", "Open a day", open("openDay", {}, true))),
          node("filter", { key: "query" }, [
            chats.map(({ chat: c, empty }) => {
              const date = chatDate(c);
              return node("history", { id: c.id, dayOfMonth: c.date && Number(c.date.slice(-2)), selected: s.dayChat === c.id, action: ["selectChat", c.id],
                ...(!empty ? { label: c.title, detail: (date === today ? "Today · " : "") + historyDate(date) }
                  // NC-18: nothing is stored for it yet, so there is nothing to rename or delete.
                  : date === today ? { label: "Today", detail: historyDate(date), fixed: true } : { label: historyDate(date), detail: "Not sent yet", fixed: true }) });
            }),
            matches, !chats.length && !matches.length && t("No matching chats.")
          ])
        ], "drawer");
      }
      case "openDay": {
        const picked = draft.day ?? D.chatFoodDay(s.chats.find(c => c.id === s.dayChat));
        return modal("Open a day", [field("Day", "day", picked, "date"),
          draft.problem && t(draft.problem, "label", "warning"),
          row("end", button("Cancel", ["close"], "text"), button("OK", ["openDay", picked]))]);
      }
      case "chatOptions": {
        const selected = s.chats.find(c => c.id === data.id);
        return modal("Options for " + (selected?.title || "chat"), [
          sheetAction("Rename", ["renameFromMenu", data.id], "edit"),
          sheetAction("Delete chat", ui.busy ? null : open("deleteChat", { id: data.id }, true), "delete", { danger: true })
        ], "sheet");
      }
      // LK-100: + offers both ways to add; Barcode keeps its own header button.
      // UC-32: a saved food's own actions, from its row.
      case "savedFoodOptions": {
        const food = s.foods.find(f => f.id === data.id);
        return food && modal(food.name, [sheetAction("Edit", ui.busy ? null : open("foodEditor", { id: food.id }, true), "edit"),
          sheetAction("Delete", ui.busy ? null : open("deleteSaved", { id: food.id }, true), "delete", { danger: true })], "sheet");
      }
      case "discoverCatalog": return modal("Discover catalog", [t("Search approved products.", "bodyMedium", "muted"),
        field("Product, brand or barcode", "query", draft.query || "", "text"), button("Search catalog", ["form", "asked", draft.query || ""], "text"),
        catalogSearch(ui, draft)], "sheet");
      case "addFoodOptions": return modal("Add food", [
        sheetAction("Describe with AI", ["draftFood"], "chat"),
        sheetAction("Enter manually", open("foodEditor", { manual: true }, true), "edit")
      ], "sheet");
      case "deleteChat": {
        const target = s.chats.find(c => c.id === data.id);
        if (!target) return null;
        return chatDeletable(target)
          ? modal("Delete " + target.title + "?", [
            t("This removes its messages and photos from this phone and from your next Drive backup. It can't be undone."),
            row("end", button("Cancel", ["close"], "text"), button("Delete", ui.busy ? null : ["deleteChat", target.id], "danger"))])
          : modal("Keep " + target.title, [
            t("This chat has saved food or drinks, so it stays. Delete them in the Food log first if you want the chat gone."),
            row("end", button("OK", ["close"], "text"))]);
      }
      case "rename": return modal("Rename chat", [
        node("field", { label: "Title", key: "name", value: draft.name ?? s.chats.find(c => c.id === data.id)?.title,
          input: "text", outlined: true, trailing: icon("sparkle", "Suggest a title", ui.busy ? null : ["suggestTitle"]) }),
        ui.busy?.operation === "title" && statusLine("Suggesting a title…", "running"),
        draft.problem && t(draft.problem, "bodyMedium", "warning"),
        node("drinkProposalFooter", {...renameFooter(draft.name ?? s.chats.find(c => c.id === data.id)?.title, ui.busy), label:"Save", action:["rename", data.id]})
      ]);
      case "attachments": {
        const capacity = attachmentCapacity(ui.photos.length, !data.editor, !ui.busy);
        const photoAction = (label, action, name, detail = "") => ({...sheetAction(label, capacity.canAddPhoto ? action : null, name, { detail }),
          disabledReason: capacity.reason});
        return modal("Add attachment", [capacity.reason && t(capacity.reason, "bodyMedium", "muted"),
          photoAction("Take photo", open("pickPhoto", { target: "composer", mode: "camera" }, true), "camera"),
          photoAction("Choose photos", open("pickPhoto", { target: "composer" }, true), "photos"),
          photoAction("Use sample nutrition label", ["sampleLabel"], "photos", "Preview fixture"),
          photoAction("Use second product label", ["sampleSecondLabel"], "photos", "Different product · preview fixture"),
          !data.editor && sheetAction("Scan barcode", !ui.busy ? open("scanner", { origin: "day" }, true) : null, "packaged-food"),
          !data.editor && sheetAction("Select food", !ui.busy ? open("pickFood", {}, true) : null, "saved-food"),
          !data.editor && sheetAction("Add water", !ui.busy ? open("editDrink", { date: D.chatFoodDay(s.chats.find(c => c.id === s.dayChat)), chat: true }, true) : null, "drink")], "sheet");
      }
      case "localLabel": {
        const {food, reason} = D.labelReviewValidation(draft.name, draft.amount);
        return modal("Read from label", [
          t("Product name from catalog. Nutrition from your photo."),
          field("Product name", "name", draft.name),
          field("Amount consumed (g)", "amount", draft.amount, "decimal"),
          node("structured", {className:"col", localLabelFooter:true, localLabelReason:reason}, [
            food ? t(number(food.kcal) + " kcal for this amount") : t(reason, "bodyMedium", "muted"),
            row("end", cancel(), button("Review nutrition", food ? ["reviewLocalLabel"] : null))
          ])
        ], "sheet");
      }
      case "profilePhotoActions": {
        const photo=({...s.profile,...ui.fields}).photo;
        return modal("Profile photo", [
          sheetAction(photo?"Replace photo":"Change photo",ui.busy?null:open("pickPhoto",{target:"profile"},true),"edit"),
          photo&&sheetAction("Remove photo",ui.busy?null:["removeProfilePhoto"],"delete",{danger:true})
        ],"sheet");
      }
      case "pickPhoto": {
        if (data.mode === "camera") {
          if (data.target !== "composer") return modal("Take photo", [
            node("viewfinder", { photo: D.samplePhoto }),
            button("Capture sample photo", ["samplePhoto", data.target], "primary", true)
          ], "capture-sheet");
          const camera = selectedModal.camera || {ready: false, busy: false};
          const feedback = cameraCaptureFeedback(camera.ready, camera.busy, camera.error);
          return modal("Take photo", [
            node("viewfinder", { photo: D.samplePhoto }),
            feedback.reason && node("status", {text: feedback.reason, state: camera.error ? "failed" : "running", live: true}),
            node("cameraCaptureButton", {...feedback, action: feedback.enabled ? ["captureSampleCamera"] : null}),
            button("Choose photos", camera.busy ? null : open("pickPhoto", {target:"composer"}, true), "text")
          ], "capture-sheet");
        }
        const profile = data.target === "profile";
        return modal(profile ? "Choose photo" : "Choose photos", [
          node("samplePhotoChoice", { photo: D.samplePhoto, action: ["samplePhoto", data.target] }),
          node("field", { label: profile ? "Choose image" : "Choose images", key: "image", input: "file", multiple: !profile, picker: true })
        ], "capture-sheet");
      }
      case "photo": {
        const photos = data.photos || [data.src];
        const index = data.index || 0;
        return modal("Photo", [
          node("structured", { className: "photo-viewport" }, [node("photo", { src: photos[index], interactive: true })]),
          row("between", photos.length > 1 && [icon("previous", "Previous photo", index > 0 ? ["changePhoto", -1] : null),
            t((index + 1) + " / " + photos.length, "label"), icon("next", "Next photo", index < photos.length - 1 ? ["changePhoto", 1] : null)]),
          data.message != null && row("end", icon("delete", "Delete photo", open("deletePhoto", { message: data.message, index }))),
          row("end", button("Zoom out", ui.zoom > 1 ? ["zoom", -1] : null, "text"), button("Zoom in", ui.zoom < 3 ? ["zoom", 1] : null, "text"))
        ], "photo-view");
      }
      // DC-18: no Undo, since a deleted photo should be gone.
      case "deletePhoto": return confirm("Delete this photo?", "It leaves this phone now. A copy in your Drive backup goes once older restore points are replaced. The message and the logged food stay.",
        "Delete", ["deletePhoto"], "danger");
      case "keptPhotos": {
        const { all, old } = D.keptPhotos(s, today);
        return modal("Photos on this phone", [
          sheetAction("Delete photos older than 7 days", old.length ? open("deletePhotos", { days: 7 }, true) : null, "delete",
            { danger: true, detail: old.length ? D.photoCount(old.length) : "None are older" }),
          sheetAction("Delete all photos", all.length ? open("deletePhotos", { days: null }, true) : null, "delete", { danger: true, detail: D.photoCount(all.length) })], "sheet");
      }
      case "deletePhotos": { const { all, old } = D.keptPhotos(s, today), count = (data.days ? old : all).length;
        return confirm("Delete " + D.photoCount(count) + "?", "This can't be undone. Copies in your Drive backup go once older restore points are replaced. Your messages and logged food stay.",
          "Delete", ["deletePhotos"], "danger"); }
      case "dictation": return modal("Dictation", [row("", node("listening"), t("Listening…", "title")), t("Use sample speech to insert a transcript.", "bodyMedium", "muted"),
        button("Use sample transcript", ["dictate"]), button("Stop", ["close"], "text")], "sheet");
      case "messageActions": return modal("", [sheetAction("Copy", ["copyMessage", data.index], "copy"),
        sheetAction("Share", ["shareMessage"], "share"),
        // FU-07: my own messages only, and never while a reply runs.
        (data.editor ? ui.foodMessages : chat.messages)?.[data.index]?.role === "user" &&
          sheetAction("Edit and send again", ui.busy ? null : ["editMessage", data.index, data.editor], "edit")], "sheet");
      case "replaceDraft": return modal("Replace your draft?", [
        row("end", button("Keep draft", ["close"], "text"), button("Replace", ["editMessage", data.index, data.editor, true], "text"))]);
      case "share": return modal("Share message", [t(messageCopy((data.editor ? ui.foodMessages : chat.messages)[data.index])),
        button("Copy text", ["copyMessage", data.index])], "sheet");
      case "chooseEntry": {
        const feedback = foodReviewFeedback(ui,s.dayChat,data.index);
        return modal("Which entry?", [
          foodReviewStatus(feedback),
          data.targets.map(id => s.foodLog.find(food => food.id === id)).filter(Boolean)
            .map(food => link(food.name, food.date + " · " + portion(food), feedback.enabled ? ["chatAction", data.index, food.id] : null)),
          button("Cancel",feedback.pending ? null : ["close"],"text")
        ], "sheet");
      }
      case "review": {
        const review = data.source === "chat" ? proposal : ui.review;
        const foods = review?.foods || [];
        const drinks = review?.drinks || [];
        const editing = foods.some(f => f.before);
        const pending = Boolean(selectedModal.pending);
        const reason = pending ? "Saving to Ahaarly. Health Connect sync follows if enabled." : D.reviewSaveReason(review, s.foodLog, Boolean(ui.busy), chat);
        const allergens = reviewAllergens(s, foods);
        return modal(editing ? "Review changes" : foods.length ? (drinks.length || !s.settings.nutrition ? "Review and save" : "Save to Health Connect") : "Review drinks", [
          allergens.summary && node("allergenLine", { text: allergens.summary, warning: true, spoken: allergens.summary, live: true }),
          review?.planLink && t("Planned " + review.planLink.slot + " · " + dateLabel(review.planLink.date) + " · Preview only. Nothing is logged until Save.", "bodyMedium", "muted"),
          editing && foods.map(f => f.before ? t(f.name + " · Was: " + previousDetails(f) + " → " + [portion(f), number(f.kcal) + " kcal", ...movedTo(f)].join(" · "), "label") : t("Add " + f.name, "label")),
          foods.length > 0 && t((review.healthValues ? "" : "Tap an item to edit it. ") + "Scroll across to see all nutrients.", "bodyMedium", "muted"),
          foods.length > 0 && node("review", { foods, source: data.source, message: data.message, pending, fixed: Boolean(review.healthValues) }),
          review && data.source === "chat" && foods.map((f, i) => fluidLine(review, i, data.message, pending, s)),
          drinks.filter(d => !(d.foodIndex != null && foods[d.foodIndex])).length > 0 && section(s.settings.syncDrinks ? "Drinks · Sync to Health Connect" : "Drinks · Save to Ahaarly",
            drinks.map((d, index) => d.foodIndex != null && foods[d.foodIndex] ? null : link(d.name, number(d.amount) + " mL", pending ? null : open("editDrink", { proposal: true, index, message: data.message }), "", "drink"))),
          allergens.lines,
          review?.saveFood && foodChanges(s.foods, review.saveFood),
          data.source === "chat" && !pending && equivalentButtons(s, chat.messages[data.message]?.equivalentOffers, false),
          selectedModal.error && t(selectedModal.error, "bodyMedium", "warning"),
          node("reviewSaveFooter", {reason, pending, source: data.source, message: data.message})], "sheet");
      }
      case "webBarcode": return modal("Attach barcode", [
        t("Confirm that this barcode belongs to " + data.name + ". Existing nutrition values will not change."),
        field("Barcode number", "code", draft.code ?? ""),
        button("Use sample barcode", ["sampleWebBarcode"], "text"),
        selectedModal.error && t(selectedModal.error, "bodyMedium", "warning"),
        row("", button("Confirm barcode", ["confirmWebBarcode"]), cancel())]);
      case "editItem": {
        const source = (data.proposal ? proposal?.foods[data.index] : data.review ? ui.review?.foods[data.index] : s.foodLog.find(f => f.id === data.id));
        const f = { ...(source || roti), ...draft };
        // CF-23: on a Select food card the saved food converts the amount and unit.
        const chosen = Boolean(data.proposal && D.isSelectFoodCard(chat.messages[data.message], proposal));
        const saved = chosen && s.foods.find(item => item.id === source?.myFoodId);
        const unitReason = chosen ? D.chosenUnitReason(source, saved, f.amount, f.unit) : "";
        if (source && f.scale !== false && D.isPositive(f.amount)) {
          const scaled = chosen ? D.chosenValues(source, saved, proposal.oneX?.typed, f.amount, f.unit) : D.scaleFood(source, D.amount(f.amount), f.unit);
          for (const [key] of nutrients) if (!(key in draft)) f[key] = scaled[key];
        }
        const own = chosen && source && D.chosenEditorAmount(proposal, saved, f.amount, f.unit);
        return modal("Edit item", [field("Name", "name", f.name), field("Food date", "date", f.date, "date"),
          row("split", editAmount("Quantity", f.amount), field("Unit", "unit", f.unit)),
          // CF-16: always from the amount the editor opened with, so taps never compound.
          source && D.isPositive(source.amount) && node("structured", { className: "col item-amount" }, [node("structured", { className: "row wrap" }, D.planScales.map(v => {
            // CF-24b: a Select food card's editor has the card's own chips, from the amount and unit it opened with.
            const next = Number(((chosen ? own.amount : Number(source.amount)) * v).toFixed(4));
            return chosen ? chip(D.planScaleLabel(v), ["itemAmount", v, next, own.unit], own.chip === v)
              : chip(D.planScaleLabel(v), ["itemAmount", v, next], (draft.chip === undefined ? 1 : draft.chip) === v);
          })), t(number(f.kcal) + " kcal · " + number(f.p) + " g protein", "bodyMedium", "muted")]),
          toggle("Scale nutrients with quantity", f.scale !== false, ["formToggle", "scale"]),
          row("split", field("Meal", "meal", f.meal, "select", meals), field("Time", "time", f.time, "time")),
          nutrientFields(f), draft.more && nutrientFields(f, true), unlikelySlot(f),
          button(draft.more ? "Hide extra nutrients" : "More nutrients", ["formToggle", "more"], "text"),
          node("entryEditFooter", { label: "Apply", reason: source ? unitReason || D.entryEditReason(f) : "This entry changed. Close and reopen it." })
        ], "sheet", { bin: data.proposal && source && { label: "Remove " + source.name, action: ["removeProposalItem", data.index] } });
      }
      case "sameFood": return modal("You already have " + data.saved.name, [t(D.sameFoodLine("Saved", data.saved)), t(D.sameFoodLine("New", data.food)),
        row("end", cancel(), button("Keep both", ["keepBothFoods"], "text"), button("Update saved food", ["updateSameFood"], "primary"))]);
      case "pickFood": {
        const shelf = D.foodShelf(s.foods, s.foodLog, draft.query, today), list = shelf.all;
        // CF-25: a food that needs review keeps the picker open and says why under it.
        const pick = (f, group) => [{ ...foodRow(f, ["chooseFood", f.id, group], s.settings), ...(group ? { rowId: undefined } : {}) },
          draft.incomplete === group + ":" + f.id && D.savedServingReason(f, f.amount, f.unit) && node("structured", { className: "picker-problem", live: true },
            [t(D.savedServingReason(f, f.amount, f.unit), "label", "warning")])];
        // LK-72: a bottom sheet at half height that drags to full, with search pinned at the top.
        return modal("Choose a saved food", [field("Search My Foods", "query", draft.query || "", "search"), node("filter", { key: "query" },
          [list.length ? [shelf.recent.length && [t("Recent", "titleSmall", "muted"), shelf.recent.map(f => pick(f, "recent")), t("All foods", "titleSmall", "muted")], list.map(f => pick(f, ""))] : t("No matching saved foods.")]), cancel()], "sheet picker-sheet");
      }
      case "logOptions": {
        const food = s.foodLog.find(item => item.id === data.id);
        if (!food) return null;
        const origin = logOrigin(s, food.id);
        return modal(food.name, [
          // FL-21: at most five; Retry sync sits beside the failed status on the row.
          sheetAction("Edit", open("editItem", { id: food.id }, true)),
          sheetAction("Log again", ui.busy ? null : ["logEntryAgain", food.id]),
          food.source !== "my_food" && sheetAction("Save to My Foods", ["saveEntryFood", food.id]),
          origin && sheetAction("Open in chat", ["selectChat", origin.chat, origin.index]),
          // Destructive action last, in danger colour, as in the app's entry sheet.
          sheetAction("Remove", ui.busy ? null : ["deleteLog", food.id], "delete", { danger: true })
        ], "sheet");
      }
      // FL-20: the whole meal as one; off while any of its entries is being written.
      case "mealOptions": {
        const entries = mealEntries(s, data.meal), writing = Boolean(ui.busy) || entries.some(f => ui.foodWrites?.includes(f.id));
        const detail = writing ? "Wait for Health Connect to finish." : "";
        return modal(data.meal, [
          sheetAction("Log again", writing ? null : ["logEntryAgain", entries.map(f => f.id)], "", { detail }),
          sheetAction("Move meal", writing ? null : open("moveMeal", { meal: data.meal }, true), "", { detail }),
          sheetAction("Remove meal", writing ? null : open("removeMeal", { meal: data.meal }, true), "delete", { detail, danger: true })
        ], "sheet");
      }
      case "moveMeal": {
        const entries = mealEntries(s, data.meal), to = { meal: draft.meal ?? data.meal, date: draft.date ?? s.date };
        const reason = D.mealMove.issue(entries, to.meal, to.date);
        return modal("Move " + data.meal, [
          node("structured", { className: "row wrap" }, meals.filter(meal => meal !== "Other").map(meal => chip(meal, ["setDraft", "meal", meal], to.meal === meal))),
          field("Food date", "date", to.date, "date"),
          reason && to.date !== s.date && t(reason, "label", "warning"),
          { ...button("Review", reason ? null : ["reviewMealMove", data.meal, to]), block: true, disabledReason: reason }], "sheet");
      }
      case "removeMeal": {
        const entries = mealEntries(s, data.meal);
        return modal("Remove " + data.meal + "?", [t(D.mealMove.names(entries) + " will leave your log and Health Connect."),
          row("end", cancel(), button("Remove", ui.busy ? null : ["removeMeal", data.meal], "danger"))]);
      }
      // HC-21: closing this changes nothing.
      case "healthDifference": {
        const food = s.foodLog.find(item => item.id === data.id), difference = D.healthDifference(food, s.foodLog, ui.mode);
        if (!difference) return null;
        return modal(difference.mark, difference.missing ? [
          sheetAction("Save it again", ["reviewHealthSave", food.id], "", { detail: "Writes " + food.name + " to Health Connect after a review." }),
          sheetAction("Remove from my log", ["deleteLog", food.id], "delete", { danger: true })
        ] : [
          sheetAction("Keep Ahaarly's values", ["reviewHealthSave", food.id], "", { detail: "Writes them to Health Connect again after a review." }),
          sheetAction("Use Health Connect's values", ["reviewHealthValues", food.id], "", { detail: "Changes this entry's nutrition after a review." })
        ], "sheet");
      }
      // SK-20: chat still asks before it removes an entry.
      case "removeFood": {
        const food = s.foodLog.find(item => item.id === data.id);
        return confirm("Remove this entry?", (food ? food.name + " · " + portion(food) + " · " + food.date + "\n\n" : "") +
          "This removes the entry from the food log and Health Connect.", "Remove entry", ["deleteLog", data.id], "danger");
      }
      case "addFluidAmount": {
        // DH-35a: the drink editor with the volume empty, the item linked, DH-10 validation.
        const target = data.message == null ? chat.proposal : chat.messages[data.message]?.proposal;
        const food = target?.foods[data.index];
        const check = target ? D.addProposalAmount(target, data.index, draft.amount ?? "") : { reason: "This proposal changed. Close and reopen it." };
        return modal("Add amount", [
          t(food?.name || "", "title"), field("Amount drunk in mL", "amount", draft.amount ?? "", "decimal"),
          t("The drink uses the linked food entry’s date and time.", "bodyMedium", "muted"),
          check.reason && t(check.reason, "bodyMedium", "muted"),
          actionFooter("Add", check.reason ? null : ["addFluidAmount", data.message, data.index])
        ]);
      }
      case "editDrink": {
        const source = data.proposal ? proposal?.drinks[data.index] : s.drinks.find(d => d.id === data.id);
        if (data.proposal) {
          const busy = Boolean(selectedModal.pending);
          const current = D.drinkProposalCurrent(proposal, selectedModal.snapshot, data.index);
          const original = selectedModal.original || source;
          const validation = D.drinkProposalValidation(original, draft);
          const reason = busy ? (selectedModal.pending === "remove" ? "Removing drink…" : "Applying changes…")
            : !current ? "This proposal changed. Close and reopen it." : validation.reason;
          const input = (label, key, inputType) => ({
            ...field(label, key, draft[key] ?? original?.[key] ?? "", inputType),
            disabled: busy, invalid: validation.field === key
          });
          return modal("Edit " + (original?.name || "drink"), [
            input("Amount drunk in mL", "amount", "decimal"),
            original?.foodEntryId ? t("The drink uses the linked food entry’s date and time.", "bodyMedium", "muted") : [
              input("Food day", "date", "date"), input("Time", "time", "time")
            ],
            selectedModal.error && t(selectedModal.error, "bodyMedium", "warning"),
            // CF-20: a Select food card is saved from the card, so there is no review to point to.
            !D.isSelectFoodCard(chat.messages[data.message], proposal) && t("Changes update the proposal only. Review and save to log it.", "bodyMedium", "muted"),
            node("drinkProposalFooter", {reason, field:validation.field, busy, label:busy && selectedModal.pending === "apply" ? "Applying changes…" : "Apply"})
          ], "sheet", { bin: { label: "Remove " + (original?.name || "drink"), action: !busy && current ? ["applyDrinkProposal", "remove"] : null } });
        }
        const glass=D.glassSize(s.settings),glassLabel=glass+" mL";
        const newDate = draft.date ?? data.date ?? s.date;
        const f = { name: "Water", amount: glass, date: data.date || s.date, time: D.newDrinkTime(newDate, data.opened || D.today, data.now), ...source, ...draft };
        const type = draft.type || (["Water", "Coffee or tea"].includes(f.name) ? f.name : "Other nonalcoholic drink");
        const amount = draft.amountMode || (Number(f.amount) === glass ? glassLabel : "Custom amount");
        return modal(source ? "Edit drink" : "Add drink", [
          row("", ["Water", "Coffee or tea", "Other nonalcoholic drink"].map(label => chip(label, ["form", "type", label], type === label))),
          type === "Other nonalcoholic drink" && field("Drink name", "name", f.name),
          row("", [glassLabel, "My bottle", "Custom amount"].map(label => chip(label, ["drinkAmount", label], amount === label))),
          amount === "My bottle" && [field("Bottle capacity in mL", "bottle", draft.bottle ?? s.bottleCapacity ?? "", "decimal"),
            row("", ["Full bottle", "Half bottle"].map(label => chip(label, ["form", "bottleSize", label], (draft.bottleSize || "Full bottle") === label)))],
          amount !== "My bottle" && editAmount("Amount drunk in mL", f.amount), unlikelyLine(D.unlikelyDrink(f.amount)),
          // SK-68: from chat, a drink of a food takes a volume only; its time follows the food.
          !(data.was && source?.foodEntryId) && [field("Food day", "date", f.date, "date"), field("Time", "time", f.time, "time")],
          data.was && t("Was: " + data.was, "bodyMedium", "muted"),
          selectedModal.error && t(selectedModal.error, "bodyMedium", "warning"),
          node("drinkProposalFooter", {...drinkEditorFooter(f, draft, s.bottleCapacity), label:"Save", action:["saveDrink"]})
        ], "sheet");
      }
      case "removeChatDrink": return confirm("Remove this drink?", data.item + ". This removes the drink from the drink log and Health Connect.", "Remove drink", ["deleteDrink", data.id], "danger");
      case "deleteDrink": return confirm("Delete drink?", "This removes the drink from the drink log and Health Connect.", "Delete", ["deleteDrink", data.id], "danger");
      case "syncDrinks": return modal("Sync existing drinks", [s.drinks.filter(d => !d.synced).map(d => t("Write " + d.name + " · " + d.amount + " mL · " + d.date)),
        s.drinks.every(d => d.synced) && t("All eligible drinks are already synced."), actionFooter("Sync", s.drinks.some(d => !d.synced) ? ["syncDrinks"] : null)], "sheet");
      case "barcode": {
        if (ui.busy?.operation === "barcode") return modal("Looking up barcode…", [statusLine("Checking the catalog", "running"), cancel()]);
        const missing = "Not in Ahaarly yet.";
        const blocked = requiresUpdate(s, ui);
        const manual = button("Enter manually", ["barcodeFallback", false], "text");
        const update = blocked && requiredUpdate("Update Ahaarly to use the online barcode catalog.");
        if (data.linked) return modal("Re-check catalog", [
          update,
          t("Barcode " + data.code, "bodyMedium", "muted"), !blocked && t(data.problem || missing, "bodyMedium", "warning"),
          data.unavailable && manual,
          row("end", cancel(), !blocked && !data.missing && button("Retry", ["lookup"]))
        ]);
        if (data.changeId) return modal("Change barcode", [
          field("Barcode number", "code", draft.code ?? data.code ?? "", "numeric"),
          button("Scan barcode", ["barcodeRescan"], "text"),
          data.problem && t(data.problem, "bodyMedium", "warning"),
          node("drinkProposalFooter", {...barcodeEntryFooter(draft.code ?? data.code), label: "Confirm barcode", action: ["lookup"]})
        ]);
        return modal("Type or scan a barcode", [
          update,
          field("Barcode number", "code", draft.code ?? data.code ?? "", "numeric"),
          data.missing ? [t(missing, "bodyMedium", "warning"), button("Photograph the label", ["barcodeFallback", true], "text"),
            !data.seed && button("Search the web (sample)", open("webSearchFixture", data), "text"), manual] : button("Scan barcode", ["barcodeRescan"], "text"),
          data.problem && t(data.problem, "bodyMedium", "warning"),
          !data.missing && (data.unavailable || blocked && D.canonicalBarcode(draft.code ?? data.code)) &&
            [button("Photograph the label", ["barcodeFallback", true], "text"), manual],
          data.missing ? row("end", cancel()) : node("drinkProposalFooter", {...barcodeEntryFooter(draft.code ?? data.code),
            label: blocked ? "Look up saved food" : data.problem ? "Retry" : "Look up", action:["lookup"]})
        ]);
      }
      case "labelInsights": {
        if(s.settings.showLabelInsights===false||!data.result)return null;
        const result=data.result;
        if(result.ruleset==="LI-2026-2"){
          const explanation=l=>col(insightPill(l.label,l.kind),t(insightNumber(l.per100)+" "+l.unit+" per 100 "+result.basis),
            t(l.rule==="portion"?"Printed serving: "+insightNumber(l.serving)+" "+result.basis+" · "+insightNumber(l.value)+" "+l.unit+"; limit "+insightNumber(l.limit)+" "+l.unit:"Limit: "+insightNumber(l.limit)+" "+l.unit+" per 100 "+result.basis),
            l.id==="low_saturated_fat"&&t("Also meets the limit of 10% of energy from saturated fat."),
            l.energyPercent!=null&&t(l.energyPercent+"% of calories"),t(l.source,"label","muted"));
          const group=(kind,title)=>result.labels.some(l=>l.kind===kind)?col(t(title,"titleSmall"),result.labels.filter(l=>l.kind===kind).map(explanation)):null;
          const unknown=result.checks.some(c=>c.reason==="classification_or_basis");
          return modal(data.name,[insightPill("Experimental","neutral"),group("warning","Nutrients of concern"),group("positive","Nutritional strengths"),
            unknown&&t("Not checked: product classification or nutrition basis is not verified.","bodyMedium","muted"),
            result.checks.filter(c=>c.outcome==="not_checked"&&c.reason!=="classification_or_basis").map(c=>t("Not checked: "+(I.definitionV2.rules.find(r=>r.id===c.id)?.label||c.id)+" — missing or inconsistent "+(I.name[c.reason]||c.reason)+".","bodyMedium","muted")),
            result.checks.filter(c=>c.outcome==="not_applicable").map(c=>t("Not applicable: "+(I.definitionV2.rules.find(r=>r.id===c.id)?.label||c.id)+".","bodyMedium","muted")),
            result.suppressed.filter(l=>l.id.startsWith("low_")).map(l=>t(l.label+" meets the per-100 limit but is not shown because a serving warning takes precedence.","bodyMedium","muted")),
            t("Dietary information: not evaluated in this ruleset.","bodyMedium","muted"),
            t("Ruleset: "+result.ruleset,"label","muted"),button("How these are worked out",open("labelMethodology",{ruleset:result.ruleset}),"text"),
            t(insightNote,"bodyMedium","muted"),button("Terms of Service",open("terms"),"text")],"sheet");
        }
        return modal(data.name,[insightPill("Experimental","neutral"),
          result.labels.map(l=>col(insightPill(l.label,l.kind),t(insightNumber(l.per100)+" "+l.unit+" per 100 "+result.basis),
            t(l.rule==="portion" ? "A "+insightNumber(l.serving)+" "+result.basis+" serving has "+insightNumber(l.value)+" "+l.unit+". Limit: "+insightNumber(l.limit)+" "+l.unit+" per serving." : "Limit: "+insightNumber(l.limit)+" "+l.unit+" per 100 "+result.basis),
            l.energyPercent!=null&&t(l.energyPercent+"% of calories"),t(l.source,"label","muted"))),
          result.notChecked.map(k=>t("Not checked: "+(I.name[k]||k)+" is not on record.","bodyMedium","muted")),
          result.inconsistent.length>0&&t("Not checked: the pack’s figures don’t add up for "+result.inconsistent.map(k=>I.name[k]||k).join(", ")+".","bodyMedium","warning"),
          button("How these are worked out",open("labelMethodology"),"text"),t(insightNote,"bodyMedium","muted"),button("Terms of Service",open("terms"),"text")],"sheet");
      }
      case "labelMethodology": {
        if(s.settings.showLabelInsights===false)return null;
        if(data.ruleset==="LI-2026-2")return modal("How these are worked out",[insightPill("Experimental","neutral"),t("Food and drink use verified classification. Missing values are not zero. Protein uses a fixed 54 g adult reference."),I.definitionV2.rules.map(r=>col(t(r.label,"titleSmall"),t("Per 100 g: "+({gt:">",gte:"≥",lte:"≤"}[r.comparison])+" "+r.food+" "+(r.id==="high_salt"?"mg sodium":r.unit)+" · Per 100 mL: "+({gt:">",gte:"≥",lte:"≤"}[r.comparison])+" "+r.drink+" "+(r.id==="high_salt"?"mg sodium":r.unit)),r.energyMaxPercent!=null&&t("Also ≤ "+r.energyMaxPercent+"% of energy"),t(r.source,"label","muted"))),t("Ruleset: LI-2026-2","label","muted"),t(insightNote,"bodyMedium","muted"),button("Terms of Service",open("terms"),"text"),button("Back to labels",["close"],"text")],"sheet");
        return modal("How these are worked out",[insightPill("Experimental","neutral"),
          t("Warnings use strict limits; positive labels and trans fat use inclusive limits. A printed serving over 100 g or 150 mL can also trigger a warning."),
          I.definition.rules.map(r=>col(t(r.label,"titleSmall"),t("Per 100 g: "+(r.inclusive?"≥":">")+" "+r.food+" "+r.unit+" · Per 100 mL: "+(r.inclusive?"≥":">")+" "+r.drink+" "+r.unit),
            r.foodPortion!=null&&t("Large serving: > "+r.foodPortion+" "+r.unit+" (food) · > "+r.drinkPortion+" "+r.unit+" (drink)","bodyMedium","muted"),t(r.source,"label","muted"))),
          t("Salt is calculated from sodium. Missing figures are not inferred."),t("Ruleset: "+I.definition.ruleset,"label","muted"),t(insightNote,"bodyMedium","muted"),button("Terms of Service",open("terms"),"text"),button("Back to labels",["close"],"text")],"sheet");
      }
      case "webSearchFixture": return confirm("Search the web?",
        "In the app, this uses your own AI key and sends only the barcode and product research instructions. This preview uses invented product data and makes no search.",
        "Show sample result", ["webSearchFixture"]);
      case "webProductReview": {
        const feedback = webProductFeedback(s.settings.shareCatalogProducts !== false, Boolean(data.food?.webResult), selectedModal.pending, selectedModal.error, Boolean(ui.busy));
        return modal("Confirm web product", [
          t("Check the source page shows the exact barcode, pack and nutrition values. Web results may be outdated or wrong."),
          t(data.food?.name || "Product", "title"),
          t("Sample citation: " + (data.food?.sourceUrl || "Unavailable"), "label", "muted"),
          feedback.canShare ? t("Save and share sends the product details and source URL for review, never photos or your log.")
            : t(feedback.unavailable, "bodyMedium", "muted"),
          feedback.detail && node("status", {text:feedback.detail,state:feedback.pending ? "running" : "failed",live:true}),
          row("end", button("Back to review", feedback.enabled ? ["close"] : null, "text"),
            button("Save locally", feedback.enabled ? ["saveWebProduct",false] : null, "text"),
            feedback.canShare && button("Save and share", feedback.enabled ? ["saveWebProduct",true] : null))
        ]);
      }
      case "barcodeActions": return modal("Barcode", [
        sheetAction("Look up barcode", open("scanner", { origin: "foods" }, true), "packaged-food"),
        s.canSeedCatalog !== false && sheetAction("Add to catalog", s.foodSession ? null
          : open("scanner", { origin: "foods", seed: true }, true), "add")
      ], "sheet");
      // CF-15: the four meals, in the order of a day.
      case "cardMeal": return modal("Meal for all items", ["Breakfast", "Lunch", "Snack", "Dinner"].map(meal =>
        sheetAction(meal, ["setCardMeal", meal], mealIcon(meal))), "sheet");
      case "barcodeOptions": {
        const food = s.foods.find(f => f.id === data.id);
        if (!food?.code) return null;
        return modal("Barcode " + food.code, [
          sheetAction("Re-check catalog", ui.busy ? null : ["recheckBarcode", food.id]),
          sheetAction("Change barcode", open("scanner", { origin: "foods", changeId: food.id }, true)),
          sheetAction("Remove barcode", ["removeFoodBarcode", food.id], "delete", { danger: true })
        ], "sheet");
      }
      case "scanner": return modal("Scan barcode", [
        node("viewfinder"), button("Scan sample barcode", ["scanSample"], "primary", true),
        row("capture-actions", button("Type barcode number", open("barcode", data, true), "text"),
          button("Scan unknown barcode", ["scanUnknown"], "text"))
      ], "capture-sheet");
      case "packaged": {
        const f = data.food || product;
        const source = data.saved ? "This barcode is already in My Foods." : f.catalog ? "Ahaarly catalog · Version 1" : f.webResult ? "Web result · Check the source and all values before saving." : "";
        const reason = D.packagedReviewReason(f, draft.amount ?? packagedAmount(f),
          draft.date ?? data.date ?? D.chatFoodDay(chat), draft.time ?? "");
        return modal("Log packaged food", [
          node("foodHeading", { label: f.name }), f.brand && t(f.brand,"bodyMedium","muted"), allergenLines(allergenReport(s, f, true), f.name), insightAccess(s.settings,f,captureOrigin(f,{saved:data.saved})), source && t(source, "label", "muted"), t("Nutrition per " + portion(f)), t(macros(f), "label", "muted"),
          editAmount("Amount eaten (" + f.unit + ")", draft.amount ?? packagedAmount(f)),
          field("Food date", "date", draft.date ?? data.date ?? D.chatFoodDay(chat), "date"),
          field("Time, optional", "time", draft.time ?? "", "time"),
          field("Meal", "meal", draft.meal ?? "Other", "select", meals),
          !data.saved && toggle("Save to My Foods", draft.add??D.packagedSaveDefault(s.settings), ["formToggle", "add"]),
          node("packagedReviewFooter", { reason })
        ], "sheet");
      }
      case "foodSaveRecovery": {
        const recovery = s.foodSaveRecovery;
        if (!recovery) return null;
        return confirm("Check reviewed save?", recovery.food.name + " · " + portion(recovery.food) +
          ". Retry uses the original record. No catalog submission is repeated.",
          "Check and retry", ["retryFoodSaveRecovery"]);
      }
      case "discardFoodSaveRecovery": return confirm("Discard interrupted review?",
        "This clears the pending review, not any saved food.", "Discard review", ["discardFoodSaveRecovery"], "danger");
      case "foodEditor": {
        const source = data.food || (data.draft ? ui.draft : data.id ? s.foods.find(f => f.id === data.id) : s.foodLog.find(f => f.id === data.fromLog));
        const f = { name: "", amount: 1, unit: "serving", ...source, ...draft };
        const identityKeys=["name","brand","size","code","amount","unit","equivalent","equivalentUnit","source","sourceUrl","kcal","p","c","f","fiber","sugar","saturated_fat","sodium","trans_fat"];
        if(source&&identityKeys.some(key=>String(source[key]??"")!==String(f[key]??""))){delete f.nutritionClassificationEvidence;delete f.printedServing;}
        const save = node("foodEditorSave", { reason: D.foodEditorBlockReason(f, data.equivalentFor)
          || (data.capture && D.captureGaps(f).length ? "Complete the " + D.captureGaps(f).join(", ") + " before saving." : "") });
        if (selectedModal.pending) return modal("Save to My Foods", [
          t(f.name,"title"), node("status",{text:catalogConfirmationFeedback(s.settings,false,selectedModal.pending,"").detail,state:"running",live:true})
        ],"sheet");
        if (data.equivalentFor) return modal("Edit saved food", [
          t(f.name, "title"), t("Reference portion: " + portion(f), "label", "muted"),
          row("split", field("Equivalent", "equivalent", f.equivalent, "decimal"), field("Equivalent unit (g or mL)", "equivalentUnit", f.equivalentUnit)),
          save
        ], "sheet");
        return modal(data.manual ? "Add food manually" : data.compare ? "Update saved food" : data.id ? "Edit saved food" : data.barcode && data.origin === "day" ? "Packaged food details" : "Save to My Foods", [
          f.code && t("Barcode " + f.code, "label", "muted"),
          source?.webResult && t("Web result · Verify source: " + source.sourceUrl, "label", "muted"),
          data.catalog && t("Ahaarly catalog · Version 1", "label", "muted"),
          insightAccess(s.settings,f,captureOrigin(f,{catalog:data.catalog,saved:!!data.id}),false,true),
          data.origin !== "day" && !data.capture && foodChanges(s.foods, data.fromLog ? { ...f, id: undefined } : f),
          data.draft && ui.sourceFood && (logPortionComparison(ui.sourceFood, f) || node("logPortionComparison")),
          data.origin !== "day" && !data.capture && button("Scan barcode", open("scanner", { origin: "foods", savedId: data.id || f.id, recheck: Boolean(data.id || f.id) }), "text"),
          data.barcode && button("Estimate from label photo with AI", ["barcodeFallback", true], "text"),
          allergenNotes(allergenReport(s, f), f.name),
          // PK-10: the gaps of a chat-read label come first.
          data.capture && D.captureGaps(source).length > 0 && t("Missing details: " + D.captureGaps(source).join(", "), "title"),
          data.capture && D.captureGaps(source).map(gap => { const identity = {name:["Food name","name"], brand:["Brand","brand"], "pack size":["Product size","size"]}[gap];
            return identity && field(identity[0], identity[1], f[identity[1]]); }),
          // PK-10: a missing barcode can be added; it is never needed to save.
          data.capture && !source.code && (draft.scanCode
            ? [field("Barcode number", "code", f.code || ""), button("Use sample barcode", ["sampleGapBarcode"], "text")]
            : button("Scan barcode (optional)", ["formToggle", "scanCode"], "text")),
          [["Food name","name"],["Brand","brand"],["Product size","size"]].filter(([, key]) => !data.capture || String(source?.[key] ?? "").trim())
            .map(([label, key]) => field(label, key, f[key])),
          field("Aliases, separated by commas", "aliases", f.aliases), row("split", editAmount("Portion", f.amount), field("Unit", "unit", f.unit)),
          row("split", field("Equivalent", "equivalent", f.equivalent, "decimal"), field("Equivalent unit (g or mL)", "equivalentUnit", f.equivalentUnit)),
          // MF-19: Not set shows as Off; the switch needs a volume portion to have any effect.
          toggle("Count in hydration when logged", f.countsInHydration === true, ["setFluidAttr", f.countsInHydration !== true],
            /^(ml|l)$/i.test(f.unit || "") || (Number(f.equivalent) > 0 && /^ml$/i.test(f.equivalentUnit || "")) ? "" : "Needs a portion in mL or L, or a volume equivalent"),
          // SK-27: a serving or piece without a weight or volume cannot convert g or mL amounts later.
          !/^(g|kg|ml|l)$/i.test(f.unit || "") && !(Number(f.equivalent) > 0) && t("Add a weight or volume so other amounts can be logged.", "label", "muted"),
          field("Ingredients", "ingredients", f.ingredients || "", "textarea"),
          section("Nutrition per reference portion", nutrientFields(f), draft.more && nutrientFields(f, true), unlikelySlot(f)),
          button(draft.more ? "Show fewer fields" : "More nutrients", ["formToggle", "more"], "text"),
          selectedModal.error && node("status",{text:selectedModal.error,state:"failed",live:true}), save
        ], "sheet");
      }
      case "shareCatalogProduct": {
        const feedback = catalogConfirmationFeedback(s.settings,Boolean(data.seed),selectedModal.pending,selectedModal.error,Boolean(ui.busy));
        const action = choice => feedback.enabled ? ["saveCatalogProduct",choice] : null;
        return modal(data.seed ? "Submit this product for review?" : "Share new products with Ahaarly?", [
          t("Share if the product details and nutrition values match the photographed label.", "bodyMedium"),
          !feedback.canShare && t("Sharing is turned off in Settings.", "bodyMedium","muted"),
          feedback.detail && node("status",{text:feedback.detail,state:feedback.pending ? "running" : "failed",live:true}),
          row("end", button("Back to review",feedback.enabled ? ["close"] : null,"text"),
            !data.seed && button("Save to My Foods only",action(feedback.localChoice),"text"),
            feedback.canShare && button(data.seed ? "Submit draft" : "Save and share",action(data.seed ? "seed" : "share")))
        ]);
      }
      case "seedAlreadyListed": return modal("Already in the catalog", [
        t(data.product, "bodyMedium"),
        row("end", button("Done", ["close"], "text"), button("Scan next", open("scanner", { origin: "foods", seed: true }, true)))
      ]);
      case "deleteSaved": {
        const feedback = removalFeedback(selectedModal,Boolean(ui.busy));
        const label = data.label || s.foods.find(food=>food.id===data.id)?.name || "Saved food";
        return modal("Delete saved food?", [
          t(label + ". Past food log entries keep their saved values."),
          feedback.detail && node("status",{text:feedback.detail,state:feedback.pending ? "running" : selectedModal.error ? "failed" : "waiting",live:true}),
          row("end", button("Cancel",feedback.enabled ? ["close"] : null,"text"),
            button(feedback.label,feedback.enabled && data.id != null ? ["deleteSaved",data.id] : null,"danger"))
        ]);
      }
      case "finishExistingFood": return modal("You have an unfinished food draft", [
        button("Resume draft", ["resumeFoodChat"], "text"), cancel()
      ]);
      case "planOptions": return modal("Plan options",[
        s.mealPlan?.undo && sheetAction("Undo last change",["planUndo"],"undo"),
        sheetAction("Clear plan",open("clearPlan",{},true),"delete",{danger:true})],"sheet");
      case "planItem": {
        // MP-76: portion text, an amount and Remove item; no Claude call.
        const item = s.mealPlan?.slots?.[data.slot]?.items?.[data.index];
        if (!item) return modal("Edit item", [t("This item is no longer in the plan."), row("end", button("Close", ["close"], "text"))]);
        const scale = draft.amount ?? 1;
        return modal("Edit " + item.name, [
          node("field", { label: "Portion", key: "portion", value: draft.portion ?? item.portion, input: "text", outlined: true }),
          t("Amount", "label", "muted"),
          node("structured", { className: "row wrap" }, D.planScales.map(v => chip(D.planScaleLabel(v), ["form", "amount", v], v === scale))),
          t(number(item.kcal * scale) + " kcal · " + number(item.p * scale) + " g protein", "bodyMedium"),
          row("end", button("Cancel", ["close"], "text"),
            button("Save", ["planItemSave", data.slot, data.index], "primary"))],
          "sheet", { bin: { label: "Remove " + item.name, action: ["planItemRemove", data.slot, data.index] } });
      }
      case "clearPlan": return modal("Clear your meal plan?", [t("This empties every meal in the plan. Food you already logged stays. It can't be undone."),
        row("end", button("Keep plan", ["close"], "text"), button("Clear plan", ["planClear"], "danger"))]);
      case "discardFailedReply": return modal("Delete this message and its photos?", [
        row("end", button("Keep", ["close"], "text"), button("Delete", ["discardReply", data.index, data.editor], "danger"))]);
      // LK-91: the Unfinished food card asks before it discards.
      case "discardFoodSession": return modal("Discard this draft?", [t("This clears the temporary conversation and its photos."),
        row("end", button("Keep", ["close"], "text"), button("Discard", ["discardFoodSession"], "danger"))]);
      case "discardDraft": return modal("Discard this draft?", [t("This clears the temporary conversation and its photos."),
        row("end", button("Keep editing", ["close"], "text"), button("Discard", ui.busy ? null : ["leaveFoodChat"], "danger"))]);
      // Same as the app: a share kind asks for consent before the Health Connect permission.
      case "shareConsent": return confirm("Share " + healthSwitches[data.key][0].toLowerCase() + " with Claude?", "Ahaarly will read this data from Health Connect and send daily summaries to Anthropic (Claude) when a chat question needs them. The summaries are saved with that chat and can be included in its backups. You can turn off sharing in Health Connect settings in Ahaarly.",
        "Allow sharing", open("permission", { key: data.key }, true));
      case "permission": return modal("Health Connect", [t(healthLabels[data.key] || "Allow access", "title"), t("Allow Ahaarly to use this data in Health Connect?", "bodyMedium", "muted"),
        row("end", button("Don't allow", ["denyPermission"], "text"), button("Allow", ["allowPermission", data.key]))]);
      case "usageOptions": return modal("Usage options",[sheetAction("Clear usage log",open("clearUsage",{},true),"delete",{danger:true})],"sheet");
      case "fixtureRecovery": return confirm("Cancel request?", "Withdraw the simulated deletion request and verify account access? No real account is changed.", "Cancel request", ["confirmRecoveryFixture"]);
      case "accountDeletion": {
        const feedback = accountDeletionFeedback(s,selectedModal,Boolean(ui.busy));
        return modal("Request account deletion?", [
          t("Ahaarly will suspend access while an operator reviews your request. Your phone and Drive data remain under your control. This preview never submits a real request."),
          feedback.detail && node("status",{text:feedback.detail,state:selectedModal.pending ? "running" : selectedModal.error ? "failed" : "waiting",live:true}),
          row("end",button("Cancel",feedback.dismissible ? ["close"] : null,"text"),
            button(feedback.label,feedback.enabled ? ["demoAccountDeletion"] : null,"danger"))
        ]);
      }
      // GA-13: a failure keeps this phone signed in and offers Retry; it never claims what did not happen.
      case "signOutEverywhere": return modal("Sign out on all phones?", [
        t("Every phone signed in to " + demo.email + " is signed out, including this one. A phone that is offline is signed out when it next goes online. Food logs stay on each phone."),
        selectedModal.pending && node("status", { text: "Signing out…", state: "running", live: true }),
        selectedModal.error && t(selectedModal.error, "bodyMedium", "warning"),
        row("end", button("Cancel", selectedModal.pending ? null : ["close"], "text"),
          button(selectedModal.error ? "Retry" : "Sign out everywhere", selectedModal.pending ? null : ["signOutEverywhere"], "danger"))]);
      case "signOut": return confirm("Sign out of Ahaarly?", "Your food log, chats, and saved foods stay on this phone. Sign in with Google again anytime to continue.", "Sign out", ["signOut"], "danger");
      case "driveAuth": return confirm("Connect Google Drive", "Allow Ahaarly to store its backups in Google Drive for " + demo.email + "?", ui.busy?.operation === "drive" ? "Connecting…" : "Allow", ui.busy ? null : ["connectDrive"]);
      case "driveAccount":
      case "deleteDrive": {
        const deleting = id === "deleteDrive";
        const feedback = driveActionFeedback(s, selectedModal, Boolean(ui.busy));
        return modal(deleting ? "Delete backups from Drive?" : "Disconnect Google Drive?", [
          t(deleting ? "Permanently delete Ahaarly’s backup copies for " + data.account + "? This cannot be undone. Local data stays on this device."
            : "Automatic backups stop for " + data.account + ". Backups already in Drive stay there until you delete them."),
          feedback.detail && node("status",{text:feedback.detail,state:selectedModal.pending ? "running" : selectedModal.error ? "failed" : "waiting",live:true}),
          row("end",button("Cancel",feedback.dismissible ? ["close"] : null,"text"),
            button(feedback.label,feedback.enabled ? [deleting ? "deleteDrive" : "disconnectDrive"] : null,"danger"))
        ]);
      }
      case "driveMore": return modal("Google Drive", [
        sheetAction("Disconnect Google Drive", open("driveAccount", {}, true), "", { detail: "Keep existing backup copies", danger: true }),
        sheetAction("Delete backups from Drive", open("deleteDrive", {}, true), "", { detail: "Remove Ahaarly's copies from your Drive", danger: true })], "sheet");
      case "backupFile": return modal("Backup file", [
        t("Chats, saved foods, entries and profile in one JSON file.", "bodyMedium", "muted"),
        button("Export backup", ["exportBackup"], "primary", true), button("Import backup", open("importBackup", {}, true), "secondary", true),
        button("Food log as a spreadsheet", open("spreadsheet", {}, true), "secondary", true)], "sheet");
      case "spreadsheet": return modal("Food log as a spreadsheet", [
        t("For reading. Not a backup.", "bodyMedium", "muted"),
        D.spreadsheetRanges.map(range => sheetAction(range, ["exportFoodLog", range]))], "sheet");
      case "importBackup": return modal("Import backup", [field("Backup file", "backupFile", "", "file"), button("Use sample backup", ["sampleBackup"]), cancel()]);
      case "driveList": {
        const reason = restoreBlockReason(ui);
        return modal("Restore from Drive", [
          reason && t(reason, "bodyMedium", "muted"),
          ui.mode === "offline" ? t("Couldn't read backups from Drive. Try again.") : s.driveFiles.length
            ? s.driveFiles.map(f => ({...link(f.label, f.size, reason ? null : ["prepareRestore", f.id]), disabledReason: reason}))
            : t("No Ahaarly backups found for this Google account."), cancel()
        ]);
      }
      case "restore": {
        const reason = restoreBlockReason(ui);
        const copy = ui.restore;
        const damaged = ui.mode === "database-damaged";
        const count = (size, unit) => number(size) + " " + unit + (size === 1 ? "" : "s");
        const entries = copy.foodLog.concat(copy.drinks);
        const days = new Set(entries.map(row => row.date).concat(copy.chats.flatMap(chat => chat.messages.map(message => message.date).filter(Boolean))));
        const missing = ["foodLog", "drinks"].reduce((total, key) => {
          const ids = new Set(copy[key].map(entry => entry.id));
          return total + s[key].filter(entry => !ids.has(entry.id)).length;
        }, 0);
        const undoing = ui.restoreUndoing, keepable = hasDataToKeep(s);
        return modal(damaged ? "Restore this backup?" : undoing ? "Undo last restore?" : "Replace local data?", [
          t(number(entries.length) + (entries.length === 1 ? " entry" : " entries") + " across " +
            [count(days.size, "day"), count(copy.foods.length, "saved food"), count(copy.chats.length, "chat")].join(", ") + "."),
          t(damaged ? "The data that can't be opened is kept on this phone for 30 days, then deleted."
            : [undoing ? "This replaces the data currently on this device with your data from before the restore on " + restoreTime(undoing) + ". Photos don't come back."
              : "This replaces the data currently on this device with the contents of the backup.",
              !keepable ? "" : ui.restoreNoUndo ? "It can't be undone." : "You can undo it for 7 days in Settings > Backup, without photos."].filter(Boolean).join(" ")),
          ui.restoreNoUndo && t("Couldn't keep a copy of your current data, so there will be no undo. Free some space, or go on without it.", "bodyMedium", "warning"),
          !damaged && t(missing === 1 ? "1 local entry is missing from this backup and will be removed from your Ahaarly log."
            : missing ? number(missing) + " local entries are missing from this backup and will be removed from your Ahaarly log."
              : "All current log entries are included in this backup.", "bodyMedium", missing ? "warning" : "muted"),
          t("Records already saved to Health Connect stay there."),
          !damaged && keepable
            && button("Export current data first", ui.busy ? null : ["exportBeforeRestore"], "text"),
          ui.exportNote && t(ui.exportNote, "bodyMedium", "muted"),
          reason && t(reason, "bodyMedium", "muted"),
          row("end", cancel(), {...button(damaged ? "Restore" : ui.restoreNoUndo ? "Go on without undo" : undoing ? "Undo restore" : "Replace and restore", reason ? null : ["restore"], "danger"), disabledReason: reason})
        ]);
      }
      case "removeHealthRecord": {
        const attempt=selectedModal.attempt;
        const feedback=orphanRecoveryFeedback(s,attempt,Boolean(ui.busy));
        const record=attempt?.snapshot;
        return modal("Remove from Health Connect?", [
          t(record ? record.name + " · " + dateLabel(record.date) + " · " + record.time + " · " + number(record.kcal) + " kcal" : "Review the record again."),
          t("This removes only the reviewed record saved by Ahaarly."),
          feedback.detail && node("status",{text:feedback.detail,state:attempt?.pending ? "running" : "failed",live:true}),
          row("end",button("Cancel",feedback.dismissible ? ["close"] : null,"text"),
            button(feedback.label,feedback.enabled ? ["removeHealthRecord",data.id] : null,"danger"))
        ]);
      }
      case "clearUsage": {
        const feedback = removalFeedback(selectedModal,Boolean(ui.busy));
        return modal("Clear usage log?", [
          t("This clears the usage history on this phone. Your credits and food logs stay as they are. It can't be undone."),
          feedback.detail && node("status",{text:feedback.detail,state:feedback.pending ? "running" : selectedModal.error ? "failed" : "waiting",live:true}),
          row("end",button("Cancel",feedback.enabled ? ["close"] : null,"text"),
            button(feedback.label,feedback.enabled ? ["clearUsage"] : null,"danger"))
        ]);
      }
      case "source": return modal("Source code and licence", [t("Ahaarly · Open source Android app"), t("github.com/piyushdoorwar/ahaarly", "bodyMedium", "muted"), button("Close", ["close"])]);
      case "terms": return modal("Terms of Service", [t("18 or older. Nutrition estimates and experimental label insights are general information, not medical advice."),
        // BL-12: How credits work opens the Terms at clause 15.
        officialLink("Read full Terms of Service","https://ahaarly.com/terms/" + (data?.anchor === "price" ? "#price" : "")), button("Close", ["close"])]);
      // BL-25: a simulated Google Play purchase sheet. Pay buys, Pay later leaves the payment pending, Close cancels.
      case "playSheet": return modal("Google Play", [t("Google Play sheet (preview)", "label", "muted"),
        card(t(data.title, "title"), t(data.validity, "bodyMedium", "muted"), t(data.price, "bodyLarge")),
        row("end", button("Close", ["billingSheet", "close"], "text"), button("Pay later", ["billingSheet", "later"], "secondary"),
          button("Pay", ["billingSheet", "pay"]))], "alert", { noOutside: true });
      case "privacyPolicy": return modal("Privacy policy", [t("Ahaarly uses Google sign-in to verify your identity. Chats, photos and logged entries stay on the device. Optional connections let you sync approved nutrition and hydration or keep backups in your own Drive."), button("Close", ["close"])]);
      default: return null;
    }
  }

  // LK-20/24: derive the retry receipt from the actual target records, not request completion.
  function foodLogRetryResult(targets, rows, pending) {
    const results = targets.map(target => target.removal
      ? !pending.some(row => row.id === target.id) && !rows.some(row => row.id === target.id)
      : rows.some(row => row.id === target.id && row.synced));
    const remaining = results.filter(done => !done).length;
    return { remaining, message: !targets.length ? "Nothing to retry."
      : remaining === 0 ? "Health Connect updated."
      : remaining + (remaining === 1 ? " entry still needs attention." : " entries still need attention.") };
  }
  // RSI-05 synthetic preview: compare the reviewed snapshot by its stable ID, never by name.
  function reviewedFoodSaveState(review, current) {
    const same = (a,b) => a != null && b != null && JSON.stringify(a) === JSON.stringify(b);
    if (same(current, review.food)) return "saved";
    if (review.original == null ? current == null : same(current, review.original)) return "ready";
    return "conflict";
  }
  // LK-31: the switch shows the last saved value. While a save runs it is locked with a
  // pending line; a failed save keeps the saved value and says so beside the switch.
  // LK-31: the Health Connect switches; label, then the lower-case name used in "Couldn't save ...".
  const healthSwitches = {
    otherNutrition: ["Nutrition from other apps", "nutrition from other apps"], otherDrinks: ["Drinks from other apps", "drinks from other apps"],
    steps: ["Steps", "dashboard steps"], syncDrinks: ["Sync logged drinks", "drink sync"],
    weight: ["Weight", "weight sharing"], height: ["Height", "height sharing"],
    shareSteps: ["Steps", "steps sharing"], activeCalories: ["Active calories burned", "active calories sharing"],
  };
  const healthSwitchError = key => "Couldn't save " + healthSwitches[key][1] + ". Try again.";
  // The switch shows the saved value, locks every switch while one saves, and keeps the value on failure.
  function healthSwitch(key, sx, ui) {
    const saving = ui.busy?.operation === "healthSwitch" && ui.busy.scope?.key === key;
    const error = ui.healthSwitchErrors?.[key] || "";
    return node("switch", { label: healthSwitches[key][0], checked: !!sx[key], action: ui.busy ? null : ["toggle", key],
      pending: saving, detail: saving ? "Saving\u2026" : error, warning: !saving && Boolean(error) });
  }
  // LK-31 / ST-21: Settings switches show the saved value. A sharing opt-out that saved but whose
  // cleanup failed stays off and locked until Retry finishes the cleanup.
  const preferenceSwitches = {
    savePackagedFoods: {label:"Save packaged foods to My Foods",name:"packaged-food saving",detail:"Saves complete products you log."},
    showLabelInsights: { label: "Show label insights", name: "label insights",
      detail: "Experimental nutrient labels." },
    shareCatalogProducts: { label: "Share new products with Ahaarly", name: "catalog sharing", cleanup: true,
      detail: "Barcodes and product details. No photos or food log." },
    diagnosticsEnabled: { label: "Diagnostics and usage", name: "diagnostics", cleanup: true,
      detail: "Anonymous counts and crash reports." },
    // ST-27 / SEC-03: On by default; the app blanks its recent-apps thumbnail.
    // SEC-13: Off by default; stays on this phone.
    appLock: { label: "Lock Ahaarly", name: "app lock",
      detail: "Open with fingerprint, face or screen lock." },
    hideRecentsPreview: { label: "Hide app preview in recent apps", name: "recent apps preview",
      detail: "Blanks Ahaarly in recent apps." },
  };
  const preferenceFailure = (key, cleanup) => cleanup
    ? "Turned off, but cleanup couldn't finish. Retry before turning it on again."
    : "Couldn't save " + (preferenceSwitches[key]?.name||({theme:"theme",retention:"photo retention",quickGlassMl:"glass size",waterReminder:"water reminders"}[key])) + ". Try again.";
  function preferenceFeedback(key,ui) {
    const saving=ui.busy?.operation==="preference"&&ui.busy.scope?.key===key;
    const failure=!saving&&ui.preferenceErrors?.[key];
    return [saving&&node("status",{text:"Saving…",state:"running",live:true}),
      failure&&node("status",{text:failure.message,state:"failed",live:true}),
      failure&&button("Retry",ui.busy?null:["retryPreference",key],"text")];
  }
  // DH-28 / PR-17: Water reminders after Glass size; they save at once, outside the Save changes draft.
  function waterReminderRows(sx, ui) {
    const w = D.waterReminder(sx);
    const act = patch => ui.busy ? null : ["waterReminder", patch];
    const hours = list => list.map(h => String(h).padStart(2, "0") + ":00");
    const startHour = Number(w.start.slice(0, 2));
    return [
      node("switch", { label: "Water reminders", checked: w.on, action: act({ on: !w.on }),
        detail: "A nudge when you haven't logged a drink." }),
      ...preferenceFeedback("waterReminder", ui),
      w.on && row("profile-pair",
        {...field("From", "waterReminderStart", w.start, "select", hours([...Array(23).keys()])), waterReminder: "start", disabled: !!ui.busy},
        {...field("Until", "waterReminderEnd", w.end, "select", hours([...Array(23 - startHour).keys()].map(i => startHour + 1 + i))), waterReminder: "end", disabled: !!ui.busy}),
      w.on && t("Every", "titleSmall"),
      w.on && row("preference-chips", [1, 2, 3].map(h => chip(h === 1 ? "1 hour" : h + " hours", act({ intervalHours: h }), w.intervalHours === h))),
    ];
  }
  function preferenceSwitch(key, sx, ui) {
    const p = preferenceSwitches[key];
    const saving = ui.busy?.operation === "preference" && ui.busy.scope?.key === key;
    const failure = !saving && ui.preferenceErrors?.[key];
    return [
      node("switch", { label: p.label, checked: sx[key] ?? true, detail: p.detail,
        action: ui.busy || failure?.cleanupPending ? null : ["toggle", key] }),
      saving && statusLine("Saving\u2026", "running"),
      failure && node("status", { text: failure.message, state: "failed", live: true }),
      failure && button("Retry", ui.busy ? null : ["retryPreference", key], "text"),
    ];
  }
  // LK-27: the reason and the field that blocks Save, from the same check that gates it.
  function drinkEditorFooter(f, draft, bottleCapacity, now) {
    const {reason, field} = D.drinkEditorValidation(f, draft, bottleCapacity, now);
    return {reason, field};
  }
  // LK-27 / MN-03: a blank title explains why Save is off; a suggestion in flight shows its own progress.
  function renameFooter(title, busy) {
    return D.value(title) || busy ? {reason:"", field:null} : {reason:"Enter a title.", field:"name"};
  }
  function barcodeEntryFooter(input) {
    const reason = D.barcodeEntryIssue(input);
    return {reason, field: reason ? "code" : null};
  }
  // BK-05a / LK-27: use the same gate for the reviewed backup's controls and dispatch.
  // BK-30, BK-31: a phone with nothing on it has nothing to export or bring back.
  const hasDataToKeep = s => Boolean(s.foodLog.length || s.drinks.length || s.foods.length || s.chats.some(chat => chat.messages.length));
  const undoableRestore = (s, now = Date.now()) => s.undoRestore && now >= s.undoRestore.at && now - s.undoRestore.at < 7 * 864e5 ? s.undoRestore : null;
  const restoreTime = at => { const time = new Date(at); return time.toLocaleDateString("en-GB", { weekday: "short", day: "numeric", month: "short" }) + ", " + time.toTimeString().slice(0, 5); };
  function restoreBlockReason(ui) {
    if (ui.busy) return "Wait for the backup operation to finish.";
    if (ui.mode === "restore-blocked") return "Wait for the current chat or save to finish before restoring.";
    return "";
  }
  // LK-21: only an exact surviving ordinal is restored; otherwise use a safe fallback.
  function modalFocusIndex(count, ordinal) {
    return Number.isInteger(ordinal) && ordinal >= 0 && ordinal < count ? ordinal : -1;
  }
  // null lets native tab navigation run inside the dialog.
  function modalTabWrap(index, count, reverse) {
    if (!count) return -1;
    if (index < 0) return reverse ? count - 1 : 0;
    if (reverse && index === 0) return count - 1;
    if (!reverse && index === count - 1) return 0;
    return null;
  }
  const api = { ...D, ...N, planTargets, planLogged, refreshDay, drinkCardModel, CalorieGoal: CG, calorieHealth, automaticGoal, automaticProtein, bodyFieldView, bodySave, hasUsableCredits, onboarding: O, onboardingPage, creditsRing, creditsFixture, Billing: B, buildOf, canBuy, chatDeletable, waitingVouchers, voucherLine, rememberedCredits, initials, mealIcon, foodSourceIcon, page, overlay, folded, messageCopy, choiceSendReason, choiceCard, composerSendReason, textLimit, limitCounter, COMPOSER_LIMIT, PLANNER_LIMIT, SHORTENED, OFFLINE_LINE, OFFLINE_AFTER_MS, attachmentCapacity, SHORTCUTS, shareInto, MAX_ATTACHMENTS, cameraCaptureFeedback, avoidedFoodFeedback, avoidedFoodFixture, finishAvoidedFoodFixture, profileBlockReason, foodLogRetryResult, recoveryFeedback, reviewedFoodSaveState, foodReviewKey, foodReviewFeedback, webProductFeedback, unchangedWebFixture, catalogSaveRoute, catalogConfirmationFeedback, catalogFixtureSave, removalFeedback, canStartRemoval, commitRemovalFixture, driveActionFeedback, canStartDriveAction, commitDriveActionFixture, keyRemovalFeedback, commitKeyRemovalFixture, accountDeletionFeedback, accountDeletionLocked, commitAccountDeletionFixture, orphanAttempt, orphanRecoveryIssue, orphanRecoveryFeedback, commitOrphanRecoveryFixture, restoreBlockReason, hasDataToKeep, undoableRestore, modalFocusIndex, modalTabWrap, requiredPlayUpdate, dataRecovery, storageFull, messageMillis, REMOVAL_MILLIS, undoDeletedFood, changeFoodBarcode, removeFoodBarcode, number, chatStatus, drinkEditorFooter, renameFooter, barcodeEntryFooter, healthSwitch, healthSwitchError, healthSwitches, healthShareKinds, usageFeature, usageFeatures, preferenceSwitch, preferenceSwitches, preferenceFailure };
  return api;
})();

if (typeof module === "object") module.exports = Ahaarly;
