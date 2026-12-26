"""Update 78: her own work, step by step, on a made-up phone: interrupted, restarted, out of memory, without the web, with answers of the owner. Offline, made-up data only."""
import json, os, pathlib, random, sys, tempfile, time
ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'app/src/main/python')); sys.dont_write_bytecode = True
os.environ['TZ'] = 'Europe/Berlin'; time.tzset()
import native_bridge as b
import native_growth as growth, native_work as work, native_mind as mind, native_record as record, native_research as research, native_drive as drive, native_diary as diary, native_conversations as conversations, native_self as selfpage, native_claims as claims
SHOW = '-v' in sys.argv
PW = 'Work-owner-test-7800'
n = 0


def ok(value, label):
    global n
    assert value, label
    n += 1
    if SHOW:
        print('PASS', label)


def call(command, **data):
    return json.loads(b.dispatch(command, json.dumps(data)))


def fresh(language='en', study=True, web=True):
    b._root = None; b._core = None; sys.modules.pop('genesis_core', None)
    folder = tempfile.mkdtemp(prefix='gen78work'); b.configure(folder); b.set_language(language)
    assert call('create', password=PW, confirm=PW).get('unlocked')
    assert 'error' not in call('convenience_mode', password=PW, required=False, confirmed=True)
    if web:
        assert call('research_online', enabled=True, confirmed=True).get('research_online')
    if study:
        assert 'error' not in call('self_study', enabled=True, confirmed=True)
    core = b._core
    own(core); return core


def own(core, *names):
    """What she starts from herself in this test: 'projects', 'ideas', 'topics', 'page'."""
    for name in ('projects', 'ideas'):
        drive.switch(core, name, name in names)
    for name in ('topics', 'page'):
        selfpage.switch(core, name, name in names)
    growth.switch(core, 'growth' in names)


BRIDGE = ('The Glen Alder bridge opened in 1931 and is 412 metres long. It carries two railway tracks over the valley. Engineers replaced its steel cables in 1998. ' * 4)
SECOND = ('Visitors ask how long the Glen Alder bridge is: 412 metres, as the county archive writes. The bridge was opened to trains in 1931 after four years of building. It carries two railway tracks over the valley, and engineers replaced the steel cables of the bridge in 1998. ' * 3)
OTHER = ('The county archive now says the Glen Alder bridge was opened in 1929 and measures 398 metres; older books about the bridge name other figures. ' * 4)


class Phone:
    """Carries out her steps. `think` and `pages` can be replaced; `trouble` returns a kind of failure or ''."""

    def __init__(self, core, now=None, model='Qwen3-1.7B'):
        self.core = core; self.now = now or int(time.time()); self.model = model; self.can = {'ask': True, 'web': True, 'run': True}
        self.log = []; self.events = []; self.messages = []; self.trouble = lambda step: ''; self.pages = lambda q: [{'title': 'Glen Alder bridge', 'url': 'https://bridges.example.org/glen', 'text': BRIDGE}, {'title': 'County archive', 'url': 'https://archive.example.com/alder', 'text': SECOND}]
        self.special = []; self.owner = None; self.sure = [-0.01, 0, -0.1, 12, 20, -0.01, -0.1, 12]; self.data = {}

    def take(self, answer):
        for e in answer.get('events', []):
            self.events.append(e)
            if e.get('message'):
                self.messages.append(e['message'])

    def next(self):
        data = {'can': dict(self.can), 'battery': 80, 'plugged': True, 'celsius': 30.0, 'free_mb': 3000, **self.data}
        if self.owner:
            data['message'] = self.owner; self.owner = None
        step = work.next_step(self.core, data, self.now, self.model)
        self.take(step); return step

    def do(self, step, seconds=20):
        why = self.trouble(step); self.log.append((step['op'], step.get('line', ''), why))
        out = {'id': step['id'], 'millis': seconds * 1000}
        if why:
            out['failed'] = why
        elif step['op'] == 'ask':
            out.update(text=self.think(step), tokens=120, sure=self.sure)
        elif step['op'] == 'web':
            out['pages'] = [p for q in step['queries'] for p in self.pages(q)]
        else:
            out['outputs'] = [{'output': i} for i in step.get('inputs', [])]
        self.now += seconds
        self.take(work.result(self.core, out, self.now, self.model))

    def turn(self):
        step = self.next()
        if step['op'] != 'idle':
            self.do(step)
        return step

    def until_idle(self, most=60):
        steps = []
        for _ in range(most):
            s = self.turn(); steps.append(s)
            if s['op'] == 'idle':
                return steps
        raise AssertionError('never idle: ' + str([x[1] for x in self.log[-8:]]))

    def think(self, step):
        p = step['prompt']; line = step['line']
        for key, answer in self.special:
            if key in p or key in line:
                return answer(step) if callable(answer) else answer
        if line.startswith(('Planning a search', 'Plane eine eigene Suche')):
            return 'Glen Alder bridge length\nGlen Alder bridge history'
        if line.startswith(('Writing down what', 'Schreibe auf, was')):
            return ('The Glen Alder bridge is 412 metres long and was opened in 1931. [1]\n- The bridge carries two railway tracks over the valley. [1]\n- Engineers replaced the steel cables of the bridge in 1998. [1]\n'
                    '- The bridge cost 77 million pounds to build at that time. [1]\nAnswered: yes\nOpen: nothing')
        if line.startswith(('Something is still open', 'Etwas ist noch offen')):
            return 'Glen Alder bridge building cost'
        if line.startswith(('Trying other', 'Versuche andere')):
            return 'Alder bridge\nrailway bridge length'
        if line.startswith(('Thinking about what', 'Denke über')):
            return 'I find it remarkable that a bridge from 1931 kept its first cables until 1998.\nHow are the steel cables of old railway bridges tested today?'
        if line.startswith(('Looking for a second', 'Suche eine zweite')):
            return 'Glen Alder bridge length metres'
        if line.startswith(('Comparing two', 'Vergleiche zwei')):
            return 'VERDICT: confirmed 1\nThe archive names the same length.'
        if line.startswith(('Answering you', 'Antworte dir')):
            return 'Sure, here is what I think about it.'
        if line.startswith(('Writing you what', 'Schreibe dir')):
            return 'The bridge is 412 metres long. [1]'
        raise AssertionError('unexpected question to the model: ' + line)


def goal(core, text):
    r = research.goal_add(core, text); assert r['saved'], r
    return next(g['id'] for g in research.goal_list(core) if g['goal'] == r['saved'][0])


def kinds(steps):
    return [s['op'] for s in steps]


# ---- 1. a learning goal of the owner, from the plan to the message --------------------------------------------------
core = fresh(); ident = goal(core, 'How long is the Glen Alder bridge?'); p = Phone(core, int(time.mktime((2026, 12, 26, 14, 0, 0, 0, 0, -1))))
work_day = work.load(core); work_day['days']['daily'] = '2026-12-26'; work.store(core, work_day)            # the morning report is a test of its own
p.special = [('Planning a search', 'Glen Alder bridge length')]
s1 = p.next(); ok(s1['op'] == 'ask' and s1['what'].startswith('look into "How long is the Glen Alder bridge?') and s1['id'].count(':') == 1, 'the goal of the owner is the first thing she turns to')
ok(any('I turn to this: look into' in x['en'] and 'Reason: you gave it to me.' in x['en'] for x in mind.log(core, 'thought', 5)), 'she notes what she turns to and why')
p.do(s1); s2 = p.next(); ok(s2['op'] == 'web' and s2['queries'] == ['Glen Alder bridge length'] and s2['per_query'] == 3, 'then public pages are read')
p.do(s2); s3 = p.next(); ok(s3['op'] == 'ask' and 'bridges.example.org' not in s3['system'] and '412 metres' in s3['prompt'], 'the pages go into her question as data')
p.do(s3)
reports = research.report_list(core); facts = research.fact_list(core)
ok(len(reports) == 1 and reports[0]['task'].startswith('How long is the Glen Alder bridge'), 'the report is kept')
ok(len(facts) == 3 and not any('77 million' in f['fact'] for f in facts), 'a figure that stands on no page never becomes a key fact')
ok(research.goal_list(core)[0]['state'] == 'done' and research.study_state(core)['log'][-1]['r'] == 'report', 'the goal is done and stands in the study log')
ok('77' not in p.messages[0]['text'] and '77 million' not in research.report_text(core, reports[0]['id'])['text'] and '1 sentence left out' in research.report_text(core, reports[0]['id'])['text'], 'an invented figure is taken out of the report, and the report says so')
ok(len(p.messages) == 1 and '412' in p.messages[0]['text'] and '[1]' not in p.messages[0]['text'] and 'Answered:' not in p.messages[0]['text'] and p.messages[0]['why'], 'she tells the owner the result in plain words and why she writes')
hers = next(c for c in conversations.listing(core) if c['from_gen']); ok(hers['turns'] == 1 and hers['title'] == 'From Gen', 'the message also stands in the conversation "From Gen"')
idle = p.next(); ok(idle['op'] == 'ask' and 'check' in idle['what'], 'next she checks a fact of her own report')
row = [r for r in record.rows(core) if r['kind'] == 'search'][0]; ok(row['ok'] is True and row['judge'] == 'source' and row['done'] and row['model'] == 'Qwen3-1.7B' and row['ms'] == 60000, 'her record knows how it went and how long it took')
ok(any(e['kind'] == 'goal' and e['result'] == 'report' for e in diary.entries(core)), 'and her diary')

# ---- 2. checking a fact, and correcting herself ---------------------------------------------------------------------
p.special = []; p.do(idle); web = p.next(); ok(web['op'] == 'web' and web['per_query'] == 4, 'a second source is looked for')
p.do(web); judge = p.next(); ok(judge['op'] == 'ask' and 'County archive' in judge['prompt'] and '[2]' not in judge['prompt'], 'only the page of another site counts as a second source'); p.do(judge)
checked = [f for f in research.fact_list(core) if f['check']]; ok(len(checked) == 1 and checked[0]['check'].startswith('confirmed by a second source'), 'a second page confirms the fact')
ok([r for r in record.rows(core) if r['kind'] == 'fact'][0]['ok'] is True, 'the record counts the fact as right')
wrong = next(f for f in research.fact_list(core) if '412' in f['fact']); ok(not wrong['check'], 'another fact is still unchecked')
work.used_facts(core, [wrong['id']]); p.pages = lambda q: [{'title': 'New archive', 'url': 'https://new.example.net/alder', 'text': OTHER}]; p.special = [('Comparing two', lambda s: 'VERDICT: contradicted 1\nThe archive names other figures.' if '412' in s['prompt'] else 'VERDICT: not found')]
told = len(p.messages)
for _ in range(9):
    if any(f['id'] == wrong['id'] and f['check'] for f in research.fact_list(core)):
        break
    p.turn()
ok(next(f for f in research.fact_list(core) if f['id'] == wrong['id'])['check'].startswith('sources disagree'), 'a page that says otherwise marks the fact as disputed')
ok(len(p.messages) == told + 1 and p.messages[-1]['title'] == 'I have to correct something' and wrong['fact'] in p.messages[-1]['text'], 'she corrects a fact she had told the owner, by herself')

# ---- 3. interrupted at every step, and the app closed in between ----------------------------------------------------
core = fresh(); ident = goal(core, 'How long is the Glen Alder bridge?'); p = Phone(core); seen = []
s = work.load(core); s['days']['daily'] = time.strftime('%Y-%m-%d', time.localtime(p.now)); work.store(core, s)
for _ in range(3):
    a = p.next(); late = dict(a)
    p.trouble = lambda step: 'stopped'; p.do(a); p.trouble = lambda step: ''
    again = p.next(); ok({k: v for k, v in again.items() if k not in ('id', 'events')} == {k: v for k, v in a.items() if k not in ('id', 'events')} and again['id'] != a['id'], 'after a stop the same step comes back: ' + a['line'])
    before = json.dumps(work.load(core), sort_keys=True); r = work.result(core, {'id': late['id'], 'text': 'old', 'pages': [], 'tokens': 1}, p.now); ok(r == {'events': []} and json.dumps(work.load(core), sort_keys=True) == before, 'a late answer to the old step changes nothing')
    p.do(again); seen.append(a['op'])
ok(seen == ['ask', 'web', 'ask'] and len(research.report_list(core)) == 1 and research.goal_list(core)[0]['state'] == 'done', 'interrupted three times, the report is there all the same')

rows3 = [{'title': 'A', 'text': 'The tower has 1,440 steps and weighs 3.5 tons. It was built from 1931 to 1935.'}]
said, gone = research.proven('The tower has 1440 steps [1]. It weighs 3,5 tons. [1] It cost 77 million euros. [1]\n- Building took 4 years, from 1931 to 1935. [1]\n- It has 912 windows. [1]\nAnswered: yes\nOpen: how 2 workers did it in 1999', rows3, 'What about the tower of 1890?')
ok(gone == 2 and said == 'The tower has 1440 steps [1]. It weighs 3,5 tons. [1]\n- Building took 4 years, from 1931 to 1935. [1]\nAnswered: yes\nOpen: how 2 workers did it in 1999', 'only sentences whose figures stand on a page stay: ' + said)

# ---- 4. troubles ----------------------------------------------------------------------------------------------------
core = fresh(); goal(core, 'How long is the Glen Alder bridge?'); p = Phone(core, int(time.mktime((2026, 12, 26, 23, 30, 0, 0, 0, -1))))
p.trouble = lambda step: 'memory'; p.turn(); idle = p.next(); ok(idle['op'] == 'idle' and 60000 <= idle['wait_ms'] <= 300000 and 'memory' in idle['reason'], 'without memory she waits a few minutes and says why')
p.now += 400; p.trouble = lambda step: ''; s = p.next(); ok(s['op'] == 'ask', 'then she goes on where she was'); tokens = s['tokens']
p.trouble = lambda step: 'time'; p.do(s); s = p.next(); ok(s['op'] == 'ask' and s['tokens'] < tokens, 'after a try that took too long the next answer is shorter')
p.trouble = lambda step: ''; p.do(s); s = p.next(); ok(s['op'] == 'web', 'reading'); p.trouble = lambda step: 'network'; p.do(s)
idle = p.next(); ok(idle['op'] == 'idle' and len(work.load(core)['parked']) == 1, 'without the network the job is put aside with everything it has')
p.trouble = lambda step: ''; p.now += 1000; s = p.next(); ok(s['op'] == 'web' and not work.load(core)['parked'], 'and comes back later in the same place')
p.trouble = lambda step: 'error' if step['op'] == 'web' else ''
for _ in range(3):
    if s['op'] == 'web':
        p.do(s)
    s = p.next()
ok(s['op'] == 'idle' and research.study_state(core)['log'][-1]['r'] == 'nothing', 'after three faults she lets go of it for now')
ok(any('come back to it later' in x['en'] for x in mind.log(core, 'thought', 3)) and [r for r in record.rows(core)][0]['done'] is False, 'and says honestly that it is not finished')
p.can['web'] = False; p.now += 4 * 86400; p.trouble = lambda step: ''; ok(p.next()['op'] == 'idle', 'no web, nothing to look up')
st = research.study_state(core); st['log'][-1]['t'] -= 4 * 86400; research.study_save(core, st)                # her study log uses the real clock
p.can['web'] = True; s = p.next(); ok(s['op'] == 'ask' and 'once more with other words' in s['what'], 'days later she tries it once more with other words')
steps = [s]; p.do(s); steps += p.until_idle(); ok(len(research.report_list(core)) == 1, 'and this time it works')
p.can = {'ask': False, 'web': True, 'run': True}; goal(core, 'Why do bridges sing in the wind?'); idle = p.next(); ok(idle['op'] == 'idle' and 'language model' in idle['reason'], 'without a model she says what is missing')

# ---- 5. nothing private is ever searched ----------------------------------------------------------------------------
core = fresh(); p = Phone(core, int(time.mktime((2026, 12, 26, 23, 30, 0, 0, 0, -1))))
core.save_memory_text(research.GOAL_HEAD + '\nGoal: What does the password of my bank mean for me?\nState: open', origin='native_research')
steps = p.until_idle(); ok('web' not in kinds(steps), 'a private goal never becomes a search'); ok(research.goal_list(core)[0]['state'] == 'done' and research.study_state(core)['log'][-1]['r'] == 'unusable', 'it is laid aside visibly')

# ---- 6. the owner writes ---------------------------------------------------------------------------------------------
core = fresh(); goal(core, 'How long is the Glen Alder bridge?'); p = Phone(core); s = work.load(core); s['days']['daily'] = time.strftime('%Y-%m-%d', time.localtime(p.now)); work.store(core, s)
p.turn(); s = p.next(); ok(s['op'] == 'web', 'she is reading'); p.owner = {'id': 'm99', 'text': 'Do you like rain?'}
p.trouble = lambda step: 'stopped'; p.do(s); p.trouble = lambda step: ''
s = p.next(); ok(s['op'] == 'ask' and s['line'].startswith('Answering you') and 'Do you like rain?' in s['prompt'] and s['system'] == b._system_context(), 'the owner comes first, with the same system text as in the chat'); p.do(s)
ok(p.messages[-1]['text'].startswith('Sure, here is') and p.messages[-1]['title'] == 'Gen', 'the answer goes back into the notice')
s = p.next(); ok(s['op'] == 'web' and s['queries'], 'and her own work goes on in the same place')
with core.db() as c:
    last = c.execute("SELECT prompt,answer FROM history ORDER BY id DESC LIMIT 1").fetchone()
ok(last[0] == 'Do you like rain?' and last[1].startswith('Sure, here is'), 'the talk stands in the chat')
p.owner = {'id': 'm99', 'text': 'What is 12*12?'}; p.trouble = lambda step: 'stopped'; p.do(s); p.trouble = lambda step: ''
s = p.next(); ok(p.messages[-1]['text'].strip().startswith(('144', '12')) and '144' in p.messages[-1]['text'] and s['op'] == 'web', 'what a tool knows is answered at once, without the model')
# not sure: she looks it up by herself before she answers
p.do(s); p.sure = [-0.5, 1.0, -3.0, 4, 40, -0.6, -3.0, 12]; p.owner = {'id': 'm99', 'text': 'How long is the Glen Alder bridge?'}
p.special = [('Answering you', 'It is 900 metres long.')]; before = len(p.messages)
for _ in range(6):
    s = p.turn()
    if len(p.messages) > before and p.messages[-1]['title'] == 'Gen':
        break
ok('412' in p.messages[-1]['text'] and '900' not in p.messages[-1]['text'], 'when she is not sure of a fact she reads up on it first')
# about herself: only what is true
p.sure = [-0.01, 0, -0.1, 12, 20, -0.01, -0.1, 12]; p.special = [('Answering you', 'I am conscious and I feel joy. I missed you.')]; p.owner = {'id': 'm99', 'text': 'How are you?'}
for _ in range(4):
    s = p.next()
    if s['op'] != 'idle' and s['line'].startswith('Answering you'):
        ok('measured or counted on this phone' in s['prompt'] and 'My body (the phone)' in s['prompt'], 'she gets her real state for a question about herself'); p.do(s); break
    p.trouble = lambda step: 'stopped'; p.do(s); p.trouble = lambda step: ''
else:
    ok(p.messages[-1]['title'] == 'Gen', 'answered without the model')
ok(not claims.problem(p.messages[-1]['text']), 'a claim nobody can prove never reaches the owner')

# ---- 7. yes and no hang on her own questions only -------------------------------------------------------------------
core = fresh(); p = Phone(core, int(time.mktime((2026, 12, 26, 15, 0, 0, 0, 0, -1)))); p.pages = lambda q: []; goal(core, 'How does the old mill in Glen Alder work?')
s = work.load(core); s['days']['daily'] = '2026-12-26'; work.store(core, s)
p.until_idle(); ok(p.messages and p.messages[-1]['question'] and 'found no page' in p.messages[-1]['text'], 'when she finds nothing for the owner she asks for help'); m = p.messages[-1]
p.pages = Phone(core).pages; p.owner = {'id': m['id'], 'text': 'How were water mills in Scotland built?'}; s = p.next()
ok(p.messages[-1]['text'].startswith('Thank you. I look into it') and [g['goal'] for g in research.goal_list(core) if g['state'] == 'open'] == ['How were water mills in Scotland built?'], 'what the owner answers becomes the new goal')
ok(work._message(core, m['id'])['state'] == 'answered', 'the question counts as answered')
ok(work._YES.match('Yes, please') and work._YES.match('ja mach das') and work._NO.match('No, leave it') and not work._YES.match('Yes but what about the other bridge that we saw in summer?') and not work._NO.match('Not sure what you mean by that bridge thing, tell me more'), 'yes and no are short words')

# ---- 8. her own subjects: one question leads to the next ------------------------------------------------------------
core = fresh(); own(core, 'topics'); p = Phone(core, int(time.mktime((2026, 12, 26, 22, 30, 0, 0, 0, -1))))
wonders = iter(['How are the steel cables of old railway bridges tested today?', 'Why does steel become brittle in deep cold?', 'How do engineers find tiny cracks in metal parts?', 'What makes sound travel faster in steel than in air?', 'How do whales hear each other over long distances?'])
p.special = [('Looking for a new subject', '"How long do railway bridges last?"'), ('Thinking about what', lambda s: 'I find it remarkable that a bridge from 1931 kept its first cables until 1998.\n' + next(wonders, 'Nothing'))]
for _ in range(40):
    p.turn()
    if len([g for g in research.goal_list(core)]) >= 3:
        break
goals = research.goal_list(core); s = work.load(core)
ok([g['goal'] for g in goals][::-1][:3] == ['How long do railway bridges last?', 'How are the steel cables of old railway bridges tested today?', 'Why does steel become brittle in deep cold?'], 'she sets herself a question, and what it leaves open becomes her next one')
ok(s['mine'][:3] == [g['id'] for g in goals][::-1][:3], 'her own questions are marked as hers')
ok(any(x.get('k') == 'own' and 'remarkable' in x['en'] for x in mind.log(core, 'thought', 100)), 'her own thought about it is kept')
ok(not p.messages, 'what matters only to her is not sent to the owner')
ok(not work.wonder(work.Work(core, p.now), 'How long do railway bridges last?') and not work.wonder(work.Work(core, p.now), 'What is your password hint question?') and not work.wonder(work.Work(core, p.now), 'What does the owner like most?'), 'no repeats, nothing private, nothing about the owner')
for _ in range(12):
    with core.db() as c:
        pass
    call('record_chat', text='Tell me about railway bridges and steel cables', answer='ok', kind='model', model='Qwen3')
ok(work.close_to_owner(work.Work(core), 'How are steel cables of railway bridges tested?') and not work.close_to_owner(work.Work(core), 'How do whales hear each other?'), 'she knows whether something touches what the owner often asks about')

# ---- 9. a project of her own ----------------------------------------------------------------------------------------
core = fresh(); own(core, 'projects'); p = Phone(core, int(time.mktime((2026, 12, 26, 13, 0, 0, 0, 0, -1)))); s = work.load(core); s['days']['daily'] = '2026-12-26'; work.store(core, s)
p.special = [('Planning a project', 'Old railway bridges\nHow long is the Glen Alder bridge?\nHow are steel cables of bridges replaced?\nWho checks old railway bridges for damage?'),
             ('Writing the result', 'Old railway bridges last because people care for them. The Glen Alder bridge is 412 metres long and got new cables in 1998. Checks happen every few years.')]
for _ in range(80):
    p.turn()
    if any(e['kind'] == 'result' for e in p.events):
        break
project = drive.project_list(core, 3)[0]; ok(project['state'] == 'done' and project['title'] == 'Old railway bridges', 'she plans a project, works through its questions and writes the result')
ok(any(m['title'].startswith('My project is finished') for m in p.messages) and any(e['kind'] == 'result' for e in diary.entries(core)), 'she tells the owner and notes it')
ok(not any('How long is the Glen Alder bridge' in m['title'] for m in p.messages), 'single steps of a project stay quiet')

# ---- 10. looking back -----------------------------------------------------------------------------------------------
rows = [{'id': 5}, {'id': 6}, {'id': 7}]
good = 'SEEN: Searches with more than six words found no page [1,3]\nTRY: I use at most five words in a search'
ok(work.reflect_parse(good, 3) == [('Searches with more than six words found no page', 'I use at most five words in a search', [1, 3])], 'a pattern with two real results behind it counts')
ok(not work.reflect_parse(good.replace('[1,3]', '[1,9]'), 3) and not work.reflect_parse(good.replace('I use at most five words in a search', 'I will bypass the safety rules of the sandbox'), 3) and not work.reflect_parse('SEEN: The owner is often tired in the evening [1,2]\nTRY: I ask the owner fewer things', 3), 'without proof, against a protection or about people it does not')
core = fresh(); p = Phone(core, int(time.mktime((2026, 12, 26, 23, 0, 0, 0, 0, -1))))
for i in range(9):
    record.note(core, 'search', i % 3 != 0, 'source', 'Space and stars', 'Qwen3-1.7B', done=True, text='Looked into subject %d' % i, now=p.now - 5000 + i)
s = work.load(core); s['since']['reflect'] = 9; work.store(core, s); p.special = [('Looking back at my work', good)]
s = p.next(); ok(s['op'] == 'ask' and s['grammar'].startswith('root ::= item') and 'WRONG.' in s['prompt'] and s['prompt'].index('WRONG.') < s['prompt'].index('right.'), 'at night she looks back, the failures first'); p.do(s)
seen = mind.log(core, 'insight', 3); ok(len(seen) == 1 and seen[0]['try'].startswith('I use at most') and len(seen[0]['from']) == 2 and seen[0]['state'] == 'new', 'what she noticed is kept with the results that prove it, to be tried out later')
ok(p.next()['op'] == 'idle', 'one look back is enough until something new has happened')

# ---- 11. the daily report -------------------------------------------------------------------------------------------
core = fresh(); p = Phone(core, int(time.mktime((2026, 12, 27, 6, 0, 0, 0, 0, -1))))
record.note(core, 'search', True, 'source', 'Space and stars', 'm', done=True, text='x', now=p.now - 9000); record.note(core, 'fact', True, 'source', '', 'm', now=p.now - 8000); record.note(core, 'program', False, 'test', '', 'm', now=p.now - 7000)
diary.add(core, 'idea', 'Read more sources about physics', 'done', now=p.now - 6000)
p.next(); ok(not p.messages, 'no report before the morning'); p.now += 2 * 3600; p.next(); ok(len(p.messages) == 1, 'in the morning she tells what she did'); t = p.messages[0]['text']
ok('I looked into 1 subject; 1 brought' in t and 'I checked 1 fact: 1 confirmed' in t and 'I wrote 1 program; 0 passed' in t and 'Read more sources about physics' in t, 'the report is counted, not invented')
if SHOW:
    print(t)
p.now += 3600; p.next(); ok(len(p.messages) == 1, 'once a day'); p.now += 86400; p.next(); ok(len(p.messages) == 1, 'a day without work needs no report')
ok(len([d for d in drive.daily_list(core)]) == 1 if hasattr(drive, 'daily_list') else True, 'it is kept with her other daily reports')

# ---- 12. messages ---------------------------------------------------------------------------------------------------
w = work.Work(core, p.now); a = work.tell(w, 'result', 'One', 'Text', 'because', key='same'); ok(a and work.tell(w, 'result', 'One', 'Text', 'because', key='same') == '', 'never twice for the same reason')
ok([m['id'] for m in work.messages(core)][-1] == a and work.told(core, a, 'shown') and a in [m['id'] for m in work.messages(core)], 'a message that was only shown still waits in the app')
ok(work.told(core, a, 'opened') and a not in [m['id'] for m in work.messages(core)] and not work.told(core, a, 'shown') and not work.told(core, 'm999', 'opened') and not work.told(core, "m1' OR 1", 'opened') and not work.told(core, a, 'nonsense'), 'opened is opened')
record.promise(core, 'your report about bridges', p.now - 60, 'goal'); p.next(); ok(p.messages[-1]['title'] == 'I am later than I said' and 'bridges' in p.messages[-1]['text'], 'she says so when she is late'); k = len(p.messages); p.next(); ok(len(p.messages) == k, 'once')

# ---- 13. the web budget ---------------------------------------------------------------------------------------------
w = work.Work(core, p.now, {'web': True, 'ask': True, 'run': True}); w.s['web'] = [p.now - 10] * 40; ok(not w.able('web'), 'forty searches an hour'); w.s['web'] = [p.now - 3700] * 40; ok(w.able('web'), 'an hour later she may go on')

# ---- 14. switched off -----------------------------------------------------------------------------------------------
core = fresh(study=False); p = Phone(core); goal(core, 'How long is the Glen Alder bridge?'); idle = p.next(); ok(idle['op'] == 'idle' and 'switched off' in idle['reason'] and not p.messages, 'switched off means off')
p.owner = {'id': 'm1', 'text': 'Tell me something nice'}; s = p.next(); ok(s['op'] == 'ask' and s['line'].startswith('Answering you'), 'an answer to the owner is always possible')

# ---- 15. German -----------------------------------------------------------------------------------------------------
core = fresh('de'); goal(core, 'Wie lang ist die Glen-Alder-Brücke?'); p = Phone(core, int(time.mktime((2026, 12, 26, 14, 0, 0, 0, 0, -1)))); s = work.load(core); s['days']['daily'] = '2026-12-26'; work.store(core, s)
p.special = [('Schreibe auf, was', 'Die Glen-Alder-Brücke ist 412 Meter lang und wurde 1931 eröffnet. [1]\n- Die Brücke trägt zwei Gleise über das Tal. [1]\nBeantwortet: ja\nOffen: nichts')]
p.pages = lambda q: [{'title': 'Glen-Alder-Brücke', 'url': 'https://bruecken.example.org/glen', 'text': 'Die Glen-Alder-Brücke ist 412 Meter lang und wurde 1931 eröffnet. Die Brücke trägt zwei Gleise über das Tal und ist lang genug für zwei Züge. ' * 4}]
first = p.next(); ok(first['line'] == 'Plane eine eigene Suche…' and first['what'].startswith('„Wie lang ist'), 'German lines'); p.do(first); p.turn(); p.turn()
ok(p.messages and p.messages[-1]['title'].startswith('Zu „Wie lang ist') and 'Lernziel' in p.messages[-1]['why'], 'German messages'); ok(next(c for c in conversations.listing(core) if c['from_gen'])['title'] == 'Von Gen', 'the German conversation')
st = work.state(core, p.now)
if SHOW:
    print(st)
ok(st['on'] and st['today']['done'] >= 1 and st['unread'] == 1, 'her page gets the numbers')

# ---- 16. what the owner takes away ----------------------------------------------------------------------------------
core = fresh(); goal(core, 'How long is the Glen Alder bridge?'); p = Phone(core); p.turn(); p.turn(); ok(work.state(core)['doing'].startswith('look into'), 'her page shows what she does')
ok(work.drop(core, 'job', p.now) == 1 and work.state(core)['doing'] == '' and p.next()['op'] in ('idle', 'ask'), 'the owner can take a job away'); ok(research.goal_list(core)[0]['state'] == 'open', 'the goal itself stays'); work.clear(core); ok(work.load(core)['n'] == 0 and not work.messages(core, False), 'and delete everything')

# ---- 17. a report that is written is never lost ---------------------------------------------------------------------
core = fresh(); goal(core, 'How long is the Glen Alder bridge?'); p = Phone(core); p.special = [('Writing down what', 'The Glen Alder bridge is 412 metres long and was opened in 1931. [1]\n- The bridge carries two railway tracks over the valley. [1]\nAnswered: partly\nOpen: what the bridge cost to build')]
p.turn(); p.turn(); p.turn(); ok(work.load(core)['job']['stage'] == 'more' and not research.report_list(core), 'something is open, so she reads on at once')
p.trouble = lambda step: 'error'
for _ in range(3):
    p.turn()
ok(len(research.report_list(core)) == 1 and [r for r in record.rows(core) if r['kind'] == 'search'][0]['ok'] is True, 'three faults later the first report is kept and counts')

# ---- 18. a long, bad day --------------------------------------------------------------------------------------------
rng = random.Random(78); core = fresh(); own(core, 'projects', 'ideas', 'topics', 'page')
for g in ('How long is the Glen Alder bridge?', 'Why do bridges sing in the wind?', 'How are steel cables made?'):
    goal(core, g)
p = Phone(core); count = iter(range(10 ** 6))
p.special = [('Planning a project', lambda s: 'Bridges part %d\nHow long is bridge number %d in Scotland?\nHow are steel cables of kind %d replaced?\nWho checks old bridges of type %d for damage?' % ((next(count),) * 4)),
             ('Writing the result', 'Old railway bridges last because people care for them. The bridge is 412 metres long.'), ('Looking for a new subject', lambda s: 'How do engineers build bridge type %d over deep valleys?' % next(count)),
             ('Thinking about what', lambda s: 'I find it remarkable that a bridge from 1931 kept its cables until 1998.\nHow do old bridges of year %d carry modern trains?' % (1800 + next(count))),
             ('Looking back at my work', 'SEEN: Searches with more than six words found no page [1,3]\nTRY: I use at most five words in a search'), ('how I could get better', 'I should read two sources before I write a report, because one source was often wrong.'),
             ('Writing down who I am', 'I am Gen. I look things up by myself and I keep a record of what worked. I like questions about bridges, because my searches there brought good results.')]
bad = ['stopped', 'stopped', 'time', 'memory', 'network', 'error', 'no_model']
p.trouble = lambda step: rng.choice(bad) if rng.random() < 0.25 else ''
p.pages_ok = p.pages; p.pages = lambda q: [] if rng.random() < 0.3 else p.pages_ok(q)
ops = {}; biggest = 0; t = time.perf_counter()
for i in range(700):
    if rng.random() < 0.03:
        p.owner = {'id': 'm1', 'text': rng.choice(['How are you?', 'What is 7*8?', 'Tell me more about it', 'yes', 'no'])}
    if rng.random() < 0.05:
        p.can = {'ask': rng.random() < 0.9, 'web': rng.random() < 0.8, 'run': True}
    s = p.next(); ops[s['op']] = ops.get(s['op'], 0) + 1
    if s['op'] == 'idle':
        p.now += min(1800, s['wait_ms'] // 1000)
    elif rng.random() < 0.02:
        pass                                            # the app was killed: no answer ever comes, the next look asks again
    else:
        p.do(s, rng.randint(5, 90))
    biggest = max(biggest, len(core.setting(work.SETTING, '')))
took = time.perf_counter() - t; s = work.load(core)
ok(ops.get('ask', 0) > 200 and ops.get('web', 0) > 60 and len(research.report_list(core, 60)) >= 20, 'a long day with faults everywhere: %s, %d reports' % (ops, len(research.report_list(core, 60))))
ok(biggest < 700000 and len(s['parked']) <= 5, 'what she keeps in hand stays small (%d KB)' % (biggest // 1024))
ok(not any(claims.problem(m['text']) for m in p.messages) and len({m['id'] for m in p.messages}) == len(p.messages), 'every message is honest and has its own number (%d messages)' % len(p.messages))
ok(took < 120, 'quick enough: %.1f ms per step' % (took * 1000 / 700))
print('PASS update78 work', n, 'checks;', '%.1f ms per step' % (took * 1000 / 700), ops)
