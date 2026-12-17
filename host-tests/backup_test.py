import sys,pathlib,tempfile,json,os,subprocess,time
root=pathlib.Path(__file__).resolve().parents[1];sys.path.insert(0,str(root/'app/src/main/python'))
import native_bridge as b
n=0
def c(op,**d):return json.loads(b.dispatch(op,json.dumps(d)))
def ok(x,msg):
 global n
 assert x,msg;n+=1;print('PASS',msg,flush=True)
with tempfile.TemporaryDirectory() as t:
 p=pathlib.Path(t);b.configure(p/'owner');pw='Backup-Owner-123456';file=p/'owner/native-backup.gvault'
 ok('error' in c('export_backup',password=pw,confirmed=True),'locked export denied')
 ok('error' in c('verify_owner',password=pw),'locked update configuration denied')
 ok(c('create',password=pw,confirm=pw)['unlocked'],'owner created')
 ok(c('verify_owner',password=pw).get('verified') is True,'owner confirmation for private release setup')
 c('remember',text='Backup verification sample.')
 ok('workflow #1' in c('ask',text='Save workflow: 1+1 | 2+2')['answer'],'encrypted workflow included in vault')
 ok('error' in c('export_backup',password=pw,confirmed=False) and not file.exists(),'explicit consent required')
 ok('error' in c('export_backup',password='Incorrect-Owner-123456',confirmed=True) and not file.exists(),'wrong owner password denied')
 time.sleep(2.1)
 r=c('export_backup',password=pw,confirmed=True);ok(r.get('integrity')=='ok' and file.is_file(),'verified encrypted export')
 ok(b'Backup verification sample' not in file.read_bytes(),'no plaintext in backup')
 child='''import native_bridge as b, sys,json
b.configure(sys.argv[1])
def c(op,**d):return json.loads(b.dispatch(op,json.dumps(d)))
assert c('restore',path=sys.argv[2],password='Backup-Owner-123456')['has_data']
assert c('unlock',password='Backup-Owner-123456')['unlocked']
assert 'Backup verification sample' in c('search',text='Backup verification')['answer']
assert '0/2' in c('ask',text='View workflow: 1')['answer']
'''
 r=subprocess.run([sys.executable,'-c',child,str(p/'restored'),str(file)],env={**os.environ,'PYTHONPATH':str(root/'app/src/main/python')},capture_output=True,text=True,timeout=60)
 ok(r.returncode==0,'independent restore verified: '+r.stderr)
 ok('Backup verification sample' in c('search',text='Backup verification')['answer'],'original preserved')
 import zlib,lzma
 from unittest.mock import patch
 core=b._core
 def rejects(fn,label):
  try:fn()
  except (ValueError,OSError,zlib.error,lzma.LZMAError):ok(True,label)
  else:raise AssertionError(label)
 ok(core.unpack_text(core.seal_text('sample '*1000))=='sample '*1000,'encrypted compressed round trip')
 ok(core.unpack_text(core.TEXT_MAGIC+zlib.compress(b'legacy'))=='legacy','legacy zlib retained')
 ok(core.unpack_text(core.ARCHIVE_MAGIC+lzma.compress(b'legacy'))=='legacy','legacy lzma retained')
 rejects(lambda:core.bounded_vault_decode(zlib.compress(b'legacy')[:-1]),'truncated stream rejected')
 rejects(lambda:core.bounded_vault_decode(zlib.compress(b'legacy')+b'extra'),'trailing compressed bytes rejected')
 with patch.object(core,'VAULT_TEXT_LIMIT',1024):
  rejects(lambda:core.bounded_vault_decode(zlib.compress(b'a'*1025)),'expanded record size bounded')
 key=core.vault_key();payload=core.backup_payload();wrong=bytes([key[0]^1])+key[1:]+payload[32:]
 rejects(lambda:core.backup_decrypt(core.backup_encrypt(wrong)),'local backup key mismatch rejected')
 file_key=core.VAULT_KEY
 ok(core.read_private_file(file_key,32)==key,'private key read')
 rejects(lambda:core.read_private_file(file_key,31),'oversized key read rejected')
print(n,'backup checks passed')
