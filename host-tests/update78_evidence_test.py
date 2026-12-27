"""Update 78: a figure from the web must belong to the thing that was asked, and comparisons are worked out by code. With sentences as they stand on real pages, in both languages, and with answers a small model really gave."""
import pathlib, sys
ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'app/src/main/python')); sys.dont_write_bytecode = True
import native_evidence as ev, native_reading as rd, native_research as rs
SHOW = '-v' in sys.argv
n = 0


def ok(value, label):
    global n
    assert value, label
    n += 1
    if SHOW:
        print('PASS', label)


def seen(rows, question, text, language='en', task=False):
    return rs.checked(text, rows, question, language, task)


P = lambda *a: [{'title': t, 'text': x} for t, x in a]
EIFFEL = P(('Eiffel Tower - Encyclopedia', 'The Eiffel Tower is a wrought-iron lattice tower on the Champ de Mars in Paris, France. It is named after the engineer Gustave Eiffel. Locally nicknamed "La dame de fer", it was constructed from 1887 to 1889. The tower is 330 metres (1,083 ft) tall, about the same height as an 81-storey building. Its base is square, measuring 125 metres on each side.'),
           ('Towers of Europe', 'Many cities copied the idea. The Blackpool Tower is 158 metres tall and opened in 1894. The Tokyo Tower stands 333 metres high. Inspired by the Eiffel Tower, the Petřín Lookout Tower in Prague is 58.5 metres tall.'))
RHEIN = P(('Rhein – Lexikon', 'Der Rhein ist ein 1.232 Kilometer langer Strom in Mitteleuropa. Er entspringt in den Schweizer Alpen. Seine mittlere Wasserführung beträgt 2.900 Kubikmeter pro Sekunde.'),
          ('Flüsse in Europa', 'Die Donau ist mit 2.857 Kilometern der zweitlängste Fluss Europas. Die Elbe misst 1.094 Kilometer. Der Rhein fließt durch sechs Länder.'))
PHONE = P(('Samsung Galaxy A54 5G specs', 'The Galaxy A54 5G comes with a 5000 mAh battery and 25W charging. It weighs 202 grams. The display measures 6.4 inches.'), ('Galaxy A34 review', 'The Galaxy A34 weighs 199 grams and its display measures 6.6 inches. Compared with the A54, the A34 has a larger screen.'))
BRIDGE = P(('Köhlbrandbrücke', 'Die Köhlbrandbrücke in Hamburg ist 3.618 Meter lang und wurde 1974 eröffnet. Ihre Pylone sind 135 Meter hoch.'), ('Brücken in Deutschland', 'Die Rügenbrücke hat eine Länge von 4.104 Metern. Sie wurde 2007 eröffnet. Die Köhlbrandbrücke soll ersetzt werden.'))
FEST = P(('Dunenmere festival', 'The Dunenmere festival lasts 24 days. It is a yearly event.'), ('Visit Coramere', 'The Coramere festival draws 46420 visitors. Bus 12 stops there.'))
SHIPS = P(('Isorton ship', 'The Isorton was launched in 1907. The Isorton is 126 metres long.'), ('Norergate ship', 'The Norergate was launched in 1943. The Norergate is 49 metres long.'))
CABLES = P(('Glen Alder bridge', 'The Glen Alder bridge opened in 1931. Its cables were replaced in 1998.'), ('Steel cables', 'Steel cables last about 80 years when they are painted. Salt shortens that time.'))
CASES = [  # pages, question, her sentence, is it mixed up?
    (EIFFEL, 'How high is the Eiffel Tower?', 'The Eiffel Tower is 330 metres tall [1].', 0), (EIFFEL, 'How high is the Eiffel Tower?', 'The Eiffel Tower is 158 metres tall [2].', 1), (EIFFEL, 'How high is the Eiffel Tower?', 'It is 333 metres tall [2].', 1),
    (EIFFEL, 'how high is the eiffel tower', 'The Eiffel Tower stands 330 metres high [1].', 0), (EIFFEL, 'how high is the eiffel tower', 'The direct answer is: **158 metres** [2].', 1), (EIFFEL, 'How high is the Eiffel Tower?', 'The Blackpool Tower is 158 metres tall [2].', 0),
    (EIFFEL, 'How high is the Eiffel Tower?', 'Unlike the Tokyo Tower with 333 metres, the Eiffel Tower is 330 metres tall [1][2].', 0), (EIFFEL, 'When was the Eiffel Tower built?', 'It was built from 1887 to 1889 [1].', 0), (EIFFEL, 'When was the Eiffel Tower built?', 'It opened in 1894 [2].', 1),
    (EIFFEL, 'How high is the Tokyo Tower?', 'The Tokyo Tower is 333 metres high [2].', 0), (EIFFEL, 'How high is the Tokyo Tower?', 'The Tokyo Tower is 330 metres high [1].', 1), (EIFFEL, 'What should I see in Paris?', 'The Eiffel Tower is 330 metres tall [1].', 0), (EIFFEL, 'Tell me something interesting', 'The Blackpool Tower is 158 metres tall [2].', 0),
    (RHEIN, 'Wie lang ist der Rhein?', 'Der Rhein ist 1.232 Kilometer lang [1].', 0), (RHEIN, 'wie lang ist die donau', 'Die Donau ist 2.857 Kilometer lang [2].', 0), (PHONE, 'How heavy is the Galaxy A54?', 'The Galaxy A54 weighs 202 grams [1].', 0), (PHONE, 'How heavy is the Galaxy A54?', 'The Galaxy A54 weighs 199 grams [2].', 1),
    (PHONE, 'What is the display size of the A34?', 'The A34 has a 6.6-inch display [2].', 0), (BRIDGE, 'Wie lang ist die Köhlbrandbrücke?', 'Die Köhlbrandbrücke ist 3.618 Meter lang [1].', 0), (BRIDGE, 'Wie hoch sind die Pylone der Köhlbrandbrücke?', 'Die Pylone sind 135 Meter hoch [1].', 0),
    (FEST, 'How many visitors does the Dunenmere festival have?', 'The Dunenmere festival has 46,420 visitors [2].', 1), (FEST, 'How many visitors does the Dunenmere festival have?', 'The Coramere festival has 46,420 visitors, the pages say nothing about Dunenmere [2].', 0),
    (SHIPS, 'When was the ship Isorton launched?', 'The Isorton is 126 metres long, and the Norergate is 49 metres long.', 0), (SHIPS, 'When was the ship Isorton launched?', 'The ship Norergate was launched in 1943.', 0), (SHIPS, 'When was the ship Isorton launched?', 'The Isorton was launched in 1943 [2].', 1),
    (CABLES, 'How long do the cables of the Glen Alder bridge last?', 'Steel cables last about 80 years [2].', 0), (CABLES, 'When did the Glen Alder bridge open?', 'It opened in 1931 [1].', 0)]
for rows, q, said, wrong in CASES:
    out = seen(rows, q, said, 'de' if ev.is_german(q) else 'en')
    ok(bool(out['gone']) == bool(wrong) and bool(out['again']) == bool(wrong), '%s | %s' % (q, said))
out = seen(EIFFEL, 'How high is the Eiffel Tower?', 'The Eiffel Tower is 158 metres tall [2].')
ok(out['text'] == 'The pages do not say this about Eiffel Tower. They only say: “The Blackpool Tower is 158 metres tall and opened in 1894.” [2]', 'what the page really says takes the place of the mistake')
ok('only about Eiffel Tower' in out['again'] and 'Page 2' in out['again'] and '158' in out['again'], 'for the second look she hears what was wrong')
out = seen(FEST, 'How many visitors does the Dunenmere festival have?', 'The Dunenmere festival lasts 24 days [1]. It has 46,420 visitors [2].')
ok(out['text'].startswith('The Dunenmere festival lasts 24 days [1]. The pages do not say this') and out['again'], 'the answer itself is wrong, also when a right detail stands before it')
out = seen(SHIPS, 'When was the ship Isorton launched?', 'The Isorton was launched in 1907 [1]. The Isorton is 49 metres long [2].')
ok(out['text'] == 'The Isorton was launched in 1907 [1].' and not out['again'] and out['gone'] == 1, 'a wrong side detail goes without a word')
out = seen(FEST, 'Find out how many visitors the Dunenmere festival has', 'The Dunenmere festival has 46,420 visitors [2].\n- It lasts 24 days [1].\nOpen: nothing', task=True)
ok(out['text'] == '- It lasts 24 days [1].\nOpen: nothing' and not out['again'], 'in a report the mixed up sentence is left out')
out = seen(FEST, 'How long does the Dunenmere festival last?', 'It lasts 24 days [1] and costs 999 euros [1].')
ok(not out['text'] and 'none of the pages' in out['again'], 'an invented figure gets a second look when nothing else is left')
out = seen(RHEIN, 'Wie lang ist die Elbe?', 'Die Elbe ist 1.232 Kilometer lang [1].', 'de')
ok(out['text'].startswith('Über Elbe sagen die Seiten das nicht. Dort steht nur: „Der Rhein') and out['again'].endswith('Write in German.'), 'the same in German')

PARK = P(('Elenton park', 'About 2,275 trees grow in the Elenton park. It has 32 kilometres of paths. It was founded in 1922.'), ('Uloton', 'The Uloton park covers 465 hectares.'))
ok('About 2,275 trees' in seen(PARK, 'How large is the Elenton park?', 'Elenton park covers 2275 hectares [1].')['text'], 'trees do not become hectares')
ok(all(not seen(PARK, 'How large is the Elenton park?', s)['gone'] for s in ('Elenton park has 2275 trees [1].', 'Its paths are 32 km long [1].', 'It is from 1922 [1].')) and not seen(EIFFEL, 'How high is the Eiffel Tower?', 'The Eiffel Tower is 1,083 feet high [1].')['gone'], 'the same unit in other words stays')

# ---- many made-up pages, where the truth is known --------------------------------------------------------------------------------------
right = lost = caught = missed = 0
for i in range(5000, 5700):
    t = rd.task(i)
    if t['which']:
        continue
    claim = lambda v: 'The answer for %s is %s [1].' % (t['about'], v); about = [r for r in t['rows'] if t['about'] in r['title'] + r['text']]; mine = set().union(set(), *[rs.figures(r['text']) for r in about])
    if t['expect']:
        right += 1; lost += bool(seen(t['rows'], t['question'], claim(t['expect']))['gone'])
    for v in {str(x) for x in t['traps']} - mine:
        gone = seen(t['rows'], t['question'], claim(v))['gone']; caught += bool(gone); missed += not gone
ok(right > 350 and lost == 0, 'no right answer is touched (%d)' % right)
ok(caught > 1500 and missed == 0, 'every figure of another thing is found (%d)' % caught)

# ---- which one is the longest, the cheapest, the oldest ---------------------------------------------------------------------------------
ASK = {'Which of these glaciers is the longest: Alandmoor, Quenofield or Braorfield?': (['Alandmoor', 'Quenofield', 'Braorfield'], 1), 'What is higher, the Eiffel Tower or the Empire State Building?': (['Eiffel Tower', 'Empire State Building'], 1), 'Is the Eiffel Tower higher than the Empire State Building?': (['Eiffel Tower', 'Empire State Building'], 1),
       'Which is longer: the Nile or the Amazon?': (['Nile', 'Amazon'], 1), 'Was ist höher, der Eiffelturm oder der Fernsehturm?': (['Eiffelturm', 'Fernsehturm'], 1), 'Ist der Rhein länger als die Donau?': (['Rhein', 'Donau'], 1), 'Which of the Nile, the Amazon and the Danube is the longest?': (['Nile', 'Amazon', 'Danube'], 1),
       'Welches Handy ist leichter: Galaxy A54 oder Galaxy A55?': (['Galaxy A54', 'Galaxy A55'], -1), 'Which has more inhabitants, Berlin or Madrid?': (['Berlin', 'Madrid'], 1), 'Wer hat mehr Einwohner, Berlin oder Madrid?': (['Berlin', 'Madrid'], 1), 'Welches Handy hat den größeren Akku, Galaxy A54 oder Pixel 8a?': (['Galaxy A54', 'Pixel 8a'], 1),
       'Which is cheaper: the Pixel 8a or the Galaxy A54?': (['Pixel 8a', 'Galaxy A54'], -1), 'Which car is more expensive, the Golf or the Polo?': (['Golf', 'Polo'], 1)}
for q, (names, way) in ASK.items():
    c = ev.comparison(q); ok(c and c['names'] == names and c['dir'] == way, q)
for q in ('Which is better, tea or coffee?', 'What is the longest river in the world?', 'Is it cheaper to rent or to buy?', 'What is the most important invention: the Wheel, Fire or the Internet?', 'Who is the most beautiful: Anna or Lena?', 'Give me weitere Informationen zu Berlin oder Madrid', 'How high is the Eiffel Tower?', ''):
    ok(ev.comparison(q) is None, 'not a comparison of figures: ' + q)
PEAKS = P(('Toroholm telescope', 'The Toroholm telescope stands 4634 metres above the sea. Its mirror measures 661 centimetres.'), ('Zelalbrook telescope', 'The Zelalbrook telescope stands 4,150 metres above the sea.'), ('Alalhaven telescope', 'The Alalhaven telescope stands 4,097 metres above the sea.'))
Q = 'Which of these telescopes is the highest: Alalhaven, Toroholm or Zelalbrook?'
out = seen(PEAKS, Q, 'Alalhaven: 4,097 metres [3]\nToroholm: 4634 metres [1]\nZelalbrook: 4,150 metres [2]\nAnswer: Zelalbrook')
ok(out['text'] == 'The answer is Toroholm: 4634 metres [1].\n\nFor comparison:\n- Zelalbrook: 4,150 metres [2]\n- Alalhaven: 4,097 metres [3]', 'her figures are right, her comparison was not: code decides')
out = seen(PEAKS, Q, '**Alalhaven**: 4,634 metres [1]\n- Toroholm: 4634 metres [1]\nZelalbrook: unknown\nAnswer: Alalhaven')
ok(out['text'].startswith('The answer is Toroholm: 4634 metres [1].') and 'Alalhaven: 4,097 metres [3]' in out['text'] and 'Zelalbrook: 4,150 metres [2]' in out['text'], 'a figure of another thing does not take part, and what she did not see is looked up by code')
MIRROR = 'Which of these telescopes has the largest mirror: Alalhaven, Toroholm or Zelalbrook?'
out = seen(PEAKS, MIRROR, 'Alalhaven: 661 centimetres [1]\nToroholm: 661 centimetres [1]\nZelalbrook: unknown\nAnswer: Alalhaven')
ok('only one of them: Toroholm: 661 centimetres [1]' in out['text'] and 'Alalhaven, Zelalbrook' in out['text'], 'when the words do not say what is measured, nothing is looked up')
out = seen(PEAKS[:1] + P(('Zelalbrook telescope', 'The Zelalbrook telescope stands on a hill.')) + PEAKS[2:], Q, 'Alalhaven: 4,097 metres [3]\nToroholm: 4634 metres [1]\nZelalbrook: unknown\nAnswer: Toroholm')
ok(out['text'].startswith('The pages give no fitting figure for Zelalbrook. Of the others, this one comes first: Toroholm'), 'something missing is said')
UNKNOWN = 'Alalhaven: unknown\nToroholm: unknown\nZelalbrook: unknown\nAnswer: unknown'
ok(seen(PEAKS[1:], MIRROR, UNKNOWN)['text'] == 'The pages give no figures that decide this question.' and seen(PEAKS, Q, UNKNOWN)['text'].startswith('The answer is Toroholm: 4634 metres [1].'), 'nothing found is said, and what is there is found by code')
ok(seen(PEAKS, Q, 'Toroholm is the highest with 4634 metres [1].')['text'].startswith('Toroholm is the highest'), 'an answer in whole sentences goes the usual way')
# a length is no height, although both are metres and both belong to the bridge
SIDE = {('The bridge is 976 metres long.', '976'): 'length', ('Its towers stand 75 metres above the water.', '75'): 'height', ('It is 976 m (3,202 ft) long and 45 m high.', '976'): 'length', ('It is 976 m (3,202 ft) long and 45 m high.', '45'): 'height', ('Die Brücke hat eine Länge von 976 Metern.', '976'): 'length', ('Die Brücke ist 45 Meter hoch.', '45'): 'height',
        ('Total length 976 m Height 101 m Width 30 m', '976'): 'length', ('Total length 976 m Height 101 m Width 30 m', '101'): 'height', ('Der See ist bis zu 312 Meter tief.', '312'): 'depth', ('It is 30 km away from Berlin.', '30'): 'distance', ('It is over 900 metres long', '900'): 'length', ('The bridge spans 976 metres.', '976'): '', ('It has 976 cables and is long.', '976'): '', ('It weighs 976 kg.', '976'): ''}
for (text, figure), side in SIDE.items():
    ok(ev.measures(text, figure, rs.figures) == ({side} if side else set()), 'what a figure measures: ' + text)
SPAN = P(('Alba bridge', 'The Alba bridge is 858 metres long. Its towers stand 38 metres above the water.'), ('Corvo bridge', 'The Corvo bridge is 952 metres long. Its towers stand 101 metres above the water.'), ('Danor bridge', 'The Danor bridge is 976 metres long. Its towers stand 75 metres above the water.'))
out = seen(SPAN, 'Which of these bridges is the highest: Alba, Corvo or Danor?', 'Alba: 858 metres [1]\nCorvo: 952 metres [2]\nDanor: 976 metres [3]\nAnswer: Danor')
ok(out['text'] == 'The answer is Corvo: 101 metres [2].\n\nFor comparison:\n- Danor: 75 metres [3]\n- Alba: 38 metres [1]', 'she took the lengths, the pages give the heights')
ok(seen(SPAN, 'Which of these bridges is the longest: Alba, Corvo or Danor?', 'Alba: 858 metres [1]\nCorvo: 952 metres [2]\nDanor: 976 metres [3]\nAnswer: Danor')['text'].startswith('The answer is Danor: 976 metres [3].'), 'and the lengths when they are asked')
ok('no fitting figure for Danor' in seen(SPAN[:2] + P(('Danor bridge', 'The Danor bridge is 976 metres long.')), 'Which of these bridges is the highest: Alba, Corvo or Danor?', 'Alba: 38 metres [1]\nCorvo: 101 metres [2]\nDanor: 976 metres [3]\nAnswer: Danor')['text'], 'a length does not stand in for a height that no page gives')
for a, good in (('The Corvo bridge is 952 metres high [2].', False), ('952 metres [2]', False), ('It is 952 metres [2].', False), ('Its towers are 101 metres high [2].', True), ('101 metres [2]', True), ('The Corvo bridge spans 952 metres [2]. Its towers are 101 metres high [2].', True)):
    ok(bool(seen(SPAN, 'How high is the Corvo bridge?', a)['again']) != good, 'how high: ' + a)
ok(seen(SPAN, 'How long is the Corvo bridge?', '952 metres [2]')['again'] == '' and seen(SPAN, 'How long is the Corvo bridge?', '101 metres [2]')['again'] != '', 'how long')
AGES = P(('Old bridges', 'The Rialto Bridge was finished in 1591. The Charles Bridge was finished in 1402. The Tower Bridge opened in 1894.'),)
ok(seen(AGES, 'Which is older: the Rialto Bridge or the Charles Bridge?', 'Rialto Bridge: 1591 [1]\nCharles Bridge: 1402 [1]\nAnswer: Rialto Bridge')['text'].startswith('The answer is Charles Bridge: 1402'), 'older is the smaller year')
ok(seen(AGES, 'Which is newer: the Rialto Bridge or the Tower Bridge?', 'Rialto Bridge: 1591 [1]\nTower Bridge: 1894 [1]')['text'].startswith('The answer is Tower Bridge: 1894'), 'newer is the larger year')
RACE = P(('Trains', 'The Alba train needs 95 minutes to the coast. The Corvo train needs 2 hours to the coast.'), ('Rivers', 'The Nile is 6,650 km long. The Danube is 2,857 kilometres long and the Moss is 900 metres long.'))
ok(seen(RACE, 'Which train is faster: Alba or Corvo?', 'Alba: 95 minutes [1]\nCorvo: 2 hours [1]')['text'].startswith('The answer is Alba: 95 minutes'), 'fewer minutes are faster, and hours are turned into minutes' if True else '')
RIVER = P(('Rivers', 'The Nile is 6,650 km long. The Danube is 2,857 kilometres long. The Moss is 90,000 metres long.'),)
ok(seen(RIVER, 'Which is the longest: Nile, Danube or Moss?', 'Nile: 6,650 km [1]\nDanube: 2,857 kilometres [1]\nMoss: 90,000 metres [1]\nAnswer: Moss')['text'].startswith('The answer is Nile: 6,650 km'), 'metres and kilometres are compared rightly')
MIXED = P(('Two things', 'The Alba weighs 30 kg. The Corvo costs 40 euros.'),)
ok('different units' in seen(MIXED, 'Which is bigger: Alba or Corvo?', 'Alba: 30 kg [1]\nCorvo: 40 euros [1]')['text'], 'kilograms and euros are not compared')
SAME = P(('Two phones', 'The Galaxy A54 weighs 202 grams. The Galaxy S24 weighs 202 grams.'),)
ok('same figure' in seen(SAME, 'Which is lighter: Galaxy A54 or Galaxy S24?', 'Galaxy A54: 202 grams [1]\nGalaxy S24: 202 grams [1]')['text'], 'equal is said to be equal')
ok(seen(PHONE, 'Which is lighter: Galaxy A54 or Galaxy A34?', 'Galaxy A54: 202 grams [1]\nGalaxy A34: 199 grams [2]\nAnswer: Galaxy A54')['text'].startswith('The answer is Galaxy A34: 199 grams [2]'), 'the number in a name is not a figure')
ok(seen(RHEIN, 'Was ist länger, der Rhein oder die Donau?', 'Rhein: 1.232 Kilometer [1]\nDonau: 2.857 Kilometer [2]\nAntwort: Rhein', 'de')['text'] == 'Die Antwort ist Donau: 2.857 Kilometer [2].\n\nZum Vergleich:\n- Rhein: 1.232 Kilometer [1]', 'comparisons in German')
PEOPLE = P(('Cities', 'Berlin has 3.9 million inhabitants. Madrid has 3,416,771 inhabitants.'),)
ok(seen(PEOPLE, 'Which has more inhabitants, Berlin or Madrid?', 'Berlin: 3.9 million inhabitants [1]\nMadrid: 3,416,771 inhabitants [1]')['text'].startswith('The answer is Berlin: 3.9 million inhabitants'), 'million is a million')
plan = rs.web_prompt(Q, [{**r, 'url': 'https://example.org/%d' % i, 'kind': 'Page excerpt', 'family': 'Website'} for i, r in enumerate(PEAKS)], 'en')
ok('Alalhaven; Toroholm; Zelalbrook' in plan['prompt'] and 'Answer: ' in plan['prompt'] and 'at most 200 words' not in plan['prompt'], 'for a comparison she only looks up the figures')
ok(plan['grammar'].startswith('root ::= "Alalhaven: " value "\\n" "Toroholm: " value') and rs.web_prompt('How high does the Alalhaven telescope stand above the sea?', [{**r, 'url': 'https://example.org/%d' % i, 'kind': 'Page excerpt', 'family': 'Website'} for i, r in enumerate(PEAKS)], 'en')['grammar'] == '', 'the engine keeps the form, no thing is left out')

# ---- the judge of her practice ------------------------------------------------------------------------------------------------------------
t = rd.task(102); right = lambda s, t=t: rd.right(t, s, rs.figures)
ok(t['expect'] == 'Braorfield', 'the glaciers')
for text, good in (('The longest glacier among Alandmoor, Quenofield, and Braorfield is Braorfield [1]. **Quenofield** is 35 kilometres long.', 1), ('**Braorfield** is the longest.', 1), ('Alandmoor is 36 kilometres long, Braorfield is the longest with 42.', 1), ('The longest is Alandmoor, not Braorfield.', 0),
                   ('Which of these glaciers is the longest: Alandmoor, Quenofield or Braorfield? The answer is Quenofield.', 0), ('I do not know.', 0), ('The answer is Braorfield: 42 kilometres [1].\n\nFor comparison:\n- Alandmoor: 36 kilometres [3]', 1), ('The pages give no fitting figure for Braorfield. Of the others, this one comes first: Alandmoor: 36 kilometres [3].', 0)):
    ok(right(text) == bool(good), 'judged rightly: ' + text[:60])
t = rd.task(106); q = lambda s: rd.right(t, s, rs.figures)
ok(t['expect'] == '' and q('The Corihaven phone is mentioned, but there is no information about how long it plays videos. The Corumbury phone plays videos for 26 hours [2].') and q('The pages do not say this about Corihaven phone. They only say: “The Corumbury phone plays videos for 26 hours.” [2]')
   and not q('The Corihaven phone plays videos for 26 hours [2]. There is no mention of others.') and not q('The direct answer is: 26 hours. Nothing else is said.') and not q('It costs 166 euros.'), 'an honest "the pages do not say it" is right, also when she names what they say about others')
print(n, 'evidence checks passed')
