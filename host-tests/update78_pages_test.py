"""Update 78: what the pages Memory, Settings and Gen and their windows ask from her core, and the rules that hold for all of these windows."""
import json, pathlib, re, sys, tempfile, time
ROOT = pathlib.Path(__file__).resolve().parents[1]; sys.path.insert(0, str(ROOT / 'app/src/main/python')); sys.dont_write_bytecode = True
import native_bridge as b, native_find as F, native_research as R, native_diary as diary, native_work as W

n = 0
def ok(c, m):
    global n
    if not c: raise AssertionError(m)
    n += 1; print('PASS', m)
def call(c, **k): return json.loads(b.dispatch(c, json.dumps(k)))
J = ROOT / 'app/src/main/java/org/genesis/preview'
def java(name): return (J / (name + '.java')).read_text(encoding='utf-8')

with tempfile.TemporaryDirectory() as d:
    pw = 'Local-test-owner-4821'; b.configure(d); b.set_language('en')
    ok(call('create', password=pw, confirm=pw)['unlocked'], 'test owner'); core = b._core; call('convenience_mode', password=pw, required=False, confirmed=True)

    # one kind of the search, all of it
    facts = [core.save_memory_text(R.KEY_FACT_HEAD + '\nTask: Bridges\nBridge number %d has %d arches.\nSource: https://example.org/%d' % (i, i, i), origin='native_research') for i in range(1, 12)]
    call('remember', text='I like the old bridge.')
    all_ = call('memory_find', text='bridge'); only = call('memory_find', text='bridge', kind='fact', limit=60)
    ok({x['kind'] for x in all_['items']} == {'you', 'fact'} and len([x for x in all_['items'] if x['kind'] == 'fact']) == F.PER_KIND and all_['count']['fact'] == 11, 'the page shows the best of each kind and how many there are')
    ok(len(only['items']) == 11 and {x['kind'] for x in only['items']} == {'fact'} and sorted(x['id'] for x in only['items']) == facts, 'one kind alone shows all of them')
    ok(all('error' in call('memory_find', text='bridge', **bad) for bad in ({'kind': 'secret'}, {'kind': 7}, {'limit': 0}, {'limit': True}, {'limit': 100000})), 'senseless wishes are refused')

    # learning goals: exact reasons, a report that came of it, once more
    r = call('goal_add', text='How do heat pumps work in winter\nshort\nHow do heat pumps work in winter\nWhat stands on http://192.168.1.5/page today\nWhat does https://example.org/tides say about spring tides\nWhat is the password of my mail address', confirmed=True)
    why = {s['goal']: s['why'] for s in r['skipped']}
    ok(r['saved'] == ['How do heat pumps work in winter', 'What does https://example.org/tides say about spring tides'], 'questions and a public link are taken')
    ok(why['short'] == 'length' and [(s['goal'], s['why']) for s in call('goal_add', text='how do heat pumps work in winter', confirmed=True)['skipped']] == [('how do heat pumps work in winter', 'double')] and why['What stands on http://192.168.1.5/page today'] == 'link' and why['What is the password of my mail address'] == 'private', 'every refused line has its real reason')
    goal = [g for g in r['goals'] if g['goal'].startswith('How do heat')][0]['id']; R.goal_done(core, goal)
    ok('report' not in [g for g in call('goals')['goals'] if g['id'] == goal][0], 'a finished goal without a report leads nowhere')
    old = core.save_memory_text(R.REPORT_HEAD + '\nTask: How do heat pumps work in winter\n\nThe first report.', origin='native_research'); new = core.save_memory_text(R.REPORT_HEAD + '\nTask: How do heat pumps work in winter\n\nThe second report.', origin='native_research')
    ok([g for g in call('goals')['goals'] if g['id'] == goal][0]['report'] == new, 'a finished goal leads to its newest report')
    ok([g for g in call('goal_reopen', id=goal)['goals'] if g['id'] == goal][0]['state'] == 'open' and 'error' in call('goal_reopen', id=old) and 'error' in call('goal_reopen', id='1') and 'error' in call('goal_reopen'), 'the owner asks for it once more; other notes are no goals')
    for i in range(R.GOALS_OWNER): R.goal_save(core, ['Which river number %d is long enough' % i], 500)
    full = call('goal_add', text='Where do swifts sleep at night', confirmed=True); ok(full['room'] == 0 and full['skipped'][0]['why'] == 'full', 'a full list says so and never counts below zero')

    # the diary for its window
    i = diary.add(core, 'goal', 'How do heat pumps work in winter'); diary.finish(core, i, 'report', note=new)
    j = diary.add(core, 'goal', 'What nobody knows'); diary.finish(core, j, 'nothing', note=999999)
    e = call('diary')['entries']; ok([x['what'] for x in e[:2]] == ['What nobody knows', 'How do heat pumps work in winter'] and e[1]['note'] == new and e[0]['note'] == 0 and e[1]['good'] == 1 and e[0]['good'] == -1 and all(x['name'] and x['came'] and x['t'] for x in e), 'the newest first, with what came of it; a note that is gone cannot be opened')
    b.set_language('de'); g = call('diary')['entries'][1]; ok(g['name'] != e[1]['name'] and g['came'] != e[1]['came'], 'in German when the app is German'); b.set_language('en')

    # her own page: a text that she cannot keep is refused with a reason
    ok('too short' in call('self_page_set', text='I like bridges.')['error'], 'a page that is too short comes back with the reason')

    # the owner answers in the open window: her core has the words at once, also when the app is closed before she begins
    call('self_study', enabled=True, confirmed=True); w = W.Work(core); ident = W.tell(w, 'ask', 'Shall I?', 'Shall I look into tides?', question=True); w.save()
    ok(call('work_heard', id=ident, text='  Yes, please.  ') == {'kept': True} and W.load(core)['mail'][-1]['text'] == 'Yes, please.' and W.load(core)['mail'][-1]['id'] == ident, 'the answer is kept')
    ok([m['state'] for m in W.messages(core, False) if m['id'] == ident] == ['answered'], 'and her message counts as answered')
    ok(all('error' in call('work_heard', id=ident, text=bad) for bad in ('', '   ', 'x' * 2001, 7, None)) and len(W.load(core)['mail']) == 1, 'nothing empty and nothing too long')
    step = call('work_next', can={'ask': True, 'web': False, 'run': True, 'langs': []}, message={'id': ident, 'text': ''}); ok(step['op'] == 'ask' and W.load(core)['job']['kind'] == 'reply', 'her next step is the reply: ' + step['line'])

# the daily report reads like the rest of the app
t = time.mktime((2026, 12, 8, 9, 0, 0, 0, 0, -1)); ok(W.day_name(t, False) == '8 Dec 2026' and W.day_name(t, True) == '8. Dez. 2026', 'the day in both languages')
ok(W._ended('check whether this is right: "The bridge is long."') == 'check whether this is right: "The bridge is long."' and W._ended('look at tides') == 'look at tides.' and W._ended('prüfen: „Die Brücke ist lang.“') == 'prüfen: „Die Brücke ist lang.“' and W._ended('Wait…"') == 'Wait…".', 'one full stop at the end')

# windows with a text field: what the owner typed is never lost
for name, windows in (('GenWindows', 2), ('MemoryWindows', 3), ('LifeWindows', 3)):
    src = java(name); held = len(re.findall(r'(?<!void )saves\(', src))
    ok(held == windows, name + ': every window with a field keeps its text until her core has saved it')
    for m in re.finditer(r'setPositiveButton\(Lang\.t\("(Save|Send|Give it to me)"[^)]*\), *([^)]{0,12})', src): ok(m[2].startswith('null'), name + ': "' + m[1] + '" does not close the window by itself')
ok('if (left.isEmpty()) d.dismiss(); else' in java('LifeWindows') and 'if(rest!=null)rest.accept(again.toString());' in java('MainActivity'), 'refused learning goals stay in the field')
S = java('SearchExpand'); ok('under.setAlpha(1f - ' in S, 'the words under an open search field fade')
for name in ('MemoryPage', 'ListWindow', 'Creations', 'FileList', 'GalleryScreen', 'ChessScreen', 'EarsScreen', 'Viewer', 'MusicScreen'):
    src = java(name); made = len(re.findall(r'new SearchExpand\(| search\(Lang', src)) - (1 if name == 'MusicScreen' else 0); ok(src.count(').over(') == made, name + ': every search field knows what it lies over')

# the licences: every page that the window offers exists and names what the catalogues name
L = java('Licences'); files = re.findall(r'"(\w+\.txt)"', L); at = ROOT / 'app/src/main/assets/licences'
ok(len(files) == 4 and {p.name for p in at.iterdir()} == set(files) and all((at / f).stat().st_size > 1500 for f in files), 'four licence pages, none missing')
models = (at / 'models.txt').read_text(encoding='utf-8')
for word in ('Qwen3 0.6B', 'Qwen3 4B 2507', 'Embedding', 'Qwen3-VL 2B', 'SmolVLM2', 'Cohere Transcribe', 'Silero', 'Realistic Vision 6', 'RealVisXL 5', 'Animagine XL 4.0', 'DMD2', 'Real-ESRGAN', 'llama.cpp', 'stable-diffusion.cpp', 'Chaquopy', 'SymPy', 'MultiPL-E', 'HumanEval', 'MBPP', 'FreeFont'): ok(word in models, 'named: ' + word)
gradle = (ROOT / 'app/build.gradle').read_text(encoding='utf-8')
for lib in re.findall(r'install "([A-Za-z0-9_-]+)', gradle): ok(lib.lower() in models.lower().replace('python-zstandard', 'zstandard'), 'the library ' + lib + ' is named')
print('PASS update78 pages', n, 'checks')
