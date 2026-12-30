// TEST ONLY: isolated workerd/lab, one controlled RIR inference simulation.
import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import os from "node:os";
import {randomBytes,randomUUID} from "node:crypto";
import {spawn} from "node:child_process";
import {Miniflare,convertV4MiniflareOptions} from "miniflare";

const [modulesRootArg, projectDir, mode, hostNamespace]=process.argv.slice(2);
const modulesRoot=path.resolve(modulesRootArg);
assert.ok(mode==="jvm" || mode==="node-smoke");
if(mode==="jvm"){
  assert.equal(Object.keys(os.networkInterfaces()).join(","),"lo","require isolated loopback namespace");
  assert.notEqual(fs.readlinkSync("/proc/self/ns/net"),hostNamespace);
}
const token="gym_public_"+randomBytes(32).toString("base64url");
const files=["fixture-worker.mjs","worker.mjs","handler.mjs","anonymous-ledger.mjs","ledger.mjs","turnstile.mjs","native.mjs","catalog.mjs"];
const opts=convertV4MiniflareOptions({
  name:"gym-coach-local-wire-fixture", modulesRoot,
  modules:files.map(f=>({type:"ESModule",path:path.join(modulesRoot,f)})),
  compatibilityDate:"2026-12-17",host:"127.0.0.1",port:0,cf:false,telemetry:{enabled:false},logRequests:false,
  durableObjects:{COACH_QUOTA:{className:"CoachQuota",useSQLite:true}},
  bindings:{LOCAL_TEST_ONLY:"true",SYNTHETIC_TOKEN:token},
  outboundService:()=>new Response("network prohibited",{status:503}),
});
assert.equal(opts.workers.length,1);assert.equal(opts.workers[0].config.exports.CoachQuota.storage,"sqlite");
const mf=new Miniflare(opts);
let child;
try {
  const bind=await mf.ready;
  const url=new URL(bind);
  // Only accept the private loopback URL, no host/path supplied by the app.
  assert.equal(url.hostname,"127.0.0.1");
  const boot=await mf.dispatchFetch("http://127.0.0.1/__fixture_bootstrap",{method:"POST",headers:{authorization:"Bearer "+token}});
  assert.equal(boot.status,200);
  const counters=async()=>{
    const r=await mf.dispatchFetch("http://127.0.0.1/__fixture_counts",{headers:{authorization:"Bearer "+token}});
    assert.equal(r.status,200);return await r.json();
  };
  assert.deepEqual(await counters(),{wireCalls:0,providerCalls:0});
  console.log("SIMULATION - KEINE ECHTE ONLINE-KI · isolated local SQLite handler");
  if(mode==="node-smoke"){
    // Backend-only smoke, deliberately does not claim that Kotlin was compiled/executed.
    const id=randomUUID(), body={action:"ask",consent:"coach-cloud-public-v1",requestId:id,
      topic:"rir",style:"Mentor",facts:null,previewConfirmed:true};
    const request=(b,auth=token)=>fetch(new URL("/v1/public-coach",url),{
      method:"POST",headers:{"Content-Type":"application/json",...(auth?{Authorization:"Bearer "+auth}:{})},body:JSON.stringify(b),redirect:"error"});
    let r=await request(body,""); assert.equal(r.status,401);
    r=await request(body,"gym_public_"+randomBytes(32).toString("base64url"));assert.equal(r.status,401);
    r=await request({...body,personal:"synthetic prohibited"});assert.equal(r.status,400);
    r=await request(body);assert.equal(r.status,200);assert.equal(r.headers.get("x-gym-fixture"),"SIMULATION-NOT-ONLINE-AI");
    assert.equal((await r.json()).supplement,"RIR ist eine Schätzung, kein objektiver Messwert.");
    r=await request(body);assert.equal(r.status,409);
    r=await request({...body,requestId:randomUUID()});assert.equal(r.status,429);
  } else {
    const status=await new Promise((resolve,reject)=>{
      child=spawn("./gradlew",["--offline","--no-daemon",":app:testDebugUnitTest","--tests","de.gymos.PublicCoachWireContractTest"],{
        cwd:projectDir,stdio:"inherit",env:{...process.env,GYM_COACH_FIXTURE_URL:url.origin,GYM_COACH_FIXTURE_BEARER:token}
      });
      child.once("error",reject);child.once("exit",(code,signal)=>resolve(code??(signal?1:2)));
    });
    assert.equal(status,0,"actual Android JVM contract test failed");
  }
  assert.deepEqual(await counters(),{wireCalls:6,providerCalls:1});
  console.log(mode==="jvm"?"PASS Android JVM wire contract + actual workerd/SQLite + exactly one synthetic RIR":"PASS backend-only loopback smoke: auth, exact field rejection, RIR, replay, cooldown; exactly one synthetic provider call");
} finally {
  if(child && child.exitCode===null)child.kill();
  await mf.dispose();
}
