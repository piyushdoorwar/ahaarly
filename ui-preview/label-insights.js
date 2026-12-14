"use strict";
// LI-01..16: browser review runner with the shared versioned thresholds, no service or persistence.
const PreviewInsights = (() => {
  const definition=typeof module==="object" ? require("../shared/label-insights/LI-2026-1.json") : PreviewInsightRules;
  const keys={fat_g:"f",carbs_g:"c",protein_g:"p",fiber_g:"fiber"};
  const name={sugar:"sugar",fat_g:"fat",carbs_g:"carbohydrate",saturated_fat:"saturated fat",sodium:"sodium",trans_fat:"trans fat",protein_g:"protein",fiber_g:"fibre"};
  const numeric=v=>v!==null&&v!==undefined&&String(v).trim()!==""&&Number.isFinite(Number(v))&&Number(v)>=0;
  function evaluate(food,origin,printedServing=null) {
    if(!food||!["saved","catalog","capture"].includes(origin)||["ai_estimate","claude","estimate"].includes(food.source))return null;
    if(origin==="saved"){
      const raw=String(food.code??"").trim();
      if(!/^(?:[0-9]{8}|[0-9]{12,14})$/.test(raw)||/^0+$/.test(raw))return null;
      const sum=[...raw.slice(0,-1)].reverse().reduce((acc,n,i)=>acc+Number(n)*(i%2?1:3),0);
      if((10-sum%10)%10!==Number(raw.at(-1)))return null;
    }
    const basis=String(food.unit||"").toLowerCase();
    if(!["g","ml"].includes(basis)||!numeric(food.amount)||Number(food.amount)<=0)return null;
    const scale=100/Number(food.amount),values={};
    for(const k of ["kcal","fat_g","carbs_g",...definition.rules.map(r=>r.key)]){
      const n=food[keys[k]||k];if(numeric(n))values[k]=Number(n)*scale;
    }
    const inconsistent=new Set();
    for(const [p,ch] of [["fat_g","saturated_fat"],["carbs_g","sugar"]]){
      if(values[p]!=null&&values[ch]!=null&&values[ch]>values[p]){inconsistent.add(p);inconsistent.add(ch);}
    }
    const drink=basis==="ml";
    const printed=origin!=="saved"&&numeric(printedServing)&&Number(printedServing)>(drink?150:100)?Number(printedServing):null;
    const labels=[],notChecked=[];
    for(const r of definition.rules){
      const raw=values[r.key];
      if(raw==null){notChecked.push(r.key);continue;}
      if(inconsistent.has(r.key))continue;
      const amount=raw*(r.scale??1),threshold=drink?r.drink:r.food,portionLimit=drink?r.drinkPortion:r.foodPortion;
      const per100=r.inclusive?amount>=threshold:amount>threshold,portionAmount=printed==null?null:amount*printed/100;
      if(!per100&&!(portionLimit!=null&&portionAmount!=null&&portionAmount>portionLimit))continue;
      const percent=values.kcal>=20&&r.factor!=null?raw*r.factor/values.kcal*100:null;
      labels.push({id:r.id,label:r.label,kind:r.kind,rule:per100?"per_100":"portion",value:per100?amount:portionAmount,
        limit:per100?threshold:portionLimit,unit:r.unit,per100:amount,serving:per100?null:printed,
        energyPercent:percent!=null&&percent>=0&&percent<=100?Math.floor(percent+.5):null,source:r.source});
    }
    return {ruleset:definition.ruleset,basis,labels,notChecked,inconsistent:[...inconsistent]};
  }
  function show(settings,result,compact=false){
    return settings?.showLabelInsights!==false&&!!result&&(result.labels.length>0||!compact&&(result.notChecked.length>0||result.inconsistent.length>0));
  }
  return {evaluate,show,definition,name};
})();
if(typeof module==="object")module.exports=PreviewInsights;
