#!/usr/bin/env python3
"""Create a bounded source update from two reviewed Git revisions (no secrets or workflows)."""
import argparse, hashlib, pathlib, re, struct, subprocess
p=argparse.ArgumentParser();p.add_argument('base');p.add_argument('target');p.add_argument('output',type=pathlib.Path);a=p.parse_args()
def git(*args):return subprocess.check_output(['git',*args])
def data(ref,path):return git('show',ref+':'+path)
def version(ref):
 s=data(ref,'app/build.gradle').decode();v=re.findall(r"(?m)^\s*versionName '([^']+)'$",s);c=re.findall(r'(?m)^\s*versionCode (\d+)$',s)
 assert len(v)==len(c)==1 and re.fullmatch(r'[1-9][0-9]{0,2}\.(0|[1-9][0-9]?)\.(0|[1-9][0-9]?)',v[0]);x,y,z=map(int,v[0].split('.'));assert int(c[0])==x*10000+y*100+z;return v[0],int(c[0])
def tree(ref):
 r={}
 for row in git('ls-tree','-r','-z',ref).split(b'\0'):
  if not row:continue
  meta,path=row.split(b'\t',1);mode,kind,oid=meta.decode().split();r[path.decode()]=(mode,kind,oid)
 return r
def field(s):
 b=s.encode();return struct.pack('>i',len(b))+b
def allowed(s):return len(s)<=240 and bool(re.fullmatch(r'[A-Za-z0-9_][A-Za-z0-9_./-]*',s)) and all(x and not x.startswith('.') and x not in ('build','__pycache__') for x in s.split('/')) and (s in ('README.md','RELEASE_NOTES.md','app/build.gradle','build.gradle','gradle.properties','settings.gradle') or s.startswith(('app/src/main/','host-tests/')))
b,bc=version(a.base);v,vc=version(a.target);assert vc>bc
old,new=tree(a.base),tree(a.target);changes=sorted(s for s in old.keys()|new.keys() if old.get(s)!=new.get(s));assert 2<=len(changes)<=120 and {'app/build.gradle','RELEASE_NOTES.md'}<=set(changes)
notes=data(a.target,'RELEASE_NOTES.md').decode();assert 0<len(notes.encode())<=8192
body=bytearray(field('GENESIS-GUPDATE-1')+field(b)+field(v)+field(notes)+struct.pack('>i',len(changes)))
for s in changes:
 if not allowed(s) or any(t[:2]!=('100644','blob') for t in (old.get(s),new.get(s)) if t):raise SystemExit('Unsupported source path/mode: '+s)
 raw=data(a.target,s) if s in new else None
 if raw is not None and len(raw)>2*1024*1024:raise SystemExit('File too large: '+s)
 body+=field(s)+field(old[s][2] if s in old else '-')+struct.pack('>i',len(raw) if raw is not None else -1)
 if raw is not None:body+=raw
assert len(body)+32<=8*1024*1024
body+=hashlib.sha256(body).digest();a.output.write_bytes(body);print(f'{b} -> {v}: {len(changes)} files, {len(body)} bytes, SHA256 {hashlib.sha256(body).hexdigest()}')
