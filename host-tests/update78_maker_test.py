"""Update 78: how she makes programs, in the window and by herself. A made-up model writes the answers, node stands in for the sealed box. Offline."""
import json, os, pathlib, re, subprocess, sys, tempfile, time
ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'app/src/main/python')); sys.dont_write_bytecode = True
os.environ['TZ'] = 'Europe/Berlin'; time.tzset()
import native_bridge as b
import native_growth as growth
import native_creations as C, native_tasks as T, native_workshop as W, native_maker as maker, native_shelf as shelf, native_making as making, native_work as work, native_record as record, native_diary as diary, native_drive as drive, native_self as selfpage
SHOW = '-v' in sys.argv; PW = 'Maker-owner-test-7800'; n = 0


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
    b.configure(tempfile.mkdtemp(prefix='gen78make')); b.set_language(language)
    assert call('create', password=PW, confirm=PW).get('unlocked')
    assert 'error' not in call('convenience_mode', password=PW, required=False, confirmed=True)
    assert 'error' not in call('self_study', enabled=True, confirmed=True)
    for name in ('projects', 'ideas'):
        drive.switch(b._core, name, False)
    for name in ('topics', 'page'):
        selfpage.switch(b._core, name, False)
    growth.switch(b._core, False)           # her own practice has its own test
    return b._core


def box(html, inputs):
    s = re.findall(r'<script>(.*?)</script>', html, flags=re.S)
    js = 'var window=globalThis;try{(0,eval)(%s)}catch(e){}\ntry{(0,eval)(%s)}catch(e){if(window.onerror)window.onerror(e.message,"",0)}\nvar O=[];%s.forEach(function(i){var r=JSON.parse(window.__genesisRun(i));O.push([i,r.ok?"ok":"error",r.out])});console.log(JSON.stringify(O))' % (json.dumps(s[0]), json.dumps('\n'.join(s[1:])), json.dumps(inputs))
    return json.loads(subprocess.run(['node', '-e', js], capture_output=True, text=True, timeout=20, encoding='utf-8').stdout.strip().split('\n')[-1])


def draft(code, tests, name='Try'):
    return 'NAME: %s\nABOUT: A try.\n```js\n%s\n```\nTESTS:\n%s\nEND' % (name, code, '\n'.join(tests))


WORDS = 'function run(input) {\n  return String(input.split(/\\s+/).filter(Boolean).length);\n}'
SPLIT = 'function run(input) {\n  return String(input.split(" ").length);\n}'
OTHER = 'function run(input) {\n  const m = input.match(/\\S+/g);\n  return String(m ? m.length : 0);\n}'
GOOD = ['one two => 2', 'a b c => 3', 'x => 1']
A, B = 'Reason: counted\nAnswer: A', 'Reason: counted\nAnswer: B'


def pick(right):
    """A referee that knows the right output, wherever it stands."""
    return lambda s: A if re.search(r'(?m)^A: ' + right + '$', s['prompt']) else B


class Model:
    """Gives the prepared answers in turn and keeps what it was asked."""

    def __init__(self, *answers):
        self.answers = list(answers); self.asked = []

    def __call__(self, step):
        self.asked.append(step)
        assert self.answers, 'asked once too often: ' + step['prompt'][-300:]
        a = self.answers.pop(0)
        return a(step) if callable(a) else a


def play(v, model):
    while True:
        s = maker.step(v)
        if s is None:
            return maker.outcome(v)
        maker.take(v, {'text': model(s)} if s['op'] == 'ask' else {'outputs': box(s['html'], s['inputs'])} if s['op'] == 'run' else {'errors': model(s)})


# ---- what code may contain -------------------------------------------------------------------------------------------
def allowed(code):
    try:
        C.tool_spec({'name': 'x', 'description': 'y', 'code': code, 'tests': [{'input': '1', 'expect': '1'}, {'input': '2', 'expect': '2'}]}); return True
    except ValueError:
        return False


def code_checks():
    run = lambda inside: 'function run(input) {\n' + inside + '\n}'
    for label, code in {'a template string': 'return `${input} words`;', 'a word in a string': 'return input.replace("window", "door") + " eval( ";', 'a word in a comment': '// fetch the parent window\nreturn input;', 'an own variable called top': 'let top = 0; for (const x of input) top++; return String(top);',
                        'a pattern with a unicode escape': 'return String(/[\\u00e4\\u00f6]/.test(input));', 'hasOwnProperty': 'const o = {}; return String(Object.prototype.hasOwnProperty.call(o, input));', 'a slash that divides': 'const a = 6 / 2 / 1; return String(a);'}.items():
        ok(allowed(run(code)), 'allowed: ' + label)
    for label, code in {'eval': 'return eval(input);', 'fetch': 'fetch("https://example.org"); return "";', 'the window': 'return window.name;', 'a constructor trick': 'return [].constructor.constructor("return 1")();', '__proto__': 'const o = {}; o.__proto__ = null; return "";', 'eval inside a template': 'return `${eval(input)}`;', 'a new Function': 'return new Function(input)();', 'import': 'import("x"); return "";'}.items():
        ok(not allowed(run(code)), 'refused: ' + label)


def task_checks():
    ok(len(T.practice()) > 150 and len(T.gate()) > 100 and len(T.exam()) > 100, 'practice, gate and exam have enough tasks')
    names = [[t[0] for t in pool()] for pool in (T.practice, T.gate, T.exam)]
    ok(not set(names[0]) & set(names[1]) and not set(names[0]) & set(names[2]) and not set(names[1]) & set(names[2]), 'no task is in two sets')
    ok(all(len(t[2]) >= 2 and t[1].strip() for pool in (T.practice, T.gate, T.exam) for t in pool()), 'every task has a shown example and a hidden test')
    ok(T.same('3', '3', 'text') and T.same('3', ' 3\n', 'text') and not T.same('3', '4', 'text'), 'comparing results')


# ---- the maker by itself ---------------------------------------------------------------------------------------------
def maker_checks():
    v = maker.begin('program', 'count the words'); m = Model(draft(WORDS, GOOD)); o = play(v, m)
    ok(o['end'] == 'works' and o['rounds'] == 1 and o['alone'] and o['spec']['code'].startswith('function run'), 'the first try is right')
    ok('3 of 3 tests passed' in maker.report(v) and '3 von 3 Tests bestanden' in maker.report(v, True), 'the owner can read what was tested')
    # her own test is wrong, the program is right: the referee decides for the program
    v = maker.begin('program', 'count the words'); m = Model(draft(WORDS, ['one two => 2', 'a b c => 4', 'x => 1']), pick('3')); o = play(v, m)
    ok(o['end'] == 'works' and o['corrected'] == 1 and [t['expect'] for t in o['spec']['tests']] == ['2', '3', '1'], 'a wrong test of her own is corrected, not the program')
    # the owner's example decides: a program that fails it is repaired with the real output in the prompt
    v = maker.begin('program', 'count the words', [{'input': 'a  b', 'expect': '2'}]); m = Model(draft(SPLIT, GOOD), draft(WORDS, GOOD)); o = play(v, m)
    ok(o['end'] == 'works' and o['rounds'] == 2, 'a wrong program is repaired')
    ok('your program returned: 3' in m.asked[1]['prompt'] and 'must not be changed' in m.asked[1]['prompt'], 'the repair shows what really came out')
    a, c = m.asked[0]['prompt'], m.asked[1]['prompt']
    ok(c.startswith(a), 'the repair has the same beginning, so the engine reads it only once')
    # the same wrong answer again: she starts anew without seeing it
    v = maker.begin('program', 'count the words', [{'input': 'a  b', 'expect': '2'}]); m = Model(draft(SPLIT, GOOD), draft(SPLIT, GOOD), draft(OTHER, GOOD)); o = play(v, m)
    ok(o['end'] == 'works' and o['tries'] == 2 and 'split(" ")' not in m.asked[2]['prompt'], 'after the same answer twice she writes a new program without the old one')
    ok(m.asked[2]['seed'] != m.asked[0]['seed'] and m.asked[2]['temperature'] > m.asked[0]['temperature'], 'a new try is really another try')
    # nothing works
    v = maker.begin('program', 'count the words', [{'input': 'a  b', 'expect': '2'}]); m = Model(*[draft(SPLIT.replace('" "', '" "/*%d*/' % i), GOOD) for i in range(6)]); o = play(v, m)
    ok(o['end'] == 'fails' and 'a  b => 3, not 2' in o['why'] and not m.answers, 'after all tries she says that it does not work, and why')
    v = maker.begin('program', 'count the words'); m = Model('no code here', 'again nothing', 'nothing', 'nothing', 'nothing', 'nothing'); o = play(v, m)
    ok(o['end'] == 'fails' and 'spec' not in o, 'answers without a program never become one')
    # two independent programs that agree
    v = maker.begin('program', 'count the words', double=True); m = Model(draft(WORDS, GOOD), draft(OTHER, GOOD)); o = play(v, m)
    ok(o['end'] == 'works' and not o['alone'] and v['groups'] == [2] and 'independently' in maker.report(v), 'two programs that agree are one good answer')
    ok(len(v['probe']) >= 6, 'they are compared on more inputs than the tests')
    # they disagree, the referee is sure
    v = maker.begin('program', 'count the words', [], double=True); v['fixed'] = []
    m = Model(draft(SPLIT, ['one two => 2', '(empty) => 1', 'x => 1']), draft(WORDS, ['one two => 2', '(empty) => 0', 'x => 1']), pick('0'), pick('0')); o = play(v, m)
    ok(o['end'] == 'works' and o['spec']['code'] == WORDS, 'where two programs differ, the referee decides when it says the same twice')
    m = Model(draft(SPLIT, ['one two => 2', '(empty) => 1', 'x => 1']), draft(WORDS, ['one two => 2', '(empty) => 0', 'x => 1']), A, A)
    v = maker.begin('program', 'count the words', double=True); o = play(v, m)
    ok(o['end'] == 'ask' and {o['question']['out_a'], o['question']['out_b']} == {'0', '1'} and o['question']['input'] == '', 'a referee that says A both times knows nothing: she asks the owner')
    ok(maker.told(v, '0') and maker.outcome(v)['spec']['code'] == WORDS and maker.step(v) is None, 'the answer of the owner decides')
    # a program from the shelf
    ready = {'name': 'Word count', 'description': '', 'code': WORDS, 'tests': [{'input': 'a b', 'expect': '2'}]}
    v = maker.begin('program', 'count the words', [{'input': 'c d e', 'expect': '3'}], ready=ready); o = play(v, Model())
    ok(o['end'] == 'works' and o['shelf'] and o['rounds'] == 0, 'a proven program is used at once when it passes the examples')
    v = maker.begin('program', 'count the words', [{'input': 'c d e', 'expect': 'three'}], ready=ready); m = Model(draft(WORDS.replace('String(', '["zero","one","two","three"][').replace('.length)', '.length]'), ['a => one', 'a b => two', 'a b c => three'])); o = play(v, m)
    ok(o['end'] == 'works' and not o['shelf'] and 'proven to work for this similar task' in m.asked[0]['prompt'], 'when it does not pass them, it is an example for a new one')
    # apps
    page = 'TITLE: Clock\n```html\n<html><head></head><body><button onclick="go()">Go</button><script>function go(){}</script></body></html>\n```'
    v = maker.begin('app', 'a clock'); m = Model(page, ['go is not defined (line 1)'], page.replace('function go(){}', 'function go(){ return 1; }'), []); o = play(v, m)
    ok(o['end'] == 'works' and o['title'] == 'Clock' and o['rounds'] == 2 and 'go is not defined' in m.asked[2]['prompt'], 'an app with a script error is repaired')


# ---- the shelf -------------------------------------------------------------------------------------------------------
def shelf_checks(core):
    find = lambda q: shelf.find(core, q)
    for q, name, same in (('count the words', 'Word count', True), ('how many words does this text have?', 'Word count', True), ('Zähle die Wörter in einem Text', 'Word count', True), ('convert Fahrenheit to Celsius', 'Fahrenheit to Celsius', True), ('Rechne Celsius in Fahrenheit um', 'Celsius to Fahrenheit', True),
                          ('prime numbers up to 50', 'Prime numbers up to a limit', False), ('is this number a prime number?', 'Prime check', True), ('a tip calculator', 'Tip and split', True), ('a calculator', 'Calculator', True), ('remove all digits from the text', 'Remove digits', True), ('return the longest word. On a tie return the first one', 'Longest word', False)):
        f = find(q); ok(f and f['row']['spec']['name'] == name and f['same'] == same, 'shelf: ' + q + ' -> ' + str(f and f['row']['spec']['name']))
    for q in ('count the words longer than 3 letters', 'make a password generator', 'a stopwatch', 'find the shortest word', 'convert a list to a text', 'translate hello to French'):
        ok(find(q) is None, 'shelf: nothing for ' + q)
    before = shelf.count(core)['own']; ident = shelf.keep(core, 'count the words that start with a capital letter', {'name': 'Capitals', 'code': 'function run(input){return "1"}', 'tests': [{'input': 'A', 'expect': '1'}]}, 'her')
    ok(shelf.count(core)['own'] == before + 1 and find('count the words that start with a capital letter')['row']['id'] == ident, 'what she proves herself joins the shelf')
    shelf.used(core, ident, False); shelf.used(core, ident, False)
    ok(find('count the words that start with a capital letter') is None, 'a program that failed more often than it worked is passed over')
    import sqlite3
    with sqlite3.connect(str(next(pathlib.Path(b._root).rglob('*.db')))) as c:
        raw = c.execute('SELECT body FROM shelf78 WHERE id=?', (ident,)).fetchone()[0]
    ok('capital' not in (raw.decode('latin-1') if isinstance(raw, bytes) else raw), 'what she keeps is encrypted on the phone')
    shelf.clear(core); ok(shelf.count(core)['own'] == 0, 'the owner can empty it')


# ---- the window and her own work -------------------------------------------------------------------------------------
def hands(step, model):
    if step['op'] == 'ask':
        return {'text': model(step), 'millis': 1000, 'tokens': 50, 'finish': 'eos'}
    return {'outputs': box(step['html'], step['inputs'])} if step['op'] == 'run' else {'errors': model(step)}


def window(core, model, **k):
    step = making.start(core, now=k.pop('now', None), **k)
    while step['op'] != 'done':
        step = making.took(core, {'id': step['id'], **hands(step, model)})
    return step


CAN = {'ask': True, 'web': False, 'run': True}


def by_herself(core, model, now, most=40, message=None):
    """Lets her work until nothing is left; returns the events."""
    events = []
    for _ in range(most):
        step = work.next_step(core, {'can': CAN, **({'message': message} if message else {})}, now); message = None; events += step['events']
        if step['op'] == 'idle':
            return events
        events += work.result(core, {'id': step['id'], **hands(step, model)}, now)['events']; now += 5
    raise AssertionError('she never comes to an end')


def window_checks():
    core = fresh(); now = int(time.time())
    m = Model(draft(SPLIT.replace('split(" ")', 'split(",")'), ['a,b => 2', 'x => 1', 'a,b,c => 3'], 'Comma count')); o = window(core, m, kind='program', request='count the entries between semicolons and commas in a line')
    ok(o['end'] == 'works' and o['title'] == 'Comma count' and 'Round 1: 3 of 3 tests passed' in o['log'], 'the window builds a program')
    ok(making.kept(core, 'tool-1', 'Qwen3-1.7B') == {'title': 'Comma count', 'again': True} and making.open_job(core) == {}, 'it is kept and the window is free')
    s = record.standing(core, 'program', model='Qwen3-1.7B'); ok(s['n'] == 1, 'it stands in her record')
    st = work.state(core); ok([x['text'] for x in st['wishes']] == ['count the entries between semicolons and commas in a line'], 'she wants to look at it a second time')
    told = [e for e in diary.entries(core, 0) if e['kind'] == 'program']; ok([(e['what'], e['result'], e['rounds']) for e in told] == [('Comma count', 'works', 1)], 'the program stands in her diary: ' + str(told))
    # by herself: the second program agrees
    second = 'function run(input) {\n  let n = 1;\n  for (const c of input) if (c === ",") n++;\n  return String(n);\n}'
    ev = by_herself(core, Model(draft(second, ['a,b => 2', 'x => 1', 'a,b,c => 3'])), now + 100)
    ok(any('Both give the same results' in e['text'] for e in ev) and not work.load(core)['wishes'], 'by herself she writes it a second time and both agree')
    ok(any(e['kind'] == 'second' and e['result'] == 'agree' for e in diary.entries(core, 0)), 'that stands in her diary')
    # a shelf program in the window
    o = window(core, Model(), kind='program', request='count the words', examples='a b c => 3'); ok(o['shelf'] and o['end'] == 'works' and 'From my shelf' in o['log'], 'a known task is done at once')
    making.kept(core, 'tool-2'); ok(not work.load(core)['wishes'] and record.standing(core, 'program', model='Qwen3-1.7B')['n'] == 2, 'a program of the shelf needs no second look and is no new result')
    ok(len([e for e in diary.entries(core, 0) if e['kind'] == 'program']) == 1, 'and no new line in her diary')
    # the second program finds a mistake in the first
    wrong = 'function run(input) {\n  return String(input.split(";").length);\n}'; right = 'function run(input) {\n  return input === "" ? "0" : String(input.split(";").length);\n}'
    o = window(core, Model(draft(wrong, ['a;b => 2', 'x => 1', 'a;b;c => 3'], 'Parts')), kind='program', request='count the semicolon separated entries, nothing gives zero'); making.kept(core, 'tool-3')
    ev = by_herself(core, Model(draft(right, ['a;b => 2', '(empty) => 0', 'a;b;c => 3']), pick('0'), pick('0')), now + 200)
    saved = [e['save'] for e in ev if e.get('save')]; said = [e['message'] for e in ev if e.get('message')]
    ok(len(saved) == 1 and json.loads(saved[0]['text'])['code'] == right and saved[0]['extra']['replaces'] == 'tool-3' and saved[0]['type'] == 'tool', 'a mistake in a saved program is corrected')
    ok(len(said) == 1 and 'I corrected' in said[0]['title'] and 'right is 0' in said[0]['text'] and 'it returned 1' in said[0]['text'], 'and the owner is told what was wrong')
    ok(shelf.find(core, 'count the semicolon separated entries, nothing gives zero')['row']['spec']['code'] == right, 'the shelf has the corrected one')
    # it does not work in the window: she goes on by herself and brings it later
    bad = [draft(SPLIT.replace('" "', '"|"/*%d*/' % i), GOOD) for i in range(6)]
    o = window(core, Model(*bad), kind='program', request='count the words but a hyphen joins two of them', examples='a-b c => 2\na  c => 2'); ok(o['end'] == 'fails', 'six tries fail')
    wid = making.failed(core, 'Qwen3-1.7B'); w = work.load(core)['wishes']; ok(wid and len(w) == 1 and w[0]['tries'] == 1 and w[0]['rest'] > now and len(w[0]['fixed']) == 2, 'the task stays with her, with the examples')
    ok(any(e['kind'] == 'program' and e['result'] == 'fails' and 'hyphen' in e['what'] and e['rounds'] > 1 for e in diary.entries(core, 0)), 'the diary says that it does not work yet')
    good = draft(WORDS, ['a-b => 1', 'a b => 2', 'x => 1'], 'Hyphen words')
    ev = by_herself(core, Model(good, draft(OTHER, ['a-b => 1', 'a b => 2', 'x => 1'])), now + 4 * 3600)          # and at once the second look
    said = [e['message'] for e in ev if e.get('message')]; ok(any('Finished: Hyphen words' in s['title'] and 'Your examples and my own tests pass' in s['text'] for s in said) and any(e.get('save') for e in ev), 'later she brings the finished program')
    # Gen is closed in the middle
    step = making.start(core, 'program', 'count the words but only those with a digit inside'); ok(step['op'] == 'ask' and step['id'] == 1, 'a job begins')
    making.took(core, {'id': 1, 'text': draft('function run(input) {\n  return String((input.match(/\\S*\\d\\S*/g) || []).length);\n}', ['a1 b => 1', 'x => 0', '1 2 => 2'], 'Digit words')})
    ok('only those with a digit' in making.left(core), 'when Gen opens again she knows what was open')
    ev = by_herself(core, Model(draft('function run(input) {\n  return String(input.split(/\\s+/).filter(w => /\\d/.test(w)).length);\n}', ['a1 b => 1', 'x => 0', '1 2 => 2'])), now + 5 * 3600); ok(any('Finished: Digit words' in e['message']['title'] for e in ev if e.get('message')), 'and goes on exactly where it stopped: the written program only had to run')
    ok(not making.left(core), 'nothing is open twice')
    making.start(core, 'program', 'count the words but only the short ones'); step = making.took(core, {'id': 99, 'text': 'nonsense'}); ok(step['op'] == 'ask' and step['id'] == 2, 'a doubled or late answer changes nothing')
    making.forget(core); ok(making.open_job(core) == {} and not making.left(core), 'cancelled is cancelled')


def question_checks():
    core = fresh('de'); now = int(time.time())
    wrong = 'function run(input) {\n  return String(input.split(";").length);\n}'; right = 'function run(input) {\n  return input === "" ? "0" : String(input.split(";").length);\n}'
    window(core, Model(draft(wrong, ['a;b => 2', 'x => 1', 'a;b;c => 3'], 'Teile')), kind='program', request='zähle die Einträge zwischen Strichpunkten', language='de'); making.kept(core, 'tool-9')
    ev = by_herself(core, Model(draft(right, ['a;b => 2', '(empty) => 0', 'a;b;c => 3']), A, A), now + 100)
    ask = [e['message'] for e in ev if e.get('message') and e['message']['question']]; ok(len(ask) == 1 and 'Antworte 1 oder 2' in ask[0]['text'] and '(leer)' in ask[0]['text'], 'when only the owner can know, she asks one question with both answers')
    ok(not any('Tagesbericht' in e['text'] for e in ev), 'what the owner watched is not told again in the daily report')
    ok(by_herself(core, Model(), now + 200) == [], 'she waits for the answer and does not ask again')
    options = re.findall(r'(?m)^([12]): (.*)$', ask[0]['text']); number = next(a for a, o in options if o == '0')
    ev = by_herself(core, Model(), now + 300, message={'id': ask[0]['id'], 'text': number})
    ok(any('Danke, jetzt weiß ich, was du meinst' in e['message']['text'] for e in ev if e.get('message')) and any(e.get('save') for e in ev), 'the answer "%s" is understood and the right program is kept' % number)
    ok(any(r['kind'] == 'program' and r['ok'] is False for r in record.rows(core)), 'the wrong one counts against her')
    # neither of the two
    window(core, Model(draft(wrong, ['a;b => 2', 'x => 1', 'a;b;c => 3'], 'Teile zwei')), kind='program', request='zähle die Einträge zwischen Strichpunkten, leer ergibt ein Wort', language='de'); making.kept(core, 'tool-10')
    ev = by_herself(core, Model(draft(right, ['a;b => 2', '(empty) => 0', 'a;b;c => 3']), A, A), now + 400); ask = [e['message'] for e in ev if e.get('message') and e['message']['question']]
    ev = by_herself(core, Model(draft(right.replace('"0"', '"nichts"'), ['a;b => 2', 'x => 1', 'a;b;c => 3'])), now + 500, message={'id': ask[0]['id'], 'text': 'nichts'})
    saved = [json.loads(e['save']['text']) for e in ev if e.get('save')]; ok(saved and '"nichts"' in saved[-1]['code'] and any('schreibe ich es neu' in e['message']['text'] for e in ev if e.get('message')), 'an answer that neither program gives becomes the example for a new one')
    said = [e['message'] for e in ev if e.get('message') and 'verbessert' in e['message']['title']]; ok(said and 'richtig ist nichts' in said[0]['text'], 'and she says what was wrong')
    # after two failed evenings she asks for an example
    wid = making.wish(core, 'program', 'mach etwas ganz Bestimmtes mit dem Text', now=now + 600); t = now + 700; asked = []
    for k in range(2):
        ev = by_herself(core, Model(*['kein Code'] * 6), t); asked += [e['message'] for e in ev if e.get('message') and e['message']['question']]; t += 2 * 86400
    ok(len(asked) == 1 and asked[0]['question'] and 'Eingabe => was herauskommen soll' in asked[0]['text'], 'after two failed tries on different days she asks for an example')
    ev = by_herself(core, Model(), t, message={'id': asked[0]['id'], 'text': 'mach es einfach richtig'}); ok(any('in dieser Form' in e['message']['text'] for e in ev if e.get('message')), 'an answer without an example is asked for once more')
    ev = by_herself(core, Model(draft('function run(input) {\n  return input + "!";\n}', ['a => a!', 'b => b!', 'c => c!'], 'Ruf'), draft('function run(input) {\n  return `${input}!`;\n}', ['a => a!', 'b => b!', 'c => c!'])), t + 10, message={'id': asked[0]['id'], 'text': 'hallo => hallo!'})
    ok(any(e.get('save') for e in ev) and not [x for x in work.load(core)['wishes'] if x['src'] == 'owner'], 'with the example of the owner it works')
    wid = making.wish(core, 'app', 'eine Uhr', now=t); ok(work.drop(core, wid, t) == 1, 'the owner can take a wish away')
    for bad in ('', 'x' * 5000):
        try:
            making.wish(core, 'program', bad); ok(False, 'an empty or endless wish')
        except ValueError:
            ok(True, 'an empty or endless wish is refused')


if __name__ == '__main__':
    code_checks(); task_checks(); maker_checks(); shelf_checks(fresh()); window_checks(); question_checks()
    print('PASS update78 maker %d checks' % n)
