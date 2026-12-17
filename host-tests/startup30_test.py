"""Update 30: faster start. The bundled core is compiled once per version, never from a stale cache."""
import json,pathlib,shutil,subprocess,sys,tempfile,time,importlib.util
here=pathlib.Path(__file__).resolve().parents[1];py=here/'app/src/main/python'
n=0
def ok(value,label):
 global n
 assert value,label
 n+=1;print('PASS '+label,flush=True)
RUN='''import sys,json,time,pathlib;sys.path.insert(0,%r);import native_bridge as b
root=pathlib.Path(sys.argv[1]);t=time.perf_counter();r=json.loads(b.startup_json(root,root/'runtime'/'genesis_core.py'));
print(json.dumps({'ok':'error' not in r,'version':r.get('version'),'seconds':time.perf_counter()-t,'mark':getattr(b._core,'STARTUP30_MARK',None)}))'''%str(py)
def start(root):
 out=subprocess.run([sys.executable,'-c',RUN,str(root)],capture_output=True,text=True,timeout=300)
 assert out.returncode==0,out.stderr[-2000:]
 return json.loads(out.stdout.strip().splitlines()[-1])
with tempfile.TemporaryDirectory() as d:
 root=pathlib.Path(d);(root/'runtime').mkdir(parents=True)
 core=root/'runtime'/'genesis_core.py'
 def install(extra=b''):
  # Same as the app: a fresh copy of the bundled core at every start.
  tmp=root/'runtime'/'core.part';tmp.write_bytes((py/'genesis_core.py').read_bytes()+extra);tmp.replace(core)
 install();first=start(root)
 cache=pathlib.Path(importlib.util.cache_from_source(str(core)))
 ok(first['ok'] and cache.is_file(),'first start compiles and keeps a cache')
 head=cache.read_bytes()[:16]
 ok(int.from_bytes(head[4:8],'little')==3 and head[8:]==importlib.util.source_hash(core.read_bytes()),'cache is checked against the exact source')
 times=[]
 for _ in range(3):install();times.append(start(root)['seconds'])
 ok(cache.read_bytes()[:16]==head,'fresh copy of the same core reuses the cache')
 install(b'\nSTARTUP30_MARK=30\n');changed=start(root)
 ok(changed['ok'] and changed['mark']==30,'changed core is never served from the old cache')
 ok(cache.read_bytes()[:16]!=head,'cache rebuilt for the new core')
 shutil.rmtree(cache.parent);install();ok(start(root)['ok'],'missing cache: normal start')
 cache.parent.mkdir(exist_ok=True);cache.write_bytes(b'garbage');install();again=start(root)
 ok(again['ok'] and again['mark'] is None,'damaged cache ignored and replaced')
 (cache.parent).chmod(0o500)
 try:
  cache.unlink(missing_ok=True) if False else None
  install(b'\nSTARTUP30_MARK=31\n');ok(start(root)['mark']==31,'read-only cache folder: still starts from source')
 finally:cache.parent.chmod(0o700)
 print('startup seconds: first %.2f, cached %s'%(first['seconds'],', '.join('%.2f'%t for t in times)))
print(n,'startup checks passed')
