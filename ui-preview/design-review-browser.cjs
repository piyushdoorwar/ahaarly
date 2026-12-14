"use strict";
// LK-25/33..40: actual browser measurements and screenshots, no service calls.
const { chromium } = require("../backend/tests/e2e/node_modules/playwright");
const { spawn } = require("node:child_process");
const fs = require("node:fs");
const path = require("node:path");
const assert = require("node:assert/strict");
const output = process.env.AHAARLY_UI_REVIEW_DIR || path.join(__dirname,"review-artifacts");
const url = "http://127.0.0.1:8765/";
const server = spawn("python3",["-u","ui-preview/serve.py"],{cwd:path.join(__dirname,".."),stdio:["ignore","pipe","inherit"]});
async function ready(){
  for(let i=0;i<100;i++){
    try {if((await fetch(url)).ok)return;}catch{}
    await new Promise(r=>setTimeout(r,100));
  }
  throw Error("Preview did not start");
}
async function run(){
  await ready();
  fs.mkdirSync(output,{recursive:true});
  const browser=await chromium.launch({headless:true});
  try{
    const page=await browser.newPage({viewport:{width:1280,height:1200},reducedMotion:"reduce",colorScheme:"light"});
    const failures=[];
    page.on("pageerror",error=>failures.push(error.message));
    await page.goto(url);
    await page.evaluate(()=>{
      const data=Ahaarly.seed();
      data.signed=true;
      data.settings.key=false;
      localStorage.setItem("ahaarly-figma-preview-v1",JSON.stringify(data));
    });
    await page.reload();
    const device=page.locator(".preview-device");
    const app=page.locator("#app");
    const select=async(name,value)=>page.locator("#preview-"+name).selectOption(value);
    const screenshot=async(name)=>device.screenshot({path:path.join(output,name+".png"),animations:"disabled"});
    const styles=async(selector)=>page.locator(selector).first().evaluate(el=>{
      const s=getComputedStyle(el);
      return {paddingLeft:s.paddingLeft,paddingRight:s.paddingRight,paddingTop:s.paddingTop,
        gap:s.gap,borderColor:s.borderTopColor,borderWidth:s.borderTopWidth,fontSize:s.fontSize,
        width:el.getBoundingClientRect().width,height:el.getBoundingClientRect().height};
    });
    const body=()=>styles("#app .body");
    const openSettings=async()=>{
      await app.getByRole("button",{name:"Chat menu",exact:true}).click();
      await app.getByRole("button",{name:"Settings",exact:true}).click();
      await app.getByRole("heading",{name:"Settings",exact:true}).first().waitFor();
    };
    await select("size","360");
    assert.equal(await device.evaluate(e=>e.clientWidth),360);
    assert.equal(await device.evaluate(e=>e.clientHeight),640);
    await screenshot("chat-current-360-light");
    await select("design","draft16");
    assert.equal((await body()).paddingLeft,"16px");
    assert.equal((await body()).gap,"24px");
    await screenshot("chat-draft16-360-light");
    await select("design","draft20");
    assert.equal((await body()).paddingLeft,"20px");
    await screenshot("chat-draft20-360-light");
    await select("design","draft16");
    await openSettings();
    const band=await styles("#app .page-band");
    assert.equal(band.paddingLeft,"12px");
    assert.equal((await body()).paddingTop,"0px");
    assert.equal((await styles("#app .section")).borderWidth,"0px");
    await screenshot("settings-draft16-360-light");
    await select("theme","dark");
    await screenshot("settings-draft16-360-dark");
    await select("size","600");
    assert.equal(await device.evaluate(e=>e.clientWidth),600);
    await select("text","large");
    await screenshot("settings-draft16-600-dark-large");
    await app.getByRole("button",{name:/AI setup/}).click();
    // Password inputs have no implicit textbox role; locate by accessible label instead.
    const key=app.getByLabel("API key",{exact:true});
    await key.fill("synthetic-review-only");
    assert.equal((await styles("#app input[name=apiKey]")).borderColor,"rgb(60, 194, 122)");
    await key.blur();
    assert.equal((await styles("#app input[name=apiKey]")).borderColor,"rgb(117, 122, 119)");
    await select("theme","light");
    assert.equal((await styles("#app input[name=apiKey]")).borderColor,"rgb(127, 139, 132)");
    await select("design","draft20");
    assert.equal(await key.inputValue(),"synthetic-review-only");
    assert.equal((await body()).paddingLeft,"20px");
    await select("design","draft16");
    await select("size","360");
    await screenshot("ai-setup-draft16-360-light-large");
    await select("text","normal");
    await select("design","current");
    assert.equal(await key.inputValue(),"synthetic-review-only");
    assert.equal((await styles("#app input[name=apiKey]")).borderColor,"rgb(197, 208, 201)");
    // LI-10..14: inspect actual independent compact control, sheet, nested method and preference.
    await app.getByRole("button",{name:"Back",exact:true}).click();
    await app.getByRole("button",{name:"Back",exact:true}).click();
    await app.getByRole("button",{name:"My Foods",exact:true}).click();
    await app.getByRole("button",{name:"Rolled oats",exact:true}).click();
    await app.getByText("High in protein",{exact:true}).waitFor();
    await select("design","draft16");
    await screenshot("label-insights-detail-360-light");
    await app.getByRole("button",{name:"About these labels",exact:true}).click();
    const sheet=app.getByRole("dialog",{name:"Rolled oats"});
    await sheet.getByText("Experimental",{exact:true}).waitFor();
    await screenshot("label-insights-sheet-360-light");
    await sheet.getByRole("button",{name:"How these are worked out"}).click();
    await app.getByRole("dialog",{name:"How these are worked out"}).getByText("Ruleset: LI-2026-1").waitFor();
    await select("theme","dark");
    await screenshot("label-insights-methodology-360-dark");
    await app.getByRole("button",{name:"Back to labels"}).click();
    await sheet.getByRole("button",{name:"Close"}).click();
    await app.getByRole("button",{name:"Back",exact:true}).click();
    // Compact info is separate from the food-row action.
    await app.locator(".saved-food-insight-row").filter({hasText:"Rolled oats"}).getByRole("button",{name:"About these labels"}).click();
    await sheet.waitFor();
    await sheet.getByRole("button",{name:"Close"}).click();
    await app.getByRole("button",{name:"Back",exact:true}).click();
    await app.getByRole("button",{name:"Add attachment",exact:true}).click();
    await app.getByRole("button",{name:"Use sample nutrition label",exact:true}).click();
    await app.getByRole("button",{name:"Add attachment",exact:true}).click();
    await app.getByRole("button",{name:"Use second product label",exact:true}).click();
    await app.getByRole("textbox",{name:"Message Ahaarly"}).fill("log these");
    await app.getByRole("button",{name:"Send",exact:true}).click();
    await app.getByText(/Your draft is unchanged/).waitFor();
    assert.equal(await app.getByRole("textbox",{name:"Message Ahaarly"}).inputValue(),"log these");
    assert.equal(await app.locator(".photo-attachment").count(),2);
    await screenshot("chat-ambiguous-packages-360-dark");
    await app.getByRole("button",{name:"Remove photo 2"}).click();
    assert.equal(await app.locator(".photo-attachment").count(),1);
    // Local label review works without a demo AI key, then the final Save stays visible.
    await app.getByRole("textbox",{name:"Message Ahaarly"}).fill("log 50 g");
    await app.getByRole("button",{name:"Send",exact:true}).click();
    const local=app.getByRole("dialog",{name:"Read from label"});
    await local.getByRole("button",{name:"Review nutrition"}).click();
    // The proposed entry is not saved yet. Open its existing confirmation sheet.
    const reviewButton=app.getByRole("button",{name:/review and save|review nutrition|review/i}).last();
    await reviewButton.click();
    const review=app.locator(".overlay:not([inert]) .dialog");
    const save=review.getByRole("button",{name:"Save",exact:true});
    await save.waitFor();
    assert.equal(await save.evaluate(e=>!!e.closest(".review-action-footer")),true);
    const before=await save.boundingBox();
    await review.locator(".dialog-body").evaluate(e=>e.scrollTop=e.scrollHeight);
    const after=await save.boundingBox();
    assert.equal(after.y,before.y);
    const frame=await device.boundingBox();
    assert.ok(after.y>=frame.y && after.y+after.height<=frame.y+frame.height);
    await screenshot("nutrition-review-pinned-360-dark");
    // Management journeys use a fresh synthetic signed-in account.
    await page.evaluate(()=>{const s=Ahaarly.seed();s.signed=true;s.settings.steps=true;s.settings.key=true;
      localStorage.setItem("ahaarly-figma-preview-v1",JSON.stringify(s));});
    await page.reload();
    await select("design","draft16");
    await select("size","360");
    await select("theme","light");
    await app.getByRole("button",{name:"Chat menu",exact:true}).click();
    await app.getByRole("button",{name:"Dashboard",exact:true}).click();
    const activity=app.locator(".dashboard-card").filter({has:page.getByRole("heading",{name:"Activity",exact:true})});
    await app.getByText("Today's plan",{exact:true}).scrollIntoViewIfNeeded();
    await screenshot("dashboard-plan-360-light");
    await select("connections","steps-refresh-updated");
    await activity.getByRole("button",{name:"Refresh steps",exact:true}).click();
    await activity.getByText("Refreshing steps…",{exact:true}).waitFor();
    await activity.getByText("Steps updated.",{exact:true}).waitFor();
    assert.match(await activity.innerText(),/6,450/);
    await select("connections","steps-refresh-failure");
    await activity.getByRole("button",{name:"Refresh steps",exact:true}).click();
    await activity.getByText(/Last known count shown/).waitFor();
    assert.match(await activity.innerText(),/6,450/);
    await activity.scrollIntoViewIfNeeded();
    await screenshot("dashboard-steps-failure-360-light");
    await select("connections","steps-refresh-empty");
    await activity.getByRole("button",{name:"Refresh steps",exact:true}).click();
    await activity.getByText("No step data received.",{exact:true}).waitFor();
    await select("connections","working");
    await app.getByRole("button",{name:"Last 7 days",exact:true}).click();
    await screenshot("dashboard-week-360-light");
    await app.getByRole("button",{name:"Today",exact:true}).click();
    await app.getByRole("button",{name:"Open in chat",exact:true}).click();
    await app.getByText(/Meal plan ·/).first().waitFor();
    await screenshot("plan-owning-chat-360-light");
    await app.getByRole("button",{name:"Chat menu",exact:true}).click();
    await app.getByRole("button",{name:"Open Profile",exact:true}).click();
    const saveProfile=app.locator("[data-profile-save]").getByRole("button",{name:"Save",exact:true});
    await app.getByRole("button",{name:"Peanuts",exact:true}).click();
    await app.getByRole("button",{name:"Country",exact:true}).click();
    const country=app.getByRole("dialog",{name:"Country",exact:true});
    await country.getByRole("searchbox",{name:"Search countries"}).fill("India");
    await country.getByRole("button",{name:"India",exact:true}).click();
    await select("connections","profile-save-failure");
    await saveProfile.click();
    await app.getByText(/Your edits are unchanged/).waitFor();
    assert.equal(await app.getByRole("button",{name:"Peanuts",exact:true}).getAttribute("aria-pressed"),"true");
    await select("size","600");
    await select("theme","dark");
    await select("text","large");
    await screenshot("profile-preferences-600-dark-large");
    await select("connections","working");
    await saveProfile.click();
    await page.waitForFunction(()=>document.querySelector("#toast").textContent==="Profile saved locally"&&!document.querySelector("#toast").hidden);
    await app.getByRole("button",{name:"Food log",exact:true}).click();
    await screenshot("food-log-600-dark-large");
    await app.getByRole("button",{name:"Back",exact:true}).click();
    await openSettings();
    await app.getByRole("switch",{name:"Meal plan suggestion",exact:true}).click();
    await app.getByRole("switch",{name:"Meal plan suggestion",exact:true}).waitFor();
    await page.waitForFunction(()=>document.querySelector('[aria-label="Meal plan suggestion"]')?.getAttribute("aria-checked")==="false");
    await screenshot("settings-planning-preference-600-dark-large");
    for(const [name,file] of [["Health Connect","health-connect"],["Backup","backup"],["Usage","usage"]]){
      await app.getByRole("button",{name,exact:true}).click();
      await screenshot(file+"-600-dark-large");
      await app.getByRole("button",{name:"Back",exact:true}).click();
    }
    assert.deepEqual(failures,[]);
    console.log("LK-25 browser review: frame sizes, gutter comparison, grouping, light/dark outlines, large text and retained input passed.");
  }finally{await browser.close();}
}
run().catch(e=>{console.error(e);process.exitCode=1;}).finally(()=>server.kill());
