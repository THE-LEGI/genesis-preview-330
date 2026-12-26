"""Update 78: every program of the starter shelf passes its tests in a box like the app's own, and her shelf finds the right one."""
import json,os,pathlib,re,subprocess,sys,tempfile
R=pathlib.Path(__file__).resolve().parents[1];sys.dont_write_bytecode=True;sys.path.insert(0,str(R/'app/src/main/python'))
import native_starter as starter,native_workshop as W,native_creations as C
n=0
def ok(c,name):
    global n
    assert c,name
    n+=1
P=starter.programs()
def box(jobs):
    """Runs many programs in one go: [[code page, [inputs]], …] -> [[[input,'ok'|'error',output],…],…]"""
    js='const vm=require("vm");const J=%s;const out=[];for(const [a,b,ins] of J){const c=vm.createContext({});c.window=c;try{vm.runInContext(a,c)}catch(e){};try{vm.runInContext(b,c)}catch(e){if(c.onerror)c.onerror(e.message,"",0)};out.push(ins.map(i=>{c.__i=i;try{const r=JSON.parse(vm.runInContext("window.__genesisRun(__i)",c,{timeout:4000}));return [i,r.ok?"ok":"error",r.out]}catch(e){return [i,"error",String(e.message)]}}))}console.log(JSON.stringify(out))'
    parts=[]
    for html,inputs in jobs:
        s=re.findall(r'<script>(.*?)</script>',html,flags=re.S);parts.append([s[0],'\n'.join(s[1:]),inputs])
    with tempfile.NamedTemporaryFile('w',suffix='.js',delete=False,encoding='utf-8') as f:f.write(js%json.dumps(parts))
    try:r=subprocess.run(['node',f.name],capture_output=True,text=True,timeout=100,encoding='utf-8')
    finally:os.unlink(f.name)
    assert r.returncode==0,r.stderr[-800:]
    return json.loads(r.stdout)
if __name__=='__main__':
    ok(len(P)>=100 and len({p['name'] for p in P})==len(P),'at least a hundred different programs')
    runs=box([[W.program_html(p),[t['input'] for t in p['tests']]] for p in P]);bad=[]
    for p,r in zip(P,runs):
        ok(len(p['tests'])>=2 and p['ask'] and p['about'],p['name']+' is complete')
        C.tool_spec({'name':p['name'],'description':p['about'],'code':p['code'],'tests':p['tests']})      # passes the same check as everything she writes
        for t,x in zip(p['tests'],r):
            if x[1]!='ok' or x[2].strip()!=t['expect'].strip():bad.append((p['name'],t['input'],t['expect'],x[2]))
            else:n+=1
    for b in bad:print('FAIL %s: %r => expected %r, got %r'%b)
    ok(not bad,'%d tests of the starter shelf fail'%len(bad))
    print('PASS update78 shelf %d checks'%n)
