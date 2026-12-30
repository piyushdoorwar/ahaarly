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

test("LK-55 the preview stylesheets use only the seven type sizes with their line heights",()=>{
  const scale={11:16,12:16,14:20,16:24,18:24,24:32,32:40};
  // Exceptions: the nutrition facts label copy, the two icon annotations (calendar date, credits
  // ring figure) and the large-text review setting, which approximates the system font scale.
  const exempt=/facts|calendar-day|credits-ring-value|data-preview-text/;
  const bad=[];
  for(const file of ["styles.css","design.css"]){
    for(const r of rulesFor(read(file),"")){
      if(exempt.test(r.sel)||r.sel.includes("@font-face"))continue;
      const size=r.body.match(/font-size:\s*(\d+)px/);
      if(!size)continue;
      const px=Number(size[1]);
      if(!(px in scale)){bad.push(`${file}: ${r.sel} ${px}px`);continue;}
      const line=r.body.match(/line-height:\s*(\d+)px/);
      if(line&&Number(line[1])!==scale[px])bad.push(`${file}: ${r.sel} ${px}/${line[1]}`);
    }
  }
  assert.deepEqual(bad,[]);
  assert.match(read("views.js"),/totals-kcal/);
});

test("LK-56 row glyphs are ink and the lettered tile is neutral",()=>{
  const initial=rulesFor(css,".food-initial").find(r=>/background/.test(r.body));
  assert.match(initial.body,/background:\s*var\(--surfaceRaised\)/);
  assert.match(initial.body,/color:\s*var\(--body\)/);
  for(const needle of [".link-row > .icon:first-child",".drawer-destination .drawer-leading",".receipt-row > .icon"])
    for(const r of rulesFor(css,needle).filter(r=>/(^|;|\s)color:/.test(r.body)))
      assert.doesNotMatch(r.body,/(^|;|\s)color:\s*var\(--accent\)/,r.sel);
});

test("LK-57 the preview uses only the five corner radii",()=>{
  const allowed=new Set(["0","6px","12px","16px","24px","50%","999px"]);
  const bad=[];
  for(const file of ["styles.css","design.css"])
    for(const r of rulesFor(read(file),""))
      for(const m of r.body.matchAll(/border-radius:\s*([^;}]+)/g))
        for(const v of m[1].trim().split(/\s+/)) if(!allowed.has(v)) bad.push(`${file}: ${r.sel.slice(-60)} ${v}`);
  assert.deepEqual(bad,[]);
  assert.ok(rulesFor(css,".segmented").some(r=>r.sel.endsWith(".segmented")&&/border-radius:\s*16px/.test(r.body)));
});

test("LK-58 only jump to latest and the toast carry the one floating shadow",()=>{
  const users=[];
  for(const file of ["styles.css","design.css"])
    for(const r of rulesFor(read(file),"")){
      const m=r.body.match(/box-shadow:\s*([^;}]+)/);
      if(!m||/^\s*(none|inset)/.test(m[1]))continue;
      if(r.sel.includes("--floating-shadow")||/^:root/.test(r.sel)&&!r.sel.includes("#app"))continue;
      assert.equal(m[1].trim(),"var(--floating-shadow)",r.sel);
      users.push(r.sel.trim().split(/\s+/).pop());
    }
  assert.deepEqual(users.sort(),["#toast",".jump-to-latest"]);
  assert.match(css,/--floating-shadow:\s*0 2px 8px rgb\(0 0 0 \/ \.16\)/);
});

test("LK-59 plain column heads and tiles only on meal and table headers",()=>{
  const head=rulesFor(css,".review-table thead").map(r=>r.body).join(";");
  assert.doesNotMatch(head,/primaryTint|uppercase|letter-spacing/);
  assert.match(head,/color:\s*var\(--muted\)/);
  const app=read("app.js");
  assert.equal((app.match(/"icon-tile"/g)||[]).length,2,"only the table heading and the meal tile use the tile");
  assert.match(app,/case "mealTile"/);
  assert.match(read("views.js"),/meal-heading", node\("mealTile"/);
  assert.ok(rulesFor(css,".row-glyph").some(r=>/color:\s*var\(--ink\)/.test(r.body)));
});

test("LK-60 a row whose photo is kept shows it; after removal it shows the lettered tile",()=>{
  const V=require("./demo.js");
  const chats=[{messages:[{role:"user",text:"Lunch",photos:["assets/demo-meal.webp"]},{role:"assistant",saved:{foods:[7]}}]}];
  assert.equal(V.mealPhoto(chats,7),"assets/demo-meal.webp");
  assert.equal(V.turnPhoto(chats[0].messages,1),"assets/demo-meal.webp");
  chats[0].messages[0].photos=[];
  assert.equal(V.mealPhoto(chats,7),null);
  assert.equal(V.mealPhoto(chats,8),null);
  assert.match(read("app.js"),/mealThumb\(d\.photo, 40\) \|\| foodTile\(d\.name\)/);
  const thumb=rulesFor(css,".meal-thumb").find(r=>r.sel===".meal-thumb");
  assert.match(thumb.body,/border-radius:\s*6px/);assert.match(thumb.body,/object-fit:\s*cover/);
});

test("LK-61 empty screens get one drawing in theme colours and one line",()=>{
  const views=read("views.js"),app=read("app.js");
  for(const kind of ["food-log","my-foods","dashboard"]) assert.match(views,new RegExp('emptyState", \\{ kind: "'+kind+'"'));
  assert.match(views,/search \? t\("No saved food matches /,"a search with no results gets no drawing");
  assert.match(app,/aria-hidden="true" focusable="false"/);
  const drawing=rulesFor(css,".empty-drawing").map(r=>r.body).join(";");
  assert.doesNotMatch(drawing,/#[0-9a-f]{3,8}\b|rgb\(/i);
  // Only the cutlery and the steam move, and both stop with reduced motion.
  assert.match(css,/prefers-reduced-motion: reduce\) \{ \.empty-drawing \.cutlery \{ animation: none/);
  assert.match(css,/prefers-reduced-motion: reduce\) \{ \.empty-drawing \.steam \{ animation: none/);
  assert.match(drawing,/var\(--primaryTint\)/);assert.match(drawing,/var\(--accent\)/);assert.match(drawing,/var\(--muted\)/);
});
