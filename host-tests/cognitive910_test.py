"""Objective evidence, recovery, local history audit and explicit research routing tests."""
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
 import genesis_core as core,native_cognition as cog,native_bridge as bridge,native_research as research,native_free as free,native_cloud as cloud
 core.init_vault();run=lambda t:cog.command(core,t,lambda:[])
 # Simulate the legacy 9.0 object without new optional fields.
 with core.db() as c:c.execute('INSERT INTO native_cognitive900(body) VALUES(?)',(core.seal_text(json.dumps({'version':1,'kind':'learning','title':'Photosynthesis','priority':1,'progress':[]})),))
 check(f'0/{cog.MAX_EVIDENCE}' in run('Show objective 1')['answer'],'legacy schema reads')
 check('Paused' in run('Pause objective 1')['answer'],'pause persisted')
 check('Next suggested objective' not in run('Show my objectives')['answer'],'paused goal not scheduled')
 reject(lambda:run('Complete objective stage 1: done'),'pause prevents progress')
 reject(lambda:cog.research_request(core,'Research objective 1: chlorophyll'),'pause prevents research')
 check('Next:' in run('Continue objective 1')['answer'],'continue goal')
 check('Blocked:' in run('Block objective 1: missing references')['answer'],'record blocker')
 reject(lambda:run('Complete objective stage 1: done'),'blocker prevents progress')
 check('Next:' in run('Unblock objective 1')['answer'],'resolve blocker')
 note=core.save_memory_text('Photosynthesis converts light energy into chemical energy in plants.','owner')
 check('Linked evidence' in run(f'Link note {note} to objective 1')['answer'],'link note')
 check('already linked' in run(f'Link note {note} to objective 1')['answer'],'deduplicate note')
 check('1 current links' in run('Review objective evidence 1')['answer'],'review evidence')
 check('unverified' in run('Review objective evidence 1')['answer'],'uncertainty preserved')
 with sqlite3.connect(core.DB) as c: raw=c.execute('SELECT body FROM native_cognitive900 WHERE id=1').fetchone()[0]
 check(raw.startswith(core.ENC_MAGIC) and b'Photosynthesis' not in raw,'links encrypted')
 core.edit_note(note,'Updated evidence about photosynthesis.')
 check('changed since linking' in run('Review objective evidence 1')['answer'],'stale evidence flagged')
 check('Updated evidence' not in run('Review objective evidence 1')['answer'],'stale text not reused')
 check('Linked evidence' in run(f'Link note {note} to objective 1')['answer'],'explicit relink')
 check('1 current links' in run('Review objective evidence 1')['answer'],'relinked reference valid')
 check('Unlinked' in run(f'Unlink note {note} from objective 1')['answer'],'unlink')
 check(core.note_detail(note)['text']=='Updated evidence about photosynthesis.','original note survives unlink')
 run(f'Link note {note} to objective 1');core.edit_note(note,'',delete=True)
 check('deleted or unavailable' in run('Review objective evidence 1')['answer'],'missing evidence flagged')
 reject(lambda:run('Link note 99999 to objective 1'),'missing note rejected')
 secret=core.save_memory_text('api key secret for fixture','owner')
 reject(lambda:run(f'Link note {secret} to objective 1'),'sensitive note rejected')
 check(run('"Link note 1 to objective 1"') is None,'quoted command not executed')
 check('1 active' in run('Intelligence dashboard')['answer'],'dashboard aggregates state')
 check(cog.research_request(core,'Research objective 1: solar energy')==(1,'solar energy'),'explicit topic independent of saved title')
 reject(lambda:cog.research_request(core,'Research objective 999: public topic'),'unknown goal rejected')
 bridge._core=core;bridge.research=research
 with patch.object(core,'online_enabled',return_value=False):reject(lambda:bridge._research_route('Research objective 1: solar energy'),'offline research denied')
 with patch.object(core,'online_enabled',return_value=True):
  route=bridge._research_route('Research objective 1: solar energy')
  check(route=={'research_action':'dossier_learn','research_topic':'solar energy','objective_id':1},'route requires existing confirmation')
  reject(lambda:bridge._research_route('Research objective 1: https://example.com'),'URL not sent as topic')
 # Exercise exact real bridge chat_research code with mocked authorization and fetch, no credentials or network.
 bridge._root=pathlib.Path(d);bridge._unlocked=True
 public_note=core.save_memory_text('Research dossier evidence (not independently verified)\nTopic: solar energy\nPublic solar research excerpt.','native_research')
 with patch.object(bridge,'_action_owner_auth',return_value=True),patch.object(core,'online_enabled',return_value=True),patch.object(research,'research_dossier',return_value={'answer':'Evidence retrieved','saved':True,'note_id':public_note,'evidence':1}) as fetch:
  args={'text':'Research objective 1: solar energy','topic':'solar energy','mode':'dossier_learn','confirmed':True}
  result=json.loads(bridge.dispatch('chat_research',json.dumps(args)));check('Linked evidence' in result.get('answer',''),f'confirmed research links note: {result}')
  check(fetch.call_count==1 and fetch.call_args.args[1]=='solar energy','only approved topic sent')
  result=json.loads(bridge.dispatch('chat_research',json.dumps(dict(args,topic='changed'))));check('error' in result and fetch.call_count==1,'changed topic rejected')
  result=json.loads(bridge.dispatch('chat_research',json.dumps(dict(args,confirmed=False))));check('error' in result and fetch.call_count==1,'unconfirmed request denied')
 with core.db() as c:
  cur=c.execute('INSERT INTO history(mode,prompt,answer) VALUES(?,?,?)',('chat',core.seal_text('Calculate 4 plus 5'),core.seal_text('bad result')))
  meta=core.response_meta210('unknown');meta['native_finish']='length';meta['native_problem']='recorded';core.save_meta210(c,cur.lastrowid,meta)
 check('incomplete: length' in run('Review recent errors')['answer'],'cross-session metadata audit')
 check('bad result' not in run('Review recent errors')['answer'],'does not expose full old answer')
 def response(text,mode):return {'answer':text,'model':cloud.MODELS[mode],'finish':'stop','millis':10,'first_ms':1}
 cloud.CANCEL.clear()
 with patch.object(cloud,'load_key',return_value='fixture'),patch.object(cloud,'stream_answer',side_effect=[response('4 is prime.','quality'),response('4 is composite.','quality')]) as m:
  v=free.answer(core,pathlib.Path(d),'Explain the number four','reasoning',[])
  check(v['answer']=='4 is composite.' and m.call_count==2,'quality response bounded repair')
 # 10.0 learning triage: real encrypted core with no external requests.
 run('Create a learning goal: solar energy storage')
 run('Set objective 2 priority 1')
 run('Set objective 1 priority 3')
 check('Plan next step for objective 2' in run('Learning queue')['answer'],'priority queue chooses most important actionable goal')
 with patch.object(core,'fetch_public',side_effect=AssertionError('unexpected network')):
  check('Research objective 2: solar energy storage' in run('Plan next step for objective 2')['answer'],'missing evidence prompts explicit research')
  note2=core.save_memory_text('Solar energy is converted to electricity.','owner')
  run(f'Link note {note2} to objective 2')
  brief=run('Objective brief 2')['answer']
  check('storage' in brief and 'Potential knowledge gaps' in brief,'lexical gap reported')
  check('not a measure of truth' in brief,'no factual verification claim')
  core.edit_note(note2,'Changed note.')
  check('Resolve stale or missing notes' in run('Objective brief 2')['answer'],'changed evidence blocks suggestion')
  run('Pause objective 2')
  check('Plan next step for objective 1' in run('Learning queue')['answer'],'paused goal excluded')
  check('No external action proposed' in run('Objective brief 2')['answer'],'pause respected in brief')
 check(run('"Learning queue"') is None,'quoted command not executed')
 def partial(text,mode):return dict(response(text,mode),finish='length')
 with patch.object(cloud,'load_key',return_value='fixture'),patch.object(cloud,'stream_answer',side_effect=[partial('Incomplete','fast'),response('Complete concise reply.','quality')]) as m:
  v=free.answer(core,pathlib.Path(d),'Define energy','reasoning',[])
  check(v['answer']=='Complete concise reply.' and m.call_count==2,'short truncated answer gets one quality retry')
 with patch.object(cloud,'load_key',return_value='fixture'),patch.object(cloud,'stream_answer',return_value=partial('Partial response','quality')) as m:
  free.answer(core,pathlib.Path(d),'Explain '+('solar '*100),'reasoning',[]);check(m.call_count==1,'long task not retried automatically')
 print(f'{n} cognitive checks passed (including 10.0)')
