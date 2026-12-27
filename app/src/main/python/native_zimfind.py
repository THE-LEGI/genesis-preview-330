"""Update 78: searches inside a book. Books in the ZIM format carry a search index over all titles and over the whole text, made
with the Xapian library in its "glass" format: tables of sorted keys in blocks of 8 KB. This reads just what a search needs, straight
from the file: where a word stands, how often, and which page it is.

The index is as little trusted as the rest of the file: wrong places end in Broken, and every search has a limit."""
import bisect, math, re, unicodedata, zlib
from collections import OrderedDict

import native_stems as stems
from native_zim import Broken

MAGIC = b'\x0f\x0dXapian Glass'
POSTS, DATA = 0, 1               # the tables that are used here: the words, and the address of each page
TABLES = 6
READS = 12000                    # so many blocks are read for one search at most (100 MB)
KEPT = 400                       # and so many stay in memory (3 MB)
TAG_MAX = 1024 * 1024
_WORD = re.compile(r"[^\W_]+(?:['&’][^\W_]+|_+[^\W_]+|(?<=\d)[.,]\d+)*[+#]{0,3}")          # array_map is one word


def fold(text):
    """Small letters without accents, as the index keeps them: Höhe → hohe."""
    return unicodedata.normalize('NFC', ''.join(c for c in unicodedata.normalize('NFD', text.lower()) if not unicodedata.combining(c)))


def words(text):
    """The words of a text the way the index cuts them."""
    return [w.replace('’', "'") for w in _WORD.findall(fold(text))]


def number(data, at):
    """A number in the usual packed form, 7 bits in each byte: (number, next place)."""
    value = shift = 0
    while True:
        if at >= len(data) or shift > 63:
            raise Broken('This book is damaged.')
        byte = data[at]
        at += 1
        value |= (byte & 127) << shift
        if byte < 128:
            return value, at
        shift += 7


def sortable(value):
    """A number as bytes that sort like the number."""
    if value < 0x8000:
        return value.to_bytes(2, 'big')
    size = 3
    while value >> (7 * size + 1):
        size += 1
    return (value | (0xff << (10 - size) & 0xff) << 8 * (size - 1)).to_bytes(size, 'big')


def unsortable(data):
    """The number in such bytes."""
    if len(data) < 2:
        raise Broken('This book is damaged.')
    if data[0] < 0x80:
        return data[0] << 8 | data[1]
    ones = 0
    while ones < 8 and data[0] & 0x80 >> ones:
        ones += 1
    if len(data) < ones + 2:
        raise Broken('This book is damaged.')
    return int.from_bytes(data[:ones + 2], 'big') & (1 << 8 * (ones + 2) - ones - 1) - 1


class Index:
    """One search index of a book. read(at, size) gives bytes of the index."""

    def __init__(self, read, size):
        self._read, self.size, self._blocks, self.reads = read, size, OrderedDict(), 0
        head = read(0, min(size, 256))
        if head[:14] != MAGIC or len(head) < 40:
            raise Broken('I do not know the search index of this book.')
        at, self.tables = 32, []
        _, at = number(head, at)
        for _ in range(TABLES):
            root, at = number(head, at)
            level, at = number(head, at)
            _, at = number(head, at)
            size, at = number(head, at)
            _, at = number(head, at)
            free, at = number(head, at)
            at += free
            if size not in (1, 2, 4, 8, 16, 32) or level >> 2 > 9:
                raise Broken('This book is damaged.')
            self.tables.append((root, level >> 2, bool(level & 1), size << 11))
        self.count, at = number(head, at)
        _, at = number(head, at)
        _, at = number(head, at)
        _, at = number(head, at)
        _, at = number(head, at)
        _, at = number(head, at)
        total, at = number(head, at)
        self.length = max(1.0, total / max(1, self.count))      # how long a page is on average
        self._lengths, self._forms = {}, {}
        self.cut = stems.german if self.note('language')[:2] in ('de', 'ge') else stems.english
        self.mark = 'Z' if self.words('Z', 1) else ''            # an index over titles marks the stems, one over texts holds nothing else

    def rest(self):
        """Gives the memory back that the last search needed."""
        self._blocks.clear()
        self._lengths.clear()

    # ---- blocks and entries ----

    def _block(self, table, place, level):
        size = self.tables[table][3]
        key = place, size
        block = self._blocks.get(key)
        if block is None:
            self.reads += 1
            if self.reads > READS:
                raise Broken('This search takes too long.')
            if (place + 1) * size > self.size:
                raise Broken('This book is damaged.')
            data = self._read(place * size, size)
            end = data[9] << 8 | data[10]
            if not 11 <= end <= size:
                raise Broken('This book is damaged.')
            block = self._blocks[key] = data, data[4], (end - 11) // 2
            if len(self._blocks) > KEPT:
                self._blocks.popitem(False)
        else:
            self._blocks.move_to_end(key)
        if block[1] != level or not block[2]:
            raise Broken('This book is damaged.')
        return block

    @staticmethod
    def _at(data, i):
        return data[11 + 2 * i] << 8 | data[12 + 2 * i]

    def _down(self, data, i):
        """The block that a branch leads to."""
        at = self._at(data, i)
        if at + 5 > len(data):
            raise Broken('This book is damaged.')
        return int.from_bytes(data[at:at + 4], 'big')

    def _key(self, data, i, leaf):
        """The key of an entry, with its running number when a long value is cut in pieces."""
        at = self._at(data, i)
        if at + 3 > len(data):
            raise Broken('This book is damaged.')
        if leaf:
            flags, size = data[at], data[at + 2]
            key, end = data[at + 3:at + 3 + size], at + 3 + size
            piece = 1 if flags & 0x20 else int.from_bytes(data[end:end + 2], 'big')
        else:
            size = data[at + 4]
            key, end = data[at + 5:at + 5 + size], at + 5 + size
            piece = int.from_bytes(data[end:end + 2], 'big')
        if len(key) != size:
            raise Broken('This book is damaged.')
        return key, piece

    def _last(self, data, count, want, leaf):
        """The last entry of a block that does not come after this key, or -1."""
        low, high = 0, count
        while low < high:
            middle = (low + high) // 2
            if self._key(data, middle, leaf) <= want:
                low = middle + 1
            else:
                high = middle
        return low - 1

    def _from(self, table, key):
        """All entries of a table from this key on, in order: (key, piece, flags, value)."""
        root, level, empty, _ = self.tables[table]
        if empty:
            return
        want, way, place = (key, 1), [], root
        for deep in range(level, 0, -1):
            data, _, count = self._block(table, place, deep)
            i = max(0, self._last(data, count, want, False))
            way.append([data, count, i])
            place = self._down(data, i)
        data, _, count = self._block(table, place, 0)
        i = self._last(data, count, want, True)
        if i < 0 or self._key(data, i, True) != want:
            i += 1
        while True:
            while i < count:
                at = self._at(data, i)
                found, piece = self._key(data, i, True)
                size = ((data[at] & 0x1f) << 8 | data[at + 1]) + 3
                start = at + 3 + len(found) + (0 if data[at] & 0x20 else 2)
                if at + size > len(data) or start > at + size:
                    raise Broken('This book is damaged.')
                yield found, piece, data[at], data[start:at + size]
                i += 1
            deep = len(way) - 1
            while deep >= 0 and way[deep][2] + 1 >= way[deep][1]:
                deep -= 1
            if deep < 0:
                return
            way[deep][2] += 1
            place = self._down(way[deep][0], way[deep][2])
            for d in range(deep + 1, len(way)):
                data, _, count = self._block(table, place, level - d)
                way[d] = [data, count, 0]
                place = self._down(data, 0)
            data, _, count = self._block(table, place, 0)
            i = 0

    def _whole(self, table, key):
        """Every entry from this key on with its whole value, put together again and unpacked."""
        parts, name, packed, size = [], None, False, 0
        for found, piece, flags, value in self._from(table, key):
            if flags & 0x20:
                parts, name, packed, size = [], found, bool(flags & 0x80), 0
            elif name != found or piece != len(parts) + 1:
                raise Broken('This book is damaged.')
            parts.append(value)
            size += len(value)
            if size > TAG_MAX:
                raise Broken('This book is damaged.')
            if flags & 0x40:
                data = b''.join(parts)
                if packed:
                    try:
                        data = zlib.decompressobj(-15).decompress(data, TAG_MAX)
                    except zlib.error as e:
                        raise Broken('This book is damaged.') from e
                yield found, data

    def value(self, table, key):
        """The value with exactly this key, or None."""
        for found, data in self._whole(table, key):
            return data if found == key else None
        return None

    def note(self, name):
        """A note about the index itself: language, stopwords, kind."""
        return (self.value(POSTS, b'\0\xc0' + name.encode()) or b'').decode('utf-8', 'replace')

    def address(self, page):
        """The address of a page in the book, with its kind in front: C/Eiffelturm."""
        return (self.value(DATA, sortable(page)) or b'').decode('utf-8', 'replace')

    # ---- words ----

    @staticmethod
    def _word(word):
        return word.encode('utf-8').replace(b'\0', b'\0\xff')

    def often(self, word):
        """In how many pages this word stands."""
        data = self.value(POSTS, self._word(word))
        return number(data, 0)[0] if data else 0

    def form(self, word):
        """The form under which the index keeps all endings of a word, and in how many pages it stands: ("Zeinwohn", 3120)."""
        known = self._forms.get(word)
        if known is None:
            known = word, 0
            stem = self.cut(word)
            # An older book may have been made with slightly other rules; then a few shorter forms are tried.
            for form in dict.fromkeys((self.mark + stem, word, self.mark + word) + tuple(self.mark + word[:-n] for n in (1, 2, 3) if len(word) - n > 3)):
                often = self.often(form)
                if often:
                    known = form, often
                    break
            if len(self._forms) > 2000:
                self._forms.clear()
            self._forms[word] = known
        return known

    def near(self, word):
        """The word of this index that is one slip away from a mistyped one: a letter too many, too few, wrong, or two that changed places.
        The one that stands in most pages wins; '' when there is none."""
        letters, n = 'abcdefghijklmnopqrstuvwxyz', len(word)
        slips = [word[:i] + word[i + 1] + word[i] + word[i + 2:] for i in range(n - 1)] + [word[:i] + word[i + 1:] for i in range(n)]
        slips += [word[:i] + c + word[i:] for i in range(1, n + 1) for c in (letters if n < 14 else word[i - 1:i + 1])]
        slips += [word[:i] + c + word[i + 1:] for i in range(1, n) for c in letters]
        best, often = '', 0
        for slip in dict.fromkeys(slips):
            if slip != word and (found := self.often(slip)) > often:
                best, often = slip, found
        return best

    def words(self, start, limit=40):
        """The words in the index that begin like this."""
        out, key = [], self._word(start)
        for found, _, flags, _ in self._from(POSTS, key):
            if not found.startswith(key) or len(out) >= limit:
                break
            if flags & 0x20 and b'\0' not in found:
                out.append(found.decode('utf-8', 'replace'))
        return out

    def _chunks(self, word):
        """The pages of a word in pieces: (first page, last page, the packed pairs)."""
        key, first = self._word(word) if word else b'\0\xe0', True
        for found, data in self._whole(POSTS, key):
            if first:
                if found != key:
                    return
                at = number(data, number(data, 0)[1])[1]
                page, at = number(data, at)
                page += 1
                first = False
            else:
                start = key + (b'' if not word else b'\0')
                if not found.startswith(start):
                    raise Broken('This book is damaged.')
                page, at = unsortable(found[len(start):]), 0
            if at >= len(data):
                raise Broken('This book is damaged.')
            last = data[at] == 0x31
            more, at = number(data, at + 1)
            yield page, page + more, data, at
            if last:
                return

    @staticmethod
    def _pairs(page, data, at, out):
        """Unpacks one piece into out: page → how often the word stands there."""
        size = len(data)
        try:
            while True:
                often = data[at]
                at += 1
                if often > 127:
                    often, shift = often & 127, 7
                    while True:
                        byte = data[at]
                        at += 1
                        often |= (byte & 127) << shift
                        shift += 7
                        if byte < 128:
                            break
                out[page] = often
                if at >= size:
                    return
                step = data[at]
                at += 1
                if step > 127:
                    step, shift = step & 127, 7
                    while True:
                        byte = data[at]
                        at += 1
                        step |= (byte & 127) << shift
                        shift += 7
                        if byte < 128:
                            break
                page += step + 1
        except IndexError as e:
            raise Broken('This book is damaged.') from e

    def pages(self, word, only=None, most=400000):
        """{page: how often} for a word. With only, just the pieces that hold one of these pages are unpacked."""
        out = {}
        if only is None:
            for page, _, data, at in self._chunks(word):
                self._pairs(page, data, at, out)
                if len(out) > most:
                    break
            return out
        # Few pages are looked for: she jumps to each piece instead of reading the whole list.
        wanted, key, i = sorted(only), self._word(word) if word else b'\0\xe0', 0
        while i < len(wanted):
            piece = self._piece(key, word, wanted[i])
            if piece is None:
                break
            first, last, data, at = piece
            got = {}
            if last >= wanted[i]:
                self._pairs(first, data, at, got)
            end = bisect.bisect_right(wanted, max(last, wanted[i]), i)
            out.update((page, got[page]) for page in wanted[i:end] if page in got)
            i = end
        return out

    def _piece(self, key, word, page):
        """The piece of a word's list in which this page would stand: (first, last, packed pairs, place), or None."""
        want = key + (b'\0' if word else b'') + sortable(page)
        root, level, empty, _ = self.tables[POSTS]
        if empty:
            return None
        way, place = [], root
        for deep in range(level, 0, -1):
            data, _, count = self._block(POSTS, place, deep)
            i = max(0, self._last(data, count, (want, 1), False))
            way.append([data, i])
            place = self._down(data, i)
        data, _, count = self._block(POSTS, place, 0)
        i = self._last(data, count, (want, 1), True)
        for _ in range(100):
            while i >= 0 and self._key(data, i, True)[1] != 1:
                i -= 1
            if i >= 0:
                break
            # The page lies between two blocks: its piece is the last one of the block before.
            deep = len(way) - 1
            while deep >= 0 and way[deep][1] == 0:
                deep -= 1
            if deep < 0:
                return None
            way[deep][1] -= 1
            place = self._down(*way[deep])
            for d in range(deep + 1, len(way)):
                data, _, count = self._block(POSTS, place, level - d)
                way[d] = [data, count - 1]
                place = self._down(data, count - 1)
            data, _, count = self._block(POSTS, place, 0)
            i = count - 1
        else:
            raise Broken('This book is damaged.')
        found = self._key(data, i, True)[0]
        whole = self.value(POSTS, found)
        if whole is None:
            return None
        if found == key:
            at = number(whole, number(whole, 0)[1])[1]
            first, at = number(whole, at)
            first += 1
        else:
            start = key + (b'\0' if word else b'')
            if not found.startswith(start):
                return None
            first, at = unsortable(found[len(start):]), 0
        if at >= len(whole):
            raise Broken('This book is damaged.')
        more, at = number(whole, at + 1)
        return first, first + more, whole, at

    # ---- the search ----

    def search(self, words, limit=20, need=0):
        """The pages that fit these words best: [(page, points, how many of the words)]. The rarest word says which pages are looked
        at, so a common word costs little. need: so many of the words must stand in a page."""
        self.reads = 0
        forms = {}
        for word in words:
            form, often = self.form(word)
            if often:
                forms.setdefault(form, often)
        order = sorted(forms, key=forms.get)
        if not order:
            return []
        weight = {f: math.log(max(1.0, (self.count - forms[f] + 0.5) / (forms[f] + 0.5)) + 1) for f in order}
        lists, pool = {}, None
        for f in order:
            if pool is None or forms[f] <= 60000:
                lists[f] = self.pages(f)
                pool = set(lists[f]) if pool is None else pool | set(lists[f]) if len(pool) < 60000 else pool
            else:
                rough = sorted(pool, key=lambda p: -sum(weight[g] * min(3, lists[g].get(p, 0)) for g in lists))[:3000] if len(pool) > 3000 else pool
                lists[f] = self.pages(f, rough)
        points = {}
        for f in order:
            w = weight[f]
            for page, often in lists[f].items():
                points[page] = points.get(page, 0) + w * often / (often + 1.5)
        best = sorted(points, key=points.get, reverse=True)[:max(200, limit * 5)]
        lengths = self.lengths(best)
        out = []
        for page in best:
            long, score, fits = lengths.get(page, self.length) / self.length, 0.0, 0
            for f in order:
                often = lists[f].get(page, 0)
                if often:
                    fits += 1
                    score += weight[f] * 2 * often / (often + 0.5 + 0.5 * long)
            if fits >= need:
                out.append((page, score, fits))
        out.sort(key=lambda r: (-r[1], r[0]))
        return out[:limit]

    def lengths(self, pages):
        """How many words each of these pages has."""
        missing = [p for p in pages if p not in self._lengths]
        if missing:
            if len(self._lengths) > 20000:
                self._lengths.clear()
            self._lengths.update(self.pages('', missing))
        return {p: self._lengths[p] for p in pages if p in self._lengths}
