#!/usr/bin/env python3
"""Update 67: no small list in front of the Update Center comes back (Update 78: there is no such list any more)."""
import os
ROOT=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MAIN=open(os.path.join(ROOT,'app','src','main','java','org','genesis','preview','MainActivity.java'),encoding='utf-8').read()
CI=open(os.path.join(ROOT,'.github','workflows','android-build.yml'),encoding='utf-8').read()
assert 'private void releaseCenter(){if(unlocked&&hostReady&&!closed)setup.updates();}' in MAIN and '        releaseCenter();\n    }' in MAIN[MAIN.index('private void versionInfo(){'):][:260] and 'Native Update Center' not in MAIN,'the version line opens the Update Center itself, so no list can return'
SCREEN=open(os.path.join(ROOT,'app','src','main','java','org','genesis','preview','ChessScreen.java'),encoding='utf-8').read()
assert SCREEN.count('if (view != null) view.forceLayout();')==2,'the board is asked for its size again on every measure, so it shrinks when rows appear after the game'
assert 't.setSingleLine(true); t.setMinHeight(dp(46));' in SCREEN,'the step buttons have a comfortable height'
GAL=open(os.path.join(ROOT,'app','src','main','java','org','genesis','preview','GalleryScreen.java'),encoding='utf-8').read()
MAN=open(os.path.join(ROOT,'app','src','main','AndroidManifest.xml'),encoding='utf-8').read()
SHEET=open(os.path.join(ROOT,'app','src','main','java','org','genesis','preview','AddSheet.java'),encoding='utf-8').read()
for word in ('Lang.t("Gallery", "Galerie")','Lang.t("Folders", "Ordner")','tile(YOUTUBE, R.drawable.ic_youtube, "YouTube", "");'):
    assert word in SHEET,'the sheet of the + has the entry: '+word
assert '#FFFF0000' in open(os.path.join(ROOT,'app','src','main','res','drawable','ic_youtube.xml')).read() and 'i.setImageResource(sign);' in SHEET,'YouTube keeps its red sign, in its own colour'
for word in ('case AddSheet.GALLERY:openGallery();break;','case AddSheet.FOLDERS:openPhoneFolders();break;','case AddSheet.YOUTUBE:openYouTube();break;','extras.putBinder("android.support.customtabs.extra.SESSION",null)','getLaunchIntentForPackage("com.google.android.youtube")'):
    assert word in MAIN,'the plus menu has the new entry: '+word
for word in ('READ_MEDIA_IMAGES','READ_MEDIA_VIDEO','READ_MEDIA_VISUAL_USER_SELECTED','android.permission.READ_EXTERNAL_STORAGE" android:maxSdkVersion="32"'):
    assert word in MAN,'the gallery asks Android for: '+word
assert 'MANAGE_EXTERNAL_STORAGE' not in MAN and 'WRITE_EXTERNAL_STORAGE' not in MAN,'the gallery only reads pictures and videos; no wider storage access'
assert 'a.requestPermissions(wanted(), PERMISSION)' in GAL and 'if(code==GalleryScreen.PERMISSION){GalleryScreen.answered();return;}' in MAIN,'Android asks the owner before she reads anything'
for bad in ('.delete(','getContentResolver().update(','getContentResolver().insert(','HttpURLConnection','openOutputStream'):
    assert bad not in GAL,'the gallery itself does not change, delete or send anything: '+bad
assert GAL.count('createDeleteRequest(')==1 and 'a.startIntentSenderForResult(MediaStore.createDeleteRequest(a.getContentResolver(), uris).getIntentSender()' in GAL and 'createTrashRequest' not in GAL and 'createWriteRequest' not in GAL,'Update 78: deleting goes only through the window of Android itself, which asks the owner'
assert 'setUserAgentString' not in MAIN[MAIN.index('private void openYouTube'):MAIN.index('/** Opens the phone')],'no disguise as another browser to get past the sign-in rule'
assert 'GalleryRulesTest' in CI,'the gallery rules are tested on GitHub'
assert 'scripts/host-tests.sh' in CI,'this test runs on GitHub'
print('PASS update67 27 checks')
