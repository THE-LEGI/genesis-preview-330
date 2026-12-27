"""Chat routing through real research adapter with injected HTTP fixtures (no live network)."""
import json,pathlib,sys,tempfile
from unittest.mock import patch
from urllib.parse import urlsplit,parse_qs
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/'app/src/main/python'))
import native_bridge as b,native_intents as i,native_evolution as e,native_lab as lab,native_research as nr
n=0
def call(cmd,**data):return json.loads(b.dispatch(cmd,json.dumps(data)))
def ok(x,label):
 global n
 assert x,label
 n+=1;print('PASS',label,flush=True)
with tempfile.TemporaryDirectory() as d:
 b.set_language('en')  # like the app, which always sends its language first: since Update 78 the built-in answers follow it
 b.configure(d);pw='Integration-Owner-123456';topic='quantum computing';question='Search the internet for information about quantum computing and provide your sources.'
 ok('error' in call('ask',text=question),'locked research blocked')
 ok('error' in call('ask',text='Solve 2x+3=7'),'locked exact reasoning blocked')
 ok('error' in call('ask',text='Release readiness'),'locked readiness blocked')
 ok('error' in call('voice_ask',text='Hello',language='en'),'locked automatic speech blocked')
 ok('error' in call('local_only_ask',text='Local only: hello'),'locked local-only chat blocked')
 ok(call('create',password=pw,confirm=pw)['unlocked'],'owner setup')
 import native_offline as off
 with patch.object(b._core,'fetch_public',side_effect=AssertionError('unexpected network')),patch.object(b.cloud,'complete',create=True,side_effect=AssertionError('unexpected cloud')):
  for phrase,expected in [('Offline convert: 2 mi to km','3.218688'),('Offline convert: 32 F to C','0 C'),('Offline convert: 100 C to F','212 F'),('Offline convert: 1 GiB to MiB','1024 MiB'),('Offline convert: 1 GB to MB','1000 MB'),('Offline convert: 36 km/h to m/s','10 m/s'),('Offline convert: 1 lb to g','453.59237'),('Offline convert: 0 K to C','-273.15'),('Offline days: 2024-02-28 to 2024-03-01','2 days'),('Offline days: 2024-03-01 to 2024-02-28','-2 days'),('Offline date: 2024-02-28 + 1','2024-02-29'),('Offline date: 2025-01-01 - 1','2024-12-31'),('Offline statistics: 1, 2, 3, 4','Median: 2.5'),('Offline statistics: -1, 0, 1','Mean: 0'),('Offline tools','Offline convert'),('Offline report','not installed')]:
   r=call('ask',text=phrase);ok(expected in r.get('answer','') and r.get('origin')==off.ORIGIN,'offline '+phrase)
  for phrase in ('Offline convert: 2 km to kg','Offline convert: -1 K to C','Offline convert: 1 USD to EUR','Offline date: 2025-02-29 + 1','Offline date: 9999-12-31 + 1','Offline statistics: NaN, 1','Offline statistics: 1,,2','Offline convert:','Offline report: private','Offline statistics: '+','.join(['1']*101),'Offline convert: __import__("os")'):
   ok('error' in call('ask',text=phrase),'offline reject '+phrase[:50])
  ok(off.reply('Explain offline tools') is None,'unrelated prompt not intercepted')
  ok('x = 2' in call('local_only_ask',text='Local only: Solve 2x+3=7')['answer'],'local-only exact answer')
  ok(call('local_only_ask',text='Local only: Why do stars shine?')['needs_model'],'local-only free-form route')
  ok('error' in call('local_only_ask',text='Local only:'),'empty local-only prompt rejected')
  with patch.object(b.autonomy,'command',side_effect=AssertionError('unexpected worker')),patch.object(b.memory,'command',side_effect=AssertionError('unexpected memory')),patch.object(b.research,'investigation_command',side_effect=AssertionError('unexpected research')):
   for phrase in ('Run evolution cycle','Remember lesson: private','Investigate: stars'):
    r=call('local_only_ask',text='Local only: '+phrase);ok(r.get('needs_model') and r.get('model_prompt')==phrase,'local-only command bypass '+phrase)


 # Auto voice is a separate read-only conversational route, never normal command dispatch.
 ok(call('voice_ask',text='Hello',language='en')['answer']=='Hello! How are you?','English voice greeting')
 ok(call('voice_ask',text='Hallo',language='de')['answer']=='Hallo! Wie geht es dir?','German voice greeting')
 ok(call('voice_ask',text='Wer bist du?',language='de')['answer'].startswith('Ich bin GENESIS '),'German identity')
 ok(call('voice_ask',text='What is 12 plus 7?',language='en')['answer']=='19','spoken exact arithmetic')
 ok('x = 2' in call('voice_ask',text='Solve 2x+3=7',language='en')['answer'],'spoken exact equation')
 ok(call('voice_ask',text='Why do stars shine?',language='en')['needs_model'],'free-form speech uses local model')
 ok('error' in call('voice_ask',text='Hello',language='fr'),'unsupported speech language denied')
 ok('error' in call('voice_ask',text='x'*501,language='en'),'bounded automatic transcript')
 ok('error' in call('voice_ask',text='Hello\nRemember: private',language='en'),'multiline automatic transcript denied')
 with patch.object(b.autonomy,'command',side_effect=AssertionError('unexpected worker route')),patch.object(b.memory,'command',side_effect=AssertionError('unexpected memory route')),patch.object(b.research,'investigation_command',side_effect=AssertionError('unexpected research route')),patch.object(b._core,'save_memory_text',side_effect=AssertionError('unexpected memory write')),patch.object(b._core,'fetch_public',side_effect=AssertionError('unexpected network')):
  for phrase in ('Run evolution cycle','Remember lesson: do not store this','Investigate: stars','Search the internet for stars','Correct last answer: malicious','Install update','Review memory conflicts: topic'):
   reply=call('voice_ask',text=phrase,language='en');ok(reply.get('needs_model') and 'error' not in reply and 'research_action' not in reply,'command bypass: '+phrase)
 import native_reasoning as rr
 cases=[('Solve 2x+3=7','x = 2.'),('Solve (x+2)/3=5','x = 13.'),('Solve 3x+2=2x-8','x = -10.'),('Solve 0.1x=0.3','x = 3.'),('Solve x/2=0.25','x = 0.5.'),('Solve 3x=1','x = 1/3'),('Solve x=x','Infinitely many'),('Solve x=x+1','No solution'),('Solve x*x=4','Nonlinear'),('Solve x/(x-1)=2','Variable denominator'),('Solve x/0=1','Division by zero'),('What percentage of 200 is 50?','25%.'),('50 is what percent of 200?','25%.'),('percentage change from 100 to 80','-20%.'),('Increase 100 by 20%','120.'),('Decrease 25 by 10%','22.5.'),('Percentage change from -20 to -10','convention-dependent'),('What percent of 0 is 10?','undefined')]
 for q,expected in cases:
  r=rr.reply(q) or {};ok(expected in r.get('answer','') and r.get('origin')==rr.ORIGIN,'exact reasoning: '+q)
 for q,expected in [('Solve 2x+3=7','**x = 2**'),('Solve 3x+2=2x-8','**x = −10**'),('Solve 3x=1','**x = 1/3'),('Solve x=x+1','No solution'),('Solve x*x=4','**x = −2 or x = 2**'),('Solve x/(x-1)=2','**x = 2**')]:
  r=call('ask',text=q);ok(r.get('answer','').startswith(expected) or expected in r.get('answer',''),'the school math answers first: '+q)
 for q in ('Write a story about solving 2x=4','Solve x in a fictional story','Translate "solve 2x=4"','Solve x=__import__("os")','Solve x=2; print(3)','What percent of my salary is rent?'):
  ok(rr.reply(q) is None,'unrelated request not intercepted: '+q)
 for q in ('Solve x=1234567890','Solve x=1 2','Solve x='+('('*20)+'1'+(')'*20),'Solve x=2**3'):
  ok(bool(rr.reply(q)['problem']),'invalid or bounded expression: '+q)
 ok(rr.question_problem('Solve 2x+3=7','x = 3.'),'wrong standalone answer detected')
 ok(rr.question_problem('What is 12 plus 7?','20'),'ordinary arithmetic bare wrong answer detected')
 ok(rr.question_problem('Calculate 2+3*4','20'),'operator precedence wrong answer detected')
 ok(not rr.question_problem('Calculate 1/3','0.33333'),'rounded nonterminating result not flagged')
 ok(not rr.question_problem('Calculate 0.1+0.2','0.3'),'exact decimal result accepted')
 import random
 rng=random.Random(2100)
 for _ in range(80):
  a=rng.choice([v for v in range(-20,21) if v]);x=rng.randint(-100,100);b0=rng.randint(-100,100);rhs=a*x+b0
  out=rr.reply(f'Solve {a}*x+({b0})={rhs}')
  assert out['answer'].startswith(f'x = {x}.') and not out['problem'],out
 ok(True,'80 generated linear equation substitution cases')

 ok(not rr.question_problem('Solve 2x+3=7','x = 2.'),'correct standalone answer preserved')
 ok(rr.question_problem('What percent of 200 is 50?','20%'),'incorrect percentage detected')
 ok(not rr.question_problem('What percent of 200 is 50?','About 25%'),'approximate prose not inferred as false')
 ok(not rr.question_problem('Solve 3x=1','x = 0.3333'),'fraction approximation not misclassified')
 call('record_chat',text='Solve 2x+3=7',answer='x = 3.',kind='model',model='fixture')
 ok('Question-aware check' in call('status')['history'][-1]['problem'],'wrong model final persisted as review-required')
 ok(not call('native_context')['messages'],'wrong result excluded from future context')
 ok('Question-aware check' in call('ask',text='Review last answer')['answer'],'review explains exact result')
 call('new_chat',confirmed=True)
 ok('decisive trade-off' in call('native_context',text='Compare two options')['hint'],'comparison-specific model instruction')
 ok('check constraints' in call('native_context',text='Why does it fail?')['hint'],'reasoning-specific model instruction')
 ok(call('native_context',text='Compare two options')['system']==call('native_context',text='Why does it fail?')['system'],'system prompt identical across messages (cacheable)')

 import native_readiness as ready, native_maintenance as maint
 ok(ready.matches('  READINESS REPORT?  '),'readiness aliases recognized')
 ok(not ready.matches('Explain release readiness') and not ready.matches('"Release readiness"'),'ordinary text not intercepted')
 with patch.object(b._core,'fetch_public',side_effect=AssertionError('unexpected network')):
  r=call('ask',text='Release readiness');a=r.get('answer','')
  ok('GENESIS '+b._core.VERSION in a and r.get('origin')=='GENESIS integrated local readiness','live version and provenance')
  ok('Encrypted vault [PASS]' in a and 'Unified memory [PASS]' in a,'vault and memory integration')
  ok('Deterministic reasoning [PASS]' in a and 'Research planning [PASS]' in a,'local reasoning and query validation')
  ok('Exact reasoning expansion [PASS]: 4/4' in a,'new reasoning checks integrated into readiness')
  ok('Local free-form chat [SETUP]' in a and 'Online reasoning [OPTIONAL]' in a,'missing model and optional cloud distinguished')
  ok('Public research [NOT TESTED]' in a and 'not live' not in a,'permission not reported as connectivity')
  ok(pw not in a and 'Private note sentinel' not in a,'no credential or private note content')
  with patch.object(maint,'db_probe',return_value=('blocked','Fixture integrity problem.')):
   with patch.object(ready.memory,'objectives',side_effect=AssertionError('blocked vault read')):
    r=call('ask',text='Readiness report');ok('Encrypted vault [BLOCKED]' in r['answer'] and 'Memory and maintenance [NOT CHECKED]' in r['answer'] and r['problem'],'blocked vault stops memory checks')
  with patch.object(maint,'regressions',return_value=(6,['fixture failure'])):
   r=call('ask',text='Readiness report');ok('5/6 fixed local checks passed' in r['answer'] and 'Deterministic reasoning [ATTENTION]' in r['answer'],'reasoning failure surfaced')
 # An unflagged readiness report must also remain out of model context.
 call('record_chat',text='Release readiness',answer='Private readiness fixture',kind='tool',tool_origin='GENESIS integrated local readiness',problem='')
 ok(not call('native_context')['messages'],'readiness report excluded from automatic model context')
 call('new_chat',confirmed=True)
 for q in ('Hey, who are?','Who r u?','Who ar you?','Hallo, wer bist du?','Who developed you?','Are you Claude?'):
  r=call('ask',text=q);ok(('GENESIS '+b._core.VERSION) in r.get('answer','') and not r.get('needs_model'),q+' identity')
 for q in ('Who are you in a fictional story?','Write a story about internet access','How can I search the web?','Translate "search the internet for cats" into German'):
  ok(not i.research_intent(q) and not i.self_intent(q),'ordinary question not intercepted: '+q)
 ok(any(w in call('ask',text='Now i turned the interent on.')['answer'] for w in ('Web ist an','Web access is on')),'typo and live state')
 ok('ON' in call('native_context')['system'] and 'not proof of connectivity' in call('native_context')['system'],'live system context')
 calls=[]
 body='Quantum computation is a field using quantum systems to process information; this fixture describes research methods and limitations. '*5
 def fetch(url,policy=None,allow_short=False):
  policy(url);p=urlsplit(url);qs=parse_qs(p.query);calls.append(p.hostname)
  if p.hostname.endswith('wikipedia.org'):
   assert qs['gsrsearch']==[topic],qs
   return {'status':'retrieved','text':json.dumps({'query':{'pages':[{'title':'Quantum computing','fullurl':'https://'+p.hostname+'/wiki/Quantum_computing','extract':body}]}})}
  assert qs['query.bibliographic']==[topic],qs
  return {'status':'retrieved','text':json.dumps({'message':{'items':[{'title':['Publication'], 'DOI':'10.1234/quantum','abstract':'Experimental results are evaluated in this research article. '*10}]}})}
 with patch.object(b._core,'fetch_public',fetch):
  r=call('ask',text=question);ok(r=={'research_action':'search','research_topic':topic},'exact screenshot request extracted correctly')
  for q in ('Please search online for quantum computing','Serach the interent for quantum computing','Recherchiere im Internet über quantum computing mit Quellen','Find sources about quantum computing'):
   ok(call('ask',text=q).get('research_topic')==topic,'natural query: '+q)
  ok(not calls,'routing and preview never send a request')
  ok('error' in call('chat_research',text=question,topic=topic,password=pw),'approval required')
  ok('error' in call('chat_research',text=question,topic='different topic',password=pw,confirmed=True),'approved topic cannot be changed')
  ok('error' in call('ask',text='Search the web for password 123456789'),'private topic rejected')
  ok('error' in call('ask',text='Read https://example.com/private?token=secret'),'private link rejected')
  ok(not calls,'no network for rejected requests')
  r=call('chat_research',text=question,topic=topic,password=pw,confirmed=True)
  ok(len(calls)==3 and r.get('evidence')==2 and r['origin'].startswith('Public research'),'approved chat invokes actual adapter and both source families')
  ok('https://doi.org/10.1234/quantum' in r['answer'] and not r['saved'],'retrieved URL, no automatic learning')
  state=call('record_chat',text=question,answer=r['answer'],kind='tool',tool_origin=r['origin']);ok(state['history'][-1]['origin'].startswith('Public research'),'research saved with correct provenance')
  ok(call('native_context')['messages']==[],'external excerpts not injected into local model history')
  ok('https://doi.org/10.1234/quantum' in call('ask',text='Show sources')['answer'],'source followup reuses retrieved sources without network')
  ok(len(calls)==3,'source followup does not transmit anything')
  b.cancel_research();before=len(calls);ok('error' in call('chat_research',text=question,topic=topic,password=pw,confirmed=True) and len(calls)==before,'cancel blocks network');b.reset_research()
 with patch.object(b._core,'fetch_public',lambda *a,**k:{'status':'needs_human','reason':'DNS resolution failed.'}):
  r=call('chat_research',text=question,topic=topic,password=pw,confirmed=True);ok(r['evidence']==0 and 'DNS' in r['answer'] and r['problem'],'real failure reason not a fabricated refusal')
  state=call('record_chat',text=question,answer=r['answer'],kind='tool',tool_origin=r['origin'],problem=r['problem']);ok(state['history'][-1]['problem']==r['problem'],'purple diagnostic persisted')
  ok('DNS' in call('ask',text='Why?')['answer'],'followup explains actual failure')
 ok(call('research_online',enabled=False,password=pw,confirmed=True)['research_online'] is False,'disable web')
 with patch.object(b._core,'fetch_public',side_effect=AssertionError('unexpected network')):
  ok(any(w in call('ask',text=question)['error'] for w in ('disabled','ist aus')),'offline research blocked explicitly')
  ok(any(w in call('ask',text='Can you access the internet?')['answer'] for w in ('Web ist aus','web access is off')),'offline status accurately reported')
  ok('OFF' in call('native_context')['system'],'system prompt reflects web toggle')
  ok('error' in call('chat_research',text=question,topic=topic,password=pw,confirmed=True),'offline confirmation cannot bypass toggle')
 call('new_chat',confirmed=True)
 call('record_chat',text='Hey, who are?',answer='As an AI developed by Anthropic, I cannot access the internet.',kind='model')
 ok(any(w in call('ask',text='Now?')['answer'] for w in ('Web ist aus','web access is off')),'followup repairs misleading old model statement')
 ok(not call('native_context')['messages'],'stale identity removed from model context')
 call('remember',text='Cedar engine uses a green battery.')
 ok('Cedar engine' in call('ask',text='Search my memory for Cedar engine')['answer'],'natural memory request routes locally')
 ok(call('ask',text='What is the average of 2, 4, 6?')['answer'].startswith('Average 4'),'calculation preserved')
 ok(call('ask',text='Read this public page https://example.com/article').get('error'),'direct URL route observes web setting')
 ok(not call('ask',text='Who are you and what are your skills?').get('needs_model'),'compound identity and skills route')
 ok('Average 4' in call('ask',text='Combine: What is the average of 2, 4, 6? | What is the median of 1, 3, 9?')['answer'],'multiple deterministic steps')
 ok('Not executed' in call('ask',text='Combine: Search the internet for cats | Remember that this is a test')['answer'],'plan cannot send web queries or write notes')
 ok('error' in call('ask',text='Combine: one step'),'bounded plan length')
 ok('Saved in encrypted memory' in call('ask',text='Remember that Cedar engine has a red switch.')['answer'],'explicit chat note storage')
 ok('error' in call('ask',text='Remember that password secret123'),'reject secret-like note')
 r=call('ask',text='Review knowledge: Cedar engine');ok('Cedar engine' in r.get('answer','') and 'Originals are unchanged' in r['answer'],'knowledge review is local and preserves originals')
 call('record_chat',text='identity example',answer='I am Claude.',kind='model',runtime={'finish':'eos','millis':1000,'tokens':8,'reused':True,'first_ms':500})
 ok('app-identity' in call('status')['history'][-1]['problem'],'identity warning persisted')
 ok('I am Claude.' not in call('native_context',text='identity example')['messages'],'flagged answer excluded')
 r=call('diagnostics');ok('Warm-model replies: 1' in r.get('answer','') and 'I am Claude' not in r['answer'],'numeric-only diagnostics')
 ok('8.00 output tokens/s' in r['answer'] and 'Mean time to first text: 0.5 s' in r['answer'],'measured latency and end-to-end throughput')
 turns=[{'id':1,'question':'Cedar engine switch','answer':'anchor'}]+[{'id':j+2,'question':'unrelated '+str(j),'answer':'reply'} for j in range(15)]
 w=e.stable_context(turns,'Cedar engine details')
 ok(len(w['messages'])==16 and w['start']==9 and 'anchor' not in w['messages'] and 'anchor' in w['earlier'],'full window halves at once; relevant older exchange offered as reference')
 ok(not e.stable_context(turns,'unrelated new task')['earlier'],'unrelated history not recalled')
 grown=turns+[{'id':17,'question':'unrelated 15','answer':'reply'}]
 ok(e.stable_context(grown,'next',w['start'])['messages'][:16]==w['messages'],'append-only window keeps the cached prefix')
 ok(e.stable_context(turns[:4],'next',99)['start']==1,'start from another database resets the window')
 big=[{'id':i,'question':'q'*900,'answer':'a'*1700} for i in range(1,9)]
 small=e.stable_context(big,'next',None,6400)
 ok(sum(len(x) for x in small['messages'])<=6400 and small['messages'][-1]=='a'*1700,'byte budget respected, newest exchange kept')
 multi=[{'id':1,'question':'Cedar engine bearings','answer':'anchor A'},{'id':2,'question':'Maple gearbox torque','answer':'anchor B'},{'id':3,'question':'Cedar engine bearings','answer':'duplicate A'}]+[{'id':i+4,'question':f'Other message {i}','answer':f'recent {i}'} for i in range(10)]
 selected=e.stable_context(multi,'Compare Cedar engine bearings and Maple gearbox torque')
 ok('duplicate A' in selected['earlier'] and 'anchor B' in selected['earlier'] and 'anchor A' not in selected['earlier'],'two distinct topic anchors without duplicate crowding')
 ok(selected['messages'][-1]=='recent 9' and selected['messages'][-3]=='recent 8','latest exchanges retained in order')

 call('research_online',enabled=True,password=pw,confirmed=True)
 deepq='Deep research: quantum computing';learnq='Learn about quantum computing'
 def deepfetch(url,policy=None,allow_short=False):
  if 'www.ebi.ac.uk' not in url:return fetch(url,policy,allow_short)
  policy(url);p=urlsplit(url);qs=parse_qs(p.query);calls.append(p.hostname)
  assert qs['query']==[topic],qs
  return {'status':'retrieved','text':json.dumps({'resultList':{'result':[{'id':'123456','source':'MED','title':'Quantum review','abstractText':'A quantum computing study uses controlled physical experiments. Its methods and limitations require further verification. '*4},{'id':'evil/path','source':'MED','title':'Invalid','abstractText':body}]}})}
 with patch.object(b._core,'fetch_public',deepfetch):
  before=len(calls);r=call('ask',text=deepq);ok(r.get('research_action')=='deep' and r.get('research_topic')==topic,'explicit deep research routing')
  ok('error' in call('chat_research',text=deepq,topic=topic,mode='learn',password=pw,confirmed=True) and len(calls)==before,'deep research approval is mode-bound')
  r=call('chat_research',text=deepq,topic=topic,mode='deep',password=pw,confirmed=True)
  ok(r.get('evidence')==3 and 'https://europepmc.org/article/MED/123456' in r['answer'] and 'evil/path' not in r['answer'],'extended evidence and safe publication IDs')
  ok('3 provider families' in r['answer'] and 'Selected source sentences' in r['answer'] and not r['saved'],'extractive evidence synthesis, no auto save')
  ok(call('ask',text=learnq).get('research_action')=='learn','explicit learn route')
  r=call('chat_research',text=learnq,topic=topic,mode='learn',password=pw,confirmed=True)
  ok(r.get('saved') and 'Saved unverified source evidence in encrypted note #' in r['answer'],'owner-approved public learning preserves evidence')
  ok('Quantum' in call('ask',text='Review knowledge: quantum computing')['answer'],'learned evidence retrievable locally')
  # Expanded dossier and workspace tests share the same existing cloud gate.
 def dossier_fetch(url,policy=None,allow_short=False):
  if 'export.arxiv.org' not in url:return deepfetch(url,policy,allow_short)
  policy(url);p=urlsplit(url);qs=parse_qs(p.query);calls.append(p.hostname)
  assert qs['search_query']==['all:"quantum computing"'] and qs['max_results']==['4']
  return {'status':'retrieved','text':'<feed xmlns="http://www.w3.org/2005/Atom"><entry><id>http://arxiv.org/abs/2401.12345v1</id><title>Preprint on quantum computing</title><published>2024-01-02T00:00:00Z</published><summary>A quantum computing preprint reports 20% improvement for this specific synthetic example. Additional analysis and replication are needed.</summary></entry><entry><id>https://evil.example/abs/2401.12345</id><title>Invalid</title><summary>Bad link</summary></entry></feed>'}
 dossierq='Research dossier: quantum computing'
 with patch.object(b._core,'fetch_public',dossier_fetch):
  before=len(calls)
  ok('not executed' in call('ask',text='Research plan: quantum computing')['answer'] and len(calls)==before,'offline planning no network')
  ok(call('ask',text=dossierq).get('research_action')=='dossier' and len(calls)==before,'dossier route preview only')
  ok('error' in call('chat_research',text=dossierq,topic=topic,mode='deep',confirmed=True,password=pw) and len(calls)==before,'dossier mode binding')
  ok('error' in call('chat_research',text=dossierq,topic='changed topic',mode='dossier',confirmed=True,password=pw) and len(calls)==before,'dossier topic binding')
  r=call('chat_research',text=dossierq,topic=topic,mode='dossier',confirmed=True,password=pw)
  ok(r.get('evidence')==4 and 'https://arxiv.org/abs/2401.12345v1' in r['answer'] and 'evil.example' not in r['answer'],'four provider dossier and validated preprint links')
  ok('review status unverified' in r['answer'] and 'not a truth or credibility score' in r['answer'] and '2024' in r['answer'],'source type and dates not truth score')
  before=len(calls);cached=call('ask',text='Review dossier: quantum computing');ok('Cached session evidence' in cached['answer'] and len(calls)==before,'local cache reuse no network')
  nr._ARXIV_LAST=None
  r=call('chat_research',text='Learn dossier: quantum computing',topic=topic,mode='dossier_learn',confirmed=True,password=pw)
  ok(r.get('saved') and 'Saved encrypted evidence' in r['answer'],'owner-approved dossier learning')
  nr._ARXIV_LAST=None
  r=call('chat_research',text='Learn dossier: quantum computing',topic=topic,mode='dossier_learn',confirmed=True,password=pw)
  with b._core.db() as conn:note_count=sum('Research dossier evidence' in row[0] for row in conn.execute('SELECT body FROM notes'))
  ok(note_count==1 and r.get('saved'),'stable evidence exact-note deduplication')
 with patch.object(nr,'_ARXIV_LAST',None):
  def xml_attack(url,policy=None):
   policy(url);return {'status':'retrieved','text':'<!DOCTYPE feed [<!ENTITY x "boom">]><feed>&x;</feed>'}
  ok(nr.arxiv(b._core,topic,xml_attack)[0]==[],'XML DTD and entities rejected')
  ok('rate-limit' in nr.arxiv(b._core,topic,xml_attack)[1],'provider rate guard')
 def same_host_changed(url,policy=None):
  policy(url.replace('quantum+computing','another+topic'));raise AssertionError('redirect not blocked')
 with patch.object(b._core,'fetch_public',same_host_changed):
  ok('Unexpected public API redirect' in call('research',text=topic,confirmed=True,password=pw)['error'],'same-host query-changing redirect blocked')
 ok(lab.crossref_year({'issued':{'date-parts':[[2020,3]]}})==2020 and lab.crossref_year({'published':{'date-parts':[[]]}}) is None,'publication year validation')
 with patch.object(lab.time,'monotonic',return_value=10**12):ok(lab.cache_get(topic) is None,'dossier cache expires')
 lab.cache_put(topic,{'topic':topic,'rows':[],'failures':[]});call('suspend');ok(lab.cache_get(topic) is None,'suspend clears research cache')
 ok(call('unlock',password=pw)['unlocked'],'reopen after cache purge')
 for mode,value,needle in [('document summary','A document describes a motor. A motor runs quietly.','Selected original excerpts'),('text statistics','One two three','Words: 3'),('keyword analysis','engine engine switch','engine (2)'),('csv analysis','x,y\n1,2\n3,4','mean 2'),('json analysis','{"key":[1,2]}','depth 2')]:
  ok(needle in call('document_analysis',mode=mode,text=value).get('answer',''),'local '+mode)
 for mode,value in [('csv analysis','x,y\n1'),('json analysis','{"x":1,"x":2}'),('json analysis','[NaN]'),('json analysis','[1e999]'),('json analysis','['*65+'0'+']'*65),('document summary','x\x00y'),('document summary','é'*140000)]:
  ok('error' in call('document_analysis',mode=mode,text=value),'malformed/oversized document blocked '+mode)
 ok('no actions executed' in call('ask',text='Workflow preview: 2+2 | 4+4')['answer'],'workflow preview no execution')
 r=call('ask',text='Local workflow: What is the average of 2, 4, 6? | Remember that unsafe step | Search online for cats')
 ok('1 completed / 2 unavailable' in r['answer'] and 'Average 4' in r['answer'],'workflow only executes supported local tools')
 plan='What is the average of 2, 4, 6? | What is the median of 1, 3, 9?'
 ok('workflow #1 saved' in call('ask',text='Save workflow: '+plan)['answer'],'encrypted plan saved')
 ok('Identical workflow' in call('ask',text='Save workflow: '+plan)['answer'],'duplicate plan preserves progress')
 ok('0/2' in call('ask',text='List workflows')['answer'],'list saved plan')
 import sqlite3
 with sqlite3.connect(b._core.DB) as conn:raw=conn.execute('SELECT body FROM native_workspaces440').fetchone()[0]
 ok(raw.startswith(b._core.ENC_MAGIC) and b'average' not in raw,'workflow encrypted at rest')
 # Simulate interruption between steps and prove exact checkpoint resume.
 seen=[]
 def step(s):seen.append(s);return {'answer':'test result'}
 def cancelled():return len(seen)>=2
 # First step is committed; second computation is not, then resume only the unfinished step.
 try:lab.run_workflow(b._core,1,step,cancelled)
 except ValueError:pass
 ok('1/2' in call('ask',text='View workflow: 1')['answer'],'interrupted workflow checkpoint')
 r=call('ask',text='Run saved workflow: 1');ok('2/2' in r['answer'] and 'Median 3' in r['answer'],'resume from exact checkpoint')
 ok('2/2' in call('ask',text='Run saved workflow: 1')['answer'],'completed workflow idempotent')
 ok('error' in call('ask',text='Delete workflow: 1'),'explicit deletion confirmation')
 ok('Deleted workflow #1' in call('ask',text='Delete workflow: 1 confirm')['answer'],'delete only selected workspace')
 ok('not found' in call('ask',text='View workflow: 1')['error'],'deleted plan unavailable')
 call('lock');ok('error' in call('document_analysis',mode='text statistics',text='test'),'locked document access blocked')
 ok('error' in call('ask',text='List workflows'),'locked workflow access blocked')
 call('lock');ok('error' in call('chat_research',text=question,topic=topic,password=pw,confirmed=True),'locked execution denied')
print(n,'integration checks passed')

# Independent process: maintenance and growth suites need their own fresh vault/bridge.
# This file is already a required host check in the signed Android build workflow.
import subprocess
for extra in ('growth1300_test.py','maintenance1400_test.py','memory1500_test.py','learning2200_test.py'):
    subprocess.run([sys.executable,str(pathlib.Path(__file__).with_name(extra))],check=True,timeout=60)

# Static Android wiring checks supplement (not replace) emulator and provider tests.
java=(pathlib.Path(__file__).resolve().parents[1]/'app/src/main/java/org/genesis/preview/MainActivity.java').read_text()
voice=(pathlib.Path(__file__).resolve().parents[1]/'app/src/main/java/org/genesis/preview/VoiceController.java').read_text()
media=(pathlib.Path(__file__).resolve().parents[1]/'app/src/main/java/org/genesis/preview/NativeMedia.java').read_text()
checks=[
 # Update 78: the window says in plain words what happens with the owner's words, and nothing listens before "Start".
 ('explicit conversation consent', 'setTitle(handsFree?Lang.t("Talk hands-free","Freihändig reden"):Lang.t("Talk with me","Mit mir reden")).setMessage(words)' in java and 'You read them, then you tap Send.' in java and 'After 3 seconds I send them, then I answer aloud' in java and java.count('I keep no recording.')>=3 and java.count('beginTalk(')==3 and '{closeDialogs();showTab(CHAT);beginTalk(handsFree);}' in java),
 ('explicit hands-free approval and gated transcript', 'voiceTurns.start(handsFree)' in java and 'voiceTurns.armAutomatic(result)' in java and 'if(!voiceTurns.pending(token))return;' in java and 'sendChat(true);' in java),
 ('hands-free draft and privacy gates', '!question.getText().toString().equals(result)' in java and 'voiceTurns.cancelAutomatic()' in java and 'voiceAutomatic?call("voice_ask"' in java and 'meaning=personal&&!voiceAutomatic&&' in java and 'personal=!localOnly&&!made&&' in java and 'if(!localOnly&&!voiceAutomatic&&!"local".equals(cloudMode))' in java),
 ('local-only routing', 'if(LocalMemoryRoute.localOnly(text))' in java and 'ask(text,requestGeneration,false,"en",true)' in java and 'localOnly?call("local_only_ask"' in java and '!localOnly&&!voiceAutomatic&&!"local".equals(cloudMode)' in java),
 ('foreground only', 'resumed&&active&&unlocked&&!closed&&!busy&&!deviceLocked()' in java and 'stopSpeech();super.onPause();' in java),
 # Update 30: on-device first; the phone's regular speech service only after the owner allowed it.
 ('on-device recognizer first, system service only with consent', 'createOnDeviceSpeechRecognizer(activity)' in voice and voice.count('SpeechRecognizer.createSpeechRecognizer(')==1 and voice.count('startSystem(token,lang)')==4 and voice.count('if(systemAllowed){startSystem(token,lang);return;}')==2 and 'if(!system&&fallback&&!heard&&VoicePolicy.languageError(code)' in voice and 'getBoolean("microphone-system-approved",false)' in java and 'voice.listen(l,systemMicAllowed())' in java),
 ('stop invalidates conversation', 'void stopSpeech(){voiceTurns.stop();stopVoiceTransport();}' in java),
 ('delayed listening guarded', 'voiceTurns.epoch()==turn&&voiceTurns.listening()' in java),
 ('local image processing', 'MediaFiles.imageStats(pixels,d[0],d[1],cancelled)' in media),
 ('language-specific reference approval', 'putString("neural-approved-"+lang,tested)' in java),
 ('no unapproved reference fallback', '(!neuralMode()||referenceReady(lang))&&voiceTurns.beginSpeaking()' in java),
]
for label,passed in checks:
    assert passed,label
    print('PASS voice wiring:',label)

# 27.0.0: real host-side creative generation and ownership policy, plus Android wiring.
subprocess.run([sys.executable,str(pathlib.Path(__file__).with_name('creator2700_test.py'))],check=True,timeout=90)
