"""Update 33: stopped answers are kept, internet-ability questions are answered by GENESIS itself,
everyday research wording is recognised, and the interface has one way to each setting. Offline only."""
import json,pathlib,sys,tempfile
root=pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0,str(root/'app/src/main/python'))
import native_bridge as b,native_intents as i
n=0
def ok(value,label):
 global n
 assert value,label
 n+=1;print('PASS '+label,flush=True)
def call(cmd,**data):return json.loads(b.dispatch(cmd,json.dumps(data)))
for q in ('Where are you able to research on the internet?','Can you browse the internet?','How can you search the web?','Are you able to go online?','Wo kannst du im Internet recherchieren?','Kannst du im Netz surfen?'):
 ok(i.self_intent(q)=='web','internet ability question: '+q)
for q in ('What can you tell me about web development?','How do I build a website?','What is the internet?','Can you write a poem about the web','How can I search the web?','can you read my notes','wie funktioniert das internet','Explain how web browsers work'):
 ok(i.self_intent(q) is None and i.research_intent(q) is None,'ordinary question stays with the model: '+q)
ok(i.research_intent('search for red pandas')==('search','red pandas'),'everyday search wording')
ok(i.research_intent('suche nach wetter berlin')==('search','wetter berlin'),'German search wording')
ok(i.research_intent('https://example.org/a')==('read','https://example.org/a'),'a bare public link is read')
ok(i.research_intent('what does https://example.org/x say?')==('read','https://example.org/x'),'question about a link')
ok(i.research_intent('search for my notes about x') is None and i.research_intent('Search memory: x') is None,'private lookups never become web requests')
ok(i.research_intent('http://example.org') is None,'unencrypted links are not read')
with tempfile.TemporaryDirectory() as d:
 b.configure(pathlib.Path(d));pw='Owner-update33-test-3300'
 ok(call('create',password=pw,confirm=pw)['unlocked'],'owner setup')
 r=call('ask',text='Where are you able to research on the internet?')
 ok(not r.get('needs_model') and ('Web ist an' in r['answer'] or 'Web ist aus' in r['answer'] or 'Web access is o' in r['answer'] or 'web access is off' in r['answer']) and ('Link' in r['answer'] or 'link' in r['answer']) and ('Sperren' in r['answer'] or 'protections' in r['answer']),'her own answer about internet abilities, with its limits')
 r=call('record_chat',text='Tell me a long story',answer='Once upon a time there was',kind='model',model='fixture',stopped=True,runtime={'millis':1200,'tokens':7,'reused':True,'finish':'stopped'})
 ok('error' not in r,'stopped local answer is saved')
 last=r['history'][-1]
 ok(last['answer']=='Once upon a time there was' and last['question']=='Tell me a long story','stopped text and question kept unchanged')
 ok(last['finish']=='stopped' and last['incomplete'] and 'Stopped' in last['reason'],'turn is marked as stopped')
 r=call('record_chat',text='Second question',answer='Partial online text',kind='cloud',stopped=True,runtime={'finish':'stopped'})
 ok('error' not in r and r['history'][-1]['answer']=='Partial online text' and r['history'][-1]['finish']=='stopped','stopped online answer is saved')
 ok('error' in call('record_chat',text='Third',answer='x',kind='cloud',model='not-a-model',runtime={'finish':'eos'}),'complete online answers still need a known model')
 ok('error' in call('record_chat',text='Fourth',answer='x',kind='model',model='fixture',runtime={'finish':'paused'}),'unknown finish reasons are rejected')
main=(root/'app/src/main/java/org/genesis/preview/MainActivity.java').read_text(encoding='utf-8')
for gone in ('private void mainMenu()','private void moreToolsMenu()','private void settingsMenu()','private void knowledgeMenu()','"Open menu"','button("Library"','button("Microphone"'):
 ok(gone not in main,'duplicate entry removed: '+gone)
ok('if(r.has("error")){keepLive();error(' in main,'an error keeps what is on screen')
ok('WorkService.end(getApplicationContext())' in main and main.count('beginBackgroundJob();')>=2,'background job starts with a request and always ends with it')
ok('generation++;if(!keepWorking())if(' in main and 'hidePrivateUi();sessionGrace.background' in main,'leaving the app keeps the job, hides private content and keeps the lock timer')
service=(root/'app/src/main/java/org/genesis/preview/WorkService.java').read_text(encoding='utf-8')
ok('setOngoing(true)' in service and 'STOP' in service and 'acquire(WAKE_LIMIT_MS)' in service,'background work is visible, stoppable and time-limited')
ok(all(x not in service for x in ('BOOT_COMPLETED','START_STICKY','native_bridge','Python.getInstance')),'the service never starts work by itself')
manifest=(root/'app/src/main/AndroidManifest.xml').read_text(encoding='utf-8')
ok('android:name=".WorkService" android:exported="false"' in manifest,'service is private to the app')
studio=(root/'app/src/main/java/org/genesis/preview/JobCards.java').read_text(encoding='utf-8')  # Update 78: the job cards have a file of their own
ok('row.addView(cancel, new LinearLayout.LayoutParams(-2, -2));' in studio,'job card button no longer covers the card')
print(n,'Update 33 checks passed')
