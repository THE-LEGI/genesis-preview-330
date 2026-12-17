"""Update 30: automatic remembering with visible undo. Offline fixtures only."""
import json,pathlib,sys,tempfile
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/'app/src/main/python'))
import native_bridge as b,native_remember as r
n=0
def ok(value,label):
 global n
 assert value,label
 n+=1;print('PASS '+label,flush=True)
def call(cmd,**data):return json.loads(b.dispatch(cmd,json.dumps(data)))
S=r.statements
ok(S('My name is Alex.')==['My name is Alex.'],'name saved')
ok(S('Ich heiße Alex und wohne in Berlin.')==['Ich heiße Alex und wohne in Berlin.'],'German fact saved')
ok(S('I prefer short answers. What time is it?')==['I prefer short answers.'],'fact kept, question dropped')
ok(S('ich mag keine langen Erklärungen')==['Ich mag keine langen Erklärungen.'],'German preference saved')
ok(S('Is my name Alex?')==[] and S('What is my name')==[],'questions never saved')
ok(S('If I lived in Paris I would learn French.')==[] and S('I like it when you would explain more')==[],'hypotheticals skipped')
ok(S('My name is Alex and my password is hunter22')==[],'secrets skipped')
ok(S('I live in Berlin, my IBAN is DE00 1234 5678 9012')==[],'account numbers skipped')
ok(S('I hate my depression medication')==[] and S('Ich wähle die Partei X')==[] and S('I love my church')==[],'sensitive categories skipped')
ok(S('The weather is nice today.')==[] and S('Tell me a story about a dog.')==[],'ordinary messages not saved')
ok(S('I like '+'x'*300)==[],'overlong statement skipped')
ok(len(S('I like tea. I like coffee. I like cake. I like bread.'))==3,'at most three facts per message')
with tempfile.TemporaryDirectory() as d:
 root=pathlib.Path(d);b.configure(root);pw='Owner-remember-test-3000'
 ok(call('create',password=pw,confirm=pw)['unlocked'],'owner setup')
 ok(call('status')['auto_remember'] is True,'automatic remembering on by default')
 res=call('record_chat',text='Hallo! Ich heiße Alex. Was kannst du?',answer='Hallo Alex.',kind='model',model='local')
 ok(len(res['remembered'])==1 and res['remembered'][0]['text']=='Ich heiße Alex.','remembered entry returned for the notice')
 first=res['remembered'][0]['id']
 detail=b._core.note_detail(first)
 ok(detail['text']=='Owner said: Ich heiße Alex.' and detail['origin']['kind']=='owner' and detail['origin']['auto'] is True,'stored as automatic owner note')
 ok(call('record_chat',text='Ich heiße Alex.',answer='Ok.',kind='model',model='local')['remembered']==[],'duplicate not saved again')
 ok(call('record_chat',text='My name is Alex.',answer='Tool.',kind='tool',tool_origin='calculator').get('remembered') is None,'tool turns never remembered')
 second=call('record_chat',text='I prefer short answers.',answer='Okay.',kind='cloud',model=next(iter(b.cloud.MODELS.values())))['remembered'][0]['id']
 ctx=call('native_context',text='Wie heiße ich?',owner_profile=True)
 ok('Ich heiße Alex.' in ctx.get('owner_profile','') and ctx['owner_profile'].index('short answers')<ctx['owner_profile'].index('Alex'),'profile reaches the local model, newest first')
 ok('owner_profile' not in call('native_context',text='Wie heiße ich?'),'profile only when the app asks for it')
 ok('Alex' not in b._system_context() and 'remember' not in pathlib.Path(b.cloud.__file__).read_text() and 'remember' not in pathlib.Path(b.free.__file__).read_text(),'profile stays out of shared system text and online modules')
 mid=b._core.save_memory_text('Manual owner note 1')
 ok('error' in call('remember_undo',id=mid),'manual notes cannot be undone as automatic')
 ok('error' in call('remember_undo',id='1') and 'error' in call('remember_undo',id=0),'invalid id rejected')
 u=call('remember_undo',id=second)
 ok(u['answer']=='Forgotten: I prefer short answers.','undo removes the note')
 ok('short answers' not in call('native_context',text='x y',owner_profile=True).get('owner_profile',''),'undone fact leaves the profile')
 ok('error' in call('remember_undo',id=second),'undo twice fails safely')
 rev=b._core.note_detail(first)['revision'];b._core.edit_note(first,'Owner said: Ich heiße Alexandra.',rev)
 ok('owner_profile' not in call('native_context',text='x y',owner_profile=True),'edited automatic note no longer injected')
 ok('error' in call('remember_undo',id=first),'edited note is not undone by the quick undo')
 ok('error' in call('auto_remember_setting',enabled=False),'setting needs confirmation')
 ok(call('auto_remember_setting',enabled=False,confirmed=True)['auto_remember'] is False,'owner can switch it off')
 ok(call('record_chat',text='I live in Hamburg.',answer='Ok.',kind='model',model='local')['remembered']==[],'nothing saved while off')
 ok(call('auto_remember_setting',enabled=True,confirmed=True)['auto_remember'] is True,'owner can switch it on again')
 b._core.put_setting(r.IDS,json.dumps(list(range(1,80))))
 ok(len(r._ids(b._core))==r.MAX_IDS,'tracked id list bounded')
 b._core.put_setting(r.IDS,'not json');ok(r._ids(b._core)==[],'corrupt id list ignored')
 call('lock');ok('error' in call('remember_undo',id=first) and 'error' in call('auto_remember_setting',enabled=False,confirmed=True),'locked state denies memory changes')
print(f'{n} automatic remembering checks passed')
