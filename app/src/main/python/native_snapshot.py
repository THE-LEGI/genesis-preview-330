"""Update 30: automatic encrypted copy of the private database before an update or a data migration.

The copy stays in app-private storage, is encrypted as a whole (AES-GCM, key derived from the
existing vault key) and never leaves the phone. Restoring first saves the current state, so a
restore can itself be undone. Nothing here sends data anywhere or runs on its own schedule.
"""
import os, json, re, time, secrets, sqlite3, struct, shutil, hashlib, pathlib
from contextlib import closing
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
from cryptography.hazmat.primitives.kdf.hkdf import HKDF
from cryptography.hazmat.primitives import hashes

MAGIC=b'GSNAP-1\0'
CHUNK=1024*1024
KEEP=3
NAME=re.compile(r'^snap-\d{8}T\d{6}Z-[0-9a-f]{6}$')
REASONS=('update','migration','before-restore','card')
_VERSION=re.compile(r'^\d{1,3}\.\d{1,3}\.\d{1,3}$')

def folder(root):
    path=pathlib.Path(root)/'pre-update'
    path.mkdir(mode=0o700,parents=True,exist_ok=True)
    os.chmod(path,0o700)
    return path

def _subkey(core):
    return HKDF(algorithm=hashes.SHA256(),length=32,salt=None,info=b'genesis pre-update snapshot v1').derive(core.vault_key())

def _key_id(key):
    # Identifies which vault key a copy belongs to without revealing the key.
    return hashlib.sha256(b'genesis snapshot id\0'+key).hexdigest()[:16]

def _encrypt(plain,target,key):
    head=MAGIC+secrets.token_bytes(8);aead=AESGCM(key);size=os.path.getsize(plain);index=0;done=0
    with open(plain,'rb') as src,open(target,'wb') as out:
        out.write(head)
        while True:
            block=src.read(CHUNK);done+=len(block);last=done>=size
            nonce=secrets.token_bytes(12)
            sealed=aead.encrypt(nonce,block,head+struct.pack('>QB',index,last))
            out.write(struct.pack('>I',len(sealed))+nonce+sealed);index+=1
            if last:break
        out.flush();os.fsync(out.fileno())

def _decrypt(source,target,key):
    """Authenticate every chunk; refuse reordered, truncated or extended files."""
    aead=AESGCM(key);digest=hashlib.sha256()
    with open(source,'rb') as src,(open(target,'wb') if target else open(os.devnull,'wb')) as out:
        head=src.read(16)
        if len(head)!=16 or head[:8]!=MAGIC:raise ValueError('Not a GENESIS update snapshot.')
        index=0
        while True:
            raw=src.read(4)
            if len(raw)!=4:raise ValueError('Snapshot is incomplete.')
            n=struct.unpack('>I',raw)[0]
            if not 16<=n<=CHUNK+16:raise ValueError('Snapshot is damaged.')
            nonce=src.read(12);sealed=src.read(n)
            if len(nonce)!=12 or len(sealed)!=n:raise ValueError('Snapshot is incomplete.')
            last=None
            for flag in (0,1):
                try:block=aead.decrypt(nonce,sealed,head+struct.pack('>QB',index,flag));last=flag;break
                except Exception:continue
            if last is None:raise ValueError('Snapshot does not belong to this installation or is damaged.')
            out.write(block);digest.update(block);index+=1
            if last:
                if src.read(1):raise ValueError('Snapshot has unexpected extra data.')
                break
        if target:out.flush();os.fsync(out.fileno())
    return digest.hexdigest()

def _check_plain(core,path):
    """Database integrity plus a sample of sealed fields that must open with the current vault key."""
    count=0
    with closing(sqlite3.connect(pathlib.Path(path).as_uri()+'?mode=ro',uri=True)) as c:
        if c.execute('PRAGMA quick_check').fetchone()[0]!='ok':raise ValueError('Database copy failed the integrity check.')
        tables={r[0] for r in c.execute("SELECT name FROM sqlite_master WHERE type='table'")}
        aead=AESGCM(core.vault_key())
        for table,cols in core.TEXT_FIELDS.items():
            if table not in tables:continue
            actual={r[1] for r in c.execute('PRAGMA table_info('+table+')')}
            for col in cols:
                if col not in actual:continue
                for raw, in c.execute('SELECT '+col+' FROM '+table+' WHERE substr('+col+',1,4)=? LIMIT 2',(core.ENC_MAGIC,)):
                    try:aead.decrypt(raw[4:16],raw[16:],core.ENC_MAGIC)
                    except Exception:raise ValueError('Encrypted fields in the copy do not open with this installation key.') from None
                    count+=1
        tables=len(tables)
    return {'tables':tables,'sealed_checked':count}

def _meta(path):
    try:
        data=json.loads(path.with_suffix('.json').read_text())
        return data if isinstance(data,dict) and data.get('name')==path.stem else None
    except (OSError,ValueError):return None

def _ordered(root):
    """Valid copies, newest first (several can share one second)."""
    found=[]
    for f in folder(root).glob('snap-*.gsnap'):
        m=_meta(f)
        if m and NAME.match(f.stem):found.append((int(m.get('ns',0)),f,m))
    return [(f,m) for _,f,m in sorted(found,key=lambda x:(x[0],x[1].name),reverse=True)]

def listing(root):
    return [{k:m.get(k) for k in ('name','created','reason','from_version','to_version','bytes','tables')} for _,m in _ordered(root)]

def _prune(root,keep=KEEP):
    for f,_ in _ordered(root)[keep:]:
        f.unlink(missing_ok=True);f.with_suffix('.json').unlink(missing_ok=True)
    for f in folder(root).glob('*.tmp'):
        if time.time()-f.stat().st_mtime>3600:f.unlink(missing_ok=True)

def take(core,root,reason,from_version='',to_version='',into=None):
    """Encrypted, verified copy of the live database. Returns its listing entry.
    into: another folder (Update 34: the owner's memory card); the phone's own copies are then left untouched."""
    if reason not in REASONS:raise ValueError('Unknown snapshot reason.')
    for v in (from_version,to_version):
        if v and not _VERSION.match(v):raise ValueError('Invalid version.')
    db=pathlib.Path(core.DB)
    if not db.is_file():return {'skipped':'no data'}
    path=pathlib.Path(into) if into else folder(root);size=db.stat().st_size
    if into:path.mkdir(parents=True,exist_ok=True)
    free=min(shutil.disk_usage(path).free,shutil.disk_usage(folder(root)).free)
    if free<size*2+32*1024*1024:
        raise ValueError('Not enough free storage for the automatic backup (needs about %d MB).'%((size*2)//(1024*1024)+32))
    stamp=time.strftime('%Y%m%dT%H%M%SZ',time.gmtime());name='snap-'+stamp+'-'+secrets.token_hex(3)
    plain=folder(root)/(name+'.db.tmp');sealed=path/(name+'.gsnap.tmp')      # Update 78: the unsealed copy never touches the card
    try:
        fd=os.open(plain,os.O_WRONLY|os.O_CREAT|os.O_EXCL,0o600);os.close(fd)
        with closing(sqlite3.connect(db)) as src,closing(sqlite3.connect(plain)) as dst:src.backup(dst)
        report=_check_plain(core,plain)
        key=_subkey(core)
        want=_sha(plain)
        fd=os.open(sealed,os.O_WRONLY|os.O_CREAT|os.O_EXCL,0o600);os.close(fd)
        _encrypt(plain,sealed,key)
        if _decrypt(sealed,None,key)!=want:raise ValueError('Backup verification failed.')
        meta={'name':name,'created':int(time.time()),'ns':time.time_ns(),'reason':reason,'from_version':from_version,'to_version':to_version,'bytes':os.path.getsize(sealed),'tables':report['tables'],'sealed_checked':report['sealed_checked'],'key_id':_key_id(key)}
        core.atomic_bytes(path/(name+'.json'),json.dumps(meta).encode())
        os.replace(sealed,path/(name+'.gsnap'))
    except BaseException:
        (path/(name+'.json')).unlink(missing_ok=True);raise
    finally:
        plain.unlink(missing_ok=True);sealed.unlink(missing_ok=True)
    if into:
        copies=sorted(path.glob('snap-*.gsnap'),key=lambda f:f.name,reverse=True)
        for old in copies[KEEP:]:
            old.unlink(missing_ok=True);old.with_suffix('.json').unlink(missing_ok=True)
    else:_prune(root)
    return {k:meta[k] for k in ('name','created','reason','from_version','to_version','bytes','tables')}

def _sha(path):
    h=hashlib.sha256()
    with open(path,'rb') as f:
        for block in iter(lambda:f.read(CHUNK),b''):h.update(block)
    return h.hexdigest()

def _open(core,root,name):
    if not isinstance(name,str) or not NAME.match(name):raise ValueError('Choose a listed backup.')
    path=folder(root)/(name+'.gsnap');meta=_meta(path)
    if meta is None or not path.is_file() or path.is_symlink():raise ValueError('Backup not found.')
    key=_subkey(core)
    if meta.get('key_id')!=_key_id(key):raise ValueError('This backup belongs to a different installation key.')
    return path,key

def owner_hash(core,root,name):
    """Owner passphrase record stored in a snapshot, for restoring while the current data cannot be unlocked."""
    path,key=_open(core,root,name);plain=folder(root)/(name+'-check.db.tmp')
    try:
        _decrypt(path,plain,key)
        with closing(sqlite3.connect(plain.as_uri()+'?mode=ro',uri=True)) as c:
            row=c.execute("SELECT value FROM settings WHERE name='owner_password_hash'").fetchone()
        return row[0] if row else ''
    finally:plain.unlink(missing_ok=True)

def restore(core,root,name,current_version=''):
    """Replace the live database with a verified snapshot. The current state is saved first."""
    path,key=_open(core,root,name)
    db=pathlib.Path(core.DB);size=path.stat().st_size
    if shutil.disk_usage(folder(root)).free<size*3+32*1024*1024:raise ValueError('Not enough free storage to restore safely.')
    plain=folder(root)/(name+'-restore.db.tmp')
    try:
        _decrypt(path,plain,key)
        _check_plain(core,plain)
        safety=take(core,root,'before-restore',current_version if _VERSION.match(current_version or '') else '') if db.is_file() else None
        with closing(sqlite3.connect(plain.as_uri()+'?mode=ro',uri=True)) as src,closing(sqlite3.connect(db,timeout=15)) as dst:src.backup(dst)
        with closing(sqlite3.connect(db)) as c:
            if c.execute('PRAGMA quick_check').fetchone()[0]!='ok':raise ValueError('Restored database failed the integrity check. The copy saved just before is kept.')
    finally:plain.unlink(missing_ok=True)
    return {'restored':name,'safety':safety['name'] if safety and 'name' in safety else ''}

def restore_from(core,root,path,current_version=''):
    """Update 78: the same with a copy of this kind that lies somewhere else, for example on the memory card. It is brought here for that moment."""
    path=pathlib.Path(path);name=path.stem
    if path.suffix!='.gsnap' or not NAME.match(name) or path.is_symlink() or not path.is_file() or _meta(path) is None:raise ValueError('Backup not found.')
    here=folder(root)/path.name
    if here.exists():return restore(core,root,name,current_version)
    if shutil.disk_usage(folder(root)).free<path.stat().st_size*4+32*1024*1024:raise ValueError('Not enough free storage to restore safely.')
    try:
        shutil.copyfile(path,here);shutil.copyfile(path.with_suffix('.json'),here.with_suffix('.json'))
        return restore(core,root,name,current_version)
    finally:
        here.unlink(missing_ok=True);here.with_suffix('.json').unlink(missing_ok=True)

def version_marker(root):
    try:
        raw=(folder(root)/'last-version').read_text().strip()
        return raw if _VERSION.match(raw) else ''
    except OSError:return ''

def set_version_marker(core,root,version):
    core.atomic_bytes(folder(root)/'last-version',(version+'\n').encode())

def first_start(core,root):
    """On the first start of a new app version, copy the data before any migration touches it."""
    version=core.VERSION;previous=version_marker(root)
    if previous==version:return None
    if not pathlib.Path(core.DB).is_file() or not pathlib.Path(core.VAULT_KEY).is_file():
        set_version_marker(core,root,version);return None
    result=take(core,root,'migration',previous,version)
    set_version_marker(core,root,version)
    return result
