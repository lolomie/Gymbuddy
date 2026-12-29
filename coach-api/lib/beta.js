'use strict';
// Invite-gated, explicitly opted-in, pseudonymous beta. No client receives provider credentials.
const { createHash } = require('node:crypto');
const { createPostgresStore } = require('./beta-store');

const CONSENT = 'coach-cloud-v1';
const {V2, validConversationAsk} = require('./conversation');
const {MODEL,extractNative,nativePayload}=require('./cloudflare-native');
const {selectGroundedIntent,groundedPayload,groundedAnswer}=require('./grounded-intent');
const QUESTION = /^(Fasse meine Trainingseinheiten zusammen\.|Erkläre die Veränderung meiner Wiederholungsleistung\.)( Zeitraum: (Heute|Gestern|Woche|Vorwoche|Monat|Vormonat|Zuletzt)\.)?$/u;
const STYLES = new Set(['Beast','Strategist','Mentor','Mix']);
const numeric = /[+-]?\d+(?:[.,]\d+)?/g;
const badOutput = /\b(?:kg|kilo(?:gramm)?|lbs?|kalorien|kcal|medikament\w*|diagnos\w*|verletz\w*|schmerz\w*|krankh\w*|therapi\w*|heilung|ärzt\w*|arzt|supplement\w*|steroid\w*|protein\w*|ernährung\w*|dosier\w*|prognos\w*|garantier\w*|erhöhe|steigere|reduziere|nimm|trainiere|musst|befiehl)\b/iu;

const isObject = x => x !== null && typeof x === 'object' && !Array.isArray(x);
const keys = (value, wanted) => isObject(value) &&
    Object.keys(value).length === wanted.length && wanted.every(key => Object.hasOwn(value, key));
const fail = (res, code, error) => res.status(code).json({error});

function tokenHash(value, prefix) {
    if (typeof value !== 'string' || !value.startsWith(prefix)) return null;
    const encoded = value.slice(prefix.length);
    if (!/^[A-Za-z0-9_-]{43}$/.test(encoded)) return null;
    const raw = Buffer.from(encoded, 'base64url');
    if (raw.length !== 32 || raw.toString('base64url') !== encoded) return null;
    return createHash('sha256').update(value, 'ascii').digest('hex');
}
function deviceHash(header) {
    return typeof header === 'string' && header.startsWith('Bearer ')
        ? tokenHash(header.slice(7), 'gym_beta_') : null;
}
function inviteHash(invite) { return tokenHash(invite, 'gym_invite_'); }

function validAsk(body) {
    if (!keys(body,['mode','action','consent','question','style','facts']) ||
        body.mode !== 'beta' || body.action !== 'ask' || body.consent !== CONSENT ||
        typeof body.question !== 'string' || !QUESTION.test(body.question) ||
        typeof body.style !== 'string' || !STYLES.has(body.style)) return false;
    const f = body.facts;
    return keys(f,['sessions','workingSets','repetitionsDelta','truncated']) &&
        Number.isSafeInteger(f.sessions) && f.sessions >= 1 && f.sessions <= 366 &&
        Number.isSafeInteger(f.workingSets) && f.workingSets >= 1 && f.workingSets <= 20000 &&
        (f.repetitionsDelta === null || (Number.isSafeInteger(f.repetitionsDelta) &&
            Math.abs(f.repetitionsDelta) <= 180000)) && typeof f.truncated === 'boolean';
}

// Construct the entire provider request from validated fields, never serialize the inbound body.
// No identifiers, user notes, exercise names, exact dates, weights, measurements, images, or health details.
function providerPayload(body) {
    const f = body.facts;
    return nativePayload([
            {role:'system',content:
                'Du bist eine KI für allgemeine Trainingsstatistik, kein Trainer oder Arzt. ' +
                'Ordne die reduzierten Gesamtzahlen auf Deutsch kurz in höchstens drei Sätzen ein. ' +
                'Stil: ' + body.style + '. Keine personenbezogenen Angaben, keine Diagnosen, ' +
                'keine Gewichts-, Ernährungs-, Belastungs-, Erholungs- oder Trainingsvorgaben. ' +
                'Keine Prognosen, Ursachen, neuen Übungen oder erfundenen Zahlen. ' +
                'Nenne den Ausschnitt bei truncated=true. Bei delta=null fehlt ein Vergleich. ' +
                'Erfinde keinen Zusammenhang zwischen Sitzungen, Arbeitssätzen und Wiederholungen.'},
            {role:'user',content:JSON.stringify({
                question:body.question, sessions:f.sessions, workingSets:f.workingSets,
                repetitionsDelta:f.repetitionsDelta, truncated:f.truncated})},
        ],0.15);
}

function validAnswer(answer, facts) {
    if (typeof answer !== 'string' || !answer.trim() || answer.length > 1000 ||
        /[\p{Cc}<>]/u.test(answer.replace(/[\n\r\t]/g,'')) ||
        /(?:https?:|www\.|[\u200b-\u200f\u202a-\u202e\u2060-\u206f])/iu.test(answer) ||
        badOutput.test(answer)) return false;
    const supported = new Set([facts.sessions,facts.workingSets]);
    if (facts.repetitionsDelta !== null) supported.add(facts.repetitionsDelta);
    // Local numerical answer remains authoritative. Prevent invented numbers and scientific notation.
    if (/\d[eE][+-]?\d|\d\s*[%°]|\d[.,]\d|\d\s+\d/u.test(answer)) return false;
    return (answer.match(numeric) || []).every(value => supported.has(Number(value.replace(',','.'))));
}

function providerConfig(env) {
    // Build the URL from a fixed origin and an exact account-ID grammar; there is no arbitrary base/model input.
    if (env.COACH_BETA_FREE_CONFIRMED !== 'true' ||
        typeof env.COACH_CF_ACCOUNT_ID !== 'string' || !/^[0-9a-f]{32}$/.test(env.COACH_CF_ACCOUNT_ID) ||
        typeof env.COACH_CF_API_TOKEN !== 'string' || !/^[A-Za-z0-9_-]{20,200}$/.test(env.COACH_CF_API_TOKEN) ||
        (env.COACH_CF_MODEL !== undefined && env.COACH_CF_MODEL !== MODEL) ||
        env.COACH_CF_BASE_URL !== undefined) return null;
    return {
        url: 'https://api.cloudflare.com/client/v4/accounts/' + env.COACH_CF_ACCOUNT_ID + '/ai/run/'+MODEL,
        apiToken: env.COACH_CF_API_TOKEN,
    };
}

function createBetaHandler(env=process.env, provider=global.fetch, injectedStore=null) {
    let store = injectedStore;
    function database() {
        if (!store) store = createPostgresStore(env);
        return store;
    }
    return async function beta(body, req, res) {
        const hash = deviceHash(req.headers?.authorization);
        if (!hash) return fail(res,401,'unauthorized');
        if (!isObject(body) || body.mode !== 'beta' || ![CONSENT,V2].includes(body.consent) ||
            !['enroll','verify','ask','revoke'].includes(body.action)) return fail(res,400,'invalid_body');
        const action = body.action;
        const conversational = body.consent === V2;
        let grounded=null;
        if (action === 'enroll') {
            if (!keys(body,['mode','action','consent','invite']) || !inviteHash(body.invite))
                return fail(res,400,'invalid_body');
        } else if (action === 'ask') {
            if (!(conversational ? validConversationAsk(body) : validAsk(body))) return fail(res,400,conversational ? 'conversation_not_supported' : 'invalid_body');
            if(conversational&&!(grounded=selectGroundedIntent(body)))return fail(res,400,'conversation_not_supported');
        } else if (!keys(body,['mode','action','consent'])) {
            return fail(res,400,'invalid_body');
        }

        // Revocation remains available while inference or beta enrolment is disabled.
        if (action !== 'revoke' && env.COACH_BETA_ENABLED !== 'true') return fail(res,503,'beta_disabled');
        if (action !== 'revoke' && conversational && env.COACH_CONVERSATION_ENABLED !== 'true') return fail(res,503,'conversation_disabled');
        if (action !== 'revoke' && !conversational && env.COACH_V1_ENABLED !== 'true') return fail(res,503,'aggregate_beta_disabled');
        const config = action === 'revoke' ? null : providerConfig(env);
        if (action !== 'revoke' && !config) return fail(res,503,'provider_not_configured');
        const payload = action === 'ask' ? JSON.stringify(conversational ? groundedPayload(grounded,body.style) : providerPayload(body)) : null;
        if (payload !== null && Buffer.byteLength(payload,'utf8') > 2000) return fail(res,400,'invalid_body');
        try {
            const db = database();
            if (action === 'enroll') {
                const state = await db.enroll(hash,inviteHash(body.invite),body.consent);
                return state === 'ok' ? res.status(200).json({authorized:true}) : fail(res,401,'unauthorized');
            }
            if (action === 'verify') {
                return await db.verify(hash,body.consent) === true
                    ? res.status(200).json({authorized:true}) : fail(res,401,'unauthorized');
            }
            if (action === 'revoke') {
                if (await db.revoke(hash) !== true) return fail(res,503,'beta_unavailable');
                return res.status(200).json({revoked:true});
            }

            // Claim a durable quota slot atomically *before* one provider call. Failed, timed-out or
            // ambiguous calls still consume their slot. Never retry or refund, even on provider errors.
            const state = await db.claim(hash,body.consent);
            if (state === 'unauthorized') return fail(res,401,'unauthorized');
            if (state === 'rate_limited') return fail(res,429,'rate_limited');
            if (state !== 'ok') return fail(res,503,'beta_unavailable');
        } catch (_) {
            return fail(res,503,'beta_unavailable');
        }

        const controller = new AbortController();
        const timer = setTimeout(()=>controller.abort(),3900);
        try {
            const response = await provider(config.url,{
                method:'POST', redirect:'error', signal:controller.signal,
                headers:{'Content-Type':'application/json','Authorization':'Bearer '+config.apiToken,'Cache-Control':'no-store'},
                body:payload,
            });
            if (response.status === 429) return fail(res,429,'rate_limited');
            if (!response.ok) return fail(res,502,'provider_error');
            const data = await response.json();
            const answer=extractNative(data,{allowObservedPreviewLabel:env.VERCEL_ENV==="preview"&&env.COACH_ACCEPT_OBSERVED_MODEL_LABEL==="true"});
            if(conversational){const verified=groundedAnswer(answer,grounded);return verified===null?fail(res,502,'invalid_provider_answer'):res.status(200).json({answer:verified});}
            if(!validAnswer(answer,body.facts))return fail(res,502,'invalid_provider_answer');
            return res.status(200).json({answer:answer.trim()});
        } catch (_) {
            return fail(res,controller.signal.aborted ? 504 : 502,controller.signal.aborted ? 'timeout' : 'provider_error');
        } finally { clearTimeout(timer); }
    };
}

module.exports={ createBetaHandler, deviceHash, inviteHash, validAsk, validAnswer, providerPayload, providerConfig };
