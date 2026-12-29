export const CONSENT = "coach-cloud-public-v1";
export const LIMIT = Object.freeze({day:100, perDevice:3, cooldown:60_000, reserve:8000, enroll:100, live:9000});
const HASH=/^[a-f0-9]{64}$/;
const DAY=86_400_000, MAX_AGE=90*DAY;
const dayOf = ms => new Date(ms).toISOString().slice(0,10);
export class CoachLedger {
  constructor(adapter, clock=Date.now) {
    this.db=adapter; this.clock=clock;
    for(const stmt of [
      "CREATE TABLE IF NOT EXISTS coach_device (hash TEXT PRIMARY KEY, expires INTEGER NOT NULL, last_at INTEGER NOT NULL DEFAULT -1)",
      "CREATE TABLE IF NOT EXISTS coach_revoked (hash TEXT PRIMARY KEY, expires INTEGER NOT NULL)",
      "CREATE TABLE IF NOT EXISTS coach_challenge (hash TEXT PRIMARY KEY, expires INTEGER NOT NULL)",
      "CREATE TABLE IF NOT EXISTS coach_daily (day TEXT PRIMARY KEY, requests INTEGER NOT NULL CHECK(requests BETWEEN 0 AND 100), neurons INTEGER NOT NULL CHECK(neurons BETWEEN 0 AND 8000), enrolls INTEGER NOT NULL CHECK(enrolls BETWEEN 0 AND 100))",
      "CREATE TABLE IF NOT EXISTS coach_usage (hash TEXT NOT NULL, day TEXT NOT NULL, requests INTEGER NOT NULL CHECK(requests BETWEEN 1 AND 3), PRIMARY KEY(hash,day))",
      "CREATE TABLE IF NOT EXISTS coach_nonce (hash TEXT NOT NULL, nonce TEXT NOT NULL, expires INTEGER NOT NULL, PRIMARY KEY(hash,nonce))",
      "CREATE INDEX IF NOT EXISTS coach_device_exp ON coach_device(expires)",
      "CREATE INDEX IF NOT EXISTS coach_revoked_exp ON coach_revoked(expires)",
      "CREATE INDEX IF NOT EXISTS coach_challenge_exp ON coach_challenge(expires)",
      "CREATE INDEX IF NOT EXISTS coach_nonce_exp ON coach_nonce(expires)",
      "CREATE INDEX IF NOT EXISTS coach_usage_day ON coach_usage(day)"
    ]) this.db.run(stmt);
  }
  one(sql,...a){return this.db.run(sql,...a)[0]??null;}
  prune(t){
    const today=dayOf(t);
    for(const table of ["coach_device","coach_revoked","coach_challenge","coach_nonce"])
      this.db.run("DELETE FROM "+table+" WHERE expires<=?",t);
    this.db.run("DELETE FROM coach_usage WHERE day<?",today);
    this.db.run("DELETE FROM coach_daily WHERE day<?",today);
  }
  verify(hash){
    if(!HASH.test(hash))return "unauthorized";
    return this.one("SELECT 1 AS ok FROM coach_device WHERE hash=? AND expires>?",hash,this.clock())?"ok":"unauthorized";
  }
  enroll(hash,proof){
    if(!HASH.test(hash)||!proof||proof.deviceHash!==hash||!HASH.test(proof.challengeHash)||
       !Number.isSafeInteger(proof.expiresAt))return "unauthorized";
    return this.db.tx(()=>{
      const t=this.clock(), today=dayOf(t);
      this.prune(t);
      if(proof.expiresAt<=t||proof.expiresAt>t+300_000||
         this.one("SELECT 1 FROM coach_revoked WHERE hash=?",hash)||
         this.one("SELECT 1 FROM coach_challenge WHERE hash=?",proof.challengeHash))return "unauthorized";
      this.db.run("INSERT INTO coach_challenge(hash,expires) VALUES(?,?)",proof.challengeHash,proof.expiresAt);
      if(this.one("SELECT 1 FROM coach_device WHERE hash=?",hash))return "ok";
      this.db.run("INSERT OR IGNORE INTO coach_daily VALUES(?,0,0,0)",today);
      const daily=this.one("SELECT enrolls FROM coach_daily WHERE day=?",today);
      if(daily.enrolls>=LIMIT.enroll||this.one("SELECT COUNT(*) AS n FROM coach_device").n>=LIMIT.live)return "rate_limited";
      this.db.run("INSERT INTO coach_device(hash,expires,last_at) VALUES(?,?,-1)",hash,t+MAX_AGE);
      this.db.run("UPDATE coach_daily SET enrolls=enrolls+1 WHERE day=?",today);
      return "ok";
    });
  }
  claim(hash,nonce,reserve){
    if(!HASH.test(hash)||!HASH.test(nonce)||!Number.isSafeInteger(reserve)||reserve<1||reserve>100)
      return "unauthorized";
    return this.db.tx(()=>{
      const t=this.clock(), today=dayOf(t);
      this.prune(t);
      const device=this.one("SELECT last_at FROM coach_device WHERE hash=? AND expires>?",hash,t);
      if(!device)return "unauthorized";
      if(this.one("SELECT 1 FROM coach_nonce WHERE hash=? AND nonce=?",hash,nonce))return "duplicate";
      if(t%DAY>=DAY-LIMIT.cooldown||(device.last_at>=0&&t-device.last_at<LIMIT.cooldown))return "rate_limited";
      const use=this.one("SELECT requests FROM coach_usage WHERE hash=? AND day=?",hash,today);
      if((use?.requests??0)>=LIMIT.perDevice)return "rate_limited";
      this.db.run("INSERT OR IGNORE INTO coach_daily VALUES(?,0,0,0)",today);
      const global=this.one("SELECT requests,neurons FROM coach_daily WHERE day=?",today);
      if(global.requests>=LIMIT.day||global.neurons+reserve>LIMIT.reserve)return "rate_limited";
      this.db.run("UPDATE coach_daily SET requests=requests+1, neurons=neurons+? WHERE day=?",reserve,today);
      this.db.run("INSERT INTO coach_usage VALUES(?,?,1) ON CONFLICT(hash,day) DO UPDATE SET requests=requests+1",hash,today);
      this.db.run("UPDATE coach_device SET last_at=? WHERE hash=?",t,hash);
      this.db.run("INSERT INTO coach_nonce VALUES(?,?,?)",hash,nonce,t+2*DAY);
      return "ok";
    });
  }
  revoke(hash){
    if(!HASH.test(hash))return "unauthorized";
    return this.db.tx(()=>{
      const t=this.clock();this.prune(t);
      const row=this.one("SELECT 1 FROM coach_device WHERE hash=?",hash);
      if(row){
        this.db.run("DELETE FROM coach_device WHERE hash=?",hash);
        this.db.run("INSERT OR REPLACE INTO coach_revoked VALUES(?,?)",hash,t+DAY);
      }
      return "ok";
    });
  }
}
export const hashText = async s => Array.from(new Uint8Array(await crypto.subtle.digest("SHA-256",new TextEncoder().encode(s))),b=>b.toString(16).padStart(2,"0")).join("");
export function validBearer(header){
  const m=/^Bearer (gym_public_[A-Za-z0-9_-]{43})$/.exec(header??"");if(!m)return null;
  const text=m[1].slice(11);
  try {
    const bytes=atob(text.replace(/-/g,"+").replace(/_/g,"/")+"=");
    const canonical=btoa(bytes).replace(/\+/g,"-").replace(/\//g,"_").replace(/=+$/,"");
    return bytes.length===32&&canonical===text?m[1]:null;
  }catch{return null;}
}
