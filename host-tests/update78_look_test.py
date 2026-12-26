"""Update 78: she was not sure of a fact, looks it up by herself and says what came of it. The steps, what may leave the phone, where the outcome stands."""
import json, pathlib, re, sys, tempfile
ROOT = pathlib.Path(__file__).resolve().parents[1]; sys.path.insert(0, str(ROOT / 'app/src/main/python')); sys.dont_write_bytecode = True
import native_bridge as b, native_look as L, native_record as record, native_research as R

n = 0
def ok(c, m):
    global n
    if not c: raise AssertionError(m)
    n += 1; print('PASS', m)
def call(c, **k): return json.loads(b.dispatch(c, json.dumps(k)))
def java(name): return (ROOT / 'app/src/main/java/org/genesis/preview' / (name + '.java')).read_text(encoding='utf-8')
BAD = [-1.2, 1.1, -3.5, 0.4, 9.0, -1.4, -3.5, 6.0]; GOOD = [-1e-5, 0, -1e-4, 18, 7, -1e-5, -1e-4, 7]; MODEL = 'Qwen3 1.7B'
def say(q, a, sure=BAD, **more): return call('record_chat', text=q, answer=a, kind='model', model=MODEL, runtime={'millis': 900, 'tokens': 9, 'reused': True, 'finish': 'eos', 'sure': sure}, **more)
ELBE = 'Dresden is the capital of the German state of Saxony. The Elbe river flows through the middle of the city of Dresden and has shaped it for centuries. ' * 3
PAGES = [{'title': 'Dresden', 'url': 'https://example.org/dresden', 'text': ELBE}, {'title': 'Elbe', 'url': 'https://example.com/elbe', 'text': ELBE}]
def item(turn): return next(h for h in call('status')['history'] if h['id'] == turn)
def look(turn, answers, pages=PAGES):
    """The whole way with played hands. Returns (kinds of the steps, all steps, the end)."""
    s = call('look', op='begin', turn=turn); steps = []; words = list(answers)
    while s.get('op') in ('web', 'ask'):
        steps.append(s); s = call('look', op='took', id=s['id'], **({'pages': pages} if s['op'] == 'web' else {'text': words.pop(0)}))
    return [x['op'] for x in steps], steps, s

# ---- the comparison by code: only what is plain ----
same = [('Which river flows through Dresden?', 'The Elbe River flows through Dresden.', 'It is the Elbe, which runs through the middle of the city [1].'), ('Who wrote Faust?', 'Johann Wolfgang von Goethe wrote it.', 'Faust is by Goethe [1].'),
        ('What is the capital of Denmark?', 'Kopenhagen.', 'The capital of Denmark is Copenhagen [2].'), ('When did the Berlin Wall fall?', 'It fell on 9 November 1989.', 'The wall came down in 1989 [1].'), ('How many planets are there?', 'There are 8 planets.', 'Eight, that is 8 planets [1].')]
other = [('Which river flows through Dresden?', 'The Oder River flows through Dresden.', 'It is the Elbe [1].'), ('Who wrote Faust?', 'Friedrich Schiller wrote it.', 'Faust is by Goethe [1].'), ('When did the Berlin Wall fall?', 'It fell in 1991.', 'The wall came down on 9 November 1989 [1].'), ('Wie hoch ist die Zugspitze?', 'Sie ist 2.662 Meter hoch.', 'Die Zugspitze ist 2.962 Meter hoch [1].')]
open_ = [('Why is the sky blue?', 'Because of scattered light.', 'Short waves are scattered more [1].'), ('What is the currency of Poland?', 'The zloty.', 'It is called the Polish zloty [1].'), ('What is the hardest natural material?', 'Diamond is the hardest.', 'Pure carbon as diamond [1].')]
ok([L.compare(*x) for x in same] == ['same'] * len(same), 'the same name or figure is seen in other words, too')
ok([L.compare(*x) for x in other] == ['different'] * len(other), 'another name or figure is seen')
ok([L.compare(*x) for x in open_] == [''] * len(open_), 'the rest is not decided by code')
v = lambda x, w: L.verdict(*x, w)
ok([v(same[0], 'same'), v(other[0], 'different'), v(same[0], 'different'), v(other[0], 'same'), v(open_[0], 'same'), v(open_[0], 'different'), v(same[0], 'unclear'), v(other[0], ''), v(open_[0], None)] == ['fits', 'wrong', 'open', 'wrong', 'fits', 'open', 'open', 'wrong', 'open'],
   'a contradiction the code has found decides; that something fits is only said when her word agrees and the code does not object')

with tempfile.TemporaryDirectory() as d:
    pw = 'Local-test-owner-4821'; b.configure(d); b.set_language('en'); ok(call('create', password=pw, confirm=pw)['unlocked'], 'test owner'); core = b._core; call('convenience_mode', password=pw, required=False, confirmed=True)
    b._model_metadata = (0, {'name': MODEL})          # what the app has told about the model in use
    # ---- web access off: she says that she is not sure, and nothing leaves the phone ----
    call('research_online', enabled=False, confirmed=True); r = say('Which river flows through Leipzig?', 'The river that flows through Leipzig is the Rhine.'); first = r['doubt']['turn']
    ok(r['doubt']['query'] == '' and r['doubt']['alone'] is False and item(first)['unsure'] == r['doubt']['of_ten'] and 'checked' not in item(first), 'with the web off she only says that she is not sure')
    ok('error' in call('look', op='begin', turn=first) and 'checked' not in item(first), 'and she cannot look it up')
    call('research_online', enabled=True, confirmed=True)

    # ---- she was wrong ----
    r = say('Which river flows through Dresden?', 'The river that flows through Dresden is the Oder River.'); t = r['doubt']['turn']; ok(r['doubt']['alone'] is True and r['doubt']['query'] == 'Which river flows through Dresden?' and 1 <= r['doubt']['of_ten'] <= 9 and item(t)['unsure'] == r['doubt']['of_ten'], 'a doubtful fact: she may look it up by herself')
    ok('doubt' not in say('What is the capital of France?', 'The capital of France is Paris.', GOOD) and 'doubt' not in say('Write me a poem about rain', 'Rain falls.'), 'a sure answer and a poem need no look')
    kinds, steps, end = look(t, ['The river that flows through Dresden is the Elbe, which runs through the middle of the city [1].'])
    ok(kinds == ['web', 'ask'] and steps[0]['queries'] == ['Which river flows through Dresden?'] and steps[0]['per_query'] == 3, 'she searches and writes from the pages; another name needs no judge')
    ok(steps[1]['temperature'] == R.WAY['temp'] and steps[1]['think'] == R.WAY['think'] and 'Oder' not in steps[1]['prompt'], 'her first answer does not lead the second one')
    ok(end['end'] == 'wrong' and end['turn'] == t and item(t)['checked'] == {'r': 'wrong', 's': [['Dresden', 'https://example.org/dresden']]}, 'the first answer is marked as wrong, with the page')
    new = item(end['new']); ok(new['question'] == '' and new['looked'] == t and new['answer'].startswith('I looked it up\n\nMy first answer was wrong. The pages say: The river') and 'https://example.org/dresden' in new['answer'] and new['wrote_first'] == b.conversations.LOOKED, 'what is right stands below, with its source')
    asked = 'And which sea does it reach?'; call('ask', text=asked); said = call('native_context', text=asked, budget=6000)['messages']; ok(said[-2] == b.conversations.LOOKED and said[-1].startswith('I looked it up\n\nMy first answer was wrong.'), 'the next question builds on what is right')
    kept = record.rows(core, 'know'); ok([(r['ok'], r['judge'], r['model']) for r in kept] == [(False, 'source', MODEL)], 'her record counts it for this model')
    ok(any('Elbe' in str(f) and 'example.org/dresden' in str(f) for f in call('facts', limit=20)['facts']), 'and she keeps the fact with its source')
    e = call('diary')['entries'][0]; ok(e['kind'] == 'look' and e['came'] and e['what'] == 'Which river flows through Dresden?', 'it stands in the diary: ' + e['name'] + ' · ' + e['came'])
    ok(call('look', op='begin', turn=t)['end'] == 'gone' and call('look', op='begin', turn=end['new'])['end'] == 'gone' and call('look', op='begin', turn=99999)['end'] == 'gone', 'nothing is looked up twice, and only her own doubts')

    # ---- she was right: one line, no second answer ----
    turns = len(call('status')['history']); t = say('Which river flows through Hamburg?', 'The Elbe flows through Hamburg.')['doubt']['turn']; page = [{'title': 'Hamburg', 'url': 'https://example.org/hamburg', 'text': 'Hamburg is a city in the north of Germany. The Elbe flows through Hamburg to the North Sea. ' * 4}]
    kinds, steps, end = look(t, ['The Elbe flows through Hamburg to the North Sea [1].', 'same'], page); ok(end['end'] == 'fits' and 'new' not in end and item(t)['checked']['r'] == 'fits' and len(call('status')['history']) == turns + 1, 'a right answer gets its proof and no second text')
    # ---- the code cannot tell: her model is asked, and an open end stays open ----
    zloty = [{'title': 'Poland', 'url': 'https://example.org/pl', 'text': 'Poland is a country in Europe. The currency of Poland is the zloty, and it is divided into 100 groszy. ' * 4}]
    t = say('What is the currency of Poland?', 'The money there is called the zloty.')['doubt']['turn']
    kinds, steps, end = look(t, ['It is called the Polish zloty [1].', 'different'], zloty); judge = steps[2]
    ok(kinds == ['web', 'ask', 'ask'] and judge['grammar'] == L.WORDS and judge['temperature'] == 0 and 'The money there' in judge['prompt'] and 'Polish zloty' in judge['prompt'], 'she compares both answers herself')
    ok(end['end'] == 'open' and 'wrong' not in item(end['new'])['answer'] and len(record.rows(core, 'know')) == 2, 'an open end is no mark for her record')
    # ---- nothing found ----
    for name, pages, words in (('no page', [], []), ('only an empty page', [{'title': 'x', 'url': 'https://example.org/x', 'text': 'short'}], []), ('an address at home', [{'title': 'x', 'url': 'http://192.168.0.1/x', 'text': ELBE}], []), ('pages that do not say it', PAGES, ['The pages do not say that.']), ('an answer without a page', PAGES, ['It is the Elbe.', 'It is the Elbe.'])):
        t = say('Which river flows through Dresden near the castle?', 'It is the Oder River.')['doubt']['turn']; count = len(call('status')['history']); kinds, steps, end = look(t, words, pages)
        ok(end['end'] == 'nothing' and item(t)['checked'] == {'r': 'nothing'} and len(call('status')['history']) == count, name + ': she says that she found nothing')

    # ---- the conversation: what she found belongs to the question, also when the owner is somewhere else by then ----
    t = say('Which river flows through Dresden today?', 'It is the Oder River.')['doubt']['turn']; s = call('look', op='begin', turn=t); s = call('look', op='took', id=s['id'], pages=PAGES)
    home = call('conversations_list')['active']; call('new_chat', confirmed=True); say('Hello there, how is it going?', 'Fine.'); there = call('conversations_list')['active']; seen = len(call('status')['history'])
    end = call('look', op='took', id=s['id'], text='The Elbe flows through Dresden [1].'); listed = call('conversations_list'); ok(end['end'] == 'wrong' and listed['active'] == there != home and len(call('status')['history']) == seen, 'the open conversation stays as it is')
    back = call('conversation_open', id=home); ok('error' not in back and any(h['id'] == end['new'] for h in call('status')['history']), 'the correction stands in the conversation of the question')
    # ---- stopped, deleted, a wrong step ----
    t = say('Which river flows through Dresden now?', 'It is the Oder River.')['doubt']['turn']; s = call('look', op='begin', turn=t); ok(call('look', op='took', id=s['id'] + 1, pages=PAGES)['end'] == 'gone', 'an old step counts for nothing')
    ok(call('look', op='drop')['end'] == 'stopped' and 'checked' not in item(t) and call('look', op='took', id=s['id'], pages=PAGES)['end'] == 'gone', 'Stop leaves the first answer as it is')
    s = call('look', op='begin', turn=t); ok(s['op'] == 'web', 'she can begin again later'); s = call('look', op='took', id=s['id'], pages=PAGES)
    with core.db() as c: c.execute('DELETE FROM history WHERE id=?', (t,))
    call('look', op='took', id=s['id'], text='The Elbe flows through Dresden [1].'); ok(not L._job or call('look', op='took', id=L._job['n'], text='different')['end'] == 'gone', 'a deleted question gets no answer')
    ok('error' in call('look', op='dance') and 'error' in call('look', op='begin', turn='7') and 'error' in call('look', op='begin'), 'senseless requests are refused')

    # ---- what may leave the phone ----
    call('remember', text='My brother Jonas works at Kelimere Ltd in Dresden.')
    r = say('When was Kelimere founded?', 'Kelimere was founded in 1912.'); ok(r['doubt']['alone'] is False, 'a name from the owner\'s own notes does not leave the phone without a tap')
    ok(say('When was Volvo founded?', 'Volvo was founded in 1950.')['doubt']['alone'] is True, 'other names do')
    for q in ('What is the password of my router?', 'When was Max Muster born, IBAN DE44 5001 0517 5407 3249 31?', 'What does my brother earn?'):
        doubt = say(q, 'It is 1234.').get('doubt'); ok(not doubt or not doubt['query'], 'never sent: ' + q)
    ok(L._proper('Mein Bruder heißt Jonas und wohnt in Weimar.') == {'mein', 'jonas', 'weimar'} or L._proper('Mein Bruder heißt Jonas und wohnt in Weimar.') == {'jonas', 'weimar'}, 'a German noun after an article is no name')

    # ---- the more looks, the more her record counts ----
    ok(L.of_ten(core, 0.5, 'Other model') == 5 and L.of_ten(core, 0.02, 'Other model') == 1 and L.of_ten(core, 0.999, 'Other model') == 9, 'never none and never all of ten')
    for i in range(24): record.note(core, 'know', True, 'source', model='Other model', done=True, text='q%d' % i)
    ok(L.of_ten(core, 0.5, 'Other model') == 9 and L.of_ten(core, 0.5, 'Third model') == 5, 'each model has its own record')

    # ---- German ----
    b.set_language('de'); t = say('Welcher Fluss fließt durch Dresden?', 'Durch Dresden fließt die Oder.')['doubt']['turn']; page = [{'title': 'Dresden', 'url': 'https://example.org/de', 'text': 'Dresden ist die Hauptstadt von Sachsen. Durch Dresden fließt die Elbe, die in Tschechien entspringt. ' * 4}]
    kinds, steps, end = look(t, ['Durch Dresden fließt die Elbe [1].', 'different'], page); ok(end['end'] == 'wrong' and item(end['new'])['answer'].startswith('Ich habe nachgesehen\n\nMeine erste Antwort war falsch. Auf den Seiten steht: Durch Dresden') and steps[0]['line'] == 'Ich schaue nach…', 'in German when the owner chose German')
    ok(call('diary')['entries'][0]['name'] == 'Nachgesehen, ob meine Antwort stimmt', 'the diary, too')

# ---- the window ----
m = java('MainActivity'); body = m[m.index('private void checkMyself('):m.index('private void letLookGo()')]
ok('!d.optBoolean("alone")||emulator()||voiceTurns.active()||!SelfWork.web(this)' in body, 'by herself only when nothing private is in it and the network is one she may use')
ok('waiting.isEmpty()&&resumed' in body and 'busy||closed||!unlocked||!online' in body, 'the owner comes first')
ok('letLookGo()' in m[m.index('private void queueMessage()'):m.index('private void queueMessage()') + 1200] and 'letLookGo()' in m[m.index('private void cancelWork()'):m.index('private void cancelWork()') + 400], 'a message or Stop ends it')
ok("'temperature':{**research.WAY,**way}['temp']" in (ROOT / 'app/src/main/python/native_bridge.py').read_text(encoding='utf-8') and 'way.has("temperature")' in m and 'policy.way(tool.optDouble("temperature")' in m, 'answers from pages are written the way that measured best')
print('update78_look_test: %d checks passed' % n)
