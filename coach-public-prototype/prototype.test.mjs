import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {CoachLedger,CONSENT,hashText,validBearer} from './ledger.mjs';
import {createPublicHandler} from './handler.mjs';
function fixture(time=Date.UTC(2026,0,1,1)){
  const db=new DatabaseSync(':memory:');let now=time;
  const adapter={run:(sql,...a)=>db.prepare(sql).all(...a),tx:fn=>{
    db.exec('BEGIN IMMEDIATE');try{const result=fn();db.exec('COMMIT');return result;}catch(e){db.exec('ROLLBACK');throw e;}
  }};
  return {db,adapter,ledger:new CoachLedger(adapter,()=>now),set:t=>now=t,advance:n=>now+=n,now:()=>now};
}
const hash=n=>n.toString(16).padStart(64,'0');
const proof=(f,h,n)=>({deviceHash:h,challengeHash:hash(n),expiresAt:f.now()+300000});
{
  const f=fixture(), h=hash(1001);assert.equal(f.ledger.enroll(h,proof(f,h,1)),'ok');
  assert.equal(f.ledger.enroll(hash(1002),proof(f,hash(1002),1)),'unauthorized');
  assert.equal(f.ledger.claim(h,hash(2001),50),'ok');
  assert.equal(f.ledger.claim(h,hash(2001),50),'duplicate');
  assert.equal(f.ledger.claim(h,hash(2002),50),'rate_limited');
  f.advance(60_000);assert.equal(f.ledger.claim(h,hash(2002),50),'ok');
  f.advance(60_000);assert.equal(f.ledger.claim(h,hash(2003),50),'ok');
  f.advance(60_000);assert.equal(f.ledger.claim(h,hash(2004),50),'rate_limited');
  assert.equal(f.ledger.revoke(h),'ok');assert.equal(f.ledger.verify(h),'unauthorized');
  assert.equal(f.ledger.claim(h,hash(2004),50),'unauthorized');
  assert.equal(f.ledger.enroll(h,proof(f,h,2)),'unauthorized');
  assert.equal(f.adapter.run('SELECT requests FROM coach_daily')[0].requests,3);
  assert.equal(f.adapter.run('SELECT COUNT(*) AS n FROM coach_device')[0].n,0);
}
{
  const f=fixture(), h=hash(1001);assert.equal(f.ledger.enroll(h,proof(f,h,1)),'ok');
  f.adapter.run('UPDATE coach_device SET last_at=? WHERE hash=?',Date.UTC(2026,0,1,23,59,49),h);
  f.set(Date.UTC(2026,0,2,0,0,0));assert.equal(f.ledger.claim(h,hash(2001),50),'rate_limited');
  f.advance(50_000);assert.equal(f.ledger.claim(h,hash(2001),50),'ok');
}
{
  const f=fixture();for(let i=1;i<=100;i++)assert.equal(f.ledger.enroll(hash(1000+i),proof(f,hash(1000+i),i)),'ok');
  const claimed=await Promise.all(Array.from({length:100},(_,i)=>Promise.resolve(f.ledger.claim(hash(1001+i),hash(2001+i),50))));
  assert.equal(claimed.filter(x=>x==='ok').length,100);
  f.advance(60_000);assert.equal(f.ledger.claim(hash(1001),hash(3000),50),'rate_limited');
  assert.equal(f.ledger.enroll(hash(9999),proof(f,hash(9999),101)),'rate_limited');
  assert.equal(f.adapter.run('SELECT requests,neurons FROM coach_daily')[0].requests,100);
}
{
  const f=fixture();for(let i=1;i<=81;i++)assert.equal(f.ledger.enroll(hash(1000+i),proof(f,hash(1000+i),i)),'ok');
  for(let i=1;i<=80;i++)assert.equal(f.ledger.claim(hash(1000+i),hash(2000+i),100),'ok');
  assert.equal(f.ledger.claim(hash(1081),hash(2081),100),'rate_limited');
  assert.equal(f.adapter.run('SELECT neurons FROM coach_daily')[0].neurons,8000);
}
{
  const f=fixture(),token='gym_public_'+Buffer.alloc(32,42).toString('base64url'),h=await hashText(token);
  const nonce=Buffer.alloc(32,33).toString('base64url');
  assert.equal(validBearer('Bearer '+token),token);assert.equal(validBearer('Bearer gym_beta_'+token.slice(11)),null);
  const req=b=>new Request('https://lab.invalid/v1/public-coach',{method:'POST',headers:{'Content-Type':'application/json','Authorization':'Bearer '+token},body:JSON.stringify({consent:CONSENT,...b})});
  let calls=0,challenges=0;
  const verifier=async p=>{challenges++;assert.equal(p.deviceHash,h);return {deviceHash:h,challengeHash:await hashText(p.nonce),expiresAt:f.now()+300000}};
  const provider=async inputs=>{calls++;assert.deepEqual(Object.keys(inputs).sort(),['facts','style','topic']);assert.equal(inputs.facts,null);throw Error('synthetic outage')};
  const enroll={action:'enroll',challengeToken:'synthetic-proof',challengeNonce:nonce,optInConfirmed:true};
  const off=createPublicHandler({ledger:f.ledger,provider,challengeVerifier:verifier,reserveFor:()=>50});
  assert.equal((await off(req(enroll))).status,503);assert.equal(challenges,0);
  const on=createPublicHandler({ledger:f.ledger,flags:{enabled:true,freeConfirmed:true,enrollment:true,inference:true},provider,challengeVerifier:verifier,reserveFor:()=>50});
  assert.equal((await on(req(enroll))).status,200);assert.equal(challenges,1);
  const ask={action:'ask',requestId:'11111111-2222-4333-8444-555555555555',topic:'rir',style:'Mentor',facts:null,previewConfirmed:true};
  assert.equal((await on(req({...ask,facts:{sessions:2}}))).status,400);
  assert.equal((await on(req({...ask,question:'private synthetic fixture'}))).status,400);
  assert.equal((await on(req({...ask,previewConfirmed:false}))).status,400);
  assert.equal(calls,0);
  assert.equal((await on(req(ask))).status,502);assert.equal(calls,1);
  assert.equal((await on(req(ask))).status,409);assert.equal(calls,1);
  assert.equal((await off(req({action:'revoke'}))).status,200);
  assert.equal((await on(req({...ask,requestId:'11111111-2222-4333-8444-555555555556'}))).status,401);
  assert.equal(calls,1);
  const dump=f.adapter.run('SELECT hash,expires FROM coach_revoked');
  assert.equal(dump[0].hash,h);assert.ok(!JSON.stringify(dump).includes(token));
  assert.equal(f.adapter.run('SELECT requests FROM coach_daily')[0].requests,1);
}
console.log('PASS: quota, UTC rollover, replay, enrollment limits, privacy, revoke and no provider retry');
