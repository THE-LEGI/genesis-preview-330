"""Update 78: exact answers about lists of numbers, parts, rounding, whole numbers, other ways to write numbers, shapes and chance (see native_exact)."""
import math
import re
import secrets
from fractions import Fraction

import native_numbers as numbers
from native_exact import DIGITS, IS, IST, any_of, money, number, rule, show, whole, write
from native_exactunits import _U, called, unit

_LIST = r'(?P<l>-?\d(?:[\d.,;\s&+-]|and |und |or |oder )*)'


def listed(s, de):
    """'3, 5 and 9' or '3,5; 2,75 und 9' as numbers. None when it is no list."""
    s = re.sub(r'\s*(?:,\s*)?(?:\b(?:and|und|or|oder)\b|&)\s*', ' ; ', s.strip(' ,;')); parts = [p for p in re.split(r'\s*;\s*|,\s+|\s+', s) if p]
    if len(parts) == 1 and not de and s.count(',') > 1 and not re.fullmatch(r'\d{1,3}(?:,\d{3})+', s):
        parts = s.split(',')                       # 5,3,9,1 without spaces
    elif len(parts) == 1 and de and s.count(',') > 1:
        parts = s.split(',')
    out = [number(p, de) if re.fullmatch(r'-?' + DIGITS, p) else None for p in parts]
    return out if 2 <= len(out) <= 500 and None not in out else None


_KIND = {'average': 'mean', 'mean': 'mean', 'arithmetic mean': 'mean', 'durchschnitt': 'mean', 'mittelwert': 'mean', 'schnitt': 'mean', 'notendurchschnitt': 'mean', 'median': 'median', 'mode': 'mode', 'modus': 'mode', 'sum': 'sum', 'total': 'sum', 'summe': 'sum', 'product': 'product', 'produkt': 'product', 'minimum': 'min', 'smallest': 'min', 'lowest': 'min',
         'kleinste': 'min', 'niedrigste': 'min', 'maximum': 'max', 'largest': 'max', 'biggest': 'max', 'highest': 'max', 'größte': 'max', 'höchste': 'max', 'range': 'range', 'spannweite': 'range', 'standard deviation': 'dev', 'standardabweichung': 'dev', 'variance': 'var', 'varianz': 'var'}


@rule(False, r"average|mean|median|mode|sum|total|product|minimum|smallest|lowest|maximum|largest|biggest|highest|range|deviation|variance & 0|1|2|3|4|5|6|7|8|9 :: (?:(?:what is|which is|find|give me|calculate) )?(?:the )?(?P<k>average|arithmetic mean|mean|median|mode|sum|total|product|minimum|smallest|lowest|maximum|largest|biggest|highest|range|standard deviation|variance)(?: (?:number|value|of|for|the|these|numbers|values|from|in|grades|this|list))*:? " + _LIST)
@rule(True, r'durchschnitt|mittelwert|schnitt|median|modus|summe|produkt|minimum|kleinste|niedrigste|maximum|größte|höchste|spannweite|abweichung|varianz & 0|1|2|3|4|5|6|7|8|9 :: ' + IST + r'(?P<k>notendurchschnitt|durchschnitt|mittelwert|schnitt|median|modus|summe|produkt|minimum|kleinste|niedrigste|maximum|größte|höchste|spannweite|standardabweichung|varianz)(?: (?:zahl|wert|von|aus|der|den|zahlen|werte|werten|in|für|noten|dieser|liste))*:? ' + _LIST)
def statistics(m, q):
    v = listed(m['l'], q.de); k = _KIND[m['k']]
    if not v:
        return None
    n = len(v); order = sorted(v); w = lambda x: write(x, q.de)
    if k in ('min', 'max'):
        return w(order[0] if k == 'min' else order[-1]) + '.'
    if k == 'range':
        return '%s − %s = %s.' % (w(order[-1]), w(order[0]), w(order[-1] - order[0]))
    if k == 'mode':
        most = max(v.count(x) for x in v); best = [x for x in sorted(set(v)) if v.count(x) == most]
        return q.t('No number stands there more often than the others.', 'Keine Zahl kommt öfter vor als die anderen.') if most == 1 else q.t('%s: %d times.', '%s: %d-mal.') % ('; '.join(w(x) for x in best), most)
    total = sum(v)
    if k == 'sum':
        return ' + '.join(w(x) if x >= 0 else '(' + w(x) + ')' for x in v) + ' = ' + w(total) + '.' if n <= 12 else q.t('Sum of %d numbers: %s.', 'Summe von %d Zahlen: %s.') % (n, w(total))
    if k == 'product':
        x = Fraction(1)
        for y in v:
            x *= y
            if x.numerator.bit_length() + x.denominator.bit_length() > 4096:
                return None
        return (' × '.join(w(y) if y >= 0 else '(' + w(y) + ')' for y in v) + ' = ' if n <= 12 else '') + w(x) + '.'
    if k == 'median':
        x = order[n // 2] if n % 2 else (order[n // 2 - 1] + order[n // 2]) / 2
        return q.t('Median %s. In order: %s.', 'Median %s. Geordnet: %s.') % (w(x), '; '.join(w(y) for y in order[:30]) + (' …' if n > 30 else ''))
    mean = total / n
    if k in ('dev', 'var'):
        s = sum((x - mean) ** 2 for x in v); f = (lambda d: show(Fraction(math.sqrt(s / d)).limit_denominator(10 ** 9), q.de)[1]) if k == 'dev' else lambda d: show(s / d, q.de)[1]
        return q.t('%s for the whole group (divided by %d), %s for a sample (divided by %d). Average %s.', '%s für die ganze Gruppe (geteilt durch %d), %s für eine Stichprobe (geteilt durch %d). Durchschnitt %s.') % (f(n), n, f(n - 1), n - 1, show(mean, q.de)[1])
    sign, text = show(mean, q.de); return q.t('Average %s%s: the sum is %s, divided by %d numbers.', 'Durchschnitt %s%s: Die Summe ist %s, geteilt durch %d Zahlen.') % ('' if sign == '=' else '≈ ', text, w(total), n)


_DOWN = r'(?:descending|in descending order|from (?:large|big|high)(?:est)? to (?:small|low)(?:est)?|absteigend|von groß nach klein)'


@rule(False, r'sort|order|arrange & 0|1|2|3|4|5|6|7|8|9 :: (?:sort|order|arrange)(?: (?:these|the|this|following|list|numbers|from (?:small(?:est)? to (?:large|big|high)(?:est)?|low(?:est)? to high(?:est)?)|ascending|in ascending order|by size))*(?P<d1> ' + _DOWN + r')?:? ' + _LIST + r'(?P<d2> ?' + _DOWN + r')?(?: ?(?:ascending|in ascending order|by size))?')
@rule(True, r'sortier|ordne & 0|1|2|3|4|5|6|7|8|9 :: (?:sortiere|ordne)(?: (?:diese|die|folgende|folgenden|zahlen|aufsteigend|der größe nach|liste))*(?P<d1> ' + _DOWN + r')?:? ' + _LIST + r'(?P<d2> ?' + _DOWN + r')?(?: ?(?:aufsteigend|von klein nach groß|der größe nach))?')
def ordered(m, q):
    v = listed(m['l'], q.de); return v and '; '.join(write(x, q.de) for x in sorted(v, reverse=bool(m['d1'] or m['d2']))) + '.' or None


# ---------------------------------------------------------------- parts and rounding
_PART_EN = {'half': (1, 2), 'a half': (1, 2), 'one half': (1, 2), 'a third': (1, 3), 'one third': (1, 3), 'two thirds': (2, 3), 'a quarter': (1, 4), 'one quarter': (1, 4), 'a fourth': (1, 4), 'one fourth': (1, 4), 'three quarters': (3, 4), 'three fourths': (3, 4), 'a fifth': (1, 5), 'one fifth': (1, 5), 'two fifths': (2, 5), 'three fifths': (3, 5), 'four fifths': (4, 5),
            'a sixth': (1, 6), 'five sixths': (5, 6), 'an eighth': (1, 8), 'three eighths': (3, 8), 'a tenth': (1, 10), 'one tenth': (1, 10), 'double': (2, 1), 'twice': (2, 1), 'triple': (3, 1)}
_PART_DE = {'die hälfte': (1, 2), 'hälfte': (1, 2), 'ein halb': (1, 2), 'ein drittel': (1, 3), 'zwei drittel': (2, 3), 'ein viertel': (1, 4), 'drei viertel': (3, 4), 'dreiviertel': (3, 4), 'ein fünftel': (1, 5), 'zwei fünftel': (2, 5), 'drei fünftel': (3, 5), 'vier fünftel': (4, 5), 'ein sechstel': (1, 6), 'ein achtel': (1, 8), 'drei achtel': (3, 8), 'ein zehntel': (1, 10), 'das doppelte': (2, 1), 'doppelte': (2, 1), 'das dreifache': (3, 1)}


@rule(False, r'half|third|quarter|fourth|fifth|sixth|eighth|tenth|double|twice|triple|/ :: ' + IS + r'(?P<k>' + any_of(_PART_EN) + r'|\d+/\d+)(?: of)? (?P<a>{n}) ?(?P<u>{c}|{u})?')
@rule(True, r'hälfte|halb|drittel|viertel|fünftel|sechstel|achtel|zehntel|doppelte|dreifache|/ :: ' + IST + r'(?P<k>' + any_of(_PART_DE) + r'|\d+/\d+) (?:von|aus) (?P<a>{n}) ?(?P<u>{c}|{u})?')
def part(m, q):
    k = m['k']; table = _PART_DE if q.de else _PART_EN; p = Fraction(*table[k]) if k in table else number(k, q.de); a = number(m['a'], q.de); u = m['u'] or ''
    if p is None or a is None:
        return None
    w = a * p
    if u in numbers._MONEY:
        return money(w, u, q.de) + '.'
    key = unit(u, q.de) if u else None
    if u and not key:
        return None
    sign, text = show(w, q.de); return ('' if sign == '=' else '≈ ') + text + (' ' + called(key, w, q.de) if key else '') + (q.t(' (exactly %d/%d)', ' (genau %d/%d)') % (w.numerator, w.denominator) if sign != '=' and w.denominator < 1000 else '') + '.'


_TO = {'ten': -1, 'zehner': -1, 'hundred': -2, 'hunderter': -2, 'thousand': -3, 'tausender': -3, 'million': -6, 'tenth': 1, 'zehntel': 1, 'hundredth': 2, 'hundertstel': 2, 'cent': 2}


@rule(False, r'round :: round (?P<a>{n}) (?:to |up to |off to )?(?:(?P<n>{n}) (?:decimal places?|decimals?|places?|digits?)|the nearest (?P<k>whole number|integer|ten|hundred|thousand|million|tenth|hundredth|cent)|a whole number|an integer)', r'round :: round (?P<a>{n})')
@rule(True, r'runde :: runde (?P<a>{n}) auf (?:(?P<n>{n}) (?:nachkommastellen?|kommastellen?|stellen?)(?: genau| nach dem komma)?|(?:den |die |das |eine |einen |ganze )?(?P<k>ganze zahl|ganze|zehner|hunderter|tausender|million|zehntel|hundertstel|cent))', r'runde :: runde (?P<a>{n})')
def rounded(m, q):
    g = m.groupdict(); a = number(g['a'], q.de); places = number(g['n'], q.de) if g.get('n') else Fraction(_TO.get(g.get('k') or '', 0))
    if a is None or places is None or places.denominator != 1 or not -12 <= places <= 12:
        return None
    size = Fraction(10) ** -int(places); x = abs(a) / size; w = (int(x) + (x - int(x) >= Fraction(1, 2))) * size * (-1 if a < 0 else 1); text = write(w, q.de)
    if places > 0:                                 # 2.50 stays 2.50
        head, _, tail = text.partition(',' if q.de else '.'); text = head + (',' if q.de else '.') + tail.ljust(int(places), '0')
    return numbers.write(a, q.de, 24)[0] + (' = ' if w == a else ' ≈ ') + text + '.'


# ---------------------------------------------------------------- whole numbers
@rule(False, r'remainder|mod|left over :: ' + IS + r'(?:the )?remainder (?:of|when|if) (?P<a>{n}) (?:is )?(?:divided by|by|/) (?P<b>{n})', r'mod|% :: ' + IS + r'(?P<a>{n}) (?:mod|modulo|%) (?P<b>{n})')
@rule(True, r'rest :: ' + IST + r'(?:der )?rest (?:von|bei|wenn man) (?P<a>{n}) (?:geteilt durch|durch|/|:) (?P<b>{n})(?: teilt)?', r'mod :: ' + IST + r'(?P<a>{n}) (?:mod|modulo) (?P<b>{n})', r'rest :: ' + IST + r'(?P<a>{n}) (?:geteilt durch|durch|/|:) (?P<b>{n}) mit rest')
def remainder(m, q):
    a, b = whole(m['a'], q.de), whole(m['b'], q.de); w = lambda x: write(x, q.de)
    return None if a is None or b is None or a < 0 or b < 1 else q.t('Remainder %s: %s = %s × %s + %s.', 'Rest %s: %s = %s × %s + %s.') % (w(a % b), w(a), w(a // b), w(b), w(a % b))


def primes_of(n):
    left, p, out = n, 2, []
    while p * p <= left:
        while left % p == 0:
            out.append(p); left //= p
        p += 1 if p == 2 else 2
    return out + ([left] if left > 1 else [])


_UP = str.maketrans('0123456789', '⁰¹²³⁴⁵⁶⁷⁸⁹')
_SYSTEM = {False: {'b': 'binary', 'x': 'hexadecimal', 'o': 'octal'}, True: {'b': 'Binärsystem', 'x': 'Hexadezimalsystem', 'o': 'Oktalsystem'}}


@rule(False, r'factor|divisor :: ' + IS + r'(?:the )?prime factor(?:s|ization|isation) of (?P<a>{n})', r'factor :: (?:factor|factori[sz]e) (?P<a>\d+(?:,\d{3})*)(?: into primes)?', r'factor|divisor :: ' + IS + r'(?:all )?(?:the )?(?P<k>divisors|factors) of (?P<a>{n})')
@rule(True, r'prim :: ' + IST + r'(?:primfaktoren|primfaktorzerlegung|primzahlzerlegung) (?:von|der) (?P<a>{n})', r'zerlege|faktorisiere :: (?:zerlege|faktorisiere) (?P<a>\d+(?:\.\d{3})*)(?: in primfaktoren)?', r'teiler :: ' + IST + r'(?:alle )?(?P<k>teiler) (?:von|der) (?P<a>{n})')
def factors(m, q):
    n = whole(m['a'], q.de, 10 ** 12); w = lambda x: write(x, q.de)
    if n is None or n < 2:
        return None
    out = primes_of(n)
    if m.groupdict().get('k'):
        found = {1}
        for p in out:
            found |= {x * p for x in found}
        return q.t('%s has %d divisors: %s.', '%s hat %d Teiler: %s.') % (w(n), len(found), ', '.join(str(x) for x in sorted(found)[:60]) + (' …' if len(found) > 60 else ''))
    return q.t('%s is a prime number.', '%s ist eine Primzahl.') % w(n) if len(out) == 1 else '%s = %s.' % (w(n), ' × '.join(str(p) + (str(out.count(p)).translate(_UP) if out.count(p) > 1 else '') for p in sorted(set(out))))


@rule(False, r'common|gcd|gcf|lcm :: ' + IS + r'(?:the )?(?P<k>greatest common (?:divisor|factor)|gcd|gcf|highest common factor|least common multiple|lowest common multiple|lcm) (?:of|for|from) ' + _LIST)
@rule(True, r'gemeinsam|ggt|kgv :: ' + IST + r'(?P<k>größter gemeinsamer teiler|größte gemeinsame teiler|ggt|kleinstes gemeinsames vielfaches|kleinste gemeinsame vielfache|kgv) (?:von|aus|für) ' + _LIST)
def common(m, q):
    v = listed(m['l'], q.de)
    if not v or any(x.denominator != 1 or not 0 < x <= 10 ** 15 for x in v) or len(v) > 20:
        return None
    least = m['k'].startswith(('l', 'kl', 'kg')); r = int(v[0])
    for x in v[1:]:
        r = math.lcm(r, int(x)) if least else math.gcd(r, int(x))
        if r > 10 ** 40:
            return None
    return write(r, q.de) + '.'


def _prime(n):
    return n > 1 and all(n % p for p in range(2, math.isqrt(n) + 1))


@rule(False, r'prime :: (?:is|are) (?P<a>\d[\d,]*)(?: an?)? prime(?: number)?', r'prime|divisible :: is (?P<a>\d[\d,]*) (?:divisible only by itself|a prime or not)')
@rule(True, r'prim :: ist (?:die zahl )?(?P<a>\d[\d.]*)(?: eine)? (?:primzahl|prim)')
def is_prime(m, q):
    n = number(m['a'], q.de)
    if n is None or n.denominator != 1 or not 0 <= n < 10 ** 12:
        return None
    n = int(n); w = write(n, q.de)
    if n < 2:
        return q.t('No. Prime numbers begin at 2.', 'Nein. Primzahlen beginnen bei 2.')
    out = primes_of(n); return q.t('Yes, %s is a prime number.', 'Ja, %s ist eine Primzahl.') % w if len(out) == 1 else q.t('No, %s is not a prime number: %s.', 'Nein, %s ist keine Primzahl: %s.') % (w, w + ' = ' + ' × '.join(write(p, q.de) for p in out))


@rule(False, r'prime :: (?:' + IS + r'|(?:list|show|name)(?: me)? )(?:all )?(?:the )?prime(?: number)?s (?:up to|below|under|until|between 1 and|less than|smaller than) (?P<a>{n})', r'prime :: ' + IS + r'(?:the )?(?:next prime(?: number)? after) (?P<b>{n})', r'times table|multiplication table :: (?:' + IS + r'|(?:show|give)(?: me)? )?(?:the )?(?:(?P<t>{n}) times table|(?:times|multiplication) table (?:of|for) (?P<t2>{n}))', r'fibonacci :: (?:' + IS + r'|(?:list|show|give)(?: me)? )(?:the )?first (?P<f>{n}) fibonacci numbers')
@rule(True, r'primzahl :: (?:' + IST + r'|(?:nenne|zeige?|liste)(?: mir)? )(?:alle )?(?:die )?primzahlen (?:bis|unter|zwischen 1 und|kleiner als) (?P<a>{n})', r'primzahl :: ' + IST + r'(?:nächste primzahl nach) (?P<b>{n})', r'reihe|einmaleins :: (?:' + IST + r'|(?:zeige?|sag)(?: mir)? )?(?:die |das )?(?:(?P<t>{n})er[- ]?reihe|einmaleins (?:von|der|mit) (?P<t2>{n}))', r'fibonacci :: (?:' + IST + r'|(?:nenne|zeige?|liste)(?: mir)? )(?:die )?ersten (?P<f>{n}) fibonacci-?zahlen')
def rows(m, q):
    g = m.groupdict(); a, b, t, f = (whole(g.get(k) or '-', q.de) if g.get(k) else None for k in ('a', 'b', 't', 'f')); t = whole(g['t2'], q.de) if g.get('t2') else t
    if a is not None and 2 <= a <= 5000:
        found = [n for n in range(2, a + (1 if re.search(r'up to|until|bis|and|und', m[0]) else 0)) if _prime(n)]; return q.t('%d prime numbers: %s.', '%d Primzahlen: %s.') % (len(found), ', '.join(map(str, found)))
    if b is not None and 0 <= b <= 10 ** 9:
        b += 1
        while not _prime(b):
            b += 1
        return write(b, q.de) + '.'
    if t is not None and 1 <= t <= 1000:
        return '\n'.join('- %d × %d = %d' % (i, t, i * t) for i in range(1, 11))
    if f is not None and 1 <= f <= 100:
        x, y, out = 0, 1, []
        for _ in range(f):
            out.append(x); x, y = y, x + y
        return ', '.join(map(str, out)) + '.'
    return None


# ---------------------------------------------------------------- other ways to write a number
_ROMAN = ((1000, 'M'), (900, 'CM'), (500, 'D'), (400, 'CD'), (100, 'C'), (90, 'XC'), (50, 'L'), (40, 'XL'), (10, 'X'), (9, 'IX'), (5, 'V'), (4, 'IV'), (1, 'I'))


def roman(n):
    out = ''
    for v, s in _ROMAN:
        out += s * (n // v); n %= v
    return out


@rule(False, r'binary|hex|octal|roman|decimal|arabic|number :: (?:convert |write )?' + IS + r'(?P<a>{n}) (?:in|to|as|into) (?:a )?(?P<k>binary|hex|hexadecimal|octal|roman(?: numerals?| numbers?| number)?)(?: (?:number|form|code))?', r'binary|hex|octal|roman :: (?:convert )?' + IS + r'(?:the )?(?P<k>binary|hex|hexadecimal|octal|roman numeral|roman number)(?: number)? (?P<b>[0-9a-fx]+|[ivxlcdm]+)(?: (?:in|to|as|into) (?:a )?(?:decimal|normal number|number|arabic(?: numerals?)?))?', r'decimal|normal number|number|arabic :: (?:convert )?' + IS + r'(?P<b>0x[0-9a-f]+|0b[01]+|0o[0-7]+|[ivxlcdm]{2,15}|[0-9a-f]+)(?P<k3> (?:binary|hex|hexadecimal|octal))? (?:in|to|as|into) (?:a )?(?P<k2>decimal|normal number|number|arabic(?: numerals?)?)')
@rule(True, r'binär|dual|hex|oktal|römisch|dezimal|zahl :: (?:rechne |wandle |schreibe )?' + IST + r'(?P<a>{n}) (?:in|als|im) (?:eine |einer )?(?P<k>binärzahl|binärcode|binärsystem|binär|dualzahl|hexadezimalzahl|hexadezimal|hex|oktal|römischer zahl|römische zahlen|römischen zahlen|römische zahl|römischen ziffern|römische ziffern|römisch)(?: um)?', r'binär|dual|hex|römisch|dezimal|zahl :: (?:rechne |wandle )?' + IST + r'(?:(?P<k>binärzahl|hexzahl|hexadezimalzahl|römische zahl) )?(?P<b>0x[0-9a-f]+|0b[01]+|[ivxlcdm]{2,15}|[0-9a-f]+)(?P<k3> (?:binär|hex|hexadezimal|römisch))? (?:in|als|im) (?:eine )?(?P<k2>dezimalzahl|dezimalsystem|dezimal|normale zahl|zahl)(?: um)?')
def bases(m, q):
    g = m.groupdict(); k = g.get('k') or ''
    if g.get('a'):
        n = whole(g['a'], q.de, 10 ** 30)
        if n is None or n < 0:
            return None
        if k.startswith(('roman', 'römisch')):
            return '%d = %s.' % (n, roman(n)) if 0 < n < 4000 else q.t('Roman numerals only go from 1 to 3999.', 'Römische Zahlen gehen nur von 1 bis 3999.')
        kind = 'b' if k[0] in 'bd' else 'x' if k[0] == 'h' else 'o'; return q.t('%s is %s in %s.', '%s ist %s im %s.') % (n, format(n, kind).upper(), _SYSTEM[q.de][kind])
    b = g['b']; k = k or (g.get('k3') or '').strip()
    if re.fullmatch(r'[ivxlcdm]+', b) and not k.startswith('hex'):
        n = 0; rest = b.upper()
        for v, s in _ROMAN:
            while rest.startswith(s):
                n += v; rest = rest[len(s):]
        return '%s = %d.' % (b.upper(), n) if not rest and roman(n) == b.upper() else None
    mark = b[:2] if b[:2] in ('0x', '0b', '0o') else ''; base = {'0x': 16, '0b': 2, '0o': 8}.get(mark) or (2 if k.startswith(('bin', 'dual')) else 8 if k.startswith(('oct', 'okt')) else 16 if k.startswith('hex') else 0)
    if not base or len(b) > 100:
        return None
    try:
        return q.t('%s (%s) is %s.', '%s (%s) ist %s.') % (mark + b[len(mark):].upper(), _SYSTEM[q.de][{16: 'x', 2: 'b', 8: 'o'}[base]].replace('system', '').lower(), write(int(b[len(mark):], base), q.de))
    except ValueError:
        return None


# ---------------------------------------------------------------- shapes
_L = r' ?(?P<u%d>mm|cm|dm|m|km|inches|inch|feet|ft|metern?|zentimetern?|met(?:er|re)s?|centimet(?:er|re)s?)?'
_PI = Fraction(math.pi)


def _size(v, u, power, q):
    """'= 14 m²', '≈ 78.54 cm²'"""
    sign, text = show(v, q.de); key = unit(u, q.de) if u else None; return sign + ' ' + text + ('' if not key else ' ' + _U[key][6] + ('', '²', '³')[power - 1])


@rule(False, r'circle|sphere|ball :: ' + IS + r'(?:the )?(?P<k>area|circumference|perimeter) of a circle(?: with| of| that has)?(?: a| the)? (?P<w>radius|diameter)(?: of| is| =)? ?(?P<a>{n})' + _L % 1, r'sphere|ball :: ' + IS + r'(?:the )?(?P<k>volume|surface area|surface) of a (?:sphere|ball)(?: with| of)?(?: a)? (?P<w>radius|diameter)(?: of)? (?P<a>{n})' + _L % 1)
@rule(True, r'kreis|kugel :: ' + IST + r'(?P<k>fläche|flächeninhalt|umfang) (?:von einem|eines|vom|des) kreise?s?(?: mit)?(?: dem| einem)? (?P<w>radius|durchmesser)(?: von)? ?(?P<a>{n})' + _L % 1, r'kugel :: ' + IST + r'(?P<k>volumen|oberfläche|rauminhalt) (?:von einer|einer|der) kugel(?: mit)?(?: dem| einem)? (?P<w>radius|durchmesser)(?: von)? ?(?P<a>{n})' + _L % 1)
def round_shape(m, q):
    r = number(m['a'], q.de)
    if r is None or not 0 < r <= 10 ** 9 or m['u1'] and not unit(m['u1'], q.de):
        return None
    r = r / 2 if m['w'][0] == 'd' else r; k = m['k']; w = write(r, q.de)
    if re.search(r'sphere|ball|kugel', m[0]):
        v, p, f = (4 * _PI * r ** 2, 2, '4 × π × %s²') if k[0] in 'so' else (Fraction(4, 3) * _PI * r ** 3, 3, '4/3 × π × %s³')
    else:
        v, p, f = (_PI * r ** 2, 2, 'π × %s²') if k[0] in 'af' else (2 * _PI * r, 1, '2 × π × %s')
    return f % w + ' ' + _size(v, m['u1'], p, q).replace('= ', '≈ ') + '.'


@rule(False, r'rectangle|room|triangle|square|garden|wall|field & area|perimeter|surface :: ' + IS + r'(?:the )?(?P<k>area|perimeter) of a (?P<w>rectangle|room|triangle|garden|wall|field)(?: with| of| that is| measuring)?(?: (?:a )?(?:base|length|width|sides?))?(?: of)? (?P<a>{n})' + _L % 1 + r'(?: (?:and|by|x|times|×)(?: (?:a )?(?:height|width|length))?(?: of)?|,) ?(?P<b>{n})' + _L % 2, r'square & area|perimeter :: ' + IS + r'(?:the )?(?P<k>area|perimeter) of a (?P<w>square)(?: with| of)?(?: (?:a )?(?:side|sides|side length))?(?: of)? (?P<a>{n})' + _L % 1, r'cylinder|box|cuboid|cube|cone & volume :: ' + IS + r'(?:the )?(?P<k>volume) of a (?P<w>cube)(?: with| of)?(?: (?:a )?(?:side|sides|side length|edge))?(?: of)? (?P<a>{n})' + _L % 1, r'box|cuboid|room|tank|pool|aquarium & volume :: ' + IS + r'(?:the )?(?P<k>volume) of a (?P<w>box|cuboid|room|tank|pool|aquarium)(?: with| of| that is| measuring)? ?(?P<a>{n})' + _L % 1 + r'(?: (?:by|x|times|×|and)|,) ?(?P<b>{n})' + _L % 2 + r'(?: (?:by|x|times|×|and)|,) ?(?P<h>{n})' + _L % 3, r'cylinder|cone & volume :: ' + IS + r'(?:the )?(?P<k>volume) of a (?P<w>cylinder|cone)(?: with| of)?(?: a)? (?:radius|r)(?: of| =)? ?(?P<a>{n})' + _L % 1 + r'(?:,| and)?(?: a)? (?:height|h)(?: of| =)? ?(?P<b>{n})' + _L % 2)
@rule(True, r'rechteck|zimmer|raum|dreieck|garten|wand & fläche|umfang :: ' + IST + r'(?P<k>fläche|flächeninhalt|umfang) (?:von einem|eines|einer|vom|des|der|von einer) (?P<w>rechtecks?|zimmers?|raume?s?|dreiecks?|gartens?|wand)(?: mit| von)?(?: (?:der )?(?:grundseite|länge|breite|seiten))?(?: von)? ?(?P<a>{n})' + _L % 1 + r'(?: (?:und|mal|x|×)(?: (?:der )?(?:höhe|breite|länge))?(?: von)?|,) ?(?P<b>{n})' + _L % 2, r'quadrat & fläche|umfang :: ' + IST + r'(?P<k>fläche|flächeninhalt|umfang) (?:von einem|eines|vom|des) (?P<w>quadrate?s?)(?: mit| von)?(?: (?:der |einer )?(?:seite|seitenlänge|kantenlänge))?(?: von)? ?(?P<a>{n})' + _L % 1, r'würfel & volumen :: ' + IST + r'(?P<k>volumen) (?:von einem|eines|vom|des) (?P<w>würfels?)(?: mit| von)?(?: (?:der |einer )?(?:seite|seitenlänge|kantenlänge))?(?: von)? ?(?P<a>{n})' + _L % 1, r'quader|kiste|raum|becken|aquarium & volumen :: ' + IST + r'(?P<k>volumen) (?:von einem|von einer|eines|einer|vom|des|der) (?P<w>quaders?|kiste|raume?s?|beckens?|aquariums?)(?: mit| von)? ?(?P<a>{n})' + _L % 1 + r'(?: (?:mal|x|×|und)|,) ?(?P<b>{n})' + _L % 2 + r'(?: (?:mal|x|×|und)|,) ?(?P<h>{n})' + _L % 3, r'zylinder|kegel & volumen :: ' + IST + r'(?P<k>volumen) (?:von einem|eines|vom|des) (?P<w>zylinders?|kegels?)(?: mit| von)?(?: dem| einem)? (?:radius|r)(?: von| =)? ?(?P<a>{n})' + _L % 1 + r'(?:,| und)?(?: der| einer)? (?:höhe|h)(?: von| =)? ?(?P<b>{n})' + _L % 2)
def flat_shape(m, q):
    g = m.groupdict(); a = number(g['a'], q.de); b = number(g['b'], q.de) if g.get('b') else a; h = number(g['h'], q.de) if g.get('h') else a; known = [x for x in (g.get('u1'), g.get('u2'), g.get('u3')) if x]; k, w = g['k'], g['w']
    if None in (a, b, h) or min(a, b, h) <= 0 or len({unit(x, q.de) for x in known}) > 1 or known and not unit(known[0], q.de) or max(a, b, h) > 10 ** 9:
        return None
    u = known[0] if known else None; x, y, z = (write(v, q.de) for v in (a, b, h)); three = w.startswith(('tri', 'drei'))
    if k.startswith('vol'):
        if w.startswith(('cyl', 'zyl')):
            return 'π × %s² × %s ' % (x, y) + _size(_PI * a * a * b, u, 3, q).replace('= ', '≈ ') + '.'
        if w.startswith(('cone', 'keg')):
            return 'π × %s² × %s ÷ 3 ' % (x, y) + _size(_PI * a * a * b / 3, u, 3, q).replace('= ', '≈ ') + '.'
        v = a * b * h; litres = {'cm': Fraction(1, 1000), 'm': 1000, 'dm': 1, 'mm': Fraction(1, 10 ** 6)}.get(_U[unit(u, q.de)][6]) if u else None
        return '%s × %s × %s ' % (x, y, z) + _size(v, u, 3, q) + (q.t(', that is %s litres.', ', das sind %s Liter.') % show(v * litres, q.de)[1] if litres else '.')
    if k[0] in 'pu':
        return None if three else '2 × (%s + %s) ' % (x, y) + _size(2 * (a + b), u, 1, q) + '.' if w[0] not in 'sq' or w.startswith('se') else '4 × %s ' % x + _size(4 * a, u, 1, q) + '.'
    return ('%s × %s ÷ 2 ' if three else '%s × %s ') % (x, y) + _size(a * b / (2 if three else 1), u, 2, q) + '.'


@rule(False, r'hypotenuse|pythagoras|diagonal :: ' + IS + r'(?:the )?(?:hypotenuse|diagonal)(?: (?:of|for|with|a|the|right|triangle|rectangle|sides|legs|room))* ?(?P<a>{n})' + _L % 1 + r' (?:and|by|x|×) (?P<b>{n})' + _L % 2)
@rule(True, r'hypotenuse|diagonale :: ' + IST + r'(?:hypotenuse|diagonale)(?: (?:von|bei|mit|für|den|katheten|seiten|einem|eines|rechtecks?|dreiecks?))* ?(?P<a>{n})' + _L % 1 + r' (?:und|mal|x|×) (?P<b>{n})' + _L % 2)
def hypotenuse(m, q):
    a, b = number(m['a'], q.de), number(m['b'], q.de); u = m['u1'] or m['u2']
    if a is None or b is None or min(a, b) <= 0 or max(a, b) > 10 ** 9 or u and not unit(u, q.de):
        return None
    s = a * a + b * b; r = Fraction(math.isqrt(s.numerator), math.isqrt(s.denominator)); r = r if r * r == s else Fraction(math.sqrt(s))
    return '√(%s² + %s²) ' % (write(a, q.de), write(b, q.de)) + _size(r, u, 1, q) + '.'


# ---------------------------------------------------------------- chance: from the phone's own source of chance, never from the model
@rule(False, r'coin|heads :: (?:flip|toss|throw)(?: a| the)? coin(?: for me)?', r'heads :: heads or tails')
@rule(True, r'münz|kopf :: (?:wirf|werfe?)(?: eine| die| mal| mir)* münze', r'münz|kopf :: münzwurf|kopf oder zahl')
def coin(m, q):
    return q.t('Heads.', 'Kopf.') if secrets.randbelow(2) else q.t('Tails.', 'Zahl.')


@rule(False, r'dice|die :: (?:roll|throw)(?: a| the| one)? (?:dice|die)', r'dice :: (?:roll|throw) (?P<n>{n}) dice', r'd4|d6|d8|d10|d12|d20|d100 :: roll (?:a )?(?P<k>\d{0,2})d(?P<s>4|6|8|10|12|20|100)')
@rule(True, r'würf :: (?:würfle|würfel|wirf(?: einen| den| mal)* würfel)(?: mal| für mich)?', r'würf :: (?:würfle mit|wirf) (?P<n>{n}) würfeln?', r'd4|d6|d8|d10|d12|d20|d100|w4|w6|w8|w10|w12|w20|w100 :: (?:würfle|wirf) (?:einen? )?(?P<k>\d{0,2})[dw](?P<s>4|6|8|10|12|20|100)')
def dice(m, q):
    g = m.groupdict(); n = whole(g['n'], q.de) if g.get('n') else int(g.get('k') or 1); sides = int(g.get('s') or 6)
    if not n or not 1 <= n <= 20:
        return None
    v = [secrets.randbelow(sides) + 1 for _ in range(n)]; return str(v[0]) + '.' if n == 1 else ' + '.join(map(str, v)) + ' = ' + str(sum(v)) + '.'


@rule(False, r'random|number :: (?:(?:pick|give me|choose|generate|say|name|think of)(?: me)? )?(?:a |any )?random (?:number|integer)(?: (?:between|from) (?P<a>{n}) (?:and|to) (?P<b>{n}))?', r'number :: (?:pick|choose|give me|say)(?: me)? a number (?:between|from) (?P<a>{n}) (?:and|to) (?P<b>{n})', r'random :: (?:(?:pick|give me|choose|generate|draw)(?: me)? )?(?P<n>{n}) (?:different )?random numbers (?:between|from) (?P<a>{n}) (?:and|to) (?P<b>{n})', r'lotto|lottery :: (?:(?:pick|give me|choose|generate|draw)(?: me)? )?(?:random )?(?P<l>lotto|lottery) numbers')
@rule(True, r'zufall|zahl :: (?:(?:nenne?|gib|wähle?|sag)(?: mir| mal)* )?(?:eine |irgendeine )?zufallszahl(?: (?:zwischen|von) (?P<a>{n}) (?:und|bis) (?P<b>{n}))?', r'zahl :: (?:nenne?|gib|wähle?|sag|such)(?: mir| mal)* (?:eine |irgendeine )?(?:zufällige )?zahl (?:zwischen|von) (?P<a>{n}) (?:und|bis) (?P<b>{n})(?: aus)?', r'zufall|zufäll :: (?:(?:nenne?|gib|wähle?|sag|zieh)(?: mir| mal)* )?(?P<n>{n}) (?:verschiedene )?(?:zufallszahlen|zufällige zahlen) (?:zwischen|von) (?P<a>{n}) (?:und|bis) (?P<b>{n})', r'lotto :: (?:(?:nenne?|gib|zieh|sag)(?: mir| mal)* )?(?P<l>lotto)-?zahlen')
def by_chance(m, q):
    g = m.groupdict()
    if g.get('l'):
        pool = list(range(1, 50)); six = sorted(pool.pop(secrets.randbelow(len(pool))) for _ in range(6))
        return q.t('6 of 49 by chance: %s. No set has better odds than another one.', '6 aus 49, per Zufall: %s. Keine Reihe hat bessere Chancen als eine andere.') % ', '.join(map(str, six))
    a = whole(g['a'], q.de) if g.get('a') else 1; b = whole(g['b'], q.de) if g.get('b') else 100; n = whole(g['n'], q.de) if g.get('n') else 1
    if None in (a, b, n) or a == b or not 1 <= n <= 100:
        return None
    a, b = min(a, b), max(a, b)
    if n > 1 and n <= b - a + 1:                   # drawn like from a bag: no number twice
        seen = set()
        while len(seen) < n:
            seen.add(a + secrets.randbelow(b - a + 1))
        return ', '.join(map(str, sorted(seen))) + '.'
    return write(a + secrets.randbelow(b - a + 1), q.de) + '.' if n == 1 else None


# ---------------------------------------------------------------- "Is 17 × 23 = 401?"
_SUM = r'(?P<a>[^=?]{3,120}?)'


@rule(False, r'=|equal| is  :: (?:is|does|do|isn\'t|are) (?:it (?:true|right|correct) that )?' + _SUM + r' ?(?:=|(?:is )?equals?(?: to)?) ?(?P<b>-?{n})', r'right|correct|true :: (?:is|are) ' + _SUM + r' ?= ?(?P<b>-?{n}) (?:right|correct|true)')
@rule(True, r'=|gleich :: (?:ist|sind|ergibt|stimmt(?: es,? dass)?,?) ' + _SUM + r' ?(?:=|gleich) ?(?P<b>-?{n})', r'richtig|korrekt|falsch|stimmt :: (?:ist|sind) ' + _SUM + r' ?= ?(?P<b>-?{n}) (?:richtig|korrekt|falsch)', r'stimmt :: ' + _SUM + r' ?= ?(?P<b>-?{n}),? stimmt das')
def same(m, q):
    """A sum that somebody else worked out, checked."""
    a = re.sub(r'(?<=\d) ?x ?(?=\d)', ' × ', m['a'].strip()); got = None if re.fullmatch(r'-?' + DIGITS, a) else numbers.calculate(a, q.de); b = number(m['b'].strip(), q.de)
    if not got or b is None:
        return None
    v = Fraction(got['value']) if not isinstance(got['value'], Fraction) else got['value']; told = write(b, q.de); right = got['answer'].split('\n')[0]; right = right if right.endswith('.') else right + '.'
    if v == b:
        return q.t('Yes. ', 'Ja. ') + right
    places = len(re.split(r'[.,]', m['b'])[-1]) if re.search(r'[.,]\d', m['b']) else 0
    if (v * 100).denominator != 1 and abs(v - b) * 10 ** places <= Fraction(1, 2):      # 12.5 is not 13, but 100 ÷ 7 is 14.29
        return q.t('Yes, rounded. ', 'Ja, gerundet. ') + right
    return q.t('No, not %s. ', 'Nein, nicht %s. ') % told + right
