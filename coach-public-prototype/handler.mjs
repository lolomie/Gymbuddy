import {CONSENT,hashText,validBearer} from "./ledger.mjs";
import {topicFor,applicationAnswer} from "./catalog.mjs";
import {ACTION,validNonce,generateNonce} from "./turnstile.mjs";
const STYLE=new Set(["Beast","Strategist","Mentor","Mix"]);
const UUID=/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;
const keys=(b,allowed)=>b!==null&&typeof b==="object"&&!Array.isArray(b)&&Object.keys(b).length===allowed.length&&allowed.every(k=>Object.hasOwn(b,k));
const response=(n,b)=>new Response(JSON.stringify(b),{status:n,headers:{"Content-Type":"application/json","Cache-Control":"no-store"}});
const fail=(n,error)=>response(n,{error});
async function readBody(req) {
  if(req.headers.get("content-type")?.split(";")[0].trim().toLowerCase()!=="application/json")return null;
  const length=req.headers.get("content-length");
  if(length!==null&&(!/^\d+$/.test(length)||Number(length)>4096))return null;
  const reader=req.body?.getReader();if(!reader)return null;
  let bytes=0;const chunks=[];
  try {
    for(;;){const {done,value}=await reader.read();if(done)break;bytes+=value.length;
      if(bytes>4096){await reader.cancel();return null;}chunks.push(value);}
    const all=new Uint8Array(bytes);let at=0;for(const c of chunks){all.set(c,at);at+=c.length;}
    return JSON.parse(new TextDecoder("utf-8",{fatal:true}).decode(all));
  }catch{return null;}finally{reader.releaseLock();}
}
const stateResponse=s=>s==="unauthorized"?fail(401,"unauthorized"):s==="rate_limited"?fail(429,"rate_limited"):s==="duplicate"?fail(409,"already_claimed"):fail(503,"unavailable");
// Explicit internal dependencies. By default all network features are OFF and provider/challenge/reservation are null.
// A challenge verifier MUST validate a genuine, single-use Turnstile Siteverify reply, exact hostname/action,
// challenge nonce/cdata bound to this device digest by its own server-side issuance store; 5-minute lifetime.
// Never trust proof from request body or a client boolean. No provider/verification endpoints implemented here.
export function createPublicHandler({ledger, flags={}, challengeVerifier=null, provider=null, reserveFor=null,nonceFactory=generateNonce}){
  return async req=>{
    if(new URL(req.url).pathname!=="/v1/public-coach"||req.method!=="POST")return fail(404,"not_found");
    const bearer=validBearer(req.headers.get("authorization"));if(!bearer)return fail(401,"unauthorized");
    const b=await readBody(req);
    if(!b||b.consent!==CONSENT||!["challenge","enroll","rotate","verify","ask","revoke"].includes(b.action))return fail(400,"invalid");
    const hash=await hashText(bearer);
    try{
      if(b.action==="revoke"){
        if(!keys(b,["action","consent"]))return fail(400,"invalid");
        return await ledger.revoke(hash)==="ok"?response(200,{revoked:true}):fail(503,"unavailable");
      }
      if(flags.enabled!==true||flags.freeConfirmed!==true)return fail(503,"disabled");
      if(b.action==="verify"){
        if(!keys(b,["action","consent"]))return fail(400,"invalid");
        return await ledger.verify(hash)==="ok"?response(200,{authorized:true}):fail(401,"unauthorized");
      }
      if(b.action==="challenge"){
        if(flags.enrollment!==true||typeof challengeVerifier!=="function"||typeof ledger.issueChallenge!=="function")return fail(503,"disabled");
        if(!keys(b,["action","consent","optInConfirmed"])||b.optInConfirmed!==true)return fail(400,"invalid");
        const nonce=nonceFactory();if(!validNonce(nonce))return fail(503,"unavailable");
        const issued=await ledger.issueChallenge(hash,await hashText(nonce));
        return issued?.status==="ok"?response(200,{nonce,action:ACTION,expiresAt:issued.expiresAt}):stateResponse(issued?.status);
      }
      if(b.action==="rotate"){
        if(flags.enrollment!==true||typeof ledger.rotate!=="function")return fail(503,"disabled");
        if(!keys(b,["action","consent","optInConfirmed"])||b.optInConfirmed!==true)return fail(400,"invalid");
        const next=validBearer("Bearer "+(req.headers.get("x-coach-rotate-token")??""));
        if(!next)return fail(400,"invalid");
        const state=await ledger.rotate(hash,await hashText(next));
        return state==="ok"?response(200,{rotated:true}):stateResponse(state);
      }
      if(b.action==="enroll"){
        if(flags.enrollment!==true||typeof challengeVerifier!=="function")return fail(503,"disabled");
        if(!keys(b,["action","consent","challengeToken","challengeNonce","optInConfirmed"])||
          b.optInConfirmed!==true||typeof b.challengeToken!=="string"||b.challengeToken.length<1||b.challengeToken.length>2048||
          !validNonce(b.challengeNonce))return fail(400,"invalid");
        const proof=await challengeVerifier({token:b.challengeToken,nonce:b.challengeNonce,deviceHash:hash});
        if(!proof||proof.deviceHash!==hash||proof.challengeHash!==await hashText(b.challengeNonce))return fail(401,"unauthorized");
        const status=await ledger.enroll(hash,proof);
        return status==="ok"?response(200,{authorized:true}):stateResponse(status);
      }
      if(flags.inference!==true||typeof provider!=="function"||typeof reserveFor!=="function")return fail(503,"disabled");
      // Public prototype deliberately has no training-facts transfer. Future opt-in coarse facts require new consent.
      if(!keys(b,["action","consent","requestId","topic","style","facts","previewConfirmed"])||
        !UUID.test(b.requestId??"")||b.previewConfirmed!==true||b.facts!==null||
        !STYLE.has(b.style)||!topicFor(b.topic))return fail(400,"invalid");
      // reserveFor MUST be a server-only verified conservative model-token bound and current price, not client value.
      // No implementation supplied = inference fails closed. Request cap is not a neuron cap.
      const inputs=Object.freeze({topic:b.topic,style:b.style,facts:null});
      const reserve=await reserveFor(inputs);
      if(!Number.isSafeInteger(reserve)||reserve<1||reserve>100)return fail(503,"budget_unverified");
      const status=await ledger.claim(hash,await hashText(b.requestId),reserve);
      if(status!=="ok")return stateResponse(status);
      // Claim is the authorization linearization point. A concurrent revoke stops new claims, not a call already authorized.
      const abort=new AbortController();let timer;
      try{
        const answer=await Promise.race([
          provider(inputs,{signal:abort.signal,maxOutputTokens:96}),
          new Promise((_,reject)=>{timer=setTimeout(()=>{abort.abort();reject(Error("timeout"));},3900);}),
        ]);
        if(await ledger.verify(hash)!=="ok")return fail(401,"unauthorized");
        const result=applicationAnswer(inputs.topic,answer);
        return result?response(200,result):fail(502,"invalid_answer");
      }catch{return fail(502,"provider_unavailable");}finally{clearTimeout(timer);}
    }catch{return fail(503,"unavailable");}
  };
}
