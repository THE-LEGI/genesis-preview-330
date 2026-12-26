"""Update 30: automatic encrypted backup before updates and migrations, with restore. Offline fixtures only."""
import json,os,pathlib,secrets,stat,sys,tempfile
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/'app/src/main/python'))
import native_bridge as b,native_snapshot as snap
n=0
def ok(value,label):
 global n
 assert value,label
 n+=1;print('PASS '+label,flush=True)
def call(cmd,**data):return json.loads(b.dispatch(cmd,json.dumps(data)))

# Chunked encryption on its own: order, truncation and extension are all detected.
with tempfile.TemporaryDirectory() as d:
 d=pathlib.Path(d);key=secrets.token_bytes(32);old=snap.CHUNK;snap.CHUNK=4096
 try:
  data=secrets.token_bytes(4096*3+1234);(d/'p').write_bytes(data)
  snap._encrypt(d/'p',d/'s',key);raw=(d/'s').read_bytes()
  ok(data not in raw and raw[:8]==snap.MAGIC,'copy is encrypted as a whole')
  ok(snap._decrypt(d/'s',d/'o',key)==snap._sha(d/'p') and (d/'o').read_bytes()==data,'multi-chunk round trip')
  size=4+12+4096+16;head,chunks=raw[:16],[raw[16+i*size:16+(i+1)*size] for i in range(4)]
  def bad(blob,label):
   (d/'x').write_bytes(blob)
   try:snap._decrypt(d/'x',None,key)
   except ValueError:ok(True,label);return
   raise AssertionError(label)
  bad(head+chunks[1]+chunks[0]+b''.join(chunks[2:]),'reordered chunks refused')
  bad(head+b''.join(chunks[:3]),'missing final chunk refused')
  bad(raw+b'x','extra data refused')
  bad(raw[:40]+bytes([raw[40]^1])+raw[41:],'altered byte refused')
  try:snap._decrypt(d/'s',None,secrets.token_bytes(32));ok(False,'wrong key')
  except ValueError:ok(True,'wrong key refused')
  (d/'e').write_bytes(b'');snap._encrypt(d/'e',d/'es',key);ok(snap._decrypt(d/'es',None,key)==snap._sha(d/'e'),'empty file round trip')
 finally:snap.CHUNK=old

with tempfile.TemporaryDirectory() as d:
 root=pathlib.Path(d);b.configure(root);b.set_language('en');core=b._core;pw='Owner-snapshot-test-3000'
 b._first_start_snapshot()
 ok(snap.listing(root)==[] and snap.version_marker(root)==core.VERSION,'fresh install: no copy, version recorded')
 ok(call('pre_update_snapshot',target='30.1.0')=={'skipped':'no data'},'no data: nothing to copy')
 ok(call('create',password=pw,confirm=pw)['unlocked'],'owner setup')
 first=core.save_memory_text('Snapshot note before update')
 r=call('pre_update_snapshot',target='30.1.0')['snapshot']
 ok(r['reason']=='update' and r['from_version']==core.VERSION and r['to_version']=='30.1.0','copy before update records both versions')
 f=root/'pre-update'/(r['name']+'.gsnap');raw=f.read_bytes()
 ok(stat.S_IMODE(f.stat().st_mode)==0o600 and stat.S_IMODE((root/'pre-update').stat().st_mode)==0o700,'private file permissions')
 ok(b'owner_password_hash' not in raw and b'SQLite format' not in raw and b'Snapshot note' not in raw,'nothing readable without the installation key')
 ok(not list((root/'pre-update').glob('*.tmp')),'no temporary files left')
 ok(call('pre_update_snapshot',target='../x').get('error'),'invalid target version refused')
 ok(call('pre_update_list')['snapshots'][0]['name']==r['name'],'listed for the owner')
 second=core.save_memory_text('Snapshot note after update')
 ok(call('pre_update_restore',name=r['name'],password=pw).get('error'),'restore needs confirmation')
 ok(call('pre_update_restore',name=r['name'],password='Wrong-passphrase-3000',confirmed=True).get('error'),'restore needs the owner')
 core.OWNER_NEXT=0
 res=call('pre_update_restore',name=r['name'],password=pw,confirmed=True)
 ok(res.get('restored')==r['name'] and res['unlocked'] is False and res['safety'],'restored, locked, current state saved first')
 ok(call('unlock',password=pw)['unlocked'],'unlocks with restored data')
 def has(t):
  with core.db() as c:return any(t in str(row[0] or '') for row in c.execute('SELECT body FROM notes'))
 ok(has('Snapshot note before update') and not has('Snapshot note after update'),'data is exactly as before the update')
 safety=[x for x in snap.listing(root) if x['reason']=='before-restore']
 ok(len(safety)==1 and safety[0]['name']==res['safety'],'safety copy listed')
 call('lock')
 ok(call('pre_update_restore',name=res['safety'],password='Wrong-passphrase-3000',confirmed=True).get('error'),'locked restore: wrong passphrase refused')
 ok(core.OWNER_NEXT>0,'failed attempts are rate-limited');core.OWNER_NEXT=0
 back=call('pre_update_restore',name=res['safety'],password=pw,confirmed=True)
 ok(back.get('restored')==res['safety'],'locked restore with the passphrase stored in that copy (undo)')
 call('unlock',password=pw)
 ok(has('Snapshot note after update') and has('Snapshot note before update'),'undo brings the later note back')
 # Damaged or foreign copies never touch live data.
 name=snap.listing(root)[-1]['name'];g=root/'pre-update'/(name+'.gsnap');keep=g.read_bytes()
 g.write_bytes(keep[:100]+bytes([keep[100]^1])+keep[101:])
 ok('damaged' in call('pre_update_restore',name=name,password=pw,confirmed=True).get('error',''),'damaged copy refused')
 ok(has('Snapshot note after update'),'live data unchanged after refusal')
 g.write_bytes(keep[:-20]);ok(call('pre_update_restore',name=name,password=pw,confirmed=True).get('error'),'truncated copy refused')
 g.write_bytes(keep);meta=json.loads(g.with_suffix('.json').read_text());meta['key_id']='0'*16;g.with_suffix('.json').write_text(json.dumps(meta))
 ok('different installation' in call('pre_update_restore',name=name,password=pw,confirmed=True).get('error',''),'copy of another installation refused')
 ok(call('pre_update_restore',name='../../data/genesis',password=pw,confirmed=True).get('error'),'path names refused')
 # Retention and first start of a new version.
 for _ in range(4):call('pre_update_snapshot',target='30.1.0')
 ok(len(list((root/'pre-update').glob('*.gsnap')))==snap.KEEP==3,'only the newest three copies are kept')
 snap.set_version_marker(core,root,'28.0.0');b._first_start_snapshot()
 latest=snap.listing(root)[0]
 ok(latest['reason']=='migration' and latest['from_version']=='28.0.0' and latest['to_version']==core.VERSION,'first start of a new version copies the data first')
 ok(snap.version_marker(root)==core.VERSION,'marker updated after a good copy')
 count=len(snap.listing(root));b._first_start_snapshot();ok(len(snap.listing(root))==count,'no second copy for the same version')
 real=snap.shutil.disk_usage
 snap.shutil.disk_usage=lambda p:type('U',(),{'free':1024})()
 try:
  snap.set_version_marker(core,root,'28.0.0');b._first_start_snapshot()
  ok('Not enough free storage' in b._snapshot_problem and snap.version_marker(root)=='28.0.0','low storage: owner told, retried next start')
  ok('Not enough free storage' in call('pre_update_snapshot',target='30.1.0').get('error',''),'low storage before update reported to the app')
 finally:snap.shutil.disk_usage=real
 b._first_start_snapshot();ok(b._snapshot_problem=='' and snap.version_marker(root)==core.VERSION,'retry succeeds once space is free')
 ok(call('status')['unlocked'],'snapshots never lock or change the running session')
 src=pathlib.Path(b.__file__).read_text()+pathlib.Path(snap.__file__).read_text()
 ok('urllib' not in pathlib.Path(snap.__file__).read_text() and 'socket' not in pathlib.Path(snap.__file__).read_text(),'backup module has no network access')
print(n,'snapshot checks passed')
