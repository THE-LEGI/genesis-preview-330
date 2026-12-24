#!/usr/bin/env python3
"""Update 64: one line of moves, new in-game buttons, the full openings table, plain icons for taken pieces, clean-game rule in the rules."""
import os
ROOT=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
def src(n):return open(os.path.join(ROOT,'app','src','main','java','org','genesis','preview',n),encoding='utf-8').read()
count=0
def ok(cond,name):
    global count
    assert cond,name
    count+=1
SCREEN=src('ChessScreen.java');BOOK=src('ChessBook.java');GUIDE=src('ChessGuide.java')
CI=open(os.path.join(ROOT,'.github','workflows','android-build.yml'),encoding='utf-8').read()
GAME=SCREEN[SCREEN.index('        void refresh() {'):SCREEN.index('        void writeLine(')]
ok('score()' not in GAME and 'Not counted' not in GAME,'the score and the clean-game note are no longer shown in the game')
ok('final TextView tally = label(score()' in SCREEN,'the score stays on the start page')
ok('"Clean games", "Saubere Partien"' in GUIDE and 'Take back or Hint even once' in GUIDE,'the clean-game rule is a page of the rules')
ok('lineScroll = new HorizontalScrollView(a)' in SCREEN and 'line.setSingleLine(true)' in SCREEN and 'lineScroll.smoothScrollTo(' in SCREEN,'the moves stand in one line that is moved sideways and follows the game')
ok('BackgroundColorSpan' in SCREEN and '@Override public void onClick(View v) { stopReplay(); lookBack(to); }' in SCREEN,'the move on the board is marked; after the game a tap on a move shows it')
ok('static String face(String icon, String word) { return icon + "\\n" + word; }' in SCREEN and 'keys[i].setMaxLines(2)' in SCREEN,'buttons carry the icon above the word')
for icon,word in (('↩️','Take back'),('💡','Hint'),('🏠','Menu'),('🔄','Rematch'),('🗃️','Last games'),('✅','Solution')):
    ok('face("%s", Lang.t("%s"'%(icon,word) in SCREEN,'button '+word)
ok('chip("⏮"' in SCREEN and 'chip("⏭"' in SCREEN,'first and last move have their own buttons')
ok('ChessBook.title(shown != null ? shown : board, Lang.german())' in SCREEN and 'getAssets().open("chess/openings.txt")' in SCREEN,'the name above the board comes from the full table')
table=open(os.path.join(ROOT,'app','src','main','assets','chess','openings.txt'),encoding='utf-8').read().splitlines()
ok(len(table)>=3800 and all(l.count('|')==2 for l in table),'the table has at least 3,800 openings, each with moves, code and name')
ok('lichess-org/chess-openings' in BOOK and os.path.exists(os.path.join(ROOT,'scripts','openings','OpeningsTool.java')),'where the table comes from is written down, and the tool that builds it is kept')
ok('Typeface.createFromAsset(g.a.getAssets(), "chess/icons.ttf")' in SCREEN and os.path.getsize(os.path.join(ROOT,'app','src','main','assets','chess','icons.ttf'))<40000 and os.path.exists(os.path.join(ROOT,'docs','LICENSE-FreeFont-chess-icons.txt')),'taken pieces are plain chess icons from a small font inside the app, with its licence')
ok('g.shape(kind' not in SCREEN,'taken pieces no longer use the chosen piece set')
ok('BitmapShader' in SCREEN and 'PorterDuff.Mode.DST_IN' not in SCREEN,'small boards are drawn as one rounded shape, with no square left behind the corners')
ok('update64_test.py' in CI,'this test runs on GitHub')
print('PASS update64 %d checks'%count)
