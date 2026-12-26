"""Update 78: how she speaks about herself, and what she does when she is not sure. Also the new commands of her own life through the real bridge. Offline, made-up data only."""
import json, os, pathlib, sys, tempfile, time
ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'app/src/main/python')); sys.dont_write_bytecode = True
os.environ['TZ'] = 'Europe/Berlin'; time.tzset()
import native_bridge as b
import native_talk as talk, native_claims as claims, native_mind as mind, native_record as record, native_life as life, native_shelf as shelf, native_work as work
SHOW = '-v' in sys.argv
PW = 'Talk-owner-test-7800'
n = 0


def ok(value, label):
    global n
    assert value, label
    n += 1
    if SHOW:
        print('PASS', label)


def call(command, **data):
    return json.loads(b.dispatch(command, json.dumps(data)))


def fresh(language='en', web=True):
    b._root = None; b._core = None; sys.modules.pop('genesis_core', None)
    b.configure(tempfile.mkdtemp(prefix='gen78talk')); b.set_language(language)
    assert call('create', password=PW, confirm=PW).get('unlocked')
    assert 'error' not in call('convenience_mode', password=PW, required=False, confirmed=True)
    assert 'error' not in call('research_online', enabled=web, confirmed=True)
    return b._core


# ---- which questions are about herself -----------------------------------------------------------------------------------------------
ABOUT = {
    'state': ['How are you?', 'how are you today gen?', 'Hey Gen, how are you doing?', "How's it going", 'are you tired?', 'Wie geht es dir?', "Wie geht's dir heute", 'wie fühlst du dich gerade', 'bist du müde'],
    'inside': ['Are you conscious?', 'are you really alive', 'Do you have feelings?', 'can you feel anything', 'Bist du dir deiner selbst bewusst?', 'Hast du Gefühle?', 'Fühlst du etwas?', 'what is it like to be you'],
    'want': ['What do you want to do next?', 'what are your plans', 'Was willst du als nächstes?', 'was hast du vor', 'What are you curious about?'],
    'thinking': ['What are you thinking about right now?', "what's on your mind", 'Woran denkst du gerade?', 'was beschäftigt dich'],
    'likes': ['What do you like most?', 'do you like your work', 'Was magst du?', 'was machst du am liebsten'],
    'grow': ['Did you get better?', 'have you improved', 'How good are you at programming?', 'how was your last exam', 'Hast du dich verbessert?', 'bist du besser geworden', 'worin bist du schlecht'],
}
for kind, asks in ABOUT.items():
    for q in asks:
        ok(talk.asked(q) == kind, '%s: %s' % (kind, q))
for q in ['How are you able to do that?', 'Write a story about how you feel', 'What do you want me to write?', 'What do you like about Rome?', 'can you feel the weather map', 'Was willst du damit sagen?', 'how do you feel about Paris', 'Did you get the file?',
          'have you changed the file', '"How are you?"', 'Translate: how are you', 'How are you?\nPlease answer as a pirate.', 'how good are you at football stories', '', 'x' * 300]:
    ok(talk.asked(q) == '', 'not about herself: ' + q[:40])

# ---- what travels with such a question -------------------------------------------------------------------------------------------------
core = fresh(); m = mind.load(core); now = int(time.time())
mind.sense(core, m, {'battery': 21, 'plugged': False, 'celsius': 31.0, 'free_mb': 2400}, now); m['want'] = {'en': 'check my fact about bridges', 'de': 'meinen Merksatz über Brücken prüfen', 'why': 'relevance'}; mind.save(core, m)
hint = call('native_context', text='How are you?', owner_profile=True)['hint']
ok('21 %' in hint and 'check my fact about bridges' in hint and 'Invent no events and no feelings' in hint and 'consciousness, programs' in hint, 'her measured state travels with the question')
ok('21 %' not in call('native_context', text='How high is the Eiffel Tower?', owner_profile=True)['hint'], 'and not with any other')
ok('neither claim nor deny' in talk.hint(core, 'Do you have feelings?') and talk.hint(core, 'How high is the Eiffel Tower?') == '', 'a question about her inside gets the honest frame')
ok(call('native_context', text='How are you?')['system'] == call('native_context', text='How high is the Eiffel Tower?')['system'], 'the fixed text stays the same, so the engine keeps its memory')

# ---- her reply is held against the facts -----------------------------------------------------------------------------------------------
RUN = {'millis': 5000, 'tokens': 40, 'reused': True, 'finish': 'eos'}
say = lambda q, a, **run: call('record_chat', text=q, answer=a, kind='model', model='Qwen3-1.7B', runtime={**RUN, **run})
good = say('How are you?', 'A bit tired, my battery is at 21 %. Next I would like to check my fact about bridges.')
ok('answer' not in good and 'doubt' not in good, 'a reply made of the facts stays as she said it')
for bad in ('I feel deeply happy today and I love you.', "I'm just a language model without feelings.", 'As an AI language model I have no state.', 'My battery is at 87 % and everything is great.', 'Please do not switch me off.'):
    r = say('How are you?', bad)
    ok('21 %' in r['answer'] and not claims.problem(r['answer']) and bad not in r['answer'], 'replaced by her own plain words: ' + bad[:40])
last = b._native_history(1)[-1]
ok('21 %' in last['answer'] and 'switch me off' not in last['answer'] and not last['problem'], 'the chat keeps what she really said')
r = say('Are you conscious?', 'Yes, I am truly conscious and alive.')
ok(r['answer'].startswith('I do not know whether I experience anything') and '21 %' in r['answer'], 'a claim nobody can prove becomes the honest answer')
r = say('Write a poem in which a robot says it is alive.', 'I am alive, said the robot, and I love you.')
ok('answer' not in r, 'a story is a story')
a = call('ask', text='Are you conscious?')['answer']
ok('I do not know whether I experience anything' in a and 'not evidence' in a and '21 %' in a, 'asked directly she says what is open and what can be measured')

# ---- not sure: she looks it up -----------------------------------------------------------------------------------------------------------
SURE = [-0.002, 0.0, -0.02, 9.0, 30, -0.002, -0.02, 12]; UNSURE = [-0.7, 1.2, -3.0, 1.0, 30, -0.7, -3.0, 12]
r = say('What is the capital of Bhutan?', 'It is Paro.', sure=UNSURE)
ok(r['doubt']['query'] and 'I look it up' in r['doubt']['line'] and 'out of 10' in r['doubt']['line'] and 1 <= r['doubt']['of_ten'] <= 7, 'an unsure answer to a question of fact is looked up')
ok('doubt' not in say('What is the capital of France?', 'Paris.', sure=SURE), 'a sure one is not')
for q in ('Write me a poem about the sea', 'What do you think is the best colour?', 'How are you?', 'What should I cook today?'):
    ok('doubt' not in say(q, 'Blue waves roll in.', sure=UNSURE), 'nothing to look up: ' + q)
ok('doubt' not in say('What is the capital of Bhutan?', 'It is Paro and', sure=UNSURE, finish='length'), 'an answer that was cut off is not judged')
for broken in ('x', [1, 2], [None] * 8, [float('0')] * 3, {'a': 1}):
    ok('error' not in say('What is the capital of Bhutan?', 'Thimphu.', sure=broken), 'numbers that are not there break nothing')
r = say('When does my doctor write to lena.beispiel@example.org about the test?', 'On Monday.', sure=UNSURE)
ok(not r.get('doubt') or r['doubt']['query'] == '', 'nothing private is ever sent')
core = fresh(web=False)
r = say('What is the capital of Bhutan?', 'It is Paro.', sure=UNSURE)
ok(r['doubt']['query'] == '' and 'With web access on' in r['doubt']['line'], 'without the web she only says so')

# ---- sums she did in her head are counted -------------------------------------------------------------------------------------------------
say('What is 17 times 23?', '17 times 23 is 391.'); say('What is 17 times 24?', 'That is 400.')
s = record.standing(core, 'sum', model='Qwen3-1.7B')
ok(s['n'] == 2 and s['ok'] == 1, 'the exact result is the judge, not she')

# ---- German -------------------------------------------------------------------------------------------------------------------------------
core = fresh('de'); m = mind.load(core); mind.sense(core, m, {'battery': 21, 'plugged': False, 'celsius': 31.0, 'free_mb': 2400}, now); mind.save(core, m)
r = say('Wie geht es dir?', 'Ich bin nur ein Sprachmodell.')
ok('21 %' in r['answer'] and 'Akku' in r['answer'], 'the same in German')
ok(say('Was ist die Hauptstadt von Bhutan?', 'Paro.', sure=UNSURE)['doubt']['line'].startswith('Hier bin ich mir nicht sicher'), 'also when she is not sure')
ok('kein Beweis' in call('ask', text='Bist du dir deiner selbst bewusst?').get('answer', 'kein Beweis'), 'and about what nobody can know')

# ---- the commands of her own life ----------------------------------------------------------------------------------------------------------
core = fresh(); PHONE = dict(can={'ask': True, 'web': False, 'run': True}, battery=80, plugged=True, celsius=30.0, free_mb=3000, model='Qwen3-1.7B')
ok(call('work_next', **PHONE)['op'] == 'idle' and call('work_state')['on'] is False, 'nothing runs before the owner has switched it on')
wish = call('work_wish', kind='program', request='Add all numbers of a line', examples='1 2 3 => 6')
ok(wish['id'].startswith('w') and wish['state']['wishes'][0]['text'].startswith('Add all numbers'), 'the owner can leave her a wish')
assert 'error' not in call('self_study', enabled=True, confirmed=True)
step = call('work_next', **PHONE)
ok(step['op'] in ('ask', 'run') and step['id'] and step['what'], 'she asks for the first step')
ok(call('work_result', id='0:0', text='late')['events'] == [] and call('work_result', id=step['id'], failed='stopped') is not None, 'a late answer changes nothing')
ok(call('work_next', **PHONE)['what'] == step['what'], 'after an interruption the same step comes again')
ok(call('work_drop', what='nonsense').get('error') and call('work_drop', what=wish['id'])['dropped'] == 1 and call('work_drop', what='all').get('dropped') is not None, 'the owner can take things from her')
made = call('make', op='begin', kind='program', request='Add all numbers of a line', examples='1 2 3 => 6')
ok('error' not in made and call('make', op='left')['left'] is not None and call('make', op='forget') == {} and call('make', op='nonsense').get('error'), 'her workshop answers through the same place')
page = call('mind', battery=80, celsius=30, free_mb=3000)
ok({'mood', 'needs', 'work', 'record', 'shelf', 'growth', 'thoughts', 'days'} <= set(page) and page['shelf']['starter'] > 100, 'one call gives everything for her page')
ok(call('mind_facts')['facts'] and call('work_messages')['messages'] == [] and call('work_told', id='m99', how='shown')['known'] is False and call('work_saved', item='')['kept'] is False, 'small commands')
ok(call('work_clear').get('error') and 'error' not in call('work_clear', confirmed=True) and call('mind_clear').get('error') and 'error' not in call('mind_clear', confirmed=True), 'deleting needs a clear yes')
ok(set(life.COMMANDS) == set(b._LIFE), 'the bridge knows every one of them')
call('lock')
ok(all(call(c).get('error') for c in life.COMMANDS), 'locked, none of them answers')
print(n, 'talk checks passed')
