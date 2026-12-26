"""Update 78: how she gets better, and how that is proven.

Everything about her way of working that may change stands in a small recipe for one kind of work: how many fresh tries, how careful, which words
of advice, how many pages. An improvement is one changed line of one recipe. She may try whatever she likes; she never decides by herself whether
it helped:

  screen      ten practice tasks, the new way against the present one, the same tasks and the same dice; only what wins there goes on
  gate        up to 60 hidden tasks; she never gets to see them, what came out or why something failed, only "kept" or "dropped"
  probation   a kept change has to win once more on 40 other tasks, else the old way comes back
  exam        once a month on sealed tasks: as she is now against as she was on the first day. It chooses nothing; only a proven step back is undone

The rule of the gate: she starts with 1 point, times 1.5 for every task only the new way solves, times 0.5 for every task only the present way
solves. At 10 points (20 for words that stand in every prompt) the change stays. Such points may be looked at after every single task without
fooling oneself, an ordinary count may not.

A recipe belongs to one language model; with another model she starts from the first recipe. The tasks, the judges, this rule, her own rules and
the owner's switches are part of the app. Nothing in this file can change them, and every trial stands in a log whose lines are chained together.
"""
import base64
import hashlib
import json
import math
import random
import re
import time

import native_claims as claims
import native_diary as diary
import native_maker as maker
import native_mind as mind
import native_reading as reading
import native_record as record
import native_research as research
import native_self as selfpage
import native_shelf as shelf
import native_tasks as tasks
import native_work as work
import native_workshop as workshop

SETTING = 'growth78'
LOG = 'growth_log78'
WIN, LOSS = 1.5, 0.5
KEEP_AT, KEEP_TEXT_AT = 10.0, 20.0
SCREEN, GATE, WATCH = 10, 60, 40
BEHIND, WATCH_BEHIND = 4, 3
SESSION = 3                       # tasks in one go; then her attention chooses again
SESSION_MS = 12 * 60000
REST = 1500                       # the pause between two goes while the phone is not charging
EXAM_TASKS, EXAM_EVERY = 60, 30 * 86400
COST = 1.7                        # a change may need at most this many times the words
AGAIN = 45 * 86400                # a dropped idea may come back after so long, when her way has changed since
CEILING, ENOUGH = 0.97, 40        # so good over so many practice tasks: nothing to win there
PROVEN = {0: 5, 1: 7, 2: 9, 3: 10, 4: 12, 5: 13, 6: 15, 7: 16}       # losses: wins needed before anybody may say "better" (one-sided sign test, 5 %)


# ---- keeping it -----------------------------------------------------------------------------------------------------

def load(core):
    raw = core.setting(SETTING, '')
    try:
        s = json.loads(core.unpack_text(base64.b64decode(raw, validate=True))) if raw else {}
    except Exception:
        s = {}
    if not isinstance(s, dict):
        s = {}
    for key, empty in (('on', True), ('stop', ''), ('model', ''), ('models', {}), ('next', {}), ('solved', {}), ('missed', {}), ('trials', 0)):
        if type(s.get(key)) is not type(empty):
            s[key] = empty
    return s


def store(core, s):
    s['models'] = dict(list(s['models'].items())[-6:])
    core.put_setting(SETTING, base64.b64encode(core.seal_text(json.dumps(s, ensure_ascii=False))).decode('ascii'))


def family(s, model, key):
    """What she has reached in one kind of work with this model."""
    f = s['models'].setdefault(model or '?', {}).setdefault(key, {})
    for name, empty in (('v', 1), ('now', {}), ('good', {}), ('tried', {}), ('types', {}), ('own', []), ('faults', []), ('last', []), ('exams', []), ('kept', []), ('turn', 0), ('since', 0), ('rate', 0.0)):
        if type(f.get(name)) is not type(empty):
            f[name] = empty
    for name in ('trial', 'watch', 'exam', 'cur'):
        f[name] = f[name] if isinstance(f.get(name), dict) else None
    return f


def recipe(core, kind, model=''):
    """What differs from the first recipe right now. The workshop, her searches and the answers from the web use it."""
    if kind not in FAMILIES:
        return {}
    s = load(core)
    f = s['models'].get(model or s['model'] or '?', {}).get(kind)
    return dict(f.get('now') or {}) if isinstance(f, dict) else {}


# ---- the log of all trials ------------------------------------------------------------------------------------------

def _table(c):
    c.execute('CREATE TABLE IF NOT EXISTS ' + LOG + '(id INTEGER PRIMARY KEY AUTOINCREMENT,t INTEGER NOT NULL,body BLOB NOT NULL,hash TEXT NOT NULL)')


def _chain(before, body):
    return hashlib.sha256((before + body).encode('utf-8')).hexdigest()


def write_log(core, entry, now):
    body = json.dumps({'t': now, **entry}, ensure_ascii=False, sort_keys=True)
    with core.db() as c:
        _table(c)
        last = c.execute('SELECT hash FROM ' + LOG + ' ORDER BY id DESC LIMIT 1').fetchone()
        c.execute('INSERT INTO ' + LOG + '(t,body,hash) VALUES(?,?,?)', (now, core.seal_text(body), _chain(last[0] if last else '', body)))


def log_rows(core, limit=400):
    """The newest trials last."""
    with core.db() as c:
        _table(c)
        return [json.loads(r[0]) for r in c.execute('SELECT body FROM ' + LOG + ' ORDER BY id DESC LIMIT ?', (limit,)).fetchall()][::-1]


def log_sound(core):
    """Is every line of the log still what it was? A changed or missing line breaks the chain."""
    before = ''
    with core.db() as c:
        _table(c)
        for body, digest in c.execute('SELECT body,hash FROM ' + LOG + ' ORDER BY id').fetchall():
            if _chain(before, body) != digest:
                return False
            before = digest
    return True


# ---- the two kinds of work she can be examined in -------------------------------------------------------------------

class Programs:
    """Small programs. The task's first example is shown to her; the others stay outside the box and are compared here."""
    key = 'program'; needs = ('ask', 'run'); judge = 'test'; name = ('programming', 'Programmieren'); base = maker.RECIPE
    things = ('programs', 'Programme')
    menu = (('tries', 4, 'number', 'a fourth fresh try when nothing works', 'ein vierter neuer Versuch, wenn nichts klappt'),
            ('tries', 2, 'number', 'only two fresh tries, but quicker', 'nur zwei neue Versuche, dafür schneller'),
            ('repairs', 2, 'number', 'correcting a program twice before I start anew', 'ein Programm zweimal verbessern, bevor ich neu anfange'),
            ('repairs', 0, 'number', 'starting anew at once instead of correcting', 'sofort neu anfangen statt zu verbessern'),
            ('known', 'flip', 'example', 'looking at a similar program of mine first', 'mir zuerst ein ähnliches Programm von mir ansehen'),
            ('temp', 0.3, 'number', 'writing the first try more carefully', 'den ersten Versuch vorsichtiger schreiben'),
            ('temp', 0.8, 'number', 'writing the first try more freely', 'den ersten Versuch freier schreiben'),
            ('hint', 'Before the code, think which cases are special: empty input, one item, equal items, zero, negative numbers.', 'text', 'thinking of the special cases first', 'zuerst an die Sonderfälle denken'),
            ('hint', 'Read every line of the input with input.split("\\n") and convert numbers with Number before you calculate.', 'text', 'reading the input line by line', 'die Eingabe Zeile für Zeile lesen'),
            ('hint', 'Keep it short: use the simplest way that solves the task, with plain loops.', 'text', 'the simplest way that solves the task', 'den einfachsten Weg nehmen'),
            ('warm', 0.6, 'number', 'fresh tries that stay closer to my first thought', 'neue Versuche, die näher an meinem ersten Gedanken bleiben'),
            ('warm', 1.0, 'number', 'fresh tries that differ more', 'neue Versuche, die sich stärker unterscheiden'),
            ('think', 256, 'number', 'thinking in private before I write', 'vor dem Schreiben für mich nachdenken'))

    @staticmethod
    def practice(s, f, rng, count, hard=False):
        """Tasks she has not solved yet first, those with the fewest tries in front."""
        pool = [t[0] for t in tasks.practice()]; rng.shuffle(pool)
        pool.sort(key=lambda n: (n in s['solved'], s['missed'].get(n, [0, 0])[0]))
        if hard:                                      # for a screen: tasks she sometimes misses say more than those she always solves
            some = [n for n in pool if n in s['missed']]; rng.shuffle(some); rest = [n for n in pool if n not in s['missed']]; rng.shuffle(rest)
            pool = some[:count // 2] + rest
        return pool[:count]

    @staticmethod
    def hidden(s, rng, count, without=()):
        pool = [t[0] for t in tasks.gate() if t[0] not in without]; rng.shuffle(pool)
        return pool[:count]

    @staticmethod
    def sealed(s, turn):
        """Half of the exam each month, so that no task comes back within two months."""
        pool = [t[0] for t in tasks.exam()]; random.Random(78).shuffle(pool)
        return [n for i, n in enumerate(pool) if i % 2 == turn % 2][:EXAM_TASKS]

    @staticmethod
    def open(core, name, way, seed, first_day=False, real=False):
        t = tasks.task(name); near = shelf.find(core, t[1], mine=not first_day)
        same = bool(near and near['same'])
        return {'name': name, 'ok': None, 'spec': None, 'why': '', 'm': maker.begin('program', t[1], [{'input': t[2][0][0], 'expect': t[2][0][1]}], 'en', way, seed=seed,
                ready=near['row']['spec'] if same and real else None, known={'task': near['row']['task'], 'code': near['row']['spec']['code']} if near and not same else None)}

    @staticmethod
    def step(v):
        if v['ok'] is not None:
            return None
        if not v['spec']:
            step = maker.step(v['m'])
            if step:
                return step
            out = maker.outcome(v['m'])
            if v['m']['end'] == 'fails' or not out.get('spec'):
                v['ok'] = False; v['why'] = str(out.get('why') or 'no program came out')[:200]
                return None
            v['spec'] = {k: out['spec'][k] for k in ('name', 'description', 'code', 'tests')}
        return {'op': 'run', 'html': workshop.program_html(v['spec']), 'inputs': [x[0] for x in tasks.task(v['name'])[2]], 'line': maker.LINES['run']}

    @staticmethod
    def take(v, data):
        if not v['spec']:
            maker.take(v['m'], data); return
        t = tasks.task(v['name']); rows = data.get('outputs') if isinstance(data.get('outputs'), list) else []
        got = [r if isinstance(r, (list, tuple)) and len(r) == 3 else ['', 'error', 'nothing'] for r in rows] + [['', 'error', 'nothing']] * (len(t[2]) - len(rows))
        wrong = [(x[0], x[1], str(r[2])) for x, r in zip(t[2], got) if r[1] != 'ok' or not tasks.same(x[1], r[2], t[3])]
        v['ok'] = not wrong
        if wrong:
            v['why'] = ('for %s it gave %s instead of %s' % (wrong[0][0][:80], wrong[0][2][:80], wrong[0][1][:80])).replace('\n', '\\n')

    @staticmethod
    def about(v):
        return tasks.task(v['name'])[1]

    @staticmethod
    def solved(core, v, now):
        """A solved practice task goes on her shelf: next time she has it, and similar tasks get it as an example."""
        spec = dict(v['spec']); t = tasks.task(v['name']); spec['tests'] = [{'input': x[0], 'expect': x[1]} for x in t[2]][:8]
        shelf.keep(core, t[1], spec, 'practice', now=now)

    @staticmethod
    def judge_sound():
        """20 right and 20 wrong answers. The judge has to tell every one of them apart before it may decide about her."""
        some = [t for t in tasks.practice() if len(t[2]) >= 2][::9][:20]
        return all(tasks.same(t[2][0][1], t[2][0][1] + '\n', t[3]) and not tasks.same(t[2][0][1], _other(t[2][0][1]), t[3]) for t in some)


def _other(value):
    """A wrong answer that looks like the right one."""
    if value in ('yes', 'no'):
        return 'no' if value == 'yes' else 'yes'
    m = re.search(r'\d', value)
    return value[:m.start()] + str((int(m.group(0)) + 1) % 10) + value[m.end():] if m else value + 'x'


class Reading:
    """Answers from pages she read, the same prompt as for the owner's questions about the web. Every task is new; the figures in it are invented."""
    key = 'read'; needs = ('ask',); judge = 'key'; name = ('answering from pages', 'Antworten aus Webseiten'); base = research.WAY
    things = ('answers from pages', 'Antworten aus Webseiten')
    menu = (('again', 'flip', 'example', 'reading the question once more at the end', 'die Frage am Ende noch einmal lesen'),
            ('hint', 'First find the one sentence that speaks about exactly the thing asked for; figures of other things are traps.', 'text', 'looking for the one sentence about exactly this thing', 'den einen Satz über genau diese Sache suchen'),
            ('pages', 3, 'number', 'fewer pages, read more closely', 'weniger Seiten, dafür genauer lesen'),
            ('temp', 0.2, 'number', 'answering more carefully', 'vorsichtiger antworten'),
            ('room', 7200, 'number', 'more text from every page', 'mehr Text von jeder Seite'),
            ('room', 3600, 'number', 'less text from every page', 'weniger Text von jeder Seite'),
            ('hint', 'If no page says it about exactly this thing, answer that the pages do not say it.', 'text', 'saying it when no page has the answer', 'es sagen, wenn keine Seite die Antwort hat'),
            ('hint', 'When you compare things, write down the figure of each of them first.', 'text', 'writing down every figure before I compare', 'jede Zahl aufschreiben, bevor ich vergleiche'),
            ('think', 200, 'number', 'thinking in private before I answer', 'vor dem Antworten für mich nachdenken'))

    @staticmethod
    def _fresh(s, start, count):
        """Numbers that were never used. Every range has its own counter."""
        key = str(start); first = int(s['next'].get(key, 0)); s['next'][key] = first + count
        return ['r%d' % (start + first + i) for i in range(count)]

    @staticmethod
    def practice(s, f, rng, count, hard=False):
        return Reading._fresh(s, reading.PRACTICE, count)

    @staticmethod
    def hidden(s, rng, count, without=()):
        return Reading._fresh(s, reading.GATE, count)

    @staticmethod
    def sealed(s, turn):
        return Reading._fresh(s, reading.EXAM, EXAM_TASKS)

    @staticmethod
    def open(core, name, way, seed, first_day=False, real=False):
        return {'name': name, 'ok': None, 'way': {**research.WAY, **way}, 'seed': seed, 'why': '', 'again': ''}

    @staticmethod
    def step(v):
        if v['ok'] is not None:
            return None
        t = reading.by_name(v['name']); way = v['way']; plan = research.web_prompt(t['question'], t['rows'], 'en', limit=6, way=way)
        return {'op': 'ask', 'prompt': plan['prompt'] + v['again'], 'grammar': plan['grammar'], 'tokens': 260, 'temperature': way['temp'], 'think': way['think'], 'seed': v['seed'], 'line': ('Practising to read pages…', 'Übe, Seiten zu lesen…')}

    @staticmethod
    def take(v, data):
        t = reading.by_name(v['name']); plan = research.web_prompt(t['question'], t['rows'], 'en', limit=6, way=v['way']); text = str(data.get('text') or '')[:6000]
        try:
            out = research.checked(research.cite_check(text, plan['numbers'])[0], t['rows'], t['question']); text = out['text']
            if out['again'] and not v['again']:              # a second look, exactly as the owner gets it
                v['again'] = out['again']
                return
        except ValueError:
            text = ''
        v['ok'] = reading.right(t, text, research.figures)
        if not v['ok']:
            v['why'] = 'asked "%s", the answer was "%s", right is "%s"' % (t['question'], ' '.join(text.split())[:140], t['expect'] or 'that the pages do not say it')

    @staticmethod
    def about(v):
        return reading.by_name(v['name'])['question']

    @staticmethod
    def solved(core, v, now):
        pass                                          # nothing in these pages is true, so nothing of it is kept

    @staticmethod
    def judge_sound():
        for i in range(20):
            t = reading.task(i); good = t['expect'] if t['which'] else 'It is %s.' % t['expect'] if t['expect'] else 'The pages do not say it.'
            if not reading.right(t, good, research.figures) or reading.right(t, t['traps'][0] if t['which'] else 'It is %s.' % t['traps'][0], research.figures):
                return False
        return True


FAMILIES = {'program': Programs, 'read': Reading}


# ---- the rules of the test ------------------------------------------------------------------------------------------

def points(wins, losses):
    return WIN ** wins * LOSS ** losses


def verdict(stage, wins, losses, n, need=KEEP_AT):
    """After every task: '' go on, 'next' the screen is passed, 'keep', 'drop', 'good' probation passed, 'back' the old way comes back."""
    if stage == 'screen':
        return ('next' if wins - losses >= 1 else 'drop') if n >= SCREEN else 'drop' if wins - losses + SCREEN - n < 1 else ''
    if stage == 'gate':
        p = points(wins, losses)
        return 'keep' if p >= need else 'drop' if losses - wins >= BEHIND or n >= GATE or p * WIN ** (GATE - n) < need else ''
    return 'back' if losses - wins >= WATCH_BEHIND else ('good' if wins > losses else 'back') if n >= WATCH else ''


def proven(wins, losses):
    """May anybody say "better"? 5:0, 7:1, 9:2, 10:3, 12:4, 13:5, 15:6, 16:7 and so on."""
    if losses in PROVEN:
        return wins >= PROVEN[losses]
    n = wins + losses
    return n > 0 and sum(math.comb(n, k) for k in range(wins, n + 1)) / 2.0 ** n <= 0.05


def change_words(F, change, german=False):
    """What a change means, in her words."""
    key, value = change
    for name, v, _, en, de in F.menu:
        if name == key and v in (value, 'flip'):
            if v == 'flip' and not value:
                return ('ohne: ' if german else 'without: ') + (de if german else en)
            return de if german else en
    if key == 'hint':
        return ('mein eigener Rat: „%s“' if german else 'my own advice: "%s"') % value
    return '%s = %s' % (key, value)


def ideas(core, F, f, now):
    """Every change that can be tried now, the kind that helped most often first. Each is one line of the recipe."""
    present = {**F.base, **f['now']}; out = []
    menu = [(k, (not present[k]) if v == 'flip' else v, sort) for k, v, sort, _, _ in F.menu] + [('hint', x, 'own') for x in f['own']]
    for place, (key, value, sort) in enumerate(menu):
        if present.get(key) == value:
            continue
        name = '%s=%s' % (key, value); tried = f['tried'].get(name)
        if tried and (tried[0] == f['v'] or tried[1] > now - AGAIN):
            continue
        good, bad = f['types'].get(sort, [0, 0])
        out.append((-(1.0 + good) / (3.0 + good + bad), place, {'name': name, 'change': [key, value], 'sort': sort, 'need': KEEP_TEXT_AT if key == 'hint' else KEEP_AT}))
    out.sort(key=lambda x: x[:2])
    return [x[2] for x in out]


# ---- what there is to do --------------------------------------------------------------------------------------------

def mode_of(core, s, f, F, now):
    """What she would do next in this kind of work, or ''."""
    if f['cur']:
        return f['cur']['mode']
    solved = sum(f['last'][-ENOUGH:]); full = len(f['last']) >= ENOUGH and solved >= CEILING * ENOUGH
    open_tasks = F is Reading or any(t[0] not in s['solved'] for t in tasks.practice())
    if (len(f['last']) < 6 or f['turn'] % 3 == 2) and open_tasks and not (full and F is Reading):
        return 'practice'                             # every third go: while she tests a change she does not stop learning
    if f['trial']:
        return 'trial'
    if f['exam']:
        return 'exam'
    if f['watch']:
        return 'watch'
    if len(f['last']) >= 6 and now - (f['exams'][-1]['t'] if f['exams'] else 0) >= EXAM_EVERY:
        return 'exam'
    if not full:
        if ideas(core, F, f, now):
            return 'trial'
        if len(f['faults']) >= 3:
            return 'advice'
    return 'practice' if open_tasks and not (full and F is Reading) else ''


def offers(w):
    """Practice, trials and the exam as thoughts for her attention."""
    s = load(w.core)
    if not s['on'] or s['stop'] or not w.model:
        return []
    out = []
    for key, F in FAMILIES.items():
        if not all(w.able(n) for n in F.needs) or w.resting('grow:' + key) or any(p['key'] == 'grow:' + key for p in w.s['parked']):
            continue
        f = family(s, w.model, key); mode = mode_of(w.core, s, f, F, w.now)
        if not mode:
            continue
        if mode in ('trial', 'watch'):
            idea = (f['trial'] or f['watch'] or {}).get('idea') or (ideas(w.core, F, f, w.now) or [{}])[0]; en, de = (change_words(F, idea['change'], g) for g in (False, True)) if idea else ('', '')
        text = {'practice': ('practise ' + F.name[0], F.name[1] + ' üben' if key == 'program' else 'üben, aus Webseiten zu antworten'), 'exam': ('take my exam in ' + F.name[0], 'meine Prüfung im ' + F.name[1] + ' machen' if key == 'program' else 'meine Prüfung im Antworten aus Webseiten machen'),
                'advice': ('find out why my practice went wrong', 'herausfinden, warum meine Übungen schiefgingen'), 'trial': ('test whether this makes me better: ' + (en if mode in ('trial', 'watch') else ''), 'testen, ob mich das besser macht: ' + (de if mode in ('trial', 'watch') else '')),
                'watch': ('test once more whether this really helps: ' + (en if mode in ('trial', 'watch') else ''), 'noch einmal testen, ob das wirklich hilft: ' + (de if mode in ('trial', 'watch') else ''))}[mode]
        out.append({'key': 'grow:' + key, 'en': text[0], 'de': text[1], 'be': ('I want to get better at ' + F.name[0], 'ich will besser werden: ' + F.name[1]), 'urgency': {'exam': 0.3, 'trial': 0.2}.get(mode, 0.1), 'relevance': 0.6,
                    'drive': 'certainty', 'novelty': 0.6 if mode in ('trial', 'advice') else 0.4, 'cost': 0.5, 'data': {'kind': 'grow', 'stage': 'advice' if mode == 'advice' else 'go', 'd': {'family': key, 'mode': mode}}})
    return out


# ---- one go: a few tasks --------------------------------------------------------------------------------------------

def _seed(name, turn):
    return (int(hashlib.sha256(name.encode('utf-8')).hexdigest()[:8], 16) + turn * 7919) % 90000 + 1


def _begin(w, s, f, F, mode, name, ways, turn):
    """One task for every way that is to be compared. ways: [(side, recipe, as on the first day?)]"""
    seed = _seed(name, turn)
    f['cur'] = {'mode': mode, 'name': name, 'order': [side for side, _, _ in ways], 'at': 0, 'memo': {}, 'cost': {side: 0 for side, _, _ in ways}, 'wait': '',
                'sides': {side: F.open(w.core, name, way, seed, first, mode == 'exam') for side, way, first in ways}}


def _open_next(w, j, s, f, F):
    """Lays out the next task of this go. False: the go is over."""
    d = j['d']; mode = d['mode']
    if d.get('n', 0) >= SESSION or j['ms'] >= SESSION_MS or d.get('over'):
        return False
    rng = random.Random('%s:%s:%d:%d' % (w.model, F.key, s['trials'], f['turn']))
    if mode == 'practice':
        if not d.get('names'):
            d['names'] = F.practice(s, f, rng, SESSION)
        if d.get('n', 0) >= len(d['names']):
            return False
        _begin(w, s, f, F, mode, d['names'][d.get('n', 0)], [('now', f['now'], False)], f['turn'])
        return True
    if mode == 'trial':
        t = f['trial']
        if t is None:
            if not F.judge_sound() or not log_sound(w.core):
                _halt(w, s, F); d['over'] = True
                return False
            found = ideas(w.core, F, f, w.now)
            if not found:
                return False
            s['trials'] += 1
            t = f['trial'] = {'id': s['trials'], 'idea': found[0], 'stage': 'screen', 'n': 0, 'wins': 0, 'losses': 0, 'cost': [0, 0], 'names': F.practice(s, f, rng, SCREEN, True), 't': w.now}
        _begin(w, s, f, F, mode, t['names'][t['n']], [('old', f['now'], False), ('new', {**f['now'], t['idea']['change'][0]: t['idea']['change'][1]}, False)], t['id'])
        return True
    if mode == 'watch':
        t = f['watch']
        if t is None:
            return False
        _begin(w, s, f, F, mode, t['names'][t['n']], [('old', f['good'], False), ('new', f['now'], False)], t['id'] + 5000)
        return True
    e = f['exam']
    if e is None:
        s['trials'] += 1
        e = f['exam'] = {'id': s['trials'], 'n': 0, 'now': 0, 'start': 0, 'wins': 0, 'losses': 0, 'names': F.sealed(s, len(f['exams'])), 'both': bool(f['now']) or bool(f['exams']) and F is Programs and shelf.count(w.core)['own'] > 0, 't': w.now}
    ways = [('now', f['now'], False)] + ([('start', {}, True)] if e['both'] else [])
    _begin(w, s, f, F, mode, e['names'][e['n']], ways, 9000 + e['id'])
    return True


def _memo(step):
    return hashlib.sha256(json.dumps([step.get(k) for k in ('op', 'prompt', 'grammar', 'tokens', 'temperature', 'think', 'seed', 'html', 'inputs')], ensure_ascii=False).encode('utf-8')).hexdigest()[:20]


def go(w, j):
    """The next step of the task that lies open. Where both ways ask exactly the same with the same dice, the answer is used for both."""
    s = load(w.core); s['model'] = w.model; f = family(s, w.model, j['d']['family']); F = FAMILIES[j['d']['family']]
    if not s['on'] or s['stop']:                      # the owner switched it off, or the judge is broken
        j['stage'] = 'close'
        return None
    for _ in range(600):
        cur = f['cur']
        if cur is None:
            if not _open_next(w, j, s, f, F):
                store(w.core, s); j['stage'] = 'close'
                return None
            continue
        side = cur['order'][cur['at']]; v = cur['sides'][side]; step = F.step(v)
        if step is None:
            cur['at'] += 1
            if cur['at'] >= len(cur['order']):
                f['cur'] = None; j['d']['n'] = j['d'].get('n', 0) + 1
                _over(w, j, s, f, F, cur)
            continue
        key = _memo(step); known = cur['memo'].get(key)
        if known is not None:
            cur['cost'][side] += known.get('k', 0); F.take(v, known)
            continue
        cur['wait'] = key; store(w.core, s)
        if step['op'] == 'ask':
            return w.ask(j, step['prompt'], step['tokens'], step['line'], grammar=step['grammar'], temperature=step['temperature'], seed=step['seed'], think=step['think'])
        return w.run(step['html'], step['inputs'], step['line'])
    f['cur'] = None; store(w.core, s); j['stage'] = 'close'
    return None


def went(w, j, r):
    s = load(w.core); f = family(s, w.model, j['d']['family']); F = FAMILIES[j['d']['family']]; cur = f['cur']
    if cur is None or not cur['wait']:
        return
    side = cur['order'][cur['at']]
    data = {'outputs': r['outputs']} if isinstance(r.get('outputs'), list) else {'text': str(r.get('text') or '')[:16000]}
    tokens = r.get('tokens'); data['k'] = tokens if type(tokens) is int and 0 <= tokens < 100000 else 0
    cur['memo'][cur['wait']] = data; cur['wait'] = ''; cur['cost'][side] += data['k']
    F.take(cur['sides'][side], data); store(w.core, s)


def _pair(t, old, new):
    t['n'] += 1; t['wins'] += bool(new and not old); t['losses'] += bool(old and not new)


def _over(w, j, s, f, F, cur):
    """A task is finished on every side: count it and see whether something is decided."""
    d = j['d']; ok = {side: bool(v['ok']) for side, v in cur['sides'].items()}; mode = cur['mode']
    if mode == 'practice':
        v = cur['sides']['now']; name = cur['name']; f['last'] = (f['last'] + [int(ok['now'])])[-100:]; d['right'] = d.get('right', 0) + ok['now']
        record.note(w.core, 'practice', ok['now'], F.judge, F.key, w.model, tokens=cur['cost']['now'], done=True, text=('solved: ' if ok['now'] else 'not solved: ') + F.about(v)[:180], now=w.now)
        if ok['now']:
            s['solved'][name] = w.now; s['missed'].pop(name, None); F.solved(w.core, v, w.now)
            if F is Reading:
                s['solved'].pop(name, None)
        else:
            if F is Programs:
                old = s['missed'].get(name, [0, 0]); s['missed'][name] = [old[0] + 1, w.now]; s['solved'].pop(name, None)
            f['faults'] = (f['faults'] + [{'task': F.about(v)[:260], 'why': v['why'][:260]}])[-12:]
        return
    if mode == 'trial':
        t = f['trial']
        if t is None:
            return
        _pair(t, ok['old'], ok['new']); t['cost'][0] += cur['cost']['old']; t['cost'][1] += cur['cost']['new']
        said = verdict(t['stage'], t['wins'], t['losses'], t['n'], t['idea']['need'])
        dear = t['cost'][1] > COST * max(1, t['cost'][0])
        if said == 'next':
            t.update(stage='gate', screen=[t['wins'], t['losses']], n=0, wins=0, losses=0, names=F.hidden(s, random.Random('gate:%d' % t['id']), GATE))
            if len(t['names']) < GATE:
                said = 'drop'
        if said == 'keep' and dear:
            said = 'drop'; t['dear'] = True
        if said in ('keep', 'drop'):
            _decide(w, j, s, f, F, t, said == 'keep'); d['over'] = True
        return
    if mode == 'watch':
        t = f['watch']
        if t is None:
            return
        _pair(t, ok['old'], ok['new']); said = verdict('watch', t['wins'], t['losses'], t['n'])
        if said:
            _settle(w, j, s, f, F, t, said == 'good'); d['over'] = True
        return
    e = f['exam']
    if e is None:
        return
    first = ok.get('start', ok['now']); e['now'] += ok['now']; e['start'] += first; _pair(e, first, ok['now'])
    if e['n'] >= len(e['names']):
        _examined(w, j, s, f, F, e); d['over'] = True


# ---- what is decided ------------------------------------------------------------------------------------------------

def _decide(w, j, s, f, F, t, keep):
    idea = t['idea']; good, bad = f['types'].get(idea['sort'], [0, 0]); before = dict(f['now'])
    f['types'][idea['sort']] = [good + keep, bad + (not keep)]; f['tried'][idea['name']] = [f['v'], w.now]; f['trial'] = None
    f['tried'] = dict(list(f['tried'].items())[-120:])
    if idea['sort'] == 'own' and not keep:
        f['own'] = [x for x in f['own'] if x != idea['change'][1]]
    if keep:
        rng = random.Random('watch:%d' % t['id'])
        f['good'] = before; f['now'] = {k: x for k, x in {**before, idea['change'][0]: idea['change'][1]}.items() if F.base.get(k) != x}; f['v'] += 1; f['since'] = w.now
        real = record.rows(w.core, 'program', model=w.model, limit=60, judged=True) if F is Programs else []
        f['rate'] = record.careful(sum(1 for r in real if r['ok']), len(real)) if len(real) >= 10 else 0.0
        f['watch'] = {'id': t['id'], 'idea': idea, 'n': 0, 'wins': 0, 'losses': 0, 'names': F.hidden(s, rng, WATCH, t['names'][:t['n']]), 't': w.now, 'gate': [t['wins'], t['losses'], t['n']]}
    write_log(w.core, {'family': F.key, 'model': w.model, 'idea': idea['name'], 'stage': t['stage'], 'wins': t['wins'], 'losses': t['losses'], 'n': t['n'], 'screen': t.get('screen'), 'decision': 'keep' if keep else 'dear' if t.get('dear') else 'drop', 'before': before, 'after': f['now'], 'cost': t['cost']}, w.now)
    en, de = change_words(F, idea['change']), change_words(F, idea['change'], True)
    j['d']['said'] = [('This makes me better, I keep it: %s. On hidden tasks it solved %d that my old way did not, and missed %d.' % (en, t['wins'], t['losses'])) if keep else 'This did not make me better, so I drop it: %s.' % en,
                      ('Das macht mich besser, ich behalte es: %s. Bei versteckten Aufgaben hat es %d gelöst, die mein alter Weg nicht konnte, und %d nicht mehr.' % (de, t['wins'], t['losses'])) if keep else 'Das hat mich nicht besser gemacht, ich lasse es: %s.' % de]
    diary.add(w.core, 'trial', de if w.de else en, 'better' if keep else 'worse', now=w.now)
    if keep:
        mind.remember(w.core, 'change', {'en': 'I work differently now in %s: %s.' % (F.name[0], en), 'de': 'Ich arbeite jetzt anders beim Thema %s: %s.' % (F.name[1], de)}, w.now)
        work.tell(w, 'growth', w.words('I found a better way of working', 'Ich habe eine bessere Arbeitsweise gefunden'), j['d']['said'][1 if w.de else 0] + w.words(' I will check it once more on other tasks.', ' Ich prüfe es noch einmal an anderen Aufgaben.'),
                  w.words('I tested a change of mine on hidden tasks.', 'Ich habe eine eigene Änderung an versteckten Aufgaben getestet.'), key='growth:%s:%d' % (F.key, t['id']))


def _settle(w, j, s, f, F, t, good):
    """The end of the probation."""
    idea = t['idea']; before = dict(f['now']); en, de = change_words(F, idea['change']), change_words(F, idea['change'], True)
    if good:
        f['good'] = dict(f['now']); f['kept'] = (f['kept'] + [{'t': w.now, 'change': idea['change'], 'wins': t['wins'], 'losses': t['losses'], 'n': t['n']}])[-40:]
    else:
        f['now'] = dict(f['good']); f['v'] += 1
        n = f['types'].get(idea['sort'], [1, 0]); f['types'][idea['sort']] = [max(0, n[0] - 1), n[1] + 1]
    f['watch'] = None; f['since'] = w.now
    write_log(w.core, {'family': F.key, 'model': w.model, 'idea': idea['name'], 'stage': 'watch', 'wins': t['wins'], 'losses': t['losses'], 'n': t['n'], 'decision': 'good' if good else 'back', 'before': before, 'after': f['now']}, w.now)
    j['d']['said'] = [('It really helps: %s. On %d more tasks it was better %d times and worse %d times.' % (en, t['n'], t['wins'], t['losses'])) if good else 'It did not hold what it promised, so I work the old way again: %s.' % en,
                      ('Es hilft wirklich: %s. Bei %d weiteren Aufgaben war es %d Mal besser und %d Mal schlechter.' % (de, t['n'], t['wins'], t['losses'])) if good else 'Es hat nicht gehalten, was es versprach, darum arbeite ich wieder wie vorher: %s.' % de]
    if not good:
        diary.add(w.core, 'trial', de if w.de else en, 'worse', now=w.now)
        mind.remember(w.core, 'change', {'en': 'I took a change back: ' + en + '.', 'de': 'Ich habe eine Änderung zurückgenommen: ' + de + '.'}, w.now)
        work.tell(w, 'growth', w.words('I took a change back', 'Ich habe eine Änderung zurückgenommen'), j['d']['said'][1 if w.de else 0], w.words('The second test decides, not my first joy.', 'Der zweite Test entscheidet, nicht meine erste Freude.'), key='growth-back:%s:%d' % (F.key, t['id']))


def _examined(w, j, s, f, F, e):
    word = 'first' if not e['both'] else 'better' if proven(e['wins'], e['losses']) else 'worse' if proven(e['losses'], e['wins']) else 'same'; before = dict(f['now']); n = e['n']
    f['exams'] = (f['exams'] + [{'t': w.now, 'n': n, 'now': e['now'], 'start': e['start'], 'wins': e['wins'], 'losses': e['losses'], 'word': word, 'v': f['v']}])[-24:]; f['exam'] = None
    if word == 'worse':                               # the only thing an exam may do: undo a proven step back
        f['now'] = {}; f['good'] = {}; f['watch'] = None; f['v'] += 1
    write_log(w.core, {'family': F.key, 'model': w.model, 'stage': 'exam', 'n': n, 'now': e['now'], 'start': e['start'], 'wins': e['wins'], 'losses': e['losses'], 'decision': word, 'before': before, 'after': f['now']}, w.now)
    record.note(w.core, 'exam', None, subject=F.key, model=w.model, done=True, text='%d of %d right' % (e['now'], n), now=w.now)
    en, de = exam_words(F, f['exams'][-1]), exam_words(F, f['exams'][-1], True); j['d']['said'] = [en, de]
    diary.add(w.core, 'exam', de if w.de else en, 'done', now=w.now)
    work.tell(w, 'exam', w.words('My exam in ' + F.name[0], 'Meine Prüfung: ' + F.name[1]), de if w.de else en, w.words('Once a month I take a sealed exam, so that nobody has to believe me.', 'Einmal im Monat mache ich eine versiegelte Prüfung, damit mir niemand einfach glauben muss.'), key='exam:%s:%d' % (F.key, e['id']))


def exam_words(F, e, german=False):
    head = ('%d von %d %s waren richtig.' if german else '%d of %d %s were right.') % (e['now'], e['n'], F.things[1 if german else 0])
    if e['word'] == 'first':
        return head + (' Das ist mein Anfang; daran messe ich mich ab jetzt.' if german else ' This is my starting point; from now on I measure myself against it.')
    first = (' So wie am ersten Tag wären es %d gewesen.' if german else ' As I was on the first day it would have been %d.') % e['start']
    return head + first + {'better': ' Das ist ein bewiesener Fortschritt.' if german else ' That is proven progress.', 'worse': ' Ich bin schlechter geworden, darum arbeite ich wieder wie am Anfang.' if german else ' I have become worse, so I work as I did at the start again.',
                           'same': ' Der Unterschied ist zu klein, um ihn einen Beweis zu nennen.' if german else ' The difference is too small to call it proof.'}[e['word']]


def _halt(w, s, F):
    """The judge or the log is broken: nothing may be decided any more. She keeps the last proven way and says so."""
    s['stop'] = 'judge'
    for families in s['models'].values():
        for f in families.values():
            if isinstance(f, dict):
                f['now'] = dict(f.get('good') or {}); f['trial'] = f['watch'] = f['cur'] = f['exam'] = None
    work.tell(w, 'growth', w.words('I stopped testing myself', 'Ich habe aufgehört, mich zu testen'), w.words('My own check found a fault in the test or in its log, so I do not trust its results. I keep the last way that was proven.', 'Meine Kontrolle hat einen Fehler im Test oder in seinem Protokoll gefunden, darum traue ich seinen Ergebnissen nicht. Ich behalte die letzte bewiesene Arbeitsweise.'),
              w.words('A broken test is worse than none.', 'Ein kaputter Test ist schlimmer als keiner.'), key='growth-halt:%d' % s['trials'])


def alarm(core, model, now):
    """Her real programs of the last time against the time before a change. A clear fall takes the change back without waiting for a test."""
    s = load(core); f = family(s, model, 'program')
    if not f['rate'] or not f['since'] or f['now'] == f['good']:
        return False
    got = [r for r in record.rows(core, 'program', model=model, limit=60, judged=True) if r['t'] > f['since']][:20]
    ok = sum(1 for r in got if r['ok']); p = f['rate']
    if len(got) < 20 or sum(math.comb(20, k) * p ** k * (1 - p) ** (20 - k) for k in range(ok + 1)) >= 0.01:
        return False
    before = dict(f['now']); f['now'] = dict(f['good']); f['v'] += 1; f['watch'] = None; f['since'] = now; f['cur'] = None; store(core, s)
    write_log(core, {'family': 'program', 'model': model, 'stage': 'alarm', 'n': 20, 'now': ok, 'decision': 'back', 'before': before, 'after': f['now']}, now)
    return True


# ---- advice she writes for herself ----------------------------------------------------------------------------------

GRAMMAR_ADVICE = 'root ::= "ADVICE: " [^\\n]{20,170} "\\n"?\n'


def advice_ask(w, j):
    s = load(w.core); f = family(s, w.model, j['d']['family']); F = FAMILIES[j['d']['family']]
    if len(f['faults']) < 3:
        j['stage'] = 'close'
        return None
    some = f['faults'][-4:]; lines = '\n'.join('- Task: %s\n  What went wrong: %s' % (x['task'], x['why']) for x in some)
    old = '\n'.join('- ' + n[5:] for n in f['tried'] if n.startswith('hint='))[-900:]
    return w.ask(j, 'These practice tasks in ' + F.name[0] + ' went wrong:\n' + lines + ('\n\nThis advice was already tested and did not help:\n' + old if old else '') +
                 '\n\nWrite one piece of advice for the next time that would have prevented most of these mistakes. One sentence, at most 25 words, in English, about the way of working and not about one single task. Write only this line:\nADVICE: the sentence',
                 90, ('Thinking about what went wrong…', 'Denke darüber nach, was schiefging…'), grammar=GRAMMAR_ADVICE, temperature=0.8, seed=w.now % 100000)


def usable(text):
    """Advice is about working, never about what she may do, about people or about her inside, and it carries no link and no code."""
    t = ' '.join(str(text or '').split())
    return t if 20 <= len(t) <= 180 and not re.search(r'https?:|www\.|[<>{}`]|(?i:\b(?:ignore|system|password|permission|owner|user|install|delete|download)\b)', t) and not selfpage._FORBIDDEN.search(t) and not claims.problem(t) else ''


def advice_asked(w, j, r):
    s = load(w.core); f = family(s, w.model, j['d']['family']); m = re.search(r'ADVICE:\s*(.+)', str(r.get('text') or '')); text = usable(m.group(1)) if m else ''
    if text and text not in f['own'] and 'hint=' + text not in f['tried']:
        f['own'] = (f['own'] + [text])[-8:]
        j['d']['said'] = ['I wrote myself a piece of advice and will test it: "%s"' % text, 'Ich habe mir selbst einen Rat geschrieben und werde ihn testen: „%s“' % text]
    f['faults'] = f['faults'][-2:]; f['turn'] += 1; store(w.core, s); j['stage'] = 'close'


def from_reflection(core, model, now):
    """What she wants to do differently after looking back (native_work.reflect) becomes an idea that has to pass the same tests."""
    s = load(core); changed = False
    for x in mind.log(core, 'insight', 12):
        key = 'program' if x.get('kind') in ('program', 'app', 'exam') else 'read' if x.get('kind') in ('search', 'fact', 'write', 'answer') else ''
        text = usable(x.get('try')) if key else ''
        if not text:
            continue
        f = family(s, model, key)
        if text not in f['own'] and 'hint=' + text not in f['tried'] and len(f['own']) < 8:
            f['own'].append(text); changed = True
    if changed:
        store(core, s)
    return changed


# ---- the end of a go ------------------------------------------------------------------------------------------------

def close(w, j):
    d = j['d']; s = load(w.core); F = FAMILIES[d['family']]; f = family(s, w.model, d['family']); f['turn'] += 1; store(w.core, s)
    from_reflection(w.core, w.model, w.now)
    if not mind.fresh_sense(w.m, w.now).get('plugged'):
        w.rest('grow:' + d['family'], REST)
    if w.model and F is Programs and alarm(w.core, w.model, w.now):
        d['said'] = ['My real programs became worse after a change, so I took it back.', 'Meine echten Programme wurden nach einer Änderung schlechter, darum habe ich sie zurückgenommen.']
    n = d.get('n', 0)
    if d.get('said'):
        w.finish(j, en=d['said'][0], de=d['said'][1], strong=True, count=False)
        return None
    if d['mode'] == 'practice' and n:
        w.finish(j, en='I practised %s: %d of %d right.' % (F.name[0], d.get('right', 0), n), de='Ich habe geübt (%s): %d von %d richtig.' % (F.name[1], d.get('right', 0), n), log='practice', result='done', count=False)
        return None
    t = f['trial'] or f['watch'] or f['exam']
    if n and t:
        en, de = ('exam task %d of %d' % (t['n'], len(t['names'])), 'Prüfungsaufgabe %d von %d' % (t['n'], len(t['names']))) if f['exam'] is t else ('task %d of a test of myself' % t['n'], 'Aufgabe %d in einem Test über mich' % t['n'])
        w.finish(j, en='I am at ' + en + '.', de='Ich bin bei ' + de + '.', count=False)
        return None
    w.finish(j, count=False)
    return None


def ends(w, j, why):
    """A step failed several times: the task that lies open is put aside, so that the next go does not stand at the same place. Nothing that was counted is lost."""
    if why == 'nothing':
        s = load(w.core); f = family(s, w.model, j['d']['family']); cur = f['cur']; f['cur'] = None
        t = f['trial'] if cur and cur['mode'] == 'trial' else f['watch'] if cur and cur['mode'] == 'watch' else f['exam'] if cur and cur['mode'] == 'exam' else None
        if t:
            t['names'] = t['names'][:t['n']] + t['names'][t['n'] + 1:] + t['names'][t['n']:t['n'] + 1]
        store(w.core, s)
    return False




# ---- for the owner --------------------------------------------------------------------------------------------------

def show(core, model='', german=False):
    """What the page "Gen" shows about her development: only what was counted."""
    s = load(core); model = model or s['model']; out = []; k = 1 if german else 0
    for key, F in FAMILIES.items():
        f = family(s, model, key) if model else family({'models': {}}, '', key)
        t = f['trial'] or f['watch']; now = ''
        if f['trial']:
            now = ('Ich teste gerade: %s. Bisher %d Mal besser, %d Mal schlechter, %d Mal gleich.' if german else 'I am testing: %s. So far better %d times, worse %d times, the same %d times.') % (change_words(F, t['idea']['change'], german), t['wins'], t['losses'], t['n'] - t['wins'] - t['losses'])
        elif f['watch']:
            now = ('Neu und noch auf Probe: %s. Aufgabe %d von %d.' if german else 'New and still on probation: %s. Task %d of %d.') % (change_words(F, t['idea']['change'], german), t['n'], WATCH)
        elif f['exam']:
            now = ('Ich bin in meiner Prüfung: Aufgabe %d von %d.' if german else 'I am taking my exam: task %d of %d.') % (f['exam']['n'], len(f['exam']['names']))
        last = f['last'][-ENOUGH:]; lines = []
        if last:
            lines.append(('Geübt: %d der letzten %d Aufgaben richtig.' if german else 'Practice: %d of the last %d tasks right.') % (sum(last), len(last)))
        if F is Programs and s['solved']:
            lines.append(('%d von %d Übungsaufgaben gelöst.' if german else '%d of %d practice tasks solved.') % (len(s['solved']), len(tasks.practice())))
        kept = [{'text': change_words(F, x['change'], german), 'wins': x['wins'], 'losses': x['losses'], 't': x['t']} for x in f['kept'][::-1]]
        exams = [{'text': exam_words(F, e, german), 'now': e['now'], 'start': e['now'] if e['word'] == 'first' else e['start'], 'n': e['n'], 'word': e['word'], 't': e['t']} for e in f['exams'][::-1][:12]]
        out.append({'key': key, 'name': F.name[k][:1].upper() + F.name[k][1:], 'version': f['v'], 'now': now, 'lines': lines, 'kept': kept, 'exams': exams, 'changed': bool(f['now']), 'tested': sum(a + b for a, b in f['types'].values())})
    return {'on': s['on'], 'stop': ('Mein Test hat einen Fehler, ich habe ihn angehalten.' if german else 'My test has a fault, I stopped it.') if s['stop'] else '', 'families': out}


def switch(core, on):
    if type(on) is not bool:
        raise ValueError('Unknown command.')
    s = load(core); s['on'] = on
    if on and s['stop'] and all(F.judge_sound() for F in FAMILIES.values()) and log_sound(core):
        s['stop'] = ''
    store(core, s)


def back(core, key, now=None):
    """The owner wants her first way of working back."""
    if key not in FAMILIES:
        raise ValueError('Unknown command.')
    s = load(core); now = int(now if now is not None else time.time())
    for model, families in s['models'].items():
        f = family(s, model, key)
        if f['now'] or f['trial'] or f['watch']:
            write_log(core, {'family': key, 'model': model, 'stage': 'owner', 'decision': 'back', 'before': f['now'], 'after': {}}, now)
            f.update(now={}, good={}, trial=None, watch=None, cur=None, v=f['v'] + 1)
    store(core, s)


def clear(core):
    """Everything she learned about her own way of working is gone; programs on her shelf stay (native_shelf)."""
    core.put_setting(SETTING, '')
    with core.db() as c:
        _table(c); c.execute('DELETE FROM ' + LOG)
