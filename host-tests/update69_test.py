#!/usr/bin/env python3
"""Update 69: music with a better look, "Play next" by holding a song, a growing list and the owner's own playlists."""
import os
ROOT=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
def read(*parts): return open(os.path.join(ROOT,*parts),encoding='utf-8').read()
J=('app','src','main','java','org','genesis','preview')
SCREEN=read(*J,'MusicScreen.java');SERVICE=read(*J,'MusicService.java');ICON=read(*J,'GenIcon.java');CI=read('.github','workflows','android-build.yml')
n=0
def ok(c,name):
    global n
    assert c,name
    n+=1
# Update 78: every page has its own rows; the menu also learns the song's place in the playlist, so the right entry is removed
ok('list.setOnItemLongClickListener((p, v, position, id) -> {' in SCREEN and 'rows.menu(position); return true; });' in SCREEN and 'void menu(int i) { if (kind == SONGS) p.songMenu(songs.get(i), i, places.get(i)); else p.groupMenu(groups.get(i)); }' in SCREEN,'holding a song opens its menu')
for word in ('Lang.t("Play next", "Als Nächstes spielen")','Lang.t("Add to the end of the queue", "Ans Ende der Warteliste")','Lang.t("Add to playlist…", "Zur Playlist hinzufügen…")','Lang.t("Save as playlist", "Als Playlist speichern")','Lang.t("Hold to remove from this playlist", "Halten: aus Playlist entfernen")','Lang.t("Delete playlist", "Playlist löschen")','Lang.t("Rename", "Umbenennen")'):
    ok(word in SCREEN,'the menu offers: '+word)
ok('order = MusicRules.insert(order, pos + 1 + nextCount, queue.size() - 1); nextCount++;' in SERVICE,'each further song is put behind those already waiting')
ok('static void removeAt(int place) { if (place <= pos || place >= order.length) return;' in SERVICE and 'static void clearUpcoming()' in SERVICE,'waiting songs can be taken out')
ok('MusicRules.reshuffle(order, pos + nextCount, order[pos], on, System.nanoTime())' in SERVICE,'shuffle leaves the chosen next songs alone')
ok('putString("playlists", arr.toString())' in SCREEN and '"The music files stay."' not in SERVICE,'playlists are kept as names and song numbers only')
ok('is removed. The music files stay.' in SCREEN,'deleting a playlist says that the files stay')
for bad in ('"⏮"','"⏭"','"▶"','"⏸"','"🔀"','"🔁"','"✕"','"🎵'):
    ok(bad not in SCREEN,'keys are drawn signs, not emoji: '+bad)
for word in ('PLAY = 0','SHUFFLE = 5','REPEAT_ONE = 7','STAR_ON = 9','QUEUE = 10','static void draw(Canvas c, int kind'):
    ok(word in ICON,'the drawn sign set has: '+word)
ok('grid.setNumColumns(' in SCREEN and 'private static final class Card extends LinearLayout' in SCREEN,'albums are a grid of covers')
ok('back.setColors(new int[]{tone, 0xFF1A1540, 0xFF0B091C})' in SCREEN,'the large player takes on the colour of the cover')
for bad in ('.delete(','getContentResolver().update(','getContentResolver().insert(','HttpURLConnection','openOutputStream'):
    ok(bad not in SCREEN and bad not in SERVICE,'music files are only played, never changed or sent: '+bad)
ok('scripts/host-tests.sh' in CI,'this test runs on GitHub')
print('PASS update69',n,'checks')
