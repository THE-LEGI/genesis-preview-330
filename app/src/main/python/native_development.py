"""Persistent, explicitly scoped MCP development jobs. Never executes code on device."""
import base64, hashlib, json, os, re, secrets, tempfile
import native_nexus as nexus

TOOLS={'genesis_develop','genesis_job_status','genesis_job_cancel','genesis_job_chunk'}
TERMINAL={'ready','failed','cancelled','interrupted'}
STATES=TERMINAL|{'queued','running','cancelling'}
MAX_PACKAGE=8*1024*1024
CHUNK=131072

def _read(core,path,limit):
    if not path.exists() and not path.is_symlink():return None
    if path.is_symlink() or not path.is_file() or path.stat().st_size>limit:raise ValueError('Invalid encrypted development record.')
    try:
        raw=path.read_bytes()
        if not raw.startswith(core.ENC_MAGIC):raise ValueError()
        obj=json.loads(core.unpack_text(raw))
        if not isinstance(obj,dict):raise ValueError()
        return obj
    except Exception:raise ValueError('Development record cannot be decrypted. Reconnect or recover.') from None

def _save(core,path,obj):core.atomic_bytes(path,core.seal_text(json.dumps(obj,ensure_ascii=True,allow_nan=False)))
def settings_path(root):return root/'native-mcp-settings.enc'
def job_path(root):return root/'native-development-job.enc'
def candidate_path(root):return root/'native-development-candidate.gupdate'

def settings(core,root):
    s=_read(core,settings_path(root),16384)
    if s is None:return None
    if set(s)!={'url','token','auto'} or type(s['auto']) is not bool:raise ValueError('Invalid saved MCP settings.')
    nexus.endpoint(s['url']);nexus.token(s['token'],True)
    if s['auto'] and not s['token']:raise ValueError('Authenticated worker required.')
    return s

def configure(core,root,url,token,auto):
    nexus.endpoint(url);nexus.token(token,True)
    if type(auto) is not bool or auto and not token:raise ValueError('Automatic development requires an authenticated worker.')
    old=settings(core,root)
    if old and (old['url'],old['token'])!=(url,token):
        job_path(root).unlink(missing_ok=True);candidate_path(root).unlink(missing_ok=True)
    _save(core,settings_path(root),{'url':url,'token':token,'auto':auto})

def disable(core,root):
    s=settings(core,root)
    if s and s['auto']:_save(core,settings_path(root),dict(s,auto=False))

def disconnect(root):
    for p in (settings_path(root),job_path(root),candidate_path(root)):p.unlink(missing_ok=True)

def restore(core,root,session,epoch):
    s=settings(core,root)
    if not session.status()['mcp_configured'] and s:session.configure('mcp',s['url'],s['token'],epoch)
    return s

def job(core,root):
    j=_read(core,job_path(root),32768)
    if j is None:return None
    if not re.fullmatch(r'[a-f0-9]{32}',str(j.get('id',''))) or j.get('state') not in STATES|{'unknown'}:raise ValueError('Invalid development job record.')
    return j

def _invoke(session,name,args,epoch):
    if name not in TOOLS:raise ValueError('Unsupported development operation.')
    state=session.mcp
    if state is None or not state.get('ready') or name not in state['tools']:
        session.list_tools(epoch)
        state=session.mcp
    if not TOOLS.issubset(state['tools']):raise ValueError('Connected MCP server does not implement the complete GENESIS worker protocol.')
    r=session.rpc(state,'tools/call',{'name':name,'arguments':args},epoch)
    if r.get('isError') or not isinstance(r.get('structuredContent'),dict):raise ValueError('Worker returned no valid structured result. Check status before retrying.')
    session.alive(epoch)
    return r['structuredContent']

def _validate(r,j):
    if r.get('id')!=j['id'] or r.get('state') not in STATES:raise ValueError('Unexpected development job response.')
    state=r['state']; report=r.get('report','')
    if not isinstance(report,str):raise ValueError('Invalid worker report.')
    out=dict(j,state=state,report=report[:6000])
    if state=='ready':
        size=r.get('size');sha=r.get('sha256');target=r.get('target');base=r.get('base')
        if type(size) is not int or not 64<=size<=MAX_PACKAGE or not isinstance(sha,str) or not re.fullmatch(r'[a-f0-9]{64}',sha) or not all(isinstance(v,str) and re.fullmatch(r'\d{1,3}\.\d{1,3}\.\d{1,3}',v) for v in (target,base)):
            raise ValueError('Invalid candidate metadata.')
        out.update(size=size,sha256=sha,target=target,base=base)
    return out

def command(core,root,session,epoch,operation,text=''):
    s=restore(core,root,session,epoch)
    if not s or not s['auto']:raise ValueError('Connect an authenticated development worker and enable its standing permission in NEXUS first.')
    # Never let a session-only replacement inherit the saved worker permission.
    if not session.mcp or (session.mcp['url'],session.mcp['token'])!=(s['url'],s['token']):raise ValueError('Saved worker connection differs from the active connection. Reconnect.')
    j=job(core,root)
    if operation=='start':
        text=text.strip()
        if not 1<=len(text)<=1800:raise ValueError('Enter a development task of 1–1800 characters.')
        if j and j['state'] not in TERMINAL:raise ValueError('A development request may still be running. Use Development status or Cancel development.')
        # Save id before sending; ambiguous network failures never create a new job automatically.
        j={'id':secrets.token_hex(16),'state':'unknown','report':'Submission not yet confirmed.'}
        _save(core,job_path(root),j);candidate_path(root).unlink(missing_ok=True)
        r=_invoke(session,'genesis_develop',{'id':j['id'],'task':text,'base':core.VERSION},epoch)
    else:
        if not j:raise ValueError('No development job recorded.')
        name='genesis_job_cancel' if operation=='cancel' else 'genesis_job_status'
        if operation not in ('status','cancel','fetch'):raise ValueError('Unknown development command.')
        r=_invoke(session,name,{'id':j['id']},epoch)
    j=_validate(r,j);_save(core,job_path(root),j)
    result={'answer':'Development worker · '+j['state']+'\nJob: '+j['id']+'\n'+j['report']+'\nWorker-reported evidence; not independent device or release validation.','origin':'GENESIS development worker · external untrusted report'}
    if operation=='fetch':
        if j['state']!='ready':raise ValueError('Worker has not produced a ready candidate.')
        if j['base']!=core.VERSION:raise ValueError('Candidate base differs from installed GENESIS. Do not submit.')
        fd,tmp=tempfile.mkstemp(prefix='development-',dir=root)
        try:
            h=hashlib.sha256();offset=0
            with os.fdopen(fd,'wb') as f:
                while offset<j['size']:
                    session.alive(epoch)
                    chunk=_invoke(session,'genesis_job_chunk',{'id':j['id'],'offset':offset,'length':min(CHUNK,j['size']-offset)},epoch)
                    if chunk.get('id')!=j['id'] or chunk.get('offset')!=offset:raise ValueError('Candidate chunk sequence mismatch.')
                    raw=chunk.get('data')
                    if not isinstance(raw,str) or len(raw)>174764:raise ValueError('Invalid candidate chunk.')
                    b=base64.b64decode(raw,validate=True)
                    if len(b)!=min(CHUNK,j['size']-offset):raise ValueError('Candidate chunk length mismatch.')
                    f.write(b);h.update(b);offset+=len(b)
                f.flush();os.fsync(f.fileno())
            if h.hexdigest()!=j['sha256']:raise ValueError('Candidate transfer checksum mismatch.')
            session.alive(epoch);os.replace(tmp,candidate_path(root))
        finally:
            if os.path.exists(tmp):os.unlink(tmp)
        result['candidate']=True;result['answer']+='\nCandidate downloaded and transfer checksum verified. Source review and signed build still required.'
    return result
