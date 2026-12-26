#!/usr/bin/env python3
"""Update 65: after a check for updates the update window comes back with the result."""
import os
ROOT=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MAIN=open(os.path.join(ROOT,'app','src','main','java','org','genesis','preview','MainActivity.java'),encoding='utf-8').read()
CI=open(os.path.join(ROOT,'.github','workflows','android-build.yml'),encoding='utf-8').read()
assert 'if(!r.optBoolean("newer")){status.setText(RemoteUpdates.status(this));releaseCenter();return;}' in MAIN,'no newer version or an error: the update window shows the result'
assert 'scripts/host-tests.sh' in CI,'this test runs on GitHub'
print('PASS update65 2 checks')
