"""Update 78: ready functions for her apps (native_blocks). What a page calls is put into it, she is told only what a request can use,
and the page she sees again is the one she wrote. The functions themselves run in a real browser in update78_box_test.py."""
import hashlib
import pathlib
import sys

R = pathlib.Path(__file__).resolve().parents[1]; sys.dont_write_bytecode = True; sys.path.insert(0, str(R / 'app/src/main/python'))
import native_blocks as B, native_workshop as W, native_maker as M                  # noqa: E402,E401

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
    ok(made['html'].count('\n') == text.count('\n') and made['html'].count('data-block=') == len(B.used(text)), 'the lines keep their numbers')
    again = W.app_parse('```html\n' + W.app_source(made['html']) + '\n```'); ok(again['html'] == made['html'], 'a page that is written again gets the blocks once')
ok(len(W.app_parse('```html\n' + page('physics("p")') + '\n```')['html']) < 200000 and 'len(data.get(\'html\'))<=200000' in (R / 'app/src/main/python/native_bridge.py').read_text(encoding='utf-8'), 'the biggest block fits through the bridge')

# a ready function written once more, and functions that hold only a remark
def fit(js, body=''):
    was = page(js, body); now, empty = B.fit(was)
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
again = B.fit(W.app_source(made['html'])); ok(again == (W.app_source(made['html']), ['save']), 'a second look changes nothing')
job = M.begin('app', 'A notebook', [], 'en', seed=1); M.take(job, {'text': 'TITLE: Notes\n```html\n' + page('function save() { /* TODO */ }', '<button onclick="save()">Save</button>') + '\n```'}); step = M.step(job)
ok(step['op'] == 'open', 'she opens it'); M.take(job, {'errors': []}); step = M.step(job)
ok(step['op'] == 'ask' and 'The function save() does nothing yet' in step['prompt'], 'a button that does nothing is a fault, also when the page opens'); ok('does nothing yet' in M.report(job), 'and the owner can read it')
M.take(job, {'text': 'TITLE: Notes\n```html\n' + page('let n = 0;function save() { n++; document.title = n }', '<button onclick="save()">Save</button>') + '\n```'}); M.step(job); M.take(job, {'errors': []}); ok(M.step(job) is None and M.outcome(job)['end'] == 'works', 'then it is finished')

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
