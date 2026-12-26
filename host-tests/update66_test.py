#!/usr/bin/env python3
"""Update 66: the chess board takes the room that is left, so the bottom buttons always stay on the screen."""
import os
ROOT=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SCREEN=open(os.path.join(ROOT,'app','src','main','java','org','genesis','preview','ChessScreen.java'),encoding='utf-8').read()
CI=open(os.path.join(ROOT,'.github','workflows','android-build.yml'),encoding='utf-8').read()
assert 'boardCap = Math.max(dp(140), have - rest);' in SCREEN and 'Math.min(MeasureSpec.getSize(w), g.boardCap)' in SCREEN,'the board is measured after everything else'
assert 'g.dp(262)' not in SCREEN,'no fixed guess for the room of the other rows'
assert 'scripts/host-tests.sh' in CI,'this test runs on GitHub'
print('PASS update66 3 checks')
