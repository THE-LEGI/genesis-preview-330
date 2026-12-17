"""Local learning observations, private correction routing and persisted evidence."""
import json,pathlib,sys,tempfile,sqlite3
from unittest.mock import patch
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/'app/src/main/python'))
import native_bridge as b,native_learning as learning
n=0
def call(cmd,**data):return json.loads(b.dispatch(cmd,json.dumps(data)))
def ok(value,label):
 global n
 assert value,label
 n+=1;print('PASS',label,flush=True)
with tempfile.TemporaryDirectory() as d:
 b.configure(d);pw='Learning-Owner-123456'
 ok('error' in call('ask',text='Learning report'),'locked report blocked')
 ok(call('create',password=pw,confirm=pw)['unlocked'],'owner setup')
 core=b._core
 def record(q,a,kind='model',finish='eos',origin=''):
  return call('record_chat',text=q,answer=a,kind=kind,model='fixture',runtime={'finish':finish},tool_origin=origin)
 q='Solve 2x+3=7'
 with patch.object(core,'fetch_public',side_effect=AssertionError('unexpected network')):
  ok('0/128' in call('ask',text='Learning report')['answer'],'empty ledger')
  record(q,'x = 3.');ok(learning.summary(core)[1]['wrong']==1,'automatic error capture')
  with sqlite3.connect(core.DB) as c:blob=c.execute('SELECT body FROM native_learning2200').fetchone()[0]
  ok(blob.startswith(core.ENC_MAGIC) and q.encode() not in blob,'encrypted record')
  record(q,'x = 2.');ok(learning.summary(core)[1]['correct']==1,'comparable later model success')
  record(q,'x = 2.',finish='length');record(q,'Probably x = 3.');record('What is my password?','42')
  ok(learning.summary(core)[1]['correct']==1 and learning.summary(core)[1]['wrong']==1,'ambiguous, incomplete and private not recorded')
  r=call('ask',text=q);ok(r['origin']==learning.ORIGIN and r['answer'].startswith('x = 2.'),'recompute learned question locally')
  record(q,r['answer'],'tool',origin=r['origin']);ok(learning.summary(core)[1]['local']==1,'local replay separate')
  record(q,'x = 2.','tool',origin='arbitrary tool');ok(learning.summary(core)[1]['local']==1,'untrusted tool excluded')
  ok('1/1 stored reference cases reproduced' in call('ask',text='Run learning review')['answer'],'review reruns exact solver')
  ok('1/1 passed historically' in call('ask',text='Learning report')['answer'],'review persists')
  ok('Independent learning [PASS]: 1 exact-error cases' in call('ask',text='Release readiness')['answer'],'readiness integration')
  call('new_chat',confirmed=True)
  ok(learning.summary(core)[0]==1,'cross-session boundary retains learning')
  r=call('ask',text='Learning report');record('Learning report',r['answer'],'tool',origin=r['origin'])
  ok(not call('native_context')['messages'],'private learning report excluded from context')
  record('What is the capital of France?','Lyon.')
  ok('Correction saved' in call('ask',text='Correct last answer: Paris.')['answer'],'owner correction saved')
  ok('Paris.' in call('ask',text='Recall correction: What is the capital of France?')['answer'],'recall exact owner correction')
  ok('No matching' in call('ask',text='Recall correction: France')['answer'],'no fuzzy selection')
  record('What is the capital of France?','Marseille.')
  call('ask',text='Correct last answer: Paris is the capital.')
  ok('Conflicting owner corrections' in call('ask',text='Recall correction: What is the capital of France?')['answer'],'conflict not silently selected')
  ok('error' in call('ask',text='Recall correction:'),'empty correction recall blocked')
  ok('error' in call('ask',text='Correct last answer:'),'empty correction blocked')
  record('What is my password?','unknown')
  ok('error' in call('ask',text='Correct last answer: example'),'private original question blocked')
  ok(learning.command(core,'Explain learning report') is None,'ordinary question not intercepted')
  with patch.object(learning,'LIMIT',1):
   record('Solve x=8','x = 9.');ok(learning.summary(core)[0]==1,'capacity preserves existing cases')
   record(q,'x = 4.');ok(learning.summary(core)[1]['wrong']==2,'at capacity existing cases tracked')
  report=core.inspect_vault_payload(core.backup_payload());ok(report['integrity']=='ok','backup authenticates ledger')
  with patch.object(learning,'observe',side_effect=ValueError('fixture')):
   record('Test ordinary chat','Response.');ok(call('status')['history'][-1]['question']=='Test ordinary chat','failed optional observation does not lose chat')
 print(f'{n} independent learning checks passed')
