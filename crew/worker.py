"""One scheduled pass. ADC and project ID stay on the trusted server."""
import os,time
from server import tx,cleanup,visible,allowed_push

def dispatch(send):
    if os.getenv('CREW_ENABLED')!='1':return False
    with tx() as db:
        now=int(time.time())
        cleanup(db,now)
        r=db.execute('select * from outbox order by rowid limit 1').fetchone()
        if not r:return False
        p=db.execute('select * from post where id=?',(r['post'],)).fetchone()
        u=r['person']
        db.execute('delete from outbox where post=? and person=?',(r['post'],u))
        if not visible(db,u,p,now) or not allowed_push(db,u,p['author'],now) or now-p['created']>300:return True
        device=db.execute('select device from person where id=?',(u,)).fetchone()[0]
        if not device:return True
    # At-most-once attempt. Uncertain delivery must never generate a second push.
    result=send(device)
    if result=='UNREGISTERED':
        with tx() as db:
            db.execute('update person set push=0,device=null where id=? and device=?',(u,device))
    return True

def fcm(device):
    import google.auth
    from google.auth.transport.requests import AuthorizedSession
    credentials,_=google.auth.default(scopes=['https://www.googleapis.com/auth/firebase.messaging'])
    url='https://fcm.googleapis.com/v1/projects/'+os.environ['FCM_PROJECT']+'/messages:send'
    result=AuthorizedSession(credentials).post(url,json={'message':{'token':device,'android':{'ttl':'120s','priority':'normal'},'data':{'event':'crew'}}},timeout=8)
    if result.ok:return 'sent'
    if any(d.get('errorCode')=='UNREGISTERED' for d in result.json().get('error',{}).get('details',[])):return 'UNREGISTERED'
    raise RuntimeError('FCM delivery unavailable')

if __name__=='__main__':
    with tx() as db:cleanup(db,int(time.time()))
    if os.getenv('FCM_PROJECT') and os.getenv('CREW_ENABLED')=='1':
        for _ in range(25):
            if not dispatch(fcm):break
