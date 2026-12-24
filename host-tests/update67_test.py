#!/usr/bin/env python3
"""Update 67: the small updates list closes for good when the Update Center is opened."""
import os
ROOT=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MAIN=open(os.path.join(ROOT,'app','src','main','java','org','genesis','preview','MainActivity.java'),encoding='utf-8').read()
CI=open(os.path.join(ROOT,'.github','workflows','android-build.yml'),encoding='utf-8').read()
assert 'if(i==0){final AlertDialog list=openingFrom;openingFrom=null;try{releaseCenter();}finally{openingFrom=list;}}' in MAIN,'the Update Center is not linked to the list, so the list does not return'
SCREEN=open(os.path.join(ROOT,'app','src','main','java','org','genesis','preview','ChessScreen.java'),encoding='utf-8').read()
assert SCREEN.count('if (view != null) view.forceLayout();')==2,'the board is asked for its size again on every measure, so it shrinks when rows appear after the game'
assert 't.setSingleLine(true); t.setMinHeight(dp(46));' in SCREEN,'the step buttons have a comfortable height'
assert 'update67_test.py' in CI,'this test runs on GitHub'
print('PASS update67 4 checks')
