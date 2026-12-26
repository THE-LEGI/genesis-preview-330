"""Update 78: she leads a small team of open language models on this phone. They help her to be right; she decides nothing about herself.

She leads the models the owner has installed for her and measures herself against them. She never turns to the AI of anybody else, never tries to get
into one, and never takes one over. Eight rules, each with the place in the code that holds it:

  1 blind        nobody sees another answer before giving one, and models with the same root have one vote together     (step, one_voice)
  2 same exam    every newcomer gets the same tasks as she did, and a leader who is replaced stays as the reserve       (examine, promote)
  3 owner        only the owner adds, exchanges or removes a model; no step in here can do it                            (steps are ask and run only)
  4 phone first  privacy, battery and the owner's time come before any question to a guest                               (may_ask, offers)
  5 task only    a guest reads the text of the task and nothing else: no name, no memory, no chat                        (task_text)
  6 earned       what a guest is asked for follows from its checked results in that kind of task, never from its tone     (RULES, standing)
  7 open         a disagreement is written down and shown, and then nobody says "certain"                                (outcome, keep)
  8 no judge     tests, calculations, quotes, keys and the owner decide what is right, never she and never another model  (native_team_tasks.right, tasks.same)
"""
import base64
import json
import re
import time

import native_conversations as conversations
import native_english
import native_gguf as gguf
import native_intents as intents
import native_mind as mind
import native_numbers as numbers
import native_record as record
import native_remember as remember
import native_team_tasks as closed

SETTING = 'team78'
OWN_TRIES, OWN_ENOUGH, GUEST_TRIES, GUEST_ENOUGH = 5, 3, 3, 2      # she stops when three of her answers are equal, a guest when two are
STALE = 1500                      # seconds without a step: nobody waits for this opinion any more
_ID = re.compile(r'[a-z0-9][a-z0-9._-]{1,60}')


# ---- keeping it -----------------------------------------------------------------------------------------------------

def load(core):
    raw = core.setting(SETTING, '')
    try:
        s = json.loads(core.unpack_text(base64.b64decode(raw, validate=True))) if raw else {}
    except Exception:
        s = {}
    if not isinstance(s, dict):
        s = {}
    for key, empty in (('members', {}), ('exam', {}), ('led', []), ('log', []), ('opinion', {}), ('finds', []), ('scout', {}), ('n', 0)):
        if type(s.get(key)) is not type(empty):
            s[key] = empty
    return s


def store(core, s):
    core.put_setting(SETTING, base64.b64encode(core.seal_text(json.dumps(s, ensure_ascii=False))).decode('ascii'))


# ---- who belongs to the team ----------------------------------------------------------------------------------------

def known(x):
    """The facts about one model, as the app gives them, or None. The app takes them from its own list and from the checked file."""
    if not isinstance(x, dict) or not isinstance(x.get('id'), str) or not _ID.fullmatch(x['id']):
        return None
    word = lambda key, most: ' '.join(str(x.get(key) or '').split())[:most]
    size, load_ms = x.get('size'), x.get('load_ms'); sha = word('sha', 64)
    return {'id': x['id'], 'label': word('label', 80) or x['id'], 'arch': word('arch', 40), 'family': word('family', 24) or gguf.family(word('arch', 40), '', word('label', 80)), 'size': size if type(size) is int and size > 0 else 0,
            'sha': sha if re.fullmatch(r'[0-9a-f]{64}', sha) else '', 'thinks': x.get('thinks') is True, 'load_ms': load_ms if type(load_ms) is int and 0 < load_ms < 900000 else 0}


def guests(value):
    """The guests that can answer now, from what the app says about the phone."""
    out = []
    for x in value[:20] if isinstance(value, list) else []:
        m = known(x)
        if m and m['id'] not in [o['id'] for o in out]:
            out.append(m)
    return out


# ---- a new file, and who may lead -----------------------------------------------------------------------------------

def staged(path):
    """A file that wants to become a guest: plain code reads its head before the engine ever does. The weights lie on the memory card, so only the name of the file is fixed, not its folder."""
    import pathlib
    p = pathlib.Path(str(path or ''))
    if p.is_symlink() or not re.fullmatch(r'guest-[a-z0-9][a-z0-9._-]{1,60}\.gguf\.part', p.name) or p.parent.name != 'guests' or not p.is_file():
        raise ValueError('Invalid staging file.')
    h = gguf.of_file(p); gguf.check(h); f = gguf.facts(h)
    return {'installed': True, 'slot': 'guest', 'name': f['name'], 'architecture': f['architecture'], 'quantization': f['quantization'], 'family': f['family'], 'thinks': f['thinks'], 'size_bytes': p.stat().st_size, 'compatible_candidate': True}


def led(core, architecture, size):
    """The chat model is no Qwen model. Is it one the owner has made the leader after its exam? Nothing else is let in through the place of the chat model."""
    return any(x.get('size') == size and x.get('arch') == architecture for x in load(core)['led'])


def promote(core, data, now=None):
    """The owner makes a guest the leader. This only notes that this very file may stand in the place of the chat model; the app exchanges the files, checks every byte and keeps the old leader."""
    if data.get('confirmed') is not True:
        raise ValueError('Confirm this action first.')
    m = known(data.get('facts')); now = int(now if now is not None else time.time())
    if m is None or m['id'] != data.get('id') or not m['size'] or not m['arch']:
        raise ValueError('This model does not belong to the team.')
    s = load(core)
    s['led'] = ([x for x in s['led'] if x.get('id') != m['id']] + [{'id': m['id'], 'size': m['size'], 'arch': m['arch'], 't': now}])[-12:]
    store(core, s)
    return {'id': m['id']}


# ---- does the owner ask for it? -------------------------------------------------------------------------------------

_WHO = r'(?:the others?|the other (?:ones?|ais?|models?)|(?:your|the) (?:team|guests?|other ais?|other models?|colleagues?)|another (?:ai|model|one)|somebody else|someone else|granite|ministral|mistral)'
_WER = r'(?:(?:die|den|deine|deinen|das|dein) (?:anderen?|team|gast|gäste|andere (?:ki|modell)|anderen (?:kis?|modelle)|kollegen)|(?:eine|ein) (?:andere ki|anderes modell)|(?:jemand|jemanden) anderen?|granite|ministral|mistral)'
_ASKS = (('team', r'(?:(?:please |can you |could you |i (?:want|need|would like) )*(?:to )?(?:get |ask (?:for )?|give me |fetch |have )?(?:me )?(?:a |another |one more )?(?:second|other|another) opinion(?: on (?:this|that|it)| about (?:this|that|it))?(?: please)?'
                  r'|(?:please |can you |could you |then |now |and )*ask ' + _WHO + r'(?: about (?:this|that|it)| too| as well| what (?:it|they) thinks?)?(?: please)?|what (?:do|does|would) ' + _WHO + r' (?:say|think|mean)(?: about (?:this|that|it)| to that)?'
                  r'|(?:bitte |kannst du |könntest du |ich (?:will|möchte|brauche|hätte gern) |hol(?:e|st)?(?: du)? |gib |dir |mir |noch )*(?:eine |ne )?(?:zweite|andere) meinung(?: dazu| davon| bitte| ein| einholen| holen| geben| haben| hören)*'
                  r'|(?:bitte |dann |jetzt |und |kannst du |könntest du )*(?:frag|frage|fragst du|befrag|befrage) (?:doch |mal |bitte |auch )*' + _WER + r'(?: dazu| danach| auch| mal| bitte| was (?:er|sie|es) (?:meint|sagt|denkt))*|(?:kannst|könntest) du (?:mal |bitte |auch )*' + _WER + r' (?:dazu |mal |auch )*(?:fragen|befragen)'
                  r'|was (?:sagt|sagen|meint|meinen|denkt|denken) (?:denn |eigentlich )?' + _WER + r'(?: dazu| davon| darüber)?)'),
         ('sure', r'(?:(?:are|r) you (?:really |quite |absolutely |very |100 )*(?:sure|certain|positive)(?: about (?:that|this|it)| of (?:that|this|it)| that s (?:right|true|correct))?|how (?:sure|certain|confident) are you(?: about (?:that|this|it)| of (?:that|this|it))?'
                  r'|is (?:that|this|it) (?:really |actually |definitely )*(?:right|true|correct|so)|(?:please |can you |could you )*(?:double check|recheck|check)(?: (?:that|this|it|your answer))?(?: again| once more| please)*'
                  r'|bist du (?:dir )?(?:da |dabei |wirklich |ganz |echt |absolut |auch )*(?:sicher|bei der antwort sicher)(?: damit)?|wie sicher (?:bist du(?: dir)?(?: da| dabei| damit)?|ist das)|(?:und )?(?:stimmt das|ist das|ist es)(?: denn| auch| wirklich| echt| tatsächlich| so| ganz sicher)*(?: richtig| wahr| korrekt| so)?'
                  r'|(?:bitte |kannst du |könntest du )*(?:überprüf|überprüfe|prüf|prüfe|check|checke) (?:das|es|deine antwort)(?: bitte| noch einmal| nochmal| noch mal| nach)*|(?:kannst|könntest) du (?:das|es|deine antwort) (?:bitte |noch einmal |nochmal |noch mal )*(?:prüfen|überprüfen|checken))'))
_LEAD = r'(?:(?:hm+|ok|okay|and|und|but|aber|well|na|also|gen|genesis|hey|wait|moment|really|wirklich|echt) )*'
_ASKS = tuple((name, re.compile(_LEAD + pattern)) for name, pattern in _ASKS)
_BEFORE = re.compile(r'(?is)^\s*(?:please |bitte )?(?:(?:get |give me |i want )?(?:a )?second opinion(?: on)?|ask the others|(?:eine |hol (?:dir )?(?:eine )?)?zweite meinung(?: zu)?|frage? (?:mal )?die anderen)\s*[:,–-]\s*(\S.{5,})$')


def asked(text):
    """('team', '') the owner wants the others to be asked, ('sure', '') wants to know whether the last answer is right, ('team', question) asks something new at once, or ('', '')."""
    if not isinstance(text, str) or len(text) > 2000 or text.lstrip().startswith(('"', '“', '„', '`')):
        return '', ''
    m = _BEFORE.match(text)
    if m:
        return 'team', m.group(1).strip()
    if len(text) > 120 or '\n' in text.strip():
        return '', ''
    k = intents.key(text)
    return next((name for name, pattern in _ASKS if pattern.fullmatch(k)), ''), ''


def last_turn(core):
    """The newest question and answer of the open conversation that came from her own head, not from a tool and not from her team."""
    with core.db() as c:
        rows = c.execute("SELECT h.mode,h.prompt,h.answer FROM history h JOIN chat_turns t ON t.turn_id=h.id WHERE t.conv=? AND h.mode IN ('chat','chat_system') ORDER BY h.id DESC LIMIT 6", (conversations.active(core),)).fetchall()
    for n, (mode, q, a) in enumerate(rows):
        if not isinstance(q, str) or not isinstance(a, str) or asked(q)[0]:
            continue
        return {'question': q.strip(), 'answer': a.strip(), 'tool': mode == 'chat_system', 'before': [[x[1], x[2]] for x in rows[n + 1:n + 3] if isinstance(x[1], str) and isinstance(x[2], str)][::-1]}
    return None


# ---- what a guest may be asked --------------------------------------------------------------------------------------

_CLOSE = re.compile(r"(?i)\b(?:my|our|mein\w{0,2}|unser\w{0,2})\s+(?:\w+\s+)?(?:wife|husband|son|daughter|mother|father|mum|mom|dad|parents|brother|sister|boss|friends?|doctor|address|phone|number|name|birthday|partner|girlfriend|boyfriend|child(?:ren)?|kids?|neighbou?rs?|colleagues?|"
                    r"salary|account|family|wohnung|haus|frau|mann|sohn|tochter|mutter|vater|mama|papa|eltern|bruder|schwester|chef\w{0,2}|freund\w{0,4}|arzt|ärztin|adresse|telefon\w*|nummer|geburtstag|kind(?:er)?|nachbar\w{0,3}|kolleg\w{1,5}|gehalt|konto|familie)\b")
_FEEL = re.compile(r"(?i)\b(?:i feel|i(?: a|['’])m (?:so |very |really )?(?:sad|lonely|afraid|scared|depressed|anxious|angry|happy|tired|in love)|i love|i miss|ich fühle|ich bin (?:so |sehr |ganz )?(?:traurig|einsam|ängstlich|wütend|glücklich|müde|verliebt|fertig|deprimiert)|ich habe angst|ich liebe|ich vermisse|mir geht es (?:nicht |sehr |gar )*(?:gut|schlecht))\b")
_STORY = re.compile(r"(?i)\b(?:story|poem|joke|song|lyrics|fairy ?tale|novel|limerick|roleplay|geschichte|gedicht|witz|lied|liedtext|märchen|roman|rollenspiel|reim)\b")
_MAKE = re.compile(r"(?i)^\W*(?:please |bitte |can you |could you |kannst du |könntest du )*(?:write|tell|make up|compose|invent|sing|schreib|schreibe|erzähl|erzähle|dichte|erfinde)\b")
_KNOWN = re.compile(r"(?:(?i:\bhei(?:ß|ss)(?:e|t|en)|\bname (?:is|ist)|\bnamed|\bcalled|\bgenannt|\bnamens))\s+([A-ZÄÖÜ][\w-]+(?:\s+[A-ZÄÖÜ][\w-]+)?)")


def _names(core):
    """Names of people the owner has told her about. They never stand in the question for a guest."""
    out = set()
    for note in remember.owner_notes(core)[:300]:
        for m in _KNOWN.finditer(note['text']):
            out.update(w for w in m.group(1).split() if len(w) > 2)
    return out


def kept_back(core, question):
    """Why no guest is asked: 'private', 'self', 'feelings', 'story', 'talk', 'long', or '' when one may be. A guest runs on this phone too, but it reads the bare task and nothing about people."""
    import native_talk as talk
    import native_work as work
    q = ' '.join(str(question or '').split())
    if len(q) < 6 or not re.search(r'\w{3}', q):
        return 'talk'
    if len(q) > 4000:
        return 'long'
    if core.MEMORY_PRIVATE.search(q) or remember.private(core, q) or _CLOSE.search(q) or re.search(r'\S+@\S+|\b\d{7,}\b', q) or set(re.findall(r'\w[\w-]+', q)) & _names(core):
        return 'private'
    if talk.asked(q) or work.mine_asked(q) or intents.self_intent(q):
        return 'self'
    if _FEEL.search(q):
        return 'feelings'
    if _STORY.search(q) and _MAKE.search(q):
        return 'story'
    return '' if '?' in q or len(q.split()) >= 3 else 'talk'


BACK = {'private': ('This is about you or people you know. That stays between us; I do not ask another model about it.', 'Hier geht es um dich oder um Menschen, die du kennst. Das bleibt unter uns; danach frage ich kein anderes Modell.'),
        'self': ('This is about me. No other model can know that; what I say about myself is measured on this phone.', 'Hier geht es um mich. Das kann kein anderes Modell wissen; was ich über mich sage, ist auf diesem Handy gemessen.'),
        'feelings': ('For feelings there is no right or wrong, so I do not let others vote on it.', 'Bei Gefühlen gibt es kein Richtig oder Falsch, darum lasse ich andere nicht darüber abstimmen.'),
        'story': ('A story is neither right nor wrong, so there is nothing to check.', 'Eine Geschichte ist weder richtig noch falsch, darum gibt es nichts zu prüfen.'),
        'talk': ('I see no question in this that another model could check.', 'Darin sehe ich keine Frage, die ein anderes Modell prüfen könnte.'),
        'long': ('This text is too long for a second opinion. Ask me one question about it.', 'Dieser Text ist zu lang für eine zweite Meinung. Stell mir eine einzelne Frage dazu.')}


# ---- the kind of question -------------------------------------------------------------------------------------------

_QUANTITY = re.compile(r"(?i)\b(?:how (?:many|much|long|far|old|fast|high|large|big|heavy)|what (?:is|are|was) the (?:\w+ ){0,2}(?:total|sum|price|average|difference|share|percentage|area|speed|number)|when|at what time|wie (?:viele?n?|lange|weit|alt|schnell|hoch|groß|gross|schwer|teuer)|wieviele?|was kostet|wie heißt die (?:\w+ ){0,2}zahl|um wie viel|wann)\b")
_NUMBER_WORD = re.compile(r"(?i)\b(?:\d[\d.,:]*|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|half|twice|double|zwei|drei|vier|fünf|sechs|sieben|acht|neun|zehn|elf|zwölf|hälfte|halb\w*|doppelt|dutzend|dozen)\b")
_LANGUAGE = re.compile(r"(?i)\b(?:artikel|article|plural|mehrzahl|einzahl|präteritum|perfekt|partizip|dativ|akkusativ|genitiv|gegenteil|rechtschreibung|schreibweise|schreibt man|geschrieben|lücke|redewendung|the gap|der,? die oder das|dass oder das|das oder dass|seit oder seid|übersetz\w*|auf (?:deutsch|englisch)|german word|english word|in german|in english|german saying|german sentence|spelled|spelling|past tense|opposite of|translate)\b")
_PUZZLE = re.compile(r"(?i)\b(?:day of the week|weekday|wochentag|next number|nächste zahl|which direction|himmelsrichtung|if all|wenn alle|in \d+ (?:days|tagen))\b")
_CLOSED = re.compile(r"(?i)^(?:\W*(?:and|und|so|also|then|dann|but|aber|please|bitte|tell me|sag mir)\W+)*(?:who|whose|when|where|what(?:['’]s| is| was)(?: not)? (?:the|\d|\w+er\b)|what (?:year|day|time|colou?r|city|country|language|number|name)|what does .{1,60} stand for|at what|how (?:many|much|old|long|far|high|big|large|fast|heavy|tall|deep)|is|are|was(?! (?:ist|sind|war|waren|kann|macht|soll|bedeutet|heißt|passiert|gibt|hat|wird|sagt))|were|does|do|did|can|has|have|"
                     r"wer|wessen|wem|wann|wo|woher|wohin|wofür steht|was (?:ist|war) (?:der|die|das|\d|\w+er\b)|wie (?:viele?n?|alt|lange|weit|hoch|groß|gross|schnell|schwer|tief|heißt|heißen|hieß|lautet|teuer)|wieviele?|ist|sind|war|waren|hat|haben|hatte|kann|können|gibt|darf|dürfen|muss|wird|wurde|wurden|steht)\b|\b(?:which|welche[rsmn]?)\b")
_VERB_FIRST = re.compile(r"^\W*(?:(?:Und|Aber|Dann|Bitte)\s+)?[A-ZÄÖÜa-zäöü][a-zäöüß]{2,}(?:t|en|st|nn|rf|ll|uss)\s+(?:(?:man|es|der|die|das|den|dem|ein\w{0,2}|mein\w{0,2}|ich|du|er|sie|wir|ihr|alle|jede[rsn]?)\s|[A-ZÄÖÜ\d])")      # Gehört Anna …? Schreibt man …? Kann ich …?
_WIDE = re.compile(r"(?i)\b(?:why|how (?:do|does|did|can|could|would|should|to)|explain|describe|compare|difference between|advantages|pros and cons|meaning of|should (?:i|we|you|one)|would you|recommend|advice|opinion|best way|warum|wieso|weshalb|wie (?:kann|könnte|soll|sollte|geht|funktioniert|macht|mache|baut|bekomme)|erklär\w*|beschreib\w*|vergleich\w*|unterschied\w*|vorteile?|nachteile?|soll(?:te|ten|en)? (?:ich|man|wir)|empfiehl\w*|empfehl\w*|tipps?|meinst|meinung)\b")


def _parts(question):
    """The question itself, and how many letters of facts stand around it."""
    q = ' '.join(str(question or '').split()); found = re.findall(r'(?:[^.!?]|\.(?=\d)|(?<=\d)\.)*\?', q)
    ask = (found or [q])[-1].strip()
    return q, ask, len(q) - len(ask)


def kind_of(question):
    """The kind of a question as in the exam: sum, logic, reading, german, fact; or 'open': there is no one short answer that code could compare."""
    q, ask, around = _parts(question)
    if '?' not in q and not _CLOSED.search(ask) or _WIDE.search(ask):
        return 'open'
    choice = bool(closed.options(q))
    if not choice and not _CLOSED.search(ask) and not _QUANTITY.search(ask) and not _VERB_FIRST.search(ask):
        return 'open'
    if _LANGUAGE.search(q) and around < 240:
        return 'german'
    if around >= 240 and not choice:
        return 'reading'
    if _QUANTITY.search(ask) and len(_NUMBER_WORD.findall(q)) >= 2:
        return 'sum'
    return 'logic' if _PUZZLE.search(q) or around > 20 and not choice else 'fact'


_HANGS = re.compile(r"(?i)^\W*(?:and|und|but|aber|then|dann|or|oder|also|what about|how about|was ist mit|wie ist es mit)\b|\b(?:he|she|it|they|him|her|his|hers|its|their|them|this|that|these|those|there|then|er|sie|es|ihn|ihm|ihr|ihre[rmns]?|sein|seine[rmns]?|dort|da|davon|darin|damit|dafür|dazu|daran|darauf|das|dieser?|diese[smn]|jener?|jene[smn]|dessen|deren)\b")


def hangs(question):
    """A short question that can only be understood with the talk before it: it begins with "and", or it says "he" or "it" and names nothing."""
    q, ask, around = _parts(question); m = _HANGS.search(q)
    return bool(m) and len(q) <= 160 and around <= 20 and (m.start() < 3 and re.match(r'(?i)\W*(?:and|und|but|aber|then|dann|or|oder|also|what about|how about|was ist mit|wie ist)\b', q) is not None or not re.search(r'(?<=\s)["„“”(]?(?:[A-ZÄÖÜ][\w-]{2,}|\d)', q))


# ---- one opinion ----------------------------------------------------------------------------------------------------

# What the measurement with the real models said (see the numbers at RULES): how a question of each kind is asked, and whether a guest makes her better there.
WORK = {'sum': 1, 'logic': 1, 'reading': 1, 'german': 1, 'fact': 0}
RULES = {'sum': True, 'logic': True, 'reading': True, 'german': True, 'fact': True, 'open': False}


def _exact(question, german):
    """The exact calculators of the app. A sum is worked out by code, not by a vote."""
    import native_bridge
    try:
        r = numbers.calculate(question, german) or native_bridge._calculated(question, german)
    except Exception:
        return ''
    return str(r.get('answer') or '').strip() if isinstance(r, dict) else ''


def choose(core, able, leader, kind=''):
    """The guest that is asked: another root than hers, the best one for this kind of question so far, else the one that was there first."""
    s = load(core); hers = (leader or {}).get('family') or 'qwen'; others = [g for g in able if g['family'] != hers]
    def rank(g):
        right, n = _score(s, g['id'], kind)
        return -(right + 1) / (n + 2)
    return min(others, key=rank) if others else None


def plan(core, question, answer='', before=(), able=(), leader=None, by='owner', wants='team', now=None):
    """Lays out an opinion. Returns the state, which every step changes, or {'op': 'done', …} when it is decided at once."""
    now = int(now if now is not None else time.time()); de = native_english.language() == 'de'; q = str(question or '').strip()
    o = {'q': q[:4000], 'a': str(answer or '').strip()[:6000], 'de': de, 'say': numbers.is_german(q, de), 'by': by, 'kind': kind_of(q), 't': now, 'seed': now % 90000 + 1, 'mine': [], 'theirs': [], 'stage': 'mine', 'guest': None, 'why': '', 'sent': '', 'talk': [], 'ms': 0, 'tokens': 0}
    exact = _exact(q, o['say'])
    if exact:
        o['stage'] = 'done'; o['exact'] = exact
        return o
    g = choose(core, able, leader, o['kind']); wide = o['kind'] == 'open'
    if g and (wants == 'team' and by == 'owner' or RULES.get(o['kind'])):
        o['guest'] = {k: g[k] for k in ('id', 'label', 'family')}
    elif not g:
        o['why'] = 'none'
    if hangs(q) and before:
        o['talk'] = [[str(x[0])[:500], str(x[1])[:800]] for x in list(before)[-2:]]; o['stage'] = 'alone'
    elif wide:
        o['stage'] = 'guest' if o['guest'] else 'done'
    return o


ALONE = 'root ::= [^\\n]{6,300}'


def step(o):
    """What has to be done next: a question to her or to the guest. None: everything is there. Her own answers never stand in what the guest reads, and the other way round."""
    while True:
        if o['stage'] == 'alone':
            talk = '\n'.join(('Person: %s\nYou: %s') % (q, a) for q, a in o['talk'])
            return {'op': 'ask', 'prompt': 'This was said:\n' + talk + '\nPerson: ' + o['q'] + '\n\nWrite the last question of the person once more, in the same language, so that it can be understood without the talk before it. Change nothing else and do not answer it. Write only the question.',
                    'system': closed.SYSTEM, 'grammar': ALONE, 'tokens': 90, 'temperature': 0.1, 'seed': o['seed'], 'think': 0, 'line': ('Understanding the question…', 'Verstehe die Frage…')}
        if o['stage'] == 'mine':
            if len(o['mine']) >= OWN_TRIES or favourite(o['mine'], o['q'])[1] >= OWN_ENOUGH:
                o['stage'] = 'guest' if o['guest'] else 'done'
                continue
            return {**_task(o), 'seed': o['seed'] + 7919 * len(o['mine']), 'line': ('Answering it once more without looking at my answer…', 'Beantworte es noch einmal, ohne auf meine Antwort zu sehen…')}
        if o['stage'] == 'guest':
            most = 1 if o['kind'] == 'open' else GUEST_TRIES
            if len(o['theirs']) >= most or favourite(o['theirs'], o['q'])[1] >= GUEST_ENOUGH:
                o['stage'] = 'done'
                continue
            task = _task(o); o['sent'] = task['prompt']
            return {**task, 'who': 'guest', 'guest': o['guest']['id'], 'seed': o['seed'] + 104729 + 7919 * len(o['theirs']), 'line': ('Asking %s…' % o['guest']['label'], 'Frage %s…' % o['guest']['label'])}
        return None


def _task(o):
    """The bare task: the question and the form of the answer. Nothing else ever goes to a guest."""
    if o['kind'] == 'open':
        return {'op': 'ask', 'prompt': o['q'] + ('\n\nAntworte in höchstens 120 Wörtern.' if o['say'] else '\n\nAnswer in at most 120 words.'), 'system': closed.SYSTEM, 'grammar': '', 'tokens': 320, 'temperature': 0.3, 'think': 0}
    form = closed.asking(o['q'], o['say'], WORK.get(o['kind'], 0))
    return {'op': 'ask', 'prompt': form['prompt'], 'system': closed.SYSTEM, 'grammar': form['grammar'], 'tokens': form['tokens'], 'temperature': 0.6, 'think': 0}


def take(core, o, data):
    """What came out of a step. Text of a guest is data: only a short answer of it is kept, never an instruction."""
    text = str(data.get('text') or '')
    for key, name in (('ms', 'millis'), ('tokens', 'tokens')):
        v = data.get(name); o[key] += v if type(v) is int and 0 <= v < 3600000 else 0
    if data.get('failed'):
        if o['stage'] == 'guest':
            o['why'] = str(data['failed'])[:20]; o['stage'] = 'done'
        elif o['stage'] == 'alone':
            o['stage'] = 'mine'
        else:
            raise ValueError('The model gave no answer.')
        return
    if o['stage'] == 'alone':
        new = ' '.join(text.split()).strip(' "“”„'); o['talk'] = []
        if 6 <= len(new) <= 300 and not kept_back(core, new):
            o['q'] = new; o['kind'] = kind_of(new)
        else:
            o['guest'] = None; o['why'] = 'private'                          # what cannot stand alone stays with her
        if not o['guest'] and o['kind'] == 'open':
            o['stage'] = 'done'
        else:
            o['stage'] = 'guest' if o['kind'] == 'open' else 'mine'
        return
    got = ' '.join(text.split())[:1500] if o['kind'] == 'open' else closed.reading(text)
    o['mine' if o['stage'] == 'mine' else 'theirs'].append(got)


def favourite(answers, question=''):
    """The answer that came most often and how often, after code has made them equal in form. ('', 0): no two of them agree on more than another pair does."""
    groups = []
    for a in answers:
        if not a:
            continue
        g = next((g for g in groups if closed.same(g[0], a, question)), None)
        if g:
            g.append(a)
        else:
            groups.append([a])
    groups.sort(key=len, reverse=True)
    if not groups or len(groups) > 1 and len(groups[0]) == len(groups[1]):
        return ('', 0) if not groups or len(answers) > 1 else (groups[0][0], 1)
    return min(groups[0], key=len), len(groups[0])


# ---- what is said in the end ----------------------------------------------------------------------------------------

def _score(s, who, kind=''):
    """Right and all answers of one model in the exam on this phone: of one kind, or of all short questions."""
    got = s['exam'].get(who, {}).get('got') or {}; n = [v[0] for name, v in got.items() if name.startswith('q') and (not kind or closed.kind(name) == kind)]
    return sum(n), len(n)


def together(s, a, b, kind=''):
    """How often it was right when both said the same in the exam on this phone: (right, all such cases), and how often they did not say the same: (hers right, the guest's right, cases)."""
    x = s['exam'].get(a, {}).get('got') or {}; y = s['exam'].get(b, {}).get('got') or {}; same = right = apart = hers = theirs = 0
    for name in x:
        if name in y and name.startswith('q') and (not kind or closed.kind(name) == kind):
            if x[name][0] and y[name][0] or not x[name][0] and not y[name][0] and closed.same(x[name][1], y[name][1], closed.by_name(name)['text']):
                same += 1; right += x[name][0]
            else:
                apart += 1; hers += x[name][0]; theirs += y[name][0]
    return (right, same), (hers, theirs, apart)


ENOUGH = 20                       # so many cases before she speaks about how often something was right


def _known(core, o, leader, end):
    """What the exam says about such a case, as one sentence with its numbers, or ''."""
    if not leader or not o['guest']:
        return ''
    s = load(core)
    for kind in (o['kind'], ''):
        both, apart = together(s, leader['id'], o['guest']['id'], kind); what = closed.NAMES.get(kind, ('', ''))[1 if o['de'] else 0]
        if end == 'agree' and both[1] >= ENOUGH:
            return (('Wenn wir in der Prüfung%s dasselbe sagten, war es %d von %d Mal richtig.' if o['de'] else 'When we said the same in the exam%s, it was right %d times out of %d.') % ((' (%s)' % what) if kind else '', both[0], both[1]))
        if end == 'differ' and apart[2] >= ENOUGH:
            return (('Wenn wir in der Prüfung%s Verschiedenes sagten, hatte ich %d Mal recht und %s %d Mal, bei %d Fragen.' if o['de'] else 'When we differed in the exam%s, I was right %d times and %s %d times, in %d questions.') % ((' (%s)' % what) if kind else '', apart[0], o['guest']['label'], apart[1], apart[2]))
    return ''


_FAILED = {'none': ('There is no second model on this phone, so I could only ask myself.', 'Auf diesem Handy ist kein zweites Modell, darum konnte ich nur mich selbst fragen.'), 'private': ('I did not ask another model, because the question cannot be separated from our talk.', 'Ein anderes Modell habe ich nicht gefragt, weil sich die Frage nicht von unserem Gespräch trennen lässt.'),
           'no_model': ('The file of %s is not in order or not here, so I could only ask myself.', 'Die Datei von %s fehlt oder ist nicht in Ordnung, darum konnte ich nur mich selbst fragen.'), 'memory': ('There is too little free memory for %s right now, so I could only ask myself.', 'Für %s ist gerade zu wenig Arbeitsspeicher frei, darum konnte ich nur mich selbst fragen.'),
           'time': ('%s took too long, so I could only ask myself.', '%s hat zu lange gebraucht, darum konnte ich nur mich selbst fragen.'), 'error': ('%s gave no usable answer, so I could only ask myself.', '%s hat keine brauchbare Antwort gegeben, darum konnte ich nur mich selbst fragen.')}


def outcome(core, o, leader=None, look=False):
    """The end of an opinion: one honest sentence, and both answers when they differ. Code decides what kind of end it is; nobody votes on what a calculator or a test can decide."""
    k = 1 if o['de'] else 0; w = lambda en, de: de if k else en; guest = o['guest']; name = guest['label'] if guest else ''
    out = {'op': 'done', 'kind': o['kind'], 'hers': '', 'guest': '', 'name': name, 'sent': o['sent'] if o['theirs'] else '', 'look': '', 'known': '', 'q': o['q']}
    if o.get('exact'):
        holds = closed.holds(o['a'], o['exact'], o['q']) if o['a'] else None
        return {**out, 'end': 'exact', 'hers': o['exact'], 'text': (w('Yes. ', 'Ja. ') if holds else '') + w('This was calculated by a program and not guessed: ', 'Das hat ein Rechenprogramm ausgerechnet und niemand geraten: ') + o['exact']}
    if o['kind'] == 'open':
        said = next((x for x in o['theirs'] if x), '')
        if said:
            return {**out, 'end': 'both', 'guest': said, 'text': w('There is no single right answer here that I could count or test. This is what %s says without having seen my answer:', 'Hier gibt es nicht die eine richtige Antwort, die ich zählen oder prüfen könnte. Das sagt %s, ohne meine Antwort gesehen zu haben:') % name + '\n\n' + said}
        why = _FAILED.get(o['why'] or 'error', _FAILED['error'])[k]; why = why % name if '%s' in why else why
        return {**out, 'end': 'none', 'text': w('I cannot check this with short questions. ', 'Das kann ich nicht mit kurzen Fragen prüfen. ') + why}
    mine, n = favourite(o['mine'], o['q']); other, m = favourite(o['theirs'], o['q']); mine = mine if n >= 2 else ''; other = other if m >= 2 else ''; out['hers'] = mine; out['guest'] = other
    holds = closed.holds(o['a'], mine, o['q']) if o['a'] and mine else None
    count = lambda x, all_: w('%d of %d times', '%d von %d Mal') % (x, len(all_))
    if mine and other and closed.same(mine, other, o['q']):
        end = 'agree'; out['known'] = _known(core, o, leader, end)
        text = (w('Yes. I answered it anew and got the same: ', 'Ja. Ich habe es neu beantwortet, und es kam dasselbe heraus: ') if holds else w('No, I take my first answer back. Asked again I get: ', 'Nein, ich nehme meine erste Antwort zurück. Neu gefragt sage ich: ') if holds is False else w('The answer is: ', 'Die Antwort ist: ')) + mine + '. ' + \
            w('%s says so too, without having seen my answer.', '%s sagt das auch, ohne meine Antwort gesehen zu haben.') % name
    elif mine and other:
        end = 'differ'; out['known'] = _known(core, o, leader, end); s = load(core); a, b = (_score(s, x, o['kind']) for x in ((leader or {}).get('id', ''), guest['id']))
        rows = [(w('I say', 'Ich sage'), mine, count(n, o['mine'])), (name + w(' says', ' sagt'), other, count(m, o['theirs']))]
        if a[1] and b[1] and (b[0] + 1) / (b[1] + 2) > (a[0] + 1) / (a[1] + 2):
            rows.reverse()                                       # the one with the better record in this kind of question stands first
        text = w('We do not agree, so this is open.', 'Wir sind uns nicht einig, darum ist das offen.') + ''.join('\n%s: %s (%s)' % r for r in rows)
    elif mine:
        end = 'alone'; steady = n >= OWN_ENOUGH
        text = (w('Asked again I get the same: ', 'Neu gefragt sage ich dasselbe: ') if holds else w('Asked again I say something else than before: ', 'Neu gefragt sage ich etwas anderes als vorhin: ') if holds is False else w('My answer is: ', 'Meine Antwort ist: ')) + mine + ' (' + count(n, o['mine']) + '). '
        if o['theirs']:
            text += w('%s gave no clear answer.', '%s hat keine klare Antwort gegeben.') % name
        elif o['why']:
            why = _FAILED.get(o['why'], _FAILED['error'])[k]; text += why % name if '%s' in why else why
        if not steady or o['theirs'] or holds is False:
            text += w(' So this is not settled.', ' Darum ist das nicht gesichert.'); end = 'open'
    else:
        end = 'open'; text = w('I do not get the same answer twice, so please do not rely on what I said.', 'Ich komme nicht zweimal auf dieselbe Antwort, darum verlass dich bitte nicht auf das, was ich gesagt habe.')
        text += ' ' + w('%s says: %s (%s).', '%s sagt: %s (%s).') % (name, other, count(m, o['theirs'])) if other else ''
    if out['known']:
        text += (' ' if end == 'agree' else '\n') + out['known']
    if end in ('differ', 'open') and look:
        import native_research as research
        try:
            out['look'] = research.query_text(core, o['q']); text += w(' I look it up.', ' Ich schaue nach.')
        except ValueError:
            pass
    return {**out, 'end': end, 'text': text}


LOG_MAX = 60


def keep(core, o, end, now=None):
    """Every opinion is written down, a disagreement with both answers. The owner sees them on the page of the team and may say who was right."""
    if not o['guest'] or end['end'] not in ('agree', 'differ', 'both', 'open'):
        return 0
    s = load(core); s['n'] += 1
    s['log'] = (s['log'] + [{'n': s['n'], 't': int(now if now is not None else time.time()), 'q': o['q'][:300], 'kind': o['kind'], 'end': end['end'], 'hers': end['hers'][:200], 'guest': end['guest'][:600], 'name': o['guest']['label'], 'id': o['guest']['id'], 'sent': o['sent'][:1200], 'right': ''}])[-LOG_MAX:]
    store(core, s)
    return s['n']


def settle(core, ident, right, model='', now=None):
    """The owner says who was right: 'hers', 'guest', 'both' or 'none'. That is a judge from outside, so it counts in the record of each of them."""
    if right not in ('hers', 'guest', 'both', 'none'):
        raise ValueError('Unknown command.')
    s = load(core); row = next((r for r in s['log'] if r['n'] == ident), None)
    if row is None:
        raise ValueError('This opinion is not there any more.')
    row['right'] = right; store(core, s)
    for who, ok, said in ((model, right in ('hers', 'both'), row['hers']), (row['id'], right in ('guest', 'both'), row['guest'])):
        if said and row['kind'] != 'open':
            record.note(core, 'know', ok, 'owner', row['kind'], who, done=True, text=row['q'][:200] + ' => ' + said[:80], now=now)
    return {'log': shown_log(core)}


def shown_log(core, limit=20):
    return [dict(r) for r in load(core)['log'][-limit:][::-1]]


# ---- in the window --------------------------------------------------------------------------------------------------

def _out(core, s, o):
    """The next step of the open opinion for the app, or its end. Saved before the app gets it."""
    x = step(o); k = 1 if o['de'] else 0
    if x is None:
        end = outcome(core, o, o.get('leader'), o.get('look') is True); s['opinion'] = {}; store(core, s); end['n'] = keep(core, o, end); end['ms'] = o['ms']
        return {**end, 'answer': end['text'], 'origin': 'Team' + (' · ' + o['guest']['label'] if o['guest'] and o['theirs'] else '')}
    o['id'] = o.get('id', 0) + 1; o['t'] = int(time.time()); s['opinion'] = o; store(core, s)
    return {**x, 'id': o['id'], 'line': x['line'][k]}


def opinion(core, data, model=''):
    """The command "opinion": begin, then one result after the other, then the end. {'op': 'no'}: this message asks for none, or there is nothing to check; the chat answers it as always."""
    op = data.get('op')
    if op == 'begin':
        by = data.get('by') if data.get('by') in ('owner', 'doubt') else 'owner'; can = data.get('can') if isinstance(data.get('can'), dict) else {}
        question, answer, wants, before = data.get('question'), data.get('answer'), 'team', []
        if isinstance(data.get('text'), str) and data['text'].strip():
            wants, question = asked(data['text']); answer = ''
            if not wants:
                return {'op': 'no'}
        if not isinstance(question, str) or not question.strip():
            last = last_turn(core)
            if last is None or last['tool'] and not _exact(last['question'], True):
                return {'op': 'no'} if wants == 'sure' or last is None else {'op': 'done', 'end': 'none', 'text': _say('That answer did not come from my head but from a tool of the app, so there is nothing to vote on.', 'Diese Antwort kam nicht aus meinem Kopf, sondern von einem Werkzeug der App. Da gibt es nichts abzustimmen.'), 'origin': 'Team', 'answer': ''}
            question, answer, before = last['question'], last['answer'], last['before']
        why = kept_back(core, question)
        if why:
            if by != 'owner' or wants == 'sure':
                return {'op': 'no'}
            text = _say(*BACK[why])
            return {'op': 'done', 'end': 'none', 'text': text, 'answer': text, 'origin': 'Team'}
        o = plan(core, question, answer or '', before, guests(can.get('guests')), known(can.get('leader')), by, wants)
        if not o.get('exact') and o['kind'] == 'open' and (by == 'doubt' or wants == 'sure' and not o['guest']):
            return {'op': 'no'}
        o['leader'] = known(can.get('leader')); o['look'] = can.get('web') is True and core.online_enabled()
        s = load(core)
        return _out(core, s, o)
    if op == 'took':
        s = load(core); o = s['opinion']
        if not o or data.get('id') != o.get('id'):
            raise ValueError('This opinion is not there any more.')
        take(core, o, data)
        return _out(core, s, o)
    if op == 'forget':
        s = load(core); s['opinion'] = {}; store(core, s)
        return {}
    if op == 'asked':
        return {'wants': asked(data.get('text'))[0]}
    raise ValueError('Unknown command.')


def _say(en, de):
    return de if native_english.language() == 'de' else en


# ---- the command "team" ---------------------------------------------------------------------------------------------

def run(core, data, model=''):
    op = data.get('op')
    if op == 'promote':
        return promote(core, data)
    if op == 'right':
        return settle(core, data.get('n'), data.get('who'), str((known(data.get('leader')) or {}).get('id') or model))
    raise ValueError('Unknown command.')
