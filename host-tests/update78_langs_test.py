"""Update 78: her programming languages. The table, the lists of the packs, the words of the owner, the prompts, what comes back, and whole jobs in another language. Offline.
The languages themselves do not run here (that is done in a real page engine); Python programs of the made-up model run in Python, and node stands in for the sealed box of JavaScript."""
import hashlib, json, os, pathlib, re, subprocess, sys, tempfile, time
ROOT = pathlib.Path(__file__).resolve().parents[1]; PY = ROOT / 'app/src/main/python'; JAVA = ROOT / 'app/src/main/java/org/genesis/preview'; PACKS = ROOT / 'app/src/main/assets/langs'
sys.path.insert(0, str(PY)); sys.dont_write_bytecode = True
os.environ['TZ'] = 'Europe/Berlin'; time.tzset()
import native_bridge as b
import native_creations as C, native_drive as drive, native_growth as growth, native_langs as L, native_maker as maker, native_making as making, native_self as selfpage, native_shelf as shelf, native_work as work, native_workshop as W
SHOW = '-v' in sys.argv; PW = 'Langs-owner-test-7800'; n = 0
java = lambda name: (JAVA / (name + '.java')).read_text(encoding='utf-8')
pack = lambda lang: json.loads((PACKS / lang / 'pack.json').read_text(encoding='utf-8'))


def ok(value, label):
    global n
    assert value, label
    n += 1
    if SHOW:
        print('PASS', label)


def refused(call, words, label):
    try:
        call()
    except ValueError as e:
        ok(words in str(e), label + ': ' + str(e)); return
    raise AssertionError(label + ': it was accepted')


# ---- the table and the packs -----------------------------------------------------------------------------------------

def table_checks():
    ids = re.search(r'static final String\[\] IDS = \{(.*?)\};', java('LangPacks')).group(1); ids = re.findall(r'"(\w+)"', ids)
    runs = re.search(r'RUNS = " ([^"]+) ";', java('CreationIntent')).group(1).split()
    ok(len(L.LANGS) == 12 and set(L.LANGS) == set(ids) == {p.name for p in PACKS.iterdir()} and set(runs) == set(ids) | {'js'}, 'the same twelve languages in the table, the packs, the list of the app and the chat')
    ok(L.runs('js') and L.checked('') == L.checked(None) == L.checked('ruby') == L.checked(7) == 'js' and L.checked('go') == 'go' and L.shown('js') == 'JavaScript' and L.shown('cpp') == 'C++' and L.shown('ruby') == 'Ruby' and not L.runs('ruby'), 'JavaScript is what counts when nothing else is known')
    licences = (ROOT / 'app/src/main/assets/licences/languages.txt').read_text(encoding='utf-8'); packs = java('LangPacks')
    names, ends = (re.findall(r'"([^"]+)"', x) for x in re.search(r'String\[\] NAMES = \{(.*?)\}, ENDS = \{(.*?)\};', packs).groups()); ok(names == [L.shown(x) for x in ids] and ends == ['.' + L.LANGS[x].file.rsplit('.', 1)[1] for x in ids], 'the app names each language and its files as the table does')
    for lang in ids:
        p = pack(lang); X = L.LANGS[lang]; ok(p['id'] == lang and p['name'] == X.name and p['example'] == {'input': L.EXAMPLE_IN, 'code': X.code + '\n', 'output': L.EXAMPLE_OUT}, lang + ': the example of the prompt is the one that the owner can try')
        ok(all(0 < len(p['about'][k]) < 90 and p['about'][k].endswith('.') for k in ('en', 'de')) and p['licence'] and p['home'].startswith('https://') and p['webview'] >= 130 and 100 < p['memory_mb'] < 1500 and 5000 <= p['limit_ms'] <= 60000, lang + ': one sentence in both languages, licence, source, engine and limits')
        ok(p['csp'].startswith("default-src 'none'; ") and "; connect-src https://pack.invalid; " in p['csp'] and not re.search(r'\*|unsafe-inline|blob:|data:', p['csp']) and set(re.findall(r'\w+://[^\s;]+', p['csp'])) == {'https://pack.invalid'}, lang + ': the policy of the page knows only the page itself')
        page = (PACKS / lang / 'index.html').read_text(encoding='utf-8'); ok(re.findall(r'src="([^"]+)"', page) == ['runner.js'] and page.count('<script') == 1 and 'content="' + p['csp'] + '"' in page and set(re.findall(r"\w+://[^\s;\"']+", page)) == {'https://pack.invalid'}, lang + ': the page has the same policy and loads only its own script')
        for d in p['downloads'] + p.get('modules', []):
            place = d['url']; ok(re.fullmatch(r'https://registry\.npmjs\.org/[@\w./-]+\.tgz|https://cdn\.jsdelivr\.net/pyodide/v[\d.]+/full/[\w.-]+\.whl', place) and '..' not in place and re.fullmatch(r'[0-9a-f]{64}', d['sha256']) and d['size'] > 1000 and place in licences, lang + ': fixed address with a checksum, named among the licences: ' + place.rsplit('/', 1)[1])
            ok(d['files'] and all(size >= 0 and re.fullmatch(r'[0-9a-f]{64}', sha) and to.startswith('pack/') and (inside or sha == d['sha256']) and not any(re.search(r'(^|/)\.\.?(/|$)|^/|\\|//|[\x00-\x1f:]', name) for name in (to, inside or '')) for size, sha, to, inside in d['files']), lang + ': every file has a checksum and a name that stays in its folder')
    ok(set(re.findall(r'"((?:[\w-]+\.)+(?:org|net|com|io|dev))"', packs)) == {'registry.npmjs.org', 'cdn.jsdelivr.net'} and 'ALONE = 30L * 1024 * 1024' in packs, 'the app itself knows only these two servers, and the size she may load alone')
    size = lambda lang: sum(d['size'] for d in pack(lang)['downloads']); alone = {x for x in ids if size(x) <= 30 * 1024 * 1024}
    ok(alone == {'python', 'typescript', 'sql', 'lua', 'java', 'c', 'cpp', 'php'}, 'eight small languages she may load by herself, four large ones are for the owner: ' + ', '.join(sorted(set(ids) - alone)))
    both = {f[1] for d in pack('c')['downloads'] for f in d['files']} & {f[1] for d in pack('cpp')['downloads'] for f in d['files']}; ok(len(both) > 3, 'C and C++ share their large files')
    modules = {m['id']: m for m in pack('python')['modules']}
    ok({'numpy', 'pandas', 'scikit-learn', 'scipy'} <= set(modules) and all(set(m['needs']) <= set(modules) for m in modules.values()) and modules['scikit-learn']['imports'] == ['sklearn'], 'the modules for AI and data, each with what it needs')
    for word in ('GNU GENERAL PUBLIC LICENSE', 'CLASSPATH', 'Mozilla Public License Version 2.0', 'PYTHON SOFTWARE FOUNDATION LICENSE VERSION 2', 'LLVM Exceptions', 'The PHP License, version 3.01', 'Apache License'):
        ok(word.casefold() in licences.casefold(), 'the licence stands there in full: ' + word)
    ok(all(re.search(r'(?m)^  ' + re.escape(m['id']) + ' ' + re.escape(m['version']) + '$', licences) for m in modules.values()), 'every module is named with its version')


# ---- which language does the owner mean? -----------------------------------------------------------------------------

def constants(source):
    """The text constants of a Java class, joined the way the compiler does it."""
    known = {}; item = r'(?:"(?:[^"\\]|\\.)*"|[A-Z_]+)'
    for name, value in re.findall(r'\b([A-Z_]+) = (' + item + r'(?:\s*\+\s*' + item + r')*)\s*[,;]', source):
        known[name] = ''.join(known[word] if word else re.sub(r'\\(.)', r'\1', text) for text, word in re.findall(r'"((?:[^"\\]|\\.)*)"|([A-Z_]+)', value))
    return known


def naming_checks():
    source = java('CreationIntent'); table = lambda name: [(k, re.sub(r'\\(.)', r'\1', v)) for k, v in re.findall(r'\{"(\w+)", "((?:[^"\\]|\\.)*)"\}', re.search(r'String\[\]\[\] ' + name + r' = \{(.*?)\n    \};', source, re.S).group(1))]
    ok(table('CLEAR') == list(L._CLEAR) and table('ODD') == list(L._ODD), 'both sides know the same names')
    known = constants(source)
    ok(known['A'] == L._A and known['Z'] == L._Z and known['WORK'] == L._WORK and known['END'] == L._END and known['BEFORE_GO'] == L._BEFORE_GO and known['CLEARLY'] == L._CLEARLY and known['BESIDE'] == L._BESIDE and known['INSIDE'] == L._INSIDE and known['OVER'] == L._OVER, 'and the same rules around a name')
    many = 0
    for row in (ROOT / 'host-tests/langs_requests.txt').read_text(encoding='utf-8').split('\n'):
        if not row.strip() or row.startswith('#'):
            continue
        want, kind, lang, text = row.split(' | ', 3); got = L.named(text); many += 1
        ok((got or {'id': '-'})['id'] == want and (got is None or got['run'] == L.runs(want) and got['name']), 'named: ' + text)
        ok(L.wanted(text) == (want if want != '-' and L.runs(want) else 'js') and (lang == '-' or lang == L.wanted(text)), 'made in: ' + text)
    ok(many > 130, 'the list of requests was read')
    for text, bare in (('Write a Python program that counts words', 'Write a program that counts words'), ('Schreib ein Programm in C++, das Wörter zählt', 'Schreib ein Programm, das Wörter zählt'), ('Write a program that adds numbers. Use Python.', 'Write a program that adds numbers.'), ('count the word "python" in a text', 'count the word "python" in a text')):
        ok(L.plain(text) == bare, 'the task without its language: ' + L.plain(text))
    ok(L.instead('Schreib ein Ruby-Programm, das Wörter zählt', True) == 'Ruby kann ich schreiben, aber hier nicht ausführen. Darum ist dieses Programm in JavaScript.' and not L.instead('Write a Python program') and not L.instead('count the words'), 'a language she can only write is said openly')
    js, py = {'code': 'x'}, {'code': 'x', 'lang': 'python'}
    for wish, spec, want in (('the same in Python, please', js, ('python', True)), ('Mach das bitte in Python', js, ('python', True)), ('übersetze es nach Go', py, ('go', True)), ('rewrite it in Rust', py, ('rust', True)), ('und jetzt als JavaScript', py, ('js', True)), ('in Python, and sort the words', js, ('python', False)),
                             ('sort the words', js, None), ('the same in Python', py, None), ('the same in Ruby', js, None), ('zähle auch das Wort Python', js, None), ('print the year of Java programs too', js, None)):
        ok(L.moved(wish, spec) == want, 'a wish for another language: %s -> %s' % (wish, L.moved(wish, spec)))


# ---- prompts, form and answers ---------------------------------------------------------------------------------------

def shape(rules):
    """The grammar of an answer as a pattern of Python. Only what the grammars of this file use."""
    lines = dict(x.split(' ::= ', 1) for x in rules.strip().split('\n'))
    def make(rule):
        out = ''
        for text, box, word, rest in re.findall(r'"((?:[^"\\]|\\.)*)"|(\[(?:[^\]\\]|\\.)*\])|([a-z]+)|([{}()|*,\d]+)', lines[rule]):
            out += re.escape(json.loads('"' + text + '"')) if text else box if box else '(?:' + make(word) + ')' if word else rest.replace('(', '(?:')
        return out
    return re.compile(make('root'))


def answer(lang, code, tests, name='Try'):
    return 'NAME: %s\nABOUT: A try.\n```%s\n%s\n```\nTESTS:\n%s\nEND' % (name, 'js' if lang == 'js' else L.LANGS[lang].tag, code, '\n'.join(tests))


def prompt_checks():
    # JavaScript was measured with real models: every word stays. Whoever changes it on purpose measures again and puts the new number here.
    own = [{'input': 'a b', 'expect': '2'}]; spec = {'name': 'Try', 'description': 'A try.', 'code': 'function run(input) {\n  return "1";\n}', 'tests': own + [{'input': 'x\ny', 'expect': 'z\\'}], 'fixed': 1}; known = {'task': 'count the\nwords', 'code': spec['code']}; fails = [{'input': 'a b', 'expect': '2', 'got': '3', 'fixed': True}]
    said = [W.GRAMMAR_PROGRAM, W.GRAMMAR_VERDICT, W.verdict_prompt('count', fails[0]), W.program_change_prompt(spec, 'sort it', 'en'), W.program_repair_prompt('count the words', None, (), 'I found no code block.', own, 'de')]
    for t, k, h in (((), None, ''), (own, known, 'Count  twice.')):
        said += [W.program_prompt('count the words', t, 'en', k, h), W.program_repair_prompt('count the words', spec, fails, '', t, 'en', False, k, h), W.program_repair_prompt('count the words', spec, fails, '', t, 'de', True)]
    ok(hashlib.sha256('\x00'.join(said).encode()).hexdigest() == JAVASCRIPT, 'JavaScript is asked for word for word as it was measured')
    ok(W.program_prompt('count', own, 'de', known, 'x', 'js') == W.program_prompt('count', own, 'de', known, 'x') and W.grammar() == W.grammar('js') == W.GRAMMAR_PROGRAM and W.tokens() == 800, 'and it is what counts when no language is given')
    for lang, X in L.LANGS.items():
        text = W.program_prompt('count the words', own, 'en', lang=lang); fence = '```' + X.tag + '\n'
        ok(text.startswith('Write a small ' + X.name + ' program.\n') and fence + X.code + '\n```' in text and X.hint in text and 'function run(input)' not in text and 'a b => 2' in text and len(text) < 6500, lang + ': the prompt has the example, the rules and the hints of this language')
        ok(all('%s => %s' % (W._show(a), W._show(e)) in text for a, e in L.EXAMPLE_TESTS) and X.code.startswith(X.first.rstrip('\n')), lang + ': the example has tests, and begins the way her answers begin')
        form = shape(W.grammar(lang)); good = answer(lang, X.code, ['%s => %s' % (W._show(a), W._show(e)) for a, e in L.EXAMPLE_TESTS]); ok(form.fullmatch(good) and not form.fullmatch(good.replace(fence, '```\n')) and not form.fullmatch(good.replace('\nEND', '')), lang + ': the example fits the form that the engine keeps her in, and a half answer does not')
        refused(lambda: W.program_parse(good, lang=lang), 'repeats the example', lang + ': an answer that only repeats the example')
        made = W.program_parse(answer(lang, X.first + 'something of her own', ['a => 1', 'b\\nc => 2', 'c => 3']), own, lang=lang)
        ok(made['lang'] == lang and made['fixed'] == 1 and [t['input'] for t in made['tests']] == ['a b', 'a', 'b\nc', 'c'] and made['code'].startswith(X.first.rstrip('\n')), lang + ': an answer is read, with the test of the owner first')
        step = W.run_step(made, ['a']); ok(step['op'] == 'run' and step['lang'] == lang and step['code'] == made['code'] and 'html' not in step and W.tokens(lang) == 1200, lang + ': it runs as a program, not as a page')
        change = W.program_change_prompt(made, 'sort it'); again = W.program_repair_prompt('count', made, [{'input': 'a', 'expect': '1', 'got': '2'}], lang=lang); fresh_ = W.program_repair_prompt('count', made, [{'input': 'a', 'expect': '1', 'got': '2'}], again=True, lang=lang)
        ok(all(fence in t and 'function run(input)' not in t for t in (change, again, fresh_)) and 'Change: sort it' in change and 'something of her own' in again and 'something of her own' not in fresh_, lang + ': changing, repairing and starting anew stay in the language')
    ok('def ' not in W.grammar('python') and shape(W.grammar('go')).fullmatch(answer('go', 'package main\n\nfunc main() { s := `raw text` ; _ = s }', ['a => 1', 'b => 1', 'c => 1'])) and not shape(W.grammar('java')).fullmatch(answer('java', 'import java.util.*;\n// a ` tick', ['a => 1', 'b => 1', 'c => 1'])), 'single backticks only in the languages that have them')
    for lang, code, want in (('php', 'echo 1;', '<?php\necho 1;'), ('php', '<?php\necho 1;', '<?php\necho 1;'), ('go', 'func main() {}', 'package main\nfunc main() {}'), ('go', '// words\npackage main\n\nfunc main() {}', '// words\npackage main\n\nfunc main() {}'), ('go', 'import "fmt"\npackage main\nfunc main() {}', 'package main\nimport "fmt"\n\nfunc main() {}'), ('python', 'print(1)', 'print(1)')):
        ok(L.whole(lang, code) == want, lang + ': the line without which nothing starts stands there once: ' + repr(L.whole(lang, code)))
    refused(lambda: W.program_parse('nothing', lang='python'), 'between ``` and ```', 'an answer without a program'); refused(lambda: W.program_parse(answer('python', 'print(1)', []), lang='python'), 'test', 'a program without tests'); refused(lambda: C.program_spec({'code': 'x' * 12001, 'tests': []}, 'python'), 'no usable code', 'a program that is far too long')
    ok('numpy' in W.program_prompt('train a decision tree', lang='python') and 'only the standard library' in W.program_prompt('count the words', lang='python') and 'nothing but SQL' in W.program_prompt('count', lang='sql'), 'the AI modules are only named when the task sounds like it')
    near = W.program_prompt('count', lang='python', known={'task': 'count', 'code': 'JSCODE', 'lang': 'js', 'same': True, 'tests': [{'input': 'a', 'expect': '1'}]})
    ok('A JavaScript program of yours that is proven to work for this task' in near and '```js\nJSCODE' in near and 'Do it the same way in Python, with the same tests.' in near and 'a => 1' in near, 'a proven program in another language shows the way, with its tests')
    ok(L.fits('Read the input as numbers with Number(x).', 'python') == '' and L.fits('Think of empty input.', 'python') == 'Think of empty input.' and L.fits('Use Number(x).', 'js') == 'Use Number(x).', 'what she learned about JavaScript stays with JavaScript')


# ---- what comes back -------------------------------------------------------------------------------------------------

# language, line, what stands there, the error text as it really came out of the page, what she reads
ERRORS = (
    ('python', 3, '    if len("abc") == 3', '  File "main.py", line 3\n    if len("abc") == 3\n                      ^\nSyntaxError: expected \':\'', 'Error in line 3 `if len("abc") == 3`: SyntaxError: expected \':\''),
    ('python', 2, '    return sum(values) / len(values)', 'Traceback (most recent call last):\n  File "main.py", line 5, in <module>\n    print(mean([]))\n  File "main.py", line 2, in mean\n    return sum(values) / len(values)\nZeroDivisionError: division by zero', 'Error in line 2 `return sum(values) / len(values)`: ZeroDivisionError: division by zero'),
    ('typescript', 4, 'return Math.sqrt(p.x;', "main.ts(4,41): error TS1005: ')' expected.\n    return Math.sqrt(p.x;", "Error in line 4 `return Math.sqrt(p.x;`: ')' expected."),
    ('typescript', 6, 'return u.address!.city;', "TypeError: Cannot read properties of undefined (reading 'city')\n   6 | return u.address!.city;\n    at city (main.ts:6:21)\n    at main.ts:10:15", "Error in line 6 `return u.address!.city;`: TypeError: Cannot read properties of undefined (reading 'city')"),
    ('sql', 3, 'SELEC a FROM t;', 'SQL error in line 3: near "SELEC": syntax error', 'Error in line 3 `SELEC a FROM t;`: near "SELEC": syntax error'),
    ('sql', 4, 'INSERT INTO t VALUES (NULL);', 'SQL error in the statement that starts in line 4: NOT NULL constraint failed: t.a', 'Error in line 4 `INSERT INTO t VALUES (NULL);`: NOT NULL constraint failed: t.a'),
    ('lua', 2, 'return t.x.y', "main.lua:2: attempt to index a nil value (field 'x')", "Error in line 2 `return t.x.y`: attempt to index a nil value (field 'x')"),
    ('java', 3, 'int x = "s";', 'Main.java:3: error: incompatible types: java.lang.String cannot be converted to int\nMain.java:4: error: cannot find symbol\n  symbol:   method undefined()\n  location: class Main', 'Error in line 3 `int x = "s";`: incompatible types: java.lang.String cannot be converted to int; line 4: cannot find symbol (method undefined())'),
    ('java', 5, 'return sum / values.length;', 'Exception in thread "main" java.lang.ArithmeticException: / by zero\n\tat Main.mean(Main.java:5)\n\tat Main.main(Main.java:10)', 'Error in line 5 `return sum / values.length;`: java.lang.ArithmeticException: / by zero'),
    ('c', 4, 'int x = 5', "main.c:4:14: error: expected ';' at end of declaration", "Error in line 4 `int x = 5`: expected ';' at end of declaration"),
    ('c', 6, 'return sum / n;', 'main.c:6:16: runtime error: division by zero', 'Error in line 6 `return sum / n;`: division by zero'),
    ('cpp', 7, 'std::cout << v.at(i);', 'uncaught exception of type std::out_of_range: vector\n    at main.cpp:7 in main', 'Error in line 7 `std::cout << v.at(i);`: uncaught exception of type std::out_of_range: vector'),
    ('php', 3, 'if ($a > 3 {', 'Parse error: syntax error, unexpected token "{" in main.php on line 3', 'Error in line 3 `if ($a > 3 {`: syntax error, unexpected token "{"'),
    ('go', 5, '"os"', 'main.go:5:2: "os" imported and not used\n    "os"\nmain.go:9:2: declared and not used: x\n    x := 1', 'Error in line 5 `"os"`: "os" imported and not used; line 9: declared and not used: x'),
    ('go', 10, 'return sum / len(values)', 'panic: runtime error: integer divide by zero\n\nmain.mean(...)\n\tmain.go:10\nmain.main()\n\tmain.go:15', 'Error in line 10 `return sum / len(values)`: panic: runtime error: integer divide by zero'),
    ('csharp', 7, 'int x = 5', 'Program.cs(7,18): error CS1002: ; expected\n    int x = 5', 'Error in line 7 `int x = 5`: ; expected'),
    ('csharp', 9, 'return sum / values.Length;', 'Unhandled exception. System.DivideByZeroException: Attempted to divide by zero.\n   at Program.Mean (Program.cs, line 9)\n   at Program.Main (Program.cs, line 15)', 'Error in line 9 `return sum / values.Length;`: System.DivideByZeroException: Attempted to divide by zero.'),
    ('dart', 6, 'return sum ~/ values.length;', 'Unhandled exception: Unsupported operation: NaN (division of whole numbers by zero)\n  at average (main.dart:6:23)   return sum ~/ values.length;\n  at main (main.dart:11:9)   print(average([]));', 'Error in line 6 `return sum ~/ values.length;`: Unsupported operation: NaN (division of whole numbers by zero)'),
    ('rust', 2, 'let n: i32 = "5";', 'error[E0308]: mismatched types\n --> main.rs:2:18\n  |\n2 |     let n: i32 = "5";\n  |            ---   ^^^ expected `i32`, found `&str`\n  |            |\n  |            expected due to this\n', 'Error in line 2 `let n: i32 = "5";`: mismatched types (expected `i32`, found `&str`)'),
    ('rust', 6, 'sum / values.len() as i32', "thread 'main' panicked at main.rs:6:5:\nattempt to divide by zero\n6 | sum / values.len() as i32\n   in mean (main.rs:6)\n   in main (main.rs:11)", 'Error in line 6 `sum / values.len() as i32`: attempt to divide by zero'),
)


def result_checks():
    for lang, line, code, said, want in ERRORS:
        code = '\n' * (line - 1) + code; got = L.error(lang, said, code); ok(got == want and L.error(lang, got, code) == got, lang + ': ' + got)
    ok(L.error('python', 'Stopped.', '') == 'Stopped.' and L.error('js', 'x is not defined (line 2)', 'a') == 'x is not defined (line 2)' and len(L.error('python', 'word ' * 500, '')) <= L.ERROR_MAX, 'other words stay as they are, but never long')
    spec = {'code': 'print(1)', 'lang': 'python', 'tests': [{'input': 'a', 'expect': '1\n2'}, {'input': 'b', 'expect': '3'}, {'input': 'c', 'expect': '4'}], 'fixed': 0}
    rows = [['a', 'ok', '1 \r\n2\n\n'], ['b', 'ok', '4\n'], ['c', 'error', 'Traceback (most recent call last):\n  File "main.py", line 1, in <module>\nNameError: x']]; r = W.judge(spec, rows)
    ok(r['passed'] == 1 and r['rows'][0]['ok'] and r['failures'][1]['got'] == 'Error in line 1 `print(1)`: NameError: x' and W.disputed(spec, rows) == [1], 'blanks at the end of a line are no mistake; a wrong result and an error are')
    ok(W.judge({**spec, 'lang': ''}, rows)['passed'] == 0 and W.judge(spec, None)['passed'] == 0 and W.judge(spec, [['a', 'ok', '1\n2']])['passed'] == 1, 'JavaScript is compared as before, and what did not run did not pass')
    code = lambda word, text: 'Here it is:\n```' + word + '\n' + text + '\n```\nHave fun.'; three = 'a = 1\nb = 2\nprint(a + b)'
    line, zeile = 'I wrote this, but I did not run it here.', 'Das habe ich geschrieben, aber hier nicht ausgeführt.'
    for text in (code('python', three), code('ruby', 'def x\n  1\nend\nputs x'), code('', 'def x(a):\n    return a\nprint(x(1))'), code('bash', 'for f in *; do\n  echo $f\ndone'), code('html', '<html>\n<script>\nalert(1)</script>\n</html>'), '```java\nclass A {\n  int b;\n}'):
        ok(L.unrun(text) == line and L.unrun(text, True) == zeile, 'a program in the chat that never ran: ' + text.split('\n')[1])
    for text in ('No program here.', code('python', 'print(1)'), code('json', '{\n"a": 1,\n"b": 2\n}'), code('bash', 'cd app\nmake\nmake install'), code('', 'one line\nanother line\na third line'), code('html', '<p>\nHello\n</p>'), code('python', three) + ' I have not tested it.', code('python', three) + ' Ich habe es nicht ausgeführt.', code('python', three) + ' It is untested.', '', None):
        ok(L.unrun(text) == '', 'nothing to add: ' + repr(text)[-70:])


# ---- whole jobs --------------------------------------------------------------------------------------------------------

def call(command, **data):
    return json.loads(b.dispatch(command, json.dumps(data)))


def fresh(language='en'):
    b._root = None; b._core = None; sys.modules.pop('genesis_core', None)
    b.configure(tempfile.mkdtemp(prefix='gen78langs')); b.set_language(language)
    assert call('create', password=PW, confirm=PW).get('unlocked')
    assert 'error' not in call('convenience_mode', password=PW, required=False, confirmed=True)
    assert 'error' not in call('self_study', enabled=True, confirmed=True)
    for name in ('projects', 'ideas'):
        drive.switch(b._core, name, False)
    for name in ('topics', 'page'):
        selfpage.switch(b._core, name, False)
    growth.switch(b._core, False)
    return b._core


def python(code, inputs):
    """Stands in for the page of Python. The programs are those written in this file."""
    out = []
    for text in inputs:
        p = subprocess.run([sys.executable, '-I', '-c', code], input=text, capture_output=True, text=True, timeout=20, encoding='utf-8'); out.append([text, 'error', p.stderr.replace('File "<string>"', 'File "main.py"')] if p.returncode else [text, 'ok', p.stdout])
    return out


def box(html, inputs):
    s = re.findall(r'<script>(.*?)</script>', html, flags=re.S)
    js = 'var window=globalThis;try{(0,eval)(%s)}catch(e){}\ntry{(0,eval)(%s)}catch(e){}\nvar O=[];%s.forEach(function(i){var r=JSON.parse(window.__genesisRun(i));O.push([i,r.ok?"ok":"error",r.out])});console.log(JSON.stringify(O))' % (json.dumps(s[0]), json.dumps(s[1]), json.dumps(inputs))
    return json.loads(subprocess.run(['node', '-e', js], capture_output=True, text=True, timeout=20, encoding='utf-8').stdout.strip().split('\n')[-1])


class Model:
    """Gives the prepared answers in turn and keeps every step it saw."""

    def __init__(self, *answers):
        self.answers = list(answers); self.asked = []; self.ran = []

    def hands(self, step):
        if step['op'] == 'ask':
            self.asked.append(step); assert self.answers, 'asked once too often: ' + step['prompt'][-300:]
            return {'text': self.answers.pop(0), 'millis': 1000, 'tokens': 50, 'finish': 'eos'}
        self.ran.append(step); return {'outputs': python(step['code'], step['inputs']) if step.get('lang') == 'python' else box(step['html'], step['inputs'])}


def window(core, model, **k):
    step = making.start(core, **k)
    while step['op'] != 'done':
        step = making.took(core, {'id': step['id'], **model.hands(step)}, k.get('language', 'en'))
    return step


CAN = {'ask': True, 'web': False, 'run': True, 'langs': ['python']}


def by_herself(core, model, now, can=CAN, broken=None, most=40):
    """Lets her work until nothing is left. broken: a language whose files are gone although the app named it."""
    events = []
    for _ in range(most):
        step = work.next_step(core, {'can': can}, now); events += step['events']
        if step['op'] == 'idle':
            return events
        came = {'failed': 'pack', 'detail': broken} if broken and step['op'] == 'run' and step.get('lang') == broken else model.hands(step)
        events += work.result(core, {'id': step['id'], **came}, now)['events']; now += 5
    raise AssertionError('she never comes to an end')


WRONG = 'import sys\ntext = sys.stdin.read().strip("\\n")\nprint(len(text.split(" ")))'
RIGHT = 'import sys\nprint(len(sys.stdin.read().split()))'
OTHER = 'import re, sys\nprint(len(re.findall(r"\\S+", sys.stdin.read())))'
GOOD = ['one two => 2', 'a b c => 3', 'x => 1']
JS = 'function run(input) {\n  return String(input.split(/\\s+/).filter(Boolean).length);\n}'
said = lambda events: [e['message'] for e in events if e.get('message')]
saved = lambda events: [e['save'] for e in events if e.get('save')]


def job_checks():
    core = fresh(); now = int(time.time())
    # in the window: a first program with a mistake, then the right one
    m = Model(answer('python', WRONG, GOOD), answer('python', RIGHT, GOOD, 'Words')); o = window(core, m, kind='program', request='Write a Python program that counts the words, with many blanks between them', examples='a   b => 2')
    ok(o['end'] == 'works' and o['rounds'] == 2 and o['spec']['lang'] == 'python' and o['spec']['code'] == RIGHT and 'html' not in o and 'Round 1: 3 of 4 tests passed' in o['log'] and 'Round 2' in o['log'], 'a program in Python is written, run, corrected and only then finished')
    ok(all(s['lang'] == 'python' and 'html' not in s for s in m.ran) and '```python\n' + WRONG in m.asked[1]['prompt'] and m.asked[0]['grammar'] == W.grammar('python') and m.asked[0]['tokens'] == 1200, 'every step names the language')
    task = 'count the words, with many blanks between them'; ok(making.kept(core, 'tool-1')['title'] == 'Words' and shelf.find(core, task, 'python')['same'], 'what is finished joins her shelf')
    js = shelf.find(core, task, 'js'); ok(not js or js['row']['spec']['code'] != RIGHT, 'as a program in Python: nobody takes it for JavaScript')
    m = Model(answer('python', OTHER, GOOD)); ev = by_herself(core, m, now + 5); ok(m.asked[0]['prompt'].startswith('Write a small Python program.') and all(x['lang'] == 'python' for x in m.ran) and any('Both give the same results' in e['text'] for e in ev), 'her second look at it is in Python, too')
    broken = Model(*[answer('python', WRONG, ['p%d q => 2' % i, 'r%d => 1' % i, 's t%d u => 3' % i]) for i in range(8)]); o = window(core, broken, kind='program', request='count the words in Python and join hyphens', examples='a   b => 2'); ok(o['end'] == 'fails', 'a program that fails a test is never "finished"'); making.forget(core)
    # JavaScript as before: the shelf answers at once
    o = window(core, Model(), kind='program', request='count the words'); ok(o['shelf'] and o['end'] == 'works' and not o['spec'].get('lang') and 'html' in o, 'JavaScript goes its old way'); making.forget(core)
    # a proven JavaScript program shows the way in another language
    m = Model(answer('python', RIGHT, GOOD, 'Word count')); o = window(core, m, kind='program', request='Schreib ein Python-Programm, das die Wörter in einem Text zählt', language='de'); ok(o['end'] == 'works' and not o['shelf'] and 'A JavaScript program of yours that is proven to work for this task: count the words\n```js\n' in m.asked[0]['prompt'], 'what she can already do in JavaScript helps her in the new language'); making.forget(core)
    o = window(core, Model(answer('js', JS, GOOD, 'Zähler')), kind='program', request='Schreib ein Ruby-Programm, das die Zeilen mit einem Punkt zählt', language='de'); ok(o['log'].startswith('Ruby kann ich schreiben, aber hier nicht ausführen. Darum ist dieses Programm in JavaScript.\nRunde 1') and o['end'] == 'works', 'a language that cannot run here: she says so'); making.forget(core)
    # "the same in Python"
    old = {'name': 'Words', 'description': '', 'code': JS, 'tests': [{'input': 'a b', 'expect': '2'}, {'input': '- x', 'expect': '2'}]}; m = Model(answer('python', RIGHT, GOOD)); o = window(core, m, kind='program', request='count the words', spec=old, wish='the same in Python, please')
    ok(o['end'] == 'works' and o['spec']['lang'] == 'python' and o['spec']['tests'][:2] == old['tests'] and JS in m.asked[0]['prompt'] and [r for r in m.ran[0]['inputs'][:2]] == ['a b', '- x'], 'the same in another language: the old tests have to pass, exactly as they are'); making.forget(core)
    # by herself: a wish in Python, saved with its language, and a second look in the same language
    wid = making.wish(core, 'program', 'Write a Python program that counts words that are longer than two letters', now=now); long_ = 'import sys\nprint(sum(1 for w in sys.stdin.read().split() if len(w) > 2))'; again = 'import sys\nn = 0\nfor w in sys.stdin.read().split():\n    n += len(w) > 2\nprint(n)'; T = ['one two => 2', 'a b => 0', 'abc d => 1']
    ev = by_herself(core, Model(answer('python', long_, T, 'Long words'), answer('python', again, T, 'Long words')), now + 10); s = saved(ev)
    ok(len(s) == 1 and s[0]['extra']['lang'] == 'python' and json.loads(s[0]['text'])['lang'] == 'python' and any('Finished: Long words' in x['title'] for x in said(ev)) and any('Both give the same results' in e['text'] for e in ev), 'by herself she makes it, saves it with its language and writes it a second time in the same one')
    # the language is not on the phone: she asks once and goes on by herself later
    making.wish(core, 'program', 'Write a Rust program that adds two numbers', now=now); ev = by_herself(core, Model(), now + 3600); ask = said(ev)
    ok(len(ask) == 1 and ask[0]['title'] == 'I need Rust for this' and 'Settings → Plugins → Programming languages' in ask[0]['text'] and by_herself(core, Model(), now + 7200) == [], 'a language that is missing: she says once what she needs, and nothing fails')
    # the app thought it was there, but a file is gone: the job waits, it does not count against her
    core = fresh('de'); making.wish(core, 'program', 'Schreib ein Python-Programm, das Kommas zählt', now=now); commas = 'import sys\nprint(sys.stdin.read().count(","))'; T = ['a,b => 1', 'x => 0', 'a,b,c => 2']
    m = Model(answer('python', commas, T, 'Kommas')); ev = by_herself(core, m, now + 10, broken='python'); parked = work.load(core); ok(not saved(ev) and len(parked['wishes']) == 1 and not parked['wishes'][0]['tries'] and len(m.asked) == 1, 'a language that is gone in the middle: the job waits with its program')
    ev = by_herself(core, Model(answer('python', 'import sys\nn = 0\nfor c in sys.stdin.read():\n    n += c == ","\nprint(n)', T, 'Kommas')), now + 2 * 3600); ok(len(saved(ev)) == 1 and any('Fertig: Kommas' in x['title'] for x in said(ev)), 'and is finished when the language is back, without writing it anew')
    ok(work.Work(core, now, can={'ask': True, 'run': True, 'langs': ['go', 'ruby', 5]}).s['can'] == {'ask': True, 'web': False, 'run': True, 'lang:go': True}, 'she only believes the names of the table')


def bridge_checks():
    fresh(); own = [{'input': 'a', 'expect': '1'}]
    r = call('workshop', op='start', kind='program', language='en', request='count the words longer than 9 letters', examples='', lang='python'); ok(r['lang'] == 'python' and r['prompt'].startswith('Write a small Python program.') and r['grammar'] == W.grammar('python') and r['tokens'] == 1200, 'the window asks in the language of the request')
    r = call('workshop', op='start', kind='program', language='de', request='Schreib ein Swift-Programm, das Punkte zählt', examples='', lang='js'); ok('lang' not in r and r['note'].startswith('Swift kann ich schreiben') and r['grammar'] == W.GRAMMAR_PROGRAM, 'or says why it is JavaScript')
    r = call('workshop', op='start', kind='program', language='en', request='count the dots', examples=''); ok(set(r) == {'prompt', 'grammar', 'tokens', 'seconds', 'rounds', 'examples'}, 'JavaScript as before')
    draft = answer('python', RIGHT, GOOD); r = call('workshop', op='build', kind='program', language='en', request='count', examples='', draft=draft, lang='python', fixed=own); ok(r['ok'] and r['lang'] == r['spec']['lang'] == 'python' and r['spec']['tests'][0] == own[0] and r['spec']['fixed'] == 1 and r['html'] == '', 'her answer becomes a program with the tests it has to pass')
    spec = r['spec']; rows = python(spec['code'], [t['input'] for t in spec['tests']]); ok(call('workshop', op='judge', kind='program', spec=spec, results=rows)['passed'] == 4, 'every result is compared')
    rows[1] = ['one two', 'ok', '3\n']; asks = call('workshop', op='disputes', kind='program', request='count', spec=spec, results=rows)['asks']; ok([a['index'] for a in asks] == [1] and call('workshop', op='settle', kind='program', spec=spec, results=rows, verdicts=[{'index': 1, 'answer': 'Answer: A'}])['passed'] in (3, 4), 'a test in doubt gets its referee, as for JavaScript')
    r = call('workshop', op='repair', kind='program', language='en', request='count', spec=spec, lang='python', fixed=own, failures=[{'input': 'a', 'expect': '1', 'got': 'Error in line 2'}]); ok('```python\n' + RIGHT in r['prompt'] and 'a => 1' in r['prompt'] and r['tokens'] == 1200, 'and a repair stays in the language')
    old = {'name': 'W', 'description': '', 'code': JS, 'tests': own + [{'input': 'b c', 'expect': '2'}]}; r = call('workshop', op='change', kind='program', language='en', request='count the words', spec=old, wish='the same in Python'); ok(r['lang'] == 'python' and r['request'] == 'count the words' and r['fixed'] == old['tests'] and JS in r['prompt'], 'the window can bring a program into another language')
    r = call('workshop', op='change', kind='program', language='en', request='count the words', spec=old, wish='sort them'); ok('lang' not in r and 'fixed' not in r and 'Change: sort them' in r['prompt'], 'every other change stays a change')
    r = call('workshop', op='change', kind='program', language='en', request='count', spec={**old, 'code': RIGHT, 'lang': 'python'}, wish='sort them'); ok(r['lang'] == 'python' and '```python\n' + RIGHT in r['prompt'], 'also in Python')
    ok(call('langs', op='named', text='a program in Go') == {'lang': 'go', 'named': {'id': 'go', 'name': 'Go', 'run': True}} and call('langs', op='unrun', answer='```ruby\na\nb\nc\n```', language='de')['text'].startswith('Das habe ich geschrieben'), 'the app can ask for the language and for the honest line')
    block = 'Here you are:\n```python\na = 1\nb = 2\nprint(a + b)\n```'; rows = lambda **k: call('record_chat', text='A program, please', **k)['history'][-1]
    ok(rows(answer=block, kind='model', model='test')['unrun'] == 'I wrote this, but I did not run it here.' and 'unrun' not in rows(answer='Hello.', kind='model', model='test') and 'unrun' not in rows(answer=block, kind='tool', tool_origin='Shelf'), 'below a program that a model wrote in the chat it says that nobody ran it')
    b.set_language('de'); ok([t['unrun'] for t in call('record_chat', text='Danke', answer='Gern.', kind='model', model='test')['history'] if 'unrun' in t] == ['Das habe ich geschrieben, aber hier nicht ausgeführt.'], 'in the language of the app')


# ---- the app ------------------------------------------------------------------------------------------------------------

def app_checks():
    """What must never change without somebody noticing: a closed page, checked files, no hidden loading."""
    page, sealed, packs, hands, screen, loop = (java(x) for x in ('LangPage', 'QuietBox', 'LangPacks', 'QuietHands', 'LangScreen', 'SelfWorkLoop'))
    ok('setBlockNetworkLoads(true)' in sealed and 'addJavascriptInterface' not in sealed + java('LangBox') + page and 'HOME = "https://pack.invalid/"' in page and '403' in page, 'the page of a language: no network, no way into the app, every other address is refused')
    ok('need > LangPacks.ALONE || !place() || !SelfWork.web(c)) throw new Failed("pack", p.id)' in hands and 'tell.accept(Lang.t("Loading "' in hands, 'by herself she loads small languages only, only on Wi-Fi, and never silently')
    ok(screen.index('GenSide.stopAndWait(5000);\n') < screen.index('box.run(page, Collections.singletonList(text))') < screen.index('LangBox.room(a, p);') and 'GenSide.stopAndWait(5000); LangBox b' in java('LangBox') and 'finally { PLAYING.decrementAndGet(); }' in screen, 'a program of the owner comes first: her own work beside the window ends before it, and the app can ask whether one runs')
    ok('MessageDigest' in packs and 'renameTo' in packs and 'getHost().equals("registry.npmjs.org")' in packs and 'getHost().equals("cdn.jsdelivr.net")' in packs, 'files count only after their checksum, and come only from the two known servers')
    ok(re.search(r'step\.optString\("lang"', loop) or 'optString("lang")' in loop, 'her own work hands the language to the page')
    pairs = re.findall(r'Lang\.t\("((?:[^"\\]|\\.)*)", "((?:[^"\\]|\\.)*)"', screen); ok(len(pairs) > 50 and all(a.strip() and d.strip() for a, d in pairs), 'every text of her window stands there in both languages (%d)' % len(pairs))
    ok(not re.search(r'\bSie\b(?! (?:schreibt|belegt|wird|hat|ist))|\bIhr(?:e|en|er|em|es)?\b', ' '.join(d for _, d in pairs)), 'and speaks to the owner with "du"')


JAVASCRIPT = '8cf9af89dd268df031144ec2d6dc636d9fba77689ec5a5320852f04f9b8b5167'

if __name__ == '__main__':
    table_checks(); naming_checks(); prompt_checks(); result_checks(); job_checks(); bridge_checks(); app_checks()
    print('PASS update78 langs %d checks' % n)
