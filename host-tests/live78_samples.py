"""Update 78: made-up answers of the live services, in the exact form that each service writes (read in their public sources: open-meteo/open-meteo
and its geocoding, lineofflight/frankfurter v2, openpotato/openholidaysapi, OpenLigaDB, openfoodfacts, the GeoJSON of USGS, RSS and Atom).
All names of players and all numbers are invented. `Net.fetch(url)` plays the network: it checks every address before it answers."""
import datetime as dt
import json
import math
import urllib.parse

# Every variable the program may ask for; a wrong name would end in "400 Cannot initialize … from invalid String value" on the real server.
CURRENT = set('temperature_2m apparent_temperature relative_humidity_2m is_day precipitation weather_code wind_speed_10m wind_direction_10m wind_gusts_10m'.split())
HOURLY = CURRENT | {'precipitation_probability'}
DAILY = set('weather_code temperature_2m_max temperature_2m_min sunrise sunset uv_index_max precipitation_sum precipitation_probability_max snowfall_sum wind_speed_10m_max wind_gusts_10m_max wind_direction_10m_dominant'.split())
AIR = set('european_aqi pm10 pm2_5 nitrogen_dioxide ozone alder_pollen birch_pollen grass_pollen mugwort_pollen olive_pollen ragweed_pollen'.split())
UNIT = {'temperature_2m': '°C', 'apparent_temperature': '°C', 'relative_humidity_2m': '%', 'precipitation': 'mm', 'weather_code': 'wmo code', 'wind_speed_10m': 'km/h', 'wind_direction_10m': '°', 'wind_gusts_10m': 'km/h', 'precipitation_probability': '%', 'is_day': ''}

PLACES = {
    'köln': {'id': 2886242, 'name': 'Köln', 'latitude': 50.93333, 'longitude': 6.95, 'elevation': 58.0, 'feature_code': 'PPLA2', 'country_code': 'DE', 'admin1_id': 2861876, 'admin2_id': 2886241, 'timezone': 'Europe/Berlin', 'population': 963395, 'postcodes': ['50667', '50668'], 'country_id': 2921044, 'country': 'Deutschland', 'admin1': 'Nordrhein-Westfalen', 'admin2': 'Regierungsbezirk Köln'},
    'berlin': {'id': 2950159, 'name': 'Berlin', 'latitude': 52.52437, 'longitude': 13.41053, 'elevation': 74.0, 'feature_code': 'PPLC', 'country_code': 'DE', 'timezone': 'Europe/Berlin', 'population': 3426354, 'country_id': 2921044, 'country': 'Deutschland', 'admin1': 'Berlin'},
    'münchen': {'id': 2867714, 'name': 'München', 'latitude': 48.13743, 'longitude': 11.57549, 'elevation': 524.0, 'feature_code': 'PPLA', 'country_code': 'DE', 'timezone': 'Europe/Berlin', 'population': 1260391, 'country': 'Deutschland', 'admin1': 'Bayern'},
    'leipzig': {'id': 2879139, 'name': 'Leipzig', 'latitude': 51.33962, 'longitude': 12.37129, 'feature_code': 'PPLA3', 'country_code': 'DE', 'timezone': 'Europe/Berlin', 'population': 504971, 'country': 'Deutschland', 'admin1': 'Sachsen'},
    'magdeburg': {'id': 2874545, 'name': 'Magdeburg', 'latitude': 52.12773, 'longitude': 11.62916, 'feature_code': 'PPLA', 'country_code': 'DE', 'timezone': 'Europe/Berlin', 'country': 'Deutschland', 'admin1': 'Sachsen-Anhalt'},
    'london': {'id': 2643743, 'name': 'London', 'latitude': 51.50853, 'longitude': -0.12574, 'elevation': 25.0, 'feature_code': 'PPLC', 'country_code': 'GB', 'timezone': 'Europe/London', 'population': 8961989, 'country': 'United Kingdom', 'admin1': 'England'},
    'paris, texas': {'id': 4717560, 'name': 'Paris', 'latitude': 33.66094, 'longitude': -95.55551, 'feature_code': 'PPLA2', 'country_code': 'US', 'timezone': 'America/Chicago', 'population': 24839, 'country': 'United States', 'admin1': 'Texas'},
    'new york': {'id': 5128581, 'name': 'New York', 'latitude': 40.71427, 'longitude': -74.00597, 'feature_code': 'PPL', 'country_code': 'US', 'timezone': 'America/New_York', 'population': 8804190, 'country': 'United States', 'admin1': 'New York'},
    'frankfurt am main': {'id': 2925533, 'name': 'Frankfurt am Main', 'latitude': 50.11552, 'longitude': 8.68417, 'feature_code': 'PPLA3', 'country_code': 'DE', 'timezone': 'Europe/Berlin', 'population': 650000, 'country': 'Deutschland', 'admin1': 'Hessen'},
    'bad homburg vor der höhe': {'id': 2952252, 'name': 'Bad Homburg vor der Höhe', 'latitude': 50.22683, 'longitude': 8.61816, 'feature_code': 'PPL', 'country_code': 'DE', 'timezone': 'Europe/Berlin', 'country': 'Deutschland', 'admin1': 'Hessen'},
    'libreville': {'id': 2399697, 'name': 'Libreville', 'longitude': 9.45356, 'feature_code': 'PPLC', 'country_code': 'GA', 'timezone': 'Africa/Libreville', 'country': 'Gabun', 'admin1': 'Estuaire'},     # a zero is left out by the service
    'italien': {'id': 3175395, 'name': 'Italien', 'latitude': 42.83333, 'longitude': 12.83333, 'feature_code': 'PCLI', 'country_code': 'IT', 'timezone': 'Europe/Rome', 'country': 'Italien'},
}
POSTAL = {'80331': [{'id': 2867714, 'name': 'München', 'latitude': 48.13743, 'longitude': 11.57549, 'feature_code': 'PPLA', 'country_code': 'DE', 'timezone': 'Europe/Berlin', 'country': 'Deutschland', 'admin1': 'Bayern'}],
          '50669': [{'id': 4876523, 'name': 'Raymond', 'latitude': 42.46804, 'longitude': -92.22157, 'feature_code': 'PPL', 'country_code': 'US', 'timezone': 'America/Chicago', 'country': 'Vereinigte Staaten', 'admin1': 'Iowa'}],
          '8001': [{'id': 1, 'name': 'Bandar Lampung', 'latitude': -5.42, 'longitude': 105.25, 'feature_code': 'PPLA', 'country_code': 'ID', 'timezone': 'Asia/Jakarta', 'country': 'Indonesien'},
                   {'id': 2657896, 'name': 'Zürich', 'latitude': 47.36667, 'longitude': 8.55, 'feature_code': 'PPLA', 'country_code': 'CH', 'timezone': 'Europe/Zurich', 'country': 'Schweiz', 'admin1': 'Zürich'}]}
ALSO = {'cologne': 'köln', 'munich': 'münchen', '50667': 'köln', 'bad homburg': 'bad homburg vor der höhe', 'frankfurt': 'frankfurt am main', 'nyc': 'new york'}

# A day of the made-up weather: low, high, code, hours with rain (from, to), mm an hour, chance of rain in these hours.
SKY = {-2: (6, 11, 61, (8, 12), 0.6, 70), -1: (5, 12, 3, None, 0, 10), 0: (4, 11, 61, (14, 18), 0.7, 75), 1: (3, 13, 1, None, 0, 5), 2: (-3, 1, 73, (6, 12), 0.8, 85), 3: (9, 22, 95, (16, 20), 3.0, 80), 4: (8, 15, 2, None, 0, 40), 5: (7, 14, 3, None, 0, 15), 6: (6, 13, 80, (10, 13), 0.4, 55)}


class Net:
    """The made-up network. now: the moment of the test; down: hosts that do not answer; broken: hosts that answer with something else."""

    def __init__(self, now, down=(), broken=(), offset=7200, sky=None, body=None):
        self.now, self.down, self.broken, self.offset, self.sky, self.body, self.asked = now, set(down), dict(broken), offset, {**SKY, **(sky or {})}, body or {}, []

    def fetch(self, url):
        self.asked.append(url)
        parts = urllib.parse.urlsplit(url)
        assert parts.scheme == 'https' and not parts.username and not parts.port and not parts.fragment, url
        assert all(33 <= ord(c) < 127 for c in url), url
        query = {k: v[0] for k, v in urllib.parse.parse_qs(parts.query, strict_parsing=bool(parts.query)).items()}
        host, path = parts.hostname, urllib.parse.unquote(parts.path)
        if host in self.down:
            return None
        if host in self.broken:
            return self.broken[host]
        for piece, body in self.body.items():
            if piece in url:
                return body if isinstance(body, str) or body is None else json.dumps(body)
        body = {'geocoding-api.open-meteo.com': self.place, 'api.open-meteo.com': self.forecast, 'air-quality-api.open-meteo.com': self.air, 'api.frankfurter.dev': self.rates, 'api.coinbase.com': self.coin, 'openholidaysapi.org': self.days,
                'api.openligadb.de': self.liga, 'www.tagesschau.de': self.news, 'rss.dw.com': self.news, 'feeds.bbci.co.uk': self.news, 'www.heise.de': self.news, 'world.openfoodfacts.org': self.food, 'earthquake.usgs.gov': self.quakes}[host](path, query)
        return body if isinstance(body, str) or body is None else json.dumps(body, ensure_ascii=False)

    # ---- Open-Meteo
    def place(self, path, q):
        assert path == '/v1/search' and set(q) - {'countryCode'} == {'name', 'count', 'language', 'format'} and q.get('countryCode', 'DE').isupper() and q['language'] in ('de', 'en') and q['format'] == 'json' and 1 <= int(q['count']) <= 100, q
        name = q['name'].lower()
        if name in POSTAL:                       # as the real service does it: the first line for a postal code may lie on another continent
            rows = [r for r in POSTAL[name] if r['country_code'] == q.get('countryCode', r['country_code'])]
            return {'results': rows, 'generationtime_ms': 0.61} if rows else {'generationtime_ms': 0.35}
        row = PLACES.get(ALSO.get(name, name))
        return {'results': [row], 'generationtime_ms': 0.61} if row else {'generationtime_ms': 0.35}

    def hour(self, at, name):
        day, hour = (at.date() - self.now.date()).days, at.hour
        low, high, code, rain, mm, chance = self.sky.get(day, (5, 12, 3, None, 0, 10))
        temp = low + (high - low) * max(0, math.sin((hour - 5) / 24 * 2 * math.pi)) if hour >= 5 else low + 0.5
        wet = rain is not None and rain[0] <= hour < rain[1]
        gust = 80.0 if code == 95 and wet else 24.5
        return {'temperature_2m': round(temp, 1), 'apparent_temperature': round(temp - 3.2, 1), 'relative_humidity_2m': 78, 'is_day': int(7 <= hour < 19), 'precipitation': mm if wet else 0.0, 'precipitation_probability': chance if wet or rain is None else 12,
                'weather_code': code if wet else 3 if rain else code, 'wind_speed_10m': 34.0 if gust == 80.0 else 12.6, 'wind_direction_10m': 231, 'wind_gusts_10m': gust}[name]

    def forecast(self, path, q):
        assert path == '/v1/forecast' and set(q) <= {'latitude', 'longitude', 'timezone', 'forecast_days', 'past_days', 'current', 'hourly', 'daily'} and q['timezone'] == 'auto', q
        assert set(q['current'].split(',')) <= CURRENT and set(q['hourly'].split(',')) <= HOURLY and set(q['daily'].split(',')) <= DAILY, q
        assert 0 <= int(q['forecast_days']) <= 16 and 0 <= int(q.get('past_days', 0)) <= 92
        first = dt.datetime.combine(self.now.date(), dt.time()) - dt.timedelta(days=int(q.get('past_days', 0)))
        days = int(q['forecast_days']) + int(q.get('past_days', 0))
        hours = [first + dt.timedelta(hours=i) for i in range(24 * days)]
        at = self.now.replace(minute=self.now.minute // 15 * 15, second=0, microsecond=0)
        out = {'latitude': round(float(q['latitude']) * 50) / 50, 'longitude': round(float(q['longitude']) * 50) / 50, 'generationtime_ms': 0.2, 'utc_offset_seconds': self.offset, 'timezone': 'Europe/Berlin', 'timezone_abbreviation': 'GMT+2', 'elevation': 58.0,
               'current_units': {'time': 'iso8601', 'interval': 'seconds', **{n: UNIT[n] for n in q['current'].split(',')}}, 'current': {'time': at.strftime('%Y-%m-%dT%H:%M'), 'interval': 900, **{n: self.hour(at, n) for n in q['current'].split(',')}},
               'hourly_units': {'time': 'iso8601', **{n: UNIT[n] for n in q['hourly'].split(',')}}, 'hourly': {'time': [h.strftime('%Y-%m-%dT%H:%M') for h in hours], **{n: [self.hour(h, n) for h in hours] for n in q['hourly'].split(',')}}}
        table = {'time': [(first + dt.timedelta(days=i)).strftime('%Y-%m-%d') for i in range(days)]}
        for name in q['daily'].split(','):
            row = []
            for i in range(days):
                day = first + dt.timedelta(days=i)
                low, high, code, rain, mm, chance = self.sky.get((day.date() - self.now.date()).days, (5, 12, 3, None, 0, 10))
                row.append({'weather_code': code, 'temperature_2m_max': float(high), 'temperature_2m_min': float(low), 'sunrise': day.strftime('%Y-%m-%dT07:41'), 'sunset': day.strftime('%Y-%m-%dT18:36'), 'uv_index_max': 1.85 if high < 20 else 6.4, 'precipitation_sum': round(mm * (rain[1] - rain[0]), 1) if rain else 0.0,
                            'precipitation_probability_max': chance, 'snowfall_sum': round(mm * (rain[1] - rain[0]) * 0.7, 2) if code == 73 else 0.0, 'wind_speed_10m_max': 34.0 if code == 95 else 13.0, 'wind_gusts_10m_max': 80.0 if code == 95 else 26.0, 'wind_direction_10m_dominant': 231}[name])
            table[name] = row
        return {**out, 'daily_units': {'time': 'iso8601'}, 'daily': table}

    def air(self, path, q):
        assert path == '/v1/air-quality' and set(q) == {'latitude', 'longitude', 'timezone', 'forecast_days', 'current', 'hourly'} and set((q['current'] + ',' + q['hourly']).split(',')) <= AIR and 0 <= int(q['forecast_days']) <= 7, q
        first = dt.datetime.combine(self.now.date(), dt.time())
        hours = [first + dt.timedelta(hours=i) for i in range(24 * int(q['forecast_days']))]
        grass = lambda h: round(18 * max(0, math.sin(h.hour / 24 * math.pi)), 1) if 4 <= self.now.month <= 8 else 0.0
        far = float(q['longitude']) < -30                                       # the pollen of the service cover only Europe
        value = lambda n, h: None if far and n.endswith('pollen') else {'european_aqi': 34, 'pm10': 17.3, 'pm2_5': 9.8, 'nitrogen_dioxide': 21.4, 'ozone': 48.0, 'grass_pollen': grass(h), 'birch_pollen': 230.0 if self.now.month == 4 else 0.0}.get(n, 0.0)
        return {'latitude': 50.9, 'longitude': 7.0, 'generationtime_ms': 0.3, 'utc_offset_seconds': self.offset, 'timezone': 'Europe/Berlin', 'timezone_abbreviation': 'GMT+2', 'elevation': 58.0, 'current_units': {'time': 'iso8601', 'interval': 'seconds', 'european_aqi': 'EAQI'},
                'current': {'time': self.now.strftime('%Y-%m-%dT%H:00'), 'interval': 3600, **{n: value(n, self.now) for n in q['current'].split(',')}}, 'hourly_units': {'time': 'iso8601'}, 'hourly': {'time': [h.strftime('%Y-%m-%dT%H:%M') for h in hours], **{n: [value(n, h) for h in hours] for n in q['hourly'].split(',')}}}

    # ---- currencies
    EUR = {'EUR': 1.0, 'USD': 1.1568, 'GBP': 0.8712, 'CHF': 0.9284, 'JPY': 179.33, 'PLN': 4.2515, 'CZK': 24.31, 'DKK': 7.4678, 'TRY': 48.95, 'SEK': 10.98, 'NOK': 11.72, 'HUF': 389.4, 'CNY': 8.24, 'CAD': 1.62, 'AUD': 1.77, 'INR': 102.4}

    def rates(self, path, q):
        assert path == '/v2/rates' and set(q) <= {'base', 'quotes', 'from', 'to', 'providers'} and dt.date.fromisoformat(q['from']) <= self.now.date(), q
        rate = {**self.EUR, 'EGP': 56.2, 'AED': 4.25} if 'providers' not in q else self.EUR
        rows, day = [], dt.date.fromisoformat(q['from'])
        while day <= self.now.date():
            if day.weekday() < 5 and (day < self.now.date() or self.now.hour >= 16):
                drift = 1 + 0.001 * ((self.now.date() - day).days)
                for quote in q['quotes'].split(','):
                    if q['base'] in rate and quote in rate:
                        rows.append({'date': str(day), 'base': q['base'], 'quote': quote, 'rate': round(rate[quote] / rate[q['base']] * drift, 5)})
            day += dt.timedelta(days=1)
        return rows

    def coin(self, path, q):
        _, v2, prices, pair, spot = path.split('/')
        assert (v2, prices, spot) == ('v2', 'prices', 'spot') and not q, path
        coin, money = pair.split('-')
        price = {'BTC': 89765.43, 'ETH': 3120.5, 'SOL': 142.21, 'DOGE': 0.14, 'XRP': 2.05}[coin] * self.EUR[money]
        return {'data': {'amount': '%.2f' % price, 'base': coin, 'currency': money}}

    # ---- OpenHolidays
    def days(self, path, q):
        assert path in ('/PublicHolidays', '/SchoolHolidays') and set(q) <= {'countryIsoCode', 'validFrom', 'validTo', 'languageIsoCode', 'subdivisionCode'} and q['languageIsoCode'] in ('DE', 'EN'), q
        first, last = dt.date.fromisoformat(q['validFrom']), dt.date.fromisoformat(q['validTo'])
        assert 0 <= (last - first).days <= 1095, 'the service allows at most three years'
        rows = []
        if path == '/PublicHolidays' and q['countryIsoCode'] == 'DE':
            for y in (2026, 2027):
                e = {2026: dt.date(2026, 4, 5), 2027: dt.date(2027, 3, 28)}[y]
                off = lambda n: e + dt.timedelta(days=n)
                for day, de, en, states in ((dt.date(y, 1, 1), 'Neujahr', "New Year's Day", None), (dt.date(y, 1, 6), 'Heilige Drei Könige', 'Epiphany', ('BW', 'BY', 'ST')), (dt.date(y, 3, 8), 'Internationaler Frauentag', "International Women's Day", ('BE', 'MV')), (off(-2), 'Karfreitag', 'Good Friday', None), (off(1), 'Ostermontag', 'Easter Monday', None),
                                            (dt.date(y, 5, 1), 'Tag der Arbeit', 'Labour Day', None), (off(39), 'Christi Himmelfahrt', 'Ascension Day', None), (off(50), 'Pfingstmontag', 'Whit Monday', None), (off(60), 'Fronleichnam', 'Corpus Christi', ('BW', 'BY', 'HE', 'NW', 'RP', 'SL')), (dt.date(y, 10, 3), 'Tag der Deutschen Einheit', 'German Unity Day', None),
                                            (dt.date(y, 10, 31), 'Reformationstag', 'Reformation Day', ('BB', 'HB', 'HH', 'MV', 'NI', 'SN', 'ST', 'SH', 'TH')), (dt.date(y, 11, 1), 'Allerheiligen', "All Saints' Day", ('BW', 'BY', 'NW', 'RP', 'SL')), (dt.date(y, 12, 25), 'Weihnachtstag', 'Christmas Day', None), (dt.date(y, 12, 26), '2. Weihnachtstag', 'Boxing Day', None)):
                    if first <= day <= last and (states is None or not q.get('subdivisionCode') or q['subdivisionCode'][3:] in states):
                        rows.append(self.holiday(day, day, 'Public', de, en, states, q))
        if path == '/PublicHolidays' and q['countryIsoCode'] == 'AT':
            rows = [self.holiday(dt.date(2026, 10, 26), dt.date(2026, 10, 26), 'Public', 'Nationalfeiertag', 'National Day', None, q)]
        if path == '/SchoolHolidays' and q.get('subdivisionCode') == 'DE-HE':
            rows = [self.holiday(a, b, 'School', de, en, ('HE',), q) for a, b, de, en in ((dt.date(2026, 6, 29), dt.date(2026, 8, 7), 'Sommerferien', 'Summer Holidays'), (dt.date(2026, 10, 5), dt.date(2026, 10, 17), 'Herbstferien', 'Autumn Holidays'), (dt.date(2026, 12, 23), dt.date(2027, 1, 12), 'Weihnachtsferien', 'Christmas Holidays'),
                                                                                            (dt.date(2027, 3, 22), dt.date(2027, 4, 2), 'Osterferien', 'Easter Holidays'), (dt.date(2027, 6, 28), dt.date(2027, 8, 6), 'Sommerferien', 'Summer Holidays')) if b >= first and a <= last]
        return rows

    @staticmethod
    def holiday(a, b, kind, de, en, states, q):
        return {'id': '%08x-0000-4000-8000-000000000000' % (a.toordinal() * 7), 'startDate': str(a), 'endDate': str(b), 'type': kind, 'name': [{'language': q['languageIsoCode'], 'text': de if q['languageIsoCode'] == 'DE' else en}], 'regionalScope': 'National' if states is None else 'Regional', 'temporalScope': 'FullDay', 'nationwide': states is None,
                **({'subdivisions': [{'code': 'DE-' + s, 'shortName': s} for s in states]} if states else {})}

    # ---- OpenLigaDB
    TEAMS = {'bl1': ((40, 'FC Bayern München', 'Bayern'), (7, 'Borussia Dortmund', 'BVB'), (6, 'Bayer 04 Leverkusen', 'Leverkusen'), (1635, 'RB Leipzig', 'Leipzig'), (16, 'VfB Stuttgart', 'Stuttgart'), (91, 'Eintracht Frankfurt', 'Frankfurt'), (112, 'SC Freiburg', 'Freiburg'), (81, '1. FSV Mainz 05', 'Mainz'), (65, '1. FC Köln', 'Köln'), (100, 'Hamburger SV', 'HSV'), (80, '1. FC Union Berlin', 'Union Berlin'), (98, 'FC St. Pauli', 'St. Pauli')),
             'bl2': ((9, 'FC Schalke 04', 'Schalke'), (54, 'Hertha BSC', 'Hertha'), (55, 'Hannover 96', 'Hannover'), (74, 'Eintracht Braunschweig', 'Braunschweig')), 'bl3': ((79, '1. FC Saarbrücken', 'Saarbrücken'), (102, 'FC Hansa Rostock', 'Rostock'), (4400, 'Viktoria Köln', 'V. Köln'))}

    def team(self, number):
        n, name, short = next(t for rows in self.TEAMS.values() for t in rows if t[0] == number)
        return {'teamId': n, 'teamName': name, 'shortName': short, 'teamIconUrl': 'https://upload.wikimedia.org/x/%d.svg' % n, 'teamGroupName': None}

    def match(self, number, at, one, two, score=None, half=None, goals=(), league='bl1', group=None, summer=True):
        """at: German local time, as `matchDateTime` has it. score None: not finished."""
        utc = at - dt.timedelta(hours=2 if summer else 1)
        key = {'bl1': '1. Fußball-Bundesliga 2026/2027', 'bl2': '2. Fußball-Bundesliga 2026/2027', 'bl3': '3. Fußball-Liga 2026/2027', 'dfb': 'DFB-Pokal 2026/2027'}[league]
        results = [{'resultID': number * 10 + 1, 'resultName': 'Halbzeitergebnis', 'pointsTeam1': half[0], 'pointsTeam2': half[1], 'resultOrderID': 1, 'resultTypeID': 1, 'resultDescription': 'Zwischenstand zur Halbzeit'}] if half else []
        if score:
            results.append({'resultID': number * 10 + 2, 'resultName': 'Endergebnis', 'pointsTeam1': score[0], 'pointsTeam2': score[1], 'resultOrderID': 2, 'resultTypeID': 2, 'resultDescription': 'Ergebnis nach Ende der offiziellen Spielzeit'})
        return {'matchID': number, 'matchDateTime': at.strftime('%Y-%m-%dT%H:%M:%S'), 'timeZoneID': 'W. Europe Standard Time', 'leagueId': 4937, 'leagueName': key, 'leagueSeason': 2026, 'leagueShortcut': league, 'matchDateTimeUTC': utc.strftime('%Y-%m-%dT%H:%M:%SZ'),
                'group': {'groupName': group or '7. Spieltag', 'groupOrderID': int((group or '7').split('.')[0]) if (group or '7')[0].isdigit() else 2, 'groupID': 47000}, 'team1': self.team(one), 'team2': self.team(two), 'lastUpdateDateTime': at.strftime('%Y-%m-%dT%H:%M:%S.27'), 'matchIsFinished': score is not None, 'matchResults': results,
                'goals': [{'goalID': number * 100 + i, 'scoreTeam1': a, 'scoreTeam2': b, 'matchMinute': minute, 'goalGetterID': 1, 'goalGetterName': who, 'isPenalty': False, 'isOwnGoal': False, 'isOvertime': False, 'comment': None} for i, (a, b, minute, who) in enumerate(goals)], 'location': {'locationID': 1, 'locationCity': 'München', 'locationStadium': 'Arena'}, 'numberOfViewers': None}

    def games(self):
        d = lambda *a: dt.datetime(2026, *a)
        return [self.match(1, d(10, 3, 15, 30), 40, 91, (4, 1), (2, 0), group='6. Spieltag'), self.match(2, d(10, 3, 18, 30), 7, 6, (2, 2), (1, 1), group='6. Spieltag'), self.match(3, d(10, 4, 17, 30), 65, 100, (0, 1), (0, 0), group='6. Spieltag'),
                self.match(11, d(10, 17, 15, 30), 40, 7, None, None, ((1, 0, 12, 'Beispiel, A.'), (1, 1, 31, 'Muster, B.'), (2, 1, 44, 'Beispiel, A.')) if self.now >= d(10, 17, 16, 20) else ()), self.match(12, d(10, 17, 15, 30), 6, 1635), self.match(13, d(10, 17, 18, 30), 16, 112), self.match(14, d(10, 18, 15, 30), 81, 65), self.match(15, d(10, 18, 17, 30), 100, 98),
                self.match(21, d(10, 24, 15, 30), 1635, 40, group='8. Spieltag')]

    def cup(self):
        d = lambda *a: dt.datetime(2026, *a)
        return [self.match(30, d(8, 22, 15, 30), 79, 16, (1, 3), (0, 1), league='dfb', group='1. Runde'), self.match(31, d(10, 27, 18, 0), 9, 40, league='dfb', group='2. Runde', summer=False), self.match(32, d(10, 28, 20, 45), 7, 91, league='dfb', group='2. Runde', summer=False)]

    def liga(self, path, q):
        assert not q
        bits = path.strip('/').split('/')
        if bits[0] == 'getavailableteams':
            assert len(bits) == 3 and bits[2] == '2026', path
            return [self.team(t[0]) for t in self.TEAMS[bits[1]]]
        if bits[0] == 'getbltable':
            assert len(bits) == 3 and bits[1] in self.TEAMS and bits[2] == '2026', path
            return [{'teamInfoId': t[0], 'teamName': t[1], 'shortName': t[2], 'teamIconUrl': 'https://x/%d.svg' % t[0], 'points': 18 - i, 'opponentGoals': 4 + i, 'goals': 21 - i, 'matches': 6, 'won': max(0, 6 - i), 'lost': 0, 'draw': i % 3, 'goalDiff': 17 - 2 * i} for i, t in enumerate(self.TEAMS[bits[1]])]
        if bits[0] == 'getmatchesbyteamid':
            assert len(bits) == 4 and all(x.isdigit() for x in bits[1:]), path
            rows = [m for m in self.games() + self.cup() if int(bits[1]) in (m['team1']['teamId'], m['team2']['teamId'])]
            twin = [dict(m, matchID=m['matchID'] + 5000, leagueName='Tippspiel 1. Liga', leagueShortcut='tipp1', matchResults=[]) for m in rows[:1]]       # the same match in a private league of the service
            return twin + rows
        if bits[0] == 'getmatchdata':
            assert bits[1:] in (['bl1'], ['bl2'], ['bl3'], ['dfb', '2026'], ['bl1', '2026', '6']), path
            return self.cup() if bits[1] == 'dfb' else [m for m in self.games() if m['matchID'] < 10] if len(bits) == 4 else [m for m in self.games() if m['group']['groupOrderID'] == 7 and m['matchID'] > 10] if bits[1] == 'bl1' else []
        raise AssertionError(path)

    # ---- news
    def news(self, path, q):
        assert not q
        day = lambda minutes: (self.now - dt.timedelta(minutes=minutes))
        stamp = lambda at, zone: at.strftime('%a, %d %b %Y %H:%M:%S ') + zone
        if path.startswith('/rss/heise'):
            rows = [('Neue Prüfsumme für alte Dateien', 'Ein kleines Werkzeug hilft beim Aufräumen.', 'https://www.heise.de/news/Neue-Pruefsumme-1.html?wt_mc=rss.red.ho.ho.atom.beitrag.beitrag', 20), ('Browser &amp; Datenschutz: Was sich ändert', 'Ein Überblick.', 'https://www.heise.de/news/Browser-2.html?wt_mc=rss.red.ho.ho.atom.beitrag.beitrag', 95)]
            return '<?xml version="1.0" encoding="UTF-8"?>\n<feed xmlns="http://www.w3.org/2005/Atom" xml:lang="de"><title>heise online News</title><link href="https://www.heise.de/"/>' + ''.join('<entry><title type="text">%s</title><link href="%s"/><id>http://heise.de/-%d</id><updated>%s+02:00</updated><published>%s+02:00</published><summary type="html"><![CDATA[%s]]></summary><content type="html"><![CDATA[<p><a href="%s"><img src="x.jpg"/></a></p><p>%s</p>]]></content></entry>' % (t, u, i, day(m).strftime('%Y-%m-%dT%H:%M:%S'), day(m).strftime('%Y-%m-%dT%H:%M:%S'), s, u, s) for i, (t, s, u, m) in enumerate(rows)) + '</feed>'
        if path.startswith('/xml/rss-'):
            de = path.endswith('-de-all')
            rows = [('Klimagipfel ringt um Abschlusstext' if de else 'Climate summit struggles over final text', 'Die Verhandlungen dauern an.' if de else 'Talks go on.', 'https://www.dw.com/%s/a-1000001?maca=x' % ('de/klimagipfel' if de else 'en/climate'), 45), ('Erdbeben: Helfer erreichen Bergdörfer' if de else 'Quake: helpers reach villages', 'Viele Straßen sind gesperrt.' if de else 'Many roads are closed.', 'https://www.dw.com/de/erdbeben/a-1000002', 200)]
            return '<?xml version="1.0" encoding="utf-8"?><rdf:RDF xmlns="http://purl.org/rss/1.0/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"><channel rdf:about="https://www.dw.com"><title>Deutsche Welle</title><link>https://www.dw.com</link></channel>' + ''.join('<item rdf:about="%s"><title>%s</title><link>%s</link><description>%s</description><dc:language>de</dc:language><dc:subject>Politik</dc:subject><dc:date>%sZ</dc:date></item>' % (u, t, u, s, (day(m) - dt.timedelta(hours=2)).strftime('%Y-%m-%dT%H:%M:%S')) for t, s, u, m in rows) + '</rdf:RDF>'
        de = 'tagesschau' in self.asked[-1]
        rows = [('Bundestag stimmt über Haushalt ab', 'Am Nachmittag fällt die Entscheidung über den Haushalt.', 'https://www.tagesschau.de/inland/haushalt-100.html', 12), ('Bahn: Neuer Fahrplan ab Dezember', 'Mehr Züge zwischen Köln und Berlin.', 'https://www.tagesschau.de/wirtschaft/bahn-102.html', 70), ('Lage am Vormittag: "Es wird knapp"', 'Ein Überblick.', 'https://www.tagesschau.de/ausland/lage-104.html', 130)] if de else \
               [('Parliament votes on budget', 'The vote is due this afternoon.', 'https://www.bbc.com/news/articles/c1?at_medium=RSS&amp;at_campaign=rss', 12), ('Rail strike called off', 'Trains run again on Friday.', 'https://www.bbc.com/news/articles/c2?at_medium=RSS&amp;at_campaign=rss', 70)]
        cdata = (lambda t: t) if de else (lambda t: '<![CDATA[' + t + ']]>')
        return '<?xml version="1.0" encoding="UTF-8"?><rss version="2.0" xmlns:content="http://purl.org/rss/1.0/modules/content/"><channel><title>%s</title><link>https://www.x</link><description>x</description><image><title>x</title><url>https://x/a.png</url><link>https://x</link></image>' % ('tagesschau.de' if de else 'BBC News') + ''.join(
            '<item><title>%s</title><link>%s</link><description>%s</description><pubDate>%s</pubDate><content:encoded><![CDATA[<p>%s</p>]]></content:encoded><guid isPermaLink="false">%s</guid></item>' % (cdata(t.replace('"', '&quot;') if de else t), u, cdata(s), stamp(day(m), '+0200') if de else stamp(day(m) - dt.timedelta(hours=2), 'GMT'), s, u) for t, s, u, m in rows) + '</channel></rss>'

    # ---- Open Food Facts
    FOOD = [{'code': '5449000131805', 'product_name': 'Fritz-Cola Zero Sugar', 'brands': 'Fritz-Cola', 'quantity': '330 ml', 'nutriments': {'energy-kcal_100g': 0.2, 'sugars_100g': 0}},
            {'code': '4260107220015', 'product_name': 'Fritz-Cola', 'brands': 'Fritz-Cola', 'quantity': '330 ml', 'nutriments': {'energy-kcal_100g': 42, 'sugars_100g': 9.9}},
            {'code': '3017620422003', 'product_name': 'Nutella', 'product_name_de': 'Nutella', 'brands': 'Nutella,Ferrero', 'quantity': '400 g', 'nutriscore_grade': 'e', 'nova_group': 4, 'ingredients_analysis_tags': ['en:palm-oil', 'en:non-vegan', 'en:vegetarian-status-unknown'], 'ingredients_text': 'Sucre, huile de palme, _noisettes_ 13%', 'ingredients_text_de': 'Zucker, Palmöl, _Haselnüsse_ (13 %), _Magermilchpulver_, Kakao',
             'nutriments': {'energy-kcal_100g': 539, 'energy_100g': 2255, 'fat_100g': 30.9, 'saturated-fat_100g': 10.6, 'carbohydrates_100g': 57.5, 'sugars_100g': 56.3, 'proteins_100g': 6.3, 'salt_100g': 0.107, 'nova-group': 4}},
            {'code': '4000417025005', 'product_name': 'Vollmilch Schokolade', 'product_name_de': 'Vollmilch-Schokolade', 'brands': 'Muster', 'nutriments': {'energy-kcal_100g': 545, 'fat_100g': 31, 'sugars_100g': 55, 'proteins_100g': 6.8, 'carbohydrates_100g': 57, 'salt_100g': 0.3}},
            {'code': '4100130000005', 'product_name': 'Skyr Natur', 'brands': 'Milchwerk', 'nutriments': {'energy-kcal_100g': 62, 'fat_100g': 0.2, 'sugars_100g': 4, 'proteins_100g': 11, 'carbohydrates_100g': 4, 'salt_100g': '0.11'}}, {'code': '4100130000012', 'product_name': '', 'brands': 'Milchwerk', 'nutriments': {}},
            {'code': '4100130000036', 'product_name': 'Haferdrink Bio', 'brands': 'Feldgut', 'quantity': '1 l', 'nutriscore_grade': 'b', 'ingredients_analysis_tags': ['en:palm-oil-free', 'en:vegan', 'en:vegetarian'], 'ingredients_text_de': 'Wasser, Hafer (11 %), Salz.', 'nutriments': {'energy-kcal_100g': 45, 'fat_100g': 1.4, 'sugars_100g': 5.0, 'proteins_100g': 0.6, 'carbohydrates_100g': 7.4, 'salt_100g': 0.1}},
            {'code': '4100130000029', 'product_name': 'Skyr Erdbeere', 'brands': 'Milchwerk', 'nutriments': {'sugars_100g': 999}}]

    def food(self, path, q):
        rows = [{k: v for k, v in p.items() if k in q['fields'].split(',')} for p in self.FOOD]
        if path.startswith('/api/v2/product/'):
            assert set(q) == {'fields'}
            hit = next((p for p in rows if p['code'] == path.rsplit('/', 1)[1]), None)
            return {'code': hit['code'], 'product': hit, 'status': 1, 'status_verbose': 'product found'} if hit else {'code': path.rsplit('/', 1)[1], 'status': 0, 'status_verbose': 'product not found'}
        assert path == '/cgi/search.pl' and q['json'] == '1' and q['action'] == 'process' and q['search_simple'] == '1', q
        words = q['search_terms'].lower().split()
        hits = [p for p in rows if any(w[:4] in (p.get('product_name', '') + ' ' + p.get('brands', '')).lower() for w in words)]
        return {'count': len(hits), 'page': 1, 'page_count': len(hits), 'page_size': 24, 'products': hits, 'skip': 0}

    # ---- USGS
    def quakes(self, path, q):
        def row(mag, hours, place, deep, tsunami=0, kind='earthquake'):
            at = int((self.now - dt.timedelta(hours=hours) - dt.timedelta(seconds=self.offset) - dt.datetime(1970, 1, 1)).total_seconds() * 1000)
            return {'type': 'Feature', 'properties': {'mag': mag, 'place': place, 'time': at, 'updated': at + 1040, 'tz': None, 'url': 'https://earthquake.usgs.gov/earthquakes/eventpage/us7000%d' % hours, 'detail': 'https://earthquake.usgs.gov/x.geojson', 'felt': None, 'cdi': None, 'mmi': None, 'alert': None, 'status': 'reviewed', 'tsunami': tsunami, 'sig': 425, 'net': 'us', 'code': '7000%d' % hours,
                                                      'ids': ',us,', 'sources': ',us,', 'types': ',origin,', 'nst': 60, 'dmin': 1.2, 'rms': 0.7, 'gap': 80, 'magType': 'mb', 'type': kind, 'title': 'M %s - %s' % (mag, place)}, 'geometry': {'type': 'Point', 'coordinates': [142.1, 40.2, deep]}, 'id': 'us7000%d' % hours}
        if path == '/fdsnws/event/1/query':
            assert set(q) == {'format', 'latitude', 'longitude', 'maxradiuskm', 'starttime', 'orderby', 'limit'} and q['format'] == 'geojson' and float(q['maxradiuskm']) <= 20001.6 and len(q['latitude'].split('.')[1]) == 1, q
            rows = [row(2.9, 300, '4 km WSW of Eschweiler, Germany', 8.1)]
        else:
            assert path in ('/earthquakes/feed/v1.0/summary/4.5_week.geojson', '/earthquakes/feed/v1.0/summary/2.5_week.geojson') and not q, path
            rows = [row(4.6, 1, '88 km NNE of Tobelo, Indonesia', 35), row(7.1, 30, '117 km SSE of Hachinohe, Japan', 41.24, 1), row(4.9, 31, '35 km E of Miyako, Japan', 60), row(5.2, 50, 'south of the Fiji Islands', 553.1), row(4.7, 60, '12 km W of Yıldızeli, Turkey', 10), row(5.0, 70, 'Quarry somewhere', 0, 0, 'quarry blast'), row(4.5, 100, '52 km S of Kodari, Nepal', 12), row(4.8, 120, 'Kuril Islands', 33)]
            if '2.5_week' in path:
                rows += [row(2.7, 9, '7 km NW of The Geysers, CA', 2.2), row(3.1, 40, '61 km S of Whites City, New Mexico', 7.7)]
        return {'type': 'FeatureCollection', 'metadata': {'generated': 1760440000000, 'url': 'https://earthquake.usgs.gov/x', 'title': 'USGS Magnitude 4.5+ Earthquakes, Past Week', 'status': 200, 'api': '1.14.1', 'count': len(rows)}, 'features': rows, 'bbox': [-178, -60, 0, 179, 60, 600]}
