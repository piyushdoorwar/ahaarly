"use strict";
// Spec 43 BL-09..BL-25: Google Play Billing in the UI preview, checked from its view descriptions.
const test=require("node:test"),assert=require("node:assert/strict"),fs=require("node:fs"),path=require("node:path");
const V=require("./views.js"),B=require("./billing.js"),O=require("./onboarding.js");
const nodes=n=>n?[n,...(n.children||[]).flatMap(nodes)]:[];
const all=view=>[...nodes(view),...(view.footer||[]).flatMap(nodes)];
const texts=view=>all(view).map(n=>n.text).filter(Boolean);
const credits=(mode,extra={})=>all(V.page(V.seed(),{page:"credits",mode,...extra}));
const buyPage=(mode,data={},extra={})=>V.page(V.seed(),{page:"buyCredits",mode,data:{phase:"ready",offers:B.PLAY_OFFERS,...data},...extra});
const setup=(mode,extra={})=>all(V.page(V.seed(),{page:"onboarding",mode,data:{},onboarding:{...O.start(),step:5,credits:{state:"loaded"}},...extra}));
const sheet=(mode,extra={})=>nodes(V.overlay(V.seed(),{modal:{id:"noCredits",data:{},draft:{}},mode,...extra}));
const buy=list=>list.find(n=>n.type==="button"&&n.label==="Buy credits");
const OFFERING=["billing-working","billing-pending","billing-play-unavailable","billing-offline-after-payment","billing-other-account","billing-owed","billing-terms"];

test("BL-25 the Connections control lists the eight billing fixtures with the spec's names, and a Build control",()=>{
 const html=fs.readFileSync(path.join(__dirname,"index.html"),"utf8");
 const names=["Billing: working","Billing: pending payment","Billing: Google Play unavailable","Billing: not offered",
   "Billing: Ahaarly offline after payment","Billing: other account","Billing: owed after refund","Billing: Terms not accepted"];
 assert.deepEqual(Object.values(B.FIXTURES).map(f=>f.label),names);
 for(const [value,f] of Object.entries(B.FIXTURES))assert.ok(html.includes(`<option value="${value}">${f.label}</option>`),value);
 assert.match(html,/<select id="preview-build" aria-label="Build">\s*<option value="play">Play<\/option>\s*<option value="site">Site<\/option>/);
 assert.ok(html.indexOf('src="billing.js"')<html.indexOf('src="views.js"'));
});

test("BL-11 Credits shows Buy credits directly below the balance card as the primary button while packs are offered",()=>{
 for(const mode of OFFERING){
  const page=credits(mode);
  const button=buy(page);
  assert.ok(button,mode);
  assert.equal(button.variant,"primary",mode);
  assert.deepEqual(button.action,["go","buyCredits",undefined]);
  assert.equal(page.find(n=>n.type==="button"&&n.label==="Redeem voucher").variant,"secondary",mode);
  const order=page.map(n=>n.text==="Available balance"?"balance":n===button?"buy":n.label==="Redeem voucher"?"redeem":null).filter(Boolean);
  assert.deepEqual(order,["balance","buy","redeem"],mode);
 }
 // Without packs Redeem voucher stays the primary button, as today.
 for(const mode of ["working","billing-not-offered"]){
  const page=credits(mode);
  assert.equal(buy(page),undefined,mode);
  assert.equal(page.find(n=>n.type==="button"&&n.label==="Redeem voucher").variant,"primary",mode);
 }
});

test("BL-11 the 402 sheet and the setup Credits step add Buy credits only while packs are offered",()=>{
 const s=sheet("billing-working");
 assert.deepEqual(buy(s).action,["noCreditsBuy"]);
 assert.ok(s.some(n=>n.label==="Redeem voucher"));
 assert.equal(buy(sheet("billing-not-offered")),undefined);
 assert.equal(buy(sheet("working")),undefined);
 // HA-71: the text names Buy credits only while it shows.
 const text=n=>n.filter(x=>typeof x.text==="string").map(x=>x.text);
 assert.ok(text(s).includes("Your message and photos are saved. Buy credits or redeem a voucher, then retry the message."));
 assert.ok(text(sheet("billing-not-offered")).includes("Your message and photos are saved. Redeem a voucher in Credits, then retry the message."));
 assert.ok(!text(s).includes("Your message and photos are saved. Redeem a voucher in Credits, then retry the message."));
 const step=setup("billing-working");
 assert.deepEqual(buy(step).action,["go","buyCredits",{fromOnboarding:true}]);
 assert.deepEqual(step.filter(n=>n.type==="button").map(n=>n.label),["Redeem voucher","Buy credits","Skip"]);
 assert.equal(buy(setup("billing-not-offered")),undefined);
 // ON-08: a grant from the step ticks it like a redeem, with its own line.
 assert.equal(O.creditsView({credits:{state:"loaded",redeemed:true,purchased:true}}).text,"Credits added.");
 // A voucher after a purchase: the later one decides.
 assert.equal(O.creditsView({credits:{state:"loaded",redeemed:true,purchased:false}}).text,"Voucher redeemed. Credits added.");
});

test("BL-01 BL-25 the site build shows no purchase option anywhere, and keeps the debt line",()=>{
 for(const mode of [...OFFERING,"billing-not-offered"]){
  const site={build:"site"};
  assert.equal(buy(credits(mode,site)),undefined,mode);
  assert.equal(buy(sheet(mode,site)),undefined,mode);
  assert.equal(buy(setup(mode,site)),undefined,mode);
  assert.equal(V.canBuy({mode,...site}),false,mode);
 }
 assert.ok(texts(V.page(V.seed(),{page:"credits",mode:"billing-owed",build:"site"})).includes("150 credits owed. New credits repay this first."));
 // On the Buy credits page itself the site build reads as not offered.
 assert.ok(texts(buyPage("billing-working",{},{build:"site"})).includes(B.COPY.notOffered));
});

test("BL-12 Buy credits: the muted line, one row per pack with Play's price, the TalkBack label and How credits work",()=>{
 const view=buyPage("billing-working");
 assert.equal(view.title,"Buy credits");
 const list=all(view);
 const first=view.children[0];
 assert.equal(first.text,"Paid through Google Play. Credits have no cash value and can't be refunded except as Google Play or the law requires.");
 assert.equal(first.tone,"muted");
 // Top to bottom: the line, the rows, then How credits work.
 const order=view.children.map(n=>n===first?"line":n.className==="col pack-rows"?"rows":n.label==="How credits work"?"how":null).filter(Boolean);
 assert.deepEqual(order,["line","rows","how"]);
 const rows=list.filter(n=>n.type==="packRow");
 assert.deepEqual(rows.map(r=>[r.title,r.validity,r.price]),[
   ["30 credits","Use within 30 days","\u20b9100.00"],["200 credits","Use within 60 days","\u20b9500.00"],["500 credits","Use within 90 days","\u20b91,000.00"]]);
 assert.equal(rows[1].label,"200 credits, use within 60 days, \u20b9500.00. Buy.");
 assert.deepEqual(rows[1].action,["billingBuy","credits_200"]);
 const how=list.find(n=>n.type==="button"&&n.label==="How credits work");
 assert.deepEqual(how.action,["open","terms",{anchor:"price"},false]);
 const terms=nodes(V.overlay(V.seed(),{modal:{id:"terms",data:{anchor:"price"},draft:{}}})).find(n=>n.type==="officialLink");
 assert.equal(terms.url,"https://ahaarly.com/terms/#price");
 // The page writes no price of its own: a product Google Play did not price has no row.
 const partial=all(buyPage("billing-working",{offers:[{...B.PLAY_OFFERS[1],formattedPrice:" "},B.PLAY_OFFERS[2]]})).filter(n=>n.type==="packRow");
 assert.deepEqual(partial.map(r=>r.productId),["credits_500"]);
 assert.ok(!JSON.stringify(buyPage("billing-working",{offers:[]})).includes("\u20b9"));
});

test("BL-13 pack rows match both lists, need a price and an offer token, and sort by credits then id",()=>{
 const server=[{productId:"b_pack",credits:1000,validityDays:90},{productId:"one",credits:1,validityDays:1},
   {productId:"a_pack",credits:1000,validityDays:30},{productId:"server_only",credits:5,validityDays:30},{productId:"no_token",credits:7,validityDays:30}];
 const play=[{productId:"a_pack",formattedPrice:"\u20b9900.00",offerToken:"t1"},{productId:"b_pack",formattedPrice:"\u20b9950.00",offerToken:"t2"},
   {productId:"one",formattedPrice:"\u20b95.00",offerToken:"t3"},{productId:"play_only",formattedPrice:"\u20b91.00",offerToken:"t4"},
   {productId:"no_token",formattedPrice:"\u20b97.00",offerToken:""}];
 const rows=B.packRows(server,play);
 assert.deepEqual(rows.map(r=>r.productId),["one","a_pack","b_pack"]);
 assert.deepEqual([rows[0].title,rows[0].validityLine],["1 credit","Use within 1 day"]);
 assert.deepEqual([rows[1].title,rows[1].validityLine,rows[1].formattedPrice,rows[1].offerToken],["1,000 credits","Use within 30 days","\u20b9900.00","t1"]);
 assert.deepEqual(B.packRows(server,[]),[]);
 assert.deepEqual(B.packRows([],play),[]);
});

test("BL-09 the summary's playBilling gives Available only with a valid reference and at least one valid pack",()=>{
 const pb=(over)=>({playBilling:{accountRef:B.ACCOUNT_REF,packs:B.PACKS,...over}});
 assert.equal(B.config({}).available,false);
 assert.equal(B.config({playBilling:null}).available,false);
 assert.equal(B.config(pb({accountRef:"bad ref"})).available,false);
 assert.equal(B.config(pb({accountRef:"a".repeat(65)})).available,false);
 assert.equal(B.config(pb({accountRef:"a".repeat(64)})).available,true);
 const mixed=B.config(pb({packs:[{productId:"Bad",credits:5,validityDays:30},{productId:"ok",credits:0,validityDays:30},
   {productId:"ok2",credits:5,validityDays:366},{productId:"good",credits:10001,validityDays:30},
   {productId:"keep",credits:5,validityDays:30},{productId:"keep",credits:9,validityDays:60}]}));
 assert.deepEqual(mixed.packs,[{productId:"keep",credits:5,validityDays:30}]);
 assert.equal(B.config(pb({packs:[{productId:"Bad",credits:5,validityDays:30}]})).available,false);
 assert.equal(B.config(pb({}),"site").available,false);
 assert.deepEqual(B.pendingPurchases({pendingPurchases:[{productId:"credits_200",since:"2026-12-21T04:10:00Z"},{productId:"X",since:"2026-12-21T04:10:00Z"},{productId:"ok",since:"nope"}]}).map(p=>p.productId),["credits_200"]);
});

test("BL-14 Terms not accepted: the panel shows, rows are disabled with the reason until the box is ticked",()=>{
 const gated=all(buyPage("billing-terms"));
 assert.ok(gated.some(n=>n.type==="voucherTermsConsent"&&n.checked===false));
 assert.ok(gated.some(n=>n.label==="Read the updated Terms of Service"));
 assert.ok(gated.some(n=>n.type==="status"&&n.text==="Accept the updated Terms of Service to buy credits."));
 const rows=gated.filter(n=>n.type==="packRow");
 assert.equal(rows.length,3);
 assert.ok(rows.every(r=>r.action===null&&r.disabledReason==="Accept the updated Terms of Service to buy credits."));
 const ticked=all(buyPage("billing-terms",{termsChecked:true}));
 assert.ok(!ticked.some(n=>n.text==="Accept the updated Terms of Service to buy credits."));
 assert.ok(ticked.filter(n=>n.type==="packRow").every(r=>Array.isArray(r.action)));
 // A failed acceptance opens nothing: the tapped row shows the error and the rows unlock.
 const failed=all(buyPage("billing-terms",{termsChecked:true,tapped:"credits_200",rowState:"termsFailed"}));
 const row=failed.find(n=>n.type==="packRow"&&n.productId==="credits_200");
 assert.equal(row.status.text,"Couldn't record your acceptance of the Terms. Check your connection and try again.");
 assert.ok(Array.isArray(row.action));
 // Accepted Terms show no panel.
 assert.ok(!all(buyPage("billing-working")).some(n=>n.type==="voucherTermsConsent"));
});

test("BL-15 LK-26 one purchase at a time: while locked no row takes a tap and How credits work is off",()=>{
 const view=all(buyPage("billing-working",{locked:true,tapped:"credits_200",rowState:"confirming"}));
 assert.ok(view.filter(n=>n.type==="packRow").every(r=>r.action===null));
 const tapped=view.find(n=>n.type==="packRow"&&n.productId==="credits_200");
 assert.equal(tapped.busy,true);
 assert.equal(tapped.status.text,"Confirming your purchase");
 assert.equal(tapped.status.state,"running");
 assert.equal(view.find(n=>n.label==="How credits work").action,null);
 // While Google Play's own sheet shows, the row is busy and says nothing of its own.
 const atSheet=all(buyPage("billing-working",{locked:true,tapped:"credits_200",rowState:"sheet"})).find(n=>n.productId==="credits_200");
 assert.equal(atSheet.busy,true);assert.equal(atSheet.status,null);
});

test("BL-17 PurchaseOutcome.fromResponse: one case per row",()=>{
 const o=(s,b,r)=>B.purchaseOutcome(s,b,r);
 assert.deepEqual(o(200,{status:"granted",credits:200,expiresAt:"2027-02-19T10:00:00Z"}),{kind:"Granted",credits:200,expiresAt:"2027-02-19T10:00:00Z",keep:false});
 assert.deepEqual(o(200,{status:"pending"}),{kind:"Pending",keep:true});
 assert.deepEqual(o(200,{status:"cancelled"}),{kind:"Cancelled",keep:false});
 assert.deepEqual(o(200,{status:"other_account"}),{kind:"OtherAccount",keep:false});
 assert.deepEqual(o(200,{status:"rejected",reason:"invalid_token"}),{kind:"Rejected",reason:"invalid_token",keep:false});
 assert.deepEqual(o(200,{status:"something_new"}),{kind:"RetryLater",keep:true});
 assert.deepEqual(o(200,"not json"),{kind:"RetryLater",keep:true});
 assert.deepEqual(o(400,{}),{kind:"Rejected",reason:"invalid_request",keep:false});
 assert.deepEqual(o(401,{}),{kind:"SignInNeeded",keep:true});
 assert.deepEqual(o(403,{}),{kind:"NotAvailableForAccount",keep:true});
 assert.deepEqual(o(429,{},"120"),{kind:"RetryLater",after:120,keep:true});
 assert.deepEqual(o(429,{},null),{kind:"RetryLater",after:60,keep:true});
 for(const s of [503,500,502,null])assert.deepEqual(o(s,null),{kind:"RetryLater",keep:true});
});

test("BL-18 every situation shows the spec's exact words on the Buy credits page",()=>{
 const pageTexts=(mode,data,extra)=>texts(buyPage(mode,data,extra));
 const has=(list,text)=>assert.ok(list.includes(text),text);
 // Loading prices, then giving up after 10 seconds.
 const loading=all(buyPage("billing-working",{phase:"loading",offers:[]}));
 assert.ok(loading.some(n=>n.type==="status"&&n.state==="running"&&n.text==="Loading prices from Google Play"));
 assert.ok(!loading.some(n=>n.type==="packRow"));
 const timeout=all(buyPage("billing-working",{phase:"pricesTimeout",offers:[]}));
 has(timeout.map(n=>n.text),"Couldn't load prices from Google Play.");
 assert.deepEqual(timeout.find(n=>n.label==="Try again").action,["billingReload"]);
 // The summary refresh failed when the page opened: no rows.
 const failed=all(buyPage("offline",{phase:"summaryFailed"}));
 has(failed.map(n=>n.text),"Can't reach Ahaarly right now. Check your connection and try again.");
 assert.deepEqual(failed.find(n=>n.label==="Try again").action,["billingReload"]);
 assert.ok(!failed.some(n=>n.type==="packRow"));
 // playBilling became null.
 const off=all(buyPage("billing-not-offered"));
 has(off.map(n=>n.text),"Buying credits isn't available right now. You can still redeem a voucher.");
 assert.deepEqual(off.find(n=>n.type==="button"&&n.label==="Redeem voucher").action,["billingRedeem"]);
 // No rows after loading.
 has(pageTexts("billing-working",{offers:[]}),"No credit packs are available right now.");
 // Closing Google Play's sheet: nothing, and the rows unlock.
 const closed=all(buyPage("billing-working",{tapped:"credits_200",rowState:null}));
 assert.ok(closed.filter(n=>n.type==="packRow").every(r=>r.status===null&&Array.isArray(r.action)));
 // Outcomes in the tapped row.
 const row=(data)=>all(buyPage("billing-working",{tapped:"credits_200",...data})).find(n=>n.type==="packRow"&&n.productId==="credits_200");
 const cases=[
  ["Granted",{credits:200,expiresAt:"2027-02-19T10:00:00Z"},"200 credits added. Use by 19 Feb 2027.","done",null],
  ["Pending",{},"Payment pending. Credits are added when Google Play confirms the payment. You can leave this screen.","waiting",null],
  ["RetryLater",{},"Google Play took your payment. Ahaarly will add your credits as soon as it can be reached, usually within a few minutes.","waiting","Check now"],
  ["OtherAccount",{},"This purchase was made on another Ahaarly account, and its credits were added there.","waiting",null],
  ["Rejected",{},"These credits couldn't be added. If you were charged, Google Play refunds a purchase that isn't completed after 3 days.","failed",null],
  ["Cancelled",{},"Google Play cancelled this payment, so no credits were added.","failed",null],
  ["NotAvailableForAccount",{},"Purchases aren't available for this account.","failed",null],
  ["PlayUnavailable",{},"Google Play can't take payments on this phone right now. Check that you're signed in to Google Play and it's up to date.","failed","Try again"],
  ["Failed",{},"Something went wrong with Google Play. Try again.","failed","Try again"],
  ["finishing",{},"Finishing an earlier purchase","running",null],
  ["confirming",{},"Confirming your purchase","running",null]
 ];
 for(const [state,extra,text,tone,action] of cases){
  const r=row({rowState:state,rowExtra:extra});
  assert.equal(r.status.text,text,state);
  assert.equal(r.status.state,tone,state);
  assert.equal(r.status.actionLabel,action||undefined,state);
 }
 assert.deepEqual(row({rowState:"RetryLater"}).status.action,["billingCheckNow","credits_200"]);
 assert.deepEqual(row({rowState:"PlayUnavailable"}).status.action,["billingRetryRow","credits_200"]);
 // RetryShortly shows Try again with no line of its own (BL-20).
 const shortly=row({rowState:"RetryShortly"});
 assert.equal(shortly.status.text,"");assert.equal(shortly.status.actionLabel,"Try again");
 // SignInNeeded takes the app's usual session path; the row adds nothing.
 assert.equal(row({rowState:"SignInNeeded"}).status,null);
 assert.equal(B.receipt(1,"2027-01-20T19:00:00Z"),"1 credit added. Use by 21 Jan 2027.");
});

test("BL-20 BillingOutcome.forLaunch: one case per name and an unknown name",()=>{
 const expected={OK:"Ok",USER_CANCELED:"Silent",ITEM_ALREADY_OWNED:"RecoverOwned",BILLING_UNAVAILABLE:"PlayUnavailable",
   FEATURE_NOT_SUPPORTED:"PlayUnavailable",SERVICE_UNAVAILABLE:"RetryShortly",SERVICE_DISCONNECTED:"RetryShortly",NETWORK_ERROR:"RetryShortly",
   ERROR:"RetryShortly",SERVICE_TIMEOUT:"RetryShortly",ITEM_UNAVAILABLE:"ProductUnavailable",DEVELOPER_ERROR:"Failed",ITEM_NOT_OWNED:"Failed",SOMETHING_NEW:"Failed"};
 for(const [name,outcome] of Object.entries(expected))assert.equal(B.forLaunch(name),outcome,name);
 // A product Google Play reports unavailable leaves the page.
 assert.ok(!all(buyPage("billing-working",{removed:["credits_200"]})).some(n=>n.productId==="credits_200"));
});

test("BL-25 each fixture's Google Play and server answers drive the outcomes it names",()=>{
 const pack=B.PACKS[1],now=Date.parse("2026-12-21T10:00:00Z");
 const answer=(mode,state="PURCHASED")=>B.purchaseOutcome(...Object.values(B.serverAnswer(mode,state,pack,now)));
 const granted=answer("billing-working");
 assert.equal(granted.kind,"Granted");
 assert.equal(B.receipt(granted.credits,granted.expiresAt),"200 credits added. Use by 19 Feb 2027.");
 assert.equal(answer("billing-working","PENDING").kind,"Pending");
 assert.equal(answer("billing-pending","PENDING").kind,"Pending");
 assert.equal(answer("billing-offline-after-payment").kind,"RetryLater");
 assert.equal(answer("offline").kind,"RetryLater");
 assert.equal(answer("billing-other-account").kind,"OtherAccount");
 assert.equal(answer("billing-terms").kind,"Granted");
 assert.equal(answer("billing-owed").kind,"Granted");
 assert.equal(B.forLaunch(B.launchCode("billing-play-unavailable",[],"credits_200")),"PlayUnavailable");
 assert.equal(B.forLaunch(B.launchCode("billing-working",["credits_200"],"credits_200")),"RecoverOwned");
 assert.equal(B.forLaunch(B.launchCode("billing-working",["credits_200"],"credits_500")),"Ok");
 // The simulated Google Play sheet offers Pay, Pay later and Close.
 const playSheet=nodes(V.overlay(V.seed(),{modal:{id:"playSheet",data:{productId:"credits_200",title:"200 credits",validity:"Use within 60 days",price:"\u20b9500.00"},draft:{}}}));
 assert.deepEqual(playSheet.filter(n=>n.type==="button").map(n=>[n.label,n.action]),
   [["Close",["billingSheet","close"]],["Pay later",["billingSheet","later"]],["Pay",["billingSheet","pay"]]]);
 assert.ok(playSheet.some(n=>n.text==="Google Play sheet (preview)"));
 assert.ok(playSheet.some(n=>n.text==="\u20b9500.00"));
});

test("BL-21 Credits lists each pending payment below the balance until the server stops listing it",()=>{
 const page=credits("billing-pending");
 const section=page.find(n=>n.type==="section"&&n.title==="Payment pending");
 assert.ok(section);
 const inside=nodes(section).map(n=>n.text).filter(Boolean);
 assert.deepEqual(inside,["200 credits","Waiting for Google Play to confirm the payment since 21 Dec"]);
 assert.equal(nodes(section).find(n=>n.text&&n.text.startsWith("Waiting")).tone,"muted");
 const order=page.map(n=>n.text==="Available balance"?"balance":n.title==="Payment pending"?"pending":n.label==="Redeem voucher"?"redeem":null).filter(Boolean);
 assert.deepEqual(order,["balance","pending","redeem"]);
 for(const mode of ["billing-working","working"])assert.equal(credits(mode).find(n=>n.title==="Payment pending"),undefined,mode);
 // An unknown product shows its id; a pending payment still lists with selling off and in the site build.
 const unknown=V.page(V.seed(),{page:"credits",creditsSummary:{balanceMicro:0,lots:[],playBilling:null,pendingPurchases:[{productId:"credits_old",since:"2026-12-20T20:00:00Z"}]},build:"site"});
 assert.ok(texts(unknown).includes("credits_old"));
 assert.ok(texts(unknown).includes("Waiting for Google Play to confirm the payment since 21 Dec"));
 // A Pay later made in the preview joins the list.
 const local=B.withLocal(B.summary("billing-working"),{grants:[],pending:[{productId:"credits_500",since:"2026-12-21T06:00:00Z"}]});
 assert.ok(texts(V.page(V.seed(),{page:"credits",creditsSummary:local})).includes("500 credits"));
});

test("BL-22 the balance card says what is owed after a refund, in whole credits rounded up",()=>{
 assert.equal(B.debtLine(400000),"");
 assert.equal(B.debtLine(0),"");
 assert.equal(B.debtLine(undefined),"");
 assert.equal(B.debtLine(149200000),"150 credits owed. New credits repay this first.");
 assert.equal(B.debtLine(1000000),"1 credit owed. New credits repay this first.");
 const page=credits("billing-owed");
 assert.ok(page.some(n=>n.text==="150 credits owed. New credits repay this first."&&n.tone==="muted"));
 assert.ok(page.some(n=>n.text==="0 credits"));
 assert.ok(!credits("billing-working").some(n=>/owed/.test(n.text||"")));
 // New credits repay the debt first.
 const after=B.withLocal(B.summary("billing-owed"),{grants:[{micro:200000000,expiresAt:"2027-02-19T10:00:00Z"}],pending:[]});
 assert.equal(after.debtMicro,0);
 assert.equal(after.balanceMicro,50800000);
 const lots=all(V.page(V.seed(),{page:"credits",creditsSummary:after}));
 assert.ok(lots.some(n=>n.text==="Credit pack"));
 assert.ok(lots.some(n=>n.text==="Expires 19 Feb 2027"));
 assert.ok(!lots.some(n=>/owed/.test(n.text||"")));
});

test("BL-23 a pack row is one target of at least 48dp and its price wraps under the title at large text",()=>{
 const css=fs.readFileSync(path.join(__dirname,"design.css"),"utf8");
 assert.match(css,/\.pack-row-button \{[^}]*min-height:48px/);
 assert.match(css,/\.pack-row-button \{[^}]*flex-wrap:wrap/);
 assert.match(css,/:root\[data-preview-text="large"\] #app \.pack-row-button \.pack-price \{flex-basis:100%;margin-left:0;\}/);
 const app=fs.readFileSync(path.join(__dirname,"app.js"),"utf8");
 // The outcome is a polite live region in the row; the row is a single button with the full label.
 assert.match(app,/case "packRow":[\s\S]*?act\("pack-row-button", d\.label, d\.action/);
 assert.match(app,/case "packRow":[\s\S]*?live: true/);
 // No hard-coded colour in the new rules.
 const rules=css.slice(css.indexOf("/* BL-12 / BL-23"));
 assert.doesNotMatch(rules,/#[0-9a-f]{3,8}\b|rgb\(/i);
});
