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
# Locking: every window goes, also the small ones and a game
STYLE=java('DialogStyle')
ok('SHOWN.remove(dialog); SHOWN.add(dialog);' in STYLE and 'onViewDetachedFromWindow(View v) { SHOWN.remove(dialog); }' in STYLE and 'static void closeOpen() {' in STYLE,'all windows of the shared style are known while they are on the screen')
ok('d.show(); Viewer.track(d, true);' in java('Sandbox') and 'Viewer.track(d, false); w.loadUrl("about:blank"); w.destroy();' in java('Sandbox'),'a game is a known window too')
QUICK=java('BiometricVault');unlock=body(QUICK,'static void unlock(Activity a, Done done) {')
ok('} catch (Exception e) { trouble(a, done); return; }' in unlock and 'catch (javax.crypto.IllegalBlockSizeException busy) { trouble(a, done); }' in unlock and 'if (times < 5)' in QUICK and 'remove(DATA).remove(TROUBLE)' in QUICK,'a key store that does not answer once does not turn quick unlock off')
# Nothing that is being saved is swept away; the chat model and a picture model are never loaded together
ok("if (f.lastModified() < hourAgo) f.delete();" in body(java('MediaVault'),'void cleanup() {'),'only old part files are swept away')
ok('MainActivity' not in java('MediaVault') and 'void forget() { synchronized (known) { known.clear(); } }' in java('MediaVault') and 'return k.item;' in body(java('MediaVault'),'private Item entry(MediaVault reader, String id)'),'the gallery reads an entry once until Gen locks')
STUDIO=java('StudioService');pic=body(STUDIO,'private void picture(StudioJobs.Job j, PictureTask t, MediaVault vault)');up=body(STUDIO,'private void upscaleItem(StudioJobs.Job j, UpscaleTask t, MediaVault vault)')
ok(pic.index('makeRoom(j);')<pic.index('ImageEngine.load(') and up.index('makeRoom(j);')<up.index('upscale(j,') and 'NativeChat.release();' in body(STUDIO,'private void makeRoom(StudioJobs.Job j)'),'the chat model leaves the memory before a picture model comes in')
ok(pic.count('if (j.cancel.get()) throw new IOException("cancelled");')>=2 and 'if (j.cancel.get()) throw new IOException("cancelled");' in up,'Cancel while sharpening counts')
print('PASS update78 java',n,'checks')
