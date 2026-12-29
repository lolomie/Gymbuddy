"""Optional username beta. No email, password plaintext, or recovery material is persisted."""
import hashlib,hmac,re,secrets,os,time,ipaddress
from fastapi import HTTPException

AUTH_OPS={'register','login_username','recover_username'}
USER_OPS={'username_claim','discover','friend_request','friend_accept','friend_decline','friend_cancel'}
DAY=86400
def enabled(): return os.getenv('CREW_USERNAME_ACCOUNTS')=='1'
def rate_pepper():
    value=os.getenv('CREW_RATE_PEPPER','')
    return bytes.fromhex(value) if re.fullmatch(r'[0-9a-f]{64}',value) else None

def registration(now=None):
    if not (enabled() and os.getenv('CREW_SELF_ENROLLMENT')=='1' and rate_pepper()):return False
    try:
        start=int(os.environ['CREW_ENROLLMENT_START_UTC']);end=int(os.environ['CREW_ENROLLMENT_END_UTC'])
    except (ValueError,KeyError):return False
    now=int(time.time()) if now is None else now
    return 0<end-start<=900 and start<=now<end

def pilot_cap():
    try:return max(0,min(10,int(os.getenv('CREW_MAX','10'))))
    except ValueError:return 0

def ip_bucket(raw,now,scope):
    pepper=rate_pepper();require(pepper is not None,503)
    require(type(raw)==str and len(raw)<=45 and '%' not in raw and ',' not in raw,503)
    try: address=ipaddress.ip_address(raw)
    except ValueError:raise HTTPException(503,'Anfrage nicht erlaubt') from None
    if address.version==6 and address.ipv4_mapped is not None:address=address.ipv4_mapped
    if address.version==6:address=ipaddress.ip_network((address,64),strict=False).network_address
    slot=now//900
    return hmac.new(pepper,f'crew-auth-v1:{scope}:{slot}:{address.compressed}'.encode(),hashlib.sha256).hexdigest()

def require(ok,status=403):
    if not ok: raise HTTPException(status,'Anfrage nicht erlaubt')
def normalize(value):
    require(type(value)==str and re.fullmatch(r'[a-z][a-z0-9_]{2,23}',value),422)
    return value
def password(value):
    require(type(value)==str and 14<=len(value)<=128 and len(value.encode())<=512 and value.isprintable(),422)
    return value
def hash_password(value,salt):
    return hashlib.scrypt(value.encode(),salt=bytes.fromhex(salt),n=16384,r=8,p=2,dklen=32,maxmem=64*1024*1024).hex()
def digest(value): return hashlib.sha256(value.encode()).hexdigest()
def secret(): return secrets.token_urlsafe(32)
def credentials(db,username):
    return db.execute('select * from username_account where username=?',(username,)).fetchone()
def set_credentials(db,u,username,pw):
    recovery=secret(); salt=secrets.token_hex(16)
    db.execute('insert into username_account(person,username,salt,password_hash,recovery_hash) values(?,?,?,?,?)',(u,username,salt,hash_password(pw,salt),digest(recovery)))
    return recovery
def authenticate(db,op,p,now,clean,uid,media_enabled):
    require(enabled(),503)
    username=normalize(p['username']); pw=password(p['password'])
    q=db.execute
    row=credentials(db,username)
    recovery=None
    if op=='register':
        require(registration(),503)
        require(not row,409)
        require(q('select count(*) from person').fetchone()[0]<pilot_cap(),429)
        u=uid()
        q('insert into person(id,name) values(?,?)',(u,clean(p['name'],32)))
        recovery=set_credentials(db,u,username,pw)
    elif op=='login_username':
        salt=row['salt'] if row else '00'*16
        expected=row['password_hash'] if row else '00'*32
        match=hmac.compare_digest(hash_password(pw,salt),expected)
        require(row is not None and match,401)
        u=row['person']
    else:
        code=p['recoveryCode']
        require(type(code)==str and re.fullmatch(r'[A-Za-z0-9_-]{43}',code),422)
        expected=row['recovery_hash'] if row else '00'*32
        match=hmac.compare_digest(digest(code),expected)
        require(row is not None and match,401)
        u=row['person']; recovery=secret(); salt=secrets.token_hex(16)
        q('update username_account set salt=?,password_hash=?,recovery_hash=? where person=?',(salt,hash_password(pw,salt),digest(recovery),u))
    q('delete from session where person=?',(u,))
    q('delete from outbox where person=?',(u,))
    q('update person set device=null,push=0 where id=?',(u,))
    token=secret()
    q('insert into session values(?,?,?)',(digest(token),u,now+DAY*7))
    result=dict(token=token,mediaEnabled=bool(media_enabled()),username=username,usernameAccounts=True)
    if recovery: result['recoveryCode']=recovery
    return result
def claim(db,u,p):
    require(enabled(),503)
    name=normalize(p['username']); pw=password(p['password'])
    require(not db.execute('select 1 from username_account where username=? or person=?',(name,u)).fetchone(),409)
    recovery=set_credentials(db,u,name,pw)
    db.execute('delete from invite where login=?',(u,))
    return dict(username=name,recoveryCode=recovery)
def lookup(db,u,username,blocked):
    row=db.execute('select id,name,username from person join username_account on id=person where username=?',(normalize(username),)).fetchone()
    return dict(row) if row and row['id']!=u and not blocked(db,u,row['id']) else None
def profile(db,u,res):
    res['usernameAccounts']=enabled()
    if not enabled(): return res
    q=db.execute
    row=q('select username from username_account where person=?',(u,)).fetchone()
    res['username']=row[0] if row else None
    for direction,other,owner in [('incomingRequests','sender','recipient'),('outgoingRequests','recipient','sender')]:
        res[direction]=[dict(r) for r in q(f'select id,name,username from friend_request join person on id={other} left join username_account on person=id where {owner}=? order by name',(u,))]
    for friend in res.get('friends',[]):
        row=q('select username from username_account where person=?',(friend['id'],)).fetchone()
        friend['username']=row[0] if row else None
    return res
def forget_requests(db,a,b):
    db.execute('delete from friend_request where (sender=? and recipient=?) or (sender=? and recipient=?)',(a,b,b,a))
def mutate(db,u,p,op,now,blocked,friends):
    require(enabled(),503)
    q=db.execute
    if op=='friend_request':
        target=lookup(db,u,p['username'],blocked)
        # Uniform result: no existence leak through sending, no auto-accept on cross request.
        if not target:return {}
        v=target['id']
        if friends(db,u,v):return {}
        if q('select 1 from friend_request where (sender=? and recipient=?) or (sender=? and recipient=?)',(u,v,v,u)).fetchone():return {}
        require(q('select count(*) from friend_request where sender=?',(u,)).fetchone()[0]<30,429)
        require(q('select count(*) from friend_request where recipient=?',(v,)).fetchone()[0]<30,429)
        q('insert into friend_request values(?,?,?)',(u,v,now+7*DAY))
        return {}
    v=p.get('other')
    require(type(v)==str and v!=u and len(v)<=36)
    if op=='friend_cancel':
        q('delete from friend_request where sender=? and recipient=?',(u,v))
    elif op=='friend_decline':
        q('delete from friend_request where sender=? and recipient=?',(v,u))
    else:
        require(not blocked(db,u,v) and q('select 1 from friend_request where sender=? and recipient=?',(v,u)).fetchone())
        for person in (u,v): require(q('select count(*) from pair where a=? or b=?',(person,person)).fetchone()[0]<30,429)
        q('insert or ignore into pair values(?,?)',sorted((u,v)))
        forget_requests(db,u,v)
    return {}
