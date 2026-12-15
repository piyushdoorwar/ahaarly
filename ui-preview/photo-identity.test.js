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
