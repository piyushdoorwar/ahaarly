const test = require("node:test");
const assert = require("node:assert/strict");
const V = require("./views.js");
const D = require("./demo.js");

const nodes = root => { const out = []; const walk = n => { if (!n || typeof n !== "object") return; if (Array.isArray(n)) return n.forEach(walk); out.push(n); Object.values(n).forEach(v => { if (v && typeof v === "object") walk(v); }); }; walk(root); return out; };
const detail = (s, id) => V.page(s, { page: "foodDetail", fields: {}, data: { id } });

test("PK-17b food detail shows one small share line at the bottom, no heading", () => {
  const s = V.seed();
  const view = detail(s, 4);
  const all = nodes(view);
  const texts = all.map(n => n.text).filter(Boolean);
  assert.ok(!texts.includes("Shared catalog"));
  const line = all.find(n => n.type === "row" && n.mode === "catalog-share-line");
  assert.ok(line, "share line present");
  const text = nodes(line).find(n => n.text)?.text;
  assert.equal(text, "Shared with Ahaarly");
  assert.equal(nodes(line).find(n => n.text)?.style ?? "label", "label");
  // It is the last block of the detail body, after the nutrition label.
  const body = all.find(n => n.className === "food-detail" || n.props?.className === "food-detail") || view;
  const children = (body.children || []).filter(Boolean);
  assert.equal(children[children.length - 1], line);
});

test("PK-17b only barcode foods get a line; missing brand or pack size no longer blocks", () => {
  assert.equal(D.catalogShareLine({ name: "Homemade dal", kcal: 210, p: 11, c: 27, f: 7 }), null);
  const pack = { name: "Invented crackers", code: "8901234567890", source: "label_photo", kcal: 400, p: 8, c: 56, f: 16 };
  assert.deepEqual(D.catalogShareLine(pack), { text: "Not sent yet", action: "Send now" });
  assert.equal(D.catalogShareLine({ ...pack, source: "manual" }).text, "Not shared: typed or estimated nutrition");
  assert.equal(D.catalogShareLine({ ...pack, f: undefined }).text, "Not shared: needs energy, protein, carbs and fat");
  assert.deepEqual(D.catalogShareLine({ ...pack, catalogShare: "failed" }), { text: "Not sent yet", action: "Try again" });
  assert.equal(D.catalogShareLine(pack, { shareCatalogProducts: false }).text, "Not shared: sharing is off or you're signed out");
});
