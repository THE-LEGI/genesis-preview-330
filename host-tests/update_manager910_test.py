"""Structural regression for Android dialog layout and the safe release fallback.
This does not replace Android instrumentation or actual permissions testing.
"""
from pathlib import Path
root=Path(__file__).resolve().parents[1]/'app/src/main/java/org/genesis/preview'
main=(root/'MainActivity.java').read_text();job=(root/'AutomaticUpdateJob.java').read_text();monitor=(root/'PendingBuildJob.java').read_text();remote=(root/'RemoteUpdates.java').read_text()
setup=(root/'SetupWindows.java').read_text();menu=setup.split('    void folder() {',1)[1].split('// ---- how things stand ----',1)[0]
n=0
def check(x,name):
 global n
 assert x,name
 n+=1;print('PASS',name)
# Update 78: a window of rows; it can scroll, every row is one control, and nothing competes with it.
check('s.open(h.window()' in menu and '.setMessage(' not in menu and '.setItems(' not in menu and 'b.setView(scroll(place)).create()' in (root/'Windows.java').read_text(),'explicit scrollable layout, not competing message/list')
for row in ('Authorize / change update folder','Allow phone notifications','Scan now','View update notifications','Resolve stopped submission','Hold to stop using it'):
 check(menu.count(row)==1,'visible control: '+row)
check('s.rows.tap(' in menu and 'go(s, Do.FOLDER)' in menu and 'go(s, Do.UNBLOCK)' in menu and 'h.go(Do.NOTICES)' in menu and 'case FOLDER:authorizeUpdateFolder();break;case UNBLOCK:resolveAutomaticSubmission();break;' in main,'every row leads to its action')
check('go(s, Do' in setup and 'h.go(Do.PROGRESS)' in setup and '"Look at the build"' in setup and 'case PROGRESS:closeDialogs();buildProgress();break;' in main,'the build can be looked at')
check('AutomaticUpdateJob.lastScan(a)' in menu,'last scan visible')
check('AutomaticUpdateJob.notificationsAllowed(a)' in menu,'notification permission shown')
check('requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},96)' in main,'notification request path')
check('if(code==96&&unlocked)' in main,'permission result handled')
check('ACTION_OPEN_DOCUMENT_TREE' in main and '&&authorized&&!deviceLocked()&&!actionPasswordRequired' in main,'folder picker callback rechecks authorization')
check('AutomaticUpdatePolicy.folderName(id)' in job and 'takePersistableUriPermission' in job,'dedicated folder and persistent permission')
check('AutomaticUpdatePolicy.canCheckRelease' in monitor and 'run.optBoolean("problem")' in monitor,'fallback after failure check')
check('BuildSubmit.verifyReleaseTag(c,code,v,cancelled)' in remote and 'UpdateInstaller.validate(c,file,code)' in remote,'exact commit and signed APK gates retained')
check('BuildSubmit.download(this)' in monitor and '!cm.isActiveNetworkMetered()' in monitor,'existing unmetered automatic download rule preserved')
check('setMinimumLatency(1000)' in job and 'JobScheduler.RESULT_SUCCESS' in job,'scan scheduling result checked')
print(f'{n} structural update-manager checks passed (no Android runtime)')

# Direct sharing remains an explicit review, never an exported auto-submit action.
import xml.etree.ElementTree as ET
# root = app/src/main/java/org/genesis/preview
manifest=root.parents[3]/'AndroidManifest.xml'
ns='{http://schemas.android.com/apk/res/android}'
tree=ET.parse(manifest)
filters=tree.findall('.//activity/intent-filter')
check(any(any(x.get(ns+'name')=='android.intent.action.SEND' for x in f.findall('action')) and any(x.get(ns+'mimeType')=='application/octet-stream' for x in f.findall('data')) for f in filters),'binary file share registration')
share=main.split('private boolean handleSharedUpdate(){',1)[1].split('private void pickSourceUpdate(){',1)[0]
check('!unlocked||!resumed||busy||lockQueued||deviceLocked()' in share,'share waits for unlocked foreground')
check('setIntent(new Intent(this,MainActivity.class))' in share,'consume share once')
check('Intent.EXTRA_STREAM' in share and 'raw instanceof Uri' in share,'single URI payload required')
check('FLAG_GRANT_READ_URI_PERMISSION' in share and '"content".equals(uri.getScheme())' in share,'content URI with read grant only')
check('clips.getItemCount()!=1' in share,'reject multiple shared files')
check('inspectSourceUpdate(uri)' in share and 'BuildSubmit.submit(' not in share,'normal import and approval gate')
import re
check(len(re.findall(r'if\(!handleSharedUpdate\(\)(?:&&!openPlace\(\))?\)openUpdateNotice\(\);',main))==3 and 'if(busy)return;}\n        if(waiting.isEmpty()||busy' in main,'cold and warm delivery handled, also after coming back and after a finished job')
print(f'{n} total structural update-manager checks passed (no Android runtime)')
