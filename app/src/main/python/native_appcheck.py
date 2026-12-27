"""GENESIS looks at an app she wrote the way a person tries it out. Offline.

That a page opens without an error does not make it an app. A small model likes to write a ready function once more, badly, or leaves a remark such
as "play the sound here"; it asks for a field that no question of the quiz has, so no answer can ever be right; it shows a button that nobody
listens to. None of this brings an error. So her page is read before it opens, and watched while its buttons are pressed:

  fit(page)      a ready function (native_blocks) takes the place of a copy of it, an empty function gets the sound or the confetti its name asks for,
                 scripts that stand before their elements move behind them, and an element gets the id its script asks for. What is still empty is named.
  tried(html)    the page for the test: it notices which buttons changed nothing at all, which fields nobody ever sets, a chart that stays empty and a "NaN".

What it finds is a doubt, no proof: a button may only set a colour for later. So a doubt gives her one more round, and the better version stays.
"""
import json
import re

import native_blocks as blocks
import native_phone as phone

SOFT = '\u2060'                                                # in front of a doubt; an error of the page has none

# ---- reading her code ---------------------------------------------------------------------------------------------------

_AHEAD = '(,=:[!&|?{};+-*%<>~^'                                # after one of these a slash begins a pattern


def mask(code):
    """The code with blanks in place of texts, remarks and patterns; everything else keeps its place."""
    out = list(code); i = 0; n = len(code); last = ''

    def blank(a, b):
        for k in range(a, min(b, n)):
            if out[k] != '\n':
                out[k] = ' '
    while i < n:
        c = code[i]; two = code[i:i + 2]
        if two == '//' or two == '/*':
            end = code.find('\n' if two == '//' else '*/', i + 2); end = n if end < 0 else end + (0 if two == '//' else 2)
            blank(i, end); i = end; continue
        pattern = c == '/' and (not last or last in _AHEAD or re.search(r'(?:^|[^\w$.])(?:return|typeof|case)\s*$', code[max(0, i - 12):i]))
        if c in '"\'`' or pattern:
            end = i + 1; group = False
            while end < n and (code[end] != c or group):
                if code[end] == '\\':
                    end += 1
                elif code[end] == '\n' and c != '`':
                    break
                elif pattern and code[end] in '[]':
                    group = code[end] == '['
                end += 1
            blank(i + 1, end); last = c if not pattern else ')'; i = end + 1; continue
        if not c.isspace():
            last = c
        i += 1
    return ''.join(out)


def _close(m, i):
    """Where the bracket that opens at i ends (behind it), or -1."""
    deep = 0
    for k in range(i, len(m)):
        if m[k] in '([{':
            deep += 1
        elif m[k] in ')]}':
            deep -= 1
            if not deep:
                return k + 1
    return -1


def _split(m, code, a, b):
    """The parts between commas in code[a:b]."""
    out = []; deep = 0; start = a
    for k in range(a, b):
        if m[k] in '([{':
            deep += 1
        elif m[k] in ')]}':
            deep -= 1
        elif m[k] == ',' and not deep:
            out.append(code[start:k].strip()); start = k + 1
    out.append(code[start:b].strip())
    return [] if out == [''] else out


_NAME = r'[A-Za-z_$][\w$]*'
_DEFS = (re.compile(r'(?<![\w$.])(?:async\s+)?function\s+(%s)\s*(\()' % _NAME), re.compile(r'(?<![\w$.])(?:const|let|var)\s+(%s)\s*=\s*(?:async\s+)?function\b[^(){}]*(\()' % _NAME),
         re.compile(r'(?<![\w$.])(?:const|let|var)\s+(%s)\s*=\s*(?:async\s*)?(\()(?=[^(){}]*\)\s*=>\s*\{)' % _NAME), re.compile(r'(?<![\w$.])(?:const|let|var)\s+(%s)\s*=\s*(?:async\s+)?((?<=[\s=])%s)\s*=>\s*(?=\{)' % (_NAME, _NAME)),
         re.compile(r'(?m)^[ \t]*(?:async\s+)?(?!(?:if|for|while|switch|catch|function|return|with)\b)(%s)\s*(\()(?=[^(){}]*\)\s*\{)' % _NAME))


def _functions(m, code):
    """[(name, start, body begins, end, [parameters], method?)] of the named functions in one script."""
    out = {}
    for k, form in enumerate(_DEFS):
        for f in form.finditer(m):
            if k == 3:
                names = [f.group(2)]; at = f.end()
            else:
                shut = _close(m, f.start(2)); names = _split(m, code, f.start(2) + 1, shut - 1) if shut > 0 else []
                at = re.compile(r'\s*(?:=>\s*)?').match(m, shut).end() if shut > 0 else -1
            end = _close(m, at) if 0 <= at < len(m) and m[at] == '{' else -1
            if end > 0 and at not in out:
                out[at] = (f.group(1), f.start() if k < 4 else f.start(1), at, end, [re.sub(r'\s*=.*', '', p, flags=re.S) for p in names], k == 4)
    return [out[k] for k in sorted(out)]


_OWN_SOUND = re.compile(r'AudioContext|createOscillator|zzfx')
_OWN_PICTURE = re.compile(r'createElement|innerHTML|fillRect|fillStyle|\banimate\b|requestAnimationFrame|classList|\bstyle\b')
_TEXT = re.compile(r'''^(["'`])(?:(?!\1).)*\1$''', re.S)


def _fits(name, calls, body, code):
    """Is the ready function meant where the page calls its own one of the same name? calls: the parts of every call."""
    if not calls:
        return False
    if name in ('sound', 'note'):
        return all(calls) and any(_TEXT.match(c[0]) for c in calls) and not _OWN_SOUND.search(body)
    if name == 'confetti':
        return all(not c or c[0].startswith('{') for c in calls) and not _OWN_PICTURE.search(body)
    if name == 'chart':
        return all(len(c) >= 3 and re.match(r'''^["'`](?:bar|line|pie|doughnut|column)''', c[1], re.I) for c in calls)
    return all(len(c) in (1, 2) for c in calls) and re.search(r'=\s*physics\s*\(', code) is not None


_SOUNDS = ('click', 'tick', 'coin', 'jump', 'hit', 'shoot', 'explosion', 'power', 'win', 'lose', 'beep', 'wrong', 'drum', 'pop', 'tap', 'button', 'flip', 'score', 'point', 'collect', 'pickup', 'eat', 'correct', 'success', 'victory', 'levelup',
           'gameover', 'fail', 'lost', 'error', 'crash', 'boom', 'laser', 'bounce', 'punch', 'powerup', 'alarm', 'ding', 'bell', 'kick')


def _words(name):
    return [w.lower() for w in re.findall(r'[A-Z]?[a-z]+|[A-Z]+(?![a-z])', name)]


def _filling(name, params, body):
    """What an empty function was meant to do, when its name says it: the call of a ready function, or ''."""
    words = _words(name); plain = [p for p in params if re.fullmatch(_NAME, p)]; first = plain[0] if plain else ''
    pairs = words + [a + b for a, b in zip(words, words[1:])]; known = next((w for w in _SOUNDS if w in pairs), '')
    if {'confetti', 'firework', 'fireworks'} & set(words):
        return '__gen.confetti()'
    pitch = first if re.search(r'(?i)^(?:f|n|key|pitch|hz)$|freq|note|tone', first) else ''
    if pitch and ({'play', 'note', 'tone', 'key', 'sound', 'beep'} & set(words)):
        long = next((p for p in plain[1:] if re.search(r'(?i)dur|len|time|sec|ms\b', p)), '')
        return '__gen.note(%s)' % (pitch + (', ' + long if long else ''))
    if {'sound', 'sounds', 'audio', 'beep', 'tone', 'jingle', 'buzz', 'buzzer', 'ding', 'chime', 'alarm', 'sfx', 'music', 'melody'} & set(words) or 'play' in words and (known or re.search(r'(?i)sound|audio|tone\b|klang|\bton\b', body)):
        return '__gen.sound(%s)' % (json.dumps(known) if known else first or '"click"')
    return ''


_LATER = re.compile(r'(?i)\btodo\b|(?<!nothing )\bto do\b|fixme|placeholder|implement|\byour\b|simulat|\bwould\b|real app|for now|\blater\b|\bstub|dummy|\blogic\b|\bhere\b|platzhalter|\bspäter\b|\bhier\b')


_OURS = re.compile(r'__genesisErr=\[\]|__genesisLook=')        # the guard of every page, and the watcher below


def _scripts(page):
    """[(place, code, mask)] of the scripts she wrote."""
    return [(s.start(1), s.group(1), mask(s.group(1))) for s in re.finditer(r'(?is)<script\b(?![^>]*\bdata-block)[^>]*>(.*?)</script\s*>', page) if not _OURS.search(s.group(1))]


def _to_the_end(page):
    """A script that runs before the page is built finds none of its elements. Then all her scripts move behind them, in the same order."""
    mine = [s for s in re.finditer(r'(?is)<script\b(?![^>]*\bdata-block)[^>]*>(.*?)</script\s*>', page) if not _OURS.search(s.group(1))]
    ends = [m.start() for m in re.finditer(r'(?i)</body\s*>', page)] or [m.start() for m in re.finditer(r'(?i)</html\s*>', page)]
    if not mine or not ends or _OURS.search(page) or 'document.write' in page or ends[-1] < mine[-1].end():
        return page
    after = re.sub(r'(?is)<!--.*?-->|<(script|style|title|head)\b.*?</\1\s*>', ' ', page[mine[0].end():ends[-1]])
    if not re.search(r'(?i)<(?!(?:script|style|link|meta|title|head|body|html|noscript|br|hr)\b)[a-z]', re.sub(r'(?is)^.*</head\s*>', ' ', after)):
        return page
    out = page[:ends[-1]] + ''.join(s.group(0) + '\n' for s in mine) + page[ends[-1]:]
    for s in reversed(mine):
        out = out[:s.start()] + out[s.end():]
    return out


_ASKED = re.compile(r"""(?:getElementById\(\s*|querySelector\(\s*(?=["'`]#))["'`]#?([\w-]+)["'`]\s*\)(\s*\??\.\s*getContext\b)?""")
_KIND = (('button', r'btn|button|knopf|taste', r'button'), ('input', r'input|field|feld|eingabe', r'input|textarea|select'), ('canvas', r'canvas|chart|game|board|stage|diagramm|spielfeld', r'canvas'))
_flat = lambda x: re.sub(r'[\W_]', '', x.lower())      # noqa: E731


def _give_ids(page):
    """Her script asks for an id that no element has. Where only one element can be meant, it gets the id: the button "Coin" for "coin", the only canvas for "game".
    Where the id is only written in another way ("start-btn" and "startBtn"), the script gets the way of the page."""
    blank = lambda m: re.sub(r'[^\n]', ' ', m.group(0)); bare = re.sub(r'(?is)<!--.*?-->|<(script|style)\b.*?</\1\s*>', blank, page)      # noqa: E731
    seen = _scripts(page); code = '\n'.join(c for _a, c, _m in seen); ids = re.findall(r'(?i)\sid\s*=\s*["\']?([\w-]+)', bare)
    made = set(re.findall(r"""\bid\s*[=:]\s*\\?["'`]([\w-]+)""", code)) | set(re.findall(r"""setAttribute\(\s*["'`]id["'`]\s*,\s*["'`]([\w-]+)""", code))
    if re.search(r"""\bid\s*=\s*\\?["'`]?[\w-]*(?:\$\{|\\?["'`]["'`]?\s*\+)|\.id\s*=\s*(?!=)[^"'`\s]|["'`]id["'`]\s*,\s*(?:[^"'`\s]|["'`][\w-]*(?:\$\{|["'`]\s*\+))""", code):
        return page                                            # ids that are put together while it runs: nobody can tell from outside which there are
    asked = {}
    for a, c, _m in seen:
        for f in _ASKED.finditer(c):
            asked.setdefault(f.group(1), []).append((a + f.start(1), a + f.end(1), bool(f.group(2))))
    gone = [x for x in asked if x not in ids and x not in made]; edits = []; taken = set()
    if not gone:
        return page
    tags = []
    for t in re.finditer(r'(?i)<([a-z][a-z0-9]*)\b((?:[^<>"\']|"[^"]*"|\'[^\']*\')*)>', bare):
        if t.group(1).lower() not in ('html', 'head', 'body', 'meta', 'title', 'link', 'br', 'hr', 'form') and not re.search(r'(?i)\sid\s*=', t.group(2)):
            facts = re.findall(r'(?i)\s(?:data-[\w-]+|name|value|aria-label|placeholder)\s*=\s*["\']?([^"\'>]+)', t.group(2)); kinds = ' '.join(re.findall(r'(?i)\sclass\s*=\s*["\']([^"\']*)', t.group(2))).split()
            text = re.sub(r'&[#\w]+;', '', re.match(r'[^<]*', bare[t.end():]).group(0)); tags.append((t.end(1), t.group(1).lower(), {_flat(x) for x in facts}, {_flat(x) for x in kinds}, _flat(text)))
    for x in gone:
        same = [y for y in dict.fromkeys(ids) if _flat(y) == _flat(x) and y not in asked]
        if len(same) == 1:
            edits += [(s, e, same[0]) for s, e, _c in asked[x]]; continue
        kind = next((k for k in _KIND if re.search(k[1], x, re.I)), None) or (_KIND[2] if any(c for _s, _e, c in asked[x]) else None)
        core = _flat(re.sub(r'(?i)' + kind[1] + '|el(?:ement)?$|display$', '', x)) if kind else _flat(re.sub(r'(?i)el(?:ement)?$|display$|text$', '', x)); names = {_flat(x), core} - {''}
        free = [t for t in tags if t[0] not in taken and (not kind or re.fullmatch(kind[2], t[1]))]
        for fits in (lambda t: t[2] & names, lambda t: t[4] in names, lambda t: t[3] & names, lambda t: kind is not None and sum(1 for y in gone if re.search(kind[1], y, re.I) or any(c for _s, _e, c in asked[y])) == 1):
            found = [t for t in free if fits(t)]
            if len(found) == 1:
                taken.add(found[0][0]); edits.append((found[0][0], found[0][0], ' id="%s"' % x))
            if found:
                break
    for s, e, text in sorted(edits, reverse=True):
        page = page[:s] + text + page[e:]
    return page


_COUNTED = re.compile(r'(?i)minut|second|hour|number|amount|price|count|\bage|weight|height|width|length|size|money|cost|quantity|euro|dollar|budget|goal|limit|percent|people|person|celsius|fahrenheit|miles|steps|calorie|sekunde|stunde|zahl|betrag|preis|alter|gewicht|geld|kosten')


def _called(x):
    """startBtn -> Start, taskInput -> Task: what the owner reads on a part that is added."""
    text = re.sub(r'(?i)[-_]?(?:input|field|feld|button|btn|element|el|box|display)$', '', x) or x
    text = re.sub(r'(?<=[a-z0-9])(?=[A-Z])|[-_]+', ' ', text).strip().lower()
    return text[:1].upper() + text[1:]


def _give_parts(page):
    """Her script works with a part that is not in the page at all: a field that it reads, a button that it listens to, a line that it writes. The part is added; without it the script stops there."""
    blank = lambda m: re.sub(r'[^\n]', ' ', m.group(0)); bare = re.sub(r'(?is)<!--.*?-->|<(script|style|title)\b.*?</\1\s*>', blank, page)      # noqa: E731
    seen = _scripts(page); code = '\n'.join(c for _a, c, _m in seen); there = set(re.findall(r'(?i)\sid\s*=\s*["\']?([\w-]+)', bare)) | set(re.findall(r"""\bid\s*[=:]\s*\\?["'`]([\w-]+)""", code)) | set(re.findall(r"""setAttribute\(\s*["'`]id["'`]\s*,\s*["'`]([\w-]+)""", code))
    if re.search(r"""\bid\s*=\s*\\?["'`]?[\w-]*(?:\$\{|\\?["'`]["'`]?\s*\+)|\.id\s*=\s*(?!=)[^"'`\s]|["'`]id["'`]\s*,\s*(?:[^"'`\s]|["'`][\w-]*(?:\$\{|["'`]\s*\+))""", code):
        return page
    adds, done, loose, free = [], set(), set(), set()
    for t in re.finditer(r'(?i)<([a-z][a-z0-9]*)\b((?:[^<>"\']|"[^"]*"|\'[^\']*\')*)>([^<]*)', bare):                 # what stands there without an id: when it could be meant, nobody can know which
        if not re.search(r'(?i)\sid\s*=', t.group(2)):
            loose |= {_flat(w) for w in [t.group(3)] + re.findall(r'(?i)\s(?:data-[\w-]+|name|value|aria-label|placeholder)\s*=\s*["\']?([^"\'>]+)', t.group(2)) + ' '.join(re.findall(r'(?i)\sclass\s*=\s*["\']([^"\']*)', t.group(2))).split()}
            free.add({'textarea': 'input', 'select': 'input'}.get(t.group(1).lower(), t.group(1).lower()) if not re.search(r'(?i)\son\w+\s*=', t.group(2)) else '')
    for _a, c, m in seen:
        every = _functions(m, c)
        for f in _ASKED.finditer(c):
            x = f.group(1); held = re.search(r'(%s)\s*=\s*document\s*\.\s*$' % _NAME, m[:f.start()]); v = re.escape(held.group(1)) if held else ''
            if x in there or x in done or not re.search(r'document\s*\.\s*$', m[:f.start()]) or (v and re.search(r'(?:if|while)\s*\([^()]*(?<![\w$.])%s\s*(?:[)&|]|[!=]==?\s*null)|!\s*%s(?![\w$])|(?<![\w$.])%s\s*(?:&&|\?)' % (v, v, v), m)) or re.match(r'\s*(?:\?|&&|\|\|)', m[f.end():]):
                continue                                                                                   # it is there, or she knows that it may be missing
            after = [m[f.end():f.end() + 60]] if not held else [m[u.end():u.end() + 60] for u in re.finditer(r'(?<![\w$.])%s(?![\w$])' % v, m)]; texts = [c[f.end():f.end() + 60]] if not held else [c[u.end():u.end() + 60] for u in re.finditer(r'(?<![\w$.])%s(?![\w$])' % v, m)]
            does = {u.group(1) for t in after for u in [re.match(r'\s*\.\s*([\w$]+)', t)] if u}; heard = ' '.join(u.group(1) for t in texts for u in [re.match(r"""\s*\.\s*addEventListener\(\s*["'`](\w+)""", t)] if u)
            if not does and not f.group(2):
                continue
            name = _called(x); number = _COUNTED.search(name) or re.search(r'(?:parseInt|parseFloat|Number)\s*\(\s*(?:%s\s*\.\s*value|document\s*\.\s*getElementById\(\s*["\'`]%s["\'`])' % (v or '(?!)', re.escape(x)), c)
            if 'getContext' in does or f.group(2):
                part = '<canvas id="%s" width="360" height="480"></canvas>' % x
            elif 'checked' in does:
                part = '<label><input type="checkbox" id="%s"> %s</label>' % (x, name)
            elif 'value' in does or re.search(r'\b(?:input|change|key\w+)\b', heard):
                part = '<input id="%s" type="%s" placeholder="%s">' % (x, 'number' if number else 'date' if re.search(r'(?i)\b(?:date|datum)\b', name) else 'text', name)
            elif 'onclick' in does or 'click' in heard:
                part = '<button id="%s">%s</button>' % (x, name)
            else:
                part = '<div id="%s"></div>' % x
            if {_flat(x), _flat(name)} & loose or re.match(r'<(?:label><)?(\w+)', part).group(1) in free - {'div'}:
                continue
            around = next((g[0] for g in every if g[2] <= f.start() < g[3]), ''); at = -1
            if around and part.startswith(('<input', '<label')):                                           # a field stands before the button that needs it
                tag = re.search(r'(?i)<[a-z][^<>]*\son\w+\s*=\s*["\'][^"\'<>]*(?<![\w$])%s\s*\(' % re.escape(around), bare); by = re.search(r"""getElementById\(\s*["'`]([\w-]+)["'`]\s*\)\s*\.\s*(?:addEventListener\(\s*["'`]\w+["'`]\s*,\s*|on\w+\s*=\s*)%s(?![\w$])""" % re.escape(around), c)
                tag = tag or by and re.search(r'(?i)<[a-z][^<>]*\sid\s*=\s*["\']?%s(?![\w-])' % re.escape(by.group(1)), bare); at = tag.start() if tag else -1
            if at < 0:
                end = re.search(r'(?i)</body', bare); end = end.start() if end else len(bare); first = re.search(r'(?i)<script\b(?![^>]*\bdata-block)', page[:end]); inside = first and re.search(r'(?i)<body\b', page[:first.start()])
                end = first.start() if inside and not bare[first.start():end].strip() else end; shut = re.search(r'(?i)</(?:div|main|section)\s*>\s*$', bare[:end]); at = shut.start() if shut else end
            done.add(x); adds.append((at, len(adds), part))
    for at, _n, part in sorted(adds, reverse=True):
        page = page[:at] + part + '\n' + page[at:]
    return page


_CHANGED = r'(?<![\w$.])%s\s*(?:=(?![=>])|(?:[-+*/%%&|^]|\*\*|<<|>>|\?\?|\|\||&&)=|\+\+|--)|(?:\+\+|--)\s*%s(?![\w$])'


def loosen(code, m=None):
    """A constant that the code changes later stops every program there, so it becomes a variable. Nothing else is different for it."""
    m = mask(code) if m is None else m; at = []
    for f in re.finditer(r'(?<![\w$.])const\s+(%s|[\[{][^=;]*[\]}])' % _NAME, m):
        for name in re.findall(r'(?<![\w$.])%s(?![\w$]|\s*:)' % _NAME, f.group(1)):
            if any(not f.start() <= x.start() < f.end() + 1 for x in re.finditer(_CHANGED % (re.escape(name), re.escape(name)), m)):
                at.append(f.start()); break
    for i in reversed(at):
        code = code[:i] + 'let' + code[i + 5:]
    return code


_ARROW = r'(?:\(\s*(?:%s)?\s*\)|%s)\s*=>\s*' % (_NAME, _NAME)
_EVENT = r'on(?:click|dblclick|change|input|submit|load|resize|scroll|wheel|focus|blur|ended|error|(?:key|pointer|mouse|touch|drag|animation|transition)[a-z]+|drop|contextmenu|toggle|close|play|pause|timeupdate|visibilitychange|message)'
_PLACES = (r'(?:(?P<who>%s)\s*\.\s*)?addEventListener\s*\(\s*(["\'`])\s*\2\s*,\s*' % _NAME, r'(?:(?P<who>%s)\s*)?\.\s*%s\s*=\s*' % (_NAME, _EVENT), r'(?<![\w$.])(?P<who>)(?:set(?:Timeout|Interval)|requestAnimationFrame)\s*\(\s*')
_NAMED = tuple(re.compile(p + r'(?P<arrow>%s)(?P<name>%s)(?=\s*(?:[,;)}]|\n|$))' % (_ARROW, _NAME)) for p in _PLACES)
_CALLED = tuple(re.compile(p + r'(?P<name>%s)\s*(?P<open>\()' % _NAME) for p in _PLACES)


def _handlers(page):
    """click, () => flip does nothing: flip is only named. click, flip() runs once while the page opens, and never again. onclick="flip" does nothing either. Each gets the form that was meant."""
    seen = _scripts(page); mine = {f[0]: (f[4], m[f[2] + 1:f[3] - 1]) for _a, c, m in seen for f in _functions(m, c)}; edits = []
    if not mine:
        return page
    event = re.compile(r'(?i)e|ev|evt|event|_\w*'); wants = lambda name: '' if not mine[name][0] else 'event' if event.fullmatch(mine[name][0][0]) else 'this'      # noqa: E731
    for a, _c, m in seen:
        for k, form in enumerate(_NAMED):
            for f in form.finditer(m):
                if f.group('name') in mine:
                    first = (mine[f.group('name')][0] or [''])[0]; who = f.group('who') or ''
                    thing = k < 2 and who and re.fullmatch(_NAME, first) and not event.fullmatch(first)              # flip(card) wants the card, not the event
                    edits.append((a + f.start('arrow'), a + f.end('name'), '() => %s(%s)' % (f.group('name'), who) if thing else f.group('name')))
        for form in _CALLED:
            for f in form.finditer(m):
                shut = _close(m, f.start('open'))
                if f.group('name') in mine and shut > 0 and re.match(r'\s*(?:[,;)}]|\n|$)', m[shut:]) and not re.search(r'(?<![\w$.])return\b[ \t]*[^;\s}]', mine[f.group('name')][1]):
                    edits.append((a + f.start('name'), a + f.start('name'), '() => '))
    for s, e, text in sorted(set(edits), reverse=True):
        page = page[:s] + text + page[e:]
    return re.sub(r'(?i)(<[a-z][^<>]*\son(?:click|change|input|submit|pointer\w+|mouse\w+|touch\w+)\s*=\s*(["\']))\s*(%s)\s*;?\s*\2' % _NAME, lambda x: '%s%s(%s)%s' % (x.group(1), x.group(3), wants(x.group(3)), x.group(2)) if x.group(3) in mine else x.group(0), page)


_MEANT = r'\(\s*(?:(["\'`])(?:[A-Ga-g][#b]?\d|%s)\1|\d{2,4})\s*[,)]' % '|'.join('click tick coin jump hit shoot explosion power win lose beep wrong drum laser boom success error'.split())


def _shadows(page):
    """function press(note) { note("C4") }: her own parameter hides the ready function of the same name. With a tone or the name of a sound in it, the ready one is meant."""
    edits = []
    for a, c, m in _scripts(page):
        for f in re.finditer(r'(?<![\w$.])(sound|note)\s*(?=\()', m):
            if re.search(r'function\s*$', m[:f.start()]) or not re.match(_MEANT, c[f.end():f.end() + 60]):
                continue
            k = _left(m, f.start())
            while k >= 0:
                head = m[:k].rstrip(); takes = m[k] == '{' and (re.search(r'\(([^()]*)\)\s*(?:=>)?$', head) or re.search(r'(?<![\w$.])(%s)\s*=>$' % _NAME, head))
                if takes and f.group(1) in re.findall(_NAME, takes.group(1)) and not re.search(r'\b(?:if|for|while|switch|catch|with)\s*$', head[:takes.start()]):
                    edits.append(a + f.start()); break
                k = _left(m, k)
    for at in sorted(edits, reverse=True):
        page = page[:at] + '__gen.' + page[at:]
    return page


_CALM_CALLS = re.compile(r'(?:^|\.)(?:log|warn|error|getComputedStyle|String|Boolean|Number|if|while|switch|clearTimeout)$')
_BOXES = re.compile(r'(?i)grid|board|game|list|container|wrap|box|area|field|piano|keyboard|option|choice|answer|button|item|card|tile|cell|key|pad|stage|app|root')
_TEXTS = re.compile(r'(?i)score|point|message|result|status|feedback|time|question|title|text|celebrat|sound|confetti|info|head|counter|level|lives|output|total')


def _left(m, i):
    """The bracket that is open around place i, or -1."""
    deep = 0
    for k in range(i - 1, -1, -1):
        if m[k] in ')]}':
            deep += 1
        elif m[k] in '([{':
            if not deep:
                return k
            deep -= 1
    return -1


def _arrives(m, name, mine):
    """Can an element with this name get into the page? Follows it through lists, other names and her own functions. In doubt the answer is yes."""
    known, todo = {name}, [name]

    def add(x):
        if x and x not in known:
            known.add(x); todo.append(x)
    while todo:
        v = todo.pop()
        for f in re.finditer(r'(?<![\w$])(?:(?<=\.\.\.)|(?<!\.))%s(?![\w$])' % re.escape(v), m):
            before = m[:f.start()].rstrip(); end = f.end()
            before = before[:-3].rstrip() if before.endswith('...') else before
            while re.match(r'\s*\[', m[end:end + 20]):                                                      # list[i] counts like the list
                end = _close(m, end + m[end:].index('['))
                if end < 0:
                    return True
            after = m[end:end + 400].lstrip()
            each = re.match(r'(?:\.\s*[\w$]+\s*\([^()]*\)\s*)*\.\s*(?:forEach|map|filter|some|every|find|slice|sort)\s*\(\s*(?:function\s*)?\(?\s*(%s)' % _NAME, after)
            if each:
                add(each.group(1))
                if re.match(r'\.\s*(?:map|filter|find|slice|sort)', after):
                    return True
                continue
            if re.match(r'\.\s*(?:outerHTML|cloneNode|parentNode|parentElement)\b', after):
                return True
            if re.match(r'\.|=>|=(?![=>])|[-+*/]=|\+\+|--|[=!]==?|instanceof', after) or before.endswith('!') or re.search(r'[=!]==?$', before):
                continue
            loop = re.search(r'(%s)\s+of$' % _NAME, before)
            if loop:
                add(loop.group(1)); continue
            if re.search(r'\b(?:const|let|var|function|in)$', before):
                continue
            to = re.search(r'(%s)((?:\s*\[[^\[\]]*\]|\s*\.\s*%s)*)\s*=$' % (_NAME, _NAME), before)
            if to:
                if '.' in to.group(2):                                                                     # a list inside an object: she may read it anywhere
                    return True
                add(to.group(1)); continue
            k = _left(m, f.start())
            if k < 0 or m[k] != '(' or not re.search(r'[(,]$', before):
                return True
            shut = _close(m, k); who = re.search(r'((?:%s\s*\.\s*)*%s)\s*$' % (_NAME, _NAME), m[:k]); who = re.sub(r'\s', '', who.group(1)) if who else ''
            if shut > 0 and re.match(r'\s*=>', m[shut:shut + 9]) or re.search(r'\bfunction(?:\s+%s)?\s*$' % _NAME, m[:k]):
                continue                                                                                   # a parameter of the same name
            if re.fullmatch(r'%s\.(?:push|unshift)' % _NAME, who):
                add(who.split('.')[0])
            elif who in mine:
                deep = n = 0                                                                               # which argument of her own function is it?
                for x in m[k + 1:f.start()]:
                    deep += (x in '([{') - (x in ')]}'); n += x == ',' and not deep
                takes = mine[who][n] if n < len(mine[who]) else ''
                if takes and not re.fullmatch(_NAME, takes):
                    return True
                add(takes)
            elif not _CALM_CALLS.search(who):
                return True
    return False


def _box(page, words):
    """The empty part of the page that is meant for these things: the line that finds it, or ''."""
    best = (0, ''); stem = lambda x: re.sub(r'(?:elements?|els?|container|box|list|area|wrapper|s)$', '', x.lower().replace('-', '').replace('_', '')) or x.lower()      # noqa: E731
    wanted = [stem(w) for w in words if len(stem(w)) > 2]
    for f in re.finditer(r'(?is)<(div|ul|ol|section|main|nav|p)\b([^>]*)>\s*</\1\s*>', re.sub(r'(?is)<!--.*?-->|<(script|style)\b.*?</\1\s*>', '', page)):
        ident = re.search(r'(?i)\bid\s*=\s*["\']?([\w-]+)', f.group(2)); kinds = re.search(r'(?i)\bclass\s*=\s*["\']([^"\']+)', f.group(2)); names = ([ident.group(1)] if ident else []) + (kinds.group(1).split() if kinds else [])
        if not names:
            continue
        worth = 3 if any(stem(n).startswith(w) or w.startswith(stem(n)) and len(stem(n)) > 2 for n in names for w in wanted) else 0 if any(_TEXTS.search(n) for n in names) else 2 if any(_BOXES.search(n) for n in names) else 0
        if worth > best[0]:
            best = (worth, 'document.getElementById("%s")' % ident.group(1) if ident else 'document.querySelector(".%s")' % names[0])
    return best[1]


def _place(page):
    """Things that she makes and never puts into the page, because the line is forgotten: they go into the empty part that is meant for them, and a new round starts empty."""
    edits, cleared = [], set()
    for a, c, m in _scripts(page):
        mine = {f[0]: f[4] for f in _functions(m, c)}
        for f in re.finditer(r'(?<![\w$.])(?:const|let|var)\s+(%s)\s*=\s*document\s*\.\s*createElement\s*(\()' % _NAME, m):
            tag = re.match(r'\s*["\'`](div|button|li|span|p|label|section|article)["\'`]\s*\)', c[f.end():]); name = f.group(1)
            if not tag or len(re.findall(r'(?<![\w$.])(?:const|let|var)\s+%s\s*=' % re.escape(name), m)) > 1 or _arrives(m, name, mine):
                continue
            kinds = re.findall(r'(?<![\w$.])%s\s*\.\s*(?:className\s*=|classList\s*\.\s*add\s*\()\s*["\'`]([\w -]+)["\'`]' % re.escape(name), c); kept = re.findall(r'(%s)(?:\s*\[[^\[\]]*\])?\s*=\s*%s\s*[;\n]|(%s)\s*\.\s*push\s*\(\s*%s\s*\)' % (_NAME, re.escape(name), _NAME, re.escape(name)), m)
            where = _box(page, [name] + [w for k in kinds for w in k.split()] + [x or y for x, y in kept]); end = _close(m, f.start(2))
            edits.append((a + end + (1 if m[end:end + 1] == ';' else 0), '%s %s.append(%s);' % ('' if m[end:end + 1] == ';' else ';', where or 'document.body', name)))
            k, start = _left(m, f.start()), -1                                                             # the outermost loop around it, inside one function
            while k >= 0 and m[k] == '{':
                head = m[:k].rstrip(); each = re.search(r'\.\s*forEach\s*\(\s*(?:function\s*)?(?:\([^()]*\)|%s)\s*(?:=>)?$' % _NAME, head); shut = head.endswith(')') and _left(m, len(head) - 1); loop = shut is not False and re.search(r'\b(?:for|while)\s*$', head[:shut])
                if each:
                    start = max(m.rfind(x, 0, each.start()) for x in ';{}\n') + 1; k = _left(m, start)
                elif loop:
                    start = loop.start(); k = _left(m, start)
                else:
                    break
            if start >= 0 and k >= 0 and where and (k, where) not in cleared:
                cleared.add((k, where)); edits.append((a + start, ' %s.replaceChildren(); ' % where))
    for at, text in sorted(edits, reverse=True):
        page = page[:at] + text + page[at:]
    return page


def lacks(page):
    """Classes that her script looks for though nothing in the page ever has one of them. The watcher looks again when everything was pressed."""
    code = '\n'.join(c for _a, c, _m in _scripts(page)); asked = []; rest = code
    for f in reversed(list(re.finditer(r"""(?:querySelector(?:All)?|closest|matches|getElementsByClassName)\(\s*(["'`])((?:(?!\1)[^\n])*)\1(?=\s*(\)|\+|\.))""", code))):
        text = f.group(2); rest = rest[:f.start(2)] + rest[f.end(2):]
        if '${' not in text and f.group(3) == ')' and not re.match(r'(?:closest|matches)', f.group(0)):
            asked += re.findall(r'[\w-]+', text) if f.group(0).startswith('getElementsByClassName') else re.findall(r'\.(-?[A-Za-z_][\w-]*)', re.sub(r'\[[^\]]*\]', '', text))
    has = {w for t in re.findall(r"""(?i)\bclass(?:Name)?\s*=\s*\\?["'`]([^"'`<>]*)""", re.sub(r'(?is)<style\b.*?</style\s*>', '', page)) for w in re.findall(r'[\w-]+', t)}
    has |= {w for _q, t in re.findall(r"""(["'`])((?:(?!\1)[^\n])*)\1""", rest) for w in re.findall(r'[\w-]+', t)}
    return [x for x in dict.fromkeys(reversed(asked)) if x not in has][:4]


def fit(page):
    """(page, names): ready functions in the place of copies, empty functions filled where their name says with what, and the names of those that stay empty."""
    page = _shadows(_place(_handlers(_give_parts(_give_ids(_to_the_end(phone.points(page)))))))
    for a, c, m in reversed(_scripts(page)):
        page = page[:a] + loosen(c, m) + page[a + len(c):]
    seen = _scripts(page)
    if sum(len(c) for _a, c, _m in seen) > 120000:
        return page, []
    marks = [h.group(1)[1:-1] for h in re.finditer(r'''(?is)\son\w+\s*=\s*("[^"]*"|'[^']*')''', page)]
    every = [(a, c, m, f) for a, c, m in seen for f in _functions(m, c)]; edits = []; empty = []; code = '\n'.join(c for _a, c, _m in seen)

    def calls(name, skip=(), method=False):
        out = []; form = re.compile((r'(?:(?<![\w$.])|(?<=\.))' if method else r'(?<![\w$.])') + re.escape(name) + r'\s*\(')
        for a, c, m in seen + [(-1, h, mask(h)) for h in marks]:
            for f in form.finditer(m):
                if a >= 0 and (any(s <= a + f.start() < e for s, e in skip) or re.search(r'function\s*$', m[:f.start()])):
                    continue
                end = _close(m, f.end() - 1)
                if end > 0:
                    out.append(_split(m, c, f.end(), end - 1))
        return out
    for name in ('sound', 'note', 'confetti', 'chart', 'physics'):
        mine = [(a, c, m, f) for a, c, m, f in every if f[0] == name and not f[5]]
        if len(mine) == 1:
            a, c, m, f = mine[0]; end = f[3] + (1 if m[f[3]:f[3] + 1] == ';' else 0)
            if not re.match(r'\s*,', m[f[3]:]) and _fits(name, calls(name, [(a + f[1], a + end)]), c[f[2]:f[3]], code):
                edits.append((a + f[1], a + end, '\n' * c.count('\n', f[1], end)))
    for a, c, m, (name, start, at, end, params, method) in every:
        if any(s <= a + start < e for s, e, _t in edits):
            continue
        left = m[at + 1:end - 1]
        for k in reversed(list(re.finditer(r'(?<![\w$.])console\s*\.\s*\w+\s*\(', left))):
            shut = _close(left, k.end() - 1); left = left[:k.start()] + (left[shut:] if shut > 0 else '')
        if re.sub(r'(?<![\w$.])return\b\s*(?:true|false|null|undefined)?\s*|[;\s]', '', left):
            continue
        body = c[at:end]; way = _filling(name, params, body)
        if way:
            edits.append((a + at, a + end, '{' + way + '\n' * body.count('\n') + '}'))
        elif name not in empty and not {'log', 'debug', 'trace', 'warn', 'info', 'error', 'noop', 'nothing'} & set(_words(name)) and (_LATER.search(body) or 'console' in m[at:end] or any(re.search(r'(?<![\w$.])' + re.escape(name) + r'\s*\(', h) for h in marks)) and (
                calls(name, [(a + start, a + end)], method) or re.search(r'[(,=:]\s*' + re.escape(name) + r'\s*[),;}\n]', '\n'.join(x[2] for x in seen))):
            empty.append(name)
    for s, e, text in sorted(edits, reverse=True):
        page = page[:s] + text + page[e:]
    return page, empty[:4]


def still_empty(names, german=False):
    """One fault for each function that does nothing, for her and for the owner."""
    return [('Die Funktion %s() tut noch nichts: In ihr steht nur eine Bemerkung oder eine Ausgabe, die niemand sieht. Schreib sie ganz aus.' if german
             else 'The function %s() does nothing yet: it holds only a remark or an output that nobody sees. Write what it has to do.') % n for n in names]


# ---- fields that nobody sets ----------------------------------------------------------------------------------------------

_READ = re.compile(r'(?<=[\w$\])])\s*\??\.\s*(%s)' % _NAME)
_GIVEN = 'done groups index indices input next raw reason stack status timeZone locale'.split()      # these stand on results only, so a list of what the browser knows lacks them
_WRITE = re.compile(r'\s*(?:=(?![=>])|(?:[-+*/%&|^]|\*\*|<<|>>|\?\?|\|\||&&)=|\+\+|--)')


def _short_keys(m):
    """The names in {a, b}: an object that takes them from variables."""
    out = set()
    for f in re.finditer(r'(?:[(\[,=:?&|]|=>\s*\(|(?<![\w$])return)\s*(\{)', m):
        end = _close(m, f.start(1))
        if end > 0:
            out.update(p for p in _split(m, m, f.start(1) + 1, end - 1) if re.fullmatch(_NAME, p))
    return out


def fields(page):
    """[[name, line], …] of fields the page reads though nothing in it sets them. What the browser itself knows is taken out where the page is open."""
    seen = _scripts(page)
    if not seen or sum(len(c) for _a, c, _m in seen) > 120000:
        return []
    known = set(_GIVEN) | set(re.findall(r'(?i)\b(?:name|id)\s*=\s*["\']?([\w$]+)', page)); reads = {}
    for b in blocks.used(page):
        known.update(re.findall(_NAME, blocks.source(b)))
    for a, c, m in seen:
        known.update(re.findall(r'(?<![\w$.?])(%s)\s*:' % _NAME, m)); known.update(re.findall(r'(?<=[,;|"\'`])\s*(%s)\s*(?=[,;|"\'`]|\\n)' % _NAME, c)); known.update(_short_keys(m)); known.update(re.findall(r'\(\?<(%s)>' % _NAME, c))
        known.update(f[0] for f in _functions(m, c)); known.update(re.findall(r'(?m)(?:^|[{;}]|\b(?:static|get|set|async)\b)\s*(%s)\s*(?:=(?!=)|;|\()' % _NAME, m))
        filled = set(re.findall(r'([\w$]+)\s*\[[^\[\]]*\]\s*(?:=(?![=>])|\+\+|--|(?:[-+*/]|\|\||\?\?)=)', m))      # held[e.code] = true: such an object can have any field
        for f in _READ.finditer(m):
            before = m[max(0, f.start() - 60):f.start()]; name = f.group(1); whose = re.search(r'([\w$]+)\s*\??$', before)
            if whose and whose.group(1) in filled:
                continue
            if _WRITE.match(m, f.end()) or re.search(r'(?:\+\+|--)\s*[\w$.\])]*$', before):
                known.add(name)
            elif not re.search(r'\.\s*(?:dataset|style)\s*$', before[-20:]) and name not in reads:
                reads[name] = page.count('\n', 0, a + f.start(1)) + 1
    return [[n, line] for n, line in reads.items() if n not in known][:120]


# ---- while the buttons are pressed ------------------------------------------------------------------------------------------
# QuietBox presses everything twice, because "Back" or "Reset" can do nothing before something else has happened. When it is done it calls __genesisLook.

_LOOK = r"""(function(w,d){
'use strict';
var P=EventTarget.prototype,add=P.addEventListener,later=w.setTimeout.bind(w),first=Object.getOwnPropertyNames(w),taps=w.__genesisTaps=[],n=0,from=-1,inside=false,finger=false,did=new Map(),made=[],placed=new WeakSet(),seen=false,SAY=__SAY__,ASKED=__ASKED__,ODD=__ODD__,ACTS=__ACTS__,LACKS=__LACKS__,clicks=new WeakSet(),hands=new WeakSet(),inks=new WeakMap(),anywhere=false;
function hit(){n++}
function holds(x,t){return new RegExp('(?:^|[^A-Za-z])'+x.replace(/[[\]]/g,'\\$&')+'(?:[^A-Za-z]|$)').test(t)}
function wrap(o,k,f){var old=o&&o[k];if(typeof old==='function')try{o[k]=f(old)}catch(e){}}
function counts(o,names){names.split(' ').forEach(function(k){wrap(o,k,function(old){return function(){hit();return old.apply(this,arguments)}})})}
function of(name){return w[name]&&w[name].prototype}
function heard(e,t){                                                    // somebody waits for a finger on this element
  if(e instanceof Element){hands.add(e);if(t==='click')clicks.add(e)}
  if(/^(?:click|pointer(?:down|up)|mouse(?:down|up)|touch(?:start|end))$/.test(t)&&e instanceof Element&&e!==d.body&&e!==d.documentElement&&e.tagName!=='CANVAS'&&!e.hasAttribute('data-keys')&&taps.length<300&&taps.indexOf(e)<0)taps.push(e);
  if(/^(?:pointer|mouse|touch|click$)/.test(t)){if(!e||e===w||e===d||e===d.body)finger=anywhere=true;else if(e instanceof HTMLCanvasElement)finger=true}
}
P.addEventListener=function(t){heard(this,t);return add.apply(this,arguments)};
[w,of('Document'),of('HTMLElement')].forEach(function(o){['click','pointerdown','pointerup','mousedown','mouseup','touchstart','touchend'].forEach(function(t){      // tile.onclick = …
  var x=o&&Object.getOwnPropertyDescriptor(o,'on'+t);if(x&&x.set&&x.configurable)Object.defineProperty(o,'on'+t,{get:x.get,set:function(f){if(typeof f==='function')heard(this||w,t);return x.set.call(this||w,f)},configurable:true,enumerable:true})})});
wrap(of('HTMLCanvasElement'),'getContext',function(old){return function(t){var x=old.apply(this,arguments);if(x&&t==='2d')inks.set(this,x);return x}});      // the watcher only reads a canvas that her page has opened itself
counts(of('CanvasRenderingContext2D'),'fillRect clearRect strokeRect fill stroke fillText strokeText drawImage putImageData');
var drawn=[];['fillText','strokeText'].forEach(function(k){wrap(of('CanvasRenderingContext2D'),k,function(old){return function(t){ODD.forEach(function(x){if(drawn.indexOf(x)<0&&holds(x,String(t)))drawn.push(x)});return old.apply(this,arguments)}})});
['WebGLRenderingContext','WebGL2RenderingContext'].forEach(function(k){counts(of(k),'clear drawArrays drawElements')});
['AudioScheduledSourceNode','AudioBufferSourceNode'].forEach(function(k){counts(of(k),'start stop')});counts(of('HTMLMediaElement'),'play pause');counts(of('SpeechSynthesis'),'speak cancel pause resume');
counts(of('Element'),'animate scrollIntoView scrollTo scrollBy requestFullscreen');counts(of('HTMLAnchorElement'),'click');counts(of('HTMLElement'),'focus');counts(of('Document'),'execCommand exitFullscreen');
counts(of('Navigator'),'vibrate share');counts(of('Clipboard'),'writeText write');counts(of('Storage'),'setItem removeItem clear');counts(of('History'),'pushState replaceState back');counts(w.URL,'createObjectURL');counts(w,'alert confirm prompt scrollTo scrollBy scroll print');
['setTimeout','setInterval','requestAnimationFrame','clearTimeout','clearInterval','cancelAnimationFrame'].forEach(function(k){wrap(w,k,function(old){return function(x){if(inside&&x)hit();return old.apply(w,arguments)}})});
['HTMLInputElement','HTMLTextAreaElement','HTMLSelectElement'].forEach(function(c){['value','checked','selectedIndex'].forEach(function(k){
  var x=of(c)&&Object.getOwnPropertyDescriptor(of(c),k);if(x&&x.set)Object.defineProperty(of(c),k,{get:x.get,set:function(v){hit();x.set.call(this,v)},configurable:true,enumerable:true})})});
add.call(w,'focusin',hit,true);add.call(w,'scroll',hit,true);
wrap(of('Document'),'createElement',function(old){return function(){var e=old.apply(this,arguments);if(made.length<400)made.push(e);return e}});
var watch=new w.MutationObserver(function(l){hit();l.forEach(function(m){[].forEach.call(m.addedNodes,function(x){if(x.nodeType===1)made.forEach(function(e){if(!placed.has(e)&&(e===x||x.contains(e)))placed.add(e)})})})});
watch.observe(d,{childList:true,subtree:true,attributes:true,characterData:true});
__EYES__
function first_look(){if(seen||!d.body)return;seen=true;try{eyes()}catch(e){}}
add.call(w,'load',function(){later(first_look,500)});
function begins(){inside=true;Promise.resolve().then(function(){inside=false})}
add.call(w,'pointerdown',function(){first_look();from=n;begins()},true);
add.call(w,'click',function(e){
  var b=e.target&&e.target.closest?e.target.closest('button,input,select,summary,[role=button],[onclick]')||e.target:null,was=from<0?n:from;from=-1;if(!b||b.closest&&b.closest('[data-keys]'))return;
  begins();later(function(){if(n>was)did.set(b,true);else if(!did.has(b))did.set(b,false)},45);
},true);
function shown(e){var r=rect(e);return r.width>0&&r.height>0&&w.getComputedStyle(e).visibility!=='hidden'}
var CALM=/(?:^|[^a-z])(?:pause|stopp?|halt|(?:un)?mute|resume|quiet|silent|sound|ton|stumm|anhalten|pausieren|leise|weiter)(?:[^a-z]|$)|[\u23f8\u23f9\u23ef]|\ud83d[\udd07-\udd0a]/i;      // what these do cannot be seen at once: they are not judged
var own=null;
function browser(k){                                                    // does the browser itself know a field of this name?
  if(!own){own=new Set(first);
    var names=function(v,deep){try{Object.getOwnPropertyNames(v).forEach(function(k){own.add(k);if(deep&&typeof v[k]==='function'&&v[k].prototype)names(v[k].prototype)});if(v.prototype)names(v.prototype)}catch(e){}};
    first.forEach(function(k){var v;try{v=w[k]}catch(e){return}if(v&&(typeof v==='function'||typeof v==='object'))names(v,k==='Intl')})}
  return own.has(k)||k in d.documentElement.style;
}
w.__genesisLook=function(){
  var E=w.__genesisErr,still=[];if(!E)return;
  function say(t){if(E.length<8)E.push('\u2060'+t)}
  function quoted(t){return SAY[2].replace('{}',function(){return t})}
  function named(l){var o=[];l.forEach(function(e){var k=label(e);if(k&&o.length<4&&o.indexOf(k)<0)o.push(k)});return o.map(quoted).join(', ')}
  first_look();try{eyes(true)}catch(e){}
  for(var i=0,part='';i<=rules.length;i++){if(part&&(i===rules.length||(part+rules[i]).length>280)){say('__TOLD__'+part);part=''}part+=rules[i]||''}
  did.forEach(function(ok,b){
    if(ok||still.length>2||!b.isConnected||b.disabled||!shown(b)||!(b.tagName==='BUTTON'||/^(?:button|submit)$/.test(b.type||'')||b.getAttribute('role')==='button'||b.hasAttribute('onclick')))return;
    var k=String(b.getAttribute('aria-label')||b.innerText||b.value||b.id||b.tagName).trim().replace(/\s+/g,' ').slice(0,30);
    if(!CALM.test(k)&&still.indexOf(k)<0)still.push(k)});
  var kinds={};did.forEach(function(ok,b){if(clicks.has(b)&&b.tagName!=='BUTTON'&&b.isConnected&&shown(b)&&!CALM.test(label(b)))(kinds[tag(b)]=kinds[tag(b)]||[]).push([ok,b])});
  Object.keys(kinds).forEach(function(k){                                 // tiles: only when none of its kind ever did anything
    var l=kinds[k];if(l.some(function(x){return x[0]}))return;l.slice(0,3-still.length).forEach(function(x){var n=/\S/.test(x[1].innerText)?label(x[1]):x[1].id||k.split('.')[1]||k;if(still.indexOf(n)<0)still.push(n)})});
  var gone=lost(),free_hands=!pressable().length;
  if(gone.length>1||gone.length&&free_hands)say(SAY[7].replace('{}',function(){return named(gone)}));
  var none=LACKS.filter(function(x){return !d.getElementsByClassName(x).length});
  if(none.length&&!gone.length)say(SAY[9].replace('{}',function(){return none.map(quoted).join(', ')}));
  else if(ACTS&&!gone.length&&free_hands&&!finger&&!all(function(e){return e.tagName==='CANVAS'}).length)say(SAY[8]);
  var dim=hard().map(function(b){return b[0]}),off=beside();
  if(dim.length)say(SAY[5].replace('{}',function(){return named(dim)}));
  if(off.length)say(SAY[6].replace('{}',function(){return named(off)}).replace('{}',d.documentElement.clientWidth));
  if(still.length)say(SAY[0].replace('{}',function(){return still.map(quoted).join(', ')}));
  if(!finger)[].slice.call(d.querySelectorAll('canvas'),0,6).forEach(function(c){            // a chart, and nobody has to draw in it with a finger
    if(!shown(c)||c.onpointerdown||c.onmousedown||c.ontouchstart||c.onclick||c.onmousemove||w.getComputedStyle(c).pointerEvents==='none')return;
    var p;try{p=(inks.get(c)||c.getContext('2d')).getImageData(0,0,c.width,c.height).data}catch(e){return}
    for(var i=3;i<p.length;i+=4)if(p[i])return;
    say(SAY[3].replace('{}',function(){return quoted(c.id||'canvas')}))});
  var text=(d.body?d.body.innerText:'')+' '+[].map.call(d.querySelectorAll('input,textarea'),function(e){return e.value}).join(' ');
  ODD.filter(function(x){return drawn.indexOf(x)>=0||holds(x,text)}).forEach(function(x){say(SAY[4].replace('{}',function(){return quoted(x)}))});
  ASKED.filter(function(x){return !browser(x[0])}).slice(0,3).forEach(function(x){say(SAY[1].replace('{}',x[1]).replace('{}',function(){return quoted(x[0])}))});
};
})(window,document)"""
_SAY = {'en': ['Nothing happens after a press on {}, also not the second time.', 'Line {} reads the field {}, but nothing in this page ever sets it, so it is always undefined.', '“{}”',
               'The canvas {} stays empty: nothing that can be seen is ever drawn in it.', 'The page shows {}. A calculation or a text in it uses something that is not there.',
               '{} can hardly be read: the colour is almost the same as the colour behind it.', 'A part of the page is beside the screen: {}. A phone is only {} points wide.', 'The page makes things to press, but it never puts them into the page: {}.', 'Nothing on the page can be pressed or typed in.',
               'The script looks for elements of the class {}, but the page never has one.'],
        'de': ['Nach einem Druck auf {} passiert nichts, auch beim zweiten Mal nicht.', 'Zeile {} liest das Feld {}, aber nichts auf dieser Seite setzt es je, also ist es immer undefined.', '„{}“',
               'Die Zeichenfläche {} bleibt leer: Es wird nie etwas Sichtbares hineingezeichnet.', 'Die Seite zeigt {}. Eine Rechnung oder ein Text darin benutzt etwas, das es nicht gibt.',
               'Kaum zu lesen: {}. Die Farbe ist fast dieselbe wie dahinter.', 'Ein Teil der Seite liegt neben dem Bildschirm: {}. Ein Handy ist nur {} Punkte breit.', 'Die Seite macht etwas zum Antippen, setzt es aber nie in die Seite ein: {}.', 'Auf der Seite kann man nichts antippen und nichts eingeben.',
               'Das Skript sucht Elemente der Klasse {}, aber die Seite hat nie eines.']}


def _odd(page):
    """Words that only a fault puts on the page, unless she wrote them there herself."""
    texts = [x[1] for _a, c, _m in _scripts(page) for x in re.findall(r'(["\'`])((?:(?!\1)[^\n])*)\1', c)]
    own = re.sub(r'(?is)<(script|style)\b.*?</\1\s*>|<[^>]*>', ' ', page) + ' '.join(t for t in texts if re.search(r'\W', t))      # typeof x === "undefined" is no text for the page
    return [w for w in ('NaN', 'undefined', '[object Object]') if w not in own]


def tried(html, guard, language='en', request=''):
    """The page for the test in the sealed box. guard: the text at the start of every page of hers; the watcher stands behind it, before any script of the page."""
    say = json.dumps(_SAY['de' if language == 'de' else 'en'], ensure_ascii=False); asked = json.dumps(fields(html))
    script = '<script>' + re.sub(r'\n\s*', ' ', re.sub(r'(?m)[ \t]+//[^\n]*$', '', _LOOK.replace('__EYES__', phone.EYES))).replace('__TOLD__', phone.TOLD).replace('__ACTS__', json.dumps(phone.acts(request))).replace('__SAY__', say).replace('__ASKED__', asked).replace('__ODD__', json.dumps(_odd(html))).replace('__LACKS__', json.dumps(lacks(html))).replace('</', '<\\/') + '</script>'
    return html.replace(guard, guard + script, 1)


_IN_BLOCK = re.compile(r'(\b(physics|chart|Chart|sound|note|confetti) needs [^()]*) \(line \d+\)')      # the number counts the lines of the ready function, not those of her page


def split(said, empty=(), language='en'):
    """(errors, doubts): what the box told, and what is still empty. An error proves that the page is wrong, a doubt does not."""
    said = [_IN_BLOCK.sub(r'\1', str(e)[:300]) for e in said or [] if str(e).strip() and not str(e).startswith(SOFT + phone.TOLD)]
    return [e for e in said if not e.startswith(SOFT)][:8], ([e[len(SOFT):] for e in said if e.startswith(SOFT)] + still_empty(empty, language == 'de'))[:6]


# ---- help for a repair -------------------------------------------------------------------------------------------------------

def hints(page, errors):
    """Lines for her next round: the line of the page that an error names, and the names of elements that are not there."""
    rows = page.split('\n'); out = []
    for e in errors:
        x = re.search(r'\b(?:line|Zeile) (\d+)\b', str(e)); n = int(x.group(1)) if x else 0; own = re.search(r'\b(physics|chart|Chart|sound|note|confetti) needs\b', str(e))
        if own:
            n = next((i + 1 for i, r in enumerate(rows) if re.search(r'(?<![\w$.])%s\s*\(' % own.group(1), r)), 0)
        if 0 < n <= len(rows) and rows[n - 1].strip() and len(out) < 4:
            t = 'Line %d is: %s' % (n, rows[n - 1].strip()[:160])
            if t not in out:
                out.append(t)
    if any(re.search(r'\bnull\b|canvas element', str(e)) for e in errors):
        code = '\n'.join(c for _a, c, _m in _scripts(page)); there = set(re.findall(r'(?i)\bid\s*=\s*["\']?([\w-]+)', page)) | set(re.findall(r'\.id\s*=\s*["\'`]([\w-]+)', code))
        asked = re.findall(r'''(?:getElementById\(\s*|querySelector\(\s*(?=["'`]#)|(?<![\w$.])(?:chart|physics)\(\s*)["'`]#?([\w-]+)["'`]''', code)
        gone = [k for k in dict.fromkeys(asked) if k not in there][:4]
        if gone:
            out.append('No element of the page has the id ' + ', '.join('"%s"' % k for k in gone) + '. ' + ('The ids in the page are: ' + ', '.join(sorted(there)[:14]) + '.' if there else 'The page has no ids.'))
    bare = [k for e in errors for k in re.findall(r'[“„]([^“”„]+)[”“] (?:stays empty|bleibt leer)', str(e))]
    if bare and re.search(r'(?i)chart|graph|diagram', page):
        out.append('chart("%s", "bar", ["Mon", "Tue"], [3, 5]) draws a whole chart in it: first the names, then the numbers. Call it when the page opens and after every change.' % bare[0])
    none = [k for e in errors if re.search(r'of the class|der Klasse', str(e)) for k in re.findall(r'[“„]([\w-]+)[”“]', str(e))]
    if none:
        out.append('Write these elements into the page first, each with class="%s", or make them in the script before it looks for them.' % none[0])
    if any(re.search(r'never puts them into the page|nie in die Seite ein', str(e)) for e in errors):
        out.append('After document.createElement(...) every element needs a place, for example: document.body.append(element);')
    return '\n'.join(out)
