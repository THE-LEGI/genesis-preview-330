"""Update 78: ready functions for her apps (native_blocks). What a page calls is put into it, she is told only what a request can use,
and the page she sees again is the one she wrote. The functions themselves run in a real browser in update78_box_test.py."""
import hashlib
import json
import pathlib
import sys

R = pathlib.Path(__file__).resolve().parents[1]; sys.dont_write_bytecode = True; sys.path.insert(0, str(R / 'app/src/main/python'))
import native_appcheck as A, native_blocks as B, native_workshop as W, native_maker as M                  # noqa: E402,E401

n = 0


def ok(good, what):
    global n
    n += 1
    assert good, what


for name, text in (('matter.min.js', B.MATTER), ('confetti.browser.js', B.CONFETTI_MODULE), ('ZzFXMicro.min.js', B.ZZFX)):
    ok(name + ' ' * (21 - len(name)) + hashlib.sha256(text.encode()).hexdigest() in B.__doc__, name + ' is the published file')
terms = (R / 'app/src/main/assets/licences/modules.txt').read_text(encoding='utf-8')
ok(all(x in terms for x in ('acorn 8.19.2', 'acorn-walk 8.3.5', 'matter-js 0.20.0', 'ZzFX 1.4.0', 'canvas-confetti 1.9.4', 'Copyright (c) Liam Brummitt', 'Copyright (c) 2019 Frank Force', 'Kiril Vatev', 'THE SOFTWARE IS PROVIDED "AS IS"')), 'every module has its licence')
ok('"modules.txt"' in (R / 'app/src/main/java/org/genesis/preview/Licences.java').read_text(encoding='utf-8'), 'and the app shows it')

# what a page calls
page = lambda js, body='': '<!DOCTYPE html><html><head><title>T</title></head><body>%s<script>\n%s\n</script></body></html>' % (body, js)      # noqa: E731
for js, body, want in (
        ('sound("coin");', '', ['sound']), ('if(a)note(60)', '', ['sound']), ('zzfx(...[,,925])', '', ['sound']), ('confetti({spread:90})', '', ['confetti']), ('win()', '<button onclick="confetti()">x</button>', ['confetti']),
        ('chart("c","bar",a,b)', '', ['chart']), ('new Chart(ctx,{type:"bar"})', '', ['chart']), ('const world = physics("c")', '', ['physics']), ('const e = Matter.Engine.create()', '', ['physics']),
        ('sound("a");chart("c");confetti();physics("p")', '', ['sound', 'confetti', 'chart', 'physics']),
        ('function sound(n){}sound("coin")', '', []), ('const a=1, chart = (x)=>x;chart(3)', '', []), ('let note;note("a")', '', []), ('class Chart{};new Chart(1)', '', []), ('app.sound("a");my.chart(2);resound(1);$note(2)', '', []),
        ('// sound("a")\nlet x=1;/* confetti() */', '', []), ('let x = "Hello"', '<p>sound(1) is not called here</p>', [])):
    ok(B.used(page(js, body)) == want, (js, B.used(page(js, body))))
for js in ('sound("coin");confetti()', 'let x = 1;'):
    text = page(js); made = W.app_parse('TITLE: Try\n```html\n' + text + '\n```')
    ok(W.app_source(made['html']) == text and made['title'] == 'Try', 'she sees her own page again: ' + js)
    ok(made['html'].count('\n') == text.count('\n') and made['html'].count('<script data-block=') == len(B.used(text)), 'the lines keep their numbers')
    again = W.app_parse('```html\n' + W.app_source(made['html']) + '\n```'); ok(again['html'] == made['html'], 'a page that is written again gets the blocks once')
ok(len(W.app_parse('```html\n' + page('physics("p")') + '\n```')['html']) < 200000 and 'len(data.get(\'html\'))<=200000' in (R / 'app/src/main/python/native_bridge.py').read_text(encoding='utf-8'), 'the biggest block fits through the bridge')

# a ready function written once more, and functions that hold only a remark
def fit(js, body=''):
    was = page(js, body); now, empty = A.fit(was)
    assert now.count('\n') == was.count('\n'), 'the lines keep their numbers: ' + js
    return ' '.join(now.split('<script>', 1)[1].rsplit('</script>', 1)[0].split()), empty, B.used(now)


for js, body, code, empty, blocks in (
        # the copy goes, the ready one is used
        ('function sound(sound) {\n  if (sound === "coin") { playSound("coin"); }\n}\nfunction playSound(sound) {\n  // This is a placeholder {\n  console.log(`Playing ${sound} sound`);\n}', '<button onclick="sound(\'coin\')">C</button>',
         'function playSound(sound) {__gen.sound(sound) }', [], ['sound']),
        ('const chart = (id, type, data) => {\n  const c = document.getElementById(id);\n};\nchart("a", "bar", list);', '', 'chart("a", "bar", list);', [], ['chart']),
        ('function confetti() { console.log("Confetti!"); }\nfunction end() { confetti(); }', '', 'function end() { confetti(); }', [], ['confetti']),
        ('const physics = (id) => { return {ball(){}}; };\nconst world = physics("p");', '', 'const world = physics("p");', [], ['physics']),
        ('let note = async function (n) { }\nnote("C4", .3)', '', 'note("C4", .3)', [], ['sound']),
        # her own one stays where another thing is meant, or where it really works
        ('function chart() { draw(1); }\nchart();', '', 'function chart() { draw(1); } chart();', [], []),
        ('function chart(data) { draw(data); }\nchart(list);', '', 'function chart(data) { draw(data); } chart(list);', [], []),
        ('function sound(n) { const o = ctx.createOscillator(); o.start(); }\nsound("coin")', '', 'function sound(n) { const o = ctx.createOscillator(); o.start(); } sound("coin")', [], []),
        ('function sound(n) { beep(n * 2); }\nsound(4)', '', 'function sound(n) { beep(n * 2); } sound(4)', [], []),
        ('function confetti() { for (let i = 0; i < 9; i++) document.body.append(document.createElement("i")); }\nconfetti()', '', 'function confetti() { for (let i = 0; i < 9; i++) document.body.append(document.createElement("i")); } confetti()', [], []),
        ('function physics() { y += v; }\nsetInterval(() => physics(), 20)', '', 'function physics() { y += v; } setInterval(() => physics(), 20)', [], []),
        ('const chart = (a, b, c) => { x(); }, more = 1;\nchart("a", "bar", [])', '', 'const chart = (a, b, c) => { x(); }, more = 1; chart("a", "bar", [])', [], []),
        # an empty function whose name says what it shall do
        ('function playWinSound() {\n  // play the sound here\n}\nplayWinSound()', '', 'function playWinSound() {__gen.sound("win") } playWinSound()', [], ['sound']),
        ('const playTone = (freq, duration) => { /* tone */ };\nplayTone(440, 200)', '', 'const playTone = (freq, duration) => {__gen.note(freq, duration)}; playTone(440, 200)', [], ['sound']),
        ('function playNote(note) {}\nplayNote("C4")', '', 'function playNote(note) {__gen.note(note)} playNote("C4")', [], ['sound']),
        ('function beep() { return; }\nbeep()', '', 'function beep() {__gen.sound("beep")} beep()', [], ['sound']),
        ('class Game {\n  playSound(name) {\n    // TODO\n  }\n  go() { this.playSound("hit"); }\n}', '', 'class Game { playSound(name) {__gen.sound(name) } go() { this.playSound("hit"); } }', [], ['sound']),
        ('const showConfetti = () => { console.log("yay") }\nshowConfetti()', '', 'const showConfetti = () => {__gen.confetti()} showConfetti()', [], ['confetti']),
        ('const ring = name => {\n  // sound of the bell\n}\nfunction playIt(x) { console.log("sound", x) }\nplayIt("coin"); ring()', '', 'const ring = name => { // sound of the bell } function playIt(x) {__gen.sound(x)} playIt("coin"); ring()', [], ['sound']),
        # an empty function that nobody can fill: a fault, but only where it matters
        ('function saveScore() {\n  // TODO: implement\n}\nsaveScore()', '', 'function saveScore() { // TODO: implement } saveScore()', ['saveScore'], []),
        ('function start() { console.log("start") }', '<button onclick="start()">Go</button>', 'function start() { console.log("start") }', ['start'], []),
        ('function start() {}', '<button onclick="start()">Go</button>', 'function start() {}', ['start'], []),
        ('function check() { /* your logic here */ }\nb.addEventListener("click", check);', '', 'function check() { /* your logic here */ } b.addEventListener("click", check);', ['check'], []),
        ('function unused() { /* TODO */ }', '', 'function unused() { /* TODO */ }', [], []),
        ('function log(x) { console.log(x) }\nlog(1); const noop = () => {}; noop()', '', 'function log(x) { console.log(x) } log(1); const noop = () => {}; noop()', [], []),
        ('function none() { /* nothing to do in this case */ }\nnone()', '', 'function none() { /* nothing to do in this case */ } none()', [], []),
        ('function save() { count++; /* TODO: more */ }\nsave()', '', 'function save() { count++; /* TODO: more */ } save()', [], []),
        # texts, patterns and remarks do not count as code
        ('const t = "function sound(x) {}"; const p = /["{]+/g; // function playSound() {}\nfunction a() { return `}${t}` }', '', 'const t = "function sound(x) {}"; const p = /["{]+/g; // function playSound() {} function a() { return `}${t}` }', [], []),
        ('new Audio("win.mp3").play()', '', 'new Audio("win.mp3").play()', [], ['sound']), ('document.getElementById("s").play()', '<audio id="s" src="a.mp3"></audio>', 'document.getElementById("s").play()', [], ['sound'])):
    got = fit(js, body); ok(got == (code, empty, blocks), (js, got))
made = W.app_parse('TITLE: T\n```html\n' + page('function save() { /* TODO */ }\nfunction playWin() { /* sound */ }\nsave();playWin()') + '\n```')
ok(made['empty'] == ['save'] and 'data-block="sound"' in made['html'] and 'empty' not in W.app_parse('```html\n' + page('let x = 1') + '\n```'), 'the page tells what is still empty')
again = A.fit(W.app_source(made['html'])); ok(again == (W.app_source(made['html']), ['save']), 'a second look changes nothing')

# scripts in the head find nothing of the page yet
early = '<!DOCTYPE html><html><head><script>\nlet b = document.getElementById("b");\n</script><style>p{}</style></head><body><button id="b">B</button></body></html>'
now, _e = A.fit(early); ok(now.index('<button') < now.index('<script>') and now.index('</script>') < now.index('</body>') and now.count('<script>') == 1, 'they move behind the body')
both = early.replace('</body>', '<script>b.click()</script></body>'); now2 = A.fit(both)[0]; ok(now2.index('<button') < now2.index('getElementById') < now2.index('b.click'), 'all of them, in their order')
first = page('b()').replace('<body>', '<body><p>1</p><script>let a = 1</script><!-- <i> -->\n<div>2</div>'); now2 = A.fit(first)[0]; ok(now2.index('<div>2') < now2.index('let a = 1') < now2.index('b()'), 'also one that stands before an element of the body')
for stays in (page('let a = 1', '<p>1</p>'), page('let a = 1').replace('<body>', '<body><script>let b = 2</script>\n<!-- <p> -->'), both.replace('let b =', 'document.write("x");let b ='), early.replace('</head><body>', '').replace('</body>', '').replace('</html>', '')):
    ok(A.fit(stays)[0] == stays, ('it stays', stays[:200]))
made = W.app_parse('```html\n' + early + '\n```')['html']; ok(W.app_source(made) == now and A.fit(W.app_source(made))[0] == now, 'and she sees the page as it is now')

# a constant that changes
for js, want in (('const n = 0;\nn++;', 'let n = 0;\nn++;'), ('const list = [1];\nlist = list.concat(2);', 'let list = [1];\nlist = list.concat(2);'), ('for (const i = 0; i < 3; i++) go(i);', 'for (let i = 0; i < 3; i++) go(i);'), ('const {a, b: c} = f();\nc -= 1;', 'let {a, b: c} = f();\nc -= 1;'),
                 ('const n = 0;\nif (n === 1 || n >= 2 || n == 3) go(n => n);', None), ('const o = {};\no.n = 1; o["n"] = 2; let n = 3; n = 4;', None), ('const list = [];\nlist.push(1); // list = 2\nconst t = "list = 3";', None), ('for (const x of list) go(x);', None), ('const n = 1;\n--n;', 'let n = 1;\n--n;')):
    ok(A.loosen(js) == (want or js), (js, A.loosen(js)))
ok('let n = 0;' in A.fit(page('const n = 0;\nconst m = 1;\nn += m;'))[0] and 'const m = 1;' in A.fit(page('const n = 0;\nconst m = 1;\nn += m;'))[0], 'also in a page')
ok(W.program_parse('NAME: Sum\nABOUT: x\n```js\nfunction run(input) {\n  const s = 0;\n  for (const x of input.split(",")) s += +x;\n  return String(s);\n}\n```\nTESTS:\n1,2 => 3\n4 => 4\n5,5 => 10\nEND')['code'].count('const') == 1, 'and in a program')
ok(A._odd(page('let x = 1')) == ['NaN', 'undefined', '[object Object]'] and A._odd(page('if (typeof x === "undefined") show("NaN is not a number")', '<p>undefined</p>')) == ['[object Object]'], 'words that only a fault shows')

# an id that her script asks for and no element has
ASK = 'const x = document.getElementById("%s");\nx.onclick = go;'
for name, body, want in (('coin', '<button data-sound="coin">Coin</button><button data-sound="win">Win</button>', '<button id="coin" data-sound="coin">'), ('win', '<button>Coin</button><button>Win!</button>', '<button id="win">Win!'),
                         ('startBtn', '<button class="b">Start</button><button class="b">Stop</button>', '<button id="startBtn" class="b">Start'), ('start-btn', '<button id="startBtn">Go</button>', 'getElementById("startBtn")'), ('addButton', '<input><button>One glass more</button>', '<button id="addButton">One'),
                         ('nameInput', '<input placeholder="Name"><button>Add</button>', '<input id="nameInput" placeholder'), ('score', '<p>Hello</p><span class="score big">0</span>', '<span id="score" class="score big">'), ('list', '<ul class="list"></ul><p>1</p>', '<ul id="list" class="list">'),
                         ('game', '<canvas width="30"></canvas>', '<canvas id="game" width="30">')):
    now = A.fit(page(ASK % name, body))[0]; ok(want in now and now.count(' id=') == 1, (name, now))
two = A.fit(page('const c = document.getElementById("one").getContext("2d");document.querySelector("#start").onclick = 1', '<canvas></canvas><button>Start</button>'))[0]; ok('<canvas id="one" width="360" height="480">' in two and '<button id="start">' in two, 'the only canvas, and more than one id')
for name, body, js in (('coin', '<button class="coin">A</button><button class="coin">B</button>', ASK), ('score', '<p>Hello</p>', ASK), ('go', '<button id="go">Go</button>', ASK), ('b1', '<button>Go</button>', ASK + '\nlist.innerHTML = `<i id="b${n}">`;'), ('b1', '<button>b1</button>', ASK + '\nel.id = "b" + n;'),
                       ('late', '<button>late</button>', ASK + '\nel.id = "late";'), ('startBtn', '<button>One</button><button>Two</button>', ASK), ('x', '<!-- <button>x</button> --><style>x{}</style>', ASK)):
    was = page(js % name, body); ok(A._give_ids(was) == was, ('nobody can know which one is meant', name, A._give_ids(was)))
    missing = name in ('score', 'x')                          # no button at all in the page: then the script gets one, otherwise it stops there (see update78_phone_test)
    ok(A.fit(was)[0] == was if not missing else A.fit(was)[0].count('<button id="%s">%s</button>' % (name, name.capitalize())) == 1, ('and nothing is added where something could be meant', name, A.fit(was)[0]))
ok(all('__FIND__' not in B.source(x) and 'function find(c,who,high)' in B.source(x) for x in ('chart', 'physics')), 'both make their canvas when there is none')

# fields that nothing sets
QUIZ = 'const list = [{q: "Capital of France?", options: ["Paris", "Rome"], right: 0}];\nfunction check(i) {\n  if (i === list[0].%s) show("yes");\n}'
for js, want in ((QUIZ % 'answer', [['answer', 4]]), (QUIZ % 'right', []), ('let s = {}; s.points = 1; show(s.points)', []), ('let s = {}; s.points++; show(s.points)', []), ('let s = {}; ++s.points; show(s.points)', []), ('let s = {}; show(s?.points)', [['points', 2]]),
                 ('const left = 3, box = {left, top}; show(box.top)', []), ('class A { count = 0; get size() { return 1 } static of() {} go() { return this.count + this.size + A.of() + this.none } }', [['none', 2]]), ('function A() { this.go = 1 } show(new A().go)', []),
                 ('const rows = "name,price\\ncoffee,2".split("\\n"); show(rows[0].price)', []), ('const o = JSON.parse(\'{"day": 1}\'); show(o.day)', []), ('show(el.dataset.id); show(el.style.mark)', []), ('// a.none\nconst t = "b.none"; const p = /c.none/', []),
                 ('const m = /(?<year>\\d+)/.exec("1"); show(m.groups.year, m.index)', []), ('const f = {go() { return 1 }}; f.go()', []), ('const f = (a) => ({a}); show(f(1).a)', [])):
    got = [x for x in A.fields(page(js)) if x[0] not in ('split', 'exec', 'parse', 'dataset', 'style')]; ok(got == want, (js, got))
ok(A.fields(page('const w = physics("p"); const b = w.ball(1, 2); show(b.x)')) == [], 'what a ready function gives is known')
ok(len(A.fields(page(';'.join('a.f%d' % i for i in range(400))))) == 120, 'never too many')

# the page for the test
made = W.app_parse('TITLE: T\n```html\n' + page(QUIZ % 'answer') + '\n```')['html']; test = A.tried(made, W._GUARD, 'de')
ok(test.count('\n') == made.count('\n') and test.count('__genesisLook=') == 1 and test.index(W._GUARD) < test.index('__genesisLook=') < test.index('const list'), 'it watches from before her first line, and the lines keep their numbers')
ok('[["answer", 4]]' in test.replace('], [', '],[') and 'liest das Feld' in test and 'reads the field' not in test and '__SAY__' not in test and '__ASKED__' not in test and '//' not in test[test.index("(function(w,d){ 'use strict'"):test.index('const list')], 'with its question and its words')
ok(W.app_source(test.replace(test[test.index(W._GUARD) + len(W._GUARD):test.index('<title>')], '')) == W.app_source(made) and A.tried('<p>no guard</p>', W._GUARD) == '<p>no guard</p>', 'nothing else changes')
ok(A.split(['x is not defined (line 3)', '\u2060Nothing happens', ' ', 'After pressing “Go”: Uncaught Error: physics needs a canvas element or its id (line 12)'], ['save'])
   == (['x is not defined (line 3)', 'After pressing “Go”: Uncaught Error: physics needs a canvas element or its id'], ['Nothing happens', 'The function save() does nothing yet: it holds only a remark or an output that nobody sees. Write what it has to do.']), 'errors and doubts')
text = '<canvas id="board"></canvas>\n<script>\nconst w = physics("game");\nlet a = document.getElementById("list").value;\nlet c = document.querySelector("#board");\n</script>'
ok(A.hints(text, ["Uncaught TypeError: Cannot read properties of null (reading 'value') (line 4)"]) == 'Line 4 is: let a = document.getElementById("list").value;\nNo element of the page has the id "game", "list". The ids in the page are: board.', A.hints(text, ['null (line 4)']))
ok(A.hints(text, ['Uncaught Error: physics needs a canvas element or its id']).startswith('Line 3 is: const w = physics("game");\nNo element of the page has the id "game"') and A.hints(text, ['x (line 99)', 'nothing']) == '', 'the line that calls it, and nothing when there is nothing')
empty = 'The canvas “week” stays empty: nothing that can be seen is ever drawn in it.'; draws = 'chart("week", "bar", ["Mon", "Tue"], [3, 5]) draws a whole chart in it'
ok(draws in A.hints('<canvas id="week"></canvas><h2>Chart</h2>', [empty]) and draws in A.hints('<canvas id="week"></canvas>\ndrawDiagram()', ['Die Zeichenfläche „week“ bleibt leer: Es wird nie etwas Sichtbares hineingezeichnet.']) and A.hints('<canvas id="week"></canvas>', [empty]) == '', 'how an empty chart is filled')
ok(draws in W.app_repair_prompt('a water tracker with a chart', page('let a = 1', '<h2>Chart</h2><canvas id="week"></canvas>'), doubts=[empty]), 'it stands in the prompt')

# her maker: an error is wrong, a doubt is worth two more rounds, and the best page stays
SAVE = '<button onclick="save()">Save</button>'; DEAD = '\u2060Nothing happens after a press on “Save”, also not the second time.'
wrote = lambda js, body=SAVE: {'text': 'TITLE: Notes\n```html\n' + page(js, body) + '\n```'}      # noqa: E731


def app(*rounds, wish='', base=None):
    """Plays the rounds: (script, what the box says). Returns the job and the prompts."""
    job = M.begin('app', 'A notebook', [], 'en', base=base, wish=wish, seed=1); asked = []
    for js, said in rounds:
        step = M.step(job); assert step['op'] == 'ask', step; asked.append(step['prompt']); M.take(job, wrote(js))
        step = M.step(job)
        if said is not None:
            assert step['op'] == 'open' and '__genesisLook' in step['html'], step['op']; M.take(job, {'errors': said})
    return job, asked


job, asked = app(('function save() { /* TODO */ }', []))
step = M.step(job); ok(step['op'] == 'ask' and 'The page opens without an error.' in step['prompt'] and 'The function save() does nothing yet' in step['prompt'] and 'script errors' not in step['prompt'], 'a function that does nothing is a doubt, also when the page opens')
ok('opened without a fault, but I noticed something\n   ? The function save() does nothing yet' in M.report(job) and 'ohne Fehler geöffnet, aber mir ist etwas aufgefallen' in M.report(job, True), 'and the owner can read it')
GOOD = 'let n = 0;function save() { n++; document.title = n }'
job, asked = app(('function save() { /* TODO */ }', []), (GOOD, [])); o = M.outcome(job); ok(M.step(job) is None and o['end'] == 'works' and 'doubts' not in o and 'n++' in o['html'] and '__genesisLook' not in o['html'] and o['rounds'] == 2, 'then it is finished, and the watcher stays out of it')
job, asked = app(('let a = 1;function save() { a }', [DEAD]), ('let b = 2;function save() { b }', ['b is not defined (line 2)']), ('let c = 3;function save() { c }', [DEAD])); o = M.outcome(job)
ok(M.step(job) is None and o['end'] == 'works' and 'let a = 1' in o['html'] and o['doubts'] == [DEAD[1:]] and o['rounds'] == 3, ('the first page stays when the others are not better', o['end'], o.get('doubts')))
ok('Nothing happens after a press on “Save”' in asked[1] and 'let a = 1' in asked[1] and 'let a = 1' not in asked[2] and 'let b = 2' not in asked[2], 'first a repair, then a new try that sees neither of them')
job, asked = app(('let a = 1;function save() { a }', [DEAD, DEAD + ' x']), ('let b = 2;function save() { b }', [DEAD]), (GOOD, [])); ok(M.outcome(job).get('doubts') is None and 'n++' in M.outcome(job)['html'], 'the best one wins')
job, asked = app(('let a = 1;function save() { a }', [DEAD, DEAD + ' x']), ('let b = 2;function save() { b }', [DEAD]), ('let c = 3;function save() { c }', ['c (line 1)'])); ok(M.outcome(job)['doubts'] == [DEAD[1:]] and 'let b = 2' in M.outcome(job)['html'], 'or the one with the fewest doubts')
job, asked = app(('let a = 1;function save() { a }', ['a is wrong (line 1)', DEAD]), (GOOD, [])); ok('script errors appeared:\n- a is wrong (line 1)\nThis was noticed too:\n- Nothing happens' in asked[1] and 'Line 1 is: <!DOCTYPE html>' in asked[1] and M.outcome(job)['end'] == 'works', ('errors come first', asked[1][:500]))
job, asked = app(('let a = 1;function save() { a }', [DEAD]), ('let a = 1;function save() { a }', None)); step = M.step(job); ok(step['op'] == 'ask' and 'let a = 1' not in step['prompt'], 'the same page again: she starts anew')
base = W.app_parse(wrote(GOOD)['text']); job, asked = app(('let a = 1;function save() { a }', [DEAD]), ('let b = 1;function save() { b }', [DEAD]), wish='Make it blue', base=base); ok(M.step(job) is None and M.outcome(job)['end'] == 'works', 'a change is repaired once and never written anew')
again = json.loads(json.dumps(job)); ok(M.outcome(again) == M.outcome(job), 'a job can be stored at any time')

# what a request can use
for text, want in (('A quiz about planets', ['sound', 'confetti']), ('Ein Quiz über Planeten', ['sound', 'confetti']), ('An app that shows my monthly expenses as a chart', ['chart']), ('Zeig mir meine Ausgaben als Diagramm', ['chart']),
                   ('Balls that bounce when I tap', ['physics']), ('Bälle, die herunterfallen und abprallen', ['physics']), ('A piano with one octave', ['sound']), ('Ein Klavier mit einer Oktave', ['sound']), ('A timer for eggs with an alarm', ['sound']),
                   ('A calculator', []), ('Ein Taschenrechner', []), ('A shopping list', []), ('Eine Einkaufsliste', []), ('A unit converter for football fields', []), ('Notes with a search', []), ('Ein Rezeptbuch', []), ('A birthday card', ['confetti']), ('Eine Geburtstagskarte', ['confetti'])):
    ok(B.wanted(text) == want, (text, B.wanted(text)))
ask = W.app_prompt('A quiz about planets'); ok('Ready functions in this page' in ask and '- sound("coin")' in ask and '- confetti()' in ask and 'physics' not in ask and ask.endswith('Task: A quiz about planets'), 'the first prompt tells what is there')
ok('Ready functions' not in W.app_prompt('A calculator'), 'and nothing when nothing fits')
made = W.app_parse('```html\n' + page('chart("c","bar",[],[])') + '\n```')['html']
fix = W.app_repair_prompt('A calculator', made, ['Uncaught ReferenceError: p5 is not defined (line 3)', '$ is not defined'])
ok('- chart(' in fix and 'data-block' not in fix and '$, p5 are outside libraries and cannot be loaded here' in fix, ('a repair', fix[:900]))
ok('- chart(' in W.app_change_prompt(made, 'Make it blue') and '- sound(' in W.app_change_prompt(made, 'Add a sound') and 'data-block' not in W.app_change_prompt(made, 'Make it blue'), 'a change knows the blocks of the page')
v = M.begin('app', 'A quiz about planets', [], 'en', seed=1); step = M.step(v); ok('Ready functions' in step['prompt'], 'her maker uses it')
print('PASS update78 building blocks %d checks' % n)
