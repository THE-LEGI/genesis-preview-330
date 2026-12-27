"""Update 78: a page she wrote fits a phone (native_phone). The behaviour in a real browser is in update78_box_test."""
import pathlib
import re
import sys

R = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(R / 'app/src/main/python'))
import native_appcheck as A                                                     # noqa: E402
import native_blocks as B                                                       # noqa: E402
import native_maker as M                                                        # noqa: E402
import native_phone as P                                                        # noqa: E402
import native_screen                                                            # noqa: E402
import native_workshop as W                                                     # noqa: E402

n = 0


def ok(x, why):
    global n
    n += 1
    assert x, why


ok(hasattr(native_screen, 'scrub') and not hasattr(native_screen, 'EYES') and 'import native_screen as screen' in (R / 'app/src/main/python/native_bridge.py').read_text(encoding='utf-8'), 'what she learns from the screen has its own file')
page = lambda js, body='', css='': '<!DOCTYPE html><html><head><title>T</title><style>%s</style></head><body>%s<script>\n%s\n</script></body></html>' % (css, body, js)      # noqa: E731

# the size of a canvas is a number of points
for was, now in (('<canvas id="c" width="100%" height="100%">', '<canvas id="c" width="360" height="520">'), ("<canvas width='50%'>", '<canvas width="180">'), ('<canvas width=100vw height=50vh>', '<canvas width="360" height="260">'),
                 ('<canvas width="300" height="150">', None), ('<canvas style="width:100%">', '<canvas width="360" height="480" style="width:100%">'), ('<canvas data-width="100%">', '<canvas width="360" height="480" data-width="100%">'), ('<canvas style="height:9px">', None), ('<img width="100%">', None), ('<canvas width="5%">', '<canvas width="40">')):
    ok(P.points(was) == (now or was), P.points(was))
# one without any size, and no rule or line that gives it one
ONE = '<canvas id="c" class="big">'; GIVEN = '<canvas width="360" height="480" id="c" class="big">'
for js, css, now in (('draw()', '', 1), ('draw()', 'canvas{display:block;width:100%}', 1), ('draw()', 'canvas{height:300px}', 0), ('draw()', '#c{height:50vh}', 0), ('draw()', '.big{aspect-ratio:1}', 0), ('draw()', '.bigger{height:3px} body{height:100vh}', 1), ('c.width = 300; c.height = 200', '', 0), ('c.setAttribute("width", 5)', '', 0),
                     ('if (c.width === 5) draw()', '', 1), ('chart("c", "bar", a, b)', '', 0), ('chart("other", "bar", a, b)', '', 1), ('new Chart(c, {})', '', 0), ('draw()', '/* canvas{height:3px} */', 1), ('draw()', 'p{line-height:2}canvas{line-height:1}', 1)):
    ok(P.points(page(js, ONE + '</canvas>', css)) == page(js, (GIVEN if now else ONE) + '</canvas>', css), (js, css, P.points(page(js, ONE + '</canvas>', css))))
ok('width="360"' in A.fit(page('let a = 1;', '<canvas id="c" width="100%"></canvas>'))[0], 'it is part of the repair before the page opens')

# a function that is named and never called, or called at once
OWN = 'function flip() { this.x = 1 }\nfunction turn(card) { card.x = 1 }\nfunction make() { return () => 1 }\nfunction go(e) { e.x = 1 }\n'
for was, now in (('card.addEventListener("click", () => flip);', 'card.addEventListener("click", flip);'), ('card.addEventListener("click", () => turn);', 'card.addEventListener("click", () => turn(card));'), ("a.b.addEventListener('click', (e) => go);", "a.b.addEventListener('click', go);"),
                 ('card.onclick = () => turn', 'card.onclick = () => turn(card)'), ('setInterval(() => flip, 1000);', 'setInterval(flip, 1000);'), ('requestAnimationFrame(() => flip)', 'requestAnimationFrame(flip)'), ('card.addEventListener("click", flip());', 'card.addEventListener("click", () => flip());'),
                 ('card.onclick = turn(card);', 'card.onclick = () => turn(card);'), ('setTimeout(turn(card), 500);', 'setTimeout(() => turn(card), 500);'), ('window.onload = flip();', 'window.onload = () => flip();'), ('card.onclick = make();', None), ('const f = () => flip;', None), ('list.map(() => flip);', None),
                 ('card.addEventListener("click", () => flip());', None), ('card.addEventListener("click", flip);', None), ('card.onclick = () => other;', None), ('card.onclick = other();', None), ('// card.onclick = flip();', None), ('const t = "card.onclick = flip();";', None), ('setTimeout(() => { flip }, 5);', None),
                 ('card.onclick = flip() || other;', None), ('x = flip();', None), ('game.online = flip();', None), ('game.one = () => flip;', None), ('card.onkeydown = () => flip;', 'card.onkeydown = flip;'), ('card.onclick = flip().then(go);', None)):
    got = A._handlers(page(OWN + was)); ok(got == page(OWN + (now or was)), (was, got.split(OWN)[-1][:80]))
ok(A._handlers(page(OWN, '<button onclick="flip">a</button><p onclick="flip()">b</p><i onclick=\'go;\'>c</i><b onclick="other">d</b><u onclick="turn">e</u>')) == page(OWN, '<button onclick="flip()">a</button><p onclick="flip()">b</p><i onclick=\'go(event)\'>c</i><b onclick="other">d</b><u onclick="turn(this)">e</u>'), 'also in the page')
ok(A._handlers(page('let a = 1;', '<b onclick="flip">a</b>')) == page('let a = 1;', '<b onclick="flip">a</b>') and 'addEventListener("click", flip);' in A.fit(page(OWN + 'card.addEventListener("click", () => flip);'))[0], 'nothing without a function of hers, and it is part of the repair')

# things that are made and never put into the page go into the empty part that is meant for them; in doubt the page stays as it is
BOX = '<div id="score"></div><div class="choices" id="choices"></div>'
LOOP = 'function show(list) {\n  for (let i = 0; i < list.length; i++) {\n    const choice = document.createElement("div");\n    choice.className = "choice";\n    choice.onclick = () => pick(choice);\n    %s\n  }\n}\nfunction pick(c) { c.classList.add("on"); }\n%s'
IN = 'document.getElementById("choices")'
for why, js, body, want in (('a list that is never shown', LOOP % ('kept[i] = choice;', 'kept.forEach(choice => choice.classList.remove("on"));'), BOX, IN), ('nothing at all', LOOP % ('', ''), BOX, IN), ('her own function that does something else', LOOP % ('note(1, choice);', 'function note(a, x) { x.title = a; }'), BOX, IN),
                            ('only looked at', LOOP % ('if (choice && i > 2) console.log(choice);', ''), BOX, IN), ('something is in it', LOOP % ('const inner = document.createElement("span"); choice.append(inner);', ''), BOX, IN), ('no part for it', LOOP % ('', ''), '<div id="score"></div>', 'document.body'),
                            ('she does it', LOOP % ('box.appendChild(choice);', ''), BOX, ''), ('later, all at once', LOOP % ('kept.push(choice);', 'box.append(...kept);'), BOX, ''), ('later, one by one', LOOP % ('kept.push(choice);', 'kept.forEach(k => box.append(k));'), BOX, ''), ('in a loop', LOOP % ('kept.push(choice);', 'for (const k of kept) box.append(k);'), BOX, ''),
                            ('changed first', LOOP % ('kept.push(choice);', 'box.append(...kept.map(k => k));'), BOX, ''), ('by her own function', LOOP % ('put(choice);', 'function put(x) { box.append(x); }'), BOX, ''), ('by an unknown one', LOOP % ('lib.add(choice);', ''), BOX, ''), ('in a new list', LOOP % ('kept = [choice];', ''), BOX, ''),
                            ('as text', LOOP % ('box.innerHTML += choice.outerHTML;', ''), BOX, ''), ('in an object', LOOP % ('state.choices[i] = choice;', ''), BOX, ''), ('in a list of an object', LOOP % ('state.kept.push(choice);', ''), BOX, ''), ('given back', 'function make() { const card = document.createElement("div"); return card; }', BOX, ''),
                            ('a hidden canvas', 'const c = document.createElement("canvas"); c.width = 3;', BOX, ''), ('a name used twice', 'const b = document.createElement("div"); { const b = 1 }', BOX, '')):
    was = page(js, body); got = A._place(was); ok(got == was if not want else want + '.append(choice);' in got and (want == 'document.body') != (want + '.replaceChildren(); for (let i' in got), (why, got.split('<script>')[1][:500]))
rows = 'for (let y = 0; y < 3; y++) {\n  for (let x = 0; x < 3; x++) {\n    const cell = document.createElement("button");\n    cells.push(cell);\n  }\n}'
ok('getElementById("board").append(cell);' in A._place(page(rows, '<div id="board"></div>')) and 'replaceChildren' not in A._place(page(rows, '<div id="board"></div>')), 'once at the start: nothing to empty')
ok('querySelector(".game-board").replaceChildren(); for (let y' in A._place(page('function build() {\n' + rows + '\n}\nbuild();', '<div class="game-board"></div>')), 'a new round starts empty, before the outer loop')
ok(A._place(page('words.forEach((w, i) => {\n  const li = document.createElement("li");\n  li.textContent = w;\n});', '<p id="title"></p><ul id="wordList"></ul>')).count('getElementById("wordList").append(li);') == 1, 'a list')

# a part that her script works with and that is not in the page at all
for js, body, now in (('function setAlarm() { const m = document.getElementById("minutes"); let n = parseInt(m.value); }', '<div class="c"><button onclick="go()">Go</button><button onclick="setAlarm()">Set</button></div>', '<button onclick="go()">Go</button><input id="minutes" type="number" placeholder="Minutes">\n<button onclick="setAlarm()">Set</button></div>'),
                      ('function add() { list.push(document.getElementById("taskInput").value); }\ndocument.getElementById("add").addEventListener("click", add);', '<h1>x</h1><button id="add">Add</button>', '<h1>x</h1><input id="taskInput" type="text" placeholder="Task">\n<button id="add">Add</button>'),
                      ('document.getElementById("startBtn").addEventListener("click", go);', '<main><p>x</p></main>', '<main><p>x</p><button id="startBtn">Start</button>\n</main>'), ('document.getElementById("message").textContent = "x";', '<div><p>x</p></div>', '<div><p>x</p><div id="message"></div>\n</div>'),
                      ('const c = document.getElementById("game"); const g = c.getContext("2d");', '', '<canvas id="game" width="360" height="480"></canvas>'), ('const dark = document.getElementById("darkMode"); function f() { if (dark.checked) go(); }', '<button onclick="f()">x</button>', '<label><input type="checkbox" id="darkMode"> Dark mode</label>'),
                      ('document.getElementById("birthDate").value', '<p>x</p>', '<input id="birthDate" type="date" placeholder="Birth date">'), ('const s = document.getElementById("sound"); if (s) s.play();', '<p>x</p>', ''), ('document.getElementById("sound")?.play();', '<p>x</p>', ''), ('const s = document.getElementById("sound"); s && s.play();', '<p>x</p>', ''),
                      ('const e = document.createElement("p"); e.id = "late"; document.getElementById("late").textContent = 1;', '<p>x</p>', ''), ('box.innerHTML = `<p id="late"></p>`; document.getElementById("late").textContent = 1;', '<p>x</p>', ''), ('box.innerHTML = `<p id="r${i}"></p>`; document.getElementById("late").textContent = 1;', '<p>x</p>', ''),
                      ('document.getElementById("coin").onclick = go;', '<button class="coin">A</button><button class="coin">B</button>', ''), ('document.getElementById("startBtn").onclick = go; document.getElementById("stopBtn").onclick = go;', '<button>Go</button><button>Halt</button>', ''),
                      ('let a = document.getElementById("firstField").value + document.getElementById("other").value;', '<input><input>', ''), ('document.getElementById("minutes").value', '<button onclick="go()">Go</button>', '<input id="minutes" type="number" placeholder="Minutes">'),
                      ('document.getElementById("here").value', '<input id="here">', ''), ('const t = "document.getElementById(\\"minutes\\").value"', '<p>x</p>', '')):
    was = page(js, body); got = A._give_parts(was); ok(now in got if now else got == was, (js, got.split('<body>')[1][:400]))
ok(A.fit(page('document.getElementById("startBtn").onclick = go;', '<button>Start</button>'))[0].count('<button') == 1, 'a button that is there gets its id, not a second one')
both = A.fit(page('let a = document.getElementById("person").value + document.getElementById("amount").value;', '<input placeholder="Person"><input placeholder="Amount">'))[0]; ok('<input id="person" placeholder="Person"><input id="amount" placeholder="Amount">' in both and both.count('<input') == 2, 'fields that are there are known by their words')

# a parameter that hides a ready function
for js, now in (('function press(note) { key.on(); note("C4", 0.4); }', 1), ('const press = (note) => { note("coin"); }', 1), ('const press = note => { note("C#5") }', 1), ('keys.forEach(function (sound) { sound("coin"); })', 1), ('function press(note) { if (note) { note(440, 1); } }', 1), ('function sound(note) { switch (note) { case "C4": note("coin"); break; } }', 1),
                ('function press(x) { note("C4"); }', 0), ('note("C4")', 0), ('function press(note) { note(); }', 0), ('function press(note) { note(note); }', 0), ('function press(note) { note("done", 5); }', 0), ('if (note) { note("C4") }', 0), ('for (const note of notes) { note("C4") }', 0), ('function note(note) { play(note) } note("C4")', 0), ('function a(note) { t = "note(\\"C4\\")" }', 0)):
    was = page(js); got = A._shadows(was); ok((got != was) == bool(now) and ('__gen.' in got) == bool(now), (js, got.split('<script>')[1][:200]))
ok(B.used(A.fit(page('function p(note) { note("C4") }'))[0]) == ['sound'], 'then the page gets the ready function')
ok(B.used(page('document.getElementById("winSound").play()', '<div id="winSound"></div>')) == ['sound'] and B.used(page('v.play()', '<video id="sound"></video>')) == [] == B.used(page('v.play()', '<div id="x"></div>')), 'a box that is used like a sound file')

# classes that nothing in the page ever has
for js, body, css, want in (('document.querySelectorAll(".key")', '', '.key{color:red}', ['key']), ('document.querySelectorAll(".key")', '<p class="a key">x</p>', '', []), ('document.getElementsByClassName("tile big")', '', '', ['big', 'tile']), ('x.classList.add("on");document.querySelectorAll(".on")', '', '', []),
                            ('document.querySelectorAll(".card.open");el.innerHTML = `<div class="card ${s}">`;el.className = "open"', '', '', []), ('document.querySelector(".a" + n);document.querySelectorAll(`.b${n}`)', '', '', []), ('document.querySelector("#a .none")', '<p id="a"></p>', '', ['none']),
                            ('e.target.closest(".none")', '', '', []), ('document.querySelector("a[href=\'.x\']")', '', '', []), ('document.querySelector(".key");const kinds = {key: 1}', '', '', ['key']), ('document.querySelector(".key");const kind = "white key"', '', '', []), ('let a = .5', '', '', [])):
    ok(A.lacks(page(js, body, css)) == want, (js, A.lacks(page(js, body, css))))

# buttons for a game that only knows keys
KEYDOWN = 'document.addEventListener("keydown", e => {%s});'
names = lambda js, body='': [k[1] for k in P.knobs(page(js, body))]             # noqa: E731
for js, body, want in (
        (KEYDOWN % 'if (e.key === "ArrowLeft") x--; if (e.key === "ArrowRight") x++;', '', ['ArrowLeft', 'ArrowRight']), (KEYDOWN % 'if (e.code === "ArrowUp") y--; if (e.key == " ") shoot();', '', ['ArrowUp', ' ']),
        ('onkeydown = e => { if (e.keyCode == 37) x--; if (e.keyCode == 39) x++; if (e.keyCode == 32) shoot() }', '', ['ArrowLeft', 'ArrowRight', ' ']), (KEYDOWN % 'switch (e.key) { case "w": y--; break; case "s": y++; break; case "a": x--; break; case "d": x++ }', '', ['a', 'd', 'w', 's']),
        (KEYDOWN % 'if (e.key === "ArrowLeft" || e.key === "a") x--; if (e.key === "ArrowRight" || e.key === "d") x++;', '', ['ArrowLeft', 'ArrowRight']), (KEYDOWN % 'if (e.key === "Up") y -= 40; if (e.key === "Down") y += 40;', '', ['ArrowUp', 'ArrowDown']),
        (KEYDOWN % 'if (e.key === "Enter") add();', '<input id="i">', []), (KEYDOWN % 'if (e.key === "Enter") go(); if (e.key === " ") jump();', '', [' ', 'Enter']), (KEYDOWN % 'y += 40; x -= 37; if (e.key === "q") stop();', '', []),
        ('c.addEventListener("touchstart", f);' + KEYDOWN % 'if (e.key === "ArrowLeft") x--;', '', []), ('c.addEventListener("pointermove", f);' + KEYDOWN % 'if (e.key === "ArrowLeft") x--;', '', []), (KEYDOWN % 'if (e.key === "ArrowLeft") x--;', '<div onmousedown="go()">x</div>', []),
        (KEYDOWN % 'if (e.key === "ArrowLeft") x--;', '<button onclick="left()">←</button>', []), (KEYDOWN % 'if (e.key === "ArrowLeft") x--;', '<button id="l">Move left</button>', []), (KEYDOWN % 'if (e.key === "ArrowLeft") x--;', '<button id="s">Start</button>', ['ArrowLeft']),
        ('const keys = ["ArrowLeft"];', '', []), ('const s = "a";', '', [])):
    ok(names(js, body) == want, (js, body, names(js, body)))
ok(all(len(set(k[0] for k in P.knobs(page(js)) if k[0] != 'a')) == len([k for k in P.knobs(page(js)) if k[0] != 'a']) for js in (KEYDOWN % '"ArrowLeft a A KeyA"; "a"; "ArrowLeft"',)), 'one button for one direction')

# what stands in front of a page
SNAKE = page(KEYDOWN % 'if (e.key === "ArrowLeft") x--;', '<canvas id="c" width="400" height="400"></canvas>')
FINGER = page('c.onclick = e => { const r = c.getBoundingClientRect(); hit(e.clientX - r.left, e.clientY - r.top) }', '<canvas id="c" width="800" height="600"></canvas>')
ITSELF = FINGER.replace('hit(e.clientX - r.left, e.clientY - r.top)', 'hit((e.clientX - r.left) * c.width / r.width, 1)')
for text, taps, keys in ((page('let a = 1;'), 0, 0), (SNAKE, 0, 1), (FINGER, 1, 0), (ITSELF, 0, 0), (page('b.onclick = e => show(e.clientX)', '<button id="b">x</button>'), 0, 0)):
    made = W.app_parse('TITLE: T\n```html\n' + text + '\n```')['html']
    ok(made.count('data-block="base"') == 1 and made.count('data-block="taps"') == taps and made.count('data-block="keys"') == keys, (text[60:200], taps, keys))
    ok(W.app_source(made) == text and made.count('\n') == text.count('\n'), 'she sees her own page, and the lines keep their numbers')
    ok(W.app_parse('```html\n' + W.app_source(P.mend(made, ['body{color:#fff}'])) + '\n```')['html'] == made, 'a page that is written again gets every part once')
    ok(made.index('data-block="base"') < made.index('<title>') and made.index('data-block="base"') > made.index(W._GUARD), 'the base style stands before her own')
ok(all('</script' not in x.lower() and '\n//' not in x for x in (P.TAPS, P.KEYS)) and '</style' not in P.BASE[:-8] and 'http' not in P.BASE + P.TAPS + P.KEYS + P.EYES, 'nothing in the parts ends them early or names an address')
ok(re.sub(r'\*,\*::before,\*::after\{box-sizing:border-box\}|:where\((?:[^()]|\([^()]*\))*\)\{[^{}]*\}', '', P.BASE) == '<style data-block="base"></style>', 'every base rule gives way to hers: ' + P.BASE)

# the rules that helped: only exactly these forms count
S = A.SOFT + P.TOLD
GOOD = ['html{background:#111}', 'body{color:#fff}', '#go{color:#111}', 'div.card-2{color:#fff}', 'body{flex-wrap:wrap}', 'canvas{max-width:100%;min-width:0}', 'div.board{grid-template-columns:repeat(8,minmax(0,1fr))}', 'body{height:auto;min-height:100vh}',
        'html,body{overflow:auto;height:auto;min-height:100%;touch-action:manipulation}', '#party{pointer-events:none}', 'div.card{flex:0 0 22%;height:auto;aspect-ratio:1}', 'div.card{height:auto;aspect-ratio:1}', 'div.card{min-width:48px;min-height:48px}', '#c{background:#fafafa}']
ok(P.told([S + ''.join(GOOD[:5]), 'Uncaught Error', A.SOFT + 'Nothing happens', S + ''.join(GOOD[5:])], A.SOFT) == GOOD, 'all of them come back, in this order')
for bad in ('body{background:url(https://x.example/a.png)}', '*{color:#fff}', 'body{color:#fff;display:none}', '</style><script>alert(1)</script>', 'body{color:red}', '@import "x";', '#a b{color:#fff}', 'div.board{grid-template-columns:repeat(800,minmax(0,1fr))}', 'body{color:#fff}</style>'):
    got = P.told([S + bad], A.SOFT); ok(got == (['body{color:#fff}'] if bad.startswith('body{color:#fff}') else []), (bad, got))
ok(P.told([''.join(GOOD)], A.SOFT) == [] and P.told(None, A.SOFT) == [] and P.told([A.SOFT + GOOD[0]], A.SOFT) == [], 'only lines of the watcher')
ok(len(P.told([S + ''.join('#a%d{color:#fff}' % i for i in range(40))], A.SOFT)) == 16, 'never too many')
written = re.findall(r"rule\((?:[^()]|\((?:[^()]|\([^()]*\))*\))*?'((?:[a-z-]+:[^'{}]+)+)'", P.EYES)
ok(len(written) >= 6 and all(P._RULE.fullmatch('body{' + (t + "8,minmax(0,1fr))" if t.endswith('repeat(') else t) + '}') for t in written), written)
for html, place in ((page('1', css='a{}'), '</head>'), ('<body><style>a{}</style><p>x</p></body>', '</body>'), ('<!DOCTYPE html><html><head></head><body><style>a{}</style></body></html>', '</body>'), ('<p>x</p>', '')):
    now = P.mend(html, GOOD); at = now.index('<style data-block="mend">')
    ok(P.strip(now) == html and now[at:].split('</style>', 1)[1].startswith(place) and at > html.rfind('</style>') - 1, 'they stand behind her own rules: ' + now[:400])
ok(P.mend('<p>', []) == '<p>', 'nothing to put right')

# what the watcher says
ok([len(v) for v in A._SAY.values()] == [10, 10] and all(a.count('{}') == b.count('{}') for a, b in zip(*A._SAY.values())), 'the same sentences in both languages')
errors, doubts = A.split([S + GOOD[0], 'TypeError: x', A.SOFT + 'Nothing on the page can be pressed or typed in.'], [], 'en')
ok(errors == ['TypeError: x'] and doubts == ['Nothing on the page can be pressed or typed in.'], 'a rule is no fault: ' + str((errors, doubts)))
for wish, use in (('a quiz about capitals', 1), ('Ein Spiel mit Bällen', 1), ('eine Einkaufsliste', 1), ('a stopwatch', 1), ('show the solar system', 0), ('Zeig mir eine Uhr', 0), ('', 0), (None, 0)):
    ok(P.acts(wish) == bool(use), wish)
test = A.tried(W.app_parse('```html\n' + SNAKE + '\n```')['html'], W._GUARD, 'de', 'ein Spiel')
ok(not re.search(r'__[A-Z]+__', test) and test.count('\n') == SNAKE.count('\n') and 'ACTS=true' in test and 'ACTS=false' in A.tried(SNAKE.replace('<html>', '<html>' + W._GUARD), W._GUARD), 'every place is filled')
ok('document.body.append' in A.hints(SNAKE, [A._SAY['en'][7]]) and 'document.body.append' in A.hints(SNAKE, [A._SAY['de'][7]]) and 'append' not in A.hints(SNAKE, ['x']) and 'class="key"' in A.hints(SNAKE, [A._SAY['de'][9].replace('{}', '„key“, „on“')]) and 'class="key"' in A.hints(SNAKE, [A._SAY['en'][9].replace('{}', '“key”')]), 'she gets a hint')

# through the workshop: the finished page keeps the rules, she herself never sees them, and the report names it
ANSWER = 'TITLE: Colours\n```html\n' + page('let a = 1; b.onclick = () => { b.textContent = ++a };', '<button id="b">Count</button>', 'body{background:#222}') + '\n```'
for german in (False, True):
    v = M.begin('app', 'a counter', [], 'de' if german else 'en'); step = M.step(v); assert step['op'] == 'ask', step
    M.take(v, {'text': ANSWER}); step = M.step(v); assert step['op'] == 'open' and 'ACTS=true' in step['html'], step
    M.take(v, {'errors': [S + 'html{background:#111}body{color:#fff}']}); end = M.outcome(v)
    ok(M.step(v) is None and end['end'] == 'works' and '<style data-block="mend">html{background:#111}body{color:#fff}</style>' in end['html'] and 'doubts' not in end, end)
    ok(W.app_source(end['html']) == ANSWER.split('```html\n')[1][:-4], 'without them for her'); text = str(M.report(v, german)); ok(('Handy' if german else 'phone') in text, text)
print('PASS update78 phone %d checks' % n)
