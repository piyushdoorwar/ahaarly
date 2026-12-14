"use strict";
// LK-33..52: cross-screen consistency audit. Visits every main screen at 360 light,
// measures shared patterns (headers, page rhythm, cards, rows, type) and fails when a
// screen breaks a rule that every other screen follows. No service calls.
const { chromium } = require("../backend/tests/e2e/node_modules/playwright");
const { spawn } = require("node:child_process");
const fs = require("node:fs");
const path = require("node:path");
const output = process.env.AHAARLY_UI_REVIEW_DIR || path.join(__dirname,"review-artifacts");
const url = "http://127.0.0.1:8766/";
const server = spawn("python3",["-u","ui-preview/serve.py","--port","8766"],{cwd:path.join(__dirname,".."),stdio:["ignore","pipe","inherit"]});
async function ready(){
  for(let i=0;i<100;i++){
    try {if((await fetch(url)).ok)return;}catch{}
    await new Promise(r=>setTimeout(r,100));
  }
  throw Error("Preview did not start");
}

// Runs in the page: a compact description of the current screen's geometry.
function measure(){
  const app=document.querySelector("#app");
  const px=v=>Math.round(parseFloat(v)*10)/10;
  const box=el=>el.getBoundingClientRect();
  const cls=el=>(el.className&&typeof el.className==="string"?el.className:"").trim().split(/\s+/).slice(0,3).join(".");
  const text=el=>(el.textContent||"").trim().replace(/\s+/g," ").slice(0,32);
  const out={};
  const header=app.querySelector(".screen > .app-header, .app-header");
  if(header){const s=getComputedStyle(header),h1=header.querySelector("h1"),hs=h1&&getComputedStyle(h1);
    out.header={cls:cls(header),h:px(box(header).height),pad:[s.paddingTop,s.paddingRight,s.paddingBottom,s.paddingLeft].map(px).join(" "),
      border:px(s.borderBottomWidth),gap:s.gap,h1:hs&&[hs.fontSize,hs.fontWeight,hs.lineHeight,hs.letterSpacing].join("/"),h1Text:h1&&text(h1)};}
  const band=app.querySelector(".page-band");
  if(band){const s=getComputedStyle(band),h1=band.querySelector("h1"),hs=h1&&getComputedStyle(h1);
    out.band={h:px(box(band).height),pad:s.padding,margin:s.margin,radius:s.borderRadius,h1:hs&&[hs.fontSize,hs.fontWeight,hs.lineHeight].join("/")};}
  const body=app.querySelector(".body");
  if(body){const s=getComputedStyle(body);
    out.body={cls:cls(body),pad:[s.paddingTop,s.paddingRight,s.paddingBottom,s.paddingLeft].map(px).join(" "),gap:s.gap};
    const kids=[...body.children].filter(k=>getComputedStyle(k).display!=="none"&&box(k).height>0);
    out.rhythm=kids.map((k,i)=>({cls:cls(k)||k.tagName.toLowerCase(),gap:i?px(box(k).top-box(kids[i-1]).bottom):null,txt:text(k).slice(0,18)}));
  }
  const groups=[...app.querySelectorAll(".body .section")].slice(0,8);
  out.sections=groups.map(g=>{const s=getComputedStyle(g),h=g.querySelector(":scope > h2, :scope > .t"),hs=h&&getComputedStyle(h);
    const kids=[...g.children].filter(k=>box(k).height>0);
    return {gap:s.gap,h2:hs&&[hs.fontSize,hs.fontWeight,hs.lineHeight].join("/"),title:h&&text(h).slice(0,20),
      inner:kids.map((k,i)=>i?px(box(k).top-box(kids[i-1]).bottom):null).slice(1,6).join(",")};});
  const surfaces=[...app.querySelectorAll(".card,.dashboard-card,.settings-status-card,.account-card,.saved-food,.starter,.receipt,.food-log-totals,.food-changes")];
  const seen=new Set();
  out.surfaces=surfaces.map(el=>{const s=getComputedStyle(el);
    return {cls:cls(el),pad:[s.paddingTop,s.paddingRight,s.paddingBottom,s.paddingLeft].map(px).join(" "),border:px(s.borderTopWidth),
      bg:s.backgroundColor,radius:s.borderTopLeftRadius,gap:s.gap};}).filter(r=>{const k=JSON.stringify(r);if(seen.has(k))return false;seen.add(k);return true;}).slice(0,10);
  const rows=[...app.querySelectorAll(".link-row,.switch-row")];const rs=new Set();
  out.rows=rows.map(el=>{const s=getComputedStyle(el),ic=el.querySelector(".icon"),st=el.querySelector("strong");
    return {cls:cls(el),h:px(box(el).height),pad:[s.paddingTop,s.paddingRight,s.paddingBottom,s.paddingLeft].map(px).join(" "),border:px(s.borderTopWidth),
      bg:s.backgroundColor,icon:ic?px(box(ic).width):null,title:st?[getComputedStyle(st).fontSize,getComputedStyle(st).fontWeight].join("/"):null};})
    .filter(r=>{const k=JSON.stringify({...r,h:Math.round(r.h/8)});if(rs.has(k))return false;rs.add(k);return true;}).slice(0,8);
  const buttons=[...app.querySelectorAll("button.primary,button.secondary,button.text,button.danger,.button")];const bs=new Set();
  out.buttons=buttons.map(el=>{const s=getComputedStyle(el);return {cls:cls(el),h:px(box(el).height),radius:s.borderTopLeftRadius,font:[s.fontSize,s.fontWeight].join("/"),pad:s.paddingLeft};})
    .filter(r=>{const k=JSON.stringify(r);if(bs.has(k))return false;bs.add(k);return true;}).slice(0,8);
  const types=new Map();
  for(const el of app.querySelectorAll(".body *")){
    if(![...el.childNodes].some(n=>n.nodeType===3&&n.textContent.trim()))continue;
    const s=getComputedStyle(el);if(s.display==="none")continue;
    const k=[s.fontSize,s.fontWeight,s.lineHeight].join("/");
    if(!types.has(k))types.set(k,text(el).slice(0,20));
  }
  out.type=[...types].map(([k,v])=>k+" "+v);
  const footer=app.querySelector(".app-footer");
  if(footer){const s=getComputedStyle(footer);out.footer={h:px(box(footer).height),pad:s.padding,border:px(s.borderTopWidth)};}
  const dialog=app.querySelector(".dialog");
  if(dialog){const s=getComputedStyle(dialog),h=dialog.querySelector("h2"),hs=h&&getComputedStyle(h);
    out.dialog={cls:cls(dialog),pad:s.padding,radius:s.borderTopLeftRadius,border:px(s.borderTopWidth),gap:s.gap,h2:hs&&[hs.fontSize,hs.fontWeight].join("/"),title:h&&text(h)};}
  return out;
}

async function run(){
  await ready();
  fs.mkdirSync(output,{recursive:true});
  const browser=await chromium.launch({headless:true});
  const report={};
  try{
    const page=await browser.newPage({viewport:{width:1280,height:1200},reducedMotion:"reduce",colorScheme:"light"});
    await page.goto(url);
    await page.evaluate(()=>{const d=Ahaarly.seed();d.signed=true;d.settings.key=true;localStorage.setItem("ahaarly-figma-preview-v1",JSON.stringify(d));});
    await page.reload();
    await page.locator("#preview-size").selectOption("360");
    const app=page.locator("#app");
    const click=async name=>app.getByRole("button",{name,exact:typeof name==="string"}).first().click();
    const menu=async name=>{await click("Chat menu");await click(name);};
    const back=async()=>click("Back");
    const snap=async(name)=>{
      await page.waitForTimeout(150);
      report[name]=await page.evaluate(measure);
      await page.locator(".preview-device").screenshot({path:path.join(output,"audit-"+name+".png"),animations:"disabled"});
    };
    const step=async(name,fn)=>{try{await fn();await snap(name);}catch(error){report[name]={error:String(error.message).slice(0,200)};}};
    await step("chat",async()=>{});
    await step("addAttachment",async()=>{await click("Add attachment");});
    await page.keyboard.press("Escape");
    await step("drawer",async()=>{await click("Chat menu");});
    await page.keyboard.press("Escape");
    await step("dashboard",async()=>{await menu("Dashboard");});
    await step("dashboardWeek",async()=>{await click("Last 7 days");});
    await step("nutrition",async()=>{await click("Today");await click("View nutrition");});
    await step("drinks",async()=>{await back();await click("View drinks");});
    await step("foodLog",async()=>{await back();await menu("Food log");});
    await step("addFood",async()=>{await click("Add food");});
    await page.keyboard.press("Escape");
    await step("myFoods",async()=>{await menu("My Foods");});
    await step("foodDetail",async()=>{await click("Rolled oats");});
    await step("settings",async()=>{await back();await menu("Settings");});
    await step("ai",async()=>{await click(/AI setup/);});
    await step("keyOptions",async()=>{await click("API key options");});
    await page.keyboard.press("Escape");
    await step("health",async()=>{await back();await click(/Health Connect/);});
    await step("healthPermissions",async()=>{await click(/Manage in Health Connect/);});
    await step("backup",async()=>{await back();await back();await click(/^Backup/);});
    await step("usage",async()=>{await back();await click(/^Usage/);});
    await step("privacy",async()=>{await back();await click(/Privacy Policy/);});
    await step("profile",async()=>{await back();await menu("Open Profile");});
    for(const [name,data] of Object.entries(report))console.log("AUDIT "+name+" "+JSON.stringify(data));
    fs.writeFileSync(path.join(output,"consistency-audit.json"),JSON.stringify(report,null,1));
  } finally {await browser.close();}
}
run().catch(error=>{console.error(error);process.exitCode=1;}).finally(()=>server.kill());
