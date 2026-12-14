"use strict";
const test=require("node:test"),assert=require("node:assert/strict"),fs=require("node:fs"),path=require("node:path");
const coverage=require("./coverage.json");
test("LK-25 every declared preview page and overlay has one traceability entry",()=>{
 const source=fs.readFileSync(path.join(__dirname,"views.js"),"utf8");
 const page=source.slice(source.indexOf("function page(s, ui)"),source.indexOf("function overlay(s, ui"));
 const overlay=source.slice(source.indexOf("function overlay(s, ui"),source.indexOf("  // LK-20/24:"));
 const ids=s=>[...new Set([...s.matchAll(/case "([^"]+)":/g)].map(m=>m[1]))].sort();
 assert.deepEqual(coverage.pages.map(p=>p[0]).sort(),ids(page));
 assert.deepEqual(Object.values(coverage.overlays).flat().sort(),ids(overlay));
 assert.ok(coverage.pages.every(row=>row[1]&&row[2]));
});
