const test = require("node:test");
const assert = require("node:assert/strict");
const A = require("./allergen.js");

const pack = (allergy, ingredients, name = "Test pack", other = "") =>
  A.check([allergy], other, { name, ingredients, packaged: true }).lines.map(l => l.text);
const contains = (a, w) => "Contains " + a + ", one of your allergies (ingredients: " + w + ")";
const NONE = ["None of your allergies found in the ingredients we read. Check the pack."];
const PARTLY = "Ingredients not fully checked. Check the pack.";

test("AW-22 V1 to V25", () => {
  assert.deepEqual(pack("milk", "Sugar, whey powder, salt"), [contains("milk", "whey")]);
  assert.deepEqual(pack("milk", "Rice, coconut milk, salt"), NONE);
  assert.deepEqual(pack("milk", "Peanut butter, cocoa butter"), NONE);
  assert.deepEqual(pack("peanuts", "Peanut butter, salt"), [contains("peanuts", "Peanut")]);
  assert.deepEqual(pack("milk", "Ingredients: cocoa. May contain milk."), ["The pack says it may contain milk. Milk is one of your allergies.".replace("contain milk", "contain milk")]);
  assert.deepEqual(pack("milk", "Free from milk, egg and soy.\noats, salt"), NONE);
  assert.deepEqual(pack("egg", "No added egg. Ingredients: wheat flour, egg white"), [contains("egg", "egg white")]);
  assert.deepEqual(pack("gluten", "Rice atta, ragi atta"), NONE);
  assert.deepEqual(pack("gluten", "Maida, sugar"), [contains("wheat or gluten", "Maida")]);
  assert.deepEqual(pack("tree_nuts", "sugar, cocoa\nContains: Nut"), ["Contains nuts. Tree nuts is one of your allergies; check which nut."]);
  assert.deepEqual(pack("peanuts", "Sugar, areca nut, coconut, nutmeg"), NONE);
  assert.deepEqual(pack("milk", "चीनी, दूध पाउडर"), [contains("milk", "दूध")]);
  assert.deepEqual(pack("milk", "Sugar, milk solids ("), [contains("milk", "milk solids"), PARTLY]);
  assert.deepEqual(pack("soy", "Emulsifier (322), sugar"), NONE);
  assert.deepEqual(pack("sulphites", "Dough conditioner (223)"), [contains("sulphites", "223")]);
  assert.deepEqual(pack("sulphites", "Energy 223 kcal", "Energy 223 kcal"), NONE);
  assert.deepEqual(A.check(["milk"], "", { name: "Paneer tikka" }).lines.map(l => l.text), ["Looks like milk, one of your allergies (name: Paneer)"]);
  for (const [allergy, name] of [["milk", "Dal tadka"], ["gluten", "Bajra roti"]])
    assert.deepEqual(A.check([allergy], "", { name }), { lines: [], dishUnmatched: true, warns: false });
  assert.deepEqual(pack("milk", "", "Toned Milk"), ["Looks like milk, one of your allergies (name: Milk)", PARTLY]);
  assert.deepEqual(pack("other", "kiwi pulp", "Test pack", "kiwi, ajinomoto"), [contains("kiwi", "kiwi")]);
  assert.match(pack("other", "sugar")[0], /not checked for your Other allergy/);
  assert.deepEqual(pack("fish", "Fishless seasoning, salt"), NONE);
  assert.match(pack("milk", "Not suitable for people with milk allergy")[0], /may contain milk/);
  assert.deepEqual(A.check([], "", { name: "Milk", ingredients: "milk" }).lines, []);
});

test("AW-14 no wording says safe or free", () => {
  for (const text of [A.DISH_NOTE, A.HELPER, A.PREFERENCES_TEXT, A.summary(1), A.summary(2), ...NONE, PARTLY])
    assert.doesNotMatch(text, /\b(safe|free)\b/i);
});

test("AW-10a wheat breads get a reminder by name, never a claim", () => {
  const dish = name => A.check(["gluten"], "", { name });
  for (const name of ["2 rotis", "Aloo paratha", "Garlic naan", "रोटी", "2 rotis and rice", "Rice with chapati", "Dal, rice, puri", "Roti + corn salad"])
    assert.deepEqual(dish(name), { lines: [{ text: "Usually made with wheat. Check.", warning: true }], dishUnmatched: false, warns: true }, name);
  for (const name of ["Bajra roti", "Rice roti", "Makki ki roti", "Gluten-free bread", "Breadfruit curry"])
    assert.deepEqual(dish(name), { lines: [], dishUnmatched: true, warns: false }, name);
  assert.deepEqual(dish("Atta roti").lines.map(l => l.text), ["Looks like wheat or gluten, one of your allergies (name: Atta)"]);
  assert.ok(!pack("gluten", "", "Milk bread").some(text => /Usually made/.test(text)));
});

test("AW-06 a translated or Vietnamese list warns but never counts as checked", () => {
  const text = (allergy, ingredients) => A.check([allergy], "", { name: "Test pack", ingredients, packaged: true }).lines.map(line => line.text);
  const thai = "Translated from Thai:\nRice flour, coconut, milk powder, salt";
  assert.match(text("milk", thai)[0], /^Contains milk/);
  assert.equal(text("milk", thai)[1], "Ingredients not fully checked. Check the pack.");
  for (const list of [thai, "Rice flour, salt\n" + thai, "Bột mì, đường, dầu thực vật, muối, nước mắm"])
    assert.deepEqual(text("fish", list), ["Allergens not checked. Check the pack."]);
  assert.match(text("fish", "Wheat flour, crème fraîche, jalapeño, salt")[0], /^None of your allergies found/);
});
