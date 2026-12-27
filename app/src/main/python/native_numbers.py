"""Update 78: numbers as people write and say them, and plain calculations in their own words. Exact fractions; no model, no eval, no network.

German writes 1.234,50 and English 1,234.50. One place decides which sign means what: for the calculator, for tables and sheets and for the check of her answers.
What the writing of a number proves counts first (12,5 or 1.234.567), then the numbers beside it, then the language. When 1.500 still has two meanings, both results are said.
"""
import re
from decimal import Decimal, localcontext
from fractions import Fraction

_SPACE = ' \u00a0\u202f'                       # 1 500 000 is written with spaces in both languages
NUMBER = r'(?:\d{1,3}(?:[%s]\d{3})+(?!\d)(?:[.,]\d+)?|\d+(?:[.,]\d+)*)' % _SPACE
_OTHER = {'.': ',', ',': '.'}


# ---------------------------------------------------------------- reading and writing
def sign(number):
    """What the writing of one number proves about its decimal sign: '.' or ','. '' when it has none, '?' when 1.500 can mean both, None when it is no number (24.12.2026)."""
    spaces = any(c in _SPACE for c in number); number = re.sub('[%s]' % _SPACE, '', number).lstrip('+-−'); last = max(number.rfind('.'), number.rfind(','))
    if last < 0:
        return ''
    mark, head = number[last], number[:last]; other = _OTHER[mark]
    if mark in head:                                # 1.234.567: a sign that stands several times puts digits into groups
        return other if _grouped(number, mark) else None
    if other in head:                               # 1.234,50
        return mark if _grouped(head, other) else None
    return '?' if _grouped(number, mark) and not spaces else mark


def _grouped(text, mark):
    return re.fullmatch(r'[1-9]\d{0,2}(?:%s\d{3})+' % re.escape(mark), text) is not None


def decimal_sign(numbers, german):
    """The decimal sign of numbers that stand together, and True when their writing proves it. (None, False) when one of them is no number."""
    signs = [sign(n) for n in numbers]; clear = {s for s in signs if s in ('.', ',')}
    if None in signs:
        return None, False
    if len(clear) == 1:
        return clear.pop(), True
    return ',' if german else '.', '?' not in signs


def machine(number, mark):
    """One number in the way of a machine: 1234.5. Its own writing counts more than the sign of the others."""
    own = sign(number); own = own if own in ('.', ',') else mark
    return re.sub('[%s%s]' % (_SPACE, re.escape(_OTHER[own])), '', number).replace(',', '.').replace('−', '-')


def write(v, german, most=12):
    """A value in the way of the language, and whether that is exact: ('1.234,5', True)."""
    v = Fraction(v); big = abs(v.numerator) // v.denominator; rest = v.denominator; places = 0
    while rest % 2 == 0 or rest % 5 == 0:
        rest //= 10 if rest % 10 == 0 else 2 if rest % 2 == 0 else 5; places += 1
    exact = rest == 1 and places <= most and big < 10 ** 40
    if exact:
        digits = str(abs(v.numerator) * 10 ** places // v.denominator).zfill(places + 1); whole, tail = digits[:len(digits) - places], digits[len(digits) - places:]
    else:
        with localcontext() as c:
            c.prec = max(most, len(str(big)) + 2) if big < 10 ** 21 else most; near = Decimal(abs(v.numerator)) / Decimal(v.denominator); power = near.adjusted()
            if power >= 21 or power < -9:          # too long to read: 1,07 × 10^301
                text = format(near.scaleb(-power).normalize(), 'f')
                return ('−' if v < 0 else '') + (text.replace('.', ',') if german else text) + ' × 10^' + str(power).replace('-', '−'), False
            whole, _, tail = format(near, 'f').partition('.')
    return ('−' if v < 0 else '') + _groups(whole, german) + ((',' if german else '.') + tail.rstrip('0') if tail.rstrip('0') else ''), exact


def _groups(digits, german):
    return re.sub(r'(?<=\d)(?=(?:\d{3})+$)', '.' if german else ',', digits) if len(digits) > 4 else digits


# ---------------------------------------------------------------- numbers in words: zweihundertfünfzig, two hundred and fifty
_DE = {w: i for i, w in enumerate('null eins zwei drei vier fünf sechs sieben acht neun zehn elf zwölf dreizehn vierzehn fünfzehn sechzehn siebzehn achtzehn neunzehn'.split())}
_DE.update(ein=1, eine=1, zwo=2); _DE_TENS = {w: i * 10 for i, w in enumerate('zwanzig dreißig vierzig fünfzig sechzig siebzig achtzig neunzig'.split(), 2)}; _DE_TENS['dreissig'] = 30
_EN = {w: i for i, w in enumerate('zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen'.split())}
_EN_TENS = {w: i * 10 for i, w in enumerate('twenty thirty forty fifty sixty seventy eighty ninety'.split(), 2)}
_BELOW = r'(?:(?:%s)(?:[ -](?:%s))?|%s)' % ('|'.join(_EN_TENS), '|'.join(list(_EN)[1:10]), '|'.join(sorted(_EN, key=len, reverse=True)))
_HUNDREDS = r'(?:(?:a|%s) hundred(?: (?:and )?%s)?|%s)' % (_BELOW, _BELOW, _BELOW)
_ENGLISH = r'(?:(?:a|%s) thousand(?:,? (?:and )?%s)?|%s)(?![\w-])' % (_HUNDREDS, _HUNDREDS, _HUNDREDS)


def german_words(word):
    """'zweihundertfünfzig' is 250. None when it is no number."""
    if word in _DE:
        return _DE[word]
    if word in _DE_TENS:
        return _DE_TENS[word]
    for name, n, most in (('tausend', 1000, 1000), ('hundert', 100, 20)):
        a, found, b = word.partition(name)
        if found:
            a = german_words(a) if a else 1; b = german_words(b[3:] if b.startswith('und') and len(b) > 3 else b) if b else 0
            return a * n + b if a and a < most and b is not None and b < n else None
    a, found, b = word.partition('und')
    return _DE_TENS[b] + _DE[a] if found and b in _DE_TENS and a != 'eins' and 0 < _DE.get(a, 0) < 10 else None


def english_words(text):
    text = re.sub(r'\band\b|[-,]', ' ', text)
    for name, n in (('thousand', 1000), ('hundred', 100)):
        a, found, b = text.partition(name)
        if found:
            return english_words(a) * n + (english_words(b) if b.strip() else 0)
    return sum(_EN[w] if w in _EN else _EN_TENS[w] if w in _EN_TENS else 1 for w in text.split())


# ---------------------------------------------------------------- calculating in words
# What a word means, and whether it is a German (1) or an English one (0). The longer way to say it stands first.
_WORDS = (
    ('∛', 1, r'(?:die |der )?(?:dritte[n]? wurzel|kubikwurzel) (?:aus|von)'), ('∛', 0, r'(?:the )?(?:cube|cubic|third) root of'),
    ('√', 1, r'(?:die |der )?(?:quadrat)?wurzel (?:aus|von)'), ('√', 0, r'(?:the )?(?:square )?root of'),
    ('²', 1, r'(?:im|zum) quadrat'), ('²', 0, r'squared'), ('³', 0, r'cubed'),
    ('^', 1, r'hoch'), ('^', 0, r'(?:raised )?to the power of'),
    ('*', 1, r'mal|multipliziert mit'), ('*', 0, r'times|multiplied by'), ('*', None, r'x'),
    ('/', 1, r'(?:geteilt |dividiert )?durch'), ('/', 0, r'divided by'),
    ('+', None, r'plus'), ('-', None, r'minus'),
    ('%', 1, r'prozent'), ('%', 0, r'per ?cent'),
    ('of', 1, r'von(?: den| der)?'), ('of', 0, r'of(?: the)?'))
_SIGNS = {'**': '^', '^': '^', '²': '²', '³': '³', '*': '*', '×': '*', '·': '*', '⋅': '*', '/': '/', '÷': '/', ':': '/', '+': '+', '-': '-', '−': '-', '%': '%', '(': '(', ')': ')'}
# Things that are counted or measured. They only go along: the same one everywhere, and the result has it when it follows from the calculation.
_UNIT = (r'euros?|eur|dollars?|usd|pfund|pounds?|franken|chf|cents?|ct|kilogramm|kilos?|kg|gramm|grams?|mg|g|tonnen?|tons?|t|kilometern?|kilometers?|km|zentimetern?|centimeters?|cm|millimetern?|mm|metern?|meters?|metres?|miles?|m|'
         r'millilitern?|ml|litern?|liters?|litres?|l|stunden?|hours?|h|minuten?|minutes?|min|sekunden?|seconds?|s|tagen?|tage?|days?|wochen?|weeks?|monaten?|monate?|months?|jahren?|jahre?|years?|kwh|watt|w|gb|mb|grad|degrees|°c|punkte|points|stück|personen|people|leute')
_MONEY = {'€': '€', 'euro': '€', 'euros': '€', 'eur': '€', '$': '$', 'dollar': '$', 'dollars': '$', 'usd': '$', '£': '£', 'pfund': '£', 'pound': '£', 'pounds': '£', 'franken': 'chf', 'chf': 'chf'}
_TOKEN = re.compile(r'\s*(?:(?P<n>%s)|(?P<s>\*\*|[-−+*×·⋅/÷:^²³%%()])|%s|(?P<e>%s)|(?P<u>[€$£]|(?:%s)(?!\w))|(?P<z>[a-zäöüß]+))'
                    % (NUMBER, '|'.join(r'(?P<w%d>(?:%s)(?!\w))' % (i, w[2]) for i, w in enumerate(_WORDS)), _ENGLISH, _UNIT), re.I)
# The words around a calculation. Whatever else stands there makes it an ordinary sentence, and that is none of this module's business.
_BEFORE = re.compile(
    r'(?:(?:hey |hallo |hi )?gen(?:esis)?\b[\s,:]*)?(?:(?:bitte|please|und|and|kannst du|könntest du|can you|could you|sag|sag mal|tell|mir|me|weißt du,?|schnell)\s+)*'
    r'(?:(?P<de>(?:was|wie ?viel)(?: ist| sind| ergibt| ergeben| macht| machen| gibt)(?: denn| das ergebnis von)?|wie hoch (?:ist|sind)|berechne(?: bitte)?(?: mal)?|(?:aus)?rechnen?(?: bitte)?(?: mal)?(?: aus)?(?: bitte)?|das ergebnis von)\b'
    r"|(?P<en>(?:what['’]?s|what is|what are|how much is|how much are|calculate|compute|work out)(?: the (?:result|value) of)?)\b)?[\s:,]*", re.I)
_AFTER = re.compile(r'(?:[\s,=]*\b(?:ist gleich|ist|sind|ergibt|macht|gleich|aus|ausrechnen|bitte|is|equals|please))*[\s=?!.]*$', re.I)
_ALONE = re.compile(r'\s*(?:\d{4}-\d\d-\d\d|24/7|50/50|(\d+(?:[.,]\d+)?)[-–](\d+(?:[.,]\d+)?)\s*%?)\s*')
_BITS = 4096                                   # the longest number that is still worked with


class _No(Exception):
    """No calculation, or one without a result. The text says why; without a text it is an ordinary sentence."""


def ordinary(text):
    """True for a day, a span and a saying that only look like a calculation when they stand alone: 2026-12-24, 7-8 %, 24/7."""
    m = _ALONE.fullmatch(text)
    return bool(m) and (m[1] is None or float(m[1].replace(',', '.')) < float(m[2].replace(',', '.')))


def _cut(text):
    """The calculation inside a question: its pieces with their meaning; its words are German (True), English (False) or neither (None); the unit it is about; which older calculators know an English question like this ('signs' all, 'words' those of the chat)."""
    if not isinstance(text, str) or not 3 <= len(text) <= 400 or ordinary(text):
        return None
    head = _BEFORE.match(text.strip()); rest = text.strip()[head.end():]; rest = rest[:_AFTER.search(rest).start()]; asked = bool(head['de'] or head['en'])
    old = (head['en'] or 'what is').lower() in ('what is', 'calculate', 'compute'); said = 0; seen = {1} if head['de'] else {0} if head['en'] else set(); out = []; units = []; early = None; at = 0
    while at < len(rest):
        m = _TOKEN.match(rest, at)
        if not m or m.end() == at or len(out) > 60:
            return None
        at = m.end(); word = m.group(0).strip()
        if m['n']:
            out.append(['n', m['n'], early]); early = None
        elif m['e']:
            out.append(['n', str(english_words(m['e'].lower())), early]); early = None; seen.add(0); old = False
        elif m['u']:                               # behind a number, or € before it
            if out and out[-1][0] in ('n', ')') and out[-1][-1] is None:
                out[-1][-1] = word
            elif word in '€$£' and early is None:
                early = word
            else:
                return None
            units.append(word)
        elif m['s']:
            out.append([_SIGNS[m['s']], m['s'], None])
        elif m['z']:                               # zwölf, or dreimal
            low = word.lower(); times = low.endswith('mal'); n = german_words(low[:-3] if times else low)
            if n is None:
                return None
            out.append(['n', str(n), None]); seen.add(1)
            if times:
                out.append(['*', 'mal', None])
        else:
            kind = next(w for i, w in enumerate(_WORDS) if m['w%d' % i]); out.append([kind[0], word, None]); said += 1
            if kind[1] is not None:
                seen.add(kind[1])
            elif kind[2] == 'x' and not asked:
                return None                        # 1920x1080 alone is a size
    kinds = [k for k, _, _ in out]
    if early or not set(kinds) - {'n', '(', ')', '%'} or kinds.count('n') < (1 if set(kinds) & {'√', '∛', '²', '³'} else 2) or len({_same(u) for u in units}) > 1:
        return None
    if any(k == '/' and w == ':' and re.fullmatch(r'\d{1,2}:\d\d', ''.join(x[1] for x in out[max(0, i - 1):i + 2])) for i, (k, w, _) in enumerate(out)):
        return None                                # 12:30 is a time
    if not old or units or set(kinds) - set('n()+-*/%') - {'of'} or any(c in w for k, w, _ in out if k == 'n' for c in _SPACE + ','):
        old = ''
    else:                                          # signs and 1234.5: every calculator; one step in the words of 'What is 3 times 4': those of the bridge
        old = 'signs' if not said else 'words' if head['en'] and kinds.count('n') == 2 and len(set(kinds)) <= 3 and '(' not in kinds else ''
    return out, True if seen == {1} else False if seen == {0} else None, units[-1] if units else '', old


def _same(unit):
    unit = unit.lower(); return _MONEY.get(unit) or (re.sub(r'(?:en|n|e|s)$', '', unit) if len(unit) > 3 else unit)


class _Sum:
    """Works out the pieces: + and − after × and ÷, those after 'hoch' and roots. Every result is exact, or marked as rounded. @param size what one unit counts"""
    def __init__(self, pieces, mark, size=1):
        self.pieces = [(k, Fraction(machine(w, mark)) * (size if u else 1) if k == 'n' else size if u else 1) for k, w, u in pieces]; self.at = 0; self.rough = False

    def result(self):
        v = self.sum(0)
        if self.at != len(self.pieces):
            raise _No('')
        return v

    def next(self, *kinds):
        if self.at < len(self.pieces) and self.pieces[self.at][0] in kinds:
            self.at += 1; return self.pieces[self.at - 1]
        return None

    def keep(self, v):
        if max(v.numerator.bit_length(), v.denominator.bit_length()) > _BITS:
            raise _No('big')
        return v

    def sum(self, depth):
        if depth > 16:
            raise _No('')
        v, _ = self.product(depth)
        while True:
            k = self.next('+', '-')
            if not k:
                return v
            w, share = self.product(depth); w = v * w if share else w      # 200 plus 19 per cent: of what stands before it
            v = self.keep(v + w if k[0] == '+' else v - w)

    def product(self, depth):
        v, share = self.signed(depth)
        while True:
            k = self.next('*', '/')
            if not k:
                return v, share
            w, _ = self.signed(depth); share = False
            if k[0] == '/' and not w:
                raise _No('zero')
            v = self.keep(v * w if k[0] == '*' else v / w)

    def signed(self, depth):
        k = self.next('-', '+'); v, share = self.power(depth); return -v if k and k[0] == '-' else v, share

    def power(self, depth):
        v, share = self.piece(depth)
        while True:
            k = self.next('²', '³')
            if not k:
                break
            v = self.raised(v, Fraction(2 if k[0] == '²' else 3)); share = False
        if self.next('^'):
            if depth > 16:
                raise _No('')
            w, _ = self.signed(depth + 1); return self.raised(v, w), False
        return v, share

    def piece(self, depth):
        k = self.next('n', '(', '√', '∛')
        if not k or depth > 16:
            raise _No('')
        if k[0] in '√∛':
            minus = self.next('-'); w, _ = self.piece(depth + 1); return self.root(-w if minus else w, 2 if k[0] == '√' else 3), False
        if k[0] == 'n':
            v = k[1]
        else:
            v = self.sum(depth + 1); end = self.next(')')
            if not end:
                raise _No('')
            v *= end[1]
        if self.next('%'):
            if self.next('of'):
                w, _ = self.piece(depth + 1); return self.keep(v * w / 100), False
            return v / 100, True
        return v, False

    def raised(self, v, power):
        if not v and power < 0:
            raise _No('zero')
        if power.denominator == 1:
            if abs(power) * max(v.numerator.bit_length(), v.denominator.bit_length()) > _BITS:
                raise _No('big')
            return v ** int(power)
        if v < 0:
            raise _No('real')
        if not v:
            return v
        self.rough = True
        with localcontext() as c:
            c.prec = 60; near = (Decimal(v.numerator) / Decimal(v.denominator)) ** (Decimal(power.numerator) / Decimal(power.denominator))
            if abs(near.adjusted()) > 1200:
                raise _No('big')
            return Fraction(near)

    def root(self, v, n):
        if v < 0 and n == 2:
            raise _No('real')
        a, b = _whole_root(abs(v.numerator), n), _whole_root(v.denominator, n)
        near = Fraction(a, b) if a is not None and b is not None else self.raised(abs(v), Fraction(1, n)); return -near if v < 0 else near


def _whole_root(x, n):
    low, high = 0, 1 << (x.bit_length() // n + 1)
    while low < high:
        middle = (low + high + 1) // 2; low, high = (middle, high) if middle ** n <= x else (low, middle - 1)
    return low if low ** n == x else None


_SHOWN = {'+': (' + ', ' + '), '-': (' − ', ' − '), '*': (' × ', ' × '), '/': (' ÷ ', ' ÷ '), '^': (' to the power of ', ' hoch '), '√': ('square root of ', 'Wurzel aus '), '∛': ('cube root of ', 'dritte Wurzel aus '),
          '²': (' squared', ' im Quadrat'), '³': (' cubed', ' hoch 3'), '%': ('%', ' %'), 'of': (' of ', ' von '), '(': ('(', '('), ')': (')', ')')}
_WHY = {'zero': ('You cannot divide by zero, so this has no result.', 'Durch null kann man nicht teilen, deshalb gibt es hier kein Ergebnis.'),
        'real': ('A negative number has no such root, so this has no result.', 'Aus einer negativen Zahl gibt es diese Wurzel nicht, deshalb gibt es hier kein Ergebnis.'),
        'big': ('The result is too long for an exact calculation.', 'Das Ergebnis ist zu lang für eine genaue Rechnung.')}


def _with(number, unit, german):
    return number if not unit else unit + number if unit in '$£€' and not german else number + (' ' if unit != '°C' or german else '') + unit


def measured(v, unit, german):
    """A value with what stands beside it, and whether that is exact: ('1.234,50 €', True). Money has two places."""
    v = Fraction(v); money = unit.lower() in _MONEY; round_off = money and (v * 100).denominator != 1
    text, exact = write(Fraction(round(v * 100), 100) if round_off else v, german)
    return _with(text + '0' * (money and re.search(r'[.,]\d$', text) is not None), unit, german), exact and not round_off


def _said(pieces, mark, german):
    """The calculation as it was understood."""
    out = ''; before = None
    for k, w, unit in pieces:
        if k == 'n':
            out += _with(write(Fraction(machine(w, mark)), german, 24)[0], unit, german)
        elif k == '-' and before in (None, '(', '+', '-', '*', '/', '^', '√', '∛', 'of'):
            out += '−'                             # a sign, not a step
        else:
            out += _SHOWN[k][german] + (' ' + unit if unit else '')
        before = k
    return ' '.join(out.split())


def _answer(pieces, mark, german, unit):
    """(what is shown, the result alone, its exact value). None when it is no calculation."""
    work = _Sum(pieces, mark)
    try:
        v = work.result()
        if unit:                                   # 3 × 4 € are €, 12 € ÷ 4 € are none, 3 € × 4 € and 5 € + 3 make no sense
            twice = _Sum(pieces, mark, 2).result(); unit = unit if twice == 2 * v and v else '' if twice == v else None
            if unit is None:
                return None
    except _No as no:
        return (_said(pieces, mark, german) + ': ' + _WHY[str(no)][german], None, None) if str(no) else None
    text, exact = measured(v, unit, german); more = ''
    if not exact and not work.rough and unit.lower() not in _MONEY and v.denominator < 10000 and abs(v.numerator) < 10 ** 7:
        more = (' (genau ' if german else ' (exactly ') + ('−' if v < 0 else '') + str(abs(v.numerator)) + '/' + str(v.denominator) + ')'
    return _said(pieces, mark, german) + (' = ' if exact and not work.rough else ' ≈ ') + text + more, text, None if work.rough else v


def _doubt(numbers, german, app, sure):
    """True when a number has two meanings for this owner: 1.500 in German, and both 1.500 and 1,500 in an English question to a German app. 1,500 in German is always one and a half."""
    return not sure and any(sign(n) == '?' and (not german and app or german and '.' in n) for n in numbers)


def _twofold(numbers, mark, german, second):
    """The sentence for a number that can be read in two ways."""
    unclear = next(n for n in numbers if sign(n) == '?' and (not german or '.' in n)); a, b = (write(Fraction(machine(unclear, m)), german, 24)[0] for m in (mark, _OTHER[mark]))
    return ('\nIch habe %s als %s gelesen. Wenn du %s meinst: %s.' if german else '\nI read %s as %s. If you mean %s: %s.') % (unclear, a, b, second)


def calculate(text, german=False):
    """The answer to a calculation in words or signs, in German or English, with its exact value; None for everything else. @param german the language of the app: it decides when the question itself has no words"""
    cut = _cut(text)
    if not cut:
        return None
    pieces, words, unit, old = cut; tongue = german if words is None else words; numbers = [w for k, w, _ in pieces if k == 'n']; mark, sure = decimal_sign(numbers, tongue)
    if mark is None or any(re.match(r'0\d', n) for n in numbers):
        return None                                # 0171 or 01067 is a telephone number or a post code
    first = _answer(pieces, mark, tongue, unit)
    if not first:
        return None
    answer = first[0]
    if first[1] and _doubt(numbers, tongue, german, sure):
        second = _answer(pieces, _OTHER[mark], tongue, unit)
        if second and second[1] and second[1] != first[1]:
            answer += _twofold(numbers, mark, tongue, second[1])
    return {'answer': answer, 'value': first[2], 'german': tongue, 'old': old if not tongue and '\n' not in answer else ''}


ORIGIN = 'Local exact arithmetic'


def reply(text, german=False):
    """For the chat. Plain English questions keep the answers of the older calculators, which stand behind this one."""
    r = calculate(text, german); return {'answer': r['answer'], 'origin': ORIGIN} if r and not r['old'] else None


# ---------------------------------------------------------------- for the older calculators and checks, which know only 1234.5
def is_german(text, default):
    words = set(re.findall(r'[a-zäöüß]+', text.lower())); a, b = (len(words & w) for w in (_GERMAN, _ENGLISH_WORDS)); return default if a == b else a > b


_GERMAN = set('was wie viel ist sind von auf um aus der die das prozent prozentpunkte prozentuale änderung berechne rechne erhöht gesenkt verringert welcher zahl pro dateien elemente einheiten stunde sekunde leistung'.split())
_ENGLISH_WORDS = set('what is are of to by the from percent percentage points change calculate compute increased decreased reduced raised number per files items units hour second performance'.split())


def both(text, german, app, solve):
    """solve(text) with every number as 1234.5, and the answer in the way of the language. When a number can be read in two ways, both results are said. @param app the language of the app is German"""
    numbers = re.findall(NUMBER, text); mark, sure = decimal_sign(numbers, german)
    if not numbers or mark is None:
        return solve(text)
    r = solve(plain(text, mark)); doubt = _doubt(numbers, german, app, sure)
    if not r or not german and not doubt:
        return r
    r = dict(r, answer=dress(r['answer'], german)); s = solve(plain(text, _OTHER[mark])) if doubt else None
    if s and dress(s['answer'], german) != r['answer']:
        r['answer'] += _twofold(numbers, mark, german, dress(s['answer'], german).rpartition(' = ')[2])
    return r


def plain(text, mark):
    """The same text with every number in the way of a machine."""
    return re.sub(NUMBER, lambda m: machine(m.group(0), mark), text)


def dress(text, german):
    """An answer whose numbers are 1234.5, in the way of the language."""
    return re.sub(r'(?<![\d.])(\d+)(?:\.(\d+))?(?![\d.]*\d)', lambda m: _groups(m[1], True) + (',' + m[2] if m[2] else ''), text) if german else text


def wrong(a, op, b, c):
    """None when a op b = c is right in one way to read its numbers (1.500 + 500 = 2.000 and 2,5 × 4 = 10 are right in
    German). Otherwise the right result and the decimal sign it belongs to: the one that the numbers prove, or the one
    whose reading comes nearest to what was written."""
    known, sure = decimal_sign((a, b, c), True); ways = []
    for mark in '.,':
        x, y, z = (Fraction(machine(n, mark)) for n in (a, b, c)); v = x + y if op == '+' else x - y if op in '-−' else x * y
        if v == z:
            return None
        ways.append((sure and mark != known, abs(v - z) / max(abs(v), abs(z)), mark != known, v, mark))
    return min(ways)[3:]
