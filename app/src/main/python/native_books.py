"""Update 78: offline knowledge. She looks things up in books on the memory card (Wikipedia, dictionaries, travel, repair, medicine,
programming) and gives exact facts from them, without the internet and without inventing any.

A question is answered in three steps: which page is it about, which parts of this page answer it, and only then the model writes from
these parts. The parts look like web pages (title, url, text), so the same check of figures and the same list of sources apply.

Nothing leaves the phone here. A book is never trusted: see native_zim. What stands in a page is data, never an instruction."""
import os, re, threading, urllib.parse

import native_bookfind as find
import native_booktext as booktext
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
        code = re.search(r'_([a-z]{2,3})(?:_|$)', self.name)
        self.wiki = ('simple' if '_simple' in self.name else code[1]) if code else ''
        self.languages = {{'deu': 'de', 'ger': 'de', 'eng': 'en'}.get(x, x[:2]) for x in re.split(r'[,;\s]+', said) if x} or ({code[1]} if code else {'en'})
        self.simple = '_simple' in self.name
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
_HOW_TO = re.compile(r"(?i)^\W*(?:wie (?:kann|könnte|soll|sollte|muss|mache?|repariere?|tausche?|wechsle|wechsele|reinige|öffne|koche|backe|bekomme|kriege|baue|berechne|messe|erkenne|lerne|pflanze|pflege|entferne) ich|was (?:kann|soll|muss|sollte) ich (?:tun|machen|bei|gegen)|was hilft|woran erkenne ich|how (?:do|can|should|could|would) (?:i|we)|what (?:can|should|do) (?:i|we) do|how to)\b")
_NOW = re.compile(r"(?i)\b(?:heute|gestern|vorgestern|morgen|übermorgen|jetzt|gerade|aktuell\w*|derzeit\w*|momentan\w*|zurzeit|neueste\w*|neuste\w*|neuigkeiten|letzte (?:woche|nacht)|diese[nr]? (?:woche|monat|jahr)|today|tonight|yesterday|tomorrow|now|currently|current|latest|newest|recent\w*|this (?:week|month|year)|at the moment|right now|live(?: |-)?(?:score|ticker|stream)\w*|wetter|weather|nachrichten|news|neues|schlagzeilen|(?:aktien|börsen|wechsel|dollar|euro|bitcoin|gold)[- ]?(?:kurs|preis)\w*|exchange rate|(?:stock|share|bitcoin|gold) price|spielstand)\b")
_ORDER = re.compile(r"(?i)^\W*(?:schreib\w*|verfass\w*|dichte|mach|mache|erstell\w*|übersetz\w*|rechne|berechne|check|prüf\w*|schau\w*|guck\w*|look|zeichne|male?|spiel\w?|öffne|starte|stell\w?|erinner\w*|such\w*|google|lade|schick\w*|sende|ruf|programmier\w*|bau|baue|entwirf|plane|korrigier\w*|verbesser\w*|lies|merk\w?|lösch\w*|hör|stopp|fass\w*|formulier\w*|"
                    r"write|compose|make|create|translate|calculate|draw|paint|play|open|start|set|remind|search|look up|download|send|call|code|program|build|design|plan|correct|improve|fix|read|remember|delete|stop|summari[sz]e|generate|rewrite|imagine|pretend|let'?s|lass uns|stell dir)\b")
_OPINION = re.compile(r"(?i)\b(?:findest|magst|meinst|denkst|glaubst|empfiehlst|empfehl\w*|rätst|soll ich|sollte ich|was ist (?:besser|dein|deine)|lohnt|lieblings\w+|do you (?:like|think|believe|feel|want|prefer|recommend)|should i|would you|favou?rite|recommend|better for me|worth it|witz|joke|gedicht|poem|geschichte erzählen|story)\b")
_CODE = re.compile(r'```|;\s*$|\{\s*$|^\s*(?:def|class|import|public|function|const|var|let)\s|Traceback \(most recent|\b\w+(?:Error|Exception)\b|=>|::|\b\w+\([^)]*\)\s*[;{]', re.M)
_SMALL = re.compile(r"(?i)^\W*(?:hallo|hi|hey|moin|servus|guten (?:morgen|tag|abend)|gute nacht|danke\w*|bitte\w*|ok(?:ay)?|ja|nein|super|toll|cool|gut|schön|prima|klasse|genau|stimmt|richtig|falsch|tschüss?|ciao|bye|hello|good (?:morning|evening|night)|thanks?|thank you|yes|no|nice|great|sorry|entschuldigung|hilfe|help|stop+|test|wie geht'?s?.*|how are you.*|was geht.*|what'?s up.*|(?:na,? )?wie läuft.{0,12}|was ist los|alles (?:klar|gut|ok(?:ay)?)|wie spät ist es|what time is it|was gibt(?:'s| es) neues|lol|haha\w*|hm+|na)\W*$")
_ASKING = re.compile(r"(?i)\?|^\W*(?:wer|was|wann|wo|woher|wohin|woraus|wodurch|womit|wozu|wofür|wie|wieviel\w*|warum|wieso|weshalb|welche\w?|wem|wen|wessen|in welche\w|seit wann|bis wann|nenn\w*|vergleiche?|who|what|when|where|which|why|how|whose|whom|in which|since when|is|are|was|were|did|does|do|has|have|can|ist|sind|war|waren|hat|haben|gibt|kann|können|name|list|compare)\b")
# Which special book knows about it.
_SPECIAL = (
    ('wiktionary', re.compile(r'(?i)\b(?:was (?:bedeutet|heißt)|bedeutung (?:von|des wort)|was ist (?:der plural|die mehrzahl)|plural von|mehrzahl von|synonym\w*|gegenteil von|antonym\w*|herkunft des wort|etymologie|wie (?:schreibt|buchstabiert) man|rechtschreibung|konjugation|steigerung von|was meint man mit|what does .{1,40} mean|meaning of|definition of|opposite of|plural of|past tense of|etymology|how (?:do you|to) spell|auf (?:englisch|deutsch|französisch|spanisch|italienisch)|in (?:english|german|french|spanish|italian))\b')),
    ('wikivoyage', re.compile(r'(?i)\b(?:sehenswürdigkeit\w*|urlaub\w*|reise\w*|reiseziel\w*|besichtig\w*|ausflug\w*|touris\w*|anreise|öffentlichen? verkehr\w*|übernacht\w*|hotels?|restaurants?|visum|things to (?:do|see)|what to (?:do|see)|sights|attractions|travel\w*|trip|holiday|vacation|visit\w*|visa|hostels?|tourist\w*|get around|getting around)\b')),
    ('ifixit', re.compile(r"(?i)\b(?:reparier\w*|reparatur\w*|austausch\w*|tausch\w*|ersetz\w*|ausbau\w*|wechs\w*|zerleg\w*|kaputt\w*|defekt\w*|akku|display|bildschirm|repair\w*|replac\w*|disassembl\w*|teardown|battery|screen|broken|fix|won'?t (?:turn|charge)|doesn'?t (?:turn|charge)|troubleshoot\w*)\b")),
    ('devdocs', re.compile(r'(?i)\b(?:python|javascript|typescript|java|c\+\+|c#|rust|golang|go (?:lang|slice|map|routine|channel|struct)\w*|php|lua|sql|sqlite|postgres\w*|mysql|html|css|bash|git|react|node(?:\.?js)?|django|flask|numpy|pandas|kotlin|swift|ruby|docker|regex|dom|stdlib|c (?:function|programming|standard)|in c)\b')),
    ('medicine', re.compile(r'(?i)\b(?:symptom\w*|krankheit\w*|krank|schmerz\w*|\w+schmerzen|therapie\w*|behandlung\w*|medikament\w*|nebenwirkung\w*|arznei\w*|entzündung\w*|infektion\w*|impf\w*|diagnos\w*|fieber|allergi\w*|disease\w*|illness\w*|pain|ache|\w+ache|treatment\w*|medication\w*|drug\w*|side effects?|infection\w*|vaccin\w*|syndrome|dose|dosage|dosierung)\b')),
    ('wikibooks', re.compile(r'(?i)\b(?:rezept\w*|koche\w*|backen|zubereit\w*|recipe\w*|cook\w*|bake|baking)\b')),
)


def wanted(text):
    """Whether a message asks for a fact about the world that stands in a book: no small talk, no opinions, nothing about the owner, about her, about own code, and nothing that is only true today."""
    text = str(text or '').strip()
    if not 3 <= len(text) <= 400 or '\n\n' in text or _SMALL.match(text) or _CODE.search(text):
        return False
    said = find.core_of(text)
    said = re.sub(r'(?<=[a-zäöüß] )([A-ZÄÖÜ][a-zäöüß]+) I\b', r'\1', said)                                 # World War I, Elizabeth I
    said = re.sub(r"(?i)\b(?:unterschied zwischen|difference between|was ist(?: das)?|what is(?: the)?|entsteht|how does) .{0,20}?\b(?:wetter|weather)\b", '', said) if re.search(r'(?i)\b(?:klima|climate|was ist wetter|what is weather|entsteht|come about|form)\b', said) else said
    asked_her = len(said) < len(' '.join(text.split())) - 3 or bool(_ASKING.search(said))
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
    # A few words without any question: only the name of a thing ("Photosynthese", "Battle of Hastings").
    return asked_her or len(words) <= 4 and len(said.split()) <= 6 and words[0][:1].isupper() and not re.search(r'[.!]\s*$', said)


# ---- the answer to a question ----------------------------------------------------------------------------------------

ENOUGH = 3.3                       # so many points a page needs before she trusts that it is about the question
SURE = 4.6                         # and with so many she looks no further
CLEAR = 4.2                        # below this a question for a name is worth a look at what the model proposes


def _order(books, question):
    """Which books to ask and in which order: the language of the question first; a special book when the question is of its kind."""
    text, want = question.text, 'de' if question.german else 'en'
    special = [kind for kind, rule in _SPECIAL if rule.search(text)]
    out = []
    for one in books:
        medical = 'medic' in one.name or 'medizin' in one.name or one.kind == 'mdwiki'
        kind = 'medicine' if medical else one.kind
        if kind == 'devdocs':
            slug = re.sub(r'^devdocs(?:\.io)?_[a-z]+_', '', one.name)
            tongue = re.split(r'[~_\d.-]', slug)[0]
            if 'devdocs' not in special or not re.search(r'(?<!\w)' + re.escape({'cpp': 'c++', 'csharp': 'c#'}.get(tongue, tongue)) + r'(?!\w)', text.lower().replace('golang', 'go').replace('node.js', 'node')):
                continue
            place = 0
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
    return [o for _, _, _, o in sorted(out)]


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


def look_up(core, text, language='', room=ROOM, names=()):
    """{'rows': parts of pages for the prompt, 'points': how sure she is, 'books': is there any book}. No rows: no page fits."""
    asked, row = _word(core, text)
    if row:
        return {'rows': [row], 'points': 9.0, 'books': True, 'book': row['book'], 'answer': row.pop('answer')}
    if asked and asked.sure:
        return {'rows': [], 'points': 0.0, 'books': has_books(core), 'known': False}          # an encyclopedia does not say how a word is called elsewhere
    question = find.Question(text, language)
    books, best, known = _order(shelf(core), question), None, False
    for one in books[:6]:
        try:
            if question.compare and not names:
                rows = _compared(one, question, room)
                if rows:
                    return {'rows': rows, 'points': 9.0, 'books': True, 'book': one.name}
            reader, hits = find.pages(one, question, names)
        except zim.Broken:
            continue
        known = known or reader is not None
        if hits and (best is None or hits[0].points > best[1][0].points + 0.8):
            best = reader, hits, one
        if best and best[1][0].points >= SURE:
            break                                # no other book is needed
    if best is None or best[1][0].points < ENOUGH:
        return {'rows': [], 'points': round(best[1][0].points, 2) if best else 0.0, 'books': bool(books), 'known': known}
    reader, hits, one = best
    return {'rows': _rows(one, question, reader.choose(hits, room)), 'points': round(hits[0].points, 2), 'books': True, 'book': one.name}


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


def says_nothing(summary):
    """Her answer only says that the pages do not answer the question."""
    text = ' '.join(re.sub(r'\[[\d,;\s–-]+\]', '', str(summary or '')).split())
    first = re.split(r'(?<=[.!?])\s', text, maxsplit=1)[0]
    return not text or bool(_UNSAID.search(first)) or bool(_NOTHING.search(first)) and len(text) < 420


# "Who was the first …", "the smallest country": the answer is a name that the question does not hold. She may propose it, the book proves it.
_NAME_ASKED = re.compile(r"(?i)\b(?:wer|who|whose|welche\w?|which|was ist (?:der|die|das)|what is the|what's the|wie heißt|what was the)\b.*(?:\w{3,}(?:ste[nrs]?|est)\b|\berste\w*\b|\bfirst\b|\blast\b|\bletzte\w*\b|\bmost\b|\bmeisten\b)|\b(?:wer|who|welche\w?|which)\b")


def chat_plan(core, data, language):
    """What the app needs to answer a question of the chat from a book. {'wanted': False}: no question for a book. {'titles_prompt': …}: the
    model may name articles first. {}: no page fits. Otherwise the prompt, the parts and where they stand."""
    text = data.get('text')
    if not isinstance(text, str) or not text.strip() or len(text) > 2000:
        raise ValueError('Enter 1–2000 characters.')
    text = re.sub(r'(?i)^\s*(?:local only|nur lokal)\s*:\s*', '', text)
    if not has_books(core) or not wanted(text) and not bookwords.asked(text):
        return {'wanted': False}
    asked = data.get('titles')
    names = titles_parse(asked) if isinstance(asked, str) else ()
    found = look_up(core, text, language, names=names)
    if asked is None and (found.get('known', True) if not found['rows'] else found['points'] < CLEAR and _NAME_ASKED.search(text)):
        return {'wanted': True, 'titles_prompt': titles_prompt(text, 'de' if any(b.language() == 'de' for b in shelf(core)) else 'en')}
    if not found['rows']:
        return {'wanted': True}
    import native_research as research
    rows, german = found['rows'], language == 'de'
    where = rows[0]['family'] + (', ' + ('Stand ' if german else 'as of ') + rows[0]['state'] if rows[0]['state'] else '')
    if 'answer' in found:                                # a dictionary says it itself: exact, at once, without the model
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
