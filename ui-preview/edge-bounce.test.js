"use strict";
const test=require("node:test"),assert=require("node:assert/strict"),V=require("./demo.js");
test("LK-53 a pull past the end moves with growing resistance and stops at 96px",()=>{
 assert.equal(V.edgePull(0,40,96),20);
 const second=V.edgePull(20,40,96);
 assert.ok(second>20&&second<40);
 let offset=0;for(let i=0;i<200;i++)offset=V.edgePull(offset,80,96);
 assert.ok(offset<=96);
 assert.ok(V.edgePull(0,-40,96)<0);
 assert.equal(V.edgePull(10,0,96),10);
});
test("LK-53 dragging back undoes the pull before the list scrolls",()=>{
 assert.equal(V.edgeRelease(30,-10),20);
 assert.equal(V.edgeRelease(30,-50),0);
 assert.equal(V.edgeRelease(30,10),30);
 assert.equal(V.edgeRelease(0,-10),0);
});
