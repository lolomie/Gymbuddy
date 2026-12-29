import {CoachLedger,LIMIT} from "./ledger.mjs";
const HASH=/^[a-f0-9]{64}$/;
export const CHALLENGE_TTL=300_000;
const DAY=86_400_000, dayOf=t=>new Date(t).toISOString().slice(0,10);
export class AnonymousCoachLedger extends CoachLedger {
  constructor(adapter,clock=Date.now){
    super(adapter,clock);
    for(const stmt of [
      "CREATE TABLE IF NOT EXISTS coach_pending_challenge (nonce_hash TEXT PRIMARY KEY, device_hash TEXT NOT NULL, issued INTEGER NOT NULL, expires INTEGER NOT NULL, state TEXT NOT NULL CHECK(state IN ('issued','claimed','spent')))",
      "CREATE INDEX IF NOT EXISTS coach_pending_exp ON coach_pending_challenge(expires)",
      "CREATE INDEX IF NOT EXISTS coach_pending_device ON coach_pending_challenge(device_hash)",
      "CREATE TABLE IF NOT EXISTS coach_issue_day (day TEXT PRIMARY KEY, starts INTEGER NOT NULL CHECK(starts BETWEEN 0 AND 300))",
      "CREATE TABLE IF NOT EXISTS coach_issue_usage (hash TEXT PRIMARY KEY, day TEXT NOT NULL, starts INTEGER NOT NULL CHECK(starts BETWEEN 1 AND 3), last_at INTEGER NOT NULL)",
      "CREATE INDEX IF NOT EXISTS coach_issue_last ON coach_issue_usage(last_at)"
    ])this.db.run(stmt);
  }
  prune(t){
    super.prune(t);
    this.db.run("DELETE FROM coach_pending_challenge WHERE expires<=?",t);
    this.db.run("DELETE FROM coach_issue_day WHERE day<?",dayOf(t));
    this.db.run("DELETE FROM coach_issue_usage WHERE last_at<=?",t-2*DAY);
  }
  issueChallenge(hash,nonceHash){
    if(!HASH.test(hash)||!HASH.test(nonceHash))return {status:"unauthorized"};
    return this.db.tx(()=>{
      const t=this.clock(),today=dayOf(t);this.prune(t);
      if(this.one("SELECT 1 FROM coach_revoked WHERE hash=?",hash)||this.one("SELECT 1 FROM coach_device WHERE hash=?",hash))return {status:"unauthorized"};
      if(this.one("SELECT 1 FROM coach_pending_challenge WHERE nonce_hash=?",nonceHash))return {status:"unauthorized"};
      if(this.one("SELECT 1 FROM coach_pending_challenge WHERE device_hash=? AND state='issued'",hash))return {status:"rate_limited"};
      const usage=this.one("SELECT day,starts,last_at FROM coach_issue_usage WHERE hash=?",hash);
      if(usage&&(t-usage.last_at<60_000||(usage.day===today&&usage.starts>=3)))return {status:"rate_limited"};
      this.db.run("INSERT OR IGNORE INTO coach_issue_day VALUES(?,0)",today);
      if(this.one("SELECT starts FROM coach_issue_day WHERE day=?",today).starts>=300)return {status:"rate_limited"};
      this.db.run("UPDATE coach_issue_day SET starts=starts+1 WHERE day=?",today);
      this.db.run("INSERT INTO coach_issue_usage VALUES(?,?,1,?) ON CONFLICT(hash) DO UPDATE SET day=excluded.day,starts=CASE WHEN coach_issue_usage.day=excluded.day THEN coach_issue_usage.starts+1 ELSE 1 END,last_at=excluded.last_at",hash,today,t);
      this.db.run("INSERT INTO coach_pending_challenge VALUES(?,?,?,?,'issued')",nonceHash,hash,t,t+CHALLENGE_TTL);
      return {status:"ok",expiresAt:t+CHALLENGE_TTL};
    });
  }
  claimChallenge(hash,nonceHash){
    if(!HASH.test(hash)||!HASH.test(nonceHash))return null;
    return this.db.tx(()=>{
      const t=this.clock();this.prune(t);
      const p=this.one("SELECT issued,expires FROM coach_pending_challenge WHERE nonce_hash=? AND device_hash=? AND state='issued' AND expires>?",nonceHash,hash,t);
      if(!p||this.one("SELECT 1 FROM coach_revoked WHERE hash=?",hash))return null;
      // Irreversible claim before any Siteverify call. A timeout/rejection is not refunded.
      this.db.run("UPDATE coach_pending_challenge SET state='claimed' WHERE nonce_hash=?",nonceHash);
      return {issuedAt:p.issued,expiresAt:p.expires};
    });
  }
  enroll(hash,proof){
    if(!HASH.test(hash)||!proof||proof.deviceHash!==hash||!HASH.test(proof.challengeHash)||!Number.isSafeInteger(proof.expiresAt))return "unauthorized";
    return this.db.tx(()=>{
      const t=this.clock(),today=dayOf(t);this.prune(t);
      const p=this.one("SELECT expires FROM coach_pending_challenge WHERE nonce_hash=? AND device_hash=? AND state='claimed' AND expires>?",proof.challengeHash,hash,t);
      if(!p||p.expires!==proof.expiresAt)return "unauthorized";
      this.db.run("UPDATE coach_pending_challenge SET state='spent' WHERE nonce_hash=?",proof.challengeHash);
      if(this.one("SELECT 1 FROM coach_revoked WHERE hash=?",hash)||this.one("SELECT 1 FROM coach_device WHERE hash=?",hash))return "unauthorized";
      this.db.run("INSERT OR IGNORE INTO coach_daily VALUES(?,0,0,0)",today);
      if(this.one("SELECT enrolls FROM coach_daily WHERE day=?",today).enrolls>=LIMIT.enroll||this.one("SELECT COUNT(*) AS n FROM coach_device").n>=LIMIT.live)return "rate_limited";
      this.db.run("INSERT INTO coach_device(hash,expires,last_at) VALUES(?,?,-1)",hash,t+90*DAY);
      this.db.run("UPDATE coach_daily SET enrolls=enrolls+1 WHERE day=?",today);
      return "ok";
    });
  }
  rotate(oldHash,newHash){
    if(!HASH.test(oldHash)||!HASH.test(newHash)||oldHash===newHash)return "unauthorized";
    return this.db.tx(()=>{
      const t=this.clock();this.prune(t);
      const old=this.one("SELECT expires,last_at FROM coach_device WHERE hash=? AND expires>?",oldHash,t);
      if(!old||["coach_device","coach_revoked","coach_usage","coach_nonce","coach_issue_usage"].some(table=>this.one("SELECT 1 FROM "+table+" WHERE hash=? LIMIT 1",newHash))||
         this.one("SELECT 1 FROM coach_pending_challenge WHERE device_hash=? LIMIT 1",newHash))return "unauthorized";
      this.db.run("INSERT INTO coach_device(hash,expires,last_at) VALUES(?,?,?)",newHash,old.expires,old.last_at);
      for(const table of ["coach_usage","coach_nonce","coach_issue_usage"])
        this.db.run("UPDATE "+table+" SET hash=? WHERE hash=?",newHash,oldHash);
      this.db.run("DELETE FROM coach_pending_challenge WHERE device_hash=?",oldHash);
      this.db.run("DELETE FROM coach_device WHERE hash=?",oldHash);
      this.db.run("INSERT OR REPLACE INTO coach_revoked VALUES(?,?)",oldHash,t+DAY);
      return "ok";
    });
  }
  revoke(hash){
    if(!HASH.test(hash))return "unauthorized";
    // Revoke pending challenges too, including installations that haven't finished enrollment.
    return this.db.tx(()=>{
      const t=this.clock();this.prune(t);
      const exists=this.one("SELECT 1 FROM coach_device WHERE hash=?",hash)||this.one("SELECT 1 FROM coach_pending_challenge WHERE device_hash=?",hash);
      if(exists){
        this.db.run("DELETE FROM coach_device WHERE hash=?",hash);
        this.db.run("DELETE FROM coach_pending_challenge WHERE device_hash=?",hash);
        this.db.run("INSERT OR REPLACE INTO coach_revoked VALUES(?,?)",hash,t+DAY);
      }
      return "ok";
    });
  }
}
