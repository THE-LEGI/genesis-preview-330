import sys,pathlib,json,tempfile,sqlite3,subprocess
p=pathlib.Path(__file__).resolve().parents[1];sys.path.insert(0,str(p/'app/src/main/python'))
import native_bridge as b
n=0
def ok(x,label):
 global n
 assert x,label;n+=1;print('PASS',label,flush=True)
def call(op,**d):return json.loads(b.dispatch(op,json.dumps(d)))
with tempfile.TemporaryDirectory() as d:
 root=pathlib.Path(d);s=b.configure(root/'native');pw='Interface-Owner-123456'
 ok(s['history']==[] and s['unread']==0,'locked status no private details')
 for cmd in ('record_chat','new_chat','inbox','resolve_notice'):ok('error' in call(cmd),'locked '+cmd)
 ok(call('create',password=pw,confirm=pw)['unlocked'],'fresh owner')
 ok(call('ask',text='Model status')['answer']=='Local model: not installed.','local model state without model call')
 q='What is the average of 2, 4, 6?';a=call('ask',text=q)
 ok(a['answer'].startswith('Average 4'),'natural-language tool')
 r=call('record_chat',text=q,answer=a['answer'],kind='tool',tool_origin=a['origin']);ok(len(r['history'])==1 and r['history'][0]['answer'].startswith('Average 4'),'record actual tool answer')
 ok('Local tool' in r['history'][0]['origin'],'tool provenance')
 ok('Local tool' in call('ask',text='Which model answered that?')['answer'],'prior response model question')
 r=call('record_chat',text='Synthetic model example',answer='Test fixture only.',kind='model',model='Qwen test metadata');ok(len(r['history'])==2 and 'model file metadata' in r['history'][-1]['origin'],'model file identity clearly labelled')
 with sqlite3.connect(b._core.DB) as c:
  rows=c.execute('SELECT prompt,answer FROM history').fetchall();meta=c.execute('SELECT body FROM turn_provenance210').fetchall()
  ok(all(isinstance(x,bytes) and x.startswith(b._core.ENC_MAGIC) for row in rows for x in row) and all(x[0].startswith(b._core.ENC_MAGIC) for x in meta),'history and provenance encrypted on disk')
 for i in range(26):assert 'error' not in call('record_chat',text='Fixture turn '+str(i),answer='Fixture response '+str(i),kind='tool')
 r=call('status');ok(len(r['history'])==24 and r['history'][0]['question']=='Fixture turn 2' and r['history'][-1]['question']=='Fixture turn 25','bounded ascending visible history')
 ok('error' in call('record_chat',text='x'*2001,answer='valid',kind='tool'),'oversized question rejected')
 ok('error' in call('record_chat',text='valid',answer='x'*16001,kind='model'),'oversized answer rejected')
 ok('error' in call('record_chat',text='valid',answer='valid',kind='unknown'),'invalid origin rejected')
 ok('error' in call('new_chat',confirmed=False),'new chat confirmation')
 ok(call('new_chat',confirmed=True)['history']==[],'new chat boundary')
 ok('Synthetic model example' in call('history',text='Synthetic model example')['answer'],'old chat remains searchable')
 r=call('record_chat',text='Current chat after boundary',answer='Saved',kind='tool');ok(len(r['history'])==1,'new conversation independent display')
 r=call('record_chat',text='Long answer',answer='a'*6100,kind='tool');ok(r['history'][-1]['excerpt'] and len(r['history'][-1]['answer'])==6000,'explicit bounded excerpts')
 b._core.web_notice120('https://example.org/research',{'http_status':401,'reason':'sign-in','status':'blocked'});r=call('status');ok(r['unread']==1,'real notice creation increments counter')
 notice=call('inbox')['items'][0];ok(notice['url']=='https://example.org/research' and bool(notice['message']) and not notice['resolved'],'notice explanation and public link')
 b.set_language('en');says=call('inbox')['items'][0]['message'];b.set_language('de');sagt=call('inbox')['items'][0]['message'];b.set_language('en');ok(says.startswith('The page needs a sign-in.') and sagt.startswith('Die Seite braucht eine Anmeldung.'),'the reason comes in the language of the app')
 ok(all(len(x)==2 and all(y.endswith('.') and y==y.strip() for y in x) and x[0]!=x[1] for x in b._core.REFUSALS.values()) and {b._core.refusal_why(x) for x in ({'reason':'robots.txt'},{'http_status':401},{'http_status':402},{'http_status':429},{'http_status':451},{'http_status':410},{'error_kind':'dns'},{'error_kind':'tls'},{'error_kind':'timeout'},{'error_kind':'network'},{'reason':'human check'},{'http_status':500})}==set(b._core.REFUSALS) and b._core.refusal_words({'kind':'access','http_status':403}).endswith('(HTTP 403)'),'every reason has words in both languages, old entries too')
 ok('error' in call('resolve_notice',id=notice['id'],confirmed=False),'dismissal confirmation')
 ok('error' in call('resolve_notice',id='absent',confirmed=True),'unknown notice rejected')
 ok(call('resolve_notice',id=notice['id'],confirmed=True)['unread']==0,'mark notice resolved')
 b._core.web_notice120('https://example.org/two',{'http_status':403,'reason':'','status':'blocked'});b._core.web_notice120('https://example.org/three',{'http_status':404,'reason':'','status':'failed'});ok(call('status')['unread']==2 and call('resolve_notice',id='all',confirmed=True)['unread']==0,'all of them at once')
 ok(call('inbox')['items'][0]['resolved'],'resolved notice remains in history')
 ok('error' in call('resolve_notice',id=notice['id'],confirmed='yes'),'boolean consent required')
 s=call('lock');ok(not s['unlocked'] and not s['history'] and s['unread']==0,'lock removes private status')
 ok('error' in call('inbox'),'locked inbox denied')
 ok(len(call('unlock',password=pw)['history'])==2,'chat persists after lock/unlock')
 blob,report=b._core.migration_backup260('Migration-Secret-123456');backup=root/'backup.gvault';backup.write_bytes(blob)
 test='''import native_bridge as b,json,sys
b.configure(sys.argv[1])
def c(op,**d):return json.loads(b.dispatch(op,json.dumps(d)))
assert c('restore',path=sys.argv[2],password='Migration-Secret-123456')['has_data']
r=c('unlock',password='Interface-Owner-123456');assert len(r['history'])==2 and r['history'][0]['question']=='Current chat after boundary',r
assert c('inbox')['items'][0]['resolved']
assert 'Synthetic model example' in c('history',text='Synthetic model example')['answer']
print('restored native conversation and notice')'''
 import os
 child=subprocess.run([sys.executable,'-c',test,str(root/'restored'),str(backup)],env={**os.environ,'PYTHONPATH':str(p/'app/src/main/python')},capture_output=True,text=True,timeout=30)
 ok(child.returncode==0,'encrypted migration retains native records '+child.stdout+child.stderr)
 print(n,'new interface bridge checks passed')
