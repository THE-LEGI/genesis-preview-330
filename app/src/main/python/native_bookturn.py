"""Update 78: does a message go on with the talk, or does it name its own thing?

"How much does it cost?", "Which one is better?", "And in winter?" need what was said before. A book knows nothing about the talk and would open a page
about costs, so such messages stay with the model, which sees the whole talk. "Why do cats purr when they sleep?" names its cats itself."""
import re

import native_bookfind as find
import native_evidence as evidence

# Words that say nothing about which thing is meant, for each language: "Rat" is an animal in one and advice in the other.
_ENGLISH = frozenset('''ok okay hi hey hello hallo code text link version app detail tipp tip option alternative problem idee etc sure right wrong true false good bad better best worse worst nice great cool fine easy hard harder difficult simple
 possible impossible important necessary interesting useful helpful common popular normal special specific general main different similar other another else certain clear real actual current new old next last first second third
 previous following full whole complete short long big small large high low fast slow cheap expensive free safe dangerous legal illegal worth late early way method step part point reason result issue solution choice advantage
 disadvantage benefit downside drawback pro con risk use purpose goal idea recommendation suggestion advice source reference summary table sentence paragraph program answer question response reply message explanation definition
 description translation title amount price cost place someone anyone everyone somebody nobody anybody anything something everything nothing ask begin start stop end finish continue take took taken put try think believe feel see
 look sound hear read write wrote written rewrite said speak talk told shown found keep leave help change add remove fix solve improve shorten expand elaborate clarify summarize summarise simplify translate convert choose pick
 decide prefer recommend suggest occur exist become run play buy sell pay learn understand remember forget apply involve include contain create build generate provide send open close save check test prove proved proven weigh
 matter relate related refer based concerning finally probably maybe perhaps always never often sometimes usually normally generally currently originally still already together instead however though well enough quickly easily
 once twice later soon ago here there hola yeah yep nope thanks thx cheers buddy bro dude mate friend assistant lol haha sad funny please also again item formal informal concise indepth depth detailed brief quick deep precise
 exact creative professional polite friendly serious casual academic technical readable natural catchy persuasive engaging emotional dramatic built made basic comment concern chance nevermind thanku crisp input output five bullet
 needed somehow somewhat bigger biggest easier easiest earlier happier funnier stopped running putting getting any so less least every someday'''.split())
_GERMAN = frozenset('''alt heiß kalt warm schwer leicht tief breit dick dünn weit nah stark schwach hart weich ok okay hi hey hello hallo code text link version app detail tipp tip option alternative problem idee etc sicher richtig falsch wahr gut schlecht besser beste schlimm schön toll einfach leicht schwer schwierig möglich unmöglich
 wichtig nötig notwendig interessant nützlich hilfreich häufig üblich beliebt besonders speziell allgemein anders andere ähnlich gleich selbe nächste letzte erste zweite dritte vorherige folgende ganz komplett vollständig kurz
 kürzer lang länger groß größer klein hoch höher niedrig schnell langsam billig günstig teuer teurer kostenlos gefährlich erlaubt verboten sinnvoll weg methode möglichkeit schritt teil punkt grund gründe ergebnis lösung auswahl
 vorteil nachteil risiko risiken zweck ziel empfehlung vorschlag vorschläge rat einzelheit quelle zusammenfassung liste tabelle satz sätze absatz programm zeile antwort frage nachricht erklärung beschreibung übersetzung titel
 anzahl preis kosten kostet sache ding fall fälle fragen antworten anfangen beginnen starten aufhören weitermachen nehmen verwenden benutzen nutzen versuchen probieren mögen denken glauben fühlen sehen aussehen aus klingen hören
 lesen schreiben umschreiben sprechen reden finden behalten helfen ändern hinzufügen entfernen beheben lösen verbessern kürzen erweitern ausführen klären zusammenfassen vereinfachen übersetzen umwandeln vergleichen wählen
 entscheiden empfehlen vorschlagen vorkommen auftreten existieren passieren kaufen bezahlen lernen verstehen erinnern vergessen anwenden enthalten erstellen stimmt stimmen bauen senden öffnen schließen speichern prüfen testen
 beweisen wiegen meinen meinst gemeint wirklich wahrscheinlich vielleicht nie oft manchmal meistens normalerweise generell aktuell ursprünglich wieder sogar formell förmlich locker ausführlich detailliert knapp präzise kreativ
 professionell höflich freundlich lustig ernst sachlich wissenschaftlich verständlich natürlich persönlich zusammen stattdessen trotzdem sonst außerdem genug sofort einmal zweimal später bald konkret näher danke ach'''.split())
# One ending may follow, and a letter may come back: "removing" – "remove". "Heart" is no form of "hear".
_ENDS_EN = (('s', ''), ('d', ''), ('ed', ''), ('ing', ''), ('ing', 'e'), ('ly', ''))
_ENDS_DE = (('e', ''), ('en', ''), ('er', ''), ('es', ''), ('em', ''), ('n', ''), ('r', ''), ('s', ''), ('m', ''), ('ere', ''), ('eren', ''), ('ste', ''), ('sten', ''), ('ster', ''), ('t', 'en'), ('et', 'en'), ('te', 'en'), ('st', 'en'))
_COMPARED = re.compile(r'(?:cheap|short|long|fast|slow|hard|high|low|small|large|safe|late|simple|nice|cool|clear|new|old|great|quick|deep|brief)(?:e?r|e?st)')
_SPEAKS_EN = re.compile(r"(?i)\b(?:the|an?|is|are|was|were|what|how|why|who|which|when|where|do|does|did|it|of|to|and|for|can|you|my|this|that|any|more)\b")


def _spoken(text):
    """The lists of everyday words that count for a message; a few words without any sign of a language get both."""
    if evidence.is_german(text):
        return (True,)
    return (False,) if _SPEAKS_EN.search(text) else (False, True)


def names_a_thing(word, spoken=(False, True)):
    """A word that can say which thing is meant."""
    low = re.sub(r"['’]s$|(?<=\d)(?:st|nd|rd|th)$", '', word.lower())
    if len(low) < 2 or low in find.LIGHT or low.isdigit():
        return False
    for german in spoken:
        known, ends = (_GERMAN, _ENDS_DE) if german else (_ENGLISH, _ENDS_EN)
        if low in known or not german and _COMPARED.fullmatch(low) or any(len(low) - len(end) >= 3 and low.endswith(end) and low[:-len(end)] + back in known for end, back in ends):
            return False
    return True


# "How does that work?" points back, "Is it true that cats …" does not.
_THAT = re.compile(r"(?i)(^\W*|\b(?:(?:what|who|where|how|why|when)['’]s|is|was|are|were|does|did|do|would|will|can|could|should|has)\s+|\b(?:about|of|like|with|for|by|from|after|before|explain|mean|on|in|at|to|into|fix|use|make|translate|convert|improve|why|how|doing|say|said|give|rewrite|summari[sz]e)\s+(?!that\s+(?:the|an?|there|people|humans|we|he|she|they)\b))that\b")
# "How long does it take to learn German?", "Is it true that …": the thing comes behind it.
_IT_TO = re.compile(r"(?i)\bit(?:'s| is)?\s+((?:(?!used\b|able\b|going\b|needs?\b|wants?\b|has\b|have\b|supposed\b|similar\b|same\b|different\b|work\b)\w+\s+){0,3})(?=(?:to|like|in(?!\s+(?:size|length|height|width|depth|weight|total|general|detail|short|practice|theory|words|numbers|percent|metres?|meters?|feet|inches|miles|kilomet\w+|kilos?|grams?|pounds|euros?|dollars?|english|german)\b)|for|until|that|when|if)\s+\w)")
_CLAUSE = re.compile(r"(?i)[,;:]\s|[.!?]+(?:\s|$)|\s[-–]\s|\b(?:and|but|because|when|while|if|that|whether|after|before|until|since|so (?:that|no)|und|aber|weil|wenn|dass|daß|ob|während|bis|nachdem|bevor|sodass|or (?=(?:is|are|was|were|does|do|did|can|will)\b))\b|(?<=\w )(?:who|where|to(?= \w))\b")
_BACK = re.compile(r"(?i:\b(?:it|it's|this(?!\s+(?:universe|world|planet|\w+day)\b)|these|those(?!\s+who)|they|them|he|she|him|such(?!\s+(?:as|an? \w+ as))|the same (?:thing|task|topic|way|question|one|again|but)|the (?:above|former|latter|rest|others?|two)|(?:which|another|other|the \w+|last|next|first|second|better|best|right) ones?(?!\s+(?:is|was|has) the)|"
                   r"(?:any|some) (?:in|at|from|on|for|with)|(?<!is )(?<!are )(?<!was )(?<!were )(?<!will )(?<!can )(?<!has )(?<!have )(?<!out )(?<!be )there(?!'s|\s+(?:is|are|was|were|be|an?|any|no)\b)|"
                   r"dies(?:e[nmrs]?)?|jene[nmrs]?|(?:davon|dazu|dafür|dagegen|damit|darüber|daran|darin|dabei|danach|davor|darauf|daraus|dadurch|darunter)(?!\s*,)|dort(?:hin)?|dahin|(?:erste|letzte)re[nrsm]?|beides|(?:die|den|der) beiden|solche[nrsm]?|so (?:etwas|was|eine?[nmrs]?)|ihn|ihm)\b)|"
                   r"\b(?:er|sie|ihnen)\b|"
                   r"\bdas\b(?=\s*(?:$|[?.!,]|(?:ist|war|sind|heißt|bedeutet|geht|funktioniert|macht|genau|so|auch|noch|denn|eigentlich|überhaupt|nicht|schon|immer|wirklich|alles|konkret|näher|genauer|besser|mal|bitte|jetzt|dann|hier|dort|wohl|kann|soll|sollte|muss|"
                   r"will|hat|haben|wird|wurde|würde|könnte|in|auf|mit|für|an|am|im|bei|von|zu|als|aus|[a-zäöüß]+(?:en|ern|eln|iert|acht|ßt|elt|et|bt|rt|ßig|ig|lich))\b(?!\s+[A-ZÄÖÜ])))")
_ES = re.compile(r"(?i)(?<!gibt )(?<!gab )(?<!regnet )(?<!schneit )(?<!dauert )(?<!lohnt )\bes\b(?!\s+(?:gibt|gab|regnet|schneit)\b)(?!.{0,30}\b(?:regn|schnei|hagel)\w*)")
_THEIRS = re.compile(r"(?i:\b(?:its|theirs?|his|hers?|ihre[nmrs]?|seine[nmrs]?|deren|dessen)\b)|\b(?:ihr|sein)(?=\s+[A-ZÄÖÜ])")
_FURTHER = re.compile(r"(?i)\b(?:others?|more|additional|further|else|another|weitere[nrs]?|andere[nrs]?|zusätzliche[nrs]?|sonst|noch)\b")
_HAPPENED = re.compile(r'(?i)\b(?:happened|passier\w+|geschah|geschehen|los)\b.*\b\d{3,4}\b')
# What it is about stands in the message itself: 'What language is this? "Bonne journée …"', "Solve the following: …".
_WITHIN = re.compile(r'[„“"][^„“"]{8,}|:\s+(?:\S+\s+){2,}\S')
# "What about gold?", "Und im Winter?", "Wie sieht es mit Kindern aus?": the question before counts again, for something else.
_ONCE_MORE = re.compile(r"(?i)^\W*(?:(?:and|but|or|so|ok|okay|yes|no|great|nice|cool|good|perfect|thanks|thank you|thx|wow|well|right|alright|interesting|und|aber|oder|ja|nein|also|gut|super|toll|prima|danke|schön|interessant)\W+)*(?:(?:what|how) about|was ist mit|wie (?:ist|sieht|wäre|steht) (?:es|das) (?:mit|bei|aus|in|im|um|für)\b)|"
                        r"^\W*(?:(?:ok|okay|yes|no|ja|nein|gut)\W+)?(?:and|und|or|oder|but|aber)\s+(?!(?:what|who|when|where|which|why|how|whose|is|are|was|were|did|does|do|can|wer|was|wann|wo|woher|wohin|wie|wieviel\w*|warum|wieso|weshalb|welche\w?|wem|wen|ist|sind|war|waren|hat|gibt|kann)\b)")
# What can be asked about a thing. Alone it names none: "What is the capital?", "Welche Symptome gibt es?".
_ASPECT = re.compile(r"(?i)\b(?:höhe|größe|länge|breite|tiefe|gewicht|alter|einwohner(?:zahl)?|bevölkerung|fläche|hauptstadt|währung|amtssprachen?|gründung|geschichte|ursprung|erfinder|entdecker|gründer|autor|präsident|symptome?|anzeichen|ursachen?|behandlung|therapie|dosierung|"
                     r"nebenwirkungen|inkubationszeit|sehenswürdigkeiten|anreise|klima|formel|geburtstag|geburtsdatum|todesjahr|dichte|schmelzpunkt|siedepunkt|lebenserwartung|kalorien|entfernung|geschwindigkeit|"
                     r"height|size|length|width|depth|weight|population|area|capital|currency|official languages?|history|origin|inventor|founder|author|president|symptoms?|causes?|treatment|side effects|sights|climate|formula|birthday|birthplace|"
                     r"density|melting point|boiling point|life expectancy|lifespan|calories|distance|speed)\b")
_LOOSE = re.compile(r"(?i)\b(?:the|der|die|das|den|dem)\s+" + _ASPECT.pattern[4:] + "|" + _ASPECT.pattern[4:] + r"(?=\s+(?:(?:is|are) there|gibt es)\W*$)")


def goes_on(text):
    """Whether a message of a running talk points at something said before, or names no thing at all."""
    text = ' '.join(str(text or '').split())
    if _ONCE_MORE.match(text):
        return True
    if _HAPPENED.search(text) or _WITHIN.search(text):
        return False
    pointed, spoken = False, _spoken(text)
    # "How does Open Assistant work?": in English a capital letter inside a sentence makes a name, unless Every Word Has One.
    name = spoken == (False,) and sum(w[:1].isupper() for w in text.split()[1:]) * 2 < len(text.split())
    text = _IT_TO.sub(lambda m: m[1] + ', ', _THAT.sub(lambda m: m[1] + 'this', text))
    for part in _CLAUSE.split(text):
        part = _LOOSE.sub(' ', part or '')
        words = [m.start() for m in find.WORD.finditer(part) if names_a_thing(m[0], spoken) or name and m[0][:1].isupper() and part[:m.start()].strip() and len(m[0]) > 3 and m[0].lower() not in find.LIGHT]
        if not words:
            pointed = pointed or bool(_BACK.search(part))          # "Can it be used | to cook?"
            continue
        if pointed:
            return True
        # The first part that names a thing decides.
        if len(words) == 1 and _FURTHER.search(part):
            return True                          # "What other riches are there?", "Any more ideas for the garden?"
        back = _BACK.search(part) or not re.search(r'\bzu\s+\w+n\b|\w+zu\w+en\b', part) and _ES.search(part)
        if back:                                 # "How do humans get the energy out of the food they eat?" named them before
            return sum(w < back.start() for w in words) < 3
        back = _THEIRS.search(part)
        return bool(back) and back.start() < words[0]
    return True


def answers(text, last):
    """Whether a message is the answer to a question of hers: "Which language?" – "Python"."""
    return '?' in str(last or '')[-300:] and '?' not in text


# "Where is the map?", "What's on the menu?", "Wer war der Kaiser?": a thing with "the" that she named herself in her last answer.
_THE = re.compile(r"(?i)\b(?:the|this|these|those|der|die|das|den|dem|des)\s+((?:[\w'’-]+\s*){1,4})")

# "What is the Holocaust?", "Was ist die Kettenregel?" asks what a thing is, and there is only one sun: a book says it better.
_WHAT_IS = re.compile(r"(?i)^\W*(?:(?:and|so|ok|und|also)\W+)?(?:what(?:['’]s| is| are| was| were)|who (?:is|was|were|are)|was (?:ist|sind|war|waren)) (?:the|der|die|das) (?:[\w'’-]+\s*){1,4}\W*$")
_ONLY_ONE = re.compile(r'(?i)\b(?:sun|moon|earth|universe|solar system|milky way|internet|equator|sonne|mond|erde|universum|weltall|sonnensystem|milchstraße|äquator)\b')


def about(text, last):
    """Whether a message asks about a thing of her last answer: every thing it names stands there, and at least one of them has "the" in front."""
    text, spoken = ' '.join(str(text or '').split()), _spoken(str(text or ''))
    if _WHAT_IS.match(text) or _ONLY_ONE.search(text):
        return False
    things = [w for w in find.WORD.findall(text) if names_a_thing(w, spoken)]
    if not things or len(things) > 3:
        return False
    there = {_short(w) for w in find.WORD.findall(str(last or '')[-6000:])}
    known = {w for w in things if _short(w) in there}
    return len(known) == len(things) and any(w in known for m in _THE.finditer(text) for w in find.WORD.findall(m[1]))


def _short(word):
    """"maps" and "map", "Bereiche" and "Bereich" are one word here."""
    return re.sub(r"(?:'s|’s|es|en|er|[esn])$", '', word.lower()) if len(word) > 3 else word.lower()


# ---- a name alone ----------------------------------------------------------------------------------------------------

def _plain(name):
    name = ' '.join(re.sub(r'[„“”"»«?!.,;:]', ' ', str(name).replace('’', "'").replace('_', ' ')).split())
    name = re.sub(r'(?i)^(?:the|an?|der|die|das|dem|den|des|eine?[nmrs]?|of|von|vom|in|im|bei|für|for|from|zu|zur|zum)\s+(?=\S)', '', name)
    return name[:1].upper() + name[1:]


def called(text, names):
    """Whether a page is called exactly like the message, with the same capital letters: "Black holes", "World War II". "Save it" is not the song "Save It"."""
    names = {_plain(n.partition(' (')[0]) for n in names}
    want = [_plain(text)]
    if _ASPECT.search(text):                     # "Hauptstadt von Australien", "Eiffelturm Höhe": a page and what is asked about it
        want.append(_plain(_plain(re.sub(r'(?i)\s+(?:of|von|vom|der|des|in|im|bei|for|für)$', '', ' '.join(_ASPECT.sub(' ', text).split())))))
    words = [w for w in find.WORD.findall(want[-1])]
    if not any(names_a_thing(w) for w in words):
        return False
    if any(w in names for w in want):
        return True
    if len(words) < 2:
        return False
    many = lambda s: [re.sub(r'(?:es|en|er|[esn])$', '', w) for w in s.split()]          # "Blue whales" are the page "Blue whale"
    return any(many(w) == many(n) for w in want for n in names)
