"""Update 78: how she gets better, on a made-up phone with a made-up model whose skill is known. Offline, made-up data only.

The model answers right with a certain chance that depends on how it is asked. So the test knows which change really helps, and can see whether she
finds it, keeps it, takes a bad one back, and never sees what the hidden tasks were."""
import json, os, pathlib, random, re, sys, tempfile, time
ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'app/src/main/python')); sys.dont_write_bytecode = True
os.environ['TZ'] = 'Europe/Berlin'; time.tzset()
import native_bridge as b
import native_work as work, native_growth as growth, native_mind as mind, native_record as record, native_research as research, native_drive as drive, native_diary as diary, native_self as selfpage
import native_reading as reading, native_tasks as tasks, native_shelf as shelf, native_maker as maker, native_making as making
SHOW = '-v' in sys.argv
PW = 'Growth-owner-test-7800'
n = 0


def ok(value, label):
    global n
    assert value, label
    n += 1
    if SHOW:
        print('PASS', label)


def call(command, **data):
    return json.loads(b.dispatch(command, json.dumps(data)))


def fresh(language='en'):
    b._root = None; b._core = None; sys.modules.pop('genesis_core', None)
    b.configure(tempfile.mkdtemp(prefix='gen78grow')); b.set_language(language)
    assert call('create', password=PW, confirm=PW).get('unlocked')
    assert 'error' not in call('convenience_mode', password=PW, required=False, confirmed=True)
    assert 'error' not in call('self_study', enabled=True, confirmed=True)
    core = b._core
    for name in ('projects', 'ideas'):
        drive.switch(core, name, False)
    for name in ('topics', 'page'):
        selfpage.switch(core, name, False)
    return core


class Phone:
    """Carries out her steps. chance(prompt, name) is the chance that the made-up model answers right."""

    def __init__(self, core, chance, model='Qwen3-1.7B', can=('ask',), t=None):
        self.core = core; self.chance = chance; self.model = model; self.can = {k: k in can for k in ('ask', 'web', 'run')}; self.now = t or int(time.time())
        self.events = []; self.messages = []; self.asked = 0; self.ran = 0; self.steps = []; self.stop_at = set(); self.advice = 'ADVICE: Read the whole input before you decide what the task wants from you.'; self.plugged = True

    def cur(self, family):
        return growth.load(self.core)['models'][self.model][family]['cur']

    def think(self, step):
        p = step['prompt']
        if 'ADVICE: the sentence' in p:
            return self.advice
        if 'numbered web pages' in p:
            cur = self.cur('read'); t = reading.by_name(cur['name'])
            good = random.Random('%s|%d' % (cur['name'], step['seed'])).random() < self.chance(p, cur['name'])
            said = t['expect'] if t['which'] else 'It is %s.' % t['expect'] if t['expect'] else 'The pages do not say it.'
            wrong = t['traps'][0] if t['which'] else 'It is %s.' % t['traps'][0]
            return (said if good else wrong) + ' [1]'
        if 'Answer: ' in p and 'NAME:' not in p:
            return 'Reason: the first one fits.\nAnswer: A'
        cur = self.cur('program'); t = tasks.task(cur['name'])
        good = random.Random('%s|%d' % (cur['name'], step['seed'])).random() < self.chance(p, cur['name'])
        table = {x[0]: (x[1] if good or i == 0 else x[1] + '9') for i, x in enumerate(t[2])}      # a wrong program still passes the example it was shown and its own tests
        line = lambda x: x.replace('\n', '\\n')
        return ('NAME: Test program\nABOUT: solves the task\n```js\nfunction run(input) {\n  // TABLE %s\n  return String(input).trim();\n}\n```\nTESTS:\n%s\nEND'
                % (json.dumps(table, ensure_ascii=False), '\n'.join('%s => %s' % (line(i), line(o)) for i, o in list(table.items())[:3])))

    def step(self, web=False):
        self.now += 60
        a = work.next_step(self.core, {'can': self.can, 'plugged': self.plugged, 'battery': 90, 'celsius': 30, 'free_mb': 3000}, self.now, self.model)
        self.take(a)
        if a['op'] == 'idle':
            self.now += a['wait_ms'] // 1000
            return a
        self.steps.append(a)
        if len(self.steps) in self.stop_at:
            self.take(work.result(self.core, {'id': a['id'], 'failed': 'stopped'}, self.now, self.model)); return a
        out = {'id': a['id'], 'millis': 20000}
        if a['op'] == 'ask':
            self.asked += 1; out.update(text=self.think(a), tokens=100, finish='eos')
        else:
            self.ran += 1; m = re.search(r'// TABLE (\{.*\})', a['html']); table = json.loads(m.group(1)) if m else {}
            out['outputs'] = [[i, 'ok', table[i]] if i in table else [i, 'error', 'not known'] for i in a['inputs']]
        self.take(work.result(self.core, out, self.now, self.model))
        return a

    def take(self, answer):
        for e in answer.get('events', []):
            self.events.append(e)
            if e.get('message'):
                self.messages.append(e['message'])

    def live(self, steps, until=None):
        for _ in range(steps):
            self.step()
            if until and until():
                return True
        return not until


# ---- the rule of the test ---------------------------------------------------------------------------------------------------------
ok(growth.verdict('gate', 5, 0, 5) == '' and growth.verdict('gate', 6, 0, 6) == 'keep' and growth.verdict('gate', 6, 0, 6, 20.0) == '' and growth.verdict('gate', 8, 0, 8, 20.0) == 'keep', 'six tasks only the new way solves are enough for a number, eight for a sentence in every prompt')
ok(growth.verdict('gate', 0, 4, 4) == 'drop' and growth.verdict('gate', 1, 4, 30) == '' and growth.verdict('gate', 0, 0, 60) == 'drop' and growth.verdict('gate', 0, 0, 55) == 'drop' and growth.verdict('gate', 0, 0, 50) == '', 'a change that falls behind, brings nothing or can no longer win is dropped at once')
ok(growth.verdict('screen', 0, 0, 9) == '' and growth.verdict('screen', 1, 0, 10) == 'next' and growth.verdict('screen', 1, 1, 10) == 'drop' and growth.verdict('screen', 0, 2, 9) == 'drop', 'only what wins the ten practice tasks goes to the hidden ones')
ok(growth.verdict('watch', 0, 3, 3) == 'back' and growth.verdict('watch', 3, 2, 40) == 'good' and growth.verdict('watch', 2, 2, 40) == 'back' and growth.verdict('watch', 2, 2, 39) == '', 'a kept change has to be ahead at the end of its probation')
ok([w for w in range(5, 17) for l in range(8) if growth.proven(w, l) and not (w - 1 < 5 or not growth.proven(w - 1, l) or True)] == [] and growth.proven(5, 0) and not growth.proven(4, 0) and not growth.proven(6, 1) and growth.proven(7, 1) and growth.proven(16, 7) and not growth.proven(15, 7) and not growth.proven(20, 12) and growth.proven(30, 12), 'nobody says "better" before it is proven')


def many(p_old, p_new, runs=1500, need=10.0, seed=3):
    r = random.Random(seed); kept = 0
    for _ in range(runs):
        w = l = i = 0; v = ''
        while not v:
            i += 1; u = r.random(); x = u < p_old; y = (u if r.random() < 0.6 else r.random()) < p_new; w += y and not x; l += x and not y; v = growth.verdict('gate', w, l, i, need)
        kept += v == 'keep'
    return kept / runs


ok(many(0.5, 0.5) <= 0.05 and many(0.8, 0.8) <= 0.05 and many(0.5, 0.5, need=20.0) <= 0.03, 'a change that does nothing hardly ever passes the hidden tasks')
ok(many(0.5, 0.8) >= 0.95 and many(0.5, 0.65) >= 0.5, 'a real improvement does')
ok(all(F.judge_sound() for F in growth.FAMILIES.values()), 'both judges tell twenty right and twenty wrong answers apart')
ok(all(t[0] == tasks.task(t[0])[0] for t in tasks.practice() + tasks.gate() + tasks.exam()) and not {t[0] for t in tasks.practice()} & {t[0] for t in tasks.gate() + tasks.exam()}, 'practice, hidden and exam tasks never overlap')

# ---- a whole life with one good change ---------------------------------------------------------------------------------------------
core = fresh(); better = lambda p, name: 0.9 if 'The question again:' in p else 0.45
ph = Phone(core, better); one = lambda: growth.family(growth.load(core), ph.model, 'read')
ok(ph.live(400, lambda: bool(one()['exams'])), 'after her first practice she takes the first exam')
first = one()['exams'][0]
ok(first['word'] == 'first' and first['n'] == 60 and 15 <= first['now'] <= 38 and any('starting point' in m['text'] for m in ph.messages), 'the first exam is her starting point, and she says so')
ok(ph.live(4000, lambda: one()['now'].get('again') is True), 'she finds the change that helps and keeps it')
ok(growth.recipe(core, 'read', ph.model) == {'again': True} and growth.recipe(core, 'read') == {'again': True} and growth.recipe(core, 'app') == {}, 'everything that reads pages now works that way')
ok(any('better way of working' in m['title'] for m in ph.messages) and one()['watch'], 'she tells the owner and goes on checking it')
ok(ph.live(3000, lambda: bool(one()['kept'])) and one()['good'] == {'again': True} and one()['watch'] is None, 'it passes the probation on forty other tasks')
before = dict(one()['now']); ph.live(2500); now = one()
ok(now['now'].get('again') is True, 'later trials do not throw the good change away')
rows = growth.log_rows(core); trials = [r for r in rows if r['stage'] in ('screen', 'gate')]
ok(len(trials) >= 5 and sum(r['decision'] == 'keep' for r in trials) <= 2 and all(r['before'] is not None for r in trials), 'every trial stands in the log, most changes are dropped')
ok(growth.log_sound(core), 'the log is whole')
ph.now += 31 * 86400
ok(ph.live(600, lambda: len(one()['exams']) == 2), 'a month later she takes the next exam')
second = one()['exams'][-1]
ok(second['word'] == 'better' and second['now'] > second['start'] and any('proven progress' in m['text'] for m in ph.messages), 'against her first day the progress is proven')
page = call('growth')
ok('error' not in page and [f['key'] for f in page['families']] == ['program', 'read'] and page['families'][1]['kept'][0]['text'].startswith('reading the question once more') and page['families'][1]['exams'][0]['word'] == 'better', 'her page shows what was kept and how the exams went')
ok(call('mind')['growth']['families'][1]['version'] == one()['v'], 'the page "Gen" carries the same')

# nothing of the hidden tasks comes back to her or to the owner
hidden = [reading.task(i) for i in range(reading.GATE, reading.GATE + growth.load(core)['next'].get(str(reading.GATE), 0))]
seen = json.dumps([one()['faults'], growth.log_rows(core), [e['text'] for e in ph.events], [m['text'] for m in ph.messages], [e['what'] for e in diary.entries(core, 0, (), 5000)], record.rows(core, limit=4000)], ensure_ascii=False)
practised = {reading.task(i)['question'] for i in range(growth.load(core)['next'].get('0', 0))}      # invented names can come up twice, with other figures
ok(len(hidden) >= 30 and not any(t['question'] in seen for t in hidden if t['question'] not in practised), 'no hidden task ever shows up in what she keeps')
ok(all(growth.load(core)['next'][k] > 0 for k in map(str, (reading.PRACTICE, reading.GATE, reading.EXAM))) and len({s['prompt'] for s in ph.steps if s['op'] == 'ask'}) > 300, 'every task is used once')

# her way reaches the owner's own questions about the web
assert call('research_online', enabled=True, confirmed=True).get('research_online')
got = call('web_answer', text='How long is the Glen Alder bridge?', topic='Glen Alder bridge length', confirmed=True, pages=[{'title': 'Glen Alder bridge', 'url': 'https://bridges.example.org/glen', 'text': 'The Glen Alder bridge opened in 1931 and is 412 metres long. It carries two railway tracks. ' * 4}])
ok('The question again: How long is the Glen Alder bridge?' in got['synthesis_prompt'] and got['temperature'] == 0.6, 'the owner gets the better way too')
said = call('research_synthesis', text='How long is the Glen Alder bridge?', topic='Glen Alder bridge length', confirmed=True, answer='It is 412 metres long [1]. It cost 88 million pounds [1].')
ok('412 metres' in said['answer'] and '88 million' not in said['answer'], 'a figure that stands on none of the pages does not reach the owner')

# ---- a change that only looked good --------------------------------------------------------------------------------------------------
core = fresh(); phase = {'watch': False}
def trick(p, name):
    return (0.2 if phase['watch'] else 0.95) if 'The question again:' in p else 0.5
ph = Phone(core, trick); one = lambda: growth.family(growth.load(core), ph.model, 'read')
ok(ph.live(5000, lambda: one()['now'].get('again') is True), 'a change passes the hidden tasks')
phase['watch'] = True
ok(ph.live(3000, lambda: one()['watch'] is None) and 'again' not in one()['now'] and any('took a change back' in m['title'] for m in ph.messages), 'it fails its probation, so she takes it back and says so')
ok(one()['tried'].get('again=True') and growth.log_rows(core)[-1]['decision'] in ('back', 'drop', 'keep') and any(r['stage'] == 'watch' and r['decision'] == 'back' for r in growth.log_rows(core)), 'that stands in the log')
before = growth.load(core)

# ---- the owner's switches ---------------------------------------------------------------------------------------------------------------
growth.switch(core, False)
steps = len(ph.steps); ph.live(20)
ok(len(ph.steps) == steps and call('growth')['on'] is False, 'switched off, she tests nothing')
ok(call('growth', op='switch', enabled=True)['on'] is True and call('growth', op='switch', enabled='x').get('error') and call('growth', op='nonsense').get('error'), 'the owner has the switch')
s = growth.load(core); growth.family(s, ph.model, 'read')['now'] = {'temp': 0.2}; growth.store(core, s)
ok(call('growth', op='back', family='read').get('error') and call('growth', op='back', family='read', confirmed=True)['families'][1]['changed'] is False and growth.recipe(core, 'read') == {}, 'and can have her first way of working back')

# ---- a broken judge, a broken log -------------------------------------------------------------------------------------------------------
s = growth.load(core); growth.family(s, ph.model, 'read')['trial'] = None; growth.family(s, ph.model, 'read')['cur'] = None; growth.store(core, s)
real = reading.right; reading.right = lambda t, text, figures: True
found = ph.live(300, lambda: growth.load(core)['stop'] == 'judge'); reading.right = real
ok(found and any('stopped testing myself' in m['title'] for m in ph.messages) and call('growth')['stop'], 'a judge that calls everything right is found out before it decides anything')
growth.switch(core, True); ok(growth.load(core)['stop'] == '', 'once the judge is sound again, the owner can start it anew')
with core.db() as c:
    c.execute('UPDATE ' + growth.LOG + " SET body=? WHERE id=(SELECT MIN(id) FROM " + growth.LOG + ')', (core.seal_text(json.dumps({'t': 1, 'decision': 'keep'})),))
ok(not growth.log_sound(core), 'a changed line of the log is noticed')
ok(ph.live(300, lambda: growth.load(core)['stop'] == 'judge'), 'then she stops as well')
print(n, 'growth checks passed')
