"""Update 78: one search over everything Gen keeps, for the owner's eyes: what the owner told her, what she learned, her reports, the pages
she read, her own work and the chats. It finds a word while it is still being typed. It only reads: nothing is written, and nothing leaves the phone."""
import re
import time

import native_bags as bags
import native_drive as drive
import native_feedback as feedback
import native_lessons as lessons
import native_remember as remember
import native_research as research
import native_search as finder

ORDER = ('you', 'fact', 'chat', 'report', 'page', 'own')
PER_KIND = 6
SECONDS = 0.35              # so long pages and old chats are read for one search; the next one goes on where this one stopped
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


class _Words:
    """What was typed. The last word may still be unfinished, so the beginning of a word is enough."""

    def __init__(self, query):
        self.all = list(dict.fromkeys(bags.words(query)))[:12]
        self.phrase = ' '.join(self.all)
        self.starts = [re.compile(r'(?<!\w)' + re.escape(w)) for w in self.all]

    def score(self, text):
        """0 when a typed word is missing in short questions, and when less than two thirds of the words of a longer one are there."""
        low = bags.fold(text)
        there = self._enough(sum(1.0 if s.search(low) else 0.6 if len(w) >= 4 and w in low else 0.0 for w, s in zip(self.all, self.starts)))
        return there + (0.25 if there and len(self.all) > 1 and self.phrase in ' '.join(re.findall(r'\w+', low)) else 0.0)

    def weigh(self, bag):
        """The same for the bag of its words (native_bags), many times faster."""
        return self._enough(sum(1.0 if ' ' + w in bag else 0.6 if len(w) >= 4 and w in bag else 0.0 for w in self.all))

    def _enough(self, hits):
        there = hits / len(self.all) if self.all else 0.0
        if there < (0.6 if len(self.all) < 3 else 0.66) or len(self.all) == 2 and hits < 1.2:
            return 0.0
        return there

    def passage(self, text):
        """The place of the text where most of the words stand close together."""
        text = ' '.join(str(text).split())
        if len(text) <= SHORT:
            return text
        low, places = bags.fold(text), []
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


def _pages(core, words, until):
    """The pages of her library that fit: [(score, when, number)], and whether all pages were looked at."""
    table, whole = research.library_words(core, until)
    return [(score, t, ident) for (ident, t), bag in table.items() for score in (words.weigh(bag),) if score > 0], whole


def _chats(core, words, until):
    """The best place of every chat that fits: {chat: [score, turn, places]}, and whether all chats were looked at."""
    def read(some):
        with core.db() as c:
            for ident, *_ in some:
                row = c.execute('SELECT prompt,answer FROM history WHERE id=?', (ident,)).fetchone()
                if row:
                    yield turns[ident], ' '.join(x[:16000] for x in row if isinstance(x, str))
    with core.db() as c:
        rows = c.execute("SELECT h.id,length(h.answer),t.conv FROM history h JOIN chat_turns t ON t.turn_id=h.id WHERE h.mode IN ('chat','chat_system') ORDER BY h.id DESC").fetchall()
    turns = {r[0]: tuple(r) for r in rows}
    table, whole = bags.fill(core, 'turn', list(turns.values()), read, until)
    best = {}
    for (ident, _, conv), bag in table.items():
        score = words.weigh(bag)
        if score > 0:
            old = best.get(conv)
            if old is None or score > old[0]:
                best[conv] = [score, ident, (old[2] if old else 0) + 1]
            else:
                old[2] += 1
    return best, whole


def find(core, query, hits=(), only='', most=PER_KIND):
    """{'items': [{'kind','id','title','text','when','link','places'}], 'count': {kind: all that fit}, 'whole': False when pages or old chats wait for the next search}.

    only: one kind alone, then up to 'most' of it, for the list behind "Show all"."""
    if only and only not in ORDER or type(most) is not int or not 1 <= most <= 200:
        raise ValueError('Invalid page.')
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
    until = time.monotonic() + SECONDS
    known = {x['link'] for _, _, x in groups['page'] if x['link']}
    pages, all_pages = _pages(core, words, until) if only in ('', 'page') else ([], True)
    more = 0
    for score, _, ident in sorted(pages, key=lambda p: (-round(p[0], 2), -p[1])):
        if more >= most:
            break
        page = research.library_page(core, ident)
        if page and page['url'] not in known:
            more += 1
            groups['page'].append((score, page['day'], {'kind': 'page', 'id': 0, 'page': ident, 'title': page['title'], 'text': words.passage(page['text']), 'when': page['day'], 'link': page['url']}))
    chats, all_chats = _chats(core, words, until + SECONDS) if only in ('', 'chat') else ({}, True)
    for conv, (score, turn, places) in sorted(chats.items(), key=lambda c: (-round(c[1][0], 2), -c[1][1]))[:most]:
        with core.db() as c:
            asked, answer, created, title = c.execute('SELECT h.prompt,h.answer,h.created,(SELECT title FROM conversations WHERE id=?) FROM history h WHERE h.id=?', (conv, turn)).fetchone()
        asked, answer = (x if isinstance(x, str) else '' for x in (asked, answer))
        where = asked if asked.strip() and words.score(asked) >= words.score(answer) else answer
        groups['chat'].append((score, str(created or ''), {'kind': 'chat', 'id': conv, 'title': str(title or ''), 'text': words.passage(where), 'when': str(created or '')[:10], 'link': '', 'places': places}))
    items = []
    for kind in ORDER:
        groups[kind].sort(key=lambda g: (round(g[0], 2), g[1]), reverse=True)
        items += [g[2] for g in groups[kind][:most]] if only in ('', kind) else []
    count = {k: len(g) for k, g in groups.items() if g and only in ('', k)}
    if pages:
        count['page'] = count.get('page', 0) - more + len(pages)
    if chats:
        count['chat'] = len(chats)
    return {'items': items, 'count': count, 'whole': all_pages and all_chats}


def state(core):
    """How much of each kind she keeps, for the second lines of the Memory page. It is only counted, nothing is opened."""
    mine = finder.index(core)

    def many(*heads):
        return len(mine.with_head(heads)) if mine else sum(1 for _ in finder.notes(core, *heads))
    with core.db() as c:
        chats = c.execute('SELECT count(*) FROM conversations v WHERE EXISTS (SELECT 1 FROM chat_turns t WHERE t.conv=v.id)').fetchone()[0]
    rated = feedback.summary(core, 'en')
    learned = lessons.listing(core, 'en')
    return {'told': len(core.note_ids_of('owner')), 'facts': many(research.KEY_FACT_HEAD), 'reports': many(research.REPORT_HEAD, research.JOB_HEAD), 'pages': research.library_info(core, 0)['pages'], 'chats': chats,
            'lessons': learned['count'], 'learning': learned['on'], 'up': rated['up'], 'down': rated['down'], 'recall': feedback.recall_enabled(core), 'remember': remember.enabled(core), 'screen': len(core.note_ids_of('screen'))}


def page(core, ident):
    """One page of her library, to read."""
    found = research.library_page(core, ident) if isinstance(ident, str) else None
    if not found:
        raise ValueError('This page is not in my library.')
    return {'id': 0, 'page': ident, 'kind': 'page', 'title': found['title'], 'text': found['text'][:60000], 'link': found['url'], 'when': found['day'], 'topic': found['topic']}


def drop_page(core, ident):
    """The owner takes one page out of her library."""
    research.library_drop(core, ident)
    return {'deleted': True}


def note(core, ident):
    """One note, to read."""
    if type(ident) is not int or ident < 1:
        raise ValueError('Invalid note.')
    d = core.note_detail(ident)
    origin = (d.get('origin') or {}).get('kind') or ''
    kind, title, text, link = describe(d['text'], origin)
    with core.db() as c:
        created = c.execute('SELECT created FROM notes WHERE id=?', (ident,)).fetchone()[0]
    out = {'id': ident, 'kind': kind, 'title': title, 'text': text[:60000], 'link': link, 'when': str(created or '')[:16]}
    if kind == 'fact':
        out['fact'] = {**research.fact_parts(d['text']), 'id': ident, 'created': out['when']}         # the same parts as in the list of all facts
    return out


def forget(core, ident):
    """The owner deletes one note. Goals, projects and ideas have their own place, where a running one is also stopped."""
    if note(core, ident)['kind'] == 'own':
        raise ValueError('Open the Gen page to change this.')
    remember.remove(core, ident)
    return {'deleted': True}
