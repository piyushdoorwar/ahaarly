"use strict";
const test=require("node:test"),assert=require("node:assert/strict"),V=require("./views.js");
const nodes=n=>n?Array.isArray(n)?n.flatMap(nodes):[n,...(n.children||[]).flatMap(nodes)]:[];
const dayPage=(s,ui={})=>V.page(s,{page:"day",data:{},fields:{},photos:[],composer:"",...ui});
const dayView=(s,ui={})=>{const p=dayPage(s,ui);return nodes([...(p.preBody||[]),...p.children]);};
test("TS-03 and TS-05 the totals strip is four columns with labels above values and no target",()=>{
 const s=V.seed();s.profile.calories=2000;
 const strip=dayView(s).find(n=>n.className==="day-totals col");
 const figures=nodes(strip).find(n=>n.className==="totals-figures");
 assert.equal(figures.children.flat(Infinity).filter(Boolean).length,4);
 const text=nodes(figures).filter(n=>n.type==="text").map(n=>n.text);
 assert.deepEqual(text.filter(x=>["Calories","Protein","Carbs","Fat"].includes(x)),["Calories","Protein","Carbs","Fat"]);
 assert.ok(!text.some(x=>x.startsWith("/")),"TS-05 no target in the strip");
 assert.ok(!text.includes("kcal")&&!text.some(x=>x.startsWith("of ")));
});
test("TS-05 protein is green, carbs blue and fat orange in the dots and the bar",()=>{
 const s=V.seed();
 const strip=dayView(s).find(n=>n.className==="day-totals col");
 const dots=nodes(strip).filter(n=>/^macro-dot /.test(n.className||"")).map(n=>n.className.split(" ")[1]);
 assert.deepEqual(dots,["series3","series1","series2"]);
 assert.deepEqual(nodes(strip).find(n=>n.type==="meter").values.map(v=>v[1]),["series3","series1","series2"].sort((a,b)=>["series3","series1","series2"].indexOf(a)-["series3","series1","series2"].indexOf(b)));
});
test("FU-06 a saved turn shows its time on the Change and Log again row, not on its own line",()=>{
 const s=V.seed(),chat=s.chats.find(c=>c.id===s.dayChat);
 const food={...V.dal,id:501,amount:1,unit:"bowl",meal:"Lunch",date:chat.date||V.today,time:"13:00",synced:true};
 s.foodLog.push(food);
 chat.messages.push({role:"assistant",text:"Logged.",date:food.date,time:"13:02",saved:{foods:[501]}});
 const index=chat.messages.length-1;
 const turn=dayView(s).find(n=>n.type==="chatMessage"&&n.index===index);
 const row=nodes(turn).find(n=>n.className==="row follow-ups");
 assert.ok(row);
 const parts=row.children.flat(Infinity).filter(Boolean);
 assert.equal(parts[0].text,"13:02");
 assert.deepEqual(parts.slice(1).map(n=>n.label),["Change...","Log again","Save to My Foods"]);
 assert.equal(nodes(turn).filter(n=>n.text==="13:02").length,1);
});
test("FU-06 a turn without follow-ups keeps its own time line",()=>{
 const s=V.seed(),chat=s.chats.find(c=>c.id===s.dayChat);
 chat.messages.push({role:"assistant",text:"Sure.",date:V.today,time:"14:00"});
 const turn=dayView(s).find(n=>n.type==="chatMessage"&&n.index===chat.messages.length-1);
 assert.ok(!nodes(turn).some(n=>n.className==="row follow-ups"));
 assert.ok(nodes(turn).some(n=>n.text==="14:00"));
});
test("Spec 14 a proposed drink shows its date only when it differs from the chat's food day",()=>{
 const s=V.seed(),chat=s.chats.find(c=>c.id===s.dayChat),day=chat.date||V.today;
 const earlier=V.addDate(day,-3);
 chat.messages.push({role:"assistant",text:"",date:day,time:"09:00",proposal:{foods:[],drinks:[
  {id:801,name:"Water",amount:250,date:day,time:"09:00"},{id:802,name:"Tea",amount:150,date:earlier,time:"09:00"}]}});
 const view=dayView(s);
 const links=view.filter(n=>n.label==="Water"||n.label==="Tea");
 const water=links.find(n=>n.label==="Water"),tea=links.find(n=>n.label==="Tea");
 assert.equal(water.detail,"250 mL");
 assert.equal(tea.detail,"150 mL · "+V.dateLabel(earlier));
});
