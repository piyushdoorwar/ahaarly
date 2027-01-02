"use strict";
// Spec 45: allergen warnings from fixed word lists, the same rules as core/allergen/AllergenCheck.kt. The table below
// is generated from AllergenWords.kt.
const PreviewAllergen = (() => {
  const TABLE = {
    peanuts: ["peanut, groundnut, ground nut, monkey nut, arachis, moongphali, mungfali, मूंगफली, nut, mixed nuts, dry fruit, mewa",
      "betel nut, areca nut, nut meg, coco nut"],
    tree_nuts: ["almond, badam, बादाम, cashew, kaju, काजू, walnut, akhrot, अखरोट, pistachio, pista, पिस्ता, hazelnut, pecan, macadamia, brazil nut, pine nut, chilgoza, chestnut, chironji, marzipan, praline, gianduja, nut, mixed nuts, dry fruit, mewa",
      "water chestnut, betel nut, areca nut, nut meg, coco nut"],
    milk: ["milk, dairy, milk solids, whey, casein, caseinate, lactose, butter, buttermilk, butterscotch, ghee, cream, cheese, paneer, curd, dahi, yogurt, yoghurt, khoya, khoa, mawa, malai, chhena, chena, lassi, chaas, chhaas, rabri, shrikhand, makhan, makkhan, doodh, dudh, दूध, दही, पनीर, घी, मक्खन, मलाई, खोया, मावा, छाछ, लस्सी",
      "coconut milk, coconut cream, cream of coconut, coconut butter, soy milk, soya milk, almond milk, oat milk, rice milk, cashew milk, peanut milk, peanut butter, almond butter, cashew butter, nut butter, cocoa butter, shea butter, kokum butter, mango butter, apple butter, butter beans, cream of tartar, milk thistle, नारियल दूध, नारियल का दूध, सोया दूध"],
    egg: ["egg, egg white, egg yolk, albumen, egg albumin, mayonnaise, mayo, meringue, omelette, omelet, lysozyme, anda, anday, ande, अंडा, अंडे, अण्डा",
      "eggless mayonnaise, eggless mayo, vegan mayonnaise, vegan mayo, egg replacer, egg plant"],
    fish: ["fish, anchovy, anchovies, sardine, tuna, salmon, cod, mackerel, bangda, pomfret, surmai, kingfish, rohu, katla, hilsa, ilish, bombil, machli, machhli, मछली",
      ""],
    shellfish: ["crustacean, shellfish, shrimp, prawn, crab, lobster, crayfish, krill, jhinga, झींगा, kekda, केकड़ा",
      "crab apple"],
    molluscs: ["mollusc, mollusk, shellfish, mussel, oyster, clam, squid, calamari, octopus, scallop, snail, cuttlefish, whelk",
      "oyster mushroom"],
    gluten: ["wheat, gluten, barley, rye, oat, spelt, semolina, suji, sooji, rava, maida, atta, durum, emmer, khapli, triticale, seitan, bulgur, couscous, dalia, malt, malt extract, गेहूं, गेहूँ, मैदा, सूजी, आटा",
      "rice atta, ragi atta, bajra atta, jowar atta, maize atta, corn atta, kuttu atta, singhara atta, rice rava, idli rava, rice semolina, corn semolina, wheat glucose syrup, wheat dextrose, wheat maltodextrin, barley glucose syrup"],
    soy: ["soy, soya, soybean, soyabean, soya bean, tofu, edamame, tempeh, miso, सोया, सोयाबीन",
      ""],
    sesame: ["sesame, til, tahini, gingelly, benne, तिल",
      ""],
    mustard: ["mustard, sarson, rai, kasundi, सरसों, राई",
      ""],
    celery: ["celery, celeriac",
      ""],
    lupin: ["lupin, lupine",
      ""],
    sulphites: ["sulphite, sulfite, sulphur dioxide, sulfur dioxide, metabisulphite, metabisulfite, bisulphite, bisulfite",
      ""]
  };
  const LABELS = { peanuts: "peanuts", tree_nuts: "tree nuts", milk: "milk", egg: "egg", fish: "fish", shellfish: "shellfish",
    molluscs: "molluscs", gluten: "wheat or gluten", soy: "soy", sesame: "sesame", mustard: "mustard", celery: "celery",
    lupin: "lupin", sulphites: "sulphites" };
  const GENERIC = ["nut", "mixed nuts", "dry fruit", "mewa"];
  const DISH_NOTE = "Dishes and typed foods are checked for allergies by name only, not by ingredients.";
  const WHEAT_BREAD = "Usually made with wheat. Check.";
  const NONE_FOUND = "None of your allergies found in the ingredients we read. Check the pack.";
  const NOT_CHECKED = "Allergens not checked. Check the pack.";
  const PARTLY = "Ingredients not fully checked. Check the pack.";
  const OTHER_NOT_CHECKED = "Allergens not checked for your Other allergy. Describe it in Food preferences.";
  const UNKNOWN_NOT_CHECKED = "Allergens not checked for your Other allergy.";
  const HELPER = "Ahaarly looks for these exact words only.";
  const PREFERENCES_TEXT = "Warnings can miss things. Check the pack.";
  const summary = count => count <= 0 ? "" : count === 1 ? "1 item may have one of your allergies" : count + " items may have your allergies";
  const fold = word => word.toLowerCase().normalize("NFD").replace(/[\u0300-\u036f]/g, "").normalize("NFC");
  const WORD = /[\p{L}\p{M}\p{N}]+/gu;
  const phrase = text => (text.match(WORD) || []).map(fold);
  const list = text => text ? text.split(", ").map(phrase).filter(p => p.length).sort((a, b) => b.length - a.length) : [];

  function parse(text) {
    const sentences = [[]];
    let last = 0;
    for (const found of text.matchAll(WORD)) {
      const gap = text.slice(last, found.index);
      const decimal = gap === "." && last > 0 && /\d/.test(text[last - 1]) && /^\d/.test(found[0]);
      if (!decimal && /[.;\n!?\u0964]/.test(gap) && sentences.at(-1).length) sentences.push([]);
      sentences.at(-1).push({ word: fold(found[0]), start: found.index, end: found.index + found[0].length, broken: /[,()\[\]{}:/|]/.test(gap) });
      last = found.index + found[0].length;
    }
    const kept = sentences.filter(s => s.length);
    const hasList = kept.some(s => {
      const starts = [precautionStart(s), negationStart(s)].filter(i => i >= 0);
      return !startsStatement(s) && (!starts.length || s.slice(0, Math.min(...starts) + 1).some(t => t.broken));
    });
    return { original: text, sentences: kept, hasList, readable: readable(text) };
  }
  function readable(text) {
    let depth = 0;
    for (const c of text) {
      if (c === "(" || c === "[") depth++;
      if (c === ")" || c === "]") depth--;
      if (depth < 0) return false;
    }
    const end = text.trim().replace(/\.+$/, "").trim().toLowerCase();
    if (depth !== 0 || end.endsWith(",") || end.endsWith(" and") || end === "and") return false;
    const letters = text.match(/\p{L}/gu) || [];
    const foreign = letters.filter(c => !/[\p{Script=Latin}\p{Script=Devanagari}]/u.test(c)).length;
    // AW-06: Vietnamese is written in Latin letters, but the word lists do not hold its words.
    const vietnamese = (text.normalize("NFC").match(/[\u0103\u0102\u0111\u0110\u01a1\u01a0\u01b0\u01af\u1ea0-\u1ef9]/g) || []).length;
    return foreign * 5 <= letters.length && vietnamese < 3;
  }
  const sameWord = (written, listed) => written === listed || written === listed + "s" ||
    (written === listed + "es" && /(s|x|o|ch|sh)$/.test(listed));
  const phraseAt = (s, at, words) => at >= 0 && at + words.length <= s.length && words.every((word, i) => {
    const token = s[at + i];
    if (i > 0 && token.broken) return false;
    return i === words.length - 1 ? sameWord(token.word, word) : token.word === word;
  });
  const find = (s, text) => { const words = phrase(text); return s.findIndex((_, i) => phraseAt(s, i, words)); };
  const PRECAUTIONS = ["may contain", "may also contain", "may have traces of", "traces of", "not suitable for", "not free from", "on a line", "shared equipment"];
  function precautionStart(s) {
    const starts = PRECAUTIONS.map(p => find(s, p)).filter(i => i >= 0);
    s.forEach((token, i) => {
      const facility = ["facility", "factory", "plant", "unit", "premises"].includes(token.word) && s.slice(Math.max(0, i - 3), i).some(t => t.word === "in");
      if (facility && s.slice(i + 1).some(t => ["processes", "processed", "handles", "uses"].includes(t.word))) starts.push(i);
    });
    return starts.length ? Math.min(...starts) : -1;
  }
  function negationStart(s) {
    const starts = ["free from", "does not contain", "contains no"].map(p => find(s, p)).filter(i => i >= 0 && !(i > 0 && s[i - 1].word === "not"));
    return starts.length ? Math.min(...starts) : -1;
  }
  function startsStatement(s) {
    if (["allergen", "allergens", "allergy"].includes(s[0].word)) return true;
    const at = s.findIndex(t => t.word === "contains");
    if (at < 0 || s[at + 1]?.word === "no") return false;
    return s.slice(0, at).every(t => ["allergen", "allergens", "allergy", "information", "advice", "info", "also"].includes(t.word));
  }
  const CODES = Array.from({ length: 9 }, (_, i) => String(220 + i));
  function matches(target, text, name) {
    const words = list(target.words), ignored = list(target.ignored);
    const generic = ["peanuts", "tree_nuts"].includes(target.id) ? GENERIC.map(p => phrase(p).join(" ")) : [];
    const bracketed = target.id !== "sulphites" ? [] : [...text.original.matchAll(/(?:preservative|antioxidant|improver|conditioner|treatment agent)s?\s*[(\[]([^)\]]*)/gi)]
      .map(m => [m.index + m[0].length - m[1].length, m.index + m[0].length]);
    return text.sentences.flatMap(s => {
      const precaution = name ? -1 : precautionStart(s), negatedFrom = negationStart(s), statement = !name && startsStatement(s);
      const found = [];
      for (let i = 0; i < s.length;) {
        const skip = ignored.find(p => phraseAt(s, i, p));
        if (skip) { i += skip.length; continue; }
        const hit = words.find(p => phraseAt(s, i, p));
        let size = hit ? hit.length : 0;
        const isGeneric = !!hit && generic.includes(hit.join(" "));
        if (target.id === "sulphites") {
          const word = s[i].word, bare = word.replace(/^ins/, "").replace(/^e/, "");
          if (["ins", "e"].includes(word) && CODES.includes(s[i + 1]?.word)) size = 2;
          else if (bare !== word && CODES.includes(bare)) size = 1;
          else if (CODES.includes(word) && bracketed.some(([a, b]) => s[i].start >= a && s[i].start < b)) size = 1;
        }
        if (size) { found.push({ from: i, to: i + size - 1, generic: isGeneric }); i += size; } else i++;
      }
      const negated = new Set();
      s.forEach((token, i) => {
        const next = token.word === "no" && s[i + 1]?.word === "added" ? i + 2 : ["no", "without"].includes(token.word) ? i + 1 : -1;
        if (next < 0) return;
        for (let index = found.findIndex(f => f.from === next); index >= 0;) {
          negated.add(index);
          const after = found[index].to + 1;
          index = ["or", "and"].includes(s[after]?.word) ? found.findIndex(f => f.from === after + 1) : -1;
        }
      });
      return found.filter((f, i) => !negated.has(i) && !(negatedFrom >= 0 && f.from > negatedFrom) &&
        !(s[f.to + 1]?.word === "free" && !s[f.to + 1].broken && s[f.to + 2]?.word !== "from"))
        .map(f => ({ kind: name ? "name" : precaution >= 0 && f.from >= precaution ? "may" : statement ? "statement" : "list",
          written: text.original.slice(s[f.from].start, s[f.to].end), generic: f.generic }));
    });
  }
  const shown = found => {
    const distinct = [...new Map(found.map(m => [m.written.toLowerCase(), m.written])).values()];
    return distinct.slice(0, 3).join(", ") + (distinct.length > 3 ? " and " + (distinct.length - 3) + " more" : "");
  };
  const cap = text => text.charAt(0).toUpperCase() + text.slice(1);
  function line(target, texts, names) {
    // AW-07: a listed phrase split over two lines. Only ever adds a match.
    const wrapped = x => !x.original.includes("\n") ? [] : matches(target, parse(x.original.replace(/\n/g, " ")), false)
      .filter(m => m.written.includes(" ") && !x.original.includes(m.written));
    const inText = texts.flatMap(x => [...matches(target, x, false), ...wrapped(x)]);
    const contains = inText.filter(m => m.kind === "list" || m.kind === "statement");
    const a = target.label;
    if (contains.length) {
      const specific = contains.filter(m => !m.generic);
      if (!specific.length) return "Contains nuts. " + cap(a) + " is one of your allergies; check which nut.";
      const listed = specific.filter(m => m.kind === "list");
      return listed.length ? "Contains " + a + ", one of your allergies (ingredients: " + shown(listed) + ")"
        : "Contains " + a + ", one of your allergies (the pack says Contains: " + shown(specific) + ")";
    }
    const may = inText.filter(m => m.kind === "may");
    if (may.length) return "The pack says it may contain " + shown(may) + ". " + cap(a) + " is one of your allergies.";
    const named = names.flatMap(x => matches(target, x, true));
    return named.length ? "Looks like " + a + ", one of your allergies (name: " + shown(named) + ")" : "";
  }
  // AW-10a: foods named side by side are read one by one.
  const BREADS = "roti, chapati, chapatti, phulka, paratha, naan, kulcha, puri, bhatura, bread, रोटी, चपाती, पराठा".split(", ");
  const GRAINS = "bajra, jowar, ragi, rice, maize, makki, corn, kuttu, singhara, gluten free".split(", ");
  const wheatBread = name => name.sentences.some(s => {
    const parts = [[]];
    s.forEach((token, i) => {
      if (["and", "with"].includes(token.word)) { parts.push([]); return; }
      if (token.broken || i && /[&+]/.test(name.original.slice(s[i - 1].end, token.start))) parts.push([]);
      parts.at(-1).push(token);
    });
    return parts.some(part => BREADS.some(word => find(part, word) >= 0) && !GRAINS.some(word => find(part, word) >= 0));
  });
  const otherTerms = text => [...new Map(String(text || "").split(/[,;&]|\band\b/i).map(s => s.trim()).filter(s => s.length >= 3)
    .map(s => [s.toLowerCase(), s])).values()].slice(0, 10);

  // food: { name, ingredients, packaged }. Returns { lines: [{text, warning}], dishUnmatched, warns }.
  function check(allergies, other, food) {
    const chosen = allergies || [];
    if (!chosen.length) return { lines: [], dishUnmatched: false, warns: false };
    const targets = Object.keys(LABELS).filter(id => chosen.includes(id)).map(id => ({ id, label: LABELS[id], words: TABLE[id][0], ignored: TABLE[id][1] }));
    const terms = chosen.includes("other") ? otherTerms(other) : [];
    terms.forEach(term => targets.push({ id: "other:" + term, label: term.toLowerCase(), words: term, ignored: "" }));
    const unusable = chosen.includes("other") && !terms.length;
    const unknown = chosen.some(id => id !== "other" && !TABLE[id]);
    const texts = [food.ingredients].map(x => String(x || "").trim()).filter(Boolean).map(parse);
    const names = [food.name].map(x => String(x || "").trim()).filter(Boolean).map(parse);
    const packaged = food.packaged || texts.length > 0;
    const lines = targets.map(target => line(target, texts, names) || (target.id === "gluten" && !packaged && names.some(wheatBread) ? WHEAT_BREAD : ""))
      .filter(Boolean).map(text => ({ text, warning: true }));
    const checked = texts.some(x => x.hasList && x.readable) && !texts.some(x => /^\s*translated\s+from\b/im.test(x.original));
    let dishUnmatched = false, note = "";
    if (!packaged) dishUnmatched = !lines.length;
    else if (lines.length) note = checked ? "" : PARTLY;
    else note = !checked ? NOT_CHECKED : unusable ? OTHER_NOT_CHECKED : unknown ? UNKNOWN_NOT_CHECKED : NONE_FOUND;
    const warns = lines.length > 0;
    if (note) lines.push({ text: note, warning: false });
    return { lines, dishUnmatched, warns };
  }
  const isPackaged = f => Boolean(f.code || f.source === "label_photo" || f.source === "web_search" || f.webResult || (f.brand && f.size));

  // AW-23: invented fixtures.
  const FIXTURES = {
    v1: { allergies: ["milk"], food: { name: "Test biscuit", brand: "Example", size: "100 g", ingredients: "Sugar, whey powder, salt" } },
    v5: { allergies: ["milk"], food: { name: "Test cocoa", brand: "Example", size: "100 g", ingredients: "Ingredients: cocoa. May contain milk." } },
    v10: { allergies: ["tree_nuts"], food: { name: "Test chocolate", brand: "Example", size: "50 g", ingredients: "sugar, cocoa\nContains: Nut" } },
    v13: { allergies: ["milk"], food: { name: "Test cream bun", brand: "Example", size: "60 g", ingredients: "Sugar, milk solids (" } },
    v18: { allergies: ["milk"], food: { name: "Dal tadka", brand: "", size: "", ingredients: "" } },
    v20: { allergies: ["milk"], food: { name: "Toned Milk", brand: "Example", size: "500 mL", ingredients: "" } },
    unchecked: { allergies: ["egg"], food: { name: "Test crackers", brand: "Example", size: "80 g", ingredients: "" } }
  };
  const fixture = id => FIXTURES[id] ? { id, ...FIXTURES[id] } : null;

  return { check, summary, isPackaged, fixture, DISH_NOTE, HELPER, PREFERENCES_TEXT };
})();
if (typeof module === "object") module.exports = PreviewAllergen;
