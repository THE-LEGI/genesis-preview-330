"""Update 31: separate conversations on top of the existing encrypted chat history. Offline fixtures only."""
import json,pathlib,sqlite3,sys,tempfile
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/'app/src/main/python'))
import native_bridge as b,native_conversations as conv
n=0
def ok(value,label):
 global n
 assert value,label
 n+=1;print('PASS '+label,flush=True)
def call(cmd,**data):return json.loads(b.dispatch(cmd,json.dumps(data)))
def chat(q,a='ok'):return call('record_chat',text=q,answer=a,kind='model',model='local')
def history():return [t['question'] for t in b._native_history(50)]  # oldest first

ok(conv._title_from('Hallo GENESIS, wie wird das Wetter morgen in Berlin?')=='Hallo GENESIS, wie wird das Wetter …','title from first words')
ok(conv._title_from('\n\n  **Plan** a trip https://x.y/z')=='Plan a trip','title strips markup and links')
ok(conv._title_from('')=='…','empty title placeholder')

with tempfile.TemporaryDirectory() as d:
 root=pathlib.Path(d);b.configure(root);pw='Owner-conversation-test-3100'
 ok(call('create',password=pw,confirm=pw)['unlocked'],'owner setup')
 # Simulate an Update 30 installation: one running chat with an earlier "new chat" boundary.
 b._conversations_ready=True
 with b._core.db() as c:
  c.execute("DELETE FROM settings WHERE name='active_conversation'")
  for q in ('old one','old two'):c.execute("INSERT INTO history(mode,prompt,answer) VALUES('chat',?,?)",(b._core.compact_text(q),b._core.compact_text('a')))
  boundary=c.execute('SELECT max(id) FROM history').fetchone()[0]
  c.execute("INSERT OR REPLACE INTO settings(name,value) VALUES('conversation_boundary',?)",(str(boundary),))
  c.execute("INSERT INTO history(mode,prompt,answer) VALUES('chat',?,?)",(b._core.compact_text('Current topic question'),b._core.compact_text('a')))
  c.execute("INSERT INTO history(mode,prompt,answer) VALUES('research',?,?)",(b._core.compact_text('research row'),b._core.compact_text('r')))
  c.execute('DELETE FROM chat_turns')
 b._conversations_ready=False
 listing=call('conversations_list')['conversations']
 ok(len(listing)==2,'migration creates earlier and current conversation')
 earlier=[x for x in listing if x['title']=='Frühere Gespräche'][0];current=[x for x in listing if x['active']][0]
 ok(earlier['turns']==2 and current['turns']==1 and current['title'].startswith('Current topic'),'turns split at the old boundary')
 ok(history()==['Current topic question'],'open conversation shows only its turns')
 ok(conv.migrate(b._core,'de') is False,'migration runs only once')
 # New messages belong to the open conversation and keep their order.
 chat('Second question here')
 ok(history()==['Current topic question','Second question here'],'new turn lands in open conversation')
 # Switch to earlier conversation and continue it.
 r=call('conversation_open',id=earlier['id'])
 ok(r['active']==earlier['id'],'open earlier conversation')
 ok(history()==['old one','old two'],'earlier turns visible after switching')
 chat('continuing the old chat')
 ok(history()==['old one','old two','continuing the old chat'],'continue an earlier conversation')
 ctx=call('native_context',text='what did we say?')
 joined=json.dumps(ctx['messages'])
 ok('old two' in joined and 'Second question' not in joined,'model context only from the open conversation')
 # New chat: empty, reused while empty, title from first message.
 call('new_chat',confirmed=True);fresh=b.conversations.active(b._core)
 ok(history()==[],'new chat starts empty')
 call('new_chat',confirmed=True)
 ok(b.conversations.active(b._core)==fresh,'empty new chat is reused instead of piling up')
 ok(all(x['id']!=fresh for x in call('conversations_list')['conversations'] if not x['active']),'empty conversation not listed as separate entry')
 chat('Plan a birthday party for Mia')
 lst=call('conversations_list')['conversations']
 ok([x for x in lst if x['id']==fresh][0]['title']=='Plan a birthday party for Mia','automatic title from first message')
 ok(lst[0]['id']==fresh,'most recent conversation listed first')
 # Rename, pin, ordering.
 call('conversation_rename',id=earlier['id'],title='  Archiv   2025 ')
 call('conversation_pin',id=earlier['id'],pinned=True)
 lst=call('conversations_list')['conversations']
 ok(lst[0]['id']==earlier['id'] and lst[0]['pinned'] and lst[0]['title']=='Archiv 2025','rename and pin; pinned first')
 ok('error' in call('conversation_rename',id=earlier['id'],title='   '),'empty title refused')
 ok('error' in call('conversation_open',id=99999) and 'error' in call('conversation_open',id='1') and 'error' in call('conversation_open',id=0),'invalid ids refused')
 # Titles are sealed on disk.
 raw=sqlite3.connect(str(b._core.DB)).execute('SELECT title FROM conversations').fetchall()
 ok(all(b'Archiv' not in (t[0] if isinstance(t[0],bytes) else str(t[0]).encode()) for t in raw),'titles encrypted at rest')
 # Delete requires confirmation; deleting removes its turns only.
 ok('error' in call('conversation_delete',id=earlier['id']),'delete needs confirmation')
 call('conversation_delete',id=earlier['id'],confirmed=True)
 with b._core.db() as c:
  left=[r[0] for r in c.execute("SELECT prompt FROM history WHERE mode='chat'")]
  research=c.execute("SELECT count(*) FROM history WHERE mode='research'").fetchone()[0]
 ok('old one' not in left and 'continuing the old chat' not in left and 'Plan a birthday party for Mia' in left,'deleted conversation turns removed, others kept')
 ok(research==1,'non-chat history untouched')
 # Deleting the open conversation opens a fresh one.
 active=b.conversations.active(b._core)
 r=call('conversation_delete',id=active,confirmed=True)
 ok(r['active']!=active and history()==[],'deleting open conversation opens a fresh one')
 # Locked app refuses conversation commands.
 call('lock')
 ok('error' in call('conversations_list'),'locked app refuses conversation list')
print(n,'conversation checks passed')
