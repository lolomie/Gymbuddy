import assert from "node:assert/strict";
import {DatabaseSync} from "node:sqlite";
import {CONSENT,hashText} from "./ledger.mjs";
import {AnonymousCoachLedger,CHALLENGE_TTL} from "./anonymous-ledger.mjs";
import {ACTION,generateNonce,validNonce,safeSiteverifyResult,createSyntheticTurnstileVerifier,createLockedTurnstileVerifier} from "./turnstile.mjs";
import {createPublicHandler} from "./handler.mjs";
import {topicFor} from "./catalog.mjs";
const host="coach-test.invalid", hash=n=>n.toString(16).padStart(64,"0"), nonce=n=>Buffer.alloc(32,n).toString("base64url");
const token=n=>"gym_public_"+nonce(n);
function fixture(){
 const db=new DatabaseSync(":memory:");let now=Date.UTC(2026,0,1,1);
 const adapter={run:(q,...a)=>db.prepare(q).all(...a),tx:fn=>{db.exec("BEGIN IMMEDIATE");try{const x=fn();db.exec("COMMIT");return x;}catch(e){db.exec("ROLLBACK");throw e;}}};
 return {db,adapter,ledger:new AnonymousCoachLedger(adapter,()=>now),now:()=>now,advance:n=>now+=n};
}
const proofFor=(f,n)=>({success:true,hostname:host,action:ACTION,cdata:n,challenge_ts:new Date(f.now()).toISOString(),"error-codes":[]});
assert.ok(validNonce(generateNonce()));assert.ok(!validNonce("x".repeat(43)));assert.equal(createLockedTurnstileVerifier({PUBLIC_FREE_CONFIRMED:"true"},null),null);
{
 const f=fixture(),h=hash(100),n=hash(1);
 assert.equal(f.ledger.enroll(h,{deviceHash:h,challengeHash:n,expiresAt:f.now()+CHALLENGE_TTL}),"unauthorized");
 assert.equal(f.ledger.issueChallenge(h,n).status,"ok");
 assert.equal(f.ledger.issueChallenge(h,hash(2)).status,"rate_limited");
 assert.equal(f.ledger.claimChallenge(hash(101),n),null);
 const claims=await Promise.all(Array.from({length:10},()=>Promise.resolve(f.ledger.claimChallenge(h,n))));
 assert.equal(claims.filter(Boolean).length,1);
 const p={deviceHash:h,challengeHash:n,expiresAt:claims.find(Boolean).expiresAt};
 assert.equal(f.ledger.enroll(h,p),"ok");assert.equal(f.ledger.enroll(h,p),"unauthorized");
 assert.equal(f.ledger.verify(h),"ok");
}
{
 const f=fixture();
 for(let i=1;i<=300;i++)assert.equal(f.ledger.issueChallenge(hash(1000+i),hash(2000+i)).status,"ok");
 assert.equal(f.ledger.issueChallenge(hash(9999),hash(9998)).status,"rate_limited");
 assert.equal(f.adapter.run("SELECT COUNT(*) AS n FROM coach_pending_challenge")[0].n,300);
}
{
 const f=fixture(),h=hash(99);
 for(let i=1;i<=3;i++){assert.equal(f.ledger.issueChallenge(h,hash(i)).status,"ok");assert.ok(f.ledger.claimChallenge(h,hash(i)));f.advance(60000);}
 assert.equal(f.ledger.issueChallenge(h,hash(4)).status,"rate_limited");
}
{
 const f=fixture(),h=hash(100),n=nonce(4);let calls=0;
 const verifier=createSyntheticTurnstileVerifier({ledger:f.ledger,hostname:host,clock:f.now,siteverify:async()=>{calls++;return proofFor(f,n);}});
 assert.equal(await verifier({deviceHash:h,nonce:n,token:"synthetic"}),null);assert.equal(calls,0);
 assert.equal(f.ledger.issueChallenge(h,await hashText(n)).status,"ok");f.advance(CHALLENGE_TTL);
 assert.equal(await verifier({deviceHash:h,nonce:n,token:"synthetic"}),null);assert.equal(calls,0);
}
{
 for(const mutation of [{hostname:"wrong.invalid"},{action:"wrong"},{cdata:nonce(9)},{"error-codes":["invalid-input-response"]},{challenge_ts:"2025-01-01T00:00:00Z"},{success:false},{metadata:{ip:"synthetic"}}]){
   const f=fixture(),h=hash(100),n=nonce(4);let calls=0;
   assert.equal(f.ledger.issueChallenge(h,await hashText(n)).status,"ok");
   const verify=createSyntheticTurnstileVerifier({ledger:f.ledger,hostname:host,clock:f.now,siteverify:async()=>{calls++;return {...proofFor(f,n),...mutation};}});
   assert.equal(await verify({deviceHash:h,nonce:n,token:"synthetic"}),null);
   assert.equal(await verify({deviceHash:h,nonce:n,token:"synthetic"}),null);assert.equal(calls,1);
 }
}
{
 const f=fixture(),h=hash(100),n=nonce(4);let calls=0,resolve;
 assert.equal(f.ledger.issueChallenge(h,await hashText(n)).status,"ok");
 const verify=createSyntheticTurnstileVerifier({ledger:f.ledger,hostname:host,clock:f.now,siteverify:()=>{calls++;return new Promise(r=>resolve=r);}});
 const pending=verify({deviceHash:h,nonce:n,token:"synthetic"});while(calls===0)await new Promise(r=>setImmediate(r));
 assert.equal(await verify({deviceHash:h,nonce:n,token:"synthetic"}),null);assert.equal(calls,1);
 assert.equal(f.ledger.revoke(h),"ok");resolve(proofFor(f,n));const p=await pending;assert.ok(p);
 assert.equal(f.ledger.enroll(h,p),"unauthorized");
}
{
 const f=fixture(),h=hash(100),n=nonce(4);let calls=0;
 assert.equal(f.ledger.issueChallenge(h,await hashText(n)).status,"ok");
 const verify=createSyntheticTurnstileVerifier({ledger:f.ledger,hostname:host,clock:f.now,siteverify:async()=>{calls++;f.advance(CHALLENGE_TTL);return proofFor(f,n);}});
 assert.equal(await verify({deviceHash:h,nonce:n,token:"synthetic"}),null);
 assert.equal(await verify({deviceHash:h,nonce:n,token:"synthetic"}),null);assert.equal(calls,1);
}
{
 const f=fixture(),old=token(1),next=token(2),n=nonce(3);let checks=0,calls=0;
 const oldHash=await hashText(old),newHash=await hashText(next);
 const verifier=createSyntheticTurnstileVerifier({ledger:f.ledger,hostname:host,clock:f.now,siteverify:async tok=>{checks++;assert.equal(tok,"synthetic");return proofFor(f,n);}});
 const provider=async inputs=>{calls++;assert.deepEqual(Object.keys(inputs).sort(),["facts","style","topic"]);return topicFor("rir").supplements[0]};
 const req=(b,bearer=old,headers={})=>new Request("https://lab.invalid/v1/public-coach",{method:"POST",headers:{"Content-Type":"application/json","Authorization":"Bearer "+bearer,...headers},body:JSON.stringify({consent:CONSENT,...b})});
 const challenge={action:"challenge",optInConfirmed:true},enroll={action:"enroll",optInConfirmed:true,challengeNonce:n,challengeToken:"synthetic"};
 const off=createPublicHandler({ledger:f.ledger,challengeVerifier:verifier,provider,reserveFor:()=>100,nonceFactory:()=>n});
 assert.equal((await off(req(challenge))).status,503);assert.equal(checks,0);
 const on=createPublicHandler({ledger:f.ledger,flags:{enabled:true,freeConfirmed:true,enrollment:true,inference:true},challengeVerifier:verifier,provider,reserveFor:()=>100,nonceFactory:()=>n});
 assert.equal((await on(req({...challenge,optInConfirmed:false}))).status,400);
 const issued=await on(req(challenge));assert.equal(issued.status,200);assert.deepEqual(await issued.json(),{nonce:n,action:ACTION,expiresAt:f.now()+CHALLENGE_TTL});
 assert.equal((await on(req(enroll,next))).status,401);assert.equal(checks,0);
 assert.equal((await on(req(enroll))).status,200);assert.equal(checks,1);
 assert.equal((await on(req(enroll))).status,401);assert.equal(checks,1);
 const ask={action:"ask",requestId:"11111111-2222-4333-8444-555555555555",topic:"rir",style:"Mentor",facts:null,previewConfirmed:true};
 assert.equal((await on(req(ask))).status,200);assert.equal(calls,1);
 const before=f.adapter.run("SELECT expires,last_at FROM coach_device WHERE hash=?",oldHash)[0];
 assert.equal((await on(req({action:"rotate",optInConfirmed:true},old,{"x-coach-rotate-token":next}))).status,200);
 assert.deepEqual(f.adapter.run("SELECT expires,last_at FROM coach_device WHERE hash=?",newHash)[0],before);
 assert.equal((await on(req(ask))).status,401);assert.equal((await on(req(ask,next))).status,409);
 assert.equal((await on(req({...ask,requestId:"11111111-2222-4333-8444-555555555556"},next))).status,429);
 f.advance(60_000);assert.equal((await on(req({...ask,requestId:"11111111-2222-4333-8444-555555555556"},next))).status,200);
 f.advance(60_000);assert.equal((await on(req({...ask,requestId:"11111111-2222-4333-8444-555555555557"},next))).status,200);
 f.advance(60_000);assert.equal((await on(req({...ask,requestId:"11111111-2222-4333-8444-555555555558"},next))).status,429);assert.equal(calls,3);
 assert.deepEqual(f.adapter.run("SELECT hash,requests FROM coach_usage").map(r=>[r.hash,r.requests]),[[newHash,3]]);
 assert.equal(f.adapter.run("SELECT requests,neurons FROM coach_daily")[0].requests,3);
 assert.equal(f.adapter.run("SELECT COUNT(*) AS n FROM coach_nonce WHERE hash=?",newHash)[0].n,3);
 assert.equal((await off(req({action:"revoke"},next))).status,200);
 assert.equal(f.ledger.verify(oldHash),"unauthorized");assert.equal(f.ledger.verify(newHash),"unauthorized");
 const dump=JSON.stringify(f.adapter.run("SELECT * FROM coach_revoked"));assert.ok(!dump.includes(old)&&!dump.includes(next)&&!dump.includes(n));
}
console.log("PASS: real SQLite mock transactions, anonymous challenge issuance/claim/replay/expiry, no retry, rate ceilings, revoke race and rotation preserves quota/nonces/cooldown");
