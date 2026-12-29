import { DurableObject } from 'cloudflare:workers';
import { AnonymousCoachLedger } from './anonymous-ledger.mjs';
import { createLockedTurnstileVerifier } from './turnstile.mjs';
import { createPublicHandler } from './handler.mjs';
import { createLockedNativeAdapter } from './native.mjs';
// No provisioned service, no live provider, no Turnstile binding, no model call. Intentional compile-time lock.
const PUBLIC_RELEASE_AUTHORIZED = false;
export class CoachQuota extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.ledger = new AnonymousCoachLedger({
      run: (sql, ...args) => ctx.storage.sql.exec(sql, ...args).toArray(),
      tx: fn => ctx.storage.transactionSync(fn),
    });
  }
  issueChallenge(hash, nonce) { return this.ledger.issueChallenge(hash, nonce); }
  claimChallenge(hash, nonce) { return this.ledger.claimChallenge(hash, nonce); }
  rotate(oldHash, newHash) { return this.ledger.rotate(oldHash, newHash); }
  enroll(hash, proof) { return this.ledger.enroll(hash, proof); }
  verify(hash) { return this.ledger.verify(hash); }
  claim(hash, nonce, reserve) { return this.ledger.claim(hash, nonce, reserve); }
  revoke(hash) { return this.ledger.revoke(hash); }
  // No fetch route: access only via one internally bound Durable Object stub (RPC).
}
export default {
  async fetch(req, env) {
    if (!env.COACH_QUOTA) return new Response('{"error":"disabled"}', {status:503,headers:{'Content-Type':'application/json','Cache-Control':'no-store'}});
    const stub = env.COACH_QUOTA.get(env.COACH_QUOTA.idFromName('coach-account-global-v1'));
    const native=createLockedNativeAdapter(env);
    const ledger={enroll:(...a)=>stub.enroll(...a),verify:(...a)=>stub.verify(...a),claim:(...a)=>stub.claim(...a),revoke:(...a)=>stub.revoke(...a),issueChallenge:(...a)=>stub.issueChallenge(...a),claimChallenge:(...a)=>stub.claimChallenge(...a),rotate:(...a)=>stub.rotate(...a)};
    const challengeVerifier=createLockedTurnstileVerifier(env,ledger);
    return createPublicHandler({
      ledger,
      flags:{enabled:PUBLIC_RELEASE_AUTHORIZED&&env.PUBLIC_COACH_ENABLED==='true', freeConfirmed:PUBLIC_RELEASE_AUTHORIZED&&env.PUBLIC_FREE_CONFIRMED==='true', enrollment:false, inference:false},
      challengeVerifier, provider:native?.provider??null, reserveFor:native?.reserveFor??null,
    })(req);
  },
};
