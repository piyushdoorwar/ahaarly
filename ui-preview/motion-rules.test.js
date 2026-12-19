"use strict";
// Spec 30 LK-62..82: motion and micro-interactions in the preview.
const test=require("node:test"),assert=require("node:assert/strict"),fs=require("node:fs"),path=require("node:path");
const M=require("./motion.js");
const read=f=>fs.readFileSync(path.join(__dirname,f),"utf8");
const css=["styles.css","design.css"].map(read).join("\n");

test("LK-62 one motion scale shared by the stylesheets and the scripts",()=>{
  for(const [name,value] of Object.entries(M.ms)) assert.match(css,new RegExp(`--motion-${name}: ${value}ms;`),name);
  for(const [name,value] of Object.entries(M.ease)) assert.ok(css.includes(`--ease-${name==="standard"?"standard":name}: ${value};`),name);
  assert.equal(M.ms.small,150);assert.equal(M.ms.credits,600);assert.ok(M.ms.page<=400);
  // Transitions and animations in the stylesheets read the tokens, never a raw duration.
  const raw=[...css.matchAll(/(?:transition|animation)(?:-duration)?:\s*([^;}]+)/g)].map(m=>m[1].trim())
    .filter(v=>v!=="none"&&/\d+m?s\b/.test(v)&&!/infinite/.test(v));
  assert.deepEqual(raw,[]);
});

test("LK-82 reduced motion and low-end phones select the fallback transitions",()=>{
  assert.equal(M.choose("shared",{reducedMotion:true}),"none");
  assert.equal(M.choose("fade",{reducedMotion:true}),"none");
  assert.equal(M.choose("shared",{lowEndDevice:true}),"fade");
  assert.equal(M.choose("transform",{lowEndDevice:true}),"fade");
  assert.equal(M.choose("shared",{}),"shared");
  assert.equal(M.reduced({matchMedia:()=>({matches:true})}),true);
  assert.equal(M.play({animate(){throw new Error("must not animate");}},[],{}, {matchMedia:()=>({matches:true})}),null);
});

test("LK-64 held controls scale to 0.97 and reduced motion keeps them still",()=>{
  assert.match(css,/:active:not\(:disabled\) \{\s*scale: \.97;[^\n]*\n\s*transition-duration: var\(--motion-press\);/);
  const reduced=css.slice(css.lastIndexOf("@media (prefers-reduced-motion: reduce)"));
  assert.match(reduced,/:active \{ scale: none; \}/);
  assert.equal(M.scale.pressed,0.97);
});
