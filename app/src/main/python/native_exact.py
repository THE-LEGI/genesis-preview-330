"""Update 78: exact answers to everyday questions: days, ages, the clock here and elsewhere, units, money, words and letters, lists of numbers, chance.

A small model guesses at such things; code does not. No model, no network, no eval. A question is answered only when every word of it is understood;
each other one gets None and goes on to the model.

This file holds the pieces a question is made of, the table of rules and the way in. The rules stand in native_exactdays, native_exactunits,
native_exactmoney, native_exactsums and native_exactwords, the days that follow a rule (feasts, moon, clocks) in native_calendar, school math in native_algebra."""
import datetime as dt
import re
from fractions import Fraction

import native_calendar as calendar
import native_numbers as numbers
from native_livetime import DAYS_DE, DAYS_EN, MONTHS_DE, MONTHS_EN

ORIGIN = 'Local exact answer'
MOST = 300                          # letters of a question; longer ones are texts, not questions
STRICT = False                      # the tests want to see every fault of a rule


class Ask:
    """One question: how it was written, the language of the answer, the moment on the phone's clock, and what the owner told about birthdays."""
    def __init__(self, raw, now, de, born=None):
        self.raw, self.now, self.de, self.today, self.born = raw, now, de, now.date(), born or (lambda who: None)

    def t(self, en, de):
        return de if self.de else en


# ---------------------------------------------------------------- the pieces, one set for each language
def any_of(names):
    return '|'.join(re.escape(x) for x in sorted(names, key=len, reverse=True))


DIGITS = r'\d+(?:[.,]\d+)*'
_PARTS = {'½': Fraction(1, 2), '¼': Fraction(1, 4), '¾': Fraction(3, 4), '⅓': Fraction(1, 3), '⅔': Fraction(2, 3), '⅕': Fraction(1, 5), '⅛': Fraction(1, 8)}
_HALF = Fraction(1, 2)
_SAID = {False: {'a': 1, 'an': 1, 'half a': _HALF, 'half an': _HALF, 'a half': _HALF, 'half': _HALF, 'a quarter of an': Fraction(1, 4), 'a dozen': 12, 'dozen': 12, 'a couple of': 2, 'one and a half': Fraction(3, 2), 'two and a half': Fraction(5, 2), 'three and a half': Fraction(7, 2)},
         True: {'anderthalb': Fraction(3, 2), 'eineinhalb': Fraction(3, 2), 'zweieinhalb': Fraction(5, 2), 'dreieinhalb': Fraction(7, 2), 'viereinhalb': Fraction(9, 2), 'ein halbes': _HALF, 'eine halbe': _HALF, 'einen halben': _HALF, 'einer halben': _HALF, 'einem halben': _HALF, 'ein halber': _HALF,
                'halbe': _HALF, 'halben': _HALF, 'halbes': _HALF, 'halber': _HALF, 'ein dutzend': 12, 'einem dutzend': 12, 'einer viertel': Fraction(1, 4), 'eine viertel': Fraction(1, 4), 'einer dreiviertel': Fraction(3, 4), 'eine dreiviertel': Fraction(3, 4)}}
_WORD = {False: numbers._ENGLISH.replace(r'(?![\w-])', ''), True: r'ein(?:s|e[nmrs]?)?|zwei|drei|vier|fünf|sechs|sieben|acht|neun|zehn|elf|zwölf|[a-zäöüß]*(?:zehn|zig|ßig|hundert|tausend)(?:[a-zäöüß]+)?'}
_N = {de: r'(?:-?%s(?: \d+/\d+|[½¼¾⅓⅔])?|\d+/\d+|[½¼¾⅓⅔⅕⅛]|(?:%s|%s)(?![a-zäöüß]))' % (DIGITS, any_of(_SAID[de]), _WORD[de]) for de in (False, True)}
_LONG = {'second': 1, 'minute': 60, 'hour': 3600, 'day': 86400, 'week': 604800}
_SPANS = {False: {'second': 'seconds?|secs?|s', 'minute': 'minutes?|mins?', 'hour': r'hours?|hrs?|h', 'day': 'days?', 'week': 'weeks?', 'month': 'months?', 'year': 'years?'},
          True: {'second': 'sekunden?|sek|s', 'minute': 'minuten?|min', 'hour': r'stunden?|std\.?|h', 'day': 'tage?n?', 'week': 'wochen?', 'month': 'monate?n?', 'year': 'jahre?n?'}}
_S = {de: r'(?:%s)(?![a-zäöüß])' % '|'.join(_SPANS[de].values()) for de in (False, True)}
_CLOCK = {False: r"(?:\d{1,2}[:.]\d\d(?: ?[ap]\.?m\b\.?| o'clock)?|\d{1,2} ?[ap]\.?m\b\.?|\d{1,2} o'clock|(?:half past|quarter past|quarter to) \d{1,2}|noon|midday|midnight)",
          True: r"(?:\d{1,2}[:.]\d\d(?: ?uhr)?|\d{1,2} ?uhr(?: \d{1,2})?|(?:halb|viertel vor|viertel nach|dreiviertel) \d{1,2}|mittags?|mitternacht)"}
_MONEY = r'(?:€|\$|£|eur|euros?|dollars?|usd|pounds?|pfund|franken|chf|bucks)'
# {n} a number, {s} a span of time, {t} a time of day, {c} a currency; {d} a day, {u} a unit and {w} some words are looked up by the rule itself.
_LOOSE = {'{d}': r"(?:[\wäöüß][\wäöüß.,/’' -]{0,44}?)", '{u}': r'(?:[a-zäöüß°µ"\'²³][a-zäöüß²³/.°]*[23]?(?: [a-zäöüß²³]+[23]?){0,3}?)', '{w}': r"(?:[^\W\d_][\w.' -]{0,40}?)", '{c}': _MONEY}


def pattern(p, de):
    span = r'(?:{n} ?%s(?:(?:,| and|, and| und)? {n} ?%s)*)' % (_S[de], _S[de])
    for key, value in (('{s}', span), ('{n}', _N[de]), ('{t}', _CLOCK[de]), *_LOOSE.items()):
        p = p.replace(key, value)
    return re.compile(p)


# ---------------------------------------------------------------- the table of rules
class Rule:
    """Some ways to ask one thing. A way is 'words :: pattern': the pattern is only built when the question holds one of the words of every group ('a|b & c|d')."""
    __slots__ = ('de', 'ways', 'run', 'name')

    def __init__(self, de, ways, run):
        self.de, self.run, self.name = de, run, run.__name__; self.ways = []
        for w in ways:
            need, _, p = w.partition(' :: '); self.ways.append([[g.split('|') for g in need.split(' & ')], p, None])

    def match(self, t):
        for way in self.ways:
            if all(any(w in t for w in g) for g in way[0]):
                way[2] = way[2] or pattern(way[1], self.de); m = way[2].fullmatch(t)
                if m:
                    yield m


RULES = {True: [], False: []}


def rule(de, *ways):
    def add(f):
        RULES[de].append(Rule(de, ways, f)); return f
    return add


IS = r"(?:(?:what is|what are|what would be|how much (?:is|are|would be|does)|calculate|the) )*"
IST = r'(?:(?:was|wie ?viel|wie ?viele|wie hoch|wie groß|wie lautet) (?:ist|sind|wäre|wären|macht|machen|ergibt|ergeben) )?(?:der |die |das |dem )?'


# ---------------------------------------------------------------- numbers and amounts
def number(s, de):
    """'1.250,5', '1/2', '3 ½', 'zwölf', 'half a' as an exact fraction. None when it is none."""
    s = s.strip().replace('−', '-')
    if s in _SAID[de]:
        return Fraction(_SAID[de][s])
    minus = s.startswith('-'); s = s.lstrip('-')
    m = re.fullmatch(r'(%s)?\s*(?:(\d+)/(\d+)|([½¼¾⅓⅔⅕⅛]))' % DIGITS, s)
    if m:
        part = Fraction(int(m[2]), int(m[3])) if m[2] and int(m[3]) else _PARTS.get(m[4]); head = number(m[1], de) if m[1] else 0
        return None if part is None or head is None else (head + part) * (-1 if minus else 1)
    if re.fullmatch(DIGITS, s):
        if len(s) > 60:
            return None
        mark, _ = numbers.decimal_sign([s], de); return None if mark is None else Fraction(numbers.machine(s, mark)) * (-1 if minus else 1)
    if de and re.fullmatch(r'ein(?:s|e[nmrs]?)?', s):
        return Fraction(1)
    v = numbers.german_words(s) if de else numbers.english_words(s) if re.fullmatch(_WORD[False], s) else None
    return None if v is None else Fraction(v)


def whole(s, de, most=10 ** 15):
    v = number(s, de); return int(v) if v is not None and v.denominator == 1 and abs(v) <= most else None


def write(v, de):
    return numbers.write(v, de)[0]


def show(v, de, places=2):
    """A result for reading: exact when it is short ('='), rounded otherwise ('≈'): (sign, text)."""
    v = Fraction(v); rounded = Fraction(round(v * 10 ** places), 10 ** places)
    if rounded == v or abs(v) < 1 and (v * 10 ** 6).denominator == 1:
        return '=', write(v, de)
    if abs(v) >= 1:
        return '≈', write(rounded, de)
    digits = 0; x = abs(v)                         # 0.000123…: two more places than the first digit
    while x < 1 and digits < 40:
        x *= 10; digits += 1
    return '≈', write(Fraction(round(v * 10 ** (digits + 2)), 10 ** (digits + 2)), de)


def money(v, unit, de):
    """'1.234,50 €', '$12.00'. Without a unit the number alone. A round amount has no places."""
    sign = numbers._MONEY.get((unit or '').lower(), '$' if unit == 'bucks' else ''); sign = 'CHF' if sign == 'chf' else sign
    v = Fraction(v); cents = Fraction(round(v * 100), 100); text = write(cents, de)
    if cents.denominator != 1 or cents != v:
        head, mark, tail = text.partition(',' if de else '.'); text = head + (',' if de else '.') + tail.ljust(2, '0')
    return text if not sign else sign + text if sign in '$£€' and not de else text + ' ' + sign


# ---------------------------------------------------------------- spans of time
_WORDS = {'second': ('second', 'seconds', 'Sekunde', 'Sekunden', 'Sekunde', 'Sekunden'), 'minute': ('minute', 'minutes', 'Minute', 'Minuten', 'Minute', 'Minuten'), 'hour': ('hour', 'hours', 'Stunde', 'Stunden', 'Stunde', 'Stunden'),
          'day': ('day', 'days', 'Tag', 'Tage', 'Tag', 'Tagen'), 'week': ('week', 'weeks', 'Woche', 'Wochen', 'Woche', 'Wochen'), 'month': ('month', 'months', 'Monat', 'Monate', 'Monat', 'Monaten'), 'year': ('year', 'years', 'Jahr', 'Jahre', 'Jahr', 'Jahren')}


def many(n, kind, de, dative=False):
    """'3 days', '1 Tag'; after in, vor, seit: '3 Tagen'."""
    w = _WORDS[kind][2 + 2 * dative:] if de else _WORDS[kind]; return write(n, de) + ' ' + w[0 if n == 1 else 1]


def joined(parts, de):
    parts = [p for p in parts if p]; return '' if not parts else parts[0] if len(parts) == 1 else ', '.join(parts[:-1]) + (' und ' if de else ' and ') + parts[-1]


def span_text(seconds, de, dative=False):
    """9000 seconds as '2 hours and 30 minutes'."""
    out = []; left = int(seconds)
    for kind, size in (('day', 86400), ('hour', 3600), ('minute', 60), ('second', 1)):
        n, left = divmod(left, size)
        if n:
            out.append(many(n, kind, de, dative))
    return joined(out, de) or many(0, 'second', de, dative)


def pieces(s, de):
    """'2 hours and 15 minutes' as [('hour', 2), ('minute', 15)]. None when one is no number."""
    out = []
    for m in re.finditer(r'(%s) ?(%s)' % (_N[de], _S[de]), s):
        v = number(m[1], de); kind = next(k for k, p in _SPANS[de].items() if re.fullmatch(p, m[2]))
        if v is None:
            return None
        out.append((kind, v))
    return out or None


def span(s, de):
    """The same as (months, seconds). None for half a month."""
    months, seconds = 0, Fraction(0)
    for kind, v in pieces(s, de) or [(None, 0)]:
        if kind is None or kind in ('month', 'year') and (v * (12 if kind == 'year' else 1)).denominator != 1:
            return None
        if kind in ('month', 'year'):
            months += int(v * (12 if kind == 'year' else 1))
        else:
            seconds += v * _LONG[kind]
    return (months, seconds) if months or seconds else None


def said(s, de, dative=False):
    return joined([many(v, k, de, dative) for k, v in pieces(s, de)], de)


# ---------------------------------------------------------------- times of day
def time_of(s):
    """'14:35', '8 Uhr 15', '3 pm', 'halb 8' as minutes after midnight. None when it is none."""
    s = s.strip()
    if s in ('noon', 'midday', 'mittag', 'mittags'):
        return 720
    if s in ('midnight', 'mitternacht'):
        return 0
    m = re.fullmatch(r'(half past|quarter past|quarter to|halb|viertel vor|viertel nach|dreiviertel) (\d{1,2})', s)
    if m:
        h = int(m[2]); return (h * 60 + {'half past': 30, 'quarter past': 15, 'quarter to': -15, 'halb': -30, 'viertel vor': -15, 'viertel nach': 15, 'dreiviertel': -15}[m[1]]) % 1440 if h <= 24 else None
    m = re.fullmatch(r"(\d{1,2})(?:[:.](\d\d))?(?: ?uhr(?: (\d{1,2}))?| ?([ap])\.?m\.?| o'clock)?", s)
    if not m:
        return None
    h, mi = int(m[1]), int(m[2] or m[3] or 0)
    if m[4]:
        if not 1 <= h <= 12:
            return None
        h = h % 12 + (12 if m[4] == 'p' else 0)
    return h * 60 + mi if h < 24 and mi < 60 else 0 if h == 24 and not mi else None


def clock(minutes, de):
    return '%02d:%02d' % (minutes // 60 % 24, minutes % 60) + (' Uhr' if de else '')


# ---------------------------------------------------------------- days
MONTHS = {**{m.lower(): i for i, m in enumerate(MONTHS_EN, 1)}, **{m.lower(): i for i, m in enumerate(MONTHS_DE, 1)}, 'jänner': 1, 'maerz': 3,
          **dict(zip('jan feb mar apr jun jul aug sep sept oct okt nov dec dez'.split(), (1, 2, 3, 4, 6, 7, 8, 9, 9, 10, 10, 11, 12, 12)))}
WEEKDAYS = {**{d.lower(): i for i, d in enumerate(DAYS_EN)}, **{d.lower(): i for i, d in enumerate(DAYS_DE)}, 'sonnabend': 5}
MONTH = '(?:%s)' % any_of(MONTHS)
WEEKDAY = '(?:%s)' % any_of(WEEKDAYS)
_NEAR = {'today': 0, 'heute': 0, 'tomorrow': 1, 'morgen': 1, 'yesterday': -1, 'gestern': -1, 'day after tomorrow': 2, 'übermorgen': 2, 'day before yesterday': -2, 'vorgestern': -2}
_ODD = {'first': 1, 'second': 2, 'third': 3, 'fifth': 5, 'eighth': 8, 'ninth': 9, 'twelfth': 12, 'twentieth': 20, 'thirtieth': 30, 'er': 1, 'drit': 3, 'sieb': 7, 'ach': 8}


def day_text(d, de, weekday=True):
    name = '%d. %s %d' % (d.day, MONTHS_DE[d.month - 1], d.year) if de else '%d %s %d' % (d.day, MONTHS_EN[d.month - 1], d.year)
    return (day_name(d, de) + ', ' if weekday else '') + name


def day_name(d, de):
    return (DAYS_DE if de else DAYS_EN)[d.weekday()]


def safe(y, m, d):
    try:
        return dt.date(y, m, d)
    except ValueError:
        return None


def later(d, months):
    """The same day some months on; the 31st becomes the last day of a shorter month. None outside the calendar."""
    y, m = divmod(d.year * 12 + d.month - 1 + months, 12)
    return None if not 1 <= y <= 9998 else safe(y, m + 1, d.day) or dt.date(y + (m + 1) // 12, (m + 1) % 12 + 1, 1) - calendar.DAY


def apart(a, b):
    """Whole years, months and days from a to b."""
    n = (b.year - a.year) * 12 + b.month - a.month
    if later(a, n) > b:
        n -= 1
    return n // 12, n % 12, (b - later(a, n)).days


def apart_text(a, b, de, dative=False):
    y, m, d = apart(a, b); return joined([many(y, 'year', de, dative) if y else '', many(m, 'month', de, dative) if m else '', many(d, 'day', de, dative) if d else ''], de)


def weeks_text(n, de):
    """106 days are 15 weeks and 1 day; nothing below a week."""
    w, d = divmod(n, 7); return '' if not w else joined([many(w, 'week', de), many(d, 'day', de) if d else ''], de)


def ordinal(w):
    """'dritte' or 'twenty-first' as 3 and 21. None when it is none."""
    if w in _ODD:
        return _ODD[w]
    m = re.fullmatch(r'(twenty|thirty)[ -](\w+)', w)
    if m and m[2] in _ODD or m and ordinal(m[2]):
        return {'twenty': 20, 'thirty': 30}[m[1]] + ordinal(m[2])
    m = re.fullmatch(r'(\w+)th', w)
    if m and re.fullmatch(_WORD[False], m[1]):
        return numbers.english_words(m[1])
    m = re.fullmatch(r'(\w+?)s?te[nrs]?', w); return _ODD.get(m[1]) or numbers.german_words(m[1]) if m else None


def _full(y, today):
    """'87' is 1987, '26' is 2026: the nearest year that is not more than ten years ahead."""
    n = int(y) if y else 0; return None if not y else n if len(y) == 4 else n + today.year // 100 * 100 - (100 if n > today.year % 100 + 10 else 0)


def _in_year(m, d, y, today, way):
    if y is not None:
        return safe(y, m, d)
    here = safe(today.year, m, d) or (safe(today.year + (4 - today.year % 4) % 4, m, d) if (m, d) == (2, 29) else None)
    if not here:
        return None
    if way > 0 and here < today:
        return safe(here.year + 1, m, d) or safe(here.year + 4, m, d)
    if way < 0 and here > today:
        return safe(here.year - 1, m, d) or safe(here.year - 4, m, d)
    return here


def days_of(s, q, way=0):
    """The days a phrase can mean as [(date, name or '')], the likely one first; [] when it means none.
    way: 1 the next such day, -1 the last one, 0 this year's (feasts that are long over: the next one)."""
    s = re.sub(r'^(?:the |de[mnrs] |am |zum |vom |zur |zu |an |on |die |das )+', '', s.strip(' ,')); today = q.today
    if s in _NEAR:
        return [(today + calendar.DAY * _NEAR[s], '')]
    s = re.sub(r'^%s,? (?:the |de[mnr] )?(?=\d|%s \d)' % (WEEKDAY, MONTH), '', s)
    m = re.fullmatch(r'(\d{4})-(\d\d?)-(\d\d?)', s)
    if m:
        return [(x, '') for x in [safe(int(m[1]), int(m[2]), int(m[3]))] if x]
    m = re.fullmatch(r'(\d{1,2})([./-]) ?(\d{1,2})(?:\.|[./-] ?(\d{4}|\d\d))?', s)
    if m:
        a, b, y = int(m[1]), int(m[3]), _full(m[4], today)
        if m[2] == '-' and y is None or a > 12 and b > 12:
            return []
        orders = [(b, a)] if m[2] == '.' or q.de else [(a, b), (b, a)] if a != b else [(a, b)]           # 3/4/2026 has two meanings in English
        return [(x, '') for x in [_in_year(mo, d, y, today, way) for mo, d in orders if mo <= 12] if x]
    day = r"(\d{1,2}|[a-zäöüß]+(?:-[a-z]+)?)(?:st|nd|rd|th|\.)?"; m = re.fullmatch(day + r'(?: of)? ?(%s)\.?(?:,? (\d{4}))?' % MONTH, s); parts = m and (m[1], m[2], m[3])
    if not m:
        m = re.fullmatch(r'(%s)\.? (?:the )?%s(?:,? (\d{4}))?' % (MONTH, day), s); parts = m and (m[2], m[1], m[3])
    if parts:
        d = int(parts[0]) if parts[0].isdigit() else ordinal(parts[0]) or ordinal(m[0].split()[0 if parts[0] != m[1] or m[1] not in MONTHS else 1].rstrip('.,')); x = d and _in_year(MONTHS[parts[1]], d, int(parts[2]) if parts[2] else None, today, way)
        return [(x, '')] if x else []
    m = re.fullmatch(r'(\d{1,2})(?:st|nd|rd|th|\.)', s)
    if m:                                                                                                # "the 24th"
        d = int(m[1]); steps = range(0, 4) if way >= 0 else range(0, -4, -1); found = [x for x in (safe(*divmod_month(today, i), d) for i in steps) if x and (x >= today if way >= 0 else x <= today)]
        return [(found[0], '')] if found else []
    m = re.fullmatch(r'(?:(next|this|last|coming|following|nächste[nrm]?|kommende[nrm]?|letzte[nrm]?|diese[nrm]?) )?(%s)' % WEEKDAY, s)
    if m:
        ahead = (WEEKDAYS[m[2]] - today.weekday()) % 7
        if way < 0 or (m[1] or '').startswith(('last', 'letzt')):
            return [(today - calendar.DAY * ((today.weekday() - WEEKDAYS[m[2]]) % 7 or 7), '')]
        return [(today + calendar.DAY * (ahead or (7 if m[1] and m[1] not in ('this',) and not m[1].startswith('diese') else 0)), '')]
    if s in ('weekend', 'wochenende', 'nächsten wochenende', 'nächste wochenende', 'next weekend'):
        return [(today + calendar.DAY * max(0, 5 - today.weekday()), '')]
    m = re.fullmatch(r"(end|start|beginning) of (?:the |this |(next ))?(year|month)|(year|month)(?:'s)? end|(jahresende|monatsende|jahreswechsel)|(?:ende|anfang) (?:des|dieses|vom) (jahr|monat)e?s?", s)
    if m:
        year = 'year' in s or 'jahr' in s; ahead = 1 if m[2] else 0
        if m[1] in ('start', 'beginning') or s.startswith('anfang'):
            return [(dt.date(today.year + ahead, 1, 1) if year else later(today.replace(day=1), ahead), '')]
        return [(dt.date(today.year + ahead, 12, 31) if year else later(today.replace(day=1), ahead + 1) - calendar.DAY, '')]
    m = re.fullmatch(r'(?:next|nächste[nm]?) (?:(year|jahr)|month|monat)', s)
    if m:
        return [(dt.date(today.year + 1, 1, 1) if m[1] else later(today.replace(day=1), 1), '')]
    m = re.fullmatch(r'(%s)(?: (\d{4}))?' % MONTH, s)
    if m:
        x = _in_year(MONTHS[m[1]], 1, int(m[2]) if m[2] else None, today, way or 1); return [(x, '')] if x else []
    m = re.fullmatch(r"(?:next |coming |nächste[ns]? |kommende[ns]? |this year's |dieses jahr )?(.+?)(?:,? (?:in |of |im jahr |im |des jahres )?(\d{4}|this year|next year|last year|dieses jahr|diesem jahr|nächstes jahr|nächsten jahr|letztes jahr|letzten jahr))?", s)
    if m and len(m[1]) > 2:
        y = m[2]; shift = 0 if y and y.startswith(('this', 'diese')) else 1 if y and y.startswith(('next', 'nächst')) else -1 if y and y.startswith(('last', 'letzt')) else None
        found = calendar.feast(m[1], today, today.year + shift if shift is not None else int(y) if y else None, way, q.de)
        if found:
            return [found]
        who = birthday_of(m[1], q)
        if who and who[0]:
            d = who[0]; x = _in_year(d.month, d.day, today.year + shift if shift is not None else int(y) if y else None, today, way or 1); return [(x or safe(today.year, 3, 1), who[1])]
    return []


def divmod_month(d, n):
    y, m = divmod(d.year * 12 + d.month - 1 + n, 12); return y, m + 1


# ---------------------------------------------------------------- birthdays the owner told her
def _whose(who, q):
    """A name or 'my mother' the way the owner wrote it, said back: 'Anna', 'your mother', 'deiner Mutter'."""
    m = re.search(r'(?i)(?<!\w)' + re.escape(who) + r'(?!\w)', q.raw); s = m[0] if m else who; mine = re.match(r'(?i)my |mein', s)
    if not mine:
        return s.title() if s.islower() else s
    return 'your ' + s[3:] if mine[0][1] in 'yY' else re.sub(r'(?i)^m', 'd', s.rpartition(' ')[0]) + ' ' + s.rpartition(' ')[2].capitalize()


def birthday_of(s, q):
    """'my birthday', "anna's birthday", 'geburtstag meiner mutter' as (date of birth or None, how to say it). None when it is no birthday."""
    m = re.fullmatch(r"(?:(my)|(.{2,30}?)(?:'s|s'))(?: next)? (?:birthday|bday|b-day)|(?:the )?birthday of (.{2,30})", s)
    if m:
        who = 'me' if m[1] else m[2] or m[3]; return q.born(who), 'your birthday' if m[1] else _whose(who, q) + "'s birthday"
    m = re.fullmatch(r"(?:(mein(?:em|en)?|meines)|(.{2,30}?)s?['’]?) (?:nächste[nr]? )?geburtstage?s?|geburtstag (von )?(.{2,30})", s)
    if m:
        who = 'ich' if m[1] else m[2] or m[4]; return q.born(who), 'dein Geburtstag' if m[1] else 'der Geburtstag ' + ('' if m[4] and not m[3] and who.startswith('mein') else 'von ') + _whose(who, q)
    return None


# ---------------------------------------------------------------- the way in
_GREET = re.compile(r"^(?:(?:hey|hi|hello|hallo|ok|okay|moin|guten (?:morgen|tag|abend))[\s,!]+)?(?:gen(?:esis)?\b[\s,:!]*)?")
_LEAD = {
    False: re.compile(r"^(?:please|can you|could you|would you|will you|tell me|show me|do you know|i (?:want|would like|need) to know|i'd like to know|let me know|quick question|so|and|ok|okay|hey|help me|calculate|compute|work out|figure out|find out)\b[\s,:]*"),
    True: re.compile(r"^(?:bitte|kannst du|könntest du|würdest du|sag(?: mir)?(?: mal)?|sagen|verrate mir|zeig mir|weißt du|ich (?:möchte|will|würde gerne?) wissen|mich interessiert|und|ok|okay|also|mir|mal|berechne|rechne(?: mir)? aus|errechne|finde heraus)\b[\s,:]*")}
_FILLER = {False: re.compile(r"\s(?:please|exactly|actually|currently|for me|roughly|approximately|thanks|thank you)(?=[\s,]|$)"),
           True: re.compile(r"\s(?:bitte|denn|eigentlich|genau|nochmal|noch mal|ungefähr|circa|ca\.|etwa|überhaupt|aktuell|danke|so ungefähr)(?=[\s,]|$)")}


def bare(text, de):
    """The question without greeting, politeness and end signs, in small letters."""
    t = ' '.join(text.replace('’', "'").replace('−', '-').replace('\u00a0', ' ').replace('\u202f', ' ').split()).lower(); t = _GREET.sub('', t, 1)
    if not de:
        t = re.sub(r"\b(what|when|where|who|how|it|that|there)'s\b", r'\1 is', t)
    while True:
        s = _LEAD[de].sub('', t, 1)
        if s == t:
            break
        t = s
    t = re.sub(r'\s+,', ',', _FILLER[de].sub('', ' ' + t).strip())
    return t.rstrip(' ?!') if re.search(r'(?:\d|mwst|ust|std|inkl|\bp\.? ?a|[ap]\.m)\.[ ?!]*$', t) else t.rstrip(' ?!.,:')


_loaded = []


def _load():
    if not _loaded:             # not "are there rules": another module may have brought in one of these files alone
        import native_exactdays, native_exactunits, native_exactmoney, native_exactsums, native_exactwords      # noqa: F401 (each one adds its rules)
        _loaded.append(True)


def reply(text, german=False, now=None, born=None):
    """{'answer', 'origin'} for a question that is understood word for word, otherwise None.
    @param german the language of the app: it decides when the question itself does not
    @param born what the owner told: 'me', 'my mother', 'anna' -> date of birth (year 1 when only the day is known) or None"""
    if not isinstance(text, str) or len(text) < 3:
        return None
    _load(); import native_exactwords as words
    now = now or dt.datetime.now(); r = words.letters(text, now) or words.tool(text, german, now)
    if r:
        return {'answer': r, 'origin': ORIGIN}
    if len(text) > MOST or text.count('\n') > 3 or '://' in text:
        return None
    first = numbers.is_german(text, german)
    for de in (first, not first):
        t = bare(text, de); q = Ask(text, now, de, born)
        for x in RULES[de]:
            for m in x.match(t):
                try:
                    r = x.run(m, q)
                except (ArithmeticError, ValueError):       # a number no calendar and no table holds: the model may answer
                    if STRICT:
                        raise
                    r = None
                if r:
                    return {'answer': (r[0].upper() if r[0] < '\x7f' or r[0] in 'äöü' else r[0]) + r[1:], 'origin': ORIGIN}
    return None
