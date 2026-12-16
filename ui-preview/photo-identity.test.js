"use strict";
const test=require("node:test"),assert=require("node:assert/strict"),V=require("./views.js");
const nodes=n=>n?[n,...(n.children||[]).flatMap(nodes)]:[];
test("RSI-06 distinct synthetic labels are ambiguous, repeated labels and meal photo are not",()=>{
  assert.match(V.photoIdentityIssue([V.labelSample,V.secondLabelSample]),/different product barcodes/);
  assert.equal(V.photoIdentityIssue([V.labelSample,V.labelSample]),"");
  assert.equal(V.photoIdentityIssue([V.labelSample,V.samplePhoto]),"");
  assert.match(V.photoIdentityIssue([V.secondLabelSample],"4006381333931"),/different barcode/);
  assert.equal(V.photoIdentityIssue([V.labelSample],"04006381333931"),"");
});
test("RSI-06 composer shows clarification while keeping all draft attachments",()=>{
  const s=V.seed(),ui={page:"day",data:{},composer:"log these",photos:[V.labelSample,V.secondLabelSample],labelHint:"Keep one product. Your draft is unchanged."};
  const composer=V.page(s,ui).footer.find(n=>n.type==="composer");
  assert.equal(composer.text,ui.composer);
  assert.deepEqual(composer.photos,ui.photos);
  assert.match(composer.identityHint,/draft is unchanged/);
  ui.photos=[V.labelSample];
  assert.equal(V.page(s,ui).footer.find(n=>n.type==="composer").identityHint,"");
});
test("RSI-06 persisted ambiguous reply has discard but no unchanged retry",()=>{
  const s=V.seed();s.chats[0].messages.push({role:"user",text:"Log these",photos:[V.labelSample,V.secondLabelSample],unanswered:true,failure:"ambiguous_product"});
  const result=nodes(V.page(s,{page:"day",data:{},composer:"",photos:[]}));
  assert.ok(result.some(n=>n.label==="Discard"));
  assert.ok(!result.some(n=>n.label==="Retry"));
});

test("RSI-06 explicit alternatives group only known fixture identities",()=>{
  const photos=[V.labelSample,V.samplePhoto,V.secondLabelSample,V.labelSample];
  assert.deepEqual(V.productPhotoChoices(photos),[[0,3],[2]]);
  assert.deepEqual(V.productPhotoChoices([V.labelSample,V.samplePhoto]),[]);
  const s=V.seed(),ui={page:"day",data:{},composer:"log these",photos,labelHint:"Choose one product."};
  const composer=V.page(s,ui).footer.find(n=>n.type==="composer");
  assert.deepEqual(composer.productChoices,[[0,3],[2]]);
  assert.equal(composer.text,"log these");
  assert.deepEqual(composer.photos,photos);
});

test("RSI-06 composer exposes remaining photos separately from active evidence",()=>{
  const s=V.seed(),ui={page:"day",data:{},composer:"check first",photos:[V.labelSample],remainingPhotos:[V.secondLabelSample,V.samplePhoto]};
  const composer=V.page(s,ui).footer.find(n=>n.type==="composer");
  assert.deepEqual(composer.photos,[V.labelSample]);
  assert.deepEqual(composer.remainingPhotos,[V.secondLabelSample,V.samplePhoto]);
  assert.equal(composer.text,"check first");
});

test("RSI-06 selection keeps mixed instructions as reference only and rejects other fixed pack",()=>{
  const initial={composer:"first 20 g and second 60 g",photos:[V.labelSample,V.secondLabelSample],remainingPhotos:[]};
  assert.equal(V.selectProductEvidence(initial,[1],"4006381333931"),null);
  const selected=V.selectProductEvidence(initial,[0],"4006381333931");
  assert.equal(selected.composer,"");
  assert.equal(selected.referenceText,initial.composer);
  assert.deepEqual(selected.photos,[V.labelSample]);
  assert.deepEqual(selected.remainingPhotos,[V.secondLabelSample]);
  const restored=V.restoreProductEvidence({...selected,composer:"20 g"});
  assert.equal(restored.composer,"");
  assert.match(restored.referenceText,/20 g/);
  assert.deepEqual(restored.photos,initial.photos);
});
test("RSI-06 successor My Foods draft has no previous identity, quantity or authority",()=>{
  const next=V.nextProductSession({id:7,draft:{code:"4006381333931",amount:20},catalogBarcode:"4006381333931",
    catalogPhotoReady:true,composer:"20 g",remainingPhotos:[V.secondLabelSample],referenceText:"two products"});
  assert.deepEqual(next,{messages:[],draft:null,composer:"",photos:[V.secondLabelSample],remainingPhotos:[],
    referenceText:"two products",sourceFood:null});
  assert.equal(V.nextProductSession(next),null);
});
test("RSI-06 My Foods composer exposes compatible choices without merging draft text",()=>{
  const ui={page:"foodChat",data:{catalogBarcode:"4006381333931"},foodMessages:[],draft:null,composer:"both packs",
    photos:[V.labelSample,V.secondLabelSample],labelHint:"Choose one",referenceText:"original"};
  const composer=V.page(V.seed(),ui).footer.find(n=>n.type==="composer");
  assert.deepEqual(composer.productChoices,[[0]]);
  assert.equal(composer.referenceText,"original");
  ui.data.seeding=true;
  assert.deepEqual(V.page(V.seed(),ui).footer.find(n=>n.type==="composer").productChoices,[]);
});
