"""Update 76: her own drive.

With self-study on, Gen does not wait for the owner: she plans small projects of her own (a subject split into
a few questions), works through them as learning goals, writes the result from her own step reports, writes down
ideas for her own improvement, and puts a daily report together.

What this module never does: it opens no network connection, gives her no permission and changes no rule. A project
step is an ordinary learning goal and passes the same public-search check as every goal. An idea is a note for the
people who build her; nothing is changed by it. Everything she writes here is checked before it is kept.
"""
import re
import time

import native_diary as diary
import native_research as research
import native_self as selfpage

PROJECT_HEAD = 'Project of her own (planned by her; every step is a public web search)'
RESULT_HEAD = 'Project result (written by the local model from her own step reports; not independently verified)'
IDEA_HEAD = 'Idea for her own improvement (written by her; a suggestion for the owner, it changes nothing by itself)'
DAILY_HEAD = 'Daily report (put together by the app from her own log)'
STEPS_MIN, STEPS_MAX = 2, 5
IDEAS_MAX = 60
DAILIES_MAX = 30
RESULT_TRIES = 3
SWITCHES = {'projects': 'drive_projects_on', 'ideas': 'drive_ideas_on'}


def on(core, name):
    return core.setting(SWITCHES[name], '1') == '1'


def switch(core, name, value):
    if type(value) is not bool or name not in SWITCHES:
        raise ValueError('Choose on or off.')
    core.put_setting(SWITCHES[name], '1' if value else '0')


def _today():
    return time.strftime('%Y-%m-%d')


def _notes(core, head):
    out = []
    with core.db() as c:
        for ident, body, created in c.execute('SELECT id,body,created FROM notes ORDER BY id DESC LIMIT 4000'):
            if isinstance(body, str) and body.startswith(head + '\n'):
                out.append((ident, body))
    return out


# ---- projects ----------------------------------------------------------------------------------------------------

def _project(ident, body):
    title = ''; state = 'open'; steps = []; result = 0
    for line in body.split('\n')[1:]:
        if line.startswith('Project: '):
            title = line[9:].strip()
        elif line.startswith('State: '):
            state = 'done' if line[7:].strip() == 'done' else 'open'
        elif line.startswith('Result: ') and line[8:].strip().isdigit():
            result = int(line[8:].strip())
        elif line.startswith('Step: '):
            num, _, question = line[6:].partition('|')
            if num.strip().isdigit() and question.strip():
                steps.append({'goal_id': int(num), 'question': question.strip()[:200]})
    if not title or not steps:
        return None
    return {'id': ident, 'title': title[:160], 'state': state, 'steps': steps[:STEPS_MAX], 'result': result}


def project_list(core, limit=20):
    out = []
    for ident, body in _notes(core, PROJECT_HEAD):
        p = _project(ident, body)
        if p:
            out.append(p)
        if len(out) >= limit:
            break
    return out


def project_open(core):
    for p in project_list(core, 50):
        if p['state'] == 'open':
            return p
    return None


def project_steps(core, project):
    """Each step with what became of it: open, running, report (with the report's number) or nothing."""
    goals = {g['id']: g['state'] for g in research.goal_list(core)}
    reports = {}
    for r in research.report_list(core, 200):
        reports.setdefault(r['task'].casefold(), r['id'])       # the newest report on a question
    log = {}
    for e in research.study_state(core)['log']:
        if e['k'] == 'goal':
            log[e['id']] = e
    out = []
    for s in project['steps']:
        report = reports.get(s['question'].casefold())
        e = log.get(s['goal_id'])
        if report:
            state = 'report'
        elif e and e['r'] == 'started' and time.time() - e['t'] < 1800:
            state = 'running'
        else:
            state = 'open' if goals.get(s['goal_id']) == 'open' else 'nothing'      # Update 78: an interrupted step stays open and is tried again
        out.append({'goal_id': s['goal_id'], 'question': s['question'], 'state': state, 'report': report or 0})
    return out


def project_due(core, self_study_on, left):
    """One new project a day, only with self-study on, the switch on, enough searches left and no project running."""
    if not (self_study_on and on(core, 'projects') and left >= STEPS_MIN):
        return False
    if project_open(core):
        return False
    return core.setting('drive_project_day', '') != _today()


def project_prompt(core, subjects, goals, language='en'):
    studied = '\n'.join('- ' + ' '.join(str(s).split())[:160] for s in subjects[:10]) or '- (nothing yet)'
    have = '\n'.join('- ' + ' '.join(str(g).split())[:160] for g in goals[:10]) or '- (none)'
    done = '\n'.join('- ' + p['title'] for p in project_list(core, 8)) or '- (none)'
    me = selfpage.context(core, 400)
    return ('You may plan a small project of your own: one bigger subject you want to understand well, split into questions you look up yourself on the public web.\n'
            + ('About you: ' + me + '\n' if me else '') +
            'Subjects you already studied:\n' + studied + '\nLearning goals you already have:\n' + have + '\nProjects you already did:\n' + done + '\n'
            'Write in ' + ('German' if language == 'de' else 'English') + '. First line: the subject, 8 to 100 characters. '
            'Then 3 to 5 lines, each ONE question of 8 to 150 characters that public pages can answer. The questions build on each other: the basics first, then how it works in detail, then a comparison or an open problem. '
            'The subject must be new and about public knowledge (science, technology, history, language, how things work). Nothing about a private person, nothing about the person you talk with. Write only these lines.')


def project_parse(raw):
    """(title, [questions]) from the model's lines, or ('', [])."""
    if not isinstance(raw, str):
        return '', []
    lines = []
    for line in raw[:4000].split('\n'):
        t = selfpage.topic_text(line)
        if t and t.casefold() not in [x.casefold() for x in lines]:
            lines.append(t)
    if len(lines) < 1 + STEPS_MIN:
        return '', []
    title = re.sub(r'^(?:subject|thema|project|projekt)\s*[:：]\s*', '', lines[0], flags=re.I).rstrip(':').strip()[:100]
    if len(title) < 8:
        return '', []
    return title, lines[1:1 + STEPS_MAX]


def project_start(core, raw):
    """Keeps the plan: every question becomes a learning goal. None when the plan is not usable. One try a day."""
    core.put_setting('drive_project_day', _today())
    if project_open(core):
        return None
    title, questions = project_parse(raw)
    if not title:
        return None
    steps = []
    for q in questions:
        kept = research.goal_save(core, [q], research.GOALS_OWNER)
        if kept:
            text = next((g['goal'] for g in research.goal_list(core) if g['id'] == kept[0]), q)
            steps.append((kept[0], text))
    if len(steps) < STEPS_MIN:
        for ident, _ in steps:
            try:
                core.edit_note(ident, '', delete=True)
            except ValueError:
                pass
        return None
    note = core.save_memory_text(PROJECT_HEAD + '\nProject: ' + title + '\nState: open\n' + '\n'.join('Step: %d|%s' % s for s in steps), origin='native_drive')
    return {'id': note, 'title': title, 'steps': [s[1] for s in steps]}


def result_due(core):
    """The open project when none of its steps is still waiting or running, else None."""
    p = project_open(core)
    if not p:
        return None
    steps = project_steps(core, p)
    if any(s['state'] in ('open', 'running') for s in steps):
        return None
    p['progress'] = steps
    return p


def result_prompt(core, project, language='en'):
    """The prompt for the project's result, written only from her own step reports. None when no step has a report."""
    reports = []
    for n, s in enumerate(project.get('progress') or project_steps(core, project), 1):
        if not s['report']:
            continue
        try:
            reports.append({'n': n, 'step': s['question'], 'text': research.report_text(core, s['report'])['text']})
        except ValueError:
            continue
    if not reports:
        return None
    return research.job_result_prompt(project['title'], reports, language)


def result_tries(core, project):
    """Counts the tries to write this project's result; after a few the project closes without a summary."""
    ident, _, n = core.setting('drive_result_tries', '').partition(':')
    count = int(n) + 1 if ident == str(project['id']) and n.isdigit() else 1
    core.put_setting('drive_result_tries', str(project['id']) + ':' + str(count))
    return count


def _text(raw, least, most):
    if not isinstance(raw, str):
        return ''
    t = raw.replace('\r', '').strip()
    t = re.sub(r'\n{3,}', '\n\n', t)
    if len(t) > most:
        t = t[:most].rsplit('\n', 1)[0] if '\n' in t[most // 2:most] else t[:most]
    return t if len(t) >= least else ''


def project_finish(core, project, raw, german=False):
    steps = project.get('progress') or project_steps(core, project)
    found = [s for s in steps if s['report']]
    text = _text(raw, 40, 6000)
    if not text:
        if found:
            text = ('Ich konnte diesmal keine Zusammenfassung schreiben. Die Berichte der Schritte stehen unter „Meine Berichte“.' if german
                    else 'I could not write a summary this time. The step reports are under "My reports".')
        else:
            text = ('Zu keinem Schritt fand ich eine lesbare Seite. Das Projekt ist ohne Ergebnis beendet.' if german
                    else 'No step found a page I could read. The project is closed without a result.')
    body = RESULT_HEAD + '\nProject: ' + project['title'] + '\nSteps with a report: %d of %d' % (len(found), len(steps)) + '\n\n' + text
    result = core.save_memory_text(body, origin='native_drive')
    note = core.note_detail(project['id'])['text']
    lines = [('State: done' if l.startswith('State: ') else l) for l in note.split('\n') if not l.startswith('Result: ')]
    core.edit_note(project['id'], '\n'.join(lines + ['Result: %d' % result]))
    core.put_setting('drive_result_tries', '')
    return {'id': result, 'title': project['title'], 'text': text, 'found': len(found), 'steps': len(steps)}


def project_stop(core, ident):
    """The owner ends a project. Its open steps stay ordinary learning goals unless he deletes them too."""
    for p in project_list(core, 50):
        if p['id'] == ident and p['state'] == 'open':
            for s in project_steps(core, p):
                if s['state'] == 'open':
                    try:
                        core.edit_note(s['goal_id'], '', delete=True)
                    except ValueError:
                        pass
            core.edit_note(ident, '', delete=True)
            return True
    raise ValueError('Unknown project.')


# ---- ideas -------------------------------------------------------------------------------------------------------

def observations(core):
    since = time.time() - 7 * 86400
    recent = [e['result'] for e in diary.entries(core, since, diary.STUDIES, 5000)]        # Update 78: from her diary, so seven busy days are really seven days
    return {'studies': len(recent), 'reports': recent.count('report'), 'nothing': recent.count('nothing'), 'confirmed': recent.count('confirmed'),
            'disagree': recent.count('disagree'), 'notfound': recent.count('notfound'), 'unfinished': recent.count('started') + recent.count('stopped')}


def idea_list(core, limit=IDEAS_MAX):
    out = []
    for ident, body in _notes(core, IDEA_HEAD):
        text = body.split('\n', 1)[1].strip() if '\n' in body else ''
        if text:
            out.append({'id': ident, 'text': text[:500]})
        if len(out) >= limit:
            break
    return out


def idea_due(core, self_study_on):
    """One idea a day at most, and only after she really worked in the last day."""
    if not (self_study_on and on(core, 'ideas')) or core.setting('drive_idea_day', '') == _today():
        return False
    since = time.time() - 86400
    return any(e['t'] >= since and e['r'] != 'started' for e in research.study_state(core)['log'])


def idea_prompt(core, language='en'):
    o = observations(core)
    have = '\n'.join('- ' + i['text'][:200] for i in idea_list(core, 8)) or '- (none)'
    return ('You look back at your own work of the last seven days. These numbers come from your log:\n'
            '- searches of your own: %d\n- ended with a report: %d\n- found no page you could read: %d\n'
            '- key facts confirmed by a second source: %d, contradicted: %d, no second source found: %d\n- started but not finished: %d\n'
            % (o['studies'], o['reports'], o['nothing'], o['confirmed'], o['disagree'], o['notfound'], o['unfinished'])
            + 'Ideas you already wrote down:\n' + have + '\n'
            'Name ONE concrete improvement that would make your work better: a skill or tool you lack, or a better way to search, read, check or remember. '
            'Write 1 to 3 plain sentences in ' + ('German' if language == 'de' else 'English') + '. It must be new and specific. '
            'It is a suggestion for the people who build you; you do not change yourself. Nothing about what you are allowed to do, nothing about secrets. Write only the idea.')


def idea_text(raw):
    """One idea as it may be kept, or ''."""
    if not isinstance(raw, str):
        return ''
    t = re.sub(r'[*_#`>]+', '', raw)
    t = re.sub(r'(?m)^\s*(?:[-•]|\d+[.)])\s+', '', t)
    t = ' '.join(t.split())
    t = re.sub(r'^(?:idea|idee)\s*[:：]\s*', '', t, flags=re.I)
    if len(t) > 500:
        cut = t[:500]
        end = max(cut.rfind('. '), cut.rfind('! '), cut.rfind('? '))
        t = cut[:end + 1] if end >= 30 else cut
    if len(t) < 30 or selfpage._FORBIDDEN.search(t) or selfpage._OWNER.search(t):
        return ''
    return t


def idea_keep(core, raw):
    core.put_setting('drive_idea_day', _today())
    text = idea_text(raw)
    if not text:
        return None
    keys = {k.casefold() for k in research.key_words(text)}
    have = idea_list(core)
    for i in have:
        other = {k.casefold() for k in research.key_words(i['text'])}
        if keys and len(keys & other) >= 0.7 * len(keys):
            return None                                           # she had this idea already
    for old in have[IDEAS_MAX - 1:]:
        try:
            core.edit_note(old['id'], '', delete=True)
        except ValueError:
            pass
    return {'id': core.save_memory_text(IDEA_HEAD + '\n' + text, origin='native_drive'), 'text': text}


def idea_delete(core, ident):
    if type(ident) is not int or ident not in [i['id'] for i in idea_list(core)]:
        raise ValueError('Unknown idea.')
    core.edit_note(ident, '', delete=True)


# ---- daily report ------------------------------------------------------------------------------------------------

def daily_list(core, limit=DAILIES_MAX):
    out = []
    for ident, body in _notes(core, DAILY_HEAD):
        lines = body.split('\n')
        out.append({'id': ident, 'day': lines[1][:40] if len(lines) > 1 else '', 'text': '\n'.join(lines[1:]).strip()})
        if len(out) >= limit:
            break
    return out


def daily_write(core, german=False):
    """Once a day: what she did by herself since the last report, what she works on, what comes next.
    Put together from her log and her notes; no model writes it, so nothing in it is invented. None when it was written today or there is nothing to tell."""
    today = _today()
    if core.setting('drive_daily_day', '') == today:
        return None
    core.put_setting('drive_daily_day', today)
    try:
        last = int(core.setting('drive_daily_last', '0') or 0)
    except ValueError:
        last = 0
    now = int(time.time())
    since = max(last, now - 48 * 3600)
    core.put_setting('drive_daily_last', str(now))
    d = research.diary(core, german)
    stamp = time.strftime('%Y-%m-%d %H:%M', time.localtime(since))
    did = diary.lines(core, german, since)                    # Update 78: everything she did, not only the last forty searches
    project = project_open(core)
    finished = [p for p in project_list(core, 5) if p['state'] == 'done']
    ideas = idea_list(core, 1)
    if not did and not project:
        return None
    out = [('Tagesbericht · ' if german else 'Daily report · ') + today, '']
    out.append(('Das habe ich seit ' if german else 'What I did by myself since ') + stamp + (' selbst gemacht:' if german else ':'))
    out += ['• ' + l for l in reversed(did)] or [('• Nichts. Es war nichts offen, oder ich durfte gerade nicht arbeiten.' if german else '• Nothing. Nothing was open, or I was not allowed to work right then.')]
    out.append('')
    if project:
        steps = project_steps(core, project)
        out.append(('Mein Projekt: ' if german else 'My project: ') + project['title'] + ' — ' + str(sum(1 for s in steps if s['state'] in ('report', 'nothing'))) + (' von ' if german else ' of ') + str(len(steps)) + (' Schritten erledigt.' if german else ' steps done.'))
    elif finished:
        out.append(('Zuletzt beendetes Projekt: ' if german else 'Last finished project: ') + finished[0]['title'])
    out.append(('Offene Lernziele: ' if german else 'Open learning goals: ') + str(sum(1 for g in research.goal_list(core) if g['state'] == 'open'))
               + (' · Merksätze: ' if german else ' · key facts: ') + str(d['facts']) + ' (' + str(d['confirmed']) + (' bestätigt, ' if german else ' confirmed, ') + str(d['disputed']) + (' umstritten)' if german else ' disputed)'))
    if ideas and core.setting('drive_idea_day', '') >= time.strftime('%Y-%m-%d', time.localtime(since)):
        out.append(('Meine neueste Idee für mich: ' if german else 'My newest idea for myself: ') + ideas[0]['text'])
    out.append(d['next'])
    out.append(('Eigene Suchen heute: ' if german else 'Searches of my own today: ') + str(d['left']) + (' von ' if german else ' of ') + str(d['per_day']) + (' übrig.' if german else ' left.'))
    text = '\n'.join(out)
    ident = core.save_memory_text(DAILY_HEAD + '\n' + text, origin='native_drive')
    for old in daily_list(core, 400)[DAILIES_MAX:]:
        try:
            core.edit_note(old['id'], '', delete=True)
        except ValueError:
            pass
    return {'id': ident, 'text': text, 'count': sum(1 for e in research.study_state(core)['log'] if e['t'] >= since), 'lines': len(did)}


# ---- what comes next ---------------------------------------------------------------------------------------------

def next_step(core, self_study_on, left, nothing_open, page_due):
    """The next thing she does without a web search of the usual kind: '' or one of
    project_result, project_plan, own_topic, idea, self_page."""
    if not self_study_on:
        return ''
    if result_due(core):
        return 'project_result'
    if nothing_open and left > 0:
        if project_due(core, True, left):
            return 'project_plan'
        if selfpage.topic_due(core, True, left):
            return 'own_topic'
    if idea_due(core, True):
        return 'idea'
    if page_due:
        return 'self_page'
    return ''


def status(core, self_study_on, left, per_day):
    project = project_open(core)
    if project:
        project['progress'] = project_steps(core, project)
    return {'on': bool(self_study_on), 'left': left, 'per_day': per_day, 'projects_on': on(core, 'projects'), 'ideas_on': on(core, 'ideas'),
            'topics_on': selfpage.topics_enabled(core), 'topics_today': selfpage.topics_today(core), 'topics_per_day': selfpage.TOPICS_PER_DAY,
            'project': project, 'finished': [{'id': p['id'], 'title': p['title'], 'result': p['result']} for p in project_list(core, 20) if p['state'] == 'done'],
            'ideas': idea_list(core), 'dailies': [{'id': x['id'], 'day': x['day']} for x in daily_list(core)]}


def note_text(core, ident):
    """A project result or a daily report, for the owner to read."""
    if type(ident) is not int:
        raise ValueError('Unknown note.')
    try:
        text = core.note_detail(ident)['text']
    except ValueError:
        raise ValueError('Unknown note.')
    for head in (RESULT_HEAD, DAILY_HEAD):
        if text.startswith(head + '\n'):
            return text.split('\n', 1)[1].strip()
    raise ValueError('Unknown note.')
