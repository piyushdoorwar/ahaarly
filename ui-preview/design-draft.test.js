"use strict";
const test=require("node:test");
const assert=require("node:assert/strict");
const fs=require("node:fs");
const path=require("node:path");
const read=name=>fs.readFileSync(path.join(__dirname,name),"utf8");
const css=read("design.css");
function luminance(hex) {
  const channels=hex.replace("#","").match(/.{2}/g).map(v=>parseInt(v,16)/255)
    .map(v=>v<=0.04045?v/12.92:((v+0.055)/1.055)**2.4);
  return channels[0]*0.2126+channels[1]*0.7152+channels[2]*0.0722;
}
function contrast(a,b) {const vals=[luminance(a),luminance(b)].sort((x,y)=>y-x);return (vals[0]+.05)/(vals[1]+.05);}
test("LK-35 approved field borders meet 3:1 against both existing backgrounds",()=>{
  const base=read("styles.css");
  const light=base.match(/--background:(#[0-9a-f]{6});--surface:(#[0-9a-f]{3,6});/i);
  const dark=base.match(/--background:(#141414);--surface:(#1e1e1e);/i);
  const colors=[...css.matchAll(/--field-border: (#[0-9a-f]{6})/gi)].map(m=>m[1]);
  assert.ok(light && dark);
  const expand=hex=>hex.length===4?"#"+hex.slice(1).split("").map(c=>c+c).join(""):hex;
  for(const [color,palette] of [[colors[0],light],[colors[1],dark]])
    for(const surface of palette.slice(1))assert.ok(contrast(color,expand(surface))>=3);
  assert.match(css,/\[aria-invalid="true"\][\s\S]*?border-color: var\(--danger\)/);
  assert.match(css,/:focus \{\s*border-color: var\(--accent\)/);
});
test("LK-36 approved shared scale and default gutter use the specified tokens",()=>{
  for(const [name,size] of [["2xs",2],["xs",4],["s",8],["m",12],["l",16],["xl",24],["2xl",32]])
    assert.match(css,new RegExp("--space-"+name+": "+size+"px;"));
  assert.match(css,/--page-gutter: var\(--space-l\)/);
  assert.match(css,/--touch-target: 48px/);
  assert.match(css,/\.page-band \{\s*margin: var\(--space-s\) 0 0;/);
});
test("LK-33 and DH-27 dashboard groups use xl spacing on Today and Last 7 days alike",()=>{
  const views=read("views.js");
  assert.match(views,/className:"dashboard-screen"\s*\+\s*\(week \? " dashboard-week" : ""\)/);
  assert.match(css,/\.dashboard-screen \.body \{gap:var\(--space-xl\);\}/);
  assert.doesNotMatch(css,/\.dashboard-week[^{]*\{[^}]*gap/);
  assert.match(css,/\.dashboard-screen \.body\.with-band > \.dashboard-period \{margin-top:-12px;padding-bottom:0;\}/);
});
test("LK-25 one approved design, with independent device and text controls",()=>{
  const html=read("index.html"), app=read("app.js");
  assert.doesNotMatch(html,/id="preview-(design|composer)"/);
  for(const id of ["size","text","theme","connections"]) assert.match(html,new RegExp('id="preview-'+id+'"'));
  assert.match(app,/const reviewControls = \["size", "text"\]/);
  assert.match(app,/draftDesign: true/);
  assert.doesNotMatch(css,/data-preview-design|data-preview-composer|--page-gutter:\s*20px/);
  assert.match(css,/\[data-preview-size="360"\]/);
  assert.match(css,/\[data-preview-size="600"\]/);
  assert.match(css,/\[data-preview-text="large"\]/);
});
