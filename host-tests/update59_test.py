"""Update 59: chess grows. Openings and the look back are tested in ChessBookTest.java; this checks the wiring on the screen."""
import os,re
ROOT=os.path.join(os.path.dirname(__file__),'..');J=os.path.join(ROOT,'app','src','main','java','org','genesis','preview')
def src(name):return open(os.path.join(J,name),encoding='utf-8').read()
SCREEN=src('ChessScreen.java');BOOK=src('ChessBook.java');REVIEW=src('ChessReview.java');BRAIN=src('ChessBrain.java');TINT=src('ChessTint.java')
CI=open(os.path.join(ROOT,'.github','workflows','android-build.yml'),encoding='utf-8').read()
n=0
def ok(cond,name):
    global n
    assert cond,name
    n+=1
for name,text in (('book',BOOK),('review',REVIEW)):
    ok('import android' not in text and 'android.' not in text,name+' is plain Java')
    ok(not re.search(r'java\.net|HttpsURLConnection|WebView|NativeChat|bridge',text),name+' needs no network or model')
ok(not re.search(r'java\.net|HttpsURLConnection|WebView|NativeChat|bridge|call\(',SCREEN),'the screen still uses no network, model or bridge')
# Openings: she uses them, and the name is shown
ok('final int known = ChessBook.move(board, new java.util.Random(System.nanoTime()));' in SCREEN and 'm = known != 0 ? known : b.choose(lv);' in SCREEN,'she plays an opening she knows, else she thinks')
ok('board.legalList().contains(found)' in SCREEN,'every move of hers is checked against the rules before it is played')
ok('ChessBook.name(shown != null ? shown : board)' in SCREEN,'the opening name is shown')
# Special moves from either piece, marked in gold
ok('else if (castle && rook && rookOf(m[i]) == s) addTarget(ChessRules.from(m[i]), m[i], true);' in SCREEN,'castling from the rook')
ok('if (castle) addTarget(rookOf(m[i]), m[i], true);' in SCREEN,'castling by king then rook')
ok('(f & ChessRules.F_EP) != 0 || ChessRules.promo(m[i]) != 0' in SCREEN and 'paint.setColor(GOLD); c.drawCircle' in SCREEN,'en passant, promotion and castling are marked in gold')
# Feel
ok('animMs = dropped || speed == 0 ? 0 : speed == 1 ? 110 : 210;' in SCREEN and 'postInvalidateOnAnimation();' in SCREEN,'pieces slide, with a speed setting')
ok('case MotionEvent.ACTION_MOVE:' in SCREEN and 'g.dropped = true; g.tap(s);' in SCREEN,'a piece can be dragged')
ok('else if (from < 0 && s >= 0) g.tap(s);' in SCREEN,'tap-tap still works')
ok('performHapticFeedback' in SCREEN and 'prefs.getBoolean("vibrate", true)' in SCREEN and 'VIBRATE' not in SCREEN,'light vibration without a new permission, and it can be turned off')
ok('Lang.t("Confirm' not in SCREEN and 'confirm move' not in SCREEN.lower(),'no confirm-move step (the owner refused it)')
ok('void card(Canvas c, long now)' in SCREEN and 'PARTY' in SCREEN,'result card and confetti at the end')
# Taken pieces: design A, no numbers, two tones from the board
ok('private static final class TakenView' in SCREEN and 'new TakenView(this, true)' in SCREEN and 'new TakenView(this, false)' in SCREEN,'two rows of taken pieces')
TAKEN=SCREEN.split('private static final class TakenView')[1].split('private static final class BoardView')[0]
ok('drawText' not in TAKEN and '"+' not in TAKEN,'no plus number in the rows')
ok('ORDER = {ChessRules.Q, ChessRules.R, ChessRules.B, ChessRules.N, ChessRules.P}' in TAKEN,'sorted by value')
ok('ChessTint.tones(look)[bright ? 0 : 1]' in SCREEN and 'static int[] tones(int board)' in TINT,'tones come from the board colour')
# Analysis
ok('ChessReview.run(game, 4, 350,' in SCREEN and 'judging.cancel()' in SCREEN,'analysis runs beside the screen and stops when the screen is left')
ok('Lang.t("Accuracy: you ", "Genauigkeit: du ")' in SCREEN and 'ChessReview.labelName(seen.label)' in SCREEN and 'seen.why' in SCREEN,'accuracy, a label per move and the explanation are shown')
ok('only as good as her own search' in REVIEW,'the limits of her judgement are stated')
ok('int scoreOf(int move, int depth)' in BRAIN and 'lastScore = foundScore' in BRAIN,'the brain can judge a given move')
# Last games
ok('now.length() < 20' in SCREEN and 'void showArchive()' in SCREEN and 'void openOld(' in SCREEN,'the last twenty games are kept and can be opened')
ok('if (!viewing) {' in SCREEN and 'if (viewing) { viewing = false; load(); }' in SCREEN,'looking at an old game never replaces the game in progress')
ok('if (!old.legalList().contains(m)) break;' in SCREEN,'an old game is replayed move by move and checked')
ok('static String cleanName(String raw)' in SCREEN and 'LengthFilter(16)' in SCREEN and 'prefs.edit().putString("name", name).apply()' in SCREEN,'a player name: short, one line, kept on the phone')
ok('root.addView(named(takenBottom, player()));' in SCREEN and 'root.addView(named(takenTop, "Gen"));' in SCREEN,'the names stand beside the rows of taken pieces')
ok(SCREEN.count('Lang.t(')>=75,'both languages')
ok('ChessBookTest' in CI and 'update59_test.py' in CI,'tests run in CI')
print('update59 ok',n)
