"use strict";
// GA-05b..f and NB-05/06: preview-only contracts; no credentials or real agreement.
const PreviewNavigation = (() => {
  const termsVersion="2026-12-13";
  const updatedVersion="2026-12-14";
  function termsGate(state,kind="first") {
    const version=kind==="updated"?updatedVersion:termsVersion;
    if(kind==="first"&&typeof state.previewTermsVersion==="string"&&state.previewTermsVersion>=version)return null;
    return {kind,version,checked:false,pending:false,error:"",refreshed:false};
  }
  function termsFeedback(gate) {
    return {enabled:!!gate?.checked&&!gate.pending,dismissible:!gate?.pending,
      label:gate?.pending?"Agreeing…":gate?.error?"Retry":"Agree and continue",
      reason:gate?.pending?"Recording simulated acceptance…":!gate?.checked?"Tick the agreement to continue.":gate.error||""};
  }
  function acceptTerms(state,gate,mode,write) {
    if(!gate?.checked||!gate.pending)return {error:"Review and tick the agreement first."};
    if(mode==="offline"||mode==="terms-acceptance-failure")return {error:"Couldn't record agreement. Check your connection and retry."};
    if(mode==="terms-token-expired"&&!gate.refreshed)return {refresh:true};
    const next={...state,previewTermsVersion:gate.version,signed:true};
    delete next.previewRequiredTermsVersion;
    try{write(next);}catch{return {error:"Couldn't record simulated agreement. Try again."};}
    return {next};
  }
  function dirtyPage(state,ui) {
    if(ui.page==="redeemVoucher")return !!String(ui.fields?.voucherCode||"").trim();
    if(ui.page==="foodChat")return !!(ui.foodMessages?.length||ui.draft||ui.composer||ui.photos?.length);
    if(ui.page!=="profile")return false;
    // PR-17: glass size is part of the shared Profile draft though it is stored as a preference.
    const glass=ui.fields?.glassMl;
    if(glass!==undefined&&Number(glass)!==Number(state.settings?.quickGlassMl??250))return true;
    return Object.entries(ui.fields||{}).some(([key,value])=>{
      if(!Object.hasOwn(state.profile,key))return false;
      // CG-24: a weight or height counts only when Save would change the stored value.
      if(typeof ui.bodyDirty?.[key]==="boolean")return ui.bodyDirty[key];
      const old=state.profile[key];
      if(Array.isArray(value)||Array.isArray(old))return JSON.stringify(value??[])!==JSON.stringify(old??[]);
      return String(value??"")!==String(old??"");
    });
  }
  // PR-21: an unsaved Profile draft must be resolved before sign-out confirmation.
  function profileSignOutDialog(state,ui) {
    if(ui.page!=="profile"||ui.data?.section||ui.busy)return null;
    return dirtyPage(state,ui)?"discardChanges":"signOut";
  }
  function busyReason(ui) {
    const operation=ui.busy?.operation;
    if(ui.modal?.pending||ui.modal?.attempt?.pending)return "Wait for this action to finish.";
    if(["driveBackup","driveRestore","backupRestore","restore"].includes(operation))return "Wait for the backup to finish.";
    if(operation==="profileSave")return "Wait for your profile to finish saving.";
    if(ui.page==="foodChat"&&ui.busy?.scope===ui.foodMessages)return "Wait for the current food request to finish.";
    if(ui.page==="day"&&ui.data?.foodLogBack&&ui.busy)return "Wait for the current chat action to finish.";
    return "";
  }
  // NV-15: only canonical roots may be remembered. Nested settings and editor pages never are.
  const tabRoots = ["day","dashboard","foodLog","mealPlan","profile"];
  const isTabRoot = page => tabRoots.includes(page);
  function tabPlace(ui) {
    // PR-19: Daily targets from the Dashboard is a Dashboard page, never Profile's place.
    const own=entry=>isTabRoot(entry.page)&&!entry.data?.foodLogBack&&!entry.data?.dashboard&&!entry.data?.step;
    const root = own(ui) ? ui : [...(ui.history||[])].reverse().find(own);
    if(!root)return null;
    return {page:root.page,data:{...root.data},fields:{...root.fields},
      date:root.date,returnScroll:root.returnScroll};
  }
  function profileConnectionPage(ui) {
    return ["credits","backup","eraseData","health","permissions","usage"].includes(ui.page) &&
      (ui.history||[]).some(entry=>entry.page==="profile");
  }
  // NB-01 as revised by LK-74: one 200ms fade through, the incoming page scaling from 0.98.
  function screenFadeTiming(reducedMotion) {
    return reducedMotion ? null : {exit:70,enter:130,scale:.98};
  }
  // LK-76: Profile, Settings and the pages they open, by depth.
  const AXIS_DEPTH={"profile:overview":0,settings:1,credits:2,backup:2,health:2,permissions:2,usage:2,privacy:2,healthPermissions:3};
  const axisDepth=screen=>screen in AXIS_DEPTH?AXIS_DEPTH[screen]:screen.startsWith("profile:")?1:null;
  // LK-75: rows that grow into the page they open.
  const GROWS={foods:["foodDetail"],dashboard:["nutrition","drinks"]};
  // NB-01, LK-74..76: how one screen changes to the next; null for no motion.
  function screenTransition(from,to,reducedMotion) {
    if(reducedMotion||!from||!to||from===to)return null;
    const step=s=>s.startsWith("onboarding:")?Number(s.slice(11)):null;
    if(step(from)!=null&&step(to)!=null)return {kind:"axis",direction:Math.sign(step(to)-step(from)),duration:250};
    if(GROWS[from]?.includes(to))return {kind:"grow",opening:true,duration:350};
    if(GROWS[to]?.includes(from))return {kind:"grow",opening:false,duration:350};
    const a=axisDepth(from),b=axisDepth(to);
    if(a!=null&&b!=null&&a!==b)return {kind:"axis",direction:b>a?1:-1,duration:250};
    return {kind:"fade",...screenFadeTiming(false)};
  }
  function tabNoOp(ui,page,data) {
    return ui.page===page&&!ui.modal&&!(ui.history||[]).length&&!Object.keys(data||{}).length;
  }
  // NV-14: the tabs visited, Chat as the base. Foods is the Food log tab's second segment.
  const tabKey=page=>page==="foods"?"foodLog":page;
  function recordTab(trail,page) {
    const key=tabKey(page);
    if(key==="day")return ["day"];
    return (trail||["day"]).filter(item=>item!==key).concat(key);
  }
  // Back from a tab's own page: the previous tab and the trail without the current one, or null at the base.
  function tabBack(trail) {
    const list=trail||["day"];
    return list.length<2?null:{page:list[list.length-2],trail:list.slice(0,-1)};
  }
  return {termsVersion,updatedVersion,termsGate,termsFeedback,acceptTerms,dirtyPage,profileSignOutDialog,busyReason,isTabRoot,tabPlace,profileConnectionPage,screenFadeTiming,screenTransition,tabNoOp,tabKey,recordTab,tabBack};
})();
if(typeof module==="object")module.exports=PreviewNavigation;
