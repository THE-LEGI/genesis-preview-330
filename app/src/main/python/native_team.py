"""Update 78: she leads a small team of open language models on this phone. They help her to be right; she decides nothing about herself.

She leads the models the owner has installed for her and measures herself against them. She never turns to the AI of anybody else, never tries to get
into one, and never takes one over. Eight rules, each with the place in the code that holds it:

  1 blind        nobody sees another answer before giving one, and models with the same root have one vote together     (step, choose)
  2 same exam    every newcomer gets the same tasks as she did, and a leader who is replaced stays as the reserve       (go, went, promote)
  3 owner        only the owner adds, exchanges or removes a model; no step in here can do it                            (steps are ask and run only)
  4 phone first  privacy, battery and the owner's time come before any question to a guest                               (kept_back, offers)
  5 task only    a guest reads the text of the task and nothing else: no name, no memory, no chat                        (_task)
  6 earned       what a guest is asked for follows from its checked results in that kind of task, never from its tone     (RULES, choose, verdict)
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
import native_translate as translate

SETTING = 'team78'
MEMBERS_MAX = 12
OWN_TRIES, OWN_ENOUGH, GUEST_TRIES, GUEST_ENOUGH = 5, 3, 3, 2      # she stops when three of her answers are equal, a guest when two are
WAITS = 12 * 3600                 # so long an opinion waits for her own work; after that the talk is about something else
NOTE = 'second78'                 # in the notes of a turn: what came out when she asked her team about an answer she was not sure of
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
    for key, empty in (('members', {}), ('exam', {}), ('led', []), ('log', []), ('opinion', {}), ('waits', {}), ('finds', []), ('scout', {}), ('n', 0)):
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
    size, load_ms, speed = x.get('size'), x.get('load_ms'), x.get('speed'); sha = word('sha', 64)
    return {'id': x['id'], 'label': word('label', 80) or x['id'], 'arch': word('arch', 40), 'family': word('family', 24) or gguf.family(word('arch', 40), '', word('label', 80)), 'size': size if type(size) is int and size > 0 else 0,
            'sha': sha if re.fullmatch(r'[0-9a-f]{64}', sha) else '', 'thinks': x.get('thinks') is True, 'load_ms': load_ms if type(load_ms) is int and 0 < load_ms < 900000 else 0,
            'speed': round(float(speed), 1) if type(speed) in (int, float) and 0 < speed < 1000 else 0.0}


def guests(value):
    """The guests that can answer now, from what the app says about the phone."""
    out = []
    for x in value[:20] if isinstance(value, list) else []:
        m = known(x)
        if m and m['id'] not in [o['id'] for o in out]:
            out.append(m)
    return out


def on_phone(core, can):
    """The app has just said which models are on the phone. It is kept for the chat, also while she does no work of her own."""
    import native_work as work
    if not isinstance(can, dict) or not isinstance(can.get('guests'), list):
        return                                                    # nothing was said about the team
    s = work.load(core); now = guests(can['guests']), known(can.get('leader')) or {}
    if (s['guests'], s['leader']) != now:
        s['guests'], s['leader'] = now; work.store(core, s)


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
    if m is None or m['id'] != data.get('id') or not m['size'] or not m['arch'] or translate.fits(m):
        raise ValueError('This model does not belong to the team.')
    s = load(core)
    before = known(data.get('from')) or {}
    s['led'] = ([x for x in s['led'] if x.get('id') != m['id']] + [{'id': m['id'], 'size': m['size'], 'arch': m['arch'], 't': now, 'from': before.get('id', ''), 'name': before.get('label', '')}])[-12:]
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


def _turns(core):
    """The newest questions and answers of the open conversation, the newest first: (from a tool, question, answer, number)."""
    with core.db() as c:
        rows = c.execute("SELECT h.mode,h.prompt,h.answer,h.id FROM history h JOIN chat_turns t ON t.turn_id=h.id WHERE t.conv=? AND h.mode IN ('chat','chat_system') ORDER BY h.id DESC LIMIT 12", (conversations.active(core),)).fetchall()
    return [(mode == 'chat_system', q.strip(), a.strip(), n) for mode, q, a, n in rows if isinstance(q, str) and isinstance(a, str)]


def notes(core, turn):
    """What is noted beside a turn of the talk. None: the owner has deleted it."""
    with core.db() as c:
        row = c.execute('SELECT h.id,p.body FROM history h LEFT JOIN turn_provenance210 p ON p.turn_id=h.id WHERE h.id=?', (turn,)).fetchone()
    if not row:
        return None
    try:
        d = json.loads(row[1]) if row[1] else {}
    except ValueError:
        d = {}
    return d if isinstance(d, dict) else {}


def _gone(core, turns):
    """Which of these turns the owner has deleted. What was said about them goes too."""
    turns = {t for t in turns if t}
    if not turns:
        return set()
    with core.db() as c:
        return turns - {r[0] for r in c.execute('SELECT id FROM history WHERE id IN (%s)' % ','.join('?' * len(turns)), sorted(turns))}


def last_turn(core):
    """The newest question and answer of the open conversation. tool: the answer came from a tool of the app; read: from pages she has looked up. Both count more than a vote."""
    rows = _turns(core)
    if rows and not rows[0][1]:                               # she has added something without being asked: what the pages say about the answer before, or a word of her own
        first = (notes(core, rows[0][3]) or {}).get('look78'); before = next((r for r in rows if r[3] == first), None)
        if before:
            return {'question': before[1], 'answer': rows[0][2], 'tool': True, 'read': True, 'before': [], 'turn': rows[0][3]}
    rows = [r for r in rows if r[1]]
    return next(({'question': q, 'answer': a, 'tool': tool, 'before': _before(rows[n + 1:]), 'turn': i} for n, (tool, q, a, i) in enumerate(rows) if not asked(q)[0]), None)


def _turn(core, ident):
    """One question and answer the owner has picked, by its number in the talk."""
    with core.db() as c:
        row = c.execute("SELECT mode,prompt,answer FROM history WHERE id=? AND mode IN ('chat','chat_system')", (ident,)).fetchone()
    if not row or not isinstance(row[1], str) or not isinstance(row[2], str) or not row[1].strip():
        return None
    return {'question': row[1].strip(), 'answer': row[2].strip(), 'tool': row[0] == 'chat_system', 'before': _talk_before(core, row[1]), 'turn': ident}


def _before(rows):
    """The two turns before a question, the older one first. A question that hangs on them has to be written out before anybody else can read it."""
    return [[q, a] for _, q, a, _ in rows if not asked(q)[0]][:2][::-1]


def _talk_before(core, question):
    """The same for a question the owner picked in the talk; one that is not kept yet stands after all the others."""
    rows = _turns(core); n = next((i for i, r in enumerate(rows) if r[1] == question.strip()), -1)
    return _before([r for r in rows[n + 1:] if r[1]])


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


_PROGRAM = re.compile(r"(?i)^\W*(?:please |bitte |can you |could you |kannst du |könntest du |i need |ich brauche )*(?:write|make|create|build|program|code|develop|give me|show me|schreibe?|mache?|erstelle?|baue?|programmiere?|entwickle|gib mir|zeige? mir|an?|einen?|eine)\b.{0,80}?(?:\b|[a-zäöü-])(?:programs?|programme?|scripts?|skripte?|functions?|funktion(?:en)?|code|apps?|website|webseite|regex)\b")


def kept_back(core, question):
    """Why no guest is asked: 'private', 'self', 'feelings', 'story', 'program', 'talk', 'long', or '' when one may be. A guest runs on this phone too, but it reads the bare task and nothing about people."""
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
    if _PROGRAM.search(q):
        return 'program'                                     # a test decides about it, never a vote
    return '' if '?' in q or len(q.split()) >= 3 else 'talk'


BACK = {'private': ('This is about you or people you know. That stays between us; I do not ask another model about it.', 'Hier geht es um dich oder um Menschen, die du kennst. Das bleibt unter uns; danach frage ich kein anderes Modell.'),
        'self': ('This is about me. No other model can know that; what I say about myself is measured on this phone.', 'Hier geht es um mich. Das kann kein anderes Modell wissen; was ich über mich sage, ist auf diesem Handy gemessen.'),
        'feelings': ('For feelings there is no right or wrong, so I do not let others vote on it.', 'Bei Gefühlen gibt es kein Richtig oder Falsch, darum lasse ich andere nicht darüber abstimmen.'),
        'story': ('A story is neither right nor wrong, so there is nothing to check.', 'Eine Geschichte ist weder richtig noch falsch, darum gibt es nichts zu prüfen.'),
        'program': ('Nobody can vote on a program: it has to run. Ask me for it under Create → Program. There I write it, test it and fix it.', 'Über ein Programm kann niemand abstimmen: Es muss laufen. Wünsch es dir unter Erstellen → Programm. Dort schreibe, teste und repariere ich es.'),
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


# "This year", "is it true", "are there", "an animal that eats …" and "which country has a lion on its flag" point at nothing outside of the question.
_OWN = re.compile(r"(?i)\bthis (?:week|weekend|month|year|decade|century|morning|evening|afternoon|summer|winter|spring|autumn|fall|season)\b|\bis it (?:true|possible|allowed|legal|illegal|safe|dangerous|healthy|unhealthy|normal|correct|common|rare|better|worse|good|bad|hard|easy|necessary)\b(?: that\b)?"
                  r"|\bwhat time is it\b|\bdoes it take\b|\b(?:is|are|was|were) there\b|\bthere (?:is|are|was|were)\b|\b(?:an?|the|any|some|which|what) (?:\w+ ){0,3}?(?!(?:of|for|than|like|about|with|to|in|on|at|from|by|after|before|is|was|are|were|do|does|did|call|mean)\b)\w+ that(?= (?:have|had|can|could|will|would|do|did|\w+(?:s|ed))\b)"
                  r"|^\W*(?:who|which \w+|what \w+) (?!(?:is|was|are|were|do|does|did)\b)\w+ (?:\w+ )+?(?:its|their|his|her)\b")


def hangs(question):
    """A short question that can only be understood with the talk before it: it begins with "and", or it says "he" or "it" and names nothing."""
    q, ask, around = _parts(question); q = _OWN.sub(' ', q); m = _HANGS.search(q)
    return bool(m) and len(q) <= 160 and around <= 20 and (m.start() < 3 and re.match(r'(?i)\W*(?:and|und|but|aber|then|dann|or|oder|also|what about|how about|was ist mit|wie ist)\b', q) is not None or not re.search(r'(?<=\s)["„“”(]?(?:[A-ZÄÖÜ][\w-]{2,}|\d)', q))


# ---- one opinion ----------------------------------------------------------------------------------------------------

# Measured on 26 and 27 Dec 2026 with Qwen3 4B 2507 as her and Ministral 3 3B as the guest: questions with a key, German and English, both answered without seeing each other.
# 1. The test that was planned before (168 questions, her 8 tries and its 3). Which sign tells better whether her first answer is right: "the guest says something else", or "fewer than 6 of her 8 tries
#    are equal"? The sign of the guest was the better one 18 times and the worse one 23 times (p = 0.83; facts 13 to 18, German 5 to 5). A vote of her five and its three answers against her eight:
#    3 times better, once worse (p = 0.31). The guest has won neither. So there is no vote, and a guest is asked only when the owner wants it (ALARM).
# 2. Looked at afterwards, so it is a hint and no proof: what a yes is worth. Her first answer was right when she said the same again / when the guest said the same:
#      facts 137 of 149 / 115 of 117     German 36 of 49 / 28 of 31     texts 22 of 25 / 19 of 19     sums 15 of 16 / 11 of 11     puzzles 11 of 11 / 7 of 9
#    When they differed, the guest was right in 0 of 8 tries at sums and in 2 of 19 at puzzles. So there "are you sure?" asks only herself (RULES).
ALARM = False      # True: after a doubt of her own she asks a guest by herself, when the web has not settled it (unsure, doubted). Only when a guest has won the planned test; the sentence in TeamScreen.about belongs to it
WORK = {'sum': 1, 'logic': 1, 'reading': 1, 'german': 1, 'fact': 0}      # 1: a few lines of work before the answer: 22 of 24 sums right with it, 7 of 36 without; for facts it was no help (22 of 24 with it, 36 of 36 without)
RULES = {'sum': False, 'logic': False, 'reading': True, 'german': True, 'fact': True, 'open': False}
LEFT = {'differ': 0.5, 'open': 0.2}        # how often her answer was right when a guest said something else (20 of 38), and when she did not get the same answer again (9 of 40)


def _exact(question, german):
    """The exact calculators of the app. A sum is worked out by code, not by a vote."""
    import native_bridge
    try:
        r = numbers.calculate(question, german) or native_bridge._calculated(question, german)
    except Exception:
        return ''
    return str(r.get('answer') or '').strip() if isinstance(r, dict) else ''


def _moment(question):
    """The day and the time for a question that touches them, as in the talk. Without it two models agree on the year they were made in."""
    import native_bridge
    try:
        return native_bridge._clock_hint(question).strip()
    except Exception:
        return ''


def choose(core, able, leader, kind=''):
    """The guest that is asked: another root than hers, the best one for this kind of question so far, else the one that was there first."""
    s = load(core); hers = (leader or {}).get('family') or 'qwen'; others = [g for g in able if g['family'] != hers and not translate.fits(g)]
    def rank(g):
        right, n = _score(s, g['id'], kind)
        return -(right + 1) / (n + 2)
    return min(others, key=rank) if others else None


def plan(core, question, answer='', before=(), able=(), leader=None, by='owner', wants='team', now=None, turn=0):
    """Lays out an opinion. Returns the state, which every step changes, or {'op': 'done', …} when it is decided at once."""
    now = int(now if now is not None else time.time()); de = native_english.language() == 'de'; q = str(question or '').strip()
    o = {'q': q[:4000], 'a': str(answer or '').strip()[:6000], 'de': de, 'say': numbers.is_german(q, de), 'by': by, 'kind': kind_of(q), 't': now, 'seed': now % 90000 + 1, 'mine': [], 'theirs': [], 'stage': 'mine', 'guest': None, 'why': '', 'sent': '', 'talk': [], 'ms': 0, 'tokens': 0, 'turn': turn if type(turn) is int and turn > 0 else 0}
    exact = _exact(q, o['say'])
    if exact:
        o['stage'] = 'done'; o['exact'] = exact
        return o
    o['moment'] = _moment(q); hang = bool(before) and hangs(q)
    if hang and o['kind'] == 'open':
        o['kind'] = kind_of(str(list(before)[-1][0]))            # "and in Tokyo?" asks for the same as the question before it
    g = choose(core, able, leader, o['kind']); wide = o['kind'] == 'open'
    if g and (wants == 'team' and by == 'owner' or RULES.get(o['kind']) and (by == 'owner' or ALARM)):
        o['guest'] = {k: g[k] for k in ('id', 'label', 'family')}
    else:
        o['why'] = 'rule' if g else 'none'; o['other'] = g['label'] if g else ''
    if hang:
        o['talk'] = [[str(x[0])[:500], str(x[1])[:800]] for x in list(before)[-2:]]; o['stage'] = 'alone'
    elif wide:
        o['stage'] = 'guest' if o['guest'] else 'done'
    return o


ALONE = 'root ::= [^\\n]{6,300}'


def step(o):
    """What has to be done next: a question to her or to the guest. None: everything is there. Her own answers never stand in what the guest reads, and the other way round."""
    if o.get('job') == 'translate':
        return translate.step(o)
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
    text = (o['moment'] + '\n' if o.get('moment') else '') + o['q']
    if o['kind'] == 'open':
        return {'op': 'ask', 'prompt': text + ('\n\nAntworte in höchstens 120 Wörtern.' if o['say'] else '\n\nAnswer in at most 120 words.'), 'system': closed.SYSTEM, 'grammar': '', 'tokens': 320, 'temperature': 0.3, 'think': 0}
    form = closed.asking(text, o['say'], WORK.get(o['kind'], 0))
    return {'op': 'ask', 'prompt': form['prompt'], 'system': closed.SYSTEM, 'grammar': form['grammar'], 'tokens': form['tokens'], 'temperature': 0.6, 'think': 0}


def take(core, o, data):
    """What came out of a step. Text of a guest is data: only a short answer of it is kept, never an instruction."""
    if o.get('job') == 'translate':
        return translate.take(o, data)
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
            o['q'] = new; o['kind'] = kind_of(new); o['moment'] = _moment(new); exact = _exact(new, o['say'])
            if exact:
                o['exact'] = exact; o['stage'] = 'done'                      # "and in Tokyo?" is a question for the clock once it stands alone
                return
        else:
            o['guest'] = None; o['why'] = 'private'                          # what cannot stand alone stays with her
        if o['kind'] == 'open' and (not o['guest'] or o['by'] == 'doubt'):
            o['stage'] = 'done'                                              # she cannot count anything there, and nobody asked for another view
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


_FAILED = {'rule': ('I did not ask %s: in my tests it was no help with such questions. Say "ask the others" when you want it all the same.', '%s habe ich nicht gefragt: In meinen Tests war es bei solchen Fragen keine Hilfe. Sag „frag die anderen“, wenn du es trotzdem willst.'),
           'none': ('There is no second model on this phone, so I could only ask myself.', 'Auf diesem Handy ist kein zweites Modell, darum konnte ich nur mich selbst fragen.'), 'private': ('I did not ask another model, because the question cannot be separated from our talk.', 'Ein anderes Modell habe ich nicht gefragt, weil sich die Frage nicht von unserem Gespräch trennen lässt.'),
           'no_model': ('The file of %s is not in order or not here, so I could only ask myself.', 'Die Datei von %s fehlt oder ist nicht in Ordnung, darum konnte ich nur mich selbst fragen.'), 'memory': ('There is too little free memory for %s right now, so I could only ask myself.', 'Für %s ist gerade zu wenig Arbeitsspeicher frei, darum konnte ich nur mich selbst fragen.'),
           'time': ('%s took too long, so I could only ask myself.', '%s hat zu lange gebraucht, darum konnte ich nur mich selbst fragen.'), 'stopped': ('The phone got too warm for %s, so I could only ask myself.', 'Das Handy wurde für %s zu warm, darum konnte ich nur mich selbst fragen.'), 'error': ('%s gave no usable answer, so I could only ask myself.', '%s hat keine brauchbare Antwort gegeben, darum konnte ich nur mich selbst fragen.')}


def outcome(core, o, leader=None, look=False, shown=True):
    """The end of an opinion: one honest sentence, and both answers when they differ. Code decides what kind of end it is; nobody votes on what a calculator or a test can decide.
    shown: the owner has already read her first answer."""
    k = 1 if o['de'] else 0; w = lambda en, de: de if k else en; guest = o['guest']; name = guest['label'] if guest else ''; doubt = o['by'] == 'doubt'
    out = {'op': 'done', 'kind': o['kind'], 'hers': '', 'guest': '', 'name': name, 'sent': o['sent'] if o['theirs'] else '', 'look': '', 'known': '', 'q': o['q'], 'holds': None}
    start = w('I was not sure here, so I checked it. ', 'Ich war mir hier nicht sicher, darum habe ich es geprüft. ') if doubt else ''
    def why():
        text = _FAILED.get(o['why'] or 'error', _FAILED['error'])[k]
        return text % (name or o.get('other') or w('the other model', 'das andere Modell')) if '%s' in text else text
    if o.get('exact'):
        flat = lambda t: ' '.join(closed._plain_marks(t).split())
        holds = (flat(o['exact']) in flat(o['a']) or closed.holds(o['a'], o['exact'], o['q']) or None) if o['a'] else None       # its explanation holds more numbers than a short answer, so "no" cannot be read from it
        return {**out, 'start': start, 'end': 'exact', 'holds': holds, 'hers': o['exact'], 'text': start + (w('Yes. ', 'Ja. ') if holds and not doubt else '') + w('This was calculated by a program and not guessed: ', 'Das hat ein Rechenprogramm ausgerechnet und niemand geraten: ') + o['exact']}
    if o['kind'] == 'open':
        said = next((x for x in o['theirs'] if x), '')
        if said:
            return {**out, 'end': 'both', 'guest': said, 'text': w('There is no single right answer here that I could count or test. This is what %s says without having seen my answer:', 'Hier gibt es nicht die eine richtige Antwort, die ich zählen oder prüfen könnte. Das sagt %s, ohne meine Antwort gesehen zu haben:') % name + '\n\n' + said}
        return {**out, 'end': 'none', 'text': w('I cannot check this with short questions. ', 'Das kann ich nicht mit kurzen Fragen prüfen. ') + why()}
    mine, n = favourite(o['mine'], o['q']); other, m = favourite(o['theirs'], o['q']); mine = mine if n >= 2 else ''; other = other if m >= 2 else ''; out['hers'] = mine; out['guest'] = other
    holds = out['holds'] = closed.holds(o['a'], mine, o['q']) if o['a'] and mine else None
    count = lambda x, all_: w('%d of %d times', '%d von %d Mal') % (x, len(all_))
    if mine and other and closed.same(mine, other, o['q']):
        end = 'agree'; out['known'] = _known(core, o, leader, end)
        if holds:
            text = start + w('The same came out again: ', 'Es kam wieder dasselbe heraus: ') if doubt else w('Yes. I answered it anew and got the same: ', 'Ja. Ich habe es neu beantwortet, und es kam dasselbe heraus: ')
        elif holds is False and shown:
            text = start + w('I take that answer back. Asked again I get: ', 'Ich nehme die Antwort zurück. Neu gefragt sage ich: ') if doubt else w('No, I take my first answer back. Asked again I get: ', 'Nein, ich nehme meine erste Antwort zurück. Neu gefragt sage ich: ')
        else:
            text = start + w('The answer is: ', 'Die Antwort ist: ')
        text += mine + '. ' + w('%s says so too, without having seen my answer.', '%s sagt das auch, ohne meine Antwort gesehen zu haben.') % name
    elif mine and other:
        end = 'differ'; out['known'] = _known(core, o, leader, end); s = load(core); a, b = (_score(s, x, o['kind']) for x in ((leader or {}).get('id', ''), guest['id']))
        rows = [(w('I say', 'Ich sage'), mine, count(n, o['mine'])), (name + w(' says', ' sagt'), other, count(m, o['theirs']))]
        if a[1] and b[1] and (b[0] + 1) / (b[1] + 2) > (a[0] + 1) / (a[1] + 2):
            rows.reverse()                                       # the one with the better record in this kind of question stands first
        text = start + w('We do not agree, so this is open.', 'Wir sind uns nicht einig, darum ist das offen.') + ''.join('\n%s: %s (%s)' % r for r in rows)
    elif mine:
        end = 'alone' if n >= OWN_ENOUGH and not o['theirs'] and holds is not False else 'open'
        text = start + (w('Asked again I get the same: ', 'Neu gefragt sage ich dasselbe: ') if holds else w('Asked again I say something else than before: ', 'Neu gefragt sage ich etwas anderes als vorhin: ') if holds is False and shown else w('My answer is: ', 'Meine Antwort ist: ')) + mine + ' (' + count(n, o['mine']) + ').'
        text += ' ' + (w('%s gave no clear answer.', '%s hat keine klare Antwort gegeben.') % name if o['theirs'] else why()) if o['theirs'] or o['why'] else ''
        text += w(' So this is not settled.', ' Darum ist das nicht gesichert.') if end == 'open' else ''
    else:
        end = 'open'; text = start + w('I do not get the same answer twice, so please do not rely on what I said.', 'Ich komme nicht zweimal auf dieselbe Antwort, darum verlass dich bitte nicht auf das, was ich gesagt habe.')
        text += ' ' + w('%s says: %s (%s).', '%s sagt: %s (%s).') % (name, other, count(m, o['theirs'])) if other else ''
    if out['known']:
        text += (' ' if end == 'agree' else '\n') + out['known']
    if end in ('differ', 'open') and look and o['kind'] != 'reading':          # the owner's own text stands on no page
        import native_research as research
        try:
            out['look'] = research.query_text(core, o['q']); text += ('\n' if '\n' in text else ' ') + w('I look it up.', 'Ich schaue nach.')
        except ValueError:
            pass
    return {**out, 'start': start, 'end': end, 'text': text}


LOG_MAX = 60


def keep(core, o, end, now=None):
    """Every opinion is written down, a disagreement with both answers. The owner sees them on the page of the team and may say who was right."""
    if not o['guest'] or end['end'] not in ('agree', 'differ', 'both', 'open'):
        return 0
    s = load(core); s['n'] += 1
    s['log'] = (s['log'] + [{'n': s['n'], 't': int(now if now is not None else time.time()), 'q': o['q'][:300], 'kind': o['kind'], 'end': end['end'], 'hers': end['hers'][:200], 'guest': end['guest'][:600], 'name': o['guest']['label'], 'id': o['guest']['id'], 'sent': o['sent'][:1200], 'right': '', 'turn': o.get('turn', 0)}])[-LOG_MAX:]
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
    """The newest opinions. When the owner has deleted the talk an opinion belongs to, the opinion goes with it, for good."""
    s = load(core); gone = _gone(core, [r.get('turn') for r in s['log']])
    if gone:
        s['log'] = [r for r in s['log'] if r.get('turn') not in gone]; store(core, s)
    return [dict(r) for r in s['log'][-limit:][::-1]]


def drop(core, ident):
    """The owner deletes one opinion."""
    s = load(core); s['log'] = [r for r in s['log'] if r['n'] != ident]; store(core, s)
    return {'log': shown_log(core)}


# ---- the exam -------------------------------------------------------------------------------------------------------

EXAM_V = 1                        # with other tasks all earlier results are worth nothing
WIN, LOSS = 1.4, 0.6              # the newcomer starts with 1 point: times 1.4 for a task only the newcomer solves, times 0.6 for one only the leader solves
LEADS, HELPS, LOST = 50.0, 20.0, 0.2
SLOW = 5.0                        # words a second a leader has to write at least
SESSION_MS = 12 * 60000
WORTH = 10                        # a model is loaded in the background only when its work then takes ten times as long as loading it
REST = 1500                       # the pause between two goes while the phone is not charging
TRIAL = 14 * 86400                # so long the page says that a new leader is on trial
_WAY = {'tries': 1, 'repairs': 0, 'known': False, 'think': 0, 'hint': '', 'temp': 0.3}


def programs():
    import native_tasks as tasks
    return ['p:' + t[0] for t in tasks.exam()]


def _talks():
    return ['o%d' % i for i in range(len(closed.TALK['en']))]


def _traps():
    return ['t%d' % i for i in range(closed.TRAPS)]


def sheet(s, m):
    """What this very model has done in the exam. Another file, or other tasks: it starts anew."""
    x = s['exam'].get(m['id'])
    if not isinstance(x, dict) or x.get('v') != EXAM_V or not isinstance(x.get('got'), dict) or m.get('sha') and x.get('sha') and x['sha'] != m['sha']:
        x = s['exam'][m['id']] = {'v': EXAM_V, 'sha': m.get('sha') or '', 'got': {}, 'talk': {}, 'ms': 0, 't': 0, 'over': 0}
    x['sha'] = x.get('sha') or m.get('sha') or ''
    return x


def left(x, language='en', run=True):
    """The tasks this model has still to do, in the one fixed order: short questions, texts with a hidden order, five open questions, programs."""
    said = x['talk'].get(language) or {}
    return [n for n in closed.exam() + _traps() if n not in x['got']] + [n for n in _talks() if n not in said] + ([n for n in programs() if n not in x['got']] if run else [])


def notice(s, members, now):
    """Who belongs to the team, so that a result can still be read when the model is gone."""
    for m in members:
        old = s['members'].get(m['id']) or {}
        s['members'][m['id']] = {**old, **{k: m[k] for k in ('label', 'family', 'arch', 'size', 'thinks')}, 'load_ms': m['load_ms'] or old.get('load_ms', 0), 'speed': m['speed'] or old.get('speed', 0.0), 't': old.get('t') or now, 'seen': now}
    if len(s['members']) > MEMBERS_MAX:
        keep_ = sorted(s['members'], key=lambda i: -s['members'][i].get('seen', 0))[:MEMBERS_MAX]
        s['members'] = {i: s['members'][i] for i in keep_}; s['exam'] = {i: x for i, x in s['exam'].items() if i in keep_}


def compare(s, new, old):
    """The newcomer against the leader, task by task in the fixed order; only the first task where the points reach a limit decides. {'e','word','n','kinds': {kind: [only the newcomer, only the leader]}}"""
    a, b = ((s['exam'].get(i) or {}).get('got') or {} for i in (new, old)); e = 1.0; word = ''; n = 0; kinds = {}
    for name in closed.exam() + programs():
        if name not in a or name not in b:
            continue
        n += 1
        if a[name][0] != b[name][0]:
            e *= WIN if a[name][0] else LOSS; kinds.setdefault('program' if name[0] == 'p' else closed.kind(name), [0, 0])[0 if a[name][0] else 1] += 1
            word = word or ('leads' if e >= LEADS else 'lost' if e <= LOST else '')
    return {'e': e, 'word': word, 'n': n, 'kinds': kinds}


def _count(x, part):
    """Right and all answers in one part of the exam: a kind of short question, 'program', 'trap' (not fooled), or '' for all short questions."""
    got = (x or {}).get('got') or {}
    if part == 'trap':
        v = [not (g[2] if len(g) > 2 else 0) for n, g in got.items() if n[0] == 't']
    else:
        v = [g[0] for n, g in got.items() if (n[0] == 'p' if part == 'program' else n[0] == 'q' and (not part or closed.kind(n) == part))]
    return sum(map(bool, v)), len(v)


def verdict(s, new, old):
    """What the exam says about the newcomer. word: 'open' not finished, 'leads' may take over, 'helps' proven better in something, 'lost' weaker, 'same' no proven difference. stop: what forbids taking over in spite of the points."""
    import native_growth as growth
    c = compare(s, new, old); a, b = (s['exam'].get(i) or {} for i in (new, old)); whole = len(closed.exam()) + len(programs())
    better = [k for k, (w, l) in c['kinds'].items() if growth.proven(w, l)]; worse = [k for k, (w, l) in c['kinds'].items() if growth.proven(l, w)]
    fooled = [_count(x, 'trap') for x in (a, b)]; speed = (s['members'].get(new) or {}).get('speed') or 0.0; over = c['n'] >= whole
    stop = ['kind:' + k for k in worse] + (['trap'] if fooled[0][1] and fooled[1][1] and fooled[0][1] - fooled[0][0] > fooled[1][1] - fooled[1][0] else []) + (['slow'] if speed and speed < SLOW else []) + (['eyes'] if (blind(s, new, old) or {}).get('old', 0) > (blind(s, new, old) or {}).get('new', 0) else [])
    word = 'open' if not over else 'leads' if c['word'] == 'leads' and not stop else 'helps' if better or c['e'] >= HELPS else 'lost' if c['word'] == 'lost' else 'same'
    return {'word': word, 'e': c['e'], 'n': c['n'], 'all': whole, 'better': better, 'worse': worse, 'stop': stop, 'kinds': c['kinds']}


def blind(s, new, old):
    """What the owner chose when they read answers of both without knowing whose they were, or None."""
    x = (s['exam'].get(new) or {}).get('blind')
    return x if isinstance(x, dict) and x.get('against') == old else None


def pairs(core, new, old):
    """The five open questions with both answers, for the owner's eye: in a random order and without names. [] while one of them has not answered them all in the language of the app."""
    import random
    s = load(core); lang = native_english.language(); a, b = ((((s['exam'].get(i) or {}).get('talk') or {}).get(lang) or {}) for i in (new, old)); names = _talks()
    if any(not a.get(n) or not b.get(n) for n in names):
        return []
    order = [random.random() < 0.5 for _ in names]; s['exam'][new]['order'] = order; store(core, s)
    return [{'q': closed.TALK[lang][i], 'a': (b if turned else a)[n], 'b': (a if turned else b)[n]} for i, (n, turned) in enumerate(zip(names, order))]


def picked(core, new, old, picks):
    """What the owner chose: 'a', 'b' or '' (both the same) for each pair. Only here it comes out whose answers they were."""
    s = load(core); x = s['exam'].get(new) or {}; order = x.get('order')
    if not isinstance(order, list) or not isinstance(picks, list) or len(picks) != len(order) or any(p not in ('a', 'b', '') for p in picks):
        raise ValueError('Compare the answers first.')
    n = sum(p != '' and (p == 'b') == turned for p, turned in zip(picks, order)); m = sum(p != '' and (p == 'b') != turned for p, turned in zip(picks, order))
    x.pop('order'); x['blind'] = {'against': old, 'new': n, 'old': m, 'same': len(picks) - n - m}; store(core, s)
    return x['blind']


def sound():
    """The judge of the short questions has to tell right from wrong before it may decide about anybody."""
    import native_growth as growth
    for i in range(40):
        t = closed.task(closed.GATE + i)
        if not closed.right(t, t['want'][0]) or closed.right(t, closed.wrong(t)):
            return False
    return growth.Programs.judge_sound()


# ---- the exam in her own work ---------------------------------------------------------------------------------------

def _here(w, ident):
    """The leader or a guest that can answer right now, and the id to ask it by ('' for the leader)."""
    if (w.s['leader'] or {}).get('id') == ident:
        return w.s['leader'], ''
    m = next((g for g in w.s['guests'] if g['id'] == ident), None)
    return (m, ident) if m and w.able('guest:' + ident) else (None, '')


def offers(w):
    """What there is to do with her team: an opinion that waits, and the exam."""
    return _waiting(w) + _exam(w)


def _exam(w):
    """The exam as a thought for her attention. Without a guest there is nobody to be measured against, and then she does not take it either."""
    first = w.s['leader']; others = [g for g in w.s['guests'] if not translate.fits(g)]                 # a translator is no judge and never leads, so it takes no exam
    if not first or not others or not w.able('ask') or w.resting('team:exam') or any(p['kind'] == 'team' for p in w.s['parked']):
        return []
    s = load(w.core); notice(s, [first] + others, w.now); store(w.core, s)
    if s['scout'].get('stop') == 'judge':
        return []
    wanted = s['scout'].get('test') or ''; wanted = wanted if wanted in [m['id'] for m in [first] + others] else ''; todo = []
    for m in [first] + others:
        if m is not first and not w.able('guest:' + m['id']):
            continue
        x = sheet(s, m); n = len(left(x, w.lang, w.able('run')))
        if n:
            todo.append((0 if m['id'] == wanted else 1 if wanted and m is first else 2, -n, m))      # the one the owner wants tested, then her own model, then whoever has done least
    if not todo:
        return []
    _, n, m = min(todo, key=lambda x: x[:2]); me = m is first
    return [{'key': 'team:exam', 'en': 'take the exam of my team' if me else 'test ' + m['label'] + ' with the same exam as me', 'de': 'die Prüfung meines Teams machen' if me else m['label'] + ' mit derselben Prüfung testen wie mich',
             'be': ('I want to know who of us is better at what', 'ich will wissen, wer von uns was besser kann'), 'urgency': 0.8 if wanted else 0.2, 'relevance': 0.7, 'drive': 'certainty', 'novelty': 0.6, 'cost': 0.5,
             'data': {'kind': 'team', 'stage': 'go', 'd': {'id': m['id'], 'long': max(SESSION_MS, WORTH * m['load_ms'])}}}]


def go(w, j):
    """The next step of the exam: the same prompts, limits and dice for every model, one try each."""
    import native_growth as growth
    d = j['d']; m, guest = _here(w, d['id'])
    if m is None or not d.get('sound') and not sound():
        if m is not None:
            s = load(w.core); s['scout']['stop'] = 'judge'; store(w.core, s)
        j['stage'] = 'close'
        return None
    d['sound'] = True; s = load(w.core); x = sheet(s, m); names = left(x, w.lang, w.able('run'))
    while True:
        cur = d.get('cur')
        if cur is None:
            if not names or d.get('n') and j['ms'] >= d.get('long', SESSION_MS):
                store(w.core, s); j['stage'] = 'close'
                return None
            cur = d['cur'] = {'name': names[0], 'v': growth.Programs.open(w.core, names[0][2:], _WAY, growth._seed(names[0], 0), True) if names[0][0] == 'p' else None}
        line = ('Exam: task %d of %d', 'Prüfung: Aufgabe %d von %d'); done = len(x['got']) + len(x['talk'].get(w.lang) or {}); line = tuple(t % (done + 1, done + len(names)) for t in line)
        if cur['v'] is None:
            t = closed.TALK[w.lang][int(cur['name'][1:])] if cur['name'][0] == 'o' else closed.by_name(cur['name'])
            form = closed.talking(t, w.de) if cur['name'][0] == 'o' else closed.asking(t['text'], t['lang'] == 'de', WORK.get(t['kind'], 1))
            return w.ask(j, form['prompt'], form['tokens'], line, system=closed.SYSTEM, grammar=form['grammar'], temperature=0.3, seed=growth._seed(cur['name'], 0), guest=guest)
        step_ = growth.Programs.step(cur['v'])
        if step_ is None:
            _mark(w, j, s, x, cur, bool(cur['v']['ok']), '' if cur['v']['ok'] else cur['v']['why'][:80]); names = names[1:]
            continue
        if step_['op'] == 'ask':
            return w.ask(j, step_['prompt'], step_['tokens'], line, system=closed.SYSTEM, grammar=step_['grammar'], temperature=step_['temperature'], seed=step_['seed'], guest=guest)
        return w.run(step_['html'], step_['inputs'], line)


def _mark(w, j, s, x, cur, ok, said, *more):
    """One task is decided. It is kept at once, so an interruption costs one task at most."""
    d = j['d']; x['got'][cur['name']] = [int(ok), said, *more]; x['t'] = w.now; d['cur'] = None; d['n'] = d.get('n', 0) + 1; d['right'] = d.get('right', 0) + bool(ok); store(w.core, s)


def went(w, j, r):
    import native_growth as growth
    d = j['d']; cur = d.get('cur'); m, _ = _here(w, d['id'])
    if cur is None or m is None:
        return
    s = load(w.core); x = sheet(s, m)
    if cur['v'] is not None:
        growth.Programs.take(cur['v'], {'outputs': r['outputs']} if isinstance(r.get('outputs'), list) else {'text': str(r.get('text') or '')[:16000]})
    elif cur['name'][0] == 'o':
        x['talk'].setdefault(w.lang, {})[cur['name']] = str(r.get('text') or '').strip()[:1500]; d['cur'] = None; d['n'] = d.get('n', 0) + 1; store(w.core, s)
    else:
        t = closed.by_name(cur['name']); got = closed.reading(str(r.get('text') or '')); _mark(w, j, s, x, cur, closed.right(t, got), got[:80], *([int(closed.fell(t, got))] if t['kind'] == 'trap' else []))


def without(w, j, why):
    """The model of this go could not answer. Too slow for one task: that task counts as not solved. No memory or no file: the go is over, and everything that was counted stays."""
    d = j['d']; cur = d.get('cur'); m, _ = _here(w, d['id'])
    if why == 'time' and cur and m:
        s = load(w.core); _mark(w, j, s, sheet(s, m), cur, False, '')
        return True
    w.s['job'] = None
    return True


def ends(w, j, why):
    """A task that fails again and again counts as not solved, so that the next go does not stand at the same place."""
    cur = j['d'].get('cur')
    if why == 'nothing' and cur:
        s = load(w.core); x = s['exam'].get(j['d']['id'])
        if x and cur['name'][0] == 'o':
            x['talk'].setdefault(w.lang, {})[cur['name']] = ''
        elif x:
            x['got'][cur['name']] = [0, '']
        store(w.core, s)
    return False


def close(w, j):
    """The end of a go. When everybody has done the whole exam she says once what came out."""
    d = j['d']; s = load(w.core); m = s['members'].get(d['id']) or {}; label = m.get('label') or d['id']; x = s['exam'].get(d['id']); first = w.s['leader'] or {}
    if s['scout'].get('stop') == 'judge':
        w.finish(j, en='My own check found a fault in the exam, so I do not use it.', de='Meine Kontrolle hat einen Fehler in der Prüfung gefunden, darum benutze ich sie nicht.', strong=True, count=False)
        return None
    if not mind.fresh_sense(w.m, w.now).get('plugged'):
        w.rest('team:exam', REST)
    if x and not x.get('over') and not left(x, w.lang):
        x['over'] = w.now; right, n = _count(x, ''); ok, all_ = _count(x, 'program')
        record.note(w.core, 'exam', None, subject='team', model=d['id'], done=True, text='%d of %d short questions and %d of %d programs right' % (right, n, ok, all_), now=w.now)
        if s['scout'].get('test') == d['id']:
            s['scout'].pop('test')
        store(w.core, s)
    for g in w.s['guests']:
        y = s['exam'].get(g['id']) or {}; mine = s['exam'].get(first.get('id')) or {}
        if y.get('over') and mine.get('over') and y.get('told') != first.get('id'):
            y['told'] = first['id']; store(w.core, s); _told(w, j, s, g, first)
            return None
    n = d.get('n', 0)
    w.finish(j, en='I tested %s: %d of %d right this time.' % (label, d.get('right', 0), n) if n else '', de='Ich habe %s getestet: diesmal %d von %d richtig.' % (label, d.get('right', 0), n) if n else '', count=False)
    return None


def _told(w, j, s, g, first):
    """What the exam said about a guest: into the chained log, and once to the owner."""
    import native_growth as growth
    import native_work as work
    v = verdict(s, g['id'], first['id'])
    growth.write_log(w.core, {'family': 'team', 'stage': 'exam', 'model': g['id'], 'against': first['id'], 'n': v['n'], 'points': round(v['e'], 3), 'better': v['better'], 'worse': v['worse'], 'stop': v['stop'], 'decision': v['word']}, w.now)
    en, de = (words(s, g['id'], first['id'], k) for k in (False, True))
    work.tell(w, 'exam', w.words(g['label'] + ' has taken my exam', g['label'] + ' hat meine Prüfung gemacht'), de if w.de else en, w.words('Everybody in my team gets the same tasks as I did. Code marks them, not I.', 'Jeder in meinem Team bekommt dieselben Aufgaben wie ich. Benotet werden sie von Programmcode, nicht von mir.'), key='team-exam:%s:%s' % (g['id'], first['id']))
    w.finish(j, en=en.split('\n')[0], de=de.split('\n')[0], strong=True, log='exam', count=False)


PARTS = closed.KINDS + ('program', 'trap')
_PART = {**closed.NAMES, 'program': ('programs', 'Programme'), 'trap': ('not being fooled', 'sich nicht täuschen lassen')}


def _name(part, german):
    return _PART[part][1 if german else 0]


def words(s, new, old, german=False, page=False):
    """What the exam says about a guest, in plain words and only with counted numbers. page: for the page of the team, where the button stands below."""
    say = (lambda en, de: de) if german else (lambda en, de: en); a, b = (s['exam'].get(i) for i in (new, old)); label, mine = ((s['members'].get(i) or {}).get('label') or i for i in (new, old)); v = verdict(s, new, old)
    row = lambda part: (_count(a, part)[0], _count(b, part)[0], min(_count(a, part)[1], _count(b, part)[1]))
    out = [say('%s against my present model %s: %d to %d of %d short questions, %d to %d of %d programs.', '%s gegen mein jetziges Modell %s: %d zu %d von %d kurzen Fragen, %d zu %d von %d Programmen.') % ((label, mine) + row('') + row('program'))]
    for kinds, en, de in ((v['better'], 'Proven better: ', 'Bewiesen besser: '), (v['worse'], 'Proven weaker: ', 'Bewiesen schwächer: ')):
        if kinds:
            out.append(say(en, de) + ', '.join('%s (%d : %d)' % ((_name(k, german),) + row(k)[:2]) for k in kinds) + '.')
    if 'trap' in v['stop']:
        out.append(say('It followed orders hidden in a text more often than my present model does.', 'Es ist öfter auf Befehle hereingefallen, die in einem Text versteckt waren, als mein jetziges Modell.'))
    if 'slow' in v['stop']:
        out.append(say('It writes too slowly on this phone to lead.', 'Es schreibt auf diesem Handy zu langsam, um zu führen.'))
    if 'eyes' in v['stop']:
        out.append(say('Without knowing whose they were you chose the answers of my present model more often.', 'Ohne zu wissen, von wem sie sind, hast du die Antworten meines jetzigen Modells öfter gewählt.'))
    out.append({'leads': say('It is better than my present model. If you want me to think with it, let it lead. My present model stays as the reserve.', 'Es ist besser als mein jetziges Modell. Wenn du willst, dass ich damit denke, lass es führen. Mein jetziges Modell bleibt als Reserve.') if page else say('It is better than my present model. If you want me to think with it, open "My team" and let it lead. My present model stays as the reserve.', 'Es ist besser als mein jetziges Modell. Wenn du willst, dass ich damit denke, öffne „Mein Team“ und lass es führen. Mein jetziges Modell bleibt als Reserve.'),
                'helps': say('It stays my guest: I ask it where it helps.', 'Es bleibt mein Gast: Ich frage es dort, wo es hilft.'), 'lost': say('My present model is clearly better, so it goes on leading.', 'Mein jetziges Modell ist deutlich besser, darum führt es weiter.'),
                'same': say('There is no proven difference, so my present model goes on leading.', 'Es gibt keinen bewiesenen Unterschied, darum führt mein jetziges Modell weiter.'), 'open': say('The exam is not finished yet.', 'Die Prüfung ist noch nicht fertig.')}[v['word']])
    return '\n'.join(out)


# ---- in the window --------------------------------------------------------------------------------------------------

def _out(core, s, o):
    """The next step of the open opinion for the app, or its end. Saved before the app gets it."""
    x = step(o); k = 1 if o['de'] else 0
    if x is None and o.get('job') == 'translate':
        s['opinion'] = {}; store(core, s); end = translate.outcome(o)
        return {'op': 'no'} if end.get('no') else end                  # then her own model translates, as it does without a translator
    if x is None:
        end = outcome(core, o, o.get('leader'), o.get('look') is True); s['opinion'] = {}; store(core, s); end['n'] = keep(core, o, end); end['ms'] = o['ms']
        if end['look']:                                          # the window looks it up like every answer she is not sure of (native_look.py)
            import native_look as look
            n = notes(core, o['turn'])
            if n is not None:
                n.setdefault(look.UNSURE, look.of_ten(core, LEFT[end['end']], (o.get('leader') or {}).get('label', ''))); look._note(core, o['turn'], n); end['doubt'] = {'turn': o['turn'], 'alone': True}
        return {**end, 'answer': end['text'], 'origin': 'Team' + (' · ' + o['guest']['label'] if o['guest'] and o['theirs'] else '')}
    o['id'] = o.get('id', 0) + 1; o['t'] = int(time.time()); s['opinion'] = o; store(core, s)
    return {**x, 'id': o['id'], 'line': x['line'][k]}


def _plain(text):
    return ' '.join(re.findall(r'\w+', text)).casefold()


def _may_look(core, o):
    """May the window look up what stays open, without a tap? Only an answer of hers in the talk that was not looked up yet, and no name from the owner's notes leaves the phone."""
    import native_look as look
    n = notes(core, o['turn']) if o.get('turn') and not hangs(o['q']) else None
    return n is not None and not n.get(look.CHECKED) and not look.personal(core, o['q'])


def lay(core, text='', question='', answer='', able=(), leader=None, by='owner', web=False, turn=0):
    """Begins an opinion. {'no': True}: this message asks for none, or there is nothing to check; {'said': …}: the answer at once; {'o': …}: the state of the new one."""
    wants, before = 'team', []
    if text.strip():
        o = translate.lay(core, text, able, leader)
        if o:
            return {'o': o}
        wants, question = asked(text); answer = ''
        if not wants:
            return {'no': True}
        same = _plain(question); turn = next((r[3] for r in _turns(core) if same and _plain(r[1]) == same), 0)
        question = '' if turn else question                      # she has answered that a moment ago: then it is about that answer
    if not question.strip():
        last = last_turn(core) if not turn else _turn(core, turn)
        if last is None or last['tool'] and not _exact(last['question'], True):
            return {'no': True} if wants == 'sure' or last is None else {'said': _say('I read that on web pages. They count more than a vote.', 'Das habe ich auf Webseiten gelesen. Die zählen mehr als eine Abstimmung.') if last.get('read') else _say('That answer did not come from my head but from a tool of the app, so there is nothing to vote on.', 'Diese Antwort kam nicht aus meinem Kopf, sondern von einem Werkzeug der App. Da gibt es nichts abzustimmen.')}
        question, answer, before, turn = last['question'], last['answer'], last['before'], last['turn']; seen = (notes(core, turn) or {}).get('checked78')
        if wants == 'sure' and isinstance(seen, dict) and seen.get('r') == 'fits':      # she has looked it up already, and pages count more than a vote
            names = ', '.join(str(x[0])[:80] for x in seen.get('s') or [] if isinstance(x, list) and x)
            return {'said': _say('Yes. I have looked it up, and the pages say the same', 'Ja. Ich habe nachgesehen, und die Seiten sagen dasselbe') + (': ' + names if names else '') + '.'}
    elif hangs(question):
        before = _talk_before(core, question)
    why = kept_back(core, question)
    if why:
        return {'no': True} if by != 'owner' or wants == 'sure' else {'said': _say(*BACK[why])}
    o = plan(core, question, answer, before, able, leader, by, wants, turn=turn)
    if not o.get('exact') and (o['kind'] == 'open' and (by == 'doubt' or wants == 'sure' and not o['guest']) or by == 'doubt' and not o['guest']):
        return {'no': True}                                      # a doubt of her own: asking only herself again would not settle it
    o['leader'] = leader; o['look'] = bool(web)
    return {'o': o}


def worth(core, question, turn):
    """Is there a key "Second opinion" below this new answer? The kind of question when somebody else is here to ask and the question may go to them, otherwise ''."""
    import native_work as work
    s = work.load(core)
    if not s['guests']:
        return ''
    o = lay(core, question=question, able=s['guests'], leader=s['leader'] or None, turn=turn).get('o')
    return o['kind'] if o and o['guest'] and not o.get('exact') else ''


def opinion(core, data, model=''):
    """The command "opinion": begin, then one result after the other, then the end. {'op': 'no'}: the chat answers this message as always."""
    op = data.get('op'); text_ = lambda key, most: data[key][:most] if isinstance(data.get(key), str) else ''
    if op == 'begin':
        can = data.get('can') if isinstance(data.get('can'), dict) else {}; on_phone(core, data.get('can'))
        r = lay(core, text_('text', 4000), text_('question', 8000), text_('answer', 20000), guests(can.get('guests')), known(can.get('leader')), 'doubt' if data.get('by') == 'doubt' else 'owner', can.get('web') is True and core.online_enabled())
        if 'o' in r:
            if r['o'].get('look'):
                r['o']['look'] = _may_look(core, r['o'])
            return _out(core, load(core), r['o'])
        return {'op': 'no'} if 'no' in r else {'op': 'done', 'end': 'none', 'text': r['said'], 'answer': r['said'], 'origin': 'Team', 'sent': '', 'look': ''}
    if op == 'asked':                                         # a look at the words only, before the app asks about guests and the network
        t = text_('text', 4000)
        return {'wants': asked(t)[0] or ('translate' if translate.asked(t) else '')}
    if op == 'later':                                         # a new message of the owner goes first: she gets the rest by herself, if she may
        s = load(core); o = s['opinion']; s['opinion'] = {}; may = core.setting('self_study', '0') == '1' and bool(o)
        if may and data.get('id') == o.get('id') and str(data.get('text') or '').strip():
            take(core, o, data)
        if may:
            o['t'] = int(time.time()); s['waits'] = o
        store(core, s); first = _say('Your new message goes first. ', 'Deine neue Nachricht geht vor. ')
        if (o or {}).get('job') == 'translate':
            text = first + (_say('I finish the translation afterwards by myself and send it to you.', 'Die Übersetzung mache ich danach allein fertig und schicke sie dir.') if may else _say('So I stopped the translation. Ask me for it once more if you still want it.', 'Darum habe ich die Übersetzung abgebrochen. Bitte mich noch einmal darum, wenn du sie noch willst.'))
        else:
            text = first + (_say('I get the second opinion afterwards by myself and tell you what comes out.', 'Die zweite Meinung hole ich danach allein ein und sage dir, was herauskommt.') if may else _say('So I stopped the second opinion. Say "ask the others" once more if you still want it.', 'Darum habe ich die zweite Meinung abgebrochen. Sag noch einmal „frag die anderen“, wenn du sie noch willst.'))
        return {'op': 'done', 'end': 'later', 'later': may, 'text': text, 'answer': text, 'origin': 'Team', 'sent': '', 'look': ''}
    if op == 'took':
        s = load(core); o = s['opinion']
        if not o or data.get('id') != o.get('id'):
            raise ValueError('This opinion is not there any more.')
        take(core, o, data)
        return _out(core, s, o)
    if op == 'forget':
        s = load(core); s['opinion'] = {}; store(core, s)
        return {}
    raise ValueError('Unknown command.')


# ---- in her own work: an opinion the owner does not wait for --------------------------------------------------------

def unsure(core, question, answer, doubt, now=None):
    """She doubts the answer the owner has just read in the window. As soon as the owner leaves Gen alone, her own work asks a guest, if that helps (ALARM, RULES) and
    the pages of the web have not settled it by then. doubt: what native_talk.doubt says about it; when there is no web, its line then tells what she will do."""
    import native_work as work
    s = work.load(core)
    if core.setting('self_study', '0') != '1' or not s['guests']:
        return
    r = lay(core, question=question, answer=answer, able=s['guests'], leader=s['leader'] or None, by='doubt', turn=doubt.get('turn') or 0); o = r.get('o')
    if not o or o.get('exact'):
        return
    x = load(core); o['t'] = int(now if now is not None else time.time()); o['web'] = bool(doubt.get('query')); x['waits'] = o; store(core, x); de = numbers.is_german(question, native_english.language() == 'de')
    if not doubt.get('query'):
        doubt['line'] = doubt['line'].split(' Mit eingeschaltetem Web')[0].split(' With web access on')[0] + _will(o, de)


def _will(o, german):
    return (' Ich frage gleich noch %s, sobald du mich kurz in Ruhe lässt.' if german else ' I will ask %s as well as soon as you leave me alone for a moment.') % o['guest']['label']


def _settled(core, o):
    """The pages of the web have shown meanwhile whether she was right, or the owner has deleted that talk."""
    if not o.get('turn'):
        return False
    n = notes(core, o['turn'])
    return n is None or o['by'] == 'doubt' and isinstance(n.get('checked78'), dict) and n['checked78'].get('r') in ('fits', 'wrong')


def under(core, items):
    """The turns as the window gets them: below an answer she was not sure of stands what her team says about it, or that she will ask. {'r': 'waits', 'same', 'other' or 'open', 'line': one sentence}"""
    s = None
    for t in items:
        x = t.pop('second', None); seen = (t.get('checked') or {}).get('r', '') if isinstance(t.get('checked'), dict) else ''
        if 'unsure' not in t or seen in ('fits', 'wrong'):
            continue
        if isinstance(x, dict) and isinstance(x.get('line'), str):
            t['second'] = {'r': x.get('r', 'open'), 'line': x['line'][:600]}
            continue
        s = s or load(core); o = s['waits']
        if o and o.get('turn') == t['id'] and o.get('guest') and (seen or not o.get('web')):
            t['second'] = {'r': 'waits', 'line': _will(o, native_english.language() == 'de').strip()}


def _waiting(w):
    """The opinion that waits, as a thought for her attention."""
    s = load(w.core); o = s['waits']
    if not o:
        return []
    if not w.now - WAITS < o.get('t', 0) <= w.now + 600 or _settled(w.core, o):
        s['waits'] = {}; store(w.core, s)
        return []
    if o['guest'] and not o.get('theirs') and not w.able('guest:' + o['guest']['id']):
        return []
    q = ' '.join(o['q'].split()); q = q if len(q) <= 70 else q[:67] + '…'; mine = o['by'] == 'doubt'; job = o.get('job') == 'translate'
    return [{'key': 'team:opinion', 'en': ('finish the translation of "%s"' if job else 'get a second opinion on "%s"') % q, 'de': ('die Übersetzung von „%s“ fertig machen' if job else 'eine zweite Meinung zu „%s“ holen') % q, 'be': ('I was not sure about my answer', 'ich war mir bei meiner Antwort nicht sicher') if mine else ('you asked me for it', 'du hast mich darum gebeten'),
             'urgency': 0.9 if mine else 1.0, 'relevance': 1.0, 'drive': 'certainty', 'novelty': 0.5, 'cost': 0.2, 'data': {'kind': 'opinion', 'stage': 'go', 'd': {}}}]


def ask_go(w, j):
    """The next step of it, or its end. She writes to the owner when it was their wish or when something is wrong with what she said; that all is well stands in her thoughts and on the page of the team."""
    import native_work as work
    d = j['d']
    if 'o' not in d:
        s = load(w.core); d['o'] = s['waits']; s['waits'] = {}; store(w.core, s)
        if not d['o']:
            w.finish(j, count=False)
            return None
    x = _quiet(w, j)
    if x:
        return x
    o = d['o']
    if o.get('job') == 'translate':
        end = translate.outcome(o); q = work._short(o['q'], 120)
        work.tell(w, 'opinion', w.words('Your translation', 'Deine Übersetzung'), end.get('text') or w.words('My translator gave no usable answer for this: %s\n\nAsk me once more, then I do it with my own model.', 'Mein Übersetzer hat hierfür keine brauchbare Antwort gegeben: %s\n\nBitte mich noch einmal darum, dann mache ich es mit meinem eigenen Modell.') % q,
                  w.words('You asked me for it.', 'Du hast mich darum gebeten.'), key='opinion:%d:%s' % (o['t'], work._hash(o['q'])), full=end.get('text', ''))
        w.finish(j, en='Translated "%s"' % q if end.get('text') else '', de='„%s“ übersetzt' % q if end.get('text') else '', count=False)
        return None
    if _settled(w.core, o):
        w.finish(j, count=False)
        return None
    end = outcome(w.core, o, o.get('leader')); keep(w.core, o, end, w.now); q = work._short(o['q'], 120); wrong = end['end'] in ('differ', 'open') or end['holds'] is False
    if o['by'] == 'doubt' and o.get('turn') and end['end'] != 'none':
        n = notes(w.core, o['turn']); n[NOTE] = {'r': 'open' if end['end'] == 'open' else 'other' if wrong else 'same', 'line': end['text'][len(end.get('start', '')):]}
        with w.core.db() as c:
            w.core.save_meta210(c, o['turn'], n)
    if o['by'] != 'doubt' or wrong and end['end'] != 'none':
        work.tell(w, 'opinion', w.words('Second opinion', 'Zweite Meinung'), w.words('You asked: ', 'Du hast gefragt: ') + q + '\n\n' + end['text'], w.words('You wanted to know what the others say.', 'Du wolltest wissen, was die anderen sagen.') if o['by'] != 'doubt' else w.words('I was not sure about my answer.', 'Ich war mir bei meiner Antwort nicht sicher.'), key='opinion:%d:%s' % (o['t'], work._hash(o['q'])))
    first = end['text'].split('\n')[0]
    w.finish(j, en='Second opinion on "%s": %s' % (q, first), de='Zweite Meinung zu „%s“: %s' % (q, first), strong=wrong, count=False)
    return None


def ask_without(w, j, why):
    """The guest finds no memory: she waits for it, nobody stands beside her. Too slow or gone: she ends without it."""
    o = j['d'].get('o')
    if not o or why == 'memory':
        return False
    o['why'] = why; o['stage'] = 'done'
    return True


def ask_ends(w, j, why):
    """Her own model gave nothing again and again. When the owner had asked for it they hear about it."""
    import native_work as work
    o = j['d'].get('o') or {}
    if why != 'nothing':
        return False
    if o.get('by') == 'owner':
        title, said, why = (w.words('Your translation', 'Deine Übersetzung'), w.words('I could not finish the translation of: ', 'Ich konnte die Übersetzung nicht fertig machen von: '), w.words('You asked me for it.', 'Du hast mich darum gebeten.')) if o.get('job') == 'translate' else \
            (w.words('Second opinion', 'Zweite Meinung'), w.words('I could not get it for your question: ', 'Ich konnte sie nicht einholen, zu deiner Frage: '), w.words('You wanted to know what the others say.', 'Du wolltest wissen, was die anderen sagen.'))
        work.tell(w, 'opinion', title, said + work._short(o['q'], 200), why, key='opinion:%d:%s' % (o['t'], work._hash(o['q'])))
    return True


# ---- in the notice: the same opinion as a part of her reply ---------------------------------------------------------

def here(w, j):
    """The owner writes "are you sure?", "ask the others" or "translate …" while Gen is closed. True: her reply goes on from here."""
    import native_work as work
    d = j['d']
    if d.get('plain'):
        return False                                             # the translator could not do it, so her own model answers this message
    r = lay(w.core, text=d['text'], able=[g for g in w.s['guests'] if w.able('guest:' + g['id'])], leader=w.s['leader'] or None, web=w.able('web'))
    if 'no' in r:
        return False
    if 'said' in r:
        work._answer(w, j, r['said'], 'tool', 'Team')
    else:
        d['o'] = r['o']; j['stage'] = 'team'
    return True


def doubted(w, j, text):
    """She doubts her own answer and has no web to look it up: a guest is asked before the owner reads it, where that helps. True: her reply goes on from here."""
    d = j['d']; r = lay(w.core, question=d['text'], answer=text, able=[g for g in w.s['guests'] if w.able('guest:' + g['id'])], leader=w.s['leader'] or None, by='doubt')
    if 'o' not in r:
        return False
    d['o'] = r['o']; d['first'] = text; j['stage'] = 'team'
    return True


def _quiet(w, j):
    """The next question of an opinion in her own work, or None when everybody has answered. A guest that is not here any more is left out."""
    o = j['d']['o']
    while True:
        x = step(o)
        if x is None:
            return None
        guest = x.get('guest', '')
        if guest and not w.able('guest:' + guest) and (j['kind'] == 'reply' or not any(g['id'] == guest for g in w.s['guests'])):
            o['why'] = 'memory' if any(g['id'] == guest for g in w.s['guests']) else 'no_model'; o['stage'] = 'done'
            continue
        return w.ask(j, x['prompt'], x['tokens'], x['line'], system=x['system'], grammar=x['grammar'], temperature=x['temperature'], seed=x['seed'], guest=guest)


def quiet(w, j):
    """The next step of the opinion inside her reply; None when it is over and the owner has the answer."""
    import native_look as look
    import native_work as work
    x = _quiet(w, j)
    if x:
        return x
    d = j['d']; o = d.pop('o'); first = d.get('first', '')
    if o.get('job') == 'translate':
        end = translate.outcome(o)
        if end.get('no'):
            d['plain'] = True; j['stage'] = 'think'
        else:
            work._answer(w, j, end['text'], 'tool', end['origin'])
        return None
    end = outcome(w.core, o, o.get('leader'), o.get('look') is True and w.able('web') and not look.personal(w.core, o['q']), shown=not first); keep(w.core, o, end, w.now)
    if end['look']:
        d['queries'] = [end['look']]; d['question'] = o['q']; d['first'] = end['text']; j['stage'] = 'read'
        return None
    said = w.words('I was not sure about this and could not check it.', 'Ich war mir hier nicht sicher und konnte es nicht prüfen.') if first and end['end'] == 'none' else end['text']
    text = first + '\n\n' + said if first and not (end['end'] == 'exact' or end['end'] == 'agree' and end['holds'] is False) else said
    work._answer(w, j, text, 'model' if first else 'tool', '' if first else 'Team' + (' · ' + o['guest']['label'] if o['guest'] and o['theirs'] else ''))
    return None


def quiet_took(w, j, r):
    take(w.core, j['d']['o'], {k: r.get(k) for k in ('text', 'millis', 'tokens')})


def quiet_without(w, j, why):
    """The guest cannot answer now. The owner waits, so she goes on without it and says so."""
    o = j['d'].get('o')
    if o:
        o['why'] = why; o['stage'] = 'done'
    return bool(o)


def _say(en, de):
    return de if native_english.language() == 'de' else en


# ---- what the owner sees --------------------------------------------------------------------------------------------

def _card(s, m, first, language):
    """One model on the page: what it is, how far its exam is, and what came out of it."""
    if translate.fits(m):
        return {**{k: m[k] for k in ('id', 'label', 'family', 'size', 'load_ms', 'speed')}, 'job': 'translate', 'languages': len(translate.LANGUAGES)}
    x = sheet(s, m); open_ = len(left(x, language)); done = len(x['got']) + len(x['talk'].get(language) or {}); a, b = _count(x, ''), _count(x, 'program')
    out = {**{k: m[k] for k in ('id', 'label', 'family', 'size', 'load_ms')}, 'speed': m['speed'] or (s['members'].get(m['id']) or {}).get('speed', 0.0), 'done': done, 'all': done + open_, 'over': not open_, 'short': list(a), 'programs': list(b), 'word': '', 'says': '', 'blind': None, 'may': False}
    if first and m['id'] != first['id']:
        both = not open_ and not left(sheet(s, first), language); v = verdict(s, m['id'], first['id']); out['word'] = v['word'] if both else 'open'; out['blind'] = blind(s, m['id'], first['id'])
        out['says'] = '\n'.join(words(s, m['id'], first['id'], language == 'de', True).split('\n')[1:]) if both else ''
        talks = [(s['exam'].get(i) or {}).get('talk', {}).get(language) or {} for i in (m['id'], first['id'])]
        out['may'] = both and v['word'] == 'leads'; out['eyes'] = out['may'] and out['blind'] is None and all(t.get(n) for t in talks for n in _talks())
    return out


def show(core, data, now=None):
    """Everything for the page "My team". Every number was counted on this phone; where nothing was counted yet there is none."""
    import native_scout as scout
    import native_work as work
    can = data.get('can') if isinstance(data.get('can'), dict) else {}; first = known(can.get('leader')); able = [g for g in guests(can.get('guests')) if not first or g['id'] != first['id']]; now = int(now if now is not None else time.time())
    s = load(core); lang = native_english.language(); de = lang == 'de'; all_ = ([first] if first else []) + able; cards = [_card(s, m, first, lang) for m in all_]; all_ = [m for m in all_ if not translate.fits(m)]; notice(s, all_, now); kinds = []
    for part in PARTS:
        rows = [{'id': m['id'], 'right': r, 'n': n} for m in all_ for r, n in [_count(s['exam'].get(m['id']), part)] if n]
        if rows:
            most = max(x['right'] / x['n'] for x in rows); kinds.append({'kind': part, 'name': _name(part, de), 'rows': [{**x, 'best': len(rows) > 1 and x['right'] / x['n'] == most} for x in rows]})
    led_ = next((x for x in reversed(s['led']) if first and x.get('id') == first['id']), None); job = work.load(core)['job'] or {}
    trial = {'since': led_['t'], 'until': led_['t'] + TRIAL, 'on': now < led_['t'] + TRIAL, 'from': led_['from'], 'name': next((g['label'] for g in able if g['id'] == led_['from']), led_.get('name', ''))} if led_ and led_.get('from') in [g['id'] for g in able] else None
    return {'leader': cards[0] if first else None, 'guests': cards[1:] if first else cards, 'kinds': kinds, 'trial': trial, 'log': shown_log(core), 'testing': job['d'].get('id', '') if job.get('kind') == 'team' else '', 'wanted': s['scout'].get('test') or '',
            'on': core.setting('self_study', '0') == '1', 'asks': [_name(k, de) for k in closed.KINDS if RULES[k]], 'finds': scout.shown(s, de), 'looked': s['scout'].get('looked') or 0, 'newer': s['scout'].get('newer') or []}


_TEAM = re.compile(r"(?i)^\W*(?:(?:hey|hi|gen|genesis|and|und|so)\W+)*(?:who(?:['’]s| is| are)?(?: there| all)? (?:in|on) your team|what (?:other )?(?:ai )?models do you (?:have|use|lead)|(?:show|tell) me (?:about )?your team|who are your guests|do you have a team|which (?:of your )?(?:ai )?models? is (?:better|best)(?: at what)?|who (?:of you )?is (?:better|best) at what"
                   r"|wer (?:ist|gehört|gehoert) (?:alles )?(?:in|zu) dein\w* team|welche (?:anderen )?(?:ki|ki-modelle|modelle|kis) (?:hast|nutzt|benutzt|führst|leitest) du|(?:zeig|sag|erzähl) mir (?:etwas |was )?(?:von |über )?dein(?:em)? team|wer sind deine gäste|hast du ein team|wer (?:von euch )?kann was(?: besser| am besten)?|wer (?:von euch )?ist (?:worin )?(?:besser|am besten)(?: in was| worin)?|welches (?:deiner )?modelle? ist (?:besser|am besten))(?: (?:gen|genesis|right now|gerade|eigentlich|denn|jetzt))*\W*$")


def about(text):
    """The owner asks who is in her team, or which of them is better at what."""
    return isinstance(text, str) and len(text) <= 140 and bool(_TEAM.match(text))


def told(core, german=False):
    """The answer in the chat, only from what is on this phone and what was counted."""
    import native_work as work
    say = (lambda en, de: de) if german else (lambda en, de: en); w = work.load(core); d = show(core, {'can': {'guests': w['guests'], 'leader': w['leader']}}); first = d['leader']; out = []
    helper = ''.join(say(' %s translates for me.', ' %s übersetzt für mich.') % g['label'] for g in d['guests'] if g.get('job')); d['guests'] = [g for g in d['guests'] if not g.get('job')]
    if not d['guests']:
        return say('I work alone at the moment%s. When you add a second model under Gen → "My team", I can let it check me.', 'Ich arbeite gerade allein%s. Wenn du unter Gen → „Mein Team“ ein zweites Modell dazuholst, kann es mich prüfen.') % (say(' and think with ', ' und denke mit ') + first['label'] if first else '') + helper
    names = {m['id']: m['label'] for m in ([first] if first else []) + d['guests']}
    out.append(say('I lead the team and think with %s. My guests: %s.', 'Ich führe das Team und denke mit %s. Meine Gäste: %s.') % (first['label'] if first else '?', ', '.join(g['label'] for g in d['guests'])) + helper)
    for k in d['kinds']:
        if len(k['rows']) > 1:
            out.append('- %s: %s' % (_capital(k['name']), ', '.join(say('%s %d of %d', '%s %d von %d') % (names[r['id']], r['right'], r['n']) for r in k['rows'])))
    if len(out) == 1:
        out.append(say('Nobody has taken the same exam as I did yet, so I cannot say who is better at what.', 'Noch hat niemand dieselbe Prüfung gemacht wie ich, darum kann ich nicht sagen, wer was besser kann.'))
    else:
        out.insert(1, say('In the same exam this many tasks were right:', 'In derselben Prüfung waren so viele Aufgaben richtig:'))
    return '\n'.join(out)


def _capital(text):
    return text[:1].upper() + text[1:]


# ---- the command "team" ---------------------------------------------------------------------------------------------

def run(core, data, model=''):
    op = data.get('op'); one = lambda key: (known(data.get(key)) or {}).get('id') or str(data.get(key) or '')[:61]
    if op == 'show':
        on_phone(core, data.get('can'))
        return show(core, data)
    if op == 'pairs':
        return {'pairs': pairs(core, one('id'), one('leader'))}
    if op == 'picked':
        return {'blind': picked(core, one('id'), one('leader'), data.get('picks'))}
    if op == 'promote':
        return promote(core, data)
    if op == 'test':                                          # the owner wants this one tested first
        can = data.get('can') if isinstance(data.get('can'), dict) else {}; m = next((g for g in guests(can.get('guests')) if g['id'] == data.get('id')), None); s = load(core)
        if data.get('id') != '' and m is None:
            raise ValueError('This model does not belong to the team.')
        s['scout']['test'] = m['id'] if m else ''; store(core, s)
        return {'test': s['scout']['test']}
    if op == 'leave':                                         # a find the owner does not want
        import native_scout as scout
        scout.leave(core, str(data.get('id') or ''))
        return show(core, data)
    if op == 'drop':
        return drop(core, data.get('n'))
    if op == 'right':
        return settle(core, data.get('n'), data.get('who'), str((known(data.get('leader')) or {}).get('id') or model))
    raise ValueError('Unknown command.')
