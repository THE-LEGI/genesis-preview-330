"""Update 47: second try with simpler search words, key facts of a report as notes, passphrase once per session, pause, German errors."""
import sys,json,pathlib,tempfile,re
ROOT=pathlib.Path(__file__).resolve().parents[1];sys.path.insert(0,str(ROOT/'app/src/main/python'))
import native_research as r, native_bridge as b
n=0
def ok(c,m):
 global n
 if not c:raise AssertionError(m)
 n+=1;print('PASS',m)
J=ROOT/'app/src/main/java/org/genesis/preview'
main=(J/'MainActivity.java').read_text(encoding='utf-8')
with tempfile.TemporaryDirectory() as d:
 b.configure(pathlib.Path(d)/'app');pw='Owner-update47-test-4700'
 def call(c,**k):return json.loads(b.dispatch(c,json.dumps(k)))
 ok(call('create',password=pw,confirm=pw)['unlocked'],'owner setup');b.set_language('en')
 gc=b._core;gc.put_setting('online','1')
 goal='Find out which electric cars under 30000 euros have the best range and compare them'
 # she reviews a search that found nothing
 q=r.retry_queries(gc,goal,['best electric cars under 30000 euros range'])
 ok(q==['electric cars 30000 euros range','electric 30000 euros'],'the second try uses the key words of the goal, without filler words: '+str(q))
 ok(r.retry_queries(gc,goal,q)!=q and all(x not in q for x in r.retry_queries(gc,goal,q)),'words that were already tried are not proposed again')
 ok(r.retry_queries(gc,'Finde heraus, welche Wärmepumpen für Altbauten am besten sind',[])==['Wärmepumpen Altbauten'],'German goals work the same way')
 ok(r.retry_queries(gc,'Find out about it and tell me the best',[])==[],'a goal without key words gives no second try')
 got=call('task_retry',text='Task: '+goal,tried=['best electric cars under 30000 euros range'])
 ok(got.get('queries')==q and got.get('goal')==goal,'the app gets the second-try searches to show them before they run')
 ok('error' in call('task_retry',text='What is a car?',tried=[]) and 'error' in call('task_retry',text='Task: '+goal,tried='x'),'only tasks get a second try; a wrong request is refused')
 # passphrase once per session
 page=dict(title='Car test',url='https://cars.example/test',text='The Dacia Spring costs about 17,000 euros and has 225 km of range. The MG4 reaches 350 km and starts at 29,990 euros. Charging takes 45 minutes at a fast charger. '*2)
 ok(call('status')['action_password_required'] and not call('status')['action_password_session'],'password protection is on and the session has not seen the passphrase yet')
 ok('error' in call('web_answer',text='Task: '+goal,topic=goal,pages=[page],task=True,confirmed=True,password=''),'the first action still needs the passphrase')
 first=call('web_answer',text='Task: '+goal,topic=goal,pages=[page],task=True,confirmed=True,password=pw)
 ok('error' not in first and call('status')['action_password_session'],'a correct passphrase opens the session')
 again=call('web_answer',text='Task: '+goal,topic=goal,pages=[page],task=True,confirmed=True,password='')
 ok('error' not in again and 'synthesis_prompt' in again,'the next action does not ask again')
 ok('error' in call('web_answer',text='Task: '+goal,topic=goal,pages=[page],task=True,password=''),'it still needs the confirmation of the action itself')
 ok('error' in call('export_backup',confirmed=True,password='') and 'error' in call('convenience_mode',confirmed=True,required=False,password=''),'backups and password settings always ask')
 # key facts of the report
 summary='The Dacia Spring costs about 17,000 euros and has 225 km of range [1]. The MG4 reaches 350 km and starts at 29,990 euros [1].\n- Charging takes 45 minutes at a fast charger, according to the test [1].\nMany people like small cars.\nOpen: real winter range of the MG4'
 done=call('research_synthesis',text='Task: '+goal,topic=goal,answer=summary)
 ok(done.get('saved') and done.get('facts')==3 and done.get('open'),'a finished report keeps its three supported statements as key facts: '+str({k:done.get(k) for k in ('facts','open','error')}))
 notes=[x.get('text') or '' for x in gc.relevant_notes('range of the MG4 electric car',8)]
 fact=[x for x in notes if x.startswith(r.KEY_FACT_HEAD)]
 ok(fact and any('The MG4 reaches 350 km and starts at 29,990 euros.' in x and 'Source: Car test — https://cars.example/test' in x and 'Task: '+goal[:40] in x for x in fact),'a key fact is found again for a later question, with its source')
 ok(len(r.report_list(gc))==1 and all(not x.startswith(r.KEY_FACT_HEAD) for x in [y['text'] for y in r.own_reports(gc,goal)]),'key facts are not listed as reports')
 ok(r.key_facts('Nice cars exist. Some are cheap.','x',[(1,'a','https://a.example/')])==[],'statements without a named page are not kept as facts')
 # locking ends the session
 call('suspend');ok(not call('status')['action_password_session'],'locking ends the session')
 ok(call('unlock',password=pw)['action_password_session'],'unlocking with the passphrase opens the session again')
# app side
ok('if(!actionPasswordRequired||actionSessionOk)field.setVisibility(View.GONE)' in main and 'if(answer.has("action_password_session"))actionSessionOk=answer.optBoolean("action_password_session");' in main,'the passphrase field is hidden once the session is open')
ok('private void secondTry(final String text,final String goal,final String pass)' in main and 'Lang.t("Try once more?","Noch einmal versuchen?")' in main and 'if(task&&!more&&taskList==null&&!text.equals(retriedTask)){retriedTask=text;secondTry(text,topic,pass);return;}' in main,'a single task proposes one second try and shows the words first')
ok('🔁' in main and 'runListTask(t,line,true)' in main and 'found on the second try with simpler search words' in main,'a task list shows its second try in the one approval and reports it')
ok('.setNeutralButton(Lang.t("Pause","Pausieren")' in main and 'private void pauseTaskList()' in main and 'private void resumeTaskList()' in main and 'if(taskList==null||taskPaused)return;' in main and 'if(!unlocked&&taskPaused){taskList=null;' in main,'a task list can be paused and continued; locking drops a paused list')
ok(re.match(r'(?is)^\s*(continue|resume)( the)?( task)? ?list\W*$','Continue the list.') and re.match(r'(?is)^\s*(aufgaben)?liste (fortsetzen|weiter|weitermachen)\W*$','Liste fortsetzen') and '(continue|resume)( the)?( task)? ?list' in main,'"continue list" and "Liste fortsetzen" continue a paused list')
ok('key facts kept as notes' in main,'the answer details say how many key facts were kept')
errors=(J/'ErrorsGerman.java').read_text(encoding='utf-8')
pairs=re.findall(r'm\.put\("((?:[^"\\]|\\.)*)", "((?:[^"\\]|\\.)*)"\);',errors)
ok(len(pairs)>=330 and len({p[0] for p in pairs})==len(pairs) and all(p[0].strip() and p[1].strip() and p[0]!=p[1] or p[0].startswith('Passphrase') for p in pairs),'German versions for '+str(len(pairs))+' fixed error messages, none empty, none double')
ok('status.setText(ErrorsGerman.of(msg))' in main and 'DiagLog.add("error",msg)' in main,'errors are shown in the app language; the error log keeps the original')
print('update47_test:',n,'checks passed')
