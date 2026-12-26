"""Update 78: what the cell of a table is in a spreadsheet: a number, a code that only looks like one (01067), a formula in German or English, or text.

A file for Excel keeps numbers as 1234.5 and formulas in English with commas, whatever the language of the program is. So "1.234,50 €" becomes 1234.50 with the look it was
written with, and =SUMME(B2;B3) becomes SUM(B2,B3). Only a formula that is complete and uses known functions gets in; everything else stays visible as text, because Excel
refuses a whole file for one broken formula. No eval, no network.
"""
import csv
import io
import re
from decimal import Decimal

import native_numbers as numbers

# ---------------------------------------------------------------- numbers
_MONEY = r'€|\$|£|¥|EUR|USD|GBP|CHF|Euro|Dollar'
_VALUE = re.compile(r'([-+−])?\s*(%s)?\s*([-+−])?\s*(%s)\s*(%%|%s)?' % (_MONEY, numbers.NUMBER, _MONEY))
_CODE = re.compile(r'0\d[\d %s]*|\d{16,}|\+\d(?:[ /-]?\d){7,}' % '\u00a0\u202f')
_CODES = re.compile(r'(?i)\b(?:plz|postleitzahl|postal ?code|zip(?: ?code)?|tel\.?|telefon\w*|phone\w*|handy\w*|mobil\w*|fax\w*|iban|bic|blz|konto(?:nummer|nr\.?)|isbn|ean|barcode|(?:kunden|artikel|steuer|ausweis|rechnungs|serien|mitglieds)(?:nummer|nr\.?))(?!\w)')


def _parts(text):
    """(sign, money in front, number, what follows) or None when the cell is no single number."""
    m = _VALUE.fullmatch(text.strip())
    if not m or m[1] and m[3] or m[2] and m[5] or numbers.sign(m[4]) is None:
        return None
    return m[1] or m[3] or '', m[2] or '', m[4], m[5] or ''


def number(value, mark):
    """'1.234,5 €' as '1234.5' and '12 %' as '0.12', or None. @param mark the decimal sign when the writing of the number does not say it"""
    p = _parts(str(value))
    if not p:
        return None
    v = Decimal(numbers.machine(p[2], mark))
    if p[3] == '%':
        v = v.scaleb(-2)
    return format(-v if p[0] in ('-', '−') else v, 'f')


def look(value, mark):
    """The number format that shows it as it was written: '#,##0.00\\ "€"'."""
    sign, before, digits, after = _parts(str(value)); tail = numbers.machine(digits, mark).partition('.')[2]
    plain = re.sub(r'[^\d]', '', digits); grouped = re.sub(r'[.,]\d*$', '', digits) if tail else digits; groups = bool(re.search(r'\d[^\d]\d{3}', grouped))
    f = _dress(before, after, groups or bool(before) or after not in ('', '%') and len(plain) - len(tail) > 3, len(tail))
    if f == '0' and len(plain) < 12:
        f = ''                                                          # a plain number needs no format; a very long one would be shown as 4E+12
    return '+%s;-%s;%s' % (f or '0', f or '0', f or '0') if sign == '+' else f


def _dress(before, after, groups, places):
    f = ('#,##0' if groups else '0') + ('.' + '0' * places if places else '')
    if before:
        return '"%s"%s' % (before, '' if before in '$£' else '\\ ') + f
    return f + '%' if after == '%' else f + '\\ "%s"' % after if after else f


def _mark(cells):
    """The decimal sign that is proven in these numbers, or None."""
    found = {numbers.sign(p[2]) for p in map(_parts, cells) if p} & {'.', ','}
    return found.pop() if len(found) == 1 else None


# ---------------------------------------------------------------- formulas
# German name, English name, fewest and most arguments; + marks functions Excel got later, which a file has to name with _xlfn.
_TABLE = '''SUMME SUM 1 255|MITTELWERT AVERAGE 1 255|MIN MIN 1 255|MAX MAX 1 255|ANZAHL COUNT 1 255|ANZAHL2 COUNTA 1 255|ANZAHLLEEREZELLEN COUNTBLANK 1 1|PRODUKT PRODUCT 1 255|MEDIAN MEDIAN 1 255|MODALWERT MODE 1 255
ZÄHLENWENN COUNTIF 2 2|ZÄHLENWENNS COUNTIFS 2 254|SUMMEWENN SUMIF 2 3|SUMMEWENNS SUMIFS 3 255|MITTELWERTWENN AVERAGEIF 2 3|MITTELWERTWENNS AVERAGEIFS 3 255|MAXWENNS MAXIFS+ 3 253|MINWENNS MINIFS+ 3 253|SUMMENPRODUKT SUMPRODUCT 1 255|QUADRATESUMME SUMSQ 1 255
TEILERGEBNIS SUBTOTAL 2 255|AGGREGAT AGGREGATE+ 3 253|WENN IF 2 3|WENNFEHLER IFERROR 2 2|WENNNV IFNA+ 2 2|WENNS IFS+ 2 254|ERSTERWERT SWITCH+ 3 254|UND AND 1 255|ODER OR 1 255|XODER XOR+ 1 254|NICHT NOT 1 1|WAHR TRUE 0 0|FALSCH FALSE 0 0|NV NA 0 0
RUNDEN ROUND 2 2|AUFRUNDEN ROUNDUP 2 2|ABRUNDEN ROUNDDOWN 2 2|KÜRZEN TRUNC 1 2|GANZZAHL INT 1 1|VRUNDEN MROUND 2 2|OBERGRENZE CEILING 2 2|UNTERGRENZE FLOOR 2 2|OBERGRENZE.MATHEMATIK CEILING.MATH+ 1 3|UNTERGRENZE.MATHEMATIK FLOOR.MATH+ 1 3|GERADE EVEN 1 1|UNGERADE ODD 1 1
ABS ABS 1 1|VORZEICHEN SIGN 1 1|REST MOD 2 2|QUOTIENT QUOTIENT 2 2|POTENZ POWER 2 2|WURZEL SQRT 1 1|EXP EXP 1 1|LN LN 1 1|LOG LOG 1 2|LOG10 LOG10 1 1|PI PI 0 0|ZUFALLSZAHL RAND 0 0|ZUFALLSBEREICH RANDBETWEEN 2 2|FAKULTÄT FACT 1 1|KOMBINATIONEN COMBIN 2 2|VARIATIONEN PERMUT 2 2|GGT GCD 1 255|KGV LCM 1 255
SIN SIN 1 1|COS COS 1 1|TAN TAN 1 1|ARCSIN ASIN 1 1|ARCCOS ACOS 1 1|ARCTAN ATAN 1 1|ARCTAN2 ATAN2 2 2|GRAD DEGREES 1 1|BOGENMASS RADIANS 1 1|RÖMISCH ROMAN 1 2|UMWANDELN CONVERT 3 3
STABW STDEV 1 255|STABWN STDEVP 1 255|STABW.S STDEV.S+ 1 254|STABW.N STDEV.P+ 1 254|VARIANZ VAR 1 255|VARIANZEN VARP 1 255|VAR.S VAR.S+ 1 254|VAR.P VAR.P+ 1 254|KGRÖSSTE LARGE 2 2|KKLEINSTE SMALL 2 2|RANG RANK 2 3|RANG.GLEICH RANK.EQ+ 2 3|QUANTIL PERCENTILE 2 2|QUARTILE QUARTILE 2 2|HÄUFIGKEIT FREQUENCY 2 2
KORREL CORREL 2 2|STEIGUNG SLOPE 2 2|ACHSENABSCHNITT INTERCEPT 2 2|PROGNOSE FORECAST 3 3|BESTIMMTHEITSMASS RSQ 2 2|GEOMITTEL GEOMEAN 1 255|HARMITTEL HARMEAN 1 255|MITTELABW AVEDEV 1 255
SVERWEIS VLOOKUP 3 4|WVERWEIS HLOOKUP 3 4|VERWEIS LOOKUP 2 3|XVERWEIS XLOOKUP+ 3 6|VERGLEICH MATCH 2 3|XVERGLEICH XMATCH+ 2 4|INDEX INDEX 2 4|BEREICH.VERSCHIEBEN OFFSET 3 5|INDIREKT INDIRECT 1 2|ADRESSE ADDRESS 2 5|ZEILE ROW 0 1|SPALTE COLUMN 0 1|ZEILEN ROWS 1 1|SPALTEN COLUMNS 1 1|WAHL CHOOSE 2 255
VERKETTEN CONCATENATE 1 255|TEXTKETTE CONCAT+ 1 254|TEXTVERKETTEN TEXTJOIN+ 3 254|LINKS LEFT 1 2|RECHTS RIGHT 1 2|TEIL MID 3 3|LÄNGE LEN 1 1|FINDEN FIND 2 3|SUCHEN SEARCH 2 3|ERSETZEN REPLACE 4 4|WECHSELN SUBSTITUTE 3 4|GROSS UPPER 1 1|KLEIN LOWER 1 1|GROSS2 PROPER 1 1|GLÄTTEN TRIM 1 1|SÄUBERN CLEAN 1 1
TEXT TEXT 2 2|WERT VALUE 1 1|FEST FIXED 1 3|WIEDERHOLEN REPT 2 2|IDENTISCH EXACT 2 2|ZEICHEN CHAR 1 1|CODE CODE 1 1|ISTLEER ISBLANK 1 1|ISTZAHL ISNUMBER 1 1|ISTTEXT ISTEXT 1 1|ISTFEHLER ISERROR 1 1|ISTFEHL ISERR 1 1|ISTNV ISNA 1 1|ISTGERADE ISEVEN 1 1|ISTUNGERADE ISODD 1 1|N N 1 1|T T 1 1
HEUTE TODAY 0 0|JETZT NOW 0 0|DATUM DATE 3 3|ZEIT TIME 3 3|JAHR YEAR 1 1|MONAT MONTH 1 1|TAG DAY 1 1|STUNDE HOUR 1 1|MINUTE MINUTE 1 1|SEKUNDE SECOND 1 1|WOCHENTAG WEEKDAY 1 2|KALENDERWOCHE WEEKNUM 1 2|ISOKALENDERWOCHE ISOWEEKNUM+ 1 1|DATWERT DATEVALUE 1 1|ZEITWERT TIMEVALUE 1 1|TAGE DAYS+ 2 2|TAGE360 DAYS360 2 3|DATEDIF DATEDIF 3 3
EDATUM EDATE 2 2|MONATSENDE EOMONTH 2 2|NETTOARBEITSTAGE NETWORKDAYS 2 3|ARBEITSTAG WORKDAY 2 3|BRTEILJAHRE YEARFRAC 2 3
RMZ PMT 3 5|BW PV 3 5|ZW FV 3 5|ZZR NPER 3 5|ZINS RATE 3 6|ZINSZ IPMT 4 6|KAPZ PPMT 4 6|NBW NPV 2 255|IKV IRR 1 2|LIA SLN 3 3|DIA SYD 4 4|GDA2 DB 4 5|GDA DDB 4 5|EFFEKTIV EFFECT 2 2|NOMINAL NOMINAL 2 2|KUMZINSZ CUMIPMT 6 6|KUMKAPITAL CUMPRINC 6 6'''
_FUNCTIONS, _DE = {}, {}
for _row in _TABLE.replace('\n', '|').split('|'):
    _g, _e, _least, _most = _row.split(' ')
    _FUNCTIONS[_e.rstrip('+')] = ('_xlfn.' if _e.endswith('+') else '', int(_least), int(_most))
    _DE[_g] = _e.rstrip('+')
_DE.update({'SCHALTER': 'SWITCH', 'VERBINDEN': 'TEXTJOIN', 'DATUMWERT': 'DATEVALUE', 'VERSCHIEBUNG': 'OFFSET', 'ZAEHLENWENN': 'COUNTIF', 'ZAEHLENWENNS': 'COUNTIFS', 'KUERZEN': 'TRUNC', 'LAENGE': 'LEN', 'GLAETTEN': 'TRIM', 'KGROESSTE': 'LARGE', 'FAKULTAET': 'FACT', 'DATUMDIF': 'DATEDIF',
            'VARIANZN': 'VARP', 'VARIANZ.S': 'VAR.S', 'VARIANZ.P': 'VAR.P', 'MODUS.EINF': 'MODE'})
# Rare functions that Excel has always known; they are written as they are.
_RARE = set('''ACOSH ASINH ATANH AVERAGEA BETADIST BETAINV BIN2DEC BIN2HEX BINOMDIST CELL CHIDIST CHIINV CHITEST CONFIDENCE COSH COVAR CRITBINOM DAVERAGE DCOUNT DCOUNTA DEC2BIN DEC2HEX DEC2OCT DEVSQ DGET DMAX DMIN DOLLAR DPRODUCT DSTDEV DSTDEVP DSUM DVAR DVARP
ERF ERFC ERROR.TYPE EXPONDIST FACTDOUBLE FDIST FINV FISHER FISHERINV FTEST GAMMADIST GAMMAINV GAMMALN GROWTH HEX2BIN HEX2DEC HYPGEOMDIST ISLOGICAL ISNONTEXT ISREF KURT LINEST LOGEST LOGINV LOGNORMDIST MAXA MDETERM MINA MINVERSE MIRR MMULT MULTINOMIAL NEGBINOMDIST NETWORKDAYS.INTL
NORMDIST NORMINV NORMSDIST NORMSINV OCT2DEC PEARSON PERCENTRANK POISSON PRICE PROB SERIESSUM SINH SKEW SQRTPI STANDARDIZE STDEVA STDEVPA STEYX SUMX2MY2 SUMX2PY2 SUMXMY2 TANH TDIST TINV TRANSPOSE TREND TRIMMEAN TTEST TYPE VARA VARPA VDB WEIBULL WORKDAY.INTL XIRR XNPV YIELD ZTEST'''.split())
_WORD = r'[A-Za-zÄÖÜäöüß_][\wÄÖÜäöüß.]*'
_CELL = r'\$?[A-Za-z]{1,3}\$?\d{1,7}(?![\wÄÖÜäöüß(.!])'
_TOKEN = re.compile(r'''\s*(?:(?P<text>"(?:[^"\x00-\x1f]|"")*")|(?P<sheet>(?:'(?:[^'\x00-\x1f]|'')+'|%s)!)|(?P<ref>\$?[A-Za-z]{1,3}:\$?[A-Za-z]{1,3}(?![\w(])|%s(?::%s)?|\$?\d{1,7}:\$?\d{1,7})|(?P<number>\d+(?:[.,]\d+)*|[.,]\d+)|(?P<word>%s)|(?P<sign><=|>=|<>|[-+*/^&=<>%%():;,×÷·−]))''' % (_WORD, _CELL, _CELL, _WORD))
_SIGNS = {'×': '*', '·': '*', '÷': '/', '−': '-'}


class _Broken(Exception):
    """The text is no complete formula."""


def formula(text, sheets=None):
    """The formula as a file for Excel needs it, without "=", or None: 'SUM(B2,B3)*1.19' for '=SUMME(B2;B3)*1,19'. @param sheets {name in small letters: name} of the sheets in the file"""
    if not text.startswith('=') or len(text) > 500:
        return None
    outside = re.sub(r'"[^"]*"', '""', text); words = {w.upper() for w in re.findall(_WORD + r'(?=\s*\()', outside)}
    german = ';' in outside or any(w in _DE and w not in _FUNCTIONS for w in words)
    for comma in (german, not german):                                  # 1,19 can be one number or two: the reading that gives a complete formula counts
        try:
            return _Reader(text[1:], comma, german, sheets or {}).all()
        except _Broken:
            pass
    return None


class _Reader:
    def __init__(self, text, comma, german, sheets):
        self.german, self.sheets, self.tokens, self.at, end = german, sheets, [], 0, 0
        while text[end:].strip():
            m = _TOKEN.match(text, end)
            if not m:
                raise _Broken()
            kind, part = m.lastgroup, m[m.lastgroup]; end = m.end()
            if kind == 'number' and ',' in part and not comma:          # here the comma stands between two values
                for k, piece in enumerate(part.split(',')):
                    self.tokens += ([('sign', ',')] if k else []) + ([('number', piece)] if piece else [])
                continue
            self.tokens.append((kind, _SIGNS.get(part, part)))
        self.tokens.append(('end', ''))

    def next(self, *signs):
        """Takes the next token; with signs only when it is one of them."""
        kind, part = self.tokens[self.at]
        if signs and (kind != 'sign' or part not in signs):
            return None
        self.at += 1
        return part if signs else (kind, part)

    def all(self):
        out = self.values()
        if self.tokens[self.at][0] != 'end':
            raise _Broken()
        return out

    def values(self):
        """A value, or several with signs between them."""
        out = self.value()
        while True:
            sign = self.next('+', '-', '*', '/', '^', '&', '=', '<', '>', '<=', '>=', '<>')
            if not sign:
                return out
            out += sign + self.value()

    def value(self):
        kind, part = self.next(); out = ''
        while kind == 'sign' and part in '+-':
            out += part; kind, part = self.next()
        if kind == 'text':
            out += part
        elif kind == 'number':
            out += self.number(part)
        elif kind == 'sign' and part == '(':
            out += '(' + self.values() + ')'
            if not self.next(')'):
                raise _Broken()
        elif kind in ('sheet', 'ref'):
            if kind == 'sheet':
                name = self.sheets.get((part[1:-2].replace("''", "'") if part[0] == "'" else part[:-1]).strip().lower()); kind, part = self.next()
                if name is None or kind != 'ref':                       # another file or a sheet that does not exist
                    raise _Broken()
                out += "'" + name.replace("'", "''") + "'!"
            out += self.ref(part)
        elif kind == 'word':
            out += self.word(part.upper())
        else:
            raise _Broken()
        while self.next('%'):
            out += '%'
        return out

    def number(self, part):
        if part[0] in '.,':
            part = '0' + part
        if numbers.sign(part) is None:
            raise _Broken()
        return numbers.machine(part, ',' if self.german else '.')

    @staticmethod
    def ref(part):
        part = part.upper()
        for piece in part.replace('$', '').split(':'):
            col, row = re.match(r'([A-Z]*)(\d*)', piece).groups(); n = 0
            for c in col:
                n = n * 26 + ord(c) - 64
            if n > 16384 or row and not 1 <= int(row) <= 1048576:
                raise _Broken()
        return part

    def word(self, name):
        name = _DE.get(name, name)
        if not self.next('('):
            if name in ('TRUE', 'FALSE'):
                return name
            raise _Broken()
        known = _FUNCTIONS.get(name); prefix, least, most = known or ('', 1, 255)
        if not known and name not in _RARE:
            raise _Broken()
        got = []
        if not self.next(')'):
            while True:
                got.append('' if self.tokens[self.at] in (('sign', ';'), ('sign', ','), ('sign', ')')) else self.values())
                if self.next(')'):
                    break
                if not self.next(';', ','):
                    raise _Broken()
        if not least <= len(got) <= most:
            raise _Broken()
        return prefix + name + '(' + ','.join(got) + ')'


# ---------------------------------------------------------------- a table in a text file (CSV)
_POINT = re.compile(r'[-+]?(?:\d+[.,]?\d*|[.,]\d+)(?:[eE][-+]?\d{1,3})?')      # .5 and 1,5E+05


def split(text):
    """The sign between the columns, and the rows. A German Excel writes ";", an English one ",": the right sign gives every row the same columns. '' for a single column."""
    text = text.lstrip('\ufeff'); said = re.match(r'"?sep=([^\w\s]|\t)"?[ ]*\r?\n', text, re.I); found, broken = [], None      # Excel's own line about it
    for sign in said[1] if said else '\t;|,':
        try:
            rows = [r for r in csv.reader(io.StringIO(text[said.end() if said else 0:]), delimiter=sign, strict=True) if any(map(str.strip, r))]
        except csv.Error as e:
            broken = e; continue
        if rows and all(len(r) == len(rows[0]) for r in rows):
            found.append((sign, rows))
    several = [f for f in found if len(f[1][0]) > 1]
    if several:                                                         # 1,5;2,5 can be read in two ways: the one that gives numbers counts, then the sign that is rarer in ordinary text
        return max(several, key=lambda f: sum(not c.strip() or _parts(c) is not None for r in f[1][1:300] for c in r) / len(f[1][0]))
    if found and not any(s in found[0][1][0][0] for s in '\t;|,'):
        return '', found[0][1]
    raise broken or ValueError('CSV must have consistent columns and at most 10,000 rows.')


def values(head, cells, mark):
    """The numbers in a column, None for a cell that is none, and what stands beside them (€, %). Codes like 01067 are no numbers."""
    cells = [c.strip() for c in cells]; mark = _mark(cells) or mark; parts = [_parts(c) for c in cells]; units = {p[1] or p[3] for p in parts if p}
    if _CODES.search(head) or any(_CODE.fullmatch(c) for c in cells) or len(units) > 1:
        return [None] * len(cells), ''
    out = []
    for c, p in zip(cells, parts):
        v = Decimal(numbers.machine(p[2], mark)) if p else Decimal(c.replace(',', '.')) if _POINT.fullmatch(c) else None
        v = None if v is None or v.adjusted() > 100 else v
        out.append(-v if p and v is not None and p[0] in ('-', '−') else v)
    return out, units.pop() if units else ''


# ---------------------------------------------------------------- a whole sheet
_GERMAN = set('''der die das und ist sind mit für von zu den dem ein eine nicht im auf pro je über nach
summe gesamt betrag preis preise menge anzahl datum monat jahr woche tag kosten einnahmen ausgaben miete strom posten artikel einheit stück anteil gewicht größe einwohner stadt land januar februar märz juni juli oktober dezember montag dienstag mittwoch donnerstag freitag samstag sonntag'''.split())
_ENGLISH = set('''the and is are with for of to not on each over after this that
total amount price prices quantity count date month year week day cost costs income expenses rent electricity item items unit units share weight size population city country january february march june july october december monday tuesday wednesday thursday friday saturday sunday'''.split())


def is_german(text, default):
    """The language of a table and the words around it; the default when they do not say it."""
    words = re.findall(r'[a-zäöüß]+', text.lower()); a = sum(w in _GERMAN or bool(re.search('[äöüß]', w)) for w in words); b = sum(w in _ENGLISH for w in words)
    return default if a == b else a > b


def read(rows, german, sheets=None):
    """The rows as cells: ('text', words), ('number', '1234.5', format) or ('formula', 'SUM(B2,B3)', format); None for an empty one. The first row holds the headings and stays text.
    What the numbers of a column mean is decided for the whole column, then for the sheet, then by the language. @param german the language of the table"""
    width = max(map(len, rows)); columns = [[str(r[c]) for r in rows[1:] if c < len(r) and r[c] is not None] for c in range(width)]
    sheet = _mark([t for col in columns for t in col]) or (',' if german else '.'); marks, codes, looks = [], [], []
    for c, col in enumerate(columns):
        head = str(rows[0][c]) if c < len(rows[0]) else ''; mark = _mark(col) or sheet
        code = bool(_CODES.search(head)) or any(_CODE.fullmatch(t.strip()) for t in col); marks.append(mark); codes.append(code)
        found = [p for p in map(_parts, col) if p]; units = {(p[1], p[3]) for p in found}; most = max((len(numbers.machine(p[2], mark).partition('.')[2]) for p in found), default=0)
        unit = units.pop() if len(units) == 1 else ('', '')             # a result looks like the numbers above it
        looks.append(_dress(unit[0], unit[1], unit[1] != '%', most) if most or unit != ('', '') else '')
    out = []
    for r, row in enumerate(rows):
        line = []
        for c, raw in enumerate(row):
            if isinstance(raw, (int, float)) and not isinstance(raw, bool):
                line.append(('number', repr(raw), '')); continue
            text = '' if raw is None else str(raw); f = formula(text.strip(), sheets) if text.lstrip().startswith('=') else None
            if f:
                line.append(('formula', f, looks[c] if r else ''))
            elif not text:
                line.append(None)
            elif r == 0 or codes[c] and re.sub(r'[\s\u00a0]', '', text).isdigit() or _CODE.fullmatch(text.strip()) or number(text, marks[c]) is None:
                line.append(('text', text))
            else:
                line.append(('number', number(text, marks[c]), look(text, marks[c])))
        out.append(line)
    return out
