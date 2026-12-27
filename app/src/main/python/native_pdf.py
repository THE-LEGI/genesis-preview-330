"""Update 78: reads what stands on the pages of a PDF file.

pypdf opens the file, repairs a broken one and takes off the encryption when the owner knows the password. The drawing commands of a page are read here:
one page at a time, with a clock, so that eight hundred pages never fill the memory and a broken page never holds her up. A page comes out as "bits" (pieces of
text without a gap, with their place, size and look), lines and boxes (for tables) and the places of pictures. native_layout.py makes sentences out of them.

A PDF is foreign data: nothing in it is run, no address in it is opened.
"""
import importlib
import io
import math
import re
import sys
import time
import types
import unicodedata
import zlib

PAGE_SECONDS = 20.0      # so long one page may take, on a phone as well; what was read until then is kept
OPEN_SECONDS = 90.0      # so long opening a file may take
BITS, RULES, DEPTH, FORMS = 60000, 20000, 12, 4000
PAGES = 20000
MEND = 150_000_000              # a torn file up to this size is put into the memory and mended
_SPACE = b'\x00\t\n\x0c\r '


class Slow(Exception):
    """The clock ran out."""


class Locked(ValueError):
    """The file needs a password."""


class Clock:
    """Ends work that takes too long, inside pypdf as well: every call of a function looks at the clock."""

    def __init__(self, seconds):
        self.end, self.seconds, self.before, self.n = time.monotonic() + seconds, seconds, None, 0

    def look(self):
        if time.monotonic() > self.end:
            raise Slow()

    def _call(self, frame, event, arg):
        self.n += 1
        if not self.n & 63 and time.monotonic() > self.end:
            sys.setprofile(self.before)
            raise Slow()

    def __enter__(self):
        self.before = sys.getprofile()
        sys.setprofile(self._call)
        return self

    def __exit__(self, *a):
        sys.setprofile(self.before)
        return False


# ---- letters ---------------------------------------------------------------------------------------------------------
_LIGATURES = {'\ufb00': 'ff', '\ufb01': 'fi', '\ufb02': 'fl', '\ufb03': 'ffi', '\ufb04': 'ffl', '\ufb05': 'st', '\ufb06': 'st', '\u0132': 'IJ', '\u0133': 'ij'}
_GONE = dict.fromkeys(list(range(0, 32)) + [0x7f, 0x200b, 0x200c, 0x200d, 0x200e, 0x200f, 0x2028, 0x2029, 0x202a, 0x202b, 0x202c, 0x202d, 0x202e, 0x2060, 0xfeff, 0xfffe, 0xffff])
_WIDE = {0xa0: ' ', 0x2002: ' ', 0x2003: ' ', 0x2004: ' ', 0x2005: ' ', 0x2006: ' ', 0x2007: ' ', 0x2008: ' ', 0x2009: ' ', 0x200a: ' ', 0x202f: ' ', 0x205f: ' ', 0x3000: ' ', 9: ' ', 10: ' ', 13: ' '}
_TIDY = {**_GONE, **_WIDE, **{ord(k): v for k, v in _LIGATURES.items()}, **{ord(k): '☐' for k in '❏❐❑❒▢◻'}}
# the letters of the picture fonts of Word (Wingdings) and of the Symbol font that stand in letters, lists and forms
_WINGS = {0x22: '✂', 0x28: '☎', 0x29: '✆', 0x2a: '✉', 0x46: '☞', 0x4a: '☺', 0x4c: '☹', 0x6c: '●', 0x6d: '❍', 0x6e: '■', 0x6f: '☐', 0x70: '☐', 0x71: '☐', 0x72: '☐', 0x73: '◆', 0x74: '◆', 0x75: '◆', 0x76: '❖', 0x77: '◆', 0x9e: '·', 0x9f: '•',
          0xa0: '▪', 0xa1: '○', 0xa2: '○', 0xa3: '○', 0xa4: '◉', 0xa7: '▪', 0xa8: '☐', 0xaa: '✦', 0xab: '★', 0xb2: '✧', 0xd7: '◂', 0xd8: '➢', 0xdf: '←', 0xe0: '→', 0xe8: '➔', 0xf0: '⇨', 0xfb: '✗', 0xfc: '✓', 0xfd: '☒', 0xfe: '☑'}
_SYMBOL = {0xb7: '•', 0xa7: '♣', 0xa8: '♦', 0xa9: '♥', 0xaa: '♠', 0xde: '⇒', 0xae: '→', 0xac: '←', 0xb0: '°', 0xb1: '±', 0xb4: '×', 0xb8: '÷', 0xa3: '≤', 0xb3: '≥', 0xb9: '≠', 0xbb: '≈', 0xbc: '…', 0xd7: '⋅', 0x2d: '−', 0x6d: 'µ', 0x61: 'α', 0x62: 'β',
           0x67: 'γ', 0x64: 'δ', 0x65: 'ε', 0x6c: 'λ', 0x70: 'π', 0x73: 'σ', 0x57: 'Ω', 0x44: 'Δ', 0x53: 'Σ', 0xa0: '€'}
_OT1 = {0: 'Γ', 1: 'Δ', 2: 'Θ', 3: 'Λ', 4: 'Ξ', 5: 'Π', 6: 'Σ', 7: 'Υ', 8: 'Φ', 9: 'Ψ', 10: 'Ω', 11: 'ff', 12: 'fi', 13: 'fl', 14: 'ffi', 15: 'ffl', 16: 'ı', 18: '`', 19: '´', 20: 'ˇ', 21: '˘', 22: '¯', 23: '˚', 24: '¸', 25: 'ß', 26: 'æ', 27: 'œ', 28: 'ø', 29: 'Æ',
        30: 'Œ', 31: 'Ø', 34: '”', 39: '’', 60: '¡', 62: '¿', 92: '“', 94: 'ˆ', 95: '˙', 96: '‘', 123: '–', 124: '—', 125: '˝', 126: '˜', 127: '¨'}
_CORK = {0: '`', 1: '´', 2: 'ˆ', 3: '˜', 4: '¨', 5: '˝', 6: '˚', 7: 'ˇ', 8: '˘', 9: '¯', 10: '˙', 11: '¸', 12: '˛', 13: '‚', 14: '‹', 15: '›', 16: '“', 17: '”', 18: '„', 19: '«', 20: '»', 21: '–', 22: '—', 25: 'ı', 27: 'ff', 28: 'fi', 29: 'fl', 30: 'ffi', 31: 'ffl', 39: '’', 96: '‘', 127: '-',
         **{128 + i: c for i, c in enumerate('ĂĄĆČĎĚĘĞĹĽŁŃŇŊŐŔŘŚŠŞŤŢŰŮŸŹŽŻ')}, 157: 'İ', 158: 'đ', 159: '§', **{160 + i: c for i, c in enumerate('ăąćčďěęğĺľłńňŋőŕřśšşťţűůÿźžż')}, 189: '¡', 190: '¿', 191: '£', **{c: chr(c) for c in range(192, 255)}, 215: 'Œ', 223: 'SS', 247: 'œ', 255: 'ß'}
_ACCENTS = {'\u00a8': '\u0308', '\u00b4': '\u0301', '`': '\u0300', '\u02cb': '\u0300', '\u02ca': '\u0301', '\u02c6': '\u0302', '^': '\u0302', '\u02dc': '\u0303', '~': '\u0303', '\u02c7': '\u030c', '\u02d8': '\u0306', '\u00af': '\u0304', '\u02c9': '\u0304', '\u02da': '\u030a',
            '\u00b0': '\u030a', '\u00b8': '\u0327', '\u02db': '\u0328', '\u02d9': '\u0307', '\u02dd': '\u030b', '\u0308': '\u0308', '\u0301': '\u0301', '\u0300': '\u0300', '\u0302': '\u0302', '\u0303': '\u0303', '\u030a': '\u030a', '\u0327': '\u0327', '\u030c': '\u030c'}


def _codec():
    from pypdf import _codecs
    return _codecs


_MADE = re.compile(r'(?:uni((?:[0-9A-Fa-f]{4})+)|u([0-9A-Fa-f]{4,6}))$')


def glyph_text(name):
    """The letters behind the name of a glyph ("adieresis", "f_i", "uni20AC", "one.oldstyle"), or None."""
    glyphs = _codec().adobe_glyphs
    if '/' + name in glyphs:
        return glyphs['/' + name]
    base = name.split('.', 1)[0]
    if not base:
        return None
    out = ''
    for part in base.split('_'):
        t = glyphs.get('/' + part) or glyphs.get('/' + part + 'arabic')
        if t is None:
            m = _MADE.match(part)
            if m:
                code = m[1] or m[2]
                try:
                    t = ''.join(chr(int(code[i:i + 4], 16)) for i in range(0, len(code), 4)) if m[1] else chr(int(code, 16))
                except (ValueError, OverflowError):
                    return None
            else:
                for tail in ('small', 'oldstyle', 'inferior', 'superior'):
                    if part.endswith(tail) and '/' + part[:-len(tail)] in glyphs:
                        t = glyphs['/' + part[:-len(tail)]]
        if t is None:
            return None
        out += t
    return out or None


def _numbered(name, code, ansi):
    """Fonts whose glyphs have only numbers for names ("G41", "c65", "65", "g0041"): the number is mostly the letter."""
    m = re.match(r'(?:([Gg])([0-9A-Fa-f]{2,4})|[CcaA]?(\d{2,4})|(?:cid|glyph|char|index)_?(\d{1,5}))$', name)
    if not m:
        return None
    n = int(m[2], 16) if m[1] and len(m[2]) in (2, 4) else int(m[3] or m[4]) if m[3] or m[4] else 0
    return ansi[n] if 32 <= n < 256 and ansi[n] > ' ' and not 0x7f <= ord(ansi[n]) < 0xa0 else chr(n) if 256 <= n < 0x3000 else None


# ---- the tables inside font files --------------------------------------------------------------------------------------
def _u16(b, i):
    return b[i] << 8 | b[i + 1]


def _u32(b, i):
    return int.from_bytes(b[i:i + 4], 'big')


def truetype_glyphs(data):
    """{glyph: letter} and {code: glyph} from the "cmap" and "post" tables of a TrueType or OpenType file."""
    letters, codes = {}, {}
    if len(data) < 12:
        return letters, codes
    tables = {}
    for i in range(min(_u16(data, 4), 64)):
        at = 12 + 16 * i
        if at + 16 <= len(data):
            tables[data[at:at + 4]] = (_u32(data, at + 8), _u32(data, at + 12))
    if b'cmap' in tables:
        start = tables[b'cmap'][0]
        found = []
        for i in range(min(_u16(data, start + 2), 40) if start + 4 <= len(data) else 0):
            at = start + 4 + 8 * i
            if at + 8 <= len(data):
                found.append((_u16(data, at), _u16(data, at + 2), start + _u32(data, at + 4)))
        for kind in ((3, 10), (0, 4), (0, 6), (3, 1), (0, 3), (0, 1), (0, 0), (0, 2), (3, 0), (1, 0)):
            for a, b, at in found:
                if (a, b) != kind:
                    continue
                for code, gid in _cmap_rows(data, at):
                    if a == 3 and b == 0:
                        codes.setdefault(code & 0xff, gid)
                    elif a == 1:
                        codes.setdefault(code, gid)
                        ch = _codec().charset_encoding['/MacRomanEncoding'][code] if code < 256 else ''
                        if ch:
                            letters.setdefault(gid, ch)
                    elif 32 <= code < 0x110000:
                        old = letters.get(gid)
                        if old is None or 0xe000 <= ord(old) < 0xf900:
                            letters[gid] = chr(code)
    if b'post' in tables:
        at, size = tables[b'post']
        if at + 34 <= len(data) and _u32(data, at) == 0x20000:
            n = min(_u16(data, at + 32), 65535)
            where, end, names = at + 34 + 2 * n, min(len(data), at + size), []
            while where < end:
                k = data[where]
                names.append(data[where + 1:where + 1 + k])
                where += 1 + k
            for gid in range(n):
                if at + 36 + 2 * gid > len(data):
                    break
                k = _u16(data, at + 34 + 2 * gid) - 258
                if gid not in letters and 0 <= k < len(names):
                    t = glyph_text(names[k].decode('latin-1'))
                    if t:
                        letters[gid] = t
    return letters, codes


def _cmap_rows(d, at):
    """(code, glyph) rows of one "cmap" table."""
    if at + 6 > len(d):
        return
    kind = _u16(d, at)
    if kind == 0:
        for c in range(256):
            if at + 6 + c < len(d) and d[at + 6 + c]:
                yield c, d[at + 6 + c]
    elif kind == 4 and at + 14 <= len(d):
        n = _u16(d, at + 6) // 2
        ends, starts, deltas, offs = at + 14, at + 16 + 2 * n, at + 16 + 4 * n, at + 16 + 6 * n
        if offs + 2 * n > len(d):
            return
        for i in range(n):
            a, b, delta, off = _u16(d, starts + 2 * i), _u16(d, ends + 2 * i), _u16(d, deltas + 2 * i), _u16(d, offs + 2 * i)
            for c in range(a, min(b, 0xfffe) + 1):
                if off:
                    p = offs + 2 * i + off + 2 * (c - a)
                    g = _u16(d, p) if p + 2 <= len(d) else 0
                    g = (g + delta) & 0xffff if g else 0
                else:
                    g = (c + delta) & 0xffff
                if g:
                    yield c, g
    elif kind == 6 and at + 10 <= len(d):
        first, n = _u16(d, at + 6), _u16(d, at + 8)
        for i in range(n):
            if at + 12 + 2 * i <= len(d) and _u16(d, at + 10 + 2 * i):
                yield first + i, _u16(d, at + 10 + 2 * i)
    elif kind == 12 and at + 16 <= len(d):
        for i in range(min(_u32(d, at + 12), 100000)):
            p = at + 16 + 12 * i
            if p + 12 > len(d):
                return
            a, b, g = _u32(d, p), _u32(d, p + 4), _u32(d, p + 8)
            for c in range(a, min(b, a + 70000) + 1):
                yield c, g + c - a


def _cff_index(d, at):
    n = _u16(d, at)
    if not n:
        return [], at + 2
    size = d[at + 2]
    if not 1 <= size <= 4:
        raise IndexError('cff')
    offs = [int.from_bytes(d[at + 3 + size * i:at + 3 + size * (i + 1)], 'big') for i in range(n + 1)]
    base = at + 2 + size * (n + 1)
    return [d[base + offs[i]:base + offs[i + 1]] for i in range(n)], base + offs[-1]


def _cff_dict(d):
    out, args, i = {}, [], 0
    while i < len(d):
        b = d[i]
        i += 1
        if b <= 21:
            if b == 12 and i < len(d):
                b = 1200 + d[i]
                i += 1
            out[b] = args
            args = []
        elif b == 28:
            args.append(_u16(d, i))
            i += 2
        elif b == 29:
            args.append(int.from_bytes(d[i:i + 4], 'big', signed=True))
            i += 4
        elif b == 30:
            while i < len(d) and d[i] & 15 != 15:
                i += 1
            i += 1
            args.append(0)
        elif 32 <= b <= 246:
            args.append(b - 139)
        elif 247 <= b <= 250:
            args.append((b - 247) * 256 + d[i] + 108)
            i += 1
        elif 251 <= b <= 254:
            args.append(-(b - 251) * 256 - d[i] - 108)
            i += 1
    return out


def cff_glyphs(data):
    """The names of the glyphs of a CFF font by number, and {code: name} of its own encoding. A font with bare numbers gives no names."""
    names, codes = {}, {}
    try:
        _, at = _cff_index(data, data[2])
        tops, at = _cff_index(data, at)
        strings, _ = _cff_index(data, at)
        top = _cff_dict(tops[0])
        if 1230 in top:
            return names, codes
        n = _u16(data, top[17][0])
        std = _cff_strings()

        def name(sid):
            if sid < len(std):
                return std[sid]
            return strings[sid - 391].decode('latin-1') if 0 <= sid - 391 < len(strings) else ''
        at = top.get(15, [0])[0]
        if at > 2:
            kind, at, gid = data[at], at + 1, 1
            while gid < n and at + 1 < len(data):
                first = _u16(data, at)
                at += 2
                more = 0
                if kind == 1:
                    more = data[at]
                    at += 1
                elif kind == 2:
                    more = _u16(data, at)
                    at += 2
                for k in range(more + 1):
                    names[gid] = name(first + k)
                    gid += 1
        elif at == 0:
            for gid in range(1, min(n, 229)):
                names[gid] = name(gid)
        at = top.get(16, [0])[0]
        if at > 1:
            kind, count, at, gid = data[at], data[at + 1], at + 2, 1
            if kind & 127 == 0:
                for k in range(count):
                    codes[data[at + k]] = names.get(gid + k, '')
            else:
                for k in range(count):
                    first, more = data[at + 2 * k], data[at + 2 * k + 1]
                    for c in range(first, first + more + 1):
                        codes[c] = names.get(gid, '')
                        gid += 1
                count *= 2
            if kind & 128:          # letters with a second code
                at += count
                for k in range(data[at]):
                    codes[data[at + 1 + 3 * k]] = name(_u16(data, at + 2 + 3 * k))
        elif at == 0:
            back = {v: k for k, v in names.items()}
            for c, t in enumerate(_codec().charset_encoding['/StandardEncoding']):
                for nm in _names_of(t):
                    if nm in back:
                        codes[c] = nm
    except (IndexError, ValueError, KeyError, TypeError):
        pass
    return names, codes


_NAMES = {}


def _names_of(t):
    if not _NAMES:
        for k, v in _codec().adobe_glyphs.items():
            _NAMES.setdefault(v, []).append(k[1:])
    return _NAMES.get(t, ())


_CFF = []


def _cff_strings():
    """The first standard names of CFF fonts (Appendix A of its description); the rare rest is not needed for text."""
    if not _CFF:
        _CFF.extend(('.notdef space exclam quotedbl numbersign dollar percent ampersand quoteright parenleft parenright asterisk plus comma hyphen period slash zero one two three four five six seven eight nine colon semicolon less equal greater '
                     'question at A B C D E F G H I J K L M N O P Q R S T U V W X Y Z bracketleft backslash bracketright asciicircum underscore quoteleft a b c d e f g h i j k l m n o p q r s t u v w x y z braceleft bar braceright asciitilde '
                     'exclamdown cent sterling fraction yen florin section currency quotesingle quotedblleft guillemotleft guilsinglleft guilsinglright fi fl endash dagger daggerdbl periodcentered paragraph bullet quotesinglbase quotedblbase '
                     'quotedblright guillemotright ellipsis perthousand questiondown grave acute circumflex tilde macron breve dotaccent dieresis ring cedilla hungarumlaut ogonek caron emdash AE ordfeminine Lslash Oslash OE ordmasculine ae '
                     'dotlessi lslash oslash oe germandbls onesuperior logicalnot mu trademark Eth onehalf plusminus Thorn onequarter divide brokenbar degree thorn threequarters twosuperior registered minus eth multiply threesuperior '
                     'copyright Aacute Acircumflex Adieresis Agrave Aring Atilde Ccedilla Eacute Ecircumflex Edieresis Egrave Iacute Icircumflex Idieresis Igrave Ntilde Oacute Ocircumflex Odieresis Ograve Otilde Scaron Uacute Ucircumflex '
                     'Udieresis Ugrave Yacute Ydieresis Zcaron aacute acircumflex adieresis agrave aring atilde ccedilla eacute ecircumflex edieresis egrave iacute icircumflex idieresis igrave ntilde oacute ocircumflex odieresis ograve otilde '
                     'scaron uacute ucircumflex udieresis ugrave yacute ydieresis zcaron exclamsmall Hungarumlautsmall dollaroldstyle dollarsuperior ampersandsmall Acutesmall parenleftsuperior parenrightsuperior twodotenleader onedotenleader '
                     'zerooldstyle oneoldstyle twooldstyle threeoldstyle fouroldstyle fiveoldstyle sixoldstyle sevenoldstyle eightoldstyle nineoldstyle commasuperior threequartersemdash periodsuperior questionsmall asuperior bsuperior '
                     'centsuperior dsuperior esuperior isuperior lsuperior msuperior nsuperior osuperior rsuperior ssuperior tsuperior ff ffi ffl parenleftinferior parenrightinferior Circumflexsmall hyphensuperior Gravesmall Asmall Bsmall '
                     'Csmall Dsmall Esmall Fsmall Gsmall Hsmall Ismall Jsmall Ksmall Lsmall Msmall Nsmall Osmall Psmall Qsmall Rsmall Ssmall Tsmall Usmall Vsmall Wsmall Xsmall Ysmall Zsmall').split())
        _CFF.extend([''] * (391 - len(_CFF)))
    return _CFF


def type1_codes(data):
    """{code: name} from the readable head of a Type 1 font ("dup 65 /A put")."""
    head = data.split(b'eexec', 1)[0]
    part = head.split(b'/Encoding', 1)
    if len(part) < 2:
        return {}
    return {int(a): b.decode('latin-1') for a, b in re.findall(rb'dup\s+(\d{1,3})\s*/([^\s/]+)\s+put', part[1]) if int(a) < 256 and b != b'.notdef'}


# ---- tables from codes to letters ---------------------------------------------------------------------------------------
_CMAP = re.compile(rb'<([0-9A-Fa-f\s]*)>|(begin\w+|end\w+)|(\[)|(\])|/([^\s/<>\[\]()]+)|(-?\d+)|(usecmap)|%[^\r\n]*')


class CMap:
    """A table inside the file that tells which codes there are and which letters (or glyph numbers) they mean."""

    def __init__(self, data=b'', clock=None):
        self.text, self.cids, self.cid_ranges, self.sizes, self.uses, self.down = {}, {}, [], {}, '', False
        if data:
            self._read(data, clock)

    @staticmethod
    def _letters(hexed):
        h = b''.join(hexed.split())
        if len(h) % 2:
            h += b'0'
        raw = bytes.fromhex(h.decode('ascii'))
        if len(raw) == 1:
            return chr(raw[0])
        return raw.decode('utf-16-be', 'ignore')

    def _read(self, data, clock):
        rows, mode, last_name, named = [], b'', '', False
        n = 0
        for m in _CMAP.finditer(data):
            n += 1
            if clock and not n & 1023:
                clock.look()
            k = m.lastindex
            if k == 6 and named and last_name == 'WMode':
                self.down = m[6] == b'1'
            named = k == 5
            if k == 2:
                word = m[2]
                if word.startswith(b'begin'):
                    mode, rows = word, []
                elif word.startswith(b'end') and mode:
                    self._table(mode, rows)
                    mode, rows = b'', []
            elif k == 5:
                last_name = m[5].decode('latin-1')
            elif k == 7:
                self.uses = last_name
            elif mode:
                if k == 1:
                    rows.append(m[1])
                elif k == 3:
                    rows.append(b'[')
                elif k == 4:
                    rows.append(b']')
                elif k == 6:
                    rows.append(int(m[6]))

    def _table(self, mode, rows):
        kind = mode[5:]
        i = 0
        try:
            if kind == b'codespacerange':
                for a, b in zip(rows[::2], rows[1::2]):
                    a, b = b''.join(a.split()), b''.join(b.split())
                    if a and len(a) == len(b):
                        self.sizes.setdefault((len(a) + 1) // 2, []).append((int(a, 16), int(b, 16)))
            elif kind == b'bfchar':
                while i + 1 < len(rows):
                    a, b = rows[i], rows[i + 1]
                    i += 2
                    if isinstance(a, bytes) and isinstance(b, bytes) and a.strip():
                        self.text[int(b''.join(a.split()), 16)] = self._letters(b)
            elif kind == b'bfrange':
                while i + 2 < len(rows):
                    a, b, c = rows[i], rows[i + 1], rows[i + 2]
                    if not (isinstance(a, bytes) and isinstance(b, bytes)) or b'[' in (a, b) or b']' in (a, b):
                        i += 1
                        continue
                    lo, hi = int(b''.join(a.split()) or b'0', 16), int(b''.join(b.split()) or b'0', 16)
                    hi = min(hi, lo + 65535)
                    i += 3
                    if c == b'[':
                        code = lo
                        while i < len(rows) and rows[i] != b']':
                            if code <= hi and isinstance(rows[i], bytes):
                                self.text[code] = self._letters(rows[i])
                            code += 1
                            i += 1
                        i += 1
                    elif isinstance(c, bytes):
                        t = self._letters(c)
                        if t:
                            head, tail = t[:-1], ord(t[-1])
                            for code in range(lo, hi + 1):
                                if tail + code - lo > 0x10ffff:
                                    break
                                self.text[code] = head + chr(tail + code - lo)
            elif kind == b'cidrange':
                for a, b, c in zip(rows[::3], rows[1::3], rows[2::3]):
                    a = b''.join(a.split())
                    self.cid_ranges.append((len(a) // 2, int(a, 16), int(b''.join(b.split()), 16), int(c)))
            elif kind == b'cidchar':
                for a, c in zip(rows[::2], rows[1::2]):
                    self.cids[int(b''.join(a.split()), 16)] = int(c)
        except (ValueError, TypeError, AttributeError):
            pass

    def cid(self, code):
        if code in self.cids:
            return self.cids[code]
        for _, a, b, c in self.cid_ranges:
            if a <= code <= b:
                return c + code - a
        return 0 if self.cids or self.cid_ranges else code


# ---- fonts ---------------------------------------------------------------------------------------------------------------
_BOLD = re.compile(r'bold|black|heavy|demi|semib|extrab|ultrab|poster|fett|-(?:bd|sb|hv)\b|cmbx|cmssbx|sfbx|sfsx|ecbx', re.I)
_ITALIC = re.compile(r'ital|obliq|slant|kursiv|cmti|cmsl|cmmi|sfti|ecti|-(?:it|bi)\b', re.I)
_MATH = re.compile(r'^(?:cmmi|cmsy|cmex|msam|msbm|eufm|rsfs|mtsy|mtmi|mtex|esint|stmary|wasy|cmbsy|lmmath|cambriamath|stixmath|xitsmath)', re.I)
_EAST = (('UCS2', 'utf-16-be'), ('UTF16', 'utf-16-be'), ('GBK', 'gb18030'), ('GB-EUC', 'gb2312'), ('GBpc', 'gb2312'), ('GB', 'gb18030'), ('B5pc', 'big5'), ('ETen', 'cp950'), ('HKscs', 'big5hkscs'), ('B5', 'cp950'), ('CNS', 'euc_tw'), ('RKSJ', 'cp932'), ('90pv', 'cp932'),
         ('EUC', 'euc_jp'), ('KSCms', 'cp949'), ('KSC', 'euc_kr'))


class Font:
    """One font of the file: from the bytes of a text command to letters with their widths (in thousandths of the size)."""

    def __init__(self, d, clock):
        self.clock = clock
        self.kind = str(_get(d, '/Subtype', '')).lstrip('/')
        name = _get(d, '/BaseFont', '')
        self.name = re.sub(r'^[A-Z]{6}\+', '', str(name).lstrip('/')) if isinstance(name, str) else ''
        self.two, self.down, self.cmap, self.scale, self.unknown, self.codec = False, False, None, 1.0, 0, ''
        self.em = 1.0
        what = _dict(d.get('/FontDescriptor'))
        self.space = 0.0
        to = _get(d, '/ToUnicode')
        self.to = None
        self.direct = isinstance(to, str) and to.startswith('/Identity')        # the codes are the letters themselves
        if hasattr(to, 'get_data'):
            self.to = CMap(to.get_data(), clock)
        self.table = {}
        if self.kind == 'Type0':
            what = self._composite(d)
        else:
            self._simple(d, what)
        flags = int(_number(what.get('/Flags'), 0))
        self.bold = bool(_BOLD.search(self.name)) or bool(flags & 1 << 18) or _number(what.get('/FontWeight'), 400) >= 600 or _number(what.get('/StemV'), 80) >= 130
        self.italic = bool(_ITALIC.search(self.name)) or bool(flags & 64) or abs(_number(what.get('/ItalicAngle'), 0)) > 3
        self.fixed = bool(flags & 1) or 'cour' in self.name.lower() or 'mono' in self.name.lower()
        self.math = bool(_MATH.match(self.name))
        up, down = _number(what.get('/Ascent'), 0), _number(what.get('/Descent'), 0)
        self.up = up / 1000 if 400 <= up <= 1300 else 0.75
        self.low = -abs(down) / 1000 if 50 <= abs(down) <= 600 else -0.22

    # -- fonts with one byte for a letter
    def _simple(self, d, what):
        sets = _codec().charset_encoding
        enc = _get(d, '/Encoding')
        base_name, changes = '', {}
        if isinstance(enc, str):
            base_name = str(enc)
        elif isinstance(enc, dict):
            base_name = str(_get(enc, '/BaseEncoding', ''))
            code = 0
            for x in _list(enc.get('/Differences')):
                x = _plain(x)
                if isinstance(x, str):
                    if 0 <= code < 256:
                        changes[code] = x.lstrip('/')
                    code += 1
                elif isinstance(x, (int, float)):
                    code = int(x)
        low = self.name.lower()
        flags = int(_number(what.get('/Flags'), 0))
        symbolic = bool(flags & 4)
        wings, symbol = 'wingding' in low, low.startswith('symbol') or low == 'symbolmt'
        own, letters, gids = {}, {}, {}
        needs = not (self.to and self.to.text) or len(self.to.text) < 3
        if needs and not base_name:
            own, letters, gids = self._from_file(what)
        base = {}
        if base_name in sets:
            base = dict(enumerate(sets[base_name]))
            if base_name == '/WinAnsiEncoding':
                base.update((code, '•') for code in (127, 129, 141, 143, 144, 157))     # the rule for codes without a letter
        elif wings:
            base = dict(_WINGS)
        elif symbol:
            base = dict(enumerate(sets['/Symbol']))
        elif low.startswith('zapfdingbats'):
            base = dict(enumerate(sets['/ZapfDingbats']))
        elif own:
            base = {}
        elif self.kind == 'TrueType' or symbolic:
            base = dict(enumerate(sets['/WinAnsiEncoding']))
        else:
            base = dict(enumerate(sets['/StandardEncoding']))
        for code, nm in own.items():
            t = glyph_text(nm) or _numbered(nm, code, sets['/WinAnsiEncoding']) or ''
            if t:
                base[code] = t
        if letters and not own and self.kind == 'TrueType' and not base_name:
            for code in range(256):
                t = letters.get(gids.get(code, 0))
                if t:
                    base[code] = t
        tex = self._tex(changes) if self.kind == 'Type3' else None
        ansi = sets['/WinAnsiEncoding']
        for code, nm in changes.items():
            if nm == '.notdef':
                base[code] = ''
            elif tex is not None:
                base[code] = tex.get(code) or (chr(code) if 32 < code < 127 else '\ufffd')
            else:
                base[code] = glyph_text(nm) or _numbered(nm, code, ansi) or '\ufffd'
        widths, first, miss = _list(d.get('/Widths')), int(_number(d.get('/FirstChar'), 0)), _number(what.get('/MissingWidth'), 0)
        scale = 1.0
        if self.kind == 'Type3':
            m = [_number(x, 0) for x in _list(d.get('/FontMatrix'))]
            m = m if len(m) == 6 and m[0] else [0.001, 0, 0, 0.001, 0, 0]
            scale = abs(m[0]) * 1000
            box = [_number(x, 0) for x in _list(d.get('/FontBBox'))]
            tall = abs(box[3] - box[1]) if len(box) == 4 else 0
            tall = tall or max([_number(_plain(x), 0) for x in widths[:256]] or [0])
            self.em = abs(m[3] or m[0]) * tall or 1.0
        core = self._core(low) if not widths else None
        back = self.to.text if self.to else {}
        wide = [scale * _number(_plain(x), 0) for x in widths[:256]]
        rest = miss or (sum(wide) / len(wide) if wide and any(wide) else 500)
        for code in range(256):
            t = back.get(code)
            if t is None or t in ('\x00', '\ufffd'):
                t = base.get(code, '')
            t = self._tidy(t, code, wings, symbol)
            if core:
                k = base.get(code) or t
                w = core.get(' ' if k == '\xa0' or t == ' ' else '-' if k == '\xad' else k, core.get('default', 500))
            elif 0 <= code - first < len(wide):
                w = wide[code - first]
            else:
                w = rest if wide else 500
            self.table[code] = (t, w, code == 32)
        self.space = next((w for t, w, s in self.table.values() if t == ' ' and w > 0), 0.0) / 1000

    @staticmethod
    def _tex(changes):
        """Old TeX files draw their letters as small pictures with names without a meaning; then the code itself is the letter, in one of TeX's two orders."""
        names = [n for n in changes.values() if n != '.notdef']
        if not names or sum(1 for n in names if n.isdigit() or n not in ('a', 'b') and glyph_text(n) and len(n) != 2) * 2 > len(names):
            return None
        codes = {c for c, n in changes.items() if n != '.notdef'}
        cork = any(c > 127 for c in codes) or any(27 <= c <= 31 for c in codes) and not any(11 <= c <= 15 for c in codes)
        return _CORK if cork else _OT1

    def _tidy(self, t, code, wings=False, symbol=False):
        if len(t) == 1 and 0xe000 <= ord(t) < 0xf900:
            k = ord(t) - 0xf000
            t = (_WINGS.get(k, '▪') if wings else _SYMBOL.get(k) or (chr(k) if 32 <= k < 127 else '')) if 0 <= k < 256 else '\ufffd'
            return t or '\ufffd'
        if wings and code in _WINGS and len(t) == 1 and ord(t) < 256:
            return _WINGS[code]
        return t.translate(_TIDY) if t else ''

    def _from_file(self, what):
        """Names or letters of the glyphs from the font file inside the PDF."""
        own, letters, gids = {}, {}, {}
        try:
            for key in ('/FontFile', '/FontFile2', '/FontFile3'):
                f = _plain(what.get(key))
                if not hasattr(f, 'get_data'):
                    continue
                data = f.get_data()
                if key == '/FontFile':
                    own = type1_codes(data)
                elif key == '/FontFile2' or data[:4] in (b'OTTO', b'\x00\x01\x00\x00', b'true'):
                    letters, gids = truetype_glyphs(data)
                else:
                    own = cff_glyphs(data)[1]
        except Slow:
            raise
        except Exception:
            pass
        return own, letters, gids

    @staticmethod
    def _core(low):
        from pypdf._codecs.core_font_metrics import CORE_FONT_METRICS as metrics
        base = 'Courier' if 'cour' in low else 'Times' if 'times' in low or 'serif' in low and 'sans' not in low or 'roman' in low else 'Symbol' if low.startswith('symbol') else 'ZapfDingbats' if 'dingbat' in low else 'Helvetica'
        bold, ital = 'bold' in low, 'ital' in low or 'obliq' in low
        if base == 'Times':
            base = {(0, 0): 'Times-Roman', (1, 0): 'Times-Bold', (0, 1): 'Times-Italic', (1, 1): 'Times-BoldItalic'}[bold, ital]
        elif base in ('Courier', 'Helvetica'):
            base += '-' * (bold or ital) + 'Bold' * bold + 'Oblique' * ital
        return metrics[base].character_widths

    # -- fonts with two bytes (or more) for a letter
    def _composite(self, d):
        kids = _list(d.get('/DescendantFonts'))
        kid = _dict(kids[0]) if kids else {}
        what = _dict(kid.get('/FontDescriptor'))
        enc = _plain(d.get('/Encoding'))
        self.two = True
        self.identity = True
        if hasattr(enc, 'get_data'):
            self.cmap = CMap(enc.get_data(), self.clock)
            self.identity = not (self.cmap.cids or self.cmap.cid_ranges)
            self.down = self.cmap.down
            enc = self.cmap.uses or str(_get(enc, '/UseCMap', ''))
        name = str(enc or '').lstrip('/')
        self.down = self.down or name.endswith('-V')
        if name and not name.startswith('Identity'):
            self.codec = next((c for part, c in _EAST if part in name), '')
            self.identity = False
        self.wide, self.w = _number(kid.get('/DW'), 1000), {}
        row, i = _list(kid.get('/W')), 0
        while i < len(row):
            a = _plain(row[i])
            b = _plain(row[i + 1]) if i + 1 < len(row) else None
            if isinstance(b, list):
                for k, w in enumerate(b):
                    self.w[int(_number(a, 0)) + k] = _number(_plain(w), self.wide)
                i += 2
            elif i + 2 < len(row):
                a, b, w = int(_number(a, 0)), int(_number(b, 0)), _number(_plain(row[i + 2]), self.wide)
                for c in range(a, min(b, a + 70000) + 1):
                    self.w[c] = w
                i += 3
            else:
                break
        self.letters = {}
        if not (self.to and self.to.text) and not self.codec:
            self._cid_letters(kid, what)
            if not self.letters and str(_get(_dict(kid.get('/CIDSystemInfo')), '/Ordering', '')) in ('Japan1', 'GB1', 'CNS1', 'Korea1'):
                self.letters = {c: chr(31 + c) for c in range(1, 96)}       # the first numbers of these sets are the Latin letters
        self.table = {}
        t = self.to.text if self.to else {}
        for code, ch in t.items():
            if ch == ' ':
                w = self.w.get(self.cmap.cid(code) if self.cmap else code, self.wide)
                if w > 0:
                    self.space = w / 1000
                    break
        return what

    def _cid_letters(self, kid, what):
        """No table with letters: the font file itself may tell which glyph is which letter."""
        try:
            f = _plain(what.get('/FontFile2')) or _plain(what.get('/FontFile3'))
            if not hasattr(f, 'get_data'):
                return
            data = f.get_data()
            if data[:4] in (b'\x00\x01\x00\x00', b'true', b'OTTO'):
                letters, _ = truetype_glyphs(data)
            else:
                letters = {g: t for g, t in ((g, glyph_text(n)) for g, n in cff_glyphs(data)[0].items()) if t}
            way = _plain(kid.get('/CIDToGIDMap'))
            if hasattr(way, 'get_data'):
                raw = way.get_data()
                self.letters = {c: letters[g] for c, g in ((i // 2, _u16(raw, i)) for i in range(0, len(raw) - 1, 2)) if g in letters}
            else:
                self.letters = letters
        except Slow:
            raise
        except Exception:
            pass

    def _wide(self, code):
        """The letter of a long code; kept for the next time."""
        cid = self.cmap.cid(code) if self.cmap and not self.identity else code
        t = self.to.text.get(code) if self.to else None
        if t is None and self.codec:
            try:
                t = code.to_bytes(2 if code > 255 or self.codec == 'utf-16-be' else 1, 'big').decode(self.codec)
            except (UnicodeDecodeError, OverflowError):
                t = None
        if t is None:
            t = self.letters.get(cid)
        if t is None and self.direct and code > 31 and not 0xd800 <= code < 0xe000:
            t = chr(code)
        if t is None or t and not t.strip('\x00'):
            t = '\ufffd' if cid else ''
        low = self.name.lower()
        got = (self._tidy(t, cid, 'wingding' in low, low.startswith('symbol')), self.w.get(cid, self.wide), False)
        self.table[code] = got
        return got

    def glyphs(self, raw):
        """[(letters, width, is the space key)] of the bytes of a text command."""
        table = self.table
        if not self.two:
            return [table[c] for c in raw]
        out = []
        sizes = self.cmap.sizes if self.cmap else None
        if sizes and set(sizes) != {2} or self.codec and self.codec != 'utf-16-be':
            return self._mixed(raw, sizes)
        for i in range(0, len(raw) - 1, 2):
            code = raw[i] << 8 | raw[i + 1]
            g = table.get(code)
            out.append(g if g is not None else self._wide(code))
        return out

    def _mixed(self, raw, sizes):
        out, i, n = [], 0, len(raw)
        while i < n:
            size, code = 0, 0
            if sizes:
                for k in sorted(sizes):
                    code = int.from_bytes(raw[i:i + k], 'big')
                    if i + k <= n and any(a <= code <= b for a, b in sizes[k]):
                        size = k
                        break
            elif self.codec:
                size = 1 if raw[i] < 0x80 or self.codec == 'cp932' and 0xa0 < raw[i] < 0xe0 else 2
            size = size or (max(sizes) if sizes else 2)
            code = int.from_bytes(raw[i:i + size], 'big')
            g = self.table.get(code) or self._wide(code)
            out.append((g[0], g[1], size == 1 and code == 32))
            i += size
        return out


# ---- small helpers for objects of pypdf ---------------------------------------------------------------------------------
def _plain(x):
    """The object behind a reference; None for a broken one."""
    n = 0
    while x.__class__.__name__ == 'IndirectObject' and n < 8:
        x = x.get_object()
        n += 1
    return None if x is None or x.__class__.__name__ in ('NullObject', 'IndirectObject') else x


def _get(d, key, other=None):
    """An entry of a dictionary of the file, with the reference followed."""
    x = _plain(d.get(key))
    return other if x is None else x


def _dict(x):
    x = _plain(x)
    return x if isinstance(x, dict) else {}


def _list(x):
    x = _plain(x)
    return x if isinstance(x, list) else []


def _number(x, other):
    x = _plain(x)
    return float(x) if isinstance(x, (int, float)) and not isinstance(x, bool) and math.isfinite(x) else other


def _box(x):
    v = [_number(k, None) for k in _list(x)]
    if len(v) != 4 or None in v:
        return None
    return min(v[0], v[2]), min(v[1], v[3]), max(v[0], v[2]), max(v[1], v[3])


# ---- what stands on a page ------------------------------------------------------------------------------------------------
class Bit:
    """A piece of text without a gap. x runs along the line, y is the height of its base line, both seen in the direction of the text."""
    __slots__ = ('x0', 'x1', 'y', 'size', 'text', 'font', 'space', 'turn', 'mark', 'n', 'hidden', 'em')

    def __init__(self, x0, x1, y, size, text, font, space, turn, mark, n, hidden, em):
        self.x0, self.x1, self.y, self.size, self.text, self.font, self.space, self.turn, self.mark, self.n, self.hidden, self.em = x0, x1, y, size, text, font, space, turn, mark, n, hidden, em

    def __repr__(self):
        return 'Bit(%.0f-%.0f @%.0f %.1f %r%s)' % (self.x0, self.x1, self.y, self.size, self.text, ' _' if self.space else '')


class Page:
    def __init__(self, number, width, height):
        self.number, self.width, self.height = number, width, height
        self.bits, self.rules, self.boxes, self.pictures, self.dots = [], [], [], [], []
        self.unknown, self.letters, self.late, self.broken = 0, 0, False, ''


_TOKEN = re.compile(rb'[\x00\t\n\x0c\r ]*+(?:'
                    rb'([-+]*(?:\d+\.?\d*|\.\d+))'                                   # 1 a number
                    rb'|([A-Za-z\'"][A-Za-z0-9*]*)'                                  # 2 a command
                    rb'|/([^\x00\t\n\x0c\r \[\]()<>/%{}]*+)'                         # 3 a name
                    rb'|\(([^()\\]*+(?:\\[\s\S][^()\\]*+)*+)\)'                      # 4 text without brackets inside
                    rb'|<([0-9A-Fa-f\x00\t\n\x0c\r ]*+)>'                            # 5 text as numbers
                    rb'|(\[)|(\])|(<<)|(>>)|(\()|(%[^\r\n]*)|([^\x00\t\n\x0c\r ]))')
_ESCAPE = re.compile(rb'\\([0-7]{1,3}|\r\n|[\s\S])')
_ESCAPES = {b'n': b'\n', b'r': b'\r', b't': b'\t', b'b': b'\b', b'f': b'\f', b'\n': b'', b'\r': b'', b'\r\n': b''}
_INLINE = re.compile(rb'[\x00\t\n\x0c\r ]EI(?=[\x00\t\n\x0c\r /<\[(]|$)')


def _unescape(raw):
    def one(m):
        x = m[1]
        return bytes([int(x, 8) & 255]) if x[:1].isdigit() and x[:1] < b'8' else _ESCAPES.get(x, x)
    return _ESCAPE.sub(one, raw).replace(b'\r\n', b'\n') if b'\\' in raw else raw


def _nested(data, at):
    """Text with brackets inside: from the first bracket to its partner."""
    deep, i, n = 0, at, len(data)
    while i < n:
        c = data[i]
        if c == 92:
            i += 2
            continue
        if c == 40:
            deep += 1
        elif c == 41:
            deep -= 1
            if not deep:
                return _unescape(data[at + 1:i]), i + 1
        i += 1
    return _unescape(data[at + 1:]), n


def _times(m, n):
    a, b, c, d, e, f = m
    g, h, i, j, k, l = n
    return a * g + b * i, a * h + b * j, c * g + d * i, c * h + d * j, e * g + f * i + k, e * h + f * j + l


class _State:
    __slots__ = ('m', 'font', 'size', 'tc', 'tw', 'th', 'tl', 'rise', 'mode', 'clip')

    def __init__(self, m=(1, 0, 0, 1, 0, 0)):
        self.m, self.font, self.size, self.tc, self.tw, self.th, self.tl, self.rise, self.mode, self.clip = m, None, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0, None

    def copy(self):
        s = _State.__new__(_State)
        s.m, s.font, s.size, s.tc, s.tw, s.th, s.tl, s.rise, s.mode, s.clip = self.m, self.font, self.size, self.tc, self.tw, self.th, self.tl, self.rise, self.mode, self.clip
        return s


class Drawing:
    """Goes through the drawing commands of a page and writes down the text, the lines and the places of the pictures."""

    def __init__(self, book, page, clock):
        self.book, self.page, self.clock = book, page, clock
        self.steps, self.forms = 0, 0
        self.word = None            # the piece that is still open: [Bit, x of its end, direction, bold copy check]
        self.marks, self.mark, self.off, self.actual, self.edge = [], -1, 0, None, 0
        self.pending = None         # an accent that waits for its letter
        self.gap = False            # a space key was pressed since the last letter
        self.n, self.x0 = 0, 0.0

    # -- the commands
    def run(self, data, resources, state, deep=0):
        if deep > DEPTH:
            return
        s, saved = state, []
        tm = lm = (1.0, 0.0, 0.0, 1.0, 0.0, 0.0)
        args, outer, path, rects, round_ = [], [], [], [], []
        clip_next = False
        data = data.rstrip(_SPACE)              # otherwise the search would begin again at every single blank of a long empty end
        at, end, token = 0, len(data), _TOKEN
        fonts = _dict(resources.get('/Font'))
        here = None                 # where the pen is, for lines
        first = None
        while at < end:
            jump = -1
            for t in token.finditer(data, at):
                k = t.lastindex
                if k == 1:
                    try:
                        args.append(float(t[1]))
                    except ValueError:
                        args.append(float(t[1].lstrip(b'+-') or 0) * (-1 if t[1][:1] == b'-' else 1))
                    continue
                if k == 4:
                    args.append(_unescape(t[4]))
                    continue
                if k == 5:
                    h = t[5].translate(None, _SPACE)
                    args.append(bytes.fromhex((h + b'0' * (len(h) % 2)).decode('ascii')))
                    continue
                if k == 3:
                    args.append('/' + t[3].decode('latin-1'))
                    continue
                if k == 6 or k == 8:
                    outer.append(args)
                    args = []
                    continue
                if k == 7 or k == 9:
                    if outer:
                        inner, args = args, outer.pop()
                        args.append(inner)
                    continue
                if k == 10:
                    text, jump = _nested(data, t.end() - 1)
                    args.append(text)
                    break
                if k != 2:
                    continue
                op = t[2]
                if outer:           # a command cannot stand inside brackets: a broken list ends here, unless it only changes the spacing
                    if op in (b'Tc', b'Tw', b'Tz', b'Ts') and args:
                        args.pop()
                        continue
                    args, outer = outer[0] + [args], []
                self.steps += 1
                if not self.steps & 511:
                    self.clock.look()
                try:
                    if op == b'Tj' or op == b"'" or op == b'"':
                        if op != b'Tj':
                            if op == b'"' and len(args) >= 3:
                                s.tw, s.tc = args[0], args[1]
                            tm = lm = _times((1, 0, 0, 1, 0, -s.tl), lm)
                        if args and isinstance(args[-1], bytes):
                            tm = self.show([args[-1]], s, tm)
                    elif op == b'TJ':
                        if args:
                            tm = self.show(args[-1] if isinstance(args[-1], list) else args, s, tm)
                    elif op == b'Td':
                        tm = lm = _times((1, 0, 0, 1, args[-2], args[-1]), lm)
                    elif op == b'Tm':
                        tm = lm = tuple(args[-6:]) if len(args) >= 6 else tm
                    elif op == b'Tf':
                        s.size = args[-1]
                        s.font = self.book.font(fonts, args[-2], self.clock)
                    elif op == b'TD':
                        s.tl = -args[-1]
                        tm = lm = _times((1, 0, 0, 1, args[-2], args[-1]), lm)
                    elif op == b'T*':
                        tm = lm = _times((1, 0, 0, 1, 0, -s.tl), lm)
                    elif op == b'l':
                        if here and len(path) < RULES:
                            p = (args[-2], args[-1])
                            path.append((here, p))
                            here = p
                    elif op == b'm':
                        here = first = (args[-2], args[-1])
                    elif op == b're':
                        x, y, w, h = args[-4:]
                        if len(rects) < RULES:
                            rects.append((x, y, x + w, y + h))
                        here = first = (x, y)
                    elif op == b'c' or op == b'v' or op == b'y':
                        if len(round_) < 64:
                            round_ += [here or (args[-2], args[-1]), (args[-2], args[-1])]
                        here = (args[-2], args[-1])
                    elif op == b'h':
                        if here and first and here != first and len(path) < RULES:
                            path.append((here, first))
                        here = first
                    elif op == b'q':
                        if len(saved) < 2000:
                            saved.append(s)
                            s = s.copy()
                    elif op == b'Q':
                        if saved:
                            s = saved.pop()
                    elif op == b'cm':
                        s.m = _times(tuple(args[-6:]), s.m)
                    elif op == b'BT':
                        tm = lm = (1.0, 0.0, 0.0, 1.0, 0.0, 0.0)
                    elif op == b'Tc':
                        s.tc = args[-1]
                    elif op == b'Tw':
                        s.tw = args[-1]
                    elif op == b'Tz':
                        s.th = args[-1] / 100
                    elif op == b'TL':
                        s.tl = args[-1]
                    elif op == b'Ts':
                        s.rise = args[-1]
                    elif op == b'Tr':
                        s.mode = int(args[-1])
                    elif op in (b'S', b's', b'f', b'F', b'f*', b'B', b'B*', b'b', b'b*', b'n'):
                        if op in (b's', b'b', b'b*') and here and first and here != first:
                            path.append((here, first))
                        if op != b'n' and not self.off and (path or rects):
                            self.lines(path, rects, s, op in (b'f', b'F', b'f*'))
                        if op != b'n' and op != b'S' and op != b's' and not self.off and (4 <= len(round_) <= 40 or len(rects) == 1 and not path):
                            self.dot(round_ or [rects[0][:2], rects[0][2:]], s)
                        if clip_next:
                            self.clip(path, rects, s)
                        clip_next, path, rects, round_, here, first = False, [], [], [], None, None
                    elif op == b'W' or op == b'W*':
                        clip_next = True
                    elif op == b'Do':
                        self.thing(args[-1], resources, s, deep)
                    elif op == b'BDC' or op == b'BMC':
                        self.begin(op, args, resources)
                    elif op == b'EMC':
                        self.finish()
                    elif op == b'BI':
                        m = re.compile(rb'\bID[\x00\t\n\x0c\r ]').search(data, t.end())
                        stop = _INLINE.search(data, m.end()) if m else None
                        self.picture(s)
                        args = []
                        jump = stop.end() if stop else end
                        break
                    elif op == b'gs':
                        self.look_up(resources, args[-1], s)
                except (IndexError, TypeError, ValueError, ZeroDivisionError, OverflowError):
                    pass            # one broken command: the next one goes on
                if len(self.page.bits) > BITS:
                    raise Slow()
                args = []
            else:
                break
            at = jump
        self.close()

    def look_up(self, resources, name, s):
        g = _dict(_dict(resources.get('/ExtGState')).get(name))
        f = _list(g.get('/Font'))
        if len(f) == 2:
            s.size = _number(f[1], s.size)
            s.font = self.book.font({'/x': f[0]}, '/x', self.clock)

    # -- marked parts: hidden layers, text that stands for something else, running heads
    def begin(self, op, args, resources):
        name = args[0] if args and isinstance(args[0], str) else ''
        info = args[-1] if op == b'BDC' and len(args) > 1 else None
        ref = None
        if isinstance(info, str):
            table = _dict(resources.get('/Properties'))
            ref = table.get(info)
            info = _dict(ref)
        elif isinstance(info, list):
            info = {info[i]: info[i + 1] for i in range(0, len(info) - 1, 2) if isinstance(info[i], str)}
        info = info if isinstance(info, dict) else {}
        was = (self.mark, self.off, self.actual, self.edge)
        self.marks.append(was)
        if name == '/OC' and self.book.hidden(ref, info):
            self.off += 1
        n = _number(info.get('/MCID'), -1)
        if n >= 0:
            self.mark = int(n)
        if name == '/Artifact':
            self.edge = 2 if _get(info, '/Type') == '/Pagination' or _get(info, '/Subtype') in ('/Header', '/Footer', '/Watermark') else max(1, self.edge)
        said = _get(info, '/ActualText')
        if said is not None and self.actual is None:
            self.actual = [_said(said)]

    def finish(self):
        if self.marks:
            before = self.actual
            self.mark, self.off, self.actual, self.edge = self.marks.pop()
            if before is not None and self.actual is None:
                self.close()

    # -- text
    def show(self, parts, s, tm):
        font, size = s.font, s.size
        if font is None:
            font = self.book.plain()
        th, tc, tw = s.th, s.tc, s.tw
        a, b, c, d, e, f = tm
        g, h, i, j, k, l = s.m
        # the way of the text on the page, for one unit of text space
        ax, ay = a * g + b * i, a * h + b * j
        ux, uy = c * g + d * i, c * h + d * j
        ox, oy = e * g + f * i + k, e * h + f * j + l
        if s.rise:
            ox += s.rise * ux
            oy += s.rise * uy
        if size < 0:                # the same as text turned by half a circle
            size, ax, ay, ux, uy, tc, tw, a, b = -size, -ax, -ay, -ux, -uy, -tc, -tw, -a, -b
        long = math.hypot(ax, ay)
        em = abs(size) * math.hypot(ux, uy) * font.em
        x = 0.0                     # how far the pen went, in text space
        unit = size * th / 1000
        if font.down:
            return self._show_down(parts, s, tm, (ax, ay, ux, uy, ox, oy), em)
        hide = self.off or not long or not em
        if hide:
            for p in parts:
                if isinstance(p, bytes):
                    for _, w, sp in font.glyphs(p):
                        x += w * unit + (tc + (tw if sp else 0)) * th
                elif isinstance(p, float):
                    x -= p * unit
            return tm[0], tm[1], c, d, e + x * a, f + x * b
        ex, ey = ax / long, ay / long
        turn = 0 if abs(ey) < 0.02 and ex > 0 else round(math.degrees(math.atan2(ey, ex)))
        if turn == 0:
            base, px, step = oy, ox, long
        else:
            base, px, step = oy * ex - ox * ey, ox * ex + oy * ey, long
        for p in parts:
            if p.__class__ is bytes:
                for t, w, sp in font.glyphs(p):
                    w *= unit
                    if self.actual is not None:
                        t = self._instead(t, px + (x + w) * step, base, em)
                    if t:
                        x0, x1 = px + x * step, px + (x + w) * step
                        if x1 < x0:
                            x0, x1 = x1, x0
                        if t == ' ':
                            if self.pending:
                                self.flush()
                            self.gap = True
                        else:
                            self.letter(t, x0, x1, base, em, font, turn, s, ox + x * ax, oy + x * ay)
                    x += w + (tc + tw if sp else tc) * th
            elif p.__class__ is float:
                x -= p * unit
        return tm[0], tm[1], c, d, e + x * a, f + x * b

    def _show_down(self, parts, s, tm, way, em):
        """Writing from top to bottom: every sign stands alone, below the one before."""
        a, b, c, d, e, f = tm
        ax, ay, ux, uy, ox, oy = way
        y = 0.0
        for p in parts:
            if isinstance(p, bytes):
                for t, w, sp in s.font.glyphs(p):
                    X, Y = ox + y * ux, oy + y * uy
                    if t and t != ' ' and not self.off:
                        self.letter(t, X - em / 2, X + em / 2, Y - em, em, s.font, 0, s, X, Y)
                    y -= s.size - s.tc - (s.tw if sp else 0)
            elif isinstance(p, float):
                y -= p * s.size / 1000
        return a, b, c, d, e + y * c, f + y * d

    def _instead(self, t, x1, y, em):
        """The file says itself what these signs mean: the first one brings the whole text, the others only their width."""
        said, self.actual[0] = self.actual[0], ''
        if said == '\u00ad' and t in ('', ' '):
            return ''               # a browser marks where it could have cut a word
        if len(said) > 1:
            said = said.replace('\u00ad', '')
        w = self.word
        if not said and w and abs(w.y - y) < em * 0.3 and w.x1 < x1 < w.x1 + 2 * em:
            w.x1 = x1
        return said

    def letter(self, t, x0, x1, y, em, font, turn, s, X, Y):
        page, w = self.page, self.word
        clip = s.clip
        if clip and turn == 0 and not (clip[0] - 1 <= X + (x1 - x0) * 0.5 <= clip[2] + 1 and clip[1] - 1 <= Y + em * 0.3 <= clip[3] + 1 + em * 0.3):
            return
        page.letters += 1
        if t == '\ufffd':
            page.unknown += 1
        look = (s.mode == 3) + 2 * self.edge
        if t in _ACCENTS:
            mid = (x0 + x1) / 2
            if w is not None and not self.gap and w.turn == turn and self.x0 < mid < w.x1 and abs(w.y - y) < 0.6 * em and self._over(w.text[-1:], t):
                w.text = w.text[:-1] + self._over(w.text[-1:], t)      # the accent is drawn over the letter before it
                return
            self.flush()
            self.pending = (t, x0, x1, y, em, font, turn, look)
            return
        if self.pending is not None:
            p = self.pending
            mid = (p[1] + p[2]) / 2
            whole = p[6] == turn and x0 - 0.05 * em < mid < x1 + 0.05 * em and abs(p[3] - y) < 0.6 * em and self._over(t, p[0])
            if whole:
                self.pending, t = None, whole
            else:
                self.flush()
                w = self.word
        self.put(t, x0, x1, y, em, font, turn, look)

    @staticmethod
    def _over(t, accent):
        """Letter and accent as one letter, or None."""
        if len(t) != 1 or not t.isalpha():
            return None
        t = {'\u0131': 'i', '\u0237': 'j'}.get(t, t)
        whole = unicodedata.normalize('NFC', t + _ACCENTS[accent])
        return whole if len(whole) == 1 else None

    def flush(self):
        """An accent that found no letter is a sign like others."""
        p = self.pending
        if p is not None:
            self.pending = None
            self.put(*p)

    def put(self, t, x0, x1, y, em, font, turn, look):
        w = self.word
        if w is not None:
            if w.turn == turn and abs(w.y - y) < 0.08 * em and 0.8 < em / (w.size or 1) < 1.25:
                gap = x0 - w.x1
                if not self.gap and -0.35 * em < gap < 0.07 * em:
                    if x0 - self.x0 < 0.1 * em and w.text.endswith(t) and x1 - x0 > 0.15 * em:
                        return      # the same letter once more on the same place: made-up bold type
                    w.text += t
                    self.x0 = x0
                    if x1 > w.x1:
                        w.x1 = x1
                    return
                if not self.gap and abs(x0 - self.x0) < 0.1 * em and w.text.endswith(t):
                    return
            self.close()
        self.n += 1
        self.x0 = x0
        self.word = Bit(x0, x1, y, em, t, font, self.gap, turn, self.mark, self.n, look, em)
        self.gap = False

    def close(self):
        self.flush()
        w = self.word
        if w is not None:
            self.page.bits.append(w)
            self.word = None

    # -- lines, boxes, pictures
    def lines(self, path, rects, s, filled):
        page, m = self.page, s.m
        if len(page.rules) > RULES:
            return
        clip = s.clip

        def put(x, y):
            return x * m[0] + y * m[2] + m[4], x * m[1] + y * m[3] + m[5]
        for (p, q) in path:
            (x0, y0), (x1, y1) = put(*p), put(*q)
            if abs(x0 - x1) < 1 or abs(y0 - y1) < 1:
                self._rule(min(x0, x1), min(y0, y1), max(x0, x1), max(y0, y1), clip)
        for r in rects:
            (x0, y0), (x1, y1) = put(r[0], r[1]), put(r[2], r[3])
            x0, x1, y0, y1 = min(x0, x1), max(x0, x1), min(y0, y1), max(y0, y1)
            if x1 - x0 < 3.2 or y1 - y0 < 3.2:
                self._rule(x0, y0, x1, y1, clip)
            elif filled:
                if len(page.boxes) < RULES:
                    page.boxes.append((x0, y0, x1, y1))
            else:
                for z in ((x0, y0, x1, y0), (x0, y1, x1, y1), (x0, y0, x0, y1), (x1, y0, x1, y1)):
                    self._rule(*z, clip)
        if filled and len(path) >= 3:
            pts = [put(*p) for p, _ in path] + [put(*path[-1][1])]
            x0, x1, y0, y1 = min(p[0] for p in pts), max(p[0] for p in pts), min(p[1] for p in pts), max(p[1] for p in pts)
            if (x1 - x0 < 3.2 or y1 - y0 < 3.2) and max(x1 - x0, y1 - y0) > 6:
                self._rule(x0, y0, x1, y1, clip)

    def dot(self, pts, s):
        """A small filled circle or square: the bullets of browsers and of some text programs are drawn like this."""
        m = s.m
        pts = [(x * m[0] + y * m[2] + m[4], x * m[1] + y * m[3] + m[5]) for x, y in pts]
        x0, x1, y0, y1 = min(p[0] for p in pts), max(p[0] for p in pts), min(p[1] for p in pts), max(p[1] for p in pts)
        if 1 < x1 - x0 < 9 and 0.6 < (y1 - y0) / (x1 - x0) < 1.6 and len(self.page.dots) < 2000:
            self.page.dots.append((x0, y0, x1, y1))

    def _rule(self, x0, y0, x1, y1, clip):
        if clip:
            x0, y0, x1, y1 = max(x0, clip[0]), max(y0, clip[1]), min(x1, clip[2]), min(y1, clip[3])
            if x1 < x0 or y1 < y0:
                return
        if max(x1 - x0, y1 - y0) >= 3:
            self.page.rules.append((x0, y0, x1, y1))

    def clip(self, path, rects, s):
        m = s.m
        if len(rects) == 1 and not path:
            r = rects[0]
            pts = [(r[0], r[1]), (r[2], r[3]), (r[0], r[3]), (r[2], r[1])]
        elif len(path) in (3, 4, 5) and not rects:
            pts = [p for p, _ in path] + [path[-1][1]]
        else:
            return
        pts = [(x * m[0] + y * m[2] + m[4], x * m[1] + y * m[3] + m[5]) for x, y in pts]
        x0, x1, y0, y1 = min(p[0] for p in pts), max(p[0] for p in pts), min(p[1] for p in pts), max(p[1] for p in pts)
        c = s.clip
        s.clip = (max(x0, c[0]), max(y0, c[1]), min(x1, c[2]), min(y1, c[3])) if c else (x0, y0, x1, y1)

    def picture(self, s):
        m = s.m
        xs, ys = (m[4], m[4] + m[0], m[4] + m[2], m[4] + m[0] + m[2]), (m[5], m[5] + m[1], m[5] + m[3], m[5] + m[1] + m[3])
        if not self.off and len(self.page.pictures) < 5000:
            self.page.pictures.append((min(xs), min(ys), max(xs), max(ys)))

    def thing(self, name, resources, s, deep):
        x = _plain(_dict(resources.get('/XObject')).get(name))
        if not isinstance(x, dict):
            return
        kind, oc = _get(x, '/Subtype'), x.get('/OC')
        if oc is not None and self.book.hidden(oc, _dict(oc)):
            return
        if kind == '/Image':
            self.picture(s)
        elif kind == '/Form':
            self.form(x, resources, s, deep)

    def form(self, x, resources, s, deep):
        self.forms += 1
        if self.forms > FORMS or deep >= DEPTH:
            return
        data = self.book.stream(x, self.clock)
        inner = s.copy()
        m = [_number(v, 0.0) for v in _list(x.get('/Matrix'))]
        if len(m) == 6:
            inner.m = _times(tuple(m), s.m)
        box = _box(x.get('/BBox'))
        if box:
            self.clip([], [box], inner)
        own = _dict(x.get('/Resources'))
        marks, self.marks = self.marks, []
        keep = (self.mark, self.off, self.actual, self.edge)
        self.run(data, own or resources, inner, deep + 1)
        self.marks = marks
        self.mark, self.off, self.actual, self.edge = keep


def _said(x):
    """The text of an /ActualText entry."""
    if isinstance(x, str):
        t = str(x)
    elif isinstance(x, bytes):
        t = x[2:].decode('utf-16-be', 'ignore') if x[:2] == b'\xfe\xff' else x[2:].decode('utf-16-le', 'ignore') if x[:2] == b'\xff\xfe' else x[3:].decode('utf-8', 'ignore') if x[:3] == b'\xef\xbb\xbf' else x.decode('cp1252', 'replace')
    else:
        return ''
    return '\u00ad' if t == '\u00ad' else t.translate(_TIDY)


# ---- the file -----------------------------------------------------------------------------------------------------------------
def _ciphers():
    """pypdf looks for one old cipher at a place where the library of the app (cryptography 42) does not have it yet, and without it it could open no file
    that is protected with AES. So the place is made. This has to happen before pypdf is loaded."""
    where = 'cryptography.hazmat.decrepit.ciphers.algorithms'
    try:
        importlib.import_module(where)
    except ImportError:
        try:
            from cryptography.hazmat.primitives.ciphers.algorithms import ARC4
        except ImportError:
            return
        for name in (where.rsplit('.', 2)[0], where.rsplit('.', 1)[0], where):
            place = types.ModuleType(name)
            place.__path__ = []
            sys.modules[name] = place
        sys.modules[where].ARC4 = ARC4


class Book:
    """An open PDF file."""

    def __init__(self, source, password=''):
        _ciphers()
        import pypdf
        from pypdf import _configuration
        import logging
        logging.getLogger('pypdf').setLevel(logging.CRITICAL)
        self.file = open(source, 'rb') if isinstance(source, str) else source if hasattr(source, 'read') else io.BytesIO(source)
        self.fonts, self.leaves, self.copy, self.limits = {}, [], True, _configuration
        self.none, self.torn = None, False      # torn: the end of the file is missing, so a part of it may be lost
        try:
            with self._bounds(), Clock(OPEN_SECONDS):
                try:
                    self._open(pypdf, password)
                except (Slow, Locked, ValueError, MemoryError, RecursionError):
                    raise
                except Exception:
                    self._mend()
                    self._open(pypdf, password)
        except Slow:
            self.close()
            raise ValueError('This file takes too long to open.')
        except Locked:
            self.close()
            raise
        except ValueError:
            self.close()
            raise
        except RecursionError:
            self.close()
            raise ValueError('This PDF is broken and cannot be opened.')
        except MemoryError:
            self.close()
            raise ValueError('This file is too large to read.')
        except Exception as e:
            self.close()
            raise ValueError('This PDF is broken and cannot be opened.') from e

    def _bounds(self):
        try:
            return self.limits.apply_configuration(zlib_maximum_output_length=60_000_000, lzw_maximum_output_length=20_000_000, run_length_maximum_output_length=20_000_000, array_based_stream_maximum_output_length=60_000_000)
        except Exception:
            import contextlib
            return contextlib.nullcontext()

    def _mend(self):
        """A file that was not loaded completely has no list of places at its end. With an empty one pypdf looks for the objects itself."""
        self.file.seek(0)
        data = self.file.read(MEND + 1)
        if len(data) > MEND:
            raise ValueError('This PDF is broken and cannot be opened.')
        self.file.close()
        self.file, self.leaves, self.torn = io.BytesIO(data + b'\nstartxref\n0\n%%EOF\n'), [], True

    def _open(self, pypdf, password):
        self.file.seek(0)
        head = self.file.read(1100)
        self.file.seek(0, 2)
        size = self.file.tell()
        self.file.seek(0)
        if not head.strip(b'\x00\t\n\r '):
            raise ValueError('This file is empty.')
        if b'%PDF' not in head and size > 0:
            self.file.seek(max(0, size - 2048))
            if b'%%EOF' not in self.file.read() and b' obj' not in head:
                raise ValueError('This is not a PDF file.')
            self.file.seek(0)
        self.r = r = pypdf.PdfReader(self.file, strict=False)
        if r.is_encrypted:
            got = 0
            try:
                got = int(r.decrypt(password or ''))
                if not got and password:
                    got = int(r.decrypt(password.strip()))
            except (NotImplementedError, pypdf.errors.DependencyError) as e:
                raise ValueError('I do not know this kind of protection, so I cannot open the file.') from e
            if not got and password:
                raise Locked('The password is not right.')
            if not got:
                raise Locked('This file is locked with a password.')
            # opened with the password for reading only: what the maker does not allow stays as it is (copying is the fifth right)
            if got == 1:
                p = _number(_dict(r.trailer.get('/Encrypt')).get('/P'), -1)
                self.copy = bool(int(p) & 16)
        self.root = _dict(r.trailer.get('/Root'))
        self._layers()
        self._tree()

    def _tree(self):
        """All pages in their order, with what they inherit. A broken tree: every page object of the file, in the order of the file."""
        seen, todo = set(), [(self.root.get('/Pages'), {})]
        while todo and len(self.leaves) < PAGES:
            ref, down = todo.pop()
            key = (ref.idnum, ref.generation) if hasattr(ref, 'idnum') else None
            if key and key in seen:
                continue
            node = _dict(ref)
            if not node:
                continue
            if key:
                seen.add(key)
            have = dict(down)
            for k in ('/Resources', '/MediaBox', '/CropBox', '/Rotate'):
                if k in node:
                    have[k] = node.get(k)
            kids = _get(node, '/Kids')
            if _get(node, '/Type') != '/Page' and isinstance(kids, list):
                todo.extend((x, have) for x in reversed(kids))
            else:
                self.leaves.append((ref, have))
        if not self.leaves:
            for gen, rows in sorted(getattr(self.r, 'xref', {}).items()):
                for num in sorted(rows, key=rows.get):
                    try:
                        o = self.r.get_object(num) if gen == 0 else None
                    except Slow:
                        raise
                    except Exception:
                        continue
                    if isinstance(o, dict) and _get(o, '/Type') == '/Page' and len(self.leaves) < PAGES:
                        self.leaves.append((o.indirect_reference or o, {}))
            for num in sorted(getattr(self.r, 'xref_objStm', {})):
                try:
                    o = self.r.get_object(num)
                except Slow:
                    raise
                except Exception:
                    continue
                if isinstance(o, dict) and _get(o, '/Type') == '/Page' and len(self.leaves) < PAGES:
                    self.leaves.append((o.indirect_reference or o, {}))
        if not self.leaves:
            raise ValueError('This PDF has no pages.')

    def _layers(self):
        """Layers that are switched off: nobody sees them, so she does not read them."""
        self.dark = set()
        d = _dict(_dict(self.root.get('/OCProperties')).get('/D'))
        groups = _dict(self.root.get('/OCProperties')).get('/OCGs')
        if _get(d, '/BaseState') == '/OFF':
            self.dark = {getattr(x, 'idnum', None) for x in _list(groups)} - {getattr(x, 'idnum', None) for x in _list(d.get('/ON'))}
        self.dark |= {getattr(x, 'idnum', None) for x in _list(d.get('/OFF'))}
        self.dark.discard(None)

    def hidden(self, ref, info):
        if not self.dark:
            return False
        if getattr(ref, 'idnum', None) in self.dark:
            return True
        info = _dict(info)
        if _get(info, '/Type') != '/OCMD':
            return False
        many = info.get('/OCGs')
        many = _list(many) if isinstance(_plain(many), list) else [many]
        off = [getattr(x, 'idnum', None) in self.dark for x in many if x is not None]
        how = _get(info, '/P', '/AnyOn')
        return bool(off) and (all(off) if how == '/AnyOn' else any(off) if how == '/AllOn' else not any(off) if how == '/AnyOff' else not all(off))

    @property
    def count(self):
        return len(self.leaves)

    def close(self):
        try:
            self.file.close()
        except Exception:
            pass

    def plain(self):
        if self.none is None:
            self.none = Font({'/Subtype': '/Type1', '/BaseFont': '/Helvetica'}, None)
        return self.none

    def font(self, fonts, name, clock):
        ref = fonts.get(name)
        key = (ref.idnum, ref.generation) if hasattr(ref, 'idnum') else id(ref) if ref is not None else name
        if key not in self.fonts:
            d = _dict(ref)
            try:
                with clock:
                    self.fonts[key] = (Font(d, clock) if d else self.plain(), ref)
            except Slow:
                raise
            except Exception:
                self.fonts[key] = (self.plain(), ref)
        return self.fonts[key][0]

    def stream(self, x, clock):
        x = _plain(x)
        try:
            with clock:
                if isinstance(x, list):
                    return b'\n'.join(self._one(y) for y in x)
                return self._one(x)
        except Slow:
            raise
        except Exception:
            return b''

    @staticmethod
    def _one(x):
        x = _plain(x)
        if not hasattr(x, 'get_data'):
            return b''
        try:
            return x.get_data()
        except Slow:
            raise
        except Exception:           # a cut or damaged stream: what can still be unpacked is better than nothing
            raw = getattr(x, '_data', b'')
            if str(_get(x, '/Filter')) not in ('/FlateDecode', "['/FlateDecode']"):
                return b''
            out, z = [], zlib.decompressobj()
            try:
                for i in range(0, len(raw), 256):
                    out.append(z.decompress(raw[i:i + 256], 4_000_000))
            except zlib.error:
                pass
            return b''.join(out)

    def size(self, number):
        """Width and height of a page as it is seen."""
        ref, have = self.leaves[number]
        node = _dict(ref)
        media = _box(node.get('/MediaBox', have.get('/MediaBox'))) or (0, 0, 612, 792)
        crop = _box(node.get('/CropBox', have.get('/CropBox'))) or media
        box = (max(media[0], crop[0]), max(media[1], crop[1]), min(media[2], crop[2]), min(media[3], crop[3]))
        if box[2] - box[0] < 1 or box[3] - box[1] < 1:
            box = media if media[2] - media[0] >= 1 and media[3] - media[1] >= 1 else (0, 0, 612, 792)
        turn = int(_number(node.get('/Rotate', have.get('/Rotate')), 0)) % 360
        return box, turn // 90 * 90

    def page(self, number, seconds=PAGE_SECONDS):
        """What stands on a page (0 is the first). Never raises for a broken page: page.broken says what happened."""
        clock = Clock(seconds)
        page = Page(number, 612, 792)
        draw = None
        try:
            with self._bounds():
                with clock:
                    box, turn = self.size(number)
                    ref, have = self.leaves[number]
                    node = _dict(ref)
                    res = _dict(node.get('/Resources')) or _dict(have.get('/Resources'))
                x0, y0, x1, y1 = box
                w, h = x1 - x0, y1 - y0
                page.width, page.height = (h, w) if turn in (90, 270) else (w, h)
                m = {0: (1, 0, 0, 1, -x0, -y0), 90: (0, -1, 1, 0, -y0, x1), 180: (-1, 0, 0, -1, x1, y1), 270: (0, 1, -1, 0, y1, -x0)}[turn]
                draw = Drawing(self, page, clock)
                start = _State(m)
                start.clip = (-2, -2, page.width + 2, page.height + 2)
                draw.run(self.stream(node.get('/Contents'), clock), res, start)
                draw.steps = draw.steps or 1
                self._notes(node, draw, m)
        except Slow:
            page.late = True
        except (RecursionError, MemoryError) as e:
            page.broken = e.__class__.__name__
        except Exception as e:
            page.broken = '%s: %s' % (e.__class__.__name__, str(e)[:200])
        if draw:
            draw.close()
        # what pypdf keeps in memory of this page is not needed any more
        try:
            self.r.resolved_objects.clear()
        except Exception:
            pass
        return page

    def _notes(self, node, draw, m):
        """Fields that somebody filled in, stamps and written notes: they are drawn over the page."""
        with draw.clock:
            notes = [_dict(x) for x in _list(node.get('/Annots'))[:3000]]
        for a in notes:
            draw.clock.look()
            try:
                kind, flags = _get(a, '/Subtype'), int(_number(a.get('/F'), 0))
                if flags & 0b100010 or kind in ('/Popup', '/Link', '/Text', '/Highlight', '/Underline', '/StrikeOut', '/Squiggly', '/Ink', '/Movie', '/Sound', '/FileAttachment', None):
                    continue
                box = _box(a.get('/Rect'))
                if not box:
                    continue
                up = _dict(a.get('/Parent'))
                look = _get(_dict(a.get('/AP')), '/N')
                field = _get(a, '/FT') or _get(up, '/FT')
                if field == '/Btn':
                    self._check(a, up, look, box, draw, m)
                    continue
                if hasattr(look, 'get_data'):
                    b = _box(look.get('/BBox')) or (0, 0, 1, 1)
                    f = [_number(v, 0.0) for v in _list(look.get('/Matrix'))]
                    f = tuple(f) if len(f) == 6 else (1, 0, 0, 1, 0, 0)
                    pts = [(x * f[0] + y * f[2] + f[4], x * f[1] + y * f[3] + f[5]) for x in (b[0], b[2]) for y in (b[1], b[3])]
                    bx0, bx1, by0, by1 = min(p[0] for p in pts), max(p[0] for p in pts), min(p[1] for p in pts), max(p[1] for p in pts)
                    sx, sy = (box[2] - box[0]) / (bx1 - bx0 or 1), (box[3] - box[1]) / (by1 - by0 or 1)
                    s = _State(_times((sx, 0, 0, sy, box[0] - bx0 * sx, box[1] - by0 * sy), m))
                    had = len(draw.page.bits)
                    draw.close()
                    draw.gap = True
                    draw.form(look, {}, s, 0)
                    if len(draw.page.bits) > had or field != '/Tx':
                        continue
                if field in ('/Tx', '/Ch') or kind == '/FreeText':
                    v = _get(a, '/V', _get(up, '/V')) if field else _get(a, '/Contents')
                    if isinstance(v, (str, bytes)) and str(v).strip():
                        self._write(_said(v), box, draw, m)
            except Slow:
                raise
            except Exception:
                continue

    def _check(self, a, up, look, box, draw, m):
        """A box to tick or a round choice: which one is on."""
        flags = int(_number(a.get('/Ff'), _number(up.get('/Ff'), 0)))
        if flags & 1 << 16:         # a button to press is no answer
            return
        state = _get(a, '/AS')
        on = state not in (None, '/Off')
        if state is None:
            v = _get(a, '/V', _get(up, '/V'))
            on = isinstance(v, str) and v not in ('/Off', '') and isinstance(look, dict) and v in look
        self._write('☒' if on else '☐', box, draw, m)

    def _write(self, text, box, draw, m):
        x, y = box[0] * m[0] + box[1] * m[2] + m[4], box[0] * m[1] + box[1] * m[3] + m[5]
        x2, y2 = box[2] * m[0] + box[3] * m[2] + m[4], box[2] * m[1] + box[3] * m[3] + m[5]
        x, x2, y, y2 = min(x, x2), max(x, x2), min(y, y2), max(y, y2)
        rows = [r for r in text.replace('\r', '\n').split('\n') if r.strip()][:200]
        size = min(12.0, max(4.0, (y2 - y) / max(1, len(rows)) * 0.8))
        for i, r in enumerate(rows):
            draw.n += 1
            draw.page.bits.append(Bit(x, max(x + 1, min(x2, x + len(r) * size * 0.5)), y2 - size * (i + 1) if len(rows) > 1 else (y + y2) / 2 - size * 0.33, size, r, self.plain(), True, 0, -1, draw.n, 0, size))
            draw.page.letters += len(r)
