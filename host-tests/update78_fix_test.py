"""Update 78: small faults outside the main screen that were repaired, so they cannot come back. Offline only."""
import json,os,re,sys
ROOT=os.path.join(os.path.dirname(os.path.abspath(__file__)),'..')
sys.path.insert(0,os.path.join(ROOT,'app','src','main','python'))
def src(*p):return open(os.path.join(ROOT,*p),encoding='utf-8').read()
def java(name):return src('app','src','main','java','org','genesis','preview',name+'.java')
def body(text,start,end='\n    }'):
    """From this line to the end of its method."""
    a=text.index(start);return text[a:text.index(end,a)]
n=0
def ok(c,name):
    global n
    assert c,name
    n+=1

# ---- A · the shared controls ----
# Words that were shrunk to the exact width still lost their end on real phones: one function measures again and leaves some room (its numbers: MotionMathTest)
TABS,HOLD,BAR=java('PillTabs'),java('HoldButton'),java('ProgressButton')
ok('MotionMath.fit(s -> { p.setTextSize(s); return p.measureText(words); }, normal, room, least)' in java('Motion') and 'Motion.fit(one.getPaint()' in TABS and 'MotionMath.fit(s -> need(' in TABS,'the row of choices measures again')
for name,text in (('hold',HOLD),('progress',BAR)):
    ok('Motion.fit(p,' in body(text,'private void fit() {') and 'normal * room' not in text and 'room / ' not in body(text,'private void fit() {'),name+': no own formula for the size is left')
    ok('c.translate(getScrollX(), getScrollY()); face(c);' in text,name+': visible with a single line too')
    ok('@Override public int getBaseline()' in text and 'setMaxLines(1);' in text,name+': long words do not push it out of its row')
ok('c.translate(getScrollX(), getScrollY());' in TABS and 'FINGER = 48f' in TABS and 'setPadding(in, 0, in, 0)' in TABS and '(bar ? 60 : 48) * d' in TABS,'every choice can be touched over the full 48 dp')
ok('pick' not in body(TABS,'void select(int index) {'),'select moves the pill without telling anybody')
ok('PillTabs living(int index, View v, float dp)' in TABS and 'v.setClickable(false); v.setFocusable(false);' in TABS and 'IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS' in TABS,'a living view in place of a sign only shows something')
# The shapes that stand there while the music is read are those of the real rows and albums
MUSIC=java('MusicScreen')
ok('.plain(Row.HIGH, Row.ART,' in MUSIC and 'setMinimumHeight(p.dp(HIGH))' in MUSIC and 'p.dp(ART), p.dp(ART)' in MUSIC and '.lined(12, Card.words(this) + dp(14), 16)' in MUSIC and 'setHorizontalSpacing(dp(12)); grid.setVerticalSpacing(dp(14))' in MUSIC,'placeholders as high as the real ones')
# Windows are always dark: what the main screen wrote for its light theme becomes readable in all of them, and all of them close when the app locks
STYLE,INK=java('DialogStyle'),java('Ink')
def colour(text,name):return int(re.search(r'\b'+name+r'\s*=\s*0x([0-9A-Fa-f]{8})',text).group(1),16)
for here,there in (('WORDS','TEXT'),('QUIET','SOFT'),('ACCENT','ACCENT')):ok(colour(INK,here)==colour(STYLE,there),here+' is the colour of the windows')
def light(c):
    def one(v):v/=255;return v/12.92 if v<=0.04045 else ((v+0.055)/1.055)**2.4
    return 0.2126*one(c>>16&255)+0.7152*one(c>>8&255)+0.0722*one(c&255)
def contrast(a,b):x,y=sorted((light(a),light(b)));return (y+0.05)/(x+0.05)
for ground in ('CARD','ROW'):
    ok(contrast(colour(STYLE,'TEXT'),colour(STYLE,ground))>10 and contrast(colour(STYLE,'SOFT'),colour(STYLE,ground))>6 and contrast(colour(INK,'ACCENT'),colour(STYLE,ground))>5,'readable on '+ground)
ok(contrast(0x23212C,colour(STYLE,'CARD'))<1.3,'this was the fault: dark words on a dark window')
ok('dress(v, ROW)' in STYLE and 'dress(v, CARD)' in STYLE and 'addOnGlobalLayoutListener' in STYLE,'every row and every later content too')
CLOSE=body(STYLE,'static void closeOpen() {');ok('MADE' in CLOSE and 'isShowing()' in CLOSE and '.dismiss()' in CLOSE,'also a window that was opened in the moment of locking closes')
ok('Viewer.closeAll()' in java('MainActivity') and 'DialogStyle.closeOpen()' in java('MainActivity') and not re.search(r'new\s+PopupMenu|new\s+PopupWindow',''.join(java(x) for x in ('GalleryScreen','MusicScreen','ChessScreen','TicTacToe','Viewer') if os.path.exists(os.path.join(ROOT,'app','src','main','java','org','genesis','preview',x+'.java')))),'no menu that the shared style does not know')

# ---- B · privacy and storage ----
# What the screen shows is cleaned a second time before it becomes a note (the first time: ScreenPagesTest)
import native_screen as screen
for text in ('Passwort\nSommer2026!','Kennwort:\nhund und katze','Dein Code: 483 921','Your verification code is 77 12 93','TAN 183746','PIN 4711','Sicherheitscode 123','IBAN: DE89 3704 0044 0532 0130 00','api_key = 9fA7'):
    left=screen.scrub(text);ok(not re.search(r'\d',left) and 'Sommer' not in left and 'katze' not in left or left=='hund und katze','a secret stays behind: '+repr((text,left)))
for text in ('4111 1111 1111 1111','4111111111111111','DE89 3704 0044 0532 0130 00','AT61 1904 3002 3457 3201','•••• •••• •••• 4242','**** 4242','sk9aB3kd8Zq0pL2mN4vX7cR1tY6u'):
    left=screen.scrub('Bezahlt mit '+text+' am Montag');ok(left.startswith('Bezahlt mit [') and left.endswith('] am Montag'),'numbers of cards and accounts, and keys: '+left)
for text in ('Der Berg ist 2962 m hoch.','Am 12.03.2026 um 18:30 Uhr, Gleis 7','Der Film dauert 128 Minuten und kostet 12,99 Euro.','Rezept: 250 g Mehl, 3 Eier, 80 g Zucker','She learned to code in Berlin and wrote about it for years.'):
    ok(screen.scrub(text)==text,'ordinary text stays: '+text)
LEARN,SHOTS=java('ScreenLearnService'),java('ScreenShots')
ok('ScreenPages.page(' in body(LEARN,'private Look look(') and 'ScreenPages.words(text)' in LEARN and 'ScreenPages.privateTab(' in LEARN and LEARN.index('look(root, pkg, due)')<LEARN.index('ScreenInbox.add('),'the page decides, not only the app, and it decides before anything is kept')
ok(SHOTS.index('still.getAsBoolean()')<SHOTS.index('ScreenInbox.addPicture(') and 'alone()' in LEARN,'a picture is asked for again before it is kept')
ok('VAULT_LIMIT=RESOURCE_LIMIT;' in java('StoragePolicy') and 'StoragePolicy' not in src('app','src','main','python','native_backup.py'),'a large memory can be copied, checked and brought back')

# ---- C · single faults ----
MUSIC,TUNES=java('MusicService'),java('MusicScreen')
ok('quiet()' in body(MUSIC,'void onAudioFocusChange(') if 'void onAudioFocusChange(' in MUSIC else 'AUDIOFOCUS_LOSS' in MUSIC and 'private void quiet()' in MUSIC,'music that lost the sound for good gives it back')
ok('MusicRules.pass(' in body(MUSIC,'private void failed(') and 'skipped(' in MUSIC,'songs that cannot be played are named, and the list ends')
ok(re.search(r'LruCache<Long',MUSIC) and '.get(t.id)' in MUSIC,'the cover in the notice belongs to the song, not to its folder')
STUDIO,JOBS=java('StudioService'),java('StudioJobs')
ok("JOBS.progressFrom(" in STUDIO and '"tiling"' in STUDIO and '0.95f' not in STUDIO,'enlarging shows the squares that are done')
ok('StudioJobs.State.FAILED) announce(j);' in STUDIO and 'unfinished(' in STUDIO and 'failed ? FAILED_NOTICE : DONE_NOTICE' in STUDIO,'a creation that failed is announced, and it does not cover a finished one')
ok('notify(j)' in body(JOBS,'boolean cancel(') if 'boolean cancel(' in JOBS else 'else notify(j)' in JOBS,'stopping shows at once')
for name in ('Eyes','NativeMedia','ChessScreen','GalleryScreen','Viewer'):ok('Upright.' in java(name),name+': a photo stands the way it was taken')
builder=java('MainActivity').split('class PrivateDialogBuilder extends',1)[1].split('AlertDialog show()',1)[0];ok('setOnDismissListener(android.content.DialogInterface.OnDismissListener l){gone=l;return this;}' in builder and 'if(gone!=null)gone.onDismiss(d);' in builder.split('dialog.setOnDismissListener(d->{',1)[1][:80],'a window does what its caller wants when it closes: the photo of the camera goes')
VIEW=java('Viewer')
ok(VIEW.count('if (!dialog.isShowing()) return;')>=5 and 'private boolean over() { return closed || !dialog.isShowing(); }' in VIEW and 'if (closed || mine' not in VIEW,'an answer that comes after the window was closed opens nothing')
GALLERY=java('GalleryScreen')
ok('static boolean part(Context c)' in GALLERY and 'if (!ready && allowed(a)) start();' in GALLERY and 'if (has && !ready && allowed(a)) start();' in TUNES,'first visit: a permission given later is seen, and chosen pictures only are explained')
MANIFEST=src('app','src','main','AndroidManifest.xml')
ok('android:name=".GenApp"' in MANIFEST and 'SelfWork.language(' in java('GenApp'),'the language is known before any service or job runs')
ok('onConfigurationChanged' in java('GenApp') or 'Locale.getDefault()' not in next(l for l in java('SelfWork').splitlines() if 'static void language(' in l),'where the language of the phone counts, its change is noticed')
# Every notice leads to the place it speaks about: none opens the plain start screen
LEAD={'AutomaticUpdateJob':'Places.update(','UpdateJob':'Places.update(','BodyJob':'Places.BODY','CreatorService':'creator','ScreenLearnService':'Places.LEARN','StudioService':'Places.CREATE','WorkService':'Places.CHAT','SelfWorkNotice':'Places.STUDY','GenTile':'Places.STUDY','MusicService':'Places.MUSIC'}
for name,place in LEAD.items():ok(place in java(name),name+' leads to '+place)
ok(java('StudioService').count('.loads() ? Places.PLUGINS : Places.CREATE')==2 and 'case Places.PLUGINS:showTab(SETTINGS);plugins();break;' in java('MainActivity'),'a load leads to the plugins, a creation to the studio')
for name in LEAD:
    if name not in ('CreatorService',):ok('new Intent(this, MainActivity.class)' not in java(name) and 'new Intent(this,MainActivity.class)' not in java(name) and 'new Intent(c,MainActivity.class)' not in java(name),name+' has no plain start screen')
WIDGET=java('GenesisWidget');ok(all('Places.'+x in WIDGET for x in ('ASK','SPEAK','CREATE')),'the widget opens what its keys say')
# Every reason a creation can fail with has its German words (friendly() translates through ErrorsGerman)
ERRORS=java('ErrorsGerman');ENGINE=src('app','src','main','cpp','image_engine.cpp');CORE=java('ImageEngine')
said=set(re.findall(r'throw_engine\(env, (?:g_error\.empty\(\) \? )?"([^"]+)"',ENGINE))|set(re.findall(r'g_error = "([^"]+)"',ENGINE))
said|={a or b for a,b in re.findall(r'\? "([A-Z][^"]+)"|loadProblem = "([^"]+)"',CORE)}
for name in ('ImageEngine','ImageModels','MediaVault'):said|=set(re.findall(r'new (?:IOException|IllegalStateException)\("([^"]+)"\)',java(name)))
ok(len(said)>30,'the reasons are found')
for m in sorted(said-{'cancelled','out of memory'}):ok('m.put("'+m+'", "' in ERRORS,'German words for: '+m)

# ---- D · music goes on where it stopped ---- (what is kept and what a damaged file does: MusicMemoryTest)
HEARD=body(MUSIC,'static Track remembered(Context c) {')
ok('m.read()' in HEARD and HEARD.index('disk(app, m -> {')<HEARD.index('m.read()') and '.post(() -> {' in HEARD and 'DISK.execute(' in body(MUSIC,'private static void disk('),'the question is answered from the memory; the files are read by a worker')
ok('MusicService.remembered(c)' in TUNES and 'MusicService.rememberedAt(c)' in TUNES and 'MusicService.resume(c)' in TUNES and 'Lang.t("Continue: ", "Weiter: ")' in TUNES,'the page shows it as one row')
ok('getNoBackupFilesDir()' in MUSIC and 'title' not in re.sub(r'(?s)/\*.*?\*/|//[^\n]*','',java('MusicMemory')),'only numbers are kept, in the private storage')
for end_ in ('private void quit() {','@Override public void onDestroy() {'):ok('keep(this);' in body(MUSIC,end_) and body(MUSIC,end_).index('keep(this);')<body(MUSIC,end_).index('release();'),'the place is kept before the player is gone')

# --- the widget: a word is never cut, and the keys stay large enough ---
NAMES=re.findall(r'<TextView android:id="@\+id/widget_(?:ask|speak|create)_name"[^>]*/>',open(os.path.join(ROOT,'app/src/main/res/layout/genesis_widget.xml'),encoding='utf-8').read())
ok(len(NAMES)==3 and all('android:autoSizeTextType="uniform"' in x and 'android:maxLines="1"' in x and 'singleLine' not in x and 'wrap_content' not in x for x in NAMES),'a long word on a small widget gets smaller (Android ignores that with singleLine or wrap_content)')
ok('return lines>1||letters<=1.15f;' in java('GenesisWidget') and '||!room(lines,' in java('GenesisWidget'),'with large letters on a flat widget the keys get the height')
print('PASS update78 fix',n,'checks')
