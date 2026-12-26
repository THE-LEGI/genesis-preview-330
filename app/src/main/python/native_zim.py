"""Update 78: reads books in the open ZIM format (openzim.org): Wikipedia, dictionaries, travel and repair guides, as Kiwix publishes
them. Nothing is loaded whole: a page costs a few small reads, so a book of 50 GB opens as quickly as a small one.

A book comes from the network and is not trusted. Every place and every size is checked before it is used, everything has a
limit, and whatever is wrong with a file ends in the exception Broken, never in a crash, an endless loop or a full memory."""
import lzma, os, struct, threading
from collections import OrderedDict

HEADER = struct.Struct('<IHH16sIIQQQQIIQ')
MAGIC = 0x044D495A
NOTHING = 0xffffffff
REDIRECT, LINK, DELETED = 0xffff, 0xfffe, 0xfffd
PAGE_MAX = 16 * 1024 * 1024       # the longest page she reads; the longest one of Wikipedia has about 5 MB
BLOCK_MAX = 48 * 1024 * 1024      # pages are packed together in blocks, usually of 2 MB: so much of one is unpacked at most
KEPT_MAX = 12 * 1024 * 1024       # and so much of the last blocks stays in memory
STEP = 128 * 1024
HOPS = 6                          # a redirect that leads to a redirect that …


class Broken(ValueError):
    """This file is damaged, or it is no book in this format."""


class Entry:
    """One entry of a book: a page, a redirect, a picture, a small note about the book."""
    __slots__ = ('number', 'kind', 'path', 'title', 'mime', 'target', 'block', 'part')

    def __init__(self, number, kind, path, title, mime, target=None, block=0, part=0):
        self.number, self.kind, self.path, self.title, self.mime = number, kind, path, title, mime
        self.target, self.block, self.part = target, block, part


class _Source:
    """The packed bytes of one block, for the unpacker that asks for a piece at a time."""

    def __init__(self, book, at):
        self.book, self.at = book, at

    def read(self, size=-1):
        data = self.book.some(self.at, STEP if size is None or size < 0 else min(size, STEP))
        self.at += len(data)
        return data


class _Xz:
    """Unpacks xz in small pieces and never more than was asked for."""

    def __init__(self, source):
        self.source, self.work = source, lzma.LZMADecompressor(format=lzma.FORMAT_XZ, memlimit=100 * 1024 * 1024)

    def read(self, size):
        while not self.work.eof:
            packed = self.source.read(STEP) if self.work.needs_input else b''
            if self.work.needs_input and not packed:
                return b''
            out = self.work.decompress(packed, size)
            if out:
                return out
        return b''


def _zstd(source):
    try:
        import zstandard   # only when a book is really read: it loads a library
    except ImportError as e:
        raise Broken('This book is packed in a way I do not know.') from e
    return zstandard.ZstdDecompressor(max_window_size=128 * 1024 * 1024).stream_reader(source, read_size=STEP)


class _Block:
    """Several pages packed together. It is only unpacked as far as somebody read."""

    def __init__(self, book, at):
        first = book.read(at, 1)[0]
        self.wide = 8 if first & 0x10 else 4
        self.way = first & 0x0f
        self.book, self.at, self.data, self.stream, self.parts = book, at + 1, bytearray(), None, 0
        if self.way == 4:
            self.stream = _Xz(_Source(book, self.at))
        elif self.way == 5:
            self.stream = _zstd(_Source(book, self.at))
        elif self.way > 1:
            raise Broken('This book is packed in a way I do not know.')

    def _bytes(self, start, end):
        """These bytes of the unpacked block."""
        if self.stream is None:
            return self.book.read(self.at + start, end - start)
        if end > BLOCK_MAX:
            raise Broken('A page in this book is too large.')
        while len(self.data) < end:
            try:
                more = self.stream.read(min(STEP, BLOCK_MAX - len(self.data)))
            except Broken:
                raise
            except Exception as e:   # lzma and zstd each have an exception of their own
                raise Broken('This book is damaged.') from e
            if not more:
                raise Broken('This book is damaged.')
            self.data += more
        return bytes(self.data[start:end])

    def place(self, part):
        """Where a part begins and ends inside the unpacked block."""
        if not self.parts:
            size = int.from_bytes(self._bytes(0, self.wide), 'little')
            if size % self.wide or not self.wide * 2 <= size <= 64 * 1024 * 1024:
                raise Broken('This book is damaged.')
            self.parts = size // self.wide - 1
        if not 0 <= part < self.parts:
            raise Broken('This book is damaged.')
        both = self._bytes(part * self.wide, (part + 2) * self.wide)
        start, end = int.from_bytes(both[:self.wide], 'little'), int.from_bytes(both[self.wide:], 'little')
        if not (self.parts + 1) * self.wide <= start <= end:
            raise Broken('This book is damaged.')
        return start, end

    def part(self, part, limit):
        start, end = self.place(part)
        if end - start > limit:
            raise Broken('A page in this book is too large.')
        return self._bytes(start, end)


class Book:
    """An open book. Several threads may read from it."""

    def __init__(self, path):
        self.path, self.lock, self.file = path, threading.RLock(), None
        try:
            self.file = os.open(path, os.O_RDONLY | getattr(os, 'O_CLOEXEC', 0))
            self.size = os.fstat(self.file).st_size
        except OSError as e:
            self.close()
            raise Broken('This book cannot be read.') from e
        try:
            self._head()
        except BaseException:
            self.close()
            raise

    def close(self):
        with getattr(self, 'lock', threading.RLock()):
            if self.file is not None:
                os.close(self.file)
            self.file, self._blocks, self._keys = None, OrderedDict(), OrderedDict()

    def __enter__(self):
        return self

    def __exit__(self, *_):
        self.close()

    # ---- bytes ----

    def read(self, at, size):
        """Exactly these bytes of the file."""
        if at < 0 or size < 0 or at + size > self.size:
            raise Broken('This book is damaged.')
        if size > BLOCK_MAX:
            raise Broken('A page in this book is too large.')
        data = self.some(at, size)
        while len(data) < size:
            more = self.some(at + len(data), size - len(data))
            if not more:
                raise Broken('This book is damaged.')
            data += more
        return data

    def some(self, at, size):
        """These bytes, or fewer at the end of the file."""
        if self.file is None:
            raise Broken('This book was closed.')
        try:
            return os.pread(self.file, max(0, min(size, self.size - at)), at) if 0 <= at < self.size else b''
        except OSError as e:                           # the card was pulled out, or a part of it is worn out
            raise Broken('This book cannot be read.') from e

    def _number(self, table, index, size=8):
        return int.from_bytes(self.read(table + index * size, size), 'little')

    # ---- the beginning of the file ----

    def _head(self):
        if self.size < HEADER.size:
            raise Broken('This file is not a book in the ZIM format.')
        magic, major, self.minor, self.id, self.count, self.blocks, self._paths, self._titles, self._places, mimes, self.main, _, check = HEADER.unpack(self.read(0, HEADER.size))
        if magic != MAGIC or major not in (5, 6):
            raise Broken('This file is not a book in the ZIM format.')
        if mimes not in (72, 80) or not self.count or not 0 < self.blocks <= self.count:
            raise Broken('This book is damaged.')
        if mimes == 80 and check + 16 != self.size:
            raise Broken('This book is not complete. Load it again.')
        for table, size in ((self._paths, 8 * self.count), (self._places, 8 * self.blocks)):
            if table < mimes or table + size > self.size:
                raise Broken('This book is damaged.')
        if self._titles != 0xffffffffffffffff and not mimes <= self._titles <= self.size - 4 * self.count:
            raise Broken('This book is damaged.')
        self._blocks, self._keys = OrderedDict(), OrderedDict()
        raw = self.some(mimes, 65536)
        end = raw.find(b'\0\0')
        self.mimes = [m.decode('utf-8', 'replace') for m in raw[:end].split(b'\0')] if end > 0 else []
        self.new = self.minor >= 1                     # since then all pages of a book share one kind, C
        self.kind = 'C' if self.new else 'A'

    # ---- entries ----

    def entry(self, number):
        """The entry with this number; entries are sorted by kind and address."""
        if not 0 <= number < self.count:
            raise Broken('This book is damaged.')
        at = self._number(self._paths, number)
        size = 512
        while True:
            raw = self.some(at, size)
            if len(raw) < 12:
                raise Broken('This book is damaged.')
            mime, _, kind = struct.unpack_from('<HBc', raw)
            head = 12 if mime == REDIRECT else 8 if mime in (LINK, DELETED) else 16
            first = raw.find(b'\0', head)
            second = raw.find(b'\0', first + 1) if first >= 0 else -1
            if second >= 0:
                break
            if size >= 65536 or len(raw) < size:
                raise Broken('This book is damaged.')
            size *= 8
        path, title = raw[head:first].decode('utf-8', 'replace'), raw[first + 1:second].decode('utf-8', 'replace')
        a = int.from_bytes(raw[8:12], 'little')
        entry = Entry(number, kind.decode('latin-1'), path, title or path, mime)
        if mime == REDIRECT:
            entry.target = a
        elif head == 16:
            entry.block, entry.part = a, int.from_bytes(raw[12:16], 'little')
        return entry

    def _key(self, number):
        """What an entry is sorted by. The ones a search always looks at first are remembered."""
        with self.lock:
            key = self._keys.get(number)
            if key is None:
                e = self.entry(number)
                key = self._keys[number] = (e.kind + e.path).encode('utf-8', 'surrogateescape')
                if len(self._keys) > 6000:
                    self._keys.popitem(False)
            else:
                self._keys.move_to_end(number)
        return key

    def first(self, kind, path=''):
        """The number of the first entry that does not come before this address; may be one after the last."""
        want, low, high = (kind + path).encode('utf-8', 'surrogateescape'), 0, self.count
        while low < high:
            middle = (low + high) // 2
            if self._key(middle) < want:
                low = middle + 1
            else:
                high = middle
        return low

    def find(self, path, kind=None):
        """The entry with exactly this address, or None."""
        kind = kind or self.kind
        number = self.first(kind, path)
        if number < self.count and self._key(number) == (kind + path).encode('utf-8', 'surrogateescape'):
            return self.entry(number)
        return None

    def follow(self, entry):
        """The entry a redirect leads to, or the entry itself. None when it leads nowhere."""
        for _ in range(HOPS):
            if entry is None or entry.mime in (LINK, DELETED):
                return None
            if entry.target is None:
                return entry
            entry = self.entry(entry.target)
        return None

    def mime(self, entry):
        return self.mimes[entry.mime] if entry.mime < len(self.mimes) else ''

    # ---- contents ----

    def _block(self, number):
        block = self._blocks.get(number)
        if block is None:
            if not 0 <= number < self.blocks:
                raise Broken('This book is damaged.')
            block = self._blocks[number] = _Block(self, self._number(self._places, number))
        self._blocks.move_to_end(number)
        return block

    def data(self, entry, limit=PAGE_MAX):
        """The bytes of an entry that is no redirect."""
        with self.lock:
            out = self._block(entry.block).part(entry.part, limit)
            while len(self._blocks) > 1 and sum(len(b.data) for b in self._blocks.values()) > KEPT_MAX or len(self._blocks) > 8:
                self._blocks.popitem(False)
        return out

    def place(self, entry):
        """Where the bytes of an entry lie in the file itself: (place, size), or None when they are packed."""
        with self.lock:
            block = self._block(entry.block)
            if block.stream is not None:
                return None
            start, end = block.place(entry.part)
        if block.at + end > self.size:
            raise Broken('This book is damaged.')
        return block.at + start, end - start

    def note(self, name, limit=65536):
        """One of the notes about the book itself: Title, Language, Date, Name, Flavour, Tags, …; empty when it is not there."""
        entry = self.follow(self.find(name, 'M'))
        return self.data(entry, limit).decode('utf-8', 'replace').strip() if entry else ''

    # ---- titles ----

    def _listing(self):
        """The list of all pages sorted by title: (place in the file, how many). Newer books list only real pages, older ones everything."""
        if not hasattr(self, '_listed'):
            self._listed, entry = None, self.follow(self.find('listing/titleOrdered/v1', 'X'))
            place = self.place(entry) if entry else None
            if place and place[1] >= 4:
                self._listed = place[0], place[1] // 4
            elif self._titles != 0xffffffffffffffff:
                self._listed = self._titles, self.count
        return self._listed

    def titled(self, prefix, limit=20, kind=None):
        """Entries whose title begins like this, sorted by title."""
        listing, want = self._listing(), ((kind or self.kind) + prefix).encode('utf-8')
        if not listing:
            return []
        place, count = listing

        def at(i):
            e = self.entry(self._number(place, i, 4))
            return e, (e.kind + e.title).encode('utf-8', 'surrogateescape')
        low, high = 0, count
        while low < high:
            middle = (low + high) // 2
            if at(middle)[1] < want:
                low = middle + 1
            else:
                high = middle
        found = []
        while low < count and len(found) < limit:
            entry, key = at(low)
            if not key.startswith(want):
                break
            found.append(entry)
            low += 1
        return found

    def pages(self):
        """How many pages the book has, about."""
        listing = self._listing()
        return listing[1] if listing else self.count
