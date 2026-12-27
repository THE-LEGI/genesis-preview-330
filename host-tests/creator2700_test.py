"""Pure Java creator and ownership tests plus static Android wiring assertions."""
from pathlib import Path
import subprocess,tempfile,xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[1]
java=root/'app/src/main/java/org/genesis/preview'
with tempfile.TemporaryDirectory() as d:
    subprocess.run(['javac','-d',d,*map(str,[java/'CreativeMedia.java',java/'CreatorSession.java',java/'MediaFiles.java',root/'host-tests/CreatorSessionTest.java'])],check=True,timeout=30)
    subprocess.run(['java','-cp',d,'org.genesis.preview.CreatorSessionTest'],check=True,timeout=30)
main=(java/'MainActivity.java').read_text();service=(java/'CreatorService.java').read_text();widget=(java/'GenesisWidget.java').read_text();native=(java/'NativeMedia.java').read_text();tools=(java/'MediaTools.java').read_text()
export=main[main.index('private void exportMedia('):];export=export[:export.index('\n    private ',10)]
ns='{http://schemas.android.com/apk/res/android}'
manifest=ET.parse(root/'app/src/main/AndroidManifest.xml').getroot()
sv=next(e for e in manifest.findall('application/service') if e.get(ns+'name')=='.CreatorService')
checks={
 'service is private and not sticky':sv.get(ns+'exported')=='false' and sv.get(ns+'stopWithTask')=='false' and 'START_NOT_STICKY' in service and 'START_STICKY' not in service,
 'foreground declaration and promotion':sv.get(ns+'foregroundServiceType')=='specialUse' and 'FOREGROUND_SERVICE_TYPE_SPECIAL_USE' in service and 'startForeground(OneNotice.ID' in service,
 'owner task closure': 'onTaskRemoved(Intent rootIntent){appRequested=false;cancelLocal();session.closeApp();reconcile();' in service,
 'widget explicit opening and closing': 'CreatorService.WIDGET,id' in widget and 'CreatorService.closeWidget(id)' in widget and 'void onDeleted' in widget and 'CreatorService.start(this,widget)' in main,
 'owner approved media before service submission': 0<tools.find('h.ask("authorize_local_action", data("password", password, "confirmed", true), r -> {')<tools.find('CreatorService.submit(a, op, file, ')<tools.find('/** The running work') and tools.count('CreatorService.submit(')==1 and 'CreatorService.submit(' not in main,
 'no service cloud or vault access': all(x not in service for x in ('native_bridge','RECORD_AUDIO','cloud_chat','Python.getInstance','BOOT_COMPLETED')),
 'local question-only background route': 'creatorLocalRunning=CreatorService.attachLocal(creatorLocalCancel);' in main and main.count('CreatorService.attachLocal(')==1 and 'ask(text,requestGeneration,false,"en",true)' in main,
 'privacy and expiry retained': 'if(creatorLocalRunning)cancelWork();queueLock();' in main and 'hidePrivateUi();sessionGrace.background' in main and 'if(!creatorLocalRunning||!CreatorService.active()||deviceLocked())cancelWork();' in main,
 'bounded wake lock and cancellation': 'wake.acquire(10*60*1000L)' in service and 'SystemClock.elapsedRealtime()>=deadline' in service and 'releaseWake();' in service,
 'new local creation methods': 'CreativeMedia.artwork(seed,side,cancelled)' in native and 'CreativeMedia.ambient(output,seed,cancelled)' in native,
 'owner export still authenticated': 0<export.find('asOwner(')<export.find('JSONObject auth=call("authorize_local_action",args("password",pass).put("confirmed",true));if(auth.has("error"))return auth;')<export.find('try(InputStream source=new FileInputStream(file);OutputStream dest=getContentResolver().openOutputStream(place,"w"))'),
 'no result content in notification': '"Your result is ready"' in service and 'Notification.VISIBILITY_SECRET' in service and '.setContentText(running?' in service,
}
for label,passed in checks.items():assert passed,label;print('PASS '+label)
print(len(checks),'static Android creator checks passed')
