'use strict';
const MODEL='@cf/mistralai/mistral-small-3.1-24b-instruct';
const obj=x=>x!==null&&typeof x==='object'&&!Array.isArray(x);
const noCalls=x=>x===undefined||(Array.isArray(x)&&x.length===0);
// Exact documented native identifiers only. Fixed model endpoint is independently pinned.
const aliases=new Set([MODEL,'mistral-small-3.1-24b-instruct','mistralai/mistral-small-3.1-24b-instruct','mistral-small-2503','mistral-small-3.1-24b-instruct-2503','mistralai/mistral-small-3.1-24b-instruct-2503'].map(x=>x.toLowerCase()));
// Observed authenticated on 2026-12-29 from the exact pinned catalog URL. It is not in the published model catalog; allow only in explicit protected Preview.
const observedPreviewLabel='@cf/mistralai/mistral-small-3.1-24b-v2';
const knownModel=(m,allowObserved)=>m===undefined||(typeof m==='string'&&(aliases.has(m.toLowerCase())||(allowObserved&&m===observedPreviewLabel)));
function extractNative(j,{allowObservedPreviewLabel=false}={}){
 if(!obj(j)||j.success!==true||!Array.isArray(j.errors)||j.errors.length!==0||!obj(j.result))return null;
 const r=j.result;
 if(!knownModel(r.model,allowObservedPreviewLabel)||!noCalls(r.tool_calls)||r.refusal!=null||r.function_call!=null)return null;
 const legacy=Object.hasOwn(r,'response'),chat=Object.hasOwn(r,'choices');
 if(!legacy&&!chat)return null;
 let a=null,b=null;
 if(legacy){if(typeof r.response!=='string'||(r.finish_reason!==undefined&&r.finish_reason!=='stop'))return null;a=r.response;}
 if(chat){
   if(!Array.isArray(r.choices)||r.choices.length!==1)return null;
   const c=r.choices[0],m=c?.message;
   if(!obj(c)||c.finish_reason!=='stop'||!obj(m)||m.role!=='assistant'||typeof m.content!=='string'||m.refusal!=null||m.function_call!=null||!noCalls(m.tool_calls))return null;
   b=m.content;
 }
 if(a!==null&&b!==null&&a.trim()!==b.trim())return null;
 return a??b;
}
function nativePayload(messages,temperature){
 if(![0.15,0.25].includes(temperature))throw Error('invalid_temperature');
 return {messages,stream:false,max_tokens:220,temperature,options:{rejectIfBusy:true}};
}
module.exports={MODEL,extractNative,nativePayload};
