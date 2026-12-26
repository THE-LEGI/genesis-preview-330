"""Update 78: her shelf - programs that are proven to work, so that she never has to solve the same thing twice.

It holds the starter programs of the app and everything she proves herself: programs whose every test passed, best with examples
of the owner or with hidden tests of her practice. A program is used as it is only when the task is the same one; when it is close,
it stands beside her new try as an example. Merely similar programs do more harm than good, so the bar is high.
"""
import json
import re
import time

TABLE = 'shelf78'
KEEP = 400                    # of her own; the ones that failed most or were never needed go first
SAME = 0.999                  # the same task
NEAR = 0.72                   # close enough to be a good example

# Words that mean the same for a task, English and German. The first one of a line stands for all.
_GROUPS = [line.split() for line in '''
count amount counter anzahl zähle zählen zaehlen wieviele
frequency häufigkeit häufigkeiten
word words wort wörter worte wörtern
letter letters buchstabe buchstaben
character characters char chars zeichen
vowel vowels vokal vokale vokalen selbstlaute
line lines zeile zeilen row rows
reverse reversed backwards backward umdrehen umkehren rückwärts umgekehrt
remove delete strip drop entferne entfernen lösche löschen streiche
duplicate duplicates repeated doppelt doppelte doppelten twice
sort sorted order sortiere sortieren sortiert ordne ordnen geordnet
alphabetical alphabetically alphabet alphabetisch
length länge textlänge
long longer lang länger
short shorter kurz kürzer
longest längste längstes längsten
shortest kürzeste kürzestes kürzesten
frequent häufigstes häufigste häufigsten often oft
shorten cut truncate kürzen kürze abschneiden
wrap break umbrechen umbruch
sum add total addiere addieren summe zusammenzählen zusammenrechnen summiere
average mean durchschnitt mittelwert durchschnittlich
median zentralwert
largest maximum biggest highest greatest größte größten höchste max
smallest minimum lowest kleinste kleinsten niedrigste min
prime primes primzahl primzahlen
factor factors faktor faktoren primfaktoren factorise factorize
divisor divisors teiler
common gemeinsamer gemeinsame gemeinsames
multiple vielfaches
factorial fakultät
fibonacci
roman römische römisch römischer
binary binär binärzahl dual
hexadecimal hex hexadezimal
decimal dezimal dezimalzahl
digit digits ziffer ziffern
punctuation satzzeichen signs sonderzeichen special
space spaces blank blanks leerzeichen whitespace
upper capital capitals uppercase großbuchstaben groß
lower lowercase small kleinbuchstaben klein
title headline überschrift
first anfang beginning erste ersten erster
last letzte letzten letzter end ende
every each jede jeder jedes jeden
extract collect list herausholen auflisten sammle
email mail mails e-mail emails
link links url urls address addresses adresse adressen
percent percentage prozent prozentsatz
discount rabatt nachlass
price preis cost kosten
interest zinsen zins zinseszins compound
loan credit kredit darlehen
rate installment monatsrate
month monthly monatlich monatliche
tip trinkgeld
split share teilen aufteilen
bill rechnung
vat tax mehrwertsteuer mwst umsatzsteuer
net netto
gross brutto
celsius
fahrenheit
kilometre kilometres kilometer kilometers km
mile miles meile meilen
kilogram kilograms kg kilogramm kilo
pound pounds lbs lb pfund
centimetre centimetres centimeter centimeters cm zentimeter
inch inches zoll
metre metres meter meters
second seconds sekunde sekunden
minute minutes minuten
hour hours stunde stunden
time times uhrzeit uhrzeiten zeit zeiten clock
date dates datum daten
day days tag tage tagen
weekday wochentag
year years jahr jahre
leap schaltjahr
between zwischen
age old alter alt
birth birthday geburtsdatum geburtstag geboren
password passwort kennwort
strong strength stark stärke passwortstärke
palindrome palindrom
anagram anagrams anagramme anagramm
encrypt cipher verschlüsseln verschlüsselung encode caesar cäsar
decode entschlüsseln decrypt
morse morsecode morsezeichen
join combine merge concatenate verbinden zusammenfügen
separate getrennt trennen
comma commas komma kommas
table tabelle
circle kreis kreises kreisfläche
area fläche flächeninhalt
triangle dreieck dreiecks
colour color farbe farbcode colors colours
name names namen
vote votes stimme stimmen
grade grades note noten notendurchschnitt
missing fehlt fehlen fehlende
compare vergleiche vergleichen vergleich difference unterschied
similar ähnlich
winner wins win gewinnt gewinner
fuel consumption spritverbrauch verbrauch benzin
bmi body mass index
'''.strip().split('\n')]
_CANON = {w: g[0] for g in _GROUPS for w in g}
# Words that say nothing about which task it is.
_EMPTY = frozenset('''a an the of to in on at by for from with and or is are be it its this that these those i you we my your me us which what who how much does do did can could should would will please
write create make build need want give show tell let get got have has program programs function script code tool small little simple text texts string strings input output number numbers value values given some any
all into out as if when then one two user there their they them not no yes than so just also using use uses return returns say says whether
ein eine einen einem einer eines der die das den dem des und oder ist sind sei im in ins an am auf aus von vom zu zum zur für mit bei nach wie was wer welche welcher welches ob mir mich du dein deine mein meine ich
wir bitte schreibe schreib erstelle mach mache baue brauche will möchte gib zeige sag programm programme funktion skript werkzeug kleines kleine einfaches text texte texten eingabe ausgabe zahlen wert werte hat haben wird werden alle allen integer integers whole natural positive non-negative occur occurs occurring appear appears vorkommt vorkommen kommt contained enthalten contains um up bis
zahl gibt ausgibt ausgeben angibt anzeigt anzeigen sagt macht eingegeben eingegebene eingegebenen aller alles'''.split())
# Words that only count when nothing else is said: "a tip calculator" is about tips, "a calculator" about calculating.
_WEAK = {w: g.split()[0] for g in ('calculator calculate calculation compute work berechne berechnen berechnung ausrechnen rechner taschenrechner rechenausdruck rechne', 'convert converter turn transform change umwandeln umrechnen wandle umrechnung konvertiere conversion',
                                    'check valid validate verify test gültig prüfen prüfe überprüfen', 'find finde finden search suche generate generator print display') for w in g.split()}
# Named only when a task says nothing more than "list them": numbers are in nearly every task.
_THINGS = {w: 'numbers' for w in 'number numbers zahl zahlen integer integers digit digits'.split()}
# Between these the direction counts: Celsius to Fahrenheit is another task than Fahrenheit to Celsius.
_SIDES = frozenset('celsius fahrenheit kelvin kilometre mile kilogram pound centimetre inch metre second minute hour binary decimal hexadecimal roman net gross morse camel snake csv json iso german kmh metrespersecond comma line text letter'.split())
# A way to write something. Beside a plain word the direction counts here, too: "Morse code to text" is another task than "text to Morse code".
_FORMS = frozenset('morse binary decimal hexadecimal roman zero comma'.split())
_PLAIN = {w: g.split()[0] for g in ('text texts texte texten string', 'number numbers zahl zahlen integer', 'list liste listen') for w in g.split()}
_WAY = frozenset('to in into zu nach'.split())
# "Is it a prime number?" and "print the prime numbers" are about the same thing and still two tasks: the first one only checks.
_ASKS = re.compile(r'\b(?:check(?:s|er|ing)?|valid\w*|verif\w+|tests?|gültig\w*|prüf\w*|überprüf\w*|prüfung|whether|ob|(?:find out|sees?|tells?(?: me| you)?|says?|determines?|decides?) if)\b|^\W*(?:is|are|does|has|can|ist|sind|hat|kann|enthält)\b')


def _canon(word):
    if word in _CANON:
        return _CANON[word]
    for cut in ('ing', 'ern', 'en', 'es', 'ed', 'er', 's', 'e', 'n'):
        if word.endswith(cut) and len(word) - len(cut) >= 4 and word[:-len(cut)] in _CANON:
            return _CANON[word[:-len(cut)]]
    return word[:-1] if len(word) > 4 and word.endswith('s') and not word.endswith('ss') else word


def _known(word):
    return word in _EMPTY or word in _WEAK or word in _CANON


def _root(word):
    """"converts" is "convert" and "zählt" is "zähle": after "a program that …" and "ein Programm, das …" the same word has another end."""
    if not _known(word):
        for end, room, more in (('t', 4, ('e', 'en', 'n')), ('et', 4, ('e', 'en')), ('s', 3, ('',)), ('es', 4, ('',))):
            for w in (word[:-len(end)] + x for x in more) if word.endswith(end) and len(word) - len(end) >= room else ():
                if _known(w):
                    return w
    return word


def meaning(text):
    """What a task is about: its important words, the same word for the same thing. Numbers stay as they are."""
    text = str(text or '').casefold().replace('e-mail', 'email').replace('km/h', 'kmh').replace('m/s', 'metrespersecond')
    text = re.sub(r'\b(?:the |die )?(?:number|amount|anzahl) (?:of|der|von)\b|\bhow (?:many|much)\b|\bwie viele?\b|\bhow long is\b', ' count ', text)
    words = [_root(w) for x in re.findall(r'\d+(?:[.,]\d+)?|[^\W\d_]+(?:-[^\W\d_]+)*', text) for w in ([x] if _known(x) else x.split('-'))]      # "Fibonacci-Zahlen" are two words
    strong = [_canon(w) for w in words if w not in _EMPTY and w not in _WEAK]
    sides = [w for k, w in enumerate(strong) if w in _SIDES and w not in strong[:k]]
    if len(sides) == 2 and re.search(r'\b(?:to|in|into|zu|nach)\b', text):
        strong.append(sides[0] + '>' + sides[1])
    elif len(sides) == 1 and sides[0] in _FORMS:
        form = sides[0]; order = ['>' if w in _WAY else form if _canon(w) == form else _PLAIN.get(w, '') for w in words]
        for k in (k for k, w in enumerate(order) if w == '>'):
            left, right = [w for w in order[:k] if w not in ('', '>')], [w for w in order[k + 1:] if w not in ('', '>')]
            if left and right and (form in left) != (form in right):
                strong.append(form + '>' + right[0] if form in left else left[-1] + '>' + form); break
    strong = set(strong)
    if strong <= {'extract'}:
        strong |= {_THINGS[w] for w in words if w in _THINGS} | {_WEAK[w] for w in words if w in _WEAK}
    return strong


def doing(text):
    """What a task does with its subject: 'check' when the answer is yes or no, otherwise 'find', 'convert', 'calculator', or '' when it does not say."""
    text = str(text or '').casefold()
    return 'check' if _ASKS.search(text) else next((_WEAK[w] for w in (_root(x) for x in re.findall(r'[^\W\d_]+', text)) if _WEAK.get(w, 'check') != 'check'), '')


def _figures(means):
    return {w for w in means if w[0].isdigit()}


def close(a, b):
    """0 to 1: how much two meanings share. Words that only one of them has count against it, so "count words" is not "count long words".
    Another number makes it another task, but still a good example ("up to 100" and "up to 50")."""
    fa, fb = _figures(a), _figures(b); a, b = a - fa, b - fb
    if not a or not b:
        return 0.0
    share = 2.0 * len(a & b) / (len(a) + len(b))
    return share if fa == fb else share * (0.9 if fa and fb else 0.8)


def _alike(a, does, b, did):
    """How close two tasks are: (0 to 1, how well what they do fits). One that checks is never the same as one that does something else."""
    score = close(a, b)
    return (min(score, 0.9) if 'check' in (does, did) and does and did and does != did else score), 2 if does == did else 1 if not does or not did else 0


def _table(c):
    c.execute('CREATE TABLE IF NOT EXISTS ' + TABLE + '(id INTEGER PRIMARY KEY AUTOINCREMENT,t INTEGER NOT NULL,lang TEXT NOT NULL,src TEXT NOT NULL,good INTEGER NOT NULL DEFAULT 1,bad INTEGER NOT NULL DEFAULT 0,used INTEGER NOT NULL DEFAULT 0,body BLOB NOT NULL)')


_starter = []


def starter():
    if not _starter:
        import native_starter
        for i, p in enumerate(native_starter.programs()):
            _starter.append({'id': -1 - i, 'lang': 'js', 'src': 'starter', 'task': p['ask'][0], 'spec': {'name': p['name'], 'description': p['about'], 'code': p['code'], 'tests': p['tests']}, 'means': [(meaning(a), doing(a)) for a in p['ask'] + [p['name']]]})
    return _starter


def own(core, lang=''):
    with core.db() as c:
        _table(c); rows = c.execute('SELECT id,t,lang,src,good,bad,used,body FROM ' + TABLE + (' WHERE lang=?' if lang else '') + ' ORDER BY id DESC', (lang,) if lang else ()).fetchall()
    out = []
    for ident, t, speech, src, good, bad, uses, body in rows:
        try:
            b = json.loads(body)                      # the row opens what was sealed
        except ValueError:
            continue
        out.append({'id': ident, 't': t, 'lang': speech, 'src': src, 'good': good, 'bad': bad, 'used': uses, 'task': b['task'], 'spec': b['spec'], 'means': [(meaning(b['task']), doing(b['task']))]})
    return out


def find(core, request, lang='js', mine=True):
    """The best program for a task: {'row', 'score', 'same'} or None. Programs of hers that failed more than they worked are passed over.
    lang: the language it must be in, '' for any."""
    text = ' '.join(str(request).split()); best = None; does = doing(text)
    first = re.split(r'(?<=[a-zäöüß\d][.:!?])\s', text, maxsplit=1)[0]; wants = [(meaning(text), 1.0)] + ([(meaning(first), 0.9)] if first != text else [])     # details after the first sentence make it another task, not another subject
    for row in (own(core, lang) if mine else []) + (starter() if lang in ('js', '') else []):
        if row.get('bad', 0) > row.get('good', 1):
            continue
        for m, did in row['means']:
            score, fit = max((s * weight, fit) for s, fit, weight in ((*_alike(x, does, m, did), weight) for x, weight in wants))
            if score >= NEAR and (best is None or (round(score, 3), fit) > (best['score'], best['fit'])):
                best = {'row': row, 'score': round(score, 3), 'same': score >= SAME, 'fit': fit}
    return best


def keep(core, request, spec, src, lang='js', now=None):
    """A program that was proven just now. The same task with the same code only counts one more time. Returns its number."""
    task = ' '.join(str(request).split())[:400]; means = meaning(task), doing(task)
    small = {'name': str(spec.get('name', ''))[:80], 'description': str(spec.get('description', ''))[:200], 'code': spec['code'], 'tests': [{'input': t['input'], 'expect': t['expect']} for t in spec.get('tests', [])][:8]}
    for row in own(core, lang):
        if row['spec']['code'] == small['code'] or row['src'] == src and _alike(*means, *row['means'][0])[0] >= SAME:
            with core.db() as c:
                c.execute('UPDATE ' + TABLE + ' SET good=good+1,body=? WHERE id=?', (core.seal_text(json.dumps({'task': task, 'spec': small}, ensure_ascii=False)), row['id']))
            return row['id']
    with core.db() as c:
        _table(c)
        ident = c.execute('INSERT INTO ' + TABLE + '(t,lang,src,body) VALUES(?,?,?,?)', (int(now if now is not None else time.time()), lang, src, core.seal_text(json.dumps({'task': task, 'spec': small}, ensure_ascii=False)))).lastrowid
        c.execute('DELETE FROM ' + TABLE + ' WHERE id IN (SELECT id FROM ' + TABLE + " WHERE src<>'owner' ORDER BY good-2*bad+used DESC,id DESC LIMIT -1 OFFSET ?)", (KEEP,))
    return ident


def used(core, ident, ok):
    """A program of hers was used again: did it do what was asked?"""
    if type(ident) is int and ident > 0:
        with core.db() as c:
            _table(c); c.execute('UPDATE ' + TABLE + ' SET used=used+1,good=good+?,bad=bad+? WHERE id=?', (1 if ok else 0, 0 if ok else 1, ident))


def one(core, ident):
    """The program with this number, hers or one she began with; None when there is none."""
    return next((row for row in (starter() if type(ident) is int and ident < 0 else own(core)) if row['id'] == ident), None)


def drop(core, ident):
    """The owner takes one of her programs away. What she began with stays."""
    if type(ident) is not int or ident < 1:
        return False
    with core.db() as c:
        _table(c); return c.execute('DELETE FROM ' + TABLE + ' WHERE id=?', (ident,)).rowcount == 1


def count(core):
    with core.db() as c:
        _table(c); return {'own': c.execute('SELECT COUNT(*) FROM ' + TABLE).fetchone()[0], 'starter': len(starter())}


def clear(core):
    with core.db() as c:
        _table(c); c.execute('DELETE FROM ' + TABLE)
