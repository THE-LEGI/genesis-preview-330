#!/usr/bin/env python3
"""Update 65: after a check for updates the update window shows the result. Update 78: it never closes for it."""
import os
ROOT=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MAIN=open(os.path.join(ROOT,'app','src','main','java','org','genesis','preview','MainActivity.java'),encoding='utf-8').read()
CI=open(os.path.join(ROOT,'.github','workflows','android-build.yml'),encoding='utf-8').read()
SETUP=open(os.path.join(ROOT,'app','src','main','java','org','genesis','preview','SetupWindows.java'),encoding='utf-8').read()
assert 'if (!r.optBoolean("newer")) { go.finish(Lang.t("This is the newest version", "Das ist die neueste Version"), v -> act[0].run()); return; }' in SETUP,'no newer version: the button itself says so'
assert 'if (r == null || r.has("failed")) {' in SETUP and 'go.back(shown[0]); go.setOnClickListener(v -> act[0].run()); Rows.all(); return;' in SETUP,'an error: the button can be tapped again, and the row above says what went wrong'
assert 'if(from!=null&&dialogs.contains(from)){leadsBack(from,()->then.then(r));return;}' in MAIN and 'if(r.has("failed")){error(r.optString("failed"));return;}' in MAIN,'when the window was closed meanwhile, the result stands on the main screen'
assert 'scripts/host-tests.sh' in CI,'this test runs on GitHub'
print('PASS update65 4 checks')
