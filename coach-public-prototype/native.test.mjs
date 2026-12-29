import assert from "node:assert/strict";
import {topicFor,topicKeys,applicationAnswer,acceptedSupplement} from "./catalog.mjs";
import {MODEL,modelInput,budgetEstimate,parseNativeResult,createLockedNativeAdapter,createSyntheticNativeAdapter} from "./native.mjs";
const inputs=Object.freeze({topic:"rir",style:"Mentor",facts:null});
let count=0;
assert.equal(createLockedNativeAdapter({PUBLIC_FREE_CONFIRMED:"true",AI:{run:()=>{count++;}}}),null);
assert.equal(count,0);
for(const topic of topicKeys())for(const style of ["Beast","Strategist","Mentor","Mix"]){
  const data={topic,style,facts:null};
  const body=modelInput(data), e=budgetEstimate(body);
  assert.ok(body);assert.ok(e.bytes<=1500);assert.ok(e.estimatedNeurons<=100);assert.equal(e.proven,false);
  assert.ok(topicFor(topic).sourceIds.length);
}
assert.equal(modelInput({topic:"__proto__",style:"Mix",facts:null}),null);
assert.equal(modelInput({topic:"rir",style:"Mix",facts:null,question:"private fixture"}),null);
assert.equal(modelInput({topic:"rir",style:"Mix",facts:{sessions:2}}),null);
const body=modelInput(inputs), text=topicFor("rir").supplements[0];
assert.ok(body.messages.every(m=>!m.content.includes("private fixture")&&!m.content.includes("gym_public_")));
assert.equal(body.max_tokens,96);
assert.equal(parseNativeResult({response:text},body,"rir"),text);
assert.equal(parseNativeResult({response:text,model:"@cf/mistralai/mistral-small-3.1-24b-v2",usage:{prompt_tokens:100,completion_tokens:10,total_tokens:110},tool_calls:[],choices:[{index:0,message:{role:"assistant",content:text},finish_reason:"stop"}]},body,"rir"),text);
for(const bad of [
 {result:{response:text}},{choices:[{message:{content:text}}]},
 {response:text,choices:[{index:0,message:{role:"assistant",content:"some other text"}}]},
 {response:text,model:"unrecognized"},{response:text,tool_calls:[{name:"x"}]},
 {response:text,usage:{prompt_tokens:100000,completion_tokens:5}},
 {response:text,usage:{prompt_tokens:100,completion_tokens:1000}},
 {response:text,usage:{prompt_tokens:100,completion_tokens:5,total_tokens:104}},
 {response:text,unknown:true},{response:"RIR bedeutet Return to Rest."},
 {response:"<think></think> "+text},{response:topicFor("cardio").supplements[0]},
 {response:text,choices:[{index:0,message:{role:"assistant",content:text},finish_reason:"length"}]},
])assert.equal(parseNativeResult(bad,body,"rir"),null,JSON.stringify(bad));
const mock=createSyntheticNativeAdapter(async (model,body,options)=>{
  count++;assert.equal(model,MODEL);assert.deepEqual(options,{rejectIfBusy:true});
  assert.equal(body.stream,false);assert.equal(body.max_tokens,96);assert.ok(!("options" in body));return {response:text};
});
assert.equal(mock.reserveFor(inputs),100);
assert.equal(await mock.provider(inputs,{signal:new AbortController().signal,maxOutputTokens:96}),text);
assert.equal(count,1);
const result=applicationAnswer("rir",text);
assert.equal(result.answer,topicFor("rir").answer);assert.deepEqual(result.sourceIds,["FIT-RIR-2024"]);assert.equal(result.supplementSource,"cloud-model-selected");
assert.equal(applicationAnswer("rir","RIR bedeutet Return to Rest."),null);
const controller=new AbortController();controller.abort();await assert.rejects(mock.provider(inputs,{signal:controller.signal,maxOutputTokens:96}));assert.equal(count,1);
console.log("PASS: fixed catalog, bounded estimated cost, locked binding, native parser, semantic allowlist, synthetic-only run");
