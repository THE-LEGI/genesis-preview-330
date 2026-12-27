"""Update 78: finds the page of an offline book that a question is about, and the parts of this page that answer it.

First the words: which of them name the thing, which say what is asked about it. Then the pages: titles written like a part of the
question, titles with the same words, and pages that speak about them. The best of these are read, and every part of them gets points."""
import collections, itertools, math, re, time, urllib.parse

import native_booktext as booktext
import native_evidence as evidence
import native_stems as stems
import native_zim as zim
import native_zimfind as zimfind

PART = 1000                        # so many characters of a page go into one part of a prompt

# ---- what is asked ---------------------------------------------------------------------------------------------------

# Words that never say what a question is about.
LIGHT = frozenset('''der die das den dem des ein eine einen einem einer eines und oder aber auch als am an auf aus bei beim bis da damit dann dass daß denn dies diese diesem diesen dieser dieses doch dort durch er es sie ihr ihre ihren ihrem ihrer
 etwas für gegen genau gern gerne gab gibt geben hat hatte hatten habe haben hast hier im in ins ist sind war waren wird werden wurde wurden worden sein seine seinen seiner seinem kann kannst können könnte könntest könnten soll sollte muss man mal mit nach nicht nichts noch
 nun nur ob ohne schon sehr seit sich so solch über um unter viel viele vom von vor wann warum was wegen weil welche welchem welchen welcher welches wem wen wenn wer weshalb wessen wie wieso wieviel wieviele wo woher wohin womit woraus wozu wofür zu zum zur zwischen
 bitte sag sage erkläre erklär erkläre erzähl erzähle nenne nenn beschreibe beschreib zeig zeige sagen erklären erzählen nennen wissen weißt weiß möchte wollte würde ja nein eigentlich denn überhaupt insgesamt ungefähr etwa circa ca heißt heißen genannt nennt bedeutet bedeuten versteht macht machen tun tut
 funktioniert funktionieren arbeitet passiert geht gehen kommt kommen liegt liegen steht stehen befindet befinden dauert dauerte dauern stammt unterschied unterschiede vergleich vergleiche verglichen beispiel beispiele thema information informationen info infos fakten überblick jemals immer mir mich
 the a an and or but as at be been being by can could did do does done for from had has have he her his how i if in into is it its let me may might much many more of off on one ones or our out over please she should so some such than that their them then there these they this those to too
 up us was we were what when where which while who whom whose why will with would you your about above after again all also any are because before between both during each few further just most no nor not now only other own same under until very
 tell say give show explain describe name list define called mean means meaning happen happens happened work works working get gets got make makes made know known find located difference differences compare compared versus vs example examples fact facts information info overview thing things kind kinds type types
 z b u a usw etc komme brauche braucht brauchen benötige benötigt darf dürfen need needs
ich du dich dir wir uns ihn ihm ihnen jemand mache machst bin bist seid gehe sollen müssen willst wollen mag lasse lassen bekomme bekommen kriege nehme gebe shall must lets making goes going want wants him properly really exactly roughly'''.split())
WORD = re.compile(r"[^\W_]+(?:(?:['’.&/+-]|_+)[^\W_]+)*[+#]{0,3}")

# What is asked about a thing, and how the answer looks on a page: words of the question / words of the page.
ASKS = [(set(a.split()), set(b.split())) for a, b in (
    ('größte größter größtes größten grösste biggest largest greatest', 'größte größter größtes größten biggest largest'),
    ('höchste höchster höchstes höchsten tallest highest', 'höchste höchster höchstes höchsten tallest highest'),
    ('kleinste kleinster kleinstes kleinsten smallest tiniest', 'kleinste kleinster kleinstes kleinsten smallest'),
    ('längste längster längstes längsten longest', 'längste längster längstes längsten longest'),
    ('tiefste tiefster tiefstes tiefsten deepest', 'tiefste tiefster tiefstes tiefsten deepest'),
    ('schnellste schnellster schnellstes schnellsten fastest quickest', 'schnellste schnellster schnellstes schnellsten fastest'),
    ('älteste ältester ältestes ältesten oldest', 'älteste ältester ältestes ältesten oldest'),
    ('schwerste schwerster schwerstes schwersten heaviest', 'schwerste schwerster schwerstes schwersten heaviest'),
    ('heißeste heißester heißestes heißesten wärmste hottest warmest', 'heißeste heißester heißestes heißesten wärmste hottest warmest'),
    ('kälteste kältester kältestes kältesten coldest', 'kälteste kältester kältestes kältesten coldest'),
    ('reichste reichster reichsten richest', 'reichste reichster reichsten richest wealthiest'),
    ('hoch höhe hohe hohen höher tall high taller higher height elevation altitude', 'höhe hoch hohe gipfelhöhe höchster height tall high elevation peak altitude'),
    ('lang länge langen lange länger long length longer', 'länge lange lang gesamtlänge length long'),
    ('breit breite breiter wide width wider', 'breite breit width wide'),
    ('tief tiefe tiefer deep depth deeper', 'tiefe tief tiefste tiefsten depth deep deepest'),
    ('schwer schwere schwerer leichter heavier lighter wiegt wiegen gewicht masse weigh weighs weight heavy mass', 'gewicht masse leergewicht startmasse kampfgewicht wiegt schwer weight mass weighs heavy'),
    ('groß große großer größe größer kleiner fläche big large bigger larger smaller size area', 'fläche größe gesamtfläche durchmesser körpergröße groß area size diameter radius large'),
    ('durchmesser umfang diameter radius circumference', 'durchmesser radius umfang diameter circumference'),
    ('einwohner einwohnern bevölkerung einwohnerzahl leben menschen population people inhabitants live', 'einwohner bevölkerung einwohnerzahl population inhabitants people residents'),
    ('alt alter älter jünger older younger geboren geburtstag geburtsdatum geburtsort age old born birthday birth birthplace', 'geboren geburt geburtsdatum geburtsort alter born birth age gegründet gründung founded'),
    ('gestorben starb sterben tot tod todestag verstorben umgekommen died dead death die', 'gestorben tod starb todesdatum todesort todesursache verstorben died death killed'),
    ('ermordet ermordete ermordeten tötete getötet umgebracht erschoss erschossen mörder attentäter killed murdered assassinated shot murderer assassin', 'mörder attentäter ermordet ermordete ermordeten erschoss erschossen getötet attentat mord killed murdered assassinated assassin assassination shot murder'),
    ('gegründet gründung gründer gründete gründeten founded founder founders established', 'gegründet gründung gründer gründungsjahr gründete founded founder founders established formation'),
    ('gebaut gebauten erbaut errichtet bauzeit baute built build builder constructed construction', 'bauzeit baujahr erbaut errichtet fertigstellung eröffnung bau architekt gebaut built construction completed opened architect'),
    ('eröffnet eröffnung opened opening', 'eröffnung eröffnet opened opening inaugurated'),
    ('erfunden erfinder erfand erfindung entdeckt entdecker entdeckung entwickelt invented inventor invention discovered discoverer discovery', 'erfinder erfindung erfunden erfand entwickelt entdeckt entdecker entdeckung patent invented inventor invention developed discovered discovery patent'),
    ('geschrieben schrieb autor verfasst verfasser wrote written author writer', 'autor autorin verfasser schriftsteller geschrieben schrieb roman author written wrote writer novel'),
    ('gemalt malte maler painted painter paint', 'maler gemälde künstler gemalt malte painted painter artist painting'),
    ('komponiert komponist komponierte composed composer', 'komponist komponiert musik composed composer music'),
    ('regie regisseur regisseurin director directed', 'regie regisseur directed director'),
    ('spielt spielte gespielt schauspieler besetzung darsteller plays played actor cast starring', 'besetzung schauspieler darsteller cast starring actor role played'),
    ('hauptstadt capital', 'hauptstadt capital'),
    ('währung geld currency money', 'währung currency'),
    ('sprache sprachen amtssprache gesprochen spricht language languages spoken speak', 'amtssprache sprache sprachen gesprochen language languages spoken official'),
    ('präsident präsidentin kanzler bundeskanzler regierungschef staatsoberhaupt chef chefin king queen president chancellor minister leader head ceo mayor bürgermeister', 'präsident staatsoberhaupt regierungschef bundeskanzler leitung vorstand geschäftsführer oberbürgermeister bürgermeister president chancellor minister leader ceo monarch mayor head'),
    ('heiß heiße kalt kalte warm heißer wärmer kälter hotter warmer colder temperatur temperaturen hot cold temperature warm', 'temperatur oberflächentemperatur durchschnittstemperatur temperature celsius kelvin'),
    ('siedepunkt siedet kocht boil boils boiling', 'siedepunkt boiling'),
    ('schmelzpunkt schmilzt melt melts melting', 'schmelzpunkt melting'),
    ('schnell schnelle schneller langsamer faster slower geschwindigkeit höchstgeschwindigkeit fast speed', 'höchstgeschwindigkeit geschwindigkeit schnell speed velocity fast'),
    ('weit weiter näher farther closer entfernt entfernung abstand distanz far distance away', 'entfernung abstand distanz entfernt halbachse distance away axis'),
    ('kostet kostete kosten teurer billiger günstiger cheaper teuer preis cost costs price expensive', 'kosten baukosten preis budget cost price budget'),
    ('wo liegt befindet lage standort where located location', 'lage standort ort land koordinaten region bundesland staat liegt location located country coordinates city'),
    ('verheiratet ehefrau ehemann heiratete frau married wife husband spouse marry', 'ehepartner verheiratet ehe heiratete ehefrau ehemann spouse married wife husband'),
    ('kinder kind sohn tochter children child son daughter kids', 'kinder sohn tochter söhne töchter children son daughter'),
    ('eltern vater mutter parents father mother', 'eltern vater mutter tochter sohn parents father mother son daughter'),
    ('besteht bestandteile zusammensetzung inhaltsstoffe consist consists composition ingredients contain contains', 'besteht zusammensetzung bestandteile enthält zutaten composition consists composed contains ingredients'),
    ('warum wieso weshalb grund gründe ursache ursachen why cause causes caused reason reasons', 'weil grund ursache ursachen durch dadurch deshalb because due cause causes caused reason result'),
    ('symptom symptome anzeichen symptoms symptom signs', 'symptome symptom anzeichen beschwerden symptoms signs'),
    ('hilft behandlung behandelt therapie heilen treatment treat treated cure therapy', 'behandlung therapie behandelt medikamente hilfe treatment treated therapy management medication'),
    ('grenzen grenzt angrenzend angrenzen nachbarländer nachbarland nachbarstaaten borders border bordering neighbours neighbors neighbouring neighboring', 'grenzt grenzen angrenzend nachbarstaaten nachbarländer anrainerstaaten borders bordered bordering neighbors neighbours'),
    ('fließt mündet mündung flow flows mouth', 'mündung mündet fließt mouth flows'),
    ('entspringt quelle ursprung source origin origins herkunft', 'quelle quellhöhe entspringt ursprung herkunft source origin originated'),
    ('begann beginn anfang angefangen began begin beginning start started', 'beginn begann anfang datum zeitraum began beginning started start date'),
    ('endete ende vorbei end ended ending', 'ende endete datum ended end date'),
    ('gewonnen gewann sieger gewinner win won winner champion', 'sieger gewann gewonnen gewinner titel winner won champions champion'),
    ('verwendet benutzt verwendung nutzung used use uses usage', 'verwendung verwendet nutzung anwendung used use uses applications'),
    ('trainer trainerin manager coach', 'trainer cheftrainer coach manager'),
    ('stadion stadium', 'stadion spielstätte stadium ground'),
    ('mitglieder mitglied members member', 'mitglieder mitgliedstaaten members member'),
    ('frisst fressen ernährung nahrung eat eats diet food', 'nahrung ernährung frisst fressen ernähren diet eat feeds feed food prey'),
    ('erste erster erstes ersten first', 'erster erste ersten first inaugural amtsinhaber holder'),
    ('sehenswürdigkeiten sehenswürdigkeit attractions sights ansehen anschauen angucken besichtigen unternehmen', 'sehenswürdigkeiten bauwerke aktivitäten sights attractions landmarks see'),
    ('anreise anreisen hinkommen erreiche erreichen', 'anreise bahn flugzeug auto bus schiff arrival'),
    ('nahverkehr öpnv verkehrsmittel transport', 'mobilität nahverkehr straßenbahn bahn metro bus transport'),
    ('übernachten übernachte übernachtet schlafen übernachtung übernachtungsmöglichkeiten unterkunft unterkünfte hotel hotels hostel hostels accommodation', 'unterkunft unterkünfte hotel hotels hostel jugendherberge camping sleep accommodation'),
    ('visum visa einreise einreisen visafrei', 'einreise einreisebestimmungen visum visumfrei visa entry passport'),
    ('sicherheit gefährlich sicher safe safety dangerous kriminalität', 'sicherheit kriminalität gefahr vorsicht sicher safe safety crime'),
    ('reisezeit klima climate season', 'klima reisezeit regenzeit trockenzeit climate season'),
)]
SUPER = 11                         # so many of these rows, from the first one on, are about the greatest of its kind
_TOP = re.compile(r"(?i)^(?:\w{3,}ste[nrsm]?|\w{3,}est|erste[nrsm]?|zweite[nrsm]?|dritte[nrsm]?|first|second|third|last|only|most|einzige[nrsm]?|letzte[nrsm]?|meiste[nrsm]?)$")
_NOT_TOP = frozenset('interest forest harvest latest latest west southwest northwest budapest bucharest liste kiste küste wüste poste christen kosten osten westen posten kasten kisten listen fasten tasten test guest request quest gestern schwester fenster meister minister muster polyester september register semester'.split())
# "In which state …", "how many bones …": the next word says what kind of answer is wanted, not what the question is about.
_KIND = re.compile(r"(?i)\b(?:welche[nrsm]?|which|what|how many|wie ?viele?|was für (?:eine?[nrsm]?|)|(?:first|second|third|last|only|erste[nrsm]?|zweite[nrsm]?|dritte[nrsm]?|letzte[nrsm]?|einzige[nrsm]?)(?= (?:mann|frau|mensch|person|man|woman|human|people)\b)) +(?:(?:verschiedenen?|different|other|anderen?|sorts? of|kinds? of|types? of) +)?([^\W\d_]+)")
_WAY_THERE = re.compile(r"(?i)^\W*(?:wie (?:komm(?:e|t|en)|gelang(?:e|t|en)|reis(?:e|t|en)) (?:ich|man|wir) (?:am (?:besten|schnellsten) |von \w+ )?(?:nach|zum|zur|in|ins|auf)|how (?:do|can) (?:i|we|you|one) get (?:from \w+ )?to)\b")
_HOW = re.compile(r"(?i)^\W*how (?:(?:do|can|should|could|would|does|did) (?:i|we|you|one|somebody|someone)|to) (?:(?:quickly|properly|easily|best) )?([a-z]+)\b(?= \w)")
_NUMBERS = frozenset('zwei drei vier fünf funf sechs sieben acht neun zehn elf zwölf zwolf dreizehn vierzehn fünfzehn sechzehn zwanzig dreißig hundert tausend two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen twenty thirty hundred thousand'.split())
_PEOPLE = frozenset('person man woman human people men women mensch mann frau menschen männer frauen'.split())
_GLOBE = frozenset('welt erde world earth global globe'.split())
_SAME = {'welt': 'erde', 'erde': 'welt', 'world': 'earth', 'earth': 'world'}
_WHEN = re.compile(r'(?i)\b(?:wann|when|in welchem jahr|welches jahr|what year|which year|seit wann|datum|date)\b')
_WHO = re.compile(r'(?i)\b(?:wer|wem|wen|who|whom|whose|wessen)\b')
_COUNT = re.compile(r'(?i)\b(?:wie ?viele?|wie (?:hoch|lang|groß|alt|schwer|tief|breit|weit|schnell|teuer|heiß|kalt|warm)|how (?:many|much|high|tall|long|old|big|large|heavy|deep|wide|far|fast|hot|cold))\b')
# "How deep", "how heavy": the figure on the page has a unit of this kind.
_LONG = r'(?:m|km|cm|mm|Meter\w*|Kilometer\w*|Zentimeter\w*|Millimeter\w*|met(?:re|er)s?|kilomet(?:re|er)s?|centimet(?:re|er)s?|miles?|mi|feet|foot|ft|inch(?:es)?|Lichtjahre\w*|light[- ]years?|AE|AU)\b(?!²|³|/)'
_WIDE = r'(?:km²|m²|ha\b|Hektar\w*|Quadrat\w+|square \w+|sq\.? ?\w+|hectares?|acres?)'
_TIME = r'(?:Sekunden?|Minuten?|Stunden?|Tagen?|Wochen?|Monaten?|Jahren?|seconds?|minutes?|hours?|days?|weeks?|months?|years?|min|h)\b'
_UNITS = [(re.compile(r'(?i)\b(?:' + a + r')\b'), re.compile(r'\d[\d.,\s]*(?:Millionen |Milliarden |Mio\.? |million |billion )?(?:' + b + ')')) for a, b in (
    ('hoch|höhe|tief|tiefe|breit|breite|weit|entfernt|entfernung|abstand|durchmesser|umfang|länge|länger|height|high|tall|deep|depth|wide|width|far|distance|diameter|length', _LONG),
    ('groß|größe|fläche|big|large|size|area', _LONG + '|' + _WIDE),
    ('schwer|wiegt|wiegen|gewicht|masse|heavy|weigh|weighs|weight|mass', r'(?:kg|g|t|mg|Tonnen|Kilogramm|Gramm|kilograms?|grams?|pounds?|lbs?|ton(?:ne)?s?)\b'),
    ('schnell|geschwindigkeit|höchstgeschwindigkeit|fast|speed', r'(?:km/h|m/s|mph|km/s|kn|Knoten|Stundenkilometer\w*|Kilometer pro|Meter pro|kilomet(?:re|er)s? per|met(?:re|er)s? per|miles per)'),
    ('heiß|kalt|warm|temperatur|siedepunkt|schmelzpunkt|siedet|schmilzt|kocht|hot|cold|temperature|boil|boils|boiling|melt|melts|melting', r'(?:°|K\b|Grad\b|degrees|Kelvin)'),
    ('alt|alter|lebenserwartung|old|age|lifespan', _TIME),
    ('lang|lange|dauert|dauerte|dauer|long|last|duration', _LONG + '|' + _TIME),
    ('kostet|kostete|kosten|preis|teuer|cost|costs|price|expensive', r'(?:€|Euro|Dollar|Mark|US-Dollar|dollars?|pounds|£)|[$€£]\s?\d'),
)]
_YEAR = re.compile(r'\b(?:1\d{3}|20\d\d|\d{1,2}\. (?:Jan|Feb|Mär|Apr|Mai|Jun|Jul|Aug|Sep|Okt|Nov|Dez))|\b\d{3,4} (?:v\. Chr|BC)')
# What stands in front of a question and says nothing about it.
_FRONT = re.compile(r'''(?ix)^\W*(?:(?:hey|hi|hallo|ok(?:ay)?|gen|genesis|und|also|so|and|well|now|please|bitte|danke|thanks|sag(?:\ mal)?|say)\b[\s,.!:]*)*
 (?:(?:kannst|könntest|würdest)\ du\ (?:mir\ |uns\ )?(?:bitte\ |mal\ |kurz\ |genau\ |vielleicht\ )*(?:etwas\ |was\ |mehr\ )?(?:über|zu|von)\ (?=.*(?:sagen|erzählen|erklären|verraten)\W*$)
 |(?:kannst|könntest|würdest)\ du\ (?:mir\ |uns\ )?(?:bitte\ |mal\ |kurz\ |genau\ |vielleicht\ )*(?:(?:sagen|erklären|erzählen|verraten|beschreiben|nachsehen|nachschauen|nachschlagen|nachgucken|herausfinden|prüfen|schauen|gucken|sehen)\b,?\s*(?:ob\ )?)?
 |(?:(?:schau|guck|sieh|seh|schlag)e?(?:\ (?:doch|bitte|mal|kurz|schnell|eben|einmal))*(?:\ nach)?|finde?(?:\ (?:bitte|mal))*\ (?:heraus|raus))\W+(?=(?:ob|wer|was|wann|wo\w{0,5}|wie\w{0,3}|warum|weshalb|welche\w?|wem|wen|wessen|in\ welche\w|seit\ wann)\b)(?:ob\ )?
 |such(?:e)?\ (?:bitte\ |mal\ )*nach\ |(?:please\ )?search\ for\ 
 |(?:(?:can|could|would|will)\ you\ (?:please\ |kindly\ |quickly\ )?|please\ )?(?:look\ up|check|find\ out|look|see)(?:\ for\ (?:me|us))?\W+(?=(?:if|whether|who|what|when|where|which|why|how|whose|whom|in\ which|since\ when)\b)(?:(?:if|whether)\ )?
 |(?:(?:can|could|would|will)\ you\ (?:please\ |kindly\ |quickly\ )?|please\ )?look\ (?:up|into)\ 
 |(?:sag|erklär|erkläre|erzähl|erzähle|nenn|nenne|beschreib|beschreibe|verrat|zeig|zeige)\ (?:mir\ |uns\ |doch\ )*(?:bitte\ |mal\ |kurz\ |genau\ |doch\ )*(?:etwas\ |was\ |mehr\ |alles\ )?(?:über\ |zu\ |von\ |vom\ |zum\ )?
 |(?:was|wie\ viel)\ weißt\ du\ (?:alles\ |so\ )?(?:über|zu|von)\ |weißt\ du(?:\ vielleicht|\ zufällig|\ eigentlich)?,?\s+
 |ich\ (?:möchte|will|würde|wüsste|muss)\ (?:gern(?:e)?\ |mal\ |bitte\ )*(?:wissen|etwas\ über|mehr\ über|alles\ über),?\s*|ich\ (?:frage\ mich|suche\ informationen\ (?:über|zu)),?\s*|mich\ interessiert,?\s*
 |(?:can|could|would|will)\ you\ (?:please\ |kindly\ )?(?:tell\ (?:me|us)|explain|describe|say)\ (?:to\ (?:me|us)\ )?(?:please\ )?(?:something\ |more\ |a\ bit\ |all\ )?(?:about\ )?
 |(?:please\ )?(?:tell|give|show)\ (?:me|us)\ (?:please\ )?(?:something\ |more\ |a\ bit\ |everything\ |all\ |information\ |facts\ |some\ facts\ )*(?:about\ |on\ )?|(?:explain|describe|define)\ (?:to\ (?:me|us)\ |me\ )?
 |what\ do\ you\ know\ about\ |do\ you\ (?:happen\ to\ )?know,?\s+|i(?:'d|\ would)\ (?:like|love)\ to\ know,?\s*(?:more\ about\ |about\ )?|i\ (?:want|need)\ to\ know,?\s*(?:about\ )?|i\ wonder,?\s*)?''')
# "Schau in deinen Büchern nach, …", "What does Wikipedia say about …": the book is only named, it is not what is asked for.
_BOOK = r'(?:(?:deine[nmr]?|meinen?|unseren?|your|my|our) (?:offline[- ]?)?(?:bücher|büchern|buch|lexikon|lexika|books|encyclop\w+)|(?:der |die |the )?(?:deutschen? |englischen? |german |english )?wikipedia)'
_TOLD = re.compile(r'(?i)^\W*(?:was (?:(?:steht|findest du|findet man) (?:in|bei)|sagt|sagen|schreibt|schreiben|weiß|wissen) ' + _BOOK + r'|what (?:does|do) ' + _BOOK + r' (?:say|know|write|tell (?:me|us))|what (?:is|can you find|do you find) (?:there )?in ' + _BOOK + r') (?:über|zu|zum|zur|von|about|on) ')
_SHELF = re.compile(r'(?i),?\s*(?<!\w)(?:(?:laut|according to) ' + _BOOK + r'|(?:in|aus|from) (?:deine[nm]|meinen|unseren|your|my|our) (?:offline[- ]?)?(?:büchern|buch|lexikon|lexika|books|encyclop\w+))(?!\w),?')


# "Gib mir bitte ein Rezept für …", "Hast du eine Anleitung zum …?", "Can you give me a recipe for …"
_GIVE = re.compile(r"(?i)^\W*(?:(?:kannst|könntest|würdest) du |(?:can|could|would) you )?(?:(?:mir|uns|bitte|please) )*(?:gib|gibst|zeig\w*|nenn\w*|such\w*|find\w*|ich (?:brauche|suche|möchte|hätte gern\w*)|hast du|kennst du|gibt es|give|show|find|do you (?:have|know)|i (?:need|want)|i(?:'m| am) looking for|is there|(?=(?:ein\w*|a|the|some)\b))"
                   r"(?: (?:mir|uns|me|us|bitte|please|auch|vielleicht|gerade|mal|zufällig))*(?: ?\b(?:ein|eine|einen|a|an|the|das|die|some|any|gute[sn]?|good|einfache[sn]?|easy|simple|leckeres|schnelles|quick))* ?\b(?=(?:koch|back)?(?:rezepte?|recipes?|anleitung|reparaturanleitung|guide)\b)")


def core_of(text):
    """The question itself: without "Can you tell me …" or "Look in your books …" in front."""
    text = ' '.join(str(text or '').split())
    said = _TOLD.sub('', text, count=1)
    if _SHELF.search(said):
        said = re.sub(r' (?=[?!.,])', '', ' '.join(_SHELF.sub(' ', said).split()))
    if m := _GIVE.match(said):
        said = re.sub(r'(?i) (?:geben|zeigen|nennen|heraus|raussuchen|heraussuchen|suchen|sagen)(?=\W*$)', '', said[m.end():])
    said = re.sub(r'(?i)^(?:mir|uns|me|us)\b[, ]+(?=(?:wie|was|wer|wo|wann|warum|how|what|who|where|when|why)\b)', '', _FRONT.sub('', said, count=1).strip(' ,:'))
    return said or text


_stem_cache = {}


def _stem(word, german):
    key = word, german
    out = _stem_cache.get(key)
    if out is None:
        if len(_stem_cache) > 60000:
            _stem_cache.clear()
        folded = zimfind.fold(word)
        out = _stem_cache[key] = (stems.german if german else stems.english)(folded)
    return out


def _keys(text, german):
    """The words of a text in the form in which they are compared."""
    return [_stem(w, german) for w in zimfind.words(text)]


class Question:
    """What a question is about: its words, the runs of words that may be a title, and what is asked about the thing."""

    def __init__(self, text, language='', aside=()):
        """aside: words that every page of the book is about, like "Python" in the manual of Python; they do not say which page is meant."""
        self.text = core_of(text)
        self.german = evidence.is_german(re.sub(r'(?<=\w )War\b', '', self.text)) or language == 'de' and not re.search(r'(?i)\b(?:the|what|who|how|which|when|where|is|of)\b', self.text)
        found = [(m[0], m.start(), m.end()) for m in WORD.finditer(self.text)]
        self.words = [w for w, _, _ in found]
        loud = re.search(r'[a-zäöü]{2}', self.text)                   # "EXPLAIN" and "WHO" are names, "explain" and "who" are not
        # "The Cold War", "the Isle of Man", "Who is Will Smith?": small words of one language are names in the other one.
        light = [w.lower() in LIGHT and not (loud and len(w) > 2 and w.isupper()) and not (i and (w == 'War' or not self.german and w in ('Will', 'Man', 'Art', 'Hat', 'Die', 'May', 'Tag', 'Not'))) for i, w in enumerate(self.words)]
        if self.german and len(self.words) > 2 and self.words[1].lower() in ('ich', 'man', 'wir', 'es', 'er', 'sie', 'du'):
            light[0] = True                      # "Darf man …", "Brauche ich …": the first word is a verb
        low = [w.lower() for w in self.words]
        said = set(low) - ({'die'} if self.german else set())     # the German article is no English death
        if _WAY_THERE.search(self.text):
            said.add('anreise')
        self.asks = [i for i, (q, _) in enumerate(ASKS) if q & said]
        # In German a name or a thing has a capital letter: "gebaut" is no title then.
        capitals = self.german and any(w[:1].isupper() for w in self.words[1:])
        top = [w for w in low if _TOP.match(w) and w not in _NOT_TOP]
        # "Cold War", "Big Ben", "der Kalte Krieg": asked words with a capital letter in front of another one belong to the name.
        own = {a for a, b in zip(self.words, self.words[1:]) if b[:1].isupper() and a in (('Kalte', 'Kalter', 'Kalten', 'Große', 'Großer', 'Großen', 'Tote', 'Totes', 'Toten', 'Hohe', 'Hohen', 'Heiße') if self.german else ('Cold', 'Big', 'Great', 'Deep', 'Dead', 'Hot', 'High'))}
        asked = {w for i in self.asks for w in ASKS[i][0]} - {w.lower() for w in own}
        self.about = [w for w, l in zip(self.words, light) if not l and len(w) > 1]
        self.subject = [w for w in self.about if w.lower() not in asked and not (capitals and w[:1].islower() and not w[:1].isdigit())] or [w for w in self.about if w.lower() not in asked] or self.about
        self.subject = [w for w in self.subject if w.lower() not in aside] or self.subject
        # "The longest river in the world", "der Erde": every page says it in its own way.
        if any(i < SUPER for i in self.asks) and (less := [w for w in self.subject if w.lower() not in ('welt', 'erde', 'world', 'earth')]):
            self.subject = less
        self.kinds = {m[1].lower() for m in _KIND.finditer(self.text)}
        if m := _HOW.match(self.text):           # "How do I undo the last commit?": the page may call it reset
            self.kinds.add(m[1].lower())
        if not any(w.lower() not in self.kinds for w in self.subject):
            self.kinds = set()                   # "Which planet is the largest?": there is nothing else
        subject = {w.lower() for w in self.subject}
        self.spans = []
        for m in re.finditer(r'[„“"»«‚‘]([^„“"»«‚‘’]{2,80})[“”"«»‘’]', self.text):
            self.spans.append(m[1].strip())
        n, runs = len(self.words), []
        for i in range(n):
            for j in range(i + 1, min(n, i + 7) + 1):
                ends = low[i], low[j - 1]
                if light[i] and not (self.words[i][:1].isupper() and i and self.words[i].isalpha()) or light[j - 1] or ends[0] not in subject and j - i == 1 or ends[1] not in subject and ends[0] not in subject:
                    continue
                if any(self.text[found[k][2]:found[k + 1][1]].strip(" -–'’." if len(self.words[k]) <= 2 else " -–'’") for k in range(i, j - 1)):
                    break                       # a comma or a full stop ends a name, but not "John F. Kennedy"
                runs.append((sum(not x for x in light[i:j]), j - i, -i, self.text[found[i][1]:found[j - 1][2]]))
        self.spans += [r[3] for r in sorted(runs, reverse=True)]
        self.spans = list(dict.fromkeys(self.spans))[:24]
        self.compare = evidence.comparison(self.text)
        # "The highest", "the first": how such a word begins, in all its forms and in the words a page may use for it.
        after = {b for a, b in zip(low, low[1:]) if a in top and (b not in LIGHT and b not in self.kinds or b in _PEOPLE)}
        self.top_of = _PEOPLE if after & _PEOPLE else after if len(after) == 1 else set()        # the highest mountain, the first president
        self.top = tuple({re.sub(r'(?<=st)e[nrsm]?$|(?<=t)e[nrsm]?$|e[nrsm]?$', '', w) for w in top + [w for i in self.asks if i < SUPER for w in ASKS[i][1]]}) if top and not self.compare else ()

    def wants(self):
        """The words a page uses for what is asked."""
        return {w for i in self.asks for w in ASKS[i][1]}


# ---- which page ------------------------------------------------------------------------------------------------------

_LIST = re.compile(r'(?i)^(?:list of|lists of|liste (?:der|von|des|aller)|index of|outline of)\b')
_LIST_WANTED = re.compile(r'(?i)\b(?:lists?|listen?|which|welche[nr]?|name|names|nenne\w*|alle|all|how many|wie ?viele)\b')
_SMALL_WORDS = frozenset('of the and in on at for to a an or by from with de la von der die das des und im am zu zur zum für mit aus auf dem den'.split())


def spellings(phrase):
    """How a title may be written that somebody typed like this."""
    phrase = ' '.join(phrase.replace('’', "'").split())
    words = phrase.split(' ')
    title = ' '.join(w if w[:1].isupper() or i and w.lower() in _SMALL_WORDS else w[:1].upper() + w[1:] for i, w in enumerate(words))
    out = [phrase[:1].upper() + phrase[1:], title]
    if len(words) > 1:
        out.append(phrase[:1].upper() + phrase[1:].lower())
    if len(phrase) <= 5 and phrase.islower():
        out.append(phrase.upper())
    if re.search(r'(?i)ae|oe|ue', phrase):
        out.append(re.sub('(?i)(?<![aeq])([aou])e', lambda m: {'a': 'ä', 'o': 'ö', 'u': 'ü', 'A': 'Ä', 'O': 'Ö', 'U': 'Ü'}[m[1]], out[0]))
    if len(words) == 1 and len(phrase) > 5 and phrase[-1] == 's':
        out.append(out[0][:-1])                 # des Eiffelturms, Einstein's
    return [p.replace(' ', '_') for p in dict.fromkeys(out)]


class Found:
    """A page that may answer the question."""
    __slots__ = ('entry', 'names', 'exact', 'rank', 'fit', 'said', 'source', 'title', 'points', 'best', 'parts', 'many', 'tells')

    def __init__(self, entry):
        self.entry, self.names = entry, {entry.title or entry.path.replace('_', ' ')}
        self.exact, self.rank, self.fit, self.said, self.points, self.best = 0, 0.0, 0.0, 0.0, 0.0, 0.0
        self.source, self.title, self.parts, self.many, self.tells = '', '', [], False, False


_DIET = re.compile(r'(?i)\b(?:vegan\w*|vegetari\w*|gluten\w*|low[ -]\w+|sugar[ -]free|zuckerfrei\w*|diabet\w*|diet|diät\w*|dairy[ -]free|laktosefrei\w*|eggless|keto)\b')
# In a book of many books the name of the book stands in front of the name of the page.
SHELF = re.compile(r'(?:Kochbuch/ ?|Cookbook:|(?:Kochbuch|Cookbook): ?)(?=\S)')
_LISTING = re.compile(r'(?:Kategorie|Category|Wikibooks|Hilfe|Help|Benutzer|User|Vorlage|Template|Kochbuch): ?\S|(?:Kochbuch/ ?|Cookbook:)(?:Table of Contents|Recipes|Rezepte)\b')


class Search:
    """Looks for the pages of one book that fit a question."""

    def __init__(self, one, question):
        self.one, self.q, self.book, self.german, self.found = one, question, one.book, one.language() == 'de', {}
        self.titles, self.text = one.index('title'), one.index('fulltext')
        self.rare = {}
        self.need = {}
        for w in question.subject:
            for k in _keys(w, self.german):
                self.need[k] = max(self.need.get(k, 0), self.weight(k, w) * (0.25 if w.lower() in question.kinds else 1))
        self.core = {k for w in question.subject if w.lower() not in question.kinds and not _TOP.match(w) for k in _keys(w, self.german)} or set(self.need)
        self.asked = {k for w in question.wants() for k in _keys(w, self.german)}
        self.extra = {k for w in question.about for k in _keys(w, self.german)} - set(self.need)
        asking = {w for i in question.asks for w in ASKS[i][0]}
        self.asking = {k for w in question.about if w.lower() in asking for k in _keys(w, self.german)} & self.extra

    def weight(self, key, word=''):
        """How much a word says: a rare one much, one that stands on every second page nearly nothing."""
        if key not in self.rare:
            index = self.text or self.titles
            often = index.often(index.mark + key) if index else 0
            self.rare[key] = max(0.15, math.log((index.count + 1) / (often + 1)) if index and often else 6.0 if index else 2.0 + len(key) / 4)
        return self.rare[key]

    def add(self, entry, name='', exact=0, rank=0.0):
        entry = self.book.follow(entry)
        if entry is None or entry.kind != self.book.kind or not self.book.mime(entry).startswith('text/html'):
            return None
        hit = self.found.get(entry.number)
        if hit is None:
            hit = Found(entry)
            if self.one.kind == 'wikibooks':     # "Kochbuch/ Eierpfannkuchen", "Cookbook:Pancake": the page is called like its last part
                if _LISTING.match(entry.title):
                    return None
                if part := SHELF.match(entry.title):
                    hit.names.add(entry.title[part.end():])
            self.found[entry.number] = hit
        if name:
            hit.names.add(name.replace('_', ' '))
        hit.exact, hit.rank = max(hit.exact, exact), max(hit.rank, rank)
        return hit

    def exact(self, spans):
        """Titles and redirects that are written exactly like a part of the question."""
        tried, hits = set(), 0
        for span in spans:
            size = sum(w.lower() not in LIGHT for w in WORD.findall(span))
            for path in spellings(span):
                if path in tried or len(tried) > 60:
                    continue
                tried.add(path)
                entry = self.book.find(path)
                if entry and self.add(entry, path, size):
                    hits += 1
                    break
        return hits

    def by_title(self, words, limit=12):
        """Pages whose title holds all these words, in any order and with any ending."""
        if self.titles and words:
            need = len({self.titles.form(w)[0] for w in words})
            for page, points, _ in self.titles.search(words, limit, need):
                self._take(self.titles, page)

    def by_text(self, words, limit=10):
        """Pages that speak about these words."""
        if not self.text or not words:
            return
        rows = self.text.search(words, limit, max(1, math.ceil(len(set(words)) * 0.5)))
        best = rows[0][1] if rows else 1
        for page, points, _ in rows:
            self._take(self.text, page, points / best)

    def by_lead(self, words, look=60, seconds=1.0):
        """Pages whose first lines say it themselves: "… is the highest mountain in Germany". One look at the beginning of many pages."""
        words = [w for w in dict.fromkeys(words) if not self.text or self.text.often(self.text.form(w)[0])]
        if not self.text or not words:
            return
        globe, best, until = {w.lower() for w in self.q.words} & _GLOBE, [], time.monotonic() + seconds
        ways = [words] + [[_SAME.get(w.lower(), w) for w in words]] * any(w.lower() in _SAME for w in words)      # "of the world" or "on Earth"
        rows = [[p for p, _, _ in self.text.search(way, look, len({self.text.form(w)[0] for w in way}))] for way in ways]
        for place, page in enumerate(dict.fromkeys(p for some in itertools.zip_longest(*rows) for p in some if p is not None)):
            kind, _, path = self.text.address(page).partition('/')
            entry = self.book.follow(self.book.find(path, kind) if len(kind) == 1 else None)
            if entry is None or not self.book.mime(entry).startswith('text/html'):
                continue
            for text in booktext.beginning(self.book.data(entry)[:300000].decode('utf-8', 'replace')):
                if points := self.says_it(text, globe):
                    best.append((points, -place, entry))
                    break
            if time.monotonic() > until:
                break
        for points, place, entry in sorted(best, key=lambda b: (-b[0], -b[1]))[:4]:
            if hit := self.add(entry, entry.title, 0, 1.0):
                hit.said = 0.45 + 0.1 * points

    def says_it(self, text, globe):
        """Whether a text says that something is the highest, first … of what was asked: all words near each other. 0 for no, up to 3."""
        line = [w for w in zimfind.words(text) if w not in LIGHT or w in ('first', 'last', 'only', 'most', 'man')]
        of, best = {k for w in self.q.top_of for k in _keys(w, self.german)}, 0
        for i, w in enumerate(line):
            if w.startswith(self._tops()):
                after = [_stem(x, self.german) for x in line[i + 1:i + 6]]
                near = {_stem(x, self.german) for x in line[max(0, i - 4):i]} | set(after)
                if self.core <= near and (not of or of & set(after[:2])):
                    best = max(best, 1 + (not globe or bool(near & {_stem(g, self.german) for g in _GLOBE})) + (not of or after[:1] != [] and after[0] in of))
        return best

    def _tops(self):
        return tuple(zimfind.fold(w) for w in self.q.top)

    def _take(self, index, page, rank=0.0):
        kind, _, path = index.address(page).partition('/')
        entry = self.book.find(path, kind) if len(kind) == 1 else None
        if entry:
            self.add(entry, entry.title, 0, rank)

    def judge(self, hit):
        """How well the title fits: every word of the title is in the question, and the words of the question that matter are in the title."""
        total, best = sum(self.need.values()) or 1, 0.0
        have = set(self.need) | self.extra | self.asked
        # Two names can have the same stem (Bayern, Bayer, Bayes): a word that is written as in the question counts more.
        written, often = {zimfind.fold(w) for w in self.q.words}, collections.Counter(k for w in self.q.words for k in _keys(w, self.german))
        for name in hit.names:
            core, _, note = name.partition(' (')
            keys = [k for w in WORD.findall(core) if w.lower() not in LIGHT for k in _keys(w, self.german)] or _keys(core, self.german)
            if not keys:
                continue
            listed = _LIST.match(core) and not self.q.top and not _LIST_WANTED.search(self.q.text)
            all_of = sum(self.weight(k) for k in keys)          # "Earth–Moon–Earth" is not the title for earth and moon
            inside = sum(self.weight(k) * min(n, max(1, often[k])) for k, n in collections.Counter(keys).items() if k in have)
            if not set(zimfind.words(core)) & written:
                inside *= 0.9
            covers = sum(self.need.get(k, 0) for k in set(keys))
            fit = (inside / all_of) ** 2 * (0.25 + 0.75 * covers / total)
            if self.one.kind == 'wikibooks' and ' ' not in core and any(len(w) > 4 and core.lower().endswith(w) for w in (s.lower() for s in self.q.subject)):
                fit = max(fit, 0.5)              # "Eierpfannkuchen" are Pfannkuchen
            if note:
                more = {k for k in _keys(note, self.german)}
                fit *= 1.02 if more & have else 0.8
            if self.one.kind == 'wikibooks' and (m := _DIET.search(name)) and m[0].lower() not in self.q.text.lower():
                fit *= 0.3                       # nobody asked for the vegan one
            best = max(best, fit * 0.7 if listed else fit)
        hit.fit = best
        return best

    def run(self, names=()):
        """All pages that may answer the question, the most likely first. names: titles that somebody else proposed; what the pages say decides."""
        for name in list(names)[:3]:
            if not self.exact([name]):
                for part in name.split(', ')[:3]:                # "Mount Everest, K2" are two titles, "Washington, D.C." is one
                    if not self.exact([part]):
                        self.by_title([w for w in zimfind.words(part) if w not in LIGHT], 2)
        named, q = set(self.found), self.q
        self.exact(q.spans)
        words = [w for s in q.subject for w in zimfind.words(s)]
        self.by_title(words)
        for span in q.spans[:4]:
            part = [w for w in zimfind.words(span) if w not in LIGHT]
            if part and part != words:
                self.by_title(part, 6)
        about = [w for s in q.about for w in zimfind.words(s)]
        self.by_text(list(dict.fromkeys(words + about))[:12])
        if q.top:
            self.by_lead(words + about)
        for number, hit in self.found.items():
            self.judge(hit)
            if number in named:
                hit.fit, hit.rank = max(hit.fit, 0.6), 1.0
            hit.fit = max(hit.fit, hit.said)
        if said := max((h.said for h in self.found.values()), default=0):       # the page about mountains stands behind the mountain that calls itself the highest
            general = self.core | {k for w in q.top_of for k in _keys(w, self.german)}
            for hit in self.found.values():
                if not hit.said and all({k for w in WORD.findall(name.partition(' (')[0]) if w.lower() not in LIGHT for k in _keys(w, self.german)} <= general for name in hit.names):
                    hit.fit = min(hit.fit, said - 0.1)
        return sorted(self.found.values(), key=lambda h: -(h.fit * 3 + h.rank + min(h.exact, 4) * 0.15))


# ---- which parts of the page -----------------------------------------------------------------------------------------

_MANY = re.compile(r'(?i)(?:begriffsklärung|disambiguation)\b|\bmay (?:also )?refer to\b|\bsteht für\b|\bbezeichnet:?$|\bist der (?:Name|Familienname|Vorname) (?:folgender|von)\b|\b(?:could|can|may) mean\b')
_FLAT = str.maketrans('äöüáàâãåéèêëíìîóòôõøúùûñçÄÖÜÁÀÂÃÅÉÈÊËÍÌÎÓÒÔÕØÚÙÛÑÇ', 'aouaaaaaeeeeiiiooooouuuncAOUAAAAAEEEEIIIOOOOOUUUNC')


def _pieces(text, size=220):
    """A long paragraph in pieces of whole sentences."""
    if len(text) <= size:
        return [text]
    out, now = [], ''
    for s in re.split(r'(?<=[.!?])\s+(?=[^\Wa-zäöüß_])', text):
        if now and len(now) + len(s) >= size:
            out.append(now)
            now = ''
        now = (now + ' ' + s).strip()
        while len(now) > 2 * size:
            out.append(now[:size])
            now = now[size:]
    return out + [now] if now else out


def _sentence(text):
    """A line of a list or of the facts box, closed like a sentence, so that nobody reads two lines as one."""
    text = text.strip().rstrip(';,')
    return text if text[-1:] in '.!?:' else text + '.'


# "When was … founded": the chapter that tells the history of the thing itself.
_PAST = re.compile(r'(?i)(?:^| – )(?:geschichte|history|gründung|foundation|founding|entstehung|origins?|ursprung|anfänge|early history)\b')


class Part:
    """One paragraph, line or fact of a page, with its points for the question."""
    __slots__ = ('place', 'chapter', 'kind', 'text', 'points')

    def __init__(self, place, chapter, kind, text, points):
        self.place, self.chapter, self.kind, self.text, self.points = place, chapter, kind, text, points

    def said(self):
        return _sentence(self.text) if self.kind in 'ltf' else self.text


# The box of a German page about an illness holds nothing but its numbers in the lists of the health service.
_CODES = re.compile(r'(?:Klassifikation nach ICD|ICD-1\d online|[A-Z]\d\d(?:\.[\d-]+)?[*+!]?: |[A-Z0-9]{2}\d[A-Z0-9](?:\.[\dA-Z]+)?: )')


class Reader:
    """Judges the pages of one book for one question."""

    def __init__(self, search):
        self.s, self.q = search, search.q
        german, text = search.german, search.q.text
        self.total = sum(search.need.values()) or 1
        self.numbers = set(re.findall(r'\d+', text))
        words = [_keys(w, german) for w in search.q.words if w.lower() not in LIGHT and len(w) > 1]
        pairs = {(a[-1], b[0]): search.weight(a[-1]) + search.weight(b[0]) for a, b in zip(words, words[1:]) if a and b}
        self.pairs = {p: 1.8 * w / sum(pairs.values()) for p, w in pairs.items()}
        m = re.search(r'(?i)\b(?:how many|wie ?viele?)\s+([^\W\d_]+(?:\s+[^\W\d_]+)?)', text)
        self.counted = {k for w in m[1].split() if w.lower() not in LIGHT for k in _keys(w, german)} if m else set()
        self.when, self.who, self.much = (bool(rule.search(text)) for rule in (_WHEN, _WHO, _COUNT))
        self.unit = next((unit for asked, unit in _UNITS if asked.search(text)), None) if self.much or not self.who and not self.when else None
        # A quick look first: a part in which none of these words even begins needs no closer look.
        starts = {k[:max(2, min(5, len(k) - (k[-1] == 'i')))] for k in set(search.need) | search.extra | search.asked}
        self.quick = re.compile('|'.join(sorted(map(re.escape, starts))) or '(?!)')

    def read(self, hit):
        """Loads a page and judges its parts. False when it holds nothing to read."""
        one, s = self.s.one, self.s
        try:
            hit.source = one.book.data(hit.entry).decode('utf-8', 'replace')
        except zim.Broken:
            return False
        page = booktext.read(hit.source, hit.entry.title or hit.entry.path.replace('_', ' '), one.kind == 'wiktionary')
        lines = booktext.lines(page)
        first = ' '.join(t for _, k, t in lines[:3] if k in 'pl')[:400]
        hit.title, hit.many = page.title, bool(_MANY.search(first) or _MANY.search(hit.entry.title)) and sum(k == 'l' for _, k, _ in lines) >= 2
        named = {k for name in hit.names for k in _keys(name, s.german)}
        about, lead = named & set(s.need), True
        for chapter, kind, text in lines:
            for piece in _pieces(text) if kind == 'p' else [text[:600]]:
                points = self.value(chapter, kind, piece, about) if piece != page.title else 0.0
                if lead and kind == 'p' and len(piece) > 60:
                    points, lead = points + 0.8, False          # the first paragraph says what the thing is
                hit.parts.append(Part(len(hit.parts), chapter, kind, piece, points))
            if len(hit.parts) > 6000:
                break
        for p in hit.parts:                      # what stands further up is more about the thing itself
            p.points += 0.5 * (1 - p.place / len(hit.parts)) if p.points > 1 else 0
        top = sorted(hit.parts, key=lambda p: -p.points)[:12]
        said = {k for p in top for k in _keys(p.text, s.german)}
        covers = sum(w for k, w in s.need.items() if k in said or k in named) / self.total
        hit.tells = not s.asked or bool(said & s.asked)
        hit.best = top[0].points if top else 0.0
        hit.points = 2.4 * hit.fit + 0.6 * hit.rank + 0.5 * hit.best + 1.2 * covers + min(hit.exact, 4) * 0.12 - 2.0 * hit.many - 0.8 * (not hit.tells)
        return bool(hit.parts)

    def value(self, chapter, kind, text, about):
        """How much a part says about what is asked. about: words the page itself is about; they need not be repeated."""
        s = self.s
        if not self.quick.search((chapter + ' ' + text).translate(_FLAT).lower()):
            return 0.0
        keys = _keys(text, s.german)
        have = set(keys)
        # On a page about Vienna every sentence is about Vienna, whether it says so or not.
        said = sum(w * (1 if k in have else 0.85) for k, w in s.need.items() if k in have or k in about)
        points = 2.4 * (said / self.total) ** 1.4
        if self.pairs:                           # "smallest country" stands on the page like in the question
            line = [k for k in keys if k not in LIGHT]
            points += sum(self.pairs.get(p, 0) for p in set(zip(line, line[1:])))
        if self.counted & have:                  # "206 bones"
            points += (2.2 if about else 1.2) * any(k in self.counted and any(x[:1].isdigit() or x in _NUMBERS for x in keys[max(0, i - 3):i]) for i, k in enumerate(keys))
        if s.extra:
            also = have | s.asking if have & s.asked else have      # "founded": the page may say "founding year"
            points += 0.8 * sum(s.weight(k) for k in s.extra if k in also) / sum(s.weight(k) for k in s.extra)
        head = set(_keys(chapter, s.german)) if chapter else set()
        points += 0.7 * bool(head & (set(s.need) - about)) + 0.5 * bool(head & s.asked)
        if len(told := head & (set(s.need) - about)) > 1:          # "Reading and Writing Files": the chapter is called like the question
            points += 1.2 * (sum(s.need[k] for k in told) / self.total) ** 2
        points += 0.7 * bool(self.when and _PAST.search(chapter))
        asked = len((set(_keys(text.split(':')[0], s.german)) if kind == 'f' else have) & s.asked)
        points += (2.2 if kind == 'f' else 1.0) * bool(asked) + 0.15 * min(3, asked)
        if self.when:
            points += 0.9 * bool(_YEAR.search(text))
        elif self.unit:
            points += 1.3 * bool(self.unit.search(text)) if set(s.need) & (have | about) else 0
        elif self.much:
            points += 0.5 * bool(re.search(r'\d', text))
        elif self.who:
            points += 0.3 * bool(re.search(r'[A-ZÄÖÜ]\w+ (?:von |van |de )?[A-ZÄÖÜ]\w+', text))
        return points + 0.5 * len(self.numbers & set(re.findall(r'\d+', text)))

    # ---- parts for the prompt ----

    def _facts(self, hit, size):
        """The facts box as one part: what fits the question, then the first lines."""
        facts = [p for p in hit.parts if p.kind == 'f' and p.text != hit.title and (not _CODES.match(p.text) or re.search(r'(?i)\bicd|klassifikation|classification', self.q.text))]
        fits = sorted((p for p in facts if p.points >= hit.best - 1.2 and p.points > 1.4), key=lambda p: -p.points)[:6]
        chosen, long = [], len(hit.title) + 2
        for p in fits + [p for p in facts[:14] if p not in fits]:
            if long + len(p.text) < (size if p in fits else size * 0.55):
                chosen.append(p)
                long += len(p.text) + 2
        text = hit.title + ': ' + ' '.join(p.said() for p in sorted(chosen, key=lambda p: p.place))
        # A fact with the very name that was asked for ("Height: 330 m") is the best answer a page can give.
        named = any(p.points > 1.4 and set(_keys(p.text.split(':')[0], self.s.german)) & self.s.asked for p in chosen)
        return (max((p.points for p in chosen), default=0) + 1.2 * named, text, 'facts', '') if len(chosen) > 1 or fits else None

    def _lead(self, hit, size, used):
        """The beginning of the page."""
        texts = [p for p in hit.parts if p.kind != 'f']
        text, best = '', 0.0
        for p in [p for p in texts if not p.chapter] or texts[:3]:
            if text and len(text) + len(p.text) > size:
                break
            text, best = (text + ' ' + p.said()).strip()[:size], max(best, p.points)
            used.add(p.place)
        return (best, text, '', '') if text else None

    def _around(self, hit, part, size, used):
        """A part with its neighbours: they say what the sentence is about."""
        group, long, low, high = [part], len(part.text), part.place - 1, part.place + 1
        used.add(part.place)
        while long < size * 0.75:
            near = [p for i in (low, high) if 0 <= i < len(hit.parts) for p in [hit.parts[i]] if i not in used and p.kind != 'f' and p.chapter == part.chapter and long + len(p.text) < size]
            if not near:
                break
            p = max(near, key=lambda p: p.points)
            group.append(p)
            used.add(p.place)
            long += len(p.text) + 1
            low, high = min(low, p.place - 1), max(high, p.place + 1)
        return part.points, ' '.join(p.said() for p in sorted(group, key=lambda p: p.place))[:size], part.chapter.split(' – ')[-1], part.chapter

    def choose(self, hits, room, most=4):
        """The parts of the best pages that go into the prompt, best page first: [(page, [(points, text, heading, chapter)])]."""
        size, top, all_of, short = min(PART, max(500, room // 3)), hits[0], [], []
        sure = top.fit >= 0.85 and top.tells
        for n, hit in enumerate(hits[:6]):
            used, own = set(), []
            if (hit is top or hit.fit >= 0.5) and (facts := self._facts(hit, size)):
                own.append(facts)
            if hit is top and sure or hit.fit >= 0.5 or hit.best < 1.0:
                if lead := self._lead(hit, size, used):
                    own.append((lead[0] + 1.5 * sure * (hit is top),) + lead[1:])
            for p in sorted((p for p in hit.parts if p.kind != 'f' and p.place not in used), key=lambda p: -p.points)[:3]:
                if p.points > 0.9 and p.place not in used:
                    own.append(self._around(hit, p, size, used) if p.place or p.chapter else self._lead(hit, size, used))
                    if own[-1] and len(own[-1][1]) < 80 and len(own) > 1 and own[-2]:         # too short to stand alone: it joins the part before
                        part, own[-1:] = own[-1], []
                        own[-1] = (max(own[-1][0], part[0]), own[-1][1] + ' ' + part[1]) + own[-1][2:]
            if hit is top and len(own) > 1 and own[1] and own[0] and own[0][2] == 'facts' and len(own[0][1]) < 80 and set(_keys(own[0][1], self.s.german)) & self.s.asked:
                fact = own.pop(0)                # "Weight: 2.2–14 kg" is short and all that was asked: it goes in front of the next part
                own[0] = (max(own[0][0], fact[0]), fact[1] + ' ' + own[0][1]) + own[0][2:]
            for part in own:
                if part and not (sure and hit is not top and part[0] < top.best + 0.3):
                    if len(part[1]) >= 80:
                        all_of.append((part[0] + 0.6 * hit.fit - 0.05 * n, n, hit, part))
                    elif hit is top and len(part[1]) >= 12:
                        short.append((part[0] + 0.6 * hit.fit, n, hit, part))
        if not any(x[2] is top for x in all_of):
            all_of += short                      # a page of one short sentence says it too
        all_of.sort(key=lambda x: (-x[0], x[1]))
        best, long, taken = all_of[0][0] if all_of else 0, 0, []
        mine = next((x for x in all_of if x[2] is top), None)            # the best page always speaks first
        for x in ([mine] if mine else []) + [x for x in all_of if x is not mine]:
            if len(taken) >= most or len(taken) >= 2 and x[0] < best * 0.5:
                break
            if long + len(x[3][1]) > room or sum(t[2] is x[2] for t in taken) >= (most if x[2] is top else 2):
                continue
            taken.append(x)
            long += len(x[3][1])
        order = list(dict.fromkeys(x[2] for x in taken))
        return [(hit, [x[3] for x in sorted(taken, key=lambda x: x[3][2] != 'facts' and 1 + bool(x[3][2])) if x[2] is hit]) for hit in order]


def known(one, question):
    """The question with mistyped names put right, or None when its main word stands on no page of this book: then the book cannot answer."""
    index, titles, text = one.index('fulltext') or one.index('title'), one.index('title'), question.text
    if index is None:
        return question
    titled = {w.lower() for span in question.spans if any(one.book.find(path) for path in spellings(span)) for w in WORD.findall(span)}
    for word in question.subject:
        if word.lower() in question.kinds or word.lower() in titled or any(one.book.find(path) for path in spellings(word)):
            continue
        for part in zimfind.words(word):
            if index.often(index.form(part)[0]):
                continue
            better = titles.near(part) if titles and len(part) > (5 if one.kind == 'devdocs' else 4) and part.isalpha() else ''
            if not better:
                return None
            text = re.sub(r'(?<!\w)' + re.escape(word) + r'(?!\w)', better[:1].upper() + better[1:] if word[:1].isupper() else better, text)
    return question if text == question.text else Question(text, 'de' if question.german else 'en')


def second(reader, search, hit):
    """A page that only lists what a word can mean leads to the pages it names."""
    book, more = search.book, []
    for line in booktext.drop(hit.source, '<!--htdig_noindex-->', '<!--/htdig_noindex-->').split('<li')[1:30]:
        m = re.search(r'<a\s[^<>]{0,300}?href="([^"#?]{1,300})', line[:800])
        if not m or len(more) >= 12:
            continue
        path = re.sub(r'^(?:\.\.?/)+(?:A/)?', '', urllib.parse.unquote(m[1]))
        entry = book.find(path) if '://' not in path else None
        if entry and (new := search.add(entry)) and not new.parts:
            new.fit = max(search.judge(new), hit.fit * 0.8)
            more.append(new)
    return more


def pages(one, question, names=(), read=8):
    """The pages of one book that answer the question, the best first, already read. names: titles somebody else proposed."""
    if not names and question.subject and (question := known(one, question)) is None:
        return None, []
    search = Search(one, question)
    reader, done, queue = Reader(search), [], search.run(names)[:read]
    while queue and len(done) < read * 2:
        hit = queue.pop(0)
        if not reader.read(hit):
            continue
        done.append(hit)
        if hit.many and len(done) <= 3:
            queue = second(reader, search, hit)[:6] + queue
        hit.source = one.address(hit.entry, hit.source)     # only its address is needed any more
    one.rest()
    return reader, sorted((h for h in done if not h.many), key=lambda h: -h.points)
