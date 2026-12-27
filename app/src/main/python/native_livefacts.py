"""Update 78: the other kinds of live data (native_live): currencies, holidays, football, news, food and earthquakes. Every kind has
wanted(text, now, german) → what is asked or None, and step(job, got, now, german) → {'requests': …} or {'answer', 'source', …}.

The numbers come from the answers of the services and are only worked out and put into words here. What a service does not say is not said."""
import datetime as dt
import html
import re
import unicodedata
import urllib.parse
import native_livetime as time

_CODE = re.compile(r'(?i)(?<!\w)(?:app|programm\w*|code|script|skript|funktion|function|api|website|gedicht|poem|geschichte über|story|übersetz\w*|translate|erklär\w*|explain|was bedeutet|meaning)(?!\w)')


def _plain(text):
    """Small letters without accents, for comparing names: "1. FC Köln" → "1 fc koln"."""
    text = unicodedata.normalize('NFKD', str(text).lower().replace('ß', 'ss'))
    return ' '.join(re.sub(r'[^a-z0-9]+', ' ', ''.join(c for c in text if not unicodedata.combining(c))).split())


def _num(value, low=None, high=None):
    try:
        v = float(value) if not isinstance(value, bool) else None
    except (TypeError, ValueError):
        return None
    return None if v is None or v != v or low is not None and v < low or high is not None and v > high else v


def _list(value):
    return value if isinstance(value, list) else []


def _dict(value):
    return value if isinstance(value, dict) else {}


def ask(name, url, keep=600):
    return {'name': name, 'url': url, 'keep': keep}


# ---- currencies ------------------------------------------------------------------------------------------------------
# api.frankfurter.dev: reference rates of central banks, here those of the European Central Bank. No key. Only the two currency codes are sent.
# api.coinbase.com: the price of Bitcoin and other coins at this moment. No key. Only the code of the coin is sent.

RATES, COIN = 'https://api.frankfurter.dev/v2/rates', 'https://api.coinbase.com/v2/prices/'
_BANK = set('AUD BRL CAD CHF CNY CZK DKK EUR GBP HKD HUF IDR ILS INR ISK JPY KRW MXN MYR NOK NZD PHP PLN RON SEK SGD THB TRY USD ZAR'.split())
# code: words, name in German (one, many), in English (one, many)
_MONEY = {
    'EUR': (r'euros?|eur|€', 'Euro', 'Euro', 'euro', 'euros'), 'USD': (r'(?:us[- ]?|amerikanische[rn]? )?dollars?|usd|us\$|\$|bucks', 'US-Dollar', 'US-Dollar', 'US dollar', 'US dollars'),
    'GBP': (r'(?:britische[rns]? |englische[rns]? )?pfund(?: sterling)?|gbp|£|(?:british )?pounds?(?: sterling)?|sterling', 'Britisches Pfund', 'Britische Pfund', 'British pound', 'British pounds'),
    'CHF': (r'(?:schweizer )?franken|chf|sfr|swiss francs?', 'Schweizer Franken', 'Schweizer Franken', 'Swiss franc', 'Swiss francs'), 'JPY': (r'(?:japanische[rn]? )?yen|jpy|¥', 'Yen', 'Yen', 'yen', 'yen'),
    'PLN': (r'(?:polnische[rn]? )?(?:złoty|zloty|zlotys?)|pln', 'Złoty', 'Złoty', 'złoty', 'złoty'), 'CZK': (r'tschechische[rn]? kronen?|czk|czech (?:koruna|crowns?)', 'Tschechische Krone', 'Tschechische Kronen', 'Czech koruna', 'Czech koruna'),
    'DKK': (r'dänische[rn]? kronen?|dkk|danish (?:krone|kroner|crowns?)', 'Dänische Krone', 'Dänische Kronen', 'Danish krone', 'Danish kroner'), 'SEK': (r'schwedische[rn]? kronen?|sek|swedish (?:krona|kronor|crowns?)', 'Schwedische Krone', 'Schwedische Kronen', 'Swedish krona', 'Swedish kronor'),
    'NOK': (r'norwegische[rn]? kronen?|nok|norwegian (?:krone|kroner|crowns?)', 'Norwegische Krone', 'Norwegische Kronen', 'Norwegian krone', 'Norwegian kroner'), 'ISK': (r'isländische[rn]? kronen?|isk|icelandic (?:krona|crowns?)', 'Isländische Krone', 'Isländische Kronen', 'Icelandic krona', 'Icelandic kronur'),
    'HUF': (r'(?:ungarische[rn]? )?forint|huf', 'Forint', 'Forint', 'forint', 'forints'), 'RON': (r'rumänische[rn]? le[iu]|ron|romanian le[iu]', 'Rumänischer Leu', 'Rumänische Lei', 'Romanian leu', 'Romanian lei'),
    'TRY': (r'(?:türkische[rn]? )?lira|try|turkish liras?', 'Türkische Lira', 'Türkische Lira', 'Turkish lira', 'Turkish lira'), 'CAD': (r'kanadische[rn]? dollars?|cad|canadian dollars?', 'Kanadischer Dollar', 'Kanadische Dollar', 'Canadian dollar', 'Canadian dollars'),
    'AUD': (r'australische[rn]? dollars?|aud|australian dollars?', 'Australischer Dollar', 'Australische Dollar', 'Australian dollar', 'Australian dollars'), 'NZD': (r'neuseeland-?dollars?|nzd|new zealand dollars?', 'Neuseeland-Dollar', 'Neuseeland-Dollar', 'New Zealand dollar', 'New Zealand dollars'),
    'CNY': (r'(?:chinesische[rn]? )?(?:yuan|renminbi)|cny|rmb', 'Yuan', 'Yuan', 'yuan', 'yuan'), 'HKD': (r'hongkong-?dollars?|hkd|hong kong dollars?', 'Hongkong-Dollar', 'Hongkong-Dollar', 'Hong Kong dollar', 'Hong Kong dollars'), 'SGD': (r'singapur-?dollars?|sgd|singapore dollars?', 'Singapur-Dollar', 'Singapur-Dollar', 'Singapore dollar', 'Singapore dollars'),
    'INR': (r'(?:indische[rn]? )?rupien?|inr|₹|(?:indian )?rupees?', 'Indische Rupie', 'Indische Rupien', 'Indian rupee', 'Indian rupees'), 'KRW': (r'(?:südkoreanische[rn]? )?won|krw|₩', 'Won', 'Won', 'won', 'won'), 'THB': (r'(?:thailändische[rn]? )?baht|thb', 'Baht', 'Baht', 'baht', 'baht'),
    'BRL': (r'brasilianische[rn]? real|brl|brazilian reals?|reais', 'Brasilianischer Real', 'Brasilianische Real', 'Brazilian real', 'Brazilian reais'), 'MXN': (r'mexikanische[rn]? pesos?|mxn|mexican pesos?', 'Mexikanischer Peso', 'Mexikanische Peso', 'Mexican peso', 'Mexican pesos'),
    'ZAR': (r'(?:südafrikanische[rn]? )?rand|zar', 'Rand', 'Rand', 'rand', 'rand'), 'ILS': (r'schekel|ils|shekels?', 'Schekel', 'Schekel', 'shekel', 'shekels'), 'AED': (r'dirham|aed', 'Dirham', 'Dirham', 'dirham', 'dirhams'), 'EGP': (r'ägyptische[rns]? pfund|egp|egyptian pounds?', 'Ägyptisches Pfund', 'Ägyptische Pfund', 'Egyptian pound', 'Egyptian pounds'),
    'UAH': (r'hrywnja|griwna|uah|hryvnias?', 'Hrywnja', 'Hrywnja', 'hryvnia', 'hryvnias'), 'RUB': (r'rubel|rub|roubles?|rubles?', 'Rubel', 'Rubel', 'rouble', 'roubles'), 'VND': (r'vietnamesische[rn]? dong|vnd|dong', 'Dong', 'Dong', 'dong', 'dong'), 'IDR': (r'indonesische[rn]? rupiah|idr|rupiah', 'Rupiah', 'Rupiah', 'rupiah', 'rupiah'),
}
_COINS = {'BTC': (r'bitcoins?|btc', 'Bitcoin'), 'ETH': (r'ethereum|ether|eth', 'Ether'), 'SOL': (r'solana', 'Solana'), 'XRP': (r'xrp|ripple', 'XRP'), 'LTC': (r'litecoins?|ltc', 'Litecoin'), 'DOGE': (r'dogecoins?|doge', 'Dogecoin'), 'ADA': (r'cardano', 'Cardano')}
_NUMBER = r'(\d{1,3}(?:[.,\' ]\d{3})+(?:[.,]\d+)?|\d+(?:[.,]\d+)?)\s*(k|tsd\.?|tausend|thousand|mio\.?|millionen?|million|mrd\.?|milliarden?|billion)?'
_RATE_ASK = re.compile(r"(?i)(?<!\w)(?:kurs|kurse|wechselkurs\w*|umrechn\w*|umtausch\w*|tausch\w*|exchange rate|rate|convert|conversion|wert|worth|preis|price|kostet|kosten|cost|costs|steht|sind|ist|macht|machen|bekomme|bekommt|kriege|get|is|are|wie viel|wieviel|how much|how many|in|to|nach|zu|gegen)(?!\w)")


def _amount(text, german):
    """"1.234,50" / "1,234.50" / "5k" as a number."""
    m = re.match(_NUMBER, text, re.I)
    if not m:
        return None
    raw, unit = m[1].replace("'", '').replace(' ', ''), (m[2] or '').lower()
    dot, comma = raw.rfind('.'), raw.rfind(',')
    if dot >= 0 and comma >= 0:
        raw = raw.replace('.' if comma > dot else ',', '').replace(',', '.')
    elif max(dot, comma) >= 0:
        mark = '.' if dot >= 0 else ','
        thousands = raw.count(mark) > 1 or len(raw) - raw.rfind(mark) == 4 and (mark == '.') == german
        raw = raw.replace(mark, '' if thousands else '.')
    value = _num(raw, 0, 1e15)
    factor = 1 if not unit else 1e3 if unit[0] in 'kt' else 1e6 if unit.startswith(('mio', 'mill')) and not unit.startswith('milliard') else 1e9
    return None if value is None else value * factor


class Money:
    @staticmethod
    def wanted(text, now, german):
        text = re.sub(r'(?i)(?<!\w)(euro|dollar|bitcoin|ether|ethereum|yen|franken|pfund|lira|kronen|zloty|złoty|rubel)-?((?:wechsel)?kurs\w*|preis)(?!\w)', r'\1 \2', text)     # "Dollarkurs"
        if _CODE.search(text) or len(text) > 160 or re.search(r'(?<!\d)(?:1[5-9]\d\d|20[01]\d|202[0-4])(?!\d)', re.sub(_NUMBER + r'\s*(?=[€$£¥a-zA-Zäöü])', ' ', text)):
            return None
        found, taken = [], []
        for codes, coin in ((_COINS, True), (_MONEY, False)):
            for code, row in codes.items():
                for m in re.finditer(r'(?i)(?<![^\W\d_])(?:' + row[0] + r')(?![^\W\d_])', text):
                    found.append((m.start(), -len(m[0]), m.end(), code, coin))
        rows = []
        for start, _, end, code, coin in sorted(found):                       # "kanadische Dollar" is not also "Dollar"
            if all(end <= a or start >= b for a, b in taken):
                taken.append((start, end))
                rows.append((start, end, code, coin))
        if not rows or not _RATE_ASK.search(text):
            return None
        codes = list(dict.fromkeys(r[2] for r in rows))
        if 'GBP' in codes and re.search(r'(?i)(?<!\w)(?:kilo\w*|kg|gramm?s?|g|ounces?|oz|unzen?|stones?|zentner|tonnen?|abnehmen|abgenommen|zugenommen|wieg\w*|weigh\w*|weight|gewicht|schwer|heavy|lbs?|mehl|zucker|fleisch|hackfleisch|kartoffeln|butter|flour|meat)(?!\w)', text):
            return None                                                        # these pounds are a weight
        coin = any(r[3] for r in rows)
        rate = re.search(r"(?i)(?<!\w)(?:\w*kurs\w*|exchange rate|rate|price|preis|wert|worth|convert|umrechn\w*|wie steht|how(?:'s| is) the)(?!\w)", text)
        amount, first = None, rows[0]
        for r in rows:
            before = re.search(_NUMBER + r'\s*$', text[:r[0]], re.I)
            after = re.match(r'\s*' + _NUMBER, text[r[1]:], re.I) if text[r[0]:r[1]] in '€$£¥' else None
            if before or after:
                amount, first = _amount(before[0] if before else after[0].strip(), german), r
                break
        if len(codes) == 1 and codes[0] in _MONEY and not (rate or amount is not None and codes[0] != 'EUR'):
            return None                                                        # "Was kostet ein Euro-Ticket?" is no question for a rate
        if len(codes) == 1 and amount is not None and not coin and not re.search(r'(?i)(?<!\w)(?:in|umrechn\w*|convert|worth|wert|wie viel|wieviel|how much|sind)(?!\w)', text):
            return None
        if coin and not (rate or amount is not None or len(codes) > 1 or re.search(r'(?i)(?<!\w)(?:kostet|steht|cost|costs|wie viel|wieviel|how much|bitcoin (?:heute|today|jetzt|now))(?!\w)', text)):
            return None
        base = first[2]
        quote = next((c for c in codes if c != base), 'EUR' if base != 'EUR' else 'USD')
        if amount is None and quote == 'EUR' and base in _MONEY and len(codes) == 2 and re.search(r'(?i)(?<!\w)(?:eur|euro|€)', text[:first[0] + 8]):
            base, quote = 'EUR', base
        if quote in _COINS and base in _COINS:
            quote = 'EUR'
        return {'amount': amount, 'base': base, 'quote': quote}

    @staticmethod
    def step(job, got, now, german):
        base, quote, today = job['base'], job['quote'], now.date()
        coin, money = (base, quote) if base in _COINS else (quote, base) if quote in _COINS else ('', '')
        if coin:
            if 'coin' not in got:
                return {'requests': [ask('coin', COIN + coin + '-' + money + '/spot', 60)]}
            data = got['coin'].get('data') if isinstance(got['coin'], dict) else None
            price = _num(data.get('amount'), 1e-9, 1e12) if isinstance(data, dict) and data.get('base', coin) == coin and data.get('currency') == money else None
            if price is None:
                return None
            name, amount = _COINS[coin][1], job['amount']
            digits = 0 if price >= 1000 else 2 if price >= 1 else 4
            say = '1 %s = %s %s' % (name, time.number(price, german, digits), _name(money, price, german))
            if amount is not None and amount != 1:
                other = amount * price if base == coin else amount / price
                say = _sum(amount, name if base == coin else _name(money, amount, german), other, _name(money, other, german) if base == coin else name, german, coin=base != coin) + ' (' + say + ').'
            else:
                say = ('%s kostet gerade %s %s.' if german else '%s costs %s %s right now.') % (('Ein ' if german else 'One ') + name, time.number(price, german, digits), _name(money, price, german))
            return {'answer': say + ' ' + ('Der Preis ändert sich ständig.' if german else 'The price changes all the time.'), 'source': ('Coinbase', 'https://www.coinbase.com/price'), 'at': now}
        if 'rates' not in got:
            query = {'base': base, 'quotes': quote, 'from': str(today - dt.timedelta(days=9))}
            if {base, quote} <= _BANK:
                query['providers'] = 'ECB'
            return {'requests': [ask('rates', RATES + '?' + urllib.parse.urlencode(query), 3600)]}
        rows = []
        for r in _list(got['rates'])[:400]:
            if isinstance(r, dict) and r.get('base') == base and r.get('quote') == quote and _num(r.get('rate'), 1e-12, 1e12):
                try:
                    rows.append((dt.date.fromisoformat(str(r.get('date'))[:10]), _num(r.get('rate'))))
                except ValueError:
                    pass
        rows.sort()
        if not rows:
            return None
        day, rate = rows[-1]
        bank = {base, quote} <= _BANK
        many = next(n for n in (1, 100, 10000, 1000000) if rate * n >= 0.1 or n == 1000000)       # "100 JPY = 0,5580 EUR" says more than "1 JPY = 0,0056 EUR"
        one = '%s %s = %s %s' % (time.number(many, german), base, time.number(rate * many, german, 4 if rate * many < 100 else 2), quote)
        amount = job['amount']
        text = (_sum(amount, _name(base, amount, german), amount * rate, _name(quote, amount * rate, german), german) + '. ' if amount is not None and amount != 1 else '') + ('Der Kurs: ' if german else 'The rate: ') + one
        if len(rows) > 1 and rows[-2][1]:
            change = 100 * (rate / rows[-2][1] - 1)
            if abs(change) >= 0.005:
                text += (' (%s %% zum Handelstag davor)' if german else ' (%s %% against the trading day before)') % (('+' if change > 0 else '') + time.number(change, german, 2))
        text += '. ' + (('Referenzkurs der Europäischen Zentralbank vom %s; Banken und Wechselstuben rechnen etwas anders.' if bank else 'Mittlerer Kurs mehrerer Zentralbanken vom %s; Banken und Wechselstuben rechnen etwas anders.') if german else
                        ('Reference rate of the European Central Bank of %s; banks and exchange offices take slightly other rates.' if bank else 'Middle rate of several central banks of %s; banks and exchange offices take slightly other rates.')) % time.long_day(day, german, True)
        return {'answer': text, 'source': ('Frankfurter (' + ('Europäische Zentralbank' if german else 'European Central Bank') + ')' if bank else 'Frankfurter', 'https://frankfurter.dev/'), 'at': None}


def _name(code, amount, german):
    _, de, des, en, ens = _MONEY[code]
    return (de if abs(amount) == 1 else des) if german else (en if abs(amount) == 1 else ens)


def _sum(amount, first, other, second, german, coin=False):
    digits = 6 if coin else 0 if other >= 1e6 else 2 if other >= 0.1 else 4
    left = time.number(amount, german, 0 if float(amount).is_integer() else max(2 if first not in ('Bitcoin', 'Ether') else 1, min(8, len(('%.8f' % amount).rstrip('0').split('.')[1]))))
    return left + ' ' + first + (' sind ' if german else ' are ') + time.number(other, german, digits) + ' ' + second


# ---- holidays --------------------------------------------------------------------------------------------------------
# openholidaysapi.org: public and school holidays of many countries, open data. No key. Only the country and the federal state are sent.

HOLIDAYS = 'https://openholidaysapi.org/'
_STATES = {
    'DE-BW': r'baden-?württemberg|bawü|ba-wü', 'DE-BY': r'bayern|bavaria', 'DE-BE': r'berlin', 'DE-BB': r'brandenburg', 'DE-HB': r'bremen', 'DE-HH': r'hamburg', 'DE-HE': r'hessen|hesse', 'DE-MV': r'mecklenburg(?:-?vorpommern)?|meck-?pomm|mecklenburg-western pomerania',
    'DE-NI': r'niedersachsen|lower saxony', 'DE-NW': r'nordrhein-?westfalen|nrw|north rhine-?westphalia', 'DE-RP': r'rheinland-?pfalz|rhineland-?palatinate', 'DE-SL': r'saarland', 'DE-SN': r'sachsen(?!-?anhalt)|saxony(?!-?anhalt)', 'DE-ST': r'sachsen-?anhalt|saxony-?anhalt', 'DE-SH': r'schleswig-?holstein', 'DE-TH': r'thüringen|thuringia'}
_STATE_NAMES = {'DE-BW': ('Baden-Württemberg',) * 2, 'DE-BY': ('Bayern', 'Bavaria'), 'DE-BE': ('Berlin',) * 2, 'DE-BB': ('Brandenburg',) * 2, 'DE-HB': ('Bremen',) * 2, 'DE-HH': ('Hamburg',) * 2, 'DE-HE': ('Hessen', 'Hesse'), 'DE-MV': ('Mecklenburg-Vorpommern',) * 2, 'DE-NI': ('Niedersachsen', 'Lower Saxony'),
                'DE-NW': ('Nordrhein-Westfalen', 'North Rhine-Westphalia'), 'DE-RP': ('Rheinland-Pfalz', 'Rhineland-Palatinate'), 'DE-SL': ('Saarland',) * 2, 'DE-SN': ('Sachsen', 'Saxony'), 'DE-ST': ('Sachsen-Anhalt', 'Saxony-Anhalt'), 'DE-SH': ('Schleswig-Holstein',) * 2, 'DE-TH': ('Thüringen', 'Thuringia')}
_LANDS = {'AT': (r'österreich|austria', 'Österreich', 'Austria'), 'CH': (r'(?:der )?schweiz|switzerland', 'der Schweiz', 'Switzerland'), 'FR': (r'frankreich|france', 'Frankreich', 'France'), 'NL': (r'(?:den )?niederlanden?|holland|netherlands', 'den Niederlanden', 'the Netherlands'), 'BE': (r'belgien|belgium', 'Belgien', 'Belgium'),
          'LU': (r'luxemburg|luxembourg', 'Luxemburg', 'Luxembourg'), 'IT': (r'italien|italy', 'Italien', 'Italy'), 'ES': (r'spanien|spain', 'Spanien', 'Spain'), 'PT': (r'portugal', 'Portugal', 'Portugal'), 'PL': (r'polen|poland', 'Polen', 'Poland'), 'CZ': (r'tschechien|czechia|czech republic', 'Tschechien', 'Czechia'),
          'SK': (r'(?:der )?slowakei|slovakia', 'der Slowakei', 'Slovakia'), 'HU': (r'ungarn|hungary', 'Ungarn', 'Hungary'), 'HR': (r'kroatien|croatia', 'Kroatien', 'Croatia'), 'SI': (r'slowenien|slovenia', 'Slowenien', 'Slovenia'), 'RO': (r'rumänien|romania', 'Rumänien', 'Romania'), 'BG': (r'bulgarien|bulgaria', 'Bulgarien', 'Bulgaria'),
          'IE': (r'irland|ireland', 'Irland', 'Ireland'), 'SE': (r'schweden|sweden', 'Schweden', 'Sweden'), 'EE': (r'estland|estonia', 'Estland', 'Estonia'), 'LV': (r'lettland|latvia', 'Lettland', 'Latvia'), 'LT': (r'litauen|lithuania', 'Litauen', 'Lithuania'), 'LI': (r'liechtenstein', 'Liechtenstein', 'Liechtenstein')}
_SCHOOL = r'(winter|oster|pfingst|sommer|herbst|weihnachts|faschings|halbjahres|zeugnis)?-?(?:schul)?ferien|(?:(winter|easter|whitsun|summer|autumn|fall|christmas)\s+)?(?:school holidays?|school break|holidays? from school|summer holidays|summer vacation|autumn break|christmas break|easter break)'
_ENGLISH_BREAK = {'easter': 'oster', 'whitsun': 'pfingst', 'summer': 'sommer', 'autumn': 'herbst', 'fall': 'herbst', 'christmas': 'weihnachts', 'winter': 'winter'}
_FREE = r'feiertage?n?|gesetzliche[rn]? feiertage?|public holidays?|bank holidays?|national holidays?'
_UNTIL = r"(?:wie viele|wieviele|wie viel|wieviel) (?:tage|wochen|nächte|mal schlafen)|wie lange(?: ist es| sind es| dauert es)?|(?:tage|wochen) bis|bis wann|wie oft (?:noch |müssen wir noch )?schlafen|how many (?:days|weeks|sleeps)|how long|(?:days|weeks) (?:until|till|to)|countdown"


class Holidays:
    @staticmethod
    def wanted(text, now, german):
        if _CODE.search(text) or len(text) > 170:
            return None
        when, today = time.when(text, now), now.date()
        if when.now and not when.days:
            when.days = [today]
        year = next((int(y) for y in re.findall(r'(?<!\d)(20\d\d)(?!\d)', when.rest)), 0)
        if year and not now.year <= year <= now.year + 3:
            return None
        school, free, feast = re.search('(?i)(?<!\\w)(?:' + _SCHOOL + ')(?!\\w)', text), re.search('(?i)(?<!\\w)(?:' + _FREE + ')(?!\\w)', text), time.feast(text)
        until = re.search('(?i)(?<!\\w)(?:' + _UNTIL + ')(?!\\w)', text)
        ask_when = re.search(r"(?i)(?<!\w)(?:wann|an welchem (?:tag|datum)|welcher (?:tag|wochentag)|auf welchen tag|when|what (?:day|date)|which day|on what day)(?!\w)", text)
        land = next((c for c, row in _LANDS.items() if re.search(r'(?i)(?<!\w)(?:' + row[0] + r')(?!\w)', text)), 'DE')
        state = next((c for c, words in _STATES.items() if re.search(r'(?i)(?<!\w)(?:' + words + r')(?!\w)', text)), '') if land == 'DE' else ''
        base = {'land': land, 'state': state, 'year': year}
        if school and (ask_when or until or when.named or year or re.search(r'(?i)(?<!\w)(?:nächste[nr]?|next|sind|haben|are|ferien\s+(?:in|' + _STATES['DE-BY'] + r'))(?!\w)', text)):
            name = (school[1] or _ENGLISH_BREAK.get((school[2] or re.match(r'(?i)\s*(\w+)', school[0])[1]).lower(), '')).lower()
            return {**base, 'what': 'school', 'name': name, 'until': bool(until), 'days': [str(d) for d in when.days]}
        if feast and (until or ask_when):
            return {**base, 'what': 'feast', 'until': bool(until), 'text': text[:170]}
        if until and when.days and re.search(r'(?i)(?<!\w)(?:bis|until|till|to|is it to)(?!\w)', text) and not re.search(r'(?i)(?<!\w)(?:sind|waren) (?:es )?(?:von|zwischen)|between|from(?!\w)', text):
            return {**base, 'what': 'date', 'days': [str(when.days[-1])]}
        if free and feast and not when.days:                                     # "Ist Fronleichnam in Berlin ein Feiertag?"
            date = feast[2](year or today.year)
            when.days = [date if year or date >= today else feast[2](today.year + 1)]
        if free and not re.search(r'(?i)(?<!\w)(?:was (?:ist|sind) (?:ein|gesetzliche)|what is a|warum|why)(?!\w)', text):
            return {**base, 'what': 'free', 'days': [str(d) for d in when.days], 'week': when.week, 'list': bool(year or re.search(r'(?i)(?<!\w)(?:feiertage|holidays)(?!\w)', text)) and not re.search(r'(?i)(?<!\w)(?:nächste[rn]? feiertag|next (?:public |bank )?holiday)(?!\w)', text)}
        return None

    @staticmethod
    def step(job, got, now, german):
        today, T = now.date(), (lambda en, de: de if german else en)
        if job['what'] in ('feast', 'date'):                                    # worked out here, without the network
            if job['what'] == 'date':
                date = dt.date.fromisoformat(job['days'][0])
                name = ''
            else:
                de, en, find = time.feast(job['text'])
                date, name = find(job['year'] or today.year), de if german else en
                if not job['year'] and date < today:
                    date = find(today.year + 1)
            left = (date - today).days
            day = time.long_day(date, german, True)
            count = T('today', 'heute') if left == 0 else T('tomorrow', 'morgen') if left == 1 else T('in %d days' % left, 'in %d Tagen' % left) if left > 0 else T('%d days ago' % -left, 'vor %d Tagen' % -left)
            weeks = T(' (%d weeks', ' (%d Wochen') % (left // 7) + ((T(' and %d day', ' und %d Tag') % (left % 7) + ('' if left % 7 == 1 else T('s', 'e'))) if left % 7 else '') + ')' if left > 20 else ''
            if job['what'] == 'date':
                return {'answer': T('Until %s: %d days%s.', 'Bis %s: %d Tage%s.') % (day, left, weeks)} if left > 1 else {'answer': T('That is %s.', 'Das ist %s.') % count}
            if job.get('until') and left > 1:
                return {'answer': T('Still %d days%s: %s is on %s.', 'Noch %d Tage%s: %s ist am %s.') % (left, weeks, name, day)}
            return {'answer': T('%s is on %s, %s.', '%s ist am %s, %s.') % (name, day, count) if left >= 0 else T('%s was on %s.', '%s war am %s.') % (name, day)}
        school, state, land = job['what'] == 'school', job['state'], job['land']
        first = dt.date(job['year'], 1, 1) if job['year'] > today.year else min([today] + [dt.date.fromisoformat(d) for d in job['days']])
        last = dt.date(job['year'], 12, 31) if job['year'] else first + dt.timedelta(days=370 if job['what'] == 'free' else 400)
        if 'days' not in got:
            query = {'countryIsoCode': land, 'validFrom': str(first - dt.timedelta(days=60 if school else 0)), 'validTo': str(last), 'languageIsoCode': 'DE' if german else 'EN'}
            if state:
                query['subdivisionCode'] = state
            return {'requests': [ask('days', HOLIDAYS + ('SchoolHolidays' if school else 'PublicHolidays') + '?' + urllib.parse.urlencode(query), 86400)]}
        if not isinstance(got['days'], list):
            return None
        rows = []
        for r in got['days'][:2000]:
            try:
                a, b = dt.date.fromisoformat(str(r['startDate'])[:10]), dt.date.fromisoformat(str(r.get('endDate') or r['startDate'])[:10])
            except (KeyError, TypeError, ValueError, AttributeError):
                continue
            names = {time.text(n.get('language')).upper(): time.text(n.get('text')) for n in _list(r.get('name')) if isinstance(n, dict)}
            name = names.get('DE' if german else 'EN') or next(iter(names.values()), '')
            where = [time.text(s.get('code')) for s in _list(r.get('subdivisions')) if isinstance(s, dict)]
            if name and a <= b and r.get('type') not in ('BackToSchool', 'EndOfLessons'):
                rows.append((a, b, name, r.get('nationwide') is True or not where, where, r.get('type')))
        rows.sort(key=lambda r: (r[0], r[1]))
        source = ('OpenHolidays API', 'https://www.openholidaysapi.org/')
        where = T('in ', 'in ') + (_STATE_NAMES[state][0 if german else 1] if state else _LANDS[land][1 if german else 2] if land in _LANDS else T('Germany', 'Deutschland'))
        if school:
            if land == 'DE' and not state:
                return {'answer': T('School holidays differ in every federal state. Ask for example: "When are the autumn holidays in Hesse?" Or tell me your place once: "My place is …".', 'Die Schulferien sind in jedem Bundesland anders. Frag zum Beispiel: „Wann sind Herbstferien in Hessen?“ Oder nenne mir einmal deinen Ort: „Mein Ort ist …“.')}
            asked = [dt.date.fromisoformat(d) for d in job['days']]
            if asked:
                hit = next((r for r in rows if r[0] <= asked[-1] and r[1] >= asked[0]), None)
                day = time.day_word(asked[0], today, german) if len(asked) == 1 else T('In these days', 'In diesen Tagen')
                return {'answer': T('%s: yes, %s %s (%s).', '%s: ja, %s %s (%s).') % (day, hit[2], where, _from_to(hit[0], hit[1], german)) if hit else T('%s there are no school holidays %s.', '%s sind keine Schulferien %s.') % (day, where), 'source': source}
            name = _plain(job['name'])
            fit = [r for r in rows if r[1] >= today and (not name or _plain(r[2]).startswith(name) or _ENGLISH_BREAK.get(_plain(r[2]).split(' ')[0], '-') == job['name'])]
            fit = fit if name else fit[:4]
            if not fit:
                return {'answer': T('The service has no such school holidays %s.', 'Der Dienst kennt solche Schulferien %s nicht.') % where, 'source': source}
            left = (fit[0][0] - today).days
            say = T('%s %s: %s', '%s %s: %s') % (fit[0][2], where, _from_to(fit[0][0], fit[0][1], german)) + (T(' (in %d days)', ' (in %d Tagen)') % left if left > 1 else T(' (right now)', ' (gerade jetzt)') if left <= 0 else '')
            return {'answer': say + '.' + ('\n' + T('After that: ', 'Danach: ') + '; '.join(r[2] + ' ' + _from_to(r[0], r[1], german) for r in fit[1:4]) + '.' if len(fit) > 1 else ''), 'source': source}
        public = [r for r in rows if r[5] in (None, 'Public') and (r[3] or state)]
        some = [r for r in rows if r[5] in (None, 'Public') and not r[3] and not state]
        if not public:
            return {'answer': T('The service has no holidays for that.', 'Der Dienst hat dafür keine Feiertage.'), 'source': source}
        asked = [dt.date.fromisoformat(d) for d in job['days']]
        if asked:
            out = []
            for day in asked[:7]:
                hit, only = [r for r in public if r[0] <= day <= r[1]], [r for r in some if r[0] <= day <= r[1]]
                if hit or not job['week']:
                    word = time.day_word(day, today, german) if german else time.day_word(day, today, german).replace('On ', '')
                    out.append(T('Yes. %s is a public holiday %s: %s.', 'Ja. %s ist ein Feiertag %s: %s.') % (word, where, hit[0][2]) if hit else T('%s is a public holiday only in some states: %s (%s).', '%s ist nur in manchen Bundesländern ein Feiertag: %s (%s).') % (word, only[0][2], ', '.join(_STATE_NAMES[c][0 if german else 1] for c in only[0][4] if c in _STATE_NAMES)) if only else
                               T('No, %s is not a public holiday %s.', 'Nein, %s ist kein Feiertag %s.') % (word[0].lower() + word[1:] if german or not word.split(',')[0].endswith('day') or word.startswith('The') else word, where))
            following = next((r for r in public if r[0] > asked[-1]), None)
            text = '\n'.join(out) or T('No public holiday then %s.', 'Dann ist kein Feiertag %s.') % where
            return {'answer': text + (' ' + (T('The next one in the whole country is %s on %s.', 'Der nächste im ganzen Land ist %s am %s.') if some and not state else T('The next one is %s on %s.', 'Der nächste ist %s am %s.')) % (following[2], time.long_day(following[0], german, following[0].year != today.year)) if following and not any(r for d in asked for r in public if r[0] <= d <= r[1]) else ''), 'source': source}
        coming = [r for r in public if r[0] >= (today if not job['year'] or job['year'] == today.year else first)]
        if job['list']:
            lines = ['• %s: %s' % (time.long_day(r[0], german, not job['year']), r[2]) for r in (coming if not job['year'] else public)[:20 if job['year'] else 8]]
            more = '\n' + T('Some states have further ones. Name your state, or tell me your place once: "My place is …".', 'Manche Bundesländer haben weitere. Nenne dein Bundesland oder einmal deinen Ort: „Mein Ort ist …“.') if land == 'DE' and not state else ''
            return {'answer': T('Public holidays ', 'Feiertage ') + where + (' %d' % job['year'] if job['year'] else '') + ':\n' + '\n'.join(lines) + more, 'source': source}
        if not coming:
            return None
        r, left = coming[0], (coming[0][0] - today).days
        count = T('today', 'heute') if left == 0 else T('tomorrow', 'morgen') if left == 1 else T('in %d days', 'in %d Tagen') % left
        early = next((x for x in some if x[0] < r[0] and x[0] >= today), None)
        return {'answer': T('The next public holiday %s is %s on %s, %s.', 'Der nächste Feiertag %s ist %s am %s, %s.') % (where, r[2], time.long_day(r[0], german, True), count)
                + (' ' + T('Only in some states before that: %s on %s (%s).', 'Nur in manchen Bundesländern davor: %s am %s (%s).') % (early[2], time.long_day(early[0], german), ', '.join(_STATE_NAMES[c][0 if german else 1] for c in early[4] if c in _STATE_NAMES)) if early else ''), 'source': source}


def _from_to(a, b, german):
    if a == b:
        return time.long_day(a, german, True)
    return ('%s bis %s' if german else '%s to %s') % (time.long_day(a, german, a.year != b.year), time.long_day(b, german, True))


# ---- football --------------------------------------------------------------------------------------------------------
# api.openligadb.de: matches and tables of the German leagues and the cup, kept by volunteers. No key. Only the league, the season and the number of a club are sent.

LIGA = 'https://api.openligadb.de/'
_LEAGUES = {'bl1': ('1. Bundesliga', 'Bundesliga'), 'bl2': ('2. Bundesliga', '2nd Bundesliga'), 'bl3': ('3. Liga', '3rd League'), 'dfb': ('DFB-Pokal', 'DFB Cup')}
# Words of an owner → what the name of the club in the list contains (compared as plain small letters).
_CLUBS = [(re.compile(r'(?i)(?<!\w)(?:' + words + r')(?!\w)'), name) for words, name in (
    (r'(?:fc )?bayern(?: münchen| munich)?|fcb', 'bayern'), (r'bvb|borussia dortmund|dortmund', 'dortmund'), (r'(?:bayer )?leverkusen|bayer 04|werkself', 'leverkusen'), (r'rb leipzig|rbl|leipzig', 'leipzig'), (r'(?:borussia )?(?:mönchen)?gladbach|moenchengladbach', 'gladbach'), (r'vfb(?: stuttgart)?|stuttgart', 'stuttgart'),
    (r'eintracht(?: frankfurt)?|frankfurt|sge', 'frankfurt'), (r'(?:sc )?freiburg|scf', 'freiburg'), (r'(?:tsg )?hoffenheim', 'hoffenheim'), (r'(?:vfl )?wolfsburg', 'wolfsburg'), (r'mainz(?: 05)?', 'mainz'), (r'(?:fc )?augsburg|fca', 'augsburg'), (r'union(?: berlin)?|eisern union', 'union berlin'), (r'hertha(?: bsc)?', 'hertha'),
    (r'(?:vfl )?bochum', 'bochum'), (r'(?:fc )?st\.? ?pauli|pauli', 'pauli'), (r'heidenheim', 'heidenheim'), (r'(?:holstein )?kiel', 'kiel'), (r'hsv|hamburger sv|hamburg', 'hamburger sv'), (r'(?:1\. ?)?(?:fc )?(?:köln|koeln|cologne)|effzeh', 'fc koln'), (r'(?:fc )?schalke(?: 04)?|s04', 'schalke'), (r'werder(?: bremen)?|bremen', 'bremen'),
    (r'hannover(?: 96)?', 'hannover'), (r'fortuna(?: düsseldorf)?|düsseldorf', 'dusseldorf'), (r'(?:1\. ?fc )?nürnberg|fcn', 'nurnberg'), (r'(?:1\. ?fc )?(?:kaisers)?lautern|fck', 'kaiserslautern'), (r'ksc|karlsruher sc|karlsruhe', 'karlsruher'), (r'(?:sv )?darmstadt(?: 98)?', 'darmstadt'), (r'(?:sc )?paderborn', 'paderborn'),
    (r'(?:greuther )?fürth', 'furth'), (r'(?:eintracht )?braunschweig', 'braunschweig'), (r'arminia(?: bielefeld)?|bielefeld', 'bielefeld'), (r'dynamo(?: dresden)?|dresden', 'dresden'), (r'elversberg', 'elversberg'), (r'(?:1\. ?fc )?magdeburg', 'magdeburg'), (r'(?:preußen )?münster', 'munster'), (r'1860(?: münchen)?|die löwen', '1860'),
    (r'hansa(?: rostock)?|rostock', 'rostock'), (r'saarbrücken', 'saarbrucken'), (r'msv(?: duisburg)?|duisburg', 'duisburg'), (r'rot-?weiss essen|rot-weiß essen|rwe|essen', 'essen'), (r'alemannia(?: aachen)?|aachen', 'aachen'), (r'(?:vfl )?osnabrück', 'osnabruck'), (r'(?:energie )?cottbus', 'cottbus'), (r'ingolstadt', 'ingolstadt'),
    (r'(?:jahn )?regensburg', 'regensburg'), (r'(?:ssv )?ulm', 'ulm'), (r'waldhof(?: mannheim)?|mannheim', 'mannheim'), (r'wehen(?: wiesbaden)?|wiesbaden', 'wiesbaden'), (r'(?:sc )?verl', 'verl'), (r'viktoria köln', 'viktoria koln'), (r'(?:erzgebirge )?aue', 'erzgebirge aue'), (r'unterhaching', 'unterhaching'), (r'schweinfurt', 'schweinfurt'), (r'havelse', 'havelse'))]
_BALL = r"(?:fuß|fuss)ball\w*|football|soccer|bundesliga\w*|\w*liga|dfb\W?pokal\w*|pokal|dfb|cup"
_PLAY = r"\w*ligaspiele?|fußballspiele?|\w*pokalspiele?|wie steht(?:'s| es)?|spielt|spielen|spiel|spiele|gespielt|gewonnen|verloren|unentschieden|ergebnis\w*|spielstand|zwischenstand|anstoß|anpfiff|spieltag\w*|tabelle\w*|tabellenplatz|tabellenführer|tabellenstand|punkte|gegner|play|plays|playing|played|match|matches|game|games|win|won|lose|lost|score|scores|scored|result|results|kick-?off|fixtures?|table|standings|opponent"


class Football:
    @staticmethod
    def wanted(text, now, german):
        if _CODE.search(text) or len(text) > 160 or re.search(r"(?i)(?<!\w)(?:schach|chess|tennis|handball|basketball|eishockey|hockey|playstation|fifa \d|konsole|gegründet|founded|geschichte|history|stadion|stadium|trainer|coach|spieler von|wer ist(?! .{0,20}(?:tabellenf|erster))|who is(?! .{0,20}(?:first|leading|top))|rekord\w*|record|jemals|ever|meister wurde|deutscher meister|champions league|europa league|weltmeister\w*|world cup|frauen\w*|women\w*)(?!\w)", text):
            return None
        when = time.when(text, now)
        season = now.year if now.month >= 7 else now.year - 1
        if any(int(y) < season for y in re.findall(r'(?<!\d)((?:19|20)\d\d)(?!\d)', text)):
            return None
        ball, play = re.search(r'(?i)(?<!\w)(?:' + _BALL + r')(?!\w)', text), re.search(r'(?i)(?<!\w)(?:' + _PLAY + r')(?!\w)', text)
        clubs = []
        for rule, name in _CLUBS:
            m = rule.search(text)
            if m and name not in clubs:
                clubs.append(name)
        if 'viktoria koln' in clubs and 'fc koln' in clubs:
            clubs.remove('fc koln')
        league = 'dfb' if re.search(r'(?i)pokal|dfb|(?<!\w)cup(?!\w)', text) else 'bl2' if re.search(r'(?i)(?<!\w)(?:2\.?|zweite[nr]?|2nd|second)\s+(?:bundes)?(?:liga|league|bundesliga)', text) else 'bl3' if re.search(r'(?i)(?<!\w)(?:3\.?|dritte[nr]?|3rd|third)\s+(?:liga|league)', text) else 'bl1'
        job = {'season': season, 'league': league, 'club': clubs[0] if clubs else '', 'other': clubs[1] if len(clubs) > 1 else '', 'days': [str(d) for d in when.days]}
        table = re.search(r'(?i)(?<!\w)(?:\w*tabelle\w*|tabellenplatz|tabellenführer|tabellenstand|table|standings|(?:auf )?welche[mnr]? platz|platz eins|which place|what place|erster|führt|führen|leads?|leading|leader|top of)(?!\w)', text)
        if clubs:
            if table and (ball or re.search(r'(?i)tabelle|standings|table|platz', text)):
                return {**job, 'what': 'place'}
            strong = re.search(r"(?i)(?<!\w)(?:spielt|spielen|spiel (?:heute|gegen|von)|gespielt|gewonnen|verloren|spielstand|zwischenstand|play|plays|playing|played|win|won|lose|lost|score|match|game|(?:nächste[rs]?|letzte[rs]?) (?:spiel|gegner)|next (?:match|game|opponent)|last (?:match|game)|ergebnis|result|ausgegangen|geendet|ended|anstoß|anpfiff|kick-?off|steht (?:es|'s)|stehts)(?!\w)", text)
            if not strong or not (ball or play) or re.search(r'(?i)(?<!\w)(?:theater|kino|konzert|orchester|film|musik|band|instrument|lied|piano|klavier)(?!\w)', text):
                return None
            last = re.search(r"(?i)(?<!\w)(?:gespielt|gewonnen|verloren|letzte[rs]?|ergebnis|ausgegangen|geendet|ended|played|won|lost|did|last|result|score|spielstand|zwischenstand|steht)(?!\w)", text)
            if last and when.days and when.days[0] > now.date():               # "Wie hat der HSV am Wochenende gespielt?" means the one that is over
                job['days'] = []
            return {**job, 'what': 'last' if last and not re.search(r'(?i)(?<!\w)(?:nächste[rs]?|next|wann spielt|when)(?!\w)', text) else 'next'}
        if not ball or not re.search(r'(?i)bundesliga|liga|pokal|dfb|fußball|football|soccer|cup', text):
            return None
        if re.search(r"(?i)(?<!\w)(?:(?:mein\w{0,2}|my|unser\w{0,2}|our) (?!(?:lieblings)?(?:verein|club|team))\w+ (?:\w+ )?(?:plays?|played|spielt\w{0,2}|spielen)|(?:i|we) (?:play|like|love)|ich (?:spiele|mag|liebe)|wir spielen|spiele ich)(?!\w)", text):
            return None                                                     # somebody they know plays, not the league
        if table and league != 'dfb' and not re.search(r'(?i)(?<!\w)(?:führt zu|einführ\w*|top of my)(?!\w)', text):
            return {**job, 'what': 'table'}
        if play and re.search(r"(?i)(?<!\w)(?:spieltag\w*|ergebnis\w*|\w*ligaspiele?|\w*pokalspiele?|fußballspiele?|spiele|spielt|spielen|gespielt|results?|scores?|matches|games|fixtures?|playing|plays?|spielstand|zwischenstand)(?!\w)", text) and not re.search(r'(?i)(?<!\w)(?:wie (?:viele|lange)|how (?:many|long)|warum|why|regel\w*|rules?)(?!\w)', text):
            return {**job, 'what': 'round', 'results': bool(re.search(r'(?i)(?<!\w)(?:ergebnis\w*|results?|scores?|gespielt|played)(?!\w)', text)) and not when.days}
        return None

    @staticmethod
    def step(job, got, now, german):
        T, today, season = (lambda en, de: de if german else en), now.date(), job['season']
        source = ('OpenLigaDB', 'https://www.openligadb.de/')
        league = lambda key: _LEAGUES[key][0 if german else 1]
        if job['what'] == 'table':
            if 'table' not in got:
                return {'requests': [ask('table', '%sgetbltable/%s/%d' % (LIGA, job['league'], season), 300)]}
            rows = _table(got['table'])
            if not rows:
                return None
            lines = ['%d. %s · %d %s · %d:%d' % (i, r['name'], r['points'], T('pts', 'P.'), r['for'], r['against']) for i, r in enumerate(rows, 1)]
            games = max(r['games'] for r in rows)
            return {'answer': T('%s, table after %d matches:', '%s, Tabelle nach %d Spielen:') % (league(job['league']), games) + '\n' + '\n'.join(lines), 'source': source}
        if job['what'] == 'round':
            if 'round' not in got:
                return {'requests': [ask('round', LIGA + 'getmatchdata/' + job['league'] + ('/%d' % season if job['league'] == 'dfb' else ''), 60)]}
            games = _games(got['round'])
            asked = {dt.date.fromisoformat(d) for d in job['days']}
            if asked:
                some = [g for g in games if g['at'].date() in asked]
                if not some:
                    following = next((g for g in games if g['at'].date() > max(asked)), None)
                    return {'answer': T('No match then in the %s.', 'Dann ist kein Spiel in der %s.' if job['league'] != 'dfb' else 'Dann ist kein Spiel im %s.') % league(job['league']) + (' ' + T('The next one: ', 'Das nächste: ') + _line(following, now, german) if following else ''), 'source': source} if games else None
            else:
                near = min((g['round'] for g in games if g['round'] and not _over(g, now)), key=lambda r: min(g['at'] for g in games if g['round'] == r), default=None) if job['league'] == 'dfb' else None
                some = [g for g in games if near is None or g['round'] == near]
                if job['league'] == 'dfb' and near is None and games:
                    some = [g for g in games if g['round'] == games[-1]['round']]
            if job.get('results') and some and not any(_over(g, now) or _live(g, now) for g in some) and type(some[0]['round']) is int and some[0]['round'] > 1:
                if 'before' not in got:                                          # results are asked, but this matchday has not begun: the one before
                    return {'requests': [ask('before', '%sgetmatchdata/%s/%d/%d' % (LIGA, job['league'], season, some[0]['round'] - 1), 600)]}
                some = _games(got['before']) or some
            if not some:
                return {'answer': T('The service has no matches for that.', 'Der Dienst hat dafür keine Spiele.'), 'source': source} if isinstance(got['round'], list) else None
            name = _group(some[0]['group'], german) if len({g['group'] for g in some}) == 1 else ''
            return {'answer': league(job['league']) + (', ' + name if name else '') + ':\n' + '\n'.join('• ' + _line(g, now, german, False) for g in some[:20]), 'source': source, 'at': now if any(_live(g, now) for g in some) else None}
        if 'teams1' not in got:                                                 # which number has the club, and in which league does it play
            return {'requests': [ask('teams%d' % i, '%sgetavailableteams/bl%d/%d' % (LIGA, i, season), 86400) for i in (1, 2, 3)]}
        club, where = None, ''
        for i in (1, 2, 3):
            for t in got.get('teams%d' % i) or [] if isinstance(got.get('teams%d' % i), list) else []:
                if isinstance(t, dict) and type(t.get('teamId')) is int and _is(job['club'], time.text(t.get('teamName'))) and club is None:
                    club, where = (t['teamId'], time.text(t['teamName'], 60)), 'bl%d' % i
        if club is None:
            if not any(isinstance(got.get('teams%d' % i), list) and got['teams%d' % i] for i in (1, 2, 3)):
                return None
            return {'answer': T('I do not find this club in the first three German leagues of this season.', 'Diesen Verein finde ich in dieser Saison nicht in den ersten drei deutschen Ligen.'), 'source': source}
        if job['what'] == 'place':
            if 'table' not in got:
                return {'requests': [ask('table', '%sgetbltable/%s/%d' % (LIGA, where, season), 300)]}
            rows = _table(got['table'])
            i = next((i for i, r in enumerate(rows) if r['id'] == club[0]), None)
            if i is None:
                return None
            r = rows[i]
            text = T('%s is in place %d of the %s: %d points from %d matches, %d:%d goals.', '%s steht in der %s auf Platz %d: %d Punkte aus %d Spielen, %d:%d Tore.') % ((r['name'], i + 1, league(where), r['points'], r['games'], r['for'], r['against']) if not german else (r['name'], league(where), i + 1, r['points'], r['games'], r['for'], r['against']))
            if i:
                text += ' ' + T('First is %s with %d points.', 'Erster ist %s mit %d Punkten.') % (rows[0]['name'], rows[0]['points'])
            elif len(rows) > 1:
                text += ' ' + T('Second is %s with %d points.', 'Zweiter ist %s mit %d Punkten.') % (rows[1]['name'], rows[1]['points'])
            return {'answer': text, 'source': source}
        if 'games' not in got:
            return {'requests': [ask('games', '%sgetmatchesbyteamid/%d/8/10' % (LIGA, club[0]), 60)]}
        games = [g for g in _games(got['games']) if club[0] in (g['id1'], g['id2']) and not re.search(r'(?i)frauen|women|u\d\d|ii\b|jugend|junioren', g['name1'] + ' ' + g['name2'] + ' ' + g['league'])]
        if job['other']:
            both = [g for g in games if _is(job['other'], g['name1']) or _is(job['other'], g['name2'])]
            games = both or games
        asked = {dt.date.fromisoformat(d) for d in job['days']}
        some = [g for g in games if g['at'].date() in asked]
        live = [g for g in games if _live(g, now)]
        before, after = [g for g in games if _over(g, now)], [g for g in games if not _over(g, now) and not _live(g, now)]
        if asked and not some and not live:
            text = T('No, %s has no match %s.', 'Nein, %s hat %s kein Spiel.') % (club[1], time.day_word(min(asked), today, german, False))
            return {'answer': text + (' ' + T('The next one: ', 'Das nächste: ') + _line(after[0], now, german) + '.' if after else ''), 'source': source}
        out = [T('Right now: ', 'Gerade läuft: ') + _line(g, now, german) for g in live] + [_line(g, now, german) for g in some if g not in live]
        if not out and job['what'] == 'last' and before:
            out.append(T('The last match: ', 'Das letzte Spiel: ') + _line(before[-1], now, german))
        if (not out or not asked and not live) and after:
            out.append(T('The next match: ', 'Das nächste Spiel: ') + _line(after[0], now, german))
        if job['what'] == 'next' and not asked and before and not live:
            out.append(T('The last match: ', 'Das letzte Spiel: ') + _line(before[-1], now, german))
        if not out:
            return {'answer': T('The service has no match of %s in the coming weeks.', 'Der Dienst kennt in den nächsten Wochen kein Spiel von %s.') % club[1], 'source': source} if games or isinstance(got['games'], list) else None
        return {'answer': '\n'.join(x + ('' if x.endswith('.') else '.') for x in out), 'source': source, 'at': now if live else None}


def _is(word, name):
    return re.search(r'(?<![a-z0-9])' + re.escape(word), _plain(name)) is not None


def _table(data):
    rows = []
    for r in data[:40] if isinstance(data, list) else []:
        if isinstance(r, dict) and time.text(r.get('teamName')) and all(type(r.get(k)) is int for k in ('points', 'goals', 'opponentGoals', 'matches')):
            rows.append({'id': r.get('teamInfoId'), 'name': time.text(r['teamName'], 60), 'points': r['points'], 'for': r['goals'], 'against': r['opponentGoals'], 'games': r['matches']})
    return rows


def _games(data):
    """The matches in their order; the same match that stands in two lists of the service counts once."""
    out = {}
    for m in data[:2000] if isinstance(data, list) else []:
        try:
            at = dt.datetime.fromisoformat(str(m['matchDateTime'])[:19])
            utc = dt.datetime.fromisoformat(str(m.get('matchDateTimeUTC') or m['matchDateTime'])[:19])
            one, two = m['team1'], m['team2']
            names = time.text(one['teamName'], 60), time.text(two['teamName'], 60)
        except (KeyError, TypeError, ValueError):
            continue
        if not all(names):
            continue
        final, half, how, last = None, None, '', -1
        for r in _list(m.get('matchResults')):
            if isinstance(r, dict) and type(r.get('pointsTeam1')) is int and type(r.get('pointsTeam2')) is int:
                score, order = (r['pointsTeam1'], r['pointsTeam2']), r.get('resultOrderID') if type(r.get('resultOrderID')) is int else 0
                if r.get('resultTypeID') == 1:
                    half = score
                elif order > last:                                               # in the cup, extra time and penalties stand behind the result after 90 minutes
                    final, last = score, order
                    how = 'penalties' if re.search(r'(?i)elf|penalt|n\. ?e', str(r.get('resultName'))) else 'extra' if re.search(r'(?i)verl|extra|n\. ?v', str(r.get('resultName'))) else ''
        goals = [(g['scoreTeam1'], g['scoreTeam2'], time.text(g.get('goalGetterName'), 40), g.get('matchMinute')) for g in _list(m.get('goals')) if isinstance(g, dict) and type(g.get('scoreTeam1')) is int and type(g.get('scoreTeam2')) is int]
        group = m.get('group') if isinstance(m.get('group'), dict) else {}
        row = {'at': at, 'utc': utc, 'id1': one.get('teamId'), 'id2': two.get('teamId'), 'name1': names[0], 'name2': names[1], 'done': m.get('matchIsFinished') is True, 'final': final, 'half': half, 'how': how, 'goals': goals,
               'league': time.text(m.get('leagueName')), 'short': time.text(m.get('leagueShortcut')), 'group': time.text(group.get('groupName'), 40), 'round': group.get('groupOrderID') if type(group.get('groupOrderID')) is int else 0}
        key = at.date(), names
        old = out.get(key)
        if old is None or (bool(row['final']), row['short'] in _LEAGUES) > (bool(old['final']), old['short'] in _LEAGUES):
            out[key] = row
    return sorted(out.values(), key=lambda g: (g['at'], g['name1']))


def _utc(now):
    """The phone's own time as universal time; without a time zone it is taken as it is."""
    return now.astimezone(dt.timezone.utc).replace(tzinfo=None)


def _over(g, now):
    return g['done'] or g['utc'] < _utc(now) - dt.timedelta(hours=4)


def _live(g, now):
    return not _over(g, now) and g['utc'] <= _utc(now)


def _group(name, german):
    """"7. Spieltag" → "matchday 7"."""
    if german:
        return name
    m = re.fullmatch(r'(\d+)\. (Spieltag|Runde)', name)
    return ('matchday ' if m[2] == 'Spieltag' else 'round ') + m[1] if m else {'Achtelfinale': 'round of 16', 'Viertelfinale': 'quarter-finals', 'Halbfinale': 'semi-finals', 'Finale': 'final'}.get(name, name)


def _line(g, now, german, full=True):
    """One match in one line: running, played or coming. full: with the name of the league."""
    T, league = (lambda en, de: de if german else en), (_LEAGUES.get(g['short'], ('', ''))[0 if german else 1] or re.sub(r'\s*\d{4}(?:/\d{2,4})?$', '', g['league'])) if full else ''
    pair = g['name1'] + ' – ' + g['name2']
    if _live(g, now):
        score = g['goals'][-1][:2] if g['goals'] else g['final']
        return pair + (' %d:%d' % score if score else '') + T(', running since %s', ', läuft seit %s') % time.clock(g['at'], german) + (' (' + '; '.join('%d:%d %s' % (x, y, who) + (' %s\'' % minute if type(minute) is int else '') for x, y, who, minute in g['goals'][-4:]) + ')' if g['goals'] else '' if score else T(', no goal entered yet', ', noch kein Tor eingetragen'))
    day = time.day_word(g['at'].date(), now.date(), german, False)
    if _over(g, now):
        if not g['final']:
            return pair + ', ' + day + T(', the result is not in the service yet', ', das Ergebnis steht noch nicht im Dienst')
        how = {'penalties': T(' after penalties', ' nach Elfmeterschießen'), 'extra': T(' after extra time', ' nach Verlängerung')}.get(g['how'], '')
        return '%s %d:%d' % (pair, *g['final']) + how + (T(' (half-time %d:%d)', ' (Halbzeit %d:%d)') % g['half'] if g['half'] else '') + ', ' + day + (' (' + league + ')' if league else '')
    return pair + ', ' + day + T(' at ', ' um ') + time.clock(g['at'], german) + (' (' + ', '.join(x for x in (league, _group(g['group'], german)) if x) + ')' if league else '')


# ---- news ------------------------------------------------------------------------------------------------------------
# The public news feeds of tagesschau, Deutsche Welle, BBC and heise. Nothing is sent but the address of the feed; a topic is looked for here, on the phone.

_FEEDS = {
    'de': (('tagesschau', 'https://www.tagesschau.de/index~rss2.xml'), ('Deutsche Welle', 'https://rss.dw.com/xml/rss-de-all')),
    'en': (('BBC News', 'https://feeds.bbci.co.uk/news/rss.xml'), ('Deutsche Welle', 'https://rss.dw.com/xml/rss-en-all')),
    'tech-de': (('heise online', 'https://www.heise.de/rss/heise-atom.xml'),), 'tech-en': (('BBC News', 'https://feeds.bbci.co.uk/news/technology/rss.xml'),),
    'business-de': (('tagesschau', 'https://www.tagesschau.de/wirtschaft/index~rss2.xml'),), 'business-en': (('BBC News', 'https://feeds.bbci.co.uk/news/business/rss.xml'),),
    'world-de': (('tagesschau', 'https://www.tagesschau.de/ausland/index~rss2.xml'),), 'world-en': (('BBC News', 'https://feeds.bbci.co.uk/news/world/rss.xml'),),
    'science-de': (('tagesschau', 'https://www.tagesschau.de/wissen/index~rss2.xml'),), 'science-en': (('BBC News', 'https://feeds.bbci.co.uk/news/science_and_environment/rss.xml'),),
}
_NEWS = r"(?:welt|wirtschafts?|technik|tech|auslands|wissenschafts|tages|haupt|kurz|finanz|computer|it)?-?nachrichten|schlagzeilen?|neuigkeiten|tagesschau|news|headlines?|was (?:ist|gibt es|gibt's|gibts) (?:heute )?(?:neues )?(?:in der welt|auf der welt)(?: neues)?|was ist (?:heute )?(?:in der welt )?(?:passiert|los in der welt)|what(?:'s| is) (?:happening|going on|new) in the world|what happened (?:in the world )?today"
_TOPICS = (('tech', r'technik|tech|technologie|technology|computer|it|digital\w*|heise|ki|ai'), ('business', r'wirtschaft\w*|börse\w*|business|economy|finanz\w*|financial'), ('world', r'ausland\w*|international\w*|world|welt'), ('science', r'wissenschaft\w*|wissens?|science|forschung|umwelt'))
_FILL = re.compile(r"(?i)(?<!\w)(?:" + _NEWS + r"|was|gibt|gibt's|gibts|es|sind|die|der|das|den|dem|neue|neuen|neues|neueste[nrs]?|aktuelle[nrs]?|wichtigste[nrs]?|letzte[nrs]?|heutige[nrs]?|zeig\w*|sag\w*|lies|lese|nenn\w*|gib|mir|uns|bitte|mal|vor|in|im|aus|von|zu|zum|zur|über|ueber|um|auf|what|what's|whats|is|are|the|latest|current|today|today's|top|show|tell|give|read|me|please|about|on|from|for|of|any|some|new|there|do|you|have|kannst|du|hast|ich|will|wissen|möchte|und|and|gen|hey|hallo|hi|a|an|ein|eine|passiert|los|happened|happening|going|world|welt|geschehen|ereignisse|läuft|kommt|deutsch\w*|englisch\w*|german|english|politik|politics|political|vorlesen|alle|all)(?!\w)")


class News:
    @staticmethod
    def wanted(text, now, german):
        if not re.search(r'(?i)(?<!\w)(?:' + _NEWS + r')(?!\w)', text) or _CODE.search(text) or len(text) > 160:
            return None
        if re.search(r"(?i)(?<!\w)(?:good news|bad news|fake news|gute nachrichten?|schlechte nachrichten?|sprachnachricht\w*|nachrichten? (?:an|schreiben|senden|schicken|von mir)|meine nachrichten|my messages|whatsapp\w*|push|was sind nachrichten|newsletter|ich habe|i have|i've|gegründet|founded|geschichte der|history of)(?!\w)", text):
            return None
        when = time.when(text, now)
        if when.days and when.days[0] < now.date() - dt.timedelta(days=1) or re.search(r'(?<!\d)(?:19\d\d|20[01]\d|202[0-5])(?!\d)', text):
            return None
        rest = re.sub(r'\W+', ' ', _FILL.sub(' ', when.rest)).strip()
        section = next((name for name, words in _TOPICS if re.search(r'(?i)(?<!\w)(?:' + words + r')(?!\w)', re.sub(r'(?i)(?:in|auf) der welt|in the world', ' ', when.rest)) or re.search(r'(?i)(?<!\w)(?:' + words + r')s?-?(?:nachrichten|news)', text)), '')
        for name, words in _TOPICS:
            rest = re.sub(r'(?i)(?<!\w)(?:' + words + r')(?!\w)', ' ', rest)
        topic = ' '.join(w for w in rest.split() if len(w) > 1)[:60]
        if not section and not topic and not (when.named or len(text) < 60 or re.search(r'(?i)(?<!\w)(?:neueste\w*|aktuelle\w*|latest|current|today)(?!\w)', text)):
            return None
        return {'section': section, 'topic': topic, 'german': bool(german)}

    @staticmethod
    def step(job, got, now, german):
        T = lambda en, de: de if german else en
        feeds = _FEEDS[(job['section'] + '-' if job['section'] else '') + ('de' if german else 'en')]
        if job['topic']:
            feeds = tuple(dict.fromkeys(feeds + _FEEDS['de' if german else 'en'] + _FEEDS['world-' + ('de' if german else 'en')] + _FEEDS['tech-' + ('de' if german else 'en')]))
        if not got:
            return {'requests': [ask('feed%d' % i, url, 300) for i, (_, url) in enumerate(feeds)]}
        items, seen, heard = [], set(), []
        for i, (name, _) in enumerate(feeds):
            found = feed(got.get('feed%d' % i))
            if found:
                heard.append(name)
            for x in found:
                if _plain(x['title']) not in seen:
                    seen.add(_plain(x['title']))
                    items.append({**x, 'from': name})
        if not items:
            return None
        if job['topic']:
            keys = [w for w in _plain(job['topic']).split() if len(w) > 2] or _plain(job['topic']).split()
            stems = [w[:max(4, len(w) - 2)] for w in keys]
            hits = [x for x in items if all(re.search(r'(?<![a-z0-9])' + re.escape(s), _plain(x['title'] + ' ' + x['text'])) for s in stems)]
            if not hits:
                return {'answer': T('None of the current headlines of %s speaks about “%s”.', 'Keine der aktuellen Schlagzeilen von %s spricht über „%s“.') % (' / '.join(dict.fromkeys(heard)), job['topic']), 'search': True, 'from': ' / '.join(dict.fromkeys(heard))}
            items = hits
        lead = items[:3] if not job['topic'] and len({x['from'] for x in items}) > 1 else []        # the first of a feed are its most important ones
        if lead:
            second = [x for x in items if x['from'] != items[0]['from']][:3]
            items = [x for x in items if x['from'] == items[0]['from']][:5] + second
        items = items[:8]
        head = T('News', 'Nachrichten') + (T(' about ', ' über ') + job['topic'] if job['topic'] else '') + ':'
        lines = ['• %s%s [%d]' % (x['title'], ' (' + _ago(x['at'], now, german) + ')' if x['at'] else '', i) for i, x in enumerate(items, 1)]
        return {'answer': head + '\n' + '\n'.join(lines), 'sources': [(x['from'] + ': ' + x['title'], x['url']) for x in items], 'source': (' / '.join(dict.fromkeys(x['from'] for x in items)), items[0]['url'])}


def _ago(at, now, german):
    minutes = int((_utc(now) - at).total_seconds() // 60)
    if minutes < 0:
        return 'eben' if german else 'just now'
    if minutes < 60:
        return ('vor %d Min.' if german else '%d min ago') % max(1, minutes)
    if minutes < 24 * 60:
        return ('vor %d Std.' if german else '%d h ago') % (minutes // 60)
    return ('vor %d Tagen' if german else '%d days ago') % (minutes // 1440) if minutes >= 2880 else 'gestern' if german else 'yesterday'


_MONTHS = {m: i + 1 for i, m in enumerate('jan feb mar apr may jun jul aug sep oct nov dec'.split())}


def _when(text):
    """The time of a news item as universal time: "Sat, 26 Dec 2026 14:05:00 +0100" or "2026-12-26T14:05:00+01:00"."""
    m = re.search(r'(\d{1,2}) ([A-Za-z]{3})[a-z]* (\d{4}) (\d\d):(\d\d)(?::\d\d)?\s*([+-]\d{4}|[A-Z]{1,5})?', text or '')
    try:
        if m and m[2].lower() in _MONTHS:
            at, zone = dt.datetime(int(m[3]), _MONTHS[m[2].lower()], int(m[1]), int(m[4]), int(m[5])), m[6] or ''
            shift = {'CET': 60, 'MEZ': 60, 'CEST': 120, 'MESZ': 120, 'BST': 60}.get(zone, 0) if not zone[:1] in '+-' or not zone else (1 if zone[0] == '+' else -1) * (int(zone[1:3]) * 60 + int(zone[3:5]))
            return at - dt.timedelta(minutes=shift)
        m = re.search(r'\d{4}-\d\d-\d\dT\d\d:\d\d(?::\d\d)?(?:\.\d+)?(Z|[+-]\d\d:?\d\d)?', text or '')
        if m:
            at = dt.datetime.fromisoformat(m[0][:16])
            return at - dt.timedelta(minutes=0 if m[1] in (None, 'Z') else (1 if m[1][0] == '+' else -1) * (int(m[1][1:3]) * 60 + int(m[1][-2:])))
    except ValueError:
        pass
    return None


def _clean(link):
    """A plain address: https and without the marks that count readers."""
    head, _, query = re.sub(r'^http://', 'https://', link).partition('?')
    query = '&'.join(p for p in query.split('&') if p and not re.match(r'(?:at_medium|at_campaign|maca|wt_mc|utm_\w+)=', p))
    return head + ('?' + query if query else '')


def feed(text):
    """The items of a news feed (RSS 2.0, RSS 1.0 or Atom). Read with plain searches: no XML reader, so nothing in it can be unpacked or fetched."""
    out = []
    if not isinstance(text, str):
        return out
    for m in re.finditer(r'(?s)<(item|entry)\b[^>]*>(.{1,60000}?)</\1>', text[:4 << 20]):
        def tag(*names):
            for name in names:
                x = re.search(r'(?s)<' + name + r'\b[^>]*>(.*?)</' + name + r'>', m[2])
                if x:
                    raw = re.sub(r'(?s)^\s*<!\[CDATA\[(.*?)\]\]>\s*$', r'\1', x[1])
                    return ' '.join(html.unescape(re.sub(r'<[^>]*>', ' ', html.unescape(raw))).split())
            return ''
        link = tag('link') or next((x[1] for x in re.finditer(r'<link\b[^>]*\bhref="([^"]+)"', m[2])), '')
        link = html.unescape(link).strip()
        title = tag('title')
        if title and re.fullmatch(r'https?://[^\s<>"]{4,600}', link):
            out.append({'title': title[:220], 'text': tag('description', 'summary')[:600], 'url': _clean(link), 'at': _when(tag('pubDate', 'dc:date', 'published', 'updated'))})
            if len(out) >= 80:
                break
    return out


# ---- food ------------------------------------------------------------------------------------------------------------
# world.openfoodfacts.org: a free database of food packages, written by volunteers. No key. Only the name or the number of the product is sent.

FOOD = 'https://world.openfoodfacts.org/'
_FIELDS = 'code,product_name,product_name_de,product_name_en,brands,quantity,nutriments,nutriscore_grade,nova_group,ingredients_text,ingredients_text_de,ingredients_text_en,ingredients_analysis_tags'
_FACTS = (('energy-kcal_100g', 'kcal', r'kalorien|kcal|energie|brennwert|calories|calorie|energy', 'Energie', 'energy', 'kcal'), ('sugars_100g', 'sugar', r'zucker\w*|sugar', 'Zucker', 'sugar', 'g'), ('fat_100g', 'fat', r'fett\w*|fat', 'Fett', 'fat', 'g'), ('saturated-fat_100g', 'saturated', r'gesättigte\w*|saturated', 'davon gesättigt', 'of which saturated', 'g'),
          ('carbohydrates_100g', 'carbs', r'kohlenhydrate?n?|carbs|carbohydrates?', 'Kohlenhydrate', 'carbohydrates', 'g'), ('proteins_100g', 'protein', r'eiweiß\w*|proteine?|protein', 'Eiweiß', 'protein', 'g'), ('fiber_100g', 'fiber', r'ballaststoffe?|fib(?:er|re)', 'Ballaststoffe', 'fibre', 'g'), ('salt_100g', 'salt', r'salz\w*|salt', 'Salz', 'salt', 'g'))
_MORE = r'nährwerte?|nährwertangaben|nutrition(?: facts)?|nutri-?score|zutaten|inhaltsstoffe|ingredients|allergene?|allergens?|was ist (?:alles )?(?:in|im) (?=.{2,40} drin)|vegan|barcode|strich-?code|ean'


# Kinds of a product that somebody names when they mean them.
_OTHER = re.compile(r'\b(?:zero|light|lite|diet|max|decaf|(?:sugar|zucker|sucres?|caffeine|koffein|alcohol|alkohol|alcool|fat|fett) ?(?:free|frei|arm)|(?:no|without|low|less|reduced|ohne|weniger|sans|sin|senza|zero) (?:added )?(?:sugar|zucker|sucres?|azucar|zuccheri|fat|fett|koffein|caffeine)|alkoholfrei\w*|koffeinfrei\w*|zuckerfrei\w*|entkoffeiniert\w*|fettarm\w*|zuckerreduziert\w*)\b')


def _barcode(number):
    """Is it the number of a product? The last digit of every barcode is worked out from the others."""
    return sum(int(d) * (3 if i % 2 else 1) for i, d in enumerate(reversed(number))) % 10 == 0


class Food:
    @staticmethod
    def wanted(text, now, german):
        text = re.sub(r'(?i)\b(bar|strich)[ -]code', r'\1code', text)          # the word "code" alone means a program
        if _CODE.search(text) or len(text) > 160 or re.search(r"(?i)(?<!\w)(?:rezept\w*|recipe|cook|kochen|backen|bake|verbrenn\w*|verbrauch\w*|burn|brauche ich|am tag|täglich|per day|daily|should i|sollte ich|soll ich|blutzucker|blood sugar|was (?:ist|sind) (?:zucker|kalorien|fett|eiweiß|salz)|what (?:is|are) (?:sugar|calories|fat|protein|salt)|in meinem körper|abnehmen|lose weight|diät|diet)(?!\w)", text):
            return None
        number = re.search(r'(?<!\d)(\d{8}|\d{12,14})(?!\d)', text)
        asks = [key for _, key, words, _, _, _ in _FACTS if re.search(r'(?i)(?<!\w)(?:' + words + r')(?!\w)', text)]
        more = re.search(r'(?i)(?<!\w)(?:' + _MORE + r')', text)
        named = re.search(r'(?i)strich-?code|barcode|(?<!\w)(?:ean|gtin)(?!\w)|produktnummer', text)
        if number and (named or _barcode(number[1]) and (asks or more or re.fullmatch(r'\W*\d+\W*', text) or re.search(r"(?i)produkt|product|code|nummer|number|was (?:ist|steckt) (?:in|im)|what(?:'s| is) in", text))):
            return {'code': number[1], 'name': '', 'asks': asks}
        if not asks and not more:
            return None
        found = re.search(r"(?i)(?:kalorien|kcal|energie|zucker|fett|eiweiß|protein|salz|kohlenhydrate|ballaststoffe|calories|sugar|fat|salt|carbs|carbohydrates|fib(?:er|re))\s+(?:hat|haben|hätte|sind|ist|steckt|stecken|enthält|enthalten|does|do|are|is|has|have|in|im)\s+(?:(?:denn|eigentlich|there|es)\s+)?(?:in|im|einer?|eine[mnrs]?|ein|a|an|the|there in)?\s*(.+)$|"
                          r"(?:nährwerte?|nährwertangaben|zutaten|inhaltsstoffe|allergene?|nutrition(?: facts)?|ingredients|allergens?|nutri-?score|calories|sugar|kalorien)\s+(?:von|vom|in|im|for|of|from|bei)\s+(?:the\s+|der\s+|dem\s+|einer?\s+|einem\s+)?(.+)$|was ist (?:alles )?(?:in|im) (?:der |dem |einer |einem )?(.+?) drin|(?:zutaten|inhaltsstoffe|ingredients) (?:hat|haben|sind|stecken|does|are) (?:in |im )?(?:der |dem |the )?(?!ein|an? )(.+)$|(?:ist|sind|is|are) (.+?) vegan", text)
        if not found and len(text) < 60 and not re.search(r'(?i)(?<!\w)(?:wie|was|ist|sind|hat|warum|how|what|is|are|why|does|ich|i|mein\w*|my|the|der|die|das|zu viel|weniger|mehr|less|more|ohne|without|nicht|not)(?!\w)', text):
            found = re.match(r'(?i)\W*(?:kalorien|kcal|zucker|fett|eiweiß|protein|salz|kohlenhydrate|calories|sugar|carbs|nährwerte?|nährwertangaben|zutaten|inhaltsstoffe|nutrition(?: facts)?|ingredients)\s+(\w.+)$', text) or re.match(r'(?i)\W*(\w.{1,40}?)\s+(?:kalorien|kcal|nährwerte?|calories|zutaten|ingredients|nutrition(?: facts)?)\W*$', text)      # "Kalorien Milka", "Milka Kalorien"
        if not found:
            return None
        name = next(g for g in found.groups() if g)
        name = re.sub(r"(?i)\s+(?:enthalten|drin|drinnen|hat|have|has|contain|haben|(?:pro|per|je|auf|in|auf) (?:100 ?(?:g|gramm|grams|ml)|dose|flasche|glas|portion|stück|can|bottle|glass|serving|piece|liter|litre)|bitte|please|eigentlich)\b.*$", '', name)
        name = re.sub(r'^(?:100 ?(?:g|ml|gramm) )', '', re.sub(r'[?!.,;:„“"”]+', ' ', name).strip(), flags=re.I).strip()
        name = re.sub(r'(?i)(?<=\w) (?:von|vom|by|from) (?=\w)', ' ', name)                 # "Haferdrink von Oatly": the service looks for every word
        if not 2 <= len(name) <= 60 or re.match(r'(?i)(?:mir|dir|(?:dem |the )?(?:körper|body|meer|meerwasser|sea|seawater|ocean|toten meer|dead sea|blut|blood|urin|schweiß|erde|boden|mond)$|der welt|einem tag|my |mein)', name):
            return None
        return {'code': '', 'name': name, 'asks': asks, 'inside': bool(re.search(r'(?i)zutaten|inhaltsstoffe|ingredients|(?<!\w)drin(?!\w)|vegan|allergen', text)), 'vegan': bool(re.search(r'(?i)vegan', text))}

    @staticmethod
    def closed(german):
        """Since 2026 the service often shows its search by name only to people who are signed in there. That is its right: nothing is tried around it, the number of a product stays open to everybody."""
        return ('Open Food Facts beantwortet die Suche nach einem Namen gerade nicht. Oft geht sie dort nur mit einem Konto. Nenne mir die Nummer unter dem Strichcode der Packung, dann lese ich das Produkt dort nach.' if german
                else 'Open Food Facts does not answer a search by name right now. It often keeps that search for people with an account. Give me the number under the barcode of the package, then I read the product there.')

    @staticmethod
    def step(job, got, now, german):
        T, N = (lambda en, de: de if german else en), (lambda v: time.number(v, german, 0 if v >= 20 or float(v).is_integer() else 1))
        if 'food' not in got:
            if job['code']:
                return {'requests': [ask('food', FOOD + 'api/v2/product/' + job['code'] + '?' + urllib.parse.urlencode({'fields': _FIELDS}, safe=','), 86400)]}
            return {'requests': [ask('food', FOOD + 'cgi/search.pl?' + urllib.parse.urlencode({'search_terms': job['name'], 'search_simple': 1, 'action': 'process', 'json': 1, 'page_size': 24, 'sort_by': 'unique_scans_n', 'lc': 'de' if german else 'en', 'fields': _FIELDS}, safe=','), 86400)]}
        data = got['food'] if isinstance(got['food'], dict) else {}
        rows = [data['product']] if isinstance(data.get('product'), dict) else [p for p in _list(data.get('products')) if isinstance(p, dict)]
        said = 'product' in data or 'products' in data or data.get('status') == 0 or data.get('status_verbose')
        want, best = set(_plain(job['name']).split()), None
        for i, p in enumerate(rows[:24]):
            title = _title(p, german)
            values = p.get('nutriments') if isinstance(p.get('nutriments'), dict) else {}
            facts = {key: v for field, key, *_ in _FACTS if (v := _num(values.get(field), 0, 950 if key == 'kcal' else 100)) is not None}
            own, brands = set(_plain(title).split()), set(_plain(time.text(p.get('brands'), 200)).split())
            hits = lambda have: sum(any(w == h or len(w) > 3 and (h.startswith(w) or w.startswith(h) and len(h) > 3) for h in have) for w in want)
            if not title or not job['code'] and hits(own | brands) < len(want):
                continue
            other = _OTHER.search(_plain(title + ' ' + time.text(p.get('product_name'), 200))) and not _OTHER.search(_plain(job['name']))          # "Coca-Cola" is not Coke Zero
            score = (len(facts) >= 5) * 2 + (not job['asks'] or all(k in facts for k in job['asks'])) * 2 - 0.1 * i - 0.25 * max(0, len(_plain(title).split()) - len(want)) - bool(want and not hits(own)) * 1.5 - bool(other) * 3
            if best is None or score > best[0]:
                best = score, p, title, facts
        if best is None:
            return {'answer': T('Open Food Facts has no product for “%s”.', 'Open Food Facts kennt kein Produkt zu „%s“.') % (job['code'] or job['name']), 'search': True, 'from': 'Open Food Facts'} if said else None
        _, p, title, facts = best
        source = ('Open Food Facts', FOOD + 'product/' + re.sub(r'\D', '', time.text(p.get('code')) or job['code'])[:14])
        brand = time.text(p.get('brands'), 200).split(',')[0].strip()[:40]
        name = title + (' (' + brand + ')' if brand and _plain(brand) not in _plain(title) else '')
        inside = (time.text(p.get('ingredients_text_' + ('de' if german else 'en')), 3000) or time.text(p.get('ingredients_text'), 3000)).replace('_', '')
        out, per = [], T(' per 100 ', ' je 100 ') + ('ml' if re.search(r'(?i)\d\s*(?:ml|cl|dl|l|liter|litre)\b', time.text(p.get('quantity'))) else 'g') + ': '
        if job.get('vegan'):
            tags = [str(x) for x in _list(p.get('ingredients_analysis_tags'))]
            say = T('By its ingredients it is vegan.', 'Nach seinen Zutaten ist es vegan.') if 'en:vegan' in tags else T('By its ingredients it is not vegan.', 'Nach seinen Zutaten ist es nicht vegan.') if 'en:non-vegan' in tags else T('The database cannot say whether it is vegan.', 'Ob es vegan ist, kann die Datenbank nicht sagen.')
            out.append(name + ': ' + say)
        if job['asks']:
            hits = [(row, facts[row[1]]) for row in _FACTS if row[1] in job['asks'] and row[1] in facts]
            if hits:
                out.append(name + per + ', '.join('%s %s %s' % (row[3] if german else row[4], N(v), row[5]) for row, v in hits) + '.')
                if 'sugar' in job['asks'] and facts.get('sugar', 0) >= 3:
                    out.append(T('That is about %s sugar cubes of 3 g.', 'Das sind etwa %s Stück Würfelzucker zu 3 g.') % N(round(facts['sugar'] / 3)))
            else:
                out.append(T('For %s the database does not say that.', 'Für %s steht das nicht in der Datenbank.') % name)
        elif facts and not job.get('inside'):
            out.append(name + per + ', '.join('%s %s %s' % (row[3] if german else row[4], N(facts[row[1]]), row[5]) for row in _FACTS if row[1] in facts) + '.')
        if (job.get('inside') or not job['asks'] and not facts) and inside:
            out.append((T('Ingredients: ', 'Zutaten: ') if job.get('vegan') else T('Ingredients of ', 'Zutaten von ') + name + ': ') + inside[:700] + ('…' if len(inside) > 700 else '' if inside.endswith('.') else '.'))
        elif job.get('inside') and not inside:
            out.append(T('The ingredients of %s are not in the database.', 'Die Zutaten von %s stehen nicht in der Datenbank.') % name)
        grade = time.text(p.get('nutriscore_grade')).lower()
        if grade in ('a', 'b', 'c', 'd', 'e') and not job['asks']:
            out.append('Nutri-Score: ' + grade.upper() + '.')
        return {'answer': ' '.join(out), 'source': source, 'note': T('Volunteers wrote this down from the package; what stands on your package counts.', 'Freiwillige haben das von der Packung abgeschrieben; es gilt, was auf deiner Packung steht.')}


def _title(p, german):
    return time.text(html.unescape(time.text(p.get('product_name_' + ('de' if german else 'en')), 200) or time.text(p.get('product_name'), 200)), 90)


# ---- earthquakes -----------------------------------------------------------------------------------------------------
# earthquake.usgs.gov: the public list of the United States Geological Survey. No key. Nothing is sent, except the rounded position when the owner asks about their own area.

QUAKES, NEAR = 'https://earthquake.usgs.gov/earthquakes/feed/v1.0/summary/', 'https://earthquake.usgs.gov/fdsnws/event/1/query'
# German name, English name, how the service writes it
_QUAKE_LANDS = tuple(tuple(x.split('=')) for x in (
    'Japan=Japan=Japan', 'Indonesien=Indonesia=Indonesia', 'Türkei=Turkey=Turkey|Türkiye|Turkiye', 'Griechenland=Greece=Greece', 'Italien=Italy=Italy', 'Chile=Chile=Chile', 'Peru=Peru=Peru', 'Mexiko=Mexico=Mexico', 'Philippinen=Philippines=Philippines', 'Neuseeland=New Zealand=New Zealand', 'Island=Iceland=Iceland',
    'Kalifornien=California=California|, CA', 'Taiwan=Taiwan=Taiwan', 'China=China=China|Xizang|Sichuan|Xinjiang|Yunnan', 'Iran=Iran=Iran', 'Afghanistan=Afghanistan=Afghanistan', 'Nepal=Nepal=Nepal', 'Indien=India=India', 'Pakistan=Pakistan=Pakistan', 'Portugal=Portugal=Portugal|Azores', 'Spanien=Spain=Spain', 'Kroatien=Croatia=Croatia',
    'Albanien=Albania=Albania', 'Rumänien=Romania=Romania', 'Frankreich=France=France', 'Schweiz=Switzerland=Switzerland', 'Österreich=Austria=Austria', 'Russland=Russia=Russia|Kuril|Kamchatka', 'Papua-Neuguinea=Papua New Guinea=Papua New Guinea', 'Fidschi=Fiji=Fiji', 'Tonga=Tonga=Tonga', 'Vanuatu=Vanuatu=Vanuatu', 'Ecuador=Ecuador=Ecuador',
    'Kolumbien=Colombia=Colombia', 'Marokko=Morocco=Morocco', 'Algerien=Algeria=Algeria', 'Hawaii=Hawaii=Hawaii', 'Alaska=Alaska=Alaska', 'Syrien=Syria=Syria', 'Myanmar=Myanmar=Myanmar|Burma', 'Bangladesch=Bangladesh=Bangladesh', 'Deutschland=Germany=Germany', 'Belgien=Belgium=Belgium', 'Zypern=Cyprus=Cyprus',
    'USA=USA=Alaska|California|, CA|Hawaii|Nevada|Oklahoma|Texas|Puerto Rico|Washington|Oregon|Utah|Idaho|Montana'))
_GERMANY = {'name': '', 'lat': 51.2, 'lon': 10.4}                       # the middle of the country, when the owner's place is not known


class Quakes:
    @staticmethod
    def wanted(text, now, german):
        if not re.search(r'(?i)(?<!\w)(?:erdbeben|beben|earthquakes?|quakes?|seebeben)(?!\w)', text) or _CODE.search(text) or len(text) > 170:
            return None
        when = time.when(text, now)
        if re.search(r'(?<!\d)(?:1\d{3}|20[01]\d|202[0-5])(?!\d)', text) or re.search(r"(?i)(?<!\w)(?:entsteh\w*|warum|wieso|why|what (?:is|causes)|was ist|was sind|wie (?:entsteht|entstehen|stark kann|misst)|how (?:do|are|strong can)|jemals|ever|geschichte|history|aller zeiten|of all time|stärkste[nrs]? je|verhalten|sicher|schützen|protect|safe|survive|jahrhundert|century|richterskala|scale)(?!\w)", text):
            return None
        if when.days and when.days[0] < now.date() - dt.timedelta(days=7):
            return None
        land = next((en for de, en, _ in sorted(_QUAKE_LANDS, key=lambda x: -len(x[1])) if en != 'Germany' and re.search(r'(?i)(?<!\w)(?:' + re.escape(de) + '|' + re.escape(en) + r')(?!\w)', text)), '')
        nation = bool(re.search(r'(?i)(?<!\w)(?:deutschland|germany)(?!\w)', text))
        here = nation or bool(re.search(r'(?i)(?<!\w)(?:hier|bei (?:mir|uns)|in (?:der|meiner) nähe|near me|here|near us|gespürt|felt)(?!\w)', text))
        if not (when.named or land or here or re.search(r"(?i)(?<!\w)(?:gab|gibt|aktuelle\w*|letzte[nrs]?|neueste[nrs]?|stärkste[ns]?|latest|last|recent|strongest|biggest|was there|were there|any|there been|wo|where)(?!\w)", text)):
            return None
        return {'land': land, 'here': here and not land, 'nation': nation, 'days': [str(d) for d in when.days], 'week': when.week or bool(re.search(r'(?i)(?<!\w)(?:letzte[nr]?|diese|vergangene[nr]?|last|this|past) (?:woche|week|7 days|sieben tage)(?!\w)', text)), 'most': bool(re.search(r'(?i)(?<!\w)(?:stärkste[ns]?|schwerste[ns]?|größte[ns]?|strongest|biggest|largest)(?!\w)', text))}

    @staticmethod
    def step(job, got, now, german, home=None):
        T, N, today = (lambda en, de: de if german else en), (lambda v, d=1: time.number(v, german, d)), now.date()
        near = (home if home and not job['nation'] else _GERMANY) if job['here'] else None
        if 'quakes' not in got:
            if near:
                query = {'format': 'geojson', 'latitude': '%.1f' % near['lat'], 'longitude': '%.1f' % near['lon'], 'maxradiuskm': 400 if near['name'] else 500, 'starttime': str(today - dt.timedelta(days=30)), 'orderby': 'time', 'limit': 50}
                return {'requests': [ask('quakes', NEAR + '?' + urllib.parse.urlencode(query), 300)]}
            return {'requests': [ask('quakes', QUAKES + ('2.5' if job['land'] else '4.5') + '_week.geojson', 300)]}       # a country: also the weaker ones that the service has
        data = got['quakes']
        if not isinstance(data, dict) or not isinstance(data.get('features'), list):
            return None
        rows, zone = [], _utc(now) - now.replace(tzinfo=None)
        for f in data['features'][:2000]:
            p = f.get('properties') if isinstance(f, dict) and isinstance(f.get('properties'), dict) else {}
            mag, stamp, spot = _num(p.get('mag'), -2, 10.5), _num(p.get('time'), 0, 1e14), (f.get('geometry') or {}).get('coordinates') if isinstance(f, dict) and isinstance(f.get('geometry'), dict) else None
            if mag is None or stamp is None or p.get('type') not in (None, 'earthquake'):
                continue
            at = dt.datetime(1970, 1, 1) + dt.timedelta(milliseconds=stamp) - zone
            deep = _num(spot[2], -20, 900) if isinstance(spot, list) and len(spot) > 2 else None
            rows.append({'mag': mag, 'at': at, 'place': time.text(p.get('place'), 120), 'deep': deep, 'wave': p.get('tsunami') == 1, 'url': time.text(p.get('url'), 200)})
        source = ('USGS Earthquake Hazards Program', 'https://earthquake.usgs.gov/earthquakes/map/')
        small = '' if job['land'] in ('USA', 'California', 'Hawaii', 'Alaska') else T(' USGS lists quakes outside the USA mostly from magnitude 4.5; weaker ones may be missing.', ' USGS nennt Beben außerhalb der USA meist erst ab Stärke 4,5; schwächere können fehlen.')
        if job['land']:
            rows = [r for r in rows if re.search(next(x[2] for x in _QUAKE_LANDS if x[1] == job['land']), r['place'])]
        asked = {dt.date.fromisoformat(d) for d in job['days']}
        some = [r for r in rows if r['at'].date() in asked] if asked and not job['week'] else rows
        area = (T(' within 400 km of ', ' im Umkreis von 400 km um ') + near['name'] if near['name'] else T(' in and around Germany', ' in Deutschland und ringsum')) if near else ' in ' + _land_name(job['land'], german) if job['land'] else T(' worldwide', ' weltweit')
        span = time.day_word(min(asked), today, german, False) if len(asked) == 1 and not job['week'] else T('in the last 30 days', 'in den letzten 30 Tagen') if near else T('in the last 7 days', 'in den letzten 7 Tagen')
        if not some:
            more = max(rows, key=lambda r: r['at'], default=None)
            return {'answer': ('%s ist%s kein Erdbeben verzeichnet.' % (span[0].upper() + span[1:], area) if german else 'No earthquake%s is listed %s.' % (area, span)) + (' ' + T('The last one before: ', 'Das letzte davor: ') + _quake(more, today, german) + '.' if more else '') + small, 'source': source}
        top = max(some, key=lambda r: r['mag'])
        out = [T('Strongest earthquake%s %s: ', 'Stärkstes Erdbeben%s %s: ') % (area, span) + _quake(top, today, german) + ('. ' + T('There was a tsunami message for it.', 'Dazu gab es eine Tsunami-Meldung.') if top['wave'] else '.')]
        if not job['most'] and len(some) > 1:
            latest = [r for r in sorted(some, key=lambda r: r['at'], reverse=True) if r is not top][:4]
            out += [T('The latest others:', 'Die neuesten anderen:')] + ['• ' + _quake(r, today, german) for r in latest]
        if len(some) > 6 and not near:
            out.append(T('%d quakes from magnitude 4.5 in all.', 'Insgesamt %d Beben ab Stärke 4,5.') % len(some))
        if near or job['land'] and len(some) < 3:
            out.append(small.strip())
        return {'answer': '\n'.join(x for x in out if x), 'source': (source[0], top['url'] if top['url'].startswith('https://earthquake.usgs.gov/') else source[1])}


def _land_name(name, german):
    if german:
        name = next(x[0] for x in _QUAKE_LANDS if x[1] == name)
        return {'Türkei': 'der ', 'Schweiz': 'der ', 'USA': 'den ', 'Philippinen': 'den '}.get(name, '') + name
    return {'Philippines': 'the ', 'USA': 'the '}.get(name, '') + name


def _quake(r, today, german):
    place = r['place']
    if german:                                                                  # "117 km SSE of Hachinohe, Japan" → "117 km südsüdöstlich von …"
        m = re.match(r'(\d+) km ([NESW]{1,3}) of (.+)$', place)
        if m:
            way = ''.join({'N': 'nord', 'S': 'süd', 'E': 'ost', 'W': 'west'}[c] for c in m[2]) + 'lich'
            place = '%s km %s von %s' % (m[1], re.sub(r'^nordlich$', 'nördlich', way.replace('ostlich', 'östlich')), m[3])
        head, comma, land = place.rpartition(', ')
        place = head + comma + next((de for de, en, _ in _QUAKE_LANDS if en == land), land)
    return ('Stärke ' if german else 'magnitude ') + time.number(r['mag'], german, 1) + ', ' + (place or ('Ort unbekannt' if german else 'place unknown')) + ', ' + time.day_word(r['at'].date(), today, german, False) + (' um ' if german else ' at ') + time.clock(r['at'], german) + ((' (Tiefe %s km)' if german else ' (depth %s km)') % time.number(max(0, r['deep']), german) if r['deep'] is not None else '')


KINDS = {'money': Money, 'holidays': Holidays, 'football': Football, 'food': Food, 'quakes': Quakes, 'news': News}
