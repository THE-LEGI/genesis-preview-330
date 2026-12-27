"""Update 78: everything Gen can load stands in one window. A load goes on in the background, and every text that names a place names one that exists."""
import glob,os,re
ROOT=os.path.join(os.path.dirname(os.path.abspath(__file__)),'..');J=os.path.join(ROOT,'app','src','main','java','org','genesis','preview')
def read(*p):return open(os.path.join(*p),encoding='utf-8').read()
def java(name):return read(J,name+'.java')
n=0
def ok(cond,name):
    global n
    assert cond,name
    n+=1
def body(code,head):
    at=code.index(head);i=code.index('{',at);deep=0
    for k in range(i,len(code)):
        deep+=(code[k]=='{')-(code[k]=='}')
        if deep==0:return code[at:k+1]
MAIN,PLUG,LOADS,CARD,CREATE,SERVICE,EARS,VIEW=(java(x) for x in ('MainActivity','PluginWindows','Loads','LoadCard','CreateStudio','StudioService','EarsScreen','Viewer'))
# ---- one place for everything that can be loaded ----
for old in ('modelMenu(','modelDetails(','catalogMenu(','confirmDownload(','embedMenu(','downloadModel(','chooseEmbedModel('):ok(old not in MAIN,'the old window is gone: '+old)
for old in ('modelsDialog','modelCard','ownCard','offerDownload'):ok(old not in CREATE,'the Create page has no second place for models: '+old)
ok('private void plugins(){if(unlocked&&hostReady&&!closed)plug.open();}' in MAIN and 'case SettingsPage.PLUGINS' in MAIN,'the settings lead to it')
first=body(PLUG,'void open() {')
names=re.findall(r'part\(s, R\.drawable\.\w+, (?:Lang\.t\("([^"]+)", "([^"]+)"\)|Loads\.name\(Loads\.Kind\.(\w+)\))',first)
rows=[(a,b) if a else re.search(r'case '+k+r': return Lang\.t\("([^"]+)", "([^"]+)"\);',body(LOADS,'static String name(Kind k)')).groups() for a,b,k in names]
ok(len(rows)==10,'ten things can be loaded: '+str(rows))
ok(first.count('gap(s);')==2 and '.tight()' in body(PLUG,'private void part(final Sheet s') and 'R.drawable.ic_check_circle : R.drawable.ic_download_simple' in PLUG,'three groups on one screen, and a sign that says what is loaded')
# ---- every text that names a place in this window names a row that is there ----
texts=[(os.path.basename(f),open(f,encoding='utf-8').read()) for f in glob.glob(os.path.join(J,'*.java'))+glob.glob(os.path.join(ROOT,'app','src','main','python','*.py'))]
seen=0
for name,code in texts:
    for lang,head in ((0,'Settings → Plugins → '),(1,'Einstellungen → Plugins → ')):
        for m in re.finditer(re.escape(head),code):
            rest=code[m.end():m.end()+60];seen+=1
            ok(any(rest.startswith(r[lang]) for r in rows),name+' leads to a row that does not exist: '+head+rest[:30])
    for old in ('Create → Picture models','Erstellen → Bildmodelle','Settings → Local language model','Einstellungen → Lokales Sprachmodell','Settings → Programming languages','Einstellungen → Programmiersprachen','Memory → Offline knowledge)','Gedächtnis → Offline-Wissen)'):
        ok(old not in code,name+' still names an old place: '+old)
ok(seen>=20,'the texts were found: '+str(seen))
# ---- a load goes on beside everything else ----
way=body(SERVICE,'private ModelDownload.Way way(')
ok('BookService.mobile(' in way and 't.mobile' in way,'a load waits for Wi-Fi unless the owner allowed mobile data')
ok('ModelDownload.patiently(' in SERVICE and SERVICE.count('ModelDownload.patiently(')>=2,'models and picture packs go on by themselves after a break')
ok(all('Loads.ask(' in x for x in (PLUG,EARS)) and 'if (!BookService.mobile(c)) { go.accept(false); return; }' in LOADS,'with mobile data the owner is asked first, with Wi-Fi nobody asks')
free=[(name,m.group(1)) for name,code in texts for m in re.finditer(r'Loads\.begin\(([^;]*?), true\)',code)]
ok(len(free)==4 and sorted(x for x,_ in free)==['CreateStudio.java','EarsScreen.java','LoadCard.java','Viewer.java'],'only the small sharpeners and the key "Mobile data too" use mobile data without a question: '+str(free))
ok(all('sharpener' in body(CREATE,'private void sharpener(') for _ in (0,)) and 'pack = module();' in VIEW,'and those are the sharpeners')
ok('StudioService.JOBS.running()' not in MAIN and 'private boolean creating()' in MAIN,'a load never refuses a question about a picture; only something that is being made does')
ok('submit(' not in body(MAIN,'private void plugins()') and 'StudioService.submit(' in body(LOADS,'static StudioJobs.Job begin('),'she can answer while something is loaded')
# ---- the language model and the memory model need the owner; taking away needs a held button ----
mind=body(PLUG,'private final class Mind extends LoadCard.Thing')
ok(mind.index('h.owner(')<mind.index('"authorize_local_action"')<mind.index('Loads.ask('),'a new language model is loaded only after the owner confirmed')
gone=body(MAIN,'private void forgetModel(')
ok(gone.index('asOwner(')<gone.index('"authorize_local_action"')<gone.index('NativeChat.release();')<gone.index('ModelStore.remove(modelDir())') and gone.index('NativeChat.releaseEmbedding()')<gone.index('"semantic_clear"'),'removing: first the owner, then the engine lets go, then the file goes')
ok('new HoldButton(' in CARD and 'Lang.t("Hold to remove", "Zum Entfernen halten")' in CARD,'removing wants to be held')
taken=body(MAIN,'private void importModel(')
ok(taken.index('"authorize_local_action"')<taken.index('ModelStore.install(') and '"staged_model_info"' in taken and 'copy.read(in,advertised)' in taken and 'copy.over()' in taken,'a file of the owner is copied with visible progress and checked before it takes the place')
# ---- a question without a language model ----
lost=body(MAIN,'private void withoutMind(')
ok('giveBack(text);' in lost and 'plug.brain(' in lost and MAIN.count('put("no_mind",true)')==2 and MAIN.count('withoutMind(text)')==2,'the message goes back into its field and the window says what is missing')
ok('case MemoryPage.BOOKS:return books()>0;' in MAIN and 'rows.when(books, () -> host.is(BOOKS))' in java('MemoryPage'),'the place to read books appears when there is a book')
print('PASS update78 plugins',n,'checks')
