"use strict";
// UC-22 / UC-09 / ON-17 / BK-28: removed sentences stay removed from the preview's string literals.
const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const removed = [
  "Nutrition estimates can be wrong and are not medical advice.",
  "Your food log, chats and photos stay on this phone",
  "Next: a few permissions",
  "Android asks for each one in turn.",
  "You can change this later in Settings > Backup.",
  "New accounts start with none.",
  "Here is where things stand.",
  "Credits are Ahaarly's unit and have no cash value.",
  "Existing notes retained; edits have a 300-character limit.",
  "Hosted AI credentials are not included.",
  "Hosted AI balance",
];
const files = ["views.js", "app.js", "demo.js", "onboarding.js", "navigation-review.js"]
  .map(name => path.join(__dirname, name)).filter(file => fs.existsSync(file));
const literals = () => files.flatMap(file => [...fs.readFileSync(file, "utf8").matchAll(/"([^"\n]*)"/g)]
  .map(m => [path.basename(file), m[1]]));
test("UC-22 ON-17 removed sentences do not appear in preview strings", () => {
  const strings = literals();
  assert.ok(strings.length > 100);
  for (const sentence of removed)
    assert.deepEqual(strings.filter(([, s]) => s.includes(sentence)).map(([f]) => f), [], sentence);
});
test("UC-09 no preview string says hosted AI", () => {
  assert.deepEqual(literals().filter(([, s]) => /hosted ai/i.test(s)), []);
});
