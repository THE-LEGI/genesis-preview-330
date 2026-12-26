"""Update 78: the letters of a PDF. Its own fonts know only the Western ones; everything else used to become "?".

Signs (→ ≥ ✓ ★) come from the two sign fonts that every PDF reader has. Other letters (ł, ő, Ω, Ж) are taken from a font of the phone: only the used ones go into the file,
and only when the font allows it. Little pictures that no font can draw become a similar sign or go. Pure Python, no network.
"""
import os
import re
import struct
import unicodedata
import zlib

BOLD = '\x01'
FOLDERS = ('/system/fonts', '/product/fonts')
FIRST = ('Roboto-Regular.ttf', 'RobotoStatic-Regular.ttf', 'DroidSans.ttf', 'NotoSansSymbols-Regular-Subsetted.ttf', 'NotoSansSymbols-Regular-Subsetted2.ttf')
_OTHERS = re.compile('Bold|Italic|Light|Thin|Black|Medium|Condensed|Mono|Serif|Clock|Emoji')

# ---------------------------------------------------------------- the fonts every reader has
# Helvetica and Helvetica-Bold, widths in 1/1000 of the letter size for the signs 32 to 126 (Adobe AFM); a letter with an accent is as wide as without it.
_PLAIN = [278, 278, 355, 556, 556, 889, 667, 191, 333, 333, 389, 584, 278, 333, 278, 278, 556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 278, 278, 584, 584, 584, 556,
          1015, 667, 667, 722, 722, 667, 611, 778, 722, 278, 500, 667, 556, 833, 722, 778, 667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 278, 278, 278, 469, 556,
          333, 556, 556, 500, 556, 556, 278, 556, 556, 222, 222, 500, 222, 833, 556, 556, 556, 556, 333, 500, 278, 556, 500, 722, 500, 500, 500, 334, 260, 334, 584]
_BOLD = [278, 333, 474, 556, 556, 889, 722, 238, 333, 333, 389, 584, 278, 333, 278, 278, 556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 333, 333, 584, 584, 584, 611,
         975, 722, 722, 722, 722, 667, 611, 778, 722, 278, 556, 722, 611, 833, 722, 778, 667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 333, 278, 333, 584, 556,
         333, 556, 611, 556, 611, 556, 333, 611, 611, 278, 278, 556, 278, 889, 611, 611, 611, 611, 389, 556, 333, 611, 556, 778, 556, 556, 500, 389, 280, 389, 584]
_ODD = {'\xa0': 278, '…': 1000, '‰': 1000, 'Œ': 1000, 'œ': 944, '•': 350, '—': 1000, '™': 1000, 'Æ': 1000, 'æ': 889, '©': 737, '®': 737, 'ª': 370, 'º': 365, '°': 400, '¼': 834, '½': 834, '¾': 834,
        '¬': 584, '±': 584, '×': 584, '÷': 584, '¿': 611, 'Ð': 722, 'Ø': 778, 'Þ': 667, 'ß': 611, 'ø': 611, '·': 278, '¦': (260, 280), '¶': (537, 556), 'µ': (556, 611), 'ð': (556, 611), 'þ': (556, 611),
        '‚': (222, 278), '‘': (222, 278), '’': (222, 278), '„': (333, 500), '“': (333, 500), '”': (333, 500), 'ì': 278, 'í': 278, 'î': 278, 'ï': 278, **dict.fromkeys('ˆ‹›˜¡¨¯²³´¸¹', 333)}


def _own():
    """{letter: (its byte, width, width in bold)} of the Western letters."""
    out = {}
    for b in [*range(32, 127), *range(128, 256)]:
        ch = bytes([b]).decode('cp1252', 'ignore')
        if ch and b != 0xAD:
            w = _ODD.get(ch, 556); base = ord(unicodedata.normalize('NFD', ch)[0])
            pair = (_PLAIN[base - 32], _BOLD[base - 32]) if 32 <= base < 127 and ch not in _ODD else w if isinstance(w, tuple) else (w, w)
            out[ch] = (chr(b),) + pair
    return out


OWN = _own()
# sign, its place in the font, its width
_SYMBOL = '''←ac987 ↑ad603 →ae987 ↓af603 ↔ab1042 ⇐dc987 ⇑dd603 ⇒de987 ⇓df603 ⇔db1042 ↵bf658 −2d549 ≤a3549 ≥b3549 ≠b9549 ≡ba549 ≈bb549 ≅40549 ∼7e549 ∝b5713 ∞a5713 ∂b6494 ∇d1713 ∑e5713 ∏d5823 √d6549 ∫f2274 ∈ce713 ∉cf713 ∋27439
⊂cc713 ⊃c9713 ⊆cd713 ⊇ca713 ⊄cb713 ∩c7768 ∪c8768 ∅c6823 ∧d9603 ∨da603 ∀22713 ∃24549 ∠d0768 ⊥5e658 ⊕c5768 ⊗c4768 ∴5c863 ⋅d7250 ′a2247 ″b2411 ⁄a4167 ◊e0494 ♠aa753 ♣a7753 ♥a9753 ♦a8753 Α41722 Β42667 Γ47603 Δ44612 ∆44612 Ε45611 Ζ5a611
Η48722 Θ51741 Ι49333 Κ4b722 Λ4c686 Μ4d889 Ν4e722 Ξ58645 Ο4f722 Π50768 Ρ52556 Σ53592 Τ54611 Υ55690 Φ46763 Χ43722 Ψ59795 Ω57768 Ω57768 α61631 β62549 γ67411 δ64494 ε65439 ζ7a494 η68603 θ71521 ι69329 κ6b549 λ6c549 μ6d576 ν6e521 ξ78493 ο6f549
π70549 ρ72549 ς56439 σ73603 τ74439 υ75576 φ66521 χ63549 ψ79686 ω77686 ϑ4a631 ϕ6a603'''
_DINGBATS = '''✓33755 ✔34846 ✕35762 ✖36761 ✗37571 ✘38677 ★48816 ✩49823 ●6c791 ❍6d873 ■6e761 ❏6f762 ❑71759 ▲73892 ▼74892 ◆75788 ❖76784 ➔d4894 ➤e4917 ☎25719 ✈28791 ✉29690 ☞2b939 ✌2c549 ✍2d855 ✎2e911 ✏2f933 ✂22961 ❤a4910 ❥a5667 ❣a3544 ❢a2544
①ac788 ②ad788 ③ae788 ④af788 ⑤b0788 ⑥b1788 ⑦b2788 ⑧b3788 ⑨b4788 ⑩b5788 ❶b6788 ❷b7788 ❸b8788 ❹b9788 ❺ba788 ❻bb788 ❼bc788 ❽bd788 ❾be788 ❿bf788 ↕d7458 ❄64687 ❀60815'''
SIGNS = {s[0]: (font, chr(int(s[1:3], 16)), int(s[3:])) for font, table in (('S', _SYMBOL), ('Z', _DINGBATS)) for s in table.split()}
# Always changed: signs that nobody sees, and coloured little pictures, which a font for documents does not have.
_SAME = {'\u2010': '-', '\u2011': '-', '\t': ' ', '\u2028': ' ', '\u202f': '\xa0', '\u2007': '\xa0', **dict.fromkeys('\u2002\u2003\u2004\u2005\u2006\u2008\u2009\u200a', ' '),
         **dict.fromkeys('\xad\u200b\u200c\u200d\u200e\u200f\u2060\ufeff\ufe0e\ufe0f\u20e3\U0001f3fb\U0001f3fc\U0001f3fd\U0001f3fe\U0001f3ff', ''), **{chr(0x1F1E6 + i): chr(65 + i) for i in range(26)},
         **{t[0]: t[1:] for t in '''⭐★ 🌟★ ✅✔ ❌✘ ❎✘ ➡→ ⬅← ⬆↑ ⬇↓ 👉☞ 📞☎ 📧✉ 📩✉ 💌✉ 📝✎ ✋✌ ⚠! ❗! ❕! ❓? ❔? ➕+ ➖– ➗÷ 🧡❤ 💛❤ 💚❤ 💙❤ 💜❤ 🖤❤
🔴● 🟠● 🟡● 🟢● 🔵● 🟣● 🟤● ⚫● ⚪❍ 🟥■ 🟧■ 🟨■ 🟩■ 🟦■ 🟪■ ⬛■ ⬜❏ 🔸◆ 🔹◆ 🔶◆ 🔷◆ 🔺▲ 🔻▼'''.split()}}
# The next best sign, only when no font has the wanted one.
_NEAR = {t[0]: t[1:] for t in '''☐❑ □❏ ☑✔ ☒✘ ○❍ ☆✩ ▶➤ ►➤ ▸➤ ◀← ◄← ▪■ ▫❏ ◦• ‣• ⁃• ∙• ⟶→ ⟹⇒ ⟵← ➜→ ➞→ ⇨⇒ ℹi ‼!! ⁉!? ‒– ―— ‖|| ∥|| ∣| ⩽≤ ⩾≥ ≦≤ ≧≥ ⋯… ⋮: ∕/ ∖\\ ˝" ʼ’ ʻ‘
łl ŁL đd ĐD ħh ĦH ıi ŋn ŊN əe ẞSS ─- ━- ═= │| ┃| ║| ┌+ ┐+ └+ ┘+ ├+ ┤+ ┬+ ┴+ ┼+ ╔+ ╗+ ╚+ ╝+ ╠+ ╣+ ╦+ ╩+ ╬+ ╭+ ╮+ ╰+ ╯+ █# ▓# ▒: ░.'''.split()}
# Scripts whose letters join or change places; without the rules of the phone they would be unreadable, so they are named instead.
_JOINED = re.compile('[\u0590-\u08ff\u0900-\u0dff\u0f00-\u109f\u1780-\u18af\ufb1d-\ufdff\ufe70-\ufefc]')


# ---------------------------------------------------------------- a font of the phone
class _Font:
    """One TrueType font, read piece by piece; used: {number of a letter: what it means}."""

    def __init__(self, path):
        self.path, self.used, self.known = path, {}, {}
        with open(path, 'rb') as f:
            head = f.read(12)
            if head[:4] == b'ttcf':                                     # several fonts in one file: the first
                f.seek(struct.unpack('>I', f.read(4))[0]); head = f.read(12)
            self.tables = {}
            for _ in range(struct.unpack('>H', head[4:6])[0]):
                r = f.read(16); self.tables[r[:4].decode('latin-1')] = struct.unpack('>II', r[8:])
        rights = struct.unpack('>H', self.read('OS/2')[8:10])[0]
        self.good = 'glyf' in self.tables and rights & 0x0F != 2 and not rights & 0x300        # letters drawn in lines, and it may be put into documents
        if not self.good:
            return
        self.head, self.hhea, self.hmtx, cmap = self.read('head'), self.read('hhea'), self.read('hmtx'), self.read('cmap')
        self.unit, self.wide = struct.unpack('>H', self.head[18:20])[0], struct.unpack('>H', self.hhea[34:36])[0]
        maps = sorted((struct.unpack_from('>HHI', cmap, 4 + 8 * k) for k in range(struct.unpack('>H', cmap[2:4])[0])), reverse=True)
        self.map = next((cmap[at:] for form in (12, 4) for p, e, at in maps if (p, e) not in ((3, 0), (0, 5)) and p in (0, 3) and struct.unpack_from('>H', cmap, at)[0] == form), None)
        self.good = self.map is not None

    def read(self, table):
        at, size = self.tables.get(table, (0, 0))
        with open(self.path, 'rb') as f:
            f.seek(at); return f.read(size)

    def number(self, ch):
        """The number of a letter in this font, 0 when it has none."""
        if ch not in self.known:
            self.known[ch] = self._look(ord(ch))
        return self.known[ch]

    def _look(self, code):
        t = self.map
        if t[:2] == b'\0\x0c':                                          # groups of (first, last, number of the first)
            low, high = 0, struct.unpack_from('>I', t, 12)[0]
            while low < high:
                mid = (low + high) // 2; first, last, g = struct.unpack_from('>III', t, 16 + 12 * mid)
                if first <= code <= last:
                    return g + code - first
                low, high = (mid + 1, high) if code > last else (low, mid)
            return 0
        n = struct.unpack_from('>H', t, 6)[0] // 2; k = next((k for k in range(n) if struct.unpack_from('>H', t, 14 + 2 * k)[0] >= code), None)
        if code > 0xFFFF or k is None:
            return 0
        at = 16 + 2 * k; first, shift, far = (struct.unpack_from('>H', t, at + 2 * n * j)[0] for j in (1, 2, 3))
        if code < first or not far:
            return (code + shift) & 0xFFFF if code >= first else 0
        g = struct.unpack_from('>H', t, at + 6 * n + far + 2 * (code - first))[0]
        return (g + shift) & 0xFFFF if g else 0

    def width(self, g):
        return struct.unpack_from('>H', self.hmtx, 4 * min(g, self.wide - 1))[0] * 1000 / self.unit

    def program(self):
        """The font with the drawings of the used letters only; their numbers stay the same."""
        count = struct.unpack('>H', self.read('maxp')[4:6])[0]; loca = self.read('loca')
        places = struct.unpack('>%dI' % (count + 1), loca[:4 * count + 4]) if self.head[50:52] != b'\0\0' else [2 * p for p in struct.unpack('>%dH' % (count + 1), loca[:2 * count + 2])]
        want, got = {0, *self.used}, {}
        with open(self.path, 'rb') as f:
            while want:
                g = want.pop(); f.seek(self.tables['glyf'][0] + places[g]); data = got[g] = f.read(places[g + 1] - places[g])
                if data[:1] >= b'\x80':                                 # an accent and a letter put together: both parts are needed
                    at, more = 10, True
                    while more:
                        flags, part = struct.unpack_from('>HH', data, at); at += 8 if flags & 1 else 6
                        at += 2 if flags & 8 else 4 if flags & 0x40 else 8 if flags & 0x80 else 0; more = flags & 0x20
                        if part not in got and part < count:
                            want.add(part)
        glyf, new = bytearray(), []
        for g in range(count):
            new.append(len(glyf)); glyf += got[g] + bytes(-len(got[g]) % 4) if g in got else b''
        hmtx = bytearray(len(self.hmtx))
        for g in {*got, self.wide - 1}:
            for a, b in ((4 * g, 4 * g + 4),) if g < self.wide else ((2 * (g + self.wide), 2 * (g + self.wide) + 2),):
                hmtx[a:b] = self.hmtx[a:b]
        parts = {'glyf': bytes(glyf), 'loca': struct.pack('>%dI' % (count + 1), *new, len(glyf)), 'hmtx': bytes(hmtx), 'hhea': self.hhea, 'maxp': self.read('maxp'),
                 'head': self.head[:8] + bytes(4) + self.head[12:50] + b'\0\1' + self.head[52:], **{t: self.read(t) for t in ('cvt ', 'fpgm', 'prep') if t in self.tables}}
        n = len(parts); power = n.bit_length() - 1; at = 12 + 16 * n
        table, body = struct.pack('>IHHHH', 0x10000, n, 16 << power, power, 16 * n - (16 << power)), b''
        for t in sorted(parts):
            data = parts[t] + bytes(-len(parts[t]) % 4); table += t.encode() + struct.pack('>III', sum(struct.unpack('>%dI' % (len(data) // 4), data)) & 0xFFFFFFFF, at + len(body), len(parts[t])); body += data
        return table + body


def _files():
    """The fonts of the phone, the best for running text first."""
    found = [os.path.join(d, n) for d in FOLDERS if os.path.isdir(d) for n in os.listdir(d) if n.lower().endswith(('.ttf', '.ttc', '.otf'))]
    return sorted(found, key=lambda p: (FIRST.index(os.path.basename(p)) if os.path.basename(p) in FIRST else 99, bool(_OTHERS.search(p)), p))


# ---------------------------------------------------------------- the letters of one document
def _foreign(ch):
    return ch not in OWN and unicodedata.category(ch)[0] in 'LM'


class Letters:
    """Which font draws which letter of a document. missing: words with letters that no font here can draw."""

    def __init__(self, text):
        self.files, self.open, self.homes, self.known, self.signs, self.lost, self.missing = _files(), [], {}, {}, {'S': {}, 'Z': {}}, set(), set()
        words_ = re.findall(r'\w+', unicodedata.normalize('NFC', text)); strange = [w for w in words_ if any(map(_foreign, w))]
        # A Polish letter takes one font from the first to the last word; a single Czech name in a German one only changes the font of the name.
        self.main = next(filter(None, (self.home(c) for w in strange for c in w if _foreign(c))), None) if len(strange) * 20 > len(words_) else None

    def fonts(self):
        yield from self.open
        while self.files:
            try:
                font = _Font(self.files.pop(0))
            except (OSError, struct.error, IndexError):                 # a damaged file is no font
                continue
            if font.good:
                self.open.append(font); yield font

    def home(self, ch):
        """The font of the phone that has this letter, or None."""
        if ch not in self.homes:
            self.homes[ch] = None if _JOINED.match(ch) else next((f for f in self.fonts() if f.number(ch)), None)
        return self.homes[ch]

    def clean(self, text):
        """The same words without signs that nobody sees; a little picture that no font has goes together with the space before it."""
        out = []
        for ch in unicodedata.normalize('NFC', re.sub('([0-9#*])\ufe0f?\u20e3', r'\1', str(text))):      # 1️⃣ is a digit with two signs after it
            ch = _SAME.get(ch, ch)
            if not ch or ch != BOLD and len(ch) == 1 and unicodedata.category(ch) == 'Cc':
                continue
            if ch > '\u2000' and ch not in OWN and ch not in SIGNS and ch not in _NEAR and unicodedata.category(ch) in ('So', 'Sk', 'Cn', 'Co', 'Cs', 'Cf') and not unicodedata.decomposition(ch) and not self.home(ch):
                if out and out[-1] == ' ':
                    out.pop()
            else:
                out.append(ch)
        return ''.join(out)

    def draw(self, ch, font, phone=None):
        """[(font, part of the letter size, how much higher, code, width, bold)] for one letter; usually a single entry."""
        key = (ch, font, phone)
        if key not in self.known:
            self.known[key] = self._draw(ch, font, phone)
        return self.known[key]

    def _draw(self, ch, font, phone):
        home = phone if phone and phone.number(ch) else None
        if not home and ch in OWN:
            code, plain, bold = OWN[ch]
            return [(font, 1, 0, code, 600 if font == 'F3' else bold if font == 'F2' else plain, font == 'F2')]
        if not home and ch in SIGNS:
            name, code, width = SIGNS[ch]; self.signs[name][ord(code)] = ch
            return [(name, 1, 0, code, width, False)]
        home = home or self.home(ch)
        if home:
            g = home.number(ch); home.used.setdefault(g, ch)
            return [(home, 1, 0, '%04X' % g, home.width(g), font == 'F2')]
        kind, _, rest = unicodedata.decomposition(ch).rpartition('> '); parts = [chr(int(c, 16)) for c in rest.split()]
        instead = _NEAR.get(ch) or (parts if kind else parts[:1])       # ⅓ is 1/3; better an r than a question mark for the ř
        if not instead:
            self.lost.add(ch); return self.draw('?', font)
        size, rise = (.64, .33) if kind == '<super' else (.64, -.14) if kind == '<sub' else (1, 0)
        out = [(n, f * size, r + rise, c, w * size, b) for part in instead for n, f, r, c, w, b in self.draw(part, font, phone)]
        if self.lost & set(instead):
            self.lost.add(ch)
        return out

    def pieces(self, text, font):
        """One entry of draw() for every letter; a word with a foreign letter stays in one font. The sign BOLD turns bold letters on and off."""
        out, strong = [], False
        for word in re.findall(r'[\w\u0300-\u036f]+|.', text, re.S):
            if word == BOLD:
                strong = not strong; out.append([]); continue
            strange = None if word.isascii() else next(filter(_foreign, word), None)
            phone = None if font == 'F3' else self.main or strange and self.home(strange)
            out += [self.draw(c, 'F2' if strong and font == 'F1' else font, phone) for c in word]
            if self.lost and not self.lost.isdisjoint(word):
                self.missing.add(word)
        return out

    def widths(self, text, bold=False):
        return [sum(p[4] for p in letter) for letter in self.pieces(text, 'F2' if bold else 'F1')]

    def show(self, x, y, text, size, font='F1', color=(0.12, 0.11, 0.16)):
        """The drawing of one line. Code keeps its columns: a wide sign is made narrow, a narrow one gets room."""
        out, now, run = [f'BT {color[0]} {color[1]} {color[2]} rg {x:.2f} {y:.2f} Td'], (None, 1, 0, 100, False), []

        def close():
            if run:
                out.append('[' + ''.join(run) + '] TJ' if font == 'F3' else ('<%s> Tj' if isinstance(now[0], _Font) else '(%s) Tj') % ''.join(run)); run.clear()
        for name, factor, rise, code, width, bold in [p for letter in self.pieces(text, font) for p in letter]:
            own = isinstance(name, _Font); look = (name, factor, rise, 60000 / width if font == 'F3' and width > 600 else 100, bold and own)
            if look != now:
                close(); out.append(f'/{"G%d" % self.open.index(name) if own else name} {size * factor:.2f} Tf')
                if look[2:4] != now[2:4]:
                    out.append(f'{size * rise:.2f} Ts {look[3]:.2f} Tz')
                if look[4] != now[4]:                                   # the fonts of the phone have no bold letters here: a thin line around them
                    out.append(f'{color[0]} {color[1]} {color[2]} RG {size * .025:.2f} w 2 Tr' if look[4] else '0 Tr')
                now = look
            code = code if own else code.replace('\\', '\\\\').replace('(', '\\(').replace(')', '\\)')
            run.append(code if font != 'F3' else (f'<{code}>' if own else f'({code})') + ('' if width >= 600 else f'{width - 600:.0f}'))
        close()
        return ' '.join(out) + (' 0 Ts 100 Tz' if now[2:4] != (0, 100) else '') + (' 0 Tr' if now[4] else '') + ' ET'

    def objects(self, number):
        """({number: object of the file}, the entries for the pages) for all fonts that were used."""
        objs, names = {}, []

        def add(body, data=None):
            nonlocal number
            if data is not None:
                packed = zlib.compress(data, 9); body = f'<< {body}/Filter /FlateDecode /Length {len(packed)} >>\nstream\n'.encode() + packed + b'\nendstream'
            objs[number] = body; number += 1
            return f'{number - 1} 0 R'
        for name, base in (('S', 'Symbol'), ('Z', 'ZapfDingbats')):
            if self.signs[name]:
                names.append(f'/{name} ' + add(f'<< /Type /Font /Subtype /Type1 /BaseFont /{base} /ToUnicode {add("", _meaning(self.signs[name], 2))} >>'))
        for k, font in enumerate(self.open):
            if font.used:
                box = [round(v * 1000 / font.unit) for v in struct.unpack('>4h', font.head[36:44])]; up, down = (round(v * 1000 / font.unit) for v in struct.unpack('>2h', font.hhea[4:8]))
                program = font.program(); base = 'GENAA' + chr(65 + k % 26) + '+' + re.sub('[^A-Za-z0-9-]', '', os.path.basename(font.path).rsplit('.', 1)[0])
                about = add(f'<< /Type /FontDescriptor /FontName /{base} /Flags 4 /FontBBox [{" ".join(map(str, box))}] /ItalicAngle 0 /Ascent {up} /Descent {down} /CapHeight {up} /StemV 80 '
                            f'/FontFile2 {add(f"/Length1 {len(program)} ", program)} >>')
                inner = add(f'<< /Type /Font /Subtype /CIDFontType2 /BaseFont /{base} /CIDSystemInfo << /Registry (Adobe) /Ordering (Identity) /Supplement 0 >> /FontDescriptor {about} /CIDToGIDMap /Identity '
                            f'/DW 1000 /W [{" ".join(f"{g} [{font.width(g):.0f}]" for g in sorted(font.used))}] >>')
                names.append(f'/G{k} ' + add(f'<< /Type /Font /Subtype /Type0 /BaseFont /{base} /Encoding /Identity-H /DescendantFonts [{inner}] /ToUnicode {add("", _meaning(font.used, 4))} >>'))
        return objs, ' '.join(names)


def _meaning(used, digits):
    """What the codes mean, so that words can be searched and copied out of the PDF."""
    rows = ['<%0*X> <%s>' % (digits, k, ch.encode('utf-16-be').hex().upper()) for k, ch in sorted(used.items())]
    blocks = '\n'.join(f'{len(part)} beginbfchar\n' + '\n'.join(part) + '\nendbfchar' for part in (rows[i:i + 100] for i in range(0, len(rows), 100)))
    return ('/CIDInit /ProcSet findresource begin\n12 dict begin\nbegincmap\n/CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def\n/CMapName /Adobe-Identity-UCS def\n/CMapType 2 def\n'
            f'1 begincodespacerange\n<{"0" * digits}> <{"F" * digits}>\nendcodespacerange\n{blocks}\nendcmap\nCMapName currentdict /CMap defineresource pop\nend\nend').encode()


def words(text):
    """A text for the information about the file: plain when it is simple, else in Unicode."""
    if text.isascii():
        return '(' + text.replace('\\', '\\\\').replace('(', '\\(').replace(')', '\\)') + ')'
    return '<FEFF' + text.encode('utf-16-be', 'replace').hex().upper() + '>'
