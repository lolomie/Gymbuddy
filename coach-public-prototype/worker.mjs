import { DurableObject } from 'cloudflare:workers';
import { CoachLedger } from './ledger.mjs';
import { createPublicHandler } from './handler.mjs';
import { createLockedNativeAdapter } from './native.mjs';
// No provisioned service, no live provider, no Turnstile binding, no model call. Intentional compile-time lock.
const PUBLIC_RELEASE_AUTHORIZED = false;
export class CoachQuota extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.ledger = new CoachLedger({
      run: (sql, ...args) => ctx.storage.sql.exec(sql, ...args).toArray(),
      tx: fn => ctx.storage.transactionSync(fn),
    });
  }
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
    return createPublicHandler({
      ledger: {enroll:(...a)=>stub.enroll(...a),verify:(...a)=>stub.verify(...a),claim:(...a)=>stub.claim(...a),revoke:(...a)=>stub.revoke(...a)},
      flags:{enabled:PUBLIC_RELEASE_AUTHORIZED&&env.PUBLIC_COACH_ENABLED==='true', freeConfirmed:PUBLIC_RELEASE_AUTHORIZED&&env.PUBLIC_FREE_CONFIRMED==='true', enrollment:false, inference:false},
      challengeVerifier:null, provider:native?.provider??null, reserveFor:native?.reserveFor??null,
    })(req);
  },
};
