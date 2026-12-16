"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const css = fs.readFileSync(path.join(__dirname, "styles.css"), "utf8");
const js = fs.readFileSync(path.join(__dirname, "app.js"), "utf8");
test("LK-22 preview overlays the photo remove target without adding row height", () => {
  assert.match(css, /\.photo-attachment\s*\{[^}]*position:\s*relative;[^}]*width:\s*68px;[^}]*height:\s*68px/);
  assert.match(css, /\.photo-attachment > \.look\s*\{[^}]*width:\s*68px;[^}]*height:\s*68px/);
  assert.match(css, /\.photo-attachment > \.icon-button\s*\{[^}]*position:\s*absolute;[^}]*top:\s*0;[^}]*right:\s*0;[^}]*width:\s*48px;[^}]*height:\s*48px/);
  assert.match(js, /"Remove photo " \+ \(index \+ 1\)/);
  assert.match(css, /\.composer \.send\s*\{[^}]*width:\s*48px;[^}]*height:\s*48px/);
  assert.match(js, /act\("look proposal-edit", "Edit "/);
  assert.match(css, /button\.proposal-edit\s*\{[^}]*min-height:\s*48px/);
});
