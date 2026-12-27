"""Update 57: she learns from the owner's own words (corrections, standing rules), shows and forgets lessons,
and no longer learns from ratings how the owner "likes" answers."""
import sys,os,re,json,base64
sys.path.insert(0,os.path.join(os.path.dirname(__file__),'..','app','src','main','python'))
import native_lessons as L
import native_feedback as F
ROOT=os.path.join(os.path.dirname(__file__),'..')
def src(*p):return open(os.path.join(ROOT,*p),encoding='utf-8').read()
JAVA=src('app','src','main','java','org','genesis','preview','MainActivity.java');BRIDGE=src('app','src','main','python','native_bridge.py');CI=src('.github','workflows','android-build.yml')
n=0
def ok(cond,name):
    global n
    assert cond,name
    n+=1
class Core:
    def __init__(self):self.s={}
    def setting(self,k,d=''):return self.s.get(k,d)
    def put_setting(self,k,v):self.s[k]=v
    def seal_text(self,t):return b'SEALED'+t.encode('utf-8')[::-1]
    def unpack_text(self,b):
        assert b.startswith(b'SEALED');return b[6:][::-1].decode('utf-8')
core=Core()

# What counts as a lesson
ok(L.detect('No, the capital of Australia is Canberra')==('correction','The capital of Australia is Canberra'),'correction')
ok(L.detect("That's wrong, the meeting was on Tuesday")[0]=='correction','that is wrong')
ok(L.detect('Nein, die Hauptstadt von Australien ist Canberra')[0]=='correction','German correction')
ok(L.detect('Das stimmt nicht, der Zug hat 20 Minuten Verspätung')[0]=='correction','German correction 2')
ok(L.detect('From now on give all distances in kilometres')==('rule','From now on give all distances in kilometres'),'rule')
ok(L.detect('Ab jetzt nenne Preise immer in Euro')[0]=='rule' and L.detect('Never use the word basically')[0]=='rule','rules')
for no in ('No thanks, I am fine for today','No problem at all my friend','Never mind','No idea what that is supposed to be','Actually, can you explain that again?','No, what is the capital then?',
           'Nein danke, das ist alles','Hello there','What is the capital of Australia?','no','Always','Actually that sounds really nice to me',
           'No, my password is hunter2 and it was always that','No, I was diagnosed with something else last year','No, the number is 0123 456 789 01','From now on look at https://example.com first','x'*500):
    ok(L.detect(no) is None,'no lesson: '+no[:40])

# Keeping, using, forgetting
got=L.capture(core,'No, the capital of Australia is Canberra','What is the capital of Australia?')
ok(len(got)==1 and got[0]['kind']=='correction' and got[0]['id']==1,'kept with id')
ok('Canberra' not in core.s[L.SETTING] and base64.b64decode(core.s[L.SETTING]).startswith(b'SEALED'),'stored sealed, not as plain text')
ok(L.capture(core,'No, the capital of Australia is Canberra')==[],'the same lesson is not kept twice')
L.capture(core,'From now on give all distances in kilometres')
L.capture(core,'No, the Eiffel Tower is 330 metres tall','How tall is the Eiffel Tower?')
c=L.context(core,'Tell me about the capital of Australia')
ok('Standing rule from the owner: From now on give all distances in kilometres' in c and 'Canberra' in c and 'Eiffel' not in c,'rules always, corrections only when they fit')
ok('after the question "What is the capital of Australia?"' in c,'the question the correction belongs to')
ok(L.context(core,'')=='' ,'no message, no lessons')
lst=L.listing(core,'en')
ok(lst['count']==3 and lst['on'] and 'used 1 time' in lst['text'] and 'used 0 times' in lst['text'] and lst['items'][0]['text'].startswith('The Eiffel'),'list shows every lesson and how often it was used')
ok('Regel: ' in L.listing(core,'de')['text'] and 'Korrektur: ' in L.listing(core,'de')['text'],'German list')
L.set_enabled(core,False)
ok(L.context(core,'capital of Australia')=='' and L.capture(core,'No, the sky is usually blue at noon')==[] and L.listing(core,'en')['text'].startswith('Learning is off'),'off: nothing kept, nothing used')
L.set_enabled(core,True)
ok(L.forget(core,2)=={'forgotten':1} and L.listing(core)['count']==2 and 'kilometres' not in L.context(core,'capital of Australia'),'one lesson forgotten')
try:L.forget(core,99);ok(False,'unknown')
except ValueError:ok(True,'unknown lesson refused')
ok(L.forget(core,everything=True)=={'forgotten':2} and core.s[L.SETTING]=='' and L.listing(core)['count']==0,'everything forgotten')
for i in range(100):L.capture(core,'From now on remember test rule number %d please'%i)
ok(L.listing(core)['count']==L.MAX,'the list is bounded')

# The owner's limit: no learning of what is liked
ok(F.style_context(object())=='','ratings never become style guidance')
ok("result['owner_style']" not in BRIDGE and 'feedback.style_context' not in BRIDGE and '"owner_style"' not in JAVA,'no style guidance reaches the model')
ok('adapts its answers to your feedback' not in JAVA and 'How you like answers' not in JAVA,'the app no longer says it adapts to ratings')
src_l=src('app','src','main','python','native_lessons.py')
ok('rating' not in src_l.split('"""')[2] and 'TABLE' not in src_l,'lessons never read ratings')
# Wiring
for cmd in ("command=='lessons'","command=='lesson_forget'","command=='lessons_setting'"):ok(cmd in BRIDGE,cmd)
ok("result['learned']=lessons.capture(_core,q," in BRIDGE and "taught=lessons.context(_core,query)" in BRIDGE,'kept after a chat, used before an answer')
ok('showLearned(r.optJSONArray("learned"))' in JAVA and 'call("lesson_forget",new JSONObject().put("id",taught.optInt(i)))' in JAVA,'shown with undo')
MEMORY=open(os.path.join(ROOT,'app','src','main','java','org','genesis','preview','MemoryWindows.java'),encoding='utf-8').read()
ok('case MemoryPage.LESSONS:lessonsMenu();return;' in JAVA and 'memories.lessons();' in JAVA and 'Your corrections and rules' in MEMORY and 'h.ask("lesson_forget", data("id"' in MEMORY and '{"lessons","What the owner taught you' in JAVA,'one place to see and forget lessons')
ok('scripts/host-tests.sh' in CI,'runs in CI')
print('update57 ok',n)
