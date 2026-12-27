"""Update 78: numbers, days, times, amounts and account numbers of a document, comparable no matter how they are written.

"1.049,01 €", "1,049.01 EUR" and "1049,01 Euro" are the same amount, "15.03.2027", "15. März 2027" and "March 15, 2027" the same day. A small model
makes numbers up, and nothing in a letter matters more than its numbers: whatever she writes about a document is held against the numbers that stand in it.
"""
import re

import native_ears as ears

_NAMES = {'januar': 1, 'jänner': 1, 'january': 1, 'jan': 1, 'februar': 2, 'feber': 2, 'february': 2, 'feb': 2, 'märz': 3, 'maerz': 3, 'march': 3, 'mär': 3, 'mrz': 3, 'mar': 3, 'april': 4, 'apr': 4, 'mai': 5, 'may': 5, 'juni': 6, 'june': 6, 'jun': 6,
          'juli': 7, 'july': 7, 'jul': 7, 'august': 8, 'aug': 8, 'september': 9, 'sept': 9, 'sep': 9, 'oktober': 10, 'october': 10, 'okt': 10, 'oct': 10, 'november': 11, 'nov': 11, 'dezember': 12, 'december': 12, 'dez': 12, 'dec': 12}
MONTHS_DE = 'Januar Februar März April Mai Juni Juli August September Oktober November Dezember'.split()
MONTHS_EN = 'January February March April May June July August September October November December'.split()
_M = r'(?:' + '|'.join(sorted({n.capitalize() for n in _NAMES} | {n.upper() for n in _NAMES}, key=len, reverse=True)) + r')\b\.?'
_GAP = r'[ \u00a0\u202f]'
_ISO = re.compile(r'(?<!\d)(\d{4})-(\d{2})-(\d{2})(?!\d)')
_SPAN = re.compile(r'(?<![\d.,])(\d{1,2})\.' + _GAP + r'?(?:bis(?:\s+zum)?|und|oder|[-–—/])' + _GAP + r'*(\d{1,2})\.' + _GAP + r'*(?:(' + _M + r')|(\d{1,2})\.)(?:' + _GAP + r'?(\d{4}|\d{2})(?![\d.,]))?')
_NAMED = re.compile(r'(?<![\d.,])(\d{1,2})(?:\.|st|nd|rd|th)?' + _GAP + r'*(?:of' + _GAP + r')?(' + _M + r'),?(?:' + _GAP + r'(\d{4})(?!\d))?')
_FIRST = re.compile(r'(' + _M + r')' + _GAP + r'(\d{1,2})(?:st|nd|rd|th)?(?![\d.,]\d|\d)(?:,?' + _GAP + r'(\d{4})(?!\d))?')
_PLAIN = re.compile(r'(?<![\d.,/-])(\d{1,2})\.' + _GAP + r'?(\d{1,2})\.(?:' + _GAP + r'?(\d{4}|\d{2})(?![\d,]|\.\d))?(?!\d)')
_SLASH = re.compile(r'(?<![\d/])(\d{1,2})/(\d{1,2})/(\d{4}|\d{2})(?![\d/])')
_MONTH = re.compile(r'(' + _M + r')' + _GAP + r'(\d{4})(?!\d)|(?<![\d./])(0?[1-9]|1[0-2])/(\d{4})(?![\d/])')
_TIME = re.compile(r'(?<![\d.,:])(\d{1,2})(?:[:.](\d{2}))?' + _GAP + r'*(?:(Uhr)\b|([ap])\.?m\b\.?)|(?<![\d.,:])(\d{1,2}):(\d{2})(?::\d{2})?(?![\d:])', re.I)
_FROM = re.compile(r'(?<![\d.,:])([01]?\d|2[0-4])(?:[:.]([0-5]\d))?' + _GAP + r'*(?:Uhr' + _GAP + r')?(?:bis|und|to|and|[-–])' + _GAP + r'*\d{1,2}(?:[:.]\d{2})?' + _GAP + r'*(?:Uhr|[ap]\.?m)', re.I)
_IBAN = re.compile(r'\b([A-Z]{2}\d{2}(?:' + _GAP + r'?[0-9A-Z]{4}){2,7}(?:' + _GAP + r'?[0-9A-Z]{1,3})?)\b')
_CODE = re.compile(r'(?<![\d.,])\d(?:' + _GAP + r'?[-–/.]?' + _GAP + r'?\d)+')
_NUMBER = re.compile(r"\d{1,3}(?:[.,'’\u00a0\u202f ]\d{3})+(?:[.,]\d+)?(?![\d])|\d+(?:[.,]\d+)*")
_UNIT = {}
for _one, _all in {'€': '€ eur euro euros', 'ct': 'ct cent cents', '$': '$ usd dollar dollars', '£': '£ gbp pound pounds', 'chf': 'chf franken sfr', '%': '% prozent percent', 'kwh': 'kwh kilowattstunde kilowattstunden', 'm²': 'm² m2 qm quadratmeter quadratmetern',
                   'm³': 'm³ m3 kubikmeter', 'kg': 'kg kilo kilogramm kilograms', 'g': 'g gramm grams', 'km': 'km kilometer kilometern', 'm': 'm meter metern metre metres', 'cm': 'cm zentimeter zentimetern centimetres', 'mm': 'mm millimeter millimetern',
                   'l': 'l liter litern litres', 'ml': 'ml milliliter', 'min': 'min minute minuten minutes', 's': 's sek sekunde sekunden second seconds', 'std': 'std stunde stunden hour hours', 'tag': 'tag tage tagen tages day days',
                   'woche': 'woche wochen week weeks', 'monat': 'monat monate monaten monats month months', 'jahr': 'jahr jahre jahren jahres year years', 'w': 'w watt', 'v': 'v volt', 'a': 'ampere', 'bar': 'bar', 'db': 'db dezibel'}.items():
    for _w in _all.split():
        _UNIT[_w] = _one
_AFTER = re.compile(r'[ \u00a0\u202f]*(€|\$|£|%|[^\W\d_]+[²³]?|m[23]\b)')
_BEFORE = re.compile(r'(€|\$|£|\bEUR|\bCHF|\bUSD|\bGBP)[ \u00a0\u202f]*[-−–]?$')
_CURRENCY = ('€', '$', '£', 'chf')


def _year(raw):
    return None if not raw else int(raw) if len(raw) == 4 else 2000 + int(raw) if int(raw) < 70 else 1900 + int(raw)


def _day(y, m, d):
    """A real day as (year or None, month, day), otherwise None."""
    return (y, m, d) if 1 <= m <= 12 and 1 <= d <= (31, 29, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)[m - 1] and (y is None or 1000 <= y <= 2999) else None


def _month(name):
    return _NAMES[name.rstrip('.').casefold()]


def dates(text):
    """[(start, end, (year or None, month, day or None))] of the days in a text, in their order. "vom 7. bis 11. Juni 2027" are two days."""
    found = []
    for pattern, make in ((_ISO, lambda m: [(int(m[1]), int(m[2]), int(m[3]))]),
                          (_SPAN, lambda m: [(_year(m[5]), _month(m[3]) if m[3] else int(m[4]), int(d)) for d in (m[1], m[2])]),
                          (_NAMED, lambda m: [(_year(m[3]), _month(m[2]), int(m[1]))]),
                          (_FIRST, lambda m: [(_year(m[3]), _month(m[1]), int(m[2]))]),
                          (_PLAIN, lambda m: [(_year(m[3]), int(m[2]), int(m[1]))]),
                          (_SLASH, lambda m: [(_year(m[3]), int(m[2]), int(m[1])), (_year(m[3]), int(m[1]), int(m[2]))])):
        for m in pattern.finditer(text):
            if any(a < m.end() and m.start() < b for a, b, _ in found):
                continue
            days = [d for d in (_day(*x) for x in make(m)) if d]
            found += [(m.start(), m.end(), d) for d in dict.fromkeys(days)]
    for m in _MONTH.finditer(text):
        if not any(a < m.end() and m.start() < b for a, b, _ in found):
            found.append((m.start(), m.end(), (int(m[2] or m[4]), _month(m[1]) if m[1] else int(m[3]), None)))
    return sorted(found, key=lambda f: (f[0], f[2][1], f[2][2] or 0))


def day_name(day, german):
    """(2027, 3, 15) as the owner reads it."""
    y, m, d = day
    if german:
        return ('%d. ' % d if d else '') + MONTHS_DE[m - 1] + (' %d' % y if y else '')
    return ('%d ' % d if d else '') + MONTHS_EN[m - 1] + (' %d' % y if y else '')


def values(raw):
    """What a figure can mean: "1.049,01" is 1049.01, "1.500" is 1500 or 1.5."""
    raw = re.sub("['’\u00a0\u202f ]", '\u00a0', raw)
    out = []
    if re.fullmatch(r'\d+', raw):
        return [float(raw)]
    if re.fullmatch(r'\d{1,3}(?:[.\u00a0]\d{3})+(?:,\d+)?|\d+,\d+', raw):
        out.append(float(re.sub('[.\u00a0]', '', raw).replace(',', '.')))
    if re.fullmatch(r'\d{1,3}(?:[,\u00a0]\d{3})+(?:\.\d+)?|\d+\.\d+', raw):
        out.append(float(re.sub('[,\u00a0]', '', raw)))
    return list(dict.fromkeys(out))


def _unit(text, start, end):
    """What stands behind a figure (or before it, "EUR 12,50"): the kind of thing it counts, '' for an unknown word or nothing."""
    m = _AFTER.match(text, end)
    if m and _UNIT.get(m[1].casefold()):
        return _UNIT[m[1].casefold()]
    m = _BEFORE.search(text[max(0, start - 6):start])
    return _UNIT[m[1].casefold()] if m else ''


def _tag(value):
    return 'n%g' % value if value < 100000 else 'n%.2f' % value


_FULL_STOP = re.compile(r'(\d{1,2}\.\d{1,2})\.')


def marks(text):
    """The numbers of a text one after the other: (start, end, options, unit). An option is a set of tags; when all tags of one option are known, the number is."""
    out, taken = [], [False] * len(text)

    def add(a, b, options, unit=''):
        if not any(taken[a:b]):
            out.append((a, b, options, unit))
            taken[a:b] = [True] * (b - a)
    for m in _IBAN.finditer(text):
        if len(re.sub(r'\W', '', m[1])) >= 15:
            add(m.start(), m.end(), [{'c' + re.sub(r'\W', '', m[1])[2:]}])
    days = {}
    for a, b, (y, m, d) in dates(text):
        tags = {'d%d.%d.' % (d, m)} if d else set()
        if y:
            tags.add('d%d.%d.%d' % (d, m, y) if d else 'm%d.%d' % (m, y))
        days.setdefault((a, b), []).append(tags)
    for (a, b), each in days.items():
        both = _FULL_STOP.fullmatch(text[a:b])           # "is 14.8." at the end of a sentence: the 14th of August, or 14.8 and a full stop
        add(a, b, (each if '/' in text[a:b] and len(each) == 2 else [set().union(*each)]) + ([{_tag(float(both[1]))}] if both else []))
    for m in _TIME.finditer(text):
        h, mm = int(m[1] or m[5]), int(m[2] or m[6] or 0)
        h += 12 if (m[4] or '').casefold() == 'p' and h < 12 else 0
        if h <= 24 and mm < 60:
            add(m.start(), m.end(), [{'t%d:%02d' % (h, mm)}])
    for m in _CODE.finditer(text):
        digits = re.sub(r'\D', '', m.group())
        if len(digits) >= 7 and not re.fullmatch(r"\d{1,3}(?:([.,'’\u00a0\u202f ])\d{3})(?:\1\d{3})*(?:[.,]\d+)?|\d+[.,]\d+", m.group()):
            add(m.start(), m.end(), [{'c' + digits}])
    for m in _NUMBER.finditer(text):
        if any(taken[m.start():m.end()]):
            continue
        each = values(m.group())
        unit = _unit(text, m.start(), m.end())
        if each:
            add(m.start(), m.end(), [{_tag(v)} for v in each], unit)
        else:                                            # "3.2.1", "12 345 6"
            for k in re.finditer(r'\d+', m.group()):
                add(m.start() + k.start(), m.start() + k.end(), [{_tag(float(k.group()))}])
    for a, b, v, parts, words in ears._figures(text):
        if words and v is not None:
            add(a, b, [{_tag(v)}], _unit(text, a, b))
    return sorted(out, key=lambda x: x[0])


def without(text):
    """A text without its numbers and their units: "4,0 kg" tells nothing about what weighs so much. "HbA1c" and "E18" are names and stay."""
    out, last = [], 0
    for a, b, options, unit in marks(text):
        if a and text[a - 1].isalpha():
            continue
        m = _AFTER.match(text, b) if unit else None
        out.append(text[last:a])
        last = re.compile(r'(?:/[^\W\d_]+)?').match(text, m.end()).end() if m and _UNIT.get(m[1].casefold()) else b      # "14,8 g/dl"
    return ' '.join(out + [text[last:]])


def kinds(text):
    """What the numbers of a text count: {'€', 'kg'}; '' for a number alone, 'd' for a day, 't' for a time, 'c' for a long number such as a telephone number."""
    return {kind(options, unit) for _, _, options, unit in marks(text)}


def kind(options, unit):
    signs = {t[0] for tags in options for t in tags}
    return unit or ('' if 'n' in signs else 'd' if signs & {'d', 'm'} else min(signs, default=''))


_BOUND = r'\s*(?:(?:am|zum|zu|den|dem|einschließlich|bis|von|on|by|the|of)\s+)*(?:(?:(?:Mon|Diens|Donners|Frei|Sams|Sonn)tag|Mittwoch|(?:Mon|Tues|Wednes|Thurs|Fri|Satur|Sun)day),?\s+(?:(?:den|dem|the)\s+)?)?(?:€|EUR|£|\$)?\s*$'
_LEAST = re.compile(r'(?i)\b(?:ab|frühestens|erst|nicht\s+vor|seit|mindestens|wenigstens|mehr\s+als|from|since|not\s+before|no(?:t)?\s+earlier\s+than|(?:at\s+the\s+)?earliest|at\s+least|more\s+than|minimum)' + _BOUND)
_MOST = re.compile(r'(?i)\b(?:bis|spätestens|höchstens|maximal|innerhalb|binnen|vor|nicht\s+mehr\s+als|weniger\s+als|by|until|till|before|within|no(?:t)?\s+later\s+than|(?:at\s+the\s+)?latest|at\s+most|up\s+to|no(?:t)?\s+more\s+than|less\s+than|maximum)' + _BOUND)


def side(text, at):
    """-1 when "at the earliest", "at least" or "from" stands before the number that begins here, 1 for "at the latest", "at most" or "until", otherwise 0."""
    before = text[max(0, at - 60):at]
    return -1 if _LEAST.search(before) else 1 if _MOST.search(before) else 0


class Known:
    """The numbers that stand in a text."""

    def __init__(self, text=''):
        self.tags, self.codes, self.units = set(), '', {}
        self.add(text)

    def add(self, text):
        codes = []
        for a, b, options, unit in marks(text):
            for tags in options:
                self.tags |= tags
                for t in tags:
                    if t[0] == 'c':
                        codes.append(t[1:])
                    if t[0] == 'n':
                        self.units.setdefault(t, set()).add(unit)
                    if t[0] in 'dm':                     # "am 15.", "im Jahr 2027", "im März 2027"
                        *day, month, year = t[1:].split('.')
                        self._part(x for x in (*day, year) if x)
                        self.tags |= {'m%s.%s' % (month, year)} if year else set()
                    if t[0] == 't':
                        self._part(str(int(x)) for x in t[1:].split(':'))
        for m in _FROM.finditer(text):                   # "von 8 bis 18 Uhr": eight o'clock is a time as well
            self.tags.add('t%d:%02d' % (int(m[1]), int(m[2] or 0)))
        for m in re.finditer(r'\d(?:[ \u00a0\u202f./–-]{0,3}\d)+', text):
            digits = re.sub(r'\D', '', m.group())
            if len(digits) >= 5:
                codes.append(digits)
        if codes:
            self.codes += '|' + '|'.join(codes)
        return self

    def _part(self, figures):
        """The figures of a day or a time: "am 12. März" knows a twelfth, but no 12 days and no 12 euros."""
        for x in figures:
            self.tags.add('n' + x)
            self.units.setdefault('n' + x, set()).add('day')

    def has(self, options, unit=''):
        """Does this number stand in the text, and with this unit when a unit stands behind it there?"""
        for tags in options:
            if all(t in self.tags or t[0] == 'c' and t[1:] in self.codes for t in tags):
                there = set().union(*(self.units.get(t, {''}) for t in tags)) if unit else {''}
                if not unit or '' in there or unit in there:
                    return True
        return False


def strange(text, known):
    """The first number of a text that does not stand in the document, or ''. "Zwei Personen" may be counted, "ein" is no number."""
    for a, b, options, unit in marks(text):
        raw = text[a:b]
        if not re.search(r'\d', raw):
            v = max((float(t[1:]) for tags in options for t in tags), default=0)
            if v < 3:
                continue
        if not known.has(options, unit):
            return raw
    return ''


def amounts(text):
    """[(start, end, value, currency)] of the sums of money in a text."""
    out = []
    for a, b, options, unit in marks(text):
        if unit in _CURRENCY and options and len(options[0]) == 1:
            tag = next(iter(options[0]))
            if tag[0] == 'n':
                before = re.search(r'[-−–]\s*$', text[max(0, a - 2):a])
                out.append((a, b, float(tag[1:]) * (-1 if before else 1), unit))
    return out


def ibans(text):
    """[(start, end, the number without gaps, does its check number fit?)]"""
    out = []
    for m in _IBAN.finditer(text):
        raw = re.sub(r'\W', '', m[1])
        if 15 <= len(raw) <= 34 and raw[:2].isalpha() and len(re.findall(r'\d', raw)) >= 12:
            out.append((m.start(), m.end(), raw, int(''.join(str(int(c, 36)) for c in raw[4:] + raw[:4])) % 97 == 1))
    return out
