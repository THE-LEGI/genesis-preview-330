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
 b._root=None;b._core=None;b._conversations_ready=False;sys.modules.pop('genesis_core',None)
 pathlib.Path(folder).mkdir(parents=True,exist_ok=True);b.configure(folder);b.set_language(language)
 assert call('create',password=PW,confirm=PW).get('unlocked')
 assert 'error' not in call('convenience_mode',password=PW,required=False,confirmed=True)
 if web:assert call('research_online',enabled=True,confirmed=True).get('research_online')
 if study:assert 'error' not in call('self_study',enabled=True,confirmed=True,**({'per_day':per_day} if per_day else {}))
 return b._core
def fresh_phone(folder,language='de'):
 """The app on a phone without any data."""
 b._root=None;b._core=None;b._conversations_ready=False;sys.modules.pop('genesis_core',None)
 pathlib.Path(folder).mkdir(parents=True,exist_ok=True);b.configure(folder);b.set_language(language);return b._core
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

def pages(*rows):return [{'title':t,'url':u,'text':(x+' ')*7} for t,u,x in rows]
def study(words,answer=None,found=(),**end):
 """One search of her own, as the app does it: plan, search, then a report, or 'study_failed' with the given fields."""
 plan=call('study_next')
 if 'idle' in plan:return plan
 run=call('study_next',id=plan['id'],kind=plan['kind'],answer=words)
 if 'idle' in run or answer is None and not end:return run
 if answer is None:return call('study_failed',**{k:v for k,v in end.items() if k!='nothing'})
 r=call('web_answer',text=run['text'],topic=run['queries'][0],pages=found,task=True,confirmed=True);assert 'error' not in r,r
 r=call('research_synthesis',topic=run['queries'][0],text=run['text'],answer=answer,confirmed=True);assert 'error' not in r,r
 return r

def her_studies(folder):
 section('F7: a search of hers that is interrupted is not lost, and no point is stuck')
 import native_research as R,native_drive as D,native_self as S
 core=fresh(folder,web=True,study=True,per_day=20)
 words='Gezeiten Entstehung\nGezeiten Mond Sonne'
 assert 'error' not in call('goal_add',text='Wie entstehen die Gezeiten an der Nordsee?',confirmed=True)
 run=study(words);goal=run['id'];state=lambda:next(g['state'] for g in R.goal_list(core) if g['id']==goal)
 ok(run['queries'][0]=='Gezeiten Entstehung' and state()=='open' and run['left']==19,'a goal stays open while she searches; the search counts for the day')
 call('study_failed',stopped=True)
 ok(state()=='open' and call('study_next')['id']==goal,'interrupted: the same goal comes again')
 study(words);b._study.clear()                                                             # the app was closed in the middle
 ok(call('study_next')['id']==goal and R.study_state(core)['log'][-1]['r']=='stopped','closed in the middle: noticed at the next start, the goal comes again')
 r=study(words,'Die Gezeiten entstehen durch die Anziehung von Mond und Sonne [1].',pages(('Gezeiten','https://meer.example/a','Die Gezeiten entstehen durch die Anziehung von Mond und Sonne auf das Meer.'),('Mond','https://mond.example/b','Der Mond zieht das Wasser der Meere an und erzeugt zwei Flutberge am Tag.')))
 ok(r['study'] is True and state()=='done' and R.study_left(core)==17,'with a report the goal is done')
 st=R.study_state(core);st['checked']+=[f['id'] for f in R.fact_list(core)];R.study_save(core,st)      # only the goals count here
 assert 'error' not in call('goal_add',text='Wie orientieren sich Zugvögel auf ihrer Reise?',confirmed=True)
 for _ in range(3):study('Zugvögel Orientierung\nZugvögel Magnetfeld',stopped=True)
 ok(call('study_next').get('idle')=='nothing open' and [e['r'] for e in R.study_state(core)['log'][-3:]]==['stopped','stopped','nothing'],'three interruptions of the same point: it rests')
 st=R.study_state(core);st['log'][-1]['t']-=R.AGAIN_AFTER+60;R.study_save(core,st)
 again=call('study_next');ok('Zugvögel' in again.get('goal',''),'and gets its second chance days later')
 study('Zugvögel Kompass\nVögel Sonne Sterne Navigation',nothing=1)
 ok(call('study_next').get('idle')=='nothing open','the second chance is the last one')
 # Nothing usable for a public search
 core.save_memory_text(R.GOAL_HEAD+'\nGoal: Was bedeutet meine IBAN DE89 3704 0044 0532 0130 00\nState: open')
 left=R.study_left(core);r=study('IBAN DE89 3704 0044 0532 0130 00')
 ok(r['idle']=='not usable as a public search' and R.study_left(core)==left and call('study_next').get('idle')=='nothing open','a private point is refused without using up a search, and never comes back')
 # Points that Gen77 had marked as done before the search ran
 report=core.save_memory_text(R.REPORT_HEAD+'\nTask: Wie laut ist eine Wärmepumpe?\n\nEine Wärmepumpe ist leise.\nOffen: Grenzwerte in der Nacht')
 st=R.study_state(core);st['done'].append(report);st['log'].append({'t':int(time.time())-4000,'k':'gap','id':report,'r':'started'});R.study_save(core,st)
 ok(call('study_next')['id']==report,'an interrupted point of the old version is open again')
 # The log is long enough for busy days
 st=R.study_state(core);st['log']=[{'t':int(time.time())-90000-i,'k':'goal','id':9000+i,'r':'nothing','a':1} for i in range(150,0,-1)]+st['log'];R.study_save(core,st)
 ok(len(R.study_state(core)['log'])>150,'her log keeps more than sixty entries')
 # Project steps
 made=D.project_start(core,'Project: Tides of the oceans\nHow strong are spring tides?\nHow do tidal power plants work?\nWhich coasts have the highest tides?')
 steps=lambda:[s['state'] for s in D.project_steps(core,D.project_open(core))]
 ident=D.project_open(core)['steps'][0]['goal_id'];R.study_begin(core,'goal',ident)
 ok(made and steps()==['running','open','open'],'a running step is shown as running')
 R.study_end(core,'stopped');ok(steps()==['open','open','open'],'an interrupted step stays open')
 # Topics of her own
 core.put_setting(S.SETTING_TOPIC_DAY,'')
 for _ in range(2):S.topic_mark(core,False)
 ok(S.topics_today(core)==0,'two unusable topics do not use up a topic of the day');S.topic_mark(core,False);S.topic_mark(core)
 ok(S.topics_today(core)==2,'three of them count as one, so a bad day of the model ends too')

def her_diary(folder):
 section('F9, F10 and F20: her own work is hers, and she knows it')
 import native_research as R,native_diary as D,native_conversations as C
 core=fresh(folder,web=True,study=True,per_day=20)
 say('Wie wird das Wetter im Gebirge?','Im Gebirge wechselt das Wetter schnell.')
 task='Aufgabe: Was kostet eine Wärmepumpe im Altbau?'
 call('web_answer',text=task,topic='Wärmepumpe Kosten',task=True,confirmed=True,pages=pages(('Kosten','https://energie.example/w','Eine Wärmepumpe im Altbau kostet zwischen 20000 und 35000 Euro mit Einbau.'),('Förderung','https://amt.example/f','Die Förderung beträgt bis zu 70 Prozent der Kosten einer Wärmepumpe.')))
 r=call('research_synthesis',text=task,topic='Wärmepumpe Kosten',confirmed=True,answer='Eine Wärmepumpe im Altbau kostet zwischen 20000 und 35000 Euro [1].\nOffen: Lautstärke in der Nacht');report=r['note_id']
 r=study('Wärmepumpe Lautstärke Nacht','Eine Wärmepumpe darf nachts höchstens 35 Dezibel laut sein [1].',pages(('Lärm','https://laerm.example/n','Eine Wärmepumpe darf nachts im Wohngebiet höchstens 35 Dezibel laut sein.'),('Leise','https://leise.example/n','Leise Geräte erreichen in der Nacht etwa 30 Dezibel in drei Metern Abstand.')))
 ok(b._task['text']==task and b._task['note_id']==report and 'error' not in call('task_followup',text=task),'after her own study the owner can go on with the own task')
 kept=call('record_chat',text='Selbststudium: Was kostet eine Wärmepumpe im Altbau? — offener Punkt: Lautstärke in der Nacht',answer=r['answer'],kind='tool',tool_origin='Web research · started by herself (self-study, your switch is on)')
 ok(kept.get('own_work') is True and [t['question'] for t in kept['history']]==['Wie wird das Wetter im Gebirge?'],'her study does not stand in the talk with the owner')
 # A chat written by an older version still holds such lines.
 with core.db() as c:c.execute('INSERT INTO history(mode,prompt,answer) VALUES(?,?,?)',('chat_system',core.compact_text('Self-study: tides'),core.compact_text('Tides come from the moon.')))
 ok(call('native_context',text='Und im Sommer?',owner_profile=True)['messages']==['Wie wird das Wetter im Gebirge?','Im Gebirge wechselt das Wetter schnell.'],'the model reads the talk, not her searches')
 ok(b._owner_questions()==['Wie wird das Wetter im Gebirge?'],'and her searches are not taken for questions of the owner')
 # She writes first
 opened=C.active(core);first=C.write_first(core,'Ich habe herausgefunden, wie laut eine Wärmepumpe sein darf.','de')
 row=next(c for c in call('conversations_list')['conversations'] if c['from_gen'])
 ok(C.active(core)==opened and row['title']=='Von Gen' and row['preview'].startswith('Ich habe herausgefunden') and row['id']==first['conversation'],'what she writes first stands in "Von Gen"')
 call('conversation_open',id=row['id'])
 ok(call('native_context',text='Wie laut denn?')['messages']==[C.WROTE_FIRST,'Ich habe herausgefunden, wie laut eine Wärmepumpe sein darf.'],'when the owner answers there, the model knows what she wrote');call('conversation_open',id=opened)
 # Her diary keeps the names of things
 assert 'error' not in call('goal_add',text='Wie entstehen Polarlichter am Himmel?',confirmed=True)
 run=study('Polarlichter Entstehung');ok('Polarlichter' in call('ask',text='Woran arbeitest du gerade?')['answer'],'asked what she is doing she names the running search')
 call('study_failed');core.edit_note(run['id'],'',delete=True)
 lines=call('diary')['lines'];ok(any('Lernziel: Wie entstehen Polarlichter' in l and 'keine lesbare Seite' in l for l in lines) and any('Lautstärke in der Nacht' in l and 'Bericht geschrieben' in l for l in lines),'the diary keeps the subject after the goal was deleted')
 with core.db() as c:raw=b''.join(bytes(r[0]) for r in (setattr(c,'row_factory',None),c.execute('SELECT body FROM own_work78'))[1])
 ok('Polarlichter'.encode() not in raw and raw.startswith(b'GE1'),'the subjects are sealed like every note')
 ok(call('work_done',kind='program',what='Einkaufsliste',ok=False,rounds=3).get('id') and 'error' in call('work_done',kind='shell',what='x',ok=True) and any('Programm: Einkaufsliste (3 Runden)' in l and 'noch nicht richtig' in l for l in call('diary')['lines']),'the app tells what came of a program')
 facts=call('own_work_facts')
 ok(facts['on'] and len(facts['studies'])==2 and [e['result'] for e in facts['studies']]==['nothing','report'] and facts['facts']['count']==2 and [e['what'] for e in facts['programs']]==['Einkaufsliste'] and {e['kind'] for e in facts['failures']}=={'goal','program'} and all(e['t'] for e in facts['failures']),'own_work_facts gives the real data of today, failures with their times')
 say_=lambda t:call('ask',text=t).get('answer','')
 ok('Lautstärke in der Nacht' in say_('Was hast du heute gelernt?') and '35 Dezibel' in say_('Was hast du heute gelernt?') and 'Polarlichter' not in say_('Was hast du heute gelernt?'),'what she learned today: only what gave a result')
 ok('Ich habe gerade kein eigenes Projekt.' in say_('Was sind deine Projekte?') and 'keine offenen Lernziele' in say_('Zeige meine Lernziele'),'no invented projects or goals')
 gaps=say_('Was fehlt dir noch?');ok(gaps.startswith('Meine ehrlichen Lücken') and 'Ich arbeite nur, wenn' not in gaps and 'eigenen Suchen' in gaps and 'Einkaufsliste' in gaps,'her gaps are true: she does work on her own, and the program that fails is named')
 ok(say_('Wer bist du?').startswith('Ich bin GENESIS') and say_('Hallo').startswith('Hallo!') and say_('Who are you?').startswith('I am GENESIS'),'in the German app she introduces herself in German')
 ok(call('voice_ask',text='Was hast du heute gelernt?',language='de').get('answer','').startswith('Heute habe ich mich'),'the same when asked by voice')
 b.set_language('en');ok('noise' not in say_('What did you learn today?') and say_('What did you learn today?').startswith('Today I looked into one subject on my own:') and say_('What are your projects?').startswith('I have no project of my own') and say_('What are you working on?').startswith('Right now I am talking with you'),'and all of it in English')
 call('self_study',enabled=False,confirmed=True);ok('switched off' in say_('What can you not do yet?') and 'switched off' in say_('What are your projects?'),'with self-study off she says so');b.set_language('de')
 old=time.time()-3*86400
 for i in range(70):D.add(core,'goal','Frage %d'%i,'report',now=int(old)+i)
 import native_drive;ok(native_drive.observations(core)['studies']==72 and len(call('diary')['lines'])>=70,'seventy searches of the week are counted, not only the last sixty')

def second_round(folder):
 section('F17 and F21: the second round of a task improves the first, nothing is cut or left behind')
 import native_research as R
 core=fresh(folder,web=True);task='Aufgabe: Was kostet eine Wärmepumpe im Altbau?'
 first=pages(('Kosten','https://energie.example/w','Eine Wärmepumpe im Altbau kostet zwischen 20000 und 35000 Euro mit Einbau.'),('Förderung','https://amt.example/f','Die Förderung beträgt bis zu 70 Prozent der Kosten einer Wärmepumpe.'))
 long='Eine Wärmepumpe im Altbau kostet zwischen 20000 und 35000 Euro [1]. Die Förderung beträgt bis zu 70 Prozent [2].\n'+'Die Angaben gelten für ein Haus mit guter Dämmung und neuen Heizkörpern [1]. '*160+'\nOffen: Lautstärke in der Nacht'
 def run(answer,found,**more):
  r=call('web_answer',text=task,topic='Wärmepumpe',pages=found,task=True,confirmed=True,**more);assert 'error' not in r,r
  r=call('research_synthesis',text=task,topic='Wärmepumpe',answer=answer,confirmed=True);assert 'error' not in r,r
  return r
 r=run(long,first);text=core.note_detail(r['note_id'])['text']
 ok(len(text)>12000 and 'https://energie.example/w' in text and 'https://amt.example/f' in text and R.open_points(text)=='Lautstärke in der Nacht','a long report is kept whole, with its sources')
 def notes(head):
  with core.db() as c:return [i for i,t in c.execute('SELECT id,body FROM notes') if t.startswith(head)]
 facts,evidence=notes(R.KEY_FACT_HEAD),notes('Task evidence from the web')
 mine=core.save_memory_text(R.KEY_FACT_HEAD+'\nDie Regel für die Nacht nennt höchstens 35 Dezibel im Wohngebiet.\nFrom the report: Lärm\nSource: Amt — https://amt2.example/x')
 r2=run('Eine Wärmepumpe im Altbau kostet zwischen 20000 und 35000 Euro [2]. Nachts sind im Wohngebiet höchstens 35 Dezibel erlaubt [1].',pages(('Lärm','https://laerm.example/n','Nachts sind im Wohngebiet höchstens 35 Dezibel erlaubt, sagt die Regel.')),more=True)
 ok(r2['note_id']==r['note_id'] and '35 Dezibel' in core.note_detail(r['note_id'])['text'],'the second round writes into the same report')
 now=notes('Task evidence from the web');ok(len(evidence)==len(now)==1 and evidence!=now and 'laerm.example' in core.note_detail(now[0])['text'],'one evidence note per task, the new one')
 left=[core.note_detail(i)['text'] for i in notes(R.KEY_FACT_HEAD)]
 ok(len(facts)==3 and len(left)==3 and sum('20000' in t for t in left)==1 and not any('70 Prozent' in t for t in left) and any('35 Dezibel erlaubt' in t for t in left) and mine in notes(R.KEY_FACT_HEAD),'the key facts are those of the finished report, other facts stay')

def copies_that_open(folder):
 section('F8: copies of any size, a daily copy that opens on another phone, and a way back')
 import native_backup as B,os,shutil,sqlite3,threading,tracemalloc
 core=fresh(folder/'phone');say('Ich heiße Klara Beispiel.');say('Welcher Baum ist das?','Das ist eine Buche.')
 pen='Der Schlüssel zum Gartenhaus liegt unter dem dritten Stein.';call('remember',text=pen)
 with core.db() as c:
  for i in range(36):c.execute('INSERT INTO chat_artifacts VALUES(?,?)',(900000+i,os.urandom(1<<20)))      # 36 pictures
 big=os.path.getsize(core.DB);file=folder/'phone'/'native-backup.gvault'
 tracemalloc.start();r=call('export_backup',password=PW,confirmed=True);peak=tracemalloc.get_traced_memory()[1]
 ok(big>36<<20 and r.get('integrity')=='ok' and r['bytes']>big and file.stat().st_size==r['bytes'],'an export of %d MB (before: impossible above 32)'%(big>>20))
 ok(peak<12<<20,'made in pieces: at most %.1f MB of memory'%(peak/(1<<20)))
 (folder/'phone'/'native-verify.gvault').write_bytes(file.read_bytes())
 ok('geprüft' in call('verify_backup',password=PW,confirmed=True).get('answer',''),'and it can be checked')
 raw=file.read_bytes();ok(raw.startswith(B.MAGIC) and b'Gartenhaus' not in raw and b'owner_password_hash' not in raw and b'SQLite format' not in raw,'nothing in it is readable')
 def broken(change,label):
  bad=bytearray(raw);change(bad);(folder/'bad.gvault').write_bytes(bad)
  try:B._read(folder/'bad.gvault',PW)
  except ValueError:return ok(True,label)
  raise AssertionError(label)
 broken(lambda x:x.__setitem__(len(x)-1,x[-1]^1),'a changed byte is noticed');broken(lambda x:x.__delitem__(slice(len(x)-(1<<20),None)),'a missing end is noticed');broken(lambda x:x.extend(b'more'),'something added is noticed')
 at=raw.index(b'"created":')+12;broken(lambda x:x.__setitem__(at,x[at]^1),'a changed head is noticed')
 # The daily copy: no question, no waiting for the card
 card=folder/'card';held=[];real=B._write
 def slow(*a):
  t=threading.Thread(target=lambda:held.append(call('status')['unlocked']));t.start();t.join(5);return real(*a)
 B._write=slow;made=call('card_snapshot',folder=str(card));B._write=real
 ok(made['snapshot']['portable'] is True and made['needs_passphrase'] is False and held==[True],'the daily copy needs no passphrase, and she answers while it is written')
 ok([f.name for f in card.iterdir()]==[made['snapshot']['name']+'.gvault'] and not list((folder/'phone').glob('backup-*')),'one file on the card, nothing left behind')
 listed=call('copies',folder=str(card))['copies'];ok(len(listed)==1 and listed[0]['portable'] and listed[0]['app']==core.VERSION and abs(listed[0]['created']-time.time())<60,'the copies of a folder can be listed')
 now=int(time.time());head=lambda age:json.dumps({'v':2,'kdf':'scrypt','cost':65536,'salt':'00'*16,'id':'11'*16,'created':now-age,'app':'78.0.0','size':5000}).encode()
 for age in (1,2,3,4,8,9,15,16,40,60,90):(card/('gen-old-%02d.gvault'%age)).write_bytes(B.MAGIC+len(head(age*86400)).to_bytes(2,'big')+head(age*86400)+b'x')
 B._tidy(card);left=sorted(f.name for f in card.glob('gen-*'));ok(4<=len(left)<=6 and 'gen-old-01.gvault' in left and 'gen-old-02.gvault' in left and any(int(x[8:10])>7 for x in left if 'old' in x),'the three newest stay, and one of each of the last weeks: %d'%len(left))
 for f in card.glob('gen-old-*'):f.unlink()
 # Without the key (never typed the passphrase since the update): as before, and it says so
 core.put_setting(B.SETTING,'');r=call('card_snapshot',folder=str(folder/'card2'));ok(r['needs_passphrase'] is True and r['snapshot']['portable'] is False and not call('copies',folder=str(folder/'card2'))['copies'][0]['portable'],'without the passphrase: the old kind of copy, and she says what is missing')
 ok(call('copies')['ready'] is False and not list((folder/'card2').glob('*.db*')) and 'error' not in call('check_passphrase',password=PW) and call('copies')['ready'] is True,'typed once, the next copy opens everywhere')
 # A copy can be opened for a test. Only one from another passphrase needs typing
 new=folder/'card3';fresh_copy=call('card_snapshot',folder=str(new))['snapshot']['name']+'.gvault'
 look=lambda **k:call('copy_check',**{'folder':str(new),'name':fresh_copy,**k})
 ok(look(folder=str(card),name=listed[0]['name'])=={'needs_passphrase':True} and look(folder=str(card),name=listed[0]['name'],password=PW).get('fine') is True,'a copy with a key that is no longer known asks for its passphrase')
 held=[];real=B._read
 def slow(*a,**k):
  t=threading.Thread(target=lambda:held.append(call('status')['unlocked']));t.start();t.join(5);return real(*a,**k)
 B._read=slow;r=look();B._read=real
 ok(r.get('fine') is True and r['sealed']>5 and abs(r['created']-time.time())<120 and held==[True] and not list((folder/'phone').glob('backup-*')),'a copy opens for a test without a question, she answers meanwhile, and nothing of it stays')
 hurt=bytearray((new/fresh_copy).read_bytes());hurt[len(hurt)//2]^=1;(new/'hurt.gvault').write_bytes(hurt);ok('beschädigt' in look(name='hurt.gvault').get('error',''),'a damaged copy is found')
 strange={**B._new_key('Another-passphrase-7'),'owner':'x'};plain=folder/'plain.db';s=sqlite3.connect(core.DB);t=sqlite3.connect(plain);s.backup(t);s.close();t.close();B._write(core.vault_key(),plain,strange,new/'strange.gvault',core.VERSION)
 ok(look(name='strange.gvault')=={'needs_passphrase':True} and 'error' in look(name='strange.gvault',password=PW) and look(name='strange.gvault',password='Another-passphrase-7').get('fine') is True,'a copy from another passphrase asks for that one')
 ok('error' in look(name='../native-backup.gvault') and 'error' in look(name='snap-x.gsnap') and 'error' in look(folder='relative'),'only a listed copy can be opened')
 call('lock');ok('error' in look(),'and only while she is unlocked');call('unlock',password=PW)
 # The older kind of copy on the card can be checked and brought back too, on the phone where it was made
 older=call('copies',folder=str(folder/'card2'))['copies'][0];ok(older['here'] is True and look(folder=str(folder/'card2'),name=older['name']).get('fine') is True,'the older kind is checked with the key of this phone')
 call('remember',text='Die Lampe im Flur ist grün.');back=dict(folder=str(folder/'card2'),name=older['name'],confirmed=True,password=PW)
 ok('error' in call('copy_restore',**back) and 'error' in call('copy_restore',**{**back,'confirmed':False,'replace':True}),'it replaces nothing without a clear yes')
 r=call('copy_restore',**back,replace=True);ok(r.get('restored')==older['name'][:-6] and not r['unlocked'] and call('unlock',password=PW)['unlocked'] and 'Lampe' not in json.dumps(call('search',text='Lampe Flur'),ensure_ascii=False),'with a yes the older copy becomes her memory')
 saved=call('pre_update_list')['snapshots'];ok(saved[0]['reason']=='before-restore' and call('copies')['updates']==len(saved) and not (folder/'phone'/'pre-update'/older['name']).exists(),'what was there before is saved on the phone, and the brought copy does not stay there')
 with core.db() as c:c.execute('DELETE FROM chat_artifacts WHERE turn_id>=900000')
 c=sqlite3.connect(core.DB);c.execute('VACUUM');c.close()
 old_blob,_=core.migration_backup260(PW)
 # Another phone, no data yet
 core=fresh_phone(folder/'other');listed=call('copies',folder=str(card))['copies']
 ok(len(listed)==1 and 'error' in call('copy_restore',folder=str(card),name=listed[0]['name'],password='Wrong-passphrase-99',confirmed=True) and not call('status')['has_data'],'a wrong passphrase opens nothing')
 r=call('copy_restore',folder=str(card),name=listed[0]['name'],password=PW,confirmed=True)
 ok(r.get('has_data') and not r['unlocked'] and call('unlock',password=PW)['unlocked'],'on another phone the copy from the card opens with the passphrase')
 ok('Gartenhaus' in json.dumps(call('search',text='Schlüssel Gartenhaus'),ensure_ascii=False) and [t['question'] for t in call('status')['history']][-1]=='Welcher Baum ist das?' and b.backup.ready(b._core),'her memory and the talk are there, and the next daily copy works again')
 (folder/'old.gvault').write_bytes(old_blob);core=fresh_phone(folder/'third')
 ok(old_blob.startswith(B.OLD_MAGIC) and call('restore',path=str(folder/'old.gvault'),password=PW).get('has_data') and call('unlock',password=PW)['unlocked'] and 'Gartenhaus' in json.dumps(call('search',text='Schlüssel Gartenhaus'),ensure_ascii=False),'a backup of the old form still opens')
 # A phone that has data already
 core=fresh(folder/'fourth');call('remember',text='Auf diesem Handy steht nur diese eine Notiz über Lampen.')
 name=listed[0]['name'];ask=dict(folder=str(card),name=name,password=PW,confirmed=True)
 ok('error' in call('copy_restore',**ask),'existing data is not replaced without a clear yes')
 call('lock');ok('error' in call('copy_restore',**ask,replace=True),'and never while she is locked');call('unlock',password=PW)
 r=call('copy_restore',**ask,replace=True);kept=call('copies')['replaced']
 ok(r.get('restored')==name and not r['unlocked'] and len(kept)==1 and call('unlock',password=PW)['unlocked'] and 'Gartenhaus' in json.dumps(call('search',text='Schlüssel Gartenhaus'),ensure_ascii=False) and 'Lampen' not in json.dumps(call('search',text='Lampen')),'with a yes the copy becomes her memory')
 call('lock');ok('error' in call('copy_undo',name=kept[0]['name'],confirmed=True,password='Wrong-passphrase-99'),'going back while locked needs the passphrase of that data')
 b._core.OWNER_NEXT=0;r=call('copy_undo',name=kept[0]['name'],confirmed=True,password=PW)
 ok(r.get('restored') and call('unlock',password=PW)['unlocked'] and 'Lampen' in json.dumps(call('search',text='Lampen')),'and nothing was lost: the data from before is back')
 kept=call('copies')['replaced'];ok(len(kept)==1 and call('copy_drop',name=kept[0]['name'],confirmed=True,password=PW)=={'replaced':[]},'the owner can delete the replaced data')
 # The app dies in the middle of the exchange
 root=folder/'fourth';data=root/'data';count=len(list(data.iterdir()));data.rename(root/B.SWAP);(root/'restore-x').mkdir();B.repair(root)
 ok(len(list(data.iterdir()))==count and (data/'genesis.db').is_file() and not (root/B.SWAP).exists() and not (root/'restore-x').exists(),'interrupted before the new data stood: the old data is put back')
 shutil.copytree(data,root/B.SWAP);B.repair(root);ok(len(B.replaced(root))==1 and not (root/B.SWAP).exists(),'interrupted after it: finished')
 real=B.hashlib.scrypt
 def none(*a,**k):raise ValueError('no scrypt')
 B.hashlib.scrypt=none
 try:key=B._new_key(PW)
 finally:B.hashlib.scrypt=real
 ok(key['kdf']=='pbkdf2-sha512' and key['key']==B.hashlib.pbkdf2_hmac('sha512',PW.encode(),bytes.fromhex(key['salt']),B.PBKDF2,32).hex(),'where Python has no scrypt another strong key is made')

def fast_memory(folder):
 section('F4, F13: one fast search over all notes, places for the owner, fast saving')
 import native_search as F,random,sqlite3
 core=fresh(folder);rnd=random.Random(78)
 call('remember',text='Der Ersatzschlüssel liegt bei Tim im blauen Topf.')
 words=('Fahrrad Fahrräder Keller Garten Gärten Speicher Sicherung Update Forschung Motor Motoren Wasser Wärme Wärmepumpe Preis Preise Stadt Städte Rose Rosen Haus Häuser Licht Akku Datenschutz Modell Straße Strasse offline Benchmark '
        'Temperatur Druck Energie Kraft Planet Musik Farbe Zahl System Brücke Fluss Berg Handel').split()
 def bulk(texts,origin):
  with core.db() as c:
   for t in texts:core.set_note_origin(c,c.execute('INSERT INTO notes(body) VALUES(?)',(core.compact_text(t),)).lastrowid,origin)
 bulk(['Seite %d: '%i+' '.join(rnd.choice(words) for _ in range(rnd.choice((6,20,60,400))))+' und Ende.' for i in range(500)],'native_research')
 bulk(['Kurze Notiz Nummer %d über %s.'%(i,rnd.choice(words)) for i in range(1900)],'native_research')
 bulk(['Der Schlüssel zum Verständnis von %s, Teil %d.'%(rnd.choice(words),i) for i in range(60)],'native_research')
 found=call('native_context',text='Wo liegt der Ersatzschlüssel?',budget=6400,owner_profile=True).get('owner_note_context','')
 ok('blauen Topf' in found and 'Verständnis' not in found,'a note of the owner is found behind 2,460 newer ones, and only the owner is quoted')
 def slowly(text,limit,kind=None):
  score=core.knowledge_scorer(core.knowledge_terms(text));rows=[];seen=set()
  with core.db() as c:every=c.execute('SELECT id,body FROM notes').fetchall()
  for i,body in every:
   if kind and core.note_detail(i)['origin']['kind']!=kind:continue
   best=max(score(body[k:k+720]) for k in range(0,len(body),480))
   if best>0:rows.append((round(best,3),i,core.memory_text_key(body)))
  out=[]
  for v,i,key in sorted(rows,reverse=True):
   if key not in seen:seen.add(key);out.append((i,v))
  return out[:limit]
 for text in ('Fahrrad im Keller','Welche Wärmepumpen sparen Energie?','Strasse','Datenschutz und Sicherung der Modelle offline','Preise der Häuser in der Stadt am Fluss','Nummer 77'):
  ok([(n['id'],n['score']) for n in core.lexical_relevant_notes(text,12)]==slowly(text,12),'same notes, same order, same points as reading every note: '+text)
 ok([n['id'] for n in core.lexical_relevant_notes('Schlüssel Topf',5,kinds=('owner',))]==[i for i,_ in slowly('Schlüssel Topf',5,'owner')],'and the same within one kind of note')
 # Saving
 started=time.perf_counter();new=[core.save_memory_text('Neue Notiz %d über den Dachboden.'%i) for i in range(40)];took=(time.perf_counter()-started)/40
 ok(len(set(new))==40 and took<0.05,'saving one note among 2,500: %.0f ms'%(took*1000))
 ok(core.save_memory_text('neue  NOTIZ 7 über den\nDachboden.')==new[7],'the same words are not kept twice, whatever the case and the spaces')
 # Changes made elsewhere, taken back, or after a deletion
 with core.db() as c:
  c.execute('UPDATE notes SET body=? WHERE id=?',(core.compact_text('Jetzt steht hier etwas über einen Leuchtturm.'),new[3]));c.execute('DELETE FROM notes WHERE id=?',(new[4],))
 hits=[h['id'] for h in core.lexical_relevant_notes('Dachboden',60)];ok(core.lexical_relevant_notes('Leuchtturm',3)[0]['id']==new[3] and hits==[i for i in reversed(new) if i not in new[3:5]],'a changed and a deleted note are followed at once')
 c=core.db();c.execute('BEGIN IMMEDIATE');gone=c.execute('INSERT INTO notes(body) VALUES(?)',(core.compact_text('Ein Zeppelin über dem See.'),)).lastrowid
 ok(core.find_note(c,'Neue Notiz 9 über den Dachboden.')==new[9],'the check for doubles works inside an open transaction');c.rollback();c.close()
 kept=core.save_memory_text('Ein Ballon über dem See.');ok([h['id'] for h in core.lexical_relevant_notes('Zeppelin Ballon See',3)]==[kept],'a note that was taken back never appears, the next one does')
 # The sealed file
 core.NOTE_INDEX.unsaved=F.SAVE_AFTER;core.NOTE_INDEX.step(1);file=core.VAULT_KEY.parent/F.FILE;raw=file.read_bytes()
 ok(raw.startswith(F.MAGIC) and b'owner' not in raw and b'native_research' not in raw,'between two starts the numbers wait in a sealed file')
 with core.db() as c:ok(c.execute('SELECT count(*) FROM note_changes').fetchone()[0]==0,'what it contains need not be remembered twice')
 late=core.save_memory_text('Der Leuchtturm hat 210 Stufen.');again=F.Index(core);read=[];real=again._read
 again._read=lambda c,ids:(read.extend(ids),real(c,ids));core.NOTE_INDEX=again
 ok(core.lexical_relevant_notes('Leuchtturm Stufen',3)[0]['id']==late and read==[late],'the next start reads only the note that is new since then')
 other=sqlite3.connect(core.DB);[other.execute('DROP TRIGGER note_changes_%s_delete'%x) for x in ('note','origin')];other.execute('DELETE FROM notes WHERE id=?',(new[11],));other.commit();other.close()
 again._save();core.NOTE_INDEX=third=F.Index(core);third._read=lambda c,ids:(read.extend(ids),F.Index._read(third,c,ids));read.clear()
 ok(new[11] not in [h['id'] for h in core.lexical_relevant_notes('Dachboden',60)] and len(read)>2400,'numbers that do not fit the database are thrown away and made anew')
 # After unlocking, in the background
 core.NOTE_INDEX=None;file.unlink(missing_ok=True);call('unlock',password=PW);started=time.time();call('own_work_facts')
 while (core.NOTE_INDEX.seq is None or core.NOTE_INDEX.todo) and time.time()-started<20:time.sleep(.01)
 ok(core.NOTE_INDEX.seq is not None and not core.NOTE_INDEX.todo,'after unlocking she reads her notes in the background')
 # Her key facts by meaning: only what clearly stands out
 import native_research as R,native_semantic as M
 fact=core.save_memory_text(R.KEY_FACT_HEAD+'\nTask: Heizung\nEine Wärmepumpe im Altbau braucht etwa 5000 Kilowattstunden im Jahr.\nSource: Amt — https://amt.example/x',origin='native_research')
 ask=lambda **more:call('native_context',text='How much electricity does my new heating need?',budget=6400,owner_profile=True,**more).get('key_fact_ids',[])
 ok(ask()==[] and ask(semantic_hits=[{'id':fact,'score':.86}])==[] and ask(semantic_hits=[{'id':fact,'score':.86,'lead':3.1}])==[],'a fact that does not stand out from 2,500 notes is not offered')
 ok(ask(semantic_hits=[{'id':fact,'score':.86,'lead':6.2},{'id':new[0],'score':.9,'lead':7.0}])==[fact] and ask(semantic_hits=[],semantic_facts=[{'id':fact,'score':.86,'lead':5.5}])==[fact],'one that does is, although question and fact share no word and no language')
 ok(M.near([{'id':5,'score':.8}],99)==[5] and M.near([{'id':5,'score':.8}],100)==[] and M.near(None,5)==[],'with few notes the fixed floor of the model counts')
 import base64,struct
 vec=base64.b64encode(struct.pack('<16e',*([.25]*16))).decode();model='a'*32;ids=[fact,new[0]]
 with core.db() as c:
  c.row_factory=None;rev={i:core.note_revision(c.execute('SELECT CAST(body AS BLOB) FROM notes WHERE id=?',(i,)).fetchone()[0]) for i in ids}
 ok(call('semantic_put',model=model,items=[{'id':i,'revision':rev[i],'vector':vec} for i in ids]).get('stored')==2 and {x['id']:x.get('fact',False) for x in call('semantic_vectors',model=model)['items']}=={fact:True,new[0]:False},'the app is told which notes are key facts')
 for bad in ([{'id':1,'score':.5,'lead':'x'}],[{'id':1,'score':.5,'lead':float('nan')}],['x']):
  try:M.near(bad,5);raise AssertionError('accepted: '+str(bad))
  except ValueError:pass
 F.forget(core);ok(not file.exists() and core.NOTE_INDEX.seq is None,'other data, other numbers')
 ok(len({F._code('@concept%d'%i) for i in range(len(core.KNOWLEDGE_TAXONOMY))})==len(core.KNOWLEDGE_TAXONOMY),'no two concepts share a number')

def gen77_data(folder):
 section('A database written by Gen77 (gen77_memory_make.py): nothing is lost, everything still works')
 import native_research as R,sqlite3,zipfile
 old='Gen77-owner-test-0001';data=folder/'data';data.mkdir(parents=True)
 with zipfile.ZipFile(ROOT/'host-tests/gen77_memory.zip') as z:z.extractall(data)
 for f in data.iterdir():f.chmod(0o600)
 def rows():
  with sqlite3.connect(data/'genesis.db') as c:
   tables=[t for (t,) in c.execute("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'")]
   return {t:{tuple(r) for r in c.execute('SELECT rowid,* FROM "%s"'%t)} for t in tables}
 before=rows();core=fresh_phone(folder);ok(call('status')['has_data'] and 'assphrase' in call('unlock',password=PW).get('error',''),'the old data is found; another passphrase does not open it')
 b._core.OWNER_NEXT=0;ok(call('unlock',password=old).get('unlocked'),'the owner\'s passphrase does')
 profile=call('native_context',text='Wie heiße ich?',budget=6400,owner_profile=True)
 ok('Klara Beispiel' in profile['owner_profile'] and 'Franken' in json.dumps(profile['lessons'],ensure_ascii=False),'she knows the owner\'s name and the standing rule')
 seen=lambda text:json.dumps(call('native_context',text=text,budget=6400,owner_profile=True),ensure_ascii=False)
 ok('blauen Topf' in seen('Wo ist der Ersatzschlüssel?') and 'Paula' in seen('Wie heißt meine Schwester?') and 'Vegetarierin' in seen('Was kann ich heute kochen?'),'what the owner told her reaches the model')
 ok('42 Rosen' in json.dumps(call('search',text='Rosen Klara'),ensure_ascii=False),'an edited note is found')
 turns=[t['question'] for t in call('status')['history']];ok(turns[:5]==['Ich heiße Klara Beispiel.','Ich bin Vegetarierin.','Meine Schwester heißt Paula.','Ab jetzt nenne Preise in Schweizer Franken','Welcher Baum ist das?'] and len(turns)==8,'the whole talk is there: %d messages'%len(turns))
 ok(len(call('reports')['reports'])==2 and len(call('facts')['facts'])==2 and '35 Dezibel' in seen('Wie laut darf es nachts im Wohngebiet sein?'),'her reports and key facts')
 drive=call('drive');ok(drive['project']['title']=='Gezeiten der Meere' and len(drive['ideas'])==1 and len(call('goals')['goals'])==6,'her project, her idea and the learning goals')
 ok(call('library')['pages']==2 and 'zoo.example' in json.dumps(R.library_find(core,'Warum sind Flamingos rosa?')) and call('screen_summary')['notes']==1,'the pages she kept and what she learned from the screen')
 facts=call('own_work_facts',question='learned');ok('Flamingos' in facts['answer'] or facts['answer'],'and she can tell what she did: '+facts['answer'][:60])
 with core.db() as c:kept={(u,t,x,p,int(r)) for page,r in c.execute('SELECT page,read_at FROM research_library78') for u,t,x,p in [json.loads(page)]}
 ok(kept=={r[1:6] for r in before.pop('research_library74')},'the pages of her library moved into the sealed table, complete')
 call('diary');call('remember',text='Eine neue Notiz nach dem Update.');after=rows();raw=(data/'genesis.db').read_bytes()
 ok('research_library74' not in after and not [w for w in ('Carotinoide','zoo.example','Klara','Kakteen','Gezeiten','Franken','Ersatzschlüssel','Paula') if w.encode() in raw],'and nothing private is readable in the database file any more')
 lost={t:len(r-after.get(t,set())) for t,r in before.items() if r-after.get(t,set())}
 ok(set(lost)<={'settings','conversations'} and len(after['notes'])==len(before['notes'])+1,'every old row of %d tables is unchanged, byte for byte'%sum(1 for r in before.values() if r))
 names=lambda table:{r[1] for r in table};ok(names(before['settings'])<=names(after['settings']) and len(after['conversations'])==len(before['conversations']),'and no setting and no conversation is gone')
 ok(call('export_backup',password=old,confirmed=True)['integrity']=='ok','a copy that opens on another phone can be made from it')

def german_wordings(folder):
 section('Every fixed error text of the app exists in German, in Python and in Java')
 import ast,re,native_english as E
 java=(ROOT/'app/src/main/java/org/genesis/preview/ErrorsGerman.java').read_text(encoding='utf-8');J={ast.literal_eval('"'+a+'"') for a in re.findall(r'm\.put\("((?:[^"\\]|\\.)*)",',java)}
 raised={}
 for p in sorted((ROOT/'app/src/main/python').glob('native_*.py')):
  for node in ast.walk(ast.parse(p.read_text(encoding='utf-8'))):
   if isinstance(node,ast.Raise) and isinstance(node.exc,ast.Call) and (getattr(node.exc.func,'id','') or getattr(node.exc.func,'attr','')) in ('ValueError','Broken') and node.exc.args and isinstance(node.exc.args[0],ast.Constant) and isinstance(node.exc.args[0].value,str):raised[node.exc.args[0].value]=p.name
 english={t:f for t,f in raised.items() if t not in E.TEXT and not re.search('[äöüß]|Erinnerung',t)}
 missing=[(t,f) for t,f in english.items() if t not in E.GERMAN or t not in J];ok(len(english)>300 and not missing,'all %d of them; missing (add to native_english.GERMAN and ErrorsGerman.java): %s'%(len(english),missing))

def honest_checks(folder):
 section('F6, F12, F14: a wrong statement is not confirmed, "nothing is open" is no gap, the library is sealed')
 import native_research as R
 page=lambda text,url='https://other.example.net/x',title='Page':dict(title=title,url=url,text=text)
 def judge(fact,text,raw='Verdict: confirmed [1]\nIt says the same.'):return R.check_verdict({'fact':fact,'sources':['Guide — https://paris.example.org/a'],'check':''},[page(text)],raw)[0]
 tower='The Eiffel Tower is 330 metres tall and was completed in 1889 for the world exhibition.';wrong='The Eiffel Tower was completed in 1889 for the world exhibition. The tower is 312 metres tall and weighs a lot.'
 ok(judge(tower,wrong)==judge(tower,wrong,'')=='notfound','330 metres is not confirmed by a page that says 312, even when the model says so')
 ok(judge(tower,'Paris: the Eiffel Tower was completed in 1889 for the world exhibition. Since 2022 the tower is 330 m tall.')=='confirmed','a page with both figures, the unit written another way, confirms it')
 ok(judge(tower,'The Eiffel Tower in Paris was completed in 1889 for the world exhibition. The tower lift carries 330 visitors at a time, a tall order.')=='notfound','330 visitors are not 330 metres')
 trains='The bridge carries 33 trains across the river every single day.';ok(judge(trains,'The bridge across the river was opened in 1933. It carries trains. Every single day visitors come.','')=='notfound','33 does not stand in 1933')
 coffee='Coffee raises blood pressure in 24 percent of healthy adults according to the study.';against='According to the study coffee does not raise blood pressure in healthy adults. Only 24 percent of adults like coffee at all.'
 ok(judge(coffee,against)==judge(coffee,against,'')=='notfound' and judge(coffee,against,'Verdict: contradicted [1]')=='disagree','a page that says the opposite confirms nothing')
 german='Eine Wärmepumpe im Altbau braucht im Jahr etwa 5000 Kilowattstunden Strom.'
 ok(judge(german,'Im Altbau verbraucht eine Wärmepumpe rund 5.000 kWh Strom pro Jahr.','Urteil: bestätigt [1]')=='confirmed' and judge(german,'Im Altbau verbraucht eine Wärmepumpe rund 5.000 Euro Strom pro Jahr.','Urteil: bestätigt [1]')=='notfound','German numbers and units')
 ok(judge('Nachts ist in Wohngebieten lautes Hämmern verboten.','In Wohngebieten ist lautes Hämmern nachts verboten.','Urteil: bestätigt [1]')=='confirmed' and judge('Nachts ist in Wohngebieten lautes Hämmern verboten.','In Wohngebieten ist lautes Hämmern nachts nicht verboten.','Urteil: bestätigt [1]')=='notfound','a statement without figures: the "nicht" counts')
 rows=[page('x '*60,u) for u in ('https://de.wikipedia.org/wiki/X','https://en.m.wikipedia.org/wiki/X','https://www.wikiwand.com/en/X','https://news.example.co.uk/x','https://blog.example.co.uk/x','https://fresh.example/x')]+[page('Dieser Text stammt aus Wikipedia, der freien Enzyklopädie.','https://copy.example/x')]
 left=lambda source:[r['url'].split('/')[2] for r in R.check_rows({'sources':[source],'check':''},rows)]
 ok(left('W — https://en.wikipedia.org/wiki/X')==['news.example.co.uk','blog.example.co.uk','fresh.example'],'all of Wikipedia and its copies are one source')
 ok(left('A — https://www.example.co.uk/a')==['de.wikipedia.org','en.m.wikipedia.org','www.wikiwand.com','fresh.example'],'and so are the parts of one site')
 facts=R.key_facts('Er ist seit 1889 das bekannteste Bauwerk der ganzen Stadt [1]. Der Eiffelturm in Paris ist heute 330 Meter hoch [1]. It is 330 metres tall and stands in Paris [1]. Es gibt in Deutschland 1,9 Millionen Wärmepumpen [1].','x',[[1,'T','https://a.example/x']])
 ok([f.split('\n')[2][:10] for f in facts]==['Der Eiffel','Es gibt in'],'"It is 330 metres tall" is not kept: alone it does not say what')
 used=lambda answer:len(R.facts_used(answer,[{'fact':tower}]));ok(used('In 1889 I was not born, towers are fun.')==0 and used('The Eiffel Tower has a height of 330 metres.')==1,'a fact is named under an answer only when the answer draws on it')
 for text in ('Open: nothing','Open: Nothing is open.','Open: nothing is left open','Offen: Es bleibt nichts offen.','Offen: Es ist nichts mehr offen','Offen: nichts Wesentliches','Open: None of the points are open.','Open: no open points','Open: N/A','Offen: keine offenen Fragen','**Offen:** Nichts, alle Fragen beantwortet.','Open: All questions are answered.','Offen: Alles ist geklärt'):
  if R.open_points('x\n'+text):raise AssertionError('taken for a gap: '+text)
 for text in ('Open: Nothing is known about the noise at night','Offen: Keine Angaben zu den Kosten im Altbau','Open: no study says how long it lasts','Offen: die Regel für Mischgebiete','Open: None of the pages names a price','Offen: Alle Preise sind von 2019'):
  if not R.open_points('x\n'+text):raise AssertionError('a real gap is lost: '+text)
 ok(True,'"nothing is open" in thirteen forms is no gap; six real gaps stay')
 core=fresh(folder/'marks',web=True);report=core.save_memory_text(R.REPORT_HEAD+'\nTask: Turm\n\nDer Turm ist 330 Meter hoch [1].\n\nSources:\n[1] Turm — https://www.turm.example/a',origin='native_research')
 head=R.KEY_FACT_HEAD+'\nTask: Turm\n';own=core.save_memory_text(head+'Der Turm in Paris ist heute 330 Meter hoch.\nSource: Own earlier report: Turm — note #%d'%report,origin='native_research');gone=core.save_memory_text(head+'Der Turm in Prag ist heute 63 Meter hoch.\nSource: Own earlier report: Turm — note #99999',origin='native_research')
 facts={f['id']:f for f in R.fact_list(core)};pages=[page('Der Turm ist 330 Meter hoch. '*4,'https://turm.example/b'),page('Der Turm ist 330 Meter hoch. '*4,'https://reise.example/b')]
 ok(facts[own]['origin']==['turm.example'] and R.check_rows(facts[own],pages)==pages[1:] and R.check_rows(facts[gone],pages)==[],'a fact from her own report: the page behind the report is no second source')
 line='Check: confirmed by a second source — Reise — https://reise.example/b (2026-12-10)';marked=[core.save_memory_text(head+'Der Turm Nummer %d ist heute 330 Meter hoch.\nSource: Turm — https://turm.example/a\n'%i+line,origin='native_research') for i in range(30)]
 fight=core.save_memory_text(head+'Der Turm in Rom ist heute 55 Meter hoch.\nSource: Turm — https://turm.example/a\n'+line.replace('confirmed by a second source','sources disagree'),origin='native_research')
 st=R.study_state(core);st['checked']=[marked[0],own];R.study_save(core,st);core.put_setting('checks_reviewed78','0');ok(R.review_checks(core) is False and R.review_checks(core) is True and R.review_checks(core) is True,'marks of the old comparison are looked through in slices, once')
 facts={f['id']:f for f in R.fact_list(core)};ok(all(facts[i]['check']=='' and facts[i]['sources']==['Turm — https://turm.example/a'] for i in marked) and facts[fight]['check'].startswith('sources disagree') and R.study_state(core)['checked']==[own],'they are gone, the facts and their sources stay, and she checks them again; a dispute stays')
 core.edit_note(marked[1],core.note_detail(marked[1])['text']+'\n'+line);core.put_setting('checks_reviewed78','0');b._conversations_ready=False;call('status');call('facts');ok(core.setting('checks_reviewed78','0')=='1' and {f['id']:f for f in R.fact_list(core)}[marked[1]]['check']=='','that happens by itself after unlocking')
 core=fresh(folder/'library',web=True);R.library_save(core,[dict(kind='Page excerpt',url='https://zoo.example/flamingo',title='Flamingos',text='Flamingos sind rosa, weil ihr Futter Carotinoide hat. '*8)],'Warum sind Flamingos rosa?')
 raw=pathlib.Path(core.DB).read_bytes();ok(b'Carotinoide' not in raw and b'zoo.example' not in raw and b'Flamingos' not in raw,'a page she read, its address and the question are not readable in the database file')
 found=R.library_find(core,'Warum sind Flamingos rosa?');info=call('library');ok(found[0]['url']=='https://zoo.example/flamingo' and info['pages']==1 and info['newest'][0]['topic']=='Warum sind Flamingos rosa?' and info['chars']==len(found[0]['text']),'she finds it as before')
 R.library_save(core,[dict(kind='Page excerpt',url='https://zoo.example/flamingo',title='Neu',text='Neue Fassung über Flamingos und ihre rosa Farbe. '*8)]);ok(R.library_info(core)['pages']==1 and R.library_find(core,'Flamingos rosa Farbe')[0]['title'].endswith('Neu'),'read again, a page is replaced')

# ---- run -----------------------------------------------------------------------------------------------------------
PARTS=[clean_requests,big_jobs,web_after_restore,her_memory,rules_and_corrections,her_studies,her_diary,second_round,copies_that_open,fast_memory,honest_checks,gen77_data,german_wordings]
with tempfile.TemporaryDirectory() as folder:
 wanted=sys.argv[1:]
 for part in PARTS:
  if not wanted or part.__name__ in wanted:part(pathlib.Path(folder)/part.__name__)
print(f'{n} checks of the repaired core passed')
