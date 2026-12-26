"""Update 78: her record. Every number she says about herself comes from judged results, real durations and counted promises."""
import json, os, sys, tempfile
from fractions import Fraction
ROOT = os.path.join(os.path.dirname(__file__), '..'); sys.path.insert(0, os.path.join(ROOT, 'app', 'src', 'main', 'python'))
n = 0
def ok(c, name):
    global n
    assert c, name
    n += 1
import native_record as R
source = open(R.__file__, encoding='utf-8').read().split('"""', 2)[2]
for word in ('urllib', 'socket', 'subprocess', 'requests', 'feedback', 'rating', 'eval('):
    ok(word not in source, 'the record does not touch: ' + word)

# Numbers in an answer, however they are written
for value, answer, want in ((Fraction(9716), '347 × 28 = 9716.', True), (Fraction(9716), 'That makes 9,716.', True), (Fraction(9716), 'Das sind 9.716.', True), (Fraction(9716), 'It is 9 716', True),
                            (Fraction(9716), 'The result is 9726.', False), (Fraction(5, 2), 'x = 2.5', True), (Fraction(5, 2), 'x = 2,5', True), (Fraction(5, 2), 'It is 5/2.', True), (Fraction(-7), 'That is -7.', True),
                            (Fraction(-7), 'That is −7.', True), (Fraction(-7), 'That is 7.', False), (Fraction(12), 'I cannot say that.', None), (Fraction(12), '', None), (Fraction(12), '1 ' * 300, None),
                            (Fraction(1234567), '1.234.567 Euro', True), (Fraction(0), '0', True)):
    ok(R.number_right(value, answer) is want, 'a number in words: ' + answer[:40] + ' -> ' + str(R.number_right(value, answer)))

ok(abs(R.careful(0, 0) - 0.5) < 1e-9 and 0.94 < R.careful(20, 20) < 0.96, 'a careful guess with few results')
low, high = R.wilson(9, 10); ok(0.6 < low < 0.75 and 0.95 < high < 1.0, 'ten results leave a wide range: %.2f to %.2f' % (low, high))
ok(R.wilson(0, 0) == (0.0, 1.0), 'no result, no knowledge')
ok(R.surprise(0.9, False) > 0.55 and R.surprise(0.9, True) < 0.05 and R.surprise(0.99, False) == 1.0 and 0.17 < R.surprise(0.5, True) < 0.18, 'surprise grows with how sure she was')
ok([R.time_words(x) for x in (0, 12000, 47000, 62000, 100000, 3600000, 7200000, 180000000)] == ['5 seconds', '10 seconds', '45 seconds', 'one minute', '2 minutes', '60 minutes', '2 hours', '2 days'], 'times in simple words: ' + str([R.time_words(x) for x in (0, 12000, 47000, 62000, 100000, 3600000, 7200000, 180000000)]))
ok(R.time_words(62000, True, True) == '2 Minuten' and R.time_words(12000, True, True) == '15 Sekunden', 'a promised time is rounded up')

import native_bridge as b
def call(op, **d): return json.loads(b.dispatch(op, json.dumps(d)))
with tempfile.TemporaryDirectory() as d:
    pw = 'Local-test-owner-4821'; b.configure(d); b.set_language('en')
    ok(call('create', password=pw, confirm=pw)['unlocked'], 'test owner')
    core = b._core
    ok(R.count(core) == 0 and R.standing(core, 'program')['level'] == 'new' and R.overview(core)['kinds'] == [] and R.promise_words(core) == '', 'a new installation knows nothing about itself')
    for bad in ((True, ''), (True, 'me'), ('yes', 'test'), (1, 'test')):
        try:
            R.note(core, 'program', bad[0], bad[1]); ok(False, 'accepted without a judge: ' + str(bad))
        except ValueError:
            ok(True, 'no judge, no result')
    try:
        R.note(core, 'charm', True, 'test'); ok(False, 'unknown kind accepted')
    except ValueError:
        ok(True, 'unknown kinds are refused')

    t = 1766700000
    for i in range(18):
        R.note(core, 'program', i % 6 != 0, 'test', subject='javascript', model='A', sure=-0.1, ms=60000 + i * 1000, done=True, tokens=300, now=t + i)
    s = R.standing(core, 'program', model='A'); ok((s['n'], s['ok'], s['level']) == (18, 15, 'new'), 'below 20 results she does not judge herself: ' + str(s))
    ok('too few' in R.standing_words(s) and 'noch zu wenige' in R.standing_words(s, True), 'and says so')
    for i in range(12):
        R.note(core, 'program', True, 'test', subject='python', model='A', ms=90000, done=True, now=t + 30 + i)
    s = R.standing(core, 'program', model='A'); ok((s['n'], s['ok'], s['level']) == (30, 27, 'good') and '27 of the last 30' in R.standing_words(s), 'then the record speaks: ' + str(s))
    ok(R.standing(core, 'program', 'JavaScript', 'A')['n'] == 18 and R.standing(core, 'program', 'python', 'A')['ok'] == 12, 'also for one language alone')
    ok(R.standing(core, 'program', model='B')['n'] == 0 and R.standing(core, 'program')['n'] == 30, 'a new thinking model starts its own record')
    for i in range(24):
        R.note(core, 'fact', i % 2 == 0, 'source', subject='tides', model='A', now=t + 100 + i)
    ok(R.standing(core, 'fact', model='B')['n'] == 24, 'facts from pages do not depend on the model')
    w = R.weakest(core, 'A'); ok(w['kind'] == 'fact' and w['level'] == 'weak', 'she knows her weakest field: ' + str(w))
    first = R.rows(core, 'program', judged=True, limit=1)[0]
    ok(first['subject'] == 'python' and first['ok'] is True and first['judge'] == 'test', 'rows come back as they were written')
    ok(R.correct(core, first['id'], False) and R.rows(core, 'program', limit=1)[0]['ok'] is False and R.rows(core, 'program', limit=1)[0]['judge'] == 'owner' and not R.correct(core, 999999, True), 'the owner can correct a result')

    u = R.usual(core, 'program', 'javascript'); ok(u['n'] == 18 and 60000 < u['mid_ms'] < 78000 and u['by_ms'] == 75000, 'usual time and a time she can promise: ' + str(u))
    ok(R.usual(core, 'app') == {'kind': 'app', 'n': 0, 'mid_ms': 0, 'by_ms': 0} and R.usual_words(core, 'app') == '' and R.usual_words(core, 'program', 'javascript') == 'Usually takes about one minute.' and R.usual_words(core, 'program', 'python', True) == 'Dauert meistens etwa 2 Minuten.', 'she says nothing where she knows nothing: ' + R.usual_words(core, 'program', 'python', True))
    ok(R.surprise_time(core, 'program', 70000, 'javascript') < 0.2 and R.surprise_time(core, 'program', 900000, 'javascript') > 0.8 and R.surprise_time(core, 'app', 900000) == 0.0, 'an unusual duration surprises her')

    # Promises
    a = R.promise(core, 'I look up how tides work', t + 3600, 'study', 'goal:7', now=t); c = R.promise(core, 'A program that sorts lines', t + 60, 'build', 'x', now=t); e = R.promise(core, 'Something else entirely', t + 60, now=t)
    ok([p['what'] for p in R.promises(core, True)][-1] == 'I look up how tides work' and R.promise_count(core)['open'] == 3 and R.promise_words(core) == 'Promises: 3 open.', 'promises are kept in mind: ' + R.promise_words(core))
    ok(R.promise_end_ref(core, 'goal:7', now=t + 10) == ['kept'] and R.promise_end(core, c, now=t + 100) == 'late' and R.promise_end(core, e, False, 'You no longer wanted it.', now=t + 5) == 'dropped' and R.promise_end(core, a) == '', 'kept, late or taken back')
    ok(R.promise_words(core) == 'Promises: 1 of 3 kept, 1 late, 1 taken back.' and R.promise_words(core, True) == 'Versprechen: 1 von 3 gehalten, 1 zu spät, 1 zurückgenommen.', 'and counted honestly: ' + R.promise_words(core))
    ok(R.promises(core)[0]['why'] == 'You no longer wanted it.' and R.promises(core, True) == [], 'the reason stays readable')

    # The chat: only what an exact calculation can judge
    before = R.count(core)
    ok(R.observe_answer(core, 'What is 347 * 28?', 'That is 9716.', 'model', 'eos', 'A', -0.01) and R.rows(core, 'sum', limit=1)[0]['ok'] is True, 'a right calculation')
    ok(R.observe_answer(core, 'What is 347 * 28?', 'That is 9726.', 'model', 'eos', 'A', -0.4) and R.rows(core, 'sum', limit=1)[0]['ok'] is False and R.rows(core, 'sum', limit=1)[0]['sure'] == -0.4, 'a wrong one')
    ok(R.observe_answer(core, 'Who was Marie Curie?', 'A physicist, born 1867.', 'model', 'eos', 'A') is None and R.observe_answer(core, 'What is 347 * 28?', 'That is 9716.', 'tool', 'eos') is None and R.count(core) == before + 2, 'nothing without a judge is counted')

    # Nothing stands readable in the file
    raw = open(core.DB, 'rb').read(); ok(b'javascript' not in raw and b'how tides work' not in raw.lower() and b'sorts lines' not in raw, 'subjects and promises are sealed')
    o = R.overview(core, 'A'); ok(o['kinds'][0]['kind'] == 'program' and 'of the last' in o['kinds'][0]['words'] and o['rows'] == R.count(core), 'the overview for her page')

    # Room: failures stay longer than successes
    old = R.ROWS_MAX; R.ROWS_MAX = 60
    R.note(core, 'recall', True, 'key', now=t + 500)
    left = R.rows(core, limit=4000); ok(len(left) <= 60 and sum(1 for r in left if r['ok'] is False) >= 12, 'full: the oldest successes go first, %d rows, %d failures' % (len(left), sum(1 for r in left if r['ok'] is False)))
    R.ROWS_MAX = old
    R.clear(core); ok(R.count(core) == 0 and R.promises(core) == [], 'the owner can delete all of it')
print('PASS update78 record %d checks' % n)
