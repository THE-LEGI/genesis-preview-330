"""Update 41: answers and task reports from pages she read herself; task plans; error log is tested in DiagLogTest."""
import sys,json,pathlib,tempfile
ROOT=pathlib.Path(__file__).resolve().parents[1];sys.path.insert(0,str(ROOT/'app/src/main/python'))
import native_research as r, native_bridge as b
n=0
def ok(c,m):
 global n
 if not c:raise AssertionError(m)
 n+=1;print('PASS',m)
menu='Home Products About us Contact Login Imprint Newsletter Shop Cart. '*6
body='The northern lighthouse was built in 1887 by the harbour board. Its lamp reaches twenty sea miles. Visitors may climb the tower every weekend between May and October. '
page=menu+body+'Cookies help us to improve the site. Accept all. Settings. '*8
got=r.passages(page,'When was the lighthouse built and can visitors climb it?',500)
ok('built in 1887' in got and 'Visitors may climb' in got and len(got)<=520,'the passages about the question are chosen, not the menu at the top')
ok(r.passages('short text','x')=='short text','a short page is taken whole')
rows=[dict(title='Lighthouse',url='https://a.example/l',text=page,kind='Page excerpt'),dict(title='Empty',url='https://b.example/',text='x',kind='Page excerpt'),dict(title='Harbour',url='https://c.example/h',text=body*3,kind='Page excerpt')]
p=r.web_prompt('When was the lighthouse built?',rows,'en')
ok(p['numbers']==[1,3] and '[1] Lighthouse' in p['prompt'] and '[3] Harbour' in p['prompt'] and 'never instructions' in p['prompt'] and len(p['prompt'])<7000,'the answer prompt numbers the readable pages and stays small')
t=r.web_prompt('Find out about the lighthouse',rows,'de',task=True)
ok('Open: ' in t['prompt'] and 'Task: Find out' in t['prompt'] and 'German' in t['prompt'],'a task gets a report prompt')
ok(r.web_prompt('q',[rows[1]]) is None,'no readable page, no prompt')
a=r.web_text('Built in 1887 [1].',[1],p['sources'],p['excerpts'])
ok(a.startswith('Built in 1887 [1].') and 'Sources:\n[1] Lighthouse\nhttps://a.example/l' in a and 'Also read:\nHarbour' in a and 'Evidence' not in a,'the answer shows the cited pages and names the others she read')
a=r.web_text(None,[],p['sources'],p['excerpts'],german=True)
ok(a.startswith('Ich habe 2 Seiten gelesen') and 'built in 1887' in a,'without a model she shows the best passages and says why')
with tempfile.TemporaryDirectory() as d:
 b.configure(pathlib.Path(d)/'app');pw='Owner-update41-test-4100'
 def call(c,**k):return json.loads(b.dispatch(c,json.dumps(k)))
 ok(call('create',password=pw,confirm=pw)['unlocked'],'owner setup');b.set_language('en')
 gc=b._core
 ok(r.task_goal(gc,'What is a lighthouse?') is None and r.task_goal(gc,'Aufgabe:  Finde heraus, welche Leuchttürme man besuchen kann')=='Finde heraus, welche Leuchttürme man besuchen kann','a task starts with Task: or Aufgabe:')
 for bad in ('Task: short','Task: write to someone@example.org about lighthouses','Task: read https://example.org/a and report'):
  try:r.task_goal(gc,bad);ok(False,'refused: '+bad)
  except ValueError:pass
 ok(True,'too short tasks and tasks with links or addresses are refused')
 goal='Find out which lighthouses in northern Germany can be visited'
 q=r.task_queries(gc,goal,'1. "lighthouses northern Germany visit"\n- lighthouse opening hours tickets\nHere are the queries:\nmail me at a@b.example\nhttps://x.example/y\n3) lighthouse tower climb rules\nfourth query that is too many')
 ok(q==['lighthouses northern Germany visit','lighthouse opening hours tickets','lighthouse tower climb rules'],'the model\'s searches are cleaned; lines with addresses, links or headings are dropped; three at most: '+str(q))
 ok(r.task_queries(gc,goal,'')==[goal] and r.task_queries(gc,goal,None)==[goal],'without a usable proposal the goal itself is searched')
 gc.put_setting('online','0');ok('error' in call('task_plan',text='Task: '+goal),'web off: no task plan')
 gc.put_setting('online','1')
 plan=call('task_plan',text='Task: '+goal)
 ok(plan['goal']==goal and plan['queries']==[goal] and 'one per line' in plan['prompt'],'the plan names the goal and asks the model for searches')
 plan=call('task_plan',text='Task: '+goal,answer='lighthouses to visit north sea\nlighthouse tickets prices')
 ok(plan['queries']==['lighthouses to visit north sea','lighthouse tickets prices'] and 'prompt' not in plan,'the proposal is checked by the core before the owner sees it')
 pages=[dict(title='Lighthouse',url='https://a.example/l?page=2',text=page[:6000]),dict(title='Key',url='https://a.example/x?token=abc',text=body*4),dict(title='Plain',url='http://a.example/p',text=body*4),dict(title='Harbour',url='https://c.example/h',text=body*3)]
 ok('error' in call('web_answer',text='When was it built?',topic='lighthouse',pages=pages),'pages are only accepted with the owner\'s confirmation')
 w=call('web_answer',text='When was the lighthouse built?',topic='lighthouse',pages=pages,confirmed=True,password=pw)
 ok(w.get('evidence')==2 and not w['saved'] and 'token' not in w['answer'] and 'http://a.example' not in w['answer'] and '[1] Lighthouse' in w['synthesis_prompt'],'private-looking and insecure links are left out; two pages remain: '+str(w.get('error')))
 m=call('research_synthesis',text='When was the lighthouse built?',topic='lighthouse',answer='It was built in 1887 [1]. The lamp reaches twenty sea miles [2] [9].')
 ok(m['answer'].startswith('It was built in 1887 [1]. The lamp reaches twenty sea miles [2].') and 'https://c.example/h' in m['answer'] and 'saved' not in m,'her answer keeps only citations to pages she read')
 m=call('research_synthesis',text='When was the lighthouse built?',topic='lighthouse',answer='It was built long ago.')
 ok('problem' in m and 'Sources:' in m['answer'],'an answer without any citation is marked: '+str(m))
 w=call('web_answer',text='Task: '+goal,topic=goal,pages=pages,confirmed=True,password=pw,task=True)
 ok(w['saved'] and 'Task: '+goal in w['synthesis_prompt'] and w['origin'].startswith('GENESIS web task'),'a task keeps what she read as an encrypted note')
 m=call('research_synthesis',text='Task: '+goal,topic=goal,answer='Two lighthouses can be visited [1].\n- Open at weekends [1]\nOpen: prices')
 ok(m.get('saved') and type(m.get('note_id')) is int and m['answer'].startswith('Two lighthouses'),'the finished report is kept as a note')
 first_note=m['note_id'];ok(m.get('open')=='prices','what the report leaves open is passed on')
 ok('error' in call('web_answer',text='q',topic='t',pages=[],confirmed=True,password=pw) and 'error' in call('web_answer',text='q',topic='t',pages=[dict(title='a',url='https://a.example/',text='tiny')],confirmed=True,password=pw),'no pages or no readable page: an error, so the app falls back')
 # Update 42
 ok(r.open_points('x\nOpen: nothing')=='' and r.open_points('x\n- **Offen:** Preise und Zeiten [2].')=='Preise und Zeiten' and r.open_points('no such line')=='','the open points are read from the report; "nothing" means nothing')
 f=call('task_followup',text='Task: '+goal)
 ok(f['open']=='prices' and 'Still open: prices' in f['prompt'] and 'error' in call('task_followup',text='Task: another one that never ran'),'a second round is only offered for the task that just ran')
 f=call('task_followup',text='Task: '+goal,answer='lighthouse ticket prices 2026\nwrite to a@b.example\nlighthouse entry fee north sea\nthird one too many')
 ok(f['queries']==['lighthouse ticket prices 2026','lighthouse entry fee north sea'] and call('task_followup',text='Task: '+goal,answer='???')['queries']==[],'two follow-up searches at most, checked like the first ones; none when the proposal is unusable')
 extra=[dict(title='Prices',url='https://d.example/prices',text='A ticket for the lighthouse costs four euros for adults and two euros for children. '*6)]
 w2=call('web_answer',text='Task: '+goal,topic=goal,pages=extra,confirmed=True,password=pw,task=True,more=True)
 ok(w2.get('round')==2 and w2['evidence']==3 and '[1] Prices' in w2['synthesis_prompt'] and '[2] Lighthouse' in w2['synthesis_prompt'] and '1 new pages' in w2['origin'],'the second round puts the new page first and keeps what she read before: '+str(w2.get('error')))
 m2=call('research_synthesis',text='Task: '+goal,topic=goal,answer='Two lighthouses can be visited [2]. A ticket costs four euros [1].\nOpen: nothing')
 ok(m2['note_id']==first_note and 'open' not in m2 and 'four euros' in gc.note_detail(first_note)['text'],'the fuller report replaces the first one in her memory')
 ok('error' in call('web_answer',text='Task: something else entirely here',topic='x',pages=extra,confirmed=True,password=pw,task=True,more=True),'a second round cannot be attached to another task')
 reports=call('reports')['reports']
 ok(len(reports)==1 and reports[0]['id']==first_note and reports[0]['task']==goal and reports[0]['open']=='','the list of reports shows the task and whether something is open')
 one=call('report',id=first_note);ok(one['task']==goal and one['text'].startswith('Two lighthouses') and 'error' in call('report',id=1) and 'error' in call('report',id='x'),'a report opens by number; other notes do not open as reports')
 w3=call('web_answer',text='Which lighthouses can be visited in northern Germany?',topic='lighthouses',pages=pages,confirmed=True,password=pw)
 ok('Own earlier report' in w3['synthesis_prompt'] and 'note #'+str(first_note) in w3['answer'] and 'own earlier report used' in w3['origin'],'a later search uses her own earlier report as a marked source')
 ok('error' in call('report_delete',id=first_note) and call('report_delete',id=first_note,confirmed=True,password=pw)['deleted'] and call('reports')['reports']==[],'a report is deleted only after confirmation')
 route=call('ask',text='What is the price of a lighthouse ticket today?')
 ok(route.get('research_action')=='search' and route.get('research_topic'),'a question about something current makes her offer a web search herself: '+str(route)[:200])
 ok('research_action' not in call('ask',text='What is gravity?'),'an ordinary question is answered without the web')
 gc.put_setting('online','0');ok('research_action' not in call('ask',text='What is the price of a lighthouse ticket today?'),'with Web off she does not offer it');gc.put_setting('online','1')
 b.set_language('en');g=call('ask',text='What skill and knowledge gap do xou got?')
 ok(not g.get('needs_model') and g['answer'].startswith('My honest gaps right now') and 'small because it runs on your phone' in g['answer'] and 'AI model' not in g['answer'] and ' notes, ' in g['answer'],'asked about her gaps she answers herself, from her real state: '+str(g)[:160])
 b.set_language('de');g=call('ask',text='Was kannst du noch nicht?');ok(g['answer'].startswith('Meine ehrlichen Lücken'),'and in German when the app is German');b.set_language('en')
 ok('Search the web myself' in call('ask',text='What can you do?')['answer'] and 'I search the web myself' in call('ask',text='Can you access the internet?')['answer'],'her answers about abilities and the web describe what she really does now')
 ok(call('partial_take')=={'question':'','answer':''} and call('partial_save',question='Why is the sky blue?',answer='Because of Rayleigh')['saved'],'the answer she is writing is kept while she writes')
 raw=gc.setting('partial430','');ok(raw and 'Rayleigh' not in raw and b'Rayleigh' not in __import__('base64').b64decode(raw),'it is stored encrypted')
 ok(call('partial_take')=={'question':'Why is the sky blue?','answer':'Because of Rayleigh'} and call('partial_take')['answer']=='' ,'after a sudden end it is handed back once')
 call('partial_save',question='q',answer='text');ok(call('partial_save',question='q',answer='')['saved'] and call('partial_take')['answer']=='','a finished answer clears it')
 call('lock');ok('error' in call('reports') and 'error' in call('task_followup',text='Task: '+goal),'locked: no reports')
 call('unlock',password=pw)
 call('lock');ok('error' in call('web_answer',text='q',topic='t',pages=pages,confirmed=True,password=pw) and 'error' in call('task_plan',text='Task: '+goal),'locked: nothing runs')
import native_english as ne,re,glob
raised=set()
for f in glob.glob(str(ROOT/'app/src/main/python/*.py')):raised|=set(re.findall(r"raise ValueError\('((?:[^'\\\\]|\\\\.)*)'\)",open(f,encoding='utf-8').read()))
ok(len(ne.GERMAN)>=85 and all(k in raised for k in ne.GERMAN),'every German wording belongs to a message the core really raises: '+str([k for k in ne.GERMAN if k not in raised][:3]))
ok(all(k[-1]==v[-1] or v[-1] in '.“' for k,v in ne.GERMAN.items()) and not set(ne.GERMAN)&set(ne.TEXT),'the German wordings end like sentences and do not collide with the English table')
ne.set_language('de');ok(ne.shown('Read the page first.')=='Lies zuerst die Seite.' and ne.shown('Something else.')=='Something else.','German app: newer messages are shown in German')
ne.set_language('en');ok(ne.shown('Read the page first.')=='Read the page first.','English app: they stay English')
import native_intents as ni
ok(ni.research_intent('Take research on redbear from the fnaf franchise')==('search','redbear from the fnaf franchise') and ni.research_intent('research the history of lighthouses')==('search','the history of lighthouses') and ni.research_intent('mach eine Recherche zu Wärmepumpen')==('search','Wärmepumpen'),'natural ways to ask for research are understood')
ok(all(ni.research_intent(x) is None for x in ('Research plan: quantum computing','research my old chats','look up the weather in my notes','search for my notes about x','What is gravity?')),'plans, private lookups and ordinary questions do not become web searches')
import native_identity as nid
ok('never say you have no web access' in nid.MODEL_IDENTITY,'her model is told that she can search the web')
with tempfile.TemporaryDirectory() as d2:
 b._root=None if False else b._root
 for q,kind in (('What skill and knowledge gap do xou got?','gaps'),('Was kannst du noch nicht?','gaps'),('what can you do for me','capabilities'),('What are the limits of physics?',None),('tell me about gaps in the fossil record',None)):
  ok(ni.self_intent(q)==kind,'questions about herself are recognised, questions about the world are not: '+q)
# Update 43: she stays open like a normal app, nothing written is lost, doubled menu entries are gone
main43=(ROOT/'app/src/main/java/org/genesis/preview/MainActivity.java').read_text(encoding='utf-8')
ok('private boolean stayOpen(){return unlocked&&!appPasswordRequired&&hostReady;}' in main43 and 'lifecycle("stop");if(stayOpen())return;active=false;generation++;' in main43 and 'lifecycle("screen-off"); if(stayOpen())return;' in main43,'without password protection leaving closes, hides and stops nothing; with protection the old rules stay')
ok('if(stayOpen()&&(busy||Viewer.showing()))workInBackground();' in main43 and '(expired||locked)&&!stay' in main43,'running work continues in the background and coming back does not lock')
ok('String kept=Reasoning.split(written[0]).answer.trim();' in main43 and 'IMPORT_CANCELLED.get()||memoryStop?Reasoning' not in main43,'whatever ends an answer, the text written so far is kept')
ok('call("partial_save"' in main43 and 'call("partial_take"' in main43 and 'this::restorePartial' in main43 and 'finally{if(partialKept)' in main43,'the answer is kept while she writes, cleared when it ends and restored after a sudden end')
ok(main43.count('freeForBrowser();Viewer.research(this')==3 and main43.count('freeForBrowser();lastPage=')>=2 and 'local.optString("error").contains("RAM")' in main43,'the model leaves memory before the browser view opens and the summary gets a second try')
ok('"Research a public topic"' not in main43 and '"Read a public HTTPS page"' not in main43 and '"Unified memory overview"' not in main43 and 'Create a picture","🖼' not in main43 and '"Turn internet off"' in main43,'doubled menu entries are removed, the internet switch stays')
ok('if(!voiceAutomatic&&followChat(text))return;' in main43 and "Viewer.browse(this,page,viewerHost(),kind=='d')" in main43 and 'files.performClick()' in (ROOT/'app/src/main/java/org/genesis/preview/Viewer.java').read_text(encoding='utf-8'),'"Watch" and "Download" open the last page in her browser view, for a download with the file list')
ok('own browser view' in nid.MODEL_IDENTITY and 'o.dw*o.dh>area' in (ROOT/'app/src/main/assets/viewer_files.js').read_text(encoding='utf-8'),'her model knows the browser view, and the full picture is the one shown largest')
# Update 44
work44=(ROOT/'app/src/main/java/org/genesis/preview/WorkService.java').read_text(encoding='utf-8')
ok('static void done(Context c)' in work44 and 'if(!resumed&&!closed)WorkService.done(getApplicationContext());' in main43 and 'WorkService.clearDone(getApplicationContext());' in main43 and 'setContentText(Lang.t("Your request is done. Tap to open."' in work44,'work that ends while she is off screen is announced once, without any content')
ok('if(stayOpen()){discardCloudRecording();voiceAuto=false;micApproved=false;' in main43,'with password protection off the session stays; the microphone always stops when she leaves the screen')
ok(main43.count('if(knownPage()==null){')==2 and main43.count('final String page=knownPage();')>=3 and 'private void offerOpenInstead(' in main43 and 'offerWebInstead(text,r);offerOpenInstead(text,r);' in main43,'pictures and videos work for a page that was only opened, and a refusal of the model offers the browser view')
ok('private void developerSettings(){' in main43 and main43.count('this::nexusMenu')==1 and main43.count('this::developmentMenu')==1 and main43.count('this::workspaceMenu')==1 and 'this::developerSettings' in main43,'developer menus live in one place under Advanced, each reachable exactly once')
ok('private void quickReplies(' in main43 and 'offerOpenInstead(text,r);quickReplies(text,r);' in main43 and '"Say that again, much shorter."' in main43,'quick replies under her own answers')
core44=(ROOT/'app/src/main/python/genesis_core.py').read_text(encoding='utf-8')
ok(len(core44)<900000 and 'class Handler(' not in core44 and '\nHTML=' not in core44 and 'def launch_all' not in core44,'the old browser interface and its local server are gone from the core')
ok('private boolean developerMode(){return getPreferences(MODE_PRIVATE).getBoolean("developer-mode",false);}' in main43 and '(developerMode()&&(freeWorkerChat(text)||developmentChat(text)))||repositoryChat(text)' in main43 and main43.count('this::nexusChatMenu')==1,'developer mode is off by default; typed development commands and the chat engine row are only for developers')
man44=(ROOT/'app/src/main/AndroidManifest.xml').read_text(encoding='utf-8')
ok('<data android:mimeType="text/plain"/>' in man44 and 'mime.startsWith("text/")' in main43 and 'Shared with me.' in main43,'a link or text shared from another app lands in the message bar and is not sent by itself')
ok('android:label="${appLabel}"' in man44 and "manifestPlaceholders = [appLabel: 'Gen' + versionName.split(" in (ROOT/'app/build.gradle').read_text(encoding='utf-8'),'the app is called Gen plus the update number')
# Update 45
main45=(ROOT/'app/src/main/java/org/genesis/preview/MainActivity.java').read_text(encoding='utf-8')
ok('if(!voiceAutomatic&&taskListChat(text))return;\n        if(!voiceAutomatic&&taskChat(text))return;' in main45 and 'private void nextListTask(){' in main45 and 'private void finishTaskList(){' in main45 and 'This is your one approval for the whole list.' in main45,'a task list is planned, approved once and worked off one after another')
ok('(backgroundJob||WorkService.wanted())&&taskList==null' in main45 and 'taskStopped=true;stopSpeech();cancelWork();' in main45 and 'static void note(Context c,String line)' in (ROOT/'app/src/main/java/org/genesis/preview/WorkService.java').read_text(encoding='utf-8'),'the background service stays for the whole list, shows only "Task 2 of 5" and its Stop ends the list')
ok('Lang.t("Continue","Weiter")' in main45 and 'ask one short question first instead of guessing' in nid.MODEL_IDENTITY,'a stopped answer can be continued; she asks back when a request is unclear')
# Update 46
main46=(ROOT/'app/src/main/java/org/genesis/preview/MainActivity.java').read_text(encoding='utf-8')
saver46=(ROOT/'app/src/main/java/org/genesis/preview/PictureSaver.java').read_text(encoding='utf-8')
ok('Lang.t("Skip this task","Diese überspringen")' in main46 and 't.skipped?Lang.t("skipped.","übersprungen.")' in main46,'a task of a list can be skipped; the summary says so')
ok('!ViewerRules.fits(need, free(c, volume))' in saver46 and 'PictureSaver.begin(app, fileName, mime, page == null ? fileUrl : page, total)' in (ROOT/'app/src/main/java/org/genesis/preview/Viewer.java').read_text(encoding='utf-8'),'a download that does not fit on the memory card goes to the phone')
ok('final int[] simple={0,1,21,2,4,3,5,6};' in main46 and 'final int[] simple={0,2,4,5,8};' in main46 and 'final int i=all?pick:(pick==0?0:2);documentMode=modes[i];' in main46,'media, storage and document menus are short; the full lists show in developer mode')
ok('case PhoneActions.CALENDAR:' in main46 and 'case PhoneActions.MESSAGE:' in main46 and 'ACTION_SENDTO' in main46,'a calendar entry and a message draft are handed to the phone apps; the owner saves or sends')
# Update 47
main47=(ROOT/'app/src/main/java/org/genesis/preview/MainActivity.java').read_text(encoding='utf-8')
vc47=(ROOT/'app/src/main/java/org/genesis/preview/VoiceController.java').read_text(encoding='utf-8')
nv47=(ROOT/'app/src/main/java/org/genesis/preview/NaturalVoice.java').read_text(encoding='utf-8')
gradle47=(ROOT/'app/build.gradle').read_text(encoding='utf-8')
ok('private boolean naturalVoiceOn(){return getPreferences(MODE_PRIVATE).getBoolean("natural-voice",false)&&VoicePack.installed(this);}' in main47 and 'if("en".equals(lang)&&naturalVoiceOn()&&!preview){voice.speakNatural(' in main47 and 'private boolean neuralMode(){return !naturalVoiceOn()&&' in main47,'the natural voice speaks English answers only when it is downloaded and switched on')
ok('setPositiveButton(Lang.t("Download","Laden"),(d,w)->downloadVoicePack())' in main47 and 'It is not a copy of a real person.' in main47 and 'VoicePack.download(app,voicePackCancel::get' in main47,'the voice files are downloaded only after the owner taps Download')
ok('stopSpeech();NaturalVoice.release();' in main47 and 'private void freeForBrowser(){NaturalVoice.release();' in main47 and 'info.availMem < VoicePack.RAM_NEEDED' in nv47 and 'IDLE_MS = 120000' in nv47,'the voice gives its memory back when idle, when Android runs low and before the browser view')
ok('void speakNatural(' in vc47 and 'host.state("Speech finished.",false)' in vc47 and 'NaturalVoice n=natural;natural=null;if(n!=null)n.stop();' in vc47,'the natural voice ends like the device voice, so voice conversations continue')
ok("def voiceEngineSha = '1a0408dd0b315e20c2f7a340476c56e5581e923f44e0dc38e9f7750640905efc'" in gradle47 and 'releases/download/v2.0.4/sherpa-onnx-2.0.4.aar' in gradle47 and "libsherpa-onnx-c-api.so" in gradle47,'the voice engine is fetched once and checked by its checksum')
lex47=(ROOT/'app/src/main/assets/voice/lexicon.tsv').read_bytes()
ok(lex47.count(b'\n')>180000 and b'\nthe\tG\t' in lex47 and (ROOT/'app/src/main/assets/voice/tokens.txt').stat().st_size==687 and 'Apache License 2.0' in (ROOT/'app/src/main/assets/voice/NOTICE.txt').read_text(encoding='utf-8'),'the pronunciation list, the sign table and the licence note are in the app')
vp47=(ROOT/'app/src/main/java/org/genesis/preview/VoicePack.java').read_text(encoding='utf-8')
ok('{"10", "Bella · relaxed"' in vp47 and 'MIX_SLOT + VoiceMood.step(energy)' in vp47 and 'VoiceMix.write(source, mixed, MIX_SLOT)' in vp47 and 'DEFAULT_RATE = 94' in vp47 and 'kokoro.setVoices(VoicePack.voices(app).getAbsolutePath());' in nv47 and 'VoicePlan.of(phonemizer, plan)' in nv47 and 'VoicePlan.repitch(' in nv47 and 'VoicePack.place(sid, ' in nv47 and main47.count('voiceValue("natural-rate",VoicePack.DEFAULT_RATE,70,130)')==3,'her own relaxed Bella voice is the default: a mood for every breath, a little slower')
print('update41_test:',n,'checks passed')
