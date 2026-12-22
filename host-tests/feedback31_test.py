"""Update 31: answer ratings, learned style guidance and related earlier conversations. Offline fixtures only."""
import json,pathlib,sys,tempfile
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/'app/src/main/python'))
import native_bridge as b,native_feedback as fb
n=0
def ok(value,label):
 global n
 assert value,label
 n+=1;print('PASS '+label,flush=True)
def call(cmd,**data):return json.loads(b.dispatch(cmd,json.dumps(data)))
def chat(q,a='ok'):return call('record_chat',text=q,answer=a,kind='model',model='local')
def turns():return b._native_history(50)

with tempfile.TemporaryDirectory() as d:
 root=pathlib.Path(d);b.configure(root);pw='Owner-feedback-test-3100'
 ok(call('create',password=pw,confirm=pw)['unlocked'],'owner setup')
 s=call('feedback_summary',language='de')
 ok(s['up']==0 and s['down']==0 and 'Noch keine Bewertungen' in s['text'] and s['recall'] is True,'empty summary in German, recall on by default')
 chat('Erkläre mir bitte Photosynthese bei Pflanzen','Pflanzen wandeln Licht in Zucker um.')
 t=turns()[-1]
 r=call('answer_rate',id=t['id'],rating=1)
 ok(r['reason']=='good','thumbs up defaults to good')
 ok(turns()[-1]['rating']==1,'rating shown in history')
 ok(call('answer_rate',id=t['id'],rating=0)['rating']==0 and 'rating' not in turns()[-1],'rating can be removed')
 ok('error' in call('answer_rate',id=t['id'],rating=1,reason='too_long'),'invalid reason for thumbs up refused')
 ok('error' in call('answer_rate',id=t['id'],rating=2),'invalid rating refused')
 ok('error' in call('answer_rate',id=999999,rating=1),'unknown answer refused')
 ok('error' in call('answer_rate',id='1',rating=1),'non-integer id refused')
 # Wrong answer: excluded from context, reversible.
 call('answer_rate',id=t['id'],rating=-1,reason='wrong')
 ok(turns()[-1]['problem']==fb.WRONG_MARK,'wrong answer marked')
 ctx=call('native_context',text='und weiter?')
 ok('Licht in Zucker' not in json.dumps(ctx['messages']),'wrong answer no longer used as context')
 call('answer_rate',id=t['id'],rating=1)
 ok(turns()[-1]['problem']=='','changing the rating removes the wrong mark')
 # Update 57: ratings never become style guidance, however often they repeat (the owner's rule).
 ids=[]
 for i in range(4):
  chat('Frage Nummer %d zu Planeten'%i,'Antwort %d'%i);ids.append(turns()[-1]['id'])
 call('answer_rate',id=ids[0],rating=-1,reason='too_long')
 ok(fb.guidance(b._core)==[],'one rating is not yet a preference')
 call('answer_rate',id=ids[1],rating=-1,reason='too_long')
 ok(fb.guidance(b._core)==[],'two ratings are still no guidance')
 call('answer_rate',id=ids[2],rating=-1,reason='too_short')
 ok(fb.guidance(b._core)==[],'opposite feedback cancels the preference')
 call('answer_rate',id=ids[3],rating=-1,reason='too_long');call('answer_rate',id=ids[2],rating=-1,reason='too_long')
 ctx=call('native_context',text='Wie groß ist Jupiter?',owner_profile=True)
 ok('owner_style' not in ctx and fb.style_context(b._core)=='','ratings shape no answer style')
 ok('owner_style' not in call('native_context',text='Wie groß ist Jupiter?'),'style only when the caller asks for owner context')
 s=call('feedback_summary',language='de')
 ok(s['down']==4 and s['rules']==[] and 'Bewertungen ändern nie, wie ich schreibe' in s['text'],'German summary counts ratings and says they change nothing')
 ok('Ratings never change how I write' in call('feedback_summary',language='en')['text'],'English summary')
 ok('error' in call('feedback_reset'),'reset needs confirmation')
 call('feedback_reset',confirmed=True)
 ok(fb.guidance(b._core)==[] and all('rating' not in x for x in turns()),'reset removes all ratings')
 # Related earlier conversations.
 chat('Wie pflege ich meine Monstera Pflanze im Winter richtig?','Weniger gießen, hell stellen, nicht düngen.')
 call('new_chat',confirmed=True)
 chat('Hallo','Hallo!')
 ctx=call('native_context',text='Meine Monstera Pflanze bekommt gelbe Blätter im Winter',owner_profile=True)
 ok('Weniger gießen' in ctx.get('related','') and 'Monstera' in ctx['related'],'related earlier conversation found')
 ok('Weniger gießen' not in json.dumps(ctx['messages']),'earlier chat is reference data, not conversation history')
 ok('related' not in call('native_context',text='Erzähl einen Witz über Katzen',owner_profile=True),'unrelated question gets no excerpt')
 ok('related' not in call('native_context',text='Monstera',owner_profile=True),'single word is not enough evidence')
 same=call('native_context',text='Wie pflege ich die Monstera Pflanze im Winter?',owner_profile=True)
 ok(same.get('related'),'match across conversations')
 # Wrong-marked earlier answers are never recalled.
 old=[x for x in b._core.db().execute("SELECT id FROM history WHERE mode='chat' ORDER BY id")][-2][0]
 call('answer_rate',id=old,rating=-1,reason='wrong')
 ok('related' not in call('native_context',text='Monstera Pflanze im Winter pflegen',owner_profile=True),'wrong answers are not recalled')
 call('answer_rate',id=old,rating=0)
 ok(call('recall_conversations_setting',enabled=False)['recall'] is False,'recall can be switched off')
 ok('related' not in call('native_context',text='Monstera Pflanze im Winter pflegen',owner_profile=True),'switched off: no excerpt')
 ok('error' in call('recall_conversations_setting',enabled='yes'),'setting needs a boolean')
 call('recall_conversations_setting',enabled=True)
 # Private words never travel as excerpts.
 chat('Mein Passwort für das Monstera Forum im Winter lautet geheim','Notiert.')
 call('new_chat',confirmed=True);chat('x','y')
 ctx=call('native_context',text='Monstera Forum im Winter',owner_profile=True)
 ok('geheim' not in ctx.get('related',''),'private turns are never recalled')
 # Deleting a conversation deletes its ratings.
 lst=call('conversations_list')['conversations']
 before=b._core.db().execute('SELECT count(*) FROM answer_feedback31').fetchone()[0]
 tid=turns()[-1]['id'];call('answer_rate',id=tid,rating=1)
 cur=[x for x in lst if x['active']][0]
 call('new_chat',confirmed=True);call('conversation_delete',id=cur['id'],confirmed=True)
 ok(b._core.db().execute('SELECT count(*) FROM answer_feedback31 WHERE turn_id=?',(tid,)).fetchone()[0]==0,'ratings disappear with their chat')
print(f'{n} checks passed')
