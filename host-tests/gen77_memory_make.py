"""Makes gen77_memory.zip: a database written by the real code of Gen77 (commit 0afa5b1), with made-up data of every kind the owner may have.
update78_core_test.py opens it with today's code and checks that nothing is lost. Run by hand, in a checkout with the full history: python3.11 host-tests/gen77_memory_make.py"""
import io,json,pathlib,subprocess,sys,tarfile,tempfile,time,zipfile
ROOT=pathlib.Path(__file__).resolve().parents[1];PW='Gen77-owner-test-0001';sys.dont_write_bytecode=True
with tempfile.TemporaryDirectory() as tmp:
 tmp=pathlib.Path(tmp);tar=subprocess.run(['git','-C',str(ROOT),'archive','0afa5b1','app/src/main/python'],check=True,capture_output=True).stdout
 tarfile.open(fileobj=io.BytesIO(tar)).extractall(tmp/'gen77',filter='data')
 sys.path.insert(0,str(tmp/'gen77/app/src/main/python'))
 import native_bridge as b
 b.configure(tmp/'app');b.set_language('de');assert b._core.VERSION.startswith('77'),b._core.VERSION
 def call(command,**d):
  r=json.loads(b.dispatch(command,json.dumps(d)));assert 'error' not in r,(command,r);return r
 call('create',password=PW,confirm=PW);call('convenience_mode',password=PW,required=False,confirmed=True)
 call('research_online',enabled=True,confirmed=True);call('self_study',enabled=True,confirmed=True,per_day=20)
 say=lambda q,a='Alles klar.':call('record_chat',text=q,answer=a,kind='model',model='Qwen3')
 say('Ich heiße Klara Beispiel.');say('Ich bin Vegetarierin.');say('Meine Schwester heißt Paula.');say('Ab jetzt nenne Preise in Schweizer Franken');say('Welcher Baum ist das?','Das ist eine Buche.')
 call('remember',text='Der Ersatzschlüssel liegt bei Tim im blauen Topf.');call('remember',text='Diese Notiz wird geändert.')
 core=b._core;core.edit_note(core.save_memory_text('Diese Notiz wird geändert.'),'Diese Notiz wurde von Klara geändert: 42 Rosen.')
 first=call('conversations_list')['conversations'];say('Zweites Gespräch: Was kostet ein Fahrrad?','Etwa 800 Franken.')
 call('goal_add',text='Wie funktioniert eine Wärmepumpe im Altbau?\nWie laut darf es nachts in der Stadt sein?\nWarum sind Flamingos rosa?',confirmed=True)
 page=lambda t,u,x:{'title':t,'url':u,'text':(x+' ')*8}
 def study(words,pages,answer):
  plan=call('study_next');run=call('study_next',id=plan['id'],kind=plan['kind'],answer=words)
  if not pages:return call('study_failed')
  call('web_answer',text=run['text'],topic=run['queries'][0],pages=pages,task=True,confirmed=True);r=call('research_synthesis',topic=run['queries'][0],text=run['text'],answer=answer,confirmed=True)
  call('record_chat',text=run['text'],answer=r['answer'],kind='tool',tool_origin='GENESIS web task (Selbststudium, started by herself)')
 study('Flamingo Farbe Ursache',[page('Flamingos','https://zoo.example/flamingo','Flamingos sind rosa, weil ihr Futter 60 Milligramm Carotinoide je Kilogramm enthält.')],'Flamingos sind rosa durch Carotinoide im Futter, etwa 60 Milligramm je Kilogramm [1].\nAnswered: yes\nOpen: nothing')
 study('Lautstärke nachts Stadt Grenzwert',[page('Lärm','https://amt.example/laerm','Nachts sind im Wohngebiet höchstens 35 Dezibel erlaubt, sagt die Regel.')],'Nachts sind im Wohngebiet höchstens 35 Dezibel erlaubt [1].\nAnswered: partly\nOpen: die Regel für Mischgebiete')
 study('Wärmepumpe Altbau Funktion',[],'')
 plan=call('drive_step',step='project_plan')
 made=call('drive_step',step='project_plan',answer='Project: Gezeiten der Meere\nWie stark sind Springfluten?\nWie arbeiten Gezeitenkraftwerke?\nWelche Küsten haben die höchsten Gezeiten?') if 'prompt' in plan else {'saved':False}
 print('project',plan.get('idle'),made.get('saved'))
 idea=call('drive_step',step='idea');print('idea',idea.get('idle') or call('drive_step',step='idea',answer='Ich könnte Tabellen mit Semikolon besser lesen, weil viele deutsche Dateien so aussehen und ich sie heute ablehne.').get('saved'))
 now=int(time.time());call('screen_import',entries=[{'app':'Browser','time':now-3600*k,'text':'Seite %d über Kakteen: Sie brauchen im Winter kaum Wasser und einen hellen Platz am Fenster.'%k} for k in range(3)])
 with core.db() as c:
  c.execute('INSERT INTO tasks(title,prompt,mode) VALUES(?,?,?)',('Umzug planen','Kisten zählen','chat'));c.execute('INSERT INTO journal(body) VALUES(?)',(core.compact_text('Ein alter Tagebucheintrag.'),))
  ids=[i for (i,) in c.execute('SELECT id FROM notes ORDER BY id LIMIT 2')];c.execute('INSERT INTO knowledge_edges VALUES(?,?,?)',(*ids,core.compact_text('gehört zusammen')))
 for name in ('reports','facts','drive','lessons','library','conversations_list','goals'):
  r=json.loads(b.dispatch(name,'{}'));print(name,{k:(len(v) if isinstance(v,(list,dict)) else str(v)[:60]) for k,v in r.items()})
 import sqlite3
 with sqlite3.connect(core.DB) as c:print({t:n for (t,) in c.execute("SELECT name FROM sqlite_master WHERE type='table'").fetchall() if (n:=c.execute('SELECT count(*) FROM "%s"'%t).fetchone()[0])})
 target=ROOT/'host-tests/gen77_memory.zip'
 with zipfile.ZipFile(target,'w',zipfile.ZIP_DEFLATED,compresslevel=9) as z:
  for f in (core.DB,core.VAULT_KEY):z.writestr(zipfile.ZipInfo(f.name,(2026,12,26,0,0,0)),f.read_bytes(),zipfile.ZIP_DEFLATED)
 print(target.name,target.stat().st_size,'bytes')
