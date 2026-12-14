"use strict";
const test=require("node:test"),assert=require("node:assert/strict");
const I=require("./label-insights.js"),V=require("./views.js");
const nodes=n=>n?[n,...(n.children||[]).flatMap(nodes)]:[];
const pack={name:"Invented spread",code:"4006381333931",amount:100,unit:"g",kcal:540,f:31,saturated_fat:10.6,sugar:56,p:6.3,sodium:40};
test("LI-01..09 shared rules: warnings, missing data, percentages, serving and eligibility",()=>{
  const r=I.evaluate(pack,"saved");
  assert.deepEqual(r.labels.map(l=>l.id),["high_sugar","high_fat","high_saturated_fat"]);
  assert.deepEqual(r.labels.map(l=>l.energyPercent),[41,52,18]);
  assert.ok(r.notChecked.includes("trans_fat"));
  assert.equal(I.evaluate({...pack,code:null},"saved"),null);
  assert.equal(I.evaluate({...pack,source:"ai_estimate"},"capture"),null);
  const drink={amount:100,unit:"ml",kcal:44,sugar:11,sodium:10};
  const portion=I.evaluate(drink,"catalog",300);
  assert.equal(portion.labels[0].rule,"portion");
  assert.equal(portion.labels[0].value,33);
  assert.equal(I.evaluate({...drink,code:pack.code},"saved",300).labels.length,0);
  assert.ok(I.evaluate({...pack,c:40},"saved").inconsistent.includes("sugar"));
});
test("LI-10..14 badges, compact independent info, details and methodology",()=>{
  const s=V.seed();s.foods=[{...pack,id:4}];s.foodLog=[{...pack,id:40,myFoodId:4,date:s.date,meal:"Snack",time:"10:00",synced:true}];
  const detail=nodes(V.page(s,{page:"foodDetail",data:{id:4}}));
  assert.equal(detail.filter(n=>n.type==="insightPill").length,3);
  const list=nodes(V.page(s,{page:"foods",data:{}}));
  const row=list.find(n=>n.type==="food");
  assert.equal(row.insight.label,"About these labels");
  const log=nodes(V.page(s,{page:"foodLog",data:{}}));
  assert.equal(log.find(n=>n.type==="logEntry").insight.label,"About these labels");
  const info=detail.find(n=>n.label==="About these labels");
  const sheet=nodes(V.overlay(s,{modal:{id:"labelInsights",data:info.action[2]}}));
  assert.ok(sheet.some(n=>n.label==="Experimental"));
  assert.ok(sheet.some(n=>n.text?.includes("Not checked: trans fat")));
  assert.ok(sheet.some(n=>n.text?.includes("41% of calories")));
  const methodology=nodes(V.overlay(s,{modal:{id:"labelMethodology"}}));
  assert.ok(methodology.some(n=>n.text==="Ruleset: LI-2026-1"));
  assert.ok(methodology.some(n=>n.label==="Back to labels"));
  s.settings.showLabelInsights=false;
  assert.equal(nodes(V.page(s,{page:"foodDetail",data:{id:4}})).filter(n=>n.type==="insightPill").length,0);
  assert.equal(V.overlay(s,{modal:{id:"labelInsights",data:info.action[2]}}),null);
});
test("LI-10/18 catalog portion and capture editor show insights, final nutrition review does not",()=>{
  const s=V.seed();
  for(const id of ["packaged","foodEditor"]){
    const modal={id,data:{food:{...pack,catalog:true,nutritionClassification:"food",nutritionClassificationEvidence:"Synthetic pack"},catalog:true},draft:{}};
    assert.ok(nodes(V.overlay(s,{modal})).some(n=>n.type==="insightPill"));
  }
  assert.ok(!nodes(V.overlay(s,{modal:{id:"review",data:{source:"manual"}},review:{foods:[pack],drinks:[]}})).some(n=>n.type==="insightPill"));
});

test("LI-26 v2 groups warnings and strengths; unknown classification never falls back to v1",()=>{
  const s=V.seed();
  const food={...pack,p:12,nutritionClassification:"food",nutritionClassificationEvidence:"Synthetic pack"};
  const result=I.evaluateV2(food,"catalog");
  assert.ok(result.labels.some(l=>l.id==="high_sugar"));
  assert.ok(result.labels.some(l=>l.id==="high_protein"));
  const sheet=nodes(V.overlay(s,{modal:{id:"labelInsights",data:{name:food.name,result}}}));
  assert.ok(sheet.some(n=>n.text==="Nutrients of concern"));
  assert.ok(sheet.some(n=>n.text==="Nutritional strengths"));
  assert.ok(sheet.some(n=>n.text==="Ruleset: LI-2026-2"));
  const unknown=I.evaluateV2({...food,nutritionClassificationEvidence:null},"catalog");
  assert.equal(unknown.labels.length,0);
  assert.ok(I.show(s.settings,unknown));
  const drink=I.evaluateV2({unit:"ml",amount:100,sugar:2.5,nutritionClassification:"drink",nutritionClassificationEvidence:"Synthetic beverage"},"catalog",600);
  assert.deepEqual(drink.labels.map(l=>l.id),["high_sugar"]);
  assert.deepEqual(drink.suppressed.map(l=>l.id),["low_sugar"]);
});

test("LI-24 shared v2 vectors also match the canonical browser preview",()=>{
  const vectors=require("../shared/label-insights/golden-vectors-v2.json");
  const keys={protein_g:"p",fat_g:"f",carbs_g:"c",fiber_g:"fiber"};
  assert.ok(vectors.length>=130);
  for(const v of vectors){
    const food={amount:v.storedServing??100,unit:v.basis,nutritionClassification:v.classification,nutritionClassificationEvidence:"Synthetic verified evidence"};
    for(const [k,value] of Object.entries(v.nutrients)) food[keys[k]||k]=value;
    const result=I.evaluateV2(food,v.verified?"catalog":"capture",v.printedServing);
    if(v.ineligible){assert.equal(result,null,v.name);continue;}
    assert.deepEqual(result.labels.map(l=>l.id),v.labels,v.name);
    for(const [id,outcome] of Object.entries(v.check||{}))assert.equal(result.checks.find(c=>c.id===id)?.outcome,outcome,v.name+" "+id);
  }
});
