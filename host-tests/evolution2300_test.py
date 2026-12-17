"""Encrypted evidence cycle: explicit local commands, no private task text or execution."""
import json,pathlib,sqlite3,sys,tempfile
from unittest.mock import patch
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/'app/src/main/python'))
import native_bridge as b,native_autonomy as a,native_maintenance as m,native_development as dev
n=0
def call(cmd,**data):return json.loads(b.dispatch(cmd,json.dumps(data)))
def ask(text):return call('ask',text=text)
def ok(value,label):
 global n
 assert value,label
 n+=1;print('PASS',label,flush=True)
with tempfile.TemporaryDirectory() as d:
 b.configure(d);pw='Evolution-Owner-123456'
 ok('error' in ask('Run evolution cycle'),'locked cycle blocked')
 ok(call('create',password=pw,confirm=pw)['unlocked'],'owner setup')
 core=b._core
 def record(q,ans,kind='model',origin='',finish='eos'):
  return call('record_chat',text=q,answer=ans,kind=kind,model='fixture',runtime={'finish':finish},tool_origin=origin)
 def records():
  with core.db() as c:return a.rows(core,c)
 with patch.object(core,'fetch_public',side_effect=AssertionError('unexpected network')),patch.object(dev,'command',side_effect=AssertionError('unexpected worker call')):
  ok('No evolution baseline' in ask('Evolution report')['answer'],'empty history')
  ok(a.command(core,'Explain evolution report') is None,'unrelated chat not intercepted')
  r=ask('Run evolution cycle');ok('Encrypted baseline saved' in r['answer'] and 'No sampled defect' in r['answer'],'healthy system does not invent task')
  ok('reused' in ask('Run evolution cycle')['answer'] and len(records())==1,'same evidence reuses baseline')
  with sqlite3.connect(core.DB) as c:blob=c.execute('SELECT body FROM native_evolution2300').fetchone()[0]
  ok(blob.startswith(core.ENC_MAGIC) and b'priority' not in blob,'encrypted baseline')
  record('Run evolution cycle',r['answer'],'tool',r['origin'])
  ok(not call('native_context')['messages'],'local cycle excluded from context')
  ok('reused' in ask('Run evolution cycle')['answer'],'own tool report not new evidence')
  with patch.object(m,'db_probe',return_value=('blocked','fixture')):
   ok('no evolution record written' in ask('Run evolution cycle')['answer'] and len(records())==1,'blocked vault does not write')
  with patch.object(m,'storage_probe',return_value=('attention','fixture')):
   ok('Storage check needs attention' in ask('Run evolution cycle')['answer'] and len(records())==1,'low storage does not write')
  record('Private scenario sentinel','Partial answer',finish='length')
  r=ask('Run evolution cycle');ok('Develop: '+a.TASKS['length'] in r['answer'],'fixed task from recorded length signal')
  ok('Private scenario sentinel' not in r['answer'] and pw not in r['answer'],'no owner text or credential in task')
  ok('1/1 recorded model-response signals' in r['answer'],'measured baseline counts')
  ok('No external job started' in r['answer'],'no implicit worker call')
  ok('at least 10' in ask('Review evolution result')['answer'],'small sample comparison withheld')
  for i in range(10):record('Generic task '+str(i),'Complete answer.')
  base_version=core.VERSION;next_version=str(int(base_version.split('.')[0])+1)+'.0.0'
  with patch.object(core,'VERSION',next_version):
   r=ask('Review evolution result');ok((base_version+' → '+next_version) in r['answer'] and 'observed change' in r['answer'],'post-version metadata comparison')
   ok('No automatic completion' in r['answer'],'no claim of causal improvement')
  with patch.object(m,'regressions',return_value=(6,['fixture failure'])):
   r=ask('Run evolution cycle');ok('5/6 passed' in r['answer'] and 'Develop: '+a.TASKS['reasoning'] in r['answer'],'failed fixed test prioritized')
  record('Solve 2x+3=7','x = 3.')
  with patch.object(a.learning,'exact',return_value=None):
   r=ask('Run evolution cycle');ok('Develop: '+a.TASKS['learning'] in r['answer'],'reference mismatch creates synthetic-only task')
  ok('Evolution planning [PASS]' in ask('Release readiness')['answer'],'readiness includes cycle store')
  call('new_chat',confirmed=True);ok('Cycle #' in ask('Evolution report')['answer'],'baseline survives new chat')
  ok(core.inspect_vault_payload(core.backup_payload())['integrity']=='ok','vault backup samples new table')
  with patch.object(a,'LIMIT',len(records())):
   with patch.object(m,'regressions',return_value=(6,['fixture failure'])):
    ok('history is full' in ask('Run evolution cycle')['answer'],'capacity preserves old baselines')
  with sqlite3.connect(core.DB) as c:c.execute('UPDATE native_evolution2300 SET body=? WHERE id=(SELECT max(id) FROM native_evolution2300)',(b'invalid',))
  ok('error' in ask('Evolution history'),'corrupt history blocked')
 print(f'{n} evolution checks passed')
