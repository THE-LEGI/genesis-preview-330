#!/usr/bin/env python3
"""Update 68: a music player for the phone's own sound files, and YouTube opens its real app."""
import os
ROOT=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
def read(*parts): return open(os.path.join(ROOT,*parts),encoding='utf-8').read()
J=('app','src','main','java','org','genesis','preview')
MAIN=read(*J,'MainActivity.java');SCREEN=read(*J,'MusicScreen.java');SERVICE=read(*J,'MusicService.java')
MAN=read('app','src','main','AndroidManifest.xml');CI=read('.github','workflows','android-build.yml')
n=0
def ok(c,name):
    global n
    assert c,name
    n+=1
ok('Lang.t("Music", "Musik")' in read('app','src','main','java','org','genesis','preview','AddSheet.java') and 'MusicScreen.open(this);' in MAIN,'the plus menu opens the music player')
ok('if(code==MusicScreen.PERMISSION){MusicScreen.answered();return;}' in MAIN and 'a.requestPermissions(wanted(), PERMISSION)' in SCREEN,'Android asks the owner before she reads the music')
for word in ('READ_MEDIA_AUDIO','FOREGROUND_SERVICE_MEDIA_PLAYBACK','<service android:name=".MusicService" android:exported="false" android:stopWithTask="false" android:foregroundServiceType="mediaPlayback"/>'):
    ok(word in MAN,'the manifest carries: '+word)
ok('MANAGE_EXTERNAL_STORAGE' not in MAN and 'WRITE_EXTERNAL_STORAGE' not in MAN,'no wider storage access')
for word in ('FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK','new MediaSession(this, "GenMusic")','Notification.MediaStyle()','ACTION_AUDIO_BECOMING_NOISY','AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK','button(R.drawable.ic_x','PowerManager.PARTIAL_WAKE_LOCK'):
    ok(word in SERVICE,'the player behaves like a music app: '+word)
ok('if (live == null && !PLAY.equals(action)) return;' in SERVICE,'the player only starts when the owner plays a song')
ok('errors < 5 && errors < order.length' in SERVICE,'a broken file does not make the player run through the whole list')
for word in ('"is_music != 0"','MusicRules.words(t.title, t.artist, t.album)','MusicRules.finds(asked, library.words.get(t.id))','Lang.t("Shuffle", "Zufall")','Lang.t("Sleep timer", "Schlaf-Timer")','Lang.t("Up next", "Als Nächstes")','putStringSet("favourites"','Lang.t("Albums", "Alben")','Lang.t("Artists", "Künstler")'):
    ok(word in SCREEN,'the music screen has: '+word)
for bad in ('.delete(','getContentResolver().update(','getContentResolver().insert(','HttpURLConnection','openOutputStream'):
    ok(bad not in SCREEN and bad not in SERVICE,'music files are only played, never changed or sent: '+bad)
you=MAIN[MAIN.index('private void openYouTube'):MAIN.index('/** Opens the phone')]
ok(you.index('getLaunchIntentForPackage("com.google.android.youtube")')<you.index('customtabs'),'YouTube opens its own app first')
ok('MusicRulesTest' in CI and 'scripts/host-tests.sh' in CI,'these tests run on GitHub')
print('PASS update68',n,'checks')
