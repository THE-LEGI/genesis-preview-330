"""Update 78: offline knowledge. The reader of the book format, the search in a book, the text of a page, the way from a question to the
right part, the answer in the chat and her own work without a network. The two books come from books78_make.py.
Run one part: python3.11 host-tests/update78_books_test.py questions"""
import json, lzma, os, pathlib, random, re, resource, struct, sys, tempfile, time, zipfile, shutil

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.dont_write_bytecode = True
sys.path.insert(0, str(ROOT / 'app/src/main/python'))
import native_bookfind as find
import native_books as books
import native_booktext as booktext
import native_zim as zim
import native_zimfind as zimfind

try:
    import zstandard
except ImportError:
    zstandard = None                    # the parts with zstd say so and are left out
passed = 0
FOLDER = pathlib.Path(tempfile.mkdtemp(prefix='books78-'))
with zipfile.ZipFile(ROOT / 'host-tests/books78.zip') as z:
    z.extractall(FOLDER)
DE, EN = FOLDER / 'wikipedia_de_all_nopic_2025-08.zim', FOLDER / 'wikipedia_en_all_nopic_2025-08.zim'


def ok(value, label):
    global passed
    assert value, label
    passed += 1


def section(name):
    print('---', name)


# ---- a small writer for books of our own -----------------------------------------------------------------------------

def write(path, entries, packing='none', minor=1, wide=False, listing=True, notes=None):
    """entries: [(namespace, path, title, text or None, target index or None)]. Writes them in the order of the format."""
    entries = sorted(entries + [('M', n, '', t, None) for n, t in (notes or {'Title': 'Test', 'Language': 'deu', 'Date': '2024-01-15'}).items()], key=lambda e: (e[0] + e[1]).encode())
    names = {e[0] + e[1]: i for i, e in enumerate(entries)}
    order = sorted((i for i, e in enumerate(entries) if e[0] in 'CA'), key=lambda i: (entries[i][0] + (entries[i][2] or entries[i][1])).encode())
    if listing and minor:
        entries.append(('X', 'listing/titleOrdered/v1', '', '', None))
    blobs, records, lists = [], [], []
    for ns, name, title, text, target in entries:
        if target is not None:
            records.append(struct.pack('<HBcII', 0xffff, 0, ns.encode(), 0, names[target] if isinstance(target, str) else target) + name.encode() + b'\0' + title.encode() + b'\0')
        else:
            data = text.encode() if isinstance(text, str) else text
            own = name == 'listing/titleOrdered/v1'            # the list of titles lies in a block of its own that is never packed
            into = lists if own else blobs
            records.append(struct.pack('<HBcIII', 0 if ns in 'CA' else 1, 0, ns.encode(), 0, 1 if own else 0, len(into)) + name.encode() + b'\0' + title.encode() + b'\0')
            into.append(struct.pack('<%dI' % len(order), *order) if own else data)
    form, size = ('<Q', 8) if wide else ('<I', 4)

    def block(parts, way):
        table, at = b'', size * (len(parts) + 1)
        for b in parts:
            table += struct.pack(form, at)
            at += len(b)
        raw = table + struct.pack(form, at) + b''.join(parts)
        return bytes([{'none': 1, 'xz': 4, 'zstd': 5}[way] | (0x10 if wide else 0)]) + (raw if way == 'none' else lzma.compress(raw) if way == 'xz' else zstandard.ZstdCompressor().compress(raw))
    packed = [block(blobs, packing)] + ([block(lists, 'none')] if lists else [])
    kinds = b'text/html\0text/plain\0\0'
    start = 80 + len(kinds)
    places, here = [], start
    for r in records:
        places.append(here)
        here += len(r)
    paths = here
    titles = paths + 8 * len(records)
    old = [] if minor and listing else sorted(range(len(entries)), key=lambda i: (entries[i][0] + (entries[i][2] or entries[i][1])).encode())
    clusters = titles + 4 * len(old)
    first = clusters + 8 * len(packed)
    end = first + sum(map(len, packed))
    head = struct.pack('<IHH16sIIQQQQIIQ', 0x044D495A, 6 if minor else 5, minor, b'u' * 16, len(records), len(packed), paths, titles if old else 0xffffffffffffffff, clusters, 80, 0xffffffff, 0xffffffff, end)
    path.write_bytes(head + kinds + b''.join(records) + struct.pack('<%dQ' % len(places), *places) + struct.pack('<%dI' % len(old), *old) + b''.join(struct.pack('<Q', first + sum(map(len, packed[:i]))) for i in range(len(packed))) + b''.join(packed) + b'\0' * 16)
    return path


PAGE = '<html><body><h1>%s</h1><p>%s</p></body></html>'


def reader():
    section('The reader of the format: every way of packing, old and new books, both lists of titles')
    pages = [('C', 'Apfel', 'Apfel', PAGE % ('Apfel', 'Ein Apfel ist eine Frucht.'), None), ('C', 'Birne', 'Birne', PAGE % ('Birne', 'Eine Birne auch.'), None), ('C', 'Äpfel', 'Äpfel', None, 'CApfel'),
             ('C', 'Kreis_1', 'Kreis 1', None, 'CKreis_2'), ('C', 'Kreis_2', 'Kreis 2', None, 'CKreis_1')]
    for packing in ('none', 'xz') + (('zstd',) if zstandard else ()):
        for wide in (False, True):
            for listing in (True, False):
                b = zim.Book(str(write(FOLDER / 'small.zim_', pages, packing, wide=wide, listing=listing)))
                e = b.find('Apfel')
                ok('eine Frucht' in b.data(e).decode() and b.mime(e) == 'text/html' and b.note('Title') == 'Test', packing + ' is read')
                ok(b.follow(b.find('Äpfel')).path == 'Apfel' and b.follow(b.find('Kreis_1')) is None, 'a redirect leads on, a circle ends')
                ok(b.find('Pflaume') is None and [t.title for t in b.titled('Bi', 5)] == ['Birne'], 'what is not there is not found; titles by their beginning')
                b.close()
    old = [('A',) + p[1:4] + (p[4] and 'A' + p[4][1:],) for p in pages]
    b = zim.Book(str(write(FOLDER / 'old.zim_', old, minor=0)))
    ok(b.kind == 'A' and b.follow(b.find('Äpfel')).title == 'Apfel' and [t.title for t in b.titled('Ap', 5)] == ['Apfel'], 'a book in the older form')
    b.close()
    for path in (DE,) + ((EN,) if zstandard else ()):
        b = zim.Book(str(path))
        n = sum(1 for i in range(b.count) if (e := b.entry(i)) and (e := b.follow(e)) and len(b.data(e)) >= 0)
        ok(n == b.count, 'every one of %d entries of a book of the official writer' % n)
        b.close()
    if not zstandard:
        print('    (the package zstandard is not here: books packed with zstd are left out)')
        try:
            b = zim.Book(str(EN)); b.data(b.find('Bee')); ok(False, 'needs zstandard')
        except zim.Broken as e:
            ok('packed in a way' in str(e), 'without the package she says so')


def broken():
    section('Broken and manipulated books end in a clear message: no crash, no endless loop, no huge memory')
    random.seed(78)
    good = {'none': DE.read_bytes(), 'xz': write(FOLDER / 'x.zim_', [('C', 'A%d' % i, 'A%d' % i, PAGE % ('A%d' % i, 'Text %d. ' % i * 20), None) for i in range(30)], 'xz').read_bytes()}
    if zstandard:
        good['zstd'] = EN.read_bytes()
    target, worst, ends = FOLDER / 'bad.zim', 0.0, {}
    known = {'This book is damaged.', 'This book is packed in a way I do not know.', 'A page in this book is too large.', 'This file is not a book in the ZIM format.', 'This book is not complete. Load it again.', 'I do not know the search index of this book.', 'This search takes too long.'}
    folder = FOLDER / 'fuzz'
    folder.mkdir()
    bad = folder / 'bad.zim'
    memory = lambda: resource.getrusage(resource.RUSAGE_SELF).ru_maxrss // 1024
    before = memory()
    for name, whole in good.items():
        for n in range(260):
            data = bytearray(whole)
            if n % 5 == 0:                                   # cut off somewhere
                data = data[:random.randrange(len(data))]
            else:                                            # wrong bytes: in the header, in the lists, anywhere
                span = (80, 4096, len(data), len(data))[n % 4]
                for _ in range(random.choice((1, 1, 2, 8, 40))):
                    at = random.randrange(min(span, len(data)))
                    data[at] = random.choice((0, 255, 127, random.randrange(256)))
                if n % 7 == 0:                               # and whole numbers that lie
                    at = random.randrange(8, 72)
                    data[at:at + 8] = random.choice((b'\xff' * 8, b'\0' * 8, struct.pack('<Q', len(data) - 1), struct.pack('<Q', 1 << 40)))
            bad.write_bytes(data)
            start, one = time.monotonic(), None
            try:
                one = books.Shelved(str(bad))
                for which in ('title', 'fulltext'):
                    index = one.index(which)
                    if index:
                        index.search(['berg', 'turm', 'tower'], 5, 1)
                question = find.Question('Wie hoch ist der Eiffelturm?' if name != 'zstd' else 'How tall is the Eiffel Tower?')
                find.pages(one, question)
                list(one.book.titled('E', 5))
                ends['read'] = ends.get('read', 0) + 1
            except zim.Broken as e:
                ok(str(e) in known, 'a clear message: %s' % e)
                ends['message'] = ends.get('message', 0) + 1
            finally:
                if one:
                    one.book.close()
            worst = max(worst, time.monotonic() - start)
    more = memory() - before
    print('   ', ends, 'slowest %.2f s, %d MB more memory' % (worst, more))
    ok(ends.get('message', 0) > 200 and ends.get('read', 0) > 100, 'both ends happen')
    ok(worst < 12 and more < 150, 'time and memory stay small: %.1f s, %d MB' % (worst, more))
    for nothing in (folder, folder / 'not there.zim'):        # the card gives an error: a folder and a missing file behave like that
        try:
            zim.Book(str(nothing))
            ok(False, 'there is nothing to read')
        except zim.Broken as e:
            ok(str(e) == 'This book cannot be read.', 'an error of the card has a clear message, too: %s' % e)
    books._state['folder'] = str(folder)
    bad.write_bytes(good['none'][:50000])
    for code, say in (('en', 'This book is not complete. Load it again.'), ('de', 'Dieses Buch ist nicht vollständig. Lade es noch einmal.')):
        books.native_english.set_language(code)
        ok(books.book_list(None)[0]['problem'] == say and not books.shelf(), 'the list of books names a book that is not complete')
    books._close()


def index():
    section('The search index in a book is read in place')
    b = books.Shelved(str(DE))
    text, title = b.index('fulltext'), b.index('title')
    address = lambda i, rows: [i.address(p).split('/', 1)[1] for p, _, _ in rows]
    ok(address(title, title.search(['turm'], 5, 1)) == ['Eiffel-Turm'] and address(title, title.search(['eiffelturm'], 5, 1))[0] in ('Eiffelturm', 'Eiffel-Turm'), 'words of titles')
    ok(address(text, text.search(['weltausstellung'], 5, 1)) == ['Eiffelturm'], 'a word that stands on one page')
    ok(address(text, text.search(['weltausstellungen'], 5, 1)) == ['Eiffelturm'], 'the same word with another ending')
    ok(address(text, text.search(['nobelpreis', 'physik'], 5, 2))[0] == 'Albert_Einstein', 'two words')
    ok(text.search(['quarlingen'], 5, 1) == [], 'an unknown word')
    whole = text.pages('')
    ok(len(whole) == text.count and all(text.pages('', some) == {p: whole[p] for p in some} for some in ([1], [2, 5], sorted(whole)[::3], sorted(whole))), 'the length of every page, asked in any way')
    ok(title.near('eifelturm') == 'eiffelturm' and title.near('einstien') == 'einstein' and title.near('zugspize') == 'zugspitze' and title.near('schnurpsel') == '', 'one slip is put right')
    b.book.close()


def text():
    section('A page becomes clean text')
    b = books.Shelved(str(DE))
    page = lambda name: booktext.read(b.book.data(b.book.find(name)).decode(), name)
    p = page('Eiffelturm')
    plain, facts = booktext.plain(p), {x[1]: x[2] for x in p.blocks if x[0] == 'f'}
    ok(p.title == 'Eiffelturm' and facts['Höhe'] == '330 m' and facts['Architekt'] == 'Stephen Sauvestre', 'the facts box')
    ok(('h', 2, 'Geschichte') in [tuple(x) for x in p.blocks] and 'Zuerst sollte der Turm nach 20 Jahren wieder abgebaut werden.' in plain, 'headings and paragraphs')
    ok('330 Meter hoher Turm' in plain and '[1]' not in plain and 'Never read' not in plain and 'issued from' not in plain and 'Navigation' not in plain, 'no references, no navigation, no hidden parts')
    lines = booktext.lines(page('Berlin'))
    ok(any(k == 't' and 'Jahr: 1950' in x and '3.336.026' in x for _, k, x in lines), 'a row of a table carries the names of its columns: ' + str([x for x in lines if x[1] == 't'][:2]))
    ok('Never read' not in booktext.plain(page('Gleis_(Beispiel)')) and '1435 Millimeter' in booktext.plain(page('Gleis_(Beispiel)')), 'text that a browser would hide')
    ok('a^2+b^2=c^2' in booktext.plain(page('Satz_des_Pythagoras')).replace('{', '').replace('}', '').replace(' ', ''), 'a formula stays readable: ' + booktext.plain(page('Satz_des_Pythagoras')))
    odd = '<p>a' + '<div>' * 30000 + 'b' + '<table><tr><td>' * 5000 + 'c'
    start = time.monotonic()
    booktext.read(odd, 'x')
    booktext.read('<' * 200000, 'x')
    booktext.read('<!--' * 50000 + '<p>' * 50000, 'x')
    ok(time.monotonic() - start < 6, 'strange pages take no long time')
    b.book.close()


YES = '''Wie hoch ist der Eiffelturm?|Wer hat das Telefon erfunden?|Was ist Photosynthese?|wann starb mozart|How tall is the Eiffel Tower?|who wrote romeo and juliet|Photosynthese|Battle of Hastings|Kannst du mir sagen, wie hoch der Kölner Dom ist?
Tell me about black holes|Wie lange lebt eine Schildkröte?|How do I treat a burn?|Wie wechsle ich den Akku eines iPhone 12?|was ist der unterschied zwischen wetter und klima|When did World War I start?|Is a tomato a fruit?|Welche Länder grenzen an die Schweiz?'''
NO = '''Hallo|Danke!|Wie geht es dir?|Wer bist du?|Was machst du gerade?|Wie wird das Wetter morgen?|Was gibt es Neues?|Bitcoin Kurs|Wie spät ist es?|Schreib mir ein Gedicht über den Mond|Rechne 5 mal 7|Übersetze "Haus" ins Englische
Wie heißt meine Katze?|Was habe ich dir gestern erzählt?|Was denkst du über Katzen?|Soll ich heute joggen gehen?|What is my name?|How are you?|What's the weather like today?|Write a poem|Who won the game yesterday?|Can you open the camera?|def f(x): return x|Kannst du das wiederholen?|lol|Erzähl mir einen Witz'''


def wanted():
    section('When she looks into a book, and when not')
    for q in YES.replace('\n', '|').split('|'):
        ok(books.wanted(q), 'a question for a book: ' + q)
    for q in NO.replace('\n', '|').split('|'):
        ok(not books.wanted(q), 'no question for a book: ' + q)


FINDS = (('Wie hoch ist der Eiffelturm?', 'Eiffelturm', '330 m'), ('wie hoch ist der eiffelturm', 'Eiffelturm', '330 m'), ('Wie schwer ist der Eiffelturm?', 'Eiffelturm', '10.100 Tonnen'), ('Wer war der Architekt des Eiffelturms?', 'Eiffelturm', 'Stephen Sauvestre'),
         ('Kannst du mir bitte sagen, wie hoch der Kölner Dom ist?', 'Kölner Dom', '157'), ('Was ist der höchste Berg Deutschlands?', 'Zugspitze', '2962'), ('Was ist der höchste Berg der Welt?', 'Mount Everest', '8849'), ('Wie weit ist der Mond von der Erde entfernt?', 'Mond', '384.400'),
         ('Wann wurde Einstein geboren?', 'Albert Einstein', '14. März 1879'), ('Wo ist Goethe gestorben?', 'Johann Wolfgang von Goethe', 'Weimar'), ('Wer schrieb Faust?', 'Faust. Eine Tragödie.', 'Goethe'), ('Wer entdeckte Radium?', 'Marie Curie', 'Radium'),
         ('Welche Währung hat die Schweiz?', 'Schweiz', 'Schweizer Franken'), ('Welche Länder grenzen an die Schweiz?', 'Schweiz', 'Liechtenstein'), ('Wie viele Planeten hat das Sonnensystem?', 'Sonnensystem', 'acht Planeten'), ('Was fressen Blauwale?', 'Blauwal', 'Krill'),
         ('Warum ist der Himmel blau?', 'Rayleigh-Streuung', 'Blaues Licht'), ('Was ist der längste Fluss der Welt?', 'Nil', '6650'), ('Wie viele Einwohner hatte Berlin 1950?', 'Berlin', '3.336.026'), ('Wie lange lebt eine Honigbiene?', 'Westliche Honigbiene', 'sechs Wochen'),
         ('Wie hoch ist der Eifelturm?', 'Eiffelturm', '330 m'), ('wann wurde einstien geboren', 'Albert Einstein', '1879'), ('Mt. Everest Höhe', 'Mount Everest', '8849'))
FINDS_EN = (('How tall is the Eiffel Tower?', 'Eiffel Tower', '330 m'), ('What is the smallest country in the world?', 'Vatican City', 'smallest country'), ('Who was the first president of the United States?', 'George Washington', '1789'), ('who invented the light bulb', 'Light bulb', 'Edison'),
            ('How many eyes does a bee have?', 'Bee', 'five eyes'), ('How fast can a zebra run?', 'Zebra', '65 km/h'))
NEVER = ('Wie hoch ist der Turm von Quarlingen?', 'Wer erfand den Zwirbelmotor?', 'Wie funktioniert ein Gravitationsschneebesen?', 'Wer ist Hannelore Pfiffendahl?', 'Wann wurde die Firma Knorzel gegründet?')


# How people ask for a look into a book, and what they ask then.
LOOK = (('Schau mal nach, wie hoch der Eiffelturm ist', 'wie hoch der Eiffelturm ist'), ('Schau in deinen Büchern nach, wie hoch der Eiffelturm ist', 'wie hoch der Eiffelturm ist'), ('Kannst du bitte mal nachschlagen, wann Einstein geboren wurde?', 'wann Einstein geboren wurde?'),
        ('Finde heraus, wer Faust schrieb', 'wer Faust schrieb'), ('Was steht in deinen Büchern über den Blauwal?', 'den Blauwal?'), ('Was sagt Wikipedia über den Mond?', 'den Mond?'), ('Wie hoch ist der Eiffelturm laut Wikipedia?', 'Wie hoch ist der Eiffelturm?'),
        ('Sieh nach, ob der Eiffelturm höher als der Kölner Dom ist', 'der Eiffelturm höher als der Kölner Dom ist'), ('Can you look up who invented the light bulb?', 'who invented the light bulb?'), ('Look up the Battle of Hastings', 'the Battle of Hastings'),
        ('What do your books say about the Nile?', 'the Nile?'), ('Check in your books who wrote Faust', 'who wrote Faust'), ('According to Wikipedia, how tall is the Eiffel Tower?', 'how tall is the Eiffel Tower?'), ('Find out when Mozart was born', 'when Mozart was born'), ('Suche nach dem Eiffelturm', 'dem Eiffelturm'))
NO_LOOK = ('Look up my notes about Berlin', 'Schau in meinen Notizen nach, wie das Projekt heißt', 'Check this text for mistakes', 'Check my spelling please', 'Schau dir das Bild an', 'Prüfe bitte diesen Satz', 'Kannst du mal schauen?', 'Look at this')


def questions():
    section('From a question to the page and the part that answers it')
    import native_bookfind
    for ask, german in (('Who was Ada Lovelace?', False), ('When did Elvis die?', False), ('Where was Napoleon born?', False), ('What was D-Day?', False), ('I am looking for the tallest tower', False), ('Why was the wall built?', False),
                        ('Wer war Ada Lovelace?', True), ('Was ist Photosynthese?', True), ('Wann war die Schlacht bei Waterloo?', True), ('Was war der Wiener Kongress?', True), ('Wann hat Mozart gelebt?', True), ('Wie alt ist die Erde?', True)):
        ok(native_bookfind.Question(ask, '').german == german, 'the language of: ' + ask)
    for said, core in LOOK:
        ok(books.wanted(said) and native_bookfind.core_of(said) == core, 'the question in: %s → %s' % (said, native_bookfind.core_of(said)))
    for said in NO_LOOK:
        ok(not books.wanted(said), 'no question for a book: ' + said)
    folder = FOLDER / 'one'
    folder.mkdir(exist_ok=True)
    (folder / DE.name).write_bytes(DE.read_bytes())
    books._state['folder'] = str(folder)
    for q, title, answer in FINDS:
        r = books.look_up(None, q)
        first = r['rows'][0] if r['rows'] else {'title': '', 'text': ''}
        ok(any(x['title'].startswith(title) and answer in x['text'] for x in r['rows'][:2]), '%s → %s, %s: %s' % (q, title, answer, [(x['title'], x['text'][:80]) for x in r['rows']]))
        ok(all(len(x['text']) >= 80 or len(r['rows']) == 1 for x in r['rows']) and sum(len(x['text']) for x in r['rows']) <= books.ROOM, 'few and full parts')
    for q in NEVER:
        ok(books.look_up(None, q)['rows'] == [], 'nothing about things that do not exist: ' + q)
    for q, title in (('Schau mal nach, wie hoch der Eiffelturm ist', 'Eiffelturm'), ('Kannst du bitte mal nachschlagen, wann Einstein geboren wurde?', 'Albert Einstein'), ('Finde heraus, wer Faust schrieb', 'Faust'), ('Was steht in deinen Büchern über den Blauwal?', 'Blauwal'), ('Suche nach dem Eiffelturm', 'Eiffelturm')):
        ok([x['title'].startswith(title) for x in books.look_up(None, q)['rows'][:1]] == [True], 'the same page as for the plain question: ' + q)
    r = books.look_up(None, 'Was ist höher, der Eiffelturm oder der Kölner Dom?')['rows']
    ok({'Eiffelturm', 'Kölner Dom'} <= {x['title'].split(' (')[0].split(' – ')[0] for x in r}, 'a comparison brings a page for each of the two')
    x = books.look_up(None, 'Wie hoch ist der Eiffelturm?')['rows'][0]
    ok(x['kind'] == 'Offline page' and x['family'] == 'Wikipedia' and x['url'] == 'https://de.wikipedia.org/wiki/Eiffelturm' and x['title'] == 'Eiffelturm – Daten (Wikipedia offline, August 2025)', 'a part looks like a web page with its real address: ' + str(x))
    ok(re.search(r'#Geschichte$', next(y['url'] for y in books.look_up(None, 'Warum blieb der Eiffelturm als Sendemast stehen?')['rows'] if 'Sendemast' in y['text'])), 'and leads to the chapter')
    ok(books.look_up(None, 'Welcher Turm ist aus Eisen?', names=('Eiffelturm',))['rows'][0]['title'].startswith('Eiffelturm'), 'a title that the model proposed')
    ok('Weimar' not in str(books.look_up(None, 'Wie hoch ist der Eiffelturm?', names=('Goethe',))['rows'][:1]), 'a wrong proposal does not win')
    ok(books.titles_parse('<think>Hm.</think>1. Eiffelturm\n- Paris\nThe largest planet in the solar system is Jupiter.\nhere are more') == ['Eiffelturm', 'Paris', 'Jupiter'], 'her proposals: ' + str(books.titles_parse('1. Eiffelturm\n- Paris\nThe largest planet in the solar system is Jupiter.')))
    ok(books.titles_parse('{"a":1}\n<b>x</b>\n' + 'x' * 200) == [], 'and nothing that is no title')
    if zstandard:
        (folder / EN.name).write_bytes(EN.read_bytes())
        books._close()
        for q, title, answer in FINDS_EN:
            r = books.look_up(None, q)['rows']
            ok(r and any(x['title'].startswith(title) and answer in x['text'] for x in r[:2]), '%s → %s: %s' % (q, title, [(x['title'], x['text'][:80]) for x in r]))
            ok('en.wikipedia.org' in r[0]['url'], 'an English question asks the English book first')
        ok('de.wikipedia.org' in books.look_up(None, 'Wie hoch ist der Eiffelturm?')['rows'][0]['url'], 'a German one the German book')
        ok('en.wikipedia.org' in books.look_up(None, 'Wie schnell ist ein Zebra?')['rows'][0]['url'], 'and the other book when the own one does not have it')
    books._close()


def shelf():
    return {one.name: one for one in books.shelf(None)}


def kinds():
    section('Every other kind of book, made like the real files of October 2026')
    folder = FOLDER / 'more'
    folder.mkdir(exist_ok=True)
    with zipfile.ZipFile(ROOT / 'host-tests/books78_more.zip') as z:
        z.extractall(folder)
    books._close()
    books._state['folder'] = str(folder)
    look = lambda q: books.look_up(None, q)
    names = lambda q: [r['title'].split(' (')[0] for r in look(q)['rows']]
    text = lambda q: ' '.join(r['text'] for r in look(q)['rows'])
    simple = shelf()['wikipedia_en-simple_all_nopic']
    ok(simple.wiki == 'simple' and simple.simple and simple.family() == 'Simple English Wikipedia', 'the new name of the simple Wikipedia: ' + repr(simple.wiki))
    ok(look('What do foxes hunt?')['rows'][0]['url'] == 'https://simple.wikipedia.org/wiki/Fox' and 'mice' in text('What do foxes hunt?'), 'a page with a <header> has a text, and one short sentence is enough')
    ok('2.2–14 kg' in text('How much does a fox weigh?'), 'and one short fact')
    page = booktext.read('<html><head><title>x</title><style>.a{}</style></head><body><header class="h"><h1>Dom</h1></header><p>Welt &gt; Europa &gt; Köln</p><p>Der Dom hat zwei Türme.</p></body></html>', 'Dom')
    ok('zwei Türme' in booktext.plain(page) and ('f', 'Lage', 'Europa > Köln') in [tuple(b) for b in page.blocks], 'the way to a place becomes a fact: %s' % page.blocks)
    ok('zwei' in booktext.plain(booktext.read('<header>a</header><p>zwei</p>', 'x')) and 'zwei' in booktext.plain(booktext.read('<head><p>zwei</p>', 'x')), 'a head that never ends does not swallow the page')
    neat = lambda s: booktext.plain(booktext.read('<p>%s</p>' % s, 'x')).partition('\n')[2]
    ok(neat('Use open() and list[] here.') == 'Use open() and list[] here.' and neat('Köln (; ) liegt am Rhein ().') == 'Köln liegt am Rhein.', 'the brackets of a function stay, empty ones go: %r %r' % (neat('Use open() and list[] here.'), neat('Köln (; ) liegt am Rhein ().')))
    box = lambda head: [b[1] for b in booktext.read('<table class="infobox"><tbody><tr><th colspan="2">Köln</th></tr><tr><th colspan="2">%s</th></tr><tr><th>Fläche</th><td>405 km²</td></tr></tbody></table>' % head, 'x').blocks if b[0] == 'f' and b[1]]
    ok(box('Basisdaten') == ['Fläche'] and box('Wasser') == ['Wasser, Fläche'], 'a heading that says nothing stays away from the names of facts: %s %s' % (box('Basisdaten'), box('Wasser')))
    # manuals
    ok(names('What does array_map do?')[0] == 'array_map' and names('What is asyncio.gather?')[0].startswith('Coroutines and tasks – asyncio.gather'), 'a name out of a program finds its manual without the name of the language')
    ok(zimfind.words('array_map') == ['array_map'] and zimfind.words('os.path') == ['os', 'path'], 'the index keeps array_map as one word')
    ok('with open(' in text('How do I read a file in Python?'), 'the name of the language does not count as a word of the question')
    ok(all(not look(q)['rows'] for q in ('What does array_mup do?', 'How do I read a file?', 'What is example.com?', 'What is a python snake?', 'How long is a python?', 'Who invented Python?', 'How many people live on Java?', 'How do I bake bread in Peru?')), 'a manual stays closed for anything else')
    # travel
    ok(names('Wie komme ich nach Hallstatt?')[0].endswith('– Anreise') and 'Schiff' in text('Wie komme ich nach Hallstatt?'), 'the way to a place: %s' % names('Wie komme ich nach Hallstatt?'))
    ok('Kölner Dom ist die bekannteste' in text('Was kann man in Köln ansehen?') and 'Hotels in Köln' in text('Wo kann ich in Köln übernachten?') and names('Tipps für einen Urlaub in Hallstatt'), 'sights, a bed, tips')
    # repairs
    rows = look('Wie wechsle ich den Akku beim Testfon 12?')['rows']
    ok([r['title'].split(' (')[0] for r in rows] == ['Testfon 12 Akku tauschen – Einleitung', 'Testfon 12 Akku tauschen – Schritte'], 'the guide for this phone, not for its small brother: %s' % [r['title'] for r in rows])
    ok(re.findall(r'^Schritt (\d):', rows[1]['text'], re.M) == ['1', '2', '3', '4'] and '(bzw. bis sie handwarm ist)' in rows[1]['text'] and 'Do you sell' not in rows[1]['text'] and 'gerissen' not in rows[1]['text'], 'every step in its order, without the talk of readers: ' + rows[1]['text'])
    ok(look('Wie wechsle ich den Akku beim Testfon 14?')['rows'] == [] and all('12' not in r['title'] for r in look('Wie wechsle ich den Akku beim Testfon 11?')['rows']), 'a guide for another model is no answer')
    one = shelf()['ifixit_de_all']
    hit = find.pages(one, find.Question('Testfon 12 Akku tauschen'))[1][0]
    short, less = (books._steps(one, hit, room)[-1]['text'] for room in (680, 540))
    ok(short.endswith('Danach kommt noch ein Schritt. Er steht in der Anleitung.') and re.search(r'Danach kommen noch \d Schritte\.', less) and len(short) < 680, 'little room: she says how many steps are missing: %s\n%s' % (short, less))
    # recipes
    for q in ('Rezept für Pfannkuchen', 'Wie mache ich Pfannkuchen?', 'Wie macht man Pfannkuchen?'):
        r = look(q)['rows']
        ok(len(r) == 1 and r[0]['title'].startswith('Eierpfannkuchen – Rezept') and r[0]['text'].index('6 Eier') < r[0]['text'].index('ruhen lassen') < r[0]['text'].index('ausbacken') and '< Kochbuch' not in r[0]['text'], 'a whole recipe: %s → %s' % (q, r))
    ok(names('Rezept für Berliner Pfannkuchen')[0].startswith('Berliner Pfannkuchen'), 'and the one that was asked for')
    # The chat shows a guide and a recipe whole, straight from the book: no model leaves out a step.
    plan = lambda q, language='de': books.chat_plan(None, {'text': q}, language)
    p = plan('Kannst du mir bitte ein Rezept für Pfannkuchen geben?')
    ok(p['wanted'] and 'synthesis_prompt' not in p and p['answer'].startswith('**Eierpfannkuchen**\n\nEierpfannkuchen heißen oft nur Pfannkuchen. Es ist ein einfaches Rezept.\n\n**Zutaten**\n- 6 Eier\n- 500 g Mehl\n- 500 ml Milch\n- 1 Prise Salz\n\n**Zubereitung**\n'
                                                                               '1. Alle Zutaten verrühren.\n2. Den Teig 20 Minuten ruhen lassen.\n3. Dünn in einer heißen Pfanne ausbacken.\n\nWeitere Rezepte in diesem Buch: Berliner Pfannkuchen.\n\nQuellen:\n[1] Eierpfannkuchen'), 'a recipe with its list and its steps, and the names of the others: %r' % p.get('answer'))
    ok('More recipes' not in books._more([hit], hit, False) and plan('Rezept für Berliner Pfannkuchen')['answer'].split('\n\nQuellen')[0].endswith('Weitere Rezepte in diesem Buch: Eierpfannkuchen.'), 'the one that was asked for, and the other one by name')
    p = plan('Wie wechsle ich den Akku beim Testfon 12?')
    ok(p['answer'].startswith('**Testfon 12 Akku tauschen**\n\nMit dieser Anleitung') and '**Werkzeuge:** Spudger, Pinzette' in p['answer'] and '\n3. Erwärme die Unterkante 90 Sekunden lang (bzw. bis sie handwarm ist). Hebe das Display mit einem Saugheber an.\n4. Ziehe' in p['answer']
       and 'gekürzt' not in p['answer'] and 'seals' not in p['answer'] and p['answer'].endswith('/Testfon+12+Akku+tauschen/1') and p['origin'].endswith('without internet'), 'every step of the guide, and where it stands: ' + p['answer'])
    ok('Weitere Anleitungen' not in p['answer'], 'one phone was named: no other guide')
    p = plan('Wie wechsle ich den Akku beim Testfon?')
    ok(p['answer'].startswith('**Testfon 12') and re.search(r'\n\nWeitere Anleitungen in diesem Buch: Testfon 12 [^\n]{0,8}Akku tauschen\.\n\nQuellen:', p['answer']), 'no model was named: she names the other guide too: ' + p.get('answer', ''))
    import copy
    new = copy.copy(hit)
    new.title, new.parts = 'Testphone 12 Battery Replacement', [find.Part(i, chapter, kind, text, 0.0) for i, (chapter, kind, text) in enumerate((('', 'p', 'Somebody'), ('', 'p', 'Time Required: 1 - 2 hours'), ('', 'p', 'Difficulty: Moderate'), ('', 'p', 'Featured Guide'),
        ('Introduction', 'p', 'Go to step 1 ↓'), ('Introduction', 'p', 'Use this guide to replace the battery.'), ('What you need – Parts', 'l', 'Battery'), ('What you need – Tools', 'l', 'Spudger'), ('Step 1', 'l', 'Switch it off.'), ('Step 2', 'l', 'Open it.')))]
    class English:
        language = staticmethod(lambda: 'en')
    ok(books._guide_text(English, new) == '**Testphone 12 Battery Replacement**\n\nTime Required: 1 - 2 hours · Difficulty: Moderate\n\nUse this guide to replace the battery.\n\n**Tools:** Spudger\n\n**Parts:** Battery\n\n1. Switch it off.\n2. Open it.', 'the newest English guides: ' + books._guide_text(English, new))
    big = copy.copy(hit)
    big.parts = [copy.copy(p) for p in hit.parts]
    for part in big.parts:
        if part.chapter and books._STEP.match(part.chapter):
            part.text += ' Achte dabei auf das Kabel an der linken Seite des Rahmens.' * 5
    said = books._guide_text(one, big, 1300)
    ok('Lange Schritte sind hier gekürzt' in said and all('\n%d. ' % n in said for n in (1, 2, 3, 4)) and len(said) < 1300, 'too long for a message: every step stays, and she says that long ones are shorter: ' + said)
    said, less = books._guide_text(one, big, 700), books._guide_text(one, big, 600)
    ok('Es folgt noch ein Schritt. Tippe auf die Quelle' in said and '\n3. ' in said and '\n4. ' not in said and len(said) < 700 and re.search(r'Es folgen noch \d Schritte\.', less) and len(less) < 600, 'much too long: she says how many steps are missing: ' + said + less)
    far = copy.copy(big)
    far.parts = big.parts + [find.Part(1000 + i, 'Schritt %d' % (5 + i // 3), 'l', 'Löse die Schraube Nummer %d. ' % i + 'Lege sie an einen sicheren Ort und merke dir ihren Platz. ' * 4, 0.0) for i in range(600)]
    ok(14000 < len(books._guide_text(one, far)) <= 15000, 'never longer than the chat can keep: %d' % len(books._guide_text(one, far)))
    ok('gekürzt' not in books._guide_text(one, big) and books._guide_text(one, big).count('Achte dabei') >= 20, 'with enough room nothing is shortened')
    p = books.chat_plan(None, {'text': 'How do I replace the battery of the Testfon 12?', 'titles': 'Testfon 12 Akku tauschen'}, 'en')
    ok('synthesis_prompt' in p and 'Schritt 4: Ziehe die Klebestreifen' in p['synthesis_prompt'] and 'every step and every warning' in p['synthesis_prompt'], 'in another language the model translates the whole guide: %s' % p)
    p = plan('Wie viele Eier brauche ich für Pfannkuchen?')
    ok('synthesis_prompt' in p and '6 Eier' in p['synthesis_prompt'], 'a question about one thing gets an answer, not the whole recipe: %s' % p)
    rows = [{'title': 'T', 'url': 'https://x.example/a', 'text': 'Pfannkuchen ' + 'wort ' * 500, **more} for more in ({}, {'whole': True})]
    import native_research as research
    short, whole = (len(research.web_prompt('Pfannkuchen?', [r], 'de', way={'pages': 1, 'room': 3200})['prompt']) for r in rows)
    ok(whole > short + 1000, 'only a guide out of a book goes in whole: %d %d' % (short, whole))
    for q in ('Gib mir ein Rezept für Pfannkuchen', 'Hast du ein Rezept für Pizzateig?', 'Can you give me a recipe for banana bread?', 'recipe for banana bread', 'pancake recipe', 'Testfon 12 Akku tauschen', 'Zeig mir, wie man Pfannkuchen macht', 'Wie viel Mehl brauche ich für Pfannkuchen?'):
        ok(books.wanted(q), 'a question for a book: ' + q)
    # Short talk between two messages is no name of a thing. With real books "Go on" opened the board game Go.
    for q in ('Weiter', 'Bitte weiter', 'Go on', 'Mehr Details', 'Answer in English please', 'Antworte auf Deutsch', 'Sprache wechseln', 'Change the language', 'Das Rezept war lecker', 'Den Fehler reparieren', 'Bild tauschen', 'Repariere das Programm', 'Fehler im Programm',
              'Zeig den Code', 'Gute Arbeit', 'Good job', 'Wrong answer', 'New game', 'Die App startet nicht', 'Shorter please', 'Noch einmal', 'Next', 'Pfannkuchen waren gut'):
        ok(not books.wanted(q), 'short talk is not for a book: ' + q)
    for q in ('Photosynthese', 'Battle of Hastings', 'Cold War', 'Zweiter Weltkrieg', 'Gehirn', 'Wechselstrom', 'Holland', 'Los Angeles', 'Go slices', 'Erklärung der Menschenrechte', 'Right angle', 'Ancient women', 'Reifen wechseln', 'iPhone 12 Akku tauschen', 'Eiffelturm Höhe', 'Frankfurt am Main', 'Tamim bin Hamad Al Thani', 'Eier kochen', 'Krawatte binden', 'Nicht-alkoholische Fettleberhepatitis'):
        ok(books.wanted(q), 'the name of a thing: ' + q)
    ok(find.Question('What was the Cold War?').subject == ['Cold', 'War'] and find.Question('Cold War').spans[0] == 'Cold War' and 'Will' in find.Question('Who is Will Smith?').subject and find.Question('Was war der Kalte Krieg?').subject == ['Kalte', 'Krieg'], 'small words of one language are names in the other one')
    ok(plan('Schwarze Löcher') == {'wanted': True} and plan('Hallstatt')['wanted'] and 'synthesis_prompt' in plan('Hallstatt'), 'only a name: a page has to be called like it, and nobody thinks about it')
    for q in ('Danke für das Rezept', 'Vielen Dank für die Hilfe mit dem Akku', 'Mein Rezept für Pfannkuchen ist super.', 'Ich möchte mein Passwort wechseln', 'Lass uns das Thema wechseln', 'Schreib mir ein Rezept für Pfannkuchen'):
        ok(not books.wanted(q), 'no question for a book: ' + q)
    # medicine, and what a book about something else only mentions
    ok('zehn Minuten mit handwarmem Wasser' in text('Was hilft bei einer Verbrennung?') and 'T30' not in text('Was hilft bei einer Verbrennung?'), 'first aid without the numbers of the health service')
    ok(all(not look(q)['rows'] for q in ('Wann fiel die Berliner Mauer?', 'Wann wurde Einstein geboren?', 'Brauche ich ein Visum für Peru?', 'Wer schrieb Faust?', 'Wie heißt die Hauptstadt von Australien?')), 'a page that only mentions it is no answer')
    q = find.Question('Wie mache ich Pfannkuchen?')
    ok(q.subject == ['Pfannkuchen'] and q.about == ['Pfannkuchen'], '"ich" and "mache" are no words to look for: %s' % q.about)
    ok(find.Question('Was kann man in Köln ansehen?').german and find.Question('Darf man in Peru filmen?').subject == ['Peru', 'filmen'], 'a German question, and its first word is a verb: %s' % find.Question('Darf man in Peru filmen?').subject)
    ok('EXPLAIN' in find.Question('What does EXPLAIN do in SQLite?').subject and 'explain' not in [w.lower() for w in find.Question('Can you explain gravity?').subject], 'a word in capitals is a name')
    books._close()


def reading():
    section('The reading window: a list, a search, a page')
    folder = FOLDER / 'one'
    books._state['folder'] = str(folder)
    row = next(r for r in books.book_list(None) if r['language'] == 'de')
    ok(row['family'] == 'Wikipedia' and row['day'] == '2025-08-15' and row['search'] and row['pages'] > 25, 'the list of books: ' + str(row))
    titles = lambda q: [r['title'] for r in books.book_search(None, q)]
    ok(titles('eiffel')[0].startswith('Eiffel'), 'a title that begins like this')
    ok('Albert Einstein' in titles('einstein')[:2] and 'Albert Einstein' in titles('nobelpreis'), 'a redirect and a word in the text')
    ok(titles('') == [] and titles('zzzz qqqq') == [], 'nothing found')
    ok(titles('Wie hoch ist der Eiffelturm?')[0] == 'Eiffelturm', 'a whole question in the search field: ' + str(titles('Wie hoch ist der Eiffelturm?')))
    page = books.book_page(None, DE.name, 'Eiffelturm')
    ok(page['title'] == 'Eiffelturm' and page['whole'] and page['url'].endswith('/wiki/Eiffelturm') and page['blocks'][0][0] in 'fp' and ['h', 2, 'Aufbau'] in page['blocks'], 'a page in its parts')
    json.dumps(page)
    link = books.book_link(None, page['url'] + '#Aufbau')
    ok(link['path'] == 'Eiffelturm' and link['file'] == DE.name and link['chapter'] == 'Aufbau', 'the source of an answer leads back to the page in the book: ' + str(link))
    ok(all(books.book_link(None, u) == {} for u in ('', None, 'https://de.wikipedia.org/wiki/Nirgendwo_78', 'https://example.org/wiki/Eiffelturm', 'http://de.wikipedia.org/wiki/Eiffelturm', 'https://de.wikipedia.org/wiki/' + 'a' * 700)), 'an address no book has')
    for file, path, say in ((DE.name, 'Nirgendwo', 'This page is not in the book.'), ('../../etc/passwd', 'x', 'This book is not there any more.'), (DE.name, 'style.css', 'This page is not in the book.')):
        try:
            books.book_page(None, file, path)
            ok(False, say)
        except ValueError as e:
            ok(str(e) == say, say)
    books._close()


def chat():
    section('An answer in the chat: the parts of the book, her answer, the check, the source')
    import native_bridge as b
    pw = 'Books78-owner-test'
    folder = FOLDER / 'one'
    books._close()
    books._state['folder'] = ''            # as after a start of the app
    b.configure(FOLDER / 'app')

    def call(command, **d):
        return json.loads(b.dispatch(command, json.dumps(d)))
    ok(call('book_answer', text='Wie hoch ist der Eiffelturm?').get('error'), 'nothing before the owner has unlocked her')
    ok('error' not in call('create', password=pw, confirm=pw), 'a new installation')
    b.set_language('de')
    ok(call('book_answer', text='Wie hoch ist der Eiffelturm?') == {'wanted': False}, 'no book, no answer')
    b._core.put_setting('online', '0')
    ok('error' in call('ask', text='Suche nach dem Eiffelturm'), 'and a search still says that the web is off')
    ok(call('books_folder', folder=str(folder))['books'] >= 1 and 'error' in call('books_folder', folder='relative/x'), 'the app says where the books are')
    b._core.put_setting('online', '0')
    ok(not b._core.online_enabled(), 'she has no web access here: the books do not need it')
    ok(call('book_answer', text='Wie geht es dir?') == {'wanted': False}, 'small talk stays with her')
    ok(call('ask', text='Suche nach dem Eiffelturm').get('needs_model') and '330 m' in call('book_answer', text='Suche nach dem Eiffelturm')['synthesis_prompt'], 'without the web "look it up" goes to the book')
    ok('error' in call('ask', text='Suche im Internet nach dem Eiffelturm') and 'error' in call('ask', text='Google den Eiffelturm'), 'who names the web hears that it is off')
    ok('error' in call('ask', text='Suche nach dem Zwirbelmotor von Quarlingen'), 'and so does who looks for a thing that is in no book')
    r = call('book_answer', text='Wie hoch ist der Eiffelturm?')
    ok(r['wanted'] and '330 m' in r['synthesis_prompt'] and 'Wie hoch ist der Eiffelturm?' in r['synthesis_prompt'] and len(r['synthesis_prompt']) < 7000, 'the question with the parts of the book')
    ok(r['origin'] == 'GENESIS offline knowledge · Wikipedia, Stand August 2025 · 1 page · without internet', r['origin'])
    out = call('research_synthesis', text='Wie hoch ist der Eiffelturm?', topic=r['topic'], answer='Der Eiffelturm ist 330 Meter hoch [1].')
    ok('330 Meter hoch' in out['answer'] and 'https://de.wikipedia.org/wiki/Eiffelturm' in out['answer'] and out['cited'] == [1], 'her answer with its source: ' + str(out))
    ok(out['answer'].count('https://') == 1, 'one page of the book is named once: ' + out['answer'])
    kept = call('record_chat', text='Wie hoch ist der Eiffelturm?', answer=out['answer'], kind='tool', tool_origin=r['origin'], stopped=False, model='', runtime=None, problem='')
    ok('GENESIS offline knowledge · ' in kept['history'][-1]['origin'], 'the main window sees that the answer came from a book: ' + kept['history'][-1]['origin'])
    ok(call('book_answer', text='Wie schwer ist er?') == {'wanted': False} and call('book_answer', text='Welche Höhe hat dieser Turm?') == {'wanted': False}, 'a follow-up belongs to the talk')
    ok(any('330 Meter hoch' in json.dumps(m, ensure_ascii=False) for m in call('native_context', text='Wie schwer ist er?')['messages']), 'and her model sees what the book said before')
    call('record_chat', text='Hilf mir beim Lernen', answer='Gern. Welches Bauwerk nehmen wir?', kind='model', tool_origin='', stopped=False, model='test', runtime=None, problem='')
    ok(call('book_answer', text='Eiffelturm') == {'wanted': False}, 'the answer to her question is no order to look it up')
    call('new_chat', confirmed=True)
    ok('330 m' in call('book_answer', text='Eiffelturm')['synthesis_prompt'] and call('book_answer', text='Welche Höhe hat dieser Turm?') != {'wanted': False}, 'in a new chat there is no talk before it')
    r = call('book_answer', text='Wie hoch ist der Eiffelturm?')
    out = call('research_synthesis', text='Wie hoch ist der Eiffelturm?', topic=r['topic'], answer='Der Eiffelturm ist 512 Meter hoch [1].')
    ok('512' not in out.get('answer', '') and (out.get('again') or out.get('nothing')), 'a figure that stands nowhere never reaches the owner: ' + str(out)[:200])
    r = call('book_answer', text='Wie hoch ist der Eiffelturm?')
    ok(call('research_synthesis', text='Wie hoch ist der Eiffelturm?', topic=r['topic'], answer='Die Seiten beantworten die Frage nicht.') == {'nothing': True}, 'when the book does not say it, the app goes on without the book')
    # In a talk a page that only may fit is not used. A manual whose language the question names is clear.
    real, one = books.look_up, 'Wie hoch ist der Eiffelturm?'
    whole = real(None, one, 'de')
    try:
        for points, manual, used in ((3.9, False, False), (4.3, False, True), (3.5, True, True)):
            books.look_up = lambda *a, **k: {**whole, 'points': points, 'manual': manual}
            ok(('synthesis_prompt' in books.chat_plan(None, {'text': one}, 'de', [{'answer': 'Gern geschehen.'}])) == used, 'in a talk, %.1f points, manual %s: page used %s' % (points, manual, used))
            ok('synthesis_prompt' in books.chat_plan(None, {'text': one}, 'de'), 'as a first message the page is used')
    finally:
        books.look_up = real
    # What the real language model wrote when a page did not fit: long answers that only say so. They must not stand in the chat.
    more = ' The pages discuss other things in detail, for example how a word is used and where it comes from.' * 6
    r = call('book_answer', text='Wie hoch ist der Eiffelturm?')
    ok(call('research_synthesis', text='Wie hoch ist der Eiffelturm?', topic=r['topic'], answer='The question "How high is it?" is not directly addressed in the provided pages.' + more) == {'nothing': True}, 'a long answer that only says that the pages do not tell it is no answer')
    for said in ('The question "Where should the lubrication be placed?" is not directly addressed in the provided pages.', 'There is no direct mention of "Transactional interpretations" in the provided pages.',
                 'The question asks how to rotate using a transformation matrix, but the provided pages do not address this topic.', "The question asks how strong Turkey's military is. The provided pages do not directly answer this question.",
                 'The `backward()` function is not explicitly mentioned in the provided pages. The closest related concept is the `elapsed()` method.', 'There are no items listed in the provided pages that are duplicates.',
                 'The question asks what is "stable" in the context of "stable diffusion." However, based on the provided pages, there is no direct reference to "stable diffusion".', 'The question "Motion Matching" does not directly relate to any of the provided pages.',
                 'The question asks "Who is the one on IMDb?" but does not specify which person or context is being referred to.', 'Die Frage „Wie viele Äpfel hattest eingeplant?“ kann nicht aus den angegebenen Webseiten beantwortet werden.',
                 'Die Frage nach der Bevölkerungszahl von Island wird in den angegebenen Webseiten nicht direkt beantwortet.', 'Die angegebenen Seiten enthalten keine Informationen über den Preis.', 'Keine der Seiten nennt das Gewicht.'):
        ok(books.says_nothing(said + more), 'she only says that the pages do not tell it: ' + said[:80])
    for said in ("The moon's distance from Earth is approximately 384,399 km [1]. This is also referred to as the semi-major axis of its orbit.", 'The question asks how big gorillas can get. According to the provided information, males weigh up to 195 kg [1].',
                 'LLM [1] refers to a type of artificial intelligence that can understand and generate human language.', 'The direct answer is: The opera *Carmen* was composed by Georges Bizet [1].', 'The Garalley dam is 61 metres high [5]. It does not produce power in winter [5].',
                 'No, whales are not fish [1]. They are mammals and breathe air [1].', 'There is no cure for the common cold [2]. Rest and drinks help [2].', 'Der Eiffelturm ist ein 330 Meter hoher Eisenfachwerkturm in Paris [1].', 'Nein, Pilze sind keine Pflanzen [1]. Sie bilden ein eigenes Reich [1].',
                 'Es gibt keinen Beweis für Leben auf dem Mars [1]. Die Suche läuft seit 1976 [1].', 'Page [2] states that the bridge is not open to cars. It is 436 metres long [2].', 'Die Quelle der Donau liegt im Schwarzwald [1]. Sie mündet nicht in die Nordsee [1].'):
        ok(not books.says_nothing(said + more), 'she tells what the pages say: ' + said[:80])
    ok(call('book_answer', text='Wer erfand den Zwirbelmotor?') == {'wanted': True}, 'an unknown thing: no page, and she is not asked for titles')
    r = call('book_answer', text='Welches Tier hat schwarze Streifen und gehört zu den Pferden?')
    if 'titles_prompt' in r:
        again = call('book_answer', text='Welches Tier hat schwarze Streifen und gehört zu den Pferden?', titles='Zebra\nPferd')
        ok('titles_prompt' not in again, 'the titles are asked for once')
    b.set_language('en')
    r = call('book_answer', text='Was ist höher, der Eiffelturm oder der Kölner Dom?')
    ok('330 m' in r['synthesis_prompt'] and '157' in r['synthesis_prompt'], 'both pages of a comparison in one prompt')
    ok(call('book_page', file='x.zim', path='y')['error'] == 'This book is not there any more.', 'an error in English')
    b.set_language('de')
    ok(call('book_page', file='x.zim', path='y')['error'] == 'Dieses Buch ist nicht mehr da.', 'and in German')
    ok(call('book_search', query='eiffel')['pages'][0]['title'].startswith('Eiffel') and call('books_list')['books'] and call('books_close') == {'closed': True}, 'the reading window through the bridge')
    return b, call


def work():
    section('Her own work reads the books first: she studies without a network')
    import native_work as W, native_research as R, native_evidence
    b, call = chat() if 'native_bridge' not in sys.modules else (sys.modules['native_bridge'], None)
    core = b._core
    call = lambda command, **d: json.loads(b.dispatch(command, json.dumps(d)))
    call('books_folder', folder=str(FOLDER / 'one'))
    rows, points = books.work_rows(core, ['Eiffelturm Höhe', 'Eiffelturm Geschichte'])
    ok(points >= books.CLEAR and len(rows) == 1 and rows[0]['kind'] == 'Offline page' and '330 m' in rows[0]['text'] and 'Sendemast' in rows[0]['text'] and '#' not in rows[0]['url'], 'the parts of one page come together: ' + str([(r['title'], len(r['text'])) for r in rows]))
    core.put_setting('self_study', '1')
    core.put_setting('online', '0')
    R.goal_save(core, ['Wie hoch ist der Eiffelturm und wann wurde er gebaut?', 'Wer erfand den Zwirbelmotor von Knorzelheim?'])
    can = {'can': {'ask': True, 'web': False, 'run': False}}
    step = W.next_step(core, can, now=2000000000, model='test')
    seen = []
    for n in range(12):
        seen.append(step['op'])
        if step['op'] != 'ask':
            break
        prompt = step['prompt']
        text = 'Eiffelturm Höhe Bauzeit\nEiffelturm Geschichte' if '330' not in prompt else 'Der Eiffelturm ist 330 Meter hoch [1]. Er wurde von 1887 bis 1889 gebaut [1].\nAnswered: yes'
        W.result(core, {'id': step['id'], 'text': text, 'millis': 10, 'tokens': 5}, now=2000000000 + n, model='test')
        if R.report_list(core, 5):
            break
        step = W.next_step(core, can, now=2000000001 + n, model='test')
    report = R.report_list(core, 5)
    ok(report and 'web' not in seen, 'a report from the book, and no step asked for the web: ' + str(seen))
    whole = core.note_by_id(report[0]['id'])['text'] if hasattr(core, 'note_by_id') else str(report[0])
    ok('Eiffelturm' in whole, 'and it is about the goal')
    x = W.Work(core, 2000000050, can['can'], 'test')
    left = [g['goal'] for g in R.goal_list(core) if g['state'] == 'open']
    ok(left == ['Wer erfand den Zwirbelmotor von Knorzelheim?'] and not x.s['parked'] and W._studies(x) == [], 'a goal that no book can answer waits: it is not started, not put aside half done and not lost: ' + str((left, x.s['parked'])))
    core.put_setting('online', '1')
    x = W.Work(core, 2000000060, {'ask': True, 'web': True, 'run': False}, 'test')
    ok([o['key'] for o in W._studies(x)][:1] == ['goal:2'], 'with a network it is offered again')
    x.s['job'] = j = {'n': 9, 'kind': 'goal', 'key': 'goal:2', 'stage': 'read', 'step': 0, 't': 0, 'ms': 0, 'tokens': 0, 'tries': 0, 'p': .6, 'en': '', 'de': '', 'd': {'id': 2, 'goal': 'Wer erfand den Zwirbelmotor?', 'queries': ['Zwirbelmotor Erfinder'], 'for': 'owner'}}
    step = W.study_read(x, j)
    ok(step['op'] == 'web' and step['queries'] == ['Zwirbelmotor Erfinder'], 'what the books do not have she looks up in the web')
    core.put_setting('online', '0')
    x = W.Work(core, 2000000100, can['can'], 'test')
    x.s['job'] = j = {'n': 1, 'kind': 'reply', 'key': 'reply', 'stage': 'think', 'step': 0, 't': 0, 'ms': 0, 'tokens': 0, 'tries': 0, 'p': .6, 'en': '', 'de': '', 'd': {'text': 'Wie schwer ist der Eiffelturm?', 'id': 0, 'tool': {}}}
    ok(W.reply_think(x, j) is None and j['stage'] == 'write' and '10.100 Tonnen' in W.reply_write(x, j)['prompt'], 'an answer in a notice comes from the book as well')
    W.reply_written(x, j, {'text': 'Die Seiten nennen das nicht.'})
    ok(j['stage'] == 'think' and 'rows' not in j['d'], 'when the book does not say it she answers as before')
    call('books_folder', folder=str(FOLDER / 'none'))
    ok(W._studies(W.Work(core, 2000000200, can['can'], 'test')) == [], 'without a book and without a network she does not study')
    call('books_folder', folder='')


APFEL = '''<html><head><title>Apfel</title></head><body><h1>Apfel</h1><section><h2 id="Apfel_(Deutsch)">Apfel (<a href="Deutsch">Deutsch</a>)</h2><section><h3>Substantiv, <em title="Genus: Maskulinum">m</em></h3>
<table class="wikitable float-right inflection-table" style="float:right"><tbody><tr><th></th><th>Singular</th><th>Plural</th></tr><tr><td>Nominativ</td><td>der Apfel</td><td>die Äpfel</td></tr><tr><td>Genitiv</td><td>des Apfels</td><td>der Äpfel</td></tr></tbody></table>
<p>Worttrennung:</p><dl><dd>Ap·fel, <i>Plural:</i> Äp·fel</dd></dl><p>Bedeutungen:</p><dl><dd>[1] <i>Botanik:</i> essbare Frucht des Apfelbaums</dd><dd>[2] <i>kurz für:</i> Apfelbaum</dd></dl>
<p>Herkunft:</p><dl><dd>mittelhochdeutsch <i>apfel</i>, althochdeutsch <i>apful</i></dd></dl><p>Beispiele:</p><dl><dd>[1] Der <i>Apfel</i> fällt nicht weit vom Stamm.</dd></dl>
<section><h4 id="Übersetzungen">Übersetzungen</h4><div class="NavFrame"><div class="NavHead">[1] Frucht</div><div class="NavContent"><table><tbody><tr><td><ul><li>Dänisch: [1] <a>æble</a> <sup><a>(da)</a></sup></li>
<li>Englisch: [1] <a>apple</a> <sup><a>(en)</a></sup>; [2] <a>apple tree</a> <sup><a>(en)</a></sup></li><li>Niederländisch: [1] <a>appel</a> <sup><a>(nl)</a></sup></li></ul></td></tr></tbody></table></div></div></section></section></section></body></html>'''
HOUSE = '''<html><head><title>house</title></head><body><h1>house</h1><section><h2>English</h2><section><h3>Etymology 1</h3><p>From Old English <i>hūs</i> (“dwelling”).</p><section><h4>Noun</h4><p><b>house</b> (<i>plural</i> <b>houses</b>)</p>
<ol><li>A structure serving as an abode of human beings.<dl><dd><span>Synonyms:</span> dwelling, home</dd></dl><ul><li><b>1909</b>, somebody wrote a line</li></ul></li><li>A dynasty.</li></ol>
<section><h5>Translations</h5><div class="NavFrame"><div class="NavHead">human abode</div><div class="NavContent"><table class="translations"><tbody><tr><td><ul><li>Chinese:<dl><dd>Cantonese: 屋 (uk¹)</dd><dd>Mandarin: 房子 (zh) (fángzi)</dd></dl></li><li>French: maison (fr) f</li></ul></td>
<td><ul><li>German: Haus (de) n<dl><dd>Alemannic German: Huus n</dd></dl></li><li>Serbo-Croatian:<dl><dd>Roman: kuća (sh) f</dd></dl></li></ul></td></tr></tbody></table></div></div>
<div class="NavFrame"><div class="NavHead">Translations to be checked</div><div class="NavContent"><table class="translations"><tbody><tr><td><ul><li>Italian: (please verify) domo (it)</li></ul></td></tr></tbody></table></div></div></section></section></section></section>
<section><h2>Danish</h2><section><h3>Noun</h3><p><b>house</b> c</p><ol><li>house music</li></ol></section></section></body></html>'''


def talk():
    section('A message that goes on with the talk stays with her model: a book knows nothing about the talk')
    import native_bookturn as turn
    for text in ('How much does it cost?', 'Is there a game about it?', 'How do I fix this?', 'What does that mean?', 'Is that a real number?', 'Why is that?', 'Any other recommendations?', 'What other alternatives are there?', 'How can I be more specific?',
                 'Give me a shortened version', 'Will this work on Windows?', 'How often do they occur?', 'What about gold?', 'And in Germany?', 'ok but in summer?', 'Which one is better?', 'What is its capital?', "What's the capital?", 'Can it be used to cook?',
                 'Is it bigger than Earth?', 'When did he die?', 'Who was his wife?', 'What happens when it freezes?', 'When did Einstein publish it?', 'Are you sure?', 'What more riches are there?', 'Do the same thing in red', 'What port does this run on?', "What's that in metres?", '2nd?', 'Is it similar for cats?', 'What are some basic examples?', 'How big is it in size?', 'What is it in metres?', 'Great, what about red wines?', 'Danke, wie sieht es im Winter aus?', 'Was besagt dieses Modell?', 'What does this word mean?', 'How Much Does It Cost?', 'How much more water is needed?',
                 'Und im Winter?', 'Was kostet das?', 'Wie funktioniert das genau?', 'Was ist mit Kindern?', 'Wie sieht es mit Hunden aus?', 'Und wie alt wurde er?', 'Was kann man damit machen?', 'Welche Nachteile gibt es?', 'Welche Symptome gibt es?',
                 'Wie lange hält so etwas?', 'Ist es gefährlich?', 'Wer hat das erfunden?', 'Warum ist das so?', 'Was davon ist nicht vegan?', 'Wo findet man sie?', 'Gibt es noch andere Möglichkeiten?', 'Wie heißt seine Frau?', 'Wie ist die Hauptstadt?', 'Wirklich?'):
        ok(turn.goes_on(text), 'needs what was said before: ' + text)
    for text in ('How long does it take to learn German?', 'Is it true that cats have nine lives?', 'Is it safe to eat raw eggs?', 'What does it mean when a cat purrs?', 'Why do cats purr when they sleep?', 'What is Bitcoin and how do I buy it?',
                 'Does Facebook spy on its users?', 'How do humans get the energy out of the food they eat?', 'What was there before the Big Bang?', 'Who was Napoleon and when did he die?', 'Does it snow in Egypt?', 'And what is the capital of France?',
                 'How many planets are there?', 'Which other planets have rings?', 'What happened in 1989?', 'How many days is it until Christmas?', 'How does Open Assistant work?', 'What language is this? "Bonne journée à vous"', 'What is the smallest galaxy in this universe?',
                 'Wie lange dauert es ein Ei zu kochen?', 'Ist es gefährlich, Pilze zu sammeln?', 'Wie viele Planeten gibt es?', 'Was ist das größte Land der Welt?', 'Warum ist der Himmel blau?', 'Und wie hoch ist der Eiffelturm?',
                 'Warum schnurren Katzen, wenn sie schlafen?', 'Wer war Napoleon und wann starb er?', 'Wann wurde das Rad erfunden?', 'Wo liegt das Tote Meer?', 'Stimmt es, dass Katzen immer auf den Füßen landen?', 'Was passierte 1989?'):
        ok(not turn.goes_on(text), 'names its own thing: ' + text)
    # A thing with "the" that she named herself in her last answer belongs to the talk. What a thing is, and the one sun, stand in a book.
    story = 'The old captain hides a map under the floor. A warning is written on it: nobody may touch the treasure. In the inn there is a menu with three dishes. The moon shines, and the law of gravity holds.'
    for text in ('Where is the map?', 'Explain the warning.', "What's on the menu?", 'Who hid the treasure?', 'Why does the captain hide the map?'):
        ok(turn.about(text, story) and not turn.about(text, 'Paris is the capital of France.'), 'about a thing of her answer: ' + text)
    import native_bookwords as dictionary
    ok(not any(dictionary.asked(t) for t in ('Was besagt dieses Modell?', 'What does this word mean?', 'What does that symbol mean?')) and all(dictionary.asked(t) for t in ('Was bedeutet Empathie?', 'What does "that" mean?', 'What does the word this mean?')), 'a word that points back is no word for the dictionary')
    for text in ('How big is the moon?', 'What is the law of gravity?', 'Who invented the telephone?', 'Why do cats purr?', 'How far is the moon from the captain?', 'What is a map?'):
        ok(not turn.about(text, story), 'not only about a thing of her answer: ' + text)
    ok(turn.about('Wie alt wurde der Kaiser?', 'Im Jahr 1871 wurde Wilhelm I. Kaiser.') and not turn.about('Was ist die Kettenregel?', 'Dafür gibt es die Kettenregel.') and not turn.about('Wie heiß ist die Sonne?', 'Die Sonne ist ein Stern.'), 'the same in German')
    # A word is no form of an everyday word because it only looks like one: heart – hear, linen – line, Sachsen – Sache, Ratten – Rat.
    for text in ('How does the heart work?', 'What is a heart?', 'How do hearts beat?', 'What is a latte?', 'What is linen?', 'What are runes?', 'What is a rat?', 'What is a newt?', 'What is iron?', 'What is the sun?', 'How do planes fly?', 'What is an adder?', 'Why do leaves fall?',
                 'Wo liegt Sachsen?', 'Was ist Fasten?', 'Was ist ein Bauer?', 'Was fressen Ratten?', 'Wie alt werden Ratten?', 'Was sind Seen?', 'Was ist Mate?', 'Wer sind die Finnen?', 'Was ist ein Sender?', 'Was ist Kunst?', 'Wie entsteht Regen?', 'Was ist der Mond?'):
        ok(not turn.goes_on(text) and books.wanted(text), 'a question of its own, also in a talk: ' + text)
    ok(turn.answers('Python', 'Sure. Which language would you like to use?') and not turn.answers('Python', 'Here is the list.') and not turn.answers('What is Python?', 'Which language?'), 'the answer to a question of hers')
    ok(turn.called('Black holes', {'Black hole'}) and turn.called('Battle of Hastings', {'Battle of Hastings'}) and turn.called('Der Eiffelturm', {'Eiffelturm'}) and turn.called('Hauptstadt von Australien', {'Australien'})
       and turn.called('Köln Sehenswürdigkeiten', {'Cologne', 'Köln'}) and turn.called('Population of Iceland', {'Iceland'}) and turn.called('Paris', {'Paris (Texas)'}), 'a page that is called like the message')
    ok(not any(turn.called(a, {n}) for a, n in (('Save it', 'Save It'), ('Louder', 'Louder Than Live'), ('Interesting', 'Interest'), ('Weiter', 'Weiten'), ('Lustig', 'Robert Lustig'), ('Option B', 'Option (finance)'), ('Cancel that', 'Cancelling out'),
       ('Timer 5 Minuten', 'Timer'), ('Second one', 'Second'), ('Ein Bild von einem Hund', 'Hund'), ('Testing', 'Test'), ('Ok thanks', 'OK'))), 'and pages that only sound like it')


def words():
    section('Questions about a word: the dictionary says it itself')
    import native_bookwords as bookwords
    for text, word, what, tongue, sure in (
            ('Was heißt Apfel auf Englisch?', 'Apfel', 'tongue', 'en', True), ('Wie sagt man „guten Appetit“ auf Italienisch?', 'guten Appetit', 'tongue', 'it', True), ('Übersetze Haus ins Französische', 'Haus', 'tongue', 'fr', True),
            ('Was ist das englische Wort für Baum?', 'Baum', 'tongue', 'en', True), ('Apfel auf Spanisch', 'Apfel', 'tongue', 'es', False), ('How do you say tree in German?', 'tree', 'tongue', 'de', True), ("What's the French word for bread?", 'bread', 'tongue', 'fr', True),
            ('Was bedeutet obsolet?', 'obsolet', 'meaning', '', False), ('Was bedeutet das Wort redundant?', 'redundant', 'meaning', '', False), ('What does ubiquitous mean?', 'ubiquitous', 'meaning', '', False), ('Plural von Globus', 'Globus', 'forms', '', True),
            ('der, die oder das Butter?', 'Butter', 'forms', '', True), ('What is the past tense of swim?', 'swim', 'forms', '', True), ('Synonyme für schnell', 'schnell', 'like', '', True), ('another word for quick', 'quick', 'like', '', True), ('Was ist das Gegenteil von mutig?', 'mutig', 'opposite', '', True),
            ('Wie steigert man gut?', 'gut', 'forms', '', False), ('Wie konjugiert man schwimmen?', 'schwimmen', 'forms', '', False), ('Partizip II von gehen', 'gehen', 'forms', '', True), ('Konjugation von sein', 'sein', 'forms', '', True),
            ('Was bedeutet die Abkürzung usw.?', 'usw', 'meaning', '', False), ('Silbentrennung von Schifffahrt', 'Schifffahrt', 'forms', '', False), ('Wie trennt man das Wort Zucker?', 'Zucker', 'forms', '', True), ('Wie schreibt man das Wort Rhythmus?', 'Rhythmus', 'forms', '', True),
            ('How do you spell the word rhythm?', 'rhythm', 'forms', '', True), ('Was ist das Präteritum von laufen?', 'laufen', 'forms', '', True), ('Woher kommt das Wort Kaffee?', 'Kaffee', 'origin', '', True), ('etymology of salary', 'salary', 'origin', '', True), ('definition of house', 'house', 'meaning', '', False), ('Bedeutung des Wortes Muße', 'Muße', 'meaning', '', False), ('plural of mouse', 'mouse', 'forms', '', True)):
        a = bookwords.asked(text)
        ok(a and (a.word, a.what, a.tongue, a.sure) == (word, what, tongue, sure), text + ' ' + str(a and (a.word, a.what, a.tongue, a.sure)))
    for text in ('Wie trennt man Müll?', 'Wie trennt man sich richtig?', 'Wie steigert man die Ausdauer?', 'Wie steigert man Umsatz und Gewinn?', 'Wie wird Müll getrennt?', 'Wie schreibt man eine Bewerbung?', 'Wie beugt man Rückenschmerzen vor?', 'How do I decline an invitation?', 'Wie sagt man das auf Englisch?', 'Antworte mir auf Englisch', 'Please answer in German', 'Sag das nochmal auf Deutsch',
                 'Was heißt das?', 'What does it mean?', 'Wie hoch ist der Eiffelturm?', 'Was ist Photosynthese?', 'Wie heißt du?', 'Übersetze mir diesen langen Satz, den ich gleich schreibe, bitte ins Englische', 'Was bedeutet das alles für mich und meine Familie in Zukunft?', 'Woher kommst du?'):
        ok(bookwords.asked(text) is None, 'no question about a word: ' + text)
    ok(bookwords.asked('Woher kommt das Wort Kaffee?').german and bookwords.asked('Was ist das Präteritum von laufen?').only.search('Verb') and not bookwords.asked('Was ist das Präteritum von laufen?').only.search('Substantiv, n')
       and bookwords.asked('Was ist die Steigerung von hoch?').only.search('Adverb') and not bookwords.asked('Was ist die Steigerung von hoch?').only.search('Verb') and bookwords.asked('der, die oder das Laptop?').only.search('Substantiv'), 'the kind of word that can have these forms')
    folder = FOLDER / 'words'
    folder.mkdir()
    # A verb: its table stands under the name of the kind of word, like in the real book.
    run = '<html><body><h1>laufen</h1><section><h2>laufen (<a>Deutsch</a>)</h2><section><h3>Verb</h3><table class="wikitable inflection-table"><tbody><tr><th></th><th>Person</th><th colspan="3">Wortform</th></tr>' + ''.join(
        '<tr>' + ''.join('<%s>%s</%s>' % (c[0], c[1:], c[0]) for c in line) + '</tr>' for line in (('hPräsens', 'dich', 'dlaufe'), ('ddu', 'dläufst'), ('der, sie, es', 'dläuft'), ('hPräteritum', 'dich', 'dlief'), ('hImperativ', 'dSingular', 'dlauf!'), ('dPlural', 'dlauft!'), ('hPerfekt', 'hPartizip II', 'hHilfsverb'),
                                                                                                                   ('dgelaufen', 'dsein, haben'), ('hAlle weiteren Formen: Flexion:laufen',))).replace('<h>', '<th>').replace('</h>', '</th>').replace('<d>', '<td>').replace('</d>', '</td>') + (
        '</tbody></table><p>Dieser Eintrag oder Abschnitt bedarf einer Überarbeitung. Hilf bitte mit, ihn zu verbessern.</p><p>Worttrennung:</p><dl><dd>lau·fen, Präteritum: lief, Partizip II: ge·lau·fen</dd></dl><p>Bedeutungen:</p><dl><dd>[1] sich schnell zu Fuß bewegen (wie ein Läufer[1])</dd></dl></section></section></body></html>')
    noun = '<html><body><h1>Laufen</h1><section><h2>Laufen (<a>Deutsch</a>)</h2><section><h3>Substantiv, n</h3><p>Worttrennung:</p><dl><dd>Lau·fen, kein Plural</dd></dl><p>Bedeutungen:</p><dl><dd>[1] der Vorgang</dd></dl></section></section></body></html>'
    short = '<html><body><h1>usw.</h1><section><h2>usw. (<a>Deutsch</a>)</h2><section><h3>Abkürzung</h3><p>Bedeutungen:</p><dl><dd>[1] und so weiter</dd></dl></section></section></body></html>'
    write(folder / 'wiktionary_de_all.zim', [('C', 'Apfel', 'Apfel', APFEL, None), ('C', 'Laufen', 'Laufen', noun, None), ('C', 'laufen', 'laufen', run, None), ('C', 'usw.', 'usw.', short, None)], notes={'Title': 'Wiktionary', 'Language': 'deu', 'Date': '2026-05-10', 'Name': 'wiktionary_de_all'})
    write(folder / 'wiktionary_en_all.zim', [('C', 'house', 'house', HOUSE, None)], notes={'Title': 'Wiktionary', 'Language': 'eng', 'Date': '2026-05-10', 'Name': 'wiktionary_en_all'})

    class Core(dict):
        setting, put_setting = dict.get, dict.__setitem__
    core = Core()
    books.run(core, 'books_folder', {'folder': str(folder)})
    say = lambda text, language='de': books.chat_plan(core, {'text': text}, language)
    a = say('Was heißt Apfel auf Englisch?')
    ok('**apple** – Botanik: essbare Frucht des Apfelbaums' in a['answer'] and '**apple tree** – kurz für: Apfelbaum' in a['answer'] and 'æble' not in a['answer'] and 'synthesis_prompt' not in a, 'the translation with its meaning, without the model')
    ok(a['answer'].endswith('Quellen:\n[1] Apfel (Wiktionary offline, Mai 2026)\nhttps://de.wiktionary.org/wiki/Apfel') and a['origin'].startswith('GENESIS offline knowledge · Wiktionary, Stand Mai 2026'), 'source and state of the book')
    ok('Singular: der Apfel, Plural: die Äpfel' in say('der, die oder das Apfel?')['answer'], 'article and plural')
    ok('1. Botanik: essbare Frucht des Apfelbaums\n2. kurz für: Apfelbaum' in say('Was bedeutet Apfel?')['answer'], 'the meanings')
    a = say('Was ist das Präteritum von laufen?')['answer']
    ok(a.startswith('**laufen** · Formen\n*Verb*\n• Präsens: ich laufe, du läufst, er/sie/es läuft\n• Präteritum: ich lief\n• Imperativ: lauf! (Singular), lauft! (Plural)\n• Partizip II: gelaufen (mit sein oder haben)\n• lau·fen, '), 'the verb and not the noun, its table in short lines: ' + a)
    a = say('Was bedeutet laufen?')['answer']
    ok('sich schnell zu Fuß bewegen (wie ein Läufer)' in a and 'Person' not in a and 'Überarbeitung' not in a, 'the table and the notes of the writers are no meaning: ' + a)
    ok('1. und so weiter' in say('Was bedeutet die Abkürzung usw.?')['answer'] or 'und so weiter' in say('Was bedeutet die Abkürzung usw.?')['answer'], 'an abbreviation with its dot')
    ok(say('Wie trennt man das Wort Apfel?')['answer'].startswith('**Apfel** · Formen\n*Substantiv, m*\nAp·fel, Plural: Äp·fel'), 'only the syllables')
    ok(books.look_up(core, 'Wie schreibt man eine Bewerbung über einen Apfel?')['rows'] == [], 'a dictionary does not answer other questions')
    ok('althochdeutsch apful' in say('Woher kommt das Wort Apfel?')['answer'] and '· Herkunft' in say('Woher kommt das Wort Apfel?')['answer'] and 'fällt nicht weit' not in say('Woher kommt das Wort Apfel?')['answer'], 'where the word comes from')
    a = say('What is the German word for house?', 'en')['answer']
    ok('**Haus n** – human abode' in a and 'Huus' not in a and '*Noun*' in a, 'from the English dictionary, without dialects')
    ok('房子' in say('house in Chinese', 'en')['answer'] and '屋' not in say('house in Chinese', 'en')['answer'] and 'kuća' in say('Was heißt house auf Kroatisch?')['answer'], 'languages that stand below another name')
    ok(say('house in Italian', 'en') == {'wanted': True} or 'domo' not in str(say('house in Italian', 'en')), 'what the dictionary itself does not trust is left out')
    ok('dwelling, home' in say('synonyms for house', 'en')['answer'] and '1909' not in say('What does house mean?', 'en')['answer'] and 'house music' not in say('What does house mean?', 'en')['answer'], 'words like it, without examples and without other languages')
    ok('house (plural houses)' in say('plural of house', 'en')['answer'], 'the plural')
    ok(say('Was heißt Regenschirm auf Englisch?') == {'wanted': True}, 'a word that is not in the dictionary: she answers as before')
    row = books.look_up(core, 'Was heißt Apfel auf Englisch?')['rows'][0]
    ok(row['text'].startswith('Das Wort „Apfel“, auf Englisch: Substantiv, m: apple – Botanik') and row['url'].startswith('https://de.wiktionary.org/') and row['kind'] == 'Offline page', 'her own work gets it as a row')
    books.run(core, 'books_folder', {'folder': ''})
    books._state['folder'] = ''


def app():
    section('What the app needs for it')
    gradle = (ROOT / 'app/build.gradle').read_text(encoding='utf-8')
    ok("install 'zstandard==0.15.2'" in gradle, 'the package that unpacks zstd is part of the app')
    source = (ROOT / 'app/src/main/python/native_zim.py').read_text(encoding='utf-8')
    ok('import zstandard' in source and 'lzma' in source, 'both ways of packing')
    import native_books, native_bridge
    ok(set(native_bridge._BOOKS) == set(native_books.COMMANDS), 'every command of the books is reachable: ' + str(set(native_books.COMMANDS) ^ set(native_bridge._BOOKS)))


if __name__ == '__main__':
    parts = (reader, broken, index, text, wanted, questions, kinds, talk, words, reading, chat, work, app)
    chosen = sys.argv[1:]
    for part in parts:
        if not chosen or part.__name__ in chosen:
            if part in (reading, chat, work) and not (FOLDER / 'one').exists():
                (FOLDER / 'one').mkdir()
                (FOLDER / 'one' / DE.name).write_bytes(DE.read_bytes())
            part()
    print(passed, 'checks of the offline books passed' + ('' if zstandard else ' (without zstandard: no zstd book)'))
    sys.stdout.flush()
    shutil.rmtree(FOLDER, ignore_errors=True)
    os._exit(0)                         # the timer that closes books must not hold the test
