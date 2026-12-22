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
ok('Lang.t("♟  Play chess","♟  Schach spielen")' in MAIN and 'case 7:hideKeyboard();stopSpeech();ChessScreen.open(this);break;' in MAIN,'entry in the + menu')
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
ok('if (!helped) prefs.edit().putInt(key + level' in SCREEN,'games with take-back or hint are not counted')
ok(SCREEN.count('Lang.t(')>=30,'both languages')
ok('ChessTest' in CI and 'update58_test.py' in CI,'runs in CI')
print('update58 ok',n)
