"""Owner-initiated offline maintenance. No generated code execution or network I/O.
Only fixed, reversible session-cache recovery is automated. All source changes use
existing worker, source review, signed build and Android installation gates.
"""
import collections, hmac, json, re, shutil, sqlite3, time
from contextlib import closing
import native_cognition as cognition
import native_english
import native_evolution as evolution
import native_lab as lab

ORIGIN='GENESIS local maintenance'
LEDGER_LIMIT=16
LEDGER_BYTES=32768
SIGNALS={
 'length':('Incomplete responses','Reproduce truncated local or online responses and distinguish output budget from model failure. Add a regression for complete responses; preserve resource limits.'),
 'timeout':('Generation timeouts','Compare cold and warm generation, identify the phase that timed out and add a regression for cancellation and completion. Do not remove resource limits.'),
 'decode':('Inference engine errors','Reproduce the recorded decode failure with a compatible model. Add a regression for engine error handling, cancellation and safe model reload.'),
 'output':('Incomplete engine output','Reproduce the output error; test partial output reporting and clean recovery.'),
 'identity':('Identity inconsistency','Reproduce identity inconsistency with fixed local fixtures; add regressions for factual self-description and tool capability limits.'),
 'arithmetic':('Arithmetic inconsistency','Reproduce the inconsistent calculation with exact arithmetic fixtures and add a regression. Preserve ordinary chat routing.'),
 'other warning':('Other recorded warnings','Inspect the specific warning locally and reproduce it before modifying code. Add a targeted regression for the verified cause.')}
COMMANDS={'run maintenance cycle','maintenance report','maintenance history','apply safe repair','prepare repair task','create repair checkpoint','verify repair checkpoint','prepare software rollback'}

def answer(text,problem=''):
    return {'answer':text,'origin':ORIGIN,'problem':problem}

def ledger_path(core):return core.DB.parent/'native-maintenance1400.enc'

def ledger(core):
    p=ledger_path(core)
    if not p.exists() and not p.is_symlink():return []
    if p.is_symlink() or not p.is_file() or p.stat().st_size>LEDGER_BYTES:raise ValueError('Maintenance history is invalid; existing record preserved.')
    try:
        raw=p.read_bytes()
        if not raw.startswith(core.ENC_MAGIC):raise ValueError()
        rows=json.loads(core.unpack_text(raw))
        if not isinstance(rows,list) or len(rows)>LEDGER_LIMIT:raise ValueError()
        for r in rows:
            if not isinstance(r,dict) or set(r)!={'time','version','action','state','priority','sample','count'}:raise ValueError()
            if type(r['time']) is not int or r['time']<0 or r['action'] not in ('audit','cache recovery','checkpoint') or r['state'] not in ('ok','attention','blocked') or r['priority'] not in (*SIGNALS,'vault','storage','reasoning','none','cache','checkpoint') or any(type(r[k]) is not int or not 0<=r[k]<=200 for k in ('sample','count')) or not isinstance(r['version'],str) or len(r['version'])>16:raise ValueError()
        return rows
    except Exception:raise ValueError('Maintenance history cannot be authenticated; existing record preserved.') from None

def append(core,action,state,priority='none',sample=0,count=0):
    rows=ledger(core);rows.append({'time':int(time.time()),'version':core.VERSION,'action':action,'state':state,'priority':priority,'sample':sample,'count':count})
    blob=core.seal_text(json.dumps(rows[-LEDGER_LIMIT:],separators=(',',':')))
    if len(blob)>LEDGER_BYTES:raise ValueError('Maintenance record too large.')
    core.atomic_bytes(ledger_path(core),blob)

# ---- Update 78: the size of the database file. SQLite keeps the room of deleted data in the file, for later; after a large deletion that can be most of it.
WORTH=4*1024*1024          # less than this, or less than a quarter of the file, is not worth the work
RESERVE=64*1024*1024       # what stays free on the phone besides the two copies SQLite may need meanwhile
_rest_until=0.0            # after a failure: the next try, by time.monotonic
_SHRINK=re.compile(r'(?:bitte |please )?(?:räume? (?:deine |die )?(?:datenbank|gedächtnisdatei) auf|(?:verkleiner[en]?|komprimier[en]?) (?:deine |die )?(?:datenbank|gedächtnisdatei)|(?:deine |die )?(?:datenbank|gedächtnisdatei) (?:aufräumen|verkleinern|komprimieren)|(?:compact|shrink|tidy(?: up)?|clean up) (?:your |the )?(?:database|memory file))')     # the same words stand in LocalMemoryRoute.java, so that an online chat never gets this wish

def loose(core):
    """(size of the database file, how much of it belongs to deleted data)"""
    with closing(sqlite3.connect(core.DB.as_uri()+'?mode=ro',uri=True,timeout=0.25)) as c:
        page,pages,free=(c.execute('PRAGMA '+name).fetchone()[0] for name in ('page_size','page_count','freelist_count'))
    return page*pages,page*free

def tidy(core,wanted=lambda:False,asked=False):
    """Gives the room of deleted data back to the phone and returns how many bytes that were. SQLite writes the database anew and puts it in the place of the old one in one step:
    after a power cut the file is the old one or the new one, never half of one. wanted: somebody needs her; the work ends at once and nothing has changed."""
    global _rest_until
    if not asked and time.monotonic()<_rest_until:return 0
    try:
        size,free=loose(core)
        if free<(1 if asked else max(WORTH,size//4)):return 0
        if shutil.disk_usage(core.DB.parent).free<2*size+RESERVE:
            if asked:raise ValueError('Not enough free storage to make the database smaller.')
            _rest_until=time.monotonic()+3600;return 0
        if wanted():return 0
        with closing(sqlite3.connect(core.DB,timeout=0.25,isolation_level=None)) as c:
            c.execute('PRAGMA secure_delete=ON');c.set_progress_handler(lambda:int(wanted()),50);c.execute('VACUUM')
        return max(0,size-core.DB.stat().st_size)
    except (sqlite3.Error,OSError):
        if asked:raise ValueError('The database is in use right now. Try again in a moment.') from None
        if not wanted():_rest_until=time.monotonic()+3600          # not again every minute
        return 0

def shrink(core):
    """The owner asked for it."""
    german=native_english.language()=='de';before,_=loose(core);gone=tidy(core,asked=True)
    mb=lambda n:f'{n/1048576:.1f} MB'.replace('.',',') if german else f'{n/1048576:.1f} MB'
    if gone<104858:return answer(f'Meine Datenbank ist {mb(before)} groß. Darin ist nichts, was ich freigeben kann.' if german else f'My database is {mb(before)} in size. There is nothing in it that I can give back.')
    return answer(f'Erledigt. Meine Datenbank ist jetzt {mb(before-gone)} groß, vorher waren es {mb(before)}. Es ist nichts verloren gegangen.' if german else f'Done. My database is now {mb(before-gone)} in size; it was {mb(before)}. Nothing was lost.')

def patience(core):
    """Seconds a check of the whole file may take: a large memory on a slow phone needs longer than a small one."""
    return min(120.0,2.0+core.DB.stat().st_size/(20*1024*1024))

def db_probe(core):
    """Read-only bounded SQLite integrity and encrypted-field authentication sample."""
    if core.DB.is_symlink() or not core.DB.is_file():return 'blocked','Vault database missing or not a regular file.'
    try:
        p=core.VAULT_KEY
        if p.is_symlink() or not p.is_file() or p.stat().st_size!=32 or p.stat().st_mode & 0o077:return 'blocked','Vault key missing or invalid; never generate a replacement.'
        key=core.read_private_file(p,32)
        if not hmac.compare_digest(key,core.vault_key()):return 'blocked','Stored vault key differs from active key; do not overwrite data.'
        deadline=time.monotonic()+patience(core)
        with closing(sqlite3.connect(core.DB.as_uri()+'?mode=ro',uri=True,timeout=0.25)) as c:
            c.execute('PRAGMA query_only=ON')
            c.set_progress_handler(lambda: int(time.monotonic()>deadline),1000)
            if c.execute('PRAGMA quick_check(1)').fetchone()!=('ok',):return 'blocked','SQLite integrity check failed; preserve existing backups.'
            required={'settings','notes','history','identity','turn_provenance210','native_cognitive900','native_learning2200','native_evolution2300'}
            names={r[0] for r in c.execute("SELECT name FROM sqlite_master WHERE type='table'")}
            if not required<=names:return 'blocked','Required vault schema is missing.'
            checked=0
            for table,field in [('notes','body'),('history','prompt'),('history','answer'),('native_cognitive900','body'),('native_learning2200','body'),('native_evolution2300','body'),('turn_provenance210','body')]:
                # Sample the latest two records only; never load arbitrary-size blobs.
                for size,raw in c.execute(f'SELECT length({field}), CASE WHEN length({field})<=1048576 THEN {field} ELSE NULL END FROM {table} ORDER BY rowid DESC LIMIT 2'):
                    if raw is None or size is None:return 'blocked','Vault sample too large or missing; needs manual verification.'
                    if not isinstance(raw,bytes) or not raw.startswith(core.ENC_MAGIC):return 'blocked','Sample contains a non-encrypted field; do not rewrite it automatically.'
                    core.unpack_text(raw);checked+=1
            return 'ok',f'SQLite quick check passed; {checked} recent encrypted fields authenticated (sample only).'
    except sqlite3.OperationalError:return 'attention','Vault check busy, unavailable or exceeded its time budget; retry later.'
    except Exception:return 'blocked','Vault authentication or integrity check failed; preserve existing data and backups.'


def storage_probe(core):
    try:
        free=shutil.disk_usage(core.DB.parent).free;need=max(16*1024*1024,core.DB.stat().st_size*4)
        return ('ok' if free>=need else 'attention'),f'Internal storage: {free//(1024*1024)} MiB free; checkpoint estimate {need//(1024*1024)} MiB. SD-card access not tested.'
    except OSError:return 'attention','Internal storage could not be measured.'

def regressions():
    tests=[('identity mismatch',lambda:bool(evolution.response_problem('I am ChatGPT.'))),('exact arithmetic',lambda:'= 14.' in evolution.compound_numeric_reply('Calculate 2+3*4')['answer']),('division by zero',lambda:'undefined' in evolution.compound_numeric_reply('Calculate 1 / (2 - 2)')['answer']),('false mathematical claim',lambda:bool(evolution.math_claim_problem('127 × 34 = 306.'))),('correct claim',lambda:not evolution.math_claim_problem('127 × 34 = 4318.')),('command isolation',lambda:command(None,'"apply safe repair"') is None)]
    failed=[]
    for name,test in tests:
        try:passed=test() is True
        except Exception:passed=False
        if not passed:failed.append(name)
    return len(tests),failed

def inspect(core):
    vault,vault_msg=db_probe(core);storage,storage_msg=storage_probe(core);total,failed=regressions()
    counts=collections.Counter();sample=0
    if vault=='ok':
        try:counts,sample,_,_=cognition.failure_sample(core)
        except Exception:vault='attention';vault_msg+=' Recorded response metadata unavailable.'
    priority='vault' if vault!='ok' else 'storage' if storage!='ok' else 'reasoning' if failed else sorted(counts,key=lambda k:(-counts[k],k))[0] if counts else 'none'
    state='blocked' if vault=='blocked' else 'attention' if priority!='none' else 'ok'
    try:size,free=loose(core);room=f'Database file: {size/1048576:.1f} MiB, {free/1048576:.1f} MiB of it left by deleted data. It is given back while the phone is charging, or say: Compact your database.'
    except (sqlite3.Error,OSError):room='Database file: size not measured.'
    return {'vault':vault,'storage':storage,'state':state,'priority':priority,'sample':sample,'count':counts.get(priority,0),'lines':[vault_msg,storage_msg,room,f'Deterministic regression checks: {total-len(failed)}/{total} passed.'+(' Failed: '+', '.join(failed) if failed else ''),f'Recorded model-response sample: {sample}; '+(', '.join(f'{k}: {v}' for k,v in sorted(counts.items())) if counts else 'no classified failure signals.'),'Session research cache: '+str(len(lab._CACHE))+' item(s).']}

def proposal(s):
    priority=s['priority']
    if priority in SIGNALS:
        title,task=SIGNALS[priority]
        if priority=='other warning':return 'Next: '+task+' No generic code change is justified.'
        return f'Proposed repair: {title} ({s["count"]}/{s["sample"]} recorded responses; symptom, not proven cause).\nDevelop: {task}\nSubmit this exact task only if you want to send it to the configured worker. No job started.'
    if priority=='vault':return 'Next: retry the vault check if busy, or preserve existing data and verify an available backup. No automatic database repair.'
    if priority=='storage':return 'Next: free internal storage without deleting GENESIS data or models. Repeat maintenance.'
    if priority=='reasoning':return 'Develop: Reproduce the failing deterministic reasoning regression in local fixtures, fix the cause and preserve existing checks. No job started.'
    return 'No measured defect justifies a software change. Review actual device use before developing a fix.'

def audit(core,save):
    s=inspect(core)
    lines=['GENESIS maintenance · offline checks',*s['lines'],proposal(s)]
    if save:
        if s['vault']=='ok':
            try:append(core,'audit',s['state'],s['priority'],s['sample'],s['count']);lines.append('Encrypted maintenance record saved.')
            except Exception:lines.append('Maintenance history could not be saved; existing record preserved.')
        else:lines.append('History not written because vault verification was incomplete.')
    lines.append('No source edits, APK changes or external requests. Not an Android runtime or general intelligence benchmark.')
    return answer('\n\n'.join(lines),'Maintenance needs attention; review the reported evidence.' if s['state']!='ok' else '')

def recover_cache(core):
    # The existing lab cache is derived and ephemeral; do not touch stored notes or settings.
    v,_=db_probe(core)
    if v!='ok':return answer('Cache recovery blocked until the vault check passes. Nothing changed.','Vault check incomplete.')
    # Validate ledger before changing cache; a corrupt ledger is not silently replaced.
    ledger(core)
    before=len(lab._CACHE);lab.clear();after=len(lab._CACHE)
    state='ok' if after==0 else 'blocked'
    recorded=True
    try:append(core,'cache recovery',state,'cache',before,after)
    except Exception:recorded=False
    return answer(f'Session research cache recovery: {before} → {after} items. '+('Verified empty.' if after==0 else 'Recovery not verified.')+' Saved notes, chat history and software were not changed. '+('Encrypted recovery result saved.' if recorded else 'Recovery result could not be saved.'),'' if state=='ok' and recorded else 'Cache recovery or its record needs review.')

def verify_checkpoint(core,selected=None):
    try:
        directory=core.BACKUP_DIR
        if directory.is_symlink():raise ValueError()
        paths=[directory/n for n in ('snapshot-a.gvault','snapshot-b.gvault')]
        candidates=[p for p in paths if p.is_file() and not p.is_symlink()]
        if not candidates:return answer('No local checkpoint found. Say Create repair checkpoint.','No local backup available.')
        p=selected if selected is not None else max(candidates,key=lambda x:x.stat().st_mtime_ns)
        if p not in candidates:raise ValueError()
        if p.stat().st_size>core.BACKUP_MAX+256:raise ValueError()
        payload=core.backup_decrypt(p.read_bytes());r=core.inspect_vault_payload(payload)
        return answer(f'Latest local checkpoint authenticated. SQLite integrity: {r["integrity"]}; {r["encrypted_samples_verified"]} encrypted samples verified. This is a same-key data backup, not a portable backup or APK rollback. No live data changed.')
    except Exception:return answer('Latest local checkpoint could not be authenticated. Existing backups preserved.','Checkpoint verification failed.')

def create_checkpoint(core):
    s=inspect(core)
    if s['vault']!='ok' or s['storage']!='ok':return answer('Checkpoint blocked by vault or storage check; existing backups preserved.','Resolve maintenance issue first.')
    ledger(core)
    directory=core.BACKUP_DIR
    paths=[directory/n for n in ('snapshot-a.gvault','snapshot-b.gvault')]
    if directory.is_symlink() or any(p.is_symlink() for p in paths):return answer('Unsafe checkpoint path; nothing changed.','Checkpoint path invalid.')
    def fingerprint(p):
        if not p.exists():return None
        st=p.stat();return (st.st_ino,st.st_mtime_ns,st.st_size)
    before={p:fingerprint(p) for p in paths}
    if not core.local_backup(force=True):return answer('Checkpoint was not created. Protection may be disabled, storage limited or backup validation failed. Existing backups preserved.','Check backup protection and storage.')
    changed=[p for p in paths if fingerprint(p)!=before[p] and p.is_file()]
    r=verify_checkpoint(core,changed[0]) if len(changed)==1 else answer('Checkpoint write could not be uniquely verified. Existing backups retained.','Checkpoint verification incomplete.')
    try:append(core,'checkpoint','blocked' if r['problem'] else 'ok','checkpoint')
    except Exception:r['answer']+=' Maintenance history could not be saved.';r['problem']=r['problem'] or 'Checkpoint record not saved.'
    return r

def command(core,text):
    if not isinstance(text,str):return None
    t=text.strip().casefold()
    if _SHRINK.fullmatch(t.rstrip(' .!').replace('ae','ä')):return shrink(core)
    if t not in COMMANDS:return None
    if t=='run maintenance cycle':return audit(core,True)
    if t=='maintenance report':return audit(core,False)
    if t=='prepare repair task':return answer(proposal(inspect(core)))
    if t=='apply safe repair':return recover_cache(core)
    if t=='create repair checkpoint':return create_checkpoint(core)
    if t=='verify repair checkpoint':return verify_checkpoint(core)
    if t=='maintenance history':
        rows=ledger(core)
        return answer('Encrypted maintenance history (latest '+str(len(rows))+' records)\n'+('\n'.join(f'{time.strftime("%Y-%m-%d %H:%M UTC",time.gmtime(r["time"]))} · {r["version"]} · {r["action"]} · {r["state"]} · {r["priority"]} · {r["count"]}/{r["sample"]}' for r in reversed(rows)) if rows else 'No recorded maintenance cycles.'))
    return answer('Software rollback plan · not executed\n1. Create and verify a local repair checkpoint; export a portable encrypted backup using the existing backup menu for device-loss protection.\n2. Identify the last successful signed release and compare its exact Git commit with current main.\n3. Prepare a reviewed forward-version recovery candidate reverting only the faulty changes; keep data migrations, privacy and signing protections compatible.\n4. Run existing baseline and candidate tests, then the signed Android build. Approve only after reviewing results.\n5. Do not uninstall GENESIS or force an APK downgrade. No source was changed; rollback is not automatic.')
