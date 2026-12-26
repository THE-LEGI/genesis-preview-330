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
ok('void askNumber()' in PZ and 'showPuzzle(puzzleAt - 1)' in PZ and 'showPuzzle(puzzleAt + 1)' in PZ,'any puzzle can be opened: by number, back and forward')
ok('if (puzzle != null) root.addView(puzzleRow()); else { buildReplay();' in SCREEN and 'reviewRow' not in PZ and 'before.setEnabled(puzzleAt > 0); after.setEnabled(puzzleAt < puzzles.size() - 1);' in PZ,'Update 78: a puzzle has its own row of buttons, without the arrows of a finished game')
ok('"chess-puzzles").start();' in PZ and 'if (closed) return; puzzles = all; if (wanted >= 0 && atMenu) showPuzzle(wanted);' in PZ and 'if (puzzles == null) { wanted = index; return; }' in PZ,'Update 78: the puzzles are read beside the screen; an early tap is answered as soon as they are there')
ok('ChessPuzzles.right(puzzle, board, puzzleStep, m)' in PZ and 'if (puzzle != null) { puzzleMove(m); return; }' in SCREEN,'a puzzle move is checked by the puzzle rules')
ok('if (!viewing && puzzle == null) {' in SCREEN and 'if (viewing || puzzle != null) { viewing = false; puzzle = null; load(); }' in SCREEN,'a puzzle never replaces the game in progress')
ok('prefs.edit().putString("pz", solved.toString()).apply()' in PZ,'solved puzzles are remembered')
# Achievements and numbers
ok('ChessAwards.game(stats, game, human, range, look, set, original)' in SCREEN and 'if (!helped) {' in SCREEN,'achievements are counted from the finished game, and only without help')
ok('putString("stats", new org.json.JSONObject(stats).toString())' in SCREEN and 'putString("awards"' in SCREEN,'numbers and achievements are kept on the phone')
ok('void showAwards()' in SCREEN and '" / " + ChessAwards.ALL.size()' in SCREEN,'a page lists all achievements with progress')
for key in ('"hints"','"takebacks"','"rematches"','"spins"','"oldgames"','"named"','"rules"','"analyses"'):
    ok(key in SCREEN,'counted on the screen: '+key)
ok('Nothing is ever taken away' in AWARDS or 'nothing is ever taken away' in AWARDS,'achievements are never taken away')
ok('elo = ChessAwards.eloAgainst(elo, playElo,' in SCREEN and 'Lang.t("Your Elo (estimate): ", "Deine Elo (Schätzung): ")' in SCREEN,'the Elo is shown and called an estimate')
# Her strength is set as an Elo number, not with five buttons
ok('android.widget.SeekBar bar' in SCREEN and 'genElo = ChessBrain.ELO_MIN + value * ChessBrain.ELO_STEP;' in SCREEN and 'choice(new String[]{"1", "2", "3", "4", "5"}' not in SCREEN,'an Elo slider replaces the five level buttons')
ok('b.chooseElo(lv)' in SCREEN and '.putInt("genElo", genElo)' in SCREEN,'she plays at the chosen Elo, and it is kept')
ok('(The number is an estimate.)' in SCREEN,'the Elo is honestly called an estimate')
ok('they are estimates, not measured' in AWARDS,'her level values are honestly called estimates')
# Fixes from the bug hunt
MAIN=src('MainActivity.java');VIEW=src('Viewer.java');SOUND=src('ChessSound.java');MANIFEST=open(os.path.join(ROOT,'app','src','main','AndroidManifest.xml'),encoding='utf-8').read()
ok('dialogAction' not in MAIN and 'dialogActed.add(d);l.onClick(d,w);' in MAIN and 'final boolean acted=dialogActed.remove(dialog);' in MAIN,'what was done in a window is remembered for that window only')
ok('dialogActed.add(dialog);dialog.dismiss();' in MAIN and 'dialogActed.add(waited);waited.dismiss();' in MAIN,'a menu whose choice did its work does not come back')
ok('jobResult?waitingParent:null' in MAIN,'a waiting menu adopts only the window of its own job')
ok('if (gone && !isEmpty()) cancelled = false;' in VIEW,'back on an inner window does not close everything later')
ok('@Override protected void onMeasure(int w, int h) {\n            int pad = Math.max(0, (MeasureSpec.getSize(w) - step) / 2);' in SCREEN and 'if (ready && now != selected)' in SCREEN,'the strips reach every item and keep the saved choice')
ok('if (viewing) key(0, face("🗃️", Lang.t("Last games", "Letzte Partien"))' in SCREEN,'an old game offers no rematch that would replace the running game')
ok('int cap = b.capturedAt(i); if (cap * sign > 0) taken[Math.abs(cap)]++;' in SCREEN,'taken pieces come from the captures, so a promoted pawn is not shown as taken')
ok('playElo = genElo;' in SCREEN and 'ChessAwards.band(playElo)' in SCREEN,'a game is counted at the strength it was started with')
ok('Math.min(MeasureSpec.getSize(w), g.boardCap)' in SCREEN,'the board never pushes the buttons off the screen')
ok('paint.measureText(title) > w * 0.7f' in SCREEN,'a long name fits on the result card')
ok('knock(0.10, 520, 0.8)' in SOUND and 'AudioTrack.STATE_INITIALIZED' in SOUND,'move sounds a phone speaker can play')
ok('final int back = menuY; scroll.post(() -> scroll.scrollTo(0, back));' in SCREEN,'the start page comes back where it was left')
ok('ChessAwardsTest' in CI and 'ChessPuzzlesTest' in CI and 'scripts/host-tests.sh' in CI,'tests run in CI')
print('update60 ok',n)
