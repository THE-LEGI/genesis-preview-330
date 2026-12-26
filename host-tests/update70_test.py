#!/usr/bin/env python3
"""Update 70: chess against a friend on this phone, Tic Tac Toe, and a website's own download links."""
import os
ROOT=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
def read(*parts): return open(os.path.join(ROOT,*parts),encoding='utf-8').read()
J=('app','src','main','java','org','genesis','preview')
CHESS=read(*J,'ChessScreen.java');MAIN=read(*J,'MainActivity.java');TTT=read(*J,'TicTacScreen.java');RULES=read(*J,'TicTacRules.java');VIEW=read(*J,'Viewer.java');VR=read(*J,'ViewerRules.java')
JS=read('app','src','main','assets','viewer_files.js');CI=read('.github','workflows','android-build.yml')
n=0
def ok(c,name):
    global n
    assert c,name
    n+=1
# chess: two people on one phone
ok('boolean two() { return duo && puzzle == null && !viewing; }' in CHESS and 'int me() { return two() ? board.side : human; }' in CHESS,'a game between two people lets both sides be moved by hand')
ok('if (!two() && board.side != human) think();' in CHESS and 'if (state == ChessRules.PLAYING && !two() && board.side != human) think();' in CHESS,'Gen does not move in a game between two people')
ok('if (!counted && !viewing && two()) { counted = true; rated = false; save(); }' in CHESS,'a game between two people is not counted')
ok('Lang.t("White to move", "Weiß ist am Zug")' in CHESS and 'Lang.t("Checkmate. White won!", "Schachmatt. Weiß hat gewonnen!")' in CHESS,'the texts name White and Black')
ok('tile("👥", Lang.t("Friend", "Freund")' in CHESS and 'putBoolean("friend", friend)' in CHESS and 'putBoolean("duo", duo)' in CHESS,'the choice is on the start page and is kept')
ok('duo = friend; human = duo ? 1 :' in CHESS,'White is at the bottom in a game between two people')
# tic tac toe
ok('TicTacScreen.open(this)' in MAIN and 'coming later' not in MAIN and 'not built yet' not in MAIN,'Tic Tac Toe opens from the games menu')
for word in ('Lang.t("Friend on this phone", "Freund an diesem Handy")','Lang.t("Easy", "Leicht")','Lang.t("Hard", "Schwer")','Lang.t("New round", "Neue Runde")','Lang.t("Reset score", "Bilanz löschen")','" in a row"'):
    ok(word in TTT,'the Tic Tac Toe page has: '+word)
ok(TTT.count('new PillTabs(a, LOOK,')==3 and 'new HoldButton(a, LOOK, Lang.t("Hold to reset score", "Halten: Bilanz löschen")' in TTT and 'this::forgetScore' in TTT,'Update 78: three gliding choices, and the score is only reset by holding')
ok('Motion.quiet = true;' in TTT and 'Motion.quiet = false;' in TTT and 'performHapticFeedback' not in TTT and 'vibrat' not in TTT.replace('no vibration',''),'no vibration in Tic Tac Toe, and only there and in chess')
ok('need = n == 3 ? 3 : 4' in RULES and 'static final int EASY = 0, MEDIUM = 1, HARD = 2;' in RULES,'three boards and three strengths')
ok('HttpURLConnection' not in TTT and 'HttpURLConnection' not in RULES,'the game needs no internet')
# downloads
ok("HASV?'video':'audio'" in JS and "a.hasAttribute('download')||HASV||HASA" in JS,'a site\'s own download link is listed when the page plays media or marks the link as a download')
ok('descargar' in JS and 'herunterladen' in JS,'the word is known in several languages')
ok('static boolean fresh(long touchedAt, long now) { return touchedAt > 0 && now >= touchedAt && now - touchedAt <= 8000; }' in VR,'only a fresh touch counts as the owner asking')
ok('if (media && !k.isEmpty() && ViewerRules.fresh(touched[0], android.os.SystemClock.elapsedRealtime())) {' in VIEW,'a tapped media download offers to open it first (Update 71) or to save it')
ok('if (code == 402) problem' in VIEW and 'else if (code == 401 || code == 403) problem' in VIEW,'payment and sign-in walls stay respected')
low=(VIEW+JS+MAIN).lower()
for bad in ('youtube-dl','yt-dlp','signaturecipher','googlevideo','innertube'):
    ok(bad not in low,'no YouTube downloader is built: '+bad)
ok('TicTacRulesTest' in CI and 'scripts/host-tests.sh' in CI,'these tests run on GitHub')
print('PASS update70',n,'checks')
