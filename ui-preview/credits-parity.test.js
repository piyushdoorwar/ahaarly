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
 // UC-22 item 8: the Terms and HA-80 carry the no-cash-value line, not this screen.
 assert.ok(!page.some(node=>typeof node.text==="string"&&node.text.includes("no cash value")));
 assert.ok(page.some(node=>typeof node.text==="string"&&node.text.includes("Resets at 12:00 AM IST")));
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

test("UC-01 UC-07 Credits refreshes from a header icon and the balance card holds no Refresh button",()=>{
 const state=V.seed();
 const screen=V.page(state,{page:"credits"});
 const page=nodes(screen);
 const refresh=(screen.actions||[]).find(node=>node&&node.type==="icon"&&node.label==="Refresh credits");
 assert.ok(refresh);
 assert.deepEqual(refresh.action,["refreshCredits"]);
 assert.equal(page.find(node=>node.type==="button"&&/^Refresh/.test(node.label||"")),undefined);
 const busy=(V.page(state,{page:"credits",busy:{operation:"credits"}}).actions||[]).find(node=>node&&node.label==="Refresh credits");
 assert.equal(busy,undefined);
});

test("HA-70c Credits refresh spins the header icon in place and Today's use has no Remaining line",()=>{
 const state=V.seed();
 const idle=V.page(state,{page:"credits"});
 const busy=V.page(state,{page:"credits",busy:{operation:"credits"}});
 const spin=(busy.actions||[]).find(node=>node&&node.label==="Refreshing credits");
 assert.ok(spin);
 assert.equal(spin.action,null);
 assert.equal(spin.tone,"refresh-running");
 const texts=screen=>nodes(screen).map(node=>node.text).filter(Boolean);
 assert.deepEqual(texts(busy),texts(idle));
 assert.ok(!texts(busy).some(text=>/Refreshing credits|Remaining/i.test(text)));
 assert.ok(texts(idle).includes("Used today"));
 assert.ok(texts(idle).some(text=>/^Resets at /.test(text)));
});

test("HA-71 ST-17 chat needs usable credits, never a key: unknown balance tries, under 1 credit shows the sheet",()=>{
 assert.equal(V.hasUsableCredits({mode:"working"}),true);
 assert.equal(V.hasUsableCredits({mode:"credits-unknown"}),true);
 assert.equal(V.hasUsableCredits({mode:"credits-none"}),false);
 assert.equal(V.hasUsableCredits({creditsSummary:{balanceMicro:999999,lots:[]}}),false);
 assert.equal(V.hasUsableCredits({creditsSummary:{balanceMicro:1000000,lots:[]}}),true);
 const s=V.seed();s.signed=true;
 const view=nodes(V.page(s,{page:"day",data:{},fields:{},photos:[],composer:"",mode:"working"}));
 assert.ok(view.some(n=>n.type==="button"&&n.variant==="starter"),"starters show without any key");
 assert.ok(!view.some(n=>n.label==="Redeem voucher"),"no Redeem link while credits are available");
 const none=nodes(V.page(s,{page:"day",data:{},fields:{},photos:[],composer:"",mode:"credits-none"}));
 assert.ok(none.some(n=>n.label==="Redeem voucher"));
 const sheet=nodes(V.overlay(s,{modal:{id:"noCredits"},mode:"working"}));
 assert.ok(sheet.some(n=>n.text&&n.text.includes("Your message and photos are saved")));
 assert.ok(!JSON.stringify(V.page(s,{page:"day",data:{},fields:{},photos:[],composer:"",mode:"credits-none"})).includes("Anthropic API key"));
});
