"""What she keeps about her owner (Update 30, rebuilt in Update 78).

Two ways lead into her memory:
- a wish: "Merk dir bitte, dass …", "Remember that …". It is kept at once, in the owner's words.
- a plain statement about the owner's own life: "Ich heiße Alex", "Meine Frau heißt Anna", "I prefer short answers".

Rules that stay:
- Only the owner's own message, never model answers, web pages, documents or tool output.
- Never secrets (passwords, keys, account numbers). Sensitive subjects (health, religion, politics, sexuality) only when the owner asks for it.
- Stored as encrypted owner notes. Everything kept is shown with a one-tap undo; the automatic part can be switched off.
- The picture of the owner goes to the model on this phone only, never online.

Name, home, birthday, work, family and pets are pinned: they are never pushed out by newer, less important facts.
"""
import json
import re
import time

import native_phrases as phrases

SETTING = 'auto_remember30'
IDS = 'auto_remember30_ids'     # note ids only; the notes themselves stay encrypted in the vault
PINS = 'remember78_pins'        # [[place, note id], …], for example ["name", 12]; no text
MAX_IDS = 60
MAX_PINS = 60
SEVERAL = 3                     # two sons, three cats: so many notes may fill the same place of a relation
SAID = 'Owner said: '
_SECRET, _SENSITIVE, _DIGITS = phrases.SECRET, phrases.SENSITIVE, phrases.DIGITS     # also used by native_lessons
_KEY = re.compile(r'(?i)\b(?:gsk_|ghp_|github_pat_|sk-)[A-Za-z0-9_-]{10,}')
_fresh = {}                     # notes kept in this session by a wish: id -> text, so the undo works for them too
_ORDER = ('name', 'partner', 'home', 'birthday', 'age', 'work', 'status', 'child', 'son', 'daughter', 'mother', 'father', 'brother', 'sister', 'diet', 'dog', 'cat', 'origin', 'car')


def enabled(core):
    return core.setting(SETTING, '1') == '1'


def set_enabled(core, value):
    if type(value) is not bool:
        raise ValueError('Choose on or off.')
    core.put_setting(SETTING, '1' if value else '0')


def statements(text):
    """Sentences of an owner message that state a lasting fact or preference about the owner."""
    return [sentence for _, sentence in phrases.facts(text)]


def private(core, text):
    return bool(core.MEMORY_PRIVATE.search(text) or _KEY.search(text))


# ---- note ids and pinned places --------------------------------------------------------------------------------------
def _ids(core):
    try:
        value = json.loads(core.setting(IDS, '[]'))
    except ValueError:
        return []
    return [i for i in value if type(i) is int and i > 0][-MAX_IDS:] if isinstance(value, list) else []


def _put_ids(core, ids):
    core.put_setting(IDS, json.dumps(ids[-MAX_IDS:]))


def _pins(core):
    raw = core.setting(PINS, '')
    if not raw:
        return _rebuild_pins(core)
    try:
        value = json.loads(raw)
    except ValueError:
        return []
    return [[str(p[0]), p[1]] for p in value if isinstance(p, list) and len(p) == 2 and type(p[1]) is int and p[1] > 0] if isinstance(value, list) else []


def _with_pin(pins, places, ident):
    """The newest note fills a place; a relation of which there can be several keeps the last three."""
    for place in places:
        if not phrases.pinned(place):
            continue
        same = [p for p in pins if p[0] == place and p[1] != ident]
        several = ':' in place and not place.startswith('partner')
        gone = same if not several else same[:max(0, len(same) - (SEVERAL - 1))]
        pins = [p for p in pins if p not in gone and p != [place, ident]] + [[place, ident]]
    return pins[-MAX_PINS:]


def _pin(core, places, ident):
    pins = _pins(core)
    after = _with_pin(pins, places, ident)
    if after != pins:
        core.put_setting(PINS, json.dumps(after))


def _unpin(core, ident):
    pins = _pins(core)
    if any(p[1] == ident for p in pins):
        core.put_setting(PINS, json.dumps([p for p in pins if p[1] != ident]))


def _rebuild_pins(core):
    """Once, for notes from before Update 78: the owner's notes in the order they were written."""
    pins = []
    for detail in sorted(owner_notes(core), key=lambda d: d['id']):
        text = detail['text']
        if text.startswith(SAID) or len(text) <= 300:
            pins = _with_pin(pins, phrases.slots(text.removeprefix(SAID)), detail['id'])
    core.put_setting(PINS, json.dumps(pins))
    return pins


def owner_notes(core, only=None):
    """[{'id','text','created','auto','edited'}] of the owner's own notes, newest first. `only`: just these ids."""
    ids = sorted(set(core.note_ids_of('owner') if only is None else only), reverse=True)
    out = []
    with core.db() as c:
        c.row_factory = None
        for k in range(0, len(ids), 400):
            part = ids[k:k + 400]
            rows = c.execute('SELECT n.id,CAST(n.body AS BLOB),n.created,p.detail,p.revision FROM notes n JOIN note_provenance p ON p.note_id=n.id WHERE n.id IN ('
                             + ','.join('?' * len(part)) + ') ORDER BY n.id DESC', part)
            for ident, raw, created, detail, revision in rows:
                origin = json.loads(core.unpack_text(detail))
                if origin.get('kind') != 'owner':
                    continue
                text = core.unpack_text(raw)
                text = text.decode('utf-8') if isinstance(text, bytes) else str(text)
                out.append({'id': ident, 'text': text, 'created': str(created or ''), 'auto': origin.get('auto') is True, 'clause': origin.get('clause') is True, 'edited': core.note_revision(raw) != revision})
    return out


# ---- keeping -----------------------------------------------------------------------------------------------------------
def keep(core, note, clause=False):
    """The owner asked for it: kept word for word. Returns {'id','text','new'}. clause: a German half sentence, shown as "dass …"."""
    if private(core, note):
        raise ValueError('Do not store secrets in conversational memory.')
    with core.db() as c:
        last = c.execute('SELECT COALESCE(MAX(id),0) FROM notes').fetchone()[0]
    ident = core.save_memory_text(note, origin='owner', **({'clause': True} if clause else {}))
    new = ident > last
    if new:
        _fresh[ident] = note.strip()
        while len(_fresh) > 60:
            del _fresh[next(iter(_fresh))]
    _pin(core, phrases.slots(note), ident)
    return {'id': ident, 'text': note, 'new': new}


def place(core, ident, note):
    """A note the owner wrote on the Memory page may fill a pinned place too."""
    if len(note) <= 300 and not private(core, note):
        _pin(core, phrases.slots(note), ident)


def capture(core, text):
    """Save new statements as automatic owner notes. Returns [{'id','text'}] for the undo notice."""
    if not enabled(core):
        return []
    saved = []
    for places, sentence in phrases.facts(text):
        body = SAID + sentence
        with core.db() as c:
            c.execute('BEGIN IMMEDIATE')
            known = core.find_note(c, body, sentence)
            if known is None:
                ident = c.execute('INSERT INTO notes(body) VALUES(?)', (core.compact_text(body),)).lastrowid
                core.set_note_origin(c, ident, 'owner', auto=True)
        if known is not None:
            _pin(core, places, known)       # said again: this is the current one
            continue
        saved.append({'id': ident, 'text': sentence})
        _pin(core, places, ident)
    if saved:
        _put_ids(core, [i for i in _ids(core) if i not in {x['id'] for x in saved}] + [x['id'] for x in saved])
    return saved


def after_chat(core, text):
    """A finished chat message: a wish that no command has kept yet (spoken, or answered online), then plain statements."""
    saved = []
    found = phrases.wish(text)
    if found and found.get('note') and not private(core, found['note']):
        kept = keep(core, found['note'], found.get('clause'))
        if kept['new']:
            saved.append({'id': kept['id'], 'text': shown(found)})
        if not found['rest']:
            return saved
    return saved + capture(core, text)


def shown(found):
    """How a kept wish is shown to the owner."""
    return ('dass ' if found.get('clause') else '') + found['note']


def _auto_detail(core, ident):
    rows = owner_notes(core, [ident])
    return rows[0] if rows and rows[0]['auto'] else None


def undo(core, ident):
    """Take back what was just kept: an automatic note, or a wish of this session. Never a note the owner has edited since."""
    if type(ident) is not int or ident < 1:
        raise ValueError('Invalid note.')
    rows = owner_notes(core, [ident])
    detail = rows[0] if rows and (rows[0]['auto'] or _fresh.get(ident) == rows[0]['text']) else None
    if detail is None:
        raise ValueError('Only automatically remembered notes can be undone here.')
    if detail['edited']:
        raise ValueError('You edited this note; delete it from the memory list instead.')
    remove(core, ident)
    return {'answer': 'Forgotten: ' + detail['text'].removeprefix(SAID), 'origin': 'GENESIS automatic memory'}


def remove(core, ident):
    core.edit_note(ident, '', delete=True)
    _put_ids(core, [i for i in _ids(core) if i != ident])
    _unpin(core, ident)
    _fresh.pop(ident, None)


# ---- the picture of the owner, for the model on this phone --------------------------------------------------------------
def _rank(place):
    head = place.split(':')[0]
    return (_ORDER.index(head) if head in _ORDER else len(_ORDER), place)


def profile_rows(core, limit=24, chars=1200):
    """[(note id, line)], newest first. Pinned places are chosen first, then the newest other facts, as long as they fit."""
    pins = _pins(core)
    wanted = [p[1] for p in sorted(pins, key=lambda p: (_rank(p[0]), -p[1]))]
    auto = enabled(core)
    if auto:
        wanted += list(reversed(_ids(core)))
    wanted = list(dict.fromkeys(wanted))
    if not wanted:
        return []
    details = {d['id']: d for d in owner_notes(core, wanted)}
    rows, used, seen = [], 0, set()
    for ident in wanted:
        detail = details.get(ident)
        if detail is None or detail['edited'] or detail['auto'] and not auto or len(rows) >= limit:
            continue
        line = '- ' + ' '.join(detail['text'].removeprefix(SAID).split())
        key = line.casefold().rstrip('.')
        if len(line) > 260 or used + len(line) + 1 > chars or key in seen:
            continue
        seen.add(key)
        rows.append((ident, line))
        used += len(line) + 1
    return sorted(rows, key=lambda r: -r[0])


def profile(core, limit=24, chars=1200):
    """Unedited facts about the owner, newest first, for the local model only (never sent online)."""
    rows = profile_rows(core, limit, chars)
    return '\n'.join([line for _, line in rows] + (['(Newest first. If two of these facts disagree, the newer one counts.)'] if len(rows) > 1 else []))


# ---- what she keeps, shown and deleted by its owner ------------------------------------------------------------------------
def _said(detail):
    return shown({'note': ' '.join(detail['text'].removeprefix(SAID).split()), 'clause': detail['clause'] and not detail['edited']})


def _line(detail):
    text = _said(detail)
    return '#' + str(detail['id']) + ' · ' + (text if len(text) <= 160 else text[:157].rstrip() + '…')


def overview(core, language='en', limit=25):
    """Answer to "What do you know about me?". Only what is really stored, with the numbers for deleting."""
    german = language == 'de'
    notes = owner_notes(core)
    if not notes:
        return ('Ich habe mir noch nichts über dich gemerkt. Sag zum Beispiel: „Merk dir, dass mein Hund Rex heißt.“' if german
                else 'I have not remembered anything about you yet. Say for example: "Remember that my dog is called Rex."')
    first = [i for i, _ in profile_rows(core, limit)]
    order = sorted(notes, key=lambda d: (d['id'] not in first, first.index(d['id']) if d['id'] in first else -d['id']))
    lines = [_line(d) for d in order[:limit]]
    more = len(notes) - len(lines)
    head = ('Das habe ich mir über dich und für dich gemerkt (%d %s, verschlüsselt auf diesem Handy):' % (len(notes), 'Notiz' if len(notes) == 1 else 'Notizen') if german
            else 'This is what I remember about you and for you (%d %s, encrypted on this phone):' % (len(notes), 'note' if len(notes) == 1 else 'notes'))
    tail = [('… und %d ältere.' if german else '… and %d older ones.') % more] if more > 0 else []
    tail.append('Zum Löschen schreib zum Beispiel: „Vergiss Notiz %d“.' % order[0]['id'] if german else 'To delete one, write for example: "Forget note %d".' % order[0]['id'])
    return '\n'.join([head] + lines + tail)


_all_asked = [float('-inf')]      # when the owner asked to forget everything; the second message must follow within ten minutes


def forget_all(core, sure, language='en'):
    """Everything in the owner's list. Only after a second, clear message: a deleted note cannot come back."""
    german = language == 'de'
    notes = owner_notes(core)
    if not notes:
        return overview(core, language)
    if not sure or time.monotonic() - _all_asked[0] > 600:
        _all_asked[0] = time.monotonic()
        return (('Damit lösche ich %s aus deiner Liste: was du mir aufgetragen hast und was ich mir über dich gemerkt habe. Das lässt sich nicht rückgängig machen. Deine Chats und meine Regeln von dir bleiben.\nWenn du es wirklich willst, schreib: Ja, vergiss alles über mich'
                 % ('die eine Notiz' if len(notes) == 1 else 'alle %d Notizen' % len(notes))) if german
                else ('This deletes %s from your list: what you told me to keep and what I remembered about you. It cannot be undone. Your chats and the rules you gave me stay.\nIf you really want that, write: Yes, forget everything about me'
                      % ('the one note' if len(notes) == 1 else 'all %d notes' % len(notes))))
    _all_asked[0] = float('-inf')
    for detail in notes:
        remove(core, detail['id'])
    return ('Gelöscht: %d Notizen. Ich weiß jetzt nichts mehr über dich aus meinen Notizen.' if german else 'Deleted: %d notes. I no longer know anything about you from my notes.') % len(notes)


def forget(core, wish, language='en'):
    """"Forget note 12" or "Forget that my dog is called Rex". None when nothing fits, so the chat goes on as usual."""
    german = language == 'de'
    if wish.get('all'):
        return forget_all(core, wish['sure'], language)
    if 'id' in wish:
        rows = owner_notes(core, [wish['id']])
        if not rows:
            return ('Unter dieser Nummer habe ich keine Notiz von dir.' if german else 'I have no note of yours with this number.')
        hits = rows
    else:
        want = phrases.stems(wish['about'])
        hits = [d for d in owner_notes(core) if len(want) >= 1 and want <= phrases.stems(d['text'].removeprefix(SAID)) and len(d['text']) <= 400] if want else []
        if not hits:
            return None
        if len(hits) > 1:
            return ('Dazu habe ich mehrere Notizen. Welche soll ich vergessen? Schreib zum Beispiel „Vergiss Notiz %d“.' if german
                    else 'I have several notes about that. Which one should I forget? Write for example "Forget note %d".') % hits[0]['id'] + '\n' + '\n'.join(_line(d) for d in hits[:8])
    text = _said(hits[0])
    remove(core, hits[0]['id'])
    return (('Vergessen: ' if german else 'Forgotten: ') + text[:300]
            + ('\nIn früheren Chats kann es noch stehen. Die kannst du dort löschen.' if german else '\nIt may still stand in earlier chats. You can delete those there.'))


def listing(core, before=0, limit=50):
    """The owner's notes for the Memory page, newest first, a page at a time."""
    if type(before) is not int or before < 0 or type(limit) is not int or not 1 <= limit <= 200:
        raise ValueError('Invalid page.')
    notes = owner_notes(core)
    kept = {p[1] for p in _pins(core)}
    page = [d for d in notes if not before or d['id'] < before][:limit]
    return {'count': len(notes), 'notes': [{'id': d['id'], 'text': shown({'note': d['text'].removeprefix(SAID)[:4000], 'clause': d['clause'] and not d['edited']}), 'created': d['created'], 'auto': d['auto'], 'pinned': d['id'] in kept} for d in page],
            'more': bool(page) and any(d['id'] < page[-1]['id'] for d in notes)}


def change(core, ident, text):
    """The owner corrects a note: the old one goes, the new wording is kept as the owner's own note."""
    if type(ident) is not int or ident < 1 or not owner_notes(core, [ident]):
        raise ValueError('Invalid note.')
    if not isinstance(text, str) or not 1 <= len(text.strip()) <= 4000:
        raise ValueError('Enter 1–4000 characters.')
    kept = keep(core, text.strip())
    if kept['id'] != ident:
        remove(core, ident)
    return kept['id']
