"use strict";
const test=require("node:test"),assert=require("node:assert/strict"),V=require("./views.js");
const nodes=n=>n?[n,...(n.children||[]).flat(Infinity).flatMap(nodes)]:[];
const voucher={id:"waiting-1",credits:100,validityDays:60,redeemBy:"2027-03-19T18:29:59Z",codeLast4:"7KQ2"};

test("HA-48 Credits lists a waiting voucher below the balance with its own Redeem",()=>{
 const state=V.seed();
 const page=nodes(V.page(state,{page:"credits",mode:"credits-voucher"}));
 const section=page.find(n=>n.type==="section"&&n.title==="Waiting for you");
 assert.ok(section);
 const inside=nodes(section);
 assert.ok(inside.some(n=>n.text==="100 credits"));
 assert.ok(inside.some(n=>n.text==="Lasts 60 days after you redeem it. Redeem by 19 Mar 2027."));
 const redeem=inside.find(n=>n.type==="button"&&n.label==="Redeem");
 assert.equal(redeem.action[0],"redeemWaiting");
 assert.equal(redeem.action[1].id,"waiting-1");
 // UC-34: the section follows the balance card; only a different code needs another button.
 const order=page.map(n=>n.type==="section"&&n.title==="Waiting for you"?"waiting":n.label==="Redeem voucher"?"redeem":n.label==="Have a code?"?"code":n.text==="Available balance"?"balance":null).filter(Boolean);
 assert.deepEqual(order,["balance","waiting","code"]);
 // Nothing waits: no section.
 assert.equal(nodes(V.page(state,{page:"credits"})).find(n=>n.title==="Waiting for you"),undefined);
});

test("HA-48 NV-12 the credits ring and the Settings row say a voucher is waiting",()=>{
 const ring=V.creditsRing(V.creditsFixture("credits-voucher"));
 assert.equal(ring.waiting,true);
 assert.equal(ring.label,"Credits: 62% left, voucher waiting. Open Credits");
 const plain=V.creditsRing(V.creditsFixture("working"));
 assert.equal(plain.waiting,false);
 assert.equal(plain.label,"Credits: 62% left. Open Credits");
 const settings=nodes(V.page(V.seed(),{page:"settings",mode:"credits-voucher"}));
 assert.ok(settings.some(n=>n.label==="Credits"&&n.detail==="1 voucher waiting"));
});

test("HA-48 HA-70b the subpage for a waiting voucher has no code field and keeps the Terms gate",()=>{
 const state=V.seed();
 const accepted=nodes(V.page(state,{page:"redeemVoucher",data:{termsAccepted:true,voucher}}));
 assert.equal(accepted.find(n=>n.type==="field"&&n.key==="voucherCode"),undefined);
 assert.ok(accepted.some(n=>n.text==="100 credits"));
 assert.deepEqual(accepted.find(n=>n.type==="button"&&n.label==="Redeem").action,["redeemVoucher"]);

 const gated=nodes(V.page(state,{page:"redeemVoucher",data:{termsAccepted:false,voucher,voucherTermsChecked:false}}));
 assert.ok(gated.find(n=>n.type==="voucherTermsConsent"));
 assert.equal(gated.find(n=>n.type==="button"&&n.label==="Redeem").action,null);
});

test("HA-48 LK-80 a redeemed waiting voucher shows the receipt, Done and one celebration",()=>{
 const page=nodes(V.page(V.seed(),{page:"redeemVoucher",data:{termsAccepted:true,voucher,voucherSuccess:"Voucher redeemed. 100 credits added."}}));
 assert.ok(page.some(n=>n.type==="status"&&n.text==="Voucher redeemed. 100 credits added."));
 assert.ok(page.some(n=>n.type==="celebration"&&n.moment==="first_voucher_redemption"));
 assert.deepEqual(page.find(n=>n.type==="button"&&n.label==="Done").action,["back"]);
 const busy=nodes(V.page(V.seed(),{page:"redeemVoucher",data:{termsAccepted:true,voucher,voucherBusy:true}}));
 assert.equal(busy.find(n=>n.type==="button"&&n.label==="Redeeming…").action,null);
});

test("HA-48 ON-08 setup's Redeem voucher dialog shows the waiting voucher without a code field",()=>{
 const dialog=nodes(V.overlay(V.seed(),{modal:{id:"redeemOnb",data:{voucher},draft:{}}}));
 assert.equal(dialog.find(n=>n.type==="field"),undefined);
 assert.ok(dialog.some(n=>n.text==="100 credits"));
 assert.deepEqual(dialog.find(n=>n.type==="button"&&n.label==="Redeem").action,["onbRedeem"]);
});

test("HA-48 Redeem voucher outside Credits opens the waiting voucher without redeeming it", () => {
  const app = require("node:fs").readFileSync(require("node:path").join(__dirname, "app.js"), "utf8");
  const block = app.slice(app.indexOf('case "billingRedeem"'), app.indexOf('case "voucherCode"'));
  assert.match(block, /go\("redeemVoucher"/);
  assert.doesNotMatch(block, /dispatch\(/);
});
