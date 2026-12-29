import os,tempfile,io,base64,uuid,json
from concurrent.futures import ThreadPoolExecutor
from fastapi.testclient import TestClient
from PIL import Image
import unittest
import subprocess,sys
from unittest.mock import patch
import server

def call(bearer,op,status=200,**body):
    body.setdefault('request',str(uuid.uuid4()))
    r=TestClient(server.app).post('/v1',headers={'Authorization':'Bearer '+bearer},json=dict(op=op,**body))
    assert r.status_code==status,(r.status_code,r.text[:60])
    return r.json()

def login(name):
    with server.tx() as db:code=server.grant(db)
    return call('','login',code=code,name=name)['token']

def pid(token):return call(token,'feed')['id']
def connect(a,b):call(b,'accept',code=call(a,'invite')['code'])
def photo():
    b=io.BytesIO()
    meta=Image.Exif()
    meta[270]='location'
    Image.new('RGB',(16,16)).save(b,'JPEG',exif=meta)
    return base64.b64encode(b.getvalue()).decode()

def test_privacy():
    a,b,c,d=map(login,'ABCD')
    connect(a,b)
    connect(a,d)
    key=str(uuid.uuid4())
    data=dict(other=pid(b),kind='snap',image=photo(),request=key,mediaConsent=server.MEDIA_CONSENT_VERSION)
    post=call(a,'publish',**data)['id']
    assert call(a,'publish',**data)['id']==post
    assert b'location' not in base64.b64decode(call(b,'media',post=post)['image'])
    for outsider in (c,d):
        assert not call(outsider,'feed')['posts']
        call(outsider,'media',403,post=post)
        call(outsider,'react',403,post=post,body='🔥')
    call(b,'delete',403,post=post)
    call(b,'report',post=post,body='Spam')
    call(a,'publish',403,author=pid(b),**data)
    call(b,'block',other=pid(a))
    call(b,'media',403,post=post)
    call(a,'publish',403,other=pid(b),kind='radar',body='Trainiere gerade')
    call(a,'delete_account')
    call(a,'feed',401)
    with server.tx() as db:assert not db.execute('select * from media').fetchall()

def test_group():
    a,b,d=map(login,'ABD')
    connect(a,b)
    connect(a,d)
    t=call(a,'team',name='Test')['id']
    call(b,'invite',403,team=t)
    call(b,'accept',code=call(a,'invite',team=t)['code'])
    p=call(a,'publish',team=t,audience=[pid(b)],kind='challenge',body='Zwei Wochen Routine')['id']
    call(d,'accept',code=call(a,'invite',team=t)['code'])
    call(d,'reply',403,post=p,body='Dabei')
    call(b,'reply',post=p,body='Pause')
    call(b,'leave',team=t)
    call(b,'reply',403,post=p,body='Dabei')
    call(d,'dissolve',403,team=t)
    call(a,'dissolve',team=t)

def test_limits():
    a,b=map(login,'AB')
    connect(a,b)
    x=dict(other=pid(b),kind='snap',mediaConsent=server.MEDIA_CONSENT_VERSION)
    call(a,'publish',422,image='xxx',**x)
    def send(i):
        try:return call(a,'publish',image=photo(),**x)['id']
        except AssertionError as e:
            assert '429' in str(e)
    with ThreadPoolExecutor(4) as pool:
        ids=list(filter(bool,pool.map(send,range(4))))
    assert len(ids)==2
    os.environ['CREW_EGRESS']='1'
    call(b,'media',429,post=ids[0])
    with server.tx() as db:
        db.execute('update post set expires=0')
    call(b,'media',403,post=ids[0])
    assert not call(b,'feed')['posts']
    with server.tx() as db:assert not db.execute('select * from media').fetchall()

def test_invites():
    a,b,c=map(login,'ABC')
    code=call(a,'invite')['code']
    call(b,'accept',code=code)
    call(c,'accept',403,code=code)
    code=call(a,'invite')['code']
    with server.tx() as db:db.execute('update invite set expires=0')
    call(c,'accept',403,code=code)
    call(b,'logout')
    call(b,'feed',401)

def test_push_plan():
    a,b=map(login,'AB')
    connect(a,b)
    me=pid(b)
    call(a,'publish',other=me,kind='push',body='🔥')
    call(a,'publish',429,other=me,kind='push',body='🔥')
    plan=json.loads((server.Path(__file__).parent.parent/'docs/plan.json').read_text())
    post=call(a,'publish',other=me,kind='plan',body=plan)['id']
    call(b,'reply',post=post,body='Abgelehnt')
    plan['history']=[]
    call(a,'publish',422,other=me,kind='plan',body=plan)
    call(a,'delete',post=post)
    call(b,'seen',403,post=post)

class CrewTests(unittest.TestCase):
    def setUp(self):
        directory=tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        env=patch.dict(os.environ,CREW_DB=directory.name+'/db',CREW_ENABLED='1',CREW_MEDIA_ENABLED='1')
        env.start()
        self.addCleanup(env.stop)
        server.init()

    test_privacy=staticmethod(test_privacy)
    test_group=staticmethod(test_group)
    test_limits=staticmethod(test_limits)
    test_invites=staticmethod(test_invites)
    test_push_plan=staticmethod(test_push_plan)

    def test_media_policy_default_and_opt_in(self):
        with patch.dict(os.environ,{},clear=True):
            self.assertTrue(server.media_enabled())
            with patch.dict(os.environ,VERCEL='1'):
                self.assertFalse(server.media_enabled())
                with patch.dict(os.environ,CREW_MEDIA_ENABLED='1'):
                    self.assertTrue(server.media_enabled())
                with patch.dict(os.environ,CREW_MEDIA_ENABLED='true'):
                    self.assertFalse(server.media_enabled())
            with patch.dict(os.environ,CREW_PG_DSN='not-a-real-connection'):
                self.assertFalse(server.media_enabled())
            with patch.dict(os.environ,CREW_MEDIA_ENABLED='0'):
                self.assertFalse(server.media_enabled())

    def test_disabled_media_http_does_not_decode_or_touch_db(self):
        client=TestClient(server.app)
        samples=[dict(op='publish',kind='snap',image='not-an-image'),
                 dict(op='media',post='unused'),
                 dict(op='publish',kind='week',body='Noch offen',image='stray-image')]
        # Fake the hosted environment; this DSN must never be connected to.
        with patch.dict(os.environ,VERCEL='1',CREW_PG_DSN='not-a-real-connection',CREW_MEDIA_ENABLED='0'), \
             patch.object(server,'jpeg',side_effect=AssertionError('unexpected image decoding')), \
             patch.object(server,'tx',side_effect=AssertionError('unexpected DB access')):
            for sample in samples:
                r=client.post('/v1',json=sample)
                self.assertEqual(r.status_code,403)
                self.assertEqual(r.json(),{'detail':'CREW_MEDIA_DISABLED'})
                self.assertEqual(r.headers['Cache-Control'],'no-store')

    def test_hosted_media_consent_rejected_before_decode_or_db(self):
        client=TestClient(server.app)
        samples=[{}, {'mediaConsent':None}, {'mediaConsent':'crew-photo-v0'},
                 {'mediaConsent':'crew-photo-v1 '}, {'mediaConsent':True},
                 {'mediaConsent':['crew-photo-v1']}]
        # Test both a hosted Vercel environment and a non-Vercel PostgreSQL
        # deployment. Neither dummy DSN may ever be connected to.
        for hosted in (False,True):
            env=dict(CREW_ENABLED='1',CREW_PG_DSN='not-a-real-connection',CREW_MEDIA_ENABLED='1')
            if hosted:env['VERCEL']='1'
            with patch.dict(os.environ,env,clear=True), \
                 patch.object(server,'jpeg',side_effect=AssertionError('unexpected image decoding')), \
                 patch.object(server,'tx',side_effect=AssertionError('unexpected DB access')):
                for fields in samples:
                    r=client.post('/v1',json=dict(op='publish',kind='snap',image='not-an-image',**fields))
                    self.assertEqual(r.status_code,403)
                    self.assertEqual(r.json(),{'detail':'CREW_MEDIA_CONSENT_REQUIRED'})
                    self.assertEqual(r.headers['Cache-Control'],'no-store')
                # Correct consent cannot override a disabled media feature.
                with patch.dict(os.environ,CREW_MEDIA_ENABLED='0'):
                    r=client.post('/v1',json=dict(op='publish',kind='snap',image='not-an-image',mediaConsent=server.MEDIA_CONSENT_VERSION))
                    self.assertEqual(r.json(),{'detail':'CREW_MEDIA_DISABLED'})
                    self.assertEqual(r.status_code,403)

    def test_photo_consent_required_only_hosted(self):
        a,b=map(login,'AB')
        connect(a,b)
        x=dict(kind='snap',other=pid(b),image=photo())
        if os.getenv('VERCEL') or os.getenv('CREW_PG_DSN'):
            call(a,'publish',403,**x)
            call(a,'publish',403,mediaConsent='crew-photo-v0',**x)
            with server.tx() as db:self.assertEqual(db.execute('select count(*) from media').fetchone()[0],0)
            post=call(a,'publish',mediaConsent=server.MEDIA_CONSENT_VERSION,**x)['id']
        else:
            # Unhosted local SQLite remains compatible with older clients.
            post=call(a,'publish',**x)['id']
        self.assertIn('image',call(b,'media',post=post))
        week=call(a,'publish',kind='week',other=pid(b),body='Wochenziel erreicht')['id']
        self.assertIn(week,[p['id'] for p in call(b,'feed')['posts']])

    def test_disabled_media_keeps_text_and_filters_old_snap(self):
        a,b=map(login,'AB')
        connect(a,b)
        self.assertIs(call(a,'feed')['mediaEnabled'],True)
        snap=call(a,'publish',kind='snap',other=pid(b),image=photo(),mediaConsent=server.MEDIA_CONSENT_VERSION)['id']
        with patch.dict(os.environ,CREW_MEDIA_ENABLED='0'):
            with server.tx() as db:code=server.grant(db)
            logged_in=call('','login',code=code,name='C')
            self.assertIs(logged_in['mediaEnabled'],False)
            self.assertIs(call(b,'feed')['mediaEnabled'],False)
            self.assertFalse(call(b,'feed')['posts'])
            self.assertFalse(call(a,'feed')['posts'])
            call(a,'publish',403,kind='snap',other=pid(b),image=photo())
            call(b,'media',403,post=snap)
            with server.tx() as db:self.assertEqual(db.execute('select count(*) from media').fetchone()[0],1)
            week=call(a,'publish',kind='week',other=pid(b),body='Wochenziel erreicht')['id']
            self.assertEqual([p['id'] for p in call(b,'feed')['posts']],[week])
            call(a,'delete_account')
            with server.tx() as db:self.assertEqual(db.execute('select count(*) from media').fetchone()[0],0)

    def test_delivery(self):
        import worker
        a,b=map(login,'AB')
        connect(a,b)
        call(b,'device',token='local-test',zone='UTC',start=0,end=0)
        call(a,'publish',kind='push',other=pid(b),body='💪')
        sent=[]
        self.assertTrue(worker.dispatch(sent.append))
        self.assertFalse(worker.dispatch(sent.append))
        self.assertEqual(sent,['local-test'])
        c=login('C')
        connect(c,b)
        call(c,'publish',kind='push',other=pid(b),body='💪')
        call(b,'block',other=pid(c))
        worker.dispatch(sent.append)
        self.assertEqual(sent,['local-test'])

    def test_completed_weeks(self):
        a,b=map(login,'AB')
        connect(a,b)
        for x,y in [(a,b),(b,a)]:
            call(x,'publish',other=pid(y),kind='week',body='Wochenziel erreicht')
        self.assertEqual(call(a,'feed')['friends'][0]['weeks'],0)
        with server.tx() as db:db.execute('update post set created=created-604800')
        self.assertEqual(call(a,'feed')['friends'][0]['weeks'],1)
        call(b,'remove',other=pid(a))
        self.assertEqual([p['author'] for p in call(a,'feed')['posts']],[pid(a)])

    def test_group_scope(self):
        a,b,d=map(login,'ABD')
        t=call(a,'team',name='Gym')['id']
        for friend in (b,d):
            connect(a,friend)
            call(friend,'accept',code=call(a,'invite',team=t)['code'])
        call(a,'publish',409,team=t,audience=[pid(b)],kind='snap',image=photo(),mediaConsent=server.MEDIA_CONSENT_VERSION)
        p=call(a,'publish',team=t,audience=[pid(b),pid(d)],kind='snap',image=photo(),mediaConsent=server.MEDIA_CONSENT_VERSION)['id']
        call(a,'kick',team=t,other=pid(d))
        call(d,'media',403,post=p)
        call(b,'media',post=p)

    def test_week_scope(self):
        a,b,c=map(login,'ABC')
        connect(a,b)
        connect(a,c)
        for text in ['Noch offen','Wochenziel erreicht']:
            call(a,'publish',other=pid(b),kind='week',body=text)
        call(a,'publish',other=pid(c),kind='week',body='Erholungswoche')
        week=call(b,'feed',before=1)['week']
        self.assertEqual((week['total'],week['done'],week['rest']),(1,1,0))
        self.assertEqual(call(c,'feed')['week']['rest'],1)
        call(b,'block',other=pid(a))
        self.assertEqual(call(b,'feed')['week']['total'],0)

    def test_request_limits_include_rejected_calls(self):
        with patch.object(server.time,'time',return_value=1800000000):
            a=login('A')
            for _ in range(45):
                call(a,'media',403,post='missing')
            call(a,'feed',429)
        with patch.object(server.time,'time',return_value=1800000060):
            self.assertEqual(call(a,'feed')['name'],'A')

    def test_login_attempt_limit_and_no_store(self):
        with patch.object(server.time,'time',return_value=1800000000):
            for _ in range(45):
                call('','login',401,code='invalid',name='Test')
            call('','login',429,code='invalid',name='Test')
        client=TestClient(server.app)
        for response in (client.post('/v1',json={'op':'feed'}),client.get('/missing')):
            self.assertEqual(response.headers['Cache-Control'],'no-store')

    def test_expired_photos_worker_without_user_activity(self):
        a,b=map(login,'AB')
        connect(a,b)
        post=call(a,'publish',kind='snap',other=pid(b),image=photo(),mediaConsent=server.MEDIA_CONSENT_VERSION)['id']
        with server.tx() as db:
            db.execute('update post set expires=0 where id=?',(post,))
            self.assertIsNotNone(db.execute('select 1 from media where post=?',(post,)).fetchone())
        subprocess.run([sys.executable,str(server.Path(__file__).with_name('worker.py'))],
                       check=True,env={**os.environ,'CREW_ENABLED':'0'})
        with server.tx() as db:
            self.assertIsNone(db.execute('select 1 from media where post=?',(post,)).fetchone())
            self.assertIsNone(db.execute('select 1 from recipient where post=?',(post,)).fetchone())

    def test_disabled_worker_no_push(self):
        import worker
        a,b=map(login,'AB')
        connect(a,b)
        call(b,'device',token='local-test',zone='UTC',start=0,end=0)
        call(a,'publish',kind='push',other=pid(b),body='💪')
        sent=[]
        with patch.dict(os.environ,CREW_ENABLED='0'):
            self.assertFalse(worker.dispatch(sent.append))
        self.assertEqual(sent,[])

    def test_username_registration_gates_and_private_friendship(self):
        def register(name):
            return call('', 'register', username=name, name=name.title(), password='Synthetic-Strong-Password!')
        with patch.dict(os.environ,CREW_USERNAME_ACCOUNTS='0',CREW_SELF_ENROLLMENT='0'):
            self.assertFalse(call('', 'capabilities')['usernameAccounts'])
            call('', 'register',503,username='alice',name='Alice',password='Synthetic-Strong-Password!')
        with patch.dict(os.environ,CREW_USERNAME_ACCOUNTS='1',CREW_SELF_ENROLLMENT='0'):
            caps=call('', 'capabilities'); self.assertTrue(caps['usernameAccounts']); self.assertFalse(caps['registrationEnabled'])
            call('', 'register',503,username='alice',name='Alice',password='Synthetic-Strong-Password!')
        with patch.dict(os.environ,CREW_USERNAME_ACCOUNTS='1',CREW_SELF_ENROLLMENT='1'):
            a,b,c=[register(n)['token'] for n in ('alice','bobby','carol')]
            aid,bid,cid=[pid(x) for x in (a,b,c)]
            call('', 'register',409,username='alice',name='Other',password='Synthetic-Strong-Password!')
            call('', 'discover',401,username='alice')
            self.assertIsNone(call(a,'discover',username='alicia')['person'])
            self.assertEqual(call(a,'discover',username='bobby')['person']['id'],bid)
            call(a,'friend_request',username='bobby')
            self.assertEqual(call(a,'feed')['outgoingRequests'][0]['id'],bid)
            self.assertEqual(call(b,'feed')['incomingRequests'][0]['id'],aid)
            call(a,'publish',403,other=bid,kind='radar',body='Trainiere gerade')
            call(c,'friend_accept',403,other=aid)
            call(b,'friend_accept',other=aid)
            post=call(a,'publish',other=bid,kind='week',body='Wochenziel erreicht')['id']
            self.assertIn(post,[x['id'] for x in call(b,'feed')['posts']])
            self.assertEqual(call(c,'feed')['posts'],[])
            call(b,'block',other=aid)
            self.assertIsNone(call(a,'discover',username='bobby')['person'])
            self.assertIsNone(call(b,'discover',username='alice')['person'])
            self.assertFalse(call(b,'feed')['posts'])
            call(a,'friend_request',username='bobby')
            self.assertFalse(call(b,'feed')['incomingRequests'])
            call(c,'friend_request',username='alice')
            call(a,'friend_decline',other=cid)
            self.assertFalse(call(c,'feed')['outgoingRequests'])
            call(c,'friend_request',username='alice')
            call(a,'block',other=cid)
            self.assertFalse(call(c,'feed')['outgoingRequests'])
            call(a,'delete_account')
            call(a,'feed',401)
            with server.tx() as db:
                self.assertIsNone(db.execute('select 1 from username_account where person=?',(aid,)).fetchone())
                self.assertIsNone(db.execute('select 1 from friend_request where sender=? or recipient=?',(aid,aid)).fetchone())

    def test_username_recovery_and_legacy_login_denied(self):
        with patch.dict(os.environ,CREW_USERNAME_ACCOUNTS='1',CREW_SELF_ENROLLMENT='1'):
            a=login('Alice'); aid=pid(a)
            with server.tx() as db: old_invite=server.grant(db,login=aid)
            pw='Synthetic-Strong-Password!'
            claim=call(a,'username_claim',username='alice',password=pw)
            self.assertEqual(claim['username'],'alice'); recovery=claim['recoveryCode']
            call('', 'login',401,code=old_invite,name='Alice')
            with server.tx() as db:
                with self.assertRaises(server.HTTPException): server.grant(db,login=aid)
            call('', 'login_username',401,username='alice',password='Wrong-Synthetic-Password!')
            new=call('', 'login_username',username='alice',password=pw)['token']
            call(a,'feed',401)
            self.assertEqual(call(new,'feed')['username'],'alice')
            recovered=call('', 'recover_username',username='alice',password='New-Synthetic-Password!',recoveryCode=recovery)
            call(new,'feed',401)
            call('', 'recover_username',401,username='alice',password='Another-Synthetic-Password!',recoveryCode=recovery)
            self.assertNotEqual(recovered['recoveryCode'],recovery)
            self.assertEqual(call(recovered['token'],'feed')['username'],'alice')
