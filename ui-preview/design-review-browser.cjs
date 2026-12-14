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
    assert.deepEqual(failures,[]);
    console.log("LK-25 browser review: frame sizes, gutter comparison, grouping, light/dark outlines, large text and retained input passed.");
  }finally{await browser.close();}
}
run().catch(e=>{console.error(e);process.exitCode=1;}).finally(()=>server.kill());
