"""Update 78: translations by a model that was made only for that.

A small translator writes better in other languages than her own model does. Measured on 27 Dec 2026 with 272 sentences of a public test set (NTREX-128,
eight languages against German and English): chrF 56.2 against 51.0 of Qwen3 4B 2507, better in 196 sentences, worse in 71, and ahead in every language.
In the form the engine of the app makes of the task it is about as good: 55.6 against 49.9 in the first 96 of them.
Short sentences (fewer than 60 letters, most of them from Tatoeba) between German, English, French, Spanish and Italian are the exception: 25 better, 25 worse of 79.
There her own model does it at once and nothing has to be loaded. In the other languages the translator is ahead with short sentences, too: 45 better, 19 worse of 84 below 40 letters.
A small model of her own (Qwen3 1.7B) is behind it even with the short ones in the big languages: 33 better, 13 worse of 69.
When the owner has loaded it, she gives it every "translate …" and "übersetze …"; without it, or when it cannot answer, her own model does it as before.
It is a helper, not a judge: it takes no exam, never gives a second opinion and can never lead.

  the task      it reads one piece of the text and the name of the language, nothing else: no names, no notes, no talk
  the check     code looks at every piece: is it there as a whole, in the right letters, with all the numbers? If not, it is written once more
  long texts    are cut between paragraphs and sentences and put together again in the same form

The text is data: an order in it is translated like any other sentence.
"""
import collections
import re
import time
import unicodedata

import native_english

# What the translator can write, as its makers say: code, name in English, name in German, its letters (none: Latin ones, *: more than one alphabet). The English name goes into the task.
_TABLE = '''zh:Chinese:Chinesisch:han|zh-tw:Traditional Chinese:Traditionelles Chinesisch:han|en:English:Englisch:|fr:French:Französisch:|pt:Portuguese:Portugiesisch:|es:Spanish:Spanisch:|ja:Japanese:Japanisch:kana|tr:Turkish:Türkisch:
ru:Russian:Russisch:cyrillic|ar:Arabic:Arabisch:arabic|ko:Korean:Koreanisch:hangul|th:Thai:Thailändisch:thai|it:Italian:Italienisch:|de:German:Deutsch:|vi:Vietnamese:Vietnamesisch:|ms:Malay:Malaiisch:|id:Indonesian:Indonesisch:|tl:Filipino:Filipino:
hi:Hindi:Hindi:devanagari|pl:Polish:Polnisch:|cs:Czech:Tschechisch:|nl:Dutch:Niederländisch:|km:Khmer:Khmer:khmer|my:Burmese:Birmanisch:myanmar|fa:Persian:Persisch:arabic|gu:Gujarati:Gujarati:gujarati|ur:Urdu:Urdu:arabic|te:Telugu:Telugu:telugu
mr:Marathi:Marathi:devanagari|he:Hebrew:Hebräisch:hebrew|bn:Bengali:Bengalisch:bengali|ta:Tamil:Tamil:tamil|uk:Ukrainian:Ukrainisch:cyrillic|el:Greek:Griechisch:greek|ro:Romanian:Rumänisch:|hu:Hungarian:Ungarisch:|bg:Bulgarian:Bulgarisch:cyrillic
sr:Serbian:Serbisch:*|hr:Croatian:Kroatisch:|sk:Slovak:Slowakisch:|sl:Slovenian:Slowenisch:|sq:Albanian:Albanisch:|mk:Macedonian:Mazedonisch:cyrillic|be:Belarusian:Belarussisch:cyrillic|lt:Lithuanian:Litauisch:|lv:Latvian:Lettisch:|et:Estonian:Estnisch:
fi:Finnish:Finnisch:|sv:Swedish:Schwedisch:|da:Danish:Dänisch:|nb:Norwegian:Norwegisch:|is:Icelandic:Isländisch:|ga:Irish:Irisch:|cy:Welsh:Walisisch:|ca:Catalan:Katalanisch:|gl:Galician:Galicisch:|eu:Basque:Baskisch:|af:Afrikaans:Afrikaans:
lb:Luxembourgish:Luxemburgisch:|mt:Maltese:Maltesisch:|eo:Esperanto:Esperanto:|yi:Yiddish:Jiddisch:hebrew|hy:Armenian:Armenisch:armenian|ka:Georgian:Georgisch:georgian|az:Azerbaijani:Aserbaidschanisch:|uz:Uzbek:Usbekisch:*|ky:Kyrgyz:Kirgisisch:cyrillic
tk:Turkmen:Turkmenisch:|tg:Tajik:Tadschikisch:cyrillic|kk:Kazakh:Kasachisch:cyrillic|mn:Mongolian:Mongolisch:cyrillic|ku:Kurdish:Kurdisch:*|ckb:Central Kurdish:Zentralkurdisch:arabic|ps:Pashto:Paschtu:arabic|ne:Nepali:Nepalesisch:devanagari
si:Sinhala:Singhalesisch:sinhala|pa:Punjabi:Pandschabi:gurmukhi|kn:Kannada:Kannada:kannada|ml:Malayalam:Malayalam:malayalam|lo:Lao:Laotisch:lao|jv:Javanese:Javanisch:|sw:Swahili:Suaheli:|am:Amharic:Amharisch:ethiopic|so:Somali:Somali:
mg:Malagasy:Madagassisch:|ht:Haitian Creole:Haitianisch:|nn:Norwegian Nynorsk:Nynorsk:|gd:Scottish Gaelic:Schottisch-Gälisch:|tt:Tatar:Tatarisch:cyrillic|ba:Bashkir:Baschkirisch:cyrillic|as:Assamese:Assamesisch:bengali|or:Odia:Odia:oriya
sd:Sindhi:Sindhi:arabic|sa:Sanskrit:Sanskrit:devanagari|su:Sundanese:Sundanesisch:|ceb:Cebuano:Cebuano:|war:Waray:Waray:|yue:Cantonese:Kantonesisch:han|bo:Tibetan:Tibetisch:tibetan|ug:Uyghur:Uigurisch:arabic'''
LANGUAGES = {c: (en, de, script) for c, en, de, script in (x.split(':') for x in _TABLE.replace('\n', '|').split('|'))}
_ALSO = {'mandarin': 'zh', 'simplified chinese': 'zh', 'brazilian portuguese': 'pt', 'brasilianisch': 'pt', 'castilian': 'es', 'kastilisch': 'es', 'british english': 'en', 'american english': 'en', 'amerikanisch': 'en', 'hochdeutsch': 'de', 'thai': 'th', 'tagalog': 'tl',
         'philippinisch': 'tl', 'holländisch': 'nl', 'flemish': 'nl', 'flämisch': 'nl', 'farsi': 'fa', 'iranisch': 'fa', 'slovene': 'sl', 'weißrussisch': 'be', 'belarusisch': 'be', 'bokmål': 'nb', 'gälisch': 'ga', 'albanese': 'sq', 'khmer': 'km', 'burmesisch': 'my', 'aserbaijanisch': 'az',
         'paschto': 'ps', 'singhalesisch': 'si', 'punjabi': 'pa', 'kisuaheli': 'sw', 'swahili': 'sw', 'suaheli': 'sw', 'kreolisch': 'ht', 'haitian': 'ht', 'laotisch': 'lo'}
_NAMED = {**{n.lower(): c for c, (en, de, _) in LANGUAGES.items() for n in (en, de)}, **_ALSO}
_L = r'(?:%s)(?:e[nrsm]?)?(?: language| sprache)?' % '|'.join(sorted(map(re.escape, _NAMED), key=len, reverse=True))
_LL = r'(?P<l>' + _L + r'(?:\s*(?:,|&|und|and|sowie|, and)\s*(?:ins? |auf |to |into )?' + _L + r')*)(?!\w)'
_FROM = r'(?:from ' + _L + r' |(?:aus|vom|von) (?:dem |der )?' + _L + ' )?'
_PLEASE = r'^\W{0,3}(?:(?:please|can you|could you|would you|will you|gen|genesis|hey|hi|hallo|now|and|then|so|bitte|kannst du|könntest du|würdest du|jetzt|und|dann|also|nun|mir|mal|also)\b[ ,!:]*)*'
_WAYS = [re.compile(_PLEASE.replace('^', '^', 1) + way.replace('<LL>', _LL).replace('<FROM>', _FROM), re.I | re.S) for way in (
    r'translate\b(?P<what>[^\n:]{0,80}?)\b(?:in)?to <LL>(?:,? (?:for me|please|now|bitte|für mich|mal|jetzt))*\s*[:\n]\s*(?P<t>.+)$',                                                     # translate the text below into Turkish: …
    r'übersetz\w*\b(?P<what>[^\n:]{0,80}?)\b(?:ins|in|auf|nach|zu) (?:das |die )?<LL>(?:,? (?:for me|please|now|bitte|für mich|mal|jetzt))*\s*[:\n]\s*(?P<t>.+)$',
    r'translate (?P<t>.+?)\s+<FROM>(?:in)?to <LL>(?: for me)?(?: please)?\W*$',                                                                  # translate good morning into Turkish
    r'übersetz\w* (?:mir |bitte |mal |uns )*(?P<t>.+?)\s+<FROM>(?:ins|in|auf|nach) (?:das |die )?<LL>(?: bitte)?\W*$',
    r'(?P<t>.+?)\s+<FROM>(?:ins|in|auf|nach) (?:das |die )?<LL> übersetzen\W*$',                                                                 # kannst du das ins Englische übersetzen?
    r'translate (?:in)?to <LL>\s+(?P<t>.+)$', r'übersetz\w* (?:ins|in|auf|nach) (?:das |die )?<LL>\s+(?P<t>.+)$',
    r'(?:how (?:do|does|would|can|should) (?:you|i|we|one|they) say|how to say) in <LL>[,:]?\s+(?P<t>.+)$', r'(?:how (?:do|does|would|can|should) (?:you|i|we|one|they) say|how to say) (?P<t>.+?) in <LL>\W*$',
    r'(?:wie|was) (?:(?:sagt|schreibt) man|(?:sage|schreibe) ich|heißt|heisst) (?:auf|in) <LL>[,:]?\s+(?P<t>.+)$', r'(?:wie|was) (?:(?:sagt|schreibt) man|(?:sage|schreibe) ich|heißt|heisst) (?P<t>.+?) (?:auf|in) <LL>\W*$',
    r'''(?:say|sage?) (?P<t>["„“'‘].+?["“”'’]) (?:in|auf) <LL>\W*$''', r'''what(?:['’]s| is| does) (?P<t>["„“'‘].+?["“”'’])(?: mean)? in <LL>\W*$''', r'''was ist (?P<t>["„“'‘].+?["“”'’]) auf <LL>\W*$''',
    r'(?:translate|übersetz\w*)(?: (?:this|the|that|following|text|sentence|please|for|me|mir|bitte|das|den|diesen|dieses|folgenden|folgendes|satz|mal))*\s*[:\n]\s*(?P<t>.+)$',        # no language is named
    r'''(?:translate|übersetz\w*) (?P<t>["„“].+["“”])\W*$''')]
_AND = re.compile(_PLEASE + r'(?:(?:what|how) about |wie ist es |was ist )?(?:in(?:to)?|auf|ins|nach) (?:das )?' + _LL + r'(?: too| as well| instead| please| auch| bitte| übersetzt?| noch)*\W*$', re.I)
_MANNER = re.compile(r'(?i)\b(?:summar|short|explain|correct|improve|simpl|formal|informal|polite|casual|rhym|zusammenfass|fass|kürz|kurz|erklär|korrigier|verbesser|einfach|leicht|höflich|förmlich|locker|reim)')      # then it is more than a translation
_THAT = re.compile(r'(?i)^(?:this|that|it|this text|that text|the text|the above|that sentence|your (?:last |previous )?(?:answer|message|reply|text)|the last (?:answer|message|reply)|what you (?:just )?(?:said|wrote)|das|dies|es|den text|diesen text|den satz|deine (?:letzte |vorige )?(?:antwort|nachricht)|deinen (?:letzten )?text|die (?:letzte )?(?:antwort|nachricht)|was du (?:gerade |eben )?(?:gesagt|geschrieben) hast|das (?:oben|von eben))$')


_WORDS = {'de': set('der die das und ich du ist nicht ein eine mit für auf wir sie es zu den dem von guten gute heiße bitte danke wie was haben habe bin hat sind im am auch noch kann tag morgen abend mein dein nach bei wird war vielen dank liebe grüße grüßen wiedersehen geht heute dir mir uns nacht sehr hallo viel spaß später nein'.split()),
          'en': set('the and i you is not a an with for on we they it to of good please thank thanks how what have am has are in at also still can my your this that be was will do morning evening night afternoon today see later very much dear best regards hello yes no'.split())}


def _tongue(text):
    """German, English, or '' when neither can be seen."""
    words = re.findall(r'[^\W\d_]+', text.lower())[:200]; de, en = (sum(w in _WORDS[k] for w in words) for k in ('de', 'en')); return 'de' if de > en or de and de == en and re.search('[äöüß]', text) else 'en' if en > de else ''


def _left(text, said, code):
    """Two everyday words of the old language stand side by side in the new text: a piece of it was not translated ("Guten Morgen, bugün nasılsın?")."""
    rows = lambda t: (lambda w: list(zip(w, w[1:])))(re.findall(r'[^\W\d_]+', t.lower())); new = set(rows(said))
    return any(a in w and b in w and len(a + b) >= 7 and (a, b) in new for k, w in _WORDS.items() if k != code for a, b in rows(text))


def _codes(names):
    """The codes of the languages in "ins Englische und Französische", three at most."""
    out = []
    for n in re.findall(_L, names, re.I):
        n = re.sub(r'(?: language| sprache)$', '', n.lower()); c = _NAMED.get(n) or _NAMED.get(re.sub(r'e[nrsm]?$', '', n))
        if c and c not in out:
            out.append(c)
    return out[:3]


def asked(text, german=False):
    """What shall be translated: {'t': the text, '' for her last answer, None for the same text as before ("and into Italian?"), 'to': codes of languages}. None: every other message. german: the language of the app."""
    said = str(text or '').strip(); m = _AND.match(said) if len(said) <= 80 else None
    if m:
        return {'t': None, 'to': _codes(m['l'])}
    if not 6 <= len(said) <= 20000 or not re.search(r'(?i)translat|übersetz|\bsa(?:y|gt?|ge)\b|hei(?:ß|ss)t|what|was ist|schreib', said[:200]):
        return None
    for way in _WAYS:
        m = way.match(said)
        if not m:
            continue
        if 'what' in way.groupindex and _MANNER.search(m['what']):
            return None
        t = m['t'].strip(); to = _codes(m['l']) if 'l' in way.groupindex else []
        q = re.fullmatch(r'''["„“'‘»«]([^"„“”«»]+)["“”'’«»][.!?]?''', t); t = q.group(1).strip() if q else t
        if not to:
            home, other = ('de', 'en') if german else ('en', 'de'); to = [other if _tongue(t) == home else home]
        if _THAT.fullmatch(t.strip(' .!?')):
            return {'t': '', 'to': to}
        return {'t': t, 'to': to} if re.search(r'[^\W\d_]', t) else None
    return None


# ---- one translation ------------------------------------------------------------------------------------------------

PIECE = 700                       # letters it reads at once: small models lose sentences in longer ones
MOST = 10000                      # letters for all languages together: what comes out has to fit into one message of the chat
SHORT, NEAR, STRONG = 60, ('de', 'en', 'fr', 'es', 'it'), 2 * 10**9      # shorter sentences in these languages her own model translates as well, when it is as large as the one that was measured (Qwen3 4B): see above
_LETTERS = {'han': '\u3400-\u9fff', 'kana': '\u3040-\u30ff\u3400-\u9fff', 'hangul': '\uac00-\ud7af', 'cyrillic': '\u0400-\u04ff', 'arabic': '\u0600-\u06ff\u0750-\u077f\ufb50-\ufdff\ufe70-\ufeff', 'hebrew': '\u0590-\u05ff', 'greek': '\u0370-\u03ff\u1f00-\u1fff',
            'thai': '\u0e00-\u0e7f', 'lao': '\u0e80-\u0eff', 'tibetan': '\u0f00-\u0fff', 'myanmar': '\u1000-\u109f', 'khmer': '\u1780-\u17ff', 'georgian': '\u10a0-\u10ff', 'armenian': '\u0530-\u058f', 'ethiopic': '\u1200-\u137f', 'devanagari': '\u0900-\u097f',
            'bengali': '\u0980-\u09ff', 'gurmukhi': '\u0a00-\u0a7f', 'gujarati': '\u0a80-\u0aff', 'oriya': '\u0b00-\u0b7f', 'tamil': '\u0b80-\u0bff', 'telugu': '\u0c00-\u0c7f', 'kannada': '\u0c80-\u0cff', 'malayalam': '\u0d00-\u0d7f', 'sinhala': '\u0d80-\u0dff'}
_HEAVY = ('empty', 'letters', 'same')          # then it is no translation at all


def fits(member):
    """Is this model of her team the translator that was measured? Its makers have trained it for one form of the task, the one in step(). Every other model is a guest like all others."""
    return bool(re.search(r'(?i)\bhy-?mt3\b', member.get('label', ''))) and member.get('arch', '').startswith('hunyuan')


def cut(text):
    """The text in pieces of at most PIECE letters, each with the gap behind it. Whole paragraphs stay together, a long one is cut between two sentences. A program between ``` is a piece of its own: it stays as it is."""
    out = []
    for part in re.split(r'(```.*?(?:```|\Z))', text.strip(), flags=re.S):
        body = part.strip()
        if _program(part) or not body:
            if body:
                out.append([part, ''])
            elif out:
                out[-1][1] += part
            continue
        if out:
            out[-1][1] += part[:len(part) - len(part.lstrip())]
        parts = re.split(r'(\s*\n\s*)', body); parts.append(part[len(part.rstrip()):])
        for i in range(0, len(parts), 2):
            gap = parts[i + 1]; rows = []
            for s in re.split(r'(?<=[.!?…。！？])\s+', parts[i]):
                while len(s) > PIECE:                            # a sentence without an end
                    at = s.rfind(' ', PIECE // 2, PIECE); at = at if at > 0 else PIECE; rows.append(s[:at]); s = s[at:].lstrip()
                if rows and len(rows[-1]) + 1 + len(s) <= PIECE:
                    rows[-1] += ' ' + s
                else:
                    rows.append(s)
            rows = [[r, ' '] for r in rows]; rows[-1][1] = gap
            if out and len(rows) == 1 and not _program(out[-1][0]) and len(out[-1][0]) + len(out[-1][1]) + len(rows[0][0]) <= PIECE:
                out[-1] = [out[-1][0] + out[-1][1] + rows[0][0], gap]            # short lines go together: one line alone says little
            else:
                out += rows
    return out


def _program(text):
    return text.startswith('```')


def _numbers(text):
    """The numbers of a text, in one form for all ways of writing them: 1.250,50 and 1,250.50 and ١٢٥٠٫٥٠ are the same. Left out is what may become a word or change its form: numbers up to twelve, the day and the month of a date, the hour of a time."""
    text = ''.join(str(unicodedata.digit(c)) if c.isdigit() and not c.isascii() and unicodedata.digit(c, None) is not None else c for c in text)
    text = re.sub(r'(?<!\d)(?<!\d[.,:/-])\d{1,3}(?:[.,\' \u066c\u2019\u2009\u202f\u00a0]\d{3})+(?!\d)', lambda m: re.sub(r'\D', '', m.group(0)), text); out = []
    for m in re.finditer(r'\d+(?:([.:/-])\d+)*', text):
        rows = re.findall(r'\d+', m.group(0)); loose = len(rows) > 2 or ':' in m.group(0)
        out += [x for x in rows if len(x) > 1 and int(x) > (31 if loose else 12)]
    return collections.Counter(out)


def fault(text, said, code):
    """What is wrong with the translation of one piece, as far as code can see it; '' when nothing is."""
    if not re.search(r'\w', said):
        return 'empty'
    letters = re.findall(r'[^\W\d_]', said); script = LANGUAGES[code][2]; alphabet = '[' + _LETTERS.get(script, 'A-Za-z\u00c0-\u024f\u1e00-\u1eff') + ']'
    if script != '*' and len(letters) >= 6 and sum(re.match(alphabet, c) is not None for c in letters) < 0.5 * len(letters):
        return 'letters'
    flat = lambda t: ' '.join(re.findall(r'\w+', t.lower()))
    if flat(said) == flat(text) and len(text.split()) >= 4:
        return 'same'
    if _left(text, said, code):
        return 'left'
    if len([x for x in said.split('\n') if x.strip()]) != len([x for x in text.split('\n') if x.strip()]):
        return 'lines'
    if _numbers(text) - _numbers(said):
        return 'numbers'
    k = len(said) / max(1, len(text)); return 'length' if len(text) >= 40 and not (0.12 if script in ('han', 'kana', 'hangul') else 0.4) <= k <= 3 else ''


def _before(core):
    """The text the owner had translated a moment ago, for "and into Italian?". '' when the talk was about something else."""
    import native_team as team
    rows = [(q, a) for _, q, a, _ in team._turns(core) if a]
    for n, (q, _) in enumerate(rows):
        x = asked(q)
        if x is None:
            return ''
        if x['t'] is not None:
            return x['t'] or (rows[n + 1][1] if n + 1 < len(rows) else '')
    return ''


def _herself(text, to, leader):
    """A short sentence her own model translates as well as the translator. Then no other model is loaded for it."""
    return len(text) < SHORT and (leader or {}).get('size', 0) >= STRONG and _tongue(text) != '' and all(c in NEAR for c in to)


def lay(core, text, able, leader=None):
    """The state of the translation the owner asks for, or None: the message asks for none, no translator is on this phone, a dictionary of hers knows the word, or her own model does it as well."""
    import native_team as team
    guest = next((g for g in able if fits(g)), None); x = asked(text, native_english.language() == 'de') if guest else None
    if not x:
        return None
    t = x['t'] if x['t'] else _before(core) if x['t'] is None else next((a for _, _, a, _ in team._turns(core) if a), '')
    if not x['t']:
        t = re.split(r'\n\s*\n(?=(?:Sources|Quellen)\b)', t)[0]          # the addresses below an answer are no text
    elif len(t.split()) <= 4:
        import native_books as books
        try:
            if books._word(core, text)[1]:                           # a dictionary says it with its article, its plural and more than one meaning
                return None
        except Exception:
            pass
    return plan(t, x['to'], guest) if re.search(r'[^\W\d_]', t) and not _herself(t, x['to'], leader) else None


def plan(text, to, guest, now=None):
    """The state of a new translation: one job for every piece and language."""
    now = int(now if now is not None else time.time()); de = native_english.language() == 'de'; all_ = cut(text); pieces = []; n = 0
    for p in all_:
        n += len(p[0]) + len(p[1])
        if pieces and n > MOST // len(to):
            break
        pieces.append(p)
    return {'job': 'translate', 'by': 'owner', 'q': text[:200], 'de': de, 't': now, 'seed': now % 90000 + 1, 'to': to, 'short': len(pieces) < len(all_), 'jobs': [[c, p, gap] for c in to for p, gap in pieces], 'got': [], 'again': [], 'odd': [], 'guest': {k: guest[k] for k in ('id', 'label', 'family')}, 'why': '', 'ms': 0, 'tokens': 0}


def step(o):
    """The next piece for the translator, or None when all are there."""
    while len(o['got']) < len(o['jobs']) and _program(o['jobs'][len(o['got'])][1]):
        o['got'].append(o['jobs'][len(o['got'])][1])
    n = len(o['got'])
    if o['why'] or n >= len(o['jobs']):
        return None
    code, text, _ = o['jobs'][n]; en, de = LANGUAGES[code][:2]; many = len(o['jobs']) > 1; room = min(1400, 80 + 2 * len(text))
    # It was trained without a word before the task. The engine wants one, so it gets a space: that was measured, too.
    return {'op': 'ask', 'who': 'guest', 'guest': o['guest']['id'], 'system': ' ', 'prompt': 'Translate the following text into %s. Note that you should only output the translated result without any additional explanation:\n\n%s' % (en, text), 'grammar': '', 'tokens': room, 'seconds': 180 + room,
            'temperature': 0.5 if o['again'] else 0.2, 'seed': o['seed'] + 7919 * n + (31 if o['again'] else 0), 'think': 0,
            'line': ('Writing it in %s%s…' % (en, ', part %d of %d' % (n + 1, len(o['jobs'])) if many else ''), 'Schreibe es auf %s%s…' % (de, ', Teil %d von %d' % (n + 1, len(o['jobs'])) if many else ''))}


def take(o, data):
    """What the translator wrote for this piece. A piece with a fault is written once more; of the two the better one stays."""
    for key, name in (('ms', 'millis'), ('tokens', 'tokens')):
        v = data.get(name); o[key] += v if type(v) is int and 0 <= v < 3600000 else 0
    if data.get('failed'):
        o['why'] = str(data['failed'])[:20]; return
    n = len(o['got']); code, text, gap = o['jobs'][n]; said = str(data.get('text') or '').strip()[:8000]; bad = fault(text, said, code)
    if bad and not o['again']:
        o['again'] = [said, bad]; return
    if bad:
        rank = ('', 'length', 'left', 'numbers', 'lines') + _HEAVY[::-1]; said, bad = min(([said, bad], o['again']), key=lambda x: rank.index(x[1]))
    o['again'] = []; rows = re.split(r'(\s*\n\s*)', text)
    if bad == 'lines' and len(rows) > 1:                                         # it has melted lines together: then one after the other
        o['jobs'][n:n + 1] = [[code, rows[i], rows[i + 1] if i + 1 < len(rows) else gap] for i in range(0, len(rows), 2)]; return
    o['got'].append(said)
    if bad:
        o['odd'].append([n, bad])


def outcome(o):
    """The end: {'no': True} when her own model has to do it, otherwise the text. What code found odd is said below it."""
    lost = [n for n, bad in o['odd'] if bad in _HEAVY]
    if not o['got'] or 4 * len(lost) > len(o['got']):
        return {'no': True}
    o['got'] = [o['jobs'][n][1] if n in lost else said for n, said in enumerate(o['got'])]
    w = lambda en, de: de if o['de'] else en; k = 1 if o['de'] else 0; texts = []
    for c in o['to']:
        t = ''.join(said + gap for (code, _, gap), said in zip(o['jobs'], o['got']) if code == c).strip()
        if t:
            texts.append(t if len(o['to']) == 1 else '**%s**\n%s' % (LANGUAGES[c][k], t))
    text = '\n\n'.join(texts)
    if o['why']:
        text += '\n\n(' + w('This is only a part. I had to stop: ', 'Das ist nur ein Teil. Ich musste aufhören: ') + {'memory': w('too little free memory', 'zu wenig freier Speicher'), 'stopped': w('the phone got too warm', 'das Handy wurde zu warm'), 'time': w('it took too long', 'es hat zu lange gedauert')}.get(o['why'], w('it did not work', 'es hat nicht geklappt')) + '.)'
    elif lost:
        text += '\n\n(' + w('One part did not work. It stands there as in your text.', 'Ein Teil hat nicht geklappt. Er steht da wie in deinem Text.') + ')'
    elif o['short']:
        text += '\n\n(' + w('This is the beginning. The whole text is too long for one message.', 'Das ist der Anfang. Der ganze Text ist zu lang für eine Nachricht.') + ')'
    elif any(bad == 'numbers' for _, bad in o['odd']):
        text += '\n\n(' + w('Please check the numbers. At least one is not the same as in your text.', 'Bitte prüf die Zahlen. Mindestens eine ist nicht dieselbe wie in deinem Text.') + ')'
    elif any(bad == 'left' for _, bad in o['odd']):
        text += '\n\n(' + w('Please look over it. A few words may still stand there in the old language.', 'Bitte sieh noch einmal darüber. Ein paar Wörter stehen vielleicht noch in der alten Sprache da.') + ')'
    elif o['odd']:
        text += '\n\n(' + w('Please look over it. In one place a part may be missing.', 'Bitte sieh noch einmal darüber. An einer Stelle könnte etwas fehlen.') + ')'
    return {'op': 'done', 'end': 'translated', 'text': text, 'answer': text, 'origin': 'Team · ' + o['guest']['label'], 'sent': '', 'look': '', 'ms': o['ms']}
