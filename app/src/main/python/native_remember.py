"""Automatic remembering (Update 30).

GENESIS keeps stable facts and preferences that the owner states about themselves in chat, for
example "My name is Alex" or "Ich mag kurze Antworten". Rules:
- Only the owner's own message, never model answers, web pages, documents or tool output.
- Only first-person statements of a stable fact or preference; no questions, wishes or hypotheticals.
- Never secrets (passwords, keys, account numbers) and never sensitive categories (health, religion,
  politics, sexuality); those need an explicit "Remember that …".
- Stored as an encrypted owner note marked "automatic"; every save is shown to the owner with a
  one-tap undo, and the feature can be switched off.
"""
import json
import re

SETTING = 'auto_remember30'
IDS = 'auto_remember30_ids'   # note ids only; the notes themselves stay encrypted in the vault
MAX_IDS = 60
_FACT = re.compile(r'''^(?:
    my\ name\ is | call\ me | i\ live\ in | i'?m\ from | i\ am\ from | i\ work\ (?:as|at|for|in) |
    my\ (?:job|profession|birthday|wife|husband|partner|son|daughter|dog|cat|hometown|native\ language)\ (?:is|was) |
    i\ was\ born | i\ speak | my\ favou?rite\ [a-z]+(?:\ [a-z]+)?\ (?:is|are) |
    i\ (?:really\ )?(?:prefer|like|love|enjoy|dislike|hate)\ | i\ don'?t\ like\ |
    ich\ heiße | nenn\ mich | ich\ wohne\ in | ich\ lebe\ in | ich\ komme\ aus | ich\ arbeite\ (?:als|bei|in|für) |
    mein\ (?:beruf|job|geburtstag|mann|partner|sohn|hund|kater|heimatort)\ (?:ist|war) |
    meine\ (?:frau|partnerin|tochter|katze|muttersprache)\ (?:ist|war) | ich\ bin\ (?:am\ .+\ )?geboren |
    ich\ spreche | mein(?:e)?\ lieblings[a-zäöüß]+\ (?:ist|sind) |
    ich\ (?:bevorzuge|mag|liebe|hasse)\ | ich\ mag\ kein
)''', re.I | re.X)
_NOT = re.compile(r'\b(?:if|would|could|maybe|perhaps|wish|wenn|falls|würde|könnte|vielleicht|wünschte)\b', re.I)
_SECRET = re.compile(r'\b(?:pass(?:wort|word|phrase)|pin|tan|token|api[ -]?(?:key|schlüssel)|secret|geheim|iban|bic|kontonummer|account number|credit card|kreditkarte|ssn|social security|steuer-?id|ausweis)\b', re.I)
_SENSITIVE = re.compile(r'\b(?:krank\w*|diagnos\w*|allergi\w*|medikament\w*|medication|illness|disease|depress\w*|therap\w*|pregnan\w*|schwanger\w*|religio\w*|glaube\w*|church|kirche|politi\w*|partei\w*|party member|vote[ds]?|wähle\w*|sexual\w*|sexuell\w*|gay|lesbian|schwul|lesbisch|bisexual\w*|transgender|ethnic\w*|rasse|gewerkschaft|union member)\b', re.I)
_DIGITS = re.compile(r'\d[\d \-]{7,}\d')   # long digit runs: phone, card or account numbers


def enabled(core):
    return core.setting(SETTING, '1') == '1'


def set_enabled(core, value):
    if type(value) is not bool:
        raise ValueError('Choose on or off.')
    core.put_setting(SETTING, '1' if value else '0')


def statements(text):
    """Sentences of an owner message that state a stable fact or preference about the owner."""
    if not isinstance(text, str) or len(text) > 1200 or '\n' in text.strip() and len(text.splitlines()) > 6:
        return []
    out = []
    for raw in re.split(r'(?<=[.!;])\s+|\n+', text.strip()):
        s = raw.strip().rstrip('.!;').strip()
        if not 8 <= len(s) <= 200 or '?' in s or not _FACT.match(s):
            continue
        if _NOT.search(s) or _SECRET.search(s) or _SENSITIVE.search(s) or _DIGITS.search(s):
            continue
        out.append(s[0].upper() + s[1:] + '.')
    return out[:3]


def _ids(core):
    try:
        value = json.loads(core.setting(IDS, '[]'))
    except ValueError:
        return []
    return [i for i in value if type(i) is int and i > 0][-MAX_IDS:] if isinstance(value, list) else []


def _put_ids(core, ids):
    core.put_setting(IDS, json.dumps(ids[-MAX_IDS:]))


def capture(core, text):
    """Save new statements as automatic owner notes. Returns [{'id','text'}] for the undo notice."""
    if not enabled(core):
        return []
    saved = []
    for s in statements(text):
        body = 'Owner said: ' + s
        with core.db() as c:
            c.execute('BEGIN IMMEDIATE')
            key = ' '.join(body.casefold().split())
            if any(' '.join(b.casefold().split()) == key for (_, b) in c.execute('SELECT id,body FROM notes')):
                continue
            ident = c.execute('INSERT INTO notes(body) VALUES(?)', (core.compact_text(body),)).lastrowid
            core.set_note_origin(c, ident, 'owner', auto=True)
        saved.append({'id': ident, 'text': s})
    if saved:
        _put_ids(core, [i for i in _ids(core) if i not in {x['id'] for x in saved}] + [x['id'] for x in saved])
    return saved


def _auto_detail(core, ident):
    try:
        detail = core.note_detail(ident)
    except ValueError:
        return None
    origin = detail.get('origin') or {}
    return detail if origin.get('kind') == 'owner' and origin.get('auto') is True else None


def undo(core, ident):
    """Delete a note only if GENESIS saved it automatically and the owner has not edited it since."""
    if type(ident) is not int or ident < 1:
        raise ValueError('Invalid note.')
    detail = _auto_detail(core, ident)
    if detail is None:
        raise ValueError('Only automatically remembered notes can be undone here.')
    if detail['origin'].get('edited'):
        raise ValueError('You edited this note; delete it from the memory list instead.')
    core.edit_note(ident, '', detail['revision'], delete=True)
    _put_ids(core, [i for i in _ids(core) if i != ident])
    return {'answer': 'Forgotten: ' + detail['text'].removeprefix('Owner said: '), 'origin': 'GENESIS automatic memory'}


def profile(core, limit=12, chars=1200):
    """Unedited automatic facts, newest first, for the local model only (never sent online)."""
    rows, used = [], 0
    for ident in reversed(_ids(core)):
        detail = _auto_detail(core, ident)
        if detail is None:
            continue
        if detail['origin'].get('edited') or len(rows) >= limit:
            continue
        line = '- ' + ' '.join(detail['text'].removeprefix('Owner said: ').split())
        if used + len(line) + 1 > chars:
            continue
        rows.append(line)
        used += len(line) + 1
    return '\n'.join(rows)
