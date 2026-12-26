"""On-device semantic memory (Update 30).

Vectors come from the owner's local llama.cpp embedding model (computed in Java, never online).
This module only stores and serves them:
- one row per note and embedding model, sealed with the vault key like the notes themselves;
- a row is valid only for the exact note revision it was computed from, so edits re-index;
- rows of deleted notes are removed;
- similarity is computed in Java; Python receives only note ids with scores and then applies the
  same recall rules as keyword search (owner notes only, unedited, no conflicts).
Keyword search stays the fallback whenever no embedding model is installed.
"""
import base64
import math
import re
import struct

MAX_DIM = 4096
MAX_NOTES = 2000          # newest notes indexed; older ones keep keyword search
MAX_TEXT = 1500           # characters per note sent to the embedding model
MAX_HITS = 12
LEAD, LEAD_FROM = 5.5, 100      # Update 78: how far a key fact must stand out from the other notes, and from how many notes on that can be told
_MODEL = re.compile(r'^[0-9a-f]{32}$')
_REV = re.compile(r'^[0-9a-f]{64}$')


def model_id(value):
    if not isinstance(value, str) or not _MODEL.match(value):
        raise ValueError('Invalid embedding model id.')
    return value


def _ensure(c):
    c.execute('CREATE TABLE IF NOT EXISTS note_vectors(note_id INTEGER NOT NULL, model TEXT NOT NULL, '
              'revision TEXT NOT NULL, vec BLOB NOT NULL, PRIMARY KEY(note_id, model))')
    c.execute('CREATE TRIGGER IF NOT EXISTS note_vectors_delete AFTER DELETE ON notes '
              'BEGIN DELETE FROM note_vectors WHERE note_id=OLD.id; END')


def _text(core, raw):
    value = core.unpack_text(raw)
    return value.decode('utf-8', 'replace') if isinstance(value, bytes) else value


def todo(core, model, limit=16):
    """Notes (newest first) that have no vector for this model and revision."""
    model = model_id(model)
    if type(limit) is not int or not 1 <= limit <= 64:
        raise ValueError('Invalid batch size.')
    out, remaining = [], 0
    with core.db() as c:
        c.execute('BEGIN IMMEDIATE')
        _ensure(c)
        c.execute('DELETE FROM note_vectors WHERE note_id NOT IN (SELECT id FROM notes)')
        have = set(c.execute('SELECT note_id,revision FROM note_vectors WHERE model=?', (model,)).fetchall())
        cur = c.execute('SELECT id,CAST(body AS BLOB) FROM notes ORDER BY id DESC LIMIT ?', (MAX_NOTES,))
        cur.row_factory = None
        for ident, raw in cur.fetchall():
            rev = core.note_revision(raw)
            if (ident, rev) in have:
                continue
            if len(out) >= limit:
                remaining += 1
                continue
            text = ' '.join(_text(core, raw).split())[:MAX_TEXT]
            if text:
                out.append({'id': ident, 'revision': rev, 'text': text})
    return {'items': out, 'remaining': remaining}


def decode(blob, dim=None):
    """Little-endian float16 vector from base64; validated and L2-normalized."""
    if not isinstance(blob, str) or len(blob) > (MAX_DIM * 2 * 4) // 3 + 8:
        raise ValueError('Invalid vector.')
    try:
        raw = base64.b64decode(blob, validate=True)
    except (ValueError, TypeError):
        raise ValueError('Invalid vector.')
    n = len(raw) // 2
    if len(raw) % 2 or not 8 <= n <= MAX_DIM or (dim is not None and n != dim):
        raise ValueError('Invalid vector size.')
    values = struct.unpack('<%de' % n, raw)
    norm = math.sqrt(sum(v * v for v in values))
    if not math.isfinite(norm) or norm <= 1e-6:
        raise ValueError('Invalid vector values.')
    return values


def put(core, model, items):
    model = model_id(model)
    if not isinstance(items, list) or not 1 <= len(items) <= 64:
        raise ValueError('Invalid vector batch.')
    stored, dim = 0, None
    with core.db() as c:
        c.execute('BEGIN IMMEDIATE')
        _ensure(c)
        row = c.execute('SELECT vec FROM note_vectors WHERE model=? LIMIT 1', (model,)).fetchone()
        if row:
            dim = len(base64.b64decode(row[0])) // 2
        for item in items:
            if not isinstance(item, dict) or type(item.get('id')) is not int or not isinstance(item.get('revision'), str) or not _REV.match(item['revision']):
                raise ValueError('Invalid vector entry.')
            values = decode(item.get('vector'), dim)
            dim = len(values)
            cur = c.execute('SELECT CAST(body AS BLOB) FROM notes WHERE id=?', (item['id'],))
            cur.row_factory = None
            note = cur.fetchone()
            if not note or core.note_revision(note[0]) != item['revision']:
                continue      # note changed or deleted meanwhile: it is offered again by todo()
            c.execute('INSERT OR REPLACE INTO note_vectors VALUES(?,?,?,?)',
                      (item['id'], model, item['revision'], core.seal_text(item['vector'])))
            stored += 1
    return {'stored': stored}


def vectors(core, model, facts=()):
    """All current vectors for this model, for scoring in Java. Stale revisions are skipped. facts: ids of her key facts;
    they are marked, so that Java can look for the best ones among them (else excerpts of web pages take all the places)."""
    model, facts = model_id(model), set(facts)
    out, dim = [], 0
    with core.db() as c:
        _ensure(c)
        current = {}
        cur = c.execute('SELECT id,CAST(body AS BLOB) FROM notes ORDER BY id DESC LIMIT ?', (MAX_NOTES,))
        cur.row_factory = None
        for ident, raw in cur.fetchall():
            current[ident] = core.note_revision(raw)
        for ident, rev, vec in c.execute('SELECT note_id,revision,vec FROM note_vectors WHERE model=?', (model,)).fetchall():
            if current.get(ident) != rev or not isinstance(vec, str):
                continue
            size = (len(vec) * 3 // 4 - vec.count('=')) // 2
            if dim and size != dim:
                continue
            dim = size
            out.append({'id': ident, 'v': vec, **({'fact': True} if ident in facts else {})})
    return {'dim': dim, 'items': out}


def clear(core, model=None):
    with core.db() as c:
        _ensure(c)
        if model is None:
            c.execute('DELETE FROM note_vectors')
        else:
            c.execute('DELETE FROM note_vectors WHERE model=?', (model_id(model),))
    return {'ok': True}


def hits(value):
    """Validate [{'id': int, 'score': float}] from Java; best first, at most MAX_HITS."""
    if value is None:
        return []
    if not isinstance(value, list) or len(value) > MAX_HITS:
        raise ValueError('Invalid semantic hits.')
    out = []
    for item in value:
        if not isinstance(item, dict) or type(item.get('id')) is not int or item['id'] < 1 or type(item.get('score')) not in (int, float):
            raise ValueError('Invalid semantic hit.')
        score = float(item['score'])
        if not -1.0001 <= score <= 1.0001:
            raise ValueError('Invalid semantic score.')
        out.append((item['id'], score))
    return sorted(out, key=lambda x: -x[1])


def near(value, notes):
    """The ids of hits that are really close in meaning, best first. One fixed floor does not tell that: with 1,900 notes it offered a wrong fact
    nearly every time the right one was missing. `lead` from Java does: (similarity - mean) / spread, over all notes but the three best.
    notes: how many there are. With fewer than 100 the model's fixed floor, which Java has applied, has to do."""
    lead = {}
    for item in value or []:
        far = item.get('lead') if isinstance(item, dict) else None
        if far is not None and (type(far) not in (int, float) or not math.isfinite(far)):
            raise ValueError('Invalid semantic hit.')
        if isinstance(item, dict):
            lead[item.get('id')] = far
    return [ident for ident, _ in hits(value) if (notes < LEAD_FROM if lead[ident] is None else lead[ident] >= LEAD)]


def profile(meta):
    """How to use an embedding model, from its GGUF name: the query/document prefixes it was trained
    with, how many leading dimensions to keep (Matryoshka models only; 0 keeps all) and a starting
    similarity floor. The floors are conservative defaults, not measured on the owner's data."""
    name = (str(meta.get('name', '')) + ' ' + str(meta.get('architecture', ''))).casefold()
    if 'qwen3' in name and 'embed' in name:
        return {'query': 'Instruct: Given a question, retrieve personal notes that help answer it\nQuery: ', 'document': '', 'dims': 512, 'min_score': 0.45}
    if 'e5' in name:
        return {'query': 'query: ', 'document': 'passage: ', 'dims': 0, 'min_score': 0.80}
    if 'nomic' in name:
        return {'query': 'search_query: ', 'document': 'search_document: ', 'dims': 0, 'min_score': 0.55}
    if 'bge' in name:
        return {'query': 'Represent this sentence for searching relevant passages: ', 'document': '', 'dims': 0, 'min_score': 0.60}
    return {'query': '', 'document': '', 'dims': 0, 'min_score': 0.55}
