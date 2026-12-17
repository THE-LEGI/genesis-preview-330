"""Expanded capacity and pagination, including former limits and boundary rollback."""
import os,sys,pathlib,tempfile
root=pathlib.Path(__file__).resolve().parents[1];sys.path.insert(0,str(root/'app/src/main/python'))
with tempfile.TemporaryDirectory() as d:
 os.environ['GENESIS_HOME']=d;os.environ['GENESIS_DB']=d+'/genesis.db';os.environ['GENESIS_MODELS']=d+'/models'
 import genesis_core as core,native_cognition as cog,native_identity as identity
 core.init_vault();run=lambda t:cog.command(core,t,lambda:[])
 def reject(fn):
  try:fn()
  except ValueError:return
  raise AssertionError('Expected bounded rejection')
 assert (cog.MAX_GOALS,cog.MAX_EVIDENCE,cog.MAX_TOPICS)==(120,24,16)
 for i in range(120):run('Create a learning goal: Subject '+str(i))
 assert '120 total · page 1/4' in run('Show objectives')['answer']
 assert '#120 · Open' in run('Show objectives page 4')['answer']
 assert '#31 · Open' in run('Show objectives page 2')['answer']
 reject(lambda:run('Show objectives page 5'))
 reject(lambda:run('Create a learning goal: One too many'))
 run('Add learning topics 1: '+' | '.join('topic '+str(i) for i in range(16)))
 assert len(cog.get(core,1)['topics'])==16
 reject(lambda:run('Add learning topics 1: Extra topic'))
 for i in range(24):
  n=core.save_memory_text('Public evidence sample '+str(i),'owner');run(f'Link note {n} to objective 1')
 assert len(cog.get(core,1)['evidence'])==24
 assert '24 total references · page 1/2' in run('Review objective evidence 1')['answer']
 assert f'Note #{n}' in run('Review objective evidence 1 page 2')['answer']
 reject(lambda:run('Review objective evidence 1 page 3'))
 reject(lambda:cog.research_request(core,'Research next topic 1'))
 assert 'independent judgment' in identity.model_prompt() and 'never steal' in identity.model_prompt()
 print('Expanded capacity, pagination, boundary and identity checks passed.')
