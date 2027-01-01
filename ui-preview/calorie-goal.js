"use strict";
// 41 CG-01..CG-08, CG-10, CG-14: the automatic daily calorie goal, worked out the same way as the
// app so the preview's numbers match the spec's worked examples. Fixtures are invented (CG-22).
const PreviewCalorieGoal = (() => {
  const MINUS = "\u2212";
  const RANGES = { weight: [30, 250], height: [120, 230] };
  const FLOOR = { female: 1200, male: 1500 };
  // CG-07: lose adds half of the average up to 500 kcal, maintain and unset all of it up to 1,000, gain 110% up to 1,100.
  const CREDIT = { lose: { share: 0.5, cap: 500, words: "Half" }, gain: { share: 1.1, cap: 1100, words: "110%" },
    other: { share: 1, cap: 1000, words: "All" } };
  const creditRule = goalKey => CREDIT[goalKey] || CREDIT.other;
  const CAP = CREDIT.lose.cap;
  const MIN_DAYS = 3;
  const STALE_DAYS = 30;
  const ESTIMATE = "An estimate from a standard formula and your recent activity. It is not medical or dietary advice. If you are pregnant or breastfeeding, have a medical condition, or are on a supervised diet, use a Fixed goal agreed with your doctor or dietitian.";
  const GOAL_LABELS = { lose: "Lose weight", maintain: "Maintain weight", gain: "Gain weight" };
  const MISSING_ROWS = { year: "Add your birth year", sex: "Add your sex", weight: "Add your weight", height: "Add your height" };

  const fmt = new Intl.NumberFormat("en", { maximumFractionDigits: 0 });
  const kcal = value => fmt.format(value) + " kcal";
  const signed = value => (value > 0 ? "+" : value < 0 ? MINUS : "") + kcal(Math.abs(value));
  const spokenSigned = value => (value > 0 ? "plus " : value < 0 ? "minus " : "") + fmt.format(Math.abs(value)) + " kilocalories";
  // CG-03: nearest 10 kcal, halves up. The first rounding removes floating-point noise (2,034.99999 is 2,035).
  const round10 = x => { const v = Math.round(x * 1e6) / 1e6; return Math.floor(v / 10 + 0.5) * 10; };
  const inRange = (kind, v) => Number.isFinite(v) && v >= RANGES[kind][0] && v <= RANGES[kind][1];
  const parse = input => {
    const raw = String(input ?? "").trim().replace(",", ".");
    return raw && /^\d+(\.\d+)?$/.test(raw) ? Number(raw) : NaN;
  };
  const daysBetween = (from, to) => Math.round((Date.parse(to + "T12:00:00Z") - Date.parse(from + "T12:00:00Z")) / 86400000);
  const shortDate = iso => new Date(iso + "T12:00:00Z").toLocaleDateString("en-GB", { day: "numeric", month: "short", timeZone: "UTC" });

  function normaliseSex(value) {
    const v = String(value ?? "").trim().toLowerCase();
    return v === "female" || v === "male" ? v : null;
  }
  function normaliseGoal(value) {
    const v = String(value ?? "").trim().toLowerCase().replace(/ weight$/, "");
    return ["lose", "maintain", "gain"].includes(v) ? v : null;
  }

  // CG-16a: the Personal information fields' validation reason, or "" when valid or blank.
  function fieldReason(kind, input) {
    const raw = String(input ?? "").trim().replace(",", ".");
    if (!raw) return "";
    const ok = /^\d+(\.\d)?$/.test(raw) && inRange(kind, Number(raw));
    if (ok) return "";
    return kind === "weight" ? "Enter a weight between 30 and 250 kg, with at most one decimal."
      : "Enter a height between 120 and 230 cm, with at most one decimal.";
  }

  // CG-02: the newest usable Health Connect record against the Profile value; the newer wins.
  // Out-of-range values are skipped and the next source is tried. On the same date the Profile value wins.
  function pickMeasurement(kind, records = [], profile = null) {
    const health = records.map(r => ({ value: Number(r.value), date: r.date, source: "health" }))
      .filter(r => r.date && inRange(kind, r.value))
      .sort((a, b) => b.date.localeCompare(a.date))[0] || null;
    const own = profile && inRange(kind, parse(profile.value))
      ? { value: Math.round(parse(profile.value) * 10) / 10, date: profile.date || "", source: "profile" } : null;
    if (health && own) return own.date && own.date >= health.date ? own : health;
    return own || health;
  }

  // CG-23..CG-27: what a Weight or Height field shows. `draft` is what the user typed; undefined is untouched.
  const BODY = { weight: { label: "Weight", unit: "kg", spoken: "kilograms", range: "30 to 250 kg" },
    height: { label: "Height", unit: "cm", spoken: "centimetres", range: "120 to 230 cm" } };
  const shownText = (kind, value) => kind === "weight" ? value.toFixed(1) : String(Math.round(value * 10) / 10);
  const bodyDate = (iso, today, long) => new Date(iso + "T12:00:00Z").toLocaleDateString("en-GB",
    { day: "numeric", month: long ? "long" : "short", ...(iso.slice(0, 4) === today.slice(0, 4) ? {} : { year: "numeric" }), timeZone: "UTC" });
  function bodyField(kind, draft, saved, records = [], today) {
    const meta = BODY[kind], current = pickMeasurement(kind, records, saved), newest = pickMeasurement(kind, records, null);
    const view = (text, lines, more = {}, heard = lines) => ({ text, lines, showsReading: false, restoresOnBlur: false, ...more,
      spoken: [meta.label, meta.spoken, text || "empty", ...heard.map(l => l.replace(/^From /, "from ").replace(/^Entered /, "entered "))].join(", ") });
    if (draft === undefined || (current && parse(draft) === current.value)) {
      const text = draft !== undefined ? draft : current ? shownText(kind, current.value) : "";
      if (!current) {
        const out = !inRange(kind, parse(saved?.value)) && records.length > 0;
        return view(text, out ? ["Health Connect's reading is outside " + meta.range + ". Enter your " + kind + "."] : []);
      }
      const reading = current.source === "health", source = reading ? "From Health Connect" : "Entered by you";
      const older = !reading && newest && newest.value !== current.value
        ? ["Health Connect has " + shownText(kind, newest.value) + " " + meta.unit + " from " + bodyDate(newest.date, today) + ". Your newer entry is used."] : [];
      const line = long => current.date ? source + ", " + bodyDate(current.date, today, long) : source;
      return view(text, [line(), ...older], { showsReading: reading && draft === undefined }, [line(true), ...older]);
    }
    if (!String(draft).trim()) {
      const removing = current?.source === "profile";
      const lines = !removing ? [] : [newest ? "Saving will use Health Connect: " + shownText(kind, newest.value) + " " + meta.unit + ", " + bodyDate(newest.date, today)
        : "Saving will remove your entry"];
      return view(draft, lines, { restoresOnBlur: !removing });
    }
    return view(draft, []);
  }
  // CG-24 / CG-25: what Save stores; undefined keeps the stored value and date, "" removes it.
  function bodySave(kind, draft, saved, records = []) {
    if (draft === undefined) return undefined;
    const current = pickMeasurement(kind, records, saved);
    if (!String(draft).trim()) return current?.source === "profile" ? "" : undefined;
    const value = parse(draft);
    if (!Number.isFinite(value) || (current && value === current.value)) return undefined;
    return String(value);
  }

  // CG-06: one source per completed day. Active calories above 0 win; otherwise steps above 0.
  function dayValue(day, weight) {
    const active = Number(day?.active), steps = Number(day?.steps);
    if (active > 0) return { value: active, kind: "active" };
    if (steps > 0) return { value: steps * weight / 3000, kind: "steps" };
    return null;
  }

  // CG-07: the goal's share of the 7-day mean over days with data, up to its cap, and only with 3 or more days.
  function activityCredit(days = [], weight, goalKey = "maintain") {
    const rule = creditRule(goalKey);
    const values = Array.from({ length: 7 }, (_, i) => dayValue(days[i], weight)).filter(Boolean);
    const daysWithData = values.length;
    const kinds = new Set(values.map(v => v.kind));
    const kind = kinds.size > 1 ? "mixed" : [...kinds][0] || null;
    if (daysWithData < MIN_DAYS) return { credit: 0, average: null, daysWithData, kind, capped: false, enough: false, rule };
    const average = values.reduce((total, v) => total + v.value, 0) / daysWithData;
    const share = round10(rule.share * average);
    return { credit: Math.min(rule.cap, share), average, daysWithData, kind, capped: share > rule.cap, enough: true, rule };
  }

  function activityLines(activity) {
    if (!activity.enough) return ["Not enough activity data in the last 7 days (" + activity.daysWithData + " of 7 days)"];
    const of = { active: "daily average of active calories", steps: "daily average of steps, as calories,", mixed: "daily average from active calories and steps" }[activity.kind];
    return [activity.rule.words + " of your " + kcal(Math.round(activity.average)) + " " + of + " over " + activity.daysWithData + " of the last 7 days",
      activity.capped && "Capped at " + kcal(activity.rule.cap)].filter(Boolean);
  }

  const measure = (m, unit) => {
    const value = unit === "kg" ? m.value.toFixed(1) : String(Math.round(m.value * 10) / 10);
    return value + " " + unit + " (" + (m.source === "health" ? "Health Connect, " + shortDate(m.date) : "Profile") + ")";
  };

  // CG-01..CG-08, CG-10: inputs are already chosen (see goalInputs). Returns the goal and its CG-14 lines,
  // or the missing items. `today` is the food day as YYYY-MM-DD.
  function calorieGoal({ today, birthYear, sex, goal, weight, height, days = [] }) {
    const missing = [];
    const year = parse(birthYear);
    const sexKey = normaliseSex(sex);
    if (!Number.isFinite(year)) missing.push("year");
    if (!sexKey) missing.push("sex");
    if (!weight) missing.push("weight");
    if (!height) missing.push("height");
    const age = Number.isFinite(year) ? Number(today.slice(0, 4)) - year : null;
    let ageIssue = null;
    if (age != null && age < 18) ageIssue = "Automatic goals are for adults 18 and over.";
    else if (age != null && age > 100) ageIssue = "Check your birth year in Personal information.";
    if (missing.length || ageIssue) return { ok: false, missing, ageIssue, rows: missing.map(key => ({ key, label: MISSING_ROWS[key] })) };

    const goalKey = normaliseGoal(goal) || "maintain";
    const resting = 10 * weight.value + 6.25 * height.value - 5 * age + (sexKey === "male" ? 5 : -161);
    const maintenance = round10(resting * 1.2);
    const step = round10(maintenance * 0.10);
    const adjustment = goalKey === "lose" ? -step : goalKey === "gain" ? step : 0;
    const floor = FLOOR[sexKey];
    const adjusted = maintenance + adjustment;
    const planned = Math.max(floor, adjusted);
    const floorRaise = planned - adjusted;
    const activity = activityCredit(days, weight.value, goalKey);
    const total = planned + activity.credit;

    const goalLabel = normaliseGoal(goal) ? "Goal: " + GOAL_LABELS[goalKey].toLowerCase() : "Goal not set, so maintaining";
    const line = (key, label, amount, text, sub = []) => ({ key, label, kcal: amount, text, sub,
      spoken: [label + ", " + (key === "needs" ? fmt.format(amount) + " kilocalories" : spokenSigned(amount)), ...sub].join(". ").replace(/%/g, " percent") });
    const lines = [
      line("needs", "Everyday needs", maintenance, kcal(maintenance)),
      line("goal", goalLabel, adjustment, signed(adjustment)),
      floorRaise > 0 && line("floor", "Raised to the " + kcal(floor) + " minimum", floorRaise, signed(floorRaise)),
      line("activity", "Recent activity", activity.credit, signed(activity.credit), activityLines(activity))
    ].filter(Boolean);
    const from = "From: " + age + " years, " + sexKey + ", " + measure(weight, "kg") + ", " + measure(height, "cm");
    const stale = weight.date && daysBetween(weight.date, today) > STALE_DAYS
      ? "Weighed more than a month ago. A newer weight gives a better estimate." : "";
    return { ok: true, goal: total, resting, maintenance, adjustment, goalKey, goalSet: !!normaliseGoal(goal), floor, floorRaise,
      planned, credit: activity.credit, activity, age, sex: sexKey, weight, height, lines, from, stale };
  }

  // Maps the preview's Profile draft and Health Connect fixture to the calculation's inputs (CG-02).
  function goalInputs(profile, health, today) {
    return {
      today, birthYear: profile.year, sex: profile.sex, goal: profile.goal,
      weight: pickMeasurement("weight", health?.weights || [], { value: profile.weightKg, date: profile.weightSaved }),
      height: pickMeasurement("height", health?.heights || [], { value: profile.heightCm, date: profile.heightSaved }),
      days: health?.days || []
    };
  }
  // CG-29: a word of care under a Fixed goal lower than Automatic would ever give; it never blocks Save.
  const LOW_FIXED_NOTE = "This is low for most adults. Check with a doctor or dietitian before eating this little.";
  function lowFixedNote(typed, sex) {
    const text = String(typed ?? "").trim();
    if (!/^[0-9]+$/.test(text)) return "";
    return Number(text) >= 500 && Number(text) < (FLOOR[normaliseSex(sex)] || FLOOR.female) ? LOW_FIXED_NOTE : "";
  }
  // CG-12: the user has chosen when both stored modes are present and the same.
  const modeChosen = profile => (profile?.calorieMode === "automatic" || profile?.calorieMode === "fixed") && profile.calorieMode === profile.proteinMode;
  // CG-11: one mode for calories and protein. Unchosen is Fixed only with a typed number.
  function calorieMode(profile) {
    if (modeChosen(profile)) return profile.calorieMode;
    return String(profile?.calories ?? "").trim() || String(profile?.protein ?? "").trim() ? "fixed" : "automatic";
  }

  // CG-22: invented fixtures with the spec table's numbers. Dates are relative to the food day.
  const addDays = (iso, n) => { const d = new Date(iso + "T12:00:00Z"); d.setUTCDate(d.getUTCDate() + n); return d.toISOString().slice(0, 10); };
  const every = day => Array.from({ length: 7 }, () => ({ ...day }));
  const FIXTURES = {
    demo: { label: "Demo: maintain weight, 400 active kcal a day", goal: 2440,
      profile: t => ({ year: Number(t.slice(0, 4)) - 30, sex: "Male", goal: "Maintain weight", weightKg: "", weightSaved: "", heightCm: "175", heightSaved: addDays(t, -20) }),
      health: t => ({ weights: [{ value: 75.0, date: addDays(t, -3) }], heights: [],
        days: [6400, 5540, 4135, 5326, 4878, 4230, 5930].map(steps => ({ active: 400, steps })) }) },
    e1: { label: "E1: lose weight, 400 active kcal a day", goal: 2040,
      profile: t => ({ year: Number(t.slice(0, 4)) - 30, sex: "Male", goal: "Lose weight", weightKg: "", weightSaved: "", heightCm: "175", heightSaved: addDays(t, -20) }),
      health: t => ({ weights: [{ value: 75.0, date: addDays(t, -3) }], heights: [], days: every({ active: 400 }) }) },
    e3: { label: "E3: raised to the minimum", goal: 1220,
      profile: t => ({ year: Number(t.slice(0, 4)) - 70, sex: "Female", goal: "Lose weight", weightKg: "45.0", weightSaved: addDays(t, -2), heightCm: "150", heightSaved: addDays(t, -2) }),
      health: () => ({ weights: [], heights: [], days: every({ steps: 2000 }) }) },
    e4: { label: "E4: activity credit capped", goal: 3650,
      profile: t => ({ year: Number(t.slice(0, 4)) - 25, sex: "Male", goal: "Gain weight", weightKg: "90.0", weightSaved: addDays(t, -4), heightCm: "185", heightSaved: addDays(t, -4) }),
      health: () => ({ weights: [], heights: [], days: every({ active: 1200 }) }) },
    e5: { label: "E5: too few days of activity", goal: 1840,
      profile: t => ({ year: Number(t.slice(0, 4)) - 30, sex: "Male", goal: "Lose weight", weightKg: "", weightSaved: "", heightCm: "175", heightSaved: addDays(t, -20) }),
      health: t => ({ weights: [{ value: 75.0, date: addDays(t, -3) }], heights: [], days: [{ active: 600 }, {}, {}, { active: 600 }, {}, {}, {}] }) },
    m1: { label: "M1: sex not set", goal: null,
      profile: t => ({ year: Number(t.slice(0, 4)) - 30, sex: "", goal: "Lose weight", weightKg: "", weightSaved: "", heightCm: "175", heightSaved: addDays(t, -20) }),
      health: t => ({ weights: [{ value: 75.0, date: addDays(t, -3) }], heights: [], days: every({ active: 400 }) }) }
  };
  function fixture(id, today) {
    const f = FIXTURES[id];
    return f ? { id, label: f.label, goal: f.goal, profile: { ...f.profile(today), calorieMode: "automatic", proteinMode: "automatic" }, health: f.health(today) } : null;
  }

  return { calorieGoal, goalInputs, pickMeasurement, bodyField, bodySave, activityCredit, dayValue, round10, fieldReason, lowFixedNote, modeChosen, calorieMode, normaliseSex, normaliseGoal,
    fixture, fixtureIds: Object.keys(FIXTURES), ESTIMATE, GOAL_LABELS, RANGES, CAP, signed, kcal, addDays };
})();
if (typeof module === "object") module.exports = PreviewCalorieGoal;
