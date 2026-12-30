"""Disposable loopback contract fixture; never connect to a remote database."""
import os, sys, time
from pathlib import Path
from unittest.mock import patch
ROOT=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/'crew'))
import server
from fastapi.testclient import TestClient

def main():
    if os.getenv('VERCEL') or os.getenv('CREW_PG_DSN'):
        raise RuntimeError('Remote execution forbidden')
    root=Path(os.environ['CREW_CONTRACT_DIR']).resolve()
    db=(root/'fixture.sqlite').resolve()
    if not root.is_dir() or not root.name.startswith('gymos-crew-contract-') or db.exists():
        raise RuntimeError('Fresh disposable fixture directory required')
    env=dict(CREW_DB=str(db),CREW_ENABLED='1',CREW_USERNAME_ACCOUNTS='1',
             CREW_SELF_ENROLLMENT='0',CREW_MEDIA_ENABLED='0',CREW_RATE_PEPPER='ab'*32)
    os.environ.update(env)
    server.init()
    start=int(time.time())-5
    with patch.dict(os.environ,CREW_SELF_ENROLLMENT='1',CREW_ENROLLMENT_START_UTC=str(start),CREW_ENROLLMENT_END_UTC=str(start+900)):
        for i,name in enumerate(('alice','bobby','carol')):
            client=TestClient(server.app,client=(f'192.0.2.{10+i}',50000))
            result=client.post('/v1',json=dict(op='register',username=name,name=name.title(),password='Synthetic-Strong-Password!'))
            assert result.status_code==200
    assert os.environ['CREW_SELF_ENROLLMENT']=='0'
    with server.tx() as store:
        user=store.execute("select person from username_account where username='alice'").fetchone()[0]
        store.execute('insert into session(hash,person,expires) values(?,?,?)',(server.digest('A'*43),user,int(time.time())-1))
    # No sensitive values printed; the parent shell launches the server with the same closed env.
if __name__=='__main__':main()
