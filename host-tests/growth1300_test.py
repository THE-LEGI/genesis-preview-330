"""13.0.0 deterministic growth, encrypted objectives and exact reasoning regressions."""
import os,sys,pathlib,tempfile,sqlite3,json
root=pathlib.Path(__file__).resolve().parents[1];sys.path.insert(0,str(root/'app/src/main/python'))
count=0
def check(condition,label):
 global count
 assert condition,label
 count+=1;print('PASS',label)
def reject(fn,label):
 try:fn()
 except ValueError:check(True,label)
 else:raise AssertionError(label)
with tempfile.TemporaryDirectory() as d:
 os.environ['GENESIS_HOME']=d;os.environ['GENESIS_DB']=d+'/genesis.db';os.environ['GENESIS_MODELS']=d+'/models'
 import genesis_core as core,native_cognition as cog,native_evolution as evo
 core.init_vault();run=lambda t:cog.command(core,t,lambda:[])
 def record(finish='eos',problem='',label='Local llama.cpp'):
  with core.db() as c:
   ident=c.execute('INSERT INTO history(mode,prompt,answer) VALUES(?,?,?)',('chat',core.seal_text('fixture'),core.seal_text('fixture'))).lastrowid
   core.save_meta210(c,ident,{'native_finish':finish,'native_problem':problem,'native_label':label})
 check('No measured failure' in run('Run cognitive growth cycle')['answer'],'empty cycle')
 check('No recorded failure signals' in run('Adopt improvement plan')['answer'],'no invented objective')
 run('Start a learning goal about Photosynthesis')
 check('Next learning topic: objective #1' in run('Run learning cycle')['answer'],'actual learning queue')
 record('length');record('length');record('timeout');record(label='Local tool · GENESIS cognitive workspace');record()
 check('Reduce incomplete answers (2/4' in run('Run learning cycle')['answer'],'actual prioritized failure, local tool excluded')
 check('Objective #2' in run('Adopt improvement plan')['answer'],'save measured improvement')
 base=cog.get(core,2)['improvement'];check(base['count']==2 and base['sample']==4,'exact baseline')
 with sqlite3.connect(core.DB) as c: raw=c.execute('SELECT body FROM native_cognitive900 WHERE id=2').fetchone()[0]
 check(raw.startswith(core.ENC_MAGIC) and b'boundary' not in raw,'baseline encrypted')
 check('already exists' in run('Adopt improvement plan')['answer'] and cog.get(core,2)['improvement']==base,'duplicate preserves original baseline')
 check('Existing measured objective #2' in run('Run learning cycle')['answer'],'cycle resumes existing improvement')
 check('Collect at least 10' in run('Review improvement 2')['answer'],'no tiny follow-up comparison')
 for _ in range(10):record()
 check('New sample: 0/10' in run('Review improvement 2')['answer'] and '-50.0 percentage points' in run('Review improvement 2')['answer'],'post-boundary measurement')
 check(not cog.get(core,2)['progress'],'never auto-complete')
 with core.db() as c:c.execute('UPDATE history SET answer=? WHERE id=?',(core.seal_text('replacement'),base['boundary']))
 check('comparison unavailable' in run('Review improvement 2')['answer'],'reused or changed history boundary detected')
 reject(lambda:run('Review improvement 1'),'unmeasured objective rejected')
 a=core.save_memory_text('Measured length: 10 cm\nTopic: test','owner');b=core.save_memory_text('Measured length: 12 cm\nTopic: test','owner')
 for note in (a,b):run(f'Link note {note} to objective 1')
 check('Possible conflicting labelled values' in run('Check evidence health 1')['answer'],'conservative conflict signal')
 run(f'Assess note {a} for objective 1: uncertain')
 check('uncertain: 1' in run('Check evidence health 1')['answer'],'uncertain counted separately')
 run(f'Assess note {b} for objective 1: disputed')
 check('disputed: 1' in run('Check evidence health 1')['answer'] and 'No supported labelled-value conflict' in run('Check evidence health 1')['answer'],'disputed evidence excluded from conflict input')
 core.edit_note(a,'Measured length: 15 cm')
 check('stale: 1' in run('Check evidence health 1')['answer'],'revision mismatch')
 core.edit_note(b,'',delete=True)
 check('missing: 1' in run('Check evidence health 1')['answer'],'deleted note not trusted')
 for _ in cog.STEPS:run('Complete objective stage 1: owner evidence')
 reject(lambda:cog.research_request(core,'Research objective 1: photosynthesis'),'direct research cannot bypass completion')
 check(run('"Adopt improvement plan"') is None,'quoted command does not mutate')
 for q,v in [('Calculate 2 + 3 * 4','= 14.'),('Calculate 2 + 3 * 4.','= 14.'),('Calculate (2 + 3) * 4','= 20.'),('Compute (0.1 + 0.2) / 3','= 1/10'),('What is 7 / 3 + 1 / 3?','= 8/3'),('Calculate -2 * (-3 + 4)','= -2.'),('Calculate 1 / (2 - 2)','undefined'),('Calculate (2+3','Unbalanced')]:
  check(v in evo.compound_numeric_reply(q)['answer'],q)
 check(evo.compound_numeric_reply('Calculate 2+3; import os') is None,'no code')
 check(evo.compound_numeric_reply('Calculate 2**3 + 1')['problem'],'exponent rejected')
 check(evo.compound_numeric_reply('Calculate 1 2 + 3 + 4') is None,'adjacent numbers rejected')
 check(evo.compound_numeric_reply('Calculate 12 + 3') is None,'old route intact')
 check(evo.compound_numeric_reply('Calculate 9999999999 + 1 + 2') is None,'oversized literal rejected')
 print(count,'growth checks passed')
