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

def big_jobs(folder):
 section('F2: a big job keeps its result and survives a closed app')
 core=fresh(folder,web=True);goal='Finde den besten Weg, eine kleine Wohnung zu dämmen'
 # Exactly what the app sends: no field "text".
 reports=[{'n':1,'step':'Welche Dämmstoffe gibt es?','text':'Holzfaser und Mineralwolle sind üblich [1].'},{'n':2,'step':'Was kostet das?','text':'Etwa 40 bis 90 Euro je Quadratmeter [2].'}]
 asked=call('job_result',goal=goal,reports=reports)
 ok('Holzfaser' in asked.get('prompt','') and 'Quadratmeter' in asked['prompt'],'the result of a job is written from its step reports')
 long='Nimm Holzfaser an den Außenwänden.\n'+'Satz mit Beleg. '*900+'\nQuelle: https://daemmung.example/ende'
 kept=call('job_result',goal=goal,reports=reports,answer=long)
 ok(kept.get('saved') is True and 'https://daemmung.example/ende' in core.note_detail(kept['note_id'])['text'],'the result is kept as a note, with everything at its end')
 state=json.dumps({'job':goal,'fixed':True,'next':3,'tasks':[{'text':'Aufgabe %d'%i,'goal':'Ziel %d'%i,'queries':['Wort'],'report':'Bericht mit vielen Worten. '*800,'done':True} for i in range(8)]},ensure_ascii=False)
 ok(len(state)>90000 and call('job_save',state=state)=={'saved':True} and call('job_state')['state']==state,'eight long reports survive a closed app')
 ok('Aufgabe 1' not in core.setting('job550',''),'the stored list is sealed')
 ok(call('job_save',state='')=={'saved':True} and call('job_state')=={'state':''},'an empty list is removed')

def web_after_restore(folder):
 section('F3: the web works after a backup was restored')
 core=fresh(folder/'old',web=True);say('Ich heiße Klara.')
 assert call('export_backup',password=PW,confirmed=True).get('integrity')=='ok'
 copy=(folder/'old'/'native-backup.gvault').read_bytes()
 b._root=None;b._core=None;sys.modules.pop('genesis_core');new=folder/'new';new.mkdir();(new/'x.gvault').write_bytes(copy);b.configure(new)
 r=call('restore',path=str(new/'x.gvault'),password=PW);assert 'error' not in r,r
 ok(call('resume')['unlocked'] is False and b._core.setting('protection_stopped')=='1','restored data stays stopped until its owner opens it')
 assert call('unlock',password=PW)['unlocked']
 b._core.web_guard120();plan=call('task_plan',text='Aufgabe: Finde günstige Umzugsfirmen')
 ok('prompt' in plan and call('status')['research_online'] is True,'after unlocking she can plan and read pages again')
 # Somebody who restored with an older version: password protection is off, the app only resumes.
 b._core.put_setting('protection_stopped','1');assert 'error' not in call('convenience_mode',password=PW,required=False,confirmed=True)
 b._unlocked=False;assert call('resume')['unlocked']
 b._core.web_guard120();ok(True,'an installation restored earlier is freed at the next start')

WISHES={  # what the owner says -> what she keeps
 'Merke dir: Mein Hund heißt Rex.':'Mein Hund heißt Rex.','Merk dir bitte, dass mein Hund Rex heißt.':'Mein Hund heißt Rex.','Vergiss nicht, dass am Freitag der Monteur kommt.':'Am Freitag kommt der Monteur.',
 'Kannst du dir bitte merken, dass ich keinen Kaffee trinke?':'Ich trinke keinen Kaffee.','Der Schlüssel liegt bei Tim. Merk dir das bitte.':'Der Schlüssel liegt bei Tim','Notiz: Reifenwechsel im Oktober':'Reifenwechsel im Oktober',
 'Merk dir, dass Berlin 3,7 Millionen Einwohner hat.':'Berlin hat 3,7 Millionen Einwohner.','Merk dir https://example.com/Rezept':'https://example.com/Rezept',
 'Remember that my dog is called Rex.':'My dog is called Rex.',"Please remember I am a vegetarian.":'I am a vegetarian.',"Don't forget that the plumber comes on Friday":'The plumber comes on Friday','Remember: the spare key is with Tim':'The spare key is with Tim'}
NO_WISHES=('Remember the Titans','Do you remember my dog?','Vergiss es','Forget it','Was muss ich mir für die Prüfung merken?','Wie merke ich mir Vokabeln?','Remember to breathe','Erinnerst du dich an Paris?','Merk dir, wie das geht','Denk daran, dass du kurz antwortest')
FACTS={'Meine Frau heißt Anna.':'partner:name','Ich wohne in Köln.':'home','Unsere Tochter ist 7 Jahre alt':'daughter:age','Ich bin Krankenschwester':'work','My son plays football':'son:about','I am a vegetarian':'diet','Wir haben zwei Katzen':'cat:count','Mein Geburtstag ist am 3. Mai':'birthday','Nein, ich heiße Alex':'name','Ich fahre einen alten Golf':'car'}
NO_FACTS=('Meine Frau ist heute müde','Ich heiße wen willkommen?','Übersetze: Ich heiße Anna','Schreib eine Geschichte. Ich heiße Tom darin.','I like the way you explain this','Call me an ambulance','Meine Mutter ist krank','Ich mag deine Antwort','Vielleicht wohne ich bald in Bonn','Ich bin gleich wieder da','My password is hunter2')

def her_memory(folder):
 section('F1: what the owner tells her reaches the local model')
 phrases=b.phrases
 ok(all((phrases.wish(t) or {}).get('note')==want for t,want in WISHES.items()),'%d ways to say "remember this", in German and English'%len(WISHES))
 ok(not any((phrases.wish(t) or {}).get('note') for t in NO_WISHES),'%d sentences that only sound like it'%len(NO_WISHES))
 ok(all((phrases.facts(t) or [[()]])[0][0][:1]==[slot] for t,slot in FACTS.items()),'%d everyday facts are recognised'%len(FACTS))
 ok(not any(phrases.facts(t) for t in NO_FACTS),'%d sentences that are no lasting fact'%len(NO_FACTS))
 core=fresh(folder)
 def told(text):
  r=call('ask',text=text);k=call('record_chat',text=text,answer=r['answer'] if not r.get('needs_model') else 'Gern.',kind='model' if r.get('needs_model') else 'tool',tool_origin=r.get('origin',''),model='Qwen3');assert 'error' not in k,k
  return r,k
 context=lambda text:call('native_context',text=text,budget=6400,owner_profile=True)     # no recall switch, no passphrase
 r,k=told('Merk dir bitte, dass der Schlüsseldienst Meier am Markt günstig ist.')
 ok('Notiz #1' in r['answer'] and 'dass der Schlüsseldienst Meier am Markt günstig ist' in r['answer'] and k['remembered'][0]['id']==1,'a wish is kept at once, named with its number and offered with an undo')
 r,k=told('Merk dir, dass ich keinen Fisch esse. Was koche ich heute?')
 ok(r.get('needs_model') and k['remembered'][0]['text']=='Ich esse keinen Fisch.','a wish followed by a question: kept, and the question goes to the model')
 ok('GENESIS keeps it as a note' in context('Merk dir, dass ich keinen Fisch esse. Was koche ich heute?')['hint'],'the model knows that the note was kept')
 r,k=told('Der Ersatzschlüssel liegt bei Tim.');r,k=told('Merk dir das.')
 ok('Der Ersatzschlüssel liegt bei Tim.' in r['answer'],'"remember that" means the message before')
 ok('Was genau' in told('Merk dir das Rezept')[0]['answer'],'an unclear wish is asked back')
 ok('error' in call('ask',text='Merk dir, mein Passwort ist hunter2') and not any('hunter2' in core.note_detail(x['id'])['text'] for x in call('owner_notes')['notes']),'secrets are still refused')
 told('Meine Frau heißt Anna.');told('Ich heiße Klara Beispiel.')
 for i in range(70):told('Ich mag Kuchen Nummer %d.'%i)
 profile=context('Hallo')['owner_profile']
 ok('Anna' in profile and 'Klara' in profile and 'keinen Fisch' in profile and len(profile)<=1320,'70 later facts do not push out name, family and food')
 told('Ich heiße Klara Neumann.');ok('Klara Neumann' in context('Hallo')['owner_profile'] and 'Beispiel' not in context('Hallo')['owner_profile'],'the newest name counts')
 notes=json.loads(context('Welcher Schlüsseldienst war gut?')['owner_note_context'])
 ok('Meier' in notes[0]['excerpt'] and notes[0]['written'][:2]=='20','a written note reaches the model without any switch, with its date')
 ok('Tim' in context('Wo ist der Ersatzschlüssel?').get('owner_note_context',''),'one uncommon word is enough')
 ok('owner_note_context' not in context('Erzähl mir einen Witz'),'unrelated messages carry no notes')
 ok('owner_note_context' not in call('native_context',text='Welcher Schlüsseldienst war gut?') and 'owner_note_context' not in call('native_context',text='Welcher Schlüsseldienst war gut?',recall_owner_notes=True),'without the owner profile the session switch still decides')
 core.save_memory_text('Der Schlüsseldienst Huber wird auf einer Webseite empfohlen','research')
 ok('Huber' not in context('Welcher Schlüsseldienst war gut?')['owner_note_context'],'pages from the web are never passed off as the owner\'s words')
 known=call('ask',text='Was weißt du über mich?')['answer'];ok('Klara Neumann' in known and '#1 ' not in known.split('\n')[1] and 'Vergiss Notiz' in known,'"What do you know about me?" is answered from the stored notes')
 r=call('ask',text='Vergiss Notiz 1');ok('Vergessen: dass der Schlüsseldienst' in r['answer'] and 'Meier' not in context('Welcher Schlüsseldienst war gut?').get('owner_note_context',''),'a note is forgotten by its number')
 r=call('ask',text='Vergiss, dass meine Frau Anna heißt');ok('Vergessen' in r['answer'] and 'Anna' not in context('Hallo')['owner_profile'],'or by what it says')
 page=call('owner_notes',limit=5);ok(page['count']==len(b.remember.owner_notes(core)) and len(page['notes'])==5 and page['more'] and 'Owner said' not in json.dumps(page),'the Memory page can list the owner\'s notes')
 ident=next(x['id'] for x in b.remember.owner_notes(core) if 'Ersatzschlüssel' in x['text'])
 ok('error' in call('owner_note_delete',id=ident) and 'error' not in call('owner_note_change',id=ident,text='Der Ersatzschlüssel liegt bei Jana.',confirmed=True) and 'Jana' in context('Wo ist der Ersatzschlüssel?')['owner_note_context'],'correct and delete ask for a confirmation')
 research=next(i for i in core.note_ids_of('research'));ok('error' in call('owner_note_delete',id=research,confirmed=True),'only the owner\'s own notes can be deleted this way')
 before=len(b.remember.owner_notes(core));r=call('ask',text='Ja, vergiss alles über mich');ok('schreib' in r['answer'] and len(b.remember.owner_notes(core))==before,'forgetting everything needs the question first')
 r=call('ask',text='Ja, vergiss alles über mich');ok('Gelöscht' in r['answer'] and b.remember.owner_notes(core)==[] and 'owner_profile' not in context('Hallo') and core.note_ids_of('research')==[research],'and then deletes the owner\'s notes, nothing else')
 r=say('Remember that my cat is called Mia.');ok(r['remembered'][0]['text']=='My cat is called Mia.','a wish answered without "ask" (spoken, online) is kept with the finished message')
 b.set_language('en');ok('Note #' in call('ask',text='Remember that the spare key is with Tim')['answer'] and call('ask',text='What do you know about me?')['answer'].startswith('This is what I remember'),'the same in English');b.set_language('de')

def rules_and_corrections(folder):
 section('F15 and F19: standing rules reach her, remarks are not taken for lessons')
 L=b.lessons
 rules=('Always answer in short sentences','Never use the word basically','Ab jetzt keine Emojis mehr','Bitte immer kurz antworten','Du sollst mich duzen','Antworte immer auf Deutsch','You should always answer in German','In Zukunft bitte kürzer antworten','From now on speak German with me')
 none=('Always wanted to see Paris in spring','In the future there will be robots everywhere','Actually this is a really nice idea of yours','No, I have not eaten yet today','Eigentlich ist das Wetter heute ganz schön','In Zukunft wird alles teurer werden','Never been to Italy in my life','Write a story about a girl who never sleeps','Nein, das ist nicht nötig','From now on I will go running every day','Immer regnet es am Wochenende')
 ok(all((L.detect(t) or ('',))[0]=='rule' for t in rules),'%d ways to give a standing rule'%len(rules))
 ok(all(L.detect(t) is None for t in none),'%d remarks that are none'%len(none))
 ok(L.detect('Nein, die Hauptstadt von Australien ist Canberra')[0]==L.detect("No, that's wrong, the film came out in 1999")[0]=='correction','corrections are still recognised')
 core=fresh(folder)
 say('Was machst du?','Möchtest du über deine Arbeit sprechen?');r=say('Nein, das Auto ist kaputt');ok(r['learned']==[],'an answer to her question is no correction')
 say('Was ist die Hauptstadt von Australien?','Die Hauptstadt ist Sydney.');r=say('Nein, die Hauptstadt ist Canberra');ok(r['learned'][0]['kind']=='correction','a correction of her answer is one')
 for i in range(12):say('Ab jetzt nenne Sorte %d immer beim Namen'%i)
 lessons=call('native_context',text='Welche Sorte passt?',owner_profile=True)['lessons']
 ok(all('Sorte %d '%i in lessons for i in range(12)),'twelve rules reach the model, not only six')
 for i in range(60):say('Ab jetzt nenne jede Farbe Nummer %d bitte immer mit ihrem vollen Namen'%i)
 lessons=call('native_context',text='Welche Sorte passt?',owner_profile=True)['lessons']
 ok(sum('Sorte %d '%i in lessons for i in range(12))==12 and len(lessons)<2200 and 'Nicht alle Regeln passen' in call('lessons')['text'],'when there are too many, the ones that fit come first and the list says so')
 for i in range(12):say('Nein, die Stadt Nummer %d ist sehr groß geworden'%i,previous='')
 ok(sum(x['kind']=='rule' for x in call('lessons')['items'])>=70,'a full list gives up corrections before rules')
 r=call('ask',text='Merk dir, dass du mich duzen sollst');ok('Regel' in r['answer'] and 'Du sollst mich duzen.' in call('native_context',text='Hallo',owner_profile=True)['lessons'],'a wish that is an order to her becomes a rule')

# ---- run -----------------------------------------------------------------------------------------------------------
PARTS=[clean_requests,big_jobs,web_after_restore,her_memory,rules_and_corrections]
with tempfile.TemporaryDirectory() as folder:
 wanted=sys.argv[1:]
 for part in PARTS:
  if not wanted or part.__name__ in wanted:part(pathlib.Path(folder)/part.__name__)
print(f'{n} checks of the repaired core passed')
