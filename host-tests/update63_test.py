#!/usr/bin/env python3
"""Update 63: replay like a video, profile picture, volume, new icons, Elo beside the name."""
import os
ROOT=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
def src(n):return open(os.path.join(ROOT,'app','src','main','java','org','genesis','preview',n),encoding='utf-8').read()
count=0
def ok(cond,name):
    global count
    assert cond,name
    count+=1
SCREEN=src('ChessScreen.java');MAIN=src('MainActivity.java');SOUND=src('ChessSound.java');MANIFEST=open(os.path.join(ROOT,'app','src','main','AndroidManifest.xml'),encoding='utf-8').read()
CI=open(os.path.join(ROOT,'.github','workflows','android-build.yml'),encoding='utf-8').read()
ok('tile("🪓", Lang.t("Attacker", "Angreifer")' in SCREEN,'the Attacker has the axe')
ok('tile("🗃️", Lang.t("LAST GAMES", "LETZTE PARTIEN")' in SCREEN and 'tile("🏅", Lang.t("ACHIEVEMENTS", "ERFOLGE")' in SCREEN and 'tile("🧩", Lang.t("PUZZLES", "RÄTSEL")' in SCREEN and 'tile("📖", Lang.t("RULES", "REGELN")' in SCREEN,'the four tiles in capital letters with the wished icons')
ok('label("✒️", 18, ACCENT, false)' in SCREEN,'the pen for the name')
ok('String rating = "   Elo " + elo' in SCREEN and 'final TextView tally = label(score(), 14, SECOND, false);' in SCREEN,'the Elo stands beside the name, not at the top')
ok('void startReplay()' in SCREEN and 'ui.postDelayed(this, ChessReplay.delay(speedAt))' in SCREEN and 'if (byOwner) lookBack(value);' in SCREEN and 'speedAt = ChessReplay.next(speedAt);' in SCREEN,'a finished game plays back like a video: play, pause, bar and speed')
ok('void stopThinking() { stopReplay();' in SCREEN and '@Override public void onStartTrackingTouch(android.widget.SeekBar b) { stopReplay(); }' in SCREEN,'the replay stops when the page is left or the bar is touched')
ok('if (closed || !inGame || puzzle != null || board.status() == ChessRules.PLAYING && !viewing) return;' in SCREEN,'no replay during a running game or a puzzle')
ok('MediaStore.ACTION_IMAGE_CAPTURE' in SCREEN and 'ACTION_GET_CONTENT' in SCREEN and 'android.permission.CAMERA' not in MANIFEST,'profile picture from the camera app or from storage, without a camera permission')
ok('new java.io.File(a.getFilesDir(), "chess_profile.png")' in SCREEN and '"content".equals(data.getData().getScheme())' in SCREEN and 'createScaledBitmap' in SCREEN,'the picture is cut small and kept in her own folder; only phone files are read')
ok('if(request==ChessScreen.PHOTO||request==ChessScreen.IMAGE){ChessScreen.picture(request,result,data);return;}' in MAIN and 'if (live == g) live = null;' in SCREEN,'the answer of the camera or picker reaches the open chess window only')
ok('Lang.t("Remove the picture", "Bild entfernen")' in SCREEN,'the picture can be removed')
ok('void volume(float v)' in SOUND and 't.setVolume(volume)' in SOUND and 'prefs.getInt("volume", 100)' in SCREEN and '.putInt("volume", Math.round(sound.volume() * 100))' in SCREEN,'a volume slider that is remembered')
ok('update63_test.py' in CI and 'ChessReplay' in CI,'CI runs these tests')
print('update63 ok',count)
