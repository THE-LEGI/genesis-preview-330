"""Update 77: her programming workshop. She writes code, runs it in the sealed box, reads what failed and fixes it herself."""
import os,sys,re,json,subprocess,tempfile
ROOT=os.path.join(os.path.dirname(__file__),'..');sys.path.insert(0,os.path.join(ROOT,'app','src','main','python'))
def src(*p):return open(os.path.join(ROOT,*p),encoding='utf-8').read()
n=0
def ok(c,name):
    global n
    assert c,name
    n+=1
import native_workshop as W
SRC=src('app','src','main','python','native_workshop.py')
for word in ('urllib','http.client','socket','subprocess','exec(','eval(','os.system','open('):ok(word not in SRC.split('"""',2)[2],'the workshop module does not use: '+word)
ok(W.ROUNDS==4,'four rounds')
# The owner's examples
ex=W.examples('hello => HELLO\n- (empty) => \n2) abc -> ABC\nno arrow here\nx y ⇒ X Y\n(leer) => was empty')
ok(ex==[{'input':'hello','expect':'HELLO'},{'input':'abc','expect':'ABC'},{'input':'x y','expect':'X Y'},{'input':'','expect':'was empty'}],'input => output, one per line: '+json.dumps(ex))
ok(W.examples(None)==[] and W.examples('')==[],'no examples')
p=W.program_prompt('turn text into capitals',ex,'de')
ok('```js' in p and 'TESTS:' in p and 'hello => HELLO' in p and 'do not change them' in p and 'German' in p and 'Task: turn text into capitals' in p,'the prompt shows the form and the fixed examples')
try:W.program_prompt('  ',[],'en');ok(False,'empty request')
except ValueError:ok(True,'an empty request is refused')
# Reading her answer
GOOD='NAME: Shouter\nABOUT: Turns text into capitals.\n```js\nfunction run(input){ if(input==="")return "was empty"; return input.toUpperCase(); }\n```\nTESTS:\nab => AB\n(empty) => \nx y => X Y\n- q => Q\n'
spec=W.program_parse(GOOD,ex)
ok(spec['name']=='Shouter' and spec['description']=='Turns text into capitals.' and 'toUpperCase' in spec['code'],'name, description, code')
ok(spec['fixed']==4 and [t['input'] for t in spec['tests']][:4]==['hello','abc','x y',''] and {'input':'ab','expect':'AB'} in spec['tests'] and {'input':'q','expect':'Q'} in spec['tests'],'the owner\'s examples come first and stay; hers follow: '+json.dumps(spec['tests']))
ok(len([t for t in spec['tests'] if t['input']=='x y'])==1,'a test of hers with the same input as an example of the owner is dropped')
old=W.program_parse('{"name":"Old","description":"d","code":"function run(input){return input;}","tests":[{"input":"a","expect":"a"},{"input":"b","expect":"b"}]}')
ok(old['name']=='Old' and len(old['tests'])==2 and old['fixed']==0,'the older JSON form still works')
for bad,why in (('','empty'),('just words, no code','no code block'),('```js\nconst x=1;\n```\nTESTS:\na => a\nb => b','must define function run'),
                ('```js\nfunction run(input){ return fetch(input); }\n```\nTESTS:\na => a\nb => b','not allowed'),('```js\nfunction run(input){ return input; }\n```\nTESTS:\na => a','two tests'),
                ('```js\nfunction run(input){ return document.title; }\n```\nTESTS:\na => a\nb => b','not allowed')):
    try:W.program_parse(bad);ok(False,'must fail: '+why)
    except ValueError as e:ok(why in str(e),'refused with a reason: '+str(e))
# The page for the box, run for real with node
def run_box(spec):
    html=W.program_html(spec);scripts=re.findall(r'<script>(.*?)</script>',html,flags=re.S);ok(len(scripts)==2 and "default-src 'none'" in html,'two scripts and a strict content policy')
    js='var window=globalThis;try{(0,eval)(%s);}catch(e){}\ntry{(0,eval)(%s);}catch(e){if(window.onerror)window.onerror(e.message,"",0);}\nconsole.log(JSON.stringify(%s.map(function(i){var r=JSON.parse(window.__genesisRun(i));return [i,r.ok?"ok":"error",r.out];})));'%(json.dumps(scripts[0].replace('"use strict";','')),json.dumps(scripts[1]),json.dumps([t['input'] for t in spec['tests']]))
    out=subprocess.run(['node','-e',js],capture_output=True,text=True,timeout=30);return json.loads(out.stdout.strip().split('\n')[-1])
res=run_box(spec);verdict=W.judge(spec,res)
ok(verdict['passed']==verdict['total']==len(spec['tests']) and verdict['failures']==[],'a right program passes all its tests in a real run: '+str(verdict['passed']))
wrong=W.program_parse(GOOD.replace('toUpperCase','toLowerCase'),ex);verdict=W.judge(wrong,run_box(wrong))
ok(verdict['passed']<verdict['total'] and verdict['failures'][0]=={'input':'hello','expect':'HELLO','got':'hello','ok':False,'fixed':True},'a wrong program fails, and the failure names input, expected and returned: '+json.dumps(verdict['failures'][0]))
broken=W.program_parse('```js\nfunction run(input){ return input.toUpperCase(; }\n```\nTESTS:\na => A\nb => B');verdict=W.judge(broken,run_box(broken))
ok(verdict['passed']==0 and verdict['failures'][0]['got'].startswith('The code did not load'),'a syntax error is caught and reported: '+verdict['failures'][0]['got'][:60])
thrower=W.program_parse('```js\nfunction run(input){ return input.nothing.here; }\n```\nTESTS:\na => A\nb => B');verdict=W.judge(thrower,run_box(thrower))
ok(verdict['failures'][0]['got'].startswith('Error: '),'a crash while running is reported with its message')
ok(W.judge(spec,[])['passed']==0 and W.judge(spec,None)['failures'][0]['got'].startswith('no result'),'no result counts as failed')
ok('</script>' not in W.program_html({'code':'function run(i){return "</script>";}','tests':[]}).split('<script>\n')[1].split('\n</script>')[0],'her code cannot close the script tag')
# Repair and change
r=W.program_repair_prompt('turn text into capitals',wrong,W.judge(wrong,run_box(wrong))['failures'],'',ex,'en')
ok('your program returned: hello' in r and 'expected: HELLO' in r and 'toLowerCase' in r and 'it must not be changed' in r and 'do not bend the program to a wrong test' in r and '```js' in r,'the repair prompt carries what really happened and her code')
r=W.program_repair_prompt('x thing to do',None,[],'I found no code block.',[],'en');ok('could not be used: I found no code block.' in r,'a draft that could not be read is said so')
c=W.program_change_prompt(spec,'also remove spaces','en');ok('toUpperCase' in c and 'hello => HELLO' in c and 'Change: also remove spaces' in c,'the change prompt carries code, tests and the wish')
# Apps
APP='TITLE: Counter\n```html\n<!DOCTYPE html>\n<html><head><title>Old</title><meta http-equiv="Content-Security-Policy" content="default-src *"><link rel="stylesheet" href="https://x.example/a.css"><script src="https://x.example/lib.js"></script>\n<style>body{background:#111;color:#eee}</style></head>\n<body><button id="b">0</button><iframe src="https://x.example"></iframe>\n<script>var n=0;document.getElementById("b").onclick=function(){n++;this.textContent=n;};</script></body></html>\n```'
app=W.app_parse(APP,'a counter')
ok(app['title']=='Counter' and 'x.example' not in app['html'] and 'default-src *' not in app['html'] and "default-src 'none'" in app['html'] and '__genesisErr' in app['html'] and 'getElementById("b")' in app['html'],'the page keeps her code, loses everything that loads from outside, and gets the policy and the error catcher')
ok(app['html'].count('\n')==APP.split('```html\n')[1].split('\n```')[0].count('\n'),'no line is added, so error line numbers fit her page')
ok(W.app_source(app['html']).startswith('<!DOCTYPE html>\n<html><head><title>Old</title>') and '__genesisErr' not in W.app_source(app['html']),'her page as she wrote it')
bare=W.app_parse('```html\n<div id="a"></div><script>document.getElementById("a").textContent="hi";</script>\n```','My little page')
ok(bare['html'].startswith('<!DOCTYPE html><html><head><meta charset') and bare['title']=='My little page','a bare fragment is wrapped; the title falls back to the request')
for bad,why in (('no page at all','no page'),('```html\n<p>only text</p>\n```','no <script>'),('```html\n<html><body><script>var a=1;\n```','not closed'),('```html\n<html><body><script>'+'a'*17000+'</script></body></html>\n```','too long')):
    try:W.app_parse(bad);ok(False,'must fail: '+why)
    except ValueError as e:ok(why in str(e),'refused with a reason: '+str(e)[:70])
r=W.app_repair_prompt('a counter',app['html'],['x is not defined (line 4)'],'','de');ok('- x is not defined (line 4)' in r and 'getElementById("b")' in r and '__genesisErr' not in r and 'German' in r,'the app repair prompt')
ok('Change: bigger button' in W.app_change_prompt(app['html'],'bigger button','en') and 'under 250 lines' in W.app_prompt('a counter','en'),'app prompts')
# The bridge
import native_bridge as b
def call(cmd,**d):return json.loads(b.dispatch(cmd,json.dumps(d)))
with tempfile.TemporaryDirectory() as d:
    pw='Local-test-owner-4821';b.configure(d);b.set_language('en');call('create',password=pw,confirm=pw)
    s=call('workshop',op='start',kind='program',request='turn text into capitals',examples='hello => HELLO');ok(s['rounds']==4 and s['examples']==1 and 'hello => HELLO' in s['prompt'],'start')
    built=call('workshop',op='build',kind='program',draft=GOOD,examples='hello => HELLO');ok(built['ok'] and built['spec']['fixed']==1 and '__genesisRun' in built['html'] and built['title']=='Shouter','build')
    ok(call('workshop',op='build',kind='program',draft='nothing useful')=={'ok':False,'problem':'I found no code block. The code must stand between ```js and ```.'},'a bad draft is a problem she can fix, not a crash')
    j=call('workshop',op='judge',kind='program',spec=built['spec'],results=[[t['input'],'ok',t['expect']] for t in built['spec']['tests']]);ok(j['passed']==j['total'],'judge')
    rp=call('workshop',op='repair',kind='program',request='turn text into capitals',spec=built['spec'],failures=[{'input':'a','expect':'A','got':'a'}],examples='hello => HELLO');ok('your program returned: a' in rp['prompt'],'repair')
    ok('Change: more' in call('workshop',op='change',kind='program',spec=built['spec'],wish='more')['prompt'],'change')
    a=call('workshop',op='build',kind='app',draft=APP,request='a counter');ok(a['ok'] and a['title']=='Counter','app build')
    ok('- boom' in call('workshop',op='repair',kind='app',request='a counter',html=a['html'],errors=['boom'])['prompt'] and call('workshop',op='source',kind='app',html=a['html'])['text'].startswith('<!DOCTYPE html>'),'app repair and source')
    ok('error' in call('workshop',op='start',kind='python',request='x') and 'error' in call('workshop',op='run',kind='program') and 'error' in call('workshop',op='judge',kind='program',spec={'code':5,'tests':[]}),'only the two kinds and the known steps')
# The app
J=('app','src','main','java','org','genesis','preview')
MAIN=src(*J,'MainActivity.java');BOX=src(*J,'Sandbox.java');SHOP=src(*J,'Workshop.java');QUIET=src(*J,'QuietBox.java');HANDS=src(*J,'QuietHands.java');STUDIO=src(*J,'CreateStudio.java');INTENT=src(*J,'CreationIntent.java');BR=src('app','src','main','python','native_bridge.py');CI=src('.github','workflows','android-build.yml')
# Update 78: the page of the workshop only does the steps; which one comes next, and when something is good enough, decides native_maker (see update78_maker_test)
ok('private void createTool(){make("program");}' in MAIN and 'private void createApp(){make("app");}' in MAIN and 'workshop().make(kind,typed,asked);' in MAIN,'programs and apps are built in the workshop')
a=SHOP.index('private JSONObject settled(JSONObject done, Bench b)');settled=SHOP[a:SHOP.index('\n    }',a)];a=SHOP.index('private JSONObject go(JSONObject next, Bench b)');go=SHOP[a:SHOP.index('\n    }',a)]
ok(len(re.findall(r'(?<!\.)\bsave\((?!JSONObject)',SHOP))==2 and 'try { one = save(r, this); }' in SHOP.split('"Save anyway"')[1][:400] and 'if (end.equals("works")) {\n            try { b.made = save(done, b); }' in settled and '} else if (end.equals("fails"))' in settled,'a program is saved only when every test passes; the only other way to save is the key "Save anyway" for an app')
ok('my.run(next.optString("html"), in) : my.runLang(pack, next.optString("code"), in)' in go and 'my.open(next.optString("html"))' in go and '@Override public JSONArray run(String html, List<String> inputs) throws Failed { room(); return box.run(html, inputs); }' in HANDS,'her code runs only in the sealed box')
ok('back.put("outputs",' in go and 'back.put("errors",' in go and 'next = h.head("make", back);' in go,'what really came out goes back to her')
ok('JSONArray open(String html) throws Hands.Failed {' in QUIET and 'window.__genesisErr||[]' in QUIET and 'if (faults.length() == 0) hung = !press(page, faults);' in QUIET,'apps are opened in a sealed page, their buttons are pressed, and their errors read')
seal=BOX[BOX.index('static WebView sealed('):BOX.index('/** Plays a game')]
ok('s.setBlockNetworkLoads(true)' in seal and 's.setAllowFileAccess(false)' in seal and 'addJavascriptInterface' not in BOX and 'addJavascriptInterface' not in QUIET,'the box has no network, no files and no bridge into the app')
ok('w.loadDataWithBaseURL(null, QuietBox.guarded(html),' in BOX and 'runTool' not in BOX and 'checkApp' not in BOX,'an app the owner looks at has the same guard as in the test, and there is only one box for tests')
i=BR.index("if command=='workshop':");part=BR[i:BR.index("if command=='creation_build':")]
for bad in ('exec(','eval(','subprocess','os.system','compile('):ok(bad not in part,'the core never runs her code: '+bad)
ok("if kind not in ('program','app'):raise ValueError('Unknown creation.')" in part,'only the two kinds')
ok('h.createTool());' in STUDIO and 'h.createApp());' in STUDIO and 'h.improve(it)' in STUDIO and 'h.showCode(it)' in STUDIO,'tiles and actions on the Create tab')
ok('public void improve(MediaVault.Item item){workshop().change(item);}' in MAIN and 'save the new version beside the old one' in SHOP and 'delete' not in SHOP,'a change keeps the old version')
ok('Whether every button does the right thing I cannot see' in SHOP,'she says honestly what an app check does not cover')
ok('APP = "app"' in INTENT and 'case CreationIntent.APP:createApp();break;' in MAIN,'"make an app …" in the chat starts it')
ok('if (!RUNS.contains(" " + lang + " ") || PLATFORM.matcher(t).find()) return null;' in INTENT and '"python(?:' in INTENT and '"java(?!' in INTENT and 'android|ios' in INTENT,'a request that names a language she cannot run, or another system, stays a chat message')
ok('scripts/host-tests.sh' in CI,'runs on GitHub')
print('PASS update77',n,'checks')
