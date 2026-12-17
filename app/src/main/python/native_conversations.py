"""GENESIS Update 31: separate conversations.

Chat turns stay in the existing encrypted ``history`` table. A trigger maps every new chat turn to
the open conversation (``chat_turns``); the core reads only the open conversation (``chat_scope``).
Titles are sealed like other private text. Nothing here touches the network.
"""
import re

EARLIER_TITLE = {'de': 'Frühere Gespräche', 'en': 'Earlier conversations'}
MAX_TITLE = 80


def _title_from(text):
    """Short automatic title from the first message: first line, no markup, at most 6 words."""
    line = ''
    for raw in str(text or '').splitlines():
        if raw.strip():
            line = raw.strip()
            break
    line = re.sub(r'[`*_#>\[\]()]+', ' ', line)
    line = re.sub(r'https?://\S+', '', line)
    words = line.split()
    title = ' '.join(words[:6])
    if len(words) > 6:
        title += ' …'
    return title[:MAX_TITLE] or '…'


def active(core):
    value = core.setting('active_conversation', '')
    return int(value) if value.isdigit() else 0


def _set_active(c, conv):
    c.execute('INSERT OR REPLACE INTO settings(name,value) VALUES(?,?)', ('active_conversation', str(int(conv))))
    c.execute('DELETE FROM conversation_summaries')


def _create(core, c, title=''):
    return c.execute('INSERT INTO conversations(title) VALUES(?)', (core.seal_text(title[:MAX_TITLE]),)).lastrowid


def migrate(core, language='de'):
    """First start of Update 31: turn the single running chat into conversations. Idempotent."""
    with core.db() as c:
        c.execute('BEGIN IMMEDIATE')
        row = c.execute("SELECT value FROM settings WHERE name='active_conversation'").fetchone()
        if row and str(row[0]).isdigit() and int(row[0]) > 0 and c.execute('SELECT 1 FROM conversations WHERE id=?', (int(row[0]),)).fetchone():
            return False
        boundary_row = c.execute("SELECT value FROM settings WHERE name='conversation_boundary'").fetchone()
        boundary = int(boundary_row[0]) if boundary_row and str(boundary_row[0]).isdigit() else 0
        unmapped = "mode IN ('chat','chat_system') AND id NOT IN (SELECT turn_id FROM chat_turns)"
        earlier = c.execute('SELECT count(*) FROM history WHERE ' + unmapped + ' AND id<=?', (boundary,)).fetchone()[0]
        if earlier:
            conv = _create(core, c, EARLIER_TITLE.get(language, EARLIER_TITLE['en']))
            c.execute('INSERT OR IGNORE INTO chat_turns(turn_id,conv) SELECT id,? FROM history WHERE ' + unmapped + ' AND id<=?', (conv, boundary))
            last = c.execute('SELECT max(created) FROM history WHERE id IN (SELECT turn_id FROM chat_turns WHERE conv=?)', (conv,)).fetchone()[0]
            if last:
                c.execute('UPDATE conversations SET updated=?, created=? WHERE id=?', (last, last, conv))
        current = c.execute('SELECT id,prompt FROM history WHERE ' + unmapped + ' AND id>? ORDER BY id LIMIT 1', (boundary,)).fetchone()
        conv = _create(core, c, _title_from(current[1]) if current else '')
        c.execute('INSERT OR IGNORE INTO chat_turns(turn_id,conv) SELECT id,? FROM history WHERE ' + unmapped + ' AND id>?', (conv, boundary))
        _set_active(c, conv)
        return True


def new(core):
    """Opens a fresh, empty conversation. An empty open conversation is reused instead of piling up."""
    with core.db() as c:
        c.execute('BEGIN IMMEDIATE')
        cur = active(core)
        if cur and c.execute('SELECT 1 FROM conversations WHERE id=?', (cur,)).fetchone() and not c.execute('SELECT 1 FROM chat_turns WHERE conv=?', (cur,)).fetchone():
            _set_active(c, cur)
            return cur
        conv = _create(core, c, '')
        _set_active(c, conv)
        boundary = c.execute('SELECT COALESCE(MAX(id),0) FROM history').fetchone()[0]
        c.execute('INSERT OR REPLACE INTO settings(name,value) VALUES(?,?)', ('conversation_boundary', str(boundary)))
        return conv


def listing(core, limit=200):
    """Conversations with at least one turn (and the open one), pinned first, then most recent."""
    cur = active(core)
    out = []
    with core.db() as c:
        rows = c.execute('SELECT v.id,v.title,v.pinned,v.updated,(SELECT count(*) FROM chat_turns t WHERE t.conv=v.id) FROM conversations v '
                         'ORDER BY v.pinned DESC, v.updated DESC, v.id DESC LIMIT ?', (int(limit),)).fetchall()
        for ident, title, pinned, updated, turns in rows:
            if not turns and ident != cur:
                continue
            preview = ''
            if turns:
                last = c.execute('SELECT prompt FROM history WHERE id=(SELECT max(turn_id) FROM chat_turns WHERE conv=?)', (ident,)).fetchone()
                preview = ' '.join(str(last[0] if last else '').split())[:90]
            out.append({'id': ident, 'title': str(title or '')[:MAX_TITLE], 'pinned': bool(pinned), 'updated': updated,
                        'turns': turns, 'active': ident == cur, 'preview': preview})
    return out


def _exists(c, conv):
    return c.execute('SELECT 1 FROM conversations WHERE id=?', (conv,)).fetchone() is not None


def open_conversation(core, conv):
    conv = int(conv)
    with core.db() as c:
        c.execute('BEGIN IMMEDIATE')
        if not _exists(c, conv):
            raise ValueError('Conversation not found.')
        _set_active(c, conv)
    return conv


def rename(core, conv, title):
    title = ' '.join(str(title or '').split())[:MAX_TITLE]
    if not title:
        raise ValueError('Enter a title.')
    with core.db() as c:
        if not _exists(c, int(conv)):
            raise ValueError('Conversation not found.')
        c.execute('UPDATE conversations SET title=? WHERE id=?', (core.seal_text(title), int(conv)))
    return title


def pin(core, conv, pinned):
    with core.db() as c:
        if not _exists(c, int(conv)):
            raise ValueError('Conversation not found.')
        c.execute('UPDATE conversations SET pinned=? WHERE id=?', (1 if pinned else 0, int(conv)))


def delete(core, conv):
    """Deletes a conversation and its turns (artifacts and provenance follow by trigger)."""
    conv = int(conv)
    with core.db() as c:
        c.execute('BEGIN IMMEDIATE')
        if not _exists(c, conv):
            raise ValueError('Conversation not found.')
        c.execute('DELETE FROM history WHERE id IN (SELECT turn_id FROM chat_turns WHERE conv=?)', (conv,))
        c.execute('DELETE FROM chat_turns WHERE conv=?', (conv,))
        c.execute('DELETE FROM conversations WHERE id=?', (conv,))
        was_active = active(core) == conv
    if was_active:
        return new(core)
    return active(core)


def title_if_empty(core, c, text):
    """Gives the open conversation an automatic title from its first message."""
    conv = active(core)
    if not conv:
        return
    row = c.execute('SELECT title FROM conversations WHERE id=?', (conv,)).fetchone()
    if row is not None and not str(row[0] or '').strip():
        c.execute('UPDATE conversations SET title=? WHERE id=?', (core.seal_text(_title_from(text)), conv))
