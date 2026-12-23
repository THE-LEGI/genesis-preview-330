"""Update 60: chess puzzles, achievements, numbers and Elo. The rules are tested in ChessAwardsTest and ChessPuzzlesTest; this checks the wiring."""
import os,re
ROOT=os.path.join(os.path.dirname(__file__),'..');J=os.path.join(ROOT,'app','src','main','java','org','genesis','preview')
def src(name):return open(os.path.join(J,name),encoding='utf-8').read()
SCREEN=src('ChessScreen.java');AWARDS=src('ChessAwards.java');PUZZLES=src('ChessPuzzles.java')
CI=open(os.path.join(ROOT,'.github','workflows','android-build.yml'),encoding='utf-8').read()
n=0
def ok(cond,name):
    global n
    assert cond,name
    n+=1
for name,text in (('awards',AWARDS),('puzzles',PUZZLES)):
    ok('import android' not in text and 'android.' not in text,name+' is plain Java')
    ok(not re.search(r'java\.net|HttpsURLConnection|WebView|NativeChat|bridge',text),name+' needs no network or model')
ok(not re.search(r'java\.net|HttpsURLConnection|WebView|NativeChat|bridge|call\(',SCREEN),'the screen still uses no network, model or bridge')
# Puzzles: all open at any time, no timer, no streak pressure
FILE=os.path.join(ROOT,'app','src','main','assets','chess','puzzles.txt')
lines=[l for l in open(FILE,encoding='utf-8').read().split('\n') if l.strip()]
ok(len(lines)==1500 and all(l.count('|')==2 for l in lines),'1,500 puzzles ship inside the app')
ok(os.path.getsize(FILE)<300*1024,'the puzzle file is small')
PZ=SCREEN.split('// ---------- Update 60: puzzles ----------')[1].split('// ---------- Update 60: achievements and numbers ----------')[0]
ok(not re.search(r'(?i)timer|countdown|deadline|per day|daily|streak',PZ),'no timer, no daily limit, no streak in the puzzles')
ok('void askNumber()' in PZ and 'showPuzzle(nextOpen())' in PZ and 'showPuzzle(puzzleAt - 1)' in PZ and 'showPuzzle(puzzleAt + 1)' in PZ,'any puzzle can be opened: by number, next open, back and forward')
ok('ChessPuzzles.right(puzzle, board, puzzleStep, m)' in PZ and 'if (puzzle != null) { puzzleMove(m); return; }' in SCREEN,'a puzzle move is checked by the puzzle rules')
ok('if (!viewing && puzzle == null) {' in SCREEN and 'if (viewing || puzzle != null) { viewing = false; puzzle = null; load(); }' in SCREEN,'a puzzle never replaces the game in progress')
ok('prefs.edit().putString("pz", solved.toString()).apply()' in PZ,'solved puzzles are remembered')
# Achievements and numbers
ok('ChessAwards.game(stats, game, human, level, look, set, original)' in SCREEN and 'if (!helped) {' in SCREEN,'achievements are counted from the finished game, and only without help')
ok('putString("stats", new org.json.JSONObject(stats).toString())' in SCREEN and 'putString("awards"' in SCREEN,'numbers and achievements are kept on the phone')
ok('void showAwards()' in SCREEN and '" / " + ChessAwards.ALL.size()' in SCREEN,'a page lists all achievements with progress')
for key in ('"hints"','"takebacks"','"rematches"','"spins"','"oldgames"','"named"','"rules"','"analyses"'):
    ok(key in SCREEN,'counted on the screen: '+key)
ok('Nothing is ever taken away' in AWARDS or 'nothing is ever taken away' in AWARDS,'achievements are never taken away')
ok('elo = ChessAwards.elo(elo, level,' in SCREEN and 'Lang.t("Your Elo (estimate): ", "Deine Elo (Schätzung): ")' in SCREEN,'the Elo is shown and called an estimate')
ok('they are estimates, not measured' in AWARDS,'her level values are honestly called estimates')
ok('ChessAwardsTest' in CI and 'ChessPuzzlesTest' in CI and 'update60_test.py' in CI,'tests run in CI')
print('update60 ok',n)
