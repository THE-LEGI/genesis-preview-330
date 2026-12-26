# Update 78: the Create page and her web window: lasting job cards, nothing decrypted on the user-interface thread, every creation reachable, finished controls.
import os,re
ROOT=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
def src(name):return open(os.path.join(ROOT,'app','src','main','java','org','genesis','preview',name),encoding='utf-8').read()
n=0
def ok(c,name):
    global n
    if not c:raise SystemExit('FAIL '+name)
    n+=1
def body(code,head):
    """The text of one method, from its head to its closing brace."""
    at=code.index(head);i=code.index('{',at);deep=0
    for k in range(i,len(code)):
        deep+=(code[k]=='{')-(code[k]=='}')
        if deep==0:return code[at:k+1]
def around(code,at):
    """Which thread the code at this place runs on: the innermost WORK.execute( or main.post( that is still open there."""
    open_=[]
    for m in re.finditer(r"""'(?:\\.|[^'\\])'|"(?:\\.|[^"\\])*"|//[^\n]*|[()]""",code[:at]):
        if m.group()=='(':open_.append(re.search(r'[\w.]*$',code[max(0,m.start()-40):m.start()]).group())
        elif m.group()==')' and open_:open_.pop()
    hits=[x for x in open_ if x.endswith('.execute') or x.endswith('main.post')]
    return ('work' if hits[-1].endswith('.execute') else 'screen') if hits else 'screen'
STUDIO=src('CreateStudio.java');JOBS=src('JobCards.java');MADE=src('Creations.java');SERVICE=src('StudioService.java')
# ---- job cards ----
ok('Card c = cards.get(j.id);' in JOBS and 'if (c == null) { c = new Card(j); cards.put(j.id, c);' in JOBS and 'removeAllViews' not in JOBS,'a job keeps its card; nothing is rebuilt at a progress event')
ok('told.compareAndSet(false, true)' in STUDIO,'many progress events lead to one update')
side=body(JOBS,'private void side(')
ok('stop.isPressed()' in side and 'new HoldButton(' in side and 'if (load) { cancel = CreateStudio.quiet(' in side,'the button under the finger stays; a picture wants to be held, a download stops with a tap')
ok('StudioService.cancel(job.id)' in body(JOBS,'private void end()'),'holding really cancels the job')
ok('StudioJobs.UPSCALE.equals(job.kind) ? job.progress > 0f' in body(JOBS,'private void runs(') and '!first && j.progress <= 0f ? -1f' in body(src('Viewer.java'),'private void update(') and '* done / total' in body(SERVICE,'private ImageEngine.Picture upscale('),'the sharpener shows no invented percentage: only the squares that are really done count')
# ---- creations ----
ok('vault.list(' not in STUDIO and '.list(null' not in MADE and '.list(null' not in STUDIO,'the whole vault is never decrypted for the page')
for name,code in (('CreateStudio',STUDIO),('Creations',MADE)):
    for call in ('v.readBytes(','v.read(it.id','v.meta(','v.rename('):
        for m in re.finditer(re.escape(call),code):
            ok(around(code,m.start())=='work',name+': '+call+') runs on a worker thread')
ok('STEP = 60' in MADE and 'shown += STEP' in MADE and 'Lang.t("Show more (", "Mehr zeigen (")' in MADE,'older creations can be reached, sixty more at a time')
ok('if (mine != turn) return;' in MADE and 'if (v == vault && all.contains(id)) took(' in MADE,'late answers are ignored')
ok('new SearchExpand(' in MADE and 'words.get(id)' in MADE,'creations can be searched by name and wish')
remove=body(STUDIO,'private View remover(')
ok('new HoldButton(' in remove and remove.index('v.delete(it.id)')<remove.index('b[0]::again')<remove.index('creations.removed(it.id)'),'deleting wants to be held, and a failure takes the word back')
ok('.put("avoid", t.negative)' in SERVICE and '.put("sharpen", t.upscale)' in SERVICE and '.put("format",' in SERVICE,'a picture remembers what the owner had chosen')
again=body(STUDIO,'private void again(')
ok('t.negative = x.optString("avoid")' in again and 't.upscale = x.optInt("sharpen")' in again and 'x.optString("format")' in again,'"Same again" brings all of it back')
ok('sharpener(factor); StudioService.UpscaleTask t = new StudioService.UpscaleTask();' in STUDIO and 'boolean needed = ' in SERVICE and 'if (!loads && x.needed && !x.finished()) return null;' in src('StudioJobs.java'),'a sharpener that is missing loads by itself, and the picture that was asked for waits for it')
ok('Viewer.play(a, viewer(), Uri.fromFile(copy), it.mime, it.title, null, null, copy::delete)' in STUDIO,'her videos play inside Gen, and the readable copy goes when the player closes')
ok('ImageStyles.recipe(p, style[0], prompt.getText().toString(), avoid.getText().toString(), false)' in STUDIO and 'if (!r.allowed()) { problem.setText(r.refusal);' in STUDIO,'the rules for pictures are asked as before')
# her web window, the lists and the downloads
VIEW=src('Viewer.java');FETCH=src('FetchWindow.java');LIST=src('FileList.java');COVER=src('LoadCover.java');UP=src('WebUpload.java');SAVER=src('PictureSaver.java');MAIN=src('MainActivity.java')
ok('static boolean working() { return !WORK.isEmpty(); }' in VIEW and 'default void idle() {}' in VIEW and re.search(r'void finish\(\) \{ finished = true; WORK\.remove\(this\);',VIEW),'she only counts as working while a visit, a download or a saved sound runs, and that ends before anything else is told')
ok('era++' in body(VIEW,'static void closeAll()') and 'OPEN.clear(); WORK.clear();' in body(VIEW,'static void closeAll()') and 'Viewer.track(dialog, true)' in FETCH and 'h.idle(); if (mine != era) return;' in body(VIEW,'private static void collectFull('),'after everything was closed at once (the app was locked) no list comes up any more')
ok('v.onStopped = h::idle;' in body(VIEW,'private static void fullPicture('),'a stopped visit for one picture is told, too')
load=body(VIEW,'private static final class Load')
ok('ViewerRules.goesOn(' in load and 'setRequestProperty("Range"' in load and 'Lang.t("Go on", "Weiter laden")' in load,'a stopped or broken download can go on with the part that is missing')
ok('h.idle();' in load and 'WORK.add(this)' in load and load.count('new HoldButton')==0,'a download can be stopped with one tap at any time')
ok('new ProgressButton(' in FETCH and 'setProgress(' not in VIEW.replace('seek.setProgress(',''),'one kind of progress: the button that fills')
mine=body(VIEW,'static void myFiles(')
ok('if (!loaded) return;' in body(LIST,'private void fill(') and mine.count('nothing')==5 and re.search(r'new Thread\(\(\) -> \{\s*final List<List<Object>> fresh.*?saved\(a, k\)',mine,re.S),'"Nothing saved" is only said when the phone has been read, and it is read beside the user interface')
ok('lists.get(kind).remove(f); files[0].show(lists);' in mine and 'myFiles(a' not in mine and '.unsure()' in mine,'a deleted file leaves its list; the window stays where it is')
ok('Origin.menu(' not in VIEW and VIEW.count('above(')==3 and 'track(d, true)' in body(VIEW,'private static AlertDialog above('),'the small menus and questions of her windows close with them when the app is locked')
ok('new ListView(' in LIST or 'extends ListView' in LIST,'only the rows that are seen are built')
ok('SearchExpand' in LIST and 'PillTabs' in LIST and 'SkeletonFrame' in LIST,'the lists have their sliding choice, a search and the shape of rows while they load')
ok('android.provider.MediaStore.Downloads.getContentUri(volume)' in VIEW and 'DIRECTORY_DOWNLOADS' in SAVER and 'MediaStore.Downloads' in SAVER,'documents go to the Download folder and are found again among her files')
ok('WebUpload.ask(' in VIEW and 'WebUpload.answer(null)' in VIEW and 'ACTION_GET_CONTENT' in UP and 'requestPermissions(' not in UP,'a website can be given a file, without a new permission; closing the page answers it with nothing')
ok('ViewerRules.secure(' in VIEW and 'ViewerRules.refused(' in VIEW and 'ViewerRules.typed(' in VIEW,'an old address is opened protected, a link she does not follow is explained, words in the address field are searched')
for name in ('static void savedPicture(','private static void picture(','static void watch('):ok(any('new LoadCover(' in body(VIEW[m.start():],name) for m in re.finditer(re.escape(name),VIEW)),'something stands there until it has loaded: '+name)
ok('MEDIA_INFO_VIDEO_RENDERING_START' in VIEW and 'keys.show(bar)' in VIEW,'the players show their picture and their keys when they can really play')
sites={'duckduckgo':'DuckDuckGo','mojeek':'Mojeek','bing':'Bing'};used=re.findall(r'https://(?:html\.|www\.)?(\w+)\.com/',re.search(r'SEARCH_SITES = \{[^}]*\}',VIEW).group(0));ok(len(used)==3 and all(u in sites for u in used),'the search sites are the known ones')
asked=[l for l in MAIN.split('\n') if 'Lang.t(' in l and 'Mojeek' in l and 'DuckDuckGo' in l];ok(len(asked)>=3 and all(sites[u] in l for l in asked for u in used),'every question before a search names every site she may use')
print('PASS update78 web',n,'checks')
