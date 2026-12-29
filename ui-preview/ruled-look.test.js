"use strict";
// Spec 30 LK-111..115: ruled and solid, checked in the preview markup and stylesheets.
const test=require("node:test"),assert=require("node:assert/strict"),fs=require("node:fs"),path=require("node:path");
const V=require("./views.js");
const read=f=>fs.readFileSync(path.join(__dirname,f),"utf8");
const css=["styles.css","design.css"].map(read).join("\n").replace(/\/\*[\s\S]*?\*\//g,"");
const rule=selector=>[...css.matchAll(/([^{}]+)\{([^{}]*)\}/g)].filter(([,sel])=>sel.trim().endsWith(selector)).map(m=>m[2]).join(";");
const walk=n=>!n?[]:Array.isArray(n)?n.flatMap(walk):[n,...walk(n.children)];

function card(meals){
  const s=V.seed();s.signed=true;
  const chat=s.chats.find(c=>c.id===s.dayChat);chat.date=V.today;
  chat.messages=[{role:"user",text:"Lunch"},{role:"assistant",text:"Estimate",proposal:{drinks:[],
    foods:meals.map((meal,i)=>({name:"Item "+i,kcal:100,p:1,c:2,f:3,amount:1,unit:"bowl",meal,date:V.today}))}}];
  return walk(V.page(s,{page:"day",data:{},fields:{}}).children).find(n=>n.className==="proposal-card");
}

test("LK-111 every segmented control fills the selected segment with primary",()=>{
  for(const selector of ['.segmented button[aria-pressed="true"]',".period-switch .chip.selected",".usage-period .chip.selected"]){
    assert.match(rule(selector),/background:\s*var\(--primary\)/,selector);
    assert.match(rule(selector),/color:\s*var\(--onPrimary\)/,selector);
  }
  assert.match(rule(".usage-screen .usage-period"),/background:\s*var\(--surfaceRaised\)/);
});

test("LK-112 the current tab has a 3px accent bar, inset 16px, on the top or the rail's start edge",()=>{
  const bar=rule(".tab-bar .tab-item.active::before");
  assert.match(bar,/height:\s*3px/);assert.match(bar,/inset-inline:\s*16px/);assert.match(bar,/background:\s*var\(--accent\)/);
  assert.match(bar,/inset-block:\s*16px/);assert.match(bar,/width:\s*3px/);
});

test("LK-113 items drop the meal only when it repeats the card's meal",()=>{
  const items=c=>walk(c.children).filter(n=>n.type==="proposal");
  assert.ok(items(card(["Lunch","Lunch"])).every(n=>n.hideMeal));
  assert.ok(items(card(["Lunch","Dinner"])).every(n=>!n.hideMeal));
});

test("LK-113 lines separate the meal control, items and total; the actions read as one receipt",()=>{
  const nodes=walk(card(["Lunch","Lunch"]).children);
  const order=nodes.filter(n=>["cardMeal","proposal"].includes(n.type)||n.className==="rule"||n.mode==="between proposal-total").map(n=>n.type==="structured"?"rule":n.type==="row"?"total":n.type);
  assert.deepEqual(order,["cardMeal","rule","proposal","rule","proposal","rule","total"]);
  assert.ok(!nodes.some(n=>n.label==="Save to My Foods"),"the bookmark icon took the worded button's place (DX-20)");
  assert.ok(nodes.find(n=>n.mode==="between proposal-total").children[1].tone!=="muted");
  assert.match(rule(".proposal-actions > .button:first-child"),/flex:\s*1/);
  assert.match(rule(".proposal-total .large"),/tabular-nums/);
});

test("LK-114 the day's energy leads and each macro carries its series dot",()=>{
  const s=V.seed();
  const totals=walk(V.page(s,{page:"foodLog",data:{},fields:{}}).children).find(n=>n.className==="card food-log-totals");
  assert.match(JSON.stringify(totals.children[0]),/headline/);
  assert.deepEqual(walk(totals.children).find(n=>n.type==="metrics").items.map(i=>[i[0],i[2]]),
    [["Protein","series3"],["Carbs","series1"],["Fat","series2"]]);
});

test("LK-115 each meal is one ruled card",()=>{
  assert.match(rule(".meal-group"),/border:\s*1px solid var\(--border\)/);
  assert.match(rule(".meal-group"),/border-radius:\s*16px/);
  assert.match(rule(".meal-group > * + *"),/border-top:\s*1px solid var\(--border\)/);
});
