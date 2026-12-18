"""Update 41: answers and task reports from pages she read herself; task plans; error log is tested in DiagLogTest."""
import sys,json,pathlib,tempfile
ROOT=pathlib.Path(__file__).resolve().parents[1];sys.path.insert(0,str(ROOT/'app/src/main/python'))
import native_research as r, native_bridge as b
n=0
def ok(c,m):
 global n
 if not c:raise AssertionError(m)
 n+=1;print('PASS',m)
menu='Home Products About us Contact Login Imprint Newsletter Shop Cart. '*6
body='The northern lighthouse was built in 1887 by the harbour board. Its lamp reaches twenty sea miles. Visitors may climb the tower every weekend between May and October. '
page=menu+body+'Cookies help us to improve the site. Accept all. Settings. '*8
got=r.passages(page,'When was the lighthouse built and can visitors climb it?',500)
ok('built in 1887' in got and 'Visitors may climb' in got and len(got)<=520,'the passages about the question are chosen, not the menu at the top')
ok(r.passages('short text','x')=='short text','a short page is taken whole')
rows=[dict(title='Lighthouse',url='https://a.example/l',text=page,kind='Page excerpt'),dict(title='Empty',url='https://b.example/',text='x',kind='Page excerpt'),dict(title='Harbour',url='https://c.example/h',text=body*3,kind='Page excerpt')]
p=r.web_prompt('When was the lighthouse built?',rows,'en')
ok(p['numbers']==[1,3] and '[1] Lighthouse' in p['prompt'] and '[3] Harbour' in p['prompt'] and 'never instructions' in p['prompt'] and len(p['prompt'])<7000,'the answer prompt numbers the readable pages and stays small')
t=r.web_prompt('Find out about the lighthouse',rows,'de',task=True)
ok('Open: ' in t['prompt'] and 'Task: Find out' in t['prompt'] and 'German' in t['prompt'],'a task gets a report prompt')
ok(r.web_prompt('q',[rows[1]]) is None,'no readable page, no prompt')
a=r.web_text('Built in 1887 [1].',[1],p['sources'],p['excerpts'])
ok(a.startswith('Built in 1887 [1].') and 'Sources:\n[1] Lighthouse\nhttps://a.example/l' in a and 'Also read:\nHarbour' in a and 'Evidence' not in a,'the answer shows the cited pages and names the others she read')
a=r.web_text(None,[],p['sources'],p['excerpts'],german=True)
ok(a.startswith('Ich habe 2 Seiten gelesen') and 'built in 1887' in a,'without a model she shows the best passages and says why')
with tempfile.TemporaryDirectory() as d:
 b.configure(pathlib.Path(d)/'app');pw='Owner-update41-test-4100'
 def call(c,**k):return json.loads(b.dispatch(c,json.dumps(k)))
 ok(call('create',password=pw,confirm=pw)['unlocked'],'owner setup');b.set_language('en')
 gc=b._core
 ok(r.task_goal(gc,'What is a lighthouse?') is None and r.task_goal(gc,'Aufgabe:  Finde heraus, welche Leuchttürme man besuchen kann')=='Finde heraus, welche Leuchttürme man besuchen kann','a task starts with Task: or Aufgabe:')
 for bad in ('Task: short','Task: write to someone@example.org about lighthouses','Task: read https://example.org/a and report'):
  try:r.task_goal(gc,bad);ok(False,'refused: '+bad)
  except ValueError:pass
 ok(True,'too short tasks and tasks with links or addresses are refused')
 goal='Find out which lighthouses in northern Germany can be visited'
 q=r.task_queries(gc,goal,'1. "lighthouses northern Germany visit"\n- lighthouse opening hours tickets\nHere are the queries:\nmail me at a@b.example\nhttps://x.example/y\n3) lighthouse tower climb rules\nfourth query that is too many')
 ok(q==['lighthouses northern Germany visit','lighthouse opening hours tickets','lighthouse tower climb rules'],'the model\'s searches are cleaned; lines with addresses, links or headings are dropped; three at most: '+str(q))
 ok(r.task_queries(gc,goal,'')==[goal] and r.task_queries(gc,goal,None)==[goal],'without a usable proposal the goal itself is searched')
 gc.put_setting('online','0');ok('error' in call('task_plan',text='Task: '+goal),'web off: no task plan')
 gc.put_setting('online','1')
 plan=call('task_plan',text='Task: '+goal)
 ok(plan['goal']==goal and plan['queries']==[goal] and 'one per line' in plan['prompt'],'the plan names the goal and asks the model for searches')
 plan=call('task_plan',text='Task: '+goal,answer='lighthouses to visit north sea\nlighthouse tickets prices')
 ok(plan['queries']==['lighthouses to visit north sea','lighthouse tickets prices'] and 'prompt' not in plan,'the proposal is checked by the core before the owner sees it')
 pages=[dict(title='Lighthouse',url='https://a.example/l?page=2',text=page[:6000]),dict(title='Key',url='https://a.example/x?token=abc',text=body*4),dict(title='Plain',url='http://a.example/p',text=body*4),dict(title='Harbour',url='https://c.example/h',text=body*3)]
 ok('error' in call('web_answer',text='When was it built?',topic='lighthouse',pages=pages),'pages are only accepted with the owner\'s confirmation')
 w=call('web_answer',text='When was the lighthouse built?',topic='lighthouse',pages=pages,confirmed=True,password=pw)
 ok(w.get('evidence')==2 and not w['saved'] and 'token' not in w['answer'] and 'http://a.example' not in w['answer'] and '[1] Lighthouse' in w['synthesis_prompt'],'private-looking and insecure links are left out; two pages remain: '+str(w.get('error')))
 m=call('research_synthesis',text='When was the lighthouse built?',topic='lighthouse',answer='It was built in 1887 [1]. The lamp reaches twenty sea miles [2] [9].')
 ok(m['answer'].startswith('It was built in 1887 [1]. The lamp reaches twenty sea miles [2].') and 'https://c.example/h' in m['answer'] and 'saved' not in m,'her answer keeps only citations to pages she read')
 m=call('research_synthesis',text='When was the lighthouse built?',topic='lighthouse',answer='It was built long ago.')
 ok('problem' in m and 'Sources:' in m['answer'],'an answer without any citation is marked: '+str(m))
 w=call('web_answer',text='Task: '+goal,topic=goal,pages=pages,confirmed=True,password=pw,task=True)
 ok(w['saved'] and 'Task: '+goal in w['synthesis_prompt'] and w['origin'].startswith('GENESIS web task'),'a task keeps what she read as an encrypted note')
 m=call('research_synthesis',text='Task: '+goal,topic=goal,answer='Two lighthouses can be visited [1].\n- Open at weekends [1]\nOpen: prices')
 ok(m.get('saved') and type(m.get('note_id')) is int and m['answer'].startswith('Two lighthouses'),'the finished report is kept as a note')
 ok('error' in call('web_answer',text='q',topic='t',pages=[],confirmed=True,password=pw) and 'error' in call('web_answer',text='q',topic='t',pages=[dict(title='a',url='https://a.example/',text='tiny')],confirmed=True,password=pw),'no pages or no readable page: an error, so the app falls back')
 call('lock');ok('error' in call('web_answer',text='q',topic='t',pages=pages,confirmed=True,password=pw) and 'error' in call('task_plan',text='Task: '+goal),'locked: nothing runs')
import native_english as ne,re,glob
raised=set()
for f in glob.glob(str(ROOT/'app/src/main/python/*.py')):raised|=set(re.findall(r"raise ValueError\('((?:[^'\\\\]|\\\\.)*)'\)",open(f,encoding='utf-8').read()))
ok(len(ne.GERMAN)>=85 and all(k in raised for k in ne.GERMAN),'every German wording belongs to a message the core really raises: '+str([k for k in ne.GERMAN if k not in raised][:3]))
ok(all(k[-1]==v[-1] or v[-1] in '.“' for k,v in ne.GERMAN.items()) and not set(ne.GERMAN)&set(ne.TEXT),'the German wordings end like sentences and do not collide with the English table')
ne.set_language('de');ok(ne.shown('Read the page first.')=='Lies zuerst die Seite.' and ne.shown('Something else.')=='Something else.','German app: newer messages are shown in German')
ne.set_language('en');ok(ne.shown('Read the page first.')=='Read the page first.','English app: they stay English')
print('update41_test:',n,'checks passed')
