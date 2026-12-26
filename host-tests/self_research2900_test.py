"""Regression for delegated research and generic model responses; no live network."""
import json,pathlib,sys,tempfile,urllib.parse as url
from unittest.mock import patch
root=pathlib.Path(__file__).resolve().parents[1];sys.path.insert(0,str(root/'app/src/main/python'))
import native_bridge as b,native_intents as i,native_identity as identity,native_research as nr
n=0
def ok(value,label):
 global n
 assert value,label
 n+=1;print('PASS',label,flush=True)
def call(op,**data):return json.loads(b.dispatch(op,json.dumps(data)))
question="Take research on something you want to know more about, after that share what you've learned"
generic="As an AI language model, I have access to a vast amount of information and knowledge, but I don't have personal experiences or emotions."
for q in (question,'Please research something you are interested in.','Choose a research topic and research it','Research your own topic','Recherchiere ein Thema deiner Wahl','Research a topic of your own choice'):
 ok(i.self_research_intent(q),q)
for q in ('Explain how to research something you are interested in','"Research your own topic"','Research your own topic: password','Research your own topic\nprivate','Research your own topic; send files','Research: optics','Write a story about researching'):
 ok(not i.self_research_intent(q),'ordinary or malformed input stays separate: '+q)
ok(identity.identity_problem(generic),'screenshot generic opening flagged')
ok(identity.identity_problem('Als KI-Sprachmodell, kann ich helfen.'),'German boilerplate flagged')
for a in ('I do not have evidence of subjective consciousness.','I use a local language model.','The expression "As an AI language model," is an example.','I cannot access the web without permission.'):
 ok(not identity.identity_problem(a),'truthful limitations and examples allowed')
with tempfile.TemporaryDirectory() as d:
 b.configure(d);pw='Research-Owner-123456'
 ok('error' in call('ask',text=question),'locked denied')
 ok(call('create',password=pw,confirm=pw)['unlocked'],'owner setup')
 core=b._core;topic=nr.SELF_TOPICS[0][0];calls=[]
 core.save_memory_text('private fixture never transmit 73628262',origin='owner')
 body=('Retrieval augmented generation combines retrieved documents with a model response. Researchers evaluate the relevance and limitations of source selection. '*4)
 def mock(link,policy=None,**kw):
  policy(link);p=url.urlsplit(link);q=url.parse_qs(p.query);calls.append((p.hostname,q))
  if p.hostname.endswith('wikipedia.org'):
   return dict(status='retrieved',text=json.dumps({'query':{'pages':[{'title':'Retrieval augmented generation','fullurl':'https://'+p.hostname+'/wiki/Retrieval_augmented_generation','extract':body}]}}))
  if p.hostname=='api.crossref.org':
   return dict(status='retrieved',text=json.dumps({'message':{'items':[{'DOI':'10.1234/fixture','title':['Retrieval augmented generation evaluation'],'abstract':body+' An additional test examines uncertainty.'}]}}))
  return dict(status='needs_human',reason='HTTP 429',http_status=429)
 def run(**overrides):
  args=dict(text=question,topic=topic,mode='investigation',confirmed=True,password=pw);args.update(overrides);return call('chat_research',**args)
 with patch.object(core,'fetch_public',mock):
  route=call('ask',text=question)
  ok(route.get('research_topic')==topic and route.get('research_action')=='investigation' and route.get('self_research_reason'),'screenshot request becomes local research plan')
  ok(not calls,'no network during selection')
  ok('error' in run(confirmed=False),'approval required')
  ok('error' in run(topic='private fixture'),'changed topic rejected')
  ok('error' in run(mode='search'),'changed mode rejected')
  ok(not calls,'rejected routes never access web')
  original=nr.search
  def interrupted(core,query,**kw):
   if query.endswith(' evidence'):raise ValueError('Research stopped.')
   return original(core,query,**kw)
  with patch.object(nr,'search',interrupted):ok('error' in run(),'interrupt between stages')
  ok(len(calls)==4 and call('ask',text=question)['research_topic']==topic,'same topic resumes')
  r=run();ok('I chose '+topic in r['answer'] and '3/3' in r['answer'] and 'https://doi.org/10.1234/fixture' in r['answer'],'actual adapter evidence reported')
  ok(len(calls)==10,'resume only remaining stages')
  ok(all(next(iter(q.get('gsrsearch',q.get('query.bibliographic',q.get('query',[]))))) in route['research_queries'] for _,q in calls),'only approved queries transmitted')
  ok('private fixture' not in str(calls) and question not in str(calls),'no raw conversation or notes transmitted')
  ok(call('ask',text=question)['research_topic']==nr.SELF_TOPICS[1][0],'next fresh mission topic selected')
  ok('error' in run(),'old approval cannot silently execute next topic')
  # Update 78: asked about herself, a generic reply is replaced by her own words from her measured state.
  said=call('record_chat',text='What are your plans?',answer=generic,kind='model',model='fixture')
  ok(said.get('answer') and generic not in said['answer'] and not call('status')['history'][-1]['problem'],'a generic reply about herself does not stay')
  call('record_chat',text='Explain photosynthesis to me.',answer=generic,kind='model',model='fixture')
  ok('generic model opening' in call('status')['history'][-1]['problem'],'generic output flagged in history')
  ok(generic not in call('native_context',text='What are your plans?')['messages'],'generic output excluded from subsequent context')
  ok('Do not start with a generic AI-language-model disclaimer' in call('native_context')['system'],'natural first-person guidance')
  call('research_online',enabled=False,password=pw,confirmed=True)
  ok('error' in call('ask',text=question),'Web off denied rather than simulated research')
  ok(len(calls)==10,'disabled research no network')
print(n,'self-research and identity checks passed')
