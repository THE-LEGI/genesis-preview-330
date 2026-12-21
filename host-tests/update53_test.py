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
ok('static final int STUDIO = 0, WORK = 1, SESSION = 2;' in ONE and 'for (Notification n : SLOTS) if (n != null) return n;' in ONE,'the most important active part is the one shown')
for name,text,slot in (('work',WORK,'WORK'),('session',SESSION,'SESSION'),('studio',STUDIO,'STUDIO')):
    ok(re.search(r'startForeground\(OneNotice\.ID, ?OneNotice\.top\(OneNotice\.'+slot,text) and 'startForeground(NOTICE' not in text,name+' uses the shared notification place')
    ok('OneNotice.post(' in text and re.search(r'OneNotice\.clear\(this, ?OneNotice\.'+slot+r'\)',text),name+' updates the shared place and frees it when over')
    ok(not re.search(r'\.notify\(NOTICE, ?(s\.)?notification\(\)\)',text),name+' posts no ongoing notification of its own')
ok('if (next != null) nm.notify(ID, next);' in ONE,'when one part ends the next one takes the place again')
icon=open(os.path.join(ROOT,'app','src','main','res','drawable','ic_stat_gen.xml'),encoding='utf-8').read()
ok('<vector' in icon and icon.count('android:strokeColor="#FFFFFFFF"')==2 and '#00000000' in icon,'her top-bar mark is one colour, as Android requires')
left=[os.path.basename(f) for f in glob.glob(os.path.join(DIR,'*.java')) if re.search(r'setSmallIcon\(android\.R\.drawable\.',open(f,encoding='utf-8').read())]
ok(not left,'every notification with a fixed icon carries her mark: '+str(left))
VIEW=src('Viewer.java');JAVA=src('MainActivity.java')
ok('static void progress(Context c,String line,int value){' in WORK and '.setProgress(permille>=0?1000:0,Math.max(0,permille),false)' in WORK and 'now-progressShown<700' in WORK,'the notification can show a loading bar and is not flooded with updates')
ok('WorkService.progress(getApplicationContext(),Lang.t("Downloading ","Lade ")+e.label' in JAVA and 'WorkService.progress(getApplicationContext(),Lang.t("Moving data to the memory card"' in JAVA and 'WorkService.progress(a.getApplicationContext(), Lang.t("Downloading a file", "Lade eine Datei")' in VIEW,'model downloads, file downloads and moving data feed the bar')
ok('bar.setIndeterminate(false); WorkService.progress(a.getApplicationContext(), "", -1);' in VIEW and 'note="";permille=-1;' in WORK,'the bar goes away when the download is over')
ok('"Downloading a file"' in VIEW and 'fileName' not in WORK,'the notification names no file of a website')
print('update53_test: '+str(n)+' checks passed')
