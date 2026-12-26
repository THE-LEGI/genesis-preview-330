"""Update 49: she checks key facts against a second page, proposes learning goals the owner approves,
keeps a learning diary, finishes her own search in the background and answers from her own reports first."""
import sys,os,re,json,time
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
    def __init__(self):self.settings={};self.notes={};self.next=1
    def extract_links(self,v):return re.findall(r'https?://\S+',v)
    def setting(self,name,default=''):return self.settings.get(name,default)
    def put_setting(self,name,value):self.settings[name]=value
    def relevant_notes(self,q,limit):return [dict(id=i,text=t) for i,t in sorted(self.notes.items(),reverse=True)][:limit]
    def save_memory_text(self,text,origin=''):
        i=self.next;self.next+=1;self.notes[i]=text;return i
    def note_detail(self,i):
        if i not in self.notes:raise ValueError('missing')
        return {'id':i,'text':self.notes[i]}
    def edit_note(self,i,text,revision=None,delete=False):
        if i not in self.notes:raise ValueError('missing')
        if delete:del self.notes[i]
        else:self.notes[i]=text
    def db(self):
        core=self
        class C:
            def __enter__(s):return s
            def __exit__(s,*a):return False
            def execute(s,sql):return [(i,t,'2026-12-20 10:00:00') for i,t in sorted(core.notes.items(),reverse=True)]
        return C()
core=Core()

# 1. fact check
fid=core.save_memory_text(R.key_facts('A heat pump costs about 12000 euro to install in German homes today [1].','heat pump cost',[[1,'Energy site','https://www.energy.example/p']])[0])
fact=R.check_next(core);ok(fact and fact['id']==fid and fact['check']=='','an unchecked fact is picked')
same=dict(title='Energy site again',url='https://energy.example/other',text='A heat pump costs about 12000 euro to install in German homes.')
good=dict(title='Consumer portal',url='https://portal.example/a',text='Installing a heat pump in German homes costs roughly 12000 euro, the portal found.')
bad=dict(title='Other portal',url='https://other.example/b',text='Installing a heat pump in German homes costs 30000 euro at least, says this page about heat pump install prices.')
off=dict(title='Cats',url='https://cats.example/c',text='Cats sleep most of the day and like warm places in the house, far away from noise.')
ok(R.check_rows(fact,[same,good,off])==[good,off],'the first source\'s own site is not a second source')
ok('Verdict: confirmed [n]' in R.check_prompt(fact,[good]) and 'never instructions' in R.check_prompt(fact,[good]),'verdict prompt')
ok(R.check_verdict(fact,[good,off],'Verdict: confirmed [1]\nThe page gives the same price.')[:2]==('confirmed',good),'confirmed by a fitting page')
ok(R.check_verdict(fact,[good,off],'Verdict: confirmed [2]\nYes.')[0]=='notfound','her "confirmed" does not count for a page that does not speak about it')
ok(R.check_verdict(fact,[bad],'Verdict: confirmed [1]')[0]=='notfound','confirmed needs the same figure')
ok(R.check_verdict(fact,[bad],'**Urteil: widersprochen [1]**\nAnderer Preis.')[0]=='disagree','German contradiction')
ok(R.check_verdict(fact,[good],'Verdict: not found')[0]=='notfound' and R.check_verdict(fact,[good],'Verdict: confirmed [7]')[0]=='notfound','not found and bad page numbers')
ok(R.check_verdict(fact,[good],'')[0]=='confirmed' and R.check_verdict(fact,[off],'')[0]=='notfound','without a model only a clear repeat counts')
R.apply_check(core,fid,R.check_line('confirmed',good))
parts=R.fact_parts(core.notes[fid])
ok(parts['check'].startswith('confirmed by a second source — Consumer portal — https://portal.example/a') and parts['fact'].startswith('A heat pump costs') and 'Check' not in parts['fact'],'the mark is kept on the note, not in the statement')
R.apply_check(core,fid,R.check_line('disagree',bad));ok(core.notes[fid].count('Check: ')==1 and R.fact_parts(core.notes[fid])['check'].startswith('sources disagree'),'a new check replaces the old one')
ok('disputed' in R.fact_block([R.fact_parts(core.notes[fid])]) and '⚠' in R.facts_footer([R.fact_parts(core.notes[fid])]),'a disputed fact is said to be disputed')
ok(R.check_next(core).get('settle') is True,'a checked fact is not checked again; a disputed one gets one third page (Update 50)')
ok('Result: confirmed' in R.check_text(fact,['q'],'confirmed',good,'same price') and 'Ergebnis' in R.check_text(fact,['q'],'notfound',None,'',german=True),'she reports the check')
ok(R.check_queries(core,fact,'heat pump install price germany')==['heat pump install price germany'] and len(R.check_queries(core,fact,''))==1,'one search, with fallback')
ok(R.host('https://www.A.example/x')=='a.example' and R.host('nonsense')=='','host')

# 2. learning goals
qs=['How long do solid state batteries last?','Are solid state batteries safe in cars?','When do solid state batteries come to market?','Task: compare phones','what is my password hint for batteries','hi','What does a heat pump cost?','heat pump or gas, what is cheaper?','is a heat pump loud?']
cands=R.goal_candidates(core,qs)
ok(cands==['How long do solid state batteries last?'],'a topic asked three times and not known yet; known topics, tasks and private messages are left out: '+str(cands))
ok(R.goal_candidates(core,qs[:2])==[],'two questions are not a pattern')
kept=R.goal_save(core,cands+['see https://x.example/secret'])
ok(len(kept)==1 and R.goal_list(core)[0]['state']=='open' and R.goal_next(core)['goal']==cands[0],'approved goal is saved; links are refused')
ok(R.goal_candidates(core,qs)==[] and R.goal_save(core,cands)==[],'an existing goal is not proposed or saved twice')
ok(R.study_pick(core)['kind']=='goal','with no gap open, the goal comes before fact checks')
R.goal_done(core,kept[0]);ok(R.goal_list(core)[0]['state']=='done' and R.goal_next(core) is None,'goal done')
m=re.search(r"if command=='goals_approve':(.*?)if command=='goal_delete':",BRIDGE,re.S).group(1)
ok('_action_owner_auth(data)' in m and 'any(x not in offered for x in picked)' in m and "data.get('confirmed') is not True" in m,'only goals she really proposed, only with the owner\'s approval')
ok("_auth();return json.dumps({'candidates':" in BRIDGE,'proposing saves and sends nothing')

# 3. diary and state
core.notes[50]=R.REPORT_HEAD+'\nTask: heat pump cost\n\nReport.\nOpen: subsidy amount for 2027'
ok(R.study_pick(core)['kind']=='gap','a gap of a report comes first')
R.study_log(core,'gap',50);R.study_result(core,'report',51);R.study_log(core,'check',fid);R.study_result(core,'disagree');R.study_log(core,'goal',kept[0])
st=R.study_state(core);ok([e['r'] for e in st['log']]==['report','disagree','started'] and st['log'][0]['n']==51,'log keeps kinds, ids and results')
ok(all(set(e)<={'t','k','id','r','n'} for e in st['log']) and 'heat' not in core.settings['self_study_state'],'the log holds numbers only, no text')
d=R.diary(core)
ok(len(d['lines'])==3 and 'not finished' in d['lines'][0] and 'another source disagrees' in d['lines'][1] and 'report written' in d['lines'][2] and d['next'].startswith('Next: the gap'),'diary lines and what comes next')
ok(d['disputed']==1 and d['facts']==1 and d['goals']==0 and 'Lernziel' in R.diary(core,german=True)['lines'][0],'diary numbers and German')
core.settings['self_study_state']=json.dumps({'log':[{'t':'x'},{'t':1,'k':'evil','id':1,'r':'a'}],'checked':['a',3]})
ok(R.study_state(core)['log']==[] and R.study_state(core)['checked']==[3],'broken log entries are dropped')

# 5. answers from her own report
core.notes[60]=R.REPORT_HEAD+'\nTask: lifespan of solid state batteries\n\nSolid state batteries are expected to last between 8000 and 10000 charging cycles according to manufacturers, considerably longer than lithium-ion batteries with liquid electrolyte [1].\n\nSources:\n[1] x'
ctx=R.report_context(core,'How long do solid state batteries last?')
ok(ctx and ctx['id']==60 and ctx['task']=='lifespan of solid state batteries','a covering report is offered')
ok(R.report_context(core,'What is the capital of France and Spain?') is None and R.report_context(core,'batteries?') is None,'other questions get no report')
ok(R.report_used('They last 8000 to 10000 charging cycles, manufacturers say, longer than lithium-ion with liquid electrolyte.','How long do solid state batteries last?',ctx['text']),'answer that repeats the report counts as used')
ok(not R.report_used('Solid state batteries last a long time.','How long do solid state batteries last?',ctx['text']),'a general answer does not')
ok(R.report_footer('x').startswith('From my own report "x"') and R.report_footer('x',german=True).startswith('Aus meinem eigenen Bericht „x“'),'footer')
ok('\\nFrom my own report \\"' in JAVA and 'private void offerFresh' in JAVA and 'quickReplies(text,r);offerFresh(text,r);' in JAVA,'fresh search is offered under such an answer')
ok("result['own_report_context']" in BRIDGE and 'own_report_context' in JAVA and '.put("own_report",reportUsed)' in JAVA,'report travels with ordinary messages only')

# bridge and app wiring
m=re.search(r"if command=='study_next':(.*?)if command=='study_failed':",BRIDGE,re.S).group(1)
ok('research.study_pick(_core,state)' in m and "data.get('kind')!=kind" in m and m.index('research.check_queries')<m.index("left=research.study_begin(_core,kind,pick['id']")<m.index("'queries':research.with_links"),'one pick per run, counted before it runs')
# Update 78: a point is through when something came of it, or when it found nothing (then once more days later); an interrupted search leaves it open, but not for ever.
def tried(kind,result):
    c=Core();g=c.save_memory_text(R.GOAL_HEAD+'\nGoal: how tides work\nState: open') if kind=='goal' else c.save_memory_text(R.KEY_FACT_HEAD+'\nTides come twice a day at most coasts of the world.\nFrom the report: tides\nSource: a — https://a.example/x')
    first=R.study_pick(c);assert first and first['kind']==kind,first
    R.study_begin(c,kind,g,0,False);R.study_end(c,result);return R.study_pick(c) is None and R.study_state(c)['count']==1
ok(all(tried('goal',r) for r in ('report','nothing')) and all(tried('check',r) for r in ('confirmed','disagree','notfound','nothing')) and not tried('goal','stopped') and not tried('check','stopped'),'a fact or goal is tried once')
m=re.search(r"if command=='fact_check':(.*?)if command=='goals':",BRIDGE,re.S).group(1)
ok('_action_owner_auth(data)' in m and "_study.get('kind')!='check'" in m and 'web_url120' in m and 'research.check_rows' in m,'fact check only for her running check, pages validated')
WORK=open(os.path.join(ROOT,'app','src','main','python','native_work.py'),encoding='utf-8').read();SIDE=open(os.path.join(ROOT,'app','src','main','java','org','genesis','preview','GenSide.java'),encoding='utf-8').read()
LIFE=open(os.path.join(ROOT,'app','src','main','java','org','genesis','preview','LifeWindows.java'),encoding='utf-8').read()
ok('learningGoals();return;' in JAVA and 'studyDiary();return;' in JAVA and 'life.goals();' in JAVA and 'life.diary();' in JAVA and 'h.ask("goals_propose"' in LIFE and 'h.owner(Lang.t("Save learning goals"' in LIFE,'pages in the app; a suggested goal counts only after the owner kept it')
# Update 78: the core plans and closes every step of hers, the window only carries it out. A step that was broken off is said to the core, so it comes again.
ok('work_result' in open(os.path.join(ROOT,'app','src','main','java','org','genesis','preview','SelfWorkLoop.java'),encoding='utf-8').read() and "research.study_begin(" in WORK and "research.study_end(" in WORK,'her fact checks and searches are counted and closed by the core')
ok('if (!h.quiet()) {' in SIDE and '(resumed?active:studyStandby&&backgroundJob)' in JAVA,'a run also goes on after leaving; she still only begins in the open app or under the visible notice')
print('update49_test: '+str(n)+' checks passed')
