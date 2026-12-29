import {topicFor,acceptedSupplement} from "./catalog.mjs";
export const MODEL="@cf/mistralai/mistral-small-3.1-24b-instruct";
const INTERNAL_LABEL="@cf/mistralai/mistral-small-3.1-24b-v2"; // response metadata only, never callable
const NATIVE_RELEASE_AUTHORIZED=false;
const TOKEN_BOUND_PROVEN=false;
const OUTPUT=96, INPUT_BYTES=1500, TEMPLATE_MARGIN_ASSUMED=256, RESERVE=100;
const STYLE=new Set(["Beast","Strategist","Mentor","Mix"]);
const te=new TextEncoder();
const object=o=>!!o&&typeof o==="object"&&!Array.isArray(o);
const allowed=(o,keys)=>object(o)&&Object.keys(o).every(k=>keys.includes(k));
export function modelInput(inputs){
  if(!allowed(inputs,["topic","style","facts"])||Object.keys(inputs).length!==3||
     inputs.facts!==null||!STYLE.has(inputs.style))return null;
  const t=topicFor(inputs.topic);if(!t)return null;
  const messages=[
    {role:"system",content:"Du bist GYM.OS. Wähle genau einen der erlaubten deutschen Zusatzsätze für das Trainingswissen. Gib ausschließlich den Satz unverändert zurück, keine Markierung, keine Nummer, keinen anderen Text. Es sind keine persönlichen Aussagen, Tools, Links oder neuen Fakten erlaubt."},
    {role:"user",content:JSON.stringify({thema:t.label,geprüfteFakten:t.answer,stil:inputs.style,erlaubteZusätze:t.supplements})}
  ];
  if(te.encode(JSON.stringify(messages)).length>INPUT_BYTES)return null;
  return {messages,stream:false,max_tokens:OUTPUT,temperature:0.15,seed:1};
}
export function budgetEstimate(body){
  if(!body||!Array.isArray(body.messages)||body.max_tokens!==OUTPUT)return null;
  const bytes=te.encode(JSON.stringify(body.messages)).length;
  if(bytes>INPUT_BYTES)return null;
  // Hypothesis: byte-BPE tokens <= UTF-8 bytes plus fixed chat/provider overhead <=256.
  // Cloudflare native backend exact template and internal alias tokenizer are NOT verified.
  // 31,876 neurons/M input + 50,488/M output, official pricing checked 2026-12-29.
  const inputTokenAssumption=bytes+TEMPLATE_MARGIN_ASSUMED;
  const estimatedNeurons=Math.ceil((inputTokenAssumption*31876+OUTPUT*50488)/1e6);
  return {bytes,inputTokenAssumption,estimatedNeurons,conservativeReservation:RESERVE,proven:false};
}
export function parseNativeResult(value,input,topic){
  if(!allowed(value,["response","usage","tool_calls","choices","model"])||
     typeof value.response!=="string"||value.response.length>300)return null;
  if(Object.hasOwn(value,"model")&&![MODEL,INTERNAL_LABEL].includes(value.model))return null;
  if(Object.hasOwn(value,"tool_calls")&&(!Array.isArray(value.tool_calls)||value.tool_calls.length!==0))return null;
  if(Object.hasOwn(value,"choices")){
    const a=value.choices;if(!Array.isArray(a)||a.length!==1)return null;
    const c=a[0];
    if(!allowed(c,["index","message","finish_reason"])||c.index!==0||
       (Object.hasOwn(c,"finish_reason")&&c.finish_reason!=="stop")||
       !allowed(c.message,["role","content"])||c.message?.role!=="assistant"||
       typeof c.message.content!=="string"||c.message.content!==value.response)return null;
  }
  if(Object.hasOwn(value,"usage")){
    const u=value.usage;
    if(!allowed(u,["prompt_tokens","completion_tokens","total_tokens"])||
       ![u.prompt_tokens,u.completion_tokens].every(n=>Number.isSafeInteger(n)&&n>=0)||
       (Object.hasOwn(u,"total_tokens")&&u.total_tokens!==u.prompt_tokens+u.completion_tokens))return null;
    const estimate=budgetEstimate(input);
    if(!estimate||u.prompt_tokens>estimate.inputTokenAssumption||u.completion_tokens>OUTPUT||
       Math.ceil((u.prompt_tokens*31876+u.completion_tokens*50488)/1e6)>RESERVE)return null;
  }
  return acceptedSupplement(topic,value.response);
}
function adapter(run,allowTestReservation){
  return {
    reserveFor(inputs){
      const body=modelInput(inputs);const estimate=budgetEstimate(body);
      return allowTestReservation&&estimate&&estimate.estimatedNeurons<=RESERVE?RESERVE:null;
    },
    async provider(inputs,{signal,maxOutputTokens}){
      if(signal?.aborted||maxOutputTokens!==OUTPUT)throw Error("unavailable");
      const body=modelInput(inputs);
      if(!body||!allowTestReservation||!budgetEstimate(body))throw Error("unavailable");
      // Reject busy is binding argument three; no gateway, no retry.
      const native=await run(MODEL,body,{rejectIfBusy:true});
      // No documented AbortSignal argument. Ignore late result; reservation remains consumed.
      if(signal?.aborted)throw Error("timeout");
      return parseNativeResult(native,body,inputs.topic);
    },
  };
}
export function createLockedNativeAdapter(env){
  if(!NATIVE_RELEASE_AUTHORIZED||!TOKEN_BOUND_PROVEN||env?.PUBLIC_FREE_CONFIRMED!=="true"||typeof env?.AI?.run!=="function")return null;
  // Future independent review needed after exact tokenizer/plan confirmation.
  return adapter(env.AI.run.bind(env.AI),false);
}
// Test only: Worker never imports or calls this factory.
export function createSyntheticNativeAdapter(mockRun){
  if(typeof mockRun!=="function")throw TypeError("synthetic run required");
  return adapter(mockRun,true);
}
