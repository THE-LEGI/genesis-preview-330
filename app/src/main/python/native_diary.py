"""Update 78: her work diary. What she did on her own: when, on what, and what came of it.

The study log in native_research holds numbers only and decides what she tries next. This diary is there for telling. It keeps the subject
as it was called at that time, so nothing turns into "(deleted)" later, and it knows every kind of her work: searches, projects, ideas,
programs, tasks for the owner. Subjects are sealed like every note; only time, kind and result stand in plain columns.

own_work_facts() collects today's real data. Every sentence about her work is made from it (told), so she never says anything about
herself that did not happen. Nothing here asks a model or opens the network.
"""
import json
import re
import time

TABLE = 'own_work78'
ROWS_MAX = 6000
RUNNING = 1800                 # something that started longer ago and never ended was interrupted
STUDIES = ('gap', 'goal', 'check')
LIMITED = True                 # her searches have a daily number. An engine without one (native_work) sets this to False, then nothing here speaks of it

KINDS = {                      # (English, German)
    'gap': ('Open point of a report', 'Offener Punkt aus einem Bericht'),
    'goal': ('Learning goal', 'Lernziel'),
    'check': ('Checked a key fact', 'Merksatz geprüft'),
    'topic': ('Set myself a topic', 'Eigenes Thema gewählt'),
    'project': ('Planned a project', 'Projekt geplant'),
    'result': ('Finished a project', 'Projekt abgeschlossen'),
    'idea': ('Wrote down an idea for myself', 'Idee für mich notiert'),
    'page': ('Rewrote my page "Who I am"', 'Meine Seite „Wer ich bin“ neu geschrieben'),
    'program': ('Program', 'Programm'),
    'app': ('Small app', 'Kleine App'),
    'task': ('Task for you', 'Aufgabe für dich'),
    'job': ('Big task for you', 'Großauftrag für dich'),
    'second': ('Wrote a program a second time to check it', 'Ein Programm zur Probe ein zweites Mal geschrieben'),
    'practice': ('Practised programming', 'Programmieren geübt'),
    'trial': ('Tried a better way of working', 'Bessere Arbeitsweise ausprobiert'),
    'exam': ('Took my exam', 'Prüfung abgelegt'),
    'reflect': ('Looked back at my work', 'Auf meine Arbeit zurückgeblickt'),
    'reply': ('Answered you', 'Dir geantwortet'),
    'look': ('Looked up whether my answer was right', 'Nachgesehen, ob meine Antwort stimmt'),
}
SAYS_IT = ('topic', 'project', 'result', 'idea', 'page', 'exam', 'reflect', 'reply')      # "done" adds nothing to these
RESULTS = {                    # (English, German, 1 = something came of it, 0 = neither, -1 = it did not work)
    'started': ('still running', 'läuft noch', 0),
    'report': ('report written (under "My reports")', 'Bericht geschrieben (unter „Meine Berichte“)', 1),
    'confirmed': ('confirmed by a second source', 'von einer zweiten Quelle bestätigt', 1),
    'disagree': ('another source disagrees', 'eine andere Quelle widerspricht', 1),
    'notfound': ('no second source found', 'keine zweite Quelle gefunden', 0),
    'nothing': ('found no readable page', 'keine lesbare Seite gefunden', -1),
    'stopped': ('interrupted, I will try it again', 'unterbrochen, ich versuche es noch einmal', 0),
    'unusable': ('cannot be asked as a public search', 'lässt sich nicht als öffentliche Suche stellen', -1),
    'done': ('done', 'fertig', 1),
    'works': ('works, all its tests passed', 'läuft, alle Tests bestanden', 1),
    'opens': ('opens, but something in it may not work', 'öffnet sich, aber etwas darin geht vielleicht nicht', 1),
    'fails': ('does not work properly yet', 'läuft noch nicht richtig', -1),
    'refused': ('was not usable, dropped', 'war nicht brauchbar, verworfen', -1),
    'agree': ('both give the same results', 'beide liefern dasselbe', 1),
    'corrected': ('found a mistake and corrected it', 'einen Fehler gefunden und verbessert', 1),
    'better': ('better, I keep it', 'besser, ich behalte es', 1),
    'right': ('I was right', 'ich hatte recht', 1),
    'wrong': ('I was wrong; now I know it', 'ich lag falsch; jetzt weiß ich es', 1),
    'worse': ('not better, dropped', 'nicht besser, verworfen', 0),
}


def _table(c):
    c.execute('CREATE TABLE IF NOT EXISTS ' + TABLE + '(id INTEGER PRIMARY KEY AUTOINCREMENT,t INTEGER NOT NULL,ended INTEGER NOT NULL DEFAULT 0,kind TEXT NOT NULL,result TEXT NOT NULL,ref INTEGER NOT NULL DEFAULT 0,note INTEGER NOT NULL DEFAULT 0,body BLOB NOT NULL)')
    c.execute('CREATE INDEX IF NOT EXISTS ' + TABLE + '_t ON ' + TABLE + '(t)')


def _whole(value):
    return value if type(value) is int and value > 0 else 0


def _body(core, what, more):
    return core.seal_text(json.dumps({'what': ' '.join(str(what or '').split())[:400], **{k: v for k, v in more.items() if isinstance(v, (int, float, str)) and v != ''}}, ensure_ascii=False))


def add(core, kind, what, result='started', ref=0, note=0, now=None, **more):
    """One piece of her work. Returns its number, for finish()."""
    if kind not in KINDS or result not in RESULTS:
        raise ValueError('Unknown kind of work.')
    now = int(now if now is not None else time.time())
    with core.db() as c:
        _table(c)
        ident = c.execute('INSERT INTO ' + TABLE + '(t,ended,kind,result,ref,note,body) VALUES(?,?,?,?,?,?,?)',
                          (now, 0 if result == 'started' else now, kind, result, _whole(ref), _whole(note), _body(core, what, more))).lastrowid
        if ident % 50 == 0:
            c.execute('DELETE FROM ' + TABLE + ' WHERE id<=(SELECT MAX(id) FROM ' + TABLE + ')-?', (ROWS_MAX,))
    return ident


def finish(core, ident, result, note=0, now=None):
    if result not in RESULTS:
        raise ValueError('Unknown kind of work.')
    with core.db() as c:
        _table(c)
        return c.execute('UPDATE ' + TABLE + ' SET result=?,note=?,ended=? WHERE id=? AND result=?',
                         (result, _whole(note), int(now if now is not None else time.time()), _whole(ident), 'started')).rowcount == 1


def sync(core):
    """Her searches come from the study log, together with the subject as it is called right now. Cheap, so it runs before every look into the diary."""
    import native_research as research
    log = research.study_state(core)['log']
    if not log:
        return 0
    changed = 0
    with core.db() as c:
        _table(c)
        c.row_factory = None
        have = {(t, kind, ref): (ident, result) for ident, t, kind, result, ref in c.execute('SELECT id,t,kind,result,ref FROM ' + TABLE + ' WHERE t>=?', (min(e['t'] for e in log),))}
        missing = [e for e in log if (e['t'], e['k'], e['id']) not in have]
        for e in log:
            row = have.get((e['t'], e['k'], e['id']))
            result = e['r'] if e['r'] in RESULTS else 'stopped'
            if row and row[1] == 'started' and result != 'started':
                c.execute('UPDATE ' + TABLE + ' SET result=?,note=?,ended=? WHERE id=?', (result, _whole(e.get('n')), int(time.time()), row[0]))
                changed += 1
    for e in missing:
        try:
            text = core.note_detail(e['id'])['text']
        except ValueError:
            text = ''
        what, still = research.study_subject(e['k'], text)
        result = e['r'] if e['r'] in RESULTS else 'stopped'
        add(core, e['k'], what, result, ref=e['id'], note=e.get('n') or 0, now=e['t'], open=still, again=1 if e.get('a') == 2 else 0)
        changed += 1
    return changed


def entries(core, since=0, kinds=(), limit=400):
    """The newest first: [{'id','t','ended','kind','result','ref','note','what', …}]."""
    sync(core)
    sql = 'SELECT id,t,ended,kind,result,ref,note,body FROM ' + TABLE + ' WHERE t>=?' + (' AND kind IN (' + ','.join('?' * len(kinds)) + ')' if kinds else '') + ' ORDER BY t DESC,id DESC LIMIT ?'
    out = []
    with core.db() as c:
        _table(c)
        for ident, t, ended, kind, result, ref, note, body in c.execute(sql, (int(since), *kinds, max(1, min(int(limit), ROWS_MAX)))).fetchall():
            try:
                more = json.loads(body)
            except ValueError:
                more = {}
            out.append({**more, 'id': ident, 't': t, 'ended': ended, 'kind': kind, 'result': result, 'ref': ref, 'note': note, 'what': more.get('what', '')})
    return out


def clear(core):
    """The owner deletes her diary."""
    with core.db() as c:
        _table(c)
        c.execute('DELETE FROM ' + TABLE)


# ---- in words -----------------------------------------------------------------------------------------------------------

def _result_words(e, german):
    result = 'stopped' if e['result'] == 'started' and time.time() - e['t'] > RUNNING else e['result']
    if result == 'done' and e['kind'] in SAYS_IT:
        return ''
    return RESULTS[result][1 if german else 0]


def line(e, german=False, day=True):
    """One line of the diary, for example "2026-12-26 08:10 · Learning goal: How do tides work? → report written …"."""
    what = KINDS[e['kind']][1 if german else 0]
    if e['what'] and e['kind'] != 'page':
        what += ': ' + e['what'][:200]
    if e.get('open'):
        what += ' — ' + str(e['open'])[:120]
    if e.get('again'):
        what = ('Zweiter Versuch · ' if german else 'Second try · ') + what
    if e['kind'] in ('program', 'app') and e.get('rounds'):
        what += (' (%d Runden)' if german else ' (%d rounds)') % e['rounds'] if e['rounds'] != 1 else ''
    came = _result_words(e, german)
    return time.strftime('%Y-%m-%d %H:%M' if day else '%H:%M', time.localtime(e['t'])) + ' · ' + what + (' → ' + came if came else '')


def lines(core, german=False, since=0, limit=400):
    return [line(e, german) for e in entries(core, since, limit=limit)]


def shown(core, german=False, limit=400):
    """The diary for the owner's window, the newest first. 'name' is the kind of work, 'came' what came of it, 'good' 1, 0 or -1, and 'note' the note it led to (0: nothing to open)."""
    all_, g = entries(core, 0, limit=limit), 1 if german else 0
    with core.db() as c:
        there = {r[0] for r in c.execute('SELECT id FROM notes WHERE id IN (' + ','.join('?' * len(all_)) + ')', [e['note'] for e in all_])} if all_ else set()
    out = []
    for e in all_:
        name = KINDS[e['kind']][g]
        if e.get('again'):
            name += ', zweiter Versuch' if german else ', second try'
        if e['kind'] in ('program', 'app') and e.get('rounds', 1) != 1:
            name += (', %d Runden' if german else ', %d rounds') % e['rounds']
        what = e['what'][:400] if e['kind'] != 'page' else ''
        if e.get('open'):
            what += ' — ' + str(e['open'])[:200]
        came = _result_words(e, german)
        out.append({'t': e['t'], 'kind': e['kind'], 'name': name, 'what': what, 'came': came, 'good': RESULTS[e['result']][2], 'note': e['note'] if e['note'] in there else 0})
    return out


# ---- the real data ------------------------------------------------------------------------------------------------------------

def midnight(now=None):
    t = time.localtime(now if now is not None else time.time())
    return int(time.mktime((t.tm_year, t.tm_mon, t.tm_mday, 0, 0, 0, 0, 0, -1)))


def _utc(t):
    return time.strftime('%Y-%m-%d %H:%M', time.gmtime(t))


def own_work_facts(core, since=None, now=None):
    """Today's real data about her own work, compact, for every sentence she says about it and for her inner state.

    since: from when on, else from midnight. All texts are the owner's or her own subjects, at most 200 characters each.
    {'on': self-study on, 'web': web on, 'since': seconds, 'left','per_day': searches of her own (None without a daily number),
     'running': {'kind','what','t'} or None, 'studies','checks','programs','other': entries of today, newest first, 'failures': those that did not work,
     'projects': {'open': [{'title','done','steps','next'}], 'finished': [{'title','result'}]},
     'goals': {'open': [text], 'count': n}, 'facts': {'count','confirmed','disputed','unchecked','new': [{'fact','source'}]},
     'open_points': [{'task','open'}], 'next': {'kind','what'} or None}"""
    import native_drive as drive
    import native_research as research
    now = int(now if now is not None else time.time())
    since = int(since if since is not None else midnight(now))
    log = entries(core, since, limit=600)
    state = research.study_state(core)
    running = next((e for e in log if e['result'] == 'started' and now - e['t'] <= RUNNING), None)
    ended = [e for e in log if e is not running]
    goals = [g for g in research.goal_list(core) if g['state'] == 'open']
    facts = research.fact_list(core, 1000)
    new = [f for f in facts if f['created'] >= _utc(since)]
    projects = drive.project_list(core, 20)
    opened = []
    for p in projects:
        if p['state'] == 'open':
            steps = drive.project_steps(core, p)
            waiting = [s for s in steps if s['state'] in ('open', 'running')]
            opened.append({'title': p['title'], 'done': len(steps) - len(waiting), 'steps': len(steps), 'next': waiting[0]['question'] if waiting else ''})
    skip = set(state['done']) | set(state['own'])
    gaps = [{'task': r['task'][:200], 'open': r['open'][:200]} for r in research.report_list(core, 60) if r['open'] and r['id'] not in skip]
    pick = research.study_pick(core, state)
    return {
        'on': core.setting('self_study', '0') == '1', 'web': bool(core.online_enabled()), 'since': since,
        'left': max(0, research.study_limit(core) - state['count']) if LIMITED else None, 'per_day': research.study_limit(core) if LIMITED else None,
        'running': {'kind': running['kind'], 'what': running['what'], 't': running['t']} if running else None,
        'studies': [e for e in ended if e['kind'] in ('gap', 'goal')], 'checks': [e for e in ended if e['kind'] == 'check'], 'programs': [e for e in ended if e['kind'] in ('program', 'app')],
        'other': [e for e in ended if e['kind'] not in STUDIES + ('program', 'app')],
        'failures': [e for e in ended if RESULTS[e['result']][2] < 0],
        'projects': {'open': opened, 'finished': [{'title': p['title'], 'result': p['result']} for p in projects if p['state'] == 'done']},
        'goals': {'open': [g['goal'] for g in goals][:20], 'count': len(goals)},
        'facts': {'count': len(facts), 'confirmed': sum(1 for f in facts if f['check'].startswith('confirmed')), 'disputed': sum(1 for f in facts if f['check'].startswith('sources disagree')),
                  'unchecked': sum(1 for f in facts if not f['check']), 'new': [{'fact': f['fact'][:200], 'source': f['sources'][0][:160] if f['sources'] else ''} for f in new[:12]]},
        'open_points': gaps[:10],
        'next': {'kind': pick['kind'], 'what': (pick.get('open') or pick.get('goal') or pick['fact']['fact'])[:200]} if pick else None,
    }


# ---- answers from it ------------------------------------------------------------------------------------------------------------

_ASKS = (
    ('learned', r"was (?:hast|haste) du (?:heute |gestern |zuletzt |diese woche |neues |heute neues |alles |so )*(?:gelernt|rausgefunden|herausgefunden)(?: heute)?|(?:hast du )(?:heute |heute schon )?(?:etwas|was) (?:neues )?gelernt"
                r"|what (?:did|have) you (?:learn|learned|learnt|find out|found out)(?: new)?(?: today| yesterday| lately| this week| so far)*|did you learn (?:anything|something)(?: new)?(?: today)?"),
    ('did', r"was (?:hast|haste) du (?:heute |gestern |zuletzt |den ganzen tag |so |alles |von dir aus |von selbst |allein[e]? )*(?:gemacht|getan|gearbeitet|geschafft)(?: heute)?|woran hast du (?:heute |gestern |zuletzt )*gearbeitet"
            r"|what (?:did|have) you (?:do|done|been doing|been up to|work on|worked on)(?: today| yesterday| lately| by yourself| on your own| this week)*"),
    ('projects', r"(?:was|welche|wie) (?:sind|lauten|laufen) (?:gerade )?deine (?:eigenen |aktuellen )?projekte|welche (?:eigenen )?projekte hast du(?: gerade)?|(?:zeig|zeige)(?: mir)?(?: mal)? deine (?:eigenen )?projekte|hast du (?:gerade )?(?:eigene )?projekte"
                 r"|what are your (?:own |current )?projects|(?:which|what) projects do you have|show(?: me)? your (?:own )?projects|do you have (?:any )?(?:own )?projects"),
    ('goals', r"(?:zeig|zeige|nenn|nenne|liste)(?: mir)?(?: mal)? (?:deine|die|meine) (?:offenen )?(?:lernziele|ziele)|was sind deine (?:offenen |aktuellen )?(?:lern)?ziele|welche (?:lern)?ziele hast du(?: gerade| noch)?|was willst du (?:als nächstes |noch )*(?:lernen|wissen|herausfinden)"
              r"|(?:show|list|tell)(?: me)? your (?:open )?(?:learning )?goals|what are your (?:open |current )?(?:learning )?goals|what do you want to (?:learn|know|find out)(?: next)?"),
    ('working', r"(?:woran|an was) arbeitest du(?: gerade| im moment| jetzt| zurzeit)?|was machst du(?: gerade| im moment| jetzt| so| denn)*|womit beschäftigst du dich(?: gerade)?|arbeitest du gerade(?: an (?:etwas|was))?"
                r"|what are you (?:working on|doing|up to)(?: right now| now| at the moment| today)?|are you working on (?:something|anything)(?: right now)?"),
    ('missing', r"was weißt du noch nicht|was ist (?:bei dir )?noch offen|welche fragen sind (?:bei dir )?noch offen|what (?:do|don t) you (?:still )?(?:not know yet|know yet)|what is still open(?: for you)?|which questions are still open(?: for you)?"),
)
_ASKS = tuple((name, re.compile(pattern)) for name, pattern in _ASKS)


def asks(key):
    """Which question about her work this is: learned, did, projects, goals, working, missing, or None. Expects the plain key of native_intents."""
    return next((name for name, pattern in _ASKS if len(key) <= 90 and pattern.fullmatch(key)), None) if isinstance(key, str) else None


def _n(n, one, many):
    return '%d %s' % (n, one if n == 1 else many)


def _bullets(rows, most, german):
    out = ['• ' + r for r in rows[:most]]
    if len(rows) > most:
        out.append(('• … und %d weitere' if german else '• … and %d more') % (len(rows) - most))
    return out


def _waits(f, german):
    """Why she is not looking anything up on her own right now, or ''."""
    if not f['on']:
        return 'Meine eigenen Suchen sind ausgeschaltet („Selbststudium“).' if german else 'My own searches are switched off ("Self-study").'
    if not f['web']:
        return 'Das Web ist aus, deshalb suche ich gerade nichts Neues.' if german else 'Web access is off, so I am not looking anything up right now.'
    if f['left'] == 0:
        return 'Meine Suchen für heute sind aufgebraucht.' if german else 'My searches for today are used up.'
    return ''


def _next(f, german):
    if not f['next']:
        return ''
    say = {'gap': ('Next I look into an open point of a report: "%s".', 'Als Nächstes schaue ich mir einen offenen Punkt aus einem Bericht an: „%s“.'),
           'goal': ('Next I take on the learning goal "%s".', 'Als Nächstes nehme ich mir das Lernziel „%s“ vor.'),
           'check': ('Next I look for a second source for "%s".', 'Als Nächstes suche ich eine zweite Quelle für „%s“.')}[f['next']['kind']][1 if german else 0]
    return say % f['next']['what'].rstrip('.')


def still_open(f, german=False):
    """What is really open in her work, as lines; [] when nothing is."""
    out = []
    if f['open_points']:
        out.append('Diese Fragen aus meinen Berichten sind noch offen:' if german else 'These questions from my reports are still open:')
        out += _bullets([p['open'] + ' (' + p['task'] + ')' for p in f['open_points']], 4, german)
    if f['facts']['unchecked'] or f['facts']['disputed']:
        out.append(', '.join(x for x in ((_n(f['facts']['unchecked'], 'Merksatz' if german else 'key fact', 'Merksätze' if german else 'key facts') + (' noch ohne zweite Quelle' if german else ' still without a second source')) if f['facts']['unchecked'] else '',
                                         (_n(f['facts']['disputed'], 'umstrittener Merksatz' if german else 'disputed key fact', 'umstrittene Merksätze' if german else 'disputed key facts')) if f['facts']['disputed'] else '') if x) + '.')
    broken = [e for e in f['programs'] if e['result'] == 'fails']
    if broken:
        out.append(('Läuft noch nicht richtig: ' if german else 'Does not work properly yet: ') + ', '.join(e['what'] for e in broken[:4]) + '.')
    return out


def told(core, question, german=False, f=None):
    """The answer to one of the questions in asks(), only from own_work_facts()."""
    f = f or own_work_facts(core)
    pick = lambda e: line(e, german, day=False)
    waits, nxt = _waits(f, german), _next(f, german)
    if question == 'learned':
        good = [e for e in f['studies'] if e['result'] == 'report']
        out = []
        if good:
            many = len(good) > 1
            out.append(('Heute habe ich mich von selbst mit %s beschäftigt:' if german else 'Today I looked into %s on my own:') % (('%d Themen' if many else 'einem Thema') if german else ('%d subjects' if many else 'one subject')).replace('%d', str(len(good))))
            out += _bullets([e['what'] + (' — ' + str(e['open']) if e.get('open') else '') for e in good], 6, german)
        if f['facts']['new']:
            out.append('Neue Merksätze von heute:' if german else 'New key facts from today:')
            out += _bullets([x['fact'] + (' (' + x['source'].split(' — ')[0] + ')' if x['source'] else '') for x in f['facts']['new']], 5, german)
        checked = [e for e in f['checks'] if e['result'] in ('confirmed', 'disagree')]
        if checked:
            out.append(('Nachgeprüft: ' if german else 'Checked: ') + ', '.join(x for x in (
                (_n(sum(e['result'] == 'confirmed' for e in checked), 'Merksatz bestätigt', 'Merksätze bestätigt') if german else _n(sum(e['result'] == 'confirmed' for e in checked), 'key fact confirmed', 'key facts confirmed')) if any(e['result'] == 'confirmed' for e in checked) else '',
                (_n(sum(e['result'] == 'disagree' for e in checked), 'widerspricht sich', 'widersprechen sich') if german else _n(sum(e['result'] == 'disagree' for e in checked), 'is disputed', 'are disputed')) if any(e['result'] == 'disagree' for e in checked) else '') if x) + '.')
        if not out:
            out.append('Heute habe ich noch nichts Neues gelernt.' if german else 'I have not learned anything new today yet.')
            if waits:
                out.append(waits)
        if f['facts']['count']:
            out.append(('Insgesamt habe ich %s, davon %d von einer zweiten Quelle bestätigt.' if german else 'In total I have %s, %d of them confirmed by a second source.') % (_n(f['facts']['count'], 'Merksatz' if german else 'key fact', 'Merksätze' if german else 'key facts'), f['facts']['confirmed']))
        return '\n'.join(out)
    if question == 'did':
        rows = sorted(f['studies'] + f['checks'] + f['programs'] + f['other'], key=lambda e: e['t'])
        if not rows and not f['running']:
            return ' '.join(x for x in ('Heute habe ich noch nichts von mir aus gemacht.' if german else 'I have not done anything on my own today yet.', waits, nxt if not waits else '') if x)
        out = [('Das habe ich heute gemacht:' if german else 'This is what I did today:')] + _bullets([pick(e) for e in rows], 12, german)
        if f['running']:
            out.append(('Gerade arbeite ich an: ' if german else 'Right now I am working on: ') + f['running']['what'])
        if f['failures']:
            out.append(('%s ohne Ergebnis.' if german else '%s without a result.') % _n(len(f['failures']), 'Versuch blieb' if german else 'try stayed', 'Versuche blieben' if german else 'tries stayed'))
        return '\n'.join(out)
    if question == 'projects':
        out = []
        for p in f['projects']['open']:
            out.append(('Mein Projekt: %s. %d von %d Schritten sind erledigt.' if german else 'My project: %s. %d of %d steps are done.') % (p['title'], p['done'], p['steps']) + (((' Als Nächstes: ' if german else ' Next: ') + p['next']) if p['next'] else ''))
        done = f['projects']['finished']
        if done:
            out.append(('Schon abgeschlossen: ' if german else 'Already finished: ') + '; '.join(p['title'] for p in done[:5]) + ('.' if len(done) <= 5 else (' und %d weitere.' if german else ' and %d more.') % (len(done) - 5)))
        if not out:
            out.append('Ich habe gerade kein eigenes Projekt.' if german else 'I have no project of my own right now.')
            out.append(waits or ('Wenn sonst nichts offen ist, plane ich mir selbst eines.' if german else 'When nothing else is open, I plan one myself.'))
        elif waits and f['projects']['open']:
            out.append(waits)
        return '\n'.join(out)
    if question == 'goals':
        if not f['goals']['count']:
            return ('Ich habe gerade keine offenen Lernziele. Du kannst mir unter „Lernziele“ welche geben' if german else 'I have no open learning goals right now. You can give me some under "Learning goals"') + (
                '. ' + waits if waits else ', oder ich suche mir selbst ein Thema.' if german else ', or I choose a topic myself.')
        return '\n'.join([('Meine offenen Lernziele (%d):' if german else 'My open learning goals (%d):') % f['goals']['count']] + _bullets(f['goals']['open'], 10, german) + ([waits] if waits else []))
    if question == 'working':
        if f['running']:
            kind = KINDS[f['running']['kind']][1 if german else 0]
            return ('Gerade arbeite ich daran: %s „%s“ (seit %s).' if german else 'Right now I am working on this: %s "%s" (since %s).') % (kind if german else kind[0].lower() + kind[1:], f['running']['what'], time.strftime('%H:%M', time.localtime(f['running']['t'])))
        last = next(iter(sorted(f['studies'] + f['checks'] + f['programs'] + f['other'], key=lambda e: -e['t'])), None)
        out = ['Gerade spreche ich mit dir und arbeite an nichts anderem.' if german else 'Right now I am talking with you and working on nothing else.']
        if last:
            out.append(('Zuletzt: ' if german else 'Last: ') + pick(last) + '.')
        for p in f['projects']['open'][:1]:
            out.append(('Mein laufendes Projekt ist „%s“ (%d von %d Schritten).' if german else 'My running project is "%s" (%d of %d steps).') % (p['title'], p['done'], p['steps']))
        out.append(waits or nxt)
        return ' '.join(x for x in out if x)
    if question == 'missing':
        return '\n'.join((still_open(f, german) or ['Im Moment ist bei mir nichts offen.' if german else 'Nothing is open for me right now.']) + ([waits] if waits else []))
    raise ValueError('Unknown question.')
