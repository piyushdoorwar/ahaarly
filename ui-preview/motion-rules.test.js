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
  assert.match(css,/@media \(prefers-reduced-motion: reduce\) \{\n[^@]*:active \{ scale: none; \}/);
  assert.equal(M.scale.pressed,0.97);
});

test("LK-66 and LK-67 a sent message and a reply enter once, never on reopening a chat",async()=>{
  const V=require("./demo.js"),seen=new Map();
  assert.equal(V.turnEntering(seen,"day:1",0),false);
  assert.equal(V.turnEntering(seen,"day:1",1),false,"messages drawn with the chat do not animate");
  await Promise.resolve();
  assert.equal(V.turnEntering(seen,"day:1",1),false);
  assert.equal(V.turnEntering(seen,"day:1",2),true,"a new message enters");
  assert.equal(V.turnEntering(seen,"day:1",2),false,"and only once");
  assert.match(css,/@keyframes turn-sent \{ from \{ opacity: 0; translate: 0 12px; \}/);
  assert.match(css,/\.chat-message\.is-sent \{ animation: turn-sent var\(--motion-quick\) var\(--ease-enter\)/);
});

test("LK-68 the proposal card grows open, its rows stagger 30ms and the totals count up",()=>{
  const app=read("app.js"),views=read("views.js");
  assert.match(css,/\.is-replied \.proposal-card \{ animation: card-grow var\(--motion-card\) var\(--ease-enter\)/);
  assert.match(css,/animation-delay: calc\(var\(--row, 0\) \* 30ms\)/);
  assert.match(app,/Math\.min\(row, 4\)/,"rows after the fifth come with it");
  assert.match(views,/node\("proposal", \{ food: f, row: i,/);
  assert.match(app,/countUpTotals\(\);/);
  assert.match(app,/\(now - start\) \/ Motion\.ms\.page/);
});

test("LK-69 rows added to an open list expand into place once",async()=>{
  const V=require("./demo.js"),seen=new Map();
  assert.equal(V.rowEntering(seen,"foodLog:d","log:1"),false);
  await Promise.resolve();
  assert.equal(V.rowEntering(seen,"foodLog:d","log:1"),false);
  assert.equal(V.rowEntering(seen,"foodLog:d","log:2"),true);
  assert.equal(V.rowEntering(seen,"foodLog:d","log:2"),false);
  assert.match(css,/\.row-enter \{ animation: row-enter var\(--motion-card\) var\(--ease-enter\)/);
});

test("LK-70 and LK-71 the shutter scales to 0.9, photos land, the viewer grows and drags away",()=>{
  const V=require("./demo.js"),app=read("app.js");
  assert.match(css,/\.capture-sheet \.button\.primary:active:not\(:disabled\) \{ scale: \.9; \}/);
  assert.match(css,/@keyframes photo-land \{ from \{ opacity: 0; scale: 2\.5; \}/);
  assert.equal(V.viewerDismisses(401,1200),true);assert.equal(V.viewerDismisses(300,1200),false);
  assert.equal(V.viewerBackdrop(300,1200),0.75);
  assert.match(app,/Motion\.choose\("shared", \{ reducedMotion: Motion\.reduced\(\), lowEndDevice: Motion\.lowEnd\(\) \}\)/);
  assert.match(app,/if \(id === "close" && ui\.modal\?\.id === "photo" && shrinkPhoto\(\)\) return;/);
});

test("LK-72 the saved-food picker is a half-height sheet with pinned search and 20ms row stagger",()=>{
  const app=read("app.js"),views=read("views.js");
  assert.match(views,/cancel\(\)\], "sheet picker-sheet"\);/);
  assert.match(css,/\.overlay\.picker-sheet > \.dialog \{ height: 50%;/);
  assert.match(css,/\.overlay\.picker-sheet\.is-expanded > \.dialog \{ height: 92%; \}/);
  assert.match(css,/\.dialog-body > \.field:first-child \{ position: sticky;/);
  assert.match(css,/\[data-filter\] > :nth-child\(2\) \{ animation-delay: 20ms; \}/);
  assert.match(css,/\[data-filter\] > :nth-child\(n\+8\) \{ animation-delay: 140ms; \}/,"the stagger stops after eight rows");
  assert.match(app,/ui\.modal\?\.id === "pickFood" && [\s\S]{0,120}leaveSheet\(\[id, a, b, replace \|\| clockNow\(\)\], true\)/);
  assert.match(app,/addEventListener\("focusin"[\s\S]{0,160}classList\.add\("is-expanded"\)/,"typing in search raises the sheet");
});

test("LK-77 sheets rise in 300ms and leave in 200ms; dialogs fade and scale from 0.95",()=>{
  const app=read("app.js");
  assert.match(css,/> \.dialog \{ animation: sheet-rise var\(--motion-sheet\) var\(--ease-enter\) both; \}/);
  assert.match(css,/@media \(prefers-reduced-motion: no-preference\) \{\n  #app \.overlay\.is-opening \{/,"no sheet or dialog motion with reduced motion");
  assert.match(css,/@keyframes dialog-in \{ from \{ opacity: 0; scale: \.95; \}/);
  assert.match(app,/duration: Motion\.ms\.quick, easing: Motion\.ease\.exit/);
  assert.match(app,/if \(id !== drawnOverlay\) shade\.classList\.add\("is-opening"\);/);
});

test("LK-73 a save to My Foods fills the bookmark once and the toast offers View",()=>{
  const V=require("./demo.js"),app=read("app.js"),views=read("views.js"),drawn=new Map();
  assert.equal(V.glyphFilling(drawn,"k","saved-food-done"),false,"already saved when first drawn");
  assert.equal(V.glyphFilling(drawn,"j","saved-food"),false);
  assert.equal(V.glyphFilling(drawn,"j","saved-food-done"),true);
  assert.equal(V.glyphFilling(drawn,"j","saved-food-done"),false,"a redraw does not replay it");
  assert.match(views,/suggestion\.done \? "saved-food-done" : "saved-food"/);
  assert.match(css,/\.icon\.is-filling \{ animation: glyph-fill var\(--motion-small\) var\(--ease-standard\)/);
  assert.match(app,/\{ label: "View", action: \["go", "foods"\] \}/);
  assert.doesNotMatch(app,/notify\("Saved to My Foods"\)/,"every save to My Foods goes through savedToMyFoods");
});

test("LK-78 a new profile photo fades and scales in from 0.9 over the initials",()=>{
  const app=read("app.js");
  assert.match(app,/avatarDrawn !== undefined && avatarDrawn !== d\.photo/);
  assert.match(css,/@keyframes avatar-in \{ from \{ opacity: 0; scale: \.9; \}/);
  assert.match(css,/\.avatar\.is-arriving \{ animation: avatar-in var\(--motion-card\) var\(--ease-enter\) both; \}/);
});

test("LK-79 a committed backup fills to the end, then the button returns with a drawn check",()=>{
  const app=read("app.js"),views=read("views.js");
  assert.match(app,/ui\.backupPercent !== 100 && !Motion\.reduced\(\)/);
  assert.match(app,/serviceTimer = setTimeout\(next, Motion\.ms\.sheet\)/);
  assert.match(views,/ui\.backupDone \? node\("structured", \{ className: "backup-done" \}/);
  assert.match(css,/\.backup-done \.icon \{ animation: check-draw var\(--motion-sheet\)/);
});

test("LK-80 a refused code shakes 3 cycles of 4px and the credits ring sweeps only on a rise",()=>{
  const V=require("./demo.js"),app=read("app.js"),frames=V.shakeFrames();
  assert.equal(frames[0].translate,"0px 0");assert.equal(frames.at(-1).translate,"0px 0");
  assert.ok(frames.every(f=>Math.abs(parseFloat(f.translate))<=4));
  assert.equal(V.creditsSweeps(20,80,true),true);
  assert.equal(V.creditsSweeps(80,79,true),false);
  assert.equal(V.creditsSweeps(null,80,true),false);
  assert.equal(V.creditsSweeps(20,80,false),false);
  assert.match(app,/duration: Motion\.ms\.credits, easing: Motion\.ease\.standard/);
  assert.match(app,/input\.animate\(V\.shakeFrames\(\), \{ duration: Motion\.ms\.sheet/);
});

test("LK-81 Dashboard meters fill from empty once per day, then move only when the value changes",()=>{
  const V=require("./demo.js"),app=read("app.js"),widths=new Map();
  assert.equal(V.meterFrom(widths,"kcal:d",60),0);
  assert.equal(V.meterFrom(widths,"kcal:d",60),null,"an unchanged value does not move");
  assert.equal(V.meterFrom(widths,"kcal:d",75),60);
  assert.equal(V.meterFrom(widths,"protein:d",0),null);
  assert.match(app,/duration: Motion\.ms\.page, easing: Motion\.ease\.enter/);
});

test("LK-63 LK-80 the end of setup plays one small drawn celebration, once per device",()=>{
  const V=require("./demo.js"),views=read("views.js"),store=new Map();
  const local={getItem:k=>store.get(k)??null,setItem:(k,v)=>store.set(k,v)};
  assert.equal(V.celebrationDots().length,12);
  assert.equal(V.claimMoment(local,"end_of_setup"),true);
  assert.equal(V.claimMoment(local,"end_of_setup"),false);
  assert.match(views,/node\("celebration", \{ moment: "end_of_setup" \}\)/);
  assert.match(css,/\.celebration > i \{ animation: celebrate var\(--motion-credits\) var\(--ease-enter\) both; \}/);
  assert.doesNotMatch(read("index.html"),/lottie/i,"no Lottie: the celebration is drawn");
});
