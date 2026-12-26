"""Update 34: screen notes (cleaned, grouped, deletable), memory copy to another folder, links are kept. Offline only."""
import json,pathlib,sys,tempfile,time
root=pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0,str(root/'app/src/main/python'))
import native_bridge as b,native_screen as s,native_snapshot as snap
n=0
def ok(value,label):
 global n
 assert value,label
 n+=1;print('PASS '+label,flush=True)
def call(cmd,**data):return json.loads(b.dispatch(cmd,json.dumps(data)))
t=s.scrub('How to bake bread at home, a long and friendly guide for beginners.\nPassword: hunter2secret\nYour code is 482913\nPIN 4821\nCard 4111 1111 1111 1111 expires soon\nIBAN DE89 3704 0044 0532 0130 00 bitte merken\napi key sk_live_abcdefghijklmnop1234567890\nWhy a good password matters for everyone who uses the internet today')
ok('bake bread' in t and 'hunter2' not in t and '482913' not in t and '4821' not in t,'credential lines are dropped')
ok('4111' not in t and 'DE89' not in t and 'sk_live' not in t,'card numbers, accounts and keys are removed')
ok('good password matters' in t,'an ordinary sentence about passwords is kept')
ok(s.scrub(None)=='' and len(s.scrub('x'*20000))<=s.MAX_TEXT,'bounded and type-safe')
with tempfile.TemporaryDirectory() as d:
 b.configure(pathlib.Path(d)/'app');pw='Owner-update34-test-3400'
 ok(call('create',password=pw,confirm=pw)['unlocked'],'owner setup')
 now=int(time.time())
 entries=[{'app':'Chrome','time':now,'text':'The red panda lives in the eastern Himalayas and eats mostly bamboo leaves.'},
          {'app':'Chrome','time':now+60,'text':'The red panda lives in the eastern Himalayas and eats mostly bamboo leaves.'},
          {'app':'Chrome','time':now+120,'text':'Login\nPassword: topsecret99'},
          {'app':'Game <script>','time':now,'text':'This entry has an app name that is not allowed and must be ignored.'},
          {'app':'YouTube','time':now,'text':'A video about how volcanoes form, with pictures of lava and ash clouds.'},
          {'app':'Chrome','time':5,'text':'An entry with an impossible time stamp that should be ignored completely.'},'junk']
 r=call('screen_import',entries=entries)
 ok(r.get('entries')==2 and r.get('notes')==2,'duplicates, secrets and malformed entries are not stored')
 ok(call('screen_summary')['notes']==2,'summary counts screen notes')
 found=call('ask',text='Search memory: red panda')
 ok('red panda' in json.dumps(found).lower(),'what she saw can be found in memory')
 ok('topsecret99' not in json.dumps(call('ask',text='Search memory: topsecret99')),'no secret reached memory')
 call('remember',text='The owner likes green tea.')
 ok('error' in call('screen_forget'),'deleting needs confirmation')
 ok(call('screen_forget',confirmed=True)['deleted']==2 and call('screen_summary')['notes']==0,'everything seen can be deleted')
 ok('green tea' in json.dumps(call('ask',text='Search memory: green tea')),'other memories are untouched')
 card=pathlib.Path(d)/'card'/'memory-copies'
 for i in range(4):
  r=call('card_snapshot',folder=str(card));ok('snapshot' in r and r['snapshot']['reason']=='card','memory copy '+str(i+1)+' written');time.sleep(1.1)
 ok(len(list(card.iterdir()))==len(list(card.glob('gen-*.gvault')))==snap.KEEP,'only the newest copies are kept on the card')     # Update 78: copies that open on another phone too
 ok(not list(snap.folder(pathlib.Path(d)/'app').glob('snap-*.gsnap')) or all(m.get('reason')!='card' for m in snap.listing(pathlib.Path(d)/'app')),'copies on the phone are left alone')
 ok(b'red panda' not in b''.join(f.read_bytes() for f in card.glob('*.gvault')) and b'owner_password_hash' not in b''.join(f.read_bytes() for f in card.glob('*.gvault')),'the copy is encrypted')
 ok('error' in call('card_snapshot',folder='relative/path') and 'error' in call('card_snapshot',folder='/a/../b'),'unsafe folders are refused')
 call('lock');ok('error' in call('screen_import',entries=entries) and 'error' in call('card_snapshot',folder=str(card)),'locked: nothing is imported or copied')
bridge=(root/'app/src/main/python/native_bridge.py').read_text(encoding='utf-8')
ok("save=mode in ('learn','read')" in bridge,'a link the owner sends is kept as a note')
print(n,'Update 34 checks passed')
