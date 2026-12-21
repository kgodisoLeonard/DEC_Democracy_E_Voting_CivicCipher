import { test } from "node:test";
import assert from "node:assert/strict";
import { formatPercent,isVoterId,isAnalystId,provinceName } from "../src/components.js";
test("IDs preserve leading zeroes and require exact digit lengths",()=>{
  assert.ok(isVoterId("0000000000001"));assert.ok(!isVoterId("123"));assert.ok(!isVoterId("123456789012x"));
  assert.ok(isAnalystId("00000001"));assert.ok(!isAnalystId("123456789"));
});
test("report presentation",()=>{
  assert.match(formatPercent(42.5),/42[.,]5%/);
  assert.equal(provinceName([{code:"LIBERIA",name:"Liberia"}],"LIBERIA"),"Liberia");
});
