import sys,pathlib,json,tempfile,struct
from unittest.mock import patch
p=pathlib.Path(__file__).resolve().parents[1];sys.path.insert(0,str(p/'app/src/main/python'))
import native_bridge as b
n=0
def call(op,**d):return json.loads(b.dispatch(op,json.dumps(d)))
def ok(x,label):
 global n
 assert x,label;n+=1;print('PASS',label,flush=True)
with tempfile.TemporaryDirectory() as d:
 b.configure(d);pw='Context-Owner-123456'
 ok('error' in call('native_context'),'locked context denied')
 ok(call('create',password=pw,confirm=pw)['unlocked'],'fresh owner')
 ok(call('native_context')['messages']==[],'empty context')
 for i in range(6):
  assert 'error' not in call('record_chat',text=f'Question {i}',answer=f'Answer {i}',kind='model',model='test',runtime={'tokens':10,'millis':1000,'reused':i>0})
 ok(call('native_context')['messages']==[s for i in range(2,6) for s in (f'Question {i}',f'Answer {i}')],'recent four turns ordered correctly')
 ok('10 tokens / 1.0s · warm model' in call('status')['history'][-1]['origin'],'measured inference metadata stored')
 ok(call('remember',text='Private unrelated note')=={'answer':'Saved locally.'},'note saved')
 ok('Private unrelated note' not in call('native_context')['messages'],'notes excluded')
 ok(call('new_chat',confirmed=True)['history']==[] and call('native_context')['messages']==[],'new chat isolates history')
 call('record_chat',text='x'*1500,answer='y'*3000,kind='model',model='test')
 ok([len(x) for x in call('native_context')['messages']]==[1000,1800],'bounded fields')
 ok(not call('lock')['unlocked'] and 'error' in call('native_context'),'lock hides context')
 ok(call('unlock',password=pw)['unlocked'],'unlock')
 folder=pathlib.Path(d)/'native-model';folder.mkdir();slot=folder/'local.gguf'
 def fixture(arch):
  key=b'general.architecture';return b'GGUF'+struct.pack('<IQQ',3,1,1)+struct.pack('<Q',len(key))+key+struct.pack('<IQ',8,len(arch))+arch+b'\0'*1024
 slot.write_bytes(fixture(b'qwen2'))
 with patch.object(b._core,'gguf_metadata220',wraps=b._core.gguf_metadata220) as inspect:
  ok(call('model_info')['compatible_candidate'] and call('model_info')['compatible_candidate'] and inspect.call_count==1,'metadata reused for unchanged model')
  slot.write_bytes(fixture(b'llama'))
  ok(not call('model_info')['compatible_candidate'] and inspect.call_count==2,'changed file invalidates metadata')
  slot.unlink();ok(not call('model_info')['installed'],'missing model clears metadata')
 import sqlite3,native_evolution as e
 sample={'millis':4000,'tokens':20,'reused':False,'first_ms':2000,'prepare_ms':1200,'history_turns':2,'budget_tokens':256,'private':'DO_NOT_STORE'}
 ok(e.performance_sample(sample)=={k:v for k,v in sample.items() if k!='private'},'structured metrics whitelist')
 ok(e.performance_sample(dict(sample,millis=True))=={},'boolean milliseconds rejected')
 ok('prepare_ms' not in e.performance_sample(dict(sample,prepare_ms=3000)),'invalid phase order rejected')
 ok('history_turns' not in e.performance_sample(dict(sample,history_turns=17)),'out-of-range context count rejected')
 ok('budget_tokens' not in e.performance_sample(dict(sample,budget_tokens=2049)),'out-of-range generation budget rejected')
 ok(e.performance_sample(dict(sample,prompt_tokens=512,preflight_ms=30))['prompt_tokens']==512,'actual prompt measurement retained')
 ok(e.performance_sample(dict(sample,prompt_tokens=512,preflight_ms=30))['preflight_ms']==30,'host preflight measurement retained')
 ok('prompt_tokens' not in e.performance_sample(dict(sample,prompt_tokens=8193)),'oversized prompt count rejected')
 ok(e.performance_sample(dict(sample,prompt_tokens=900,cached_tokens=800))['cached_tokens']==800,'conversation cache reuse retained')
 ok('cached_tokens' not in e.performance_sample(dict(sample,prompt_tokens=900,cached_tokens=901)),'cache reuse above prompt size rejected')
 ok('think_budget' not in e.performance_sample(dict(sample,think_budget=True)),'boolean reasoning budget rejected')
 ok('preflight_ms' not in e.performance_sample(dict(sample,preflight_ms=True)),'boolean preflight rejected')
 call('record_chat',text='Performance cold fixture',answer='Test answer',kind='model',model='test',runtime=sample)
 call('record_chat',text='Performance warm fixture',answer='Test answer',kind='model',model='test',runtime=dict(sample,reused=True,millis=3000))
 report=call('diagnostics')['answer']
 ok('Structured local samples: 8' in report and 'Cold end-to-end average: 2.50 s' in report and 'Warm end-to-end average: 1.33 s' in report,'warm and cold samples distinguished')
 ok('Mean preparation: 1.20 s' in report and 'prompt evaluation + first token: 0.80 s' in report,'phase measurements calculated')
 ok('DO_NOT_STORE' not in report and 'not directly comparable' in report,'no private fields or benchmark overclaim')
 with sqlite3.connect(b._core.DB) as c:
  raw=c.execute('SELECT body FROM turn_provenance210 ORDER BY turn_id DESC LIMIT 1').fetchone()[0]
  ok(raw.startswith(b._core.ENC_MAGIC) and b'native_performance1800' not in raw,'telemetry encrypted with turn provenance')
 call('record_chat',text='Performance report',answer='PRIVATE_LOCAL_REPORT',kind='tool',tool_origin='GENESIS local diagnostics')
 ok('PRIVATE_LOCAL_REPORT' not in json.dumps(call('native_context',text='performance')),'diagnostics excluded from model context')
print(n,'context and metadata checks passed')
