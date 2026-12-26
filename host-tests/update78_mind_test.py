"""Update 78: her inner state is computed, changes what she does, and never claims more than the numbers say."""
import json, os, random, re, sys, tempfile
ROOT = os.path.join(os.path.dirname(__file__), '..'); sys.path.insert(0, os.path.join(ROOT, 'app', 'src', 'main', 'python'))
n = 0
def ok(c, name):
    global n
    assert c, name
    n += 1
import native_mind as M, native_record as R
source = open(M.__file__, encoding='utf-8').read().split('"""', 2)[2]
for word in ('urllib', 'socket', 'subprocess', 'requests', 'native_feedback', 'rating', 'eval(', 'conscious'):
    ok(word not in source, 'her inner state does not touch: ' + word)
for word in ('lonely', 'einsam', 'afraid', 'scared', 'verliebt', 'missed you', 'vermisst', 'proud', 'stolz', 'happy', 'glücklich'):
    ok(not re.search(r'(?i)\b' + word + r'\b', source), 'no word for a feeling nobody measures: ' + word)

T = 1766700000
def fresh():
    m = {'born': T, 'w': dict(M.WEIGHTS), 'sense': {}, 'seen': {}, 'usual': {}, 'streak': {}, 'fields': {}, 'guess': [0, 0]}
    return m
class NoCore:                                     # for the parts that keep nothing
    rows = []
    def db(self): raise AssertionError('no data expected')

# Her body
m = fresh(); ok(M.sense(None, m, {'battery': 64, 'plugged': False, 'celsius': 31.5, 'free_mb': 2100}, T) == [] and M.fresh_sense(m, T + 60)['battery'] == 64 and M.fresh_sense(m, T + 3600) == {}, 'what she measured counts for a quarter of an hour, then she does not know')
w = M.needs(m, {'open': 0, 'unchecked': 0, 'checked': 0, 'last_new': T - 60}, T); ok(w['energy']['need'] == 0.0 and w['coolness']['need'] == 0.0 and w['room']['need'] == 0.2 and w['curiosity']['need'] < 0.3 and w['finishing']['need'] == 0 and w['certainty']['need'] == 0, 'all is well: ' + str({k: v['need'] for k, v in w.items()}))
M.sense(None, m, {'battery': 24, 'plugged': False, 'celsius': 41, 'free_mb': 600, 'screen_on': True}, T + 1)
w = M.needs(m, {'open': 5, 'due': 1, 'unchecked': 12, 'checked': 3, 'weak': 0.5, 'last_new': T - 86400}, T + 1); ok(w['energy']['need'] == 0.9 and 0.6 < w['coolness']['need'] < 0.8 and w['room']['need'] == 0.95 and w['finishing']['need'] > 0.85 and w['certainty']['need'] >= 0.6 and w['curiosity']['need'] > 0.9, 'needs rise with real numbers: ' + str({k: v['need'] for k, v in w.items()}))
ok(w['energy']['en'] == 'battery 24 %' and w['energy']['de'] == 'Akku 24 %' and w['finishing']['de'] == '5 Dinge offen, 1 bald fällig' and w['certainty']['en'] == '12 of 15 facts not checked yet', 'every need names its number')
M.sense(None, m, {'battery': 24, 'plugged': True, 'celsius': 30}, T + 2); ok(M.needs(m, None, T + 2)['energy']['need'] == 0.27 and 'room' not in M.needs(m, None, T + 2), 'charging calms her; what is not measured is not shown')
ok(M.sense(None, m, {'battery': 'x', 'celsius': 900, 'free_mb': True}, T + 3) == [] and m['sense']['battery'] is None and m['sense']['celsius'] is None and m['sense']['free_mb'] is None, 'nonsense is not taken in')
# The battery falls as usual for days, then suddenly much faster
m = fresh(); t = T; b = 100.0; odd = []
for i in range(14):
    odd += M.sense(None, m, {'battery': b, 'plugged': False}, t); t += 1800; b -= 3
ok(odd == [] and abs(m['usual']['drain'][0] - 6) < 0.6, 'the usual drain: ' + str(m['usual']['drain']))
odd = M.sense(None, m, {'battery': b, 'plugged': False}, t); t += 1800; b -= 15
odd = M.sense(None, m, {'battery': b, 'plugged': False}, t)
ok(len(odd) == 1 and odd[0]['key'] == 'body:drain' and 'by 30 %' in odd[0]['en'] and 'um 30 %' in odd[0]['de'] and odd[0]['level'] >= 0.7, 'she notices when something is unusual: ' + str(odd))

# Attention
kept = []
class Core:
    def __init__(self): self.s = {}
    def setting(self, k, d=''): return self.s.get(k, d)
    def put_setting(self, k, v): self.s[k] = v
real = M.remember; M.remember = lambda core, kind, body, now=None: kept.append((kind, body))
m = fresh(); m['needs'] = {'curiosity': 0.9, 'certainty': 0.2, 'finishing': 0.5}
goal = {'key': 'goal:1', 'en': 'look up how tides work', 'de': 'nachsehen, wie Gezeiten entstehen', 'urgency': 0.5, 'relevance': 1.0, 'drive': 'curiosity', 'novelty': 0.8}
check = {'key': 'check:9', 'en': 'check a fact', 'de': 'einen Fakt prüfen', 'urgency': 0.2, 'relevance': 0.6, 'drive': 'certainty', 'novelty': 0.5}
own = {'key': 'topic', 'en': 'find a topic of my own', 'de': 'ein eigenes Thema suchen', 'urgency': 0.0, 'relevance': 0.4, 'drive': 'curiosity', 'novelty': 1.0}
a = M.choose(None, m, [check, own, goal], T, 0.15); ok(a['key'] == 'goal:1' and m['focus']['why'] == 'relevance' and m['want']['key'] == 'topic', 'the strongest thought wins, the second is what she wants next: ' + str(m['want']))
a = M.choose(None, m, [check, own, goal], T + 5, 0.15); ok(a['key'] == 'topic' and m['guess'] == [1, 1], 'a thought that just won steps back, and she foresaw it: ' + str(m['guess']))
ok(M.choose(None, m, [{**check, 'until': T}], T + 10, 0.15) is None and M.choose(None, m, [], T, 0.15) is None, 'a stale thought cannot win')
a = M.choose(None, m, [goal, {**check, 'must': True}], T + 20, 0.15); ok(a['key'] == 'check:9' and m['focus']['why'] == 'must' and M.why_words(m['focus']) == 'you are waiting for it', 'what the owner waits for comes first')
m2 = fresh(); m2['needs'] = {'certainty': 1.0, 'curiosity': 0.0}
a = M.choose(None, m2, [own, {**check, 'urgency': 0.0, 'relevance': 0.4}], T, 0.15); ok(a['key'] == 'check:9' and m2['focus']['why'] == 'drive' and M.why_words(m2['focus']) == 'my strongest need right now: being sure' and M.why_words(m2['focus'], True) == 'mein stärkstes Bedürfnis gerade: Sicher sein', 'another need, another choice: ' + M.why_words(m2['focus']))
m4 = fresh(); long_one = {**goal, 'key': 'long', 'cost': 1.0}; short_one = {**goal, 'key': 'short', 'relevance': 0.8, 'cost': 0.1}
m4['needs'] = {'curiosity': 0.5, 'energy': 0.0}; full = M.choose(None, m4, [long_one, short_one], T, 0.1)['key']; m5 = fresh(); m5['needs'] = {'curiosity': 0.5, 'energy': 0.8}; low = M.choose(None, m5, [long_one, short_one], T, 0.1)['key']
ok(full == 'long' and low == 'short', 'with a full battery the weightier work wins, with a low one the shorter: ' + full + ', ' + low)
line = M.thought_line(m2); ok(line == 'I turn to this: check a fact. Reason: my strongest need right now: being sure. After that I would like to: find a topic of my own.', 'her line of thought: ' + line)
ok(M.thought_line(m2, True).startswith('Ich wende mich dem zu: einen Fakt prüfen. Grund: mein stärkstes Bedürfnis'), 'also in German')
ok(kept and kept[0][0] == 'focus' and kept[0][1]['lost'][0]['en'] == 'find a topic of my own', 'what lost is kept too')
before = m2['w']['drive']; M.learn(m2, m2['focus'], 1.0); ok(abs(m2['w']['drive'] - before - 0.05) < 1e-9, 'what led to good work counts a little more')
for i in range(500): M.learn(m2, m2['focus'], 1.0)
ok(m2['w']['drive'] == 2.0, 'but never without bound')
random.seed(3); keys = []
m3 = fresh(); m3['needs'] = {'curiosity': 0.6, 'certainty': 0.6, 'finishing': 0.6}
like = [{'key': k, 'en': k, 'de': k, 'urgency': u, 'relevance': 0.6, 'drive': 'curiosity', 'novelty': 0.5} for k, u in (('a', 0.3), ('b', 0.35), ('c', 0.4))]
for i in range(60):
    a = M.choose(None, m3, like, T + i * 300, 0.15); keys.append(a['key'])
ok(all(15 <= keys.count(k) <= 25 for k in 'abc') and not any(x == y for x, y in zip(keys, keys[1:])), 'thoughts of nearly the same strength take turns, she does not think in circles: ' + str({k: keys.count(k) for k in 'abc'}))
ok(m3['guess'][0] >= 50, 'and then she knows well what comes next: ' + str(m3['guess']))
M.remember = real

# Fields
for text, want in (('How do tides form in the ocean?', 'nature'), ('Wie entsteht ein Vulkan?', 'nature'), ('What makes a rocket reach orbit around a planet?', 'space'), ('Wie arbeitet das Gehirn im Schlaf?', 'body'), ('How does a compiler turn a program into code?', 'computers'),
                   ('Primzahlen und ihre Beweise', 'maths'), ('How did the Roman Empire fall?', 'history'), ('Welche Schrift benutzten die Wikinger?', 'language'), ('Something without a field', ''), ('Which art of painting did they use?', 'art'), ('Welche Art von Brücken gibt es?', 'technology')):
    ok(M.field(text) == want, 'field of "' + text + '": ' + M.field(text))
m = fresh()
for i in range(7): M.field_result(m, 'space', 1.0 if i else 0.0)
for i in range(3): M.field_result(m, 'maths', 1.0)
for i in range(8): M.field_result(m, 'history', 0.0)
liked = M.likes(m); ok([x['field'] for x in liked] == ['space'] and liked[0]['good'] == 6 and liked[0]['n'] == 7, 'she likes what bore fruit often enough: ' + str(liked))
rng = random.Random(5); drawn = [M.next_field(m, rng) for _ in range(3000)]
ok(drawn.count('space') > drawn.count('history') * 5 and len(set(drawn)) >= 12, 'her interests follow her results and still leave room for the unknown: space %d, history %d' % (drawn.count('space'), drawn.count('history')))

import native_bridge as b
def call(op, **d): return json.loads(b.dispatch(op, json.dumps(d)))
with tempfile.TemporaryDirectory() as d:
    pw = 'Local-test-owner-4821'; b.configure(d); b.set_language('en')
    ok(call('create', password=pw, confirm=pw)['unlocked'], 'test owner')
    core = b._core
    m = M.load(core); ok(m['w'] == M.WEIGHTS and m['guess'] == [0, 0], 'she starts empty')
    first = M.note_version(core, m, '78.0.0', 'Qwen3 1.7B', T); ok(first['what'] == 'start' and M.note_version(core, m, '78.0.0', 'Qwen3 1.7B', T) is None, 'the first day')
    ok('updated from 78.0.0 to 79.0.0' in M.note_version(core, m, '79.0.0', 'Qwen3 1.7B', T + 10)['en'] and 'another model' in M.note_version(core, m, '79.0.0', 'Qwen3 4B', T + 20)['en'] and M.note_version(core, m, '79.0.0', '', T + 30) is None, 'she notices when she changed')
    M.sense(core, m, {'battery': 64, 'plugged': False, 'celsius': 31.5, 'free_mb': 2100}, T + 40)
    M.needs(m, {'open': 2, 'unchecked': 1, 'checked': 9, 'last_new': T - 30000}, T + 40)
    M.choose(core, m, [goal, check, own], T + 40, 0.15)
    out = M.finished(core, m, 'search', True, 0.6, 60000, ('found how tides work', 'herausgefunden, wie Gezeiten entstehen'), T + 50); ok(out['surprise'] < 0.2 and out['streak'] == 0, 'an expected success does not surprise her')
    word = M.mood(m, False, T + 60); ok(word['key'] == 'content' and word['why_en'] == 'found how tides work', 'content, and she can say why: ' + str(word))
    out = M.finished(core, m, 'program', False, 0.95, 0, ('my program failed its tests', 'mein Programm fiel durch die Tests'), T + 70); ok(out['surprise'] >= 0.7 and M.mood(m, False, T + 80)['key'] == 'surprised', 'an unexpected failure surprises her')
    for i in range(2): M.finished(core, m, 'program', False, 0.4, 0, ('', ''), T + 90 + i)
    ok(M.mood(m, False, T + 9000)['key'] == 'stuck' and '3 tries in a row' in M.mood(m, False, T + 9000)['why_en'], 'she notices when she is stuck: ' + M.mood(m, False, T + 9000)['why_en'])
    M.finished(core, m, 'program', True, 0.4, 0, ('it works now', 'jetzt geht es'), T + 9100); ok(m['streak']['program'] == 0, 'a success ends it')
    M.sense(core, m, {'battery': 21, 'plugged': False, 'celsius': 30}, T + 20000); ok(M.mood(m, False, T + 20000) == {'key': 'tired', 'en': 'Tired', 'de': 'Müde', 'face': 2, 'why_en': 'battery 21 %', 'why_de': 'Akku 21 %'}, 'tired means a number')
    M.sense(core, m, {'battery': 80, 'plugged': False, 'celsius': 41.2}, T + 20100); ok(M.mood(m, False, T + 20100)['key'] == 'hot' and M.mood(m, True, T + 30000)['key'] == 'focused', 'warm, or at work')
    M.think(core, m, M.thought_line(m), M.thought_line(m, True), 'focus', T + 20150)
    M.save(core, m); m = M.load(core)
    page = M.show(core, m, False, False, T + 20200); ok(page['mood']['key'] == 'hot' and page['focus']['text'] == 'look up how tides work' and page['want']['text'] and len(page['needs']) >= 5 and page['thoughts'][0]['text'].startswith('I turn to this') and page['changes'][-1]['text'].startswith('From today on') and page['surprises'][0]['text'] == 'my program failed its tests' and page['days'] == 1, 'her page: ' + json.dumps(page)[:300])
    de = M.show(core, m, False, True, T + 20200); ok(de['mood']['word'] == 'Zu warm' and de['focus']['text'] == 'nachsehen, wie Gezeiten entstehen' and de['focus']['when'] == 'vor 6 Stunden', 'her page in German: ' + de['focus']['when'])
    lines = M.facts(core, m, T + 20200); ok(lines[0] == 'My body (the phone): battery 80 %, 41 °C.' and lines[1].startswith('How I am: too warm, because: 41 °C') and len(lines) <= 6, 'the true sentences about herself: ' + str(lines))
    raw = open(core.DB, 'rb').read(); ok(b'tides' not in raw and b'Gezeiten' not in raw, 'her inner log is sealed')
    old = M.LOG_MAX['thought']; M.LOG_MAX['thought'] = 20
    for i in range(90): M.think(core, m, 'thought %d' % i, '', '', T + i)
    ok(20 <= len(M.log(core, 'thought', 500)) <= 71 and M.log(core, 'thought', 1)[0]['en'] == 'thought 89', 'the log stays small'); M.LOG_MAX['thought'] = old
    M.clear(core); a, b = 'I turn to this: bridges. Reason: you gave it to me.', 'I turn to this: tides. Reason: I had already started it.'
    for i, (x, kind) in enumerate([(a, 'focus'), (b, 'focus'), (a.replace('you gave it to me', 'I had already started it'), 'focus'), (b, 'focus'), ('Found out who checks bridges.', 'search'), (a, 'focus'), (b, 'focus'), (a, 'focus')]): M.think(core, m, x, x.replace('I turn to this', 'Ich wende mich dem zu').replace('Reason', 'Grund'), kind, T + i)
    said = [x['text'] for x in M.lines(core, 12, False, T + 20)]
    ok([x.split(' Reason')[0] for x in said] == ['I turn to this: bridges.', 'I turn to this: tides.', 'Found out who checks bridges.', 'I turn to this: tides.', 'I turn to this: bridges.'], 'going back and forth between two things is told once: ' + str(said))
    ok(len(M.lines(core, 2, True, T + 20)) == 2 and M.lines(core, 12, True, T + 20)[0]['text'].startswith('Ich wende mich dem zu: bridges.') and len(M.lines(core, 12, True, T + 20)) == 5 and {'id', 'text', 'kind', 't', 'when'} == set(M.lines(core, 1)[0]), 'the same in German, as many as asked for')
    M.clear(core); ok(M.log(core, 'thought') == [] and M.load(core)['guess'] == [0, 0] and 'focus' not in M.load(core), 'the owner can delete all of it')
# ---- how sure she is of an answer: numbers of real answers of the 1.7B from the measurement
good = [-0.03, 0.2, -0.4, 4.0, 9, -0.03, -0.4, 9]; weak = [-0.4, 1.8, -2.9, 0.3, 40, -0.45, -2.6, 12]
ok(M.chance(good, 'Qwen3-1.7B-Q8_0.gguf', 'Who painted it?') > 0.8 > 0.4 > M.chance(weak, 'Qwen3-1.7B-Q8_0.gguf'), 'sure and unsure answers get different chances')
ok(M.chance(good, 'Qwen3-4B-Q4_K_M.gguf') > M.chance(good, 'Qwen3-1.7B') and M.chance(good, '', 'Wer hat es gemalt?') < M.chance(good, '', 'Who painted it?'), 'the larger model is right more often, German answers less often')
ok(M.chance(None) is None and M.chance([1, 2]) is None and M.chance([float('nan')] * 8) is None and M.chance(good[:5]) is not None and not M.doubtful('Who painted it?', None), 'without numbers she claims nothing')
for q in ('Who painted the Mona Lisa?', 'Can you tell me when the wall fell?', 'Kannst du mir sagen, wer die Zauberflöte komponiert hat?', 'Wie viele Planeten gibt es?', 'What is the capital of Peru?'): ok(M.about_fact(q), 'a question about a fact: ' + q)
for q in ('How are you?', 'What should I cook?', 'Write a poem about rain', 'Was ist dein Ziel?', 'Which film is best?', 'hello'): ok(not M.about_fact(q), 'no question about a fact: ' + q)
ok(M.doubtful('Who composed the Magic Flute?', weak) and not M.doubtful('Who composed the Magic Flute?', good) and M.doubtful('What is the dose of ibuprofen for a child?', good) and not M.doubtful('Write a poem about rain', weak), 'she looks up what she is unsure of, and medicine always')
print('PASS update78 mind %d checks' % n)
