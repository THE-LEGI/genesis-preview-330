# Update 78: the workshop reads small-model answers tolerantly, holds her to an answer form (grammar) and settles disputed tests.
import os,sys,re,json,subprocess
ROOT=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0,os.path.join(ROOT,'app','src','main','python'))
def src(*p):return open(os.path.join(ROOT,*p),encoding='utf-8').read()
n=0
def ok(c,name):
    global n
    if not c:raise SystemExit('FAIL '+name)
    n+=1
import native_workshop as W
def box(spec,inputs):
    html=W.program_html(spec);sc=re.findall(r'<script>(.*?)</script>',html,flags=re.S)
    js='var window=globalThis;try{(0,eval)(%s);}catch(e){}\ntry{(0,eval)(%s);}catch(e){if(window.onerror)window.onerror(e.message,"",0);}\nconsole.log(JSON.stringify(%s.map(function(i){var r=JSON.parse(window.__genesisRun(i));return [i,r.ok?"ok":"error",r.out];})));'%(json.dumps(sc[0].replace('"use strict";','')),json.dumps(sc[1]),json.dumps(inputs))
    return json.loads(subprocess.run(['node','-e',js],capture_output=True,text=True,timeout=30).stdout.strip().split('\n')[-1])
# Answers as a real small model wrote them (Qwen2.5-Coder 1.5B, measured on a computer)
real='NAME: countWords\nABOUT: counts\n```js\nfunction countWords(input) {\n  const words = input.split(" ");\n  return words.length;\n}\n```\nTESTS:\n"Hello world" => 2\n"Hello  world" => 2\n'+'"Hello world  " => 2\n'*60
s=W.program_parse(real)
ok(len(s['tests'])==3 and s['tests'][0]=={'input':'Hello world','expect':'2'},'quotes around a test are removed and repeated lines count once')
ok(box(s,['a b c'])[0][1:]==['ok','3'],'a function with another name still runs as run')
many='NAME: x\nABOUT: y\n```js\nfunction run(i){return i}\n```\nTESTS:\n'+''.join('t%d => t%d\n'%(k,k) for k in range(40))
ok(len(W.program_parse(many)['tests'])==W.OWN_TESTS,'of her own tests only the first five count')
arrow='NAME: s\nABOUT: y\n```js\nconst run = (input) => input.split("\\n").sort().join("\\n");\n```\nTESTS:\nb\\na => a\\nb\nc\\nb\\na => a\\nb\\nc\nEND\nz => never read'
s=W.program_parse(arrow)
ok(s['tests']==[{'input':'b\na','expect':'a\nb'},{'input':'c\nb\na','expect':'a\nb\nc'}],'\\n in a test is a line break, and END ends the tests')
r=box(s,[t['input'] for t in s['tests']]);ok(W.judge(s,r)['passed']==2,'a program written as const run = … runs, with real line breaks')
ok(W.examples('"a b" => A B\nx\\ny => 2')==[{'input':'a b','expect':'A B'},{'input':'x\ny','expect':'2'}],"the owner's examples are read the same way")
ok('b\\na => a\\nb' in W._tests_text(s['tests']),'line breaks are shown to her as \\n again')
keep=W.program_parse('NAME: x\nABOUT: y\nTESTS:\na => a\nb => b\nEND',[],{'code':'function run(i){return i}'})
ok(keep['code']=='function run(i){return i}','a repair answer that only corrects tests keeps her code')
try:W.program_parse('NAME: x\nTESTS:\na => a\nb => b');ok(False,'no code')
except ValueError:ok(True,'without earlier code a missing code block is still a problem')
# The answer form
g=W.GRAMMAR_PROGRAM
ok('root ::= "NAME: " line' in g and 'function run(input) {' in g and 'test test test "END"' in g,'the grammar fixes name, about, function run and three tests')
ok('{1,160}' in g and '{1,200}' in g and '{0,200}' in g and '{1,240}' in W.GRAMMAR_VERDICT,'every line in the grammar has a length limit (a small model wrote one line without end)')
ok(len(g.encode())<4096 and len(W.GRAMMAR_VERDICT.encode())<4096,'the grammars fit the engine limit')
# The referee step
spec={'code':'function run(t){return String(t.split(/\\s+/).length)}','tests':[{'input':'a b','expect':'2'},{'input':'Single word','expect':'1'}],'fixed':0}
res=box(spec,['a b','Single word']);first=W.judge(spec,res)
ok(first['passed']==1 and W.disputed(spec,res)==[1],'a clean run that disagrees with her own test is a dispute')
p=W.verdict_prompt('count the words',first['rows'][1],True)
ok('A: 2' in p and 'B: 1' in p and 'Answer: A or B' in p,'the referee question shows both outputs; swap puts the program first')
ok(W.verdict_parse('Reason: two words\nAnswer: A',True)=='test' and W.verdict_parse('Reason: x\nAnswer: A',False)=='program' and W.verdict_parse('Reason: x\nAnswer: B',False)=='test','the letter is read with the swap')
ok(W.verdict_parse('I am not sure')=='program' and W.verdict_parse(None)=='program','an unclear answer counts against the program')
import copy
a=copy.deepcopy(spec);v=W.settle(a,res,{1:'test'})
ok(v['passed']==2 and v['corrected']==1 and a['tests'][1]=={'input':'Single word','expect':'2','corrected':True},'a test she judged wrong takes the program output and is marked')
a=copy.deepcopy(spec);v=W.settle(a,res,{1:'program'});ok(v['passed']==1 and v['corrected']==0 and len(v['failures'])==1,'when she judges the program wrong it goes to repair')
a=copy.deepcopy(spec);a['fixed']=2;v=W.settle(a,res,{1:'test'});ok(v['passed']==1 and W.disputed(a,res)==[],"the owner's examples are never corrected")
allbad={'code':spec['code'],'tests':[{'input':'a b','expect':'7'},{'input':'c','expect':'9'}],'fixed':0};r2=box(allbad,['a b','c'])
v=W.settle(allbad,r2,{0:'test',1:'test'});ok(v['passed']==0 and v['corrected']==0,'when no test passes as written nothing is corrected: nothing would be proven')
crash={'code':'function run(t){return t.nope.x}','tests':[{'input':'a','expect':'1'},{'input':'b','expect':'2'}],'fixed':0}
ok(W.disputed(crash,box(crash,['a','b']))==[],'an error in the program is never a dispute')
q=W.program_prompt('count the words',[],'en');ok('first input' not in q and '4 => yes' in q and 'never true or false' in q,'a worked example instead of placeholders that small models copy')
f=[dict(input='a',expect='1',got='2')];q=W.program_repair_prompt('count',{'code':'function run(i){return i}'},f,'',W.examples('x => 9'),'en',True)
ok('return i}' not in q and 'different way' in q and 'x => 9' in q and 'returned: 2' in q,'after the same program twice she starts fresh, without her old code')
ok('return i}' in W.program_repair_prompt('count',{'code':'function run(i){return i}'},f),'a normal repair still shows her code')
# The bridge
import native_bridge as b,tempfile
def call(cmd,**d):return json.loads(b.dispatch(cmd,json.dumps(d)))
_d=tempfile.mkdtemp();pw='Local-test-owner-4821';b.configure(_d);b.set_language('en');call('create',password=pw,confirm=pw)
st=call('workshop',op='start',kind='program',request='count the words',language='en')
ok(st.get('grammar')==W.GRAMMAR_PROGRAM and st.get('tokens')==800,'a program is asked for with the grammar')
ok(call('workshop',op='start',kind='app',request='a clock',language='en').get('grammar')=='','an app stays free text')
d=call('workshop',op='disputes',kind='program',spec=spec,results=res,request='count the words',round=1)
ok(len(d['asks'])==1 and d['asks'][0]['index']==1 and d['asks'][0]['grammar']==W.GRAMMAR_VERDICT and d['asks'][0]['tokens']==120,'the bridge hands out the referee question')
v=call('workshop',op='settle',kind='program',spec=spec,results=res,verdicts=[{'index':1,'swap':d['asks'][0]['swap'],'answer':'Reason: two words\nAnswer: '+('A' if d['asks'][0]['swap'] else 'B')}])
ok(v['passed']==2 and v['corrected']==1 and v['spec']['tests'][1].get('corrected') is True,'and settles with her verdicts')
bu=call('workshop',op='build',kind='program',draft='NAME: x\nABOUT: y\nTESTS:\na => a\nb => b\nEND',spec={'code':'function run(i){return i}','tests':[]})
ok(bu.get('ok') and bu['spec']['code']=='function run(i){return i}','the bridge keeps her code for a tests-only repair')
import shutil;shutil.rmtree(_d,ignore_errors=True)
# The app and the engine
J=('app','src','main','java','org','genesis','preview')
MAIN=src(*J,'MainActivity.java');NC=src(*J,'NativeChat.java');CPP=src('app','src','main','cpp','native_chat.cpp');MOCK=src('host-tests','mock-llama','llama.h');MT=src('host-tests','MockResponseTest.java');CI=src('.github','workflows','android-build.yml');CAT=src(*J,'ModelCatalog.java')
_c=CPP[CPP.index('llama_token choose('):];_c=_c[:_c.index('llama_sampler_accept(chain.get(), word);')]
ok('llama_sampler_init_grammar(vocab, active_grammar.c_str(), "root")' in CPP and _c.index('llama_sampler_apply(form.get(), &alone)')<_c.index('if (one.logit < 0.0f)')<_c.index('llama_sampler_apply(form.get(), &p)')<_c.index('llama_sampler_accept(form.get(), word)'),'every chosen word is checked against the grammar; when it does not fit, all words are filtered before the choice is made again')
ok('active_grammar.clear(); active_grammar.swap(pending_grammar); active_once = pending_once; pending_once = Once{};' in CPP and 'struct Clear { ~Clear() { active_grammar.clear(); active_once = Once{}; } } clear_grammar;' in CPP,'a grammar, a seed and the gentle mode hold for one answer only, also after an error')
ok('if (n > 0 && n <= 4096)' in CPP,'an oversized grammar is not taken')
ok('static synchronized String askForm(' in NC and 'finally{setGrammar(null);}' in NC,'the Java side always clears the grammar again')
ok('llama_sampler_init_grammar' in MOCK and 'an unusable grammar is skipped and the answer still comes' in MT and 'a grammar holds for one answer only' in MT,'the engine test covers the grammar path')
SHOP=src(*J,'Workshop.java');HANDS=src(*J,'QuietHands.java');MAKER=src('app','src','main','python','native_maker.py');MAKING=src('app','src','main','python','native_making.py')
ok('NativeChat.askForm(path, s.optString("prompt"), before, s.optString("system", NativeChat.DEFAULT_SYSTEM),' in HANDS and 's.optString("grammar")' in HANDS and 'Hands.Answer x = my.ask(next);' in SHOP,'the workshop asks with the grammar')
ok("'grammar': workshop.GRAMMAR_VERDICT" in MAKER and "step = {**step, 'system': work.SYSTEM}" in MAKING,'the referee step is part of the same way, with the words she practises with')
ok('if (tries > 0) ui.postDelayed(() -> resume(tries - 1), 400);' in SHOP,'after a load she waits when she is busy instead of getting lost')
ok('These tests are my own. They show that the program does what I think is right, not that I understood you correctly.' in SHOP and 'a test that I corrected after working it out again' in SHOP,'she says honestly what her own tests prove')
ok('scripts/host-tests.sh' in CI,'runs on GitHub')
RUNNER=src('scripts','host-tests.sh')
ok('ls host-tests/*_test.py | xargs' in RUNNER and 'test "$good" -eq "$all"' in RUNNER,'GitHub runs every host test, none has to be entered by hand')
print('PASS update78',n,'checks')
