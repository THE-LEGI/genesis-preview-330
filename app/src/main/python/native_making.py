"""Update 78: programs and apps she makes, in front of the owner or by herself in the background, with the same careful steps (native_maker).

  the window     the owner asks and watches (command "make"); every step is saved, so nothing is lost when Gen is closed in the middle
  a wish         what could not be finished in the window, or what the owner gave her for later; she works on it when she is by herself
  a second look  after a program is saved she writes the same one again in another way, without looking at the first; when the two
                 disagree she finds out which is right, and asks the owner when only the owner can know

What is saved was run and passed its tests. Whether it is what the owner meant, only the owner can say, and she says so.
"""
import base64
import json
import re
import time

import native_claims as claims
import native_diary as diary
import native_langs as langs
import native_maker as maker
import native_mind as mind
import native_record as record
import native_shelf as shelf
import native_work as work
import native_workshop as workshop

SETTING = 'making78'
STALE = 1500                      # seconds without a step: the window is gone, her own work takes over (one step may take 20 minutes)
WISHES_MAX = 60
WINDOW = 'window'                 # marks results the owner watched, so that her daily report tells only what she did by herself
RESTS = (3 * 3600, 12 * 3600, 48 * 3600)


def recipe(core, kind):
    """How she works right now: the way of the app, with what her own development has proven to be better."""
    import native_growth as growth
    return growth.recipe(core, kind)


def _load(core):
    raw = core.setting(SETTING, '')
    try:
        s = json.loads(core.unpack_text(base64.b64decode(raw, validate=True))) if raw else {}
    except Exception:
        s = {}
    return s if isinstance(s, dict) and isinstance(s.get('v'), dict) else {}


def _store(core, s):
    core.put_setting(SETTING, base64.b64encode(core.seal_text(json.dumps(s, ensure_ascii=False))).decode('ascii') if s else '')


def _proven(core, request, lang):
    """What her shelf holds for a task: a program that can be used as it is, one to look at, and the number of the first.
    In another language the name of the language is no part of the task, and a program in any language is worth looking at: its way and its tests are proven."""
    task = request if lang == 'js' else langs.plain(request); near = shelf.find(core, task, lang); row = near['row'] if near else None
    if near and near['same']:
        return row['spec'], None, row['id']
    known = {'task': row['task'], 'code': row['spec']['code']} if near else None
    if lang != 'js':
        if known:
            known['lang'] = lang
        other = shelf.find(core, task, '')
        if other and (not near or other['score'] > near['score']):
            known = _like(other['row']['spec'], other['row']['task'], other['row']['lang'], other['same'])
    return None, known, 0


def guide(core, request, lang):
    """A proven program to look at for a task in another language, for the window that asks for each prompt on its own."""
    ready, known, _ = _proven(core, request, lang)
    return {'task': langs.plain(request)[:300], 'code': ready['code'], 'lang': lang} if ready else known


def _like(spec, task, lang, same):
    """A program in another language as the thing to look at."""
    return {'task': task, 'code': spec['code'], 'lang': langs.checked(lang), 'same': bool(same), 'tests': [{'input': t['input'], 'expect': t['expect']} for t in spec.get('tests', []) if isinstance(t, dict) and 'input' in t and 'expect' in t][:8]}


def translation(request, base, wish):
    """"The same in Python": a new program in the other language, and the old one with its proven tests shows what it has to do. None for every other wish."""
    move = langs.moved(wish, base)
    if not move:
        return None
    task = langs.plain(request); like = _like(base, task, base.get('lang'), move[1])
    return {'lang': move[0], 'same': move[1], 'request': task if move[1] else (task + '\n' + langs.plain(wish))[:4000], 'tests': like['tests'] if move[1] else [], 'known': like}


# ---- in the window --------------------------------------------------------------------------------------------------

def start(core, kind, request, examples='', language='en', spec=None, html='', wish='', seed=None, now=None, lang=''):
    """A new job in front of the owner. spec/html with wish: change something she made before.
    lang: the language of the program; without it the one the request names, otherwise JavaScript."""
    now = int(now if now is not None else time.time()); given = workshop.readable(examples) if kind == 'program' else []
    base = None; lang = 'js' if kind != 'program' else langs.checked(lang) if lang else langs.wanted(request)
    if wish:
        base = spec if kind == 'program' else {'html': html}
        if not isinstance(base, dict) or not (base.get('code') if kind == 'program' else base.get('html')):
            raise ValueError('There is nothing to change.')
    way = translation(request, base, wish) if wish and kind == 'program' else None; ident = 0
    if way:
        v = maker.begin(kind, way['request'], way['tests'] or given, language, recipe(core, kind), known=way['known'], seed=seed or now % 100000, lang=way['lang'])
        v['moved'] = way['same']
    else:
        ready, known, ident = _proven(core, request, lang) if kind == 'program' and not wish else (None, None, 0)
        v = maker.begin(kind, request, given, language, recipe(core, kind), base, wish, seed=seed or now % 100000, ready=ready, known=known, lang=lang)
    s = {'v': v, 't': now, 'since': now, 'n': 0, 'shelf': ident, 'ms': 0, 'tokens': 0}
    out = _out(s, language); _store(core, s)
    return out


def _out(s, language):
    v = s['v']; step = maker.step(v); k = 1 if language == 'de' else 0
    if step is None:
        return _done(s, language)
    s['n'] += 1
    lang = v.get('lang', 'js')                                 # pack: the language that has to be on the phone for this job
    if step['op'] == 'ask':
        step = {**step, 'system': work.SYSTEM}                 # the same words as when she practises, so what she learned there counts here
    return {**step, 'id': s['n'], 'line': step['line'][k], 'round': max(1, v['n'] + (1 if step['op'] == 'ask' and v['stage'] == 'write' else 0)), 'pack': '' if lang == 'js' else lang, 'log': maker.report(v, language == 'de')}


def _instead(v, german):
    return langs.instead(v['request'], german) if v['kind'] == 'program' and v.get('lang', 'js') == 'js' and not v['wish'] else ''


def _done(s, language):
    o = maker.outcome(s['v']); german = language == 'de'
    note = _instead(s['v'], german)
    out = {'op': 'done', 'end': o['end'], 'rounds': o['rounds'], 'shelf': o['shelf'], 'log': (note + '\n' if note else '') + maker.report(s['v'], german), 'title': o.get('title', ''), 'corrected': o['corrected'], 'fixed': len(s['v']['fixed'])}
    if 'spec' in o:
        out['spec'] = o['spec']
    if 'html' in o:
        out['html'] = o['html']
    if o.get('doubts'):
        out['doubts'] = o['doubts']
    return out


def took(core, data, language='en', now=None):
    """What came out of the last step in the window. Returns the next one or the end."""
    s = _load(core); now = int(now if now is not None else time.time())
    if not s:
        raise ValueError('There is no job open.')
    if data.get('id') == s['n'] and maker.step(s['v']) is not None:
        for key, name in (('ms', 'millis'), ('tokens', 'tokens')):
            x = data.get(name); s[key] += int(x) if isinstance(x, (int, float)) and not isinstance(x, bool) and 0 <= x < 86400000 else 0
        maker.take(s['v'], data)
    s['t'] = now
    out = _out(s, language); _store(core, s)
    return out


def kept(core, item='', model='', now=None):
    """The app stored the result. It joins her shelf and her record, and she looks at it a second time when she is by herself: {'title', 'again'}."""
    s = _load(core); now = int(now if now is not None else time.time())
    if not s or not s['v']['end']:
        return {'title': '', 'again': False}
    v = s['v']; o = maker.outcome(v); _store(core, {})
    if o['end'] == 'fails':                                    # "save anyway": hers, but not proven
        return {'title': '', 'again': False}
    _shelved(core, v, o, s.get('shelf', 0), now)
    w = work.Work(core, now, model=model); again = False
    w.s['wishes'] = [x for x in w.s['wishes'] if not (x['src'] == 'owner' and x['kind'] == v['kind'] and x['request'] == v['request'] and not v['wish'] and not x.get('title'))]     # what she still wanted to try by herself is done now
    if o.get('doubts'):                                        # it opens, but nobody can say yet whether it is right: no point for her, none against her
        diary.add(core, v['kind'], o['title'], 'opens', now=now, rounds=o['rounds'])
    elif not o['shelf']:
        _counted(w, v['kind'], True, o['title'], s['ms'], s['tokens'], o['rounds'], ('"' + o['title'] + '" works', '„' + o['title'] + '“ läuft'))
        again = _look_again(w, v, o, item)
    w.save()
    return {'title': o['title'], 'again': again}


def _shelved(core, v, o, ident, now):
    if o['shelf']:
        shelf.used(core, ident, True)
    elif v['kind'] == 'program':
        lang = v.get('lang', 'js'); task = (v['request'] + ' ' + v['wish']).strip() if v['wish'] else v['request']
        shelf.keep(core, task if lang == 'js' else langs.plain(task), o['spec'], 'owner' if v['fixed'] or v['wish'] else 'her', lang, now)


def _counted(w, kind, ok, text, ms, tokens, rounds, words):
    """A result in the window goes into her record and her diary, and moves her like one of her own work."""
    known = record.standing(w.core, kind, model=w.model); p = known['p'] if known['n'] >= 5 else 0.6
    record.note(w.core, kind, ok, 'test', WINDOW, w.model, ms=ms, tokens=tokens, done=True, text=text[:120], now=w.now)
    mind.finished(w.core, w.m, kind, ok, p, ms, words, w.now)
    diary.add(w.core, kind, text, 'works' if ok else 'fails', now=w.now, rounds=rounds)


def _look_again(w, v, o, item=''):
    """One program is one opinion. She writes it a second time when she is by herself. True when she will."""
    if v['kind'] == 'program' and o['alone'] and not o['shelf'] and not v['wish']:
        w.s['wishes'].append({'id': _next(w), 'kind': 'program', 'request': v['request'], 'fixed': v['fixed'], 't': w.now, 'tries': 0, 'rest': 0, 'src': 'check', 'base': o['spec'], 'item': str(item)[:80], 'title': o['title'], **({'lang': o['spec']['lang']} if o['spec'].get('lang') else {})})
        _trim(w); return True
    return False


def failed(core, model='', now=None):
    """The window ends without a usable result. She keeps the task and goes on by herself. Returns the id of the wish, or ''."""
    s = _load(core); now = int(now if now is not None else time.time()); _store(core, {})
    if not s:
        return ''
    return _handed_over(work.Work(core, now, model=model), s)


def _handed_over(w, s):
    """What the window did not finish becomes a wish: with everything that is already there, or from the beginning when it did not work."""
    v = s['v']; name = work._short(v['wish'] or v['request'], 80)
    if v['end'] == 'fails':
        _counted(w, v['kind'], False, name, s['ms'], s['tokens'], maker.outcome(v)['rounds'], ('"' + name + '" does not work yet', '„' + name + '“ läuft noch nicht'))
        if v['wish']:                                          # a change that failed needs the owner: only they see what they meant
            w.save(); return ''
        return _wish(w, v['kind'], v['request'], v['fixed'], 'owner', None, 1, RESTS[0] // 6, lang=v.get('lang', 'js'))
    return _wish(w, v['kind'], v['request'], v['fixed'], 'owner', v, title=v['wish'], lang=v.get('lang', 'js'))


def forget(core):
    """The owner pressed Cancel."""
    _store(core, {})


def open_job(core, language='en'):
    """What the window was working on when it was left, for "go on where we stopped"."""
    s = _load(core)
    return {'kind': s['v']['kind'], 'request': s['v']['wish'] or s['v']['request'], 'rounds': s['v']['n'], 'ended': bool(s['v']['end'])} if s else {}


def go_on(core, language='en', now=None):
    s = _load(core)
    if not s:
        raise ValueError('There is no job open.')
    s['t'] = int(now if now is not None else time.time())
    out = _out(s, language); _store(core, s)
    return out


# ---- wishes ---------------------------------------------------------------------------------------------------------

def _next(w):
    w.s['n'] += 1
    return 'w%d' % w.s['n']


def _trim(w):
    x = w.s['wishes']
    while len(x) > WISHES_MAX:
        x.remove(next((i for i in x if i['src'] == 'check'), x[0]))


def _wish(w, kind, request, fixed, src, v=None, tries=0, rest=0, title='', lang='js'):
    for x in w.s['wishes']:
        if x['kind'] == kind and x['request'] == request and x['src'] == src and x.get('lang', 'js') == lang and not title:
            x['fixed'] = (x.get('fixed') or []) + [t for t in fixed if t not in (x.get('fixed') or [])]; x['rest'] = 0; w.save()
            return x['id']
    ident = _next(w)
    w.s['wishes'].append({'id': ident, 'kind': kind, 'request': request, 'fixed': fixed, 't': w.now, 'tries': tries, 'rest': w.now + rest if rest else 0, 'src': src, 'v': v, 'title': title, **({} if lang == 'js' else {'lang': lang})})
    _trim(w); w.save()
    return ident


def wish(core, kind, request, examples='', now=None, lang=''):
    """The owner gives her something to make by herself. lang as in start()."""
    if kind not in ('program', 'app'):
        raise ValueError('Unknown creation.')
    request = workshop._request(request)
    return _wish(work.Work(core, now), kind, request, workshop.readable(examples) if kind == 'program' else [], 'owner', lang='js' if kind != 'program' else langs.checked(lang) if lang else langs.wanted(request))


def left(core, now=None, model=''):
    """Gen was opened again: whatever the window was working on when the app ended, she goes on with it by herself. Returns what it is, or ''."""
    s = _load(core)
    if not s:
        return ''
    _store(core, {}); v = s['v']
    return work._short(v['wish'] or v['request'], 120) if _handed_over(work.Work(core, now, model=model), s) else ''


def _left_over(w):
    s = _load(w.core)
    if s and s['t'] < w.now - STALE:
        _store(w.core, {}); _handed_over(w, s)


def offers(w):
    """What there is to make, as thoughts for her attention."""
    _left_over(w)
    if not (w.able('ask') and w.able('run')):
        return []
    out = []; busy = {j['key'] for j in w.s['parked']}
    for x in w.s['wishes']:
        key = 'make:' + x['id']
        if x.get('rest', 0) > w.now or key in busy or x.get('asked') or not _speaks(w, x):
            continue
        name = work._short(x.get('title') or x['request'], 80); hours = max(0.0, (w.now - x['t']) / 3600.0)
        if x['src'] == 'check':
            t = {'en': 'write "' + name + '" a second time in another way and compare', 'de': '„' + name + '“ ein zweites Mal auf andere Art schreiben und vergleichen', 'be': ('two programs that agree are worth more than one', 'zwei Programme, die übereinstimmen, sind mehr wert als eins'),
                 'urgency': 0.3, 'relevance': 0.75, 'drive': 'certainty', 'novelty': 0.4, 'cost': 0.4}
        elif x['kind'] == 'app':
            t = {'en': 'build the app "' + name + '"', 'de': 'die App „' + name + '“ bauen', 'be': ('you asked for it', 'du hast darum gebeten'), 'urgency': min(1.0, 0.65 + hours / 48), 'relevance': 1.0, 'drive': 'finishing', 'novelty': 0.6, 'cost': 0.6}
        else:
            t = {'en': 'write the program "' + name + '"', 'de': 'das Programm „' + name + '“ schreiben', 'be': ('you asked for it', 'du hast darum gebeten'), 'urgency': min(1.0, 0.65 + hours / 48), 'relevance': 1.0, 'drive': 'finishing', 'novelty': 0.6, 'cost': 0.4}
        out.append({'key': key, **t, 'data': {'kind': 'make', 'stage': 'go', 'd': {'wish': x['id'], 'src': x['src'], 'kind': x['kind']}}})
        if len(out) >= 6:
            break
    return out


def _speaks(w, x):
    """Can this phone run the language of a wish? A large pack is the owner's decision; she says once what is missing and goes on by herself when it is there."""
    lang = x.get('lang', 'js')
    if lang == 'js' or w.able('lang:' + lang):
        return True
    if x['src'] == 'owner':
        name = langs.shown(lang)
        work.tell(w, 'help', w.words('I need ' + name + ' for this', 'Dafür brauche ich ' + name), w.words('You want the program "%s" in %s. This language is not on your phone yet. Please load it under Settings → Plugins → Programming languages. After that I go on by myself.', 'Du möchtest das Programm „%s“ in %s. Diese Sprache ist noch nicht auf deinem Handy. Lade sie bitte unter Einstellungen → Plugins → Programmiersprachen. Danach mache ich von selbst weiter.')
                  % (work._short(x.get('title') or x['request'], 60), name), w.words('You asked me for it.', 'Du hast mich darum gebeten.'), key='pack:' + lang)
    return False


def _find(w, ident):
    return next((x for x in w.s['wishes'] if x['id'] == ident), None)


def go(w, j):
    d = j['d']; x = _find(w, d['wish'])
    if x is None:
        w.finish(j, count=False); return None
    v = x.get('v')
    if not isinstance(v, dict):
        lang = x.get('lang', 'js')
        ready, known, ident = _proven(w.core, x['request'], lang) if x['kind'] == 'program' and x['src'] != 'check' and not x.get('tries') else (None, None, 0)
        v = maker.begin(x['kind'], x['request'], x.get('fixed') or [], w.lang, recipe(w.core, x['kind']), x.get('base'), '', x['src'] == 'check', seed=(w.s['n'] * 7 + x.get('tries', 0) * 1000 + 11) % 100000, ready=ready, known=known, lang=lang)
        x['v'] = v; d['shelf'] = ident
    step = maker.step(v)
    if step is None:
        j['stage'] = 'close'
        return close(w, j)
    if step['op'] == 'ask':
        return w.ask(j, step['prompt'], step['tokens'], step['line'], grammar=step['grammar'], temperature=step['temperature'], seed=step['seed'], think=step['think'])
    return w.run(step.get('html', ''), step['inputs'], step['line'], step.get('lang', ''), step.get('code', '')) if step['op'] == 'run' else w.open(step['html'], step['line'])


def went(w, j, r):
    x = _find(w, j['d']['wish'])
    if x is None:
        w.finish(j, count=False); return
    maker.take(x['v'], r)
    if maker.step(x['v']) is None:
        j['stage'] = 'close'


def close(w, j):
    """The job is over: keep it, ask, or try again another day."""
    d = j['d']; x = _find(w, d['wish'])
    if x is None:
        w.finish(j, count=False); return None
    v = x['v']; o = maker.outcome(v); name = work._short(x.get('title') or o.get('title') or x['request'], 70)
    if x['src'] == 'check':
        return _checked(w, j, x, v, o, name)
    if o['end'] == 'works':
        w.s['wishes'].remove(x); _shelved(w.core, v, o, d.get('shelf', 0), w.now); _look_again(w, v, o)
        _save(w, v, o); ready = o['title']
        how = w.words('I took a program I already know and ran it again: every test passed.', 'Ich habe ein Programm genommen, das ich schon kenne, und es erneut laufen lassen: Jeder Test hat bestanden.') if o['shelf'] else \
            w.words('It opens without an error, but I noticed something that I could not put right: ', 'Sie öffnet sich ohne Fehler, aber mir ist etwas aufgefallen, das ich nicht beheben konnte: ') + ' '.join(o['doubts']) if o.get('doubts') else \
            w.words('It opens without an error.', 'Sie öffnet sich ohne Fehler.') if v['kind'] == 'app' else \
            w.words('In every test it gives the same as the old program.', 'In jedem Test liefert es dasselbe wie das alte Programm.') if v.get('moved') else \
            w.words('Your examples and my own tests pass.', 'Deine Beispiele und meine eigenen Tests bestehen.') if v['fixed'] else \
            w.words('My own tests pass. Please try it once with something of yours; only you know whether it is what you meant.', 'Meine eigenen Tests bestehen. Probier es bitte einmal mit etwas von dir; nur du weißt, ob es das ist, was du meintest.')
        note = _instead(v, w.lang == 'de')
        work.tell(w, 'made', w.words('Finished: ', 'Fertig: ') + ready, w.words('You find it under Create, in your creations. ', 'Du findest es unter Erstellen, bei deinen Werken. ') + how + (' ' + note if note else ''), w.words('You asked me for it.', 'Du hast mich darum gebeten.'), key='made:' + x['id'])
        odd = bool(o.get('doubts'))
        w.finish(j, *(('',) if o['shelf'] or odd else (v['kind'], True, 'test')), en='I made "' + ready + '". ' + ('It passed every test.' if v['kind'] == 'program' else 'It opens without an error, but something in it may not work.' if odd else 'It opens without an error.'),
                 de='Ich habe „' + ready + '“ gemacht. ' + ('Jeder Test hat bestanden.' if v['kind'] == 'program' else 'Es öffnet sich ohne Fehler, aber etwas darin geht vielleicht nicht.' if odd else 'Es öffnet sich ohne Fehler.'), strong=True, log=v['kind'], result='opens' if odd else 'works')
        return None
    if o['end'] == 'ask':
        _ask_choice(w, x, v, name)
        w.finish(j, en='Two programs of mine for "' + name + '" disagree, so I asked you.', de='Zwei Programme von mir für „' + name + '“ widersprechen sich, darum habe ich dich gefragt.', count=False)
        return None
    x['v'] = None; x['tries'] = x.get('tries', 0) + 1; x['rest'] = w.now + RESTS[min(x['tries'], len(RESTS)) - 1]
    if v['wish']:                                              # a change that did not work is told, not repeated for ever
        w.s['wishes'].remove(x)
        work.tell(w, 'help', w.words('The change does not work yet', 'Die Änderung klappt noch nicht'), w.words('You wanted: %s\nMy tries did not pass the tests, so I kept the old version as it is. Please tell me in other words what should change.', 'Du wolltest: %s\nMeine Versuche haben die Tests nicht bestanden, darum habe ich die alte Fassung gelassen, wie sie ist. Sag mir bitte mit anderen Worten, was anders werden soll.') % v['wish'][:300], w.words('You asked me for it.', 'Du hast mich darum gebeten.'), key='change:' + x['id'])
    w.finish(j, v['kind'], False, 'test', en='"' + name + '" does not work yet. ' + (('What failed: ' + o['why'] + '. ') if o['why'] else '') + 'I will try again in another way.', de='„' + name + '“ klappt noch nicht. ' + (('Was fehlschlug: ' + o['why'] + '. ') if o['why'] else '') + 'Ich versuche es noch einmal anders.', log=v['kind'], result='fails')
    if v['kind'] == 'program' and x['tries'] in (2, 5, 9) and not v['wish']:
        x['asked'] = work.tell(w, 'help', w.words('Can you help me with "', 'Hilfst du mir bei „') + work._short(x['request'], 60) + w.words('"?', '“?'),
                               w.words('I have tried it %d times and it is not right yet. One example from you helps me most. Please answer like this:\ninput => what should come out', 'Ich habe es %d-mal versucht, und es stimmt noch nicht. Am meisten hilft mir ein Beispiel von dir. Antworte bitte so:\nEingabe => was herauskommen soll') % x['tries'],
                               w.words('I work on this because you asked for it.', 'Ich arbeite daran, weil du darum gebeten hast.'), question=True, key='help:%s:%d' % (x['id'], x['tries']), do={'do': 'example', 'id': x['id']}) or ''
        x['asked_t'] = w.now
    return None


def _ask_choice(w, x, v, name):
    q = v['pair']; show = lambda t: workshop._show(t) if t else w.words('(empty)', '(leer)')
    x['asked'] = work.tell(w, 'choice', w.words('What do you want for "', 'Was möchtest du bei „') + name + w.words('"?', '“?'),
                           w.words('Two programs of mine give different results. What should come out for this input?\n\nInput: %s\n1: %s\n2: %s\n\nAnswer 1 or 2, or write what is right.', 'Zwei Programme von mir liefern Verschiedenes. Was soll bei dieser Eingabe herauskommen?\n\nEingabe: %s\n1: %s\n2: %s\n\nAntworte 1 oder 2, oder schreib, was richtig ist.') % (show(q['input']), show(q['out_a']), show(q['out_b'])),
                           w.words('Only you know what you mean.', 'Nur du weißt, was du meinst.'), question=True, key='choice:%s:%d' % (x['id'], x.get('tries', 0)), do={'do': 'choice', 'id': x['id'], 'input': q['input'], 'options': {'1': q['out_a'], '2': q['out_b']}}) or ''
    x['asked_t'] = w.now


def _checked(w, j, x, v, o, name):
    """A finished program was written a second time. Do both say the same?"""
    if o['end'] == 'ask':
        _ask_choice(w, x, v, name)
        w.finish(j, en='A second program for "' + name + '" gives another result for one input, so I asked you.', de='Ein zweites Programm für „' + name + '“ liefert bei einer Eingabe etwas anderes, darum habe ich dich gefragt.', count=False)
        return None
    w.s['wishes'].remove(x); pair = v.get('pair'); same = 'spec' in o and o['spec']['code'] == x['base']['code']
    if not [t for t in v['tries'] if t['good'] and t['try'] >= 0]:
        w.finish(j, en='I tried to check "' + name + '" with a second program, but that one never worked. So it stays checked only by its own tests.', de='Ich wollte „' + name + '“ mit einem zweiten Programm prüfen, aber das hat nie geklappt. Es bleibt also nur durch seine eigenen Tests geprüft.', count=False)
        return None
    if same or not pair:
        if x.get('answered'):
            work.tell(w, 'made', w.words('Thank you: "', 'Danke: „') + name + w.words('" was right', '“ war richtig'), w.words('The program I saved for you already does it that way. Nothing changes.', 'Das Programm, das ich für dich gespeichert habe, macht es schon so. Es ändert sich nichts.'), key='same:' + x['id'])
        both = not pair
        w.finish(j, 'program', True, 'owner' if x.get('answered') else 'test', '', 'I wrote "' + name + '" a second time in another way. ' + ('Both give the same results.' if both else 'They differed for one input, and the first one was right.'),
                 'Ich habe „' + name + '“ ein zweites Mal auf andere Art geschrieben. ' + ('Beide liefern dieselben Ergebnisse.' if both else 'Bei einer Eingabe wichen sie ab, und das erste hatte recht.'), log='second', result='agree' if both else 'done')
        return None
    old = pair['out_' + pair['first']]; new = pair.get('right') or pair['out_b' if pair['first'] == 'a' else 'out_a']
    lang = v.get('lang', 'js'); shelf.keep(w.core, x['request'] if lang == 'js' else langs.plain(x['request']), o['spec'], 'owner' if v['fixed'] else 'her', lang, w.now); _save(w, v, o, x.get('item', ''))
    show = lambda t: w.words('nothing usable', 'nichts Brauchbares') if t is None else workshop._show(t) if t else w.words('(empty)', '(leer)')
    work.tell(w, 'made', w.words('I corrected "', 'Ich habe „') + name + w.words('"', '“ verbessert'), w.words('I wrote it a second time in another way and found a mistake in the first one. For the input %s it returned %s; right is %s. The corrected program stands beside the old one in your creations.', 'Ich habe es ein zweites Mal auf andere Art geschrieben und im ersten einen Fehler gefunden. Bei der Eingabe %s lieferte es %s; richtig ist %s. Das verbesserte Programm steht bei deinen Werken neben dem alten.') % (show(pair['input']), show(old), show(new)),
              w.words('I look at my programs a second time.', 'Ich sehe mir meine Programme ein zweites Mal an.'), key='better:' + x['id'])
    w.finish(j, 'program', False, 'owner' if x.get('answered') else 'test', '', 'I found a mistake in my program "' + name + '" and corrected it.', 'Ich habe in meinem Programm „' + name + '“ einen Fehler gefunden und verbessert.', strong=True, log='second', result='corrected')
    return None


def _save(w, v, o, replaces=''):
    """Hands the finished thing to the app, which stores it in the owner's creations."""
    if v['kind'] == 'program':
        spec = {k: o['spec'][k] for k in ('name', 'description', 'code', 'tests', 'lang') if k in o['spec']}; said = {'lang': spec['lang']} if 'lang' in spec else {}
        thing = {'type': 'tool', 'title': o['title'], 'mime': 'application/json', 'prompt': v['request'], 'extra': {'tests': len(spec['tests']), 'description': spec['description'], 'rounds': o['rounds'], 'workshop': True, 'own': True, **said, **({'replaces': replaces} if replaces else {})}, 'text': json.dumps(spec, ensure_ascii=False)}
    else:
        thing = {'type': 'game', 'title': o['title'] or 'App', 'mime': 'text/html', 'prompt': v['request'], 'extra': {'app': True, 'rounds': o['rounds'], 'workshop': True, 'own': True}, 'text': o['html']}
    w.events.append({'kind': 'save', 'text': w.words('Saved: ', 'Gespeichert: ') + o['title'], 'strong': False, 'save': thing})


def ends(w, j, why):
    """The job was given up or taken away: what is there stays with the wish."""
    x = _find(w, j['d']['wish'])
    if x is not None:
        if why == 'nothing':
            x['v'] = None; x['tries'] = x.get('tries', 0) + 1; x['rest'] = w.now + RESTS[min(x['tries'], len(RESTS)) - 1]
        elif why == 'stopped' and w.resting(j['key']):         # the owner dropped it
            w.s['wishes'].remove(x)
    return False


def told(w, do, text):
    """The owner answers a question about a program: an example, the number of the right result, or the result itself. Returns what she says to that, or ''."""
    x = _find(w, do.get('id'))
    if x is None:
        return ''
    x['asked'] = ''
    if do.get('do') == 'example':
        given = workshop.examples(text)
        if not given:
            x['asked'] = 'again'; x['asked_t'] = w.now
            return w.words('I need it in this form: input => what should come out. For example: hello => 5', 'Ich brauche es in dieser Form: Eingabe => was herauskommen soll. Zum Beispiel: hallo => 5')
        x['fixed'] = ((x.get('fixed') or []) + given)[:8]; x['v'] = None; x['rest'] = 0
        return w.words('Thank you, that helps. I go on with it.', 'Danke, das hilft. Ich mache damit weiter.')
    v = x.get('v'); options = do.get('options') or {}; said = text.strip()
    if not isinstance(v, dict) or v.get('end') != 'ask' or not said:
        return ''
    right = options.get(said.rstrip('.)').strip()); right = said if right is None else right
    x['fixed'] = ((x.get('fixed') or []) + [{'input': do.get('input', ''), 'expect': right}])[:8]; x['rest'] = 0; x['answered'] = True
    known = maker.told(v, right)
    return w.words('Thank you, now I know what you mean.', 'Danke, jetzt weiß ich, was du meinst.') + ('' if known else w.words(' Neither of the two does that, so I write it anew.', ' Das macht keins von beiden, also schreibe ich es neu.'))


def tidy(w):
    """A question of hers that stayed without an answer for a week is no longer waited for."""
    for x in w.s['wishes']:
        if x.get('asked') and x.get('asked_t', 0) < w.now - 7 * 86400:
            x['asked'] = ''; x['rest'] = 0
            if isinstance(x.get('v'), dict) and x['v'].get('end') == 'ask':     # she takes the one she trusts more and says so
                x['v']['end'] = 'works'


def item(core, ident, now=None):
    """The app stored something she made by herself; the second look at it then knows which one it is."""
    w = work.Work(core, now)
    for x in reversed(w.s['wishes']):
        if x['src'] == 'check' and not x.get('item'):
            x['item'] = str(ident)[:80]; w.save()
            return True
    return False
