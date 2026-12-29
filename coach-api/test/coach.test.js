const test = require('node:test');
const assert = require('node:assert/strict');
const { createHash } = require('node:crypto');
const { createHandler, authorized, validAnswer } = require('../api/coach');
const token = 'gym_owner_' + 'X'.repeat(43);
const fingerprint = createHash('sha256').update(token).digest('hex');
const env = { COACH_OWNER_TOKEN_SHA256: fingerprint, COACH_CLOUD_TEST_ENABLED: 'true', COACH_GEMINI_FREE_CONFIRMED: 'true',
    AI_BASE_URL: 'https://generativelanguage.googleapis.com/v1beta/openai', AI_MODEL: 'gemini-fixture', AI_API_KEY: 'test-only' };
const facts = { efforts: [{exercise: 'Bankdrücken', sets:[{loadKg:60, reps:8}]}],
    repetitionsDelta: null, painStop: false, truncated: false };
const body = { question:'Fasse meine Trainingseinheiten zusammen. Zeitraum: Zuletzt.', facts, style:'Mentor' };
const call = async (handler, payload, bearer = token, method = 'POST') => {
    const res = { code: 0, headers: {}, setHeader(k,v){this.headers[k]=v;}, status(n){this.code=n;return this;}, json(x){this.data=x;return this;} };
    await handler({method, headers:{authorization: 'Bearer ' + bearer}, body:payload},res);
    return res;
};
const forbidden = () => { throw new Error('provider called unexpectedly'); };
test('fingerprint alone, old shared token and missing credential fail closed', async () => {
    assert.equal(authorized('Bearer ' + fingerprint, fingerprint), false);
    const handler = createHandler(env, forbidden);
    assert.equal((await call(handler, body, fingerprint)).code, 401);
    assert.equal((await call(handler, body, 'old-app-key')).code, 401);
    assert.equal((await call(createHandler({},forbidden),body)).code,401);
});
test('verification has no model call; disabled flag fails closed',async () => {
    const res = await call(createHandler(env, forbidden),{verify:true});
    assert.equal(res.code,200); assert.deepEqual(res.data,{authorized:true});
    assert.equal(res.headers['Cache-Control'],'no-store');
    assert.equal((await call(createHandler({...env,COACH_CLOUD_TEST_ENABLED:'false'},forbidden),{verify:true})).code,503);
    assert.equal((await call(createHandler(env,forbidden),body,token,'GET')).code,405);
});
test('free text, pain, unknown facts or verify with additional data are rejected',async () => {
    const handler=createHandler(env, forbidden);
    for(const invalid of [{...body,question:'private note'}, {...body,facts:{...facts,painStop:true}},
        {...body,facts:{...facts,weight:75}}, {...body,other:'value'}, {verify:true,facts}]) {
        assert.equal((await call(handler,invalid)).code,400);
    }
});
test('provider success preserves contract and rejects invented numbers',async () => {
    let calls=0;
    const handler=createHandler(env,async(url,request)=>{
        calls++; assert.equal(url,env.AI_BASE_URL+'/chat/completions');
        assert.equal(request.headers.Authorization,'Bearer test-only');
        assert.equal(request.redirect,'error');
        return {ok:true,status:200,json:async()=>({choices:[{message:{content:'Die erfassten Sätze mit 60 kg sind deine Grundlage.'}}]})};
    });
    const res=await call(handler,body);
    assert.equal(res.code,200); assert.equal(calls,1);
    assert.equal(validAnswer('Versuche 80 kg.', facts),false);
});
test('quota and provider errors are bounded and non-disclosing',async () => {
    assert.equal((await call(createHandler(env,async()=>({ok:false,status:429})),body)).code,429);
    assert.equal((await call(createHandler(env,async()=>({ok:false,status:402})),body)).code,502);
    assert.equal((await call(createHandler({...env,AI_BASE_URL:'https://example.invalid'},forbidden),body)).code,503);
});
