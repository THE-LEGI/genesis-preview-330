"""Update 78, Java side: faults of the whole-app audit that were repaired, so they cannot come back."""
import os,re
ROOT=os.path.join(os.path.dirname(__file__),'..')
def src(*p):return open(os.path.join(ROOT,*p),encoding='utf-8').read()
J=('app','src','main','java','org','genesis','preview')
def java(name):return src(*J,name+'.java')
def body(text,start,end='\n    }'):
    """From this line to the end of its method."""
    a=text.index(start);return text[a:text.index(end,a)]
n=0
def ok(c,name):
    global n
    assert c,name
    n+=1
# Waiting screen notes and pictures (fault 4): only a damaged file may be deleted
INBOX=java('ScreenInbox')
ok('catch (javax.crypto.AEADBadTagException broken) { throw new Damaged(); }' in INBOX,'damaged means: the sealed content does not fit its key')
for m in ('static synchronized Picture nextPicture(Context c, java.util.Set<String> skip) {','static synchronized JSONArray read(Context c, int limit, java.util.List<File> used) {'):
    b=body(INBOX,m);ok('catch (Damaged broken) { f.delete(); }' in b and len(re.findall(r'\bf\.delete\(\)',b))==1 and 'catch (Exception | OutOfMemoryError later)' in b,'a file that cannot be opened right now stays: '+m[20:60])
ok('static synchronized SecretKey androidKey()' in java('MediaKeys'),'two threads at the first use do not create two keys')
# A tap leads to the right place; no other app can use these places
PLACES=java('Places')
ok('if (sent == null || !sent.equals(key(a))) return null;' in PLACES and 'new SecureRandom().nextBytes(b)' in PLACES and 'setAction(GO + place)' in PLACES and PLACES.count('PendingIntent.FLAG_IMMUTABLE')==2,'only an intent with the key of this installation opens a place')
print('PASS update78 java',n,'checks')
