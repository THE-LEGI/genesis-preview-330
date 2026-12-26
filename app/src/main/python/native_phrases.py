"""What the owner's own sentences mean for her memory (Update 78). Pure text functions: nothing is stored or sent here.

- wish(text)    "Merk dir bitte, dass …", "Remember that …", "Vergiss nicht: …", "… Merk dir das."
- facts(text)   plain statements about the owner's life: name, home, birthday, work, family, pets, car, food, languages, likes
- forget(text)  "Vergiss Notiz 12", "Forget that my dog is called Rex"
- asks_memory(text)  "Was weißt du über mich?", "What did you remember about me?"

German and English, spoken and typed. When in doubt a sentence is NOT taken: a missing note can be said again, a wrong one
makes her answers wrong. Every saved sentence is shown with an undo.
"""
import re

SECRET = re.compile(r'\b(?:pass(?:wort|word|phrase)|pin|tan|token|api[ -]?(?:key|schlüssel)|secret|geheim|iban|bic|kontonummer|account number|credit card|kreditkarte|ssn|social security|steuer-?id|ausweis)\b', re.I)
SENSITIVE = re.compile(r'\b(?:krank(?!enschwester|enpfleger)\w*|diagnos\w*|allerg\w*|medikament\w*|medication|illness|disease|depress\w*|therap\w*|pregnan\w*|schwanger\w*|religio\w*|glaube\w*|church|kirche|politi\w*|partei\w*|party member|vote[ds]?|wähle\w*|sexual\w*|sexuell\w*|gay|lesbian|schwul|lesbisch|bisexual\w*|transgender|ethnic\w*|rasse|gewerkschaft|union member'
                       r'|diabet\w*|asthma\w*|krebs\w*|cancer|hiv|epilep\w*|migräne|migraine|adhs|adhd|autis\w*|behinder\w*|disabled|disability|burn-?out|arbeitslos|unemployed|verschuldet|schulden|debts?|gestorben|verstorben|died|passed away)\b', re.I)
DIGITS = re.compile(r'\d[\d \-]{7,}\d')   # long digit runs: phone, card or account numbers
MAX_WISH = 1800

# ---- sentences ---------------------------------------------------------------------------------------------------
_SHORT = re.compile(r'(?:\b\d{1,2}|\b(?:dr|prof|hr|fr|st|nr|str|ca|bzw|usw|etc|tel|mr|mrs|ms|no|vs|z|b|d|h|u|a))\.$', re.I)


def sentences(text):
    """[(start, end)] of the sentences. "Am 3. Mai" and "Dr. Meier" stay in one piece."""
    out, start = [], 0
    for m in re.finditer(r'[.!?;]+(?=\s)|\n+', text):
        if text[m.start()] == '.' and _SHORT.search(text[start:m.end()]):
            continue
        end = m.end() if text[m.start()] != '\n' else m.start()
        if text[start:end].strip():
            out.append((start, end))
        start = m.end()
    if text[start:].strip():
        out.append((start, len(text)))
    return [(a + len(text[a:e]) - len(text[a:e].lstrip()), e) for a, e in out]


# ---- words that carry meaning ---------------------------------------------------------------------------------------
_STOP = set('der die das den dem des ein eine einen einem einer eines und oder aber auch nur noch schon sehr mehr nicht kein keine keinen dass daß ist sind war waren bin bist hat habe haben hatte wird werden wurde kann können muss müssen soll will ich du er sie es wir ihr '
            'mich mir dich dir ihn ihm uns euch mein meine meinen meinem meiner dein deine deinen deinem deiner sein seine unser unsere wie was wer wen wem wann warum wieso welche welcher welches ob wenn als mit von vom zum zur bei beim aus auf für über unter nach vor bitte mal doch denn dann hier dort '
            'sagen sag weißt weisst kennst eigentlich '
            'the and that this these those with from what which where when how who whom why are was were has have had does did not you your yours can could would should will for into about our ours its his her their they them she him out please tell know there here than then'.split())


def stem(word):
    """The common part of "Hund", "Hunde", "Hunden" or "call", "called", "calls". Rough on purpose, the same for both languages."""
    for end in ('ern', 'est', 'ing', 'en', 'er', 'em', 'es', 'st', 'ed', 'e', 'n', 's', 't'):
        if word.endswith(end) and len(word) - len(end) >= 4:
            return word[:-len(end)]
    return word


def stems(text):
    return {stem(w) for w in re.findall(r'[^\W_]+', str(text).casefold()) if (len(w) >= 3 or w.isdigit()) and w not in _STOP}


# ---- a wish to remember something ----------------------------------------------------------------------------------
_LEAD = re.compile(r'^(?:(?:hey|hi|hallo|hello|ok|okay|gut|super|danke|thanks|thank you|also|ach ja|ach|übrigens|by the way|btw|und|and|oh|ja|nein|yes|no|wichtig|important|genesis|gen|servus|moin|guten (?:tag|morgen|abend)|good (?:morning|evening|afternoon))\b[\s,.:!–-]*){1,3}', re.I)
_FILL = (r'(?:\s+(?:bitte|mal|doch|unbedingt|gut|auch|noch|einfach|jetzt|gleich|schon\s+mal|für\s+(?:mich|später|immer|die\s+zukunft)|folgendes))*')
_DE = (r'(?:(?:bitte\s+)?(?:merke?|notiere?|speichere?|behalte?)\s+(?:es\s+)?dir' + _FILL
       + r'|(?:bitte\s+)?schreibe?\s+(?:es\s+)?dir' + _FILL + r'\s+auf'
       + r'|(?:kannst|kannste|könntest|würdest|magst|willst)\s+du\s+(?:es\s+)?dir' + _FILL + r'\s+(?:merken|notieren|aufschreiben|speichern)'
       + r'|ich\s+(?:möchte|will|hätte\s+gerne?)\s*,?\s*dass\s+du\s+dir' + _FILL + r'\s+(?:merkst|notierst|aufschreibst|speicherst)'
       + r'|du\s+(?:sollst|solltest|musst|kannst|darfst)\s+dir' + _FILL + r'\s+(?:merken|notieren|aufschreiben|speichern))')
_DE_NOTE = r'(?:(?:bitte\s+)?(?:notiere?|speichere?)(?:\s+(?:bitte|die|diese|eine|folgende|folgendes))*(?:\s+notiz)?|notiz(?:\s+(?:an|für)\s+dich)?|(?:bitte\s+)?nicht\s+vergessen)'
_DE_WEAK = (r'(?:(?:bitte\s+)?vergiss\s+(?:bitte\s+)?(?:nicht|nie|niemals)|(?:bitte\s+)?nicht\s+vergessen|denke?\s+(?:bitte\s+)?(?:immer\s+)?(?:daran|dran)'
            r'|behalte?\s+(?:bitte\s+)?im\s+(?:kopf|hinterkopf|gedächtnis))')
_EN_VERB = r'(?:remember|memori[sz]e|make\s+a\s+(?:mental\s+)?note|take\s+a\s+note|note\s+down|write\s+down)'
_EN = (r'(?:(?:please\s+)?' + _EN_VERB + r'|(?:can|could|would|will)\s+you\s+(?:please\s+)?' + _EN_VERB
       + r"|i(?:\s+would|'d)?\s+(?:want|need|like)\s+you\s+to\s+(?:please\s+)?" + _EN_VERB + r')')
_EN_FILL = r'(?:\s+(?:this|the\s+following|of\s+this|of\s+the\s+fact|down|please|for\s+(?:me|later)|as\s+a\s+note))*'
_EN_NOTE = r'(?:please\s+)?(?:save(?:\s+(?:this|the\s+following|note|this\s+note|a\s+note|this\s+as\s+a\s+note))?|note\s+(?:to|for)\s+(?:yourself|you))'
_EN_WEAK = r"(?:please\s+)?(?:(?:do\s+not|don't)\s+(?:ever\s+)?forget|never\s+forget|(?:keep|bear)\s+in\s+mind)"
_OWN = r"(?:my|our|i|i'm|i've|i'd|we|we're|we've|he|she|it|his|her|their|they|the|a|an|there|mr\.?|mrs\.?|dr\.?|on|in|at|from|every|this|\d+)"

_STRONG_HEADS = tuple(re.compile(p, re.I | re.S) for p in (
    r'^' + _DE + r'\s*[,:–-]*\s*dass\s+(?P<clause>.+)$',
    r'^' + _DE + r'\s*[:–-]\s*(?P<text>.+)$',
    r'^' + _DE + r'\s*,?\s+(?P<free>.+)$',
    r'^' + _DE_NOTE + r'\s*:\s*(?P<text>.+)$',
    r'^' + _EN + _EN_FILL + r'\s*:\s*(?P<text>.+)$',
    r'^(?:please\s+)?remember(?:\s+please)?\s+that\s+(?P<that>.+)$',
    r'^' + _EN + _EN_FILL + r'\s+that\s+(?P<that>' + _OWN + r'\b.+)$',
    r"^(?:please\s+)?remember\s+(?P<plain>(?:my|our|i|i'm|we|we're|he|she|his|her|their|the)\b.+)$",
    r'^' + _EN_NOTE + r'\s*:\s*(?P<text>.+)$'))
_WEAK_HEADS = tuple(re.compile(p, re.I | re.S) for p in (
    r'^' + _DE_WEAK + r'\s*[,:–-]*\s*dass\s+(?P<clause>.+)$',
    r'^' + _DE_WEAK + r'\s*:\s*(?P<text>.+)$',
    r'^' + _EN_WEAK + r'\s+that\s+(?P<that>.+)$',
    r'^' + _EN_WEAK + r'\s*:\s*(?P<text>.+)$'))
_TAIL = (r"(?:(?:bitte\s+)?(?:merke?|notiere?|speichere?)\s+dir\s+(?:das|es)(?:\s+(?:bitte|gut|mal|für\s+\w+))*"
         r"|(?:kannst|könntest)\s+du\s+dir\s+das(?:\s+bitte)?\s+merken|(?:bitte\s+)?vergiss\s+(?:das|es)\s+(?:bitte\s+)?(?:nicht|nie)(?:\s+mehr)?|(?:bitte\s+)?nicht\s+vergessen"
         r"|(?:please\s+)?(?:remember|memori[sz]e|save)\s+(?:that|this)(?:\s+please)?(?:\s+for\s+\w+)?|(?:can|could)\s+you\s+(?:please\s+)?remember\s+(?:that|this)"
         r"|(?:please\s+)?(?:do\s+not|don't)\s+forget(?:\s+(?:that|this))?|(?:please\s+)?keep\s+(?:that|this)\s+in\s+mind)")
_ENDS_WITH_WISH = re.compile(r'^(?P<text>.{6,}?)(?:\s*[,.;:!–-]+\s*|\s*\n\s*|\s+(?=(?:und|and)\s))(?:und\s+|and\s+)?' + _TAIL + r'\s*[.!?]*$', re.I | re.S)
_ONLY_WISH = re.compile(r'^' + _TAIL + r'\s*[.!?]*$', re.I)
_ASKING = r'(?:was|wie|wo|wer|wem|wen|wann|warum|wieso|welche\w*|ob|what|how|where|who|when|why|which|whether|if|to|not\s+to)\b'
_QUESTION_START = re.compile(r'^(?:und\s+|and\s+|aber\s+|but\s+)?(?:jetzt\s+|nun\s+|dann\s+|now\s+|then\s+)?(?:' + _ASKING
                             + r'|(?:kannst|könntest|weißt|hast|bist|darfst)\s+du\b|(?:can|could|would|do|did|are|will)\s+you\b)', re.I)
_REQUEST_START = re.compile(r'^(?:und\s+|and\s+)?(?:jetzt\s+|nun\s+|dann\s+|now\s+|then\s+|bitte\s+|please\s+)*(?:(?:schreib|mach|erstell|gib|zeig|erklär|such|sag|nenn|hilf|rechne|übersetz|fass|plan|empfiehl|empfehl|schlag|erzähl|find|vergleich|bau|programmier|beantwort|verrat)e?\b'
                            r'|(?:write|make|give|show|explain|search|tell|name|help|calculate|translate|summari[sz]e|plan|recommend|suggest|find|compare|build|code|answer|create|draw)\b)', re.I)
_POINTER = re.compile(r'^(?:das|die|den|dem|dies|diese[nrs]?|es|mein(?:e|en)?|unser(?:e|en)?|that|this|it|my|our|the)(?:\s+[^\s\d]+)?$', re.I)
_POLITE_END = re.compile(r"(?:\s*,\s*(?:ok|okay|ja|gell|alright|yes|right)|[\s,]+(?:bitte|please|danke|thanks|thank\s+you))\s*[.!?]*$", re.I)
_VERB = re.compile(r"\b(?:is|are|was|were|has|have|had|likes?|loves?|hates?|lives?|works?|called|named|needs?|wants?|eats?|drinks?|don't|doesn't|do|does|can|can't|cannot|will|goes|go|speaks?|plays?|costs?|means|bought|got|am|i'm|we're|prefer|own|drive|use)\b", re.I)

_FIRST_PERSON = re.compile(r"\b(?:ich|mir|mich|mein\w*|wir|uns|unser\w*|i|i'm|i've|me|my|mine|we|we're|our|us)\b", re.I)
# "… mein Hund Rex heißt" becomes "Mein Hund heißt Rex", but only where the order is certain. Otherwise the clause stays as it was said.
_LAST_VERB = ('bin|ist|sind|war|waren|habe|hat|haben|heiße|heißt|heißen|heisst|heissen|mag|mögen|will|wollen|möchte|möchten|kann|können|muss|müssen|darf|dürfen|soll|sollen|werde|wird|werden|'
              'esse|essen|trinke|trinken|wohne|wohnen|lebe|leben|arbeite|arbeiten|komme|kommen|fahre|fahren|spreche|sprechen|spiele|spielen|lerne|lernen|liebe|hasse|bevorzuge|brauche|brauchen|nehme|gehe|gehen|'
              'studiere|sammle|koche|trage|nutze|benutze|verwende|höre|lese|schaue|reise|rauche')
_CLAUSE_I = re.compile(r'^(ich|wir|du)\s+(.+?)\s+(' + _LAST_VERB + r'|sollst|musst|kannst|bist|hast|heißt)$', re.I)
_CLAUSE_MY = re.compile(r'^((?:[Mm]ein|[Uu]nser)(?:e|er|en)?(?:\s+[a-zäöüß]+)?\s+[A-ZÄÖÜ][\wäöüß-]+)\s+(.+?)\s+(heißt|heißen|heisst|heissen|ist|sind|hat|haben)$')
_VERB_LAST = _LAST_VERB + '|kommt|kommen|fährt|bringt|bringen|holt|holen|braucht|liegt|liegen|steht|stehen|hängt|kostet|kosten|gehört|gehören|macht|machen|spielt|trinkt|isst|fliegt|reist|arbeitet|wohnt|lebt|gibt|öffnet|schließt|beginnt|endet|dauert|bleibt|studiert|spricht|liebt|hasst|bekommt|wiegt'
_DAY = r'(?:montag|dienstag|mittwoch|donnerstag|freitag|samstag|sonntag)(?:morgen|vormittag|mittag|nachmittag|abend)?'
_MONTH = r'(?:januar|februar|märz|april|mai|juni|juli|august|september|oktober|november|dezember)'
_WHEN = (r'(?:am\s+(?:' + _DAY + r'|wochenende|\d{1,2}\.\s?(?:' + _MONTH + r'|\d{1,2}\.(?:\d{2,4})?))|(?:jeden|nächsten|kommenden)\s+(?:' + _DAY + r'|tag|monat)|(?:nächste|kommende|jede)\s+woche|(?:heute|morgen|übermorgen)(?:\s+(?:früh|mittag|nachmittag|abend))?'
         r'|im\s+(?:' + _MONTH + r'|frühling|sommer|herbst|winter))')
_CLAUSE_WHEN = re.compile(r'^(' + _WHEN + r')\s+(\S.*?)\s+(' + _VERB_LAST + r')$', re.I)
_CLAUSE_NAME = re.compile(r'^([A-ZÄÖÜ][\wäöüß-]+)\s+((?:\d|(?i:den|einen|eine|ein|keine?n?|nicht|gerne?|immer|nie|meinen?|unseren?|' + _WHEN + r')\b).*?)\s+(' + _VERB_LAST + r')$')
_NOT_AFTER_NOUN = re.compile(r'^(?:und|oder|aber|von|aus|in|im|am|an|auf|bei|beim|mit|ohne|zu|zum|zur|vor|nach|über|unter|neben|hinter|seit|für|gegen|der|die|das|den|dem|des|welche\w*|mein\w*|dein\w*|unser\w*)\b', re.I)


def main_clause(clause):
    """A German "dass" clause as a plain sentence, or None when the right order is not certain."""
    c = ' '.join(clause.split()).rstrip('.!')
    if re.search(r',(?!\d)', c) or len(c) > 200:
        return None
    m = _CLAUSE_I.match(c)
    if m and not re.search(r'\b(?:' + _LAST_VERB + r')\b', m[2], re.I) and not re.match(r'(?:und|oder)\b', m[2], re.I):
        return m[1][0].upper() + m[1][1:].lower() + ' ' + m[3].lower() + ' ' + m[2] + '.'
    m = _CLAUSE_MY.match(c)
    if m and not re.search(r'\b(?:' + _LAST_VERB + r')\b', m[2], re.I) and (not _NOT_AFTER_NOUN.match(m[2]) or re.match(r'(?:am|im)\b', m[2]) and re.search(r'(?:geburtstag|hochzeitstag|termin)$', m[1] + ' ' + m[2], re.I)) \
            and not re.search(r'\b(?:mein|dein|unser)\w*\b', m[2], re.I):
        return m[1][0].upper() + m[1][1:] + ' ' + m[3].lower() + ' ' + m[2] + '.'
    # "am Freitag der Heizungsmonteur kommt", "Tim den Schlüssel hat": after a time or a single name the verb comes next.
    for pattern in (_CLAUSE_WHEN, _CLAUSE_NAME):
        m = pattern.match(c)
        if m and not re.search(r'\b(?:' + _VERB_LAST + r')\b', m[2], re.I):
            return m[1][0].upper() + m[1][1:] + ' ' + m[3].lower() + ' ' + m[2] + '.'
    return None


def _capital(text):
    """A sentence starts with a capital letter, an address keeps its own spelling."""
    return text if re.match(r'\S+(?:://|@|\.\w{2,}(?:[/\s]|$))', text) else text[0].upper() + text[1:]


def _cut(content, clause):
    """(what to keep, does something else follow that wants an answer?)"""
    spans = sentences(content)
    for i, (a, e) in enumerate(spans):
        if i == 0:
            continue
        piece = content[a:e].strip()
        if piece.endswith('?') and (clause or i >= len(spans) - 2) or clause and (_QUESTION_START.match(piece) or _REQUEST_START.match(piece)):
            return content[:a].strip(), True
    return content.strip(), False


def _found(m, weak, asked):
    groups = m.groupdict()
    clause, that, free, plain = (groups.get(k) for k in ('clause', 'that', 'free', 'plain'))
    content = clause or that or free or plain or groups.get('text') or ''
    keep, rest = _cut(content, bool(clause or that))
    keep = _POLITE_END.sub('', keep).strip().rstrip('?').strip()
    if keep.startswith((':', '-', '–')):
        keep = keep[1:].strip()
    ask = re.match(_ASKING + r'[^:]{0,60}:\s*(?P<after>.+)$', keep, re.I | re.S)
    if ask:
        keep = ask['after'].strip()          # "Merk dir, was ich sage: …"
    elif not clause and re.match(_ASKING, keep, re.I):
        return None                          # "Remember to …", "Merk dir, wie …": nothing is stated
    if not keep or len(keep) > MAX_WISH:
        return None
    if free and _POINTER.match(keep.rstrip('.!')):
        return {'unclear': True}
    if plain and not _VERB.search(keep):
        return None                          # "Remember the Titans"
    if weak and (rest or re.match(r'(?:du|you)\b', keep, re.I) or groups.get('text') and not _FIRST_PERSON.search(keep)):
        return None                          # "Keep in mind that … Write …" is about this one task
    if asked and free:
        return None                          # "Can you remember …?" is a question unless it says what
    note = main_clause(keep) if clause else None
    out = {'note': note or keep, 'rest': rest}
    if clause and not note:
        out['clause'] = True                 # kept in the owner's order of words and shown as "…, dass …"
        out['note'] = keep.rstrip('.! ')
    else:
        out['note'] = _capital(out['note'])
    return out


def wish(text):
    """The owner asks her to remember something.
    {'note': what to keep, 'rest': something else needs an answer, 'clause': the note is a German clause that follows "dass"}
    {'previous': True}: "Merk dir das." means the owner's message before; {'unclear': True}: it is not said what. Otherwise None."""
    if not isinstance(text, str) or not 4 <= len(text.strip()) <= 2000:
        return None
    whole = text.strip().replace('’', "'").replace('‘', "'").replace('´', "'")
    if whole.startswith(('"', "'", '“', '„', '`', '«', '»')):
        return None
    start = _LEAD.sub('', whole, count=1).strip() or whole
    if _ONLY_WISH.match(start):
        return {'previous': True}
    asked = bool(re.match(r'(?:kannst|kannste|könntest|würdest|magst|willst|can|could|would|will)\b', start, re.I))
    for heads, weak in ((_STRONG_HEADS, False), (_WEAK_HEADS, True)):
        for head in heads:
            m = head.match(start)
            if m:
                return _found(m, weak, asked)
    # "Mein Hund heißt Rex. Merk dir das bitte."
    m = _ENDS_WITH_WISH.match(start)
    if m:
        said = m['text'].strip()
        if not said.endswith('?') and not _QUESTION_START.match(said) and not _REQUEST_START.match(said) and len(said.split()) >= 2:
            return {'note': _capital(said), 'rest': False}
        return None
    # A wish later in the message: only wordings that cannot mean the current task.
    spans = sentences(whole)
    for a, _ in spans[1:]:
        later = whole[a:].strip()
        m = next((x for x in (re.match(r'^' + _DE + r'\s*[,:–-]*\s*dass\s+(?P<clause>.+)$', later, re.I | re.S), re.match(r'^' + _DE + r'\s*:\s*(?P<text>.+)$', later, re.I | re.S),
                              re.match(r"^(?:please\s+)?remember\s+that\s+(?P<text>(?:my|our|i|i'm|we)\b.+)$", later, re.I | re.S)) if x), None)
        if m and not _FOREIGN.search(whole[:a]):
            found = _found(m, False, False)
            if found and found.get('note'):
                found['rest'] = True
            return found
    return None


# ---- plain facts about the owner's life ------------------------------------------------------------------------------
_PARTNER = r'ehefrau|frau|ehemann|mann|freundin|freund|partnerin|partner|verlobter?|verlobten|wife|husband|girlfriend|boyfriend|fianc[ée]e?'
_FAMILY = (r'söhne|sohn|töchter|tochter|kinder|kind|baby|brüder|bruder|schwestern|schwester|geschwister|mutter|mama|mutti|vater|papa|eltern|oma|opa|großmutter|großvater|großeltern|enkelin|enkelkinder|enkel|tante|onkel|cousine|cousin|neffe|nichte|'
           r'schwiegermutter|schwiegervater|schwiegereltern|schwiegersohn|schwiegertochter|schwager|schwägerin|'
           r'sons?|daughters?|kids?|child|children|brothers?|sisters?|siblings|mother|mom|mum|father|dad|parents|grandma|grandmother|grandpa|grandfather|grandson|granddaughter|grandchildren|aunt|uncle|cousins?|nephew|niece|'
           r'mother-in-law|father-in-law|brother-in-law|sister-in-law|son-in-law|daughter-in-law')
_PEOPLE = r'chefin|chef|kollegin|kollege|nachbarin|nachbar|lehrerin|lehrer|boss|colleague|neighbou?r|teacher'
_PET = (r'hündin|hunde|hund|welpe|kätzchen|katzen|katze|kater|hasen|hase|kaninchen|hamster|meerschweinchen|vögel|vogel|papagei|wellensittiche|wellensittich|pferde|pferd|pony|schildkröte|fische|haustiere|haustier|'
        r'dogs?|puppy|cats?|kitten|rabbits?|guinea\s+pigs?|parrot|birds?|horses?|turtle|fish|pets?')
_REL = _PARTNER + '|' + _FAMILY + '|' + _PEOPLE + '|' + _PET
_SAME = {}      # one key for one relation, in both languages
for _key, _words in {'partner': _PARTNER, 'son': 'söhne|sohn|sons?', 'daughter': 'töchter|tochter|daughters?', 'child': 'kinder|kind|baby|kids?|child|children', 'brother': 'brüder|bruder|brothers?', 'sister': 'schwestern|schwester|sisters?',
                     'mother': 'mutter|mama|mutti|mother|mom|mum', 'father': 'vater|papa|father|dad', 'grandmother': 'oma|großmutter|grandma|grandmother', 'grandfather': 'opa|großvater|grandpa|grandfather',
                     'dog': 'hündin|hunde|hund|welpe|dogs?|puppy', 'cat': 'kätzchen|katzen|katze|kater|cats?|kitten', 'boss': 'chefin|chef|boss'}.items():
    _SAME[_key] = re.compile(r'(?:' + _words + r')\Z', re.I)
_ADJ = r'(?:(?:kleine[rs]?|große[rs]?|ältere[rs]?|älteste[rs]?|jüngere[rs]?|jüngste[rs]?|beste[rs]?|erste[rs]?|zweite[rs]?|neue[rs]?|little|big|older|oldest|elder|younger|youngest|best|first|second|new)\s+)?'
_NUM = r'(?:\d{1,2}|eine[nr]?|ein|zwei|drei|vier|fünf|sechs|sieben|acht|neun|zehn|mehrere|keine[nr]?|kein|one|two|three|four|five|six|seven|eight|nine|ten|an?|no|several)'
_JOBS = (r'lehrer(?:in)?|arzt|ärztin|zahnarzt|zahnärztin|tierarzt|tierärztin|kranken(?:pfleger(?:in)?|schwester)|alten?pfleger(?:in)?|pfleger(?:in)?|erzieher(?:in)?|ingenieur(?:in)?|informatiker(?:in)?|programmierer(?:in)?|(?:software|web)?-?entwickler(?:in)?|student(?:in)?|schüler(?:in)?|'
         r'azubi|auszubildende[r]?|rentner(?:in)?|pensionär(?:in)?|hausmann|hausfrau|selbstständig|selbständig|freiberufler(?:in)?|verkäufer(?:in)?|koch|köchin|bäcker(?:in)?|maler(?:in)?|elektriker(?:in)?|mechaniker(?:in)?|mechatroniker(?:in)?|tischler(?:in)?|schreiner(?:in)?|zimmermann|dachdecker(?:in)?|maurer(?:in)?|'
         r'polizist(?:in)?|feuerwehrmann|feuerwehrfrau|soldat(?:in)?|anwalt|anwältin|rechtsanwalt|rechtsanwältin|buchhalter(?:in)?|steuerberater(?:in)?|journalist(?:in)?|autor(?:in)?|künstler(?:in)?|musiker(?:in)?|designer(?:in)?|architekt(?:in)?|fotograf(?:in)?|friseur(?:in)?|(?:bus|taxi|lkw-|lastwagen)?fahrer(?:in)?|'
         r'landwirt(?:in)?|gärtner(?:in)?|apotheker(?:in)?|chemiker(?:in)?|physiker(?:in)?|biologe|biologin|wissenschaftler(?:in)?|professor(?:in)?|sekretär(?:in)?|kaufmann|kauffrau|manager(?:in)?|unternehmer(?:in)?|geschäftsführer(?:in)?|beamter|beamtin|trainer(?:in)?|hebamme|optiker(?:in)?|schlosser(?:in)?|monteur(?:in)?|techniker(?:in)?|kellner(?:in)?|'
         r'teacher|doctor|dentist|vet|nurse|engineer|(?:software\s+|web\s+)?developer|programmer|student|retired|pensioner|retiree|housewife|househusband|freelancer|self-employed|salesperson|cook|chef|baker|painter|electrician|mechanic|carpenter|roofer|bricklayer|police\s+officer|firefighter|soldier|lawyer|accountant|journalist|author|writer|artist|musician|architect|photographer|hairdresser|(?:bus\s+|taxi\s+|truck\s+)?driver|'
         r'farmer|gardener|pharmacist|chemist|physicist|biologist|scientist|secretary|entrepreneur|coach|technician|waiter|waitress|plumber|builder|cleaner|pilot')
_STATUS = r'verheiratet|ledig|single|geschieden|verlobt|married|divorced|engaged'
_DIET = r'vegetarier(?:in)?|veganer(?:in)?|vegan|vegetarian'
_HAND = r'linkshänder(?:in)?|rechtshänder(?:in)?|left-handed|right-handed'

# "I like that", "Ich mag deine Antwort": about this moment or about her, not about the owner.
_NOT_ME = (r"(?!(?:es|das|dich|sie|ihn|it|that|this|you|him|her|them)(?:\s+(?:nicht|sehr|so|auch|hier|wirklich|a\s+lot|very|much|so|too|idea|answer|one|really))*\s*$)"
           r"(?!deine?[nrs]?\b|your\b|the\s+way\s+you\b|wie\s+du\b|how\s+you\b|that\s+(?:idea|answer|one|picture)\b|diese[nrs]?\s+(?:idee|antwort|art)\b)")
# (slot, pattern). A slot in _PINNED is never dropped from what the local model is told about the owner.
_PATTERNS = tuple((slot, re.compile('^(?:' + p + ')', re.I)) for slot, p in (
    ('name', r"my\s+(?:first\s+|last\s+)?name(?:'s|\s+is)\s|(?:you\s+can\s+)?call\s+me\s+(?!later|back|when|if|on\b|at\b|in\b|an?\b|the\b)|i'?m\s+called\s|ich\s+hei(?:ß|ss)e\s|nenne?\s+mich\s|mein\s+(?:vor|nach)?name\s+ist\s+(?!hase\b)|du\s+(?:kannst|darfst)\s+mich\s+\S+\s+nennen|(?:alle|meine\s+freunde)\s+nennen\s+mich\s"),
    ('home', r"(?:i|we)\s+(?:now\s+)?live\s+(?:in|near|on)\s|(?:i|we)(?:'ve)?\s+(?:just\s+)?moved\s+to\s|(?:ich|wir)\s+(?:wohnen?|leben?)\s+(?:jetzt\s+|seit\s+\S+\s+|schon\s+\S+\s+)?(?:in|im|am|an|auf|bei|nahe)\s|ich\s+bin\s+(?:jetzt\s+)?(?:nach|in\s+die)\s.+\sgezogen|my\s+home\s*town\s+is\s|mein\s+(?:heimatort|wohnort)\s+ist\s"),
    ('origin', r"i(?:'m|\s+am)\s+(?:originally\s+)?from\s+(?!now\b)|i\s+come\s+from\s|i\s+was\s+born\s+(?!on\b)|ich\s+komme\s+(?:ursprünglich\s+|eigentlich\s+)?aus\s|ich\s+bin\s+in\s.+\sgeboren"),
    ('birthday', r"my\s+birthday(?:'s|\s+is)\s|i\s+was\s+born\s+on\s|mein\s+geburtstag\s+ist\s|ich\s+habe\s+(?:am|im)\s.+\sgeburtstag|ich\s+(?:bin|wurde)\s+(?:am|im|\d{4})\s.*geboren"),
    ('age', r"ich\s+bin\s+(?:jetzt\s+)?\d{1,3}(?:\s+jahre(?:\s+alt)?)?(?=$|\s+und\b)|i(?:'m|\s+am)\s+(?:now\s+)?\d{1,3}(?:\s+years?(?:\s+old)?)?(?=$|\s+and\b)"),
    ('work', r"i\s+(?:now\s+)?work\s+(?:as|at|for|in)\s|my\s+(?:job|profession|occupation)\s+(?:is|was)\s|ich\s+arbeite\s+(?:jetzt\s+|seit\s+\S+\s+)?(?:als|bei|in|für|im|beim)\s|mein\s+(?:beruf|job)\s+(?:ist|war)\s|(?:ich\s+studiere|i\s+study|i(?:'m|\s+am)\s+studying)\s"
             r"|ich\s+bin\s+(?:von\s+beruf\s+|gelernte[r]?\s+|ausgebildete[r]?\s+|angehende[r]?\s+|eine?\s+|seit\s+\S+\s+\S+\s+)*(?:" + _JOBS + r")\b|i(?:'m|\s+am)\s+(?:an?\s+)?(?:trained\s+|professional\s+|freelance\s+)?(?:" + _JOBS + r')\b'),
    ('status', r"ich\s+bin\s+(?:seit\s+\S+\s+(?:\S+\s+)?)?(?:" + _STATUS + r")\b|i(?:'m|\s+am)\s+(?:" + _STATUS + r')\b'),
    ('diet', r"ich\s+bin\s+(?:seit\s+\S+\s+(?:\S+\s+)?)?(?:" + _DIET + r")\b|i(?:'m|\s+am)\s+(?:an?\s+)?(?:" + _DIET + r")\b|ich\s+(?:esse|trinke)\s+(?:nie\b|niemals\b|keine?n?\s|nur\s|vegan|vegetarisch|gerne?\s|am\s+liebsten\s)|i\s+(?:do\s+not|don't|never|only)\s+(?:eat|drink)\s"),
    ('hand', r"ich\s+bin\s+(?:ein\s+|eine\s+)?(?:" + _HAND + r")\b|i(?:'m|\s+am)\s+(?:" + _HAND + r')\b'),
    ('relation', r"(?:mein|unser)e?\s+" + _ADJ + r'(?P<rel>' + _REL + r")\s+(?P<verb>hei(?:ß|ss)t|hei(?:ß|ss)en|ist|sind|hat|haben|arbeitet\s+(?:als|bei|in|im|für|beim)|studiert|(?:wohnt|wohnen|lebt|leben)\s+(?:in|im|bei|auf|am|nahe)|kommt\s+aus|spielt|mag|war|wurde)\s"
                 r"|(?:my|our)\s+" + _ADJ + r'(?P<rel2>' + _REL + r")(?:'s|s')?\s+(?P<verb2>names?\s+(?:is|are)|(?:is|are)\s+(?:called|named)|birthday\s+is|is|are|has|have|works\s+(?:as|at|for|in)|studies|lives?\s+(?:in|near|on|with)|plays|likes|loves|was\s+born|goes\s+to|comes\s+from)\s"),
    ('has', r"(?:ich\s+habe|wir\s+haben|i\s+have|i've\s+got|we\s+have|we've\s+got)\s+(?:noch\s+|auch\s+|also\s+)?" + _NUM + r'\s+' + _ADJ + r'(?P<rel>' + _FAMILY + '|' + _PET + r')\b'),
    ('car', r"(?:ich\s+fahre|wir\s+fahren)\s+(?:eine[nr]?|ein|nen)\s+(?!runde|umweg|kurve|test)|(?:i|we)\s+drive\s+an?\s+(?!hard\b)|(?:mein|unser)\s+(?:auto|wagen|motorrad)\s+ist\s+eine?\s|(?:my|our)\s+(?:car|motorbike|motorcycle)\s+is\s+an?\s"),
    ('language', r"i\s+speak\s+(?!to\b|with\b|for\b|about\b|of\b)|ich\s+spreche\s+(?!mit\b|von\b|über\b|für\b)|my\s+(?:native\s+language|mother\s+tongue)\s+is\s|meine\s+muttersprache\s+ist\s"),
    ('learning', r"ich\s+lerne\s+(?:gerade\s+|jetzt\s+|seit\s+\S+\s+)?|i(?:'m|\s+am)\s+(?:currently\s+)?learning\s+"),
    ('hobby', r"ich\s+spiele\s+(?!mit\b)|i\s+play\s+(?!with\b)|mein\s+hobby\s+ist\s|meine\s+hobbys\s+sind\s|my\s+hobb(?:y\s+is|ies\s+are)\s|ich\s+sammle\s|i\s+collect\s|in\s+meiner\s+freizeit\s|in\s+my\s+free\s+time\s"),
    ('like', r"my\s+favou?rite\s+[a-z]+(?:\s+[a-z]+)?\s+(?:is|are)\s|(?:i\s+(?:really\s+)?(?:prefer|like|love|enjoy|dislike|hate)|i\s+(?:do\s+not|don'?t)\s+like|ich\s+(?:bevorzuge|mag|liebe|hasse))\s+" + _NOT_ME + r"|meine?\s+lieblings[a-zäöüß]+\s+(?:ist|sind)\s"),
))
_NOT_LEARNING = re.compile(r'(?:viel|so|noch|von|aus|dazu|immer|a\s+lot|so\s+much|from|more|new\s+things)\b', re.I)
PINNED = ('name', 'home', 'birthday', 'age', 'work', 'status', 'diet', 'origin', 'car')   # one fact each; relations and pets are pinned too
_NOT = re.compile(r'\b(?:if|would|could|maybe|perhaps|wish|wenn|falls|würde|könnte|vielleicht|wünschte|angeblich|supposedly)\b', re.I)
_PASSING = re.compile(r'\b(?:heute|gestern|vorgestern|übermorgen|morgen|gerade|eben|momentan|im\s+moment|derzeit|zurzeit|zur\s+zeit|gleich|bald|(?:nächste|letzte|diese)[nrs]?\s+(?:woche|monat|jahr|nacht|wochenende)|am\s+wochenende|montag|dienstag|mittwoch|donnerstag|freitag|samstag|sonntag|minuten?|stunden?'
                      r'|today|yesterday|tomorrow|tonight|right\s+now|at\s+the\s+moment|this\s+(?:week|month|morning|evening|afternoon|weekend)|(?:next|last)\s+(?:week|month|year|night|weekend)|soon|monday|tuesday|wednesday|thursday|friday|saturday|sunday|minutes?|hours?)\b', re.I)
_AWAY = re.compile(r'\b(?:zuhause|zu\s+hause|daheim|weg|unterwegs|müde|sauer|traurig|hier|da|at\s+home|away|sick|tired|busy|here|there)\b', re.I)
_PLACE = re.compile(r'\baus\s+(?:der|dem)\s+(?:arbeit|schule|dusche|stadt|kur|urlaub|büro|training|badewanne|bett|haus|keller)\b|\bfrom\s+(?:work|school|the\s+(?:office|gym|shower|store))\b', re.I)
_DONE = re.compile(r'\b(?:\w*ge\w{2,}(?:t|en)|bekommen|verloren|besucht|erlebt|seen|met|lost|found)$', re.I)
# The text after such words is not about the owner: a translation, a story, a letter.
_FOREIGN = re.compile(r'\b(?:translate|übersetz\w*|korrigier\w*|proofread|rewrite|umschreib\w*|formulier\w*|rollenspiel|role-?play|pretend|stell\s+dir\s+vor|imagine|tu\s+so)\b'
                      r'|\b(?:schreib\w*|verfass\w*|write|draft|correct|verbesser\w*|improve|erzähl\w*|tell|lies|read|dichte)\b.{0,60}\b(?:story|geschichte|gedicht|poem|roman|novel|zitat|quote|lyrics|songtext|dialogu?e?|brief|letter|bewerbung|application|e-?mail|sentence|satz|sätze|text|post|speech|rede)\b', re.I | re.S)


def _relation(word):
    word = ' '.join(word.casefold().split())
    return next((key for key, pattern in _SAME.items() if pattern.match(word)), word)


def _stable(m, rest):
    """A sentence about a person or an animal: is it something lasting? "Meine Frau ist Ärztin" yes, "Meine Frau ist müde" no."""
    verb = ' '.join((m['verb'] or m['verb2'] or '').casefold().split())
    if verb in ('ist', 'sind', 'is', 'are'):
        return not _AWAY.search(rest) and not re.search(r'\b(?:idiot|trottel|depp|arsch\w*|jerk|asshole|moron)\b', rest, re.I) and bool(re.match(r'(?:\d|eine?\s|von\s+beruf\s|an?\s|the\s|der\s|die\s|das\s|from\s)|[A-ZÄÖÜ]', rest) or re.match(r'(?:' + _JOBS + '|' + _STATUS + '|' + _DIET + r')\b', rest, re.I) or re.search(r'\bgeboren$', rest, re.I))
    if verb in ('hat', 'haben', 'has', 'have'):
        return bool(re.search(r'\b(?:geburtstag|birthday)\b', rest, re.I) or re.match(_NUM + r'\s+' + _ADJ + r'(?:' + _FAMILY + '|' + _PET + r')\b', rest, re.I)) and not _DONE.search(rest)
    if verb in ('war', 'wurde'):
        return bool(re.search(r'\bgeboren$', rest, re.I))
    return True


def _aspect(text):
    if re.search(r'\b(?:hei(?:ß|ss)(?:t|en)|called|named|names?\s+(?:is|are))\b', text, re.I):
        return 'name'
    if re.search(r'\b(?:geburtstag|birthday|geboren|born)\b', text, re.I):
        return 'birthday'
    if re.search(r'\b\d{1,3}\s+(?:jahre|years)\b|\b(?:ist|is)\s+\d{1,3}\b', text, re.I):
        return 'age'
    return 'about'


def slots(text):
    """Which places in the picture of the owner a sentence fills, for example ['name','home'] or ['dog:name']."""
    s = _LEAD.sub('', ' '.join(str(text).replace('’', "'").split()), count=1)
    out = []
    for slot, pattern in _PATTERNS:
        m = pattern.match(s)
        if not m:
            continue
        if slot in ('relation', 'has'):
            groups = m.groupdict()
            out.append(_relation(groups.get('rel') or groups.get('rel2') or '') + ':' + ('count' if slot == 'has' else _aspect(s)))
        else:
            out.append(slot)
        break
    else:
        # The wording of a "dass" clause: "mein Hund Rex heißt"
        m = re.match(r'(?:mein|unser)e?\s+' + _ADJ + r'(' + _REL + r')\s.*\b(?:hei(?:ß|ss)(?:t|en)|ist|hat)\b', s, re.I) or re.match(r'mein(?:en?)?\s+(name)\w*\s*:', s, re.I)
        if m:
            out.append('name' if m[1].casefold() == 'name' else _relation(m[1]) + ':' + _aspect(s))
    for slot, pattern in (('name', r'\b(?:heiße\s+ich|ich\s+heiße|my\s+name\s+is|call\s+me)\b'), ('home', r'\b(?:und|and|ich|i|wir|we)\s+(?:wohnen?|leben?|live)\s+(?:in|auf|am|near|on)\b'),
                          ('work', r'\b(?:und|and|ich|i)\s+(?:arbeite|work)\s+(?:als|bei|as|at|for|in|für)\b')):
        if slot not in out and re.search(pattern, s, re.I):
            out.append(slot)
    return out


def pinned(slot):
    return slot in PINNED or ':' in slot


def facts(text, limit=3):
    """[(slots, sentence)] the owner states about their own life. Never questions, wishes, secrets, sensitive subjects or passing states."""
    if not isinstance(text, str) or len(text) > 1200 or '\n' in text.strip() and len(text.splitlines()) > 6:
        return []
    body = text.strip()
    out = []
    for a, e in sentences(body):
        s = ' '.join(body[a:e].replace('’', "'").split()).rstrip('.!;').strip()
        if '?' in s:
            continue
        if _FOREIGN.search(body[:a]) or _FOREIGN.search(s.split(':')[0]) and ':' in s:
            continue
        s = _LEAD.sub('', s, count=1).strip()
        if not 8 <= len(s) <= 200 or s[0] in '"\'“„`':
            continue
        if _NOT.search(s) or SECRET.search(s) or SENSITIVE.search(s) or DIGITS.search(s) or _PLACE.search(s):
            continue
        for slot, pattern in _PATTERNS:
            m = pattern.match(s)
            if not m:
                continue
            passing = _PASSING.search(s)
            if passing and not (slot in ('learning', 'birthday') or 'geburtstag' in s.casefold()):
                break
            if slot == 'relation' and not _stable(m, s[m.end():]) or slot == 'has' and _DONE.search(s) or slot == 'learning' and _NOT_LEARNING.match(s[m.end():]):
                break
            out.append((slots(s), s[0].upper() + s[1:] + '.'))
            break
        if len(out) >= limit:
            break
    return out


# ---- forgetting and looking ---------------------------------------------------------------------------------------------
_FORGET_ID = re.compile(r'(?:bitte\s+|please\s+)?(?:vergiss|lösche?|entferne?|forget|delete|remove)\s+(?:bitte\s+|mal\s+)?(?:die\s+|meine\s+|the\s+|my\s+)?(?:notiz|erinnerung|note|memory)\s*(?:nummer|number|nr\.?|no\.?|#)?\s*#?\s*(\d{1,9})(?:\s+bitte|\s+please)?\s*[.!]*', re.I)
_FORGET_WHAT = re.compile(r'(?:bitte\s+|please\s+)?(?:vergiss(?:\s+bitte)?\s*,?\s*dass|forget(?:\s+please)?\s+that)\s+(.{6,300}?)\s*[.!]*', re.I)
_FORGET_ALL = re.compile(r"(?P<sure>(?:ja|yes)\s*[,.!:]?\s*)?(?:bitte\s+|please\s+)?(?:(?:vergiss|lösche?)(?:\s+bitte)?\s+alles(?:\s*,?\s*was\s+du)?\s+über\s+mich(?:\s+(?:weißt|weisst|gespeichert\s+hast|gemerkt\s+hast|wieder|bitte))*"
                         r"|(?:forget|delete|erase)\s+(?:everything|all)(?:\s+(?:that\s+)?you\s+(?:know|remember|saved|have\s+saved))?\s+about\s+me(?:\s+please)?)\s*[.!]*", re.I)
_ASK_MEMORY = re.compile(
    r"was (?:weißt|weisst) du (?:alles |schon |eigentlich )?(?:über|von) mi(?:ch|r)|was hast du (?:dir )?(?:alles |schon |bisher )?(?:über mich |von mir )?(?:gemerkt|gespeichert|behalten|notiert)"
    r"|(?:zeig|zeige|liste)(?: mir)?(?: bitte| mal)? (?:alle |meine |deine )?(?:notizen|erinnerungen)(?: (?:über mich|an))?|welche notizen (?:hast du|gibt es)(?: über mich)?"
    r"|what do you (?:know|remember) about me|what (?:have you|did you) (?:remember(?:ed)?|sav(?:ed|e)|kept|keep|stored?|note|noted)(?: about me| so far)?"
    r"|(?:show|list)(?: me)? (?:all )?(?:my|your) (?:notes|memories)(?: about me)?|what notes do you have(?: about me)?")


def passing(text):
    """It is about today or this moment, not something lasting."""
    return bool(_PASSING.search(text))


def is_request(text):
    """A question or an order to her, not a statement."""
    return bool(_QUESTION_START.match(text.strip()) or _REQUEST_START.match(text.strip()) or text.strip().endswith('?'))


def forget(text):
    """{'id': 12}, {'about': words} or {'all': True, 'sure': …} when the owner asks her to forget something she keeps, else None."""
    if not isinstance(text, str) or not 6 <= len(text.strip()) <= 340 or '\n' in text.strip():
        return None
    s = text.strip().replace('’', "'")
    m = _FORGET_ALL.fullmatch(s)
    if m:
        return {'all': True, 'sure': bool(m['sure'])}
    m = _FORGET_ID.fullmatch(s)
    if m:
        return {'id': int(m[1])}
    m = _FORGET_WHAT.fullmatch(s)
    return {'about': m[1].strip()} if m else None


def asks_memory(key):
    """The owner asks what she keeps about them. Expects the plain key of native_intents."""
    return isinstance(key, str) and len(key) <= 80 and bool(_ASK_MEMORY.fullmatch(key))
