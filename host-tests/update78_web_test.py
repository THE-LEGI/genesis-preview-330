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
ok('!StudioJobs.UPSCALE.equals(job.kind)' in body(JOBS,'private void runs('),'the sharpener shows no invented percentage')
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
ok('if (!downloading(p)) download(p); then.run();' in STUDIO,'after fetching the sharpener the picture is enlarged by itself')
ok('Viewer.play(a, viewer(), Uri.fromFile(copy), it.mime, it.title, null, null, copy::delete)' in STUDIO,'her videos play inside Gen, and the readable copy goes when the player closes')
ok('ImageStyles.recipe(p, style[0], prompt.getText().toString(), avoid.getText().toString(), false)' in STUDIO and 'if (!r.allowed()) { problem.setText(r.refusal);' in STUDIO,'the rules for pictures are asked as before')
print('PASS update78 web',n,'checks')
