"""Update 78: her record. What she really got right and wrong, how long her work really takes, and what she promised.

Every number she says about herself comes from here. A result counts as right or wrong only when something outside her judged it:
a test that ran, an exact calculation, a second source, an answer key, or the owner's correction. What she thinks of her own work is
never a judge. Nothing here asks a model or opens the network. Subjects and texts are kept sealed like every note; only the kind of
work, the time and the result stand in plain columns, so that the numbers can be counted without opening everything.
"""
import json
import math
import re
import time
from fractions import Fraction

TABLE = 'own_record78'
PROMISES = 'own_promises78'
ROWS_MAX = 4000            # about a year of real work; when it is full the oldest successes go first, failures teach longer
PROMISES_MAX = 300
ENOUGH = 20                # from so many judged results of a kind she speaks about how good she is at it
JUDGES = ('test', 'sum', 'source', 'key', 'owner')
# kind: (English, German, does the result depend on the thinking model?)
KINDS = {
    'sum': ('calculations', 'Rechnungen', True),
    'program': ('programs', 'Programme', True),
    'app': ('small apps', 'kleine Apps', True),
    'fact': ('facts I noted from the web', 'Fakten, die ich aus dem Web notiert habe', False),
    'recall': ('finding my own notes again', 'eigene Notizen wiederfinden', False),
    'exam': ('exam tasks', 'Prüfungsaufgaben', True),
    'practice': ('practice tasks', 'Übungsaufgaben', True),
    'know': ('questions from my own head', 'Fragen aus dem Kopf', True),
    'answer': ('answers in the chat', 'Antworten im Chat', True),
    'search': ('searches of my own', 'eigene Suchen', False),
    'plan': ('plans', 'Pläne', True),
    'write': ('texts of my own', 'eigene Texte', True),
    'reply': ('replies to you', 'Antworten an dich', False),
}


def _tables(c):
    c.execute('CREATE TABLE IF NOT EXISTS ' + TABLE + '(id INTEGER PRIMARY KEY AUTOINCREMENT,t INTEGER NOT NULL,kind TEXT NOT NULL,ok INTEGER,done INTEGER,ms INTEGER NOT NULL DEFAULT 0,body BLOB NOT NULL)')
    c.execute('CREATE INDEX IF NOT EXISTS ' + TABLE + '_kind ON ' + TABLE + '(kind,id)')
    c.execute('CREATE TABLE IF NOT EXISTS ' + PROMISES + '(id INTEGER PRIMARY KEY AUTOINCREMENT,made INTEGER NOT NULL,due INTEGER NOT NULL,ended INTEGER NOT NULL DEFAULT 0,state TEXT NOT NULL,body BLOB NOT NULL)')


def _kind(kind):
    if kind not in KINDS:
        raise ValueError('Unknown kind of result.')
    return kind


def _number(value, low, high):
    return min(high, max(low, float(value))) if isinstance(value, (int, float)) and not isinstance(value, bool) and math.isfinite(value) else None


def note(core, kind, ok=None, judge='', subject='', model='', sure=None, ms=0, tokens=0, done=None, text='', now=None):
    """Adds one result. ok: True/False only together with a judge from JUDGES; done: did the job come to an end at all. Returns its number."""
    _kind(kind)
    if ok is not None and (type(ok) is not bool or judge not in JUDGES):
        raise ValueError('A result needs a judge outside of her.')
    body = {'s': str(subject or '')[:120], 'j': judge if ok is not None else '', 'm': str(model or '')[:80], 'k': max(0, int(tokens or 0)), 'n': str(text or '')[:300]}
    level = _number(sure, -100.0, 0.0)
    if level is not None:
        body['u'] = round(level, 4)
    ms = max(0, min(int(ms or 0), 86400000))
    now = int(now if now is not None else time.time())
    with core.db() as c:
        _tables(c)
        ident = c.execute('INSERT INTO ' + TABLE + '(t,kind,ok,done,ms,body) VALUES(?,?,?,?,?,?)',
                          (now, kind, None if ok is None else int(ok), None if done is None else int(bool(done)), ms, core.seal_text(json.dumps(body, ensure_ascii=False)))).lastrowid
        over = c.execute('SELECT COUNT(*) FROM ' + TABLE).fetchone()[0] - ROWS_MAX
        if over > 0:
            over += 100          # a little room, so that not every new row has to clear up
            gone = c.execute('DELETE FROM ' + TABLE + ' WHERE id IN (SELECT id FROM ' + TABLE + ' WHERE ok IS NULL OR ok=1 ORDER BY id LIMIT ?)', (over,)).rowcount
            if gone < over:
                c.execute('DELETE FROM ' + TABLE + ' WHERE id IN (SELECT id FROM ' + TABLE + ' ORDER BY id LIMIT ?)', (over - gone,))
    return ident


def correct(core, ident, ok, judge='owner'):
    """A result turns out to be different after all, for example because the owner found the fault her tests missed."""
    if type(ok) is not bool or judge not in JUDGES:
        raise ValueError('A result needs a judge outside of her.')
    with core.db() as c:
        _tables(c)
        row = c.execute('SELECT body FROM ' + TABLE + ' WHERE id=?', (int(ident),)).fetchone()
        if not row:
            return False
        body = json.loads(row[0]); body['j'] = judge
        c.execute('UPDATE ' + TABLE + ' SET ok=?,body=? WHERE id=?', (int(ok), core.seal_text(json.dumps(body, ensure_ascii=False)), int(ident)))
    return True


def _row(raw):
    ident, t, kind, ok, done, ms, body = raw
    try:
        b = json.loads(body)
    except ValueError:
        b = {}
    return {'id': ident, 't': t, 'kind': kind, 'ok': None if ok is None else bool(ok), 'done': None if done is None else bool(done), 'ms': ms, 'subject': b.get('s', ''), 'judge': b.get('j', ''),
            'model': b.get('m', ''), 'sure': b.get('u'), 'tokens': b.get('k', 0), 'text': b.get('n', '')}


def rows(core, kind='', subject='', model='', limit=200, judged=False):
    """The newest rows first. subject and model are compared after opening, so they never stand readable in the file."""
    where = []; args = []
    if kind:
        where.append('kind=?'); args.append(_kind(kind))
    if judged:
        where.append('ok IS NOT NULL')
    sql = 'SELECT id,t,kind,ok,done,ms,body FROM ' + TABLE + (' WHERE ' + ' AND '.join(where) if where else '') + ' ORDER BY id DESC LIMIT ?'
    with core.db() as c:
        _tables(c)
        out = [_row(r) for r in c.execute(sql, (*args, max(1, min(int(limit), ROWS_MAX)))).fetchall()]
    want = subject.strip().casefold()
    return [r for r in out if (not want or r['subject'].casefold() == want) and (not model or not r['model'] or r['model'] == model)]


# ---- how good is she at what --------------------------------------------------------------------------------------

def wilson(ok, n, z=1.645):
    """The range in which the true rate lies with 90 % certainty. Honest for few results."""
    if not n:
        return 0.0, 1.0
    p = ok / n
    mid = (p + z * z / (2 * n)) / (1 + z * z / n)
    half = z / (1 + z * z / n) * math.sqrt(p * (1 - p) / n + z * z / (4 * n * n))
    return max(0.0, mid - half), min(1.0, mid + half)


def careful(ok, n):
    """A careful guess of the rate, also with no result at all (then one half)."""
    return (1 + ok) / (2 + n)


def standing(core, kind, subject='', model=''):
    """How good she is at a kind of task, from judged results of the present model. level: 'good' from 85 %, 'fair' from 60 %, 'weak' below, 'new' with too few results."""
    depends = KINDS[_kind(kind)][2]
    got = rows(core, kind, subject, model if depends else '', limit=300, judged=True)[:100]
    n = len(got); ok = sum(1 for r in got if r['ok']); p = careful(ok, n)
    level = 'new' if n < ENOUGH else 'good' if p >= 0.85 else 'fair' if p >= 0.60 else 'weak'
    low, high = wilson(ok, n)
    return {'kind': kind, 'subject': subject, 'n': n, 'ok': ok, 'p': round(p, 3), 'low': round(low, 3), 'high': round(high, 3), 'level': level}


def standing_words(s, german=False):
    """One honest sentence. Below ENOUGH results she only says how many there are."""
    name = KINDS[s['kind']][1 if german else 0]
    if s.get('subject'):
        name = s['subject'] + ' (' + name + ')'
    if not s['n']:
        return ('%s: noch kein geprüftes Ergebnis.' if german else '%s: no checked result yet.') % (name[:1].upper() + name[1:])
    if s['n'] < ENOUGH:
        return ('%s: %d von %d richtig; noch zu wenige, um zu sagen, wie gut ich darin bin.' if german else '%s: %d of %d right; too few to say how good I am at it.') % (name[:1].upper() + name[1:], s['ok'], s['n'])
    return ('%s: %d der letzten %d geprüften Ergebnisse waren richtig.' if german else '%s: %d of the last %d checked results were right.') % (name[:1].upper() + name[1:], s['ok'], s['n'])


def weakest(core, model='', least=ENOUGH):
    """The kind of task in which she fails most, among those with enough results, or None. It decides what she practises first."""
    found = [standing(core, k, model=model) for k in KINDS]
    found = [s for s in found if s['n'] >= least]
    return min(found, key=lambda s: (s['p'], s['kind'])) if found else None


# ---- how long does it take ----------------------------------------------------------------------------------------

def usual(core, kind, subject=''):
    """From the last real durations of finished jobs of this kind: the middle one, and the time she can promise (kept in about 8 of 10 cases). Below 4 jobs she does not know yet."""
    got = sorted([r['ms'] for r in rows(core, kind, subject, limit=200) if r['done'] and r['ms'] > 0][:19])
    n = len(got)
    if n < 4:
        return {'kind': kind, 'n': n, 'mid_ms': 0, 'by_ms': 0}
    return {'kind': kind, 'n': n, 'mid_ms': got[n // 2] if n % 2 else (got[n // 2 - 1] + got[n // 2]) // 2, 'by_ms': got[min(n, math.ceil(0.8 * (n + 1))) - 1]}


def time_words(ms, german=False, promised=False):
    """A length of time in simple words. A promised time is rounded up, a usual one to the nearest."""
    whole = (lambda x: int(math.ceil(x - 1e-9))) if promised else (lambda x: int(x + 0.5))
    s = max(0, ms) / 1000
    if s < 50:
        return ('%d Sekunden' if german else '%d seconds') % max(5, whole(s / 5.0) * 5)
    if s < 5400:
        m = max(1, whole(s / 60))
        return ('eine Minute' if german else 'one minute') if m == 1 else ('%d Minuten' if german else '%d minutes') % m
    if s < 172800:
        return ('%d Stunden' if german else '%d hours') % whole(s / 3600)
    return ('%d Tage' if german else '%d days') % whole(s / 86400)


def usual_words(core, kind, subject='', german=False):
    """'Usually takes about 2 minutes' or '' when she does not know it yet."""
    u = usual(core, kind, subject)
    return ('Dauert meistens etwa ' if german else 'Usually takes about ') + time_words(u['mid_ms'], german) + '.' if u['mid_ms'] else ''


# ---- what she expected and what came ------------------------------------------------------------------------------

def surprise(p, happened):
    """0 to 1, from the chance she had written down before the job. 0.7 and more is worth a thought."""
    p = min(0.98, max(0.02, float(p)))
    return round(min(1.0, -math.log(p if happened else 1 - p) / -math.log(0.02)), 3)


def surprise_time(core, kind, ms, subject=''):
    """0 to 1: how unusual this duration is against her own last jobs of the kind; 0 while she does not know what is usual."""
    got = [r['ms'] for r in rows(core, kind, subject, limit=60) if r['done'] and r['ms'] > 0][:19]
    if len(got) < 6 or ms <= 0:
        return 0.0
    logs = sorted(math.log(x) for x in got); mid = logs[len(logs) // 2]
    spread = max(0.25, sorted(abs(x - mid) for x in logs)[len(logs) // 2] * 1.4826)
    z = abs(math.log(ms) - mid) / spread / 2
    return round(z * z / (1 + z * z), 3)


# ---- what she promised --------------------------------------------------------------------------------------------

def promise(core, what, due, kind='', ref='', now=None):
    """She says that something will be done by a time. Kept, late or taken back: it is counted and shown."""
    if not isinstance(what, str) or not 3 <= len(what.strip()) <= 300:
        raise ValueError('A promise needs 3 to 300 characters.')
    now = int(now if now is not None else time.time())
    body = core.seal_text(json.dumps({'w': ' '.join(what.split()), 'k': str(kind or '')[:20], 'r': str(ref or '')[:80], 'y': ''}, ensure_ascii=False))
    with core.db() as c:
        _tables(c)
        ident = c.execute('INSERT INTO ' + PROMISES + '(made,due,state,body) VALUES(?,?,?,?)', (now, int(max(due, now)), 'open', body)).lastrowid
        over = c.execute('SELECT COUNT(*) FROM ' + PROMISES).fetchone()[0] - PROMISES_MAX
        if over > 0:
            c.execute('DELETE FROM ' + PROMISES + " WHERE id IN (SELECT id FROM " + PROMISES + " WHERE state!='open' ORDER BY id LIMIT ?)", (over,))
    return ident


def promises(core, only_open=False, limit=40):
    with core.db() as c:
        _tables(c)
        got = c.execute('SELECT id,made,due,ended,state,body FROM ' + PROMISES + (" WHERE state='open'" if only_open else '') + ' ORDER BY id DESC LIMIT ?', (int(limit),)).fetchall()
    out = []
    for ident, made, due, ended, state, body in got:
        try:
            b = json.loads(body)
        except ValueError:
            continue
        out.append({'id': ident, 'made': made, 'due': due, 'ended': ended, 'state': state, 'what': b.get('w', ''), 'kind': b.get('k', ''), 'ref': b.get('r', ''), 'why': b.get('y', '')})
    return out


def promise_end(core, ident, kept=True, why='', now=None):
    """The end of a promise: 'kept' in time, 'late' after its time, or 'dropped' with a reason."""
    now = int(now if now is not None else time.time())
    with core.db() as c:
        _tables(c)
        row = c.execute('SELECT due,state,body FROM ' + PROMISES + ' WHERE id=?', (int(ident),)).fetchone()
        if not row or row[1] != 'open':
            return ''
        state = ('kept' if now <= row[0] else 'late') if kept else 'dropped'
        b = json.loads(row[2]); b['y'] = ' '.join(str(why or '').split())[:200]
        c.execute('UPDATE ' + PROMISES + ' SET state=?,ended=?,body=? WHERE id=?', (state, now, core.seal_text(json.dumps(b, ensure_ascii=False)), int(ident)))
    return state


def promise_end_ref(core, ref, kept=True, why='', now=None):
    """Ends every open promise about the same piece of work."""
    return [promise_end(core, p['id'], kept, why, now) for p in promises(core, True) if ref and p['ref'] == ref]


def promise_count(core):
    with core.db() as c:
        _tables(c)
        got = dict(c.execute('SELECT state,COUNT(*) FROM ' + PROMISES + ' GROUP BY state').fetchall())
    return {k: int(got.get(k, 0)) for k in ('open', 'kept', 'late', 'dropped')}


def promise_words(core, german=False):
    n = promise_count(core); ended = n['kept'] + n['late'] + n['dropped']
    if not ended and not n['open']:
        return ''
    head = ('Versprechen: %d von %d gehalten' if german else 'Promises: %d of %d kept') % (n['kept'], ended) if ended else ('Versprechen' if german else 'Promises')
    late = (', %d zu spät' if german else ', %d late') % n['late'] if n['late'] else ''
    gone = (', %d zurückgenommen' if german else ', %d taken back') % n['dropped'] if n['dropped'] else ''
    still = ((', %d offen' if german else ', %d open') if ended else (': %d offen' if german else ': %d open')) % n['open'] if n['open'] else ''
    return head + late + gone + still + '.'


# ---- what the chat already knows ----------------------------------------------------------------------------------

def observe_answer(core, question, answer, kind, finish, model='', sure=None, ms=0, tokens=0):
    """A calculation she did in her head, compared with the exact result. Everything else in the chat has no judge and is not counted."""
    import native_learning as learning
    if kind != 'model' or finish != 'eos' or not isinstance(answer, str):
        return None
    ref = learning.exact(question)
    right = number_right(ref[1], answer) if ref else None
    return None if right is None else note(core, 'sum', right, 'sum', model=model, sure=sure, ms=ms, tokens=tokens)


_NUMBER = re.compile(r"(?<![\w/])[-+−]?\d+\s*/\s*\d+(?![\w/])|[-+−]?\d[\d.,\u00a0\u202f' ]*\d|[-+−]?\d")


def _readings(token):
    """Every way to read a written number: 1,234.5 and 1.234,5 and 1 234 and 3/4."""
    t = re.sub(r"[\u00a0\u202f' ]", '', token).replace('−', '-').lstrip('+')
    out = set()
    if '/' in t:
        a, _, b = t.partition('/')
        try:
            out.add(Fraction(int(a), int(b)))
        except (ValueError, ZeroDivisionError):
            pass
        return out
    for thousands, point in ((',', '.'), ('.', ',')):
        u = t.replace(thousands, '')
        if u.count(point) <= 1:
            try:
                out.add(Fraction(u.replace(point, '.')))
            except ValueError:
                pass
    return out


def number_right(value, answer):
    """Does a short answer contain the exact value? True, False, or None when it names no number or talks about too much else."""
    text = answer.strip()
    if not text or len(text) > 400:
        return None
    found = [_readings(m.group(0)) for m in _NUMBER.finditer(text)]
    if not found:
        return None
    return any(value in f for f in found)


# ---- the overview -------------------------------------------------------------------------------------------------

def overview(core, model='', german=False):
    """What her page shows about her abilities: only counted numbers."""
    out = []
    for kind in KINDS:
        s = standing(core, kind, model=model)
        if s['n']:
            out.append({**s, 'words': standing_words(s, german)})
    out.sort(key=lambda s: (-s['n'], s['kind']))
    return {'kinds': out, 'promises': promise_words(core, german), 'rows': count(core)}


def count(core):
    with core.db() as c:
        _tables(c)
        return c.execute('SELECT COUNT(*) FROM ' + TABLE).fetchone()[0]


def clear(core):
    """The owner deletes her whole record."""
    with core.db() as c:
        _tables(c)
        c.execute('DELETE FROM ' + TABLE); c.execute('DELETE FROM ' + PROMISES)
