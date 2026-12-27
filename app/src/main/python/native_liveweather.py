"""Update 78: weather, air and pollen for live data (native_live). The service is Open-Meteo: free for private use, no key, no login,
data under CC BY 4.0 (named in every answer). Only the name of a place and its rounded position go there.

Everything in an answer is worked out by code from the numbers of the service. A missing number is left out, never filled in."""
import datetime as dt
import re
import urllib.parse
import native_livetime as time

GEO, FORECAST, AIR = 'https://geocoding-api.open-meteo.com/v1/search', 'https://api.open-meteo.com/v1/forecast', 'https://air-quality-api.open-meteo.com/v1/air-quality'
SOURCE = 'https://open-meteo.com/'

# ---- what is asked ---------------------------------------------------------------------------------------------------

_NO = re.compile(r"(?i)(?<!\w)(?:was ist (?:das )?wetter|what is (?:the )?weather\W*$|unterschied|difference|entsteh\w*|warum|wieso|weshalb|why|wie kommt es|app|apps|programm\w*|code|script|skript|website|webseite|widget|funktion|api|gedicht|geschichte|poem|story|lied|song|witz|joke|"
                 r"mars|venus|jupiter|saturn|planet\w*|klima\w*|climate|übersetz\w*|translate|bedeutet|heißt|meaning|word|wort|mag|magst|liebe|love|liebst|hasse|hate|prefer|erklär\w*|explain|bauernregel\w*|bild|picture|male?|draw|wetterfrosch|"
                 r"im (?:" + time.MONTH + r"|sommer|winter|frühling|herbst)|in (?:summer|winter|spring|autumn|fall|" + time.MONTH + r")|1\d{3}|20[01]\d|202[0-4]|normalerweise|usually|typically|durchschnitt\w*|average|rekord\w*|record|jemals|ever)(?!\w)")
_ASPECTS = (
    ('pollen', r'pollen\w*|heuschnupfen\w*|hay ?fever|birkenpollen|gräserpollen'),
    ('air', r"luftqualität|luftverschmutzung|feinstaub\w*|ozonwerte?|air quality|air pollution|smog|aqi|wie (?:gut |schlecht |sauber )?ist (?:heute |gerade |jetzt |aktuell )?die luft(?=(?: (?:heute|gerade|jetzt|aktuell))?(?: in (?!de[rmn] |eine[rmn] )| hier| draußen| bei (?:mir|uns)|\W*$))|how(?:'s| is) the air(?=(?: (?:today|right now))?(?: in (?!the |an? )| here| outside|\W*$))"),
    ('uv', r'uv[- ]?(?:index|wert|strahlung)|sonnenbrand|sunburn|sonnencreme|sunscreen'),
    ('sun', r'sonnenuntergang\w*|sonnenaufgang\w*|sunset|sunrise|sonne (?:heute |morgen )?(?:auf|unter)|sun (?:go down|set|rise|come up)|geht (?:\w+ ){0,3}die sonne|does the sun|wird es (?:heute |morgen )?(?:dunkel|hell)|(?:get|gets) (?:dark|light)'),
    ('umbrella', r'(?:regen)?schirm|umbrella|regenjacke|raincoat|rain jacket'),
    ('snow', r'schneit|geschneit|schneien|schnee|schneefall|snow|snowing|snowfall'),
    ('storm', r'gewitter\w*|gewittert|blitz\w*|donner\w*|thunder\w*|lightning'),
    ('rain', r'regnet\w*|geregnet|regnen|regen|regenrisiko|regenwahrscheinlichkeit|rain|raining|rains|rainy|niederschlag\w*|trocken|dry|shower|showers|nieseln|nieselt|drizzle'),
    ('wind', r'wind|windig|windstärke|böen|stürmisch|stürmt|sturm|windy|gusts?|stormy|wie stark weht'),
    ('jacket', r'jacke|mantel|jacket|coat|kurze hose|shorts|handschuhe|gloves|mütze'),
    ('temperature', r'temperatur\w*|temperatures?|(?:wie|how) (?:warm|kalt|heiß|kühl|hot|cold|chilly)|wie viel grad|wieviel grad|how many degrees|(?:zu |too )?(?:warm|kalt|heiß|hot|cold) (?:draußen|outside|heute|today|morgen|tomorrow)|frost|friert|freezing'),
    ('general', r"wetter|wettervorhersage|wetterbericht|wetteraussichten|wetterlage|vorhersage|weather|weather'?s|forecast|sonnig|sunny|scheint (?:\w+ ){0,2}die sonne|bewölkt|cloudy|neblig|nebel|foggy"),
)
_ASPECT = [(name, re.compile(r'(?i)(?<!\w)(?:' + words + r')(?!\w)')) for name, words in _ASPECTS]
# Words that also stand in quite other questions: these need a day, a place or "outside" beside them.
_LOOSE = re.compile(r"(?i)(?<!\w)(?:schnee|snow|blitz\w*|donner\w*|lightning|regen|rain|trocken|dry|wind|sturm|jacke|mantel|jacket|coat|shorts|kurze hose|handschuhe|gloves|mütze|temperatur\w*|temperatures?|sonnenbrand|sunburn|sonnencreme|sunscreen|pollen|nebel|frost|smog|vorhersage|forecast|wie (?:warm|kalt|heiß|kühl)|how (?:warm|cold|hot)|gewitter\w*|thunder\w*|schirm|umbrella|freezing|showers?|sonnenuntergang\w*|sonnenaufgang\w*|sunset|sunrise)(?!\w)")
_ASKING = re.compile(r"(?i)^\W*(?:wie|was|wird|ist|sind|gibt|gibt's|brauch\w*|muss|soll\w*|kann|regnet|schneit|stürmt|gewittert|scheint|wann|kommt|kommen|bleibt|haben|hat|sag\w*|zeig\w*|how|what|what's|whats|will|is|are|do|does|should|can|when|when's|tell|show|give|any|it's|hey|hi|hallo|gen)(?!\w)|\?\s*$")
# A remark about the weather is no question about it.
_SAYS = re.compile(r"(?i)(?<!\w)(?:seit|war|waren|was|schön\w*|toll\w*|herrlich\w*|schlecht\w*|mies\w*|blöd\w*|nice|great|lovely|beautiful|awful|terrible|bad (?:weather|day)|so bad|leider|endlich|finally|dank|trotz|wegen|weil|because|immer|ständig|dauernd|always|wechselt|umschlägt|nerv\w*|gefällt|gefallen|since|again|schon wieder)(?!\w)(?!.*(?i:wie|was|welche|how|what)\W)")
_HERE = re.compile(r'(?i)(?<!\w)(?:hier|bei (?:mir|uns)|draußen|outside|here|zu ?hause|daheim|at home|in (?:der|meiner) (?:nähe|stadt|gegend)|near me|in my (?:area|town|city)|around here|mein(?:em|en)? ort)(?!\w)')

# Words of such questions that are never part of a place.
_STOP = set("""wie was wird werden ist sind war es das wetter wettervorhersage wetterbericht wetteraussichten wetterlage vorhersage aussichten draußen so denn eigentlich bitte mal mir sag sage zeig zeige gib nenn nenne kannst können kann könnte du ich wir man
brauche brauch brauchen soll sollte sollen muss müssen nehmen mitnehmen anziehen einen eine einer ein kein keinen regenschirm schirm jacke mantel mütze handschuhe hose kurze regenjacke regnet regnen regen regenrisiko regenwahrscheinlichkeit niederschlag schneit schneien schnee schneefall gewitter gewittern gewittert blitz stürmt stürmisch sturm wind
windig windstärke böen sonne sonnig scheint scheinen scheinst warm kalt heiß kühl wärmer kälter temperatur temperaturen grad celsius hat haben gibt gibts geben noch auf geht unter gehen wann wo ob dass sonnenaufgang sonnenuntergang aufgeht untergeht uv uv-index index strahlung pollen pollenflug pollenbelastung
belastung luft luftqualität luftverschmutzung feinstaub feinstaubwerte ozon ozonwerte ozonwert werte viel wieviel viele hoch stark und oder dann auch schon hier nochmal aktuelle aktueller aktuellen wahrscheinlich voraussichtlich trocken nass bleibt bleiben weht kommt kommen mit zu hallo hey hi gen genesis dunkel hell bewölkt neblig nebel sehr richtig
what what's whats how is the it it's will be weather weathers forecast like going to rain raining rainy rains snow snowing snowfall storm stormy thunder thunderstorm thunderstorms lightning umbrella raincoat do i we need should take bring wear a an jacket coat temperature temperatures degrees fahrenheit hot cold warm wind windy
gusts sunny sun sunrise sunset set rise when does are there any chance outside tell me show give please count air quality pollution uv or and dry wet get gets dark light still really much high shower showers drizzle cloudy foggy look looks looking expected today's hey any morgen heute der wieviele bekommen birkenpollen gräserpollen heuschnupfen sonnenbrand sonnencreme sunburn sunscreen fever hay gloves shorts bis
sagen sieht aussieht aussehen hört aufhören aufhört frost frieren friert kurzer raus time how's wird's geht's gibt's look's wissen weißt know ne nen ner geregnet geschneit did rained snowed has
""".split())
_JOIN = {'an', 'am', 'der', 'die', 'dem', 'den', 'ob', 'im', 'in', 'bei', 'auf', 'unter', 'vor', 'de', 'del', 'la', 'le', 'les', 'el', 'los', 'las', 'of', 'upon', 'on', 'the', 'sur', 'di', 'do', 'da', 'und', 'and', 'st', 'st.', ','}
_LEAD = {'in', 'für', 'fuer', 'bei', 'nach', 'at', 'for', 'near', 'around', 'of', 'von', 'im', 'am', 'auf', 'on', 'rund', 'um', 'over', 'über', 'the', 'den', 'dem', 'der', 'die', 'das'}
_OWN = re.compile(r"(?i)^(?:mein|meine|meiner|meinem|meinen|unser\w*|dein\w*|my|our|your|his|her|diese\w*|this|that|einem|einer|a|an|alle\w*|every\w*)(?!\w)")


def place_in(rest):
    """The place in what is left of a question after its days and hours were taken out: "" when none is named."""
    text = re.sub(r"[„“”\"()]|(?<!\w)-|-(?!\w)", ' ', _HERE.sub(' ', rest))
    words = re.findall(r"[^\s?!,;:]+|,", text)                        # a comma may lead to the region: "Paris, Texas"
    clean = [w.strip(".'") if not re.fullmatch(r'(?i)st\.', w) else w for w in words]
    best = []
    for start in range(len(clean)):                                    # after "in", "für", "for" … the place begins
        if clean[start].lower() in _LEAD and start + 1 < len(clean):
            got = _run(clean[start + 1:])
            if got:
                best = got
                break
    if not best:                                                       # "Köln Wetter": what no other word explains
        run, runs, short = [], [], len(clean) <= 3
        for w in clean + ['']:
            if w and w.lower() not in _STOP and w.lower() not in _LEAD and (short or run or not w[0].islower()):
                run.append(w)
            elif w and run and w.lower() in _JOIN:
                run.append(w)
            elif run:
                runs.append(run)
                run = []
        runs = [_run(r) for r in runs]
        best = max((r for r in runs if r), key=len, default=[])
    name = re.sub(r'^(?:(?:D|A|CH)-?)?\d{4,5} (?=[^\W\d_]{2})', '', ' '.join(best).replace(' ,', ','))          # "50667 Köln": the name says it, the service knows only few codes
    return '' if not name or len(name) > 60 or _OWN.match(name) or not re.search(r'[^\W\d_]{2}|^\d{4,5}$', name) else name


def _run(words):
    out = []
    for w in words:
        low = w.lower()
        if low in _STOP and low not in _JOIN or not w:
            break
        out.append(w)
    while out and out[-1].lower() in _JOIN | _LEAD:
        out.pop()
    while out and out[0].lower() in _LEAD:
        out.pop(0)
    return [] if len(out) > 6 else out


def wanted(text, now, german):
    """What is asked about the weather, or None. {'aspect', 'days': ['2026-12-27'], 'part', 'hour', 'week', 'place', 'named'}"""
    when = time.when(text, now)
    feast = None if when.named else time.feast(text)
    if feast:                                                              # "Schneit es an Heiligabend?"
        date = feast[2](now.year)
        when.days, when.rest = [date if date >= now.date() else feast[2](now.year + 1)], re.sub(r'(?i)(?:\b(?:an|am|zu|on|at)\s+)?(?<!\w)(?:' + '|'.join(f[2] for f in time.FEASTS) + r')(?!\w)', ' ', when.rest)
    if _NO.search(when.rest) or _NO.search(re.sub(r'(?i)\b(?:' + time.MONTH + r')\b', ' ', text)) or len(text) > 200:
        return None
    aspect = next((name for name, rule in _ASPECT if rule.search(text)), None)
    if aspect is None or aspect == 'umbrella' and not re.search(r'(?i)brauch|nehm|nötig|nutz|need|take|bring|carry|soll|should|lohnt|ohne', text) or not text.rstrip().endswith('?') and _SAYS.search(text):
        return None
    place, here = place_in(when.rest), bool(_HERE.search(when.rest))
    strong = re.search(r"(?i)(?<!\w)(?:wetter\w*|weather\W?s?|luftqualität|air quality|uv[- ]?index|pollenflug|pollenbelastung|pollen count|regnet es|schneit es|regenschirm|umbrella|wie windig|how windy|wird es regnen|forecast (?:for|in)|vorhersage (?:für|in))(?!\w)", text)
    if not strong and _LOOSE.search(text) and not (when.named or here or place and re.search(r'(?i)(?<!\w)(?:in|für|for|at)\s+' + re.escape(place.split()[0]), text)):
        return None
    if not (_ASKING.search(text) or len(text) < 60 and strong) or strong is None and not (when.named or here or _ASKING.search(text)):
        return None
    if re.search(r"(?i)(?<!\w)(?:geregnet|geschneit|gewittert|did it (?:rain|snow)|has it (?:rained|snowed|been raining))(?!\w)", text) and (not when.days or when.days[0] <= now.date()):
        when.days, aspect = when.days or [now.date() - dt.timedelta(days=1), now.date()], 'general'                          # what has fallen, not a forecast
    if when.week and len(when.days) < 3 and re.search(r'(?i)(?<!\w)(?:diese[rn]?|this)\s+(?:woche|week)', text):          # on a Sunday "this week" would be one day
        when.days = [now.date() + dt.timedelta(days=i) for i in range(7)]
    if when.days and (when.days[0] < now.date() - dt.timedelta(days=2) or when.days[0] > now.date() + dt.timedelta(days=15)):
        return {'aspect': 'far', 'days': [str(d) for d in when.days[:1]], 'part': None, 'hour': None, 'week': False, 'place': place}
    return {'aspect': aspect, 'days': [str(d) for d in when.days], 'part': when.part, 'hour': when.hour, 'week': when.week, 'place': place}


# ---- the addresses ---------------------------------------------------------------------------------------------------

def lands(name, german, home=None):
    """The countries in which a postal code is looked for; empty for a name. 50667 is Cologne, and the only place the service knows for it is a village in Iowa."""
    if not re.fullmatch(r'\d{4,5}', name):
        return ()
    near, code = ('DE',) if len(name) == 5 else ('AT', 'CH'), (home or {}).get('code') or ''
    return (code,) if code in near or code and code not in ('DE', 'AT', 'CH') else near if german or code else ()


def place_url(name, german, home=None):
    only = lands(name, german, home)
    return GEO + '?' + urllib.parse.urlencode({'name': name[:60], 'count': 10 if len(only) > 1 else 5, 'language': 'de' if german else 'en', 'format': 'json', **({'countryCode': only[0]} if len(only) == 1 else {})})


def forecast_url(place, days, today):
    first, last = min(days, default=today), max(days, default=today)
    fields = {'latitude': '%.2f' % place['lat'], 'longitude': '%.2f' % place['lon'], 'timezone': 'auto', 'forecast_days': max(8, min(16, (last - today).days + 2)),
              'current': 'temperature_2m,apparent_temperature,relative_humidity_2m,is_day,precipitation,weather_code,wind_speed_10m,wind_direction_10m,wind_gusts_10m',
              'hourly': 'temperature_2m,apparent_temperature,precipitation_probability,precipitation,weather_code,wind_speed_10m,wind_gusts_10m,is_day',
              'daily': 'weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,uv_index_max,precipitation_sum,precipitation_probability_max,snowfall_sum,wind_speed_10m_max,wind_gusts_10m_max,wind_direction_10m_dominant'}
    if first < today:
        fields['past_days'] = (today - first).days
    return FORECAST + '?' + urllib.parse.urlencode(fields, safe=',')


def air_url(place):
    return AIR + '?' + urllib.parse.urlencode({'latitude': '%.2f' % place['lat'], 'longitude': '%.2f' % place['lon'], 'timezone': 'auto', 'forecast_days': 4,
                                               'current': 'european_aqi,pm10,pm2_5,nitrogen_dioxide,ozone', 'hourly': 'european_aqi,alder_pollen,birch_pollen,grass_pollen,mugwort_pollen,olive_pollen,ragweed_pollen'}, safe=',')


def place_of(data, only=()):
    """The place out of an answer of the place search: name, region, country and position; None when there is none. `only`: the countries that count (a postal code)."""
    for r in time.rows(data, 'results')[:10]:
        if not isinstance(r, dict) or only and time.text(r.get('country_code'), 2).upper() not in only:
            continue
        lat, lon, name = _n(r.get('latitude', 0), -90, 90), _n(r.get('longitude', 0), -180, 180), time.text(r.get('name'))              # the service leaves out a zero
        if lat is None or lon is None:
            continue
        if name and -90 <= lat <= 90 and -180 <= lon <= 180:
            return {'name': name, 'region': time.text(r.get('admin1'), 60), 'country': time.text(r.get('country'), 60), 'code': time.text(r.get('country_code'), 2).upper(), 'lat': round(lat, 2), 'lon': round(lon, 2), 'land': time.text(r.get('feature_code')).startswith('PCL')}
    return None


# ---- the numbers -----------------------------------------------------------------------------------------------------

def _n(value, low, high):
    return float(value) if type(value) in (int, float) and low <= value <= high else None


def _code(value):
    return int(value) if type(value) in (int, float) and 0 <= value <= 99 else None


def _time(value):
    try:
        return dt.datetime.fromisoformat(str(value)[:16])
    except ValueError:
        return None


class Report:
    """The answer of the service in hours and days; what is missing or impossible is None."""

    def __init__(self, data):
        now = data.get('current') if isinstance(data.get('current'), dict) else {}
        self.at = _time(now.get('time'))
        self.now = self._hour(now, lambda key: now.get(key))
        self.now['humidity'], self.now['direction'] = _n(now.get('relative_humidity_2m'), 0, 100), _n(now.get('wind_direction_10m'), 0, 360)
        h = data.get('hourly') if isinstance(data.get('hourly'), dict) else {}
        self.hours = []
        for i, t in enumerate(time.rows(h, 'time')[:24 * 20]):
            if _time(t):
                self.hours.append({'t': _time(t), **self._hour(h, lambda key: self._at(h, key, i))})
        d = data.get('daily') if isinstance(data.get('daily'), dict) else {}
        self.days = {}
        for i, t in enumerate(time.rows(d, 'time')[:20]):
            if _time(str(t) + 'T00:00') is None:
                continue
            at = lambda key: self._at(d, key, i)
            self.days[_time(str(t) + 'T00:00').date()] = {'code': _code(at('weather_code')), 'high': _n(at('temperature_2m_max'), -90, 60), 'low': _n(at('temperature_2m_min'), -90, 60), 'up': _time(at('sunrise')), 'down': _time(at('sunset')), 'uv': _n(at('uv_index_max'), 0, 25),
                                                           'mm': _n(at('precipitation_sum'), 0, 2000), 'chance': _n(at('precipitation_probability_max'), 0, 100), 'snow': _n(at('snowfall_sum'), 0, 500), 'wind': _n(at('wind_speed_10m_max'), 0, 450), 'gust': _n(at('wind_gusts_10m_max'), 0, 450), 'direction': _n(at('wind_direction_10m_dominant'), 0, 360)}

    @staticmethod
    def _at(table, key, i):
        row = table.get(key)
        return row[i] if isinstance(row, list) and i < len(row) else None

    @staticmethod
    def _hour(table, at):
        return {'temp': _n(at('temperature_2m'), -90, 60), 'feels': _n(at('apparent_temperature'), -120, 80), 'chance': _n(at('precipitation_probability'), 0, 100), 'mm': _n(at('precipitation'), 0, 500), 'code': _code(at('weather_code')),
                'wind': _n(at('wind_speed_10m'), 0, 450), 'gust': _n(at('wind_gusts_10m'), 0, 450), 'night': at('is_day') == 0}

    def between(self, day, part):
        """The hours of a day, or of a part of it; for today only those still to come."""
        start = dt.datetime.combine(day, dt.time()) + dt.timedelta(hours=part[0] if part else 0)
        end = dt.datetime.combine(day, dt.time()) + dt.timedelta(hours=part[1] if part else 24)
        rows = [h for h in self.hours if start <= h['t'] < end]
        left = [h for h in rows if self.at is None or h['t'] >= self.at.replace(minute=0)]
        return left or rows


# number of the weather code (WMO) → German, English, sign
_CODES = {0: ('klar', 'clear', 'sun'), 1: ('meist klar', 'mostly clear', 'sun'), 2: ('teils bewölkt', 'partly cloudy', 'partly'), 3: ('bedeckt', 'overcast', 'cloud'), 45: ('Nebel', 'fog', 'fog'), 48: ('gefrierender Nebel', 'freezing fog', 'fog'),
          51: ('leichter Nieselregen', 'light drizzle', 'drizzle'), 53: ('Nieselregen', 'drizzle', 'drizzle'), 55: ('starker Nieselregen', 'heavy drizzle', 'drizzle'), 56: ('gefrierender Nieselregen', 'freezing drizzle', 'sleet'), 57: ('gefrierender Nieselregen', 'freezing drizzle', 'sleet'),
          61: ('leichter Regen', 'light rain', 'rain'), 63: ('Regen', 'rain', 'rain'), 65: ('starker Regen', 'heavy rain', 'rain'), 66: ('gefrierender Regen', 'freezing rain', 'sleet'), 67: ('gefrierender Regen', 'freezing rain', 'sleet'),
          71: ('leichter Schneefall', 'light snow', 'snow'), 73: ('Schneefall', 'snow', 'snow'), 75: ('starker Schneefall', 'heavy snow', 'snow'), 77: ('Schneegriesel', 'snow grains', 'snow'), 80: ('leichte Regenschauer', 'light showers', 'rain'), 81: ('Regenschauer', 'showers', 'rain'), 82: ('heftige Regenschauer', 'heavy showers', 'rain'),
          85: ('leichte Schneeschauer', 'light snow showers', 'snow'), 86: ('starke Schneeschauer', 'heavy snow showers', 'snow'), 95: ('Gewitter', 'thunderstorms', 'storm'), 96: ('Gewitter mit Hagel', 'thunderstorms with hail', 'storm'), 99: ('Gewitter mit Hagel', 'thunderstorms with hail', 'storm')}


def words(code, german):
    row = _CODES.get(code)
    return row[0 if german else 1] if row else ''


def sign(code):
    row = _CODES.get(code)
    return row[2] if row else ''


def _wind_from(degrees, german):
    return (('Norden', 'Nordosten', 'Osten', 'Südosten', 'Süden', 'Südwesten', 'Westen', 'Nordwesten') if german else ('the north', 'the northeast', 'the east', 'the southeast', 'the south', 'the southwest', 'the west', 'the northwest'))[int((degrees + 22.5) // 45) % 8]


def _span(hours, test, german):
    """"13–17 Uhr und 20–22 Uhr" for the hours that pass the test."""
    runs = []
    for h in hours:
        if test(h):
            if runs and h['t'] - runs[-1][1] <= dt.timedelta(hours=1):
                runs[-1][1] = h['t']
            else:
                runs.append([h['t'], h['t']])
    runs = sorted(sorted(runs, key=lambda r: r[0] - r[1])[:2])
    text = [('%d–%d Uhr' if german else '%d:00–%d:00') % (a.hour, (b.hour + 1) % 24 or 24) for a, b in runs]
    return (' und ' if german else ' and ').join(text)


def wet(h):
    return (h['chance'] is None or h['chance'] >= 45) and (h['mm'] or 0) >= 0.1 or (h['mm'] or 0) >= 0.4


_PARTS = {(6, 11): (' morning', ' früh'), (5, 10): (' morning', ' früh'), (6, 12): (' morning', ' früh'), (8, 12): (' morning', ' Vormittag'), (11, 14): (' noon', ' Mittag'), (13, 18): (' afternoon', ' Nachmittag'), (12, 18): (' afternoon', ' Nachmittag'),
          (17, 23): (' evening', ' Abend'), (22, 30): (' night', ' Nacht'), (21, 30): (' night', ' Nacht')}


# ---- the answer ------------------------------------------------------------------------------------------------------

def answer(job, place, data, german):
    """(text, card) for a question about the weather, or None when the service sent nothing that answers it."""
    r, T, N = Report(data), (lambda en, de: de if german else en), (lambda v, d=0: time.number(v, german, d))
    if r.at is None or not r.days:
        return None
    today = r.at.date()
    asked = [dt.date.fromisoformat(d) for d in job['days']]
    days = [d for d in (asked or [today]) if d in r.days]
    if not days:
        return None
    where = place['name'] + (T(' (middle of the country)', ' (Mitte des Landes)') if place.get('land') else '')
    IN = T('in ', 'in ') + where
    part, hour, aspect, out = job['part'], job['hour'], job['aspect'], []
    alone = len(days) == 1 and not job['week']

    def deg(v, d=0):
        return N(v, d) + ' °C'

    def now_line():
        n = r.now
        if n['temp'] is None:
            return ''
        feels = T(', feels like ', ', gefühlt ') + deg(n['feels']) if n['feels'] is not None and abs(n['feels'] - n['temp']) >= 2 else ''
        return T('It is ', 'Gerade sind es ') + deg(n['temp']) + ' ' + IN + T(' right now', '') + feels + (', ' + words(n['code'], german) if words(n['code'], german) else '') + '.'

    def rain_line(day, hours):
        d = r.days[day]
        chance = max((h['chance'] for h in hours if h['chance'] is not None), default=None if part else d['chance'])
        mm = sum(h['mm'] or 0 for h in hours) if hours else d['mm']
        span = _span(hours, wet, german)
        if day < today:                                                       # what has fallen, no chance any more
            return (T('about %s mm of rain or snow', 'etwa %s mm Regen oder Schnee') % N(mm, 0 if mm >= 3 else 1) if mm and mm >= 0.1 else T('no rain', 'kein Regen')), None, mm or 0, ''
        bits = ([T('chance of rain %s %%', 'Regenrisiko %s %%') % N(chance)] if chance is not None else []) + ([T('about %s mm', 'etwa %s mm') % N(mm, 0 if mm >= 3 else 1)] if mm and mm >= 0.1 else []) + ([T('mostly ', 'vor allem ') + span] if span and len(hours) > 3 else [])
        return ', '.join(bits), chance, mm or 0, span

    def named(day):
        name = time.day_word(day, today, german)
        if part:
            name = {'Today evening': 'Tonight', 'Today night': 'Tonight', 'Today morning': 'This morning', 'Today afternoon': 'This afternoon', 'Today noon': 'Today at noon'}.get(name + _PARTS.get(tuple(part), ('', ''))[0 if not german else 1], name + _PARTS.get(tuple(part), ('', ''))[0 if not german else 1])
        return name

    def day_line(day, lead=True):
        d, hours = r.days[day], r.between(day, part)
        temps = [h['temp'] for h in hours if h['temp'] is not None]
        low, high = (min(temps), max(temps)) if temps and (part or day == today) else (d['low'], d['high'])
        code = _main([h['code'] for h in hours]) if part or day == today else d['code']
        name = named(day) if lead else time.short_day(day, german)
        rain, chance, _, _ = rain_line(day, hours)
        if low is None or high is None:
            return ''
        degrees = deg(high) if N(low) == N(high) else N(low) + T(' to ', ' bis ') + deg(high)
        line = (name + ' ' + IN + ': ' if lead else name + ': ') + degrees + (', ' + words(code, german) if words(code, german) else '')
        if lead:
            line += '; ' + rain if rain else ''
            gust = max((h['gust'] for h in hours if h['gust'] is not None), default=None) if part or day == today else d['gust']
            if gust and gust >= 39:
                line += '; ' + T('gusts up to %s km/h', 'Böen bis %s km/h') % N(gust)
        elif chance is not None:
            line += ' (' + T('rain %s %%', 'Regen %s %%') % N(chance) + ')'
        return line + '.' if lead else line

    if hour is not None and aspect in ('general', 'temperature', 'rain', 'umbrella', 'wind', 'jacket', 'storm', 'snow') and alone:
        h = next((x for x in r.hours if x['t'] == dt.datetime.combine(days[0], dt.time(hour))), None)
        if h and h['temp'] is not None:
            text = time.day_word(days[0], today, german) + T(' at %d:00 ', ' um %d Uhr ') % hour + IN + ': ' + deg(h['temp']) + (', ' + words(h['code'], german) if words(h['code'], german) else '')
            text += (', ' + T('chance of rain %s %%', 'Regenrisiko %s %%') % N(h['chance']) if h['chance'] is not None else '') + (', ' + T('wind %s km/h', 'Wind %s km/h') % N(h['wind']) if h['wind'] is not None else '') + '.'
            return text, _card(r, place, german, job)
    if job['week'] and aspect in ('general', 'temperature', 'rain', 'umbrella', 'jacket', 'wind', 'snow', 'storm'):
        lines = [x for x in (day_line(d, False) for d in days) if x]
        return T('The weather ', 'Das Wetter ') + IN + ':\n' + '\n'.join('• ' + x for x in lines), _card(r, place, german, job)
    for day in days:
        d, hours = r.days[day], r.between(day, part)
        if day < today and aspect in ('rain', 'umbrella', 'storm', 'snow', 'jacket', 'wind'):
            out.append(day_line(day))
            continue
        word = named(day)
        small = word[0].lower() + word[1:]
        if aspect in ('rain', 'umbrella', 'storm', 'snow'):
            full = [h for h in hours if part or 6 <= h['t'].hour < 24] or hours
            rain, chance, mm, span = rain_line(day, full)
            if aspect == 'snow':
                fall = _span(full, lambda h: sign(h['code']) == 'snow', german)
                snow = d['snow']
                if fall or snow and snow >= 0.1 and not part:
                    out.append((T('Yes, %s it will probably snow ', 'Ja, %s schneit es ') % small + IN + T('', ' wahrscheinlich')) + (': ' + T('about %s cm of new snow', 'etwa %s cm Neuschnee') % N(snow, 0 if snow >= 3 else 1) if snow and not part else '') + (', ' + T('mostly ', 'vor allem ') + fall if fall else '') + '.')
                else:
                    out.append('Nein, %s ist %s kein Schnee zu erwarten.' % (small, IN) if german else 'No, no snow is expected %s %s.' % (IN, small))
            elif aspect == 'storm':
                bang = _span(full, lambda h: sign(h['code']) == 'storm', german)
                out.append((('Ja, %s sind %s Gewitter möglich' % (small, IN) if german else 'Yes, thunderstorms are possible %s %s' % (IN, small)) + ', ' + T('mostly ', 'vor allem ') + bang if bang else
                            'Nein, %s sind %s keine Gewitter zu erwarten' % (small, IN) if german else 'No, no thunderstorms are expected %s %s' % (IN, small)) + '.')
            else:
                sure = 'yes' if span and (chance is None or chance >= 60) or mm >= 2 and (chance or 0) >= 50 else 'maybe' if (chance or 0) >= 35 or mm >= 0.5 else 'no'
                snowy = sure != 'no' and sign(_main([h['code'] for h in full])) == 'snow'
                more = ' ' + rain[0].upper() + rain[1:] + '.' if rain else ''
                if aspect == 'umbrella':
                    say = {'yes': ('Ja, nimm %s %s einen Schirm mit: Regen ist wahrscheinlich.', 'Yes, take an umbrella %s %s: rain is likely.'), 'maybe': ('Ein kleiner Schirm kann %s %s nicht schaden: Regen ist möglich.', 'A small umbrella could help %s %s: rain is possible.'),
                           'no': ('Nein, %s brauchst du %s keinen Schirm.', 'No, you do not need an umbrella %s %s.')}[sure]
                    out.append((say[0] % (small, IN) if german else say[1] % (IN, small)) + more)
                else:
                    what = T('snow', 'Schnee') if snowy else T('rain', 'Regen')
                    if german:
                        out.append({'yes': 'Ja, %s ist %s %s wahrscheinlich.', 'maybe': 'Vielleicht: %s ist %s %s möglich.', 'no': 'Nein, %s bleibt es %s wahrscheinlich trocken.'}[sure] % ((small, IN) if sure == 'no' else (small, IN, what)) + more)
                    else:
                        out.append({'yes': 'Yes, %s is likely %s %s.', 'maybe': 'Maybe: %s is possible %s %s.', 'no': 'No, it will probably stay dry %s %s.'}[sure] % ((IN, small) if sure == 'no' else (what, IN, small)) + more)
        elif aspect == 'wind':
            speed, gust = (max((h[k] for h in hours if h[k] is not None), default=None) if part or day == today else d[k] for k in ('wind', 'gust'))
            if speed is None:
                continue
            out.append(word + ' ' + IN + ': ' + T('wind up to %s km/h', 'Wind bis %s km/h') % N(speed) + (T(' from ', ' aus ') + _wind_from(d['direction'], german) if d['direction'] is not None else '') + (', ' + T('gusts up to %s km/h', 'Böen bis %s km/h') % N(gust) if gust is not None else '') + '. ' + _strength(max(speed, (gust or 0) * 0.6), german))
        elif aspect == 'sun':
            if d['up'] and d['down']:
                long = d['down'] - d['up']
                out.append(word + ' ' + IN + ': ' + T('sunrise at ', 'Sonnenaufgang um ') + time.clock(d['up'], german) + ', ' + T('sunset at ', 'Sonnenuntergang um ') + time.clock(d['down'], german) + T('. The day is %d h %d min long.', '. Der Tag dauert %d Std. %d Min.') % (long.seconds // 3600, long.seconds % 3600 // 60))
        elif aspect == 'uv':
            if d['uv'] is not None:
                u = d['uv']
                say = T('low: no protection needed', 'niedrig: kein Schutz nötig') if u < 2.5 else T('moderate: sunscreen and a hat around noon', 'mäßig: mittags Sonnencreme und Hut') if u < 5.5 else T('high: use sunscreen, seek shade around noon', 'hoch: Sonnencreme, mittags Schatten') if u < 7.5 else T('very high: avoid the sun around noon', 'sehr hoch: mittags die Sonne meiden')
                out.append(word + ' ' + IN + ': ' + T('UV index up to ', 'UV-Index bis ') + N(u) + ' (' + say + ').')
        elif aspect == 'jacket':
            temps = [h['feels'] for h in hours if h['feels'] is not None and (part or 7 <= h['t'].hour < 21)]
            if temps:
                low = min(temps)
                proof = T(' rainproof', ', regenfeste') if (rain_line(day, hours)[1] or 0) >= 50 else ''
                say = (T('a warm%s coat, gloves and a hat', 'eine warme%s Jacke, Handschuhe und Mütze') if low < 2 else T('a warm%s jacket', 'eine warme%s Jacke') if low < 10 else T('a light%s jacket', 'eine leichte%s Jacke')) % proof if low < 17 else T('no jacket', 'keine Jacke')
                out.append(day_line(day) + ' ' + T('It feels like %s at the coldest, so I would take %s.', 'Gefühlt sind es im kältesten Moment %s, ich würde also %s mitnehmen.') % (deg(low), say))
        else:
            line = day_line(day)
            if day == today and not part and not asked or day == today and aspect == 'temperature' and not part:
                line = ' '.join(x for x in (now_line(), T('For the rest of today: ', 'Für den Rest des Tages: ') + line.split(': ', 1)[-1] if line and r.at.hour < 22 else '') if x)
            if line:
                out.append(line)
    text = '\n'.join(x for x in out if x)
    if not text:
        return None
    if alone and aspect == 'general' and r.days[days[0]]['down'] and not part:
        text += ' ' + T('Sunset: ', 'Sonnenuntergang: ') + time.clock(r.days[days[0]]['down'], german) + '.'
    return text, _card(r, place, german, job)


def _main(codes):
    """The weather that stands for several hours: what falls from the sky counts more than clouds, the most frequent sign wins."""
    codes = [c for c in codes if c in _CODES]
    if not codes:
        return None
    rough = [c for c in codes if c >= 51]
    some = [c for c in codes if c >= 95] or (rough if len(rough) * 4 >= len(codes) else [c for c in codes if c < 51] or codes)
    return max(set(some), key=lambda c: (some.count(c), c))


def _strength(speed, german):
    for top, de, en in ((12, 'Kaum Wind.', 'Hardly any wind.'), (29, 'Leichter bis mäßiger Wind.', 'A light to moderate wind.'), (50, 'Es ist windig.', 'It is windy.'), (75, 'Es ist stürmisch.', 'It is stormy.')):
        if speed < top:
            return de if german else en
    return 'Sturm: Bleib lieber drinnen und beachte die Warnungen des Wetterdienstes.' if german else 'A gale: better stay inside and follow the warnings of the weather service.'


def _card(r, place, german, job):
    """The values for the drawn card: now, the next hours, the next days."""
    n, today = r.now, r.at.date()
    if n['temp'] is None:
        return None
    hours = [h for h in r.hours if h['t'] > r.at and h['temp'] is not None][:12]
    days = [(d, v) for d, v in sorted(r.days.items()) if d >= today and v['high'] is not None and v['low'] is not None][:7]
    d = r.days.get(today, {})
    return {'kind': 'weather', 'place': place['name'], 'temp': round(n['temp']), 'feels': None if n['feels'] is None else round(n['feels']), 'words': words(n['code'], german), 'sign': sign(n['code']), 'night': n['night'],
            'wind': None if n['wind'] is None else round(n['wind']), 'humidity': None if n['humidity'] is None else round(n['humidity']), 'up': d['up'].strftime('%H:%M') if d.get('up') else '', 'down': d['down'].strftime('%H:%M') if d.get('down') else '',
            'hours': [{'at': '%02d' % h['t'].hour, 'temp': round(h['temp']), 'sign': sign(h['code']), 'night': h['night'], 'rain': None if h['chance'] is None else round(h['chance'])} for h in hours],
            'days': [{'name': ('Heute' if german else 'Today') if x == today else (time.DAYS_DE[x.weekday()][:2] if german else time.DAYS_EN[x.weekday()][:3]), 'low': round(v['low']), 'high': round(v['high']), 'sign': sign(v['code']), 'rain': None if v['chance'] is None else round(v['chance'])} for x, v in days],
            'ahead': job['days'] not in ([], [today.isoformat()]),    # asked about another day: the card begins with the days, not with the next hours
            'note': 'Open-Meteo · ' + r.at.strftime('%H:%M')}


# ---- air and pollen --------------------------------------------------------------------------------------------------

_BANDS = ((20, 'gut', 'good'), (40, 'ordentlich', 'fair'), (60, 'mäßig', 'moderate'), (80, 'schlecht', 'poor'), (100, 'sehr schlecht', 'very poor'), (10000, 'extrem schlecht', 'extremely poor'))
# grains per cubic metre up to which the amount is weak and medium, as the pollen services in Germany count it
_POLLEN = (('alder_pollen', 'Erle', 'alder', 10, 100), ('birch_pollen', 'Birke', 'birch', 10, 100), ('grass_pollen', 'Gräser', 'grass', 5, 30), ('mugwort_pollen', 'Beifuß', 'mugwort', 2, 6), ('ragweed_pollen', 'Ambrosia', 'ragweed', 5, 10), ('olive_pollen', 'Olive', 'olive', 20, 100))


def air(job, place, data, german):
    """The text about the air or the pollen, or None."""
    T, N, now = (lambda en, de: de if german else en), (lambda v, d=0: time.number(v, german, d)), data.get('current') if isinstance(data.get('current'), dict) else {}
    at = _time(now.get('time'))
    if at is None:
        return None
    IN = 'in ' + place['name']
    if job['aspect'] == 'air':
        index = _n(now.get('european_aqi'), 0, 5000)
        if index is None:
            return None
        band = next(b for b in _BANDS if index <= b[0])
        parts = [name + ': ' + N(v, 1 if v < 10 else 0) for name, v in ((T('Fine dust PM2.5', 'Feinstaub PM2,5'), _n(now.get('pm2_5'), 0, 5000)), ('PM10', _n(now.get('pm10'), 0, 9000)), (T('nitrogen dioxide', 'Stickstoffdioxid'), _n(now.get('nitrogen_dioxide'), 0, 5000)), (T('ozone', 'Ozon'), _n(now.get('ozone'), 0, 5000))) if v is not None]
        return T('The air %s is %s right now: European air quality index %s (0 is best, over 100 is extremely poor).', 'Die Luft %s ist gerade %s: europäischer Luftqualitätsindex %s (0 ist am besten, über 100 extrem schlecht).') % (IN, band[1 if german else 2], N(index)) + (' ' + ', '.join(parts) + ' µg/m³.' if parts else '')
    h = data.get('hourly') if isinstance(data.get('hourly'), dict) else {}
    times = [_time(t) for t in time.rows(h, 'time')[:200]]
    days = [dt.date.fromisoformat(d) for d in job['days']] or [at.date()]
    out = []
    for day in days[:4]:
        found, known = [], False
        for key, de, en, weak, medium in _POLLEN:
            row = h.get(key) if isinstance(h.get(key), list) else []
            top = max((v for v in (_n(row[i], 0, 100000) for i, t in enumerate(times) if t and t.date() == day and i < len(row)) if v is not None), default=None)
            known = known or top is not None
            if top is not None and top >= 1:
                found.append((top / medium, (de if german else en) + ' ' + (T('weak', 'schwach') if top <= weak else T('medium', 'mittel') if top <= medium else T('strong', 'stark')) + ' (%s)' % N(top)))
        word = time.day_word(day, at.date(), german)
        if found:
            out.append(word + ' ' + IN + ': ' + ', '.join(x for _, x in sorted(found, reverse=True)) + '. ' + T('The numbers are the most grains per cubic metre of air.', 'Die Zahlen sind die meisten Pollen je Kubikmeter Luft.'))
        elif known:
            out.append(word + ' ' + IN + ': ' + T('hardly any pollen of alder, birch, grass, mugwort and ragweed.', 'kaum Pollen von Erle, Birke, Gräsern, Beifuß und Ambrosia.'))
    return '\n'.join(out) or None
