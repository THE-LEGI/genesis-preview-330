"""Update 78, the Python core: one check per repaired fault of the audit. Offline, made-up data only."""
import json,pathlib,sys,tempfile,time
ROOT=pathlib.Path(__file__).resolve().parents[1];sys.path.insert(0,str(ROOT/'app/src/main/python'));sys.dont_write_bytecode=True
import native_bridge as b
n=0
PW='Core-owner-test-7800'
def ok(value,label):
 global n
 assert value,label
 n+=1;print('PASS '+label,flush=True)
def call(command,**data):return json.loads(b.dispatch(command,json.dumps(data)))
def fresh(folder,language='de',web=False,study=False,per_day=None):
 """A new installation in this process (the app itself binds one folder for its whole life)."""
 b._root=None;b._core=None;sys.modules.pop('genesis_core',None)
 pathlib.Path(folder).mkdir(parents=True,exist_ok=True);b.configure(folder);b.set_language(language)
 assert call('create',password=PW,confirm=PW).get('unlocked')
 assert 'error' not in call('convenience_mode',password=PW,required=False,confirmed=True)
 if web:assert call('research_online',enabled=True,confirmed=True).get('research_online')
 if study:assert 'error' not in call('self_study',enabled=True,confirmed=True,**({'per_day':per_day} if per_day else {}))
 return b._core
def say(text,answer='Alles klar.',**more):
 """A finished chat message with the local model."""
 r=call('record_chat',text=text,answer=answer,kind='model',model='Qwen3',**more);assert 'error' not in r,r;return r
def section(title):print('--- '+title,flush=True)

def clean_requests(folder):
 section('F5: prompts that plan, judge or write carry nothing about the owner')
 core=fresh(folder,web=True,study=True,per_day=60)
 say('Ich heiße Klara Beispiel.');say('Meine Schwester zieht nach Bremen und braucht meine Hilfe beim Umzug.')
 say('Ab jetzt nenne Preise in Schweizer Franken')
 private=('Klara','Schwester','Bremen','Franken')
 def context(text,**more):return call('native_context',text=text,budget=6400,recall_owner_notes=False,owner_profile=True,**more)
 def leaks(result):return [w for w in private if w in json.dumps(result,ensure_ascii=False)]
 ok('Klara' in context('Wie heiße ich?')['owner_profile'],'an ordinary message still gets the profile')
 # Her own study: the caller says nothing special, as the app does today.
 assert 'error' not in call('goal_add',text='Wie findet man eine gute Wohnung in einer Großstadt?',confirmed=True)
 plan=call('study_next');result=context(plan['goal'])
 ok(plan['prompt'] and result['clean'] is True and result['messages']==[] and not leaks(result) and set(result)=={'messages','system','hint','clean'},'planning her own search: no profile, no chat, no lessons')
 ok(result['system']==b._system_context(),'the system text is the same, so the engine keeps its cache')
 ok(not leaks(context('Selbststudium: Merksatz prüfen')),'a text the bridge does not know is clean too while a prompt is open')
 # The owner writes in between: that message is an ordinary chat message, the waiting prompt stays clean.
 r=call('ask',text='Wohin zieht meine Schwester?');chat=context('Wohin zieht meine Schwester?')
 ok(r.get('needs_model') and 'Bremen' in json.dumps(chat,ensure_ascii=False) and 'Klara' in chat['owner_profile'],'a chat message in between keeps its conversation')
 ok(not leaks(context(plan['goal'])),'the prompt of her own search stays clean afterwards')
 # A task of the owner: plan and report.
 task='Aufgabe: Finde günstige Umzugsfirmen';plan=call('task_plan',text=task)
 ok(not leaks(context(task)) and not leaks(context(plan['goal'])),'planning a task is clean')
 page={'title':'Umzugsfirmen im Vergleich','url':'https://umzug.example/vergleich','text':'Umzugsfirmen kosten je nach Entfernung und Umfang zwischen 400 und 1500 Euro. '*8}
 found=call('web_answer',text=task,topic=plan['goal'],pages=[page],confirmed=True,task=True)
 ok('synthesis_prompt' in found and not leaks(context(task)),'writing the report is clean')
 # The clear way for the app, stronger than what the bridge noticed itself.
 ok(not leaks(context('Wohin zieht meine Schwester?',model_prompt=True)),'the field model_prompt makes a request clean')
 ok(leaks(context(task,model_prompt=False))!=[],'model_prompt false is an ordinary message')
 r=call('voice_ask',text='Wo wohnt meine Schwester bald?',language='de')
 ok('model_prompt' in r and leaks(context('Wo wohnt meine Schwester bald?'))!=[],'a spoken question is an ordinary message although its answer has a model_prompt')
 started=time.perf_counter()
 for _ in range(20):context(task)
 ok((time.perf_counter()-started)/20<0.05,'a clean request does no searching')

# ---- run -----------------------------------------------------------------------------------------------------------
PARTS=[clean_requests]
with tempfile.TemporaryDirectory() as folder:
 wanted=sys.argv[1:]
 for part in PARTS:
  if not wanted or part.__name__ in wanted:part(pathlib.Path(folder)/part.__name__)
print(f'{n} checks of the repaired core passed')
