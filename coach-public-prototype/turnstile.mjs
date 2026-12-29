import {hashText} from "./ledger.mjs";
import {CHALLENGE_TTL} from "./anonymous-ledger.mjs";
export const ACTION="coach_enroll";
const TURNSTILE_RELEASE_AUTHORIZED=false;
const SITEVERIFY="https://challenges.cloudflare.com/turnstile/v0/siteverify";
const HOST=/^(?=.{1,253}$)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z](?:[a-z0-9-]{0,61}[a-z0-9])?$/;
const keys=(o,allowed)=>!!o&&typeof o==="object"&&!Array.isArray(o)&&Object.keys(o).every(k=>allowed.includes(k));
export function validNonce(n){
  if(typeof n!=="string"||!/^[A-Za-z0-9_-]{43}$/.test(n))return false;
  try{const b=atob(n.replace(/-/g,"+").replace(/_/g,"/")+"=");return b.length===32&&btoa(b).replace(/\+/g,"-").replace(/\//g,"_").replace(/=+$/,"")===n;}catch{return false;}
}
export function generateNonce(){
  const raw=crypto.getRandomValues(new Uint8Array(32));
  return btoa(String.fromCharCode(...raw)).replace(/\+/g,"-").replace(/\//g,"_").replace(/=+$/,"");
}
export function safeSiteverifyResult(result,{hostname,nonce,issuedAt,expiresAt,now}){
  if(!keys(result,["success","hostname","action","cdata","challenge_ts","error-codes"])||
     result.success!==true||result.hostname!==hostname||result.action!==ACTION||result.cdata!==nonce||
     (Object.hasOwn(result,"error-codes")&&(!Array.isArray(result["error-codes"])||result["error-codes"].length!==0))||
     typeof result.challenge_ts!=="string"||!/^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,3})?Z$/.test(result.challenge_ts)||
     !Number.isSafeInteger(issuedAt)||!Number.isSafeInteger(expiresAt)||expiresAt-issuedAt!==CHALLENGE_TTL||now>=expiresAt)return false;
  const stamp=Date.parse(result.challenge_ts);
  return Number.isFinite(stamp)&&stamp>=issuedAt-5000&&stamp<=now+5000&&now-stamp<=CHALLENGE_TTL;
}
function makeVerifier({ledger,hostname,siteverify,clock=Date.now}){
  if(!HOST.test(hostname)||!hostname.includes(".")||typeof siteverify!=="function")throw TypeError("invalid verifier config");
  return async ({token,nonce,deviceHash})=>{
    if(typeof token!=="string"||token.length<1||token.length>2048||!validNonce(nonce)||!/^[a-f0-9]{64}$/.test(deviceHash))return null;
    const challengeHash=await hashText(nonce);
    const claim=await ledger.claimChallenge(deviceHash,challengeHash);
    if(!claim||claim.expiresAt<=clock())return null;
    // Exactly one server-verified token per nonce; no retry on timeout/ambiguity. No remoteip sent.
    let result;
    try{result=await siteverify(token);}catch{return null;}
    if(!safeSiteverifyResult(result,{hostname,nonce,issuedAt:claim.issuedAt,expiresAt:claim.expiresAt,now:clock()}))return null;
    return {deviceHash,challengeHash,expiresAt:claim.expiresAt};
  };
}
async function boundedJson(r){
  const reader=r.body?.getReader();if(!reader)return null;
  let total=0;const chunks=[];
  try{for(;;){const {done,value}=await reader.read();if(done)break;total+=value.length;if(total>8192){await reader.cancel();return null;}chunks.push(value);}
  const bytes=new Uint8Array(total);let at=0;for(const c of chunks){bytes.set(c,at);at+=c.length;}
  return JSON.parse(new TextDecoder("utf-8",{fatal:true}).decode(bytes));}catch{return null;}finally{reader.releaseLock();}
}
export function createLockedTurnstileVerifier(env,ledger){
  if(!TURNSTILE_RELEASE_AUTHORIZED||env?.PUBLIC_FREE_CONFIRMED!=="true")return null;
  // Secrets exclusively configured server-side, never read while locked; no site key/hostname provisioned.
  const secret=env.TURNSTILE_SECRET,hostname=env.TURNSTILE_HOSTNAME;
  if(typeof secret!=="string"||secret.length<20||secret.length>300||typeof hostname!=="string"||!HOST.test(hostname))return null;
  return makeVerifier({ledger,hostname,siteverify:async token=>{
    const abort=new AbortController(),timer=setTimeout(()=>abort.abort(),3500);
    try{
      const r=await fetch(SITEVERIFY,{method:"POST",redirect:"error",signal:abort.signal,headers:{"Content-Type":"application/json","Cache-Control":"no-store"},body:JSON.stringify({secret,response:token})});
      return r.ok?await boundedJson(r):null;
    }finally{clearTimeout(timer);}
  }});
}
// Mock only, never imported by the Worker, no credentials or real requests.
export function createSyntheticTurnstileVerifier(config){return makeVerifier(config);}
