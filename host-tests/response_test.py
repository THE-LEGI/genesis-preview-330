"""Native response routing and encrypted partial-answer regression checks."""
import sys,pathlib,tempfile,json,sqlite3
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/'app/src/main/python'))
import native_bridge as b
n=0
def call(op,**d):return json.loads(b.dispatch(op,json.dumps(d)))
def ok(value,label):
 global n
 assert value,label;n+=1;print('PASS',label,flush=True)
with tempfile.TemporaryDirectory() as d:
 b.configure(d);pw='Response-Owner-123456'
 ok('error' in call('ask',text='Who are you?'),'locked identity denied')
 ok(call('create',password=pw,confirm=pw)['unlocked'],'fresh owner')
 for question in ('Who are you?',' WHO ARE YOU?! ','What is your name?','Wer bist du?','Introduce yourself'):
  r=call('ask',text=question);ok('GENESIS' in r.get('answer','') and not r.get('needs_model'),question+' built-in')
 ok(any(w in call('ask',text='What can you do?')['answer'] for w in ('dafür fehlt mir noch eines: Einstellungen → Plugins → Sprachmodell','I still need one for that: Settings → Plugins → Language model')),'honest missing model capability')
 ok(call('ask',text='What is your version?')['answer'].startswith(('GENESIS '+b._core.VERSION)),'version identity')
 ok(call('ask',text='Hello!')['answer']=='Hello! How can I help?','greeting route')
 ok(call('ask',text='What is the average of 2, 4, 6?')['answer'].startswith('Average 4'),'existing arithmetic tool')
 ok(call('ask',text='Who are you in a fictional story about robots?').get('needs_model'),'compound prompt not intercepted')
 ok(call('ask',text='Continue answer').get('continuation') is None,'no fabricated continuation')
 for finish in ('length','timeout','decode','output','eos'):
  r=call('record_chat',text='Original topic',answer='Partial sample text',kind='model',model='test',runtime={'tokens':512,'millis':400000,'reused':True,'first_ms':1500,'finish':finish})
  t=r['history'][-1];ok(t['incomplete']==(finish!='eos') and t['finish']==finish,'saved finish '+finish)
  ok('512 tokens / 400.0s' in t['origin'] and 'first text 1.5s' in t['origin'],'saved real metrics '+finish)
 ok(call('native_context')['messages']==['Original topic','Partial sample text'],'ordinary context excludes incomplete turns')
 ok('error' in call('record_chat',text='x',answer='y',kind='model',runtime={'finish':'invented'}),'invalid finish rejected')
 r=call('record_chat',text='Explain photosynthesis',answer='Plants absorb light.',kind='model',runtime={'finish':'timeout'})
 a=call('ask',text='Continue answer');ok(a['continuation'] and 'Explain photosynthesis' in a['model_prompt'] and 'Plants absorb light.' in a['model_prompt'],'continuation from latest partial')
 call('record_chat',text='Continue answer',answer='They produce sugars.',kind='model',runtime={'finish':'length'})
 a=call('ask',text='Continue answer');ok('Explain photosynthesis' in a['model_prompt'] and 'They produce sugars.' in a['model_prompt'],'successive continuation retains topic')
 with sqlite3.connect(b._core.DB) as c:
  row=c.execute('SELECT answer FROM history ORDER BY id DESC LIMIT 1').fetchone();m=c.execute('SELECT body FROM turn_provenance210 ORDER BY turn_id DESC LIMIT 1').fetchone();ok(all(x[0].startswith(b._core.ENC_MAGIC) for x in (row,m)),'partial answer and reason encrypted')
 ok(not call('lock')['unlocked'] and 'error' in call('ask',text='Continue answer'),'locked continuation denied')
 ok(call('unlock',password=pw)['history'][-1]['incomplete'],'partial reason survives unlock')
 ok(call('new_chat',confirmed=True)['history']==[] and not call('ask',text='Continue answer').get('continuation'),'new chat cannot continue old answer')
print(n,'response checks passed')
