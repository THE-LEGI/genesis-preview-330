"""Update 78: makes sentences, headings, lists and tables out of the pieces of text on a page (see native_pdf.py), in the order a person reads them.

Everything is measured in the size of the letters, so it works for small print and for posters. A page comes out as a list of blocks:
{'kind': 'text' | 'head' | 'list' | 'lines' | 'table' | 'edge', 'text': …, 'box': (x0, y0, x1, y1), …}, y counted from the top of the page.
"edge" is what stands at the edge of every page (running heads, page numbers): it is kept, but does not cut the text.
"""
import bisect
import re
import unicodedata

_MARK = re.compile(r'(?:[•▪■●○◦‣⁃∙·◆❖➢➤►▶✓✔✗☐☑☒–—*-]|\(?(?:\d{1,3}|[a-zA-Z]|[ivxIVX]{1,5})[.)]|\((?:\d{1,3}|[a-z]{1,2}|[ivx]{1,5})\)|\d{1,2}(?:\.\d{1,2}){1,4}\.?|§\s?\d{1,3}[a-z]?)$')
_BULLET = re.compile(r'[•▪■●○◦‣⁃∙·◆❖➢➤►▶✓✔✗☐☑☒❍–—*-]$')
_ITEM = re.compile(r'(?:[•▪■●○◦‣⁃∙◆❖➢➤►▶✓✔✗☐☑☒❍]|[·–—*-](?=\s)|\(?(?:\d{1,3}|[a-zA-Z]|[ivx]{1,5})[.)](?=\s)|\((?:\d{1,3}|[a-z]{1,2}|[ivx]{1,5})\)(?=\s))\s*')
_RIGHT = re.compile('[\u0590-\u08ff\ufb1d-\ufdff\ufe70-\ufefe]')
_LEFT_RUN = re.compile(r'[0-9A-Za-z\u00c0-\u024f][0-9A-Za-z\u00c0-\u024f.,:/%+\-]*[0-9A-Za-z\u00c0-\u024f%]|[0-9A-Za-z\u00c0-\u024f]')
_EAST = re.compile('[\u3000-\u30ff\u3400-\u9fff\uf900-\ufaff\uff00-\uffef]')
_RAISED = {ord(a): b for a, b in zip('0123456789', '⁰¹²³⁴⁵⁶⁷⁸⁹')}
_DOTS = re.compile(r'(?:\s?[.·…_]){4,}\s?')


class Seg:
    """Words that stand together on one line."""
    __slots__ = ('x0', 'x1', 'y', 'size', 'bits', 'text', 'bold', 'italic', 'n', 'last', 'edge', 'wide', 'mark', 'group')

    def __init__(self, bits):
        self.bits = bits
        self.wide = []
        self.mark = False
        self.group = None
        self.measure()

    def measure(self):
        bits = self.bits
        self.x0, self.x1 = min(b.x0 for b in bits), max(b.x1 for b in bits)
        letters = {}
        for b in bits:
            k = (round(b.size, 1), round(b.y, 1))
            letters[k] = letters.get(k, 0) + len(b.text)
        (self.size, self.y) = max(letters, key=lambda k: (letters[k], k[0]))
        n = sum(len(b.text) for b in bits) or 1
        self.bold = sum(len(b.text) for b in bits if b.font.bold) * 10 > 6 * n
        self.italic = sum(len(b.text) for b in bits if b.font.italic) * 10 > 6 * n
        self.n, self.last = min(b.n for b in bits), max(b.n for b in bits)
        self.edge = max(b.hidden >> 1 for b in bits)
        self.text = _line_text(bits, self.size, self.y)

    @property
    def top(self):
        return self.y + 0.75 * self.size

    @property
    def low(self):
        return self.y - 0.22 * self.size

    def __repr__(self):
        return 'Seg(%.0f-%.0f @%.0f %.1f %r)' % (self.x0, self.x1, self.y, self.size, self.text[:60])


# ---- from pieces to lines -------------------------------------------------------------------------------------------------
def _line_text(bits, size, y):
    """The text of a line: where a gap is a space, raised numbers, writing from right to left."""
    if len(bits) == 1:
        b = bits[0]
        return _turned(b.text) if _RIGHT.search(b.text) else b.text
    gaps = []
    end = bits[0].x1
    for b in bits[1:]:
        gaps.append((b.x0 - end) / (b.size if b.size > 0.6 * size else size))
        end = max(end, b.x1)
    room = bits[0].font.space
    limit = min(0.13, max(0.085, 0.5 * room)) if room else 0.12
    single = sum(1 for b in bits if len(b.text) == 1)
    if single >= 4 and single * 10 >= 6 * len(bits):
        # letters set wide apart: the usual gap stands between letters, only a clearly wider one between words
        keys = [g for g, b in zip(gaps, bits[1:]) if not b.space]
        inner = sorted(g for g in gaps if g > 0.03)
        if len(inner) >= 3:
            base = inner[len(inner) // 2] if len(keys) == len(gaps) else sorted(keys)[len(keys) // 2] if len(keys) > 2 else 0
            if base > 0.07:
                limit = base * 1.35 + 0.1
                if len(keys) < len(gaps):
                    limit = max(limit, 0.5)
    out = [_piece(bits[0], size, y, '')]
    for g, b in zip(gaps, bits[1:]):
        t = _piece(b, size, y, out[-1])
        if (b.space and g > -0.1 or g > limit) and out[-1]:
            if g > 0.02 or not (_EAST.match(t) or _EAST.search(out[-1][-1:])):
                out.append(' ')
        out.append(t)
    t = ''.join(out)
    if '..' in t or '. .' in t or '…' in t or '__' in t:
        t = _DOTS.sub(' … ', t).strip()
    return _turned(t) if _RIGHT.search(t) else t


def _piece(b, size, y, before):
    """A small raised number is written small and raised: "12,50" with the note 2 must not become 12,502."""
    if b.size < 0.82 * size and b.y > y + 0.18 * size and b.text.isdigit() and len(b.text) <= 3 and before and before[-1] not in ' /':
        return b.text.translate(_RAISED)
    return b.text


def _turned(t):
    """Arabic and Hebrew stand on the page from right to left; numbers and Latin words inside keep their way."""
    if len(_RIGHT.findall(t)) * 2 < sum(1 for c in t if c.isalpha()):
        return t
    t = unicodedata.normalize('NFKC', t)[::-1]
    return _LEFT_RUN.sub(lambda m: m[0][::-1], t)


def segments(bits):
    """Joins pieces to lines, as far as nothing but usual spaces is between them."""
    rows, out = {}, []
    for b in sorted(bits, key=lambda b: (b.x0, b.n)):
        size, best, score = b.size, None, 1e9
        k = int(b.y // 6)
        reach = 1 + int(size // 12)
        for i in range(k - reach, k + reach + 1):
            for s in rows.get(i, ()):
                p = s[-1]
                big, small = (p.size, size) if p.size > size else (size, p.size)
                dy = abs(p.y - b.y)
                if small > 0.86 * big:
                    if dy > 0.3 * small:
                        continue
                elif dy > 0.62 * big or small < 0.3 * big:
                    continue
                gap = b.x0 - max(q.x1 for q in s[-3:])
                if gap < -0.6 * small and not (gap > -1.2 * big and small < 0.8 * big):
                    continue
                near = 0 <= b.n - p.n <= 2
                limit = (1.7 if b.space else 1.05) * big if near else (0.75 if b.space else 0.5) * big
                if small <= 0.86 * big and dy > 0.12 * big:
                    limit = min(limit, 0.6 * big)
                if gap > limit:
                    continue
                v = dy * 4 + abs(gap) + (0 if near else 0.3 * size)
                if v < score:
                    best, score = s, v
        if best is not None:
            best.append(b)
            # a line is found again by the height of its last full-sized piece
            if b.size >= 0.86 * max(q.size for q in best[-4:]):
                i = int(b.y // 6)
                if all(best is not s for s in rows.get(i, ())):
                    rows.setdefault(i, []).append(best)
        else:
            s = [b]
            out.append(s)
            rows.setdefault(k, []).append(s)
    return [Seg(s) for s in out]


def _even(bits):
    """The hidden text behind a scanned page often has made-up sizes that change from word to word: then the usual size of the page counts."""
    hidden = [b for b in bits if b.hidden & 1]
    if len(hidden) < 20 or len(hidden) < 0.7 * len(bits):
        return
    pairs = [min(a.size, b.size) / max(a.size, b.size) for a, b in zip(hidden, hidden[1:]) if abs(a.y - b.y) < 0.25 * a.size]
    if sum(1 for r in pairs if r < 0.9) < 0.12 * len(pairs):
        return
    sizes = sorted(b.size for b in hidden for _ in range(min(6, len(b.text))))
    usual = sizes[len(sizes) // 2]
    for b in hidden:
        if 0.6 * usual < b.size < 1.6 * usual:
            b.size = usual


def _single(bits):
    """Text that is drawn twice on the same place (made-up bold type, shadows) counts once."""
    seen, out = {}, []
    for b in bits:
        t = b.text
        k = (t, int(b.x0 // 8), int(b.y // 8))
        twin = False
        for i in (k[1] - 1, k[1], k[1] + 1):
            for j in (k[2] - 1, k[2], k[2] + 1):
                for o in seen.get((t, i, j), ()):
                    if abs(o.x0 - b.x0) < 0.18 * b.size and abs(o.y - b.y) < 0.18 * b.size and abs(o.x1 - b.x1) < 0.3 * b.size:
                        twin = True
                        break
        if not twin:
            seen.setdefault(k, []).append(b)
            out.append(b)
    return out


def _gutters(segs):
    """Cuts lines that run over the gap between two columns. A gap that stands at the same place in the lines above and below is no space, and a gap
    much wider than the others of its line needs only one such neighbour."""
    gaps = []
    for s in segs:
        found, end = [], s.bits[0].x1
        for i, b in enumerate(s.bits[1:], 1):
            if b.x0 - end > 0.12 * s.size:
                found.append((b.x0 - end, end, b.x0, i))
            end = max(end, b.x1)
        if not found:
            continue
        for w, a, b, i in found:
            if w <= 0.55 * s.size:
                continue
            rest = sorted(f[0] for f in found if f[3] != i)
            usual = max(0.2 * s.size, rest[len(rest) // 2]) if rest else 0.3 * s.size
            digits = s.bits[i - 1].text[-1:].isdigit() + s.bits[i].text[:1].isdigit()
            need = 4 if w < 1.6 * usual else 3 if w < 2.2 * usual else 1 if rest or digits else 2
            if digits == 2 and w > 1.6 * usual:
                need = 1
            gaps.append((s.y, a, b, s, i, need))
    if not gaps:
        return segs
    lines = sorted(segs, key=lambda s: -s.y)
    ys = [-s.y for s in lines]
    cut = {}
    for y, a, b, s, i, need in gaps:
        if _breaks(lines, ys, y, a, b, s.size) >= need:
            cut.setdefault(id(s), []).append(i)
    if not cut:
        return segs
    out = []
    for s in segs:
        if id(s) not in cut:
            out.append(s)
            continue
        at = [0] + sorted(cut[id(s)]) + [len(s.bits)]
        out.extend(Seg(s.bits[a:b]) for a, b in zip(at, at[1:]) if b > a)
    return out


def _heal(segs):
    """Puts a line together again that has one wide space (after a full stop, in spread lines): the lines above and below run on at this place."""
    if len(segs) < 3:
        return segs
    lines = sorted(segs, key=lambda s: (-s.y, s.x0))
    ys = [-s.y for s in lines]
    pairs = []
    for i, a in enumerate(lines):
        for j in range(bisect.bisect_left(ys, -a.y - 0.3 * a.size), len(lines)):
            b = lines[j]
            if a.y - b.y > 0.3 * a.size:
                break
            gap = b.x0 - a.x1
            if b is a or not -0.2 * a.size < gap < 3.2 * a.size or min(a.size, b.size) < 0.86 * max(a.size, b.size):
                continue
            if any(c is not a and c is not b and abs(c.y - a.y) < 0.4 * a.size and c.x0 < b.x0 and c.x1 > a.x1 for c in lines[max(0, i - 12):j + 12]):
                continue
            if 0 < b.n - a.last <= 1 and gap < 2.6 * a.size and (a.text[-1:] in '.,;:' and b.text[:1].isalpha() or a.bits[-1].hidden & b.bits[0].hidden & 1) and _breaks(lines, ys, a.y, a.x1, b.x0, a.size) < 3:
                pairs.append((a, b))
                continue
            ok, seen = True, 0
            for way in (1, -1):
                k = bisect.bisect_left(ys, -a.y - way * 0.45 * a.size) - 1 if way > 0 else bisect.bisect_right(ys, -a.y + 0.45 * a.size)
                first = None
                while 0 <= k < len(lines):
                    t = lines[k]
                    d = abs(t.y - a.y)
                    if d > 1.75 * a.size or first is not None and d > first + 0.3 * a.size:
                        break
                    if t.x1 > a.x1 - a.size and t.x0 < b.x0 + a.size:
                        if first is None:
                            first = d
                        # it crosses the place without a gap of its own there
                        free = t.x0 > a.x1 - 0.2 * a.size or t.x1 < b.x0 + 0.2 * a.size
                        end = t.bits[0].x1
                        for q in t.bits[1:]:
                            if min(b.x0, q.x0) - max(a.x1, end) > 0.45 * a.size:
                                free = True
                            end = max(end, q.x1)
                        seen += 1
                        if free:
                            ok = False
                    k -= way
            if ok and seen >= 2:
                pairs.append((a, b))
    if not pairs:
        return segs
    after = {}
    for a, b in pairs:
        if id(a) not in after or after[id(a)].x0 > b.x0:
            after[id(a)] = b
    has = {id(b) for b in after.values()}
    out = []
    for s in segs:
        if id(s) in has:
            continue
        bits, t = list(s.bits), s
        while id(t) in after:
            t = after.pop(id(t))
            bits += t.bits
        out.append(Seg(bits) if t is not s else s)
    return out


def _breaks(lines, ys, y, a, b, size):
    """How many lines above and below leave the place from a to b free as well, without a break?"""
    near = lines[bisect.bisect_left(ys, -y - 9 * size):bisect.bisect_right(ys, -y + 9 * size)]
    count = 0
    for way in (1, -1):
        rows, last = [], y
        for t in sorted((t for t in near if (t.y - y) * way > 0.4 * size), key=lambda t: way * t.y):
            if rows and abs(t.y - last) < 0.4 * size:
                rows[-1].append(t)
            else:
                rows.append([t])
                last = t.y
        for row in rows:
            if not _leaves_free(row, a, b, size):
                break
            count += 1
    return count


def _leaves_free(row, a, b, size):
    """Is the place from a to b free in this line, with text on both sides of it?"""
    left = right = False
    for t in row:
        if t.x1 <= a + 0.3 * size:
            left = True
        elif t.x0 >= b - 0.3 * size:
            right = True
        else:
            end = t.bits[0].x1
            for q in t.bits[1:]:
                if min(b, q.x0) - max(a, end) > 0.4 * size:
                    left = right = True
                    break
                end = max(end, q.x1)
            else:
                return False
    return left and right


# ---- blocks: lines below each other ----------------------------------------------------------------------------------------
class Block:
    __slots__ = ('segs', 'x0', 'x1', 'top', 'low', 'kind', 'data', 'n', 'size')

    def __init__(self, segs, kind='text', data=None):
        self.segs, self.kind, self.data = segs, kind, data
        self.x0, self.x1 = min(s.x0 for s in segs), max(s.x1 for s in segs)
        self.top, self.low = max(s.top for s in segs), min(s.low for s in segs)
        self.n = min(s.n for s in segs)
        sizes = {}
        for s in segs:
            sizes[s.size] = sizes.get(s.size, 0) + len(s.text)
        self.size = max(sizes, key=sizes.get)

    def __repr__(self):
        return 'Block(%s %.0f-%.0f %.0f-%.0f %d %r)' % (self.kind, self.x0, self.x1, self.top, self.low, len(self.segs), self.segs[0].text[:40])


def _over(a, b):
    return min(a.x1, b.x1) - max(a.x0, b.x0)


def _prose(segs):
    """Lines that belong to running text: long, and nearly as wide as the whole."""
    if len(segs) < 3:
        return False
    wide = max(s.x1 for s in segs) - min(s.x0 for s in segs)
    full = segs[:-1]
    fill = sum(s.x1 - s.x0 for s in full) / len(full) / (wide or 1)
    words = sum(len(s.text.split()) for s in segs) / len(segs)
    letters = sum(len(s.text) for s in segs) / len(segs)
    return fill > 0.72 and words >= 3.6 and letters >= 20


def _alone(chain, segs):
    """Is it a column of text, or the first column of a table? In a table the file writes the other cells of a row before it goes on to the next line."""
    on = sum(1 for a, b in zip(chain, chain[1:]) if 0 < b.n - a.last <= 2)
    if on >= 0.5 * (len(chain) - 1):
        return True
    ids = {id(s) for s in chain}
    x0, x1 = min(s.x0 for s in chain), max(s.x1 for s in chain)
    beside = 0
    for s in chain:
        beside += any(id(t) not in ids and abs(t.y - s.y) < 0.4 * s.size and (0 < t.n - s.last <= 2 or 0 < s.n - t.last <= 2) and (t.x0 >= x1 - 1 or t.x1 <= x0 + 1) for t in segs)
    return beside < 0.4 * len(chain)


def chains(segs):
    """Puts lines below each other into blocks, as long as there is exactly one line below and one above."""
    segs = sorted(segs, key=lambda s: (-s.y, s.x0))
    ys = [-s.y for s in segs]
    below, above = {}, {}
    for i, s in enumerate(segs):
        found, first = [], None
        for j in range(bisect.bisect_right(ys, -s.y + 0.3 * s.size), len(segs)):
            t = segs[j]
            d = s.y - t.y
            if d > 2.6 * max(s.size, t.size) or first is not None and d > first + 0.45 * s.size:
                break
            if _over(s, t) > 0.1 * min(s.size, t.size):
                if first is None:
                    first = d
                found.append(j)
        below[i] = found
        for j in found:
            above.setdefault(j, []).append(i)
    nxt, spacing = {}, {}
    out, start = [], []
    for i, s in enumerate(segs):
        if len(below[i]) != 1:
            continue
        j = below[i][0]
        t = segs[j]
        ups = [k for k in above.get(j, ()) if segs[k].y - t.y < s.y - t.y + 0.45 * t.size]
        if ups != [i] or j in spacing:
            continue
        d, size = s.y - t.y, max(s.size, t.size)
        if min(s.size, t.size) < 0.87 * size:
            continue
        had = spacing.get(i)
        if had is not None and not (d < had * 1.22 and d > had * 0.75) or had is None and d > 1.95 * size:
            continue
        over = _over(s, t)
        if not (abs(s.x0 - t.x0) < 3.2 * size or abs(s.x1 - t.x1) < 1.2 * size or abs(s.x0 + s.x1 - t.x0 - t.x1) < 2 * size) or over < 0.35 * min(s.x1 - s.x0, t.x1 - t.x0):
            continue
        nxt[i] = j
        spacing[j] = min(d, had) if had is not None else d
    has = set(nxt.values())
    for i, s in enumerate(segs):
        if i in has:
            continue
        chain = [s]
        while i in nxt:
            i = nxt[i]
            chain.append(segs[i])
        out.append(chain)
    return out


# ---- tables with lines around the cells -----------------------------------------------------------------------------------
def _merge(lines, gap):
    """Lines on the same height become one, as far as they touch: [(place, from, to)]."""
    out = []
    lines.sort()
    group = []
    for p, a, b in lines + [(1e9, 0, 0)]:
        if group and p - group[0][0] > 2.2:
            place = sum(g[0] for g in group) / len(group)
            spans = []
            for _, x, y in sorted(group, key=lambda g: g[1]):
                if spans and x <= spans[-1][1] + gap:
                    spans[-1][1] = max(spans[-1][1], y)
                else:
                    spans.append([x, y])
            out.extend((place, x, y) for x, y in spans)
            group = []
        group.append((p, a, b))
    return out


def grids(rules, boxes, width, height):
    """Finds nets of lines: [(columns, rows, {(row, column): (rowspan, colspan)})], places from the bottom of the page."""
    level, up = [], []
    for x0, y0, x1, y1 in rules:
        if x1 - x0 >= y1 - y0:
            if x1 - x0 > 5:
                level.append(((y0 + y1) / 2, x0, x1))
        elif y1 - y0 > 4:
            up.append(((x0 + x1) / 2, y0, y1))
    for x0, y0, x1, y1 in boxes:                    # coloured cells have edges as well
        if 6 < y1 - y0 < 0.11 * max(width, height):
            level += [(y0, x0, x1), (y1, x0, x1)]
            up += [(x0, y0, y1), (x1, y0, y1)]
    if len(level) > 4000 or len(up) > 4000:
        return []
    level, up = _merge(level, 3), _merge(up, 3)
    level, up = [v for v in level if v[2] - v[1] > 8], [v for v in up if v[2] - v[1] > 6]
    # which lines touch each other
    group = list(range(len(level) + len(up)))

    def root(i):
        while group[i] != i:
            group[i] = group[group[i]]
            i = group[i]
        return i
    order = sorted(range(len(up)), key=lambda i: up[i][0])
    xs = [up[i][0] for i in order]
    for i, (y, a, b) in enumerate(level):
        for k in range(bisect.bisect_left(xs, a - 3), bisect.bisect_right(xs, b + 3)):
            j = order[k]
            if up[j][1] - 3 <= y <= up[j][2] + 3:
                group[root(i)] = root(len(level) + j)
    nets = {}
    for i in range(len(group)):
        nets.setdefault(root(i), []).append(i)
    out = []
    for net in nets.values():
        hs, vs = [level[i] for i in net if i < len(level)], [up[i - len(level)] for i in net if i >= len(level)]
        if len(hs) < 2 or len(vs) < 1:
            continue
        x0, x1 = min(h[1] for h in hs), max(h[2] for h in hs)
        y0, y1 = min(min(h[0] for h in hs), min(v[1] for v in vs)), max(max(h[0] for h in hs), max(v[2] for v in vs))
        cols = _places([v[0] for v in vs] + [x0, x1], 4)
        rows = _places([h[0] for h in hs], 3)
        if len(cols) < 2 or len(rows) < 2 or len(cols) > 80 or len(rows) > 300:
            continue
        out.append(_cells(cols, rows, hs, vs) + ((x0, y0, x1, y1),))
    return out


def _places(v, near):
    out = []
    for p in sorted(v):
        if out and p - out[-1][-1] <= near:
            out[-1].append(p)
        else:
            out.append([p])
    return [sum(g) / len(g) for g in out]


def _cells(cols, rows, hs, vs):
    """The cells of a net, big ones joined: {(row from the top, column): (rowspan, colspan)}."""
    nr, nc = len(rows) - 1, len(cols) - 1
    wall, floor = {}, {}
    for x, a, b in vs:
        j = min(range(nc + 1), key=lambda k: abs(cols[k] - x))
        for i in range(nr):
            if a <= rows[i] + 0.35 * (rows[i + 1] - rows[i]) and b >= rows[i + 1] - 0.35 * (rows[i + 1] - rows[i]):
                wall[i, j] = True
    for y, a, b in hs:
        i = min(range(nr + 1), key=lambda k: abs(rows[k] - y))
        for j in range(nc):
            if a <= cols[j] + 0.35 * (cols[j + 1] - cols[j]) and b >= cols[j + 1] - 0.35 * (cols[j + 1] - cols[j]):
                floor[i, j] = True
    used, cells = set(), {}
    for i in range(nr - 1, -1, -1):
        for j in range(nc):
            if (i, j) in used:
                continue
            w = 1
            while j + w < nc and (i, j + w) not in used and not wall.get((i, j + w)):
                w += 1
            h = 1
            while i - h >= 0 and all((i - h, k) not in used and not floor.get((i - h + 1, k)) for k in range(j, j + w)) and not any(wall.get((i - h, k)) for k in range(j + 1, j + w)):
                h += 1
            for a in range(h):
                for b in range(w):
                    used.add((i - a, j + b))
            cells[nr - 1 - i, j] = (h, w)
    return cols, rows, cells


def _paragraph(lines):
    """Lines of one cell or paragraph as one text: words cut at the end of a line are put together again."""
    out = ''
    for t in lines:
        t = t.strip()
        if not t:
            continue
        out = join(out, t) if out else t
    return out


_CUT = re.compile(r'([^\W\d_]{2,})[-\u00ad\u2010]$')


def join(a, b):
    """Puts the end of a line and the start of the next one together. A hyphen goes away when it only cut the word."""
    if not a or not b:
        return a or b
    if a[-1] == '\u00ad':
        return a[:-1] + b
    m = _CUT.search(a)
    if m and b[0].isalpha():
        word = re.match(r'[^\W\d_]+', b)[0]
        if b[0].islower():
            # "Haupt- und Nebenkosten", "vor- oder nachher": this hyphen stands for a word that is left out
            if word in ('und', 'oder', 'bzw', 'sowie', 'bis', 'noch', 'and', 'or', 'to') and not b[len(word):len(word) + 1].isalpha():
                return a + ' ' + b
            return a[:-1] + b
        return a + b                # "E-" + "Mail", "DIN-" + "Norm": the hyphen belongs to the word
    if a[-1] in '-/' and len(a) > 1 and a[-2].isalnum() and b[0].isalnum() or a[-1] in '‐‑':
        return a + b
    if _EAST.match(a[-1]) and _EAST.match(b[0]):
        return a + b
    return a + ' ' + b


def _ruled(grid, segs, level):
    """The table inside a net of lines, or None when it is a frame or a drawing."""
    cols, rows, cells, box = grid
    inside = [s for s in segs if box[0] - 2 <= (s.x0 + s.x1) / 2 <= box[2] + 2 and box[1] - 2 <= s.y + 0.3 * s.size <= box[3] + 2]
    if not inside:
        return None
    size = sorted(s.size for s in inside)[len(inside) // 2]
    walls = cols[1:-1]
    # a line that runs over a wall belongs to several cells: it is cut there, as far as it has a gap at that place
    parts = []
    for s in inside:
        cuts = [[]]
        for b in s.bits:
            if cuts[-1]:
                p = cuts[-1][-1]
                if any(p.x1 - 0.4 * b.size <= w <= b.x0 + 0.4 * b.size and _wall_at(cells, cols, rows, w, s.y + 0.3 * s.size) for w in walls):
                    cuts.append([])
            cuts[-1].append(b)
        parts += [Seg(c) for c in cuts] if len(cuts) > 1 else [s]
    nr = len(rows) - 1
    filled = {}
    for s in parts:
        i, j = bisect.bisect_right(rows, s.y + 0.3 * s.size) - 1, bisect.bisect_right(cols, (s.x0 + min(s.x1, s.x0 + 6 * s.size)) / 2) - 1
        at = nr - 1 - i, j
        filled.setdefault(at if at in cells else next(((r, c) for (r, c), (h, w) in cells.items() if r <= at[0] < r + h and c <= at[1] < c + w), at), []).append(s)
    if len(cells) < 3 or len(filled) < 3 or len(filled) < 0.2 * len(cells):
        return None
    # cells full of running text: the net alone says what a cell is; a net around the columns of a newspaper is no table
    prose, letters = {}, {}
    for at, segs_in in filled.items():
        letters[at] = sum(len(s.text) for s in segs_in)
        prose[at] = sum(len(s.text) for c in chains(segs_in) if len(c) >= 4 and _prose(c) for s in c) if len(segs_in) >= 4 else 0
    total = sum(letters.values())
    most = max(letters, key=letters.get)
    if letters[most] > 0.6 * total and prose[most] > 0.4 * letters[most]:
        return None
    if sum(prose.values()) > 0.35 * total:
        return inside, _netted(cells, filled, nr, len(cols) - 1)
    lines = _rows(parts)
    edges = _columns(lines, walls, size)
    if not edges or len(lines) < 2:
        return None
    table = Table(lines, edges, size, level, True).made()
    if len(table) < 2 or sum(1 for r in table for c in r if c[0] and c[2]) < 4:
        return None
    return inside, table


def _netted(cells, filled, nr, nc):
    """The table exactly as the net shows it: [[(text, bold, first), …], …], without empty rows and columns."""
    table = [[('', False, True)] * nc for _ in range(nr)]
    for (r, c), (h, w) in cells.items():
        segs = filled.get((r, c))
        if not segs:
            continue
        text = '\n'.join(_paragraph([s.text for s in b.segs]) for b in ordered([Block(x) for x in chains(_marks(segs))]))
        for i in range(h):
            for j in range(w):
                if r + i < nr and c + j < nc:
                    table[r + i][c + j] = text, all(s.bold for s in segs), not (i or j)
    keep = [j for j in range(nc) if any(row[j][0] and row[j][2] for row in table)]
    return [[row[j] for j in keep] for row in table if any(row[j][0] and row[j][2] for j in keep)]


def _wall_at(cells, cols, rows, x, y):
    """Does this wall really stand between two cells at this height, or do they form one big cell?"""
    nr = len(rows) - 1
    i = nr - bisect.bisect_right(rows, y)
    j = min(range(len(cols)), key=lambda k: abs(cols[k] - x))
    return not any(r <= i < r + h and c < j < c + w for (r, c), (h, w) in cells.items())


def _parted(lines, x):
    """In how many lines does this wall stand between two texts, without cutting one?"""
    n = 0
    for r in lines:
        if any(s.x0 < x - 0.4 * s.size and s.x1 > x + 0.4 * s.size for s in r):
            n -= 1
        elif any(s.x1 <= x + 0.4 * s.size for s in r) and any(s.x0 >= x - 0.4 * s.size for s in r):
            n += 1
    return n


def _columns(lines, walls, size):
    """The columns of a net of lines: walls without text between them count once, and a tall column may hold smaller ones."""
    walls = sorted(walls)
    while True:                     # columns whose texts stand below each other are one column with crooked lines
        where = [[1e9, -1e9, 0] for _ in range(len(walls) + 1)]
        both = [0] * len(walls)
        for r in lines:
            here = set()
            for s in r:
                j = bisect.bisect_right(walls, s.x0 + 0.35 * s.size)
                k = max(j, bisect.bisect_left(walls, s.x1 - 0.35 * s.size))
                if k > j:
                    continue
                here.add(j)
                w = where[j]
                w[0], w[1], w[2] = min(w[0], s.x0), max(w[1], s.x1), w[2] + 1
            for j in here:
                if j + 1 in here:
                    both[j] += 1
        for j in range(len(walls)):
            a, b = where[j], where[j + 1]
            if not a[2] or not b[2]:
                # an empty column between two walls: the wall that cuts fewer texts stays
                k = j if not a[2] else j + 1
                near = [i for i in (k - 1, k) if 0 <= i < len(walls)]
                if len(near) == 2 and _parted(lines, walls[near[0]]) < _parted(lines, walls[near[1]]):
                    del walls[near[0]]
                else:
                    del walls[near[-1]]
                break
            if not both[j] and min(a[1], b[1]) - max(a[0], b[0]) > 0.3 * min(a[1] - a[0], b[1] - b[0]):
                del walls[j]
                break
        else:
            break
    more = []
    for j in range(len(walls) + 1):
        lo, hi = walls[j - 1] if j else -1e9, walls[j] if j < len(walls) else 1e9
        inner = [[s for s in r if s.x0 >= lo - 2 and s.x1 <= hi + 2] for r in lines]
        inner = [r for r in inner if r]
        if sum(1 for r in inner if len(r) >= 2) >= max(3, 0.5 * len(inner)):
            more += _strips_free(inner, size)
    if more:
        lines[:] = _cut_rows(lines, more, size)
    return sorted(walls + [m[0] for m in more])


def _cell_text(segs):
    """(text, bold) of the lines in one cell."""
    if not segs:
        return '', False
    rows = []
    for s in sorted(segs, key=lambda s: (-s.y, s.x0)):
        if rows and abs(rows[-1][0].y - s.y) < 0.45 * max(s.size, rows[-1][0].size):
            rows[-1].append(s)
        else:
            rows.append([s])
    return _paragraph([' '.join(s.text for s in sorted(r, key=lambda s: s.x0)) for r in rows]), all(s.bold for s in segs)


# ---- tables without lines around the cells ---------------------------------------------------------------------------------
_NUMBER = re.compile(r'[^\w]{0,3}(?:(?:EUR|USD|CHF|US)\s?)?[+\-–−±<>~≤≥=]?\s?[$€£]?\s?\d[\d.,:/\s\-–−±()%x×*†‡]*(?:\s?(?:%|‰|€|\$|£|EUR|USD|CHF|[A-Za-zµ°²³]{1,3}))?[^\w]{0,3}$')
_EMPTY = re.compile(r'(?:[-–—−.…*/x×✓✗•n]{1,3}|n/?a|k\.?\s?A\.?)$', re.I)


def _rows(segs):
    """Lines that stand side by side: [[Seg, …]] from top to bottom, each from left to right."""
    out = []
    for s in sorted(segs, key=lambda s: (-s.y, s.x0)):
        if out and abs(out[-1][0].y - s.y) < 0.42 * min(s.size, out[-1][0].size):
            out[-1].append(s)
        else:
            out.append([s])
    for r in out:
        r.sort(key=lambda s: s.x0)
    return out


def _strips_free(rows, size):
    """The free strips between the columns: places from top to bottom that (nearly) no line crosses. The fullest rows decide, for headings may run over
    several columns: [(middle, from, to)]"""
    counts = sorted(len(r) for r in rows)
    top = counts[int(0.85 * (len(counts) - 1) + 0.5)]
    full = [r for r in rows if len(r) >= max(2, 0.75 * top)]
    if len(full) < max(2, 0.25 * len(rows)):
        full = rows
    ends = sorted((x, d) for r in full for s in r for x, d in ((s.x0, 1), (s.x1, -1)))
    many = sum(1 for r in full if len(r) >= 2)
    allow = 0 if many < 4 else max(1, int(0.2 * len(full)))
    # how many lines cross every place
    n, steps = 0, []
    for i, (x, d) in enumerate(ends):
        n += d
        if i + 1 < len(ends) and ends[i + 1][0] > x:
            steps.append((x, ends[i + 1][0], n))
    out, i = [], 0
    while i < len(steps):
        if steps[i][2] > allow:
            i += 1
            continue
        j = i
        while j + 1 < len(steps) and steps[j + 1][2] <= allow:
            j += 1
        low = min(k[2] for k in steps[i:j + 1])
        # the widest place with the fewest lines over it
        best, k = None, i
        while k <= j:
            if steps[k][2] == low:
                m = k
                while m + 1 <= j and steps[m + 1][2] == low:
                    m += 1
                if best is None or steps[m][1] - steps[k][0] > best[1] - best[0]:
                    best = steps[k][0], steps[m][1]
                k = m
            k += 1
        if best and best[1] - best[0] >= 0.4 * size and i > 0 and j < len(steps) - 1:
            mid = (best[0] + best[1]) / 2
            both = sum(1 for r in full if any(s.x1 <= mid for s in r) and any(s.x0 >= mid for s in r))
            if both >= 2 and both >= 0.2 * many:
                out.append((mid, best[0], best[1]))
        i = j + 1
    return out


def _cut_rows(rows, strips, size):
    """Headings that stand close together are cut where the columns below them are."""
    out = []
    for r in rows:
        new = []
        for s in r:
            at, end = [], s.bits[0].x1
            inner = sorted(b.x0 - a.x1 for a, b in zip(s.bits, s.bits[1:]) if b.x0 - a.x1 > 0.1 * s.size)
            usual = inner[len(inner) // 2] if len(inner) > 2 else 0.28 * s.size
            for i, b in enumerate(s.bits[1:], 1):
                gap = b.x0 - end
                if gap > max(0.4 * s.size, 1.35 * min(usual, 0.4 * s.size)) and any(min(b.x0, y) - max(end, x) > 0.2 * s.size for _, x, y in strips):
                    at.append(i)
                end = max(end, b.x1)
            if at:
                at = [0] + at + [len(s.bits)]
                new += [Seg(s.bits[a:b]) for a, b in zip(at, at[1:])]
            else:
                new.append(s)
        out.append(new)
    return out


def _word(seg):
    """Width of the first word of a line."""
    end = seg.bits[0].x1
    for b in seg.bits[1:]:
        if b.space or b.x0 - end > 0.15 * seg.size:
            break
        end = b.x1
    return end - seg.bits[0].x0


def _full(up, down, right, room):
    """Did the upper line end because the next word had no room any more? 1 yes, -1 no, 0 nobody knows. The column is at least as wide as its longest
    line ("right") and at most as wide as the place it has ("room")."""
    end = up.x1 + 0.25 * up.size + _word(down) + 0.1 * up.size
    return -1 if end < right else 1 if end > room else 0


def _steps(rows):
    """The usual small and the large distance between lines, when there are two kinds: the limit between them, else None."""
    d = sorted(a[0].y - b[0].y for a, b in zip(rows, rows[1:]))
    if len(d) < 3:
        return None
    best, at = 1.0, None
    for a, b in zip(d, d[1:]):
        if a > 0 and b / a > best:
            best, at = b / a, (a + b) / 2
    return at if best > 1.22 else None


class Table:
    """Lines with their places in the columns, on the way to rows and cells."""

    def __init__(self, rows, edges, size, level, net=False):
        self.rows, self.edges, self.size, self.nc, self.level, self.net = rows, edges, size, len(edges) + 1, level, net
        self.cells, self.spans = [], []
        self.right = [0.0] * self.nc
        for r in rows:
            cells, spans = [[] for _ in range(self.nc)], {}
            for s in r:
                i, j = self.place(s)
                cells[i].append(s)
                if j > i and len(r) > 1:
                    spans[i] = max(spans.get(i, 1), j - i + 1)
                elif j == i:
                    self.right[i] = max(self.right[i], s.x1)
            self.cells.append(cells)
            self.spans.append(spans)
        # how much room each column has at most
        self.room = []
        for i in range(self.nc):
            if i + 1 < self.nc:
                starts = [c[i + 1][0].x0 for c in self.cells if c[i + 1]]
                self.room.append(max(self.right[i], min([edges[i] + (0 if net else size)] + starts) - 0.5 * size))
            else:
                self.room.append(max([self.right[i]] + [b for y, a, b in level if rows[-1][0].y - 2 * size < y < rows[0][0].y + 2 * size and a < self.right[i] < b + 1 and b - a < 2000]))

    def place(self, s):
        i = bisect.bisect_right(self.edges, s.x0 + 0.35 * s.size)
        j = max(i, bisect.bisect_left(self.edges, s.x1 - 0.35 * s.size))
        return min(i, self.nc - 1), min(j, self.nc - 1)

    def lined(self, k):
        """Is there a drawn line between line k and the one above it?"""
        up, now = self.rows[k - 1], self.rows[k]
        y1, y0 = up[0].y - 0.1 * self.size, now[0].y + 0.55 * now[0].size
        a, b = min(s.x0 for s in now), max(s.x1 for s in now)
        return any(y0 < y < y1 and x0 < b - 1 and x1 > a + 1 and x1 - x0 > 1.5 * self.size for y, x0, x1 in self.level)

    def goes_on(self, k, limit):
        """Is line k the next line of the cells above it (and no row of its own)?"""
        up, now, old = self.rows[k - 1], self.cells[k], self.cells[k - 1]
        step = up[0].y - self.rows[k][0].y
        if step > 2.2 * self.size or self.lined(k):
            return False
        filled = [i for i in range(self.nc) if now[i]]
        score = 0.8 if self.net else 0.0
        votes = []
        for i in filled:
            s = now[i][0]
            if _NUMBER.match(s.text) and not (old[i] and old[i][-1].text[-1:] in '-,/'):
                score -= 2 if old[i] and _NUMBER.match(old[i][0].text) or not old[i] else 0.7
            elif old[i]:
                u = old[i][-1]
                if u.text[-1:] == '…':
                    votes.append(-1)
                    continue
                votes.append(_full(u, s, self.right[i] or s.x1, self.room[i]))
                if u.text[-1:] in '-\u00ad/,&' or s.text[:1].islower() or u.text.rsplit(' ', 1)[-1].lower() in _OPEN:
                    score += 1.2
            else:
                above = next((self.cells[j][i] for j in range(k - 2, max(-1, k - 5), -1) if self.cells[j][i]), None)
                votes.append(-1 if above is None else -0.5)
        if votes:
            score += 1.6 * sum(votes) / len(votes)
        if not now[0]:
            score += 1.0
        else:
            score -= 1.0
            if len(filled) == 1 and old[0] and now[0][0].x0 > old[0][0].x0 + 0.4 * self.size:
                score += 1.0
        if limit is not None:
            score += 1.4 if step < limit else -2.5
        if self.spans[k] or self.spans[k - 1]:
            score -= 1.5
        if len(filled) >= 3 and now[0] and all(bool(a) == bool(b) for a, b in zip(now, old)):
            score -= 1.6            # every column begins anew
        if len(filled) == 1 and filled[0] > 0:
            score += 0.6
        return score > 0

    def made(self):
        """[[(text, bold, is it the first place of this cell), …], …]: a text over several columns stands in each of them."""
        limit = _steps(self.rows)
        groups = [[0]]
        for k in range(1, len(self.rows)):
            if self.goes_on(k, limit):
                groups[-1].append(k)
            else:
                groups.append([k])
        out = []
        for g in groups:
            row, i, spans = [], 0, {}
            for k in g:
                spans.update(self.spans[k])
            while i < self.nc:
                w = min(spans.get(i, 1), self.nc - i)
                t = _cell_text([s for k in g for c in self.cells[k][i:i + w] for s in c])
                row += [t + (n == 0,) for n in range(w)]
                i += w
            out.append(row)
        return out


_OPEN = {'und', 'oder', 'der', 'die', 'das', 'des', 'dem', 'den', 'für', 'mit', 'von', 'vom', 'zu', 'zur', 'zum', 'im', 'in', 'auf', 'bei', 'nach', 'the', 'and', 'or', 'of', 'for', 'to', 'with', 'from', 'by', 'on', 'at', 'a', 'an', '&', '–', '-'}


def _rowwise(rows):
    """How often the file writes cells side by side one after the other (1), and not one column after the other (0)."""
    order = {id(s): i for i, s in enumerate(sorted((s for r in rows for s in r), key=lambda s: s.n))}
    pairs = [(a, b) for r in rows for a, b in zip(r, r[1:])]
    if not pairs:
        return 0.0
    many = sum(1 for r in rows if len(r) >= 2)
    reach = 2 if many > 3 else 1
    return sum(1 for a, b in pairs if 0 < order[id(b)] - order[id(a)] <= reach) / len(pairs)


def _good(rows, edges, level):
    """Is it a table, or only text that happens to stand side by side?"""
    many = [r for r in rows if len(r) >= 2]
    if len(many) < 2 or not edges:
        return False
    segs = [s for r in rows for s in r]
    nc = len(edges) + 1
    size = segs[0].size
    first = [r[0] for r in many]
    if nc == 2 and sum(1 for s in first if _MARK.match(s.text)) >= 0.6 * len(first):
        return False                # a list with bullets or numbers
    if sum(1 for s in segs if len(s.text) <= 2 and not s.text.isalnum() and not _EMPTY.match(s.text)) > 0.3 * len(segs) or sum(1 for s in segs for b in s.bits if b.font.math) > 0.4 * sum(len(s.bits) for s in segs):
        return False                # pieces of a formula
    words = sum(len(s.text.split()) for s in segs) / len(segs)
    inner = [s for r in many for s in r[1:]]
    numbers = sum(1 for s in inner if _NUMBER.match(s.text) or _EMPTY.match(s.text)) / len(inner)
    way = _rowwise(rows)
    top, low = rows[0][0].y + 1.8 * size, rows[-1][0].y - 1.5 * size
    x0, x1 = min(s.x0 for s in segs), max(s.x1 for s in segs)
    lines = sum(1 for y, a, b in level if low < y < top and min(b, x1) - max(a, x0) > 0.7 * (x1 - x0))
    score = 0.0
    score += 1.6 if way > 0.75 else 0.7 if way > 0.5 else -1.0 if way > 0.2 else -1.8
    score += 1.6 if numbers > 0.6 else 1.0 if numbers > 0.35 else 0.0
    score += 0.9 if nc >= 4 else 0.5 if nc == 3 else 0.0
    score += 1.4 if lines >= 2 else 0.6 if lines else 0.0
    score += 0.6 if words <= 3.5 else 0.0 if words <= 7 else -1.0
    score += 0.5 if len(many) >= 4 else -0.6 if len(many) == 2 else 0.0
    return score >= 1.0


def _bands(prose):
    """The free strips between columns of running text: [(from, to, low, top)]."""
    out = []
    for a in prose:
        for b in prose:
            if a.x1 < b.x0 and min(a.top, b.top) - max(a.low, b.low) > 0 and not any(c is not a and c is not b and c.x0 < b.x0 and c.x1 > a.x1 and c.low < min(a.top, b.top) and c.top > max(a.low, b.low) for c in prose):
                out.append((a.x1, b.x0, min(a.low, b.low), max(a.top, b.top)))
    return out


def _strips(prose, segs, level):
    """The strips, made longer upwards and downwards as far as no line of text, no drawn line and no wide gap comes in between."""
    out = []
    heights = sorted(segs, key=lambda s: s.y)
    ys = [s.y for s in heights]
    for x0, x1, low, top in _bands(prose):
        if any(abs(o[0] - x0) < 2 and abs(o[1] - x1) < 2 and o[2] <= low and o[3] >= top for o in out):
            continue
        mid, half = (x0 + x1) / 2, max(1.0, (x1 - x0) * 0.2)
        ends = []
        for way in (1, -1):
            last = top if way > 0 else low
            i = bisect.bisect_left(ys, last) if way > 0 else bisect.bisect_right(ys, last) - 1
            while 0 <= i < len(heights):
                s = heights[i]
                if s.x0 < mid - half and s.x1 > mid + half:
                    break
                away = s.low - last if way > 0 else last - s.top
                if away > 1.7 * s.size or any(min(last, s.y) < y < max(last, s.y) and a < x0 - 20 and b > x1 + 20 for y, a, b in level):
                    break
                last = max(last, s.top) if way > 0 else min(last, s.low)
                i += way
            ends.append(last)
        out.append((x0, x1, ends[1], ends[0]))
    return out


def loose_tables(segs, prose, level, all_segs):
    """Rows of short texts that stand below each other in columns: [(segs, table)]."""
    strips = _strips(prose, all_segs, level)
    out = []
    done = set()
    for y1, y0, a, b in _ruled_bands(segs, level, strips):
        inside = [s for s in segs if id(s) not in done and a - s.size <= (s.x0 + s.x1) / 2 <= b + s.size and s.x0 > a - 3 * s.size and s.x1 < b + 3 * s.size and y0 < s.y + 0.3 * s.size < y1]
        rows = _rows(inside)
        if len(rows) < 2:
            continue
        size = sorted(s.size for s in inside)[len(inside) // 2]
        free = _strips_free(rows, size)
        rows = _cut_rows(rows, free, size)
        edges = [f[0] for f in free]
        if edges and _good(rows, edges, level):
            out.append((inside, Table(rows, edges, size, level).made()))
            done |= {id(s) for s in inside}
    units = []
    for r in _rows([s for s in segs if id(s) not in done]):
        part = [r[0]]
        for s in r[1:]:
            p = part[-1]
            mid = s.y + 0.3 * s.size
            if any(p.x1 <= x1 and s.x0 >= x0 and p.x1 < s.x0 and low < mid < top and p.x0 < x0 and s.x1 > x1 for x0, x1, low, top in strips) or any(b.x0 < s.x0 and b.x1 > p.x1 and b.low < mid < b.top for b in prose):
                units.append(part)
                part = []
            part.append(s)
        units.append(part)
    used = set()
    for k, row in enumerate(units):
        if k in used or len(row) < 2:
            continue
        take = _grow(units, k, used)
        rows = [units[j] for j in take]
        size = row[0].size
        if len(rows) < 2:
            continue
        free = _strips_free(rows, size)
        edges, cut = [f[0] for f in free], _cut_rows(rows, free, size)
        if edges and _good(cut, edges, level):
            used.update(take)
            out.append(([s for r in rows for s in r], Table(cut, edges, size, level).made()))
    return out


def _ruled_bands(segs, level, strips):
    """Tables that have only lines from left to right, equally long: [(top, bottom, left, right)]."""
    lines = sorted(((y, a, b) for y, a, b in level if b - a > 40), key=lambda v: -v[0])
    rows = _rows(segs)
    ys = [-(r[0].y + 0.3 * r[0].size) for r in rows]
    out, used = [], set()
    for i, (y, a, b) in enumerate(lines):
        if i in used:
            continue
        chain = [i]
        for j in range(i + 1, len(lines)):
            if j not in used and abs(lines[j][1] - a) < 8 and abs(lines[j][2] - b) < 8 and lines[chain[-1]][0] - lines[j][0] > 4:
                chain.append(j)
        if len(chain) < 2:
            continue
        run = [chain[0]]
        for j in chain[1:] + [None]:
            good = False
            if j is not None:
                y1, y0 = lines[run[-1]][0], lines[j][0]
                inside = [[s for s in rows[k] if s.x0 > a - 3 * s.size and s.x1 < b + 3 * s.size] for k in range(bisect.bisect_left(ys, -y1), bisect.bisect_right(ys, -y0))]
                inside = [r for r in inside if r]
                many = sum(1 for r in inside if len(r) >= 2)
                good = bool(inside) and (many >= (0.45 if len(run) < 3 else 0.25) * len(inside) or len(inside) == 1 and len(run) > 1)
            if good:
                run.append(j)
                continue
            if len(run) >= 2:
                out.append((lines[run[0]][0], lines[run[-1]][0], a, b))
                used.update(run)
            run = [j]
    return out


def _grow(units, k, used):
    """From one row with several texts down as long as the same places stay free."""
    row = units[k]
    size = row[0].size
    take, last = [k], row
    left, right = row[0].x0, row[-1].x1
    free = [(a.x1, b.x0) for a, b in zip(row, row[1:])]
    alone = 0
    for j in range(k + 1, len(units)):
        r = units[j]
        if j in used:
            continue
        d = last[0].y - r[0].y
        if d < 0.42 * size or r[-1].x1 < left - 2 * size or r[0].x0 > right + 2 * size:
            continue
        if d > (3.4 if len(r) >= 2 else 1.7) * max(size, r[0].size) or max(r[0].size, size) > 1.35 * min(r[0].size, size):
            break
        now = _keep(free, r, size)
        if len(r) >= 2:
            if not now:
                break
            free = now
            left, right = min(left, r[0].x0), max(right, r[-1].x1)
            alone = 0
        else:
            alone += 1              # one text alone: a cell that goes on, a heading between rows, or the end of the table
            if len(now) < len(free) and r[0].x1 - r[0].x0 > 0.6 * (right - left) or alone > 12:
                break
        take.append(j)
        last = r
    while take and len(units[take[-1]]) < 2 and not _belongs(units, take):
        take.pop()
    # lines of a cell that begins above the first full row
    return take


def _belongs(units, take):
    """Is the last row (one text) the next line of a cell above it?"""
    s = units[take[-1]][0]
    for j in reversed(take[:-1]):
        up = units[j]
        if up[0].y - s.y > 14 * s.size:
            break
        for i, u in enumerate(up):
            if abs(s.x0 - u.x0) < 0.6 * s.size and len(up) >= 2:
                return i > 0 or u.text[-1:] in '-,' or s.text[:1].islower()
        if len(up) >= 2:
            return False
    return False


def _keep(free, row, size):
    """What stays free of the gaps when a row comes in."""
    out = []
    for a, b in free:
        pieces = [(a, b)]
        for s in row:
            nxt = []
            for x, y in pieces:
                if s.x1 <= x or s.x0 >= y:
                    nxt.append((x, y))
                else:
                    if s.x0 - x > 0.4 * size:
                        nxt.append((x, s.x0))
                    if y - s.x1 > 0.4 * size:
                        nxt.append((s.x1, y))
            pieces = nxt
        if pieces:
            out.append(max(pieces, key=lambda p: p[1] - p[0]))
    return out


# ---- the order of reading ----------------------------------------------------------------------------------------------------
def ordered(blocks):
    """What stands above comes first; of two blocks side by side the left one, unless something wide stands between them."""
    n = len(blocks)
    blocks = sorted(blocks, key=lambda b: (-b.top, b.x0))
    first = [[] for _ in range(n)]          # who must come before whom
    for i in range(n):
        a = blocks[i]
        for j in range(n):
            if i == j:
                continue
            b = blocks[j]
            over = min(a.x1, b.x1) - max(a.x0, b.x0)
            if over > 0.08 * min(a.x1 - a.x0, b.x1 - b.x0) and over > 1:
                if (a.top + a.low) > (b.top + b.low):
                    first[j].append(i)
            elif a.x1 <= b.x0 + 0.1 * (b.x1 - b.x0) + 1 and a.x0 < b.x0:
                hi, lo = (a.low, b.top) if a.low >= b.top else (b.low, a.top) if b.low >= a.top else (0, 0)
                if hi > lo and any(c is not a and c is not b and c.top <= hi + 1 and c.low >= lo - 1 and c.x0 < a.x1 and c.x1 > b.x0 for c in blocks):
                    continue
                first[j].append(i)
    out, state = [], [0] * n

    def visit(i):
        stack = [(i, iter(first[i]))]
        state[i] = 1
        while stack:
            k, it = stack[-1]
            for j in it:
                if not state[j]:
                    state[j] = 1
                    stack.append((j, iter(first[j])))
                    break
            else:
                stack.pop()
                out.append(blocks[k])
    for i in range(n):
        if not state[i]:
            visit(i)
    return out


# ---- the whole page -----------------------------------------------------------------------------------------------------------
def _marks(segs):
    """Bullets and numbers of a list stand a little apart: they belong to the text on their right."""
    segs = sorted(segs, key=lambda s: s.x0)
    lone = [s for s in segs if len(s.text) <= 7 and _MARK.match(s.text)]
    gone = set()
    for m in lone:
        best = None
        for s in segs:
            if s is m or id(s) in gone or s.x0 < m.x1 - 1:
                continue
            gap = s.x0 - m.x1
            if gap > 4.5 * max(s.size, m.size):
                break
            if abs(s.y - m.y) < 0.35 * max(s.size, m.size) and (best is None or s.x0 < best.x0):
                best = s
        if best is not None and (_BULLET.match(m.text) or len(best.text) > 12 or best.x0 - m.x1 < 1.6 * m.size):
            text = m.text + ' ' + best.text
            size, y, bold = best.size, best.y, best.bold
            best.bits = m.bits + best.bits
            best.x0, best.n, best.mark = m.x0, min(best.n, m.n), True
            best.text, best.size, best.y, best.bold = text, size, y, bold
            gone.add(id(m))
    return [s for s in segs if id(s) not in gone]


def read(page):
    """The blocks of a page in their order."""
    count = {}
    for b in page.bits:
        count[b.turn] = count.get(b.turn, 0) + len(b.text)
    if not count:
        return []
    most = max(count, key=lambda t: (count[t], t == 0))
    out = []
    for turn in sorted(count, key=lambda t: (t != 0, -count[t])):
        bits = _single([b for b in page.bits if b.turn == turn])
        _even(bits)
        if turn == most or count[turn] >= max(150, 0.2 * count[most]):
            out += _lay(page, bits, turn)
        else:                       # stamps, names of authors along the edge, water marks
            side = [Block(c, 'side') for c in chains(segments(bits))]
            out += sorted(side, key=lambda b: (-b.top, b.x0))
    return out


def _lay(page, bits, turn):
    """Tables, columns and paragraphs of the text of one direction."""
    segs = _heal(_gutters(segments(bits)))
    width, height, rules, boxes = page.width, page.height, page.rules, page.boxes
    if turn:
        rules, boxes = [_spin(r, turn) for r in rules], [_spin(r, turn) for r in boxes]
    blocks = []
    level = _merge([((r[1] + r[3]) / 2, r[0], r[2]) for r in rules if r[2] - r[0] > r[3] - r[1]], 3)
    for grid in sorted(grids(rules, boxes, width, height), key=lambda g: -(g[3][2] - g[3][0]) * (g[3][3] - g[3][1])):
        got = _ruled(grid, segs, level)
        if got:
            inside = {id(s) for s in got[0]}
            segs = [s for s in segs if id(s) not in inside]
            blocks.append(Block(got[0], 'table', got[1]))
    prose = [Block(c) for c in chains(segs) if _prose(c) and _alone(c, segs)]
    taken = {id(s) for b in prose for s in b.segs}
    for part, table in loose_tables([s for s in segs if id(s) not in taken], prose, level, segs):
        blocks.append(Block(part, 'table', table))
    inside = {id(s) for b in blocks for s in b.segs}
    blocks += [Block(c) for c in chains(_marks([s for s in segs if id(s) not in inside]))]
    return ordered(blocks)


def _spin(r, turn):
    """A line or box, seen in the direction of turned text."""
    x0, y0, x1, y1 = r
    if turn == 90:
        return y0, -x1, y1, -x0
    if turn == -90:
        return -y1, x0, -y0, x1
    if abs(turn) == 180:
        return -x1, -y1, -x0, -y0
    return r


# ---- as text ------------------------------------------------------------------------------------------------------------------
def table_text(table):
    """A table as rows of "| a | b |"."""
    out = []
    for i, row in enumerate(table):
        out.append('| ' + ' | '.join(c[0].replace('|', '¦').replace('\n', ' ').strip() for c in row) + ' |')
        if i == 0:
            out.append('|' + ' --- |' * len(row))
    return '\n'.join(out)


def markdown(blocks):
    out = []
    for b in blocks:
        if b.kind == 'table':
            out.append(table_text(b.data))
        else:
            out.append(_paragraph([s.text for s in b.segs]))
    return '\n\n'.join(t for t in out if t)
