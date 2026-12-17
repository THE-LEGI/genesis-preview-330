"""Update 30: fingerprint/PIN quick unlock. Python side runs offline; Keystore rules are checked in the source."""
import json,pathlib,sys,tempfile
root_dir=pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0,str(root_dir/'app/src/main/python'))
import native_bridge as b
n=0
def ok(value,label):
 global n
 assert value,label
 n+=1;print('PASS '+label,flush=True)
def call(cmd,**data):return json.loads(b.dispatch(cmd,json.dumps(data)))
with tempfile.TemporaryDirectory() as d:
 b.configure(pathlib.Path(d));pw='Owner-quick-unlock-3000'
 ok(call('create',password=pw,confirm=pw)['unlocked'],'owner setup')
 ok(call('check_passphrase',password=pw)=={'verified':True},'real passphrase verified before it is stored')
 ok(call('check_passphrase',password='Wrong-passphrase-3000').get('error'),'wrong passphrase never stored');b._core.OWNER_NEXT=0
 call('convenience_mode',password=pw,required=False,confirmed=True)
 ok(call('check_passphrase',password='',confirmed=True).get('error'),'convenience mode still needs the real passphrase')
 ok(call('verify_owner',password='',confirmed=True).get('verified'),'(convenience mode itself unchanged)')
 call('convenience_mode',password=pw,required=True,confirmed=True);call('lock')
 ok(call('check_passphrase',password=pw).get('error'),'not available while locked')
 ok(call('unlock',password='Wrong-passphrase-3000')['error'].startswith('Passphrase falsch'),'wrong stored passphrase is recognisable (app turns quick unlock off)')
src=(root_dir/'app/src/main/java/org/genesis/preview/BiometricVault.java').read_text()
java=(root_dir/'app/src/main/java/org/genesis/preview/MainActivity.java').read_text()
manifest=(root_dir/'app/src/main/AndroidManifest.xml').read_text()
ok('"AndroidKeyStore"' in src and 'setUserAuthenticationRequired(true)' in src and 'setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG | KeyProperties.AUTH_DEVICE_CREDENTIAL)' in src,'key usable only right after strong biometric or phone PIN, per use')
ok('setInvalidatedByBiometricEnrollment(true)' in src and 'KeyPermanentlyInvalidatedException' in src,'new fingerprints invalidate the key')
ok('new BiometricPrompt.CryptoObject(cipher)' in src and src.count('doFinal(')==2,'passphrase only encrypted/decrypted inside the authenticated operation')
ok('Log.' not in src and 'putString(DATA, Base64.encodeToString(blob' in src and 'passphrase' not in src.split('putString(DATA')[1].split(')')[0],'only ciphertext stored, nothing logged')
ok('BIOMETRIC_WEAK' not in src and 'AUTH_BIOMETRIC_WEAK' not in src,'weak biometrics never accepted')
ok('BiometricVault.clear(this);r.put("error"' in java and 'startsWith("Passphrase falsch")' in java,'stale stored passphrase turns quick unlock off')
ok('call("check_passphrase",args("password",p)),r->BiometricVault.enroll(this,p' in java,'enrolment only after the passphrase was verified')
ok('android.permission.USE_BIOMETRIC' in manifest and 'USE_FINGERPRINT' not in manifest,'only the standard biometric permission')
print(n,'quick unlock checks passed')
