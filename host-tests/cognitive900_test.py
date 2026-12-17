"""Local encrypted persistence, bounded routing and automatic intelligence regression checks."""
import os,sys,pathlib,tempfile,sqlite3,json
from unittest.mock import patch
root=pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0,str(root/'app/src/main/python'))
n=0
def check(x,name):
 global n
 assert x,name
 n+=1;print('PASS',name)
def reject(fn,name):
 try:fn()
 except ValueError:check(True,name)
 else:raise AssertionError(name)
with tempfile.TemporaryDirectory() as d:
 os.environ['GENESIS_HOME']=d;os.environ['GENESIS_DB']=d+'/genesis.db';os.environ['GENESIS_MODELS']=d+'/models'
 import genesis_core as core,native_cognition as cog,native_free as free,native_cloud as cloud
 core.init_vault()
 run=lambda text:cog.command(core,text,lambda:[])
 check('None.' in run('Show my objectives')['answer'],'empty goals')
 check('0/5' in run('Create a learning goal: photosynthesis')['answer'],'create encrypted learning goal')
 check('already exists' in run('Create a learning goal: Photosynthesis')['answer'],'deduplicate goal')
 check('1/5' in run('Complete objective stage 1: scope defined')['answer'],'record evidence')
 check('1/5' in run('Resume objective 1')['answer'],'resume saved progress')
 check('Review existing knowledge' in run('What should we work on next?')['answer'],'next pending stage')
 check('Objective #2' in run('Create an objective: improve local research')['answer'],'separate project goal')
 check('priority 1' in run('Set objective 2 priority 1')['answer'],'change priority')
 check('Next suggested objective: #2' in run('Show my objectives')['answer'],'priority ordering')
 check(run('"Create an objective: quoted"') is None,'quoted command does not mutate')
 check(run('Delete objective 1') is None,'deletion needs explicit confirmation')
 reject(lambda:run('Create an objective: api key secret'),'credential keywords refused')
 reject(lambda:run('Complete objective stage 9: no record'),'nonexistent stage refused')
 check('deleted' in run('Delete objective 2 confirm')['answer'],'explicit deletion')
 with sqlite3.connect(core.DB) as c:
  raw=c.execute('SELECT body FROM native_cognitive900 WHERE id=1').fetchone()[0]
 check(raw.startswith(core.ENC_MAGIC) and b'photosynthesis' not in raw,'ciphertext at rest')
 check(core.inspect_vault_payload(core.backup_payload())['encrypted_samples_verified']>=1,'backup recognizes encrypted goal field')
 with core.db() as c:
  c.execute('INSERT INTO history(mode,prompt,answer) VALUES(?,?,?)',('chat',core.seal_text('Explain photosynthesis'),core.seal_text('Unverified previous model content')))
 check('Explain photosynthesis' in run('Recall what we discussed about photosynthesis')['answer'],'cross-chat recall owner question')
 check('Unverified previous model content' not in run('Recall what we discussed about photosynthesis')['answer'],'does not recycle old model claims')
 check('flagged response: 1' in cog.audit([{'answer':'4 is prime.','origin':'Online Groq'}])['answer'],'detect arithmetic claim')
 check('incomplete response: 1' in cog.audit([{'answer':'partial','incomplete':True}])['answer'],'detect incomplete response')
 with patch.object(core,'fetch_public',side_effect=AssertionError('unexpected network')):
  check('local' in run('Show my objectives')['answer'],'local objectives require no network')
 # Simulate provider outputs without API credentials or network. A corrected fast response consumes two local quota units.
 def response(text,mode):return {'answer':text,'model':cloud.MODELS[mode],'finish':'stop','millis':10,'first_ms':1}
 cloud.CANCEL.clear()
 with patch.object(cloud,'load_key',return_value='fixture'),patch.object(cloud,'stream_answer',side_effect=[response('4 is prime.','fast'),response('4 is composite.','quality')]) as m:
  v=free.answer(core,pathlib.Path(d),'Define prime','reasoning',[])
  check(v['answer']=='4 is composite.' and m.call_count==2,'fast detected error escalates to quality')
  check(v['model_name']==cloud.MODELS['quality'],'correct provenance')
  check(json.loads(core.setting('free_daily_requests'))['count']==2,'retry consumes local request allowance')
 with patch.object(cloud,'load_key',return_value='fixture'),patch.object(cloud,'stream_answer',return_value=response('A prime exceeds one.','fast')) as m:
  free.answer(core,pathlib.Path(d),'Define prime','reasoning',[]);check(m.call_count==1,'no redundant correction call')
 with patch.object(cloud,'load_key',return_value='fixture'),patch.object(cloud,'stream_answer',side_effect=[response('4 is prime.','fast'),ValueError('quota')]) as m:
  v=free.answer(core,pathlib.Path(d),'Define prime','reasoning',[]);check(v['answer']=='4 is prime.' and m.call_count==2,'failed retry preserves flagged draft for existing review')
 print(f'{n} cognitive checks passed')
