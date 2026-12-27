"""Update 78: exact live data. Weather, currencies, holidays, football, news, food and earthquakes come straight from open services that need
no key and no login. The local model invents such numbers; here they are read, checked and put into words by code.

The work is shared like this: this module understands the question and says which fixed addresses are needed (`live_ask`), the app fetches them
(LiveData.java, only while the owner allows web access and live data), and this module turns the answers into one short text (`live_next`).
Sometimes a second round is needed: first the place, then its weather. Nothing here opens a connection.

Only what the question names goes to a service: a place, a product, a league, a currency. No name, no chat, no exact position."""
import datetime as dt
import json
import re
import time as clock
import native_livefacts as facts
import native_livetime as when
import native_liveweather as weather

COMMANDS = ('live_ask', 'live_next', 'live_place')
PLACE = 'live_place78'                                           # the owner's place, sealed like everything personal
# Every service with its reason. LiveData.java has the same list and opens no other address.
HOSTS = {
    'geocoding-api.open-meteo.com': 'finds a place by its name', 'api.open-meteo.com': 'weather now, by hour and by day', 'air-quality-api.open-meteo.com': 'air and pollen',
    'api.frankfurter.dev': 'reference rates of central banks', 'api.coinbase.com': 'price of Bitcoin and other coins', 'openholidaysapi.org': 'public and school holidays',
    'api.openligadb.de': 'matches and tables of the German football leagues', 'www.tagesschau.de': 'news in German', 'rss.dw.com': 'news in German and English', 'feeds.bbci.co.uk': 'news in English', 'www.heise.de': 'news about technology',
    'world.openfoodfacts.org': 'what is in food', 'earthquake.usgs.gov': 'earthquakes'}
_SERVICE = {'weather': 'Open-Meteo', 'money': 'Frankfurter / Coinbase', 'holidays': 'OpenHolidays API', 'football': 'OpenLigaDB', 'news': 'tagesschau / BBC', 'food': 'Open Food Facts', 'quakes': 'USGS'}
_ORT = r'(?:ort|wohnort|heimatort|standort|wetter-?ort|zuhause)'
_HOME = r'(?:place|home|home ?town|home place|town|city|location)'
_SET = re.compile(r"(?i)^\W*(?:bitte\s+|please\s+)?(?:(?:merk\w*\s+dir|remember)\W+)?(?:dass\s+|that\s+)?(?:mein(?:e)?\s+" + _ORT + r"\s+(?:ist|heißt)|setz\w*\s+meinen\s+" + _ORT + r"\s+auf|my\s+" + _HOME + r"\s+is|set\s+my\s+" + _HOME + r"\s+to)\s*:?\s+(?:jetzt\s+|now\s+)?(?:in\s+)?([^?!\n]{2,60}?)[\W]*$")
_FORGET = re.compile(r'(?i)^\W*(?:bitte\s+|please\s+)?(?:vergiss|lösch\w*|entfern\w*|forget|delete|remove)\s+(?:bitte\s+)?(?:meinen|my)\s+(?:' + _ORT + '|' + _HOME + r')\W*$')
_SHOW = re.compile(r'(?i)^\W*(?:(?:was|wie|welcher|what|which)\s+(?:ist|is)|what\W?s)\s+(?:mein|my)\s+(?:gespeicherter\s+|saved\s+)?(?:ort|wetter-?ort|place|home place)\W*$')
_AGAIN = re.compile(r"(?i)^\W*(?:und|and|what about|how about|wie sieht(?:'s| es)? (?:es )?(?:aus|mit)|oder|or)(?!\w)")
_last = {'at': 0.0, 'job': None}                                 # "und morgen?" goes on with the last question about the weather


def _de(german):
    return lambda en, de: de if german else en


def home(core):
    """The place the owner named once, or None."""
    try:
        place = json.loads(core.unpack_text(core.setting(PLACE, '')) or 'null') if core else None
        return place if isinstance(place, dict) and isinstance(place.get('name'), str) and type(place.get('lat')) in (int, float) and type(place.get('lon')) in (int, float) else None
    except (ValueError, TypeError):
        return None


def _keep(core, place):
    core.put_setting(PLACE, core.seal_text(json.dumps(place)) if place else '')


def _state_of(place):
    """The code of the German federal state a place lies in, for its holidays."""
    region = facts._plain((place or {}).get('region', ''))
    return next((c for c, names in facts._STATE_NAMES.items() if region and any(facts._plain(n) in region for n in names) and not (c == 'DE-SN' and 'anhalt' in region)), '') if (place or {}).get('code') == 'DE' else ''


# What lies in her own memory, or a wish for every day: no service knows that.
_MINE = re.compile(r'(?i)(?<!\w)(?:in|aus|from) (?:my|meine[nmr]?|deine[nmr]?|your) (?:notes?|notizen?|berichte?n?|reports?|memory|gedächtnis|diary|tagebuch)(?!\w)|^\W*(?:never|always|niemals|von jetzt an|ab jetzt|from now on)(?!\w)')


# The owner orders a search or a study in words: that stays one. "… on the internet" alone is no such order: the service is there too.
_WEB = re.compile(r'(?i)(?<!\w)(?:im|aus dem|in the|on the|from the|across the) (?:internet|web|netz)(?!\w)')
_ORDER = re.compile(r"(?i)^\W*(?:(?:bitte|please|hey|hi|hallo|gen)\W+)*(?:google\w*|recherchier\w*|research|lern\w*|learn|studier\w*|study)(?!\w)|(?<!\w)(?:such\w*|search\w*)(?!\w).{0,24}" + _WEB.pattern[4:])
# "Schau mal nach, wie …", "Can you check if …": how it is asked, not what. What follows is the question.
_LEAD = re.compile(r"(?i)^\W*(?:(?:bitte|please|hey|hi|hallo|gen|ok|okay)\W+)*(?:"
                   r"(?:kannst|könntest|würdest) du\W+(?:(?:bitte|mal|kurz|mir|schnell|eben|einmal)\W+)*(?:nach(?:sehen|schauen|gucken)|schauen|gucken|sehen|prüfen|herausfinden|sagen|checken)"
                   r"|(?:schau|guck|sieh|check|prüf)e?(?:\W+(?:doch|bitte|mal|kurz|eben|schnell|einmal))*(?:\W+nach)?|finde?\W+(?:(?:bitte|mal)\W+)*(?:raus|heraus)|(?:weißt|weisst) du|ich (?:will|möchte)(?: gern\w*| mal)* wissen"
                   r"|(?:(?:can|could|would) you\W+(?:(?:please|quickly)\W+)*)?(?:check|look up|find out|tell me)|do you know|i(?: want|\W?d like| would like| need) to know)(?!\w)\W*(?:for me\W+)?(?:(?:if|whether|ob)\W+)?")


def wanted(text, now, german, place=None):
    """What the owner asks a live service for: {'kind': …} or None."""
    text = ' '.join(str(text or '').split())
    if not 3 <= len(text) <= 200 or '://' in text or re.match(r'(?i)^\W*(?:local only|nur lokal|search the web|suche? (?:im|das) (?:web|internet|netz)|task|aufgabe|auftrag)\b', text):
        return None
    if _MINE.search(text) or _ORDER.search(text):
        return None
    text = ' '.join(_WEB.sub(' ', text).split())
    lead = _LEAD.match(text)
    if lead and len(text) - lead.end() >= 5:
        text = text[lead.end():].rstrip(' .!?') + '?'
    if _AGAIN.match(text) and _last['job'] and clock.monotonic() - _last['at'] < 600 and len(text) < 60:
        rest = _AGAIN.sub(' ', text)
        w = when.when(rest, now)
        spot = weather.place_in(w.rest)
        if w.named or spot:
            job = dict(_last['job'])
            job.update({'days': [str(d) for d in w.days], 'part': w.part, 'hour': w.hour, 'week': w.week} if w.named else {})
            return {**job, 'place': spot or job['place']}
    job = weather.wanted(text, now, german)
    if job:
        return {'kind': 'weather', **job}
    for kind, rule in facts.KINDS.items():
        job = rule.wanted(text, now, german)
        if job:
            if kind == 'holidays' and job['land'] == 'DE' and not job['state']:
                job['state'] = _state_of(place)
            return {'kind': kind, **job}
    return None


def _no_place(name, german):
    if name.isdigit():
        return _de(german)('I find no place for the postal code %s. The place search knows only some of them. Please tell me the name of the place.', 'Zur Postleitzahl %s finde ich keinen Ort. Die Ortssuche kennt nur einige davon. Nenne mir bitte den Namen des Ortes.') % name
    return _de(german)('I do not find the place “%s”.', 'Den Ort „%s“ finde ich nicht.') % name


def _weather(job, got, now, german, place):
    T = _de(german)
    if job['aspect'] == 'far':
        return {'answer': T('I can only look up the weather from two days ago to 15 days ahead.', 'Das Wetter kann ich nur von vorgestern bis in 15 Tagen nachsehen.')}
    spot = place if not job['place'] else None
    if not job['place'] and not place:
        return {'answer': T('For which place? Ask for example “Weather in Cologne”. Or tell me yours once: “My place is Cologne.” Then I remember it.', 'Für welchen Ort? Frag zum Beispiel: „Wetter in Köln“. Oder nenne mir deinen einmal: „Mein Ort ist Köln.“ Dann merke ich ihn mir.')}
    if spot is None:
        if 'place' not in got:
            return {'requests': [facts.ask('place', weather.place_url(job['place'], german, place), 86400)]}
        if not isinstance(got['place'], dict):
            return None
        spot = weather.place_of(got['place'], weather.lands(job['place'], german, place))
        if spot is None:
            return {'answer': _no_place(job['place'], german), 'search': True, 'from': 'Open-Meteo'}
    air = job['aspect'] in ('air', 'pollen')
    if ('air' if air else 'weather') not in got:
        days = [dt.date.fromisoformat(d) for d in job['days']]
        return {'requests': [facts.ask('air', weather.air_url(spot), 900) if air else facts.ask('weather', weather.forecast_url(spot, days, now.date()), 300)]}
    data = got['air' if air else 'weather']
    if not isinstance(data, dict) or data.get('error'):
        return None
    source = 'Open-Meteo' + (', CAMS' if air else ''), weather.SOURCE
    if air:
        text = weather.air(job, spot, data, german)
        if not text and job['aspect'] == 'pollen' and data.get('hourly'):
            return {'answer': T('The service has no pollen numbers for %s now. It covers Europe during the pollen season.', 'Für %s hat der Dienst gerade keine Pollenwerte. Er deckt Europa während der Pollenzeit ab.') % spot['name'], 'source': source}
        return {'answer': text, 'source': source, 'at': weather.Report(data).at} if text else None
    found = weather.answer(job, spot, data, german)
    if not found:
        return None
    _last.update(at=clock.monotonic(), job={'kind': 'weather', **{k: job[k] for k in ('aspect', 'days', 'part', 'hour', 'week')}, 'place': job['place']})
    where = ', '.join(x for x in (spot['region'] if spot['region'] and facts._plain(spot['region']) != facts._plain(spot['name']) else '', spot['country']) if x) if job['place'] else ''
    return {'answer': found[0], 'card': found[1], 'source': (source[0] + (', ' + spot['name'] + ' (' + where + ')' if where else ''), source[1]), 'at': weather.Report(data).at}


def _go_on(core, job, got, now, german):
    """One step: more addresses, or the finished answer."""
    T, place = _de(german), home(core)
    kind, problem = job.get('kind'), ''
    if kind == 'place':
        if 'place' not in got:
            return {'requests': [facts.ask('place', weather.place_url(job['name'], german, place), 86400)], 'job': job}
        spot = weather.place_of(got['place'], weather.lands(job['name'], german, place)) if isinstance(got['place'], dict) else None
        if spot is None:
            return {'answer': _no_place(job['name'], german) + ('' if job['name'].isdigit() else T(' Is it spelled right?', ' Ist er richtig geschrieben?')) if got['place'] is not None else T('The place search does not answer right now. Please try again later.', 'Die Ortssuche antwortet gerade nicht. Bitte versuch es später noch einmal.'), 'origin': 'GENESIS live data · Open-Meteo'}
        _keep(core, spot)
        full = spot['name'] + ' (' + ', '.join(x for x in (spot['region'], spot['country']) if x) + ')'
        return {'answer': T('Got it: your place is %s. I use it for weather and holidays. “Forget my place” deletes it.', 'Gemerkt: Dein Ort ist %s. Ich nehme ihn für Wetter und Feiertage. „Vergiss meinen Ort“ löscht ihn.') % full, 'origin': 'GENESIS live data · Open-Meteo'}
    if kind != 'weather' and kind not in facts.KINDS:
        raise ValueError('Unknown command.')
    try:
        step = _weather(job, got, now, german, place) if kind == 'weather' else facts.Quakes.step(job, got, now, german, place) if kind == 'quakes' else facts.KINDS[kind].step(job, got, now, german)
    except (TypeError, ValueError, KeyError, IndexError, AttributeError, OverflowError) as fault:
        if not got:
            raise
        step, problem = None, type(fault).__name__              # the answer of the service has a form that nobody expected: it counts as no answer
    if step and 'requests' in step:
        return {'requests': step['requests'], 'job': job}
    if step is None:                                             # said plainly; an invented number never takes the place of a missing one
        named = kind == 'food' and not job.get('code')
        return {'answer': facts.Food.closed(german) if named else T('%s does not answer right now, so I have no exact numbers.', '%s antwortet gerade nicht, deshalb habe ich keine genauen Zahlen.') % _SERVICE[kind], 'origin': 'GENESIS live data · ' + _SERVICE[kind] + ' · no answer', 'search': True, 'failed': True, **({'problem': problem} if problem else {})}
    text = step['answer'] + (' ' + step['note'] if step.get('note') else '')
    sources = step.get('sources') or ([step['source']] if step.get('source') else [])
    at = step.get('at')
    if sources and not step.get('sources'):
        title, url = sources[0]
        sources = [(title + (T(', as of ', ', Stand ') + when.long_day(at.date(), german, True).split(', ', 1)[1] + ', ' + when.clock(at, german) if at else ''), url)]
    if sources:
        text += '\n\n' + T('Sources:', 'Quellen:') + ''.join('\n[%d] %s\n%s' % (i, title, url) for i, (title, url) in enumerate(sources, 1))
    out = {'answer': text, 'origin': 'GENESIS live data · ' + (step['source'][0] if step.get('source') else step.get('from', 'worked out on the phone'))}
    if step.get('card'):
        out['card'] = step['card']
    if step.get('search'):                                       # the last words tell the app to offer the web search under the answer
        out.update(search=True, origin=out['origin'] + ' · nothing found')
    return out


def run(core, command, data, german, now=None):
    now = now or dt.datetime.now()
    T = _de(german)
    if command == 'live_place':
        if data.get('forget') is True:
            _keep(core, None)
        place = home(core)
        return {'place': place['name'] if place else ''}
    if command == 'live_next':
        job, got = data.get('job'), data.get('got')
        if not isinstance(job, dict) or not isinstance(got, dict):
            raise ValueError('Invalid live data.')
        read = {}
        for name, body in list(got.items())[:12]:
            if isinstance(body, str) and not name.startswith('feed'):
                try:
                    body = json.loads(body)
                except (ValueError, RecursionError):
                    body = None
            read[str(name)] = body
        return _go_on(core, job, read, now, german)
    text = data.get('text')
    if not isinstance(text, str) or not text.strip() or len(text) > 2000:
        raise ValueError('Enter 1–2000 characters.')
    online = data.get('online') is True and core.online_enabled()          # the app says it and the store of the owner's settings says it
    if data.get('look') is True:                                 # only whether it is a question for this module; nothing changes
        return {'wanted': bool(_FORGET.match(text) or _SHOW.match(text) or _SET.match(text)) or wanted(text, now, german, home(core)) is not None}
    if _FORGET.match(text):
        had = home(core)
        _keep(core, None)
        return {'answer': T('Done. I no longer know your place.', 'Erledigt. Deinen Ort kenne ich nicht mehr.') if had else T('I do not know your place anyway.', 'Deinen Ort kenne ich gar nicht.'), 'origin': 'GENESIS live data'}
    if _SHOW.match(text):
        place = home(core)
        return {'answer': T('Your place is %s.', 'Dein Ort ist %s.') % place['name'] if place else T('You have not told me your place yet. Say for example: “My place is Cologne.”', 'Deinen Ort hast du mir noch nicht genannt. Sag zum Beispiel: „Mein Ort ist Köln.“'), 'origin': 'GENESIS live data'}
    if m := _SET.match(text):
        name = weather.place_in(m[1]) or m[1].strip()
        return _go_on(core, {'kind': 'place', 'name': name[:60]}, {}, now, german) if online else {'answer': T('For that I need the internet for a moment: web access is off.', 'Dafür brauche ich kurz das Internet: Der Webzugriff ist aus.'), 'origin': 'GENESIS live data'}
    job = wanted(text, now, german, home(core))
    if job is None:
        return {'wanted': False}
    if not online and not (job['kind'] == 'holidays' and job['what'] in ('feast', 'date')):
        if job['kind'] in ('food', 'holidays'):                  # a book on the card or her model may know something about these
            return {'wanted': True}
        return {'answer': T('That needs live data, and web access is off. Turn it on and ask me again. I do not want to guess.', 'Dafür brauche ich aktuelle Daten, und der Webzugriff ist aus. Schalte ihn ein und frag mich noch einmal. Raten will ich nicht.'), 'origin': 'GENESIS live data · web access is off'}
    return _go_on(core, job, {}, now, german)
