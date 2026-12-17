import sys,pathlib,json,tempfile,random
from unittest.mock import patch
from fractions import Fraction
p=pathlib.Path(__file__).resolve().parents[1];sys.path.insert(0,str(p/'app/src/main/python'))
import native_bridge as b,native_tools as t
n=0
def ok(x,msg):
 global n
 assert x,msg;n+=1;print('PASS',msg,flush=True)
def call(op,**kw):return json.loads(b.dispatch(op,json.dumps(kw)))
with tempfile.TemporaryDirectory() as d:
 b.configure(d);pw='Native-Owner-123456'
 for cmd in ('tool_status','tool_search','tool_run','tool_test'):ok('error' in call(cmd,id='linear',text='math'),'locked '+cmd)
 ok(call('create',password=pw,confirm=pw)['unlocked'],'owner setup')
 r=call('tool_status');ok(len(r['tools'])==3,'three explicit tool adapters');ok(all(x['detected'] and not x['tested'] for x in r['tools']),'detected not tested')
 ok('SymPy' in call('tool_search',text='SymPy')['answer'],'catalog exact name');ok('Catalog only' in call('tool_search',text='ControlNet')['answer'],'catalog not an available tool');ok('error' in call('tool_search',text='x'*301),'query bound')
 ok('error' in call('tool_test',id='os'),'arbitrary module rejected');ok('error' in call('tool_run',id=['linear'],text='1'),'invalid id type');
 for tool in t.TOOLS:ok(call('tool_test',id=tool)['tested'],'actual '+tool+' sample')
 ok(all(x['tested'] for x in call('tool_status')['tools']),'sample test status tracked')
 r=call('tool_run',id='linear',text='1,1,1,1,-1,0');ok(r['x']==r['y']=='1/2' and 'sympy 1.14.0' in r['origin'],'exact fractional output');ok(call('tool_run',id='linear',text='1,1,1,2,2,2')['answer']=='Infinitely many solutions.','dependent equations');ok(call('tool_run',id='linear',text='1,1,1,2,2,3')['answer']=='No solution.','inconsistent equations');ok('error' in call('tool_run',id='linear',text='1,2,3,4,5,__import__("os")'),'code-like input rejected');ok('error' in call('tool_run',id='linear',text='1000000,1,2,3,4,5'),'integer bound')
 rng=random.Random(310);count=0
 for _ in range(120):
  a,b1,c,d1,e,f=[rng.randrange(-30,31) for _ in range(6)];det=a*e-b1*d1
  if not det:continue
  res=call('tool_run',id='linear',text=','.join(map(str,(a,b1,c,d1,e,f))));assert Fraction(res['x'])==Fraction(c*e-b1*f,det);assert Fraction(res['y'])==Fraction(a*f-c*d1,det);count+=1
 ok(count>=100,f'{count} generated exact system comparisons')
 r=call('tool_run',id='route',text='A-B:2, B-C:3, A-C:9 | A > C');ok(r['cost']==5 and r['path']==['A','B','C'],'weighted route')
 ok(call('tool_run',id='route',text='A-B:2, C-D:3 | A > D')['kind']=='disconnected','disconnected graph');ok(call('tool_run',id='route',text='A-B:2 | A > A')['cost']==0,'same endpoint')
 for text in ('A-B:-1 | A > B','A-A:1 | A > A','A-B:1, B-A:2 | A > B','A-B:0 | A > B','A-B:3 | A > Z',','.join(f'A-B{i}:1' for i in range(41))+' | A > B0'):
  ok('error' in call('tool_run',id='route',text=text),'reject invalid graph '+text[:22])
 ok(call('tool_run',id='version',text='1.2.3 | >=1,<2')['matches'],'positive version match');ok(not call('tool_run',id='version',text='2.0 | >=1,<2')['matches'],'negative version match');ok('error' in call('tool_run',id='version',text='broken | >=1'),'invalid version');ok('error' in call('tool_run',id='version',text='1.0 | ===1'),'nonstandard operator rejected');ok('error' in call('tool_run',id='version',text='x'*1601),'input length bound')
 orig=t.md.version
 with patch.object(t.md,'version',side_effect=lambda name:'0.0' if name=='networkx' else orig(name)):
  ok(not next(x for x in call('tool_status')['tools'] if x['id']=='route')['detected'],'version mismatch visible');ok('error' in call('tool_run',id='route',text=t.TOOLS['route']['example']),'version mismatch denies execution')
 with patch.dict(t._RUN,{'route':lambda text: (_ for _ in ()).throw(RuntimeError('test'))}):
  ok('error' in call('tool_test',id='route'),'failed smoke test reported')
 ok(not next(x for x in call('tool_status')['tools'] if x['id']=='route')['tested'],'failed test clears readiness');ok(call('tool_run',id='route',text=t.TOOLS['route']['example'])['tested'],'automatic retest before use')
 ok(call('ask',text='Shortest route: A-B:2 | A > B')['cost']==2,'chat routes to real adapter')
 ok(call('ask',text='Versionsprüfung: 1.0 | >=1')['matches'],'German version shortcut')
 ok(call('ask',text='Exact equations: 2,1,5,1,-1,1')['x']=='2','exact equation shortcut')
 ok(call('ask',text='Write a poem about a route')['needs_model'],'ordinary chat unchanged')
 call('lock');ok('error' in call('tool_run',id='linear',text=t.TOOLS['linear']['example']),'lock denies execution')
print(n,'new checks passed')
