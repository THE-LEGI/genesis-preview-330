"""Update 78: exact answers about days, ages and the clock (see native_exact)."""
import datetime as dt
from calendar import monthrange
from fractions import Fraction

import native_calendar as calendar
from native_exact import (MONTH, MONTHS, MONTHS_DE, MONTHS_EN, WEEKDAY, WEEKDAYS, Ask, apart, apart_text, birthday_of, clock, day_name, day_text, days_of, joined, later, many, re, rule, safe, said, show,
                          span, span_text, time_of, weeks_text, write)

DAY = calendar.DAY
_TWO = ('\nIf you put the day first: ', '\nMit dem Tag vorn: ')


def _far(n, q):
    """How far a day is away: 'in 3 days', 'yesterday'."""
    if abs(n) < 2:
        return q.t(('yesterday', 'today', 'tomorrow')[n + 1], ('gestern', 'heute', 'morgen')[n + 1])
    return 'in ' + many(n, 'day', q.de, True) if n > 0 else q.t(many(-n, 'day', False) + ' ago', 'vor ' + many(-n, 'day', True, True))


def _dated(s):
    return re.search(r'\d{4}', s) is not None


def _both(lines, q):
    """The two readings of 3/4/2027."""
    return lines[0] if len(lines) == 1 else lines[0] + q.t(*_TWO) + lines[1]


def _to(what, q):
    """The same behind 'bis': 'bis zum Geburtstag von Anna', 'bis zum 1. Advent'."""
    return what if not q.de else re.sub(r'^dein ', 'zu deinem ', re.sub(r'^der ', 'zum ', re.sub(r'^(?=\d\. (?:Advent|Weih))', 'zum ', what)))


def _name(d, name, q):
    """'Easter Sunday, 28 March 2027' or 'Monday, 1 March 2027'."""
    return day_text(d, q.de) if not name else name + ', ' + day_text(d, q.de, name.split(' (')[0].split()[-1] != day_name(d, q.de))


# ---------------------------------------------------------------- now
@rule(False, r"time :: (?:(?:what is|what|tell me) )?(?:the )(?:current |local |exact )?time(?: is it)?(?: is)?(?: now| here| today| right now)*", r"time :: (?:current |local |exact )?time(?: now)?", r"time :: what time is it(?: now| here| right now)*", r"time :: what time it is(?: now| right now)?", r"late :: how late is it(?: now)?")
@rule(True, r'spät :: wie spät (?:ist es|es ist|ist|haben wir(?: es)?)(?: jetzt| hier| gerade)*', r'uhr :: wie ?viel uhr (?:ist es|es ist|haben wir|ist|hast du)(?: jetzt| hier| gerade)*', r'uhrzeit :: (?:was ist |wie ist )?(?:die |aktuelle |genaue )*uhrzeit(?: jetzt)?', r'uhrzeit :: welche uhrzeit (?:ist es|haben wir|ist)(?: jetzt| gerade)?')
def now_clock(m, q):
    return q.t('It is %s.', 'Es ist %s Uhr.') % q.now.strftime('%H:%M')


@rule(False, r"day|date & is|today|have|it :: (?:(?:what|which) )?(?:day|date|weekday|day of the week)(?: (?:is it|is today|it is|do we have|is|today|it))+", r"date|day :: (?:what is )?(?:the )?(?:current |exact )?(?:date|day)(?: today| of today)?", r"today :: (?:what is )?today(?:'s date|'s day)?(?: today)?", r"date :: what (?:is )?(?:the )?date (?:is )?today")
@rule(True, r'tag|datum & ist|haben :: (?:welche[rsn]?|was für ein(?:en)?) (?:tag|datum|wochentag)(?: (?:ist heute|heute ist|ist es(?: heute)?|haben wir(?: heute)?|ist))', r'wievielte :: (?:der|den|das) wievielte[n]? (?:ist(?: es)?(?: heute)?|haben wir(?: heute)?)', r'datum :: (?:was ist |wie ist )?(?:das |heutige[rs]? |aktuelle[s]? )*datum(?: (?:von |ist )?heute)?', r'heute :: was (?:ist heute|haben wir heute)(?: für ein(?:en)? (?:tag|datum|wochentag))?', r'heute :: heute ist (?:welcher|der wievielte)(?: tag)?')
def today(m, q):
    return q.t('Today is %s. It is day %d of the year, in calendar week %d.', 'Heute ist %s. Es ist der %d. Tag des Jahres, in Kalenderwoche %d.') % (day_text(q.today, q.de), q.today.timetuple().tm_yday, q.today.isocalendar()[1])


@rule(False, r'year|month :: (?:what|which) (?P<k>year|month) (?:is it|is this|are we in|do we have|it is|is)(?: now)?')
@rule(True, r'jahr|monat :: welche[sn]? (?P<k>jahr|monat) (?:haben wir|ist(?: es| gerade| jetzt)?|wir haben)(?: gerade| jetzt)?')
def this_year(m, q):
    return q.t('It is ', 'Es ist ') + (q.t('', 'das Jahr ') if m['k'] in ('year', 'jahr') else (MONTHS_DE if q.de else MONTHS_EN)[q.today.month - 1] + ' ') + str(q.today.year) + '.'


@rule(False, r'week :: (?:(?:what|which) )?(?:calendar |iso )?week(?: number)?(?: of the year)?(?: (?:is it|is this|are we in|do we have|it is|is|today|now))+', r'week :: (?:what is )?(?:the )?(?:current )?(?:calendar week|week number)', r'week :: (?:in )?(?:what|which) (?:calendar )?week (?:is|has|does|was|will) (?P<d>{d})(?: (?:in|fall in|fall|be in|be))?')
@rule(True, r'woche|kw :: (?:welche|die wievielte|in welcher) (?:kalenderwoche|kw|woche)(?: (?:haben wir|ist(?: es| gerade| jetzt| heute)?|sind wir|wir haben))?(?: gerade| jetzt| heute)?', r'woche|kw :: (?:was ist )?(?:die |aktuelle )*(?:kalenderwoche|kw)', r'woche|kw :: (?:welche|in welcher) (?:kalenderwoche|kw|woche) (?:ist|liegt|war|hat) (?P<d>{d})')
def week(m, q):
    s = m.groupdict().get('d'); found = days_of(s, q) if s else [(q.today, '')]
    if not found:
        return None
    d = found[0][0]; year, n, _ = d.isocalendar(); a = dt.date.fromisocalendar(year, n, 1); b = a + DAY * 6
    first = (str(a.day) + q.t('', '.') if a.month == b.month else day_text(a, q.de, False) if a.year != b.year else day_text(a, q.de, False)[:-5]) + q.t(' to ', ' bis ') + day_text(b, q.de, False)
    if not s:
        return q.t('It is calendar week %d of %d (%s).', 'Es ist Kalenderwoche %d im Jahr %d (%s).') % (n, year, first)
    return q.t('%s is in calendar week %d of %d (%s).', '%s liegt in Kalenderwoche %d des Jahres %d (%s).') % (_name(d, found[0][1], q), n, year, first)


# ---------------------------------------------------------------- which day, how long until, how long since
@rule(False, r"when|day|date & is|was|are|will|does|did|do|fall :: (?:when|what date|(?:on |at )?(?:what|which) (?:day|date|weekday)(?: of the week)?) (?P<v>is|was|are|will be|will|does|do|did|falls) (?P<d>{d})(?: (?:be|fall|on|fall on|start|begin|this time))*", r"day & is|was|falls :: what (?:day|weekday)(?: of the week)? (?P<d>{d}) (?P<v>is|was|falls on)", r"day & is|was :: (?P<d>{d}) (?P<v>is|was) (?:on )?(?:what|which) (?:day|weekday)", r"day & longest|shortest :: what is (?P<d>the (?:longest|shortest) day(?: of the year)?)", r"date & of|for :: (?:what is )?(?:the )?date (?:of|for) (?P<d>{d})")
@rule(True, r'wann|tag|datum & ist|war|sind|beginnt|fängt|wird|fällt|hat|liegt :: (?:wann|(?:an |auf )?welche[rnms]? (?:tag|wochentag|datum)|(?:an |auf )?was für ein(?:en|em)? (?:tag|wochentag|datum)) (?P<v>ist|war|sind|beginnt|fängt|wird|fällt|hat|liegt) (?P<d>{d})(?: (?:gewesen|sein|an|dieses mal))?', r'für ein & ist|war :: was (?P<v>ist|war) (?P<d>{d}) für ein (?:tag|wochentag|datum)', r'tag & ist|war|fällt :: (?P<d>{d}) (?P<v>ist|war|fällt auf) (?:welcher|welchen|was für ein(?:en)?) (?:tag|wochentag)', r'wochentag :: (?:welcher )?wochentag (?:vom |am |von )?(?P<d>{d})', r'datum & von|vom|für :: (?:was ist |wie ist )?(?:das )?datum (?:von|vom|für) (?P<d>{d})')
def which_day(m, q):
    g = m.groupdict(); s = g['d']; past = g.get('v') in ('was', 'did', 'war'); found = days_of(s, q, 0 if _dated(s) else -1 if past else 1); lines = []
    if found and s.strip() in ('today', 'heute'):
        return today(m, q)
    for d, name in found[:2]:
        n = (d - q.today).days; verb = q.t('is', 'ist') if n >= 0 else q.t('was', 'war'); known = name and birthday_of(re.sub(r',? (?:\d{4}|next year|this year|nächstes jahr|dieses jahr)$', '', s), q)
        if name:
            years = known and known[0] and known[0].year > 1 and d.year - known[0].year or 0; head = name if not q.de or not name[0].isdigit() else 'Der ' + name
            lines.append(q.t('%s %s on %s (%s)', '%s %s am %s (%s)') % (head, verb, day_text(d, q.de), _far(n, q)) + (q.t(', it is number %d.', ', es ist der %d.') % years if years > 0 else '.'))
        else:
            lines.append(q.t('%s %s a %s (%s).', 'Der %s %s ein %s (%s).') % (day_text(d, q.de, False), verb, day_name(d, q.de), _far(n, q)))
    return _both(lines, q) if lines else None


@rule(False, r"how & til|to |before & day|week|month|sleep|hour|night|long|far :: how (?:many (?P<k>days|weeks|months|sleeps|hours|nights)|(?P<long>long|far))(?: (?:is it|are there|are|is|are left|left|remain|remaining|more|do we have|do i have|does it take|to go|away|now|still|it is|there are|have we got))*(?: (?:until|till|til|to|before|from now until|up to))+ (?P<d>{d})(?: (?:left|starts|begins))?", r'days|weeks|months|time & until|till|to|before :: (?:the )?(?P<k>days|weeks|months|time) (?:left |to go )?(?:until|till|to|before) (?P<d>{d})', r"away|far :: how (?:many (?P<k>days|weeks|months) away|far away|far off) (?:is|are) (?P<d>{d})", r'countdown :: countdown (?:to|until|for) (?P<d>{d})', r"away|off & how :: how (?:many (?P<k>days|weeks|months)|far) (?:is|are) (?P<d>{d}) (?:away|off)")
@rule(True, r'wie & bis|vor :: (?:in )?wie ?(?:viele (?P<k>tage?n?|wochen|monate?n?|stunden|nächte)|(?P<long>lange?))(?: (?:sind es|sind|ist es|ist|dauert es|haben wir|habe ich|noch|bleiben|muss ich|warten|es|mal schlafen))*(?: (?:bis|vor|bis zu))+ (?P<d>{d})(?: (?:sind es|ist es|dauert es|noch|warten|ist|sind))*', r'tage|wochen|zeit & bis :: (?:noch )?(?P<k>tage|wochen|zeit) bis (?P<d>{d})', r'countdown :: countdown (?:bis |zu |zum |für )?(?P<d>{d})', r'wie & ist|hat|beginnt :: (?:in )?wie ?vielen? (?P<k>tagen|wochen|monaten) (?:ist|hat|beginnt) (?P<d>{d})', r'wie & entfernt|weg|hin :: wie (?:weit|lange|viele (?P<k>tage|wochen)) ist (?P<d>{d}) (?:noch )?(?:entfernt|weg|hin)')
def until(m, q):
    g = m.groupdict(); s = g['d']; found = days_of(s, q, 0 if _dated(s) else 1); lines = []; k = g.get('k') or ''
    for d, name in found[:2]:
        n = (d - q.today).days; what = _name(d, name, q); hours = k.startswith(('hour', 'stund')); months = k.startswith(('month', 'monat'))
        if n == 0:
            lines.append(q.t('That is today: %s.', 'Das ist heute: %s.') % what); continue
        if n < 0:
            lines.append(q.t('That is over: %s was %s ago.', 'Das ist vorbei: %s war vor %s.') % (what, many(-n, 'day', q.de, True))); continue
        more = weeks_text(n, q.de) if n > 13 or k.startswith(('week', 'woche')) else ''
        if months:
            y, mo, rest = apart(q.today, d); more = joined([many(y * 12 + mo, 'month', q.de) if y * 12 + mo else '', many(rest, 'day', q.de) if rest else ''], q.de) if n > 27 else ''
        if hours:
            more = many(int((dt.datetime.combine(d, dt.time()) - q.now.replace(tzinfo=None)).total_seconds() // 3600), 'hour', q.de) + q.t(' until that day begins', ', bis der Tag beginnt')
        lines.append(q.t('%s until %s.', 'Noch %s bis %s.') % (many(n, 'day', q.de), _to(what, q)) + (q.t(' That is %s.', ' Das sind %s.') % more if more else ''))
    return _both(lines, q) if lines else None


@rule(False, r'since|ago & how :: how (?:many (?:days|weeks|years|months)|long)(?: (?:is it|has it been|have passed|has passed|ago|are|is|was|it is|it has been|are there))*(?: since| ago (?:is|was)| is it since) (?P<d>{d})', r'ago & how :: how long ago (?:is|was|did) (?P<d>{d})', r'since :: (?:days|time|weeks|years) since (?P<d>{d})', r"how many days ago & was :: how many days ago was (?P<d>{d})")
@rule(True, r'seit :: (?:seit )?wie ?(?:viele[n]? (?:tagen?|wochen|jahren?|monaten?)|lange)(?: (?:ist es|sind es|ist|sind|es|her|vergangen))*(?: seit| her seit) (?P<d>{d})(?: (?:vergangen|her|her ist))*', r'her :: wie (?:lange|viele tage) ist (?P<d>{d}) (?:jetzt |schon )?her', r'seit :: (?:tage|zeit|wochen|jahre) seit (?P<d>{d})', r'vor & war :: vor wie ?vielen? (?:tagen|wochen|jahren) war (?P<d>{d})')
def since(m, q):
    s = m['d']; found = days_of(s, q, 0 if _dated(s) else -1); d, name = found[0] if found else (q.today, ''); n = (q.today - d).days
    if not found or n < 0:
        return None
    if n < 3 or s in ('yesterday', 'gestern'):
        return q.t('%s: %s.', '%s: %s.') % (_name(d, name, q), _far(-n, q))
    y, mo, _ = apart(d, q.today); what = q.t('%s (a %s)', 'Der %s (%s)') % (day_text(d, q.de, False), day_name(d, q.de)) if not name else _name(d, name, q) + q.t('', ',')
    return q.t('%s was %s ago', '%s war vor %s') % (what, many(n, 'day', q.de, True)) + (q.t(', that is %s.', ', das sind %s.') % apart_text(d, q.today, q.de) if y or mo else '.')


@rule(False, r"between|from & how|difference|number|time|days :: (?:how (?:many (?P<k>days|weeks|months|years|working days|business days|work days|weekdays|hours|nights)|long)(?: (?:is it|are there|are|is|lie|in total|do we have))*|(?:what is )?(?:the )?(?:difference(?: in days)?|number of (?P<k2>days|working days|business days|nights)|time|days|working days)) (?:between|from) (?P<a>{d}) (?:and|to|until|till|through) (?P<b>{d})", r"to|til & how|days :: (?:from )?(?P<a>{d}) (?:to|until|till) (?P<b>{d})(?: (?:is|are))? how many (?P<k>days|weeks|working days|nights)")
@rule(True, r'zwischen|von|vom :: (?:wie ?(?:viele (?P<k>tage|wochen|monate|jahre|arbeitstage|werktage|stunden|nächte)|lange)(?: (?:sind es|sind|liegen|ist es|ist|dauert es|haben wir))*|(?:was ist )?(?:die )?(?:differenz|zeit|anzahl der tage|tage|arbeitstage)) (?:zwischen|von|vom) (?P<a>{d}) (?:und|bis|bis zum|bis zur|bis zu) (?P<b>{d})(?: (?:sind es|liegen|ist es))?')
def between(m, q):
    g = m.groupdict(); first = days_of(g['a'], q); second = days_of(g['b'], q); k = g.get('k') or g.get('k2') or ''
    if not first or not second:
        return None
    a, b = first[0][0], second[0][0]
    if b < a and not _dated(g['b']):                                                   # from 20 December to 6 January
        b = next((x for x, _ in days_of(g['b'], Ask('', dt.datetime.combine(a, dt.time()), q.de, q.born), 1)), b)
    if a > b:
        a, b = b, a
    n = (b - a).days; head = q.t('From %s to %s: ', 'Von %s bis %s: ') % (day_text(a, q.de), day_text(b, q.de))
    if re.search(r'work|business|weekday|arbeit|werk', k + m[0].split(' between ')[0].split(' zwischen ')[0]):
        six = k == 'werktage'
        if n > 40000:
            return None
        w = sum((a + DAY * i).weekday() < (6 if six else 5) for i in range(n + 1))
        return head + q.t('%s working days, Monday to Friday, both days counted. Public holidays are not taken out.', '%s ' + ('Werktage, Montag bis Samstag' if six else 'Arbeitstage, Montag bis Freitag') + ', beide Tage mitgezählt. Feiertage sind nicht abgezogen.') % write(w, q.de)
    if k in ('hours', 'stunden'):
        return head + many(n * 24, 'hour', q.de) + '.'
    if k in ('nights', 'nächte'):
        return head + q.t('%s %s.' % (write(n, False), 'night' if n == 1 else 'nights'), '%s %s.' % (write(n, True), 'Nacht' if n == 1 else 'Nächte'))
    more = '' if n < 7 else weeks_text(n, q.de) if n < 60 or k in ('weeks', 'wochen') else apart_text(a, b, q.de)
    return head + many(n, 'day', q.de) + (q.t(', that is %s', ', das sind %s') % more if more else '') + q.t('. With both days counted it is %s.', '. Mit beiden Tagen gezählt sind es %s.') % write(n + 1, q.de)


@rule(False, r'th |st |nd |rd  & day of :: (?:(?:what|which) (?:day|date) is |when is )?(?:the )?(?P<n>\d{1,3})(?:st|nd|rd|th) day of (?:the year(?: (?P<y>\d{4}))?|(?P<y2>\d{4}))')
@rule(True, r'. tag :: (?:(?:welcher tag|welches datum|was|wann) ist )?(?:der )?(?P<n>\d{1,3})\. tag (?:(?:des|vom|im) jahre?s?(?: (?P<y>\d{4}))?|(?:von )?(?P<y2>\d{4}))')
def nth_day(m, q):
    y = int(m['y'] or m['y2'] or q.today.year); n = int(m['n']); d = safe(y, 1, 1)
    return None if not d or not 1 <= n <= (366 if _leap(y) else 365) else q.t('Day %d of %d is %s.', 'Der %d. Tag im Jahr %d ist %s.') % (n, y, day_text(d + DAY * (n - 1), q.de))


@rule(False, r'how & between|from & 0|1|2|3|4|5|6|7|8|9 :: how (?:many years|long)(?: (?:is it|are there|are|is|lie|passed))* (?:between|from) (?P<a>\d{4}) (?:and|to|until) (?P<b>\d{4})', r'how many & between|from & 0|1|2|3|4|5|6|7|8|9 :: how many decades (?:between|from) (?P<a>\d{4}) (?:and|to|until) (?P<b>\d{4})')
@rule(True, r'wie & zwischen|von & 0|1|2|3|4|5|6|7|8|9 :: wie ?(?:viele jahre|lange)(?: (?:sind es|sind|liegen|ist es|vergingen))* (?:zwischen|von) (?P<a>\d{4}) (?:und|bis) (?P<b>\d{4})(?: (?:vergangen|sind es))?')
def years_between(m, q):
    return many(abs(int(m['b']) - int(m['a'])), 'year', q.de) + '.'


@rule(False, r"in  & day|date|week|what|when :: (?:(?:what|which) (?:day|date|weekday)|what|when)(?: of the week)?(?: (?:is it|will it be|is|will|it be|it is|was it|was|do we have))* in (?P<s>{s})(?: time| from now)?", r"in  & date :: (?:what is )?(?:the )?date (?:in|today in) (?P<s>{s})", r"date|day & will|would :: what (?:will|would) the (?:date|day) be (?:in )?(?P<s>{s})(?: from (?:now|today))?", r"date|day & ago :: what was the (?:date|day) (?P<ago>{s}) ago", r"from|after :: (?:(?:what|which) (?:day|date|weekday)|what|when)?(?: ?(?:is it|will it be|is|will be|it is))* ?(?P<s2>{s}) (?:from (?:now|today|(?P<d>{d}))|after (?:today|(?P<d2>{d})))", r"ago|before :: (?:(?:what|which) )?(?:(?:date|day|weekday)|what)?(?: ?(?:was|is|it was|was it|it))* ?(?P<ago>{s}) (?:ago|before (?:today|(?P<d3>{d})))", r'plus|+ :: (?:what is )?(?P<d>{d}) (?:plus|\+) (?P<s2>{s})', r'minus|- :: (?:what is )?(?P<d3>{d}) (?:minus|-) (?P<ago>{s})')
@rule(True, r'tag|datum & in  :: (?:welche[rsn]?|was für ein(?:en)?) (?:tag|datum|wochentag)(?: (?:ist(?: es)?|haben wir|wird es|ist heute))? in (?P<s>{s})(?: sein)?', r'tag|datum & nach|ab :: (?:welche[rsn]?|was für ein) (?:tag|datum|wochentag)(?: (?:ist(?: es)?|haben wir))? (?P<s2>{s}) (?:nach (?P<d2>{d})|ab (?:heute|jetzt|(?P<d>{d})))', r'tag|datum & vor :: (?:welche[rsn]?|was für ein(?:en)?) (?:tag|datum|wochentag) (?:war(?: es)?|hatten wir) vor (?P<ago>{s})', r'nach|ab :: (?:was ist )?(?P<s2>{s}) (?:nach|ab) (?:heute|(?P<d2>{d}))', r'vor :: (?:was ist |was war )?(?P<ago>{s}) vor (?:heute|(?P<d3>{d}))', r'in  & was ist|datum|heute|wann :: (?:was ist |wann ist |heute |das datum )+in (?P<s>{s})', r'in  & welche :: in (?P<s>{s}) ist welche[rs] (?:tag|datum)', r'plus|+ :: (?:was ist )?(?P<d>{d}) (?:plus|\+) (?P<s2>{s})', r'minus|- :: (?:was ist )?(?P<d3>{d}) (?:minus|-) (?P<ago>{s})')
def shifted(m, q):
    g = m.groupdict(); back = bool(g.get('ago')); s = g.get('s') or g.get('s2') or g.get('ago'); base = g.get('d') or g.get('d2') or g.get('d3'); d = q.today; v = span(s, q.de)
    if base:
        found = days_of(base, q)
        if not found:
            return None
        d = found[0][0]
    if not v:
        return None
    if v[1] % 86400:                               # with hours it is a question about the clock
        return None if base or v[0] else moved(q, v[1], back)
    if abs(v[0]) > 12000 or v[1] / 86400 > 400000:
        return None
    try:
        end = later(d, -v[0] if back else v[0]); end = end and end + DAY * int(v[1] // 86400) * (-1 if back else 1)
    except OverflowError:
        return None
    if not end:
        return None
    if base:
        return q.t('%s %s %s is %s.', '%s %s %s ist %s.') % (said(s, q.de), q.t('before' if back else 'after', 'vor' if back else 'nach'), q.t('', 'dem ') + day_text(d, q.de, False), day_text(end, q.de))
    return (q.t('%s ago it was %s.', 'Vor %s war %s.') if back else q.t('In %s it is %s.', 'In %s ist %s.')) % (said(s, q.de, True), day_text(end, q.de))


def moved(q, seconds, back):
    """What the clock shows in 90 minutes."""
    end = q.now + dt.timedelta(seconds=int(seconds)) * (-1 if back else 1); day = '' if end.date() == q.today else ', ' + day_text(end.date(), q.de)
    return q.t('It %s %s%s.' % ('was' if back else 'will be', end.strftime('%H:%M'), day), 'Es %s %s Uhr%s.' % ('war' if back else 'ist dann', end.strftime('%H:%M'), day))


@rule(False, r'day|week|month & year|month|quarter :: (?:how many )?(?P<k>days|weeks|months)(?: (?:are|is|there|left|remain|remaining|do we have|still|does))*(?: (?:in|of|until the end of|to the end of|till the end of))? (?:this|the|the current) (?P<p>year|month|quarter)(?: (?:left|remaining|have left|still have))?', r'year & over|left|gone|passed :: how much (?:of (?:this|the) )?(?P<p>year)(?: is)?(?: already)?(?: left| over| gone| has passed)', r'percent|% & year :: (?:how many percent|what percent(?:age)?|how much percent) of the (?P<p>year) (?:is|has) (?:already )?(?:over|gone|passed|left)')
@rule(True, r'viele & jahr|monat|quartal :: wie ?viele (?P<k>tage|wochen|monate)(?: (?:hat|sind|bleiben|haben wir|noch|übrig|es))*(?: (?:von|in|im|bis zum ende))* (?:diese[srmn]{1,2}|des|das|dem|vom|der) (?P<p>jahre?s?|monate?s?)(?: (?:noch|übrig|übrig bleiben|noch übrig))?', r'jahr & übrig|vorbei|vergangen :: wie ?viel(?: prozent)? (?:vom|von diesem|des) (?P<p>jahre?s?) (?:ist |sind )?(?:schon |bereits |noch )?(?:übrig|vorbei|vergangen)')
def left(m, q):
    p = m['p']; end = dt.date(q.today.year, 12, 31) if p[0] in 'yj' else later(q.today.replace(day=1), 1) - DAY if p != 'quarter' else later(dt.date(q.today.year, (q.today.month - 1) // 3 * 3 + 1, 1), 3) - DAY
    n = (end - q.today).days; size = 366 if _leap(end.year) else 365; more = weeks_text(n, q.de)
    tail = q.t(' %d%% of the year is over.', ' %d %% des Jahres sind vorbei.') % (100 * q.today.timetuple().tm_yday // size) if p[0] in 'yj' else ''
    return q.t('After today there %s left, until %s%s.', 'Nach heute bleiben noch %s, bis %s%s.') % (q.t('is ' if n == 1 else 'are ', '') + many(n, 'day', q.de), day_text(end, q.de), ' (' + more + ')' if more else '') + tail


def _leap(y):
    return y % 4 == 0 and (y % 100 != 0 or y % 400 == 0)


@rule(False, r'leap :: (?:is|was|will) (?P<y>\d{1,4}) (?:be )?a leap year', r'leap :: (?:when is|what is|which (?:year )?is) the next leap year', r'how many days :: how many days (?:has|does|are in|are there in|had|did) (?:the year )?(?P<y>\d{4})(?: have)?', r'day & have|has|are|does|did|had :: how many days (?:has|does|are in|are there in|had|did) (?P<mo>' + MONTH + r')(?: (?P<y2>\d{4}))?(?: have)?')
@rule(True, r'schaltjahr :: (?:ist|war|wird) (?:das jahr )?(?P<y>\d{1,4}) ein schaltjahr', r'schaltjahr :: wann ist das nächste schaltjahr', r'tage & hat :: wie ?viele tage (?:hat|hatte) (?:das jahr )?(?P<y>\d{4})', r'tage & hat :: wie ?viele tage (?:hat|hatte) (?:der )?(?P<mo>' + MONTH + r')(?: (?P<y2>\d{4}))?')
def leap(m, q):
    g = m.groupdict()
    if g.get('mo'):
        y = int(g['y2'] or q.today.year); mo = MONTHS[g['mo']]
        return q.t('%s %d has %d days.', 'Der %s %d hat %d Tage.') % ((MONTHS_DE if q.de else MONTHS_EN)[mo - 1], y, monthrange(y, mo)[1]) if y else None
    if not g.get('y'):
        y = q.today.year + (0 if _leap(q.today.year) and q.today < dt.date(q.today.year, 3, 1) else 1)
        while not _leap(y):
            y += 1
        return q.t('The next leap year is %d. 29 February %d is a %s.', 'Das nächste Schaltjahr ist %d. Der 29. Februar %d ist ein %s.') % (y, y, day_name(dt.date(y, 2, 29), q.de))
    y = int(g['y']); yes = _leap(y)
    return None if y < 1583 else q.t('%d is %sa leap year: it has %d days.', '%d ist %s Schaltjahr: Es hat %d Tage.') % (y, q.t('' if yes else 'not ', 'ein' if yes else 'kein'), 365 + yes)


@rule(False, r'friday the 13th|friday the thirteenth :: (?:when is |what is )?(?:the )?next friday the (?:13th|thirteenth)', r'how many & day|tag|woch|abend :: how many (?P<w>' + WEEKDAY + r')s (?:are (?:there )?in|has|does) (?P<mo>' + MONTH + r')(?: (?P<y>\d{4}))?(?: have)?')
@rule(True, r'freitag & 13|dreizehnte :: (?:wann ist )?(?:der )?nächste freitag,? der (?:13\.?|dreizehnte)', r'wie & hat|gibt|sind im :: wie ?viele (?P<w>' + WEEKDAY + r')e (?:hat|gibt es im|sind im) (?:der )?(?P<mo>' + MONTH + r')(?: (?P<y>\d{4}))?')
def counted_days(m, q):
    g = m.groupdict()
    if not g.get('w'):
        d = q.today.replace(day=13); d = d if d >= q.today else later(d, 1)
        while d.weekday() != 4:
            d = later(d, 1)
        return q.t('The next Friday the 13th is %s (%s).', 'Der nächste Freitag, der 13., ist der %s (%s).') % (day_text(d, q.de, False), _far((d - q.today).days, q))
    y = int(g['y'] or q.today.year); a = safe(y, MONTHS[g['mo']], 1); w = WEEKDAYS[g['w']]
    if not a:
        return None
    days = [a + DAY * i for i in range((later(a, 1) - a).days) if (a + DAY * i).weekday() == w]
    return q.t('%d: %s.', '%d: %s.') % (len(days), joined([str(d.day) + q.t('', '.') for d in days], q.de) + ' ' + (MONTHS_DE if q.de else MONTHS_EN)[a.month - 1] + ' ' + str(y))


# ---------------------------------------------------------------- ages
_BORN = r"(?:born|birthday|date of birth|birth date)(?: (?:on|in|is|was|:))*"
_GEBOREN = r'(?:geboren(?: (?:am|im jahr|in|wurde|ist))*|geburtstag(?: (?:am|ist(?: der| am)?))?|geburtsdatum(?: ist)?)'


@rule(False, r"old & born|birthday|birth :: how (?:many (?P<k>days|weeks|months|hours) )?old (?:is|was|am|are|would|will|be|someone|somebody|a person|people|i|you|he|she|they|who|that|whose|if|when|with|were|,| )+ " + _BORN + r" (?P<d>{d})(?: (?:be )?(?:today|now))?", r"old|age & born|birthday|birth :: (?:i was|i am|i'm|my|someone|somebody|a person|he was|she was|if i was|who was|is|was|,| )* ?" + _BORN + r" (?P<d>{d})[,.;]? (?:how old|what is my age|what age)(?: (?:am|is|are|would|i|he|she|they|be|now|today))*", r"age & born|birthday|birth :: (?:what is )?(?:the )?age (?:of (?:someone|a person) )?" + _BORN + r" (?P<d>{d})")
@rule(True, r'alt :: wie (?:viele (?P<k>tage|wochen|monate) )?alt (?:ist|war|bin|sind|wäre|wird|jemand|eine person|man|ich|du|er|sie|der|die|das|wenn|mit|heute|jetzt|dem|,| )+ (?:am |im jahr |in |' + _GEBOREN + r' )?(?P<d>{d})(?: (?:geboren(?: (?:wurde|ist|bin|bist|sind|war))?|geburtstag (?:hat|habe)))?', r'alt & geboren :: (?:ich bin|jemand ist|wer|er ist|sie ist|ich wurde|wenn ich)? ?(?:am |im jahr |in )?(?P<d>{d}) geboren(?: (?:wurde|ist|bin))?[,.;]? wie alt (?:bin ich|ist er|ist sie|ist man|ist (?:die|diese) person|ist das)(?: (?:heute|jetzt))?', r'alt & geboren :: (?:ich bin |jemand ist )?geboren (?:am |im jahr |in )?(?P<d>{d})[,.;]? wie alt (?:bin ich|ist er|ist sie|ist man)(?: (?:heute|jetzt))?')
def age(m, q):
    g = m.groupdict(); s = g['d'].strip()
    if re.fullmatch(r'\d{4}', s):
        n = q.today.year - int(s); return None if not 0 < n < 130 else q.t('%d or %d years: %d after the birthday this year, %d before it.', '%d oder %d Jahre: %d nach dem Geburtstag in diesem Jahr, %d davor.') % (n - 1, n, n, n - 1)
    if not re.search(r'\d{4}|\d\d$', s) or not re.search(r'\d', s):
        return None
    lines = [aged(d, q, g.get('k') or '') for d, _ in days_of(s, q)[:2] if d < q.today]; return _both(lines, q) if lines else None


def aged(d, q, k=''):
    """'36 years old, born on Saturday, 12 May 1990. The next birthday (37) is in 137 days, on a Wednesday.'"""
    y, _, _ = apart(d, q.today); n = (q.today - d).days; years = many(y, 'year', q.de) if y else apart_text(d, q.today, q.de)
    if k:
        years = many(n, 'day', q.de) if k in ('days', 'tage') else weeks_text(n, q.de) if k in ('weeks', 'wochen') else many(n * 24, 'hour', q.de) if k == 'hours' else many(y * 12 + apart(d, q.today)[1], 'month', q.de)
    text = q.t('%s old, born on %s', '%s alt, geboren am %s') % (years, day_text(d, q.de))
    if y >= 130:
        return text + '.'
    nxt = next(x for x in (safe(q.today.year + i, d.month, d.day) or dt.date(q.today.year + i, 3, 1) for i in (0, 1)) if x >= q.today); n = (nxt - q.today).days
    return text + (q.t('. Today is the birthday!', '. Heute ist der Geburtstag!') if n == 0 else q.t('. The next birthday (%d) is in %s, on a %s.', '. Der nächste Geburtstag (%d) ist in %s, an einem %s.') % (nxt.year - d.year, many(n, 'day', q.de, True), day_name(nxt, q.de)))


@rule(False, r'old :: how (?:many (?P<k>days|weeks|months) )?old (?:am (?P<me>i)|is (?P<who>(?:my )?[a-zäöüß]+(?: [a-zäöüß]+)?))(?: (?:now|today))?', r'born|birthday & when|day :: (?:when|(?:on )?(?:what|which) (?:day|weekday)) (?:was|were) (?:(?P<me>i)|(?P<who>my [a-z]+(?: [a-z]+)?)) born')
@rule(True, r'alt :: wie (?:viele (?P<k>tage|wochen|monate) )?alt (?:bin (?P<me>ich)|ist (?P<who>(?:meine? )?[a-zäöüß]+(?: [a-zäöüß]+)?))(?: (?:jetzt|heute|gerade))?', r'geboren|geburtstag :: (?:wann|an welchem (?:tag|wochentag)) (?:bin (?P<me>ich)|(?:ist|wurde) (?P<who>meine? [a-zäöüß]+(?: [a-zäöüß]+)?)) geboren(?: worden)?', r'geburtstag :: wann ha(?:be|t) (?:(?P<me>ich)|(?P<who>(?:meine? )?[a-zäöüß]+(?: [a-zäöüß]+)?)) geburtstag')
def known_age(m, q):
    """How old the owner is, or someone whose birthday the owner told."""
    g = m.groupdict(); who = ('ich' if q.de else 'me') if g.get('me') else g['who']; d = q.born(who)
    if not d:
        return None
    if d.year == 1:                                # only the day is known, not the year
        nxt = next((x for x in (safe(q.today.year + i, d.month, d.day) for i in (0, 1)) if x and x >= q.today), None)
        return nxt and q.t('I only know the birthday: it is on %s (%s). I do not know the year.', 'Ich kenne nur den Geburtstag: Er ist am %s (%s). Das Jahr kenne ich nicht.') % (day_text(nxt, q.de), _far((nxt - q.today).days, q))
    return aged(d, q, g.get('k') or '') if d < q.today else None


# ---------------------------------------------------------------- birthdays in the owner's notes
_KIN = {w: k for k, words in {'mother': 'mum mom mama mommy mummy mutter mutti', 'father': 'dad papa daddy vater vati', 'wife': 'frau ehefrau', 'husband': 'mann ehemann', 'girlfriend': 'freundin', 'boyfriend': 'freund', 'son': 'sohn', 'daughter': 'tochter', 'brother': 'bruder',
        'sister': 'schwester', 'grandmother': 'grandma granny oma großmutter', 'grandfather': 'grandpa opa großvater', 'dog': 'hund hündin', 'cat': 'katze kater', 'uncle': 'onkel', 'aunt': 'tante', 'cousin': 'cousine', 'nephew': 'neffe', 'niece': 'nichte', 'boss': 'chef chefin',
        'partner': 'partnerin', 'child': 'kind', 'baby': ''}.items() for w in words.split()}
_BORN = (r"(?:my|(?P<w>.{2,30}?)['’]s?) birthday(?: is|:)? (?:on )?(?:the )?(?P<d>\S.*)", r"(?P<w>i|.{2,30}?) (?:was|were|am|is) born (?:on )?(?:the )?(?P<d>\S.*?)(?: in [a-z].*)?",
         r"(?:mein|(?P<w>.{2,30}?)s?['’]?) geburtstag ist (?:am )?(?:der |den )?(?P<d>\S.*)", r"(?:der )?geburtstag (?:von )?(?P<w>.{2,30}?) ist (?:am )?(?:der |den )?(?P<d>\d.*)",
         r"(?P<w>ich|.{2,30}?) (?:habe|hat) (?:am )?(?P<d>\d.*?) geburtstag", r"(?P<w>ich|.{2,30}?) (?:bin|ist|wurde) (?:am )?(?P<d>\d.*?)(?: in .+?)? geboren(?: worden)?")


def _who(s):
    """'meiner Mutter' and 'my mum' are the same person: 'my mother'. A name stays in small letters."""
    s = s.lower().strip(); m = re.fullmatch(r'(?:my|meine?[rsnm]?) (.+)', s); return '' if s in ('me', 'i', 'ich', 'my', 'mein') else 'my ' + _KIN.get(m[1], m[1]) if m else s


def birth(s, today):
    """'12 May 1990', 'May 12', '12.5.90', '1990-05-12' as a date; year 1 when none is said. None when it is none or has two meanings."""
    s = s.lower().strip(' .!'); day = r'(\d{1,2})(?:st|nd|rd|th|\.)?'; m = re.fullmatch(r'(\d{4})-(\d\d?)-(\d\d?)', s)
    if m:
        y, mo, d = m.groups()
    elif m := re.fullmatch(r'(\d{1,2})([./]) ?(\d{1,2})(?:[./] ?(\d{4}|\d\d))?', s):
        d, mark, mo, y = m.groups()
        if mark == '/' and d != mo and int(d) < 13 and int(mo) < 13:
            return None
        if mark == '/' and int(mo) > 12:
            d, mo = mo, d
    elif m := re.fullmatch(day + r'(?: of)? (%s)\.?(?:,? (\d{4}))?' % MONTH, s):
        d, mo, y = m[1], MONTHS[m[2]], m[3]
    elif m := re.fullmatch(r'(%s)\.? (?:the )?%s(?:,? (\d{4}))?' % (MONTH, day), s):
        d, mo, y = m[2], MONTHS[m[1]], m[3]
    else:
        return None
    y = int(y or 1); y += (1900 if y > today.year % 100 else 2000) if len(m[m.lastindex]) == 2 and m.re.groups == 4 and m[4] else 0; b = safe(y, int(mo), int(d)); return b if b and b <= today else None


def births(notes, who, today):
    """The birthday of somebody from what the owner told, the newest note first. @param notes texts like 'My mother was born on 3 March 1960.'"""
    want = _who(who); only_day = None
    for text in notes:
        t = ' '.join(re.sub(r'(?i)^owner said: ', '', text.strip()).split()).rstrip(' .!').lower()
        for p in _BORN:
            m = re.fullmatch(p, t)
            if not m:
                continue
            w = _who(m['w'] or '')
            if w != want and (not want or want.startswith('my ') or w.rstrip("s'’") != want.rstrip("s'’")):
                continue
            b = birth(m['d'], today)
            if b and b.year > 1:
                return b
            only_day = only_day or b
    return only_day


# ---------------------------------------------------------------- the clock
# ---------------------------------------------------------------- the clock
@rule(False, r'how|time|hours|duration & between|from & to|and|until|till|- :: (?:how (?:long|many hours|many minutes)(?: (?:is it|is|are|are there|does it take|do i (?:sleep|work)|did i (?:sleep|work)))*|(?:the )?(?:time|hours|duration)) (?:between|from) (?P<a>{t}) (?:and|to|until|till|-) (?P<b>{t})', r'from :: from (?P<a>{t}) (?:to|until|till|-) (?P<b>{t})(?: (?:is|are) how (?:long|many hours))?', r'how & if|when :: (?:if|when) i (?:sleep|work|slept|worked) from (?P<a>{t}) (?:to|until|till|-) (?P<b>{t}),? how (?:long|many hours)(?: (?:is that|do i sleep|do i work|did i sleep|did i work|are that))?')
@rule(True, r'zwischen|von & und|bis|- :: (?:wie ?(?:lange|viele stunden|viele minuten)(?: (?:ist es|sind es|sind|ist|liegen|dauert es|habe ich(?: geschlafen| gearbeitet)?|arbeite ich|schlafe ich))*|(?:die )?(?:zeit|dauer|stunden)) (?:zwischen|von) (?P<a>{t}) (?:und|bis|-) (?P<b>{t})(?: (?:uhr|sind es|ist es|geschlafen|gearbeitet))*', r'von & bis :: von (?P<a>{t}) bis (?P<b>{t})(?: (?:sind|ist) (?:es |das )?wie ?(?:lange|viele stunden))?')
def from_to(m, q):
    a, b = time_of(m['a']), time_of(m['b'])
    if a is None or b is None or a == b:
        return None
    n = (b - a) % 1440
    return q.t('From %s to %s%s: %s', 'Von %s bis %s%s: %s') % (clock(a, q.de), clock(b, q.de), q.t(' the next day', ' am nächsten Tag') if b < a else '', span_text(n * 60, q.de)) + (q.t(' (%s hours).', ' (%s Stunden).') % show(Fraction(n, 60), q.de)[1] if n % 60 and n > 60 else '.')


@rule(False, r'how & until|till|to |before :: how (?:long|many (?:hours|minutes))(?: (?:is it|are there|are left|left|is|do i have))*(?: (?:until|till|to|before)) (?P<a>{t})', r'how & since :: how (?:long|many (?:hours|minutes))(?: (?:is it|is|has it been|have passed|are|it is))* since (?P<b>{t})')
@rule(True, r'wie & bis :: wie ?(?:lange|viele (?:stunden|minuten))(?: (?:ist es|sind es|noch|habe ich|dauert es|es|sind))* bis (?P<a>{t})(?: uhr)?', r'wie & seit :: wie ?(?:lange|viele (?:stunden|minuten))(?: (?:ist es|sind es|es|sind|vergangen|her))* seit (?P<b>{t})(?: (?:uhr|vergangen|her))*')
def until_clock(m, q):
    g = m.groupdict(); a = time_of(g.get('a') or g.get('b')); now = q.now.hour * 60 + q.now.minute
    if a is None:
        return None
    if g.get('a') in ('midnight', 'mitternacht') and now:
        return q.t('%s until midnight. It is %s now.', 'Noch %s bis Mitternacht. Jetzt ist es %s.') % (span_text((1440 - now) * 60, q.de), clock(now, q.de))
    if g.get('b'):
        n = (now - a) % 1440 or 1440; return q.t('%s since %s%s. It is %s now.', '%s seit %s%s. Jetzt ist es %s.') % (span_text(n * 60, q.de), clock(a, q.de), q.t(' yesterday', ' gestern') if a >= now else '', clock(now, q.de))
    n = (a - now) % 1440 or 1440; return q.t('%s until %s%s. It is %s now.', 'Noch %s bis %s%s. Jetzt ist es %s.') % (span_text(n * 60, q.de), clock(a, q.de), q.t(' tomorrow', ' morgen') if a <= now else '', clock(now, q.de))


@rule(False, r'plus|+|and :: (?:what (?:time )?(?:is it|is|will it be) )?(?P<a>{t}) (?:plus|\+|and) (?P<s>{s})', r'after|before|from :: (?:what (?:time )?(?:is it|is|was it|will it be) )?(?P<s>{s}) (?P<w>after|before|from) (?P<a>{t})', r'minus|- :: (?:what (?:time )?(?:is it|is) )?(?P<a>{t}) (?P<w>minus|-) (?P<s>{s})', r'add :: add (?P<s>{s}) to (?P<a>{t})', r'time & in  :: what time (?:is it|will it be|is|it will be) in (?P<s>{s})(?: from now)?', r'time & was|ago :: what time was it (?P<ago>{s}) ago', r'if|when|start|begin|leave & when|what time :: (?:if|when) (?:i|it|we|the [a-z]+) (?:starts?|begins?|leaves?|go(?:es)?) (?:at )?(?P<a>{t}) (?:and (?:it )?(?:takes?|lasts?|drives?|needs?|works?)|for) (?P<s>{s}),? (?:when|what time|at what time) (?:does it end|do i arrive|is it over|do i finish|will i arrive|is it|does it finish)')
@rule(True, r'plus|+|und :: (?:wie spät ist es |was ist )?(?P<a>{t}) (?:plus|\+|und) (?P<s>{s})', r'nach|vor :: (?:wie spät ist es |was ist )?(?P<s>{s}) (?P<w>nach|vor) (?P<a>{t})', r'minus|- :: (?:was ist )?(?P<a>{t}) (?P<w>minus|-) (?P<s>{s})', r'in  & spät|uhr :: wie (?:spät|viel uhr) (?:ist es|wird es|es ist)(?: dann)? in (?P<s>{s})(?: sein)?', r'vor & spät|uhr :: wie (?:spät|viel uhr) war es vor (?P<ago>{s})')
def clock_plus(m, q):
    g = m.groupdict(); s = g.get('s') or g.get('ago'); v = span(s, q.de)
    if not v or v[0] or v[1] % 60 or v[1] > 86400 * 60:
        return None
    if not g.get('a'):
        return moved(q, v[1], bool(g.get('ago')))
    a = time_of(g['a'])
    if a is None:
        return None
    end = a + int(v[1] // 60) * (-1 if g.get('w') in ('before', 'vor', 'minus', '-') else 1); days = end // 1440
    when = '' if not days else q.t(' the next day', ' am nächsten Tag') if days == 1 else q.t(' the day before', ' am Tag davor') if days == -1 else q.t(', %d days later', ', %d Tage später') % days if days > 0 else q.t(', %d days before', ', %d Tage davor') % -days
    return q.t('That is %s%s.', 'Das ist %s%s.') % (clock(end % 1440, q.de), when)


# ---------------------------------------------------------------- the clock elsewhere
def _gap(seconds, q):
    return span_text(abs(seconds) // 60 * 60, q.de)


@rule(False, r"time & in  :: (?:what(?: is)? )?(?:the )?(?:current |local )?time(?: is it| is| it is)?(?: now| right now)? in (?P<x>{w})(?: now| right now)?", r'late|clock & in  :: how late is it in (?P<x>{w})')
@rule(True, r"spät|uhr|ortszeit & in |auf|bei :: (?:wie spät (?:ist es|es ist|ist|haben die es)|wie ?viel uhr (?:ist es|es ist|ist)|(?:was ist |wie ist )?(?:die )?(?:aktuelle )?(?:uhrzeit|ortszeit))(?: jetzt| gerade)? (?:in|auf|bei)(?: den| der| dem)? (?P<x>{w})(?: jetzt| gerade)?")
def there(m, q):
    lines = []
    for name, zone in calendar.places(m['x'], q.de) or []:
        t = calendar.at(zone, q.now)
        if t is None:
            return None
        off = calendar.offset(zone, q.now) - calendar.here(q.now); day = (t.date() - q.today).days
        lines.append((name, ('' if not day else day_name(t.date(), q.de) + ', ') + t.strftime('%H:%M') + q.t('', ' Uhr'),
                      q.t('the same time as here', 'dieselbe Zeit wie hier') if not off else _gap(off, q) + (q.t(' ahead of here', ' später als hier') if off > 0 else q.t(' behind here', ' früher als hier'))))
    return None if not lines else (q.t('In %s it is already %s, %s.', 'In %s ist es schon %s, %s.') if day > 0 else q.t('In %s it is still %s, %s.', 'In %s ist es noch %s, %s.') if day < 0 else q.t('In %s it is %s, %s.', 'In %s ist es %s, %s.')) % lines[0] if len(lines) == 1 else '\n'.join('- %s: %s (%s)' % x for x in lines)


@rule(False, r"time :: (?:what is )?(?:the )?time(?: zone)? difference (?:between (?P<a>{w}) and|to|with|from here to) (?P<b>{w})", r"ahead|behind :: how (?:many hours|far) (?:ahead|behind) (?:is|are) (?P<b>{w})", r"hours & ahead|behind :: how many hours is (?P<b>{w}) (?:ahead|behind)(?: of us)?")
@rule(True, r"zeit :: (?:wie (?:groß|hoch|viel) ist |was ist |welcher )?(?:die |der )?(?:zeitunterschied|zeitverschiebung|zeitdifferenz)(?: (?:ist|besteht))? (?:zwischen (?P<a>{w}) und|zu|zur|zum|nach|mit|in|in den) (?P<b>{w})")
def gap(m, q):
    here = ('here', 'hier', None); a = m.groupdict().get('a'); lines = []; base = calendar.places(a, q.de) if a not in here else None
    if a not in here and (not base or len(base) > 1):
        return None
    for name, zone in calendar.places(m['b'], q.de) or []:
        x, y = calendar.offset(zone, q.now), calendar.offset(base[0][1], q.now) if base else calendar.here(q.now)
        if x is None or y is None:
            return None
        other = base[0][0] if base else q.t('here', 'hier')
        lines.append(q.t('%s and %s have the same time now.', '%s und %s haben jetzt dieselbe Zeit.') % (name, other) if x == y else q.t('%s is %s ' + ('ahead of' if x > y else 'behind') + ' %s now.', 'In %s ist es jetzt %s ' + ('später' if x > y else 'früher') + ' als %s.') % (name, _gap(x - y, q), other if other in here else q.t('', 'in ') + other))
    return '\n'.join(lines) or None


_ZONES = {'est': 'New York', 'edt': 'New York', 'et': 'New York', 'cst': 'Chicago', 'ct': 'Chicago', 'mst': 'Denver', 'pst': 'Los Angeles', 'pdt': 'Los Angeles', 'pt': 'Los Angeles', 'bst': 'London', 'cet': 'Berlin', 'cest': 'Berlin', 'mez': 'Berlin', 'mesz': 'Berlin', 'jst': 'Tokyo', 'aest': 'Sydney', 'utc': 'UTC', 'gmt': 'UTC', 'zulu': 'UTC'}


@rule(False, r"it is & if|when :: (?:if|when) it is (?P<t>{t}) (?:in (?P<a>{w})|(?P<h>here)),? (?:what time|what|how late) (?:is it|will it be|is|is the time)(?: in (?P<b>{w})| (?P<h2>here))", r"in |to  :: (?:what is |what time is )?(?P<t>{t}) (?P<a>{w})(?: time)? (?:in|to) (?P<b>{w})(?: time)?", r"in  & to  :: (?:convert )?(?P<t>{t}) in (?P<a>{w}) to (?P<b>{w})(?: time)?")
@rule(True, r"spät|uhr & wenn :: wenn es (?:in (?P<a>{w})|(?P<h>hier)) (?P<t>{t}) ist,? (?:wie spät|wie ?viel uhr) ist es(?: dann)?(?: in (?P<b>{w})| (?P<h2>hier))", r"in  :: (?:was ist |wie spät ist )?(?P<t>{t}) (?P<a>{w})(?:er zeit)? in (?P<b>{w})")
def elsewhere(m, q):
    """When it is 15:00 in Berlin, what time is it in Tokyo?"""
    g = m.groupdict(); t = time_of(g['t']); find = lambda s, h: [(q.t('here', 'hier'), None)] if h or s in ('here', 'hier', 'us', 'uns', 'my time') else calendar.places(_ZONES.get(s, s), q.de)
    a, b = find(g.get('a'), g.get('h')), find(g.get('b'), g.get('h2'))
    if t is None or not a or not b or len(a) > 1 or a == b:
        return None
    off = lambda zone: calendar.here(q.now) if zone is None else calendar.offset(zone, q.now); x = off(a[0][1]); lines = []
    for name, zone in b:
        y = off(zone)
        if x is None or y is None:
            return None
        n = t + (y - x) // 60; day = n // 1440; place = name if zone is None else 'in ' + name; when = clock(n % 1440, q.de) + ('' if not day else q.t(' the next day', ' am nächsten Tag') if day > 0 else q.t(' the day before', ' am Tag davor'))
        lines.append(place + ' ' + when if q.de else when + ' ' + place)
    where = a[0][0] if a[0][1] is None else 'in ' + a[0][0]
    return q.t('When it is %s %s, it is %s (with the clocks of today).', 'Wenn es %s %s ist, ist es %s (nach den heutigen Uhren).') % ((where, clock(t, True), joined(lines, True)) if q.de else (clock(t, False), where, joined(lines, False)))


# ---------------------------------------------------------------- moon and the change of the clocks
_PHASE = {'full moon': 2, 'vollmond': 2, 'new moon': 0, 'neumond': 0, 'first quarter': 1, 'last quarter': 3}


@rule(False, r"moon|quarter & full|new|half|first|last :: (?:(?:when is|when will there be|when are|when do we have|what day is|what date is|date of) )?(?:the |a )?(?:(?P<l>next|last) )?(?P<p>full moon|new moon|half moon|first quarter|last quarter)(?: moon)?", r"moon & until|till :: how (?:many days|long)(?: is it| are there)?(?: until| till) (?:the )?(?:next )?(?P<p>full moon|new moon)", r"moon & was :: when was (?:the )?(?P<l>last) (?P<p>full moon|new moon)")
@rule(True, r'mond :: (?:(?:wann ist|wann haben wir|wann gibt es|wann war) )?(?:wieder )?(?:der |ein |den )?(?:(?P<l>nächste[rn]?|letzte[rn]?) )?(?:wieder )?(?P<p>vollmond|neumond|halbmond)', r'mond & bis :: wie (?:viele tage|lange)(?: ist es| sind es| dauert es)?(?: noch)? bis (?:zum )?(?:nächsten )?(?P<p>vollmond|neumond)')
def moon(m, q):
    g = m.groupdict(); now = q.now.replace(tzinfo=None); i = _PHASE.get(g['p']); back = (g.get('l') or '').startswith(('last', 'letzt'))
    if i is None:                                  # half moon: the nearer of the two
        i = 1 if calendar.moon(now, 1) < calendar.moon(now, 3) else 3
    when = calendar.moon(now, i, back); name = calendar.PHASES[i][q.de]
    return (q.t('The last %s was on %s at about %s (%s).', 'Der letzte %s war am %s gegen %s Uhr (%s).') if back else q.t('The next %s is on %s at about %s (%s).', 'Der nächste %s ist am %s gegen %s Uhr (%s).')) % (name, day_text(when.date(), q.de), when.strftime('%H:%M'), _far((when.date() - q.today).days, q))


@rule(False, r"moon :: (?:what (?:is )?|which )?(?:the )?(?:current )?(?:moon phase|phase (?:is the moon|of the moon|the moon is))(?: (?:is it|is|in|today|tonight|now|do we have|the moon in|right now))*", r"moon :: is (?:it|there|today|tonight) (?:a )?full moon(?: (?:today|tonight|now))?", r"moon :: how (?:does the moon look|is the moon|full is the moon)(?: (?:today|tonight|now))?")
@rule(True, r'mond :: (?:welche |was ist die |wie ist (?:die )?)?(?:aktuelle )?mondphase(?: (?:haben wir|ist|heute|gerade|jetzt|es))*', r'mond :: (?:ist heute|haben wir heute|ist|ist gerade|ist es) (?:gerade |heute )?vollmond', r'mond :: wie (?:steht|voll ist) der mond(?: (?:heute|gerade|jetzt))?')
def moon_phase(m, q):
    now = q.now.replace(tzinfo=None); name, lit, _ = calendar.moon_now(now)
    return q.t('%s, about %d%% lit. Full moon: %s. New moon: %s.', '%s, etwa %d %% beleuchtet. Vollmond: %s. Neumond: %s.') % (name[q.de], lit, day_text(calendar.moon(now, 2).date(), q.de), day_text(calendar.moon(now, 0).date(), q.de))


@rule(False, r"clock|time change|daylight saving|summer time|winter time :: when (?:do|are|will|is|does|did) (?:the |we |next )*(?:clocks?(?: next)? (?:change|changed|go (?:forward|back)|turned (?:forward|back))|time change|clock change|change the clocks?|turn (?:back |forward )?the clocks?(?: back| forward)?|set (?:back |forward )?the clocks?(?: back| forward)?|daylight savings?(?: time)?|summer time|winter time)(?: (?:start|end|begin|next|again|be))*", r"time change|clock change :: (?:the )?next (?:time change|clock change)")
@rule(True, r'zeitumstellung|sommerzeit|winterzeit :: (?:wann (?:ist|beginnt|endet|kommt|war) )?(?:wieder |die |nächste )*(?:zeitumstellung|sommerzeit|winterzeit)(?: (?:wieder|dieses jahr))?', r'uhr & stell :: wann (?:(?:werden|wird|muss ich|müssen wir) (?:wieder )?(?:die )?uhr(?:en)?(?: wieder)? (?:um|vor|zurück)?-?(?:gestellt|stellen)|(?:stellen wir|stellt man|stelle ich) (?:wieder )?(?:die )?uhr(?:en)?(?: wieder)? (?:um|vor|zurück))')
def clocks(m, q):
    found = calendar.change(q.now)
    if not found:
        return q.t('The clocks are not changed here in the next year.', 'Hier werden die Uhren im nächsten Jahr nicht umgestellt.')
    when, seconds = found; after = when + dt.timedelta(seconds=seconds)
    return q.t('On %s at %s the clocks go %s to %s (%s).', 'Am %s um %s Uhr werden die Uhren %s auf %s Uhr (%s).') % (day_text(when.date(), q.de), when.strftime('%H:%M'), q.t('forward' if seconds > 0 else 'back', 'vorgestellt' if seconds > 0 else 'zurückgestellt'), after.strftime('%H:%M'), _far((when.date() - q.today).days, q))
