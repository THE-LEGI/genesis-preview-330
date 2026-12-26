import sys,os,base64,json,pathlib,tempfile,hashlib,subprocess
p=pathlib.Path(__file__).resolve().parents[1];sys.path.insert(0,str(p/'app/src/main/python'))
old_path,new_path=map(pathlib.Path,sys.argv[1:3])
import native_bridge as b
count=0
def check(x,name):
 global count
 assert x,name;count+=1;print('PASS',name,flush=True)
def call(op,**data):return json.loads(b.dispatch(op,json.dumps(data)))
with tempfile.TemporaryDirectory() as t:
 root=pathlib.Path(t);s=b.configure(root/'preview');check(s['version']=='3.30.0' and not s['has_data'],'empty offline preview');check('error' in call('ask',text='average of 2, 4, 6'),'locked request rejected');check('error' in call('create',password='short',confirm='short'),'short password rejected');pw='Test-Owner-123456';check(call('create',password=pw,confirm=pw)['unlocked'],'fresh owner creation');check(call('ask',text='What is the average of 2, 4, 6?')['answer'].startswith('Average 4'),'actual reasoning');check(call('ask',text='Write a short story')['needs_model'] is True,'no model capability claim');check(call('remember',text='Cedar engine runs on a green battery.')['answer']=='Saved locally.','save memory');check('Cedar engine' in call('search',text='Cedar engine')['answer'],'retrieve memory');check('error' in call('create',password=pw,confirm=pw),'overwrite prohibited');check(not call('lock')['unlocked'],'lock');check('error' in call('search',text='Cedar'),'locked search rejected');check(call('unlock',password=pw)['unlocked'],'owner unlock');check('error' in call('unknown',text='test'),'unsupported action rejected');blob,report=b._core.migration_backup260('Migration-Passphrase-123');file=root/'export.gvault';file.write_bytes(blob);check(report['integrity']=='ok','verified real export');
 # Simulate fresh independent application process for restore.
 test='''import native_bridge as b, sys,json,pathlib
root,path=sys.argv[1:];b.configure(root)
def c(op,**d):return json.loads(b.dispatch(op,json.dumps(d)))
assert 'error' in c('restore',path=path,password='Incorrect-Passphrase')
assert not c('status')['has_data']
r=c('restore',path=path,password='Migration-Passphrase-123');assert r['has_data'] and not r['unlocked'],r
assert c('unlock',password='Test-Owner-123456')['unlocked']
assert 'Cedar engine' in c('search',text='Cedar engine')['answer']
assert 'error' in c('restore',path=path,password='Migration-Passphrase-123')
print('restore flow passed')'''
 env=dict(os.environ,PYTHONPATH=str(p/'app/src/main/python'));r=subprocess.run([sys.executable,'-c',test,str(root/'restored'),str(file)],env=env,capture_output=True,text=True,timeout=30);check(r.returncode==0,'independent restore flow: '+r.stdout+r.stderr);check(b._core.DB.exists(),'original intact');
 # Prior updater validation with actual old source.
 import importlib.util
 old=json.loads(old_path.read_text());old_bytes=base64.b64decode(old['file'],validate=True);assert hashlib.sha256(old_bytes).hexdigest()==old['sha256'];old_source=root/'old.py';old_source.write_bytes(old_bytes);sp=importlib.util.spec_from_file_location('old',old_source);m=importlib.util.module_from_spec(sp);sys.modules['old']=m;sp.loader.exec_module(m);pkg=json.loads(new_path.read_text());_,v=m.unpack_update_package({'package':pkg});check(v['version']=='3.30.0','old updater accepts package');check(hashlib.sha256(base64.b64decode(pkg['file'])).hexdigest()==pkg['sha256'],'package checksum');check(base64.b64decode(pkg['file'])==(p/'app/src/main/python/genesis_core.py').read_bytes(),'embedded core matches update');check(b._core.package_selfcheck110()['passed']==b._core.package_selfcheck110()['total'],'package catalog regression')
 check(call('ask',text='What is the average of 2, 4, 6?')['origin']=='Local exact answer','tool provenance')
 check(not call('model_info')['installed'],'missing model distinguished from engine failure')
 import struct
 folder=root/'preview/native-model';folder.mkdir();staged=folder/'import-demo.part';key=b'general.architecture';value=b'qwen2'
 fixture=b'GGUF'+struct.pack('<IQQ',3,1,1)+struct.pack('<Q',len(key))+key+struct.pack('<IQ',8,len(value))+value+b'\0'*1024
 staged.write_bytes(fixture);check(call('staged_model_info',path=str(staged))['compatible_candidate'],'synthetic Qwen metadata identified before publish')
 check('error' in call('staged_model_info',path=str(file)),'arbitrary file metadata read denied')
 staged.rename(folder/'local.gguf');check(call('model_info')['architecture']=='qwen2','fixed model slot metadata')
 (folder/'local.gguf').write_bytes(fixture.replace(b'qwen2',b'llama'));check(not call('model_info')['compatible_candidate'],'unsupported architecture rejected')
 call('lock');check('error' in call('model_info'),'model metadata requires owner');check('error' in call('staged_model_info',path=str(staged)),'staged model validation requires owner')
print(count,'checks passed')
