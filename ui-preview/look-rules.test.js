"use strict";
// Spec 30 LK-54..61: the calmer look, checked in the preview stylesheets and markup.
const test=require("node:test"),assert=require("node:assert/strict"),fs=require("node:fs"),path=require("node:path");
const read=f=>fs.readFileSync(path.join(__dirname,f),"utf8");
const css=["styles.css","design.css"].map(read).join("\n");
// Every rule whose selector list mentions the class, with its declarations.
const rulesFor=(source,needle)=>[...source.replace(/\/\*[\s\S]*?\*\//g,"").matchAll(/([^{}]+)\{([^{}]*)\}/g)]
  .filter(([,sel])=>sel.includes(needle)).map(([,sel,body])=>({sel:sel.trim(),body}));

test("LK-54 the page band is one flat fill with no shapes and a one-colour title",()=>{
  const band=rulesFor(css,".page-band");
  assert.ok(band.some(r=>/background:\s*var\(--bandStart\)/.test(r.body)));
  for(const r of band){
    assert.doesNotMatch(r.body,/gradient|box-shadow/,r.sel);
    assert.doesNotMatch(r.sel,/::?(before|after)|h1 span/,r.sel);
    assert.doesNotMatch(r.body,/bandHighlight/,r.sel);
  }
  assert.ok(band.some(r=>r.sel===".page-band"&&/border-radius:\s*16px/.test(r.body)));
  assert.match(read("app.js"),/el\("h1", "", view\.title\)/);
});
