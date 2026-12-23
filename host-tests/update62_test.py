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
ok('ChessTint.place(look)' in SCREEN and 'look = ChessTint.SHOWN[i];' in SCREEN,'the strip shows the new order while saved choices keep their board')
ok('bright ? ChessTint.TAKEN_WHITE : ChessTint.TAKEN_BLACK' in SCREEN and 'TAKEN_BLACK = 0xFF000000' in TINT,'taken pieces are plain white and plain black on every board')
ok('panel(line); return line;' in SCREEN and 'panel(movesScroll);' in SCREEN,'a lighter band behind the taken pieces and the move list')
ok('String title = won ? Lang.t("You won!", "Du hast gewonnen!") :' in SCREEN and '" won!"' not in SCREEN,'the result card says You won')
ok('art.setImageBitmap(ChessArt.piece(a, set, boardIndex(), human * kind));' in SCREEN and 'tile.setOnClickListener(v -> { if (box[0] != null) box[0].dismiss(); play(board.find(from, to, kind)); });' in SCREEN,'promotion shows the chosen pieces in their chosen colours')
ok('update62_test.py' in CI,'CI runs this test')
print('update62 ok',count)
