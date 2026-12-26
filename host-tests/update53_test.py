"""Update 53: one ongoing notification for all of Gen's background parts, and her own mark in the phone's top bar."""
import os,glob,re
ROOT=os.path.join(os.path.dirname(__file__),'..');DIR=os.path.join(ROOT,'app','src','main','java','org','genesis','preview')
def src(name):return open(os.path.join(DIR,name),encoding='utf-8').read()
ONE=src('OneNotice.java');WORK=src('WorkService.java');SESSION=src('CreatorService.java');STUDIO=src('StudioService.java')
n=0
def ok(cond,name):
    global n
    assert cond,name
    n+=1
ok('static final int STUDIO = 0, WORK = 1, SESSION = 2, OWN = 3;' in ONE and 'new Notification[4]' in ONE and 'for (Notification n : SLOTS) if (n != null) return n;' in ONE,'the most important active part is the one shown')
for name,text,slot in (('work',WORK,'WORK'),('session',SESSION,'SESSION'),('studio',STUDIO,'STUDIO')):
    ok(re.search(r'startForeground\(OneNotice\.ID, ?OneNotice\.top\(OneNotice\.'+slot,text) and 'startForeground(NOTICE' not in text,name+' uses the shared notification place')
    ok('OneNotice.post(' in text and re.search(r'OneNotice\.clear\(this, ?OneNotice\.'+slot+r'\)',text),name+' updates the shared place and frees it when over')
    ok(not re.search(r'\.notify\(NOTICE, ?(s\.)?notification\(\)\)',text),name+' posts no ongoing notification of its own')
ok('if (next != null) nm.notify(ID, next);' in ONE,'when one part ends the next one takes the place again')
icon=open(os.path.join(ROOT,'app','src','main','res','drawable','ic_stat_gen.xml'),encoding='utf-8').read()
ok('<vector' in icon and icon.count('android:strokeColor="#FFFFFFFF"')==2 and '#00000000' in icon and not re.search(r'#(?!FFFFFFFF|00000000)[0-9A-Fa-f]{8}',icon),'her top-bar mark is one colour, as Android requires')
left=[os.path.basename(f) for f in glob.glob(os.path.join(DIR,'*.java')) if re.search(r'setSmallIcon\(android\.R\.drawable\.',open(f,encoding='utf-8').read())]
ok(not left,'every notification with a fixed icon carries her mark: '+str(left))
VIEW=src('Viewer.java');JAVA=src('MainActivity.java')
ok('static void progress(Context c,String line,int value){' in WORK and '.setProgress(permille>=0?1000:0,Math.max(0,permille),false)' in WORK and 'now-progressShown<700' in WORK,'the notification can show a loading bar and is not flooded with updates')
ok('b.setProgress(1000, Math.round(r.progress * 1000), false)' in STUDIO and 'StudioService.submit(c, StudioJobs.DOWNLOAD, name(e, p), t)' in src('Loads.java') and 'WorkService.progress(getApplicationContext(),toCard?Lang.t("Moving data to the memory card"' in JAVA and 'runOnUiThread(()->{if(!closed)store.over(good);});' in JAVA and 'WorkService.progress(a.getApplicationContext(), Lang.t("Downloading a file", "Lade eine Datei")' in VIEW,'model downloads, file downloads and moving data feed the bar')
ok('WORK.remove(this); WorkService.progress(a.getApplicationContext(), "", -1);' in VIEW and 'note="";permille=-1;' in WORK,'the bar goes away when the download is over')
ok('"Downloading a file"' in VIEW and 'fileName' not in WORK,'the notification names no file of a website')
import struct,hashlib
def png(path):
    with open(path,'rb') as f:d=f.read()
    assert d[:8]==b'\x89PNG\r\n\x1a\n',path
    return struct.unpack('>II',d[16:24]),hashlib.sha256(d).hexdigest()
RES=os.path.join(ROOT,'app','src','main','res')
sizes={'mdpi':(108,48),'hdpi':(162,72),'xhdpi':(216,96),'xxhdpi':(324,144),'xxxhdpi':(432,192)}
for d,(fore,legacy) in sizes.items():
    ok(png(os.path.join(RES,'mipmap-'+d,'ic_launcher_foreground.png'))[0]==(fore,fore) and png(os.path.join(RES,'mipmap-'+d,'ic_launcher.png'))[0]==(legacy,legacy),'app icon sizes are right: '+d)
ok(png(os.path.join(RES,'drawable-nodpi','genesis_face.png'))[0]==(288,288),'her picture in the app keeps its size')
print('update53_test: '+str(n)+' checks passed')
