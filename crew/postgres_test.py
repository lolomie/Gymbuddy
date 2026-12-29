"""Local PostgreSQL integration test of the existing beta contract (synthetic only).
Install pgserver==0.1.4 as a development dependency. No remote DSN accepted.
"""
import os
import socket
import subprocess
import tempfile
import time
import unittest
from unittest.mock import patch
from pathlib import Path
import pgserver
import psycopg
import server
import test_server

class PostgresCrewTests(test_server.CrewTests):
    @classmethod
    def setUpClass(cls):
        cls.temp=tempfile.TemporaryDirectory()
        cls.addClassCleanup(cls.temp.cleanup)
        data=Path(cls.temp.name)/'postgres'
        binaries=Path(pgserver.__file__).parent/'pginstall'/'bin'
        subprocess.run([str(binaries/'initdb'),'-D',str(data),'--auth=trust',
                        '--no-locale','--encoding=UTF8','-U','crew_test'],check=True,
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
        cls.dsn=f'postgresql://crew_test@127.0.0.1:{port}/postgres'
        for _ in range(100):
            try:
                with psycopg.connect(cls.dsn):pass
                break
            except psycopg.OperationalError:
                if proc.poll() is not None:break
                time.sleep(.05)
        else:
            raise RuntimeError('Local PostgreSQL not ready')
        if proc.poll() is not None:
            logs.seek(0)
            raise RuntimeError(logs.read())
    def test_scheduled_sql_expiry(self):
        a,b=map(test_server.login,'AB')
        test_server.connect(a,b)
        post=test_server.call(a,'publish',kind='snap',other=test_server.pid(b),image=test_server.photo(),mediaConsent=server.MEDIA_CONSENT_VERSION)['id']
        with server.tx() as db:
            db.execute('update post set expires=0 where id=?',(post,))
        scheduler_dsn=self.dsn.replace('crew_test@','crew_scheduler@')
        with psycopg.connect(self.dsn) as db:
            db.execute('grant usage on schema gymcrew to crew_scheduler')
            db.execute('grant execute on function gymcrew.purge_expired() to crew_scheduler')
        with psycopg.connect(scheduler_dsn) as db:
            db.execute('select gymcrew.purge_expired()')
        with self.assertRaises(psycopg.errors.InsufficientPrivilege):
            with psycopg.connect(scheduler_dsn) as db:
                db.execute('select * from gymcrew.person')

        with server.tx() as db:
            self.assertIsNone(db.execute('select 1 from media where post=?',(post,)).fetchone())
            self.assertIsNone(db.execute('select 1 from recipient where post=?',(post,)).fetchone())
    def setUp(self):
        # A non-admin API role and pre-created private schema mirror deployment.
        with psycopg.connect(self.dsn) as db:
            db.execute('drop schema if exists gymcrew cascade')
            db.execute('drop role if exists crew_api')
            db.execute('drop role if exists crew_scheduler')
            db.execute('create role crew_scheduler login')
            db.execute('create role crew_api login')
            db.execute('create schema gymcrew authorization crew_api')
        api_dsn=self.dsn.replace('crew_test@','crew_api@')
        env=patch.dict(os.environ,CREW_PG_DSN=api_dsn,CREW_ENABLED='1',CREW_MEDIA_ENABLED='1')
        env.start()
        self.addCleanup(env.stop)
        server.init()

if __name__=='__main__':
    unittest.main(verbosity=2)
