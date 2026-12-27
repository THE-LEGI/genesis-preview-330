"""Update 48: she judges her report, writes her own second try, keeps a page of what she learned,
uses her key facts in chat and fills gaps of her reports by herself (owner switch, daily limit)."""
import sys,os,re,json,types,time
sys.path.insert(0,os.path.join(os.path.dirname(__file__),'..','app','src','main','python'))
import native_research as R
ROOT=os.path.join(os.path.dirname(__file__),'..')
def src(*p):return open(os.path.join(ROOT,*p),encoding='utf-8').read()
JAVA=src('app','src','main','java','org','genesis','preview','MainActivity.java');BRIDGE=src('app','src','main','python','native_bridge.py')
n=0
def ok(cond,name):
    global n
    assert cond,name
    n+=1

class Core:
    MEMORY_PRIVATE=re.compile(r'password|passwort|iban',re.I)
    def __init__(self):self.settings={};self.notes=[]
    def extract_links(self,v):return re.findall(r'https?://\S+',v)
    def setting(self,name,default=''):return self.settings.get(name,default)
    def put_setting(self,name,value):self.settings[name]=value
    def relevant_notes(self,q,limit):return [dict(id=i,text=t) for i,t in self.notes][:limit]
    def db(self):
        core=self
        class C:
            def __enter__(s):return s
            def __exit__(s,*a):return False
            def execute(s,sql):return [(i,t,'2026-12-20 10:00:00') for i,t in sorted(core.notes,reverse=True)]
        return C()
core=Core()

# 2. judgement
rows=[dict(title='Heat pumps',text='A heat pump costs between 9000 and 15000 euro to install in Germany, subsidies cover part.')]
goal='What does a heat pump cost to install in Germany'
ok(R.answered('Result.\n- a [1]\nAnswered: yes\nOpen: nothing',goal,rows)=='yes','verdict yes')
ok(R.answered('Ergebnis.\nBeantwortet: teilweise\nOffen: Preise 2027',goal,rows)=='partly','German verdict')
ok(R.answered('x\n**Answered:** no\nOpen: nothing',goal,rows)=='no','bold verdict no')
ok(R.answered('x\nAnswered: yes\nOpen: the subsidy amount for 2027',goal,rows)=='partly','yes with an open point is only partly')
ok(R.answered('x\nAnswered: yes\nOpen: nothing','lifespan of solid state batteries in electric cars',rows)=='partly','yes is doubted when the pages do not cover the task')
ok(R.answered('x [1].',goal,rows)=='','no verdict, pages cover the task: unknown, nothing claimed')
ok(R.answered('x [1].','lifespan of solid state batteries in electric cars',rows)=='no','no verdict and no coverage: not answered')
ok(R.coverage(goal,[]) is None and R.coverage('',rows) is None,'coverage without data')
plan=R.web_prompt(goal,[dict(title='t',url='https://a.example/x',text='y'*200)],task=True)
ok('"Answered: "' in plan['prompt'] and '"Open: "' in plan['prompt'],'task prompt asks for the verdict line')
ok('Answered' not in R.web_prompt(goal,[dict(title='t',url='https://a.example/x',text='y'*200)],task=False)['prompt'],'ordinary answers are not judged')
ok(R.open_points('a\nAnswered: partly\nOpen: prices for 2027')=='prices for 2027','open line still parsed')
ok(R.key_facts('The pump costs 9000 euro to install in most German homes today [1].\nAnswered: yes\nOpen: nothing','t',[[1,'T','https://a.example']])[0].count('Answered')==0,'verdict line is not a key fact')

# 3. second try from the model
tried=['heat pump installation cost germany 2026 comparison']
out,own=R.retry_from_model(core,goal,tried,'1. heat pump price\n"heat pump installation cost germany 2026 comparison"\nsee https://x.example now')
ok(out[0]=='heat pump price' and own==1 and len(out)==2,'model words first, tried and links dropped, key words fill up')
out,own=R.retry_from_model(core,goal,tried,'')
ok(own==0 and out==R.retry_queries(core,goal,tried),'no model text: key-word fallback')
ok('Already tried' in R.retry_prompt(goal,tried) and tried[0] in R.retry_prompt(goal,tried),'retry prompt names what failed')
ok("data.get('model') is True" in BRIDGE and 'retry_from_model' in BRIDGE,'bridge offers the model step')
ok('.put("model",true)' in JAVA and 'r.optInt("own")>0' in JAVA,'second try uses the model and says so')

# 4./5. key facts
fact=R.key_facts('The pump costs 9000 euro to install in most German homes today [1].','heat pump cost',[[1,'Energy site','https://a.example/p']])[0]
parts=R.fact_parts(fact)
ok(parts and parts['task']=='heat pump cost' and parts['fact'].startswith('The pump costs 9000') and parts['sources']==['Energy site — https://a.example/p'],'fact parts')
ok(R.fact_parts(R.REPORT_HEAD+'\nTask: x\n\nbody') is None and R.fact_parts('my note') is None,'other notes are not facts')
core.notes=[(1,'private note'),(2,fact),(3,R.REPORT_HEAD+'\nTask: heat pump cost\n\nReport.\nOpen: subsidy amount for 2027')]
ok([f['id'] for f in R.fact_list(core)]==[2],'fact list holds only key facts')
ok([f['id'] for f in R.fact_context(core,'how much does a heat pump cost')]==[2],'fitting fact is offered to the chat')
ok(R.fact_context(core,'tell me a joke about cats and dogs')==[],'unrelated question gets no fact')
ok(R.fact_context(core,'and you?')==[],'no key words: no fact')
ok('Source: Energy site' in R.fact_block([parts]),'block names the source')
ok(R.facts_used('It is about 9000 euro in most homes.',[parts])==[parts],'a repeated figure counts as used')
ok(R.facts_used('Cats are nice animals.',[parts])==[],'unused facts are not named')
foot=R.facts_footer([parts],german=True)
ok(foot.startswith('Aus meinen Notizen') and 'https://a.example/p' in foot and R.facts_footer([])=='','footer names the source')
ok("command=='facts'" in BRIDGE and "command=='fact_delete'" in BRIDGE and "_action_owner_auth(data);ident=data.get('id')" in BRIDGE,'facts page commands; delete is an owner action')
ok('key_fact_context' in JAVA and 'made=tool.has("model_prompt")&&!tool.has("answer")' in JAVA and 'if(!made&&!context.optString("key_fact_context")' in JAVA and '"facts_used"' in JAVA,'chat offers the facts only for ordinary messages')
MEMORY=open(os.path.join(ROOT,'app','src','main','java','org','genesis','preview','MemoryWindows.java'),encoding='utf-8').read()
ok('case MemoryPage.LEARNED:myFacts();return;' in JAVA and 'memories.facts();' in JAVA and '"fact_delete", data("id", f.optInt("id"))' in MEMORY and 'return () -> h.owner(title, password -> h.ask(command, with(what, "password", password, "confirmed", true)' in MEMORY,'page of what she learned; forgetting needs a held button and the owner')

# 1. self-study
ok(R.study_next(core)['id']==3,'newest report with an open point is picked')
st=R.study_state(core);ok(st['count']==0 and st['day']==time.strftime('%Y-%m-%d'),'fresh state')
st['done'].append(3);st['count']=1;R.study_save(core,st)
ok(R.study_next(core) is None and R.study_left(core)==R.STUDY_PER_DAY-1==2,'a point is tried once; the day is counted')
core.settings['self_study_state']=json.dumps({'day':'2020-01-01','count':3,'done':[3],'own':[]})
ok(R.study_left(core)==3 and R.study_next(core) is None,'a new day resets the count, not what was tried')
core.settings['self_study_state']='broken'
ok(R.study_state(core)['done']==[],'broken state is survived')
core.notes.append((4,R.REPORT_HEAD+'\nTask: heat pump cost — open point: subsidy\n\nx\nOpen: exact rules'))
core.settings['self_study_state']=json.dumps({'day':'','count':0,'done':[3],'own':[4]})
ok(R.study_next(core) is None,'her own self-study report never starts another search')
line=R.study_text('heat pump cost','subsidy amount for 2027')
ok(line.startswith('Self-study: ') and R.task_goal(core,line)=='heat pump cost — open point: subsidy amount for 2027','self-study line is a task goal')
ok(R.study_text('a'*500,'b'*500,german=True).startswith('Selbststudium: ') and len(R.task_goal(core,R.study_text('a'*500,'b'*500,german=True)))<=400,'length bound')
ok(R.study_queries(core,'heat pump cost','subsidy amount for 2027','heat pump subsidy 2027\nmy password list')==['heat pump subsidy 2027'],'her searches are checked; private words are dropped')
ok(R.study_queries(core,'heat pump cost','subsidy amount for 2027','')==['subsidy amount 2027'],'without a model: key words of the open point')
m=re.search(r"if command=='study_next':(.*?)if command=='facts_used':",BRIDGE,re.S).group(1)
for need,name in (("_core.setting('self_study','0')!='1'",'switch'),('_core.online_enabled()','web on'),('_action_password_required() and not _session_action','passphrase session'),("state['count']>=research.study_limit(_core)",'daily limit'),('research.check(_core)','stop and web guard')):
    ok(need in m,'study_next checks: '+name)
ok(m.index('research.study_queries')<m.index("left=research.study_begin(_core,kind,pick['id']")<m.index("'queries':research.with_links"),'counted before the search runs')     # Update 78: study_begin counts; her words reach the app only after it
m=re.search(r"if command=='self_study':(.*?)if command=='study_next':",BRIDGE,re.S).group(1)
ok('_action_owner_auth(data)' in m and "data.get('confirmed') is not True" in m,'the switch is an owner action')
ok("_core.setting('self_study','0')=='1'" in BRIDGE and "'self_study_left'" in BRIDGE,'status tells the app')
SIDE=open(os.path.join(ROOT,'app','src','main','java','org','genesis','preview','GenSide.java'),encoding='utf-8').read()      # Update 78: one loop for all her own work beside the window
m=re.search(r'private boolean quietNow\(\)\{return (.*?);\}',JAVA).group(1)
for need in ('unlocked','hostReady','!closed','resumed','!busy','!jobRunning','!Viewer.showing()','taskList==null','waiting.isEmpty()','!deviceLocked()','!typingNow()','runningCreation()==null','voiceTurns.active()'):
    ok(need in m,'she only starts when: '+need)
ok('@Override public boolean allowed(){return selfStudy;}' in JAVA and '@Override public boolean quiet(){return quietNow();}' in JAVA and '@Override public boolean alive(){return !closed&&hostReady&&unlocked;}' in JAVA,'the window tells her when she may')
f=SIDE[SIDE.index('private void look() {'):];f=f[:f.index('\n    }\n')]
ok(f.index('!h.alive()')<f.index('if (!h.allowed()) return;')<f.index('if (!h.quiet())')<f.index('start();') and SIDE.count('start();')-SIDE.count('.start();')==1,'unlocked, the switch and a quiet moment come before every start, and there is one way to start')
ok('static final long SETTLE = 90_000L;' in SIDE and 'side.soon(GenSide.SETTLE);' in JAVA and 'if(side!=null)side.touched();' in JAVA and 'resumed=false;visible=false;if(!studyStandby)GenSide.stop();' in JAVA,'only after a quiet moment, never after leaving without the notice')
ok('case GenPage.STUDY:if(actionPasswordRequired&&!actionSessionOk)selfStudyMenu();else setStudy(on,"");break;' in JAVA and 'side.ask("self_study",GenWindows.data("enabled",next,"confirmed",true,"password",pass),' in JAVA,'the switch asks for the passphrase like every other action')
ok('@Override public void did(JSONObject event){ownEvent(event);}' in JAVA and 'Lang.t("I worked on my own","Ich habe allein gearbeitet")' in JAVA,'she says what she did')
ok("out['study']=True" in BRIDGE and "state['own'].append(out['note_id'])" in BRIDGE,'her own report is marked')
ok('her own check: task ' in JAVA and "out['answered']=verdict" in BRIDGE,'judgement reaches the report')
print('update48_test: '+str(n)+' checks passed')
