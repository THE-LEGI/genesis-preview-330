"""Maintenance: real local probes, encrypted evidence, safe recovery and rollback guardrails."""
import json, pathlib, sys, tempfile, sqlite3, os
from unittest.mock import patch
root=pathlib.Path(__file__).resolve().parents[1];sys.path.insert(0,str(root/'app/src/main/python'))
import native_bridge as b,native_maintenance as m,native_lab as lab
n=0
def call(cmd,**d):return json.loads(b.dispatch(cmd,json.dumps(d)))
def ask(t):return call('ask',text=t)
def check(condition,label):
 global n
 assert condition,label
 n+=1;print('PASS',label,flush=True)
with tempfile.TemporaryDirectory() as d:
 b.configure(d);pw='Maintenance-Owner-123456'
 check('error' in ask('Run maintenance cycle'),'locked command denied')
 check(call('create',password=pw,confirm=pw)['unlocked'],'owner created')
 core=b._core
 check(tuple(map(int,core.VERSION.split('.'))) >= (14,0,0),'version')
 check(m.command(core,'"Apply safe repair"') is None and m.command(core,'Please apply safe repair') is None,'no fuzzy mutation')
 with patch.object(core,'fetch_public',side_effect=AssertionError('unexpected network')):
  r=ask('Maintenance report');check('SQLite quick check passed' in r['answer'] and '6/6 passed' in r['answer'] and not r['problem'],'real vault and local regression probes')
  check(not m.ledger_path(core).exists(),'read-only report no ledger write')
  r=ask('Run maintenance cycle');check('Encrypted maintenance record saved' in r['answer'],'record cycle')
  check(m.ledger_path(core).read_bytes().startswith(core.ENC_MAGIC) and b'audit' not in m.ledger_path(core).read_bytes(),'encrypted ledger')
  check('audit' in ask('Maintenance history')['answer'],'history read')
  state=call('record_chat',text='Maintenance report',answer='Private maintenance diagnostic.',kind='tool',tool_origin=m.ORIGIN);check('Private maintenance diagnostic.' not in json.dumps(call('native_context',text='Maintenance report')['messages']),'maintenance reports excluded from model context')
  check('No measured defect' in ask('Prepare repair task')['answer'],'no invented repair')
  call('remember',text='Permanent test note stays intact.')
  call('record_chat',text='Test response',answer='Partial answer',kind='model',runtime={'finish':'timeout'})
  r=ask('Prepare repair task');check('Generation timeouts (1/1' in r['answer'] and 'Develop:' in r['answer'] and 'No job started.' in r['answer'],'measured targeted task, no dispatch')
  check('timeout: 1' in ask('Run maintenance cycle')['answer'],'counts actual recorded failure')
  lab.cache_put('test',{'fixture':True});check(lab.cache_get('test') is not None,'cache fixture')
  r=ask('Apply safe repair');check('1 → 0' in r['answer'] and lab.cache_get('test') is None,'actual bounded cache recovery')
  check('Permanent test note' in call('search',text='Permanent test note')['answer'],'saved note preserved')
  check('cache recovery' in ask('Maintenance history')['answer'],'recovery recorded')
  check('No source was changed' in ask('Prepare software rollback')['answer'],'rollback plan never downgrades')
  check('forward-version' in ask('Prepare software rollback')['answer'],'forward version recovery')
  r=ask('Create repair checkpoint');check('checkpoint authenticated' in r['answer'] and not r['problem'],'actual encrypted checkpoint created and authenticated')
  slots=list(core.BACKUP_DIR.glob('snapshot-*.gvault'));check(bool(slots) and all(b'Permanent test note' not in p.read_bytes() for p in slots),'checkpoint contains no clear note')
  check(not ask('Verify repair checkpoint')['problem'],'independent checkpoint verification')
  core.put_setting('protection_stopped','1');before={p:p.read_bytes() for p in slots};check(ask('Create repair checkpoint')['problem'],'backup opt-out respected');check(all(p.read_bytes()==raw for p,raw in before.items()),'failed checkpoint preserves backup')
  core.put_setting('protection_stopped','0')
  with patch.object(m.shutil,'disk_usage',return_value=type('Disk',(),{'free':1024})()):check('storage' in ask('Prepare repair task')['answer'].lower() and ask('Create repair checkpoint')['problem'],'low storage blocks checkpoint')
  latest=max(slots,key=lambda x:x.stat().st_mtime_ns);saved=latest.read_bytes();latest.write_bytes(saved[:-1]+bytes([saved[-1]^1]));check(ask('Verify repair checkpoint')['problem'],'tampered checkpoint rejected');latest.write_bytes(saved)
  for _ in range(20):m.append(core,'audit','ok')
  check(len(m.ledger(core))==m.LEDGER_LIMIT,'bounded maintenance records')
  path=m.ledger_path(core);raw=path.read_bytes();path.write_bytes(raw[:-1]+bytes([raw[-1]^1]));lab.cache_put('protected',{'x':1});check('error' in ask('Apply safe repair') and lab.cache_get('protected') is not None,'corrupt ledger blocks repair');check(path.read_bytes()!=raw,'corrupt record not overwritten');path.write_bytes(raw)
  k=core.VAULT_KEY;original=k.read_bytes();k.unlink();check(m.db_probe(core)[0]=='blocked','missing key blocked despite cached key');check(not k.exists(),'no replacement key');k.write_bytes(original);os.chmod(k,0o600)
  with sqlite3.connect(core.DB) as c:
   ident=c.execute('INSERT INTO notes(body) VALUES(?)',(b'GE1\x00bad ciphertext',)).lastrowid
  check(m.db_probe(core)[0]=='blocked','invalid encrypted sample detected');check('blocked' in ask('Apply safe repair')['answer'].lower(),'vault failure blocks repair');check(lab.cache_get('protected') is not None,'failed repair leaves cache intact')
  with sqlite3.connect(core.DB) as c:c.execute('DELETE FROM notes WHERE id=?',(ident,))
  check(m.db_probe(core)[0]=='ok','valid state recovered after test fixture removed')
print(n,'maintenance checks passed')
