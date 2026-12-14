import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
const overlay = await readFile(new URL("../../../ui-preview/web-design-draft.css",import.meta.url),"utf8");
export async function draftComparison(context,baseURL,surface) {
  const base=new URL(baseURL);
  assert(["127.0.0.1","localhost"].includes(base.hostname),"Draft review is loopback-only");
  const cssPath=surface==="admin"?"/assets/catalog-admin.css":"/styles.css";
  await context.route(url=>url.origin===base.origin&&url.pathname===cssPath,async route=>{
    const response=await route.fetch();
    assert.equal(response.status(),200);
    const headers={...response.headers(),"content-type":"text/css; charset=utf-8"};
    delete headers["content-length"];delete headers["content-encoding"];
    await route.fulfill({response,headers,body:(await response.text())+"\n"+overlay});
  });
  // The init script runs before the parser creates <html> in some Chromium versions.
  await context.addInitScript(value=>{
    const apply=()=>{if(document.documentElement)document.documentElement.dataset.reviewSurface=value;};
    apply();document.addEventListener("DOMContentLoaded",apply,{once:true});
  },surface);
}
export async function fieldContrast(page,selector) {
  const values=await page.locator(selector).first().evaluate(el=>{
    const s=getComputedStyle(el),root=getComputedStyle(document.documentElement);
    return {border:s.borderTopColor,bg:root.getPropertyValue("--bg"),surface:root.getPropertyValue("--surface")};
  });
  function luminance(raw) {
    let v=raw.trim();
    if(/^#[0-9a-f]{3}$/i.test(v))v="#"+v.slice(1).split("").map(x=>x+x).join("");
    const parts=v.startsWith("#")?v.slice(1).match(/.{2}/g).map(n=>parseInt(n,16)):v.match(/\d+(?:\.\d+)?/g).slice(0,3).map(Number);
    const ch=parts.map(n=>n/255).map(n=>n<=.04045?n/12.92:((n+.055)/1.055)**2.4);
    return ch[0]*.2126+ch[1]*.7152+ch[2]*.0722;
  }
  for(const background of [values.bg,values.surface]) {
    const vals=[luminance(values.border),luminance(background)].sort((a,b)=>b-a);
    assert((vals[0]+.05)/(vals[1]+.05)>=3,`Draft field must meet 3:1 resting contrast: border ${values.border}, background ${background}, ratio ${(vals[0]+.05)/(vals[1]+.05)}`);
  }
}
