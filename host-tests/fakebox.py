"""Stands in for the sealed page of the phone: node runs the script blocks of a page in an engine of their own, with just enough of a
document that a script can add another script. host-tests/update78_box_test.py checks the same pages in a real browser."""
import json
import os
import re
import subprocess
import tempfile

_JS = r'''const vm=require("vm"),fs=require("fs"),out=[];
for(const [scripts,inputs] of JSON.parse(fs.readFileSync(process.argv[2],"utf8"))){
  const c=vm.createContext({});vm.runInContext("var window=globalThis",c);
  const run=t=>{try{vm.runInContext(t,c,{filename:"page",timeout:9000})}catch(e){const m=/page:(\d+)/.exec(String(e&&e.stack||""));if(c.onerror)c.onerror("Uncaught "+e,"",m?+m[1]:0)}};
  c.document={createElement:()=>({}),body:{appendChild:s=>run(s.text)}};
  scripts.forEach(run);
  out.push(inputs.map(i=>{c.__i=i;try{const r=JSON.parse(vm.runInContext("window.__genesisRun(__i)",c,{timeout:9000}));return [i,r.ok?"ok":"error",r.out]}catch(e){return [i,"error","The run was stopped"]}}));
}
fs.writeSync(1,JSON.stringify(out));'''


def boxes(jobs, seconds=100):
    """Many pages in one go: [[page, [inputs]], …] -> [[[input, 'ok' or 'error', output], …], …]"""
    with tempfile.TemporaryDirectory() as d:
        js, data = os.path.join(d, 'box.js'), os.path.join(d, 'jobs.json')
        with open(js, 'w', encoding='utf-8') as f:
            f.write(_JS)
        with open(data, 'w', encoding='utf-8') as f:
            json.dump([[re.findall(r'<script>(.*?)</script>', page, flags=re.S), list(inputs)] for page, inputs in jobs], f)
        r = subprocess.run(['node', js, data], capture_output=True, text=True, timeout=seconds, encoding='utf-8')
    assert r.returncode == 0, r.stderr[-800:]
    return json.loads(r.stdout)


def box(page, inputs, seconds=60):
    return boxes([[page, inputs]], seconds)[0]
