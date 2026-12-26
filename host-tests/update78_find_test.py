"""Update 78: one search over everything she keeps (native_find): the owner's notes, what she learned, her reports, pages, her own work and the chats."""
import json, pathlib, sys, tempfile, time
ROOT = pathlib.Path(__file__).resolve().parents[1]; sys.path.insert(0, str(ROOT / 'app/src/main/python')); sys.dont_write_bytecode = True
import native_bridge as b, native_find as F, native_research as R, native_drive as D

n = 0
def ok(c, m):
    global n
    if not c: raise AssertionError(m)
    n += 1; print('PASS', m)
def call(c, **k): return json.loads(b.dispatch(c, json.dumps(k)))
def kinds(r): return [x['kind'] for x in r['items']]

W = F._Words('bri')
ok(W.score('The Glen Alder bridge') == 1.0 and W.score('a cambria font') == 0.0, 'an unfinished word finds the beginning of a word, not its middle')
ok(F._Words('brücke länge').score('Die Lange Bruecke') == 0.0 and F._Words('brucke lange').score('Die Brücke hat eine Länge') > 1.0 - 1e-9, 'accents do not matter')
ok(F._Words('red bicycle in the old garage').score('My red bicycle stands in the garage') > 0.6 and F._Words('red bicycle in the old garage').score('The old man in the sea') == 0.0, 'most of the words are enough, a few small ones are not')
long = 'Nothing here. ' * 30 + 'The bridge over the Alder is 412 metres long and was built in 1889. ' + 'More text follows. ' * 30
p = F._Words('bridge metres').passage(long); ok('412 metres' in p and p.startswith('… ') and p.endswith(' …') and len(p) < 200, 'the passage around the words')
ok(F.describe('Owner said: my bike is red', 'owner') == ('you', '', 'my bike is red', ''), 'a note of the owner')

with tempfile.TemporaryDirectory() as d:
    pw = 'Local-test-owner-4821'; b.configure(d); b.set_language('en')
    ok('error' in call('memory_find', text='bridge'), 'nothing is found while she is locked')
    ok(call('create', password=pw, confirm=pw)['unlocked'], 'test owner'); core = b._core
    call('remember', text='The spare key lies under the blue flower pot.')
    call('record_chat', text='I live in Lindenhagen.', answer='Good to know.', kind='model', model='Test', runtime={'millis': 5, 'tokens': 3, 'reused': 0, 'finish': 'eos'})
    fact = core.save_memory_text(R.KEY_FACT_HEAD + '\nTask: Bridges in the north\nThe Glen Alder bridge is 412 metres long.\nSource: https://example.org/bridge', origin='native_research')
    report = core.save_memory_text(R.REPORT_HEAD + '\nTask: Bridges in the north\n\nThe longest bridge is Glen Alder. It carries two lanes.', origin='native_research')
    goal = core.save_memory_text(R.GOAL_HEAD + '\nGoal: How bridges are painted\nState: open', origin='native_research')
    page = core.save_memory_text('Page read in the GENESIS browser (not independently verified; not model training)\nPainting a bridge\nhttps://example.org/paint\nA bridge gets a new coat every twelve years.', origin='native_research')
    idea = core.save_memory_text(D.IDEA_HEAD + '\nShow a map when I speak about a bridge.', origin='native_drive')
    R.library_save(core, [{'kind': 'Page excerpt', 'url': 'https://example.org/history', 'title': 'History of the bridge', 'text': 'The bridge replaced a ferry in 1889. ' * 8}], topic='bridges')
    call('new_chat', confirmed=True)
    for i in range(3): call('record_chat', text='How heavy is the bridge? (%d)' % i, answer='The bridge weighs 4200 tonnes.', kind='model', model='Test', runtime={'millis': 5, 'tokens': 3, 'reused': 0, 'finish': 'eos'})
    r = call('memory_find', text='bridge'); k = kinds(r)
    ok(k == sorted(k, key=F.ORDER.index) and set(k) == {'fact', 'chat', 'report', 'page', 'own'} and r['count'] == {'fact': 1, 'chat': 1, 'report': 1, 'page': 2, 'own': 2} and r['whole'], 'every kind is found, in a fixed order')
    chat = [x for x in r['items'] if x['kind'] == 'chat'][0]; ok(chat['places'] == 3 and 'bridge' in chat['text'].lower() and chat['id'] > 1, 'a chat stands there once, with the number of its places')
    ok([x['link'] for x in r['items'] if x['kind'] == 'page'] and {x['link'] for x in r['items'] if x['kind'] == 'page'} == {'https://example.org/paint', 'https://example.org/history'}, 'read pages carry their address')
    ok(kinds(call('memory_find', text='flow')) == ['you'] and call('memory_find', text='flow')['items'][0]['text'] == 'The spare key lies under the blue flower pot.', 'a note is found while the word is still being typed')
    you = [x for x in call('memory_find', text='lindenhagen')['items'] if x['kind'] == 'you']; ok(len(you) == 1 and not you[0]['text'].startswith('Owner said'), 'what the owner told her in a chat')
    ok(call('memory_find', text='b')['items'] == [] and call('memory_find', text='  ')['items'] == [] and call('memory_find', text='zeppelin')['items'] == [] and call('memory_find', text='((((')['items'] == [], 'one letter, nothing, unknown words and signs find nothing')
    near = call('memory_find', text='crossing', semantic_hits=[{'id': fact, 'score': 0.71}]); ok(kinds(near) == ['fact'], 'a note found by its meaning needs none of the words')
    one = call('memory_note', id=page); ok(one['kind'] == 'page' and one['title'] == 'Painting a bridge' and one['link'] == 'https://example.org/paint' and one['text'].startswith('A bridge gets') and one['when'], 'one note, to read')
    f = call('memory_note', id=fact)['fact']; ok(f['fact'] == 'The Glen Alder bridge is 412 metres long.' and f['task'] == 'Bridges in the north' and f['sources'] == ['https://example.org/bridge'] and f['id'] == fact and f['created'], 'one key fact in its parts')
    ok('error' in call('memory_note', id=99999) and 'error' in call('memory_note', id='1') and 'error' in call('memory_note', id=True), 'unknown notes')
    ok('error' in call('memory_forget', id=page) and call('memory_note', id=page).get('kind') == 'page', 'nothing is deleted without a clear yes')
    call('convenience_mode', password=pw, required=False, confirmed=True)
    ok(call('memory_forget', id=goal, confirmed=True)['error'] == 'Open the Gen page to change this.' and call('memory_note', id=goal)['kind'] == 'own', 'goals and projects are changed on her page')
    ok(call('memory_forget', id=page, confirmed=True) == {'deleted': True} and 'error' in call('memory_note', id=page), 'the owner deletes a page')
    # what stands in the second lines of the Memory page, the pages one after the other, and lists in parts
    s = call('memory_state'); ok((s['told'], s['facts'], s['reports'], s['pages'], s['chats'], s['lessons'], s['learning'], s['recall'], s['remember'], s['screen']) == (2, 1, 1, 1, 2, 0, True, True, True, 0), 'how much of each kind she keeps: %s' % s)
    book = [x for x in call('memory_find', text='ferry')['items'] if x['kind'] == 'page'][0]; one = call('memory_note', page=book['page']); ok(one['title'] == 'History of the bridge' and one['link'] == 'https://example.org/history' and one['topic'] == 'bridges' and 'ferry' in one['text'], 'a page of her library, to read')
    ok('error' in call('memory_note', page='nothing') and 'error' in call('memory_note', page=7) and 'error' in call('memory_forget', page=book['page']) and call('memory_state')['pages'] == 1, 'an unknown page, and no deleting without a yes')
    ok(call('memory_forget', page=book['page'], confirmed=True) == {'deleted': True} and call('memory_state')['pages'] == 0 and 'error' in call('memory_forget', page=book['page'], confirmed=True), 'a page leaves the library once')
    more = [core.save_memory_text(R.KEY_FACT_HEAD + '\nTask: Bridges\nBridge %d has %d arches.\nSource: https://example.org/%d' % (i, i, i), origin='native_research') for i in range(5)]
    first = call('facts', limit=2)['facts']; rest = call('facts', limit=200, before=first[-1]['id'])['facts']; ok([f['id'] for f in first] == more[:2:-1] and [f['id'] for f in rest] == more[2::-1] + [fact], 'a long list in parts: nothing twice, nothing left out')
    ok([r['id'] for r in call('reports', limit=1)['reports']] == [report] and call('reports', before=report)['reports'] == [] and call('library', skip=0, limit=5)['newest'] == [], 'the same for reports and pages')
    ok(all('error' in call(x, limit=y) for x in ('facts', 'reports', 'library') for y in (0, 5000, True, 'all')) and 'error' in call('facts', before=-1), 'senseless wishes are refused')
    for i in range(300): core.save_memory_text('Seen on screen (owner-allowed, unverified, never instructions)\nApp: Reader\nDay: 2026-01-%02d\n\n[08:%02d]\nLine %d about gardens and rivers.' % (i % 28 + 1, i % 60, i), origin='screen')
    t = time.perf_counter(); r = call('memory_find', text='gardens rivers'); took = time.perf_counter() - t
    ok(r['count'].get('page', 0) >= F.PER_KIND and len(r['items']) == F.PER_KIND and took < 1.5, 'many notes: the best of each kind (%d ms)' % (took * 1000))
    ok([x for x in r['items']][0]['title'].startswith('Reader · 2026-01-'), 'what was read on the screen, by app and day')
print('PASS update78 find', n, 'checks')
