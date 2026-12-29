'use strict';
const fs = require('node:fs');
const path = require('node:path');
const PROJECT_REF = 'iewdnnllfhmikvjvxgei';

function connectionOptions(dsn) {
    if (typeof dsn !== 'string' || dsn.length > 4096) throw Error('beta_db_unconfigured');
    let u;
    try { u = new URL(dsn); } catch { throw Error('beta_db_unconfigured'); }
    // A dedicated restricted role in the deployed CREW Supabase instance. Never reuse crew/admin credentials.
    // Avoid pg connectionString parsing because sslmode could override the trusted CA configuration.
    if (u.protocol !== 'postgresql:' || !/^aws-[0-9]+-[a-z0-9-]+\.pooler\.supabase\.com$/.test(u.hostname) ||
        u.port !== '6543' || u.pathname !== '/postgres' || u.username !== 'coach_beta_api.'+PROJECT_REF ||
        !u.password || u.hash || Array.from(u.searchParams.keys()).some(k=>k !== 'sslmode') ||
        u.searchParams.getAll('sslmode').length > 1 ||
        (u.searchParams.has('sslmode') && u.searchParams.get('sslmode') !== 'verify-full')) {
        throw Error('beta_db_unconfigured');
    }
    let pwd;
    try { pwd=decodeURIComponent(u.password); } catch { throw Error('beta_db_unconfigured'); }
    if (pwd.length < 24 || pwd.length > 512 || /[\u0000-\u001f]/u.test(pwd)) throw Error('beta_db_unconfigured');
    return {
        host:u.hostname,port:6543,user:u.username,password:pwd,database:'postgres',
        ssl:{ca:fs.readFileSync(path.join(__dirname,'../db/supabase-root-ca.crt'),'utf8'),rejectUnauthorized:true},
        connectionTimeoutMillis:1500,query_timeout:1500,idleTimeoutMillis:10000,max:2,
        allowExitOnIdle:true,
    };
}

function createStore(pool) {
    // Each function runs in a single transaction on the transaction pooler. No named prepared statements.
    async function value(sql,args) {
        const result=await pool.query({text:sql,values:args});
        if (!result || result.rows.length !== 1 || !Object.hasOwn(result.rows[0],'value'))
            throw Error('beta_db_bad_result');
        return result.rows[0].value;
    }
    return {
        enroll:(dev,invite,consent)=>value('SELECT gymcoach.enroll_device($1,$2,$3) AS value',[dev,invite,consent]),
        verify:(dev,consent)=>value('SELECT gymcoach.verify_device($1,$2) AS value',[dev,consent]),
        claim:(dev,consent)=>value('SELECT gymcoach.claim_request($1,$2) AS value',[dev,consent]),
        revoke:(dev)=>value('SELECT gymcoach.revoke_device($1) AS value',[dev]),
    };
}

function createPostgresStore(env) {
    const options=connectionOptions(env.COACH_BETA_PG_DSN);
    // The dependency loads only when the beta's configured DB is first needed. No owner-path change.
    const {Pool}=require('pg');
    const pool=new Pool(options);
    pool.on('error',()=>{}); // never expose DSN/SQL errors or credentials to clients or logs
    return createStore(pool);
}
module.exports={createPostgresStore,createStore,connectionOptions};
