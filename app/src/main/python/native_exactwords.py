"""Update 78: exact answers about words and letters, and small tools for texts: counting, sorting, codes, passwords (see native_exact).

A language model does not see letters, so it miscounts them. Here the writing of the question counts: these ways look at the text as it was typed."""
import base64
import binascii
import codecs
import hashlib
import re
import secrets
import uuid

from native_exact import Ask, joined, numbers, rule, whole, write

_QUOTES = '"“”„»«‚‘’\''
_THE = r'(?:the |this |that )?(?:word|name|sentence|phrase|text|string)s?:? '
_DAS = r'(?:dem |das |der |diesem |dieses |dieser )?(?:wort|namen?|satz|text)e?s?:? '
_LETTER = r"[\"'“„»]?(?P<c>[^\W\d_])[\"'”“«]?(?:['’]?s)?"
_NUMBER = r'first|second|third|fourth|fifth|sixth|seventh|eighth|ninth|tenth|last|\d{1,2}(?:st|nd|rd|th)'
_ZAHL = r'erste|zweite|dritte|vierte|fünfte|sechste|siebte|achte|neunte|zehnte|letzte|\d{1,2}\.'
_ORDER = {w: i for i, w in enumerate('first second third fourth fifth sixth seventh eighth ninth tenth'.split(), 1)}
_ORDER.update({w: i for i, w in enumerate('erste zweite dritte vierte fünfte sechste siebte achte neunte zehnte'.split(), 1)}); _ORDER.update(last=-1, letzte=-1)
_BACK_EN, _BACK_DE = r'(?:spelled |written |read )?(?:backwards?|in reverse|reversed|from back to front)', r'(?:rückwärts|von hinten(?: nach vorne?)?)(?: geschrieben| gelesen| buchstabiert)?'
# (pattern, kind, German?); w is the word or the text the question is about
_WAYS = (
    (r"how (?:many|often)(?: times)?(?: (?:is|does|do|are))?(?: there)?(?: the)?(?: letters?)? " + _LETTER + r"(?: letters?)?(?: (?:are there|are|is|occur|appear|there|come|show up))*(?: used)? in (?:%s)?(?P<w>.+)" % _THE, 'count', False),
    (r"(?:count|number of)(?: the)?(?: letters?)? " + _LETTER + r" in (?:%s)?(?P<w>.+)" % _THE, 'count', False),
    (r"wie (?:viele|oft)(?: mal)?(?: (?:kommt|ist))?(?: der)?(?: buchstaben?)? " + _LETTER + r"(?: (?:hat|sind|gibt es|stecken|kommen|kommt|steht|vor|enthält))*(?: in| im)?(?: (?:dem |das |der )?(?:wort|namen?|satz))? (?P<w>.+?)(?: vor| enthalten)?", 'count', True),
    (r"how many (?P<k>letters|characters|vowels|consonants|words)(?: (?:are there|are|does|do|has|is))*(?: in)?(?: (?:the |this )?(?:word|name|sentence|phrase|text))?:? (?P<w>.+?)(?: have| has| contain)?", 'size', False),
    (r"how long is the word (?P<w>.+)", 'size', False), (r"wie lang ist das wort (?P<w>.+)", 'size', True),
    (r"(?:count|number of)(?: the)? (?P<k>letters|characters|vowels|consonants|words) (?:in|of)(?: (?:the |this )?(?:word|name|sentence|phrase|text))?:? (?P<w>.+)", 'size', False),
    (r"wie viele (?P<k>buchstaben|zeichen|vokale|selbstlaute|konsonanten|wörter|worte)(?: (?:hat|sind|gibt es|stehen|enthält))*(?: in)?(?: (?:das |der |dem |dieser |diesem )?(?:wort|namen?|satz|text))?:? (?P<w>.+)", 'size', True),
    (r"(?:how (?:do you|do i|to) |can you )?spell(?: out)?(?: the word)? (?P<w>.+?)(?P<back> %s)?" % _BACK_EN, 'spell', False),
    (r"(?:write|say|read|turn|put)(?: out)?(?: the (?:word|text|sentence))? (?P<w>.+?) (?P<back>%s)" % _BACK_EN, 'spell', False), (r"reverse (?:the (?:word|text|sentence|letters of|string):? )(?P<w>.+)(?P<back>)", 'spell', False),
    (r"(?:what is|what's) (?:the word )?(?P<w>.+?) (?P<back>%s)" % _BACK_EN, 'spell', False),
    (r"buchstabiere?(?: mir)?(?: das wort)? (?P<w>.+?)(?P<back> %s)?" % _BACK_DE, 'spell', True), (r"(?:schreibe?|lies|sag|drehe?)(?: mir)?(?: (?:das wort|den text|den satz))? (?P<w>.+?) (?P<back>%s|um)" % _BACK_DE, 'spell', True),
    (r"(?:was ist|wie (?:heißt|lautet|schreibt man)|was heißt) (?:das wort )?(?P<w>.+?) (?P<back>%s)" % _BACK_DE, 'spell', True),
    (r"is (?:the word )?(?P<w>.+?) a palindrome", 'palindrome', False), (r"ist (?:das wort )?(?P<w>.+?) ein palindrom", 'palindrome', True),
    (r"(?:what is |what's |which is |which letter is )?the (?P<n>%s) letter (?:of|in) (?:the (?:word|name) )?(?P<w>.+)" % _NUMBER, 'place', False),
    (r"(?:was ist |welches ist |wie lautet |welcher ist )?(?:der|den) (?P<n>%s) buchstabe (?:von|in|im|des)(?: dem)?(?: (?:wort|namen?)(?:es|s)?)? (?P<w>.+)" % _ZAHL, 'place', True),
    (r"how many syllables .+", 'none', False), (r"wie viele silben .+", 'none', True))
_LEAD = re.compile(r"(?i)^(?:(?:hey |hallo |hi )?gen(?:esis)?[\s,:]+|please |bitte |(?:can|could) you (?:please |tell me )?|(?:kannst|könntest) du (?:mir )?(?:bitte )?(?:sagen,? )?|tell me,? |sag mir,? )+")
_VAGUE = set('it this that these those them they me you us him her its my your the a an one so what who alphabet language english german everything something anything out loud es das dies diese dieses diesen dir mir mich dich uns ihn sie ihm ihr der die ein eine alphabet sprache deutsche englische alles etwas mal bitte nur noch hier'.split())
_ready = []


def _patterns():
    if not _ready:
        _ready.extend((re.compile('(?is)' + p), kind, de) for p, kind, de in _WAYS)
    return _ready


def _word(w):
    """The word a question is about, and whether it stood in quotation marks."""
    w = w.strip(); quoted = len(w) > 2 and w[0] in _QUOTES and w[-1] in _QUOTES; return (w[1:-1] if quoted else w).strip(), quoted


def letters(text, now):
    """An answer about the letters of a word or the words of a text, or None."""
    if len(text) > 20000:
        return None
    r = _long(text, now)
    if r or len(text) > 600:
        return r
    raw = _LEAD.sub('', ' '.join(text.split()).rstrip(' ?!.'))
    if not re.search(r'(?i)how|count|number|spell|backward|reverse|palindrom|letter|wie |buchstab|rückwärts|von hinten| um$', raw):
        return None
    for pattern, kind, de in _patterns():
        m = pattern.fullmatch(raw)
        if m:
            w, quoted = _word(m.groupdict().get('w') or ''); named = re.search(r'(?i)\b(?:the word|the name|das wort|dem wort|wort|name|namen|text|sentence|satz|string|phrase)\b:?\s*$', raw[:m.start('w')]) if w else None
            if not w or len(w) > 500 or not quoted and (len(w.split()) > (1 if not named and kind != 'count' else 40 if named and named[0].lower().startswith(('text', 'sentence', 'satz', 'string', 'phrase')) else 3) or not re.search(r'[^\W\d_]', w) or not named and any(x in _VAGUE for x in w.lower().split())):
                continue
            r = _answer(kind, w, m, Ask(text, now, de), quoted or bool(named))
            if r:
                return r
    return None


def _answer(kind, w, m, q, sure):
    g = m.groupdict(); alone = [c for c in w if c.isalpha()]
    if kind == 'count':
        c = g['c']; n = w.lower().count(c.lower()); marked = ''.join('**' + x + '**' if x.lower() == c.lower() else x for x in w).replace('****', '')
        return q.t('"%s" stands %s in "%s"', '„%s“ kommt %s in „%s“ vor') % (c.lower(), q.t('once', 'einmal') if n == 1 else q.t('%d times' % n, '%d-mal' % n) if n else q.t('never', 'gar nicht'), w) + (': ' + marked + '.' if n else '.')
    if kind == 'size':
        k = (g.get('k') or 'letters').lower(); vowels = [c for c in alone if c.lower() in 'aeiouäöüáàâéèêíìîóòôúùû']
        if k in ('words', 'wörter', 'worte'):
            return q.t('%d words.', '%d Wörter.') % len(re.findall(r"[\w'’-]+", w)) if sure or ' ' in w else None
        if k in ('characters', 'zeichen'):
            return q.t('%d characters%s.', '%d Zeichen%s.') % (len(w), q.t(', spaces counted', ', Leerzeichen mitgezählt') if ' ' in w else '')
        if k in ('vowels', 'vokale', 'selbstlaute'):
            return q.t('"%s" has %d vowels: %s.', '„%s“ hat %d Vokale: %s.') % (w, len(vowels), ', '.join(vowels)) if vowels else q.t('"%s" has no vowels.', '„%s“ hat keine Vokale.') % w
        if k in ('consonants', 'konsonanten'):
            rest = [c for c in alone if c not in vowels]; return q.t('"%s" has %d consonants: %s.', '„%s“ hat %d Konsonanten: %s.') % (w, len(rest), ', '.join(rest))
        return q.t('"%s" has %d letters.', '„%s“ hat %d Buchstaben.') % (w, len(alone))
    if kind == 'spell':
        return w[::-1] if g.get('back') is not None else ' - '.join(c.upper() if c != 'ß' else 'ß' for c in w if c != ' ') if len(w) <= 60 else None
    if kind == 'palindrome':
        s = ''.join(c for c in w.lower() if c.isalnum()); same = s == s[::-1] and len(s) > 1
        return q.t('Yes, "%s" reads the same backwards.', 'Ja, „%s“ liest sich rückwärts gleich.') % w if same else q.t('No. "%s" backwards is "%s".', 'Nein. „%s“ ist rückwärts „%s“.') % (w, w[::-1])
    if kind == 'place':
        n = _ORDER.get(g['n'].lower()) or int(re.match(r'\d+', g['n'])[0])
        return q.t('"%s" has only %d letters.', '„%s“ hat nur %d Buchstaben.') % (w, len(alone)) if n > len(alone) or not n else q.t('The %s letter of "%s" is "%s".', 'Der %s Buchstabe von „%s“ ist „%s“.') % (g['n'].lower(), w, alone[n - 1 if n > 0 else -1])
    return None                                    # syllables: code can only guess there


_COUNT_LONG = re.compile(r"(?is)^\W*(?:please |bitte |can you |kannst du )*(?:(?:count|how many|zähle?|wie viele)(?: (?:the|die))? (?P<k>words|characters|letters|sentences|lines|wörter|worte|zeichen|buchstaben|sätze|zeilen)\b[^:\n]{0,60}|word count(?: of| for)?[^:\n]{0,30})[:\n]\s*(?P<w>\S.*)$")


def _long(text, now):
    m = _COUNT_LONG.match(text)
    if not m or len(m['w'].split()) < 2:
        return None
    w = m['w'].strip(); w, _ = _word(w); de = re.match(r'(?i)wörter|worte|zeichen|buchstaben|sätze|zeilen', m['k'] or '') is not None; q = Ask(text, now, de); n = len(re.findall(r"[^\W_]+(?:['’-][^\W_]+)*", w))
    ends, lines = max(1, len(re.findall(r'[.!?…]+(?=\s|$)', w))), len([x for x in w.split('\n') if x.strip()]); one = lambda k, en, ens, german, germans: write(k, de) + ' ' + ((german if k == 1 else germans) if de else en if k == 1 else ens)
    return '%s, %s (%s), %s, %s. %s.' % (one(n, 'word', 'words', 'Wort', 'Wörter'), one(len(w), 'character', 'characters', 'Zeichen', 'Zeichen'), q.t('%s without spaces', '%s ohne Leerzeichen') % write(len(re.sub(r'\s', '', w)), de), one(ends, 'sentence', 'sentences', 'Satz', 'Sätze'), one(lines, 'line', 'lines', 'Zeile', 'Zeilen'),
                                         q.t('Reading it takes about %s', 'Lesezeit etwa %s') % (q.t('%d seconds', '%d Sekunden') % (n * 60 // 230 or 1) if n < 230 else q.t('%d min', '%d Min.') % round(n / 230)))


# ---------------------------------------------------------------- tools for a text: 'words :: pattern' as in native_exact, but on the text as it was typed
_CASE = r'(?P<up>upper ?case|capital letters|capitals|all caps|großbuchstaben)|(?P<low>lower ?case|small letters|kleinbuchstaben)|(?P<title>title ?case)'
_ITEMS = r'(?P<w>\S.*)'
_MAKE_EN, _MAKE_DE = r'(?:generate|create|make|give me|i need|suggest|think of)(?: me)?', r'(?:erzeuge?|erstelle?|generiere?|mache?|gib|ich brauche|denk dir)(?: mir)?(?: bitte)?'
_CODE = r'(?P<code>base ?64|hex|binary|binär|morse(?: ?code)?|morsecode|rot ?13|url|nato(?:[ -]alphabet)?|funkalphabet|phonetic alphabet)'
_TOOLS = (
    ('case', r'case|capital|caps|buchstaben', r'(?:(?:please |bitte )?(?:make|write|put|turn|convert|change|schreibe?|mache?|setze?|wandle)(?: (?:this|the text|the word|the sentence|it|das|dies|den text|den satz|das wort))?(?: (?:in|into|to|as|all))? ?(?:%s)(?: um)?\s*:\s*|(?:%s)\s*:\s*)%s' % (_CASE, re.sub(r'\?P<(\w+)>', r'?P<\1_>', _CASE), _ITEMS)),
    ('case', r'case|capital|caps|buchstaben', r'(?:convert |write |put |schreibe? |wandle )?(?P<w>["“„].+["”“]) (?:in|into|to|as) (?:%s)(?: um)?' % _CASE),
    ('sort', r'alphabet', r'(?:sort|order|put|arrange|sortiere?|ordne|bringe?)(?: (?:this|these|the|words|list|names|following|items|diese|die|folgende|folgenden|wörter|liste|namen|in))*? (?:alphabetically|alphabetical order|in alphabetical order|by alphabet|alphabetisch|nach dem alphabet|alphabetische reihenfolge)\s*:?\s+%s' % _ITEMS),
    ('sort', r'alphabet', r'(?:sort|order|sortiere?|ordne)(?: (?:these|the|following|words|names|list|diese|die|folgende|wörter|namen|liste))*:? %s (?:alphabetically|in alphabetical order|alphabetisch|nach dem alphabet)' % _ITEMS),
    ('unique', r'duplicate|doppelt|duplikat', r'(?:remove|delete|entferne|lösche)(?: (?:the|all|die|alle))? (?:duplicates|doubles|duplicate (?:words|lines|entries)|duplikate|doppelten?(?: (?:wörter|zeilen|einträge))?)(?: (?:from|in|aus|von))?(?: (?:this|the|these|dieser|der|diesen))?(?: (?:list|words|liste|wörtern))?\s*:?\s+%s' % _ITEMS),
    ('shuffle', r'shuffle|random order|misch|zufällige', r'(?:shuffle|mische?|(?:put|bring|bringe?|sortiere?)(?: (?:this|these|the|diese|die))?(?: (?:list|names|liste|namen))? in(?: a| eine)? (?:random order|zufällige(?:r)? reihenfolge))(?: (?:this|these|the|diese|die))?(?: (?:list|names|words|liste|namen|wörter))?\s*:?\s+%s' % _ITEMS),
    ('teams', r'team|group|gruppe|mannschaft', r'(?:make|split|divide|form|create|bilde?|mache?|teile?|erstelle?)\b.{0,40}?(?P<n>\d|two|three|four|five|six|zwei|drei|vier|fünf|sechs) (?:random |zufällige |equal |gleich große )?(?:teams|groups|gruppen|mannschaften)(?: (?:from|of|out of|with|aus|von|mit|auf))?(?: (?:these|the|diesen|den))?(?: (?:names|people|namen|leuten))?\s*:?\s+%s' % _ITEMS),
    ('teams', r'team|group|gruppe|mannschaft', r'(?:split|divide|teile?)(?: up| auf)? %s (?:into|in) (?P<n>\d|two|three|four|five|six|zwei|drei|vier|fünf|sechs) (?:random |zufällige |equal |gleich große )?(?:teams|groups|gruppen|mannschaften)(?: up| auf| ein)?' % _ITEMS),
    ('choose', r'random|zufällig|chance|zufall|los ', r'(?:randomly (?:pick|choose|select)|(?:pick|choose|select|draw)(?: one)?(?: name| winner)?(?: at)? random(?:ly)?|(?:wähle?|zieh|such)(?: mir)?(?: einen?)?(?: namen| gewinner)? (?:zufällig|per zufall))(?: (?:one|a name|a winner|einen?|einen namen))?(?: (?:of|from|between|out of|aus|von|zwischen))?(?: (?:these|the|diesen|den))?(?: (?:names|namen))?\s*:?\s+%s' % _ITEMS),
    ('password', r'password|passwort|kennwort', r'%s(?: an?)?(?: (?:new|strong|safe|secure|random|good|long))* password(?: (?:with|of|that has|that is))?(?: (?P<n>\d{1,3}) (?:characters|letters|digits|signs|symbols)(?: long)?)?|%s(?: ein(?:en|es)?)?(?: (?:neues|sicheres|starkes|zufälliges|gutes|langes))* (?:passwort|kennwort)(?: mit)?(?: (?P<n2>\d{1,3}) (?:zeichen|stellen|buchstaben))?(?: aus)?' % (_MAKE_EN, _MAKE_DE)),
    ('pin', r'pin|code', r'%s(?: an?)?(?: random)? (?:(?P<n>\d{1,2})[- ]digit (?:pin|code)|pin(?: (?:with|of) (?P<n2>\d{1,2}) digits)?)|%s(?: eine?n?)?(?: zufällige)? (?:(?P<n3>\d{1,2})[- ]?stelligen? (?:pin|code)|pin(?: mit (?P<n4>\d{1,2}) (?:stellen|ziffern))?)' % (_MAKE_EN, _MAKE_DE)),
    ('uuid', r'uuid|guid', r'(?:%s|%s)(?: an?| eine)?(?: new| random| neue)? (?:uuid|guid)' % (_MAKE_EN, _MAKE_DE)),
    ('hash', r'sha|md5', r'(?:(?:what is|calculate|give me|was ist|berechne)(?: mir)? )?(?:the |den |der )?(?P<h>sha-?1|sha-?256|sha-?512|md5)(?:[- ]?(?:hash|sum|checksum|wert))?(?: (?:of|from|von|aus)(?: the (?:word|text)| dem wort| dem text)?:?|\s*:)\s+%s' % _ITEMS),
    ('decode', r'decode|dekodier|decodier|entschlüssel|translate|übersetz', r'(?:decode|dekodiere|decodiere|entschlüssele?|translate|übersetze)(?: (?:this|the|diesen?|den|das))? %s(?: text| string)?(?: (?:from|of|von))?\s*:?\s+%s' % (_CODE, _ITEMS)),
    ('decode', r'decode|dekodier|decodier|entschlüssel', r'(?:decode|dekodiere|decodiere|entschlüssele?) %s (?:from|as|aus|von|als) %s' % (_ITEMS, _CODE)),
    ('decode', r'translate|übersetz|read|lies|what|was', r'(?:translate|übersetze|read|lies|what is|was ist|was heißt|what does) %s (?:from|aus|von|im|in|mean in) %s(?: mean)?' % (r'(?P<w>[.\-·•−–/\s]{2,})', r'(?P<code>morse(?: ?code)?|morsecode)')),
    ('encode', r'encode|kodier|codier|verschlüssel|convert|write|schreib|wandle|spell|buchstabier|translate|übersetz|what|was|morse|rot|nato', r'(?:(?:encode|kodiere|codiere|verschlüssele?|convert|write|say|schreibe?|wandle|translate|übersetze|spell|buchstabiere?|what is|was ist) )?%s (?:in|to|into|as|with|using|mit|nach|im|auf)(?: (?:the|dem|den))? %s(?: um)?' % (_ITEMS, _CODE)),
    ('encode', r'encode|kodier|codier|morse|rot13|base64|nato|hex', r'(?:(?:encode|kodiere|codiere)(?: (?:in|to|as|with|mit))? %s(?: (?:for|of|für|von))?|(?P<code2>morse ?code|rot ?13|base ?64|nato alphabet) (?:for|of|für|von))\s*:?\s+%s' % (_CODE, _ITEMS)))
_tools = []
_MORSE = dict(zip('abcdefghijklmnopqrstuvwxyz0123456789', '.- -... -.-. -.. . ..-. --. .... .. .--- -.- .-.. -- -. --- .--. --.- .-. ... - ..- ...- .-- -..- -.-- --.. ----- .---- ..--- ...-- ....- ..... -.... --... ---.. ----.'.split()))
_MORSE.update({'ä': '.-.-', 'ö': '---.', 'ü': '..--', 'ß': '...--..', '.': '.-.-.-', ',': '--..--', '?': '..--..', '!': '-.-.--', "'": '.----.', '/': '-..-.', ':': '---...', '-': '-....-', '@': '.--.-.', '=': '-...-', '+': '.-.-.'})
_NATO = dict(zip('abcdefghijklmnopqrstuvwxyz', 'Alfa Bravo Charlie Delta Echo Foxtrot Golf Hotel India Juliett Kilo Lima Mike November Oscar Papa Quebec Romeo Sierra Tango Uniform Victor Whiskey X-ray Yankee Zulu'.split()))
_DIN = {'ä': 'Alfa Echo', 'ö': 'Oscar Echo', 'ü': 'Uniform Echo', 'ß': 'Sierra Sierra'}
_COUNTS = {'two': 2, 'three': 3, 'four': 4, 'five': 5, 'six': 6, 'zwei': 2, 'drei': 3, 'vier': 4, 'fünf': 5, 'sechs': 6}
_SAFE = {'upper': 'ABCDEFGHJKLMNPQRSTUVWXYZ', 'lower': 'abcdefghijkmnopqrstuvwxyz', 'digits': '23456789', 'signs': '!#$%&*+-=?@_'}      # without l, I, 1, O and 0, which look alike


# Words at the start that point to something else ("my list", "a poem"): then the text itself is not there.
_POINTS = re.compile(r"(?i)(?:an?|the|this|that|these|those|it|my|your|his|her|our|their|all|any|some|every|each|one|more|how|what|why|when|where|who|which|numbers?|words?|letters?|names?|text|something|anything|everything|and|ein|eine[nmrs]?|der|die|das|den|dem|des|dies(?:e[nmrs]?)?|es|mein\w*|dein\w*|sein\w*|ihr\w*|unser\w*|alles?|allen|jede[nmrs]?|wie|was|warum|wann|wo|wer|welche[nmrs]?|zahl(?:en)?|w(?:ort|örter)|buchstaben?|namen?|etwas|und)\b")


def _items(w, told=True):
    """The entries of a list: one per line, or between commas, semicolons, and 'and' / 'or' at the end. told: a colon stands before them, so spaces are enough."""
    lines = [x.strip(' \t-*•') for x in w.strip().split('\n') if x.strip()]
    if len(lines) < 2:
        lines = [x.strip() for x in re.split(r'\s*[,;]\s*', w.strip().rstrip('.?!'))]
        if len(lines) == 1:
            lines = re.split(r'\s+(?:and|or|und|oder|vs\.?)\s+', lines[0]); lines = lines if len(lines) > 1 else w.split() if told else []
        else:
            tail = re.split(r'^(?:and|or|und|oder)\s+|\s+(?:and|or|und|oder)\s+', lines[-1]); lines = lines[:-1] + [x for x in tail if x]
    return [x for x in lines if x] if len(lines) > 1 else []


def _key(s):
    return (s.lower().replace('ä', 'a').replace('ö', 'o').replace('ü', 'u').replace('ß', 'ss'), s)


def _mixed(v):
    v = list(v)
    for i in range(len(v) - 1, 0, -1):
        j = secrets.randbelow(i + 1); v[i], v[j] = v[j], v[i]
    return v


def _bullets(v):
    return '\n'.join('- ' + x for x in v)


def _fixed(s):
    """A result to copy: in its own block, so that no sign of it is taken as formatting."""
    return '```\n' + s.replace('```', "'''") + '\n```'


def tool(text, german, now):
    """The answer of a text tool, or None."""
    if len(text) > 20000:
        return None
    raw = _LEAD.sub('', text.strip()).strip(); low = raw.lower()[:400]
    for i, (kind, need, p) in enumerate(_TOOLS):
        if not any(w in low for w in need.split('|')):
            continue
        while len(_tools) <= i:
            _tools.append(None)
        _tools[i] = _tools[i] or re.compile('(?is)(?:' + p + r')\s*[.?!]*')
        m = _tools[i].fullmatch(raw)
        if m and _meant(kind, m, raw):
            r = _use(kind, m, Ask(text, now, numbers.is_german(text[:300], german)))
            if r:
                return r
    return None


def _meant(kind, m, raw):
    """Whether the words really are the ones to work on. "Write a poem in morse code" and "pick one at random from my list" are orders for the model."""
    w = m.groupdict().get('w')
    if not w:
        return True
    before = raw[:m.start('w')].rstrip()
    if before.endswith(':') or '\n' in raw[len(before):m.start('w')] or w[0] in '"“„\'‘‚»«':
        return True
    if _POINTS.match(w):
        return False
    if kind in ('sort', 'unique', 'teams', 'shuffle'):
        return re.search(r'[,;\n]', w) is not None and all(len(x.split()) <= 4 for x in _items(w, False)) and (kind != 'shuffle' or re.search(r'(?i)list|name|word|wört|order|reihenfolge', before) is not None)
    if kind == 'choose':
        return not re.search(r'(?i)\b(?:between|from|to|list|zwischen|bis|liste)\b', w) and all(len(x.split()) <= 4 and not _POINTS.match(x) for x in _items(w, False))
    if kind == 'hash':
        return len(w.split()) <= 3
    if kind == 'decode':
        code = (m.groupdict().get('code') or '').lower().replace(' ', ''); return code not in ('rot13', 'url') or len(w.split()) == 1
    if kind == 'encode':
        return len(w.split()) <= (6 if re.match(r'(?i)(?:encode|k?codiere|kodiere|verschlüssel|convert|write|say|schreib|wandle|translate|übersetze|spell|buchstabier|what is|was ist|morse|rot|base|nato)', raw) else 1)
    return True


def _use(kind, m, q):
    g = {k: v for k, v in m.groupdict().items() if v}; w = g.get('w', '').strip(); n = next((g[k] for k in ('n', 'n2', 'n3', 'n4') if k in g), ''); n = _COUNTS.get(n.lower()) or (int(n) if n.isdigit() else 0)
    if kind == 'case':
        w = _word(w)[0]; return _fixed(w.upper() if 'up' in g or 'up_' in g else w.lower() if 'low' in g or 'low_' in g else re.sub(r"[^\W\d_]+(?:['’][^\W\d_]+)?", lambda x: x[0][0].upper() + x[0][1:].lower(), w))
    if kind in ('sort', 'unique', 'shuffle', 'choose', 'teams'):
        v = _items(w, re.search(r'[:\n]\s*$', m.string[:m.start('w')]) is not None)
        if len(v) < 2 or len(v) > 2000 or all(re.fullmatch(r'-?[\d.,]+', x) for x in v) and kind == 'sort':
            return None
        if kind == 'choose':
            return q.t('By chance: %s.', 'Per Zufall: %s.') % secrets.choice(v)
        if kind == 'teams':
            if not 2 <= n <= len(v):
                return None
            v = _mixed(v); return '\n'.join('- %s %d: %s' % (q.t('Team', 'Team'), i + 1, ', '.join(v[i::n])) for i in range(n))
        out = sorted(v, key=_key) if kind == 'sort' else _mixed(v) if kind == 'shuffle' else list(dict.fromkeys(v))
        return (q.t('%d taken out.\n', '%d entfernt.\n') % (len(v) - len(out)) if kind == 'unique' else '') + _bullets(out)
    if kind == 'password':
        n = min(max(n or 16, 8), 128); sets = list(_SAFE.values())
        while True:
            p = ''.join(secrets.choice(''.join(sets)) for _ in range(n))
            if all(any(c in s for c in p) for s in sets):
                break
        return _fixed(p) + q.t('\n%d signs, drawn by chance on this phone and sent nowhere. This chat keeps it: delete the chat when you have saved the password.', '\n%d Zeichen, per Zufall auf diesem Handy gezogen und nirgendwohin gesendet. Dieser Chat merkt es sich: Lösche den Chat, wenn du das Passwort gesichert hast.') % n
    if kind == 'pin':
        n = min(max(n or 4, 3), 24); return _fixed(''.join(str(secrets.randbelow(10)) for _ in range(n)))
    if kind == 'uuid':
        return _fixed(str(uuid.uuid4()))
    w = _word(w)[0]
    if not w:
        return None
    if kind == 'hash':
        name = g['h'].lower().replace('-', ''); return name.upper().replace('SHA', 'SHA-') + ':\n' + _fixed(hashlib.new(name, w.encode()).hexdigest())
    code = (g.get('code') or g['code2']).lower().replace(' ', ''); r = (_encoded if kind == 'encode' else _decoded)(code, w); return _fixed(r) if r and r != w else None


def _encoded(code, w):
    if code == 'base64':
        return base64.b64encode(w.encode()).decode()
    if code == 'hex':
        return None if re.fullmatch(r'[\d.,]+', w) else w.encode().hex(' ')
    if code in ('binary', 'binär'):
        return None if re.fullmatch(r'[\d.,]+', w) else ' '.join(format(b, '08b') for b in w.encode())
    if code.startswith('morse'):
        words = [' '.join(_MORSE.get(c, '') for c in x) for x in w.lower().split()]; return ' / '.join(x for x in words if x.strip()) or None
    if code == 'rot13':
        return codecs.encode(w, 'rot13')
    if code == 'url':
        from urllib.parse import quote
        return quote(w, safe='')
    return ' '.join(_NATO.get(c) or _DIN.get(c) or ('–' if c == ' ' else c) for c in w.lower()) if len(w) <= 100 else None


def _decoded(code, w):
    try:
        if code == 'base64':
            return base64.b64decode(re.sub(r'\s', '', w) + '=' * (-len(re.sub(r'\s', '', w)) % 4), validate=True).decode()
        if code == 'hex':
            return bytes.fromhex(re.sub(r'0x|[\s:,]', '', w)).decode()
        if code in ('binary', 'binär'):
            bits = re.sub(r'\s', '', w); return bytes(int(bits[i:i + 8], 2) for i in range(0, len(bits), 8)).decode() if len(bits) % 8 == 0 else None
        if code.startswith('morse'):
            back = {v: k for k, v in _MORSE.items()}; w = w.replace('·', '.').replace('•', '.').replace('−', '-').replace('–', '-'); return ' '.join(''.join(back.get(c, '?') for c in x.split()) for x in re.split(r'\s*/\s*|\s{3,}', w.strip())).upper() if re.fullmatch(r'[.\-/\s]+', w) else None
        if code == 'rot13':
            return codecs.encode(w, 'rot13')
        if code == 'url':
            from urllib.parse import unquote
            return unquote(w)
    except (ValueError, binascii.Error):
        pass
    return None
