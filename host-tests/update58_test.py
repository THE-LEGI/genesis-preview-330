"""Update 58: offline chess against Gen. The rules and her play are tested in ChessTest.java; this checks the wiring."""
import os,re
ROOT=os.path.join(os.path.dirname(__file__),'..');J=os.path.join(ROOT,'app','src','main','java','org','genesis','preview')
def src(name):return open(os.path.join(J,name),encoding='utf-8').read()
MAIN=src('MainActivity.java');SCREEN=src('ChessScreen.java');RULES=src('ChessRules.java');BRAIN=src('ChessBrain.java');STUDIO=src('CreateStudio.java')
CI=open(os.path.join(ROOT,'.github','workflows','android-build.yml'),encoding='utf-8').read()
n=0
def ok(cond,name):
    global n
    assert cond,name
    n+=1
# Offline and private by construction: no network, no model, no bridge, no Android types in rules and brain.
for name,text in (('rules',RULES),('brain',BRAIN)):
    ok('import android' not in text and 'android.' not in text,name+' is plain Java')
for name,text in (('rules',RULES),('brain',BRAIN),('screen',SCREEN)):
    ok(not re.search(r'java\.net|HttpsURLConnection|WebView|NativeChat|bridge|call\(',text),name+' uses no network, model or bridge')
# Three ways to open it
ok('ChessScreen.open(a)' in STUDIO and 'Lang.t("Chess", "Schach")' in STUDIO,'tile on the Create page')
ok('case AddSheet.GAMES:net.games();break;' in MAIN and MAIN.count('ChessScreen.open(this)')==2 and 'case CHESS:hideKeyboard();stopSpeech();ChessScreen.open(this);return;' in MAIN,'entry in the + menu')
m=re.search(r'text\.matches\("(\(\?is\)\^\\\\s\*\(\?:\(\?:let.*?)"\)\)\{question\.setText\(""\);keepDraft\(\);hideKeyboard\(\);stopSpeech\(\);ChessScreen\.open\(this\)',MAIN)
ok(m is not None,'chat phrase opens the board')
pattern=re.compile(m.group(1).replace('\\\\','\\').replace("\\'","'"))
for yes in ('play chess','Play chess!','lets play chess','Let\'s play a game of chess','chess','Schach','Schach spielen','Lass uns Schach spielen','spiel Schach mit mir','I want to play chess'):
    ok(pattern.match(yes),'opens: '+yes)
for no in ('what is chess?','who invented chess','tell me about chess openings','Schachregeln erklären','play chess openings quiz for me and explain'):
    ok(not pattern.match(no),'ordinary message: '+no)
# The screen
ok('Viewer.track(dialog, true)' in SCREEN and 'Viewer.track(dialog, false)' in SCREEN,'counts as an open window, so nothing starts on top of it')
ok('g.stopThinking()' in SCREEN and 'if (closed || mine != token) return;' in SCREEN,'her thinking stops with the screen and old results are dropped')
ok('if (!board.legalList().contains(m)) break;' in SCREEN,'a saved game is replayed move by move and checked')
ok('if (!helped) {' in SCREEN and 'prefs.edit().putInt(key + range, prefs.getInt(key + range, 0) + 1).apply();' in SCREEN,'games with take-back or hint are not counted')
ok(SCREEN.count('Lang.t(')>=30,'both languages')
# The four piece sets, the twelve boards and the start page
TINT=src('ChessTint.java');ART=src('ChessArt.java');SOUND=src('ChessSound.java')
ok('import android' not in TINT,'the colour rule is plain Java')
ok(not re.search(r'java\.net|HttpsURLConnection|WebView|NativeChat|bridge',ART+SOUND+TINT),'pictures and sounds need no network')
ASSETS=os.path.join(ROOT,'app','src','main','assets','chess')
for name in ('heraldry','space','forest','royal'):
    files=set(os.listdir(os.path.join(ASSETS,name)))
    ok(files=={side+k+end for side in 'ld' for k in 'kqrbnp' for end in ('.png','_m.png')},'all 12 pieces and masks: '+name)
ok(sum(os.path.getsize(os.path.join(d,f)) for d,_,fs in os.walk(ASSETS) for f in fs)<4*1024*1024,'the pictures stay small')
for word in ('Amethyst','Moss','Wood','Ocean','Slate','Midnight','Blossom','Jade','Charcoal','Sand','Ice','Honey'):
    ok('"'+word+'"' in TINT,'board colour '+word)
ok('prefs.getInt("board", ChessTint.FIRST)' in SCREEN and '.putInt("board", look)' in SCREEN and '.putInt("set", set)' in SCREEN,'the chosen look is kept')
ok('Lang.t("Attacker", "Angreifer")' in SCREEN and 'Lang.t("Defender", "Verteidiger")' in SCREEN and 'Lang.t("Random", "Zufall")' in SCREEN,'choose a side or leave it to chance')
ok('Lang.t("Rematch", "Revanche")' in SCREEN and 'void lookBack(int to)' in SCREEN,'rematch and a look back after the game')
GUIDE=src('ChessGuide.java')
ok('"Castling", "Rochade"' in GUIDE and 'En passant' in GUIDE and '"Promotion", "Umwandlung"' in GUIDE,'rules page explains the special moves')
ok('Lang.t("Matched", "Passend")' in SCREEN and 'Lang.t("Original", "Original")' in SCREEN,'matched or original colours')
ok('g.sound.release(); ChessArt.forget();' in SCREEN,'sound and pictures are freed when the screen closes')
ok('ChessTintTest' in CI,'colour rule test runs in CI')
ok('edge = dp(4); root.setPadding(edge, pad, edge, pad)' in SCREEN and 'boardCap = Math.max(dp(140), have - rest);' in SCREEN,'the board fills the screen width and still leaves room for the buttons')
# Games in the + menu, and one step back
MAIN58=src('MainActivity.java');VIEW58=src('Viewer.java')
ok('Lang.t("Games", "Spiele")' in src('AddSheet.java') and 'Lang.t("Chess", "Schach")' in src('SmallWindows.java') and 'h.go(SetupWindows.Do.CHESS)' in src('SmallWindows.java') and 'h.go(SetupWindows.Do.TIC_TAC_TOE)' in src('SmallWindows.java'),'Games entry with chess inside')
ok('askTask()' not in MAIN58 and 'a task"' not in src('AddSheet.java'),'the single task entry is gone from the + menu')
ok('Give me a task list' in MAIN58 and 'Give me a big job' in MAIN58,'task list and big job stay')
ok('dialogParent.put(dialog,from)' in MAIN58 and 'parent.show()' in MAIN58,'a closed window leads back to the one before')
ok('while(up!=null){AlertDialog next=dialogParent.remove(up);up.dismiss();up=next;}dialog.cancel();' in MAIN58,'the back arrow closes every window')
ok('static void whenClosed(Runnable back, Runnable home)' in VIEW58 and 'd.setOnCancelListener(x -> cancelled = true)' in VIEW58,'full-screen windows: close goes back, the back arrow goes home')
ok('dialogParent.clear();for(AlertDialog d' in MAIN58,'locking closes everything without reopening a window')
ok('ChessTest' in CI and 'scripts/host-tests.sh' in CI,'runs in CI')
print('update58 ok',n)
