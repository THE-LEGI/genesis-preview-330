"""Offline fixtures for encrypted staged research and owner confirmation."""
import json,pathlib,sqlite3,sys,tempfile,urllib.parse as url
from unittest.mock import patch
root=pathlib.Path(__file__).resolve().parents[1];sys.path.insert(0,str(root/'app/src/main/python'))
import native_bridge as b,native_research as nr
n=0
def ok(x,label):
 global n
 assert x,label;n+=1;print('PASS',label,flush=True)
def call(op,**d):return json.loads(b.dispatch(op,json.dumps(d)))
def ask(t):return call('ask',text=t)
with tempfile.TemporaryDirectory() as d:
 b.configure(d);pw='Investigation-Owner-123456';topic='Cedar battery technology';core=b._core
 ok('error' in ask('Investigate: '+topic),'locked blocked')
 ok(call('create',password=pw,confirm=pw)['unlocked'],'owner created')
 calls=[]
 body='Cedar battery technology was studied in an experimental prototype. The reported measurements examine cycling and degradation. '
 def mock(link,policy=None,**kw):
  policy(link);p=url.urlsplit(link);q=url.parse_qs(p.query);calls.append((p.hostname,q))
  if p.hostname.endswith('wikipedia.org'):
   return dict(status='retrieved',text=json.dumps({'query':{'pages':[{'title':'Cedar battery','fullurl':'https://'+p.hostname+'/wiki/Cedar_battery','extract':body*4}]}}))
  if p.hostname=='api.crossref.org':
   return dict(status='retrieved',text=json.dumps({'message':{'items':[{'DOI':'10.1234/cedar','title':['Cedar battery study'],'abstract':body+'Another experiment considered electrode performance.'},{'DOI':'10.1234/meta','title':['Cedar battery metadata']}]}}))
  return dict(status='needs_human',reason='HTTP 429',http_status=429)
 def run(**overrides):
  args=dict(text='Investigate: '+topic,topic=topic,mode='investigation',confirmed=True,password=pw);args.update(overrides);return call('chat_research',**args)
 with patch.object(core,'fetch_public',mock):
  ok('no internet request' in ask('Investigation plan: '+topic)['answer'],'offline preview')
  route=ask('Investigate: '+topic);ok(route['research_queries']==[topic,topic+' evidence',topic+' limitations'],'exact queries')
  ok(not calls,'preview no network')
  ok('error' in run(confirmed=False),'approval required')
  ok('error' in run(topic='changed topic'),'changed topic rejected')
  ok('error' in run(mode='search'),'changed mode rejected')
  ok('error' in ask('Investigate: password data'),'credential topic rejected')
  ok('error' in ask('Investigate: ghp_abcdefghijklmnop'),'credential pattern rejected')
  ok('None' in ask('List investigations')['answer'],'empty local list')
  ok('error' in ask('Investigate: '+('a'*146)),'length bound')
  ok(not calls,'invalid requests no network')
  original=nr.search
  def interrupted(core,query,**kw):
   if query.endswith(' evidence'):raise ValueError('Research stopped.')
   return original(core,query,**kw)
  with patch.object(nr,'search',interrupted):ok('error' in run(),'interrupt between stages')
  ok(len(calls)==4,'only first stage accessed')
  with sqlite3.connect(core.DB) as c:
   raw=c.execute('SELECT body FROM native_investigations1700').fetchone()[0]
   ok(raw.startswith(core.ENC_MAGIC) and b'Cedar' not in raw,'checkpoint encrypted')
  ok('1/3' in ask('Review investigation: '+topic)['answer'],'partial checkpoint review')
  ok('1/3' in ask('List investigations')['answer'],'partial progress listed')
  call('suspend');ok('error' in ask('List investigations'),'locked list blocked')
  ok(call('unlock',password=pw)['unlocked'],'reopen after interrupt')
  ok('1/3' in ask('Review investigation: '+topic)['answer'],'encrypted checkpoint survives reopen')
  ok('3/3' in run()['answer'],'resume completes')
  ok(len(calls)==10,'only two pending stages retrieved')
  ok(all(next(iter(q.get('gsrsearch',q.get('query.bibliographic',q.get('query',[]))))) in route['research_queries'] for _,q in calls),'approved queries only')
  cached=run();ok('3/3' in cached['answer'] and 'no new retrieval' in cached['answer'] and len(calls)==10,'completed investigation not repeated')
  review=ask('Review investigation: '+topic)['answer'];ok('Unique records: 3' in review and 'not independent corroboration' in review,'dedup and uncertainty')
  ok('Metadata only' in review and '429' in review,'metadata and failure visible')
  with sqlite3.connect(core.DB) as c:ok(c.execute('SELECT count(*) FROM notes').fetchone()[0]==0,'no automatic note save')
  ok(ask('Save investigation: '+topic)['saved'],'explicit memory save')
  ok(core.note_detail(1)['origin']['kind']=='research','unverified research provenance')
  call('record_chat',text='Review investigation: '+topic,answer='PRIVATE checkpoint fixture',kind='tool',tool_origin='GENESIS local investigation review')
  ok('PRIVATE checkpoint fixture' not in json.dumps(call('native_context',text=topic)),'local report excluded from model context')
  ok(ask('Save investigation: '+topic)['saved'],'repeat save')
  with sqlite3.connect(core.DB) as c:ok(c.execute('SELECT count(*) FROM notes').fetchone()[0]==1,'saved note deduplicates')
  ok('error' in ask('Delete investigation: '+topic),'delete requires confirmation')
  ok('deleted' in ask('Delete investigation: '+topic+' confirm')['answer'],'delete checkpoint')
  ok('error' in ask('Review investigation: '+topic),'checkpoint absent')
  with sqlite3.connect(core.DB) as c:ok(c.execute('SELECT count(*) FROM notes').fetchone()[0]==1,'original saved note remains')
  ok(call('research_online',enabled=False,password=pw,confirmed=True)['research_online']==False,'web disabled')
  ok('error' in run(),'offline retrieval denied')
  ok(len(calls)==10,'review and offline no network')
print(n,'new investigation checks passed')
