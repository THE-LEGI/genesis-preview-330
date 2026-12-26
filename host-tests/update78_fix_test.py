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

print('PASS update78 fix',n,'checks')
