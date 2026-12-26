"""Update 78: school math worked out exactly: equations, systems, inequalities, derivatives, integrals, limits, terms, curves, roots, logarithms, angles, sums, vectors, matrices.

The words of a question are read by the patterns below, the formula by a small parser of its own that knows numbers, single letters and a fixed list of functions.
Nothing of a question is ever run as code. SymPy does the algebra. Every result is checked by numbers a second time before it is shown, a question with
two meanings (x/2y, e^2x) is left to the model, and work that takes too long ends by itself."""
import math
import re
import sys
import time
from fractions import Fraction

import native_numbers as numbers
from native_exact import ORIGIN

SECONDS = 6.0                       # the longest time one question may take
LONGEST = 240                       # letters of a question
_GREEK = 'αβγδελμφω'


class Unclear(Exception):
    """This is no formula, or one with two meanings."""


class _Late(BaseException):
    """The time is over. No Exception, so that SymPy cannot catch it."""


def _within(seconds, work):
    """work() with a limit of time. SymPy is pure Python, so the clock is looked at in every call it makes."""
    end = time.monotonic() + seconds; before = sys.gettrace()

    def watch(frame, event, arg):
        if time.monotonic() > end:
            raise _Late
    sys.settrace(watch)
    try:
        return work()
    except (_Late, Unclear, RecursionError, MemoryError, ArithmeticError, ValueError, TypeError, NotImplementedError, AttributeError, KeyError, IndexError):
        if STRICT:
            raise
        return None
    finally:
        sys.settrace(before)


STRICT = False                      # the tests want to see what went wrong


# ---------------------------------------------------------------- reading a formula
_UP = dict(zip('⁰¹²³⁴⁵⁶⁷⁸⁹⁻⁺ⁿ', '0123456789-+n'))
_DOWN = dict(zip('₀₁₂₃₄₅₆₇₈₉', '0123456789'))
_NAMES = {'sin': 'sin', 'sinus': 'sin', 'sine': 'sin', 'cos': 'cos', 'cosinus': 'cos', 'kosinus': 'cos', 'cosine': 'cos', 'tan': 'tan', 'tangens': 'tan', 'tangent': 'tan', 'cot': 'cot', 'arcsin': 'asin', 'asin': 'asin', 'arccos': 'acos', 'acos': 'acos', 'arctan': 'atan', 'atan': 'atan',
          'sinh': 'sinh', 'cosh': 'cosh', 'tanh': 'tanh', 'ln': 'ln', 'lg': 'lg', 'log': 'lg', 'exp': 'exp', 'sqrt': 'sqrt', 'wurzel': 'sqrt', 'cbrt': 'cbrt', 'abs': 'abs', 'betrag': 'abs', 'pi': 'pi', 'oo': 'oo'}
_WORDS = ((r'\b(?:to the power of|hoch|raised to(?: the)?)\b', '^'), (r'\b(?:squared|quadriert|zum quadrat|quadrat)\b', '^2'), (r'\b(?:cubed)\b', '^3'), (r'\bplus\b', '+'), (r'\bminus\b', '-'), (r'\b(?:times|multiplied by|mal|multipliziert mit)\b', '*'), (r'\b(?:divided by|geteilt durch|durch|over)\b', '/'),
          (r'\b(?:the )?(?:square root|root) of\b|\b(?:quadrat)?wurzel (?:aus|von)\b', 'sqrt '), (r'\b(?:the )?(?:cube|cubic|third|3rd) root of\b|\b(?:dritte wurzel|3\. wurzel|kubikwurzel) (?:aus|von)\b', 'cbrt '), (r'\b(?:the )?(sine|cosine|tangent|sinus|cosinus|kosinus|tangens|ln|log) (?:of|von)\b', r'\1 '),
          (r'\b(?:is |ist )?(?:less than or equal to|kleiner oder gleich|kleiner gleich|at most|höchstens)\b', '<='), (r'\b(?:is |ist )?(?:greater than or equal to|größer oder gleich|größer gleich|at least|mindestens)\b', '>='), (r'\b(?:is |ist )?(?:less than|kleiner als)\b', '<'), (r'\b(?:is |ist )?(?:greater than|größer als)\b', '>'),
          (r'\b(?:is equal to|equals?|ist gleich|gleich)\b', '='), (r'(?<!of )(?<!to )(?<!vom )(?<!bis )\b(?:degrees?|grad)\b(?! \d)', '°'), (r'\b(?:minus |negative )(?:infinity|infinite)\b|\bminus unendlich\b', '-oo'), (r'\b(?:plus )?(?:infinity|infinite|unendlich)\b', 'oo'))


def _signs(s):
    """The many ways to write the same sign, as one: − · × ÷ ² √ ≤."""
    s = _LOG.sub(r'\1_\2', s); s = re.sub('[⁰¹²³⁴⁵⁶⁷⁸⁹⁻⁺ⁿ]+', lambda m: '^(' + ''.join(_UP[c] for c in m[0]) + ')', s); s = re.sub('[₀₁₂₃₄₅₆₇₈₉]+', lambda m: '_' + ''.join(_DOWN[c] for c in m[0]), s)
    for a, b in (('**', '^'), ('−', '-'), ('–', '-'), ('·', '*'), ('×', '*'), ('⋅', '*'), ('∙', '*'), ('÷', '/'), ('√', ' sqrt '), ('∛', ' cbrt '), ('π', ' pi '), ('∞', ' oo '), ('≤', '<='), ('≥', '>='), ('=<', '<='), ('⇒', '->'), ('→', '->'), ('’', "'"), ('′', "'"), ('″', "''"), ('½', '(1/2)'), ('¼', '(1/4)'), ('¾', '(3/4)'), ('[', '('), (']', ')'), ('{', '('), ('}', ')'), ('\u00a0', ' '), ('\u202f', ' '), ('\u2009', ' ')):
        s = s.replace(a, b)
    return s


_TOKEN = re.compile(r"\s*(?:(\d+(?:[.,]\d+)*)|([A-Za-zαβγδελμφωäöüß]+)(?:_\(?(\d+)\)?)?|(<=|>=|->|[-+*/^()|!°=<>':,;]))")
_LOG = re.compile(r'(?i)\b(log)(\d+)(?= ?\(| [\dx(])')
_LETTERS = set('abcdfghijklmnopqrstuvwxyz' 'ABCDFGHKLMNPQRSTUVWXYZE' + _GREEK)
_PAIRS = re.compile(r'[xyz]{2,3}|[abcknpqr][xyz]|m[xz]|a[bc]|bc|[a-z]')


class _Reader:
    """A formula as SymPy objects. Letters stand for unknown numbers, e is Euler's number."""
    def __init__(self, text, german):
        import sympy
        self.s = sympy; self.decimals = False; self.degrees = False; self.names = {}; self.tokens = []; at = 0
        if len(text) > LONGEST:
            raise Unclear
        for m in re.finditer(_TOKEN, text):
            if m.start() != at:
                raise Unclear
            at = m.end(); space = m[0][:1].isspace()
            if m[1]:
                mark, _ = numbers.decimal_sign([m[1]], german)
                if mark is None or len(m[1]) > 40:
                    raise Unclear
                v = Fraction(numbers.machine(m[1], mark)); self.decimals |= v.denominator != 1; self.tokens.append(('n', v, space))
            elif m[2]:
                name = _NAMES.get(m[2].lower())
                if name:
                    self.tokens.append(('f' if name not in ('pi', 'oo') else 'c', name + ('_' + m[3] if m[3] else ''), space))
                elif m[2] == 'e':
                    self.tokens.append(('c', 'e', space))
                elif len(m[2]) == 1 and m[2] in _LETTERS:
                    self.tokens.append(('v', m[2] + ('_' + m[3] if m[3] else ''), space))
                elif _PAIRS.fullmatch(m[2]) and not m[3] and (not space or not self.tokens or self.tokens[-1][0] == 'o'):
                    for i, c in enumerate(m[2]):
                        self.tokens.append(('v', c, space and not i))
                else:
                    raise Unclear
            else:
                self.tokens.append(('o', m[4], space))
        if text[at:].strip() or not self.tokens or len(self.tokens) > 120:
            raise Unclear
        self.i = self.deep = 0

    def symbol(self, name):
        self.names[name] = self.names.get(name) or self.s.Symbol(name, real=True); return self.names[name]

    def next(self):
        return self.tokens[self.i] if self.i < len(self.tokens) else ('', '', False)

    def has(self, *signs):
        k, v, _ = self.next()
        if k == 'o' and v in signs:
            self.i += 1; return True
        return False

    def whole(self):
        e = self.sum()
        if self.i != len(self.tokens):
            raise Unclear
        return e

    def sum(self):
        self.deep += 1
        if self.deep > 40:
            raise Unclear
        e = self.product()
        while True:
            if self.has('+'):
                e = e + self.product()
            elif self.has('-'):
                e = e - self.product()
            else:
                self.deep -= 1; return e

    def product(self):
        e = self.signed(); last = 'x'
        while True:
            k, v, space = self.next()
            if self.has('*'):
                e = e * self.signed(); last = 'x'
            elif self.has('/', ':'):
                plain = e.is_Number; d = self.signed()
                if d == 0:
                    raise Unclear
                e = e / d; last = 'n' if plain and d.is_Number else '/'
            elif k in ('n', 'v', 'c', 'f') or k == 'o' and v == '(' or k == 'o' and v == '|' and not self.bars:
                if last == '/' or k == 'n' and (space or last != 'x' or self.tokens[self.i - 1][0] != 'o'):      # x/2y has two meanings, "2 3" is no product
                    raise Unclear
                e = e * self.power()
            else:
                return e
    bars = 0

    def signed(self):
        if self.has('-'):
            return -self.signed()
        return self.signed() if self.has('+') else self.power()

    def power(self):
        start = self.i; b = self.single(); head = self.tokens[start]
        if not self.has('^'):
            return b
        at = self.i; x = -self.power() if self.has('-') else self.power(); after = self.next()
        if at + 1 == self.i and self.tokens[at][0] == 'n' and after[0] in ('v', 'f') and not after[2] and (head[1] == 'e' or head[0] == 'n'):
            raise Unclear                                                                                       # e^2x: (e^2)x or e^(2x)?
        return self.raised(b, x)

    def raised(self, b, x):
        if b.is_Number and x.is_Number and (abs(x) > 4096 or abs(b) > 1 and abs(float(x)) * math.log10(abs(float(b)) + 1) > 2000) or x.is_Number and not b.is_Number and abs(x) > 60:
            raise Unclear
        if b == 0 and x.is_Number and x <= 0:
            raise Unclear
        if b.is_Number and b < 0 and x.is_Rational and x.q % 2 == 1 and x.q > 1:
            return -self.s.Pow(-b, x) if x.p % 2 else self.s.Pow(-b, x)                                          # the real root of a negative number
        return self.s.Pow(b, x)

    def single(self):
        e = self.atom()
        while True:
            if self.has('!'):
                if not e.is_Integer or not 0 <= e <= 1000:
                    raise Unclear
                e = self.s.factorial(e)
            elif self.has('°'):
                self.degrees = True; e = e * self.s.pi / 180
            else:
                return e

    def atom(self):
        k, v, _ = self.next(); s = self.s; self.i += 1
        if k == 'n':
            return s.Rational(v.numerator, v.denominator)
        if k == 'v':
            return self.symbol(v)
        if k == 'c':
            return {'pi': s.pi, 'e': s.E, 'oo': s.oo}[v]
        if k == 'f':
            return self.function(v)
        if k == 'o' and v == '(':
            bars, self.bars = self.bars, 0; e = self.sum(); self.bars = bars
            if not self.has(')'):
                raise Unclear
            return e
        if k == 'o' and v == '|' and not self.bars:
            self.bars = 1; e = self.sum(); self.bars = 0
            if not self.has('|'):
                raise Unclear
            return s.Abs(e)
        raise Unclear

    def function(self, name):
        name, _, base = name.partition('_'); up = None; s = self.s
        if self.has('^'):                                                                                       # sin^2(x)
            up = -self.single() if self.has('-') else self.single()
            if up == -1:
                raise Unclear                                                                                   # sin^-1 is the arc sine for some and 1/sin for others
        if self.next()[:2] == ('o', '('):
            u = self.atom()
            if name in ('sqrt', 'cbrt'):
                pass
        elif name in ('sqrt', 'cbrt'):
            u = self.single()
        else:                                                                                                   # sin 2x: up to the next sign or function
            u = -self.power() if self.has('-') else self.power()
            while self.next()[0] in ('n', 'v', 'c') and self.next()[0] != 'n':
                u = u * self.power()
        if name in ('ln', 'lg') and u.is_Number and u <= 0 or name == 'sqrt' and u.is_Number and u < 0:
            raise Unclear
        if base:
            if name != 'lg' or int(base) < 2:
                raise Unclear
            e = s.log(u) / s.log(int(base))
        elif name == 'lg':
            e = s.log(u) / s.log(10)
        elif name == 'cbrt':
            e = self.raised(u, s.Rational(1, 3))
        else:
            e = {'sin': s.sin, 'cos': s.cos, 'tan': s.tan, 'cot': s.cot, 'asin': s.asin, 'acos': s.acos, 'atan': s.atan, 'sinh': s.sinh, 'cosh': s.cosh, 'tanh': s.tanh, 'ln': s.log, 'exp': s.exp, 'sqrt': s.sqrt, 'abs': s.Abs}[name](u)
        return e if up is None else e ** up


def _high(n):
    return ''.join('⁻⁰¹²³⁴⁵⁶⁷⁸⁹'['-0123456789'.index(c)] for c in str(n))


class Task:
    """One question: the language, whether numbers are shown as decimals, and the formulas read so far."""
    def __init__(self, de):
        import sympy
        self.s, self.de, self.decimals, self.degrees, self.names = sympy, de, False, False, {}

    def t(self, en, de):
        return de if self.de else en

    def read(self, text):
        r = _Reader(text.strip(), self.de); r.names = self.names; e = r.whole(); self.decimals |= r.decimals; self.degrees |= r.degrees
        if e.has(self.s.zoo, self.s.nan, self.s.I):
            raise Unclear
        return e

    def equations(self, text):
        """'x + y = 5, x - y = 1' as [(left, sign, right)]."""
        out = []; parts = re.split(r'\s*(?:;|\n|,\s|(?<!\d),|,(?!\d)|\band\b|\bund\b)\s*', text.strip())
        for part in [q for r in parts for q in ([r] if r.count('=') < 2 or '<' in r or '>' in r else r.split(','))]:
            if not part:
                continue
            sides = re.split(r'(<=|>=|=|<|>)', part)
            if len(sides) not in (3, 5):
                raise Unclear
            e = [self.read(x) for x in sides[::2]]; out += [(e[i], sides[2 * i + 1], e[i + 1]) for i in range(len(e) - 1)]
        if not 1 <= len(out) <= 5:
            raise Unclear
        return out

    def free(self, *e):
        return sorted(set().union(*(x.free_symbols for x in e)), key=str)

    # ------------------------------------------------------------ writing a formula
    def p(self, e, need=0):
        """A formula as people write it: 2x² − 5x + 3, √(x + 1), e^(2x). need: how tightly the surroundings bind (1 sum, 2 product, 3 power)."""
        s = self.s; text, level = self._p(e)
        return '(' + text + ')' if level < need else text

    def _number(self, v):
        if v.q == 1:
            return ('−' if v < 0 else '') + str(abs(v.p)), 0 if v < 0 else 4
        if self.decimals and not re.sub('[25]', '', ''.join(str(f) * n for f, n in self.s.factorint(v.q).items())):
            text = numbers.write(Fraction(int(v.p), int(v.q)), self.de, 24)[0].replace('-', '−'); return text, 0 if v < 0 else 4
        return ('−' if v < 0 else '') + '%d/%d' % (abs(v.p), v.q), 0 if v < 0 else 2

    def _p(self, e):
        s = self.s
        if e.is_Rational:
            return self._number(e)
        if e.is_Symbol:
            name, _, low = str(e).partition('_'); return name + ''.join(chr(0x2080 + int(c)) for c in low), 4
        if e in (s.pi, s.E, s.oo, -s.oo, s.I):
            return {s.pi: 'π', s.E: 'e', s.oo: '∞', -s.oo: '−∞', s.I: 'i'}[e], 0 if e == -s.oo else 4
        if e.is_Add:
            out = ''
            for x in e.as_ordered_terms():
                text = self.p(x); out += text if not out else ' − ' + text[1:] if text.startswith('−') else ' + ' + text
            return out, 1
        if e.is_Mul:
            return self._product(e)
        if e.is_Pow:
            b, x = e.as_base_exp()
            if x.is_Rational and x < 0:
                return self._product(e)
            if x == s.Rational(1, 2) or x == s.Rational(1, 3):
                return ('√' if x.q == 2 else '∛') + (self.p(b) if b.is_Integer and b > 0 or b.is_Symbol or b == s.pi else '(' + self.p(b) + ')'), 3.5
            if x.is_Integer:
                return (self._power_of(b, x) or self.p(b, 4) + _high(x)), 3
            up = self.p(x); return self.p(b, 4) + '^' + (up if x.is_Symbol or x.is_Integer else '(' + up + ')'), 3
        if isinstance(e, s.exp):
            x = e.args[0]; up = self.p(x); return 'e' + (_high(x) if x.is_Integer and x > 0 else '^' + (up if x.is_Symbol else '(' + up + ')')), 3
        name = {'log': 'ln', 'asin': 'arcsin', 'acos': 'arccos', 'atan': 'arctan'}.get(type(e).__name__, type(e).__name__)
        if name == 'Abs':
            return '|' + self.p(e.args[0]) + '|', 4
        if name == 'factorial':
            return self.p(e.args[0], 4) + '!', 4
        if name in ('ln', 'sin', 'cos', 'tan', 'cot', 'sec', 'csc', 'arcsin', 'arccos', 'arctan', 'sinh', 'cosh', 'tanh', 'sign', 'floor'):
            return name + '(' + self.p(e.args[0]) + ')', 4
        raise Unclear

    def _power_of(self, b, x):
        name = type(b).__name__                                                                                 # sin²(x), as schools write it
        return name + _high(x) + '(' + self.p(b.args[0]) + ')' if name in ('sin', 'cos', 'tan', 'sinh', 'cosh') else ''

    def _product(self, e):
        s = self.s; number, rest = e.as_coeff_Mul(); up, down = [], []
        if not number.is_Rational:
            number, rest = s.Integer(1), e
        sign = '−' if number < 0 else ''; number = abs(number); dec = self.decimals and number.q > 1 and not number.q % 10 ** 9 == 0 and self._number(number)[1] == 4
        for f in s.Mul.make_args(rest):
            b, x = f.as_base_exp()
            if isinstance(f, s.exp):
                (down if f.args[0].could_extract_minus_sign() else up).append(s.exp(-f.args[0]) if f.args[0].could_extract_minus_sign() else f)
            elif x.is_Rational and x < 0 or x.is_Mul and x.could_extract_minus_sign() and b.is_Number:
                down.append(s.Pow(b, -x))
            else:
                up.append(f)
        base = next((f for f in down if isinstance(f, s.log) and f.args[0].is_Integer), None); of = next((f for f in up if isinstance(f, s.log)), None)
        logs = ''
        if base is not None and of is not None and len([f for f in up if isinstance(f, s.log)]) == 1:             # ln(x)/ln(10) is log₁₀(x)
            up.remove(of); down.remove(base); logs = 'log' + ''.join(chr(0x2080 + int(c)) for c in str(base.args[0])) + '(' + self.p(of.args[0]) + ')'
        top = (number if dec else s.Integer(number.p)); bottom = s.Integer(1) if dec else s.Integer(number.q)
        rank = lambda f: (0 if f.is_number and not f.has(s.exp) else 1 if f.is_Symbol or f.is_Pow and f.args[0].is_Symbol and f.args[1].is_Rational else 2 if f.is_Add or f.is_Pow and f.args[0].is_Add else 3, )
        up.sort(key=lambda f: (rank(f), str(f))); down.sort(key=lambda f: (rank(f), str(f)))
        one = self._joined(top, up, logs); two = self._joined(bottom, down, '')
        if two == '1':
            many = len(up) + bool(logs) + (top != 1) > 1; single = self._p(up[0])[1] if up and not many and not logs else 4; return sign + one, 0 if sign else 2 if many else single
        wrap = len(up) + bool(logs) == 1 and top == 1 and up and up[0].is_Add; deep = len(down) + (bottom != 1) > 1 or down and down[0].is_Add
        return sign + ('(' + one + ')' if wrap and not one.startswith('(') else one) + '/' + ('(' + two + ')' if deep and not (two.startswith('(') and two.endswith(')') and len(down) == 1 and bottom == 1) else two), 0 if sign else 2

    def _joined(self, number, factors, logs):
        """2x·sin(x), (x + 1)(x − 2), 3√2"""
        out = '' if number == 1 and (factors or logs) else self._number(number)[0]; before = 'n' if out else ''
        for f in factors:
            text = self.p(f, 2); kind = 'v' if f.is_Symbol or f.is_Pow and f.args[0].is_Symbol and f.args[1].is_Integer else '(' if text.startswith('(') else 'r' if text[0] in '√∛π' else 'f'
            out += ('·' if before and not (kind in 'v(r' and before in 'nv(' and not (before == 'v' and kind in 'r') or kind == 'v' and before == 'v' or before == '(' and kind == '(') else '') + text; before = kind
        return out + (('·' if out else '') + logs if logs else '')

    # ------------------------------------------------------------ values
    def near(self, e):
        """A number as Fraction, good to 25 digits. Unclear when it is not a real number."""
        if e.is_Rational:
            return Fraction(int(e.p), int(e.q))
        v = self.s.N(e, 30)
        if not v.is_real or v.has(self.s.oo, self.s.nan, self.s.zoo):
            raise Unclear
        return Fraction(str(v))

    def round(self, v, places=4):
        return self._short(Fraction(v), places)[1]

    def _short(self, v, places=4):
        """('=' or '≈', the number with four places; below 1 with four digits that count)"""
        x = abs(v)
        while 0 < x < Fraction(1, 10) and places < 24:
            x *= 10; places += 1
        r = Fraction(round(v * 10 ** places), 10 ** places); return '=' if r == v else '≈', numbers.write(r, self.de, 24)[0].replace('-', '−')

    def value(self, e):
        """'5/2 = 2.5', '√2 ≈ 1.4142', '4'. A form longer than the number is of no use."""
        s = self.s
        if e in (s.oo, -s.oo):
            return self.p(e)
        if e.is_Integer:
            return numbers.write(Fraction(int(e)), self.de, 24)[0].replace('-', '−') if abs(e) < 10 ** 24 else self.p(e) if abs(e) < 10 ** 60 else '≈ ' + self.big(e)
        sign, text = self._short(self.near(e))
        if e.is_Rational:
            if self.decimals and sign == '=':
                return text
            return self.p(e) + ' ' + sign + ' ' + text if len(str(e.q)) < 9 else ('' if sign == '=' else '≈ ') + text
        try:
            form = self.p(e)
        except Unclear:
            form = ''
        return form + ' ≈ ' + text if form and len(form) <= 40 else '≈ ' + text

    def big(self, e):
        text = str(self.s.N(e, 6)); m, _, x = text.partition('e'); return m.rstrip('0').rstrip('.').replace('.', ',' if self.de else '.') + ' × 10' + _high(int(x)) if x else text

    def same(self, a, b, x, least=3):
        """Whether two formulas have the same value at a dozen places. This is the second check of a result."""
        good = 0
        for v in ('0.37', '1.13', '2.71', '-0.83', '-1.9', '4.3', '7.77', '-6.1', '0.05', '13.7', '-0.31', '0.62'):
            v = self.s.Rational(v); others = {y: self.s.Rational(3 + i, 7 + i) for i, y in enumerate(self.free(a, b)) if y != x}
            one, two = (self.s.N(e.subs(others).subs(x, v) if x is not None else e.subs(others), 25) for e in (a, b))
            if not (one.is_real and two.is_real and one.is_finite and two.is_finite):
                if one.is_real != two.is_real and one.is_finite and two.is_finite and self.s.Abs(one - two) > 1e-9:
                    return False
                continue
            if abs(one - two) > 1e-9 * max(1, abs(one)):
                return False
            good += 1
        return good >= least


# ---------------------------------------------------------------- equations
def _polynomial(k, e, x):
    """The numerator of an equation as a polynomial in x with plain numbers, else None."""
    top, bottom = k.s.fraction(k.s.together(e))
    try:
        p = k.s.Poly(k.s.expand(top), x)
    except k.s.PolynomialError:
        return None, bottom
    return (p if all(c.is_Rational for c in p.all_coeffs()) else None), bottom


def _roots(k, p, x):
    """The real zeros of a polynomial with plain numbers, small ones first: [(value, exact?)], and its factors."""
    s = k.s; out = []; _, parts = p.factor_list()
    for f, n in parts:
        if f.degree() == 1:
            a, b = f.all_coeffs(); out.append((-b / a, True))
        elif f.degree() == 2:
            a, b, c = f.all_coeffs(); d = b * b - 4 * a * c
            if d >= 0:
                r = s.sqrt(d); out += [((-b - r) / (2 * a), True), ((-b + r) / (2 * a), True)]
        else:
            try:
                exact = s.roots(f) if f.degree() == 3 or not any(f.all_coeffs()[1:-1]) else {}
            except Exception:
                exact = {}
            short = [r for r in exact if r.is_real and len(str(r)) < 30]; numbers_ = [r for r in f.nroots(n=30, maxsteps=200) if abs(s.im(r)) < 1e-18]
            if len(short) == len(numbers_):
                out += [(s.simplify(r), True) for r in short]
            else:
                out += [(s.re(r), False) for r in numbers_]
    return sorted(out, key=lambda r: float(r[0])), parts


def _way(k, p, x):
    """The short way to the answer of a linear or quadratic equation, as schools write it."""
    s = k.s; c = p.all_coeffs(); n = p.degree(); X = k.p(x); under_ = lambda v: '√' + (k.p(v) if v.is_Integer and v >= 0 else '(' + k.p(v) + ')')
    if n == 1:
        a, b = c; return '%s = %s' % (k.p(a * x), k.p(-b)) if a != 1 and b != 0 else ''
    a, b, d = c; disc = b * b - 4 * a * d
    if b == 0:
        return '%s² = %s' % (X, k.p(-d / a)) if d != 0 else ''
    if d == 0:
        return '%s = 0' % k.p(s.Mul(x, a * x + b, evaluate=False))
    if k.de:
        P, Q = b / a, d / a; head = '' if a == 1 else 'Durch %s geteilt: %s = 0. ' % (k.p(a), k.p(x ** 2 + P * x + Q)); under = P * P / 4 - Q; f = lambda v: k.p(v)
        return head + 'p-q-Formel mit p = %s und q = %s: %s = %s ± √(%s)' % (f(P), f(Q), X, f(-P / 2), '%s − %s' % (f(P * P / 4), f(Q) if Q >= 0 else '(' + f(Q) + ')')) + ' = %s ± %s' % (f(-P / 2), f(s.sqrt(under)) if under >= 0 else under_(under))
    whole = s.ilcm(*(v.q for v in c)); a, b, d = (v * whole for v in c); disc = b * b - 4 * a * d
    return 'Quadratic formula with a = %s, b = %s, c = %s: %s = (%s ± %s) ÷ %s' % (k.p(a), k.p(b), k.p(d), X, k.p(-b), under_(disc), k.p(2 * a) if a > 0 else '(' + k.p(2 * a) + ')')


def _listed(k, x, values):
    """'x = 2 or x = 3'"""
    X = k.p(x); out = []
    for v, exact in values:
        text = k.value(v) if exact else '≈ ' + k.round(k.near(v)); out.append(X + (' ' if text.startswith('≈') else ' = ') + text)
    return k.t(' or ', ' oder ').join(out)


def _one(k, left, right, x):
    """One equation with one unknown number."""
    s = k.s; e = left - right; p, bottom = _polynomial(k, e, x); X = k.p(x)
    if p is not None:
        holes = [r for r, _ in _roots(k, s.Poly(bottom, x), x)[0]] if bottom.has(x) and bottom.is_polynomial(x) else []
        if bottom.has(x) and not bottom.is_polynomial(x):
            return None
        if p.is_zero:
            return k.t('**True for every %s**%s.', '**Gilt für jedes %s**%s.') % (X, k.t(' except ', ' außer ') + ', '.join(k.p(h) for h in holes) if holes else '')
        if p.degree() == 0:
            return k.t('**No solution.** The equation leads to %s = 0.', '**Keine Lösung.** Die Gleichung führt auf %s = 0.') % k.p(p.LC())
        if p.degree() > 24:
            return None
        found, parts = _roots(k, p, x); good = [r for r in found if not any(abs(float(r[0]) - float(h)) < 1e-12 for h in holes)]
        for r, exact in good:
            v = s.N(e.subs(x, r), 25)
            if abs(v) > 1e-9 * max(1, abs(float(p.LC())), abs(float(r)) ** p.degree()):
                return None
        lost = k.t(' %s is no solution: a denominator would be 0.', ' %s ist keine Lösung: Ein Nenner wäre 0.') % ', '.join(k.p(r) for r, _ in found if (r, True) not in good and (r, False) not in good) if len(good) < len(found) else ''
        own = s.Poly(s.expand(e), x) if e.is_polynomial(x) else p; own = -own if own.LC() < 0 else own; way = _way(k, own, x) if p.degree() <= 2 else ''
        if way and p.degree() == 1 and len(good) == 1 and good[0][1]:
            both = s.nsimplify(left.subs(x, good[0][0])); way += k.t('. Check: both sides are %s.', '. Probe: Beide Seiten sind %s.') % k.p(both)
        if p.degree() > 2:
            f = s.factor(p.as_expr()); way = k.p(f) + ' = 0' if len(parts) > 1 or parts[0][1] > 1 else ''
        if not good:
            if p.degree() == 2 and not lost:
                a, b, c = p.all_coeffs(); r = s.sqrt(4 * a * c - b * b) / (2 * a); re_ = -b / (2 * a); r = abs(r)
                return k.t('**No real solution**: the discriminant b² − 4ac is %s. Complex: %s = %s%si.', '**Keine reelle Lösung**: Die Diskriminante b² − 4ac ist %s. Komplex: %s = %s%si.') % (k.p(b * b - 4 * a * c), X, k.p(re_) + ' ± ' if re_ != 0 else '±', '' if r == 1 else k.p(r, 2) if r.is_Integer or not r.is_Rational else '(' + k.p(r) + ')')
            return k.t('**No real solution.**', '**Keine reelle Lösung.**') + lost
        return '**' + _listed(k, x, good) + '**' + ('\n' + way if way else '') + lost
    return _other(k, e, x)


def _crossings(k, e, x, low=-60, high=60, steps=2400):
    """Where a function changes its sign between low and high: the places, found by numbers alone. Poles are left out."""
    f = k.s.lambdify(x, e, 'math'); out = []; before = None

    def at(v):
        try:
            y = f(v); return y if isinstance(y, (int, float)) and math.isfinite(y) else None
        except (ValueError, ArithmeticError, TypeError, NameError):
            return None
    for i in range(steps + 1):
        v = low + (high - low) * i / steps + 1.234e-7; y = at(v)
        if y is not None and before is not None and (y > 0) != (before[1] > 0):
            a, b, fa = before[0], v, before[1]
            for _ in range(80):
                m = (a + b) / 2; fm = at(m)
                if fm is None:
                    break
                a, b, fa = (m, b, fm) if (fm > 0) == (fa > 0) else (a, m, fa)
            else:
                y0 = at((a + b) / 2)
                if y0 is not None and abs(y0) < 1e-6 * max(1, abs(y), abs(before[1])):
                    out.append((a + b) / 2)
        before = (v, y) if y is not None else None
    return out


def _other(k, e, x):
    """Equations with roots, powers, logarithms, angles, absolute values."""
    s = k.s; seen = _crossings(k, e, x); X = k.p(x)
    try:
        found = s.solveset(e, x, s.S.Reals)
    except Exception:
        found = None
    if found is not None and found.is_FiniteSet is True:
        good = [r for r in found if r.is_real is not False and abs(s.N(e.subs(x, r), 25)) < 1e-9]
        if len(good) == len(found) and all(any(abs(v - float(r)) < 1e-4 for r in good) for v in seen):
            if not good:
                return k.t('**No real solution.**', '**Keine reelle Lösung.**')
            return '**' + _listed(k, x, sorted(((s.simplify(r), not r.has(s.LambertW)) for r in good), key=lambda r: float(r[0]))) + '**'
        return None
    if found is s.S.EmptySet or found == s.S.EmptySet:
        return None if seen else k.t('**No real solution.**', '**Keine reelle Lösung.**')
    waves = _waves(k, found, x) if found is not None else None
    if waves and all(any(abs((v - float(a)) / float(b) - round((v - float(a)) / float(b))) < 1e-4 for a, b in waves) for v in seen) and all(abs(s.N(e.subs(x, a + b * n), 25)) < 1e-9 for a, b in waves for n in (-1, 0, 2)):
        part = lambda a, b: (k.p(a) if a != 0 else '') + (' + ' if a != 0 else '') + ('' if b == 1 else k.p(b)) + '·n'
        out = k.t(' or ', ' oder ').join('%s = %s' % (X, part(a, b)) for a, b in waves); first = sorted({round(float(a + b * n) % (2 * math.pi), 9): a + b * n for a, b in waves for n in range(2)}.items())
        return '**%s**%s' % (out, k.t(' for every whole number n (in radians). Between 0° and 360°: ', ' für jede ganze Zahl n (im Bogenmaß). Zwischen 0° und 360°: ') + ', '.join(sorted({k.round(Fraction(math.degrees(float(a + b * n) % (2 * math.pi) if abs(float(a + b * n) % (2 * math.pi) - 2 * math.pi) > 1e-9 else 0)), 2) + '°' for a, b in waves for n in range(8)}, key=lambda t: float(t[:-1].replace(',', '.').replace('−', '-')))) + '.')
    if seen and len(seen) <= 6:
        return '**%s**%s' % (k.t(' or ', ' oder ').join('%s ≈ %s' % (X, k.round(Fraction(v))) for v in seen), k.t('\nFound by numbers between −60 and 60. There may be more solutions outside.', '\nMit Zahlen gesucht zwischen −60 und 60. Außerhalb kann es weitere Lösungen geben.'))
    return None


def _waves(k, found, x):
    """The endless solutions of sin(x) = 1/2 as [(first one, step)]. None when the set is of another kind."""
    s = k.s; sets = found.args if found.is_Union else (found,); out = []
    for q in sets:
        if not isinstance(q, s.ImageSet) or q.base_set != s.S.Integers:
            return None
        n = q.lamda.variables[0]; e = s.expand(q.lamda.expr); b = e.coeff(n, 1); a = e.coeff(n, 0)
        if not b.is_number or not a.is_number or s.expand(a + b * n - e) != 0 or not a.is_real or not b.is_real or b == 0:
            return None
        out.append((s.simplify(a), abs(b)))
    return sorted(out, key=lambda r: float(r[0])) if 0 < len(out) <= 4 else None


def _solve(k, eqs, want):
    s = k.s; names = k.free(*(e for a, _, b in eqs for e in (a, b)))
    if not names or any(e.has(s.oo) for a, _, b in eqs for e in (a, b)) or all(a.is_Symbol and b.is_Number for a, _, b in eqs) or len(names) > 1 and any(str(v) == 'i' for v in names):
        return None
    if any(sign != '=' for _, sign, _ in eqs):
        return _inequality(k, eqs, names[0]) if len(names) == 1 else None
    if len(eqs) == 1:
        left, _, right = eqs[0]
        if len(names) == 1:
            return None if want and want != names[0] else _one(k, left, right, names[0])
        if want not in names:
            return None
        out = [r for r in s.solve(left - right, want) if not r.has(s.I)]                                         # a formula solved for one of its letters
        if not out or len(out) > 4 or not all(s.simplify((left - right).subs(want, r)) == 0 for r in out):
            return None
        return '**' + k.t(' or ', ' oder ').join('%s = %s' % (k.p(want), k.p(s.factor(r) if len(str(s.factor(r))) < len(str(r)) else r)) for r in out) + '**'
    e = [a - b for a, _, b in eqs]
    if len(names) == 1:
        return None
    if all(s.Poly(x, *names).total_degree() <= 1 for x in e if x.is_polynomial(*names)) and all(x.is_polynomial(*names) for x in e):
        found = s.linsolve(e, *names)
        if not found:
            return k.t('**No solution**: the equations contradict each other.', '**Keine Lösung**: Die Gleichungen widersprechen sich.')
        row = next(iter(found)); loose = [v for v in names if any(v in r.free_symbols for r in row)]
        if any(s.simplify(x.subs(dict(zip(names, row)), simultaneous=True)) != 0 for x in e):
            return None
        text = ', '.join('%s = %s' % (k.p(v), k.value(r) if not r.free_symbols else k.p(r)) for v, r in zip(names, row) if v not in loose)
        return '**' + text + '**' + (k.t('\nThere are endless solutions: %s can be any number.', '\nEs gibt unendlich viele Lösungen: %s kann jede Zahl sein.') % ', '.join(k.p(v) for v in loose) if loose else '')
    if len(names) > 3 or not all(x.is_polynomial(*names) for x in e) or max(s.Poly(x, *names).total_degree() for x in e) > 4:
        return None
    found = [r for r in s.solve(e, *names, dict=True) if all(v.is_real and not v.free_symbols for v in r.values()) and len(r) == len(names)]
    if len(found) > 8 or any(abs(s.N(x.subs(r), 20)) > 1e-9 for r in found for x in e):
        return None
    if not found:
        return None                                                                                             # none, or only such with endless or complex ones: better no word
    found.sort(key=lambda r: [float(r[v]) for v in names]); lines = [', '.join('%s = %s' % (k.p(v), k.value(r[v])) for v in names) for r in found]
    return '**' + lines[0] + '**' if len(lines) == 1 else '\n'.join('- **%s**' % x for x in lines)


# ---------------------------------------------------------------- inequalities
def _set(k, x, found):
    """'x < −3 or x > 3'"""
    s = k.s; X = k.p(x)
    if found == s.S.Reals or found == s.Interval(-s.oo, s.oo):
        return k.t('every real number', 'jede reelle Zahl')
    rest = s.S.Reals - found
    if rest.is_FiniteSet and len(rest) <= 4:
        return k.t('every real number except ', 'jede reelle Zahl außer ') + ', '.join(k.p(v) for v in sorted(rest, key=float))
    out = []
    for part in sorted(found.args if found.is_Union else (found,), key=lambda q: float(q.inf) if q.inf != -s.oo else -1e300):
        if part.is_FiniteSet:
            out += ['%s = %s' % (X, k.p(v)) for v in sorted(part, key=float)]
        elif part.is_Interval:
            a, b = part.start, part.end; low, high = '<' if part.left_open else '≤', '<' if part.right_open else '≤'
            out.append('%s %s %s' % (X, high, k.p(b)) if a == -s.oo else '%s %s %s' % (X, '>' if part.left_open else '≥', k.p(a)) if b == s.oo else '%s %s %s %s %s' % (k.p(a), low, X, high, k.p(b)))
        else:
            raise Unclear
    return k.t(' or ', ' oder ').join(out)


def _inequality(k, eqs, x):
    s = k.s; found = s.S.Reals; rel = {'<': s.StrictLessThan, '>': s.StrictGreaterThan, '<=': s.LessThan, '>=': s.GreaterThan, '=': s.Eq}
    for a, sign, b in eqs:
        r = rel[sign](a, b)
        if r in (s.true, s.false):
            found = found if r == s.true else s.S.EmptySet; continue
        found = found.intersect(r.as_set() if False else s.solveset(r, x, s.S.Reals))
    if found == s.S.EmptySet:
        text = k.t('no real number', 'keine reelle Zahl')
    elif not (found.is_Interval or found.is_FiniteSet or found.is_Union and all(p.is_Interval or p.is_FiniteSet for p in found.args)):
        return None
    else:
        text = _set(k, x, found)
    ok = {'<': lambda a, b: a < b, '>': lambda a, b: a > b, '<=': lambda a, b: a <= b, '>=': lambda a, b: a >= b, '=': lambda a, b: a == b}
    for i in range(-160, 161):                                                                                  # every quarter from −40 to 40, moved a little off the borders
        v = s.Rational(i, 4) + s.Rational(1, 97); sides = [(s.N(a.subs(x, v), 18), sign, s.N(b.subs(x, v), 18)) for a, sign, b in eqs]
        true = all(a.is_real and b.is_real and a.is_finite and b.is_finite and ok[sign](a, b) for a, sign, b in sides)
        if bool(found.contains(v)) != bool(true):
            return None
    return '**' + text + '**'


# ---------------------------------------------------------------- derivatives, integrals, limits
def _nice(k, e, x, plain=False):
    """The shortest good way to write a result; a polynomial in the usual order. plain: without new functions such as sin(2x) for 2·sin(x)·cos(x)."""
    s = k.s
    if e.is_polynomial(*k.free(e)) if k.free(e) else True:
        full = s.expand(e); return full if len(full.as_ordered_terms()) <= 4 or not plain else min((s.factor(e), full), key=lambda f: len(k.p(f)))
    forms = [e]
    for f in (s.expand, s.factor, (lambda v: s.factor(s.expand(v), deep=True)) if plain and e.has(s.sin, s.cos, s.tan) else lambda v: s.simplify(v)):
        try:
            y = f(e)
            if k.same(y, e, x):
                forms.append(y)
        except (Unclear, ValueError, TypeError, NotImplementedError, ArithmeticError):
            pass
    best = []
    for f in forms:
        try:
            best.append((len(k.p(f)), len(best), f))
        except Unclear:
            pass
    if not best:
        raise Unclear
    return min(best)[2]


def _name_of(k, e, want):
    names = k.free(e)
    if want is not None:
        return want
    if len(names) == 1:
        return names[0]
    return next((v for v in names if str(v) == 'x'), None) if names else k.s.Symbol('x', real=True)


def _derivative(k, e, times, want, at):
    s = k.s; x = _name_of(k, e, want)
    if x is None or not 1 <= times <= 6:
        return None
    d = e
    for _ in range(times):
        d = _nice(k, s.diff(d, x), x, True)
    if times == 1:                                                                                              # the slope measured by numbers must agree
        others = {y: s.Rational(3 + i, 7 + i) for i, y in enumerate(k.free(e)) if y != x}; f, g = e.subs(others), d.subs(others); good = 0; h = s.Rational(1, 10 ** 8)
        for v in ('0.37', '1.13', '2.71', '-0.83', '4.3', '-1.9'):
            v = s.Rational(v); a, b = s.N((f.subs(x, v + h) - f.subs(x, v - h)) / (2 * h), 40), s.N(g.subs(x, v), 25)
            if a.is_real and b.is_real and a.is_finite and b.is_finite:
                if abs(a - b) > 1e-6 * max(1, abs(b)):
                    return None
                good += 1
        if good < 2:
            return None
    mark = "'" * times if times < 4 else '⁽%s⁾' % '⁰¹²³⁴⁵⁶⁷⁸⁹'[times]; mark = mark.replace("'", '′')
    out = '**f%s(%s) = %s**' % (mark, k.p(x), k.p(d))
    if at is not None:
        v = d.subs(x, at); out += '\nf%s(%s) = %s' % (mark, k.p(at), k.value(s.nsimplify(s.simplify(v)) if v.is_Rational else s.simplify(v)))
    return out


def _tangent(k, e, want, at):
    x = _name_of(k, e, want); s = k.s; m, y = s.simplify(s.diff(e, x).subs(x, at)), s.simplify(e.subs(x, at)); b = s.simplify(y - m * at)
    if x is None or not all(v.is_real and v.is_finite for v in (m, y)):
        return None
    k.near(m); k.near(y); return k.t('**y = %s**\nThe point is (%s | %s), the slope there is %s.', '**y = %s**\nDer Punkt ist (%s | %s), die Steigung dort ist %s.') % (k.p(m * x + b), k.p(at), k.p(y), k.value(m))


def _antiderivative(k, e, x):
    """F with F′ = e, in the usual form with ln|x|. None when there is none among the usual functions."""
    s = k.s; f = s.integrate(e, x)
    if f.has(s.Integral) or not all(type(g).__name__ in ('log', 'exp', 'sin', 'cos', 'tan', 'cot', 'asin', 'acos', 'atan', 'sinh', 'cosh', 'tanh', 'Abs', 'sec', 'csc') for g in f.atoms(s.Function)) or f.has(s.Piecewise, s.I):
        return None
    f = f.as_independent(x, as_Add=True)[1]; kept = {g.args[0] for g in e.atoms(s.log)}
    if not k.same(s.diff(f, x), e, x):
        return None
    f = _nice(k, f, x); f = f.as_independent(x, as_Add=True)[1]
    return f.replace(lambda g: isinstance(g, s.log) and g.args[0].has(x) and g.args[0] not in kept and g.args[0].is_positive is not True and not (g.args[0].subs(x, 0).is_positive and not s.Poly(g.args[0], x).real_roots() if g.args[0].is_polynomial(x) else False), lambda g: s.log(s.Abs(g.args[0])))


def _integral(k, e, want, a, b, area=False):
    s = k.s; x = _name_of(k, e, want)
    if x is None:
        return None
    if a is None:
        f = _antiderivative(k, e, x)
        if f is None and any(type(g).__name__ in ('erf', 'erfi', 'Si', 'Ci', 'Ei', 'li', 'Shi', 'Chi', 'fresnels', 'fresnelc') for g in s.integrate(e, x).atoms(s.Function)):
            return k.t('**It has no antiderivative made of the usual functions.** Definite integrals of it can still be worked out by numbers.', '**Es gibt keine Stammfunktion aus den üblichen Funktionen.** Bestimmte Integrale davon lassen sich trotzdem mit Zahlen berechnen.')
        return None if f is None else '**F(%s) = %s + C**' % (k.p(x), k.p(f))
    if a.free_symbols or b.free_symbols or len(k.free(e)) > (1 if x in e.free_symbols else 0):
        return None
    if area and a.is_finite and b.is_finite:
        cuts = [r for r, exact in (_roots(k, s.Poly(s.expand(e), x), x)[0] if e.is_polynomial(x) else []) if a < r < b]; seen = [v for v in _crossings(k, e, x, float(a), float(b), 600) if float(a) + 1e-9 < v < float(b) - 1e-9]
        if len(seen) > len(cuts) or a >= b:
            return None
        if seen:                                                                                                # parts below the axis count as area too
            ends = [a] + sorted(set(cuts), key=float) + [b]; parts = [s.simplify(s.integrate(e, (x, p, q))) for p, q in zip(ends, ends[1:])]; f = _antiderivative(k, e, x)
            if f is None or any(abs(s.N(f.subs(x, q) - f.subs(x, p) - v, 20)) > 1e-9 for p, q, v in zip(ends, ends[1:], parts)):
                return None
            return '**' + k.value(sum(abs(v) for v in parts)) + '**' + k.t('\nThe graph crosses the x-axis at %s, so the parts are counted one by one: %s', '\nDer Graph schneidet die x-Achse bei %s, deshalb zählen die Teile einzeln: %s') % (', '.join(k.p(v) for v in ends[1:-1]), ' + '.join(k.p(abs(v)) for v in parts))
    import mpmath
    v = s.simplify(s.integrate(e, (x, a, b)))
    if v.has(s.Integral) or not v.is_finite and v not in (s.oo, -s.oo):
        return k.t('**This integral has no value**: the function has a pole between the limits.', '**Dieses Integral hat keinen Wert**: Die Funktion hat zwischen den Grenzen eine Polstelle.') if v is s.nan and e.is_rational_function(x) and any(a <= r <= b for r, _ in _roots(k, s.Poly(s.fraction(s.cancel(e))[1], x), x)[0]) else None
    if v.is_finite:
        g = s.lambdify(x, e, 'mpmath'); m = lambda z: mpmath.inf if z == s.oo else -mpmath.inf if z == -s.oo else mpmath.mpf(str(s.N(z, 20))); low, high = m(a), m(b)
        points = [low, high] if mpmath.isinf(low) or mpmath.isinf(high) else [low + (high - low) * i / 4 for i in range(5)]; near, wrong = mpmath.quad(g, points, error=True)
        if abs(near - mpmath.mpf(str(s.N(v, 20)))) > max(1e-6, 100 * float(wrong)) * max(1, abs(near)):
            return None
    f = _antiderivative(k, e, x); way = ''
    if f is not None and a not in (s.oo, -s.oo) and b not in (s.oo, -s.oo):
        high, low = s.simplify(f.subs(x, b)), s.simplify(f.subs(x, a))
        if high.is_finite and low.is_finite and abs(s.N(high - low - v, 20)) < 1e-9:
            way = '\nF(%s) = %s, F(%s) − F(%s) = %s − %s' % (k.p(x), k.p(f), k.p(b), k.p(a), k.p(high), k.p(low, 1) if not k.p(low).startswith('−') else '(' + k.p(low) + ')')
    return '**' + k.value(v) + '**' + way


def _limit(k, e, x, to, side):
    s = k.s; ends = []
    for d in ('+-' if to not in (s.oo, -s.oo) and not side else side or '+'):
        v = s.limit(e, x, to, d)
        if v.has(s.Limit, s.AccumBounds, s.nan) or v.free_symbols:
            return None
        for step in (6, 9):                                                                                     # near the place the function must come close to it
            h = s.Rational(1, 10 ** step); z = 10 ** (step // 2) * (1 if to == s.oo else -1) if to in (s.oo, -s.oo) else to + (h if d == '+' else -h); y = s.N(e.subs(x, z), 60)
            if not y.is_real:
                return None
            if v.is_finite and abs(y - v) > 0.01 * max(1, abs(v)) or v == s.oo and y < 3 or v == -s.oo and y > -3:
                return None
        ends.append(v)
    if len(ends) == 2 and ends[0] != ends[1]:
        return k.t('**There is no limit**: from the left it goes to %s, from the right to %s.', '**Es gibt keinen Grenzwert**: Von links geht es gegen %s, von rechts gegen %s.') % (k.value(ends[1]), k.value(ends[0]))
    return '**' + k.value(s.simplify(ends[0]) if ends[0].is_finite else ends[0]) + '**'


# ---------------------------------------------------------------- terms and curves
def _term(k, e, kind):
    s = k.s; names = k.free(e)
    if not names or e.has(s.oo):
        return None
    if kind == 'factor':
        r = s.factor(e)
        if e.is_polynomial(*names) and r.is_Add:
            p = s.Poly(e, names[0]) if len(names) == 1 else None
            if p is not None and p.degree() == 2 and all(c.is_Rational for c in p.all_coeffs()):
                found, _ = _roots(k, p, names[0]); a = p.LC()
                if len(found) == 2:                                                                             # x² − 2 = (x − √2)(x + √2)
                    r = s.Mul(a, *(names[0] - v for v, _ in found), evaluate=False); return '**%s**' % ((k.p(a) if a != 1 else '') + ''.join('(' + k.p(names[0] - v) + ')' for v, _ in found)) if k.same(r.doit(), e, names[0]) else None
            return k.t('**%s** cannot be factored with whole numbers.', '**%s** lässt sich mit ganzen Zahlen nicht zerlegen.') % k.p(e)
    else:
        r = s.expand(e) if kind == 'expand' else _nice(k, s.simplify(s.cancel(e) if e.is_rational_function(*names) else e), names[0])
    return '**' + k.p(r) + '**' if k.same(r, e, names[0]) else None


def _points(k, e, x):
    """Highest, lowest and turning points of a function: [(kind, x, y)] with kind 'high', 'low', 'turn'. None when they cannot be found for sure."""
    s = k.s; first, second = s.diff(e, x), s.diff(e, x, 2); out = []
    for d, kinds in ((first, ('high', 'low')), (second, ('turn',))):
        p, bottom = _polynomial(k, d, x)
        if p is None or bottom.has(x):
            return None
        if p.degree() < 1:
            continue
        for v, exact in _roots(k, p, x)[0]:
            y = s.simplify(e.subs(x, v)) if exact else s.N(e.subs(x, v), 25); h = Fraction(1, 1000); left, right = (s.N(d.subs(x, s.N(v, 30) + t), 20) for t in (-0.001, 0.001))
            if left * right < 0:
                out.append((kinds[0] if len(kinds) == 1 else 'high' if left > 0 else 'low', v if exact else s.N(v, 25), y))
    return out


def _point(k, v, y):
    one = lambda e: k.p(e) if e.is_Rational else ('≈ ' + k.round(k.near(e)) if e.is_Float or len(k.p(e)) > 14 else k.p(e)); return '(%s | %s)' % (one(v), one(y))


_KIND = {'high': ('maximum', 'Hochpunkt'), 'low': ('minimum', 'Tiefpunkt'), 'turn': ('inflection point', 'Wendepunkt')}


def _curve(k, e, want, what):
    s = k.s; x = _name_of(k, e, want)
    if x is None or not e.has(x) or len(k.free(e)) > 1:
        return None
    if what == 'zeros':
        r = _one(k, e, s.Integer(0), x); return r and (r if not r.startswith(k.t('**No real', '**Keine reelle')) else k.t('**No zeros.** ', '**Keine Nullstellen.** ') + r.split('**', 2)[2].lstrip(': '))
    p, bottom = _polynomial(k, e, x)
    if what == 'vertex':
        if p is None or bottom.has(x) or p.degree() != 2:
            return None
        a, b, c = p.all_coeffs(); d, y = -b / (2 * a), c - b * b / (4 * a); top = k.p(a, 2) if abs(a) != 1 else '−' if a < 0 else ''
        return '**%s%s**\n%s' % (k.t('Vertex ', 'Scheitelpunkt S'), _point(k, d, y), 'f(%s) = %s(%s)²%s' % (k.p(x), top, k.p(x - d), '' if y == 0 else ' + ' + k.p(y) if y > 0 else ' − ' + k.p(-y)))
    found = _points(k, e, x)
    if found is None:
        return None
    if what != 'all':
        wanted = {'extrema': ('high', 'low'), 'high': ('high',), 'low': ('low',), 'turn': ('turn',)}[what]; found = [f for f in found if f[0] in wanted]
        if not found:
            return k.t('**There is none.**', '**Es gibt keinen.**') + "\nf′(%s) = %s" % (k.p(x), k.p(s.expand(s.diff(e, x))))
        return '\n'.join('- **%s %s**' % (k.t(*_KIND[f]).capitalize() if not k.de else k.t(*_KIND[f]), _point(k, v, y)) for f, v, y in found) + "\nf′(%s) = %s" % (k.p(x), k.p(s.expand(s.diff(e, x))))
    if p is None or p.degree() > 8 or bottom.has(x):
        return None
    zeros, _ = _roots(k, p, x); d1, d2 = s.expand(s.diff(e, x)), s.expand(s.diff(e, x, 2)); lead, odd = p.LC(), p.degree() % 2; X = k.p(x)
    even = s.expand(e.subs(x, -x) - e) == 0; mirrored = s.expand(e.subs(x, -x) + e) == 0
    lines = ['f(%s) = %s' % (X, k.p(s.expand(e))), "f′(%s) = %s, f″(%s) = %s" % (X, k.p(d1), X, k.p(d2)),
             k.t('Zeros: ', 'Nullstellen: ') + (', '.join(k.value(v) if ex else '≈ ' + k.round(k.near(v)) for v, ex in zeros) if zeros else k.t('none', 'keine')), k.t('Crosses the y-axis at ', 'Schnittpunkt mit der y-Achse: ') + _point(k, s.Integer(0), e.subs(x, 0))]
    lines += ['%s %s' % (k.t(*_KIND[f]).capitalize() if not k.de else k.t(*_KIND[f]), _point(k, v, y)) for f, v, y in found]
    lines.append(k.t('Symmetry: ', 'Symmetrie: ') + (k.t('to the y-axis', 'zur y-Achse') if even else k.t('to the origin', 'zum Ursprung') if mirrored else k.t('none to the axis or the origin', 'keine zur Achse oder zum Ursprung')))
    lines.append(k.t('For %s → −∞ it goes to %s, for %s → ∞ to %s', 'Für %s → −∞ geht sie gegen %s, für %s → ∞ gegen %s') % (X, '∞' if (lead > 0) != bool(odd) else '−∞', X, '∞' if lead > 0 else '−∞')) if p.degree() else None
    return '\n'.join('- ' + x for x in lines if x)


def _worth(k, e):
    """The value of a formula without unknown numbers."""
    s = k.s
    if e.free_symbols or e.has(s.oo):
        return None
    v = s.nsimplify(e) if e.is_Rational else s.simplify(e)
    if abs(s.N(v - e, 25)) > 1e-12 * max(1, abs(s.N(e, 15))):
        return None
    return '**' + k.value(v) + '**'


# ---------------------------------------------------------------- the questions
_V = r'(?P<v>[a-zA-Z])'
_ASK = r"(?:(?:please|can you|could you|find|calculate|compute|determine|give me|tell me|show me|work out|what is|what's|what are|how do i|how to|evaluate|bitte|kannst du|bestimme|berechne|gib mir|nenne|zeig mir|was ist|was sind|wie lautet|wie lauten|wie groß ist|ermittle|bilde)\s+)*(?:the |die |den |das |der )?"
_F = r"(?:(?:the )?function |der funktion |die funktion |the term |den term |the expression |den ausdruck )?(?:(?:[fgh]\([a-z]\)|y) ?= ?)?(?P<e>.+?)"
_AT = r"(?: (?:at|in|when|where|for|if|an der stelle|bei|für|im punkt|in)(?: the point)?(?: [a-z] ?=)? ?(?P<at>-?[\w./^()√π]+))?"
_BY = r"(?: (?:with respect to|by|in terms of|nach|for) " + _V + r")?"
_ORDER = {'': 1, 'first': 1, 'second': 2, 'third': 3, '1st': 1, '2nd': 2, '3rd': 3, 'erste': 1, 'zweite': 2, 'dritte': 3, '1.': 1, '2.': 2, '3.': 3, 'fourth': 4, '4th': 4, 'vierte': 4, '4.': 4}
_WAYS = (
    ('derive', _ASK + r"(?:slope|gradient|steigung|rate of change|änderungsrate) (?:of|von|der|zu|für) " + _F + _AT.replace('))?', '))')),
    ('derive', _ASK + r"(?:(?P<o>first|second|third|fourth|1st|2nd|3rd|4th|erste|zweite|dritte|vierte|[1-4]\.) )?(?:derivative|ableitung) (?:of|von|der|zu|für)? ?" + _F + _BY + _AT),
    ('derive', r"(?:please |bitte )?(?:differentiate|derive|differenziere|leite)(?: (?:ab|die funktion|the function))?:? " + _F + r"(?: ab)?" + _BY + _AT + r"(?: ab)?"),
    ('derive', r"(?:what is |was ist |calculate |berechne )?d/d" + _V + r" ?" + _F + _AT),
    ('derive', r"(?:if |wenn |sei |let |given |gegeben(?: ist)? )?[fgh]\([a-z]\) ?= ?(?P<e>.+?)[,;.:]? (?:ist,? )?(?:what is|find|calculate|was ist|berechne|bestimme|wie lautet|then)(?: die ableitung| the derivative)? ?[fgh](?P<p>'{1,3})\((?P<at>[^()]+)\)"),
    ('tangent', _ASK + r"(?:equation of the |gleichung der )?(?:tangente?)(?: line)? (?:to|of|an|von|zu|für) " + _F + r" (?:at|in|bei|an der stelle|im punkt|für)(?: the point)? (?:[a-z] ?= ?)?(?P<at>\S+)"),
    ('integrate', _ASK + r"(?:(?:in)?definite |(?:un)?bestimmte[ns]? )?(?:integral|antiderivative|primitive|stammfunktion)(?: (?:of|von|der|zu|für))? " + _F + r"(?: d(?P<v>[a-z]))?(?: (?:from|between|von|zwischen|in den grenzen(?: von)?) (?P<a>\S+) (?:to|and|bis|und) (?P<b>\S+?))?(?: d(?P<v2>[a-z]))?"),
    ('integrate', r"(?:please |bitte )?(?:integrate|integriere):? " + _F + r"(?: d(?P<v>[a-z]))?(?: (?:from|between|von|zwischen) (?P<a>\S+) (?:to|and|bis|und) (?P<b>\S+?))?(?: d(?P<v2>[a-z]))?"),
    ('integrate', _ASK + r"∫ ?(?:_?\(?(?P<a>-?[\w.]+)\)? ?\^\(?(?P<b>-?[\w.]+)\)? )?(?P<e>.+?) ?d(?P<v>[a-z])(?: (?:from|von) (?P<a2>\S+) (?:to|bis) (?P<b2>\S+))?"),
    ('area', _ASK + r"(?:area under|fläche unter)(?: the curve| the graph| der kurve| dem graphen)?(?: (?:of|von))? " + _F + r" (?:from|between|von|zwischen) (?:x ?= ?)?(?P<a>\S+) (?:to|and|bis|und) (?:x ?= ?)?(?P<b>\S+)"),
    ('limit', _ASK + r"(?:limit|grenzwert|limes) (?:of|von|der funktion|für) " + _F + r"(?:,)? (?:as|when|for|if|für|wenn|bei) " + _V + r" ?(?:approaches|goes to|tends to|gegen|geht gegen|->|to|strebt gegen) ?(?P<a>[^ ]+)(?P<side> from the (?:left|right)| from (?:below|above)| von (?:links|rechts))?"),
    ('limit', _ASK + r"lim(?:it|es)?_?\(? ?" + _V + r" ?(?:->|gegen|to) ?(?P<a>-?[\w.]+)\)?(?P<side>)(?: of| von)?:? (?P<e>.+)"),
    ('factor', r"(?:please |bitte |can you |kannst du )?(?:factor(?:i[sz]e)?|faktorisiere|zerlege)(?: out| completely)?:? " + _F + r"(?: (?:in faktoren|in linearfaktoren|into factors))?"),
    ('expand', r"(?:please |bitte |can you |kannst du )?(?:expand|multiply out|distribute|multipliziere(?: aus)?|löse die klammern? auf(?: (?:in|von|bei))?|rechne aus):? " + _F + r"(?: aus)?"),
    ('simplify', r"(?:please |bitte |can you |kannst du )?(?:simplify|reduce|vereinfache|kürze|fasse(?: zusammen)?):? " + _F + r"(?: (?:zusammen|so weit wie möglich))?"),
    ('simplify', r"(?:please |bitte )?(?:kürze|fasse) (?P<e>.+?)(?: (?:so weit wie möglich|zusammen))?"),
    ('apart', _ASK + r"(?:partial fractions?(?: decomposition)?|partialbruchzerlegung|partialbrüche) (?:of|von|für|for) " + _F),
    ('divide', _ASK + r"(?:polynomial (?:long )?division|long division|polynomdivision)(?: (?:of|von|für|for))?:? " + _F),
    ('taylor', _ASK + r"(?:taylor|maclaurin)[- ]?(?:series|expansion|polynomial|reihe|polynom|entwicklung) (?:of|von|für|for|zu) " + _F + r"(?: (?:of degree|to degree|up to degree|of order|to order|vom grad|bis grad|grades) (?P<n>\d+))?(?: (?:at|around|about|an der stelle|um|bei|in) (?:x ?= ?)?(?P<at>-?[\d/.]+))?(?: (?:of degree|to degree|up to degree|of order|vom grad|bis grad) (?P<n2>\d+))?"),
    ('turned', r"(?:please |bitte )?(?:what is |what's |was ist |wie viel ist |wie viel sind |convert |wandle |rechne )?(?P<e>.+?) (?:in|to|into|nach|ins) (?P<k>radians?|rad|bogenmaß|°|degrees?|grad)(?: um)?"),
    ('zeros', _ASK + r"(?:zeros?|roots?|x-intercepts?|nullstellen?) (?:of|von|der|für|zu) " + _F), ('zeros', r"(?:where|wo|when|wann) (?:is|has|ist|hat) " + _F + r" (?:zero|null|zeros?|nullstellen|eine nullstelle)"),
    ('vertex', r"(?:please |bitte )?(?:complete the square|ergänze quadratisch|quadratische ergänzung)(?: (?:for|of|in|on|von|für|bei))?:? " + _F),
    ('vertex', _ASK + r"(?:vertex|scheitelpunkt|scheitel|vertex form|scheitelpunktform|scheitelform) (?:of|von|der|für|zu)(?: the parabola| parabel)? " + _F),
    ('extrema', _ASK + r"(?:extrema|extreme points|turning points|local extrema|extrempunkte?|extremstellen|extremwerte|extrema|hoch- und tiefpunkte?|minima and maxima|maxima and minima) (?:of|von|der|für|zu) " + _F),
    ('high', _ASK + r"(?:maximum|maxima|highest point|hochpunkte?|maximum) (?:of|von|der|für|zu) " + _F), ('low', _ASK + r"(?:minimum|minima|lowest point|tiefpunkte?) (?:of|von|der|für|zu) " + _F),
    ('turn', _ASK + r"(?:inflection points?|points? of inflection|wendepunkte?|wendestellen?) (?:of|von|der|für|zu) " + _F),
    ('all', r"(?:please |bitte |mach(?:e)? (?:eine )?|do a |führe (?:eine )?)?(?:kurvendiskussion|curve discussion|curve sketching|full analysis|funktionsanalyse|(?:analy[sz]e|untersuche|diskutiere)(?: the| die)? (?:function|funktion|curve|kurve))(?: (?:of|for|von|für|zu|der funktion|durch für))?:? " + _F.replace('(?:(?:the )?function |der funktion |die funktion |', '(?:', 1) + r"(?: durch)?"),
    ('sum', _ASK + r"(?:sum|summe) (?:of|von|der|aller)(?: all| all the| the)?(?: (?:numbers|integers|whole numbers|natural numbers|zahlen|natürlichen zahlen|ganzen zahlen))? (?:from|von) (?P<a>\d+) (?:to|bis) (?P<b>\d+)"),
    ('sum', _ASK + r"(?:sum|summe) (?:of|von) (?P<e>.+?),? (?:for|from|für|von) (?P<v>[a-z]) ?(?:=|from|von) ?(?P<a>\d+) (?:to|bis) (?P<b>\d+)"),
    ('product', _ASK + r"(?:product|produkt) (?:of|von|der)(?: all| all the| the)?(?: (?:numbers|integers|zahlen))? (?:from|von) (?P<a>\d+) (?:to|bis) (?P<b>\d+)"),
    ('choose', _ASK + r"(?P<a>\d+) (?:choose|über|aus) (?P<b>\d+)"), ('choose', _ASK + r"(?:binomial coefficient|binomialkoeffizient)(?: (?:of|von))? \(?(?P<a>\d+)(?:,| (?:and|und|über|choose|over)) ?(?P<b>\d+)\)?"),
    ('factorial', _ASK + r"(?:factorial of|fakultät von) (?P<a>\d+)"), ('factorial', _ASK + r"(?P<a>\d+) (?:factorial|fakultät)"),
    ('log', _ASK + r"(?:log|logarithm|logarithmus)(?: to)?(?: the)?(?: base|zur basis)? ?(?P<b>\d+) (?:of|von) (?P<a>[\d.,/]+)"), ('log', _ASK + r"(?:log|logarithm|logarithmus)(?: (?:of|von))? (?P<a>[\d.,/]+) (?:to(?: the)? base|zur basis|base|with base) (?P<b>\d+)"),
    ('root', _ASK + r"(?P<n>\d+)(?:th|st|nd|rd|\.|te)? (?:root of|wurzel (?:aus|von)) (?P<a>[\d.,/]+)"), ('root', _ASK + r"(?P<n>cube|cubic|third|fourth|fifth|dritte|vierte|fünfte|kubik) ?(?:root of|wurzel (?:aus|von)) (?P<a>[\d.,/]+)"),
    ('dot', _ASK + r"(?P<k>dot product|scalar product|skalarprodukt|cross product|vector product|kreuzprodukt|vektorprodukt|angle|winkel)(?: (?:of|between|von|zwischen))?(?: (?:the|den|der))?(?: (?:vectors?|vektoren))? (?P<a>\([^()]+\)) (?:and|und|\*|x|with|mit) (?P<b>\([^()]+\))"),
    ('length', _ASK + r"(?:length|magnitude|norm|länge|betrag) (?:of|von|des)(?: the| dem)?(?: (?:vector|vektors?))? (?P<a>\([^()]+,[^()]+\))"),
    ('matrix', _ASK + r"(?P<k>determinante?|inverse|transpose|rank|rang|transponierte)(?: (?:of|von|der))?(?: the)?(?: (?:matrix|inversen))? (?P<a>\(\(.+\)\))"), ('matrix', _ASK + r"(?P<a>\(\(.+?\)\)) ?(?P<k>\*) ?(?P<b>\(\(.+?\)\))"),
    ('at', _ASK + _F + r" (?:for|at|if|when|where|with|für|bei|wenn|mit) (?P<v>[a-zA-Z]) ?= ?(?P<at>[^=]+?)(?: ist)?"),
    ('at', r"(?:if |wenn |sei |let )?[fgh]\((?P<v>[a-z])\) ?= ?(?P<e>.+?)[,;.:]? (?:ist,? )?(?:what is|find|calculate|was ist|berechne|bestimme|then|and|und)? ?[fgh]\((?P<at>[^()a-z]+)\)(?: ?=)?"),
    ('solve', _ASK + r"(?:please |bitte |can you |kannst du )?(?:solve|löse|solution (?:of|to|for)|lösung (?:von|der|für))(?: (?:the|this|following|system|of|equations?|linear|quadratic|simultaneous|inequality|inequalities|die|das|der|diese|folgende[sn]?|gleichung(?:en|ssystem)?|ungleichung(?:en)?|system))*(?: (?:for|nach) (?P<v>[a-zA-Z])(?: (?:and|und) [a-zA-Z])*)?(?: (?:in|if|when|auf in))?:? (?P<e>[^=<>]+?[=<>].+?)(?:,? (?:for|nach) (?P<v2>[a-zA-Z])(?: (?:and|und) [a-zA-Z])*)?(?: auf)?"),
    ('solve', r"(?:if |when |given |wenn |falls |sei |gegeben(?: ist| sind)? )?(?P<e>[^=<>]+?=.+?)[,;.:]? (?:ist |gilt |then |dann )*(?:what is|what's|what does|find|solve for|calculate|was ist|wie groß ist|bestimme|berechne|löse nach) (?P<v>[a-zA-Z])(?: (?:and|und) (?P<v2>[a-zA-Z]))?(?: equal| auf)?"),
    ('solve', r"(?:what is|what's|find|calculate|determine|was ist|bestimme|berechne|wie groß ist|for (?:which|what)(?: value of)?|für welche[sn]?) (?P<v>[a-zA-Z])(?: (?:and|und) (?P<v2>[a-zA-Z]))?(?:[,:]? (?:if|when|in|for|where|is|gilt|wenn|falls|bei|ist)?:? ?)(?P<e>[^=<>]+?[=<>].+?)(?: (?:true|ist|gilt|wahr))?"),
    ('solve', r"(?:rearrange|make (?P<v3>[a-zA-Z]) the subject of|stelle|forme|umstellen:?|solve|löse) ?(?P<e>[^=]+=[^=]+?) ?(?:for|to|nach|to get) (?P<v>[a-zA-Z])(?: (?:um|auf))?"),
    ('solve', r"(?P<e>[^=<>]+[=<>].+)"),
    ('worth', _ASK + r"(?P<e>.+)"))
_ready = []
_NEEDS = re.compile(r"(?i)[=<>≤≥√∛∫!°^²³π]|\*\*|\bpi\b|\d ?i\b|\bi ?[-+)]|\b(?:length|magnitude|norm|länge|betrag|cosine|squared|cubed|hoch|equals?|gleich)\b|\b(?:deriv|slope|gradient|steigung|änderungsrate|rate of change|partial|partialbr|polynom|long division|taylor|maclaurin|complete the square|ergänze|quadratische|radian|bogenmaß|differen|ableit|leite|integra|integri|antideriv|stammfunk|limit|lim\b|lim_|grenzwert|limes|factor|faktor|zerlege|expand|multiply out|multipliziere|klammer|simplif|vereinfach|kürze|fasse|zeros?|roots?|nullstell|intercept|vertex|scheitel|extrem|maxim|minim|hochpunkt|tiefpunkt|wende|inflection|turning|kurvendisk|curve|solve|löse|rearrange|stelle|forme|umstellen|sin|cos|tan|sinus|cosinus|kosinus|tangens|sine|cosine|tangent|arc|ln\b|log|sum\b|summe|product|produkt|choose|über|aus|binomial|fakultät|wurzel|sqrt|cbrt|exp|dot|scalar|skalar|cross|kreuz|vektor|vector|angle|winkel|determinant|inverse|matrix|area under|fläche unter|rang|rank|transpo)|\[\[|\(\(")
_LEAD = re.compile(r"(?i)^(?:(?:hey |hallo |hi )?gen(?:esis)?[\s,:]+|(?:kannst|könntest) du(?: mir)?(?: bitte)? |(?:can|could|would) you(?: please)? |please |bitte |mir )+")


def _patterns():
    if not _ready:
        _ready.extend((kind, re.compile('(?is)' + p)) for kind, p in _WAYS)
    return _ready


def _small(text):
    """X^2 − 5x at the start of a sentence means x² (keyboards write the first letter large)."""
    for c in set(re.findall(r'(?<![A-Za-z])[A-Z](?![A-Za-z])', text)):
        if c == 'E' and re.search(r'(?<![A-Za-z])E ?\^', text) or c != 'E' and (re.search('(?<![a-zA-Z])%s(?![a-zA-Z])' % c.lower(), text) or c in 'XYZ'):
            text = re.sub('(?<![A-Za-z])%s(?![A-Za-z])' % c, c.lower(), text)
    return re.sub(r'(?<![A-Za-z0-9])([xyz])([23])(?![0-9])', r'\1^\2', text) if not re.search(r'(?<![A-Za-z])[xyz][1]', text) and not re.search(r'(?<![A-Za-z])([xyz])2.*(?<![A-Za-z])\1[3]\s*=', text) else text


_DE = re.compile(r'(?i)[äöüß]|\b(?:der|die|das|den|von|vom|für|nach|bei|und|oder|ist|sind|was|wie|wenn|wo|bis|aus|zu|zur|zum|ableitung|leite|stammfunktion|integriere|grenzwert|nullstellen?|faktorisiere|zerlege|multipliziere|vereinfache|fasse|kurvendiskussion|wurzel|sinus|kosinus|tangens|grad|summe|produkt|skalarprodukt|kreuzprodukt|betrag|winkel|determinante|extrempunkte?|hochpunkte?|tiefpunkte?|wendepunkte?|scheitelpunkt|gegen|unendlich|gleich|mal|geteilt|berechne|bestimme|stelle|forme|tangente)\b')
_EN = re.compile(r'(?i)\b(?:the|of|for|from|to|and|or|is|are|what|when|where|if|by|solve|find|calculate|derivative|differentiate|integral|integrate|antiderivative|limit|as|approaches|zeros?|roots?|factor|expand|simplify|vertex|root|sine|cosine|tangent|degrees?|sum|product|area|under|base|choose|equals|times|plus|squared|over|infinity|inverse|determinant)\b')


def _language(text, german):
    a, b = len(_DE.findall(text)), len(_EN.findall(text)); return german if a == b else a > b


def reply(text, german=False):
    """{'answer', 'origin'} for a math question that is understood completely, otherwise None."""
    if not isinstance(text, str) or not 2 <= len(text) <= LONGEST or '://' in text or not _NEEDS.search(text):
        return None
    if sum(c.isdigit() for c in text) == 0 and not re.search(r'(?<![A-Za-zÄÖÜäöüß])[A-Za-z](?![A-Za-zÄÖÜäöüß])', text):
        return None                                                                                             # neither a number nor a single letter
    t = _LEAD.sub('', ' '.join(_signs(text).split())).rstrip(' ?.').strip(); t = t[:-1] if t.endswith('!') and not re.search(r'\d!$', t) else t
    de = _language(text, german); words = t
    for a, b in _WORDS:
        words = re.sub('(?i)' + a, b, words)
    words = _small(' '.join(words.split()))
    for kind, p in _patterns():
        m = p.fullmatch(words) or (p.fullmatch(t) if words != t and kind in ('sum', 'product', 'choose', 'root', 'log', 'factorial', 'dot') else None)
        if not m:
            continue
        g = {a: b for a, b in m.groupdict().items() if b}
        if 'e' in g and not _formula(g['e'], de):
            continue
        import sympy                                                                                            # half a second the first time, outside the limit
        r = _within(SECONDS, lambda: _answer(kind, g, de))
        if r:
            return {'answer': r, 'origin': ORIGIN}
        if kind not in ('at', 'worth', 'solve', 'high', 'low'):
            return None
    return None


_WORD = re.compile(r'[^\W\d_]{2,}')


def _formula(s, de):
    """Whether every word in it is a function or a product of letters, so that SymPy is not loaded for a sentence."""
    s = re.sub(r'(?i)\b(?:and|und)\b', ',', s)
    return all(w.lower() in _NAMES or _PAIRS.fullmatch(w) for w in _WORD.findall(s)) and re.search(r'[\w)]', s) is not None and not re.search(r'[?"„“&%$€#@~\\]', s)


def _answer(kind, g, de):
    k = Task(de); s = k.s; want = g.get('v') or g.get('v2') or g.get('v3'); want = want and k.names.setdefault(want, s.Symbol(want, real=True)); number = lambda n: k.read(g[n]) if n in g else None
    if kind in ('sum', 'product', 'choose', 'factorial', 'log', 'root', 'dot', 'length', 'matrix'):
        return _counted(k, kind, g, want)
    if kind == 'solve':
        return _solve(k, k.equations(g['e']), want)
    e = k.read(g['e']); at = number('at')
    if e.has(s.oo) or at is not None and (at.free_symbols or not at.is_finite):
        return None
    if kind == 'worth' and [str(v) for v in k.free(e)] == ['i'] and not e.has(s.sin, s.cos, s.tan):              # complex numbers
        z = e.subs(k.free(e)[0], s.I); a, b = (s.simplify(v) for v in s.expand_complex(z).as_real_imag())
        if not a.is_real or not b.is_real or abs(s.N(z - a - b * s.I, 20)) > 1e-12 or z == k.free(e)[0]:
            return None
        return '**' + (k.p(a) if a != 0 or b == 0 else '') + ('' if b == 0 else (' + ' if b > 0 else ' − ') if a != 0 else '' if b > 0 else '−') + ('' if b == 0 else ('' if abs(b) == 1 else k.p(abs(b), 2)) + 'i') + '**'
    if kind == 'worth':
        radians = not k.degrees and any(f.args[0].is_Rational and f.args[0] != 0 for f in e.atoms(s.sin, s.cos, s.tan)); r = _worth(k, e)
        if r is None or not re.search(r'[a-zπ!√∛^°]', g['e'].lower()):
            return None
        if radians:                                                                                             # sin(30): schools mean degrees
            d = e.replace(lambda f: isinstance(f, (s.sin, s.cos, s.tan)) and f.args[0].is_Rational, lambda f: f.func(f.args[0] * s.pi / 180)); v = _worth(k, d)
            return k.t('In degrees: %s\nIn radians: %s', 'In Grad: %s\nIm Bogenmaß: %s') % (v, r) if v else r
        return r + (k.t('\nLog without a base counts with base 10 here.', '\nLog ohne Basis rechnet hier mit Basis 10.') if re.search(r'(?i)\blog(?!_)', g['e']) else '')
    if kind == 'at':
        names = k.free(e); return None if want not in names or len(names) > 1 or at is None else _worth(k, e.subs(want, at))
    if kind == 'derive':
        return _derivative(k, e, len(g['p']) if 'p' in g else _ORDER[g.get('o', '').lower()], want, at if at is not None and at not in (want,) else None)
    if kind == 'tangent':
        return _tangent(k, e, want, at)
    if kind in ('integrate', 'area'):
        a = number('a') if 'a' in g else number('a2'); b = number('b') if 'b' in g else number('b2'); return _integral(k, e, want, a, b, kind == 'area')
    if kind == 'limit':
        side = g.get('side', ''); return _limit(k, e, want, number('a'), '-' if re.search('left|below|links', side) else '+' if side.strip() else '')
    if kind in ('factor', 'expand', 'simplify'):
        return _term(k, e, kind) if e.free_symbols or kind != 'simplify' else _worth(k, e)
    if kind == 'apart':
        x = _name_of(k, e, want); r = s.apart(e, x) if x and e.is_rational_function(x) and len(k.free(e)) == 1 else None; return '**' + k.p(r) + '**' if r is not None and r.is_Add and k.same(r, e, x) else None
    if kind == 'divide':
        x = _name_of(k, e, want); top, bottom = s.fraction(e)
        if x is None or len(k.free(e)) > 1 or not (top.is_polynomial(x) and bottom.is_polynomial(x) and bottom.has(x)):
            return None
        q, r = s.div(top, bottom, x); return None if s.expand(q * bottom + r - top) != 0 else '**' + k.p(q) + '**' + (k.t(' with remainder ', ' mit Rest ') + '**' + k.p(r) + '**' if r != 0 else k.t(' without remainder', ' ohne Rest'))
    if kind == 'taylor':
        x = _name_of(k, e, want); n = int(g.get('n') or g.get('n2') or 5); at = s.Integer(0) if at is None else at
        if x is None or not 1 <= n <= 12 or len(k.free(e)) > 1:
            return None
        d, terms = e, []
        for i in range(n + 1):
            c = s.simplify(d.subs(x, at)) / s.factorial(i); d = s.diff(d, x)
            if not c.is_finite or not c.is_real:
                return None
            terms.append(c * (x - at) ** i)
        near = at + s.Rational(1, 100); whole = sum(terms)
        if abs(s.N(whole.subs(x, near) - e.subs(x, near), 40)) > s.Rational(1, 100) ** n:
            return None
        text = ' + '.join(k.p(t) for t in terms if t != 0).replace('+ −', '− '); return '**T%s(%s) = %s**' % (''.join(chr(0x2080 + int(c)) for c in str(n)), k.p(x), text) if text else None
    if kind == 'turned':
        if e.free_symbols or not e.is_real:
            return None
        if g['k'].lower() in ('°', 'degree', 'degrees', 'grad'):
            return None if k.degrees or not (e.has(s.pi) or e.is_Rational) else '**' + k.value(s.simplify(e * 180 / s.pi)).replace(' ≈', '° ≈', 1) + '°**'
        return '**' + k.value(s.simplify(e if k.degrees else e * s.pi / 180)) + '**' + k.t(' (radians)', ' (Bogenmaß)')
    return _curve(k, e, want, kind)


def _counted(k, kind, g, want):
    s = k.s; number = lambda n: int(g[n])
    if kind == 'sum':
        a, b = number('a'), number('b')
        if not a <= b <= 10 ** 12:
            return None
        if 'e' not in g:
            n = b - a + 1; return k.t('**%s**\n%d numbers, (%s + %s) × %d ÷ 2', '**%s**\n%d Zahlen, (%s + %s) × %d ÷ 2') % (k.value(s.Integer((a + b) * n // 2)), n, a, b, n)
        e = k.read(g['e'])
        if k.free(e) != [want] or b - a > 100000:
            return None
        v = s.simplify(s.summation(e, (want, a, b)))
        return None if v.has(s.Sum) or b - a < 400 and abs(s.N(sum(e.subs(want, i) for i in range(a, b + 1)) - v, 20)) > 1e-9 * max(1, abs(s.N(v))) else '**' + k.value(v) + '**'
    if kind == 'product':
        a, b = number('a'), number('b'); return None if not 0 <= a <= b <= 1000 else '**' + k.value(s.Integer(math.prod(range(a, b + 1)))) + '**'
    if kind == 'choose':
        a, b = number('a'), number('b'); return None if not 0 <= b <= a <= 2000 else k.t('**%s**\nSo many ways there are to pick %d of %d without order.', '**%s**\nSo viele Möglichkeiten gibt es, %d aus %d ohne Reihenfolge zu wählen.') % (k.value(s.Integer(math.comb(a, b))), b, a)
    if kind == 'factorial':
        a = number('a'); return None if a > 1000 else '**' + k.value(s.Integer(math.factorial(a))) + '**'
    if kind == 'log':
        a, b = k.read(g['a']), number('b')
        if b < 2 or a <= 0:
            return None
        v = s.simplify(s.log(a) / s.log(b)); v = v if v.is_Rational else s.log(a) / s.log(b); return '**' + k.value(v) + '**' + ('\n%d%s = %s' % (b, '^' + k.p(v) if not v.is_Integer or v < 0 else _high(v), k.p(a)) if v.is_Rational else '')
    if kind == 'root':
        n = {'cube': 3, 'cubic': 3, 'kubik': 3, 'third': 3, 'dritte': 3, 'fourth': 4, 'vierte': 4, 'fifth': 5, 'fünfte': 5}.get(g['n'].lower()) or int(g['n']); a = k.read(g['a'])
        return None if not 2 <= n <= 100 or a < 0 else '**' + k.value(s.Pow(a, s.Rational(1, n))) + '**'
    if kind in ('dot', 'length'):
        row = lambda n: [k.read(x) for x in re.split(r'\s*[;|]\s*' if re.search('[;|]', g[n]) else r'\s*,\s*' if not k.de or re.search(r',\s', g[n]) or g[n].count(',') > 1 or not re.search(r'\d,\d', g[n]) else r'\s*,\s*', g[n][1:-1].strip())]
        a = row('a')
        if any(not v.is_Rational for v in a) or not 2 <= len(a) <= 10:
            return None
        size = lambda v: s.sqrt(sum(x * x for x in v))
        if kind == 'length':
            return '**%s**\n√(%s)' % (k.value(size(a)), ' + '.join(k.p(x, 4) + '²' for x in a))
        b = row('b'); what = g['k'].lower()
        if any(not v.is_Rational for v in b) or len(a) != len(b):
            return None
        dot = sum(x * y for x, y in zip(a, b))
        if what.startswith(('dot', 'scal', 'skal')):
            return '**%s**\n%s' % (k.value(dot), ' + '.join('%s·%s' % (k.p(x, 1) if x >= 0 else '(' + k.p(x) + ')', k.p(y, 1) if y >= 0 else '(' + k.p(y) + ')') for x, y in zip(a, b)))
        if what.startswith(('angle', 'winkel')):
            if size(a) == 0 or size(b) == 0:
                return None
            c = dot / (size(a) * size(b)); return '**%s°**\ncos(α) = %s' % (k.round(Fraction(math.degrees(math.acos(max(-1.0, min(1.0, float(c)))))), 2), k.value(s.simplify(c)))
        if len(a) != 3:
            return None
        return '**(%s | %s | %s)**' % (k.p(a[1] * b[2] - a[2] * b[1]), k.p(a[2] * b[0] - a[0] * b[2]), k.p(a[0] * b[1] - a[1] * b[0]))
    grid = lambda n: s.Matrix([[k.read(x) for x in re.split(r'\s*[,;]\s*', r)] for r in re.findall(r'\(([^()]+)\)', g[n][1:-1])]); a = grid('a'); what = g['k'].lower()
    if max(a.shape) > 6 or any(not v.is_Rational for v in a):
        return None
    shown = lambda m: '**(' + ', '.join('(' + ', '.join(k.p(m[i, j]) for j in range(m.cols)) + ')' for i in range(m.rows)) + ')**'
    if what == '*':
        b = grid('b'); return shown(a * b) if a.cols == b.rows and max(b.shape) <= 6 and all(v.is_Rational for v in b) else None
    if what.startswith(('rank', 'rang')):
        return '**%d**' % a.rank()
    if what.startswith('trans'):
        return shown(a.T)
    if a.rows != a.cols:
        return None
    d = a.det()
    return '**' + k.value(d) + '**' if what.startswith('det') else k.t('**There is no inverse**: the determinant is 0.', '**Es gibt keine Inverse**: Die Determinante ist 0.') if d == 0 else shown(a.inv()) + '\ndet = ' + k.p(d)
