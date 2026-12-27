"""Update 77: her programming workshop.

Gen writes a program, runs it in her sealed box (JavaScript only: no network, no files, no bridge into the app),
reads what failed, and fixes it herself, round after round. Two kinds:

  program  function run(input) with tests "input => expected output". A program is only saved when every test passes.
  app      one HTML page with its own interface. It is loaded once in the sealed box; script errors go back to her.

Update 78: a program may also be written in one of the languages of native_langs (lang). It then reads its input as text from
standard input and prints the result, and it runs in its own sealed page (LangBox). For JavaScript every word stays as it was measured.

This module only builds prompts and checks text. It runs nothing and opens no network connection. What the model
writes is data: it is checked here before the box sees it, and nothing it writes reaches the rest of the app.
"""
import re

import native_creations as creations
import native_appcheck as appcheck
import native_blocks as blocks
import native_jscheck as jscheck
import native_langs as langs

ROUNDS = 4                 # model answers per build: the first draft and up to three repairs
APP_MAX = 16000
TESTS_MAX = 12
OWN_TESTS = 5              # of her own tests the first five different ones count; small models repeat lines without end
_ARROW = re.compile(r'\s*(?:=>|⇒|→|->)\s*')
_EMPTY = re.compile(r'^\(?(?:empty|leer|nothing|nichts)\)?$', re.I)


def _lang(language):
    return 'German' if language == 'de' else 'English'


def _request(text):
    if not isinstance(text, str) or not text.strip() or len(text) > 4000:
        raise ValueError('Describe what to create (up to 4000 characters).')
    return text.strip()


def examples(text):
    """The owner's own examples, one per line: input => expected output. They are fixed tests she cannot change."""
    out = []
    if not isinstance(text, str):
        return out
    for line in text[:6000].split('\n'):
        line = line.strip()
        line = re.sub(r'^(?:[-*•]|\d{1,2}[.)])\s+', '', line)
        parts = _ARROW.split(line, 1)
        if len(parts) != 2 or not parts[1].strip():
            continue
        given = _side(parts[0])
        out.append({'input': '' if _EMPTY.match(given.strip()) else given[:2000], 'expect': _side(parts[1])[:2000]})
        if len(out) >= 8:
            break
    return out


def readable(text):
    """An example of the owner that cannot be read must not be dropped in silence: they would believe that it counts."""
    for line in str(text or '')[:6000].split('\n'):
        parts = _ARROW.split(line.strip(), 1)
        if line.strip() and (len(parts) != 2 or not parts[1].strip()):
            raise ValueError('Please write every example with both sides: input => result.')
    return examples(text)


def proven(tests):
    """Tests of a program of hers that a new one has to pass as well, exactly as they are."""
    good = [t for t in tests if isinstance(t, dict) and isinstance(t.get('input'), str) and isinstance(t.get('expect'), str)] if isinstance(tests, list) else []
    return [{'input': t['input'][:2000], 'expect': t['expect'][:2000]} for t in good[:8]]


def _show(text):
    return text.replace('\\', '\\\\').replace('\n', '\\n').replace('\t', '\\t')


def _tests_text(tests):
    return '\n'.join((_show(t['input']) if t['input'] else '(empty)') + ' => ' + _show(t['expect']) for t in tests)


_ESC = re.compile(r'\\(n|t|\\)')


def _side(text):
    """One side of a test line as she meant it: without the quotes small models put around it, and with \\n read as a line break."""
    t = text.strip().strip('`').strip()
    if len(t) >= 2 and t[0] == t[-1] and t[0] in '"\'' and t.count(t[0]) == 2:
        t = t[1:-1]
    return _ESC.sub(lambda m: {'n': '\n', 't': '\t', '\\': '\\'}[m.group(1)], t)


_FUNC = re.compile(r'(?m)^\s*(?:async\s+)?function\s+([A-Za-z_$][\w$]*)\s*\(')
_RUN_VAR = re.compile(r'(?m)^\s*(?:const|let|var)\s+run\s*=')
_VAR_FUNC = re.compile(r'(?m)^\s*(?:const|let|var)\s+([A-Za-z_$][\w$]*)\s*=\s*(?:function\b|\([^)]*\)\s*=>|[A-Za-z_$][\w$]*\s*=>)')


def _entry(code):
    """Small models often give the function another name. The first function she wrote then becomes run."""
    if re.search(r'function\s+run\s*\(', code):
        return code
    if _RUN_VAR.search(code):
        return _RUN_VAR.sub(lambda m: m.group(0).replace('run', '__run', 1), code, 1) + '\nfunction run(input) { return __run(input); }'
    m = _FUNC.search(code) or _VAR_FUNC.search(code)
    return code + '\nfunction run(input) { return ' + m.group(1) + '(input); }' if m else code


# A worked example of another task. With placeholder lines ("first input => …") small models copied the placeholders as tests.
_FORMAT = ('Answer in exactly this form and nothing else. This is an example for another task ("is the number even? answer yes or no"):\n'
           'NAME: Even check\n'
           'ABOUT: Says yes when the number is even, otherwise no.\n'
           '```js\nfunction run(input) {\n  return Number(input) % 2 === 0 ? "yes" : "no";\n}\n```\n'
           'TESTS:\n'
           '4 => yes\n'
           '7 => no\n'
           '10 => yes\n'
           'END\n')
_RULES = ('Rules: plain JavaScript, one function run(input) that takes a string and returns a string. Helper functions are fine. '
          'Return the words the task asks for (for example yes or no), never true or false unless the task asks for them. '
          'No network, no libraries, no DOM, no timers. Each test is one line: the input, then =>, then the exact text run must return. '
          'No quotes around the input or the output. Inside a test write \\n for a line break. '
          'Write exactly 3 different tests, then the word END. Work each expected output out by hand, step by step, before you write it down.')


def _form(lang, request=''):
    """What to write, the answer form with a worked example, and the rules, for a language of native_langs."""
    if lang == 'js':
        return 'Write a small program.\n', _FORMAT, _RULES
    L = langs.LANGS[lang]
    return ('Write a small ' + L.name + ' program.\n',
            'Answer in exactly this form and nothing else. This is an example for another task ("' + langs.TASK + '"):\n'
            'NAME: Sums by name\n'
            'ABOUT: Adds up the numbers of every name.\n'
            + _fence(lang) + L.code + '\n```\n'
            'TESTS:\n' + _tests_text([{'input': a, 'expect': b} for a, b in langs.EXAMPLE_TESTS]) + '\nEND\n',
            'Rules: one complete ' + L.name + ' program, ' + langs.libraries(lang, request) + '. It reads its whole input as text from standard input and prints only the result: no question, no greeting, no explanation. '
            'Print the words the task asks for (for example yes or no), never true or false unless the task asks for them. '
            'No network, no files. Each test is one line: the input, then =>, then the exact text the program must print. '
            'No quotes around the input or the output. Inside a test write \\n for a line break. '
            'Write exactly 3 different tests, then the word END. Work each expected output out by hand, step by step, before you write it down.\n'
            'In ' + L.name + ':\n' + L.hint)


def _fence(lang):
    return '```' + ('js' if lang == 'js' else langs.LANGS[lang].tag) + '\n'


def _proven(known, lang):
    """A program of hers for the same or a similar task. One in another language shows the way, and its tests are proven, too."""
    if not known or not known.get('code'):
        return ''
    other = langs.checked(known.get('lang'))
    if other == lang:
        return '\nA program of yours that is proven to work for this similar task: ' + _show(str(known.get('task', '')))[:300] + '\n' + _fence(lang) + known['code'][:3000] + '\n```\nUse what fits and change what is different.\n'
    return ('\nA ' + langs.shown(other) + ' program of yours that is proven to work for ' + ('this task' if known.get('same') else 'this similar task') + ': ' + _show(str(known.get('task', '')))[:300] + '\n' + _fence(other) + known['code'][:3000]
            + '\n```\n' + ('Its tests:\n' + _tests_text(known['tests'][:4]) + '\n' if known.get('tests') else '') + 'Do it the same way in ' + langs.shown(lang) + (', with the same tests.\n' if known.get('same') else ' and change what is different.\n'))


def _head(request, owner_tests=(), language='en', known=None, hint='', lang='js'):
    """The same beginning for the first answer, every repair and every fresh try, so the engine reads it only once (Update 78)."""
    fixed = ('\nThe person gave these examples. They must pass exactly; do not change them:\n' + _tests_text(owner_tests) + '\n') if owner_tests else ''
    first, form, rules = _form(lang, request)
    return (first + form + rules + ('\n' + ' '.join(str(hint).split())[:300] if hint else '') + _proven(known, lang) + fixed
            + '\nWrite NAME and ABOUT in ' + _lang(language) + '.\nTask: ' + _request(request))


def program_prompt(request, owner_tests=(), language='en', known=None, hint='', lang='js'):
    return _head(request, owner_tests, language, known, hint, lang)


def _code(draft, tag):
    """The first fenced block with this tag, else the first fenced block, else ''."""
    m = re.search(r'```(?:' + tag + r')[^\n]*\n(.*?)```', draft, flags=re.S | re.I) or re.search(r'```[^\n]*\n(.*?)```', draft, flags=re.S)
    return m.group(1).strip() if m else ''


# Update 78: the answer form as a grammar for the engine. With it she cannot leave the form: the code block, function run and three tests are always there, and the answer ends.
# Every line has a length limit: without one a small model can write a single line without end.
GRAMMAR_PROGRAM = ('root ::= "NAME: " line "\\nABOUT: " line "\\n```js\\nfunction run(input) {\\n" code "```\\nTESTS:\\n" test test test "END"\n'
                   'line ::= [^\\n]{1,160}\n'
                   'code ::= [^`]*\n'
                   'test ::= tin " => " [^\\n]{1,200} "\\n"\n'
                   'tin ::= tch{0,200}\n'
                   'tch ::= [^\\n=] | "=" [^\\n>]\n')


def grammar(lang='js'):
    """The same form with the fence of the language and the first line of its programs. Backticks inside the code only where the language has them."""
    if lang == 'js':
        return GRAMMAR_PROGRAM
    L = langs.LANGS[lang]; head = (_fence(lang) + L.first).replace('\\', '\\\\').replace('"', '\\"').replace('\n', '\\n')
    out = GRAMMAR_PROGRAM.replace('```js\\nfunction run(input) {\\n', head)
    return out.replace('code ::= [^`]*\n', 'code ::= ([^`] | "`" [^`] | "``" [^`])*\n') if L.ticks else out


def tokens(lang='js'):
    """Room for one answer. Some languages need more words for the same thing; the form ends the answer long before that."""
    return 800 if lang == 'js' else 1200


GRAMMAR_VERDICT = 'root ::= "Reason: " [^\\n]{1,240} "\\nAnswer: " ("A" | "B")\n'
VERDICTS_MAX = 3


def verdict_prompt(request, failure, swap=False):
    """A test of her own disagrees with her program, and the program ran without an error. Which of the two outputs is right? A short question is easier for her than a whole new answer."""
    a, b = (failure['got'], failure['expect']) if swap else (failure['expect'], failure['got'])
    return ('Task: ' + _request(request) + '\nInput: ' + (_show(failure['input']) or '(empty)')[:400] + '\nTwo outputs were given for this input.\nA: ' + _show(a)[:400] + '\nB: ' + _show(b)[:400] +
            '\nWork the right output out by hand, step by step, from the task and the input alone. Then say which of the two is exactly right.\n'
            'Answer in exactly this form:\nReason: one short line\nAnswer: A or B')


def verdict_parse(answer, swap=False):
    """'test' when the test expected the wrong output (the program was right), 'program' when the program is wrong. Unclear answers count against the program."""
    text = re.sub(r'<think>.*?</think>', '', answer if isinstance(answer, str) else '', flags=re.S)
    m = re.search(r'(?im)^\s*(?:Answer|Antwort)\s*[:：]\s*\**\s*([AB])\b', text) or re.fullmatch(r'\s*([AB])\s*\.?\s*', text)
    if not m:
        return 'program'
    program_letter = 'A' if swap else 'B'
    return 'test' if m.group(1).upper() == program_letter else 'program'


def settle(spec, results, verdicts):
    """After the referee step: tests she judged wrong take the program's output. At least one test must pass as she first wrote it, else nothing is proven.
    verdicts: {test index: 'test'|'program'}. Returns the judge result with 'corrected' (how many tests she corrected)."""
    results = came(spec, results); first = judge(spec, results)
    if not first['failures']:
        first['corrected'] = 0
        return first
    fixed = int(spec.get('fixed') or 0); changed = 0
    if first['passed'] >= 1:
        for i, row in enumerate(first['rows']):
            r = results[i] if i < len(results) else None
            if not row['ok'] and i >= fixed and r and r[1] == 'ok' and verdicts.get(i) == 'test' and str(r[2]).strip():
                spec['tests'][i]['expect'] = str(r[2])[:2000]; spec['tests'][i]['corrected'] = True; changed += 1
    out = judge(spec, results)
    out['corrected'] = changed
    return out


def disputed(spec, results):
    """Indexes of her own tests that ran without an error but returned something else than she expected (at most VERDICTS_MAX)."""
    out = []; fixed = int(spec.get('fixed') or 0); results = came(spec, results)
    for i, t in enumerate(spec.get('tests') or []):
        r = results[i] if isinstance(results, list) and i < len(results) and isinstance(results[i], list) and len(results[i]) == 3 else None
        if i >= fixed and r and r[1] == 'ok' and not _same(spec, str(r[2]), t['expect']) and str(r[2]).strip():
            out.append(i)
    return out[:VERDICTS_MAX]


def program_parse(draft, owner_tests=(), previous=None, lang='js'):
    """The checked program {name, description, code, tests} or ValueError with a reason she can act on.
    previous: her last program; a repair answer that only corrects the tests keeps its code."""
    if not isinstance(draft, str) or not draft.strip():
        raise ValueError('The answer was empty.')
    text = re.sub(r'<think>.*?</think>', '', draft[:creations.MAX_TEXT], flags=re.S)
    code = _code(text, 'js|javascript' if lang == 'js' else langs.LANGS[lang].tags)
    name = ''; about = ''; tests = []
    kept = False
    if not code and isinstance(previous, dict) and isinstance(previous.get('code'), str) and re.search(r'(?im)^\s*TESTS?\s*[:：]?\s*$', text):
        code = previous['code']; kept = True
    if code and lang == 'js' and not kept:
        code = appcheck.loosen(code)
    if code:
        rest = text.split('```')
        tail = text if kept else rest[-1] if len(rest) >= 3 else ''
        for line in tail.split('\n'):
            line = line.strip()
            if re.match(r'(?i)^(?:END|ENDE)\b', line):
                break
            if not line or re.match(r'(?i)^tests?\s*[:：]?$', line):
                continue
            parts = _ARROW.split(re.sub(r'^(?:[-*•]|\d{1,2}[.)])\s+', '', line), 1)
            if len(parts) == 2 and parts[1].strip():
                given = _side(parts[0])
                if not any(t['input'] == given for t in tests):
                    tests.append({'input': '' if _EMPTY.match(given.strip()) else given, 'expect': _side(parts[1])})
                if len(tests) >= OWN_TESTS:
                    break
        m = re.search(r'(?im)^\s*NAME\s*[:：]\s*(.+)$', text)
        name = m.group(1).strip() if m else ''
        m = re.search(r'(?im)^\s*(?:ABOUT|DESCRIPTION|BESCHREIBUNG)\s*[:：]\s*(.+)$', text)
        about = m.group(1).strip() if m else ''
    else:
        try:
            plan = creations.extract_json(text)            # the older form: one JSON object
        except ValueError:
            if lang != 'js':
                raise ValueError('I found no code block. The code must stand between ``` and ```.')
            raise ValueError('I found no code block. The code must stand between ```js and ```.')
        code = plan.get('code') if isinstance(plan.get('code'), str) else ''
        name = str(plan.get('name') or ''); about = str(plan.get('description') or '')
        tests = [t for t in (plan.get('tests') or []) if isinstance(t, dict)] if isinstance(plan.get('tests'), list) else []
    fixed = [dict(t) for t in owner_tests][:8]
    seen = {t['input'] for t in fixed}
    merged = fixed + [t for t in tests if isinstance(t.get('input'), (str, int, float)) and str(t.get('input')) not in seen]
    plan = {'name': name, 'description': about, 'code': _entry(code) if isinstance(code, str) and lang == 'js' else code, 'tests': merged[:TESTS_MAX]}
    spec = creations.tool_spec(plan) if lang == 'js' else creations.program_spec(plan, lang)
    spec['fixed'] = len(fixed)
    return spec


def run_step(spec, inputs, line='', values=False):
    """What the phone runs: a page for JavaScript, the program itself for every other language. values: the page gives back what every line did (JavaScript only)."""
    lang = langs.checked(spec.get('lang'))
    return {'op': 'run', **({'html': program_html(spec, True, values)} if lang == 'js' else {'lang': lang, 'code': spec['code']}), 'inputs': inputs, 'line': line}


def program_html(spec, check=False, values=False):
    """The page for the sealed box. A syntax error in her code is caught and reported as a failed run, with its message.
    check: while she tries it out, a parser reads the code first (native_jscheck); a finished tool runs as it is."""
    code = jscheck.scripts(spec['code'], values) if check else jscheck.plain(spec['code'])
    return ('<!DOCTYPE html><html><head><meta charset="utf-8"><meta http-equiv="Content-Security-Policy" content="' + creations._CSP + '"></head><body>'
            '<script>"use strict";window.__genesisErr="";window.onerror=function(m,s,l){window.__genesisErr=String(m).replace(/^Uncaught /,"").replace(/Failed to execute \'\\w+\' on \'\\w+\': /,"")+(l>1?" (line "+(l-1)+")":"");return true;};'
            'window.__genesisRun=function(input){if(typeof run!=="function")return JSON.stringify({ok:false,out:"The code did not load: "+(window.__genesisErr||"function run is missing")});'
            'if(window.__begin)__begin();var good=false,out;'
            'try{out=String(run(String(input)));good=true;}catch(e){out=String(e&&e.message||e);var q=out.indexOf("(line ")<0&&String(e&&e.stack||"").match(/:(\\d+):\\d+/);out="Error: "+out+(q&&q[1]>1?" (line "+(q[1]-1)+")":"");}'
            + ('out=(window.__values?__values():"")+"\\n"+(good?"":out);good=true;' if values else '') + 'return JSON.stringify({ok:good,out:out});};</script>'
            + code + '</body></html>')


def came(spec, results):
    """The rows of the box. In another language the errors get short and name her own line."""
    return langs.results(spec['lang'], spec['code'], results) if spec.get('lang') else results


def _same(spec, got, expect):
    """Blanks at the end of a printed line are no mistake in a language that prints."""
    return got.strip() == expect.strip() or bool(spec.get('lang')) and langs.tidy(got).strip() == langs.tidy(expect).strip()


def judge(spec, results):
    """Compares what the box returned with what was expected. results: [[input, 'ok'|'error', output], …] in test order."""
    tests = spec.get('tests') or []; results = came(spec, results)
    rows = []; failures = []
    for i, t in enumerate(tests):
        r = results[i] if isinstance(results, list) and i < len(results) and isinstance(results[i], list) and len(results[i]) == 3 else None
        got = str(r[2]) if r else 'no result (the run was stopped)'
        good = bool(r) and r[1] == 'ok' and _same(spec, got, t['expect'])
        rows.append({'input': t['input'], 'expect': t['expect'], 'got': got[:400], 'ok': good, 'fixed': i < int(spec.get('fixed') or 0)})
        if not good:
            failures.append(rows[-1])
    return {'passed': len(tests) - len(failures), 'total': len(tests), 'rows': rows, 'failures': failures}


def _line(spec, message):
    """The line of her program that an error names, so that she does not have to count: '\\n  line 4 is: return sum;'."""
    m = re.search(r'\bline (\d+)\b', message); rows = ((spec or {}).get('code') or '').split('\n'); n = int(m.group(1)) if m else 0
    return '\n  line %d is: %s' % (n, rows[n - 1].strip()[:160]) if m and 0 < n <= len(rows) and rows[n - 1].strip() else ''


def seen(failures, results):
    """What every line of her program gave for the inputs that failed, from a run that writes it down: [{'input','values'}, …]."""
    out = []
    for f, r in zip(failures, results if isinstance(results, list) else []):
        if isinstance(r, list) and len(r) == 3 and r[1] == 'ok' and str(r[2]).strip():
            out.append({'input': f['input'], 'values': str(r[2]).strip()[:1200]})
    return out


def program_repair_prompt(request, spec, failures=(), problem='', owner_tests=(), language='en', again=False, known=None, hint='', lang='js', values=()):
    """What failed, with her own code, so the next answer fixes it. values: what her lines really gave (seen)."""
    lines = []
    for f in list(failures)[:6]:
        lines.append('input: ' + (f['input'] or '(empty)')[:300] + '\n  expected: ' + f['expect'][:300] + '\n  your program returned: ' + f['got'][:300] + _line(spec, f['got'])
                     + ('\n  (this example comes from the person; it must not be changed)' if f.get('fixed') else ''))
    what = ('These tests failed when your program really ran:\n' + '\n'.join(lines)) if lines else ('Your answer could not be used: ' + str(problem)[:400])
    if again:
        # She gave the same program twice. Shown her own code she would copy it a third time, so she starts fresh with only the facts.
        first, form, rules = _form(lang, request)
        return (first.rstrip('\n') + ' An earlier try was wrong, and repeating it does not help. Use a different way, and choose new simple test inputs that fit the task.\n'
                + ('What went wrong before:\n' + '\n'.join(lines[:3]) + '\n' if lines else '') + form + rules
                + ('\nThe person gave these examples. They must pass exactly; do not change them:\n' + _tests_text(owner_tests) if owner_tests else '')
                + '\nWrite NAME and ABOUT in ' + _lang(language) + '.\nTask: ' + _request(request))
    if lines and values:
        what += '\n' + '\n'.join('With the input ' + (v['input'] or '(empty)')[:300].replace('\n', '\\n') + ' your lines gave these values:\n' + '\n'.join('  ' + x for x in v['values'].split('\n')) for v in values)
    code = ('Your program so far:\n' + _fence(lang) + spec['code'][:9000] + '\n```\n') if spec and spec.get('code') else ''
    return (_head(request, owner_tests, language, known, hint, lang) + '\n\nYou already wrote a program for this task, and it is not right yet.\n' + code + what
            + '\nFind the cause. If the program is wrong, fix the program. If one of your own tests expected the wrong output, correct that test; do not bend the program to a wrong test. '
            'Then write the whole corrected answer again, in the same form.')


def program_change_prompt(spec, wish, language='en'):
    lang = langs.checked(spec.get('lang')); _, form, rules = _form(lang, wish)
    return ('Here is a program that works, with its tests.\n' + _fence(lang) + spec['code'][:9000] + '\n```\nTESTS:\n' + _tests_text(spec.get('tests') or []) + '\n\n'
            'Change it as asked below. Keep what still applies, adjust or add tests for the new behaviour, and write the whole answer again.\n'
            + form + rules + '\nWrite NAME and ABOUT in ' + _lang(language) + '.\nChange: ' + _request(wish))


# ---- apps --------------------------------------------------------------------------------------------------------

_APP_RULES = ('Rules: ONE complete HTML file between ```html and ```. All CSS in a <style> tag and all JavaScript in a <script> tag inside this file. '
              'No external files, no links to load, no images from the web, no network, no storage. It runs offline on a phone: use large touch targets, '
              'a dark background, readable text, and make it fit a narrow upright screen (width 100%). Keep it under 250 lines and make sure every button really works.')


def app_prompt(request, language='en'):
    return ('Write a small app as one HTML page.\n' + _APP_RULES + blocks.sheet(blocks.wanted(request)) + '\nFirst line of your answer: TITLE: a short name in ' + _lang(language)
            + '. All visible text in ' + _lang(language) + '.\nTask: ' + _request(request))


_GUARD = ('<meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta http-equiv="Content-Security-Policy" content="' + creations._CSP + '">'
          '<script>window.__genesisErr=[];window.onerror=function(m,s,l){if(window.__genesisErr.length<8)window.__genesisErr.push(String(m)+(l?" (line "+l+")":""));return true;};'
          'window.addEventListener("unhandledrejection",function(e){if(window.__genesisErr.length<8)window.__genesisErr.push("Promise: "+String(e&&e.reason&&e.reason.message||e&&e.reason||""));});</script>')
_STRIP = re.compile(r'<meta\b[^>]*http-equiv[^>]*>|<base\b[^>]*>|<link\b[^>]*>|<script\b[^>]*\bsrc\s*=[^>]*>\s*(?:</script\s*>)?|</?(?:iframe|object|embed|frame|frameset|applet)\b[^>]*>', re.I)


def app_parse(draft, request=''):
    """The checked page {title, html[, empty]} or ValueError with a reason she can act on. The page gets a strict content policy and an error catcher.
    empty: the names of functions that do nothing (native_appcheck.fit); a page that only opens without an error is not finished yet."""
    if not isinstance(draft, str) or not draft.strip():
        raise ValueError('The answer was empty.')
    text = re.sub(r'<think>.*?</think>', '', draft[:creations.MAX_TEXT], flags=re.S)
    page = _code(text, 'html')
    if not page:
        m = re.search(r'(?is)(<!doctype html.*?</html\s*>|<html\b.*?</html\s*>)', text)
        page = m.group(1).strip() if m else ''
    if not page:
        raise ValueError('I found no page. The whole HTML file must stand between ```html and ```.')
    if len(page) > APP_MAX:
        raise ValueError('The page is too long (%d characters; at most %d). Write it shorter.' % (len(page), APP_MAX))
    page = _STRIP.sub('', page)
    if not re.search(r'(?i)<script\b', page):
        raise ValueError('The page has no <script>, so nothing in it would work.')
    if re.search(r'(?i)<script\b', page) and len(re.findall(r'(?i)<script\b', page)) != len(re.findall(r'(?i)</script\s*>', page)):
        raise ValueError('A <script> tag is not closed. The answer was probably cut off; write the page shorter.')
    if not re.search(r'(?i)<html\b', page):
        page = '<!DOCTYPE html><html><head></head><body>' + page + '</body></html>'
    if not re.search(r'(?i)<head\b[^>]*>', page):
        page = re.sub(r'(?i)(<html\b[^>]*>)', lambda m: m.group(1) + '<head></head>', page, count=1)
    page, empty = appcheck.fit(page); parts = blocks.scripts(page)
    page = re.sub(r'(?i)(<head\b[^>]*>)', lambda m: m.group(1) + _GUARD + parts, page, count=1)     # no new line: her line numbers stay right
    m = re.search(r'(?im)^\s*TITLE\s*[:：]\s*(.+)$', text.split('```')[0]) or re.search(r'(?is)<title\b[^>]*>(.*?)</title\s*>', page)
    title = creations._s(re.sub(r'<[^>]+>', '', m.group(1)) if m else '', creations._s(request, 'App', 48), 48)
    return {'title': title, 'html': page, **({'empty': empty} if empty else {})}


def app_source(html):
    """The page as she wrote it, without the guard and the building blocks, for showing and for a repair."""
    return blocks.strip(html.replace(_GUARD, '')) if isinstance(html, str) else ''


def app_repair_prompt(request, html, errors=(), problem='', language='en', doubts=()):
    """errors: what the page reported. doubts: what was noticed while everything in it was pressed (native_appcheck)."""
    short = lambda rows, most: [str(e)[:300] for e in list(rows)[:most] if str(e).strip()]      # noqa: E731
    found, odd = short(errors, 6), short(doubts, 4); lines = lambda rows: '\n'.join('- ' + e for e in rows)      # noqa: E731
    what = ('The page was opened and these script errors appeared:\n' + lines(found)) if found else 'The page opens without an error. Then every button was pressed.' if odd else ('Your answer could not be used: ' + str(problem)[:400])
    what += ('\nThis was noticed too:\n' if found else '\nThis was noticed:\n') + lines(odd) if odd else ''
    near = appcheck.hints(app_source(html), found + odd) if html else ''; what += '\n' + near if near else ''
    page = ('\nYour page so far:\n```html\n' + app_source(html)[:APP_MAX] + '\n```\n') if html else '\n'
    return ('You wrote an app and it was opened. It is not right yet.\n' + what + '\n' + page +
            'Find the cause, fix it, and write the whole corrected page again.' + blocks.advice(errors) + '\n' + _APP_RULES + blocks.sheet(blocks.wanted(request, app_source(html))) + '\nFirst line of your answer: TITLE: a short name in ' + _lang(language)
            + '.\nTask: ' + _request(request))


def app_change_prompt(html, wish, language='en'):
    return ('Here is an app that works.\n```html\n' + app_source(html)[:APP_MAX] + '\n```\n\nChange it as asked below and write the whole page again.\n' + _APP_RULES + blocks.sheet(blocks.wanted(wish, app_source(html)))
            + '\nFirst line of your answer: TITLE: a short name in ' + _lang(language) + '.\nChange: ' + _request(wish))
