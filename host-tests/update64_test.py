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
ok('lineScroll.setHorizontalFadingEdgeEnabled(true)' in SCREEN and 'movesScroll.setVerticalFadingEdgeEnabled(true)' in SCREEN,'Update 78: soft edges show that there are more moves or words, instead of cut letters')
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
ok('frame.setBackground(backdrop());' in SCREEN and 'ChessTint.DUSK' not in SCREEN,'every chess page has the same background')
ok('GradientDrawable glass(float radius)' in SCREEN and 'LinearLayout card(String title)' in SCREEN and 'void gold(TextView t)' in SCREEN,'glass cards and one gold button style')
MENU=SCREEN[SCREEN.index('        void showMenu() {'):SCREEN.index('        void showArchive() {')]
ok(MENU.index('root.addView(nameCard());')<MENU.index('v -> newGame()')<MENU.index('card(Lang.t("Opponent", "Gegner"))')<MENU.index('card(Lang.t("Look", "Aussehen"))')<MENU.index('card(Lang.t("Sound", "Ton"))'),'start page: your card, Play, then Opponent, Look and Sound as cards')
ok('gold(play)' in MENU and 'gold(go)' in MENU and 'gold(keys[0])' in SCREEN,'Play, Continue and Rematch are the gold buttons')
ok('static int lead(ChessRules b, int human)' in SCREEN and 'lamps[1].setVisibility(' in SCREEN and 'opened.setText("📖  " + opening)' in SCREEN,'player bars show who is ahead and whose move it is; the opening is a label at the top')
ok('view.setClipToOutline(true); view.setElevation(dp(10));' in SCREEN,'the board has round corners and a shadow')
ok('class Meter extends View' in SCREEN and 'Lang.t("Earned", "Geschafft")' in SCREEN and 'Lang.t("Next: ", "Als Nächstes: ")' in SCREEN,'achievements: a ring, the closest open one, three filters, bars')
ok('eloChange = elo - was; gained = have.size() - had;' in SCREEN,'after a counted game the Elo change and new achievements are shown')
# Update 78: achievements and rules with a search
ok('new PillTabs(a, tint, names, 0, i -> { which[0] = i; fill.run(); })' in SCREEN and 'if (which[0] == 1 && !got || which[0] == 2 && got) continue;' in SCREEN and 'if (got != (pass == 0)) continue;       // earned ones first' in SCREEN,'the three filters of the achievements glide, and earned ones come first')
ok('old instanceof AwardRow ? (AwardRow) old : new AwardRow(Game.this)' in SCREEN and 'list.setAdapter(rows);' in SCREEN,'only the achievements on the screen are built, not all 250')
ok('ChessGuide.find(w.name() + " " + w.text(), words) != null' in SCREEN and 'ChessGuide.find(title + "\\n" + text, words)' in SCREEN and SCREEN.count('searchPage("')==2 and SCREEN.count('noHit()')==3,'both pages have a search and a friendly line when nothing is found')
ok('if (g.closeSearch()) return true;' in SCREEN and 'if (search != null) { search.open(false); search = null; } writing(false);' in SCREEN,'back closes the search first; leaving the page closes it too')
ok('(g.writing ? android.view.WindowInsets.Type.ime() : 0)' in SCREEN and 'SOFT_INPUT_ADJUST_RESIZE : android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING' in SCREEN,'only a page with a search makes room for the keyboard; the board never shrinks behind a window')
ok('scripts/host-tests.sh' in CI,'this test runs on GitHub')
print('PASS update64 %d checks'%count)
