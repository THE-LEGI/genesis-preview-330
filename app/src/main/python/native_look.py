"""Update 78: she was not sure, so she looks it up.

After an answer from her own head the numbers of the engine say how likely it is right (native_mind.chance). When that is too little, she does not
leave it at that: while the owner reads the first answer she reads about it, writes what the pages say, and asks herself what matters most: was I right?
The outcome goes to three places. The owner sees it under the first answer. Her record counts it, so she knows better and better how far she can trust
her own head. And what the pages say is kept as a key fact with its source, so she knows it the next time.

One small step after the other, like native_making: the window does what a step says (Steps.java) and hands back what came out. Only one question at a
time. The owner can stop her or write at any moment; then the first answer simply stays as it is, marked as not sure.
Nothing here opens the network or runs a model.
"""
import json
import re
import time

import native_books as books
import native_conversations as conversations
import native_diary as diary
import native_mind as mind
import native_record as record
import native_remember as remember
import native_research as research

UNSURE, CHECKED = 'unsure78', 'checked78'        # in the notes of a turn: how often such answers are right (1 to 9 of 10); what the look brought
KIND = 'know'                                    # in her record: questions from her own head
TITLE = {'en': 'I looked it up', 'de': 'Ich habe nachgesehen'}
READ = 3                                         # pages for one question
WORDS = 'root ::= "same" | "different" | "unclear"'
_job = {}


# ---- how sure is she, in words that her own record has corrected ---------------------------------------------------

def of_ten(core, p, model=''):
    """How many of ten such answers are right: the engine's numbers, corrected by what earlier looks have shown. The more looks, the more they count."""
    try:
        rows = record.rows(core, KIND, model=model, limit=60, judged=True)
    except Exception:
        rows = []
    p = (8 * p + sum(r['ok'] for r in rows)) / (8 + len(rows))
    return max(1, min(9, round(10 * p)))


# ---- do two answers say the same? ----------------------------------------------------------------------------------

_LINK = re.compile(r'https?://\S+|\[[\d,;\s–-]+\]')
_SMALL = frozenset('the a an and or of in on at to by for from with as is was are were it its he she his her they this that these those there who which what when where how not no yes about around over than also known called named one two '
                   'der die das den dem des ein eine einen einem einer eines und von vom zu zum zur in im an am auf für aus mit als ist war sind waren wird wurde es er sie sein seine ihr ihre dies diese dieser dieses wer was wann wo wie welche nicht kein keine ja nein etwa rund auch '
                   'january february march april may june july august september october november december januar februar märz april mai juni juli august september oktober november dezember'.split())


# Words that belong to many names and say nothing alone.
_COMMON = frozenset('mount river lake sea ocean bay cape island islands city saint sir lord king queen president chancellor doctor north south east west northern southern eastern western great new old republic kingdom united states world war cup '
                    'berg fluss see meer ozean insel stadt sankt könig königin präsident kanzler nord süd ost west neue alte republik königreich vereinigte staaten welt krieg '
                    'german french italian english british american austrian spanish portuguese dutch belgian swiss russian ukrainian polish czech hungarian greek roman turkish danish swedish norwegian finnish irish scottish indian chinese japanese korean egyptian african asian european renaissance '
                    'deutsche deutscher deutschen französische französischer italienische italienischer englische englischer britische britischer amerikanische amerikanischer österreichische österreichischer spanische spanischer niederländische niederländischer russische russischer polnische polnischer griechische griechischer römische römischer'.split())
_LINKS = frozenset('of the von van de der di da del la le al bin zu zum'.split())
# What answers of this kind say around the name. Two answers that share only these words share nothing.
_AROUND = frozenset('written wrote author writer novel book play poem painted painter painting artist created composed composer invented inventor discovered founded founder built born died published directed director designed famous well-known often located situated lies based '
                    'first last largest smallest highest longest fact sometimes generally officially year century country world person people important history historical '
                    'geschrieben schrieb autor buch roman stück gemalt malte maler gemälde bild künstler geschaffen komponiert komponist erfunden erfinder entdeckt entdecker gegründet gründer gebaut geboren gestorben veröffentlicht berühmt bekannt liegt befindet '
                    'erste letzte größte kleinste höchste längste jahr jahrhundert land welt mensch menschen wichtig geschichte wurde wurden worden sehr auch einer eines dass oder'.split())
# "I have no exact information, but …" is not the answer.
_SHY = re.compile(r"(?i)^(?:unfortunately,? |leider )?(?:i (?:do not|don['’]t|cannot|can['’]t|can not|am not|have no|can (?:confirm|tell)|am unable)|i['’]m not|as an ai|ich (?:habe (?:keine|leider)|weiß (?:es )?(?:nicht|leider)|kann (?:nicht|leider|das)|bin (?:mir )?nicht))\b")


def _head(text, most=2):
    """The beginning of an answer, where it says it."""
    plain = ' '.join(_LINK.sub(' ', str(text or '')).replace('*', ' ').replace('#', ' ').split())
    plain = re.sub(r'\b(St|Dr|Mr|Mrs|No|Nr|ca|z|B|[A-Z])\.', r'\1', plain); plain = re.sub(r'\s+([.,;:!?])', r'\1', plain)
    said = re.split(r'(?<=[.!?])\s+', plain)
    while _SHY.match(said[0]):
        rest = re.split(r'(?i)\b(?:but|however|aber|jedoch)\b,? ', said[0], maxsplit=1)
        if len(rest) == 2 and len(rest[1]) > 20:
            said[0] = rest[1]                                # "… the exact year, but I can tell you that it was in 1938"
            break
        if len(said) == 1:
            break
        said.pop(0)
    return ' '.join(said[:most])


def _names(text, question):
    """The names in a sentence that the question does not hold already, each by its last word: Goethe for Johann Wolfgang von Goethe, Elbe for Elbe River."""
    asked = {w.casefold() for w in re.findall(r"[^\W\d_][\w'’-]*", str(question or ''))}; out = []; one = []

    def close():
        kept = [w for w in one if w not in _COMMON and w not in asked and w.rstrip('s') not in asked and w + 's' not in asked]
        if kept:
            out.append(kept[-1])
        one.clear()
    for w in re.findall(r"[^\W\d_][\w'’-]*|[^\w\s]", text):
        low = w.casefold()
        if w[0].isupper() and (len(w) > 2 or any(x.isdigit() for x in w)) and low not in _SMALL:
            one.append(low)
        elif one and low in _LINKS:
            continue
        else:
            close()
    close()
    return out


def _words(text, question):
    asked = {w.casefold() for w in re.findall(r'\w+', str(question or ''))}
    return {w for w in (x.casefold() for x in re.findall(r"[^\W\d_]{4,}", text)) if w not in asked and w not in _SMALL and w not in _COMMON and w not in _AROUND}


def _near(a, b):
    """The same name, also when one language writes it a little differently (Kopenhagen, Copenhagen)."""
    if a == b or len(a) >= 5 and len(b) >= 5 and (a.startswith(b) or b.startswith(a)):
        return True
    if min(len(a), len(b)) < 5 or abs(len(a) - len(b)) > 3:
        return False
    row = list(range(len(b) + 1))
    for i, x in enumerate(a, 1):
        last, row[0] = row[0], i
        for j, y in enumerate(b, 1):
            last, row[j] = row[j], min(row[j] + 1, row[j - 1] + 1, last + (x != y))
    return row[-1] <= max(1, max(len(a), len(b)) // 4)


def _years(text):
    return set(re.findall(r'(?<![\d.,])(?:1\d|20)\d\d(?![\d]|[.,]\d)', str(text or '')))


def compare(question, first, found):
    """'same', 'different' or '' by the figures and names in both answers alone. '' whenever that is not plain."""
    known = research.figures(str(question or ''))
    if figure_asked(question):
        fa, fb = research.figures(_head(first)) - known, research.figures(_head(found)) - known
        ya, yb = _years(_head(first)) - _years(question), _years(_head(found)) - _years(question)
        if ya and yb:
            return 'same' if ya & yb else 'different'      # 6 September 1938 and 6 May 1937 share a 6 and nothing else
        if fa or fb:
            return 'same' if fa & fb else 'different' if fa and fb else ''
    a, b = _head(first, 1), _head(found, 1); na, nb = _names(a, question), _names(b, question)
    if any(_near(x, y) for x in na for y in nb):
        return 'same'
    return 'different' if na and nb and not _words(a, question) & _words(b, question) else ''


_NUMBER_ASKED = re.compile(r"(?i)\b(?:when|what year|which year|how (?:many|much|old|tall|high|long|big|far|deep|heavy|fast|large)|wann|wie (?:viele?|alt|hoch|groß|lang|weit|tief|schwer|schnell)|welche[mns]? jahr)\b")


def figure_asked(question):
    """The answer is a figure or a date."""
    return bool(_NUMBER_ASKED.search(str(question or '')))


def judge_prompt(question, first, found):
    return ('Question: ' + research.clean(question, 400) + '\n\nAnswer 1: ' + _head(first)[:500] + '\n\nAnswer 2: ' + _head(found)[:500] +
            '\n\nDo both answers give the same answer to the question? Different wording, language or extra details do not matter; a different name, place, number or year does. Write one word: same, different or unclear.')


def verdict(question, first, found, word=''):
    """'fits', 'wrong' or 'open'. When the comparison by code finds a contradiction, that decides: in the tests it never blamed a right answer (0 of 416),
    and 46 of the 51 wrong ones were found this way. That something fits, she only says when her own word and the code do not speak against it."""
    code = compare(question, first, found); word = str(word or '').strip().casefold()
    if code == 'different':
        return 'wrong'
    return 'fits' if word == 'same' else 'open'


# ---- the steps -----------------------------------------------------------------------------------------------------

def _turn(core, ident):
    """(question, answer, notes) of a turn, or None."""
    with core.db() as c:
        row = c.execute('SELECT h.prompt,h.answer,p.body FROM history h LEFT JOIN turn_provenance210 p ON p.turn_id=h.id WHERE h.id=?', (int(ident),)).fetchone()
    if not row or not isinstance(row[0], str) or not isinstance(row[1], str):
        return None
    try:
        meta = json.loads(row[2]) if row[2] else {}
    except ValueError:
        meta = {}
    return row[0], row[1], meta if isinstance(meta, dict) else {}


def _note(core, ident, meta):
    with core.db() as c:
        core.save_meta210(c, int(ident), meta)


def _step(op, line, **more):
    _job['n'] = _job.get('n', 0) + 1
    _job['op'] = op
    return {'op': op, 'id': _job['n'], 'line': line, **more}


def _w(en, de):
    return de if _job.get('de') else en


def begin(core, data, model='', german=False, now=None):
    """The first step for the answer with this number, or {'op': 'done', 'end': …} when there is nothing to look up or nothing may be sent."""
    ident = data.get('turn')
    if type(ident) is not int:
        raise ValueError('Invalid note.')
    _job.clear()
    row = _turn(core, ident)
    if not row or not row[0].strip() or not isinstance(row[2].get(UNSURE), int) or row[2].get(CHECKED):
        return {'op': 'done', 'end': 'gone'}
    research.check(core)
    query = research.query_text(core, row[0])
    _job.update(turn=ident, q=row[0], first=row[1], de=german, model=model, t0=time.time(), now=now)
    return _step('web', _w('I look it up…', 'Ich schaue nach…'), queries=[query], per_query=READ)


def took(core, data):
    """What came out of the last step. Returns the next one, or {'op': 'done', 'end': 'fits' | 'wrong' | 'open' | 'nothing'}."""
    if not _job or data.get('id') != _job.get('n'):
        return {'op': 'done', 'end': 'gone'}
    if _job['op'] == 'web':
        return _pages(core, data.get('pages'))
    text = str(data.get('text') or '').strip()
    return _judged(core, text) if _job.get('found') else _written(core, text)


def _pages(core, pages):
    rows, seen = [], set()
    for x in pages if isinstance(pages, list) else []:
        if not isinstance(x, dict) or not all(isinstance(x.get(k), str) for k in ('title', 'url', 'text')):
            continue
        try:
            url = core.web_url120(x['url'], owner=True)
        except ValueError:
            continue
        body = research.clean(x['text'], 12000)
        if len(body) < 80 or url in seen:
            continue
        seen.add(url)
        rows.append(dict(title=research.clean(x['title'] or 'Web page', 140), url=url, text=body, kind='Page excerpt', family='Website'))
    if not rows:
        return _end(core, 'nothing')
    try:
        research.library_save(core, rows, _job['q'][:200])
    except Exception:
        pass
    plan = research.web_prompt(_job['q'], rows, 'de' if _job['de'] else 'en', limit=5)
    if not plan:
        return _end(core, 'nothing')
    _job.update(rows=rows, plan={k: plan[k] for k in ('prompt', 'grammar', 'numbers', 'sources', 'excerpts')})
    return _write()


def _write():
    p = _job['plan']; many = len(_job['rows'])
    return _step('ask', _w('I read %d pages about it…', 'Ich lese %d Seiten darüber…') % many if many > 1 else _w('I read a page about it…', 'Ich lese eine Seite darüber…'), prompt=p['prompt'] + _job.get('again', ''), grammar=p['grammar'],
                 tokens=500, seconds=420, temperature=research.WAY['temp'], think=research.WAY['think'])


def _written(core, text):
    p = _job['plan']; summary, used, _ = research.cite_check(text[:16000], p['numbers'])
    out = research.checked(summary, _job['rows'], _job['q'], 'de' if _job['de'] else 'en'); summary = out['text'].strip()
    if out['again'] and not _job.get('again'):
        _job['again'] = out['again']
        return _write()                                     # she mixed something up: a second look at the same pages
    if not summary or books.says_nothing(summary):
        return _end(core, 'nothing')
    used = [n for n in used if n in research.cite_check(summary, p['numbers'])[1]]
    if not used:
        return _end(core, 'nothing')                        # an answer that names no page is no better than the first one
    _job.update(found=summary, used=used)
    if compare(_job['q'], _job['first'], summary) == 'different':
        return _end(core, 'wrong')                          # no question to her model is needed for that
    return _step('ask', _w('Was I right?', 'Hatte ich recht?'), prompt=judge_prompt(_job['q'], _job['first'], summary), grammar=WORDS, tokens=16, seconds=60, temperature=0.0, think=0)


def _judged(core, word):
    return _end(core, verdict(_job['q'], _job['first'], _job['found'], word))


def _end(core, end):
    """Writes down what came of it, everywhere it belongs."""
    job = dict(_job); _job.clear(); de = job['de']; row = _turn(core, job['turn'])
    if not row:
        return {'op': 'done', 'end': 'gone'}                # the owner has deleted that turn meanwhile
    meta = row[2]; meta[CHECKED] = {'r': end}; out = {'op': 'done', 'end': end, 'turn': job['turn']}
    if end != 'nothing':
        p = job['plan']; meta[CHECKED]['s'] = [[t, u] for n, t, u in p['sources'] if n in job['used']][:4]
        if end != 'fits':
            head = {'wrong': ('My first answer was wrong. The pages say: ', 'Meine erste Antwort war falsch. Auf den Seiten steht: ')}.get(end, ('', ''))[1 if de else 0]
            text = TITLE['de' if de else 'en'] + '\n\n' + head + research.web_text(job['found'], job['used'], p['sources'], p['excerpts'], german=de)
            out['new'] = conversations.follow(core, job['turn'], text, {'native_label': 'GENESIS web search · %d pages read by herself · not independently verified' % len(job['rows'])})
        try:
            for fact in research.key_facts(job['found'], job['q'], p['sources'], 1):
                core.save_memory_text(fact, origin='native_research')
        except Exception:
            pass                                             # nothing to learn from it, or no room; the answer stands
    _note(core, job['turn'], meta)
    try:
        if end in ('fits', 'wrong'):
            record.note(core, KIND, end == 'fits', 'source', model=job['model'], ms=int(1000 * (time.time() - job['t0'])), done=True, text=job['q'][:200], now=job.get('now'))
        diary.add(core, 'look', job['q'][:200], {'fits': 'right', 'wrong': 'wrong', 'open': 'done', 'nothing': 'notfound'}[end])
    except Exception:
        pass
    return out


def run(core, data, model='', german=False):
    """One request of the window. op: begin {turn} | took {id, pages | text} | drop."""
    op = data.get('op')
    if op == 'begin':
        return begin(core, data, model, german)
    if op == 'took':
        return took(core, data)
    if op == 'drop':                                        # the owner stopped her or wrote: the first answer stays, marked as not sure
        _job.clear()
        return {'op': 'done', 'end': 'stopped'}
    raise ValueError('Unknown command.')


def question(core, ident):
    """The owner's words for this turn, '' without one."""
    row = _turn(core, ident) if type(ident) is int else None
    return row[0] if row else ''


_BEFORE = re.compile(r"(?i)^(?:der|die|das|den|dem|des|ein(?:e[mnrs]?)?|(?:m|d|s)ein(?:e[mnrs]?)?|ihr(?:e[mnrs]?)?|unser(?:e[mnrs]?)?|eue?r(?:e[mnrs]?)?|kein(?:e[mnrs]?)?|dies(?:e[mnrs]?)?|jede[mnrs]?|alle[nr]?|viele[nr]?|the|an?|my|your|his|her|our|their|this|every)$")


def _proper(text):
    """Words that look like names: written with a capital letter and without an article before them. In German every noun has the capital, but 'mein Bruder' is no name and 'heißt Jonas' is one."""
    out = set(); last = ''
    for w in re.findall(r"[^\W\d_][\w'’-]*|[.!?]", str(text or '')):
        if w[0].isupper() and len(w) >= 3 and w.casefold() not in _SMALL and not _BEFORE.match(last):
            out.add(w.casefold())
        last = w
    return out


def personal(core, text):
    """The question names a person, a place or a company that stands in the owner's own notes. Such words do not leave the phone without a tap."""
    asked = _proper(text)
    return bool(asked) and any(asked & _proper(n['text']) for n in remember.owner_notes(core))
