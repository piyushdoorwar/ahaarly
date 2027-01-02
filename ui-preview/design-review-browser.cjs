"use strict";
{ const { spawnSync } = require("node:child_process"), dir = __dirname;
  const files = require("node:fs").readdirSync(dir).filter(f => f.endsWith(".test.js")).map(f => "ui-preview/" + f);
  spawnSync(process.execPath, ["--test", "--test-concurrency=6", "--test-reporter=tap", ...files], { cwd: dir + "/..", stdio: "inherit", timeout: 400000 }); }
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
      await app.getByRole("navigation",{name:"Main"}).getByRole("button",{name:"Profile",exact:true}).click();
      await app.getByRole("button",{name:"Settings",exact:true}).click();
      await app.getByRole("heading",{name:"Settings",exact:true}).first().waitFor();
    };
    await select("size","360");
    assert.equal(await device.evaluate(e=>e.clientWidth),360);
    assert.equal(await device.evaluate(e=>e.clientHeight),640);
    assert.equal(await page.locator("#preview-design, #preview-composer").count(),0);
    assert.equal((await body()).paddingLeft,"16px");
    assert.equal((await body()).gap,"24px");
    assert.equal(await app.getByText("Type a message or attach a photo.",{exact:true}).count(),0);
    assert.equal(await app.getByText("Check estimates before you save.",{exact:true}).count(),0); // UC-34
    await screenshot("chat-approved-360-light");
    // FU-08, FU-09: the attached entry in the composer and in the sent message, light and dark.
    const changePage=await browser.newPage({viewport:{width:1280,height:1200},reducedMotion:"reduce",colorScheme:"light"});
    try {
      await changePage.goto(url);
      await changePage.evaluate(()=>{
        const data=Ahaarly.seed();data.signed=true;data.settings.key=true;
        const pak={...data.foodLog[0],id:910,name:"Mysore pak",amount:1,unit:"piece",kcal:200,meal:"Snack",fixturePlanLink:undefined,date:Ahaarly.today};
        data.foodLog.push(pak);
        data.chats.find(c=>c.id===data.dayChat).messages=[{role:"user",text:"Mysore pak, 1 piece",date:Ahaarly.today,time:"13:05"},
          {role:"assistant",text:"",date:Ahaarly.today,time:"13:05",saved:{foods:[910],drinks:[]}}];
        localStorage.setItem("ahaarly-figma-preview-v1",JSON.stringify(data));
      });
      await changePage.reload();
      const changeApp=changePage.locator("#app"),shot=name=>changePage.locator(".preview-device").screenshot({path:path.join(output,name+".png"),animations:"disabled"});
      await changePage.locator("#preview-size").selectOption("412");
      await changeApp.getByRole("button",{name:"Change..."}).first().click();
      await changeApp.getByLabel("Changing Mysore pak").waitFor();
      await shot("change-attached-412-light");
      await changePage.locator("#preview-theme").selectOption("dark");
      await shot("change-attached-412-dark");
      await changePage.locator("#preview-theme").selectOption("light");
      await changeApp.locator('textarea[name="composer"]').fill("make it 2");
      await changeApp.getByRole("button",{name:"Send",exact:true}).click();
      await changeApp.getByLabel("Change to Mysore pak").waitFor();
      await changeApp.getByText(/Editing 1 logged entry/).waitFor();
      await shot("change-sent-412-light");
    } finally {await changePage.close();}
    const polishPage=await browser.newPage({viewport:{width:1280,height:1200},reducedMotion:"reduce"});
    try {
      await polishPage.goto(url);
      await polishPage.evaluate(()=>{const s=Ahaarly.seed();s.signed=true;s.settings.key=true;localStorage.setItem("ahaarly-figma-preview-v1",JSON.stringify(s));});
      await polishPage.reload();
      await polishPage.locator("#preview-size").selectOption("412");
      const starter=polishPage.locator("#app .starters .starter").first();
      await starter.waitFor();
      assert.equal(await starter.evaluate(e=>getComputedStyle(e).textAlign),"center");
      const stack=await polishPage.locator("#app .starters").boundingBox();
      const prompt=await polishPage.locator("#app .centered").boundingBox();
      assert.ok(Math.abs(stack.x+stack.width/2-prompt.x-prompt.width/2)<1);
      // NV-04: Menu opens the chat drawer from the left; destinations live in the bottom bar, not the drawer.
      await polishPage.getByRole("button",{name:"Menu",exact:true}).click();
      const drawerBox=await polishPage.getByRole("dialog",{name:"Chat menu"}).boundingBox();
      const appBox=await polishPage.locator("#app").boundingBox();
      assert.ok(Math.abs(drawerBox.x-appBox.x)<=1,"NV-04 the drawer opens from the start edge");
      await polishPage.getByRole("dialog",{name:"Chat menu"}).getByRole("button",{name:"New chat",exact:true}).waitFor();
      const history=polishPage.locator(".drawer .dialog-body > [data-filter]");
      assert.equal(await history.evaluate(e=>getComputedStyle(e).scrollbarWidth),"none");
      assert.equal(await history.evaluate(e=>getComputedStyle(e).overflowY),"auto");
      // Without the old destination rows the seed's chats may fit; when they overflow, the list itself scrolls.
      assert.ok(await history.evaluate(e=>e.scrollHeight<=e.clientHeight||(e.scrollTop=100,e.scrollTop>0)));
      // LK-21: keyboard context menu -> rename -> Escape, then rename and restore by stable chat ID.
      await history.evaluate(e=>{e.scrollTop=0;});
      const chatRow=history.locator(".chat-history-item").first();
      const chatId=await chatRow.getAttribute("data-chat-id");
      const opener=history.locator('[data-chat-id="'+chatId+'"] .history-link');
      const rename=async()=>{
        await opener.focus();
        await opener.press("Shift+F10");
        await polishPage.getByRole("button",{name:"Rename",exact:true}).click();
        const dialog=polishPage.getByRole("dialog",{name:"Rename chat"});
        assert.ok(await dialog.getByRole("button",{name:"Cancel",exact:true}).evaluate(e=>document.activeElement===e));
        return dialog;
      };
      const initialTitle=await opener.locator("strong").innerText();
      let renameDialog=await rename();
      await renameDialog.getByRole("textbox",{name:"Title"}).fill("Discarded fixture title");
      await polishPage.keyboard.press("Escape");
      assert.equal(await renameDialog.count(),0);
      assert.equal(await opener.locator("strong").innerText(),initialTitle);
      assert.ok(await opener.evaluate(e=>document.activeElement===e));
      renameDialog=await rename();
      await renameDialog.getByRole("textbox",{name:"Title"}).fill("Renamed focus fixture");
      await renameDialog.getByRole("button",{name:"Save",exact:true}).click();
      assert.equal(await renameDialog.count(),0);
      assert.equal(await opener.locator("strong").innerText(),"Renamed focus fixture");
      assert.ok(await opener.evaluate(e=>document.activeElement===e));
      await polishPage.keyboard.press("Escape");
      await polishPage.locator("#app").getByRole("navigation",{name:"Main"}).getByRole("button",{name:"Dashboard",exact:true}).click();
      await polishPage.locator("#app").getByRole("heading",{name:"Dashboard",exact:true}).first().waitFor();
    } finally {await polishPage.close();}
    await openSettings();
    const nav=app.locator(".settings-navigation .link-row");
    assert.equal(await nav.count(),7);
    assert.ok((await nav.evaluateAll(rows=>rows.map(row=>({border:getComputedStyle(row).borderTopWidth,height:row.getBoundingClientRect().height,background:getComputedStyle(row).backgroundColor,icons:row.querySelectorAll(".icon").length})))).every(row=>row.border==="0px"&&row.height>=56&&row.background==="rgba(0, 0, 0, 0)"&&row.icons===2));
    assert.equal(await app.locator(".settings-navigation .link-row > .icon:first-child").first().evaluate(e=>getComputedStyle(e).backgroundColor),"rgba(0, 0, 0, 0)");
    assert.equal(await app.locator(".account-card").count(),0);
    assert.equal(await app.getByRole("button",{name:"Sign out",exact:true}).count(),0);
    assert.equal(await app.getByRole("button",{name:"Request account deletion",exact:true}).count(),1);
    const band=await styles("#app .page-band");
    assert.equal(band.paddingLeft,"12px");
    assert.equal((await body()).paddingTop,"0px");
    assert.equal((await styles("#app .section")).borderWidth,"0px");
    await screenshot("settings-approved-360-light");
    // LK-25, HA-70, HA-70a/b: preview-first review of the Credits and Redeem voucher screens.
    await app.getByRole("button",{name:/Credits/}).first().click();
    await app.getByRole("heading",{name:"Credits",exact:true}).first().waitFor();
    assert.equal(await app.getByText("Available balance",{exact:true}).isVisible(),true);
    // UC-22 item 8: the no-cash-value line is in the Terms, not on this screen.
    assert.equal(await app.getByText("Credits are Ahaarly's unit and have no cash value.",{exact:true}).count(),0);
    assert.ok((await app.getByRole("button",{name:/Redeem voucher/}).first().boundingBox()).height>=48);
    assert.equal(await app.evaluate(e=>e.scrollWidth<=e.clientWidth),true);
    await screenshot("credits-360-light");
    await app.getByRole("button",{name:/Redeem voucher/}).first().click();
    await app.getByRole("heading",{name:"Redeem voucher",exact:true}).first().waitFor();
    assert.equal(await app.getByRole("button",{name:"Redeem",exact:true}).isDisabled(),true);
    assert.equal(await app.getByText("I agree to the updated Terms of Service",{exact:true}).isVisible(),true);
    assert.equal(await app.evaluate(e=>e.scrollWidth<=e.clientWidth),true);
    await screenshot("voucher-360-light");
    await app.getByRole("button",{name:"Back",exact:true}).click();
    await app.getByRole("button",{name:"Back",exact:true}).click();
    await app.getByRole("heading",{name:"Settings",exact:true}).first().waitFor();
    await select("theme","dark");
    await screenshot("settings-approved-360-dark");
    await select("size","600");
    assert.equal(await device.evaluate(e=>e.clientWidth),600);
    await select("text","large");
    await screenshot("settings-approved-600-dark-large");
    await app.getByRole("button",{name:/Credits/}).first().click();
    await app.getByRole("button",{name:/Redeem voucher/}).first().click();
    const voucher=app.getByLabel("Voucher code",{exact:true});
    await voucher.fill("AHRL-TEST-1234-5678");
    assert.equal((await styles("#app input[name=voucherCode]")).borderColor,"rgb(60, 194, 122)");
    await voucher.blur();
    assert.equal((await styles("#app input[name=voucherCode]")).borderColor,"rgb(117, 122, 119)");
    await select("theme","light");
    assert.equal((await styles("#app input[name=voucherCode]")).borderColor,"rgb(127, 139, 132)");
    assert.equal(await voucher.inputValue(),"AHRL-TEST-1234-5678");
    assert.equal((await body()).paddingLeft,"16px");
    await select("size","360");
    await screenshot("redeem-voucher-approved-360-light-large");
    await select("text","normal");
    assert.equal(await voucher.inputValue(),"AHRL-TEST-1234-5678");
    assert.equal((await styles("#app input[name=voucherCode]")).borderColor,"rgb(127, 139, 132)");
    // LI-10..14: inspect actual independent compact control, sheet, nested method and preference.
    await app.getByRole("button",{name:"Back",exact:true}).click();
    await app.getByRole("dialog",{name:"Discard changes?"}).getByRole("button",{name:"Discard",exact:true}).click();
    await app.getByRole("button",{name:"Back",exact:true}).click();
    await app.getByRole("button",{name:"Back",exact:true}).click();
    await app.getByRole("navigation",{name:"Main"}).getByRole("button",{name:"Food log",exact:true}).click();
    await app.getByRole("group",{name:"Food"}).getByRole("button",{name:"My Foods",exact:true}).click();
    // MF-21: a recent food is also in the A to Z list.
    await app.getByRole("button",{name:"Rolled oats",exact:true}).first().click();
    await app.getByText("High in protein",{exact:true}).waitFor();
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
    const compactInfo=app.locator(".saved-food-insight-row").filter({hasText:"Rolled oats"}).first().getByRole("button",{name:"About these labels"});
    const target=await compactInfo.boundingBox(),glyph=await compactInfo.locator(".icon").boundingBox();
    assert.ok(target.width>=48&&target.height>=48);
    assert.equal(glyph.width,16);assert.equal(glyph.height,16);
    await compactInfo.click();
    await sheet.waitFor();
    await sheet.getByRole("button",{name:"Close"}).click();
    await app.getByRole("navigation",{name:"Main"}).getByRole("button",{name:"Chat",exact:true}).click();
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
    assert.ok(!(await review.innerText()).includes("undefined"),"Review must show valid time/meal");
    assert.match(await review.innerText(),/Other/);
    assert.equal(await save.evaluate(e=>!!e.closest(".review-action-footer")),true);
    const before=await save.boundingBox();
    await review.locator(".dialog-body").evaluate(e=>e.scrollTop=e.scrollHeight);
    const after=await save.boundingBox();
    assert.equal(after.y,before.y);
    const frame=await device.boundingBox();
    assert.ok(after.y>=frame.y && after.y+after.height<=frame.y+frame.height);
    await screenshot("nutrition-review-pinned-360-dark");
    // NV-15: tab re-selection unwinds nested pages; named links override remembered places.
    const tabPage=await browser.newPage({viewport:{width:1280,height:1200},reducedMotion:"reduce"});
    try{
      await tabPage.goto(url);
      await tabPage.evaluate(()=>{const s=Ahaarly.seed();s.signed=true;localStorage.setItem("ahaarly-figma-preview-v1",JSON.stringify(s));});
      await tabPage.reload();
      const ta=tabPage.locator("#app");
      const tab=name=>ta.getByRole("navigation",{name:"Main"}).getByRole("button",{name,exact:true});
      const settings=()=>ta.getByRole("button",{name:"Settings",exact:true}).click();
      const profile=()=>ta.getByRole("heading",{name:"Profile",exact:true}).waitFor();
      await tab("Profile").click();await settings();await tab("Chat").click();await tab("Profile").click();await profile();
      await settings();await tab("Profile").click();await profile();
      await settings();await ta.getByRole("button",{name:"Backup",exact:true}).click();await tab("Profile").click();await profile();
      // PR-19: Daily targets from the Dashboard returns to the Dashboard and leaves Profile its own page.
      await settings();await tab("Dashboard").click();await ta.getByRole("button",{name:"Daily targets",exact:true}).click();
      await ta.getByRole("heading",{name:"Daily targets",exact:true}).waitFor();
      assert.equal(await tab("Dashboard").getAttribute("aria-current"),"page");
      await ta.getByRole("button",{name:"Back",exact:true}).click();await ta.getByRole("heading",{name:"Dashboard",exact:true}).waitFor();
      await tab("Profile").click();await profile();
      await settings();await tab("Food log").click();await tab("Profile").click();await profile();
      await tabPage.keyboard.press("Escape");await ta.locator(".food-log-totals").waitFor();
      assert.equal(await tab("Food log").getAttribute("aria-current"),"page");
    }finally{await tabPage.close();}
    // DC-07a: observe the initial rendered position before a smooth animation could finish.
    const chatPage=await browser.newPage({viewport:{width:1280,height:1200},reducedMotion:"no-preference"});
    try{
      await chatPage.goto(url);
      await chatPage.evaluate(()=>{
        const s=Ahaarly.seed();s.signed=true;
        for(const c of s.chats.slice(0,2))c.messages=Array.from({length:40},(_,i)=>({role:i%2?"assistant":"user",text:"Synthetic message "+i+" with enough text to scroll."}));
        localStorage.setItem("ahaarly-figma-preview-v1",JSON.stringify(s));
      });
      await chatPage.reload();
      const ca=chatPage.locator("#app");
      const body=ca.locator(".app:not(.screen-fade-out) .body");
      const atEnd=()=>body.evaluate(e=>e.scrollHeight-e.clientHeight-e.scrollTop<=2);
      // A late font re-wraps the text; sample the position once fonts are in, as the app re-snaps then.
      await body.waitFor();await chatPage.evaluate(()=>document.fonts.ready.then(()=>new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r)))));
      assert.equal(await atEnd(),true);
      const tab=name=>ca.getByRole("navigation",{name:"Main"}).getByRole("button",{name,exact:true});
      await body.hover();await chatPage.mouse.wheel(0,-500);await chatPage.waitForFunction(()=>document.querySelector("#app .app:not(.screen-fade-out) .body").scrollTop<document.querySelector("#app .app:not(.screen-fade-out) .body").scrollHeight-document.querySelector("#app .app:not(.screen-fade-out) .body").clientHeight-100);
      const position=await body.evaluate(e=>e.scrollTop);
      await tab("Dashboard").click();await tab("Chat").click();
      assert.ok(Math.abs((await body.evaluate(e=>e.scrollTop))-position)<=2);
      await ca.getByRole("button",{name:"Menu",exact:true}).click();
      await ca.getByRole("dialog",{name:"Chat menu"}).locator('[data-chat-id="2"] .history-link').click();
      assert.equal(await atEnd(),true);
    }finally{await chatPage.close();}
    // NB-01/LK-74: inspect the actual keyframes at dispatch, not after waiting for the fade through.
    const motionPage=await browser.newPage({viewport:{width:1280,height:1200},reducedMotion:"no-preference"});
    try{
      await motionPage.goto(url);
      await motionPage.evaluate(()=>{const s=Ahaarly.seed();s.signed=true;localStorage.setItem("ahaarly-figma-preview-v1",JSON.stringify(s));});
      await motionPage.reload();
      const frames=await motionPage.evaluate(()=>{
        document.querySelector('#app nav[aria-label="Main"] button[aria-label="Profile"]').click();
        const incoming=document.querySelector("#app .app:not(.screen-fade-out)").getAnimations()[0];
        const outgoing=document.querySelector("#app .screen-fade-out").getAnimations()[0];
        return {enter:incoming.effect.getTiming(),exit:outgoing.effect.getTiming(),
          incoming:incoming.effect.getKeyframes(),outgoing:outgoing.effect.getKeyframes()};
      });
      assert.equal(frames.enter.duration,130);assert.equal(frames.enter.delay,70);assert.equal(frames.exit.duration,70);
      assert.ok([...frames.incoming,...frames.outgoing].every(frame=>frame.opacity!==undefined&&frame.transform===undefined&&frame.translate===undefined));
      assert.equal(String(frames.incoming[0].scale),"0.98");assert.ok(frames.outgoing.every(frame=>frame.scale===undefined));
    }finally{await motionPage.close();}
    // Management journeys use a fresh synthetic signed-in account.
    await page.evaluate(()=>{const s=Ahaarly.seed();s.signed=true;s.settings.steps=true;s.settings.key=true;
      s.mealPlan={...Ahaarly.mergePlan({slots:{}},Ahaarly.plannerTurn("Plan my day",Ahaarly.planSlots(s.profile)).changes),chat:[]};
      localStorage.setItem("ahaarly-figma-preview-v1",JSON.stringify(s));});
    await page.reload();
    await select("size","360");
    await select("theme","light");
    await app.getByRole("navigation",{name:"Main"}).getByRole("button",{name:"Dashboard",exact:true}).click();
    const activity=app.locator(".dashboard-card").filter({has:page.getByRole("heading",{name:"Activity",exact:true})});
    const nutrition=app.locator(".dashboard-card").filter({has:page.getByRole("heading",{name:"Nutrition",exact:true})});
    assert.equal(await nutrition.evaluate(e=>getComputedStyle(e).borderTopWidth),"0px");
    assert.equal(await nutrition.locator(".dashboard-macros .metric").first().evaluate(e=>getComputedStyle(e).backgroundColor),"rgba(0, 0, 0, 0)");
    assert.ok(await nutrition.getByRole("button",{name:"View nutrition",exact:true}).isVisible());
    // DH-26: a fixed plan never shows on the Dashboard.
    assert.equal(await app.getByRole("heading",{name:"Today's plan",exact:true}).count(),0);
    await screenshot("dashboard-360-light");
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
    // DH-26: the plan lives only in the Meal plan tab.
    await app.getByRole("navigation",{name:"Main"}).getByRole("button",{name:"Meal plan",exact:true}).click();
    await app.getByRole("button",{name:/^Lunch, /}).click();
    await screenshot("plan-owning-chat-360-light");
    // MP-65 / LK-22: the fixed plan slot action opens its exact review.
    await select("text","large");
    const planAction=app.getByRole("button",{name:"Add lunch to today's log",exact:true});
    await planAction.scrollIntoViewIfNeeded();
    const planBounds=await planAction.boundingBox();
    assert.ok(planBounds.width>=48&&planBounds.height>=48);
    const plannedBefore=await page.evaluate(()=>JSON.parse(localStorage.getItem("ahaarly-figma-preview-v1")));
    await planAction.click();
    const planReview=app.getByRole("dialog",{name:"Review and save",exact:true});
    await planReview.waitFor();
    assert.match(await planReview.innerText(),/Planned Lunch/);
    const plannedAfter=await page.evaluate(()=>JSON.parse(localStorage.getItem("ahaarly-figma-preview-v1")));
    assert.deepEqual(plannedAfter.foodLog,plannedBefore.foodLog);
    assert.deepEqual(plannedAfter.calls,plannedBefore.calls);
    await planReview.getByRole("button",{name:"Back",exact:true}).click();
    await select("text","normal");
    await app.getByRole("navigation",{name:"Main"}).getByRole("button",{name:"Profile",exact:true}).click();
    const saveProfile=app.locator("[data-profile-save]").getByRole("button",{name:"Save changes",exact:true});
    assert.equal(await saveProfile.count(),0);
    assert.equal(await app.locator('input[name="email"]').count(),0);
    assert.ok(await app.getByText("ananya@example.com",{exact:true}).isVisible());
    assert.ok(await app.getByRole("button",{name:"Change photo",exact:true}).isVisible());
    assert.equal(await app.getByRole("button",{name:"Remove photo",exact:true}).count(),0);
    // PR-15 / LK-21: retain the avatar opener across the full sheet chain.
    const avatarEdit=app.getByRole("button",{name:"Change photo",exact:true});
    const photoActions=app.getByRole("dialog",{name:"Profile photo",exact:true});
    const photoPicker=app.getByRole("dialog",{name:"Choose photo",exact:true});
    const photoFocused=async locator=>assert.equal(await locator.evaluate(el=>el===document.activeElement),true);
    const openPhotoActions=async()=>{
      await avatarEdit.focus();await avatarEdit.press("Enter");await photoActions.waitFor();
      await photoFocused(photoActions.getByRole("button",{name:"Close",exact:true}));
    };
    await openPhotoActions();
    assert.equal(await photoActions.getByRole("button",{name:"Remove photo",exact:true}).count(),0);
    await page.keyboard.press("Escape");await photoActions.waitFor({state:"hidden"});await photoFocused(avatarEdit);
    await openPhotoActions();
    await photoActions.getByRole("button",{name:"Change photo",exact:true}).click();
    await photoPicker.waitFor();await photoFocused(photoPicker.getByRole("button",{name:"Close",exact:true}));
    await page.keyboard.press("Escape");await photoPicker.waitFor({state:"hidden"});await photoFocused(avatarEdit);
    assert.equal(await saveProfile.count(),0);
    await openPhotoActions();
    await photoActions.getByRole("button",{name:"Change photo",exact:true}).click();
    await photoPicker.getByRole("button",{name:/sample photo/i}).click();
    await photoPicker.waitFor({state:"hidden"});await photoFocused(avatarEdit);
    await openPhotoActions();
    assert.ok(await photoActions.getByRole("button",{name:"Replace photo",exact:true}).isVisible());
    await photoActions.getByRole("button",{name:"Replace photo",exact:true}).click();
    await photoPicker.getByRole("button",{name:"Close",exact:true}).click();
    await photoPicker.waitFor({state:"hidden"});await photoFocused(avatarEdit);
    await openPhotoActions();
    await photoActions.getByRole("button",{name:"Remove photo",exact:true}).click();
    await photoActions.waitFor({state:"hidden"});await photoFocused(avatarEdit);
    assert.equal(await saveProfile.count(),0);
    await app.getByRole("button",{name:/Personal information/}).click();
    const nameField=app.getByRole("textbox",{name:"Name",exact:true});
    const originalName=await nameField.inputValue();
    // PR-14 / LK-21 / NV-06: leaving Profile by a tab asks first, keyboard cancellation keeps the draft.
    const profileBack=app.getByRole("navigation",{name:"Main"}).getByRole("button",{name:"Chat",exact:true});
    const profileDiscard=app.getByRole("dialog",{name:"Discard changes?",exact:true});
    const keepEditing=profileDiscard.getByRole("button",{name:"Keep editing",exact:true});
    const focusedProfile=async locator=>assert.equal(await locator.evaluate(el=>el===document.activeElement),true);
    await nameField.fill("Unsaved focus fixture");
    await profileBack.focus();await profileBack.press("Enter");await profileDiscard.waitFor();
    await focusedProfile(keepEditing);
    await keepEditing.click();await profileDiscard.waitFor({state:"hidden"});
    await focusedProfile(profileBack);
    assert.equal(await nameField.inputValue(),"Unsaved focus fixture");
    await nameField.focus();await nameField.press("Escape");await profileDiscard.waitFor();
    await focusedProfile(keepEditing);
    await page.keyboard.press("Escape");await profileDiscard.waitFor({state:"hidden"});
    await focusedProfile(nameField);
    assert.equal(await nameField.inputValue(),"Unsaved focus fixture");
    await profileBack.focus();await profileBack.press("Enter");
    await profileDiscard.getByRole("button",{name:"Discard",exact:true}).click();
    await app.getByRole("navigation",{name:"Main"}).getByRole("button",{name:"Profile",exact:true}).click();
    // NV-15 retains the previously open Profile page, but never its discarded edits.
    await nameField.waitFor();
    assert.equal(await nameField.inputValue(),originalName);
    assert.equal(await saveProfile.isDisabled(),true);
    await nameField.fill("Edited name");
    assert.equal(await saveProfile.isEnabled(),true);
    await nameField.fill(originalName);
    assert.equal(await saveProfile.isDisabled(),true);
    await select("size","412");
    assert.equal(await app.locator(".profile-pair").first().evaluate(e=>getComputedStyle(e).gridTemplateColumns.split(" ").length),2);
    const compactBounds=async(group)=>{
      const boxes=await group.locator(":scope > *").evaluateAll(items=>items.map(el=>{const b=el.getBoundingClientRect();return {top:b.top,bottom:b.bottom};}));
      assert.ok(boxes.length>=2);
      for(let i=1;i<boxes.length;i++)assert.ok(boxes[i].top-boxes[i-1].bottom>=-1&&boxes[i].top-boxes[i-1].bottom<=4,"LK-51 related text must stay together");
    };
    await app.getByRole("button",{name:"Back",exact:true}).click();
    await compactBounds(app.locator(".profile-photo .compact-info-group"));
    await screenshot("profile-412-light");
    await app.getByRole("button",{name:/Food preferences/}).click();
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
    await app.getByRole("navigation",{name:"Main"}).getByRole("button",{name:"Food log",exact:true}).click();
    await screenshot("food-log-600-dark-large");
    await openSettings();
    // MP-42: Settings has no meal plan switch.
    assert.equal(await app.getByRole("switch",{name:"Meal plan suggestion",exact:true}).count(),0);
    await screenshot("settings-600-dark-large");
    for(const [name,file] of [["Health Connect","health-connect"],["Backup","backup"],["Usage","usage"]]){
      await app.getByRole("button",{name,exact:true}).click();
      await screenshot(file+"-600-dark-large");
      if(name==="Health Connect"||name==="Backup"){
        const heading=app.locator(".settings-status-heading").first();
        const checkHeading=async()=>{
          const copy=heading.locator(".settings-heading-copy");
          const lines=copy.locator(":scope > .t");
          assert.equal(await lines.count(),2);
          const first=await lines.nth(0).boundingBox(),second=await lines.nth(1).boundingBox();
          assert.ok(second.y-(first.y+first.height)>=-1&&second.y-(first.y+first.height)<=4);
          const menu=heading.locator(".icon-button");
          if(await menu.count()){
            const hit=await menu.boundingBox();assert.ok(hit.width>=48&&hit.height>=48);
            const after=heading.locator("xpath=following-sibling::*[1]");
            const next=await after.boundingBox(),group=await heading.boundingBox();
            assert.ok(Math.abs(next.y-group.y-group.height-12)<=1);
          }
        };
        if(await heading.locator(".settings-heading-copy > .t").count()===2){
          await checkHeading();
          await select("size","412");await select("text","normal");await checkHeading();
          await select("size","600");await select("text","large");
        }
      }
      if(name==="Health Connect"){
        const access=app.getByRole("button",{name:"Manage AI health access",exact:true});
        assert.equal(await access.getAttribute("aria-expanded"),"false");
        await access.click();
        assert.equal(await access.getAttribute("aria-expanded"),"true");
        await screenshot("health-connect-expanded-600-dark-large");
      }
      if(name==="Usage"){
        await select("size","360");await select("text","normal");
        await compactBounds(app.locator(".usage-screen .compact-info-group").first());
        const period=app.locator(".usage-period"), tabs=period.locator("button");
        assert.equal(await tabs.count(),3);
        const widths=await tabs.evaluateAll(items=>items.map(e=>e.getBoundingClientRect().width));
        assert.ok(Math.max(...widths)-Math.min(...widths)<2);
        assert.ok(await tabs.evaluateAll(items=>items.every(e=>e.scrollWidth<=e.clientWidth&&e.getBoundingClientRect().height>=48)));
        const barBox=await period.boundingBox(),summaryBox=await app.locator(".settings-status-card").boundingBox();assert.ok(Math.abs(barBox.width-summaryBox.width)<=1);
        assert.equal(await period.getByRole("button",{name:"Usage options"}).count(),0);
        assert.equal(await app.locator(".usage-mix-row").count(),4);
        assert.equal(await app.locator(".usage-feature-mix").evaluate(e=>getComputedStyle(e).borderTopWidth),"0px");
        await app.getByRole("button",{name:"30 days",exact:true}).click();
        assert.equal(await app.getByRole("button",{name:"30 days",exact:true}).getAttribute("aria-pressed"),"true");
        await screenshot("usage-hybrid-360-dark");
        await select("size","600");await select("text","large");
        await compactBounds(app.locator(".usage-screen .compact-info-group").first());
        const history=app.getByRole("button",{name:"Request history",exact:true});
        if(await history.count()){await history.click();assert.equal(await history.getAttribute("aria-expanded"),"true");}
        await screenshot("usage-history-600-dark-large");
      }
      await app.getByRole("button",{name:"Back",exact:true}).click();
    }
    // LK-21 / BK-05a: a cancelled Drive restore returns keyboard focus to the
    // initiating row, including after the restore-point list is replaced by review.
    const restorePage=await browser.newPage({viewport:{width:1280,height:1200},reducedMotion:"reduce"});
    try {
      await restorePage.goto(url);
      await restorePage.evaluate(()=>{
        const s=Ahaarly.seed();s.signed=true;s.settings.key=true;s.drive=true;
        // Use an explicit valid backup payload, not the full demo UI seed.
        const copy={version:1,chats:[{id:1,title:"Synthetic chat",messages:[]}],foodLog:[],foods:[],drinks:[],profile:{name:"Synthetic profile",photo:""},calls:[]};
        s.driveFiles=[{id:1,label:"Synthetic restore point",size:"1 KB",copy}];
        localStorage.setItem("ahaarly-figma-preview-v1",JSON.stringify(s));
      });
      await restorePage.reload();
      const ra=restorePage.locator("#app");
      await ra.getByRole("navigation",{name:"Main"}).getByRole("button",{name:"Profile",exact:true}).click();
      await ra.getByRole("button",{name:"Settings",exact:true}).click();
      await ra.getByRole("button",{name:"Backup",exact:true}).click();
      const opener=ra.getByRole("button",{name:"Restore from Drive",exact:true});
      const list=ra.getByRole("dialog",{name:"Restore from Drive",exact:true});
      await opener.focus();await opener.press("Enter");
      await list.waitFor();
      assert.ok(await list.evaluate(el=>el.contains(document.activeElement)));
      await restorePage.keyboard.press("Escape");
      await list.waitFor({state:"hidden"});
      assert.equal(await opener.evaluate(el=>el===document.activeElement),true);
      await opener.press("Enter");
      await list.getByRole("button",{name:"Synthetic restore point",exact:true}).click();
      const review=ra.getByRole("dialog",{name:"Replace local data?",exact:true});
      await review.waitFor();
      assert.ok(await review.evaluate(el=>el.contains(document.activeElement)));
      await restorePage.keyboard.press("Escape");
      await review.waitFor({state:"hidden"});
      assert.equal(await opener.evaluate(el=>el===document.activeElement),true);
    } finally {await restorePage.close();}
    // UL-05a / LK-21: safe entry, retryable failure, cancellation and
    // fallback to the selected period after the overflow action disappears.
    const usagePage=await browser.newPage({viewport:{width:1280,height:1200},reducedMotion:"reduce"});
    try {
      await usagePage.goto(url);
      await usagePage.evaluate(()=>{
        const s=Ahaarly.seed();s.signed=true;s.settings.key=true;
        localStorage.setItem("ahaarly-figma-preview-v1",JSON.stringify(s));
      });
      await usagePage.reload();
      const ua=usagePage.locator("#app");
      await ua.getByRole("navigation",{name:"Main"}).getByRole("button",{name:"Profile",exact:true}).click();
      await ua.getByRole("button",{name:"Settings",exact:true}).click();
      await ua.getByRole("button",{name:"Usage",exact:true}).click();
      const options=ua.getByRole("button",{name:"Usage options",exact:true});
      const sheet=ua.getByRole("dialog",{name:"Usage options",exact:true});
      const confirm=ua.getByRole("dialog",{name:"Clear usage log?",exact:true});
      const period=ua.getByRole("button",{name:"30 days",exact:true});
      await period.click();
      const openClear=async()=>{
        await options.focus();await options.press("Enter");await sheet.waitFor();
        await sheet.getByRole("button",{name:"Clear usage log",exact:true}).click();
        await confirm.waitFor();
        assert.equal(await confirm.getByRole("button",{name:"Cancel",exact:true}).evaluate(el=>el===document.activeElement),true);
      };
      await options.focus();await options.press("Enter");await sheet.waitFor();
      await usagePage.keyboard.press("Escape");await sheet.waitFor({state:"hidden"});
      assert.equal(await options.evaluate(el=>el===document.activeElement),true);
      await usagePage.locator("#preview-connections").selectOption("usage-clear-failure");
      await openClear();
      await confirm.getByRole("button",{name:"Clear",exact:true}).click();
      await confirm.getByText("Couldn't clear the usage log. Try again.",{exact:true}).waitFor();
      assert.equal(await confirm.getByRole("button",{name:"Cancel",exact:true}).evaluate(el=>el===document.activeElement),true);
      await usagePage.keyboard.press("Escape");await confirm.waitFor({state:"hidden"});
      assert.equal(await options.evaluate(el=>el===document.activeElement),true);
      await usagePage.locator("#preview-connections").selectOption("working");
      await openClear();
      await confirm.getByRole("button",{name:"Clear",exact:true}).click();
      await confirm.waitFor({state:"hidden"});
      await ua.getByText("Usage log cleared.",{exact:true}).waitFor();
      assert.equal(await options.count(),0);
      assert.equal(await period.evaluate(el=>el===document.activeElement),true);
    } finally {await usagePage.close();}
    // GA-L2a / LK-21: safe entry and focus recovery after a failed deletion request.
    const deletionPage=await browser.newPage({viewport:{width:1280,height:1200},reducedMotion:"reduce"});
    try {
      await deletionPage.goto(url);
      await deletionPage.evaluate(()=>{
        const s=Ahaarly.seed();s.signed=true;s.settings.key=true;
        localStorage.setItem("ahaarly-figma-preview-v1",JSON.stringify(s));
      });
      await deletionPage.reload();
      const da=deletionPage.locator("#app");
      await da.getByRole("navigation",{name:"Main"}).getByRole("button",{name:"Profile",exact:true}).click();
      await da.getByRole("button",{name:"Settings",exact:true}).click();
      const opener=da.getByRole("button",{name:"Request account deletion",exact:true});
      const dialog=da.getByRole("dialog",{name:"Request account deletion?",exact:true});
      const cancel=dialog.getByRole("button",{name:"Cancel",exact:true});
      await deletionPage.locator("#preview-connections").selectOption("account-deletion-failure");
      await opener.focus();await opener.press("Enter");await dialog.waitFor();
      assert.equal(await cancel.evaluate(el=>el===document.activeElement),true);
      await deletionPage.keyboard.press("Escape");await dialog.waitFor({state:"hidden"});
      assert.equal(await opener.evaluate(el=>el===document.activeElement),true);
      await opener.press("Enter");
      await dialog.getByRole("button",{name:"Request deletion",exact:true}).click();
      await dialog.getByText("Couldn't submit the deletion request. Your account is still signed in. Try again.",{exact:true}).waitFor();
      assert.equal(await cancel.evaluate(el=>el===document.activeElement),true);
      await cancel.click();await dialog.waitFor({state:"hidden"});
      assert.equal(await opener.evaluate(el=>el===document.activeElement),true);
      await deletionPage.locator("#preview-connections").selectOption("working");
      await opener.focus();await opener.press("Enter");
      await dialog.getByRole("button",{name:"Request deletion",exact:true}).click();
      await dialog.waitFor({state:"hidden"});
      assert.equal(await opener.count(),0);
    } finally {await deletionPage.close();}
    // GA-06 / LK-21: non-destructive entry and return to the signed-in
    // account action on Cancel and Escape; confirmed sign-out leaves Profile.
    const signOutPage=await browser.newPage({viewport:{width:1280,height:1200},reducedMotion:"reduce"});
    try {
      await signOutPage.goto(url);
      await signOutPage.evaluate(()=>{
        const s=Ahaarly.seed();s.signed=true;s.settings.key=true;
        localStorage.setItem("ahaarly-figma-preview-v1",JSON.stringify(s));
      });
      await signOutPage.reload();
      const sa=signOutPage.locator("#app");
      await sa.getByRole("navigation",{name:"Main"}).getByRole("button",{name:"Profile",exact:true}).click();
      const opener=sa.getByRole("button",{name:"Sign out",exact:true});
      const dialog=sa.getByRole("dialog",{name:"Sign out of Ahaarly?",exact:true});
      const cancel=dialog.getByRole("button",{name:"Cancel",exact:true});
      const focused=async locator=>assert.equal(await locator.evaluate(el=>el===document.activeElement),true);
      await opener.focus();await opener.press("Enter");await dialog.waitFor();await focused(cancel);
      await cancel.press("Enter");await dialog.waitFor({state:"hidden"});await focused(opener);
      await opener.press("Enter");await dialog.waitFor();await focused(cancel);
      await signOutPage.keyboard.press("Escape");await dialog.waitFor({state:"hidden"});await focused(opener);
      await opener.press("Enter");await dialog.waitFor();
      await dialog.getByRole("button",{name:"Sign out",exact:true}).click();
      await sa.getByRole("button",{name:"Continue with Google",exact:true}).waitFor();
      assert.equal(await dialog.count(),0);
      assert.equal(await opener.count(),0);
    } finally {await signOutPage.close();}
    assert.deepEqual(failures,[]);
    await page.evaluate(()=>{localStorage.setItem("ahaarly-figma-preview-v1",JSON.stringify(Ahaarly.seed()));});
    await page.reload();
    await select("size","360");await select("text","normal");await select("theme","light");
    const google=app.getByRole("button",{name:"Continue with Google",exact:true});
    await google.waitFor();
    assert.equal(await app.locator(".thali-art").getAttribute("aria-hidden"),"true");
    const art=app.locator(".thali-art");
    const motion=art.locator(".thali-motion");
    assert.equal(await motion.count(),7);
    assert.ok((await motion.evaluateAll(nodes=>nodes.map(e=>getComputedStyle(e).animationName))).every(name=>name==="none"));
    await page.emulateMedia({reducedMotion:"no-preference"});
    assert.deepEqual(await motion.evaluateAll(nodes=>[...new Set(nodes.map(e=>getComputedStyle(e).animationName))]),["thali-breathe","thali-drift","thali-steam"]);
    assert.ok((await motion.evaluateAll(nodes=>nodes.map(e=>getComputedStyle(e).animationDuration))).every(duration=>duration==="8s"));
    await page.evaluate(()=>document.documentElement.setAttribute("data-preview-hidden",""));
    assert.ok((await motion.evaluateAll(nodes=>nodes.map(e=>getComputedStyle(e).animationPlayState))).every(state=>state==="paused"));
    await page.evaluate(()=>document.documentElement.removeAttribute("data-preview-hidden"));
    await page.emulateMedia({reducedMotion:"reduce"});
    const signFrame=await device.boundingBox(),googleBox=await google.boundingBox();
    assert.ok(googleBox.y+googleBox.height<=signFrame.y+signFrame.height);
    await screenshot("sign-in-approved-360-light");
    await select("size","600");await select("theme","dark");await select("text","large");
    const largeFrame=await device.boundingBox(),largeButton=await google.boundingBox();
    assert.ok(largeButton.y>largeFrame.y+largeFrame.height*0.65,"Large-text sign-in action stays in thumb zone");
    await screenshot("sign-in-approved-600-dark-large");
    await select("size","360");await select("text","normal");
    // ON-04 (spec 39): a first sign-in opens setup step 1, the Terms reader, before any account exists.
    const reader=app.getByRole("region",{name:"Terms of Service, scroll to the end"});
    async function chooseGoogle(){
      await google.click();
      await app.getByRole("dialog",{name:"Choose an account"}).getByRole("button").first().click();
      await reader.waitFor();
    }
    async function readToEnd(){
      await reader.evaluate(el=>{el.scrollTop=el.scrollHeight;el.dispatchEvent(new Event("scroll"));});
      await reader.getByText("End of the Terms",{exact:true}).waitFor();
    }
    await chooseGoogle();
    const agree=app.getByRole("button",{name:"Agree and continue",exact:true});
    const check=app.getByRole("checkbox");
    assert.equal(await agree.isDisabled(),true);
    assert.equal(await check.isDisabled(),true,"the box waits until the Terms are read");
    await screenshot("terms-unchecked-360-dark");
    await readToEnd();
    await check.check();
    await app.getByRole("button",{name:"Privacy Policy",exact:true}).click();
    await app.getByRole("dialog",{name:"Privacy policy",exact:true}).getByRole("button",{name:"Close",exact:true}).last().click();
    assert.equal(await check.isChecked(),true);
    await select("connections","terms-acceptance-failure");
    await agree.click();
    await app.getByText(/Couldn't record agreement/).waitFor();
    assert.equal(await check.isChecked(),true);
    assert.equal(await page.evaluate(()=>JSON.parse(localStorage.getItem("ahaarly-figma-preview-v1")).signed),false);
    await screenshot("terms-retry-360-dark");
    await app.getByRole("button",{name:"Not now",exact:true}).click();
    await app.getByRole("dialog",{name:"Leave setup?",exact:true}).getByRole("button",{name:"Leave",exact:true}).click();
    await google.waitFor();
    await select("connections","terms-token-expired");
    await chooseGoogle();
    assert.equal(await check.isChecked(),false);
    await readToEnd();
    await check.check();await agree.click();
    await app.getByRole("heading",{name:"Welcome to Ahaarly",exact:true}).or(app.getByText("Welcome to Ahaarly",{exact:true})).first().waitFor();
    assert.equal(await page.evaluate(()=>JSON.parse(localStorage.getItem("ahaarly-figma-preview-v1")).previewTermsVersion),"2026-12-13");
    // The rest of setup has its own checks (onboarding tests); finish it here to reach the main screens.
    await page.evaluate(()=>{
      const s=JSON.parse(localStorage.getItem("ahaarly-figma-preview-v1"));
      s.onboarding={...(s.onboarding||{}),finished:true};
      localStorage.setItem("ahaarly-figma-preview-v1",JSON.stringify(s));
    });
    await page.reload();
    await app.getByRole("navigation",{name:"Main"}).waitFor();
    await select("connections","terms-updated");
    await app.getByRole("dialog",{name:"We have updated our Terms",exact:true}).waitFor();
    await page.reload();
    const updated=app.getByRole("dialog",{name:"We have updated our Terms",exact:true});
    await updated.waitFor();
    await updated.getByRole("checkbox").check();
    await updated.getByRole("button",{name:"Agree and continue",exact:true}).click();
    await app.getByRole("navigation",{name:"Main"}).waitFor();
    await openSettings();
    const health=app.getByRole("button",{name:"Health Connect",exact:true});
    await health.click();
    await page.keyboard.press("Escape");
    await health.waitFor();
    assert.equal(await health.evaluate(e=>e===document.activeElement),true);
    await app.getByRole("button",{name:/Credits/}).first().click();
    await app.getByRole("button",{name:/Redeem voucher/}).first().click();
    await app.getByLabel("Voucher code",{exact:true}).fill("AHRL-UNSAVED-0001");
    await page.keyboard.press("Escape");
    const discard=app.getByRole("dialog",{name:"Discard changes?",exact:true});
    await discard.getByRole("button",{name:"Keep editing",exact:true}).click();
    assert.equal(await app.getByLabel("Voucher code",{exact:true}).inputValue(),"AHRL-UNSAVED-0001");
    await app.getByRole("button",{name:"Back",exact:true}).click();
    await screenshot("navigation-discard-360-dark");
    await discard.getByRole("button",{name:"Discard",exact:true}).click();
    await app.getByRole("button",{name:"Back",exact:true}).click();
    await health.waitFor();
    assert.deepEqual(failures,[]);
    // PR-17 / ST-20: glass size now saves with the Profile draft, not a Settings dialog.
    await app.getByRole("heading",{name:"Settings",exact:true}).first().waitFor();
    await app.getByRole("button",{name:"Back",exact:true}).click();
    await app.getByRole("button",{name:/Daily targets/}).click();
    const glass=app.getByLabel("Glass size",{exact:true});
    const originalGlass=await page.evaluate(()=>JSON.parse(localStorage.getItem("ahaarly-figma-preview-v1")).settings.quickGlassMl);
    await glass.fill("0");
    assert.equal(await saveProfile.isDisabled(),true);
    await glass.fill("330,5");
    await select("connections","profile-save-failure");
    await saveProfile.click();
    await app.getByText(/Your edits are unchanged/).waitFor();
    assert.equal(await glass.inputValue(),"330,5");
    assert.equal(await page.evaluate(()=>JSON.parse(localStorage.getItem("ahaarly-figma-preview-v1")).settings.quickGlassMl),originalGlass);
    await screenshot("profile-glass-failure-360-dark");
    await select("connections","working");
    await saveProfile.click();
    await page.waitForFunction(()=>JSON.parse(localStorage.getItem("ahaarly-figma-preview-v1")).settings.quickGlassMl===330.5);
    await app.getByRole("button",{name:/Daily targets/}).click();
    assert.equal(await glass.inputValue(),"330.5");
    await app.getByRole("button",{name:"Back",exact:true}).click();
    await app.getByRole("button",{name:"Settings",exact:true}).click();
    await app.getByLabel("Keep photos",{exact:true}).selectOption("90 days");
    await page.waitForFunction(()=>JSON.parse(localStorage.getItem("ahaarly-figma-preview-v1")).settings.retention==="90 days");
    const packaged=app.getByRole("switch",{name:"Save packaged foods to My Foods",exact:true});
    await packaged.click();
    await page.waitForFunction(()=>JSON.parse(localStorage.getItem("ahaarly-figma-preview-v1")).settings.savePackagedFoods===false);
    assert.equal(await packaged.getAttribute("aria-checked"),"false");
    await screenshot("settings-preferences-360-dark");
    assert.deepEqual(failures,[]);
    console.log("LK-25 browser review: frame sizes, single 16px gutter, grouping, light/dark outlines, large text and retained input passed.");
  }finally{await browser.close();}
}
run().catch(e=>{console.error(e);process.exitCode=1;}).finally(()=>{
  server.kill();
  // LK-33..52: the cross-screen consistency audit runs in the same CI job, even after a failure above.
  const audit=require("node:child_process").spawnSync(process.execPath,[path.join(__dirname,"consistency-audit-browser.cjs")],{stdio:"inherit"});
  if(audit.status!==0)process.exitCode=1;
});
