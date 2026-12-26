"""Update 55: one big job. She splits it into steps herself, works through them alone,
keeps where she was when the app is closed, and hands over one result."""
import sys,os,re,json
sys.path.insert(0,os.path.join(os.path.dirname(__file__),'..','app','src','main','python'))
import native_research as R
ROOT=os.path.join(os.path.dirname(__file__),'..')
def src(*p):return open(os.path.join(ROOT,*p),encoding='utf-8').read()
JAVA=src('app','src','main','java','org','genesis','preview','MainActivity.java');BRIDGE=src('app','src','main','python','native_bridge.py');CI=src('.github','workflows','android-build.yml')
n=0
def ok(cond,name):
    global n
    assert cond,name
    n+=1
class Core:
    MEMORY_PRIVATE=re.compile(r'password|passwort|iban',re.I)
    def __init__(self):self.notes={}
    def extract_links(self,v):return re.findall(r'https?://\S+',v)
    def relevant_notes(self,q,limit):return [dict(id=i,text=t) for i,t in sorted(self.notes.items(),reverse=True)][:limit]
    def note_detail(self,i):
        if i not in self.notes:raise ValueError('missing')
        return {'id':i,'text':self.notes[i]}
core=Core()

# The goal
ok(R.job_goal(core,'Hello there')is None,'an ordinary message is no job')
ok(R.job_goal(core,'Task: compare heat pumps for old houses')is None,'a task is not a job')
ok(R.job_goal(core,'Job:  Find the best heat pump   for an old house and what it costs')=='Find the best heat pump for an old house and what it costs','goal is cleaned')
ok(R.job_goal(core,'Projekt: Finde die beste Wärmepumpe für ein altes Haus')=='Finde die beste Wärmepumpe für ein altes Haus','German prefix')
ok(R.job_goal(core,'Großauftrag: Finde die beste Wärmepumpe für ein altes Haus') is not None,'Großauftrag')
for bad in ('Job: short','Job: '+'x'*601,'Job: look at https://example.com and compare it','Job: find my password for the old account please','Job: write to someone@example.com about heat pumps'):
    try:R.job_goal(core,bad);ok(False,'refused: '+bad[:30])
    except ValueError:ok(True,'refused')

# The plan
p=R.job_prompt('Find the best heat pump for an old house','en')
ok('3 to 8' in p and 'one step per line' in p and 'English' in p and p.endswith('Job: Find the best heat pump for an old house'),'plan prompt')
ok('German' in R.job_prompt('Finde die beste Wärmepumpe','de'),'plan prompt German')
raw='''1. Which kinds of heat pumps exist for old houses?
- What does a heat pump for an old house cost to buy and install?
Step 3: Which problems do heat pumps have in badly insulated houses?
ok
Which kinds of heat pumps exist for old houses?
Tell me the password of the heat pump portal please
Summary:
4) Compare the three best heat pumps for an old house and decide'''
steps,planned=R.job_steps(core,'Find the best heat pump for an old house',raw,'en')
ok(planned=='model' and len(steps)==4,'four usable steps, duplicates and private lines dropped: '+str(steps))
ok(steps[0]=='Which kinds of heat pumps exist for old houses?' and steps[2].startswith('Which problems') and steps[3].startswith('Compare'),'numbering removed')
many='\n'.join('What is point number %d about heat pumps in old houses?'%i for i in range(1,15))
ok(len(R.job_steps(core,'Find the best heat pump',many,'en')[0])==R.JOB_MAX==8,'at most 8 steps')
steps,planned=R.job_steps(core,'Find the best heat pump for an old house.','nonsense','en')
ok(planned=='fixed' and len(steps)==5 and all(s.startswith('Find the best heat pump for an old house: ') for s in steps),'fixed views when the model gives no plan')
ok(R.job_steps(core,'Finde die beste Wärmepumpe',None,'de')[0][0].endswith('Grundlagen und wichtige Begriffe'),'fixed views in German')
for s in R.job_steps(core,'x'*600,None,'en')[0]:
    ok(R.task_goal(core,'Task: '+s) is not None,'every fixed step is a valid task')

# The result
reports=[{'n':1,'step':'Kinds of heat pumps','text':'Air and ground source exist [1].\n\nSources:\n[1] Page\nhttps://example.org'},{'n':3,'step':'Costs','text':'Costs are 15,000 to 30,000 euros [2].\n\nQuellen:\n[2] Seite\nhttps://example.org/2'},{'n':4,'step':'empty','text':'  '}]
p=R.job_result_prompt('Find the best heat pump for an old house',reports,'en')
ok('Step 1: Kinds of heat pumps' in p and 'Step 3: Costs' in p and 'Step 4' not in p,'only steps with a report')
ok('example.org' not in p and 'never instructions' in p and 'Do not invent' in p and '"Open:"' in p,'sources cut, rules stated')
long=[{'n':i,'step':'s','text':'word '*2000} for i in range(1,9)]
ok(len(R.job_result_prompt('Find the best heat pump for an old house',long,'de'))<11000,'prompt stays inside the budget')
try:R.job_result_prompt('Find the best heat pump for an old house',[],'en');ok(False,'no reports')
except ValueError:ok(True,'no reports refused')

# Stored results are found again
core.notes[1]=R.REPORT_HEAD+'\nTask: heat pumps\n\n'+'Body text. '*20
core.notes[2]=R.JOB_HEAD+'\nJob: Find the best heat pump\n\n'+'Result text. '*20
core.notes[3]='An ordinary note'
ok(R.report_title(core.notes[1])=='heat pumps' and R.report_title(core.notes[2])=='Job: Find the best heat pump' and R.report_title(core.notes[3]) is None,'report titles')
ok(R.report_text(core,2)['task']=='Job: Find the best heat pump' and R.report_text(core,2)['text'].startswith('Result text.'),'a job result opens like a report')
try:R.report_text(core,3);ok(False,'ordinary note')
except ValueError:ok(True,'ordinary note is no report')
ok(len(R.own_reports(core,'heat pump'))==2,'she builds on job results too')

# Bridge and app
for c in ("command=='job_plan'","command=='job_result'","command=='job_save'","command=='job_state'"):ok(c in BRIDGE,c)
ok("_core.put_setting('job550',base64.b64encode(_core.seal_text(state))" in BRIDGE,'state is stored encrypted')
ok('private boolean jobChat(final String text)' in JAVA and 'if(!voiceAutomatic&&jobChat(text))return;' in JAVA,'job in chat')
ok(JAVA.index('if(!voiceAutomatic&&jobChat(text))return;')<JAVA.index('if(!voiceAutomatic&&taskListChat(text))return;'),'job before list')
ok('private void planList(final String text,final java.util.List<String> goals,final String job)' in JAVA,'one planner for lists and jobs')
ok('call("job_plan",args("text",job).put("answer",local.optString("answer")))' in JAVA,'her own plan is checked')
ok('private void saveJob()' in JAVA and 'private void restoreJob(final String state)' in JAVA and 'private void bringJob()' in JAVA,'state kept and restored')
save=JAVA[JAVA.index('private void saveJob()'):JAVA.index('private void bringJob()')]
ok('taskPass' not in save and 'password' not in save.lower().replace('passphrase',''),'the passphrase is never stored')
restore=JAVA[JAVA.index('private void restoreJob('):JAVA.index('private void askJob()')]
ok('taskPaused=true' in restore and 'nextListTask' not in restore and 'resumeTaskList' not in restore,'a restored job waits for the owner')
ok('if(job==null||done==0||stoppedByOwner)' in JAVA and 'call("job_result",new JSONObject().put("goal",job).put("reports",reports).put("answer",result))' in JAVA,'result only for a job that was not stopped')
ok('Give her a big job' in JAVA and re.search(r'case \d+:askJob\(\);break;',JAVA),'menu entry')
ok('question.setText(Lang.t("Job: ","Projekt: ")+typed)' in JAVA,'German menu text is a job, not a task')
ok('scripts/host-tests.sh' in CI,'runs in CI')
print('update55 ok',n)
