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

import native_phrases as phrases
import native_remember as remember

SETTING = 'lessons57'
SETTING_ON = 'lessons57_on'
MAX = 80
MAX_MESSAGE = 400

# "That is wrong, …": certain. "No, …" and "Actually, …" are just as often the answer to a question of hers or a remark; they count only
# when a statement follows that can stand on its own.
_WRONG = re.compile(r"""^(?:wrong|incorrect|not\ true|not\ right|that(?:'s|\ is|\ was)\ (?:wrong|incorrect|not\ right|not\ true|false)|you(?:'re|\ are)\ wrong|
    falsch|nicht\ richtig|stimmt\ nicht|das\ (?:ist|war)\ (?:falsch|nicht\ richtig)|das\ stimmt\ (?:so\ )?nicht|du\ liegst\ falsch)\b[\s,.:;!–-]*(.*)$""", re.I | re.S | re.X)
_NO = re.compile(r"^(?:no|nope|nein|nee|actually|eigentlich)\b[\s,.:;!–-]*(.*)$", re.I | re.S)
_FROM_NOW = re.compile(r"^(?:from\s+now\s+on|in\s+(?:the\s+)?future|ab\s+jetzt|ab\s+sofort|in\s+zukunft|künftig)\b[\s,:]*(.*)$", re.I | re.S)
_PLEASE = re.compile(r"^(?:please\s+(?:always|never)|bitte\s+(?:immer|nie(?:mals)?))\b[\s,:]*(.*)$", re.I | re.S)
_ALWAYS = re.compile(r"^(?:always|never|immer|niemals|nie)\b[\s,:]*(.*)$", re.I | re.S)
# An order to her starts with one of these. "Always wanted to see Paris" does not.
_ORDER = re.compile(r"^(?:please\s+|bitte\s+|only\s+|nur\s+)?(?:answer|reply|respond|use|give|write|show|tell|say|call|speak|talk|explain|ask|keep|add|include|start|begin|end|put|format|translate|list|name|mention|avoid|be|make|do|send|read|remember|calculate|convert|"
                    r"check|address|leave|skip|suggest|assume|repeat|quote|cite|round|shorten|stay|state|wait|warn|remind|help|greet|open|search|look|try|apologi[sz]e|"
                    r"antworte?|nutze?|benutze?|verwende?|gib|schreibe?|zeige?|sage?|nenne?|sprich|rede?|erkläre?|frage?|füge?|beginne?|ende|fange?|stelle?|übersetze?|liste?|erwähne?|vermeide?|sei|mache?|tue?|sende?|lies|merke?|rechne?|prüfe?|duze?|sieze?|lasse?|"
                    r"schlage?|wiederhole?|zitiere?|runde?|formuliere?|halte?|kürze?|bleibe?|warte?|warne?|erinnere?|hilf|begrüße?|öffne?|suche?|entschuldige?)\b", re.I)
_TOLD = re.compile(r"^(?:please\b|bitte\b|you\s+(?:should|must|shall|have\s+to|need\s+to|can|may)\b|(?:du\s+)?(?:sollst|musst|darfst|kannst)\b|i\s+(?:want|need|would\s+like)\s+you\s+to\b|i'd\s+like\s+you\s+to\b|ich\s+(?:möchte|will)\b[\s,]*dass\s+du\b"
                   r"|möchte\s+ich\b[\s,]*dass\s+du\b|no\s+(?:more\s+)?\w|not?\s+\w|keine?n?\s+\w|nicht\s+mehr\b)", re.I)
_NOT_AN_ORDER = re.compile(r"^(?:i|we|he|she|they|it|there|the|a|an|my|our|his|her|their|this|that|these|those|people|everyone|everything|all|robots?|cars?)\b"
                           r"|^(?:wird|werden|ist|sind|war|waren|hat|haben|gibt|kommt|kommen|soll|sollen|muss|müssen|kann|können|will|wollen|möchte|darf|dürfen|geht|gehen|bin|der|die|das|ein|eine|mein|meine|alles|alle)\b"
                           r"|^\S+\s+(?:ich|wir|er|es|man|ihr)\b", re.I)
_SUBJECT_ME = re.compile(r"\b(?:ich|wir|i|we|man)\b", re.I)
_INFINITIVE = re.compile(r"(?<![^\W_])[a-zäöüß]{3,}(?:en|ern|eln)$")         # small letters only: "antworten", not "am Morgen"
# An order that names no "from now on" at its start: "Antworte bitte immer auf Deutsch", "You should never use tables", "Du sollst mich duzen".
_HOLDS = re.compile(r"\b(?:immer(?!\s+(?:noch|mehr|weiter|wieder|\w+er\b))|niemals|nie|always|never)\b(?!-)", re.I)
_HOLDS_END = re.compile(r"\b(?:ab\s+jetzt|ab\s+sofort|in\s+zukunft|künftig|from\s+now\s+on|in\s+(?:the\s+)?future)[.!]*$", re.I)
_YOU_SHALL = re.compile(r"^(?:du\s+(?:sollst|musst|darfst|kannst)|you\s+(?:should|must|shall|have\s+to|need\s+to|may|can))\b", re.I)
_ADDRESS_ME = re.compile(r"^du\s+(?:sollst|darfst|kannst)\s+mich\s+(?:ruhig\s+|gerne?\s+|bitte\s+)*(?:nicht\s+)?(?:duzen|siezen|.{1,40}\s+nennen)[.!]*$|^you\s+(?:should|can|may|must)\s+call\s+me\s+\S.{0,40}$", re.I)
_SAYING = re.compile(r"\b(?:say\s+never|bright\s+side|ruhig\s+bleiben|look\s+back|weiter\s+so|locker\s+bleiben|mit\s+der\s+ruhe)\b", re.I)
# A correction states something: it needs a statement word, not only a mood.
_STATES = re.compile(r"\b(?:is|are|was|were|has|have|had|means|equals|costs|lives|works|will|does|did|can|cannot|can't|isn't|aren't|wasn't|"
                     r"came|comes|went|goes|died|wrote|built|made|won|lost|began|starts?|started|ends?|ended|opens?|opened|closes?|closed|belongs?|needs?|takes?|took|contains?|"
                     r"ist|sind|war|waren|hat|haben|hatte|heißt|bedeutet|kostet|wird|wurde|kann|gibt|gab|liegt|"
                     r"kam|kommt|ging|geht|starb|schrieb|baute|gewann|verlor|begann|beginnt|endete|endet|öffnet|schließt|gehört|braucht|dauert|dauerte|enthält|besteht|spielt|stammt|fließt|"
                     r"not .{1,40} but|nicht .{1,40} sondern)\b|=", re.I)
_SKIP_START = re.compile(r"^(?:thanks|thank you|problem|worries|idea|need|way|mind|more|one|danke|problem|ahnung|sorge|wieder|mehr|"
                         r"can|could|would|will you|please|kannst|könntest|würdest|bitte)\b", re.I)
_MOOD = re.compile(r"\b(?:nice|good|great|fine|cool|fun|okay|ok|lovely|beautiful|interesting|funny|sad|love|like|sure|schön\w*|gut\w*|toll\w*|nett\w*|super|prima|egal|interessant\w*|lustig\w*|traurig\w*|nötig|necessary|enough|genug|wetter|weather)\b", re.I)
_POINTS = re.compile(r"^(?:it|it's|that|that's|this|there|these|those|das|es|dies\w*|da|so|er|sie|he|she|they)\b", re.I)


def enabled(core):
    return core.setting(SETTING_ON, '1') == '1'


def set_enabled(core, value):
    if type(value) is not bool:
        raise ValueError('Choose on or off.')
    core.put_setting(SETTING_ON, '1' if value else '0')


def _order_that_holds(message):
    """An order in the middle of which stands "always" or "never", or that ends with "from now on". The word has to come early:
    "Write a story about a girl who never sleeps" asks for a story."""
    if _ADDRESS_ME.match(message):
        return True
    if not (_YOU_SHALL.match(message) or _ORDER.match(message) or re.match(r"(?:nenne?|duze?|sieze?|antworten)\b", message, re.I)):
        return False
    m = _HOLDS.search(message)
    return bool(m and len(message[:m.start()].split()) <= 4 or _HOLDS_END.search(message) and len(message.split()) >= 4)


def as_rule(text):
    """An order to her that holds from now on, as the owner said it, or None. "Du sollst mich duzen" is one, "Always wanted to see Paris" is not."""
    message = ' '.join(str(text).split())
    if '?' in message or not 8 <= len(message) <= MAX_MESSAGE or _SAYING.search(message):
        return None
    m = _PLEASE.match(message)
    if m:
        rest = m.group(1).strip()
        return message if len(rest) >= 8 and len(rest.split()) >= 2 else None
    m = _FROM_NOW.match(message)
    if m:
        rest = m.group(1).strip()
        if len(rest) < 8 or len(rest.split()) < 2 or re.match(r"(?:thanks|thank you|danke)\b", rest, re.I):
            return None
        return message if _TOLD.match(rest) or _ORDER.match(rest) or not _NOT_AN_ORDER.match(rest) else None
    m = _ALWAYS.match(message)
    if m:
        rest = re.sub(r"^(?:wieder|again)\s+", '', m.group(1).strip(), flags=re.I)
        if len(rest) < 8 or len(rest.split()) < 2 or _SKIP_START.match(rest):
            return None
        return message if _ORDER.match(rest) or len(rest.split()) <= 12 and _INFINITIVE.search(rest.rstrip('.!')) and not _SUBJECT_ME.search(rest) else None
    return message if len(message) <= 240 and _order_that_holds(message) else None


def detect(text):
    """('correction'|'rule', lesson text) when the owner's message teaches something, else None."""
    if not isinstance(text, str):
        return None
    message = ' '.join(text.replace('’', "'").split())
    if not 8 <= len(message) <= MAX_MESSAGE or message.endswith('?'):
        return None
    if remember._SECRET.search(message) or remember._SENSITIVE.search(message) or remember._DIGITS.search(message):
        return None
    if re.search(r'https?://|\S+@\S+', message):
        return None
    rule = as_rule(message)
    if rule or _FROM_NOW.match(message) or _PLEASE.match(message) or _ALWAYS.match(message):
        return ('rule', rule) if rule else None
    sure = _WRONG.match(message)
    m = sure or _NO.match(message)
    if not m:
        return None
    rest = m.group(1).strip()
    if not sure:
        inner = _WRONG.match(rest)           # "No, that is wrong, the capital is Canberra"
        if inner:
            sure, rest = inner, inner.group(1).strip()
    if len(rest) < 12 or len(rest.split()) < 3 or _SKIP_START.match(rest) or '?' in rest or not _STATES.search(rest):
        return None
    if not sure:
        # The owner speaks about themselves (an answer, or a fact that native_remember keeps), about a mood or about this moment.
        if _SUBJECT_ME.search(' '.join(rest.split()[:4])) or _MOOD.search(rest) or phrases.passing(rest):
            return None
        # "No, it is …" says nothing on its own, unless a number or a name stands in it.
        if _POINTS.match(rest) and not re.search(r"\d|(?<=\s)[A-ZÄÖÜ][a-zäöüß]{2,}", rest):
            return None
    return 'correction', rest[0].upper() + rest[1:]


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
    # A full list gives up its oldest correction first; a standing rule goes only when nothing else is left.
    while len(items) > MAX:
        gone = next((x for x in items if x.get('kind') != 'rule'), items[0])
        items = [x for x in items if x is not gone]
    core.put_setting(SETTING, base64.b64encode(core.seal_text(json.dumps(items, ensure_ascii=False))).decode('ascii') if items else '')


def _key(text):
    return ' '.join(text.casefold().split()).rstrip('.!')


def _add(core, kind, lesson, about=''):
    items = _load(core)
    if any(_key(x['text']) == _key(lesson) for x in items):
        return []
    ident = max([x['id'] for x in items] + [0]) + 1
    items.append({'id': ident, 'kind': kind, 'text': lesson[:MAX_MESSAGE], 'about': about, 'created': time.strftime('%Y-%m-%d'), 'used': 0})
    _save(core, items)
    return [{'id': ident, 'kind': kind, 'text': lesson[:200]}]


def teach(core, text):
    """The owner asked her to remember an order to her ("Merk dir, dass du mich duzen sollst"): it becomes a standing rule. [] when it is none."""
    rule = as_rule(text) if enabled(core) else None
    if not rule or remember._SECRET.search(rule):
        return []
    return _add(core, 'rule', rule) or [{'id': 0, 'kind': 'rule', 'text': rule[:200]}]


def capture(core, text, previous='', answer=''):
    """Keep what the owner's message teaches. Returns [{'id','kind','text'}] for the notice with undo.
    previous: the owner's message before, answer: what she answered to it. A "No, …" that belongs to neither is no correction."""
    if not enabled(core):
        return []
    found = detect(text)
    if not found:
        return []
    kind, lesson = found
    about = ''
    if kind == 'correction':
        previous = ' '.join(previous.split()) if isinstance(previous, str) else ''
        answer = answer.strip() if isinstance(answer, str) else ''
        if not _WRONG.match(' '.join(text.split())):
            if answer.endswith('?') and not re.search(r"\b(?:sondern|but)\b", lesson, re.I):
                return []                    # she asked, the owner answered
            if (previous or answer) and not phrases.stems(lesson) & phrases.stems(previous + ' ' + answer):
                return []
        about = previous[:160]
        if remember._SECRET.search(about) or remember._SENSITIVE.search(about) or remember._DIGITS.search(about):
            about = ''
    return _add(core, kind, lesson, about)


RULE_CHARS = 1400    # room for the standing rules in one message, about 25 rules of ordinary length


def _rules(items, want):
    """All standing rules, as long as they fit: first those that share words with the message, then the newest."""
    rules = [x for x in reversed(items) if x.get('kind') == 'rule']
    order = sorted(range(len(rules)), key=lambda i: (-len(want & phrases.stems(rules[i]['text'])), i))
    picked, used = set(), 0
    for i in order:
        size = len(rules[i]['text']) + 33
        if used + size <= RULE_CHARS:
            picked.add(i)
            used += size
    return [rules[i] for i in range(len(rules)) if i in picked]


def context(core, query, corrections=3, chars=700):
    """The lessons that fit this message, for the local model only. Counts each use, so the owner sees what works."""
    if not enabled(core) or not isinstance(query, str) or not query.strip():
        return ''
    items = _load(core)
    if not items:
        return ''
    want = phrases.stems(query)
    need = 1 if len(want) <= 3 else 2
    picked = _rules(items, want)
    lines = ['- Standing rule from the owner: ' + x['text'] for x in picked]
    ids = {x['id'] for x in picked}
    scored = []
    for x in items:
        if x.get('kind') != 'correction':
            continue
        score = len(want & phrases.stems(x['text'] + ' ' + str(x.get('about', ''))))
        if score >= need:
            scored.append((score, x['id'], x))
    used = 0
    for _, _, x in sorted(scored, key=lambda s: (-s[0], -s[1]))[:corrections]:
        line = '- The owner corrected you' + (' (after the question "' + x['about'] + '")' if x.get('about') else '') + ': ' + x['text']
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
        rules = [x for x in items if x.get('kind') == 'rule']
        if len(_rules(items, set())) < len(rules):
            text += ('\n\nNicht alle Regeln passen in jede Antwort. Ich nehme zuerst die, die zum Thema passen, dann die neuesten.' if de
                     else '\n\nNot every rule fits into every answer. I take the ones that fit the subject first, then the newest.')
    if not on:
        text = ('Lernen ist aus. Ich behalte nichts Neues und benutze das Gelernte nicht.\n\n' if de else 'Learning is off. I keep nothing new and do not use what I learned.\n\n') + text
    return {'on': on, 'count': len(items), 'text': text,
            'items': [{'id': x['id'], 'kind': x.get('kind', ''), 'text': x['text'], 'created': str(x.get('created', '')), 'used': int(x.get('used') or 0)} for x in reversed(items)]}


def forget(core, ident=None, everything=False):
    items = _load(core)
    if everything:
        _save(core, [])
        return {'forgotten': len(items)}
    if type(ident) is not int or not any(x['id'] == ident for x in items):
        raise ValueError('Unknown lesson.')
    _save(core, [x for x in items if x['id'] != ident])
    return {'forgotten': 1}
