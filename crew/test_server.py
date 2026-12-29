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
    data=dict(other=pid(b),kind='snap',image=photo(),request=key)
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
    x=dict(other=pid(b),kind='snap')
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
        env=patch.dict(os.environ,CREW_DB=directory.name+'/db',CREW_ENABLED='1')
        env.start()
        self.addCleanup(env.stop)
        server.init()

    test_privacy=staticmethod(test_privacy)
    test_group=staticmethod(test_group)
    test_limits=staticmethod(test_limits)
    test_invites=staticmethod(test_invites)
    test_push_plan=staticmethod(test_push_plan)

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
        call(a,'publish',409,team=t,audience=[pid(b)],kind='snap',image=photo())
        p=call(a,'publish',team=t,audience=[pid(b),pid(d)],kind='snap',image=photo())['id']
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
        post=call(a,'publish',kind='snap',other=pid(b),image=photo())['id']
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
