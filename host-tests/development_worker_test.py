"""Host integration: real Git snapshot and package bytes; simulated model and sandbox, no network."""
import base64, hashlib, json, pathlib, re, struct, subprocess, sys, tempfile, time
from unittest.mock import patch
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/'app/src/main/python'))
import native_bridge as b,native_nexus as n,native_development as d
import nexus_worker as w
count=0
def ok(x,label):
 global count
 assert x,label
 count+=1;print('PASS',label,flush=True)
def rejects(fn,label):
 try:fn()
 except (ValueError,w.WorkerError):ok(True,label)
 else:raise AssertionError(label)
path=w.PREFIX_P+'native_intents.py'
BASE=re.search(r"(?m)^VERSION='([^']+)'",(pathlib.Path(__file__).resolve().parents[1]/w.CORE).read_text()).group(1)
TARGET,CODE=w.next_version(BASE)
class AI:
 def __init__(self):self.calls=[]
 def ask(self,instructions,data,schema):
  self.calls.append(data)
  if schema==w.PLAN_SCHEMA:return {'paths':[path],'summary':'Improve fixture'}
  text='return 3' if 'previous_test_failure' in data else 'return 2'
  return {'summary':'Test fixture only','edits':[{'path':path,'old':'return 1','new':text}]}
def wait(worker,id):
 for _ in range(500):
  r=worker.status(id)
  if r['state'] in w.TERMINAL and worker.active is None:return r
  time.sleep(.01)
 raise AssertionError('Fixture timed out')
with tempfile.TemporaryDirectory() as temp:
 root=pathlib.Path(temp);repo=root/'repo';repo.mkdir()
 files={path:b'def fixture():\n    return 1\n',w.CORE:("VERSION='"+BASE+"'\n").encode(),w.GRADLE:("android {\n    versionName '"+BASE+"'\n    versionCode "+str(CODE-1)+"\n}\n").encode(),w.NOTES:b'Fixture release notes\n'}
 for p,v in files.items():
  dest=repo/p;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_bytes(v)
 subprocess.run(['git','init','-q',str(repo)],check=True);subprocess.run(['git','-C',str(repo),'add','.'],check=True);subprocess.run(['git','-C',str(repo),'-c','user.name=Fixture','-c','user.email=fixture@example.invalid','commit','-qm','Initial fixture'],check=True)
 ok(w.next_version('6.4.0')==('6.4.1',60401),'version transition')
 rejects(lambda:w.next_version('6.4.99'),'no version rollover')
 ok(not w.eligible(w.CORE) and not w.eligible('.github/workflows/android-build.yml') and not w.eligible(w.PREFIX_J+'BuildSubmit.java'),'protected source paths excluded')
 rejects(lambda:w.edits({'summary':'x','edits':[{'path':path,'old':'return','new':'pass'}]}, {path:'return\nreturn\n'}),'ambiguous edit anchor blocked')
 rejects(lambda:w.edits({'summary':'x','edits':[{'path':w.CORE,'old':'1','new':'2'}]}, {w.CORE:'1'}),'protected edits blocked')
 rejects(lambda:w.edits({'summary':'x','edits':[{'path':path,'old':'nope','new':'2'}]}, {path:'1'}),'missing anchor blocked')
 ai=AI();attempts=[]
 def check(source,image,command,cancel):
  attempts.append((source/path).read_bytes());ok(TARGET.encode() in (source/w.CORE).read_bytes(),'candidate version present during check')
  return b'return 3' in attempts[-1], 'fixture checker says expected return 3'
 worker=w.Worker(repo,root/'state',ai,'unused',['unused'],check_fn=check)
 id='a'*32;job=worker.start(id,'Improve fixture',BASE);ok(job['state']=='queued','job accepted')
 r=wait(worker,id);ok(r['state']=='ready' and len(attempts)==2,'one repair then candidate')
 ok('previous_test_failure' in ai.calls[-1],'repair receives bounded diagnostic')
 ok((repo/path).read_bytes()==files[path] and (repo/w.CORE).read_bytes()==files[w.CORE],'source repository unchanged')
 ok(worker.start(id,'Improve fixture',BASE)['state']=='ready' and len(attempts)==2,'same job idempotent')
 rejects(lambda:worker.start(id,'different',BASE),'duplicate ID cannot change task')
 payload=base64.b64decode(worker.chunk(id,0,r['size'])['data']);ok(hashlib.sha256(payload).hexdigest()==r['sha256'],'candidate chunk digest')
 ok(hashlib.sha256(payload[:-32]).digest()==payload[-32:],'native package checksum')
 pos=0
 def field():
  global pos
  size=struct.unpack_from('>i',payload,pos)[0];pos+=4;value=payload[pos:pos+size];pos+=size;return value
 ok((field(),field(),field())==(b'GENESIS-GUPDATE-1',BASE.encode(),TARGET.encode()),'native package header');field();total=struct.unpack_from('>i',payload,pos)[0];pos+=4
 entries={}
 for _ in range(total):
  p,oid,data=field().decode(),field().decode(),field();entries[p]=data;ok(oid==w.blob(files[p]),'exact old blob '+p)
 ok(entries[path].endswith(b'return 3\n') and set(entries)==set(files),'only scoped edits and version files')
 rejects(lambda:worker.chunk(id,r['size'],1),'out of range chunk rejected')
 rejects(lambda:worker.start('../bad','task','6.4.0'),'invalid job id rejected')
 bad='b'*32;worker.start(bad,'Wrong baseline','6.3.0');ok(wait(worker,bad)['state']=='failed','stale baseline rejected')
 ok(not (root/'state'/(bad+'.gupdate')).exists(),'failed task has no candidate')
 # Local client/bridge with fixture MCP transport backed by the real worker.
 device=root/'device';b.configure(device);pw='Genesis-development-owner-123456'
 def c(command,**data):return json.loads(b.dispatch(command,json.dumps(data)))
 def invoke(op,text=''):return c('development_job',operation=op,text=text,confirmed=True)
 ok('error' in invoke('status'),'locked client refuses worker')
 c('create',password=pw,confirm=pw);c('research_online',enabled=True,password=pw,confirmed=True)
 settings=dict(kind='mcp',value='https://worker.example.com/mcp',token='fixture-worker-token-123',password=pw,confirmed=True,save=True,worker=True)
 ok('error' in c('nexus_connect',**settings),'protected mode does not silently permit worker')
 c('convenience_mode',required=False,password=pw,confirmed=True);settings['password']=''
 ok('error' in c('nexus_connect',**dict(settings,token='')),'authenticated worker required')
 ok('answer' in c('nexus_connect',**settings) and c('nexus_status')['worker_enabled'],'one-time worker setup')
 ok(settings['token'].encode() not in d.settings_path(device).read_bytes(),'worker token encrypted')
 sent=[]
 def transport(url,cred,body,epoch,extra=None,notification=False,rpc_id=None):
  sent.append(body);m=body['method'];i=body.get('id');a=body.get('params',{})
  if m=='initialize':result={'protocolVersion':'2025-11-25','capabilities':{'tools':{}}}
  elif m=='notifications/initialized':return {},''
  elif m=='tools/list':result={'tools':[{'name':name,'inputSchema':{'type':'object'}} for name in w.TOOLS]}
  else:result={'structuredContent':worker.call(a['name'],a['arguments']),'content':[]}
  return {'jsonrpc':'2.0','id':i,'result':result},''
 with patch.object(n.SESSION,'request',side_effect=transport):
  ok('error' in c('development_job',operation='start',text='x',confirmed=False) and not sent,'direct submitted action required')
  c('record_chat',text='personal question',answer='PRIVATE_LOCAL_OWNERSHIP',kind='tool',tool_origin='local fixture')
  r=invoke('start','Improve fixture from device');ok('Development worker' in r['answer'],'chat task submitted without password')
  j=d.job(b._core,device);ok(j['state'] in ('queued','running','ready'),'job id persisted')
  ok('PRIVATE_LOCAL_OWNERSHIP' not in json.dumps(sent),'no private chat uploaded')
  wait(worker,j['id']);c('suspend');ok('error' in invoke('status'),'suspend denies worker request')
  c('resume');ok(c('nexus_status')['mcp_saved'],'encrypted MCP restored after resume')
  r=invoke('status');ok('ready' in r['answer'],'status recovers original remote job')
  r=invoke('fetch');ok(r.get('candidate') and d.candidate_path(device).exists(),'candidate downloaded inside app')
  ok(hashlib.sha256(d.candidate_path(device).read_bytes()).hexdigest()==worker.status(j['id'])['sha256'],'download matches worker package')
  c('record_chat',text='Development status',answer='UNTRUSTED_WORKER_OUTPUT',kind='tool',tool_origin=r['origin']);ok('UNTRUSTED_WORKER_OUTPUT' not in json.dumps(c('native_context',text='worker')),'worker report excluded from model context')
  original_transport=transport
  def bad_chunk(*args,**kwargs):
   reply,sid=original_transport(*args,**kwargs)
   if args[2]['method']=='tools/call' and args[2]['params']['name']=='genesis_job_chunk':reply['result']['structuredContent']['data']='AAAA'
   return reply,sid
  with patch.object(n.SESSION,'request',side_effect=bad_chunk):ok('error' in invoke('fetch'),'corrupt transfer rejected')
  c('research_online',enabled=False,confirmed=True);ok('error' in invoke('status') and not c('nexus_status')['worker_enabled'],'Web off revokes worker permission')
  c('research_online',enabled=True,confirmed=True);ok('error' in invoke('status'),'Web on does not regrant worker permission')
  c('nexus_disconnect');ok(not d.settings_path(device).exists() and not d.job_path(device).exists() and not d.candidate_path(device).exists(),'disconnect removes local worker records')
print('TOTAL',count,'passed')
