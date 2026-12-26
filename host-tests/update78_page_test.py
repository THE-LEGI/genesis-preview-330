"""Update 78: what her page and the chat ask her core for: which messages wait, whether her own conversation is the open one, and the programs on her shelf. Offline, made-up data only."""
import json, pathlib, sys, tempfile
ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'app/src/main/python')); sys.dont_write_bytecode = True
import native_bridge as b
import native_conversations as conversations, native_shelf as shelf, native_work as work
PW = 'Page-owner-test-7800'
n = 0


def ok(value, label):
    global n
    assert value, label
    n += 1


def call(command, **data):
    return json.loads(b.dispatch(command, json.dumps(data)))


b.configure(tempfile.mkdtemp(prefix='gen78page')); b.set_language('en')
ok('error' in call('programs'), 'locked: nothing'); assert call('create', password=PW, confirm=PW).get('unlocked'); core = b._core

# ---- her messages and the open conversation ---------------------------------------------------------------------------
now = call('work_messages'); ok(now == {'messages': [], 'here': False}, 'nothing written yet, and no conversation of hers')
w = work.Work(core, 1_798_000_000, {'ask': True, 'web': False, 'run': True}, 'made-up model'); work.tell(w, 'result', 'About bridges', 'The Glen Alder bridge is 412 metres long.', why='You gave me this learning goal.'); work.store(core, w.s)
now = call('work_messages'); ok(len(now['messages']) == 1 and now['messages'][0]['kind'] == 'result' and now['here'] is False, 'the message says what it is; another chat is open')
conversations.open_conversation(core, conversations.from_gen(core)); ok(call('work_messages')['here'] is True, 'her own conversation is open and holds it already')
conversations.new(core); ok(call('work_messages')['here'] is False, 'another conversation is open again')

# ---- her programs -----------------------------------------------------------------------------------------------------
spec = {'name': 'Adder', 'description': 'Adds two numbers', 'code': 'function run(input){return 1;}', 'tests': [{'input': '1 2', 'expect': '3'}, {'input': '2 2', 'expect': '4'}]}
kept = shelf.keep(core, 'Add two numbers', spec, 'own'); shown = call('programs')
ok([p['name'] for p in shown['own']] == ['Adder'] and 'code' not in shown['own'][0] and len(shown['starter']) == shelf.count(core)['starter'], 'all programs as a list, without code')
one = call('programs', id=kept); ok(one['code'] == spec['code'] and len(one['tests']) == 2 and one['task'] == 'Add two numbers', 'one program with everything')
ok(call('programs', id=shown['starter'][3]['id'])['code'], 'also one she began with')
ok('error' in call('programs', id=kept, delete=True) and shelf.one(core, kept), 'nothing is deleted without a clear yes')
ok('error' in call('programs', id=-1, delete=True, confirmed=True) and 'error' in call('programs', id='1', delete=True, confirmed=True), 'nothing she began with, and nothing that is not a number')
ok(call('programs', id=kept, delete=True, confirmed=True)['own'] == [] and 'error' in call('programs', id=kept), 'deleted is deleted')
b.set_language('de'); ok(call('programs', id=kept)['error'] == 'Dieses Programm gibt es nicht mehr.', 'the reason in German')
print('PASS update78 page', n, 'checks')
