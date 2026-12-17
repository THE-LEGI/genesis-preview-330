"""Unified memory privacy, provenance, revision and persistence regressions."""
import json,pathlib,sqlite3,sys,tempfile
from unittest.mock import patch
root=pathlib.Path(__file__).resolve().parents[1];sys.path.insert(0,str(root/'app/src/main/python'))
import native_bridge as b,native_memory as m,native_maintenance as maint
n=0
def call(cmd,**d):return json.loads(b.dispatch(cmd,json.dumps(d)))
def ask(t):return call('ask',text=t)
def check(x,label):
 global n
 assert x,label
 n+=1;print('PASS',label,flush=True)
with tempfile.TemporaryDirectory() as d:
 b.configure(d);pw='Memory-Owner-123456'
 check('error' in ask('Memory overview'),'locked memory denied')
 check(call('create',password=pw,confirm=pw)['unlocked'],'owner created')
 core=b._core
 check(tuple(map(int,core.VERSION.split('.')))>=(15,0,0),'version')
 check('0 stored notes' in ask('Memory overview')['answer'],'empty overview')
 check(m.command(core,'"Remember lesson: unsafe"') is None and m.command(core,'Please remember lesson: unsafe') is None,'no fuzzy mutations')
 with patch.object(core,'fetch_public',side_effect=AssertionError('unexpected network')):
  a=core.save_memory_text('Cedar engine\nVoltage: 12 V\nThe green switch is installed.','owner')
  r=core.save_memory_text('Cedar engine public experiment found a blue switch.','research')
  p=core.save_memory_text('Cedar engine credential gsk_abcdefghijklmnop.','owner')
  secret=core.save_memory_text('Cedar engine notes '+('safe words '*50)+' password hidden here.','owner')
  related=core.save_memory_text('Spare copper wiring for the prototype.','owner')
  core.link_knowledge({'a':a,'b':related,'relation':'Related hardware','confirmed':True})
  ask('Start a learning goal about Cedar engine');ask(f'Link note {r} to objective 1')
  call('record_chat',text='Cedar engine previous question',answer='Unverified invented historical answer',kind='model',model='fixture')
  call('new_chat',confirmed=True)
  report=ask('Recall unified memory: Cedar engine')['answer']
  check('green switch' in report and 'research evidence' in report,'owner and research provenance')
  check('unassessed' in report and 'Objective #1' in report,'objective evidence joined')
  check('Saved relationship' in report and 'Spare copper wiring' in report,'saved graph traversed')
  check('previous question' in report and 'invented historical answer' not in report,'explicit archived prompts only')
  check('gsk_' not in report and 'hidden here' not in report,'secrets omitted even beyond excerpt')
  check(not call('native_context',text='Cedar engine',recall_owner_notes=True).get('owner_note_context'),'caller cannot authorize recall')
  check(call('recall_enable',password=pw,confirmed=True)['authorized'],'existing owner consent')
  def context():return json.loads(call('native_context',text='Cedar engine',recall_owner_notes=True).get('owner_note_context') or '[]')
  check([x['note_id'] for x in context()]==[a],'automatic owner-only no related or archive')
  timeline=ask('Recall timeline: Cedar engine')['answer']
  check('Personal memory timeline' in timeline and 'green switch' in timeline and 'previous question' in timeline,'dated memory and past owner questions')
  check('Unverified invented historical answer' not in timeline and 'gsk_' not in timeline and 'hidden here' not in timeline,'timeline excludes generated answers and sensitive records')
  check('No matching records' in ask('Recall timeline: Unicorn telescope')['answer'],'empty timeline does not invent records')
  check('error' in ask('Recall timeline:') and 'error' in ask('Recall timeline: password') and 'error' in ask('Recall timeline: Cedar\nengine'),'malformed and secret timeline topics rejected')
  check(m.command(core,'"Recall timeline: Cedar engine"') is None,'quoted timeline not intercepted')
  check('owner_note_context' not in call('native_context',text='Tell me more').keys(),'followup still requires per-call consent')
  check(not call('native_context',text='Tell me more',recall_owner_notes=True).get('owner_note_context'),'new chat cannot use previous chat as followup anchor')
  call('record_chat',text='Describe Cedar engine',answer='The engine is a prototype.',kind='model',model='fixture')
  follow=lambda:json.loads(call('native_context',text='Tell me more',recall_owner_notes=True).get('owner_note_context') or '[]')
  check([x['note_id'] for x in follow()]==[a],'narrow followup recalls same topic in current chat')
  check(not call('native_context',text='Tell me more about Maple bearings',recall_owner_notes=True).get('owner_note_context'),'specific new topic does not borrow old anchor')
  call('record_chat',text='Unrelated question',answer='Unrelated answer.',kind='tool',tool_origin=m.ORIGIN)
  check(not follow(),'excluded latest turn cannot reactivate stale topic')
  call('new_chat',confirmed=True)
  check(not follow(),'new chat revokes followup topic')

  check('owner_note_context' not in call('native_context',text='Cedar engine'),'per-call authorization preserved')
  other=core.save_memory_text('Cedar engine\nVoltage: 24 V','owner')
  check(not context(),'conflicting owner notes suppressed')
  conflict=ask('Review memory conflicts: Cedar engine')['answer'];check('voltage' in conflict and f'#{a}' in conflict and f'#{other}' in conflict,'conflict references originals')
  core.edit_note(other,'',delete=True);check([x['note_id'] for x in context()]==[a],'deleted conflict disappears without stale cache')
  edited=core.save_memory_text('Cedar engine spare plate.','owner')
  core.edit_note(edited,'Cedar engine\nVoltage: 48 V')
  check(not context(),'edited contradictory note blocks unsafe automatic recall')
  core.edit_note(edited,'',delete=True)
  check([x['note_id'] for x in context()]==[a],'removing edited conflict restores eligible note')
  diverse=[({'id':101,'origin':{'kind':'owner'},'text':'Cedar engine bearings'},'Cedar engine bearings'),({'id':102,'origin':{'kind':'owner'},'text':'Cedar engine bearings extra'},'Cedar engine bearings extra'),({'id':103,'origin':{'kind':'owner'},'text':'Cedar engine bearings copy'},'CEDAR ENGINE BEARINGS'),({'id':104,'origin':{'kind':'owner'},'text':'Maple gearbox torque'},'Maple gearbox torque')]
  with patch.object(m,'candidates',return_value=diverse):
   selected=json.loads(m.owner_context(core,'Cedar engine bearings and Maple gearbox torque'))
   check([x['note_id'] for x in selected]==[101,104,102],'diverse recall covers both topics without duplicate excerpt')

  ask(f'Link note {a} to objective 1');ask(f'Assess note {a} for objective 1: uncertain')
  check(not context(),'uncertain evidence withheld')
  ask(f'Assess note {a} for objective 1: supported');check([x['note_id'] for x in context()]==[a],'owner assessment restores eligibility')
  ask(f'Assess note {a} for objective 1: disputed');check(not context(),'disputed withheld')
  core.edit_note(a,'Cedar engine\nVoltage: 18 V');check(not context(),'edited notes remain excluded')
  check('stale' in ask('Recall unified memory: Cedar engine')['answer'],'stale evidence flagged')
  core.edit_note(r,'',delete=True);check('missing 1' in ask('Recall unified memory: Cedar engine')['answer'],'deleted evidence reference flagged')
  report=ask('Remember lesson: Maple engine bearings need measured lubrication.')
  check('Lesson saved in encrypted note #' in report['answer'],'explicit lesson saved')
  ident=int(report['answer'].split('#')[1].split('.')[0]);again=ask('Remember lesson: Maple engine bearings need measured lubrication.')
  check(again['answer']==report['answer'],'exact lesson deduplication')
  ask('Remember lesson: Maple engine needs regular inspections.')
  check('No labelled-value conflict' in ask('Review memory conflicts: Maple engine')['answer'],'different lessons are not conflicting headings')
  with sqlite3.connect(core.DB) as c:raw=c.execute('SELECT body FROM notes WHERE id=?',(ident,)).fetchone()[0]
  check(raw.startswith(core.ENC_MAGIC) and b'Maple engine' not in raw,'encrypted at rest')
  check('error' in ask('Remember lesson: ghp_abcdefghijklmnop'),'credential lesson rejected')
  check('error' in ask('Recall unified memory:') and 'error' in ask('Remember lesson: invalid\nlesson'),'malformed reserved commands remain local')
  java=(root/'app/src/main/java/org/genesis/preview/MainActivity.java').read_text()
  route=java.split('private void sendChat()',1)[1].split('private boolean repositoryChat',1)[0]
  check('||repositoryChat(text)){if(voiceTurns.thinking())stopSpeech();return;}' in route and route.index('||repositoryChat(text)')<route.index('final boolean freeAutomatic') and 'Unified memory commands must not reach' in java and 'if(LocalMemoryRoute.matches(text))' in java and '(?sU)' not in java,'explicit online modes intercept memory commands (structural check)')
  maint.append(core,'audit','attention','timeout',10,3)
  check('3/10 response signals' in ask('Recall unified memory: development performance')['answer'],'actual maintenance evidence')
  call('record_chat',text='Recall unified memory: Cedar engine',answer='PRIVATE unified report fixture',kind='tool',tool_origin=m.ORIGIN)
  check('PRIVATE unified report fixture' not in json.dumps(call('native_context',text='Cedar engine')),'unified reports excluded from model context')
  call('suspend');check('error' in ask('Memory overview'),'suspend denies local review')
  check(call('unlock',password=pw)['unlocked'],'reopen')
  check('Maple engine bearings' in ask('Recall unified memory: Maple engine')['answer'],'lesson survives session restart')
  check(not call('native_context',text='Maple engine',recall_owner_notes=True).get('owner_note_context'),'session revokes recall')
  check('Memory overview' not in ask('Recall unified memory: Cedar engine')['answer'],'no invented matches')
print(n,'unified memory checks passed')

# Exercise the exact pure-Java routing class used by MainActivity in the required host suite.
import subprocess
with tempfile.TemporaryDirectory() as classes:
    subprocess.run(['javac','-d',classes,str(root/'app/src/main/java/org/genesis/preview/LocalMemoryRoute.java'),str(root/'host-tests/LocalMemoryRouteTest.java')],check=True,timeout=25)
    subprocess.run(['java','-cp',classes,'org.genesis.preview.LocalMemoryRouteTest'],check=True,timeout=10)
