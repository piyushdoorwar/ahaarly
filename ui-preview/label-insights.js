"use strict";
// LI-01..16: browser review runner with the shared versioned thresholds, no service or persistence.
const PreviewInsights = (() => {
  const definition=typeof module==="object" ? require("../shared/label-insights/LI-2026-1.json") : PreviewInsightRules;
  const definitionV2=typeof module==="object" ? require("../shared/label-insights/LI-2026-2.json") : PreviewInsightRulesV2;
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
  // LI-26: sample approved catalog data only; no category guesses or draft claims.
  function compareDecimalProducts(left,right) {
    const product=values=>values.reduce(([coefficient,exponent],value)=>{
      const [mantissa,power="0"]=String(value).toLowerCase().split("e");
      const dot=mantissa.indexOf(".");
      return [coefficient*BigInt(mantissa.replace(".","")),exponent+Number(power)-(dot<0?0:mantissa.length-dot-1)];
    },[1n,0]);
    let [a,ae]=product(left),[b,be]=product(right);
    if(ae>be)a*=10n**BigInt(ae-be);
    if(be>ae)b*=10n**BigInt(be-ae);
    return a<b?-1:a>b?1:0;
  }
  function evaluateV2(food,origin,printedServing=null) {
    if(!food||origin!=="catalog"||["ai_estimate","claude","estimate"].includes(food.source))return null;
    const classification=food.nutritionClassificationEvidence?.trim()?food.nutritionClassification:"unknown";
    if(classification==="special_purpose")return null;
    const basis=String(food.unit||"").toLowerCase(),drink=classification==="drink";
    const compatible=["food","drink","edible_oil_fat"].includes(classification)&&basis===(drink?"ml":"g");
    if(!numeric(food.amount)||Number(food.amount)<=0)return null;
    const values={};
    for(const k of ["kcal","fat_g","carbs_g",...definitionV2.rules.map(r=>r.key)]){
      const v=food[keys[k]||k];if(numeric(v)){const scaled=Number(v)*100/Number(food.amount);if(Number.isFinite(scaled))values[k]=scaled;}
    }
    const inconsistent=new Set();
    for(const [p,ch] of [["fat_g","saturated_fat"],["carbs_g","sugar"]])if(values[p]!=null&&values[ch]!=null&&values[ch]>values[p]){inconsistent.add(p);inconsistent.add(ch);}
    const printed=numeric(printedServing)&&Number(printedServing)>(drink?150:100)?Number(printedServing):null;
    const labels=[],checks=[],suppressed=[];
    for(const r of definitionV2.rules){
      const check=(outcome,reason=null)=>checks.push({id:r.id,outcome,reason});
      if(r.excludeOilFat&&classification==="edible_oil_fat"){check("not_applicable","edible_oil_fat");continue;}
      if(!compatible){check("not_checked","classification_or_basis");continue;}
      const raw=values[r.key];if(raw==null||inconsistent.has(r.key)){check("not_checked",r.key);continue;}
      const threshold=drink?r.drink:r.food,portionLimit=drink?r.drinkPortion:r.foodPortion;
      const portion=printed==null?null:raw*printed/100;
      if(r.energyMaxPercent!=null&&!(values.kcal>0)){check("not_checked","kcal");continue;}
      const original=Number(food[keys[r.key]||r.key]),basisAmount=Number(food.amount);
      const comparison=compareDecimalProducts([original,100],[threshold,basisAmount]);
      const per100=(r.comparison==="gte"?comparison>=0:r.comparison==="lte"?comparison<=0:comparison>0)&&
        (r.energyMaxPercent==null||compareDecimalProducts([original,r.factor,100],[r.energyMaxPercent,Number(food.kcal)])<=0);
      const byPortion=printed!=null&&portionLimit!=null&&Number.isFinite(portion)&&compareDecimalProducts([original,printed],[portionLimit,basisAmount])>0;
      if(!per100&&!byPortion){check("does_not_apply");continue;}
      const scale=r.scale??1,percent=values.kcal>=20&&r.factor!=null?raw*r.factor/values.kcal*100:null;
      const label={id:r.id,label:r.label,kind:r.kind,rule:per100?"per_100":"portion",value:(per100?raw:portion)*scale,limit:(per100?threshold:portionLimit)*scale,unit:r.unit,per100:raw*scale,serving:per100?null:printed,energyPercent:percent!=null&&percent>=0&&percent<=100?Math.floor(percent+.5):null,source:r.source};
      if(labels.some(l=>l.id===r.supersededBy)){suppressed.push(label);check("suppressed",r.supersededBy);}
      else {labels.push(label);check("applies");}
    }
    return {ruleset:definitionV2.ruleset,basis,labels,checks,suppressed,notChecked:[],inconsistent:[...inconsistent]};
  }
  function show(settings,result,compact=false){
    return settings?.showLabelInsights!==false&&!!result&&(result.labels.length>0||!compact&&(result.ruleset==="LI-2026-2"||result.notChecked.length>0||result.inconsistent.length>0||result.checks?.some(c=>["not_checked","not_applicable","suppressed"].includes(c.outcome))));
  }
  return {evaluate,evaluateV2,show,definition,definitionV2,name};
})();
if(typeof module==="object")module.exports=PreviewInsights;
