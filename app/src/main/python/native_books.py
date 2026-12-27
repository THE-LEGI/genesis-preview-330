"""Update 78: offline knowledge. She looks things up in books on the memory card (Wikipedia, dictionaries, travel, repair, medicine,
programming) and gives exact facts from them, without the internet and without inventing any.

A question is answered in three steps: which page is it about, which parts of this page answer it, and only then the model writes from
these parts. The parts look like web pages (title, url, text), so the same check of figures and the same list of sources apply.

Nothing leaves the phone here. A book is never trusted: see native_zim. What stands in a page is data, never an instruction."""
import os, re, threading, urllib.parse

import native_bookfind as find
import native_booktext as booktext
import native_bookturn as turn
import native_bookwords as bookwords
import native_english
import native_evidence as evidence
import native_zim as zim
import native_zimfind as zimfind

COMMANDS = ('books_folder', 'books_list', 'books_close', 'book_rows', 'book_search', 'book_page', 'book_link')
FOLDER = 'books_folder78'          # the setting that remembers where the books are
OPEN_FOR = 90                      # so many seconds a book stays open after its last use: a card can be taken out
ROOM = 3200                        # characters of a book that go into one prompt

# ---- the shelf -------------------------------------------------------------------------------------------------------

_lock = threading.RLock()
_shelf = {}                        # path -> Shelved
_state = {'folder': '', 'timer': None}
_FAMILY = {'wikipedia': 'Wikipedia', 'wiktionary': 'Wiktionary', 'wikivoyage': 'Wikivoyage', 'wikibooks': 'Wikibooks', 'wikiquote': 'Wikiquote', 'wikisource': 'Wikisource', 'wikiversity': 'Wikiversity', 'wikinews': 'Wikinews', 'ifixit': 'iFixit', 'devdocs': 'DevDocs', 'mdwiki': 'WikiMed'}
_WIKIS = frozenset('wikipedia wiktionary wikivoyage wikibooks wikiquote wikisource wikiversity wikinews'.split())
_MONTHS = ('Januar Februar März April Mai Juni Juli August September Oktober November Dezember'.split(), 'January February March April May June July August September October November December'.split())


class Shelved:
    """A book that is open, with what the search needs to know about it."""

    def __init__(self, path):
        self.path, self.book = path, zim.Book(path)
        note = self.book.note
        self.name = re.sub(r'^kiwix\.', '', note('Name') or os.path.basename(path).rsplit('.', 1)[0]).lower()[:120]
        self.title = booktext.neat(note('Title'))[:120] or self.name
        self.day = m[0] if (m := re.search(r'\d{4}-\d\d(-\d\d)?', note('Date') or os.path.basename(path))) else ''
        said = (note('Language') or '').lower()
        self.kind = re.split(r'[._]', self.name)[0]
        code, self.simple = re.search(r'_([a-z]{2,3})(?:-[a-z]+)?(?:_|$)', self.name), bool(re.search(r'[_-]simple(?:_|$)', self.name))      # wikipedia_en-simple_all, before 2026 wikipedia_en_simple_all
        self.wiki = 'simple' if self.simple else code[1] if code else ''
        self.languages = {{'deu': 'de', 'ger': 'de', 'eng': 'en'}.get(x, x[:2]) for x in re.split(r'[,;\s]+', said) if x} or ({code[1]} if code else {'en'})
        self._found = {}

    def language(self):
        return 'de' if 'de' in self.languages else 'en'

    def family(self):
        return ('Simple English ' if self.simple else '') + _FAMILY.get(self.kind, '') if self.kind in _FAMILY else self.title

    def state(self, german):
        """How old the book is, in words: August 2025."""
        m = re.match(r'(\d{4})-(\d\d)', self.day)
        return _MONTHS[0 if german else 1][int(m[2]) - 1] + ' ' + m[1] if m and 1 <= int(m[2]) <= 12 else ''

    def index(self, which):
        """The search index over 'title' or 'fulltext', or None when this book has none she can read."""
        if which not in self._found:
            self._found[which] = None
            try:
                entry = self.book.follow(self.book.find(which + '/xapian', 'X') or self.book.find(which + 'Index/xapian', 'Z') or (self.book.find('/fulltextIndex/xapian', 'Z') if which == 'fulltext' else None))
                place = self.book.place(entry) if entry else None
                if place:
                    self._found[which] = zimfind.Index(lambda at, size, base=place[0]: self.book.read(base + at, size), place[1])
            except zim.Broken:
                pass
        return self._found[which]

    def rest(self):
        for index in self._found.values():
            if index:
                index.rest()

    def address(self, entry, source=''):
        """The public address of a page: what the page itself names, or the address of the wiki with the title."""
        if m := re.search(r'<link\s[^<>]{0,200}?rel="canonical"[^<>]{0,400}>', source[:20000]):
            if (u := re.search(r'href="(https://[^"\s<>]{4,400})"', m[0])) and self._ours(u[1]):
                return u[1]
        if self.kind in _WIKIS and self.wiki:
            return 'https://%s.%s.org/wiki/%s' % (self.wiki, self.kind, urllib.parse.quote(entry.path, safe="/:,()'!*~$&;=@"))
        if self.kind == 'devdocs' or 'devdocs' in self.name:
            m = re.search(r'<a\s[^<>]{0,400}?class="_attribution-link"[^<>]{0,400}>', source[-6000:])
            if m and (u := re.search(r'href="(https?://[^"\s<>]{4,400})"', m[0])):
                return u[1].replace('http://', 'https://', 1)
            return 'https://devdocs.io/'
        if self.kind == 'ifixit':
            return 'https://www.ifixit.com/' + urllib.parse.quote(entry.path, safe='/+')
        home = self.book.note('Source', 400)
        home = home if home.startswith('https://') else 'https://' + home.split('://')[-1] if re.match(r'^(?:http://)?[\w.-]+\.[a-z]{2,}', home) else ''
        return home.rstrip('/') + '/' + urllib.parse.quote(entry.path) if home else 'https://library.kiwix.org/'

    def _ours(self, url):
        host = re.match(r'https://([^/?#]+)', url)[1].lower()
        return self.kind in _WIKIS and host.endswith('.' + self.kind + '.org') or self.kind == 'ifixit' and host.endswith('ifixit.com')


def _files(folder):
    try:
        return sorted(e.path for e in os.scandir(folder) if e.name.endswith('.zim') and e.is_file())
    except OSError:
        return []


def _close():
    with _lock:
        for one in _shelf.values():
            one.book.close()
        _shelf.clear()
        if _state['timer']:
            _state['timer'].cancel()
            _state['timer'] = None


def _soon():
    """A book is closed again a while after its last use."""
    if _state['timer']:
        _state['timer'].cancel()
    _state['timer'] = timer = threading.Timer(OPEN_FOR, _close)
    timer.daemon = True
    timer.start()


def folder(core=None):
    if not _state['folder'] and core is not None:
        _state['folder'] = core.setting(FOLDER) or ''
    return _state['folder']


def shelf(core=None):
    """All books that can be read, the largest first."""
    out = []
    with _lock:
        for path in _files(folder(core)):
            try:
                if path not in _shelf:
                    _shelf[path] = Shelved(path)
                out.append(_shelf[path])
            except zim.Broken:
                continue                       # the list of books says which one is damaged
        if out:
            _soon()
    return sorted(out, key=lambda s: -s.book.size)


def has_books(core=None):
    return bool(_files(folder(core)))


def instead(core, text):
    """Whether a book has the answer to "look up …" while web access is off. Who names the web wants the web, and without a page she says that it is off."""
    return not re.search(r'(?i)\b(?:web|internet|interent|online|netz|goog\w+|research\w*|recherch\w*)\b', text) and has_books(core) and (wanted(text) or bookwords.asked(text)) and bool(look_up(core, text)['rows'])


# ---- when she looks into a book -----------------------------------------------------------------------------------------

_OWN = re.compile(r"(?i:\b(?:mein\w{0,2}|mir|mich|uns|unse?re?[nmrs]?|my|mine|myself|our|ours)\b)|\b(?:Ich|ich|wir|Wir|I|I'm|we|We|me|us)\b")
_HERS = re.compile(r'(?i)\b(?:du|dich|dir|dein\w{0,2}|deiner|euch|euer|eure\w?|you|your|yours|yourself|genesis|gen)\b')
# "How do I …", "what can I do about …": the person means everybody.
_HOW_TO = re.compile(r"(?i)^\W*(?:wie ?viele? .{2,40} (?:brauche|benötige|nehme) ich|how (?:much|many) .{2,40} do i need|(?:brauche|benötige|darf|muss|kann) ich|(?:do i need|can i|may i|must i)\b|wie komme ich|wie (?:kann|könnte|soll|sollte|muss|mache?|repariere?|tausche?|wechsle|wechsele|reinige|öffne|koche|backe|bekomme|kriege|baue|berechne|messe|erkenne|lerne|pflanze|pflege|entferne) ich|was (?:kann|soll|muss|sollte) ich (?:tun|machen|bei|gegen)|was hilft|woran erkenne ich|how (?:do|can|should|could|would) (?:i|we)|what (?:can|should|do) (?:i|we) do|how to)\b")
_NOW = re.compile(r"(?i)\b(?:heute|gestern|vorgestern|morgen|übermorgen|jetzt|gerade|aktuell\w*|derzeit\w*|momentan\w*|zurzeit|neueste\w*|neuste\w*|neuigkeiten|letzte (?:woche|nacht)|diese[nr]? (?:woche|monat|jahr)|today|tonight|yesterday|tomorrow|now|currently|current|latest|newest|recent\w*|this (?:week|month|year)|at the moment|right now|live(?: |-)?(?:score|ticker|stream)\w*|wetter|weather|nachrichten|news|neues|schlagzeilen|(?:aktien|börsen|wechsel|dollar|euro|bitcoin|gold)[- ]?(?:kurs|preis)\w*|exchange rate|(?:stock|share|bitcoin|gold) price|spielstand)\b")
_ORDER = re.compile(r"(?i)^\W*(?:schreib\w*|verfass\w*|dichte|mach|mache|erstell\w*|übersetz\w*|rechne|berechne|check|prüf\w*|schau\w*|guck\w*|look|zeichne|male?|spiel\w?|öffne|starte|stell\w?|erinner\w*|such\w*|google|lade|schick\w*|sende|ruf|programmier\w*|bau|baue|entwirf|plane|korrigier\w*|verbesser\w*|lies|merk\w?|lösch\w*|hör|stopp|fass\w*|formulier\w*|"
                    r"write|compose|make|create|translate|calculate|draw|paint|play|open|start|set|remind|search|look up|download|send|call|code|program|build|design|plan|correct|improve|fix|read|remember|delete|stop|summari[sz]e|generate|rewrite|imagine|pretend|let'?s|lass uns|stell dir)\b")
_OPINION = re.compile(r"(?i)\b(?:findest|magst|meinst|denkst|glaubst|empfiehlst|empfehl\w*|rätst|soll ich|sollte ich|was ist (?:besser|dein|deine)|lohnt|lieblings\w+|do you (?:like|think|believe|feel|want|prefer|recommend)|should i|would you|favou?rite|recommend|better for me|worth it|witz|joke|gedicht|poem|geschichte erzählen|story)\b")
_CODE = re.compile(r'```|;\s*$|\{\s*$|^\s*(?:def|class|import|public|function|const|var|let)\s|Traceback \(most recent|\b\w+(?:Error|Exception)\b|=>|::|\b\w+\([^)]*\)\s*[;{]', re.M)
_SMALL = re.compile(r"(?i)^\W*(?:hallo|hi|hey|moin|servus|guten (?:morgen|tag|abend)|gute nacht|danke\w*|bitte\w*|ok(?:ay)?|ja|nein|super|toll|cool|gut|schön|prima|klasse|genau|stimmt|richtig|falsch|tschüss?|ciao|bye|hello|good (?:morning|evening|night)|thanks?|thank you|yes|no|nice|great|sorry|entschuldigung|hilfe|help|stop+|test|wie geht'?s?.*|how are you.*|was geht.*|what'?s up.*|(?:na,? )?wie läuft.{0,12}|was ist los|alles (?:klar|gut|ok(?:ay)?)|wie spät ist es|what time is it|was gibt(?:'s| es) neues|lol|haha\w*|hm+|na)\W*$")
_ASKING = re.compile(r"(?i)\?|^\W*(?:wer|was|wann|wo|woher|wohin|woraus|wodurch|womit|wozu|wofür|wie|wieviel\w*|warum|wieso|weshalb|welche\w?|wem|wen|wessen|in welche\w|seit wann|bis wann|nenn\w*|vergleiche?|who|what|when|where|which|why|how|whose|whom|in which|since when|is|are|was|were|did|does|do|has|have|can|ist|sind|war|waren|hat|haben|gibt|kann|können|name|list|compare)\b")
# Short messages that go on with the talk or give an order: "Weiter", "Go on", "Mehr Details", "Answer in English please". They name no thing.
_TALK = re.compile(r"(?i)^\W*(?:weiter\w{0,3}|mehr|noch(?:mals?)?|nächste[nrs]?|genauer|ausführlicher|kürzer|länger|einfacher|deutlicher|continue|more|again|another|shorter|longer|simpler|nochmal|kein\w{0,2}|nicht(?!-)|nichts|"
                   r"antworte\w{0,2}|answer|reply|sag|sags|say|sprich|speak|rede|talk|erkläre?|explain|erzähle?|tell|zeige?|show|gib|give|nimm|take|hole?|gehe?|komm|come|warte|wait|repariere?|repair|ändere?|change|wechs(?:le|ele)|tausche?|füge?|add|entferne?|remove|wiederhole?|repeat|lege|put|probiere?|try|benutze?|nutze|use|hilf|do|please|bitte|keep|mir|mich|me|"
                   r"(?:good|gute[srn]?|great|nice|super|tolle?[srn]?|wrong|falsche?[srn]?|richtige?[srn]?|neue?[srn]?|new|andere[srn]?|other) (?:job|work|arbeit|answer|antwort|idee|idea|spiel|game|chat|bild|picture|version|frage|question|thema|topic))\b")
_TALK_ALONE = re.compile(r"(?i)^\W*(?:go|get|next|back|zurück|los|und|and|oder|or|aber|but|dann|then|doch|also|well|right|wrong|exactly|klar|sicher|natürlich|vielleicht|sure|maybe|perfekt|perfect|fertig|done|ready|egal|lecker|wichtig|besser|better|schneller|faster|langsamer|slower|anders|alles|everything|nothing|wow|ach|oh|aha|sprache|language|details?|quellen?|sources?|fehler|error|bug|code|programm?|app|bild|text|datei|file|antwort|answer|frage|question|thema|topic)$")
# A verb inside a short message: "Das Rezept war lecker". Small letters only, "Cold War" is a name.
_SAYS = re.compile(r"\s(?:war|waren|ist|sind|hat|haben|hatten?|wird|werden|wurden?|bin(?= [a-z])|bist|seid|was|were|is|are|am(?= [a-z])|has|have|had|will|would|works?|worked|geht|ging|klappt\w*|funktioniert\w*|passt|reicht|stimmt|fehlt|gefällt|schmeckt\w*|sieht|startet|öffnet|nicht(?!-)|kein\w*|not|crash\w*|looks?|tastes?|likes?|liked|loved?|went|please|bitte|mir|mich|me)\b")
# "Sprache wechseln", "Den Fehler reparieren": things to do in the app. "Eier kochen" and "Krawatte binden" stand in a book.
_TO_DO = re.compile(r"\s(?:(?:aus|um|ab|hin|an)?(?:wechseln|tauschen|ändern|stellen|schalten|speichern|laden|zeigen|geben|kürzen|bessern|brechen|benennen|fügen|passen)|verbessern|verändern|reparieren|beheben|löschen|entfernen|öffnen|schließen|starten|beenden|stoppen|senden|schicken|machen|wiederholen|erklären|übersetzen|sehen|hören|weitermachen|fortsetzen|anhalten)\W*$")
# Which special book knows about it.
_SPECIAL = (
    ('wiktionary', re.compile(r'(?i)\b(?:was (?:bedeutet|heißt)|bedeutung (?:von|des wort)|was ist (?:der plural|die mehrzahl)|plural von|mehrzahl von|synonym\w*|gegenteil von|antonym\w*|herkunft des wort|etymologie|wie (?:schreibt|buchstabiert) man|rechtschreibung|konjugation|steigerung von|was meint man mit|what does .{1,40} mean|meaning of|definition of|opposite of|plural of|past tense of|etymology|how (?:do you|to) spell|auf (?:englisch|deutsch|französisch|spanisch|italienisch)|in (?:english|german|french|spanish|italian))\b')),
    ('wikivoyage', re.compile(r'(?i)\b(?:was (?:kann|sollte|muss|könnte) (?:man|ich) (?:in|auf|an|am|im|bei) .{2,40}(?:ansehen|anschauen|angucken|sehen|unternehmen|erleben|besichtigen|besuchen|machen)|wie komm(?:e|t|en) (?:ich|man|wir) (?:nach|zum|zur|vom|von|in|ins|auf)|reisezeit|nahverkehr|einreise\w*|strände?|flughafen|übernachten|unterkunft|jugendherberge\w*|how (?:do|can) (?:i|we|you) get to|sehenswürdigkeit\w*|urlaub\w*|reise\w*|reiseziel\w*|besichtig\w*|ausflug\w*|touris\w*|anreise|öffentlichen? verkehr\w*|übernacht\w*|hotels?|restaurants?|visum|things to (?:do|see)|what to (?:do|see)|sights|attractions|travel\w*|trip|holiday|vacation|visit\w*|visa|hostels?|tourist\w*|get around|getting around)\b')),
    ('ifixit', re.compile(r"(?i)\b(?:reparier\w*|reparatur\w*|austausch\w*|tausch\w*|ersetz\w*|ausbau\w*|wechs\w*|zerleg\w*|kaputt\w*|defekt\w*|akku|display|bildschirm|repair\w*|replac\w*|disassembl\w*|teardown|battery|screen|broken|fix|won'?t (?:turn|charge)|doesn'?t (?:turn|charge)|troubleshoot\w*)\b")),
    ('devdocs', re.compile(r'(?i)\b(?:python|javascript|typescript|java|c\+\+|c#|rust|golang|goroutines?|(?:in|with|using|mit) go(?! (?:to|on|out|into|up|down))|go (?:lang|slice|map|routine|channel|struct)\w*|php|lua|sql|sqlite|postgres\w*|mysql|html|css|bash|git|react|node(?:\.?js)?|django|flask|numpy|pandas|kotlin|swift|ruby|docker|regex|dom|stdlib|c (?:function|programming|standard)|in c)\b')),
    ('medicine', re.compile(r'(?i)\b(?:körper\w*|zahn|zähne|knochen|blut\w*|herz\w*|leber|niere\w*|lunge\w*|gehirn|magen|darm|muskel\w*|organe?|vir(?:us|en|uses)|bakteri\w*|vitamin\w*|hormon\w*|antibioti\w*|penicillin|puls|schwanger\w*|gesund\w*|body temperature|human body|tooth|teeth|bones?|blood\w*|heart|liver|kidneys?|lungs?|brain|stomach|muscles?|organs?|bacteria\w*|bacterium|pulse|pregnan\w*|health\w*|symptom\w*|krankheit\w*|krank|schmerz\w*|\w+schmerzen|therapie\w*|behandlung\w*|medikament\w*|nebenwirkung\w*|arznei\w*|entzündung\w*|infektion\w*|impf\w*|diagnos\w*|fieber|allergi\w*|disease\w*|illness\w*|pain|ache|\w+ache|treatment\w*|medication\w*|drug\w*|side effects?|infection\w*|vaccin\w*|syndrome|dose|dosage|dosierung)\b')),
    ('wikibooks', re.compile(r'(?i)\b(?:rezept\w*|koche\w*|backen|zubereit\w*|recipe\w*|cook\w*|bake|baking)\b')),
)


def wanted(text):
    """Whether a message asks for a fact about the world that stands in a book: no small talk, no opinions, nothing about the owner, about her, about own code, and nothing that is only true today."""
    text = str(text or '').strip()
    if not 3 <= len(text) <= 400 or '\n\n' in text or _SMALL.match(text) or _CODE.search(text):
        return False
    if re.match(r'(?i)^\W*(?:vielen |herzlichen |besten |many )?(?:dank\w*|thanks?)\b(?!.*\?)', text):
        return False
    said = find.core_of(text)
    said = re.sub(r'(?<=[a-zäöüß] )([A-ZÄÖÜ][a-zäöüß]+) I\b', r'\1', said)                                 # World War I, Elizabeth I
    said = re.sub(r"(?i)\b(?:unterschied zwischen|difference between|was ist(?: das)?|what is(?: the)?|entsteht|how does) .{0,20}?\b(?:wetter|weather)\b", '', said) if re.search(r'(?i)\b(?:klima|climate|was ist wetter|what is weather|entsteht|come about|form)\b', said) else said
    asked_her = len(said) < len(' '.join(text.split())) - 3 or bool(_ASKING.search(said) or _GUIDE.match(said))
    if _NOW.search(said) or _OPINION.search(text) or _HERS.search(said):
        return False
    if _OWN.search(re.sub(r'\bUS\b', '', said)) and not (_HOW_TO.match(said) and not re.search(r'(?i)\b(?:mein\w{0,2}|unse?r\w*|my|our)\b', said)):
        return False
    if _ORDER.match(said) and not re.match(r'(?i)^\W*(?:list|name)\b', said):
        return False
    words = [w for w in find.WORD.findall(said) if w.lower() not in find.LIGHT and len(w) > 1]
    if not words:
        return False
    if evidence.is_german(said) and text[:1].isupper() and not re.search(r'[\s„“"(-][A-ZÄÖÜ\d]', text) and not _SPECIAL[0][1].search(text):
        return False                           # a German sentence that names no thing at all: "Kannst du das wiederholen?"
    if not _ASKING.search(said) and (_TALK.match(said) or all(_TALK_ALONE.match(w) for w in words) and not _SPECIAL[3][1].search(said)):
        return False                           # "Bitte weiter", "Zeig den Code", "Fehler im Programm"
    return asked_her or _name_only(said, words)


def _name_only(said, words):
    """A few words without any question: only the name of a thing ("Photosynthese", "Battle of Hastings")."""
    if len(words) > 4 or len(said.split()) > 6 or not words[0][:1].isupper() or re.search(r'[.!]\s*$', said) or _SAYS.search(said):
        return False
    return not _TO_DO.search(said)


# ---- the answer to a question ----------------------------------------------------------------------------------------

ENOUGH = 3.3                       # so many points a page needs before she trusts that it is about the question
SURE = 4.6                         # and with so many she looks no further
STRANGE = 5.5                      # so many when no title fits and the book is about something else
CLEAR = 4.2                        # below this a question for a name is worth a look at what the model proposes


# How people call the language of a manual.
_TONGUES = {'cpp': r'c\+\+|cpp', 'csharp': 'c#', 'openjdk': 'java', 'javascript': 'javascript|js|ecmascript', 'typescript': 'typescript', 'node': r'node(?:\.?js)?', 'react': r'react(?:\.?js)?', 'go': 'golang|go', 'postgresql': r'postgres(?:ql)?(?: sql)?', 'sqlite': r'(?:sql in )?sqlite|sql',
            'bash': 'bash(?: script)?|shell script', 'html': 'html5?', 'css': 'css3?', 'dom': 'dom|web api', 'c': r'c(?![+#\w])'}
# "asyncio.gather", "array_map", "push_back()": a name out of a program, whatever the language is.
_IDENTIFIER = re.compile(r'(?<![\w./@-])(?!(?:[\w-]+\.)+(?:com|de|org|net|io|eu|at|ch|info|app|dev|uk|fr)\b)(?:[A-Za-z_]\w+(?:(?:\.|::|->)[A-Za-z_]\w+)+|[A-Za-z]\w*_\w+|[A-Za-z_]\w{2,}(?=\(\)))')


# The snake, the island, the coffee and the rust on a bicycle, not the languages of these names.
_NO_PROGRAM = re.compile(r'(?i)\b(?:snakes?|schlangen?|animals?|tiere?|zoo|eats?|fress\w*|frisst|bei(?:ß|ss)\w*|bites?|giftig\w*|poisonous|venomous|lives?|lebt|leben|island|insel|people|einwohner|inhabitants|coffee|kaffee|stains?|bikes?|fahrrad|rost|weather|wetter|songs?|sing\w*|weigh\w*|wiegt)\b')


def _tongue(one):
    """The rule that finds the language of a manual in a question."""
    slug = re.split(r'[~_\d.-]', re.sub(r'^devdocs(?:\.io)?_[a-z]+_', '', one.name))[0]
    return re.compile(r'(?i)(?<![\w+#.])(?:' + _TONGUES.get(slug, re.escape(slug)) + r')(?![\w+#])')


def _order(books, question):
    return [one for _, one in _places(books, question)]


def _places(books, question):
    """Which books to ask and in which order: the language of the question first; a special book when the question is of its kind. (place, book): from 3 on the book is about something else than the question."""
    text, want = question.text, 'de' if question.german else 'en'
    special = [kind for kind, rule in _SPECIAL if rule.search(text)]
    out, name = [], _IDENTIFIER.search(text)
    name = [w for w in zimfind.words(name[0])] if name and not any(_tongue(one).search(text) for one in books if one.kind == 'devdocs') else []
    for one in books:
        medical = 'medic' in one.name or 'medizin' in one.name or one.kind == 'mdwiki'
        kind = 'medicine' if medical else one.kind
        if kind == 'devdocs':
            if 'devdocs' in special and _tongue(one).search(text):
                place = 0
            elif name and all(index.often(index.form(w)[0]) for w in name if (index := one.index('fulltext') or one.index('title'))) and one.index('title'):
                place = 0.5
            else:
                continue
        elif kind in special:
            place = 0
        elif kind == 'wikipedia':
            place = 1 + ('_mini' in os.path.basename(one.path)) * 0.5 + one.simple * 0.3
        elif kind in ('wikivoyage', 'wikibooks', 'medicine'):
            place = 3
        elif kind in ('wiktionary', 'ifixit'):
            continue                             # only for their own kind of question
        else:
            place = 4
        out.append(((want not in one.languages) * 10 + place, -one.book.size, len(out), one))
    return [(place % 10, one) for place, _, _, one in sorted(out)]


def _rows(one, question, chosen):
    """The chosen parts in the form of web pages. Each has its real public address, down to the chapter."""
    german, out = question.german, []
    state = one.state(german)
    note = ' (%s offline%s)' % (one.family(), ', ' + state if state else '')
    for hit, parts in chosen:
        for _, text, head, chapter in parts:
            head = ('Daten' if german else 'facts') if head == 'facts' and not chapter else head
            mark = '#' + urllib.parse.quote(chapter.split(' – ')[-1].replace(' ', '_'), safe="():,'") if chapter and one.kind in _WIKIS else ''
            out.append({'title': (hit.title + (' – ' + head if head else ''))[:110] + note, 'url': hit.source + mark, 'text': text, 'kind': 'Offline page', 'family': one.family(), 'state': state})
    return out


# "pancake recipe", "recipe for banana bread", "iPhone 12 Akku tauschen": asked without a question.
_GUIDE = re.compile(r"(?i)^\W*(?:(?:[\w-]+ ){0,3}(?:rezepte?|recipes?)(?: (?:for|für|mit|with|of|von) .{2,60})?|(?=.*(?:\d|akku|batterie|display|bildschirm|reifen|räder|festplatte|ssd|lüfter|kamera|tastatur|taste|buchse|lautsprecher|scheibe|glas|dichtung|filter|öl\b|kerze|brems|kette|schlauch|lampe|sicherung|motor|pumpe|"
                    r"battery|screen|display|fan|keyboard|camera|port|speaker|tyre|tire|brake|chain|drive|iphone|ipad|macbook|galaxy|pixel|xbox|playstation|laptop|handy|phone)).{3,60} (?:tauschen|wechseln|austauschen|ersetzen|reparieren|zerlegen|ausbauen|replacement|repair|teardown))\W*$")
# Questions that want the whole way to do something.
_WHOLE = re.compile(r"(?i)^\W*(?:wie (?:\w+ )?(?:ich|man|wir)\b|how (?:to|do|can|should|would)\b|was brauche ich|what do i need)|\b(?:rezepte?|recipes?|anleitung|guide|tutorial)\b")
_THINGS = re.compile(r'(?i)\b(?:zutaten|ingredients)\b')
_STEP = re.compile(r'(?:Schritt|Step) (\d{1,3})$')


def _this_device(text, hit):
    """A repair guide counts only for the device that was asked for: "A54", "12", "S21" must stand in its title, and it must name no other model."""
    asked, title = re.findall(r'(?<!\w)(?=\w*\d)[\w+]{1,8}(?!\w)', text), ' '.join(hit.names | {hit.title})
    small = {w.lower() for w in find.WORD.findall(title)}
    return all(w.lower() in small for w in asked) and not (asked and {'mini', 'plus', 'pro', 'max', 'ultra', 'air', 'lite', 'fe'} & small - {w.lower() for w in find.WORD.findall(text)})


def _steps(one, hit, room):
    """A repair guide for the prompt: what to know before, then every step in its order, each as long as the room allows. A step is never left out without a word."""
    before, steps, now = [], [], None
    for p in hit.parts:
        m = _STEP.match(p.chapter.split(' – ')[-1]) if p.chapter else None
        if m:
            if not steps or steps[-1][0] != m[1]:
                steps.append((m[1], []))
            steps[-1][1].append(p.text)
        elif not steps and p.kind == 'p' and len(p.text) > 60:
            before.append(p.text)
    if len(steps) < 2:
        return []
    german = one.language() == 'de'              # the few words around the steps speak like the guide itself
    word = 'Schritt' if german else 'Step'
    for most in (700, 420, 300, 220, 170, 130, 100, 80):
        lines = [word + ' ' + n + ': ' + _short(' '.join(texts), most) for n, texts in steps]
        if sum(map(len, lines)) + len(lines) <= room - 500:
            break
    out, long = [], 0
    for line in lines:
        if long + len(line) > room - 400:
            left = len(lines) - len(out)
            out.append(('Danach kommen noch %d Schritte. Sie stehen in der Anleitung.' if german else '%d more steps follow. They stand in the guide.') % left if left > 1 else 'Danach kommt noch ein Schritt. Er steht in der Anleitung.' if german else 'One more step follows. It stands in the guide.')
            break
        out.append(line)
        long += len(line) + 1
    state = one.state(german)
    note = ' (%s offline%s)' % (one.family(), ', ' + state if state else '')
    row = lambda head, text: {'title': (hit.title + ' – ' + head)[:110] + note, 'url': hit.source, 'text': text, 'kind': 'Offline page', 'family': one.family(), 'state': state, 'whole': True}
    return ([row('Einleitung' if german else 'Introduction', _short(' '.join(before), 450))] if before else []) + [row('Schritte' if german else 'Steps', '\n'.join(out))]


def _guide_text(one, hit, limit=15000):          # the chat keeps answers up to 16,000 characters, and the source comes below
    """The whole repair guide as an answer: she shows what stands in the book, no model leaves out a step or a warning."""
    german, before, tools, spare, steps, top = one.language() == 'de', [], [], [], [], [p.text for p in hit.parts if not p.chapter and p.kind == 'p']
    for p in hit.parts:
        m = _STEP.match(p.chapter.split(' – ')[-1]) if p.chapter else None
        if m:
            if not steps or steps[-1][0] != m[1]:
                steps.append((m[1], []))
            steps[-1][1].append(p.text)
        elif steps or not p.chapter:
            continue
        elif p.kind == 'l' and (m := re.search(r'(?i)(werkzeuge?|tools?)$|(teile?|parts?)$', p.chapter)):
            (tools if m[1] else spare).append(p.text)
        elif p.kind == 'p' and not re.match(r'(?i)(?:go to step|(?:gehe |weiter )?zu schritt) \d+\W*$', p.text):
            before.append(p.text)
    out = ['**' + hit.title + '**']
    # Older books say "Difficulty" and "Moderate" in two lines, the newest in one.
    known = r'(?:Schwierigkeitsgrad|Schwierigkeit|Zeitaufwand|Difficulty|Time Required)'
    info = [t if re.match(known + r': \S', t) else t.rstrip(':') + ': ' + top[i + 1] for i, t in enumerate(top) if re.match(known + r': \S.{0,40}$', t) or i + 1 < len(top) and re.fullmatch(known + ':?', t)]
    if info:
        out.append(' · '.join(info))
    if before:
        out.append(_short(' '.join(before), 900))
    for name, things in ((('Werkzeuge' if german else 'Tools'), tools), (('Ersatzteile' if german else 'Parts'), spare)):
        if things:
            out.append('**' + name + ':** ' + _short(', '.join(dict.fromkeys(things)), 700))
    whole, limit = [n + '. ' + ' '.join(texts) for n, texts in steps], limit - sum(map(len, out)) - 220
    for most in (0, 260, 200, 170, 140, 120, 100, 80):          # every line of a step stays, only long ones lose their last sentences
        lines = [n + '. ' + ' '.join(_short(t, most) if most else t for t in texts) for n, texts in steps]
        if sum(map(len, lines)) + len(lines) <= limit:
            break
    long, fit = 0, len(lines)
    for i, line in enumerate(lines):
        long += len(line) + 1
        if long > limit:
            fit = i
            break
    out.append('\n'.join(lines[:fit]))
    if fit < len(lines):
        left = len(lines) - fit
        out.append(('Es folgt noch ein Schritt.' if left == 1 else 'Es folgen noch %d Schritte.' % left) + ' Tippe auf die Quelle, dann siehst du die ganze Anleitung.' if german else
                   ('One more step follows.' if left == 1 else '%d more steps follow.' % left) + ' Tap the source to see the whole guide.')
    elif lines != whole:
        out.append('Lange Schritte sind hier gekürzt. Tippe auf die Quelle, dann siehst du die ganze Anleitung.' if german else 'Long steps are shortened here. Tap the source to see the whole guide.')
    return '\n\n'.join(out)


def _recipe_text(one, hit, limit=6000):
    """The whole recipe as an answer: the things to take as a list, the steps with numbers."""
    german, out, chapter, number, long, last = one.language() == 'de', ['**' + hit.title[find.SHELF.match(hit.title).end():] + '**'], '', 0, 0, ''
    for p in hit.parts:
        text, kind = p.text, p.kind
        if kind == 'f' and (': ' not in text or len(text) > 120):
            continue
        if kind == 't':                          # "Ingredient: Eggs; Count: 2; Weight: 100 g; Baker's%: 53.3%"
            cells = [c.partition(': ') for c in text.split('; ')]
            text = cells[0][2] + ': ' + ', '.join(c[2] for c in cells[1:] if '%' not in c[0] + c[2]) if len(cells) > 1 and all(c[1] for c in cells) else text
        if long + len(text) > limit:
            out.append('\nDie Seite geht noch weiter. Tippe auf die Quelle, dann siehst du sie ganz.' if german else '\nThe page goes on. Tap the source to see all of it.')
            break
        if p.chapter != chapter:
            chapter, number = p.chapter, 0
            out.append('\n**' + chapter + '**')
        if kind == 'p':
            if last == 'p' and not out[-1].startswith('\n**'):
                out[-1] += ' ' + text
            else:
                out.append('\n' + text)
        elif kind == 'l' and re.search(r'(?i)zubereit|anleitung|procedure|directions?|method|preparation|instructions?|steps', chapter or ''):
            number += 1
            out.append('%d. %s' % (number, text))
        else:
            out.append('- ' + text)
        last = kind
        long += len(text) + 4
    return '\n'.join(out)


def _more(hits, shown, german, guides=False):
    """The names of other recipes or guides that fit: who asks for pancakes may not mean corn pancakes, and who asks for a battery may have another phone."""
    hits = [h for h in hits if h is not shown and h.fit > 0 and h.points >= 2.9]
    if guides:
        names = [h.title[:80] for h in hits if any(_STEP.match((p.chapter or '').split(' – ')[-1]) for p in h.parts)]
    else:
        names = [h.title[find.SHELF.match(h.title).end():] for h in hits if find.SHELF.match(h.title) and any(_THINGS.search(p.chapter or '') for p in h.parts)]
    head = ('Weitere Anleitungen' if guides else 'Weitere Rezepte') + ' in diesem Buch: ' if german else 'More ' + ('guides' if guides else 'recipes') + ' in this book: '
    return '\n\n' + head + ', '.join(dict.fromkeys(names[:5])) + '.' if names else ''


def _short(text, most):
    """The beginning of a text, cut behind a sentence when one ends in time, else behind a word."""
    if len(text) <= most:
        return text
    out = ''
    for sentence in evidence.sentences(text[:most + 200]):
        if len(out) + len(sentence) >= most:
            break
        out = (out + ' ' + sentence).strip()
    return out if len(out) > most * 0.4 else text[:most].rsplit(' ', 1)[0].rstrip(',;:(') + ' …'


def _recipe(one, hits, room):
    """A page of a cook book for the prompt: what to take and what to do, from the top and in its order. Half a recipe is of no use, and a list of recipes is none."""
    hit = next((h for h in hits if h.points >= max(ENOUGH, hits[0].points - 3) and find.SHELF.match(h.title) and any(_THINGS.search(p.chapter or '') for p in h.parts)), None)
    if hit is None:
        return None
    part = find.SHELF.match(hit.title)
    german, out, chapter, long = one.language() == 'de', [], None, 0
    for p in hit.parts:
        head = p.chapter if p.chapter != chapter else ''
        chapter = p.chapter
        line = (head + ': ' if head else '') + p.said()
        if long + len(line) > room - 300:
            out.append('Die Seite geht noch weiter.' if german else 'The page goes on.')
            break
        out.append(line)
        long += len(line) + 1
    state = one.state(german)
    return [{'title': (hit.title[part.end():] + ' – ' + ('Rezept' if german else 'recipe'))[:110] + ' (%s offline%s)' % (one.family(), ', ' + state if state else ''), 'url': hit.source, 'text': '\n'.join(out), 'kind': 'Offline page', 'family': one.family(), 'state': state, 'whole': True}], hit


# Every page of a cook book is a recipe, every page of a travel guide is about travelling.
_COOKING = frozenset('rezept rezepte grundrezept kochen koche kocht gekocht backen backe backt gebacken zubereiten zubereite zubereitet zubereitung mache machen macht recipe recipes cook cooking cooked bake baking baked make prepare'.split())
_TRAVEL = frozenset('urlaub reise reisen urlaubsreise tipp tipps ferien trip travel travelling holiday holidays vacation tips visit visiting'.split())


def look_up(core, text, language='', room=ROOM, names=()):
    """{'rows': parts of pages for the prompt, 'points': how sure she is, 'books': is there any book}. No rows: no page fits."""
    asked, row = _word(core, text)
    if row:
        return {'rows': [row], 'points': 9.0, 'books': True, 'book': row['book'], 'answer': row.pop('answer')}
    if asked and asked.sure:
        return {'rows': [], 'points': 0.0, 'books': has_books(core), 'known': False}          # an encyclopedia does not say how a word is called elsewhere
    whole = find.Question(text, language)
    books, best, known = _places(shelf(core), whole), None, False
    for place, one in [(place, one) for place, one in books if one.kind != 'wiktionary'][:6]:          # a dictionary explains words: _word asked it already
        # In the manual of Python every page is about Python: the word does not say which one is meant.
        aside = {w.lower() for m in _tongue(one).finditer(whole.text) for w in find.WORD.findall(m[0])} if one.kind == 'devdocs' else _TRAVEL if one.kind == 'wikivoyage' else _COOKING if one.kind == 'wikibooks' else ()
        question = find.Question(text, language, aside) if aside else whole
        if one.kind == 'devdocs' and place == 0 and (_NO_PROGRAM.search(whole.text) or whole.subject and all(w.lower() in aside for w in whole.subject)):
            continue                             # "Who invented Python?": a manual tells how to use the language, not about it
        try:
            if question.compare and not names:
                rows = _compared(one, question, room)
                if rows:
                    return {'rows': rows, 'points': 9.0, 'books': True, 'book': one.name}
            reader, hits = find.pages(one, question, names, 14 if one.kind == 'devdocs' else 8)        # in a manual the same words stand on many pages
        except zim.Broken:
            continue
        known = known or reader is not None
        if place >= 3 and hits and hits[0].fit < 0.4 and hits[0].points < STRANGE:
            continue                             # a book about medicine that only mentions the Berlin Wall somewhere
        if hits and (best is None or hits[0].points > best[1][0].points + 0.8):
            best, question_of = (reader, hits, one), question
        if best and best[1][0].points >= SURE:
            break                                # no other book is needed
    # In a manual a word like "printf" stands on many pages and says little. A guide in the other language shares only the name of the device with the question.
    if best is None or best[1][0].points < (2.9 if best[2].kind == 'devdocs' or best[2].kind == 'ifixit' and names and (best[2].language() == 'de') != whole.german else ENOUGH):
        return {'rows': [], 'points': round(best[1][0].points, 2) if best else 0.0, 'books': bool(books), 'known': known}
    reader, hits, one = best
    if one.kind == 'ifixit' and not (hits := [h for h in hits if _this_device(whole.text, h)]):
        return {'rows': [], 'points': 0.0, 'books': True, 'known': True}
    said = find.core_of(whole.text)
    called = turn.called(said, [n for h in hits[:3] for n in h.names]) or one.kind == 'devdocs' and any(turn.names_a_thing(w) for w in find.WORD.findall(_tongue(one).sub(' ', said))) and bool(_tongue(one).search(said))          # "Go slices"
    if _WHOLE.search(said) or not _ASKING.search(said):                          # "How do I …", "Recipe for …": the whole guide, not only the parts that fit best
        own = (one.language() == 'de') == whole.german                           # in another language the model has to translate it
        if one.kind == 'ifixit' and (steps := _steps(one, hits[0], room)):
            return {'rows': steps, 'points': round(hits[0].points, 2), 'books': True, 'book': one.name, 'called': called, **({'answer': _guide_text(one, hits[0]) + _more(hits, hits[0], whole.german, True)} if own else {})}
        if one.kind == 'wikibooks' and (found := _recipe(one, hits, room)):
            return {'rows': found[0], 'points': round(hits[0].points, 2), 'books': True, 'book': one.name, 'called': called, **({'answer': _recipe_text(one, found[1]) + _more(hits, found[1], whole.german)} if own else {})}
    manual = one.kind == 'devdocs' and bool(_tongue(one).search(whole.text) or re.search(r'\w\.\w', whole.text))          # "… in Python?", "asyncio.gather"
    return {'rows': _rows(one, question_of, reader.choose(hits, room)), 'points': round(hits[0].points, 2), 'books': True, 'book': one.name, 'called': called, 'manual': manual}


def _word(core, text):
    """A question about a word and the line of a dictionary for it: (question or None, row or None)."""
    ask = bookwords.asked(text)
    if ask is None:
        return None, None
    books = sorted((b for b in shelf(core) if b.kind == 'wiktionary'), key=lambda b: (b.language() == 'de') != ask.german)
    found = bookwords.look(books, ask) if books else None
    if found is None:
        return ask, None
    one = found['one']
    state = one.state(ask.german)
    return ask, {'title': found['title'][:110] + ' (%s offline%s)' % (one.family(), ', ' + state if state else ''), 'url': found['url'], 'text': bookwords.plain_of(ask, found)[:1500], 'kind': 'Offline page', 'family': one.family(), 'state': state,
                 'book': one.name, 'answer': bookwords.text_of(ask, found)}


def _compared(one, question, room):
    """A question that compares named things needs a page for each of them."""
    names, rows = question.compare['names'], []
    for name in names[:4]:
        one_of = find.Question(name, 'de' if question.german else 'en')
        one_of.text, one_of.german, one_of.asks, one_of.compare = question.text, question.german, question.asks, None
        reader, hits = find.pages(one, one_of, read=3)
        if not hits or hits[0].fit < 0.5:
            return []
        rows += _rows(one, question, reader.choose(hits[:1], max(1000, room // len(names)), 2))
    return rows


# ---- when no title fits: the model may name some ---------------------------------------------------------------------

def titles_prompt(text, language='de'):
    """A short question to the model: which articles would answer this? What she proposes is only a hint; the pages prove it."""
    where = 'German' if language == 'de' else 'English'
    return ('Question: ' + ' '.join(find.core_of(text).split())[:300] + '\n\nWhich articles of the ' + where + ' Wikipedia hold the answer? Write two or three article titles in ' + where + ', one in each line, and nothing else. '
            'A title is a name or a noun, never a sentence. When the question asks who, which or what something is, begin with the name that you think is the answer.')


_AROUND = ' \t"„“”\'`*.:;,'
_NO_TITLE = re.compile(r'(?i)[<>{}|\\]|^(?:titles?|titel|articles?|artikel|answer|antwort|question|frage|here|hier)\b|\bwikipedia articles?\b|\bwikipedia-artikel\b')


def titles_parse(raw):
    """The titles from her answer. A small model sometimes writes a sentence: "The largest planet is Jupiter" names Jupiter."""
    out = []
    for line in re.sub(r'(?s)<think>.*?</think>', '', str(raw or ''))[:2000].split('\n'):
        line = re.sub(r'^\s*(?:[-*•–]|\d{1,2}[.)])\s*', '', line)
        line = re.sub(r'\s*[(\[–-]*\s*(?:https?://\S*)$', '', line).strip(_AROUND)
        if m := re.search(r'\s(?:is|was|are|were|ist|war|sind|waren)\s+(?:called |named |the |a |an |der |die |das |ein |eine )?([A-ZÄÖÜ].{1,60})$', line):
            line = m[1]
        before, colon, after = line.partition(': ')
        names = [line]
        if colon and re.search(r'(?i)\b(?:articles?|artikel|wikipedia|titles?|titel|answer|antwort)\b', before):      # "English Wikipedia articles: Iron, Mercury"
            names = after.split(', ')
        elif colon and len(before.split()) > 2:
            names = [after]
        for name in (n.strip(_AROUND) for n in names):
            if 2 <= len(name) <= 80 and len(name.split()) <= 9 and not _NO_TITLE.search(name):
                out.append(name)
    return list(dict.fromkeys(out))[:3]


# ---- an answer in the chat -------------------------------------------------------------------------------------------

_NOTHING = re.compile(r"(?i)\b(?:(?:web)?seiten?|websites?|quellen?|texte?n?|auszüge?|artikel|informationen|pages?|sources?|texts?|excerpts?|articles?|information)\b[^.!?\n]{0,90}?\b(?:nicht|keine?n?|nichts|not|no|don't|doesn't|do not|does not|none|nothing)\b|\b(?:nicht|keine?|not|no)\b[^.!?\n]{0,60}\b(?:seiten?|quellen?|texte?n?|pages?|sources?|texts?|excerpts?)\b")


# … or that very plainly in her first sentence, however long she goes on after it.
_UNSAID = re.compile(r"(?i)\b(?:frage|question)\b[^.!?\n]{0,120}\b(?:nicht|not|n't)\b[^.!?\n]{0,20}\b(?:beantwort\w*|answer\w*)|\b(?:nicht bekannt|unbekannt|not known|unknown),? (?:da|weil|because|as|since)\b[^.!?\n]{0,60}\b(?:seiten?|webseiten?|quellen?|texte?n?|pages?|sources?|texts?)\b|\b(?:keine|no) (?:genauen? |direkten? |exact |direct )?(?:informationen|angaben?|information|details) (?:über|zu|zur|zum|about|on|for)\b[^.!?\n]{0,90}\b(?:seiten?|webseiten?|quellen?|texte?n?|pages?|sources?|texts?)\b")


# "… is not directly addressed in the provided pages", "Die Seiten enthalten keine Angaben zu …": said in one of her first two sentences, it counts for a long answer too.
_PAGES_EN = r"(?:provided |given |above |available |listed )*(?:web ?)?(?:pages?|sources?|texts?|excerpts?|articles?|passages?|information|context)"
_PAGES_DE = r"(?:(?:angegeben|bereitgestellt|vorliegend|gegeben|genannt|vorhanden|zur Verfügung stehend)en? )*(?:web)?(?:seiten?|quellen?|texte?n?|auszüge?n?|artikeln?|informationen)"
_TOLD_EN = r"(?:address|answer|mention|defin|describ|discuss|contain|explain|state|cover|specif|refer|relat|provid|list|give|includ|tell|say|name|found|present|deal)\w*"
_TOLD_DE = r"(?:beantworte|behandel|erwähn|enthalt|enthält|nenn|genannt|beschr[ie]|erklär|definier|angegeben|erläuter|aufgeführt|zu finden|eingegangen|besproch|thematisier)\w*"
_HOW = r"(?:(?:directly|explicitly|specifically|clearly|actually|really|even|fully) )*"
_UNTOLD = re.compile("(?i)" + "|".join((
    r"\b(?:not|n't|never) " + _HOW + _TOLD_EN + r"\b[^.!?\n]{0,90}\b(?:in|on|by|from|with(?:in)?|to|of) (?:any of |all )?(?:the |these |those )?" + _PAGES_EN + r"\b",
    r"\b" + _PAGES_EN + r"\b(?: (?:do|does|did)(?: not|n't)| never) " + _HOW + r"(?:address|answer|mention|defin|describ|discuss|contain|explain|cover|specif|refer|relat|provid|include|deal|tell)\w*",
    r"\b(?:no|neither|none) (?:of (?:the |these )?)?" + _PAGES_EN + r" " + _HOW + r"(?:address|answer|mention|defin|describ|discuss|contain|explain|cover|refer|provid|tell|give)\w*",
    r"\bthere (?:is|are) no\b[^.!?\n]{0,110}\b(?:in|on|from|within) (?:any of |all )?(?:the |these |those )?" + _PAGES_EN + r"\b",
    r"\b" + _PAGES_EN + r"\b,? there (?:is|are) no (?:direct |specific |explicit |clear |exact )*(?:mention|reference|information|answer|definition|details?|statement)\b",
    # The question alone says too little: it needs the talk, and only the model knows the talk.
    r"\bquestion\b[^.!?\n]{0,60}\b(?:is (?:unclear|not clear|ambiguous|incomplete)|(?:does not|doesn't) specify)\b",
    r"\bfrage\b[^.!?\n]{0,60}\b(?:ist (?:unklar|nicht (?:klar|eindeutig)|unvollständig|mehrdeutig))\b",
    r"\b(?:cannot|can't|can not|could not|couldn't) be (?:directly |fully |clearly )?(?:answered|determined|found|derived)\b[^.!?\n]{0,60}\b" + _PAGES_EN + r"\b",
    r"\b(?:nicht|nichts|keine\w?|kein)\b[^.!?\n]{0,90}\b(?:in|auf|aus|anhand|mit|von) (?:den |der |diesen |keiner der )?" + _PAGES_DE + r"\b[^.!?\n]{0,40}\b" + _TOLD_DE,
    r"\b(?:in|auf|aus|anhand|mit|von) (?:den |der |diesen )?" + _PAGES_DE + r"\b[^.!?\n]{0,90}\b(?:nicht|nichts|keine\w?|kein)\b[^.!?\n]{0,60}\b" + _TOLD_DE,
    r"\b(?:die|diese) " + _PAGES_DE + r" (?:beantworten|behandeln|erwähnen|enthalten|nennen|beschreiben|erklären|definieren|geben|sagen)\b[^.!?\n]{0,60}\b(?:nicht|nichts|keine\w?|kein)\b",
    r"\bkeine (?:der|dieser|von den) " + _PAGES_DE + r" (?:beantwortet|behandelt|erwähnt|enthält|nennt|beschreibt|erklärt|definiert|gibt)\b",
    r"\bes gibt\b[^.!?\n]{0,60}\bkeine\w?\b[^.!?\n]{0,90}\b(?:in|auf|aus) (?:den |diesen )?" + _PAGES_DE + r"\b")))
_QUOTED = re.compile(r"„[^“”\n]{1,200}[“”]|“[^”\n]{1,200}”|\"[^\"\n]{1,200}\"|«[^»\n]{1,200}»|`[^`\n]{1,200}`|\*{1,2}[^*\n]{1,120}\*{1,2}")


def says_nothing(summary):
    """Her answer only says that the pages do not answer the question. Then the app answers without the book."""
    text = ' '.join(re.sub(r'\[[\d,;\s–-]+\]', '', str(summary or '')).split())
    if not text:
        return True
    text = _QUOTED.sub('this', text)                      # 'The question "Where is it?" is not …': the question mark in the quotation ends no sentence
    said = re.split(r'(?<=[.!?:])\s', text)
    return bool(_UNSAID.search(said[0])) or bool(_NOTHING.search(said[0])) and len(text) < 420 or any(_UNTOLD.search(x[:700]) for x in said[:2])


# "Who was the first …", "the smallest country": the answer is a name that the question does not hold. She may propose it, the book proves it.
_NAME_ASKED = re.compile(r"(?i)\b(?:wer|who|whose|welche\w?|which|was ist (?:der|die|das)|what is the|what's the|wie heißt|what was the)\b.*(?:\w{3,}(?:ste[nrs]?|est)\b|\berste\w*\b|\bfirst\b|\blast\b|\bletzte\w*\b|\bmost\b|\bmeisten\b)|\b(?:wer|who|welche\w?|which)\b")


def chat_plan(core, data, language, turns=()):
    """What the app needs to answer a question of the chat from a book. {'wanted': False}: no question for a book. {'titles_prompt': …}: the
    model may name articles first. {}: no page fits. Otherwise the prompt, the parts and where they stand. turns: the talk before this message."""
    text = data.get('text')
    if not isinstance(text, str) or not text.strip() or len(text) > 2000:
        raise ValueError('Enter 1–2000 characters.')
    text = re.sub(r'(?i)^\s*(?:local only|nur lokal)\s*:\s*', '', text)
    if not has_books(core) or not wanted(text) and not bookwords.asked(text):
        return {'wanted': False}
    question = len(find.core_of(text)) < len(' '.join(text.split())) - 3 or bool(_ASKING.search(text) or _GUIDE.match(find.core_of(text)))
    if turns and not bookwords.asked(text) and (turn.goes_on(text) or turn.about(text, turns[-1].get('answer')) or not question and turn.answers(text, turns[-1].get('answer'))):
        return {'wanted': False}                         # "How much does it cost?" belongs to the talk, and only the model knows the talk
    asked = data.get('titles')
    names = titles_parse(asked) if isinstance(asked, str) else ()
    found = look_up(core, text, language, names=names)
    if asked is None and 'answer' not in found and question and (found.get('known', True) if not found['rows'] else found['points'] < CLEAR and _NAME_ASKED.search(text)):
        return {'wanted': True, 'titles_prompt': titles_prompt(text, 'de' if any(b.language() == 'de' for b in shelf(core)) else 'en')}
    if not found['rows'] or not question and not found.get('called', True):          # only a name, and no page is called like it: she answers as before
        return {'wanted': True}
    # In a talk a page that may fit is not enough: her model knows what it is about. A question that names the language of a manual is clear.
    if turns and 'answer' not in found and found['points'] < CLEAR and not found.get('manual'):
        return {'wanted': True}
    import native_research as research
    rows, german = found['rows'], language == 'de'
    where = rows[0]['family'] + (', ' + ('Stand ' if german else 'as of ') + rows[0]['state'] if rows[0]['state'] else '')
    if 'answer' in found:                                # a dictionary, a repair guide and a recipe say it themselves: exact, at once, without the model
        return {'wanted': True, 'answer': found['answer'] + ('\n\nQuellen:\n[1] ' if german else '\n\nSources:\n[1] ') + rows[0]['title'] + '\n' + rows[0]['url'], 'topic': 'book: ' + rows[0]['title'][:150], 'sources_read': 1,
                'origin': 'GENESIS offline knowledge · ' + where + ' · 1 page · without internet'}
    plan = research.web_prompt(find.core_of(text), rows, language, limit=len(rows), way={'pages': len(rows), 'room': max(ROOM, 900 * len(rows))})
    if not plan:
        return {'wanted': True}
    pages = list(dict.fromkeys(r['url'].split('#')[0] for r in rows))
    return {'wanted': True, 'rows': rows, 'topic': 'book: ' + rows[0]['title'][:150], 'numbers': plan['numbers'], 'sources': plan['sources'], 'excerpts': plan['excerpts'],
            'synthesis_prompt': plan['prompt'], 'grammar': plan['grammar'], 'answer': research.web_text(None, [], plan['sources'], plan['excerpts'], german=german), 'sources_read': len(pages),
            'origin': 'GENESIS offline knowledge · ' + where + ' · ' + str(len(pages)) + (' page' if len(pages) == 1 else ' pages') + ' · without internet'}


# ---- the reading window ----------------------------------------------------------------------------------------------

def book_list(core):
    """What stands on the shelf, for the page with the books."""
    out = []
    with _lock:
        for path in _files(folder(core)):
            row = {'file': os.path.basename(path), 'bytes': 0}
            try:
                row['bytes'] = os.path.getsize(path)
                one = _shelf.get(path) or _shelf.setdefault(path, Shelved(path))
                row.update(name=one.name, title=one.title, family=one.family(), language=one.language(), day=one.day, pages=one.book.pages(), search=bool(one.index('fulltext') or one.index('title')))
            except (zim.Broken, OSError) as e:
                row['problem'] = native_english.shown(str(e) if isinstance(e, zim.Broken) else 'This book cannot be read.')
            out.append(row)
        if out:
            _soon()
    return out


def _named(core, file):
    path = os.path.join(folder(core), os.path.basename(str(file or '')))
    with _lock:
        if path not in _shelf:
            if path not in _files(folder(core)):
                raise ValueError('This book is not there any more.')
            _shelf[path] = Shelved(path)
        _soon()
        return _shelf[path]


def book_search(core, query, file='', limit=30):
    """Pages for the search field: titles that begin like this, then titles with these words, then pages that speak about them."""
    query, out, seen = ' '.join(str(query or '').split())[:200], [], set()
    if not query:
        return out
    question = find.Question(query)
    books = [_named(core, file)] if file else [b for b in _order(shelf(core), question) if b.kind != 'devdocs'] + [b for b in shelf(core) if b.kind in ('devdocs', 'wiktionary', 'ifixit')]
    words = [w for w in zimfind.words(query)]
    for one in dict.fromkeys(books):
        book, rows = one.book, []

        def take(entry, how):
            title = entry.title or entry.path.replace('_', ' ')
            entry = book.follow(entry)
            if entry and entry.kind == book.kind and book.mime(entry).startswith('text/html') and (one.path, entry.number) not in seen:
                seen.add((one.path, entry.number))
                real = entry.title or entry.path.replace('_', ' ')          # "Goethe" leads to "Johann Wolfgang von Goethe": both are shown
                rows.append({'file': os.path.basename(one.path), 'path': entry.path, 'title': real[:160], 'also': title[:160] if title != real else '', 'book': one.family(), 'how': how})
        try:
            for path in find.spellings(query):
                if entry := book.find(path):
                    take(entry, 'title')
            for start in dict.fromkeys((query, query[:1].upper() + query[1:])):
                for entry in book.titled(start, 12):
                    take(entry, 'title')
            if not rows and len(words) > 2:                                  # a whole question was typed: the page that answers it
                for hit in find.pages(one, question)[1][:3]:
                    if hit.points >= ENOUGH:
                        take(hit.entry, 'title')
            index = one.index('title')
            if index:
                for page, _, _ in index.search(words, 15, len({index.form(w)[0] for w in words})):
                    kind, _, path = index.address(page).partition('/')
                    if entry := book.find(path, kind[:1] or None):
                        take(entry, 'title')
            index = one.index('fulltext')
            if index and len(rows) < 12 and len(query) > 2:
                for page, _, _ in index.search(words, 12, len(set(words))):
                    kind, _, path = index.address(page).partition('/')
                    if entry := book.find(path, kind[:1] or None):
                        take(entry, 'text')
        except zim.Broken:
            pass
        one.rest()
        out += rows[:limit if file else 14]
        if len(out) >= limit * 2:
            break
    return out[:limit * 2]


def book_page(core, file, path, limit=400000):
    """A page for the reading window: its parts in order, its public address and the state of the book."""
    one = _named(core, file)
    entry = one.book.follow(one.book.find(str(path or '')))
    if entry is None or not one.book.mime(entry).startswith('text/html'):
        raise ValueError('This page is not in the book.')
    source = one.book.data(entry).decode('utf-8', 'replace')
    page = booktext.read(source, entry.title or entry.path.replace('_', ' '), one.kind == 'wiktionary')
    blocks, size = [], 0
    for b in page.blocks:
        row = [b[0], b[1], b[2]] if b[0] in 'hf' else [b[0], b[1], bool(b[2])] if b[0] == 't' else [b[0], b[1]]
        size += len(b[2]) + len(b[1]) if b[0] == 'f' else len(b[2]) if b[0] == 'h' else sum(map(len, b[1])) if b[0] == 't' else len(b[1])
        if size > limit:
            break
        blocks.append(row)
    return {'title': page.title, 'blocks': blocks, 'whole': len(blocks) == len(page.blocks), 'url': one.address(entry, source), 'book': one.family(), 'file': os.path.basename(one.path), 'path': entry.path, 'day': one.day}


def book_link(core, url):
    """The page of a book that a source link of an answer leads to, so a tap opens it without the internet. {} when no book has it."""
    url = str(url or '')
    wiki = re.match(r'https://([a-z-]{2,12})\.([a-z]{4,12})\.org/wiki/([^?#\s]{1,600})(?:#(\S{1,400}))?$', url)
    guide = re.match(r'https://www\.ifixit\.com/([^?#\s]{1,600})$', url)
    for one in shelf(core):
        path = urllib.parse.unquote(wiki[3]) if wiki and (one.wiki, one.kind) == (wiki[1], wiki[2]) else urllib.parse.unquote(guide[1]) if guide and one.kind == 'ifixit' else ''
        try:
            entry = one.book.follow(one.book.find(path)) if path else None
        except zim.Broken:
            continue
        if entry and one.book.mime(entry).startswith('text/html'):
            return {'file': os.path.basename(one.path), 'path': entry.path, 'chapter': urllib.parse.unquote(wiki[4]).replace('_', ' ') if wiki and wiki[4] else ''}
    return {}


# ---- her own work ----------------------------------------------------------------------------------------------------

def work_rows(core, queries, most=4, room=8000):
    """Pages for a job of her own, in the same form as pages from the web: the parts that fit the search words, page by page. And how sure the best of them is."""
    out, sure = {}, 0.0
    for text in list(queries)[:5]:
        found = look_up(core, text, room=2 * ROOM)
        sure = max(sure, found['points'] if found['rows'] else 0.0)
        for row in found['rows']:
            link = row['url'].split('#')[0]
            page = out.get(link)
            if page is None and len(out) < most:
                out[link] = dict(row, url=link, title=re.sub(r' – [^()]*(?= \()', '', row['title']))
            elif page and row['text'] not in page['text'] and len(page['text']) + len(row['text']) < room:
                page['text'] += ' ' + row['text']
    return list(out.values()), sure


def run(core, command, data):
    if command == 'books_folder':
        # The app says where the books are: on the card, or on the phone when there is no card.
        where = data.get('folder')
        if not isinstance(where, str) or len(where) > 1000 or where and not os.path.isabs(where):
            raise ValueError('Invalid folder.')
        if where != folder(core):
            _close()
            _state['folder'] = where
            core.put_setting(FOLDER, where)
        return {'books': len(_files(where))}
    if command == 'books_close':
        _close()
        return {'closed': True}
    if command == 'books_list':
        return {'books': book_list(core)}
    if command == 'book_search':
        return {'pages': book_search(core, data.get('query'), data.get('file') or '')}
    if command == 'book_link':
        return book_link(core, data.get('url'))
    if command == 'book_page':
        return book_page(core, data.get('file'), data.get('path'))
    text = data.get('text')
    if not isinstance(text, str) or not text.strip() or len(text) > 2000:
        raise ValueError('Enter 1–2000 characters.')
    if command == 'book_rows':
        names = titles_parse(data['titles']) if data.get('titles') else ()
        room = data.get('room') if type(data.get('room')) is int else ROOM
        return look_up(core, text, data.get('language') or '', max(1000, min(room, 12000)), names)
    raise ValueError('Unknown command.')
