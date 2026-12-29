"""Private, single-host invite beta. No client or web server access to database files."""
import username as usernames
import base64, hashlib, io, json, os, secrets, sqlite3, sys, time, uuid
from datetime import datetime, timezone
from pathlib import Path
from zoneinfo import ZoneInfo
from contextlib import contextmanager
from fastapi import FastAPI, Request, HTTPException
from fastapi.responses import Response
from PIL import Image, ImageOps
from starlette.concurrency import run_in_threadpool

app=FastAPI(docs_url=None,redoc_url=None,openapi_url=None)
DAY=86400
MEDIA_CONSENT_VERSION='crew-photo-v1'

def media_enabled():
    # Only an explicit opt-in permits hosted photo testing. A local SQLite
    # instance still behaves as before unless its operator explicitly opts out.
    flag=os.getenv('CREW_MEDIA_ENABLED')
    if flag is not None:
        return flag=='1'
    return not (os.getenv('VERCEL') or os.getenv('CREW_PG_DSN'))

def media_guard(op,p):
    if not media_enabled() and (op=='media' or (op=='publish' and p.get('kind')=='snap') or 'image' in p):
        raise HTTPException(403,'CREW_MEDIA_DISABLED')
    # The hosted client must show the current retention notice and obtain a
    # deliberate acceptance for each photo. This version marker enforces the
    # client protocol, not independent evidence that a person read the notice.
    if (op=='publish' and p.get('kind')=='snap' and
            (os.getenv('VERCEL') or os.getenv('CREW_PG_DSN')) and
            p.get('mediaConsent')!=MEDIA_CONSENT_VERSION):
        raise HTTPException(403,'CREW_MEDIA_CONSENT_REQUIRED')

def dbfile():
    return os.environ['CREW_DB']

def init():
    if os.getenv('CREW_PG_DSN'):
        import pg_backend
        pg_backend.init()
        return
    os.umask(0o077)
    with sqlite3.connect(dbfile()) as db:
        db.executescript(Path(__file__).with_name('schema.sql').read_text())

@contextmanager
def tx():
    if os.getenv('CREW_PG_DSN'):
        import pg_backend
        with pg_backend.tx() as db:yield db
        return
    db=sqlite3.connect(dbfile(),timeout=8)
    db.row_factory=sqlite3.Row
    try:
        db.execute('pragma foreign_keys=on')
        db.execute('pragma secure_delete=on')
        db.execute('begin immediate')
        yield db
        db.commit()
    finally:
        db.close()

def check(ok,status=403):
    if not ok: raise HTTPException(status,'Anfrage nicht erlaubt')

def digest(x):
    return hashlib.sha256(x.encode()).hexdigest()

def uid():return str(uuid.uuid4())

def clean(x,n=60,minimum=1):
    check(type(x)==str and minimum<=len(x.strip()) and len(x)<=n and x.isprintable(),422)
    return x.strip()

def limit(db,bucket,key,n,maximum,end):
    db.execute('insert into usage values(?,?,?,?) on conflict(bucket,key) do update set total=usage.total+excluded.total',(bucket,str(key),n,end))
    check(db.execute('select total from usage where bucket=? and key=?',(bucket,str(key))).fetchone()[0]<=maximum,429)

def grant(db,issuer=None,team=None,login=None):
    if login:
        check(not db.execute('select 1 from username_account where person=?',(login,)).fetchone(),403)
    token=secrets.token_urlsafe(32)
    db.execute('insert into invite values(?,?,?,?,?)',(digest(token),issuer,team,int(time.time())+1800,login))
    return token

def cleanup(db,now):
    for table in ('post','invite','session','usage'):
        db.execute('delete from '+table+' where expires<=?',(now,))
    db.execute('delete from report where created<=?',(now-30*DAY,))
    db.execute('delete from operation where created<=?',(now-30*DAY,))

def jpeg(raw):
    try:
        check(type(raw)==str and len(raw)<=400000,413)
        buf=base64.b64decode(raw,validate=True)
        im=Image.open(io.BytesIO(buf))
        check(im.format in ('JPEG','PNG','WEBP') and getattr(im,'n_frames',1)==1 and max(im.size)<=1080,422)
        im=ImageOps.exif_transpose(im).convert('RGB')
        im.info.clear()
        for quality in (85,75,60,45):
            out=io.BytesIO()
            im.save(out,'JPEG',quality=quality,optimize=True)
            if out.tell()<=200000:break
        check(out.tell()<=300000,413)
        return out.getvalue()
    except HTTPException: raise
    except Exception:raise HTTPException(422,'Bild ungültig') from None

def valid_plan(p):
    check(type(p)==dict and set(p)=={'format','schemaVersion','name','days'} and p['format']=='gymos.training-plan' and type(p['schemaVersion'])==int and p['schemaVersion']==1,422)
    clean(p['name'],100)
    days=set()
    check(type(p['days'])==list and 1<=len(p['days'])<=14 and len(json.dumps(p).encode())<=96000,422)
    for d in p['days']:
        check(type(d)==dict and set(d)<={'name','minute','weekday','exercises'} and type(d.get('weekday'))==int and 1<=d['weekday']<=7,422)
        key=(d['weekday'],' '.join(clean(d.get('name'),100).lower().split()))
        check(key not in days,422)
        days.add(key)
        used=set()
        check(d.get('minute') is None or type(d['minute'])==int and 0<=d['minute']<1440,422)
        check(type(d.get('exercises'))==list and 1<=len(d['exercises'])<=32,422)
        for e in d['exercises']:
            check(type(e)==dict and set(e)<={'id','name','gear','goal'},422)
            clean(e.get('name'),100)
            check(e.get('gear') in ['Langhantel','Kurzhanteln','Maschine','Kabelzug','Körpergewicht','Unterstützt'],422)
            if 'id' in e:clean(e['id'],100)
            key=e.get('id') or (' '.join(e['name'].lower().split()),e['gear'])
            check(key not in used,422)
            used.add(key)
            g=e.get('goal')
            check(type(g)==dict and set(g)=={'count','low','high','seconds','step'} and all(type(g[k])==int for k in g if k!='step') and type(g['step']) in (int,float) and 1<=g['count']<=30 and 1<=g['low']<=g['high']<=200 and 0<=g['seconds']<=1800 and .01<=g['step']<=100,422)

def blocked(db,a,b):
    return db.execute("select 1 from preference where kind='block' and ((a=? and b=?) or (b=? and a=?))",(a,b,a,b)).fetchone()

def friends(db,a,b):
    return db.execute('select 1 from pair where a=? and b=?',sorted((a,b))).fetchone() and not blocked(db,a,b)

def member(db,t,u):
    return db.execute('select 1 from member where team=? and person=?',(t,u)).fetchone()

def visible(db,u,p,now):
    if not p or p['expires']<=now:return False
    if p['author']==u:return True
    if not friends(db,u,p['author']):return False
    t=p['team']
    if t and not (member(db,t,u) and member(db,t,p['author'])):return False
    return db.execute('select 1 from recipient where post=? and person=?',(p['id'],u)).fetchone() is not None

def revoke(db,a,b):
    db.execute('delete from pair where a=? and b=?',sorted((a,b)))
    for x,y in ((a,b),(b,a)):
        db.execute('delete from recipient where person=? and post in (select id from post where author=?)',(x,y))
        db.execute('delete from outbox where person=? and post in (select id from post where author=?)',(x,y))

def allowed_push(db,u,author,now):
    r=db.execute('select * from person where id=?',(u,)).fetchone()
    if not r or not r['push'] or blocked(db,u,author) or db.execute("select 1 from preference where a=? and b=? and kind='mute'",(u,author)).fetchone():return False
    h=datetime.fromtimestamp(now,ZoneInfo(r['zone'])).hour
    start,end=r['quiet_start'],r['quiet_end']
    return not (start<=h<end if start<=end else h>=start or h<end)

@app.middleware('http')
async def private_responses(request, call_next):
    response=await call_next(request)
    response.headers['Cache-Control']='no-store'
    return response

@app.post('/v1')
async def endpoint(request:Request):
    check(os.getenv('CREW_ENABLED')=='1' and (not os.getenv('VERCEL') or os.getenv('CREW_PG_DSN')),503)
    check(request.headers.get('content-length','').isdigit() and int(request.headers['content-length'])<=430000,413)
    raw=bytearray()
    async for chunk in request.stream():
        raw.extend(chunk)
        check(len(raw)<=430000,413)
    try:
        p=json.loads(raw)
        check(type(p)==dict,422)
        token=request.headers.get('authorization','')
        check(not token or token.startswith('Bearer '),401)
        client_ip=request.headers.get('x-vercel-forwarded-for') if os.getenv('VERCEL')=='1' else (request.client.host if request.client else None)
        result=await run_in_threadpool(rpc,token[7:],p,client_ip)
        return Response(json.dumps(result,ensure_ascii=False),media_type='application/json',headers={'Cache-Control':'no-store'})
    except (ValueError,TypeError,KeyError,OverflowError,RecursionError,sqlite3.IntegrityError):
        raise HTTPException(422,'Daten prüfen') from None

def rpc(token,p,client_ip=None):
    now=int(time.time())
    op=clean(p['op'])
    if op=='capabilities':
        check(not token)
        return dict(usernameAccounts=usernames.enabled(),registrationEnabled=usernames.registration(),mediaEnabled=bool(media_enabled()))
    if op in usernames.AUTH_OPS|usernames.USER_OPS:
        check(usernames.enabled(),503)
    if op=='register':check(usernames.registration(),503)
    # Reject hosted media before database access, quotas, decoding or persistence.
    # The client must also gate before transmit: server rejection cannot undo upload.
    media_guard(op,p)
    # Commit the attempt before executing the operation so rejected requests
    # cannot evade the request quota by rolling back the mutation transaction.
    # Login attempts share one bounded bucket; edge per-IP limits are still required.
    with tx() as db:
        if op=='login' or op in usernames.AUTH_OPS:
            limit(db,'login',now//60,1,45,now+120)
            if usernames.enabled():
                expires=(now//900+2)*900
                limit(db,'auth-ip',usernames.ip_bucket(client_ip,now,'auth'),1,12,expires)
                if op=='register':
                    limit(db,'registration-ip',usernames.ip_bucket(client_ip,now,'register'),1,4,expires)
            if op=='register':limit(db,'registration',now//DAY,1,30,now+DAY)
        else:
            session=db.execute('select person from session where hash=? and expires>?',(digest(token),now)).fetchone()
            check(session,401)
            limit(db,'calls:'+session[0],now//60,1,45,now+120)
            if op in ('discover','friend_request'):
                limit(db,'discovery:'+session[0],now//DAY,1,30,now+DAY)
    if op in usernames.AUTH_OPS:
        name=usernames.normalize(p['username'])
        with tx() as db:limit(db,'username-auth:'+digest(name),now//900,1,8,now+1800)
    check(not any(k in p for k in ['actor','author','owner','role','user_id']))
    with tx() as db:
        q=db.execute
        cleanup(db,now)
        if usernames.enabled():q('delete from friend_request where expires<=?',(now,))
        if op in usernames.AUTH_OPS:
            check(not token)
            return usernames.authenticate(db,op,p,now,clean,uid,media_enabled)
        if op=='login':
            check(not token)
            h=digest(clean(p['code'],80))
            invite=q('select * from invite where hash=? and issuer is null',(h,)).fetchone()
            check(invite,401)
            if usernames.enabled():check(invite['login'] is not None,503)
            if invite['login']:
                check(not q('select 1 from username_account where person=?',(invite['login'],)).fetchone(),401)
            q('delete from invite where hash=?',(h,))
            u=invite['login'] or uid()
            if not invite['login']:
                check(q('select count(*) from person').fetchone()[0]<int(os.getenv('CREW_MAX','10')),429)
                q('insert into person(id,name) values(?,?)',(u,clean(p['name'],32)))
            q('delete from session where person=?',(u,))
            q('delete from outbox where person=?',(u,))
            q('update person set device=null,push=0 where id=?',(u,))
            value=secrets.token_urlsafe(32)
            q('insert into session values(?,?,?)',(digest(value),u,now+DAY*7))
            return dict(token=value,mediaEnabled=bool(media_enabled()))
        session=q('select person from session where hash=?',(digest(token),)).fetchone()
        check(session,401)
        u=session[0]
        if op=='username_claim':return usernames.claim(db,u,p)
        if op=='discover':return dict(person=usernames.lookup(db,u,p['username'],blocked))
        if op in ('feed','export'):
            own=op=='export'
            res=dict(id=u,name=q('select name from person where id=?',(u,)).fetchone()[0])
            if own:
                res['posts']=[dict(r) for r in q('select kind,body,created,expires from post where author=?',(u,))]
                res['preferences']=dict(q('select push,zone,quiet_start,quiet_end from person where id=?',(u,)).fetchone())
                return usernames.profile(db,u,res) if usernames.enabled() else res
            res['mediaEnabled']=bool(media_enabled())
            res['friends']=[dict(r) for r in q("""select id,name,cast(exists(select 1 from preference where a=? and b=id and kind='mute') as integer) muted from person where id in (select a from pair where b=? union select b from pair where a=?) order by name""",(u,u,u))]
            res['teams']=[]
            for t in q('select * from team where id in (select team from member where person=?)',(u,)):
                if blocked(db,u,t['owner']):continue
                people=[dict(m) for m in q('select id,name from person join member on id=person where team=?',(t['id'],)) if not blocked(db,u,m['id'])]
                res['teams'].append(dict(**t,members=people))
            res['posts']=[]
            # Last eight completed UTC weeks. Only mutual, expressly shared progress counts.
            monday=now//DAY-(now//DAY+3)%7
            # Count only visible shares, once per person, independent of feed pagination.
            week={}
            for item in q("""select post.* from post join recipient on post.id=recipient.post
                           where recipient.person=? and post.kind='week' and post.created>=?
                           order by post.created,post.rowid""",(u,monday*DAY)):
                if visible(db,u,item,now):
                    week[item['author']]=item['body']
            res['week']={'total':len(week),'done':list(week.values()).count('Wochenziel erreicht'),
                         'rest':list(week.values()).count('Erholungswoche'),'until':(monday+7)*DAY}
            for friend in res['friends']:
                marks={}
                for item in q("select post.* from post join recipient on post.id=recipient.post where post.kind='week' and post.team is null and ((author=? and person=?) or (author=? and person=?)) order by post.rowid",(u,friend['id'],friend['id'],u)):
                    start=item['created']//DAY
                    marks[start-(start+3)%7,item['author']]=item['body']
                count=0
                for back in range(1,9):
                    responses=[marks.get((monday-back*7,x)) for x in (u,friend['id'])]
                    if None in responses or 'Noch offen' in responses:break
                    if 'Erholungswoche' not in responses:count+=1
                friend['weeks']=count
            for r in q('select post.*,person.name from post join person on author=person.id where (author=? or post.id in (select post from recipient where person=?)) and post.rowid<? order by post.rowid desc',(u,u,int(p.get('before',2**63-1)))):
                if not visible(db,u,r,now) or (r['kind']=='snap' and not media_enabled()):continue
                row=dict(r);row.pop('seq',None)
                row['cursor']=q('select rowid from post where id=?',(r['id'],)).fetchone()[0]
                row['feedback']=[dict(f) for f in q('select reaction,reply,seen,name from recipient join person on person.id=recipient.person where post=? and (?=1 or recipient.person=?)',(r['id'],int(u==r['author']),u))]
                res['posts'].append(row)
                if len(res['posts'])==12:break
            return usernames.profile(db,u,res)
        if op=='logout':
            q('delete from session where person=?',(u,))
            q('delete from outbox where person=?',(u,))
            q('update person set push=0,device=null where id=?',(u,))
            return {}
        if op=='delete_account':
            q('delete from usage where instr(bucket,?)>0',(u,))
            q('delete from person where id=?',(u,))
            return {}
        if op=='invite':
            team=p.get('team')
            if team:check(q('select 1 from team where owner=? and id=?',(u,team)).fetchone())
            limit(db,'invites:'+u,now//DAY,1,20,now+DAY)
            return dict(code=grant(db,u,team))
        post=q('select * from post where id=?',(p.get('post'),)).fetchone()
        if op=='media':
            check(visible(db,u,post,now))
            row=q('select jpeg from media where post=?',(post['id'],)).fetchone()
            check(row)
            encoded=base64.b64encode(row[0]).decode()
            limit(db,'media',datetime.fromtimestamp(now,timezone.utc).strftime('%Y%m'),len(encoded)+200,int(os.getenv('CREW_EGRESS','400000000')),now+32*DAY)
            return dict(image=encoded,expires=post['expires'])
        key=str(uuid.UUID(clean(p['request'],36)))
        saved=q('select result from operation where actor=? and request=?',(u,key)).fetchone()
        if saved:return json.loads(saved[0])
        result=mutate(db,u,p,op,post,now)
        q('insert into operation values(?,?,?,?)',(u,key,json.dumps(result),now))
        return result

def mutate(db,u,p,op,post,now):
    q=db.execute
    other=p.get('other')
    team=p.get('team')
    if op in ('friend_request','friend_accept','friend_decline','friend_cancel'):
        return usernames.mutate(db,u,p,op,now,blocked,friends)
    if op=='accept':
        h=digest(clean(p['code'],80))
        r=q('select * from invite where hash=? and issuer is not null',(h,)).fetchone()
        check(r and r['issuer']!=u and not blocked(db,u,r['issuer']))
        v=r['issuer']
        t=r['team']
        if t:
            check(friends(db,u,v) and q('select 1 from team where id=? and owner=?',(t,v)).fetchone())
            participants=q('select person from member where team=?',(t,)).fetchall()
            check(len(participants)<min(10,int(os.getenv('CREW_SIZE','10'))) and all(not blocked(db,u,x[0]) for x in participants))
            q('insert into member values(?,?)',(t,u))
        else:
            for x in (u,v):check(q('select count(*) from pair where a=? or b=?',(x,x)).fetchone()[0]<30,429)
            q('insert into pair values(?,?)',sorted((u,v)))
        q('delete from invite where hash=?',(h,))
    elif op in ('block','remove','mute','unmute'):
        check(other and (friends(db,u,other) or (op=='block' and usernames.enabled() and other!=u and q('select 1 from person where id=?',(other,)).fetchone())))
        if op in ('block','mute'):q('insert or ignore into preference values(?,?,?)',(u,other,op))
        if op=='unmute':q("delete from preference where a=? and b=? and kind='mute'",(u,other))
        if op in ('remove','block'):
            revoke(db,u,other)
            if usernames.enabled():usernames.forget_requests(db,u,other)
            q('delete from invite where issuer in (?,?)',(u,other))
    elif op=='team':
        check(q('select count(*) from team where owner=?',(u,)).fetchone()[0]<5,429)
        t=uid()
        q('insert into team values(?,?,?)',(t,clean(p['name'],36),u))
        q('insert into member values(?,?)',(t,u))
        return dict(id=t)
    elif op in ('leave','kick','transfer','dissolve'):
        t=q('select * from team where id=?',(team,)).fetchone()
        check(t and member(db,team,u))
        if op=='leave':
            check(t['owner']!=u)
            other=u
        else:check(t['owner']==u and other!=u)
        if op=='dissolve':q('delete from team where id=?',(team,))
        elif op=='transfer':
            check(member(db,team,other) and friends(db,u,other))
            q('update team set owner=? where id=?',(other,team))
            q('delete from invite where team=?',(team,))
        else:
            q('delete from member where team=? and person=?',(team,other))
            q('delete from post where team=? and author=?',(team,other))
            for table in ('recipient','outbox'):
                q('delete from '+table+' where person=? and post in (select id from post where team=?)',(other,team))
    elif op=='publish':
        kind=p['kind']
        check(kind in ('snap','radar','push','pr','card','week','challenge','date','plan'))
        if team:
            check(member(db,team,u) and not other)
            people=[r[0] for r in q('select person from member where team=? and person<>?',(team,u)) if friends(db,u,r[0])]
            check(sorted(p.get("audience",[]))==sorted(people),409)
        else:
            check(other and friends(db,u,other))
            people=[other]
        check(people)
        body=p.get('body','')
        ttl=DAY
        limit(db,'posts:'+u,now//DAY,1,25,now+DAY)
        if kind=='snap':
            body=clean(body,140,0)
            limit(db,'snaps:'+u,now//DAY,1,2,now+DAY)
            image=jpeg(p['image'])
            check(q('select coalesce(sum(length(jpeg)),0) from media').fetchone()[0]+len(image)<=int(os.getenv('CREW_STORAGE','15000000')),429)
        elif kind=='plan':
            valid_plan(body)
            body=json.dumps(body,ensure_ascii=False)
            ttl=7*DAY
        elif kind=='radar':
            check(body in ('Trainiere gerade','Training abgeschlossen'),422)
            ttl=7200
        elif kind=='push':
            check(not team and body in ('Starke Leistung!','Du packst das!','🔥','💪'),422)
            check(not q("select 1 from preference where a=? and b=? and kind='mute'",(other,u)).fetchone())
            limit(db,'push:'+u,now//DAY,1,5,now+DAY)
            limit(db,'nudge:'+u+other,0,1,1,now+900)
        elif kind=='challenge':
            check(body in ('Gemeinsames Wochenziel','Zwei Wochen Routine'),422)
            ttl=14*DAY
        elif kind=='week':
            check(body in ('Wochenziel erreicht','Erholungswoche','Noch offen'),422)
            ttl=63*DAY
        elif kind=='date':
            dt=datetime.fromisoformat(clean(body,40))
            check(dt.tzinfo and now<dt.timestamp()<now+30*DAY,422)
            ttl=int(dt.timestamp())-now
        else:body=clean(body,300)
        pid=uid()
        q('insert into post values(?,?,?,?,?,?,?)',(pid,u,team,kind,body,now,now+ttl))
        if kind=='snap':q('insert into media values(?,?)',(pid,image))
        for v in people:
            q('insert into recipient(post,person) values(?,?)',(pid,v))
            if kind=='push' and allowed_push(db,v,u,now):
                limit(db,'received:'+v,now//DAY,1,5,now+DAY)
                q('insert into outbox values(?,?)',(pid,v))
        return dict(id=pid)
    elif op in ('react','report','seen','reply','delete'):
        check(visible(db,u,post,now))
        if op=='delete':
            check(post['author']==u)
            q('delete from post where id=?',(post['id'],))
        else:
            check(post['author']!=u)
            if op=='report':
                limit(db,'reports:'+u,now//DAY,1,5,now+DAY)
                q('insert into report values(?,?,?,?,?)',(u,post['author'],post['id'],clean(p['body'],150),now))
            elif op=='react':
                check(p['body'] in ('🔥','💪','Starke Leistung!'),422)
                q('update recipient set reaction=?,seen=1 where person=? and post=?',(p['body'],u,post['id']))
            elif op=='reply':
                choices={'challenge':['Dabei','Pause','Verlassen'],'date':['Zusage','Absage'],'plan':['Übernommen','Abgelehnt']}
                check(p['body'] in choices.get(post['kind'],[]),422)
                q('update recipient set reply=?,seen=1 where person=? and post=?',(p['body'],u,post['id']))
            else:q('update recipient set seen=1 where person=? and post=?',(u,post['id']))
    elif op=='device':
        zone=clean(p['zone'])
        ZoneInfo(zone)
        start,end=p['start'],p['end']
        check(type(start)==type(end)==int and 0<=start<=23 and 0<=end<=23,422)
        dev=clean(p['token'],4096) if p.get('token') else None
        check(not dev or not q('select 1 from person where device=? and id<>?',(dev,u)).fetchone())
        q('update person set push=?,device=?,zone=?,quiet_start=?,quiet_end=? where id=?',(int(bool(dev)),dev,zone,start,end,u))
        if not dev:q('delete from outbox where person=?',(u,))
    else:check(False,422)
    return {}

if __name__=='__main__':
    init()
    with tx() as db:
        cleanup(db,int(time.time()))
        if sys.argv[1]=='grant':
            print(grant(db,login=sys.argv[2] if len(sys.argv)>2 else None))
