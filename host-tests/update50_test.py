"""Update 50: she plans with what she knows, settles disputed key facts with a third page,
gives a failed search of her own one second chance, and the owner sets her searches per day."""
import sys,os,re,json,time
sys.path.insert(0,os.path.join(os.path.dirname(__file__),'..','app','src','main','python'))
import native_research as R
ROOT=os.path.join(os.path.dirname(__file__),'..')
def src(*p):return open(os.path.join(ROOT,*p),encoding='utf-8').read()
JAVA=src('app','src','main','java','org','genesis','preview','MainActivity.java');BRIDGE=src('app','src','main','python','native_bridge.py');RES=src('app','src','main','python','native_research.py');CI=src('.github','workflows','android-build.yml')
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

# 1. planning with what she knows
fid=core.save_memory_text(R.key_facts('A heat pump costs about 12000 euro to install in German homes today [1].','heat pump cost',[[1,'Energy site','https://www.energy.example/p']])[0])
known=R.fact_context(core,'heat pump cost and subsidies in Germany')
p=R.task_prompt('heat pump cost and subsidies in Germany','en',known)
ok(len(known)==1 and 'You already know this' in p and '12000 euro' in p and 'search for what is still missing' in p,'known facts travel with the planning')
ok('already know' not in R.task_prompt('heat pump cost','en') and 'already know' not in R.task_prompt('x y z','de',[]),'nothing known: plain prompt')
ok("out['known']=len(known)" in BRIDGE and 'research.task_prompt(goal,native_english.language(),known)' in BRIDGE and 'r.optInt("known")>0' in JAVA,'the approval dialog says what she already knows')

# 2. owner sets the daily limit
ok(R.study_limit(core)==3 and R.study_left(core)==3,'three a day unless changed')
core.settings['self_study_per_day']='5';ok(R.study_limit(core)==5 and R.study_left(core)==5,'owner value')
for bad in ('0','61','x','-1'):
    core.settings['self_study_per_day']=bad;ok(R.study_limit(core)==3,'out of range falls back: '+bad)
del core.settings['self_study_per_day']
m=re.search(r"if command=='self_study':(.*?)if command=='study_next':",BRIDGE,re.S).group(1)
ok('not 1<=per<=research.STUDY_MAX' in m and m.index('_action_owner_auth(data)')<m.index("put_setting('self_study_per_day'"),'the limit is an owner action, 1 to 27')
ok("state['count']>=research.study_limit(_core)" in BRIDGE and 'STUDY_PER_DAY' not in BRIDGE,'the limit is used everywhere')
ok('.put("per_day"' not in JAVA and 'selfStudyPerDay' not in JAVA,'Update 78: the owner took the daily number away; her own work beside the window has none')

# 3. a third page for a disputed fact
ok(R.check_next(core)['id']==fid and not R.check_next(core).get('settle'),'unchecked facts first')
bad=dict(title='Other portal',url='https://other.example/b',text='Installing a heat pump in German homes costs 30000 euro at least, says this page about heat pump install prices.')
R.apply_check(core,fid,R.check_line('disagree',bad))
f=R.check_next(core);ok(f and f.get('settle') is True and f['id']==fid,'a disputed fact is picked for a third page')
third=dict(title='Agency',url='https://agency.example/c',text='According to the agency a heat pump costs about 12000 euro to install in German homes.')
ok(R.check_rows(f,[bad,dict(title='e',url='https://energy.example/z',text='x'*100),third])==[third],'neither the first source nor the disputing page counts as the third')
line=R.check_line('confirmed',third,True);ok(line.startswith('confirmed by a third source after a dispute — Agency — https://agency.example/c'),'settled line')
ok(R.check_line('disagree',third,True).startswith('sources disagree — two pages contradict it') and R.check_line('confirmed',third)==R.check_line('confirmed',third,False),'two against one stays disputed')
txt=R.check_text(f,['q'],'confirmed',third,'same price');ok(txt.startswith('One of my key facts was disputed') and 'Third page: Agency' in txt and 'So far: sources disagree' in txt,'she reports the third page')
ok(R.check_text(f,['q'],'notfound',None,'',german=True).startswith('Einer meiner Merksätze war umstritten'),'German report')
R.apply_check(core,fid,line);ok(R.fact_parts(core.notes[fid])['check'].startswith('confirmed') and R.check_next(core) is None,'a settled fact is confirmed again and not picked')
R.apply_check(core,fid,R.check_line('disagree',bad));st=R.study_state(core);st['settled'].append(fid);R.study_save(core,st)
ok(R.check_next(core) is None and R.study_state(core)['settled']==[fid],'one third search per fact')
m=re.search(r"if command=='fact_check':(.*?)if command=='goals':",BRIDGE,re.S).group(1)
ok("if not (fact.get('settle') and verdict=='notfound')" in m and "study_settle(core,e['k'],e['id'],bool(e.get('s')))" in RES and "state['done' if kind=='gap' else 'settled' if settle else 'checked']" in RES,'no result keeps the disputed mark')

# 4. one second chance for a failed search
rid=core.save_memory_text(R.REPORT_HEAD+'\nTask: heat pump noise\n\nReport.\nOpen: decibel limits at night')
st=R.study_state(core);st['done'].append(rid);st['log']=[{'t':int(time.time())-10,'k':'gap','id':rid,'r':'nothing'}];R.study_save(core,st)
ok(R.study_again(core,R.study_state(core)) is None and R.study_pick(core) is None,'not on the same day')
st['log'][0]['t']=int(time.time())-R.AGAIN_AFTER-5;R.study_save(core,st)
again=R.study_pick(core);ok(again and again['kind']=='gap' and again['id']==rid and again['open']=='decibel limits at night' and again['again']==st['log'][0]['t'],'days later she tries once more')
R.again_mark(core,again['again']);R.study_log(core,'gap',rid,True)
st=R.study_state(core);ok(st['log'][0]['a']==1 and st['log'][1]['a']==2 and R.study_pick(core) is None,'only one second chance')
R.study_result(core,'nothing');st=R.study_state(core);st['log'][1]['t']-=R.AGAIN_AFTER+5;R.study_save(core,st)
ok(R.study_pick(core) is None,'a failed second try is final')
ok('Second try · ' in R.diary(core)['lines'][0],'the diary names the second try')
q=R.again_queries(core,'heat pump noise decibel limits at night','heat pump noise decibel limits\nquiet heat pump rules')
ok(q==['quiet heat pump rules'],'the words that most likely failed are not used again: '+str(q))
ok(len(R.again_queries(core,'heat pump noise decibel limits at night',''))==1,'fallback without a model')
gone={'t':1,'k':'goal','id':999,'r':'nothing'};st=R.study_state(core);st['log'].append(gone);R.study_save(core,st)
ok(R.study_pick(core) is None,'a deleted note is skipped')
m=re.search(r"if command=='study_next':(.*?)if command=='study_failed':",BRIDGE,re.S).group(1)
ok("left=research.study_begin(_core,kind,pick['id'],pick.get('again') or 0,settle)" in m and 'if again:again_mark(core,again)' in RES and 'study_log(core,kind,ident,bool(again))' in RES and 'research.retry_prompt(_study_subject(pick)' in m and m.index('research.again_queries')<m.index('research.study_begin(')<m.index("'queries':research.with_links"),'second chance is counted and marked before it runs')
WORK=open(os.path.join(ROOT,'app','src','main','python','native_work.py'),encoding='utf-8').read()
ok("d.get('again')" in WORK and "'zwei Seiten widersprechen sich darin') if f.get('settle')" in WORK,'her core still tells a second try and a third page apart (Update 78: she says why she chose a step)')

# build robustness
import hashlib
jar=os.path.join(ROOT,'host-tests','lib','json-20250517.jar')
ok(hashlib.sha256(open(jar,'rb').read()).hexdigest()=='3ea61b2a06e31edf1c91134fe9106b0ebb16628be169f3db75bc7a2b06b45796','the test library in the repository is the pinned one')
ok(CI.count('cp host-tests/lib/json-20250517.jar /tmp/json.jar')==2 and 'repo1.maven.org' not in CI and CI.count("3ea61b2a06e31edf1c91134fe9106b0ebb16628be169f3db75bc7a2b06b45796  /tmp/json.jar")==2,'the build no longer downloads it and still checks its checksum')
print('update50_test: '+str(n)+' checks passed')
