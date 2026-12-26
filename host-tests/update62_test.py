#!/usr/bin/env python3
"""Update 62: Classic first, plain black and white taken pieces on a lighter band, You won, promotion tiles."""
import os
ROOT=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
def src(n):return open(os.path.join(ROOT,'app','src','main','java','org','genesis','preview',n),encoding='utf-8').read()
count=0
def ok(cond,name):
    global count
    assert cond,name
    count+=1
SCREEN=src('ChessScreen.java');TINT=src('ChessTint.java');CI=open(os.path.join(ROOT,'.github','workflows','android-build.yml'),encoding='utf-8').read()
ok('SHOWN = {13, 0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12}' in TINT and 'prefs.getInt("board", ChessTint.FIRST)' in SCREEN,'Classic is first in the strip and the board of a new installation')
ok('ChessTint.place(look)' in SCREEN and 'peek[0] = ChessTint.SHOWN[i];' in SCREEN,'the strip shows the new order while saved choices keep their board')
ok('bright ? ChessTint.TAKEN_WHITE : ChessTint.TAKEN_BLACK' in SCREEN and 'TAKEN_BLACK = 0xFF000000' in TINT,'taken pieces are plain white and plain black on every board')
ok('line.setBackground(glass(dp(16))); return line;' in SCREEN and 'panel(movesScroll);' in SCREEN,'a lighter band behind the taken pieces and the move list')
ok('String title = won ? Lang.t("You won!", "Du hast gewonnen!") :' in SCREEN and '" won!"' not in SCREEN,'the result card says You won')
ok('row.setSpan(new PieceSpan(ChessArt.piece(a, set, boardIndex(), me() * kinds[i]), dp(42), dp(14)), 0, 1, 0); rows[i] = row;' in SCREEN and '.setItems(rows, (d, i) -> play(board.find(from, to, kinds[i]))).show();' in SCREEN and 'final int[] kinds = {ChessRules.Q, ChessRules.R, ChessRules.B, ChessRules.N};' in SCREEN,'promotion: a list with the chosen piece in front of each word')
ok('originAt(to); DialogStyle.builder(a).setTitle(Lang.t("Promote the pawn to", "Bauer umwandeln in"))' in SCREEN,'Update 78: the promotion window stands beside the square of the pawn')
ok('for (String[] r : ChessGuide.PAGES)' in SCREEN and 'new Diagram(this, r[5], ChessGuide.dots(r[5], r[6]), ChessGuide.arrows(r[7]))' in SCREEN,'the rules page shows every page with its picture')
ok('medal.setText(ChessAwards.icon(w));' in SCREEN and 'ChessAwards.TIER[ChessAwards.tier(w)]' in SCREEN,'every achievement has a medal with its own picture')
ok('ChessGuideTest' in CI,'CI checks the rule pictures')
ok('frame.setBackground(backdrop());' in SCREEN and 'back.setColor(0x52000000)' in SCREEN,'the playing screen has the Dusk background with light bands')
ok('boolean matchRunning() { return inGame && puzzle == null && !viewing && board.status() == ChessRules.PLAYING; }' in SCREEN and 'if (g.matchRunning()) {' in SCREEN and 'else g.showMenu();' in SCREEN,'the back key never ends a running match; elsewhere it goes one step back')
ok('LinearLayout nameCard()' in SCREEN and 'static String initial(String name)' in SCREEN and 'IME_ACTION_DONE' in SCREEN and 'TYPE_TEXT_FLAG_CAP_WORDS' in SCREEN and '" / " + max' in SCREEN and 'field.setText("")' in SCREEN,'name: a card with a letter, and a window with counter, clear button and Done')
ok('Lang.t("Previous", "Zurück")' in SCREEN and 'Lang.t("Next", "Weiter") + "  →"' in SCREEN and '"Next open"' not in SCREEN and 'key(2, null, null); key(3, face("🏠", Lang.t("Menu", "Menü")), v -> showMenu());\n            view.invalidate();' in SCREEN,'puzzles: Previous, number, Next; and Hint, Solution, Menu on one line each')
ok('void say(String text)' in SCREEN and 'status.setText(out);' in SCREEN and SCREEN.count('status.setText(')==1,'the lines above the board have a strong first line')
ok('Lang.t("Spin", "Drehen")' not in SCREEN and 'Math.random() * ChessTint.BOARDS' not in SCREEN,'the random spin is gone')
ok('"✓  " + Lang.t("Selected", "Gewählt") : Lang.t("Select", "Wählen")' in SCREEN and 'if (peek[0] == look) return; look = peek[0];' in SCREEN,'scrolling only shows a board; Select makes it the board, and the chosen one says Selected')
ok('scripts/host-tests.sh' in CI,'CI runs this test')
print('update62 ok',count)
