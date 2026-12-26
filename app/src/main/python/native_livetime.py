"""Update 78: days, hours and numbers for live data (native_live). Pure logic: the caller gives the time.

`when(text, now)` finds which day or hour a question means ("morgen Abend", "on Saturday", "am 28.12.", "this week") and what is left of the
text without those words, so that a place or a product can be read out of the rest."""
import datetime as dt
import re

DAYS_DE = ('Montag', 'Dienstag', 'Mittwoch', 'Donnerstag', 'Freitag', 'Samstag', 'Sonntag')
DAYS_EN = ('Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday')
MONTHS_DE = ('Januar', 'Februar', 'März', 'April', 'Mai', 'Juni', 'Juli', 'August', 'September', 'Oktober', 'November', 'Dezember')
MONTHS_EN = ('January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December')
_DAY = {**{d.lower(): i for i, d in enumerate(DAYS_DE)}, **{d.lower(): i for i, d in enumerate(DAYS_EN)}, 'sonnabend': 5}
_MONTH = {**{m.lower(): i + 1 for i, m in enumerate(MONTHS_DE)}, **{m.lower(): i + 1 for i, m in enumerate(MONTHS_EN)}, 'maerz': 3, 'jänner': 1}
MONTH = '|'.join(sorted(_MONTH, key=len, reverse=True))
WEEKDAY = '|'.join(sorted(_DAY, key=len, reverse=True))
# Hours of a part of the day; 30 is six o'clock of the next morning.
_PART = {'früh': (5, 10), 'morgen': (6, 11), 'morgens': (6, 11), 'vormittag': (8, 12), 'mittag': (11, 14), 'nachmittag': (13, 18), 'abend': (17, 23), 'nacht': (22, 30),
         'vormittags': (8, 12), 'mittags': (11, 14), 'nachmittags': (13, 18), 'abends': (17, 23), 'nachts': (22, 30),
         'morning': (6, 12), 'noon': (11, 14), 'afternoon': (12, 18), 'evening': (17, 23), 'night': (21, 30)}
_COUNT = {w: i for i, pair in enumerate(('einem einer', 'zwei two', 'drei three', 'vier four', 'fünf five', 'sechs six', 'sieben seven', 'acht eight', 'neun nine', 'zehn ten'), 1) for w in pair.split()}
_N = r'\d{1,2}|' + '|'.join(_COUNT)
_P_DE, _P_EN = 'früh|morgens?|vormittags?|nachmittags?|mittags?|abends?|nachts?|nacht', 'morning|noon|afternoon|evening|night'


class When:
    """days: the days that are meant (empty: none named) · part: from and to in hours · hour: one hour · rest: the text without the time."""

    def __init__(self):
        self.days, self.part, self.hour, self.now, self.week, self.rest = [], None, None, False, False, ''

    @property
    def named(self):
        return bool(self.days or self.part or self.hour is not None or self.now)


def when(text, now):
    out, today = When(), now.date()
    rest = [re.sub(r"(?i)(?<!\w)(?:guten?\s+(?:morgen|tag|abend)|good\s+(?:morning|evening|afternoon|day))(?!\w)", ' ', ' ' + text + ' ')]

    def take(pattern, do):
        def hit(m):
            return m[0] if do(m) is False else ' '
        rest[0] = re.sub(r'(?i)(?<!\w)(?:' + pattern + r')(?!\w)', hit, rest[0])

    def day(date, part=None):
        if date not in out.days:
            out.days.append(date)
        if part:
            out.part = _PART.get(part.lower(), out.part)

    def exact(d, m, y=''):
        try:
            year = int(y) + (2000 if len(y) == 2 else 0) if y else today.year
            date = dt.date(year, m, d)
        except ValueError:
            return False
        if not y and date < today - dt.timedelta(days=7):
            try:
                date = date.replace(year=year + 1)
            except ValueError:
                return False
        day(date)

    def weekday(m):
        ahead = (_DAY[m[1].lower()] - today.weekday()) % 7
        day(today + dt.timedelta(days=ahead or 7), m[2])

    def clock(m):
        hour = int(m[1])
        if len(m.groups()) > 1 and m[2]:
            hour = hour % 12 + (12 if m[2].lower().startswith('p') else 0)
        if hour > 24:
            return False
        out.hour = hour % 24

    take(r'(\d{4})-(\d\d)-(\d\d)', lambda m: exact(int(m[3]), int(m[2]), m[1]))
    take(r'(?:(?:am|den|zum|vom|der|bis zum|on the|on)\s+)?(\d{1,2})\.\s?(\d{1,2})\.(?:\s?(\d{4}|\d\d))?', lambda m: exact(int(m[1]), int(m[2]), m[3] or ''))
    take(r'(?:(?:am|den|zum|vom|der|bis zum|on the|on|the)\s+)?(\d{1,2})(?:\.|st|nd|rd|th)?\s+(?:of\s+)?(' + MONTH + r')(?:,?\s+(\d{4}))?', lambda m: exact(int(m[1]), _MONTH[m[2].lower()], m[3] or ''))
    take(r'(?:on\s+)?(' + MONTH + r')\s+(\d{1,2})(?:st|nd|rd|th)?(?:,?\s+(\d{4}))?', lambda m: exact(int(m[2]), _MONTH[m[1].lower()], m[3] or ''))
    take(r'(?:um|gegen|ab)\s+(\d{1,2})(?::\d\d)?(?:\s*uhr)?|(\d{1,2})(?::\d\d)?\s*uhr', lambda m: clock(re.match(r'(\d+)', m[1] or m[2])))
    take(r'(?:at|around|by)\s+(\d{1,2})(?::\d\d)?\s*(am|pm|a\.m\.|p\.m\.)|(?:at|around)\s+(\d{1,2}):\d\d', lambda m: clock(m) if m[1] else clock(re.match(r'(\d+)', m[3])))
    count = lambda word: int(word) if word.isdigit() else _COUNT.get(word.lower(), 1)
    take(r'(?:in|nach)\s+(' + _N + r')\s+(?:tagen?|days?)', lambda m: day(today + dt.timedelta(days=count(m[1]))))
    def later(m):
        word = (m[1] or m[2]).lower()
        moment = now + dt.timedelta(hours=3 if word in ('ein paar', 'a few') else count(word))
        out.hour = moment.hour
        day(moment.date())

    take(r'in\s+(ein paar|' + _N + r')\s+(?:stunden?|std\.?)|in\s+(an|a few|' + _N + r')\s+hours?', later)
    take(r'vorgestern|(?:the\s+)?day before yesterday', lambda m: day(today - dt.timedelta(days=2)))
    take(r'gestern(?:\s+(' + _P_DE + r'))?|yesterday(?:\s+(' + _P_EN + r'))?', lambda m: day(today - dt.timedelta(days=1), m[1] or m[2]))
    take(r'übermorgen(?:\s+(' + _P_DE + r'))?|uebermorgen|(?:the\s+)?day after tomorrow', lambda m: day(today + dt.timedelta(days=2), m[1]))
    take(r'heute\s+(' + _P_DE + r')|this\s+(' + _P_EN + r')|heute|today|todays|today\'s', lambda m: day(today, m[1] or m[2]))
    take(r'tonight|heutnacht', lambda m: day(today, 'abend' if m[0].lower() == 'tonight' else 'nacht'))
    # "am Morgen" is a part of the day, "morgen" alone is tomorrow.
    take(r'(?:am|in der|gegen)\s+(?:späten\s+|frühen\s+)?(morgen|vormittag|mittag|nachmittag|abend|nacht)|(?:in the|at)\s+(morning|noon|afternoon|evening|night)|(morgens|vormittags|mittags|nachmittags|abends|nachts)',
         lambda m: out.__setattr__('part', _PART[(m[1] or m[2] or m[3]).lower()]))
    take(r'morgen(?:\s+(' + _P_DE + r'))?|tomorrow(?:\s+(' + _P_EN + r'))?|tomorrow\'s', lambda m: day(today + dt.timedelta(days=1), m[1] or m[2]))
    take(r'(?:(?:am|an diesem|dieses|nächstes|kommendes|übers|fürs|das|zum|this|the|next|on the|at the|over the|for the|coming)\s+){0,2}(?:wochenende|weekend)', lambda m: [day(today + dt.timedelta(days=i)) for i in _weekend(today)] and None)
    def span(first, count):
        out.week = True
        for i in range(count):
            day(first + dt.timedelta(days=i))

    monday = today + dt.timedelta(days=7 - today.weekday())
    take(r'(?:(?:in|für|for)\s+(?:der\s+|die\s+)?)?(?:nächsten?|kommenden?|next|(?:the )?coming)\s+(?:woche|week)', lambda m: span(monday, 7))
    take(r'(?:(?:in|für|for)\s+(?:der\s+|die\s+)?)?(?:dieser?|this)\s+(?:woche|week)', lambda m: span(today, (monday - today).days))
    take(r'(?:(?:die|in der|der|für die|the|for the|for)\s+){0,2}(?:woche|wochenvorhersage|week)|(?:(?:in den|die|für die|the|for the)\s+)?(?:nächsten?|kommenden?|next|coming)\s+(?:few\s+|paar\s+)?(\d{1,2}\s+)?(?:tagen?|days?)|(\d{1,2})[- ]?(?:tage|day)(?:s|n)?(?:[- ]?(?:trend|forecast))?',
         lambda m: span(today, max(1, min(14, int(m[1] or m[2] or 7)))))
    take(r'(?:(?:am|diesen|nächsten|kommenden|für|bis|on|this|next|coming|for)\s+){0,2}(' + WEEKDAY + r')s?[- ]?(' + _P_DE + '|' + _P_EN + r')?', weekday)
    take(r'jetzt|gerade(?:\s+eben)?|aktuell\w*|derzeit|momentan|im moment|zur ?zeit|right now|now|currently|current|at the moment|at present', lambda m: out.__setattr__('now', True))
    out.days.sort()
    out.rest = re.sub(r'\s+([?.!,;])', r'\1', ' '.join(rest[0].split()))
    return out


def _weekend(today):
    first = 5 - today.weekday()
    return (0,) if first == -1 else (first, first + 1)


def day_word(date, today, german, start=True):
    """"Morgen", "Tomorrow", "Am Samstag, 2. Januar", "On Saturday, 2 January"."""
    ahead = (date - today).days
    word = {-1: ('Gestern', 'Yesterday'), 0: ('Heute', 'Today'), 1: ('Morgen', 'Tomorrow'), 2: ('Übermorgen', 'The day after tomorrow')}.get(ahead)
    word = word[0 if german else 1] if word else ('Am ' if german else 'On ') + long_day(date, german, date.year != today.year)
    return word if start else word[0].lower() + word[1:]


def long_day(date, german, year=False):
    return ('%s, %d. %s' % (DAYS_DE[date.weekday()], date.day, MONTHS_DE[date.month - 1]) if german else '%s, %d %s' % (DAYS_EN[date.weekday()], date.day, MONTHS_EN[date.month - 1])) + (' %d' % date.year if year else '')


def short_day(date, german):
    return '%s %d.%d.' % (DAYS_DE[date.weekday()][:2], date.day, date.month) if german else '%s %d %s' % (DAYS_EN[date.weekday()][:3], date.day, MONTHS_EN[date.month - 1][:3])


def rows(table, name):
    """A list out of an answer of a service, or an empty one: what comes from outside may be anything."""
    row = table.get(name) if isinstance(table, dict) else None
    return row if isinstance(row, list) else []


def text(value, limit=80):
    """A short text out of an answer of a service, in one line and without signs that turn or hide letters; '' when it is no text."""
    return ' '.join(re.sub(r'[\x00-\x1f\x7f\u200b-\u200f\u202a-\u202e\u2060-\u2069\ufeff]', ' ', value).split())[:limit] if isinstance(value, str) else ''


def number(value, german, digits=0):
    """1234.5 → "1.234,5" or "1,234.5"; no "-0"."""
    text = '{:,.{}f}'.format(value, digits)
    if not text.strip('-0.,'):
        text = text.lstrip('-')
    return text.translate(str.maketrans(',.', '.,')) if german else text


def clock(moment, german):
    return '%d:%02d' % (moment.hour, moment.minute) + (' Uhr' if german else '')


def easter(year):
    """Easter Sunday (Gauss, in the form of Meeus, Jones and Butcher)."""
    a, (b, c) = year % 19, divmod(year, 100)
    d, e = divmod(b, 4)
    g = (8 * b + 13) // 25
    h = (19 * a + b - d - g + 15) % 30
    i, k = divmod(c, 4)
    n = (32 + 2 * e + 2 * i - h - k) % 7
    m = (a + 11 * h + 19 * n) // 433
    month = (h + n - 7 * m + 90) // 25
    return dt.date(year, month, (h + n - 7 * m + 33 * month + 19) % 32)


# Days that need no service: name (German, English), how people write them, and the date in a year.
def _advent(year, n):
    fourth = dt.date(year, 12, 24)
    return fourth - dt.timedelta(days=(fourth.weekday() + 1) % 7 + 7 * (4 - n))


def _nth(year, month, weekday, n):
    first = dt.date(year, month, 1)
    return first + dt.timedelta(days=(weekday - first.weekday()) % 7 + 7 * (n - 1))


FEASTS = (
    ('Neujahr', "New Year's Day", r"neujahr(?:stag)?|new year'?s?(?: day)?", lambda y: dt.date(y, 1, 1)),
    ('Heilige Drei Könige', 'Epiphany', r'heilige(?:n)? drei könige(?:n)?|dreikönigstag|epiphany', lambda y: dt.date(y, 1, 6)),
    ('Valentinstag', "Valentine's Day", r"valentinstag|valentine'?s?(?: day)?", lambda y: dt.date(y, 2, 14)),
    ('Rosenmontag', 'Carnival Monday', r'rosenmontag|carnival monday', lambda y: easter(y) - dt.timedelta(days=48)),
    ('Aschermittwoch', 'Ash Wednesday', r'aschermittwoch|ash wednesday', lambda y: easter(y) - dt.timedelta(days=46)),
    ('Karfreitag', 'Good Friday', r'karfreitag|good friday', lambda y: easter(y) - dt.timedelta(days=2)),
    ('Ostermontag', 'Easter Monday', r'ostermontag|easter monday', lambda y: easter(y) + dt.timedelta(days=1)),
    ('Ostersonntag', 'Easter Sunday', r'ostern|ostersonntag|easter(?: sunday)?', easter),
    ('Tag der Arbeit', 'Labour Day (1 May)', r'tag der arbeit|erster mai|1\. mai|labou?r day', lambda y: dt.date(y, 5, 1)),
    ('Muttertag', "Mother's Day", r"muttertag|mother'?s day", lambda y: _nth(y, 5, 6, 2)),
    ('Christi Himmelfahrt', 'Ascension Day', r'(?:christi )?himmelfahrt|vatertag|ascension(?: day)?', lambda y: easter(y) + dt.timedelta(days=39)),
    ('Pfingstmontag', 'Whit Monday', r'pfingstmontag|whit monday', lambda y: easter(y) + dt.timedelta(days=50)),
    ('Pfingstsonntag', 'Pentecost', r'pfingsten|pfingstsonntag|pentecost|whitsun', lambda y: easter(y) + dt.timedelta(days=49)),
    ('Fronleichnam', 'Corpus Christi', r'fronleichnam|corpus christi', lambda y: easter(y) + dt.timedelta(days=60)),
    ('Tag der Deutschen Einheit', 'German Unity Day', r'tag der deutschen einheit|german unity day', lambda y: dt.date(y, 10, 3)),
    ('Halloween', 'Halloween', r'halloween', lambda y: dt.date(y, 10, 31)),
    ('Reformationstag', 'Reformation Day', r'reformationstag|reformation day', lambda y: dt.date(y, 10, 31)),
    ('Allerheiligen', "All Saints' Day", r"allerheiligen|all saints'?(?: day)?", lambda y: dt.date(y, 11, 1)),
    ('Thanksgiving', 'Thanksgiving', r'thanksgiving', lambda y: _nth(y, 11, 3, 4)),
    ('Der erste Advent', 'The first Sunday in Advent', r'(?:erster?n? |1\. )?advent|first (?:sunday in |of )?advent', lambda y: _advent(y, 1)),
    ('Nikolaus', 'St Nicholas Day', r'nikolaus(?:tag)?|st\.? nicholas(?: day)?', lambda y: dt.date(y, 12, 6)),
    ('Heiligabend', 'Christmas Eve', r'heiligabend|heiliger abend|weihnachten|christmas eve', lambda y: dt.date(y, 12, 24)),
    ('Der erste Weihnachtstag', 'Christmas Day', r'(?:erster |1\. )?weihnachtstag|christmas(?: day)?|xmas', lambda y: dt.date(y, 12, 25)),
    ('Silvester', "New Year's Eve", r"silvester|new year'?s eve", lambda y: dt.date(y, 12, 31)),
)


def feast(text):
    """The feast a text names: (German name, English name, function year → date) or None. The longest name wins ("New Year's Eve", not "New Year")."""
    best = None
    for de, en, words, date in FEASTS:
        if m := re.search(r'(?i)(?<!\w)(?:' + words + r')(?!\w)', text):
            if best is None or len(m[0]) > best[0]:
                best = len(m[0]), de, en, date
    return best[1:] if best else None
