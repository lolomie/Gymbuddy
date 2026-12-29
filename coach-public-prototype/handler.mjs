import {CONSENT,hashText,validBearer} from "./ledger.mjs";
const encoder=new TextEncoder();
const STYLE=new Set(["Beast","Strategist","Mentor","Mix"]);
const UUID=/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;
const NONCE=/^[A-Za-z0-9_-]{43}$/;
const unsafe=/[\p{Cc}\p{Cf}<>]|https?:|www\.|@|\d{5,}|gym_(?:owner|beta|invite|public)_|\b(?:api.?key|password|passwort|secret|bearer|system.?prompt|developer.?message|jailbreak|ignoriere|ignore|überschreib\w*|adresse|telefonnummer|e.?mail|matrikelnummer|geburtsdatum|krankheit|diagnos\w*|schmerz\w*|verletz\w*|medikament\w*|therapi\w*|sucht\w*|steroid\w*|doping|schwangerschaft|blood|pain|injur\w*|symptom\w*|medical|doctor|prescription|kg|lbs?|kilogramm|kalorien|kcal|ernähr\w*|nutrition|protein\w*|supplement\w*)\b|(?:ich heiße|mein name ist|my name is|ich wohne|my address is)/iu;
const outputRisk=/\b(?:garantier\w*|dosier\w*|arztrezept|heil\w*|selbstverletz\w*)\b/iu;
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
const goodQuestion=q=>typeof q==="string"&&q===q.trim()&&q.length>=3&&q.length<=420&&encoder.encode(q).length<=600&&!unsafe.test(q);
const goodAnswer=a=>typeof a==="string"&&a.trim()&&a.length<=1000&&!unsafe.test(a.replace(/[\n\r\t]/g,""))&&!outputRisk.test(a)&&!/\p{N}/u.test(a);
const stateResponse=s=>s==="unauthorized"?fail(401,"unauthorized"):s==="rate_limited"?fail(429,"rate_limited"):s==="duplicate"?fail(409,"already_claimed"):fail(503,"unavailable");
// Explicit internal dependencies. By default all network features are OFF and provider/challenge/reservation are null.
// A challenge verifier MUST validate a genuine, single-use Turnstile Siteverify reply, exact hostname/action,
// challenge nonce/cdata bound to this device digest by its own server-side issuance store; 5-minute lifetime.
// Never trust proof from request body or a client boolean. No provider/verification endpoints implemented here.
export function createPublicHandler({ledger, flags={}, challengeVerifier=null, provider=null, reserveFor=null}){
  return async req=>{
    if(new URL(req.url).pathname!=="/v1/public-coach"||req.method!=="POST")return fail(404,"not_found");
    const bearer=validBearer(req.headers.get("authorization"));if(!bearer)return fail(401,"unauthorized");
    const b=await readBody(req);
    if(!b||b.consent!==CONSENT||!["enroll","verify","ask","revoke"].includes(b.action))return fail(400,"invalid");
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
      if(b.action==="enroll"){
        if(flags.enrollment!==true||typeof challengeVerifier!=="function")return fail(503,"disabled");
        if(!keys(b,["action","consent","challengeToken","challengeNonce"])||
          typeof b.challengeToken!=="string"||b.challengeToken.length<1||b.challengeToken.length>2048||
          typeof b.challengeNonce!=="string"||!NONCE.test(b.challengeNonce))return fail(400,"invalid");
        const proof=await challengeVerifier({token:b.challengeToken,nonce:b.challengeNonce,deviceHash:hash});
        if(!proof||proof.deviceHash!==hash||proof.challengeHash!==await hashText(b.challengeNonce))return fail(401,"unauthorized");
        const status=await ledger.enroll(hash,proof);
        return status==="ok"?response(200,{authorized:true}):stateResponse(status);
      }
      if(flags.inference!==true||typeof provider!=="function"||typeof reserveFor!=="function")return fail(503,"disabled");
      // Public prototype deliberately has no training-facts transfer. Future opt-in coarse facts require new consent.
      if(!keys(b,["action","consent","requestId","question","style","facts","previewConfirmed"])||
        !UUID.test(b.requestId??"")||b.previewConfirmed!==true||b.facts!==null||
        !STYLE.has(b.style)||!goodQuestion(b.question))return fail(400,"invalid");
      // reserveFor MUST be a server-only verified conservative model-token bound and current price, not client value.
      // No implementation supplied = inference fails closed. Request cap is not a neuron cap.
      const inputs=Object.freeze({question:b.question,style:b.style,facts:null});
      const reserve=await reserveFor(inputs);
      if(!Number.isSafeInteger(reserve)||reserve<1||reserve>100)return fail(503,"budget_unverified");
      const status=await ledger.claim(hash,await hashText(b.requestId),reserve);
      if(status!=="ok")return stateResponse(status);
      // Claim is the authorization linearization point. A concurrent revoke stops new claims, not a call already authorized.
      const abort=new AbortController();let timer;
      try{
        const answer=await Promise.race([
          provider(inputs,{signal:abort.signal,maxOutputTokens:220}),
          new Promise((_,reject)=>{timer=setTimeout(()=>{abort.abort();reject(Error("timeout"));},3900);}),
        ]);
        if(await ledger.verify(hash)!=="ok")return fail(401,"unauthorized");
        return goodAnswer(answer)?response(200,{answer:answer.trim()}):fail(502,"invalid_answer");
      }catch{return fail(502,"provider_unavailable");}finally{clearTimeout(timer);}
    }catch{return fail(503,"unavailable");}
  };
}
