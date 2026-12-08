"use strict";

const Ahaarly = (() => {
  const today = "2026-12-08";
  const demo = { name: "Ananya Rao", email: "ananya@example.com" };
  const meals = ["Breakfast", "Lunch", "Dinner", "Snack", "Other"];
  const nutrients = [["kcal", "Calories", "kcal"], ["p", "Protein", "g"], ["c", "Carbohydrate", "g"], ["f", "Fat", "g"], ["fiber", "Fiber", "g"]];
  const roti = { name: "Roti", amount: 2, unit: "piece", meal: "Lunch", time: "13:05", date: today, kcal: 240, p: 8, c: 44, f: 4, fiber: 6 };
  const dal = { ...roti, name: "Dal tadka", amount: 1, unit: "bowl", kcal: 210, p: 11, c: 27, f: 7, fiber: 7 };
  const curd = { ...dal, name: "Curd", kcal: 95, p: 5, c: 7, f: 5, fiber: 0 };
  const product = { name: "Rolled oats", brand: "Harvest Mill", size: "500 g", amount: 100, unit: "g", kcal: 375, p: 13, c: 60, f: 7, fiber: 10, code: "8901234567890" };
  const dateLabel = date => new Date(date + "T12:00:00").toLocaleDateString("en-GB", { weekday: "short", day: "numeric", month: "short" });
  const addDate = (date, offset) => { const day = new Date(date + "T12:00:00Z"); day.setUTCDate(day.getUTCDate() + offset); return day.toISOString().slice(0, 10); };
  const number = value => new Intl.NumberFormat("en", { maximumFractionDigits: 1 }).format(value || 0);
  const portion = food => food.amount + " " + food.unit;
  const macros = f => "P " + number(f.p) + " g   C " + number(f.c) + " g   F " + number(f.f) + " g   Fi " + number(f.fiber) + " g";
  const sum = (rows, key) => rows.reduce((total, row) => total + Number(row[key] || 0), 0);
  const entry = (id, food) => ({ ...food, id, synced: true });
  const seed = () => ({
    signed: false, date: today, dayChat: 1, nextId: 30, chats: [
      { id: 1, title: "Today's chat", date: today, messages: [] },
      { id: 2, title: "Lunch and water", date: "2026-12-07", messages: [{ role: "user", text: "Dal tadka and two rotis for lunch." }, { role: "assistant", text: "I logged your lunch after you reviewed it." }] },
      { id: 3, title: "Breakfast ideas", date: "2026-12-06", messages: [{ role: "user", text: "Suggest a quick breakfast." }, { role: "assistant", text: "Try oats with curd and sliced banana." }] }
    ],
    foodLog: [
      entry(10, { ...roti, name: "Oats and banana", meal: "Breakfast", time: "08:15", amount: 1, unit: "bowl", kcal: 365, p: 12, c: 58, f: 10, fiber: 9 }),
      entry(11, dal), entry(12, { ...roti, date: "2026-12-07" })
    ],
    foods: [{ ...product, id: 4 }, { ...curd, id: 5, name: "Plain curd", brand: "", size: "" }, { ...dal, id: 6, name: "Homemade dal", brand: "", size: "" }],
    drinks: [{ id: 7, name: "Water", amount: 250, date: today, time: "09:15", synced: true }, { id: 8, name: "Water", amount: 500, date: today, time: "12:30", synced: false }],
    profile: { name: demo.name, photo: "", year: "", calories: 2000, protein: 90, fluids: 2000, steps: 8000, notes: "", sex: "", activity: "" },
    settings: { key: false, model: "Claude Sonnet 4.6", summary: "Claude Haiku 4.5", effort: "Medium", retention: "30 days", updates: true, nutrition: false, otherNutrition: false, otherDrinks: false, steps: false, syncDrinks: false, weight: false, height: false, bodyFat: false, shareSteps: false, activeCalories: false, exercise: false, history: false },
    drive: false, driveFiles: [], calls: [], installed: false, update: "current", askedNutrition: false
  });

  // These view descriptions feed the browser and the editable Design screen builder.
  const node = (type, props = {}, children = []) => ({ type, ...props, children: children.flat(Infinity).filter(Boolean) });
  const t = (text, style = "bodyMedium", tone = "") => node("text", { text: String(text), style, tone });
  const col = (...children) => node("col", {}, children);
  const row = (mode, ...children) => node("row", { mode }, children);
  const card = (...children) => node("card", {}, children);
  const section = (title, ...children) => node("section", { title }, children);
  const center = (...children) => node("center", {}, children);
  const button = (label, action, variant = "primary", block = false) => node("button", { label, action, variant, block });
  const icon = (name, label, action) => node("icon", { name, label, action });
  const chip = (label, action, selected) => node("chip", { label, action, selected });
  const link = (label, detail, action, trailing = "", name = "") => node("link", { label, detail, action, trailing, name });
  const field = (label, key, value = "", input = "text", options = []) => node("field", { label, key, value, input, options });
  const toggle = (label, checked, action, detail = "") => node("switch", { label, checked, action, detail });
  const mark = () => node("mark");
  const avatar = (name, photo = "", large = false) => node("avatar", { name, photo, large });
  const message = (role, text, action) => node("message", { role, text, action });
  const metrics = (...items) => node("metrics", { items });
  const meter = (...values) => node("meter", { values });
  const bars = (items, selected, action) => node("bars", { items, selected, action });
  const compose = (text, photo, editor = false) => node("composer", { text, photo, editor });
  const screen = (title, children, opts = {}) => ({ title, children: children.flat(Infinity).filter(Boolean), ...opts });
  const modal = (title, children, kind = "dialog", opts = {}) => screen(title, children, { kind, ...opts });
  const go = (page, data) => ["go", page, data];
  const open = (page, data) => ["open", page, data];
  const S = (key, label, sx) => toggle(label, !!sx[key], ["toggle", key]);
  const total = rows => metrics(["Energy", number(sum(rows, "kcal")) + " kcal"], ["Protein", number(sum(rows, "p")) + " g"], ["Carbs", number(sum(rows, "c")) + " g"], ["Fat", number(sum(rows, "f")) + " g"]);
  const dateNav = s => node("dateNav", { date: s.date, label: s.date === today ? "Today" : s.date === addDate(today, -1) ? "Yesterday" : dateLabel(s.date), detail: dateLabel(s.date), next: s.date < today });
  const metricNames = ["Calories", "Protein", "Hydration", "Steps"];
  const recentDays = Array.from({ length: 7 }, (_, i) => addDate(today, i - 6));
  const byDate = (rows, date) => rows.filter(x => x.date === date);
  const initials = name => (name || "").trim().split(/\s+/).slice(0, 2).map(part => part[0]).join("").toUpperCase();
  const profileFields = p => [
    field("Name", "name", p.name), field("Birth year", "year", p.year, "number"),
    field("Sex", "sex", p.sex, "select", ["", "Female", "Male", "Other"]),
    field("Activity level", "activity", p.activity, "select", ["", "Sedentary", "Lightly active", "Moderately active", "Very active"]),
    row("split", field("Calories per day", "calories", p.calories, "number"), field("Protein per day", "protein", p.protein, "number")),
    field("Diet notes", "notes", p.notes, "textarea"),
    section("Dashboard targets", field("Fluids per day", "fluids", p.fluids, "number"), field("Steps per day", "steps", p.steps, "number"))
  ];
  const nutrientFields = f => nutrients.map(([key, label, unit]) => field(label + " (" + unit + ")", key, f[key], "decimal"));
  const facts = f => node("facts", {}, [
    t("Nutrition facts", "large"), row("between", t("Serving size", "title"), t(portion(f), "bodyMedium")),
    node("rule"), t("Amount per serving", "label"),
    row("between", t("Calories", "large"), t(number(f.kcal), "large")), node("rule"),
    nutrients.slice(1).map(([key, label, unit]) => row("between", t(label), t(number(f[key]) + " " + unit)))
  ]);
  const foodRow = (f, action) => node("food", { label: f.name, detail: [f.brand, f.size].filter(Boolean).join(" · "), value: number(f.kcal) + " kcal", portion: portion(f), action });
  const estimate = (proposal, heading = "Nutrition estimate") => card(
    t(heading, "title"),
    proposal.foods.map((f, i) => node("proposal", { food: f, action: open("editItem", { proposal: true, index: i }) })),
    proposal.drinks.map((d, i) => link(d.name, number(d.amount) + " mL", open("editDrink", { proposal: true, index: i }))),
    row("between", t("Total", "title"), t(number(sum(proposal.foods, "kcal")) + " kcal", "title")),
    row("", button("Review and save", open("review", { source: "chat" })), button("Discard", ["discardProposal"], "text"))
  );
  const privacy = [
    ["Dashboard and drinks", "You can connect the dashboard to read steps, nutrition and hydration from Health Connect. Dashboard totals stay on your device."],
    ["Why Health Connect", "Ahaarly saves approved nutrition to Health Connect. Read permission lets it verify writes and read the selected day."],
    ["On your phone", "Your chats, photos, food and drink entries, and saved foods are stored privately on your phone."],
    ["Google sign-in", "The app stores your verified Google sign-in details. This installation’s food log is tied to the first verified account."],
    ["Barcode lookups", "Ahaarly checks the catalog when it needs to identify a barcode."],
    ["Google Drive backup", "If connected, Drive stores your Ahaarly backups. Backup files exclude API keys, sign-in tokens and Health Connect records."],
    ["Sent to Anthropic", "The Android app uses your own key to send text, photos and relevant context to Claude for estimates."],
    ["Dictation", "Android turns speech into text. Ahaarly saves the text you send as a message."],
    ["Update check", "The Android app checks for a newer version. You can turn off automatic checks."],
    ["Diagnostics and usage", "The Android app sends anonymous feature usage counts and crash reports by default. You can turn this off in Settings."]
  ];

  function page(s, ui) {
    const p = ui.page;
    const current = s.chats.find(c => c.id === s.dayChat) || s.chats[0];
    const foodLog = byDate(s.foodLog, s.date);
    const drinks = byDate(s.drinks, s.date);
    const sx = s.settings;
    const back = true;
    const opts = { back };
    const date = ui.weekDate || s.date;
    const selectedFood = s.foods.find(f => f.id === ui.data?.id) || product;

    switch (p) {
      case "signIn": return screen("", [center(mark(), t("Sign in to Ahaarly", "headline"), t("Continue with a verified Google account to use Ahaarly. Your food log, daily chats, and photos stay on this phone.", "bodyMedium", "muted"),
        node("google", { action: open("google") }), ui.error && t(ui.error, "bodyMedium", "warning"), button("Privacy Policy", go("privacy"), "text"))], { className: "sign-in" });
      case "privacy": return screen("Privacy", [privacy.map(([title, description]) => col(t(title, "title"), t(description))), button("Full privacy policy", open("privacyPolicy"), "text")], opts);
      case "day": {
        const draft = current.proposal;
        return screen("Ahaarly", [
          ui.updateBanner && card(t("Ahaarly 0.2.0 is available", "title"), row("", button("Update", open("installer"), "text"), button("Later", ["dismissUpdate"], "text"))),
          current.messages.length ? [current.date && foodLog.length > 0 && total(foodLog), current.date && t(dateLabel(current.date), "label", "muted"),
            current.messages.map((m, i) => [message(m.role, m.text, open("messageActions", { index: i })), m.photo && node("photo", { src: m.photo, thumb: true, action: open("photo", { src: m.photo }) })]),
            draft && estimate(draft), current.saved && card(t(current.saved, "title"), t(sx.nutrition ? "Synced to Health Connect" : "Saved in Ahaarly", "bodyMedium", "muted")),
            (ui.error || current.pending) && col(t(ui.error || "This message is waiting for a reply.", "bodyMedium", "warning"), row("", !sx.key && button("Open AI setup", go("ai"), "text"), button("Retry", ["retryChat"], "text")))
          ] : center(mark(), t("What did you eat?", "headline"), t(current.date ? "New day, new chat. Tell me what you ate." : "Describe a meal or add a photo.", "bodyMedium", "muted"),
            !sx.key && button("Set up API key", go("ai"), "text"), ui.restoreOffer && button("Restore from Google Drive", go("backup"), "text"), ui.restoreOffer && button("Not now", ["dismissRestore"], "text"))
        ], { chat: true, subtitle: current.date === today ? "Today · " + dateLabel(today) : current.date ? dateLabel(current.date) : current.title, leading: icon("menu", "Chat menu", open("menu")), actions: [icon("list", "My Foods", go("foods"))], footer: [compose(ui.composer, ui.photo)] });
      }
      case "foodLog": return screen("Food log", [
        dateNav(s), total(foodLog), button("Log saved food", open("pickFood")),
        foodLog.length ? meals.map(meal => {
          const entries = foodLog.filter(f => f.meal === meal);
          if (!entries.length) return null;
          return section(meal, entries.map(f => card(row("between", t(f.name + " · " + portion(f) + " · " + number(f.kcal) + " kcal", "title"), t(f.time, "label", "muted")),
            t(macros(f), "label", "muted"), !f.synced && t("Waiting to sync", "label", "warning"),
            row("", button("Edit", open("editItem", { id: f.id }), "text"), button("Remove", open("removeFood", { id: f.id }), "danger"),
              button("Save to My Foods", open("foodEditor", { fromLog: f.id }), "text"), !f.synced && button("Retry sync", ["retryFood", f.id], "text")))));
        }) : t("No foods logged for this day.", "bodyMedium", "muted"),
        sx.otherNutrition && section("Also in Health Connect", t("165 kcal from other apps", "bodyMedium", "muted"), t("Banana · Health Connect · 11:05 · 165 kcal"))
      ], opts);
      case "dashboard":
      case "nutrition":
      case "drinks": {
        const week = ui.period === "Last 7 days";
        const chosen = byDate(s.foodLog, week ? date : s.date);
        const chosenDrinks = byDate(s.drinks, week ? date : s.date);
        const period = row("", ["Today", "Last 7 days"].map(label => chip(label, ["period", label], (ui.period || "Today") === label)), t(week ? "2–8 Dec" : dateLabel(s.date), "label", "muted"));
        const calories = sum(chosen, "kcal");
        const protein = sum(chosen, "p");
        const hydration = sum(chosenDrinks, "amount");
        const chart = name => {
          const key = name === "Calories" ? "kcal" : name === "Protein" ? "p" : name === "Hydration" ? "amount" : "steps";
          const values = recentDays.map(d => key === "steps" ? (sx.steps ? 3800 + recentDays.indexOf(d) * 355 % 1700 : 0)
            : sum(byDate(key === "amount" ? s.drinks : s.foodLog, d), key));
          return card(t(name, "title"), bars(values.map((value, i) => [recentDays[i], recentDays[i].slice(-2), value]), date, "weekDate"),
            t(dateLabel(date) + " · " + number(values[recentDays.indexOf(date)]), "bodyMedium", "muted"));
        };
        const stat = (name, value, target, unit) => col(row("between", t(name), t(number(value) + " / " + number(target) + " " + unit, "bodyMedium", "muted")), meter([Math.min(100, target ? value / target * 100 : 0), "accent"]));
        if (p === "nutrition") return screen("Nutrition", [period, week && [chart("Calories"), chart("Protein")], button("Open food log", ["openLog", week ? date : s.date], "secondary"),
          card(t("Nutrients", "title"), nutrients.map(([key, label, unit]) => row("between", t(label), t(number(sum(chosen, key)) + " " + unit)))),
          card(t("Sources", "title"), t(chosen.length ? "Ahaarly · " + chosen.length + " entries" : "No nutrition values logged", "bodyMedium", "muted"),
            chosen.map(f => row("between", t(f.name), t(f.time, "label", "muted"))))], opts);
        if (p === "drinks") return screen("Hydration", [period, week && chart("Hydration"), stat("Fluids", hydration, s.profile.fluids, "mL"), button("Add drink", open("editDrink")),
          chosenDrinks.length ? chosenDrinks.map(d => card(row("between", t(d.name, "title"), row("", icon("edit", "Edit " + d.name, open("editDrink", { id: d.id })), icon("delete", "Delete " + d.name, open("deleteDrink", { id: d.id })))),
            t(number(d.amount) + " mL · " + d.time + " · Ahaarly"), t(d.synced ? "Synced to Health Connect" : "Saved in Ahaarly", "label", "muted")))
            : t("No drinks logged", "bodyMedium", "muted"), sx.otherDrinks && card(t("Water", "title"), t("250 mL · 10:00 · Health Connect")),
          sx.syncDrinks && button("Sync existing drinks", open("syncDrinks"), "secondary")], opts);
        return screen("Dashboard", [period, week && row("", metricNames.map(name => chip(name, ["metric", name], (ui.metric || "Calories") === name))),
          week && chart(ui.metric || "Calories"),
          card(t("Nutrition", "title"), stat("Calories", calories, s.profile.calories, "kcal"), stat("Protein", protein, s.profile.protein, "g"),
            row("", button("View nutrition", go("nutrition"), "text"), button("Open food log", ["openLog", week ? date : s.date], "text"))),
          card(t("Hydration", "title"), stat("Fluids", hydration, s.profile.fluids, "mL"), row("", button("View drinks", go("drinks"), "text"), button("Add drink", open("editDrink"), "text"))),
          card(t("Activity", "title"), sx.steps ? stat("Steps", 5930, s.profile.steps, "steps") : t("Connect Health Connect to see steps.", "bodyMedium", "muted"),
            row("", !sx.steps && button("Connect", go("health"), "text"), button("Edit targets", go("profile"), "text")))], opts);
      }
      case "foods": {
        const search = (ui.query || "").trim().toLowerCase();
        const foods = s.foods.filter(f => [f.name, f.brand, f.aliases].join(" ").toLowerCase().includes(search));
        return screen("My Foods", [field("Search saved foods", "query", ui.query || "", "search"),
          node("filter", { key: "query" }, [
            foods.length ? foods.map(f => foodRow(f, go("foodDetail", { id: f.id }))) : t(search ? "No matching foods." : "No saved foods yet. Tap + to add one.", "bodyMedium", "muted")
          ])], { back, actions: [icon("barcode", "Barcode", open("barcode", { origin: "foods" })), icon("add", "Add food", ["draftFood"])] });
      }
      case "foodDetail": {
        const f = selectedFood;
        return screen("My Foods", [t(f.name, "large"), t([f.brand, f.size].filter(Boolean).join(" · "), "bodyLarge"), f.aliases && t("Also called " + f.aliases, "bodyMedium", "muted"),
          f.code && button("Re-check catalog", open("barcode", { origin: "foods", code: f.code }), "text"),
          card(t("Calories from macros", "title"), meter([f.p * 4, "series1"], [f.c * 4, "series2"], [f.f * 9, "series3"]),
            nutrients.slice(1, 4).map(([key, label, unit]) => row("between", t(label), t(number(f[key]) + " " + unit)))),
          facts(f), button("Update with AI", ["draftFood", f.id], "secondary")],
        { back, actions: [icon("edit", "Edit " + f.name, open("foodEditor", { id: f.id })), icon("delete", "Delete " + f.name, open("deleteSaved", { id: f.id }))] });
      }
      case "foodChat": return screen(ui.draft?.id ? "Update food" : "Add food", [
        ui.foodMessages?.length ? ui.foodMessages.map(m => message(m.role, m.text)) : t("Share a label, food photo, or nutrition details.", "bodyMedium", "muted"),
        ui.draft && card(t(ui.draft.name, "title"), t(portion(ui.draft) + " · " + number(ui.draft.kcal) + " kcal"), t(macros(ui.draft), "label", "muted"), button("Review draft", open("foodEditor", { draft: true }))),
        ui.error && row("", t(ui.error, "bodyMedium", "warning"), button("Open AI setup", go("ai"), "text"))
      ], { back, footer: [compose(ui.composer, ui.photo, true)] });
      case "settings": return screen("Settings", [
        node("account", { name: demo.name, email: demo.email }, [button("Sign out", open("signOut"), "text")]),
        link("AI setup", "API key, models, and effort", go("ai")), link("Health Connect", "Permissions, sync, and sharing", go("health")),
        link("Backup", "Export or restore a local backup file", go("backup")), link("Usage", "", go("usage")), link("Privacy Policy", "", go("privacy")),
        section("Photos", link("Keep photos", "", open("choices", { key: "retention" }), sx.retention)),
        section("Privacy", toggle("Diagnostics and usage", sx.diagnosticsEnabled ?? true, ["toggle", "diagnosticsEnabled"],
          "Send anonymous feature usage counts and crash reports to Ahaarly. Never includes food logs, chats, photos, or API keys.")),
        section("About", link("Version 0.1.0", s.update === "available" ? "Ahaarly 0.2.0 is available" : s.installed ? "Ahaarly 0.2.0 installed" : "You're up to date", ["checkUpdates"], "", "refresh"),
          s.update === "available" && button("Download and install", open("installer")), S("updates", "Check for updates automatically", sx),
          link("Source code and licence", "", open("source")))
      ], opts);
      case "ai": return screen("AI setup", [
        section("Anthropic API key", sx.key ? card(row("between", col(t("Key saved", "title"), t("Ends in …demo", "label", "muted")), icon("edit", "Replace key", open("key"))),
          button("Remove key", open("removeKey"), "danger")) : col(t("Connect Claude to send meal descriptions and photos.", "bodyMedium", "muted"),
          field("API key", "apiKey", "", "password"), row("", button("Save key", ["saveKey"]), button("Use demo key", ["demoKey"], "text")))),
        section("Models", link("Chat model", "", open("choices", { key: "model" }), sx.model), link("Summary model", "", open("choices", { key: "summary" }), sx.summary),
          link("Chat effort", "", open("choices", { key: "effort" }), sx.effort))
      ], opts);
      case "health": return screen("Health Connect", [
        section("Nutrition permissions", t(sx.nutrition ? "Ahaarly can save and read nutrition records." : "Nutrition read and write access is off.", "bodyMedium", "muted"),
          !sx.nutrition && button("Allow nutrition access", open("permission", { key: "nutrition" })), link("Manage in Health Connect", "", open("manageHealth"))),
        section("Dashboard data", S("otherNutrition", "Nutrition from other apps", sx), S("otherDrinks", "Drinks from other apps", sx), S("steps", "Steps", sx)),
        section("Drink sync", S("syncDrinks", "Sync logged drinks", sx)),
        section("Claude access", t("Let Claude read these when a question needs them, such as planning meals around your activity.", "bodyMedium", "muted"),
          [["weight", "Weight"], ["height", "Height"], ["bodyFat", "Body fat"], ["shareSteps", "Steps"], ["activeCalories", "Active calories"], ["exercise", "Exercise"], ["history", "Older history"]].map(([key, label]) => S(key, label, sx)))
      ], opts);
      case "profile": return screen("Profile", [center(avatar(s.profile.name, s.profile.photo, true),
        row("", button("Change photo", open("pickPhoto", { target: "profile" }), "text"), s.profile.photo && button("Remove photo", ["removeProfilePhoto"], "text"))),
        profileFields(s.profile)[0], section("About me", t("Claude sees this in every food chat to tailor estimates and suggestions. Everything is optional.", "bodyMedium", "muted"), profileFields(s.profile).slice(1)),
        button("Save", ["saveProfile"], "primary", true)], opts);
      case "backup": return screen("Backup", [
        t("Back up chats, saved foods, entries, and profile to a JSON file. Your API key stays on this device.", "bodyMedium", "muted"),
        button("Export backup", ["exportBackup"], "primary", true), button("Import backup", open("importBackup"), "secondary", true),
        section("Google Drive", s.drive ? [t(demo.email), t(s.driveFiles.length ? "Last backup " + s.driveFiles[0].label : "No backups yet", "bodyMedium", "muted"),
          button("Back up now", ["backupDrive"]), button("Restore from Drive", open("driveList"), "secondary"), button("Disconnect", ["disconnectDrive"], "text"),
          button("Delete backups from Drive", open("deleteDrive"), "danger")] : [t("Keep up to five backups in the Ahaarly backups folder in your own Drive.", "bodyMedium", "muted"),
          button("Connect Google Drive", open("driveAuth"), "secondary", true)])
      ], opts);
      case "usage": {
        const usagePeriod = ui.usagePeriod || "Today";
        const days = usagePeriod === "Today" ? 0 : usagePeriod === "7 days" ? 6 : 29;
        const calls = s.calls.filter(c => c.date >= addDate(today, -days));
        const mix = ["input", "output", "write", "read"].map(key => sum(calls, key));
        const totalTokens = mix.reduce((a, b) => a + b, 0);
        const features = [...new Set(calls.map(c => c.feature))];
        return screen("Usage", [row("", ["Today", "7 days", "30 days"].map(label => chip(label, ["usagePeriod", label], usagePeriod === label))),
          metrics(["Tokens", number(totalTokens)], ["Calls", calls.length]),
          card(t("Token mix", "title"), meter(...mix.map((value, i) => [value, "series" + (i + 1)])),
            ["Input", "Output", "Cache write", "Cache read"].map((label, i) => row("between", t(label), t(number(mix[i]) + " · " + (totalTokens ? Math.round(mix[i] / totalTokens * 100) : 0) + "%")))),
          calls.length > 0 && card(t(usagePeriod === "Today" ? "Tokens per hour" : "Tokens per day", "title"),
            bars(calls.slice(0, 7).map(c => [String(c.id), usagePeriod === "Today" ? c.time : c.date.slice(-2), c.input + c.output + c.write + c.read]), ui.usageBar || String(calls[0].id), "usageBar")),
          features.length > 0 && section("By feature", features.map(label => row("between", t(label), t(calls.filter(c => c.feature === label).length + " calls")))),
          section("Calls", calls.length ? calls.map(c => col(t(c.time + " · " + c.feature, "title"), t(c.model + " · in " + c.input + " · out " + c.output + " · cache " + c.read, "label", "muted"))) : t("No Claude calls in this period.", "bodyMedium", "muted")),
          calls.length > 0 && button("Clear usage log", open("clearUsage"), "danger")], opts);
      }
      case "backupRecovery": return screen("", [center(mark(), t("Couldn't finish restoring the backup.", "title"), button("Retry restore", ["retryRestore"]))]);
      default: return screen("Ahaarly", [button("Open chat", go("day"))]);
    }
  }

  const choices = {
    retention: ["Keep photos", ["7 days", "30 days", "90 days", "Keep forever"]],
    model: ["Chat model", ["Claude Sonnet 4.6", "Claude Haiku 4.5", "Claude Opus 4.6"]],
    summary: ["Summary model", ["Claude Haiku 4.5", "Claude Sonnet 4.6", "Claude Opus 4.6"]],
    effort: ["Chat effort", ["Low", "Medium", "High"]]
  };
  const healthLabels = { nutrition: "Nutrition access", otherNutrition: "Read nutrition from other apps", otherDrinks: "Read drinks from other apps", steps: "Read steps", syncDrinks: "Write hydration records", weight: "Read weight", height: "Read height", bodyFat: "Read body fat", shareSteps: "Read steps for Claude", activeCalories: "Read active calories", exercise: "Read exercise", history: "Read older history" };
  const cancel = () => button("Cancel", ["close"], "text");
  const confirm = (title, description, label, action, variant = "primary") => modal(title, [t(description), row("end", cancel(), button(label, action, variant))]);
  const editAmount = (name, value) => field(name, "amount", value, "decimal");
  const actionFooter = (label, action) => row("end", cancel(), button(label, action));

  function overlay(s, ui) {
    if (!ui.modal) return null;
    const { id, data = {}, draft = {} } = ui.modal;
    const chat = s.chats.find(c => c.id === s.dayChat) || s.chats[0];
    const proposal = chat.proposal;
    switch (id) {
      case "google": return modal("Choose an account", [t("Continue to Ahaarly", "bodyMedium", "muted"), link(demo.name, demo.email, ["signIn"], "", "person"), button("Cancel", ["close"], "text"), button("Simulate sign-in error", ["signInError"], "text")]);
      case "welcome": return confirm("Connect nutrition", "Ahaarly uses Health Connect to save the food entries you approve and verify that they synced.", "Continue", open("permission", { key: "nutrition" }));
      case "menu": {
        const query = (draft.query || "").toLowerCase();
        return modal("", [
          link("New chat", "", ["newChat"], "", "add"), link("Today's chat", "", ["openDay", today], "", "calendar"),
          link("Search chats", "", open("searchChats"), "", "search"), link("Dashboard", "", go("dashboard"), "", "dashboard"),
          link("Food log", "", go("foodLog"), "", "plate"), node("rule"),
          s.chats.map(c => row("nowrap", link(c.title, c.date === today ? "Today · " + dateLabel(today) : c.date ? dateLabel(c.date) : "New chat", ["selectChat", c.id], "", "chat"),
            icon("edit", "Rename " + c.title, open("rename", { id: c.id }))))
        ], "drawer", { footer: [link(s.profile.name || "Add your name", "", go("profile"), "", "person"), icon("settings", "Settings", go("settings"))] });
      }
      case "searchChats": {
        const q = (draft.query || "").trim().toLowerCase();
        const found = s.chats.filter(c => (c.title + " " + c.messages.map(m => m.text).join(" ")).toLowerCase().includes(q));
        return modal("Search chats", [field("Search titles and messages", "query", draft.query || "", "search"),
          node("filter", { key: "query" }, [found.length ? found.map(c => link(c.title, c.messages.find(m => m.text.toLowerCase().includes(q))?.text || (c.date ? dateLabel(c.date) : ""), ["selectChat", c.id])) : t("No matching chats.")])], "drawer");
      }
      case "rename": return modal("Rename chat", [field("Title", "name", draft.name ?? s.chats.find(c => c.id === data.id)?.title), button("Suggest a title", ["suggestTitle"], "text"), actionFooter("Save", ["rename", data.id])]);
      case "date": return modal("Open day", [field("Date", "date", draft.date || s.date, "date"),
        node("calendar", { selected: draft.date || s.date }), actionFooter("Open day", ["applyDay"])]);
      case "attachments": return modal("Add attachment", [link("Take photo", "", open("pickPhoto", { target: "composer", mode: "camera" }), "", "camera"),
        link("Choose photos", "", open("pickPhoto", { target: "composer" }), "", "photos"),
        !data.editor && link("Scan barcode", "", open("barcode", { origin: "day" }), "", "barcode")], "sheet");
      case "pickPhoto": return modal(data.mode === "camera" ? "Take photo" : "Choose photo", [
        t(data.mode === "camera" ? "Use the sample photo to simulate the camera." : "Choose a local image or use the sample photo.", "bodyMedium", "muted"),
        data.mode !== "camera" && field("Choose image", "image", "", "file"), button(data.mode === "camera" ? "Capture sample photo" : "Use sample photo", ["samplePhoto", data.target])
      ], "sheet");
      case "photo": return modal("Photo", [node("photo", { src: data.src }), row("", button("Zoom in", ["zoom", 1], "text"), button("Zoom out", ["zoom", -1], "text"))], "photo-view");
      case "dictation": return modal("Dictation", [t("Listening…", "title"), t("Use sample speech to insert a transcript.", "bodyMedium", "muted"),
        button("Use sample transcript", ["dictate"]), button("Stop", ["close"], "text")], "sheet");
      case "messageActions": return modal("", [link("Copy", "", ["copyMessage", data.index], "", "copy"), link("Share", "", open("share", data), "", "share")], "sheet");
      case "share": return modal("Share message", [t(chat.messages[data.index]?.text || ""), button("Copy text", ["copyMessage", data.index])], "sheet");
      case "review": {
        const review = data.source === "chat" ? proposal : ui.review;
        const foods = review?.foods || [];
        const drinks = review?.drinks || [];
        return modal(foods.length ? (drinks.length ? "Review and save" : "Save to Health Connect") : "Review drinks", [
          foods.length > 0 && t("Tap an item to edit it. Scroll across to see all nutrients.", "bodyMedium", "muted"),
          foods.length > 0 && node("review", { foods, source: data.source }),
          drinks.length > 0 && section(s.settings.syncDrinks ? "Drinks · Sync to Health Connect" : "Drinks · Save to Ahaarly",
            drinks.map((d, index) => link(d.name, number(d.amount) + " mL · " + d.time, open("editDrink", { proposal: true, index, review: true })))),
          button("Save", ["saveReview", data.source], "primary", true), button("Back", ["close"], "text")], "sheet");
      }
      case "editItem": {
        const source = data.proposal ? proposal?.foods[data.index] : data.review ? ui.review?.foods[data.index] : s.foodLog.find(f => f.id === data.id);
        const f = { ...(source || roti), ...draft };
        return modal("Edit item", [field("Name", "name", f.name), field("Food date (YYYY-MM-DD)", "date", f.date, "date"),
          row("split", editAmount("Quantity", f.amount), field("Unit", "unit", f.unit)), toggle("Scale nutrients with quantity", f.scale !== false, ["formToggle", "scale"]),
          row("split", field("Meal", "meal", f.meal, "select", meals), field("Time (HH:mm)", "time", f.time, "time")),
          nutrientFields(f), draft.more && [field("Sodium (mg)", "sodium", f.sodium, "decimal"), field("Sugar (g)", "sugar", f.sugar, "decimal")],
          button(draft.more ? "Hide extra nutrients" : "More nutrients", ["formToggle", "more"], "text"),
          data.proposal && button("Remove item", ["removeProposalItem", data.index], "danger"), actionFooter("Apply", ["applyItem"])
        ], "sheet");
      }
      case "pickFood": {
        const query = (draft.query || "").toLowerCase();
        const list = s.foods.filter(f => [f.name, f.brand, f.aliases].join(" ").toLowerCase().includes(query));
        return modal("Choose a saved food", [field("Search My Foods", "query", draft.query || "", "search"), node("filter", { key: "query" },
          [list.length ? list.map(f => foodRow(f, open("serving", { id: f.id }))) : t("No matching saved foods.")]), cancel()]);
      }
      case "serving": {
        const f = s.foods.find(item => item.id === data.id) || product;
        return modal(f.name, [t("Saved per " + portion(f)), editAmount("Amount eaten", draft.amount ?? f.amount), field("Unit", "unit", draft.unit ?? f.unit),
          actionFooter("Review", ["reviewServing", data.id])]);
      }
      case "removeFood": return confirm("Remove food entry?", "This removes the item from the Food log and its Health Connect record if synced.", "Remove", ["deleteLog", data.id], "danger");
      case "editDrink": {
        const source = data.proposal ? proposal?.drinks[data.index] : s.drinks.find(d => d.id === data.id);
        const f = { name: "Water", amount: 250, date: s.date, time: "14:30", ...source, ...draft };
        const type = draft.type || (["Water", "Coffee or tea"].includes(f.name) ? f.name : "Other nonalcoholic drink");
        const amount = draft.amountMode || "250 mL";
        return modal(source ? "Edit drink" : "Add drink", [
          row("", ["Water", "Coffee or tea", "Other nonalcoholic drink"].map(label => chip(label, ["form", "type", label], type === label))),
          type === "Other nonalcoholic drink" && field("Drink name", "name", f.name),
          row("", ["250 mL", "My bottle", "Custom amount"].map(label => chip(label, ["drinkAmount", label], amount === label))),
          amount === "My bottle" && [field("Bottle capacity in mL", "bottle", draft.bottle || 750, "decimal"),
            row("", ["Full bottle", "Half bottle"].map(label => chip(label, ["form", "bottleSize", label], (draft.bottleSize || "Full bottle") === label)))],
          amount !== "My bottle" && editAmount("Amount drunk in mL", f.amount), field("Food day (YYYY-MM-DD)", "date", f.date, "date"),
          field("Time (HH:mm)", "time", f.time, "time"), s.settings.syncDrinks && t("Saves to Ahaarly and syncs to Health Connect.", "bodyMedium", "muted"),
          actionFooter("Save", ["saveDrink"])
        ]);
      }
      case "deleteDrink": return confirm("Delete drink?", "This removes the drink from your hydration log.", "Delete", ["deleteDrink", data.id], "danger");
      case "syncDrinks": return modal("Sync existing drinks", [s.drinks.filter(d => !d.synced).map(d => t("Write " + d.name + " · " + d.amount + " mL · " + d.date)),
        s.drinks.every(d => d.synced) && t("All eligible drinks are already synced."), actionFooter("Sync", ["syncDrinks"])]);
      case "barcode": return modal("Type or scan a barcode", [
        field("Barcode number", "code", draft.code ?? data.code ?? "", "numeric"),
        data.missing ? [t("This barcode isn't in the catalog yet.", "bodyMedium", "warning"), button("Photograph label with AI", ["barcodeFallback", true], "text"),
          button("Enter manually", ["barcodeFallback", false], "text")] : button("Scan barcode", open("scanner", data), "text"),
        data.problem && t(data.problem, "bodyMedium", "warning"), actionFooter(data.problem ? "Try again" : "Look up", ["lookup"])]);
      case "scanner": return modal("Scan barcode", [node("scanner"), t("Align a barcode to scan it.", "bodyMedium", "muted"),
        button("Scan sample barcode", ["scanSample"]), button("Scan unknown barcode", ["scanUnknown"], "text")]);
      case "packaged": {
        const f = data.food || product;
        return modal(data.origin === "foods" ? "Packaged food details" : "Log packaged food", [
          t(f.name, "title"), t("Source: Open Food Facts (ODbL).", "label", "muted"), t("Nutrition per " + portion(f)), t(macros(f), "label", "muted"), facts(f),
          data.origin === "foods" ? [button("Edit details", open("foodEditor", { barcode: true, food: f }), "text"), actionFooter("Save to My Foods", ["savePackaged"])] :
            [editAmount("Amount eaten (" + f.unit + ")", draft.amount ?? 40), field("Time (HH:mm), optional", "time", draft.time ?? "14:30", "time"),
              field("Meal", "meal", draft.meal ?? "Snack", "select", meals), toggle("Save to My Foods", !!draft.add, ["formToggle", "add"]),
              actionFooter("Review nutrition", ["reviewPackaged"])]
        ]);
      }
      case "foodEditor": {
        const source = data.food || (data.draft ? ui.draft : data.id ? s.foods.find(f => f.id === data.id) : s.foodLog.find(f => f.id === data.fromLog));
        const f = { name: "", amount: 1, unit: "serving", ...source, ...draft };
        return modal(data.id ? "Edit saved food" : data.barcode ? "Packaged food details" : "Save to My Foods", [
          f.code && t("Barcode " + f.code, "label", "muted"), button("Scan barcode", open("barcode", { origin: "foods" }), "text"),
          field("Food name", "name", f.name), field("Brand", "brand", f.brand), field("Product size", "size", f.size),
          field("Aliases, separated by commas", "aliases", f.aliases), row("split", editAmount("Portion", f.amount), field("Unit", "unit", f.unit)),
          row("split", field("Equivalent", "equivalent", f.equivalent, "decimal"), field("g or ml", "equivalentUnit", f.equivalentUnit)),
          section("Nutrition per reference portion", nutrientFields(f), draft.more && field("Sodium (mg)", "sodium", f.sodium, "decimal")),
          button(draft.more ? "Show fewer fields" : "More nutrients", ["formToggle", "more"], "text"), actionFooter("Save", ["saveFood"])
        ], "sheet");
      }
      case "deleteSaved": return confirm("Delete saved food?", "Past food log entries keep their saved values.", "Delete", ["deleteSaved", data.id], "danger");
      case "discardDraft": return confirm("Discard this draft?", "This clears the temporary conversation and its photos.", "Discard", ["leaveFoodChat"], "danger");
      case "permission": return modal("Health Connect", [t(healthLabels[data.key] || "Allow access", "title"), t("Allow Ahaarly to use this data in Health Connect?", "bodyMedium", "muted"),
        row("end", button("Don't allow", ["denyPermission"], "text"), button("Allow", ["allowPermission", data.key]))]);
      case "manageHealth": return modal("Health Connect permissions", [Object.entries(healthLabels).map(([key, label]) => toggle(label, !!s.settings[key], ["managePermission", key])), button("Done", ["close"])]);
      case "key": return modal("Anthropic API key", [field("New API key", "apiKey", "", "password"), button("Use demo key", ["demoKey"], "text"), actionFooter("Save key", ["saveKey"])]);
      case "removeKey": return confirm("Remove API key?", "Add a key when you’re ready to use Claude again.", "Remove", ["removeKey"], "danger");
      case "choices": {
        const [title, items] = choices[data.key];
        return modal(title, [items.map(label => link(label, "", ["choice", data.key, label], s.settings[data.key] === label ? "Selected" : "")), cancel()]);
      }
      case "signOut": return confirm("Sign out of Ahaarly?", "Your food log, chats, and saved foods stay on this phone. Sign in with Google again anytime to continue.", "Sign out", ["signOut"], "danger");
      case "driveAuth": return confirm("Connect Google Drive", "Allow Ahaarly to manage its own backup folder for " + demo.email + "?", "Allow", ["connectDrive"]);
      case "importBackup": return modal("Import backup", [field("Backup file", "backupFile", "", "file"), button("Use sample backup", ["sampleBackup"]), cancel()]);
      case "driveList": return modal("Restore from Drive", [s.driveFiles.length ? s.driveFiles.map(f => link(f.label, f.size, ["prepareRestore", f.id])) : t("No backups found in Ahaarly backups."), cancel()]);
      case "restore": return confirm("Replace local data?", (ui.restoreCount || "3 chats · 3 saved foods · 3 food entries") + "\nThis replaces the data currently on this device with the contents of the backup.", "Replace and restore", ["restore"], "danger");
      case "deleteDrive": return confirm("Delete backups from Drive?", "This permanently deletes Ahaarly’s backup copies from Google Drive.", "Delete backups", ["deleteDrive"], "danger");
      case "clearUsage": return confirm("Clear usage log?", "This removes all saved API usage rows.", "Clear", ["clearUsage"], "danger");
      case "installer": return confirm("Install update?", "Ahaarly 0.2.0 is ready to install in this preview.", "Install", ["install"]);
      case "source": return modal("Source code and licence", [t("Ahaarly · Open source Android app"), t("github.com/piyushdoorwar/ahaarly", "bodyMedium", "muted"), button("Close", ["close"])]);
      case "privacyPolicy": return modal("Privacy policy", [t("Ahaarly uses Google sign-in to verify your identity. Chats, photos and logged entries stay on the device. Optional connections let you sync approved nutrition and hydration or keep backups in your own Drive."), button("Close", ["close"])]);
      default: return null;
    }
  }

  return { today, demo, meals, nutrients, roti, dal, curd, product, dateLabel, addDate, number, portion, macros, seed, initials, page, overlay };
})();

if (typeof module === "object") module.exports = Ahaarly;
