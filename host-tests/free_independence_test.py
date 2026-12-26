"""Groq automatic path and workflow provider tests. No live network or GitHub billing claim."""
import json, pathlib, sys, tempfile
from unittest.mock import patch
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/'app/src/main/python'))
import native_bridge as b,native_free as f,native_cloud as c,native_nexus as n
import free_actions_worker as a,nexus_worker as w
count=0
def ok(x,label):
 global count
 assert x,label
 count+=1;print('PASS',label,flush=True)
def call(op,**data):return json.loads(b.dispatch(op,json.dumps(data)))
# Sandbox compatibility and fail-closed preflight; fake Docker only, no live provider calls.
def sandbox_regressions():
 import contextlib, io, os, threading
 from pathlib import Path
 from unittest.mock import patch
 image='sha256:'+'1'*64
 with patch.object(w.os,'cpu_count',return_value=2),patch.object(w.os,'sched_getaffinity',return_value={0,1}):
  ok(w.sandbox_cpus()=='2','private runner two CPU cap')
 with patch.object(w.os,'cpu_count',return_value=32),patch.object(w.os,'sched_getaffinity',return_value={0}):
  ok(w.sandbox_cpus()=='1','affinity limited CPU cap')
 with patch.object(w.os,'cpu_count',return_value=32),patch.object(w.os,'sched_getaffinity',return_value=set(range(32))):
  ok(w.sandbox_cpus()=='2','larger runner still bounded')
 for status,text,expected in [(125,'range of CPUs is from 0.01 to 2.00','CPU quota rejected'),(125,'no such image','local image unavailable'),(125,'Cannot connect to the Docker daemon','Docker daemon inaccessible'),(125,'invalid mount config','isolated source mount unavailable'),(125,'OCI runtime permission denied','runtime permission denied'),(126,'x','trusted command cannot execute'),(127,'x','trusted command not found')]:
  result=w.sandbox_error(status,text+' gsk_secret_should_not_appear','2')
  ok(expected in result and 'gsk_secret' not in result,'safe Docker diagnostic '+expected)
 class Proc:
  def __init__(self,code):self.returncode=code
  def poll(self):return self.returncode
 with tempfile.TemporaryDirectory() as d:
  source=Path(d)/'source';source.mkdir();(source/'probe').write_text('GENESIS'); seen=[]
  def launch(args,stdout,stderr,env):
   seen.append(args); mount=next(x for x in args if x.startswith('type=bind,src='));copy=Path(mount.split(',')[1][4:]);(copy/'probe').write_text('changed')
   ok('--network' in args and args[args.index('--network')+1]=='none' and '--read-only' in args and args[args.index('--cap-drop')+1]=='ALL' and '--pull=never' in args and 'no-new-privileges=true' in args,'sandbox protections preserved')
   ok('GENESIS_GROQ_KEY' not in env and 'GITHUB_TOKEN' not in env and '--privileged' not in args,'no secret or privilege passthrough')
   ok(args[args.index('--cpus')+1]=='2' and args[args.index('--user')+1]!='0:0','compatible nonroot sandbox')
   stdout.write(b'GENESIS_SANDBOX_READY\n');return Proc(0)
  with patch.object(w.os,'getuid',return_value=1001),patch.object(w.os,'getgid',return_value=1001),patch.object(w,'sandbox_cpus',return_value='2'),patch.object(w.subprocess,'Popen',side_effect=launch):
   passed,tail=w.run_checks(source,image,['/usr/local/bin/python3','-c','pass'],threading.Event())
   ok(passed and 'GENESIS_SANDBOX_READY' in tail and (source/'probe').read_text()=='GENESIS','sandbox success and copy isolation')
   w.sandbox_preflight(image,threading.Event());ok(len(seen)==2,'preflight uses actual sandbox command path')
  def readonly_launch(args,stdout,stderr,env):
   mount=next(x for x in args if x.startswith('type=bind,src='));ok(mount.endswith(',readonly'),'candidate and test source mount is read-only')
   ok('PYTHONDONTWRITEBYTECODE=1' in args and '--network' in args and args[args.index('--network')+1]=='none','read-only sandbox uses isolated temporary state')
   stdout.write(b'GENESIS_SANDBOX_READY\n');return Proc(0)
  with patch.object(w.os,'getuid',return_value=1001),patch.object(w.os,'getgid',return_value=1001),patch.object(w.subprocess,'Popen',side_effect=readonly_launch):
   w.sandbox_preflight(image,threading.Event(),read_only=True)
   ok(w.run_checks(source,image,['python3'],threading.Event(),read_only=True)[0],'read-only candidate testing and preflight share isolation policy')
  def rejected(args,stdout,stderr,env):stdout.write(b'docker: range of CPUs rejected. gsk_secret');return Proc(125)
  with patch.object(w.os,'getuid',return_value=1001),patch.object(w.subprocess,'Popen',side_effect=rejected):
   try:w.run_checks(source,image,['python3'],threading.Event())
   except w.WorkerError as e:ok('CPU quota rejected' in str(e) and 'gsk_secret' not in str(e),'Docker exit 125 fails closed with classification')
   else:raise AssertionError('infra failure accepted')
  with patch.object(w.os,'getuid',return_value=1001),patch.object(w.subprocess,'Popen',side_effect=FileNotFoundError):
   try:w.run_checks(source,image,['python3'],threading.Event())
   except w.WorkerError as e:ok('CLI not found' in str(e),'missing Docker diagnosis')
   else:raise AssertionError('missing Docker accepted')
  with patch.object(w.os,'getuid',return_value=1001),patch.object(w.subprocess,'Popen',return_value=Proc(1)):
   ok(w.run_checks(source,image,['python3'],threading.Event())[0] is False,'ordinary source test failure remains a failure')
  with patch.object(w,'run_checks',return_value=(False,'bad')):
   try:w.sandbox_preflight(image,threading.Event())
   except w.WorkerError as e:ok('No AI request made' in str(e),'failed preflight cannot pass')
   else:raise AssertionError('bad preflight passed')
  repo=Path(d)/'repo';repo.mkdir();out=Path(d)/'output';job='a'*32;commit='b'*40
  env={'GENESIS_JOB_ID':job,'GENESIS_TASK':'fixture task','GENESIS_BASE':'7.0.0','GENESIS_BASE_COMMIT':commit,'GENESIS_GROQ_KEY':'gsk_fixturekey_not_a_real_secret123'}
  with patch.dict(os.environ,env,clear=False),patch.object(sys,'argv',['worker','--repo',str(repo),'--output',str(out),'--image',image]),patch.object(a.subprocess,'check_output',return_value=commit+'\n'),patch.object(w,'sandbox_preflight',side_effect=w.WorkerError('Sandbox infrastructure: fixture refusal')),patch.object(a.GroqAI,'ask',side_effect=AssertionError('AI must not run')) as ask,contextlib.redirect_stdout(io.StringIO()) as log:
   rc=a.main();report=json.loads((out/'report.json').read_text());ok(rc==1 and report['state']=='failed' and report['base_commit']==commit and not ask.called and not (out/'candidate.gupdate').exists(),'failed preflight writes report without AI or candidate');ok('fixture refusal' in log.getvalue() and env['GENESIS_GROQ_KEY'] not in log.getvalue(),'safe preflight report in logs')

sandbox_regressions()

with tempfile.TemporaryDirectory() as d:
 b.configure(d);b.set_language('en');pw='Genesis-free-owner-123456';key='gsk_fixturekey_not_a_real_secret123'
 ok(call('create',password=pw,confirm=pw)['unlocked'],'fresh setup remains compatible')
 call('research_online',enabled=True,password=pw,confirmed=True)
 ok('error' in call('free_auto_setting',enabled=True,password=pw,confirmed=True),'protected mode blocks automatic')
 call('convenience_mode',required=False,password=pw,confirmed=True)
 ok('error' in call('free_auto_setting',enabled=True,confirmed=True),'missing key blocks free mode')
 call('cloud_key',key=key,confirmed=True)
 ok(call('free_auto_setting',enabled=True,confirmed=True)['free_auto'],'standing Groq permission enabled')
 ok(not call('status')['nexus_auto'],'paid automatic mode disabled')
 b.reset_research();seen=[]
 def stream(key,mode,text,history,system,progress=None,turns=3):
  seen.append((mode,text,history,system));return {'answer':'A fixture answer.','finish':'stop','model':c.MODELS[mode],'millis':12,'first_ms':3}
 def research(key,text,mode):
  seen.append(('research',text,mode));return {'answer':'Fixture public evidence.','origin':'Public research · Groq browser search','problem':'No evidence','evidence':0,'failures':1,'millis':10}
 with patch.object(c,'stream_answer',side_effect=stream),patch.object(c,'research_answer',side_effect=research),patch.object(n.SESSION,'ask_workspace',side_effect=AssertionError('paid fallback forbidden')):
  ok('error' in call('free_auto_chat',text='Explain gravity',confirmed=False),'only explicitly submitted messages')
  before=b._core.setting('free_daily_requests','')
  r=call('free_auto_chat',text='Solve 2x+3=7',confirmed=True)
  ok(r['answer'].startswith('**x = 2**') and not seen and b._core.setting('free_daily_requests','')==before,'exact local reasoning skips cloud and quota')
  def response(answer):return {'answer':answer,'finish':'stop','model':c.MODELS['quality'],'millis':12,'first_ms':3}
  with patch.object(c,'stream_answer',side_effect=[response('20'),response('19')]) as fake:
   r=f.answer(b._core,b._root,'What is 12 plus 7?','reasoning',[])
   ok(r['answer']=='19' and fake.call_count==2,'question-aware automatic retry corrects wrong bare result')
  with patch.object(c,'stream_answer',side_effect=[response('20'),response('21')]) as fake:
   r=f.answer(b._core,b._root,'What is 12 plus 7?','reasoning',[])
   ok(r['answer']=='20' and fake.call_count==2,'second incorrect answer never accepted as correction')

  call('record_chat',text='private question',answer='PRIVATE_LOCAL_NOTE',kind='tool')
  r=call('free_auto_chat',text='Explain gravity',confirmed=True);ok(r.get('cloud_model') and r.get('model_name')==c.MODELS['quality'],'quality reasoning via Groq')
  ok('PRIVATE_LOCAL_NOTE' not in str(seen),'no local history upload')
  ok(call('free_auto_chat',text='Define atom',confirmed=True)['model_name']==c.MODELS['fast'],'simple task uses fast model')
  ok('A fixture answer.' in str(seen[-1][2]),'bounded foreground Groq continuity')
  ok(call('free_auto_chat',text='Improve GENESIS design',confirmed=True)['model_name']==c.MODELS['quality'] and 'GENESIS project brief' in seen[-1][3],'development brief')
  r=call('free_auto_chat',text='Research: astronomy',confirmed=True);ok(r['origin'].startswith('Public research') and not r['cloud_model'] and r['problem'],'research provenance and warnings preserved')
  ok(seen[-1][0]=='research' and len(seen[-1])==3,'public research excludes history')
  call('suspend');ok('error' in call('free_auto_chat',text='hello',confirmed=True),'suspended blocks free chat')
  ok(call('resume')['free_auto'],'standing permission restored')
  b.reset_research();ok(call('free_auto_chat',text='Explain clouds',confirmed=True)['cloud_model'] and not seen[-1][2],'foreground history reset')
  with patch.object(c,'stream_answer',side_effect=ValueError('Online service HTTP 429: quota reached.')):
   ok('429' in call('free_auto_chat',text='Explain rain',confirmed=True)['error'],'quota stops without paid fallback')
  with patch.object(f,'DAILY',1):ok('budget' in call('free_auto_chat',text='Explain water',confirmed=True)['error'],'local daily cap fails closed')
  call('research_online',enabled=False,confirmed=True);ok(not call('status')['free_auto'],'Web off revokes')
  call('research_online',enabled=True,confirmed=True);ok(not call('status')['free_auto'],'Web on does not regrant')
  call('free_auto_setting',enabled=True,confirmed=True);call('lock');call('unlock',password=pw);ok(not call('status')['free_auto'],'manual lock revokes')
  call('convenience_mode',required=False,password=pw,confirmed=True);call('free_auto_setting',enabled=True,confirmed=True);call('cloud_remove',confirmed=True);ok(not call('status')['free_auto'],'remove key revokes')
# Test model endpoint request construction with a fake response; no paid or actual provider request.
class Response:
 def __enter__(self):return self
 def __exit__(self,*args):pass
 def read(self,n):return json.dumps({'choices':[{'finish_reason':'stop','message':{'content':json.dumps({'paths':[w.PREFIX_P+'native_intents.py'],'summary':'fixture'})}}]}).encode()
class Opener:
 def open(self,req,timeout):
  ok(req.full_url=='https://api.groq.com/openai/v1/chat/completions','worker targets only Groq')
  data=json.loads(req.data);ok(data['model']=='openai/gpt-oss-120b' and data['max_completion_tokens']==2400 and data['response_format']['json_schema']['strict'],'bounded schema coding model');return Response()
with patch.object(a.urllib.request,'build_opener',return_value=Opener()):
 ai=a.GroqAI('gsk_fixturekey_not_a_real_secret123');out=ai.ask('plan',{'allowed_paths':[w.PREFIX_P+'native_intents.py']},w.PLAN_SCHEMA);ok(out['paths']==[w.PREFIX_P+'native_intents.py'],'structured worker selection')
 ai.calls=a.MAX_CALLS
 try:ai.ask('plan',{'allowed_paths':[]},w.PLAN_SCHEMA)
 except w.WorkerError:ok(True,'worker model call budget')
 else:raise AssertionError('budget bypass')
print(f'{count} free independence checks passed.')

# Access diagnostics: mock HTTP failures, do not expose provider message or raw data.
import io, contextlib, urllib.error
from email.message import Message
secret_marker='gsk_fixturekey_not_a_real_secret123'
def error_response(status,body,ctype='application/json'):
 headers=Message();headers['Content-Type']=ctype
 return urllib.error.HTTPError('https://api.groq.com/openai/v1/chat/completions',status,'fixture',headers,io.BytesIO(body))
for code in a.ERROR_HINTS:
 err=error_response(403,json.dumps({'error':{'code':code,'message':secret_marker}}).encode())
 msg=a.provider_error(err);ok('['+code+']' in msg and secret_marker not in msg,'safe error '+code)
for raw,ct,expected in [(b'<html>secret</html>','text/html','non_json_html'),(b'{}','application/json','unexpected_json_response'),(json.dumps({'error':{'code':secret_marker}}).encode(),'application/json','unknown_json_error'),(b'x'*16385,'text/plain','oversized_error_response'),(b'not-json','text/plain','non_json_response')]:
 msg=a.provider_error(error_response(403,raw,ct));ok('['+expected+']' in msg and secret_marker not in msg,'bounded error '+expected)
class RejectingOpener:
 def open(self,req,timeout):
  ok(req.get_header('Accept')=='application/json' and req.get_header('User-agent')=='GENESIS-Development-Worker/7.0.0','worker request headers')
  raise error_response(403,json.dumps({'error':{'code':'model_terms_required','message':secret_marker}}).encode())
with patch.object(a.urllib.request,'build_opener',return_value=RejectingOpener()):
 ai=a.GroqAI(secret_marker); captured=io.StringIO()
 with contextlib.redirect_stdout(captured):
  try:ai.ask('plan',{'allowed_paths':[w.PREFIX_P+'native_intents.py']},w.PLAN_SCHEMA)
  except w.WorkerError as e:result=str(e)
  else:raise AssertionError('403 must fail closed')
 ok('model_terms_required' in result and 'model_terms_required' in captured.getvalue() and secret_marker not in result+captured.getvalue(),'safe report and log on access refusal')
 ok(ai.calls==1,'no retry after access denial')
print(f'{count} total free independence and diagnostics checks passed.')

# Provider quota recovery: bounded, safe timing; never retry the rejected request.
for raw,expected,known in [('120',1121,True),('0',1002,True),('604800',605801,True),('-1',1060,False),('999999999',1060,False),('secret',1060,False),('',1060,False)]:
 ok(a.retry_window({'Retry-After':raw},1000)==(expected,known),'bounded retry window '+str(known))
class QuotaOpener:
 def open(self,req,timeout):
  e=error_response(429,json.dumps({'error':{'code':'rate_limit_exceeded','message':secret_marker}}).encode());e.headers['Retry-After']='120';raise e
with patch.object(a.urllib.request,'build_opener',return_value=QuotaOpener()),patch.object(a.time,'time',return_value=1000):
 ai=a.GroqAI(secret_marker)
 with contextlib.redirect_stdout(io.StringIO()) as log:
  try:ai.ask('plan',{'allowed_paths':[w.PREFIX_P+'native_intents.py']},w.PLAN_SCHEMA)
  except w.WorkerError as e:result=str(e)
  else:raise AssertionError('429 must fail closed')
 ok(ai.calls==1 and ai.quota_blocked and ai.quota_reset_known and ai.quota_retry_at==1121,'quota stopped with safe provider retry time')
 ok('Provider retry time' in result and secret_marker not in result+log.getvalue(),'no secrets in quota diagnostics')
print(f'{count} total free worker quota and regression checks passed.')

# GENESIS 7 pipeline acceptance: real pinned snapshot and packages; simulated model and sandbox.
import hashlib, struct, subprocess, time

def pipeline_regressions():
 path=w.PREFIX_P+'native_intents.py'; other=w.PREFIX_P+'native_workspace.py'
 base='7.0.0';target,code=w.next_version(base)
 with tempfile.TemporaryDirectory() as d:
  root=pathlib.Path(d);repo=root/'repo';repo.mkdir()
  files={path:b'def key(text):\n    return text.lower()\n',other:b'def route(text):\n    return "reasoning"\n',w.CORE:("VERSION='"+base+"'\n").encode(),w.GRADLE:("android {\n    versionName '"+base+"'\n    versionCode "+str(code-1)+"\n}\n").encode(),w.NOTES:b'Fixture release notes\n','host-tests/fixture.txt':b'protected\n'}
  for p,raw in files.items():
   dest=repo/p;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_bytes(raw)
  subprocess.run(['git','init','-q',str(repo)],check=True);subprocess.run(['git','-C',str(repo),'add','.'],check=True);subprocess.run(['git','-C',str(repo),'-c','user.name=Fixture','-c','user.email=fixture@example.invalid','commit','-qm','Initial fixture'],check=True)
  sha=subprocess.check_output(['git','-C',str(repo),'rev-parse','HEAD'],text=True).strip()
  class AI:
   def __init__(self,mode='normal'):self.calls=0;self.deadline=time.monotonic()+1200;self.mode=mode;self.requests=[]
   def ask(self,instructions,data,schema):
    self.calls+=1;self.requests.append(data)
    if schema==w.PLAN_SCHEMA:return {'paths':[path,other],'summary':'Test coordinated routing'}
    p=data['path'];repair=bool(data['previous_failure'])
    if p==path:old='return text.lower()';new='return text.strip().lower()';checks=[{'function':'key','args_json':'[" Hi "]','expected_json':'"hi"'}]
    else:old='return "development"' if repair else 'return "reasoning"';new='return "research"' if repair else 'return "development"';checks=[]
    if self.mode=='protected':p=w.CORE
    return {'summary':'fixture','edits':[{'path':p,'old':old,'new':new}],'checks':checks}
  attempts=[]
  def sandbox(source,image,command,cancel,timeout):
   k=(source/path).read_text();v=(source/other).read_text();attempts.append((k,v));ok(timeout>0 and timeout<=a.CHECK_SECONDS,'bounded test timeout')
   if len(attempts)==1:return True,'baseline passed'
   ok((source/'host-tests/.genesis-generated-checks.json').is_file(),'data-only generated checks passed to isolated runner')
   ok((source/'host-tests/fixture.txt').read_bytes()==files['host-tests/fixture.txt'],'protected test fixture unchanged')
   return 'return "research"' in v,'Running workspace_test\nAssertionError: untrusted secret gsk_should_not_send'
  ai=AI();out=root/'out';out.mkdir();engine=a.Pipeline(repo,ai,'unused',sha,'a'*32,base,'Improve routing',check_fn=sandbox)
  result=engine.run(out);ok(result['state']=='ready' and ai.calls==4 and engine.checked==3 and engine.repaired==1,'two-module candidate repaired and packaged')
  ok('gsk_should_not_send' not in json.dumps(ai.requests),'candidate diagnostics exclude raw untrusted output')
  ok(all((repo/p).read_bytes()==raw for p,raw in files.items()),'original repository unchanged')
  raw=(out/'candidate.gupdate').read_bytes();ok(hashlib.sha256(raw).hexdigest()==result['sha256'] and hashlib.sha256(raw[:-32]).digest()==raw[-32:],'candidate hash and package integrity')
  pos=0
  def field():
   nonlocal pos
   n=struct.unpack_from('>i',raw,pos)[0];pos+=4;value=raw[pos:pos+n];pos+=n;return value
  ok([field().decode() for _ in range(3)]==['GENESIS-GUPDATE-1',base,target],'candidate base and target');field();count=struct.unpack_from('>i',raw,pos)[0];pos+=4;entries={}
  for _ in range(count):
   p=field().decode();old=field().decode();new=field();ok(old==w.blob(files[p]),'candidate pins exact original '+p);entries[p]=new
  ok(set(entries)=={path,other,w.CORE,w.GRADLE,w.NOTES} and b'return "research"' in entries[other] and pos==len(raw)-32,'only selected files and metadata packaged')
  def rejects(fn,label):
   try:fn()
   except w.WorkerError:ok(True,label)
   else:raise AssertionError(label)
  bad=AI();badout=root/'bad';badout.mkdir();badengine=a.Pipeline(repo,bad,'unused',sha,'b'*32,base,'test',check_fn=lambda *args,**kw:(False,'Running integration_test\nAssertionError'))
  rejects(lambda:badengine.run(badout),'baseline failure stops before model usage');ok(bad.calls==0 and not (badout/'candidate.gupdate').exists(),'baseline failure no candidate')
  mismatch=AI();rejects(lambda:a.Pipeline(repo,mismatch,'unused','0'*40,'c'*32,base,'test',check_fn=sandbox).run(badout),'pinned head mismatch rejected');ok(mismatch.calls==0,'stale source consumes no model calls')
  rejects(lambda:a.static_review(path,files[path].decode(),'import subprocess\ndef key(text):\n    return text\n'),'new process dependency blocked')
  rejects(lambda:a.static_review(path,files[path].decode(),'def key(text):\n    return eval(text)\n'),'dynamic execution blocked')
  rejects(lambda:a.static_review(other,'def load_settings(core,root):\n    return None\ndef route(text):\n    return "reasoning"\n','def load_settings(core,root):\n    return True\ndef route(text):\n    return "research"\n'),'credential loader protected within allowed module')
  rejects(lambda:a.validated_checks(path,{'checks':[{'function':'__import__','args_json':'[]','expected_json':'null'}]}),'non-approved generated function rejected')
  rejects(lambda:a.validated_checks(path,{'checks':[{'function':'key','args_json':'[bad]','expected_json':'null'}]}),'invalid generated data rejected')
  ex=a.excerpt('def a():\n    return 1\n'+'\n'*15000+'def target_feature():\n    return 2\n',path,'target feature','',budget=400);ok(not ex['complete'] and any('target_feature' in x['text'] for x in ex['segments']),'ranked source windows preserve exact relevant source')
  ok(len(a.SMALL_PATHS)==8 and all(w.eligible(p) for p in a.SMALL_PATHS),'all expanded modules remain inside existing worker eligibility')
  ok(a.diagnostic('Running workspace_test\nAssertionError: secret')=='workspace_test failed (AssertionError)','failure classification is bounded and sanitized')
  unsafe=AI('protected');rejects(lambda:a.Pipeline(repo,unsafe,'unused',sha,'d'*32,base,'test',check_fn=lambda *a,**k:(True,'ok')).run(badout),'model cannot edit protected path');ok(not (badout/'candidate.gupdate').exists(),'protected-path attempt creates no package')

pipeline_regressions()
# Documentation requests are optional, fixed-origin, and contain no task or credential.
class DocsResponse:
 def __enter__(self):return self
 def __exit__(self,*args):pass
 def read(self,n):return b'<html><script>hidden private marker should not enter extracted documentation</script><p>Python regex routing patterns use bounded expressions and flags for deterministic matching.</p></html>'
class DocsOpener:
 def open(self,request,timeout):
  ok(request.full_url=='https://docs.python.org/3/library/re.html' and request.data is None and not request.get_header('Authorization'),'fixed public documentation origin without user data or credentials')
  return DocsResponse()
with patch.object(a.urllib.request,'build_opener',return_value=DocsOpener()) as opener:
 ok(a.documentation('Improve routing')==[] and not opener.called,'no external documentation unless explicitly requested')
 refs=a.documentation('Research Python regex routing');ok(len(refs)==1 and 'deterministic' in refs[0]['excerpt'] and 'hidden private marker' not in refs[0]['excerpt'],'bounded public documentation text and provenance')
print(f'{count} total free worker and GENESIS 7 pipeline checks passed.')
