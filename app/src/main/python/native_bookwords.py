"""Update 78: questions about a word: what it means, what it is called in another language, its forms, words like it, its opposite, where it comes from.
A dictionary (Wiktionary) on the card answers them. The page of the word is opened directly, only the lines that were asked for are taken, and code
writes the answer: nothing can be made up, and nobody waits for a model."""
import re

import native_bookfind as find
import native_booktext as booktext
import native_zim as zim

# Each language as a German and as an English dictionary calls it.
TONGUES = {c: tuple(n.split()) for c, n in (line.split(':') for line in '''de:Deutsch German|en:Englisch English|fr:Französisch French|es:Spanisch Spanish|it:Italienisch Italian|pt:Portugiesisch Portuguese|nl:Niederländisch Dutch|pl:Polnisch Polish
ru:Russisch Russian|tr:Türkisch Turkish|uk:Ukrainisch Ukrainian|cs:Tschechisch Czech|da:Dänisch Danish|sv:Schwedisch Swedish|no:Norwegisch Norwegian|fi:Finnisch Finnish|hu:Ungarisch Hungarian|el:Griechisch Greek|la:Latein Latin
ar:Arabisch Arabic|zh:Chinesisch Chinese|ja:Japanisch Japanese|ko:Koreanisch Korean|ro:Rumänisch Romanian|hr:Kroatisch Croatian|sr:Serbisch Serbian|bs:Bosnisch Bosnian|bg:Bulgarisch Bulgarian|sk:Slowakisch Slovak|sl:Slowenisch Slovene
sq:Albanisch Albanian|he:Hebräisch Hebrew|fa:Persisch Persian|hi:Hindi Hindi|vi:Vietnamesisch Vietnamese|id:Indonesisch Indonesian|th:Thailändisch Thai|eo:Esperanto Esperanto|is:Isländisch Icelandic|ga:Irisch Irish|lt:Litauisch Lithuanian
lv:Lettisch Latvian|et:Estnisch Estonian|ca:Katalanisch Catalan|ku:Kurdisch Kurdish'''.replace('\n', '|').split('|'))}
_SAID = {n.lower(): c for c, names in TONGUES.items() for n in names} | {'holländisch': 'nl', 'lateinisch': 'la', 'mandarin': 'zh', 'farsi': 'fa', 'slovenian': 'sl'}
_GERMAN_SAID = {names[0].lower() for names in TONGUES.values()} - {'hindi', 'esperanto'}
_ONLY = [(re.compile(r'(?i)\b(?:' + a + ')'), re.compile(r'(?i)' + b)) for a, b in ((r'past|präteritum|partizip|vergangenheit|konjug', r'^verb|[^d]verb'), (r'comparative|superlative|steiger|komparativ|superlativ', 'adjecti|adjekti|adverb'), (r'(?:trennt|getrennt|schreib|spell|silbentrennung|worttrennung|hyphenat|syllable)', '.'), (r'plural|mehrzahl|genitiv|artikel|der|die|das', 'noun|substantiv|name'))]
_NAMED = re.compile(r'(?i)\b(?:wort(?:es|s|e)?|begriffs?|fremdwort|abkürzung|verb|adjektiv|word|term|abbreviation|acronym)\s+$')
_POINTS = frozenset('das dies diese dieser dieses dem den der die es er sie ihm ihr ihnen etwas was alles nichts so that this it them those these something everything what'.split())
_SAME = frozenset('nochmal nochmals einmal bitte please again gleiche selbe same ganze whole text satz sentence antwort answer message nachricht alles everything mir me'.split())
_SPLIT = re.compile(r'(?i)\b(?:trennt|getrennt|silben|silbentrennung|worttrennung|hyphenat\w+|syllables?)\b')
_ALSO = {'hr': ('Serbo-Croatian',), 'sr': ('Serbo-Croatian',), 'bs': ('Serbo-Croatian',)}          # the English dictionary keeps them together

_L = r'(?P<l>' + '|'.join(sorted(map(re.escape, _SAID), key=len, reverse=True)) + r')(?:e[nrsm]?)?'
_W = r'''[„“”"»«'‚‘’]*(?P<w>[^?!;:\n„“”"»«]{1,60}?)["“”»«'’‘]*'''
_THE = r'(?:(?:der|die|das|den|dem|ein|eine|einen|the|a|an|zu|to)\s+)?'
_MARK = r'(?:(?:das|dem|des|die|der|the|ein|eine)\s+)?(?:wort(?:es|s|e)?|begriffs?|ausdrucks?|fremdwort|abkürzung|word|term|phrase|abbreviation|acronym)\s+'
# The language of the question, what is asked, whether the sentence can only mean this, and how it is said.
_RULES = [(tongue, what, sure, re.compile('(?i)^' + rule.replace('<L>', _L).replace('<W>', _W).replace('<THE>', _THE).replace('<MARK>', '(?:' + _MARK + ')') + r'\W*$')) for tongue, what, sure, rule in (
    ('de', 'tongue', True, r'(?:wie|was)\s+(?:sagt|nennt|sage|nenne)\s+(?:man|ich)\s+<MARK>?<THE><W>\s+(?:auf|in|im)\s+<L>'),
    ('de', 'tongue', True, r'(?:was|wie)\s+(?:heißt|heisst|heißen|lautet|bedeutet)\s+(?:denn\s+|eigentlich\s+)?<MARK>?<THE><W>\s+(?:denn\s+|eigentlich\s+)?(?:auf|in|im)\s+<L>'),
    ('de', 'tongue', False, r'(?:was|wie)\s+ist\s+<MARK>?<THE><W>\s+auf\s+<L>'),
    ('de', 'tongue', True, r'(?:(?:was|wie)\s+(?:ist|heißt|lautet)\s+)?(?:(?:das|die|der|ein)\s+)?<L>\s+(?:wort|übersetzung|begriff|bezeichnung|ausdruck|vokabel|name)\s+(?:für|von)\s+<MARK>?<THE><W>'),
    ('de', 'tongue', True, r'übersetz\w*\s+(?:mir\s+|bitte\s+|mal\s+)*<MARK>?<THE><W>\s+(?:bitte\s+)?(?:ins|auf|nach|in)\s+<L>'),
    ('en', 'tongue', True, r'how\s+(?:do|would|can|should)\s+(?:you|i|we|they)\s+say\s+<MARK>?<THE><W>\s+in\s+<L>'),
    ('en', 'tongue', True, r"(?:what(?:['’]s|\s+is)\s+)?(?:the\s+)?<L>\s+(?:word|translation|term|name)\s+(?:for|of)\s+<MARK>?<THE><W>"),
    ('en', 'tongue', False, r"what(?:['’]s|\s+is|\s+are)\s+<MARK>?<THE><W>\s+(?:called\s+)?in\s+<L>"),
    ('en', 'tongue', True, r'translate\s+(?:please\s+)?<MARK>?<THE><W>\s+(?:to|into|in)\s+<L>'),
    ('', 'tongue', False, r'(?!(?:wie|was|wer|wo|wann|warum|wieso|how|what|who|when|where|why|sag\w*|say|speak|sprich|rede|talk|antworte\w*|answer|reply|schreib\w*|write|erklär\w*|explain|erzähl\w*|tell|mach\w*|make|sing\w*|lies|read|bitte|please|kannst|kann|can|could|do|does|is|are|ist|sind|und|and|alles|everything|nochmal|again)\b)<THE><W>\s+(?:auf|in|ins)\s+<L>'),
    ('de', 'meaning', False, r'was\s+(?:bedeutet|heißt|heisst|bedeuten|besagt)\s+(?:denn\s+|eigentlich\s+|genau\s+)*<MARK>?<THE><W>(?:\s+(?:eigentlich|genau|denn))?'),
    ('de', 'meaning', False, r'was\s+(?:versteht|meint)\s+man\s+(?:unter|mit)\s+<MARK>?<THE><W>'),
    ('de', 'meaning', False, r'(?:was\s+ist\s+)?(?:die\s+)?(?:bedeutung|definition)\s+(?:(?:von|vom)\s+<MARK>?<THE>|<MARK>)<W>'),
    ('en', 'meaning', False, r'what\s+(?:does|do)\s+<MARK>?<THE><W>\s+(?:mean|stand\s+for|signify)'),
    ('en', 'meaning', False, r"(?:what(?:['’]s|\s+is)\s+)?(?:the\s+)?(?:meaning|definition)\s+of\s+<MARK>?<THE><W>"),
    ('en', 'meaning', False, r'define\s+<MARK>?<THE><W>'),
    ('de', 'forms', True, r'(?:(?:was|wie)\s+(?:ist|lautet|heißt)\s+|wie\s+bildet\s+man\s+)?(?:der\s+|die\s+|den\s+|das\s+)?(?:plural|mehrzahl|genitiv|präteritum|partizip(?:\s+(?:ii|2|perfekt))?|vergangenheit(?:sform)?|steigerung|komparativ|superlativ|konjugation|deklination)\s+(?:(?:von|zu|vom)\s+<MARK>?<THE>|<MARK>)<W>'),
    # "Wie trennt man Müll?" and "Wie steigert man die Ausdauer?" are no questions about a word.
    ('de', 'forms', False, r'wie\s+(?:steigert|konjugiert|dekliniert)\s+man\s+<W>'),
    ('de', 'forms', False, r'wie\s+wird\s+<W>\s+(?:gesteigert|konjugiert|dekliniert)'),
    ('de', 'forms', True, r'wie\s+(?:steigert|konjugiert|dekliniert|beugt|trennt)\s+man\s+(?:das\s+(?:verb|adjektiv|substantiv)\s+|<MARK>)<W>'),
    ('de', 'forms', True, r'wie\s+wird\s+(?:das\s+(?:verb|adjektiv|substantiv)\s+|<MARK>)<W>\s+(?:gesteigert|konjugiert|dekliniert|gebeugt|getrennt|geschrieben)'),
    ('de', 'forms', True, r'wie\s+(?:schreibt|buchstabiert)\s+man\s+<MARK><W>'),
    ('de', 'forms', False, r'(?:(?:was|wie)\s+ist\s+)?(?:die\s+)?(?:silbentrennung|worttrennung)\s+(?:(?:von|bei)\s+<MARK>?<THE>|<MARK>)<W>'),
    ('en', 'forms', True, r'how\s+(?:do|would)\s+(?:you|i|we)\s+(?:conjugate|hyphenate|spell)\s+<MARK>?<THE><W>'),
    ('de', 'forms', True, r'(?:heißt\s+es\s+|ist\s+es\s+|sagt\s+man\s+)?(?:der|die|das)(?:,?\s+(?:oder\s+)?(?:der|die|das)){1,2}\s+<W>'),
    ('de', 'forms', True, r'(?:welchen\s+artikel\s+hat|was\s+ist\s+der\s+artikel\s+von|welcher\s+artikel\s+(?:gehört|passt)\s+zu)\s+<MARK>?<W>'),
    ('en', 'forms', True, r"(?:what(?:['’]s|\s+is)\s+)?(?:the\s+)?(?:plural|past\s+tense|past\s+participle|comparative|superlative)(?:\s+form)?\s+(?:of|for)\s+<MARK>?<THE><W>"),
    ('de', 'like', True, r'(?:(?:was|welche|nenne?|gib|wie)\s+(?:\w+\s+){0,3}?)?(?:ein\s+|das\s+)?(?:synonym\w*|andere[sn]?\s+w(?:ort|örter))\s+(?:für|von|zu)\s+<MARK>?<THE><W>'),
    ('en', 'like', True, r"(?:(?:what(?:['’]s|\s+is|\s+are)|give|name|find)\s+(?:\w+\s+){0,3}?)?(?:a\s+|the\s+)?(?:synonyms?|another\s+word|other\s+words?)\s+(?:for|of)\s+<MARK>?<THE><W>"),
    ('de', 'opposite', True, r'(?:was\s+ist\s+)?(?:das\s+|ein\s+)?(?:gegenteil|gegenwort|antonym)\s+(?:von|zu|für|vom)\s+<MARK>?<THE><W>'),
    ('en', 'opposite', True, r"(?:what(?:['’]s|\s+is)\s+)?(?:the\s+|an\s+)?(?:opposite|antonym)\s+(?:of|for)\s+<MARK>?<THE><W>"),
    ('de', 'origin', True, r'woher\s+(?:kommt|stammt)\s+<MARK><W>'),
    ('de', 'origin', True, r'(?:was\s+ist\s+)?(?:die\s+|der\s+)?(?:herkunft|ursprung)\s+<MARK><W>'),
    ('de', 'origin', True, r'(?:die\s+)?etymologie\s+(?:von\s+)?<MARK>?<THE><W>'),
    ('en', 'origin', True, r'where\s+(?:does|did)\s+<MARK><W>\s+come\s+from'),
    ('en', 'origin', True, r"(?:what(?:['’]s|\s+is)\s+)?(?:the\s+)?(?:etymology\s+of\s+<MARK>?|origin\s+of\s+<MARK>)<THE><W>"),
)]


class Asked:
    """A question about a word: which word, what about it, in which language, and whether nothing else can be meant."""
    __slots__ = ('word', 'what', 'tongue', 'sure', 'german', 'only', 'split')

    def __init__(self, word, what, tongue, sure, german, only=None, split=False):
        self.word, self.what, self.tongue, self.sure, self.german, self.only, self.split = word, what, tongue, sure, german, only, split


def asked(text):
    """The question about a word, or None when it is another question."""
    said = find.core_of(' '.join(str(text or '').split()))
    if len(said) > 160:
        return None
    for language, what, sure, rule in _RULES:
        m = rule.match(said)
        if not m:
            continue
        word, quoted = m['w'].strip(' .,'), re.search(r'[„“”"»«‚‘]', said) is not None
        words = word.split()
        named = _NAMED.search(said[:m.start('w')])                      # "die Abkürzung usw.", "the word it"
        if not 1 <= len(words) <= 4 or not re.search(r'[^\W\d_]', word) or not quoted and not named and all(w.lower() in (_POINTS if sure else find.LIGHT) for w in words):
            continue                             # "What does that mean?" asks about something said before
        if not quoted and re.match(r'(?i)(?:this|that|these|those|diese[rmsn]?|jene[rmsn]?)\s+\w', word):
            continue                             # and so does "Was besagt dieses Modell?", "What does this word mean?"
        if len(words) > 1 + (words[0].lower() == 'sich') and rule.pattern.startswith('(?i)^wie') and what == 'forms' and not named or re.match(r'(?i)wie\s+(?:steigert|wird)\b', said) and not named and word[:1].isupper():
            continue                             # "Wie steigert man Umsatz und Gewinn?"
        tongue = _SAID.get(m['l'].lower(), '') if 'l' in rule.groupindex and m['l'] else ''
        german = language == 'de' if language else bool(re.search(r'(?i)\b(?:auf|ins)\b', said)) or m['l'].lower() in _GERMAN_SAID
        if not language and any(w.lower() in _SAME for w in words):
            continue                             # "Das nochmal auf Deutsch": the answer before, not a word
        frame = said[:m.start('w')] + ' ' + said[m.end('w'):]            # the words around the asked word, not the word itself
        return Asked(word, what, tongue, sure, german, next((kinds for asks, kinds in _ONLY if asks.search(frame)), None) if what == 'forms' else None, what == 'forms' and bool(_SPLIT.search(frame)))
    return None


# ---- the page of a word ----------------------------------------------------------------------------------------------

_LABELS = {'bedeutungen': 'meaning', 'bedeutung': 'meaning', 'grammatische merkmale': 'meaning', 'herkunft': 'origin', 'synonyme': 'like', 'sinnverwandte wörter': 'like', 'gegenwörter': 'opposite', 'antonyme': 'opposite', 'worttrennung': 'forms', 'nebenformen': 'other',
           'alternative schreibweisen': 'other', 'abkürzungen': 'other', 'aussprache': 'other', 'oberbegriffe': 'other', 'unterbegriffe': 'other', 'beispiele': 'other', 'redewendungen': 'other', 'sprichwörter': 'other', 'charakteristische wortkombinationen': 'other', 'wortbildungen': 'other',
           'verkleinerungsformen': 'other', 'weibliche wortformen': 'other', 'männliche wortformen': 'other', 'koseformen': 'other', 'anmerkung': 'other', 'anmerkungen': 'other', 'in kurzform': 'other', 'teilbegriffe': 'other'}
_CHAPTERS = {'synonyms': 'like', 'antonyms': 'opposite', 'translations': 'translations', 'übersetzungen': 'translations', 'declension': 'forms', 'conjugation': 'forms', 'inflection': 'forms'}
_KINDS = re.compile(r'(?i)^(?:(?:proper |common )?noun|verb|adjective|adverb|pronoun|preposition|conjunction|interjection|numeral|determiner|article|particle|(?:prepositional )?phrase|proverb|prefix|suffix|idiom|contraction|letter|symbol|abbreviation|initialism|acronym|postposition|participle|affix)(?: \d+)?$')
_CODE = re.compile(r'\s*(?:\(\s*(?:→\s*)?[a-z]{2,3}\s*\)|→\s*[a-z]{2,3}\b)|\s*\(deprecated[^()]{0,80}\)')
_CARE = re.compile(r'(?i)^(?:diese[rmsn]? (?:eintrag|abschnitt|seite)|in diesem eintrag|this (?:entry|etymology|section|page)) .{0,60}(?:bedarf|fehl|needs?|lacks?|missing|incomplete)')          # notes of the writers to each other
_BESIDE = re.compile(r'(?i)^(?:anmerkung|nicht mehr gültige|veraltete|alte|alternative|schweizer|österreichische) .{0,80}(?:schreib|bemerk|komposit|form|recht|ausspr)|^anmerkung')
_NYMS = re.compile(r'(?i)^(synonym|antonym)s?:\s*')
_GERMAN_NAMES = frozenset(names[0] for names in TONGUES.values()) - {'Hindi', 'Esperanto'}


class Sense:
    """One word of one language and one kind, for example "Substantiv, m" of "Apfel (Deutsch)"."""

    def __init__(self, tongue, kind, origin=()):
        self.tongue, self.kind, self.said = tongue, kind, {'origin': list(origin)} if origin else {}

    def add(self, group, row):
        rows = self.said.setdefault(group, [])
        if len(rows) < (400 if group == 'translations' else 60):
            rows.append(row)


def senses(page):
    """The parts of a dictionary page, in German and in English dictionaries."""
    out, now, group, origin, tongue = [], None, '', [], ''
    for b in page.blocks:
        if b[0] == 'h':
            name, low, group = b[2], b[2].lower(), ''
            if b[1] <= 2:
                m = re.search(r'\(([^()]+)\)$', name)
                tongue, now, origin = (m[1] if m else name), None, []
            elif low in _CHAPTERS:
                group = _CHAPTERS[low]
            elif low.startswith('etymology'):
                origin, group, now = [], 'origin', None
            elif _KINDS.match(name) or tongue in _GERMAN_NAMES and b[1] == 3:
                now = Sense(tongue, re.sub(r' \d+$', '', name), origin)
                out.append(now)
                group = 'meaning' if _KINDS.match(name) else 'forms'
            else:
                group = 'other'
            continue
        text = ': '.join(p for p in b[1:3] if p) if b[0] == 'f' else '; '.join(c for c in b[1] if c) if b[0] == 't' else b[1]
        depth = len(text) - len(text.lstrip(booktext.DEEPER))
        text = _CODE.sub('', text.lstrip(booktext.DEEPER)).strip()
        if _CARE.match(text):
            continue
        if group == 'origin' and now is None:
            origin.append(text)
            continue
        if now is None:
            continue
        if b[0] == 't' and group in ('meaning', 'forms'):
            now.add('forms', (list(b[1]), bool(b[2])))                  # the table beside a verb or an adverb is no meaning
            continue
        label = _LABELS.get(text.rstrip(': ').lower()) or ('other' if _BESIDE.match(text) else None) if text.endswith(':') and b[0] in 'pl' else None
        if label:
            group = label
        elif group == 'translations':
            now.add(group, (depth, b[0], text))
        elif group == 'meaning' and b[0] == 'p' and 'meaning' not in now.said:
            now.add('forms', text)                                      # "house (plural houses)" above the meanings
        elif group == 'meaning' and depth:
            if m := _NYMS.match(text):                                  # below a meaning stand examples, and sometimes words like it
                now.add('like' if m[1].lower() == 'synonym' else 'opposite', text[m.end():])
        elif group and group != 'other' and text:
            now.add(group, text)
    return out


# ---- the answer ------------------------------------------------------------------------------------------------------

def _pages(one, word):
    """The pages a word can stand on: as it was typed, small, with a capital letter, with ä for ae."""
    book, seen, line = one.book, set(), word.replace(' ', '_')
    for path in dict.fromkeys([line, line.lower(), line[:1].upper() + line[1:], line + '.'] + find.spellings(word)):
        entry = book.follow(book.find(path))
        if entry and entry.number not in seen and book.mime(entry).startswith('text/html'):
            seen.add(entry.number)
            yield entry


def _in(rows, code, german):
    """The translations into one language: [(which meaning, the words)]."""
    names, out, head, taking = (TONGUES[code][not german],) + (() if german else _ALSO.get(code, ())), [], '', None
    for depth, kind, text in rows:
        if kind == 'p':
            head, taking = text[:120], None
            continue
        if head.startswith('Translations to be checked') or '(please verify)' in text:
            continue                                                    # the dictionary itself does not trust these
        m = re.match(r'([^:]{2,40}):\s*(.*)$', text)
        if taking is not None and depth > taking:
            out.append((head, text))                                    # "Chinese:" and below it "Mandarin: …"
        elif m and re.sub(r'\s*\(.*$', '', m[1]) in names:
            taking = None if m[2] else depth
            if m[2]:
                out.append((head, m[2]))
        else:
            taking = None
    return [o for o in out if o[1].startswith('Mandarin')] or out if code == 'zh' else out


def _numbered(text):
    """"[1] apple; [2] apple tree" as [('1', 'apple'), ('2', 'apple tree')]."""
    parts = re.split(r'(?:^|(?<=[\s;,]))\[([\d ,–a-z-]{1,12})\]\s*', text)
    return [(n.strip(), w.strip(' ;,')) for n, w in zip(parts[1::2], parts[2::2]) if w.strip(' ;,')] if len(parts) > 2 else [('', text.strip(' ;,'))]


def _short(text, most):
    text = re.sub(r'\s*\[(?:\d+|…)\](?=[\s,.;)]|$)', '', text).strip()
    return text if len(text) <= most else text[:most].rsplit(' ', 1)[0].rstrip(' ,;:(') + ' …'


def _translated(sense, code, german):
    """Lines like "apple – Botanik: rundlich-ovale, essbare Frucht"."""
    means = {n: t for m in sense.said.get('meaning', ()) for n, t in _numbered(m) if n}
    out = []
    for head, words in _in(sense.said.get('translations', ()), code, german):
        for number, text in _numbered(words):
            of = re.match(r'\[(\d+)\]', head)
            why = means.get(number or (of[1] if of else ''), '') or re.sub(r'^\[[^\]]*\]\s*', '', head).split(' — see')[0]
            row = '**' + _short(text, 120) + '**' + (' – ' + _short(why, 90) if why else '')
            if row not in out:
                out.append(row)
    return out[:5]


def _verb(rows):
    """The table of a verb in short lines: "Präsens: ich laufe, du läufst, er/sie/es läuft"."""
    out, names, time = {}, [], ''
    for cells, head in rows:
        if head:
            names = cells
        elif names[:2] == ['Perfekt', 'Partizip II'] and cells:
            out['Partizip II'] = [cells[0] + (' (mit ' + cells[1].replace(', ', ' oder ') + ')' if len(cells) > 1 else '')]
        elif names[-1:] == ['Wortform'] and len(cells) > 1:
            time = cells[0] if len(cells) > 2 else time
            who, form = cells[-2].replace(', ', '/'), cells[-1]
            out.setdefault(time, []).append(form + ' (' + who + ')' if who in ('Singular', 'Plural') else who + ' ' + form)
    return [time + ': ' + ', '.join(forms) for time, forms in out.items()]


def _forms(sense, split=False):
    """The forms of a word in one to six lines: "Singular: der Apfel, Plural: die Äpfel". split: only the line with its syllables."""
    rows = sense.said.get('forms', ())
    if split:
        return [_short(row, 200) for row in rows if isinstance(row, str) and '·' in row][:1]
    if any(not isinstance(row, str) and row[1] and 'Wortform' in row[0] for row in rows):
        return (_verb([row for row in rows if not isinstance(row, str)]) + [_short(row, 200) for row in rows if isinstance(row, str) and '·' in row][:1])[:6]
    out, names = [], []
    for row in rows:
        if isinstance(row, str):
            out.append(_short(row, 200))
            continue
        cells, head = row
        if head:
            names = cells
            continue
        cells = [''] * max(0, len(names) - len(cells)) + cells
        told = [(names[i] + ': ' if i < len(names) and names[i] else '') + c for i, c in enumerate(cells) if c and i]
        if cells[0] and cells[0].lower() != 'nominativ':
            told = [cells[0] + ' – ' + ', '.join(told)] if told else [cells[0]]
        out.append(', '.join(told))
    return [o for o in out if o][:6]


def _lines(sense, group, most):
    rows, out = [r for r in sense.said.get(group, ()) if isinstance(r, str)], []
    for row in rows[:most]:
        number = re.match(r'\[([\d ,–a-z-]{1,12})\]\s*', row)
        out.append((number[1] + '. ' if number and number[1].isdigit() else '• ' if len(rows) > 1 else '') + _short(row[number.end():] if number else row, 260))
    return [o for o in out if o.strip(' •')]


def _of(sense, ask, german_book):
    """What this part of the page says about what was asked, as lines."""
    home = TONGUES['de' if german_book else 'en'][not german_book]
    if ask.what == 'tongue':
        if TONGUES[ask.tongue][not german_book] == home:
            return _lines(sense, 'meaning', 5) if sense.tongue != home else []          # a foreign word in a dictionary of my language: its meaning is the translation
        return _translated(sense, ask.tongue, german_book) if sense.tongue == home else []
    if ask.what == 'forms':
        return _forms(sense, ask.split) if ask.only is None or ask.only.search(sense.kind) else []
    return _lines(sense, ask.what, 6 if ask.what == 'meaning' else 4)


_TITLES = {'like': ('Ähnliche Wörter', 'Words like it'), 'opposite': ('Gegenteil', 'Opposite'), 'origin': ('Herkunft', 'Origin'), 'forms': ('Formen', 'Forms'), 'meaning': ('Bedeutung', 'Meaning')}


_KIND_NAMES = (('Noun', 'Substantiv'), ('Proper noun', 'Eigenname'), ('Adjective', 'Adjektiv'), ('Pronoun', 'Pronomen'), ('Conjunction', 'Konjunktion'), ('Phrase', 'Redewendung'), ('Proverb', 'Sprichwort'), ('Abbreviation', 'Abkürzung'), ('Initialism', 'Abkürzung'), ('Numeral', 'Numerale'), ('Article', 'Artikel'))


def _kind(kind, german):
    """"Noun" as "Substantiv" and the other way round; other kinds stay as the dictionary says them."""
    first, comma, rest = kind.partition(',')
    return next((pair[german] for pair in _KIND_NAMES if first == pair[not german]), first) + comma + rest


def look(books, ask):
    """What the dictionaries say: {'title', 'url', 'one', 'parts': [(kind of word, lines)]} or None. books: every dictionary, the best for the question first."""
    names = {n: pair for pair in TONGUES.values() for n in pair} | {'Norwegian ' + n: ('Norwegisch (' + n + ')', 'Norwegian ' + n) for n in ('Bokmål', 'Nynorsk')}
    for one in books:
        german = one.language() == 'de'
        home = TONGUES['de' if german else 'en'][not german]
        for entry in _pages(one, ask.word):
            try:
                source = one.book.data(entry).decode('utf-8', 'replace')
                parts = senses(booktext.read(source, entry.title, True))
                if ask.what == 'tongue' and not any('translations' in s.said for s in parts) and (more := one.book.follow(one.book.find(entry.path + '/translations'))):
                    parts += senses(booktext.read(one.book.data(more).decode('utf-8', 'replace'), entry.title, True))      # long pages keep them on a page of their own
            except zim.Broken:
                continue
            likely = {home: 0, TONGUES['de'][not german]: 1, TONGUES['en'][not german]: 1}                 # a word of my language first, then the two languages of the owner
            out = [(s, rows) for s in sorted(parts, key=lambda s: likely.get(s.tongue, 2)) if (rows := _of(s, ask, german))]
            if ask.what != 'tongue' and any(s.tongue == home for s, _ in out):
                out = [(s, rows) for s, rows in out if s.tongue == home]                                   # what the same letters mean elsewhere is another question
            if not out:
                continue
            lines = [(_kind(s.kind, ask.german) + ('' if s.tongue == home else ', ' + names.get(s.tongue, (s.tongue, s.tongue))[not ask.german]), rows) for s, rows in out[:4]]
            return {'title': entry.title or entry.path.replace('_', ' '), 'url': one.address(entry, source), 'one': one, 'parts': lines}
    return None


def text_of(ask, found):
    """The finished answer for the chat."""
    word, de, parts = found['title'], ask.german, found['parts']
    if ask.what == 'tongue':
        out = ['**' + word + '** ' + ('auf ' if de else 'in ') + TONGUES[ask.tongue][not de] + ':']
    else:
        out = ['**' + word + '** · ' + _TITLES[ask.what][not de]]
    for kind, rows in parts:
        out.append(('\n' if len(parts) > 1 else '') + '*' + kind + '*')
        out += rows if len(rows) == 1 or re.match(r'\d+\.|•', rows[0]) else ['• ' + r for r in rows]
    return '\n'.join(out)


def plain_of(ask, found):
    """The same as one paragraph, for a prompt and for her own work."""
    de = ask.german
    what = ('auf ' if de else 'in ') + TONGUES[ask.tongue][not de] if ask.what == 'tongue' else _TITLES[ask.what][not de]
    body = '; '.join(kind + ': ' + '; '.join(re.sub(r'^\d+\. |^• ', '', r) for r in rows) for kind, rows in found['parts'])
    return ('Das Wort „%s“, %s: %s.' if de else 'The word “%s”, %s: %s.') % (found['title'], what, body.replace('**', '').rstrip('. '))
