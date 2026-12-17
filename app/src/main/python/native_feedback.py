"""Update 31: learning from the owner's feedback and from earlier conversations.

- Every GENESIS answer can be rated (thumbs up / down) with an optional fixed reason. Ratings hold no
  free text, so they need no sealing; they disappear together with their chat turn.
- Repeated feedback turns into short style guidance for the local model ("keep answers short").
  Only the most recent ratings count, so GENESIS adapts when the owner's taste changes.
- An answer marked "wrong" is excluded from later automatic context, like an owner correction.
- Related earlier conversations: when a new question clearly matches turns of another conversation,
  a short excerpt is offered to the local model as reference data (never as instructions).
Nothing here trains model weights or uses the network.
"""
import json
import re

TABLE = 'answer_feedback31'
SETTING_RECALL = 'recall_conversations31'
WINDOW = 60            # ratings that shape the style guidance
DOWN = ('wrong', 'too_long', 'too_short', 'unclear', 'language', 'off_topic', 'other')
UP = ('good',)
WRONG_MARK = 'You marked this answer as wrong; it is no longer used as context.'

# Style guidance from repeated feedback: (reason, minimum count, guidance).
_RULES = (
    ('too_long', 2, 'Keep answers short and to the point.'),
    ('too_short', 2, 'Give complete, detailed answers.'),
    ('unclear', 2, 'Explain step by step in simple words.'),
    ('language', 2, 'Always answer in the language the owner writes in.'),
    ('off_topic', 2, 'Answer exactly what was asked before adding anything else.'),
    ('wrong', 3, 'Be careful with facts and say clearly when you are not sure.'),
)
LABELS = {
    'wrong': ('Wrong', 'Falsch'), 'too_long': ('Too long', 'Zu lang'), 'too_short': ('Too short', 'Zu kurz'),
    'unclear': ('Unclear', 'Unverständlich'), 'language': ('Wrong language', 'Falsche Sprache'),
    'off_topic': ('Missed the question', 'Frage verfehlt'), 'other': ('Something else', 'Etwas anderes'),
    'good': ('Good answer', 'Gute Antwort'),
}
_GUIDANCE_DE = {
    'Keep answers short and to the point.': 'Kurze, präzise Antworten.',
    'Give complete, detailed answers.': 'Vollständige, ausführliche Antworten.',
    'Explain step by step in simple words.': 'Schritt für Schritt in einfachen Worten erklären.',
    'Always answer in the language the owner writes in.': 'Immer in der Sprache des Besitzers antworten.',
    'Answer exactly what was asked before adding anything else.': 'Zuerst genau die Frage beantworten.',
    'Be careful with facts and say clearly when you are not sure.': 'Vorsichtig mit Fakten; Unsicherheit offen sagen.',
}


def ensure(c):
    c.execute('CREATE TABLE IF NOT EXISTS ' + TABLE + '(turn_id INTEGER PRIMARY KEY,rating INTEGER NOT NULL,'
              'reason TEXT NOT NULL DEFAULT \'\',created TEXT DEFAULT CURRENT_TIMESTAMP)')
    c.execute('CREATE TRIGGER IF NOT EXISTS answer_feedback31_unmap AFTER DELETE ON history '
              'BEGIN DELETE FROM ' + TABLE + ' WHERE turn_id=OLD.id; END')


def rate(core, turn_id, rating, reason=''):
    """Save (rating 1 / -1) or remove (rating 0) the owner's feedback for one chat answer."""
    if type(turn_id) is not int or turn_id < 1:
        raise ValueError('Invalid answer.')
    if type(rating) is not int or rating not in (-1, 0, 1):
        raise ValueError('Invalid rating.')
    reason = reason or ('good' if rating == 1 else 'other' if rating == -1 else '')
    if rating == 1 and reason not in UP or rating == -1 and reason not in DOWN or rating == 0 and reason:
        raise ValueError('Invalid feedback reason.')
    with core.db() as c:
        c.execute('BEGIN IMMEDIATE')
        ensure(c)
        row = c.execute("SELECT mode FROM history WHERE id=?", (turn_id,)).fetchone()
        if not row or row[0] != 'chat':
            raise ValueError('Only GENESIS chat answers can be rated.')
        if rating == 0:
            c.execute('DELETE FROM ' + TABLE + ' WHERE turn_id=?', (turn_id,))
        else:
            c.execute('INSERT OR REPLACE INTO ' + TABLE + '(turn_id,rating,reason) VALUES(?,?,?)', (turn_id, rating, reason))
        _mark_wrong(core, c, turn_id, reason == 'wrong')
    return {'id': turn_id, 'rating': rating, 'reason': reason}


def _mark_wrong(core, c, turn_id, wrong):
    row = c.execute('SELECT body FROM turn_provenance210 WHERE turn_id=?', (turn_id,)).fetchone()
    try:
        meta = json.loads(row[0]) if row else None
    except (TypeError, ValueError):
        meta = None
    if wrong:
        meta = meta if isinstance(meta, dict) else core.response_meta210('unknown')
        if not meta.get('native_problem'):
            meta['native_problem'] = WRONG_MARK
            core.save_meta210(c, turn_id, meta)
    elif isinstance(meta, dict) and meta.get('native_problem') == WRONG_MARK:
        meta.pop('native_problem', None)
        core.save_meta210(c, turn_id, meta)


def ratings(core, ids):
    """{turn_id: {'rating','reason'}} for the given turns."""
    ids = [i for i in ids if type(i) is int and i > 0][:200]
    if not ids:
        return {}
    with core.db() as c:
        ensure(c)
        q = 'SELECT turn_id,rating,reason FROM ' + TABLE + ' WHERE turn_id IN (' + ','.join('?' * len(ids)) + ')'
        return {t: {'rating': r, 'reason': s} for t, r, s in c.execute(q, ids)}


def _recent(core):
    with core.db() as c:
        ensure(c)
        return c.execute('SELECT rating,reason FROM ' + TABLE + ' ORDER BY created DESC, turn_id DESC LIMIT ?', (WINDOW,)).fetchall()


def guidance(core):
    """Learned style rules, strongest evidence first; empty when the feedback is mixed or thin."""
    counts = {}
    for _, reason in _recent(core):
        counts[reason] = counts.get(reason, 0) + 1
    out = []
    for reason, minimum, text in _RULES:
        n = counts.get(reason, 0)
        opposite = {'too_long': 'too_short', 'too_short': 'too_long'}.get(reason)
        if opposite:
            n -= counts.get(opposite, 0)
        if n >= minimum:
            out.append((n, text))
    return [t for _, t in sorted(out, key=lambda x: -x[0])][:4]


def style_context(core):
    rules = guidance(core)
    return '\n'.join('- ' + r for r in rules)


def summary(core, language='de'):
    rows = _recent(core)
    up = sum(1 for r, _ in rows if r > 0)
    down = sum(1 for r, _ in rows if r < 0)
    rules = guidance(core)
    de = language == 'de'
    if not rows:
        text = ('Noch keine Bewertungen. Tippe unter einer Antwort auf 👍 oder 👎 – GENESIS lernt daraus, wie du Antworten magst.'
                if de else 'No ratings yet. Tap 👍 or 👎 below an answer – GENESIS learns how you like answers.')
    else:
        head = (f'Letzte {len(rows)} Bewertungen: 👍 {up} · 👎 {down}' if de else f'Last {len(rows)} ratings: 👍 {up} · 👎 {down}')
        if rules:
            learned = [(_GUIDANCE_DE.get(r, r) if de else r) for r in rules]
            text = head + '\n' + ('Gelernt:' if de else 'Learned:') + '\n' + '\n'.join('• ' + r for r in learned)
        else:
            text = head + '\n' + ('Noch keine eindeutige Vorliebe erkannt.' if de else 'No clear preference yet.')
    return {'up': up, 'down': down, 'rules': rules, 'text': text}


def reset(core):
    with core.db() as c:
        c.execute('BEGIN IMMEDIATE')
        ensure(c)
        for (turn_id,) in c.execute('SELECT turn_id FROM ' + TABLE + " WHERE reason='wrong'").fetchall():
            _mark_wrong(core, c, turn_id, False)
        c.execute('DELETE FROM ' + TABLE)


# ---------------------------------------------------------------- related earlier conversations
_STOP = set('''about after again also because been before being could does doing done each from have here
into just like make many more most much need only other over same should some such than that their them
then there these they this those through very want what when where which while will with would your
aber alle allem allen aller alles also andere anderen auch bitte dann damit dass deine deinem deinen
deiner denn diese diesem diesen dieser dieses doch eine einem einen einer eines etwas habe haben hast
hatte heute immer jetzt kann kannst keine mache machen mehr meine meinem meinen meiner mich mir mit
nach nicht noch oder ohne schon sehr sein seine sich sind soll sollte über unser unsere viel vom von
wann warum was weil welche wenn werden wieder wird wie wir zum zur genesis'''.split())
_WORD = re.compile(r"[0-9A-Za-zÄÖÜäöüß]{4,}")


def recall_enabled(core):
    return core.setting(SETTING_RECALL, '1') == '1'


def set_recall(core, value):
    if type(value) is not bool:
        raise ValueError('Choose on or off.')
    core.put_setting(SETTING_RECALL, '1' if value else '0')


def _words(text):
    return {w.casefold() for w in _WORD.findall(text or '') if w.casefold() not in _STOP}


def related(core, query, limit=2, scan=400, chars=900):
    """Short excerpts of matching turns from OTHER conversations, newest first. Reference data only."""
    if not recall_enabled(core) or not isinstance(query, str):
        return ''
    want = _words(query)
    if len(want) < 2:
        return ''
    need = 2 if len(want) <= 4 else 3
    active = core.setting('active_conversation', '')
    active = int(active) if active.isdigit() else 0
    hits = []
    with core.db() as c:
        ensure(c)
        rows = c.execute(
            "SELECT h.id,h.prompt,h.answer,h.created,t.conv,v.title,p.body,f.reason FROM history h "
            "JOIN chat_turns t ON t.turn_id=h.id LEFT JOIN conversations v ON v.id=t.conv "
            "LEFT JOIN turn_provenance210 p ON p.turn_id=h.id LEFT JOIN " + TABLE + " f ON f.turn_id=h.id "
            "WHERE h.mode='chat' AND t.conv<>? ORDER BY h.id DESC LIMIT ?", (active, int(scan))).fetchall()
    for ident, q, a, created, conv, title, meta, reason in rows:
        if not isinstance(q, str) or not isinstance(a, str) or reason == 'wrong':
            continue
        try:
            if meta and json.loads(meta).get('native_problem'):
                continue
        except (TypeError, ValueError, AttributeError):
            continue
        if core.MEMORY_PRIVATE.search(q) or core.MEMORY_PRIVATE.search(a):
            continue
        score = len(want & _words(q))
        if score >= need:
            hits.append((score, ident, q, a, created, title))
    hits.sort(key=lambda h: (-h[0], -h[1]))
    lines, used, seen = [], 0, set()
    for score, ident, q, a, created, title in hits:
        if len(lines) >= limit or title in seen:
            continue
        line = ('- ' + str(created or '')[:10] + ' · "' + ' '.join(str(title or '…').split())[:60] + '": owner asked "'
                + ' '.join(q.split())[:160] + '" · GENESIS answered "' + ' '.join(a.split())[:260] + '"')
        if used + len(line) > chars:
            break
        seen.add(title)
        lines.append(line)
        used += len(line) + 1
    return '\n'.join(lines)
