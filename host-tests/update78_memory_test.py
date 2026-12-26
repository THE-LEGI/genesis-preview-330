"""Update 78: her memory. The number of a deleted note is never used again, tables with ";" are read, her record goes on after 32 entries, every note is found by its
meaning, the database file gets smaller again, and its check takes the time that fits its size. Data from before opens without loss. Offline, made-up data only."""
import base64,json,pathlib,random,re,sqlite3,struct,sys,tempfile,threading,time,zipfile
from contextlib import closing
from unittest import mock
ROOT=pathlib.Path(__file__).resolve().parents[1];APP=ROOT/'app/src/main/python';sys.path.insert(0,str(APP));sys.dont_write_bytecode=True
import native_autonomy as autonomy,native_bridge as b,native_english as english,native_lab as lab,native_learning as learning,native_maintenance as care,native_research as research,native_screen as screen,native_semantic as semantic
n=0;PW='Memory-owner-test-7823';MODEL='0123456789abcdef'*2;rnd=random.Random(78)
def ok(value,label):
 global n
 assert value,label
 n+=1;print('PASS '+label,flush=True)
def call(command,**data):return json.loads(b.dispatch(command,json.dumps(data)))
def phone(folder,language='de'):
 """The app on a phone. The same folder again is a restart."""
 b._root=None;b._core=None;b._conversations_ready=False;sys.modules.pop('genesis_core',None);care._rest_until=0.0
 pathlib.Path(folder).mkdir(parents=True,exist_ok=True);b.configure(folder);b.set_language(language);return b._core
def fresh(folder,language='de'):
 core=phone(folder,language);assert call('create',password=PW,confirm=PW).get('unlocked');return core
def raw(core):
 """The file itself, past the app."""
 c=sqlite3.connect(core.DB,isolation_level=None);c.create_function('no_op',0,lambda:0);return closing(c)
def top(core):
 with raw(core) as c:return c.execute('SELECT COALESCE(MAX(id),0) FROM notes').fetchone()[0]
def vector(dim=8):
 v=[rnd.gauss(0,1) for _ in range(dim)];size=sum(x*x for x in v)**.5;return base64.b64encode(struct.pack('<%de'%dim,*[x/size for x in v])).decode()
def words(size):return ' '.join('%08x'%rnd.getrandbits(32) for _ in range(size//9))
def section(title):print('--- '+title,flush=True)

def numbers(folder):
 section('The number of a deleted note is never used again')
 core=fresh(folder);a=core.save_memory_text('Der Schlüssel liegt im Flur.');z=core.save_memory_text('Tim hat das Buch.')
 core.edit_note(z,'',delete=True);new=core.save_memory_text('Der Müll kommt am Montag.');ok((a,z,new)==(1,2,3),'the newest note was deleted: the next one gets a new number')
 for ident in (a,new):core.edit_note(ident,'',delete=True)
 ok(core.save_memory_text('Alles neu.')==4,'also when no note is left')
 # The undo of an old answer must not delete a note that has nothing to do with it.
 kept=call('record_chat',text='Ich heiße Klara Beispiel.',answer='Hallo Klara.',kind='model',model='Qwen3')['remembered'];kept=kept[0]['id'] if isinstance(kept,list) else kept['id']
 core.edit_note(kept,'',delete=True);other=call('remember',text='Der Zahnarzt ist in der Hauptstraße.');other=other.get('id') or top(core)
 ok(other>kept and 'error' in call('remember_undo',id=kept) and 'Zahnarzt' in core.note_detail(other)['text'],'an old undo does not touch the note that came later')
 # Every way that leads to a note.
 now=int(time.time());ways={'a wish':lambda:core.save_memory_text('Die Oma mag Tee.'),'a correction':lambda:core.feedback('correction','Es heißt Fahrrad.'),
  'what is on the screen':lambda:call('screen_import',entries=[{'app':'Browser','time':now-60,'text':'Kakteen brauchen im Winter kaum Wasser und einen hellen Platz am Fenster.'}]),
  'something she noticed':lambda:call('record_chat',text='Ich wohne in Bremen.',answer='Schön.',kind='model',model='Qwen3'),
  'a corrected answer':lambda:call('ask',text='Korrigiere letzte Antwort: Bremen liegt an der Weser.')}
 last=top(core)
 for name,way in ways.items():
  way();ident=top(core);ok(ident>last,name+': number %d after %d'%(ident,last));core.edit_note(ident,'',delete=True);last=ident
 inserts=[(p.name,m[0]) for p in sorted(APP.glob('*.py')) for m in re.finditer(r'INSERT[A-Z ]* INTO notes\b[^\'"]*',p.read_text(encoding='utf-8'))]
 ok(len(inserts)==2 and all(name=='genesis_core.py' for name,_ in inserts) and sum('note_numbers' in line for _,line in inserts)==1,'one place gives the numbers; packs bring their own, below zero')
 phone(folder);assert call('unlock',password=PW).get('unlocked');ok(b._core.save_memory_text('Nach dem Neustart.')==last+1,'the number is remembered when the app starts again')

def record(version,k):return dict(schema=1,version=version,time=1_700_000_000+k,priority='none',sample=k%50,count=0,boundary=0,anchor=None,tests=6,failed=0,learning_cases=0,learning_checked=0,learning_failed=0)

def before_78(folder):
 section('A database from before Update 78 opens without loss')
 old='Gen77-owner-test-0001';data=folder/'data';data.mkdir(parents=True)
 with zipfile.ZipFile(ROOT/'host-tests/gen77_memory.zip') as z:z.extractall(data)
 for f in data.iterdir():f.chmod(0o600)
 core=phone(folder);assert call('unlock',password=old).get('unlocked');call('status');core.db().close();first=top(core)
 fact=research.KEY_FACT_HEAD
 with raw(core) as c:
  # What a phone may hold that ran the old version for a long time: 2,300 more notes with their vectors, some of them out of date, a full record, and a list that still names a deleted note.
  c.execute('BEGIN IMMEDIATE')
  for name in ('note_number_kept','note_vectors_change'):c.execute('DROP TRIGGER IF EXISTS '+name)
  c.execute('DROP TABLE IF EXISTS note_numbers');texts={}
  for k in range(1,2301):
   ident=first+k;texts[ident]=(fact+'\n' if k%700==1 else '')+'Notiz %d über %s'%(k,words(60));body=core.compact_text(texts[ident]);c.execute('INSERT INTO notes(id,body) VALUES(?,?)',(ident,body))
   c.execute('INSERT INTO note_vectors VALUES(?,?,?,?)',(ident,MODEL,core.note_revision(body) if k%500 else 'f'*64,core.seal_text(vector())))
  gone=first+2310;c.execute('INSERT INTO note_vectors VALUES(?,?,?,?)',(gone,MODEL,'e'*64,core.seal_text(vector())))
  c.execute("INSERT OR REPLACE INTO settings VALUES('auto_remember30_ids',?)",(json.dumps([1,gone]),));c.execute("INSERT OR REPLACE INTO settings VALUES('remember78_pins',?)",(json.dumps([['name',1],['home',gone+3]]),))
  c.executemany('INSERT INTO native_evolution2300(body) VALUES(?)',[(core.seal_text(json.dumps(record('77.0.%d'%(k//10),k),separators=(',',':'))),) for k in range(32)]);c.execute('COMMIT')
  def rows():return {t:{tuple(r) for r in c.execute('SELECT rowid,* FROM '+t)} for t in ('notes','note_provenance','note_vectors','native_evolution2300','history')}
  before=rows()
 core=phone(folder);assert call('unlock',password=old).get('unlocked')
 ok('Klara Beispiel' in call('native_context',text='Wie heiße ich?',budget=6400,owner_profile=True)['owner_profile'],'she still knows her owner')
 todo=call('semantic_todo',model=MODEL,limit=64);wrong={first+500*k for k in range(1,5)}
 ok({i['id'] for i in todo['items']}==wrong|set(range(1,first+1)) and todo['remaining']==0 and todo['count']==2296,'only notes whose vector is missing or out of date are read again: %d of %d'%(len(todo['items']),first+2300))
 marks={i['id']:(i.get('own'),i.get('fact')) for i in todo['items']};ok(any(own for own,_ in marks.values()) and any(f for _,f in marks.values()),'and the app learns which of them are the owner\'s and which are key facts')
 got,before_id,blocks={},None,0
 while True:
  part=call('semantic_vectors',model=MODEL,limit=400,**({'before':before_id} if before_id else {}));blocks+=1;assert len(part['items'])<=400 and part['dim']==8
  for i in part['items']:assert i['id'] not in got;got[i['id']]=i
  before_id=part.get('next')
  if not before_id:break
 facts={i for i,t in texts.items() if t.startswith(fact) and i not in wrong}
 ok(set(got)==set(texts)-wrong and blocks==6 and list(got)==sorted(got,reverse=True),'every note is found by its meaning, not only the newest 2,000: %d in %d blocks'%(len(got),blocks))
 ok({i for i,x in got.items() if x.get('fact')}==facts and len(facts)==4,'her key facts are marked')
 ok(call('semantic_vectors',model=MODEL)['next']==sorted(got,reverse=True)[1999],'an app that asks for everything at once gets the newest 2,000 and hears that there are more')
 for bad in (dict(limit=0),dict(limit=2001),dict(before='x')):assert 'error' in call('semantic_vectors',model=MODEL,**bad)
 number=core.save_memory_text('Die erste Notiz nach dem Update.');ok(number==gone+4,'no number is given out that an old list still names: %d'%number)
 report=call('ask',text='Run evolution cycle')['answer'];ok(report.startswith('Cycle #33 · Encrypted baseline saved.'),'the record goes on after 32 entries')
 with raw(core) as c:after={t:{tuple(r) for r in c.execute('SELECT rowid,* FROM '+t)} for t in before}
 stale={r for r in before['note_vectors'] if r[3] in ('f'*64,'e'*64)}
 ok(before['notes']<=after['notes'] and len(after['notes'])==len(before['notes'])+1 and before['native_evolution2300']<=after['native_evolution2300'] and before['history']<=after['history'] and before['note_provenance']<=after['note_provenance'],'every old row is unchanged, byte for byte')
 ok(before['note_vectors']-after['note_vectors']==stale and len(stale)==5,'only the vectors of changed and deleted notes are gone')
 # From now on the database itself drops a vector that no longer fits.
 k=first+7;core.edit_note(k,'Ganz anders.');core.edit_note(first+8,'',delete=True);todo=call('semantic_todo',model=MODEL,limit=64)
 ok({k,number}<={i['id'] for i in todo['items']} and todo['count']==2294,'a changed note is read again, a deleted one is gone')
 assert call('semantic_put',model=MODEL,items=[{'id':i['id'],'revision':i['revision'],'vector':vector()} for i in todo['items']])['stored']==len(todo['items'])
 ok(call('semantic_todo',model=MODEL)['items']==[],'then nothing is left to do')
 with mock.patch.object(core,'note_revision',side_effect=AssertionError('hashed')):started=time.perf_counter();call('semantic_todo',model=MODEL);ok(time.perf_counter()-started<0.5,'and that is seen without reading all notes')

def the_record(folder):
 section('Her record: room for 1,000 entries, and a full one is never cut')
 core=fresh(folder);call('ask',text='Run evolution cycle')
 with raw(core) as c:c.executemany('INSERT INTO native_evolution2300(body) VALUES(?)',[(core.seal_text(json.dumps(record('77.%d.0'%(k%9),k),separators=(',',':'))),) for k in range(99)])
 text=call('ask',text='Evolution history')['answer'];ok(autonomy.LIMIT==1000 and 'the newest 60 of 100' in text and text.count('fixed checks')==60 and '#100 ' in text and '#40 ' not in text,'the newest ones are shown, and how many there are')
 with mock.patch.object(autonomy,'LIMIT',100):text=call('ask',text='Run evolution cycle')['answer']
 with raw(core) as c:ok('full (100 records)' in text and c.execute('SELECT count(*) FROM native_evolution2300').fetchone()[0]==100,'a full record keeps everything and says so')

def corrections(folder):
 section('A correction of the owner is found, however many notes came later')
 core=fresh(folder);call('record_chat',text='Wie heißt der Fluss in Bremen?',answer='Elbe.',kind='model',model='Qwen3')
 assert 'Correction saved' in call('ask',text='Korrigiere letzte Antwort: Der Fluss heißt Weser.')['answer'];ident=top(core)
 with core.db() as c:
  c.execute('BEGIN IMMEDIATE')
  for k in range(450):core.set_note_origin(c,core.new_note(c,'Einkauf %d: %s'%(k,words(30))),'owner')
 found=call('ask',text='Recall correction: Wie heißt der Fluss in Bremen?')['answer'];ok('Weser' in found and '#%d'%ident in found,'behind 450 newer notes')
 with mock.patch.object(core,'note_ids_of',wraps=core.note_ids_of):ok(len(list(learning.owner_notes(core)))==451 and [i for i,_ in learning.owner_notes(core)]==sorted((i for i,_ in learning.owner_notes(core)),reverse=True),'all of them are read, the newest first')
 ok('No matching' in call('ask',text='Recall correction: Wie heißt der Fluss in Köln?')['answer'],'and nothing is invented')

def tables():
 section('Tables with ";" and German numbers')
 german='Name;Preis;PLZ;Anteil\nApfel;1,50 €;01067;12,5 %\nBirne;2,30 €;10115;7,5 %\nKirsche;1.234,00 €;80331;80 %\n'
 english.set_language('de');text=lab.csv_report(german)
 ok('3 Zeilen mit Daten, 4 Spalten' in text and 'Preis: 0 leer, 0 ohne Zahl. 3 Zahlen: kleinste 1,50 €, größte 1234 €' in text and 'Summe 1237,80 €' in text,'a table from a German Excel')
 ok('PLZ: 0 leer, 3 ohne Zahl.' in text and 'Mittelwert 33,3333 %,' in text,'post codes are no numbers, percent are')
 english.set_language('en');text=lab.csv_report('Item,Price,Units\nApple,"1,234.50",3\nPear,0.50,\n')
 ok('CSV: 2 data rows, 3 columns' in text and 'min 0.5, max 1234.5, mean 617.5' in text and 'Units: 1 missing; 0 nonnumeric' in text,'an English one as before')
 ok('sum 6' in lab.csv_report('a;b\n1,5;2,5\n3,5;3,5') and lab.csv_report('\ufeffsep=;\r\n"a";"b"\r\n"x;y";"2"\r\n').startswith('CSV: 1 data row, 2 columns'),'";" with decimal commas, quotation marks and the line "sep=;"')
 ok('3 columns' in lab.csv_report('a\tb\tc\n1\t2\t3') and '2 columns' in lab.csv_report('a|b\n1|2') and ', 1 column (' in lab.csv_report('v\n0.1\n0.2\n0.3') and 'mean 0.2, median 0.2, sum 0.6.' in lab.csv_report('v\n0.1\n0.2\n0.3'),'tabs, "|", a single column, and no rounding fault')
 ok('mean 0.666667,' in lab.csv_report('v\n1\n1\n0') and 'mean 1,234,567.89,' in lab.csv_report('v\n1234567.891\n1234567.892\n1234567.892'),'a mean that never ends is written short')
 for bad in ('a,b\n1','a;b\n1;2;3','a,"b\n1,2',','.join('x%d'%k for k in range(33))+'\n'+','.join('1'*33)):
  try:lab.csv_report(bad);raise AssertionError(bad)
  except ValueError as e:assert str(e) in english.GERMAN,str(e)
 ok(True,'a broken table is refused in both languages')
 english.set_language('de')

def smaller(folder):
 section('The database file gets smaller again')
 core=fresh(folder);kept={}
 with core.db() as c:
  c.execute('BEGIN IMMEDIATE')
  for k in range(1500):
   ident=core.new_note(c,'Eintrag %d %s'%(k,words(9000)));core.set_note_origin(c,ident,'owner')
   if k%10==0:kept[ident]=None
 kept={i:core.note_detail(i)['text'] for i in kept};assert call('search',text='Eintrag').get('error') is None
 with core.db() as c:c.execute('BEGIN IMMEDIATE');c.execute('DELETE FROM notes WHERE id%10<>1')
 full=core.DB.stat().st_size;size,free=care.loose(core);ok(size==full and free>care.WORTH and free>size//2,'after a large deletion the file is as large as before: %.1f MB, %.1f MB of it unused'%(size/2**20,free/2**20))
 quiet=dict(plugged=True,open=False,screen_on=False,battery=90,free_mb=9000,can=[],model='',left_ms=60000)
 for name,change in {'on battery':dict(plugged=False),'Gen is on the screen':dict(open=True),'the owner writes':dict(message={'id':'m1','text':'Hallo'})}.items():
  call('work_next',**{**quiet,**change});ok(core.DB.stat().st_size==full,name+': not now')
 little=mock.Mock(free=2*full+care.RESERVE-1)
 with mock.patch.object(care.shutil,'disk_usage',return_value=little):
  ok(care.tidy(core)==0 and core.DB.stat().st_size==full,'not when the phone has little room')
  text=call('ask',text='Räum deine Datenbank auf.');ok(text.get('error')==english.GERMAN['Not enough free storage to make the database smaller.'],'and who asks for it hears why')
 ok(care.tidy(core)==0 and core.DB.stat().st_size==full,'then she waits an hour before she looks again');care._rest_until=0.0
 ok(care.tidy(core,wanted=lambda:True)==0 and core.DB.stat().st_size==full,'when somebody needs her, she does not begin')
 looks=iter([False]*6);ok(care.tidy(core,wanted=lambda:next(looks,True))==0 and core.DB.stat().st_size==full and care._rest_until==0.0 and next(looks,None) is None,'… and in the middle of it she stops at once')
 with raw(core) as c:c.execute('BEGIN IMMEDIATE');ok(care.tidy(core)==0 and care._rest_until>time.monotonic(),'nor while something else writes');c.execute('ROLLBACK')
 care._rest_until=0.0
 with raw(core) as c:ok(c.execute('PRAGMA quick_check').fetchone()==('ok',) and c.execute('SELECT count(*) FROM notes').fetchone()[0]==150,'and nothing has changed')
 b.finder.index(core)._ready();seen=[]
 def slow(core,wanted,asked=False):
  end=time.monotonic()+10
  while not wanted() and time.monotonic()<end:time.sleep(.005)
  seen.append(wanted());return 0
 with mock.patch.object(care,'tidy',slow):
  t=threading.Thread(target=call,args=('tidy',));t.start()
  while not b._callers:time.sleep(.001)
  call('status');t.join(20)
 ok(seen==[True] and not b._callers,'she notices somebody who waits')
 call('work_next',**quiet);left=core.DB.stat().st_size;ok(left<full/3 and care.loose(core)[1]==0,'while the phone is charging and nobody needs her: %.1f MB'%(left/2**20))
 ok({i:core.note_detail(i)['text'] for i in kept}==kept and care.db_probe(core)[0]=='ok','every note that is left reads as before')
 read=[];real=b.finder.Index._read
 with mock.patch.object(b.finder.Index,'_read',lambda self,c,idents:(read.extend(idents),real(self,c,idents))[1]):
  core=phone(folder);assert call('unlock',password=PW).get('unlocked');b.finder.index(core)._ready()
 ok(read==[] and b.finder.index(core).size()==150,'the word index is still valid after a restart: no note has to be read again')
 some=next(iter(kept.items()));word=some[1].split()[5];ok(str(some[0]) in json.dumps(call('search',text=word)) or word in json.dumps(call('search',text=word)),'and is found by its words')
 ok(core.save_memory_text('Neu nach dem Aufräumen.')==1501,'the numbers go on')
 ok(call('tidy')=={'freed':0} and 'nichts, was ich freigeben kann' in call('ask',text='Verkleinere deine Datenbank')['answer'],'a second time there is nothing to do')
 route=(ROOT/'app/src/main/java/org/genesis/preview/LocalMemoryRoute.java').read_text(encoding='utf-8');wish=lambda t:care._SHRINK.fullmatch(t) is not None
 ok(care._SHRINK.pattern in route and all(map(wish,('räum deine datenbank auf','bitte verkleinere die datenbank','datenbank aufräumen','please tidy up your database'))) and not any(map(wish,('räum dein zimmer auf','wie räume ich meine datenbank auf','compact your database and send it'))),'the wish has the same words in the app, so it never goes to an online chat')
 core.edit_note(next(iter(kept)),'',delete=True)
 with core.db() as c:c.execute('BEGIN IMMEDIATE');c.execute('DELETE FROM notes WHERE id<1000')
 b.set_language('en');ok(call('tidy')=={'freed':0},'a small rest is not worth the work');text=call('ask',text='Compact your database')['answer'];ok(text.startswith('Done. My database is now') and core.DB.stat().st_size<left,'unless the owner asks: '+text)
 b.set_language('de');report=call('ask',text='Maintenance report')['answer'];ok(re.search(r'Database file: \d+\.\d MiB, \d+\.\d MiB of it left by deleted data',report),'the report names both sizes')
 phone(folder);ok('error' in call('tidy'),'a locked memory stays as it is')

def patience(folder):
 section('The check of the database takes the time that fits its size')
 core=fresh(folder);small=care.patience(core)
 size=lambda mb:mock.Mock(DB=mock.Mock(stat=lambda:mock.Mock(st_size=mb<<20)))
 ok(2<=small<3 and care.patience(size(200))==12 and care.patience(size(1000))==52 and care.patience(size(100000))==120,'2 seconds for a small one, 12 for 200 MB, never more than two minutes')
 ok(care.db_probe(core)[0]=='ok','a small one is checked')
 with mock.patch.object(care,'patience',return_value=-1.0):
  with core.db() as c:
   c.execute('BEGIN IMMEDIATE')
   for k in range(300):core.new_note(c,words(4000))
  ok(care.db_probe(core)==('attention','Vault check busy, unavailable or exceeded its time budget; retry later.'),'the limit still holds')

if __name__=='__main__':
 started=time.time()
 with tempfile.TemporaryDirectory() as d:
  d=pathlib.Path(d);numbers(d/'numbers');before_78(d/'old');the_record(d/'record');corrections(d/'corrections');tables();smaller(d/'smaller');patience(d/'check')
 print('%d checks passed in %.0f s'%(n,time.time()-started))
