"""Synthetic local integration tests; creates a new ephemeral loopback PostgreSQL, never accepts remote DSNs.
Dev-only deps: pgserver==0.1.4 and psycopg[binary]==3.3.11.
"""
from pathlib import Path
import concurrent.futures
import hashlib
import os
import socket
import subprocess
import tempfile
import time
import unittest
import uuid
import pgserver
import psycopg

HERE=Path(__file__).parent
VERSION='coach-cloud-v1'
def fp(): return hashlib.sha256(uuid.uuid4().bytes).hexdigest()

class DatabaseTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.temp=tempfile.TemporaryDirectory(prefix='coach-db-synthetic-')
        cls.addClassCleanup(cls.temp.cleanup)
        data=Path(cls.temp.name)/'pg'
        binaries=Path(pgserver.__file__).parent/'pginstall'/'bin'
        subprocess.run([str(binaries/'initdb'),'-D',str(data),'--auth=trust',
                        '--no-locale','--encoding=UTF8','-U','coach_test'],check=True,
                       stdout=subprocess.DEVNULL)
        with socket.socket() as sock:
            sock.bind(('127.0.0.1',0))
            port=sock.getsockname()[1]
        logs=(Path(cls.temp.name)/'postgres.log').open('w+')
        cls.addClassCleanup(logs.close)
        proc=subprocess.Popen([str(binaries/'postgres'),'-D',str(data),'-h','127.0.0.1',
                               '-p',str(port),'-k',''],stdout=logs,stderr=logs)
        def stop():
            proc.terminate()
            proc.wait(timeout=10)
        cls.addClassCleanup(stop)
        cls.dsn=f'postgresql://coach_test@127.0.0.1:{port}/postgres'
        cls.api_dsn=cls.dsn.replace('coach_test@','coach_beta_api@')
        for _ in range(100):
            try:
                with psycopg.connect(cls.dsn): pass
                break
            except psycopg.OperationalError:
                if proc.poll() is not None: break
                time.sleep(.05)
        else: raise RuntimeError('Local PostgreSQL not ready')
        if proc.poll() is not None:
            logs.seek(0)
            raise RuntimeError(logs.read())
        with psycopg.connect(cls.dsn,autocommit=True) as db:
            db.execute("CREATE ROLE anon LOGIN; CREATE ROLE authenticated LOGIN; CREATE ROLE crew_api LOGIN; CREATE SCHEMA gymcrew AUTHORIZATION crew_api; SET ROLE crew_api; CREATE TABLE gymcrew.private_test (v text); INSERT INTO gymcrew.private_test VALUES ('synthetic'); RESET ROLE; REVOKE ALL ON SCHEMA gymcrew FROM PUBLIC")
            db.execute((HERE/'schema.postgres.sql').read_text())
            db.execute((HERE/'migration.conversation-v2.sql').read_text())
            db.execute('ALTER ROLE coach_beta_api LOGIN')

    def setUp(self):
        self.admin('TRUNCATE gymcoach.device_budget,gymcoach.day_budget,gymcoach.device,gymcoach.invite')

    def admin(self,sql,args=(),one=False):
        with psycopg.connect(self.dsn,autocommit=True) as db:
            r=db.execute(sql,args)
            return r.fetchone()[0] if one else None

    def val(self,name,args):
        q = {'enroll':'SELECT gymcoach.enroll_device(%s,%s,%s)',
             'verify':'SELECT gymcoach.verify_device(%s,%s)',
             'claim':'SELECT gymcoach.claim_request(%s,%s)',
             'revoke':'SELECT gymcoach.revoke_device(%s)'}[name]
        with psycopg.connect(self.api_dsn,autocommit=True) as db:
            return db.execute(q,args).fetchone()[0]

    def give_invite(self, invite=None):
        inv=invite or fp()
        self.admin("INSERT INTO gymcoach.invite(invite_hash,expires_at) VALUES (%s,clock_timestamp()+interval '1 day')",(inv,))
        return inv

    def enroll(self):
        i,d=self.give_invite(),fp()
        self.assertEqual(self.val('enroll',(d,i,VERSION)),'ok')
        return d,i

    def test_hash_invite_one_time_and_consent(self):
        d,i=fp(),self.give_invite()
        self.assertEqual(self.val('enroll',(d,i,'bad')),'unauthorized')
        self.assertEqual(self.val('enroll',(d,fp(),VERSION)),'unauthorized')
        self.assertFalse(self.val('verify',(d,VERSION)))
        self.assertEqual(self.val('claim',(d,VERSION)),'unauthorized')
        self.assertEqual(self.val('enroll',(d,i,VERSION)),'ok')
        self.assertTrue(self.val('verify',(d,VERSION)))
        self.assertFalse(self.val('verify',(d,'bad')))
        self.assertEqual(self.val('enroll',(d,i,VERSION)),'ok') # network retry
        self.assertEqual(self.val('enroll',(fp(),i,VERSION)),'unauthorized')
        self.assertEqual(self.admin('SELECT count(*) FROM gymcoach.device',one=True),1)
        self.assertTrue(self.val('revoke',(d,)))
        self.assertFalse(self.val('verify',(d,VERSION)))
        self.assertEqual(self.val('enroll',(d,i,VERSION)),'unauthorized') # spent invite cannot reactivate
        self.assertEqual(self.val('claim',(d,VERSION)),'unauthorized')

    def test_v2_enrollment_separate_consent_and_shared_quota(self):
        d,i=self.enroll()
        v2='coach-cloud-v2'
        self.assertFalse(self.val('verify',(d,v2)))
        self.assertEqual(self.val('claim',(d,v2)),'unauthorized')
        self.assertEqual(self.val('enroll',(d,self.give_invite(),v2)),'unauthorized')
        e,j=fp(),self.give_invite()
        self.assertEqual(self.val('enroll',(e,j,v2)),'ok')
        self.assertEqual(self.val('enroll',(e,j,v2)),'ok')
        self.assertFalse(self.val('verify',(e,VERSION)))
        self.assertEqual(self.val('claim',(e,VERSION)),'unauthorized')
        self.assertEqual(self.val('claim',(e,v2)),'ok')
        self.assertEqual(self.val('claim',(d,VERSION)),'ok')
        self.assertEqual(self.admin('SELECT requests FROM gymcoach.day_budget',one=True),2)
        self.assertTrue(self.val('revoke',(e,)))
        self.assertEqual(self.val('claim',(e,v2)),'unauthorized')

    def test_concurrent_one_invite(self):
        i=self.give_invite()
        devices=[fp() for _ in range(12)]
        with concurrent.futures.ThreadPoolExecutor(max_workers=12) as ex:
            outcomes=list(ex.map(lambda d:self.val('enroll',(d,i,VERSION)),devices))
        self.assertEqual(outcomes.count('ok'),1)
        self.assertEqual(outcomes.count('unauthorized'),11)
        self.assertEqual(self.admin('SELECT count(*) FROM gymcoach.device',one=True),1)

    def test_per_device_limit_is_atomic_and_durable(self):
        d,_=self.enroll()
        with concurrent.futures.ThreadPoolExecutor(max_workers=10) as ex:
            outcomes=list(ex.map(lambda _:self.val('claim',(d,VERSION)),range(10)))
        self.assertEqual(outcomes.count('ok'),1)
        self.assertEqual(outcomes.count('rate_limited'),9)
        self.assertEqual(self.admin('SELECT requests FROM gymcoach.day_budget',one=True),1)
        for _ in range(2):
            self.admin("UPDATE gymcoach.device_budget SET last_at=clock_timestamp()-interval '61 seconds' WHERE device_hash=%s",(d,))
            self.assertEqual(self.val('claim',(d,VERSION)),'ok')
        self.admin("UPDATE gymcoach.device_budget SET last_at=clock_timestamp()-interval '61 seconds' WHERE device_hash=%s",(d,))
        self.assertEqual(self.val('claim',(d,VERSION)),'rate_limited')
        self.assertEqual(self.admin('SELECT requests FROM gymcoach.day_budget',one=True),3)

    def test_account_global_limit_concurrent_and_no_overrun(self):
        users=[self.enroll()[0] for _ in range(12)]
        self.admin("INSERT INTO gymcoach.day_budget(utc_day,requests) VALUES((clock_timestamp() AT TIME ZONE 'UTC')::date,95)")
        with concurrent.futures.ThreadPoolExecutor(max_workers=12) as ex:
            outcomes=list(ex.map(lambda d:self.val('claim',(d,VERSION)),users))
        self.assertEqual(outcomes.count('ok'),5)
        self.assertEqual(outcomes.count('rate_limited'),7)
        self.assertEqual(self.admin('SELECT requests FROM gymcoach.day_budget',one=True),100)
        self.assertEqual(self.admin('SELECT count(*) FROM gymcoach.device_budget',one=True),5)
        self.assertEqual(self.val('claim',(self.enroll()[0],VERSION)),'rate_limited')

    def test_expiry_and_purge(self):
        d,i=self.enroll()
        self.assertEqual(self.val('claim',(d,VERSION)),'ok')
        self.admin("UPDATE gymcoach.device SET enrolled_at=clock_timestamp()-interval '2 days',expires_at=clock_timestamp()-interval '1 day' WHERE device_hash=%s",(d,))
        self.admin("UPDATE gymcoach.invite SET created_at=clock_timestamp()-interval '2 days',expires_at=clock_timestamp()-interval '1 day' WHERE invite_hash=%s",(i,))
        self.assertFalse(self.val('verify',(d,VERSION)))
        self.assertEqual(self.val('claim',(d,VERSION)),'unauthorized')
        self.assertEqual(self.val('enroll',(fp(),i,VERSION)),'unauthorized')
        self.admin("UPDATE gymcoach.day_budget SET utc_day=(clock_timestamp() AT TIME ZONE 'UTC')::date-1")
        self.admin("UPDATE gymcoach.device_budget SET utc_day=(clock_timestamp() AT TIME ZONE 'UTC')::date-1")
        with psycopg.connect(self.dsn,autocommit=True) as db:
            db.execute((HERE/'purge.sql').read_text())
        for table in ('invite','device','day_budget','device_budget'):
            self.assertEqual(self.admin('SELECT count(*) FROM gymcoach.'+table,one=True),0)

    def test_no_public_access_or_cross_schema_grant(self):
        for role in ('anon','authenticated','crew_api'):
            with psycopg.connect(self.dsn.replace('coach_test@',role+'@'),autocommit=True) as conn:
                with self.assertRaises(psycopg.errors.InsufficientPrivilege):
                    conn.execute('SELECT * FROM gymcoach.device')
                with self.assertRaises(psycopg.errors.InsufficientPrivilege):
                    conn.execute('SELECT gymcoach.verify_device(%s,%s)',(fp(),VERSION))
        with psycopg.connect(self.api_dsn,autocommit=True) as db:
            with self.assertRaises(psycopg.errors.InsufficientPrivilege):
                db.execute("INSERT INTO gymcoach.invite(invite_hash,expires_at) VALUES(%s,clock_timestamp()+interval '1 day')",(fp(),))
            with self.assertRaises(psycopg.errors.InsufficientPrivilege):
                db.execute("SELECT * FROM gymcrew.private_test")
            with self.assertRaises(psycopg.errors.InsufficientPrivilege):
                db.execute("CREATE TABLE gymcoach.unauthorized (x integer)")
            row = db.execute("SELECT rolsuper,rolcreaterole,rolcreatedb,rolreplication,rolbypassrls FROM pg_roles WHERE rolname=current_user").fetchone()
            self.assertEqual(row,(False,False,False,False,False))

    def test_node_driver_integration_real_local_postgres(self):
        d,i=fp(),self.give_invite()
        # The test constructs a local-only injected Pool; production helper is deliberately locked to the
        # exact Supabase transaction-pooler origin and trusted CA.
        js="const assert = require('node:assert/strict'); const {Pool} = require('pg'); const {createStore} = require('./lib/beta-store'); (async()=>{let p=new Pool({connectionString:process.env.LOCAL_SYNTH_DSN}); try{const s=createStore(p),d=process.env.SYNTH_DEV,i=process.env.SYNTH_INVITE;assert.equal(await s.enroll(d,i,'coach-cloud-v1'),'ok');assert.equal(await s.verify(d,'coach-cloud-v1'),true);assert.equal(await s.claim(d,'coach-cloud-v1'),'ok');assert.equal(await s.claim(d,'coach-cloud-v1'),'rate_limited');assert.equal(await s.revoke(d),true);assert.equal(await s.verify(d,'coach-cloud-v1'),false);}finally{await p.end();}})().catch(()=>process.exit(1));"
        result=subprocess.run(['node','-e',js],cwd=HERE.parent,env={**os.environ,'LOCAL_SYNTH_DSN':self.api_dsn,'SYNTH_DEV':d,'SYNTH_INVITE':i})
        self.assertEqual(result.returncode,0)

if __name__=='__main__': unittest.main(verbosity=2)
