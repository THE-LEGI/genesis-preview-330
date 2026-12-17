"""Native access policy regression tests (no Android or live network)."""
import json,pathlib,sys,tempfile
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/'app/src/main/python'))
import native_bridge as b
n=0
def c(op,**d):return json.loads(b.dispatch(op,json.dumps(d)))
def ok(value,label):
 global n
 assert value,label
 n+=1;print('PASS '+label,flush=True)
with tempfile.TemporaryDirectory() as tmp:
 root=pathlib.Path(tmp);pw='Convenience-test-owner-600';key='gsk_'+'A'*40
 b.configure(root)
 ok('error' in c('convenience_mode',required=False,password=pw,confirmed=True),'locked activation rejected')
 r=c('create',password=pw,confirm=pw);ok(r['unlocked'] and r['action_password_required'],'new setup remains protected')
 old_hash=b._core.setting('owner_password_hash');old_key=b._core.VAULT_KEY.read_bytes()
 c('remember',text='Keep this protected memory.')
 ok('error' in c('verify_owner',password='',confirmed=True),'normal mode requires passphrase')
 ok('error' in c('convenience_mode',required=False,password=pw),'opt-in requires explicit confirmation')
 r=c('app_password_mode',required=False,password=pw,confirmed=True);ok(not r['app_password_required'] and r['action_password_required'],'legacy opening-password opt-out retains action auth')
 ok('error' in c('research_online',enabled=True,password='',confirmed=True),'legacy mode does not silently expand privileges')
 r=c('convenience_mode',required=False,password=pw,confirmed=True);ok(not r['app_password_required'] and not r['action_password_required'],'explicit convenience opt-in')
 ok(b._core.setting('owner_password_hash')==old_hash and b._core.VAULT_KEY.read_bytes()==old_key,'owner hash and vault key unchanged')
 ok('error' in c('verify_owner',password=''),'explicit confirmation required for source/credential action')
 ok(c('verify_owner',password='',confirmed=True)['verified'],'confirmed source or credential action without repeated password')
 ok('error' in c('research_online',enabled=True,password=''),'Web still requires consent')
 ok(c('research_online',enabled=True,password='',confirmed=True)['research_online'],'Web opt-in without password')
 ok(c('cloud_key',password='',key=key,confirmed=True)['configured'],'key storage without password')
 ok(c('cloud_enable',password='',mode='quality',confirmed=True)['mode']=='quality','online session without password')
 ok(c('recall_enable',password='',confirmed=True)['authorized'],'memory recall without password')
 ok('error' in c('export_backup',password='',confirmed=True),'backup encryption still requires passphrase')
 ok('error' in c('verify_backup',password='',confirmed=True),'backup verification still requires passphrase')
 r=c('suspend');ok(not r['unlocked'],'suspend clears session')
 ok('error' in c('verify_owner',password='',confirmed=True),'suspended privileged action rejected')
 r=c('resume');ok(r['unlocked'] and not r['action_password_required'],'device-only resume retains choice')
 ok(c('cloud_status')['mode']=='local','online consent revoked on suspend')
 ok('error' in c('authorize_local_action',password=''),'file action requires confirmation')
 ok(c('authorize_local_action',password='',confirmed=True)['unlocked'],'confirmed file action without password')
 ok('Keep this protected memory' in c('search',text='protected memory')['answer'],'memory preserved')
 r=c('convenience_mode',required=True,password=pw,confirmed=True);ok(r['action_password_required'] and r['app_password_required'],'password protection restored')
 ok('error' in c('verify_owner',password='',confirmed=True),'restored protection denies empty password')
 c('convenience_mode',required=False,password=pw,confirmed=True)
 r=c('lock');ok(not r['unlocked'] and r['action_password_required'],'explicit lock restores password mode')
 ok(not c('resume')['unlocked'],'explicit lock cannot be bypassed by resume')
 ok('error' in c('authorize_local_action',password='',confirmed=True),'explicit lock cannot be bypassed by file action')
 ok(c('unlock',password=pw)['unlocked'],'original password still valid')
 (root/'app-access-mode').write_text('invalid marker')
 ok(c('status')['action_password_required'],'invalid marker fails closed')
print(f'{n}/{n} convenience checks passed')
