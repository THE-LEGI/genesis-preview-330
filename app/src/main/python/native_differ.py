"""Update 78: what is different in two documents, for example in an old and a new contract.

Code alone compares, word for word: her model has no part in it, so nothing is made up and nothing is left out. Sentences, points of lists, lines and rows of tables
that are equal hold the two texts together, the ones that stand only once first. What lies between them is paired by the words it has in common ("different"),
and what has no partner stands only in one of the two. Page breaks, spaces, kinds of dashes and quotation marks do not count.
"""
import bisect
import collections
import difflib
import re

import native_layout as layout

ROWS, LONG = 200, 700            # so many differences are shown, and so many letters of one
_ONE = str.maketrans({'„': '"', '“': '"', '”': '"', '»': '"', '«': '"', '’': "'", '‘': "'", '‚': "'", '´': "'", '`': "'", '–': '-', '—': '-', '‑': '-', '‐': '-', '−': '-', '\u00ad': None, '…': '...', '·': '•', '▪': '•', '■': '•', '●': '•'})
_WORD = re.compile(r'\d+(?:[.,:/]\d+)*|[^\W\d_]+(?:[-‑][^\W\d_]+)*|\S')
_LIGHT = frozenset('''der die das den dem des ein eine einen einem einer eines und oder in im an am auf zu zum zur mit von vom für bei bis aus nach als ist sind wird werden es er sie wir ihr ihre ihrer ihren ihrem
the a an and or in on at of to for with from by as is are be it this that you your we our'''.split())
_NUMBER = re.compile(r'\W*(?:Seite|Page|S\.|p\.)?\W*\d*(?:\W*(?:von|of|/)\W*\d+)?\W*')
_COUNTED = re.compile(r'(?i)(?:§\s*\d+[a-z]?|(?:kapitel|chapter|teil|part|abschnitt|section|artikel|article|art\.|anhang|appendix|anlage)\s+[\dIVXA-Z]+\b|\d{1,2}(?:\.\d{1,2})*)\.?:?\s+(?=\S)')      # "§ 5 ", "2.1 "


def _bare(text):
    """What a text says, without capital letters, spaces and signs. The signs of a number count: 1,50 € is not 150 €, and 5 % is not 5 €."""
    out = ''
    for m in _WORD.finditer(text):
        w = m[0]
        if w[0].isdigit():
            out += '|' + ('-' if re.search(r'(?:^|[\s(])-$', text[max(0, m.start() - 2):m.start()]) else '') + w + '|'
        elif w[0].isalpha():
            out += w.replace('-', '')
        elif w in '€$£%°§':
            out += '|' + w
    return out.casefold()


class Unit:
    """Something that is compared as a whole. group: the paragraph, list or table it belongs to."""
    __slots__ = 'text', 'key', 'bare', 'page', 'part', 'group', 'kind', 'count', 'name', 'words', 'weight'

    def __init__(self, text, page, part, group, kind):
        self.text, self.page, self.part, self.group, self.kind = text, page, part, group, kind
        self.count = _COUNTED.match(text)[0].strip() if kind == 'h' and _COUNTED.match(text) else ''      # after a new paragraph 5 the old one is 6: that alone is no difference
        plain = text[len(self.count):].translate(_ONE)
        self.key = re.sub(r'\s+', '', plain)
        self.bare = _bare(plain) or self.key
        self.words = collections.Counter(w.casefold() for w in _WORD.findall(text.translate(_ONE)) if w[0].isalnum() or w in '€$£%')
        self.weight = sum(_heavy(w) * n for w, n in self.words.items())
        name = re.match(r'(.+?) · ' if kind == 'r' else r'\W*([^:.!?]{2,40}): ', text)
        self.name = name[1].casefold() if name else ''   # what it is about: the first cell of a row, "Barbecues: …"


def _heavy(word):
    return 0.3 if word in _LIGHT else 0.6 if word[0].isdigit() else 1


def _units(pages):
    """A document as a row of units, and the units at the edges of its pages. A paragraph that goes on on the next page is one, so another page break is no difference. A generator: gives how far it is, 0 to 1."""
    out, edges, seen, group, top, open_ = [], [], set(), 0, None, None           # open_: [the text of a paragraph, [(where a page begins in it, page, part)], kind, group]

    def shut():
        nonlocal open_
        if open_:
            text, starts, kind, of = open_
            for a, b in layout.sentences(text) or [(0, len(text))]:
                if text[a:b].strip():
                    _, page, part = starts[bisect.bisect_right([s[0] for s in starts], a) - 1]
                    out.append(Unit(' '.join(text[a:b].split()), page, part, of, kind))
        open_ = None
    for n, page in enumerate(pages):
        yield n / len(pages)
        for k, part in enumerate(page):
            kind = part['k']
            if kind == 'e':
                for line in re.split(r'\n|\s{2,}', part['t']):      # what stands left and right at the edge of a page are two things
                    key = re.sub(r'\d+', '#', line).casefold()
                    if line.strip() and key not in seen and not _NUMBER.fullmatch(line):
                        seen.add(key)
                        edges.append(Unit(' '.join(line.split()), n, k, -1, 'e'))
                continue
            if kind == 'p' and part.get('c') and open_:
                more = part['t'].replace('\n', ' ')
                open_[0] = layout.join(open_[0], more)
                open_[1].append((len(open_[0]) - len(more), n, k))
                continue
            shut()
            group += 1
            if kind == 't':
                rows = part['r']
                again, top = top is not None and part.get('c') and rows[0] == top, rows[0]
                for row in rows[1:] if again else rows:      # the names of the columns stand again on the next page
                    cells = [' '.join((c[0] if isinstance(c, list) else c).split()) for c in row]
                    cells = [c for i, c in enumerate(cells) if c and not (isinstance(row[i], list) and i and c == cells[i - 1])]
                    if cells:
                        out.append(Unit(' · '.join(cells), n, k, group, 'r'))
            elif kind == 'l':
                out += [Unit(' '.join(line.split()), n, k, group, 'l') for line in part['t'].split('\n') if line.strip()]
            elif kind == 'h':
                out.append(Unit(' '.join(part['t'].split()), n, k, group, 'h'))
            else:
                open_ = [part['t'].replace('\n', ' '), [(0, n, k)], kind, group]
    shut()
    return out, edges


def match(a, b):
    """The pairs (i, j) of equal keys in the same order in both: first what stands only once, then what lies between."""
    out, work = [], [(0, len(a), 0, len(b))]
    while work:
        i0, i1, j0, j1 = work.pop()
        while i0 < i1 and j0 < j1 and a[i0] == b[j0]:
            out.append((i0, j0))
            i0, j0 = i0 + 1, j0 + 1
        while i0 < i1 and j0 < j1 and a[i1 - 1] == b[j1 - 1]:
            i1, j1 = i1 - 1, j1 - 1
            out.append((i1, j1))
        if i0 == i1 or j0 == j1:
            continue
        there, here = {}, {}
        for j in range(j0, j1):
            there.setdefault(b[j], []).append(j)
        for i in range(i0, i1):
            here.setdefault(a[i], []).append(i)
        pairs = sorted((at[0], there[key][0]) for key, at in here.items() if len(at) == 1 and len(there.get(key, ())) == 1)
        if not pairs:                                    # nothing stands only once: the first goes with the first, the second with the second
            pairs = sorted((i, j) for key, at in here.items() for i, j in zip(at, there.get(key, ())))
        if not pairs:
            continue
        for i, j in [*_rising(pairs), (i1, j1)]:
            work.append((i0, i, j0, j))
            if i < i1:
                out.append((i, j))
            i0, j0 = i + 1, j + 1
    return sorted(out)


def _rising(pairs):
    """The longest row of pairs whose second number rises as well."""
    ends, best, before = [], [], [None] * len(pairs)
    for n, (_, j) in enumerate(pairs):
        k = bisect.bisect_left(ends, j)
        ends[k:k + 1], best[k:k + 1] = [j], [n]
        before[n] = best[k - 1] if k else None
    out, n = [], best[-1] if best else None
    while n is not None:
        out.append(pairs[n])
        n = before[n]
    return out[::-1]


def alike(x, y):
    """How much two units have in common, 0 to 1. A row of a table is only compared with a row, and what both are about counts."""
    if (x.kind == 'r') != (y.kind == 'r') or (x.kind == 'h') != (y.kind == 'h'):
        return 0.0
    same = sum(_heavy(w) * min(n, y.words[w]) for w, n in x.words.items() if w in y.words)
    much = 2 * same / (x.weight + y.weight) if x.weight + y.weight else 0.0
    return max(much, 0.6) if x.name and x.name == y.name else much


def pair(a, b, least=0.5):
    """What belongs together of two stretches without anything equal: [(i, j)] in the same order in both, as much in common as possible."""
    if not a or not b or len(a) * len(b) > 250000:
        return []
    where = {}
    for j, y in enumerate(b):
        for w in y.words:
            if _heavy(w) >= 0.6:
                where.setdefault(w, []).append(j)
    best = [[0.0] * (len(b) + 1)]                        # best[i][j]: of the first i and the first j
    took = {}
    for i, x in enumerate(a):
        near = {j for w in x.words if _heavy(w) >= 0.6 for j in where.get(w, ())}
        up, row = best[-1], [0.0]
        for j in range(len(b)):
            top = max(up[j + 1], row[j])
            if j in near:
                much = alike(x, b[j])
                if much >= least and up[j] + much > top:
                    top = up[j] + much
                    took[i, j] = True
            row.append(top)
        best.append(row)
    out, i, j = [], len(a), len(b)
    while i and j:
        if best[i][j] == best[i - 1][j]:
            i -= 1
        elif best[i][j] == best[i][j - 1]:
            j -= 1
        else:
            i, j = i - 1, j - 1
            out.append((i, j))
    return out[::-1]


def recut(a, b):
    """The numbers of units that say the same in both and are only cut differently: an address as three lines or as one paragraph. (set for a, set for b)"""
    flat = [[(w, n) for n, u in enumerate(some) for w in re.split(r'[|\s]+', _spread(u)) if w] for some in (a, b)]
    if not a or not b or max(map(len, flat)) > 3000:
        return set(), set()
    own = list(range(len(a) + len(b)))                   # which units belong together: b counts on behind a

    def root(n):
        while own[n] != n:
            n = own[n]
        return n
    left = collections.Counter([n for _, n in flat[0]] + [len(a) + n for _, n in flat[1]])
    for i, j, size in difflib.SequenceMatcher(None, [w for w, _ in flat[0]], [w for w, _ in flat[1]], autojunk=False).get_matching_blocks():
        for k in range(size):
            x, y = flat[0][i + k][1], len(a) + flat[1][j + k][1]
            left[x], left[y] = left[x] - 1, left[y] - 1
            own[root(x)] = root(y)
    rest = {root(n) for n, much in left.items() if much}
    same = {n for n in left if root(n) not in rest}
    return {n for n in same if n < len(a)}, {n - len(a) for n in same if n >= len(a)}


def _spread(unit):
    """The words of a unit one by one, with the numbers and signs as they are."""
    return ' '.join(_bare(w) for w in unit.text.translate(_ONE).split())


def words(old, new):
    """Which words differ: ([[from, to] in the old text], [[from, to] in the new one])."""
    x, y = list(_WORD.finditer(old)), list(_WORD.finditer(new))
    out = [], []
    for what, a0, a1, b0, b1 in difflib.SequenceMatcher(None, [m[0].translate(_ONE) for m in x], [m[0].translate(_ONE) for m in y], autojunk=False).get_opcodes():
        if what != 'equal':
            for spans, found, i, j in ((out[0], x, a0, a1), (out[1], y, b0, b1)):
                if i < j:
                    if spans and not re.search(r'\w', (old if spans is out[0] else new)[spans[-1][1]:found[i].start()]):
                        spans[-1][1] = found[j - 1].end()      # only a blank or a sign stands between two differences: one
                    else:
                        spans.append([found[i].start(), found[j - 1].end()])
    return out


def _around(text, spans):
    """A long text is shown only around what differs in it: (the text, its spans)."""
    if not spans or len(text) <= LONG // 3:
        return text, spans
    a, b = max(0, spans[0][0] - 100), min(len(text), spans[-1][1] + 100)
    a = 0 if a < 30 else text.find(' ', a) + 1 if 0 <= text.find(' ', a) < spans[0][0] else a
    b = len(text) if len(text) - b < 30 else text.rfind(' ', spans[-1][1], b) if text.rfind(' ', spans[-1][1], b) > 0 else b
    b = min(b, a + LONG)
    front = '… ' if a else ''
    return front + text[a:b] + (' …' if b < len(text) else ''), [[x - a + len(front), min(y, b) - a + len(front)] for x, y in spans if x < b]


def _joined(group):
    """Units beside each other as one text: sentences of a paragraph go on, everything else begins a new line."""
    out = group[0].text
    for before, now in zip(group, group[1:]):
        out += (' ' if now.group == before.group and now.kind in 'pi' else '\n') + now.text
    return out if len(out) <= LONG else out[:LONG - 1].rstrip() + '…'


def compare(first, second):
    """The differences of two documents, all at once."""
    work = steps(first, second)
    while True:
        try:
            next(work)
        except StopIteration as end:
            return end.value


def _part(work, start, size):
    """A part of the work: passes on how far the whole is."""
    while True:
        try:
            yield start + size * next(work)
        except StopIteration as end:
            return end.value


def steps(first, second):
    """The differences of two documents (their pages) in order: [{'kind': 'other', 'here', 'there', …}] and how much of them is equal. A generator, because long documents take a while: gives how far it is, 0 to 1."""
    a, low = yield from _part(_units(first), 0, 0.4)
    b, under = yield from _part(_units(second), 0.4, 0.4)
    same = match([u.key for u in a], [u.key for u in b])
    rows, small, recuts, i0, j0, gone, new = [], 0, 0, 0, 0, [], []      # new: (where it would stand in the first document, unit)
    place, order = {id(u): n for n, u in enumerate(a)}, {id(u): n for n, u in enumerate(b)}
    counted = sum(1 for i, j in same if a[i].count != b[j].count)
    for i, j in [*same, (len(a), len(b))]:
        if i == i0 and j == j0:                          # nothing lies between two equal ones
            i0, j0 = i + 1, j + 1
            continue
        yield 0.8 + 0.2 * i / (len(a) + 1)
        x, y = a[i0:i], b[j0:j]
        cut = recut(x, y)
        x, y = [u for n, u in enumerate(x) if n not in cut[0]], [u for n, u in enumerate(y) if n not in cut[1]]
        recuts += len(cut[0]) + len(cut[1])
        fits, s, t = pair(x, y), 0, 0
        for p, q in [*fits, (len(x), len(y))]:
            gone += x[s:p]
            new += [(place.get(id(x[p]) if p < len(x) else None, i) - 0.5, u) for u in y[t:q]]
            if p < len(x):
                if x[p].bare == y[q].bare:               # only capital letters or signs differ
                    small += 1
                else:
                    rows.append((x[p], y[q]))
            s, t = p + 1, q + 1
        i0, j0 = i + 1, j + 1
    there, away = {}, set()                              # what stands in the other one as well, at another place, has only moved
    for n, (_, u) in enumerate(new):
        there.setdefault(u.key, []).append(n)
    for n, u in enumerate(gone):
        if there.get(u.key) and len(u.bare) > 12:
            away |= {('gone', n), ('new', there[u.key].pop(0))}
    moved = len(away) // 2
    gone, new = [g for n, g in enumerate(gone) if ('gone', n) not in away], [g for n, g in enumerate(new) if ('new', n) not in away]
    edge = ['\n'.join(u.bare for u in some) for some in (low, under)]      # at the edge of the page in one of them, in the middle of it in the other
    gone, new = [(place[id(u)], u) for u in gone if u.bare not in edge[1]], [g for g in new if g[1].bare not in edge[0]]
    low, under = [u for u in low if u.bare not in {v.bare for v in b}], [u for u in under if u.bare not in {v.bare for v in a}]
    out = [(place[id(x)], 0, {'kind': 'other', 'here': x, 'there': y}) for x, y in rows]
    for kind, some, of in (('here', gone, place), ('there', new, order)):
        now = []
        for at, u in some:
            if now and of[id(now[-1][1])] + 1 == of[id(u)] and (kind == 'here' or now[-1][0] == at) and sum(len(v.text) for _, v in now) + len(u.text) < LONG and (u.kind != 'h' or now[-1][1].kind == 'h'):
                now.append((at, u))
            else:
                now = [(at, u)]
                out.append((at, 1, {'kind': kind, kind: now}))
    out.sort(key=lambda r: r[:2])
    share = (2 * (len(same) + small + moved + 0.7 * len(rows)) + recuts) / max(1, len(a) + len(b))
    for x, y in _edges(low, under):
        out.append((-1, 0, {'kind': 'other' if x and y else 'here' if x else 'there', **({'here': x if y else [(0, x)]} if x else {}), **({'there': y if x else [(0, y)]} if y else {})}))
    return [r for _, _, r in out], {'same': len(same), 'small': small, 'moved': moved, 'counted': counted, 'share': share, 'units': (len(a), len(b))}


def _edges(low, under):
    """What stands at the edges of the pages: names, addresses, accounts. Its order does not count."""
    known = {u.bare for u in under}, {u.bare for u in low}
    x, y = [u for u in low if u.bare not in known[0]], [u for u in under if u.bare not in known[1]]
    out = []
    for u in x:
        best = max(y, key=lambda v: alike(u, v), default=None)
        if best is not None and alike(u, best) >= 0.5:
            y.remove(best)
            out.append((u, best))
        else:
            out.append((u, None))
    return out + [(None, v) for v in y]


def shown(rows, here, there):
    """The differences as the app shows them. here, there: page -> how it is called."""
    out = []
    for r in rows[:ROWS]:
        row = {'kind': r['kind'], 'number': False}
        for side, mark in (('here', here), ('there', there)):
            if side in r:
                some = [u for _, u in r[side]] if isinstance(r[side], list) else [r[side]]
                row[side] = {'text': _joined(some), 'page': some[0].page, 'part': some[0].part, 'mark': mark(some[0].page)}
        if r['kind'] == 'other':
            x, y = r['here'].text, r['there'].text
            old, new = words(x, y)
            row['number'] = any(re.search(r'\d', text[a:b]) for text, spans in ((x, old), (y, new)) for a, b in spans)
            for side, text, spans in (('here', x, old), ('there', y, new)):
                row[side]['text'], row[side]['differs'] = _around(text, spans) if spans else (_joined([r[side]]), [])
        else:
            row['number'] = any(re.search(r'\d', u.text[len(u.count):]) for _, u in r[r['kind']])
        out.append(row)
    return out
