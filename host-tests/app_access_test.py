"""Native access mode checks; no device credentials or real owner data."""
import sys,pathlib,tempfile,json,time
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/'app/src/main/python'))
import native_bridge as b
n=0
def call(op,**d):return json.loads(b.dispatch(op,json.dumps(d)))
def ok(value,label):
 global n
 assert value,label;n+=1;print('PASS',label,flush=True)
with tempfile.TemporaryDirectory() as d:
 root=pathlib.Path(d);pw='Local-test-owner-4821'
 b.configure(d)
 ok(call('resume')['app_password_required'] and not call('status')['unlocked'],'fresh install stays protected')
 ok('error' in call('app_password_mode',required=False,password=pw,confirmed=True),'locked mode changes denied')
 ok(call('create',password=pw,confirm=pw)['unlocked'],'owner setup')
 ok('error' in call('app_password_mode',required=False,password=pw),'explicit confirmation required')
 ok('error' in call('app_password_mode',required=False,password='incorrect-password',confirmed=True),'wrong passphrase denied')
 ok(call('status')['app_password_required'],'wrong password did not disable protection')
 b._core.OWNER_NEXT=0
 ok(call('app_password_mode',required=False,password=pw,confirmed=True)['app_password_required'] is False,'verified opt-out')
 marker=root/'app-access-mode'
 ok(marker.read_bytes()==b'device-only-v1\n' and marker.stat().st_mode&0o077==0,'private marker contains no credential')
 ok(call('remember',text='Keep this test memory')=={'answer':'Saved locally.'},'ordinary access')
 ok(not call('suspend')['unlocked'] and 'error' in call('native_context'),'background clears authentication')
 ok(call('resume')['unlocked'],'foreground restores opted-out session')
 ok('error' in call('research_online',confirmed=True,enabled=False),'sensitive action still needs passphrase')
 b.configure(d)
 ok(not call('status')['unlocked'] and call('resume')['unlocked'],'cold initialization respects saved mode')
 ok(call('lock')['app_password_required'] and not call('resume')['unlocked'],'manual lock restores protection')
 ok(call('unlock',password=pw)['unlocked'],'original password still valid')
 ok(not call('app_password_mode',required=False,password=pw,confirmed=True)['app_password_required'],'disable again')
 ok(call('app_password_mode',required=True,password=pw,confirmed=True)['app_password_required'],'enable again')
 ok(not call('suspend')['unlocked'] and not call('resume')['unlocked'],'protected resume stays locked')
 marker.write_text('invalid')
 ok(call('resume')['app_password_required'] and not call('resume')['unlocked'],'invalid preference fails closed')
 ok(call('unlock',password=pw)['unlocked'],'owner can recover after corrupt preference')
 ok('Keep this test memory' in str(call('search',text='Keep this test memory')),'existing memory preserved')
 b._core.OWNER_NEXT=0
 ok(call('app_password_mode',required=False,password=pw,confirmed=True)['app_password_required'] is False,'valid marker still works')
 marker.chmod(0o644);ok(b._access_mode()=='protected','loose marker permissions rejected');marker.chmod(0o600)
 marker.write_bytes(b'x'*65);ok(b._access_mode()=='protected','oversized marker rejected')
 marker.unlink();target=root/'external-marker';target.write_bytes(b'device-only-v1\n');target.chmod(0o600);marker.symlink_to(target)
 ok(b._access_mode()=='protected','linked marker rejected');marker.unlink();target.unlink()
 import os
 os.mkfifo(marker,0o600);ok(b._access_mode()=='protected','special-file marker rejected without blocking');marker.unlink()
print(n,'app access checks passed')
