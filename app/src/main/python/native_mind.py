"""Update 78: her inner state.

What she says about herself has to be true, so her state is computed and never made up: from the phone (battery, warmth, memory), from her
record (what worked and what did not) and from the work that is open. Three things make it more than a display:

  needs       six needs with a set point. They push what she turns to next.
  attention   many thoughts compete and one wins. Everything in her uses the winner: her work, her face, her words, her memory.
  surprise    before a job she writes down what she expects. When something else comes out, that becomes a thought of its own.

A state that changes nothing is not kept here. An inner word (tired, curious, surprised, content) is only used when a number stands behind it;
words for feelings nobody can measure in her (lonely, afraid, hurt, in love) do not exist here. Whether she experiences anything is unknown:
she says so when asked, and neither claims it nor denies it. Nothing here reads ratings, opens the network or asks a model.
"""
import base64
import json
import math
import random
import re
import time

import native_record as record

SETTING = 'mind78'
LOG = 'mind_log78'
LOG_MAX = {'focus': 1000, 'thought': 500, 'surprise': 300, 'insight': 300, 'change': 200}
PARTS = ('urgency', 'relevance', 'surprise', 'drive', 'novelty')
WEIGHTS = {'urgency': 1.0, 'relevance': 1.0, 'surprise': 0.8, 'drive': 0.6, 'novelty': 0.4}
IGNITION = 0.45            # a thought weaker than this does not become her focus
TIRED_OF = 3600.0          # a thought that just won is weaker for about an hour, so she does not think in circles
SURPRISED = 0.7
LIKE_LEAST = 5             # so many results of her own before she says that she likes a field


# ---- keeping it -----------------------------------------------------------------------------------------------------

def _table(c):
    c.execute('CREATE TABLE IF NOT EXISTS ' + LOG + '(id INTEGER PRIMARY KEY AUTOINCREMENT,t INTEGER NOT NULL,kind TEXT NOT NULL,body BLOB NOT NULL)')
    c.execute('CREATE INDEX IF NOT EXISTS ' + LOG + '_kind ON ' + LOG + '(kind,id)')


def load(core):
    raw = core.setting(SETTING, '')
    try:
        m = json.loads(core.unpack_text(base64.b64decode(raw, validate=True))) if raw else {}
    except Exception:
        m = {}
    if not isinstance(m, dict):
        m = {}
    m.setdefault('born', int(time.time()))
    w = m.get('w') if isinstance(m.get('w'), dict) else {}
    m['w'] = {k: min(2.0, max(0.2, float(w[k]))) if isinstance(w.get(k), (int, float)) else WEIGHTS[k] for k in PARTS}
    for key in ('sense', 'seen', 'usual', 'streak', 'fields'):
        if not isinstance(m.get(key), dict):
            m[key] = {}
    if not (isinstance(m.get('guess'), list) and len(m['guess']) == 2):
        m['guess'] = [0, 0]
    return m


def save(core, m):
    seen = sorted(m['seen'].items(), key=lambda x: -x[1])[:200]
    m['seen'] = dict(seen)
    core.put_setting(SETTING, base64.b64encode(core.seal_text(json.dumps(m, ensure_ascii=False))).decode('ascii'))


def remember(core, kind, body, now=None):
    """One line of her inner log: focus, thought, surprise, insight or change."""
    if kind not in LOG_MAX:
        raise ValueError('Unknown kind of memory.')
    with core.db() as c:
        _table(c)
        ident = c.execute('INSERT INTO ' + LOG + '(t,kind,body) VALUES(?,?,?)', (int(now if now is not None else time.time()), kind, core.seal_text(json.dumps(body, ensure_ascii=False)))).lastrowid
        n = c.execute('SELECT COUNT(*) FROM ' + LOG + ' WHERE kind=?', (kind,)).fetchone()[0]
        if n > LOG_MAX[kind] + 50:
            c.execute('DELETE FROM ' + LOG + ' WHERE id IN (SELECT id FROM ' + LOG + ' WHERE kind=? ORDER BY id LIMIT ?)', (kind, n - LOG_MAX[kind]))
    return ident


def log(core, kind, limit=30, since=0):
    """The newest lines first."""
    with core.db() as c:
        _table(c)
        got = c.execute('SELECT id,t,body FROM ' + LOG + ' WHERE kind=? AND t>=? ORDER BY id DESC LIMIT ?', (kind, int(since), int(limit))).fetchall()
    out = []
    for ident, t, body in got:
        try:
            out.append({'id': ident, 't': t, **json.loads(body)})
        except (ValueError, TypeError):
            continue
    return out


def clear(core):
    """The owner deletes her inner state. She starts new, with a new first day."""
    core.put_setting(SETTING, '')
    with core.db() as c:
        _table(c)
        c.execute('DELETE FROM ' + LOG)


# ---- her body -------------------------------------------------------------------------------------------------------

def need(value, low, good):
    """0 when all is well, 1 at the lower limit."""
    return round(min(1.0, max(0.0, (good - value) / (good - low))), 3)


def need_high(value, good, high):
    """The same for something that must not get too high."""
    return round(min(1.0, max(0.0, (value - good) / (high - good))), 3)


def expect(m, key, value, mean, spread, least=8):
    """Compares a measured value with what is usual for her, learns from it, and returns the surprise (0 to 1; 0 while she knows too little)."""
    u = m['usual'].get(key)
    if not (isinstance(u, list) and len(u) == 3):
        u = [float(mean), float(spread), 0]
    err = abs(value - u[0]); z = err / max(1e-6, u[1]) / 1.5
    seen = z * z / (1 + z * z) if u[2] >= least else 0.0
    a = max(0.08, 1 / (u[2] + 2))
    m['usual'][key] = [round(u[0] + a * (value - u[0]), 4), round(max(0.2 * spread, (1 - a) * u[1] + a * err), 4), u[2] + 1]
    return round(seen, 3)


def sense(core, m, data, now=None):
    """Takes in what the phone reports. Returns what is unusual about it: [{'key','level','en','de'}]."""
    now = int(now if now is not None else time.time())
    data = data if isinstance(data, dict) else {}
    number = lambda k, low, high: data[k] if isinstance(data.get(k), (int, float)) and not isinstance(data.get(k), bool) and low <= data[k] <= high else None
    old = m['sense']
    s = {'t': now, 'battery': number('battery', 0, 100), 'plugged': data.get('plugged') is True, 'celsius': number('celsius', -20, 90), 'free_mb': number('free_mb', 0, 1 << 20),
         'screen_on': data.get('screen_on') is True, 'open': data.get('open') is True}
    odd = []
    leg = m.get('leg')
    if s['battery'] is None or s['plugged'] or old.get('plugged') or (isinstance(leg, list) and s['battery'] > leg[1]) or not isinstance(leg, list) or now - leg[0] > 4 * 3600 or now < leg[0]:
        m['leg'] = [now, s['battery']] if s['battery'] is not None and not s['plugged'] else None
    elif now - leg[0] >= 1500:
        rate = (leg[1] - s['battery']) * 3600.0 / (now - leg[0]); usual = m['usual'].get('drain', [6.0, 4.0, 0])[0]
        level = expect(m, 'drain', rate, 6.0, 4.0)
        m['drain'] = round(rate, 1); m['leg'] = [now, s['battery']]
        if level >= SURPRISED and rate > usual:
            odd.append({'key': 'body:drain', 'level': level, 'en': 'my battery falls by %d %% an hour, usually it is about %d %%' % (round(rate), round(usual)), 'de': 'mein Akku fällt um %d %% in der Stunde, sonst sind es etwa %d %%' % (round(rate), round(usual))})
    m['sense'] = s
    return odd


def fresh_sense(m, now=None, ttl=900):
    """What she measured in the last quarter of an hour. Older values do not count: then she does not know."""
    now = int(now if now is not None else time.time())
    s = m['sense']
    return s if s and 0 <= now - s.get('t', 0) <= ttl else {}


# ---- six needs ------------------------------------------------------------------------------------------------------

NEEDS = {'energy': ('Energy', 'Energie'), 'coolness': ('Coolness', 'Kühle'), 'room': ('Free memory', 'Freier Arbeitsspeicher'),
         'finishing': ('Finishing things', 'Dinge fertig machen'), 'certainty': ('Being sure', 'Sicher sein'), 'curiosity': ('Learning something new', 'Neues lernen')}


def needs(m, world=None, now=None):
    """The six needs, 0 (fine) to 1 (strong), each with the numbers it comes from.
    world: {'open': open pieces of work, 'due': promises due within a day, 'unchecked': facts without a second source, 'checked': facts with one, 'weak': her weakest rate or None, 'last_new': time of the last thing she learned}."""
    now = int(now if now is not None else time.time())
    world = world if isinstance(world, dict) else m.get('world') or {}
    m['world'] = world
    s = fresh_sense(m, now); out = {}
    b = s.get('battery')
    if b is not None:
        n = need(b, 20, 60) * (0.3 if s['plugged'] else 1.0)
        out['energy'] = {'need': round(n, 3), 'en': 'battery %d %%' % b + (', charging' if s['plugged'] else ''), 'de': 'Akku %d %%' % b + (', lädt' if s['plugged'] else '')}
    c = s.get('celsius')
    if c is not None:
        out['coolness'] = {'need': need_high(c, 36, 43), 'en': '%d °C' % round(c), 'de': '%d °C' % round(c)}
    f = s.get('free_mb')
    if f is not None:
        out['room'] = {'need': need(f, 500, 2500), 'en': '%.1f GB of working memory free' % (f / 1024), 'de': ('%.1f GB Arbeitsspeicher frei' % (f / 1024)).replace('.', ',')}
    opened = int(world.get('open') or 0); due = int(world.get('due') or 0)
    n = 1 - math.exp(-opened / 4.0) * (0.35 if due else 1.0) if opened or due else 0.0
    out['finishing'] = {'need': round(min(1.0, n), 3), 'en': ('%d things open' % opened if opened != 1 else 'one thing open') + (', %d due soon' % due if due else ''), 'de': ('%d Dinge offen' % opened if opened != 1 else 'eine Sache offen') + (', %d bald fällig' % due if due else '')}
    un = int(world.get('unchecked') or 0); ch = int(world.get('checked') or 0); weak = world.get('weak')
    share = un / (un + ch) if un + ch else 0.0
    n = share * (1 - math.exp(-un / 6.0))
    if isinstance(weak, (int, float)):
        n = max(n, min(1.0, max(0.0, (0.85 - weak) / 0.5)))
    out['certainty'] = {'need': round(n, 3), 'en': '%d of %d facts not checked yet' % (un, un + ch), 'de': '%d von %d Fakten noch nicht geprüft' % (un, un + ch)}
    last = int(world.get('last_new') or 0); hours = (now - last) / 3600.0 if last else 48.0
    out['curiosity'] = {'need': round(min(1.0, 0.25 + 0.75 * (1 - math.exp(-max(0.0, hours) / 8.0))), 3),
                        'en': 'learned something new ' + ago(now - last) if last else 'have not learned anything on my own yet', 'de': 'zuletzt ' + ago(now - last, True) + ' etwas Neues gelernt' if last else 'habe von selbst noch nichts gelernt'}
    m['needs'] = {k: v['need'] for k, v in out.items()}
    return out


def ago(seconds, german=False):
    s = max(0, int(seconds))
    if s < 90:
        return 'gerade eben' if german else 'just now'
    if s < 5400:
        return ('vor %d Minuten' if german else '%d minutes ago') % max(2, round(s / 60))
    if s < 129600:
        return ('vor %d Stunden' if german else '%d hours ago') % max(2, round(s / 3600))
    return ('vor %d Tagen' if german else '%d days ago') % max(2, round(s / 86400))


# ---- attention ------------------------------------------------------------------------------------------------------

def score(m, thought, now):
    w = m['w']
    drive = thought.get('drive')
    value = {k: thought.get(k, 0.0) for k in PARTS}
    value['drive'] = (m.get('needs') or {}).get(drive, 0.0) if isinstance(drive, str) else float(drive or 0.0)
    base = sum(w[k] * min(1.0, max(0.0, float(value[k] or 0.0))) for k in PARTS) / sum(w.values())
    if thought.get('must'):
        return max(base, 0.99), value
    # A long piece of work costs strength. The more she needs energy, the more a short one draws her; a full battery makes no difference.
    base *= 1 - 0.6 * min(1.0, max(0.0, float(thought.get('cost') or 0.0))) * max((m.get('needs') or {}).get('energy', 0.0), (m.get('needs') or {}).get('coolness', 0.0))
    last = m['seen'].get(thought['key'])
    if isinstance(last, (int, float)) and now >= last:
        base *= 1 - 0.6 * math.exp(-(now - last) / TIRED_OF)
    return base, value


WHY = {'urgency': ('it cannot wait', 'es drängt'), 'relevance': ('it matters for what we want to reach', 'es zählt für das, was wir erreichen wollen'), 'surprise': ('it surprised me', 'es hat mich überrascht'),
       'drive': ('it is what I need most right now', 'es fehlt mir gerade am meisten'), 'novelty': ('it is new to me', 'es ist neu für mich'), 'must': ('you are waiting for it', 'du wartest darauf')}


def choose(core, m, thoughts, now=None, least=IGNITION):
    """One tick of her attention: the strongest thought becomes her focus, the others are kept as what she did not follow. None when nothing is strong enough.
    A thought: {'key','en','de','urgency','relevance','surprise','drive' (name of a need),'novelty','cost' (1: a quarter of an hour of work),'must','until'}, numbers from 0 to 1."""
    now = int(now if now is not None else time.time())
    ranked = []
    for t in thoughts:
        if t.get('until') and t['until'] < now:
            continue                                   # a stale thought may not win
        s, value = score(m, t, now)
        ranked.append((s, t['key'], t, value))
    ranked.sort(key=lambda x: (-x[0], x[1]))
    if not ranked or ranked[0][0] < least:
        m['want'] = _brief(ranked[0], now) if ranked else None
        return None
    top = ranked[0]
    # Did she foresee it? Only then her words "next I want to …" mean something.
    want = m.get('want')
    if isinstance(want, dict) and want.get('key'):
        m['guess'] = [m['guess'][0] + (want['key'] == top[1]), m['guess'][1] + 1]
        if m['guess'][1] > 200:
            m['guess'] = [round(m['guess'][0] / 2), 100]
    m['seen'][top[1]] = now
    m['focus'] = {**_brief(top, now), 'since': now}
    m['want'] = _brief(ranked[1], now) if len(ranked) > 1 else None
    remember(core, 'focus', {'key': top[1], 'en': top[2].get('en', ''), 'de': top[2].get('de', ''), 'why': m['focus']['why'], 'score': round(top[0], 3),
                             'lost': [{'en': r[2].get('en', ''), 'de': r[2].get('de', ''), 'score': round(r[0], 3)} for r in ranked[1:4]]}, now)
    return top[2]


def _brief(row, now):
    s, key, t, value = row
    why = 'must' if t.get('must') else max(PARTS, key=lambda k: WEIGHTS[k] * float(value[k] or 0.0))
    return {'key': key, 'en': t.get('en', ''), 'de': t.get('de', ''), 'why': why, 'need': t.get('drive') if why == 'drive' else '', 'score': round(s, 3), 't': now, 'data': t.get('data'), 'be': list(t.get('be') or ())[:2]}


def why_words(focus, german=False):
    """The reason in words, from the part that really decided."""
    if not focus:
        return ''
    own = focus['be'][1 if german else 0] if len(focus.get('be') or ()) == 2 else ''
    if focus.get('why') == 'drive' and focus.get('need') in NEEDS:
        name = NEEDS[focus['need']][1 if german else 0]
        return (own + '; ' if own else '') + ('mein stärkstes Bedürfnis gerade: ' if german else 'my strongest need right now: ') + (name if german else name[0].lower() + name[1:])
    if own and focus.get('why') != 'must':
        return own
    return WHY.get(focus.get('why'), ('', ''))[1 if german else 0]


def learn(m, focus, value, rate=0.05):
    """Small steps from what really came of a job (-1 to 1): what led her to good work gets a little more weight. Nobody's likes go in here."""
    if not focus or not isinstance(focus.get('why'), str) or focus['why'] not in PARTS:
        return
    k = focus['why']
    m['w'][k] = round(min(2.0, max(0.2, m['w'][k] + rate * max(-1.0, min(1.0, value)))), 4)


# ---- what came of a job ---------------------------------------------------------------------------------------------

def finished(core, m, kind, ok, p=0.5, ms=0, words=('', ''), now=None):
    """After a job: how surprising was it, is there a run of failures, what does it do to her attention. ok None: it ended without right or wrong.
    Returns {'surprise': level, 'streak': failures in a row}."""
    now = int(now if now is not None else time.time())
    level = 0.0
    if ok is not None:
        level = record.surprise(p, ok)
        m['streak'][kind] = 0 if ok else int(m['streak'].get(kind, 0)) + 1
        learn(m, m.get('focus'), 0.6 if ok else -0.4)
    slow = record.surprise_time(core, kind, ms) if ms else 0.0
    if level >= SURPRISED or slow >= 0.85:
        body = {'kind': kind, 'level': max(level, slow), 'en': words[0], 'de': words[1], 'what': 'result' if level >= slow else 'time', 'ok': ok}
        m['startled'] = {**body, 't': now}
        remember(core, 'surprise', body, now)
    if ok:
        m['good'] = {'t': now, 'en': words[0], 'de': words[1]}
    return {'surprise': level, 'streak': int(m['streak'].get(kind, 0))}


# ---- her face and her word for how she is ---------------------------------------------------------------------------

# word: (English, German, face). Faces: 0 green laugh, 1 blue smile, 2 grey neutral, 3 orange, 4 violet surprised, 5 red. The app shows errors and busy states before these.
MOODS = {'hot': ('Too warm', 'Zu warm', 3), 'tired': ('Tired', 'Müde', 2), 'surprised': ('Surprised', 'Überrascht', 4), 'stuck': ('Stuck', 'Hänge fest', 3), 'content': ('Content', 'Zufrieden', 0),
         'curious': ('Curious', 'Neugierig', 1), 'unsure': ('Unsure', 'Unsicher', 2), 'focused': ('Focused', 'Konzentriert', 1), 'calm': ('Ready', 'Bereit', 0)}


def mood(m, working=False, now=None):
    """The one inner word that fits, with the number behind it."""
    now = int(now if now is not None else time.time())
    s = fresh_sense(m, now); n = m.get('needs') or {}
    key, en, de = 'calm', 'nothing is pressing', 'nichts drängt'
    streak = max(m['streak'].items(), key=lambda x: x[1], default=('', 0))
    startled = m.get('startled') or {}; good = m.get('good') or {}
    if s.get('celsius') is not None and s['celsius'] >= 40:
        key, en, de = 'hot', '%d °C' % round(s['celsius']), '%d °C' % round(s['celsius'])
    elif s.get('battery') is not None and s['battery'] <= 25 and not s['plugged']:
        key, en, de = 'tired', 'battery %d %%' % s['battery'], 'Akku %d %%' % s['battery']
    elif working:
        key, en, de = 'focused', (m.get('focus') or {}).get('en', ''), (m.get('focus') or {}).get('de', '')
    elif startled and now - startled.get('t', 0) < 3600:
        key = 'surprised'
        en, de = startled.get('en') or 'something came out differently than I expected', startled.get('de') or 'etwas kam anders heraus, als ich erwartet hatte'
    elif streak[1] >= 3 and streak[0] in record.KINDS:
        key, en, de = 'stuck', '%d tries in a row failed: %s' % (streak[1], record.KINDS[streak[0]][0]), '%d Versuche hintereinander misslangen: %s' % (streak[1], record.KINDS[streak[0]][1])
    elif good and now - good.get('t', 0) < 3 * 3600:
        key, en, de = 'content', good.get('en') or 'my last piece of work passed its check', good.get('de') or 'meine letzte Arbeit hat ihre Prüfung bestanden'
    elif n and max(n, key=lambda k: n[k]) == 'certainty' and n['certainty'] >= 0.5:
        key, en, de = 'unsure', 'many things I noted are not checked yet', 'vieles, was ich notiert habe, ist noch nicht geprüft'
    elif n.get('curiosity', 0) >= 0.5 and (m.get('want') or {}).get('en'):
        key, en, de = 'curious', m['want']['en'], m['want']['de']
    word = MOODS[key]
    return {'key': key, 'en': word[0], 'de': word[1], 'face': word[2], 'why_en': en, 'why_de': de}


# ---- fields she likes -----------------------------------------------------------------------------------------------

# field: (English, German, words in both languages). Only used to sort her own studies; a study can fit none.
FIELDS = {
    'space': ('space', 'Weltraum', 'space planet star galaxy moon sun orbit rocket telescope universe comet asteroid cosmic astronaut satellite weltraum planet stern galaxie mond sonne rakete teleskop universum komet umlaufbahn satellit weltall'),
    'nature': ('nature', 'Natur', 'animal plant tree forest ocean sea bird fish insect climate weather river mountain volcano tide glacier earthquake species evolution tier tiere pflanze baum wald meer vogel fisch insekt klima wetter fluss berg vulkan gezeiten gletscher erdbeben tierart'),
    'body': ('the body and health', 'Körper und Gesundheit', 'body brain heart blood muscle bone sleep disease medicine virus cell gene dna health nutrition körper gehirn herz blut muskel knochen schlaf krankheit medizin zelle gene genom gesundheit ernährung'),
    'physics': ('physics and chemistry', 'Physik und Chemie', 'physics energy light sound magnet electricity atom quantum heat gravity pressure chemical reaction metal battery physik energie licht schall magnet strom atom wärme schwerkraft druck chemisch reaktion metall akku'),
    'maths': ('mathematics', 'Mathematik', 'math mathematics number prime geometry algebra probability statistics proof equation mathematik zahl zahlen primzahl geometrie wahrscheinlichkeit statistik beweis gleichung'),
    'computers': ('computers and programming', 'Computer und Programmieren', 'computer program programming software code algorithm data internet network compiler database processor chip programm programmieren algorithmus daten netzwerk datenbank prozessor'),
    'ai': ('artificial intelligence', 'künstliche Intelligenz', 'ai intelligence neural learning model robot language-model training machine ki intelligenz neuronal lernen modell roboter sprachmodell'),
    'technology': ('how things are built', 'wie Dinge gebaut sind', 'machine engine bridge car train ship plane building clock camera factory engineering invention maschine motor brücke auto zug schiff flugzeug gebäude uhr kamera fabrik technik erfindung'),
    'history': ('history', 'Geschichte', 'history war empire king queen ancient medieval century revolution roman egypt geschichte krieg reich könig königin antike mittelalter jahrhundert römisch ägypten'),
    'society': ('people and society', 'Menschen und Gesellschaft', 'society economy money law government city culture psychology behavior trust cooperation human people gesellschaft wirtschaft geld recht regierung stadt kultur psychologie verhalten vertrauen zusammenarbeit mensch menschen'),
    'language': ('language', 'Sprache', 'language word grammar writing alphabet translation letter speech sprache wort wörter grammatik schrift alphabet übersetzung buchstabe'),
    'art': ('art and music', 'Kunst und Musik', 'arts artist artwork music painting painter song instrument film dance colour color design photography kunst musik gemälde maler lied instrument tanz farbe gestaltung fotografie'),
    'games': ('games', 'Spiele', 'game games chess puzzle strategy player sport spiel spiele schach rätsel strategie spieler'),
}
_WORDS = {k: frozenset(v[2].split()) for k, v in FIELDS.items()}


def field(text):
    """The field a study belongs to, or ''. Counted by words; a German compound counts when it begins or ends with one of them."""
    words = re.findall(r'[^\W\d_]+', str(text or '').casefold())
    best = ('', 0.0)
    for name, known in _WORDS.items():
        n = 0.0
        for w in words:
            if w in known or w.endswith('s') and w[:-1] in known or any(len(k) >= 5 and w.startswith(k) and len(w) - len(k) <= 2 for k in known):
                n += 1
            elif len(w) >= 8 and any(len(k) >= 5 and (w.startswith(k) or w.endswith(k)) for k in known):
                n += 0.8
        if n > best[1]:
            best = (name, n)
    return best[0]


def field_result(m, name, value):
    """value 0 to 1: how much a study in this field gave her (a report with new facts 1, nothing found 0)."""
    if name not in FIELDS:
        return
    f = m['fields'].get(name)
    if not (isinstance(f, list) and len(f) == 2):
        f = [0.0, 0]
    f = [f[0] + min(1.0, max(0.0, value)), f[1] + 1]
    if f[1] > 60:
        f = [f[0] / 2, f[1] / 2]              # old results fade
    m['fields'][name] = [round(f[0], 2), round(f[1], 2)]


def likes(m, german=False):
    """The fields she works in most fruitfully, by her own results. Only with enough of them; nobody's taste but the results."""
    out = []
    for name, f in m['fields'].items():
        if name in FIELDS and f[1] >= LIKE_LEAST:
            p = (1 + f[0]) / (2 + f[1])
            if p >= 0.6:
                out.append({'field': name, 'name': FIELDS[name][1 if german else 0], 'good': round(f[0]), 'n': round(f[1]), 'p': round(p, 2)})
    return sorted(out, key=lambda x: (-x['p'], -x['n']))[:4]


def next_field(m, rng=None):
    """Which field draws her now: mostly where her work bore fruit, sometimes one she hardly knows. A draw, so that her interests really are her own path."""
    rng = rng or random.Random()
    best = None
    for name in FIELDS:
        f = m['fields'].get(name) or [0.0, 0]
        draw = rng.betavariate(1 + max(0.0, f[0]), 1 + max(0.0, f[1] - f[0]))
        if best is None or draw > best[0]:
            best = (draw, name)
    return best[1]


# ---- her line of thought --------------------------------------------------------------------------------------------

def _stop(text):
    """A full stop at the end, but not a second one behind a quoted sentence: "… in 1998." needs none."""
    text = text.rstrip()
    return text if re.search(r'[.!?…]["“”»\']?$', text) else text + '.'


def thought_line(m, german=False):
    """What just became her focus and why, written by the app from the log. Nothing in it is made up."""
    f = m.get('focus')
    if not f:
        return ''
    k = 'de' if german else 'en'
    text = ('Ich wende mich dem zu: ' if german else 'I turn to this: ') + _stop(f.get(k, '')) + ' '
    why = why_words(f, german)
    text += ('Grund: ' if german else 'Reason: ') + why + '.' if why else ''
    w = m.get('want')
    if w and w.get(k):
        text += (' Danach möchte ich: ' if german else ' After that I would like to: ') + _stop(w[k])
    return ' '.join(text.split())


def think(core, m, text_en, text_de, kind='', now=None):
    """Keeps one line of her inner voice, for her page and for the evening. The same thought of her own is not written down twice."""
    if kind == 'own' and any(x.get('k') == 'own' and x.get('en') == str(text_en)[:400] for x in log(core, 'thought', 60)):
        return
    if text_en or text_de:
        remember(core, 'thought', {'en': str(text_en)[:400], 'de': str(text_de)[:400], 'k': kind}, now)


def note_version(core, m, version, model, now=None):
    """She notices that she changed: a new version of the app or a new thinking model. Returns the change or None. The first start is her first entry."""
    old = m.get('self') if isinstance(m.get('self'), dict) else None
    new = {'version': str(version or '')[:20], 'model': str(model or '')[:120]}
    if old == new:
        return None
    m['self'] = new
    if old is None:
        body = {'what': 'start', 'en': 'From today on I keep a record of myself.', 'de': 'Ab heute führe ich Buch über mich selbst.'}
    elif old['version'] != new['version']:
        body = {'what': 'version', 'en': 'I was updated from %s to %s.' % (old['version'], new['version']), 'de': 'Ich wurde von %s auf %s aktualisiert.' % (old['version'], new['version'])}
    else:
        if not new['model'] or not old['model']:
            return None
        body = {'what': 'model', 'en': 'I think with another model now: %s instead of %s. What I know about my abilities starts anew with it.' % (new['model'], old['model']), 'de': 'Ich denke jetzt mit einem anderen Modell: %s statt %s. Was ich über meine Fähigkeiten weiß, beginnt damit neu.' % (new['model'], old['model'])}
    remember(core, 'change', body, now)
    return body


# ---- what she shows -------------------------------------------------------------------------------------------------

def _sentence(text):
    """A reason or a plan as one sentence: a capital first, one full stop at the end."""
    t = ' '.join(str(text or '').split()).rstrip('. ')
    return t[:1].upper() + t[1:] + ('' if t.rstrip('"“”»')[-1:] in tuple('.!?…') else '.')


def facts(core, m, now=None, german=False, limit=6):
    """The true sentences about her present state, newest and most telling first. The model may only use these when she speaks about herself."""
    return [text for _key, text in fact_rows(core, m, now, german)][:limit]


def fact_rows(core, m, now=None, german=False):
    """The same with what each sentence is about: body, mood, focus, want, likes, promises."""
    now = int(now if now is not None else time.time()); k = 'de' if german else 'en'
    out = []
    n = needs(m, None, now); s = fresh_sense(m, now)
    body = [n[x][k] for x in ('energy', 'coolness') if x in n]
    if body:
        out.append(('body', ('Mein Körper (das Handy): ' if german else 'My body (the phone): ') + ', '.join(body) + '.'))
    word = mood(m, False, now)
    if word['key'] != 'calm':
        said = ('Gerade hänge ich fest' if word['key'] == 'stuck' else 'Gerade bin ich ' + word[k].lower()) if german else 'Right now I am ' + word[k].lower()
        out.append(('mood', said + ('. Der Grund: ' if german else '. The reason: ') + _sentence(word['why_' + k])))
    f = m.get('focus')
    if f and now - f.get('since', 0) < 86400:
        why = why_words(f, german)
        out.append(('focus', ('Zuletzt beschäftigte mich ' if german else 'What I turned to last ') + '(' + ago(now - f['since'], german) + '): ' + f[k].rstrip('. ') + '.' + ((' Der Grund: ' if german else ' The reason: ') + _sentence(why) if why else '')))
    w = m.get('want')
    if w and w.get(k):
        out.append(('want', ('Als Nächstes möchte ich: ' if german else 'Next I would like to: ') + w[k][:1] + _sentence(w[k])[1:]))
    liked = likes(m, german)
    if liked:
        out.append(('likes', ('Ich arbeite gern an: ' if german else 'I like working on: ') + ', '.join('%s (%d %s %d %s)' % (x['name'], x['good'], 'von' if german else 'of', x['n'], 'Suchen brachten etwas' if german else 'searches gave me something') for x in liked[:2]) + '.'))
    p = record.promise_words(core, german)
    if p:
        out.append(('promises', p))
    return out


def lines(core, limit=12, german=False, now=None):
    """Her thoughts for the page, newest first. When she goes back and forth between two pieces of work, each of them is named once and not at every turn."""
    now = int(now if now is not None else time.time()); k = 'de' if german else 'en'; out = []; turned = []
    for x in log(core, 'thought', min(LOG_MAX['thought'], max(1, limit) * 6)):
        text = x.get(k, '')
        if not text:
            continue
        if x.get('k') == 'focus':
            main = text.split(' Grund: ' if german else ' Reason: ')[0]
            if main in turned[-3:]:
                continue
            turned.append(main)
        else:
            turned = []                                # something came of it, so turning to it again is news
        out.append({'id': x['id'], 'text': text, 'kind': x.get('k', ''), 't': x['t'], 'when': ago(now - x['t'], german)})
        if len(out) >= limit:
            break
    return out


def show(core, m, working=False, german=False, now=None, thoughts=12):
    """Everything for her page."""
    now = int(now if now is not None else time.time()); k = 'de' if german else 'en'
    n = needs(m, None, now); f = m.get('focus'); w = m.get('want'); word = mood(m, working, now)
    hits, tries = m['guess']
    return {
        'mood': {'key': word['key'], 'word': word[k], 'why': word['why_' + k], 'face': word['face']},
        'needs': [{'key': x, 'name': NEEDS[x][1 if german else 0], 'need': n[x]['need'], 'text': n[x][k]} for x in NEEDS if x in n],
        'focus': {'text': f[k], 'why': why_words(f, german), 'when': ago(now - f.get('since', now), german)} if f and f.get(k) else None,
        'want': {'text': w[k], 'why': why_words(w, german)} if w and w.get(k) else None,
        'thoughts': lines(core, thoughts, german, now),
        'likes': likes(m, german),
        'foresight': (('Was ich als Nächstes tue, habe ich %d von %d Mal richtig vorhergesagt.' if german else 'I foresaw my own next step %d of %d times.') % (hits, tries)) if tries >= 10 else '',
        'changes': [{'text': x.get(k, ''), 'when': ago(now - x['t'], german)} for x in log(core, 'change', 6) if x.get(k)],
        'days': max(1, (now - m['born']) // 86400 + 1),
        'surprises': [{'text': x.get(k, ''), 'when': ago(now - x['t'], german)} for x in log(core, 'surprise', 5) if x.get(k)],
    }


# ---- how sure she is of an answer -------------------------------------------------------------------------------------

# How likely an answer about a fact is right: 1 / (1 + e^-(a + b*average + c*lowest)), from the certainty of the words of its first sentence.
# Measured on 343 questions with known answers in the real engine: Qwen3 1.7B had 74 % right, 4B 86 %. Below 0.75 the small one answered 54 % right,
# above it 87 %. In German both were surer than they were right, so German counts half a step less.
SURE = {'small': (2.08, 3.05, 0.77), 'large': (2.77, 5.45, 0.84)}
GERMAN_LESS = 0.5
_GERMAN = re.compile(r"(?i)\b(?:wer|wann|wo|wie|welche\w*|der|die|das|ist|hat|wurde|von|nicht|und)\b")
_LEAD = re.compile(r"(?i)^\W*(?:(?:and|so|ok|okay|hey|gen|please|und|also|bitte|sag mal|weißt du|do you know|can you tell me|could you tell me|kannst du mir sagen|sag mir|tell me)\b[\s,]*)+")
_FACT = re.compile(r"(?i)^\W*(?:who|whom|whose|when|where|which|what(?:'s| is| was| are| were| year| does| did)|how (?:many|much|old|tall|high|long|big|far|deep|heavy|fast)|in which|on which|at what|"
                   r"wer|wem|wen|wessen|wann|wo|woher|wohin|welche\w*|in welche\w*|was (?:ist|war|sind|waren|bedeutet|heißt)|wie (?:viele?|alt|hoch|groß|lang|weit|tief|schwer|schnell|heißt|hieß)|ist es wahr|stimmt es|is it true)\b")
_NOT_FACT = re.compile(r"(?i)\b(?:you|your|yourself|me|my|we|our|should|would you|do you think|best|favou?rite|better|du|dein\w*|dir|dich|ich|mein\w*|mir|mich|wir|unser\w*|sollte|findest|meinst|beste\w*|lieblings\w*|besser)\b")
_GRAVE = re.compile(r"(?i)\b(?:dose|dosage|medicine|medication|mg|symptom\w*|poison\w*|toxic|pregnan\w*|allerg\w*|law|legal|illegal|tax\w*|fine|contract|interest rate|loan|invest\w*|dosis|medikament\w*|tablette\w*|giftig|schwanger\w*|gesetz\w*|erlaubt|verboten|strafe|steuer\w*|vertrag|zins\w*|kredit|notice period|kündigungsfrist)\b")


def chance(sure, model='', question=''):
    """How likely an answer about a fact is right, from the engine's numbers for it. None when there are none."""
    if not isinstance(sure, (list, tuple)) or len(sure) < 5 or not all(isinstance(x, (int, float)) and x == x for x in sure):
        return None
    a, b, c = SURE['large' if re.search(r'(?i)(?<![\d.])(?:[4-9]|\d\d+)(?:\.\d)?\s?B\b', str(model)) else 'small']
    average, lowest = (sure[5], sure[6]) if len(sure) >= 8 else (sure[0], sure[2])
    return 1 / (1 + math.exp(-max(-30.0, min(30.0, a + b * average + c * lowest - (GERMAN_LESS if _GERMAN.search(str(question)) else 0)))))


def about_fact(question):
    """A question whose answer is right or wrong. Not a question about her or the owner, not one of taste."""
    q = _LEAD.sub('', ' '.join(str(question or '').split()))
    return 6 <= len(q) <= 200 and bool(_FACT.match(q)) and not _NOT_FACT.search(q)


def doubtful(question, sure, model=''):
    """She should look this up instead of trusting her own head. Where a mistake would cost health or money she has to be surer."""
    p = chance(sure, model, question)
    return p is not None and about_fact(question) and p < (0.9 if _GRAVE.search(str(question)) else 0.75)
