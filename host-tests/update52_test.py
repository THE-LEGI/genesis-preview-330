"""Update 52: every small window of Gen has one look, with real buttons and list rows that read as tappable."""
import os,glob
ROOT=os.path.join(os.path.dirname(__file__),'..');DIR=os.path.join(ROOT,'app','src','main','java','org','genesis','preview')
def src(name):return open(os.path.join(DIR,name),encoding='utf-8').read()
STYLE=src('DialogStyle.java');JAVA=src('MainActivity.java');VIEW=src('Viewer.java')
n=0
def ok(cond,name):
    global n
    assert cond,name
    n+=1
ok('AlertDialog dialog=DialogStyle.watch(super.create());dialogs.add(dialog);' in JAVA,'every window of the app goes through the shared look')
ok(VIEW.count('DialogStyle.builder(a)')==3,'the browser windows too')
plain=[f for f in glob.glob(os.path.join(DIR,'*.java')) if 'new AlertDialog.Builder(' in open(f,encoding='utf-8').read() and not f.endswith('DialogStyle.java')]
ok(not plain,'no window is built without the shared look: '+str(plain))
ok('addOnAttachStateChangeListener' in STYLE and 'try { apply(dialog); } catch (RuntimeException ignored) {}' in STYLE,'the look is applied when the window appears and can never break a window')
ok('button(dialog.getButton(AlertDialog.BUTTON_POSITIVE), true, d);' in STYLE and 'b.setAllCaps(false)' in STYLE and 'b.setMinHeight(Math.round(48 * d))' in STYLE,'buttons look like buttons: main one filled, 48dp high')
ok('-android.R.attr.state_enabled' in STYLE,'a button that cannot be pressed looks switched off')
ok('setOnHierarchyChangeListener' in STYLE and 'child.setMinimumHeight(Math.round(56 * d))' in STYLE,'list choices are drawn as separate rows')
ok('setOnClickListener' not in STYLE and 'setText(' not in STYLE,'only the look changes, no text and no behaviour')
print('update52_test: '+str(n)+' checks passed')
