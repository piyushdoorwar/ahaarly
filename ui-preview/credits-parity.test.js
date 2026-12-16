"use strict";
const test=require("node:test"),assert=require("node:assert/strict"),V=require("./views.js");
const nodes=n=>n?[n,...(n.children||[]).flatMap(nodes)]:[];

test("HA-15 HA-70 Settings replaces AI setup with Credits and shows the prominent Redeem voucher button",()=>{
 const state=V.seed();
 const settings=nodes(V.page(state,{page:"settings"}));
 const credits=settings.find(node=>node.label==="Credits");
 assert.deepEqual(credits.action,["go","credits",undefined]);
 assert.equal(settings.find(node=>node.label==="AI setup"),undefined);

 const page=nodes(V.page(state,{page:"credits"}));
 const redeem=page.find(node=>node.type==="button"&&node.label==="Redeem voucher");
 assert.ok(redeem);
 assert.equal(redeem.variant,"primary");
 for(const label of ["Available balance","125 credits","Today's use","Approximate cost per action",
   "Credit lots","Expires 15 Jan 2027","125.00 credits","Usage"]) {
   assert.ok(page.some(node=>node.text===label||node.label===label||node.title===label),`missing ${label}`);
 }
 assert.ok(page.some(node=>typeof node.text==="string"&&node.text.includes("no cash value")));
 assert.ok(page.some(node=>typeof node.text==="string"&&node.text.includes("resets at 12:00 AM IST")));
});

test("HA-41 HA-70a/b voucher page gates redemption on updated Terms acceptance",()=>{
 const state=V.seed();
 const page=nodes(V.page(state,{page:"redeemVoucher",data:{
   termsAccepted:false,currentTermsVersion:"2026-12-16",voucherTermsChecked:false
 },fields:{voucherCode:"AHRL-1234-5678-9ABC"}}));
 const field=page.find(node=>node.type==="field"&&node.key==="voucherCode");
 const consent=page.find(node=>node.type==="voucherTermsConsent");
 const submit=page.find(node=>node.type==="button"&&node.label==="Redeem");
 assert.ok(field);
 assert.equal(consent.checked,false);
 assert.equal(submit.action,null);
 assert.ok(page.some(node=>node.label==="Read the updated Terms of Service"));
});

test("HA-41 accepted Terms allow redemption and generic failures remain non-specific",()=>{
 const state=V.seed();
 const page=nodes(V.page(state,{page:"redeemVoucher",data:{
   termsAccepted:true,voucherError:"This code can't be used"
 },fields:{voucherCode:"AHRL-1234-5678-9ABC"}}));
 const submit=page.find(node=>node.type==="button"&&node.label==="Redeem");
 assert.deepEqual(submit.action,["redeemVoucher"]);
 assert.ok(page.some(node=>node.text==="This code can't be used"));
 assert.ok(!page.some(node=>typeof node.text==="string"&&/expired|already redeemed|used up/i.test(node.text)));
});
