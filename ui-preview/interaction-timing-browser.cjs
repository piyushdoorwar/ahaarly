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
          return [...(container?.querySelectorAll('[role="status"]')||[])].some(e=>{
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
    await app.getByRole("button",{name:"Chat menu",exact:true}).click();
    await app.getByRole("button",{name:kind==="read"?"Dashboard":"Settings",exact:true}).click();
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
  }finally{
    await browser.close();
    fs.writeFileSync(path.join(output,"interaction-feedback-timing.json"),
      JSON.stringify({scope:"synthetic browser fixtures; frame opportunity, not physical paint",budgetMs,samples,failures},null,2));
  }
  assert.equal(failures.length,0,"LK-24/25 interaction timing or terminal-state regressions");
  assert.equal(samples.length,6);
}
run().catch(e=>{console.error(e);process.exitCode=1;}).finally(()=>server.kill());
