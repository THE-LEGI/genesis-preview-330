"""Update 78: her JavaScript is read before it runs (native_jscheck). Loops that never end stop with their line, and for a test that fails
she sees which value every line gave. Every program of the starter shelf gives the same results with and without the marks."""
import hashlib
import json
import pathlib
import sys

R = pathlib.Path(__file__).resolve().parents[1]; sys.dont_write_bytecode = True; sys.path.insert(0, str(R / 'app/src/main/python'))
import native_acorn as parser, native_jscheck as J, native_maker as M, native_starter as starter, native_workshop as W      # noqa: E402,E401
from fakebox import box, boxes                                                    # noqa: E402

n = 0


def ok(good, what):
    global n
    n += 1
    assert good, what


# the parser is the published one, letter for letter
for text, mark in ((parser.ACORN, '840268a5cb67a29a8a1e69db9fd1ed42bcb21f0ba9946c23e557c108247960dc'), (parser.WALK, '1aa9615d8ea06e2126a21a4c21eb7b8b97a69e5eda256f06d2c48834a57cbf0e')):
    ok(hashlib.sha256(text.encode()).hexdigest() == mark and mark in parser.__doc__ and '</script' not in text.lower(), 'the parser is unchanged')

WORDS = 'function run(input) {\n  const text = input.trim();\n  if (text === "") return "0";\n  let n = 0;\n  for (const w of text.split(/\\s+/)) n++;\n  return String(n);\n}'
CASES = (
    ('a right program', WORDS, [('hello big world', 'ok', '3', 'line 2: text = "hello big world"\nline 4: n = 0\nline 5: n = 1\nline 5: n = 2\nline 5: n = 3\nline 6: returns "3"'), ('', 'ok', '0', 'line 2: text = ""\nline 3: returns "0"')]),
    ('a missing bracket', 'function run(input) {\n  let x = input.split(",";\n  return x;\n}', [('a', 'error', 'The code did not load: SyntaxError: missing ) after argument list (line 2)', None)]),
    ('a crash', 'function run(input) {\n  let a = 1;\n  return null.length + a;\n}', [('a', 'error', "Error: Cannot read properties of null (reading 'length') (line 3)", "line 2: a = 1\nError: Cannot read properties of null (reading 'length') (line 3)")]),
    ('a loop without end', 'function run(input) {\n  let i = 0;\n  while (i < 10) { i = i; }\n  return String(i);\n}', [('a', 'error', 'Error: This loop never ends (line 3)', None), ('b', 'error', 'Error: This loop never ends (line 3)', None)]),
    ('without braces', 'function run(input) {\n  let i = 0;\n  do i -= 1; while (i < 5);\n  return String(i);\n}', [('a', 'error', 'Error: This loop never ends (line 3)', None)]),
    ('a loop that hides the message', 'function run(input) {\n  let i = 0;\n  while (i < 10) { try { for (;;) { i = 0; } } catch (e) { i = 0; } }\n  return String(i);\n}', [('a', 'error', 'Error: This loop never ends (line 3)', None)]),
    ('a name that does not exist', 'function run(input) {\n  total = 0;\n  for (let i = 0; i < input.length; i++) total += Number(input[i]);\n  return String(sum);\n}', [('123', 'error', 'Error: sum is not defined (line 4)', 'line 2: total = 0\nline 3: total = 1\nline 3: total = 3\nline 3: total = 6\nError: sum is not defined (line 4)')]),
    ('newer words', 'class A { #x = 2; static z = 3; get x() { return this.#x; } }\nfunction* g() { yield 1; yield 2; }\nconst run = input => {\n  outer: for (const a of g()) { for (let k = 0; k < 3; k++) { if (k === 1) continue outer; } }\n'
     '  do input += "x"; while (input.length < 5)\n  const o = { n: 1, ...{ m: 2 } }; o.n++;\n  return [input, new A().x, A.z, o?.m ?? 9, o.n, `${[1, 2].map(x => x * 2)}`].join(" ")\n}', [('q', 'ok', 'qxxxx 2 3 2 2 2,4', 'line 5: input = "qx"\nline 5: input = "qxx"\nline 5: input = "qxxx"\nline 6: o = {"n":1,"m":2}\nline 1: returns 2\nline 7: returns "qxxxx 2 3 2 2 2,4"')]),
    ('a text that looks like the end of the script', 'function run(input) {\n  var a = "</script><!-- <script>"; // <!-- note\n  return a\n    + input;\n}', [('é\u2028', 'ok', '</script><!-- <script>é\u2028', None)]),
    ('strict', '"use strict";\nfunction run(input) {\n  "use strict";\n  x = 1;\n  return x;\n}', [('a', 'error', 'Error: x is not defined (line 4)', None)]),
    ('no function run', 'const go = 3;', [('a', 'error', 'The code did not load: function run is missing', None)]),
    ('her own message', 'function run(input) {\n  throw new Error("my own (line 9)");\n}', [('a', 'error', 'Error: my own (line 9)', None)]),
    ('a choice', 'function run(input) {\n  let r;\n  switch (input) { case "a": r = 1; break; default: r = 2 }\n  if (r === 1) return r; else return { r };\n}', [('a', 'ok', '1', 'line 3: r = 1\nline 4: returns 1'), ('b', 'ok', '[object Object]', 'line 3: r = 2\nline 4: returns {"r":2}')]),
)
jobs = [(W.run_step({'code': code}, [r[0] for r in rows], '', values)['html'], [r[0] for r in rows]) for _, code, rows in CASES for values in (False, True)]
out = boxes(jobs)
for k, (name, code, rows) in enumerate(CASES):
    for r, plain, seen in zip(rows, out[2 * k], out[2 * k + 1]):
        ok(plain == [r[0], r[1], r[2]], (name, plain, r[2]))
        ok(r[3] is None or seen[1] == 'ok' and seen[2].strip() == r[3], (name, 'values', seen, r[3]))
endless = {'a loop without end', 'without braces', 'a loop that hides the message'}
quiet = [(c[0], W.program_html({'code': c[1]}), c[2]) for c in CASES if c[0] not in endless]
for (name, _, rows), got in zip(quiet, boxes([(p, [r[0] for r in rows]) for _, p, rows in quiet])):
    ok(got == [[r[0], r[1], r[2]] for r in rows], ('a finished tool runs as it is', name, got))

# the marks change no result: every program of the starter shelf with all its tests, as it is, marked, and with values
shelf = starter.programs(); inputs = [[t['input'] for t in p['tests']] for p in shelf]
a, b, c = (boxes([(page(p), i) for p, i in zip(shelf, inputs)]) for page in (W.program_html, lambda p: W.program_html(p, True), lambda p: W.program_html(p, True, True)))
for p, x, y, z in zip(shelf, a, b, c):
    ok(x == y, ('the marks change nothing', p['name'], x, y))
    ok(all(r[1] == 'ok' and 'returns' in r[2] for r in z) and len(z) == len(x), ('values', p['name'], z[:1]))
    ok(all(len(r[2].split('\n')) <= J.LINES + 1 for r in z), 'not too many lines')

# before a repair she looks once more, and the question for the repair holds the values and the line of the error
BAD = 'function run(input) {\n  const parts = input.split(" ");\n  const sum = parts[0] + parts[1];\n  return String(sum);\n}'
v = M.begin('program', 'Add the two numbers', [{'input': '3 5', 'expect': '8'}, {'input': '10 2', 'expect': '12'}], 'en', seed=3)
draft = 'NAME: Add\nABOUT: adds\n```js\n%s\n```\nTESTS:\n3 5 => 8\n1 1 => 2\n4 4 => 8\nEND'
step = M.step(v); ok(step['op'] == 'ask', 'first she writes'); M.take(v, {'text': draft % BAD})
step = M.step(v); ok(step['op'] == 'run' and '__load' in step['html'] and step['html'].rstrip().endswith(',false)</script></body></html>'), 'then the marked program runs'); M.take(v, {'outputs': box(step['html'], step['inputs'])})
step = M.step(v); ok(step['op'] == 'run' and step['inputs'] == ['3 5', '10 2'] and ',true)</script>' in step['html'] and 'every line' in step['line'][0], ('then she looks at two failed inputs', v['stage'], step.get('inputs')))
M.take(v, {'outputs': box(step['html'], step['inputs'])}); step = M.step(v)
ok(step['op'] == 'ask' and 'With the input 3 5 your lines gave these values:\n  line 2: parts = ["3","5"]\n  line 3: sum = "35"\n  line 4: returns "35"' in step['prompt'], ('the repair question holds the values', step['prompt'][-900:]))
M.take(v, {'text': draft % BAD.replace('parts[0] + parts[1]', 'Number(parts[0]) + total')}); step = M.step(v); M.take(v, {'outputs': box(step['html'], step['inputs'])})
ok(v['mode'] == 'fresh' and v['stage'] == 'write', 'one repair, then a fresh try'); v2 = json.loads(json.dumps(v)); ok(v2 == v, 'the job can be kept between two steps')
v = M.begin('program', 'Add the two numbers', [{'input': '3 5', 'expect': '8'}], 'en', {'repairs': 2, 'values': False}, seed=3); M.take(v, {'text': draft % BAD.replace('parts[0] + parts[1]', 'Number(parts[0]) + total')}); step = M.step(v)
M.take(v, {'outputs': box(step['html'], step['inputs'])}); step = M.step(v)
ok(step['op'] == 'ask' and '  line 3 is: const sum = Number(parts[0]) + total;' in step['prompt'] and 'gave these values' not in step['prompt'], ('without the values the line of the error is still told', step['prompt'][-700:]))
v = M.begin('program', 'Add the two numbers', [{'input': '3 5', 'expect': '8'}], 'en', seed=3); M.take(v, {'text': draft % BAD.replace('split(" ")', 'split(" "')}); step = M.step(v); M.take(v, {'outputs': box(step['html'], step['inputs'])})
step = M.step(v); ok(step['op'] == 'ask' and '  line 2 is: const parts = input.split(" ";' in step['prompt'], ('a program that does not load has no values', step['prompt'][-500:]))
print('PASS update78 javascript check %d checks' % n)
