"""Update 78: the days and times that follow a rule: feasts, the moon, the seasons, the change of the clocks, and what time it is elsewhere (used by native_exact).

Everything is worked out on the phone. The times of the world come from the time zones of Android, which the phone keeps up to date. The moon and the seasons
follow Jean Meeus, Astronomical Algorithms (chapters 27 and 49), good to about a minute."""
import datetime as dt
import math
import re
import unicodedata

DAY = dt.timedelta(days=1)


# ---------------------------------------------------------------- feasts
def easter(y):
    a, b, c = y % 19, y // 100, y % 100; d, e = b // 4, b % 4; g = (8 * b + 13) // 25; h = (19 * a + b - d - g + 15) % 30; i, k = c // 4, c % 4
    n = (32 + 2 * e + 2 * i - h - k) % 7; m = (a + 11 * h + 22 * n) // 451; x = h + n - 7 * m + 114
    return dt.date(y, x // 31, x % 31 + 1)


def _nth(y, month, weekday, n):
    """The nth Monday (0) … of a month; -1 is the last one."""
    if n > 0:
        first = dt.date(y, month, 1); return first + DAY * ((weekday - first.weekday()) % 7 + 7 * (n - 1))
    last = dt.date(y + month // 12, month % 12 + 1, 1) - DAY; return last - DAY * ((last.weekday() - weekday) % 7)


def _advent(y, n):
    eve = dt.date(y, 12, 24); return eve - DAY * ((eve.weekday() + 1) % 7) - DAY * 7 * (4 - n)


def _fixed(m, d):
    return lambda y: dt.date(y, m, d)


def _from_easter(n):
    return lambda y: easter(y) + DAY * n


# (English words, German words, the day of a year, English name, German name)
_FEASTS = (
    (r"new year'?s eve", r'silvester|sylvester', _fixed(12, 31), "New Year's Eve", 'Silvester'),
    (r"new year(?:'?s day)?|the new year", r'neujahr|neujahrstag|(?:das |dem )?neue[ns]? jahr', _fixed(1, 1), "New Year's Day", 'Neujahr'),
    (r"epiphany|three kings'? day", r'(?:heilige[n]? )?drei könige|dreikönigstag|heiligedreikönige', _fixed(1, 6), 'Epiphany', 'Heilige Drei Könige'),
    (r"(?:st\.? )?valentine'?s(?: day)?", r'valentinstag', _fixed(2, 14), "Valentine's Day", 'Valentinstag'),
    (r"(?:international )?women'?s day", r'(?:internationale[rn]? )?(?:welt)?frauentag', _fixed(3, 8), "International Women's Day", 'Internationaler Frauentag'),
    (r"st\.? patrick'?s day", r'st\.? patricks day', _fixed(3, 17), "St Patrick's Day", 'St. Patrick’s Day'),
    (r'rose monday|carnival monday', r'rosenmontag|karneval', _from_easter(-48), 'Carnival Monday', 'Rosenmontag'),
    (r'shrove tuesday|pancake day|mardi gras', r'faschingsdienstag|fastnachtsdienstag|veilchendienstag|fasching|fastnacht', _from_easter(-47), 'Shrove Tuesday', 'Faschingsdienstag'),
    (r'ash wednesday', r'aschermittwoch', _from_easter(-46), 'Ash Wednesday', 'Aschermittwoch'),
    (r'palm sunday', r'palmsonntag', _from_easter(-7), 'Palm Sunday', 'Palmsonntag'),
    (r'maundy thursday|holy thursday', r'gründonnerstag', _from_easter(-3), 'Maundy Thursday', 'Gründonnerstag'),
    (r'good friday', r'karfreitag', _from_easter(-2), 'Good Friday', 'Karfreitag'),
    (r'easter monday', r'ostermontag', _from_easter(1), 'Easter Monday', 'Ostermontag'),
    (r'easter(?: sunday)?', r'ostern|ostersonntag|osterfest', _from_easter(0), 'Easter Sunday', 'Ostersonntag'),
    (r"april fools'?(?: day)?", r'erster april|aprilscherz', _fixed(4, 1), "April Fools' Day", 'der 1. April'),
    (r"may day|international workers'? day", r'tag der arbeit|maifeiertag', _fixed(5, 1), 'May Day', 'Tag der Arbeit'),
    (r"mother'?s day", r'muttertag', lambda y: _nth(y, 5, 6, 2), "Mother's Day (second Sunday in May)", 'Muttertag'),
    (r'ascension(?: day)?', r'christi himmelfahrt|himmelfahrt|vatertag', _from_easter(39), 'Ascension Day', 'Christi Himmelfahrt (Vatertag)'),
    (r"father'?s day", r'father’s day', lambda y: _nth(y, 6, 6, 3), "Father's Day (third Sunday in June)", 'Vatertag in den USA'),
    (r'whit monday|pentecost monday', r'pfingstmontag', _from_easter(50), 'Whit Monday', 'Pfingstmontag'),
    (r'pentecost|whit sunday|whitsun', r'pfingsten|pfingstsonntag', _from_easter(49), 'Pentecost', 'Pfingstsonntag'),
    (r'corpus christi', r'fronleichnam', _from_easter(60), 'Corpus Christi', 'Fronleichnam'),
    (r'independence day|(?:the )?(?:4th|fourth) of july', r'unabhängigkeitstag', _fixed(7, 4), 'Independence Day', 'Unabhängigkeitstag der USA'),
    (r'assumption(?: day)?', r'mariä himmelfahrt|maria himmelfahrt', _fixed(8, 15), 'Assumption Day', 'Mariä Himmelfahrt'),
    (r'labor day', r'labor day', lambda y: _nth(y, 9, 0, 1), 'Labor Day', 'Labor Day'),
    (r'german unity day|(?:the )?day of german unity', r'(?:der )?tag der deutschen einheit', _fixed(10, 3), 'Day of German Unity', 'Tag der Deutschen Einheit'),
    (r'halloween', r'halloween', _fixed(10, 31), 'Halloween', 'Halloween'),
    (r'reformation day', r'reformationstag', _fixed(10, 31), 'Reformation Day', 'Reformationstag'),
    (r"all saints'?(?: day)?", r'allerheiligen', _fixed(11, 1), "All Saints' Day", 'Allerheiligen'),
    (r"st\.? martin'?s day", r'martinstag|sankt martin|st\.? martin|karnevalsbeginn', _fixed(11, 11), "St Martin's Day", 'Martinstag'),
    (r'repentance day', r'buß- und bettag|buß und bettag|bußtag', lambda y: dt.date(y, 11, 22) - DAY * ((dt.date(y, 11, 22).weekday() - 2) % 7), 'Repentance Day', 'Buß- und Bettag'),
    (r'(?:german )?memorial day of mourning', r'volkstrauertag', lambda y: _advent(y, 1) - DAY * 14, 'Day of Mourning', 'Volkstrauertag'),
    (r'sunday of the dead', r'totensonntag|ewigkeitssonntag', lambda y: _advent(y, 1) - DAY * 7, 'Sunday of the Dead', 'Totensonntag'),
    (r'thanksgiving(?: day)?', r'thanksgiving', lambda y: _nth(y, 11, 3, 4), 'Thanksgiving', 'Thanksgiving'),
    (r'black friday', r'black friday', lambda y: _nth(y, 11, 3, 4) + DAY, 'Black Friday', 'Black Friday'),
    (r'cyber monday', r'cyber monday', lambda y: _nth(y, 11, 3, 4) + DAY * 4, 'Cyber Monday', 'Cyber Monday'),
    (r"(?:the )?(?:first|1st)(?: sunday (?:of|in))? advent|advent", r'(?:der |dem )?(?:erste[rn]?|1\.) advent|advent|adventszeit', lambda y: _advent(y, 1), 'the first Sunday of Advent', '1. Advent'),
    (r"(?:the )?(?:second|2nd)(?: sunday (?:of|in))? advent", r'(?:der |dem )?(?:zweite[rn]?|2\.) advent', lambda y: _advent(y, 2), 'the second Sunday of Advent', '2. Advent'),
    (r"(?:the )?(?:third|3rd)(?: sunday (?:of|in))? advent", r'(?:der |dem )?(?:dritte[rn]?|3\.) advent', lambda y: _advent(y, 3), 'the third Sunday of Advent', '3. Advent'),
    (r"(?:the )?(?:fourth|4th)(?: sunday (?:of|in))? advent", r'(?:der |dem )?(?:vierte[rn]?|4\.) advent', lambda y: _advent(y, 4), 'the fourth Sunday of Advent', '4. Advent'),
    (r"(?:st\.? |saint )?nicholas'?(?: day)?", r'nikolaus|nikolaustag|sankt nikolaus', _fixed(12, 6), "St Nicholas' Day", 'Nikolaus'),
    (r'christmas eve', r'heilig ?abend|heilige[rn]? abend|weihnachten|weihnachtsabend|weihnacht|weihnachtsfest', _fixed(12, 24), 'Christmas Eve', 'Heiligabend'),
    (r'(?:christmas|xmas)(?: day)?', r'(?:erste[rn]? |1\. )?weihnachts(?:feier)?tag', _fixed(12, 25), 'Christmas Day', '1. Weihnachtsfeiertag'),
    (r"boxing day|st\.? stephen'?s day", r'(?:zweite[rn]?|2\.) weihnachts(?:feier)?tag', _fixed(12, 26), 'Boxing Day', '2. Weihnachtsfeiertag'))
_SEASONS = (
    (r'(?:the )?(?:start |beginning |first day )?(?:of )?(?:spring|vernal equinox|spring equinox)', r'frühlingsanfang|frühlingsbeginn|frühling|frühjahr|lenz|(?:frühlings-?)?tagundnachtgleiche', 0, 'the start of spring', 'Frühlingsanfang'),
    (r'(?:the )?(?:start |beginning |first day )?(?:of )?(?:summer|summer solstice|the longest day(?: of the year)?|longest day(?: of the year)?)', r'sommeranfang|sommerbeginn|sommer|sommersonnenwende|längste[rn]? tag(?: des jahres)?', 1, 'the start of summer (the longest day)', 'Sommeranfang (der längste Tag)'),
    (r'(?:the )?(?:start |beginning |first day )?(?:of )?(?:autumn|fall|autumnal equinox|autumn equinox)', r'herbstanfang|herbstbeginn|herbst|herbst-?tagundnachtgleiche', 2, 'the start of autumn', 'Herbstanfang'),
    (r'(?:the )?(?:start |beginning |first day )?(?:of )?(?:winter|winter solstice|the shortest day(?: of the year)?|shortest day(?: of the year)?)', r'winteranfang|winterbeginn|winter|wintersonnenwende|kürzeste[rn]? tag(?: des jahres)?', 3, 'the start of winter (the shortest day)', 'Winteranfang (der kürzeste Tag)'))


def feast(name, today, year=None, way=0, de=False):
    """(day, name) of a feast or season: of that year, or the next one (way 1), the last one (-1), this year's (0; the next one when it lies more than half a year back)."""
    name = name.strip(); order = (1, 0) if de else (0, 1)
    for col in order:
        for row in _FEASTS + _SEASONS:
            if not re.fullmatch(row[col], name):
                continue
            day = row[2] if callable(row[2]) else lambda y, i=row[2]: season(y, i).date()
            title = row[4] if de else row[3]
            if year is not None:
                return (day(year), title) if 1583 <= year <= 9000 else None
            d = day(today.year)
            if d < today and (way > 0 or way == 0 and (today - d).days > 183):
                d = day(today.year + 1)
            elif d > today and way < 0:
                d = day(today.year - 1)
            return d, title
    return None


# ---------------------------------------------------------------- sun and moon
def _local(jd):
    """A Julian day of the even time of astronomers as local clock time. Clocks are about 69 seconds behind it in these years."""
    seconds = (jd - 2440587.5) * 86400 - 69.2; return (dt.datetime(1970, 1, 1, tzinfo=dt.timezone.utc) + dt.timedelta(seconds=round(seconds))).astimezone().replace(tzinfo=None)


_SUN = ((2451623.80984, 365242.37404, 0.05169, -0.00411, -0.00057), (2451716.56767, 365241.62603, 0.00325, 0.00888, -0.0003), (2451810.21715, 365242.01767, -0.11575, 0.00337, 0.00078), (2451900.05952, 365242.74049, -0.06223, -0.00823, 0.00032))
_WAVES = ((485, 324.96, 1934.136), (203, 337.23, 32964.467), (199, 342.08, 20.186), (182, 27.85, 445267.112), (156, 73.14, 45036.886), (136, 171.52, 22518.443), (77, 222.54, 65928.934), (74, 296.72, 3034.906), (70, 243.58, 9037.513), (58, 119.81, 33718.147),
          (52, 297.17, 150.678), (50, 21.02, 2281.226), (45, 247.54, 29929.562), (44, 325.15, 31555.956), (29, 60.93, 4443.417), (18, 155.12, 67555.328), (17, 288.79, 4562.452), (16, 198.04, 62894.029), (14, 199.76, 31436.921), (12, 95.39, 14577.848), (12, 287.11, 31931.756), (12, 320.81, 34777.259), (9, 227.73, 1222.114), (8, 15.45, 16859.074))


def season(year, i):
    """When spring (0), summer, autumn or winter (3) begins in the northern half of the earth, as local time."""
    y = (year - 2000) / 1000; jd = sum(c * y ** n for n, c in enumerate(_SUN[i])); t = (jd - 2451545) / 36525; w = math.radians(35999.373 * t - 2.47)
    return _local(jd + 0.00001 * sum(a * math.cos(math.radians(b + c * t)) for a, b, c in _WAVES) / (1 + 0.0334 * math.cos(w) + 0.0007 * math.cos(2 * w)))


# Every row: what is multiplied into the sine (M of the sun, M' of the moon, F, the node), how often E counts, and the size for new moon, full moon and the quarters.
_MOON = ((0, 1, 0, 0, 0, -.4072, -.40614, -.62801), (1, 0, 0, 0, 1, .17241, .17302, .17172), (0, 2, 0, 0, 0, .01608, .01614, .00862), (0, 0, 2, 0, 0, .01039, .01043, .00804), (-1, 1, 0, 0, 1, .00739, .00734, .00454), (1, 1, 0, 0, 1, -.00514, -.00515, -.01183),
         (2, 0, 0, 0, 2, .00208, .00209, .00204), (0, 1, -2, 0, 0, -.00111, -.00111, -.0018), (0, 1, 2, 0, 0, -.00057, -.00057, -.0007), (1, 2, 0, 0, 1, .00056, .00056, .00027), (0, 3, 0, 0, 0, -.00042, -.00042, -.0004), (1, 0, 2, 0, 1, .00042, .00042, .00032), (1, 0, -2, 0, 1, .00038, .00038, .00032),
         (-1, 2, 0, 0, 1, -.00024, -.00024, -.00034), (0, 0, 0, 1, 0, -.00017, -.00017, -.00017), (2, 1, 0, 0, 0, -.00007, -.00007, -.00028), (0, 2, -2, 0, 0, .00004, .00004, .00002), (3, 0, 0, 0, 0, .00004, .00004, .00003), (1, 1, -2, 0, 0, .00003, .00003, .00003), (0, 2, 2, 0, 0, .00003, .00003, .00004),
         (1, 1, 2, 0, 0, -.00003, -.00003, -.00004), (-1, 1, 2, 0, 0, .00003, .00003, .00002), (-1, 1, -2, 0, 0, -.00002, -.00002, -.00005), (1, 3, 0, 0, 0, -.00002, -.00002, -.00002), (0, 4, 0, 0, 0, .00002, .00002, 0), (-2, 1, 0, 0, 0, 0, 0, .00004))
PHASES = (('new moon', 'Neumond'), ('first quarter', 'zunehmender Halbmond'), ('full moon', 'Vollmond'), ('last quarter', 'abnehmender Halbmond'))


def _phase(n, phase):
    k = n + phase / 4; t = k / 1236.85; e = 1 - .002516 * t - .0000074 * t * t; r = math.radians
    jd = 2451550.09766 + 29.530588861 * k + .00015437 * t ** 2 - .00000015 * t ** 3 + .00000000073 * t ** 4
    angles = (r(2.5534 + 29.1053567 * k - .0000014 * t ** 2 - .00000011 * t ** 3), r(201.5643 + 385.81693528 * k + .0107582 * t ** 2 + .00001238 * t ** 3 - .000000058 * t ** 4),
              r(160.7108 + 390.67050284 * k - .0016118 * t ** 2 - .00000227 * t ** 3 + .000000011 * t ** 4), r(124.7746 - 1.56375588 * k + .0020672 * t ** 2 + .00000215 * t ** 3))
    col = 5 if phase == 0 else 6 if phase == 2 else 7; jd += sum(row[col] * e ** row[4] * math.sin(sum(x * a for x, a in zip(row, angles))) for row in _MOON)
    if phase % 2:
        m, m2, f, _ = angles; w = .00306 - .00038 * e * math.cos(m) + .00026 * math.cos(m2) - .00002 * math.cos(m2 - m) + .00002 * math.cos(m2 + m) + .00002 * math.cos(2 * f); jd += w if phase == 1 else -w
    return _local(jd)


def moon(now, phase, back=False):
    """The next (or the last) new moon (0), first quarter (1), full moon (2) or last quarter (3) as local time."""
    n = int((now.year + now.timetuple().tm_yday / 365.25 - 2000) * 12.3685) - 2; times = [_phase(n + i, phase) for i in range(5)]
    return [x for x in times if x <= now][-1] if back else next(x for x in times if x > now)


def moon_now(now):
    """(the name of the present phase in English and German, how much of the moon is lit in per cent, days since new moon)."""
    age = (now - moon(now, 0, True)).total_seconds() / 86400; whole = (moon(now, 0) - moon(now, 0, True)).total_seconds() / 86400; part = age / whole; lit = round(50 * (1 - math.cos(2 * math.pi * part)))
    for i in range(4):                             # half a day around the exact moment the phase itself is named
        if min(abs((moon(now, i) - now).total_seconds()), abs((now - moon(now, i, True)).total_seconds())) < 43200:
            return PHASES[i], lit, age
    first, full, last = ((moon(now, i, True) - moon(now, 0, True)).total_seconds() > 0 for i in (1, 2, 3))
    return ((('waning crescent', 'abnehmende Mondsichel') if last else ('waning moon', 'abnehmender Mond')) if full else ('waxing moon', 'zunehmender Mond') if first else ('waxing crescent', 'zunehmende Mondsichel')), lit, age


# ---------------------------------------------------------------- the times of the world
# zone: names, English and German, the one to show first; a German name that differs stands behind the /
_PLACES = '''
Europe/Berlin|Berlin|Germany/Deutschland|Hamburg|Munich/München|Cologne/Köln|Frankfurt|Stuttgart|Leipzig|Dresden|Düsseldorf
Europe/Vienna|Vienna/Wien|Austria/Österreich|Salzburg|Graz|Innsbruck
Europe/Zurich|Zurich/Zürich|Switzerland/Schweiz|Geneva/Genf|Basel|Bern
Europe/London|London|Great Britain/Großbritannien|England|United Kingdom/Vereinigtes Königreich|uk|Scotland/Schottland|Edinburgh|Manchester|Liverpool
Europe/Dublin|Dublin|Ireland/Irland
Europe/Paris|Paris|France/Frankreich|Marseille|Lyon|Nice/Nizza
Europe/Madrid|Madrid|Spain/Spanien|Barcelona|Mallorca|Majorca/Mallorca|Valencia|Ibiza
Atlantic/Canary|the Canary Islands/Kanaren|Canary Islands/Kanarischen Inseln|Tenerife/Teneriffa|Gran Canaria|Fuerteventura|Lanzarote
Europe/Lisbon|Lisbon/Lissabon|Portugal|Porto
Europe/Rome|Rome/Rom|Italy/Italien|Milan/Mailand|Naples/Neapel|Venice/Venedig|Sicily/Sizilien
Europe/Amsterdam|Amsterdam|the Netherlands/Niederlande|Netherlands/Niederlanden|Holland|Rotterdam
Europe/Brussels|Brussels/Brüssel|Belgium/Belgien|Antwerp/Antwerpen
Europe/Luxembourg|Luxembourg/Luxemburg
Europe/Copenhagen|Copenhagen/Kopenhagen|Denmark/Dänemark
Europe/Stockholm|Stockholm|Sweden/Schweden|Malmö
Europe/Oslo|Oslo|Norway/Norwegen
Europe/Helsinki|Helsinki|Finland/Finnland
Atlantic/Reykjavik|Reykjavik|Iceland/Island
Europe/Warsaw|Warsaw/Warschau|Poland/Polen|Krakow/Krakau
Europe/Prague|Prague/Prag|Czech Republic/Tschechien|Czechia/Tschechien
Europe/Bratislava|Bratislava|Slovakia/Slowakei
Europe/Budapest|Budapest|Hungary/Ungarn
Europe/Ljubljana|Ljubljana|Slovenia/Slowenien
Europe/Zagreb|Zagreb|Croatia/Kroatien|Split
Europe/Belgrade|Belgrade/Belgrad|Serbia/Serbien
Europe/Sarajevo|Sarajevo|Bosnia/Bosnien
Europe/Athens|Athens/Athen|Greece/Griechenland|Crete/Kreta|Rhodes/Rhodos
Europe/Bucharest|Bucharest/Bukarest|Romania/Rumänien
Europe/Sofia|Sofia|Bulgaria/Bulgarien
Europe/Istanbul|Istanbul|Turkey/Türkei|Ankara|Antalya
Europe/Kyiv|Kyiv/Kiew|Kiev/Kiew|Ukraine
Europe/Moscow|Moscow/Moskau|Saint Petersburg/Sankt Petersburg
Europe/Minsk|Minsk|Belarus
Europe/Riga|Riga|Latvia/Lettland
Europe/Vilnius|Vilnius|Lithuania/Litauen
Europe/Tallinn|Tallinn|Estonia/Estland
Europe/Malta|Malta
Asia/Nicosia|Cyprus/Zypern|Nicosia/Nikosia
Africa/Cairo|Cairo/Kairo|Egypt/Ägypten|Hurghada
Africa/Tunis|Tunis|Tunisia/Tunesien
Africa/Casablanca|Casablanca|Morocco/Marokko|Marrakesh/Marrakesch
Africa/Lagos|Lagos|Nigeria
Africa/Nairobi|Nairobi|Kenya/Kenia
Africa/Johannesburg|Johannesburg|South Africa/Südafrika|Cape Town/Kapstadt
Africa/Accra|Accra|Ghana
Africa/Addis_Ababa|Addis Ababa/Addis Abeba|Ethiopia/Äthiopien
Africa/Algiers|Algiers/Algier|Algeria/Algerien
Asia/Dubai|Dubai|United Arab Emirates/Vereinigte Arabische Emirate|Abu Dhabi
Asia/Qatar|Doha|Qatar/Katar
Asia/Riyadh|Riyadh/Riad|Saudi Arabia/Saudi-Arabien|Mecca/Mekka
Asia/Jerusalem|Jerusalem|Israel|Tel Aviv
Asia/Beirut|Beirut|Lebanon/Libanon
Asia/Baghdad|Baghdad/Bagdad|Iraq/Irak
Asia/Tehran|Tehran/Teheran|Iran
Asia/Kabul|Kabul|Afghanistan
Asia/Karachi|Karachi/Karatschi|Pakistan|Lahore|Islamabad
Asia/Kolkata|New Delhi/Neu-Delhi|India/Indien|Delhi|Mumbai|Bangalore|Kolkata/Kalkutta|Chennai
Asia/Colombo|Colombo|Sri Lanka
Asia/Kathmandu|Kathmandu|Nepal
Asia/Dhaka|Dhaka|Bangladesh/Bangladesch
Asia/Yangon|Yangon|Myanmar
Asia/Bangkok|Bangkok|Thailand|Phuket
Asia/Ho_Chi_Minh|Ho Chi Minh City/Ho-Chi-Minh-Stadt|Vietnam|Hanoi|Saigon
Asia/Jakarta|Jakarta|Java
Asia/Makassar|Bali|Denpasar
Asia/Kuala_Lumpur|Kuala Lumpur|Malaysia
Asia/Singapore|Singapore/Singapur
Asia/Manila|Manila|the Philippines/Philippinen|Philippines/Philippinen
Asia/Hong_Kong|Hong Kong/Hongkong
Asia/Shanghai|Beijing/Peking|China|Shanghai/Schanghai|Shenzhen|Peking
Asia/Taipei|Taipei/Taipeh|Taiwan
Asia/Seoul|Seoul|South Korea/Südkorea|Korea|Busan
Asia/Pyongyang|Pyongyang/Pjöngjang|North Korea/Nordkorea
Asia/Tokyo|Tokyo/Tokio|Japan|Osaka|Kyoto|Tokio
Asia/Ulaanbaatar|Ulaanbaatar/Ulan Bator|Mongolia/Mongolei
Asia/Almaty|Almaty|Kazakhstan/Kasachstan
Asia/Tashkent|Tashkent/Taschkent|Uzbekistan/Usbekistan
Asia/Tbilisi|Tbilisi/Tiflis|Georgia/Georgien
Asia/Yerevan|Yerevan/Eriwan|Armenia/Armenien
Asia/Baku|Baku|Azerbaijan/Aserbaidschan
Asia/Vladivostok|Vladivostok/Wladiwostok
Australia/Sydney|Sydney|Canberra
Australia/Melbourne|Melbourne
Australia/Brisbane|Brisbane
Australia/Perth|Perth
Australia/Adelaide|Adelaide
Australia/Darwin|Darwin
Pacific/Auckland|Auckland|New Zealand/Neuseeland|Wellington|Christchurch
Pacific/Fiji|Fiji/Fidschi
Pacific/Honolulu|Honolulu|Hawaii
Pacific/Tahiti|Tahiti
America/New_York|New York|New York City|Boston|Washington|Washington DC|Miami|Philadelphia|Atlanta|Florida|Orlando|Detroit
America/Chicago|Chicago|Dallas|Houston|Texas|Austin|New Orleans|Minneapolis
America/Denver|Denver|Colorado|Salt Lake City
America/Phoenix|Phoenix|Arizona
America/Los_Angeles|Los Angeles|San Francisco|California/Kalifornien|Seattle|Las Vegas|San Diego|Hollywood|Silicon Valley
America/Anchorage|Anchorage|Alaska
America/Toronto|Toronto|Ottawa|Montreal
America/Vancouver|Vancouver
America/Edmonton|Calgary|Edmonton
America/Winnipeg|Winnipeg
America/Halifax|Halifax
America/Mexico_City|Mexico City/Mexiko-Stadt|Mexico/Mexiko
America/Cancun|Cancun/Cancún
America/Havana|Havana/Havanna|Cuba/Kuba
America/Santo_Domingo|Santo Domingo|the Dominican Republic/Dominikanische Republik|Dominican Republic/Dominikanischen Republik|Punta Cana
America/Jamaica|Jamaica/Jamaika|Kingston
America/Costa_Rica|Costa Rica
America/Panama|Panama
America/Bogota|Bogota/Bogotá|Colombia/Kolumbien
America/Lima|Lima|Peru
America/Caracas|Caracas|Venezuela
America/La_Paz|La Paz|Bolivia/Bolivien
America/Santiago|Santiago|Santiago de Chile|Chile
America/Argentina/Buenos_Aires|Buenos Aires|Argentina/Argentinien
America/Montevideo|Montevideo|Uruguay
America/Asuncion|Asunción|Paraguay
America/Sao_Paulo|São Paulo|Rio de Janeiro|Rio|Sao Paulo|Brasília
UTC|UTC|GMT|Greenwich'''
_WIDE = {'usa': ('New York', 'Chicago', 'Denver', 'Los Angeles'), 'us': None, 'the us': None, 'the usa': None, 'united states': None, 'the united states': None, 'america': None, 'amerika': None, 'vereinigten staaten': None,
         'canada': ('Vancouver', 'Calgary', 'Winnipeg', 'Toronto'), 'kanada': None, 'australia': ('Perth', 'Adelaide', 'Brisbane', 'Sydney'), 'australien': None, 'russia': ('Moscow', 'Vladivostok'), 'russland': None, 'brazil': ('São Paulo',), 'brasilien': None, 'indonesia': ('Jakarta', 'Bali'), 'indonesien': None}
_ZONES = {}


def _table():
    if not _ZONES:
        for line in _PLACES.strip().split('\n'):
            zone, *rest = line.split('|')
            for name in rest:
                en, _, de = name.partition('/'); de = de or en
                for x in (en, de):
                    _ZONES.setdefault(x.lower(), (en, de, zone))
        for x in list(_ZONES):
            _ZONES.setdefault(_plain(x), _ZONES[x])
    return _ZONES


def _plain(s):
    """'são paulo' as many people type it: 'sao paulo'."""
    return ''.join(c for c in unicodedata.normalize('NFD', s) if not unicodedata.combining(c))


def places(text, de=False):
    """[(name, zone)] for a city, a country with one time, or a wide country (its main times). None when it is not known."""
    key = re.sub(r'^(?:the |den |der |dem )', '', text.strip().lower()); key = {'us': 'usa', 'united states': 'usa', 'america': 'usa', 'amerika': 'usa', 'vereinigten staaten': 'usa', 'kanada': 'canada', 'australien': 'australia', 'russland': 'russia', 'brasilien': 'brazil', 'indonesien': 'indonesia'}.get(key, key); table = _table()
    if _WIDE.get(key):
        return [(table[x.lower()][de], table[x.lower()][2]) for x in _WIDE[key]]
    found = table.get(key) or table.get('the ' + key); return [(re.sub('^the ', '', found[de]) if de else found[0], found[2])] if found else None


def offset(zone, now):
    """Seconds the clocks of a zone are ahead of Greenwich at this moment. None when it is unknown."""
    stamp = now.timestamp()
    if zone == 'UTC':
        return 0
    try:
        from java import jclass                    # on the phone: Android keeps its zones up to date
        z = jclass('java.util.TimeZone').getTimeZone(zone); return z.getOffset(int(stamp * 1000)) // 1000 if str(z.getID()) == zone else None
    except ImportError:
        pass
    except Exception:
        return None
    try:
        import zoneinfo
        return int(dt.datetime.fromtimestamp(stamp, zoneinfo.ZoneInfo(zone)).utcoffset().total_seconds())
    except Exception:
        return None


def here(now):
    return int(now.astimezone().utcoffset().total_seconds())


def at(zone, now):
    """What the clocks show there."""
    seconds = offset(zone, now); return None if seconds is None else (now.astimezone(dt.timezone.utc) + dt.timedelta(seconds=seconds)).replace(tzinfo=None)


def change(now):
    """The next change of the clocks here: (local time before it, seconds they are moved). None when there is none in a year."""
    a = now.astimezone(dt.timezone.utc); mine = lambda t: t.astimezone().utcoffset()
    for i in range(1, 400):
        b = now.astimezone(dt.timezone.utc) + DAY * i
        if mine(a) != mine(b):
            while b - a > dt.timedelta(seconds=30):
                middle = a + (b - a) / 2; a, b = (middle, b) if mine(middle) == mine(a) else (a, middle)
            moment = b.replace(second=0, microsecond=0) + (dt.timedelta(minutes=1) if b.second >= 30 else dt.timedelta()); before = mine(a)
            return (moment + before).replace(tzinfo=None), int((mine(b) - before).total_seconds())
        a = b
    return None
