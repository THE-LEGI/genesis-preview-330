"""Local learning agenda, approved research routing and response recovery tests."""
import os,sys,pathlib,tempfile,json,sqlite3
from unittest.mock import patch
root=pathlib.Path(__file__).resolve().parents[1];sys.path.insert(0,str(root/'app/src/main/python'))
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
 check('Objective #1' in run('Create a learning goal: Biology')['answer'],'create goal')
 check('pending' in run('Add learning topics 1: chlorophyll | solar energy')['answer'],'add public topics')
 check(len(cog.get(core,1)['topics'])==2,'persist two topics')
 run('Add learning topics 1: Chlorophyll');check(len(cog.get(core,1)['topics'])==2,'casefold dedup')
 reject(lambda:run('Add learning topics 1: https://example.com'),'URL rejected')
 reject(lambda:run('Add learning topics 1: gsk_123456789012345678'),'credential rejected')
 reject(lambda:run('Add learning topics 1: '+' | '.join('topic '+str(i) for i in range(cog.MAX_TOPICS-1))),'capacity transaction rejected')
 check(len(cog.get(core,1)['topics'])==2,'capacity rollback')
 check(cog.research_request(core,'Research next topic 1')==(1,'chlorophyll'),'deterministic first topic')
 run('Pause objective 1');reject(lambda:cog.research_request(core,'Research next topic 1'),'pause prevents research');run('Continue objective 1')
 run('Block objective 1: source unavailable');reject(lambda:cog.research_request(core,'Research next topic 1'),'block prevents research');run('Unblock objective 1')
 with sqlite3.connect(core.DB) as c: raw=c.execute('SELECT body FROM native_cognitive900 WHERE id=1').fetchone()[0]
 check(raw.startswith(core.ENC_MAGIC) and b'chlorophyll' not in raw,'encrypted agenda')
 bridge._core=core;bridge._root=pathlib.Path(d);bridge._unlocked=True;bridge.research=research
 note=core.save_memory_text('Public source evidence about chlorophyll.','native_research')
 with patch.object(bridge,'_action_owner_auth',return_value=True),patch.object(core,'online_enabled',return_value=True),patch.object(research,'research_dossier',return_value={'answer':'Evidence retrieved','saved':True,'note_id':note,'evidence':1}) as fetch:
  args={'text':'Research next topic 1','topic':'chlorophyll','mode':'dossier_learn','confirmed':False}
  check('error' in json.loads(bridge.dispatch('chat_research',json.dumps(args))) and fetch.call_count==0,'unapproved network request rejected')
  args['confirmed']=True;args['topic']='changed'
  check('error' in json.loads(bridge.dispatch('chat_research',json.dumps(args))) and fetch.call_count==0,'changed query rejected')
  args['topic']='chlorophyll';r=json.loads(bridge.dispatch('chat_research',json.dumps(args)))
  check('Learning agenda updated' in r.get('answer',''),'confirmed research records evidence')
  check(fetch.call_count==1 and fetch.call_args.args[1]=='chlorophyll','only approved topic sent')
 check(cog.research_request(core,'Research next topic 1')==(1,'solar energy'),'advances after linked evidence')
 check('evidence linked (unverified)' in run('Show learning agenda 1')['answer'],'uncertainty preserved')
 core.edit_note(note,'Updated evidence about chlorophyll.')
 check(cog.research_request(core,'Research next topic 1')==(1,'chlorophyll'),'stale evidence reopened')
 check('needs review' in run('Show learning agenda 1')['answer'],'stale label')
 run(f'Link note {note} to objective 1');check(cog.research_request(core,'Research next topic 1')==(1,'solar energy'),'explicit revision acceptance')
 run(f'Unlink note {note} from objective 1');check(cog.research_request(core,'Research next topic 1')==(1,'chlorophyll'),'unlink reopens topic')
 run('Remove learning topic 1 from objective 1');check(cog.research_request(core,'Research next topic 1')==(1,'solar energy'),'remove topic')
 check(core.note_detail(note)['text']=='Updated evidence about chlorophyll.','original note survives')
 reject(lambda:run('Remove learning topic 9 from objective 1'),'invalid index')
 run('Remove learning topic 1 from objective 1');reject(lambda:cog.research_request(core,'Research next topic 1'),'empty queue stops')
 check(run('"Add learning topics 1: text"') is None,'quoted command not executed')
 def response(text,finish='stop'):return {'answer':text,'model':cloud.MODELS['quality'],'finish':finish,'millis':10,'first_ms':1}
 cloud.CANCEL.clear()
 with patch.object(cloud,'load_key',return_value='fixture'),patch.object(cloud,'stream_answer',side_effect=[response('Incomplete','length'),response('Complete')]) as m:
  v=free.answer(core,pathlib.Path(d),'Explain the number four','reasoning',[])
  check(v['answer']=='Complete' and m.call_count==2,'truncated response retried once')
 with patch.object(cloud,'load_key',return_value='fixture'),patch.object(cloud,'stream_answer',side_effect=[response('Incomplete','length'),response('Still incomplete','length')]) as m:
  v=free.answer(core,pathlib.Path(d),'Explain the number four','reasoning',[])
  check(v['runtime']['finish']=='length' and m.call_count==2,'bounded retry preserves incomplete status')
 with patch.object(cloud,'load_key',return_value='fixture'),patch.object(cloud,'stream_answer',return_value=response('Complete')) as m:
  v=free.answer(core,pathlib.Path(d),'Explain the number four','reasoning',[])
  check(m.call_count==1,'no redundant retry')
 print(f'{n} new learning and recovery checks passed')
