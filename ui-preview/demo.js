"use strict";

const PreviewDemo = (() => {
  // DC-03, NC-01: a food day is the calendar day, and each has its own chat from 00:00.
  const dateText = day => [day.getFullYear(), day.getMonth() + 1, day.getDate()]
    .map(value => String(value).padStart(2, "0")).join("-");
  let today = dateText(new Date());
  // NC-06, NC-09: the open chat decides where undated food goes; nothing goes after today.
  const chatFoodDay = chat => !chat?.date || chat.date > today ? today : chat.date;
  // NC-14: the day the line above the composer names, or "" for today's chat and a started one.
  const chatNoteDay = chat => !chat?.date || chat.date === today ? "" : chatFoodDay(chat);
  const draftHolds = draft => Boolean(draft?.composer?.trim() || draft?.photos?.length || draft?.remainingPhotos?.length || draft?.change); // DC-20
  // NC-15: unsent text and photos go along to today's empty draft; a change or a correction stays with its chat.
  const draftGoesToToday = (draft, waiting) => draftHolds(draft) && !draft.change && !draft.replaces &&
    !draftHolds(waiting) && !waiting?.referenceText;
  // NC-04: whether I sent something in this chat today, or a card that came today is still open.
  const usedToday = chat => (chat?.messages || []).some(m => m.date === today && (m.role === "user" || m.proposal && !m.proposal.resolution && !m.proposal.discardPending));
  // NC-17: yesterday's newest card that was neither saved nor discarded; index is null for the chat's own estimate.
  function unsavedYesterday(chats) {
    const date = addDate(today, -1), chat = chats.find(c => c.date === date), open = p => p && !p.resolution && !p.discardPending;
    if (!chat) return null;
    if (open(chat.proposal)) return { date, chat: chat.id, index: null };
    const index = chat.messages.findLastIndex(m => open(m.proposal));
    return index < 0 ? null : { date, chat: chat.id, index };
  }
  // NC-02, NC-18: today's chat first, also while empty; a day holding only an unsent draft under it; then the rest.
  // A chat with nothing in it yet has no options.
  function menuChats(chats, drafts) {
    const row = chat => ({ chat, empty: Boolean(chat.date) && !chat.messages.length && !chat.proposal });
    const rows = chats.map(row);
    return [...rows.filter(r => r.chat.date === today), ...rows.filter(r => r.empty && r.chat.date !== today && draftHolds(drafts?.[r.chat.id])),
      ...rows.filter(r => r.chat.date !== today && !r.empty)];
  }
  // DC-13, NC-08: with no time of its own, food is now today and at its meal's usual time on another day.
  const usualTime = meal => ({ Breakfast: "08:30", Lunch: "13:30", Snack: "17:00", Dinner: "20:30" })[meal] || "12:00";
  const saysJustNow = text => /\bjust (had|ate|drank|now)\b|\bthis morning\b/.test(text);
  const demo = { name: "Ananya Rao", email: "ananya@example.com" };
  const meals = ["Breakfast", "Lunch", "Dinner", "Snack", "Other"];
  // Mirrors the Android NutrientCatalog order, units, and Health Connect bounds.
  const nutrients = [
    ["kcal", "Energy", "kcal", 100_000],
    ["p", "Protein", "g", 100_000],
    ["c", "Carbohydrate", "g", 100_000],
    ["f", "Fat", "g", 100_000],
    ["fiber", "Fibre", "g", 100_000],
    ["energy_from_fat", "Energy from fat", "kcal", 100_000],
    ["sugar", "Sugar", "g", 100_000],
    ["saturated_fat", "Saturated fat", "g", 100_000],
    ["trans_fat", "Trans fat", "g", 100_000],
    ["monounsaturated_fat", "Monounsaturated fat", "g", 100_000],
    ["polyunsaturated_fat", "Polyunsaturated fat", "g", 100_000],
    ["unsaturated_fat", "Unsaturated fat", "g", 100_000],
    ["cholesterol", "Cholesterol", "mg", 100_000],
    ["sodium", "Sodium", "mg", 100_000],
    ["potassium", "Potassium", "mg", 100_000],
    ["calcium", "Calcium", "mg", 100_000],
    ["iron", "Iron", "mg", 100_000],
    ["magnesium", "Magnesium", "mg", 100_000],
    ["phosphorus", "Phosphorus", "mg", 100_000],
    ["zinc", "Zinc", "mg", 100_000],
    ["copper", "Copper", "mg", 100_000],
    ["manganese", "Manganese", "mg", 100_000],
    ["chloride", "Chloride", "mg", 100_000],
    ["caffeine", "Caffeine", "mg", 100_000],
    ["vitamin_c", "Vitamin C", "mg", 100_000],
    ["vitamin_e", "Vitamin E", "mg", 100_000],
    ["niacin", "Niacin (B3)", "mg", 100_000],
    ["pantothenic_acid", "Pantothenic acid (B5)", "mg", 100_000],
    ["riboflavin", "Riboflavin (B2)", "mg", 100_000],
    ["thiamin", "Thiamin (B1)", "mg", 100_000],
    ["vitamin_b6", "Vitamin B6", "mg", 100_000],
    ["biotin", "Biotin (B7)", "mcg", 100_000_000],
    ["chromium", "Chromium", "mcg", 100_000_000],
    ["folate", "Folate", "mcg", 100_000_000],
    ["folic_acid", "Folic acid", "mcg", 100_000_000],
    ["iodine", "Iodine", "mcg", 100_000_000],
    ["molybdenum", "Molybdenum", "mcg", 100_000_000],
    ["selenium", "Selenium", "mcg", 100_000_000],
    ["vitamin_a", "Vitamin A", "mcg", 100_000_000],
    ["vitamin_b12", "Vitamin B12", "mcg", 100_000_000],
    ["vitamin_d", "Vitamin D", "mcg", 100_000_000],
    ["vitamin_k", "Vitamin K", "mcg", 100_000_000],
  ];
  const coreNutrients = nutrients.slice(0, 5);
  const extraNutrients = nutrients.slice(5);
  const roti = { name: "Roti", amount: 2, unit: "piece", meal: "Lunch", time: "13:05", date: today, kcal: 240, p: 8, c: 44, f: 4, fiber: 6 };
  const dal = { ...roti, name: "Dal tadka", amount: 1, unit: "bowl", kcal: 210, p: 11, c: 27, f: 7, fiber: 7 };
  const curd = { ...dal, name: "Curd", kcal: 95, p: 5, c: 7, f: 5, fiber: 0 };
  const product = { name: "Rolled oats", brand: "Harvest Mill", nutritionClassification: "food", nutritionClassificationEvidence: "Synthetic pack identifies rolled oats", size: "500 g", amount: 100, unit: "g", kcal: 375, p: 13, c: 60, f: 7, fiber: 10, code: "8901234567890" };
  // DC-03: the page stays open past midnight, so the date is read again. True when a date changed.
  function refreshDay(now = new Date()) {
    const next = dateText(now);
    if (next === today) return false;
    today = next;
    for (const sample of [roti, dal, curd]) sample.date = today;
    Object.assign(api, { today });
    return true;
  }
  const dateLabel = date => new Date(date + "T12:00:00").toLocaleDateString("en-GB", { weekday: "short", day: "numeric", month: "short" }).replace(/^(\w{3}) /, "$1, ");
  const addDate = (date, offset) => { const day = new Date(date + "T12:00:00Z"); day.setUTCDate(day.getUTCDate() + offset); return day.toISOString().slice(0, 10); };
  const number = value => new Intl.NumberFormat("en", { maximumFractionDigits: 1 }).format(value || 0);
  const portion = food => food.amount + " " + food.unit;
  // DX-20: the proposal card says what is there in words and leaves out what is zero.
  const shownMacros = f => [["p", "protein"], ["c", "carbs"], ["f", "fat"], ["fiber", "fiber"]]
    .filter(([key]) => number(f[key]) !== "0").map(([key, name]) => number(f[key]) + " g " + name).join(" \u00b7 ");
  // CF-01, DX-20: how many more nutrients the entry has than the card names.
  const moreNutrients = f => extraNutrients.filter(([key]) => f[key] != null && f[key] !== "").length;
  // FL-20: the entries of one meal in another meal or on another food day, each clock time kept (DC-03).
  const mealMove = {
    move: (entries, meal, date) => entries.map(({ before, ...f }) => ({ ...f, meal, date, before: f })),
    issue: (entries, meal, date, now = new Date()) => {
      if (entries.every(f => f.meal === meal && f.date === date)) return "Choose another meal or day.";
      const clock = String(now.getHours()).padStart(2, "0") + ":" + String(now.getMinutes()).padStart(2, "0");
      return date === today && entries.some(f => f.date !== date && (f.time || "") > clock)
        ? "Some of these times are still to come on that day. Choose an earlier day." : "";
    },
    names: entries => entries.slice(0, 5).map(f => f.name).join(", ") + (entries.length > 5 ? " and " + (entries.length - 5) + " more" : ""),
    removed: (entries, meal) => "Removed " + entries.length + (entries.length === 1 ? " item" : " items") + " from " + meal
  };
  // HC-22
  const HEALTH_BUSY = "Health Connect is busy. Try again in a few minutes.";
  // HC-21 fixture: the first synced entry of the day was changed in Health Connect, the second one is missing there.
  function healthDifference(food, rows, mode) {
    if (mode !== "health-differs" || !food?.synced || food.healthSettled) return null;
    const at = rows.filter(f => f.date === food.date && f.synced && (!f.healthSettled || f.id < food.id)).sort((a, b) => a.id - b.id).findIndex(f => f.id === food.id);
    return at === 0 ? { mark: "Changed in Health Connect", held: { kcal: food.kcal + 60, p: food.p, c: food.c + 15, f: food.f, fiber: food.fiber } }
      : at === 1 ? { mark: "Not in Health Connect", missing: true } : null;
  }
  // DX-20: already in My Foods, by link or by the same name, brand and size.
  const inMyFoods = (food, foods) => food.source === "my_food" || foods.some(f => f.id != null && f.id === food.myFoodId ||
    ["name", "brand", "size"].every(key => (f[key] || "").trim().toLowerCase() === (food[key] || "").trim().toLowerCase()));
  const macros = f => "P " + number(f.p) + " g   C " + number(f.c) + " g   F " + number(f.f) + " g   Fi " + number(f.fiber) + " g";
  const sum = (rows, key) => rows.reduce((total, row) => total + Number(row[key] || 0), 0);
  const entry = (id, food) => ({ ...food, id, synced: true });
  const seed = () => ({
    signed: false, date: today, dayChat: 1, nextId: 42, chats: [
      { id: 1, title: "Today's chat", date: today, messages: [] },
      { id: 2, title: "Lunch and water", date: addDate(today, -1), messages: [{ role: "user", text: "Dal tadka and two rotis for lunch.", photos: [samplePhoto] }, { role: "assistant", saved: { foods: [12, 15], drinks: [] } }] },
      { id: 3, title: "Breakfast ideas", date: addDate(today, -2), messages: [{ role: "user", text: "Suggest a quick breakfast." }, { role: "assistant", text: "Try oats with curd and sliced banana." }] },
      { id: 34, title: "Lunch portions and protein", created: addDate(today, -2), messages: [{ role: "user", text: "How much protein is in a bowl of dal?" }, { role: "assistant", text: "A bowl of the sample dal has 11 g protein." }] },
      { id: 35, title: "Dinner at home", date: addDate(today, -3), messages: [{ role: "user", text: "I had roti and dal tadka for dinner." }] },
      { id: 36, title: "Using saved foods when planning meals for the week", created: addDate(today, -3), messages: [{ role: "user", text: "What could I plan around the foods I’ve saved?" }] },
      { id: 41, title: "Meal plan feedback fixture", created: today, messages: [
        { role: "assistant", mealPlanFixture: { fixtureId: 1, date: today, discarded: false, meals: [
          { title: "Breakfast · oats", description: "1 bowl · 350 kcal", slot: "Breakfast" },
          { title: "Lunch · dal and roti", description: "1 bowl + 2 roti · 460 kcal", slot: "Lunch" },
          { title: "Dinner · paneer", description: "1 portion · 420 kcal", slot: "Dinner" }
        ] } }
      ] },
      { id: 39, title: "Packaged food receipt", created: today, messages: [
        { role: "user", text: "Log 100 g of these rolled oats." },
        { role: "assistant", text: "Logged the portion.", saved: { foods: [40], drinks: [] },
          packagedOutcomes: [{ state: "created", name: "Rolled oats · Harvest Mill · 500 g", share: "queued" }] }
      ] }
    ],
    foodLog: [
      entry(10, { ...roti, fixturePlanLink:{chatId:41,planId:1,date:today,slot:"Breakfast"}, name: "Oats and banana", meal: "Breakfast", time: "08:15", amount: 1, unit: "bowl", kcal: 365, p: 12, c: 58, f: 10, fiber: 9 }),
      entry(40, { ...product, myFoodId:4, date: today, meal: "Snack", time: "10:30" }),
      entry(11, dal), entry(12, { ...roti, date: addDate(today, -1) }),
      entry(15, { ...dal, date: addDate(today, -1) }),
      entry(16, { ...curd, date: addDate(today, -2), meal: "Breakfast", time: "08:00" }),
      entry(17, { ...roti, date: addDate(today, -3), meal: "Dinner", time: "19:30" }),
      entry(18, { ...dal, date: addDate(today, -3), meal: "Dinner", time: "19:30" }),
      entry(19, { ...curd, date: addDate(today, -5), meal: "Snack", time: "16:30" }),
      entry(20, { ...dal, date: addDate(today, -6) })
    ],
    healthOnly: [entry(37, { ...dal, name: "Poha", kcal: 250, date: addDate(today, -6), meal: "Breakfast", time: "08:40" })],
    foods: [
      { ...product, id: 4, source: "label_photo", catalogShare: "submitted" }, { ...curd, id: 5, name: "Plain curd", brand: "", size: "" }, { ...dal, id: 6, name: "Homemade dal", brand: "", size: "" },
      { id: 25, name: "Aloo sabzi (dry potato fry, less oil)", amount: 100, unit: "g", kcal: 115, p: 2, c: 20, f: 3 },
      { id: 26, name: "Biscoff Caramelized Cookie", brand: "Lotus", aliases: "Lotus Biscoff", amount: 25, unit: "g",
        equivalent: 25, equivalentUnit: "g", kcal: 119, p: 1.5, c: 18.25, f: 4.5, saturated_fat: 2, trans_fat: 0.05, sodium: 92.25, sugar: 9.25 },
      { id: 27, name: "Cola zero sugar", size: "300 mL can", amount: 1, unit: "can", kcal: 0, p: 0, c: 0, f: 0 },
      { id: 28, name: "Cold coffee mocha", size: "180 mL can", amount: 1, unit: "can", kcal: 153, p: 5, c: 22, f: 5 },
      { id: 29, name: "Egg masala (dry)", amount: 100, unit: "g", kcal: 194.1, p: 10, c: 7, f: 14 },
      { id: 30, name: "High-protein cinnamon milk (flavoured skimmed)", size: "250 mL", amount: 250, unit: "mL", kcal: 163, p: 16, c: 18, f: 3 },
      { id: 31, name: "Iced latte", size: "Regular", amount: 360, unit: "mL", kcal: 115, p: 6, c: 10, f: 5 },
      { id: 38, name: "Iced latte", size: "Large", amount: 480, unit: "mL", kcal: 155, p: 8, c: 14, f: 7 },
      { id: 32, name: "Mango lassi", size: "200 mL", amount: 1, unit: "cup", kcal: 180, p: 5, c: 31, f: 4 }
    ],
    drinks: [
      { id: 7, name: "Water", amount: 250, date: today, time: "09:15", synced: true },
      { id: 8, name: "Water", amount: 500, date: today, time: "12:30", synced: false },
      { id: 21, name: "Water", amount: 750, date: addDate(today, -1), time: "11:00", synced: true },
      { id: 22, name: "Coffee", amount: 200, date: addDate(today, -3), time: "09:45", synced: true },
      { id: 23, name: "Water", amount: 900, date: addDate(today, -3), time: "14:45", synced: true },
      { id: 24, name: "Water", amount: 500, date: addDate(today, -5), time: "12:15", synced: true }
    ],
    profile: { name: demo.name, photo: "", year: "", calories: 2000, protein: 90, fluids: 2000, steps: 8000, notes: "", sex: "", activity: "",
      // 41 CG-11/CG-12/CG-16a: the demo already has a calorie target, so it starts on Fixed; weight and height are optional.
      goal: "", strength: "", proteinMode: "fixed", calorieMode: "fixed", weightKg: "", weightSaved: "", heightCm: "", heightSaved: "", avoidedFoods: [], allergies: [], otherAllergy: "", diet: "", addOns: [], focus: [], country: "", cuisines: [], otherCuisine: "", mealSlots: ["breakfast", "lunch", "snack", "dinner"] },
    settings: { key: false, retention: "30 days", quickGlassMl:250, savePackagedFoods:true, mealPlanSuggestion:true, updates: true, nutrition: false, otherNutrition: false, otherDrinks: false, steps: false, syncDrinks: false, weight: false, height: false, shareSteps: false, activeCalories: false },
    drive: false, driveFiles: [], calls: [
      { id: 13, feature: "Chat", input: 832, output: 247, write: 120, read: 0, date: today, time: "08:15", model: "Claude Sonnet 4.6", creditsMicro: 360000 },
      { id: 15, feature: "Barcode lookups", input: 410, output: 60, write: 0, read: 0, date: addDate(today, -1), time: "19:05", model: "Claude Sonnet 4.6", creditsMicro: 120000 },
      { id: 16, feature: "Chat titles", input: 140, output: 12, write: 0, read: 0, date: addDate(today, -1), time: "19:06", model: "Claude Sonnet 4.6", creditsMicro: 20000 },
      { id: 14, feature: "My Foods", input: 570, output: 120, write: 0, read: 0, date: addDate(today, -2), time: "11:32", model: "Claude Sonnet 4.6", creditsMicro: null }
    ], installed: false, update: "current", askedNutrition: false, calorieFixture: ""
  });

  const samplePhoto = "assets/demo-meal.webp";
  const unknownBarcode = "9999999999994";
  // LT-07..LT-20: invented catalog rows and cited pages, values per 100 g. The preview never calls either.
  const chatCatalog = [
    { match: /\boat crunch\b/, name: "Oat Crunch Cookies", brand: "Example Mills", size: "150 g", code: "08901234500019", version: 1, serving: 30,
      kcal: 460, p: 7, c: 66, f: 18, fiber: 5, ingredients: "Oats, wheat flour, sugar, milk solids" },
    { match: /\bpeak bar choco\b/, group: /\bpeak bar\b/, name: "Peak Bar Choco", brand: "Example Foods", size: "40 g", code: "08901234500026", version: 2,
      kcal: 410, p: 25, c: 45, f: 14, fiber: 8, ingredients: "Soy protein, dates, cocoa" },
    { match: /\bpeak bar almond\b/, group: /\bpeak bar\b/, name: "Peak Bar Almond", brand: "Example Foods", size: "40 g", code: "08901234500033", version: 1,
      kcal: 430, p: 24, c: 40, f: 19, fiber: 9, ingredients: "Soy protein, dates, almonds" }
  ];
  const chatWebPages = [
    { match: /\bmillet puffs\b/, name: "Millet Puffs", brand: "Example Snacks", size: "60 g", code: "04006381333931",
      url: "https://brand.example.com/millet-puffs", kcal: 440, p: 9, c: 68, f: 15, fiber: 6 },
    { match: /\bragi wafers\b/, name: "Ragi Wafers", brand: "Example Snacks", size: "75 g", code: "",
      url: "https://shop.example.com/ragi-wafers", kcal: 480, p: 8, c: 64, f: 21, fiber: 4 }
  ];
  const webSearchCardText = query => "Search the web for " + query + "? This uses about 1 credit.";
  // LT-10: the review row's badge.
  const sourceBadge = food => ({ web: "Web", catalog: "Ahaarly catalog" + (food.catalogVersion ? " v" + food.catalogVersion : ""),
    my_food: "My Foods", knowledge: "Estimated from memory", label: "Read from label", user: "Your numbers" })[food.basis]
    || (food.source === "my_food" || food.myFoodId != null ? "My Foods" : null);
  const reference = row => ({ name: row.name, brand: row.brand, size: row.size, amount: 100, unit: "g",
    kcal: row.kcal, p: row.p, c: row.c, f: row.f, fiber: row.fiber });
  const amountOf = (input, row) => {
    const weighed = input.match(/(\d+(?:\.\d+)?)\s*g\b/);
    return weighed ? Number(weighed[1]) : row.serving || Number.parseFloat(row.size);
  };
  // LT-09 and LT-12a: the row eaten, carrying the exact per-100 values it will be saved with.
  function packagedRow(row, amount, extra, saved) {
    return { ...scaleFood(reference(row), amount, "g"), ...extra, capture: { food: { ...reference(row), ...saved }, pageCode: row.code || "" } };
  }
  const catalogFoodRow = (row, amount, at) => packagedRow(row, amount,
    { ...at, source: "claude", basis: "catalog", catalogVersion: row.version, ingredients: row.ingredients },
    { source: "label_photo", code: row.code, ingredients: row.ingredients });
  // LT-07: saved food, then catalog, then memory, then (asked first) the web. Null: not a packaged fixture.
  function packagedReply(input, state, at, mode) {
    const variants = chatCatalog.filter(row => row.match.test(input) || row.group?.test(input));
    const page = chatWebPages.find(row => row.match.test(input));
    if (!variants.length && !page) return null;
    const named = variants.find(row => row.match.test(input)) || (variants.length === 1 ? variants[0] : null);
    const wanted = named || page;
    const saved = wanted && state.foods.find(food => food.name === wanted.name && food.brand === wanted.brand);
    if (saved) return { steps: ["Checked your saved foods"], savedFoodId: saved.id, proposal: { drinks: [], foods: [
      { ...scaleFood(saved, amountOf(input, wanted), "g"), id: undefined, myFoodId: saved.id, ...at, source: "my_food", basis: "my_food" }] } };
    if (variants.length) {
      // LT-20: a failed search is silent to me; Claude carries on with its own estimate.
      if (mode === "catalog-unavailable") {
        const row = named || variants[0];
        return { text: "Here’s my estimate from memory. Check the portions before saving.", proposal: { drinks: [], foods: [
          { ...scaleFood(reference(row), amountOf(input, row), "g"), ...at, source: "claude", basis: "knowledge" }] } };
      }
      // LT-08: several close matches are asked about, never picked silently.
      if (!named) return { steps: ["Checked the Ahaarly catalog"], choice: { question: "Which one did you have?", multi: false,
        options: variants.map(row => ({ label: row.name + " " + row.size, value: row.code })) } };
      return { steps: ["Checked the Ahaarly catalog"], text: "Here are the catalog’s values. Check the portion before saving.",
        proposal: { drinks: [], foods: [catalogFoodRow(named, amountOf(input, named), at)] } };
    }
    // LT-12: nothing runs before Search.
    return { steps: ["Checked the Ahaarly catalog"], webSearch: { query: page.brand + " " + page.name.toLowerCase(), state: "ready",
      page: chatWebPages.indexOf(page), amount: amountOf(input, page), at } };
  }
  function webSearchReply(card, searched) {
    const row = chatWebPages[card.page];
    if (!searched) return { text: "No search ran. Here’s my estimate from memory. Check the values before saving.", proposal: { drinks: [], foods: [
      { ...scaleFood(reference(row), card.amount, "g"), ...card.at, source: "claude", basis: "knowledge" }] } };
    return { text: "I found this on a cited page. Check it before saving.", proposal: { drinks: [], foods: [
      packagedRow(row, card.amount, { ...card.at, source: "web_search", basis: "web", sourceUrl: row.url },
        { source: "web_search", sourceUrl: row.url, code: row.code })] } };
  }
  // PK-09 / SC-19: letter case, accents, spacing and punctuation do not make another product.
  const foldIdentity = text => String(text ?? "").normalize("NFD").replace(/\p{M}/gu, "").toLowerCase()
    .replace(/(\d)(?=\p{L})/gu, "$1 ").replace(/[^\p{L}\p{N}]+/gu, " ").trim();
  const sameIdentity = (a, b) => Boolean(foldIdentity(a.name)) &&
    ["name", "brand", "size"].every(key => foldIdentity(a[key]) === foldIdentity(b[key]));
  // Values on 100 g or ml, or per portion when there is no weight or volume.
  const referenceValues = food => {
    const physical = /^(g|ml)$/i.test(food.unit) ? [food.amount, food.unit] :
      Number(food.equivalent) > 0 ? [food.equivalent, food.equivalentUnit] : null;
    const [quantity, unit] = physical || [food.amount, food.unit];
    return { unit: String(unit).toLowerCase(), values: Object.fromEntries(nutrients
      .filter(([key]) => food[key] != null && food[key] !== "")
      .map(([key]) => [key, Number(food[key]) / Number(quantity) * (physical ? 100 : 1)])) };
  };
  const sameValues = (a, b) => {
    const x = referenceValues(a), y = referenceValues(b), keys = Object.keys(x.values);
    return x.unit === y.unit && keys.length === Object.keys(y.values).length &&
      keys.every(key => key in y.values && Math.abs(x.values[key] - y.values[key]) <= (key === "kcal" ? 0.5 : 0.05) + 1e-9);
  };
  // PK-09: the barcode first; identity alone never merges two different barcodes.
  function savedMatch(food, library) {
    const code = canonicalBarcode(food.code);
    const byCode = code ? library.filter(saved => canonicalBarcode(saved.code) === code) : [];
    const found = byCode.length ? byCode : library.filter(saved => (!code || !canonicalBarcode(saved.code)) && sameIdentity(saved, food));
    if (found.length > 1) return { kind: "ambiguous" };
    if (!found.length) return { kind: "new" };
    return { kind: sameIdentity(found[0], food) && sameValues(found[0], food) ? "match" : "different", existing: found[0] };
  }
  // PK-19, LT-12a: what saving does for a row's capture. Changed values are saved as typed and are not shared.
  function capturedSave(row, library, settings) {
    const capture = row.capture;
    if (!capture || capture.skip || !packagedSaveDefault(settings)) return null;
    const printed = scaleFood(capture.food, row.amount, row.unit);
    const changed = ["name", "brand"].some(key => row[key] !== capture.food[key]) ||
      ["kcal", "p", "c", "f"].some(key => Math.abs(Number(row[key]) - Number(printed[key])) > 0.05);
    const ratio = 100 / Number(row.amount);
    const food = changed ? { ...capture.food, name: row.name, brand: row.brand, source: "manual", sourceUrl: undefined,
      ...Object.fromEntries(["kcal", "p", "c", "f", "fiber"].filter(key => row[key] != null && row[key] !== "")
        .map(key => [key, Number(row[key]) * ratio])) } : { ...capture.food };
    // PK-10: an incomplete label never blocks logging; the receipt offers the gap editor.
    if (capture.label && captureGaps(food).length) return { food: null, outcome: { state: "ready", name: food.name, missing: gapLine(food) } };
    const match = savedMatch(food, library);
    if (match.kind === "ambiguous") return { food: null, outcome: { state: "ambiguous", name: food.name } };
    if (match.existing) return { food: null, outcome: { state: match.kind === "match" ? "matched" : "different",
      name: food.name, savedId: match.existing.id } };
    const shared = food.source === "web_search" && Boolean(food.code) && settings?.shareCatalogProducts !== false;
    if (shared) food.catalogShare = "pending";
    return { food, outcome: { state: "created", name: food.name, share: shared ? "queued" : null } };
  }
  // PK-07: the quiet line under a row that will be saved.
  function captureStatus(row, library, settings) {
    if (!row.capture) return "";
    if (row.capture.skip) return "Will not save to My Foods";
    if (!packagedSaveDefault(settings)) return "Automatic My Foods saving is off; save from the receipt if needed";
    if (row.capture.label && captureGaps(row.capture.food).length) return gapLine(row.capture.food);
    const match = savedMatch(row.capture.food, library);
    if (match.kind === "ambiguous") return "Several saved foods match; review before saving";
    return match.existing ? "Already in My Foods" : "Will be saved to My Foods";
  }
  // LR-05 fixture only: accepted label data and separately matched catalog identity.
  const labelSample = "assets/demo-label.svg";
  const secondLabelSample = "assets/demo-label-second.svg";
  // Synthetic identities only: the preview does not recognize actual photographs.
  function photoIdentityIssue(photos, expected=null) {
    const fixtureCodes = {[labelSample]:"4006381333931",[secondLabelSample]:"96385074"};
    const codes = [...new Set((photos||[]).map(src=>canonicalBarcode(fixtureCodes[src])).filter(Boolean))];
    if (expected && codes.some(code=>code!==canonicalBarcode(expected))) return "The photo shows a different barcode. Keep a photo of the intended pack or scan again.";
    return codes.length>1 ? "These photos show different product barcodes. Keep photos of just one product and send the other products separately." : "";
  }
  function productPhotoChoices(photos, expected=null) {
    if (!photoIdentityIssue(photos,expected)) return [];
    const codes = {[labelSample]:"4006381333931",[secondLabelSample]:"96385074"};
    return [labelSample,secondLabelSample].filter(src=>!expected || canonicalBarcode(codes[src])===canonicalBarcode(expected))
      .map(src=>photos.flatMap((photo,index)=>photo===src?[index]:[]))
      .filter(group=>group.length>0 && group.length<photos.length).sort((a,b)=>a[0]-b[0]);
  }
  // RSI-06: local reference text is never part of the active product request.
  function productReference(reference, composer) {
    return [...new Set([reference,composer].filter(text=>typeof text==="string"&&text.trim()))].join("\n");
  }
  function selectProductEvidence(draft, indices, expected=null) {
    const photos=draft.photos||[];
    if (!productPhotoChoices(photos,expected).some(group=>JSON.stringify(group)===JSON.stringify(indices))) return null;
    return {composer:"",photos:photos.filter((_,i)=>indices.includes(i)),
      remainingPhotos:[...photos.filter((_,i)=>!indices.includes(i)),...(draft.remainingPhotos||[])],
      referenceText:productReference(draft.referenceText,draft.composer)};
  }
  function restoreProductEvidence(draft) {
    return {composer:"",photos:[...(draft.photos||[]),...(draft.remainingPhotos||[])],remainingPhotos:[],
      referenceText:productReference(draft.referenceText,draft.composer)};
  }
  function nextProductSession(session) {
    const photos=[...(session?.remainingPhotos||[])];
    return photos.length ? {messages:[],draft:null,composer:"",photos,remainingPhotos:[],
      referenceText:session.referenceText||"",sourceFood:null} : null;
  }
  function labelEditor(text, photos) {
    if (photos.length !== 1 || photos[0] !== labelSample) return null;
    const input = value(text).toLowerCase();
    const supplied = /^(?:log|i ate|i drank)\s+(\d+(?:\.\d+)?)\s*g$/.exec(input);
    if (!["", "log", "log this", "log food", "log this food"].includes(input) && !supplied) return null;
    return {name:"Example snack", amount:supplied?.[1] || "", unit:"g"};
  }
  // LK-27: the fixture's reason and action share the same validation.
  function labelReviewValidation(name, quantity) {
    const clean = value(name), q = amount(quantity);
    if (!clean) return {food:null, reason:"Enter the product name."};
    if (clean.length > 120 || /[\u0000-\u001f\u007f-\u009f]/.test(clean))
      return {food:null, reason:"Use a product name of at most 120 characters without control characters."};
    if (!Number.isFinite(q) || q <= 0) return {food:null, reason:"Enter a positive consumed amount."};
    const food = scaleFood({name:clean, amount:100, unit:"g", kcal:100, p:5, c:11, f:4, note:"Read from label"}, q, "g");
    if (!food || nutrients.some(([key,,,max]) => food[key] != null && (!Number.isFinite(food[key]) || food[key] < 0 || food[key] > max)))
      return {food:null, reason:"Nutrition exceeds supported limits. Check the consumed amount."};
    return {food, reason:null};
  }
  function labelReview(name, quantity) {
    return labelReviewValidation(name, quantity).food;
  }
  function labelProposal(name,quantity,date,time) {
    const food=labelReview(name,quantity);
    if(!food||!validDate(date)||!loggedTime(time))return null;
    // MF-18: what the chat read, per 100 g. This fixture label shows no brand or pack size.
    const capture={label:true,food:{name:food.name,amount:100,unit:"g",kcal:100,p:5,c:11,f:4,source:"label_photo"}};
    return {...food,date,time,meal:"Other",source:"label_photo",capture};
  }
  // PK-03/PK-10: the product details and required nutrients a label save still needs.
  const captureGaps = food => [["name","name"],["brand","brand"],["size","pack size"],
    ["kcal","energy"],["p","protein"],["c","carbohydrate"],["f","fat"]]
    .filter(([key]) => !value(food[key])).map(([,label]) => label);
  // LR-18: the capture checklist, as core/barcode/CaptureProgress. work is null once the message is finished.
  const captureRowNames = { nutrition: "Nutrition table", name: "Product name", brand: "Brand", size: "Pack size", code: "Barcode (optional)" };
  const captureHeld = food => Object.keys(captureRowNames).filter(row => row === "nutrition"
    ? ["kcal","p","c","f"].every(key => value(food?.[key])) : Boolean(value(food?.[row])));
  const captureRows = (food, work, failedPhone = []) => {
    const found = [...captureHeld(food), ...(work ? work.phone : failedPhone)];
    return Object.entries(captureRowNames).map(([row, label]) => ({ row, label,
      state: found.includes(row) ? "found" : !work || (row === "code" && work.phoneDone) ? "missing" : "looking" }));
  };
  const captureNews = (before, rows) => {
    const added = rows.filter(row => row.state === "found" && before.some(old => old.row === row.row && old.state !== "found"));
    return added.length ? "Found: " + added.map(row => row.label.replace(/ \(.*/, "").toLowerCase()).join(", ") : "";
  };
  // One invented pack: what each step of the work adds (LK-25).
  const captureSteps = [
    { phone: ["code"], phoneDone: false },
    { phone: ["code", "nutrition"], phoneDone: true },
    { phone: ["code", "nutrition"], phoneDone: true, food: { brand: "Invented Foods", size: "200 g" }, secondLook: true }
  ];
  const gapLine = food => "To save it, add: " + captureGaps(food).join(", ");
  // PK-09: what the Update saved food comparison proposes for the saved food.
  // The label's values, keeping what the label does not carry (SK-18); hydration never changes (DH-39).
  const captureUpdate = (food, saved) => ({ ...food, id: saved.id, aliases: saved.aliases,
    countsInHydration: saved.countsInHydration, ingredients: food.ingredients || saved.ingredients,
    code: food.code || saved.code });
  // MF-12/MF-18: Save to My Foods for a chat-read label opens the gap editor from the stored facts.
  // Null: not a label read, so the My Foods session starts as before.
  function captureSaveOffer(source, library) {
    const capture = source?.labelCapture || source?.capture;
    if (!capture?.label) return null;
    const saved = source.myFoodId != null && library.find(food => food.id === source.myFoodId);
    if (saved) return source.captureDifferent ? {food: {...capture.food}, existing: saved} : {saved};
    if (!captureGaps(capture.food).length && savedMatch(capture.food, library).kind === "ambiguous") return {ambiguous: true};
    return {food: {...capture.food}};
  }

  function canonicalBarcode(input) {
    const code = String(input ?? "").trim();
    if (!/^(?:[0-9]{8}|[0-9]{12,14})$/.test(code) || /^0+$/.test(code)) return "";
    const sum = [...code.slice(0, -1)].reverse().reduce((total, digit, index) => total + Number(digit) * (index % 2 ? 1 : 3), 0);
    return (10 - sum % 10) % 10 === Number(code.at(-1)) ? code.padStart(14, "0") : "";
  }

  function savedFoodFor(foods, food) {
    if (food.id) return foods.find(item => item.id === food.id);
    const code = canonicalBarcode(food.code);
    return code ? foods.find(item => canonicalBarcode(item.code) === code) : undefined;
  }

  function scaleFood(food, quantity, unit) {
    const ratio = quantity / Number(food.amount || 1);
    const result = { ...food, amount: quantity, unit };
    for (const [key] of nutrients) {
      if (food[key] != null) result[key] = Number((Number(food[key]) * ratio).toFixed(3));
    }
    return result;
  }

  function barcodeChatTurn(food, quantity, date, time, meal, saveFood, id, saved = false) {
    const proposalFood = {
      ...scaleFood(food, quantity, food.unit), id, source: saved ? "my_food" : "barcode",
      myFoodId: saved ? food.id : undefined, date, time, meal
    };
    delete proposalFood.code;
    delete proposalFood.webResult;
    delete proposalFood.sourceUrl;
    return [
      { role: "user", text: "Scanned barcode: " + food.name, date, time },
      { role: "assistant", text: "Scanned " + food.name + ". Review this item before saving.", date, time,
        proposal: { foods: [proposalFood], drinks: [], saveFood } }
    ];
  }

  const editableFields = ["name", "amount", "unit", "date", "time", "meal", ...nutrients.map(([key]) => key)];
  const logChanges = (before, after) => editableFields.filter(key => before[key] !== after[key]);
  const changedLogTarget = (food, rows) => {
    const current = rows.find(row => row.id === food.before?.id);
    return food.before && (!current || (current.version || 0) !== (food.before.version || 0) || logChanges(food.before, current).length);
  };

  function savedMeasure(unit) {
    const units = {
      g: ["weight", 1], kg: ["weight", 1000], ml: ["volume", 1], l: ["volume", 1000]
    };
    return units[unit?.toLowerCase()];
  }

  // DH-36, DH-38, DH-39, IR-15: a saved food that counts in hydration adds one linked drink with a volume portion.
  function fluidDrinkFor(saved, food, foodIndex = 0) {
    if (!saved || saved.countsInHydration !== true || !food) return null;
    const measure = savedMeasure(food.unit);
    if (measure?.[0] !== "volume" || !(Number(food.amount) > 0)) return null;
    const amount = Number(food.amount) * measure[1];
    return amount > 0 && amount <= 100000 ? { name: food.name, amount, date: food.date, time: food.time, foodIndex } : null;
  }
  // DH-39: a Not set food with a volume portion starts Off and offers the switch; Remember appears once it is On.
  function fluidCandidate(saved, food) {
    if (!saved || saved.countsInHydration != null || !food) return null;
    const measure = savedMeasure(food.unit);
    return measure?.[0] === "volume" && Number(food.amount) > 0 ? Number(food.amount) * measure[1] : null;
  }
  // DH-36: the switch changes only the proposal's drink row, never the food.
  function setProposalFluid(proposal, foodIndex, on, saved) {
    const current = (proposal.drinks || []).find(d => d.foodIndex === foodIndex);
    const stash = { ...(proposal.removedFluids || {}) };
    const drinks = (proposal.drinks || []).filter(d => d.foodIndex !== foodIndex);
    const food = proposal.foods[foodIndex];
    if (!on) {
      if (current) stash[foodIndex] = current;
      return { ...proposal, drinks, removedFluids: stash };
    }
    if (current) return proposal;
    // DH-36: Off is reversible; the removed row (or the saved food's own volume) comes back.
    const amount = fluidCandidate(saved, food);
    const back = stash[foodIndex] || (amount ? { name: food.name, amount, date: food.date, time: food.time, foodIndex } : null);
    delete stash[foodIndex];
    return { ...proposal, drinks: back ? [...drinks, back] : drinks, removedFluids: stash };
  }
  // OC-08: a drink linked to an earlier turn's food is its own "Added to hydration" row, never a blank turn.
  // DH-46..48: a drink saved in the Add drink sheet is a local chat turn; the sheet was the review.
  const clockLabel = time => String(time || "").padStart(5, "0");
  // The chosen time, or null when it is now (the minute the sheet opened or the minute of saving); an
  // earlier day always has a chosen time.
  const drinkChosenTime = (typed, drinkDate, today, now, opened = now) =>
    typed && (drinkDate !== today || ![now, opened].includes(clockLabel(typed))) ? clockLabel(typed) : null;
  // DH-10: a new drink's time starts as now on today; an earlier day asks for it.
  const newDrinkTime = (date, opened, now) => date === opened ? now : ""; // NC-19: opened is the day the sheet was opened on.
  const drinkTurnText = (drink, chosenTime) => number(drink.amount) + " mL " + drink.name + (chosenTime ? " at " + chosenTime : "");
  const drinkAction = (type, drink, change) => ({ type, drinkId: drink.id, item: drink.name + " · " + number(drink.amount) + " mL",
    title: type === "drink-edit" ? "Edit drink" : "Remove a drink", ...(change && { change, was: number(drink.amount) + " mL, " + drink.time }) });
  function drinkTurnMessages(drink, chosenTime, date, time) {
    return [
      { role: "user", text: drinkTurnText(drink, chosenTime), date, time },
      { role: "assistant", text: "", date, time, saved: { foods: [], drinks: [drink.id] },
        drinkTurn: { id: drink.id, name: drink.name, amount: drink.amount, date: drink.date } }
    ];
  }
  const otherDayLabel = (date, chatDay) => {
    if (!date || !chatDay || date === chatDay) return "";
    const day = new Date(date + "T12:00:00");
    return day.toLocaleDateString("en-GB", { weekday: "short" }) + " " + day.getDate() + " " + day.toLocaleDateString("en-US", { month: "short" });
  };
  function hydrationOutcome(drink, foodLog, today, opts = {}) {
    const food = drink.foodEntryId == null ? null : foodLog.find(entry => entry.id === drink.foodEntryId);
    const when = food && (food.date === drink.date ? food.time : food.date);
    const kind = /^(edited|updated)$/.test(opts.kind) ? "updated" : opts.kind === "removed" ? "removed" : "added";
    const title = { added: "Added to hydration", updated: "Updated drink", removed: "Removed from hydration" }[kind];
    const verb = { added: "Added to hydration", updated: "Updated drink", removed: "Removed from hydration" }[kind];
    const otherDay = otherDayLabel(drink.date, opts.chatDay);
    return { title, item: drink.name + " · " + number(drink.amount) + " mL" + (otherDay ? " · " + otherDay : ""),
      linked: kind === "removed" ? (food ? "The Food log entry stays" : null) : food ? "Linked to Food log: " + [food.name, food.meal, when].filter(Boolean).join(", ") : null,
      description: verb + ", " + drink.name + ", " + number(drink.amount) + " millilitres" + (food ? ", linked to Food log entry " + food.name : "") + (otherDay ? ", " + otherDay : "") };
  }

  function fluidProposal(saved, food) {
    const drink = fluidDrinkFor(saved, food);
    return { foods: [food], drinks: drink ? [drink] : [] };
  }

  // DH-35a: the app's own fluid test (no AI). Same small keyword lists as the native FluidNote.
  const alcoholWords = new Set(["alcohol", "alcoholic", "beer", "beers", "wine", "wines", "rum", "vodka", "whisky", "whiskey", "brandy",
    "liqueur", "sake", "gin", "tequila", "sherry", "cider", "champagne", "prosecco", "cocktail", "cocktails", "mojito", "margarita",
    "scotch", "bourbon", "lager", "ale", "stout", "mead", "toddy", "feni", "arrack", "cognac"]);
  const alcoholFree = ["non alcoholic", "nonalcoholic", "alcohol free", "alcoholfree", "zero alcohol", "0 0"];
  const nonFluidWords = new Set(["soup", "soups", "broth", "dal", "daal", "dhal", "kadhi", "curd", "yogurt", "yoghurt", "dahi",
    "ice", "cream", "icecream", "kulfi", "sorbet", "sambar", "rasam", "stew", "porridge"]);
  const fluidUnits = new Set(["glass", "glasses", "cup", "cups", "can", "cans", "bottle", "bottles"]);
  const foldName = name => String(name || "").normalize("NFD").replace(/\p{M}+/gu, "").toLowerCase().replace(/[^\p{L}\p{N}]+/gu, " ").trim();
  const alcoholNamed = name => {
    const said = " " + foldName(name) + " ";
    return !alcoholFree.some(marker => said.includes(" " + marker + " ")) && said.trim().split(" ").some(word => alcoholWords.has(word));
  };
  const nonFluidName = name => alcoholNamed(name) || foldName(name).split(" ").some(word => nonFluidWords.has(word));

  // What the browser preview opens with and what Reset demo restores: a week with a balance to show (DH-58),
  // the automatic goal with its activity credit (CG-07) and a drink the app added to a card (DH-35b). All invented.
  function showcase(state) {
    const goal = { year: String(Number(today.slice(0, 4)) - 30), sex: "Male", goal: "Maintain weight", weightKg: "", weightSaved: "",
      heightCm: "175", heightSaved: addDate(today, -20), calorieMode: "automatic", proteinMode: "automatic", strength: "one" };
    state.profile = { ...state.profile, ...goal };
    state.calorieFixture = "demo";
    state.calorieHistory = Object.fromEntries([2390, 2440, 2440, 2490, 2390, 2440].map((kcal, i) => [addDate(today, i - 6), kcal]));
    // Four days back stays unlogged, so the card reads 5 of 6 days.
    for (const [ago, eaten] of [[6, 2100], [5, 2600], [3, 1900], [2, 2300], [1, 2350]]) {
      const date = addDate(today, -ago);
      const rest = eaten - sum(state.foodLog.filter(food => food.date === date), "kcal");
      state.foodLog.push(entry(state.nextId++, { name: "Sample thali", amount: 1, unit: "plate", meal: "Lunch", time: "13:00", date,
        kcal: rest, p: Math.round(rest / 25), c: Math.round(rest / 8), f: Math.round(rest / 36) }));
    }
    // MP-81, MP-86, MP-88, MP-89: breakfast left out with its buttons, a short plan with Fill the gap and a long title.
    // Nothing is eaten yet today, so the meters alone show how far the plan is from the targets.
    state.foodLog = state.foodLog.filter(food => food.date !== today);
    state.mealPlan = { ...mergePlan({ slots: {}, chat: [] }, {
      lunch: { ...planSampleSlots.lunch, items: [...planSampleSlots.lunch.items,
        { name: "Jeera rice", portion: "1 bowl, 200 g", kcal: 400, p: 8, c: 76, f: 7, fiber: 2 }] },
      snack: { ...planSampleSlots.snack, title: "Roasted chana with a long invented title to show wrapping" },
      dinner: { ...planSampleSlots.dinner, items: [...planSampleSlots.dinner.items,
        { name: "Curd rice", portion: "1 small bowl", kcal: 300, p: 8, c: 50, f: 7, fiber: 1 }] }
    }, today, ["breakfast"]), undo: null, chat: [
      { role: "user", text: "I don't eat breakfast" },
      { role: "assistant", text: "Left breakfast out of today's plan.", offer: ["breakfast"], offerDay: today }] };
    const chat = state.chats.find(item => item.id === state.dayChat), text = "200 ml apple juice";
    const result = responseTo(text, [], chat, state);
    chat.messages.push({ role: "user", text, date: today, time: "11:00" }, { role: "assistant", date: today, time: "11:00",
      ...result, proposal: addMissingDrinks(result.proposal, { message: text, library: state.foods }) });
    return state;
  }

  // DH-54..57: the calories card's weekly balance over the six completed days. Null keeps the daily average.
  function weeklyBalance(days) {
    if (days.every(day => day.eaten == null)) return { empty: true, headline: "\u2014", coverage: "No data on completed days",
      spoken: "Weekly balance, no data on completed days" };
    const counted = days.filter(day => day.eaten != null && day.target > 0);
    if (!counted.length) return null;
    const total = key => counted.reduce((sum, day) => sum + Number(day[key]), 0);
    const eaten = Math.round(Math.round(total("eaten") * 1e6) / 1e6), target = total("target"), difference = eaten - target;
    const onTrack = 20 * Math.abs(difference) <= target, whole = value => value.toLocaleString("en-US");
    const side = difference < 0 ? "under" : "over", coverage = counted.length + " of " + days.length + " days";
    return { empty: false, eaten, target, days: counted.length, coverage,
      headline: onTrack ? "On track" : whole(Math.abs(difference)) + " " + side,
      amounts: whole(eaten) + " of " + whole(target) + " kcal",
      spoken: "Weekly balance, " + (onTrack ? "on track" : whole(Math.abs(difference)) + " kilocalories " + side) + ", " +
        whole(eaten) + " of " + whole(target) + " kilocalories, " + coverage };
  }

  // DH-35b the app adds to a proposed food chat card that left them out. Same word lists as the app.
  const millilitreUnits = new Set(["ml", "mls", "millilitre", "millilitres", "milliliter", "milliliters"]);
  const litreUnits = new Set(["l", "ls", "litre", "litres", "liter", "liters"]);
  const volumeUnit = unit => millilitreUnits.has(foldName(unit)) || litreUnits.has(foldName(unit));
  const drinkWords = new Set(["water", "pani", "paani", "juice", "milk", "doodh", "buttermilk", "chaas", "chhaas", "lassi", "tea",
    "chai", "coffee", "espresso", "latte", "cappuccino", "frappe", "soda", "cola", "coke", "pepsi", "lemonade", "sparkling",
    "sherbet", "sharbat", "shikanji", "jaljeera", "thandai", "smoothie", "shake", "milkshake", "drink", "kombucha", "electrolyte", "ors",
    "thumsup", "limca", "sprite", "fanta", "mirinda", "maaza", "frooti", "7up"]);
  const drinkPhrases = ["thums up", "7 up", "mountain dew", "appy fizz", "red bull"];
  const blockingWords = new Set(["oil", "ghee", "syrup", "sauce", "chutney", "dressing", "vinegar", "gravy", "curry", "concentrate",
    "condensed", "evaporated", "powder"]);
  const blockingPhrases = ["coconut milk", "lemon juice", "rose water"];
  const plainWaterNames = new Set(["water", "plain water", "drinking water", "mineral water", "warm water"]);
  const drinkRefusals = ["don't count", "dont count", "do not count", "no hydration", "not in hydration"];
  // A single listed word also matches with an "s" added.
  const listedWord = (word, test) => test(word) || word.endsWith("s") && test(word.slice(0, -1));
  const drinkName = name => {
    const said = " " + foldName(name) + " ", words = said.trim().split(" ");
    const has = phrase => said.includes(" " + phrase + " ");
    const blocked = words.some((word, i) => {
      // "Ice tea" and "ice coffee" are drinks, "tea ice cream" is not; "sweet lime juice" is mosambi.
      if (word === "lime" && words[i + 1] === "juice" && words[i - 1] !== "sweet") return true;
      if (word === "ice" && listedWord(words[i + 1] || "", next => next === "tea" || next === "coffee")) return false;
      return listedWord(word, w => blockingWords.has(w) || nonFluidWords.has(w));
    }) || blockingPhrases.some(has);
    return !blocked && !alcoholNamed(name) && (words.some(word => listedWord(word, w => drinkWords.has(w))) || drinkPhrases.some(has));
  };
  const sameDrinkName = (a, b) => {
    const first = foldName(a).split(" ").filter(Boolean), second = foldName(b).split(" ").filter(Boolean);
    return first.length > 0 && second.length > 0 &&
      (first.every(word => second.includes(word)) || second.every(word => first.includes(word)));
  };
  function addMissingDrinks(proposal, { message = "", library = [], replaced = null } = {}) {
    const said = String(message).toLowerCase().replace(/[\u2018\u2019]/g, "'");
    if (!proposal?.foods || drinkRefusals.some(phrase => said.includes(phrase))) return proposal;
    const drinks = proposal.drinks || [];
    const leftOut = new Set((replaced?.foods || []).filter((food, i) => volumeUnit(food.unit) &&
      !(replaced.drinks || []).some(d => d.foodIndex === i)).map(food => foldName(food.name)));
    let wanted = proposal.foods.flatMap((food, foodIndex) => {
      const unit = foldName(food.unit);
      const ml = millilitreUnits.has(unit) ? Number(food.amount) : litreUnits.has(unit) ? Number(food.amount) * 1000 : 0;
      const counts = library.find(item => item.id === food.myFoodId)?.countsInHydration;
      const add = ml > 0 && ml <= 100000 && !food.before && !drinks.some(d => d.foodIndex === foodIndex) &&
        !proposal.removedFluids?.[foodIndex] && !alcoholNamed(food.name) && (counts ?? drinkName(food.name)) &&
        !leftOut.has(foldName(food.name));
      return add ? [{ name: food.name, amount: ml, date: food.date, time: food.time, foodIndex,
        plainWater: plainWaterNames.has(foldName(food.name)) }] : [];
    });
    // One row already there covers one food; a name match is taken before a volume match.
    const free = drinks.filter(d => d.foodIndex == null || !proposal.foods[d.foodIndex]);
    const cover = same => {
      wanted = wanted.filter(food => {
        const index = free.findIndex(row => same(food, row));
        if (index >= 0) free.splice(index, 1);
        return index < 0;
      });
    };
    cover((food, row) => sameDrinkName(food.name, row.name));
    cover((food, row) => !(row.plainWater ?? plainWaterNames.has(foldName(row.name))) && Math.abs(Number(row.amount) - food.amount) < 0.001);
    return wanted.length ? { ...proposal, drinks: [...drinks, ...wanted] } : proposal;
  }
  const NOT_COUNTED_NOTE = "Not counted in hydration: no amount given";
  function fluidNoteApplies(food, saved, hasDrinkRow, switchedOff) {
    if (!food || hasDrinkRow || switchedOff) return false;
    // DH-35b: an amount in mL or L was given, so the note would be wrong.
    if (volumeUnit(food.unit) || nonFluidName(food.name)) return false;
    if (saved && saved.countsInHydration === false) return false;
    const savedOnNoVolume = saved && saved.countsInHydration === true && !fluidDrinkFor(saved, food);
    return Boolean(savedOnNoVolume || fluidUnits.has(String(food.unit || "").toLowerCase()));
  }
  // DH-35a: Add amount validates as DH-10 and adds the linked drink row to the proposal.
  function addProposalAmount(proposal, foodIndex, input) {
    const food = proposal.foods[foodIndex];
    if (!food || !validDrink(input)) return { reason: "Enter an amount greater than 0 and at most 100,000 mL.", proposal };
    const drink = { name: food.name, amount: amount(input), date: food.date, time: food.time, foodIndex };
    return { reason: "", proposal: { ...proposal, drinks: [...(proposal.drinks || []).filter(d => d.foodIndex !== foodIndex), drink] } };
  }
  function needsSavedEquivalent(food, unit) {
    const requested = savedMeasure(unit)?.[0];
    return Boolean(requested && savedMeasure(food.unit)?.[0] !== requested &&
      !(Number(food.equivalent) > 0 && savedMeasure(food.equivalentUnit)?.[0] === requested));
  }

  function packagedAmount(food) {
    const size = /^([0-9]+(?:\.[0-9]+)?)\s*(g|kg|ml|l)$/i.exec(food.size?.trim() || "");
    if (size) {
      const unit = size[2].toLowerCase();
      if (unit === food.unit.toLowerCase()) return Number(size[1]);
      if (unit === "kg" && food.unit === "g" || unit === "l" && food.unit.toLowerCase() === "ml") return Number(size[1]) * 1000;
    }
    return food.amount || 100;
  }

  const validDate = value => {
    if (!/^\d{4}-\d{2}-\d{2}$/.test(value || "") || value > today) return false;
    const date = new Date(value + "T12:00:00Z");
    return Number.isFinite(+date) && date.toISOString().slice(0, 10) === value;
  };
  const value = input => String(input ?? "").trim();
  // UC-31: one reader for a typed amount: a decimal point or comma and Indian digits; no sign, exponent or second separator.
  const digitZeros = [0x966, 0x9E6, 0xA66, 0xAE6, 0xB66, 0xBE6, 0xC66, 0xCE6, 0xD66, 0x6F0];
  const latinDigits = text => text.replace(/[\u06F0-\u0D6F]/g, c => {
    const zero = digitZeros.find(z => c.charCodeAt(0) >= z && c.charCodeAt(0) <= z + 9);
    return zero === undefined ? c : String(c.charCodeAt(0) - zero);
  });
  const amount = input => {
    const typed = latinDigits(value(input));
    if (!typed) return 0;
    return /^(?:[0-9]+(?:[.,][0-9]*)?|[.,][0-9]+)$/.test(typed) ? Number(typed.replace(",", ".")) : NaN;
  };
  /** UC-31: a target counts whole things; null when the text is no whole number. */
  const wholeNumber = input => {
    const n = value(input) && !/[.,][0-9]{3,}$/.test(latinDigits(value(input))) ? amount(input) : NaN;
    return Number.isInteger(n) ? n : null;
  };
  const isPositive = input => Number.isFinite(amount(input)) && amount(input) > 0;
  // BC-05 / LK-27: the same gate drives the preview button and dispatch.
  function packagedReviewReason(food, quantity, date, time) {
    if (foodEditorBlockReason(food)) return "Complete the required product details.";
    if (!isPositive(quantity)) return "Enter an amount eaten above 0, up to 100,000.";
    const scaled = scaleFood(food, amount(quantity), food.unit);
    if (nutrients.some(([key,,,max]) => scaled[key] != null &&
        (!Number.isFinite(scaled[key]) || scaled[key] < 0 || scaled[key] > max)))
      return "Nutrition exceeds supported limits. Check the amount eaten.";
    if (!validDate(date)) return "Choose today or an earlier food date.";
    if (time && !/^(?:[01]?\d|2[0-3]):[0-5]\d$/.test(time)) return "Enter a valid time (HH:mm), or leave it blank.";
    return "";
  }
  // LK-27: share the preview's save gate between the rendered control and dispatch.
  function foodEditorBlockReason(food, requestedEquivalent) {
    if (!value(food.name)) return "Enter a food name.";
    if (!isPositive(food.amount) || !value(food.unit)) return "Enter a positive reference portion and unit.";
    for (const [key, label, , max] of nutrients) {
      const raw = value(food[key]);
      if (!raw) {
        if (["kcal", "p", "c", "f"].includes(key)) return "Enter " + label.toLowerCase() + " for the reference portion.";
        continue;
      }
      if (!Number.isFinite(amount(raw)) || amount(raw) < 0 || amount(raw) > max)
        return label + " is outside the supported range.";
    }
    if ((value(food.equivalent) || value(food.equivalentUnit)) &&
        (!isPositive(food.equivalent) || !/^(g|ml)$/i.test(value(food.equivalentUnit))))
      return "Enter an equivalent amount in g or mL.";
    if (requestedEquivalent && needsSavedEquivalent(food, requestedEquivalent))
      return "Enter an equivalent in the requested measure.";
    return "";
  }
  // CF-02/10, LK-27: same gate for the visible reason and the edit dispatch.
  function entryEditReason(food) {
    if (!value(food.name)) return "Enter a food name.";
    if (!validDate(food.date)) return "Choose a valid food date today or earlier.";
    if (!isPositive(food.amount)) return "Enter a quantity above 0, up to 100,000.";
    if (!value(food.unit)) return "Enter a unit.";
    if (!loggedTime(food.time)) return "Enter a valid time (HH:mm).";
    for (const [key, label, , max] of nutrients) {
      const raw = value(food[key]);
      if (!raw) {
        if (["kcal", "p", "c", "f"].includes(key)) return "Enter " + label.toLowerCase() + ". Zero is allowed.";
      } else if (!Number.isFinite(amount(raw)) || amount(raw) < 0 || amount(raw) > max) {
        return "Enter a supported " + label.toLowerCase() + " value.";
      }
    }
    return "";
  }
  function planningRequest(text) {
    return /^plan (?:today['’]s meals|the rest of today|(?:my )?meals(?: for)? (?:today|tomorrow)|tomorrow['’]s meals)[.!]?$/i.test(String(text||"").trim());
  }
  // MP-73: a food chosen from My Foods or entered by hand becomes a local chat turn, no AI.
  // MP-73, LK-10: every local logging reply is one quiet done-line; the proposal card is the review.
  const chosenFoodReplies={my_food:"From My Foods",manual:"Entered by you"};
  const localReplyLines=["From My Foods","Entered by you","From your meal plan","Read from label"];
  // Old stored sentences draw as the new line (display only).
  // LK-66/67: true once for a message that arrives after its chat was first drawn.
  function turnEntering(seen, chat, index) {
    if (index == null) return false;
    const last = seen.get(chat);
    if (last === undefined) { seen.set(chat, { max: index, settled: false }); queueMicrotask?.(() => { const entry = seen.get(chat); if (entry) entry.settled = true; }); return false; }
    if (!last.settled) { last.max = Math.max(last.max, index); return false; }
    if (index <= last.max) return false;
    last.max = index;
    return true;
  }
  // LK-71: the backdrop fades as the photo is dragged; past a third of the screen it closes.
  const viewerBackdrop = (drag, height) => Math.max(0, Math.min(1, 1 - Math.abs(drag) / height));
  const viewerDismisses = (drag, height) => Math.abs(drag) > height / 3;
  // LK-69: true once for a row id that appears after its list was first drawn.
  // LK-63, LK-80: the celebration's twelve dots, as unit offsets from the centre.
  function celebrationDots(count = 12) {
    return Array.from({ length: count }, (_, i) => {
      const angle = 2 * Math.PI * i / count, reach = i % 2 ? 0.7 : 1;
      return [Math.cos(angle) * reach, Math.sin(angle) * reach];
    });
  }
  // A moment that plays once on this device; a redraw or a second visit does not replay it.
  function claimMoment(store, moment) {
    const key = "ahaarly-moment-" + moment;
    try { if (store.getItem(key)) return false; store.setItem(key, "1"); return true; } catch { return false; }
  }
  // LK-81: where a meter's fill starts: 0 the first time, the old width after, null when it stays.
  function meterFrom(widths, key, width) {
    const before = widths.get(key);
    widths.set(key, width);
    if (before === undefined) return width > 0 ? 0 : null;
    return before === width ? null : before;
  }
  // LK-80: the ring sweeps only when credits rise; a drop, the first value and reduced motion move at once.
  function creditsSweeps(from, to, motion) {
    return Boolean(motion) && from != null && to != null && to > from;
  }
  // LK-80: one small horizontal shake, 3 cycles of 4px that settle back to the start.
  function shakeFrames(amplitude = 4, cycles = 3, steps = 12) {
    return Array.from({ length: steps + 1 }, (_, i) => {
      const t = i / steps;
      const x = amplitude * Math.sin(2 * Math.PI * cycles * t) * (1 - t);
      return { translate: (Math.abs(x) < 1e-9 ? 0 : Math.round(x * 100) / 100) + "px 0" };
    });
  }
  // LK-73: the filled bookmark fades in only when this row was drawn outlined before.
  function glyphFilling(drawn, key, name) {
    const before = drawn.get(key);
    drawn.set(key, name);
    return name === "saved-food-done" && before === "saved-food";
  }
  function rowEntering(seen, list, id) {
    let entry = seen.get(list);
    if (!entry) {
      entry = { ids: new Set(), settled: false };
      seen.set(list, entry);
      queueMicrotask?.(() => { entry.settled = true; });
    }
    const known = entry.ids.has(id);
    entry.ids.add(id);
    return entry.settled && !known;
  }
  // LK-60: the first photo of the user message that started the turn, while the message keeps it.
  function turnPhoto(messages, index) {
    for (let i = index - 1; i >= 0; i--) if (messages[i]?.role === "user") return (messages[i].photos || [])[0] || null;
    return null;
  }
  function mealPhoto(chats, foodId) {
    for (const chat of chats || []) {
      const messages = chat.messages || [];
      const index = messages.findIndex(m => [...(m.saved?.foods || []), ...(m.proposal?.foods || []).map(f => f.id)].includes(foodId));
      if (index >= 0) return turnPhoto(messages, index);
    }
    return null;
  }
  function localDoneLine(m) {
    if (!m || m.role !== "assistant" || typeof m.text !== "string") return null;
    const line = m.text.replace(/\. Review before saving\.$/, "");
    return localReplyLines.includes(line) && (line === m.text || line + ". Review before saving." === m.text) ? line : null;
  }
  function chosenFoodText(food) {
    const quantity=Number(food.amount);
    const shown=Number.isFinite(quantity)?String(Number(quantity.toFixed(2))):String(food.amount??"");
    return [shown,food.unit,food.name].map(part=>String(part??"").trim()).filter(Boolean).join(" ");
  }
  // DH-38, FU-04: each proposed food with no linked drink gets one when its saved food counts in hydration.
  function savedFluidDrinks(library, foods, drinks = []) {
    return foods.map((food, index) => drinks.some(d => d.foodIndex === index) ? null
      : fluidDrinkFor(library.find(item => item.id === food.myFoodId), food, index)).filter(Boolean);
  }
  function chosenFoodChatTurn(food, date, time, library = []) {
    const source=food.source==="my_food"?"my_food":"manual";
    const proposalFood={...food,source,date:food.date||date,time:food.time||time,meal:food.meal||"Other"};
    return [
      // CF-22: Select food says the name only, because the amount can change on the card.
      { role: "user", text: source === "my_food" ? value(food.name) : chosenFoodText(proposalFood), date, time },
      { role: "assistant", text: chosenFoodReplies[source], date, time,
        proposal: { foods: [proposalFood], drinks: savedFluidDrinks(library, [proposalFood]) } }
    ];
  }

  // LK-53: the same pull, release and bump rules as the app's EdgeBouncePolicy.
  const edgePull=(offset,delta,max)=>{
    if(max<=0||!delta)return offset;
    const resistance=Math.min(1,Math.max(0,1-Math.abs(offset)/max))*0.5;
    return Math.min(max,Math.max(-max,offset+delta*resistance));
  };
  const edgeRelease=(offset,delta)=>!offset||!delta||Math.sign(offset)===Math.sign(delta)?offset:Math.abs(delta)>=Math.abs(offset)?0:offset+delta;

  // MP-60..69: one fixed plan (state.mealPlan) edited by a small planner chat, never a chat card.
  const planSlotIds=["breakfast","lunch","snack","dinner"];
  const planSlotLabel=id=>preferenceCatalog.mealSlots[id]||id;
  const planSlots=profile=>planSlotIds.filter(id=>(Array.isArray(profile?.mealSlots)?profile.mealSlots:planSlotIds).includes(id));
  const planItemsTotal=(items,key)=>(items||[]).reduce((sum,i)=>sum+Number(i[key]||0),0);
  const planDayTotal=(plan,slots,key)=>slots.reduce((sum,id)=>sum+planItemsTotal(plan.slots?.[id]?.items,key),0);
  const planSampleSlots={
    breakfast:{title:"Oats and banana",items:[{name:"Rolled oats",portion:"1 bowl, 40 g dry",kcal:150,p:5,c:27,f:3,fiber:4},{name:"Banana",portion:"1 medium",kcal:105,p:1,c:27,f:0,fiber:3},{name:"Curd",portion:"1 small bowl",kcal:95,p:5,c:7,f:5,fiber:0}]},
    lunch:{title:"Dal, roti and salad",items:[{name:"Dal tadka",portion:"1 bowl, 250 g",kcal:210,p:11,c:27,f:7,fiber:7},{name:"Roti",portion:"2 rotis",kcal:240,p:8,c:44,f:4,fiber:6},{name:"Cucumber salad",portion:"1 plate",kcal:45,p:2,c:9,f:0,fiber:2}]},
    snack:{title:"Roasted chana",items:[{name:"Roasted chana",portion:"1 handful, 30 g",kcal:110,p:6,c:18,f:2,fiber:5}]},
    dinner:{title:"Paneer and vegetables",items:[{name:"Paneer bhurji",portion:"1 portion, 120 g",kcal:330,p:21,c:8,f:24,fiber:2},{name:"Roti",portion:"2 rotis",kcal:240,p:8,c:44,f:4,fiber:6},{name:"Mixed vegetables",portion:"1 bowl",kcal:90,p:3,c:14,f:3,fiber:5}]}
  };
  const planLighterDinner={title:"Moong dal khichdi",items:[{name:"Moong dal khichdi",portion:"1 bowl, 300 g",kcal:300,p:13,c:49,f:6,fiber:7},{name:"Curd",portion:"1 small bowl",kcal:95,p:5,c:7,f:5,fiber:0}]};
  // MP-82..86: the app's own check of a plan against today's targets, the same rules as the app.
  const planMainMeals=["breakfast","lunch","dinner"];
  function planCalorieBand(target,sex,easing){
    const floor=Math.max(String(sex||"").toLowerCase()==="male"?1500:1200,target-500);
    return target<floor?[floor,floor+100]:[Math.max(target-(easing?300:100),floor),target+100];
  }
  // [logged] is today's confirmed food: its slots and its totals, null when not completely known.
  function planCheck(plan,slots,skipped,targets,logged={}){
    const done=logged.slots||[];
    if(slots.length<2)return null;
    const toCome=slots.filter(id=>!done.includes(id)&&!skipped.includes(id));
    if(!toCome.length||toCome.some(id=>!plan.slots?.[id]?.items?.length))return null;
    const planned=slots.filter(id=>!done.includes(id)).flatMap(id=>plan.slots?.[id]?.items||[]);
    const line=(target,eaten,key,band)=>{
      if(!(target>0)||eaten===null)return null;
      const total=Math.round((eaten||0)+planItemsTotal(planned,key)),[least,most]=band(eaten||0),
        passes=key==="p"?total>=target&&20*total<=23*target:total>=least&&total<=most;
      return {total,least,most,passes,short:!passes&&total<least,over:!passes&&total>=least};
    };
    const kcal=line(targets.calories,logged.calories,"kcal",eaten=>{
      const [least,most]=planCalorieBand(targets.calories,targets.sex,targets.easing);
      return [least,Math.max(most,Math.round(eaten)+300*toCome.filter(id=>planMainMeals.includes(id)).length)];
    });
    const p=line(targets.protein,logged.protein,"p",()=>[targets.protein,Math.floor(23*targets.protein/20)]);
    return kcal||p?{kcal,p}:null;
  }
  function planCanFill(plan,slots,skipped,targets,logged){
    const check=planCheck(plan,slots,skipped,targets,logged);
    if(!check)return false;
    const lines=[check.kcal,check.p].filter(Boolean);
    return lines.some(l=>l.short)&&!lines.some(l=>l.over);
  }
  const planSkipped=(plan,day=today)=>plan?.skippedOn===day?(plan.skipped||[]).filter(id=>!plan.slots?.[id]?.items?.length):[];
  // MP-85: a canned fix adds one believable item to the snack, or to the last planned meal without one.
  function planFill(plan,slots,targets,logged={},without=""){
    const skipped=planSkipped(plan),check=planCheck(plan,slots,skipped,targets,logged);
    if(!check)return {};
    const open=slots.filter(id=>!(logged.slots||[]).includes(id)&&plan.slots?.[id]?.items?.length);
    const id=open.includes("snack")?"snack":open.at(-1);
    if(!id)return {};
    const kcal=check.kcal?.short?(targets.calories-check.kcal.total):0,p=check.p?.short?targets.protein-check.p.total+2:0;
    if(!kcal&&!p)return {};
    // Without dairy the canned answer can only manage part of it: the plan stays short.
    const share=without?0.25:1,add=Math.round((kcal||p*10)*share),protein=Math.round(p*share);
    const item=without?{name:"Roasted peanuts",portion:"1 small handful"}:{name:"Paneer and fruit bowl",portion:"1 bowl"};
    const meal=plan.slots[id];
    return {[id]:{title:meal.title,items:[...meal.items,{...item,kcal:add,p:protein,c:Math.round(add/10),f:Math.round(add/30),fiber:3}]}};
  }
  // MP-31: a day with every planned meal filled, or skipped today, is never planned under the floor. The app sends
  // such a plan back once; the canned fix fills the snack, or the last planned meal, up to the floor.
  function planFloorFill(current,turn,slots,targets){
    const merged=mergePlan(current,turn.changes,today,turn.skipped),skipped=planSkipped(merged);
    const filled=slots.filter(id=>merged.slots[id]?.items?.length);
    if(!filled.length||slots.some(id=>!filled.includes(id)&&!skipped.includes(id)))return turn;
    const target=Number(targets.calories)||0;
    const floor=Math.max(String(targets.sex||"").toLowerCase()==="male"?1500:1200,target-500);
    const gap=Math.ceil(floor-planDayTotal(merged,filled,"kcal"));
    if(gap<=0)return turn;
    const id=filled.includes("snack")?"snack":filled.at(-1),meal=merged.slots[id];
    return {...turn,reply:"This is the lightest day I can plan for you.",changes:{...turn.changes,[id]:{title:meal.title,
      items:[...meal.items,{name:"Curd rice",portion:"1 bowl",kcal:gap,p:Math.round(gap/35),c:Math.round(gap/7),f:Math.round(gap/40),fiber:1}]}}};
  }
  // MP-80: the list and the table agree. A planned meal marked skipped and not given items is emptied (and marked
  // Updated only if it had some); one given items is not skipped; a meal I do not plan is ignored.
  function planAgreed(turn,plan,slots){
    const changes={...turn.changes};
    const skipped=[...new Set(turn.skipped||[])].filter(id=>slots.includes(id)&&!changes[id]?.items?.length);
    for(const id of skipped)changes[id]||={title:"",items:[]};
    const updated=Object.keys(changes).filter(id=>!(skipped.includes(id)&&!plan?.slots?.[id]?.items?.length));
    return {...turn,changes,skipped,updated};
  }
  // MP-80, MP-81: buttons under a reply, once per meal, and not again after Just today.
  function planOffer(plan,slots,day=today){
    const offered=(slots||[]).filter(id=>!(plan.declinedOn===day&&(plan.declined||[]).includes(id)));
    return offered.length?{offer:offered,offerDay:day}:{};
  }
  function planAnswer(plan,slot,justToday,day=today){
    return {...plan,chat:plan.chat.map(m=>m.offer?{...m,offer:m.offer.filter(id=>id!==slot)}:m),
      ...(justToday?{declined:[...(plan.declinedOn===day?plan.declined||[]:[]),slot],declinedOn:day}:{})};
  }
  // Canned planner turn: one short reply plus only the slots that change (MP-63). With [context] (the
  // stored plan, today's targets and what is logged) the answer is checked and fixed once, as the app does.
  function plannerTurn(text,slots,context){
    const lower=String(text||"").toLowerCase();
    const negated=!/lose weight|fasting|\bfast\b/.test(lower)&&
      lower.match(/(?:don't|dont|do not|won't|will not|not having|skip(?:ping)?|\bno)\b[^.?!]*?\b(breakfast|lunch|snack|dinner)\b/);
    const filled=(turn,without)=>{
      if(!context?.targets)return turn;
      // MP-83: a day asked for lighter is not checked against the targets; the floor still applies.
      if(!/lighter|light day/.test(lower)){
        const merged=mergePlan(context.plan,turn.changes,today,turn.skipped);
        turn={...turn,changes:{...turn.changes,...planFill(merged,slots,context.targets,context.logged,without)}};
      }
      return planFloorFill(context.plan,turn,slots,context.targets);
    };
    if(negated&&slots.includes(negated[1])){
      const id=negated[1];
      const others=Object.fromEntries(slots.filter(other=>other!==id).map(other=>[other,context?.plan?.slots?.[other]||planSampleSlots[other]]));
      return filled({reply:"Left "+id+" out and made the other meals bigger.",changes:{...others,[id]:{title:"",items:[]}},skipped:[id]});
    }
    if(lower.startsWith("fill the gap")){
      const without=/dairy|vegan/.test(lower);
      const changes=context?planFill(context.plan,slots,context.targets,context.logged,without?"dairy":""):{};
      return {reply:!Object.keys(changes).length?"The plan already meets your targets."
        :without?"Without dairy I couldn't reach your targets.":"Added to your plan to meet your targets.",changes};
    }
    const named=slots.filter(id=>lower.includes(id));
    if(named.length&&/swap|change|lighter|replace|instead|different/.test(lower)){
      const id=named[0];
      const change=id==="dinner"?planLighterDinner:{...planSampleSlots[id],title:planSampleSlots[id].title+" (lighter)",items:planSampleSlots[id].items.slice(0,2)};
      return filled({reply:"Swapped "+id+" for a lighter option.",changes:{[id]:change}});
    }
    if(named.length&&/protein/.test(lower)){
      const id=named[0],base=planSampleSlots[id];
      return {reply:"Added more protein to "+id+".",changes:{[id]:{title:base.title+" with curd",items:[...base.items,{name:"Hung curd",portion:"1 small bowl, 100 g",kcal:100,p:10,c:4,f:5,fiber:0}]}}};
    }
    if(named.length&&/^plan /.test(lower))return {reply:"Planned "+named[0]+".",changes:{[named[0]]:planSampleSlots[named[0]]}};
    if(/clear|remove/.test(lower)&&named.length)return {reply:"Cleared "+named[0]+".",changes:{[named[0]]:{title:"",items:[]}}};
    return filled({reply:"Here is a plan for your meals, fitted to your targets.",changes:Object.fromEntries(slots.map(id=>[id,planSampleSlots[id]]))});
  }
  // MP-75, MP-77: a change stamps the planned-on date and keeps the previous plan as one undo level.
  const planSnapshot=plan=>({slots:{...(plan?.slots||{})},plannedOn:plan?.plannedOn??null,
    skipped:plan?.skipped||[],skippedOn:plan?.skippedOn??null});
  function mergePlan(plan,changes,stamp=today,skip=[]){
    const next={...(plan||{}),slots:{...(plan?.slots||{})},plannedOn:stamp||plan?.plannedOn||null,undo:planSnapshot(plan)};
    for(const [id,change] of Object.entries(changes)){
      if(!planSlotIds.includes(id))continue;
      if(change.items.length)next.slots[id]={title:change.title,items:change.items.map(i=>({...i}))};
      else delete next.slots[id];
    }
    // MP-80: remembered for this food day, until the meal has items.
    if(stamp){
      const skipped=[...new Set([...planSkipped(plan,stamp),...skip])].filter(id=>!next.slots[id]);
      next.skipped=skipped;next.skippedOn=skipped.length?stamp:null;
    }
    return next;
  }
  // MP-76: edit one item by hand. The amount scales every nutrient and the portion text stays honest.
  const planScales=[0.5,0.75,1,1.5,2];
  const planScaleLabel=scale=>({0.5:"0.5×",0.75:"0.75×",1:"1×",1.5:"1.5×",2:"2×"}[scale]||scale+"×");
  function planScaledItem(item,scale,portion){
    const text=String(portion??"").trim().slice(0,60);
    const label=text&&text!==item.portion?text:scale===1?item.portion
      :(planScaleLabel(scale).replace("×","")+" × "+item.portion.replace(/^[0-9.½¾ ]+ × /,"")).slice(0,60);
    const k=["kcal","p","c","f","fiber"];
    return {...item,portion:label,...Object.fromEntries(k.map(key=>[key,Number(item[key]||0)*scale]))};
  }
  function planEditItem(plan,slot,index,portion,scale){
    const meal=plan?.slots?.[slot];
    if(!meal?.items?.[index])return plan;
    const items=meal.items.map((item,i)=>i===index?planScaledItem(item,scale,portion):item);
    return {...plan,slots:{...plan.slots,[slot]:{...meal,items}},undo:planSnapshot(plan)};
  }
  function planRemoveItem(plan,slot,index){
    const meal=plan?.slots?.[slot];
    if(!meal?.items?.[index])return plan;
    const items=meal.items.filter((_,i)=>i!==index);
    const slots={...plan.slots};
    if(items.length)slots[slot]={...meal,items};else delete slots[slot];
    return {...plan,slots,undo:planSnapshot(plan)};
  }
  function planUndo(plan){
    if(!plan?.undo)return plan;
    return {...plan,slots:{...plan.undo.slots},plannedOn:plan.undo.plannedOn,skipped:plan.undo.skipped||[],
      skippedOn:plan.undo.skippedOn??null,undo:null};
  }
  const planStale=(plan,slots,day=today)=>slots.some(id=>plan?.slots?.[id]?.items?.length)&&plan.plannedOn!==day;
  // MP-74: the day summary, tab detail lines, the meal's macro line and chips that follow the selected meal.
  const planNumber=value=>Math.round(value).toLocaleString("en-US");
  function planSummary(plan,slots,profile){
    const meter=(label,value,target,unit)=>({label,
      text:planNumber(value)+(target?" of "+planNumber(target):"")+" "+unit,
      share:target?Math.min(100,Math.round(value/target*100)):null});
    return {meters:[meter("Calories",planDayTotal(plan,slots,"kcal"),Number(profile?.calories)||0,"kcal"),
      meter("Protein",planDayTotal(plan,slots,"p"),Number(profile?.protein)||0,"g")]};
  }
  const planMacroLine=items=>planNumber(planItemsTotal(items,"p"))+" g protein · "+
    planNumber(planItemsTotal(items,"c"))+" g carbs · "+planNumber(planItemsTotal(items,"f"))+" g fat";
  function planTabDetail(state,plan,slot){
    const entry=plan.slots?.[slot];
    if(!entry?.items?.length)return {detail:"",state:"empty",spoken:"empty"};
    const kcal=planNumber(planItemsTotal(entry.items,"kcal"))+" kcal";
    const projected=planSlotProjection(state,slot).state;
    if(projected==="logged")return {detail:"Logged",state:"logged",spoken:kcal+", logged"};
    if(projected==="pending")return {detail:"Pending",state:"pending",spoken:kcal+", pending"};
    return {detail:kcal,state:"planned",spoken:kcal};
  }
  // MP-86: Fill the gap leads when the plan is complete and short.
  function planPrompts(plan,slots,slot,day,fillGap=false){
    const chips=planUsualPrompts(plan,slots,slot,day);
    return fillGap&&slots.some(id=>plan.slots?.[id]?.items?.length)?["Fill the gap",...chips]:chips;
  }
  function planUsualPrompts(plan,slots,slot,day){
    const meal=planSlotLabel(slot).toLowerCase();
    if(!slots.some(id=>plan.slots?.[id]?.items?.length))return ["Plan my day"];
    if(!plan.slots?.[slot]?.items?.length)return ["Plan my day","Plan "+meal];
    if(day&&planStale(plan,slots,day))return ["Plan my day","Swap "+meal+" for something lighter"];
    return ["Swap "+meal+" for something lighter","More protein at "+meal];
  }
  const planLink=(chat,slot)=>({chatId:chat.id,planId:"tab",date:today,slot:planSlotLabel(slot)});
  const planTodayChat=state=>state.chats.find(c=>c.date===today)||null;
  // MP-66: Review pending / Logged are projected from linked rows, no stored flag.
  function planSlotProjection(state,slot){
    const chat=planTodayChat(state);
    if(!chat)return {state:"available",reviewIndex:-1};
    const link=planLink(chat,slot);
    if(state.foodLog.some(f=>sameFixtureLink(f.fixturePlanLink,link)&&f.date===today&&f.meal===link.slot))return {state:"logged",reviewIndex:-1};
    const reviewIndex=chat.messages.findIndex(m=>m.proposal&&!m.proposal.resolution&&sameFixtureLink(m.proposal.planLink,link)&&m.proposal.foods.length>0);
    return {state:reviewIndex>=0?"pending":"available",reviewIndex};
  }
  const planSlotTime={breakfast:"08:15",lunch:"13:05",snack:"16:30",dinner:"19:30"};
  function planSlotProposal(state,slot){
    const chat=planTodayChat(state);
    const entry=state.mealPlan?.slots?.[slot];
    if(!chat||!entry?.items.length)return null;
    const link=planLink(chat,slot);
    return {text:"Had "+planSlotLabel(slot).toLowerCase()+" as planned: "+entry.items.map(i=>i.name.toLowerCase()).join(", "),
      proposal:{planLink:link,fromPlan:true,drinks:[],foods:entry.items.map(i=>({name:i.name+" ("+i.portion+")",amount:1,unit:"serving",meal:link.slot,date:today,time:planSlotTime[slot],
        kcal:i.kcal,p:i.p,c:i.c,f:i.f,fiber:i.fiber}))}};
  }
  function stepsProjection(settings,mode,read,checking=false) {
    if(!settings.steps||mode==="health-unavailable")return {value:null,detail:""};
    if(read?.date===today)return {value:read.value,detail:read.detail||"",failed:!!read.failed};
    if(checking||mode==="offline")return {value:null,detail:""};
    return {value:5930,detail:""};
  }
  function finishStepsFixture(mode,previous,allowed=true) {
    if(!allowed||mode==="health-unavailable")return {date:today,value:null,detail:"Steps access unavailable.",failed:true};
    if(mode==="offline"||mode==="steps-refresh-failure")return {date:today,value:previous??null,detail:previous!=null?"Couldn't refresh steps. Last known count shown.":"Couldn't refresh steps. Try again.",failed:true};
    if(mode==="steps-refresh-empty")return {date:today,value:null,detail:"No step data received."};
    const value=mode==="steps-refresh-updated"?6450:5930;
    return {date:today,value,detail:value===previous?"Steps unchanged in Health Connect.":"Steps updated."};
  }
  // Stable IDs mirror PreferenceCatalog; never drop unknown IDs on edit.
  const preferenceCatalog={
    allergies:{peanuts:"Peanuts",tree_nuts:"Tree nuts",milk:"Milk",egg:"Egg",fish:"Fish",shellfish:"Shellfish",molluscs:"Molluscs",gluten:"Wheat or gluten",soy:"Soy",sesame:"Sesame",mustard:"Mustard",celery:"Celery",lupin:"Lupin",sulphites:"Sulphites",other:"Other"},
    diet:{none:"No restriction",vegetarian:"Vegetarian",eggetarian:"Eggetarian",vegan:"Vegan",pescatarian:"Pescatarian",jain:"Jain"},
    addOns:{halal:"Halal",no_beef:"No beef",no_pork:"No pork",no_alcohol:"No alcohol"},
    focus:{high_protein:"High protein",high_fiber:"High fiber",low_fat:"Low fat",low_sugar:"Low sugar",low_sodium:"Low sodium",whole_foods:"Whole foods"},
    mealSlots:{breakfast:"Breakfast",lunch:"Lunch",snack:"Snack",dinner:"Dinner"},
    cuisines:{indian_north:"Indian North",indian_south:"Indian South",indian_west:"Indian West",indian_east:"Indian East",chinese:"Chinese",italian:"Italian",mexican:"Mexican",mediterranean:"Mediterranean",middle_eastern:"Middle Eastern",thai:"Thai",japanese:"Japanese",western:"Western",other:"Other"}
  };
  const regionNames=new Intl.DisplayNames(["en"],{type:"region"});
  const countryCodes="AD AE AF AG AI AL AM AO AQ AR AS AT AU AW AX AZ BA BB BD BE BF BG BH BI BJ BL BM BN BO BQ BR BS BT BV BW BY BZ CA CC CD CF CG CH CI CK CL CM CN CO CR CU CV CW CX CY CZ DE DJ DK DM DO DZ EC EE EG EH ER ES ET FI FJ FK FM FO FR GA GB GD GE GF GG GH GI GL GM GN GP GQ GR GS GT GU GW GY HK HM HN HR HT HU ID IE IL IM IN IO IQ IR IS IT JE JM JO JP KE KG KH KI KM KN KP KR KW KY KZ LA LB LC LI LK LR LS LT LU LV LY MA MC MD ME MF MG MH MK ML MM MN MO MP MQ MR MS MT MU MV MW MX MY MZ NA NC NE NF NG NI NL NO NP NR NU NZ OM PA PE PF PG PH PK PL PM PN PR PS PT PW PY QA RE RO RS RU RW SA SB SC SD SE SG SH SI SJ SK SL SM SN SO SR SS ST SV SX SY SZ TC TD TF TG TH TJ TK TL TM TN TO TR TT TV TW TZ UA UG UM US UY UZ VA VC VE VG VI VN VU WF WS YE YT ZA ZM ZW".split(" ");
  const countryLabel=code=>code?countryCodes.includes(code)?regionNames.of(code):code:"Not set";
  function countryChoices(query="") {
    const q=String(query).trim().toLowerCase();
    return countryCodes.map(code=>[code,countryLabel(code)]).filter(([code,label])=>code.toLowerCase().includes(q)||label.toLowerCase().includes(q)).sort((a,b)=>a[1].localeCompare(b[1]));
  }
  function toggleProfileChoice(profile,key,id) {
    if(!Object.hasOwn(preferenceCatalog[key]||{},id))return null;
    if(key==="diet")return profile.diet===id?"":id;
    const old=Array.isArray(profile[key])?profile[key]:key==="mealSlots"?Object.keys(preferenceCatalog.mealSlots):[];
    // MP-61: at least one meal stays selected.
    if(key==="mealSlots"&&old.length===1&&old[0]===id)return old;
    return old.includes(id)?old.filter(x=>x!==id):[...old,id];
  }
  function sameFixtureLink(a,b) {
    return !!a && !!b && a.chatId === b.chatId && a.planId === b.planId &&
      a.date === b.date && a.slot === b.slot;
  }
  function fixtureReviewReason(review, log, chat, replacedReview = null) {
    const link = review?.planLink;
    if (!link) return "";
    // Open reviews survive replacement, but orphan/wrong-slot/edit-existing proposals cannot save.
    if (!review.foods.length || review.foods.some(f => f.before || f.id != null ||
        f.date !== link.date || f.meal !== link.slot))
      return "Keep at least one new food in the original planned meal and date.";
    if (review.drinks.some(d => d.date !== link.date || d.foodEntryId != null))
      return "Keep drinks on the original food date without an existing food link.";
    if (log.some(f => sameFixtureLink(f.fixturePlanLink, link) && f.date === link.date && f.meal === link.slot))
      return "This planned meal is already logged. Discard the duplicate review.";
    if (chat.messages.some(m => m.proposal !== review && m.proposal !== replacedReview && m.proposal && !m.proposal.resolution &&
        sameFixtureLink(m.proposal.planLink, link) && m.proposal.foods.length))
      return "Another review is open for this planned meal. Discard the duplicate review.";
    return "";
  }

  // CF-11 / LK-27: review and dispatch share the same blockers.
  function reviewNutrientInvalid(food, key, max) {
    const n = food[key];
    return n != null && (typeof n !== "number" || !Number.isFinite(n) || n < 0 || n > max);
  }
  function reviewSaveReason(review, log = [], busy = false, chat = null) {
    if (review?.resolution || review?.foods?.some(f => changedLogTarget(f, log)))
      return "This entry changed. Close and reopen the review.";
    if (busy) return "Another action is in progress. Try again when it finishes.";
    if (!review || (!review.foods.length && !review.drinks.length)) return "Add an item before saving.";
    const linked = fixtureReviewReason(review, log, chat);
    if (linked) return linked;
    for (const food of review.foods) {
      const invalid = nutrients.filter(([key,,,max]) => reviewNutrientInvalid(food,key,max));
      if (invalid.length) return "Edit " + food.name + ": check " + invalid.map(([,label]) => label).join(", ") + ".";
    }
    for (const drink of review.drinks) if (!validDrink(drink.amount))
      return "Edit " + drink.name + ": enter a supported drink volume.";
    return "";
  }
  // LK-26: clipboard completion is local and is never inferred from starting a write.
  async function clipboardWriteOutcome(text, write) {
    if (!text || typeof write !== "function") return false;
    try { await write(text); return true; } catch { return false; }
  }
  const validDrink = input => isPositive(input) && amount(input) <= 100000;
  const loggedTime = input => /^([01]\d|2[0-3]):[0-5]\d$/.test(input || "");

  // CF-04a / LK-27: proposal editing is local, not a drink log or sync.
  function drinkProposalValidation(source, draft, now = new Date()) {
    if (!source) return {reason:"This proposal changed. Close and reopen it.", field:null};
    const quantity = draft.amount ?? source.amount;
    if (!validDrink(quantity)) return {reason:"Enter an amount greater than 0 and at most 100,000 mL.", field:"amount"};
    const date = source.foodEntryId ? source.date : draft.date ?? source.date;
    const time = source.foodEntryId ? source.time : draft.time ?? source.time;
    if (!validDate(date)) return {reason:"Enter a valid food day (YYYY-MM-DD).", field:"date"};
    if (!loggedTime(time)) return {reason:"Enter a valid time (HH:mm).", field:"time"};
    const at = new Date(date + "T" + time + ":00");
    if (!Number.isFinite(+at) || at > now) return {reason:"Choose a time that is not in the future.", field:"time"};
    return {reason:"", field:null, drink:{...source, amount:amount(quantity), date, time}};
  }
  // LK-27 / spec 17: Add and Edit drink explain the first blocker beside Save; the same check gates Save.
  const glassSizeReason=input=>validDrink(input)?"":"Enter a glass size greater than 0 and at most 100,000 mL.";
  const glassSize=settings=>validDrink(settings?.quickGlassMl)?amount(settings.quickGlassMl):250;
  const packagedSaveDefault=settings=>settings?.savePackagedFoods!==false;
  // DH-28, DH-29: the water reminder, as in the app. On by default, 08:00 to 22:00, every 2 hours.
  const waterReminderDefaults = {on:true,start:"08:00",end:"22:00",intervalHours:2};
  const hhmm = text => /^([01]\d|2[0-3]):[0-5]\d$/.test(text||"") ? text : null;
  const minutes = text => Number(text.slice(0,2))*60 + Number(text.slice(3));
  function validWaterReminder(w) {
    if (!w || typeof w.on !== "boolean" || ![1,2,3].includes(w.intervalHours)) return false;
    return Boolean(hhmm(w.start) && hhmm(w.end)) && minutes(w.end) - minutes(w.start) >= 60;
  }
  const waterReminder = settings => {
    const w = {...waterReminderDefaults, ...(settings?.waterReminder || {})};
    return validWaterReminder(w) ? w : {...waterReminderDefaults, on: w.on !== false};
  };
  // A new start keeps the window valid by moving the end to an hour later when needed.
  function waterReminderPatch(settings, patch) {
    const w = {...waterReminder(settings), ...patch};
    if (patch.start && !validWaterReminder(w) && hhmm(patch.start))
      w.end = String(Math.min(23, Number(patch.start.slice(0,2)) + 1)).padStart(2,"0") + ":00";
    return validWaterReminder(w) ? w : null;
  }
  function validPreviewPreference(key,value) {
    if(key==="waterReminder")return validWaterReminder(value);
    if(key==="retention")return ["7 days","30 days","90 days","Keep forever"].includes(value);
    if(key==="lockAfter")return ["Immediately","1 minute","5 minutes"].includes(value);
    if(key==="theme")return ["Device setting","Light","Dark"].includes(value);
    if(key==="quickGlassMl")return typeof value==="number"&&!glassSizeReason(value);
    if(["savePackagedFoods","mealPlanSuggestion","showLabelInsights","shareCatalogProducts","diagnosticsEnabled","hideRecentsPreview","appLock"].includes(key))return typeof value==="boolean";
    return false;
  }
  function drinkEditorValidation(f, draft, bottleCapacity, now = new Date()) {
    const type = draft.type || (["Water", "Coffee or tea"].includes(f.name) ? f.name : "Other nonalcoholic drink");
    const name = type === "Other nonalcoholic drink" ? value(f.name) || type : type;
    const bottle = draft.amountMode === "My bottle";
    const capacity = draft.bottle ?? bottleCapacity ?? "";
    if (bottle && !validDrink(capacity)) return {reason:"Enter a bottle capacity greater than 0 and at most 100,000 mL.", field:"bottle"};
    const quantity = bottle ? amount(capacity) / (draft.bottleSize === "Half bottle" ? 2 : 1) : f.amount;
    if (!validDrink(quantity)) return {reason:"Enter an amount greater than 0 and at most 100,000 mL.", field:"amount"};
    if (!validDate(f.date)) return {reason:"Enter a valid food day (YYYY-MM-DD).", field:"date"};
    if (!loggedTime(f.time)) return {reason:"Enter a valid time (HH:mm).", field:"time"};
    const at = new Date(f.date + "T" + f.time + ":00");
    if (!Number.isFinite(+at) || at > now) return {reason:"Choose a time that is not in the future.", field:"time"};
    return {reason:"", field:null, drink:{name, amount:amount(quantity), date:f.date, time:f.time}, capacity: bottle ? amount(capacity) : null};
  }
  // LK-27 / BC-04: why a typed barcode can't be looked up or attached yet; the same check gates the action.
  function barcodeEntryIssue(input) {
    if (!value(input)) return "Enter the barcode number.";
    return canonicalBarcode(input) ? "" : "Enter a valid 8, 12, 13 or 14 digit barcode.";
  }
  // CF-23: how many saved servings an amount is, by the saved unit or the food's known weight or volume.
  function savedRatio(f, quantity, unit) {
    const wanted = value(unit).toLowerCase(), measure = savedMeasure(wanted);
    for (const [size, name] of [[f.amount, value(f.unit)], [f.equivalent, value(f.equivalentUnit)]]) {
      if (!isPositive(size) || !name) continue;
      if (name.toLowerCase() === wanted) return amount(quantity) / amount(size);
      const own = savedMeasure(name);
      if (own && measure && own[0] === measure[0]) return amount(quantity) * measure[1] / (amount(size) * own[1]);
    }
    return null;
  }
  // LK-27, CF-21, CF-23, CF-25: the first reason an amount of a saved food cannot be logged, or "".
  function savedServingReason(f, quantity, unit) {
    if (["kcal", "p", "c", "f"].some(key => f[key] == null)) return "Complete this food's required details in My Foods.";
    if (!isPositive(quantity)) return "Enter an amount eaten above 0, up to 100,000.";
    if (!value(unit)) return "Enter a unit.";
    const ratio = savedRatio(f, quantity, unit);
    if (ratio == null) return MEASURE_REASON;
    return nutrients.some(([key,,, max]) => f[key] != null && Number(f[key]) * ratio > max) ? "Nutrition exceeds supported limits. Check the amount eaten." : "";
  }
  const MEASURE_REASON = "Use the saved unit or its known weight or volume.";
  const rounded = n => Number(Number(n).toFixed(3));
  const nutrientValues = f => Object.fromEntries(nutrients.filter(([key]) => f[key] != null && f[key] !== "").map(([key]) => [key, Number(f[key])]));
  const canChooseFood = f => Boolean(f && !savedServingReason(f, f.amount, f.unit));
  // CF-26: the four bands the chat starters use. Another day's meal says nothing about the clock.
  function mealAt(time) {
    const hour = Number(String(time).slice(0, 2));
    return hour >= 4 && hour < 11 ? "Breakfast" : hour >= 11 && hour < 15 ? "Lunch" : hour >= 15 && hour < 18 ? "Snack" : "Dinner";
  }
  const suggestedMeal = (date, time) => date === today ? mealAt(time) : "Other";
  // CF-20, CF-21: the row a saved food opens its card with, at the amount I had last time.
  function chosenFoodRow(saved, log, date, clock, id) {
    const last = log.filter(f => f.myFoodId === saved.id).sort((a, b) => (b.date + b.time).localeCompare(a.date + a.time))[0];
    const open = last && !savedServingReason(saved, last.amount, last.unit) ? last : saved;
    if (savedServingReason(saved, open.amount, open.unit)) return null;
    const ratio = savedRatio(saved, open.amount, open.unit);
    return { ...saved, ...Object.fromEntries(Object.entries(nutrientValues(saved)).map(([key, n]) => [key, rounded(n * ratio)])),
      id, myFoodId: saved.id, source: "my_food", amount: amount(open.amount), unit: value(open.unit), date,
      time: date === today ? clock : "12:00", meal: suggestedMeal(date, clock) };
  }
  // CF-20: only the card of a Select food turn is its own review, whatever version stored it.
  function isSelectFoodCard(message, proposal = message?.proposal) {
    const food = proposal?.foods?.length === 1 ? proposal.foods[0] : null;
    return Boolean(food && !food.before && food.source === "my_food" && !proposal.copiedFrom && localDoneLine(message) === "From My Foods");
  }
  // CF-22: 1x is always what the card opened with; scale is how many times that it shows now. It lives with the card, so
  // a chip never compounds. A card stored without its opening amount opened with what it shows.
  const chosenBase = proposal => ({ unit: value(proposal.foods[0].unit), ...(proposal.oneX || { amount: Number(proposal.foods[0].amount), values: nutrientValues(proposal.foods[0]), scale: 1 }) });
  const sameUnit = (a, b) => value(a).toLowerCase() === value(b).toLowerCase();
  const close = (a, b) => Math.abs(a - b) <= 1e-9 * Math.max(Math.abs(a), Math.abs(b));
  // The selected chip, or null when the amount on the card equals none of them.
  const chosenScale = proposal => chipOf(chosenBase(proposal));
  // The 1x of the linked drink. It can be switched off or its volume edited on the card, so it follows what is there now.
  function chosenDrinkBase(proposal, base) {
    const ml = ((proposal.drinks || []).find(d => d.foodIndex === 0) || proposal.removedFluids?.[0])?.amount;
    if (ml == null) return undefined;
    if (base.drinkMl != null && (base.incomparable || rounded(base.drinkMl * base.scale) === ml)) return base.drinkMl;
    return base.incomparable ? ml : ml / base.scale;
  }
  // CF-24: the food's own line already says this volume ("500 ml").
  function volumeOnFoodLine(food, ml) {
    const measure = savedMeasure(value(food.unit));
    return measure?.[0] === "volume" && close(Number(food.amount) * measure[1], Number(ml));
  }
  function linkedVolumes(proposal, change) {
    const removedFluids = proposal.removedFluids && Object.fromEntries(Object.entries(proposal.removedFluids).map(([key, d]) => [key, { ...d, amount: change(d.amount) }]));
    return { drinks: (proposal.drinks || []).map(d => d.foodIndex === 0 ? { ...d, amount: change(d.amount) } : d), ...(removedFluids ? { removedFluids } : {}) };
  }
  function setChosenScale(proposal, scale) {
    const { incomparable, ...base } = chosenBase(proposal), drinkMl = chosenDrinkBase(proposal, { ...base, incomparable });
    const values = Object.fromEntries(Object.entries(base.values).map(([key, n]) => [key, rounded(n * scale)]));
    return { ...proposal, foods: [{ ...proposal.foods[0], ...values, amount: base.amount * scale, unit: base.unit }],
      ...linkedVolumes(proposal, () => rounded(drinkMl * scale)), oneX: { ...base, scale, drinkMl } };
  }
  // CF-23: the row editor's values after a change of amount or unit, from the saved food as it is now. A figure
  // typed now stays; one typed earlier scales. Without the saved food the values follow the amount alone.
  function chosenValues(source, saved, typed, quantity, unit) {
    if (amount(quantity) === Number(source.amount) && value(unit) === value(source.unit)) return nutrientValues(source);
    const usable = saved && !["kcal", "p", "c", "f"].some(key => saved[key] == null);
    if (!usable) return nutrientValues(scaleFood(source, amount(quantity), unit));
    const ratio = savedRatio(saved, quantity, unit), before = savedRatio(saved, source.amount, source.unit);
    if (ratio == null) return nutrientValues(source);
    const values = Object.fromEntries(Object.entries(nutrientValues(saved)).map(([key, n]) => [key, rounded(n * ratio)]));
    for (const key of typed || []) if (source[key] != null) values[key] = before ? rounded(source[key] * ratio / before) : Number(source[key]);
    return values;
  }
  function chosenUnitReason(source, saved, quantity, unit) {
    if (!saved || ["kcal", "p", "c", "f"].some(key => saved[key] == null) || !isPositive(quantity) || !value(unit)) return "";
    if (amount(quantity) === Number(source.amount) && value(unit) === value(source.unit)) return "";
    return savedRatio(saved, quantity, unit) == null ? MEASURE_REASON : "";
  }
  // CF-22: how many times the opening amount this one is, and whether the two can be compared at all.
  function chosenMultiple(base, saved, old, quantity, unit) {
    const was = { scale: base.scale, incomparable: Boolean(base.incomparable) };
    if (Number(quantity) === Number(old.amount) && sameUnit(unit, old.unit)) return was;
    if (sameUnit(unit, base.unit)) return { scale: Number(quantity) / base.amount, incomparable: false };
    const one = saved && savedRatio(saved, base.amount, base.unit), now = saved && savedRatio(saved, quantity, unit);
    if (one && now) return { scale: now / one, incomparable: false };
    // CF-23: without the saved food the amount alone scales.
    return { scale: base.scale * Number(quantity) / Number(old.amount), incomparable: was.incomparable || !sameUnit(unit, old.unit) };
  }
  const chipOf = ({ scale, incomparable }) => incomparable ? null : planScales.find(v => close(v, scale)) ?? null;
  // CF-24b: the row editor shows the card's own 1x and the chip that the typed amount equals.
  function chosenEditorAmount(proposal, saved, quantity, unit) {
    const base = chosenBase(proposal);
    return { amount: base.amount, unit: base.unit, chip: isPositive(quantity) ? chipOf(chosenMultiple(base, saved, proposal.foods[0], amount(quantity), unit)) : null };
  }
  // CF-22: an applied edit keeps the card's opening amount as its 1x, and its linked drink follows the amount.
  function applyChosenEdit(proposal, food, saved, typedNow) {
    const old = proposal.foods[0];
    if (!logChanges(old, food).length) return proposal;
    const before = saved && savedRatio(saved, old.amount, old.unit), after = saved && savedRatio(saved, food.amount, food.unit);
    const change = before && after ? after / before : value(old.unit) === value(food.unit) ? Number(food.amount) / Number(old.amount) : 1;
    const base = chosenBase(proposal), typed = [...new Set([...(base.typed || []), ...typedNow])];
    const { scale, incomparable } = chosenMultiple(base, saved, old, food.amount, food.unit);
    const values = Object.fromEntries(Object.entries(nutrientValues(food)).map(([key, n]) => {
      const was = base.values[key];
      return [key, was != null && (rounded(was * scale) === n || incomparable && !typed.includes(key)) ? was : n / scale];
    }));
    const moved = linkedVolumes(proposal, ml => rounded(ml * change));
    moved.drinks = moved.drinks.map(d => d.foodIndex === 0 ? { ...d, date: food.date, time: food.time } : d);
    const next = { ...proposal, foods: [food], ...moved };
    next.oneX = { amount: base.amount, unit: base.unit, values, scale, ...(typed.length ? { typed } : {}), ...(incomparable ? { incomparable } : {}) };
    next.oneX.drinkMl = chosenDrinkBase(next, { ...next.oneX, drinkMl: chosenDrinkBase(proposal, base) });
    return next;
  }
  // CF-24, HC-11: the first value that cannot be saved, in words. The food's name is already on its card.
  function chosenSaveIssue(proposal) {
    if (!isPositive(proposal.foods[0].amount) || amount(proposal.foods[0].amount) > 100000) return "Enter a quantity above 0, up to 100,000.";
    const invalid = nutrients.filter(([key,,, max]) => reviewNutrientInvalid(proposal.foods[0], key, max));
    if (invalid.length) return invalid.map(([, label]) => label).join(", ") + " outside Health Connect's range";
    return (proposal.drinks || []).some(d => !validDrink(d.amount)) ? "Drink volume is outside the supported range" : "";
  }
  const spokenAmount = scale => "Amount, " + ({0.5:"half",0.75:"three quarters",1:"1 time",1.5:"1 and a half times",2:"2 times"}[scale] || scale + " times");
  // ST-29: why Erase data is off, in the order in which it can be put right.
  function eraseBlockReason(ui) {
    const running = ui.busy?.operation;
    return running === "erase" ? "" : running === "chat" ? "Wait for the reply to finish." : running === "driveBackup" ? "Wait for the backup operation to finish."
      : running === "billing" ? "Wait for your purchase to finish." : running ? "Wait for the save to finish."
      : !ui.fields?.eraseTicked ? "Tick the box to turn this on." : "";
  }
  function drinkProposalCurrent(proposal, snapshot, index) {
    return Boolean(proposal && !proposal.resolution && snapshot &&
      JSON.stringify(proposal.drinks[index]) === snapshot);
  }

  // CS-01: content growth alone never changes follow intent.
  // DC-07a: initial positioning is instant, with a remembered manual history offset only on tab return.
  function initialChatScroll(height, remembered, explicitlyOpened, following) {
    return explicitlyOpened || following !== false || remembered == null ? height : remembered;
  }
  function chatFollowAfterScroll(following, towardHistory, atEnd) {
    return towardHistory ? false : atEnd || following;
  }
  function showJumpToLatest(following, canScrollForward, surfaceFocused) {
    return !following && canScrollForward && surfaceFocused;
  }

  // FU-08: what Change... attached, by name. The IDs stay in the app; I only ever see the title.
  const changeTitle = names => !names[0]?.trim() ? "Logged items" : names.length === 1 ? names[0] : names[0] + " and " + (names.length - 1) + " more";
  // FU-08, FU-10: the strip follows the log: removed entries are left out, and with none left Send has a reason.
  function changeStrip(change, foodLog) {
    if (!change?.ids?.length) return null;
    const rows = change.ids.map(id => foodLog.find(food => food.id === id)).filter(Boolean);
    return rows.length ? { ids: rows.map(row => row.id), title: changeTitle(rows.map(row => row.name)), gone: "" }
      : { ids: change.ids, title: change.title, gone: change.ids.length === 1
        ? change.title + " is no longer in your log. Remove it to send this as a new message."
        : "These items are no longer in your log. Remove them to send this as a new message." };
  }
  const changeGoneOnRetry = change => change.ids.length === 1 ? change.title + " is no longer in your log." : "These items are no longer in your log.";
  // FU-12: a message from before the strip carried the IDs in its words. Only that exact wording matches.
  const ENTRY_ID = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
  const REFERENCE = new RegExp("(?:^|\\n\\n)Selected entry reference\\(s\\): (" + ENTRY_ID + "(?:, " + ENTRY_ID + ")*)", "g");
  function legacyChange(text) {
    const found = [...(text || "").matchAll(REFERENCE)];
    if (!found.length) return null;
    const names = [], words = [];
    let from = 0;
    for (const match of found) {
      let rest = text.slice(from, match.index), start;
      // One filled-in start for each Change...; a later "Change the x:" is something I typed.
      while (names.length < found.length && (start = /Change the ([^\n]+?)(?:: |:$)/.exec(rest))) {
        names.push(start[1]);
        words.push(rest.slice(0, start.index));
        rest = rest.slice(start.index + start[0].length);
      }
      words.push(rest);
      from = match.index + match[0].length;
    }
    words.push(text.slice(from));
    if (!names.length) words[0] = words[0].replace(/^Change |Change $/, "");
    return { change: { ids: [...new Set(found.flatMap(match => match[1].split(", ")))], title: changeTitle(names) },
      words: words.map(part => part.trim()).filter(Boolean).join(" ") };
  }
  const shownChange = m => m?.role !== "user" ? null : m.change || legacyChange(m.text)?.change || null;
  const ownWords = m => m?.role !== "user" || m.change ? m?.text || "" : legacyChange(m.text)?.words ?? m.text ?? "";
  const withoutReference = text => String(text || "").replace(REFERENCE, "");
  // SK-70, QE-08: the attached entries are the target, however old the card is; nothing is logged as new.
  function attachedReply(text, ids, state) {
    const input = text.toLowerCase(), rows = state.foodLog.filter(row => ids.includes(row.id));
    const full = rows.filter(row => input.includes(row.name.toLowerCase()));
    const words = row => row.name.toLowerCase().match(/[a-z]{3,}/g) || [];
    const own = row => words(row).filter(word => rows.every(other => other === row || !words(other).includes(word)));
    const named = full.length ? full : rows.filter(row => own(row).some(word => new RegExp("\\b" + word + "\\b").test(input)));
    const date = input.match(/\b\d{4}-\d{2}-\d{2}\b/)?.[0], time = input.match(/\b(?:[01]\d|2[0-3]):[0-5]\d\b/)?.[0];
    const day = validDate(date) ? date : input.includes("yesterday") ? addDate(today, -1) : /\btoday\b/.test(input) ? today : "";
    const meal = meals.find(name => input.includes(name.toLowerCase()));
    const quantity = input.replace(/\d{4}-\d{2}-\d{2}|\d\d:\d\d/g, "").match(/\b(\d+(?:\.\d+)?|one|two|three|half)\b/)?.[1];
    const all = !quantity && (day || meal || time);
    const targets = named.length ? named : rows.length === 1 || all ? rows : [];
    if (!targets.length) return { choice: { question: "Which entry do you want to change?", multi: false,
      options: rows.map(f => ({ label: f.name + " · " + portion(f) + " · " + f.date, value: String(f.id) })), correction: input } };
    if (/\b(remove|delete)\b/.test(input)) return { action: { type: "remove", title: "Remove a food entry", targets: targets.map(f => f.id) } };
    const foods = targets.map(target => {
      const amount = quantity === "half" ? Number(target.amount) / 2 : ({ one: 1, two: 2, three: 3 }[quantity] || Number(quantity));
      const patch = isPositive(amount) ? scaleFood(target, amount, target.unit) : { ...target };
      return { ...patch, ...(day && { date: day }), ...(time && { time }), ...(meal && { meal }), before: { ...target } };
    }).filter(food => logChanges(food.before, food).length);
    return foods.length ? { proposal: { foods, drinks: [] } } : { text: "What would you like to change about " + changeTitle(targets.map(f => f.name)) + "?" };
  }
  function responseTo(text, photos, chat, state, targetId, mode) {
    const input = text.toLowerCase();
    const defaultDate = chatFoodDay(chat);
    const explicitDate = input.match(/\b\d{4}-\d{2}-\d{2}\b/)?.[0];
    const date = validDate(explicitDate) ? explicitDate : input.includes("yesterday") ? addDate(today, -1)
      : /\btoday\b/.test(input) || saysJustNow(input) ? today : defaultDate;
    const saidTime = input.match(/\b(?:[01]\d|2[0-3]):[0-5]\d\b/)?.[0];
    const namedMeal = meals.find(name => input.includes(name.toLowerCase())), meal = namedMeal || "Lunch";
    // DC-13, NC-08: no time said is now today, and the meal's usual time on another day.
    const now = new Date(), clock = String(now.getHours()).padStart(2, "0") + ":" + String(now.getMinutes()).padStart(2, "0");
    const time = saidTime || (date === today ? clock : usualTime(namedMeal));
    const logged = state.foodLog.filter(item => item.date === date);
    const logSummary = logged.length
      ? logged.map(row => row.name + " · " + portion(row) + " · " + number(row.kcal) + " kcal").join("\n")
      : "Nothing logged. Tell the chat what you ate.";
    // MP-67: the food chat does not plan; it points to the Meal plan tab.
    if(planningRequest(text))
      return {text:"Meal planning happens in the Meal plan tab. Open it to plan your meals."};
    // MP-35 preview: explicit durable preference request creates an offer, not a profile write.
    if (/^i don[’\x27]t eat okra[.!]?$/.test(input.trim()))
      return {text:"Would you like me to remember that?", avoidedFoodOffer:{name:"okra",state:"ready"}};
    // SK-21: open a screen the user asks for.
    const screens = [["dashboard", "Dashboard", "dashboard"], ["my foods", "My Foods", "foods"], ["food log", "Food log", "foodLog"],
      ["drinks", "Drinks", "drinks"], ["settings", "Settings", "settings"], ["profile", "Profile", "profile"], ["barcode", "barcode scanner", "scanner"]];
    if (/^(open|go to|take me to|show me the|scan)\b/.test(input)) {
      const screen = screens.find(([word]) => input.includes(word));
      if (screen) return { opened: { label: screen[1], page: screen[2] } };
    }
    if (/^(show|copy) .*\b(log|entries|logged)\b/.test(input)) {
      // SK-67: the shown log counts Ahaarly's own drinks, never those of other apps.
      const fluids = sum(state.drinks.filter(drink => drink.date === date), "amount");
      return { action: /^copy/.test(input) ? { type: "copy", title: "Food log", text: logSummary }
        : { type: "show", title: "Food log", text: logSummary, ...(fluids > 0 && { fluids: "Fluids " + Math.round(fluids).toLocaleString("en-US") + " mL" }) } };
    }
    // SK-68, SK-69: a drink is corrected in its own editor or removed after one question, never logged twice.
    const lastTurn = chat.messages.findLast(message => message.drinkTurn || message.saved);
    const drinkNamed = [state.drinks.find(drink => drink.id === lastTurn?.drinkTurn?.id), ...state.drinks.filter(drink => drink.date === date)]
      .find((drink, index) => drink && (index === 0 ? true : input.includes(drink.name.toLowerCase())));
    const newVolume = input.match(/\b(\d+(?:\.\d+)?)\s*(ml|l|litres?|liters?)\b/);
    if (drinkNamed && /^(remove|delete)\b/.test(input) && (/\bdrink\b/.test(input) || input.includes(drinkNamed.name.toLowerCase())) &&
        !logged.some(row => input.includes(row.name.toLowerCase()))) return { action: drinkAction("drink-remove", drinkNamed) };
    if (drinkNamed && /^(actually|make|change|correct)\b/.test(input) && (newVolume || lastTurn?.drinkTurn && /\d\d:\d\d/.test(input)))
      return { action: drinkAction("drink-edit", drinkNamed, {
        ...(newVolume && { amount: Number(newVolume[1]) * (newVolume[2] === "ml" ? 1 : 1000) }),
        ...(!drinkNamed.foodEntryId && /\d\d:\d\d/.test(input) && { time }) }) };
    if (/^(remove|delete)\b/.test(input) || /^save .*\bmy foods\b/.test(input)) {
      const named = logged.filter(row => input.includes(row.name.toLowerCase()));
      const targets = named.length ? named : logged;
      if (!targets.length) return { text: "I couldn't find a logged food to match that request." };
      const removing = /^(remove|delete)/.test(input);
      return { action: { type: removing ? "remove" : "save", title: removing ? "Remove a food entry" : "Save to My Foods", targets: targets.map(f => f.id) } };
    }
    if (/^(actually|make|change|edit|correct|move)\b/.test(input) || /\bwas yesterday\b/.test(input)) {
      const stillOpen = message => message.proposal && !message.proposal.resolution &&
        !message.proposal.foods.some(food => changedLogTarget(food, state.foodLog));
      const open = chat.messages.findLast(stillOpen) || (stillOpen(chat) && chat);
      const lastSaved = chat.messages.findLast(message => message.saved && typeof message.saved === "object")?.saved;
      const named = logged.filter(row => input.includes(row.name.toLowerCase()));
      const recent = state.foodLog.filter(row => lastSaved?.foods?.includes(row.id) || lastSaved?.edits?.some(edit => edit.id === row.id));
      const candidates = targetId ? state.foodLog.filter(row => row.id === targetId) : named.length ? named : recent.length ? recent : logged;
      const quantity = input.replace(/\d{4}-\d{2}-\d{2}|\d\d:\d\d/g, "").match(/\b(\d+(?:\.\d+)?|one|two|three|half)\b/)?.[1];
      const target = open ? open.proposal.foods.find(f => input.includes(f.name.toLowerCase())) || open.proposal.foods[0] : candidates[0];
      if (!target) return { text: "Which logged food would you like to change?" };
      if (!open && candidates.length > 1) return { choice: { question: "Which entry do you want to edit?", multi: false,
        options: candidates.map(f => ({ label: f.name + " · " + portion(f) + " · " + f.date, value: String(f.id) })), correction: input } };
      const amount = quantity === "half" ? Number(target.amount) / 2 : ({ one: 1, two: 2, three: 3 }[quantity] || Number(quantity));
      const patch = isPositive(amount) ? scaleFood(target, amount, target.unit) : { ...target };
      if (explicitDate || /\b(today|yesterday)\b/.test(input)) patch.date = date;
      if (/\d\d:\d\d/.test(input)) patch.time = time;
      const namedMeal = meals.find(name => input.includes(name.toLowerCase()));
      if (namedMeal) patch.meal = namedMeal;
      if (!logChanges(target, patch).length) return { text: "What would you like to change about " + target.name + "?" };
      if (open) {
        const proposal = { ...open.proposal, foods: open.proposal.foods.map(f => f === target ? patch : f) };
        const linkedReason = fixtureReviewReason(proposal, state.foodLog, chat, open.proposal);
        if (linkedReason) return { text: linkedReason + " Your existing review is unchanged." };
        return { proposal, supersedes: open };
      }
      return { proposal: { foods: [{ ...patch, before: { ...target } }], drinks: [] } };
    }
    if (/^(what|show|how|tell|suggest|recommend|compare|can you|plan)/.test(input) && !/\b(log|had|ate|drank)\b/.test(input)) {
      return { text: /protein|calor|total|today/.test(input)
        ? "Your food log for this day has " + logged.length + " entries, totaling " + number(sum(logged, "kcal")) + " kcal and " + number(sum(logged, "p")) + " g protein."
        : "Try a bowl of dal with roti and plain curd. Adjust the portions to your appetite and goals." };
    }
    // NC-08: a time still to come today is asked about, never filed ahead of now.
    if (saidTime && !explicitDate && date === today && saidTime > clock) return { text: saidTime + " is still to come today. Which day was it?" };
    const packaged = packagedReply(input, state, { date, time, meal }, mode);
    if (packaged) return packaged;
    const weighed = input.match(/\b(\d+(?:\.\d+)?)\s*(kg|g|ml|l)\b/);
    const matchingName = state.foods.filter(food => input.includes(food.name.toLowerCase()));
    let selectedFood;
    if (matchingName.length > 1 && matchingName.every(food => food.name === matchingName[0].name)) {
      const described = matchingName.filter(food => [food.brand, food.size].some(detail => detail && input.includes(detail.toLowerCase())));
      const previous = chat.messages.findLast(message => matchingName.some(food => food.id === message.savedFoodId));
      selectedFood = matchingName.find(food => food.id === targetId) || (described.length === 1 ? described[0]
        : described.length === 0 && matchingName.find(food => food.id === previous?.savedFoodId));
      if (!selectedFood) return { choice: { question: "Which saved " + matchingName[0].name.toLowerCase() + " did you have?", multi: false,
        savedFoodRequest: text, options: matchingName.map(food => ({ label: [food.name, food.brand, food.size, portion(food)].filter(Boolean).join(" · "), value: String(food.id) })) } };
      if (!weighed) return { savedFoodId: selectedFood.id,
        proposal: fluidProposal(selectedFood, { ...selectedFood, id: undefined, myFoodId:selectedFood.id, date, time, meal, source: "my_food" }) };
    }
    const reference = weighed && (selectedFood || matchingName[0]);
    if (reference) {
      const unit = weighed[2];
      if (needsSavedEquivalent(reference, unit)) return {
        text: "I have " + reference.name + " saved per " + portion(reference) + ". How many " + reference.unit + " did you have?",
        equivalentOffers: [{ id: reference.id, unit }], savedFoodId: selectedFood?.id
      };
      const direct = savedMeasure(reference.unit)?.[0] === savedMeasure(unit)[0];
      const referenceUnits = direct ? reference.amount : reference.equivalent;
      const referenceUnit = direct ? reference.unit : reference.equivalentUnit;
      const ratio = Number(weighed[1]) * savedMeasure(unit)[1] / (referenceUnits * savedMeasure(referenceUnit)[1]);
      const food = scaleFood(reference, reference.amount * ratio, unit);
      return { savedFoodId: selectedFood?.id,
        proposal: fluidProposal(reference, { ...food, id: undefined, myFoodId:reference.id, amount: Number(weighed[1]), date, time, meal, source: "my_food" }) };
    }
    // DH-35b: a canned reply that leaves out the drink row, as Claude sometimes does; the app adds it.
    const juice = !matchingName.length && weighed && /^(ml|l)$/.test(weighed[2]) && /\bapple juice\b/.test(input);
    if (juice) return { text: "Here’s my estimate. Check the portions before saving.", proposal: { drinks: [], foods: [
      { name: "Apple juice", amount: Number(weighed[1]), unit: weighed[2] === "ml" ? "mL" : "L", kcal: 92, p: 0.2, c: 22, f: 0.2,
        meal, date, time, source: "claude", basis: "knowledge" }] } };
    const drinks = [];
    const mentionsDrink = /\b(water|drink|drank|coffee|tea|bottle)\b|mL\b/i.test(input);
    if (mentionsDrink) {
      const volume = input.match(/(\d+(?:\.\d+)?)\s*(ml|l|litres?|liters?)\b/i);
      const bottle = /\b(?:half|full|finished my)\b/.test(input) && /\bbottle\b/.test(input) && state.bottleCapacity;
      // SK-41: a known set of sizes is asked with tappable options.
      if (!volume && !bottle) return { choice: { question: "How much did you drink?", multi: false, options: [
        { label: glassSize(state.settings)+" mL glass", value: String(glassSize(state.settings)) }, { label: "300 mL can", value: "300" }, { label: "500 mL bottle", value: "500" }] } };
      const ml = volume ? Number(volume[1]) * (volume[2] === "ml" ? 1 : 1000)
        : state.bottleCapacity * (/\bhalf\b/.test(input) ? 0.5 : 1);
      if (!validDrink(ml)) return { text: "What was the amount you drank? Enter a volume up to 100,000 mL." };
      drinks.push({ name: /coffee/.test(input) ? "Coffee" : /\btea\b/.test(input) ? "Tea" : "Water", amount: ml, date, time });
    }
    let foods = ["roti", "dal", "curd"].flatMap((name, i) => {
      if (!new RegExp("\\b" + name).test(input)) return [];
      const saved = state.foods.find(food => input.includes(food.name.toLowerCase()) && food.name.toLowerCase().includes(name));
      const f = saved || [roti, dal, curd][i];
      const match = input.match(new RegExp("(\\d+(?:\\.\\d+)?|one|two|three)\\s*(?:bowls? of |pieces? of )?" + name));
      const quantity = match ? ({ one: 1, two: 2, three: 3 }[match[1]] || Number(match[1])) : f.amount;
      return isPositive(quantity) ? [{ ...scaleFood(f, quantity, f.unit), id: undefined, date, time, meal,
        source: saved ? "my_food" : "claude", basis: saved ? "my_food" : "knowledge", low: !saved && name === "curd" }] : [];
    });
    // LT-07: a saved food named in the message wins, at the amount said or its saved serving.
    for (const saved of matchingName) {
      if (foods.some(food => food.name === saved.name)) continue;
      const count = input.match(new RegExp("(\\d+(?:\\.\\d+)?)\\s*" + saved.name.toLowerCase().replace(/[.*+?^${}()|[\]\\]/g, "\\$&")));
      const quantity = count && !/^(g|ml|kg|l)$/i.test(saved.unit) ? Number(count[1]) : saved.amount;
      foods.push({ ...scaleFood(saved, quantity, saved.unit), id: undefined, myFoodId: saved.id, date, time, meal,
        source: "my_food", basis: "my_food" });
    }
    if (/\boats\b/.test(input) && !matchingName.some(food => /\boats\b/i.test(food.name))) {
      const quantity = Number(input.match(/(\d+(?:\.\d+)?)\s*g\b/)?.[1]) || 40;
      foods.push({ ...scaleFood(product, quantity, "g"), date, time, meal, basis: "knowledge" });
    }
    if (!foods.length && !drinks.length) {
      if (!photos.length && !/\b(?:ate|had|log|meal)\b/.test(input)) return { text: "Tell me what you ate and roughly how much, or attach a meal photo." };
      const name = photos.length && !text ? "Meal from photo" : text.replace(/^(i (ate|had)|log)\s+/i, "").slice(0, 64);
      foods.push({ ...dal, name: name || "Meal from photo", meal, date, time, low: true, basis: "knowledge" });
    }
    return { text: foods.length ? "Here’s my estimate. Check the portions before saving." : "I’ve prepared a drink entry for you to review.", proposal: { foods, drinks } };
  }

  // MF-21: recent foods above A to Z from ten foods on; a search ranks the start of the name, then any word, then the rest.
  function foodShelf(foods, log, query, today) {
    const key = text => foldIdentity(text).replace(/[^\p{L}\p{N}]+/gu, " ").trim(), wanted = key(query || "");
    const all = [...foods].sort((a, b) => a.name.localeCompare(b.name, "en", { sensitivity: "base" }));
    if (!wanted) {
      const since = addDate(today, -30);
      const ids = foods.length < 10 ? [] : [...log].filter(f => f.myFoodId != null && f.date >= since)
        .sort((a, b) => (b.date + b.time).localeCompare(a.date + a.time)).map(f => f.myFoodId);
      return { recent: [...new Set(ids)].map(id => foods.find(f => f.id === id)).filter(Boolean).slice(0, 5), all };
    }
    const rank = f => {
      const texts = [f.name, f.brand, ...String(f.aliases || "").split(","), [f.name, f.brand, f.aliases].join(" ")].map(text => key(text || ""));
      return texts[0].startsWith(wanted) ? 0 : texts.some(text => (" " + text).includes(" " + wanted)) ? 1 : texts.some(text => text.includes(wanted)) ? 2 : 3;
    };
    return { recent: [], all: all.map(f => [rank(f), f]).filter(([at]) => at < 3).sort((a, b) => a[0] - b[0]).map(([, f]) => f) };
  }
  // MF-20: the same name, brand and size; packaged items with a barcode keep PK-09.
  function sameFood(food, foods) {
    const key = f => [f.name, f.brand, f.size].map(text => foldIdentity(text).trim()).join("|");
    return food.code || !String(food.name || "").trim() ? null : foods.find(f => f.id !== food.id && key(f) === key(food)) || null;
  }
  const sameFoodLine = (prefix, f) => prefix + ": " + portion(f) + (Number.isFinite(Number(f.kcal)) && f.kcal !== "" ? ", " + number(Number(f.kcal)) + " kcal" : "");

  // DC-18, ST-28: chat photos kept on this phone. A deleted one leaves the message and the entry as they are.
  const photoCount = count => count.toLocaleString("en-US") + (count === 1 ? " photo" : " photos");
  function keptPhotos(state, today) {
    const all = state.chats.flatMap(chat => (chat.messages || []).flatMap(message => (message.photos || []).map((src, index) =>
      ({ message, src, index, date: message.date || chat.date || chat.created || today }))));
    const week = addDate(today, -7);
    return { all, old: all.filter(photo => photo.date < week) };
  }
  const keptPhotosLine = (count, bytes = count * 400000) => !count ? "No photos" : photoCount(count) + ", " +
    (bytes < 1000000 ? "less than 1 MB" : Math.round(bytes / 1000000).toLocaleString("en-US") + " MB");
  function deletePhotos(photos) {
    for (const message of new Set(photos.map(photo => photo.message))) {
      const gone = new Set(photos.filter(photo => photo.message === message).map(photo => photo.index));
      message.photos = message.photos.filter((_, index) => !gone.has(index));
      message.deletedPhotos = (message.deletedPhotos || 0) + gone.size;
    }
    return photos.length;
  }

  // BK-29: the food log as one spreadsheet file, oldest first; unknown is empty, never 0.
  const spreadsheetRanges = ["Last 30 days", "This year", "Everything"];
  function spreadsheetDays(range, today, state) {
    const days = [...state.foodLog, ...state.drinks].map(row => row.date).sort();
    if (range === "Last 30 days") return [addDate(today, -29), today];
    return range === "This year" ? [today.slice(0, 4) + "-01-01", today] : [days[0] || today, days.at(-1) || today];
  }
  function foodLogCsv(state, [first, last]) {
    const text = value => { const cell = String(value ?? ""); return /^[=+\-@\t\r]/.test(cell) ? "'" + cell : cell; };
    const figure = value => value == null || value === "" || !Number.isFinite(Number(value)) ? "" : String(Number(value));
    const row = cells => cells.map(cell => /[,"\r\n]/.test(cell) ? '"' + cell.replaceAll('"', '""') + '"' : cell).join(",") + "\r\n";
    const within = item => item.date >= first && item.date <= last;
    const lines = [...state.foodLog.filter(within).map(f => [f.date, f.time, [f.date, f.time || "", text(f.meal), "food", text(f.name), text(f.brand), figure(f.amount), text(f.unit),
        figure(state.drinks.find(d => d.foodEntryId === f.id)?.amount), ...nutrients.map(([key]) => figure(f[key])), sourceBadge(f) || "", text(f.note)]]),
      ...state.drinks.filter(d => within(d) && !state.foodLog.some(f => f.id === d.foodEntryId)).map(d => [d.date, d.time, [d.date, d.time || "", "", "drink", text(d.name), "", "", "",
        figure(d.amount), ...nutrients.map(() => ""), "", ""]])].sort((a, b) => (a[0] + a[1]).localeCompare(b[0] + b[1]));
    return "\uFEFF" + row(["Food day", "Time", "Meal", "Kind", "Name", "Brand", "Amount", "Unit", "Volume (mL)", ...nutrients.map(([, label, unit]) => label + " (" + unit + ")"), "Source", "Note"]) +
      lines.map(line => row(line[2])).join("");
  }

  // CF-18: numbers that are possible but unlikely; nothing is blocked or changed.
  const namesAlcohol = name => !/non.?alcoholic|alcohol.?free|zero alcohol/i.test(name || "") && foldIdentity(name).split(/[^a-z0-9]+/).some(word => alcoholWords.has(word));
  const MISMATCH = "Calories don't match protein, carbs and fat. Check the values.";
  function unlikelyFood(f) {
    const value = key => f[key] === "" || f[key] == null ? NaN : Number(f[key]), kcal = value("kcal");
    if (!Number.isFinite(kcal)) return "";
    if (kcal > 2500) return Math.round(kcal).toLocaleString("en-US") + " kcal is a lot for one item. Check the amount.";
    const macros = 4 * value("p") + 4 * value("c") + 9 * value("f"), apart = Math.abs(kcal - macros);
    if (!Number.isFinite(macros) || namesAlcohol(f.name)) return "";
    return apart > 100 && apart > 0.4 * Math.max(kcal, macros) ? MISMATCH : "";
  }
  const unlikelyDrink = ml => Number(ml) > 3000 ? Math.round(ml).toLocaleString("en-US") + " mL is a lot for one drink. Check the amount." : "";
  // CF-17: a second log of the same thing is pointed out, not stopped.
  function repeatLine(food, log) {
    const at = f => new Date(f.date + "T" + (f.time || "12:00")).getTime();
    const same = log.filter(x => x.id !== food.id && x.date === food.date && foldIdentity(x.name).trim() === foldIdentity(food.name).trim() &&
      Math.abs(at(x) - at(food)) <= 7200000).sort((a, b) => Math.abs(at(a) - at(food)) - Math.abs(at(b) - at(food)))[0];
    return same ? "Already logged at " + same.time + "." : "";
  }

  // PK-17b: one small share status line for a saved food with a barcode.
  const catalogShareLine = (food, settings = {}) => {
    if (!food?.code) return null;
    const sent = { submitted: "Shared with Ahaarly", pending: "Sending to Ahaarly", already_listed: "Already in the Ahaarly catalog",
      quota: "Daily sharing limit reached, it retries later", invalid: "Not shared: the catalog couldn't accept these values" }[food.catalogShare];
    if (sent) return { text: sent };
    if (["failed", "expired"].includes(food.catalogShare)) return { text: "Not sent yet", action: "Retry" };
    if (settings.shareCatalogProducts === false) return { text: "Not shared: sharing is off or you're signed out" };
    if (["manual", "ai_estimate"].includes(food.source)) return { text: "Not shared: typed or estimated nutrition" };
    if (["kcal", "p", "c", "f"].some(key => !Number.isFinite(food[key]))) return { text: "Not shared: needs energy, protein, carbs and fat" };
    return { text: "Not sent yet", action: "Send now" };
  };
  const api = { changeTitle, changeStrip, changeGoneOnRetry, legacyChange, shownChange, ownWords, withoutReference, attachedReply, refreshDay, chatNoteDay, draftHolds, draftGoesToToday, usedToday, unsavedYesterday, menuChats, usualTime, saysJustNow, moreNutrients, chatFoodDay, captureGaps, captureRows, captureNews, captureSteps, captureSaveOffer, captureUpdate, savedMatch, webSearchCardText, webSearchReply, sourceBadge, capturedSave, captureStatus, celebrationDots, claimMoment, meterFrom, creditsSweeps, shakeFrames, glyphFilling, viewerBackdrop, viewerDismisses, rowEntering, turnEntering, turnPhoto, mealPhoto, catalogShareLine, edgePull, edgeRelease, planSlotIds,planSlotLabel,planSlots,planCalorieBand,planCheck,planCanFill,planSkipped,planFill,planOffer,planAnswer,planAgreed,planItemsTotal,planDayTotal,plannerTurn,mergePlan,planSlotProjection,planSlotProposal,planSummary,planMacroLine,planTabDetail,planPrompts,planTodayChat,planScales,planScaleLabel,planEditItem,planRemoveItem,planUndo,planStale,labelProposal,glassSizeReason,glassSize,packagedSaveDefault,validPreviewPreference,waterReminderDefaults,validWaterReminder,waterReminder,waterReminderPatch,preferenceCatalog,countryChoices,countryLabel,toggleProfileChoice,planningRequest, chosenFoodText, chosenFoodChatTurn, savedFluidDrinks, localDoneLine, localReplyLines, stepsProjection, finishStepsFixture, fixtureReviewReason, value, amount, wholeNumber, isPositive, foodEditorBlockReason, entryEditReason, reviewSaveReason, reviewNutrientInvalid, clipboardWriteOutcome, validDrink, loggedTime, validDate, drinkProposalValidation, drinkEditorValidation, savedServingReason, canChooseFood, savedRatio, mealAt, suggestedMeal, chosenFoodRow, isSelectFoodCard, chosenScale, chosenEditorAmount, volumeOnFoodLine, setChosenScale, chosenValues, chosenUnitReason, applyChosenEdit, chosenSaveIssue, spokenAmount, barcodeEntryIssue, drinkProposalCurrent, initialChatScroll, chatFollowAfterScroll, showJumpToLatest, responseTo, today, demo, meals, nutrients, coreNutrients, extraNutrients, roti, dal, curd, product, dateLabel, addDate,
    number, portion, macros, shownMacros, inMyFoods, mealMove, HEALTH_BUSY, healthDifference, sum, seed, samplePhoto, unknownBarcode, labelSample, secondLabelSample, photoIdentityIssue, productPhotoChoices, selectProductEvidence, restoreProductEvidence, nextProductSession, labelEditor, labelReview, labelReviewValidation, canonicalBarcode, savedFoodFor, scaleFood, barcodeChatTurn, packagedAmount, packagedReviewReason,
    logChanges, changedLogTarget, needsSavedEquivalent, fluidDrinkFor, fluidNoteApplies, addMissingDrinks, weeklyBalance, showcase, spreadsheetRanges, spreadsheetDays, foodLogCsv, photoCount, keptPhotos, keptPhotosLine, deletePhotos, foodShelf, sameFood, sameFoodLine, unlikelyFood, unlikelyDrink, repeatLine, addProposalAmount, NOT_COUNTED_NOTE, fluidCandidate, setProposalFluid, hydrationOutcome, drinkChosenTime, newDrinkTime, drinkTurnText, drinkTurnMessages, eraseBlockReason };
  return api;
})();

if (typeof module === "object") module.exports = PreviewDemo;
