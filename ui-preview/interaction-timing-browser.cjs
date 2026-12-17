"use strict";
// LK-24/25: browser fixture interaction-to-visible-feedback budget, not production SLA.
// Measure from the real click capture to a rendered-frame opportunity for scoped pending text.
const { chromium } = require("../backend/tests/e2e/node_modules/playwright");
const { spawn } = require("node:child_process");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const output = process.env.AHAARLY_UI_REVIEW_DIR || path.join(__dirname, "review-artifacts");
const url = "http://127.0.0.1:8767/";
const budgetMs = 400;
const samples = [];
const server = spawn("python3", ["-u", "ui-preview/serve.py", "--port", "8767"],
  {cwd:path.join(__dirname,".."),stdio:["ignore","pipe","inherit"]});

async function ready() {
  for (let i=0;i<100;i++) {
    try { if ((await fetch(url)).ok) return; } catch {}
    await new Promise(resolve=>setTimeout(resolve,100));
  }
  throw Error("Preview did not start");
}

async function measure(page, action, scope, pendingText, label, mode) {
  // Install only in this test page; no production instrumentation or telemetry.
  await page.evaluate(({label,scope,pendingText})=>{
    window.__feedbackTiming = new Promise(resolve=>{
      const start = event=>{
        const button=event.target.closest("button");
        if (!button || button.getAttribute("aria-label")!==label) return;
        document.removeEventListener("click",start,true);
        const t0=performance.now();
        const visible=()=>{
          const container=[...document.querySelectorAll(scope.selector)]
            .find(e=>e.textContent.includes(scope.contains));
          return [...(container?.querySelectorAll(scope.feedbackSelector || '[role="status"]')||[])].some(e=>{
            if(e.textContent.trim()!==pendingText || !e.getClientRects().length) return false;
            const r=e.getBoundingClientRect(), app=document.querySelector("#app").getBoundingClientRect();
            const style=getComputedStyle(e);
            const x=Math.max(r.left,app.left)+Math.min(r.right-Math.max(r.left,app.left),r.width)/2;
            const y=Math.max(r.top,app.top)+Math.min(r.bottom-Math.max(r.top,app.top),r.height)/2;
            const hit=document.elementFromPoint(x,y);
            return r.width>0&&r.height>0&&r.right>app.left&&r.left<app.right&&
              r.bottom>app.top&&r.top<app.bottom&&style.visibility==="visible"&&
              style.opacity!=="0"&&hit&&(hit===e||e.contains(hit));
          });
        };
        const frame=()=>{
          if (visible()) {
            requestAnimationFrame(()=>resolve({elapsedMs:Math.round((performance.now()-t0)*10)/10}));
          } else if (performance.now()-t0>1200) {
            resolve({elapsedMs:null,error:"No scoped visible pending feedback"});
          } else requestAnimationFrame(frame);
        };
        requestAnimationFrame(frame);
      };
      document.addEventListener("click",start,true);
      setTimeout(()=>{document.removeEventListener("click",start,true);resolve({elapsedMs:null,error:"Activation not observed"});},5000);
    });
  },{label,scope,pendingText});
  await action.click();
  const result=await page.evaluate(()=>window.__feedbackTiming);
  const sample={action:label,mode,budgetMs,...result,passed:result.elapsedMs!==null&&result.elapsedMs<=budgetMs};
  samples.push(sample);
  console.log("LK-24 "+JSON.stringify(sample));
  assert.ok(sample.passed,label+" "+mode+" feedback budget: "+JSON.stringify(result));
}

async function fixture(browser,mode,kind) {
  const context=await browser.newContext({viewport:{width:1280,height:1200},reducedMotion:"reduce"});
  const page=await context.newPage();
  try {
    await page.goto(url);
    await page.evaluate(()=>{
      const data=Ahaarly.seed();data.signed=true;data.settings.key=true;data.settings.steps=true;
      localStorage.setItem("ahaarly-figma-preview-v1",JSON.stringify(data));
    });
    await page.reload();
    await page.locator("#preview-size").selectOption("412");
    const app=page.locator("#app");
    // NV-02: Dashboard is a bottom tab; Settings opens from the gear on Profile.
    await app.getByRole("navigation",{name:"Main"}).getByRole("button",{name:kind==="read"?"Dashboard":"Profile",exact:true}).click();
    if(kind!=="read")await app.getByRole("button",{name:"Settings",exact:true}).click();
    const selectMode=async value=>page.locator("#preview-connections").selectOption(value);
    if(kind==="read"){
      const card=app.locator(".dashboard-card").filter({has:page.getByRole("heading",{name:"Activity",exact:true})});
      const refresh=card.getByRole("button",{name:"Refresh steps",exact:true});
      // Prime a known value so offline failure can prove prior content is retained.
      await refresh.click();
      await card.getByText("Steps unchanged in Health Connect.",{exact:true}).waitFor();
      await selectMode(mode==="normal"?"steps-refresh-updated":mode==="slow"?"slow-response":"offline");
      if(mode==="offline")await context.setOffline(true);
      await card.evaluate(e=>e.scrollIntoView({block:"end"}));
      await measure(page,refresh,{selector:".dashboard-card",contains:"Activity"},"Refreshing steps…","Refresh steps",mode);
      assert.equal(await refresh.count(),0,"Duplicate refresh is unavailable while pending");
      assert.match(await card.innerText(),/5,930/,"Previous count stays visible");
      const terminal=mode==="normal"?"Steps updated.":mode==="slow"?"Steps unchanged in Health Connect.":"Couldn't refresh steps. Last known count shown.";
      await card.getByText(terminal,{exact:true}).waitFor();
      assert.match(await card.innerText(),mode==="normal"?/6,450/:/5,930/);
      assert.ok(await refresh.isEnabled());
    }else{
      const control=app.getByRole("switch",{name:"Save packaged foods to My Foods",exact:true});
      const section=app.locator(".section").filter({has:page.getByRole("switch",{name:"Save packaged foods to My Foods",exact:true})});
      await selectMode(mode==="normal"?"working":mode==="slow"?"slow-response":"offline");
      if(mode==="offline")await context.setOffline(true);
      await section.evaluate(e=>e.scrollIntoView({block:"start"}));
      await measure(page,control,{selector:".section",contains:"Save packaged foods to My Foods"},"Saving…","Save packaged foods to My Foods",mode);
      assert.ok(await control.isDisabled(),"Duplicate preference write is blocked");
      assert.equal(await control.getAttribute("aria-checked"),"true","Pending value is not optimistic");
      if(mode==="offline"){
        await section.getByText("Couldn't save packaged-food saving. Try again.",{exact:true}).waitFor();
        assert.equal(await control.getAttribute("aria-checked"),"true");
        assert.ok(await section.getByRole("button",{name:"Retry",exact:true}).isEnabled());
      }else{
        await page.waitForFunction(()=>JSON.parse(localStorage.getItem("ahaarly-figma-preview-v1")).settings.savePackagedFoods===false);
        assert.equal(await control.getAttribute("aria-checked"),"false");
        assert.ok(await control.isEnabled());
      }
    }
  }finally{await context.close();}
}

const storageKey = "ahaarly-figma-preview-v1";
const snapshot = page => page.evaluate(key=>JSON.parse(localStorage.getItem(key)),storageKey);

// CF-11 / MP-26a: ordinary and plan-linked confirmations share the same write
// path. Seed an already-reviewed proposal, not a provider reply or a saved meal.
async function criticalFixture(browser, mode, kind) {
  const context=await browser.newContext({viewport:{width:1280,height:1200},reducedMotion:"reduce"});
  const page=await context.newPage();
  try {
    await page.goto(url);
    await page.evaluate(({kind,key})=>{
      const s=Ahaarly.seed();s.signed=true;s.settings.key=true;
      if(kind==="backup") s.drive=true;
      if(kind==="food"||kind==="plan"){
        const planChat=s.chats.find(c=>c.id===41);
        const plan=planChat.messages[0].mealPlanFixture;
        const link=Ahaarly.fixtureMealLink(planChat,plan,plan.meals[1]);
        const proposal=Ahaarly.fixtureMealProposal(link);
        // Linked proposals must contain new foods, with IDs assigned only on commit.
        proposal.foods.forEach(f=>delete f.id);
        const chat=kind==="plan"?planChat:s.chats.find(c=>c.id===1);
        if(kind==="food")delete proposal.planLink;
        chat.messages.push({role:"assistant",text:"Synthetic reviewed nutrition",proposal});
        s.dayChat=chat.id;
      }
      localStorage.setItem(key,JSON.stringify(s));
    },{kind,key:storageKey});
    await page.reload();
    await page.locator("#preview-size").selectOption("412");
    const app=page.locator("#app");
    const setMode=async value=>page.locator("#preview-connections").selectOption(value);
    const baseMode=mode==="normal"?"working":mode==="slow"?"slow-response":mode==="failure"?(kind==="clear"?"usage-clear-failure":"review-save-failure"):"offline";
    if(kind==="food"||kind==="plan"){
      if(kind==="plan"){
        await app.getByRole("navigation",{name:"Main"}).getByRole("button",{name:"Dashboard",exact:true}).click();
        await app.getByRole("button",{name:"Open in chat",exact:true}).click();
      }
      const reviewButton=app.getByRole("button",{name:/review and save|review nutrition|review/i}).last();
      await reviewButton.click();
      const review=app.getByRole("dialog",{name:"Review and save",exact:true});
      const save=review.getByRole("button",{name:"Save",exact:true});
      await save.waitFor();
      const before=await snapshot(page);
      const proposal=before.chats.find(c=>c.id===before.dayChat).messages.find(m=>m.proposal).proposal;
      assert.ok(proposal.foods.length);
      await setMode(baseMode);
      if(mode==="offline")await context.setOffline(true);
      const scope={selector:".overlay:not([inert]) .dialog",contains:"Review and save"};
      const submit=async label=>{
        await measure(page,save,scope,"Saving to Ahaarly. Health Connect sync follows if enabled.","Save",label);
        const pending=review.getByRole("button",{name:"Saving…",exact:true});
        assert.ok(await pending.isDisabled());
        assert.ok(await review.getByRole("button",{name:"Back",exact:true}).isDisabled());
        await pending.evaluate(e=>e.click());
        const still=await snapshot(page);
        assert.deepEqual(still.foodLog,before.foodLog,"No food written while pending");
      };
      await submit(kind+"-"+mode);
      if(mode==="failure"){
        await review.getByText("Couldn’t save to Ahaarly. Your review is still open. Try again.",{exact:true}).waitFor();
        assert.deepEqual((await snapshot(page)).foodLog,before.foodLog);
        assert.ok(await save.isEnabled());
        await setMode("working");
        await submit(kind+"-retry");
      }
      await review.waitFor({state:"hidden"});
      const after=await snapshot(page);
      assert.equal(after.foodLog.length,before.foodLog.length+proposal.foods.length);
      const oldIds=new Set(before.foodLog.map(row=>row.id));
      const added=after.foodLog.filter(row=>!oldIds.has(row.id));
      assert.equal(added.length,proposal.foods.length);
      assert.equal(new Set(added.map(row=>row.id)).size,added.length);
      for(const f of proposal.foods){
        const rows=added.filter(row=>row.name===f.name && row.amount===f.amount && row.unit===f.unit);
        assert.equal(rows.length,1,"Exactly one saved row per reviewed food");
        assert.equal(rows[0].synced,false,"A local write is not a Health Connect sync");
        if(kind==="plan")assert.deepEqual(rows[0].fixturePlanLink,proposal.planLink);
      }
      assert.equal(after.chats.find(c=>c.id===before.dayChat).messages.some(m=>m.proposal),false);
      return;
    }
    await app.getByRole("navigation",{name:"Main"}).getByRole("button",{name:"Profile",exact:true}).click();
    await app.getByRole("button",{name:"Settings",exact:true}).click();
    await app.getByRole("button",{name:kind==="clear"?"Usage":"Backup",exact:true}).click();
    if(kind==="clear"){
      await app.getByRole("button",{name:"Usage options",exact:true}).click();
      await app.getByRole("dialog",{name:"Usage options",exact:true}).getByRole("button",{name:"Clear usage log",exact:true}).click();
      const confirm=app.getByRole("dialog",{name:"Clear usage log?",exact:true});
      const clear=confirm.getByRole("button",{name:"Clear",exact:true});
      const before=await snapshot(page);
      await setMode(baseMode);
      if(mode==="offline")await context.setOffline(true);
      const submit=async label=>{
        await measure(page,clear,{selector:".overlay:not([inert]) .dialog",contains:"Clear usage log?"},"Clearing…","Clear",label);
        const pending=confirm.getByRole("button",{name:"Clearing…",exact:true});
        assert.ok(await pending.isDisabled());
        assert.ok(await confirm.getByRole("button",{name:"Cancel",exact:true}).isDisabled());
        await pending.evaluate(e=>e.click());
        assert.deepEqual((await snapshot(page)).calls,before.calls);
      };
      await submit(mode);
      if(mode==="failure"){
        await confirm.getByText("Couldn't clear the usage log. Try again.",{exact:true}).waitFor();
        assert.deepEqual((await snapshot(page)).calls,before.calls);
        await setMode("working");
        await submit("retry");
      }
      await confirm.waitFor({state:"hidden"});
      await app.getByText("Usage log cleared.",{exact:true}).waitFor();
      const after=await snapshot(page);
      assert.deepEqual(after.calls,[]);
      for(const key of ["foodLog","foods","drinks","chats"])assert.deepEqual(after[key],before[key]);
      return;
    }
    const card=app.locator(".settings-status-card").filter({hasText:"Google Drive"});
    const backup=card.getByRole("button",{name:"Back up now",exact:true});
    const before=await snapshot(page);
    await setMode(baseMode);
    if(mode==="offline")await context.setOffline(true);
    const submit=async label=>{
      await measure(page,backup,{selector:".settings-status-card",contains:"Google Drive",feedbackSelector:'[role="progressbar"]'},"Preparing backup…","Back up now",label);
      assert.equal(await backup.count(),0);
      assert.ok(await card.getByRole("button",{name:"Google Drive options",exact:true}).isDisabled());
      assert.deepEqual((await snapshot(page)).driveFiles,before.driveFiles);
    };
    await submit(mode);
    if(mode==="offline"){
      await card.getByText("No connection. Try again.",{exact:true}).waitFor();
      assert.deepEqual((await snapshot(page)).driveFiles,before.driveFiles);
      await context.setOffline(false);
      await setMode("working");
      await submit("retry");
    }
    await card.getByText("Backup is up to date · Backed up just now",{exact:true}).waitFor();
    assert.ok(await backup.isEnabled());
    assert.equal((await snapshot(page)).driveFiles.length,before.driveFiles.length+1);
  }finally{await context.close();}
}

// MF-16, ST-05b, BK-16a: measure destructive confirmations against synthetic
// persisted state, including partial remote completion rather than assuming rollback.
async function destructiveFixture(browser,mode,kind) {
  const context=await browser.newContext({viewport:{width:1280,height:1200},reducedMotion:"reduce"});
  const page=await context.newPage();
  try {
    await page.goto(url);
    await page.evaluate(({kind,key})=>{
      const s=Ahaarly.seed();s.signed=true;s.settings.key=true;
      if(kind==="drive"){s.drive=true;s.driveFiles=[{id:101},{id:102}];}
      localStorage.setItem(key,JSON.stringify(s));
    },{kind,key:storageKey});
    await page.reload();
    await page.locator("#preview-size").selectOption("412");
    const app=page.locator("#app");
    const before=await snapshot(page);
    const target=before.foods[0];
    if(kind==="delete"){
      await app.getByRole("navigation",{name:"Main"}).getByRole("button",{name:"Food log",exact:true}).click();
      await app.getByRole("group",{name:"Food"}).getByRole("button",{name:"My Foods",exact:true}).click();
      await app.getByRole("button",{name:target.name,exact:true}).click();
      await app.getByRole("button",{name:"Delete "+target.name,exact:true}).click();
    }else{
      await app.getByRole("navigation",{name:"Main"}).getByRole("button",{name:"Profile",exact:true}).click();
      await app.getByRole("button",{name:"Settings",exact:true}).click();
      await app.getByRole("button",{name:kind==="key"?"AI setup":"Backup",exact:true}).click();
      if(kind==="key"){
        await app.getByRole("button",{name:"API key options",exact:true}).click();
        await app.getByRole("button",{name:"Remove key",exact:true}).click();
      }else{
        await app.getByRole("button",{name:"Google Drive options",exact:true}).click();
        await app.getByRole("button",{name:"Delete backups from Drive",exact:true}).click();
      }
    }
    const title=kind==="delete"?"Delete saved food?":kind==="key"?"Remove API key?":"Delete backups from Drive?";
    const initial=kind==="delete"?"Delete":kind==="key"?"Remove":"Delete backups";
    const pendingText=kind==="delete"?"Deleting…":kind==="key"?"Removing…":"Deleting backups…";
    const failureMode=kind==="delete"?"saved-food-delete-failure":kind==="key"?"key-removal-failure":"drive-delete-failure";
    const error=kind==="delete"?"Couldn't delete the saved food. Try again.":kind==="key"?"Couldn't remove the key. Your existing key is still saved. Try again.":"Some backup copies may have been deleted. Retry deletion to remove remaining copies.";
    const dialog=app.getByRole("dialog",{name:title,exact:true});
    const selectMode=value=>page.locator("#preview-connections").selectOption(value);
    const assertUnrelated=state=>{
      for(const k of ["foodLog","drinks","chats","calls"])assert.deepEqual(state[k],before[k],k+" preserved");
      if(kind!=="delete")assert.deepEqual(state.foods,before.foods);
      if(kind!=="key")assert.deepEqual(state.settings,before.settings);
      if(kind!=="drive")assert.deepEqual(state.driveFiles,before.driveFiles);
    };
    const submit=async(label,buttonLabel,expected)=>{
      await measure(page,dialog.getByRole("button",{name:buttonLabel,exact:true}),
        {selector:".overlay:not([inert]) .dialog",contains:title},pendingText,buttonLabel,kind+"-"+label);
      const pending=dialog.getByRole("button",{name:pendingText,exact:true});
      assert.ok(await pending.isDisabled(),"Repeated mutation is blocked");
      assert.ok(await dialog.getByRole("button",{name:"Cancel",exact:true}).isDisabled());
      await pending.evaluate(e=>e.click());
      const observed=await snapshot(page);
      assert.deepEqual(observed,expected,"No persistence before acknowledgement");
    };
    await selectMode(mode==="normal"?"working":mode==="slow"?"slow-response":mode==="failure"?failureMode:"offline");
    if(mode==="offline")await context.setOffline(true);
    await submit(mode,initial,before);
    if(mode==="failure"||kind==="drive"&&mode==="offline"){
      await dialog.getByText(mode==="offline"?"No connection. Try again.":error,{exact:true}).waitFor();
      const failed=await snapshot(page);
      assertUnrelated(failed);
      if(kind==="drive"&&mode==="failure"){
        assert.deepEqual(failed.driveFiles,before.driveFiles.slice(1),"Partial remote deletion stays visible");
        assert.equal(failed.drive,true);
      }else assert.deepEqual(failed,before,"Failure retains the original state");
      if(mode==="offline")await context.setOffline(false);
      await selectMode("working");
      await submit("retry","Retry",failed);
    }
    await dialog.waitFor({state:"hidden"});
    const after=await snapshot(page);
    assertUnrelated(after);
    if(kind==="delete"){
      assert.deepEqual(after.foods,before.foods.filter(f=>f.id!==target.id));
      await app.getByRole("heading",{name:"My Foods",exact:true}).waitFor();
    }else if(kind==="key"){
      assert.deepEqual(after.settings,{...before.settings,key:false});
      assert.equal(after.keyCleanupPending,false);
      await app.getByText("Not set up",{exact:true}).waitFor();
    }else{
      assert.deepEqual(after.driveFiles,[]);
      assert.equal(after.drive,true,"Deleting backups does not disconnect Drive");
    }
  }finally{await context.close();}
}

// GA-L2a/GA-06: fixtures only. A deletion request needs an acknowledged
// receipt; sign-out is local and must work even when remote logout is unavailable.
async function accountFixture(browser,mode) {
  const context=await browser.newContext({viewport:{width:1280,height:1200},reducedMotion:"reduce"});
  const page=await context.newPage();
  try {
    await page.goto(url);
    await page.evaluate(key=>{
      const s=Ahaarly.seed();s.signed=true;s.settings.key=true;s.drive=true;
      localStorage.setItem(key,JSON.stringify(s));
    },storageKey);
    await page.reload();
    await page.locator("#preview-size").selectOption("412");
    const app=page.locator("#app");
    await app.getByRole("navigation",{name:"Main"}).getByRole("button",{name:"Profile",exact:true}).click();
    await app.getByRole("button",{name:"Settings",exact:true}).click();
    const before=await snapshot(page);
    const setMode=value=>page.locator("#preview-connections").selectOption(value);
    const unchanged=after=>{
      for(const key of ["foodLog","foods","drinks","chats","calls","driveFiles","drive","settings"])
        assert.deepEqual(after[key],before[key],key+" preserved");
    };
    if(mode==="signout"||mode==="signout-offline"){
      const open=app.getByRole("button",{name:"Sign out",exact:true});
      await open.click();
      const dialog=app.getByRole("dialog",{name:"Sign out of Ahaarly?",exact:true});
      await dialog.getByRole("button",{name:"Cancel",exact:true}).click();
      await dialog.waitFor({state:"hidden"});
      assert.deepEqual(await snapshot(page),before);
      await open.click();
      await page.keyboard.press("Escape");
      await dialog.waitFor({state:"hidden"});
      assert.deepEqual(await snapshot(page),before);
      await setMode(mode==="signout-offline"?"offline":"working");
      if(mode==="signout-offline")await context.setOffline(true);
      await open.click();
      // A completed local sign-out can acknowledge with the terminal screen.
      await measure(page,dialog.getByRole("button",{name:"Sign out",exact:true}),
        {selector:".auth-bottom",contains:"Log what you eat by chatting",feedbackSelector:"*"},
        "Log what you eat by chatting","Sign out",mode);
      await dialog.waitFor({state:"hidden"});
      const after=await snapshot(page);
      assert.equal(after.signed,false);
      assert.equal(after.deletionReceipt,before.deletionReceipt);
      unchanged(after);
      return;
    }
    const open=app.getByRole("button",{name:"Request account deletion",exact:true});
    await open.click();
    const title="Request account deletion?";
    const dialog=app.getByRole("dialog",{name:title,exact:true});
    await dialog.getByRole("button",{name:"Cancel",exact:true}).click();
    await dialog.waitFor({state:"hidden"});
    assert.deepEqual(await snapshot(page),before);
    await open.click();
    await setMode(mode==="normal"?"working":mode==="slow"?"slow-response":
      mode==="rejected"?"account-deletion-session-rejected":mode==="failure"?"account-deletion-failure":mode==="lost"?"account-deletion-lost-response":"offline");
    if(mode==="offline")await context.setOffline(true);
    const submit=async(label,buttonLabel)=>{
      await measure(page,dialog.getByRole("button",{name:buttonLabel,exact:true}),
        {selector:".overlay:not([inert]) .dialog",contains:title},"Submitting request…",buttonLabel,label);
      const pending=dialog.getByRole("button",{name:"Submitting request…",exact:true});
      assert.ok(await pending.isDisabled());
      assert.ok(await dialog.getByRole("button",{name:"Cancel",exact:true}).isDisabled());
      await pending.evaluate(e=>e.click());
      await page.keyboard.press("Escape");
      assert.ok(await dialog.isVisible(),"Pending request cannot be dismissed");
      assert.deepEqual(await snapshot(page),before,"No accepted receipt before acknowledgement");
    };
    await submit("deletion-"+mode,"Request deletion");
    if(mode==="failure"){
      await dialog.getByText("Couldn't submit the deletion request. Your account is still signed in. Try again.",{exact:true}).waitFor();
      assert.deepEqual(await snapshot(page),before);
      assert.ok(await dialog.getByRole("button",{name:"Cancel",exact:true}).isEnabled());
      await setMode("working");
      await submit("deletion-"+mode+"-retry","Retry");
    }
    await dialog.waitFor({state:"hidden"});
    const after=await snapshot(page);
    unchanged(after);
    assert.equal(after.signed,false);
    if(mode==="offline"||mode==="lost"){
      assert.equal(after.deletionReceipt,before.deletionReceipt);
      assert.equal(after.deletionCheckRequired,true);
      await app.getByText("Deletion request outcome is unknown. Sign in with Google to check your account status. Your local data remains on this phone.",{exact:true}).waitFor();
      assert.equal(await app.getByText("Deletion request submitted",{exact:true}).count(),0);
      assert.equal(await app.getByRole("button",{name:"Request deletion",exact:true}).count(),0);
      // Reload online and verify that the account gate survives navigation/restart.
      await context.setOffline(false);
      await page.reload();
      await app.getByText("Deletion request outcome is unknown. Sign in with Google to check your account status. Your local data remains on this phone.",{exact:true}).waitFor();
      unchanged(await snapshot(page));
    }else if(mode==="rejected"){
      assert.equal(after.deletionReceipt,before.deletionReceipt);
      await app.getByText("Your session is no longer valid. Sign in to check your account status.",{exact:true}).waitFor();
      assert.equal(await app.getByText("Deletion request submitted",{exact:true}).count(),0);
    }else{
      assert.equal(after.deletionReceipt.reference,"PREVIEW-DELETION-001");
      await app.getByText("Reference: PREVIEW-DELETION-001",{exact:true}).waitFor();
      await app.getByRole("button",{name:"Continue to sign in",exact:true}).click();
      await app.getByText("Reference: PREVIEW-DELETION-001",{exact:true}).waitFor();
      assert.ok(await app.getByRole("button",{name:"Cancel request",exact:true}).isEnabled());
      assert.deepEqual(await snapshot(page),after);
    }
  }finally{await context.close();}
}

async function run(){
  await ready();
  fs.mkdirSync(output,{recursive:true});
  const browser=await chromium.launch({headless:true});
  const failures=[];
  try{
    for(const mode of ["normal","slow","offline"])for(const kind of ["read","write"]){
      try{await fixture(browser,mode,kind);}
      catch(e){failures.push({mode,kind,error:String(e.message)});console.error(mode,kind,e);}
    }
    for(const kind of ["food","plan","clear","backup"]){
      for(const mode of ["normal","slow","offline",...(kind==="backup"?[]:["failure"])]){
        try{await criticalFixture(browser,mode,kind);}
        catch(e){failures.push({mode,kind,error:String(e.message)});console.error(mode,kind,e);}
      }
    }
    for(const kind of ["delete","drive"]){
      for(const mode of ["normal","slow","offline","failure"]){
        try{await destructiveFixture(browser,mode,kind);}
        catch(e){failures.push({mode,kind,error:String(e.message)});console.error(mode,kind,e);}
      }
    }
    for(const mode of ["normal","slow","offline","failure","rejected","lost","signout","signout-offline"]){
      try{await accountFixture(browser,mode);}
      catch(e){failures.push({mode,kind:"account",error:String(e.message)});console.error(mode,"account",e);}
    }
  }finally{
    await browser.close();
    fs.writeFileSync(path.join(output,"interaction-feedback-timing.json"),
      JSON.stringify({scope:"synthetic browser fixtures; frame opportunity, not physical paint",budgetMs,samples,failures},null,2));
  }
  assert.equal(failures.length,0,"LK-24/25 interaction timing or terminal-state regressions");
  assert.equal(samples.length,45);
}
run().catch(e=>{console.error(e);process.exitCode=1;}).finally(()=>server.kill());
