"""Priority scheduling and revision-bound evidence assessment, local fixtures."""
import os,sys,pathlib,tempfile,sqlite3,json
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
 import genesis_core as core,native_cognition as cog
 core.init_vault();run=lambda t:cog.command(core,t,lambda:[])
 check('No eligible research tasks' in run('Learning queue')['answer'],'empty queue')
 for name in ['Biology','Astronomy','Physics']:run('Create a learning goal: '+name)
 for i,topic in enumerate(['chlorophyll','galaxies','optics'],1):run(f'Add learning topics {i}: {topic}')
 run('Set objective 2 priority 1');run('Set objective 3 priority 3')
 q=run('Learning queue')['answer'];check(q.index('Objective #2')<q.index('Objective #1')<q.index('Objective #3'),'priority order')
 check('Next command: Research next topic 2' in q,'explicit next command')
 run('Pause objective 2');check('Next command: Research next topic 1' in run('Learning queue')['answer'],'pause excluded')
 run('Block objective 1: missing source');check('Next command: Research next topic 3' in run('Learning queue')['answer'],'blocked excluded')
 for _ in cog.STEPS:run('Complete objective stage 3: Owner recorded stage')
 check('No eligible research tasks' in run('Learning queue')['answer'],'completed excluded')
 run('Unblock objective 1');run('Continue objective 2')
 note=core.save_memory_text('Public evidence about galaxies.','native_research')
 reject(lambda:run(f'Assess note {note} for objective 2: disputed'),'unlinked assessment denied')
 run(f'Link note {note} to objective 2');cog.agenda_record(core,2,'galaxies',note)
 check('Next command: Research next topic 1' in run('Learning queue')['answer'],'linked topic excluded')
 check('Owner assessment saved' in run(f'Assess note {note} for objective 2: supported')['answer'],'assessment persisted')
 q=run('Review objective evidence 2')['answer'];check('owner assessment: supported' in q and 'independently unverified' in q,'truth uncertainty preserved')
 check('supported'==cog.get(core,2)['evidence'][0]['assessment'],'stored assessment')
 with sqlite3.connect(core.DB) as c: raw=c.execute('SELECT body FROM native_cognitive900 WHERE id=2').fetchone()[0]
 check(raw.startswith(core.ENC_MAGIC) and b'supported' not in raw,'assessment encrypted')
 run(f'Assess note {note} for objective 2: disputed')
 check('needs review' in run('Show learning agenda 2')['answer'],'disputed evidence reopens topic')
 check('Next command: Research next topic 2' in run('Learning queue')['answer'],'disputed topic reprioritized')
 check(cog.research_request(core,'Research next topic 2')==(2,'galaxies'),'existing explicit research route')
 run(f'Assess note {note} for objective 2: uncertain');check('owner assessment: uncertain' in run('Review objective evidence 2')['answer'],'uncertain distinct')
 core.edit_note(note,'Updated evidence about galaxies.')
 reject(lambda:run(f'Assess note {note} for objective 2: supported'),'stale assessment denied')
 check('owner assessment: uncertain' not in run('Review objective evidence 2')['answer'],'stale assessment hidden')
 run(f'Link note {note} to objective 2');check('assessment' not in cog.get(core,2)['evidence'][0],'relink clears old assessment')
 check(run('"Learning queue"') is None,'quoted command not executed')
 check(run(f'Assess note {note} for objective 2: verified') is None,'no unsupported verified verdict')
 run(f'Unlink note {note} from objective 2');check(core.note_detail(note)['text']=='Updated evidence about galaxies.','unlink preserves note')
 # Capacity guard prevents suggesting work that the existing research route cannot accept.
 for i in range(cog.MAX_EVIDENCE):
  n_id=core.save_memory_text('Public evidence entry '+str(i),'owner');run(f'Link note {n_id} to objective 2')
 check('evidence limit: 1' in run('Learning queue')['answer'],'capacity excluded')
 check('Next command: Research next topic 1' in run('Learning queue')['answer'],'capacity skip chooses next')
 print(f'{n} priority and evidence checks passed')
