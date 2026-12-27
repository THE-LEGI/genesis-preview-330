"""Update 56 (first part): formatting in every window, one bundle for all her notifications,
and a web self-test that asks a real test search instead of showing a harmless "HTTP 400"."""
import os,re,glob
ROOT=os.path.join(os.path.dirname(__file__),'..');J=os.path.join(ROOT,'app','src','main','java','org','genesis','preview')
def src(name):return open(os.path.join(J,name),encoding='utf-8').read()
MAIN=src('MainActivity.java');RICH=src('RichText.java');STYLE=src('DialogStyle.java');ONE=src('OneNotice.java')
CI=open(os.path.join(ROOT,'.github','workflows','android-build.yml'),encoding='utf-8').read()
n=0
def ok(cond,name):
    global n
    assert cond,name
    n+=1
# Formatting
ok('ChatFormat.inline(' in RICH and 'static boolean marked(CharSequence text)' in RICH and 'static String half(String notes, boolean german)' in RICH,'one formatter built on the chat rules')
ok('RichText.marked(shown)) m.setText(RichText.of(shown.toString(), d))' in STYLE and '!(shown instanceof android.text.Spanned)' in STYLE,'every window formats its text, already formatted text stays')
SETUP=src('SetupWindows.java');ok(SETUP.count('RichText.half(RemoteUpdates.notes(a), Lang.german())')==1 and not [f for f in glob.glob(os.path.join(J,'*.java')) if 'RemoteUpdates.notes(' in open(f,encoding='utf-8').read() and not f.endswith('SetupWindows.java')],'release notes are shown in the app language, and only in one place')
rule=re.compile(r'(?m)^\s*-{3,}\s*$')
notes=open(os.path.join(ROOT,'RELEASE_NOTES.md'),encoding='utf-8').read();parts=rule.split(notes,maxsplit=1)
ok(len(parts)==2 and len(parts[0].strip())>=40 and len(parts[1].strip())>=40,'release notes have a German and an English half')
# Notifications
count=0
for f in glob.glob(os.path.join(J,'*.java')):
    s=open(f,encoding='utf-8').read()
    for m in re.finditer(r'new Notification\.Builder\((\w+)\);',s):
        if os.path.basename(f)=='OneNotice.java':continue
        ok(s[m.end():m.end()+40].startswith('OneNotice.join('+m.group(1)+',b);'),'in the bundle: '+os.path.basename(f));count+=1
ok(count>=10,'all builders found: '+str(count))
ok('setGroupSummary(true)' in ONE and 'if (count < 2) { if (head) nm.cancel(SUMMARY); return; }' in ONE and 'GROUP_ALERT_CHILDREN' in ONE,'bundle head only with two or more notices, and it is silent')
ok('OneNotice.later(getApplicationContext());' in MAIN,'bundle is tidied when the app opens')
# Self-test
ok('"https://html.duckduckgo.com/html/").openConnection()' not in MAIN and 'Viewer.SEARCH_SITES[i]+"weather"' in MAIN,'a real test search on both services')
ok('any|=code<500' in MAIN and 'slows automatic searches right now' in MAIN,'plain words instead of a bare code')
# Brain
POLICY=src('GenerationPolicy.java');CAT=src('ModelCatalog.java')
ok('static int effort(String text)' in POLICY and 'never from who asks' in POLICY,'effort is counted from the text only')
ok('private void brainHint()' in MAIN and '(d,w)->plug.brain("")' in MAIN and 'p.getBoolean("hint56",false)' in MAIN,'bigger brain is offered once and downloaded only after a tap')
ok('"7485fe6f11af29433bc51cab58009521f205840f5b4ae3a32fa7f92e8534fdf5", 7000, true,' in CAT,'the large model counts as fitting for 8 GB phones')
ok('Thinking step by step' in MAIN and '.put("thinking",GenerationPolicy.effortName(policy.thinkBudget))' in MAIN,'she shows how long she thinks')
ok('scripts/host-tests.sh' in CI,'runs in CI')
print('update56 ok',n)
