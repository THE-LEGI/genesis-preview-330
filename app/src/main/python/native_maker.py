"""Update 78: how she makes a program or an app, whoever it is for: the owner, herself, practice or the exam.

  write      the first try, with a proven program of hers beside it when she already solved nearly the same task
  run        in the sealed box, with the owner's examples and tests of her own
  referee    when only a test of her own disagrees: which of the two outputs is right?
  look       for a repair: the same run once more, and every line writes down the value it gave (JavaScript)
  repair     once, with what really came out
  fresh      then a new try that does not see the old one
  doubt      an app opens without an error, but a button in it does nothing or a field is never set: one repair and one new try, the best page stays
  compare    two programs that both pass are run on more inputs; where they differ, the referee and then the owner decide
  ready      a proven program from her shelf for the same task: it only has to pass the examples once more

Nobody asks her whether her program is right. Runs decide, the owner's examples, and the agreement of independent tries.
Everything stands in one plain dictionary, so a job can stop after any step and go on days later. This module runs nothing itself.
A program can be in JavaScript or in a language of native_langs (lang); the steps are the same.
"""
import random
import re

import native_appcheck as appcheck
import native_langs as langs
import native_phone as phone
import native_workshop as workshop

# What her own development may change, one thing at a time and only after a test (native_growth).
RECIPE = {'tries': 3, 'repairs': 1, 'temp': 0.6, 'warm': 0.8, 'think': 0, 'known': True, 'values': True, 'hint': ''}
APP_RECIPE = {'tries': 2, 'repairs': 2, 'temp': 0.6, 'warm': 0.8, 'think': 0, 'known': False, 'hint': ''}
MORE = 2                                # rounds for an app that already works but shows something odd
PROBES = 12
LOOKS = 2                               # failed inputs whose values she looks at before a repair
LINES = {'write': ('Writing a program…', 'Schreibe ein Programm…'), 'repair': ('Correcting my program…', 'Verbessere mein Programm…'), 'fresh': ('Writing it again in another way…', 'Schreibe es noch einmal auf andere Art…'),
         'run': ('Running it in the sealed box…', 'Lasse es in der abgeschlossenen Box laufen…'), 'referee': ('Checking which result is right…', 'Prüfe, welches Ergebnis stimmt…'),
         'look': ('Looking at what every line does…', 'Sehe nach, was jede Zeile tut…'), 'compare': ('Comparing two independent programs…', 'Vergleiche zwei unabhängige Programme…'), 'open': ('Opening the app and pressing its buttons…', 'Öffne die App und drücke ihre Knöpfe…')}
APP_LINES = {'write': ('Writing the app…', 'Schreibe die App…'), 'repair': ('Correcting the app…', 'Verbessere die App…'), 'fresh': ('Writing the app again in another way…', 'Schreibe die App noch einmal auf andere Art…')}


def begin(kind, request, examples=(), language='en', recipe=None, base=None, wish='', double=False, known=None, ready=None, seed=1, lang='js'):
    """A new job. base: a finished program or page, either to change it (wish) or to check it with a second independent one (double).
    ready: a proven program for exactly this task. known: {'task','code'} of a similar one, shown to her as an example.
    lang: the language of the program; a program that is changed or checked keeps its own."""
    if kind not in ('program', 'app'):
        raise ValueError('Unknown creation.')
    workshop._request(wish or request)
    v = {'kind': kind, 'request': str(request).strip()[:4000], 'fixed': [dict(t) for t in examples][:8], 'language': 'de' if language == 'de' else 'en',
         'recipe': {**(RECIPE if kind == 'program' else APP_RECIPE), **(recipe or {})}, 'stage': 'write', 'mode': 'change' if wish else 'first', 'base': base, 'wish': str(wish)[:2000], 'double': bool(double),
         'known': known, 'seed': int(seed), 'n': 0, 'try': 0, 'repairs': 0, 'cur': None, 'problem': '', 'fails': [], 'tries': [], 'queue': [], 'verdicts': {}, 'end': '', 'best': None, 'log': []}
    v['lang'] = langs.checked((base.get('lang') if base else lang) if kind == 'program' else 'js')
    if base and double and not wish:
        v['tries'].append({'good': True, 'spec': base, 'try': -1})
    elif ready and kind == 'program' and not wish:
        mine = {t['input'] for t in v['fixed']}
        v['cur'] = {'name': ready['name'], 'description': ready.get('description', ''), 'code': ready['code'], 'tests': v['fixed'] + [{'input': t['input'], 'expect': t['expect']} for t in ready.get('tests', []) if t['input'] not in mine], 'fixed': len(v['fixed'])}
        v['mode'] = 'ready'; v['stage'] = 'run'
        v['known'] = v['known'] or {'task': str(request)[:300], 'code': ready['code']}
        if v['lang'] != 'js':
            v['cur']['lang'] = v['known']['lang'] = v['lang']
    return v


def step(v):
    """What has to be done next, or None when the job is over (v['end']: works, fails, or ask)."""
    if v['end']:
        return None
    r = v['recipe']; s = v['stage']; line = LINES.get(s, LINES['write']); lang = v.get('lang', 'js'); hint = langs.fits(r['hint'], lang)
    if s == 'write':
        mode = v['mode']; line = (LINES if v['kind'] == 'program' else APP_LINES)['repair' if mode in ('repair', 'change') else 'fresh' if mode == 'fresh' else 'write']
        temperature = r['warm'] if mode == 'fresh' else r['temp']
        if v['kind'] == 'program':
            known = v['known'] if r['known'] else None
            if mode == 'change':
                prompt = workshop.program_change_prompt(v['base'], v['wish'], v['language'])
            elif mode == 'repair':
                prompt = workshop.program_repair_prompt(v['wish'] or v['request'], v['cur'], v['fails'], v['problem'], v['fixed'], v['language'], known=known, hint=hint, lang=lang, values=v.get('seen') or ())
            else:
                prompt = workshop.program_prompt(v['wish'] or v['request'], v['fixed'], v['language'], known, hint, lang)
            return {'op': 'ask', 'prompt': prompt, 'grammar': workshop.grammar(lang), 'tokens': workshop.tokens(lang), 'seconds': 900, 'temperature': temperature, 'think': r['think'], 'seed': v['seed'] * 100 + v['n'] + 1, 'line': line}
        page = (v['cur'] or {}).get('html', '')
        if mode == 'change':
            prompt = workshop.app_change_prompt(v['base']['html'], v['wish'], v['language'])
        elif mode == 'repair':
            prompt = workshop.app_repair_prompt(v['request'], page, v['fails'], v['problem'], v['language'], v.get('doubts') or [])
        else:
            prompt = workshop.app_prompt(v['request'], v['language'])
        return {'op': 'ask', 'prompt': prompt, 'grammar': '', 'tokens': 2048, 'seconds': 1200, 'temperature': temperature, 'think': r['think'], 'seed': v['seed'] * 100 + v['n'] + 1, 'line': line}
    if s == 'run':
        return workshop.run_step(v['cur'], [t['input'] for t in v['cur']['tests']], line)
    if s == 'look':
        return workshop.run_step(v['cur'], [f['input'] for f in v['fails'][:LOOKS]], line, True)
    if s == 'open':
        return {'op': 'open', 'html': appcheck.tried(v['cur']['html'], workshop._GUARD, v['language'], v['wish'] or v['request']), 'line': line}
    if s == 'compare':
        return workshop.run_step(v['tries'][v['queue'][0]]['spec'], v['probe'], line)
    x = v['queue'][0]; swap = bool(x['swap'])
    return {'op': 'ask', 'prompt': workshop.verdict_prompt(v['wish'] or v['request'], x, swap), 'grammar': workshop.GRAMMAR_VERDICT, 'tokens': 120, 'seconds': 300, 'temperature': 0.3, 'think': 0, 'seed': v['seed'] * 100 + len(v['queue']), 'line': LINES['referee']}


def take(v, data):
    """Puts the outcome of the last step in and decides how it goes on."""
    s = v['stage']
    if s == 'write':
        _written(v, str(data.get('text') or ''))
    elif s == 'run':
        _ran(v, data.get('outputs'))
    elif s == 'look':
        v['seen'] = workshop.seen(v['fails'], data.get('outputs')); v['stage'] = 'write'
    elif s == 'open':
        errors, doubts = appcheck.split(data.get('errors'), v['cur'].get('empty') or [], v['language']); rules = phone.told(data.get('errors'), appcheck.SOFT)
        v['cur']['html'] = phone.mend(v['cur']['html'], rules)          # the page was already tried out with these rules
        _note(v, errors=errors, doubts=doubts, mended=len(rules)); v['fails'] = errors; v['doubts'] = doubts; v['problem'] = ''
        if errors:
            _wrong(v, len(errors))
        elif doubts:
            v['tries'].append({'good': True, 'spec': v['cur'], 'try': v['try'], 'n': v['n'], 'corrected': 0, 'doubts': doubts}); _better(v)
        else:
            _right(v)
    elif s == 'compare':
        i = v['queue'].pop(0); rows = workshop.came(v['tries'][i]['spec'], data.get('outputs') or [])
        v['tries'][i]['out'] = [str(r[2]).strip()[:400] if isinstance(r, list) and len(r) == 3 and r[1] == 'ok' else None for r in rows][:PROBES] + [None] * (len(v['probe']) - len(rows))
        if not v['queue']:
            _agree(v)
    elif s == 'referee':
        x = v['queue'].pop(0); said = workshop.verdict_parse(data.get('text'), bool(x['swap']))
        v['verdicts'][str(x['i'])] = said
        if not v['queue']:
            out = workshop.settle(v['cur'], v['results'], {int(k): a for k, a in v['verdicts'].items()}); v['results'] = None; _note(v, out)
            if out['passed'] == out['total']:
                _right(v, out['corrected'])
            else:
                v['fails'] = out['failures']; _wrong(v, out['total'] - out['passed'], out)
    elif s == 'decide':
        x = v['queue'].pop(0); v['votes'].append('b' if workshop.verdict_parse(data.get('text'), bool(x['swap'])) == 'test' else 'a')
        if not v['queue']:
            _decide(v)


def _written(v, text):
    v['n'] += 1; before = v['cur'] if v['mode'] == 'repair' else None
    try:
        made = workshop.program_parse(text, v['fixed'], before, v.get('lang', 'js')) if v['kind'] == 'program' else workshop.app_parse(text, v['request'])
    except ValueError as e:
        v['problem'] = str(e)[:300]; v['fails'] = []; v['doubts'] = []; _note(v, problem=v['problem']); _wrong(v, 99); return
    if before and v['kind'] == 'program' and made['code'] == before['code'] and made['tests'] == before['tests']:
        v['repairs'] = 99; _note(v, same=True); _wrong(v, len(v['fails'])); return                  # the same answer again: another repair would only bring it a third time
    if before and v['kind'] == 'app' and workshop.app_source(made['html']) == workshop.app_source(before['html']):
        v['repairs'] = 99; _note(v, same=True); _wrong(v, len(v['fails'])); return
    v['cur'] = made; v['problem'] = ''; v['stage'] = 'run' if v['kind'] == 'program' else 'open'


def _ran(v, outputs):
    spec = v['cur']; v['results'] = outputs if isinstance(outputs, list) else []
    first = workshop.judge(spec, v['results'])
    if not first['failures']:
        _note(v, first); _right(v); return
    # An example of the owner that fails, or a run that broke, proves that the program is wrong. Only when nothing but tests of her own disagree is there a question.
    proven = any(r['fixed'] for r in first['failures']) or any(isinstance(r, list) and len(r) == 3 and r[1] != 'ok' for r in v['results'])
    asks = workshop.disputed(spec, v['results']) if first['passed'] >= 1 and not proven else []
    if asks:
        v['stage'] = 'referee'; v['verdicts'] = {}
        v['queue'] = [{'i': i, 'input': first['rows'][i]['input'], 'expect': first['rows'][i]['expect'], 'got': first['rows'][i]['got'], 'swap': (k + v['n']) % 2} for k, i in enumerate(asks)]
        return
    v['fails'] = first['failures']; _note(v, first); _wrong(v, first['total'] - first['passed'], first)


def _note(v, judged=None, errors=None, problem='', same=False, doubts=None, mended=0):
    """What happened in this round, for the owner to read."""
    x = {'n': v['n'], 'mode': v['mode'], 'try': v['try']}
    if judged:
        x['rows'] = [[r['input'][:200], r['got'][:200], r['expect'][:200], bool(r['ok']), bool(v['cur']['tests'][i].get('corrected'))] for i, r in enumerate(judged['rows'])]
    if errors is not None:
        x['errors'] = errors
    if doubts:
        x['doubts'] = doubts
    if mended:
        x['mended'] = mended
    if problem:
        x['problem'] = problem
    if same:
        x['same'] = True
    v['log'] = (v['log'] + [x])[-12:]


def _right(v, corrected=0):
    v['tries'].append({'good': True, 'spec': v['cur'], 'try': v['try'], 'n': v['n'], 'corrected': corrected})
    if v['mode'] == 'ready':
        v['shelf'] = True; _finish(v)
    elif v['double'] and len({t['try'] for t in v['tries'] if t['good']}) < 2 and v['try'] + 1 < v['recipe']['tries']:
        _fresh(v)
    else:
        _finish(v)


def _better(v):
    """An app that opens is there, but something in it looks dead. First she repairs that, then she writes the app anew once. What is worse than before is dropped."""
    v['more'] = v.get('more', 0) + 1; best = min((t for t in v['tries'] if t['good']), key=lambda t: len(t.get('doubts') or []))
    if v['more'] > MORE or v['more'] > 1 and v['base'] is not None:
        _finish(v)
    elif v['more'] == 1:
        v.update(mode='repair', stage='write', cur=best['spec'], fails=[], doubts=best['doubts'], problem='')
    else:
        _fresh(v)


def _wrong(v, faults, judged=None):
    kept = v['cur'] if v['cur'] and not v['problem'] else None
    owner = all(r['ok'] for r in judged['rows'] if r['fixed']) if judged and v['fixed'] else False
    v['tries'].append({'good': False, 'spec': kept, 'try': v['try'], 'n': v['n'], 'faults': faults, 'owner': owner, 'why': v['problem'] or _why(v)})
    if v['kind'] == 'app' and any(t['good'] for t in v['tries']):
        _better(v); return
    if v['mode'] == 'ready':                                 # the proven program is for another task after all; as an example it may still help
        v.update(mode='first', stage='write', cur=None, problem='', fails=[], tries=[])
        return
    if v['mode'] == 'change':                                # the changed program can only be repaired; there is nothing to write anew
        limit = v['recipe']['tries'] * (1 + v['recipe']['repairs'])
        if v['n'] < limit and v['repairs'] < 90:
            v['mode'] = 'repair' if v['cur'] else 'change'; _look(v)
            return
        _finish(v); return
    if v['repairs'] < v['recipe']['repairs'] and (v['cur'] or v['problem']):
        v['repairs'] += 1; v['mode'] = 'repair'; _look(v)
    elif v['try'] + 1 < v['recipe']['tries']:
        _fresh(v)
    else:
        _finish(v)


def _look(v):
    """Before a repair she looks at the real values, when there are any: a program in JavaScript that ran and gave the wrong result."""
    v['seen'] = []; v['stage'] = 'write'
    if v['kind'] == 'program' and v['recipe'].get('values') and v.get('lang', 'js') == 'js' and v['cur'] and v['fails'] and not v['problem'] and not any('did not load' in str(f.get('got')) for f in v['fails']):
        v['stage'] = 'look'


def _fresh(v):
    v['try'] += 1; v['repairs'] = 0; v['cur'] = None; v['problem'] = ''; v['fails'] = []; v['doubts'] = []; v['mode'] = 'fresh'; v['stage'] = 'write'
    v['known'] = v['known'] if (v['known'] or {}).get('same') else None        # a proven program for exactly this task in another language stays the best guide


def _why(v):
    f = v['fails'][0] if v['fails'] else None
    return '' if f is None else str(f)[:200] if isinstance(f, str) else ('%s => %s, not %s' % (f['input'][:60], f['got'][:60], f['expect'][:60])).replace('\n', '\\n')


def _finish(v):
    good = [i for i, t in enumerate(v['tries']) if t['good']]
    if not good:
        left = [i for i, t in enumerate(v['tries']) if t.get('spec')]
        v['best'] = min(left, key=lambda i: (not v['tries'][i].get('owner'), v['tries'][i].get('faults', 99), i)) if left else None
        v['end'] = 'fails'
    elif len(good) == 1 or v['kind'] == 'app':
        v['best'] = min(good, key=lambda i: len(v['tries'][i].get('doubts') or [])); v['end'] = 'works'; v['alone'] = len(good) == 1
    else:
        v['probe'] = probes(v); v['queue'] = good; v['stage'] = 'compare'


# ---- agreement of independent programs --------------------------------------------------------------------------------

def _vary(text, rng):
    """Other inputs of the same kind: numbers stay numbers, lines stay lines, words stay words."""
    out = []
    if re.fullmatch(r'\s*-?\d+\s*', text):
        n = int(text); out = [str(n + 1), str(max(0, n - 1)), str(n * 2 + 1), str(rng.randint(2, 40))]
    elif re.fullmatch(r'\s*-?\d+[.,]\d+\s*', text):
        n = float(text.strip().replace(',', '.')); mark = ',' if ',' in text else '.'
        out = [('%.1f' % (n + 1.5)).replace('.', mark), ('%.2f' % (n * 2)).replace('.', mark), str(int(abs(n)) + 1)]
    else:
        numbers = re.sub(r'\d+', lambda m: str(rng.randint(1, max(9, int(m.group(0)[:6]) * 2))), text)
        if numbers != text:
            out.append(numbers)
        lines = text.split('\n')
        if len(lines) > 1:
            out += ['\n'.join(lines[::-1]), '\n'.join(lines + lines[:1])]
        words = text.split(' ')
        if len(words) > 1 and len(lines) == 1:
            out += [' '.join(words[::-1]), ' '.join(words + words[:1])]
        elif len(lines) == 1 and len(text) > 2 and text.isalpha():
            out += [text[::-1], text + text[:1], text.capitalize() if text.islower() else text.lower()]
    return [t for t in out if t != text and len(t) <= 2000]


def probes(v):
    """More inputs for comparing the programs: every input that any try was tested with, then the same kind of input with other values."""
    rng = random.Random(v['seed']); seen = []
    for t in v['fixed'] + [x for a in v['tries'] if a.get('spec') for x in a['spec'].get('tests', [])]:
        if t['input'] not in seen:
            seen.append(t['input'])
    base = seen[:]; rng.shuffle(base)
    for t in base:
        for other in _vary(t, rng):
            if other not in seen:
                seen.append(other)
    return seen[:PROBES]


def _agree(v):
    good = [i for i, t in enumerate(v['tries']) if t['good']]; groups = []
    for i in good:
        for g in groups:
            if v['tries'][g[0]]['out'] == v['tries'][i]['out']:
                g.append(i); break
        else:
            groups.append([i])
    groups.sort(key=lambda g: -len(g)); shortest = lambda g: min(g, key=lambda i: len(v['tries'][i]['spec']['code']))
    v['groups'] = [len(g) for g in groups]
    if len(groups) == 1 or len(groups[0]) > len(groups[1]):
        v['best'] = shortest(groups[0]); v['end'] = 'works'; v['alone'] = False; return
    a, b = shortest(groups[0]), shortest(groups[1]); oa, ob = v['tries'][a]['out'], v['tries'][b]['out']
    differ = [k for k in range(len(v['probe'])) if oa[k] != ob[k]]
    lost = sum((oa[k] is None) - (ob[k] is None) for k in differ)
    both = [k for k in differ if oa[k] is not None and ob[k] is not None]
    if not both:                                              # one of them only breaks where the other one gives a result
        v['best'] = b if lost > 0 else a; v['end'] = 'works'; v['alone'] = False; k = differ[0]
        v['pair'] = {'a': a, 'b': b, 'input': v['probe'][k], 'out_a': oa[k], 'out_b': ob[k], 'first': 'a' if v['tries'][a]['try'] < 0 else 'b'}; return
    k = min(both, key=lambda i: len(v['probe'][i]))
    v['pair'] = {'a': a, 'b': b, 'input': v['probe'][k], 'out_a': oa[k], 'out_b': ob[k], 'first': 'a' if v['tries'][a]['try'] < 0 else 'b'}; v['votes'] = []
    v['queue'] = [{'i': 0, 'input': v['probe'][k], 'expect': oa[k], 'got': ob[k], 'swap': swap} for swap in (0, 1)]; v['stage'] = 'decide'


def _decide(v):
    """The referee was asked twice with the two outputs in different places. Only the same answer both times counts, otherwise the owner knows best."""
    p = v['pair']; v['alone'] = False
    if len(set(v['votes'])) == 1:
        v['best'] = p[v['votes'][0]]; v['end'] = 'works'; v['settled'] = True
    else:
        v['best'] = p['a']; v['end'] = 'ask'


def told(v, expect):
    """The owner said what comes out for the input both programs disagreed about. It becomes a fixed example; the program that agrees wins, else she goes on."""
    p = v['pair']; v['fixed'] = (v['fixed'] + [{'input': p['input'], 'expect': str(expect).strip()[:2000]}])[:8]
    for key, out in (('a', p['out_a']), ('b', p['out_b'])):
        if str(expect).strip() == str(out).strip():
            v['best'] = p[key]; v['end'] = 'works'; v['asked'] = True
            return True
    v['end'] = ''; v['try'] = 0; v['tries'] = []; v['double'] = False; v['groups'] = []; p['right'] = str(expect).strip()[:2000]; _fresh(v)
    return False


def outcome(v):
    """What came out, without the tries: {'end','spec' or 'html','title','rounds',…}."""
    t = v['tries'][v['best']] if v['best'] is not None else None; spec = t['spec'] if t else None
    out = {'end': v['end'], 'shelf': bool(v.get('shelf')), 'rounds': v['n'], 'tries': len({x['try'] for x in v['tries']}), 'corrected': t.get('corrected', 0) if t else 0, 'why': '' if not t or t['good'] else t.get('why', ''), 'alone': bool(v.get('alone', True))}
    if spec:
        out.update({'spec': spec, 'title': spec['name'], **({} if spec.get('lang') else {'html': workshop.program_html(spec)})} if v['kind'] == 'program' else {'html': spec['html'], 'title': spec['title']})
    if v['end'] == 'ask':
        out['question'] = {k: v['pair'][k] for k in ('input', 'out_a', 'out_b')}
    if t and t['good'] and t.get('doubts'):
        out['doubts'] = t['doubts'][:3]
    return out


def report(v, german=False):
    """The rounds of a job as text for the owner: what was tried, what came out."""
    say = (lambda en, de: de) if german else (lambda en, de: en); lines = []
    show = lambda t: workshop._show(t) if t else say('(empty)', '(leer)')
    for x in v.get('log', []):
        head = say('From my shelf', 'Aus meinem Regal') if x['mode'] == 'ready' else say('Round %d', 'Runde %d') % x['n']
        again = ' · ' + say('written anew', 'neu geschrieben') if x['mode'] == 'fresh' else ' · ' + say('corrected', 'verbessert') if x['mode'] == 'repair' else ''
        if x.get('problem'):
            lines.append(head + ': ' + say('my answer could not be used: ', 'meine Antwort war nicht verwendbar: ') + x['problem'])
        elif x.get('same'):
            lines.append(head + ': ' + say('the same answer once more, so I write it anew', 'noch einmal dieselbe Antwort, deshalb schreibe ich es neu'))
        elif 'errors' in x:
            n = len(x['errors']); odd = x.get('doubts') or []
            lines.append(head + again + ': ' + (say('1 fault' if n == 1 else '%d faults' % n, '%d Fehler' % n) if n else say('opened without a fault, but I noticed something', 'ohne Fehler geöffnet, aber mir ist etwas aufgefallen') if odd else say('opened, buttons pressed, no fault', 'geöffnet, Knöpfe gedrückt, kein Fehler')))
            lines += ['   ✗ ' + e for e in x['errors']] + ['   ? ' + e for e in odd] + ([say('   + I put colours or widths right that did not fit a phone.', '   + Farben oder Breiten, die nicht zu einem Handy passten, habe ich angepasst.')] if x.get('mended') else [])
        else:
            rows = x['rows']; fixed = sum(1 for r in rows if r[4])
            lines.append(head + again + ': ' + say('%d of %d tests passed', '%d von %d Tests bestanden') % (sum(1 for r in rows if r[3]), len(rows)) + (say(' (*%d of my own tests expected the wrong result; I worked it out again)', ' (*%d meiner Tests erwarteten das falsche Ergebnis; ich habe neu nachgerechnet)') % fixed if fixed else ''))
            for given, got, expect, good, corrected in rows:
                lines.append('   ' + ('✓' if good else '✗') + ('*' if corrected else '') + ' ' + show(given) + ' → ' + show(got) + ('' if good else say('   (expected: ', '   (erwartet: ') + show(expect) + ')'))
    if len(v.get('groups') or []) == 1 and len([t for t in v['tries'] if t['good']]) > 1:
        lines.append(say('Two programs I wrote independently give the same results for %d inputs.', 'Zwei Programme, die ich unabhängig geschrieben habe, liefern bei %d Eingaben dieselben Ergebnisse.') % len(v['probe']))
    return '\n'.join(lines)
