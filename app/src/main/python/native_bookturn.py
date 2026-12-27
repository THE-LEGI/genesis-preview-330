"""Update 78: does a message go on with the talk, or does it name its own thing?

"How much does it cost?", "Which one is better?", "And in winter?" need what was said before. A book knows nothing about the talk and would open a page
about costs, so such messages stay with the model, which sees the whole talk. "Why do cats purr when they sleep?" names its cats itself."""
import re

import native_bookfind as find

# Words that say nothing about which thing is meant. An ending may follow: "shorter", "kürzere", "examples".
EVERYDAY = frozenset('''sure right wrong true false good bad better best worse worst nice great cool fine easy easier hard harder difficult simple possible impossible important necessary interesting useful helpful common popular normal
 special specific general main different similar other another else certain clear real actual current new old next last first second third previous following full whole complete short long big small large high low fast slow cheap expensive
 free safe dangerous legal illegal worth late early way method step part point reason result problem issue solution option choice alternative advantage disadvantage benefit downside drawback pro con risk use purpose goal idea tip recommendation
 suggestion advice detail source reference link version summary table sentence paragraph text code program line answer question response reply message explanation definition description translation title amount price cost place someone
 anyone everyone somebody nobody anybody anything something everything nothing ask begin start stop end finish continue take took taken put try think believe feel see look sound hear read write wrote written rewrite said speak talk told
 shown found keep leave help change add remove fix solve improve shorten expand elaborate clarify summarize summarise simplify translate convert choose pick decide prefer recommend suggest occur exist become run play buy sell pay learn
 understand remember forget apply involve include contain create build generate provide send open close save check test prove proved proven weigh matter relate related refer based concerning finally probably maybe perhaps always never often
 sometimes usually normally generally currently originally still already together instead however though well enough quickly easily once twice later soon ago here there hello hey hi hola ok okay yeah yep nope thanks thx cheers buddy bro
 dude mate friend assistant lol haha sad funny please also again item formal informal concise indepth depth detailed brief quick deep precise exact creative professional polite friendly serious casual academic technical readable natural
 catchy persuasive engaging emotional dramatic built made basic comment concern chance nevermind thanku crisp input output nd rd th st etc five bullet needed necessary somehow somewhat
 sicher richtig falsch wahr gut schlecht besser beste schlimm schön toll einfach leicht schwer schwierig möglich unmöglich wichtig nötig notwendig interessant nützlich hilfreich häufig üblich beliebt besonders speziell allgemein anders
 andere ähnlich gleich selbe nächste letzte erste zweite dritte vorherige folgende ganz komplett vollständig kurz kürzer lang länger groß größer klein hoch höher niedrig schnell langsam billig günstig teuer teurer kostenlos gefährlich
 erlaubt verboten sinnvoll weg methode möglichkeit schritt teil punkt grund gründe ergebnis problem lösung auswahl vorteil nachteil risiko risiken zweck ziel idee tipp empfehlung vorschlag vorschläge rat einzelheit quelle zusammenfassung
 liste tabelle satz sätze absatz programm zeile antwort frage nachricht erklärung beschreibung übersetzung titel anzahl preis kosten kostet sache ding fall fälle fragen antworten anfangen beginnen starten aufhören weitermachen nehmen
 verwenden benutzen nutzen versuchen probieren mögen denken glauben fühlen sehen aussehen aus klingen hören lesen schreiben umschreiben sprechen reden finden behalten helfen ändern hinzufügen entfernen beheben lösen verbessern kürzen
 erweitern ausführen klären zusammenfassen vereinfachen übersetzen umwandeln vergleichen wählen entscheiden empfehlen vorschlagen vorkommen auftreten existieren passieren kaufen bezahlen lernen verstehen erinnern vergessen anwenden
 enthalten erstellen stimmt stimmen bauen senden öffnen schließen speichern prüfen testen beweisen wiegen meinen meinst gemeint wirklich wahrscheinlich vielleicht nie oft manchmal meistens normalerweise generell aktuell ursprünglich wieder sogar
 formell förmlich locker ausführlich detailliert knapp präzise kreativ professionell höflich freundlich lustig ernst sachlich wissenschaftlich verständlich natürlich persönlich
 zusammen stattdessen trotzdem sonst außerdem genug sofort einmal zweimal später bald konkret näher hallo danke ach okay
 so any less least every someday'''.split())
_END = re.compile(r"(?:'s|e[nrsm]?|s|es|ed|ing|ly|ere?[nrsm]?|er|est|ste[nrsm]?|n|t)$")


def names_a_thing(word):
    """A word that can say which thing is meant."""
    low = re.sub(r"['’]s$|(?<=\d)(?:st|nd|rd|th)$", '', word.lower())
    if len(low) < 2 or low in find.LIGHT or low in EVERYDAY or low.isdigit():
        return False
    for _ in range(2):
        short = _END.sub('', low)
        if short in EVERYDAY or short + 'e' in EVERYDAY or short + 'en' in EVERYDAY:
            return False
        if short == low or len(short) < 3:
            break
        low = short
    return True


# "How does that work?" points back, "Is it true that cats …" does not.
_THAT = re.compile(r"(?i)(^\W*|\b(?:(?:what|who|where|how|why|when)['’]s|is|was|are|were|does|did|do|would|will|can|could|should|has)\s+|\b(?:about|of|like|with|for|by|from|after|before|explain|mean|on|in|at|to|into|fix|use|make|translate|convert|improve|why|how|doing|say|said|give|rewrite|summari[sz]e)\s+(?!that\s+(?:the|an?|there|people|humans|we|he|she|they)\b))that\b")
# "How long does it take to learn German?", "Is it true that …": the thing comes behind it.
_IT_TO = re.compile(r"(?i)\bit(?:'s| is)?\s+((?:(?!used\b|able\b|going\b|needs?\b|wants?\b|has\b|have\b|supposed\b|similar\b|same\b|different\b|work\b)\w+\s+){0,3})(?=(?:to|like|in|for|until|that|when|if)\s+\w)")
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
_ONCE_MORE = re.compile(r"(?i)^\W*(?:(?:and|but|or|so|ok|okay|yes|no|und|aber|oder|ja|nein|also|gut)\W+)*(?:(?:what|how) about|was ist mit|wie (?:ist|sieht|wäre|steht) (?:es|das) (?:mit|bei|aus|in|im|um|für)\b)|"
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
    pointed = False
    text = _IT_TO.sub(lambda m: m[1] + ', ', _THAT.sub(lambda m: m[1] + 'this', text))
    for part in _CLAUSE.split(text):
        part = _LOOSE.sub(' ', part or '')
        words = [m.start() for m in find.WORD.finditer(part) if names_a_thing(m[0])]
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
