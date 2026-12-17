"""Local 12.0.0 regression checks. No external calls, no model claims."""
import os,sys,pathlib,tempfile,json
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
 import genesis_core as core,native_cognition as cog,native_evolution as e,native_bridge as b
 core.init_vault();run=lambda t:cog.command(core,t,lambda:[])
 check('9/9' in run('Self test intelligence')['answer'],'actual deterministic self-test')
 for q,ans in [('Calculate 0.1 + 0.2','= 0.3.'),('Calculate 12.5% of 240','= 30.'),('What is 7 divided by 3?','7/3 (approximately'),('What is 1 divided by 0?','undefined'),('Calculate -0.5 times 3','= -1.5.'),('Calculate 3 / 8','= 0.375.'),('Compute 9.5 minus 2.25','= 7.25.'),('Calculate 0.00000001 / 33554432','= 0.000000000000000298023223876953125.')]:
  check(ans in e.exact_numeric_reply(q)['answer'],q)
 check(e.exact_numeric_reply('What is 127 multiplied by 34?') is None,'existing whole number explanation route intact')
 check(e.exact_numeric_reply('Calculate 1 + 2; print(secret)') is None,'no arbitrary code')
 check(bool(e.math_claim_problem('0.1 + 0.2 = 0.4.')),'decimal inconsistency')
 check(not e.math_claim_problem('0.1 + 0.2 = 0.3.'),'correct decimal accepted')
 check(not e.math_claim_problem('0.1 + 0.2 + 0.3 = 0.6.'),'chained calculation ignored')
 check('No recorded failure signals' in run('Self improvement plan')['answer'],'no invented failure')
 with core.db() as c:
  for meta in [{'native_finish':'length','native_problem':'Math review: fixture'},{'native_finish':'timeout'},{'native_finish':'length','native_problem':'Possible inaccurate app-identity claim'},{'native_finish':'eos'}]:
   tid=c.execute('INSERT INTO history(mode,prompt,answer) VALUES(?,?,?)',('chat',core.seal_text('fixture'),core.seal_text('fixture'))).lastrowid
   core.save_meta210(c,tid,meta)
 plan=run('Plan your own improvement')['answer'];check('Reduce incomplete answers · 2' in plan,'counted actual truncation');check('Improve response latency · 1' in plan,'timeout category');check('Improve identity consistency · 1' in plan,'identity category');check('Improve exact reasoning · 1' in plan,'arithmetic category');check('fixture' not in plan,'no raw warning data exposed')
 check('4 topics' in run('Start a learning goal about Photosynthesis')['answer'],'natural public goal seeded')
 check('already exists' in run('Start a learning goal about Photosynthesis')['answer'],'deduplicate goal');check(len(cog.get(core,1)['topics'])==4,'agenda persisted')
 check('4 topics' in run('Start a learning goal about Galaxies')['answer'],'second goal')
 run('Set objective 2 priority 1');check(cog.research_request(core,'Research next topic')==(2,'Galaxies'),'cross-objective priority')
 run('Pause objective 2');check(cog.research_request(core,'Learn the next topic')==(1,'Photosynthesis'),'paused skip')
 run('Continue objective 2');run('Block objective 2: missing evidence');check(cog.research_request(core,'Continue my learning')==(1,'Photosynthesis'),'blocked skip')
 reject(lambda:run('Start a learning goal about https://example.com'),'no links in public agenda')
 reject(lambda:run('Start a learning goal about api key secret'),'no credentials in public agenda')
 check(run('"Start a learning goal about X"') is None,'quoted command not executed')
 note=core.save_memory_text('Photosynthesis converts light into chemical energy in plants.','owner');run(f'Link note {note} to objective 1');cog.agenda_record(core,1,'Photosynthesis',note)
 check(cog.research_request(core,'Research next topic')==(1,'Photosynthesis fundamentals'),'current topic skipped')
 q=run('Connect my knowledge about photosynthesis')['answer'];check('#1 · Photosynthesis' in q and '1 linked notes' in q,'objective memory connections');check('No notes changed or external query sent' in q,'read-only')
 run(f'Assess note {note} for objective 1: disputed');check(cog.research_request(core,'Research next topic')==(1,'Photosynthesis'),'disputed evidence reopened')
 b._core=core;import native_research as research;b.research=research
 with patch.object(core,'online_enabled',return_value=False):reject(lambda:b._research_route('Research next topic'),'web off denies request')
 with patch.object(core,'online_enabled',return_value=True):
  route=b._research_route('Research next topic');check(route=={'research_action':'dossier_learn','research_topic':'Photosynthesis','objective_id':1},'existing approval route only')
 for _ in cog.STEPS:run('Complete objective stage 1: Owner recorded evidence')
 reject(lambda:cog.research_request(core,'Research next topic'),'all ineligible stop');reject(lambda:cog.agenda_next(core,1),'completed goal stops queued research')
 print(n,'autonomous intelligence checks passed')
