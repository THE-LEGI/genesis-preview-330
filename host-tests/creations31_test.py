"""Update 31: games, video storyboards and own tools from model drafts. Offline fixtures only."""
import base64,json,pathlib,re,shutil,subprocess,sys,tempfile
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/'app/src/main/python'))
import native_creations as cr
n=0
def ok(value,label):
 global n
 assert value,label
 n+=1;print('PASS '+label,flush=True)
def fails(fn,label):
 try:fn()
 except ValueError:ok(True,label);return
 ok(False,label)

# JSON from messy model output
ok(cr.extract_json('Sure! ```json\n{"a": 1, "b": [1,2,],}\n```')=={'a':1,'b':[1,2]},'fenced json with trailing commas')
ok(cr.extract_json('<think>{"x":0}</think> Here: {"t": "a } b", "n": {"m": 2}} trailing')=={'t':'a } b','n':{'m':2}},'thinking skipped, braces in strings')
ok(cr.extract_json('{"a":"x" // note\n}')=={'a':'x'},'line comment removed')
for bad in ('', 'no json here', '{"a":', '[1,2]'):fails(lambda b=bad:cr.extract_json(b),'rejected: '+repr(bad[:12]))
ok(cr.strip_thinking('<think>plan</think>\n```markdown\n# Title\nText\n```')=='# Title\nText','thinking and fence stripped from documents')

# Games
plan={'game':'dodge','title':'Sternenfänger','subtitle':'Fang die Sterne','theme':'space','player':'🚀','good':'⭐','bad':'☄️','speed':9,'goal':'Sammle Sterne'}
spec=cr.game_spec(plan)
ok(spec['speed']==3 and spec['player']=='🚀' and spec['theme']=='space','plan values kept and clamped')
ok(cr.game_spec({'game':'unknown','player':'abc','theme':'x'},'ein snake spiel')['game']=='snake','game chosen from request when the plan is unclear')
ok(cr.game_spec({'player':'abc'})['player']=='🙂','text instead of emoji replaced')
fails(lambda:cr.game_spec({'game':'quiz','questions':[{'q':'a','options':['x','y'],'answer':5}]}),'quiz without valid questions refused')
quiz=cr.game_spec({'game':'quiz','questions':[{'q':'2+2?','options':['3','4','5','6'],'answer':1}]*4})
ok(len(quiz['questions'])==4,'valid quiz questions kept')
ok(len(cr.game_spec({'game':'memory','pairs':['🐶','🐶','🐱']})['pairs'])==8,'memory always has eight distinct pairs')
evil=cr.game_spec({'game':'dodge','title':'</script><script>fetch("https://x")</script>'})
html=cr.game_html(evil)
ok('</script><script>fetch' not in html and "connect-src 'none'" in html,'title cannot break out of the script; network blocked by policy')
ok(not re.search(r'(?:src|href)\s*=\s*["\']?https?:',html),'no external resources in the game')
node=shutil.which('node')
for kind in cr.GAMES:
 g=cr.game_spec({'game':kind,'questions':[{'q':'Q','options':['a','b','c','d'],'answer':0}]*3})
 page=cr.game_html(g);ok(page.startswith('<!DOCTYPE html>') and g['title'] in page,'game page built: '+kind)
 if node:
  script=re.search(r'<script>(.*)</script>',page,re.S).group(1)
  with tempfile.TemporaryDirectory() as d:
   f=pathlib.Path(d)/'g.js';f.write_text('new Function('+json.dumps(script)+');',encoding='utf-8')
   r=subprocess.run([node,str(f)],capture_output=True,text=True,timeout=30)
   ok(r.returncode==0,'game script parses: '+kind+' '+r.stderr[:200])

# Video
plan=cr.video_plan({'title':'Wie Bienen leben','scenes':[{'title':'Der Stock','text':'Tausende Bienen','narration':'Ein Bienenstock …','seconds':40,'color':'gold','icon':'🐝'},
  {'title':'','text':'','narration':''},{'title':'Ende','seconds':'x','color':'magenta'}]})
ok(len(plan['scenes'])==2 and plan['scenes'][0]['seconds']==15 and plan['scenes'][1]['seconds']==5,'scenes cleaned and durations clamped')
ok(plan['scenes'][1]['color']==cr.COLORS['night'] and plan['seconds']==20,'unknown colour falls back; total length')
fails(lambda:cr.video_plan({'scenes':[]}),'empty storyboard refused')

# Own tools
good={'name':'Wörter zählen','description':'Zählt Wörter','code':'function run(input){ return String(input.trim().split(/\\s+/).filter(Boolean).length); }',
 'tests':[{'input':'a b c','expect':'3'},{'input':'','expect':'0'},{'input':' x ','expect':'1'}]}
t=cr.tool_spec(good);ok(t['name']=='Wörter zählen' and len(t['tests'])==3,'tool accepted')
ok('Content-Security-Policy' in cr.tool_html(t) and 'function run' in cr.tool_html(t),'tool sandbox page')
ok(cr.tool_spec(dict(good,code='function run(input){ return input.map ? "" : "Fetch the important window of a document"; }'))['name'],'forbidden words inside strings are data')
for code,label in [('function run(i){ return fetch("x"); }','network'),('function run(i){ return eval(i); }','eval'),('function run(i){ return window.name; }','window'),
  ('function run(i){ return i["constructor"]; }','constructor by string'),('function run(i){ return [].map.constructor("x"); }','constructor'),
  ('function run(i){ return `${i}` + Function("a")(); }','Function'),('function run(i){ return localStorage.x; }','storage'),('function go(i){return i;}','no run'),
  ('function run(i){ return "\\u0065val"; }','escape sequences'),('function run(i){ return i["con\\u0073tructor"]; }','a hidden name'),('function run(i){ return i[`\\x63onstructor`]; }','a hidden name in a template'),
  ('function run(i){ const k="\\u{63}onstructor"; return i[k]; }','a hidden name with braces'),('function run(i){ let fetch=1; return window.fetch; }','her own name does not open the network'),('function run(i){ {let eval1=1} return `a${eval(i)}`; }','eval inside a template')]:
 fails(lambda c=code:cr.tool_spec(dict(good,code=c)),'tool refused: '+label)
for code,label in [('function run(i){ return i.replace(/\\u00e4/g,"\\u00c4")+"\\u{1F600}"; }','umlauts and an emoji written as escapes'),('function run(i){ return "a\\\\u0065"+i; }','a backslash followed by text'),
  ('function run(i){ let window=[],top=0; for(const x of i.split(" ")){window.push(x);top++} return window.join(",")+top; }','a variable called window'),('function run(i){ return i.replace(/[\\x41-\\x5A]/g,""); }','escapes in a pattern')]:
 ok(cr.tool_spec(dict(good,code=code))['name'],'tool accepted: '+label)
fails(lambda:cr.tool_spec(dict(good,tests=[{'input':'a','expect':'1'}])),'tool needs two tests')
if node:
 with tempfile.TemporaryDirectory() as d:
  f=pathlib.Path(d)/'t.js';f.write_text(good['code']+'\nconst T='+json.dumps(good['tests'])+';for(const t of T){if(run(t.input)!==t.expect)process.exit(3);}',encoding='utf-8')
  ok(subprocess.run([node,str(f)],timeout=30).returncode==0,'tool tests pass when run')

# Prompts
for kind in ('docx','xlsx','pptx','pdf','game','video','tool'):
 p=cr.creation_prompt(kind,'Ein Plan für ein Gartenfest','de');ok('Gartenfest' in p['prompt'] and p['tokens']>=900,'prompt for '+kind)
fails(lambda:cr.creation_prompt('docx','','de'),'empty request refused')
fails(lambda:cr.creation_prompt('exe','x','de'),'unknown kind refused')

# Through the bridge (unlocked, encrypted store)
import native_bridge as b
def call(cmd,**data):return json.loads(b.dispatch(cmd,json.dumps(data)))
with tempfile.TemporaryDirectory() as d:
 b.configure(pathlib.Path(d));pw='Owner-creations-test-3100'
 ok(call('create',password=pw,confirm=pw)['unlocked'],'owner setup')
 r=call('creation_prompt',kind='game',request='Ein Weltraumspiel',language='de');ok('Weltraumspiel' in r['prompt'],'bridge prompt')
 r=call('creation_build',kind='game',draft=json.dumps(plan|{'game':'flyer','title':'Flug'}),request='x')
 ok(r['mime']=='text/html' and 'Flug' in base64.b64decode(r['data']).decode('utf-8'),'bridge builds game')
 r=call('creation_build',kind='docx',draft='# Bericht\n\nText **fett**.',title='')
 ok(r['ext']=='.docx' and base64.b64decode(r['data'])[:2]==b'PK','bridge builds Word file')
 r=call('creation_build',kind='video',draft='{"scenes":[{"title":"A","seconds":3}]}')
 ok(r['plan']['scenes'][0]['title']=='A','bridge builds storyboard')
 r=call('creation_build',kind='tool',draft=json.dumps(good));ok(r['tool']['name']=='Wörter zählen' and 'html' in r,'bridge checks tool')
 r=call('creation_build',kind='tool',draft='not json');ok('error' in r and 'could not be turned' in r['error'],'unusable draft explained')
 call('lock');r=call('creation_prompt',kind='game',request='x');ok('error' in r,'locked app refuses creations')
print(f'{n} creation checks passed')
