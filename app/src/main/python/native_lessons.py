"""Update 57: she learns from the owner's own words.

- A correction typed in chat ("No, the capital is Canberra") and a standing rule ("From now on answer in metric
  units") are kept as lessons. Later answers get the lessons that fit the new message.
- Only the owner's own message counts. Never a model answer, a web page or a rating.
- She does NOT learn which answers the owner likes: ratings never change how she writes. A lesson is something
  the owner said in words, and every lesson is shown when it is kept, listed, and can be forgotten.
- No secrets and no sensitive categories; those need an explicit note by the owner.
- Stored sealed (encrypted) on this phone. Nothing here uses the network or trains model weights.
"""
import base64
import json
import re
import time

import native_remember as remember
import native_feedback as feedback

SETTING = 'lessons57'
SETTING_ON = 'lessons57_on'
MAX = 80
MAX_MESSAGE = 400

_CORRECT = re.compile(r"""^(?:no|nope|wrong|incorrect|not\ true|not\ right|
    that(?:'s|\ is|\ was)\ (?:wrong|incorrect|not\ right|not\ true|false)|you(?:'re|\ are)\ wrong|actually|
    nein|falsch|nicht\ richtig|stimmt\ nicht|das\ (?:ist|war)\ (?:falsch|nicht\ richtig)|das\ stimmt\ (?:so\ )?nicht|
    du\ liegst\ falsch|eigentlich)\b[\s,.:;!–-]*(.*)$""", re.I | re.S | re.X)
_RULE = re.compile(r"""^(?:from\ now\ on|in\ (?:the\ )?future|please\ always|please\ never|always|never|
    ab\ jetzt|ab\ sofort|in\ zukunft|künftig|bitte\ immer|bitte\ nie(?:mals)?|immer|niemals|nie)\b[\s,:]*(.*)$""", re.I | re.S | re.X)
# A correction states something: it needs a statement word, not only a mood.
_STATES = re.compile(r"\b(?:is|are|was|were|has|have|had|means|equals|costs|lives|works|will|does|did|can|cannot|can't|isn't|aren't|wasn't|"
                     r"ist|sind|war|waren|hat|haben|hatte|heißt|bedeutet|kostet|wird|kann|gibt|liegt|"
                     r"not .{1,40} but|nicht .{1,40} sondern)\b|=", re.I)
_SKIP_START = re.compile(r"^(?:thanks|thank you|problem|worries|idea|need|way|mind|more|one|danke|problem|ahnung|sorge|wieder|mehr|"
                         r"can|could|would|will you|please|kannst|könntest|würdest|bitte)\b", re.I)


def enabled(core):
    return core.setting(SETTING_ON, '1') == '1'


def set_enabled(core, value):
    if type(value) is not bool:
        raise ValueError('Choose on or off.')
    core.put_setting(SETTING_ON, '1' if value else '0')


def detect(text):
    """('correction'|'rule', lesson text) when the owner's message teaches something, else None."""
    if not isinstance(text, str):
        return None
    message = ' '.join(text.split())
    if not 8 <= len(message) <= MAX_MESSAGE or message.endswith('?'):
        return None
    if remember._SECRET.search(message) or remember._SENSITIVE.search(message) or remember._DIGITS.search(message):
        return None
    if re.search(r'https?://|\S+@\S+', message):
        return None
    m = _RULE.match(message)
    if m:
        rest = m.group(1).strip()
        if len(rest) >= 8 and len(rest.split()) >= 2 and not _SKIP_START.match(rest) and '?' not in rest:
            return 'rule', message
        return None
    m = _CORRECT.match(message)
    if m:
        rest = m.group(1).strip()
        if len(rest) >= 12 and len(rest.split()) >= 3 and not _SKIP_START.match(rest) and '?' not in rest and _STATES.search(rest):
            return 'correction', rest[0].upper() + rest[1:]
    return None


def _load(core):
    raw = core.setting(SETTING, '')
    if not raw:
        return []
    try:
        items = json.loads(core.unpack_text(base64.b64decode(raw, validate=True)))
    except Exception:
        return []
    return [x for x in items if isinstance(x, dict) and type(x.get('id')) is int and isinstance(x.get('text'), str)] if isinstance(items, list) else []


def _save(core, items):
    items = items[-MAX:]
    core.put_setting(SETTING, base64.b64encode(core.seal_text(json.dumps(items, ensure_ascii=False))).decode('ascii') if items else '')


def capture(core, text, previous=''):
    """Keep what the owner's message teaches. Returns [{'id','kind','text'}] for the notice with undo."""
    if not enabled(core):
        return []
    found = detect(text)
    if not found:
        return []
    kind, lesson = found
    items = _load(core)
    key = ' '.join(lesson.casefold().split())
    if any(' '.join(x['text'].casefold().split()) == key for x in items):
        return []
    about = ''
    if kind == 'correction' and isinstance(previous, str) and previous.strip():
        about = ' '.join(previous.split())[:160]
        if remember._SECRET.search(about) or remember._SENSITIVE.search(about) or remember._DIGITS.search(about):
            about = ''
    ident = max([x['id'] for x in items] + [0]) + 1
    items.append({'id': ident, 'kind': kind, 'text': lesson[:MAX_MESSAGE], 'about': about, 'created': time.strftime('%Y-%m-%d'), 'used': 0})
    _save(core, items)
    return [{'id': ident, 'kind': kind, 'text': lesson[:200]}]


def context(core, query, rules=6, corrections=3, chars=900):
    """The lessons that fit this message, for the local model only. Counts each use, so the owner sees what works."""
    if not enabled(core) or not isinstance(query, str) or not query.strip():
        return ''
    items = _load(core)
    if not items:
        return ''
    want = feedback._words(query)
    need = 1 if len(want) <= 3 else 2
    picked = [x for x in reversed(items) if x.get('kind') == 'rule'][:rules]
    scored = []
    for x in items:
        if x.get('kind') != 'correction':
            continue
        score = len(want & feedback._words(x['text'] + ' ' + str(x.get('about', ''))))
        if score >= need:
            scored.append((score, x['id'], x))
    picked += [x for _, _, x in sorted(scored, key=lambda s: (-s[0], -s[1]))[:corrections]]
    lines, used, ids = [], 0, set()
    for x in picked:
        line = ('- Standing rule from the owner: ' + x['text']) if x.get('kind') == 'rule' else (
            '- The owner corrected you' + (' (after the question "' + x['about'] + '")' if x.get('about') else '') + ': ' + x['text'])
        if used + len(line) + 1 > chars:
            continue
        lines.append(line)
        used += len(line) + 1
        ids.add(x['id'])
    if ids:
        for x in items:
            if x['id'] in ids:
                x['used'] = int(x.get('used') or 0) + 1
        _save(core, items)
    return '\n'.join(lines)


def listing(core, language='en'):
    de = language == 'de'
    items = _load(core)
    on = enabled(core)
    if not items:
        text = ('Noch nichts gelernt. Korrigiere mich im Chat („Nein, …“) oder gib mir eine feste Regel („Ab jetzt …“). Ich zeige dir jedes Mal, was ich behalte.'
                if de else 'Nothing learned yet. Correct me in chat ("No, …") or give me a standing rule ("From now on …"). I show you every time what I keep.')
    else:
        rows = []
        for x in reversed(items):
            head = ('Regel' if de else 'Rule') if x.get('kind') == 'rule' else ('Korrektur' if de else 'Correction')
            used = int(x.get('used') or 0)
            rows.append('• ' + head + ': ' + x['text'] + '\n   ' + str(x.get('created', '')) + ' · ' + (
                (str(used) + ' mal benutzt') if de else ('used ' + str(used) + (' time' if used == 1 else ' times'))))
        text = '\n\n'.join(rows)
    if not on:
        text = ('Lernen ist aus. Ich behalte nichts Neues und benutze das Gelernte nicht.\n\n' if de else 'Learning is off. I keep nothing new and do not use what I learned.\n\n') + text
    return {'on': on, 'count': len(items), 'text': text,
            'items': [{'id': x['id'], 'kind': x.get('kind', ''), 'text': x['text'][:200]} for x in reversed(items)]}


def forget(core, ident=None, everything=False):
    items = _load(core)
    if everything:
        _save(core, [])
        return {'forgotten': len(items)}
    if type(ident) is not int or not any(x['id'] == ident for x in items):
        raise ValueError('Unknown lesson.')
    _save(core, [x for x in items if x['id'] != ident])
    return {'forgotten': 1}
