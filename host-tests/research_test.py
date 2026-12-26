import sys, pathlib, json, tempfile, sqlite3, time, urllib.parse as u
from unittest.mock import patch
p=pathlib.Path(__file__).resolve().parents[1];sys.path.insert(0,str(p/'app/src/main/python'))
import native_bridge as b, native_research as nr
n=0
def ok(x,label):
 global n
 assert x,label;n+=1;print('PASS',label,flush=True)
def call(op,**d):return json.loads(b.dispatch(op,json.dumps(d)))
with tempfile.TemporaryDirectory() as d:
 b.configure(d);b.set_language('en');pw='Research-Owner-123456';topic='Cedar battery technology';core=b._core
 ok('error' in call('research',text=topic,confirmed=True,password=pw),'locked research blocked')
 ok(call('create',password=pw,confirm=pw)['unlocked'],'owner setup')
 ok('error' in call('research',text=topic,password=pw),'explicit consent required')
 ok('error' in call('research',text=topic,confirmed=True,password='incorrect-password'),'owner reauthentication required')
 time.sleep(2.1)
 ok('error' in call('research_online',enabled=False,password=pw),'network setting requires confirmation')
 r=call('research_online',enabled=False,password=pw,confirmed=True);print(r);ok(not r['research_online'],'internet off')
 with patch.object(core,'fetch_public',side_effect=AssertionError('unexpected network')):
  ok('error' in call('research',text=topic,confirmed=True,password=pw),'offline blocks request before network')
 ok(call('research_online',enabled=True,password=pw,confirmed=True)['research_online'],'owner can re-enable')
 calls=[]
 body=' '.join('Cedar battery design has a tested physical prototype and the experiment measures charge discharge cycling and degradation.'.split()*8)
 def mock(url,policy=None,allow_short=False):
  policy(url);p=u.urlsplit(url);qs=u.parse_qs(p.query);calls.append((p.hostname,qs))
  if p.hostname.endswith('wikipedia.org'):
   assert qs['gsrsearch']==[topic]
   return dict(status='retrieved',text=json.dumps({'query':{'pages':[{'title':'Cedar battery overview','fullurl':'https://'+p.hostname+'/wiki/Cedar_battery','extract':body},{'title':'Invalid','fullurl':'https://private.example/a','extract':body}]}}))
  assert qs['query.bibliographic']==[topic]
  return dict(status='retrieved',text=json.dumps({'message':{'items':[{'DOI':'10.1234/cedar-test','title':['Test study'],'abstract':'A distinct abstract reports laboratory testing and measurement of battery cycle life. '+('Additional study evidence. '*5)},{'DOI':'10.1234/meta','title':['Metadata record']},{'DOI':'bad','title':['Invalid DOI']}]}}))
 with patch.object(core,'fetch_public',mock):
  for q in ['password example','https://example.com','person@example.com','123456789','x']:
   ok('error' in call('research',text=q,confirmed=True,password=pw),'private or invalid topic rejected '+q)
  ok(len(calls)==0,'no invalid requests transmitted')
  r=call('research',text=topic,confirmed=True,password=pw);ok(r.get('sources')==3 and r.get('evidence')==2,'source validation and near-copy deduplication');ok(not r['saved'],'research does not save automatically');ok('Metadata only' in r['answer'] and 'not verified conclusions' in r['origin'],'metadata and evidence distinctly labeled');ok(len(calls)==3,'three fixed API requests')
  r=call('learn',text=topic,confirmed=True,password=pw);ok(r.get('saved') is True,'explicit learning saves source evidence');r=call('search',text='Cedar battery technology');print(r['answer']);ok('Cedar battery technology' in r['answer'],'saved evidence accessible through memory search')
  with sqlite3.connect(core.DB) as c:
   rows=c.execute('SELECT body FROM notes').fetchall();ok(len(rows)==1 and rows[0][0].startswith(core.ENC_MAGIC) and b'Cedar' not in rows[0][0],'encrypted evidence at rest')
  call('learn',text=topic,confirmed=True,password=pw)
  with sqlite3.connect(core.DB) as c:ok(c.execute('SELECT count(*) FROM notes').fetchone()[0]==1,'repeat learning deduplicated')
  b.cancel_research();before=len(calls);ok('error' in call('research',text=topic,confirmed=True,password=pw) and len(calls)==before,'cancel blocks next request');b.reset_research()
 def failures(url,policy=None,allow_short=False):
  policy(url);return {'status':'needs_human','reason':'DNS resolution failed.'}
 with patch.object(core,'fetch_public',failures):
  r=call('learn',text=topic,confirmed=True,password=pw);ok(r['sources']==0 and not r['saved'] and 'DNS' in r['answer'],'failed source never becomes knowledge')
 def redirect(url,policy=None,allow_short=False):
  policy('https://unrelated.example/');raise AssertionError('redirect not blocked')
 with patch.object(core,'fetch_public',redirect):ok('Unexpected public API redirect' in call('research',text=topic,confirmed=True,password=pw)['error'],'cross-origin redirect denied')
 def direct_fetch(url,policy=None,allow_short=False):
  policy(url)
  if url.endswith('/robots.txt'):return {'status':'retrieved','text':'User-agent: *\nDisallow: /restricted','final_url':url,'http_status':200}
  return {'status':'retrieved','text':body,'title':'Public source','final_url':url,'http_status':200}
 with patch.object(core,'fetch_public',direct_fetch):
  r=call('read_public',text='https://example.com/article',confirmed=True,password=pw);ok(r['sources']==1 and not r['saved'],'direct public page with robots check')
  ok('error' in call('read_public',text='https://example.com/private?token=abc',confirmed=True,password=pw),'query secret links denied')
  def blocked(url,policy=None,allow_short=False):
   try:return direct_fetch(url,policy,allow_short)
   except ValueError as e:return {'status':'blocked','reason':str(e),'url':url,'final_url':url}
  with patch.object(core,'fetch_public',blocked):
   r=call('read_public',text='https://example.com/restricted',confirmed=True,password=pw);ok(r['sources']==1,'a page the owner typed and confirmed is read like a browser would, without asking robots.txt')
   r=core.web_fetch120('https://example.com/restricted');ok(r.get('status')=='blocked' and 'robots' in r.get('reason','').lower(),'robots.txt still applies to everything she looks up on her own');ok(bool(core.web_inbox120()),'access notice persisted')
 call('lock');ok('error' in call('learn',text=topic,password=pw,confirmed=True),'locked learning blocked')
print(n,'new checks passed')

# Keep staged investigation and pure-Java local routing in the existing required research gate.
import subprocess
subprocess.run([sys.executable,str(p/'host-tests/investigation1700_test.py')],check=True,timeout=90)
with tempfile.TemporaryDirectory() as classes:
 subprocess.run(['javac','-d',classes,str(p/'app/src/main/java/org/genesis/preview/LocalMemoryRoute.java'),str(p/'host-tests/LocalMemoryRouteTest.java')],check=True,timeout=30)
 subprocess.run(['java','-cp',classes,'org.genesis.preview.LocalMemoryRouteTest'],check=True,timeout=10)
