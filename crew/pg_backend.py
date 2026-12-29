"""Private PostgreSQL counterpart to the local SQLite beta.

Only server-side connections. Never expose the DSN in an Android build.
"""
import os
import sqlite3
from collections.abc import Mapping
from contextlib import contextmanager
from pathlib import Path
import psycopg

# Every operation shares the transaction lock, preserving the original
# single-writer semantics (quotas, one-time codes, membership and expiry).
LOCK=5831271065202701

class Row(Mapping):
    def __init__(self, names, values):
        self.names=names
        self.values=values
    def __getitem__(self,key):
        return self.values[key] if isinstance(key,int) else self.values[self.names.index(key)]
    def __iter__(self):return iter(self.names)
    def __len__(self):return len(self.names)

def rows(cursor):
    names=tuple(col.name for col in cursor.description or ())
    return lambda values:Row(names, values)

class Database:
    def __init__(self, connection):
        self.connection=connection
    def execute(self, query, params=()):
        # SQL comes only from the fixed backend statements; inputs are bound.
        query=query.replace('?', '%s').replace('rowid','seq').replace('instr(', 'strpos(')
        if 'insert or ignore into' in query:
            query=query.replace('insert or ignore into','insert into')+' on conflict do nothing'
        try:
            return self.connection.execute(query,params)
        except psycopg.IntegrityError:
            raise sqlite3.IntegrityError('invalid data') from None

def connect():
    dsn=os.environ['CREW_PG_DSN']
    options=dict(connect_timeout=8,row_factory=rows,prepare_threshold=None)
    if os.getenv('VERCEL'):
        # Never allow a hosted deployment to fall back to unverified TLS.
        options['sslmode']='verify-full'
        # Supabase's official project CA is not in ordinary OS trust stores.
        # Fail closed if the bundled provider CA is missing or rotated.
        options['sslrootcert']=str(Path(__file__).with_name('supabase-root-ca.crt'))
    return psycopg.connect(dsn,**options)

def init():
    with connect() as db:
        db.execute(Path(__file__).with_name('schema.postgres.sql').read_text(),prepare=False)

@contextmanager
def tx():
    with connect() as db:
        db.execute('set local search_path to gymcrew,pg_catalog')
        db.execute('set local lock_timeout to \'8s\'')
        db.execute('set local statement_timeout to \'10s\'')
        db.execute('select pg_advisory_xact_lock(%s)',(LOCK,))
        yield Database(db)
