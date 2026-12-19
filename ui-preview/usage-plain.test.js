const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./views.js");

const nodes = root => { const out = []; const walk = n => { if (!n || typeof n !== "object") return; if (Array.isArray(n)) return n.forEach(walk); out.push(n); Object.values(n).forEach(v => { if (v && typeof v === "object") walk(v); }); }; walk(root); return out; };

test("UL-09 Usage shows credits by four plain features and no model or token text", () => {
  const s = V.seed();
  const view = nodes(V.page(s, { page: "usage", fields: {}, data: {}, settingsDetails: { usageCalls: true } }));
  const texts = view.map(n => n.text).filter(Boolean);
  assert.ok(!texts.some(text => /Claude|[Tt]okens?\b|cache/.test(text)));
  const rows = view.filter(n => n.type === "usageSwatch");
  assert.deepEqual(rows.map(r => r.label), ["Chat", "My Foods", "Barcode lookups", "Chat titles"]);
  assert.deepEqual(rows.map(r => r.value), ["0.36", "0.00", "0.12", "0.02"]);
  assert.ok(texts.includes("Where credits went"));
  assert.ok(texts.some(text => text.startsWith("4 AI requests")));
  assert.ok(texts.includes("1 request is still being counted."));
});

test("UL-09 label-photo purposes count toward the feature they came from", () => {
  assert.equal(V.usageFeature("My Foods label image"), "My Foods");
  assert.equal(V.usageFeature("Chat label text"), "Chat");
  assert.equal(V.usageFeature("Something new"), "Chat");
});
