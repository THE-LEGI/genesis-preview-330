"""Update 78: exact answers about units, ways, fuel, power and downloads (see native_exact)."""
import re
from fractions import Fraction

from native_exact import IS, IST, money, number, rule, show, span, span_text, write

_U = {}                 # key: (kind, size in the base unit of the kind, one and many in English, one and many in German, sign, every name)
_SIGNS = {'mm', 'cm', 'dm', 'm', 'km', 'cm²', 'm²', 'km²', 'ha', 'ml', 'cl', 'dl', 'l', 'm³', 'hl', 'mg', 'g', 'kg', 't', 'km/h', 'm/s', 'mph', 'kJ', 'kcal', 'kWh', 'Wh', 'kW', 'PS', 'hPa', 'kPa', 'bar', 'psi', 'kB', 'MB', 'GB', 'TB', 'MiB', 'GiB', 'KiB',
          'Mbit/s', 'Gbit/s', 'MB/s', 'MJ', 'µm', 'rpm', 'N', 'kN', 'Nm', 'Hz', 'kHz', 'MHz', 'GHz'}     # these are written with their sign, the others with their name


PITCH = 'football pitches'


def _unit(kind, size, en, ens, de, des, sign, other=''):
    english = {en.lower(), ens.lower(), sign.lower()} | {x for x in other.split('|') if x and not x.startswith('+')}
    _U[ens] = (kind, Fraction(size), en, ens, de, des, sign, english, {de.lower(), des.lower(), des.lower() + 'n'} | {x[1:] for x in other.split('|') if x.startswith('+')})


for _row in (                                                                          # other names; with a + the German ones
        ('m', '0.000001', 'micrometre', 'micrometres', 'Mikrometer', 'Mikrometer', 'µm', 'micrometer|micrometers|microns|micron'), ('m', '0.001', 'millimetre', 'millimetres', 'Millimeter', 'Millimeter', 'mm', 'millimeter|millimeters'), ('m', '0.01', 'centimetre', 'centimetres', 'Zentimeter', 'Zentimeter', 'cm', 'centimeter|centimeters|cms'),
        ('m', '0.1', 'decimetre', 'decimetres', 'Dezimeter', 'Dezimeter', 'dm', 'decimeter|decimeters'), ('m', 1, 'metre', 'metres', 'Meter', 'Meter', 'm', 'meter|meters'), ('m', 1000, 'kilometre', 'kilometres', 'Kilometer', 'Kilometer', 'km', 'kilometer|kilometers|kms'),
        ('m', '0.0254', 'inch', 'inches', 'Zoll', 'Zoll', 'in', '"|in.'), ('m', '0.3048', 'foot', 'feet', 'Fuß', 'Fuß', 'ft', "'|foots|ft.|feet and inches|foot and inches|+fuss|+fuß und zoll"), ('m', '0.9144', 'yard', 'yards', 'Yard', 'Yards', 'yd', 'yds'), ('m', '1609.344', 'mile', 'miles', 'Meile', 'Meilen', 'mi', ''),
        ('m', 1852, 'nautical mile', 'nautical miles', 'Seemeile', 'Seemeilen', 'nmi', '+sm'), ('m', 9460730472580800, 'light year', 'light years', 'Lichtjahr', 'Lichtjahre', 'ly', 'lightyear|lightyears|light-year|light-years'), ('m', 149597870700, 'astronomical unit', 'astronomical units', 'Astronomische Einheit', 'Astronomische Einheiten', 'au', '+ae'),
        ('m2', '0.000001', 'square millimetre', 'square millimetres', 'Quadratmillimeter', 'Quadratmillimeter', 'mm²', 'mm2|square millimeters'), ('m2', '0.0001', 'square centimetre', 'square centimetres', 'Quadratzentimeter', 'Quadratzentimeter', 'cm²', 'square centimeters|square centimeter|cm2|sq cm'),
        ('m2', 1, 'square metre', 'square metres', 'Quadratmeter', 'Quadratmeter', 'm²', 'square meter|square meters|m2|sqm|sq m|+qm'), ('m2', 1000000, 'square kilometre', 'square kilometres', 'Quadratkilometer', 'Quadratkilometer', 'km²', 'square kilometer|square kilometers|km2|sq km|+qkm'), ('m2', 10000, 'hectare', 'hectares', 'Hektar', 'Hektar', 'ha', ''),
        ('m2', 100, 'are', 'ares', 'Ar', 'Ar', 'a ', ''), ('m2', '4046.8564224', 'acre', 'acres', 'Acre', 'Acres', 'ac', '+acre|+acres'), ('m2', '0.09290304', 'square foot', 'square feet', 'Quadratfuß', 'Quadratfuß', 'sq ft', 'ft2|ft²|sqft'), ('m2', '0.00064516', 'square inch', 'square inches', 'Quadratzoll', 'Quadratzoll', 'sq in', 'in2|in²'), ('m2', '2589988.110336', 'square mile', 'square miles', 'Quadratmeile', 'Quadratmeilen', 'sq mi', 'mi2|mi²'),
        ('m2', 7140, 'football pitch', PITCH, 'Fußballfeld', 'Fußballfelder', 'pitch', 'soccer fields|soccer field|football fields|football field|+fußballfeld|+fußballfelder|+fußballfeldern'),
        ('l', '0.001', 'millilitre', 'millilitres', 'Milliliter', 'Milliliter', 'ml', 'milliliter|milliliters|ccm|cm³|cm3|cc|cubic centimetres|cubic centimeters|cubic centimetre|+kubikzentimeter'), ('l', '0.01', 'centilitre', 'centilitres', 'Zentiliter', 'Zentiliter', 'cl', 'centiliter|centiliters'), ('l', '0.1', 'decilitre', 'decilitres', 'Deziliter', 'Deziliter', 'dl', 'deciliter|deciliters'),
        ('l', 1, 'litre', 'litres', 'Liter', 'Liter', 'l', 'liter|liters|dm³|dm3|+kubikdezimeter'), ('l', 100, 'hectolitre', 'hectolitres', 'Hektoliter', 'Hektoliter', 'hl', 'hectoliter|hectoliters'), ('l', 1000, 'cubic metre', 'cubic metres', 'Kubikmeter', 'Kubikmeter', 'm³', 'cubic meter|cubic meters|m3|cbm'), ('l', '28.316846592', 'cubic foot', 'cubic feet', 'Kubikfuß', 'Kubikfuß', 'cu ft', 'ft3|ft³'),
        ('l', '0.005', 'teaspoon', 'teaspoons', 'Teelöffel', 'Teelöffel', 'tsp', '+tl'), ('l', '0.015', 'tablespoon', 'tablespoons', 'Esslöffel', 'Esslöffel', 'tbsp', '+el|+eßlöffel'), ('l', '0.2365882365', 'US cup', 'US cups', 'US-Cup', 'US-Cups', 'cup', 'cups'), ('l', '0.25', 'German Tasse', 'German Tassen', 'Tasse', 'Tassen', 'Tasse', '+tasse|+tassen'),
        ('l', '0.0295735295625', 'US fluid ounce', 'US fluid ounces', 'US-Flüssigunze', 'US-Flüssigunzen', 'fl oz', 'fluid ounce|fluid ounces|fl. oz|fl.oz|fl. oz.'), ('l', '0.473176473', 'US pint', 'US pints', 'US-Pint', 'US-Pints', 'pint', 'pints'), ('l', '0.56826125', 'British pint', 'British pints', 'britisches Pint', 'britische Pints', 'uk pint', 'uk pints|imperial pint|imperial pints'), ('l', '0.946352946', 'US quart', 'US quarts', 'US-Quart', 'US-Quarts', 'qt', 'quart|quarts'),
        ('l', '3.785411784', 'US gallon', 'US gallons', 'US-Gallone', 'US-Gallonen', 'gal', 'gallon|gallons|+gallone|+gallonen'), ('l', '4.54609', 'British gallon', 'British gallons', 'britische Gallone', 'britische Gallonen', 'uk gal', 'uk gallon|uk gallons|imperial gallon|imperial gallons'), ('l', '158.987294928', 'barrel of oil', 'barrels of oil', 'Barrel Öl', 'Barrel Öl', 'bbl', 'barrel|barrels|+fass öl'),
        ('g', '0.000001', 'microgram', 'micrograms', 'Mikrogramm', 'Mikrogramm', 'µg', 'mcg'), ('g', '0.001', 'milligram', 'milligrams', 'Milligramm', 'Milligramm', 'mg', ''), ('g', 1, 'gram', 'grams', 'Gramm', 'Gramm', 'g', 'gr|grammes|gramme'), ('g', 1000, 'kilogram', 'kilograms', 'Kilogramm', 'Kilogramm', 'kg', 'kilo|kilos|kgs|+kilo|+kilos'), ('g', 1000000, 'tonne', 'tonnes', 'Tonne', 'Tonnen', 't', 'metric tons|metric ton'),
        ('g', '907184.74', 'US ton', 'US tons', 'US-Tonne', 'US-Tonnen', 'ton', 'tons|short ton|short tons'), ('g', '28.349523125', 'ounce', 'ounces', 'Unze', 'Unzen', 'oz', 'oz.'), ('g', '453.59237', 'pound', 'pounds', 'englisches Pfund', 'englische Pfund', 'lb', 'lbs|lb.|lbs.'), ('g', '6350.29318', 'stone', 'stone', 'Stone', 'Stone', 'st', 'stones'),
        ('g', 500, 'German Pfund', 'German Pfund', 'Pfund', 'Pfund', 'Pfd', ''), ('g', 50000, 'German Zentner', 'German Zentner', 'Zentner', 'Zentner', 'Ztr', ''), ('g', '0.2', 'carat', 'carats', 'Karat', 'Karat', 'ct', ''),
        ('mps', Fraction(5, 18), 'kilometre per hour', 'kilometres per hour', 'Kilometer pro Stunde', 'Kilometer pro Stunde', 'km/h', 'kmh|kph|kilometers per hour|+stundenkilometer|+stundenkilometern|+kilometern pro stunde'), ('mps', 1, 'metre per second', 'metres per second', 'Meter pro Sekunde', 'Meter pro Sekunde', 'm/s', 'meters per second|+metern pro sekunde'),
        ('mps', '0.44704', 'mile per hour', 'miles per hour', 'Meile pro Stunde', 'Meilen pro Stunde', 'mph', 'mi/h'), ('mps', Fraction(1852, 3600), 'knot', 'knots', 'Knoten', 'Knoten', 'kn', 'kt|kts'), ('mps', '340.29', 'Mach (at sea level, 15 °C)', 'Mach (at sea level, 15 °C)', 'Mach (auf Meereshöhe, 15 °C)', 'Mach (auf Meereshöhe, 15 °C)', 'mach', ''),
        ('s', '0.001', 'millisecond', 'milliseconds', 'Millisekunde', 'Millisekunden', 'ms', ''), ('s', 1, 'second', 'seconds', 'Sekunde', 'Sekunden', 's', 'sec|secs|+sek'), ('s', 60, 'minute', 'minutes', 'Minute', 'Minuten', 'min', 'mins'), ('s', 3600, 'hour', 'hours', 'Stunde', 'Stunden', 'h', 'hr|hrs|+std'),
        ('s', 86400, 'day', 'days', 'Tag', 'Tage', 'd', ''), ('s', 604800, 'week', 'weeks', 'Woche', 'Wochen', 'wk', ''), ('s', 31536000, 'year', 'years', 'Jahr', 'Jahre', 'yr', 'yrs'),
        ('J', 1, 'joule', 'joules', 'Joule', 'Joule', 'J', ''), ('J', 1000, 'kilojoule', 'kilojoules', 'Kilojoule', 'Kilojoule', 'kJ', ''), ('J', 1000000, 'megajoule', 'megajoules', 'Megajoule', 'Megajoule', 'MJ', ''), ('J', 4184, 'kilocalorie', 'kilocalories', 'Kilokalorie', 'Kilokalorien', 'kcal', 'calories|calorie|cal|+kalorien|+kalorie'),
        ('J', 3600, 'watt hour', 'watt hours', 'Wattstunde', 'Wattstunden', 'Wh', ''), ('J', 3600000, 'kilowatt hour', 'kilowatt hours', 'Kilowattstunde', 'Kilowattstunden', 'kWh', 'kw/h|kilowatt-hours'),
        ('W', 1, 'watt', 'watts', 'Watt', 'Watt', 'W', ''), ('W', 1000, 'kilowatt', 'kilowatts', 'Kilowatt', 'Kilowatt', 'kW', ''), ('W', '735.49875', 'metric horsepower', 'metric horsepower', 'PS', 'PS', 'PS', '+pferdestärken|+pferdestärke'), ('W', '745.69987158227022', 'horsepower', 'horsepower', 'englische Pferdestärke', 'englische Pferdestärken', 'hp', 'bhp'),
        ('Pa', 1, 'pascal', 'pascals', 'Pascal', 'Pascal', 'Pa', ''), ('Pa', 100, 'hectopascal', 'hectopascals', 'Hektopascal', 'Hektopascal', 'hPa', 'mbar|millibar'), ('Pa', 1000, 'kilopascal', 'kilopascals', 'Kilopascal', 'Kilopascal', 'kPa', ''), ('Pa', 100000, 'bar', 'bars', 'Bar', 'Bar', 'bar', ''), ('Pa', '6894.757293168361', 'psi', 'psi', 'psi', 'psi', 'psi', 'pounds per square inch'), ('Pa', 101325, 'atmosphere', 'atmospheres', 'Atmosphäre', 'Atmosphären', 'atm', ''),
        ('N', 1, 'newton', 'newtons', 'Newton', 'Newton', 'N', ''), ('N', 1000, 'kilonewton', 'kilonewtons', 'Kilonewton', 'Kilonewton', 'kN', ''), ('Hz', 1, 'hertz', 'hertz', 'Hertz', 'Hertz', 'Hz', ''), ('Hz', 1000, 'kilohertz', 'kilohertz', 'Kilohertz', 'Kilohertz', 'kHz', ''), ('Hz', 10 ** 6, 'megahertz', 'megahertz', 'Megahertz', 'Megahertz', 'MHz', ''), ('Hz', 10 ** 9, 'gigahertz', 'gigahertz', 'Gigahertz', 'Gigahertz', 'GHz', ''),
        ('B', Fraction(1, 8), 'bit', 'bits', 'Bit', 'Bits', 'bit', ''), ('B', 1, 'byte', 'bytes', 'Byte', 'Bytes', 'B', ''), ('B', 1000, 'kilobyte', 'kilobytes', 'Kilobyte', 'Kilobyte', 'kB', ''), ('B', 10 ** 6, 'megabyte', 'megabytes', 'Megabyte', 'Megabyte', 'MB', 'mbs'), ('B', 10 ** 9, 'gigabyte', 'gigabytes', 'Gigabyte', 'Gigabyte', 'GB', 'gigs|gig|gbs'), ('B', 10 ** 12, 'terabyte', 'terabytes', 'Terabyte', 'Terabyte', 'TB', ''),
        ('B', 1024, 'kibibyte', 'kibibytes', 'Kibibyte', 'Kibibyte', 'KiB', ''), ('B', 1024 ** 2, 'mebibyte', 'mebibytes', 'Mebibyte', 'Mebibyte', 'MiB', ''), ('B', 1024 ** 3, 'gibibyte', 'gibibytes', 'Gibibyte', 'Gibibyte', 'GiB', ''),
        ('Bs', Fraction(10 ** 6, 8), 'megabit per second', 'megabits per second', 'Megabit pro Sekunde', 'Megabit pro Sekunde', 'Mbit/s', 'mbps|mbit|megabits|megabit|+mbit/sek'), ('Bs', Fraction(10 ** 9, 8), 'gigabit per second', 'gigabits per second', 'Gigabit pro Sekunde', 'Gigabit pro Sekunde', 'Gbit/s', 'gbps|gbit'), ('Bs', 10 ** 6, 'megabyte per second', 'megabytes per second', 'Megabyte pro Sekunde', 'Megabyte pro Sekunde', 'MB/s', '+mb/sek')):
    _unit(*_row)
_EN, _DE = {}, {}
for _k, _v in _U.items():
    for _n in _v[7]:
        _EN.setdefault(_n, _k)
    for _n in _v[8]:
        _DE.setdefault(_n, _k)


def unit(name, de):
    """The key of a unit. A question in English knows the English names only, so "1,80 m in Fuß" is answered in German."""
    s = name.strip(); return (_DE.get(s) if de else None) or _EN.get(s)


def called(key, v, de):
    u = _U[key]; return u[6] if u[6] in _SIGNS else (u[4] if abs(v) == 1 else u[5]) if de else u[2] if abs(v) == 1 else u[3]


def convert(v, a, b, de, how=True):
    """'72 miles ≈ 115.87 km (1 mile = 1.609344 km).' None when they measure different things."""
    x, y = _U[a], _U[b]
    if x[0] != y[0] or a == b:
        return None
    if (a, b, v) == ('years', 'days', 1):
        return 'Ein Jahr hat 365 Tage, ein Schaltjahr 366.' if de else 'A year has 365 days, a leap year has 366.'
    w = v * x[1] / y[1]; sign, text = show(w, de); out = '%s %s %s %s %s' % (write(v, de), called(a, v, de), sign, text, called(b, w, de))
    if PITCH in (a, b):
        out += ' (1 %s: 105 × 68 m)' % (_U[PITCH][4] if de else _U[PITCH][2])
    elif how and (x[1] >= y[1] and v != 1 or x[1] < y[1]):
        big, small = (a, b) if x[1] >= y[1] else (b, a); rate = _U[big][1] / _U[small][1]; sign, one = show(rate, de, 6); out += ' (1 %s %s %s %s)' % (called(big, 1, de), sign, one, called(small, rate, de))
    if b == 'feet' and w > 1 and w.denominator != 1:
        whole = int(w); out += ', ' + ('das sind %d Fuß %s Zoll' if de else 'that is %d ft %s in') % (whole, show((w - whole) * 12, de, 1)[1])
    if x[0] == 's' and w.denominator != 1 and w > 1 and y[1] >= 60 and 'years' not in (a, b):
        out += ', ' + ('das sind ' if de else 'that is ') + span_text(int(v * x[1]), de)
    return out + '.' + ((' Ein Jahr ist hier mit 365 Tagen gerechnet.' if de else ' A year counts 365 days here.') if 'years' in (a, b) else '')


_NEXT = {'feet': 'inches', 'metres': 'centimetres', 'hours': 'minutes', 'minutes': 'seconds', 'pounds': 'ounces', 'stone': 'pounds'}


@rule(False, r'in |to |into |as  & 0|1|2|3|4|5|6|7|8|9|a |an |half|one|two|three|four|five|six|seven|eight|nine|ten|ty|eleven|twelve|dozen|couple|hundred|thousand|million|billion|½|¼|¾|⅓|⅔|⅕|⅛ :: (?:convert |change |turn |how (?:long|far|heavy|tall|big|fast|much|many) (?:is|are) )?' + IS + r'(?P<a>{n}) ?(?P<u>{u})(?:(?:,| and)? ?(?P<a2>{n}) ?(?P<u2>{u})?)? (?:in|to|into|as|expressed in) (?P<v>{u})', r'how many :: how many (?P<v>{u})(?: (?:are there|are|is|does|do|has|have|in|make|make up|equal|fit into|go into))+(?: (?:the|(?P<a>{n})))? ?(?P<u>{u})(?:(?: and)? (?P<a2>{n}) ?(?P<u2>{u})?)?(?: have| has| contain)?')
@rule(True, r'in |zu |nach  & 0|1|2|3|4|5|6|7|8|9|ein|zwei|drei|vier|fünf|sechs|sieben|acht|neun|zehn|elf|zwölf|halb|zig|hundert|tausend|million|milliard|dutzend|½|¼|¾|⅓|⅔|⅕|⅛ :: (?:rechne |wandle |konvertiere |wie (?:lang|weit|schwer|groß|schnell) (?:ist|sind) )?' + IST + r'(?P<a>{n}) ?(?P<u>{u})(?:(?:,| und)? ?(?P<a2>{n}) ?(?P<u2>{u})?)? (?:in|zu|nach) (?P<v>{u})(?: um| umrechnen| umwandeln| umgerechnet)?', r'wie ?viel|wieviel|wie viel :: wie ?viele? (?P<v>{u})(?: (?:sind|ist|hat|haben|entsprechen|entspricht|passen in|gehen in|sind in|in|ergeben))+(?: (?:der|die|das|dem|(?P<a>{n})))? ?(?P<u>{u})(?:(?: und)? (?P<a2>{n}) ?(?P<u2>{u})?)?')
def units(m, q):
    g = m.groupdict(); v = number(g['a'], q.de) if g.get('a') else Fraction(1); a, b = unit(g['u'], q.de), unit(g['v'], q.de)
    if v is None or not a or not b or a == b:
        return None
    if g.get('a2'):
        w = number(g['a2'], q.de); second = unit(g['u2'], q.de) if g.get('u2') else _NEXT.get(a)
        if w is None or not second or _U[second][0] != _U[a][0] or _U[second][1] >= _U[a][1]:
            return None
        r = convert(v + w * _U[second][1] / _U[a][1], a, b, q.de, False); return r and '%s %s %s %s %s' % (write(v, q.de), called(a, v, q.de), write(w, q.de), called(second, w, q.de), r[re.search(r'[=≈]', r).start():])
    return convert(v, a, b, q.de)


_TEMP = {'celsius': 'c', 'c': 'c', 'fahrenheit': 'f', 'f': 'f', 'kelvin': 'k', 'k': 'k'}
_T = r'(?:(?:°|degrees?|grad|deg) ?)?(?:celsius|fahrenheit|kelvin|c|f|k)'


@rule(False, r'celsius|fahrenheit|kelvin|°|degree|deg| f | c | k |f in|c in|f to|c to|k to|k in| as  :: (?:convert |change |turn |how (?:hot|warm|cold|much) is )?' + IS + r'(?P<a>{n}) ?(?P<u>' + _T + r') (?:in|to|into|as) (?P<v>' + _T + r')')
@rule(True, r'celsius|fahrenheit|kelvin|°|grad| f | c | k |f in|c in|k in|f zu|c zu|k zu|f nach|c nach|k nach :: (?:rechne |wandle |wie (?:warm|heiß|kalt) (?:ist|sind) )?' + IST + r'(?P<a>{n}) ?(?P<u>' + _T + r') (?:in|zu|nach) (?P<v>' + _T + r')(?: um| umrechnen| umgerechnet)?')
def degrees(m, q):
    v = number(m['a'], q.de); a, b = (_TEMP[re.sub(r'^(?:°|degrees?|grad|deg) ?', '', m[k])] for k in 'uv')
    if v is None or a == b:
        return None
    c = v if a == 'c' else (v - 32) * 5 / 9 if a == 'f' else v - Fraction('273.15')
    if c < Fraction('-273.15'):
        return q.t('That does not exist: nothing is colder than −273.15 °C.', 'Das gibt es nicht: Nichts ist kälter als −273,15 °C.')
    w = c if b == 'c' else c * 9 / 5 + 32 if b == 'f' else c + Fraction('273.15'); sign, text = show(w, q.de); name = {'c': ' °C', 'f': ' °F', 'k': ' K'}; shown = write(v, q.de); how = {('f', 'c'): '(%s − 32) × 5/9', ('c', 'f'): '%s × 9/5 + 32'}.get((a, b))
    return shown + name[a] + ' ' + sign + ' ' + text + name[b] + (': ' + how % shown if how else '') + '.'


# ---------------------------------------------------------------- fuel, ways, power, downloads
_LITRES = r'(?:l|litres?|liters?|litern?)'
_KM = r'(?:km|kilomet(?:er|re)s?|kilometern?)'


@rule(False, r'mpg|gallon :: (?:convert )?' + IS + r'(?P<a>{n}) ?(?:mpg|miles per gallon) (?:in|to) (?:l|litres|liters) ?(?:/|per) ?100 ?' + _KM, r'mpg|gallon :: (?:convert )?' + IS + r'(?P<b>{n}) ?' + _LITRES + r' ?(?:/|per|on) ?100 ?' + _KM + r' (?:in|to) (?:mpg|miles per gallon)')
@rule(True, r'mpg|gallone :: (?:rechne )?' + IST + r'(?P<a>{n}) ?(?:mpg|meilen pro gallone) in (?:l|litern?) ?(?:/|pro|auf) ?100 ?' + _KM + r'(?: um)?', r'mpg|gallone :: (?:rechne )?' + IST + r'(?P<b>{n}) ?' + _LITRES + r' ?(?:/|pro|auf) ?100 ?' + _KM + r' in (?:mpg|meilen pro gallone)(?: um)?')
def mpg(m, q):
    g = m.groupdict(); v = number(g.get('a') or g.get('b'), q.de)
    if not v or v <= 0:
        return None
    w = Fraction('235.214583') / v; names = (' mpg (US)', q.t(' l/100 km', ' l/100 km')); names = names if g.get('a') else names[::-1]
    return write(v, q.de) + names[0] + ' ≈ ' + show(w, q.de)[1] + names[1] + '.'


@rule(False, r'100 & fuel|gas|petrol|diesel|consum|use|litre|liter|cost :: (?:how (?:much|many) (?:fuel|gas|petrol|diesel|litres|liters|does it cost|does the fuel cost)|what (?:does it cost|does the fuel cost|are the fuel costs))(?: (?:do i need|is needed|will i need|does a car need|to drive))*(?: for| to drive)? (?P<a>{n}) ?' + _KM + r'(?: (?:at|with|if (?:my|the) car (?:uses|needs|takes)|and))? (?P<b>{n}) ?' + _LITRES + r' ?(?:/|per|on) ?100 ?(?:' + _KM + r')?(?:,? (?:and|at|if|with)(?: (?:a price of|fuel costs|a litre costs|gas costs|petrol costs|diesel costs))? (?P<c1>{c})? ?(?P<p>{n}) ?(?P<c>{c})?(?: ?(?:/|per|a) ?' + _LITRES + r')?)?')
@rule(True, r'100 & sprit|benzin|diesel|verbrauch|liter|kostet|kosten :: (?:wie ?viel (?:sprit|benzin|diesel|liter|kostet (?:es|die fahrt|der sprit))|was kostet (?:es|die fahrt|der sprit)|wie hoch sind die (?:spritkosten|benzinkosten))(?: (?:brauche ich|braucht man|verbrauche ich|verbraucht ein auto))*(?: für| auf| bei)? (?P<a>{n}) ?' + _KM + r'(?: (?:bei|mit|wenn mein auto|und)(?: einem verbrauch von)?)? (?P<b>{n}) ?' + _LITRES + r' ?(?:/|pro|auf) ?100 ?(?:' + _KM + r')?(?:,? (?:und|bei|zu|mit)(?: einem (?:preis|spritpreis|benzinpreis) von)? (?P<p>{n}) ?(?P<c>{c})?(?: ?(?:/|pro|je|der) ?' + _LITRES + r')?)?')
def fuel(m, q):
    g = m.groupdict(); a, b = number(g['a'], q.de), number(g['b'], q.de); p = number(g['p'], q.de) if g.get('p') else None
    if None in (a, b) or a <= 0 or b <= 0:
        return None
    need = a * b / 100; sign, text = show(need, q.de); out = q.t('%s%s l: %s km × %s l ÷ 100 km.', '%s%s l: %s km × %s l ÷ 100 km.') % ('' if sign == '=' else '≈ ', text, write(a, q.de), write(b, q.de))
    return out + (q.t(' The fuel costs %s.', ' Der Sprit kostet %s.') % money(need * p, g.get('c') or g.get('c1') or '€', q.de) if p else '')


_SPEED = r'(?:km/h|kmh|kph|mph|m/s|kilomet(?:er|re)s per hour|miles per hour|stundenkilometern?|kilometern? pro stunde)'
_WAY = r'(?:km|kilomet(?:er|re)s?|miles?|m|met(?:er|re)s?|metern?|kilometern?|meilen?)'
_WHO_EN, _WHO_DE = r'(?:i|you|we|he|she|someone|a person|a car|a train|the train|the car|a cyclist|a bus|a plane|it|a runner)', r'(?:ich|man|wir|er|sie|jemand|ein auto|ein zug|der zug|das auto|ein radfahrer|ein bus|ein flugzeug|ein läufer)'
_DO_EN, _DO_DE = r'(?:get|gets|drives?|travels?|goes|go|rides?|walks?|runs?|cycles?|flies|fly|moves?)', r'(?:fahre?|fährt|fahren|laufe?|läuft|gehe?|geht|gehen|fliege?|fliegt|radle)'


@rule(False, r'how long|how much time :: how (?:long|much time)(?: (?:does it take(?: me)?|do i need|will it take|would it take|is the trip|does ' + _WHO_EN + r' (?:need|take)))(?: (?:to (?:drive|go|travel|cycle|walk|run|fly|ride)|for))? (?P<a>{n}) ?(?P<u>' + _WAY + r') (?:at|with|driving|going)(?: a speed of)? (?P<b>{n}) ?(?P<v>' + _SPEED + r')', r'if|when & how long :: (?:if|when) ' + _WHO_EN + ' ' + _DO_EN + r' (?P<a>{n}) ?(?P<u>' + _WAY + r') (?:at|with)(?: a speed of)? (?P<b>{n}) ?(?P<v>' + _SPEED + r'),? how long (?:does it take|do i need|will it take|does the (?:trip|ride) take|is ' + _WHO_EN + r' (?:driving|travelling))')
@rule(True, r'wie lange :: wie lange (?:brauche ich|braucht ' + _WHO_DE + r'|dauert es|dauert die fahrt|dauern|brauchen wir|fahre ich|fährt man)(?: für)? (?P<a>{n}) ?(?P<u>' + _WAY + r') (?:bei|mit)(?: einer geschwindigkeit von)? (?P<b>{n}) ?(?P<v>' + _SPEED + r')(?: zu (?:fahren|laufen|gehen))?', r'wenn & wie lange :: wenn ' + _WHO_DE + r' (?P<a>{n}) ?(?P<u>' + _WAY + r') (?:mit|bei) (?P<b>{n}) ?(?P<v>' + _SPEED + r') ' + _DO_DE + r',? (?:dann )?wie lange (?:brauche ich|dauert es|dauert das|braucht ' + _WHO_DE + r'|brauchen wir|bin ich unterwegs)')
def way(m, q):
    a, b = number(m['a'], q.de), number(m['b'], q.de); u, v = unit(m['u'], q.de), unit(m['v'], q.de)
    if None in (a, b, u, v) or a <= 0 or b <= 0:
        return None
    seconds = a * _U[u][1] / (b * _U[v][1]); shown = round(seconds / 60) * 60 if seconds >= 600 else round(seconds)
    return ('' if shown == seconds else q.t('about ', 'etwa ')) + span_text(shown, q.de) + q.t(': %s %s ÷ %s %s, without breaks and traffic.', ': %s %s ÷ %s %s, ohne Pausen und Stau.') % (write(a, q.de), _U[u][6], write(b, q.de), _U[v][6])


@rule(False, r'how far :: how far (?:do|does|did|will|can|would) ' + _WHO_EN + ' ' + _DO_EN + r' in (?P<s>{s}) (?:at|with|going)(?: a speed of)? (?P<b>{n}) ?(?P<v>' + _SPEED + r')', r'how far :: (?:if|when) ' + _WHO_EN + ' ' + _DO_EN + r' (?:for )?(?P<s>{s}) (?:at|with)(?: a speed of)? (?P<b>{n}) ?(?P<v>' + _SPEED + r'),? how far (?:do|does|did|will|can|would) ' + _WHO_EN + ' (?:go|get|travel|drive|run)')
@rule(True, r'wie weit :: wie weit (?:komme ich|kommt ' + _WHO_DE + r'|fahre ich|fährt ' + _WHO_DE + r'|kommen wir) in (?P<s>{s}) (?:mit|bei) (?P<b>{n}) ?(?P<v>' + _SPEED + r')', r'wie weit :: wenn ' + _WHO_DE + r' (?P<s>{s})(?: lang)? (?:mit|bei) (?P<b>{n}) ?(?P<v>' + _SPEED + r') ' + _DO_DE + r',? wie weit (?:komme ich|kommt ' + _WHO_DE + r'|kommen wir)')
def distance(m, q):
    v = span(m['s'], q.de); b = number(m['b'], q.de); u = unit(m['v'], q.de)
    if not v or v[0] or not b or b <= 0 or not u:
        return None
    way_ = 'miles' if u == 'miles per hour' else 'metres' if u == 'metres per second' else 'kilometres'; w = v[1] * b * _U[u][1] / _U[way_][1]; sign, text = show(w, q.de)
    return ('' if sign == '=' else '≈ ') + text + ' ' + called(way_, w, q.de) + ': ' + write(b, q.de) + ' ' + _U[u][6] + ' × ' + span_text(int(v[1]), q.de) + '.'


@rule(False, r'how fast|average speed|pace|speed :: (?:how fast (?:is|was|am i|was i|do i run|did i run|is that|is it|are)|what (?:is|was) (?:the |my )?(?:average )?(?:speed|pace)(?: (?:of|for|if i run))?|(?:the )?pace (?:for|of))(?: (?:if i (?:run|drive|cycle|walk)|for|with|when i (?:run|drive|cycle|walk)))? (?P<a>{n}) ?(?P<u>' + _WAY + r') in (?P<s>{s}|\d{1,2}:\d\d(?::\d\d)?)', r'how fast|pace|speed :: (?P<a>{n}) ?(?P<u>' + _WAY + r') in (?P<s>{s}|\d{1,2}:\d\d(?::\d\d)?)[,.;:]? (?:how fast (?:is|was) (?:that|it|i)|what (?:is|was) (?:the |my )?(?:average )?(?:pace|speed))')
@rule(True, r'wie schnell|tempo|pace|geschwindigkeit :: (?:wie schnell (?:ist|sind|bin ich|war ich|war|ist man)|was ist (?:mein|das|die) (?:tempo|pace|geschwindigkeit|durchschnittsgeschwindigkeit)(?: (?:bei|von|für))?|(?:tempo|pace) (?:bei|von|für))(?: (?:bei|mit))? (?P<a>{n}) ?(?P<u>' + _WAY + r') in (?P<s>{s}|\d{1,2}:\d\d(?::\d\d)?)', r'wie schnell|tempo|pace|geschwindigkeit :: (?P<a>{n}) ?(?P<u>' + _WAY + r') in (?P<s>{s}|\d{1,2}:\d\d(?::\d\d)?)[,.;:]? (?:wie schnell (?:ist|war|bin) (?:das|ich|es)|was ist (?:mein|das|die) (?:tempo|pace|geschwindigkeit))')
def pace(m, q):
    a = number(m['a'], q.de); u = unit(m['u'], q.de); s = m['s']; t = re.fullmatch(r'(?:(\d{1,2}):)?(\d{1,2}):(\d\d)', s); seconds = int(t[1] or 0) * 3600 + int(t[2]) * 60 + int(t[3]) if t else (span(s, q.de) or (1, 0))
    if not t:
        seconds = 0 if seconds[0] else seconds[1]
    if not a or a <= 0 or not u or not seconds:
        return None
    way_ = 'miles' if u == 'miles' else 'kilometres'; far = a * _U[u][1] / _U[way_][1]; each = round(seconds / far)
    out = q.t('%s on average', 'Im Schnitt %s') % (show(far * 3600 / seconds, q.de)[1] + (' mph' if way_ == 'miles' else ' km/h'))
    return out + '.' if far < 1 else out + q.t(', that is %d:%02d minutes for each %s.', ', das sind %d:%02d Minuten für %s.') % (each // 60, each % 60, q.t('mile' if way_ == 'miles' else 'kilometre', 'jede Meile' if way_ == 'miles' else 'jeden Kilometer'))


_RATE = r'(?:mbit/s|mbps|mbit|megabits? per second|megabit pro sekunde|megabit|gbit/s|gbps|gbit|mb/s|megabytes per second|megabyte pro sekunde|er (?:leitung|internet))'
_SIZE = r'(?:kb|mb|gb|tb|megabytes?|gigabytes?|terabytes?)'


@rule(False, r'load|copy|transfer & how long :: how long (?:does it take to|will it take to|does|would it take to|does a|to)? ?(?:download|load|copy|upload|transfer)(?:ing)?(?: of| a| an)? (?P<a>{n}) ?(?P<u>' + _SIZE + r')(?: file| game| take| of data)* (?:at|with|on|over) (?P<b>{n}) ?(?P<v>' + _RATE + r')(?: take)?', r'load|game|file & how long :: how long (?:does|will|would) (?:it take for )?(?:a )?(?P<a>{n}) ?(?P<u>' + _SIZE + r') (?:download|file|upload|game)(?: take)? (?:at|with|on|over) (?P<b>{n}) ?(?P<v>' + _RATE + r')(?: take)?')
@rule(True, r'wie lange & b |b,|byte|bit|gb|mb|kb|tb :: wie lange (?:dauert(?: es)?|lädt|lade ich|brauche ich)(?:,? (?:für|der|ein|einen|den|das|um|eine))*(?: (?:download|herunterladen|laden|upload|kopieren|datei))?(?: von| mit)?,? ?(?P<a>{n}) ?(?P<u>' + _SIZE + r')(?: (?:herunterzuladen|zu laden|runterzuladen|zu kopieren|download|datei))? (?:bei|mit) (?P<b>{n}) ?(?P<v>' + _RATE + r')(?: (?:herunterzuladen|zu laden|herunterladen|runterzuladen))?')
def download(m, q):
    a, b = number(m['a'], q.de), number(m['b'], q.de); u, v = unit(m['u'], q.de), unit(m['v'], q.de)
    if None in (a, b, u, v) or a <= 0 or b <= 0:
        return None
    seconds = a * _U[u][1] / (b * _U[v][1])
    return q.t('at least %s: %s are %s MB a second. Real downloads are often slower.', 'mindestens %s: %s sind %s MB in der Sekunde. Echte Downloads sind oft langsamer.') % (span_text(max(1, round(seconds)), q.de), write(b, q.de) + ' ' + _U[v][6], show(b * _U[v][1] / 10 ** 6, q.de)[1])


@rule(False, r'watt|w |kw|w- & hour|kwh|kilowatt :: (?:what does|how much does|what do|how much do|how much is|what is the cost of|cost of)(?: it cost to run)?(?: running)?(?: an?| the)? (?P<a>{n})[ -]?(?P<u>w|watts?|kw|kilowatts?)(?: [a-z]+){0,3}?(?: cost)?(?: (?:to run|running|that runs|when it runs|if it runs|if i use it))?(?: for)? (?P<h>{n}) hours?(?P<day> (?:a|per|each|every) day)?(?: cost)? (?:at|if a kwh costs|with)(?: a price of)? (?P<c1>{c})? ?(?P<p>{n}) ?(?P<c>{c}|cents?|ct)? ?(?:/|per|a)? ?(?:kwh|kilowatt hours?)?')
@rule(True, r'watt|w |kw|w- & stunde|kwh|kilowatt|strom :: (?:was|wie ?viel) kostet(?: es| der strom für)?(?: einen?| der| das| ein)? (?P<a>{n})[ -]?(?P<u>w|watt|kw|kilowatt)(?:[ -][a-zäöüß]+){0,2}?(?: (?:für|wenn (?:er|es|sie|das gerät)))?(?: (?:läuft|laufen))? (?P<h>{n}) stunden?(?P<day> (?:am|pro|jeden) tag)?(?: läuft)? (?:bei|mit|zu)(?: einem (?:strompreis|preis) von)? (?P<p>{n}) ?(?P<c>{c}|cents?|ct)?(?: ?(?:/|pro|je|die) ?(?:kwh|kilowattstunde))?')
def power(m, q):
    g = m.groupdict(); a, h, p = (number(g[k], q.de) for k in ('a', 'h', 'p')); c = g.get('c') or g.get('c1') or '€'
    if None in (a, h, p) or min(a, h, p) <= 0:
        return None
    if re.match(r'cent|ct', c):
        p, c = p / 100, '€'
    kwh = a * h / (1000 if g['u'].startswith('w') else 1)
    if not g.get('day'):
        return q.t('%s: %s kWh × %s.', '%s: %s kWh × %s.') % (money(kwh * p, c, q.de), show(kwh, q.de)[1], money(p, c, q.de))
    return q.t('%s a day, about %s a month and %s a year: %s kWh a day.', '%s am Tag, etwa %s im Monat und %s im Jahr: %s kWh am Tag.') % (money(kwh * p, c, q.de), money(kwh * p * 365 / 12, c, q.de), money(kwh * p * 365, c, q.de), show(kwh, q.de)[1])


@rule(False, r'bmi :: ' + IS + r'(?:my |the )?bmi (?:for|of|with|at|is)?(?: my)? ?(?P<a>{n}) ?(?:kg|kilos?|kilograms?)(?: and| at|,)? (?P<b>{n}) ?(?P<u>m|cm|met(?:er|re)s?|centimet(?:er|re)s?)(?: tall)?', r'bmi :: ' + IS + r'(?:my |the )?bmi (?:for|of|with|at|is)?(?: my)? ?(?P<b>{n}) ?(?P<u>m|cm|met(?:er|re)s?|centimet(?:er|re)s?)(?: tall)?(?: and| at|,)? (?P<a>{n}) ?(?:kg|kilos?|kilograms?)')
@rule(True, r'bmi :: ' + IST + r'(?:mein |der )?bmi (?:bei|von|mit|für)? ?(?P<a>{n}) ?(?:kg|kilos?|kilogramm)(?: und| bei|,)? (?P<b>{n}) ?(?P<u>m|cm|metern?|zentimetern?)(?: größe)?', r'bmi :: ' + IST + r'(?:mein |der )?bmi (?:bei|von|mit|für)? ?(?P<b>{n}) ?(?P<u>m|cm|metern?|zentimetern?)(?: größe)?(?: und| bei|,)? (?P<a>{n}) ?(?:kg|kilos?|kilogramm)')
def bmi(m, q):
    a, b = number(m['a'], q.de), number(m['b'], q.de)
    if a is None or b is None:
        return None
    b = b / 100 if m['u'][0] in 'cz' or b > 3 else b
    if not Fraction(1, 2) <= b <= 3 or not 5 <= a <= 500:
        return None
    n = Fraction(round(a / b ** 2 * 10), 10)
    word = q.t('below 18.5: underweight', 'unter 18,5: Untergewicht') if n < Fraction('18.5') else q.t('18.5 to 24.9: normal', '18,5 bis 24,9: normal') if n < 25 else q.t('25 to 29.9: overweight', '25 bis 29,9: Übergewicht') if n < 30 else q.t('30 or more: strong overweight', 'ab 30: starkes Übergewicht')
    return q.t('BMI %s (%s, for adults). It says nothing about muscles and age.', 'BMI %s (%s, für Erwachsene). Muskeln und Alter zählt er nicht.') % (write(n, q.de), word)
