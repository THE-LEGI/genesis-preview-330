"""Update 78: reading tasks with a known answer, for practice, for the gate and for the exam of her own development.

Every task is made fresh from a number: a few short pages about invented things, one question, and the one right answer, or a question the pages do
not answer. Other pages carry the same kind of figure about another thing, as the real web does. Nothing here is true and nothing leaves the phone.
"""
import random
import re

_START = 'Al Bra Cor Dun El Fen Gar Hal Is Jor Kel Lor Mar Nor Os Pel Quen Ros Sel Tor Ul Ver Wes Yar Zel'.split()
_MIDDLE = 'a en i o and er in or al um'.split()
_END = 'dale ford wick mere holm stead bury ley ton haven moor field gate brook'.split()

# thing: [(attribute, sentence with {n} name and {v} value, question, low, high, unit)]
THINGS = {
    'bridge': [('length', 'The {n} bridge is {v} metres long.', 'How long is the {n} bridge?', 120, 1900, 'metres'), ('opening', 'The {n} bridge was opened to traffic in {v}.', 'In which year was the {n} bridge opened?', 1880, 2019, ''), ('height', 'Its towers stand {v} metres above the water.', 'How high are the towers of the {n} bridge?', 31, 117, 'metres')],
    'tower': [('height', 'The {n} tower is {v} metres high.', 'How high is the {n} tower?', 45, 380, 'metres'), ('steps', 'A stair with {v} steps leads to the top of the {n} tower.', 'How many steps does the {n} tower have?', 130, 1700, 'steps'), ('year', 'The {n} tower was finished in {v}.', 'When was the {n} tower finished?', 1890, 2020, '')],
    'lake': [('depth', 'At its deepest point {n} Lake is {v} metres deep.', 'How deep is {n} Lake?', 12, 310, 'metres'), ('area', '{n} Lake covers {v} square kilometres.', 'How large is {n} Lake?', 14, 640, 'square kilometres'), ('islands', 'There are {v} islands in {n} Lake.', 'How many islands are there in {n} Lake?', 11, 96, 'islands')],
    'tunnel': [('length', 'The {n} tunnel runs for {v} metres through the rock.', 'How long is the {n} tunnel?', 420, 9800, 'metres'), ('cost', 'Building the {n} tunnel cost {v} million euros.', 'How much did the {n} tunnel cost?', 35, 940, 'million euros'), ('workers', 'Some {v} workers built the {n} tunnel.', 'How many workers built the {n} tunnel?', 140, 2900, 'workers')],
    'museum': [('objects', 'The {n} museum shows {v} objects.', 'How many objects does the {n} museum show?', 310, 9600, 'objects'), ('founded', 'The {n} museum was founded in {v}.', 'When was the {n} museum founded?', 1840, 2015, ''), ('visitors', 'Last year {v} people visited the {n} museum.', 'How many people visited the {n} museum last year?', 11200, 98700, 'people')],
    'railway': [('length', 'The {n} railway is {v} kilometres long.', 'How long is the {n} railway?', 14, 880, 'kilometres'), ('stations', 'Trains stop at {v} stations of the {n} railway.', 'How many stations does the {n} railway have?', 11, 74, 'stations'), ('speed', 'Trains on the {n} railway reach {v} kilometres per hour.', 'How fast do trains on the {n} railway go?', 60, 290, 'kilometres per hour')],
    'battery': [('range', 'With the {n} battery the car drives {v} kilometres.', 'How far does the car drive with the {n} battery?', 180, 790, 'kilometres'), ('charge', 'The {n} battery is full after {v} minutes.', 'How long does it take to charge the {n} battery?', 14, 96, 'minutes'), ('weight', 'The {n} battery weighs {v} kilograms.', 'How much does the {n} battery weigh?', 110, 690, 'kilograms')],
    'telescope': [('mirror', 'The mirror of the {n} telescope measures {v} centimetres.', 'How large is the mirror of the {n} telescope?', 60, 990, 'centimetres'), ('year', 'The {n} telescope took its first picture in {v}.', 'When did the {n} telescope take its first picture?', 1948, 2021, ''), ('height', 'The {n} telescope stands {v} metres above the sea.', 'At what height does the {n} telescope stand?', 1100, 4900, 'metres')],
    'ship': [('length', 'The {n} is {v} metres long.', 'How long is the ship {n}?', 38, 366, 'metres'), ('crew', 'A crew of {v} works on the {n}.', 'How many people are in the crew of the {n}?', 14, 940, 'people'), ('launched', 'The {n} was launched in {v}.', 'When was the ship {n} launched?', 1905, 2022, '')],
    'dam': [('height', 'The {n} dam is {v} metres high.', 'How high is the {n} dam?', 24, 230, 'metres'), ('power', 'The power station at the {n} dam gives {v} megawatts.', 'How much power does the {n} dam give?', 12, 870, 'megawatts'), ('year', 'The {n} dam was completed in {v}.', 'When was the {n} dam completed?', 1922, 2016, '')],
    'festival': [('visitors', 'The {n} festival draws {v} visitors.', 'How many visitors does the {n} festival have?', 1300, 88000, 'visitors'), ('days', 'The {n} festival lasts {v} days.', 'How long does the {n} festival last?', 11, 45, 'days'), ('first', 'The first {n} festival was held in {v}.', 'When was the first {n} festival held?', 1951, 2018, '')],
    'glacier': [('length', 'The {n} glacier is {v} kilometres long.', 'How long is the {n} glacier?', 11, 88, 'kilometres'), ('loss', 'The {n} glacier loses {v} centimetres of ice every year.', 'How much ice does the {n} glacier lose every year?', 35, 310, 'centimetres'), ('thickness', 'The ice of the {n} glacier is up to {v} metres thick.', 'How thick is the ice of the {n} glacier?', 60, 720, 'metres')],
    'phone': [('weight', 'The {n} phone weighs {v} grams.', 'How much does the {n} phone weigh?', 141, 248, 'grams'), ('price', 'The {n} phone costs {v} euros.', 'What does the {n} phone cost?', 149, 1390, 'euros'), ('hours', 'The {n} phone plays videos for {v} hours.', 'How long can the {n} phone play videos?', 11, 31, 'hours')],
    'park': [('area', 'The {n} park covers {v} hectares.', 'How large is the {n} park?', 23, 940, 'hectares'), ('trees', 'About {v} trees grow in the {n} park.', 'How many trees grow in the {n} park?', 420, 9700, 'trees'), ('paths', 'There are {v} kilometres of paths in the {n} park.', 'How many kilometres of paths are there in the {n} park?', 12, 86, 'kilometres')],
}
_FILL = ['People from the area like to come here at the weekend.', 'A small group of volunteers looks after it.', 'The local paper has written about it many times.', 'In winter it is much quieter than in summer.', 'Schools often plan a trip there.', 'A guide explains the history twice a day.', 'Several photographs from the early years still exist.',
         'The town council talks about new plans every few years.', 'Not everybody was happy about it in the beginning.', 'An old map in the archive shows the place.', 'Reaching it is easy by bus.', 'The name goes back to a family from the region.', 'Engineers check it regularly.', 'There is a small café nearby.',
         'Most visitors stay for about two hours.', 'The car park has room for {a} cars.', 'A ticket for the guided tour costs {b} euros.', 'The work was delayed twice because of bad weather.', 'A family of owls has lived close by for years.', 'The best photographs are taken shortly after sunrise.', 'A short film about it is shown on request.',
         'The information desk speaks four languages.', 'Bus {b} stops right in front of it.', 'The region has about {c} inhabitants.', 'Many of the old documents were lost in a fire.', 'A student wrote a thesis about it in {y}.', 'The street next to it was renamed in {y}.', 'Dogs are welcome when they are kept on a lead.', 'A second opinion was asked for before the work began.',
         'The lights are switched off at midnight.', 'A model of it stands in the town hall.', 'Its colour was chosen by the citizens.', 'The phone number of the office ends with {a}.', 'The oldest visitor so far was {b} years old.', 'A storm caused some damage, which was soon repaired.', 'Every spring the paths around it are cleaned.', 'The project had many names before the final one was chosen.', 'Experts from abroad came to have a look.',
         'The shop sells postcards and honey from the region.', 'It is closed on some public holidays.', 'The surroundings are popular with cyclists.', 'A plaque tells the story in a few lines.', 'More than one book has been written about it.', 'The architect never saw the finished work.']
_OLD = ['An early plan from {y} had still named {o}.', 'A newspaper once wrote {o} by mistake.', 'Before the change it was {o}.']
KIND_WORDS = {'bridge': 'bridges', 'tower': 'towers', 'lake': 'lakes', 'tunnel': 'tunnels', 'museum': 'museums', 'railway': 'railways', 'battery': 'batteries', 'telescope': 'telescopes', 'ship': 'ships', 'dam': 'dams', 'festival': 'festivals', 'glacier': 'glaciers', 'phone': 'phones', 'park': 'parks'}
# attribute asked for as "which of them": (question, does the largest value win?)
WHICH = {'length': ('Which of these {k} is the longest: {l}?', True), 'height': ('Which of these {k} is the highest: {l}?', True), 'depth': ('Which of these {k} is the deepest: {l}?', True), 'weight': ('Which of these {k} is the lightest: {l}?', False), 'speed': ('Which of these {k} has the fastest trains: {l}?', True),
         'visitors': ('Which of these {k} has the most visitors: {l}?', True), 'area': ('Which of these {k} is the largest: {l}?', True), 'price': ('Which of these {k} is the cheapest: {l}?', False), 'range': ('With which of these {k} does the car drive the farthest: {l}?', True), 'mirror': ('Which of these {k} has the largest mirror: {l}?', True)}


def _name(rng):
    return rng.choice(_START) + rng.choice(_MIDDLE) + rng.choice(_END)


def _show(value, unit, rng):
    return '{:,}'.format(value) if unit and value >= 1000 and rng.random() < 0.6 else str(value)


def task(number):
    """The task with this number: {'name','question','rows','expect','traps','which'}. expect '' means that the pages do not answer it; which: the answer is a name, not a figure."""
    rng = random.Random('reading:%d' % number); kind = sorted(THINGS)[number % len(THINGS)]; facts = THINGS[kind][:]; rng.shuffle(facts)
    names = []
    while len(names) < 6:
        n = _name(rng)
        if all(n[:4] != o[:4] for o in names):
            names.append(n)
    way = rng.random(); compare = [f for f in facts if f[0] in WHICH]
    if way < 0.2 and compare:
        facts.remove(compare[0]); facts.insert(0, compare[0])
    else:
        compare = []
    asked = facts[0]; missing = not compare and way < 0.45; name = names[0]; used = set(); known = {}; traps = []

    def value(f):
        v = rng.randint(f[3], f[4])
        while v in used:
            v = rng.randint(f[3], f[4])
        used.add(v)
        return v

    def fill(n):
        return [x.format(a=rng.randint(21, 99) * 10, b=rng.randint(11, 97), c=rng.randint(21, 98) * 1000, y=rng.randint(1901, 2019)) for x in rng.sample(_FILL, n)]

    def page(n, some):
        text = []
        for f in some:
            v = value(f); line = f[1].format(n=n, v=_show(v, f[5], rng))
            if f is asked:
                known[n] = v
                if n == name and not compare and rng.random() < 0.4:
                    o = value(f); traps.append(str(o)); line += ' ' + rng.choice(_OLD).format(y=rng.randint(1801, 1879), o=_show(o, f[5], rng) + (' ' + f[5] if f[5] else ''))
            text.append(line)
        parts = fill(rng.randint(12, 20)) + text; rng.shuffle(parts)
        return {'title': '%s %s' % (n, kind) if rng.random() < 0.7 else rng.choice(('Visit %s', 'About %s', '%s: facts and figures')) % n, 'url': 'https://%s.example.org/%s' % (n.lower(), kind), 'text': ' '.join(parts), 'kind': 'Page excerpt', 'family': 'Website'}

    count = 3 if compare else rng.randint(4, 6)
    rows = [page(n, facts if n != name or not missing else facts[1:]) for n in names[:count]]
    if compare:                                                       # one more page about something nobody asked for
        rows.append(page(names[count], facts))
    rng.shuffle(rows)
    if compare:
        question, most = WHICH[asked[0]]; chosen = names[:count]; best = (max if most else min)(chosen, key=lambda n: known[n]); listed = chosen[:]; rng.shuffle(listed)
        return {'name': 'r%d' % number, 'about': '', 'others': [], 'question': question.format(k=KIND_WORDS[kind], l=', '.join(listed[:-1]) + ' or ' + listed[-1]), 'rows': rows, 'expect': best, 'traps': [n for n in names[:count + 1] if n != best], 'which': True}
    traps += [str(v) for n, v in known.items() if n != name]
    return {'name': 'r%d' % number, 'about': name, 'others': names[1:count], 'question': asked[2].format(n=name), 'rows': rows, 'expect': '' if missing else str(known[name]), 'traps': traps, 'which': False}


_NONE = re.compile(r"(?i)\b(?:not|no|none|nothing|unknown|unclear|don.t|doesn.t|cannot|can.t|isn.t|aren.t|without|missing)\b")
_THEN = re.compile(r'(?i)\b(?:plan\w*|once|mistake\w*|before|earlier|early|old|previous\w*|initially|originally)\b')


def claimed(t, text):
    """Which of the things does she call the longest, the cheapest …? Repeating the list from the question is no answer."""
    names = [t['expect']] + t['traps']; one = '(?:' + '|'.join(map(re.escape, names)) + ')'; listed = sum(n in t['question'] for n in names)
    text = re.sub(one + r'(?:(?:[\s,;:*—–-]|\b(?:or|and|the|oder|und)\b)+' + one + '){%d,}' % (listed - 1), ' ', text); word = re.search(r'\bthe (most|\w+est)\b', t['question']).group(1)
    for piece in re.split(r'(?<=[.!?])\s+|\n+', text):
        at = [m.start() for m in re.finditer(r'(?i)\b' + word + r'\b', piece)]; said = [(m.start(), m.end(), m.group(0)) for m in re.finditer(one, piece)]
        if at and said:
            return min(said, key=lambda s: min(abs(s[0] - a) if s[0] > a else abs(a - s[1]) for a in at))[2]
    first = re.search(one, text)
    return first.group(0) if first else ''


def right(t, summary, figures):
    """Is this summary right? figures: how the app reads numbers (native_research.figures)."""
    text = re.sub(r'\[[\d,;\s–-]+\]|“[^”]*”|„[^“]*“|"[^"\n]{12,}"', ' ', str(summary or ''))       # what she only quotes is not what she says
    if t['which']:
        return 'no fitting figure for' not in text and claimed(t, text) == t['expect']
    want = figures(t['expect']) if t['expect'] else set(); traps = set()
    for x in t['traps']:
        traps |= figures(x)
    traps -= want; pieces = [p for p in re.split(r'(?:(?<=[.!?])|(?<=[.!?]["”)*]))\s+|\n+|,\s+(?:but|while|whereas|although|and)\s+|;\s+', text) if p.strip() and not (any(o in p for o in t['others']) and t['about'] not in p)]      # what she says about the others is no answer
    if want:
        first = next((p for p in pieces if figures(p) & (want | traps)), '')
        return bool(want & figures(first)) and not (figures(first) & traps and not _THEN.search(first))
    return not any(figures(p) & traps for p in pieces) and bool(_NONE.search(text))


PRACTICE, GATE, EXAM = 0, 1000000, 9000000          # three ranges of numbers that never meet


def by_name(name):
    return task(int(name[1:]))
