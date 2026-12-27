"""Update 78: what her eyes wrote down of a page becomes the parts of a page, like those of a PDF (native_layout.py).

A reading model keeps the lines of the paper; another one writes Markdown, HTML tables or a few formulas, sometimes all of it on one page. Its words stay as they
are. Only what holds them together is worked out here: which lines are one paragraph, which rows are a table, what is a heading. All of it is plain rules.
"""
import html
import html.parser
import re

import native_layout as layout
import native_office as office

CUT = '\f'                                               # between the pieces a page was read in (PaperPicture.Words)
_ITEM = re.compile(r'([-*•–·▪◦‣]|\(?\d{1,3}[.)]|\(?[a-z]\))\s+(\S.*)$')
_MONTHS = re.compile(r'(?i)(?:jan|feb|mär|mar|apr|mai|may|jun|jul|aug|sep|okt|oct|nov|dez|dec)')
_ENDS = re.compile(r'[.!?:;][)“”"\']*$')
_FOOT = re.compile(r'(?i)(?:(?:seite|page|blatt)\s+\d{1,4}(?:\s*(?:von|of|/)\s*\d{1,4})?|[-–—]\s?\d{1,4}\s?[-–—]|\d{1,4}\s*/\s*\d{1,4})$')
# A number at the end of a row, with what belongs to it: "1.234,50 €", "– 200,00 €", "$ 12.40", "2.410 kWh", "19 %"
_MONEY = r'(?:€|EUR|\$|USD|£|GBP|CHF)'
_NUMBER = r'(?:%s\s?)?[-–−+]?\s?(?:%s\s?)?\d{1,3}(?:(?:[.,\u202f\u00a0\']\d{3})+|\d*)(?:[.,]\d{1,4})?-?(?:\s?(?:%s|%%|kWh|MWh|m³|m²|m2|m3|km|kg|mg|ml|cm|mm|Std\.?|St\.?|Stk\.?|Stück|pcs|[lghm])(?:/\w+)?)?' % (_MONEY, _MONEY, _MONEY)
_CELLS = re.compile(r'(?:(?<=\s)|^)(?:%s)(?=\s|$)' % _NUMBER)
_TINY = {**dict(zip('0123456789+-=()n', '⁰¹²³⁴⁵⁶⁷⁸⁹⁺⁻⁼⁽⁾ⁿ')), 'i': 'ⁱ'}
_LOW = dict(zip('0123456789+-=()', '₀₁₂₃₄₅₆₇₈₉₊₋₌₍₎'))
_SIGNS = {'times': '×', 'cdot': '·', 'div': '÷', 'pm': '±', 'leq': '≤', 'le': '≤', 'geq': '≥', 'ge': '≥', 'neq': '≠', 'approx': '≈', 'sim': '~', 'to': '→', 'rightarrow': '→', 'leftarrow': '←', 'Rightarrow': '⇒',
          'circ': '°', 'degree': '°', 'infty': '∞', 'mu': 'µ', 'alpha': 'α', 'beta': 'β', 'gamma': 'γ', 'delta': 'δ', 'Delta': 'Δ', 'lambda': 'λ', 'pi': 'π', 'sigma': 'σ', 'Omega': 'Ω', 'omega': 'ω', 'sum': 'Σ',
          'checkmark': '✓', 'square': '☐', 'Box': '☐', 'boxtimes': '☒', 'bullet': '•', 'ldots': '…', 'dots': '…', 'quad': ' ', 'qquad': ' ', ',': ' ', ';': ' ', ':': ' ', '!': '', ' ': ' ', 'S': '§', 'euro': '€', 'pounds': '£'}


def _tex(t):
    """The few formulas a reading model writes into a letter, "\\( m^{2} \\)", as plain signs."""
    if '\\' not in t and '^' not in t and '$' not in t and '_{' not in t:
        return t
    t = re.sub(r'\\[()\[\]]', '', t)
    t = re.sub(r'\$\$?([^$\n]*[\\^_{][^$\n]*)\$\$?', r'\1', t)              # "$5 and $6" is money, no formula
    t = re.sub(r'\\(?:text|mathrm|mathbf|textbf|mathit|textit|operatorname|underline|mathsf)\s*\{([^{}]*)\}', r'\1', t)
    t = re.sub(r'\\d?frac\s*\{([^{}]*)\}\s*\{([^{}]*)\}', r'\1/\2', t)
    t = re.sub(r'\s?\^\s?(?:\{\s*\\circ\s*\}|\\circ)', '°', t)
    t = re.sub(r'\s?\^\s?(?:\{([^{}]{1,12})\}|(\w))', lambda m: ''.join(_TINY.get(c, c) for c in (m[1] or m[2]).replace(' ', '')), t)
    t = re.sub(r'\s?_\s?\{([^{}]{1,12})\}', lambda m: ''.join(_LOW.get(c, c) for c in m[1].replace(' ', '')), t)
    t = re.sub(r'\\([A-Za-z]+|[,;:! ])', lambda m: _SIGNS.get(m[1], m[0]), t)
    t = re.sub(r'(?<=[₀₁₂₃₄₅₆₇₈₉]) (?=[A-Z][a-z]?(?:[^A-Za-z]|$))', '', t)      # "H ₂ O"
    t = re.sub(r' {2,}', ' ', re.sub(r'\\([%&#_${}])', r'\1', t))
    t = re.sub(r'(?<=\d) ?° ?(?=[CF]\b)', ' °', t)                          # "25 ° C ."
    return re.sub(r'(?<=[\w°%)]) (?=[.,;:!?](?:\s|$))', '', t)


class _Rows(html.parser.HTMLParser):
    """The cells of an HTML table; one that is not closed ends with the page."""

    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.rows, self.cell, self.wide, self.hang = [], None, 1, {}

    def handle_starttag(self, tag, attrs):
        if tag == 'tr':
            self._end()
            self.rows.append([])
            self._hanging()
        elif tag in ('td', 'th'):
            self._end()
            if not self.rows:
                self.rows.append([])
            a = dict(attrs)
            size = lambda k: min(40, int(a[k])) if (a.get(k) or '').isdigit() else 1
            self.cell, self.wide, self.deep = '', max(1, size('colspan')), max(1, size('rowspan'))
        elif tag == 'br' and self.cell is not None:
            self.cell += ' '

    def handle_endtag(self, tag):
        if tag in ('td', 'th', 'tr', 'table'):
            self._end()

    def handle_data(self, data):
        if self.cell is not None:
            self.cell += data

    def _end(self):
        if self.cell is None:
            return
        row, t = self.rows[-1], ' '.join(self.cell.split())
        for k in range(self.wide):
            if self.deep > 1:
                self.hang[len(row)] = [self.deep - 1, t]
            row.append(t if k == 0 else [t])               # the words of a merged cell stand once, its neighbours only point to them
            self._hanging()
        self.cell = None

    def _hanging(self):
        """Cells that reach down from the row above."""
        row = self.rows[-1]
        while self.hang.get(len(row), [0])[0] > 0:
            h = self.hang[len(row)]
            h[0] -= 1
            row.append([h[1]])


def _table(text):
    p = _Rows()
    p.feed(text)
    p.close()
    p._end()
    return office._even([[c if isinstance(c, list) else _tex(c) for c in r] for r in p.rows])


def parts(text):
    """The parts of a page from what her eyes wrote down of it."""
    text = text.replace('\r\n', '\n').replace('\r', '\n').replace('\x00', '')
    text = re.sub(r'(?m)^[ \t]*```\w*[ \t]*$\n?', '', text)
    out = []
    for piece in re.split(r'(?is)(<table\b.*?(?:</table\s*>|\Z))', text):
        if re.match(r'(?i)<table\b', piece):
            rows = _table(piece)
            if rows:
                out.append({'k': 't', 'r': rows})
        elif piece.strip():
            out += _words(piece)
    for i in (0, len(out) - 1):                              # the number of the page is no part of what it says
        if len(out) > 1 and out[i]['k'] in ('p', 'h', 'l') and _FOOT.match(out[i]['t']):
            out[i] = {'k': 'e', 'w': 'top' if i == 0 else 'low', 't': out[i]['t'], 'q': 9}
    return out


def _words(text):
    text = html.unescape(re.sub(r'(?i)<br\s*/?>', '\n', text)) if '<' in text or '&' in text else text
    text = re.sub(r'(?i)</?(?:p|div|b|i|u|strong|em|sup|sub|span|center|h[1-6]|img|figure|figcaption)\b[^>]{0,200}>', '', text)
    text = '\n'.join(_tex(x).rstrip(' ') for x in text.expandtabs(4).split('\n'))
    if re.search(r'(?m)^(?:#{1,6}\s+\S|\s*\|.*\|$)', text):
        return office.text_parts(text.replace(CUT, '\n\n'), True)
    return _lines([[_plain(x) for x in piece.split('\n')] for piece in text.split(CUT)])


def _plain(line):
    return re.sub(r'(?<![*_])(\*\*|__)([^\s*_](?:.*?[^\s*_])?)\1(?![*_])', r'\2', line).strip()      # "_____" is a line to write on


# ---- a page that comes line by line, as it stands on the paper ----------------------------------------------------------------------------------------


def _lines(pieces):
    """pieces: the lines of every piece the page was cut into. Only between two pieces a paragraph may be cut."""
    long = sorted(len(x) for lines in pieces for x in lines if len(x) >= 45)
    wide = long[len(long) // 2] if long else 0               # so many letters stand in a full line; now and then she puts two lines together
    out = []
    for lines in pieces:
        got = []
        for block in _grids(lines):
            got += [block] if isinstance(block, dict) else _block(block, wide)
        if out and got and out[-1]['k'] in 'pi' and got[0]['k'] == 'p' and got[0]['t'][:1].islower() and not _ENDS.search(out[-1]['t']) and len(out[-1]['t']) >= 0.5 * wide:
            out[-1]['t'] = layout.join(out[-1]['t'], got.pop(0)['t'])
        out += got
    return _heads(out)


def _full(a, b, wide):
    """Does line b go on with what stands in line a? A line that has no room for the next word is full."""
    first, room = b.split(' ', 1)[0], wide - len(a) - 1
    if len(a) < 0.5 * wide or wide < 45 or _cells(a) and _cells(b):
        return False
    if re.search(r'[^\W\d_]-$', a) or b[:1].islower() or a[-1] in ',(–':
        return True
    if _ENDS.search(a):
        return len(first) > room + 0.03 * wide
    return len(first) > room - 0.12 * wide


def _block(lines, wide):
    """The lines between two empty ones: paragraphs, points of a list, and short lines that stay lines (an address)."""
    out, short = [], []

    def close():
        if short:
            out.append({'k': 'l', 't': '\n'.join(short)} if len(short) > 1 else {'k': 'p', 't': short[0]})
            short.clear()
    last = ''
    for x in lines:
        m = _ITEM.match(x)
        if m and m[1][-1] == '.' and _MONTHS.match(m[2]):    # "7. Dezember" at the start of a line is a day
            m = None
        if last and _full(last, x, wide) and not (m and _ENDS.search(last)):
            if short:                                        # the line before was no short line after all
                t = short.pop()
                close()
                out.append({'k': 'p', 't': t})
            out[-1]['t'] = layout.join(out[-1]['t'], x)
        elif m:
            close()
            out.append({'k': 'i', 'm': '•' if m[1] in '-*•–·▪◦‣' else m[1], 'd': 0, 't': m[2].strip()})
        elif len(x) >= 0.75 * wide > 0:
            close()
            out.append({'k': 'p', 't': x})
        else:
            short.append(x)
        last = x
    close()
    return out


# ---- a table without lines around it ------------------------------------------------------------------------------------------------------------------
_COLUMN = re.compile(r'(?i)(?:(?:einzel|gesamt|stück|netto|brutto|end|jahres|monats|rest|teil)?(?:betrag|beträge|preis|summe|kosten|wert|anteil|menge)|gesamt|anzahl|stück|euro|eur|€|mwst\.?|ust\.?|steuer|einheit|verbrauch|saldo|soll|haben|'
                     r'amount|total|price|cost|costs|qty\.?|quantity|unit|units|value|share|rate|vat|tax|sum|balance|debit|credit|hours|days|result|ergebnis)$')


_BEFORE = re.compile(r'(?i)(?:ihre?|unsere?|dein|deine|mein|meine|your|our|my|unit|net|gross|sub|neue[rs]?|alte[rs]?|new|old|pro|je|per|line|amount|total)$')      # "Ihr Anteil", "Unit price" are one name
_MIDDLE = re.compile(r'(?:(?<=\s)|^)(?:%s\s?)?[-–−+]?\s?(?:%s\s?)?\d{1,3}(?:[.\u202f\u00a0\',]?\d{3})*[.,]\d\d(?:\s?%s)?(?=\s|$)' % (_MONEY, _MONEY, _MONEY))


def _apart(line):
    """[words, amount, words, amount …] of a row with amounts in the middle, too."""
    out, at, line = [], 0, re.sub(r'\s(?:[_.…·]\s?){3,}(?=\s)', '', line)
    for m in _MIDDLE.finditer(line):
        out += [line[at:m.start()].strip(), m[0].strip()]
        at = m.end()
    return out if out and not line[at:].strip() else None


def _between(lines):
    """A table that has words between its amounts: "Grundsteuer 2.184,00 € Wohnfläche 264,79 €". None when the rows do not fit together."""
    rows = [_apart(x) for x in lines]
    n = max((sum(r is not None and len(r) == k for r in rows), k) for k in (4, 6, 8))
    if n[0] < 3 or 2 * n[0] < len(rows) or any(r is None or len(r) > n[1] for r in rows):
        return None
    rows = [r[:1] + [''] * (n[1] - len(r)) + r[1:] for r in rows]
    keep = [k for k in range(n[1]) if any(r[k] for r in rows)]
    return [[r[k] for k in keep] for r in rows]


def _grid(rows, lines):
    """One table out of rows that end with amounts, or None. A sum has fewer numbers than the rows above it: they belong to the last columns."""
    count = [len(c) for _, c in rows]
    n = max(set(count), key=lambda k: (count.count(k), k))
    grid = _between(lines) if n == 1 else None
    if grid or count.count(n) < max(3 if n > 1 else 1, 0.4 * len(rows)):
        return grid
    return [[' '.join([name] + c[:-n])] + [''] * (n - len(c)) + c[-n:] for name, c in rows]


def _cells(line):
    """A row of a table: (what it is called, its numbers). None for any other line."""
    end, cells = len(line), []
    for m in reversed(list(_CELLS.finditer(line[-120:]))):
        a, b = m.start() + max(0, len(line) - 120), m.end() + max(0, len(line) - 120)
        if line[b:end].strip():
            break
        cells.insert(0, m[0].strip())
        end = a
    name = re.sub(r'\s*(?:[_.…·]\s?){3,}$', '', line[:end]).strip()      # "Summe ........ 12,00 €"
    if not cells or len(name) > 90 or not re.search(r'[^\W\d_]{2}', name) or not any(re.search(r'\d[.,]\d\d\b|%|' + _MONEY, c) for c in cells):
        return None
    return name, cells


def _names(head, n):
    """The names of the columns, when this line above the rows holds them: "Bestandteil Betrag im Monat" are two."""
    words = head.split()
    if len(words) > 14 or any(re.search(r'\d', w) for w in words) or _ENDS.search(head) or len(words) <= n:
        return None
    if len(words) == n + 1:
        return words
    at = [i for i, w in enumerate(words) if i and _COLUMN.match(w) and (w[0].isupper() or w[0] == '€' or i > 1 and _BEFORE.match(words[i - 1]))]
    at = [i - 1 if i > 1 and _BEFORE.match(words[i - 1]) else i for i in at if i + 1 not in at or not _BEFORE.match(words[i])]
    if len(at) < n:
        return None
    at = at[-n:]
    return [' '.join(words[a:b]) for a, b in zip([0] + at, at + [len(words)])]


def _grids(lines):
    """The blocks of lines between empty ones. At least three rows below each other that end with amounts are a table, also when she wrote them down as lines."""
    rows, out, block, i = [_cells(x) if x else None for x in lines], [], [], 0
    while i < len(lines):
        run, j = [], i
        while j < len(lines) and (rows[j] or run and not lines[j]):
            if rows[j]:
                run.append(j)
            j += 1
        grid = _grid([rows[k] for k in run], [lines[k] for k in run]) if len(run) >= 3 else None
        if grid:
            above = block or out and isinstance(out[-1], list) and out[-1] or None
            names = _names(above[-1], len(grid[0]) - 1) if above else None
            if names:                                        # the names of the columns stand above them
                grid.insert(0, names)
                above.pop()
            out += [block, {'k': 't', 'r': grid}]
            block, i = [], j
            continue
        if lines[i]:
            block.append(lines[i])
        else:
            out.append(block)
            block = []
        i += 1
    return [b for b in out + [block] if b]


_DEAR = re.compile(r'(?i)(?:sehr geehrte|liebe|guten (?:tag|morgen|abend)|hallo|dear|hello|hi)')


def _heads(parts):
    """A short line of its own above longer text is a heading, and so is the one above "Dear Mr …"."""
    for i, p in enumerate(parts):
        t, then = p.get('t', ''), parts[i + 1] if i + 1 < len(parts) else {'k': ''}
        if p['k'] == 'p' and 3 <= len(t) <= 70 and '\n' not in t and len(t.split()) <= 9 and not re.search(r'[.,:;!?…]$', t) and re.match(r'[A-ZÄÖÜ§\d]', t) and sum(c.isdigit() for c in t) <= 4 \
                and not re.search(r'@|://|www\.|€|\$|%', t) and (re.match(r'§+ ?\d', t) or i and (then['k'] in ('i', 't') or then['k'] == 'p' and (len(then['t']) >= 60 or then['t'][-1] == ':' or _DEAR.match(then['t'])))):
            parts[i] = {'k': 'h', 'd': 2, 't': t}
    return parts
