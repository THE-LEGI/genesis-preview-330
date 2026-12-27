#!/usr/bin/env python3
"""Update 61: tidier chess start page, two more boards, no vibration, clear of the phone's bars."""
import os,re
ROOT=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
def src(n):return open(os.path.join(ROOT,'app','src','main','java','org','genesis','preview',n),encoding='utf-8').read()
count=0
def ok(cond,name):
    global count
    assert cond,name
    count+=1
SCREEN=src('ChessScreen.java');TINT=src('ChessTint.java');MANIFEST=open(os.path.join(ROOT,'app','src','main','AndroidManifest.xml'),encoding='utf-8').read()
CI=open(os.path.join(ROOT,'.github','workflows','android-build.yml'),encoding='utf-8').read()
START=SCREEN.index('        void showMenu() {');MENU=SCREEN[START:SCREEN.index('        void showArchive() {',START)]
ok('"Ruby", "Classic"' in TINT and 'static final int BOARDS = 14;' in TINT,'a red and a black-and-white board joined the collection')
ok('s = 1.2f - 0.6f * far' in SCREEN and 'item / 10 + gap' in SCREEN,'the board in the middle is twice the size of its neighbours and grows while scrolling')
ok('setOnApplyWindowInsetsListener' in SCREEN and 'WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout()' in SCREEN and 'v.setPadding(l, t, r, b)' in SCREEN,'no button lies under the phone bars')
ok('int have = MeasureSpec.getSize(h);' in SCREEN,'the board size leaves the room of the phone bars free')
ok('vibrate' not in SCREEN and 'Vibrator' not in SCREEN and 'VIBRATE' not in MANIFEST,'vibration is gone, with its permission')
ok('speed ==' not in SCREEN and 'animMs = dropped ? 0 : 210;' in SCREEN and '"Jump"' not in SCREEN,'pieces always move smoothly; the three buttons are gone')
ok('miniBoard(c, w, h, 2, ChessTint.LIGHT[peek[0]], ChessTint.DARK[peek[0]], dp(12));' in MENU and 'shownBoard' not in MENU,'the piece preview follows the chosen board with original colours too')
ok('tile("🪓", Lang.t("Attacker", "Angreifer"), Lang.t("White, moves first", "Weiß, zieht zuerst")' in MENU and 'tile("🛡", Lang.t("Defender", "Verteidiger"), Lang.t("Black", "Schwarz")' in MENU and 'tile("🎲", Lang.t("Random", "Zufall")' in MENU,'Attacker (White), Defender (Black) and Random, each with an icon')
ok('side = index == 0 ? 1 : index == 1 ? -1 : 0;' in MENU,'Attacker is White and Defender is Black')
ok(MENU.index('v -> newGame()')<MENU.index('Lang.t("Opponent", "Gegner")')<MENU.index('Lang.t("Look", "Aussehen")'),'Play comes first, settings below')
ok('choice(' not in MENU and 'style.addView(line(pickBoard));' in MENU and 'middle(pillsWide(worn))' in MENU and 'Math.min(wide, MeasureSpec.getSize(w))' in SCREEN,'buttons and the gliding choice are as wide as their words, not stretched')
ok('t.setMinWidth(dp(96));' in SCREEN and 'new LinearLayout.LayoutParams(dp(48), dp(48))' in MENU,'buttons stay big enough to tap')
for icon in ('🧩','🏅','🗃️','📖','🎨','🔊','🔇','✒️','↩️','💡','🏠','🔄','🔍','←'):ok(icon in SCREEN,'icon '+icon)
ok('new SquashSwitch(a, tint)' in MENU and 'tone.setChecked(sound.on);' in MENU and 'sound.on = on; if (on) sound.play(ChessSound.MOVE);' in MENU and '"On"' not in MENU,'sound is one switch, not two wide buttons')
# Update 78: the moving parts of the start page
ok(MENU.index('if (running) {')<MENU.index('new HoldButton(a, tint, "＋  " + Lang.t("Hold for a new game", "Halten: neue Partie")')<MENU.index('this::newGame')<MENU.index('v -> newGame()'),'while a match runs, a new game has to be held; without one a tap is enough')
ok(MENU.count('frames(')==2 and 'if (index == row.at) return; row.choose(index); pick.chosen(index);' in SCREEN,'opponent and side are tiles with one gliding frame; a tap on the chosen one does nothing')
ok('dye(); count("spins"); save(); for (Runnable r : recolour) r.run();' in MENU and 'recolour.clear();' in MENU,'another board gives the controls its colour without building the page again')
ok('new Thread(() -> {' in SCREEN[SCREEN.index('void dress('):SCREEN.index('int kept()')] and 'if (closed || mine != dressing) return; dressed = colours;' in SCREEN,'the piece pictures are coloured beside the screen, and late ones are ignored')
MAIN=src('MainActivity.java')
ok('case TIC_TAC_TOE:hideKeyboard();stopSpeech();TicTacScreen.open(this);return;' in MAIN and 'case CHESS:hideKeyboard();stopSpeech();ChessScreen.open(this);return;' in MAIN,'Games holds chess and Tic Tac Toe (built in Update 70)')
ok('scripts/host-tests.sh' in CI,'CI runs this test')
print('update61 ok',count)
