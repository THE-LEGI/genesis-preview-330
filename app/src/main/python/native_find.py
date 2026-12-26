"""Update 78: one search over everything Gen keeps, for the owner's eyes: what the owner told her, what she learned, her reports, the pages
she read, her own work and the chats. It finds a word while it is still being typed. It only reads: nothing is written, and nothing leaves the phone."""
import re
import time
import unicodedata

import native_drive as drive
import native_remember as remember
import native_research as research
import native_search as finder

ORDER = ('you', 'fact', 'chat', 'report', 'page', 'own')
PER_KIND = 6
SECONDS = 0.5               # so long old chats are read for one search, the newest first
SHORT = 170                 # letters of the passage that is shown
_SCREEN = 'Seen on screen ('
_READ = ('Page read in the GENESIS browser (', 'Task evidence from the web (', 'Research evidence (', 'Research dossier evidence (', 'Investigation evidence (')
_OWN = (research.GOAL_HEAD, drive.PROJECT_HEAD, drive.RESULT_HEAD, drive.IDEA_HEAD, drive.DAILY_HEAD)
_LINK = re.compile(r'https://[^\s<>"\')\]]+')


def _link(text):
    found = _LINK.search(text)
    return found[0].rstrip('.,;') if found else ''


def describe(text, origin=''):
    """What a stored note is, in words for people: (kind, title, text, address of the page)."""
    head, _, rest = text.partition('\n')
    fact = research.fact_parts(text)
    if fact:
        return 'fact', fact['fact'], '\n'.join(filter(None, [fact['task'], *fact['sources'], fact['check']])), _link(' '.join(fact['sources']))
    task = research.report_title(text)
    if task is not None:
        return 'report', task or 'Report', '\n'.join(text.split('\n')[2:]).strip(), ''
    first, _, body = rest.partition('\n')
    if head in _OWN:
        if head == drive.IDEA_HEAD or head == drive.DAILY_HEAD:
            return 'own', first.strip(), rest.strip(), ''
        return 'own', first.split(': ', 1)[-1].strip(), body.strip(), ''
    if head.startswith(_READ[0]):
        link, _, page = body.partition('\n')
        return 'page', first.strip(), page.strip(), _link(link)
    if head.startswith(_READ):
        return 'page', first.split(': ', 1)[-1].strip(), body.strip(), _link(body)
    if head.startswith(_SCREEN):
        lines = rest.split('\n', 2)
        return 'page', ' · '.join(x.split(': ', 1)[-1].strip() for x in lines[:2]), lines[2].strip() if len(lines) > 2 else '', ''
    if origin == 'owner' or text.startswith(remember.SAID):
        return 'you', '', text.removeprefix(remember.SAID).strip(), ''
    return 'page', head.strip()[:120], rest.strip() or head.strip(), _link(text)


def _fold(text):
    """Letters as the search compares them: small, without accents, ß as ss."""
    return ''.join(c for c in unicodedata.normalize('NFKD', str(text).casefold()) if not unicodedata.combining(c))


class _Words:
    """What was typed. The last word may still be unfinished, so the beginning of a word is enough."""

    def __init__(self, query):
        self.all = list(dict.fromkeys(re.findall(r'\w+', _fold(query))))[:12]
        self.phrase = ' '.join(self.all)
        self.starts = [re.compile(r'(?<!\w)' + re.escape(w)) for w in self.all]

    def score(self, text):
        """0 when a typed word is missing in short questions, and when less than two thirds of the words of a longer one are there."""
        low = _fold(text)
        hits = sum(1.0 if s.search(low) else 0.6 if len(w) >= 4 and w in low else 0.0 for w, s in zip(self.all, self.starts))
        there = hits / len(self.all) if self.all else 0.0
        if there < (0.6 if len(self.all) < 3 else 0.66) or len(self.all) == 2 and hits < 1.2:
            return 0.0
        return there + (0.25 if len(self.all) > 1 and self.phrase in ' '.join(re.findall(r'\w+', low)) else 0.0)

    def passage(self, text):
        """The place of the text where most of the words stand close together."""
        text = ' '.join(str(text).split())
        if len(text) <= SHORT:
            return text
        low, places = _fold(text), []
        if len(low) == len(text):           # the same letters at the same places; otherwise the beginning is shown
            for s in self.starts:
                places += [m.start() for m in list(s.finditer(low))[:40]]
        if not places:
            return text[:SHORT].rsplit(' ', 1)[0] + ' …'
        begin = max(places, key=lambda p: (sum(1 for q in places if p <= q < p + SHORT), -p))
        begin = max(0, begin - 30)
        if begin:
            begin = text.find(' ', begin) + 1 or begin
        end = begin + SHORT
        return ('… ' if begin else '') + (text[begin:end].rsplit(' ', 1)[0] + ' …' if end < len(text) else text[begin:])


def _notes(core, words, query, hits):
    """(score, kind, id, title, text, link, created) of all notes that fit."""
    seen, out, near = set(), [], dict(hits)      # near: found by meaning, other words for the same thing

    def look(ident, text, created, origin='', least=0.0):
        if ident in seen or not isinstance(text, str):
            return
        seen.add(ident)
        kind, title, body, link = describe(text, origin)
        score = max(words.score(title + '\n' + body), least, 0.5 * near.get(ident, 0.0))
        if score > 0:
            out.append((score, kind, ident, title, body, link, str(created or '')))
    for n in remember.owner_notes(core):
        look(n['id'], n['text'], n['created'], 'owner')
    for ident, text, created in finder.notes(core, research.KEY_FACT_HEAD, research.REPORT_HEAD, research.JOB_HEAD, *_OWN, limit=600):
        look(ident, text, created)
    for n in core.lexical_relevant_notes(query, 40):            # everything else through the index, whole words
        look(n['id'], n['text'], n['created'], least=min(0.6, n['score'] * 0.6))
    for ident in near:
        if ident not in seen:
            try:
                d = core.note_detail(ident)
            except ValueError:
                continue
            look(ident, d['text'], '', (d.get('origin') or {}).get('kind') or '')
    return out


def _pages(core, words):
    """Pages of her library, newest first."""
    for page in research.library_pages(core):
        score = max(words.score(page['title']) * 1.1, words.score(page['title'] + '\n' + page['text']) * 0.9)
        if score > 0:
            yield score, page


def _chats(core, words, until):
    """The best place of every chat that fits: {chat: (score, id, question, answer, created, places)}, and whether all chats were read."""
    best = {}
    with core.db() as c:
        rows = c.execute("SELECT h.id,h.prompt,h.answer,h.created,t.conv FROM history h JOIN chat_turns t ON t.turn_id=h.id "
                         "WHERE h.mode IN ('chat','chat_system') ORDER BY h.id DESC")
        for ident, asked, answer, created, conv in rows:
            if time.monotonic() > until:
                return best, False
            if not isinstance(asked, str) or not isinstance(answer, str):
                continue
            score = max(words.score(asked[:8000]), words.score(answer[:16000]) * 0.9)
            if score <= 0:
                continue
            old = best.get(conv)
            if old is None or score > old[0]:
                best[conv] = (score, ident, asked, answer, str(created or ''), (old[5] if old else 0) + 1)
            else:
                best[conv] = old[:5] + (old[5] + 1,)
    return best, True


def find(core, query, hits=()):
    """{'items': [{'kind','id','title','text','when','link','places'}], 'count': {kind: all that fit}, 'whole': False when old chats were left out}."""
    query = ' '.join(str(query or '').split())[:200]
    words = _Words(query)
    if len(query) < 2 or not words.all:
        return {'items': [], 'count': {}, 'whole': True}
    groups = {k: [] for k in ORDER}
    for score, kind, ident, title, text, link, created in _notes(core, words, query, hits):
        shown = words.passage(text)
        if kind == 'fact':
            shown = text.split('\n', 1)[0]                      # the statement is the title; below it stands where it comes from
        groups[kind].append((score, created, {'kind': kind, 'id': ident, 'title': title, 'text': shown, 'when': created[:10], 'link': link}))
    known = {x['link'] for _, _, x in groups['page'] if x['link']}
    for score, page in _pages(core, words):
        if page['url'] not in known:
            groups['page'].append((score, page['day'], {'kind': 'page', 'id': 0, 'title': page['title'], 'text': words.passage(page['text']), 'when': page['day'], 'link': page['url']}))
    chats, whole = _chats(core, words, time.monotonic() + SECONDS)
    titles = {}
    if chats:
        with core.db() as c:
            ids = list(chats)
            for k in range(0, len(ids), 400):
                part = ids[k:k + 400]
                titles.update(c.execute('SELECT id,title FROM conversations WHERE id IN (' + ','.join('?' * len(part)) + ')', part).fetchall())
    for conv, (score, _, asked, answer, created, places) in chats.items():
        where = asked if words.score(asked) >= words.score(answer) and asked.strip() else answer
        groups['chat'].append((score, created, {'kind': 'chat', 'id': conv, 'title': str(titles.get(conv) or ''), 'text': words.passage(where), 'when': created[:10], 'link': '', 'places': places}))
    items = []
    for kind in ORDER:
        groups[kind].sort(key=lambda g: (round(g[0], 2), g[1]), reverse=True)
        items += [g[2] for g in groups[kind][:PER_KIND]]
    return {'items': items, 'count': {k: len(g) for k, g in groups.items() if g}, 'whole': whole}


def note(core, ident):
    """One note, to read."""
    if type(ident) is not int or ident < 1:
        raise ValueError('Invalid note.')
    d = core.note_detail(ident)
    origin = (d.get('origin') or {}).get('kind') or ''
    kind, title, text, link = describe(d['text'], origin)
    with core.db() as c:
        created = c.execute('SELECT created FROM notes WHERE id=?', (ident,)).fetchone()[0]
    return {'id': ident, 'kind': kind, 'title': title, 'text': text[:60000], 'link': link, 'when': str(created or '')[:16]}


def forget(core, ident):
    """The owner deletes one note. Goals, projects and ideas have their own place, where a running one is also stopped."""
    if note(core, ident)['kind'] == 'own':
        raise ValueError('Open the Gen page to change this.')
    remember.remove(core, ident)
    return {'deleted': True}
