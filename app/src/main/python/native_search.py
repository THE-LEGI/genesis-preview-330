"""Update 78: one fast search over all notes.

Before, every message decrypted and compared the newest 2,000 notes, several times over, and no older note was ever found again.
Now each note is read once: its words become numbers, and the numbers point to the note. A question looks up its own words and only
the few best notes are decrypted. The ranking is the same as before (core.knowledge_scorer), only over all notes, and a search can be
kept to one kind of note, so what the owner wrote never competes with thousands of pages from her own studies.

It also answers at once: is this text saved already, which notes are the owner's, which are reports, key facts, goals, projects.

Nothing readable is written. The numbers live in memory; between two starts they wait in one file sealed with a key made from the vault key.
Two triggers in the database note which notes have changed, whoever changes them. The file and the numbers can be thrown away at any time.
"""
import heapq
import json
import os
import sqlite3
import struct
import sys
import threading
import time
import unicodedata
from array import array
from hashlib import blake2b
from zlib import crc32

from cryptography.hazmat.primitives import hashes
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
from cryptography.hazmat.primitives.kdf.hkdf import HKDF

STEM = 5                    # words of five letters and more also count, a quarter, when only their first five letters agree (as in the core)
BUCKETS = 1 << 16           # by the first letters of a word
SLOTS = 1 << 20             # one entry is 32 bits: 12 for the rest of the word, 20 for the place of the note
LOOK = 240                  # at most so many notes are decrypted for one question,
LONG, LOOK_LONG = 16, 90    # and so many for a text of more than 16 different words
SLICE = 40                  # notes per step while the app is in use
SAVE_AFTER = 400            # changed notes, then the sealed file is written again
WARM_FROM = 300             # fewer notes are read in a moment when the first question comes
MAGIC = b'GENESIS-INDEX-1\0'
FILE = 'note-index.sealed'
OTHER = 'other'


def attach(core):
    """The core's own search and its check for doubles use the index from now on."""
    core.NOTE_INDEX = Index(core)


def index(core):
    """The index of this core. None for one that cannot have an index (the small stand-ins of some tests): then every note is read."""
    if not hasattr(core, 'NOTE_INDEX'):
        return None
    if core.NOTE_INDEX is None:
        attach(core)
    return core.NOTE_INDEX


def forget(core):
    """The data behind the core is another one now."""
    if core.NOTE_INDEX is not None:
        core.NOTE_INDEX.drop()
        attach(core)


def warm(core, lock, after=None):
    """After unlocking, in the background: read the notes in small slices, so the first question need not wait. Many notes only.
    after(core): work that needs all notes; it is called until it says True."""
    mine = index(core)

    def run():
        done = False
        while not done and core.NOTE_INDEX is mine:
            with lock:
                if core.NOTE_INDEX is not mine:
                    return
                try:
                    done = mine.step(SLICE) and (after is None or after(core))
                except Exception:
                    return              # the next search does the work, and says what is wrong
            time.sleep(0.004)
    with core.db() as c:
        many = c.execute('SELECT COALESCE(max(id),0) FROM notes').fetchone()[0] >= WARM_FROM
    if many:
        threading.Thread(target=run, daemon=True, name='note-index').start()
    elif after is not None:
        try:
            while not after(core):
                pass
        except Exception:
            pass                        # it is tried again after the next start


def notes(core, *heads, limit=None, before=0):
    """(id, text, created) of every note that begins with one of these first lines, newest first. before: only those with a smaller number, for the next part of a long list."""
    for row in _rows(core, heads, before):
        if isinstance(row[1], str) and row[1].startswith(heads):
            yield row[0], row[1], str(row[2] or '')
            if limit is not None:
                limit -= 1
                if limit <= 0:
                    return


def _rows(core, heads, before=0):
    mine = index(core)
    if mine is None:
        with core.db() as c:
            yield from [r for r in c.execute('SELECT id,body,created FROM notes ORDER BY id DESC') if not before or r[0] < before]
        return
    ids = [i for i in mine.with_head(heads) if not before or i < before]
    for k in range(0, len(ids), 40):
        part = ids[k:k + 40]
        with core.db() as c:
            found = {r[0]: r for r in c.execute('SELECT id,body,created FROM notes WHERE id IN (' + ','.join('?' * len(part)) + ')', part)}
        yield from [found[i] for i in part if i in found]


def fitting(core, text, limit, *heads):
    """The notes that begin with one of these first lines and fit a text best. Only they are compared, so nothing else takes their place."""
    if index(core) is None:
        return [n for n in core.relevant_notes(text, limit) if n['text'].startswith(heads)]
    return core.lexical_relevant_notes(text, limit, heads=heads)


def _code(word):
    return crc32((word if word[0] == '@' else word[:STEM]).encode()) & (BUCKETS - 1), crc32(word.encode()) >> 20


def _digest(key):
    return int.from_bytes(blake2b(key.encode('utf-8', 'surrogatepass'), digest_size=8).digest(), 'little')


def _first(text):
    return crc32(text.split('\n', 1)[0].rstrip().encode('utf-8', 'surrogatepass'))


class Index:
    def __init__(self, core):
        self.core, self.lock = core, threading.RLock()
        self._empty()

    # ---- the numbers ---------------------------------------------------------------------------------------------

    def _empty(self):
        self.ids, self.kinds, self.heads, self.texts = array('q'), array('B'), array('I'), array('Q')
        self.names = [OTHER]                    # origins, by number
        self.words = [None] * BUCKETS           # for the first letters of a word: rest of the word and note, in one number each
        self.dead = 0
        self.seq = None                         # the last change that is worked in; None: not opened yet
        self.todo = []                          # notes that were there before and are not read yet, the next one last
        self.unsaved = 0

    def _add(self, ident, text, kind):
        slot = len(self.ids)
        if slot >= SLOTS:
            return
        if kind not in self.names and len(self.names) < 255:
            self.names.append(kind)
        self.ids.append(ident)
        self.kinds.append(self.names.index(kind) if kind in self.names else 0)
        self.heads.append(_first(text))
        self.texts.append(_digest(self.core.note_key(text)))
        words = self.words
        for word in self.core.knowledge_terms(text):
            bucket, rest = _code(word)
            row = words[bucket]
            if row is None:
                row = words[bucket] = array('I')
            row.append(rest << 20 | slot)

    def _remove(self, ident):
        try:
            slot = self.ids.index(ident)
        except ValueError:
            return
        self.ids[slot] = 0
        self.texts[slot] = 0
        self.dead += 1

    def _read(self, c, idents):
        """Works these notes in: a changed note replaces its older entry, a deleted one is gone."""
        for k in range(0, len(idents), 200):
            part = idents[k:k + 200]
            for ident, raw, detail in c.execute('SELECT n.id,CAST(n.body AS BLOB),p.detail FROM notes n LEFT JOIN note_provenance p ON p.note_id=n.id WHERE n.id IN (' + ','.join('?' * len(part)) + ')', part):
                text = self.core.unpack_text(raw)
                text = text.decode('utf-8', 'replace') if isinstance(text, bytes) else str(text)
                kind = json.loads(self.core.unpack_text(detail)).get('kind') if detail is not None else 'legacy'
                self._add(ident, text, str(kind))

    # ---- keeping up with the database ----------------------------------------------------------------------------

    def _rows(self):
        """A connection that gives the rows as they are stored."""
        c = self.core.db()
        c.row_factory = None
        return c

    def _open(self):
        c = self._rows()
        with c:
            for name, table, col in (('note_changes_note', 'notes', 'id'), ('note_changes_origin', 'note_provenance', 'note_id')):
                for event, row in (('INSERT', 'NEW'), ('UPDATE', 'NEW'), ('DELETE', 'OLD')):
                    if event == 'INSERT' and table == 'notes':
                        c.execute('CREATE TABLE IF NOT EXISTS note_changes(seq INTEGER PRIMARY KEY AUTOINCREMENT,note_id INTEGER NOT NULL)')
                    c.execute('CREATE TRIGGER IF NOT EXISTS %s_%s AFTER %s ON %s BEGIN INSERT INTO note_changes(note_id) VALUES(%s.%s); END' % (name, event.lower(), event, table, row, col))
            seq = self._last(c)
            if not self._load(c, seq):
                self._empty()
                self.seq = seq
                self.todo = [i for (i,) in c.execute('SELECT id FROM notes ORDER BY id')]

    def _last(self, c):
        row = c.execute("SELECT seq FROM sqlite_sequence WHERE name='note_changes'").fetchone()
        return row[0] if row else 0

    def _changes(self, c):
        """Works in what has changed since the last look."""
        rows = c.execute('SELECT seq,note_id FROM note_changes WHERE seq>? ORDER BY seq', (self.seq,)).fetchall()
        if not rows:
            return
        idents = list(dict.fromkeys(i for _, i in rows))
        for ident in idents:
            self._remove(ident)
        if self.todo:
            again = set(idents)
            self.todo = [i for i in self.todo if i not in again]
        self._read(c, idents)
        self.seq = rows[-1][0]
        self.unsaved += len(idents)

    def step(self, n):
        """Reads up to n more notes. True when all of them are known and the sealed file is up to date."""
        with self.lock:
            if self.seq is None:
                self._open()
            c = self._rows()
            try:
                self._changes(c)
                part, self.todo = self.todo[-n:], self.todo[:-n]
                self._read(c, part[::-1])
                self.unsaved += len(part)
            finally:
                c.close()
            if self.todo:
                return False
            if self.unsaved >= SAVE_AFTER:
                self._save()
            return True

    def _ready(self):
        while not self.step(2000):
            pass

    def whole(self):
        """True when every note has been read, so that a question is answered at once."""
        return self.seq is not None and not self.todo

    # ---- the sealed file -----------------------------------------------------------------------------------------

    def _path(self):
        return self.core.VAULT_KEY.parent / FILE

    def _key(self):
        return HKDF(algorithm=hashes.SHA256(), length=32, salt=None, info=b'genesis note index v1').derive(self.core.vault_key())

    def _sign(self):
        """What the numbers depend on besides the notes: how a text is cut into words, and the database file."""
        rules = repr((STEM, sys.byteorder, unicodedata.unidata_version, self.core.KNOWLEDGE_TAXONOMY, sorted(self.core.KNOWLEDGE_STOP)))
        return '%08x-%d' % (crc32(rules.encode()), os.stat(self.core.DB).st_ino)

    def _save(self):
        """The numbers go into one sealed file. Changes up to here need no longer be remembered by the database."""
        self.unsaved = 0
        if self.dead > max(2000, len(self.ids) // 3):       # many old entries: read everything anew at the next start
            self._path().unlink(missing_ok=True)
            return
        used = array('H', [b for b, row in enumerate(self.words) if row is not None])
        head = json.dumps({'sign': self._sign(), 'seq': self.seq, 'names': self.names, 'notes': len(self.ids), 'used': len(used)}).encode()
        plain = b''.join([struct.pack('>I', len(head)), head, self.ids.tobytes(), self.kinds.tobytes(), self.heads.tobytes(), self.texts.tobytes(), used.tobytes(),
                          array('I', [len(self.words[b]) for b in used]).tobytes(), *[self.words[b].tobytes() for b in used]])
        nonce = os.urandom(12)
        try:
            self.core.atomic_bytes(self._path(), MAGIC + nonce + AESGCM(self._key()).encrypt(nonce, plain, MAGIC))
        except OSError:
            return                                          # no room: it is only for speed
        try:
            with self.core.db() as c:
                c.execute('PRAGMA busy_timeout=0')
                c.execute('DELETE FROM note_changes WHERE seq<=?', (self.seq,))
        except sqlite3.OperationalError:
            pass                                            # somebody is writing; they can stay until the next time

    def _load(self, c, seq):
        path = self._path()
        try:
            raw = path.read_bytes()
            if raw[:len(MAGIC)] != MAGIC:
                return False
            plain = memoryview(AESGCM(self._key()).decrypt(raw[len(MAGIC):len(MAGIC) + 12], raw[len(MAGIC) + 12:], MAGIC))
            del raw
            at = 4 + struct.unpack('>I', plain[:4])[0]
            head = json.loads(bytes(plain[4:at]))
            if head['sign'] != self._sign() or head['seq'] > seq:
                return False

            def part(code, count):
                nonlocal at
                row = array(code)
                end = at + count * row.itemsize
                row.frombytes(plain[at:end])
                at = end
                return row
            ids, kinds, heads, texts = (part(code, head['notes']) for code in 'qBIQ')
            used = part('H', head['used'])
            words = [None] * BUCKETS
            for bucket, size in zip(used, part('I', len(used))):
                words[bucket] = part('I', size)
            # The changes since then must all be in the database, or the numbers belong to other data.
            first = c.execute('SELECT min(seq) FROM note_changes').fetchone()[0]
            if at != len(plain) or (head['seq'] < seq and (first is None or first > head['seq'] + 1)):
                return False
        except Exception:
            return False
        self._empty()
        self.ids, self.kinds, self.heads, self.texts, self.words, self.names, self.seq = ids, kinds, heads, texts, words, head['names'], head['seq']
        self.dead = ids.count(0)
        self._changes(c)
        there = c.execute('SELECT count(*),COALESCE(sum(id),0) FROM notes').fetchone()
        return there == (len(self.ids) - self.dead, sum(self.ids))

    def drop(self):
        with self.lock:
            self._empty()
            try:
                self._path().unlink(missing_ok=True)
            except OSError:
                pass

    # ---- questions -----------------------------------------------------------------------------------------------

    def find(self, c, keys):
        """The id of a note with one of these texts (core.note_key), or None. NotImplemented while the notes are still being read:
        a writer that waits must not wait for that. c: the writer's own connection, which knows more than the others."""
        with self.lock:
            if self.seq is None or self.todo:
                return NotImplemented
            other = self._rows()
            try:
                self._changes(other)
            finally:
                other.close()
            for key in keys:
                want, slot = _digest(key), -1
                while True:
                    try:
                        slot = self.texts.index(want, slot + 1)
                    except ValueError:
                        break
                    row = c.execute('SELECT id,body FROM notes WHERE id=?', (self.ids[slot],)).fetchone()
                    if row and self.core.note_key(row[1]) == key:
                        return row[0]
            return None

    def of_kind(self, *kinds):
        """The ids of all notes of these origins, for example 'owner', in the order they were written."""
        with self.lock:
            self._ready()
            want = {n for n, name in enumerate(self.names) if name in kinds}
            return sorted(i for i, k in zip(self.ids, self.kinds) if i and k in want)

    def size(self):
        """How many notes there are."""
        with self.lock:
            self._ready()
            return len(self.ids) - self.dead

    def with_head(self, heads):
        """The ids of all notes with one of these first lines, newest first."""
        with self.lock:
            self._ready()
            want = {_first(h) for h in heads}
            return sorted((i for i, h in zip(self.ids, self.heads) if i and h in want), reverse=True)

    def search(self, terms, limit, kinds=None, heads=None):
        """The best notes for these words (core.knowledge_terms), as the core's own search gives them, out of all notes or of one kind."""
        core = self.core
        with self.lock:
            self._ready()
            points = {}
            for word in terms:
                bucket, rest = _code(word)
                row = self.words[bucket]
                if row is None:
                    continue
                whole, part = (0.75, 0) if word.startswith('@') else (1.0, 0.25 if len(word) >= STEM else 0)
                best = {}
                for entry in row:
                    slot = entry & 0xfffff
                    if entry >> 20 == rest:
                        best[slot] = whole
                    elif part and slot not in best:
                        best[slot] = part
                for slot, value in best.items():
                    points[slot] = points.get(slot, 0) + value
            ids = self.ids
            if kinds is not None:
                want = {n for n, name in enumerate(self.names) if name in kinds}
                points = {s: v for s, v in points.items() if self.kinds[s] in want}
            if heads is not None:
                want = {_first(h) for h in heads}
                points = {s: v for s, v in points.items() if self.heads[s] in want}
            lexical = sum(1 for w in terms if not w.startswith('@'))
            whole = max(1, lexical + 0.75 * (len(terms) - lexical))
            ranked = heapq.nlargest(LOOK if len(terms) <= LONG else LOOK_LONG, ((v / whole, ids[s]) for s, v in points.items() if ids[s]))
        return self._best(terms, ranked, limit)

    def _best(self, terms, ranked, limit):
        """Reads the promising notes, best chance first, until no unread one can be better than those already found."""
        core, score, pieces = self.core, self.core.knowledge_scorer(terms), self._pieces(terms)
        found, seen, least = [], set(), []
        with core.db() as c:
            for k in range(0, len(ranked), 16):
                part = ranked[k:k + 16]
                rows = {r[0]: r for r in c.execute('SELECT id,body,created FROM notes WHERE id IN (' + ','.join('?' * len(part)) + ')', [i for _, i in part])}
                for bound, ident in part:
                    if len(least) >= limit and (bound + 1e-9, ident) < least[0]:
                        break
                    row = rows.get(ident)
                    if not row or not isinstance(row[1], str):
                        continue
                    key = blake2b(core.memory_text_key(row[1]).encode('utf-8', 'surrogatepass'), digest_size=16).digest()
                    if key in seen:
                        continue
                    seen.add(key)
                    value, passage = self._passage(row[1], score, pieces, least[0][0] if len(least) >= limit else 0)
                    if value <= 0:
                        continue
                    found.append((value, ident, row[1], passage, row[2]))
                    (heapq.heappush if len(least) < limit else heapq.heappushpop)(least, (value, ident))
                else:
                    continue
                break
        found.sort(key=lambda f: (-f[0], -f[1]))
        return [{'id': i, 'text': text, 'excerpt': passage, 'created': created, 'score': round(value, 3), 'concepts': core.concept_labels(passage)}
                for value, i, text, passage, created in found[:limit]]

    def _pieces(self, terms):
        """For each word of the question the pieces of text without which it cannot be in a passage, and what it counts at most.
        Nothing for a long text: looking for that many pieces costs more than it saves."""
        out = []
        if len(terms) > LONG:
            return out
        for word in terms:
            if word.startswith('@concept'):
                names = self.core.KNOWLEDGE_TAXONOMY[int(word[8:])][3]
                out.append((tuple({self.core.knowledge_normalize(name).split()[0] for name in names}), 0.75))
            else:
                out.append(((word[:STEM],), 1.0))
        whole = max(1, sum(value for _, value in out))
        return [(names, value / whole) for names, value in out]

    def _passage(self, text, score, pieces, least):
        """The passage of a note that fits best, with its points. Passages that cannot win are not compared word by word."""
        best = (0.0, '')
        for i in range(0, len(text), 480):
            part = text[i:i + 720]
            if pieces:
                low = unicodedata.normalize('NFKC', part).casefold()
                chance = sum(value for names, value in pieces if any(name in low for name in names)) + 1e-9
                if chance <= best[0] or chance < least:
                    continue
            value = score(part)
            if value > best[0]:
                best = (value, part)
        return best
