"""Update 78: does a page really say this, and about the thing that was asked?

Small models make two mistakes with web pages again and again. Plain code finds both, without asking a model:
  mixed up    the figure stands on a page, but there it belongs to another thing
  compared    all figures are right, but the wrong thing is called the longest, the cheapest or the oldest
"""
import re

_WORD = re.compile(r"[^\W_][\w'’]*", re.U)
# A full stop that ends no sentence: "z. B.", "J. F. Kennedy", "12. April", "Dr.", "ca.". Without this a date or a name was cut in half.
NO_END = r'(?<![\s(.][A-Za-zÄÖÜäöü]\.)(?<![\s(]\d\.)(?<![\s(]\d\d\.)' + ''.join('(?<!' + re.escape(a) + ')' for a in 'bzw. ca. Dr. Mr. Mrs. Ms. St. Nr. No. vgl. Chr. geb. gest. sog. Prof. Mio. Mrd. approx. e.g. i.e. inkl. max. min. vs.'.split())
_SENTENCE = re.compile(r'(?<=[.!?])' + NO_END + r'["”“)]?\s+(?=[^\W\d_a-zäöüß]|["„“(\d])|\n+')
_CITE = re.compile(r'\[[\d,;\s–-]+\]')
_GERMAN = set('wie was der die das den dem ist sind war waren welche welcher welches welchen wann wo wer wen hat haben im am von vom zum zur mit und oder viele viel lange hoch gross groß kostet gibt es ein eine einen einer eines für auf bei nach aus '
              'kann kannst können könnte muss müssen darf dürfen sollte sollten brauche braucht brauchen wird werden wurde wurden ich wir mein meine dein deine nicht kein keine keinen zu beim über unter durch gegen ohne zwischen seit warum wieso weshalb womit wofür woher wohin wem wessen macht mache bedeutet heißt liegt'.split())
_COMMON = set('the and for how who what when where which why does did are was were has have had can could will would many much long high tall deep old large big far fast heavy with from into than that this these those there about year years last first of in on at to is it its a an do be by or '
              'please tell show find know give people number name your you gen und der die das den dem des ein eine einen einer wie was wer wen wem wann wie viele viel lange hoch ist sind war waren hat haben kann kannst bitte sag zeig finde mir ich du es von vom im am in an auf aus bei nach zu zum zur mit für oder als welche welcher welches welchen jahr jahre'.split())
# Words that say what kind of thing it is. In a name they do not tell two things apart: Eiffel Tower, Blackpool Tower.
_KINDS = set('tower bridge lake river mount mountain park museum street road tunnel dam castle palace church cathedral university hospital airport station railway festival glacier island islands bay canyon valley forest sea ocean desert city town village county state war battle act bank group company club football team school college hotel theatre theater building '
             'house square stadium phone galaxy pro max plus ultra mini turm brücke see fluss berg gebirge museum straße strasse tunnel damm talsperre schloss burg palast kirche dom universität krankenhaus flughafen bahnhof bahn festival gletscher insel inseln bucht tal wald meer wüste stadt dorf krieg schlacht gesetz bank gruppe firma verein schule hotel theater gebäude haus platz stadion handy'.split())
_BEFORE = re.compile(r"(?:^|[\s(„“\"])([A-ZÄÖÜ][\w'’]*(?:[- ][A-ZÄÖÜ][\w'’]*)*)[- ]$", re.U)
_NOT_NAMES = set('The A An This That These Those Its Their His Her Our Your My In On At Of And But For From With By As If When While After Before Der Die Das Den Dem Des Ein Eine Einen Einer Sein Seine Ihr Ihre Im Am Auf Aus Bei Mit Von Zum Zur Und Aber Für Als Wenn Nach Vor New Old Another Each Every No One Neue Alte Jede Jeder Jedes Kein Keine First Second Third Last Early'.split())


# In German every noun has a capital letter. These say what is asked, not which thing it is about.
_NOUN = re.compile(r'(?:ung|heit|keit|schaft|tion|tät|nis|zahl|größe|länge|höhe|breite|tiefe|preis|preise|kosten|jahr|jahre|jahren|zeit|meter|metern|gramm|stunden|minuten|sekunden|tage|tagen|wochen|monate|leute|menschen|einwohner|besucher|personen|kinder|frauen|männer|arbeiter|mitglieder|spieler|punkte|tore|stufen|'
                   r'gewicht|alter|fläche|akku|display|bildschirm|kamera|speicher|farbe|namen?|art|arten|teil|teile|grund|gründe|unterschied|ende|anfang|datum|uhrzeit|temperatur|grad|prozent|euro|dollar|geld|strom|energie|leistung|volumen|liter|geburtstag|hauptstadt|land|länder|welt|erde|deutschland|europa|bäume|räume|zimmer|stockwerke|etagen|sorten|werte?|maße|daten)$')


# Words of both languages, and words that only English has: "Who was …?" and "When did he die?" are not German.
_BOTH = {'was', 'war', 'die', 'am', 'hat', 'gross'}
_ENGLISH = set('who what when where which whose why how the is are were does did do of at with from for and he she it they that this there you my your his'.split())


def is_german(text):
    words = [w.lower() for w in _WORD.findall(str(text or ''))]
    english = any(w in _ENGLISH for w in words)
    return sum(w in _GERMAN and not (english and w in _BOTH) for w in words) * 4 >= max(4, len(words))


def sentences(text):
    return [s.strip() for s in _SENTENCE.split(str(text or '')) if s and s.strip()]


def _tokens(text):
    return [t for w in _WORD.findall(str(text or '')) for t in [re.sub(r"['’]s?$", '', w)] if t]


def names(question, rows):
    """The words of the question that name the thing it is about: ['Glen','Alder']. Nothing when there is no name, then nothing is checked."""
    q = str(question or ''); german = is_german(q); body = ' '.join(str(r.get('title', '')) + '. ' + str(r.get('text', '')) for r in rows); there = set(_tokens(body)); titles = {t.lower() for r in rows for t in _tokens(r.get('title', ''))}
    low = {t for t in there if t[:1].islower()}; out = []
    high = titles | {t.lower() for r in rows for s in sentences(r.get('text', '')) for t in _tokens(s)[1:] if t[:1].isupper()}      # the first word of a sentence always has a capital letter
    for i, w in enumerate(_tokens(q)):
        k = w.lower()
        if len(w) < 3 and not re.search(r'\d', w) or k in _COMMON or w.isdigit() or k in [o.lower() for o in out]:
            continue
        capital = w[:1].isupper() and i > 0
        if k in low or not (capital or k in high) or german and k not in titles and _NOUN.search(k):
            continue
        if german and k not in high and not re.search(re.escape(w) + r'-[A-ZÄÖÜ]|\d', q):
            continue                                              # a German noun that stands on no page is no name yet
        out.append(w)
    own = [w for w in out if w.lower() not in _KINDS]
    return own


def _has(words, text):
    return any(re.search(r'(?<!\w)' + re.escape(w) + r"(?:s|['’]s?)?(?!\w)", text, re.I) for w in words)


def _kinds(question, own):
    """The word that stands beside the name and says what it is: 'festival' in 'the Dunenmere festival'."""
    out = set(); words = _tokens(question)
    for i, w in enumerate(words):
        if w in own:
            for j in (i + 1, i - 1):
                if 0 <= j < len(words) and words[j] not in own and words[j].lower() not in _COMMON and len(words[j]) > 2:
                    out.add(words[j].lower())
    return out


def _called(question, own):
    """The thing as the question names it: 'Eiffel Tower' for the word Eiffel."""
    words = [(m.group(0), m.start(), m.end()) for m in _WORD.finditer(question)]; at = [i for i, w in enumerate(words) if re.sub(r"['’]s?$", '', w[0]) in own]
    if not at:
        return ' '.join(own)
    a, z = at[0], at[0]
    while z + 1 < len(words) and (z + 1 in at or words[z + 1][0].lower() in _KINDS) and question[words[z][2]:words[z + 1][1]] in (' ', '-'):
        z += 1
    if a and words[a - 1][0][:1].isupper() and words[a - 1][0].lower() in _KINDS:
        a -= 1
    return question[words[a][1]:words[z][2]]


def rival(sentence, own, kinds):
    """Another thing of the same kind that this sentence talks about, or ''."""
    for k in kinds:
        for m in re.finditer(r'(?<!\w)' + re.escape(k) + r'\w{0,2}(?!\w)', sentence, re.I):
            b = _BEFORE.search(sentence[:m.start()])
            if b:
                said = [t for t in re.split(r'[- ]', b.group(1)) if t not in _NOT_NAMES]
                if said and not _has(own, ' '.join(said)):
                    return ' '.join(said)
            if m.group(0)[:1].isupper() or re.search(r'(?i)(?<!\w)(?:the|der|die|das|dem|den|des)\s$', sentence[:m.start()]):      # Lake Como, the ship Norergate
                a = re.match(r"[ ]([A-ZÄÖÜ][\w'’]+)", sentence[m.end():])
                if a and a.group(1) not in _NOT_NAMES and not _has(own, a.group(1)):
                    return a.group(1)
    return ''


def _places(rows, figures):
    """figure -> [(page number, sentence)] for all pages."""
    out = {}
    for n, r in enumerate(rows, 1):
        for s in sentences(r.get('text', '')) + [str(r.get('title', ''))]:
            for f in figures(s):
                out.setdefault(f, []).append((n, s))
    return out


def belongs(own, kinds, figure, places, rows, said=''):
    """(does a page give this figure for the thing with this name, the best counter-example). said: her sentence; when it names the other thing itself, nothing is mixed up."""
    wrong = None; mention = [_has(own, str(r.get('title', '')) + ' ' + str(r.get('text', ''))) for r in rows]
    for n, s in places.get(figure, ()):
        if _has(own, s):
            return True, None
        other = rival(s, own, kinds); title = str(rows[n - 1].get('title', ''))
        if other and _has(other.split(), said) or said and not mention[n - 1] and _has([t for t in _tokens(title) + _tokens(s) if t[:1].isupper() and len(t) > 2 and t not in _NOT_NAMES and t.lower() not in _KINDS and not _NOUN.search(t.lower())], said):
            return True, None                                     # she gives the figure to the other thing, as the page does
        if not other and (mention[n - 1] or not any(mention)):
            return True, None                                     # "It is 330 metres high" on a page about the thing
        wrong = wrong if wrong and (not other or wrong[2]) else (n, s, other)
    return wrong is None, wrong


# What a figure in metres measures. A small model likes to take the length when the height was asked: both are metres, and both belong to the right thing.
_SIDE = {w: d for d, words in {'length': 'long lang lange langen', 'height': 'high tall above hoch hohe hohen über', 'depth': 'deep below tief tiefe tiefen', 'width': 'wide broad across breit breite breiten', 'thickness': 'thick dick dicke dicken', 'distance': 'away entfernt'}.items() for w in words.split()}
_SIDE_NOUN = {w: d for d, words in {'length': 'length länge gesamtlänge', 'height': 'height altitude elevation höhe gesamthöhe', 'depth': 'depth tiefe', 'width': 'width breadth breite', 'thickness': 'thickness dicke', 'distance': 'distance entfernung'}.items() for w in words.split()}
_ASKS = {w: d for d, words in {'length': 'longest longer länger längste längsten', 'height': 'highest higher tallest taller höher höchste höchsten', 'depth': 'deepest deeper tiefer tiefste tiefsten', 'width': 'widest wider breiter breiteste breitesten'}.items() for w in words.split()}
_HOW = re.compile(r'(?i)\b(?:how|wie)\s+(' + '|'.join(sorted(set(_SIDE) - set('above below across away über entfernt'.split()))) + r')\b')
_NEAR = re.compile(r'([^\W\d_]+)\W*(?:(?:of|is|was|von|ist|war|beträgt|betrug|about|around|approximately|nearly|almost|over|some|etwa|rund|ca|circa|fast|gut|knapp|über|up|to|bis|zu|maximal|maximum)\W+)*$', re.I)


def measures(text, figure, figures):
    """What this figure measures here, by the words right beside it: {'length'}, {'height'} …; empty when nothing says so."""
    out = set()
    for m in _VALUE.finditer(text):
        if figure not in figures(m.group(2)) or _UNITS.get((m.group(4) or '').lower(), ('',))[0] != 'length':
            continue
        after = re.match(r'\s*(?:\([^()]{0,40}\)\s*)?(?:(in)\s+)?([^\W\d_]+)', text[m.end():]); word = after.group(2).lower() if after else ''
        side = _SIDE_NOUN.get(word) if after and after.group(1) else _SIDE.get(word)
        if not side:
            before = _NEAR.search(text[max(0, m.start(2) - 60):m.start(2)]); side = _SIDE_NOUN.get(before.group(1).lower()) if before else None
        if side:
            out.add(side)
    return out


def _other_side(sides, figure, places, figures):
    """Every page that gives this figure says that it measures something else."""
    there = [measures(s, figure, figures) for _n, s in places.get(figure, ())]
    return bool(there) and all(there) and not any(sides & t for t in there)


def _look_up(side, own, near, places, rows, figures):
    """The one figure that the pages give for this side of the thing, as _value gives it and with its page, or None."""
    found = {}
    for f, where in places.items():
        for n, s in where:
            if side in measures(s, f, figures) and belongs(own, near, f, {f: [(n, s)]}, rows)[0]:
                for m in _VALUE.finditer(s):
                    if f in figures(m.group(2)) and side in measures(m.group(0) + s[m.end():], f, figures) | measures(s[:m.end()], f, figures):
                        v = _value(m.group(0)); found[round(v[0], 3)] = v + (n,)
    return next(iter(found.values())) if len(found) == 1 else None


def clash(sentence, figure, places, figures, asked=None):
    """The page has this figure, but for something else: '2,275 trees' became '2275 hectares', or a length became a height. (page number, page sentence) or None. Only units that are written out are compared.
    asked: what the question wants to know. It counts when her sentence is no more than the figure."""
    sides = measures(sentence, figure, figures)
    if not sides and asked and re.search(r'(?i)(?:^|\b(?:is|are|was|ist|sind|war|beträgt|misst|measures)\b)\W*(?:about |around |etwa |rund |ca\. )?[\d.,\s]*\d\s*[^\W\d_]+\W*$', sentence):
        sides = {asked}
    if sides and _other_side(sides, figure, places, figures):
        return places[figure][0]
    after = lambda text: [m.group(4) or m.group(1) or '' for m in _VALUE.finditer(text) if figure in figures(m.group(2)) and not m.group(3)]
    mine = [u.lower() for u in after(sentence) if u.lower() in _UNITS]
    if not mine or not places.get(figure):
        return None
    family = _UNITS[mine[0]][0]
    for n, s in places[figure]:
        there = after(s)
        if any(_UNITS.get(u.lower(), ('',))[0] == family for u in there) or any(w.lower() in _UNITS and _UNITS[w.lower()][0] == family for w in _WORD.findall(s)):
            return None
        if not there or any(not u or u[:1].isupper() or u.lower() in _COMMON or len(u) < 3 for u in there):
            return None                                           # a table or a year: no clear word stands behind the figure
    return places[figure][0]


_ABOUT_IT = re.compile(r"^\W*(?:It|Its|They|Their|He|His|She|Her|This|That|There|The (?:direct |short |right |correct )?answer|Es|Er|Sie|Sein\w*|Ihr\w*|Das|Dies\w*|Dort|Die (?:direkte |kurze |richtige )?Antwort|\d[\d.,]*)\b", re.I)


_ASKING = set('what when where which does have many much there about from with that this these those will would could should were been wie viele viel wann welche welcher welches haben sind wird wurde wurden gibt dort über'.split())


def subjects(summary, rows, question, figures, pieces, german=False, report=False):
    """(her summary without sentences that give the asked thing a figure of another thing, how many went, the first of them). pieces: how a line is cut into sentences (native_research).
    report: a longer text about a task. There only sentences that name the thing are checked, and they are left out without a word."""
    own = names(question, rows)
    if not own or not summary:
        return summary, 0, None
    kinds = _kinds(question, own); places = _places(rows, figures); asked = figures(question); out = []; gone = 0; first = None; told = False
    how = _HOW.search(question); side = _SIDE[how.group(1).lower()] if how else None
    topic = {t.lower()[:5] for t in _tokens(question) if len(t) > 3 and t not in own and t.lower() not in kinds | _KINDS | _ASKING}
    for line in str(summary).split('\n'):
        head, parts = pieces(line); kept = ''
        for piece in parts:
            plain = _CITE.sub('', piece); bad = None; about = _has(own, plain)
            if not about and not report and not rival(plain, own, kinds):
                about = bool(_ABOUT_IT.search(plain)) or any(re.search(r'(?i)^\W*(?:the|der|die|das)\s+' + re.escape(k), plain) for k in kinds)
            for f in sorted({f for f in figures(plain) if len(f) > 1} - asked) if about else ():
                fine, wrong = belongs(own, kinds, f, places, rows, plain); wrong = clash(plain, f, places, figures, side) if fine else wrong
                if wrong:
                    bad = wrong; break
            if not bad:
                told = told or about and any(len(f) > 1 for f in figures(plain) - asked); kept += piece; continue
            gone += 1
            # The mistake matters when it is the answer itself: nothing with a figure was said before, or it speaks about exactly what was asked. A wrong side detail just goes.
            if first is None and (not told or any(t.lower()[:5] in topic for t in _tokens(plain))):
                quote = ' '.join(bad[1].split()); quote = quote[:200] + ('…' if len(quote) > 200 else '')
                first = {'said': ' '.join(plain.split())[:200], 'quote': quote, 'page': bad[0], 'name': _called(question, own)}
                if not report:
                    kept += ('Über %s sagen die Seiten das nicht. Dort steht nur: „%s“ [%d] ' if german else 'The pages do not say this about %s. They only say: “%s” [%d] ') % (first['name'], quote, bad[0])
        if kept.strip() or not ''.join(parts).strip():
            out.append(head + kept.rstrip())
    return re.sub(r'\n{3,}', '\n\n', '\n'.join(out)).strip(), gone, first


def again(first, language='en'):
    """What stands under the same question when she mixed something up: one more look, with the mistake in plain words."""
    return ('\n\nA first try answered: “%s” That is wrong. Page %d says it about something else: “%s” Answer the question again, only about %s. '
            'If the pages do not give it for %s, say exactly that and name no figure of another thing.' % (first['said'], first['page'], first['quote'], first['name'], first['name'])) + (' Write in German.' if language == 'de' else '')


# ---- comparing -------------------------------------------------------------------------------------------------------

_MOST = 'longest longer highest higher tallest taller deepest deeper largest larger biggest bigger heaviest heavier widest wider farthest farther furthest further richest richer hottest hotter warmest warmer brightest brighter loudest louder most more länger längste längsten höher höchste höchsten tiefer tiefste tiefsten größer größte größten grösser grösste schwerer schwerste schwersten breiter breiteste breitesten weiter weiteste weitesten teurer teuerste teuersten heißer heißeste wärmer wärmste mehr meiste meisten reichste reicher'.split()
_LEAST = 'shortest shorter lowest lower smallest smaller lightest lighter cheapest cheaper least fewest fewer less coldest colder narrowest narrower kürzer kürzeste kürzesten niedriger niedrigste niedrigsten kleiner kleinste kleinsten leichter leichteste leichtesten billiger billigste billigsten günstiger günstigste günstigsten weniger wenigste wenigsten kälter kälteste kältesten schmaler schmalste'.split()
_AGE = {'oldest': 1, 'older': 1, 'earliest': 1, 'earlier': 1, 'first': 1, 'älter': 1, 'älteste': 1, 'ältesten': 1, 'früher': 1, 'zuerst': 1, 'youngest': -1, 'younger': -1, 'newest': -1, 'newer': -1, 'latest': -1, 'later': -1, 'jünger': -1, 'jüngste': -1, 'jüngsten': -1, 'neuer': -1, 'neueste': -1, 'neuesten': -1, 'später': -1}
_PACE = {'fastest': 1, 'faster': 1, 'quickest': 1, 'quicker': 1, 'schneller': 1, 'schnellste': 1, 'schnellsten': 1, 'slowest': -1, 'slower': -1, 'langsamer': -1, 'langsamste': -1, 'langsamsten': -1}
_WAYS = {**{w: ('size', 1) for w in _MOST}, **{w: ('size', -1) for w in _LEAST}, **{w: ('age', d) for w, d in _AGE.items()}, **{w: ('pace', d) for w, d in _PACE.items()}}
_ARTICLE = re.compile(r'^(?:the|a|an|der|die|das|den|dem|ein|eine|einen)\s+', re.I)
# unit -> (family, factor)
_UNITS = {}
for _family, _rows in {'length': (('mm millimetre millimetres millimeter millimeters', .001), ('cm centimetre centimetres centimeter centimeters zentimeter', .01), ('m metre metres meter meters metern', 1), ('km kilometre kilometres kilometer kilometers kilometern', 1000), ('ft foot feet fuß', .3048), ('mi mile miles meile meilen', 1609.344), ('inch inches zoll', .0254)),
                       'weight': (('mg', .000001), ('g gram grams gramm', .001), ('kg kilogram kilograms kilogramm kilo kilos', 1), ('t tonne tonnes ton tons tonnen', 1000), ('lb lbs pound pounds', .45359)),
                       'time': (('second seconds sec s sekunde sekunden', 1), ('minute minutes min minuten', 60), ('hour hours h stunde stunden', 3600), ('day days tag tage tagen', 86400), ('week weeks woche wochen', 604800), ('month months monat monate monaten', 2629800), ('year years jahr jahre jahren', 31557600)),
                       'money': (('euro euros eur €', 1),), 'dollar': (('dollar dollars usd $', 1),), 'percent': (('% percent prozent', 1),), 'area': (('hectare hectares ha hektar', 1),), 'storage': (('mb', 1), ('gb', 1024), ('tb', 1048576))}.items():
    for _words, _factor in _rows:
        for _w in _words.split():
            _UNITS[_w] = (_family, _factor)


def _way(word):
    w = word.lower()
    if w in _WAYS:
        return w
    if w.startswith('weitere') or w == 'meister':
        return ''
    return next((b for end in ('en', 'er', 'es', 'em', 'e') if w.endswith(end) for b in (w[:-len(end)], w[:-len(end)] + 'e') if b in _WAYS), '')


_OPINION = re.compile(r'(?i)(?:ful|ous|ive|ant|ent|ing|able|ible|al|ic|ar|ed|ish|less|lich|ig|isch|sam|bar)(?:e|en|er|es|ere|eren|erer)?$')
_MEASURED = set('expensive populous powerful valuable'.split())


def comparison(question):
    """{'names','word','way'} when the question asks which of some named things is the longest, the older, the cheapest …, else None."""
    q = ' '.join(str(question or '').split())
    if len(q) > 300:
        return None
    found = [m for m in re.finditer(r"[^\W\d_]+", q) if _way(m.group(0))]
    if not found:
        return None
    m = found[0]; word = _way(m.group(0)); tail = q[m.end():]; items = []
    after = re.match(r'\s+([^\W\d_]+)', tail)
    if word in ('more', 'most', 'less', 'least') and after and after.group(1).lower() not in _MEASURED and _OPINION.search(after.group(1)):
        return None                                               # "the most important": no figure decides that
    than = re.match(r'(?i)^(?:is|are|was|were|does|do|did|has|have|ist|sind|hat|haben|war|waren)\s+(.+)$', q[:m.start()].strip()); other = re.search(r'(?i)\b(?:than|als)\s+(.+?)[?.!]*$', tail)
    if than and other:
        items = [than.group(1), other.group(1)]
    else:
        of = re.search(r'(?i)^(?:which|what|who|welche\w*|wer|was)\s+(?:of|von)\s+(.+?)\s+(?:is|are|has|have|was|were|costs?|ist|sind|hat|haben|war|kostet)\b', q[:m.start()] + ' ')
        if ':' in tail:
            tail = tail.split(':', 1)[1]
        elif re.match(r'^[^,A-ZÄÖÜ]*,', tail):
            tail = tail.split(',', 1)[1]
        elif re.match(r'^\s+[A-ZÄÖÜ][^\W\d_]+,\s', tail) and is_german(q):
            tail = tail.split(',', 1)[1]                          # "mehr Einwohner, Berlin oder Madrid"
        if re.search(r'(?i)\s(?:or|oder)\s', tail):
            items = re.split(r'(?i)\s*,\s*(?:(?:or|oder)\s+)?|\s+(?:or|oder)\s+', re.sub(r'[?.!]+\s*$', '', tail))
        elif of and re.search(r'(?i)\s(?:and|und|or|oder)\s', of.group(1)):
            items = re.split(r'(?i)\s*,\s*(?:(?:and|und|or|oder)\s+)?|\s+(?:and|und|or|oder)\s+', of.group(1))
    items = [_ARTICLE.sub('', i.strip(' "“”„\'')) for i in items]
    if not 2 <= len(items) <= 6 or any(not i or len(i) > 60 or len(i.split()) > 6 or not re.search(r'[A-ZÄÖÜ0-9]', i) for i in items) or len({i.lower() for i in items}) != len(items):
        return None
    return {'names': items, 'word': word, 'way': _WAYS[word][0], 'dir': _WAYS[word][1]}


def compare_head(c, language='en'):
    """She only looks up the figures. Which one is the largest is worked out by code."""
    return ('Look up one figure for each of these things in the numbered web pages below: ' + '; '.join(c['names']) + '. Write one line for each of them: its name, a colon, the one figure with its unit that decides the question, and the page number in square brackets. '
            'Write "unknown" after the colon when the pages do not give that figure. Take care that every figure really belongs to that thing. Then write a last line that starts with "Answer: " and names the right one. Write nothing else. '
            'Write in ' + ('German' if language == 'de' else 'English') + '.\n\nQuestion: ')


def compare_grammar(c):
    """The form of that answer for the engine: one line for every thing, none left out."""
    word = lambda n: '"' + re.sub(r'(["\\\\])', r'\\\1', n) + '"'
    return ('root ::= ' + ' '.join('"%s: " value "\\n"' % re.sub(r'(["\\\\])', r'\\\1', n) for n in c['names']) + ' "Answer: " (' + ' | '.join(word(n) for n in c['names']) + ' | "unknown")\n'
            'value ::= "unknown" | [^\\n\\[\\]]{1,60} " [" [0-9]{1,2} "]"\n')


def _own_words(name, others):
    """The words that tell this thing from the others: 'Galaxy A54' beside 'Galaxy A55' is 'A54'."""
    mine = _tokens(name); rest = {t.lower() for o in others for t in _tokens(o)}
    return [t for t in mine if t.lower() not in rest and t.lower() not in _KINDS] or [t for t in mine if t.lower() not in rest] or mine


def _beside(own, text):
    """The words that stand right after this name on the pages: 'telescope' in 'the Toroholm telescope'."""
    count = {}
    for m in re.finditer(r'(?<!\w)' + re.escape(own[-1]) + r"(?:['’]s)?[- ]([^\W\d_]{3,})", text):
        k = m.group(1).lower(); count[k] = count.get(k, 0) + 1
    return {k for k, n in count.items() if k in _KINDS or n >= 2 and k not in _COMMON}


_VALUE = re.compile(r"([€$]?)\s*(\d[\d.,\u00a0\u202f']*\d|\d)\s*(million|millionen|mio\.?|billion|billions|milliarden|milliarde|thousand|tausend)?\s*(%|€|\$|[^\W\d_]+)?(?:\s+(per|pro|je)\s+([^\W\d_]+))?", re.I)
_SCALE = {'million': 1e6, 'millionen': 1e6, 'mio': 1e6, 'billion': 1e9, 'billions': 1e9, 'milliarden': 1e9, 'milliarde': 1e9, 'thousand': 1e3, 'tausend': 1e3}


def _value(text, german=False):
    """(number, unit family or word, as written) of the first figure in a line."""
    m = _VALUE.search(text)
    if not m:
        return None
    raw = re.sub(r"[\s\u00a0\u202f']", '', m.group(2)); raw = re.sub(r'[.,](?=\d{3}(?!\d))', '', raw).replace(',', '.')
    if raw.count('.') > 1:
        return None
    unit = (m.group(1) or m.group(4) or '').lower(); family, factor = _UNITS.get(unit, (unit if unit not in ('in', 'at', 'on', 'and', 'und', 'im', 'am', 'by', 'bis', 'to', 'a', 'ein') else '', 1))
    number = float(raw) * _SCALE.get((m.group(3) or '').lower().rstrip('.'), 1) * factor
    return number, family + ('/' + m.group(6).lower() if m.group(6) else ''), ' '.join(m.group(0).split()).strip()


def compared(text, c, rows, figures, german=False):
    """The lines she wrote, checked and compared by code: the text for the owner. None: she did not write such lines at all."""
    lines = [l for l in str(text or '').split('\n') if l.strip()]; got = {}; form = 0; places = _places(rows, figures); mention = ' '.join(str(r.get('title', '')) + ' ' + str(r.get('text', '')) for r in rows)
    for name in c['names']:
        others = [n for n in c['names'] if n != name]; own = _own_words(name, others)
        for l in lines:
            if re.match(r'(?i)^\W*(?:answer|antwort)\b', l):
                continue
            head, _, rest = l.partition(':') if ':' in l else (l, '', l)
            if not _has(own, head) or any(_has(_own_words(o, [n for n in c['names'] if n != o]), head) for o in others):
                continue
            plain = rest; form += ':' in l
            for t in _tokens(name):                               # the number in 'Galaxy A54' is not its weight
                plain = re.sub(r'(?<!\w)' + re.escape(t) + r'(?!\w)', ' ', plain)
            cites = re.findall(r'\d+', ' '.join(_CITE.findall(plain))); v = _value(_CITE.sub(' ', plain), german)
            if v:
                said = figures(v[2]); page = None
                fine = bool(said)
                for f in said:
                    ok, _w = belongs(own, _beside(own, mention), f, places, rows)
                    fine = fine and f in places and ok
                    page = page or next((n for n, s in places.get(f, ()) if _has(own, s)), None)
                if fine:
                    page = page or next((int(x) for x in cites if 1 <= int(x) <= len(rows)), None) or places[next(iter(said))][0][0]
                    got[name] = v + (page,)
            break
    if not form and len(got) < len(c['names']):
        return None                                               # whole sentences: they are checked like any other answer
    side = _ASKS.get(c['word'])
    for name in c['names'] if side else ():                       # the length where the height was asked, or a figure she did not see: the pages decide
        if name in got and (got[name][1] != 'length' or not any(_other_side({side}, f, places, figures) for f in figures(got[name][2]))):
            continue
        own = _own_words(name, [n for n in c['names'] if n != name]); better = _look_up(side, own, _beside(own, mention), places, rows, figures); got.pop(name, None)
        if better:
            got[name] = better
    show = lambda n: '%s: %s [%d]' % (n, got[n][2], got[n][3]); missing = [n for n in c['names'] if n not in got]
    if len(got) < 2:
        if not got:
            return 'Die Seiten nennen keine Zahlen, die diese Frage entscheiden.' if german else 'The pages give no figures that decide this question.'
        return ('Die Seiten nennen nur für eines davon eine passende Zahl: %s.\n\nFür %s steht dort keine.' if german else 'The pages give a fitting figure for only one of them: %s.\n\nThey give none for %s.') % (show(next(iter(got))), ', '.join(missing))
    families = {v[1] for v in got.values()}
    if len(families) > 1:
        return ('Die Zahlen auf den Seiten haben verschiedene Einheiten, deshalb vergleiche ich sie nicht:' if german else 'The figures on the pages have different units, so I do not compare them:') + '\n' + '\n'.join('- ' + show(n) for n in got)
    family = families.pop(); d = c['dir']; years = all(v[1] == '' and 1000 <= v[0] <= 2100 and v[0] == int(v[0]) for v in got.values())
    if c['way'] == 'age':
        d = -d if years else d
    elif c['way'] == 'pace':
        d = -d if family == 'time' else d
    order = sorted(got, key=lambda n: -d * got[n][0]); best = order[0]
    if got[order[0]][0] == got[order[1]][0]:
        return ('Auf den Seiten steht für die ersten beiden dieselbe Zahl:' if german else 'The pages give the same figure for the first two:') + '\n' + '\n'.join('- ' + show(n) for n in order)
    if missing:
        head = ('Für %s nennen die Seiten keine passende Zahl. Von den anderen liegt vorn: ' if german else 'The pages give no fitting figure for %s. Of the others, this one comes first: ') % ', '.join(missing) + show(best) + '.'
    else:
        head = ('Die Antwort ist %s: %s [%d].' if german else 'The answer is %s: %s [%d].') % (best, got[best][2], got[best][3])
    return head + '\n\n' + ('Zum Vergleich:' if german else 'For comparison:') + '\n' + '\n'.join('- ' + show(n) for n in order[1:])
