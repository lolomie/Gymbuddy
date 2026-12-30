// TEST ONLY. Orchestrator copies this into a disposable exact-source checkout; never an app asset/deployment.
import production, {CoachQuota} from "./worker.mjs";
import {createPublicHandler} from "./handler.mjs";
import {createSyntheticNativeAdapter, MODEL, budgetEstimate} from "./native.mjs";
import {hashText} from "./ledger.mjs";
export {CoachQuota};

let providerCalls = 0, wireCalls = 0;
const canonicalSynthetic = /^gym_public_[A-Za-z0-9_-]{43}$/;
const reply = (code, obj) => Response.json(obj, {status:code});
function decorate(r) {
  const headers = new Headers(r.headers);
  headers.set("X-Gym-Fixture","SIMULATION-NOT-ONLINE-AI");
  headers.set("X-Gym-Wire-Calls",String(wireCalls));
  headers.set("X-Gym-Synthetic-Provider-Calls",String(providerCalls));
  return new Response(r.body,{status:r.status,headers});
}

export default {
  async fetch(req,env,ctx) {
    if(env.LOCAL_TEST_ONLY!=="true" || !canonicalSynthetic.test(env.SYNTHETIC_TOKEN ?? "") ||
       !env.COACH_QUOTA) return reply(503,{error:"disabled"});
    const path = new URL(req.url).pathname;
    const stub = env.COACH_QUOTA.getByName("synthetic-wire-contract");
    if(path==="/__fixture_bootstrap") {
      if(req.method!=="POST" || req.headers.get("authorization")!=="Bearer "+env.SYNTHETIC_TOKEN)
        return reply(404,{error:"not_found"});
      const h=await hashText(env.SYNTHETIC_TOKEN),n=await hashText("fixture-challenge-only");
      const issued=await stub.issueChallenge(h,n);
      if(issued.status!=="ok")return reply(503,{error:"bootstrap"});
      const claim=await stub.claimChallenge(h,n);
      if(!claim)return reply(503,{error:"bootstrap"});
      const state=await stub.enroll(h,{deviceHash:h,challengeHash:n,expiresAt:claim.expiresAt});
      return reply(state==="ok"?200:503,{ok:state==="ok"});
    }
    if(path==="/__fixture_counts") {
      if(req.method!=="GET" || req.headers.get("authorization")!=="Bearer "+env.SYNTHETIC_TOKEN)
        return reply(404,{error:"not_found"});
      return reply(200,{wireCalls,providerCalls});
    }
    if(path!=="/v1/public-coach")return production.fetch(req,env,ctx);
    wireCalls++;
    const ledger={
      verify:(...a)=>stub.verify(...a), claim:(...a)=>stub.claim(...a),
      revoke:(...a)=>stub.revoke(...a),
    };
    const synthetic=createSyntheticNativeAdapter(async (model,payload,opts)=>{
      providerCalls++;
      const i=128,o=12,u={prompt_tokens:i,completion_tokens:o,total_tokens:i+o};
      const estimate=budgetEstimate(payload);
      if(providerCalls!==1 || model!==MODEL || opts?.rejectIfBusy!==true ||
         !estimate || i>estimate.inputTokenAssumption || payload.max_tokens!==96 ||
         payload.stream!==false || o>96 || Math.ceil((i*31876+o*50488)/1e6)>100)throw Error("synthetic only");
      // The exact fixture is RIR-only, with controlled usage and model metadata.
      const content=JSON.parse(payload.messages[1].content);
      if(content.thema!=="Wiederholungen in Reserve (RIR)" || content.stil!=="Mentor")throw Error("unexpected topic");
      return {model:MODEL,usage:u,response:"RIR ist eine Schätzung, kein objektiver Messwert."};
    });
    const handle=createPublicHandler({ledger,flags:{enabled:true,freeConfirmed:true,enrollment:false,inference:true},
      provider:synthetic.provider,reserveFor:synthetic.reserveFor});
    return decorate(await handle(req));
  },
};
