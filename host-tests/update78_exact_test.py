"""Update 78: questions about days, ages, units, money, words and school math that she answers with fixed rules, without a model and without the internet.
Everything she says here is meant to be right, always: 1,300 sentences with their answers, foreign sentences that no rule may take, sentences made from the
rules themselves, and random tasks that are worked out a second time in another way."""
import calendar, datetime as dt, json, math, os, pathlib, random, re, sys, tempfile, time, warnings
os.environ['TZ'] = 'Europe/Berlin'; time.tzset()
ROOT = pathlib.Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / 'app/src/main/python'))
from fractions import Fraction as F
import native_exact as E, native_algebra as A, native_exactdays as D, native_calendar as C
E._load(); E.STRICT = True
R = random.Random(78); checks = 0; faults = []


def ok(good, what):
    global checks
    checks += 1
    if not good:
        faults.append(what); print('FAIL', str(what)[:400])


NOW = dt.datetime(2026, 12, 26, 22, 10, 30)
BORN = {'me': dt.date(1990, 5, 12), 'ich': dt.date(1990, 5, 12), 'my mother': dt.date(1960, 3, 3), 'meine mutter': dt.date(1960, 3, 3), 'meiner mutter': dt.date(1960, 3, 3), 'anna': dt.date(1, 8, 4)}
born = lambda who: BORN.get(who.lower())


def say(q, de=False, now=NOW):
    """What the app does with it: first the rules, then the school math."""
    r = E.reply(q, de, now, born) or A.reply(q, de); return r and r['answer']


# ---- sentences with their answers, and foreign ones
t0 = time.time(); slowest = (0, '')
for line in (ROOT / 'host-tests/exact78.tsv').read_text(encoding='utf-8').splitlines():
    lang, q, want = line.split('\t'); q = q.replace('\\n', '\n'); t1 = time.time(); got = say(q, lang == 'de'); slowest = max(slowest, (time.time() - t1, q))
    ok(got is None if want == '-' else got == want.replace('\\n', '\n'), (lang, q, 'got', got, 'want', want))
print('sentences %d, %.1f s, slowest %.2f s: %s' % (checks, time.time() - t0, slowest[0], slowest[1][:80]))


# ---- sentences made from the rules: a word that opens a rule never hides a match, and no rule ends with a fault
P = getattr(re, '_parser', None) or __import__('sre_parse')
LETTERS = 'abcdefghijklmnopqrstuvwxyzäöüß0123456789 .,-'


def make(nodes, groups):
    out = ''
    for op, a in nodes:
        n = str(op)
        if n == 'LITERAL': out += chr(a)
        elif n == 'NOT_LITERAL': out += R.choice([c for c in LETTERS if c != chr(a)])
        elif n == 'ANY': out += R.choice(LETTERS)
        elif n == 'IN':
            pool = ''; no = False
            for k, v in a:
                k = str(k)
                if k == 'NEGATE': no = True
                elif k == 'LITERAL': pool += chr(v)
                elif k == 'RANGE': pool += ''.join(map(chr, range(v[0], min(v[1], v[0] + 60) + 1)))
                elif k == 'CATEGORY':
                    v = str(v); pool += '0123456789' if v == 'CATEGORY_DIGIT' else ' ' if v == 'CATEGORY_SPACE' else LETTERS[:-4] if v == 'CATEGORY_WORD' else LETTERS[:30] if v == 'CATEGORY_NOT_DIGIT' else LETTERS[:-4] if v == 'CATEGORY_NOT_SPACE' else ' .,-'
            pool = [c for c in LETTERS if c not in pool] if no else pool
            if pool: out += R.choice(pool)
        elif n in ('MAX_REPEAT', 'MIN_REPEAT', 'POSSESSIVE_REPEAT'):
            low, high, sub = a; high = min(int(high), low + R.choice((0, 1, 1, 2, 3)))
            for _ in range(R.randint(low, high)): out += make(sub, groups)
        elif n == 'SUBPATTERN':
            text = make(a[3], groups)
            if a[0]: groups[a[0]] = text
            out += text
        elif n == 'ATOMIC_GROUP': out += make(a, groups)
        elif n == 'BRANCH': out += make(R.choice(a[1]), groups)
        elif n == 'GROUPREF': out += groups.get(a, '')
    return out


t0 = time.time(); before = checks; built = 0; poor = []
for de in (False, True):
    for x in E.RULES[de]:
        for way in x.ways:
            p = way[2] or E.pattern(way[1], de); tree = P.parse(p.pattern, p.flags); hit = 0; lost = []
            for _ in range(150):
                s = make(tree, {}); m = p.fullmatch(s)
                if not m: continue
                hit += 1; built += 1
                if not all(any(w in s for w in g) for g in way[0]): lost.append(s); continue
                try: x.run(m, E.Ask(s, NOW, de, born))
                except (ArithmeticError, ValueError): pass                    # 31 February, or a number that no table holds
                except Exception as e: ok(False, ('fault', x.name, s, type(e).__name__, str(e)[:120])); break
            ok(len(lost) * 40 <= hit, ('a word hides a match', x.name, lost[:3], way[0]))      # one in forty: sentences that nobody says
            if hit < 3: poor.append((x.name, de, hit, way[1][:60]))
print('made from the rules: %d sentences for %d ways, %.1f s, hardly reached: %d' % (built, checks - before, time.time() - t0, len(poor)))
for x in poor[:0]: print('  ', x)
ok(built > 20000 and len(poor) < 12, ('sentences made', built, len(poor)))


# ---- random tasks, worked out a second time in another way
def day_number(y, m, d):                       # without the datetime module: the number of a day (Fliegel and Van Flandern)
    a = (14 - m) // 12; y += 4800 - a; m += 12 * a - 3
    return d + (153 * m + 2) // 5 + 365 * y + y // 4 - y // 100 + y // 400 - 32045


NAMES = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December']
MONATE = ['Januar', 'Februar', 'März', 'April', 'Mai', 'Juni', 'Juli', 'August', 'September', 'Oktober', 'November', 'Dezember']
WEEK, WOCHE = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday'], ['Montag', 'Dienstag', 'Mittwoch', 'Donnerstag', 'Freitag', 'Samstag', 'Sonntag']


def some_day(low=1600, high=2400):
    y, m = R.randint(low, high), R.randint(1, 12); return y, m, R.randint(1, 29 if m == 2 and (y % 4 == 0 and y % 100 or y % 400 == 0) else 28 if m == 2 else 30 if m in (4, 6, 9, 11) else 31)


first = lambda text, default=None: (re.search(r'-?\d[\d.,]*', text or '') or [default])[0]
for _ in range(150):
    (y, m, d), (y2, m2, d2) = sorted((some_day(), some_day())); n = day_number(y2, m2, d2) - day_number(y, m, d); de = R.random() < 0.5
    if n < 2: continue
    q = 'Wie viele Tage sind es vom %d. %s %d bis zum %d. %s %d?' % (d, MONATE[m - 1], y, d2, MONATE[m2 - 1], y2) if de else 'How many days from %d %s %d to %d %s %d?' % (d, NAMES[m - 1], y, d2, NAMES[m2 - 1], y2)
    got = say(q, de); ok(got and re.sub(r'(?<=\d)[.,](?=\d{3})', '', got).find((': %d Tage' if de else ': %d days') % n) > 0, (q, got, n))
    q = 'Welcher Wochentag war der %d. %s %d?' % (d, MONATE[m - 1], y) if de else 'What day of the week was %s %d, %d?' % (NAMES[m - 1], d, y); want = (WOCHE if de else WEEK)[day_number(y, m, d) % 7]
    got = say(q, de); ok(got and want in got, (q, got, want))
    k = R.randint(1, 5000); got = say('Welches Datum ist in %d Tagen?' % k if de else 'What is the date in %d days?' % k, de); t = day_number(2026, 12, 26) + k
    x = re.search(r'(\d{1,2})\.? (\w+) (\d{4})', got or ''); ok(x and day_number(int(x[3]), (MONATE if de else NAMES).index(x[2]) + 1, int(x[1])) == t, ('in %d days' % k, got))


def easter(y):                                 # the rule of Gauss with its two exceptions
    k = y // 100; m = 15 + (3 * k + 3) // 4 - (8 * k + 13) // 25; s = 2 - (3 * k + 3) // 4; a = y % 19; d = (19 * a + m) % 30
    r = (d + a // 11) // 29; og = 21 + d - r; sz = 7 - (y + y // 4 + s) % 7; oe = 7 - (og - sz) % 7; return dt.date(y, 3, 1) + dt.timedelta(days=og + oe - 1)


def nth(y, m, weekday, n): c = [x for x in calendar.Calendar().itermonthdates(y, m) if x.month == m and x.weekday() == weekday]; return c[n]


day = lambda x: '%d %s %d' % (x.day, NAMES[x.month - 1], x.year); tag = lambda x: '%d. %s %d' % (x.day, MONATE[x.month - 1], x.year)
for y in range(2020, 2101, 3):
    e = easter(y); xmas = dt.date(y, 12, 25); fourth = xmas - dt.timedelta(days=(xmas.weekday() + 1) % 7 or 7)
    for q, want in (('When is Easter %d?', e), ('When is Good Friday %d?', e - dt.timedelta(2)), ('When is Pentecost %d?', e + dt.timedelta(49)), ('When is Thanksgiving %d?', nth(y, 11, 3, 3)), ("When is Mother's Day %d?", nth(y, 5, 6, 1)), ('When is the first Advent %d?', fourth - dt.timedelta(21))):
        got = say(q % y); ok(got and day(want) in got, (q % y, got, day(want)))
    for q, want in (('Wann ist Ostern %d?', e), ('Wann ist Christi Himmelfahrt %d?', e + dt.timedelta(39)), ('Wann ist Pfingsten %d?', e + dt.timedelta(49)), ('Wann ist Fronleichnam %d?', e + dt.timedelta(60)), ('Wann ist Rosenmontag %d?', e - dt.timedelta(48)), ('Wann ist der 1. Advent %d?', fourth - dt.timedelta(21))):
        got = say(q % y, True); ok(got and tag(want) in got, (q % y, got, tag(want)))

# the clocks of other places against the tables of the system
try:
    import zoneinfo
    PLACES = {'Tokyo': 'Asia/Tokyo', 'New York': 'America/New_York', 'London': 'Europe/London', 'Sydney': 'Australia/Sydney', 'Los Angeles': 'America/Los_Angeles', 'Delhi': 'Asia/Kolkata', 'Cairo': 'Africa/Cairo', 'Athens': 'Europe/Athens', 'Dubai': 'Asia/Dubai',
              'São Paulo': 'America/Sao_Paulo', 'Auckland': 'Pacific/Auckland', 'Chicago': 'America/Chicago', 'Istanbul': 'Europe/Istanbul', 'Bangkok': 'Asia/Bangkok', 'Lisbon': 'Europe/Lisbon', 'Kathmandu': 'Asia/Kathmandu', 'Honolulu': 'Pacific/Honolulu', 'Singapore': 'Asia/Singapore'}
    berlin = zoneinfo.ZoneInfo('Europe/Berlin')
    for name, zone in PLACES.items():
        for _ in range(8):
            now = dt.datetime(R.choice((2026, 2027)), R.randint(1, 12), R.randint(1, 28), R.randint(4, 23), R.randint(0, 59), 30); there = now.replace(tzinfo=berlin).astimezone(zoneinfo.ZoneInfo(zone)); got = say('What time is it in %s?' % name, False, now)
            ok(got and '%02d:%02d' % (there.hour, there.minute) in got and (there.date() == now.date() or WEEK[there.weekday()] in got), (name, now, got, there))
except (ImportError, zoneinfo.ZoneInfoNotFoundError) as e:
    print('no time zones on this computer:', e)

# new and full moons that everybody could check in the sky: there was an eclipse (UTC)
for kind, when in (('new', '2024-04-08 18:21'), ('new', '2026-02-17 12:01'), ('new', '2026-08-12 17:37'), ('new', '2027-08-02 10:05'), ('new', '2017-08-21 18:30'), ('full', '2025-03-14 06:55'), ('full', '2025-09-07 18:09'), ('full', '2026-03-03 11:38'), ('full', '2026-08-28 04:18'), ('full', '2018-07-27 20:20')):
    at = dt.datetime.strptime(when, '%Y-%m-%d %H:%M').replace(tzinfo=dt.timezone.utc); near = at.astimezone().replace(tzinfo=None) - dt.timedelta(days=5); got = say('When is the next %s moon?' % kind, False, near)
    x = re.search(r'(\d{1,2}) (\w+) (\d{4}) at about (\d\d):(\d\d)', got or ''); seen = x and dt.datetime(int(x[3]), NAMES.index(x[2]) + 1, int(x[1]), int(x[4]), int(x[5])).astimezone(dt.timezone.utc)
    ok(seen and abs((seen - at).total_seconds()) < 1200, (kind, when, got))

# units, money, number systems
value = lambda text, de=False: float(re.sub(r'[.](?=\d{3}(?!\d))', '', text).replace(',', '.') if de else text.replace(',', '')); behind = lambda text, unit: (re.findall(r'[≈=] (-?\d[\d.,]*\d|-?\d) ?' + re.escape(unit), text or '') or [None])[0]
TABLE = {('miles', 'km'): 1.609344, ('feet', 'm'): 0.3048, ('inches', 'cm'): 2.54, ('pounds', 'kg'): 0.45359237, ('ounces', 'g'): 28.349523125, ('gallons', 'l'): 3.785411784, ('yards', 'm'): 0.9144, ('acres', 'm²'): 4046.8564224, ('knots', 'km/h'): 1.852, ('hours', 'minutes'): 60, ('weeks', 'days'): 7}
for (a, b), f in TABLE.items():
    for _ in range(6):
        n = R.choice((R.randint(2, 900), round(R.uniform(1, 90), 1))); got = say('%s %s in %s' % (n, a, b)); x = behind(got, b); ok(x and abs(value(x) - n * f) <= max(0.006, abs(n * f) * 0.002), (n, a, b, got, n * f))
for _ in range(60):
    p, a, y = R.choice((0.5, 1.5, 2, 3, 3.5, 4.25, 7)), R.randint(100, 90000), R.randint(2, 30); got = say('%d euros at %s%% interest for %d years' % (a, p, y)); x = first(got); want = a * (1 + p / 100) ** y; ok(x and abs(value(x) - want) < 0.011, (a, p, y, got, want))
    got = say('Monthly payment for a loan of %d euros at %s%% over %d years' % (a, p, y)); i = p / 1200; want = a * i / (1 - (1 + i) ** (-12 * y)); x = first(got); ok(x and abs(value(x) - want) < 0.011, (a, p, y, got, want))
    n = R.randint(17, 3999); got = say('%d in binary' % n); ok(got and bin(n)[2:] in got, (n, got)); got = say('%d in hex' % n); ok(got and '%X' % n in got, (n, got)); got = say('0x%X in decimal' % n); ok(got and str(n) in got.replace(',', ''), (n, got))
    roman = re.search(r'= ([MDCLXVI]+)', say('%d in roman numerals' % n) or ''); v = [dict(M=1000, D=500, C=100, L=50, X=10, V=5, I=1)[c] for c in (roman[1] if roman else 'I')]; ok(sum(-x if x < max(v[i + 1:] or [0]) else x for i, x in enumerate(v)) == n, (n, roman))
    b = [R.randint(2, 400) for _ in range(2)]; got = say('gcd of %d and %d' % tuple(b)); ok(first(got, '').rstrip('.,') == str(math.gcd(*b)), (b, got)); got = say('lcm of %d and %d' % tuple(b)); ok(value(first(got, '0').rstrip('.,')) == b[0] * b[1] // math.gcd(*b), (b, got))


# ---- school math against plain numbers
def read(s):
    """The value of a printed result: −3/4, 2.5, √5, 2√3, (7 ± √25) is not read."""
    s = s.strip().rstrip('.').replace('−', '-').replace(' ', ''); s = re.sub(r'(?<=[\d)])(?=√|\()', '*', s); s = re.sub(r'√\(([^()]+)\)', r'math.sqrt(\1)', s); s = re.sub(r'√(\d+(?:\.\d+)?)', r'math.sqrt(\1)', s); return float(eval(s, {'math': math, '__builtins__': {}}))


UP = str.maketrans('⁰¹²³⁴⁵⁶⁷⁸⁹⁻', '0123456789-')
def at(formula, x):
    """The value of a printed polynomial at x."""
    f = formula.replace('−', '-').replace(' ', ''); f = re.sub(r'x([⁰¹²³⁴⁵⁶⁷⁸⁹]+)', lambda m: 'x**' + m[1].translate(UP), f); f = re.sub(r'(?<=[\d)])(?=x)', '*', f); return eval(f, {'x': x, '__builtins__': {}})


poly = lambda c: ' '.join(('- ' if k < 0 else '+ ' if i else '') + (str(abs(k)) if abs(k) != 1 or n == 0 else '') + ('x^%d' % n if n > 1 else 'x' if n else '') for i, (k, n) in enumerate([(k, len(c) - 1 - i) for i, k in enumerate(c) if k])).replace('+ -', '- ')
bold = lambda text: (re.findall(r'\*\*(.+?)\*\*', text or '', re.S) or [''])[0]
some = lambda low=-9, high=9: R.choice([k for k in range(low, high + 1) if k])
for _ in range(30):
    x, a, c, b = some(-20, 20), some(), some(), some(-40, 40)
    if a != c:
        q = 'Solve %s = %s' % (poly([a, b]), poly([c, a * x + b - c * x]) if a * x + b - c * x else '%dx' % c); got = say(q); m = re.fullmatch(r'x = (.+?)(?: [=≈] .+)?', bold(got)); ok(m and abs(read(m[1]) - x) < 1e-9, (q, got, x))
    r, s, k = some(), some(), R.choice((1, 1, 2, 3)); q = 'Solve %s = 0' % poly([k, -k * (r + s), k * r * s]); got = say(q); found = sorted({round(read(re.split(' [=≈] ', p)[1]), 9) for p in bold(got).split(' or ')}) if got else None; ok(found == sorted({float(r), float(s)}), (q, got, r, s))
    c = [some() for _ in range(R.randint(2, 5))]; q = 'derivative of ' + poly(c); got = say(q); f = bold(got).split(' = ')[-1]
    ok(got and all(abs(at(f, v) - sum(k * n * v ** (n - 1) for k, n in ((k, len(c) - 1 - i) for i, k in enumerate(c)) if n)) < 1e-6 for v in (2, -3, 5)), (q, got))
    low, high = sorted(R.sample(range(-5, 7), 2)); q = 'integral of %s from %d to %d' % (poly(c), low, high); got = say(q); want = sum(F(k, n + 1) * (F(high) ** (n + 1) - F(low) ** (n + 1)) for k, n in ((k, len(c) - 1 - i) for i, k in enumerate(c))); ok(got and abs(read(re.split(' [=≈] ', bold(got))[0]) - float(want)) < 1e-6, (q, got, want))
    x, y, (a, b), (c, d) = some(), some(), (some(), some()), (some(), some())
    if a * d != b * c:
        side = lambda a, b: poly([a, 0]).replace(' ', '') + (' + ' if b > 0 else ' - ') + ('' if abs(b) == 1 else str(abs(b))) + 'y'; q = 'Solve the system %s = %d and %s = %d' % (side(a, b), a * x + b * y, side(c, d), c * x + d * y); got = say(q); ok(got and bold(got).replace('−', '-') == 'x = %d, y = %d' % (x, y), (q, got, x, y))
    for op, n in (('+', F(some(-99, 99), R.choice((1, 4, 10)))), ('×', F(R.randint(2, 99))), ('-', F(R.randint(1, 500)))):
        v = F(R.randint(1, 999), R.choice((1, 2, 5, 10))); right = v + n if op == '+' else v * n if op == '×' else v - n; wrong = right + R.choice((1, -1, 10, F(1, 2))); show = lambda z: ('%f' % float(z)).rstrip('0').rstrip('.')
        if n < 0 or min(right, wrong) < 0: continue
        for claim, good in ((right, True), (wrong, False)):
            q = 'Is %s %s %s = %s?' % (show(v), op, show(n), show(claim)); got = say(q); ok(got and got.startswith('Yes' if good else 'No'), (q, got, good))


# ---- no question may hang her, and none may cost her the answer of the model
for q in ('(' * 200 + '1' + ')' * 200, '1' * 230 + ' + 1', 'solve ' + 'x+' * 100 + 'x = 5', 'x^x^x^x^x^x = 5', '9^9^9^9', '1/0', 'x/0 = 5', 'limit of 1/x as x approaches 0', 'integral of e^(-x^2)', 'solve sin(x)^7 + cos(x)^5 = tan(x)', 'derivative of ' + 'sin(' * 40 + 'x' + ')' * 40,
          'factorial of 99999', '100000!', 'prime factors of 9999999999999999999999999999999999999999', 'How many days from 1 January 1 to 31 December 9999?', 'What is the date in 999999999 days?', 'sort ' + ', '.join(str(R.randint(0, 9)) for _ in range(90)), 'a' * 299, ' '.join(['how many days until'] * 14),
          '1,' * 140 + '1', 'What time is it in ' + 'New York ' * 25, 'between ' * 30 + '1 and 2', 'x' + '²' * 80 + ' = 4', '√' * 100 + '4', '2+2=' * 60, 'is ' * 90 + '2+2=4', '\u202e2 + 2', '٣ + ٤', '100% ' * 50, 'How old is ' + 'my ' * 60 + 'mother?'):
    t1 = time.time(); E.STRICT = False; got = say(q); w = time.time() - t1; E.STRICT = True; ok(w < 14, ('slow', round(w, 1), q[:60], str(got)[:60]))
# ---- the whole way through her core: birthdays from her notes, the clock, and what the window "Answer details" gets
import native_bridge as b
folder = tempfile.mkdtemp(); b.configure(folder); b.set_language('en'); call = lambda c, **k: json.loads(b.dispatch(c, json.dumps(k)))
call('create', password='Only-a-test-7800', confirm='Only-a-test-7800'); today = dt.date.today()
for text in ('My birthday is on 12 May 1990', 'My mother was born on 3 March 1960', 'Merk dir bitte, dass Anna am 4. August Geburtstag hat', "Remember that my wife's birthday is 3 July 1991"):
    call('ask', text=text); call('record_chat', text=text, answer='Good to know.', kind='model', runtime={'finish': 'eos'})
years = lambda y, m, d: today.year - y - ((today.month, today.day) < (m, d))
for q, want in (('How old am I?', str(years(1990, 5, 12))), ('Wie alt bin ich?', str(years(1990, 5, 12))), ('How old is my mother?', str(years(1960, 3, 3))), ("When is my wife's birthday?", '3 July'), ('Wann hat Anna Geburtstag?', '4. August'), ("When is Anna's birthday?", '4 August'), ('How many days until my birthday?', '12 May')):
    r = call('ask', text=q); ok(want in r.get('answer', '') and not r.get('needs_model'), (q, r.get('answer'), want))
r = call('ask', text='How old is Tom?'); ok(r.get('needs_model'), ('nobody told her', r.get('answer')))
for q in ('What is the newest phone?', 'Was mache ich heute Abend?', 'Is the shop open now?'): ok(str(today.year) in b._prompt_hint(q), ('she knows the day', q))
for q in ('Write a poem about rain', 'Now explain it simpler', 'What happened in the war?', 'Wie funktioniert ein Motor?'): ok(str(today.year) not in b._prompt_hint(q), ('no clock where nobody asks for it', q))
run = dict(millis=43100, tokens=280, reused=True, finish='eos', first_ms=1240, prompt_tokens=900, cached_tokens=500, reasoned=True, key_facts=2, own_report=True, sums=1)
call('ask', text='What does the fuel for 554 km cost?'); call('record_chat', text='What does the fuel for 554 km cost?', answer='About 78 euros.', kind='model', model='Qwen3 1.7B', runtime=run)
last = call('status')['history'][-1]; ok(last.get('facts') == dict(ms=43100, first=1240, sums=1, keys=2, think=True, report=True) and last.get('model') == 'Qwen3 1.7B', ('facts of an answer', last))
call('record_chat', text='And for 100 km?', answer='14 euros.', kind='model', model='Qwen3 1.7B', runtime=dict(run, sums=-4, key_facts='x', first_ms=None, reasoned='yes', own_report=0)); last = call('status')['history'][-1]; ok(last.get('facts') == dict(ms=43100), ('wrong facts are left out', last.get('facts')))
for q, want in (('17 * 23', '391'), ('Combine: 2 + 3 | 255 in binary', '11111111'), ('Solve 2x + 3 = 11', 'x = 4')):
    r = call('ask', text=q); ok(want in r.get('answer', ''), (q, r.get('answer')))
import shutil; shutil.rmtree(folder, ignore_errors=True)
print('all %d checks, %d faults, %.0f s' % (checks, len(faults), time.process_time()))
sys.exit(1 if faults else print('PASS update78 exact answers %d checks' % checks))
