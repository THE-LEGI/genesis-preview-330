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
ok('String rating = "   Elo " + elo' in SCREEN and 'final TextView tally = label(score(), 13, SECOND, false);' in SCREEN,'the Elo stands beside the name, not at the top')
ok('void startReplay()' in SCREEN and 'ui.postDelayed(this, ChessReplay.delay(speedAt))' in SCREEN and 'if (byOwner) lookBack(value);' in SCREEN and 'speedAt = index; speedWord(); if (other && playing) startReplay();' in SCREEN and 'names[i] = ChessReplay.label(i);' in SCREEN,'a finished game plays back like a video: play, pause, bar and speed')
ok('new PillTabs(a, tint, names, speedAt, this::speed)' in SCREEN and 'place.addView(replayLine); place.addView(replaySpeeds);' in SCREEN and 'if (g.speedsOpen()) { g.speeds(false); return true; }' in SCREEN,'Update 78: all speeds lie over the bar while one is chosen, so the board keeps its size; back closes them')
ok('bar.progress(done / (float) Math.max(1, total));' in SCREEN and 'bar.back(analyseWord()); toast(' in SCREEN and 'if (judging == null) analyse.setText(analyseWord());' in SCREEN,'Update 78: the analysis button shows its real progress and says when it did not work')
ok('lineScroll.addView(line, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));' in SCREEN,'Update 78: the line of moves grows with the game, so the newest move can be seen')
ok('void stopThinking() { stopReplay();' in SCREEN and '@Override public void onStartTrackingTouch(android.widget.SeekBar b) { stopReplay(); }' in SCREEN,'the replay stops when the page is left or the bar is touched')
ok('if (closed || !inGame || puzzle != null || board.status() == ChessRules.PLAYING && !viewing) return;' in SCREEN,'no replay during a running game or a puzzle')
ok('MediaStore.ACTION_IMAGE_CAPTURE' in SCREEN and 'ACTION_GET_CONTENT' in SCREEN and 'android.permission.CAMERA' not in MANIFEST,'profile picture from the camera app or from storage, without a camera permission')
ok('new java.io.File(a.getFilesDir(), "chess_profile.png")' in SCREEN and 'if (uri == null || !"content".equals(uri.getScheme())) return null;' in SCREEN,'the picture is kept in her own folder; only phone files are read')
ok('void cutPicture(final Bitmap src)' in SCREEN and 'class CropView extends View' in SCREEN and 'ScaleGestureDetector' in SCREEN and 'Bitmap small = crop.result(256);' in SCREEN,'the owner cuts the picture: move, pinch or slider, inside a circle')
ok('MediaStore.EXTRA_OUTPUT' in SCREEN and 'a.getContentResolver().delete(shot, null, null);' in SCREEN,'the camera gives a full-size photo for cutting, and it does not stay in the gallery')
ok('if((ChessScreen.picking()||Viewer.picking())&&!deviceLocked()){' in MAIN and 'sessionHandler.postDelayed(graceExpiry,SessionGrace.GRACE_MS);return;}' in MAIN and '< 300_000L' in SCREEN,'with password protection on, chess stays open while the camera or picker is used; the two-minute limit and a locked phone still lock her')
ok('if(request==ChessScreen.PHOTO||request==ChessScreen.IMAGE){ChessScreen.picture(request,result,data);return;}' in MAIN and 'if (live == g) live = null;' in SCREEN and 'pickStarted = 0; Game g = live;' in SCREEN,'the answer of the camera or picker reaches the open chess window only')
ok('window.setPositiveButton(Lang.t("Remove", "Entfernen"), (d, w) -> removePicture(d));' in SCREEN and 'if (!faceFile().delete() && faceFile().isFile())' in SCREEN and '{"Remove", "Entfernen", "Hold to remove", "Zum Entfernen halten"' in src('DialogStyle.java'),'the picture can be removed; the window turns this word into a button that is held')
ok('void volume(float v)' in SOUND and 't.setVolume(volume)' in SOUND and 'prefs.getInt("volume", 100)' in SCREEN and '.putInt("volume", Math.round(sound.volume() * 100))' in SCREEN,'a volume slider that is remembered')
ok('scripts/host-tests.sh' in CI and 'ChessReplay' in CI,'CI runs these tests')
print('update63 ok',count)
